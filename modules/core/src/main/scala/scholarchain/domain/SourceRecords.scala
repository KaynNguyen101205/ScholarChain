package scholarchain.domain

import java.util.Locale

// Records produced while parsing sources: Provenance, AuthorMention, WorkRecord, and the identity,
// authorship, team, and pair records that follow them.
//
// Conventions for every record in this package (see also Wire.scala):
//  - `schemaVersion` is written first and checked first. It is the constant `<record>-v1`.
//  - Every record except Provenance carries a required `provenance: Provenance`.
//  - There are no default values. An absent Option is written as null with the key present.
//  - A record is built only through `create`, which validates and returns an Either. The JSON
//    decoder calls the same `create`, so a decoded value passes the same validator.

/** Where a record or claim came from. A non-recursive leaf: it contains no other record.
  *
  * Rules: `producer` names the stage that wrote the record; at least one source reference or a
  * `sourcesPointer` (for an aggregate that has too many sources to list) is present; `runId` is the
  * run that produced it; and at least one of `policyVersion`, `modelVersion`, `promptVersion` is
  * present, so no transformation is unversioned. `textHash`, when present, is `sha256:<64 hex>`.
  */
sealed abstract case class Provenance(
    producer: String,
    sources: Vector[SourceRef],
    sourcesPointer: Option[String],
    runId: RunId,
    policyVersion: Option[String],
    modelVersion: Option[String],
    promptVersion: Option[String],
    textHash: Option[String]
) {
  def schemaVersion: String = Provenance.schemaVersion
}

object Provenance extends WireCodec[Provenance] {
  val typeName = "Provenance"
  val schemaVersion = "provenance-v1"

  def create(
      producer: String,
      sources: Vector[SourceRef],
      sourcesPointer: Option[String],
      runId: RunId,
      policyVersion: Option[String],
      modelVersion: Option[String],
      promptVersion: Option[String],
      textHash: Option[String]
  ): Either[Vector[ValidationError], Provenance] =
    Validated.build[Provenance](
      new Provenance(
        producer,
        sources,
        sourcesPointer,
        runId,
        policyVersion,
        modelVersion,
        promptVersion,
        textHash
      ) {}
    )(validate)

  def validate(v: Provenance): Vector[ValidationError] = {
    val e = new Errors
    e.token("producer", v.producer)
    e.when(v.sources == null, "sources", "must not be null")
    e.optToken("sourcesPointer", v.sourcesPointer)
    if (v.sources != null && v.sourcesPointer != null)
      e.when(
        v.sources.isEmpty && v.sourcesPointer.isEmpty,
        "sources",
        "needs at least one source reference or a sourcesPointer"
      )
    e.distinct("sources", v.sources)
    e.when(v.runId == null, "runId", "must not be null")
    e.optVersionLabel("policyVersion", v.policyVersion)
    e.optVersionLabel("modelVersion", v.modelVersion)
    e.optVersionLabel("promptVersion", v.promptVersion)
    if (v.policyVersion != null && v.modelVersion != null && v.promptVersion != null)
      e.when(
        v.policyVersion.isEmpty && v.modelVersion.isEmpty && v.promptVersion.isEmpty,
        "policyVersion",
        "needs at least one of policyVersion, modelVersion, promptVersion"
      )
    e.optTextHash("textHash", v.textHash)
    e.result
  }

  protected def encodeFields(v: Provenance): Vector[(String, WireValue)] =
    Vector(
      "producer" -> Enc.str(v.producer),
      "sources" -> Enc.array(v.sources)(s => SourceRef.toWire(s)),
      "sourcesPointer" -> Enc.optional(v.sourcesPointer)(Enc.str),
      "runId" -> Enc.str(v.runId.value),
      "policyVersion" -> Enc.optional(v.policyVersion)(Enc.str),
      "modelVersion" -> Enc.optional(v.modelVersion)(Enc.str),
      "promptVersion" -> Enc.optional(v.promptVersion)(Enc.str),
      "textHash" -> Enc.optional(v.textHash)(Enc.str)
    )

