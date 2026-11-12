package scholarchain.evaluation

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import TestSupport.*

class FreezeAndModeSpec extends AnyFunSuite {

  private lazy val input = SyntheticFixtures.build()
  private lazy val realInput = SyntheticFixtures.build(EvidenceClasses.Real)

  private def parse(m: FreezeManifest, mode: Mode) =
    FreezeManifest.parse(FreezeManifest.write(m), mode)

  /** A manifest of the evaluate-mode shape. Its hashes are not real: it is checked for structure
    * only, never against files.
    */
  private def realShaped: FreezeManifest = {
    val m = input.freeze
    val b = m.sets.head.binding.get.copy(
      baseRunId = FreezeManifest.Real.B2BaseRun,
      dcEvidenceClass = EvidenceClasses.Real,
      j11EvidenceClass = EvidenceClasses.Real
    )
    m.copy(
      evidenceClass = EvidenceClasses.Real,
      policies = m.policies.map { p =>
        val sha =
          if (p.label == "researcher-resolution-v1") FreezeManifest.RrAcceptedSha256 else p.sha256
        p.copy(sha256 = sha, status = "ACCEPTED", acceptanceRecord = "record SYN-acceptance")
      },
      sets = Vector(
        SetPin(
          "b2",
          Some(b),
          None,
          Some(FreezeManifest.Real.B2Zip),
          FreezeManifest.Real.B2Membership,
          Some(FreezeManifest.Real.B2KeyLine)
        ),
        SetPin("4e", None, Some("A-1: not evaluable"), None, "3f1e11fa" + "0" * 52 + "49a4", None)
      )
    )
  }

  // ---- Freeze manifest structure ---------------------------------------------------------------

  test("the synthetic freeze manifest round-trips and validates in synthetic mode only") {
    assert(parse(input.freeze, Mode.Synthetic) == Right(input.freeze))
    assert(parse(input.freeze, Mode.Evaluate).left.toOption.get.exists(_.contains("SYNTHETIC")))
  }

  test("an evaluate-shaped manifest validates in evaluate mode and is refused in synthetic mode") {
    assert(parse(realShaped, Mode.Evaluate).map(_ => ()) == Right(()))
    assert(parse(realShaped, Mode.Synthetic).isLeft)
  }

  test("evaluate mode needs accepted policies, the accepted RR bytes and the EV §1.1 constants") {
    val m = realShaped
    def refused(x: FreezeManifest, text: String) =
      assert(parse(x, Mode.Evaluate).left.toOption.get.exists(_.contains(text)), text)
    refused(m.copy(policies = m.policies.map(_.copy(status = "DRAFT"))), "is not ACCEPTED")
    refused(
      m.copy(policies =
        m.policies.map(p =>
          if (p.label == "researcher-resolution-v1") p.copy(sha256 = Digests.sha256Hex("x")) else p
        )
      ),
      "researcher-resolution-v1"
    )
    refused(
      m.copy(sets =
        m.sets.map(s => if (s.set == "b2") s.copy(membershipSha256 = Digests.sha256Hex("x")) else s)
      ),
      "b2 membership"
    )
    refused(m.copy(sets = m.sets.filter(_.set == "b2")), "set 4e is missing")
    refused(
      m.copy(sets =
        m.sets.map(s =>
          s.copy(binding = s.binding.map(_.copy(dcEvidenceClass = EvidenceClasses.Synthetic)))
        )
      ),
      "SYNTHETIC run is refused"
    )
  }

  test("refusal: any candidate or mention ID inside the manifest (review 577 N10)") {
    val withId = input.freeze.copy(leakage =
      input.freeze.leakage.copy(l1Record = "see " + SyntheticFixtures.candidateId("SYN-W01"))
    )
    assert(parse(withId, Mode.Synthetic).left.toOption.get.head.contains("N10"))
    val withMention = input.freeze.copy(development =
      input.freeze.development.copy(statement = SyntheticFixtures.mentionId("SYN-x"))
    )
    assert(parse(withMention, Mode.Synthetic).isLeft)
  }

