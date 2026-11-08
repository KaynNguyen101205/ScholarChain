package scholarchain.hadoop

import java.util.Locale

import scholarchain.domain.{ExactConflictKind, IdentifierNamespace}

// The names J03 and J04 share: job names, the upstream roles, the INTEGRITY failure catalog and the
// counter catalogs. The contracts are in the J03/J04 section of modules/hadoop/JOBS.md. Design:
// docs/agent-runs/phase-04/phase-4d/04, then 05, 08, 10, 11 (H1) and 16 (K1).

/** J03's and J04's names. Each is also the `producer` of its records and its directory name. */
object IdentifierJobNames {
  val Index = "ExactIdentifierIndexJob"
  val Join = "ExactIdentifierJoinJob"

  val All: Vector[String] = Vector(Index, Join)

  /** The `policyVersion` of every J03 and J04 C5 record (10 N8). */
  val PolicyVersion = "exact-identifier-v1"

  /** The `policyVersion` of the Phase 4K ORCID records `orcid-doi-index-v1` (J03) and
    * `orcid-doi-listing-v1` (J04): the entity-resolution policy that states what they mean,
    * `modules/entity-resolution/policy/orcid-doi-listing-join-v1.md`.
    */
  val ListingPolicyVersion = "orcid-doi-listing-join-v1"
}

/** The role an upstream run plays in an identifier run. A closed set: one run per role at most. */
enum UpstreamRole(val wire: String) {

  /** A committed DBLP run, read through `PublicationGate.openDblpExtractEvidenceAccepting` (by way
    * of `openIdentifierUpstream`): J01 `works`, plus the line count of J01 `mentions`.
    */
  case DblpExtract extends UpstreamRole("DBLP_EXTRACT")

  /** A committed OpenAlex or Crossref source run (4H), read through `openSource` as the bound
    * source and the outcome rule, under that source's paired policy: J02 `assertions`.
    */
  case SourceNormalize extends UpstreamRole("SOURCE_NORMALIZE")

  /** Phase 4K (record 21 R-2): a committed ORCID source run, read through `openSource` as ORCID and
    * the outcome rule, under `orcid-works-slice-v1`: J02 `claims` (`orcid-work-claim-v1`). Its
    * claims become `orcid-doi-index-v1` and `orcid-doi-listing-v1` records only, never C5 records.
    */
  case OrcidClaims extends UpstreamRole("ORCID_CLAIMS")
}

object UpstreamRole {
  def fromWire(wire: String): Option[UpstreamRole] = values.find(_.wire == wire)
}

/** Why an identifier run FAILED on its upstream's integrity (08 §4, 10 N6). A closed catalog. A
  * task that finds one writes a `TaskSignal` of kind [[IntegrityFailure.Kind]], whose detail starts
  * with the reason's wire value, and fails. The driver then reports FAILED with that reason, before
  * anything is published. INTEGRITY wins over any bound signal of the same job.
  */
enum IntegrityReason(val wire: String) {
  case UpstreamDecodeFailed extends IntegrityReason("UPSTREAM_DECODE_FAILED")
  case UpstreamSourceMismatch extends IntegrityReason("UPSTREAM_SOURCE_MISMATCH")
  case UnsupportedUpstreamPolicy extends IntegrityReason("UNSUPPORTED_UPSTREAM_POLICY")
  case DblpDoiInconsistent extends IntegrityReason("DBLP_DOI_INCONSISTENT")
  case ObservationIdCollision extends IntegrityReason("OBSERVATION_ID_COLLISION")

  /** A contract `create` refused a record, for example a subject kind that does not match. */
  case SchemaFailure extends IntegrityReason("SCHEMA_FAILURE")

  /** Phase 4K: one ORCID claim key `(DOI, holder, putCodeOrdinal)` reached J03, or one listing
    * reached J04, with more than one line. One J02 run publishes each claim key once.
    */
  case OrcidClaimKeyCollision extends IntegrityReason("ORCID_CLAIM_KEY_COLLISION")
}

object IntegrityReason {
  def fromWire(wire: String): Option[IntegrityReason] = values.find(_.wire == wire)
}

/** One upstream integrity failure, found in a task. */
final case class IntegrityFailure(reason: IntegrityReason, detail: String)

object IntegrityFailure {

  /** The `TaskSignal.kind` of an integrity failure. `TaskSignal.kind` is a String, so this constant
    * lives here and `JobSupport.scala` is unchanged (10 N6).
    */
  val Kind = "INTEGRITY"

