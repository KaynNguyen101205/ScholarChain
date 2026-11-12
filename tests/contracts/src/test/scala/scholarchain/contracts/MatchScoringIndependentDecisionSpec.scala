package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.matching.{DecisionInputs, MatchScoringResult, MatchScoringV1, MatchingRefusal}
import ContractSupport._
import ReferenceJson._
import ScoringCandidates.F

// Build variant: contractTests, Scala 3, against `core` only (never core212).
//
// Work order 5A-TE-SCORE (record 668) item 1: test-engineer's independent expected decisions of
// match-scoring-v1 (DRAFT 2fd7c478...b585) against the Scala scorer, under the offline stub. Staged
// in tests/matching/pending-contract and promoted here by work order 5A-TE-PROMOTE (708). The
// resource is a copy of tests/matching/fixtures/match-scoring-v1-decisions.independent.json, which
// tests/matching/tools/write_expected_decisions.py generates.
//
// The expectations are computed by tests/matching/ms_reference.py from the policy text, never from
// the scorer or domain-engineer's generator. The contracts-local ScoringCandidates builds each
// MatchCandidate through the public core API with exactly the catalog's features, all given by the
// fixture (work order 5A-TE-PROMOTE-2, record 716 F3; core's MatchingFixtures is no longer used).
// The decision is the public MatchScoringV1.decide.
//
// Record 716 F1 and F2: the resource bytes are pinned by their full SHA-256 (any stale or edited
// copy fails every test), the case keys, pair names and example names are unique, and every
// refusal pair is asserted against the literal codes INVALID_FEATURE_LIST and
// CANDIDATE_LABEL_MISMATCH as well as against the fixture.
//
// Work order 5A-TE-SCORE-2 (record 692): check 3 of MS section 9 refuses an exact-ID flag pair the
// catalog cannot produce (unequal status, or both PRESENT with a sum other than 1) with
// INVALID_FEATURE_LIST, after the two label checks (record 685 finding 1). The fixture's "refusals"
// section lists the 20 such pairs per kind; each is applied on top of every ACCEPTED case and must
// be refused, and with Dc's labels set to "labelMismatchDc" must give CANDIDATE_LABEL_MISMATCH.
class MatchScoringIndependentDecisionSpec extends AnyFunSuite {

  private val Resource = "contracts/match-scoring-v1-decisions.independent.json"
  private val ResourceSha256 = "1eddc85d6d136df7ba82a6bdad5a28f03723c85ffd097db365dfa275e2e8ddbc"
  private lazy val doc: JObj = obj(parse(pinnedResourceText(Resource, ResourceSha256)))

  private val InvalidFeatureList = "INVALID_FEATURE_LIST"
  private val CandidateLabelMismatch = "CANDIDATE_LABEL_MISMATCH"

  private def obj(j: J): JObj =
    j match {
      case o: JObj => o
      case other   => throw new AssertionError("not an object: " + other)
    }

  private def arr(j: J): Vector[J] =
    j match {
      case JArr(xs) => xs
      case other    => throw new AssertionError("not an array: " + other)
    }

  private def text(j: J): String =
    j match {
      case JStr(s) => s
      case other   => throw new AssertionError("not a string: " + other)
    }

  private def int(j: J): Int =
    j match {
      case JNum(t) => t.toInt
      case other   => throw new AssertionError("not a number: " + other)
    }

  private def featureSet(j: J): Map[String, F] =
    obj(j).fields.map { case (name, v) =>
      arr(v) match {
        case Vector(JStr(status), value) =>
          val s = FeatureStatus
            .fromWire(status)
            .getOrElse(
              throw new AssertionError("unknown status " + status)
            )
          val n = value match {
            case JNull   => None
            case JNum(t) => Some(t.toLong)
            case other   => throw new AssertionError("bad value " + other)
          }
          name -> ((s, n))
        case other => throw new AssertionError("bad feature " + other)
      }
    }.toMap

  private def candidate(kind: String, values: Map[String, F]): MatchCandidate =
    if (kind == "WORK") ScoringCandidates.work(values)
    else ScoringCandidates.mention(values)

  private val runId: RunId = right(RunId.parse("run-" + ("0" * 26) + "5a0d10"))

  private def inputsWith(blocking: String, features: String): DecisionInputs =
    right(
      DecisionInputs.create(
        "synthetic-dblp-snapshot-1",
        "synthetic-openalex-snapshot-1",
        blocking,
        features,
        "sha256:" + ("ab" * 32),
        "sha256:" + ("cd" * 32)
      )
    )

