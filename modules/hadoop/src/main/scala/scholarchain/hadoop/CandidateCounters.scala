package scholarchain.hadoop

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.Text

import scholarchain.blocking.BlockingFamily
import scholarchain.domain.{NoBlockOutcome, RunId, SourceSubjectKind}

// The names the candidate run (Phase 4E: J05i, J05s, J05-L0, J05-L1, J05-L2, J06a, J06b) shares:
// job names, upstream roles, the INTEGRITY catalog, bound kinds, counter catalogs, map-key forms
// and the job-configuration keys. The contracts are in the 4E section of modules/hadoop/JOBS.md.
// Design: docs/agent-runs/phase-04/next-slice-4e/19, then 14, then 12, then 05 and 11.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. Nothing here decides, scores, ranks or
// clusters. Key and feature semantics belong to modules/core (`scholarchain.blocking`) and to the
// entity-resolution-engineer policy documents; this module only runs them and bounds them.

/** The seven jobs of a candidate run, in run order. Each name is also the `producer` of the records
  * it writes and the name of its directory.
  */
object CandidateJobNames {

  /** J05i: attaches J04 group and K/M conflict IDs to each J03 observation. */
  val Attach = "IdentifierAttachJob"

  /** J05s: one `candidate-side-v1` per published work and per mention. */
  val Subjects = "SubjectSummaryJob"

  /** J05-L0, J05-L1, J05-L2: blocking keys, blocks and coverage, one ladder level each. */
  val Level0 = "BlockKeyL0Job"
  val Level1 = "BlockKeyL1Job"
  val Level2 = "BlockKeyL2Job"

  /** J06a: candidate pairs from EXPANDED cross-source blocks, staged. */
  val Join = "CandidateJoinJob"

  /** J06b: the per-mention cap (P2); publishes kept candidates and their links. */
  val Cap = "CandidateCapJob"

  val Levels: Vector[String] = Vector(Level0, Level1, Level2)

  val All: Vector[String] = Vector(Attach, Subjects, Level0, Level1, Level2, Join, Cap)

  /** The highest blocking level of `blocking-key-v1` (R1, W1 and W2 end at 2), and of
    * `blocking-key-v2` (WV also ends at 2).
    */
  val MaxLevel: Int = 2

  def level(i: Int): String = Levels(i)
}

/** The role an upstream run plays in a candidate run. Exactly one run per role is required. */
enum CandidateRole(val wire: String) {

  /** A committed DBLP run, read through `PublicationGate.openDblpExtract`: J01 `works`, plus the
    * line count of J01 `mentions`.
    */
  case DblpExtract extends CandidateRole("DBLP_EXTRACT")

  /** A committed identifier run, read through `PublicationGate.openIdentifier`: J03 `observations`,
    * J04 `groups` and `conflicts`.
    */
  case Identifier extends CandidateRole("IDENTIFIER")

  /** A committed OpenAlex source run, read through `openSource` and the outcome rule: J02 `works`,
    * plus the line count of J02 `mentions`.
    */
  case SourceNormalize extends CandidateRole("SOURCE_NORMALIZE")
}

object CandidateRole {
  def fromWire(wire: String): Option[CandidateRole] = values.find(_.wire == wire)

  /** The identifier-run role of a DBLP or source role. */
  def upstreamRole(role: CandidateRole): Option[UpstreamRole] =
    role match {
      case CandidateRole.DblpExtract     => Some(UpstreamRole.DblpExtract)
      case CandidateRole.SourceNormalize => Some(UpstreamRole.SourceNormalize)
      case CandidateRole.Identifier      => None
    }
}

/** Why a candidate run FAILED on integrity. A closed catalog. A task that finds one writes a
  * `TaskSignal` of kind `INTEGRITY` whose detail starts with the wire value, and fails; the driver
  * reports FAILED with that reason before anything is published. INTEGRITY takes precedence over a
  * bound signal of the same job (as in 4D). The first block is reused from 4D, the second is the 12
  * §5.4 set, and the third holds hadoop-local checks of this slice.
  */
