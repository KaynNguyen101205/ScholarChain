package scholarchain.domain

import upickle.default.ReadWriter

// Phase 4K-B: the `orcid-work-claim-v1` source record (governing design `next-slice-4k/01` section
// 3.3 to 3.5, as amended by `04` A-3, A-4 and A-5, `06` C-1 and `07` D-1 and D-4; listing policy
// `phase-4i/11` D-9).
//
// ADDITIVE. No existing record, codec, enum, ID formula, registry or vector changes. The record is
// not part of DomainContracts, SourceAssertionContracts, ExactIdentifierContracts,
// CandidateContracts or GraphExportContracts. Its own registry is OrcidWorkClaimContracts.
//
// PROVIDER-STATED LISTING ONLY. One record says that one work summary appears in the public works
// list of one ORCID record, with what that summary states about itself. It is NOT an identity
// claim, NOT an authorship claim, NOT a match and NOT independent corroboration (D-9 rule 6): the
// holder's listing of a DOI says nothing about who wrote the work or which author position it is.
//
// The ORCID field names this contract relies on are DOCUMENTED, never observed: they come from the
// official ORCID v3.0 message schema as recorded in `phase-4i/06` section Q5. No real ORCID payload
// was used. The single place that depends on the OPEN external-id-type vocabulary (D3) is
// OrcidExternalIdVocabulary.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. Sealed abstract classes and case objects, no Scala 3 `enum`, no
// `Option.when`, `distinctBy` or `toIntOption`. Tables are pattern-match methods, so object
// initialization order cannot matter in either variant.

/** The DOI outcome of one work summary, from its work-summary-level external IDs of the DOI type
  * whose relationship is exactly `self` (D-9 rule 2). Let `V` be the number of DISTINCT values
  * after `source-identifier-normalization-v1`, and `M` the number of such entries whose value does
  * not normalize (or is absent). The status is a function of `(V, M)` only, by this precedence:
  *
  * | Condition        | Status      | `doi`                |
  * |:-----------------|:------------|:---------------------|
  * | `V >= 2`         | `CONFLICT`  | null; none is chosen |
  * | `M >= 1, V <= 1` | `MALFORMED` | null; none is chosen |
  * | `M == 0, V == 1` | `ONE`       | the one DOI          |
  * | `M == 0, V == 0` | `NONE`      | null                 |
  *
  * Normalized variants of one DOI are one distinct value, so they never make a CONFLICT. A
  * malformed `self` value next to a valid one is MALFORMED, not ONE: the malformed text may name a
  * different work, so choosing the valid one would be choosing among possibly conflicting `self`
  * values. A definite CONFLICT among valid values takes precedence over MALFORMED. Adding a member
  * needs a new schema version.
  */
sealed abstract class OrcidDoiStatus(val wire: String) extends WireEnum

object OrcidDoiStatus extends WireEnumCompanion[OrcidDoiStatus]("OrcidDoiStatus") {
  case object NoDoi extends OrcidDoiStatus("NONE")
  case object One extends OrcidDoiStatus("ONE")
  case object Conflict extends OrcidDoiStatus("CONFLICT")
  case object Malformed extends OrcidDoiStatus("MALFORMED")

  val values: Vector[OrcidDoiStatus] = Vector(NoDoi, One, Conflict, Malformed)

  /** The status for `distinct` normalized `self` DOIs and `malformed` non-normalizing ones. */
  def of(distinct: Int, malformed: Int): OrcidDoiStatus =
    if (distinct >= 2) Conflict
    else if (malformed >= 1) Malformed
    else if (distinct == 1) One
    else NoDoi

  implicit val rw: ReadWriter[OrcidDoiStatus] = readWriter
}

/** Who the provider states as the `source` of a work summary, by kind only (`04` A-5, the 4I OC-5
  * replacement). No value is kept: no client ID, no name, and never another person's iD.
  *
  *   - `CLIENT`: the source states a `source-client-id` (an application, not a person).
  *   - `HOLDER_OWN_ID`: the source states a `source-orcid` whose `path` is the holder's own iD.
  *   - `OTHER_ORCID_ID`: the source states a `source-orcid` whose `path` is a different,
  *     checksum-valid iD. In the tracked projection that iD is the sentinel
  *     [[OrcidRedaction.OtherIdSentinel]], which gives the same kind.
  *   - `ABSENT`: the source states neither identifier (the source element is absent, null, or has
  *     only a name).
  *
  * Adding a member needs a new schema version.
  */