  test("refusal: a development set with a missing or non-zero intersection count") {
    val keys = FreezeManifest.IntersectionKeys.map(k => k -> Map("vs24" -> 0L, "vs176" -> 0L)).toMap
    val dev = DevelopmentPin(
      true,
      "selected once",
      Some(Digests.sha256Hex("t")),
      Some("record SYN-dev"),
      Some(Digests.sha256Hex("r")),
      Some(Digests.sha256Hex("m")),
      Map("WORK" -> 13L, "MENTION" -> 90L),
      Map(
        "WORK" -> Map("a" -> 0L, "b" -> 0L, "c" -> 0L, "d" -> 0L),
        "MENTION" -> Map("a" -> 0L, "b" -> 0L, "c" -> 0L, "d" -> 0L)
      ),
      keys
    )
    assert(parse(input.freeze.copy(development = dev), Mode.Synthetic).isRight)
    val nonZero = dev.copy(intersections = keys.updated("P", Map("vs24" -> 0L, "vs176" -> 1L)))
    assert(
      parse(input.freeze.copy(development = nonZero), Mode.Synthetic).left.toOption.get
        .exists(_.contains("not 0: P vs176"))
    )
    val missing = dev.copy(intersections = keys - "dblpKey")
    assert(
      parse(input.freeze.copy(development = missing), Mode.Synthetic).left.toOption.get
        .exists(_.contains("missing: dblpKey"))
    )
  }

  test(
    "refusal: thresholds, grid, salt, guards, stub identity or an L3 hit differ from the specification"
  ) {
    val m = input.freeze
    Vector(
      m.copy(thresholds = m.thresholds.copy(tA = 37)),
      m.copy(grid = m.grid.copy(accept = Vector(26, 32, 38, 43))),
      m.copy(grid = m.grid.copy(errorSalt = "other")),
      m.copy(thresholds = m.thresholds.copy(guards = m.thresholds.guards.tail)),
      m.copy(adjudicator = m.adjudicator.copy(modelVersion = "live-model-v1")),
      m.copy(leakage = m.leakage.copy(l3Counts = m.leakage.l3Counts.updated("prompts", 1L))),
      m.copy(contracts = m.contracts.map(c => c.copy(pin = "working tree of 4aec9756"))),
      m.copy(writtenAtUtc = "yesterday")
    ).foreach(x => assert(parse(x, Mode.Synthetic).isLeft, x))
    // An L3 hit in "other" is listed for the human, not refused.
    assert(
      parse(
        m.copy(leakage = m.leakage.copy(l3Counts = m.leakage.l3Counts.updated("other", 2L))),
        Mode.Synthetic
      ).isRight
    )
  }

  test("LA pin: only the Inputs, pinned row is read; the placeholder is refused (review 577 N9)") {
    val la = Digests.sha256Hex("SYN-la")
    def scoring(rowValue: String) = utf8(
      "# Policy\n| Status | mentions `PENDING-LA-ACCEPTANCE` elsewhere |\n" +
        "| Inputs, pinned | `candidate-features-v1.md` SHA-256 `x`. `llm-adjudication-v1.md` (LA): accepted SHA-256 `" + rowValue +
        "`, filled by this file's acceptance edit. |\n| LA pin | replaces `PENDING-LA-ACCEPTANCE` |\n"
    )
    assert(FreezeManifest.laPinFromScoring(scoring(la)) == Right(la))
    assert(
      FreezeManifest
        .laPinFromScoring(scoring("PENDING-LA-ACCEPTANCE"))
        .left
        .toOption
        .get
        .contains("placeholder")
    )
    assert(FreezeManifest.laPinFromScoring(scoring("abc")).isLeft)
    assert(FreezeManifest.laPinFromScoring(utf8("| Status | x |\n")).isLeft)
  }

