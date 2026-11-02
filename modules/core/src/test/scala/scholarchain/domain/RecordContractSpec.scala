package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue._

/** The frozen wire contract of the 20 records, driven by the synthetic golden files. Every check
  * runs for every record, so a codec that forgets one rule fails here by name.
  */
class RecordContractSpec extends AnyFunSuite {
  import Fixtures._

  final class Case[T](
      val file: String,
      val version: String,
      val fields: Vector[String],
      val codec: WireCodec[T],
      val sample: T
  )

  private val provenanceFields = Vector(
    "schemaVersion",
    "producer",
    "sources",
    "sourcesPointer",
    "runId",
    "policyVersion",
    "modelVersion",
    "promptVersion",
    "textHash"
  )

  private val cases: Vector[Case[_]] = Vector(
    new Case(
      "work",
      "work-v1",
      Vector(
        "schemaVersion",
        "workId",
        "source",
        "sourceRecordId",
        "title",
        "normalizedTitle",
        "year",
        "venueId",
        "doi",
        "arxivId",
        "recordType",
        "sourceUrls",
        "authors",
        "abstractTextRef",
        "provenance"
      ),
      WorkRecord,
      Samples.work
    ),
    new Case(
      "author-mention",
      "author-mention-v1",
      Vector(
        "schemaVersion",
        "mentionId",
        "workId",
        "position",
        "rawName",
        "normalizedName",
        "homonymSuffix",
        "sourceAuthorIds",
        "affiliationsRaw",
        "provenance"
      ),
      AuthorMention,
      Samples.mention1
    ),
    new Case(
      "canonical-researcher",
      "researcher-v1",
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
      ),
      CanonicalResearcher,
      Samples.researcher
    ),
    new Case(
      "authorship",
      "authorship-v1",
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
      ),
      AuthorshipRecord,
      Samples.authorship
    ),
    new Case(
      "publication-team",
      "publication-team-v1",
      Vector("schemaVersion", "workId", "year", "mentionIds", "teamSize", "provenance"),
      PublicationTeam,
      Samples.team
    ),
    new Case(
      "coauthor-pair-candidate",
      "coauthor-pair-candidate-v1",
      Vector(
        "schemaVersion",
        "mentionIdA",
        "mentionIdB",
        "workId",
        "year",
        "positionA",
        "positionB",
        "teamSize",
        "provenance"
      ),
      CoauthorPairCandidate,
      Samples.pair
    ),
    new Case(
      "coauthor-edge",
      "coauthor-edge-v1",
      Vector(
        "schemaVersion",
        "edgeId",
        "researcherA",
        "researcherB",
        "windowStartYear",
        "windowEndYear",
        "jointPublicationCount",
        "firstCollaborationYear",
        "lastCollaborationYear",
        "representativeWorkIds",
        "supportingWorksPointer",
        "minIdentityConfidence",
        "policyVersion",
        "provenance"
      ),
      CoauthorEdge,
      Samples.coauthorEdge
    ),
    new Case(
      "researcher-metrics",
      "researcher-metrics-v1",
      Vector(
        "schemaVersion",
        "researcherId",
        "publicationCount",
        "distinctCoauthorCount",
        "totalCoauthorOccurrences",
        "averageCoauthorsPerPaper",
        "maximumCoauthorsOnOnePaper",
        "maximumTeamWorkIds",
        "weightedDegree",
        "componentId",
        "componentSize",
        "communityId",
        "bridgeScore",
        "bridgeMeasureName",
        "coreness",
        "windowStartYear",
        "windowEndYear",
        "metricVersion",
        "unresolvedMentionCount",
        "provenance"
      ),
      ResearcherMetrics,
      Samples.metrics
    ),
    new Case(
      "venue",
      "venue-v1",
      Vector(
        "schemaVersion",
        "venueId",
        "name",
        "normalizedName",
        "venueType",
        "externalIds",
        "provenance"
      ),
      Venue,
      Samples.venue
    ),
    new Case(
      "institution",
      "institution-v1",
      Vector(
        "schemaVersion",
        "institutionId",
        "name",
        "normalizedName",
        "country",
        "externalIds",
        "provenance"
      ),
      Institution,
      Samples.institution
    ),
    new Case(
      "topic",
      "topic-v1",
      Vector("schemaVersion", "topicId", "name", "normalizedName", "externalIds", "provenance"),
      Topic,
      Samples.topic
    ),
    new Case("provenance", "provenance-v1", provenanceFields, Provenance, Samples.prov),
    new Case(
      "match-decision",
      "match-decision-v1",
      Vector(
        "schemaVersion",
        "decisionId",
        "sourceKind",
        "targetKind",
        "sourceId",
        "targetId",
        "features",
        "rulesFired",
        "decision",
        "confidence",
        "reasonCodes",
        "policyVersion",
        "modelVersion",
        "promptVersion",
        "decidedAt",
        "runId",
        "provenance"
      ),
      MatchDecision,
      Samples.decision
    ),
    new Case(
      "graph-node",
      "graph-node-v1",
      Vector("schemaVersion", "nodeId", "nodeClass", "displayName", "properties", "provenance"),
      GraphNode,
      Samples.node
    ),
    new Case(
      "graph-edge",
      "graph-edge-v1",
      Vector(
        "schemaVersion",
        "edgeId",
        "fromId",
        "edgeClass",
        "toId",
        "policyVersion",
        "sourceEvidence",
        "properties",
        "provenance"
      ),
      GraphEdge,
      Samples.edge
    ),
    new Case(
      "evidence-item",
      "evidence-v1",
      Vector(
        "schemaVersion",
        "evidenceId",
        "evidenceType",
        "subjectId",
        "payloadRef",
        "workId",
        "sourceUri",
        "chunkId",
        "graphPath",
        "score",
        "text",
        "provenance"
      ),
      EvidenceItem,
      Samples.textEvidence
    ),
    new Case(
      "evidence-bundle",
      "evidence-bundle-v1",
      Vector(
        "schemaVersion",
        "bundleId",
        "queryId",
        "researcherIds",
        "deterministicEvidenceIds",
        "semanticEvidenceIds",
        "window",
        "minIdentityConfidence",
        "provenance"
      ),
      EvidenceBundle,
      Samples.bundle
    ),
    new Case(
      "query-plan",
      "query-plan-v1",
      Vector(
        "schemaVersion",
        "queryId",
        "operations",
        "templateIds",
        "researcherNames",
        "window",
        "topics",
        "venues",
        "institutions",
        "rankingMetric",
        "limit",
        "provenance"
      ),
      QueryPlan,
      Samples.plan
    ),
    new Case(
      "answer-claim",
      "answer-claim-v1",
      Vector(
        "schemaVersion",
        "claimId",
        "text",
        "evidenceIds",
        "verificationStatus",
        "uncertainty",
        "window",
        "provenance"
      ),
      AnswerClaim,
      Samples.claim
    ),
    new Case(
      "answer-response",
      "answer-response-v1",
      Vector(
        "schemaVersion",
        "queryId",
        "bundleId",
        "summary",
        "researchers",
        "claims",
        "abstained",
        "answerHash",
        "provenance"
      ),
      AnswerResponse,
      Samples.answer
    )
  )

  private def keysOf(o: WObject): Vector[String] = o.fields.map(_._1)

  private def check[T](c: Case[T]): Unit = {
    val name = c.file

    test(name + ": the golden text equals the written sample, byte for byte") {
      assertResult(goldenText(c.file))(c.codec.write(c.sample))
    }

    test(name + ": the golden text decodes to the sample") {
      assertResult(Right(c.sample))(c.codec.read(goldenText(c.file)))
    }

    test(name + ": write then read is the identity, and write is stable") {
      val text = c.codec.write(c.sample)
      val back = ok(c.codec.read(text))
      assertResult(c.sample)(back)
      assertResult(text)(c.codec.write(back))
    }

    test(name + ": the wire field names and their order are frozen") {
      assertResult(c.fields)(keysOf(goldenObject(c.file)))
      assert(goldenText(c.file).startsWith("{\"schemaVersion\":\"" + c.version + "\""))
    }

    test(name + ": the sample reports its schema version") {
      assertResult(c.version)(c.codec.schemaVersion)
      assertResult(Vector(c.version))(c.codec.supportedSchemaVersions)
    }

    test(name + ": an unknown key is rejected by name") {
      val doc = adding(goldenObject(c.file), "surprise", WString("x"))
      val result = c.codec.decode(doc)
      assert(result.isLeft)
      assert(result.errs.exists(e => e.path == "surprise" && e.message == "unknown key"))
    }

    c.fields.filterNot(_ == "schemaVersion").foreach { key =>
      test(name + ": a missing '" + key + "' is rejected, with null as the only absent form") {
        val result = c.codec.decode(without(goldenObject(c.file), key))
        assert(result.isLeft, key)
        assert(
          result.errs.exists(e => e.path == key && e.message.contains("missing")),
          result.toString
        )
      }
    }

    test(name + ": a bad schema version fails on the version alone, before any field is decoded") {
      val broken = replacing(goldenObject(c.file), "schemaVersion", WString("nonsense-v9"))
      // The document also has an unknown key and a missing key: neither may be reported.
      val doc = adding(without(broken, c.fields(1)), "surprise", WString("x"))
      val result = c.codec.decode(doc)
      assertResult(1)(result.errs.size)
      assertResult("schemaVersion")(result.errs.head.path)
      assert(result.errs.head.message.contains("unsupported schema version"))
    }

    val badVersions = Vector(
      "a missing" -> None,
      "a blank" -> Some(WString("")),
      "a future" -> Some(WString(c.version.dropRight(1) + "2")),
      "a v0" -> Some(WString(c.version.dropRight(1) + "0")),
      "another record's" -> Some(WString(if (c.version == "work-v1") "venue-v1" else "work-v1")),
      "a non-string" -> Some(WNumber("1"))
    )
    badVersions.foreach { case (label, replacement) =>
      test(name + ": " + label + " schema version is rejected") {
        val base = goldenObject(c.file)
        val doc = replacement match {
          case None    => without(base, "schemaVersion")
          case Some(v) => replacing(base, "schemaVersion", v)
        }
        val result = c.codec.decode(doc)
        assert(result.isLeft)
        assertResult("schemaVersion")(result.errs.head.path)
      }
    }

    test(name + ": the same text is rejected when it is not an object") {
      assert(c.codec.read("[]").isLeft)
      assert(c.codec.read("null").isLeft)
      assert(c.codec.read("").isLeft)
    }
  }

  cases.foreach(c => check(c))

  test("there is a case for each of the 20 required records, with distinct versions") {
    assertResult(20)(cases.size)
    assertResult(20)(cases.map(_.version).distinct.size)
    assertResult(cases.map(_.version))(
      DomainContracts.schemaVersions.sortBy(v => cases.map(_.version).indexOf(v))
    )
    assertResult(20)(DomainContracts.records.size)
  }

  // Optional-field behaviour, shown on records whose optional fields are present in the golden file.
  test("an optional field written as null decodes to None, and None is written as null") {
    val doc = goldenObject("work")
    assertResult(WNull)(field(doc, "arxivId"))
    assertResult(None)(ok(WorkRecord.decode(doc)).arxivId)
    assert(WorkRecord.write(Samples.work).contains("\"arxivId\":null"))
  }

  test("an optional field that is present decodes to Some") {
    val doc = replacing(goldenObject("work"), "arxivId", WString("2401.00001"))
    assertResult(Some("2401.00001"))(ok(WorkRecord.decode(doc)).arxivId)
  }

  test("Some of a blank string is rejected") {
    val doc = replacing(goldenObject("work"), "arxivId", WString(""))
    assert(WorkRecord.decode(doc).errs.exists(_.path == "arxivId"))
    val blank = replacing(goldenObject("work"), "doi", WString("  "))
    assert(WorkRecord.decode(blank).isLeft)
  }

  test("a required field written as null is rejected with a type error") {
    val doc = replacing(goldenObject("work"), "title", WNull)
    val errors = WorkRecord.decode(doc).errs
    assertResult(Vector(ValidationError("title", "expected a string, got null")))(errors)
  }

  test("collections are always present, and an empty one is written as []") {
    val text = AuthorMention.write(Samples.mention1)
    assert(text.contains("\"sourceAuthorIds\":[]"))
    assert(text.contains("\"affiliationsRaw\":[]"))
    assert(WorkRecord.decode(without(goldenObject("work"), "sourceUrls")).isLeft)
  }

  test("a map is written with its keys in sorted order, whatever the Map iteration order") {
    val text = MatchDecision.write(Samples.decision)
    assert(text.contains("\"features\":{\"coauthor_overlap\":0.5,\"name_exact\":1}"))
  }

  test("a wrong-typed field names the field and the types") {
    val doc = replacing(goldenObject("work"), "year", WString("2024"))
    assertResult(Vector(ValidationError("year", "expected an integer, got a string")))(
      WorkRecord.decode(doc).errs
    )
  }

  test("a nested failure carries the full path") {
    val bad =
      replacing(goldenObject("work"), "provenance", without(goldenObject("provenance"), "runId"))
    assertResult(Vector(ValidationError("provenance.runId", "required key is missing")))(
      WorkRecord.decode(bad).errs
    )
  }
}
