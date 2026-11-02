package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Public-API contract tests for the 20 required records, through `X.read`, `X.write` and
// `X.create` only. Two sources of JSON are used:
//
//  1. the shared golden files of core (`domain/<record>.synthetic.golden.json`), which are on this
//     project's test classpath because `contractTests` depends on `core % "test->test"`. They are
//     read, never copied, and every one of the 20 records gets a test;
//  2. synthetic files authored here (`contracts/records/*.independent.json`), whose ID fields are
//     computed by tests/contracts/tools/gen_id_vectors.py and not by core.
//
// These tests run in the Scala 3 variant only. The Scala 2.12 variant (core212) cannot be reached
// from the `contractTests` project, which depends on `core` only.
class PublicApiContractSpec extends AnyFunSuite {

  /** A record codec with its type erased, so one table can drive every record. */
  private final class Rec(
      val name: String,
      val schemaVersion: String,
      val read: String => Either[Vector[ValidationError], Any],
      val write: Any => String,
      val declaredVersions: Vector[String],
      val codecVersion: String
  )

  private def rec[T](name: String, codec: WireCodec[T]): Rec =
    new Rec(
      name,
      codec.schemaVersion,
      text => codec.read(text),
      value => codec.write(value.asInstanceOf[T]),
      codec.supportedSchemaVersions,
      codec.schemaVersion
    )

  // ---- the 20 golden files ------------------------------------------------------------------

  private val golden: Vector[(String, Rec, String)] = Vector(
    ("work", rec("WorkRecord", WorkRecord), "work-v1"),
    ("author-mention", rec("AuthorMention", AuthorMention), "author-mention-v1"),
    ("canonical-researcher", rec("CanonicalResearcher", CanonicalResearcher), "researcher-v1"),
    ("authorship", rec("AuthorshipRecord", AuthorshipRecord), "authorship-v1"),
    ("publication-team", rec("PublicationTeam", PublicationTeam), "publication-team-v1"),
    (
      "coauthor-pair-candidate",
      rec("CoauthorPairCandidate", CoauthorPairCandidate),
      "coauthor-pair-candidate-v1"
    ),
    ("coauthor-edge", rec("CoauthorEdge", CoauthorEdge), "coauthor-edge-v1"),
    ("researcher-metrics", rec("ResearcherMetrics", ResearcherMetrics), "researcher-metrics-v1"),
    ("venue", rec("Venue", Venue), "venue-v1"),
    ("institution", rec("Institution", Institution), "institution-v1"),
    ("topic", rec("Topic", Topic), "topic-v1"),
    ("provenance", rec("Provenance", Provenance), "provenance-v1"),
    ("match-decision", rec("MatchDecision", MatchDecision), "match-decision-v1"),
    ("graph-node", rec("GraphNode", GraphNode), "graph-node-v1"),
    ("graph-edge", rec("GraphEdge", GraphEdge), "graph-edge-v1"),
    ("evidence-item", rec("EvidenceItem", EvidenceItem), "evidence-v1"),
    ("evidence-bundle", rec("EvidenceBundle", EvidenceBundle), "evidence-bundle-v1"),
    ("query-plan", rec("QueryPlan", QueryPlan), "query-plan-v1"),
    ("answer-claim", rec("AnswerClaim", AnswerClaim), "answer-claim-v1"),
    ("answer-response", rec("AnswerResponse", AnswerResponse), "answer-response-v1")
  )

  test("the registry lists exactly the 20 required records with their supported versions") {
    assertResult(20)(golden.size)
    assertResult(20)(DomainContracts.records.size)
    assertResult(golden.map(_._3).sorted)(DomainContracts.schemaVersions.sorted)
    assertResult(20)(DomainContracts.schemaVersions.distinct.size)
    DomainContracts.records.foreach { c =>
      assertResult(Vector(c.schemaVersion), c.typeName)(c.supportedSchemaVersions)
    }
  }

  private val requiredNames = Set(
    "WorkRecord",
    "AuthorMention",
    "CanonicalResearcher",
    "AuthorshipRecord",
    "PublicationTeam",
    "CoauthorPairCandidate",
    "CoauthorEdge",
    "ResearcherMetrics",
    "Venue",
    "Institution",
    "Topic",
    "Provenance",
    "MatchDecision",
    "GraphNode",
    "GraphEdge",
    "EvidenceItem",
    "EvidenceBundle",
    "QueryPlan",
    "AnswerClaim",
    "AnswerResponse"
  )