sealed abstract class OrcidSourceKind(val wire: String) extends WireEnum

object OrcidSourceKind extends WireEnumCompanion[OrcidSourceKind]("OrcidSourceKind") {
  case object Client extends OrcidSourceKind("CLIENT")
  case object HolderOwnId extends OrcidSourceKind("HOLDER_OWN_ID")
  case object OtherOrcidId extends OrcidSourceKind("OTHER_ORCID_ID")
  case object Absent extends OrcidSourceKind("ABSENT")

  val values: Vector[OrcidSourceKind] = Vector(Client, HolderOwnId, OtherOrcidId, Absent)

  /** The kind of one party (source, or a stated assertion origin) of a work summary.
    *
    * @param clientIdPresent
    *   true when the provider states the client-ID branch (present and not null). Its value is
    *   never read.
    * @param orcidPath
    *   the `path` of the ORCID-iD branch when that branch is present and not null. It must be a
    *   bare, checksum-valid iD; any other text is a Left.
    * @param holder
    *   the holder's bare iD
    *
    * Both branches stated is a Left: the documented schema makes them a choice. Messages never
    * repeat an input.
    */
  def classify(
      clientIdPresent: Boolean,
      orcidPath: Option[String],
      holder: String
  ): Either[Vector[ValidationError], OrcidSourceKind] =
    if (orcidPath == null || holder == null)
      Left(Vector(ValidationError("$", "a required argument is null")))
    else
      orcidPath match {
        case Some(_) if clientIdPresent =>
          Left(Vector(ValidationError("$", "states both a client ID and an ORCID iD")))
        case Some(path) =>
          Orcid.problem(path) match {
            case Some(_) =>
              Left(Vector(ValidationError("$", "the stated ORCID iD path is not a bare valid iD")))
            case None => Right(if (path == holder) HolderOwnId else OtherOrcidId)
          }
        case None => Right(if (clientIdPresent) Client else Absent)
      }

  implicit val rw: ReadWriter[OrcidSourceKind] = readWriter
}

/** Who the provider states as the assertion origin of a work summary, by kind only. The four kinds
  * of [[OrcidSourceKind]], plus `IMPLIED`. Like the source kind, it is read from the two identifier
  * branches only, `assertion-origin-client-id` and `assertion-origin-orcid`. The
  * `assertion-origin-name` is never read: whether it is present, absent or null changes nothing.
  *
  *   - `IMPLIED`: both assertion-origin identifier branches are absent or null, whatever the name.
  *     By the documented XSD rule "If missing, source is the same as assertion origin"
  *     (`phase-4i/06` Q5), the origin is then the source; [[OrcidAssertionOriginKind.effective]]
  *     gives that kind. This is the 4I OC-4 rule (`orcid-works-listing-v1` section 7.2: "When both
  *     are absent or `null` ... The assertion-origin class is then the source class, marked
  *     `IMPLIED`").
  *   - `CLIENT`, `HOLDER_OWN_ID`, `OTHER_ORCID_ID`: as for the source, from whichever one
  *     assertion-origin identifier branch is stated.
  *   - `ABSENT`: DEFENSIVE. [[OrcidAssertionOriginKind.classify]] never gives it, because the only
  *     input that gives ABSENT for a source (neither identifier branch stated) gives IMPLIED for an
  *     assertion origin. It is kept so that the vocabulary stays the four 4I kinds plus IMPLIED
  *     (`04` A-5), and it is admissible on the wire. It can arise only when a producer bypasses
  *     `classify` and passes it to `OrcidWorkClaim.create` or `derive` directly, or when a stored
  *     record carrying it is decoded. A conforming J02 never writes it.
  *
  * Adding a member needs a new schema version.
  */
sealed abstract class OrcidAssertionOriginKind(val wire: String) extends WireEnum

