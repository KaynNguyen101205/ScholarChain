package scholarchain.evaluation

import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite

import TestSupport.*

/** Work order 643 items 1 to 5 and EV R7 §5: the path checks in three parts, the one channel and
  * its lock, the reservation, the attempt log's events, torn lines and orphans, the FAILED path
  * under injected failures, and publication through a staging directory.
  */
class AttemptLogSpec extends AnyFunSuite {

  private def tree(): SyntheticTreePaths =
    SyntheticTree.write(freshDir("alog-")).fold(m => fail(m), identity)

  private def synth(t: SyntheticTreePaths, faults: AttemptFaults = AttemptFaults.None) =
    Runner.fromFiles(
      new EvaluationSession(Mode.Synthetic),
      t.authorization,
      t.freeze,
      t.repoRoot,
      t.reportDir,
      faults
    )

  private def logPath(t: SyntheticTreePaths) = t.privateDir.resolve(AttemptLog.FileName)

  private def lines(t: SyntheticTreePaths): Vector[String] =
    if (!Files.exists(logPath(t))) Vector.empty
    else
      new String(Files.readAllBytes(logPath(t)), StandardCharsets.UTF_8)
        .split("\n", -1)
        .toVector
        .dropRight(1)

  private def events(t: SyntheticTreePaths): Vector[ujson.Value] =
    lines(t).flatMap(l => scala.util.Try(ujson.read(l)).toOption)

  private def kinds(t: SyntheticTreePaths) = events(t).map(e => e("event").str)

  private def authSha(t: SyntheticTreePaths) =
    Digests.sha256Hex(Files.readAllBytes(t.authorization))

  private def append(p: Path, s: String): Unit =
    Files.write(p, utf8(s), StandardOpenOption.APPEND)

  private def failOn(kind: String = "", name: String = "") = new AttemptFaults {
    override def beforeAppend(k: String): Unit =
      if (k == kind) throw new java.io.IOException("injected append failure")
    override def beforeWrite(n: String): Unit =
      if (n == name) throw new java.io.IOException("injected write failure")
  }

  private def jsonReport(t: SyntheticTreePaths) =
    ujson.read(Files.readAllBytes(t.reportDir.resolve(Runner.ReportJson)))

  // ---- Events ------------------------------------------------------------------------------------

  test("every event has the common fields; codes and counts only, no card or ID") {
    val t = tree()
    assert(synth(t).completed)
    val es = events(t)
    assert(kinds(t) == Vector("reserved", "opened", "end", "published"))
    es.foreach { e =>
      assert(e("attempt").num == 1 && e("utc").str.endsWith("Z"))
      assert(e("authorizationSha256").str == authSha(t))
      assert(Digests.isHex64(e("freezeManifestSha256").str))
    }
    assert(es.head("mode").str == "synthetic" && es.head("tornLines").arr.isEmpty)
    val text = lines(t).mkString("\n")
    assert(!text.contains("mc1:") && !text.contains("card") && !text.contains("SYN note"))
    // Every line decodes strictly.
    assert(lines(t).forall(l => AttemptLog.decode(utf8(l)).isDefined))
  }

  test("N2: a hash mismatch logs opened with the observed SHA-256 and refuses before parsing") {
    val t = tree()
    val good = Files.readAllBytes(t.returnFile)
    val bad = good ++ utf8("\n")
    Files.write(t.returnFile, bad)
    val session = new EvaluationSession(Mode.Synthetic)
    val o = Runner.fromFiles(session, t.authorization, t.freeze, t.repoRoot, t.reportDir)
    assert(o.status == 1 && o.codes == Vector(Codes.ReturnHashMismatch -> 1))
    assert(!o.labelsRead && !session.labelsWereRead)
    assert(!session.events.exists(_.startsWith("LABELS_READ")))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
    val opened = events(t)(1)
    assert(opened("observedSha256").str == Digests.sha256Hex(bad))
    assert(opened("authorizedSha256").str == Digests.sha256Hex(good) && !opened("match").bool)
    val end = events(t)(2)
    assert(end("outcome").str == "REFUSED" && end("step").str == "E4" && !end("labelsRead").bool)
    assert(
      end("refusalCodes").obj.toMap.map { case (k, v) => k -> v.num } ==
        Map(Codes.ReturnHashMismatch -> 1.0)
    )
    assert(end("errorCode").isNull)
    // The retry under the same authorization completes, and both attempts are listed.
    Files.write(t.returnFile, good)
    assert(synth(t).completed)
    val listed = jsonReport(t)("attempts").arr
    assert(listed.map(_("outcome").str) == Seq("REFUSED", "COMPLETED"))
    assert(listed(0)("returnFiles")(0)("observedSha256").str == "SYN-" + Digests.sha256Hex(bad))
  }

