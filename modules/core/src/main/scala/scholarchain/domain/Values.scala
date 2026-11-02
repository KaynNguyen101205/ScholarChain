package scholarchain.domain

// Small validated value types nested inside records. They carry no schema version of their own: the
// record that contains one versions it. Each is built only through `create`, which validates, and
// the JSON decoder calls the same `create`.

/** Points at one record of one source snapshot: the unit of provenance. */
sealed abstract case class SourceRef(sourceType: SourceType, snapshot: String, recordId: String)

object SourceRef extends ValueCodec[SourceRef] {
  val typeName = "SourceRef"

  def create(
      sourceType: SourceType,
      snapshot: String,
      recordId: String
  ): Either[Vector[ValidationError], SourceRef] =
    Validated.build[SourceRef](new SourceRef(sourceType, snapshot, recordId) {})(validate)

  def validate(v: SourceRef): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.sourceType == null, "sourceType", "must not be null")
    e.token("snapshot", v.snapshot)
    e.token("recordId", v.recordId)
    e.result
  }

  protected def encodeFields(v: SourceRef): Vector[(String, WireValue)] =
    Vector(
      "sourceType" -> Enc.str(v.sourceType.wire),
      "snapshot" -> Enc.str(v.snapshot),
      "recordId" -> Enc.str(v.recordId)
    )

  protected def decodeFields(r: ObjReader): SourceRef = {
    val sourceType = r.enumValue("sourceType", SourceType)
    val snapshot = r.string("snapshot")
    val recordId = r.string("recordId")
    r.finish()
    built(r)(create(sourceType, snapshot, recordId))
  }
}

/** An inclusive range of calendar years, `startYear <= endYear`. */
sealed abstract case class TimeWindow(startYear: Int, endYear: Int)

object TimeWindow extends ValueCodec[TimeWindow] {
  val typeName = "TimeWindow"

  def create(startYear: Int, endYear: Int): Either[Vector[ValidationError], TimeWindow] =
    Validated.build[TimeWindow](new TimeWindow(startYear, endYear) {})(validate)

  /** The same rules for a window stored as two flat fields in another record. */
  def check(e: Errors, startPath: String, endPath: String, startYear: Int, endYear: Int): Unit = {
    e.year(startPath, startYear)
    e.year(endPath, endYear)
    e.when(
      startYear > endYear,
      endPath,
      "endYear must not be before startYear (" + startYear + " > " + endYear + ")"
    )
  }

  def validate(v: TimeWindow): Vector[ValidationError] = {
    val e = new Errors
    check(e, "startYear", "endYear", v.startYear, v.endYear)
    e.result
  }

  protected def encodeFields(v: TimeWindow): Vector[(String, WireValue)] =
    Vector("startYear" -> Enc.int(v.startYear), "endYear" -> Enc.int(v.endYear))

  protected def decodeFields(r: ObjReader): TimeWindow = {
    val start = r.int("startYear")
    val end = r.int("endYear")
    r.finish()
    built(r)(create(start, end))
  }
}

/** An identifier in another system's namespace, as asserted by a source. Only the ORCID grammar is
  * validated: it is the one external grammar documented for this project. Every other namespace is
  * accepted as an opaque token, and none of them can become a canonical researcher ID.
  */
sealed abstract case class ExternalId(namespace: String, value: String)

object ExternalId extends ValueCodec[ExternalId] {
  val typeName = "ExternalId"

  val OrcidNamespace = "orcid"
  val OpenAlexNamespace = "openalex"

  /** Precedence among external IDs that could name a canonical researcher: ORCID first, then
    * OpenAlex. A human is asked to confirm this order. OpenAlex is listed so the rule is stated,
    * but it is never selected while its author-ID grammar is undocumented.
    */
  val canonicalPrecedence: Vector[String] = Vector(OrcidNamespace, OpenAlexNamespace)

  def create(namespace: String, value: String): Either[Vector[ValidationError], ExternalId] =
    Validated.build[ExternalId](new ExternalId(namespace, value) {})(validate)

  def orcid(bareOrcid: String): Either[Vector[ValidationError], ExternalId] =
    create(OrcidNamespace, bareOrcid)

