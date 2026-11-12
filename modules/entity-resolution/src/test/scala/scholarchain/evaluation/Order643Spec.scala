package scholarchain.evaluation

import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite

import TestSupport.*

/** Work order 643 items 6 to 16: the numeric rules, the report content, the freeze-manifest pins
  * and acceptance, the package-entry strictness, the ids-first validator and the 4e entry count.
  */
class Order643Spec extends AnyFunSuite {

  private lazy val input = SyntheticFixtures.build()
  private lazy val result = Runner.synthetic().fold(p => fail(p.map(_.detail).mkString), identity)

  // ---- Item 7 (N7): the numeric rules of EV R7 §4.1 -------------------------------------------------

  test("Wilson: the pinned binary64 steps give the same bits as an independent Python run") {
    // Values from Python 3 math.sqrt with the EV §4.1 steps, printed by repr.
    val expected = Vector(
      (7L, 13L, 0.2914343243183205, 0.7679424569851186),
      (0L, 4L, 0.0, 0.48990002040399916),
      (4L, 4L, 0.5100999795960008, 1.0),
      (2L, 3L, 0.20765495512648796, 0.9385096847238394),
      (1L, 7L, 0.02567895594897482, 0.5131345033190299),
      (13L, 44L, 0.1815536088724329, 0.44220479385657274),
      (45L, 90L, 0.39883544540986604, 0.601164554590134),
      (0L, 90L, 0.0, 0.04093706842168078)
    )
    expected.foreach { case (k, n, lo, hi) =>
      val (l, h) = Metrics.wilson(k, n).get
      assert(java.lang.Double.doubleToRawLongBits(l) == java.lang.Double.doubleToRawLongBits(lo))
      assert(java.lang.Double.doubleToRawLongBits(h) == java.lang.Double.doubleToRawLongBits(hi))
    }
    // Exact ends at k = 0 and k = N.
    (1L to 60L).foreach { n =>
      assert(Metrics.wilson(0, n).get._1 == 0.0 && Metrics.wilson(n, n).get._2 == 1.0)
    }
    assert(Report.wilson(Frac(7, 13)) == "[29.14%, 76.79%]")
    assert(Report.wilson(Frac(45, 90)) == "[39.88%, 60.12%]")
  }

  test("percent: HALF_UP on the exact value of 100.0 x the binary64 metric, not the rational") {
    // 23/160 is 14.375% as a rational, but 100.0 * (23.0/160.0) is just below it in binary64.
    assert(Report.pct(Frac(23, 160)) == "14.37%")
    assert(Report.pct(Frac(41, 160)) == "25.62%")
    assert(Report.pctOf(0.00125) == "0.13%")
    assert(Report.pct(Frac(0, 0)) == "N/A")
  }

  test("the JSON writer's round-trip check compares binary64 bits") {
    assert(RoundTrip.same(ujson.Num(0.1), ujson.Num(0.1)))
    assert(!RoundTrip.same(ujson.Num(0.1), ujson.Num(java.lang.Math.nextUp(0.1))))
    assert(!RoundTrip.same(ujson.Obj("a" -> 1), ujson.Obj("b" -> 1)))
    val text = Report.json(result)
    assert(RoundTrip.same(ujson.read(text), ujson.read(text)))
    // Every value and bound in the JSON reads back to the computed binary64 value.
    val work = ujson.read(text)("findings")(0)("kinds")(0)("headline")
    val m = result.sets.head.kinds.head.headline
    assert(work("precision")("value").num == m.precision.value.get)
    assert(work("precision")("wilson95")(0).num == m.precision.wilson.get._1)
    assert(work("conflictRate")("wilson95")(1).num == m.conflict.wilson.get._2)
  }

  // ---- Items 6 and 9 (N6, N11): report content -------------------------------------------------------

