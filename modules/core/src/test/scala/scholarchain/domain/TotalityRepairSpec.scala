package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.ok
import Samples._

// Phase 3F repair (F1 to F4): every public function that returns an Either or an Option answers for
// hostile text instead of throwing, and a pair of IDs must be two IDs of one kind. These tests are
// shared source and run in both build variants.
class TotalityRepairSpec extends AnyFunSuite {

  // Written without a \ud800 literal, so no tool or compiler stage rewrites the source text.
  private val highSurrogate: String = String.valueOf(0xd800.toChar)
  private val lowSurrogate: String = String.valueOf(0xdc00.toChar)
  private val reversedSurrogates: String = lowSurrogate + highSurrogate
  private val splitPair: String = "a" + lowSurrogate
  private val grinning = new String(Character.toChars(0x1f600))

  private val malformed: Vector[String] =
    Vector(highSurrogate, lowSurrogate, splitPair, reversedSurrogates, "x" + highSurrogate + "y")

  private val hostile: Vector[String] =
    Vector(null, "", " ", "\u0000", "a b", "x" * 100000, ":", "a:", ":a") ++ malformed

  private def label(s: String): String =
    if (s == null) "null" else s.take(6).map(c => "\\u%04x".format(c.toInt)).mkString

  /** The description of every case that threw. */
  private def thrown(cases: Seq[(String, () => Any)]): Seq[String] =
    cases.flatMap { case (name, body) =>
      try { body(); None }
      catch { case e: Throwable => Some(name + " threw " + e.getClass.getSimpleName) }
    }

  // ---- F1 ----------------------------------------------------------------------------------------

  test("F1: canonicalize returns a Left for a null endpoint and never throws") {
    val cases = Seq[(String, () => Any)](
      ("(null, a)", () => PairOrder.canonicalize(null, "a")),
      ("(a, null)", () => PairOrder.canonicalize("a", null)),
      ("(null, null)", () => PairOrder.canonicalize(null, null))
    )
    assertResult(Seq.empty[String])(thrown(cases))
    Seq(
      PairOrder.canonicalize(null, "a"),
      PairOrder.canonicalize("a", null),
      PairOrder.canonicalize(null, null)
    ).foreach {
      case Left(errors) =>
        assertResult(Vector(ValidationError("$", "pair endpoints must not be null")))(errors)
      case Right(pair) => fail("expected a Left, got " + pair)
    }
  }

  test("F1: canonicalize keeps its behavior for well-formed pairs") {
    assertResult(Right(("a", "b")))(PairOrder.canonicalize("b", "a"))
    assertResult(Right(("a", "b")))(PairOrder.canonicalize("a", "b"))
    assert(PairOrder.canonicalize("a", "a").isLeft)
    assertResult(
      Left(Vector(ValidationError("$", "pair endpoints must be well-formed Unicode")))
    )(PairOrder.canonicalize(highSurrogate, "a"))
    assertResult(Right(("a", grinning)))(PairOrder.canonicalize(grinning, "a"))
  }

  // ---- F2 ----------------------------------------------------------------------------------------

  private val validEndpoint = "scr1:" + "0" * 32

  test("F2: graphEdgeId returns a Left for a hostile endpoint of every edge class") {
    val cases = EdgeClass.values.toVector.flatMap { cls =>
      hostile.flatMap { h =>
        Seq[(String, () => Any)](
          (
            "from " + cls.wire + " " + label(h),
            () => StableIds.graphEdgeId(cls, h, validEndpoint, "p", "ev")
          ),
          (
            "to " + cls.wire + " " + label(h),
            () => StableIds.graphEdgeId(cls, validEndpoint, h, "p", "ev")
          ),
          (
            "both " + cls.wire + " " + label(h),
            () => StableIds.graphEdgeId(cls, h, h, "p", "ev")
          )
        )
      }
    }
    assertResult(Seq.empty[String])(thrown(cases))
  }

  test("F2: a hostile endpoint is reported by its ID-grammar error, not by an order error") {
    val undirected = EdgeClass.values.filterNot(_.directed).head
    Seq(null, highSurrogate, splitPair, "").foreach { h =>
      val fromErrors =
        StableIds.graphEdgeId(undirected, h, validEndpoint, "p", "ev").left.getOrElse(Vector())
      assert(fromErrors.exists(_.path == "fromId"), label(h) + ": " + fromErrors)
      assert(!fromErrors.exists(_.message.contains("reversed")), fromErrors.toString)
      val toErrors =
        StableIds.graphEdgeId(undirected, validEndpoint, h, "p", "ev").left.getOrElse(Vector())
      assert(toErrors.exists(_.path == "toId"), label(h) + ": " + toErrors)
      assert(!toErrors.exists(_.message.contains("reversed")), toErrors.toString)
    }
  }

