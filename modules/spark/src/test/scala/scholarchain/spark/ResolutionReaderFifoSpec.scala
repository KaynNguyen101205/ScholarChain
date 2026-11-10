package scholarchain.spark

import java.io.{ByteArrayOutputStream, File, IOException, InputStream}
import java.lang.management.ManagementFactory
import java.net.{URL, URLClassLoader}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths}
import java.util.concurrent.TimeUnit

import scala.collection.JavaConverters._

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.ResolutionArtifact
import scholarchain.spark.ResolutionRunFixture._

/** Bounded subprocess tests of the Scala 2.12 resolution reader on actual file-system objects
  * (policy `researcher-resolution-v1` section 7.6 (a), (c), (e) and (g), "never opened"; RR section
  * 2.1 item 3). Each case runs the reader in its own child JVM (`ResolutionReaderProbeMain`) with
  * `LC_ALL=C.UTF-8`, under a process limit and a kill grace; a child that does not exit cleanly
  * within the limit fails its test, so a reader that opened a FIFO fails by the bound instead of
  * hanging the suite. Since the link-following run-directory pre-read (human order phase-5a/358
  * D3), a symbolic link at the run directory to a FIFO is no exception: it fails closed promptly.
  * The swap race that remains (RR section 2.1 residual (6)) is not reproduced.
  *
  * Each FIFO is made by `mkfifo` through ProcessBuilder with no writer, never in process; when
  * `mkfifo` cannot be started the test fails, never skips. Trees lie under
  * modules/spark/target/resolution-reader-probes/<case>/ and are removed after the suite. The
  * child's output is drained into memory; no log file is written. SYNTHETIC.
  */
class ResolutionReaderFifoSpec extends AnyFunSuite with BeforeAndAfterAll {

  private val utf8Locale: Map[String, String] = Map("LC_ALL" -> "C.UTF-8")

  /** Process limits, in seconds. A full-mode child starts a local Spark session. */
  private val DriverLimit: Long = 30L
  private val FullLimit: Long = 90L
  private val KillGrace: Long = 5L

  private val OutputCap: Int = 4 * 1024 * 1024

  private lazy val root: Path = sparkTarget.resolve("resolution-reader-probes")

  override def afterAll(): Unit =
    try deleteTree(root)
    finally super.afterAll()

  import ResolutionReaderFifoSpec.ChildRun

  private def fileOf(url: URL): String = Paths.get(url.toURI).toString

  /** The child classpath: `java.class.path` when it holds this test class's own location, else the
    * file URLs of the class-loader chain up to the layer that holds the Scala library.
    */
  private def classpath: String = {
    val own = fileOf(getClass.getProtectionDomain.getCodeSource.getLocation)
    val declared =
      sys.props
        .getOrElse("java.class.path", "")
        .split(File.pathSeparator)
        .toVector
        .filter(_.nonEmpty)
    val entries =
      if (declared.contains(own)) declared
      else {
        val out = Vector.newBuilder[String]
        var loader = getClass.getClassLoader
        var done = false
        while (!done && loader != null) {
          loader match {
            case urls: URLClassLoader =>
              val files = urls.getURLs.toVector.filter(_.getProtocol == "file").map(fileOf)
              out ++= files
              done = files.exists(_.contains("scala-library"))
            case _ => ()
          }
          loader = loader.getParent
        }
        if (!done) fail("no class loader layer holds the Scala library")
        out.result().distinct
      }
    entries.mkString(File.pathSeparator)
  }

  /** The module opens Spark needs on Java 17, as this test JVM was given them (build.sbt). */
  private def addOpens: Vector[String] =
    ManagementFactory.getRuntimeMXBean.getInputArguments.asScala.toVector
      .filter(_.startsWith("--add-opens"))

  private def drain(in: InputStream): (Thread, ByteArrayOutputStream) = {
    val out = new ByteArrayOutputStream()
    val t = new Thread(new Runnable {
      def run(): Unit =
        try {
          val buffer = new Array[Byte](8192)
          var n = in.read(buffer)
          while (n >= 0) {
            if (out.size() < OutputCap) out.write(buffer, 0, n)
            n = in.read(buffer)
          }
        } catch { case _: IOException => () }
    })
    t.setDaemon(true)
    t.start()
    (t, out)
  }

