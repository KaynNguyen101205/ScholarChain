package scholarchain.domain

// Records of the entity-linkage and graph stages: the coauthor edge, researcher metrics, the venue,
// institution, and topic entities, match decisions, and graph nodes and edges. They follow the
// conventions stated at the top of SourceRecords.scala.

/** A consolidated collaboration between two canonical researchers inside one time window.
  *
  * `researcherA < researcherB` strictly under UnsignedUtf8 and both are canonical researcher IDs: a
  * mention ID cannot be passed here, because the type is ResearcherId. `edgeId` must equal
  * `StableIds.coauthorEdgeId(researcherA, researcherB, window, policyVersion)`. The collaboration
  * years lie inside the window with `windowStartYear <= first <= last <= windowEndYear`.
  * `representativeWorkIds` is strictly ascending (deterministic, duplicate-free) and no longer than
  * the joint count; how many to keep is configuration. Either representatives or a
  * `supportingWorksPointer` locate the supporting works. `minIdentityConfidence` is the lowest
  * confidence among the identity decisions behind the endpoints, when any were involved.
  */
sealed abstract case class CoauthorEdge(
    edgeId: CoauthorEdgeId,
    researcherA: ResearcherId,
    researcherB: ResearcherId,
    windowStartYear: Int,
    windowEndYear: Int,
    jointPublicationCount: Long,
    firstCollaborationYear: Int,
    lastCollaborationYear: Int,
    representativeWorkIds: Vector[WorkId],
    supportingWorksPointer: Option[String],
    minIdentityConfidence: Option[Double],
    policyVersion: String,
    provenance: Provenance
) {
  def schemaVersion: String = CoauthorEdge.schemaVersion
}

object CoauthorEdge extends WireCodec[CoauthorEdge] {
  val typeName = "CoauthorEdge"
  val schemaVersion = "coauthor-edge-v1"