  test("bindings: every pinned file must hash as pinned in the repository tree") {
    val repo = freshDir("repo-")
    val la = utf8("SYN LA bytes\n")
    val laSha = Digests.sha256Hex(la)
    val scoring = utf8(
      "| Inputs, pinned | `llm-adjudication-v1.md` (LA): accepted SHA-256 `" + laSha + "`. |\n"
    )
    val prompt = utf8("SYN prompt\n")
    val pin = utf8(
      "{\"promptVersion\": \"SYN\", \"sha256\": \"" + Digests.sha256Hex(prompt) + "\"}\n"
    )
    val files = FreezeManifest.RequiredPolicies.map { l =>
      val bytes =
        if (l == "match-scoring-v1") scoring
        else if (l == "llm-adjudication-v1") la
        else utf8("SYN " + l)
      val rel = "policy/" + l + ".md"
      write(repo.resolve(rel), bytes)
      PolicyPin(l, rel, Digests.sha256Hex(bytes), "ACCEPTED", "SYN")
    }
    write(repo.resolve("p/pin.json"), pin)
    write(repo.resolve("p/prompt.md"), prompt)
    write(repo.resolve("src/A.scala"), utf8("object A"))
    val m = input.freeze.copy(
      policies = files,
      laPinnedSha256 = laSha,
      adjudicator = input.freeze.adjudicator.copy(promptPin =
        PromptPin(
          "p/pin.json",
          Digests.sha256Hex(pin),
          "SYN",
          "p/prompt.md",
          Digests.sha256Hex(prompt)
        )
      ),
      code = input.freeze.code.copy(
        scorerSources = Vector(FilePin("src/A.scala", Digests.sha256Hex("object A"))),
        toolSources = Vector.empty
      )
    )
    assert(FreezeManifest.bindingProblems(m, repo).isEmpty)
    write(repo.resolve("src/A.scala"), utf8("object B"))
    assert(
      FreezeManifest.bindingProblems(m, repo) == Vector(
        "src/A.scala: SHA-256 differs from the freeze manifest"
      )
    )
    assert(
      FreezeManifest
        .bindingProblems(m.copy(laPinnedSha256 = Digests.sha256Hex("other")), repo)
        .exists(_.contains("LA pin"))
    )
    // Order 643 item 13: the pin file must also name the pinned prompt label.
    val relabeled = m.copy(adjudicator =
      m.adjudicator.copy(promptPin = m.adjudicator.promptPin.copy(promptVersion = "SYN-other"))
    )
    assert(
      FreezeManifest
        .bindingProblems(relabeled, repo)
        .contains("the prompt pin file does not name the pinned prompt label")
    )
    assert(
      FreezeManifest
        .bindingProblems(
          m.copy(code = m.code.copy(scorerSources = Vector(FilePin("../outside", "0" * 64)))),
          repo
        )
        .exists(_.contains("leaves the repository"))
    )
  }

  // ---- Event order (L2) --------------------------------------------------------------------------

  private def labels(s: EvaluationSession) =
    s.readLabels(input.set, input.returnBytes, input.entries.membership, input.entries.cards)

  test("L2: no label is read before a verified freeze manifest and an authorization citing it") {
    val s = new EvaluationSession(Mode.Synthetic)
    assert(labels(s).left.toOption.get.head.detail.contains("before a freeze manifest"))
    assert(s.acceptAuthorization(input.authorization).isLeft)
    assert(s.acceptFreeze(input.freezeBytes, _ => Vector.empty).isRight)
    assert(labels(s).left.toOption.get.head.detail.contains("before an authorization"))
    assert(
      s.acceptAuthorization(input.authorization.copy(freezeManifestSha256 = Digests.sha256Hex("x")))
        .isLeft
    )
    assert(s.acceptAuthorization(input.authorization).isRight)
    assert(labels(s).isRight)
    assert(
      s.events.map(_.takeWhile(_ != ' ')) == Vector(
        "FREEZE_VERIFIED",
        "AUTHORIZATION_VERIFIED",
        "RETURN_FILE_HASHED",
        "LABELS_READ"
      )
    )
    assert(
      s.acceptFreeze(input.freezeBytes, _ => Vector.empty)
        .left
        .toOption
        .get
        .head
        .detail
        .contains("after labels")
    )
  }