  def signal(failure: IntegrityFailure): TaskSignal =
    TaskSignal(Kind, failure.reason.wire + ": " + failure.detail)

  /** The reason of an INTEGRITY signal, from the start of its detail. */
  def reasonOf(signal: TaskSignal): Option[IntegrityReason] =
    if (signal.kind != Kind) None
    else IntegrityReason.values.find(r => signal.detail.startsWith(r.wire + ":"))
}

/** A run limit found inside a J03 task. The wire values are those of J02's bound kinds. */
enum IdentifierBoundKind(val wire: String) {
  case GroupValues extends IdentifierBoundKind(SourceBoundKind.GroupValues.wire)
  case GroupBytes extends IdentifierBoundKind(SourceBoundKind.GroupBytes.wire)
}

/** How the driver types a failed identifier job from its task signals (10 N6). INTEGRITY takes
  * precedence over a bound, unlike the DBLP driver's bound-first order, which stays unchanged for
  * DBLP: an upstream integrity failure makes a bound breach meaningless.
  */
object IdentifierFailureClassifier {

  sealed abstract class Classified
  final case class Integrity(reason: IntegrityReason, signal: TaskSignal) extends Classified
  final case class Bound(signal: TaskSignal) extends Classified
  final case class Other(signal: TaskSignal) extends Classified
  case object NoSignal extends Classified

  def classify(signals: Vector[TaskSignal]): Classified =
    signals.iterator
      .flatMap(s => IntegrityFailure.reasonOf(s).map(r => Integrity(r, s)))
      .nextOption()
      .orElse(
        signals.find(s => IdentifierBoundKind.values.exists(_.wire == s.kind)).map(Bound(_))
      )
      .orElse(signals.headOption.map(Other(_)))
      .getOrElse(NoSignal)
}

/** J03's and J04's Hadoop counters (08 §3 M5, 10 N3 to N5). A closed catalog per job; every name
  * comes from a code constant and is at most 64 characters, and each job has at most 64 user
  * counters.
  */
object IdentifierCounters {
  val IdentifierGroup = "ScholarChainIdentifier"

  private def identifier(name: String, unit: String) = CounterName(IdentifierGroup, name, unit)

  private def wireName(namespace: IdentifierNamespace): String =
    namespace.wire.toUpperCase(Locale.ROOT).replace('-', '_')

  // ScholarChainIngest, with the identifier meanings of JOBS.md.
  /** J03: upstream lines read. J04: observations read. */
  val Input: CounterName = DblpCounters.Input

  /** J03: upstream lines that gave no reject. J04: observations read. */
  val Accepted: CounterName = DblpCounters.Accepted

  /** J03: upstream records rejected as TOO_MANY_OBSERVATIONS. */
  val Rejected: CounterName = DblpCounters.Rejected

  /** J04: one per extra observation of one key on one subject (n observations count n - 1). */
  val Duplicate: CounterName = DblpCounters.Duplicate.copy(unit = "observations")

  /** J04: one per conflict record. */
  val Conflict: CounterName = DblpCounters.Conflict.copy(unit = "conflicts")

  /** J03: DBLP works with no eligible WORK-namespace observation (10 N3). Not J01's MISSING_KEY. */
  val MissingKey: CounterName = DblpCounters.MissingKey.copy(unit = "works")

  /** Expected 0: a contract refusal is the FAILED reason SCHEMA_FAILURE. */
  val SchemaFailure: CounterName = DblpCounters.SchemaFailure

  /** J04: always 0. J04 expands no candidate pairs. */
  val EmittedPair: CounterName = DblpCounters.EmittedPair

  // J03.
  val InputDblpWorks: CounterName = identifier("INPUT_DBLP_WORKS", "works")
  val InputSourceAssertions: CounterName = identifier("INPUT_SOURCE_ASSERTIONS", "assertions")
  val DblpMentionsSeen: CounterName = identifier("DBLP_MENTIONS_SEEN", "mentions")

  /** DBLP mentions with no eligible MENTION-namespace observation (10 N3). */
  val MentionsWithoutIdentifier: CounterName =
    identifier("MENTIONS_WITHOUT_IDENTIFIER", "mentions")

  val DblpLinksInspected: CounterName = identifier("DBLP_LINKS_INSPECTED", "values")