  def validate(v: ExternalId): Vector[ValidationError] = {
    val e = new Errors
    if (v.namespace == null) e.add("namespace", "must not be null")
    else if (!IdGrammar.isNamespace(v.namespace))
      e.add("namespace", "must be lowercase letters, digits, '_' or '-', starting with a letter")
    else if (IdGrammar.ReservedPrefixes.contains(v.namespace))
      e.add("namespace", "'" + v.namespace + "' is reserved for hashed IDs")
    if (v.value == null) e.add("value", "must not be null")
    else if (v.namespace == OrcidNamespace)
      Orcid.problem(v.value).foreach(m => e.add("value", "ORCID iD " + m))
    else e.token("value", v.value)
    e.result
  }

  protected def encodeFields(v: ExternalId): Vector[(String, WireValue)] =
    Vector("namespace" -> Enc.str(v.namespace), "value" -> Enc.str(v.value))

  protected def decodeFields(r: ObjReader): ExternalId = {
    val namespace = r.string("namespace")
    val value = r.string("value")
    r.finish()
    built(r)(create(namespace, value))
  }
}

/** A key that a source assigned to one author: the source and that source's own author identifier.
  *
  * This is the only input of the `scr1` researcher ID. There is deliberately no way to build one
  * from a display name: the factory takes a SourceType and a token, a token cannot contain a space
  * (so "Ada Lovelace" is rejected), and `StableIds.researcherIdFromAnchor` accepts nothing else. A
  * source that identifies authors only by name has no anchor key, and its mentions stay unresolved
  * until a MatchDecision with a policy version accepts them.
  *
  * An anchor is a SOURCE ANCHOR, not an identity: a well-formed key proves that the source asserted
  * it, not that the author exists or is one person. For `SourceType.OpenAlex` the author-specific
  * rules of [[OpenAlexAuthorId]] apply: the bare `A<digits>` token with no fixed length, the URL
  * form normalized by `create` to the bare token, and the unresolved or non-person markers (empty,
  * `null`, `deleted`) rejected with an explicit problem, so `create` returns a Left and no
  * `researcherIdFromAnchor` input exists for them. Other sources are unchanged: a plain token.
  */
sealed abstract case class AnchorKey(source: SourceType, sourceAuthorId: String)

object AnchorKey extends ValueCodec[AnchorKey] {
  val typeName = "AnchorKey"

  /** Builds an anchor. For an OpenAlex source the author ID is normalized first (the URL form
    * becomes the bare token) and an unresolved or non-person marker is a Left.
    */
  def create(
      source: SourceType,
      sourceAuthorId: String
  ): Either[Vector[ValidationError], AnchorKey] =
    if (source == SourceType.OpenAlex)
      OpenAlexAuthorId.normalize(sourceAuthorId) match {
        case Right(bare)  => construct(source, bare)
        case Left(errors) => Left(errors)
      }
    else construct(source, sourceAuthorId)

  // No normalization: decoding uses this, so a wire value that is not already in stored form is
  // rejected instead of being silently rewritten.
  private def construct(
      source: SourceType,
      sourceAuthorId: String
  ): Either[Vector[ValidationError], AnchorKey] =
    Validated.build[AnchorKey](new AnchorKey(source, sourceAuthorId) {})(validate)

  def validate(v: AnchorKey): Vector[ValidationError] = {
    val e = new Errors
    if (v.source == null) e.add("source", "must not be null")
    else
      e.when(
        v.source.namespace.isEmpty,
        "source",
        "an anchor key needs a dataset source, not " + v.source.wire
      )
    if (v.source == SourceType.OpenAlex)
      OpenAlexAuthorId.problem(v.sourceAuthorId).foreach(m => e.add("sourceAuthorId", m))
    else e.token("sourceAuthorId", v.sourceAuthorId)
    e.result
  }

  protected def encodeFields(v: AnchorKey): Vector[(String, WireValue)] =
    Vector("source" -> Enc.str(v.source.wire), "sourceAuthorId" -> Enc.str(v.sourceAuthorId))

  protected def decodeFields(r: ObjReader): AnchorKey = {
    val source = r.enumValue("source", SourceType)
    val id = r.string("sourceAuthorId")
    r.finish()
    built(r)(construct(source, id))
  }
}