  test("L2: a freeze-hash mismatch refuses before any label is read") {
    val s = new EvaluationSession(Mode.Synthetic)
    assert(s.acceptFreeze(input.freezeBytes, _ => Vector("pinned file differs")).isLeft)
    assert(s.events.isEmpty && labels(s).isLeft)
  }

  test("L2: return-file bytes other than the cited ones are refused before parsing") {
    val s = new EvaluationSession(Mode.Synthetic)
    s.acceptFreeze(input.freezeBytes, _ => Vector.empty)
    s.acceptAuthorization(input.authorization)
    val other = utf8("candidate_id,label,id_conflict,evidence_note\n")
    val refused = s.readLabels(input.set, other, input.entries.membership, input.entries.cards)
    assert(refused.left.toOption.get.map(_.code) == Vector(Codes.ReturnHashMismatch))
    assert(refused.left.toOption.get.head.detail.contains("not the one"))
    // Unhashed bytes are never parsed, even when they would match.
    assert(
      s.parseLabels(input.set, input.returnBytes, input.entries.membership, input.entries.cards)
        .left
        .toOption
        .get
        .head
        .detail
        .contains("not hashed")
    )
    assert(
      s.readLabels("SYN-other", input.returnBytes, input.entries.membership, input.entries.cards)
        .isLeft
    )
    assert(!s.events.exists(_.startsWith("LABELS_READ")))
  }

  // ---- Mode refusals (EV §1.3) ---------------------------------------------------------------------

  private def expectation(in: SyntheticInput) = {
    val b = in.freeze.sets.head.binding.get
    DecisionRunExpectation(in.set, b.baseRunId, b.baseCompletionSha256, b.dcSha256)
  }

  test("evaluate mode refuses a SYNTHETIC decision run; synthetic mode refuses a REAL one") {
    val synth = DecisionRuns.load(
      Mode.Evaluate,
      expectation(input),
      input.dcBytes,
      p => input.files.get(p).toRight("")
    )
    assert(synth.left.toOption.get.exists(_.contains("SYNTHETIC run is refused in evaluate mode")))
    val real = DecisionRuns.load(
      Mode.Synthetic,
      expectation(realInput),
      realInput.dcBytes,
      p => realInput.files.get(p).toRight("")
    )
    assert(real.left.toOption.get.exists(_.contains("REAL_SAMPLE_DERIVED run is refused")))
    assert(
      DecisionRuns
        .load(
          Mode.Synthetic,
          expectation(input),
          input.dcBytes,
          p => input.files.get(p).toRight("")
        )
        .isRight
    )
  }

  test("the same rule holds for J11 completions, which must also bind the set's decision run") {
    val run = SyntheticFixtures.runId("SYN-decision-run").value
    val sha = Digests.sha256Hex(input.rrcBytes)
    assert(J11Completion.check(Mode.Synthetic, input.rrcBytes, sha, run).isRight)
    assert(
      J11Completion
        .check(Mode.Evaluate, input.rrcBytes, sha, run)
        .left
        .toOption
        .get
        .head
        .contains("SYNTHETIC")
    )
    val realSha = Digests.sha256Hex(realInput.rrcBytes)
    assert(J11Completion.check(Mode.Synthetic, realInput.rrcBytes, realSha, run).isLeft)
    assert(
      J11Completion
        .check(Mode.Synthetic, input.rrcBytes, sha, SyntheticFixtures.runId("SYN-x").value)
        .isLeft
    )
    assert(J11Completion.check(Mode.Synthetic, input.rrcBytes, Digests.sha256Hex("x"), run).isLeft)
  }