object OrcidAssertionOriginKind
    extends WireEnumCompanion[OrcidAssertionOriginKind]("OrcidAssertionOriginKind") {
  case object Client extends OrcidAssertionOriginKind("CLIENT")
  case object HolderOwnId extends OrcidAssertionOriginKind("HOLDER_OWN_ID")
  case object OtherOrcidId extends OrcidAssertionOriginKind("OTHER_ORCID_ID")
  case object Absent extends OrcidAssertionOriginKind("ABSENT")
  case object Implied extends OrcidAssertionOriginKind("IMPLIED")

  val values: Vector[OrcidAssertionOriginKind] =
    Vector(Client, HolderOwnId, OtherOrcidId, Absent, Implied)

  /** The stated kind for one source kind. `classify` never passes `OrcidSourceKind.Absent` here. */
  def stated(kind: OrcidSourceKind): OrcidAssertionOriginKind =
    kind match {
      case OrcidSourceKind.Client       => Client
      case OrcidSourceKind.HolderOwnId  => HolderOwnId
      case OrcidSourceKind.OtherOrcidId => OtherOrcidId
      case OrcidSourceKind.Absent       => Absent
    }

  /** The origin kind that applies: the source's kind when the origin is IMPLIED. */
  def effective(origin: OrcidAssertionOriginKind, source: OrcidSourceKind): OrcidSourceKind =
    origin match {
      case Client       => OrcidSourceKind.Client
      case HolderOwnId  => OrcidSourceKind.HolderOwnId
      case OtherOrcidId => OrcidSourceKind.OtherOrcidId
      case Absent       => OrcidSourceKind.Absent
      case Implied      => source
    }

  /** The kind of the assertion origin, from its two identifier branches only (the 4I OC-4 rule).
    * There is no name argument: the assertion-origin name is ignored, as the source name is.
    *
    *   - A null `orcidPath` or `holder` is a Left.
    *   - `clientIdPresent` false and `orcidPath` None (both branches absent or null): IMPLIED.
    *   - Otherwise the rules of [[OrcidSourceKind.classify]] apply to the assertion-origin
    *     branches: CLIENT, HOLDER_OWN_ID or OTHER_ORCID_ID, or a Left when both branches are stated
    *     or the ORCID path is not a bare valid iD.
    *
    * The result is never ABSENT. Messages never repeat an input.
    *
    * @param clientIdPresent
    *   true when `assertion-origin-client-id` is present and not null. Its value is never read.
    * @param orcidPath
    *   the `path` of `assertion-origin-orcid` when that branch is present and not null
    * @param holder
    *   the holder's bare iD
    */
  def classify(
      clientIdPresent: Boolean,
      orcidPath: Option[String],
      holder: String
  ): Either[Vector[ValidationError], OrcidAssertionOriginKind] =
    if (orcidPath == null || holder == null)
      Left(Vector(ValidationError("$", "a required argument is null")))
    else if (!clientIdPresent && orcidPath.isEmpty) Right(Implied)
    else OrcidSourceKind.classify(clientIdPresent, orcidPath, holder).map(stated)

  implicit val rw: ReadWriter[OrcidAssertionOriginKind] = readWriter
}

/** The visibility of a claimed work summary. Only `public` is admissible (the 4I forbidden-key
  * rule; `01` section 3.5): a public read that shows any other value is an anomaly, and the record
  * is refused, so there is deliberately no other member.
  */
sealed abstract class OrcidVisibility(val wire: String) extends WireEnum

object OrcidVisibility extends WireEnumCompanion[OrcidVisibility]("OrcidVisibility") {
  case object Public extends OrcidVisibility("public")

  val values: Vector[OrcidVisibility] = Vector(Public)

  /** OPEN-QUESTION POINT (spelling of the provider value). The documented XSD values are `private`,
    * `limited`, `public` and `registered-only` (`phase-4i/06` Q5). Only the exact text `public` is
    * admitted. Any other text, including another letter case, is a Left, so a JSON spelling that
    * differs from the documented one fails closed instead of passing silently. The message never
    * repeats the input.
    */
  def fromProvider(raw: String): Either[Vector[ValidationError], OrcidVisibility] =
    if (raw == Public.wire) Right(Public)
    else Left(Vector(ValidationError("$", "only the visibility public is admissible")))

  implicit val rw: ReadWriter[OrcidVisibility] = readWriter
}

