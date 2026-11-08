package scholarchain.hadoop

import java.security.MessageDigest

import scholarchain.domain.{
  Enc,
  ExactIdentifierRules,
  IdHash,
  IdentifierNamespace,
  OrcidWorkClaim,
  Provenance,
  RunId,
  SourceRef,
  SourceType,
  Text,
  WireJson,
  WireValue
}

// Phase 4K (human order phase-4k/20 item 2; record 21 R-1, R-1a, R-4): the two records that carry
// ORCID claims through J03 and J04. Both are LOCAL to modules/hadoop, like identifier-reject-v1 and
// identifier-attachment-v1: no other module reads them, and no modules/core contract changes. What
// they mean is the entity-resolution policy `orcid-doi-listing-join-v1`
// (modules/entity-resolution/policy/orcid-doi-listing-join-v1.md); their forms are here.
//
// PROVIDER-STATED LISTING ONLY. A record says that a holder's public ORCID works list listed a work
// summary whose own DOI equals a key, and which DBLP, Crossref or OpenAlex observations the run holds
// for that key. It is never an identity, authorship, match or corroboration statement. The holder
// iD is provenance only: the claim key and the SourceRef `recordId` (record 21 R-4). It is never an
// index key and never an `orcid`-namespace observation.

/** The J03 and J04 keys of the ORCID records, and the small rules they share. */
object OrcidListingKeys {

  /** The one namespace a listing is joined in. */
  val Namespace: IdentifierNamespace = IdentifierNamespace.Doi

  /** A `putCodeOrdinal` as a fixed-width field, so keys sort by its value. */
  def ordinal(value: Int): String = {
    val digits = value.toString
    ("0" * Math.max(0, 10 - digits.length)) + digits
  }

  /** The SHA-256 of one line's UTF-8 bytes, `sha256:<64 hex>`. */
  def lineSha256(line: String): String = IdHash.textHash(line)

  /** The member-digest builder of an `orcid-doi-listing-v1` record. Observations are added in
    * ascending observation-ID order, then listings in key order; the result is `sha256:<64 hex>`.
    */
  final class Digest {
    private val digest = MessageDigest.getInstance("SHA-256")
    digest.update(IdHash.field("scholarchain.orcid-doi-listing-members"))
    digest.update(IdHash.field("v1"))

    def observation(id: String): Unit = {
      digest.update(IdHash.field("O"))
      digest.update(IdHash.field(id))
    }

    def listing(orcid: String, ordinal: Int, indexLineSha256: String): Unit = {
      digest.update(IdHash.field("L"))
      digest.update(IdHash.field(orcid))
      digest.update(IdHash.field(ordinal.toString))
      digest.update(IdHash.field(indexLineSha256))
    }

    def result: String = "sha256:" + IdHash.hex(digest.digest())
  }

  /** The `sourcesPointer` of an oversize listing record. */
  def pointer(memberDigest: String): String =
    "orcid-doi-index-by-key:" + memberDigest.stripPrefix("sha256:")
}

private[hadoop] object OrcidStrict {
  def bool(value: WireValue): Option[Boolean] =
    value match {
      case WireValue.WBool(b) => Some(b)
      case _                  => None
    }

  def optString(value: WireValue): Option[Option[String]] =
    value match {
      case WireValue.WNull => Some(None)
      case other           => StrictJson.string(other).map(Some(_))
    }

  def optYear(value: WireValue): Option[Option[Int]] =
    value match {
      case WireValue.WNull => Some(None)
      case other           => StrictJson.count(other).filter(_.isValidInt).map(v => Some(v.toInt))
    }

  def runId(value: WireValue): Option[RunId] =
    StrictJson.string(value).flatMap(RunId.parse(_).toOption)

  def token(value: WireValue): Option[String] = StrictJson.string(value).filter(Text.isToken)

  def provenance(value: WireValue): Option[Provenance] = Provenance.decode(value).toOption
}

/** `orcid-doi-index-v1`, written by J03 to `orcid-doi-index`: one index-eligible ORCID claim
  * (policy §4.1, E-1 to E-6), keyed by its `joinableDoi`.
  *
  * @param normalizedValue
  *   the claim's `joinableDoi`, as stored (a fixed point of the normalization)
  * @param claim
  *   the `orcid-work-claim-v1` record, re-encoded by its core codec
  * @param claimLineSha256
  *   the SHA-256 of the exact J02 `claims` line J03 read
  * @param provenance
  *   producer `ExactIdentifierIndexJob`, sources exactly the claim's own ORCID SourceRef, the
  *   identifier RunId and `orcid-doi-listing-join-v1`
  */