  def create(
      edgeId: CoauthorEdgeId,
      researcherA: ResearcherId,
      researcherB: ResearcherId,
      windowStartYear: Int,
      windowEndYear: Int,
      jointPublicationCount: Long,
      firstCollaborationYear: Int,
      lastCollaborationYear: Int,
      representativeWorkIds: Vector[WorkId],
      supportingWorksPointer: Option[String],
      minIdentityConfidence: Option[Double],
      policyVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], CoauthorEdge] =
    Validated.build[CoauthorEdge](
      new CoauthorEdge(
        edgeId,
        researcherA,
        researcherB,
        windowStartYear,
        windowEndYear,
        jointPublicationCount,
        firstCollaborationYear,
        lastCollaborationYear,
        representativeWorkIds,
        supportingWorksPointer,
        minIdentityConfidence,
        policyVersion,
        provenance
      ) {}
    )(validate)

  def validate(v: CoauthorEdge): Vector[ValidationError] = {
    val e = new Errors
    PairOrder
      .problem(v.researcherA.value, v.researcherB.value)
      .foreach(m => e.add("researcherB", m))
    TimeWindow.check(e, "windowStartYear", "windowEndYear", v.windowStartYear, v.windowEndYear)
    e.count("jointPublicationCount", v.jointPublicationCount)
    e.when(
      v.jointPublicationCount < 1L,
      "jointPublicationCount",
      "an edge needs at least one joint publication, got " + v.jointPublicationCount
    )
    e.year("firstCollaborationYear", v.firstCollaborationYear)
    e.year("lastCollaborationYear", v.lastCollaborationYear)
    e.when(
      v.firstCollaborationYear > v.lastCollaborationYear,
      "lastCollaborationYear",
      "must not be before firstCollaborationYear"
    )
    e.when(
      v.firstCollaborationYear < v.windowStartYear,
      "firstCollaborationYear",
      "must not be before windowStartYear"
    )
    e.when(
      v.lastCollaborationYear > v.windowEndYear,
      "lastCollaborationYear",
      "must not be after windowEndYear"
    )
    e.when(v.representativeWorkIds == null, "representativeWorkIds", "must not be null")
    e.optToken("supportingWorksPointer", v.supportingWorksPointer)
    e.optConfidence("minIdentityConfidence", v.minIdentityConfidence)
    e.versionLabel("policyVersion", v.policyVersion)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      val ids = v.representativeWorkIds.map(_.value)
      e.when(
        !UnsignedUtf8.isStrictlyAscending(ids),
        "representativeWorkIds",
        "must be strictly ascending in unsigned UTF-8 order, without duplicates"
      )
      e.when(
        ids.size.toLong > v.jointPublicationCount,
        "representativeWorkIds",
        "cannot be longer than jointPublicationCount"
      )
      e.when(
        ids.isEmpty && v.supportingWorksPointer.isEmpty,
        "representativeWorkIds",
        "needs at least one work ID or a supportingWorksPointer"
      )
      TimeWindow.create(v.windowStartYear, v.windowEndYear) match {
        case Right(window) =>
          StableIds.coauthorEdgeId(v.researcherA, v.researcherB, window, v.policyVersion) match {
            case Right(expected) =>
              e.when(
                expected != v.edgeId,
                "edgeId",
                "does not match ce1:H(researcherA, researcherB, window, policyVersion); expected " + expected.value
              )
            case Left(errors) => e.addAll("edgeId", errors)
          }
        case Left(errors) => e.addAll("window", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: CoauthorEdge): Vector[(String, WireValue)] =
    Vector(
      "edgeId" -> Enc.str(v.edgeId.value),
      "researcherA" -> Enc.str(v.researcherA.value),
      "researcherB" -> Enc.str(v.researcherB.value),
      "windowStartYear" -> Enc.int(v.windowStartYear),
      "windowEndYear" -> Enc.int(v.windowEndYear),
      "jointPublicationCount" -> Enc.long(v.jointPublicationCount),
      "firstCollaborationYear" -> Enc.int(v.firstCollaborationYear),
      "lastCollaborationYear" -> Enc.int(v.lastCollaborationYear),
      "representativeWorkIds" -> Enc.ids(v.representativeWorkIds),
      "supportingWorksPointer" -> Enc.optional(v.supportingWorksPointer)(Enc.str),
      "minIdentityConfidence" -> Enc.optional(v.minIdentityConfidence)(Enc.dbl),
      "policyVersion" -> Enc.str(v.policyVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CoauthorEdge = {
    val edgeId = r.id("edgeId", CoauthorEdgeId)
    val a = r.id("researcherA", ResearcherId)
    val b = r.id("researcherB", ResearcherId)
    val start = r.int("windowStartYear")
    val end = r.int("windowEndYear")
    val count = r.long("jointPublicationCount")
    val first = r.int("firstCollaborationYear")
    val last = r.int("lastCollaborationYear")
    val reps = r.idVector("representativeWorkIds", WorkId)
    val pointer = r.optString("supportingWorksPointer")
    val minConfidence = r.optDouble("minIdentityConfidence")
    val policy = r.string("policyVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        edgeId,
        a,
        b,
        start,
        end,
        count,
        first,
        last,
        reps,
        pointer,
        minConfidence,
        policy,
        provenance
      )
    )
  }
}

/** Collaboration measures of one canonical researcher over one window, computed by a graph job.
  *
  * Counts are integers in 0..2^53. `weightedDegree` is a Long, the sum of integer joint-publication
  * counts, not a Double (a human is asked to confirm). `bridgeScore` and `bridgeMeasureName` are
  * present together or absent together, so a score never appears without naming its measure.
  * `unresolvedMentionCount` exposes how many mentions in the window could not be attributed to any
  * researcher, so an undercount stays visible. `maximumTeamWorkIds` is strictly ascending.
  */
sealed abstract case class ResearcherMetrics(
    researcherId: ResearcherId,
    publicationCount: Long,
    distinctCoauthorCount: Long,
    totalCoauthorOccurrences: Long,
    averageCoauthorsPerPaper: Double,
    maximumCoauthorsOnOnePaper: Long,
    maximumTeamWorkIds: Vector[WorkId],
    weightedDegree: Long,
    componentId: String,
    componentSize: Long,
    communityId: Option[String],
    bridgeScore: Option[Double],
    bridgeMeasureName: Option[String],
    coreness: Option[Int],
    windowStartYear: Int,
    windowEndYear: Int,
    metricVersion: String,
    unresolvedMentionCount: Long,
    provenance: Provenance
) {
  def schemaVersion: String = ResearcherMetrics.schemaVersion
}

object ResearcherMetrics extends WireCodec[ResearcherMetrics] {
  val typeName = "ResearcherMetrics"
  val schemaVersion = "researcher-metrics-v1"

  def create(
      researcherId: ResearcherId,
      publicationCount: Long,
      distinctCoauthorCount: Long,
      totalCoauthorOccurrences: Long,
      averageCoauthorsPerPaper: Double,
      maximumCoauthorsOnOnePaper: Long,
      maximumTeamWorkIds: Vector[WorkId],
      weightedDegree: Long,
      componentId: String,
      componentSize: Long,
      communityId: Option[String],
      bridgeScore: Option[Double],
      bridgeMeasureName: Option[String],
      coreness: Option[Int],
      windowStartYear: Int,
      windowEndYear: Int,
      metricVersion: String,
      unresolvedMentionCount: Long,
      provenance: Provenance
  ): Either[Vector[ValidationError], ResearcherMetrics] =
    Validated.build[ResearcherMetrics](
      new ResearcherMetrics(
        researcherId,
        publicationCount,
        distinctCoauthorCount,
        totalCoauthorOccurrences,
        averageCoauthorsPerPaper,
        maximumCoauthorsOnOnePaper,
        maximumTeamWorkIds,
        weightedDegree,
        componentId,
        componentSize,
        communityId,
        bridgeScore,
        bridgeMeasureName,
        coreness,
        windowStartYear,
        windowEndYear,
        metricVersion,
        unresolvedMentionCount,
        provenance
      ) {}
    )(validate)

  def validate(v: ResearcherMetrics): Vector[ValidationError] = {
    val e = new Errors
    e.count("publicationCount", v.publicationCount)
    e.count("distinctCoauthorCount", v.distinctCoauthorCount)
    e.count("totalCoauthorOccurrences", v.totalCoauthorOccurrences)
    e.finite("averageCoauthorsPerPaper", v.averageCoauthorsPerPaper)
    e.when(v.averageCoauthorsPerPaper < 0.0, "averageCoauthorsPerPaper", "must not be negative")
    e.count("maximumCoauthorsOnOnePaper", v.maximumCoauthorsOnOnePaper)
    e.when(v.maximumTeamWorkIds == null, "maximumTeamWorkIds", "must not be null")
    e.count("weightedDegree", v.weightedDegree)
    e.token("componentId", v.componentId)
    e.count("componentSize", v.componentSize)
    e.when(
      v.componentSize < 1L,
      "componentSize",
      "a component holds at least the researcher, got " + v.componentSize
    )
    e.optToken("communityId", v.communityId)
    e.when(v.bridgeScore == null, "bridgeScore", "must not be null")
    e.when(v.bridgeMeasureName == null, "bridgeMeasureName", "must not be null")
    if (v.bridgeScore != null && v.bridgeMeasureName != null) {
      v.bridgeScore.foreach(s => e.finite("bridgeScore", s))
      e.optToken("bridgeMeasureName", v.bridgeMeasureName)
      e.when(
        v.bridgeScore.isDefined != v.bridgeMeasureName.isDefined,
        "bridgeMeasureName",
        "bridgeScore and bridgeMeasureName must be present together"
      )
    }
    e.when(v.coreness == null, "coreness", "must not be null")
    if (v.coreness != null)
      v.coreness.foreach(c => e.when(c < 0, "coreness", "must not be negative, got " + c))
    TimeWindow.check(e, "windowStartYear", "windowEndYear", v.windowStartYear, v.windowEndYear)
    e.versionLabel("metricVersion", v.metricVersion)
    e.count("unresolvedMentionCount", v.unresolvedMentionCount)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.when(
        v.distinctCoauthorCount > v.totalCoauthorOccurrences,
        "distinctCoauthorCount",
        "cannot exceed totalCoauthorOccurrences"
      )
      e.when(
        v.maximumCoauthorsOnOnePaper > v.totalCoauthorOccurrences,
        "maximumCoauthorsOnOnePaper",
        "cannot exceed totalCoauthorOccurrences"
      )
      e.when(
        v.weightedDegree < v.distinctCoauthorCount,
        "weightedDegree",
        "cannot be below distinctCoauthorCount"
      )
      e.when(
        !UnsignedUtf8.isStrictlyAscending(v.maximumTeamWorkIds.map(_.value)),
        "maximumTeamWorkIds",
        "must be strictly ascending in unsigned UTF-8 order, without duplicates"
      )
    }
    e.result
  }

  protected def encodeFields(v: ResearcherMetrics): Vector[(String, WireValue)] =
    Vector(
      "researcherId" -> Enc.str(v.researcherId.value),
      "publicationCount" -> Enc.long(v.publicationCount),
      "distinctCoauthorCount" -> Enc.long(v.distinctCoauthorCount),
      "totalCoauthorOccurrences" -> Enc.long(v.totalCoauthorOccurrences),
      "averageCoauthorsPerPaper" -> Enc.dbl(v.averageCoauthorsPerPaper),
      "maximumCoauthorsOnOnePaper" -> Enc.long(v.maximumCoauthorsOnOnePaper),
      "maximumTeamWorkIds" -> Enc.ids(v.maximumTeamWorkIds),
      "weightedDegree" -> Enc.long(v.weightedDegree),
      "componentId" -> Enc.str(v.componentId),
      "componentSize" -> Enc.long(v.componentSize),
      "communityId" -> Enc.optional(v.communityId)(Enc.str),
      "bridgeScore" -> Enc.optional(v.bridgeScore)(Enc.dbl),
      "bridgeMeasureName" -> Enc.optional(v.bridgeMeasureName)(Enc.str),
      "coreness" -> Enc.optional(v.coreness)(Enc.int),
      "windowStartYear" -> Enc.int(v.windowStartYear),
      "windowEndYear" -> Enc.int(v.windowEndYear),
      "metricVersion" -> Enc.str(v.metricVersion),
      "unresolvedMentionCount" -> Enc.long(v.unresolvedMentionCount),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ResearcherMetrics = {
    val researcherId = r.id("researcherId", ResearcherId)
    val publicationCount = r.long("publicationCount")
    val distinct = r.long("distinctCoauthorCount")
    val total = r.long("totalCoauthorOccurrences")
    val average = r.double("averageCoauthorsPerPaper")
    val maxTeam = r.long("maximumCoauthorsOnOnePaper")
    val maxTeamWorks = r.idVector("maximumTeamWorkIds", WorkId)
    val weighted = r.long("weightedDegree")
    val componentId = r.string("componentId")
    val componentSize = r.long("componentSize")
    val communityId = r.optString("communityId")
    val bridgeScore = r.optDouble("bridgeScore")
    val bridgeName = r.optString("bridgeMeasureName")
    val coreness = r.optInt("coreness")
    val start = r.int("windowStartYear")
    val end = r.int("windowEndYear")
    val metricVersion = r.string("metricVersion")
    val unresolved = r.long("unresolvedMentionCount")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        researcherId,
        publicationCount,
        distinct,
        total,
        average,
        maxTeam,
        maxTeamWorks,
        weighted,
        componentId,
        componentSize,
        communityId,
        bridgeScore,
        bridgeName,
        coreness,
        start,
        end,
        metricVersion,
        unresolved,
        provenance
      )
    )
  }
}

