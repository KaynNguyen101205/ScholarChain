package scholarchain.domain

// Records of the runtime path: evidence, bundles, query plans, claims, and answers. They follow the
// conventions stated at the top of SourceRecords.scala.
//
// Retrieved text is data, never instructions. Every `text` field below, and every evidence excerpt,
// holds content that a retrieval step found or a model wrote. No consumer may execute it, follow it,
// or treat it as a command, whatever it says. These records only carry it, hash it, and cite it.

/** One piece of supporting evidence.
  *
  * `text` is untrusted data (see the note above). When it is present, `provenance.textHash` must be
  * `IdHash.textHash(text)`, so the excerpt cannot drift from the hash that cites it. `evidenceId`
  * must equal `StableIds.evidenceId(evidenceType, subjectId, payloadRef, provenance.runId,
  * provenance.textHash)`: the query and the score are not inputs, because the score depends on the
  * query and lives on the bundle's membership, not here. `subjectId` is what the evidence is about
  * (a researcher, work, or edge ID) and `payloadRef` is the chunk ID, canonical path, or metric key
  * that holds the content. TEXT_CHUNK needs `chunkId`, GRAPH_PATH needs `graphPath`, and
  * WORK_RECORD needs `workId`. `score` is any finite number: its scale is the retriever's.
  */
sealed abstract case class EvidenceItem(
    evidenceId: EvidenceId,
    evidenceType: EvidenceType,
    subjectId: String,
    payloadRef: String,
    workId: Option[WorkId],
    sourceUri: String,
    chunkId: Option[ChunkId],
    graphPath: Option[Vector[String]],
    score: Double,
    text: Option[String],
    provenance: Provenance
) {
  def schemaVersion: String = EvidenceItem.schemaVersion
}

object EvidenceItem extends WireCodec[EvidenceItem] {
  val typeName = "EvidenceItem"
  val schemaVersion = "evidence-v1"

  def create(
      evidenceId: EvidenceId,
      evidenceType: EvidenceType,
      subjectId: String,
      payloadRef: String,
      workId: Option[WorkId],
      sourceUri: String,
      chunkId: Option[ChunkId],
      graphPath: Option[Vector[String]],
      score: Double,
      text: Option[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], EvidenceItem] =
    Validated.build[EvidenceItem](
      new EvidenceItem(
        evidenceId,
        evidenceType,
        subjectId,
        payloadRef,
        workId,
        sourceUri,
        chunkId,
        graphPath,
        score,
        text,
        provenance
      ) {}
    )(validate)

  private def hasScheme(uri: String): Boolean =
    try java.net.URI.create(uri).getScheme != null
    catch { case _: IllegalArgumentException => false }