/** OPEN-QUESTION POINT D3: the ORCID `external-id-type` vocabulary.
  *
  * The vocabulary is referenced by the official schema at an API host and was not read, so it is
  * OPEN (`phase-4i/06` Q5, `04` A-3). This object is the ONLY place in the contract that depends on
  * it. It does NOT claim to be ORCID's vocabulary and holds no closed list of ORCID types.
  *
  *   - [[DoiType]] is the one type string treated as a DOI. It is compared exactly (4I OC-3), and
  *     it is the spelling the 4I pilot policy used.
  *   - [[SelfRelationship]] is the one relationship that counts (D-9 rule 2), compared exactly. The
  *     documented 3.0 XSD makes the relationship an unrestricted string.
  *   - Every other type kept in a claim must pass [[typeProblem]]: a bounded charset and length, a
  *     project rule only. A type outside it refuses the claim instead of being rewritten, so a
  *     vocabulary different from the assumption here fails closed and is visible.
  *
  * If the read of the vocabulary changes any of these, the change needs a new schema version.
  */
object OrcidExternalIdVocabulary {

  /** The external-id-type string treated as a DOI. */
  val DoiType: String = "doi"

  /** The only external-id-relationship that counts. */
  val SelfRelationship: String = "self"

  /** Longest admissible type string. A structural bound of this contract. */
  val MaxTypeLength: Int = 64

  private def isLowerAlnum(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')

  /** None when `value` is an admissible type string: 1 to 64 characters, ASCII lowercase letters,
    * digits, `-`, `_` and `.`, starting with a letter or digit. The message never repeats the
    * input.
    */
  def typeProblem(value: String): Option[String] =
    if (value == null) Some("must not be null")
    else if (value.isEmpty || value.length > MaxTypeLength)
      Some("must be 1 to " + MaxTypeLength + " characters")
    else if (!isLowerAlnum(value.charAt(0)))
      Some("must start with an ASCII lowercase letter or digit")
    else if (!value.forall(c => isLowerAlnum(c) || c == '-' || c == '_' || c == '.'))
      Some("must contain only ASCII lowercase letters, digits, '-', '_' and '.'")
    else None

  def isAdmissibleType(value: String): Boolean = typeProblem(value).isEmpty
}

/** The reserved values of the tracked replay projection `orcid-anchor-projection-v1` (`06` C-1).
  *
  * A non-anchor DOI in the projection is replaced by `10.0000/scholarchain-redacted-v1.r<k>.<n>`,
  * so a claim derived from the projection may carry such a DOI. It is NOT a real DOI. J03, J04 and
  * every tracked join output must exclude it: use [[isRedactedDoi]] or
  * [[OrcidWorkClaim.joinableDoi]].
  */
object OrcidRedaction {

  /** The reserved DOI prefix. Lower case, so it is its own normalized form. */
  val DoiPrefix: String = "10.0000/scholarchain-redacted-v1."

  /** The fixed iD that replaces another person's iD in the projection. It is never a holder. */
  val OtherIdSentinel: String = "0000-0000-0000-0001"

  /** True when `value`, after `source-identifier-normalization-v1`, starts with [[DoiPrefix]]. A
    * wrapped or upper-case spelling of a redacted DOI is therefore also recognised. False for null
    * and for anything that does not normalize.
    */
  def isRedactedDoi(value: String): Boolean =
    SourceIdentifierNormalization
      .normalize(IdentifierNamespace.Doi, value)
      .exists(_.startsWith(DoiPrefix))
}

/** One work-summary-level external ID, as the J02 normalizer reads it. An input only: it is never
  * written, and its value is never kept except as the one `doi` of a claim.
  *
  * @param idType
  *   the exact `external-id-type` text
  * @param value
  *   the exact `external-id-value` text, or None when it is absent or null
  * @param relationship
  *   the exact `external-id-relationship` text, or None when it is absent or null
  */
final case class OrcidExternalIdEntry(
    idType: String,
    value: Option[String],
    relationship: Option[String]
)

/** What a claim keeps from the external IDs of one work summary. Built only by [[summarize]].
  *
  * @param doiStatus
  *   `OrcidDoiStatus.of(selfDoiDistinctCount, selfDoiMalformedCount)`
  * @param doi
  *   the one normalized `self` DOI when the status is ONE, otherwise None
  * @param selfDoiDistinctCount
  *   distinct normalized values among `self` DOI entries
  * @param selfDoiMalformedCount
  *   `self` DOI entries whose value is absent or does not normalize; entries, not distinct values
  * @param nonSelfDoiCount
  *   DOI entries whose relationship is anything but exactly `self`, absent included. A count only:
  *   such a DOI never counts as listed (D-9 rule 2)
  * @param externalIdTypes
  *   the distinct types of `self` entries other than the DOI type, in unsigned UTF-8 order. Types
  *   only, never values
  */
sealed abstract case class OrcidExternalIdSummary(
    doiStatus: OrcidDoiStatus,
    doi: Option[String],
    selfDoiDistinctCount: Int,
    selfDoiMalformedCount: Int,
    nonSelfDoiCount: Int,
    externalIdTypes: Vector[String]
)

object OrcidExternalIdSummary {