  protected def decodeFields(r: ObjReader): Provenance = {
    val producer = r.string("producer")
    val sources = r.recordVector("sources", SourceRef)
    val sourcesPointer = r.optString("sourcesPointer")
    val runId = r.id("runId", RunId)
    val policyVersion = r.optString("policyVersion")
    val modelVersion = r.optString("modelVersion")
    val promptVersion = r.optString("promptVersion")
    val textHash = r.optString("textHash")
    r.finish()
    built(r)(
      create(
        producer,
        sources,
        sourcesPointer,
        runId,
        policyVersion,
        modelVersion,
        promptVersion,
        textHash
      )
    )
  }
}

/** One author name as it appeared on one work. It is a mention, not a person: it holds no
  * researcher ID, and resolution to a researcher is a separate AuthorshipRecord and MatchDecision.
  *
  * `rawName` is the exact source text. `normalizedName` may serve as a blocking input, but nothing
  * in this contract turns a name into an identity. `sourceAuthorIds` are asserted by the source and
  * are not validated. `mentionId` must equal `StableIds.mentionId(workId, position, rawName)`.
  */
sealed abstract case class AuthorMention(
    mentionId: MentionId,
    workId: WorkId,
    position: Int,
    rawName: String,
    normalizedName: String,
    homonymSuffix: Option[String],
    sourceAuthorIds: Vector[String],
    affiliationsRaw: Vector[String],
    provenance: Provenance
) {
  def schemaVersion: String = AuthorMention.schemaVersion
}

object AuthorMention extends WireCodec[AuthorMention] {
  val typeName = "AuthorMention"
  val schemaVersion = "author-mention-v1"

  def create(
      mentionId: MentionId,
      workId: WorkId,
      position: Int,
      rawName: String,
      normalizedName: String,
      homonymSuffix: Option[String],
      sourceAuthorIds: Vector[String],
      affiliationsRaw: Vector[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], AuthorMention] =
    Validated.build[AuthorMention](
      new AuthorMention(
        mentionId,
        workId,
        position,
        rawName,
        normalizedName,
        homonymSuffix,
        sourceAuthorIds,
        affiliationsRaw,
        provenance
      ) {}
    )(validate)

  def validate(v: AuthorMention): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.position < 0, "position", "must not be negative, got " + v.position)
    e.text("rawName", v.rawName)
    e.text("normalizedName", v.normalizedName)
    e.optText("homonymSuffix", v.homonymSuffix)
    e.tokens("sourceAuthorIds", v.sourceAuthorIds)
    e.distinct("sourceAuthorIds", v.sourceAuthorIds)
    e.texts("affiliationsRaw", v.affiliationsRaw)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      StableIds.mentionId(v.workId, v.position, v.rawName) match {
        case Right(expected) =>
          e.when(
            expected != v.mentionId,
            "mentionId",
            "does not match mnt1:H(workId, position, rawName); expected " + expected.value
          )
        case Left(errors) => e.addAll("mentionId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: AuthorMention): Vector[(String, WireValue)] =
    Vector(
      "mentionId" -> Enc.str(v.mentionId.value),
      "workId" -> Enc.str(v.workId.value),
      "position" -> Enc.int(v.position),
      "rawName" -> Enc.str(v.rawName),
      "normalizedName" -> Enc.str(v.normalizedName),
      "homonymSuffix" -> Enc.optional(v.homonymSuffix)(Enc.str),
      "sourceAuthorIds" -> Enc.strings(v.sourceAuthorIds),
      "affiliationsRaw" -> Enc.strings(v.affiliationsRaw),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): AuthorMention = {
    val mentionId = r.id("mentionId", MentionId)
    val workId = r.id("workId", WorkId)
    val position = r.int("position")
    val rawName = r.string("rawName")
    val normalizedName = r.string("normalizedName")
    val homonymSuffix = r.optString("homonymSuffix")
    val sourceAuthorIds = r.stringVector("sourceAuthorIds")
    val affiliationsRaw = r.stringVector("affiliationsRaw")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        mentionId,
        workId,
        position,
        rawName,
        normalizedName,
        homonymSuffix,
        sourceAuthorIds,
        affiliationsRaw,
        provenance
      )
    )
  }
}

