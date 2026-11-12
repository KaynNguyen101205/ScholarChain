package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import TestSupport.*

/** Order 606 (review 605) and human order 609 §4: the whole evaluate sequence on files, the
  * label-free preflight, retries and the attempt log, the issued manifest, and the report.
  */
class EvaluatePathSpec extends AnyFunSuite {

  private def tree(
      evidenceClass: String = EvidenceClasses.Synthetic,
      options: SyntheticTree.Options = SyntheticTree.Options()
  ): (SyntheticTreePaths, RealConstants) =
    SyntheticTree
      .writeWith(freshDir("tree-"), evidenceClass, options)
      .fold(m => fail(m), identity)

  private def run(t: SyntheticTreePaths, session: EvaluationSession) =
    Runner.fromFiles(session, t.authorization, t.freeze, t.repoRoot, t.reportDir)

  private def synth(t: SyntheticTreePaths) =
    Runner.syntheticFromFiles(t.authorization, t.freeze, t.repoRoot, t.reportDir)

  private def ok(o: RunOutcome): EvaluationResult = {
    assert(o.status == 0, o.details.mkString("; ") + " " + o.errorCode)
    o.result.get
  }

  private def kinds(e: Vector[String]) = e.map(_.takeWhile(_ != ' '))

  private def events(t: SyntheticTreePaths): Vector[ujson.Value] = {
    val log = t.privateDir.resolve(AttemptLog.FileName)
    if (!Files.exists(log)) Vector.empty
    else
      new String(Files.readAllBytes(log), StandardCharsets.UTF_8)
        .split("\n")
        .toVector
        .filter(_.nonEmpty)
        .map(ujson.read(_))
  }

  /** The `end` events' outcomes, in order. */
  private def ends(t: SyntheticTreePaths): Vector[String] =
    events(t).filter(_("event").str == "end").map(_("outcome").str)

  private lazy val inMemory =
    Runner.synthetic().fold(p => fail(p.map(_.detail).mkString("; ")), identity).sets.head

  // ---- Finding 2: the whole evaluate sequence, REAL-classed SYN fixture, injected constants ------

  test("evaluate mode runs end to end on a REAL-classed SYN tree under injected constants") {
    val (t, constants) = tree(EvidenceClasses.Real)
    val session = new EvaluationSession(Mode.Evaluate, constants)
    val o = run(t, session)
    val result = ok(o)
    val reportFiles = o.reportFiles
    assert(
      kinds(session.events) ==
        Vector("FREEZE_VERIFIED", "AUTHORIZATION_VERIFIED", "RETURN_FILE_HASHED", "LABELS_READ")
    )
    val set = result.sets.head
    // The same tables as the in-memory synthetic run: Dc, J10 files, run outcome, J11 membership
    // and labels all came from disk.
    Kind.ordered.foreach { k =>
      assert(
        set.kinds.find(_.kind == k).get.headline.table ==
          inMemory.kinds.find(_.kind == k).get.headline.table
      )
    }
    assert(set.cluster.map(_.table) == inMemory.cluster.map(_.table))
    assert(set.decisionTimes.contains(("2026-11-11T00:00:00Z", "2026-11-11T00:00:01Z")))
    // Private outputs under attempt-001, hashed in the report; tracked report written.
    val dir = t.privateDir.resolve("attempt-001")
    Vector(PrivateOutputs.ErrorFile, PrivateOutputs.JoinedFile, PrivateOutputs.RefusalFile)
      .foreach { n =>
        val sha = Digests.sha256Hex(Files.readAllBytes(dir.resolve(n)))
        assert(result.privateOutputs.contains(("attempt-001/" + n, sha)))
      }
    reportFiles.foreach { case (n, sha) =>
      assert(Digests.sha256Hex(Files.readAllBytes(t.reportDir.resolve(n))) == sha)
    }
    val md = new String(Files.readAllBytes(t.reportDir.resolve(Runner.ReportMarkdown)), "UTF-8")
    // Order 681 item 1: the tree's authorization records no published report and no label seen
    // during tuning, so the banner states the EV R7 §9 item 1 rule, and no "not held-out" label.
    assert(md.contains(Report.HeldOutBanner) && !md.contains("mc1:") && !md.contains("card "))
    assert(
      Report.HeldOutBanner.contains(
        "It is the held-out result only as the first report published on these 200 pairs " +
          "under any freeze manifest."
      )
    )
    assert(!md.contains("not held-out (report under") && !md.contains(Report.NotHeldOutBanner))
    assert(!md.contains(HeldOutStatus.LabelsSeenDuringTuning))
    val js = ujson.read(Files.readAllBytes(t.reportDir.resolve(Runner.ReportJson)))
    assert(js("banner").str == Report.HeldOutBanner && js("heldOut")("heldOutCandidate").bool)
    assert(js("heldOut")("labels").arr.isEmpty && js("heldOut")("heldOutResultFreezeSha256").isNull)
    // EV R7 §5: reserved, opened, end, published, each with the common fields.
    val log = events(t)
    assert(log.map(_("event").str) == Vector("reserved", "opened", "end", "published"))
    val authSha = Digests.sha256Hex(Files.readAllBytes(t.authorization))
    assert(log.forall(e => e("authorizationSha256").str == authSha && e("attempt").num == 1))
    assert(log.forall(e => e("freezeManifestSha256").str == result.freezeSha256))
    assert(log.forall(_("utc").str.endsWith("Z")))
    assert(log(1)("match").bool && log(1)("observedSha256").str == log(1)("authorizedSha256").str)
    assert(log(2)("outcome").str == "COMPLETED" && log(2)("labelsRead").bool)
    assert(log(2)("step").str == "E7" && log(2)("refusalCodes").obj.isEmpty)
    assert(log(3)("files").obj.toMap.map { case (k, v) => k -> v.str } == reportFiles.toMap)
    val logText = new String(Files.readAllBytes(t.privateDir.resolve(AttemptLog.FileName)))
    assert(!logText.contains("card") && !logText.contains("mc1:"))
    // The published files are the attempt's report/ files; no staging directory is left.
    reportFiles.foreach { case (n, sha) =>
      assert(Digests.sha256Hex(Files.readAllBytes(dir.resolve("report").resolve(n))) == sha)
    }
    val siblings = Files.list(t.reportDir.getParent).toArray.map(_.toString)
    assert(!siblings.exists(_.contains(Runner.StagingPrefix)))
    assert(Files.list(t.reportDir).count() == 2L)
  }