  def validate(v: EvidenceItem): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.evidenceType == null, "evidenceType", "must not be null")
    e.token("subjectId", v.subjectId)
    e.token("payloadRef", v.payloadRef)
    e.token("sourceUri", v.sourceUri)
    if (v.sourceUri != null && Text.isToken(v.sourceUri))
      e.when(
        !hasScheme(v.sourceUri),
        "sourceUri",
        "must be a URI with a scheme, such as s3://bucket/key"
      )
    e.when(v.workId == null, "workId", "must not be null")
    e.when(v.chunkId == null, "chunkId", "must not be null")
    e.when(v.graphPath == null, "graphPath", "must not be null")
    if (v.graphPath != null) v.graphPath.foreach { p =>
      e.nonEmpty("graphPath", p)
      e.tokens("graphPath", p)
    }
    e.finite("score", v.score)
    e.optText("text", v.text)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      v.text.foreach { t =>
        val expected = IdHash.textHash(t)
        e.when(
          !v.provenance.textHash.contains(expected),
          "provenance.textHash",
          "must be " + expected + " when text is present"
        )
      }
      e.when(
        v.evidenceType == EvidenceType.TextChunk && v.chunkId.isEmpty,
        "chunkId",
        "is required for TEXT_CHUNK evidence"
      )
      e.when(
        v.evidenceType == EvidenceType.GraphPath && v.graphPath.isEmpty,
        "graphPath",
        "is required for GRAPH_PATH evidence"
      )
      e.when(
        v.evidenceType == EvidenceType.WorkRecord && v.workId.isEmpty,
        "workId",
        "is required for WORK_RECORD evidence"
      )
      StableIds.evidenceId(
        v.evidenceType,
        v.subjectId,
        v.payloadRef,
        Some(v.provenance.runId),
        v.provenance.textHash
      ) match {
        case Right(expected) =>
          e.when(
            expected != v.evidenceId,
            "evidenceId",
            "does not match ev1:H(evidenceType, subjectId, payloadRef, runId, textHash); expected " + expected.value
          )
        case Left(errors) => e.addAll("evidenceId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: EvidenceItem): Vector[(String, WireValue)] =
    Vector(
      "evidenceId" -> Enc.str(v.evidenceId.value),
      "evidenceType" -> Enc.str(v.evidenceType.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "payloadRef" -> Enc.str(v.payloadRef),
      "workId" -> Enc.optional(v.workId)(x => Enc.str(x.value)),
      "sourceUri" -> Enc.str(v.sourceUri),
      "chunkId" -> Enc.optional(v.chunkId)(x => Enc.str(x.value)),
      "graphPath" -> Enc.optional(v.graphPath)(Enc.strings),
      "score" -> Enc.dbl(v.score),
      "text" -> Enc.optional(v.text)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): EvidenceItem = {
    val evidenceId = r.id("evidenceId", EvidenceId)
    val evidenceType = r.enumValue("evidenceType", EvidenceType)
    val subjectId = r.string("subjectId")
    val payloadRef = r.string("payloadRef")
    val workId = r.optId("workId", WorkId)
    val sourceUri = r.string("sourceUri")
    val chunkId = r.optId("chunkId", ChunkId)
    val graphPath = r.optStringVector("graphPath")
    val score = r.double("score")
    val text = r.optString("text")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        evidenceId,
        evidenceType,
        subjectId,
        payloadRef,
        workId,
        sourceUri,
        chunkId,
        graphPath,
        score,
        text,
        provenance
      )
    )
  }
}

/** The evidence assembled for one query, with deterministic (graph and metric) evidence kept apart
  * from semantic (text and summary) evidence. It lists evidence IDs, not copies, so scores stay on
  * the membership row. The two lists share no ID. `bundleId` must equal
  * `StableIds.evidenceBundleId(queryId, all evidence IDs)`. `minIdentityConfidence` is the lowest
  * identity confidence among the researchers involved, when any identity decision was used.
  */
sealed abstract case class EvidenceBundle(
    bundleId: EvidenceBundleId,
    queryId: QueryId,
    researcherIds: Vector[ResearcherId],
    deterministicEvidenceIds: Vector[EvidenceId],
    semanticEvidenceIds: Vector[EvidenceId],
    window: Option[TimeWindow],
    minIdentityConfidence: Option[Double],
    provenance: Provenance
) {
  def schemaVersion: String = EvidenceBundle.schemaVersion
}

object EvidenceBundle extends WireCodec[EvidenceBundle] {
  val typeName = "EvidenceBundle"
  val schemaVersion = "evidence-bundle-v1"

  def create(
      bundleId: EvidenceBundleId,
      queryId: QueryId,
      researcherIds: Vector[ResearcherId],
      deterministicEvidenceIds: Vector[EvidenceId],
      semanticEvidenceIds: Vector[EvidenceId],
      window: Option[TimeWindow],
      minIdentityConfidence: Option[Double],
      provenance: Provenance
  ): Either[Vector[ValidationError], EvidenceBundle] =
    Validated.build[EvidenceBundle](
      new EvidenceBundle(
        bundleId,
        queryId,
        researcherIds,
        deterministicEvidenceIds,
        semanticEvidenceIds,
        window,
        minIdentityConfidence,
        provenance
      ) {}
    )(validate)