/** A work as one source describes it. `workId` is the authoritative `<namespace>:<sourceRecordId>`,
  * or the `scw1:` fallback when the source record has no authoritative ID. Either way it must match
  * the formula applied to this record's own fields. Authors are mentions, in source order, with
  * `position` equal to the index. A work with no year stays valid: it is excluded from windowed
  * metrics by its consumers, not rejected here.
  */
sealed abstract case class WorkRecord(
    workId: WorkId,
    source: SourceType,
    sourceRecordId: String,
    title: String,
    normalizedTitle: String,
    year: Option[Int],
    venueId: Option[VenueId],
    doi: Option[String],
    arxivId: Option[String],
    recordType: Option[String],
    sourceUrls: Vector[String],
    authors: Vector[AuthorMention],
    abstractTextRef: Option[String],
    provenance: Provenance
) {
  def schemaVersion: String = WorkRecord.schemaVersion
}

object WorkRecord extends WireCodec[WorkRecord] {
  val typeName = "WorkRecord"
  val schemaVersion = "work-v1"

  def create(
      workId: WorkId,
      source: SourceType,
      sourceRecordId: String,
      title: String,
      normalizedTitle: String,
      year: Option[Int],
      venueId: Option[VenueId],
      doi: Option[String],
      arxivId: Option[String],
      recordType: Option[String],
      sourceUrls: Vector[String],
      authors: Vector[AuthorMention],
      abstractTextRef: Option[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], WorkRecord] =
    Validated.build[WorkRecord](
      new WorkRecord(
        workId,
        source,
        sourceRecordId,
        title,
        normalizedTitle,
        year,
        venueId,
        doi,
        arxivId,
        recordType,
        sourceUrls,
        authors,
        abstractTextRef,
        provenance
      ) {}
    )(validate)

  def validate(v: WorkRecord): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.source == null, "source", "must not be null")
    e.token("sourceRecordId", v.sourceRecordId)
    e.text("title", v.title)
    e.text("normalizedTitle", v.normalizedTitle)
    e.optYear("year", v.year)
    e.optToken("doi", v.doi)
    e.optToken("arxivId", v.arxivId)
    e.optText("recordType", v.recordType)
    e.tokens("sourceUrls", v.sourceUrls)
    e.distinct("sourceUrls", v.sourceUrls)
    e.optToken("abstractTextRef", v.abstractTextRef)
    e.when(v.authors == null, "authors", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      v.authors.zipWithIndex.foreach { case (a, i) =>
        e.when(
          a.workId != v.workId,
          "authors[" + i + "].workId",
          "must equal the work's workId " + v.workId.value
        )
        e.when(
          a.position != i,
          "authors[" + i + "].position",
          "must equal the author's index " + i + ", got " + a.position
        )
      }
      v.workId.value.indexOf(':') match {
        case i if i > 0 && v.workId.value.substring(0, i) == "scw1" =>
          StableIds.workIdFallback(
            v.source,
            v.normalizedTitle,
            v.year,
            v.authors.map(_.normalizedName)
          ) match {
            case Right(expected) =>
              e.when(
                expected != v.workId,
                "workId",
                "does not match scw1:H(source, normalizedTitle, year, authors); expected " + expected.value
              )
            case Left(errors) => e.addAll("workId", errors)
          }
        case _ =>
          StableIds.workId(v.source, v.sourceRecordId) match {
            case Right(expected) =>
              e.when(
                expected != v.workId,
                "workId",
                "must be <source namespace>:<sourceRecordId>; expected " + expected.value
              )
            case Left(errors) => e.addAll("workId", errors)
          }
      }
    }
    e.result
  }

  protected def encodeFields(v: WorkRecord): Vector[(String, WireValue)] =
    Vector(
      "workId" -> Enc.str(v.workId.value),
      "source" -> Enc.str(v.source.wire),
      "sourceRecordId" -> Enc.str(v.sourceRecordId),
      "title" -> Enc.str(v.title),
      "normalizedTitle" -> Enc.str(v.normalizedTitle),
      "year" -> Enc.optional(v.year)(Enc.int),
      "venueId" -> Enc.optional(v.venueId)(x => Enc.str(x.value)),
      "doi" -> Enc.optional(v.doi)(Enc.str),
      "arxivId" -> Enc.optional(v.arxivId)(Enc.str),
      "recordType" -> Enc.optional(v.recordType)(Enc.str),
      "sourceUrls" -> Enc.strings(v.sourceUrls),
      "authors" -> Enc.array(v.authors)(a => AuthorMention.toWire(a)),
      "abstractTextRef" -> Enc.optional(v.abstractTextRef)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): WorkRecord = {
    val workId = r.id("workId", WorkId)
    val source = r.enumValue("source", SourceType)
    val sourceRecordId = r.string("sourceRecordId")
    val title = r.string("title")
    val normalizedTitle = r.string("normalizedTitle")
    val year = r.optInt("year")
    val venueId = r.optId("venueId", VenueId)
    val doi = r.optString("doi")
    val arxivId = r.optString("arxivId")
    val recordType = r.optString("recordType")
    val sourceUrls = r.stringVector("sourceUrls")
    val authors = r.recordVector("authors", AuthorMention)
    val abstractTextRef = r.optString("abstractTextRef")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        workId,
        source,
        sourceRecordId,
        title,
        normalizedTitle,
        year,
        venueId,
        doi,
        arxivId,
        recordType,
        sourceUrls,
        authors,
        abstractTextRef,
        provenance
      )
    )
  }
}