  /** Applies the rules of [[OrcidDoiStatus]] and [[OrcidExternalIdVocabulary]] to the
    * work-summary-level external IDs of one work summary, in document order. Group-level IDs are
    * not passed here (D-9 rule 2). Entries that are neither DOI-typed nor `self` are not read.
    *
    * A Left, at `[i]` or `[i].<field>`, for a null vector, entry, field or Option, and for a `self`
    * entry whose type is not the DOI type and fails [[OrcidExternalIdVocabulary.typeProblem]].
    * Messages never repeat an input.
    */
  def summarize(
      entries: Vector[OrcidExternalIdEntry]
  ): Either[Vector[ValidationError], OrcidExternalIdSummary] =
    if (entries == null) Left(Vector(ValidationError("$", "must not be null")))
    else {
      val e = new Errors
      val dois = scala.collection.mutable.LinkedHashSet.empty[String]
      val types = scala.collection.mutable.LinkedHashSet.empty[String]
      var malformed = 0
      var nonSelf = 0
      entries.zipWithIndex.foreach { case (entry, i) =>
        val at = "[" + i + "]"
        if (entry == null) e.add(at, "must not be null")
        else if (entry.idType == null) e.add(at + ".idType", "must not be null")
        else if (entry.value == null) e.add(at + ".value", "must not be null")
        else if (entry.relationship == null) e.add(at + ".relationship", "must not be null")
        else {
          val isDoi = entry.idType == OrcidExternalIdVocabulary.DoiType
          val isSelf = entry.relationship == Some(OrcidExternalIdVocabulary.SelfRelationship)
          if (isDoi && isSelf)
            entry.value.flatMap(v =>
              SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, v)
            ) match {
              case Some(normalized) => dois += normalized
              case None             => malformed += 1
            }
          else if (isDoi) nonSelf += 1
          else if (isSelf)
            OrcidExternalIdVocabulary.typeProblem(entry.idType) match {
              case Some(m) => e.add(at + ".idType", m)
              case None    => types += entry.idType
            }
        }
      }
      if (e.result.nonEmpty) Left(e.result)
      else {
        val status = OrcidDoiStatus.of(dois.size, malformed)
        val doi = if (status == OrcidDoiStatus.One) dois.headOption else None
        Right(
          new OrcidExternalIdSummary(
            status,
            doi,
            dois.size,
            malformed,
            nonSelf,
            UnsignedUtf8.sorted(types.toVector)
          ) {}
        )
      }
    }
}

/** The publication year of a work summary: year only (`01` section 3.3). */
object OrcidPublicationYear {

  /** None for an absent year. Otherwise exactly four ASCII digits between 1000 and 9999, or a Left.
    * The message never repeats the input.
    */
  def fromProvider(raw: Option[String]): Either[Vector[ValidationError], Option[Int]] =
    if (raw == null) Left(Vector(ValidationError("$", "must not be null")))
    else
      raw match {
        case None => Right(None)
        case Some(s)
            if s != null && s.length == 4 && s.forall(c => c >= '0' && c <= '9') &&
              s.toInt >= Limits.MinYear =>
          Right(Some(s.toInt))
        case Some(_) =>
          Left(
            Vector(
              ValidationError(
                "$",
                "must be four ASCII digits between " + Limits.MinYear + " and " + Limits.MaxYear
              )
            )
          )
      }
}