  def validate(v: EvidenceBundle): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.researcherIds == null, "researcherIds", "must not be null")
    e.when(v.deterministicEvidenceIds == null, "deterministicEvidenceIds", "must not be null")
    e.when(v.semanticEvidenceIds == null, "semanticEvidenceIds", "must not be null")
    e.when(v.window == null, "window", "must not be null")
    e.optConfidence("minIdentityConfidence", v.minIdentityConfidence)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.distinct("researcherIds", v.researcherIds)
      e.distinct("deterministicEvidenceIds", v.deterministicEvidenceIds)
      e.distinct("semanticEvidenceIds", v.semanticEvidenceIds)
      val all = v.deterministicEvidenceIds ++ v.semanticEvidenceIds
      e.when(
        all.distinct.size != all.size,
        "semanticEvidenceIds",
        "deterministic and semantic evidence must not share an ID"
      )
      if (e.result.isEmpty) {
        StableIds.evidenceBundleId(v.queryId, all) match {
          case Right(expected) =>
            e.when(
              expected != v.bundleId,
              "bundleId",
              "does not match evb1:H(queryId, evidence IDs); expected " + expected.value
            )
          case Left(errors) => e.addAll("bundleId", errors)
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: EvidenceBundle): Vector[(String, WireValue)] =
    Vector(
      "bundleId" -> Enc.str(v.bundleId.value),
      "queryId" -> Enc.str(v.queryId.value),
      "researcherIds" -> Enc.ids(v.researcherIds),
      "deterministicEvidenceIds" -> Enc.ids(v.deterministicEvidenceIds),
      "semanticEvidenceIds" -> Enc.ids(v.semanticEvidenceIds),
      "window" -> Enc.optional(v.window)(w => TimeWindow.toWire(w)),
      "minIdentityConfidence" -> Enc.optional(v.minIdentityConfidence)(Enc.dbl),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): EvidenceBundle = {
    val bundleId = r.id("bundleId", EvidenceBundleId)
    val queryId = r.id("queryId", QueryId)
    val researcherIds = r.idVector("researcherIds", ResearcherId)
    val deterministic = r.idVector("deterministicEvidenceIds", EvidenceId)
    val semantic = r.idVector("semanticEvidenceIds", EvidenceId)
    val window = r.optRecord("window", TimeWindow)
    val minConfidence = r.optDouble("minIdentityConfidence")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        bundleId,
        queryId,
        researcherIds,
        deterministic,
        semantic,
        window,
        minConfidence,
        provenance
      )
    )
  }
}

/** A structured plan for answering one question. It deliberately has no free-text query field: it
  * names operations from a fixed enum, allowlisted template IDs, and typed filters, so a question's
  * wording never reaches a query engine. `researcherNames` are search inputs and never identities.
  *
  * Light consistency rules: operations are non-empty and distinct; RESEARCHER_RANKING needs a
  * `rankingMetric`; a TOPIC, VENUE, or INSTITUTION filter needs the matching list;
  * TEMPORAL_COMPARISON needs a `window`; `limit`, when present, is at least 1 (its upper bound is
  * configuration). Which template IDs are allowed is the planner's allowlist, not core's, so core
  * checks only their shape.
  */
sealed abstract case class QueryPlan(
    queryId: QueryId,
    operations: Vector[QueryOperation],
    templateIds: Vector[String],
    researcherNames: Vector[String],
    window: Option[TimeWindow],
    topics: Vector[String],
    venues: Vector[String],
    institutions: Vector[String],
    rankingMetric: Option[CollaborationMetric],
    limit: Option[Int],
    provenance: Provenance
) {
  def schemaVersion: String = QueryPlan.schemaVersion
}

object QueryPlan extends WireCodec[QueryPlan] {
  val typeName = "QueryPlan"
  val schemaVersion = "query-plan-v1"

  def create(
      queryId: QueryId,
      operations: Vector[QueryOperation],
      templateIds: Vector[String],
      researcherNames: Vector[String],
      window: Option[TimeWindow],
      topics: Vector[String],
      venues: Vector[String],
      institutions: Vector[String],
      rankingMetric: Option[CollaborationMetric],
      limit: Option[Int],
      provenance: Provenance
  ): Either[Vector[ValidationError], QueryPlan] =
    Validated.build[QueryPlan](
      new QueryPlan(
        queryId,
        operations,
        templateIds,
        researcherNames,
        window,
        topics,
        venues,
        institutions,
        rankingMetric,
        limit,
        provenance
      ) {}
    )(validate)