  test("production evaluate binds the fixed constants: the same tree is refused before labels") {
    val (t, _) = tree(EvidenceClasses.Real)
    val refused = Runner.evaluate(t.authorization, t.freeze, t.repoRoot, t.reportDir)
    val p = refused.details
    assert(refused.status == 1 && refused.step.contains("E2") && !refused.labelsRead)
    assert(refused.codes.map(_._1).distinct == Vector(Codes.FreezeInvalid))
    assert(p.contains("set b2 is missing") && p.exists(_.contains("researcher-resolution-v1")))
    assert(p.exists(_.contains("pinned prompt")))
    assert(ends(t) == Vector("REFUSED") && !Files.exists(t.reportDir))
    // No flag names constants: an extra flag is a usage error, and check-freeze uses the same
    // constants.
    assert(EvaluationCli.run(t.cliArgs("evaluate") ++ Vector("--constants", "/x"))._1 == 2)
    assert(EvaluationCli.run(t.cliArgs("evaluate"))._1 == 1)
    assert(
      EvaluationCli
        .checkFreeze(Files.readAllBytes(t.freeze), t.repoRoot)
        .exists(_.detail == "set b2 is missing")
    )
    assert(ends(t) == Vector("REFUSED", "REFUSED"))
    // The fixed constants are the EV §1.1 values.
    val f = RealConstants.Fixed
    assert(f.setB2 == "b2" && f.setFourE == "4e")
    assert(f.b2BaseRun == "run-5ab20000000000000000000000003d0a")
    assert(f.b2Membership == "6f5902db8b952bc7a248988a7dc00b1c2c1eff0b6dd0d377e49d411008430c93")
    assert(f.b2Zip == "9c632e4dbdba1a53d5e54db19162abb82ec4ed7e99937f91d01d818f2bf6e96c")
    assert(f.b2KeyLine == "0a29a47b7393ea0999deb6ba0262d03666053612e2cec312ff794703497cfd00")
    assert(f.fourEBaseRun == "run-4e000000000000000000000000000d0a")
    assert(f.fourEMembershipPrefix == "3f1e11fa" && f.fourEMembershipSuffix == "49a4")
    assert(f.rrAcceptedSha256.startsWith("d537eacd") && f.pinnedPromptSha256.startsWith("d83c7721"))
  }

  // ---- Finding 1: label-free checks first --------------------------------------------------------