/** A publication venue. `venueId` is a source-namespaced ID or `scv1:H(source, normalizedName)`
  * under the tag `scholarchain.venue` or, for a journal, `scholarchain.venue-journal`.
  */
sealed abstract case class Venue(
    venueId: VenueId,
    name: String,
    normalizedName: String,
    venueType: Option[String],
    externalIds: Vector[ExternalId],
    provenance: Provenance
) {
  def schemaVersion: String = Venue.schemaVersion
}

object Venue extends WireCodec[Venue] {
  val typeName = "Venue"
  val schemaVersion = "venue-v1"

  def create(
      venueId: VenueId,
      name: String,
      normalizedName: String,
      venueType: Option[String],
      externalIds: Vector[ExternalId],
      provenance: Provenance
  ): Either[Vector[ValidationError], Venue] =
    Validated.build[Venue](
      new Venue(venueId, name, normalizedName, venueType, externalIds, provenance) {}
    )(validate)

  def validate(v: Venue): Vector[ValidationError] = {
    val e = new Errors
    e.text("name", v.name)
    e.text("normalizedName", v.normalizedName)
    e.optText("venueType", v.venueType)
    e.when(v.externalIds == null, "externalIds", "must not be null")
    if (v.externalIds != null) e.distinct("externalIds", v.externalIds)
    e.when(v.provenance == null, "provenance", "is required")
    e.result
  }