  private def runChild(
      mode: String,
      runDir: Path,
      caseDir: Path,
      environment: Map[String, String],
      limitSeconds: Long
  ): ChildRun = {
    val tmp = caseDir.resolve("jvm-tmp")
    Files.createDirectories(tmp)
    val java = Paths.get(sys.props("java.home"), "bin", "java").toString
    val opens = addOpens
    if (mode == "full") assert(opens.nonEmpty, "the test JVM has no --add-opens for Spark")
    val command =
      Vector(
        java,
        "-Xmx1g",
        "-XX:-UsePerfData",
        "-Dfile.encoding=UTF-8",
        "-Djava.io.tmpdir=" + tmp
      ) ++ opens ++ Vector(
        "-cp",
        classpath,
        "scholarchain.spark.ResolutionReaderProbeMain",
        mode,
        runDir.toString
      )
    val builder = new ProcessBuilder(command.asJava)
    builder.directory(tmp.toFile)
    environment.foreach { case (k, v) => builder.environment().put(k, v) }
    val process = builder.start()
    process.getOutputStream.close()
    val (outThread, out) = drain(process.getInputStream)
    val (errThread, err) = drain(process.getErrorStream)
    val termination =
      if (process.waitFor(limitSeconds, TimeUnit.SECONDS)) "CLEAN_EXIT"
      else {
        val descendants = process.descendants().iterator().asScala.toVector
        process.destroy()
        val afterTerm = process.waitFor(KillGrace, TimeUnit.SECONDS)
        val alive = descendants.filter(_.isAlive)
        if (afterTerm && alive.isEmpty) "TERMINATED_AFTER_TERM"
        else {
          (process.toHandle +: alive).foreach(_.destroyForcibly())
          val gone = process.waitFor(KillGrace, TimeUnit.SECONDS) && alive.forall(!_.isAlive)
          if (gone) "TERMINATED_AFTER_KILL" else "TERMINATION_UNCONFIRMED"
        }
      }
    outThread.join(5000L)
    errThread.join(5000L)
    ChildRun(
      termination,
      if (process.isAlive) None else Some(process.exitValue()),
      new String(out.toByteArray, StandardCharsets.UTF_8),
      new String(err.toByteArray, StandardCharsets.UTF_8)
    )
  }

  /** Writes the SYNTHETIC run for `name`, lets `prepare` change it and runs the probe in a child.
    */
  private def child(
      name: String,
      mode: String,
      environment: Map[String, String] = utf8Locale,
      limitSeconds: Long = -1L
  )(prepare: Written => Path): ChildRun = {
    val caseDir = root.resolve(name)
    deleteTree(caseDir)
    Files.createDirectories(caseDir)
    val w = write(caseDir.resolve("run"))
    val runDir = prepare(w)
    val limit =
      if (limitSeconds > 0L) limitSeconds else if (mode == "full") FullLimit else DriverLimit
    runChild(mode, runDir, caseDir, environment, limit)
  }

  /** `child`, which must exit cleanly within the bound, with its one result line as fields. */
  private def probe(
      name: String,
      mode: String,
      environment: Map[String, String] = utf8Locale
  )(prepare: Written => Path): Map[String, String] = {
    val c = child(name, mode, environment)(prepare)
    withClue(
      name + ": " + c.termination + " " + c.exitCode + "; stderr: " + c.stderr.takeRight(3000)
    ) {
      assertResult("CLEAN_EXIT")(c.termination)
      assertResult(Some(0))(c.exitCode)
    }
    val lines = c.stdout.split("\n").toVector.filter(_.startsWith("PROBE "))
    assertResult(1, name + ": " + c.stdout)(lines.length)
    lines.head
      .split(" ")
      .drop(1)
      .map { f =>
        val i = f.indexOf('=')
        f.take(i) -> f.drop(i + 1)
      }
      .toMap
  }

