package scholarchain.domain

import java.nio.charset.StandardCharsets

import scholarchain.domain.WireValue._

// Test-only helpers: resource loading, JSON surgery on the strict tree, and the synthetic sample
// values that the golden files freeze. Shared test source: it compiles for core and core212.
object Fixtures {

  def resource(name: String): String = {
    val stream = getClass.getClassLoader.getResourceAsStream(name)
    if (stream == null) throw new IllegalStateException("missing test resource " + name)
    try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
    finally stream.close()
  }

  def goldenText(file: String): String =
    resource("domain/" + file + ".synthetic.golden.json").stripSuffix("\n")

  def parse(text: String): WireValue =
    WireJson.parse(text) match {
      case Right(v) => v
      case Left(e)  => throw new AssertionError("fixture does not parse: " + e)
    }

  def goldenObject(file: String): WObject =
    parse(goldenText(file)) match {
      case o: WObject => o
      case other      => throw new AssertionError("fixture is not an object: " + other)
    }

  def without(o: WObject, key: String): WObject = WObject(o.fields.filterNot(_._1 == key))

  def replacing(o: WObject, key: String, value: WireValue): WObject =
    WObject(o.fields.map(kv => if (kv._1 == key) (key, value) else kv))

  def adding(o: WObject, key: String, value: WireValue): WObject = WObject(
    o.fields :+ ((key, value))
  )

  def field(o: WObject, key: String): WireValue = o.fields.find(_._1 == key).get._2

  def ok[A](result: Either[Vector[ValidationError], A]): A =
    result match {
      case Right(a)     => a
      case Left(errors) =>
        throw new AssertionError("expected success, got " + errors.mkString("; "))
    }

  def bytes(hex: String): Array[Byte] =
    hex.grouped(2).map(h => Integer.parseInt(h, 16).toByte).toArray
}

/** The synthetic values frozen by the golden files. Every ID is built through the public factories.
  */
object Samples {
  import Fixtures.ok

  val runId: RunId = ok(RunId.format(Fixtures.bytes("00112233445566778899aabbccddeeff")))
  val queryId: QueryId = ok(QueryId.parse("qry-0123456789abcdef"))
  val policy = "example-policy-v0"
  val window: TimeWindow = ok(TimeWindow.create(2020, 2024))

  private val dblpSource: SourceRef = ok(
    SourceRef.create(SourceType.Dblp, "synthetic-snapshot-1", "journals/synthetic/Example2024")
  )

  def provenance(
      sources: Vector[SourceRef] = Vector(dblpSource),
      pointer: Option[String] = None,
      policyVersion: Option[String] = Some(policy),
      modelVersion: Option[String] = None,
      promptVersion: Option[String] = None,
      textHash: Option[String] = None
  ): Provenance =
    ok(
      Provenance.create(
        "synthetic.fixture-producer",
        sources,
        pointer,
        runId,
        policyVersion,
        modelVersion,
        promptVersion,
        textHash
      )
    )

  val prov: Provenance = provenance()

  val workId: WorkId = ok(StableIds.workId(SourceType.Dblp, "journals/synthetic/Example2024"))
  val work2021: WorkId = ok(StableIds.workId(SourceType.Dblp, "journals/synthetic/Example2021"))
  val venueId: VenueId = ok(VenueId.parse("dblp:journals/synthetic"))

  val adaOrcid = "0000-0002-1825-0097"
  val r1: ResearcherId = ok(StableIds.researcherIdFromOrcid(adaOrcid))
  val anchor: AnchorKey = ok(AnchorKey.create(SourceType.Dblp, "synthetic-author-2"))
  val r2: ResearcherId = StableIds.researcherIdFromAnchor(anchor)

  val m0: MentionId = ok(StableIds.mentionId(workId, 0, "Ada Example"))
  val m1: MentionId = ok(StableIds.mentionId(workId, 1, "Bo Müller 0001"))

  val mention0: AuthorMention =
    ok(
      AuthorMention.create(
        m0,
        workId,
        0,
        "Ada Example",
        "ada example",
        None,
        Vector("synthetic-author-1"),
        Vector("Synthetic University"),
        prov
      )
    )
  val mention1: AuthorMention =
    ok(
      AuthorMention.create(
        m1,
        workId,
        1,
        "Bo Müller 0001",
        "bo muller",
        Some("0001"),
        Vector(),
        Vector(),
        prov
      )
    )

  val work: WorkRecord = ok(
    WorkRecord.create(
      workId,
      SourceType.Dblp,
      "journals/synthetic/Example2024",
      "A Synthetic Study of Collaboration",
      "a synthetic study of collaboration",
      Some(2024),
      Some(venueId),
      Some("10.0000/synthetic.example"),
      None,
      Some("article"),
      Vector("https://example.invalid/synthetic/Example2024"),
      Vector(mention0, mention1),
      None,
      prov
    )
  )