final case class OrcidDoiIndexRecord(
    normalizedValue: String,
    claim: OrcidWorkClaim,
    claimLineSha256: String,
    provenance: Provenance
) {
  def source: SourceRef = claim.provenance.sources.head
}

object OrcidDoiIndexRecord {
  val SchemaVersion = "orcid-doi-index-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "namespace",
    "normalizedValue",
    "claim",
    "claimLineSha256",
    "originRunId",
    "originPolicyVersion",
    "provenance"
  )

  /** The provenance J03 writes for `claim` in identifier run `runId`. */
  def provenanceFor(claim: OrcidWorkClaim, runId: RunId): Either[String, Provenance] =
    Provenance
      .create(
        IdentifierJobNames.Index,
        claim.provenance.sources,
        None,
        runId,
        Some(IdentifierJobNames.ListingPolicyVersion),
        None,
        None,
        None
      )
      .left
      .map(_.headOption.map(e => e.path + " " + e.message).getOrElse("no detail"))

  def write(r: OrcidDoiIndexRecord): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "namespace" -> Enc.str(OrcidListingKeys.Namespace.wire),
        "normalizedValue" -> Enc.str(r.normalizedValue),
        "claim" -> OrcidWorkClaim.toWire(r.claim),
        "claimLineSha256" -> Enc.str(r.claimLineSha256),
        "originRunId" -> Enc.str(r.claim.provenance.runId.value),
        "originPolicyVersion" -> Enc.str(r.claim.provenance.policyVersion.getOrElse("")),
        "provenance" -> Provenance.toWire(r.provenance)
      )
    )

  /** The strict reading. Every rule must hold, or the record is malformed:
    *   - exactly [[Fields]] and the schema version; `namespace` is `doi`;
    *   - `claim` decodes as `orcid-work-claim-v1` (every contract rule re-applied), and its
    *     `joinableDoi` is `normalizedValue`, which is a normalized DOI key (ruling K1);
    *   - `originRunId` and `originPolicyVersion` are the claim's own;
    *   - `provenance` is producer `ExactIdentifierIndexJob`, sources exactly the claim's, no
    *     pointer, policy `orcid-doi-listing-join-v1`, and no model or prompt version.
    */
  def read(text: String): Either[String, OrcidDoiIndexRecord] =
    (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      namespace <- StrictJson.string(fields("namespace"))
      if namespace == OrcidListingKeys.Namespace.wire
      value <- StrictJson.string(fields("normalizedValue"))
      if ExactIdentifierRules.keyProblem(OrcidListingKeys.Namespace, value).isEmpty
      claim <- OrcidWorkClaim.decode(fields("claim")).toOption
      if claim.joinableDoi.contains(value)
      sha <- StrictJson.textHash(fields("claimLineSha256"))
      origin <- OrcidStrict.runId(fields("originRunId")) if origin == claim.provenance.runId
      policy <- StrictJson.string(fields("originPolicyVersion"))
      if claim.provenance.policyVersion.contains(policy)
      provenance <- OrcidStrict.provenance(fields("provenance"))
      if provenance.producer == IdentifierJobNames.Index &&
        provenance.sources == claim.provenance.sources && provenance.sourcesPointer.isEmpty &&
        provenance.policyVersion.contains(IdentifierJobNames.ListingPolicyVersion) &&
        provenance.modelVersion.isEmpty && provenance.promptVersion.isEmpty
    } yield OrcidDoiIndexRecord(value, claim, sha, provenance))
      .toRight("not a valid " + SchemaVersion + " record")
}

/** One DBLP, Crossref or OpenAlex observation of a listing key, as an `orcid-doi-listing-v1` record
  * names it: the J03 observation ID, its SourceRef, its subject and its origin run and policy.
  */
final case class ListingObservation(
    observationId: String,
    sourceType: SourceType,
    snapshot: String,
    recordId: String,
    subjectId: String,
    originRunId: RunId,
    originPolicyVersion: String
)