  test("the 20 type names are the assignment's 20 record names") {
    assertResult(requiredNames)(DomainContracts.records.map(_.typeName).toSet)
    assertResult(requiredNames)(golden.map(_._2.name).toSet)
  }

  private def goldenText(file: String): String = resourceText(s"domain/$file.synthetic.golden.json")

  golden.foreach { case (file, r, version) =>
    val resourceName = s"domain/$file.synthetic.golden.json"

    test(s"[golden ${r.name}] the shared file is one resource from modules/core, read-only") {
      val locations = resourceLocations(resourceName)
      assertResult(1, locations)(locations.size)
      assert(locations.head.contains("/modules/core/"), locations.head)
    }

    test(s"[golden ${r.name}] reads, writes the same bytes, and re-reads equal") {
      val text = goldenText(file)
      assert(text.endsWith("}\n") && !text.endsWith("\n\n"), "one final newline")
      val value = right(r.read(text))
      assertResult(text.stripSuffix("\n"))(r.write(value))
      assertResult(value)(right(r.read(r.write(value))))
      assertResult(r.write(value))(r.write(right(r.read(r.write(value)))))
    }

    test(s"[golden ${r.name}] schemaVersion is first, equals $version, and is the only version") {
      val text = goldenText(file)
      assertResult("schemaVersion")(topLevelKeys(text).head)
      assertResult(version)(ujson.read(text)("schemaVersion").str)
      assertResult(version)(r.codecVersion)
      assertResult(Vector(version))(r.declaredVersions)
    }

    test(
      s"[golden ${r.name}] every top-level key is required: removal is rejected, never defaulted"
    ) {
      val text = goldenText(file)
      topLevelKeys(text).foreach { key =>
        val errors = left(r.read(removeKey(text, key)), s"without $key")
        assert(errors.exists(_.path.contains(key)), s"without $key: ${messages(errors)}")
      }
    }

    test(s"[golden ${r.name}] an unknown top-level key is rejected") {
      val text = goldenText(file)
      val errors = left(r.read(addKey(text, "unexpectedExtraKey", ujson.Str("x"))))
      assert(errors.exists(_.path.contains("unexpectedExtraKey")), messages(errors))
      left(r.read(addKey(text, "unexpectedExtraKey", ujson.Null)))
    }

    test(s"[golden ${r.name}] an unsupported schema version is rejected before any other field") {
      val text = goldenText(file)
      val bumped = replaceOnce(
        text,
        "\"schemaVersion\":\"" + version + "\"",
        "\"schemaVersion\":\"" + file + "-v99\""
      )
      val errors = left(r.read(bumped))
      assert(errors.exists(_.path == "schemaVersion"), messages(errors))
      assert(messages(errors).contains("unsupported schema version"), messages(errors))
      // only the version is reported: the rest of the document is not interpreted
      assertResult(1, messages(errors))(errors.size)
      // a document that is wrong in another place AND in its version still fails on the version
      val both = removeKey(bumped, topLevelKeys(bumped).last)
      assertResult(Vector("schemaVersion"), messages(left(r.read(both))))(
        left(r.read(both)).map(_.path)
      )
    }

    test(s"[golden ${r.name}] a version that is not exactly the supported string is rejected") {
      val text = goldenText(file)
      val key = "\"schemaVersion\":\"" + version + "\""
      Seq(
        "\"schemaVersion\":\"" + version.toUpperCase + "\"",
        "\"schemaVersion\":\"" + version + " \"",
        "\"schemaVersion\":\" " + version + "\"",
        "\"schemaVersion\":\"\"",
        "\"schemaVersion\":null",
        "\"schemaVersion\":1",
        "\"schemaVersion\":[\"" + version + "\"]"
      ).foreach(replacement => left(r.read(replaceOnce(text, key, replacement)), replacement))
    }

    test(s"[golden ${r.name}] rejects trailing content, a second document and empty input") {
      val text = goldenText(file).stripSuffix("\n")
      left(r.read(text + "x"))
      left(r.read(text + "{}"))
      left(r.read(text + " " + text))
      left(r.read(text + ","))
      left(r.read(text.dropRight(1)))
      left(r.read(""))
      left(r.read("null"))
      left(r.read("[]"))
      left(r.read("\"" + version + "\""))
      right(r.read(text + "\n"))
      right(r.read("  " + text + " \t\r\n "))
    }
  }