/** One work summary listed in one holder's public ORCID works list: a PROVIDER-STATED LISTING.
  *
  * It is not an identity, authorship, match or corroboration claim (D-9 rule 6), and it carries no
  * researcher ID, author position, name, title, URL, contributor, put-code value or last-modified
  * value (`01` section 3.3, `07` D-1 and D-4).
  *
  * The claim key is `(orcid, putCodeOrdinal)` (`07` D-1). It is unique within the output of one J02
  * run over one input, and nothing more: see `putCodeOrdinal`.
  *
  *   - `orcid`: the holder's bare, checksum-valid iD (the request iD; under K-3c (a) the raw iD).
  *     It is never [[OrcidRedaction.OtherIdSentinel]].
  *   - `putCodeOrdinal`: the 1-based ordinal of first appearance of the work summary's put-code
  *     within the record that J02 reads, in document order. No put-code value or hash is stored.
  *     Its domain is that one input record. For the tracked claims, that record is the
  *     `orcid-anchor-projection-v1` projection (`06` C-1, `07` D-1), which keeps only the
  *     anchor-DOI groups, so the ordinal numbers the kept anchor-group summaries only. A claim
  *     derived from the real body numbers every summary of that body. The ordinal is therefore NOT
  *     stable between a real body and its projection, and the same work can have different ordinals
  *     in the two; the D-1 private equivalence check does not compare it. It identifies a summary
  *     within one J02 input only, never a work across inputs, snapshots or runs.
  *   - `doiStatus`, `doi`, `selfDoiDistinctCount`, `selfDoiMalformedCount`, `nonSelfDoiCount`,
  *     `externalIdTypes`: as in [[OrcidExternalIdSummary]]. The status must equal
  *     `OrcidDoiStatus.of(selfDoiDistinctCount, selfDoiMalformedCount)`, and `doi` is present
  *     exactly when the status is ONE. A present `doi` is in `source-identifier-normalization-v1`
  *     form (it normalizes to itself). It may carry the reserved prefix
  *     [[OrcidRedaction.DoiPrefix]]; such a DOI is not real and is never joined.
  *   - `sourceKind`, `assertionOriginKind`: provider-stated provenance, by kind only.
  *   - `visibility`: always `public`.
  *   - `year`: the publication year, or null.
  *   - `provenance`: exactly one SourceRef, of source type ORCID, whose `recordId` is `orcid`, and
  *     no `sourcesPointer`. The usual Provenance rules (run ID, a version) apply.
  */
sealed abstract case class OrcidWorkClaim(
    orcid: String,
    putCodeOrdinal: Int,
    doiStatus: OrcidDoiStatus,
    doi: Option[String],
    selfDoiDistinctCount: Int,
    selfDoiMalformedCount: Int,
    nonSelfDoiCount: Int,
    externalIdTypes: Vector[String],
    sourceKind: OrcidSourceKind,
    assertionOriginKind: OrcidAssertionOriginKind,
    visibility: OrcidVisibility,
    year: Option[Int],
    provenance: Provenance
) {
  def schemaVersion: String = OrcidWorkClaim.schemaVersion

  /** The DOI that J03 and J04 may join on: `doi`, unless it carries the reserved redaction prefix.
    */
  def joinableDoi: Option[String] = doi.filterNot(OrcidRedaction.isRedactedDoi)

  /** The assertion-origin kind that applies (the source's kind when IMPLIED). */
  def effectiveAssertionOriginKind: OrcidSourceKind =
    OrcidAssertionOriginKind.effective(assertionOriginKind, sourceKind)
}

object OrcidWorkClaim extends WireCodec[OrcidWorkClaim] {
  val typeName = "OrcidWorkClaim"
  val schemaVersion = "orcid-work-claim-v1"

  /** Claims ordered by their key: `orcid` in unsigned UTF-8 order, then `putCodeOrdinal`. */
  val keyOrdering: Ordering[OrcidWorkClaim] = new Ordering[OrcidWorkClaim] {
    def compare(a: OrcidWorkClaim, b: OrcidWorkClaim): Int = {
      val byOrcid = UnsignedUtf8.compare(a.orcid, b.orcid)
      if (byOrcid != 0) byOrcid else Integer.compare(a.putCodeOrdinal, b.putCodeOrdinal)
    }
  }