  test(
    "a decision-side defect is refused before labels: no LABELS_READ, no file opened for labels"
  ) {
    val badK: PackageEntries => PackageEntries =
      pe => pe.copy(entries = pe.entries.head.copy(k = Vector("WORK", "x", "y")) +: pe.entries.tail)
    val (t, constants) = tree(EvidenceClasses.Real, SyntheticTree.Options(entriesTransform = badK))
    val session = new EvaluationSession(Mode.Evaluate, constants)
    val o = run(t, session)
    assert(o.details.head == "set SYN-b2, card 001: recomputed K or P differs")
    assert(o.codes == Vector(Codes.EntryDecisionMismatch -> 1) && o.step.contains("E3"))
    assert(!session.events.exists(_.startsWith("LABELS_READ")))
    assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")))
    assert(events(t).map(_("event").str) == Vector("reserved", "end"))
    assert(ends(t) == Vector("REFUSED") && !events(t).last("labelsRead").bool)
    // The card-level detail goes only to the private refusal list.
    val listed = Files.list(t.privateDir.resolve("attempt-001")).toArray.map(_.toString)
    assert(listed.toVector.map(_.split('/').last) == Vector(PrivateOutputs.RefusalFile))
    assert(!Files.exists(t.reportDir))
  }

  test("a mention with no J11 class is refused before labels (EV §4.3; RR §7.4)") {
    val dropped = SyntheticFixtures.mentionId("SYN-M05-dblp-slot")
    val (t, constants) =
      tree(EvidenceClasses.Real, SyntheticTree.Options(keepMembership = _ != dropped))
    val session = new EvaluationSession(Mode.Evaluate, constants)
    val o = run(t, session)
    assert(o.details.exists(_.contains("has no RR §6.1 class")))
    assert(o.codes.map(_._1) == Vector(Codes.J11Coverage))
    assert(!session.events.exists(_.startsWith("LABELS_READ")))
  }

  test("in-memory synthetic mode also runs every label-free check before labels") {
    val input = SyntheticFixtures.build()
    val e = input.entries
    val bad = e.copy(entries = e.entries.head.copy(p = Vector("x", "y")) +: e.entries.tail)
    val bytes = PackageEntries.bytes(bad)
    val auth = input.authorization.copy(sets =
      input.authorization.sets.map(_.copy(packageEntriesSha256 = Digests.sha256Hex(bytes)))
    )
    val session = new EvaluationSession(Mode.Synthetic)
    val p = Runner
      .syntheticIn(session, input.copy(entriesBytes = bytes, authorization = auth))
      .left
      .toOption
      .get
    assert(p.map(_.detail) == Vector("set SYN-b2, card 001: recomputed K or P differs"))
    assert(!session.events.exists(_.startsWith("LABELS_READ")))
  }

  test("E3: anything at the report location refuses before labels, and the refusal is logged") {
    def check(prepare: SyntheticTreePaths => Unit) = {
      val (t, constants) = tree(EvidenceClasses.Real)
      prepare(t)
      val session = new EvaluationSession(Mode.Evaluate, constants)
      val o = run(t, session)
      assert(o.codes == Vector(Codes.ReportLocationExists -> 1) && o.step.contains("E3"))
      assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")))
      assert(events(t).map(_("event").str) == Vector("reserved", "end"))
    }
    check(t => Files.createDirectory(t.reportDir))
    check(t => write(t.reportDir, utf8("{}")))
    check(t => Files.createSymbolicLink(t.reportDir, t.root.resolve("absent-target")))
  }

  // ---- Finding 3: sensitivity degrades; card numbers only in the private refusal list -----------

  private val offRange = SyntheticFixtures.Pairs
    .find(_.name == "SYN-W06")
    .get
    .copy(name = "SYN-W15", w = 30L)

  test("a sensitivity self-check failure degrades to not computed, never refusing the headline") {
    val (t, _) = tree(options = SyntheticTree.Options(pairs = SyntheticFixtures.Pairs :+ offRange))
    val result = ok(synth(t))
    val set = result.sets.head
    assert(set.grid.find(_._1 == Kind.Work).get._2.left.toOption.get.contains("failed on 1 of 15"))
    assert(set.grid.find(_._1 == Kind.Mention).get._2.isRight)
    assert(set.kinds.find(_.kind == Kind.Work).get.headline.table.total == 15)
    val card = SyntheticFixtures.Pairs.size + 1
    assert(
      set.refusals.nonEmpty && set.refusals.forall(_.startsWith(f"set SYN-b2, card $card%03d"))
    )
    val refusals = new String(
      Files.readAllBytes(t.privateDir.resolve("attempt-001").resolve(PrivateOutputs.RefusalFile)),
      StandardCharsets.UTF_8
    )
    assert(refusals.contains(f"card $card%03d"))
    Vector(Runner.ReportMarkdown, Runner.ReportJson).foreach { n =>
      val text = new String(Files.readAllBytes(t.reportDir.resolve(n)), StandardCharsets.UTF_8)
      assert(!text.contains("card ") && !text.contains("mc1:"), n)
      assert(text.contains("Not computed") || text.contains("notComputed"), n)
    }
  }