  test("F2: the order check still runs when both endpoints are valid IDs") {
    val undirected = EdgeClass.values.filterNot(_.directed).head
    val low = "scr1:" + "0" * 32
    val high = "scr1:" + "f" * 32
    val reversed = StableIds.graphEdgeId(undirected, high, low, "p", "ev")
    assert(reversed.left.getOrElse(Vector()).exists(_.message.contains("reversed")))
    assert(StableIds.graphEdgeId(undirected, low, high, "p", "ev").isRight)
    val directed = EdgeClass.values.filter(_.directed)
    directed.foreach(cls => assert(StableIds.graphEdgeId(cls, high, low, "p", "ev").isRight))
  }

  // ---- F3 ----------------------------------------------------------------------------------------

  test("F3: problem and isCanonical are total and agree with canonicalize") {
    val endpoints: Vector[String] = (hostile ++ Vector("a", "b", "scr1:ab", grinning)).distinct
    val cases =
      for (a <- endpoints; b <- endpoints)
        yield (
          label(a) + "," + label(b),
          () => (PairOrder.problem(a, b), PairOrder.isCanonical(a, b), PairOrder.canonicalize(a, b))
        )
    assertResult(Seq.empty[String])(thrown(cases))
    for (a <- endpoints; b <- endpoints) {
      val problem = PairOrder.problem(a, b)
      val canonical = PairOrder.canonicalize(a, b)
      assertResult(problem.isEmpty)(PairOrder.isCanonical(a, b))
      // a pair that canonicalize rejects is a problem, with the same reason
      canonical match {
        case Left(errors)      => assertResult(problem)(Some(errors.head.message))
        case Right((first, _)) =>
          // the only problem canonicalize repairs rather than rejects is a reversed pair
          if (first == a) assertResult(None)(problem)
          else assert(problem.exists(_.contains("reversed")))
      }
    }
  }

  test("F3: problem names null and malformed text") {
    assertResult(Some("pair endpoints must not be null"))(PairOrder.problem(null, "a"))
    assertResult(Some("pair endpoints must not be null"))(PairOrder.problem("a", null))
    malformed.foreach { m =>
      assertResult(Some("pair endpoints must be well-formed Unicode"))(PairOrder.problem(m, "a"))
      assertResult(Some("pair endpoints must be well-formed Unicode"))(PairOrder.problem("a", m))
      assert(!PairOrder.isCanonical(m, "a"))
      assert(!PairOrder.isCanonical("a", m))
    }
  }

  // ---- F4 ----------------------------------------------------------------------------------------

  test("F4: a pair of IDs of one kind compiles, and two kinds do not") {
    assertCompiles("PairOrder.canonicalizeIds(r1, r2)")
    assertCompiles("PairOrder.canonicalizeIds(m0, m1)")
    assertCompiles("PairOrder.canonicalizeIds(workId, workId)")
    assertDoesNotCompile("PairOrder.canonicalizeIds(r1, m0)")
    assertDoesNotCompile("PairOrder.canonicalizeIds(m0, r1)")
    assertDoesNotCompile("PairOrder.canonicalizeIds(r1, workId)")
    assertDoesNotCompile("PairOrder.canonicalizeIds(r1, \"scr1:x\")")
  }

  test("F4: canonicalizeIds orders two mentions and rejects a self-pair or a null") {
    val forward = ok(PairOrder.canonicalizeIds(m0, m1))
    assertResult(forward)(ok(PairOrder.canonicalizeIds(m1, m0)))
    assert(PairOrder.canonicalizeIds(m0, m0).isLeft)
    val nullId: MentionId = null
    assertResult(Left(Vector(ValidationError("$", "pair endpoints must not be null"))))(
      PairOrder.canonicalizeIds(nullId, m0)
    )
    assertResult(Left(Vector(ValidationError("$", "pair endpoints must not be null"))))(
      PairOrder.canonicalizeIds(m0, nullId)
    )
  }

  // ---- other hostile-input holes -----------------------------------------------------------------

  test("workId returns a Left for a null record ID instead of the ID dblp:null") {
    val errors = StableIds.workId(SourceType.Dblp, null).left.getOrElse(Vector())
    assertResult(Vector(ValidationError("sourceRecordId", "must not be null")))(errors)
    assert(StableIds.workId(SourceType.Dblp, "conf/x/y").isRight)
  }

  test("researcherIdFromOrcid returns a Left that names null instead of a check-digit error") {
    val errors = StableIds.researcherIdFromOrcid(null).left.getOrElse(Vector())
    assertResult(Vector(ValidationError("bareOrcid", "must not be null")))(errors)
    assert(StableIds.researcherIdFromOrcid("0000-0002-1825-0097").isRight)
  }