  def create(
      orcid: String,
      putCodeOrdinal: Int,
      doiStatus: OrcidDoiStatus,
      doi: Option[String],
      selfDoiDistinctCount: Int,
      selfDoiMalformedCount: Int,
      nonSelfDoiCount: Int,
      externalIdTypes: Vector[String],
      sourceKind: OrcidSourceKind,
      assertionOriginKind: OrcidAssertionOriginKind,
      visibility: OrcidVisibility,
      year: Option[Int],
      provenance: Provenance
  ): Either[Vector[ValidationError], OrcidWorkClaim] =
    Validated.build[OrcidWorkClaim](
      new OrcidWorkClaim(
        orcid,
        putCodeOrdinal,
        doiStatus,
        doi,
        selfDoiDistinctCount,
        selfDoiMalformedCount,
        nonSelfDoiCount,
        externalIdTypes,
        sourceKind,
        assertionOriginKind,
        visibility,
        year,
        provenance
      ) {}
    )(validate)

  /** The producer factory: summarizes the work-summary-level external IDs, then calls `create`. */
  def derive(
      orcid: String,
      putCodeOrdinal: Int,
      externalIds: Vector[OrcidExternalIdEntry],
      sourceKind: OrcidSourceKind,
      assertionOriginKind: OrcidAssertionOriginKind,
      visibility: OrcidVisibility,
      year: Option[Int],
      provenance: Provenance
  ): Either[Vector[ValidationError], OrcidWorkClaim] =
    OrcidExternalIdSummary.summarize(externalIds) match {
      case Left(errors) => Left(errors.map(x => x.copy(path = "externalIds" + x.path)))
      case Right(s)     =>
        create(
          orcid,
          putCodeOrdinal,
          s.doiStatus,
          s.doi,
          s.selfDoiDistinctCount,
          s.selfDoiMalformedCount,
          s.nonSelfDoiCount,
          s.externalIdTypes,
          sourceKind,
          assertionOriginKind,
          visibility,
          year,
          provenance
        )
    }

  private def nonNegative(e: Errors, path: String, value: Int): Unit =
    e.when(value < 0, path, "must not be negative, got " + value)