  /** A DBLP link with no DOI result, other than the NOT_NORMALIZED_DOI case of 10 N4. */
  val DblpLinksNotDoi: CounterName = identifier("DBLP_LINKS_NOT_DOI", "values")

  /** `OBSERVATIONS_<NS>`, observations emitted by the mappers, for the four indexable namespaces.
    */
  def observations(namespace: IdentifierNamespace): CounterName =
    identifier("OBSERVATIONS_" + wireName(namespace), "observations")

  /** `NOT_NORMALIZED_<NS>`: a value with no normalized form, excluded and counted. */
  def notNormalized(namespace: IdentifierNamespace): CounterName =
    identifier("NOT_NORMALIZED_" + wireName(namespace), "values")

  /** `NOT_INDEXED_<NS>`: a value that normalizes in a namespace this slice does not index. */
  def notIndexed(namespace: IdentifierNamespace): CounterName =
    identifier("NOT_INDEXED_" + wireName(namespace), "values")

  val RejectTooManyObservations: CounterName =
    identifier("REJECT_TOO_MANY_OBSERVATIONS", "records")
  val PublishedObservations: CounterName = identifier("PUBLISHED_OBSERVATIONS", "observations")

  /** A byte-identical repeat of one observation ID. Expected 0. */
  val IdenticalRepeat: CounterName = identifier("IDENTICAL_REPEAT", "observations")

  // J04.
  val ValueKeys: CounterName = identifier("VALUE_KEYS", "keys")
  val SingleSubjectKeys: CounterName = identifier("SINGLE_SUBJECT_KEYS", "keys")
  val Groups: CounterName = identifier("GROUPS", "groups")
  val GroupsCrossSource: CounterName = identifier("GROUPS_CROSS_SOURCE", "groups")
  val OversizeExactGroup: CounterName = identifier("OVERSIZE_EXACT_GROUP", "groups")
  val OversizeExactConflict: CounterName = identifier("OVERSIZE_EXACT_CONFLICT", "conflicts")
  val SubjectKeys: CounterName = identifier("SUBJECT_KEYS", "keys")

  // Phase 4K, J03 (ORCID_CLAIMS upstream only; JOBS.md "Phase 4K: ORCID claims"). Each is a count
  // of published J02 claims read, or of index lines written.
  val InputOrcidClaims: CounterName = identifier("INPUT_ORCID_CLAIMS", "claims")
  val OrcidClaimsIndexed: CounterName = identifier("ORCID_CLAIMS_INDEXED", "claims")
  val OrcidClaimsRedactedDoi: CounterName = identifier("ORCID_CLAIMS_REDACTED_DOI", "claims")
  val OrcidClaimsDoiNone: CounterName = identifier("ORCID_CLAIMS_DOI_NONE", "claims")

  /** The N-R part of ORCID_CLAIMS_DOI_NONE: NONE claims with `nonSelfDoiCount >= 1`. */
  val OrcidClaimsDoiNoneNonSelf: CounterName =
    identifier("ORCID_CLAIMS_DOI_NONE_NON_SELF", "claims")
  val OrcidClaimsDoiMalformed: CounterName = identifier("ORCID_CLAIMS_DOI_MALFORMED", "claims")
  val OrcidClaimsDoiConflict: CounterName = identifier("ORCID_CLAIMS_DOI_CONFLICT", "claims")

  /** Claims of any status with `nonSelfDoiCount >= 1`. Information only (D-9 rule 2). */
  val OrcidClaimsWithNonSelfDoi: CounterName =
    identifier("ORCID_CLAIMS_WITH_NON_SELF_DOI", "claims")
  val PublishedOrcidIndex: CounterName = identifier("PUBLISHED_ORCID_INDEX", "claims")

  // Phase 4K, J04 (ORCID_CLAIMS upstream only).
  /** `orcid-doi-index` lines J04 read. Not part of `INPUT`, which stays the observations read. */
  val OrcidIndexRead: CounterName = identifier("ORCID_INDEX_READ", "claims")

  /** Listings written inside `orcid-doi-listing-v1` records: the sum of their `listingCount`. */
  val OrcidListingsJoined: CounterName = identifier("ORCID_LISTINGS_JOINED", "claims")