  test("N2(a): a refusal before reservation is console-only and appends nothing") {
    val t = tree()
    SyntheticTree.rewriteAuthorization(
      t,
      a => a.copy(privateOutputDir = t.goldRoot.resolve("p").toString)
    )
    val o = synth(t)
    assert(o.attempt.isEmpty && o.codes == Vector(Codes.PrivateNearGold -> 1))
    assert(!Files.exists(t.goldRoot.resolve("p")) && !Files.exists(t.privateDir))
    assert(
      EvaluationCli.console(o) ==
        (1, "", "REFUSED\n" + Codes.PrivateNearGold + " 1\nno attempt reserved")
    )
  }

  // ---- The lock and the one channel ----------------------------------------------------------------

  test("N4: a second invocation refuses when it cannot take the lock, and touches nothing") {
    val t = tree()
    Files.createDirectories(t.privateDir)
    val ch = FileChannel.open(
      logPath(t),
      StandardOpenOption.CREATE,
      StandardOpenOption.READ,
      StandardOpenOption.WRITE
    )
    val lock = ch.lock()
    try {
      val o = synth(t)
      assert(o.codes == Vector(Codes.LockNotGranted -> 1) && o.attempt.isEmpty)
      assert(Files.size(logPath(t)) == 0L)
      assert(Files.list(t.privateDir).count() == 1L)
    } finally {
      lock.release()
      ch.close()
    }
    assert(synth(t).completed)
  }

  test("part 2: a log that is not a regular file, or a private name that is not a directory") {
    val t = tree()
    Files.createDirectories(logPath(t))
    assert(synth(t).codes == Vector(Codes.LogNotRegular -> 1))
    val u = tree()
    Files.createDirectories(u.privateDir)
    Files.createSymbolicLink(logPath(u), u.root.resolve("elsewhere.jsonl"))
    assert(synth(u).codes == Vector(Codes.LogNotRegular -> 1))
    assert(!Files.exists(u.root.resolve("elsewhere.jsonl")))
    // Review 662 INFO I1: a dangling link at the private directory's name refuses.
    val v = tree()
    Files.createSymbolicLink(v.privateDir, v.root.resolve("absent"))
    assert(synth(v).codes == Vector(Codes.PrivateNotDirectory -> 1))
    assert(!Files.exists(v.root.resolve("absent")))
  }

  // ---- Contents: torn lines, foreign lines, orphans ---------------------------------------------

  test("a torn tail is terminated and recorded at reservation, then tolerated") {
    val t = tree()
    Files.write(t.returnFile, Files.readAllBytes(t.returnFile) ++ utf8("x"))
    assert(synth(t).status == 1)
    append(logPath(t), "{\"event\":\"end\",\"attem")
    val before = lines(t).size
    Files.write(t.returnFile, Files.readAllBytes(t.returnFile).dropRight(1))
    val o = synth(t)
    assert(o.completed, o.details)
    val reserved = events(t).filter(_("event").str == "reserved").last
    assert(reserved("attempt").num == 2)
    assert(reserved("tornLines").arr.map(_.num.toInt) == Seq(before + 1))
    assert(jsonReport(t)("attemptLogTornLines").arr.map(_.num.toInt) == Seq(before + 1))
    // A later attempt still passes the contents rule (the torn line is recorded).
    assert(synth(t).codes == Vector(Codes.ReportLocationExists -> 1))
  }

  test("an unparseable complete line: tolerated in the trailing run, refused when unrecorded") {
    val t = tree()
    Files.write(t.returnFile, Files.readAllBytes(t.returnFile) ++ utf8("x"))
    assert(synth(t).status == 1)
    append(logPath(t), "not json\n")
    val o = synth(t)
    assert(o.attempt.contains(2))
    assert(events(t).filter(_("event").str == "reserved").last("tornLines").arr.size == 1)
    // Not recorded and not trailing: refuses.
    val u = tree()
    Files.write(u.returnFile, Files.readAllBytes(u.returnFile) ++ utf8("x"))
    assert(synth(u).status == 1)
    val text = new String(Files.readAllBytes(logPath(u)), StandardCharsets.UTF_8)
    val first = text.indexOf('\n') + 1
    Files.write(logPath(u), utf8(text.substring(0, first) + "garbage\n" + text.substring(first)))
    assert(synth(u).codes == Vector(Codes.LogUnrecordedTornLine -> 1))
  }