  /** `mkfifo` with no writer, never in process. Fails the test, never skips, when it cannot run. */
  private def mkfifo(at: Path): Unit = {
    val process =
      try new ProcessBuilder("mkfifo", at.toString).redirectErrorStream(true).start()
      catch {
        case e: IOException => fail("mkfifo cannot be started, so this test cannot run: " + e)
      }
    process.getOutputStream.close()
    if (!process.waitFor(10L, TimeUnit.SECONDS)) {
      process.destroyForcibly()
      fail("mkfifo did not finish within 10 s")
    }
    val output = new String(process.getInputStream.readAllBytes(), StandardCharsets.UTF_8)
    assertResult(0, "mkfifo " + at + ": " + output)(process.exitValue())
    assert(
      Files.exists(at, LinkOption.NOFOLLOW_LINKS) &&
        !Files.isRegularFile(at, LinkOption.NOFOLLOW_LINKS) &&
        !Files.isDirectory(at, LinkOption.NOFOLLOW_LINKS) &&
        !Files.isSymbolicLink(at),
      "mkfifo made no special file at " + at
    )
  }

  private def fifoAt(p: Path): Unit = {
    deleteTree(p)
    mkfifo(p)
  }

  /** A symbolic link at `p` to a FIFO made beside the run directory. */
  private def linkToFifoAt(p: Path, w: Written): Unit = {
    val target = w.runDir.resolveSibling("fifo-target-" + p.getFileName)
    mkfifo(target)
    deleteTree(p)
    Files.createSymbolicLink(p, target)
  }

  /** A symbolic link at `p` to its own former content, moved beside the run directory. */
  private def linkInPlace(p: Path, w: Written): Unit = {
    val target = w.runDir.resolveSibling("link-target-" + p.getFileName)
    Files.move(p, target)
    Files.createSymbolicLink(p, target)
  }

  private def directoryAt(p: Path): Unit = {
    deleteTree(p)
    Files.createDirectory(p)
  }

  private def refused(f: Map[String, String], code: ResolutionReader.RefusalCode): Unit = {
    assertResult(Some("REFUSED"), f)(f.get("result"))
    assertResult(Some(code.wire), f)(f.get("code"))
    assertResult(Some("UTF-8"), f)(f.get("encoding"))
  }

  private val Records: String = DefaultRecords.values.sum.toString

  private val DefaultFiles: String = defaultFiles.size.toString

  // ---------------------------------------------------------------------------------------------
  // Driver reads: the run directory, (a) and (g), with no Spark session.

  test("child, driver: the regular control is checked") {
    val f = probe("driver-control", "driver")(_.runDir)
    assertResult(Some("CHECKED"), f)(f.get("result"))
  }

  test("child: a FIFO at the run directory is RUN_DIRECTORY_NOT_OPENED, never opened") {
    refused(
      probe("rundir-fifo", "driver") { w =>
        fifoAt(w.runDir)
        w.runDir
      },
      ResolutionReader.RefusalCode.RunDirectoryNotOpened
    )
  }

  test(
    "child: a link, or a chain of links, at the run directory to a FIFO is RUN_DIRECTORY_NOT_OPENED " +
      "promptly (D3)"
  ) {
    // Formerly the pinned residual (the NOFOLLOW pre-read left a link to step (i), which blocked
    // until the bound). The link-following pre-read of D3 sorts the FIFO behind the link and step
    // (i) never opens it. The swap race (a FIFO put in place after the pre-read) remains and is
    // not reproduced here.
    refused(
      probe("rundir-link-fifo", "driver") { w =>
        val link = w.runDir.resolveSibling("run-link")
        linkToFifoAt(link, w)
        link
      },
      ResolutionReader.RefusalCode.RunDirectoryNotOpened
    )
    refused(
      probe("rundir-link-chain-fifo", "driver") { w =>
        val link = w.runDir.resolveSibling("run-link")
        linkToFifoAt(link, w)
        val chain = w.runDir.resolveSibling("run-link-2")
        Files.createSymbolicLink(chain, link)
        chain
      },
      ResolutionReader.RefusalCode.RunDirectoryNotOpened
    )
    refused(
      probe("rundir-link-fifo-full", "full") { w =>
        val link = w.runDir.resolveSibling("run-link")
        linkToFifoAt(link, w)
        link
      },
      ResolutionReader.RefusalCode.RunDirectoryNotOpened
    )
  }