enum CandidateIntegrityReason(val wire: String) {
  case UpstreamDecodeFailed extends CandidateIntegrityReason("UPSTREAM_DECODE_FAILED")
  case UpstreamSourceMismatch extends CandidateIntegrityReason("UPSTREAM_SOURCE_MISMATCH")
  case UnsupportedUpstreamPolicy extends CandidateIntegrityReason("UNSUPPORTED_UPSTREAM_POLICY")
  case SchemaFailure extends CandidateIntegrityReason("SCHEMA_FAILURE")

  case SideInputChanged extends CandidateIntegrityReason("SIDE_INPUT_CHANGED")
  case OrphanExactRecord extends CandidateIntegrityReason("ORPHAN_EXACT_RECORD")
  case ExactCountMismatch extends CandidateIntegrityReason("EXACT_COUNT_MISMATCH")
  case OrphanObservation extends CandidateIntegrityReason("ORPHAN_OBSERVATION")
  case ObservationSubjectNotInRecord
      extends CandidateIntegrityReason("OBSERVATION_SUBJECT_NOT_IN_RECORD")
  case MemberSummaryMismatch extends CandidateIntegrityReason("MEMBER_SUMMARY_MISMATCH")
  case SubjectIdCollision extends CandidateIntegrityReason("SUBJECT_ID_COLLISION")
  case CandidateIdCollision extends CandidateIntegrityReason("CANDIDATE_ID_COLLISION")

  /** An upstream record seen twice under one key (a J03 observation, a J04 group or conflict). */
  case DuplicateUpstreamRecord extends CandidateIntegrityReason("DUPLICATE_UPSTREAM_RECORD")

  /** A side not bound to its own work: its source, subject ID or work context differs (17 risk). */
  case SideBindingMismatch extends CandidateIntegrityReason("SIDE_BINDING_MISMATCH")

  /** Two members of one RX, RW or WX block cite different J04 groups for the block's key. */
  case ExactGroupMismatch extends CandidateIntegrityReason("EXACT_GROUP_MISMATCH")

  /** A key field that holds U+0000, or a key text the policy would not produce. */
  case KeyRuleViolated extends CandidateIntegrityReason("KEY_RULE_VIOLATED")

  /** More fragments for one pair than the derived bound of 12 §5.2 (J06a), or a repeated block. */
  case FragmentBoundExceeded extends CandidateIntegrityReason("FRAGMENT_BOUND_EXCEEDED")

  /** A candidate whose form breaks `MatchCandidate.formProblems` with the run's maxInlineBlockIds.
    */
  case CandidateFormMismatch extends CandidateIntegrityReason("CANDIDATE_FORM_MISMATCH")

  /** A link with no pointer-form candidate before it, or a link count or digest that differs. */
  case LinkMismatch extends CandidateIntegrityReason("LINK_MISMATCH")

  /** A candidate, a link or a marker for a subject that J05s did not write. */
  case OrphanCandidate extends CandidateIntegrityReason("ORPHAN_CANDIDATE")

  /** An overflow subject whose staged candidates differ from its fanout. */
  case FanoutMismatch extends CandidateIntegrityReason("FANOUT_MISMATCH")

  /** `blocking-key-v2` only (BK2 section 5.1): a work's `venueId` names no `venue-v1` record of its
    * own bound run, or a `venueId` of the bound run carries two or more distinct `normalizedName`
    * values. A run integrity failure, never a policy case.
    */
  case VenueJoinFailed extends CandidateIntegrityReason("VENUE_JOIN_FAILED")

  /** `blocking-key-v2` only (BK2 section 6.1, consult 5A-ER-C2 OQ-V2-3): a `MENTION_INSTITUTION`
    * association whose `fromId` is no mention of the record its `provenance.sources[0]` names, or
    * whose record has no published work line.
    */
  case AssociationNotInRecord extends CandidateIntegrityReason("ASSOCIATION_NOT_IN_RECORD")

  /** `blocking-key-v2` only (BK2 section 6.1, DBLP row): a DBLP mention side with a non-empty
    * institution set `IA`. J01 writes no institution, so `IA` of every DBLP mention is empty.
    */
  case DblpInstitutionPresent extends CandidateIntegrityReason("DBLP_INSTITUTION_PRESENT")