  test("N11: pooled UNCERTAIN bounds, the SD-6 statement, the weights and the SD-8 wording") {
    val md = Report.markdown(result)
    val pooled = md.substring(md.indexOf("### Pooled"))
    assert(pooled.split("\n").count(_.startsWith("UNCERTAIN rows are excluded")) == 2)
    assert(md.contains(Report.ThresholdStatement) && md.contains("not a mandatory accuracy target"))
    Report.Weights.foreach(w => assert(md.contains(w)))
    assert(md.contains("TITLE: no tokens 0; tokens equal with at least 3 tokens +40"))
    assert(md.contains("COAUTHOR (only with no shared work): absent 0; >= 3 +25"))
    assert(md.contains("can learn the label class of that entry's pair"))
    val js = ujson.read(Report.json(result))
    assert(js("pooledBounds")("WORK")("uncertainAsSame")("table")("n").num > 0)
    assert(js("thresholdStatement").str == Report.ThresholdStatement)
    assert(js("errorAnalysisStatement").str.contains("can learn the label class"))
    // Item 6: the conflict-rate interval is required, not "extra"; F1 has none.
    assert(!md.contains("extra") && !js("numberFormat").obj.contains("conflictRateIntervalIsExtra"))
    assert(js("numberFormat")("intervals").arr.map(_.str).contains("conflictRate"))
  }

  test("N11: synthetic reports mark every stand-in digest, run ID and commit with SYN-") {
    val md = Report.markdown(result)
    val js = ujson.read(Report.json(result))
    assert(js("freezeManifestSha256").str == "SYN-" + result.freezeSha256)
    assert(js("codeCommit").str.startsWith("SYN-") && js("synPrefixed").bool)
    assert(js("findings")(0)("decisionRunId").str.startsWith("SYN-run-"))
    assert(js("findings")(0)("dcSha256").str.startsWith("SYN-"))
    assert(js("findings")(0)("returnFileSha256").str.startsWith("SYN-"))
    assert(js("policies").obj.values.forall(_.str.startsWith("SYN-")))
    assert(md.contains("`SYN-" + result.freezeSha256 + "`"))
    // No bare 64-hex value is printed in synthetic mode.
    val bare = "(?<![-0-9a-f])[0-9a-f]{64}(?![0-9a-f])".r
    assert(bare.findFirstIn(md).isEmpty && bare.findFirstIn(Report.json(result)).isEmpty)
    // An evaluate-mode result is not prefixed.
    val real = result.copy(mode = Mode.Evaluate)
    assert(ujson.read(Report.json(real))("freezeManifestSha256").str == result.freezeSha256)
  }

  // ---- Items 13, 15 and 16: freeze-manifest pins and acceptance ------------------------------------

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

  private def evaluateProblems(m: FreezeManifest) =
    FreezeManifest.parse(FreezeManifest.write(m), Mode.Evaluate).left.toOption.getOrElse(Vector())

  test("item 15: evaluate mode refuses unless er-evaluation-v1 is ACCEPTED with a record") {
    assert(FreezeManifest.PoliciesNeedingAcceptance.contains("er-evaluation-v1"))
    assert(evaluateProblems(realShaped).isEmpty)
    def ev(f: PolicyPin => PolicyPin) =
      realShaped.copy(policies =
        realShaped.policies.map(p => if (p.label == "er-evaluation-v1") f(p) else p)
      )
    assert(
      evaluateProblems(ev(_.copy(status = "DRAFT"))) ==
        Vector("policy er-evaluation-v1 is not ACCEPTED")
    )
    assert(
      evaluateProblems(ev(_.copy(acceptanceRecord = " "))) ==
        Vector("policy er-evaluation-v1 has no acceptance record")
    )
    // Synthetic-label test mode runs before any acceptance.
    assert(FreezeManifest.parse(FreezeManifest.write(input.freeze), Mode.Synthetic).isRight)
  }