  test("cluster-level not-computed text is count-only; its card lines are separate") {
    val pairs = Runner.synthetic().toOption.get.sets.head.pairs
    val nc = ClusterLevel.table(pairs, Map.empty).left.toOption.get
    assert(!nc.reason.contains("card") && nc.reason.startsWith("10 of 10"))
    assert(nc.cardLines.size == 10 && nc.cardLines.forall(_.contains("card ")))
  }

  // ---- Human order 609 §4: retries and the attempt log ----------------------------------------------

  test("a refused attempt can be retried under the same authorization; every attempt is logged") {
    val (t, _) = tree()
    val rrc = t.j11RunDir.resolve(ResolutionRunCompletion.FileName)
    val aside = t.root.resolve("rrc-aside.json")
    Files.move(rrc, aside)
    val first = synth(t)
    assert(
      first.status == 1 && first.attempt.contains(1) && first.codes.head._1 == Codes.J11Invalid
    )
    Files.move(aside, rrc)
    val second = synth(t)
    assert(ok(second).attempt.contains(2))
    assert(ends(t) == Vector("REFUSED", "COMPLETED"))
    assert(events(t).map(_("attempt").num.toInt).distinct == Vector(1, 2))
    assert(events(t).map(_("authorizationSha256").str).distinct.size == 1)
    assert(Files.isDirectory(t.privateDir.resolve("attempt-002")))
    // Review 629 N1: both reports list every attempt, counts and codes only.
    val js = ujson.read(Files.readAllBytes(t.reportDir.resolve(Runner.ReportJson)))
    val listed = js("attempts").arr
    assert(listed.map(_("attempt").num.toInt) == Seq(1, 2))
    // Order 681 item 5: the J11 run is verified against the freeze manifest at E2.
    assert(listed(0)("outcome").str == "REFUSED" && listed(0)("step").str == "E2")
    assert(listed(0)("refusalCodes")(Codes.J11Invalid).num == 1)
    assert(listed(0)("publication").str == "not published" && !listed(0)("labelsRead").bool)
    assert(listed(1)("publication").str == "publishing: this report")
    assert(listed(1)("returnFiles")(0)("match").bool)
    val md = new String(Files.readAllBytes(t.reportDir.resolve(Runner.ReportMarkdown)), "UTF-8")
    assert(md.contains("## Attempts") && md.contains(Codes.J11Invalid + " 1"))
    assert(md.contains("| 2 |") && md.contains("publishing: this report"))
    // A published report stands: a third attempt is refused at E3 and logged.
    val third = synth(t)
    assert(third.codes == Vector(Codes.ReportLocationExists -> 1) && third.attempt.contains(3))
    assert(ends(t) == Vector("REFUSED", "COMPLETED", "REFUSED"))
  }

  test("a refusal after labels writes the per-card refusal list and does not block a retry") {
    val (t, _) = tree()
    val good = Files.readAllBytes(t.returnFile)
    val text = new String(good, StandardCharsets.UTF_8).replace(",uncertain,", ",MAYBE,")
    val bad = write(t.root.resolve("gold/returns/bad.csv"), utf8(text))
    SyntheticTree.rewriteAuthorization(
      t,
      a =>
        a.copy(sets =
          a.sets.map(
            _.copy(returnFile = bad.toString, returnFileSha256 = Digests.sha256Hex(utf8(text)))
          )
        )
    )
    val o = synth(t)
    assert(o.details.exists(_.startsWith("set SYN-b2: LABEL_INVALID at card")))
    assert(o.codes.map(_._1) == Vector(ReturnFile.Rules.LabelInvalid) && o.labelsRead)
    val refusals = t.privateDir.resolve("attempt-001").resolve(PrivateOutputs.RefusalFile)
    assert(new String(Files.readAllBytes(refusals), "UTF-8").contains("LABEL_INVALID at card"))
    assert(ends(t) == Vector("REFUSED"))
    val end = events(t).last
    assert(end("labelsRead").bool && end("step").str == "E4")
    assert(end("refusalCodes")(ReturnFile.Rules.LabelInvalid).num == o.codes.head._2)
    // Review 629 N5: the console carries codes and counts, never a card number.
    val (_, out, err) = EvaluationCli.console(o)
    assert(!(out + err).contains("card") && err.contains(ReturnFile.Rules.LabelInvalid + " "))
    // A corrected return file has a new SHA-256, so it needs a new authorization (EV §11 E1),
    // which needs a new private output directory: the old one refuses the new authorization's
    // events, and the new one completes.
    SyntheticTree.rewriteAuthorization(
      t,
      a =>
        a.copy(sets =
          a.sets.map(
            _.copy(returnFile = t.returnFile.toString, returnFileSha256 = Digests.sha256Hex(good))
          )
        )
    )
    assert(synth(t).codes == Vector(Codes.LogForeignLine -> 1))
    val fresh = t.root.resolve("private-2")
    SyntheticTree.rewriteAuthorization(t, a => a.copy(privateOutputDir = fresh.toString))
    ok(synth(t))
    assert(ends(t) == Vector("REFUSED"))
    assert(Files.isDirectory(fresh.resolve("attempt-001")))
  }