  test("synthetic mode refuses REAL-classed inputs as a whole, and non-SYN- sources") {
    assert(Runner.synthetic(realInput).isLeft)
    val s = SyntheticFixtures.Pairs.head
    val d = SyntheticFixtures.decision(s, SyntheticFixtures.runId("SYN-decision-run"))
    val realSource = SourceRef.create(SourceType.Dblp, "SYN-s", "conf/x/y").toOption.get
    val prov = Provenance
      .create(
        "MatchDecisionJob",
        Vector(realSource, d.provenance.sources(1)),
        None,
        d.provenance.runId,
        Some("match-scoring-v1"),
        None,
        None,
        None
      )
      .toOption
      .get
    val bad = MatchDecisionV2
      .pair(
        d.subjectKind,
        d.leftId,
        d.rightId,
        d.outcome,
        d.matchPath.get,
        d.candidateId.get,
        d.decisionPolicyVersion,
        d.dblpSnapshot,
        d.openalexSnapshot,
        d.inputDigest,
        d.rulesFired,
        d.scoring,
        prov
      )
      .toOption
      .get
    val bytes = utf8(MatchDecisionV2.write(bad) + "\n")
    val dc = SyntheticFixtures.dc(
      d.provenance.runId,
      EvidenceClasses.Synthetic,
      bytes,
      1,
      SyntheticFixtures.runId("SYN-candidate-run"),
      SyntheticFixtures.hex64("SYN-candidate-completion")
    )
    val dcBytes = utf8(DecisionRunCompletion.write(dc))
    val exp = expectation(input).copy(dcSha256 = Digests.sha256Hex(dcBytes))
    assert(
      DecisionRuns
        .load(Mode.Synthetic, exp, dcBytes, _ => Right(bytes))
        .left
        .toOption
        .get
        .exists(_.contains("SYN- source"))
    )
  }

  // ---- Output-path refusals (EV §1, §5, §12; N10) --------------------------------------------------

  test(
    "location rules: the private output directory and the report location (EV R7 §5 part 1)"
  ) {
    val root = freshDir("paths-")
    val repo = Files.createDirectories(root.resolve("repo"))
    val gold = Files.createDirectories(root.resolve("gold"))
    val returnDir = Files.createDirectories(gold.resolve("returns"))
    val ret = write(returnDir.resolve("return.csv"), utf8("x"))
    val reports = root.resolve("reports")
    def auth(priv: Path, report: Path = reports) =
      input.authorization.copy(
        privateOutputDir = priv.toString,
        goldRoot = gold.toString,
        reportLocation = report.toString,
        sets = input.authorization.sets.map(_.copy(returnFile = ret.toString))
      )
    def codes(priv: Path, report: Path = reports, flag: Option[Path] = None) =
      PathGuard
        .locations(Mode.Evaluate, auth(priv, report), repo, flag.getOrElse(report))
        .left
        .toOption
        .fold(Vector.empty[String])(_.map(_.code))
    assert(codes(root.resolve("private")).isEmpty)
    assert(codes(repo.resolve("out")) == Vector(Codes.PrivateInRepository))
    assert(codes(returnDir) == Vector(Codes.PrivateNearReturn, Codes.PrivateNearGold))
    assert(codes(returnDir.resolve("sub")).contains(Codes.PrivateNearReturn))
    assert(codes(gold).contains(Codes.PrivateNearGold))
    assert(codes(gold.resolve("private")) == Vector(Codes.PrivateNearGold))
    assert(codes(root).contains(Codes.PrivateNearGold))
    assert(codes(java.nio.file.Paths.get("relative")) == Vector(Codes.PrivateNotAbsolute))
    val file = write(root.resolve("a-file"), utf8("x"))
    assert(codes(file) == Vector(Codes.PrivateNotDirectory))
    // The report location: inside or around the private directory, a return directory or gold.
    val priv = Files.createDirectories(root.resolve("private"))
    assert(codes(priv, priv.resolve("r")) == Vector(Codes.ReportNearPrivate))
    assert(codes(priv, root).contains(Codes.ReportNearPrivate))
    assert(codes(priv, returnDir.resolve("r")).contains(Codes.ReportNearReturn))
    assert(codes(priv, gold.resolve("r")).contains(Codes.ReportNearGold))
    assert(codes(priv, root.resolve("no/such/r")) == Vector(Codes.ReportParentMissing))
    assert(codes(priv, java.nio.file.Paths.get("r")) == Vector(Codes.ReportNotAbsolute))
    // The CLI --report-dir must name the authorization's report location.
    assert(
      codes(priv, reports, Some(root.resolve("elsewhere"))) ==
        Vector(Codes.ReportLocationFlagMismatch)
    )
    // A report location inside the repository is allowed (the tracked report goes there).
    assert(codes(priv, repo.resolve("reports")).isEmpty)
    // The in-memory synthetic command keeps its own report-directory rule.
    assert(PathGuard.outputProblems(returnDir, Vector(ret), gold).nonEmpty)
    assert(PathGuard.outputProblems(repo.resolve("reports"), Vector(ret), gold).isEmpty)
  }

