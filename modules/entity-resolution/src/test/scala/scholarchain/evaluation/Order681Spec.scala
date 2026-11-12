package scholarchain.evaluation

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

import org.scalatest.funsuite.AnyFunSuite

import TestSupport.*

/** Work order 681 (review 680 F1 to F3, I2, I3; record 682 R7-F1) against EV R7:
  *   - item 1, the held-out label of §9 items 1 and 3, fixed at E2 from the authorization;
  *   - item 3, the cross-process lock probe and the branches no test reached;
  *   - item 5, the run hashes of the freeze manifest verified at E2.
  */
class Order681Spec extends AnyFunSuite {

  private def realTree(): (SyntheticTreePaths, RealConstants) =
    SyntheticTree
      .writeWith(freshDir("o681-real-"), EvidenceClasses.Real, SyntheticTree.Options())
      .fold(m => fail(m), identity)

  private def synTree(): SyntheticTreePaths =
    SyntheticTree.write(freshDir("o681-syn-")).fold(m => fail(m), identity)

  private def run(t: SyntheticTreePaths, session: EvaluationSession, faults: AttemptFaults) =
    Runner.fromFiles(session, t.authorization, t.freeze, t.repoRoot, t.reportDir, faults)

  private def synth(t: SyntheticTreePaths, faults: AttemptFaults = AttemptFaults.None) =
    run(t, new EvaluationSession(Mode.Synthetic), faults)

  private def logPath(t: SyntheticTreePaths) = t.privateDir.resolve(AttemptLog.FileName)

  private def events(t: SyntheticTreePaths): Vector[ujson.Value] =
    if (!Files.exists(logPath(t))) Vector.empty
    else
      new String(Files.readAllBytes(logPath(t)), StandardCharsets.UTF_8)
        .split("\n")
        .toVector
        .filter(_.nonEmpty)
        .map(ujson.read(_))

  private def kinds(t: SyntheticTreePaths) = events(t).map(_("event").str)

  private def text(p: Path) = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  private def jsonReport(t: SyntheticTreePaths) =
    ujson.read(Files.readAllBytes(t.reportDir.resolve(Runner.ReportJson)))

  private def freezeSha(t: SyntheticTreePaths) = Digests.sha256Hex(Files.readAllBytes(t.freeze))

  private def failOn(kind: String) = new AttemptFaults {
    override def beforeAppend(k: String): Unit =
      if (k == kind) throw new java.io.IOException("injected append failure")
  }

  private def staging(t: SyntheticTreePaths, n: Int) =
    t.reportDir.getParent.resolve(
      Runner.StagingPrefix + Digests.sha256Hex(Files.readAllBytes(t.authorization)).take(16) +
        "-" + AttemptLog.dirName(n)
    )

  private def names(dir: Path): Vector[String] = {
    val s = Files.list(dir)
    try s.toArray.toVector.map(_.asInstanceOf[Path].getFileName.toString).sorted
    finally s.close()
  }

  // ---- Item 1: the held-out label (EV R7 §9 items 1 and 3, §11 E1) -----------------------------

  private def withHeldOut(t: SyntheticTreePaths, first: Option[String], tuning: Boolean): Unit =
    SyntheticTree.rewriteAuthorization(
      t,
      _.copy(heldOutResultFreezeSha256 = Some(first), labelsSeenDuringTuning = Some(tuning))
    )

  /** Runs evaluate mode on a REAL-classed SYN tree; returns the outcome, the markdown and JSON. */
  private def evaluated(first: Option[String], tuning: Boolean) = {
    val (t, constants) = realTree()
    withHeldOut(t, first, tuning)
    val o = run(t, new EvaluationSession(Mode.Evaluate, constants), AttemptFaults.None)
    assert(o.completed, o.details.mkString("; "))
    (t, text(t.reportDir.resolve(Runner.ReportMarkdown)), jsonReport(t))
  }