  test("the private output directory still refuses anything the tool did not write") {
    val (t, _) = tree()
    write(t.privateDir.resolve("notes.txt"), utf8("x"))
    val o = synth(t)
    assert(o.codes == Vector(Codes.PrivateForeignEntry -> 1) && o.attempt.isEmpty)
    Files.delete(t.privateDir.resolve("notes.txt"))
    write(t.privateDir.resolve("attempt-001"), utf8("not a directory"))
    assert(synth(t).codes == Vector(Codes.PrivateForeignEntry -> 1))
    Files.delete(t.privateDir.resolve("attempt-001"))
    Files.createSymbolicLink(t.privateDir.resolve("attempt-001"), t.root)
    assert(synth(t).codes == Vector(Codes.PrivateForeignEntry -> 1))
    // Pre-reservation refusals wrote nothing into the log.
    assert(events(t).isEmpty)
  }

  // ---- Finding 2: session path reader refusals (and finding 5) -----------------------------------

  test(
    "the return-file path rule refuses before reservation: relative, in-repository, via a link"
  ) {
    val (t, _) = tree()
    val good = Files.readAllBytes(t.returnFile)
    val inside = write(t.repoRoot.resolve("gold/return.csv"), good)
    val link = t.root.resolve("gold/returns/link.csv")
    Files.createSymbolicLink(link, inside)
    def withReturn(path: String) =
      SyntheticTree.rewriteAuthorization(
        t,
        a => a.copy(sets = a.sets.map(_.copy(returnFile = path)))
      )
    Vector(
      "return.csv" -> Codes.ReturnPathNotAbsolute,
      inside.toString -> Codes.ReturnInRepository,
      link.toString -> Codes.ReturnInRepository,
      t.root.resolve("gold/returns/absent.csv").toString -> Codes.ReturnNotRegular
    ).foreach { case (p, code) =>
      withReturn(p)
      val o = synth(t)
      assert(o.codes == Vector(code -> 1) && o.attempt.isEmpty, p)
      assert(!Files.exists(t.privateDir), p)
    }
    // A benign link inside the synthetic tree to the real file outside the repository is resolved.
    val benign = t.root.resolve("gold/returns/benign.csv")
    Files.createSymbolicLink(benign, t.returnFile)
    withReturn(benign.toString)
    ok(synth(t))
  }

  test("review 629 N12: synthetic mode never opens a return file outside a synthetic tree") {
    val (t, _) = tree()
    val outside =
      write(freshDir("foreign-").resolve("foreign.csv"), Files.readAllBytes(t.returnFile))
    SyntheticTree.rewriteAuthorization(
      t,
      a => a.copy(sets = a.sets.map(_.copy(returnFile = outside.toString)))
    )
    val o = synth(t)
    assert(o.codes == Vector(Codes.ReturnOutsideSyntheticTree -> 1) && o.attempt.isEmpty)
    assert(!o.labelsRead && !Files.exists(t.privateDir))
    // Without the tree marker, even a file inside the tree is refused.
    val (u, _) = tree()
    Files.delete(u.root.resolve(PathGuard.SyntheticTreeMarker))
    assert(synth(u).codes == Vector(Codes.ReturnOutsideSyntheticTree -> 1))
    // Evaluate mode has no synthetic-tree rule: the same location passes part 1.
    assert(
      PathGuard
        .locations(
          Mode.Evaluate,
          Authorization.parse(Files.readAllBytes(t.authorization)).toOption.get,
          t.repoRoot,
          t.reportDir
        )
        .isRight
    )
  }

  // ---- Finding 6 and finding 8 ------------------------------------------------------------------------

  test("an authorization naming a set twice is refused") {
    val a = SyntheticFixtures.build().authorization
    val twice = a.copy(sets = a.sets ++ a.sets)
    assert(Authorization.problems(twice).exists(_.contains("more than once")))
    assert(Authorization.parse(utf8(Authorization.write(twice))).isLeft)
  }