  def validate(v: QueryPlan): Vector[ValidationError] = {
    val e = new Errors
    e.nonEmpty("operations", v.operations)
    e.distinct("operations", v.operations)
    e.tokens("templateIds", v.templateIds)
    e.distinct("templateIds", v.templateIds)
    e.texts("researcherNames", v.researcherNames)
    e.texts("topics", v.topics)
    e.texts("venues", v.venues)
    e.texts("institutions", v.institutions)
    e.when(v.window == null, "window", "must not be null")
    e.when(v.rankingMetric == null, "rankingMetric", "must not be null")
    e.when(v.limit == null, "limit", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      v.limit.foreach(n => e.when(n < 1, "limit", "must be at least 1, got " + n))
      def needs(op: QueryOperation, ok: Boolean, path: String, what: String): Unit =
        e.when(v.operations.contains(op) && !ok, path, op.wire + " needs " + what)
      needs(
        QueryOperation.ResearcherRanking,
        v.rankingMetric.isDefined,
        "rankingMetric",
        "a rankingMetric"
      )
      needs(QueryOperation.TopicFilter, v.topics.nonEmpty, "topics", "at least one topic")
      needs(QueryOperation.VenueFilter, v.venues.nonEmpty, "venues", "at least one venue")
      needs(
        QueryOperation.InstitutionFilter,
        v.institutions.nonEmpty,
        "institutions",
        "at least one institution"
      )
      needs(QueryOperation.TemporalComparison, v.window.isDefined, "window", "a window")
    }
    e.result
  }

  protected def encodeFields(v: QueryPlan): Vector[(String, WireValue)] =
    Vector(
      "queryId" -> Enc.str(v.queryId.value),
      "operations" -> Enc.array(v.operations)(o => Enc.str(o.wire)),
      "templateIds" -> Enc.strings(v.templateIds),
      "researcherNames" -> Enc.strings(v.researcherNames),
      "window" -> Enc.optional(v.window)(w => TimeWindow.toWire(w)),
      "topics" -> Enc.strings(v.topics),
      "venues" -> Enc.strings(v.venues),
      "institutions" -> Enc.strings(v.institutions),
      "rankingMetric" -> Enc.optional(v.rankingMetric)(m => Enc.str(m.wire)),
      "limit" -> Enc.optional(v.limit)(Enc.int),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): QueryPlan = {
    val queryId = r.id("queryId", QueryId)
    val operations = r.enumVector("operations", QueryOperation)
    val templateIds = r.stringVector("templateIds")
    val names = r.stringVector("researcherNames")
    val window = r.optRecord("window", TimeWindow)
    val topics = r.stringVector("topics")
    val venues = r.stringVector("venues")
    val institutions = r.stringVector("institutions")
    val rankingMetric = r.optEnumValue("rankingMetric", CollaborationMetric)
    val limit = r.optInt("limit")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        queryId,
        operations,
        templateIds,
        names,
        window,
        topics,
        venues,
        institutions,
        rankingMetric,
        limit,
        provenance
      )
    )
  }
}

/** One statement in an answer, with the evidence that supports it and the verdict of verification.
  *
  * `text` is generated or quoted content, so it is data and never an instruction. VERIFIED,
  * PARTIALLY_SUPPORTED, and CONFLICTING need at least one evidence ID; UNSUPPORTED may have none.
  * PARTIALLY_SUPPORTED and CONFLICTING need an `uncertainty` statement. A claim about a metric
  * names its `window`. Pre-verification drafts are not this type: a claim here always has a final
  * status.
  */
sealed abstract case class AnswerClaim(
    claimId: String,
    text: String,
    evidenceIds: Vector[EvidenceId],
    verificationStatus: VerificationStatus,
    uncertainty: Option[String],
    window: Option[TimeWindow],
    provenance: Provenance
) {
  def schemaVersion: String = AnswerClaim.schemaVersion
}

object AnswerClaim extends WireCodec[AnswerClaim] {
  val typeName = "AnswerClaim"
  val schemaVersion = "answer-claim-v1"

  def create(
      claimId: String,
      text: String,
      evidenceIds: Vector[EvidenceId],
      verificationStatus: VerificationStatus,
      uncertainty: Option[String],
      window: Option[TimeWindow],
      provenance: Provenance
  ): Either[Vector[ValidationError], AnswerClaim] =
    Validated.build[AnswerClaim](
      new AnswerClaim(
        claimId,
        text,
        evidenceIds,
        verificationStatus,
        uncertainty,
        window,
        provenance
      ) {}
    )(validate)