  private def inputsFor(c: MatchCandidate): DecisionInputs =
    inputsWith(c.blockingPolicyVersion, c.featureSetVersion)

  private def decide(c: MatchCandidate): MatchScoringResult =
    MatchScoringV1.decide(c, inputsFor(c), runId) match {
      case Right(r) => r
      case Left(l)  => throw new AssertionError("expected a decision, got " + l)
    }

  /** outcome|matchPath|rules|codes|s=round(score*10000) or s=null, as the reference writes it. */
  private def sig(r: MatchScoringResult): String = {
    val d = r.decision
    val s = d.scoring.score match {
      case Some(x) => "s=" + math.round(x * 10000.0).toString
      case None    => "s=null"
    }
    Vector(
      d.outcome.wire,
      d.matchPath.map(_.wire).getOrElse(""),
      d.rulesFired.mkString(","),
      d.scoring.reasonCodes.mkString(","),
      s
    ).mkString("|")
  }

  private def h(s: String): String = sha256Hex(s.getBytes(StandardCharsets.UTF_8)).take(16)

  private def show(e: Either[MatchingRefusal, MatchScoringResult]): String =
    e match {
      case Left(l)  => l.code
      case Right(r) => sig(r)
    }

  /** One kind's section of the fixture, parsed once. */
  private final class Section(json: JObj) {
    val cases: Vector[JObj] = arr(json("cases")).map(obj)
    private val defaults = featureSet(json("defaults"))
    private val axes = arr(json("axes")).map(a => arr(a).map(row => featureSet(obj(row)("set"))))
    private val variants = arr(json("variants")).map(v => featureSet(obj(v)("set")))

    /** The full feature map of one case: defaults, each axis row of its cell, then its variant. */
    def values(c: JObj): Map[String, F] =
      arr(c("c")).map(int).zipWithIndex.foldLeft(defaults) { case (m, (i, a)) =>
        m ++ axes(a)(i)
      } ++ variants(int(c("v")))
  }

  private def runKind(kind: String, key: String): (Int, Map[Int, Int], Vector[String]) = {
    val section = new Section(obj(doc(key)))
    val accepts = scala.collection.mutable.Map.empty[Int, Int].withDefaultValue(0)
    val problems = Vector.newBuilder[String]
    var n = 0
    section.cases.foreach { c =>
      val cell = arr(c("c")).map(int)
      val variant = int(c("v"))
      val r = decide(candidate(kind, section.values(c)))
      n += 1
      if (r.decision.outcome == MatchOutcome.Accepted) accepts(variant) += 1
      val got = sig(r)
      if (
        h(got) != text(c("h")) || r.decision.outcome.wire != text(c("o")) ||
        r.trace.w != int(c("w")).toLong
      )
        problems += (kind + " cell " + cell.mkString(",") + " variant " + variant + ": expected " +
          text(c("o")) + " W=" + int(c("w")) + " h=" + text(c("h")) + ", got " + got)
    }
    (n, accepts.toMap, problems.result())
  }

  /** Every refused flag pair of the kind on top of every ACCEPTED case: (checks, problems). */
  private def runRefusals(kind: String, key: String): (Int, Vector[String]) = {
    val section = new Section(obj(doc(key)))
    val refusals = obj(doc("refusals"))
    val mismatchDc = arr(refusals("labelMismatchDc")).map(text)
    val mismatchInputs = inputsWith(mismatchDc(0), mismatchDc(1))
    val spec = obj(refusals(key))
    val bases = section.cases.filter(c => text(c("o")) == "ACCEPTED")
    assertResult(int(spec("baseCount")))(bases.size)
    val pairs = arr(spec("pairs")).map(obj)
    assertResult(20, kind)(pairs.size)
    val names = pairs.map(p => text(p("name")))
    assertResult(names.size, kind + " pair names must be unique")(names.distinct.size)
    val problems = Vector.newBuilder[String]
    var n = 0
    pairs.foreach { p =>
      val pair = featureSet(p("set"))
      val code = text(p("code"))
      val mismatchCode = text(p("labelMismatchCode"))
      withClue(kind + " pair " + text(p("name"))) {
        assertResult(InvalidFeatureList)(code)
        assertResult(CandidateLabelMismatch)(mismatchCode)
      }
      bases.foreach { b =>
        val c = candidate(kind, section.values(b) ++ pair)
        val agreed = MatchScoringV1.decide(c, inputsFor(c), runId)
        val mismatched = MatchScoringV1.decide(c, mismatchInputs, runId)
        n += 1
        val ok = (agreed, mismatched) match {
          case (Left(a), Left(m)) =>
            a.code == InvalidFeatureList && m.code == CandidateLabelMismatch &&
            a.code == code && m.code == mismatchCode
          case _ => false
        }
        if (!ok)
          problems += (kind + " pair " + text(p("name")) + " on cell " +
            arr(b("c")).map(int).mkString(",") + " variant " + int(b("v")) + ": expected " + code +
            " / " + mismatchCode + ", got " + show(agreed) + " / " + show(mismatched))
      }
    }
    (n, problems.result())
  }

