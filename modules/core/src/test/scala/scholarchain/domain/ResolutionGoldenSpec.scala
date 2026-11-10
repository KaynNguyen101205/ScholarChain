package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** Frozen wire vectors of the Phase 5A resolution contracts, parts 1 and 2 (policy
  * `researcher-resolution-v1`, DRAFT). Each golden line was written by the independent generator
  * modules/core/tools/gen_resolution_vectors.py. This spec builds the same records through the
  * public Scala producers and requires byte equality, then checks round trips, member order,
  * strictness and the schema version. Shared test source: it runs in core and core212.
  */
class ResolutionGoldenSpec extends AnyFunSuite {

  private def decisionProvenance(record: String): Provenance =
    ok(
      Provenance.create(
        "synthetic.decision-producer",
        Vector(dblpSource(record)),
        None,
        DecisionRun,
        Some(DecisionPolicy),
        None,
        None,
        None
      )
    )

  private val mm = "match-decision-v2-mention-mention"
  private val ww = "match-decision-v2-work-work"
  private val mr = "match-decision-v2-mention-researcher"

  private def mmSample: MatchDecisionV2 =
    ok(
      MatchDecisionV2.pair(
        DecisionSubjectKind.MentionMention,
        mention("d1").value,
        mention("o1").value,
        MatchOutcome.Accepted,
        MatchPath.Probabilistic,
        idField(mm, "candidateId", MatchCandidateId),
        DecisionPolicy,
        SnapDblp,
        SnapOa,
        str(field(mm, "inputDigest")),
        Vector("synthetic-rule-b", "synthetic-rule-a", "synthetic-rule-b"),
        DecisionScoring(
          Vector("SYNTHETIC_REASON"),
          Vector(
            ok(CandidateFeature.create("synthetic_count", FeatureStatus.Present, Some(3L))),
            ok(CandidateFeature.create("synthetic_missing", FeatureStatus.MissingLeft, None))
          ),
          Some(0.75),
          Some("synthetic-thresholds-v0"),
          None,
          idList(mm, "exactGroupIds", ExactGroupId),
          Vector.empty
        ),
        decisionProvenance("conf/synthetic/Resolve2024\"q\\bé")
      )
    )

  private def wwSample: MatchDecisionV2 =
    ok(
      MatchDecisionV2.pair(
        DecisionSubjectKind.WorkWork,
        "dblp:conf/synthetic/Resolve2024",
        "openalex:W9000000101",
        MatchOutcome.Rejected,
        MatchPath.ExactId,
        idField(ww, "candidateId", MatchCandidateId),
        DecisionPolicy,
        SnapDblp,
        SnapOa,
        str(field(ww, "inputDigest")),
        Vector.empty,
        DecisionScoring(
          Vector.empty,
          Vector.empty,
          None,
          None,
          Some("synthetic-adjudication-0"),
          Vector.empty,
          idList(ww, "exactConflictIds", ExactConflictId)
        ),
        decisionProvenance("conf/synthetic/Resolve2024")
      )
    )

  private def mentionProvenance(source: SourceRef): Provenance =
    ok(ResolutionOutputs.mentionProvenance(source, Rid))

  private def mrSample: MatchDecisionV2 =
    ok(
      MatchDecisionV2.derived(
        mention("d1"),
        Researcher,
        ResolutionIds.componentDigest(Vector(mention("o1"), mention("d1"))),
        Vector(mmSample.decisionId, mmSample.decisionId),
        idList(mr, "anchorObservationIds", ExactObservationId).reverse,
        Some(idField(mr, "anchorGroupId", ExactGroupId)),
        SnapDblp,
        SnapOa,
        mentionProvenance(dblpSource())
      )
    )

  private def membership(
      name: String,
      mention: MentionId,
      work: String,
      source: SourceType,
      position: Long,
      cls: MentionClass,
      checks: Option[Vector[ContradictionCheck]],
      src: SourceRef
  ): ResearcherMembership = {
    val mapped = cls == MentionClass.Mapped
    ok(
      ResearcherMembership.create(
        mention,
        ok(WorkId.parse(work)),
        source,
        position,
        cls,
        strings(field(name, "reasons")),
        if (mapped) Some(Researcher) else None,
        field(name, "componentDigest") match {
          case WNull => None
          case v     => Some(str(v))
        },
        idList(name, "acceptedDecisionIds", MatchDecisionV2Id),
        checks,
        if (mapped) Some(ResolutionOutputs.Rung2RulesFired) else None,
        if (mapped) Some(idList(name, "anchorObservationIds", ExactObservationId)) else None,
        if (mapped) Some(idField(name, "anchorGroupId", ExactGroupId)) else None,
        mentionProvenance(src)
      )
    )
  }