  test("a line from another authorization or freeze manifest refuses") {
    val t = tree()
    Files.write(t.returnFile, Files.readAllBytes(t.returnFile) ++ utf8("x"))
    assert(synth(t).status == 1)
    val other = AttemptLog.Reserved(
      AttemptLog.Common(9, "2026-11-11T00:00:00Z", Digests.sha256Hex("other"), "0" * 64),
      "synthetic",
      Vector.empty
    )
    append(logPath(t), new String(AttemptLog.encode(other), StandardCharsets.UTF_8))
    assert(synth(t).codes == Vector(Codes.LogForeignLine -> 1))
  }

  test("orphans: an empty one is an interrupted reservation; a non-empty one refuses") {
    val t = tree()
    Files.createDirectories(t.privateDir.resolve("attempt-001"))
    val o = synth(t)
    assert(o.completed && o.attempt.contains(2))
    val listed = jsonReport(t)("attempts").arr
    assert(listed.map(_("outcome").str) == Seq("interrupted reservation", "COMPLETED"))
    val u = tree()
    write(u.privateDir.resolve("attempt-001/x"), utf8("x"))
    assert(synth(u).codes == Vector(Codes.OrphanNotEmpty -> 1))
  }

  test("reservation: an attempt number above 999 refuses without reserving") {
    val t = tree()
    Files.createDirectories(t.privateDir.resolve("attempt-999"))
    val o = synth(t)
    assert(o.codes == Vector(Codes.AttemptLimit -> 1) && o.attempt.isEmpty)
    assert(Files.size(logPath(t)) == 0L)
  }

  // ---- The FAILED path (work order 643 item 3) ---------------------------------------------------

