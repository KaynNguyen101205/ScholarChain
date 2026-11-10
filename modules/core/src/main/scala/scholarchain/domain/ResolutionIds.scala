package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The stable IDs and digests of policy `researcher-resolution-v1` (DRAFT). Every function is
// deterministic and timestamp independent: no RunId, clock, locale or default charset enters any
// preimage. Framing is IdHash scheme `v1` (IdHash.scala). Shared source for core and core212.

/** The three subject kinds of `match-decision-v2`, written as these exact ASCII wire tokens, which
  * are also the kind field of the `md2` preimage (policy section 3.1; record 239 D-1).
  */
sealed abstract class DecisionSubjectKind(val wire: String) extends WireEnum

object DecisionSubjectKind extends WireEnumCompanion[DecisionSubjectKind]("DecisionSubjectKind") {
  case object MentionMention extends DecisionSubjectKind("MENTION_MENTION")
  case object WorkWork extends DecisionSubjectKind("WORK_WORK")
  case object MentionResearcher extends DecisionSubjectKind("MENTION_RESEARCHER")

  val values: Vector[DecisionSubjectKind] = Vector(MentionMention, WorkWork, MentionResearcher)

  /** MENTION_MENTION and WORK_WORK: the input pair kinds. */
  def isPairKind(kind: DecisionSubjectKind): Boolean = kind == MentionMention || kind == WorkWork
}

/** The match path of a pair decision (policy section 9 #6). */
sealed abstract class MatchPath(val wire: String) extends WireEnum

object MatchPath extends WireEnumCompanion[MatchPath]("MatchPath") {
  case object ExactId extends MatchPath("EXACT_ID")
  case object DeterministicBibliographic extends MatchPath("DETERMINISTIC_BIBLIOGRAPHIC")
  case object Probabilistic extends MatchPath("PROBABILISTIC")
  case object LlmAdjudicated extends MatchPath("LLM_ADJUDICATED")

  val values: Vector[MatchPath] =
    Vector(ExactId, DeterministicBibliographic, Probabilistic, LlmAdjudicated)
}

object ResolutionIds {

  private val SchemeVersion = "v1"

  /** Tag of `md2` (policy section 9 #3). */
  val MatchDecisionV2Tag: String = "scholarchain.match-decision-v2"

  /** Tag of `rqi1` (policy section 4.4). */
  val ReviewItemTag: String = "scholarchain.review-queue-item"

  /** Tag of the OC-5 `inputDigest` of a derived MENTION_RESEARCHER decision (policy section 6.3).
    */
  val MappingInputTag: String = "scholarchain.researcher-mapping-input"

  private def wellFormed(e: Errors, path: String, value: String): Unit =
    if (value == null) e.add(path, "must not be null")
    else if (!Text.isWellFormed(value)) e.add(path, "contains an unpaired surrogate")

  private def checked[A](e: Errors)(make: => A): Either[Vector[ValidationError], A] = {
    val errors = e.result
    if (errors.nonEmpty) Left(errors) else Right(make)
  }

  /** `md2:H(kind, leftId, rightId, dblpSnapshot, openalexSnapshot, decisionPolicyVersion,
    * inputDigest)`: `IdHash.id("md2", "scholarchain.match-decision-v2", "v1", fields)` with the
    * fields in exactly that order, the endpoints in their stored order, and no RunId, timestamp or
    * other member. This function hashes what it is given; the record grammar is the codec's. Left
    * only for a null or ill-formed argument.
    */
  def matchDecisionV2Id(
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      dblpSnapshot: String,
      openalexSnapshot: String,
      decisionPolicyVersion: String,
      inputDigest: String
  ): Either[Vector[ValidationError], MatchDecisionV2Id] = {
    val e = new Errors
    e.when(kind == null, "subjectKind", "must not be null")
    wellFormed(e, "leftId", leftId)
    wellFormed(e, "rightId", rightId)
    wellFormed(e, "dblpSnapshot", dblpSnapshot)
    wellFormed(e, "openalexSnapshot", openalexSnapshot)
    wellFormed(e, "decisionPolicyVersion", decisionPolicyVersion)
    wellFormed(e, "inputDigest", inputDigest)
    checked(e)(()).flatMap { _ =>
      MatchDecisionV2Id.parse(
        IdHash.id(
          "md2",
          MatchDecisionV2Tag,
          SchemeVersion,
          Vector(
            kind.wire,
            leftId,
            rightId,
            dblpSnapshot,
            openalexSnapshot,
            decisionPolicyVersion,
            inputDigest
          )
        )
      )
    }
  }

  /** `componentDigest` (policy section 7.5): SHA-256, as 64 lowercase hex characters, of the
    * distinct member mention IDs sorted under UnsignedUtf8, each written as its UTF-8 bytes and one
    * LF byte. A MentionId holds no LF, so the framing is unambiguous. Total.
    */
  def componentDigest(memberMentionIds: Vector[MentionId]): String = {
    val sorted = UnsignedUtf8.sorted(memberMentionIds.map(_.value).distinct)
    val out = new java.io.ByteArrayOutputStream()
    sorted.foreach { id =>
      val bytes = Utf8.encode(id)
      out.write(bytes, 0, bytes.length)
      out.write(0x0a)
    }
    IdHash.hex(IdHash.sha256(out.toByteArray))
  }