  /** A driver invariant of 12 §5.5 (as amended) that does not hold. */
  case InvariantMismatch extends CandidateIntegrityReason("INVARIANT_MISMATCH")
}

object CandidateIntegrityReason {
  def fromWire(wire: String): Option[CandidateIntegrityReason] = values.find(_.wire == wire)

  /** The reason of an INTEGRITY signal, from the start of its detail. */
  def of(signal: TaskSignal): Option[CandidateIntegrityReason] =
    if (signal.kind != IntegrityFailure.Kind) None
    else values.find(r => signal.detail.startsWith(r.wire + ":"))

  def signal(reason: CandidateIntegrityReason, detail: String): TaskSignal =
    TaskSignal(IntegrityFailure.Kind, reason.wire + ": " + detail)
}

/** A run limit of the candidate run. Task kinds are signalled by a task; driver kinds are found by
  * the driver before the next job is submitted. Every one is BOUND_EXCEEDED, typed, and nothing is
  * published (12 §5.3, 14 A-6, A-12). None truncates anything.
  */
enum CandidateBoundKind(val wire: String) {
  case GroupBytes extends CandidateBoundKind("MAX_GROUP_BYTES")
  case SummaryBytes extends CandidateBoundKind("MAX_SUMMARY_BYTES")
  case BlockBytes extends CandidateBoundKind("MAX_BLOCK_BYTES")
  case PairsPerTask extends CandidateBoundKind("MAX_PAIRS_PER_TASK")
  case CandidateLineTooLarge extends CandidateBoundKind("CANDIDATE_LINE_TOO_LARGE")
  case LinkLineTooLarge extends CandidateBoundKind("LINK_LINE_TOO_LARGE")
  case OversizeKeys extends CandidateBoundKind("MAX_OVERSIZE_KEYS")
  case SideInputBytes extends CandidateBoundKind("MAX_SIDE_INPUT_BYTES")
  case OverflowSubjects extends CandidateBoundKind("MAX_OVERFLOW_SUBJECTS")
  case PairsTotal extends CandidateBoundKind("MAX_PAIRS_TOTAL")
  case Projection extends CandidateBoundKind("WORK_DIR_PROJECTION")
}

object CandidateBoundKind {
  def fromWire(wire: String): Option[CandidateBoundKind] = values.find(_.wire == wire)
}

/** How the driver types a failed candidate job from its task signals: INTEGRITY first, then a
  * bound, then anything else.
  */
object CandidateFailureClassifier {

  sealed abstract class Classified
  final case class Integrity(reason: CandidateIntegrityReason, signal: TaskSignal)
      extends Classified
  final case class Bound(signal: TaskSignal) extends Classified
  final case class Other(signal: TaskSignal) extends Classified
  case object NoSignal extends Classified

  def classify(signals: Vector[TaskSignal]): Classified =
    signals.iterator
      .flatMap(s => CandidateIntegrityReason.of(s).map(r => Integrity(r, s)))
      .nextOption()
      .orElse(signals.find(s => CandidateBoundKind.fromWire(s.kind).isDefined).map(Bound(_)))
      .orElse(signals.headOption.map(Other(_)))
      .getOrElse(NoSignal)
}

/** The candidate run's Hadoop counters (12 §5.5, 14 A-4, A-15). Each job has the nine README
  * counters of `ScholarChainIngest` and a closed catalog of its own, every name from a code
  * constant and at most 64 characters, at most 64 user counters per job. Every catalog counter is
  * touched in each reducer's setup, so a job report lists exactly its catalog.
  */
object CandidateCounters {
  val CandidateGroup = "ScholarChainCandidate"

  private def candidate(name: String, unit: String) = CounterName(CandidateGroup, name, unit)

  // The nine README counters. Their meaning per job is in JOBS.md.
  val Input: CounterName = DblpCounters.Input
  val Accepted: CounterName = DblpCounters.Accepted
  val Rejected: CounterName = DblpCounters.Rejected
  val Duplicate: CounterName = DblpCounters.Duplicate
  val Conflict: CounterName = DblpCounters.Conflict
  val OversizeBlock: CounterName = DblpCounters.OversizeBlock
  val EmittedPair: CounterName = DblpCounters.EmittedPair
  val MissingKey: CounterName = DblpCounters.MissingKey
  val SchemaFailure: CounterName = DblpCounters.SchemaFailure