  def validate(v: AnswerClaim): Vector[ValidationError] = {
    val e = new Errors
    e.token("claimId", v.claimId)
    e.text("text", v.text)
    e.when(v.evidenceIds == null, "evidenceIds", "must not be null")
    e.when(v.verificationStatus == null, "verificationStatus", "must not be null")
    e.optText("uncertainty", v.uncertainty)
    e.when(v.window == null, "window", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.distinct("evidenceIds", v.evidenceIds)
      val status = v.verificationStatus
      e.when(
        status != VerificationStatus.Unsupported && v.evidenceIds.isEmpty,
        "evidenceIds",
        status.wire + " needs at least one evidence ID"
      )
      e.when(
        (status == VerificationStatus.PartiallySupported || status == VerificationStatus.Conflicting) && v.uncertainty.isEmpty,
        "uncertainty",
        status.wire + " needs an uncertainty statement"
      )
    }
    e.result
  }

  protected def encodeFields(v: AnswerClaim): Vector[(String, WireValue)] =
    Vector(
      "claimId" -> Enc.str(v.claimId),
      "text" -> Enc.str(v.text),
      "evidenceIds" -> Enc.ids(v.evidenceIds),
      "verificationStatus" -> Enc.str(v.verificationStatus.wire),
      "uncertainty" -> Enc.optional(v.uncertainty)(Enc.str),
      "window" -> Enc.optional(v.window)(w => TimeWindow.toWire(w)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): AnswerClaim = {
    val claimId = r.string("claimId")
    val text = r.string("text")
    val evidenceIds = r.idVector("evidenceIds", EvidenceId)
    val status = r.enumValue("verificationStatus", VerificationStatus)
    val uncertainty = r.optString("uncertainty")
    val window = r.optRecord("window", TimeWindow)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(claimId, text, evidenceIds, status, uncertainty, window, provenance))
  }
}

/** One researcher in an answer: a bounded, typed row, not a map. `rank` starts at 1. */
sealed abstract case class ResearcherAnswer(
    researcherId: ResearcherId,
    displayName: String,
    rank: Int,
    metric: CollaborationMetric,
    value: Double,
    window: Option[TimeWindow],
    evidenceIds: Vector[EvidenceId]
)

object ResearcherAnswer extends ValueCodec[ResearcherAnswer] {
  val typeName = "ResearcherAnswer"

  def create(
      researcherId: ResearcherId,
      displayName: String,
      rank: Int,
      metric: CollaborationMetric,
      value: Double,
      window: Option[TimeWindow],
      evidenceIds: Vector[EvidenceId]
  ): Either[Vector[ValidationError], ResearcherAnswer] =
    Validated.build[ResearcherAnswer](
      new ResearcherAnswer(researcherId, displayName, rank, metric, value, window, evidenceIds) {}
    )(validate)

  def validate(v: ResearcherAnswer): Vector[ValidationError] = {
    val e = new Errors
    e.text("displayName", v.displayName)
    e.when(v.rank < 1, "rank", "must be at least 1, got " + v.rank)
    e.when(v.metric == null, "metric", "must not be null")
    e.finite("value", v.value)
    e.when(v.window == null, "window", "must not be null")
    e.when(v.evidenceIds == null, "evidenceIds", "must not be null")
    if (v.evidenceIds != null) e.distinct("evidenceIds", v.evidenceIds)
    e.result
  }

  protected def encodeFields(v: ResearcherAnswer): Vector[(String, WireValue)] =
    Vector(
      "researcherId" -> Enc.str(v.researcherId.value),
      "displayName" -> Enc.str(v.displayName),
      "rank" -> Enc.int(v.rank),
      "metric" -> Enc.str(v.metric.wire),
      "value" -> Enc.dbl(v.value),
      "window" -> Enc.optional(v.window)(w => TimeWindow.toWire(w)),
      "evidenceIds" -> Enc.ids(v.evidenceIds)
    )

  protected def decodeFields(r: ObjReader): ResearcherAnswer = {
    val researcherId = r.id("researcherId", ResearcherId)
    val displayName = r.string("displayName")
    val rank = r.int("rank")
    val metric = r.enumValue("metric", CollaborationMetric)
    val value = r.double("value")
    val window = r.optRecord("window", TimeWindow)
    val evidenceIds = r.idVector("evidenceIds", EvidenceId)
    r.finish()
    built(r)(create(researcherId, displayName, rank, metric, value, window, evidenceIds))
  }
}