  private val other = Digests.sha256Hex("SYN-first-published-freeze")

  /** True when a report carries a "not held-out" label of EV §9 items 1 or 3, or the banner that
    * introduces them. (The fixed tuning-proposals text mentions "not held-out (EV §9)".)
    */
  private def hasLabel(md: String): Boolean =
    md.contains("not held-out (report under") || md.contains(
      HeldOutStatus.LabelsSeenDuringTuning
    ) ||
      md.contains(Report.NotHeldOutBanner)

  test("item 1: null and false gives the banner that states the R7 rule, and no other label") {
    val (_, md, js) = evaluated(None, tuning = false)
    assert(md.contains(Report.HeldOutBanner) && !hasLabel(md))
    assert(js("banner").str == Report.HeldOutBanner && js("heldOut")("heldOutCandidate").bool)
    assert(js("heldOut")("labels").arr.isEmpty && !js("heldOut")("labelsSeenDuringTuning").bool)
  }

  test("item 1: a first report under another freeze manifest gives EV §9 item 1's exact label") {
    val (t, md, js) = evaluated(Some(other), tuning = false)
    val own = freezeSha(t)
    val label = "not held-out (report under freeze manifest " + own +
      ", published after the held-out result under freeze manifest " + other + ")"
    assert(HeldOutStatus.laterReport(own, other) == label)
    assert(md.contains(label) && md.contains(Report.NotHeldOutBanner))
    assert(!md.contains(Report.HeldOutBanner) && !md.contains("HELD-OUT EVALUATION"))
    assert(js("banner").str == Report.NotHeldOutBanner)
    assert(js("heldOut")("labels").arr.map(_.str) == Seq(label))
    assert(js("heldOut")("heldOutResultFreezeSha256").str == other)
    assert(!js("heldOut")("heldOutCandidate").bool)
  }

  test("item 1: labels seen during tuning adds §9 item 3's label and never the held-out banner") {
    val (_, md, js) = evaluated(None, tuning = true)
    assert(md.contains("not held-out (labels seen during tuning)"))
    assert(!md.contains(Report.HeldOutBanner))
    assert(js("heldOut")("labels").arr.map(_.str) == Seq(HeldOutStatus.LabelsSeenDuringTuning))
    val (t2, md2, js2) = evaluated(Some(other), tuning = true)
    val both = Seq(
      HeldOutStatus.laterReport(freezeSha(t2), other),
      "not held-out (labels seen during tuning)"
    )
    assert(js2("heldOut")("labels").arr.map(_.str) == both)
    assert(both.forall(md2.contains) && !md2.contains(Report.HeldOutBanner))
  }

  test(
    "item 1: the first report under this freeze manifest refuses at E2, before any return file"
  ) {
    val (t, constants) = realTree()
    withHeldOut(t, Some(freezeSha(t)), tuning = false)
    val session = new EvaluationSession(Mode.Evaluate, constants)
    val o = run(t, session, AttemptFaults.None)
    assert(o.status == 1 && o.codes == Vector(Codes.HeldOutSameFreeze -> 1))
    assert(o.step.contains("E2") && !o.labelsRead)
    assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")))
    assert(kinds(t) == Vector("reserved", "end") && events(t).last("step").str == "E2")
    assert(events(t).last("refusalCodes")(Codes.HeldOutSameFreeze).num == 1)
    assert(!Files.exists(t.reportDir))
  }