/** One ORCID listing of a key: the claim key, its ORCID provenance (J02 snapshot and RunId, and
  * `orcid-works-slice-v1`), its provider-stated kinds, its year, and the hash of its J03 index
  * line.
  */
final case class ListingMember(
    orcid: String,
    putCodeOrdinal: Int,
    snapshot: String,
    originRunId: RunId,
    originPolicyVersion: String,
    sourceKind: String,
    assertionOriginKind: String,
    year: Option[Int],
    indexLineSha256: String
)

/** The subjects and observations of one source on a listing key. */
final case class ListingSourceCount(sourceType: SourceType, subjects: Long, observations: Long)

/** `orcid-doi-listing-v1`, written by J04 to `orcid-doi-listings`: the ORCID attachment of one DOI
  * key that has at least one listing (policy §5.1). Listings are attachments, never group members
  * or conflict subjects (J-1).
  *
  * @param attachmentObservationId
  *   when exactly one subject carries the key: that subject's least observation ID under
  *   UnsignedUtf8 (one subject can carry the key at two paths; policy §5.1 N3); null otherwise.
  *   With no subject, the attachment carries nothing
  * @param exactGroupId
  *   the `eig1` ID of the C5 group of the key when two or more distinct subjects carry it; null
  *   otherwise, when `observations` lists the single subject's observation IDs, or none
  * @param memberLimit
  *   `maxGroupObservations`; the record is oversize exactly when observations plus listings exceed
  *   it, and then lists no member, keeps every count, and points to J03 by `sourcesPointer`
  * @param memberDigest
  *   [[OrcidListingKeys.Digest]] over every observation ID, ascending, then every listing
  */
final case class OrcidDoiListingRecord(
    normalizedValue: String,
    listingCount: Long,
    holderCount: Long,
    observationCount: Long,
    subjectCount: Long,
    sources: Vector[ListingSourceCount],
    exactGroupId: Option[String],
    attachmentObservationId: Option[String],
    memberLimit: Int,
    oversize: Boolean,
    memberDigest: String,
    observations: Vector[ListingObservation],
    listings: Vector[ListingMember],
    provenance: Provenance
)