  /** The preimage of the OC-5 `inputDigest` of a derived decision (policy section 6.3): tag
    * `scholarchain.researcher-mapping-input`, scheme `v1`, and the fields (1) `componentDigest`;
    * (2) the decimal count of cited decision IDs, then those IDs, distinct and sorted under
    * UnsignedUtf8; (3) the `rulesFired` tokens in their given order; (4) the decimal count of
    * anchor observation IDs, then those IDs, distinct and sorted; (5) `anchorGroupId`, or the
    * zero-length field when it is null; (6) the researcher ID.
    */
  def mappingInputPreimage(
      componentDigest: String,
      citedDecisionIds: Vector[MatchDecisionV2Id],
      rulesFired: Vector[String],
      anchorObservationIds: Vector[ExactObservationId],
      anchorGroupId: Option[ExactGroupId],
      researcherId: ResearcherId
  ): Either[Vector[ValidationError], Array[Byte]] = {
    val e = new Errors
    e.when(!ResolutionLex.isHex64(componentDigest), "componentDigest", "must be 64 lowercase hex")
    e.when(citedDecisionIds == null || citedDecisionIds.contains(null), "citedDecisionIds", "null")
    e.tokens("rulesFired", rulesFired)
    e.when(
      anchorObservationIds == null || anchorObservationIds.contains(null),
      "anchorObservationIds",
      "null"
    )
    e.when(anchorGroupId == null || anchorGroupId.contains(null), "anchorGroupId", "null")
    e.when(researcherId == null, "researcherId", "must not be null")
    checked(e) {
      val cited = UnsignedUtf8.sorted(citedDecisionIds.map(_.value).distinct)
      val observations = UnsignedUtf8.sorted(anchorObservationIds.map(_.value).distinct)
      val fields =
        Vector(componentDigest, cited.size.toString) ++ cited ++ rulesFired ++
          Vector(observations.size.toString) ++ observations ++
          Vector(anchorGroupId.map(_.value).getOrElse(""), researcherId.value)
      IdHash.preimage(MappingInputTag, SchemeVersion, fields)
    }
  }

  /** The OC-5 `inputDigest`: the full SHA-256 of `mappingInputPreimage`, as 64 lowercase hex. */
  def mappingInputDigest(
      componentDigest: String,
      citedDecisionIds: Vector[MatchDecisionV2Id],
      rulesFired: Vector[String],
      anchorObservationIds: Vector[ExactObservationId],
      anchorGroupId: Option[ExactGroupId],
      researcherId: ResearcherId
  ): Either[Vector[ValidationError], String] =
    mappingInputPreimage(
      componentDigest,
      citedDecisionIds,
      rulesFired,
      anchorObservationIds,
      anchorGroupId,
      researcherId
    ).map(bytes => IdHash.hex(IdHash.sha256(bytes)))

  /** The fields of a review item's key (policy section 4.4): COMPONENT_BLOCKED `[kind,
    * componentDigest]`; ORCID_SPLIT_ACROSS_RESEARCHERS `[kind, n, researcher IDs sorted]`.
    */
  def reviewItemFields(kind: ReviewItemKind, key: Vector[String]): Vector[String] =
    kind match {
      case ReviewItemKind.ComponentBlocked            => Vector(kind.wire) ++ key
      case ReviewItemKind.OrcidSplitAcrossResearchers =>
        Vector(kind.wire, key.size.toString) ++ key
    }

  /** `rqi1` of a COMPONENT_BLOCKED item: `IdHash.id("rqi1", "scholarchain.review-queue-item", "v1",
    * [COMPONENT_BLOCKED, componentDigest])`. Left unless the digest is 64 lowercase hex.
    */
  def reviewItemIdComponentBlocked(
      componentDigest: String
  ): Either[Vector[ValidationError], ReviewQueueItemId] = {
    val e = new Errors
    e.when(!ResolutionLex.isHex64(componentDigest), "componentDigest", "must be 64 lowercase hex")
    checked(e)(()).flatMap { _ =>
      ReviewQueueItemId.parse(
        IdHash.id(
          "rqi1",
          ReviewItemTag,
          SchemeVersion,
          reviewItemFields(ReviewItemKind.ComponentBlocked, Vector(componentDigest))
        )
      )
    }
  }

  /** `rqi1` of an ORCID_SPLIT_ACROSS_RESEARCHERS item: fields `[kind, n, r1, ..., rn]` with the
    * researcher IDs distinct and sorted under UnsignedUtf8 and n their decimal count. Left unless
    * there are two or more distinct IDs.
    */
  def reviewItemIdOrcidSplit(
      researcherIds: Vector[ResearcherId]
  ): Either[Vector[ValidationError], ReviewQueueItemId] = {
    val e = new Errors
    e.when(researcherIds == null || researcherIds.contains(null), "researcherIds", "null")
    if (e.result.isEmpty)
      e.when(
        researcherIds.map(_.value).distinct.size < 2,
        "researcherIds",
        "needs at least two distinct researcher IDs"
      )
    checked(e)(()).flatMap { _ =>
      val sorted = UnsignedUtf8.sorted(researcherIds.map(_.value).distinct)
      ReviewQueueItemId.parse(
        IdHash.id(
          "rqi1",
          ReviewItemTag,
          SchemeVersion,
          reviewItemFields(ReviewItemKind.OrcidSplitAcrossResearchers, sorted)
        )
      )
    }
  }
}