  protected def encodeFields(v: Venue): Vector[(String, WireValue)] =
    Vector(
      "venueId" -> Enc.str(v.venueId.value),
      "name" -> Enc.str(v.name),
      "normalizedName" -> Enc.str(v.normalizedName),
      "venueType" -> Enc.optional(v.venueType)(Enc.str),
      "externalIds" -> Enc.array(v.externalIds)(x => ExternalId.toWire(x)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): Venue = {
    val venueId = r.id("venueId", VenueId)
    val name = r.string("name")
    val normalizedName = r.string("normalizedName")
    val venueType = r.optString("venueType")
    val externalIds = r.recordVector("externalIds", ExternalId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(venueId, name, normalizedName, venueType, externalIds, provenance))
  }
}

/** An institution. `institutionId` is a source-namespaced ID or `sci1:H(source, normalizedName)`.
  */
sealed abstract case class Institution(
    institutionId: InstitutionId,
    name: String,
    normalizedName: String,
    country: Option[String],
    externalIds: Vector[ExternalId],
    provenance: Provenance
) {
  def schemaVersion: String = Institution.schemaVersion
}

object Institution extends WireCodec[Institution] {
  val typeName = "Institution"
  val schemaVersion = "institution-v1"

  def create(
      institutionId: InstitutionId,
      name: String,
      normalizedName: String,
      country: Option[String],
      externalIds: Vector[ExternalId],
      provenance: Provenance
  ): Either[Vector[ValidationError], Institution] =
    Validated.build[Institution](
      new Institution(institutionId, name, normalizedName, country, externalIds, provenance) {}
    )(validate)

  def validate(v: Institution): Vector[ValidationError] = {
    val e = new Errors
    e.text("name", v.name)
    e.text("normalizedName", v.normalizedName)
    e.optText("country", v.country)
    e.when(v.externalIds == null, "externalIds", "must not be null")
    if (v.externalIds != null) e.distinct("externalIds", v.externalIds)
    e.when(v.provenance == null, "provenance", "is required")
    e.result
  }