  test("item 1: evaluate mode requires both members; synthetic mode is unaffected") {
    val (t, constants) = realTree()
    SyntheticTree.rewriteAuthorization(
      t,
      _.copy(heldOutResultFreezeSha256 = None, labelsSeenDuringTuning = None)
    )
    val session = new EvaluationSession(Mode.Evaluate, constants)
    val o = run(t, session, AttemptFaults.None)
    assert(o.codes == Vector(Codes.AuthorizationInvalid -> 1) && o.step.contains("E2"))
    assert(o.details.exists(_.contains("labelsSeenDuringTuning")))
    assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")))
    // Synthetic-label test mode: no members, or members naming this freeze, still complete with
    // the SYNTHETIC heading and no held-out member in the JSON.
    val u = synTree()
    SyntheticTree.rewriteAuthorization(
      u,
      _.copy(heldOutResultFreezeSha256 = None, labelsSeenDuringTuning = None)
    )
    assert(synth(u).completed)
    val js = jsonReport(u)
    assert(js("banner").str == Report.SyntheticBanner && !js.obj.contains("heldOut"))
    val v = synTree()
    withHeldOut(v, Some(freezeSha(v)), tuning = true)
    assert(synth(v).completed)
    assert(!hasLabel(text(v.reportDir.resolve(Runner.ReportMarkdown))))
  }

  // ---- Item 5: the freeze manifest against the runs, at E2 (record 682 R7-F1) ------------------

  test("item 5: every run hash that differs from the freeze manifest refuses at E2, logged") {
    val cases = Vector(
      "decisionFiles" -> Codes.DecisionFilesMismatch,
      "dcSha256" -> Codes.DecisionRunInvalid,
      "runOutcomeSha256" -> Codes.RunOutcomeInvalid,
      "j11CompletionSha256" -> Codes.J11Invalid
    )
    cases.foreach { case (key, code) =>
      val t = synTree()
      val v = ujson.read(Files.readAllBytes(t.freeze))
      val b = v("sets")(0)("binding")
      if (key == "decisionFiles") b("decisionFiles")(0)("sha256") = "0" * 64
      else b(key) = "0" * 64
      val bytes = utf8(ujson.write(v, indent = 2))
      Files.write(t.freeze, bytes)
      SyntheticTree.rewriteAuthorization(t, _.copy(freezeManifestSha256 = Digests.sha256Hex(bytes)))
      val session = new EvaluationSession(Mode.Synthetic)
      val o = run(t, session, AttemptFaults.None)
      assert(o.status == 1 && o.codes.map(_._1).contains(code), key + ": " + o.codes)
      assert(o.step.contains("E2") && !o.labelsRead, key)
      assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")), key)
      assert(kinds(t) == Vector("reserved", "end"), key)
      val end = events(t).last
      assert(end("step").str == "E2" && end("outcome").str == "REFUSED", key)
      assert(end("refusalCodes").obj.contains(code), key)
      val (_, _, err) = EvaluationCli.console(o)
      assert(err.endsWith("attempt 1 REFUSED at E2; labels read: false"), key)
    }
  }

  test("item 5: a package-entries defect stays an E3 refusal") {
    val t = synTree()
    Files.write(t.packageEntries, Files.readAllBytes(t.packageEntries) ++ utf8(" "))
    val o = synth(t)
    assert(o.codes.map(_._1) == Vector(Codes.PackageEntriesInvalid) && o.step.contains("E3"))
  }

  // ---- Item 3: the lock, held to the end through one channel, across processes ----------------

  private lazy val probe: Path = write(
    freshDir("o681-probe-").resolve("LockProbe.java"),
    utf8(
      """import java.nio.channels.FileChannel;
        |import java.nio.channels.FileLock;
        |import java.nio.file.Paths;
        |import java.nio.file.StandardOpenOption;
        |
        |public class LockProbe {
        |  public static void main(String[] a) throws Exception {
        |    try (FileChannel ch = FileChannel.open(Paths.get(a[0]), StandardOpenOption.READ,
        |        StandardOpenOption.WRITE)) {
        |      FileLock l = ch.tryLock(0L, Long.MAX_VALUE, false);
        |      System.out.println(l == null ? "DENIED" : "GRANTED");
        |      if (l != null) l.release();
        |    }
        |  }
        |}
        |""".stripMargin
    )
  )