  test("the freeze ID scan refuses DBLP keys, OpenAlex W IDs and dblp:/openalex: IDs") {
    val m = SyntheticFixtures.build().freeze
    Vector(
      "see conf/icse/Doe20" -> "a DBLP key",
      "journals/tse/SmithJ19 checked" -> "a DBLP key",
      "W2741809807" -> "an OpenAlex work ID",
      "https://openalex.org/W123456" -> "an OpenAlex work ID",
      "A5023888391" -> "an OpenAlex author ID",
      "https://openalex.org/A1234" -> "an OpenAlex author ID",
      "dblp:conf/x/y" -> "a dblp: or openalex: work ID",
      "openalex:W1234" -> "a dblp: or openalex: work ID"
    ).foreach { case (text, what) =>
      val x = m.copy(development = m.development.copy(statement = text))
      val p = FreezeManifest.parse(FreezeManifest.write(x), Mode.Synthetic).left.toOption.get
      assert(p.exists(_.contains(what)), text)
      assert(!p.exists(_.contains(text)), "the value is never echoed")
    }
    // Structured members and ordinary statements do not trip it.
    val fine = m.copy(code =
      m.code.copy(cleanTreeStatement =
        "modules/core, modules/hadoop and W/10 are clean at 2026; A-1 and A12 are labels"
      )
    )
    assert(FreezeManifest.parse(FreezeManifest.write(fine), Mode.Synthetic).isRight)
  }

  // ---- Order 606 item 5: the issued package manifest ---------------------------------------------

  test("the issued manifest form runs the whole synthetic sequence with the same tables") {
    val (t, _) = tree(options = SyntheticTree.Options(issuedForm = true))
    val result = ok(synth(t))
    Kind.ordered.foreach { k =>
      assert(
        result.sets.head.kinds.find(_.kind == k).get.headline.table ==
          inMemory.kinds.find(_.kind == k).get.headline.table
      )
    }
  }

  private lazy val issued: (SyntheticTreePaths, ujson.Obj) = {
    val (t, _) = tree(options = SyntheticTree.Options(issuedForm = true))
    (t, ujson.read(Files.readAllBytes(t.packageEntries)).asInstanceOf[ujson.Obj])
  }

  private def parseIssued(f: ujson.Obj => Unit): Either[Vector[String], PackageEntries] = {
    val v = ujson.read(ujson.write(issued._2)).asInstanceOf[ujson.Obj]
    f(v)
    PackageEntries.parse(utf8(ujson.write(v)), SyntheticFixtures.Set)
  }

  test("the issued manifest reader refuses unknown or missing members and malformed cards") {
    assert(parseIssued(_ => ()).map(_.form) == Right(IssuedPackageManifest.Form))
    val e = parseIssued(_ => ()).toOption.get
    assert(e.membershipSha256 == SyntheticFixtures.build().entries.membershipSha256)
    assert(e.entries.forall(_.ids.isDefined) && e.baseRunId.isEmpty)
    def refused(f: ujson.Obj => Unit, text: String) =
      assert(parseIssued(f).left.toOption.get.exists(_.contains(text)), text)
    refused(_.value.remove("salt"), "lacks the member(s) salt")
    refused(_("extra") = 1, "1 unknown member")
    refused(_("cards").arr(0).obj.remove("cardSha256"), "lacks the member(s) cardSha256")
    refused(_("cards").arr(0)("surprise") = "x", "unknown member")
    refused(_("cards").arr(0)("cardNo") = 999, "not exactly 1 to")
    // Review 629 N13: a string card number, a wire-token kind and another schema are refused.
    refused(_("cards").arr(0)("cardNo") = "001", "member cardNo")
    refused(_("cards").arr(0)("cardNo") = 1.5, "member cardNo")
    refused(_("cards").arr(0)("kind") = "WORK_WORK", "member kind")
    refused(_("schema") = "SYN-other-schema", "schema is not " + IssuedPackageManifest.Schema)
    refused(_("cards").arr(0)("cardNo") = -1, "member cardNo")
    refused(_("cards").arr(0)("kind") = "MENTION", "member K")
    refused(_("cards").arr(0)("K").arr(0) = "MENTION", "member K")
    refused(_("cards").arr(0)("cardSha256") = "abc", "member cardSha256")
    refused(_("cards").arr(1)("K") = issued._2("cards").arr(0)("K"), "a K is listed on two cards")
    refused(_("cards").arr(0)("left") = ujson.Obj("x" -> 1), "member left")
    // Never echoes a value.
    val p = parseIssued(_("cards").arr(0)("candidateId") = 5).left.toOption.get
    assert(p.exists(_.contains("member candidateId")) && !p.exists(_.contains("mc1:")))
  }