  // ---- Cluster level (EV §4.3) ---------------------------------------------------------------------

  test("cluster mapping: first matching row wins, in the EV §4.3 order") {
    import MentionClass.*
    def r(c: MentionClass, id: Option[String] = None) = MentionResolution(c, id)
    def pred(a: MentionResolution, b: MentionResolution, eff: Outcome) =
      ClusterLevel.predict("a", "b", eff, Map("a" -> a, "b" -> b))
    assert(
      pred(r(Mapped, Some("R1")), r(Mapped, Some("R1")), Outcome.Rejected) == Right(
        Outcome.Accepted
      )
    )
    assert(
      pred(r(Mapped, Some("R1")), r(Mapped, Some("R2")), Outcome.Accepted) == Right(
        Outcome.Rejected
      )
    )
    assert(pred(r(Conflict), r(Uncovered), Outcome.Rejected) == Right(Outcome.Conflict))
    assert(pred(r(Mapped, Some("R1")), r(Conflict), Outcome.Accepted) == Right(Outcome.Conflict))
    assert(pred(r(CoveredAllRejected), r(Uncovered), Outcome.Rejected) == Right(Outcome.Rejected))
    assert(
      pred(r(Mapped, Some("R1")), r(Unresolved), Outcome.Accepted) == Right(Outcome.Unresolved)
    )
    assert(
      pred(r(CoveredAllRejected), r(CoveredAllRejected), Outcome.Unresolved) == Right(
        Outcome.Unresolved
      )
    )
    assert(pred(r(Mapped), r(Mapped, Some("R1")), Outcome.Accepted).isLeft)
    assert(ClusterLevel.predict("a", "z", Outcome.Accepted, Map("a" -> r(Uncovered))).isLeft)
  }

  test("cluster input from researcher-membership-v1 lines through the core reader") {
    val run = SyntheticFixtures.runId("SYN-j11-run")
    val src = SourceRef.create(SourceType.Dblp, "SYN-s", "SYN-work").toOption.get
    val prov = Provenance
      .create(
        "ResearcherResolutionJob",
        Vector(src),
        None,
        run,
        Some("researcher-resolution-v1"),
        None,
        None,
        None
      )
      .toOption
      .get
    def row(name: String) = ResearcherMembership
      .create(
        MentionId.parse(SyntheticFixtures.mentionId(name)).toOption.get,
        WorkId.parse("dblp:SYN-work").toOption.get,
        SourceType.Dblp,
        0L,
        MentionClass.Uncovered,
        Vector(ResolutionOutputs.UncoveredMarker),
        None,
        None,
        Vector.empty,
        None,
        None,
        None,
        None,
        prov
      )
      .fold(e => fail(e.mkString("; ")), identity)
    val lines = Vector(row("SYN-a"), row("SYN-b")).map(m =>
      ResolutionWire.encodeLine(ResearcherMembership, m)
    )
    val res = ClusterLevel.membershipLines(lines).flatMap(ClusterLevel.fromMemberships).toOption.get
    assert(
      res(SyntheticFixtures.mentionId("SYN-a")) == MentionResolution(MentionClass.Uncovered, None)
    )
    assert(ClusterLevel.membershipLines(lines :+ utf8("{}")).isLeft)
    assert(
      ClusterLevel.membershipLines(lines :+ lines.head).flatMap(ClusterLevel.fromMemberships).isLeft
    )
  }