  test("item 15: acceptance is read from the manifest and bound by hash, never from a Status row") {
    // A policy file whose Status row says ACCEPTED does not help a DRAFT manifest entry, and one
    // whose Status row says DRAFT does not hurt an ACCEPTED one: only the hash binding reads it.
    val repo = freshDir("status-")
    val la = utf8("| Status | **DRAFT. Not accepted.** |\n")
    val laSha = Digests.sha256Hex(la)
    val files = FreezeManifest.RequiredPolicies.map { l =>
      val bytes =
        if (l == "match-scoring-v1")
          utf8(
            "| Inputs, pinned | `llm-adjudication-v1.md` (LA): accepted SHA-256 `" + laSha + "`. |\n"
          )
        else if (l == "llm-adjudication-v1") la
        else utf8("| Status | **DRAFT. Not accepted.** |\n" + l)
      write(repo.resolve("policy/" + l + ".md"), bytes)
      PolicyPin(l, "policy/" + l + ".md", Digests.sha256Hex(bytes), "ACCEPTED", "record SYN")
    }
    val prompt = utf8("SYN prompt\n")
    val pin = utf8(
      "{\"promptVersion\": \"" + FreezeManifest.PinnedPromptVersion + "\", \"sha256\": \"" +
        Digests.sha256Hex(prompt) + "\"}\n"
    )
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
          FreezeManifest.PinnedPromptVersion,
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
    // Changing the EV bytes (even only its Status row) breaks the hash binding.
    write(repo.resolve("policy/er-evaluation-v1.md"), utf8("| Status | **ACCEPTED.** |\n"))
    assert(
      FreezeManifest.bindingProblems(m, repo) ==
        Vector("policy/er-evaluation-v1.md: SHA-256 differs from the freeze manifest")
    )
  }

  test("item 13: the prompt pin is prompt.md v3 d83c7721; v1 and v2 are refused in evaluate mode") {
    assert(
      FreezeManifest.PinnedPromptSha256 == "d83c7721b2a16ba3256226b914692fc7be38ef79154a824f9de93093cd781ded"
    )
    assert(FreezeManifest.PinnedPromptVersion == "llm-adjudication-prompt-v3")
    assert(RealConstants.Fixed.pinnedPromptSha256 == FreezeManifest.PinnedPromptSha256)
    def withPin(version: String, sha: String) =
      realShaped.copy(adjudicator =
        realShaped.adjudicator.copy(promptPin =
          realShaped.adjudicator.promptPin.copy(promptVersion = version, promptSha256 = sha)
        )
      )
    assert(
      evaluateProblems(withPin("llm-adjudication-prompt-v2", FreezeManifest.PinnedPromptSha256)) ==
        Vector("the pinned prompt label is not llm-adjudication-prompt-v3")
    )
    assert(
      evaluateProblems(
        withPin(
          "llm-adjudication-prompt-v3",
          "c9b56db633b8a3629a035503ac1d00a33f87897eea7adddb5e4495a9ed8bd95a"
        )
      ) == Vector("the pinned prompt SHA-256 is not d83c7721...")
    )
    // The repository's own pin file and prompt agree with the constants.
    val repoRoot = locateRepoRoot()
    val pinFile = repoRoot.resolve(FreezeManifest.PromptPinPath)
    val pin = ujson.read(Files.readAllBytes(pinFile))
    assert(pin("promptVersion").str == FreezeManifest.PinnedPromptVersion)
    assert(pin("sha256").str == FreezeManifest.PinnedPromptSha256)
    val prompt = repoRoot.resolve(pin("file").str)
    assert(Digests.sha256Hex(Files.readAllBytes(prompt)) == FreezeManifest.PinnedPromptSha256)
    // The synthetic fixtures carry the v3 label.
    assert(input.freeze.adjudicator.promptPin.promptVersion == "llm-adjudication-prompt-v3")
  }

  private def locateRepoRoot(): Path = {
    var p: Path = TestSupport.base
    while (p != null && !Files.isRegularFile(p.resolve(FreezeManifest.PromptPinPath)))
      p = p.getParent
    assert(p != null, "the repository root holding the prompt pin was not found")
    p
  }

  test("item 16: the stub identity comes from the core label constants") {
    import scholarchain.domain.LlmAdjudicationLabel
    assert(FreezeManifest.StubModelVersion == LlmAdjudicationLabel.StubModelVersion)
    assert(FreezeManifest.StubPromptVersion == LlmAdjudicationLabel.StubPromptVersion)
    assert(FreezeManifest.AdjudicationPolicyVersion == LlmAdjudicationLabel.PolicyVersion)
  }

