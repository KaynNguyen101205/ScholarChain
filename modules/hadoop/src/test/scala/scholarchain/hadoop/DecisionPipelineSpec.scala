package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scala.jdk.CollectionConverters.*

import org.apache.hadoop.fs.Path as HadoopPath
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DecisionRunCompletion,
  MatchCandidate,
  MatchDecisionV2,
  MatchOutcome,
  MatchPath,
  PairQueueReason,
  PairReviewQueueItem,
  ResolutionWire,
  WireJson,
  WireValue
}
import scholarchain.matching.{DecisionInputs, MatchScoringV1}

import DecisionChainFixture.*
import DecisionRunFixture.ok

// J10 (work order 5A-HE-J10; JOBS.md, "J10 MatchDecisionJob, the decision run"): runs committed
// through the test-only accepted scoring set over the SYNTHETIC candidate chain; the decisions are
// exactly those of the core function (and its score values those of core's independent vectors);
// every outcome and path through the reducer's step; the INTEGRITY mappings; the evidence-class
// guards (SD-13 and the F-17 seam guard); the DRAFT policy refused on the Production path; REAL
// input under Production and the accepted match-scoring-v1 bytes passing both (record 701 A4, work
// order 5A-HE-MS-ACC, stopped before staging); the configuration check; U2, F7 and the in-run
// check; determinism (C1, and R = 1 against R = 2).
class DecisionPipelineSpec extends AnyFunSuite {

  private def synthetic(p: DecisionRunParams, seams: DecisionSeams = DecisionSeams()) =
    DecisionPipeline.runWith(p, SyntheticScoringAcceptance, seams)

  private def succeeded(r: DecisionRunResult): DecisionRunResult = {
    assert(r.outcome == RunOutcome.Succeeded, r.resultLine + " " + r.detail)
    r
  }

  private def noRunDirectory(p: DecisionRunParams): Unit =
    assert(!Files.exists(p.runRoot, LinkOption.NOFOLLOW_LINKS), "the run root exists")