  /** Another JVM process tries the lock on `log`; returns its verdict. */
  private def probeLock(log: Path): String = {
    val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString
    val p = new ProcessBuilder(java, probe.toString, log.toString).redirectErrorStream(true).start()
    assert(p.waitFor(180, TimeUnit.SECONDS), "the lock probe did not finish")
    val out = new String(p.getInputStream.readAllBytes(), StandardCharsets.UTF_8).trim
    assert(p.exitValue == 0, out)
    out.split("\n").last.trim
  }

  test("item 3: another process is denied the lock at the published append; granted after") {
    val t = synTree()
    var verdict = Option.empty[String]
    val faults = new AttemptFaults {
      override def beforeAppend(kind: String): Unit =
        if (kind == AttemptLog.Kinds.Published) verdict = Some(probeLock(logPath(t)))
    }
    val o = synth(t, faults)
    assert(o.completed, o.details)
    // The read-back of publication step 3 came before this append: had it closed another channel
    // on the log, the process's POSIX lock would be gone and the probe would be granted.
    assert(verdict.contains("DENIED"), verdict)
    assert(probeLock(logPath(t)) == "GRANTED")
  }

  // ---- Item 3: branches of the path checks and the reservation ---------------------------------

  test("item 3: PRIVATE_DIR_NAME_EXISTS_AT_CREATE refuses on the console and creates nothing") {
    val t = synTree()
    val faults = new AttemptFaults {
      override def at(point: String): Unit =
        if (point == AttemptFaults.Points.CreatePrivateDir) Files.createDirectory(t.privateDir)
    }
    val o = synth(t, faults)
    assert(o.codes == Vector(Codes.PrivateCreatedConcurrently -> 1) && o.attempt.isEmpty)
    assert(names(t.privateDir).isEmpty)
    assert(
      EvaluationCli.console(o) ==
        (1, "", "REFUSED\n" + Codes.PrivateCreatedConcurrently + " 1\nno attempt reserved")
    )
    // A retry finds the directory present and empty, and completes.
    assert(synth(t).completed)
  }

  test("item 3: ATTEMPT_LOG_OPEN_FAILED refuses on the console when the open itself fails") {
    val t = synTree()
    // The private directory, just created, is removed before the open, so the open fails.
    val faults = new AttemptFaults {
      override def at(point: String): Unit =
        if (point == AttemptFaults.Points.OpenLog) Files.delete(t.privateDir)
    }
    val o = synth(t, faults)
    assert(o.codes == Vector(Codes.LogOpenFailed -> 1) && o.attempt.isEmpty)
    assert(!Files.exists(t.privateDir))
    assert(synth(t).completed)
  }

  test("item 3: ATTEMPT_DIR_CREATE_FAILED refuses without reserving, then an orphan is tolerated") {
    val t = synTree()
    val faults = new AttemptFaults {
      override def at(point: String): Unit =
        if (point == AttemptFaults.Points.CreateAttemptDir)
          Files.createDirectory(t.privateDir.resolve("attempt-001"))
    }
    val o = synth(t, faults)
    assert(o.codes == Vector(Codes.AttemptDirCreateFailed -> 1) && o.attempt.isEmpty)
    assert(Files.size(logPath(t)) == 0L)
    // The empty attempt-001 left by the other creator is an interrupted reservation.
    val retry = synth(t)
    assert(retry.completed && retry.attempt.contains(2))
    assert(jsonReport(t)("attempts").arr(0)("outcome").str == "interrupted reservation")
  }

  // ---- Item 3: publication refusals and the staging removal ------------------------------------

  private def onStagingWrite(name: String)(f: () => Unit) = new AttemptFaults {
    override def beforeWrite(n: String): Unit = if (n == "staging/" + name) f()
  }