  protected def encodeFields(v: Institution): Vector[(String, WireValue)] =
    Vector(
      "institutionId" -> Enc.str(v.institutionId.value),
      "name" -> Enc.str(v.name),
      "normalizedName" -> Enc.str(v.normalizedName),
      "country" -> Enc.optional(v.country)(Enc.str),
      "externalIds" -> Enc.array(v.externalIds)(x => ExternalId.toWire(x)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): Institution = {
    val institutionId = r.id("institutionId", InstitutionId)
    val name = r.string("name")
    val normalizedName = r.string("normalizedName")
    val country = r.optString("country")
    val externalIds = r.recordVector("externalIds", ExternalId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(institutionId, name, normalizedName, country, externalIds, provenance))
  }
}

/** A topic. `topicId` is a source-namespaced ID or `sct1:H(source, normalizedName)`. */
sealed abstract case class Topic(
    topicId: TopicId,
    name: String,
    normalizedName: String,
    externalIds: Vector[ExternalId],
    provenance: Provenance
) {
  def schemaVersion: String = Topic.schemaVersion
}

object Topic extends WireCodec[Topic] {
  val typeName = "Topic"
  val schemaVersion = "topic-v1"

  def create(
      topicId: TopicId,
      name: String,
      normalizedName: String,
      externalIds: Vector[ExternalId],
      provenance: Provenance
  ): Either[Vector[ValidationError], Topic] =
    Validated.build[Topic](new Topic(topicId, name, normalizedName, externalIds, provenance) {})(
      validate
    )

  def validate(v: Topic): Vector[ValidationError] = {
    val e = new Errors
    e.text("name", v.name)
    e.text("normalizedName", v.normalizedName)
    e.when(v.externalIds == null, "externalIds", "must not be null")
    if (v.externalIds != null) e.distinct("externalIds", v.externalIds)
    e.when(v.provenance == null, "provenance", "is required")
    e.result
  }

  protected def encodeFields(v: Topic): Vector[(String, WireValue)] =
    Vector(
      "topicId" -> Enc.str(v.topicId.value),
      "name" -> Enc.str(v.name),
      "normalizedName" -> Enc.str(v.normalizedName),
      "externalIds" -> Enc.array(v.externalIds)(x => ExternalId.toWire(x)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): Topic = {
    val topicId = r.id("topicId", TopicId)
    val name = r.string("name")
    val normalizedName = r.string("normalizedName")
    val externalIds = r.recordVector("externalIds", ExternalId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(topicId, name, normalizedName, externalIds, provenance))
  }
}

/** One entity-linkage decision, with everything the linkage policy requires to be preserved: the
  * source record ID and candidate target ID, the features and rules behind the decision, the model
  * or prompt version when one was used, the confidence, the outcome, reason codes, the decision
  * time, and the run.
  *
  * `sourceKind` and `targetKind` say what kind of entity `sourceId` and `targetId` are, and each ID
  * must be valid for its kind. The kinds are equal, or the source is an AuthorMention and the
  * target is a Researcher (a mention resolved to a researcher). `decisionId` must equal
  * `StableIds.matchDecisionId(sourceId, targetId, policyVersion, runId)`. `decidedAt` is an
  * ISO-8601 UTC instant ending in `Z`, taken from the run manifest and not from a wall clock read
  * by core. `runId` must equal `provenance.runId`, and `policyVersion` must equal
  * `provenance.policyVersion`. A prompt version needs a model version. This contract does not say
  * how a decision is reached; that policy belongs to the entity-resolution module.
  */
sealed abstract case class MatchDecision(
    decisionId: MatchDecisionId,
    sourceKind: NodeClass,
    targetKind: NodeClass,
    sourceId: String,
    targetId: String,
    features: Map[String, Double],
    rulesFired: Vector[String],
    decision: MatchOutcome,
    confidence: Double,
    reasonCodes: Vector[String],
    policyVersion: String,
    modelVersion: Option[String],
    promptVersion: Option[String],
    decidedAt: String,
    runId: RunId,
    provenance: Provenance
) {
  def schemaVersion: String = MatchDecision.schemaVersion
}

object MatchDecision extends WireCodec[MatchDecision] {
  val typeName = "MatchDecision"
  val schemaVersion = "match-decision-v1"

  /** The node classes that a decision can link. */
  val linkableKinds: Vector[NodeClass] = Vector(
    NodeClass.Researcher,
    NodeClass.AuthorMention,
    NodeClass.Work,
    NodeClass.Venue,
    NodeClass.Institution,
    NodeClass.Topic
  )

  def create(
      decisionId: MatchDecisionId,
      sourceKind: NodeClass,
      targetKind: NodeClass,
      sourceId: String,
      targetId: String,
      features: Map[String, Double],
      rulesFired: Vector[String],
      decision: MatchOutcome,
      confidence: Double,
      reasonCodes: Vector[String],
      policyVersion: String,
      modelVersion: Option[String],
      promptVersion: Option[String],
      decidedAt: String,
      runId: RunId,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecision] =
    Validated.build[MatchDecision](
      new MatchDecision(
        decisionId,
        sourceKind,
        targetKind,
        sourceId,
        targetId,
        features,
        rulesFired,
        decision,
        confidence,
        reasonCodes,
        policyVersion,
        modelVersion,
        promptVersion,
        decidedAt,
        runId,
        provenance
      ) {}
    )(validate)