  // ---- CLI ------------------------------------------------------------------------------------------

  test("CLI: evaluate and synthetic-files with missing flags exit 2 (usage; order 643 item 14)") {
    assert(EvaluationCli.run(Vector("evaluate"))._1 == 2)
    assert(EvaluationCli.run(Vector("synthetic-files"))._1 == 2)
    assert(
      EvaluationCli
        .run(Vector("evaluate", "--freeze", "/x", "--repo-root", "/y", "--report-dir", "/z"))
        ._1 == 2
    )
    assert(
      EvaluationCli
        .run(Vector("synthetic-files", "--freeze", "/x", "--repo-root", "/y", "--report-dir", "/z"))
        ._1 == 2
    )
    // All four flags present but the authorization is absent: a refusal, not usage.
    val (s1, _, e1) = EvaluationCli.run(
      Vector("evaluate", "--authorization", "/x", "--freeze", "/x", "--repo-root", "/y") ++
        Vector("--report-dir", "/z")
    )
    assert(s1 == 1 && e1 == "REFUSED\nAUTHORIZATION_UNREADABLE 1\nno attempt reserved")
    assert(EvaluationCli.run(Vector("evaluate", "--freeze"))._1 == 2)
    assert(EvaluationCli.run(Vector("other"))._1 == 2)
    assert(EvaluationCli.run(Vector.empty)._1 == 2)
  }

  test("CLI: evaluate refuses a SYNTHETIC freeze manifest at E2, before any return file") {
    val t = SyntheticTree.write(freshDir("cli-")).fold(m => fail(m), identity)
    val (status, out, err) = EvaluationCli.run(t.cliArgs("evaluate"))
    assert(status == 1 && out.isEmpty)
    assert(err.startsWith("REFUSED\nFREEZE_INVALID "))
    assert(err.endsWith("attempt 1 REFUSED at E2; labels read: false"))
    assert(!Files.exists(t.reportDir))
  }

  test("CLI: synthetic runs now, and writes its report only to an allowed directory") {
    // Order 681 item 2: stdout carries the completion code, never the report text.
    val (status, out, _) = EvaluationCli.run(Vector("synthetic"))
    assert(status == 0 && out == Codes.SyntheticCompleted && !out.contains(Report.SyntheticBanner))
    val root = freshDir("cli-syn-")
    val gold = Files.createDirectories(root.resolve("gold"))
    val ok = EvaluationCli.run(
      Vector(
        "synthetic",
        "--report-dir",
        root.resolve("report").toString,
        "--gold-root",
        gold.toString
      )
    )
    assert(ok._1 == 0 && Files.exists(root.resolve("report").resolve(Runner.ReportMarkdown)))
    val md = Files.readAllBytes(root.resolve("report").resolve(Runner.ReportMarkdown))
    assert(
      ok._2 == Runner.ReportMarkdown + " " + Digests.sha256Hex(md) + "\n" + Runner.ReportJson +
        " " + Digests.sha256Hex(
          Files.readAllBytes(root.resolve("report").resolve(Runner.ReportJson))
        ) + "\n" + Codes.SyntheticCompleted
    )
    assert(new String(md, "UTF-8").contains(Report.SyntheticBanner))
    val bad = EvaluationCli.run(
      Vector("synthetic", "--report-dir", gold.resolve("r").toString, "--gold-root", gold.toString)
    )
    assert(bad._1 == 1)
    assert(
      EvaluationCli.run(Vector("synthetic", "--report-dir", root.resolve("x").toString))._1 == 2
    )
  }