  val Ingest: Vector[CounterName] = Vector(
    Input,
    Accepted,
    Rejected,
    Duplicate,
    Conflict,
    OversizeBlock,
    EmittedPair,
    MissingKey,
    SchemaFailure
  )

  // J05i.
  val InputObservations: CounterName = candidate("INPUT_OBSERVATIONS", "observations")
  val InputGroups: CounterName = candidate("INPUT_GROUPS", "groups")
  val InputConflictsK: CounterName = candidate("INPUT_CONFLICTS_K", "conflicts")
  val InputConflictsM: CounterName = candidate("INPUT_CONFLICTS_M", "conflicts")
  val SkippedConflictsS: CounterName = candidate("SKIPPED_CONFLICTS_S", "conflicts")
  val AttachedGroup: CounterName = candidate("ATTACHED_GROUP", "observations")
  val AttachedConflictK: CounterName = candidate("ATTACHED_CONFLICT_K", "observations")
  val AttachedConflictM: CounterName = candidate("ATTACHED_CONFLICT_M", "observations")
  val SingleSubjectValues: CounterName = candidate("SINGLE_SUBJECT_VALUES", "values")

  val AttachCatalog: Vector[CounterName] = Ingest ++ Vector(
    InputObservations,
    InputGroups,
    InputConflictsK,
    InputConflictsM,
    SkippedConflictsS,
    AttachedGroup,
    AttachedConflictK,
    AttachedConflictM,
    SingleSubjectValues
  )

  // J05s.
  val InputDblpWorks: CounterName = candidate("INPUT_DBLP_WORKS", "works")
  val InputSourceWorks: CounterName = candidate("INPUT_SOURCE_WORKS", "works")
  val InputAttached: CounterName = candidate("INPUT_ATTACHED", "observations")
  val InputConflictsS: CounterName = candidate("INPUT_CONFLICTS_S", "conflicts")
  val SidesWork: CounterName = candidate("SIDES_WORK", "sides")
  val SidesMention: CounterName = candidate("SIDES_MENTION", "sides")
  val AttachedConflictS: CounterName = candidate("ATTACHED_CONFLICT_S", "conflicts")

  val SubjectsCatalog: Vector[CounterName] = Ingest ++ Vector(
    InputDblpWorks,
    InputSourceWorks,
    InputAttached,
    InputConflictsS,
    SidesWork,
    SidesMention,
    AttachedConflictS
  )

  // J05s, `blocking-key-v2` only (H3). Absent from every `blocking-key-v1` catalog.
  val InputAssociations: CounterName = candidate("INPUT_ASSOCIATIONS", "associations")
  val SkippedAssociations: CounterName = candidate("SKIPPED_ASSOCIATIONS", "associations")
  val InputMentionInstitutions: CounterName =
    candidate("INPUT_MENTION_INSTITUTIONS", "associations")
  val UnkeyedInstitutions: CounterName = candidate("UNKEYED_INSTITUTIONS", "associations")
  val WorkSidesWithVenueName: CounterName = candidate("WORK_SIDES_WITH_VENUE_NAME", "sides")
  val MentionSidesWithInstitutions: CounterName =
    candidate("MENTION_SIDES_WITH_INSTITUTIONS", "sides")

  /** The J05s v2-only counters, in catalog order. */
  val SubjectsV2Only: Vector[CounterName] = Vector(
    InputAssociations,
    SkippedAssociations,
    InputMentionInstitutions,
    UnkeyedInstitutions,
    WorkSidesWithVenueName,
    MentionSidesWithInstitutions
  )

  /** The J05s catalog of a label: exactly [[SubjectsCatalog]] under `blocking-key-v1`, and the six
    * v2-only counters after it under `blocking-key-v2`.
    */
  def subjectsCatalog(label: CandidateLabel): Vector[CounterName] =
    if (label.isV2) SubjectsCatalog ++ SubjectsV2Only else SubjectsCatalog