  /** `refused` with RUN_DIRECTORY_NOT_OPENED and a detail that names the pre-read. */
  private def notOpenedByPreRead(f: Map[String, String]): Unit = {
    refused(f, ResolutionReader.RefusalCode.RunDirectoryNotOpened)
    assertResult(Some("true"), f)(f.get("preread"))
  }

  /** A run directory `<parent-link>/run` whose parent is a symbolic link to a directory in which
    * the final name `run` is a FIFO (JOBS.md "At the run directory itself").
    */
  private def fifoBehindParentLink(w: Written): Path = {
    val parent = w.runDir.resolveSibling("fifo-parent")
    Files.createDirectory(parent)
    mkfifo(parent.resolve("run"))
    val link = w.runDir.resolveSibling("parent-link")
    Files.createSymbolicLink(link, parent)
    link.resolve("run")
  }

  test("child, partition and (e): the regular controls are read and checked") {
    val p = probe("partition-control", "partition")(_.runDir)
    assertResult(Some("READ"), p)(p.get("result"))
    assertResult(Some(DefaultFiles), p)(p.get("files"))
    val u = probe("unlisted-control", "unlisted")(_.runDir)
    assertResult(Some("CHECKED"), u)(u.get("result"))
  }

  test(
    "child, partition and (e): a link, or a chain of links, at the run directory to a FIFO is " +
      "RUN_DIRECTORY_NOT_OPENED by the pre-read, promptly (D3; record 388 finding 1)"
  ) {
    // readPartition (the executor read) and unlistedCheck (check (e)) called directly: through
    // openWith, checkRun refuses first, so neither path would otherwise meet the FIFO.
    Vector("partition", "unlisted").foreach { mode =>
      notOpenedByPreRead(probe(mode + "-rundir-link-fifo", mode) { w =>
        val link = w.runDir.resolveSibling("run-link")
        linkToFifoAt(link, w)
        link
      })
      notOpenedByPreRead(probe(mode + "-rundir-link-chain-fifo", mode) { w =>
        val link = w.runDir.resolveSibling("run-link")
        linkToFifoAt(link, w)
        val chain = w.runDir.resolveSibling("run-link-2")
        Files.createSymbolicLink(chain, link)
        chain
      })
    }
  }

  test(
    "child: a run directory whose parent is a link to a directory in which the final name is a " +
      "FIFO is RUN_DIRECTORY_NOT_OPENED by the pre-read, promptly (record 388 finding 2)"
  ) {
    // Parity with JOBS.md "At the run directory itself" (hadoop records 404 and 409): the driver,
    // the executor read and check (e).
    Vector("driver", "partition", "unlisted").foreach { mode =>
      notOpenedByPreRead(probe(mode + "-parent-link-fifo", mode)(fifoBehindParentLink))
    }
  }

  test("child: a FIFO, a link or a directory at the completion is COMPLETION_NOT_REGULAR") {
    val code = ResolutionReader.RefusalCode.CompletionNotRegular
    refused(probe("completion-fifo", "driver") { w => fifoAt(w.completionPath); w.runDir }, code)
    refused(
      probe("completion-link-fifo", "driver") { w =>
        linkToFifoAt(w.completionPath, w)
        w.runDir
      },
      code
    )
    refused(
      probe("completion-link", "driver") { w => linkInPlace(w.completionPath, w); w.runDir },
      code
    )
    refused(
      probe("completion-dir", "driver") { w => directoryAt(w.completionPath); w.runDir },
      code
    )
  }

  test("child: a FIFO, a link or a directory at the outcome is OUTCOME_NOT_READABLE") {
    val code = ResolutionReader.RefusalCode.OutcomeNotReadable
    refused(probe("outcome-fifo", "driver") { w => fifoAt(w.outcomePath); w.runDir }, code)
    refused(
      probe("outcome-link-fifo", "driver") { w =>
        linkToFifoAt(w.outcomePath, w)
        w.runDir
      },
      code
    )
    refused(probe("outcome-link", "driver") { w => linkInPlace(w.outcomePath, w); w.runDir }, code)
    refused(probe("outcome-dir", "driver") { w => directoryAt(w.outcomePath); w.runDir }, code)
  }