  test("item 3: PUBLICATION_FILE_SET_DIFFERS when a staged copy changes; staging removed") {
    val t = synTree()
    val faults = onStagingWrite(Runner.ReportJson) { () =>
      Files.write(staging(t, 1).resolve(Runner.ReportMarkdown), utf8("changed"))
    }
    val o = synth(t, faults)
    assert(o.status == 1 && o.codes == Vector(Codes.PublicationFileSet -> 1) && o.errorCode.isEmpty)
    assert(!Files.exists(staging(t, 1)) && !Files.exists(t.reportDir))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
    assert(synth(t).completed)
    assert(jsonReport(t)("attempts").arr(0)("publication").str == "completed, not published")
  }

  test(
    "item 3: an entry the attempt did not copy: FILE_SET_DIFFERS and the staging-removal error"
  ) {
    val t = synTree()
    val faults = onStagingWrite(Runner.ReportJson) { () =>
      Files.write(staging(t, 1).resolve("extra.txt"), utf8("x"))
    }
    val o = synth(t, faults)
    assert(o.status == 3 && o.codes == Vector(Codes.PublicationFileSet -> 1))
    assert(o.errorCode.contains(Codes.ErrorStagingRemoval))
    // Removal stops: everything stays in place, and nothing reaches the report location.
    assert(names(staging(t, 1)) == Vector(Runner.ReportJson, Runner.ReportMarkdown, "extra.txt"))
    assert(!Files.exists(t.reportDir) && kinds(t) == Vector("reserved", "opened", "end"))
    assert(
      EvaluationCli.console(o)._3 ==
        "FAILED\n" + Codes.PublicationFileSet + " 1\n" + Codes.ErrorStagingRemoval +
        "\nattempt 1 FAILED at E7; labels read: true"
    )
  }

  test("item 3: PUBLICATION_REPORT_LOCATION_EXISTS when the location appears; staging removed") {
    val t = synTree()
    val faults = onStagingWrite(Runner.ReportJson)(() => Files.createDirectory(t.reportDir))
    val o = synth(t, faults)
    assert(o.status == 1 && o.codes == Vector(Codes.PublicationReportExists -> 1))
    assert(!Files.exists(staging(t, 1)) && names(t.reportDir).isEmpty)
    assert(kinds(t) == Vector("reserved", "opened", "end"))
  }