  // J05-Li.
  def keys(family: BlockingFamily): CounterName =
    candidate("KEYS_" + family.wire, "memberships")

  /** `NOBLOCK_<OUTCOME>_<F>`: the names the outcome rules of BK §11 allow (14 A-4, A-15): 23 under
    * `blocking-key-v1`, 29 under `blocking-key-v2` (BK2 section 8).
    */
  def noBlock(outcome: NoBlockOutcome, family: BlockingFamily): CounterName =
    candidate("NOBLOCK_" + outcome.wire + "_" + family.wire, "subject-family-levels")

  /** Whether `outcome` may occur at some level of `family` (BK §11, "Where each can occur"; BK2
    * section 8: WV and RA are "families other than R1", and neither has NO_FALLBACK_KEY or
    * CONTEXT_KEY_OVERFLOW).
    */
  def allowed(outcome: NoBlockOutcome, family: BlockingFamily): Boolean =
    outcome match {
      case NoBlockOutcome.NoKey         => true
      case NoBlockOutcome.KeyTooLong    => true
      case NoBlockOutcome.TooManyKeys   => family != BlockingFamily.R1
      case NoBlockOutcome.NoFallbackKey =>
        family == BlockingFamily.R1 || family == BlockingFamily.W3
      case NoBlockOutcome.ContextKeyOverflow => family == BlockingFamily.R1
    }

  /** The `NOBLOCK_*` names of a label, iterating the label's own family list (BK2 section 8). */
  def noBlockNames(label: CandidateLabel): Vector[CounterName] =
    for {
      outcome <- NoBlockOutcome.values
      family <- label.families
      if allowed(outcome, family)
    } yield noBlock(outcome, family)

  /** The 23 `blocking-key-v1` names, unchanged in names and order. */
  val NoBlockNames: Vector[CounterName] = noBlockNames(CandidateLabel.V1)

  def blocks(disposition: scholarchain.domain.BlockDisposition): CounterName =
    candidate("BLOCKS_" + disposition.wire, "blocks")

  val ParentMembershipsIn: CounterName = candidate("PARENT_MEMBERSHIPS_IN", "memberships")
  val ParentsWithKeys: CounterName = candidate("PARENTS_WITH_KEYS", "subject-families")
  val SubjectsIn: CounterName = candidate("SUBJECTS_IN", "sides")

  /** The J05-Li catalog of a label, from the label's family list only (BK2 section 8, H4): 46 names
    * under `blocking-key-v1` (9 + `KEYS_<F>` × 7 + 23 + 4 + 3) and 54 under `blocking-key-v2` (9 +
    * `KEYS_<F>` × 9 + 29 + 4 + 3).
    */
  def levelCatalog(label: CandidateLabel): Vector[CounterName] =
    Ingest ++ label.families.map(keys) ++ noBlockNames(label) ++
      scholarchain.domain.BlockDisposition.values.map(blocks) ++
      Vector(ParentMembershipsIn, ParentsWithKeys, SubjectsIn)

  /** The `blocking-key-v1` J05-Li catalog: exactly the 46 names of Phase 4E, in their order. */
  val LevelCatalog: Vector[CounterName] = levelCatalog(CandidateLabel.V1)

  // J06a.
  val PairFragments: CounterName = candidate("PAIR_FRAGMENTS", "fragments")
  val WithinSourcePairsNotEmitted: CounterName =
    candidate("WITHIN_SOURCE_PAIRS_NOT_EMITTED", "pairs")
  val ExcludedSelfPair: CounterName = candidate("EXCLUDED_SELF_PAIR", "pairs")
  val ExcludedSameWork: CounterName = candidate("EXCLUDED_SAME_WORK", "pairs")
  val ExcludedSameRecord: CounterName = candidate("EXCLUDED_SAME_RECORD", "pairs")
  val CandidatesMention: CounterName = candidate("CANDIDATES_MENTION", "candidates")
  val CandidatesWork: CounterName = candidate("CANDIDATES_WORK", "candidates")
  val FanoutSubjects: CounterName = candidate("FANOUT_SUBJECTS", "subjects")
  val PointerFormCandidates: CounterName = candidate("POINTER_FORM_CANDIDATES", "candidates")
  val StagedLinks: CounterName = candidate("STAGED_LINKS", "links")