  private def blockedSample(name: String): ReviewQueueItem = {
    val facts = items(field(name, "facts")).map(f => ok(ReviewFact.Codec.decode(f)))
    val members = idList(name, "memberMentionIds", MentionId)
    val id = ok(ReviewQueueItem.componentBlockedId(members.reverse))
    ok(
      ReviewQueueItem.componentBlocked(
        members,
        idList(name, "acceptedDecisionIds", MatchDecisionV2Id),
        facts.map(_.check),
        facts,
        ok(ResolutionOutputs.reviewItemProvenance(id, Rid))
      )
    )
  }

  private def splitSample: ReviewQueueItem = {
    val name = "review-queue-item-orcid-split"
    val rids = idList(name, "researcherIds", ResearcherId)
    val id = ok(ResolutionIds.reviewItemIdOrcidSplit(rids.reverse))
    ok(
      ReviewQueueItem.orcidSplit(
        rids,
        idList(name, "orcidObservationIds", ExactObservationId),
        ok(ResolutionOutputs.reviewItemProvenance(id, Rid))
      )
    )
  }

  /** Each golden, its codec, the sample built in Scala, and its frozen member names. */
  private val cases: Vector[(String, WireCodec[_], () => Any, Vector[String])] = Vector(
    (mm, MatchDecisionV2, () => mmSample, MatchDecisionV2.Members),
    (ww, MatchDecisionV2, () => wwSample, MatchDecisionV2.Members),
    (mr, MatchDecisionV2, () => mrSample, MatchDecisionV2.Members),
    (
      "researcher-membership-mapped",
      ResearcherMembership,
      () =>
        membership(
          "researcher-membership-mapped",
          mention("d1"),
          "dblp:conf/synthetic/Resolve2024",
          SourceType.Dblp,
          0L,
          MentionClass.Mapped,
          None,
          dblpSource()
        ),
      ResearcherMembership.Members
    ),
    (
      "researcher-membership-conflict",
      ResearcherMembership,
      () =>
        membership(
          "researcher-membership-conflict",
          mention("o2"),
          "openalex:W9000000101",
          SourceType.OpenAlex,
          0L,
          MentionClass.Conflict,
          Some(Vector(ContradictionCheck.C1, ContradictionCheck.C3)),
          oaSource
        ),
      ResearcherMembership.Members
    ),
    (
      "researcher-membership-uncovered",
      ResearcherMembership,
      () =>
        membership(
          "researcher-membership-uncovered",
          mention("d3"),
          "dblp:conf/synthetic/Resolve2024",
          SourceType.Dblp,
          2L,
          MentionClass.Uncovered,
          None,
          dblpSource()
        ),
      ResearcherMembership.Members
    ),
    (
      "review-queue-item-component-blocked",
      ReviewQueueItem,
      () => blockedSample("review-queue-item-component-blocked"),
      ReviewQueueItem.Members
    ),
    (
      "review-queue-item-anchor-shared",
      ReviewQueueItem,
      () => blockedSample("review-queue-item-anchor-shared"),
      ReviewQueueItem.Members
    ),
    (
      "review-queue-item-orcid-split",
      ReviewQueueItem,
      () => splitSample,
      ReviewQueueItem.Members
    ),
    (
      "researcher-count",
      ResearcherCount,
      () => ResolutionCountSamples.sample,
      Vector("schemaVersion", "header", "rows", "provenance")
    ),
    (
      "authorship-resolution-mapped",
      AuthorshipRecord,
      () =>
        ok(
          ResolutionOutputs.authorship(
            ok(WorkId.parse("dblp:conf/synthetic/Resolve2024")),
            mention("d1"),
            0,
            Some(2024),
            Some(Researcher),
            Some(MatchOutcome.Accepted),
            dblpSource(),
            Rid
          )
        ),
      Vector(
        "schemaVersion",
        "workId",
        "mentionId",
        "position",
        "year",
        "researcherId",
        "resolution",
        "confidence",
        "provenance"
      )
    ),
    (
      "authorship-resolution-uncovered",
      AuthorshipRecord,
      () =>
        ok(
          ResolutionOutputs.authorship(
            ok(WorkId.parse("dblp:conf/synthetic/Resolve2024")),
            mention("d3"),
            2,
            Some(2024),
            None,
            None,
            dblpSource(),
            Rid
          )
        ),
      Vector(
        "schemaVersion",
        "workId",
        "mentionId",
        "position",
        "year",
        "researcherId",
        "resolution",
        "confidence",
        "provenance"
      )
    ),
    (
      "researcher-resolution-row",
      CanonicalResearcher,
      () => ok(ResolutionOutputs.researcherRow("Ada Example", Vector("A. Example"), Author, Rid)),
      Vector(
        "schemaVersion",
        "researcherId",
        "displayName",
        "nameVariants",
        "externalIds",
        "identityBasis",
        "anchorKey",
        "identityConfidence",
        "supersededIds",
        "provenance"
      )
    ),
    (
      "decision-run-completion",
      DecisionRunCompletion,
      () => ResolutionDocumentSamples.completion,
      Vector(
        "schemaVersion",
        "runId",
        "snapshot",
        "decisionPolicyVersion",
        "evidenceClass",
        "files",
        "candidate",
        "upstreams",
        "records",
        "producer",
        "jobs"
      )
    ),
    (
      "researcher-resolution-run-config",
      ResolutionRunConfig,
      () => ResolutionDocumentSamples.config,
      Vector(
        "schemaVersion",
        "decision",
        "candidate",
        "identifier",
        "dblpExtract",
        "sourceNormalize",
        "identityOptions",
        "maxClusterMembers",
        "otherInputs"
      )
    ),
    (
      "resolution-run-completion",
      ResolutionRunCompletion,
      () => ResolutionRunSamples.completion,
      Vector(
        "schemaVersion",
        "runId",
        "snapshot",
        "policyVersion",
        "policySha256",
        "evidenceClass",
        "producer",
        "decisionGateByteBound",
        "jobs",
        "upstreams",
        "artifacts"
      )
    ),
    (
      "resolution-run-outcome-succeeded",
      ResolutionRunOutcome,
      () => ResolutionRunSamples.succeeded,
      ResolutionRunOutcome.Members
    ),
    (
      "resolution-run-outcome-failed-x10",
      ResolutionRunOutcome,
      () => ResolutionRunSamples.failedX10,
      ResolutionRunOutcome.Members
    ),
    (
      "resolution-run-outcome-bound-revoked",
      ResolutionRunOutcome,
      () => ResolutionRunSamples.boundRevoked,
      ResolutionRunOutcome.Members
    )
  )