/** A person ScholarChain recognizes, as opposed to a mention of a name.
  *
  * Identity rules: when `externalIds` holds an ORCID iD, `researcherId` is `orcid:<that iD>` and
  * the basis is EXTERNAL_IDENTIFIER (two different ORCID iDs are a conflict and are rejected).
  * Otherwise `researcherId` is `scr1:H(anchorKey)`, the basis is SOURCE_AUTHOR_KEY, and the anchor
  * key is recorded so the ID can be recomputed. An anchor key that equals a display name or a name
  * variant, once case, spaces, and punctuation are removed, is rejected: a name is never an
  * identity. `supersededIds` lists the IDs this researcher replaced, for example an `scr1:` ID
  * replaced when an ORCID iD was later validated. `identityConfidence` is the confidence of the
  * decision that formed the identity, and it is absent when the identity rests on an external
  * identifier alone.
  */
sealed abstract case class CanonicalResearcher(
    researcherId: ResearcherId,
    displayName: String,
    nameVariants: Vector[String],
    externalIds: Vector[ExternalId],
    identityBasis: IdentityBasis,
    anchorKey: Option[AnchorKey],
    identityConfidence: Option[Double],
    supersededIds: Vector[ResearcherId],
    provenance: Provenance
) {
  def schemaVersion: String = CanonicalResearcher.schemaVersion
}

object CanonicalResearcher extends WireCodec[CanonicalResearcher] {
  val typeName = "CanonicalResearcher"
  val schemaVersion = "researcher-v1"

  def create(
      researcherId: ResearcherId,
      displayName: String,
      nameVariants: Vector[String],
      externalIds: Vector[ExternalId],
      identityBasis: IdentityBasis,
      anchorKey: Option[AnchorKey],
      identityConfidence: Option[Double],
      supersededIds: Vector[ResearcherId],
      provenance: Provenance
  ): Either[Vector[ValidationError], CanonicalResearcher] =
    Validated.build[CanonicalResearcher](
      new CanonicalResearcher(
        researcherId,
        displayName,
        nameVariants,
        externalIds,
        identityBasis,
        anchorKey,
        identityConfidence,
        supersededIds,
        provenance
      ) {}
    )(validate)

  private def squash(s: String): String =
    s.toLowerCase(Locale.ROOT).filter(c => Character.isLetterOrDigit(c))