  private val InstantShape = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z""".r

  private def isUtcInstant(s: String): Boolean =
    InstantShape.pattern.matcher(s).matches() &&
      (try { java.time.Instant.parse(s); true }
      catch { case _: java.time.format.DateTimeParseException => false })

  def validate(v: MatchDecision): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.sourceKind == null, "sourceKind", "must not be null")
    e.when(v.targetKind == null, "targetKind", "must not be null")
    e.when(v.sourceId == null, "sourceId", "must not be null")
    e.when(v.targetId == null, "targetId", "must not be null")
    e.when(v.features == null, "features", "must not be null")
    e.when(v.decision == null, "decision", "must not be null")
    e.confidence("confidence", v.confidence)
    e.nonEmpty("reasonCodes", v.reasonCodes)
    e.tokens("reasonCodes", v.reasonCodes)
    e.tokens("rulesFired", v.rulesFired)
    e.versionLabel("policyVersion", v.policyVersion)
    e.optVersionLabel("modelVersion", v.modelVersion)
    e.optVersionLabel("promptVersion", v.promptVersion)
    e.when(v.decidedAt == null, "decidedAt", "must not be null")
    e.when(v.runId == null, "runId", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.when(
        !linkableKinds.contains(v.sourceKind),
        "sourceKind",
        v.sourceKind.wire + " is not a linkable entity kind"
      )
      e.when(
        !linkableKinds.contains(v.targetKind),
        "targetKind",
        v.targetKind.wire + " is not a linkable entity kind"
      )
      val kindsFit = v.sourceKind == v.targetKind ||
        (v.sourceKind == NodeClass.AuthorMention && v.targetKind == NodeClass.Researcher)
      e.when(
        !kindsFit,
        "targetKind",
        "must equal sourceKind, or be Researcher when sourceKind is AuthorMention"
      )
      IdGrammar
        .nodeIdProblem(v.sourceKind, v.sourceId)
        .foreach(m => e.add("sourceId", "is not a valid " + v.sourceKind.wire + " ID: " + m))
      IdGrammar
        .nodeIdProblem(v.targetKind, v.targetId)
        .foreach(m => e.add("targetId", "is not a valid " + v.targetKind.wire + " ID: " + m))
      e.when(v.sourceId == v.targetId, "targetId", "a decision links two different records")
      v.features.foreach { case (k, d) =>
        e.token("features." + k, k)
        e.finite("features." + k, d)
      }
      e.when(
        !isUtcInstant(v.decidedAt),
        "decidedAt",
        "must be an ISO-8601 UTC instant such as 2026-01-02T03:04:05Z"
      )
      e.when(
        v.promptVersion.isDefined && v.modelVersion.isEmpty,
        "promptVersion",
        "needs a modelVersion"
      )
      e.when(v.runId != v.provenance.runId, "runId", "must equal provenance.runId")
      e.when(
        !v.provenance.policyVersion.contains(v.policyVersion),
        "policyVersion",
        "must equal provenance.policyVersion"
      )
    }
    if (e.result.isEmpty) {
      StableIds.matchDecisionId(v.sourceId, v.targetId, v.policyVersion, v.runId) match {
        case Right(expected) =>
          e.when(
            expected != v.decisionId,
            "decisionId",
            "does not match md1:H(sourceId, targetId, policyVersion, runId); expected " + expected.value
          )
        case Left(errors) => e.addAll("decisionId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: MatchDecision): Vector[(String, WireValue)] =
    Vector(
      "decisionId" -> Enc.str(v.decisionId.value),
      "sourceKind" -> Enc.str(v.sourceKind.wire),
      "targetKind" -> Enc.str(v.targetKind.wire),
      "sourceId" -> Enc.str(v.sourceId),
      "targetId" -> Enc.str(v.targetId),
      "features" -> Enc.sortedMap(v.features)(Enc.dbl),
      "rulesFired" -> Enc.strings(v.rulesFired),
      "decision" -> Enc.str(v.decision.wire),
      "confidence" -> Enc.dbl(v.confidence),
      "reasonCodes" -> Enc.strings(v.reasonCodes),
      "policyVersion" -> Enc.str(v.policyVersion),
      "modelVersion" -> Enc.optional(v.modelVersion)(Enc.str),
      "promptVersion" -> Enc.optional(v.promptVersion)(Enc.str),
      "decidedAt" -> Enc.str(v.decidedAt),
      "runId" -> Enc.str(v.runId.value),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): MatchDecision = {
    val decisionId = r.id("decisionId", MatchDecisionId)
    val sourceKind = r.enumValue("sourceKind", NodeClass)
    val targetKind = r.enumValue("targetKind", NodeClass)
    val sourceId = r.string("sourceId")
    val targetId = r.string("targetId")
    val features = r.doubleMap("features")
    val rulesFired = r.stringVector("rulesFired")
    val decision = r.enumValue("decision", MatchOutcome)
    val confidence = r.double("confidence")
    val reasonCodes = r.stringVector("reasonCodes")
    val policyVersion = r.string("policyVersion")
    val modelVersion = r.optString("modelVersion")
    val promptVersion = r.optString("promptVersion")
    val decidedAt = r.string("decidedAt")
    val runId = r.id("runId", RunId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        decisionId,
        sourceKind,
        targetKind,
        sourceId,
        targetId,
        features,
        rulesFired,
        decision,
        confidence,
        reasonCodes,
        policyVersion,
        modelVersion,
        promptVersion,
        decidedAt,
        runId,
        provenance
      )
    )
  }
}

/** A node of the research graph. `nodeId` must be a valid ID of `nodeClass`. Properties are string
  * pairs written with sorted keys.
  */
sealed abstract case class GraphNode(
    nodeId: String,
    nodeClass: NodeClass,
    displayName: Option[String],
    properties: Map[String, String],
    provenance: Provenance
) {
  def schemaVersion: String = GraphNode.schemaVersion
}

object GraphNode extends WireCodec[GraphNode] {
  val typeName = "GraphNode"
  val schemaVersion = "graph-node-v1"

  def create(
      nodeId: String,
      nodeClass: NodeClass,
      displayName: Option[String],
      properties: Map[String, String],
      provenance: Provenance
  ): Either[Vector[ValidationError], GraphNode] =
    Validated.build[GraphNode](
      new GraphNode(nodeId, nodeClass, displayName, properties, provenance) {}
    )(validate)

  def validate(v: GraphNode): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.nodeClass == null, "nodeClass", "must not be null")
    e.when(v.nodeId == null, "nodeId", "must not be null")
    e.optText("displayName", v.displayName)
    e.when(v.properties == null, "properties", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      IdGrammar
        .nodeIdProblem(v.nodeClass, v.nodeId)
        .foreach(m => e.add("nodeId", "is not a valid " + v.nodeClass.wire + " ID: " + m))
      v.properties.foreach { case (k, value) =>
        e.token("properties." + k, k)
        e.text("properties." + k, value)
      }
    }
    e.result
  }

  protected def encodeFields(v: GraphNode): Vector[(String, WireValue)] =
    Vector(
      "nodeId" -> Enc.str(v.nodeId),
      "nodeClass" -> Enc.str(v.nodeClass.wire),
      "displayName" -> Enc.optional(v.displayName)(Enc.str),
      "properties" -> Enc.sortedMap(v.properties)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): GraphNode = {
    val nodeId = r.string("nodeId")
    val nodeClass = r.enumValue("nodeClass", NodeClass)
    val displayName = r.optString("displayName")
    val properties = r.stringMap("properties")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(nodeId, nodeClass, displayName, properties, provenance))
  }
}

/** A typed edge of the research graph.
  *
  * Endpoints are valid node IDs and differ. For an undirected class (COAUTHORED_WITH) `fromId <
  * toId` strictly under UnsignedUtf8, so a reversed or self edge is rejected. `edgeId` must equal
  * `StableIds.graphEdgeId(edgeClass, fromId, toId, policyVersion, sourceEvidence)`.
  *
  * `sourceEvidence` is the coauthor edge ID for COAUTHORED_WITH (which embeds the window) and a
  * `sev1:` digest of the sorted source record IDs for every other class. A COAUTHORED_WITH edge
  * must join two researchers and carry the properties `jointPublicationCount` (at least 1),
  * `firstCollaborationYear`, `lastCollaborationYear`, `windowStartYear`, `windowEndYear` (as
  * decimal text, with `windowStartYear <= first <= last <= windowEndYear`), and
  * `supportingWorksPointer`.
  */
sealed abstract case class GraphEdge(
    edgeId: GraphEdgeId,
    fromId: String,
    edgeClass: EdgeClass,
    toId: String,
    policyVersion: String,
    sourceEvidence: String,
    properties: Map[String, String],
    provenance: Provenance
) {
  def schemaVersion: String = GraphEdge.schemaVersion
}

object GraphEdge extends WireCodec[GraphEdge] {
  val typeName = "GraphEdge"
  val schemaVersion = "graph-edge-v1"

  val CoauthorRequiredProperties: Vector[String] = Vector(
    "jointPublicationCount",
    "firstCollaborationYear",
    "lastCollaborationYear",
    "windowStartYear",
    "windowEndYear",
    "supportingWorksPointer"
  )

  def create(
      edgeId: GraphEdgeId,
      fromId: String,
      edgeClass: EdgeClass,
      toId: String,
      policyVersion: String,
      sourceEvidence: String,
      properties: Map[String, String],
      provenance: Provenance
  ): Either[Vector[ValidationError], GraphEdge] =
    Validated.build[GraphEdge](
      new GraphEdge(
        edgeId,
        fromId,
        edgeClass,
        toId,
        policyVersion,
        sourceEvidence,
        properties,
        provenance
      ) {}
    )(validate)

  // A canonical non-negative decimal: no sign, no leading zero, no spaces.
  private def decimal(s: String): Option[Long] =
    if (
      s.nonEmpty && s.length <= 16 && s
        .forall(c => c >= '0' && c <= '9') && (s == "0" || s.charAt(0) != '0')
    ) Some(s.toLong)
    else None

  private def validateCoauthorProperties(e: Errors, props: Map[String, String]): Unit = {
    CoauthorRequiredProperties.foreach { k =>
      e.when(!props.contains(k), "properties." + k, "is required on a COAUTHORED_WITH edge")
    }
    if (CoauthorRequiredProperties.forall(props.contains)) {
      def num(k: String): Option[Long] = {
        val parsed = decimal(props(k))
        if (parsed.isEmpty)
          e.add(
            "properties." + k,
            "must be a non-negative decimal integer without leading zeros, got " + props(k)
          )
        parsed
      }
      val count = num("jointPublicationCount")
      val first = num("firstCollaborationYear")
      val last = num("lastCollaborationYear")
      val start = num("windowStartYear")
      val end = num("windowEndYear")
      count.foreach { c =>
        e.when(
          c < 1L || c > Limits.MaxCount,
          "properties.jointPublicationCount",
          "must be between 1 and " + Limits.MaxCount
        )
      }
      for (f <- first; l <- last; s <- start; n <- end) {
        e.when(
          s < Limits.MinYear || n > Limits.MaxYear,
          "properties.windowStartYear",
          "years must be between " + Limits.MinYear + " and " + Limits.MaxYear
        )
        e.when(
          !(s <= f && f <= l && l <= n),
          "properties.firstCollaborationYear",
          "must satisfy windowStartYear <= first <= last <= windowEndYear"
        )
      }
    }
  }

  def validate(v: GraphEdge): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.edgeClass == null, "edgeClass", "must not be null")
    e.when(v.fromId == null, "fromId", "must not be null")
    e.when(v.toId == null, "toId", "must not be null")
    e.versionLabel("policyVersion", v.policyVersion)
    e.token("sourceEvidence", v.sourceEvidence)
    e.when(v.properties == null, "properties", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      v.properties.foreach { case (k, value) =>
        e.token("properties." + k, k)
        e.text("properties." + k, value)
      }
      val coauthor = v.edgeClass == EdgeClass.CoauthoredWith
      if (coauthor) {
        ResearcherId.parse(v.fromId).left.foreach(errs => e.addAll("fromId", errs))
        ResearcherId.parse(v.toId).left.foreach(errs => e.addAll("toId", errs))
        CoauthorEdgeId
          .parse(v.sourceEvidence)
          .left
          .foreach(errs => e.addAll("sourceEvidence", errs))
        validateCoauthorProperties(e, v.properties)
      } else {
        IdGrammar.anyNodeIdProblem(v.fromId).foreach(m => e.add("fromId", m))
        IdGrammar.anyNodeIdProblem(v.toId).foreach(m => e.add("toId", m))
        e.when(
          !IdGrammar.isHashed("sev1", v.sourceEvidence),
          "sourceEvidence",
          "must be sev1:<32 lowercase hex>, the digest of the source record IDs"
        )
      }
    }
    if (e.result.isEmpty) {
      StableIds.graphEdgeId(
        v.edgeClass,
        v.fromId,
        v.toId,
        v.policyVersion,
        v.sourceEvidence
      ) match {
        case Right(expected) =>
          e.when(
            expected != v.edgeId,
            "edgeId",
            "does not match ge1:H(edgeClass, fromId, toId, policyVersion, sourceEvidence); expected " + expected.value
          )
        case Left(errors) => errors.foreach(x => e.add(x.path, x.message))
      }
    }
    e.result
  }

  protected def encodeFields(v: GraphEdge): Vector[(String, WireValue)] =
    Vector(
      "edgeId" -> Enc.str(v.edgeId.value),
      "fromId" -> Enc.str(v.fromId),
      "edgeClass" -> Enc.str(v.edgeClass.wire),
      "toId" -> Enc.str(v.toId),
      "policyVersion" -> Enc.str(v.policyVersion),
      "sourceEvidence" -> Enc.str(v.sourceEvidence),
      "properties" -> Enc.sortedMap(v.properties)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): GraphEdge = {
    val edgeId = r.id("edgeId", GraphEdgeId)
    val fromId = r.string("fromId")
    val edgeClass = r.enumValue("edgeClass", EdgeClass)
    val toId = r.string("toId")
    val policyVersion = r.string("policyVersion")
    val sourceEvidence = r.string("sourceEvidence")
    val properties = r.stringMap("properties")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(edgeId, fromId, edgeClass, toId, policyVersion, sourceEvidence, properties, provenance)
    )
  }
}