  test("CLI: check-freeze validates for evaluate mode and reads no label") {
    val dir = freshDir("cli-freeze-")
    val synthetic = write(dir.resolve("synthetic.json"), input.freezeBytes)
    val (status, _, err) = EvaluationCli.run(
      Vector("check-freeze", "--freeze", synthetic.toString, "--repo-root", dir.toString)
    )
    assert(status == 1 && err.startsWith("REFUSED\nFREEZE_INVALID "))
    assert(
      EvaluationCli
        .checkFreeze(input.freezeBytes, dir)
        .exists(_.detail.contains("SYNTHETIC"))
    )
    val shaped = write(dir.resolve("shaped.json"), FreezeManifest.write(realShaped))
    // The structure passes; the bindings fail because no pinned file exists under this root.
    val (s2, _, e2) = EvaluationCli.run(
      Vector("check-freeze", "--freeze", shaped.toString, "--repo-root", dir.toString)
    )
    assert(s2 == 1 && e2.startsWith("REFUSED\nFREEZE_BINDING_MISMATCH ") && !e2.contains("/"))
    assert(
      EvaluationCli
        .checkFreeze(FreezeManifest.write(realShaped), dir)
        .exists(_.detail.contains("is not a regular file"))
    )
    assert(EvaluationCli.run(Vector("check-freeze", "--freeze", shaped.toString))._1 == 2)
  }

  test("authorization records round-trip and are checked") {
    val a = input.authorization
    assert(Authorization.parse(utf8(Authorization.write(a))) == Right(a))
    assert(Authorization.parse(utf8(Authorization.write(a.copy(recordRef = " ")))).isLeft)
    assert(Authorization.parse(utf8("{}")).isLeft)
    // Order 681 item 1: the two held-out members round-trip, both or neither, typed.
    val first = Digests.sha256Hex("SYN-first")
    Vector(
      a.copy(heldOutResultFreezeSha256 = Some(None), labelsSeenDuringTuning = Some(false)),
      a.copy(heldOutResultFreezeSha256 = Some(Some(first)), labelsSeenDuringTuning = Some(true))
    ).foreach(x => assert(Authorization.parse(utf8(Authorization.write(x))) == Right(x)))
    val text = Authorization.write(a.copy(labelsSeenDuringTuning = Some(false)))
    assert(text.contains("labelsSeenDuringTuning") && !text.contains("heldOutResultFreezeSha256"))
    assert(
      Authorization.parse(utf8(text)).left.toOption.get.exists(_.contains("without the other"))
    )
    val malformed = a.copy(
      heldOutResultFreezeSha256 = Some(Some("ABC")),
      labelsSeenDuringTuning = Some(false)
    )
    assert(Authorization.parse(utf8(Authorization.write(malformed))).isLeft)
    // A string where the JSON boolean belongs does not follow the schema.
    val stringy = Authorization
      .write(a.copy(heldOutResultFreezeSha256 = Some(None), labelsSeenDuringTuning = Some(false)))
      .replace("\"labelsSeenDuringTuning\": false", "\"labelsSeenDuringTuning\": \"false\"")
    assert(stringy.contains("\"false\"") && Authorization.parse(utf8(stringy)).isLeft)
    val numeric = Authorization
      .write(a.copy(heldOutResultFreezeSha256 = Some(None), labelsSeenDuringTuning = Some(false)))
      .replace("\"heldOutResultFreezeSha256\": null", "\"heldOutResultFreezeSha256\": 0")
    assert(numeric.contains(": 0") && Authorization.parse(utf8(numeric)).isLeft)
  }
}