  def validate(v: CanonicalResearcher): Vector[ValidationError] = {
    val e = new Errors
    e.text("displayName", v.displayName)
    e.texts("nameVariants", v.nameVariants)
    e.distinct("nameVariants", v.nameVariants)
    e.when(v.externalIds == null, "externalIds", "must not be null")
    e.when(v.identityBasis == null, "identityBasis", "must not be null")
    e.when(v.anchorKey == null, "anchorKey", "must not be null")
    e.optConfidence("identityConfidence", v.identityConfidence)
    e.when(v.supersededIds == null, "supersededIds", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.distinct("externalIds", v.externalIds)
      e.distinct("supersededIds", v.supersededIds)
      e.when(
        v.supersededIds.contains(v.researcherId),
        "supersededIds",
        "must not contain the researcher's own ID"
      )
      val orcids = v.externalIds.filter(_.namespace == ExternalId.OrcidNamespace)
      if (orcids.size > 1)
        e.add(
          "externalIds",
          "conflicting ORCID iDs " + orcids
            .map(_.value)
            .mkString("[", ", ", "]") + "; the identity is not decided"
        )
      if (orcids.size == 1) {
        e.when(
          v.researcherId.value != "orcid:" + orcids.head.value,
          "researcherId",
          "must be orcid:" + orcids.head.value + " because that ORCID iD is listed"
        )
        e.when(
          v.identityBasis != IdentityBasis.ExternalIdentifier,
          "identityBasis",
          "must be EXTERNAL_IDENTIFIER when an ORCID iD names the researcher"
        )
        e.when(
          v.anchorKey.isDefined,
          "anchorKey",
          "must be null when an ORCID iD names the researcher"
        )
      } else if (orcids.isEmpty) {
        e.when(
          v.researcherId.value.startsWith("orcid:"),
          "researcherId",
          "an orcid: ID needs the matching ORCID iD in externalIds"
        )
        e.when(
          v.identityBasis != IdentityBasis.SourceAuthorKey,
          "identityBasis",
          "must be SOURCE_AUTHOR_KEY without an ORCID iD"
        )
        v.anchorKey match {
          case None => e.add("anchorKey", "is required when no ORCID iD names the researcher")
          case Some(anchor) =>
            val expected = StableIds.researcherIdFromAnchor(anchor)
            e.when(
              expected != v.researcherId,
              "researcherId",
              "does not match scr1:H(anchorKey); expected " + expected.value
            )
            val key = squash(anchor.sourceAuthorId)
            val names = (v.displayName +: v.nameVariants).map(squash)
            e.when(
              key.nonEmpty && names.contains(key),
              "anchorKey",
              "the anchor key equals a name; a name is never an identity"
            )
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: CanonicalResearcher): Vector[(String, WireValue)] =
    Vector(
      "researcherId" -> Enc.str(v.researcherId.value),
      "displayName" -> Enc.str(v.displayName),
      "nameVariants" -> Enc.strings(v.nameVariants),
      "externalIds" -> Enc.array(v.externalIds)(x => ExternalId.toWire(x)),
      "identityBasis" -> Enc.str(v.identityBasis.wire),
      "anchorKey" -> Enc.optional(v.anchorKey)(a => AnchorKey.toWire(a)),
      "identityConfidence" -> Enc.optional(v.identityConfidence)(Enc.dbl),
      "supersededIds" -> Enc.ids(v.supersededIds),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CanonicalResearcher = {
    val researcherId = r.id("researcherId", ResearcherId)
    val displayName = r.string("displayName")
    val nameVariants = r.stringVector("nameVariants")
    val externalIds = r.recordVector("externalIds", ExternalId)
    val identityBasis = r.enumValue("identityBasis", IdentityBasis)
    val anchorKey = r.optRecord("anchorKey", AnchorKey)
    val identityConfidence = r.optDouble("identityConfidence")
    val supersededIds = r.idVector("supersededIds", ResearcherId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        researcherId,
        displayName,
        nameVariants,
        externalIds,
        identityBasis,
        anchorKey,
        identityConfidence,
        supersededIds,
        provenance
      )
    )
  }
}

/** Links one mention to at most one researcher, with the outcome that justified it.
  *
  * `researcherId` is present exactly when `resolution` is ACCEPTED. A mention that is UNRESOLVED,
  * CONFLICT, or REJECTED keeps `researcherId` absent, so unresolved mentions are preserved rather
  * than dropped or merged. At the parsing stage `resolution` and `confidence` are both absent,
  * which means "not evaluated". `confidence` needs a `resolution`.
  */
sealed abstract case class AuthorshipRecord(
    workId: WorkId,
    mentionId: MentionId,
    position: Int,
    year: Option[Int],
    researcherId: Option[ResearcherId],
    resolution: Option[MatchOutcome],
    confidence: Option[Double],
    provenance: Provenance
) {
  def schemaVersion: String = AuthorshipRecord.schemaVersion
}

object AuthorshipRecord extends WireCodec[AuthorshipRecord] {
  val typeName = "AuthorshipRecord"
  val schemaVersion = "authorship-v1"

  def create(
      workId: WorkId,
      mentionId: MentionId,
      position: Int,
      year: Option[Int],
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      confidence: Option[Double],
      provenance: Provenance
  ): Either[Vector[ValidationError], AuthorshipRecord] =
    Validated.build[AuthorshipRecord](
      new AuthorshipRecord(
        workId,
        mentionId,
        position,
        year,
        researcherId,
        resolution,
        confidence,
        provenance
      ) {}
    )(validate)

  def validate(v: AuthorshipRecord): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.position < 0, "position", "must not be negative, got " + v.position)
    e.optYear("year", v.year)
    e.optConfidence("confidence", v.confidence)
    e.when(v.researcherId == null, "researcherId", "must not be null")
    e.when(v.resolution == null, "resolution", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      val accepted = v.resolution.contains(MatchOutcome.Accepted)
      e.when(
        accepted && v.researcherId.isEmpty,
        "researcherId",
        "is required when resolution is ACCEPTED"
      )
      e.when(
        !accepted && v.researcherId.isDefined,
        "researcherId",
        "must be null unless resolution is ACCEPTED"
      )
      e.when(v.confidence.isDefined && v.resolution.isEmpty, "confidence", "needs a resolution")
    }
    e.result
  }

  protected def encodeFields(v: AuthorshipRecord): Vector[(String, WireValue)] =
    Vector(
      "workId" -> Enc.str(v.workId.value),
      "mentionId" -> Enc.str(v.mentionId.value),
      "position" -> Enc.int(v.position),
      "year" -> Enc.optional(v.year)(Enc.int),
      "researcherId" -> Enc.optional(v.researcherId)(x => Enc.str(x.value)),
      "resolution" -> Enc.optional(v.resolution)(x => Enc.str(x.wire)),
      "confidence" -> Enc.optional(v.confidence)(Enc.dbl),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): AuthorshipRecord = {
    val workId = r.id("workId", WorkId)
    val mentionId = r.id("mentionId", MentionId)
    val position = r.int("position")
    val year = r.optInt("year")
    val researcherId = r.optId("researcherId", ResearcherId)
    val resolution = r.optEnumValue("resolution", MatchOutcome)
    val confidence = r.optDouble("confidence")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(workId, mentionId, position, year, researcherId, resolution, confidence, provenance)
    )
  }
}