  def validate(v: OrcidWorkClaim): Vector[ValidationError] = {
    val e = new Errors
    Orcid.problem(v.orcid) match {
      case Some(m)                                           => e.add("orcid", "ORCID iD " + m)
      case None if v.orcid == OrcidRedaction.OtherIdSentinel =>
        e.add("orcid", "must not be the other-iD sentinel of the replay projection")
      case None => ()
    }
    e.when(
      v.putCodeOrdinal < 1,
      "putCodeOrdinal",
      "must be a 1-based ordinal, got " + v.putCodeOrdinal
    )
    e.when(v.doiStatus == null, "doiStatus", "must not be null")
    nonNegative(e, "selfDoiDistinctCount", v.selfDoiDistinctCount)
    nonNegative(e, "selfDoiMalformedCount", v.selfDoiMalformedCount)
    nonNegative(e, "nonSelfDoiCount", v.nonSelfDoiCount)
    if (v.doi == null) e.add("doi", "must not be null")
    else
      v.doi.foreach { d =>
        if (d == null) e.add("doi", "must not be null")
        else if (SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, d) != Some(d))
          e.add(
            "doi",
            "must be a DOI in its " + SourceIdentifierNormalization.Version +
              " form: bare, lower case, with the DOI shape"
          )
      }
    if (v.doiStatus != null && v.doi != null) {
      val expected = OrcidDoiStatus.of(v.selfDoiDistinctCount, v.selfDoiMalformedCount)
      e.when(
        v.doiStatus != expected,
        "doiStatus",
        "must be " + expected.wire + " for selfDoiDistinctCount " + v.selfDoiDistinctCount +
          " and selfDoiMalformedCount " + v.selfDoiMalformedCount
      )
      e.when(
        v.doiStatus == OrcidDoiStatus.One && v.doi.isEmpty,
        "doi",
        "must be present when doiStatus is ONE"
      )
      e.when(
        v.doiStatus != OrcidDoiStatus.One && v.doi.isDefined,
        "doi",
        "must be null unless doiStatus is ONE: no DOI is chosen"
      )
    }
    if (v.externalIdTypes == null) e.add("externalIdTypes", "must not be null")
    else {
      v.externalIdTypes.zipWithIndex.foreach { case (t, i) =>
        val at = "externalIdTypes[" + i + "]"
        OrcidExternalIdVocabulary.typeProblem(t) match {
          case Some(m) => e.add(at, m)
          case None    =>
            e.when(
              t == OrcidExternalIdVocabulary.DoiType,
              at,
              "must not be the DOI type: a DOI is recorded by doiStatus"
            )
        }
      }
      if (!v.externalIdTypes.contains(null))
        e.when(
          !UnsignedUtf8.isStrictlyAscending(v.externalIdTypes),
          "externalIdTypes",
          "must be distinct and in unsigned UTF-8 order"
        )
    }
    e.when(v.sourceKind == null, "sourceKind", "must not be null")
    e.when(v.assertionOriginKind == null, "assertionOriginKind", "must not be null")
    e.when(v.visibility == null, "visibility", "must not be null")
    e.optYear("year", v.year)
    if (v.provenance == null) e.add("provenance", "is required")
    else {
      val p = v.provenance
      e.when(
        p.sources.size != 1,
        "provenance.sources",
        "must hold exactly one source reference: the holder's ORCID works record"
      )
      e.when(
        p.sourcesPointer.isDefined,
        "provenance.sourcesPointer",
        "must be null: a claim comes from one listed source record"
      )
      p.sources.headOption.foreach { src =>
        e.when(
          src.sourceType != SourceType.Orcid,
          "provenance.sources[0].sourceType",
          "must be " + SourceType.Orcid.wire
        )
        e.when(
          src.recordId != v.orcid,
          "provenance.sources[0].recordId",
          "must be the holder iD in orcid"
        )
      }
    }
    e.result
  }

  protected def encodeFields(v: OrcidWorkClaim): Vector[(String, WireValue)] =
    Vector(
      "orcid" -> Enc.str(v.orcid),
      "putCodeOrdinal" -> Enc.int(v.putCodeOrdinal),
      "doiStatus" -> Enc.str(v.doiStatus.wire),
      "doi" -> Enc.optional(v.doi)(Enc.str),
      "selfDoiDistinctCount" -> Enc.int(v.selfDoiDistinctCount),
      "selfDoiMalformedCount" -> Enc.int(v.selfDoiMalformedCount),
      "nonSelfDoiCount" -> Enc.int(v.nonSelfDoiCount),
      "externalIdTypes" -> Enc.strings(v.externalIdTypes),
      "sourceKind" -> Enc.str(v.sourceKind.wire),
      "assertionOriginKind" -> Enc.str(v.assertionOriginKind.wire),
      "visibility" -> Enc.str(v.visibility.wire),
      "year" -> Enc.optional(v.year)(Enc.int),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): OrcidWorkClaim = {
    val orcid = r.string("orcid")
    val putCodeOrdinal = r.int("putCodeOrdinal")
    val doiStatus = r.enumValue("doiStatus", OrcidDoiStatus)
    val doi = r.optString("doi")
    val selfDoiDistinctCount = r.int("selfDoiDistinctCount")
    val selfDoiMalformedCount = r.int("selfDoiMalformedCount")
    val nonSelfDoiCount = r.int("nonSelfDoiCount")
    val externalIdTypes = r.stringVector("externalIdTypes")
    val sourceKind = r.enumValue("sourceKind", OrcidSourceKind)
    val assertionOriginKind = r.enumValue("assertionOriginKind", OrcidAssertionOriginKind)
    val visibility = r.enumValue("visibility", OrcidVisibility)
    val year = r.optInt("year")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        orcid,
        putCodeOrdinal,
        doiStatus,
        doi,
        selfDoiDistinctCount,
        selfDoiMalformedCount,
        nonSelfDoiCount,
        externalIdTypes,
        sourceKind,
        assertionOriginKind,
        visibility,
        year,
        provenance
      )
    )
  }
}

/** The registry of the Phase 4K-B ORCID work-claim record. It is separate from DomainContracts,
  * SourceAssertionContracts, ExactIdentifierContracts, CandidateContracts and GraphExportContracts,
  * which are unchanged.
  */
object OrcidWorkClaimContracts {
  val records: Vector[WireCodec[_]] = Vector(OrcidWorkClaim)

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)
}
