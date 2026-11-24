package scholarchain.adversarial.embedding

// A separate JVM for restart and hard-kill evidence (work order P8-T1, items 1 and 7). It runs
// storage ingestion over the synthetic corpus of `Emb` and prints the report between markers.
// No network, AWS or model call is made.

import java.io.{ByteArrayOutputStream, File, IOException}
import java.nio.charset.StandardCharsets
import java.nio.file.{Path, Paths}
import java.util.concurrent.TimeUnit

import scholarchain.storage.embedding._

/** Args: `<stateDir> <runNumber> <modelId> <mode>`.
  *
  * Modes: `corpus` ingests `Emb.corpus`; `halt-on-<n>` ingests
  * `Emb.manyUnits(ResearcherProfile, 4)` with batch size 1 and halts the JVM (no shutdown hooks, no
  * finally) inside provider call `n`. Two modes exercise the runner itself (P8-T2, N2): `hang`
  * prints [[Hanging]] and then never exits; `flood-<n>` writes `n` bytes of output and exits 0.
  */
object ChildIngestMain {
  val Begin = "P8T1-CHILD-BEGIN"
  val End = "P8T1-CHILD-END"
  val Hanging = "P8T2-CHILD-HANGING"

  def main(args: Array[String]): Unit = {
    val mode0 = args(3)
    if (mode0 == "hang") {
      println(Hanging)
      System.out.flush()
      while (true) Thread.sleep(60000L)
    }
    if (mode0.startsWith("flood-")) {
      val n = mode0.stripPrefix("flood-").toInt
      val line = ("x" * 99) + "\n"
      val out = new java.io.BufferedOutputStream(System.out, 1 << 16)
      val bytes = line.getBytes(StandardCharsets.US_ASCII)
      (0 until n / bytes.length).foreach(_ => out.write(bytes))
      out.write(Array.fill[Byte](n % bytes.length)('y'.toByte))
      out.flush()
      System.exit(0)
    }
    val dir = Paths.get(args(0))
    val run = Emb.runId(args(1).toInt)
    val f = Emb.fp(modelId = args(2))
    val mode = args(3)
    val result =
      if (mode == "corpus")
        Emb
          .ingestion(dir, clock = EventClock.system)
          .run(run, Emb.corpus(run), Emb.all(Emb.honest(f)))
      else {
        val haltOn = mode.stripPrefix("halt-on-").toInt
        val p = Emb.scripted(f, maxBatchSize = 1) { (self, call, texts) =>
          if (call == haltOn) {
            System.out.flush()
            Runtime.getRuntime.halt(137)
          }
          Right(self.honest(texts))
        }
        Emb
          .ingestion(dir, clock = EventClock.system)
          .run(run, Emb.manyUnits(LogicalIndex.ResearcherProfile, 4, run), Emb.all(p))
      }
    println(Begin)
    result match {
      case Left(r) => println(ujson.write(ujson.Obj("refusal" -> r.code, "exitCode" -> r.exitCode)))
      case Right(r) => println(ujson.write(r.toJson))
    }
    println(End)
    System.out.flush()
  }
}

final case class ChildResult(exit: Int, output: String) {
  def json: Option[ujson.Value] = {
    val lines = output.split("\n").toVector
    val b = lines.indexOf(ChildIngestMain.Begin)
    val e = lines.indexOf(ChildIngestMain.End)
    if (b >= 0 && e > b) Some(ujson.read(lines.slice(b + 1, e).mkString("\n"))) else None
  }
}

object ChildProcess {

  private val anchors = Vector(
    "scholarchain.adversarial.embedding.ChildIngestMain",
    "scholarchain.storage.embedding.EmbeddingIngestion",
    "scholarchain.domain.RunId",
    "scholarchain.rag.embedding.FakeEmbeddingAlgorithm",
    "scala.collection.immutable.Vector",
    "scala.runtime.Scala3RunTime",
    "ujson.Value",
    "upickle.core.Visitor",
    "upickle.default",
    "upickle.default$",
    "upack.Msg",
    "upickle.core.LinkedHashMap",
    "upickle.implicits.Readers",
    "geny.Writable",
    "com.typesafe.config.Config"
  )

  /** The classpath of the code under test, from the code sources of anchor classes. */
  lazy val classpath: String = {
    val loader = getClass.getClassLoader
    anchors
      .flatMap { n =>
        try {
          val c = Class.forName(n, false, loader)
          Option(c.getProtectionDomain.getCodeSource).flatMap(cs => Option(cs.getLocation))
        } catch { case _: Throwable => None }
      }
      .map(u => Paths.get(u.toURI).toString)
      .distinct
      .mkString(File.pathSeparator)
  }

  /** Default bound on one child JVM. */
  val DefaultTimeoutSeconds: Long = 300L

  def run(args: String*): ChildResult = runWithTimeout(DefaultTimeoutSeconds, args: _*)

  /** Runs the child with its merged stdout and stderr drained on a separate thread, so a child that
    * never closes its output cannot block the timeout. On timeout the child is destroyed forcibly
    * and an `AssertionError` names the timeout, the child's pid, and the output read so far. Every
    * stream of the child is closed before this returns or throws.
    */
  def runWithTimeout(timeoutSeconds: Long, args: String*): ChildResult = {
    val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString
    val cmd =
      Vector(java, "-cp", classpath, "scholarchain.adversarial.embedding.ChildIngestMain") ++ args
    val pb = new ProcessBuilder(cmd: _*)
    pb.redirectErrorStream(true)
    val p = pb.start()
    val buf = new ByteArrayOutputStream()
    val in = p.getInputStream
    val drain: Runnable = () =>
      try {
        in.transferTo(buf)
        ()
      } catch { case _: IOException => () }
    val drainer = new Thread(drain, "p8t2-child-output-" + p.pid())
    drainer.setDaemon(true)
    def output: String = buf.synchronized(new String(buf.toByteArray, StandardCharsets.UTF_8))
    try {
      p.getOutputStream.close()
      drainer.start()
      if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
        p.destroyForcibly()
        val gone = p.waitFor(30, TimeUnit.SECONDS)
        drainer.join(5000L)
        throw new AssertionError(
          s"child JVM pid ${p.pid()} did not finish in $timeoutSeconds s and was destroyed " +
            s"forcibly (terminated: $gone); output so far:\n" + output
        )
      }
      drainer.join(30000L)
      if (drainer.isAlive)
        throw new AssertionError(
          s"child JVM pid ${p.pid()} exited but its output was not closed within 30 s; output " +
            "so far:\n" + output
        )
      ChildResult(p.exitValue(), output)
    } finally {
      if (p.isAlive) p.destroyForcibly()
      try in.close()
      catch { case _: IOException => () }
      try p.getErrorStream.close()
      catch { case _: IOException => () }
      try p.getOutputStream.close()
      catch { case _: IOException => () }
    }
  }

  def runIn(dir: Path, run: Int, model: String, mode: String): ChildResult =
    ChildProcess.run(dir.toString, run.toString, model, mode)
}