/** The mentions of one work, in author order. `teamSize` equals the number of mentions, including
  * mentions that are unresolved, so a team does not shrink when identity is uncertain. Solo works
  * are emitted too. The size limit for oversize teams is configuration, never core.
  */
sealed abstract case class PublicationTeam(
    workId: WorkId,
    year: Option[Int],
    mentionIds: Vector[MentionId],
    teamSize: Int,
    provenance: Provenance
) {
  def schemaVersion: String = PublicationTeam.schemaVersion
}

object PublicationTeam extends WireCodec[PublicationTeam] {
  val typeName = "PublicationTeam"
  val schemaVersion = "publication-team-v1"

  def create(
      workId: WorkId,
      year: Option[Int],
      mentionIds: Vector[MentionId],
      teamSize: Int,
      provenance: Provenance
  ): Either[Vector[ValidationError], PublicationTeam] =
    Validated.build[PublicationTeam](
      new PublicationTeam(workId, year, mentionIds, teamSize, provenance) {}
    )(validate)

  def validate(v: PublicationTeam): Vector[ValidationError] = {
    val e = new Errors
    e.optYear("year", v.year)
    e.when(v.mentionIds == null, "mentionIds", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.distinct("mentionIds", v.mentionIds)
      e.when(
        v.teamSize != v.mentionIds.size,
        "teamSize",
        "must equal the number of mentions " + v.mentionIds.size + ", got " + v.teamSize
      )
    }
    e.result
  }