  /** Each case key (cell, variant) of a kind's section must occur once. */
  private def assertUniqueCases(key: String, expected: Int): Unit = {
    val keys = arr(obj(doc(key))("cases")).map(obj).map(c => (arr(c("c")).map(int), int(c("v"))))
    assertResult(expected, key)(keys.size)
    assertResult(keys.size, key + " case keys must be unique")(keys.distinct.size)
  }

  test("the resource is the pinned copy, and its case keys and example names are unique") {
    assertResult(ResourceSha256)(sha256Hex(resourceBytes(Resource)))
    assert(doc.keys.nonEmpty)
    assertUniqueCases("work", 19500)
    assertUniqueCases("mention", 810)
    val names = arr(doc("examples")).map(e => text(obj(e)("name")))
    assertResult(16)(names.size)
    assertResult(names.size, "example names must be unique")(names.distinct.size)
  }

  test("WORK: every lattice cell and variant matches the independent expected decision") {
    val (n, accepts, problems) = runKind("WORK", "work")
    assertResult(Vector.empty[String])(problems.take(20))
    assertResult(19500)(n)
    assertResult(198)(accepts.getOrElse(0, 0))
    assertResult(198)(accepts.getOrElse(7, 0)) // doi-missing-left: MISSING_LEFT on both flags
    assertResult(198)(accepts.getOrElse(8, 0)) // doi-missing-right: MISSING_RIGHT on both flags
    assertResult(2160)(accepts.values.sum)
  }

  test("MENTION: every lattice cell and variant matches the independent expected decision") {
    val (n, accepts, problems) = runKind("MENTION", "mention")
    assertResult(Vector.empty[String])(problems.take(20))
    assertResult(810)(n)
    assertResult(9)(accepts.getOrElse(0, 0))
    assertResult(9)(accepts.getOrElse(7, 0)) // orcid-missing-left
    assertResult(9)(accepts.getOrElse(8, 0)) // orcid-missing-right
    assertResult(86)(accepts.values.sum)
  }

  test(
    "WORK: every non-catalog DOI flag pair (mixed status, 0/0, 1/1) is INVALID_FEATURE_LIST after the label checks"
  ) {
    val (n, problems) = runRefusals("WORK", "work")
    assertResult(Vector.empty[String])(problems.take(20))
    assertResult(20 * 2160)(n)
  }

  test(
    "MENTION: every non-catalog ORCID flag pair (mixed status, 0/0, 1/1) is INVALID_FEATURE_LIST after the label checks"
  ) {
    val (n, problems) = runRefusals("MENTION", "mention")
    assertResult(Vector.empty[String])(problems.take(20))
    assertResult(20 * 86)(n)
  }

  test("E1 to E16: the whole signature, the stub marking and the adjudicationRef") {
    val examples = arr(doc("examples")).map(obj)
    assertResult(16)(examples.size)
    examples.foreach { e =>
      val kind = text(e("kind"))
      val defaults = featureSet(obj(doc(if (kind == "WORK") "work" else "mention"))("defaults"))
      val r = decide(candidate(kind, defaults ++ featureSet(e("set"))))
      withClue(text(e("name"))) {
        assertResult(text(e("sig")))(sig(r))
        assertResult(int(e("w")).toLong)(r.trace.w)
        val routed = r.decision.rulesFired.contains("L-ROUTED")
        assertResult(routed)(r.decision.scoring.adjudicationRef.isDefined)
        assertResult(if (routed) Some("llm-offline-stub-v1") else None)(
          r.decision.provenance.modelVersion
        )
      }
    }
  }
}