  test("item 8 (N10): the freeze ID scan refuses OpenAlex author IDs, never echoing them") {
    val m =
      input.freeze.copy(development = input.freeze.development.copy(statement = "A5000387389"))
    val p = FreezeManifest.parse(FreezeManifest.write(m), Mode.Synthetic).left.toOption.get
    assert(
      p == Vector("the freeze manifest holds an OpenAlex author ID (A<digits>) (review 577 N10)")
    )
  }

  // ---- Item 11 (N13): package entries -------------------------------------------------------------

  private def own(f: ujson.Obj => Unit): Either[Vector[String], PackageEntries] = {
    val v = ujson.read(PackageEntries.write(input.entries)).asInstanceOf[ujson.Obj]
    f(v)
    PackageEntries.parse(utf8(ujson.write(v)), SyntheticFixtures.Set)
  }

  test("N13: the own form refuses non-integers, unknown members, duplicate K and bad numbering") {
    assert(own(_ => ()).isRight)
    def refused(f: ujson.Obj => Unit, text: String) =
      assert(own(f).left.toOption.get.exists(_.contains(text)), text)
    val schema = "package entries do not follow " + PackageEntries.SchemaVersion
    refused(_("entries").arr(0)("card") = 1.5, schema)
    refused(_("entries").arr(0)("card") = "1", schema)
    refused(_("entries").arr(0)("surprise") = 1, schema)
    refused(_("surprise") = 1, schema)
    refused(
      v => {
        val m = v("entries").arr.indexWhere(_("kind").str == "MENTION")
        v("entries").arr(m)("leftPosition") = 0.5
      },
      schema
    )
    refused(_("entries").arr(0)("card") = 999, "not exactly 1 to")
    refused(
      _("entries").arr(1)("K") = ujson.read(PackageEntries.write(input.entries))("entries")(0)("K"),
      "a K is listed on two cards"
    )
  }

  test("4e must hold exactly 24 entries in evaluate mode") {
    val constants = RealConstants.Fixed.copy(setFourE = SyntheticFixtures.Set)
    def entries(in: SyntheticInput, mode: Mode) =
      Runner.entriesFor(
        new EvaluationSession(mode, constants),
        SyntheticFixtures.Set,
        in.entriesBytes,
        in.authorization,
        in.freeze.sets.head,
        in.freeze.sets.head.binding.get
      )
    assert(input.entries.entries.size == 24 && entries(input, Mode.Evaluate).isRight)
    val short = SyntheticFixtures.build(pairs = SyntheticFixtures.Pairs.dropRight(1))
    assert(
      entries(short, Mode.Evaluate).left.toOption.get
        .exists(_.contains("must hold exactly 24 entries"))
    )
    assert(entries(short, Mode.Synthetic).isRight)
  }

  // ---- Item 10 (N12): the ids-first validator ----------------------------------------------------

  test("N12: with idsFirst a non-member refuses before any label field is examined") {
    val text = new String(input.returnBytes, "UTF-8")
    val firstId = input.entries.entries.head.candidateId
    val bad = utf8(text.replace(firstId, "mc1:" + "f" * 32).replace(",uncertain,", ",MAYBE,"))
    val m = input.entries.membership
    val strict = ReturnFile.validate(bad, m, input.entries.cards, idsFirst = true)
    assert(strict.left.toOption.get.map(_.rule).distinct == Vector(ReturnFile.Rules.Unknown))
    val full = ReturnFile.validate(bad, m, input.entries.cards)
    assert(full.left.toOption.get.map(_.rule).contains(ReturnFile.Rules.LabelInvalid))
    assert(ReturnFile.validate(input.returnBytes, m, input.entries.cards, idsFirst = true).isRight)
  }

  test("the tracked authorization carries the report location and round-trips") {
    val a = input.authorization
    assert(Authorization.parse(utf8(Authorization.write(a))) == Right(a))
    assert(
      Authorization
        .parse(utf8(Authorization.write(a.copy(reportLocation = ""))))
        .left
        .toOption
        .get
        .contains("the authorization names no report location")
    )
    assert(
      Paths.get(SyntheticTree.write(freshDir("auth-")).toOption.get.reportDir.toString).isAbsolute
    )
  }
}