  val researcher: CanonicalResearcher = ok(
    CanonicalResearcher.create(
      r2,
      "Bo Müller",
      Vector("B. Müller"),
      Vector(),
      IdentityBasis.SourceAuthorKey,
      Some(anchor),
      Some(0.75),
      Vector(),
      prov
    )
  )

  val authorship: AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        workId,
        m0,
        0,
        Some(2024),
        Some(r1),
        Some(MatchOutcome.Accepted),
        Some(0.9),
        prov
      )
    )

  val team: PublicationTeam = ok(
    PublicationTeam.create(workId, Some(2024), Vector(m0, m1), 2, prov)
  )

  val pair: CoauthorPairCandidate = ok(
    CoauthorPairCandidate.create(m0, m1, workId, Some(2024), 0, 1, 2, prov)
  )

  val coauthorEdgeId: CoauthorEdgeId = ok(StableIds.coauthorEdgeId(r1, r2, window, policy))

  val coauthorEdge: CoauthorEdge = ok(
    CoauthorEdge.create(
      coauthorEdgeId,
      r1,
      r2,
      2020,
      2024,
      3L,
      2021,
      2024,
      Vector(work2021, workId),
      None,
      Some(0.75),
      policy,
      provenance(sources = Vector(), pointer = Some("pointer:synthetic-edge-sources-1"))
    )
  )

  val metrics: ResearcherMetrics = ok(
    ResearcherMetrics.create(
      r1,
      4L,
      2L,
      5L,
      1.25,
      2L,
      Vector(workId),
      3L,
      "component-1",
      3L,
      Some("community-1"),
      Some(0.5),
      Some("synthetic-bridge-measure-v0"),
      Some(1),
      2020,
      2024,
      "example-metrics-v0",
      1L,
      prov
    )
  )

  val venue: Venue = ok(
    Venue.create(
      venueId,
      "Journal of Synthetic Examples",
      "journal of synthetic examples",
      Some("journal"),
      Vector(ok(ExternalId.create("issn", "0000-0000"))),
      prov
    )
  )

  val institution: Institution = ok(
    Institution.create(
      ok(InstitutionId.parse("ror:synthetic-institution-1")),
      "Synthetic University",
      "synthetic university",
      Some("ZZ"),
      Vector(),
      prov
    )
  )

  val topic: Topic = ok(
    Topic.create(
      ok(TopicId.parse("openalex:T123")),
      "Synthetic collaboration",
      "synthetic collaboration",
      Vector(),
      prov
    )
  )

  val decision: MatchDecision = ok(
    MatchDecision.create(
      ok(StableIds.matchDecisionId(m1.value, r2.value, policy, runId)),
      NodeClass.AuthorMention,
      NodeClass.Researcher,
      m1.value,
      r2.value,
      Map("name_exact" -> 1.0, "coauthor_overlap" -> 0.5),
      Vector("rule-anchor-key-match"),
      MatchOutcome.Accepted,
      0.75,
      Vector("anchor-key-present"),
      policy,
      None,
      None,
      "2026-01-02T03:04:05Z",
      runId,
      prov
    )
  )

  val node: GraphNode = ok(
    GraphNode.create(
      r1.value,
      NodeClass.Researcher,
      Some("Ada Example"),
      Map("windowStartYear" -> "2020", "windowEndYear" -> "2024"),
      prov
    )
  )

  val edge: GraphEdge = ok(
    GraphEdge.create(
      ok(
        StableIds
          .graphEdgeId(EdgeClass.CoauthoredWith, r1.value, r2.value, policy, coauthorEdgeId.value)
      ),
      r1.value,
      EdgeClass.CoauthoredWith,
      r2.value,
      policy,
      coauthorEdgeId.value,
      Map(
        "jointPublicationCount" -> "3",
        "firstCollaborationYear" -> "2021",
        "lastCollaborationYear" -> "2024",
        "windowStartYear" -> "2020",
        "windowEndYear" -> "2024",
        "supportingWorksPointer" -> "pointer:synthetic-supporting-works-1"
      ),
      prov
    )
  )

  val excerpt = "A synthetic excerpt about collaboration."
  val excerptHash: String = IdHash.textHash(excerpt)
  val chunkId: ChunkId = ok(
    StableIds.chunkId(workId.value, "synthetic-snapshot-1", "abstract", None, excerptHash)
  )

  val textEvidence: EvidenceItem = {
    val p = provenance(textHash = Some(excerptHash))
    ok(
      EvidenceItem.create(
        ok(
          StableIds.evidenceId(
            EvidenceType.TextChunk,
            workId.value,
            chunkId.value,
            Some(runId),
            Some(excerptHash)
          )
        ),
        EvidenceType.TextChunk,
        workId.value,
        chunkId.value,
        Some(workId),
        "synthetic://evidence/chunks/example-1",
        Some(chunkId),
        None,
        0.842,
        Some(excerpt),
        p
      )
    )
  }

  val metricEvidence: EvidenceItem = ok(
    EvidenceItem.create(
      ok(
        StableIds.evidenceId(
          EvidenceType.Metric,
          r1.value,
          "metric:DISTINCT_COAUTHOR_COUNT",
          Some(runId),
          None
        )
      ),
      EvidenceType.Metric,
      r1.value,
      "metric:DISTINCT_COAUTHOR_COUNT",
      None,
      "synthetic://metrics/example-1",
      None,
      None,
      1.0,
      None,
      prov
    )
  )

  val bundle: EvidenceBundle = ok(
    EvidenceBundle.create(
      ok(
        StableIds
          .evidenceBundleId(queryId, Vector(metricEvidence.evidenceId, textEvidence.evidenceId))
      ),
      queryId,
      Vector(r1, r2),
      Vector(metricEvidence.evidenceId),
      Vector(textEvidence.evidenceId),
      Some(window),
      Some(0.75),
      prov
    )
  )

  val queryProvenance: Provenance = provenance(
    sources =
      Vector(ok(SourceRef.create(SourceType.UserQuery, "synthetic-runtime", queryId.value))),
    policyVersion = None,
    modelVersion = Some("example-model-v0"),
    promptVersion = Some("example-prompt-v0")
  )

  val plan: QueryPlan = ok(
    QueryPlan.create(
      queryId,
      Vector(QueryOperation.ResearcherRanking, QueryOperation.TemporalComparison),
      Vector("template-researcher-ranking-v0"),
      Vector(),
      Some(window),
      Vector(),
      Vector(),
      Vector(),
      Some(CollaborationMetric.DistinctCoauthorCount),
      Some(10),
      queryProvenance
    )
  )

  val claim: AnswerClaim = ok(
    AnswerClaim.create(
      "claim-1",
      "Ada Example has 2 distinct coauthors between 2020 and 2024.",
      Vector(metricEvidence.evidenceId),
      VerificationStatus.Verified,
      None,
      Some(window),
      queryProvenance
    )
  )

  val researcherAnswer: ResearcherAnswer = ok(
    ResearcherAnswer.create(
      r1,
      "Ada Example",
      1,
      CollaborationMetric.DistinctCoauthorCount,
      2.0,
      Some(window),
      Vector(metricEvidence.evidenceId)
    )
  )

  val summary = "Ada Example has the most distinct coauthors in the window."

  val answer: AnswerResponse = ok(
    AnswerResponse.create(
      queryId,
      bundle.bundleId,
      summary,
      Vector(researcherAnswer),
      Vector(claim),
      false,
      StableIds.answerHash(queryId, summary, false, Vector(claim)),
      queryProvenance
    )
  )

  // ---- Phase 4C source assertions (synthetic, frozen by the source-* golden files) ------------
  // W9000000001, I9000000001 and T9000000001 are invented OpenAlex-shaped tokens.

  val oaSource: SourceRef = ok(
    SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-1", "W9000000001")
  )
  val oaProv: Provenance = provenance(sources = Vector(oaSource))
  val oaWorkId: WorkId = ok(StableIds.openAlexWorkId("https://openalex.org/W9000000001"))
  val oaInstitutionId: InstitutionId =
    ok(StableIds.openAlexInstitutionId("https://openalex.org/I9000000001"))
  val oaTopicId: TopicId = ok(StableIds.openAlexTopicId("https://openalex.org/T9000000001"))
  val oaMention: MentionId = ok(StableIds.mentionId(oaWorkId, 0, "Ada Example"))

  val orcidAssertion: SourceIdentifierAssertion = ok(
    SourceIdentifierAssertion.derive(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.Orcid,
      "authorships[0].author.observed_orcids[1]",
      "https://orcid.org/" + adaOrcid,
      oaProv
    )
  )

  val magAssertion: SourceIdentifierAssertion = ok(
    SourceIdentifierAssertion.derive(
      SourceSubjectKind.Work,
      oaWorkId.value,
      IdentifierNamespace.Mag,
      "ids.mag",
      "9000000001",
      oaProv
    )
  )

  val topicAssociation: SourceAssociation = ok(
    SourceAssociation.derive(
      SourceAssociationKind.WorkTopic,
      oaWorkId.value,
      oaTopicId.value,
      "topics[0]",
      Some("1.0"),
      oaProv
    )
  )

  val institutionAssociation: SourceAssociation = ok(
    SourceAssociation.derive(
      SourceAssociationKind.MentionInstitution,
      oaMention.value,
      oaInstitutionId.value,
      "authorships[0].institutions[0]",
      None,
      oaProv
    )
  )
}