  test("a card whose leftId and rightId differ from the decision's is refused before labels") {
    val input = SyntheticFixtures.build()
    val e = parseIssued(c => c("cards").arr(0)("leftId") = "dblp:SYN-other").toOption.get
    val b = input.freeze.sets.head.binding.get
    val run = DecisionRuns
      .load(
        Mode.Synthetic,
        DecisionRunExpectation(input.set, b.baseRunId, b.baseCompletionSha256, b.dcSha256),
        input.dcBytes,
        p => input.files.get(p).toRight("")
      )
      .toOption
      .get
    assert(
      PreLabel.checkEntries(input.set, e, run).left.toOption.get ==
        Vector("set SYN-b2, card 001: the manifest leftId and rightId differ from the decision's")
    )
  }

  // ---- Finding 4: independent marginal reconciliation ------------------------------------------

  test("kind tables reconcile with totals counted straight from the fixture definitions") {
    Kind.ordered.foreach { k =>
      val defs = SyntheticFixtures.Pairs.filter(_.kind == k)
      val labels = defs.groupBy(_.label).map { case (l, v) => l -> v.size.toLong }
      val outcomes =
        defs.groupBy(s => Outcome.of(s.outcome)).map { case (o, v) => o -> v.size.toLong }
      val t = inMemory.kinds.find(_.kind == k).get.headline.table
      assert(Metrics.reconcileMarginals(t, labels, outcomes, defs.size.toLong).isEmpty)
    }
    val t = Confusion.of(Vector((Label.Same, Outcome.Accepted)))
    val bad = Metrics.reconcileMarginals(t, Map(Label.Same -> 2L), Map(Outcome.Rejected -> 1L), 2L)
    assert(bad.exists(_.startsWith("SAME row")) && bad.exists(_.startsWith("accepted column")))
    assert(bad.exists(_.startsWith("rejected column")) && bad.exists(_.startsWith("n:")))
  }

  // ---- Record 607 O1 to O4 and the machine-readable report --------------------------------------

  test("rounding is HALF_UP on the exact binary64 value; the JSON names the rule (EV R7 §4.1)") {
    assert(Report.pct(Frac(1, 3)) == "33.33%" && Report.pct(Frac(2, 3)) == "66.67%")
    assert(Report.pct(Frac(3, 4)) == "75.00%" && Report.pct(Frac(0, 0)) == "N/A")
    // EV §4.1 example: 7 of 13.
    assert(Report.wilson(Frac(7, 13)) == "[29.14%, 76.79%]")
    val r = Runner.synthetic().toOption.get
    val md = Report.markdown(r)
    assert(md.contains("RoundingMode.HALF_UP") && md.contains("SYN placeholder: not a commit"))
    assert(md.contains(Report.RoundingRule) && md.contains(EvaluationCli.Residual))
    assert(!md.contains("extra"))
    val cluster = md.substring(md.indexOf("MENTION cluster level"))
    assert(cluster.contains("UNCERTAIN as SAME gives"))
    val js = ujson.read(Report.json(r))
    assert(js("numberFormat")("rule").str == "HALF_UP_2DP_EXACT_BINARY")
    assert(js("numberFormat")("wilsonZ").num == 1.96 && !js("numberFormat")("f1Interval").bool)
    assert(js("codeCommitIsSynPlaceholder").bool)
    val set = js("findings")(0)
    val work = set("kinds")(0)
    assert(work("headline")("table")("cells")("SAME")("accepted").num == 3)
    assert(work("headline")("table")("n").num == 14)
    // Review 629 N6 and record 641: the conflict-rate interval is required; F1 has none.
    assert(work("headline")("conflictRate").obj.contains("wilson95"))
    assert(!work("headline")("f1").obj.contains("wilson95"))
    assert(!Report.json(r).contains("wilson95Extra"))
    assert(work("idConflict")("Y")("n").num == 4)
    assert(set("clusterLevel")("bounds")("uncertainAsSame")("table")("n").num > 0)
    val cell = set("sensitivityPostHoc")("grid")("WORK")(0)
    assert(cell("metrics")("table")("cells").obj.size == 3 && cell("A").num == 26)
  }

  // ---- CLI: help, finding 10, and the packaged-CLI route (c) ------------------------------------

