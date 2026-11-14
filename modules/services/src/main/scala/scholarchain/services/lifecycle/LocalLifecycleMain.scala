package scholarchain.services.lifecycle

import java.io.File
import java.net.{InetAddress, InetSocketAddress, ServerSocket}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.TimeUnit

import scala.jdk.CollectionConverters.*
import scala.util.Try
import scala.util.control.NonFatal

import scholarchain.domain.WireValue
import scholarchain.services.common.{Hashes, IdGen, J, Labels, LocalTokenAuth, Times}

/** The record 002 §12 lifecycle against three child JVMs (steps 1, 2, 2b, 3-10e, 11).
  *
  * Usage, from the worktree root, with the classpath printed by
  * `sbt "export services/Runtime/fullClasspath"`:
  * {{{
  * /usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" \
  *   scholarchain.services.lifecycle.LocalLifecycleMain --run S1
  * }}}
  * Tokens are generated in memory and never written. The auth file holds SHA-256 digests only. The
  * runner stops only the child processes it started, by their Process handles, then checks that the
  * ports are free. It writes `target/p10l1-gates/<run>/lifecycle.json` and exits 0 only if every
  * assertion holds.
  */
object LocalLifecycleMain {
  val DefaultJava = "/usr/lib/jvm/java-17-openjdk-amd64/bin/java"
  val Ports: Vector[(String, String, String, Int)] = Vector(
    ("query-api", "scholarchain.services.query.QueryApiMain", "SCHOLARCHAIN_QUERY_PORT", 18081),
    (
      "evidence-api",
      "scholarchain.services.evidence.EvidenceApiMain",
      "SCHOLARCHAIN_EVIDENCE_PORT",
      18082
    ),
    ("graph-api", "scholarchain.services.graph.GraphApiMain", "SCHOLARCHAIN_GRAPH_PORT", 18083)
  )

  final case class Child(unit: String, process: Process, out: Path, err: Path, port: Int)

  def portFree(port: Int): Boolean =
    Try {
      val s = new ServerSocket()
      try s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
      finally s.close()
    }.isSuccess

  private def boundAddress(out: Path): Option[String] =
    Try(Files.readAllLines(out, StandardCharsets.UTF_8).asScala.toVector).toOption
      .getOrElse(Vector.empty)
      .flatMap(J.parse)
      .find(v => J.strAt(v, "event").contains("bound"))
      .flatMap(J.strAt(_, "address"))

  private def launch(
      java: String,
      classpath: String,
      mainClass: String,
      env: Map[String, String],
      logs: Path,
      name: String
  ): (Process, Path, Path) = {
    val out = logs.resolve(name + ".out")
    val err = logs.resolve(name + ".err")
    val pb = new ProcessBuilder(java, "-cp", classpath, mainClass)
    val e = pb.environment()
    e.keySet().asScala.toVector.filter(_.startsWith("SCHOLARCHAIN_")).foreach(e.remove)
    env.foreach { case (k, v) => e.put(k, v) }
    pb.redirectOutput(out.toFile).redirectError(err.toFile)
    (pb.start(), out, err)
  }