  /** DOI keys with at least one listing: one `orcid-doi-listing-v1` record each. */
  val OrcidDoiKeys: CounterName = identifier("ORCID_DOI_KEYS", "keys")
  val OrcidDoiKeysWithDblp: CounterName = identifier("ORCID_DOI_KEYS_WITH_DBLP", "keys")
  val OrcidDoiKeysWithCrossref: CounterName = identifier("ORCID_DOI_KEYS_WITH_CROSSREF", "keys")
  val OrcidDoiKeysWithOpenAlex: CounterName = identifier("ORCID_DOI_KEYS_WITH_OPENALEX", "keys")

  /** Listing keys with no observation of any source in the run (J-4, unjoined). */
  val OrcidOnlyDoiKeys: CounterName = identifier("ORCID_ONLY_DOI_KEYS", "keys")

  /** Listing keys with two or more distinct holders (J-2). */
  val OrcidDoiKeysMultiHolder: CounterName = identifier("ORCID_DOI_KEYS_MULTI_HOLDER", "keys")

  /** Listings beyond the first of one holder on one key (J-3). */
  val OrcidRepeatListings: CounterName = identifier("ORCID_REPEAT_LISTINGS", "claims")
  val OrcidClaimsWithDblpWork: CounterName = identifier("ORCID_CLAIMS_WITH_DBLP_WORK", "claims")
  val OrcidClaimsOrcidOnly: CounterName = identifier("ORCID_CLAIMS_ORCID_ONLY", "claims")
  val OversizeOrcidListing: CounterName = identifier("OVERSIZE_ORCID_LISTING", "keys")

  /** `CONFLICTS_<KIND>`, one per conflict record of the kind. */
  def conflicts(kind: ExactConflictKind): CounterName =
    identifier("CONFLICTS_" + kind.wire, "conflicts")

  val Ingest: Vector[CounterName] =
    Vector(Input, Accepted, Rejected, Duplicate, Conflict, MissingKey, SchemaFailure, EmittedPair)

  /** Every counter J03 may increment. */
  val IndexCatalog: Vector[CounterName] =
    Vector(Input, Accepted, Rejected, MissingKey, SchemaFailure) ++
      Vector(
        InputDblpWorks,
        InputSourceAssertions,
        DblpMentionsSeen,
        MentionsWithoutIdentifier,
        DblpLinksInspected,
        DblpLinksNotDoi
      ) ++
      IdentifierNamespace.values
        .filter(scholarchain.domain.ExactIdentifierRules.isIndexable)
        .map(
          observations
        ) ++
      IdentifierNamespace.values.map(notNormalized) ++
      IdentifierNamespace.values
        .filterNot(scholarchain.domain.ExactIdentifierRules.isIndexable)
        .map(notIndexed) ++
      Vector(RejectTooManyObservations, PublishedObservations, IdenticalRepeat) ++
      Vector(
        InputOrcidClaims,
        OrcidClaimsIndexed,
        OrcidClaimsRedactedDoi,
        OrcidClaimsDoiNone,
        OrcidClaimsDoiNoneNonSelf,
        OrcidClaimsDoiMalformed,
        OrcidClaimsDoiConflict,
        OrcidClaimsWithNonSelfDoi,
        PublishedOrcidIndex
      )

  /** Every counter J04 may increment. */
  val JoinCatalog: Vector[CounterName] =
    Vector(Input, Accepted, Duplicate, Conflict, SchemaFailure, EmittedPair) ++
      Vector(
        ValueKeys,
        SingleSubjectKeys,
        Groups,
        GroupsCrossSource,
        OversizeExactGroup,
        OversizeExactConflict,
        SubjectKeys,
        IdenticalRepeat
      ) ++ ExactConflictKind.values.map(conflicts) ++
      Vector(
        OrcidIndexRead,
        OrcidListingsJoined,
        OrcidDoiKeys,
        OrcidDoiKeysWithDblp,
        OrcidDoiKeysWithCrossref,
        OrcidDoiKeysWithOpenAlex,
        OrcidOnlyDoiKeys,
        OrcidDoiKeysMultiHolder,
        OrcidRepeatListings,
        OrcidClaimsWithDblpWork,
        OrcidClaimsOrcidOnly,
        OversizeOrcidListing
      )

  val MaxUserCounters: Int = 64

  Vector(IndexCatalog, JoinCatalog).foreach { catalog =>
    require(catalog.size <= MaxUserCounters, "an identifier counter catalog passes its budget")
    require(catalog.forall(_.name.length <= 64), "an identifier counter name is longer than 64")
    require(catalog.distinct.size == catalog.size, "an identifier counter is listed twice")
  }
}