  test("CLI: help states the residuals; the synthetic --report-dir refusals print codes only") {
    val (s, out, _) = EvaluationCli.run(Vector("help"))
    assert(s == 0 && out.contains(EvaluationCli.Residual) && out.contains("synthetic-files"))
    // Review 680 I2 and order 681 item 1: the synthetic-tree residual and the held-out members.
    assert(out.contains(EvaluationCli.SyntheticTreeResidual) && out.contains(EvaluationCli.HeldOut))
    assert(out.contains(PathGuard.SyntheticTreeMarker) && out.contains("labelsSeenDuringTuning"))
    val root = freshDir("cli10-")
    // Order 681 item 2 (review 680 F2): codes and counts, never a sentence.
    val (s2, out2, err) = EvaluationCli.run(
      Vector("synthetic", "--report-dir", root.resolve("r").toString, "--gold-root", "relative")
    )
    assert(s2 == 1 && out2.isEmpty && err == "REFUSED\n" + Codes.GoldRootNotAbsolute + " 1")
    val (s3, _, err3) = EvaluationCli.run(
      Vector(
        "synthetic",
        "--report-dir",
        root.resolve("g/r").toString,
        "--gold-root",
        root.resolve("g").toString
      )
    )
    assert(s3 == 1 && err3 == "REFUSED\n" + Codes.ReportDirNearGold + " 1")
    val (s4, _, err4) = EvaluationCli.run(
      Vector("synthetic", "--report-dir", "rel", "--gold-root", root.resolve("g").toString)
    )
    assert(s4 == 1 && err4 == "REFUSED\n" + Codes.ReportDirNotAbsolute + " 1")
    val file = write(root.resolve("f/report"), utf8("x"))
    val (s5, _, err5) = EvaluationCli.run(
      Vector("synthetic", "--report-dir", file.toString, "--gold-root", root.resolve("g").toString)
    )
    assert(s5 == 1 && err5 == "REFUSED\n" + Codes.ReportDirNotDirectory + " 1")
    // The return-directory code of the shared rule.
    val ret = write(root.resolve("ret/r.csv"), utf8("x"))
    assert(
      PathGuard.outputProblems(root.resolve("ret"), Vector(ret), root.resolve("g")) ==
        Vector(Codes.ReportDirNearReturn)
    )
  }

  test("CLI: synthetic-fixture and check-freeze refusals print codes only (order 681 item 2)") {
    val dir = freshDir("cli-codes-")
    write(dir.resolve("x"), utf8("x"))
    assert(
      EvaluationCli.run(Vector("synthetic-fixture", "--dir", dir.toString)) ==
        (1, "", "REFUSED\n" + Codes.FixtureDirNotEmpty + " 1")
    )
    assert(
      EvaluationCli.run(Vector("synthetic-fixture", "--dir", "relative")) ==
        (1, "", "REFUSED\n" + Codes.FixtureDirNotAbsolute + " 1")
    )
    assert(
      EvaluationCli.run(Vector("check-freeze", "--freeze", "rel.json", "--repo-root", "/x")) ==
        (1, "", "REFUSED\n" + Codes.ArgumentPathNotAbsolute + " 1")
    )
    assert(
      EvaluationCli.run(
        Vector("check-freeze", "--freeze", dir.resolve("absent.json").toString) ++
          Vector("--repo-root", dir.toString)
      ) == (1, "", "REFUSED\n" + Codes.FreezeUnreadable + " 1")
    )
    val (s, out, err) = EvaluationCli.run(
      Vector("check-freeze", "--freeze", dir.resolve("absent.json").toString, "--repo-root", "r")
    )
    assert(s == 1 && out.isEmpty && err == "REFUSED\n" + Codes.ArgumentPathNotAbsolute + " 1")
    // The synthetic command's stdout is its completion code, not the report.
    val (s2, out2, err2) = EvaluationCli.run(Vector("synthetic"))
    assert(s2 == 0 && out2 == Codes.SyntheticCompleted && err2.isEmpty)
  }

  test("CLI: synthetic-fixture writes a tree that synthetic-files runs and evaluate refuses") {
    val dir = freshDir("cli-tree-")
    val (s, out, _) = EvaluationCli.run(Vector("synthetic-fixture", "--dir", dir.toString))
    assert(s == 0)
    val paths = ujson.read(out)
    def p(k: String) = paths(k).str
    def args(cmd: String) = Vector(
      cmd,
      "--authorization",
      p("authorization"),
      "--freeze",
      p("freeze"),
      "--repo-root",
      p("repoRoot"),
      "--report-dir",
      p("reportDir")
    )
    val refused = EvaluationCli.run(args("evaluate"))
    assert(refused._1 == 1 && refused._3.startsWith("REFUSED\nFREEZE_INVALID "))
    // The refused evaluate attempt was attempt 1 (E2); the synthetic-files run is attempt 2.
    val (s2, out2, _) = EvaluationCli.run(args("synthetic-files"))
    assert(s2 == 0 && out2.contains(Runner.ReportMarkdown) && out2.endsWith("attempt 2 COMPLETED"))
    assert(Files.exists(Paths.get(p("privateDir")).resolve("attempt-002/errors.jsonl")))
    assert(EvaluationCli.run(Vector("synthetic-fixture", "--dir", dir.toString))._1 == 1)
    assert(EvaluationCli.run(Vector("synthetic-fixture", "--dir", "relative"))._1 == 1)
  }
}