  // ---- the independent synthetic records ----------------------------------------------------------

  private final case class Indep(
      file: String,
      rec: Rec,
      keys: Vector[String],
      optional: Set[String],
      nullKeys: Set[String]
  )

  private val provenanceKeys = Vector(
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
  private val provenanceOptional =
    Set("sourcesPointer", "policyVersion", "modelVersion", "promptVersion", "textHash")

  private val indep: Vector[Indep] = Vector(
    Indep(
      "coauthor-edge",
      rec("CoauthorEdge", CoauthorEdge),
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
      Set("supportingWorksPointer", "minIdentityConfidence"),
      Set("supportingWorksPointer")
    ),
    Indep(
      "authorship-accepted",
      rec("AuthorshipRecord", AuthorshipRecord),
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
      Set("year", "researcherId", "resolution", "confidence"),
      Set.empty
    ),
    Indep(
      "authorship-unresolved",
      rec("AuthorshipRecord", AuthorshipRecord),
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
      Set("year", "researcherId", "resolution", "confidence"),
      Set("year", "researcherId", "confidence")
    ),
    Indep(
      "match-decision",
      rec("MatchDecision", MatchDecision),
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
      Set("modelVersion", "promptVersion"),
      Set("modelVersion", "promptVersion")
    ),
    Indep(
      "graph-edge",
      rec("GraphEdge", GraphEdge),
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
      Set.empty,
      Set.empty
    ),
    Indep(
      "graph-edge-authored",
      rec("GraphEdge", GraphEdge),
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
      Set.empty,
      Set.empty
    ),
    Indep(
      "evidence-item",
      rec("EvidenceItem", EvidenceItem),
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
      Set("workId", "chunkId", "graphPath", "text"),
      Set("graphPath")
    ),
    Indep(
      "researcher-metrics",
      rec("ResearcherMetrics", ResearcherMetrics),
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
      Set("communityId", "bridgeScore", "bridgeMeasureName", "coreness"),
      Set("communityId", "bridgeScore", "bridgeMeasureName")
    ),
    Indep(
      "researcher-metrics-bridge",
      rec("ResearcherMetrics", ResearcherMetrics),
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
      Set("communityId", "bridgeScore", "bridgeMeasureName", "coreness"),
      Set.empty
    ),
    Indep(
      "answer-response",
      rec("AnswerResponse", AnswerResponse),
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
      Set.empty,
      Set.empty
    ),
    Indep(
      "answer-response-abstained",
      rec("AnswerResponse", AnswerResponse),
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
      Set.empty,
      Set.empty
    ),
    Indep(
      "provenance",
      rec("Provenance", Provenance),
      provenanceKeys,
      provenanceOptional,
      Set("sourcesPointer", "modelVersion", "promptVersion", "textHash")
    )
  )

  private def indepText(i: Indep): String = resourceText(
    s"contracts/records/${i.file}.independent.json"
  )

  indep.foreach { i =>
    val r = i.rec
    val label = s"[independent ${i.file}]"

    test(s"$label exact top-level wire field names and order, schemaVersion first") {
      val text = indepText(i)
      assertResult(i.keys)(topLevelKeys(text))
      assertResult(r.schemaVersion)(ujson.read(text)("schemaVersion").str)
    }

    test(s"$label reads, and write is byte-stable (decode then re-encode)") {
      val text = indepText(i)
      assert(text.endsWith("}\n"))
      val value = right(r.read(text))
      assertResult(text.stripSuffix("\n"))(r.write(value))
      val again = right(r.read(r.write(value)))
      assertResult(value)(again)
      assertResult(r.write(value))(r.write(again))
    }

    test(s"$label explicit null is written for every absent optional, key present") {
      val text = indepText(i)
      val written = r.write(right(r.read(text)))
      i.nullKeys.foreach(k => assert(written.contains("\"" + k + "\":null"), s"$k in $written"))
      val json = ujson.read(text)
      val nulls = json.obj.collect { case (k, ujson.Null) => k }.toSet
      assertResult(i.nullKeys, "null keys of the file")(nulls)
    }

    test(s"$label every top-level key is required (including optional ones): removal rejected") {
      val text = indepText(i)
      i.keys.foreach { key =>
        val errors = left(r.read(removeKey(text, key)), s"without $key")
        assert(errors.exists(_.path.contains(key)), s"without $key: ${messages(errors)}")
        assert(
          messages(errors).contains("required key is missing") || key == "schemaVersion",
          messages(errors)
        )
      }
    }

    test(s"$label unknown top-level key rejected, also inside provenance") {
      val text = indepText(i)
      val errors = left(r.read(addKey(text, "extra", ujson.Str("x"))))
      assert(errors.exists(_.path == "extra"), messages(errors))
      if (i.keys.contains("provenance")) {
        val json = ujson.read(text)
        json("provenance").obj("extra") = ujson.Str("x")
        val nested = left(r.read(ujson.write(json)))
        assert(nested.exists(_.path == "provenance.extra"), messages(nested))
      }
    }

    test(s"$label a non-optional field set to null is rejected, never accepted or thrown") {
      val text = indepText(i)
      i.keys.filterNot(i.optional).foreach { key =>
        val json = ujson.read(text)
        json.obj(key) = ujson.Null
        left(r.read(ujson.write(json)), s"$key = null")
      }
    }

    test(s"$label a value of the wrong JSON type is rejected for every field") {
      val text = indepText(i)
      i.keys.filter(_ != "schemaVersion").foreach { key =>
        val json = ujson.read(text)
        val replacement: ujson.Value = json(key) match {
          case ujson.Str(_) => ujson.Num(5)
          case ujson.Null   => ujson.Null
          case _            => ujson.Str("x")
        }
        if (replacement != ujson.Null) {
          json.obj(key) = replacement
          left(r.read(ujson.write(json)), s"$key replaced by $replacement")
        }
      }
    }

    test(s"$label unsupported schema versions are rejected, including nested provenance") {
      val text = indepText(i)
      val v = r.schemaVersion
      val top = ujson.read(text)
      top.obj("schemaVersion") = ujson.Str(v.dropRight(1) + "2")
      val bumped = ujson.write(top)
      val errors = left(r.read(bumped))
      assert(messages(errors).contains("unsupported schema version"), messages(errors))
      if (i.file != "provenance" && i.keys.contains("provenance")) {
        val nested = ujson.read(text)
        nested("provenance").obj("schemaVersion") = ujson.Str("provenance-v2")
        val e2 = left(r.read(ujson.write(nested)))
        assert(
          e2.exists(_.path == "provenance.schemaVersion"),
          messages(e2)
        )
      }
    }
  }

  test("[independent] enum wire values are the exact upper-case strings in the files") {
    def text(name: String) = resourceText(s"contracts/records/$name.independent.json")
    assert(text("authorship-accepted").contains("\"resolution\":\"ACCEPTED\""))
    assert(text("authorship-unresolved").contains("\"resolution\":\"UNRESOLVED\""))
    assert(text("match-decision").contains("\"decision\":\"ACCEPTED\""))
    assert(text("match-decision").contains("\"sourceKind\":\"AuthorMention\""))
    assert(text("match-decision").contains("\"targetKind\":\"Researcher\""))
    assert(text("graph-edge").contains("\"edgeClass\":\"COAUTHORED_WITH\""))
    assert(text("graph-edge-authored").contains("\"edgeClass\":\"AUTHORED\""))
    assert(text("evidence-item").contains("\"evidenceType\":\"TEXT_CHUNK\""))
    assert(text("answer-response").contains("\"metric\":\"DISTINCT_COAUTHOR_COUNT\""))
    assert(text("answer-response").contains("\"verificationStatus\":\"VERIFIED\""))
    assert(text("answer-response").contains("\"sourceType\":\"USER_QUERY\""))
    assert(text("provenance").contains("\"sourceType\":\"DBLP\""))
    // the same strings are what the public enum API writes
    assertResult("ACCEPTED")(MatchOutcome.Accepted.wire)
    assertResult("COAUTHORED_WITH")(EdgeClass.CoauthoredWith.wire)
    assertResult("VERIFIED")(VerificationStatus.Verified.wire)
  }

  private def expectWires[T <: WireEnum](c: WireEnumCompanion[T], wires: Vector[String]): Unit = {
    assertResult(wires.sorted, c.typeName)(c.values.map(_.wire).sorted)
    assertResult(wires.size, c.typeName)(c.values.map(_.wire).distinct.size)
    wires.foreach { w =>
      assertResult(w, c.typeName)(rightE(c.parse(w)).wire)
      assert(c.fromWire(w.toLowerCase).isEmpty || w == w.toLowerCase, s"${c.typeName} $w case")
    }
    Seq("", " ", "UNKNOWN", "unknown", "null").foreach(bad =>
      assert(c.parse(bad).isLeft && c.fromWire(bad).isEmpty, c.typeName + " accepted " + bad)
    )
    assert(c.parse(null).isLeft, c.typeName + " accepted null")
  }

  test("[enums] stable wire values, no UNKNOWN member, unknown and wrong-case values rejected") {
    expectWires(
      SourceType,
      Vector(
        "DBLP",
        "OPENALEX",
        "OPENCITATIONS",
        "CROSSREF",
        "ARXIV",
        "ORCID",
        "SEMANTIC_SCHOLAR",
        "S2ORC",
        "PAPERS_WITH_CODE",
        "SCHOLARCHAIN_DERIVED",
        "USER_QUERY"
      )
    )
    expectWires(MatchOutcome, Vector("ACCEPTED", "REJECTED", "UNRESOLVED", "CONFLICT"))
    expectWires(
      EvidenceType,
      Vector(
        "TEXT_CHUNK",
        "METRIC",
        "GRAPH_PATH",
        "GRAPH_EDGE",
        "WORK_RECORD",
        "SEMANTIC_SUMMARY",
        "IDENTITY_MATCH"
      )
    )
    expectWires(
      CollaborationMetric,
      Vector(
        "DISTINCT_COAUTHOR_COUNT",
        "PUBLICATION_COUNT",
        "TOTAL_COAUTHOR_OCCURRENCES",
        "AVERAGE_COAUTHORS_PER_PAPER",
        "MAXIMUM_COAUTHORS_ON_ONE_PAPER",
        "WEIGHTED_DEGREE",
        "BRIDGE_SCORE",
        "CORENESS"
      )
    )
    expectWires(
      QueryOperation,
      Vector(
        "RESEARCHER_RANKING",
        "MAXIMUM_TEAM_SIZE",
        "DIRECT_COAUTHORS",
        "SHORTEST_PATH",
        "COMPONENT_LOOKUP",
        "COMMUNITY_COMPARISON",
        "BRIDGE_RANKING",
        "TEMPORAL_COMPARISON",
        "TOPIC_FILTER",
        "INSTITUTION_FILTER",
        "VENUE_FILTER",
        "SEMANTIC_EXPLANATION"
      )
    )
    expectWires(
      VerificationStatus,
      Vector("VERIFIED", "PARTIALLY_SUPPORTED", "UNSUPPORTED", "CONFLICTING")
    )
    expectWires(
      NodeClass,
      Vector(
        "Researcher",
        "AuthorMention",
        "Work",
        "Venue",
        "Institution",
        "Topic",
        "TextChunk",
        "DatasetSnapshot"
      )
    )
    expectWires(
      EdgeClass,
      Vector(
        "AUTHORED",
        "RESOLVES_TO",
        "COAUTHORED_WITH",
        "PUBLISHED_IN",
        "AFFILIATED_WITH",
        "HAS_TOPIC",
        "DERIVED_FROM",
        "SUPPORTED_BY"
      )
    )
    expectWires(IdentityBasis, Vector("EXTERNAL_IDENTIFIER", "SOURCE_AUTHOR_KEY"))
    assertResult(Vector(EdgeClass.CoauthoredWith))(EdgeClass.values.filterNot(_.directed))
  }

  test("[enums] the uPickle codec writes the bare wire string and never a $type tag") {
    assertResult("\"ACCEPTED\"")(upickle.default.write[MatchOutcome](MatchOutcome.Accepted))
    assertResult(MatchOutcome.Conflict)(upickle.default.read[MatchOutcome]("\"CONFLICT\""))
    assertResult("\"SEMANTIC_SCHOLAR\"")(
      upickle.default.write[SourceType](SourceType.SemanticScholar)
    )
    intercept[Exception](upickle.default.read[MatchOutcome]("\"accepted\""))
    intercept[Exception](upickle.default.read[MatchOutcome]("{\"$type\":\"ACCEPTED\"}"))
  }

  test("[independent] unknown or wrong-case enum values are rejected in every enum field") {
    def text(name: String) = resourceText(s"contracts/records/$name.independent.json")
    val cases: Seq[(String, Rec, String, String)] = Seq(
      ("authorship-accepted", rec("AuthorshipRecord", AuthorshipRecord), "ACCEPTED", "resolution"),
      ("match-decision", rec("MatchDecision", MatchDecision), "ACCEPTED", "decision"),
      ("match-decision", rec("MatchDecision", MatchDecision), "AuthorMention", "sourceKind"),
      ("graph-edge", rec("GraphEdge", GraphEdge), "COAUTHORED_WITH", "edgeClass"),
      ("evidence-item", rec("EvidenceItem", EvidenceItem), "TEXT_CHUNK", "evidenceType"),
      ("answer-response", rec("AnswerResponse", AnswerResponse), "VERIFIED", "verificationStatus"),
      (
        "answer-response",
        rec("AnswerResponse", AnswerResponse),
        "DISTINCT_COAUTHOR_COUNT",
        "metric"
      ),
      ("provenance", rec("Provenance", Provenance), "DBLP", "sourceType")
    )
    cases.foreach { case (file, r, good, field) =>
      val t = text(file)
      val fragment = "\"" + field + "\":\"" + good + "\""
      assert(t.contains(fragment), fragment)
      Seq(good.toLowerCase, good + " ", " " + good, "MAYBE", "", good + "S").foreach { bad =>
        val errors =
          left(r.read(t.replace(fragment, "\"" + field + "\":\"" + bad + "\"")), s"$field=$bad")
        assert(errors.exists(_.path.endsWith(field)), s"$field=$bad: ${messages(errors)}")
      }
      left(r.read(t.replace(fragment, "\"" + field + "\":5")))
      left(r.read(t.replace(fragment, "\"" + field + "\":null")))
    }
  }

  // ---- `create` agrees with `read` ------------------------------------------------------------------------------

  test("[create] constructing from decoded parts gives an equal, identically encoded value") {
    def txt(n: String) = resourceText(s"contracts/records/$n.independent.json")
    val prov = right(Provenance.read(txt("provenance")))
    assertResult(
      prov
    )(
      right(
        Provenance.create(
          prov.producer,
          prov.sources,
          prov.sourcesPointer,
          prov.runId,
          prov.policyVersion,
          prov.modelVersion,
          prov.promptVersion,
          prov.textHash
        )
      )
    )
    val e = right(CoauthorEdge.read(txt("coauthor-edge")))
    val e2 = right(
      CoauthorEdge.create(
        e.edgeId,
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        e.jointPublicationCount,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        e.supportingWorksPointer,
        e.minIdentityConfidence,
        e.policyVersion,
        e.provenance
      )
    )
    assertResult(e)(e2)
    assertResult(CoauthorEdge.write(e))(CoauthorEdge.write(e2))
    val a = right(AuthorshipRecord.read(txt("authorship-accepted")))
    assertResult(a)(
      right(
        AuthorshipRecord.create(
          a.workId,
          a.mentionId,
          a.position,
          a.year,
          a.researcherId,
          a.resolution,
          a.confidence,
          a.provenance
        )
      )
    )
    val m = right(MatchDecision.read(txt("match-decision")))
    assertResult(m)(
      right(
        MatchDecision.create(
          m.decisionId,
          m.sourceKind,
          m.targetKind,
          m.sourceId,
          m.targetId,
          m.features,
          m.rulesFired,
          m.decision,
          m.confidence,
          m.reasonCodes,
          m.policyVersion,
          m.modelVersion,
          m.promptVersion,
          m.decidedAt,
          m.runId,
          m.provenance
        )
      )
    )
    val g = right(GraphEdge.read(txt("graph-edge")))
    assertResult(g)(
      right(
        GraphEdge.create(
          g.edgeId,
          g.fromId,
          g.edgeClass,
          g.toId,
          g.policyVersion,
          g.sourceEvidence,
          g.properties,
          g.provenance
        )
      )
    )
    val ev = right(EvidenceItem.read(txt("evidence-item")))
    assertResult(ev)(
      right(
        EvidenceItem.create(
          ev.evidenceId,
          ev.evidenceType,
          ev.subjectId,
          ev.payloadRef,
          ev.workId,
          ev.sourceUri,
          ev.chunkId,
          ev.graphPath,
          ev.score,
          ev.text,
          ev.provenance
        )
      )
    )
    val rm = right(ResearcherMetrics.read(txt("researcher-metrics")))
    assertResult(rm)(
      right(
        ResearcherMetrics.create(
          rm.researcherId,
          rm.publicationCount,
          rm.distinctCoauthorCount,
          rm.totalCoauthorOccurrences,
          rm.averageCoauthorsPerPaper,
          rm.maximumCoauthorsOnOnePaper,
          rm.maximumTeamWorkIds,
          rm.weightedDegree,
          rm.componentId,
          rm.componentSize,
          rm.communityId,
          rm.bridgeScore,
          rm.bridgeMeasureName,
          rm.coreness,
          rm.windowStartYear,
          rm.windowEndYear,
          rm.metricVersion,
          rm.unresolvedMentionCount,
          rm.provenance
        )
      )
    )
    val ans = right(AnswerResponse.read(txt("answer-response")))
    assertResult(ans)(
      right(
        AnswerResponse.create(
          ans.queryId,
          ans.bundleId,
          ans.summary,
          ans.researchers,
          ans.claims,
          ans.abstained,
          ans.answerHash,
          ans.provenance
        )
      )
    )
  }

  test("[create] a stored ID must equal the formula: a valid-looking but wrong ID is rejected") {
    def txt(n: String) = resourceText(s"contracts/records/$n.independent.json")
    val wrongHex = "00000000000000000000000000000000"
    val ce = right(CoauthorEdge.read(txt("coauthor-edge")))
    val ceText = replaceOnce(txt("coauthor-edge"), ce.edgeId.value, "ce1:" + wrongHex)
    assert(left(CoauthorEdge.read(ceText)).exists(_.path == "edgeId"))
    val md = right(MatchDecision.read(txt("match-decision")))
    val mdText = replaceOnce(txt("match-decision"), md.decisionId.value, "md1:" + wrongHex)
    assert(left(MatchDecision.read(mdText)).exists(_.path == "decisionId"))
    val ge = right(GraphEdge.read(txt("graph-edge")))
    val geText = replaceOnce(txt("graph-edge"), ge.edgeId.value, "ge1:" + wrongHex)
    assert(left(GraphEdge.read(geText)).exists(_.path == "edgeId"))
    val ev = right(EvidenceItem.read(txt("evidence-item")))
    val evText = replaceOnce(txt("evidence-item"), ev.evidenceId.value, "ev1:" + wrongHex)
    assert(left(EvidenceItem.read(evText)).exists(_.path == "evidenceId"))
    val ans = right(AnswerResponse.read(txt("answer-response")))
    val ansText = replaceOnce(txt("answer-response"), ans.answerHash, "sha256:" + "0" * 64)
    assert(left(AnswerResponse.read(ansText)).exists(_.path == "answerHash"))
  }

  test("[create] the IDs in the independent files were computed outside Scala and are accepted") {
    val vectors = ujson.read(resourceText("contracts/id-vectors.independent.json"))("vectors").arr
    def id(name: String): String = vectors.find(_("name").str == name).get("id").str
    def txt(n: String) = resourceText(s"contracts/records/$n.independent.json")
    assertResult(id("coauthor-edge-orcid-scr"))(
      right(CoauthorEdge.read(txt("coauthor-edge"))).edgeId.value
    )
    assertResult(id("match-decision-mention-to-researcher"))(
      right(MatchDecision.read(txt("match-decision"))).decisionId.value
    )
    assertResult(id("graph-edge-coauthored-with"))(
      right(GraphEdge.read(txt("graph-edge"))).edgeId.value
    )
    assertResult(id("graph-edge-authored"))(
      right(GraphEdge.read(txt("graph-edge-authored"))).edgeId.value
    )
    assertResult(id("evidence-text-chunk-with-run"))(
      right(EvidenceItem.read(txt("evidence-item"))).evidenceId.value
    )
    assertResult(id("evidence-bundle-unsorted-duplicates"))(
      right(AnswerResponse.read(txt("answer-response"))).bundleId.value
    )
  }
}