  protected def encodeFields(v: PublicationTeam): Vector[(String, WireValue)] =
    Vector(
      "workId" -> Enc.str(v.workId.value),
      "year" -> Enc.optional(v.year)(Enc.int),
      "mentionIds" -> Enc.ids(v.mentionIds),
      "teamSize" -> Enc.int(v.teamSize),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): PublicationTeam = {
    val workId = r.id("workId", WorkId)
    val year = r.optInt("year")
    val mentionIds = r.idVector("mentionIds", MentionId)
    val teamSize = r.int("teamSize")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(workId, year, mentionIds, teamSize, provenance))
  }
}

/** An unordered pair of mentions on one work, emitted before any resolution. It holds mention IDs
  * only, in canonical order `mentionIdA < mentionIdB` (strict, UnsignedUtf8). A self-pair and a
  * reversed pair are rejected. `positionA` and `positionB` are the mentions' author positions, and
  * they need not be ascending, because the ID order is canonical, not the author order.
  */
sealed abstract case class CoauthorPairCandidate(
    mentionIdA: MentionId,
    mentionIdB: MentionId,
    workId: WorkId,
    year: Option[Int],
    positionA: Int,
    positionB: Int,
    teamSize: Int,
    provenance: Provenance
) {
  def schemaVersion: String = CoauthorPairCandidate.schemaVersion
}

object CoauthorPairCandidate extends WireCodec[CoauthorPairCandidate] {
  val typeName = "CoauthorPairCandidate"
  val schemaVersion = "coauthor-pair-candidate-v1"

  def create(
      mentionIdA: MentionId,
      mentionIdB: MentionId,
      workId: WorkId,
      year: Option[Int],
      positionA: Int,
      positionB: Int,
      teamSize: Int,
      provenance: Provenance
  ): Either[Vector[ValidationError], CoauthorPairCandidate] =
    Validated.build[CoauthorPairCandidate](
      new CoauthorPairCandidate(
        mentionIdA,
        mentionIdB,
        workId,
        year,
        positionA,
        positionB,
        teamSize,
        provenance
      ) {}
    )(validate)

  def validate(v: CoauthorPairCandidate): Vector[ValidationError] = {
    val e = new Errors
    PairOrder.problem(v.mentionIdA.value, v.mentionIdB.value).foreach(m => e.add("mentionIdB", m))
    e.optYear("year", v.year)
    e.when(v.positionA < 0, "positionA", "must not be negative, got " + v.positionA)
    e.when(v.positionB < 0, "positionB", "must not be negative, got " + v.positionB)
    e.when(
      v.positionA == v.positionB,
      "positionB",
      "two mentions of one work cannot share a position"
    )
    e.when(v.teamSize < 2, "teamSize", "a pair needs a team of at least 2, got " + v.teamSize)
    e.when(
      v.positionA >= v.teamSize || v.positionB >= v.teamSize,
      "teamSize",
      "must exceed both positions"
    )
    e.when(v.provenance == null, "provenance", "is required")
    e.result
  }

  protected def encodeFields(v: CoauthorPairCandidate): Vector[(String, WireValue)] =
    Vector(
      "mentionIdA" -> Enc.str(v.mentionIdA.value),
      "mentionIdB" -> Enc.str(v.mentionIdB.value),
      "workId" -> Enc.str(v.workId.value),
      "year" -> Enc.optional(v.year)(Enc.int),
      "positionA" -> Enc.int(v.positionA),
      "positionB" -> Enc.int(v.positionB),
      "teamSize" -> Enc.int(v.teamSize),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CoauthorPairCandidate = {
    val a = r.id("mentionIdA", MentionId)
    val b = r.id("mentionIdB", MentionId)
    val workId = r.id("workId", WorkId)
    val year = r.optInt("year")
    val positionA = r.int("positionA")
    val positionB = r.int("positionB")
    val teamSize = r.int("teamSize")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(a, b, workId, year, positionA, positionB, teamSize, provenance))
  }
}