object OrcidDoiListingRecord {
  val SchemaVersion = "orcid-doi-listing-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "namespace",
    "normalizedValue",
    "listingCount",
    "holderCount",
    "observationCount",
    "subjectCount",
    "sources",
    "exactGroupId",
    "attachmentObservationId",
    "memberLimit",
    "oversize",
    "memberDigest",
    "observations",
    "listings",
    "provenance"
  )

  val ObservationFields: Set[String] = Set(
    "observationId",
    "sourceType",
    "snapshot",
    "recordId",
    "subjectId",
    "originRunId",
    "originPolicyVersion"
  )

  val ListingFields: Set[String] = Set(
    "orcid",
    "putCodeOrdinal",
    "snapshot",
    "originRunId",
    "originPolicyVersion",
    "sourceKind",
    "assertionOriginKind",
    "year",
    "indexLineSha256"
  )

  val SourceFields: Set[String] = Set("sourceType", "subjects", "observations")

  def write(r: OrcidDoiListingRecord): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "namespace" -> Enc.str(OrcidListingKeys.Namespace.wire),
        "normalizedValue" -> Enc.str(r.normalizedValue),
        "listingCount" -> Enc.long(r.listingCount),
        "holderCount" -> Enc.long(r.holderCount),
        "observationCount" -> Enc.long(r.observationCount),
        "subjectCount" -> Enc.long(r.subjectCount),
        "sources" -> Enc.array(r.sources)(s =>
          Enc.obj(
            "sourceType" -> Enc.str(s.sourceType.wire),
            "subjects" -> Enc.long(s.subjects),
            "observations" -> Enc.long(s.observations)
          )
        ),
        "exactGroupId" -> Enc.optional(r.exactGroupId)(Enc.str),
        "attachmentObservationId" -> Enc.optional(r.attachmentObservationId)(Enc.str),
        "memberLimit" -> Enc.int(r.memberLimit),
        "oversize" -> Enc.bool(r.oversize),
        "memberDigest" -> Enc.str(r.memberDigest),
        "observations" -> Enc.array(r.observations)(o =>
          Enc.obj(
            "observationId" -> Enc.str(o.observationId),
            "sourceType" -> Enc.str(o.sourceType.wire),
            "snapshot" -> Enc.str(o.snapshot),
            "recordId" -> Enc.str(o.recordId),
            "subjectId" -> Enc.str(o.subjectId),
            "originRunId" -> Enc.str(o.originRunId.value),
            "originPolicyVersion" -> Enc.str(o.originPolicyVersion)
          )
        ),
        "listings" -> Enc.array(r.listings)(l =>
          Enc.obj(
            "orcid" -> Enc.str(l.orcid),
            "putCodeOrdinal" -> Enc.int(l.putCodeOrdinal),
            "snapshot" -> Enc.str(l.snapshot),
            "originRunId" -> Enc.str(l.originRunId.value),
            "originPolicyVersion" -> Enc.str(l.originPolicyVersion),
            "sourceKind" -> Enc.str(l.sourceKind),
            "assertionOriginKind" -> Enc.str(l.assertionOriginKind),
            "year" -> Enc.optional(l.year)(Enc.int),
            "indexLineSha256" -> Enc.str(l.indexLineSha256)
          )
        ),
        "provenance" -> Provenance.toWire(r.provenance)
      )
    )

  private def observation(member: WireValue): Option[ListingObservation] =
    for {
      f <- StrictJson.exactly(member, ObservationFields)
      id <- OrcidStrict.token(f("observationId"))
      st <- StrictJson.string(f("sourceType")).flatMap(SourceType.fromWire)
      if st != SourceType.Orcid
      snap <- OrcidStrict.token(f("snapshot"))
      rec <- OrcidStrict.token(f("recordId"))
      subject <- OrcidStrict.token(f("subjectId"))
      run <- OrcidStrict.runId(f("originRunId"))
      policy <- OrcidStrict.token(f("originPolicyVersion"))
    } yield ListingObservation(id, st, snap, rec, subject, run, policy)

  private def listing(member: WireValue): Option[ListingMember] =
    for {
      f <- StrictJson.exactly(member, ListingFields)
      orcid <- OrcidStrict.token(f("orcid"))
      ordinal <- StrictJson.count(f("putCodeOrdinal")) if ordinal >= 1L && ordinal.isValidInt
      snap <- OrcidStrict.token(f("snapshot"))
      run <- OrcidStrict.runId(f("originRunId"))
      policy <- OrcidStrict.token(f("originPolicyVersion"))
      kind <- OrcidStrict.token(f("sourceKind"))
      origin <- OrcidStrict.token(f("assertionOriginKind"))
      year <- OrcidStrict.optYear(f("year"))
      sha <- StrictJson.textHash(f("indexLineSha256"))
    } yield ListingMember(orcid, ordinal.toInt, snap, run, policy, kind, origin, year, sha)

  private def source(member: WireValue): Option[ListingSourceCount] =
    for {
      f <- StrictJson.exactly(member, SourceFields)
      st <- StrictJson.string(f("sourceType")).flatMap(SourceType.fromWire)
      subjects <- StrictJson.count(f("subjects")) if subjects >= 1L
      observations <- StrictJson.count(f("observations")) if observations >= subjects
    } yield ListingSourceCount(st, subjects, observations)

  /** The strict reading. Every rule must hold, or the record is malformed:
    *   - exactly [[Fields]] and the schema version, `namespace` `doi`, a normalized DOI key;
    *   - `listingCount >= 1`, `1 <= holderCount <= listingCount`, `subjectCount <=
    *     observationCount`, and the `sources` counts, sorted by source and distinct, sum to them;
    *   - `exactGroupId` present exactly when `subjectCount >= 2`;
    *   - `oversize` exactly when `observationCount + listingCount > memberLimit`; then no member is
    *     listed and `provenance` has no source and the pointer of [[OrcidListingKeys.pointer]];
    *     otherwise every member is listed, observations strictly ascending by ID and listings
    *     strictly ascending by (holder, ordinal), the counts agree with the lists, and the sources
    *     are the distinct member SourceRefs;
    *   - provenance producer `ExactIdentifierJoinJob`, policy `orcid-doi-listing-join-v1`.
    */
  def read(text: String): Either[String, OrcidDoiListingRecord] =
    (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      namespace <- StrictJson.string(fields("namespace"))
      if namespace == OrcidListingKeys.Namespace.wire
      value <- StrictJson.string(fields("normalizedValue"))
      if ExactIdentifierRules.keyProblem(OrcidListingKeys.Namespace, value).isEmpty
      listingCount <- StrictJson.count(fields("listingCount")) if listingCount >= 1L
      holderCount <- StrictJson.count(fields("holderCount"))
      if holderCount >= 1L && holderCount <= listingCount
      observationCount <- StrictJson.count(fields("observationCount"))
      subjectCount <- StrictJson.count(fields("subjectCount")) if subjectCount <= observationCount
      sources <- StrictJson.array(fields("sources"))(source)
      if sources.map(_.sourceType.wire) == sources.map(_.sourceType.wire).distinct.sorted
      if sources.map(_.subjects).sum == subjectCount
      if sources.map(_.observations).sum == observationCount
      groupId <- OrcidStrict.optString(fields("exactGroupId"))
      if groupId.isDefined == (subjectCount >= 2L)
      attachment <- OrcidStrict.optString(fields("attachmentObservationId"))
      if attachment.isDefined == (subjectCount == 1L)
      limit <- StrictJson.count(fields("memberLimit")) if limit >= 2L && limit.isValidInt
      oversize <- OrcidStrict.bool(fields("oversize"))
      if oversize == (observationCount + listingCount > limit)
      digest <- StrictJson.textHash(fields("memberDigest"))
      observations <- StrictJson.array(fields("observations"))(observation)
      listings <- StrictJson.array(fields("listings"))(listing)
      provenance <- OrcidStrict.provenance(fields("provenance"))
      if provenance.producer == IdentifierJobNames.Join &&
        provenance.policyVersion.contains(IdentifierJobNames.ListingPolicyVersion) &&
        provenance.modelVersion.isEmpty && provenance.promptVersion.isEmpty
      if (
        if (oversize)
          observations.isEmpty && listings.isEmpty && provenance.sources.isEmpty &&
          provenance.sourcesPointer.contains(OrcidListingKeys.pointer(digest))
        else
          inlineHolds(
            observations,
            listings,
            provenance,
            listingCount,
            holderCount,
            observationCount,
            subjectCount,
            sources
          ) && attachment.forall(observations.headOption.map(_.observationId).contains)
      )
    } yield OrcidDoiListingRecord(
      value,
      listingCount,
      holderCount,
      observationCount,
      subjectCount,
      sources,
      groupId,
      attachment,
      limit.toInt,
      oversize,
      digest,
      observations,
      listings,
      provenance
    )).toRight("not a valid " + SchemaVersion + " record")

  private def ascending(values: Vector[String]): Boolean =
    values.zip(values.drop(1)).forall { case (a, b) =>
      scholarchain.domain.UnsignedUtf8.compare(a, b) < 0
    }

  private def inlineHolds(
      observations: Vector[ListingObservation],
      listings: Vector[ListingMember],
      provenance: Provenance,
      listingCount: Long,
      holderCount: Long,
      observationCount: Long,
      subjectCount: Long,
      sources: Vector[ListingSourceCount]
  ): Boolean = {
    val subjects = observations.map(o => (o.sourceType, o.subjectId)).distinct
    val bySource = sources.map(s => s.sourceType -> (s.subjects, s.observations)).toMap
    val refs = (observations.map(o => SourceRef.create(o.sourceType, o.snapshot, o.recordId)) ++
      listings.map(l => SourceRef.create(SourceType.Orcid, l.snapshot, l.orcid)))
      .map(_.toOption)
    observations.size.toLong == observationCount && listings.size.toLong == listingCount &&
    listings.map(_.orcid).distinct.size.toLong == holderCount &&
    subjects.size.toLong == subjectCount &&
    ascending(observations.map(_.observationId)) &&
    ascending(listings.map(l => l.orcid + "\u0000" + OrcidListingKeys.ordinal(l.putCodeOrdinal))) &&
    subjects.groupBy(_._1).forall { case (st, ss) =>
      bySource.get(st).exists(_._1 == ss.size.toLong) &&
      bySource.get(st).exists(_._2 == observations.count(_.sourceType == st).toLong)
    } && bySource.size == subjects.map(_._1).distinct.size &&
    refs.forall(_.isDefined) && provenance.sourcesPointer.isEmpty &&
    provenance.sources == ExactIdentifierRules.sortedSources(refs.flatten)
  }
}