  val Excluded: Vector[CounterName] = Vector(ExcludedSelfPair, ExcludedSameWork, ExcludedSameRecord)

  val JoinCatalog: Vector[CounterName] = Ingest ++ Vector(
    PairFragments,
    WithinSourcePairsNotEmitted,
    ExcludedSelfPair,
    ExcludedSameWork,
    ExcludedSameRecord,
    CandidatesMention,
    CandidatesWork,
    FanoutSubjects,
    PointerFormCandidates,
    StagedLinks
  )

  // J06b.
  val CapSubjectsIn: CounterName = candidate("SUBJECTS_IN", "sides")
  val Kept: CounterName = candidate("KEPT", "candidates")
  val WithheldPair: CounterName = candidate("WITHHELD_PAIR", "candidates")
  val WithheldLink: CounterName = candidate("WITHHELD_LINK", "links")
  val PublishedLinks: CounterName = candidate("PUBLISHED_LINKS", "links")
  val CandidateOverflow: CounterName = candidate("CANDIDATE_OVERFLOW", "mentions")
  val SubjectsWithCandidate: CounterName = candidate("SUBJECTS_WITH_CANDIDATE", "subjects")
  val PartnersWithWithheld: CounterName = candidate("PARTNERS_WITH_WITHHELD", "subjects")

  /** Why a subject has no published candidate (12 §5.2 J06b). */
  val WithoutCandidateReasons: Vector[String] =
    Vector("NO_CROSS_SOURCE_PARTNER", "OVER_CAP", "ALL_PARTNERS_WITHHELD")

  val CandidateKinds: Vector[SourceSubjectKind] =
    Vector(SourceSubjectKind.Mention, SourceSubjectKind.Work)

  def withoutCandidate(reason: String, kind: SourceSubjectKind): CounterName =
    candidate("RECORDS_WITHOUT_CANDIDATE_" + reason + "_" + kind.wire, "subjects")

  val WithoutCandidate: Vector[CounterName] =
    for { r <- WithoutCandidateReasons; k <- CandidateKinds } yield withoutCandidate(r, k)

  val CapCatalog: Vector[CounterName] = Ingest ++ Vector(
    CapSubjectsIn,
    Kept,
    WithheldPair,
    WithheldLink,
    PublishedLinks,
    CandidateOverflow,
    SubjectsWithCandidate,
    PartnersWithWithheld
  ) ++ WithoutCandidate

  val MaxUserCounters: Int = 64

  /** The catalog of a job under a label. */
  def catalog(job: String, label: CandidateLabel): Vector[CounterName] =
    job match {
      case CandidateJobNames.Attach   => AttachCatalog
      case CandidateJobNames.Subjects => subjectsCatalog(label)
      case CandidateJobNames.Join     => JoinCatalog
      case CandidateJobNames.Cap      => CapCatalog
      case _                          => levelCatalog(label)
    }

  /** The catalog of a job under `blocking-key-v1`. */
  def catalog(job: String): Vector[CounterName] = catalog(job, CandidateLabel.V1)

  /** Every catalog of every supported label. */
  val Catalogs: Vector[Vector[CounterName]] =
    CandidateLabel.supported.flatMap { l =>
      Vector(AttachCatalog, subjectsCatalog(l), levelCatalog(l), JoinCatalog, CapCatalog)
    }

  Catalogs.foreach { c =>
    require(c.size <= MaxUserCounters, "a candidate counter catalog passes its budget")
    require(c.forall(_.name.length <= 64), "a candidate counter name is longer than 64")
    require(c.distinct.size == c.size, "a candidate counter is listed twice")
  }

  /** Touches every counter of `catalog` with 0, so a job report lists exactly its catalog. */
  def touch(
      catalog: Vector[CounterName],
      counter: CounterName => org.apache.hadoop.mapreduce.Counter
  ): Unit = catalog.foreach(c => counter(c).increment(0L))
}