  def main(args: Array[String]): Unit = {
    val argMap = args.grouped(2).collect { case Array(k, v) => k -> v }.toMap
    val run = argMap.getOrElse("--run", "S1")
    val java = argMap.getOrElse("--java", DefaultJava)
    if (!run.matches("[A-Za-z0-9._-]{1,32}")) {
      System.err.println("--run must match [A-Za-z0-9._-]{1,32}")
      System.exit(2)
    }
    val root = Paths.get("").toAbsolutePath
    val gate = root.resolve("target").resolve("p10l1-gates").resolve(run)
    if (Files.exists(gate.resolve("lifecycle.json"))) {
      System.err.println("lifecycle.json already exists for run " + run + "; choose another --run")
      System.exit(2)
    }
    val records = gate.resolve("records")
    val logs = gate.resolve("logs")
    Files.createDirectories(records)
    Files.createDirectories(logs)
    val started = System.currentTimeMillis()

    // Tokens exist in this process's memory only.
    val clientToken = Hashes.hex(IdGen.randomBytes(32))
    val otherToken = Hashes.hex(IdGen.randomBytes(32))
    val authFile = gate.resolve("auth.json")
    Files.writeString(
      authFile,
      LocalTokenAuth.document(
        Vector(
          ("local-client", Hashes.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
          ("local-other", Hashes.sha256Hex(otherToken), LocalTokenAuth.defaultScopes)
        )
      ),
      StandardCharsets.UTF_8
    )
    val classpath = System.getProperty("java.class.path")
    val steps = Vector.newBuilder[Step]
    val children = Vector.newBuilder[Child]
    var failure: Option[String] = None

    def baseEnv(
        portVar: String,
        port: Int,
        withRecords: Boolean,
        recordDir: Path
    ): Map[String, String] =
      Map(
        "SCHOLARCHAIN_SERVICE_MODE" -> "fixture",
        "SCHOLARCHAIN_BIND_HOST" -> "127.0.0.1",
        portVar -> port.toString,
        "SCHOLARCHAIN_LOCAL_AUTH_FILE" -> authFile.toString
      ) ++ (if (withRecords) Map("SCHOLARCHAIN_RECORD_DIR" -> recordDir.toString) else Map.empty)

    try {
      // Step 1
      val s1 =
        new Step("1", "start query-api, evidence-api and graph-api as child JVMs (fixture mode)")
      s1.check("ports 18081-18083 free before start")(Ports.forall(p => portFree(p._4)))
      if (s1.pass) {
        Ports.foreach { case (unit, main, portVar, port) =>
          val (proc, out, err) = launch(
            java,
            classpath,
            main,
            baseEnv(portVar, port, unit != "graph-api", records),
            logs,
            unit
          )
          children += Child(unit, proc, out, err, port)
          s1.select(unit + ".pid (dynamic)", J.long(proc.pid()))
        }
        children.result().foreach { c =>
          val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
          var addr = boundAddress(c.out)
          while (addr.isEmpty && c.process.isAlive && System.nanoTime() < deadline) {
            Thread.sleep(100)
            addr = boundAddress(c.out)
          }
          s1.check(c.unit + " printed its bound loopback address 127.0.0.1:" + c.port)(
            addr.contains("127.0.0.1:" + c.port)
          )
          s1.check(c.unit + " printed nothing else (no readiness claim)")(
            Files.readAllLines(c.out, StandardCharsets.UTF_8).size == 1 && Files.size(c.err) == 0
          )
        }
      }
      steps += s1
      if (!s1.pass) throw new IllegalStateException("step 1 failed")

      val ep =
        Endpoints("http://127.0.0.1:18081", "http://127.0.0.1:18082", "http://127.0.0.1:18083")
      val script = new LifecycleScript(ep, clientToken, otherToken, run)

      // Step 2
      steps += script.step2()

      // Step 2b
      val s2b = new Step("2b", "start an extra evidence-api whose record directory does not exist")
      val missing = gate.resolve("missing-records")
      val (p2b, out2b, err2b) = launch(
        java,
        classpath,
        "scholarchain.services.evidence.EvidenceApiMain",
        baseEnv("SCHOLARCHAIN_EVIDENCE_PORT", 0, true, missing),
        logs,
        "evidence-api-2b"
      )
      val exited = p2b.waitFor(60, TimeUnit.SECONDS)
      if (!exited) p2b.destroyForcibly()
      s2b.check("process exited")(exited)
      s2b.check("exit code nonzero")(exited && p2b.exitValue() != 0)
      s2b.check("message names SCHOLARCHAIN_RECORD_DIR")(
        Files.readString(err2b, StandardCharsets.UTF_8).contains("SCHOLARCHAIN_RECORD_DIR")
      )
      s2b.check("nothing bound")(boundAddress(out2b).isEmpty)
      s2b.select("exitCode", J.int(if (exited) p2b.exitValue() else -1))
      steps += s2b

      // Steps 3 to 10e
      steps ++= script.steps3to10e()
    } catch {
      case NonFatal(e) =>
        failure = Some(e.getClass.getName + ": " + Option(e.getMessage).getOrElse(""))
    } finally {
      // Step 11: stop only the children this runner started.
      val s11 = new Step("11", "stop the started PIDs and verify the ports are free")
      children.result().foreach { c =>
        c.process.destroy()
        val ok = c.process.waitFor(30, TimeUnit.SECONDS)
        if (!ok) c.process.destroyForcibly().waitFor(10, TimeUnit.SECONDS)
        s11.check(c.unit + " exited after SIGTERM")(ok)
        s11.select(
          c.unit + ".exitCode",
          J.int(if (c.process.isAlive) -1 else c.process.exitValue())
        )
      }
      s11.check("ports 18081-18083 no longer listening")({
        Thread.sleep(200)
        Ports.forall(p => portFree(p._4))
      })
      steps += s11

      // Log redaction over every child log: no token and no question text.
      val sl = new Step("L", "child logs hold no token and no question text")
      val logText = Try(Files.list(logs).iterator().asScala.toVector)
        .getOrElse(Vector.empty)
        .map(p => Try(Files.readString(p, StandardCharsets.UTF_8)).getOrElse(""))
        .mkString("\n")
      sl.check("no bearer token")(!logText.contains(clientToken) && !logText.contains(otherToken))
      sl.check("no question text")(
        !logText.contains(LifecycleScript.Rq1fQuestion) && !logText.contains(
          LifecycleScript.WeatherQuestion
        )
      )
      sl.check("request log lines carry traceId and requestId")(
        logText.linesIterator
          .flatMap(J.parse)
          .filter(v => J.strAt(v, "event").contains("request"))
          .forall(v => J.strAt(v, "traceId").isDefined && J.strAt(v, "requestId").isDefined)
      )
      steps += sl
    }

    val all = steps.result()
    val pass = failure.isEmpty && all.nonEmpty && all.forall(_.pass)
    val transcript = J.obj(
      "schemaVersion" -> J.str("p10-lifecycle-v1"),
      "run" -> J.str(run),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture),
      "notice" -> J.str(
        "Local SYNTHETIC_FIXTURE lifecycle over loopback. AD-1 local authentication is a proposal pending the owner's decision. No real integration."
      ),
      "javaBinary" -> J.str(java),
      "startedAt" -> J.str(Times.iso(started)),
      "finishedAt" -> J.str(Times.iso(System.currentTimeMillis())),
      "steps" -> J.arr(all.map(_.json)),
      "failure" -> J.optStr(failure),
      "pass" -> J.bool(pass)
    )
    Files.writeString(
      gate.resolve("lifecycle.json"),
      J.render(transcript) + "\n",
      StandardCharsets.UTF_8
    )
    all.foreach(s =>
      println("step " + s.id + ": " + (if (s.pass) "PASS" else "FAIL") + " - " + s.title)
    )
    failure.foreach(f => println("failure: " + f))
    println(
      "lifecycle " + (if (pass) "PASS" else "FAIL") + "; transcript " + gate.resolve(
        "lifecycle.json"
      )
    )
    System.exit(if (pass) 0 else 1)
  }
}