  test("I3: a partial copy is removed with the staging directory, its name recorded first") {
    val t = synTree()
    val faults = onStagingWrite(Runner.ReportJson) { () =>
      Files.write(staging(t, 1).resolve(Runner.ReportJson), utf8("{\"partial"))
      throw new java.io.IOException("injected failure during the copy")
    }
    val o = synth(t, faults)
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorPublication) && o.codes.isEmpty)
    assert(!Files.exists(staging(t, 1)) && !Files.exists(t.reportDir))
  }

  // ---- Item 3: a failed `end` append (E3, E4, E7) and a failed `published` append -------------

  test("item 3: a failed end append at E3 ends the attempt; it is listed as interrupted") {
    val t = synTree()
    Files.createDirectory(t.reportDir)
    val o = synth(t, failOn(AttemptLog.Kinds.End))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorLogAppend) && o.step.contains("E3"))
    assert(kinds(t) == Vector("reserved"))
    Files.delete(t.reportDir)
    assert(synth(t).completed)
    val first = jsonReport(t)("attempts").arr(0)
    assert(first("outcome").str == "interrupted" && !first("labelsRead").bool)
  }

  test("item 3: a failed end append at E4 counts as labels read (an opened event exists)") {
    val t = synTree()
    val good = Files.readAllBytes(t.returnFile)
    Files.write(t.returnFile, good ++ utf8("\n"))
    val o = synth(t, failOn(AttemptLog.Kinds.End))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorLogAppend) && o.step.contains("E4"))
    assert(kinds(t) == Vector("reserved", "opened"))
    Files.write(t.returnFile, good)
    assert(synth(t).completed)
    val first = jsonReport(t)("attempts").arr(0)
    assert(first("outcome").str == "interrupted" && first("labelsRead").bool)
  }

  test("item 3: a failed completed end append at E7 writes no report") {
    val t = synTree()
    val o = synth(t, failOn(AttemptLog.Kinds.End))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorLogAppend) && o.step.contains("E7"))
    assert(kinds(t) == Vector("reserved", "opened"))
    assert(!Files.exists(t.privateDir.resolve("attempt-001/report")) && !Files.exists(t.reportDir))
  }

  test("item 3: a failed published append after the rename leaves the published-report residual") {
    val t = synTree()
    val o = synth(t, failOn(AttemptLog.Kinds.Published))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorLogAppend))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
    assert(!Files.exists(staging(t, 1)))
    // The report is published and names its publisher; its files equal the attempt's report/.
    Vector(Runner.ReportMarkdown, Runner.ReportJson).foreach { n =>
      assert(
        Files
          .readAllBytes(t.reportDir.resolve(n))
          .sameElements(
            Files.readAllBytes(t.privateDir.resolve("attempt-001/report").resolve(n))
          )
      )
    }
    assert(jsonReport(t)("attempts").arr.last("publication").str == "publishing: this report")
    // A later attempt is refused at E3.
    assert(synth(t).codes == Vector(Codes.ReportLocationExists -> 1))
  }

  // ---- Item 3: the main Throwable catch and the uncaught-exception handler --------------------

  private def capture(f: (PrintStream, PrintStream) => Int): (Int, String, String) = {
    val out = new ByteArrayOutputStream()
    val err = new ByteArrayOutputStream()
    val status = f(new PrintStream(out, true, "UTF-8"), new PrintStream(err, true, "UTF-8"))
    (status, out.toString("UTF-8"), err.toString("UTF-8"))
  }

  test("item 3: main's top-level catch turns every Throwable into an error code only") {
    Vector[(Throwable, String)](
      new RuntimeException("/secret/path card 001") -> Codes.ErrorInternal,
      new java.io.IOException("/secret/path") -> Codes.ErrorIo,
      new OutOfMemoryError("/secret/path") -> Codes.ErrorVirtualMachine,
      new AssertionError("card 001") -> Codes.ErrorInternal
    ).foreach { case (thrown, code) =>
      val (status, out, err) =
        capture((o, e) => EvaluationCli.mainStatus(Vector("evaluate"), _ => throw thrown, o, e))
      assert(status == 3 && out.isEmpty && err == "FAILED\n" + code + "\n", thrown.toString)
    }
    // The real command table through the same body.
    val (s, out, err) =
      capture((o, e) => EvaluationCli.mainStatus(Vector("help"), EvaluationCli.run, o, e))
    assert(s == 0 && out == EvaluationCli.Help + "\n" && err.isEmpty)
  }

  test("item 3: the default uncaught-exception handler prints the code only, then halts with 3") {
    val err = new ByteArrayOutputStream()
    val halted = new AtomicInteger(-1)
    val handler = EvaluationCli.uncaughtHandler(new PrintStream(err, true, "UTF-8"), halted.set)
    var root = Thread.currentThread.getThreadGroup
    while (root.getParent != null) root = root.getParent
    val previous = Thread.getDefaultUncaughtExceptionHandler
    Thread.setDefaultUncaughtExceptionHandler(handler)
    try {
      // A thread in a group directly under the root group, with no handler of its own, so the
      // runtime dispatches to the default handler.
      val group = new ThreadGroup(root, "o681-uncaught")
      val body = new Runnable {
        def run(): Unit = throw new IllegalStateException("/secret/path card 001")
      }
      val th = new Thread(group, body)
      th.start()
      th.join(30000)
    } finally Thread.setDefaultUncaughtExceptionHandler(previous)
    assert(halted.get == 3)
    assert(err.toString("UTF-8") == "FAILED\n" + Codes.ErrorUncaught + "\n")
  }
}