  test("Orcid.problem, IdGrammar.split and IdGrammar.namespacedProblem answer for null") {
    assertResult(Some("must not be null"))(Orcid.problem(null))
    assertResult(None)(IdGrammar.split(null))
    assert(IdGrammar.namespacedProblem(null, _ => true, "<ns>:<id>").isDefined)
    assert(!Orcid.isValid(null))
  }

  test("every typed ID parser and ID-grammar entry point is total over hostile text") {
    val parsers: Vector[(String, String => Either[Vector[ValidationError], Any])] = Vector(
      ("WorkId", WorkId.parse),
      ("MentionId", MentionId.parse),
      ("ResearcherId", ResearcherId.parse),
      ("CoauthorEdgeId", CoauthorEdgeId.parse),
      ("GraphEdgeId", GraphEdgeId.parse),
      ("ChunkId", ChunkId.parse),
      ("EvidenceId", EvidenceId.parse),
      ("EvidenceBundleId", EvidenceBundleId.parse),
      ("MatchDecisionId", MatchDecisionId.parse),
      ("VenueId", VenueId.parse),
      ("InstitutionId", InstitutionId.parse),
      ("TopicId", TopicId.parse),
      ("QueryId", QueryId.parse),
      ("RunId", RunId.parse)
    )
    val validators: Vector[(String, String => Boolean)] = Vector(
      ("WorkId", WorkId.isValid),
      ("ResearcherId", ResearcherId.isValid),
      ("VenueId", VenueId.isValid),
      ("QueryId", QueryId.isValid),
      ("RunId", RunId.isValid)
    )
    val cases = hostile.flatMap { h =>
      parsers.map { case (n, p) => (n + ".parse " + label(h), () => p(h)) } ++
        validators.map { case (n, v) => (n + ".isValid " + label(h), () => v(h)) } ++
        NodeClass.values.toVector.map(c =>
          ("nodeIdProblem " + c + " " + label(h), () => IdGrammar.nodeIdProblem(c, h))
        ) ++
        Vector[(String, () => Any)](
          ("anyNodeIdProblem " + label(h), () => IdGrammar.anyNodeIdProblem(h)),
          ("Orcid.problem " + label(h), () => Orcid.problem(h)),
          ("Orcid.fromUri " + label(h), () => Orcid.fromUri(h)),
          ("researcherIdFromOrcid " + label(h), () => StableIds.researcherIdFromOrcid(h)),
          ("workId " + label(h), () => StableIds.workId(SourceType.Dblp, h)),
          ("ExternalId.orcid " + label(h), () => ExternalId.orcid(h)),
          ("ExternalId.create " + label(h), () => ExternalId.create(h, h)),
          ("AnchorKey.create " + label(h), () => AnchorKey.create(SourceType.Dblp, h)),
          (
            "sourceEvidenceDigest " + label(h),
            () => StableIds.sourceEvidenceDigest(Vector(h))
          ),
          (
            "datasetSnapshotNodeId " + label(h),
            () => StableIds.datasetSnapshotNodeId(SourceType.Dblp, h)
          ),
          (
            "mentionId " + label(h),
            () => StableIds.mentionId(workId, 0, h)
          ),
          (
            "chunkId " + label(h),
            () => StableIds.chunkId(h, h, h, Some(0), h)
          ),
          (
            "evidenceId " + label(h),
            () => StableIds.evidenceId(EvidenceType.Metric, h, h, None, Option(h))
          ),
          (
            "matchDecisionId " + label(h),
            () => StableIds.matchDecisionId(h, h, h, ok(RunId.parse("run-" + "ab" * 16)))
          ),
          (
            "coauthorEdgeId " + label(h),
            () => StableIds.coauthorEdgeId(r1, r2, window, h)
          ),
          (
            "workIdFallback " + label(h),
            () => StableIds.workIdFallback(SourceType.Dblp, h, None, Vector(h))
          ),
          ("venueIdFromName " + label(h), () => StableIds.venueIdFromName(SourceType.Dblp, h)),
          (
            "venueIdFromJournalName " + label(h),
            () => StableIds.venueIdFromJournalName(SourceType.Dblp, h)
          ),
          (
            "institutionIdFromName " + label(h),
            () => StableIds.institutionIdFromName(SourceType.Dblp, h)
          ),
          ("topicIdFromName " + label(h), () => StableIds.topicIdFromName(SourceType.Dblp, h))
        )
    }
    assertResult(Seq.empty[String])(thrown(cases))
    // none of them accepts the hostile text as an ID
    hostile.foreach { h =>
      parsers.foreach { case (n, p) =>
        if (h == null || !h.startsWith("dblp:")) assert(p(h).isLeft, n + " accepted " + label(h))
      }
    }
  }
}