/** The map-key forms of the candidate run. A key is a family letter and fields, separated by
  * U+0000, which no field may hold and which is the smallest byte, so keys sort as their field
  * tuples under UnsignedUtf8 and a scope is contiguous. The partition scope is the letter and the
  * first fields listed in [[scopeFields]].
  */
object CandidateKeys {
  val Separator: Char = '\u0000'

  /** J05i, scope (namespace, value). */
  val Attach = 'X'

  /** J05s, scope (sourceType, snapshot, recordId). */
  val Record = 'R'

  /** J05-Li, a block member: scope (family, level, keyText). */
  val Block = 'B'

  /** J05-Li, a no-block outcome: scope (subjectId). */
  val NoBlock = 'N'

  /** J06a, a directed pair fragment: scope (first subject). */
  val Pair = 'P'

  /** J06b, everything of one subject: scope (subject). */
  val Subject = 'S'

  def scopeFields(family: Char): Int =
    family match {
      case Attach  => 2
      case Record  => 3
      case Block   => 3
      case NoBlock => 1
      case Pair    => 1
      case Subject => 1
      case other   => throw new IllegalStateException("a candidate key family " + other)
    }

  /** None when every field is a non-null string without U+0000. */
  def problem(fields: Seq[String]): Option[String] =
    fields.zipWithIndex.collectFirst {
      case (f, i) if f == null                 => s"key field $i is null"
      case (f, i) if f.indexOf(Separator) >= 0 => s"key field $i holds U+0000"
    }

  def key(family: Char, fields: String*): String = {
    problem(fields).foreach(p => throw new IllegalStateException(p))
    val sb = new java.lang.StringBuilder
    sb.append(family)
    fields.foreach(f => sb.append(Separator).append(f))
    sb.toString
  }

  def fields(key: String): Vector[String] = key.split(Separator.toString, -1).toVector.drop(1)

  def family(key: String): Char = key.charAt(0)

  /** The scope prefix of a key: its family letter and scope fields. */
  def scope(key: String): String = {
    val n = scopeFields(family(key))
    var seen = 0
    var i = 1
    var end = key.length
    while (i < key.length && end == key.length) {
      if (key.charAt(i) == Separator) {
        if (seen == n) end = i
        seen += 1
      }
      i += 1
    }
    key.substring(0, end)
  }

  /** The byte length of a UTF-8 key's scope prefix, found without decoding. */
  def scopeLength(bytes: Array[Byte], length: Int): Int = {
    val n = scopeFields(bytes(0).toChar)
    var seen = 0
    var i = 1
    var end = length
    while (i < length && end == length) {
      if (bytes(i) == 0) {
        if (seen == n) end = i
        seen += 1
      }
      i += 1
    }
    end
  }
}

/** Partitions candidate keys on their scope prefix (the first 8 bytes of its SHA-256, unsigned,
  * modulo the reducer count), so every key of one scope reaches one reducer and a file's content
  * depends on the reducer count and nothing else.
  */
class CandidateScopePartitioner extends StableKeyPartitioner {
  override protected def partitionLength(key: Text): Int =
    CandidateKeys.scopeLength(key.getBytes, key.getLength)
}

/** The job-configuration keys of the candidate run. The three `blocking*` values come from the one
  * configuration load on the client (D4); every other key carries a run parameter (as RR9). All are
  * run-scoped: they exist only in the configuration of this run's jobs. The candidate RunId, label
  * and signals directory use [[JobKeys]], because [[TaskSignal]] and `JobKeys.runId` read them.
  */
object CandidateJobKeys {
  private val Prefix = "scholarchain.candidate."

  // D4: configuration values, never defaulted.
  val MaxBlockSize: String = Prefix + "blocking.max.block.size"
  val MaxCandidatesPerMention: String = Prefix + "blocking.max.candidates.per.mention"
  val MaxContextKeysPerMention: String = Prefix + "blocking.max.context.keys.per.mention"