  private def reencoded[T](codec: WireCodec[T], text: String): String =
    new String(ResolutionWire.encodeLine(codec, ok(codec.read(text))), "UTF-8")

  private def writeAny[T](codec: WireCodec[T], value: Any): String =
    codec.write(value.asInstanceOf[T])

  cases.foreach { case (name, codec, sample, members) =>
    test(name + ": the Scala producer writes the golden line, byte for byte") {
      assertResult(golden(name))(writeAny(codec, sample()))
    }

    test(name + ": the golden decodes from strict UTF-8 bytes and writes back unchanged") {
      val decoded = ok(ResolutionWire.decodeStrict(codec, goldenBytes(name)))
      assertResult(golden(name))(writeAny(codec, decoded))
      assertResult(sample())(decoded)
    }

    test(name + ": the golden is a canonical line under the byte entry point") {
      assert(ResolutionWire.decodeLine(codec, goldenBytes(name)).isRight)
      assertResult(golden(name))(
        reencoded(codec, golden(name))
      )
    }

    test(name + ": the member names and their order are frozen") {
      assertResult(members)(goldenObject(name).fields.map(_._1))
    }

    test(name + ": an added member is refused by name") {
      val errors = codec.decode(Fixtures.adding(goldenObject(name), "verified", WBool(true))).errs
      assert(errors.exists(e => e.path == "verified" && e.message == "unknown key"), errors)
    }

    test(name + ": every missing member is refused") {
      members.filterNot(m => m == "schemaVersion" || m == "maxClusterMembers").foreach { m =>
        assert(codec.decode(Fixtures.without(goldenObject(name), m)).isLeft, m)
      }
    }

    test(name + ": the schema version is checked first and exactly") {
      Vector(codec.schemaVersion + "x", "match-decision-v1", "").foreach { v =>
        val doc = Fixtures.replacing(goldenObject(name), "schemaVersion", WString(v))
        val errors = codec.decode(Fixtures.adding(doc, "x", WNull)).errs
        assertResult(Vector("schemaVersion"))(errors.map(_.path))
      }
      assertResult(Vector(codec.schemaVersion))(codec.supportedSchemaVersions)
    }

    test(name + ": truncated text, a non-object and malformed UTF-8 are failures, not exceptions") {
      val text = golden(name)
      (0 until text.length by 7).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
      assert(codec.read("[]").isLeft)
      assert(ResolutionWire.decodeStrict(codec, goldenBytes(name) :+ 0xff.toByte).isLeft)
      assert(ResolutionWire.decodeLine(codec, goldenBytes(name) :+ 0x0a.toByte).isLeft)
    }
  }

  test("every resolution golden file is exercised, and the registry names the contracts") {
    assertResult(19)(cases.size)
    assertResult(
      Vector(
        "match-decision-v2",
        "researcher-membership-v1",
        "review-queue-item-v1",
        "researcher-count-v1",
        "decision-run-completion-v1",
        "researcher-resolution-run-config-v1",
        "resolution-run-completion-v1",
        "resolution-run-outcome-v1"
      )
    )(ResolutionContracts.schemaVersions)
  }

  test("the generator's ID inputs agree with the Scala mention and researcher formulas") {
    assertResult(
      ok(StableIds.mentionId(ok(WorkId.parse("dblp:conf/synthetic/Resolve2024")), 0, "Ada Example"))
    )(mention("d1"))
    assertResult(
      StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.OpenAlex, Author)))
    )(Researcher)
  }
}