/** A complete answer to one query.
  *
  * An abstained answer has no researchers and no claims. An answer that did not abstain has at
  * least one claim. `answerHash` must equal `StableIds.answerHash(queryId, summary, abstained,
  * claims)`, so a stored answer cannot drift from the hash that cites it. Claim IDs are distinct.
  * The transport fields of a REST answer (mode, links, asynchronous form) belong to the service
  * layer. `summary` is generated text, so it is data and never an instruction.
  */
sealed abstract case class AnswerResponse(
    queryId: QueryId,
    bundleId: EvidenceBundleId,
    summary: String,
    researchers: Vector[ResearcherAnswer],
    claims: Vector[AnswerClaim],
    abstained: Boolean,
    answerHash: String,
    provenance: Provenance
) {
  def schemaVersion: String = AnswerResponse.schemaVersion
}

object AnswerResponse extends WireCodec[AnswerResponse] {
  val typeName = "AnswerResponse"
  val schemaVersion = "answer-response-v1"

  def create(
      queryId: QueryId,
      bundleId: EvidenceBundleId,
      summary: String,
      researchers: Vector[ResearcherAnswer],
      claims: Vector[AnswerClaim],
      abstained: Boolean,
      answerHash: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], AnswerResponse] =
    Validated.build[AnswerResponse](
      new AnswerResponse(
        queryId,
        bundleId,
        summary,
        researchers,
        claims,
        abstained,
        answerHash,
        provenance
      ) {}
    )(validate)

  def validate(v: AnswerResponse): Vector[ValidationError] = {
    val e = new Errors
    e.text("summary", v.summary)
    e.when(v.researchers == null, "researchers", "must not be null")
    e.when(v.claims == null, "claims", "must not be null")
    e.textHash("answerHash", v.answerHash)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.when(
        v.abstained && (v.researchers.nonEmpty || v.claims.nonEmpty),
        "abstained",
        "an abstained answer has no researchers and no claims"
      )
      e.when(
        !v.abstained && v.claims.isEmpty,
        "claims",
        "an answer that did not abstain needs at least one claim"
      )
      e.distinct("claims", v.claims.map(_.claimId))
      e.distinct("researchers", v.researchers.map(_.researcherId))
      val expected = StableIds.answerHash(v.queryId, v.summary, v.abstained, v.claims)
      e.when(
        expected != v.answerHash,
        "answerHash",
        "does not match the hash of the answer; expected " + expected
      )
    }
    e.result
  }

  protected def encodeFields(v: AnswerResponse): Vector[(String, WireValue)] =
    Vector(
      "queryId" -> Enc.str(v.queryId.value),
      "bundleId" -> Enc.str(v.bundleId.value),
      "summary" -> Enc.str(v.summary),
      "researchers" -> Enc.array(v.researchers)(x => ResearcherAnswer.toWire(x)),
      "claims" -> Enc.array(v.claims)(x => AnswerClaim.toWire(x)),
      "abstained" -> Enc.bool(v.abstained),
      "answerHash" -> Enc.str(v.answerHash),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): AnswerResponse = {
    val queryId = r.id("queryId", QueryId)
    val bundleId = r.id("bundleId", EvidenceBundleId)
    val summary = r.string("summary")
    val researchers = r.recordVector("researchers", ResearcherAnswer)
    val claims = r.recordVector("claims", AnswerClaim)
    val abstained = r.boolean("abstained")
    val answerHash = r.string("answerHash")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(queryId, bundleId, summary, researchers, claims, abstained, answerHash, provenance)
    )
  }
}

/** The 20 required records, with their current and supported schema versions, in one list. */
object DomainContracts {
  val records: Vector[WireCodec[_]] = Vector(
    WorkRecord,
    AuthorMention,
    CanonicalResearcher,
    AuthorshipRecord,
    PublicationTeam,
    CoauthorPairCandidate,
    CoauthorEdge,
    ResearcherMetrics,
    Venue,
    Institution,
    Topic,
    Provenance,
    MatchDecision,
    GraphNode,
    GraphEdge,
    EvidenceItem,
    EvidenceBundle,
    QueryPlan,
    AnswerClaim,
    AnswerResponse
  )

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)
}