  // Run parameters.
  val MaxKeysPerSubject: String = Prefix + "max.keys.per.subject"
  val MaxKeyBytes: String = Prefix + "max.key.bytes"
  val MaxGroupBytes: String = Prefix + "max.group.bytes"
  val MaxSummaryBytes: String = Prefix + "max.summary.bytes"
  val MaxBlockBytes: String = Prefix + "max.block.bytes"
  val MaxInlineBlockIds: String = Prefix + "max.inline.block.ids"
  val MaxCandidateLineBytes: String = Prefix + "max.candidate.line.bytes"
  val MaxLinkLineBytes: String = Prefix + "max.link.line.bytes"
  val MaxPairsPerTask: String = Prefix + "max.pairs.per.task"
  val Level: String = Prefix + "level"

  // Side inputs, listed by index (C7: the order does not matter).
  val SideInputCount: String = Prefix + "side.input.count"
  def sideInputPath(i: Int): String = Prefix + "side.input." + i + ".path"
  def sideInputSha256(i: Int): String = Prefix + "side.input." + i + ".sha256"

  // Upstream facts tasks check against.
  def runIdKey(role: CandidateRole): String = Prefix + role.wire + ".run.id"
  def snapshotKey(role: CandidateRole): String = Prefix + role.wire + ".snapshot"

  /** The upstream policy label of the run: the DBLP label the pre-scan observed, or the one label
    * of the other roles. Tasks check set membership and equality with it.
    */
  def policyKey(role: CandidateRole): String = Prefix + role.wire + ".policy"

  /** The run's blocking label (H1): `blocking-key-v1` or `blocking-key-v2`. */
  val BlockingPolicyVersion: String = Prefix + "blocking.policy.version"

  // `blocking-key-v2` only (H3): J05s's venue side inputs, each with its upstream role.
  val VenueInputCount: String = Prefix + "venue.input.count"
  def venueInputRole(i: Int): String = Prefix + "venue.input." + i + ".role"
  def venueInputPath(i: Int): String = Prefix + "venue.input." + i + ".path"
  def venueInputSha256(i: Int): String = Prefix + "venue.input." + i + ".sha256"

  /** The listed venue files, as (role, path, sha256). None listed when the count key is absent. */
  def venueInputs(conf: Configuration): Vector[(CandidateRole, String, String)] =
    (0 until Option(conf.get(VenueInputCount)).map(_.toInt).getOrElse(0)).toVector.map { i =>
      val role = CandidateRole
        .fromWire(required(conf, venueInputRole(i)))
        .getOrElse(throw new IllegalStateException("a venue input names no candidate role"))
      (role, required(conf, venueInputPath(i)), required(conf, venueInputSha256(i)))
    }

  def setVenueInputs(conf: Configuration, files: Vector[(CandidateRole, String, String)]): Unit = {
    conf.setInt(VenueInputCount, files.size)
    files.zipWithIndex.foreach { case ((role, path, sha), i) =>
      conf.set(venueInputRole(i), role.wire)
      conf.set(venueInputPath(i), path)
      conf.set(venueInputSha256(i), sha)
    }
  }

  private def required(conf: Configuration, key: String): String =
    Option(conf.get(key)).getOrElse(throw new IllegalStateException("missing job setting " + key))

  def string(conf: Configuration, key: String): String = required(conf, key)
  def int(conf: Configuration, key: String): Int = required(conf, key).toInt
  def long(conf: Configuration, key: String): Long = required(conf, key).toLong

  def runId(conf: Configuration, key: String): RunId =
    RunId.parse(required(conf, key)) match {
      case Right(id)    => id
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }

  /** The listed side-input files, as (path, sha256). */
  def sideInputs(conf: Configuration): Vector[(String, String)] =
    (0 until int(conf, SideInputCount)).toVector.map(i =>
      (required(conf, sideInputPath(i)), required(conf, sideInputSha256(i)))
    )

  def setSideInputs(conf: Configuration, files: Vector[(String, String)]): Unit = {
    conf.setInt(SideInputCount, files.size)
    files.zipWithIndex.foreach { case ((path, sha), i) =>
      conf.set(sideInputPath(i), path)
      conf.set(sideInputSha256(i), sha)
    }
  }
}