  test("child: under LC_ALL=C the reader stops FILE_NAME_ENCODING_UNSUPPORTED, nothing read") {
    val f = probe("encoding-c", "driver", Map("LC_ALL" -> "C")) { w =>
      fifoAt(w.completionPath)
      w.runDir
    }
    assertResult(Some("REFUSED"), f)(f.get("result"))
    assertResult(Some(ResolutionReader.RefusalCode.FileNameEncodingUnsupported.wire), f)(
      f.get("code")
    )
    assert(!f.get("encoding").contains("UTF-8"), f)
  }

  // ---------------------------------------------------------------------------------------------
  // Executor reads and the (e) listing, through a local Spark session.

  private def artifactDir(a: ResolutionArtifact): String = Output + "/" + dirOf(a)

  test("child, full: the regular control is read with every record") {
    val f = probe("full-control", "full")(_.runDir)
    assertResult(Some("READ"), f)(f.get("result"))
    assertResult(Some(Records), f)(f.get("records"))
  }

  test("child, full: a FIFO at a listed file or at a directory segment is FILE_NOT_REGULAR") {
    val code = ResolutionReader.RefusalCode.FileNotRegular
    refused(
      probe("listed-file-fifo", "full") { w =>
        fifoAt(w.path(part(ResolutionArtifact.Membership)))
        w.runDir
      },
      code
    )
    refused(
      probe("artifact-segment-fifo", "full") { w =>
        fifoAt(w.path(artifactDir(ResolutionArtifact.Membership)))
        w.runDir
      },
      code
    )
    refused(
      probe("job-segment-fifo", "full") { w =>
        fifoAt(w.path(Job))
        w.runDir
      },
      code
    )
  }

  test("child, full: a link at a listed file or at a directory segment is MISSING_FILE") {
    val code = ResolutionReader.RefusalCode.MissingFile
    refused(
      probe("listed-file-link-fifo", "full") { w =>
        linkToFifoAt(w.path(part(ResolutionArtifact.Membership)), w)
        w.runDir
      },
      code
    )
    refused(
      probe("artifact-segment-link", "full") { w =>
        linkInPlace(w.path(artifactDir(ResolutionArtifact.Membership)), w)
        w.runDir
      },
      code
    )
  }

  test("child, full: a FIFO beside a listed file is UNLISTED_FILE, by its name only") {
    refused(
      probe("unlisted-fifo", "full") { w =>
        mkfifo(w.path(artifactDir(ResolutionArtifact.Membership) + "/part-r-99999"))
        w.runDir
      },
      ResolutionReader.RefusalCode.UnlistedFile
    )
  }

  test(
    "child, full: a FIFO, or a link to one, at a listed file's sidecar name is UNLISTED_ENTRY, " +
      "never opened (D8)"
  ) {
    val name = artifactDir(ResolutionArtifact.Authorships) + "/.part-r-00000.crc"
    refused(
      probe("sidecar-fifo", "full") { w =>
        fifoAt(w.path(name))
        w.runDir
      },
      ResolutionReader.RefusalCode.UnlistedEntry
    )
    refused(
      probe("sidecar-link-fifo", "full") { w =>
        linkToFifoAt(w.path(name), w)
        w.runDir
      },
      ResolutionReader.RefusalCode.UnlistedEntry
    )
  }

  test("child, full: a FIFO where no listed file is is never opened") {
    val elsewhere = probe("elsewhere-fifo", "full") { w =>
      Files.createDirectories(w.path(Output + "/rejects"))
      mkfifo(w.path(Output + "/rejects/part-r-00000"))
      fifoAt(w.path(Output + "/_SUCCESS"))
      w.runDir
    }
    assertResult(Some("READ"), elsewhere)(elsewhere.get("result"))
    assertResult(Some(Records), elsewhere)(elsewhere.get("records"))
  }
}

object ResolutionReaderFifoSpec {

  /** How one child ended, with its drained output. */
  final case class ChildRun(
      termination: String,
      exitCode: Option[Int],
      stdout: String,
      stderr: String
  )
}