  private def refused(r: DecisionRunResult, code: String, p: DecisionRunParams): Unit = {
    withClue(r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Refused)(r.outcome)
      assertResult(Some(code))(r.refusalCode)
      assertResult(None)(r.runDir)
      assert(!r.decisionPublished && !r.outcomeWritten)
    }
    noRunDirectory(p)
  }

  private def completionOf(runDir: Path): DecisionRunCompletion =
    ok(
      DecisionRunCompletion.readBytes(
        Files.readAllBytes(runDir.resolve(DecisionRunGate.CompletionName))
      )
    )

  private def outcomeFields(runDir: Path): Map[String, WireValue] =
    WireJson
      .parse(
        new String(
          Files.readAllBytes(runDir.resolve(DecisionRunGate.OutcomeName)),
          StandardCharsets.UTF_8
        )
      )
      .toOption
      .collect { case WireValue.WObject(f) => f.toMap }
      .getOrElse(fail("the outcome is not a JSON object"))

  private def str(f: Map[String, WireValue], n: String): Option[String] =
    f.get(n).collect { case WireValue.WString(v) => v }

  /** The decision lines of a committed run, in listed order. */
  private def lines(runDir: Path): Vector[Array[Byte]] =
    completionOf(runDir).files.flatMap(f =>
      DecisionRunGate.splitLines(Files.readAllBytes(runDir.resolve(f.path)))
    )

  private def texts(runDir: Path): Vector[String] =
    lines(runDir).map(l => new String(l, StandardCharsets.UTF_8))

  private def decisions(runDir: Path): Vector[MatchDecisionV2] =
    lines(runDir).map(l => ok(ResolutionWire.decodeLine(MatchDecisionV2, l)))

  // ---- the control ----------------------------------------------------------------------------

  private lazy val control: (DecisionRunParams, DecisionRunResult) = {
    val p = params(caseDir("control"))
    (p, succeeded(synthetic(p)))
  }

  test("control: a SYNTHETIC run commits under the test-only set, and its gate binds it") {
    val (_, r) = control
    val runDir = r.runDir.get
    assertResult(Some(DblpPipeline.CommittedState))(r.decisionRunCompletion)
    assert(r.decisionPublished && r.outcomeWritten)
    assertResult(Some(DecisionPipeline.Synthetic))(r.evidenceClass)
    val read = DecisionRunGate.openDecisionRun(runDir)
    assert(DecisionRunGate.binds(read, Rid, Snapshot), read)
    val present = read.asInstanceOf[DecisionRunRead.Present]
    assertResult(DecisionPipeline.Synthetic)(present.outcomeEvidenceClass)
    val dc = present.completion
    assertResult(MatchScoringV1.PolicyVersion)(dc.decisionPolicyVersion)
    assertResult(DecisionPipeline.Synthetic)(dc.evidenceClass)
    assertResult(Vector(DecisionJobNames.Decision))(dc.jobs.map(_.job))
    assertResult(candidates.size.toLong)(dc.records)
    assertResult(candidateRun.runId)(dc.candidate.runId)
    assertResult(candidateRun.runDir.toAbsolutePath.normalize.toString)(dc.candidate.runDir)
    assertResult(
      ResolutionChainFixture.candidateEntry.completionSha256
    )(dc.candidate.completionSha256)
    assertResult(ResolutionChainFixture.roleEntries)(dc.upstreams)
    assert(dc.files.forall(_.path.startsWith("MatchDecisionJob/output/decisions/part-r-")))
    // The outcome: the 23 members of decision-run-outcome-v1, SUCCEEDED and COMMITTED.
    val o = outcomeFields(runDir)
    assertResult(DecisionRunOutcomeRule.Members.toSet)(o.keySet)
    assertResult(Some("SUCCEEDED"))(str(o, "outcome"))
    assertResult(Some("COMMITTED"))(str(o, "decisionRunCompletion"))
    assertResult(
      Some(
        DecisionRunFixture.sha256(
          Files.readAllBytes(runDir.resolve(DecisionRunGate.CompletionName))
        )
      )
    )(
      str(o, "decisionRunCompletionSha256")
    )
    // The layout below the output directory: decisions, the job completion, _SUCCESS, sidecars.
    val output = runDir.resolve("MatchDecisionJob/output")
    val top = Files.list(output).iterator().asScala.map(_.getFileName.toString).toSet
    assert(
      top.subsetOf(Set("decisions", "job-completion.json", "_SUCCESS", "._SUCCESS.crc")),
      top
    )
    assert(!Files.exists(runDir.resolve(DecisionPipeline.StagedName)))
  }

  test("counters: the closed catalog, the invariants, and one per outcome and path") {
    val (_, r) = control
    val n = candidates.size.toLong
    assertResult(n)(r.counter(DecisionCounters.InputCandidates))
    assertResult(n)(r.counter(DblpCounters.Input))
    assertResult(n)(r.counter(DblpCounters.Accepted))
    assertResult(n)(r.counter(DblpCounters.EmittedPair))
    assertResult(0L)(r.counter(DblpCounters.Rejected))
    assertResult(0L)(r.counter(DblpCounters.SchemaFailure))
    val ds = decisions(r.runDir.get)
    DecisionCounters.Outcomes.foreach(o =>
      assertResult(ds.count(_.outcome == o).toLong, o)(r.counter(DecisionCounters.outcome(o)))
    )
    DecisionCounters.Paths.foreach(p =>
      assertResult(ds.count(_.matchPath.contains(p)).toLong, p)(r.counter(DecisionCounters.path(p)))
    )
    DecisionCounters.Kinds.foreach(k =>
      assertResult(ds.count(_.subjectKind == k).toLong, k)(r.counter(DecisionCounters.kind(k)))
    )
    assertResult(r.counter(DecisionCounters.path(MatchPath.LlmAdjudicated)))(
      r.counter(DecisionCounters.StubAdjudications)
    )
    assertResult(12)(DecisionCounters.Catalog.size)
    // Every catalog counter is recorded, zero or not, in the job report.
    val group = r.jobs.head.counters(DecisionCounters.Group)
    assertResult(DecisionCounters.Catalog.map(_.name).toSet)(group.keySet)
  }

  // ---- the decisions are core's ---------------------------------------------------------------

  test("the decision lines are exactly core's MatchScoringV1.decide on each published candidate") {
    val (_, r) = control
    val dc = completionOf(r.runDir.get)
    val inputs = ok(DecisionInputs.fromCompletion(dc))
    assertResult(DecisionChainFixture.inputs)(inputs)
    val expected = candidates
      .map(c =>
        MatchScoringV1
          .decide(c, inputs, Rid)
          .fold(
            e => fail(e.toString),
            d =>
              new String(
                ResolutionWire.encodeLine(MatchDecisionV2, d.decision),
                StandardCharsets.UTF_8
              )
          )
      )
      .sorted
    assertResult(expected)(texts(r.runDir.get).sorted)
    // Provenance: producer, run, policy, and the two candidate sources.
    decisions(r.runDir.get).foreach { d =>
      assertResult(DecisionJobNames.Decision)(d.provenance.producer)
      assertResult(Rid)(d.provenance.runId)
      assertResult(Some(MatchScoringV1.PolicyVersion))(d.provenance.policyVersion)
      assertResult(2)(d.provenance.sources.size)
    }
  }

  /** The score text of each W in core's independently generated vectors (the 181-value table). */
  private lazy val vectorScores: Map[Long, BigDecimal] = {
    val file = DblpTestSupport.repositoryRoot.resolve(
      "modules/core/src/test/resources/matching/match-scoring-vectors.synthetic.json"
    )
    val tree =
      WireJson.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).toOption.get
    val scores = tree match {
      case WireValue.WObject(f) => f.collectFirst { case ("scores", WireValue.WArray(a)) => a }.get
      case _                    => fail("the vectors are not an object")
    }
    scores.map {
      case WireValue.WObject(f) =>
        val w = f.collectFirst { case ("w", WireValue.WNumber(t)) => t.toLong }.get
        val t = f.collectFirst { case ("text", WireValue.WString(t)) => BigDecimal(t) }.get
        w -> t
      case other => fail("not a score row: " + other)
    }.toMap
  }

  private def checkScore(d: MatchDecisionV2): Unit = {
    val w = d.scoring.reasonCodes.last.stripPrefix("POINTS=").toLong
    d.outcome match {
      case MatchOutcome.Accepted | MatchOutcome.Rejected =>
        assertResult(Some(vectorScores(w)), d.decisionId.value)(d.scoring.score.map(BigDecimal(_)))
      case _ => assertResult(None)(d.scoring.score)
    }
  }

  test("the scores of the SYN chain's decisions are those of core's independent vectors") {
    val (_, r) = control
    val ds = decisions(r.runDir.get)
    assert(ds.nonEmpty)
    ds.foreach(checkScore)
    assertResult(181)(vectorScores.size)
  }

  // ---- every outcome and path through the reducer's step --------------------------------------

  private def decide(c: MatchCandidate): MatchDecisionV2 =
    DecisionStep
      .decideLine(ResolutionWire.encodeLine(MatchCandidate, c), DecisionChainFixture.inputs, Rid)
      .fold(e => fail(e.toString), _.decision)

  private val examples
      : Vector[(String, () => MatchCandidate, MatchOutcome, MatchPath, Vector[String])] =
    Vector(
      (
        "E1",
        () =>
          work(
            "exactId.doiShared" -> p(1),
            "exactId.doiDisjoint" -> p(0),
            "title.tokensEqual" -> p(1),
            "title.tokenInter" -> p(6),
            "title.tokenUnion" -> p(6),
            "year.distance" -> p(0),
            "authors.firstFamilyEqual" -> p(1),
            "authors.keyInter" -> p(3),
            "authors.keyUnion" -> p(3),
            "authors.countLeft" -> p(3),
            "authors.countRight" -> p(3)
          ),
        MatchOutcome.Accepted,
        MatchPath.ExactId,
        Vector("X-W-DOI-SHARED")
      ),
      (
        "E2",
        () =>
          work(
            "exactId.doiShared" -> p(1),
            "exactId.doiDisjoint" -> p(0),
            "title.tokensEqual" -> p(0),
            "title.tokenInter" -> p(1),
            "title.tokenUnion" -> p(9),
            "year.distance" -> p(4),
            "authors.firstFamilyEqual" -> p(1),
            "authors.keyInter" -> p(3),
            "authors.keyUnion" -> p(3),
            "authors.countLeft" -> p(3),
            "authors.countRight" -> p(3)
          ),
        MatchOutcome.Conflict,
        MatchPath.ExactId,
        Vector("X-W-DOI-SHARED-UNCORROBORATED")
      ),
      (
        "E4",
        () =>
          work(
            "exactId.doiShared" -> mr,
            "exactId.doiDisjoint" -> mr,
            "title.tokensEqual" -> p(1),
            "title.tokenInter" -> p(5),
            "title.tokenUnion" -> p(5),
            "year.distance" -> p(0),
            "authors.firstFamilyEqual" -> p(1),
            "authors.keyInter" -> p(4),
            "authors.keyUnion" -> p(4),
            "authors.countLeft" -> p(4),
            "authors.countRight" -> p(4)
          ),
        MatchOutcome.Accepted,
        MatchPath.DeterministicBibliographic,
        Vector("D-W-TITLE-YEAR-AUTHORS")
      ),
      (
        "E5",
        () =>
          work(
            "title.tokensEqual" -> p(1),
            "title.tokenInter" -> p(5),
            "title.tokenUnion" -> p(5),
            "year.distance" -> p(0),
            "authors.firstFamilyEqual" -> p(0),
            "authors.keyInter" -> p(0),
            "authors.keyUnion" -> p(6),
            "authors.countLeft" -> p(2),
            "authors.countRight" -> p(6)
          ),
        MatchOutcome.Unresolved,
        MatchPath.LlmAdjudicated,
        Vector("P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN")
      ),
      (
        "near-neutral",
        () => work(),
        MatchOutcome.Unresolved,
        MatchPath.Probabilistic,
        Vector("P-UNRESOLVED-BAND")
      ),
      (
        "E7",
        () =>
          mention(
            "work.titleTokenInter" -> p(2),
            "work.titleTokenUnion" -> p(11),
            "work.yearDistance" -> p(2),
            "name.familyEqual" -> p(1),
            "name.firstGivenEqual" -> p(1),
            "name.initialsCompatible" -> p(1),
            "name.foldedEqual" -> p(1),
            "coauthor.keyInter" -> p(2),
            "coauthor.keyUnion" -> p(4)
          ),
        MatchOutcome.Accepted,
        MatchPath.Probabilistic,
        Vector("P-ACCEPT")
      ),
      (
        "E10",
        () =>
          mention(
            "exactId.orcidShared" -> p(1),
            "exactId.orcidDisjoint" -> p(0),
            "name.familyEqual" -> p(0),
            "name.foldedEqual" -> p(0),
            "name.familyEditDistance" -> p(4),
            "work.exactIdShared" -> p(1),
            "position.left" -> p(1),
            "position.right" -> p(1)
          ),
        MatchOutcome.Conflict,
        MatchPath.ExactId,
        Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE")
      ),
      (
        "E16",
        () =>
          mention(
            "exactId.conflictsRight" -> p(2),
            "work.exactIdShared" -> p(0),
            "name.familyEqual" -> p(0),
            "name.foldedEqual" -> p(0),
            "name.familyEditDistance" -> p(6),
            "name.initialsCompatible" -> p(1),
            "coauthor.keyInter" -> p(0),
            "coauthor.keyUnion" -> p(5)
          ),
        MatchOutcome.Rejected,
        MatchPath.Probabilistic,
        Vector("P-REJECT")
      )
    )

  test("each outcome and each path, through the reducer's step (MS section 11 examples)") {
    val got = examples.map { case (name, build, outcome, path, rules) =>
      val d = decide(build())
      withClue(name + ": " + d.scoring.reasonCodes) {
        assertResult(outcome)(d.outcome)
        assertResult(Some(path))(d.matchPath)
        assertResult(rules)(d.rulesFired)
        checkScore(d)
      }
      d
    }
    assertResult(DecisionCounters.Outcomes.toSet)(got.map(_.outcome).toSet)
    assertResult(DecisionCounters.Paths.toSet)(got.flatMap(_.matchPath).toSet)
  }

  test("complete records E4, E5 and E16 as match-scoring-v1 section 11 states them") {
    def codes(name: String) = decide(examples.find(_._1 == name).get._2())
    val e4 = codes("E4")
    assertResult(
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_DIST_0",
        "FIRST_FAMILY_EQUAL",
        "AUTHOR_J_GE_80",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "TITLE_YEAR_AUTHORS_EXACT",
        "POINTS=80"
      )
    )(e4.scoring.reasonCodes)
    assertResult(Some(0.9961))(e4.scoring.score)
    assertResult(None)(e4.scoring.adjudicationRef)
    val e5 = codes("E5")
    assertResult(
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_DIST_0",
        "FIRST_FAMILY_DIFFERENT",
        "AUTHOR_J_LT_20",
        "TEAM_SIZE_FAR",
        "DOI_ABSENT",
        "LLM_ROUTED",
        "LLM_OFFLINE_STUB_ABSTAIN",
        "SYNTHETIC_OFFLINE_ADJUDICATION",
        "POINTS=10"
      )
    )(e5.scoring.reasonCodes)
    assertResult(None)(e5.scoring.score)
    assert(e5.scoring.adjudicationRef.exists(_.startsWith("adj1:")))
    val e16 = codes("E16")
    assertResult(
      Vector(
        "FAMILY_DIFFERENT",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_NONE_OF_MANY",
        "ORCID_ABSENT",
        "SIDE_ID_CONFLICT",
        "POINTS=-35"
      )
    )(e16.scoring.reasonCodes)
    assertResult(Some(0.0812))(e16.scoring.score)
  }

  test("the queue item of each CONFLICT and UNRESOLVED example, and none for the others") {
    val queueRid = DecisionRunFixture.runId(0x5a0e2bL)
    examples.foreach { case (name, build, outcome, _, _) =>
      val d = decide(build())
      val item = PairReviewQueueItem.fromDecision(d, queueRid)
      outcome match {
        case MatchOutcome.Conflict =>
          assertResult(Some(PairQueueReason.IdentifierConflict), name)(
            item.toOption.map(_.queueReason)
          )
        case MatchOutcome.Unresolved =>
          assertResult(Some(PairQueueReason.EvidenceInsufficient), name)(
            item.toOption.map(_.queueReason)
          )
        case _ => assert(item.isLeft, name)
      }
    }
  }

  test("INTEGRITY at the step: a decode failure and every core Left are DECISION_NOT_PRODUCED") {
    val garbage = "{\"not\":\"a candidate\"}".getBytes(StandardCharsets.UTF_8)
    assertResult(
      Some((DecisionOutputs.DecisionNotProduced, DecisionOutputs.UpstreamDecodeFailed))
    )(
      DecisionStep
        .decideLine(garbage, DecisionChainFixture.inputs, Rid)
        .left
        .toOption
        .map(e => (e._1, e._2))
    )
    // A Dc label pair other than the candidate's: CANDIDATE_LABEL_MISMATCH (MS section 9, check 1).
    val v2 = ok(
      DecisionInputs.create(
        DecisionChainFixture.inputs.dblpSnapshot,
        DecisionChainFixture.inputs.openalexSnapshot,
        "blocking-key-v2",
        "candidate-features-v2",
        DecisionChainFixture.inputs.dblpExtractCompletionSha256,
        DecisionChainFixture.inputs.sourceNormalizeCompletionSha256
      )
    )
    assertResult(Some((DecisionOutputs.DecisionNotProduced, "CANDIDATE_LABEL_MISMATCH")))(
      DecisionStep.decide(work(), v2, Rid).left.toOption.map(e => (e._1, e._2))
    )
    // Both DOI flags PRESENT and not complements: INVALID_FEATURE_LIST (record 690, check 3).
    val badFlags = work("exactId.doiShared" -> p(1), "exactId.doiDisjoint" -> p(1))
    assertResult(Some((DecisionOutputs.DecisionNotProduced, "INVALID_FEATURE_LIST")))(
      DecisionStep
        .decide(badFlags, DecisionChainFixture.inputs, Rid)
        .left
        .toOption
        .map(e => (e._1, e._2))
    )
  }

  // ---- INTEGRITY through the job --------------------------------------------------------------

  private def withExtraInput(dir: Path, content: Array[Byte]): DecisionSeams = {
    val extra = dir.resolve("extra-input").resolve("part-extra")
    Files.createDirectories(extra.getParent)
    Files.write(extra, content)
    DecisionSeams(customize = j => FileInputFormat.addInputPath(j, new HadoopPath(extra.toUri)))
  }

  private def failedNotStaged(r: DecisionRunResult, reason: String, inner: Option[String]): Unit =
    withClue(r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Failed)(r.outcome)
      assertResult(Some(reason))(r.failureReason)
      if (inner.isDefined) assertResult(inner)(r.innerReason)
      assertResult(Some(DblpPipeline.NotStagedState))(r.decisionRunCompletion)
      assert(!r.decisionPublished && r.outcomeWritten)
      val runDir = r.runDir.get
      assert(!Files.exists(runDir.resolve(DecisionRunGate.CompletionName)))
      val o = outcomeFields(runDir)
      assertResult(Some(reason))(str(o, "failureReason"))
      assertResult(Some(DblpPipeline.NotStagedState))(str(o, "decisionRunCompletion"))
      // The decision-run gate never binds it.
      assert(!DecisionRunGate.binds(DecisionRunGate.openDecisionRun(runDir), Rid, Snapshot))
    }

  test("a candidate line that does not decode fails the job INTEGRITY DECISION_NOT_PRODUCED") {
    val dir = caseDir("integrity-decode")
    val r =
      synthetic(params(dir), withExtraInput(dir, "not json\n".getBytes(StandardCharsets.UTF_8)))
    failedNotStaged(
      r,
      DecisionOutputs.DecisionNotProduced,
      Some(DecisionOutputs.UpstreamDecodeFailed)
    )
  }

  test("a candidate given twice fails the job INTEGRITY DUPLICATE_UPSTREAM_RECORD") {
    val dir = caseDir("integrity-duplicate")
    val line = ResolutionWire.encodeLine(MatchCandidate, candidates.head) :+ 0x0a.toByte
    val r = synthetic(params(dir), withExtraInput(dir, line))
    // DUPLICATE_UPSTREAM_RECORD carries itself as innerReason (JOBS.md, J10), with the key in the
    // detail.
    failedNotStaged(
      r,
      DecisionOutputs.DuplicateUpstreamRecord,
      Some(DecisionOutputs.DuplicateUpstreamRecord)
    )
    assertResult(Some(DecisionOutputs.DuplicateUpstreamRecord))(r.innerReason)
    assert(r.detail.contains(candidates.head.candidateId.value), r.detail)
  }

  test("a decision line above maxDecisionLineBytes is BOUND_EXCEEDED, never a shortened line") {
    val dir = caseDir("line-bound")
    val p = params(dir)
    val r = synthetic(p.copy(bounds = p.bounds.copy(maxDecisionLineBytes = 64L)))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assertResult(Some(DecisionPipeline.Bound.DecisionLine))(r.boundKind)
    assertResult(Some(DblpPipeline.NotStagedState))(r.decisionRunCompletion)
  }

  // ---- U2, F7 and the in-run check ------------------------------------------------------------

  /** The production candidate gate, with a changed completion SHA-256 from its `from`-th call. */
  private def changingGate(from: Int): DecisionSeams = {
    var calls = 0
    val production = DecisionSeams()
    DecisionSeams(candidateGate = (fs, dir, id, s) => {
      calls += 1
      production.candidateGate(fs, dir, id, s).map { r =>
        if (calls < from) r
        else
          CandidateGateResult(
            new CandidatePublished(r.published.jobs, r.published.completion, "sha256:" + "0" * 64),
            r.evidenceClass,
            r.outcomeText
          )
      }
    })
  }

  test("U2: a candidate run that changed after the job is FAILED UPSTREAM_CHANGED, NOT_STAGED") {
    val r = synthetic(params(caseDir("u2")), changingGate(2))
    failedNotStaged(r, DecisionPipeline.Failure.UpstreamChanged, None)
  }

  test("F7 (D6): a strict foreign Dc of this RunId and snapshot under NOT_STAGED is refused") {
    val (_, c) = control
    val foreignBytes = Files.readAllBytes(c.runDir.get.resolve(DecisionRunGate.CompletionName))
    val base = changingGate(2)
    val seams = base.copy(afterJob =
      runDir => Files.write(runDir.resolve(DecisionRunGate.CompletionName), foreignBytes)
    )
    val r = synthetic(params(caseDir("f7")), seams)
    withClue(r.detail) {
      assertResult(Some(DecisionPipeline.Failure.UpstreamChanged))(r.failureReason)
      assertResult(Some(DblpPipeline.NotStagedState))(r.decisionRunCompletion)
      assert(!r.decisionPublished)
      assert(r.detail.contains("nothing was staged"), r.detail)
    }
    val o = outcomeFields(r.runDir.get)
    assertResult(Some(WireValue.WBool(false)))(o.get("decisionPublished"))
  }

  test("the in-run check refuses a changed decision file: DECISION_CHECK_REFUSED, REVOKED") {
    val seams = DecisionSeams(afterCommit = runDir => {
      val dc = completionOf(runDir)
      val f = runDir.resolve(dc.files.head.path)
      Files.write(f, Files.readAllBytes(f) ++ "x\n".getBytes(StandardCharsets.UTF_8))
    })
    val r = synthetic(params(caseDir("in-run-size")), seams)
    withClue(r.detail) {
      assertResult(Some(DecisionPipeline.Failure.DecisionCheckRefused))(r.failureReason)
      assertResult(Some(ResolutionRefusal.WrongSize.wire))(r.innerReason)
      assertResult(Some(DblpPipeline.RevokedState))(r.decisionRunCompletion)
      assert(!r.decisionPublished)
    }
    assertResult(DecisionRunRead.Absent)(DecisionRunGate.openDecisionRun(r.runDir.get))
  }

  test("the in-run check refuses an unlisted file below the output: UNLISTED_FILE") {
    val seams = DecisionSeams(afterCommit =
      runDir =>
        Files.write(
          runDir.resolve("MatchDecisionJob/output/decisions/part-r-99999"),
          Array.emptyByteArray
        )
    )
    val r = synthetic(params(caseDir("in-run-unlisted")), seams)
    assertResult(Some(DecisionPipeline.Failure.DecisionCheckRefused), r.detail)(r.failureReason)
    assertResult(Some(ResolutionRefusal.UnlistedFile.wire))(r.innerReason)
    assertResult(Some(DblpPipeline.RevokedState))(r.decisionRunCompletion)
  }

  test("the in-run check accepts the control's committed run") {
    val (_, r) = control
    val staged = DecisionRunFixture.sha256(
      Files.readAllBytes(r.runDir.get.resolve(DecisionRunGate.CompletionName))
    )
    assertResult(Right(()))(
      DecisionRunGate.openDecisionRunInRun(
        r.runDir.get,
        Rid,
        Snapshot,
        staged,
        candidates.size.toLong,
        DecisionRunGate.ByteBound,
        "UTF-8"
      )
    )
    assertResult(Some(ResolutionRefusal.StagedCompletionMismatch))(
      DecisionRunGate
        .openDecisionRunInRun(
          r.runDir.get,
          Rid,
          Snapshot,
          "sha256:" + "1" * 64,
          candidates.size.toLong,
          DecisionRunGate.ByteBound,
          "UTF-8"
        )
        .left
        .toOption
        .map(_.code)
    )
    assertResult(Some(ResolutionRefusal.CompletionMismatch))(
      DecisionRunGate
        .openDecisionRunInRun(
          r.runDir.get,
          Rid,
          Snapshot,
          staged,
          candidates.size.toLong + 1L,
          DecisionRunGate.ByteBound,
          "UTF-8"
        )
        .left
        .toOption
        .map(_.code)
    )
  }

  // ---- determinism ----------------------------------------------------------------------------

  test("C1: another run root gives byte-identical decision files and Dc") {
    val (_, r) = control
    val r2 = succeeded(synthetic(params(caseDir("c1-root"))))
    val a = completionOf(r.runDir.get)
    assertResult(a.files)(completionOf(r2.runDir.get).files)
    assert(
      java.util.Arrays.equals(
        Files.readAllBytes(r.runDir.get.resolve(DecisionRunGate.CompletionName)),
        Files.readAllBytes(r2.runDir.get.resolve(DecisionRunGate.CompletionName))
      )
    )
  }

  test("R = 1 against R = 2 (and split size): the same multiset of decision lines") {
    val (_, r) = control
    val expected = texts(r.runDir.get).sorted
    val one = succeeded(synthetic(params(caseDir("r1"), reducers = 1, splitBytes = 256L)))
    assertResult(expected)(texts(one.runDir.get).sorted)
    assertResult(1)(completionOf(one.runDir.get).files.size)
  }

  // ---- the evidence-class guards, the accepted set and the configuration -----------------------

  /** The production candidate gate with every evidence class rewritten to REAL_SAMPLE_DERIVED. */
  private val realClass: DecisionSeams = {
    val production = DecisionSeams()
    DecisionSeams(candidateGate =
      (fs, dir, id, s) =>
        production.candidateGate(fs, dir, id, s).map { r =>
          val cc = r.published.completion
          CandidateGateResult(
            new CandidatePublished(
              r.published.jobs,
              cc.copy(upstreams =
                cc.upstreams.map(_.copy(evidenceClass = DecisionPipeline.RealSampleDerived))
              ),
              r.published.completionSha256
            ),
            DecisionPipeline.RealSampleDerived,
            r.outcomeText
          )
        }
    )
  }

  test("SD-13: the public run refuses the SYNTHETIC chain before any run directory exists") {
    // The DRAFT fixture and the live file, whose bytes Production accepts (5A-HE-MS-ACC).
    Vector(DraftPolicy, LivePolicy).zipWithIndex.foreach { case (policy, i) =>
      val p = params(caseDir("sd13-public-" + i), policy = policy)
      refused(DecisionPipeline.run(p), DecisionPipeline.Refusal.ProductionSyntheticInput, p)
    }
  }

  test(
    "SD-13: an upstream recording SYNTHETIC is refused under Production, whatever the candidate's class"
  ) {
    assertResult(Some(DecisionPipeline.Refusal.ProductionSyntheticInput))(
      DecisionPipeline
        .evidenceGuard(
          ScoringAcceptance.Production,
          "REAL_SAMPLE_DERIVED",
          Vector("REAL_SAMPLE_DERIVED", "SYNTHETIC")
        )
        .map(_._1)
    )
    assertResult(None)(
      DecisionPipeline.evidenceGuard(
        ScoringAcceptance.Production,
        "REAL_SAMPLE_DERIVED",
        Vector("REAL_SAMPLE_DERIVED")
      )
    )
    assertResult(None)(
      DecisionPipeline.evidenceGuard(SyntheticScoringAcceptance, "SYNTHETIC", Vector("SYNTHETIC"))
    )
    assertResult(Some(DecisionPipeline.Refusal.SyntheticRealInput))(
      DecisionPipeline
        .evidenceGuard(SyntheticScoringAcceptance, "REAL_SAMPLE_DERIVED", Vector.empty)
        .map(_._1)
    )
  }

  test(
    "the DRAFT policy is refused on the Production path: REAL input, SCORING_POLICY_NOT_ACCEPTED"
  ) {
    assertResult(Set(AcceptedSha256))(ScoringAcceptance.Production.acceptedSha256s)
    // The pinned DRAFT bytes, and the accepted bytes with one byte appended (a near miss).
    val dir = caseDir("draft-production")
    val nearMiss = dir.resolve("match-scoring-v1.near-miss.md")
    Files.write(nearMiss, Files.readAllBytes(LivePolicy) ++ Array[Byte](10.toByte))
    Vector(DraftPolicy, nearMiss).zipWithIndex.foreach { case (policy, i) =>
      val p = params(dir.resolve("case-" + i), policy = policy)
      val r = DecisionPipeline.runWith(p, ScoringAcceptance.Production, realClass)
      refused(r, DecisionPipeline.Refusal.ScoringPolicyNotAccepted, p)
      assert(
        r.detail.contains(ScoringAcceptance.policySha256(Files.readAllBytes(policy))),
        r.detail
      )
    }
  }

  test(
    "A4 control: REAL input under Production and the accepted MS passes SD-13 and the policy check"
  ) {
    // Record 701 A4. The run reaches its run directory and the job; the afterJob seam then stops it
    // before staging, so no REAL-class run is committed into the test tree.
    val stop = "A4 control: stopped before commit"
    val p = params(caseDir("a4-production-real"), policy = LivePolicy)
    val r = DecisionPipeline.runWith(
      p,
      ScoringAcceptance.Production,
      realClass.copy(afterJob = _ => throw new IllegalStateException(stop))
    )
    withClue(r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Failed)(r.outcome)
      assertResult(None)(r.refusalCode)
      assertResult(Some(DecisionPipeline.Failure.RunProtocolFailed))(r.failureReason)
      assert(r.detail.contains(stop))
      assertResult(Some(DblpPipeline.NotStagedState))(r.decisionRunCompletion)
      assertResult(None)(r.decisionRunCompletionSha256)
      assert(!r.decisionPublished && r.outcomeWritten)
      assertResult(candidates.size.toLong)(r.counter(DecisionCounters.InputCandidates))
    }
    val runDir = r.runDir.getOrElse(fail("no run directory"))
    assert(Files.isDirectory(runDir, LinkOption.NOFOLLOW_LINKS))
    Vector(
      DecisionPipeline.StagedName,
      DecisionPipeline.CompletionName,
      DecisionPipeline.RevokedName
    ).foreach(n => assert(!Files.exists(runDir.resolve(n), LinkOption.NOFOLLOW_LINKS), n))
    // The manifest records the REAL class and the accepted policy bytes.
    val manifest = WireJson
      .parse(
        new String(
          Files.readAllBytes(runDir.resolve(DecisionPipeline.RunManifestFile)),
          StandardCharsets.UTF_8
        )
      )
      .toOption
      .collect { case WireValue.WObject(f) => f.toMap }
      .getOrElse(fail("the manifest is not a JSON object"))
    assertResult(Some(DecisionPipeline.RealSampleDerived))(str(manifest, "evidenceClass"))
    assertResult(Some(AcceptedSha256))(str(manifest, "scoringPolicySha256"))
    assertResult(Some(LivePolicy.toString))(str(manifest, "scoringPolicyFile"))
    // The outcome is not SUCCEEDED, so the gate never binds the run.
    assertResult(Some("FAILED"))(str(outcomeFields(runDir), "outcome"))
    assert(!DecisionRunGate.binds(DecisionRunGate.openDecisionRun(runDir), Rid, Snapshot))
  }

  test("the test-only set refuses REAL input: SYNTHETIC_ACCEPTANCE_REAL_INPUT") {
    val p = params(caseDir("test-only-real"))
    refused(synthetic(p, realClass), DecisionPipeline.Refusal.SyntheticRealInput, p)
  }

  test("a configuration that does not state the label's values is refused INVALID_PARAMETER") {
    val dir = caseDir("config")
    val cases = Vector(
      configWith(dir, "accept.conf", "acceptThreshold = 0.93", "acceptThreshold = 0.9"),
      configWith(dir, "reject.conf", "rejectThreshold = 0.35", "rejectThreshold = 0.3"),
      configWith(dir, "band-min.conf", "llmBandMin = 0.65", "llmBandMin = 0.6"),
      configWith(dir, "band-max.conf", "llmBandMax = 0.93", "llmBandMax = 0.95"),
      configWith(
        dir,
        "policy.conf",
        "policyVersion = \"match-scoring-v1\"",
        "policyVersion = \"match-scoring-v2\""
      ),
      configWith(dir, "missing.conf", "  llmBandMax = 0.93\n", "")
    )
    cases.zipWithIndex.foreach { case (config, i) =>
      val p = params(dir.resolve("case-" + i), config = config)
      val r = synthetic(p)
      refused(r, DecisionPipeline.Refusal.InvalidParameter, p)
      assert(!r.detail.contains("0.9 ") && !r.detail.contains("v2"), r.detail)
    }
  }

  test("other refusals before the run directory: occupancy, the candidate gate, unsafe paths") {
    val (cp, _) = control
    val again = synthetic(cp)
    assertResult(Some(DecisionPipeline.Refusal.Occupied), again.detail)(again.refusalCode)
    val dir = caseDir("refusals")
    val missing =
      params(dir).copy(candidate = candidateRun.copy(runDir = dir.resolve("no-such-run")))
    val m = synthetic(missing)
    assertResult(Some(DecisionPipeline.Refusal.UpstreamRefused), m.detail)(m.refusalCode)
    assert(m.innerReason.isDefined)
    noRunDirectory(missing)
    val unsafe = params(dir).copy(snapshot = "../escape")
    assertResult(Some(DecisionPipeline.Refusal.UnsafeRunPath))(synthetic(unsafe).refusalCode)
    val same = params(dir).copy(runId = candidateRun.runId)
    assertResult(Some(DecisionPipeline.Refusal.InvalidParameter))(synthetic(same).refusalCode)
    val jvm = synthetic(params(dir), DecisionSeams(jvmSpecification = () => "21"))
    assertResult(Some(DecisionPipeline.Refusal.UnsupportedJvm))(jvm.refusalCode)
    val enc = synthetic(params(dir), DecisionSeams(fileNameEncoding = () => "ANSI_X3.4-1968"))
    assertResult(Some(DecisionPipeline.Refusal.FileNameEncoding))(enc.refusalCode)
    noRunDirectory(params(dir))
  }

  test("the input bounds refuse before the run directory: records, line bytes and input bytes") {
    val dir = caseDir("input-bounds")
    def with_(b: DecisionRunBounds => DecisionRunBounds): DecisionRunParams = {
      val p = params(dir)
      p.copy(bounds = b(p.bounds))
    }
    assertResult(Some(DecisionPipeline.Refusal.RecordLimit))(
      synthetic(with_(_.copy(maxInputRecords = 1L))).refusalCode
    )
    assertResult(Some(DecisionPipeline.Refusal.LineTooLarge))(
      synthetic(with_(_.copy(maxRecordBytes = 16L))).refusalCode
    )
    assertResult(Some(DecisionPipeline.Refusal.InputLimit))(
      synthetic(with_(_.copy(maxInputBytes = 16L))).refusalCode
    )
    noRunDirectory(params(dir))
  }
}