  test(
    "N3: an injected I/O failure ends FAILED, tracks what was written, and never blocks a retry"
  ) {
    val t = tree()
    val o = synth(t, failOn(name = PrivateOutputs.JoinedFile))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorIo) && o.labelsRead)
    val end = events(t).last
    assert(end("event").str == "end" && end("outcome").str == "FAILED")
    assert(end("step").str == "E7" && end("errorCode").str == Codes.ErrorIo)
    assert(end("labelsRead").bool)
    val tracked = end("privateOutputs").obj.toMap.map { case (k, v) => k -> v.str }
    assert(tracked.keySet == Set("attempt-001/" + PrivateOutputs.ErrorFile))
    tracked.foreach { case (rel, sha) =>
      assert(Digests.sha256Hex(Files.readAllBytes(t.privateDir.resolve(rel))) == sha)
    }
    // Atomic writes: the failed file does not exist, and no temporary file is left.
    val names = Files.list(t.privateDir.resolve("attempt-001")).toArray.map(_.toString)
    assert(names.toVector.map(_.split('/').last) == Vector(PrivateOutputs.ErrorFile))
    assert(!Files.exists(t.reportDir))
    val (status, out, err) = EvaluationCli.console(o)
    assert(status == 3 && out.isEmpty)
    assert(err == "FAILED\n" + Codes.ErrorIo + "\nattempt 1 FAILED at E7; labels read: true")
    // The retry under the same authorization completes and lists attempt 1 as FAILED.
    assert(synth(t).completed)
    val listed = jsonReport(t)("attempts").arr
    assert(listed(0)("outcome").str == "FAILED" && listed(0)("errorCode").str == Codes.ErrorIo)
  }

  test("N3: a failure writing a report leaves the attempt completed, not published") {
    val t = tree()
    val o = synth(t, failOn(name = Runner.ReportJson))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorIo))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
    assert(events(t).last("outcome").str == "COMPLETED")
    assert(!Files.exists(t.reportDir))
    assert(synth(t).completed)
    val listed = jsonReport(t)("attempts").arr
    assert(listed(0)("publication").str == "completed, not published")
    assert(listed(1)("publication").str == "publishing: this report")
  }

  test("a failed append ends the attempt at once: no further append, then listed as interrupted") {
    val t = tree()
    val o = synth(t, failOn(kind = AttemptLog.Kinds.Opened))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorLogAppend))
    assert(kinds(t) == Vector("reserved"))
    assert(synth(t).completed)
    val listed = jsonReport(t)("attempts").arr
    assert(listed(0)("outcome").str == "interrupted" && !listed(0)("labelsRead").bool)
    // A failed reserved append leaves an empty orphan: an interrupted reservation.
    val u = tree()
    assert(
      synth(u, failOn(kind = AttemptLog.Kinds.Reserved)).errorCode.contains(Codes.ErrorLogAppend)
    )
    assert(lines(u).isEmpty && Files.isDirectory(u.privateDir.resolve("attempt-001")))
    assert(synth(u).completed)
    assert(jsonReport(u)("attempts").arr(0)("outcome").str == "interrupted reservation")
  }

  // ---- Publication ---------------------------------------------------------------------------------

  private def stagingOf(t: SyntheticTreePaths, n: Int) =
    t.reportDir.getParent.resolve(
      Runner.StagingPrefix + authSha(t).take(16) + "-" + AttemptLog.dirName(n)
    )

  test("publication: a copy failure removes only this attempt's staging directory") {
    val t = tree()
    val o = synth(t, failOn(name = "staging/" + Runner.ReportJson))
    assert(o.status == 3 && o.errorCode.contains(Codes.ErrorPublication))
    assert(!Files.exists(stagingOf(t, 1)) && !Files.exists(t.reportDir))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
    assert(Files.exists(t.privateDir.resolve("attempt-001/report/" + Runner.ReportJson)))
    assert(synth(t).completed)
  }

  test("publication: an existing staging name refuses publication and is left untouched") {
    val t = tree()
    val staging = Files.createDirectory(stagingOf(t, 1))
    write(staging.resolve("keep.txt"), utf8("x"))
    val o = synth(t)
    assert(o.status == 1 && o.codes == Vector(Codes.PublicationStagingExists -> 1))
    assert(Files.exists(staging.resolve("keep.txt")) && !Files.exists(t.reportDir))
    assert(kinds(t) == Vector("reserved", "opened", "end"))
  }

  test("publication: the published files equal the attempt's report files, by SHA-256") {
    val t = tree()
    val o = synth(t)
    assert(o.completed)
    val published = events(t).last
    assert(published("event").str == "published")
    o.reportFiles.foreach { case (n, sha) =>
      assert(published("files")(n).str == sha)
      assert(Digests.sha256Hex(Files.readAllBytes(t.reportDir.resolve(n))) == sha)
      assert(
        Digests.sha256Hex(Files.readAllBytes(t.privateDir.resolve("attempt-001/report/" + n))) ==
          sha
      )
    }
  }

  // ---- Console --------------------------------------------------------------------------------------

  test("N5 and EV §5: every console line is a code, a count or the attempt line") {
    val shape =
      "^(REFUSED|FAILED|[A-Z0-9_]+ [0-9]+|ERROR_[A-Z_]+|no attempt reserved|" +
        "attempt [0-9]+ (REFUSED|FAILED) at E[2-7]; labels read: (true|false))$"
    def check(o: RunOutcome): Unit = {
      val (_, out, err) = EvaluationCli.console(o)
      assert(out.isEmpty)
      err.split("\n").foreach(l => assert(l.matches(shape), l))
    }
    val t = tree()
    val bytes = new String(Files.readAllBytes(t.returnFile), StandardCharsets.UTF_8)
      .replace(",uncertain,", ",MAYBE,")
    Files.write(t.returnFile, utf8(bytes))
    SyntheticTree.rewriteAuthorization(
      t,
      a => a.copy(sets = a.sets.map(_.copy(returnFileSha256 = Digests.sha256Hex(utf8(bytes)))))
    )
    val refused = synth(t)
    assert(refused.details.exists(_.contains("card")))
    check(refused)
    check(synth(t, failOn(name = PrivateOutputs.RefusalFile)))
    assert(Codes.ofThrowable(new OutOfMemoryError("x")) == Codes.ErrorVirtualMachine)
    assert(Codes.ofThrowable(new RuntimeException("/secret/path")) == Codes.ErrorInternal)
  }
}
