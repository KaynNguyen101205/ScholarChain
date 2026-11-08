package scholarchain.domain

import java.security.MessageDigest

import upickle.default.ReadWriter

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures, FeatureKind}

// Phase 4E contract C1: candidate blocks, coverage, match candidates, block links, overflow
// records, and the internal candidate side (J05 and J06).
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. A block, a shared key or a candidate pair
// says only that two records are worth comparing. No field holds a decision, a matching outcome, a
// confidence, a score, a threshold, rules fired, a researcher ID or `decidedAt`, and every strict
// decoder rejects unknown, missing and repeated keys and a wrong schemaVersion.
//
// These records are ADDITIVE. They change no existing record, codec, enum or registry: they are
// not part of DomainContracts, SourceAssertionContracts or ExactIdentifierContracts. Their own
// registry is CandidateContracts.
//
// Key and feature semantics come only from the frozen policy documents
// modules/entity-resolution/policy/blocking-key-v1.md and candidate-features-v1.md (owner
// entity-resolution-engineer), implemented in `scholarchain.blocking`. The labels blocking-key-v2
// and candidate-features-v2 (ACCEPTED by human order phase-5a/68; work order 5A-DOM-1, PC-35) reuse
// every published schema unchanged: a v1-labelled record encodes and decodes byte-identically, and
// validation of family, tag and feature catalog is scoped to each record's own label. Only the
// internal side gets a new schema, `candidate-side-v2` ([[CandidateSideV2]]). Record shapes follow
// docs/agent-runs/phase-04/next-slice-4e/12 section 4 as amended by 10 (A1 to A6), 14 (A-6) and the
// approved P1 and P2 wording of 19.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes and case objects, no Scala 3 `enum`, no `Option.when`, `distinctBy`,
// `toIntOption` or CollectionConverters. Tables are pattern-match methods.

/** The outcome of one coverage line: a block disposition for a membership line, or a no-block
  * outcome. It is a blocking outcome, never a matching outcome.
  */
sealed abstract class CoverageOutcome(val wire: String) extends WireEnum

/** The disposition of a block, a function of its member count, `maxBlockSize`, level and family. */
sealed abstract class BlockDisposition(wire: String) extends CoverageOutcome(wire)

/** The five no-block outcomes of `blocking-key-v1` section 11. */
sealed abstract class NoBlockOutcome(wire: String) extends CoverageOutcome(wire)

object BlockDisposition extends WireEnumCompanion[BlockDisposition]("BlockDisposition") {

  /** `memberCount == 1`. */
  case object Singleton extends BlockDisposition("SINGLETON")

  /** `2 <= memberCount <= maxBlockSize`. Pairs come only from these blocks. */
  case object Expanded extends BlockDisposition("EXPANDED")

  /** Oversize below the family's last level: every member is evaluated at the next level. */
  case object OversizeRekeyed extends BlockDisposition("OVERSIZE_REKEYED")

  /** Oversize at the family's last level: no pairs, never truncated or sampled. */
  case object OversizeUnexpanded extends BlockDisposition("OVERSIZE_UNEXPANDED")

  val values: Vector[BlockDisposition] =
    Vector(Singleton, Expanded, OversizeRekeyed, OversizeUnexpanded)

  implicit val rw: ReadWriter[BlockDisposition] = readWriter

  /** The disposition table of `blocking-key-v1` section 12. Oversize means `memberCount >
    * maxBlockSize` and nothing else.
    */
  def of(
      family: BlockingFamily,
      level: Int,
      memberCount: Long,
      maxBlockSize: Int
  ): BlockDisposition =
    if (memberCount > maxBlockSize)
      if (level < family.lastLevel) OversizeRekeyed else OversizeUnexpanded
    else if (memberCount == 1L) Singleton
    else Expanded
}

object NoBlockOutcome extends WireEnumCompanion[NoBlockOutcome]("NoBlockOutcome") {
  case object NoKey extends NoBlockOutcome("NO_KEY")
  case object NoFallbackKey extends NoBlockOutcome("NO_FALLBACK_KEY")
  case object ContextKeyOverflow extends NoBlockOutcome("CONTEXT_KEY_OVERFLOW")
  case object TooManyKeys extends NoBlockOutcome("TOO_MANY_KEYS")
  case object KeyTooLong extends NoBlockOutcome("KEY_TOO_LONG")

  val values: Vector[NoBlockOutcome] =
    Vector(NoKey, NoFallbackKey, ContextKeyOverflow, TooManyKeys, KeyTooLong)

  implicit val rw: ReadWriter[NoBlockOutcome] = readWriter
}

object CoverageOutcome extends WireEnumCompanion[CoverageOutcome]("CoverageOutcome") {
  val values: Vector[CoverageOutcome] = BlockDisposition.values ++ NoBlockOutcome.values

  implicit val rw: ReadWriter[CoverageOutcome] = readWriter
}

/** The status of one feature, in the precedence order of `candidate-features-v1` section 1:
  * NOT_APPLICABLE, then MISSING_LEFT, MISSING_RIGHT or MISSING_BOTH, then PRESENT. A value is
  * present exactly when the status is PRESENT. Adding a member needs a new schema version.
  */
sealed abstract class FeatureStatus(val wire: String) extends WireEnum

object FeatureStatus extends WireEnumCompanion[FeatureStatus]("FeatureStatus") {
  case object Present extends FeatureStatus("PRESENT")
  case object MissingLeft extends FeatureStatus("MISSING_LEFT")
  case object MissingRight extends FeatureStatus("MISSING_RIGHT")
  case object MissingBoth extends FeatureStatus("MISSING_BOTH")
  case object NotApplicable extends FeatureStatus("NOT_APPLICABLE")

  val values: Vector[FeatureStatus] =
    Vector(Present, MissingLeft, MissingRight, MissingBoth, NotApplicable)

  implicit val rw: ReadWriter[FeatureStatus] = readWriter
}

/** The rules shared by the C1 records. */
object CandidateRules {

  /** The two subject kinds a candidate record may carry. */
  def isCandidateKind(kind: SourceSubjectKind): Boolean =
    kind == SourceSubjectKind.Work || kind == SourceSubjectKind.Mention

  def candidateKind(e: Errors, path: String, kind: SourceSubjectKind): Unit =
    if (kind == null) e.add(path, "must not be null")
    else e.when(!isCandidateKind(kind), path, "must be WORK or MENTION, got " + kind.wire)

  def blockingLabel(e: Errors, path: String, label: String): Unit =
    if (label == null) e.add(path, "must not be null")
    else
      e.when(
        !BlockingPolicy.supported.contains(label),
        path,
        "unsupported blocking label; supported: " + BlockingPolicy.supported
          .mkString("[", ", ", "]")
      )

  def featureLabel(e: Errors, path: String, label: String): Unit =
    if (label == null) e.add(path, "must not be null")
    else
      e.when(
        !CandidateFeatures.supported.contains(label),
        path,
        "unsupported feature label; supported: " +
          CandidateFeatures.supported.mkString("[", ", ", "]")
      )

  /** The label pair rule (`candidate-features-v2` section 10): a record that carries both labels
    * carries one of `CandidateFeatures.labelPairs`. Checked only when both labels are supported, so
    * an unsupported label is reported once, by its own allowlist check.
    */
  def labelPair(e: Errors, blockingPolicyVersion: String, featureSetVersion: String): Unit =
    if (
      blockingPolicyVersion != null && featureSetVersion != null &&
      BlockingPolicy.supported.contains(blockingPolicyVersion) &&
      CandidateFeatures.supported.contains(featureSetVersion)
    )
      e.when(
        !CandidateFeatures.isLabelPair(blockingPolicyVersion, featureSetVersion),
        "featureSetVersion",
        "the label pair (" + blockingPolicyVersion + ", " + featureSetVersion +
          ") is not allowed; allowed: " + CandidateFeatures.labelPairs.mkString("[", ", ", "]")
      )

  /** Label scoping (`blocking-key-v2` sections 3 and 7): the family must be one of the record's own
    * label's families. Checked only for a supported label.
    */
  def familyOfLabel(e: Errors, blockingPolicyVersion: String, family: BlockingFamily): Unit =
    if (
      family != null && blockingPolicyVersion != null &&
      BlockingPolicy.supported.contains(blockingPolicyVersion)
    )
      e.when(
        !BlockingFamily.belongsTo(blockingPolicyVersion, family),
        "family",
        family.wire + " is not a family of " + blockingPolicyVersion
      )

  /** The provenance version rule: `policyVersion` is the record's blocking label, and no model or
    * prompt takes part.
    */
  def versionRules(e: Errors, provenance: Provenance, blockingPolicyVersion: String): Unit =
    if (provenance != null) {
      e.when(
        provenance.policyVersion == null ||
          !provenance.policyVersion.contains(blockingPolicyVersion),
        "provenance.policyVersion",
        "must equal blockingPolicyVersion: the blocking label that wrote this record"
      )
      e.when(
        provenance.modelVersion != null && provenance.modelVersion.isDefined,
        "provenance.modelVersion",
        "must be null: no model takes part in candidate generation"
      )
      e.when(
        provenance.promptVersion != null && provenance.promptVersion.isDefined,
        "provenance.promptVersion",
        "must be null: no prompt takes part in candidate generation"
      )
    }

  /** The single subject source: exactly one SourceRef of a dataset source, and no pointer. */
  def subjectSource(e: Errors, provenance: Provenance): Option[SourceRef] =
    SourceAssertionRules.singleSource(e, provenance)

  /** P1: one DBLP and one OpenAlex source. */
  def isCrossSource(a: SourceType, b: SourceType): Boolean =
    (a == SourceType.Dblp && b == SourceType.OpenAlex) ||
      (a == SourceType.OpenAlex && b == SourceType.Dblp)

  def isPairSource(t: SourceType): Boolean = t == SourceType.Dblp || t == SourceType.OpenAlex

  private[domain] def provenance(
      producer: String,
      sources: Vector[SourceRef],
      pointer: Option[String],
      runId: RunId,
      blockingPolicyVersion: String
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(
      producer,
      sources,
      pointer,
      runId,
      Some(blockingPolicyVersion),
      None,
      None,
      None
    )

  private[domain] def sequence[A](
      results: Vector[Either[Vector[ValidationError], A]]
  ): Either[Vector[ValidationError], Vector[A]] = {
    val errors = results.collect { case Left(es) => es }.flatten
    if (errors.nonEmpty) Left(errors) else Right(results.collect { case Right(a) => a })
  }

  private[domain] def ascending(values: Vector[String]): Boolean =
    UnsignedUtf8.isStrictlyAscending(values)
}

/** The SHA-256 digest of a sorted, distinct set of IDs, written `sha256:<64 hex>`. The preimage is
  * `IdHash.preimage(tag, "v1", ids)`, with the tag `scholarchain.candidate-block-members` over the
  * member subject IDs of a block and `scholarchain.match-candidate-blocks` over the block IDs of a
  * candidate. The [[Builder]] computes the same value one ID at a time, in bounded memory.
  */
object CandidateDigest {

  val BlockMembersTag: String = "scholarchain.candidate-block-members"
  val CandidateBlocksTag: String = "scholarchain.match-candidate-blocks"

  private val SchemeVersion = "v1"

  /** IDs must arrive in strictly ascending UnsignedUtf8 order, which also makes them distinct.
    * `result` ends the digest: a later `add` is refused.
    */
  final class Builder private[CandidateDigest] (tag: String) {
    private val digest = MessageDigest.getInstance("SHA-256")
    digest.update(IdHash.field(tag))
    digest.update(IdHash.field(SchemeVersion))
    private var last: String = null
    private var n: Long = 0L
    private var finished: String = null

    /** Adds one ID and returns the count so far, or a Left with the reason it was refused. */
    def add(id: String): Either[Vector[ValidationError], Long] =
      if (id == null) Left(Vector(ValidationError("$", "an ID must not be null")))
      else if (!Text.isToken(id)) Left(Vector(ValidationError("$", "an ID must be a token")))
      else if (finished != null)
        Left(Vector(ValidationError("$", "the digest is already finished")))
      else if (last != null && UnsignedUtf8.compare(last, id) >= 0)
        Left(
          Vector(ValidationError("$", "IDs must be added in strictly ascending UnsignedUtf8 order"))
        )
      else {
        digest.update(IdHash.field(id))
        last = id
        n += 1
        Right(n)
      }

    def count: Long = n

    def result: String = {
      if (finished == null) finished = "sha256:" + IdHash.hex(digest.digest())
      finished
    }
  }

  def blockMembersBuilder(): Builder = new Builder(BlockMembersTag)

  def candidateBlocksBuilder(): Builder = new Builder(CandidateBlocksTag)

  private def of(builder: Builder, ids: Vector[String]): Either[Vector[ValidationError], String] =
    if (ids == null || ids.exists(_ == null))
      Left(Vector(ValidationError("$", "IDs must not be null")))
    else if (ids.exists(id => !Text.isToken(id)))
      Left(Vector(ValidationError("$", "every ID must be a token")))
    else {
      UnsignedUtf8.sorted(ids.distinct).foreach(id => builder.add(id))
      Right(builder.result)
    }

  /** The member digest of a block over its subject IDs, which are sorted and made distinct first.
    */
  def blockMembers(subjectIds: Vector[String]): Either[Vector[ValidationError], String] =
    of(blockMembersBuilder(), subjectIds)

  /** The block digest of a candidate over its block IDs, sorted and made distinct first. */
  def candidateBlocks(blockIds: Vector[CandidateBlockId]): Either[Vector[ValidationError], String] =
    if (blockIds == null || blockIds.exists(_ == null))
      Left(Vector(ValidationError("$", "block IDs must not be null")))
    else of(candidateBlocksBuilder(), blockIds.map(_.value))
}

/** The number of members of one source type in a block. A nested value with no schema version. */
sealed abstract case class CandidateSourceCount(sourceType: SourceType, count: Long)

object CandidateSourceCount extends ValueCodec[CandidateSourceCount] {
  val typeName = "CandidateSourceCount"

  def create(
      sourceType: SourceType,
      count: Long
  ): Either[Vector[ValidationError], CandidateSourceCount] =
    Validated.build[CandidateSourceCount](new CandidateSourceCount(sourceType, count) {})(validate)

  def validate(v: CandidateSourceCount): Vector[ValidationError] = {
    val e = new Errors
    ExactIdentifierRules.datasetSource(e, "sourceType", v.sourceType)
    e.count("count", v.count)
    e.when(v.count < 1L, "count", "must be at least 1")
    e.result
  }

  protected def encodeFields(v: CandidateSourceCount): Vector[(String, WireValue)] =
    Vector("sourceType" -> Enc.str(v.sourceType.wire), "count" -> Enc.long(v.count))

  protected def decodeFields(r: ObjReader): CandidateSourceCount = {
    val sourceType = r.enumValue("sourceType", SourceType)
    val count = r.long("count")
    r.finish()
    built(r)(create(sourceType, count))
  }
}

/** One listed member of an inline block: a subject and the source record it belongs to. */
sealed abstract case class CandidateBlockMember(subjectId: String, source: SourceRef)

object CandidateBlockMember extends ValueCodec[CandidateBlockMember] {
  val typeName = "CandidateBlockMember"

  def create(
      subjectId: String,
      source: SourceRef
  ): Either[Vector[ValidationError], CandidateBlockMember] =
    Validated.build[CandidateBlockMember](new CandidateBlockMember(subjectId, source) {})(validate)

  def validate(v: CandidateBlockMember): Vector[ValidationError] = {
    val e = new Errors
    e.token("subjectId", v.subjectId)
    if (v.source == null) e.add("source", "must not be null")
    else ExactIdentifierRules.datasetSource(e, "source.sourceType", v.source.sourceType)
    e.result
  }

  protected def encodeFields(v: CandidateBlockMember): Vector[(String, WireValue)] =
    Vector("subjectId" -> Enc.str(v.subjectId), "source" -> SourceRef.toWire(v.source))

  protected def decodeFields(r: ObjReader): CandidateBlockMember = {
    val subjectId = r.string("subjectId")
    val source = r.record("source", SourceRef)
    r.finish()
    built(r)(create(subjectId, source))
  }
}

/** One blocking key of `blocking-key-v1` and its members. Candidate generation only; not identity,
  * not a match: a block is a set of records worth comparing, never a cluster.
  *
  *   - `blockId = cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`.
  *   - `subjectKind` is the family's kind; `0 <= level <= lastLevel(family)`; `keyText` has the
  *     layout of (family, level) (`BlockingPolicy.rootKeyText` has a value).
  *   - `rootBlockId` is present exactly when `level >= 1`, and equals the `cbk1` of the level-0 key
  *     text `rootKeyText(family, level, keyText)`.
  *   - `memberCount >= 1`; `oversize == memberCount > maxBlockSize`; `disposition` is
  *     `BlockDisposition.of(family, level, memberCount, maxBlockSize)`.
  *   - `sourceCounts` are sorted by source type, each at least 1, and sum to `memberCount`.
  *   - `exactGroupId` may be present only for RX, RW and WX (policy section 13).
  *   - Not oversize: `members` is complete and strictly ascending by `subjectId`, each subject
  *     bound to its source; `sourceCounts` equal the members' counts; `memberDigest` is recomputed;
  *     `provenance.sources` is exactly the distinct member sources, sorted, with no pointer.
  *   - Oversize: `members = []`, `provenance.sources = []`, `provenance.sourcesPointer =
  *     coverage-by-block:<blockId>`, which resolves to the membership coverage lines, and the
  *     digest is streamed over exactly `memberCount` subject IDs. Members are never truncated.
  */
sealed abstract case class CandidateBlock(
    blockId: CandidateBlockId,
    blockingPolicyVersion: String,
    subjectKind: SourceSubjectKind,
    family: BlockingFamily,
    level: Int,
    rootBlockId: Option[CandidateBlockId],
    keyText: String,
    memberCount: Long,
    sourceCounts: Vector[CandidateSourceCount],
    maxBlockSize: Int,
    oversize: Boolean,
    disposition: BlockDisposition,
    exactGroupId: Option[ExactGroupId],
    memberDigest: String,
    members: Vector[CandidateBlockMember],
    provenance: Provenance
) {
  def schemaVersion: String = CandidateBlock.schemaVersion
}

object CandidateBlock extends WireCodec[CandidateBlock] {
  val typeName = "CandidateBlock"
  val schemaVersion = "candidate-block-v1"

  /** The pointer prefix of an oversize block. */
  val PointerPrefix: String = "coverage-by-block:"

  def create(
      blockId: CandidateBlockId,
      blockingPolicyVersion: String,
      subjectKind: SourceSubjectKind,
      family: BlockingFamily,
      level: Int,
      rootBlockId: Option[CandidateBlockId],
      keyText: String,
      memberCount: Long,
      sourceCounts: Vector[CandidateSourceCount],
      maxBlockSize: Int,
      oversize: Boolean,
      disposition: BlockDisposition,
      exactGroupId: Option[ExactGroupId],
      memberDigest: String,
      members: Vector[CandidateBlockMember],
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateBlock] =
    Validated.build[CandidateBlock](
      new CandidateBlock(
        blockId,
        blockingPolicyVersion,
        subjectKind,
        family,
        level,
        rootBlockId,
        keyText,
        memberCount,
        sourceCounts,
        maxBlockSize,
        oversize,
        disposition,
        exactGroupId,
        memberDigest,
        members,
        provenance
      ) {}
    )(validate)

  /** `cbk1` of the level-0 root of (family, level, keyText), or None at level 0. */
  def rootBlockIdOf(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], Option[CandidateBlockId]] =
    if (family == null) Left(Vector(ValidationError("family", "must not be null")))
    else if (level == 0) Right(None)
    else
      BlockingPolicy
        .rootKeyText(blockingPolicyVersion, family, level, keyText)
        .flatMap(root =>
          StableIds.candidateBlockId(blockingPolicyVersion, family.subjectKind, family, 0, root)
        )
        .map(Some(_))

  /** The source counts of `sources`, sorted by source-type wire value. */
  def countsOf(
      sources: Vector[SourceRef]
  ): Either[Vector[ValidationError], Vector[CandidateSourceCount]] =
    CandidateRules.sequence(
      UnsignedUtf8
        .sorted(sources.map(_.sourceType.wire).distinct)
        .map(w =>
          CandidateSourceCount.create(
            SourceType.fromWire(w).orNull,
            sources.count(_.sourceType.wire == w).toLong
          )
        )
    )

  private def build(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String,
      memberCount: Long,
      sourceCounts: Vector[CandidateSourceCount],
      maxBlockSize: Int,
      exactGroupId: Option[ExactGroupId],
      memberDigest: String,
      members: Vector[CandidateBlockMember],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateBlock] =
    if (family == null) Left(Vector(ValidationError("family", "must not be null")))
    else
      for {
        id <- StableIds.candidateBlockId(
          blockingPolicyVersion,
          family.subjectKind,
          family,
          level,
          keyText
        )
        root <- rootBlockIdOf(blockingPolicyVersion, family, level, keyText)
        over = memberCount > maxBlockSize
        prov <-
          if (over)
            CandidateRules.provenance(
              producer,
              Vector(),
              Some(PointerPrefix + id.value),
              runId,
              blockingPolicyVersion
            )
          else
            CandidateRules.provenance(
              producer,
              ExactIdentifierRules.sortedSources(members.map(_.source)),
              None,
              runId,
              blockingPolicyVersion
            )
        block <- create(
          id,
          blockingPolicyVersion,
          family.subjectKind,
          family,
          level,
          root,
          keyText,
          memberCount,
          sourceCounts,
          maxBlockSize,
          over,
          BlockDisposition.of(family, level, memberCount, maxBlockSize),
          exactGroupId,
          memberDigest,
          if (over) Vector() else members,
          prov
        )
      } yield block

  /** The block of one key from its complete member list. Above `maxBlockSize` members the block is
    * oversize and lists none; the digest and the counts still cover every member.
    */
  def fromMembers(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String,
      members: Vector[CandidateBlockMember],
      maxBlockSize: Int,
      exactGroupId: Option[ExactGroupId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateBlock] =
    if (members == null || members.exists(_ == null))
      Left(Vector(ValidationError("members", "must not be null or contain null")))
    else {
      val sorted = members.distinct.sortBy(_.subjectId)(UnsignedUtf8.ordering)
      for {
        digest <- CandidateDigest.blockMembers(sorted.map(_.subjectId))
        counts <- countsOf(sorted.map(_.source))
        block <- build(
          blockingPolicyVersion,
          family,
          level,
          keyText,
          sorted.size.toLong,
          counts,
          maxBlockSize,
          exactGroupId,
          digest,
          sorted,
          producer,
          runId
        )
      } yield block
    }

  /** An oversize block from streamed counts and a streamed digest (CandidateDigest.Builder). */
  def oversize(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String,
      memberCount: Long,
      sourceCounts: Vector[CandidateSourceCount],
      memberDigest: String,
      maxBlockSize: Int,
      exactGroupId: Option[ExactGroupId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateBlock] =
    if (memberCount <= maxBlockSize)
      Left(
        Vector(
          ValidationError("memberCount", "an oversize block has more than maxBlockSize members")
        )
      )
    else
      build(
        blockingPolicyVersion,
        family,
        level,
        keyText,
        memberCount,
        sourceCounts,
        maxBlockSize,
        exactGroupId,
        memberDigest,
        Vector(),
        producer,
        runId
      )

  def validate(v: CandidateBlock): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.blockId == null, "blockId", "must not be null")
    CandidateRules.blockingLabel(e, "blockingPolicyVersion", v.blockingPolicyVersion)
    CandidateRules.candidateKind(e, "subjectKind", v.subjectKind)
    e.when(v.family == null, "family", "must not be null")
    CandidateRules.familyOfLabel(e, v.blockingPolicyVersion, v.family)
    if (v.family != null && v.subjectKind != null)
      e.when(
        v.family.subjectKind != v.subjectKind,
        "subjectKind",
        "must be " + v.family.subjectKind.wire + " for family " + v.family.wire
      )
    if (v.family != null)
      e.when(
        v.level < 0 || v.level > v.family.lastLevel,
        "level",
        "must be between 0 and " + v.family.lastLevel + " for family " + v.family.wire
      )
    e.when(v.rootBlockId == null, "rootBlockId", "must not be null")
    e.text("keyText", v.keyText)
    e.count("memberCount", v.memberCount)
    e.when(v.memberCount < 1L, "memberCount", "a block has at least 1 member")
    e.when(v.sourceCounts == null, "sourceCounts", "must not be null")
    e.when(v.maxBlockSize < 1, "maxBlockSize", "must be at least 1, got " + v.maxBlockSize)
    e.when(
      v.oversize != (v.memberCount > v.maxBlockSize),
      "oversize",
      "must be true exactly when memberCount exceeds maxBlockSize"
    )
    e.when(v.disposition == null, "disposition", "must not be null")
    e.when(v.exactGroupId == null, "exactGroupId", "must not be null")
    if (v.family != null && v.exactGroupId != null)
      e.when(
        v.exactGroupId.isDefined && !BlockingFamily.citesExactGroup(v.family),
        "exactGroupId",
        "must be null for family " + v.family.wire + ": only RX, RW and WX cite a J04 group"
      )
    e.textHash("memberDigest", v.memberDigest)
    e.when(v.members == null, "members", "must not be null")
    if (v.members != null) e.distinct("members", v.members)
    if (v.sourceCounts != null) e.distinct("sourceCounts", v.sourceCounts)
    e.when(v.provenance == null, "provenance", "is required")
    if (v.blockingPolicyVersion != null)
      CandidateRules.versionRules(e, v.provenance, v.blockingPolicyVersion)
    if (e.result.isEmpty) {
      e.when(
        v.disposition != BlockDisposition.of(v.family, v.level, v.memberCount, v.maxBlockSize),
        "disposition",
        "must be " + BlockDisposition.of(v.family, v.level, v.memberCount, v.maxBlockSize).wire +
          " for memberCount " + v.memberCount + ", maxBlockSize " + v.maxBlockSize + ", level " +
          v.level + " of family " + v.family.wire
      )
      e.when(
        !CandidateRules.ascending(v.sourceCounts.map(_.sourceType.wire)),
        "sourceCounts",
        "must be strictly ascending by source type"
      )
      e.when(
        v.sourceCounts.map(_.count).sum != v.memberCount,
        "sourceCounts",
        "must sum to memberCount"
      )
      BlockingPolicy.rootKeyText(v.blockingPolicyVersion, v.family, v.level, v.keyText) match {
        case Left(errors) => e.addAll("keyText", errors.map(x => ValidationError("$", x.message)))
        case Right(_)     =>
          rootBlockIdOf(v.blockingPolicyVersion, v.family, v.level, v.keyText) match {
            case Right(expected) =>
              e.when(
                expected != v.rootBlockId,
                "rootBlockId",
                if (v.level == 0) "must be null at level 0"
                else
                  "must be the cbk1 of rootKeyText(family, level, keyText) at level 0; expected " +
                    expected.map(_.value).getOrElse("null")
              )
            case Left(errors) => e.addAll("rootBlockId", errors)
          }
      }
      if (v.oversize) {
        e.when(v.members.nonEmpty, "members", "must be empty when the block is oversize")
        e.when(
          v.provenance.sources.nonEmpty,
          "provenance.sources",
          "must be empty when the block is oversize"
        )
        e.when(
          !v.provenance.sourcesPointer.contains(PointerPrefix + v.blockId.value),
          "provenance.sourcesPointer",
          "must be " + PointerPrefix + v.blockId.value + " when the block is oversize"
        )
      } else {
        e.when(
          v.members.size.toLong != v.memberCount,
          "members",
          "must list exactly memberCount subjects when the block is not oversize"
        )
        e.when(
          !CandidateRules.ascending(v.members.map(_.subjectId)),
          "members",
          "must be strictly ascending by subjectId under UnsignedUtf8"
        )
        v.members.zipWithIndex.foreach { case (m, i) =>
          SourceAssertionRules
            .subjectProblem(v.subjectKind, m.subjectId, Some(m.source))
            .foreach(msg => e.add("members[" + i + "].subjectId", msg))
        }
        countsOf(v.members.map(_.source)) match {
          case Right(counts) =>
            e.when(
              counts != v.sourceCounts,
              "sourceCounts",
              "must equal the members' counts per source type"
            )
          case Left(errors) => e.addAll("sourceCounts", errors)
        }
        e.when(
          v.provenance.sourcesPointer.isDefined,
          "provenance.sourcesPointer",
          "must be null when the block is not oversize"
        )
        e.when(
          v.provenance.sources != ExactIdentifierRules.sortedSources(v.members.map(_.source)),
          "provenance.sources",
          "must be exactly the distinct member sources, sorted by (sourceType, snapshot, recordId)"
        )
        CandidateDigest.blockMembers(v.members.map(_.subjectId)) match {
          case Right(d) =>
            e.when(
              d != v.memberDigest,
              "memberDigest",
              "does not match the digest of the member subject IDs; expected " + d
            )
          case Left(errors) => e.addAll("memberDigest", errors)
        }
      }
      StableIds.candidateBlockId(
        v.blockingPolicyVersion,
        v.subjectKind,
        v.family,
        v.level,
        v.keyText
      ) match {
        case Right(id) =>
          e.when(
            id != v.blockId,
            "blockId",
            "does not match cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText); expected " +
              id.value
          )
        case Left(errors) => e.addAll("blockId", errors)
      }
    }
    e.result
  }

  protected def encodeFields(v: CandidateBlock): Vector[(String, WireValue)] =
    Vector(
      "blockId" -> Enc.str(v.blockId.value),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "family" -> Enc.str(v.family.wire),
      "level" -> Enc.int(v.level),
      "rootBlockId" -> Enc.optional(v.rootBlockId)(x => Enc.str(x.value)),
      "keyText" -> Enc.str(v.keyText),
      "memberCount" -> Enc.long(v.memberCount),
      "sourceCounts" -> Enc.array(v.sourceCounts)(c => CandidateSourceCount.toWire(c)),
      "maxBlockSize" -> Enc.int(v.maxBlockSize),
      "oversize" -> Enc.bool(v.oversize),
      "disposition" -> Enc.str(v.disposition.wire),
      "exactGroupId" -> Enc.optional(v.exactGroupId)(x => Enc.str(x.value)),
      "memberDigest" -> Enc.str(v.memberDigest),
      "members" -> Enc.array(v.members)(m => CandidateBlockMember.toWire(m)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateBlock = {
    val blockId = r.id("blockId", CandidateBlockId)
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val family = r.enumValue("family", BlockingFamily.AllLabels)
    val level = r.int("level")
    val rootBlockId = r.optId("rootBlockId", CandidateBlockId)
    val keyText = r.string("keyText")
    val memberCount = r.long("memberCount")
    val sourceCounts = r.recordVector("sourceCounts", CandidateSourceCount)
    val maxBlockSize = r.int("maxBlockSize")
    val oversize = r.boolean("oversize")
    val disposition = r.enumValue("disposition", BlockDisposition)
    val exactGroupId = r.optId("exactGroupId", ExactGroupId)
    val memberDigest = r.string("memberDigest")
    val members = r.recordVector("members", CandidateBlockMember)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        blockId,
        blockingPolicyVersion,
        subjectKind,
        family,
        level,
        rootBlockId,
        keyText,
        memberCount,
        sourceCounts,
        maxBlockSize,
        oversize,
        disposition,
        exactGroupId,
        memberDigest,
        members,
        provenance
      )
    )
  }
}

/** One coverage line of `blocking-key-v1` section 11, for one (subject, family, level) the subject
  * reached. Candidate generation only; not identity, not a match.
  *
  *   - Membership line: `outcome` is the block's disposition, `blockId` is required and `keyCount`
  *     is null. One line per (subject, family, level, block).
  *   - No-block line: `outcome` is one of the five no-block outcomes, `blockId` is null and
  *     `keyCount` is 0 for NO_KEY and NO_FALLBACK_KEY, the number of keys produced (at least 2) for
  *     CONTEXT_KEY_OVERFLOW and TOO_MANY_KEYS, and the number of keys dropped (at least 1) for
  *     KEY_TOO_LONG. NO_KEY occurs only at level 0; NO_FALLBACK_KEY only at R1 level 2 and W3 level
  *     1; CONTEXT_KEY_OVERFLOW only at R1 level 2; TOO_MANY_KEYS for every family but R1.
  *   - `provenance` holds exactly the subject's SourceRef, no pointer, and `policyVersion =
  *     blockingPolicyVersion`; the subject is bound to that source.
  *   - No ID: the natural key is enough.
  */
sealed abstract case class CandidateCoverage(
    subjectKind: SourceSubjectKind,
    subjectId: String,
    family: BlockingFamily,
    level: Int,
    outcome: CoverageOutcome,
    blockId: Option[CandidateBlockId],
    keyCount: Option[Long],
    blockingPolicyVersion: String,
    provenance: Provenance
) {
  def schemaVersion: String = CandidateCoverage.schemaVersion

  /** The subject's single source record. */
  def source: SourceRef = provenance.sources.head
}

object CandidateCoverage extends WireCodec[CandidateCoverage] {
  val typeName = "CandidateCoverage"
  val schemaVersion = "candidate-coverage-v1"

  def create(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      family: BlockingFamily,
      level: Int,
      outcome: CoverageOutcome,
      blockId: Option[CandidateBlockId],
      keyCount: Option[Long],
      blockingPolicyVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateCoverage] =
    Validated.build[CandidateCoverage](
      new CandidateCoverage(
        subjectKind,
        subjectId,
        family,
        level,
        outcome,
        blockId,
        keyCount,
        blockingPolicyVersion,
        provenance
      ) {}
    )(validate)

  /** The membership line of a subject in `block`. */
  def membership(
      subjectId: String,
      source: SourceRef,
      block: CandidateBlock,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateCoverage] =
    if (block == null) Left(Vector(ValidationError("block", "must not be null")))
    else
      CandidateRules
        .provenance(producer, Vector(source), None, runId, block.blockingPolicyVersion)
        .flatMap(p =>
          create(
            block.subjectKind,
            subjectId,
            block.family,
            block.level,
            block.disposition,
            Some(block.blockId),
            None,
            block.blockingPolicyVersion,
            p
          )
        )

  /** The no-block line of a subject. */
  def noBlock(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      family: BlockingFamily,
      level: Int,
      outcome: NoBlockOutcome,
      keyCount: Long,
      blockingPolicyVersion: String,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateCoverage] =
    CandidateRules
      .provenance(producer, Vector(source), None, runId, blockingPolicyVersion)
      .flatMap(p =>
        create(
          subjectKind,
          subjectId,
          family,
          level,
          outcome,
          None,
          Some(keyCount),
          blockingPolicyVersion,
          p
        )
      )

  /** None when a no-block `outcome` may occur at (family, level) with `keyCount`. */
  def noBlockProblem(
      family: BlockingFamily,
      level: Int,
      outcome: NoBlockOutcome,
      keyCount: Long
  ): Option[(String, String)] =
    outcome match {
      case NoBlockOutcome.NoKey =>
        if (level != 0) Some(("outcome", "NO_KEY occurs only at level 0"))
        else if (keyCount != 0L) Some(("keyCount", "must be 0 for NO_KEY"))
        else None
      case NoBlockOutcome.NoFallbackKey =>
        if (
          !((family == BlockingFamily.R1 && level == 2) || (family == BlockingFamily.W3 && level == 1))
        ) Some(("outcome", "NO_FALLBACK_KEY occurs only at R1 level 2 and W3 level 1"))
        else if (keyCount != 0L) Some(("keyCount", "must be 0 for NO_FALLBACK_KEY"))
        else None
      case NoBlockOutcome.ContextKeyOverflow =>
        if (!(family == BlockingFamily.R1 && level == 2))
          Some(("outcome", "CONTEXT_KEY_OVERFLOW occurs only at R1 level 2"))
        else if (keyCount < 2L)
          Some(("keyCount", "must be the number of keys produced, above the cap of at least 1"))
        else None
      case NoBlockOutcome.TooManyKeys =>
        if (family == BlockingFamily.R1)
          Some(
            ("outcome", "TOO_MANY_KEYS does not apply to R1, whose bound is CONTEXT_KEY_OVERFLOW")
          )
        else if (keyCount < 2L)
          Some(("keyCount", "must be the number of keys produced, above a bound of at least 1"))
        else None
      case NoBlockOutcome.KeyTooLong =>
        if (keyCount < 1L) Some(("keyCount", "must be the number of keys dropped, at least 1"))
        else None
    }

  def validate(v: CandidateCoverage): Vector[ValidationError] = {
    val e = new Errors
    CandidateRules.candidateKind(e, "subjectKind", v.subjectKind)
    e.when(v.subjectId == null, "subjectId", "must not be null")
    e.when(v.family == null, "family", "must not be null")
    CandidateRules.familyOfLabel(e, v.blockingPolicyVersion, v.family)
    if (v.family != null && v.subjectKind != null)
      e.when(
        v.family.subjectKind != v.subjectKind,
        "subjectKind",
        "must be " + v.family.subjectKind.wire + " for family " + v.family.wire
      )
    if (v.family != null)
      e.when(
        v.level < 0 || v.level > v.family.lastLevel,
        "level",
        "must be between 0 and " + v.family.lastLevel + " for family " + v.family.wire
      )
    e.when(v.outcome == null, "outcome", "must not be null")
    e.when(v.blockId == null, "blockId", "must not be null")
    e.when(v.keyCount == null, "keyCount", "must not be null")
    if (v.keyCount != null) v.keyCount.foreach(k => e.count("keyCount", k))
    CandidateRules.blockingLabel(e, "blockingPolicyVersion", v.blockingPolicyVersion)
    e.when(v.provenance == null, "provenance", "is required")
    val source = CandidateRules.subjectSource(e, v.provenance)
    if (v.blockingPolicyVersion != null)
      CandidateRules.versionRules(e, v.provenance, v.blockingPolicyVersion)
    if (e.result.isEmpty) {
      SourceAssertionRules
        .subjectProblem(v.subjectKind, v.subjectId, source)
        .foreach(m => e.add("subjectId", m))
      v.outcome match {
        case d: BlockDisposition =>
          e.when(v.blockId.isEmpty, "blockId", "is required on a membership line")
          e.when(v.keyCount.isDefined, "keyCount", "must be null on a membership line")
          e.when(
            d == BlockDisposition.OversizeRekeyed && v.level >= v.family.lastLevel,
            "outcome",
            "OVERSIZE_REKEYED needs a level below the family's last level"
          )
          e.when(
            d == BlockDisposition.OversizeUnexpanded && v.level != v.family.lastLevel,
            "outcome",
            "OVERSIZE_UNEXPANDED occurs only at the family's last level"
          )
        case n: NoBlockOutcome =>
          e.when(v.blockId.isDefined, "blockId", "must be null on a no-block line")
          v.keyCount match {
            case None    => e.add("keyCount", "is required on a no-block line")
            case Some(k) =>
              noBlockProblem(v.family, v.level, n, k).foreach { case (p, m) => e.add(p, m) }
          }
      }
    }
    e.result
  }

  protected def encodeFields(v: CandidateCoverage): Vector[(String, WireValue)] =
    Vector(
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "family" -> Enc.str(v.family.wire),
      "level" -> Enc.int(v.level),
      "outcome" -> Enc.str(v.outcome.wire),
      "blockId" -> Enc.optional(v.blockId)(x => Enc.str(x.value)),
      "keyCount" -> Enc.optional(v.keyCount)(Enc.long),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateCoverage = {
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val family = r.enumValue("family", BlockingFamily.AllLabels)
    val level = r.int("level")
    val outcome = r.enumValue("outcome", CoverageOutcome)
    val blockId = r.optId("blockId", CandidateBlockId)
    val keyCount = r.value("keyCount") match {
      case WireValue.WNull => None
      case _               => Some(r.long("keyCount"))
    }
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        subjectKind,
        subjectId,
        family,
        level,
        outcome,
        blockId,
        keyCount,
        blockingPolicyVersion,
        provenance
      )
    )
  }
}

/** One feature of a candidate: `(name, status, value)`. `value` is a 64-bit integer present exactly
  * when `status` is PRESENT. A measured fact, never a score. The catalog rules (name, kind, allowed
  * statuses) are checked by the candidate that carries it.
  */
sealed abstract case class CandidateFeature(
    name: String,
    status: FeatureStatus,
    value: Option[Long]
)

object CandidateFeature extends ValueCodec[CandidateFeature] {
  val typeName = "CandidateFeature"

  def create(
      name: String,
      status: FeatureStatus,
      value: Option[Long]
  ): Either[Vector[ValidationError], CandidateFeature] =
    Validated.build[CandidateFeature](new CandidateFeature(name, status, value) {})(validate)

  def validate(v: CandidateFeature): Vector[ValidationError] = {
    val e = new Errors
    e.token("name", v.name)
    e.when(v.status == null, "status", "must not be null")
    e.when(v.value == null, "value", "must not be null")
    if (v.status != null && v.value != null) {
      e.when(
        v.status == FeatureStatus.Present && v.value.isEmpty,
        "value",
        "is required when the status is PRESENT"
      )
      e.when(
        v.status != FeatureStatus.Present && v.value.isDefined,
        "value",
        "must be null unless the status is PRESENT"
      )
      v.value.foreach(x => e.count("value", x))
    }
    e.result
  }

  protected def encodeFields(v: CandidateFeature): Vector[(String, WireValue)] =
    Vector(
      "name" -> Enc.str(v.name),
      "status" -> Enc.str(v.status.wire),
      "value" -> Enc.optional(v.value)(Enc.long)
    )

  protected def decodeFields(r: ObjReader): CandidateFeature = {
    val name = r.string("name")
    val status = r.enumValue("status", FeatureStatus)
    val value = r.value("value") match {
      case WireValue.WNull => None
      case _               => Some(r.long("value"))
    }
    r.finish()
    built(r)(create(name, status, value))
  }
}

/** Two cross-source records worth comparing: candidate generation only; not identity, not a match.
  * A candidate is never a decision, a score, a ranking or evidence of identity.
  *
  *   - `candidateId = mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot,
  *     right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`.
  *   - `leftId < rightId` strictly under UnsignedUtf8 (PairOrder); both parse for `subjectKind`
  *     (WORK or MENTION) and each is bound to its source (`left`, `right`).
  *   - P1: one side is DBLP and the other OpenAlex. `provenance.sources` is exactly {left, right},
  *     sorted; `provenance.policyVersion = blockingPolicyVersion`; no model or prompt.
  *   - `blockCount >= 1`. Inline form: `blockIds` lists all `blockCount` block IDs, strictly
  *     ascending, `blockDigest` is recomputed and there is no pointer. Pointer form:
  *     `blockIds = []` and `provenance.sourcesPointer = blocks-by-candidate:<candidateId>`, which
  *     resolves to the `candidate-block-link-v1` lines. Which form is required depends on the run
  *     parameter `maxInlineBlockIds` ([[MatchCandidate.formProblems]]): inline exactly when
  *     `blockCount <= maxInlineBlockIds`.
  *   - `exactGroupIds` and `exactConflictIds` are strictly ascending, may be empty and are always
  *     inline: `maxInlineBlockIds` does not bound them (14 A-6).
  *   - `features` is exactly the catalog of `featureSetVersion` for the kind, in name order, each
  *     with an allowed status and a value of the entry's kind.
  */
sealed abstract case class MatchCandidate(
    candidateId: MatchCandidateId,
    subjectKind: SourceSubjectKind,
    leftId: String,
    rightId: String,
    left: SourceRef,
    right: SourceRef,
    blockCount: Long,
    blockDigest: String,
    blockIds: Vector[CandidateBlockId],
    exactGroupIds: Vector[ExactGroupId],
    exactConflictIds: Vector[ExactConflictId],
    features: Vector[CandidateFeature],
    blockingPolicyVersion: String,
    featureSetVersion: String,
    provenance: Provenance
) {
  def schemaVersion: String = MatchCandidate.schemaVersion

  /** True for the pointer form, whose block IDs are in `candidate-block-link-v1` lines. */
  def isPointerForm: Boolean = blockIds.isEmpty
}

object MatchCandidate extends WireCodec[MatchCandidate] {
  val typeName = "MatchCandidate"
  val schemaVersion = "match-candidate-v1"

  /** The pointer prefix of a candidate whose block IDs are not inline. */
  val PointerPrefix: String = "blocks-by-candidate:"

  def create(
      candidateId: MatchCandidateId,
      subjectKind: SourceSubjectKind,
      leftId: String,
      rightId: String,
      left: SourceRef,
      right: SourceRef,
      blockCount: Long,
      blockDigest: String,
      blockIds: Vector[CandidateBlockId],
      exactGroupIds: Vector[ExactGroupId],
      exactConflictIds: Vector[ExactConflictId],
      features: Vector[CandidateFeature],
      blockingPolicyVersion: String,
      featureSetVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchCandidate] =
    Validated.build[MatchCandidate](
      new MatchCandidate(
        candidateId,
        subjectKind,
        leftId,
        rightId,
        left,
        right,
        blockCount,
        blockDigest,
        blockIds,
        exactGroupIds,
        exactConflictIds,
        features,
        blockingPolicyVersion,
        featureSetVersion,
        provenance
      ) {}
    )(validate)

  /** The candidate of two sides, in either order, with every block ID that produced the pair. The
    * features, `exactGroupIds` and `exactConflictIds` are computed from the sides. The form follows
    * `maxInlineBlockIds`. Both sides must carry equal `blockingPolicyVersion` and equal
    * `featureSetVersion` (`blocking-key-v2` section 16 D4); otherwise a Left.
    */
  def fromSides(
      a: CandidateSide,
      b: CandidateSide,
      blockIds: Vector[CandidateBlockId],
      maxInlineBlockIds: Int,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], MatchCandidate] =
    if (a == null || b == null) Left(Vector(ValidationError("$", "both sides are required")))
    else if (blockIds == null || blockIds.exists(_ == null))
      Left(Vector(ValidationError("blockIds", "must not be null or contain null")))
    else if (maxInlineBlockIds < 0)
      Left(Vector(ValidationError("maxInlineBlockIds", "must not be negative")))
    else if (
      a.blockingPolicyVersion != b.blockingPolicyVersion ||
      a.featureSetVersion != b.featureSetVersion
    )
      Left(
        Vector(
          ValidationError(
            "$",
            "both sides must carry the same blockingPolicyVersion and featureSetVersion"
          )
        )
      )
    else
      PairOrder.canonicalize(a.subjectId, b.subjectId).flatMap { case (first, _) =>
        val (left, right) = if (first == a.subjectId) (a, b) else (b, a)
        val sorted = UnsignedUtf8.sorted(blockIds.map(_.value).distinct)
        val ids = sorted.flatMap(v => CandidateBlockId.parse(v).toOption)
        val inline = ids.size <= maxInlineBlockIds
        for {
          features <- CandidateFeatures.compute(left, right)
          groups <- CandidateFeatures.exactGroupIds(left, right)
          digest <- CandidateDigest.candidateBlocks(ids)
          id <- StableIds.matchCandidateId(
            left.subjectKind,
            left.subjectId,
            right.subjectId,
            left.source,
            right.source,
            left.blockingPolicyVersion,
            left.featureSetVersion
          )
          prov <- CandidateRules.provenance(
            producer,
            ExactIdentifierRules.sortedSources(Vector(left.source, right.source)),
            if (inline) None else Some(PointerPrefix + id.value),
            runId,
            left.blockingPolicyVersion
          )
          candidate <- create(
            id,
            left.subjectKind,
            left.subjectId,
            right.subjectId,
            left.source,
            right.source,
            ids.size.toLong,
            digest,
            if (inline) ids else Vector(),
            groups,
            CandidateFeatures.exactConflictIds(left, right),
            features,
            left.blockingPolicyVersion,
            left.featureSetVersion,
            prov
          )
        } yield candidate
      }

  /** The form rule, a parameter of validation: inline exactly when `blockCount <=
    * maxInlineBlockIds`, pointer form otherwise.
    */
  def formProblems(v: MatchCandidate, maxInlineBlockIds: Int): Vector[ValidationError] =
    if (v == null) Vector(ValidationError("$", "must not be null"))
    else if (maxInlineBlockIds < 0)
      Vector(ValidationError("maxInlineBlockIds", "must not be negative"))
    else if (v.blockCount <= maxInlineBlockIds && v.isPointerForm)
      Vector(
        ValidationError(
          "blockIds",
          "must list the block IDs inline: blockCount " + v.blockCount + " is at most maxInlineBlockIds " +
            maxInlineBlockIds
        )
      )
    else if (v.blockCount > maxInlineBlockIds && !v.isPointerForm)
      Vector(
        ValidationError(
          "blockIds",
          "must be empty with a blocks-by-candidate pointer: blockCount " + v.blockCount +
            " exceeds maxInlineBlockIds " + maxInlineBlockIds
        )
      )
    else Vector.empty

  /** None when `features` is exactly the catalog of (featureSetVersion, kind), otherwise the
    * reasons: names in catalog order, allowed statuses and values of each entry's kind.
    */
  def featureProblems(
      featureSetVersion: String,
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature]
  ): Vector[ValidationError] =
    CandidateFeatures.catalog(featureSetVersion, kind) match {
      case None          => Vector(ValidationError("featureSetVersion", "has no catalog"))
      case Some(catalog) =>
        val e = new Errors
        e.when(
          features.map(_.name) != catalog.map(_.name),
          "features",
          "must be exactly the " + catalog.size + " entries of the " + featureSetVersion + " " +
            kind.wire + " catalog, in name order"
        )
        features.zip(catalog).zipWithIndex.foreach { case ((f, spec), i) =>
          if (f.name == spec.name) {
            e.when(
              !spec.allowed.contains(f.status),
              "features[" + i + "].status",
              f.status.wire + " is not allowed for " + spec.name + "; allowed: " +
                spec.allowed.map(_.wire).mkString("[", ", ", "]")
            )
            f.value.foreach(x =>
              FeatureKind
                .valueProblem(spec.kind, x)
                .foreach(m => e.add("features[" + i + "].value", m))
            )
          }
        }
        e.result
    }

  def validate(v: MatchCandidate): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.candidateId == null, "candidateId", "must not be null")
    CandidateRules.candidateKind(e, "subjectKind", v.subjectKind)
    e.when(v.leftId == null, "leftId", "must not be null")
    e.when(v.rightId == null, "rightId", "must not be null")
    if (v.left == null) e.add("left", "must not be null")
    else
      e.when(
        !CandidateRules.isPairSource(v.left.sourceType),
        "left.sourceType",
        "must be DBLP or OPENALEX"
      )
    if (v.right == null) e.add("right", "must not be null")
    else
      e.when(
        !CandidateRules.isPairSource(v.right.sourceType),
        "right.sourceType",
        "must be DBLP or OPENALEX"
      )
    if (v.left != null && v.right != null)
      e.when(
        !CandidateRules.isCrossSource(v.left.sourceType, v.right.sourceType),
        "right.sourceType",
        "P1: a candidate is cross-source only, one DBLP and one OpenAlex member"
      )
    e.count("blockCount", v.blockCount)
    e.when(v.blockCount < 1L, "blockCount", "a candidate cites at least one block")
    e.textHash("blockDigest", v.blockDigest)
    e.when(v.blockIds == null, "blockIds", "must not be null")
    e.when(v.exactGroupIds == null, "exactGroupIds", "must not be null")
    e.when(v.exactConflictIds == null, "exactConflictIds", "must not be null")
    e.when(v.features == null, "features", "must not be null")
    if (v.blockIds != null) e.distinct("blockIds", v.blockIds)
    if (v.exactGroupIds != null) e.distinct("exactGroupIds", v.exactGroupIds)
    if (v.exactConflictIds != null) e.distinct("exactConflictIds", v.exactConflictIds)
    if (v.features != null) e.distinct("features", v.features)
    CandidateRules.blockingLabel(e, "blockingPolicyVersion", v.blockingPolicyVersion)
    CandidateRules.featureLabel(e, "featureSetVersion", v.featureSetVersion)
    CandidateRules.labelPair(e, v.blockingPolicyVersion, v.featureSetVersion)
    e.when(v.provenance == null, "provenance", "is required")
    if (v.blockingPolicyVersion != null)
      CandidateRules.versionRules(e, v.provenance, v.blockingPolicyVersion)
    if (e.result.isEmpty) {
      val leftProblem = SourceAssertionRules.subjectProblem(v.subjectKind, v.leftId, Some(v.left))
      val rightProblem =
        SourceAssertionRules.subjectProblem(v.subjectKind, v.rightId, Some(v.right))
      leftProblem.foreach(m => e.add("leftId", m))
      rightProblem.foreach(m => e.add("rightId", m))
      if (leftProblem.isEmpty && rightProblem.isEmpty)
        PairOrder.problem(v.leftId, v.rightId).foreach(m => e.add("rightId", m))
      e.when(
        v.provenance.sources != ExactIdentifierRules.sortedSources(Vector(v.left, v.right)),
        "provenance.sources",
        "must be exactly {left, right}, sorted by (sourceType, snapshot, recordId)"
      )
      e.when(
        !ExactIdentifierRules.idsAscending(v.exactGroupIds),
        "exactGroupIds",
        "must be strictly ascending under UnsignedUtf8"
      )
      e.when(
        !ExactIdentifierRules.idsAscending(v.exactConflictIds),
        "exactConflictIds",
        "must be strictly ascending under UnsignedUtf8"
      )
      if (v.isPointerForm) {
        e.when(
          v.candidateId != null &&
            !v.provenance.sourcesPointer.contains(PointerPrefix + v.candidateId.value),
          "provenance.sourcesPointer",
          "must be " + PointerPrefix + v.candidateId.value + " when blockIds is empty"
        )
      } else {
        e.when(
          v.blockIds.size.toLong != v.blockCount,
          "blockIds",
          "must list exactly blockCount block IDs in the inline form"
        )
        e.when(
          !ExactIdentifierRules.idsAscending(v.blockIds),
          "blockIds",
          "must be strictly ascending under UnsignedUtf8"
        )
        e.when(
          v.provenance.sourcesPointer.isDefined,
          "provenance.sourcesPointer",
          "must be null in the inline form"
        )
        CandidateDigest.candidateBlocks(v.blockIds) match {
          case Right(d) =>
            e.when(
              d != v.blockDigest,
              "blockDigest",
              "does not match the digest of the block IDs; expected " + d
            )
          case Left(errors) => e.addAll("blockDigest", errors)
        }
      }
      featureProblems(v.featureSetVersion, v.subjectKind, v.features).foreach(x =>
        e.add(x.path, x.message)
      )
      if (leftProblem.isEmpty && rightProblem.isEmpty)
        StableIds.matchCandidateId(
          v.subjectKind,
          v.leftId,
          v.rightId,
          v.left,
          v.right,
          v.blockingPolicyVersion,
          v.featureSetVersion
        ) match {
          case Right(id) =>
            e.when(
              id != v.candidateId,
              "candidateId",
              "does not match mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion); expected " +
                id.value
            )
          case Left(errors) => e.addAll("candidateId", errors)
        }
    }
    e.result
  }

  protected def encodeFields(v: MatchCandidate): Vector[(String, WireValue)] =
    Vector(
      "candidateId" -> Enc.str(v.candidateId.value),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "leftId" -> Enc.str(v.leftId),
      "rightId" -> Enc.str(v.rightId),
      "left" -> SourceRef.toWire(v.left),
      "right" -> SourceRef.toWire(v.right),
      "blockCount" -> Enc.long(v.blockCount),
      "blockDigest" -> Enc.str(v.blockDigest),
      "blockIds" -> Enc.ids(v.blockIds),
      "exactGroupIds" -> Enc.ids(v.exactGroupIds),
      "exactConflictIds" -> Enc.ids(v.exactConflictIds),
      "features" -> Enc.array(v.features)(f => CandidateFeature.toWire(f)),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "featureSetVersion" -> Enc.str(v.featureSetVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): MatchCandidate = {
    val candidateId = r.id("candidateId", MatchCandidateId)
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val leftId = r.string("leftId")
    val rightId = r.string("rightId")
    val left = r.record("left", SourceRef)
    val right = r.record("right", SourceRef)
    val blockCount = r.long("blockCount")
    val blockDigest = r.string("blockDigest")
    val blockIds = r.idVector("blockIds", CandidateBlockId)
    val exactGroupIds = r.idVector("exactGroupIds", ExactGroupId)
    val exactConflictIds = r.idVector("exactConflictIds", ExactConflictId)
    val features = r.recordVector("features", CandidateFeature)
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val featureSetVersion = r.string("featureSetVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        candidateId,
        subjectKind,
        leftId,
        rightId,
        left,
        right,
        blockCount,
        blockDigest,
        blockIds,
        exactGroupIds,
        exactConflictIds,
        features,
        blockingPolicyVersion,
        featureSetVersion,
        provenance
      )
    )
  }
}

/** One block cited by a pointer-form candidate. The natural key is (candidateId, blockId), and the
  * lines are sorted by it. `provenance.sources` is exactly the candidate's two sources, sorted: one
  * DBLP and one OpenAlex. Candidate generation only; not identity, not a match.
  */
sealed abstract case class CandidateBlockLink(
    candidateId: MatchCandidateId,
    blockId: CandidateBlockId,
    family: BlockingFamily,
    level: Int,
    provenance: Provenance
) {
  def schemaVersion: String = CandidateBlockLink.schemaVersion
}

object CandidateBlockLink extends WireCodec[CandidateBlockLink] {
  val typeName = "CandidateBlockLink"
  val schemaVersion = "candidate-block-link-v1"

  def create(
      candidateId: MatchCandidateId,
      blockId: CandidateBlockId,
      family: BlockingFamily,
      level: Int,
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateBlockLink] =
    Validated.build[CandidateBlockLink](
      new CandidateBlockLink(candidateId, blockId, family, level, provenance) {}
    )(validate)

  /** The link of `candidate` to one of its blocks. */
  def of(
      candidate: MatchCandidate,
      blockId: CandidateBlockId,
      family: BlockingFamily,
      level: Int,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateBlockLink] =
    if (candidate == null) Left(Vector(ValidationError("candidate", "must not be null")))
    else
      CandidateRules
        .provenance(
          producer,
          candidate.provenance.sources,
          None,
          runId,
          candidate.blockingPolicyVersion
        )
        .flatMap(p => create(candidate.candidateId, blockId, family, level, p))

  def validate(v: CandidateBlockLink): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.candidateId == null, "candidateId", "must not be null")
    e.when(v.blockId == null, "blockId", "must not be null")
    e.when(v.family == null, "family", "must not be null")
    if (v.family != null)
      e.when(
        v.level < 0 || v.level > v.family.lastLevel,
        "level",
        "must be between 0 and " + v.family.lastLevel + " for family " + v.family.wire
      )
    e.when(v.provenance == null, "provenance", "is required")
    if (v.provenance != null) {
      val label = v.provenance.policyVersion
      if (label == null || label.isEmpty)
        e.add("provenance.policyVersion", "is required: the blocking label")
      else {
        CandidateRules.blockingLabel(e, "provenance.policyVersion", label.get)
        CandidateRules.familyOfLabel(e, label.get, v.family)
        CandidateRules.versionRules(e, v.provenance, label.get)
      }
      e.when(
        v.provenance.sourcesPointer.isDefined,
        "provenance.sourcesPointer",
        "must be null: a link lists the candidate's two sources"
      )
      val sources = v.provenance.sources
      e.when(
        sources.size != 2 || !CandidateRules
          .isCrossSource(sources(0).sourceType, sources(1).sourceType),
        "provenance.sources",
        "must be the candidate's two sources: one DBLP and one OpenAlex"
      )
      if (sources.size == 2)
        e.when(
          sources != ExactIdentifierRules.sortedSources(sources),
          "provenance.sources",
          "must be sorted by (sourceType, snapshot, recordId)"
        )
    }
    e.result
  }

  protected def encodeFields(v: CandidateBlockLink): Vector[(String, WireValue)] =
    Vector(
      "candidateId" -> Enc.str(v.candidateId.value),
      "blockId" -> Enc.str(v.blockId.value),
      "family" -> Enc.str(v.family.wire),
      "level" -> Enc.int(v.level),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateBlockLink = {
    val candidateId = r.id("candidateId", MatchCandidateId)
    val blockId = r.id("blockId", CandidateBlockId)
    val family = r.enumValue("family", BlockingFamily.AllLabels)
    val level = r.int("level")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(candidateId, blockId, family, level, provenance))
  }
}

/** The P2 record of one mention whose distinct cross-source partners exceed the per-mention cap.
  * Candidate generation only; not identity, not a match.
  *
  * What it means (19 P2): every candidate with this mention on either side, and that candidate's
  * links, is WITHHELD: it is not published in `candidates` or `links`, and it remains only in the
  * run's internal staged outputs, which no consumer gate exposes. Withheld candidates are NOT
  * negative match decisions: a withheld pair says nothing about whether two records refer to one
  * entity. The cap REDUCES PUBLISHED COVERAGE, for this mention and for its partners. It is NOT
  * TOP-K: there is no ranking and nothing is kept in part. It is NOT A RESOURCE BOUND: output
  * growth is bounded by other limits, and the run succeeds.
  *
  *   - `subjectKind` is MENTION (works have no cap); `subjectId` is a mention ID; `source` is its
  *     DBLP or OpenAlex record and `provenance.sources` is exactly [source].
  *   - `distinctCandidates` counts the distinct cross-source partners after deduplication across
  *     blocks and before any withholding, and exceeds `cap` (`blockingMaxCandidatesPerMention`).
  *   - `withheldPairs` counts the candidates withheld because of this mention. One candidate exists
  *     per distinct partner and every one is withheld, so it equals `distinctCandidates`.
  */
sealed abstract case class CandidateOverflow(
    subjectKind: SourceSubjectKind,
    subjectId: String,
    source: SourceRef,
    distinctCandidates: Long,
    cap: Int,
    withheldPairs: Long,
    blockingPolicyVersion: String,
    featureSetVersion: String,
    provenance: Provenance
) {
  def schemaVersion: String = CandidateOverflow.schemaVersion
}

object CandidateOverflow extends WireCodec[CandidateOverflow] {
  val typeName = "CandidateOverflow"
  val schemaVersion = "candidate-overflow-v1"

  def create(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      distinctCandidates: Long,
      cap: Int,
      withheldPairs: Long,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateOverflow] =
    Validated.build[CandidateOverflow](
      new CandidateOverflow(
        subjectKind,
        subjectId,
        source,
        distinctCandidates,
        cap,
        withheldPairs,
        blockingPolicyVersion,
        featureSetVersion,
        provenance
      ) {}
    )(validate)

  /** The overflow record of one mention. */
  def of(
      subjectId: String,
      source: SourceRef,
      distinctCandidates: Long,
      cap: Int,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateOverflow] =
    CandidateRules
      .provenance(producer, Vector(source), None, runId, blockingPolicyVersion)
      .flatMap(p =>
        create(
          SourceSubjectKind.Mention,
          subjectId,
          source,
          distinctCandidates,
          cap,
          distinctCandidates,
          blockingPolicyVersion,
          featureSetVersion,
          p
        )
      )

  def validate(v: CandidateOverflow): Vector[ValidationError] = {
    val e = new Errors
    if (v.subjectKind == null) e.add("subjectKind", "must not be null")
    else
      e.when(
        v.subjectKind != SourceSubjectKind.Mention,
        "subjectKind",
        "must be MENTION: works have no cap"
      )
    SourceAssertionRules
      .subjectProblem(SourceSubjectKind.Mention, v.subjectId, None)
      .foreach(m => e.add("subjectId", m))
    if (v.source == null) e.add("source", "must not be null")
    else
      e.when(
        !CandidateRules.isPairSource(v.source.sourceType),
        "source.sourceType",
        "must be DBLP or OPENALEX"
      )
    e.count("distinctCandidates", v.distinctCandidates)
    e.when(v.cap < 1, "cap", "must be at least 1, got " + v.cap)
    e.when(
      v.distinctCandidates <= v.cap,
      "distinctCandidates",
      "must exceed cap: only a mention above the cap has an overflow record"
    )
    e.count("withheldPairs", v.withheldPairs)
    e.when(
      v.withheldPairs != v.distinctCandidates,
      "withheldPairs",
      "must equal distinctCandidates: every candidate of the mention is withheld"
    )
    CandidateRules.blockingLabel(e, "blockingPolicyVersion", v.blockingPolicyVersion)
    CandidateRules.featureLabel(e, "featureSetVersion", v.featureSetVersion)
    CandidateRules.labelPair(e, v.blockingPolicyVersion, v.featureSetVersion)
    e.when(v.provenance == null, "provenance", "is required")
    val source = CandidateRules.subjectSource(e, v.provenance)
    if (v.blockingPolicyVersion != null)
      CandidateRules.versionRules(e, v.provenance, v.blockingPolicyVersion)
    if (v.source != null && source.isDefined)
      e.when(
        !source.contains(v.source),
        "provenance.sources",
        "must be exactly [source]"
      )
    e.result
  }

  protected def encodeFields(v: CandidateOverflow): Vector[(String, WireValue)] =
    Vector(
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "source" -> SourceRef.toWire(v.source),
      "distinctCandidates" -> Enc.long(v.distinctCandidates),
      "cap" -> Enc.int(v.cap),
      "withheldPairs" -> Enc.long(v.withheldPairs),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "featureSetVersion" -> Enc.str(v.featureSetVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateOverflow = {
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val source = r.record("source", SourceRef)
    val distinctCandidates = r.long("distinctCandidates")
    val cap = r.int("cap")
    val withheldPairs = r.long("withheldPairs")
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val featureSetVersion = r.string("featureSetVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        subjectKind,
        subjectId,
        source,
        distinctCandidates,
        cap,
        withheldPairs,
        blockingPolicyVersion,
        featureSetVersion,
        provenance
      )
    )
  }
}

/** One exact-identifier value a side carries, with the J04 group of its key when one exists. */
sealed abstract case class CandidateSideIdentifier(
    namespace: IdentifierNamespace,
    normalizedValue: String,
    groupId: Option[ExactGroupId]
)

object CandidateSideIdentifier extends ValueCodec[CandidateSideIdentifier] {
  val typeName = "CandidateSideIdentifier"

  def create(
      namespace: IdentifierNamespace,
      normalizedValue: String,
      groupId: Option[ExactGroupId]
  ): Either[Vector[ValidationError], CandidateSideIdentifier] =
    Validated.build[CandidateSideIdentifier](
      new CandidateSideIdentifier(namespace, normalizedValue, groupId) {}
    )(validate)

  def validate(v: CandidateSideIdentifier): Vector[ValidationError] = {
    val e = new Errors
    if (v.namespace == null) e.add("namespace", "must not be null")
    else
      e.when(
        !ExactIdentifierRules.isIndexable(v.namespace),
        "namespace",
        v.namespace.wire + " is not an indexed exact-identifier namespace"
      )
    e.token("normalizedValue", v.normalizedValue)
    if (v.normalizedValue != null && Text.isToken(v.normalizedValue))
      ExactIdentifierRules.checkKey(e, "normalizedValue", v.namespace, v.normalizedValue)
    e.when(v.groupId == null, "groupId", "must not be null")
    e.result
  }

  protected def encodeFields(v: CandidateSideIdentifier): Vector[(String, WireValue)] =
    Vector(
      "namespace" -> Enc.str(v.namespace.wire),
      "normalizedValue" -> Enc.str(v.normalizedValue),
      "groupId" -> Enc.optional(v.groupId)(x => Enc.str(x.value))
    )

  protected def decodeFields(r: ObjReader): CandidateSideIdentifier = {
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val normalizedValue = r.string("normalizedValue")
    val groupId = r.optId("groupId", ExactGroupId)
    r.finish()
    built(r)(create(namespace, normalizedValue, groupId))
  }
}

/** One provider institution value of a MENTION side under `candidate-side-v2`
  * (`candidate-features-v2` section 7, `blocking-key-v2` section 6.1): the namespace is exactly
  * `openalex-institution` and the value is `I` followed by one or more ASCII digits. A nested value
  * with no schema version. Not an identity: a shared value is never evidence of one.
  */
sealed abstract case class CandidateSideInstitution(namespace: IdentifierNamespace, value: String)

object CandidateSideInstitution extends ValueCodec[CandidateSideInstitution] {
  val typeName = "CandidateSideInstitution"

  /** The `toId` prefix of a J02 `MENTION_INSTITUTION` association (`blocking-key-v2` section 6.1).
    */
  val AssociationPrefix: String = "openalex:"

  /** `I` followed by one or more ASCII digits, checked per code point. */
  def isValue(value: String): Boolean =
    if (value == null || value.length < 2 || value.codePointAt(0) != 0x0049) false
    else {
      var i = 1
      var digits = true
      while (digits && i < value.length) {
        val cp = value.codePointAt(i)
        digits = cp >= 0x0030 && cp <= 0x0039
        i += Character.charCount(cp)
      }
      digits
    }

  def create(
      namespace: IdentifierNamespace,
      value: String
  ): Either[Vector[ValidationError], CandidateSideInstitution] =
    Validated.build[CandidateSideInstitution](new CandidateSideInstitution(namespace, value) {})(
      validate
    )

  /** The institution value of an association `toId` of the form `openalex:I<digits>`, or None for
    * any other form, which enters no key (`blocking-key-v2` section 6.1).
    */
  def fromAssociationToId(toId: String): Option[CandidateSideInstitution] =
    if (toId == null || !toId.startsWith(AssociationPrefix)) None
    else
      create(
        IdentifierNamespace.OpenAlexInstitution,
        toId.substring(AssociationPrefix.length)
      ).toOption

  def validate(v: CandidateSideInstitution): Vector[ValidationError] = {
    val e = new Errors
    if (v.namespace == null) e.add("namespace", "must not be null")
    else
      e.when(
        v.namespace != IdentifierNamespace.OpenAlexInstitution,
        "namespace",
        "must be openalex-institution, got " + v.namespace.wire
      )
    if (v.value == null) e.add("value", "must not be null")
    else e.when(!isValue(v.value), "value", "must be I followed by one or more ASCII digits")
    e.result
  }

  protected def encodeFields(v: CandidateSideInstitution): Vector[(String, WireValue)] =
    Vector("namespace" -> Enc.str(v.namespace.wire), "value" -> Enc.str(v.value))

  protected def decodeFields(r: ObjReader): CandidateSideInstitution = {
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val value = r.string("value")
    r.finish()
    built(r)(create(namespace, value))
  }
}

/** One candidate side: exactly what `BlockingPolicy` and `CandidateFeatures` read for one subject,
  * written by J05s and read by J05-L and J06a. It is never published and is never a consumer
  * output. Its codec follows its label pair: [[CandidateSide]] is `candidate-side-v1` for
  * (`blocking-key-v1`, `candidate-features-v1`) and [[CandidateSideV2]] is `candidate-side-v2` for
  * (`blocking-key-v2`, `candidate-features-v2`). No other label pair is valid. Candidate generation
  * only; not identity, not a match.
  *
  *   - `subjectKind` is WORK or MENTION; `provenance.sources` is exactly the subject's source (a
  *     dataset source), with no pointer and `policyVersion = blockingPolicyVersion`; a WORK subject
  *     is the work of that source.
  *   - MENTION: `normalizedName` and `position` are present, `position < authorNames.size` and
  *     `authorNames(position) == normalizedName`. WORK: both are null.
  *   - `normalizedTitle` and `year` are those of the (own) work; `authorNames` are the
  *     `normalizedName`s of the (own) work's authors, in position order (index = position).
  *   - `identifiers`: the carried (namespace, normalizedValue) pairs, strictly ascending by
  *     (namespace, value), each with its J04 group when one exists. A WORK carries `doi` and
  *     `openalex-work` (its `WIDV`); a MENTION also carries its own `orcid` and `openalex-author`
  *     values. Each value is a normalized key.
  *   - `conflictIds`: `C(x)`, the conflicts whose scope contains the subject, strictly ascending.
  *   - `venueName` (`VN`, v2 only): the folded `normalizedName` of the work's venue, joined inside
  *     the bound run; WORK sides only, absent when the work has no venue. Always None under v1.
  *   - `institutions` (`IA`, v2 only): the mention's provider institution values, strictly
  *     ascending by (namespace, value) under UnsignedUtf8, possibly empty; MENTION sides only.
  *     Always empty under v1.
  */
sealed abstract case class CandidateSide(
    subjectKind: SourceSubjectKind,
    subjectId: String,
    normalizedName: Option[String],
    position: Option[Int],
    normalizedTitle: String,
    year: Option[Int],
    authorNames: Vector[String],
    identifiers: Vector[CandidateSideIdentifier],
    conflictIds: Vector[ExactConflictId],
    venueName: Option[String],
    institutions: Vector[CandidateSideInstitution],
    blockingPolicyVersion: String,
    featureSetVersion: String,
    provenance: Provenance
) {

  /** `candidate-side-v2` for the v2 label pair, otherwise `candidate-side-v1`. */
  def schemaVersion: String =
    if (blockingPolicyVersion == BlockingPolicy.VersionV2) CandidateSideV2.schemaVersion
    else CandidateSide.schemaVersion

  /** The subject's single source record. */
  def source: SourceRef = provenance.sources.head
}

/** INTERNAL codec `candidate-side-v1`, unchanged: the twelve v1 fields, byte-identical to the codec
  * before `blocking-key-v2`. It reads and writes only sides with the label pair (`blocking-key-v1`,
  * `candidate-features-v1`); `CandidateFeatures.binding` pins its schema version. A v2 side goes
  * through [[CandidateSideV2]] or [[CandidateSides]].
  */
object CandidateSide extends WireCodec[CandidateSide] {
  val typeName = "CandidateSide"
  val schemaVersion = "candidate-side-v1"

  /** A side with no venue name and no institutions: the `candidate-side-v1` shape. */
  def create(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      normalizedName: Option[String],
      position: Option[Int],
      normalizedTitle: String,
      year: Option[Int],
      authorNames: Vector[String],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      blockingPolicyVersion: String,
      featureSetVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateSide] =
    create(
      subjectKind,
      subjectId,
      normalizedName,
      position,
      normalizedTitle,
      year,
      authorNames,
      identifiers,
      conflictIds,
      None,
      Vector(),
      blockingPolicyVersion,
      featureSetVersion,
      provenance
    )

  /** A side of either label pair, with its venue name and institutions. */
  def create(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      normalizedName: Option[String],
      position: Option[Int],
      normalizedTitle: String,
      year: Option[Int],
      authorNames: Vector[String],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      venueName: Option[String],
      institutions: Vector[CandidateSideInstitution],
      blockingPolicyVersion: String,
      featureSetVersion: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], CandidateSide] =
    Validated.build[CandidateSide](
      new CandidateSide(
        subjectKind,
        subjectId,
        normalizedName,
        position,
        normalizedTitle,
        year,
        authorNames,
        identifiers,
        conflictIds,
        venueName,
        institutions,
        blockingPolicyVersion,
        featureSetVersion,
        provenance
      ) {}
    )(validate)

  private def identifierKey(i: CandidateSideIdentifier): String =
    i.namespace.wire + "|" + i.normalizedValue

  private def compareIdentifiers(a: CandidateSideIdentifier, b: CandidateSideIdentifier): Int = {
    val n = UnsignedUtf8.compare(a.namespace.wire, b.namespace.wire)
    if (n != 0) n else UnsignedUtf8.compare(a.normalizedValue, b.normalizedValue)
  }

  private def compareInstitutions(a: CandidateSideInstitution, b: CandidateSideInstitution): Int = {
    val n = UnsignedUtf8.compare(a.namespace.wire, b.namespace.wire)
    if (n != 0) n else UnsignedUtf8.compare(a.value, b.value)
  }

  /** Sorts identifiers by (namespace, value) and drops byte-identical repeats. One key with two
    * different groups is a Left.
    */
  def sortedIdentifiers(
      identifiers: Vector[CandidateSideIdentifier]
  ): Either[Vector[ValidationError], Vector[CandidateSideIdentifier]] =
    if (identifiers == null || identifiers.exists(_ == null))
      Left(Vector(ValidationError("identifiers", "must not be null or contain null")))
    else {
      val sorted = identifiers.distinct.sorted(
        Ordering.fromLessThan[CandidateSideIdentifier]((a, b) => compareIdentifiers(a, b) < 0)
      )
      if (sorted.map(identifierKey).distinct.size != sorted.size)
        Left(Vector(ValidationError("identifiers", "one key carries two different groups")))
      else Right(sorted)
    }

  /** Sorts institution values by (namespace, value) under UnsignedUtf8 and drops repeats. */
  def sortedInstitutions(
      institutions: Vector[CandidateSideInstitution]
  ): Either[Vector[ValidationError], Vector[CandidateSideInstitution]] =
    if (institutions == null || institutions.exists(_ == null))
      Left(Vector(ValidationError("institutions", "must not be null or contain null")))
    else
      Right(
        institutions.distinct.sorted(
          Ordering.fromLessThan[CandidateSideInstitution]((a, b) => compareInstitutions(a, b) < 0)
        )
      )

  private def sortedConflicts(
      ids: Vector[ExactConflictId]
  ): Either[Vector[ValidationError], Vector[ExactConflictId]] =
    if (ids == null || ids.exists(_ == null))
      Left(Vector(ValidationError("conflictIds", "must not be null or contain null")))
    else
      Right(
        UnsignedUtf8
          .sorted(ids.map(_.value).distinct)
          .flatMap(v => ExactConflictId.parse(v).toOption)
      )

  private def fromWork(
      work: WorkRecord,
      kind: SourceSubjectKind,
      subjectId: String,
      name: Option[String],
      position: Option[Int],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      venueName: Option[String],
      institutions: Vector[CandidateSideInstitution],
      blockingPolicyVersion: String,
      featureSetVersion: String,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    for {
      src <- SourceAssertionRules.singleSource(work.provenance)
      ids <- sortedIdentifiers(identifiers)
      conflicts <- sortedConflicts(conflictIds)
      insts <- sortedInstitutions(institutions)
      prov <- CandidateRules.provenance(producer, Vector(src), None, runId, blockingPolicyVersion)
      side <- create(
        kind,
        subjectId,
        name,
        position,
        work.normalizedTitle,
        work.year,
        work.authors.map(_.normalizedName),
        ids,
        conflicts,
        venueName,
        insts,
        blockingPolicyVersion,
        featureSetVersion,
        prov
      )
    } yield side

  /** The `candidate-side-v1` WORK side of `work`, whose single source is the subject's source. */
  def forWork(
      work: WorkRecord,
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    if (work == null) Left(Vector(ValidationError("work", "must not be null")))
    else
      fromWork(
        work,
        SourceSubjectKind.Work,
        work.workId.value,
        None,
        None,
        identifiers,
        conflictIds,
        None,
        Vector(),
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        producer,
        runId
      )

  /** The `candidate-side-v1` MENTION side of the author at `position` of `work`. */
  def forMention(
      work: WorkRecord,
      position: Int,
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    mentionOf(
      work,
      position,
      identifiers,
      conflictIds,
      Vector(),
      BlockingPolicy.Version,
      CandidateFeatures.Version,
      producer,
      runId
    )

  /** The `candidate-side-v2` WORK side of `work`, with its venue name `VN` (the folded
    * `normalizedName` of the work's venue, joined inside the bound run by the caller), or None.
    */
  def forWorkV2(
      work: WorkRecord,
      venueName: Option[String],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    if (work == null) Left(Vector(ValidationError("work", "must not be null")))
    else
      fromWork(
        work,
        SourceSubjectKind.Work,
        work.workId.value,
        None,
        None,
        identifiers,
        conflictIds,
        venueName,
        Vector(),
        BlockingPolicy.VersionV2,
        CandidateFeatures.VersionV2,
        producer,
        runId
      )

  /** The `candidate-side-v2` MENTION side of the author at `position` of `work`, with its
    * institution values `IA` (in any order; they are sorted and made distinct).
    */
  def forMentionV2(
      work: WorkRecord,
      position: Int,
      institutions: Vector[CandidateSideInstitution],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    mentionOf(
      work,
      position,
      identifiers,
      conflictIds,
      institutions,
      BlockingPolicy.VersionV2,
      CandidateFeatures.VersionV2,
      producer,
      runId
    )

  private def mentionOf(
      work: WorkRecord,
      position: Int,
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      institutions: Vector[CandidateSideInstitution],
      blockingPolicyVersion: String,
      featureSetVersion: String,
      producer: String,
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    if (work == null) Left(Vector(ValidationError("work", "must not be null")))
    else if (position < 0 || position >= work.authors.size)
      Left(Vector(ValidationError("position", "names no author of the work")))
    else {
      val m = work.authors(position)
      fromWork(
        work,
        SourceSubjectKind.Mention,
        m.mentionId.value,
        Some(m.normalizedName),
        Some(position),
        identifiers,
        conflictIds,
        None,
        institutions,
        blockingPolicyVersion,
        featureSetVersion,
        producer,
        runId
      )
    }

  private def allowedNamespace(kind: SourceSubjectKind, ns: IdentifierNamespace): Boolean =
    ns match {
      case IdentifierNamespace.Doi | IdentifierNamespace.OpenAlexWork     => true
      case IdentifierNamespace.Orcid | IdentifierNamespace.OpenAlexAuthor =>
        kind == SourceSubjectKind.Mention
      case _ => false
    }

  /** True for the label pair of `candidate-side-v1`. */
  private[domain] def isV1Pair(v: CandidateSide): Boolean =
    v.blockingPolicyVersion == BlockingPolicy.Version &&
      v.featureSetVersion == CandidateFeatures.Version

  /** True for the label pair of `candidate-side-v2`. */
  private[domain] def isV2Pair(v: CandidateSide): Boolean =
    v.blockingPolicyVersion == BlockingPolicy.VersionV2 &&
      v.featureSetVersion == CandidateFeatures.VersionV2

  def validate(v: CandidateSide): Vector[ValidationError] = {
    val e = new Errors
    CandidateRules.candidateKind(e, "subjectKind", v.subjectKind)
    e.when(v.subjectId == null, "subjectId", "must not be null")
    e.optText("normalizedName", v.normalizedName)
    e.when(v.position == null, "position", "must not be null")
    e.text("normalizedTitle", v.normalizedTitle)
    e.optYear("year", v.year)
    e.texts("authorNames", v.authorNames)
    e.when(v.identifiers == null, "identifiers", "must not be null")
    e.when(v.conflictIds == null, "conflictIds", "must not be null")
    if (v.conflictIds != null) e.distinct("conflictIds", v.conflictIds)
    if (v.identifiers != null) e.distinct("identifiers", v.identifiers)
    e.optText("venueName", v.venueName)
    e.when(v.institutions == null, "institutions", "must not be null")
    if (v.institutions != null) e.distinct("institutions", v.institutions)
    CandidateRules.blockingLabel(e, "blockingPolicyVersion", v.blockingPolicyVersion)
    CandidateRules.featureLabel(e, "featureSetVersion", v.featureSetVersion)
    CandidateRules.labelPair(e, v.blockingPolicyVersion, v.featureSetVersion)
    e.when(v.provenance == null, "provenance", "is required")
    val source = CandidateRules.subjectSource(e, v.provenance)
    if (v.blockingPolicyVersion != null)
      CandidateRules.versionRules(e, v.provenance, v.blockingPolicyVersion)
    if (e.result.isEmpty) {
      SourceAssertionRules
        .subjectProblem(v.subjectKind, v.subjectId, source)
        .foreach(m => e.add("subjectId", m))
      if (v.subjectKind == SourceSubjectKind.Mention) {
        e.when(v.normalizedName.isEmpty, "normalizedName", "is required for a MENTION side")
        v.position match {
          case None    => e.add("position", "is required for a MENTION side")
          case Some(p) =>
            if (p < 0 || p >= v.authorNames.size)
              e.add("position", "must name an author of the work, got " + p)
            else
              e.when(
                v.normalizedName.exists(_ != v.authorNames(p)),
                "normalizedName",
                "must equal authorNames[position]"
              )
        }
      } else {
        e.when(v.normalizedName.isDefined, "normalizedName", "must be null for a WORK side")
        e.when(v.position.isDefined, "position", "must be null for a WORK side")
      }
      v.identifiers.zipWithIndex.foreach { case (i, n) =>
        e.when(
          !allowedNamespace(v.subjectKind, i.namespace),
          "identifiers[" + n + "].namespace",
          i.namespace.wire + " is not carried by a " + v.subjectKind.wire + " side"
        )
      }
      e.when(
        v.identifiers.sliding(2).exists(p => p.size == 2 && compareIdentifiers(p(0), p(1)) >= 0),
        "identifiers",
        "must be strictly ascending by (namespace, normalizedValue) under UnsignedUtf8"
      )
      e.when(
        !ExactIdentifierRules.idsAscending(v.conflictIds),
        "conflictIds",
        "must be strictly ascending under UnsignedUtf8"
      )
      if (isV1Pair(v)) {
        e.when(v.venueName.isDefined, "venueName", "must be null under blocking-key-v1")
        e.when(v.institutions.nonEmpty, "institutions", "must be empty under blocking-key-v1")
      } else {
        // candidate-features-v2 section 7 and PC-33: VN on WORK sides only, IA on MENTION only.
        if (v.subjectKind == SourceSubjectKind.Mention)
          e.when(v.venueName.isDefined, "venueName", "must be null for a MENTION side")
        else
          e.when(v.institutions.nonEmpty, "institutions", "must be empty for a WORK side")
        e.when(
          v.institutions
            .sliding(2)
            .exists(p => p.size == 2 && compareInstitutions(p(0), p(1)) >= 0),
          "institutions",
          "must be strictly ascending by (namespace, value) under UnsignedUtf8"
        )
      }
    }
    e.result
  }

  /** Fails unless the decoded side has the label pair of `candidate-side-v1`. */
  private[domain] def onlyPair(
      side: Either[Vector[ValidationError], CandidateSide],
      v2: Boolean
  ): Either[Vector[ValidationError], CandidateSide] =
    side.flatMap { s =>
      val ok = if (v2) isV2Pair(s) else isV1Pair(s)
      if (ok) Right(s)
      else
        Left(
          Vector(
            ValidationError(
              "blockingPolicyVersion",
              (if (v2) CandidateSideV2.schemaVersion else schemaVersion) +
                " carries only the label pair " +
                (if (v2) (BlockingPolicy.VersionV2, CandidateFeatures.VersionV2)
                 else (BlockingPolicy.Version, CandidateFeatures.Version))
            )
          )
        )
    }

  protected def encodeFields(v: CandidateSide): Vector[(String, WireValue)] =
    Vector(
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "normalizedName" -> Enc.optional(v.normalizedName)(Enc.str),
      "position" -> Enc.optional(v.position)(Enc.int),
      "normalizedTitle" -> Enc.str(v.normalizedTitle),
      "year" -> Enc.optional(v.year)(Enc.int),
      "authorNames" -> Enc.strings(v.authorNames),
      "identifiers" -> Enc.array(v.identifiers)(i => CandidateSideIdentifier.toWire(i)),
      "conflictIds" -> Enc.ids(v.conflictIds),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "featureSetVersion" -> Enc.str(v.featureSetVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateSide = {
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val normalizedName = r.optString("normalizedName")
    val position = r.optInt("position")
    val normalizedTitle = r.string("normalizedTitle")
    val year = r.optInt("year")
    val authorNames = r.stringVector("authorNames")
    val identifiers = r.recordVector("identifiers", CandidateSideIdentifier)
    val conflictIds = r.idVector("conflictIds", ExactConflictId)
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val featureSetVersion = r.string("featureSetVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      onlyPair(
        create(
          subjectKind,
          subjectId,
          normalizedName,
          position,
          normalizedTitle,
          year,
          authorNames,
          identifiers,
          conflictIds,
          blockingPolicyVersion,
          featureSetVersion,
          provenance
        ),
        v2 = false
      )
    )
  }
}

/** INTERNAL codec `candidate-side-v2` (`candidate-features-v2` section 7): the v1 fields plus
  * `venueName` and `institutions`, inserted after `conflictIds`. It reads and writes only sides
  * with the label pair (`blocking-key-v2`, `candidate-features-v2`). Never published. Candidate
  * generation only; not identity, not a match.
  */
object CandidateSideV2 extends WireCodec[CandidateSide] {
  val typeName = "CandidateSide"
  val schemaVersion = "candidate-side-v2"

  protected def encodeFields(v: CandidateSide): Vector[(String, WireValue)] =
    Vector(
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "normalizedName" -> Enc.optional(v.normalizedName)(Enc.str),
      "position" -> Enc.optional(v.position)(Enc.int),
      "normalizedTitle" -> Enc.str(v.normalizedTitle),
      "year" -> Enc.optional(v.year)(Enc.int),
      "authorNames" -> Enc.strings(v.authorNames),
      "identifiers" -> Enc.array(v.identifiers)(i => CandidateSideIdentifier.toWire(i)),
      "conflictIds" -> Enc.ids(v.conflictIds),
      "venueName" -> Enc.optional(v.venueName)(Enc.str),
      "institutions" -> Enc.array(v.institutions)(i => CandidateSideInstitution.toWire(i)),
      "blockingPolicyVersion" -> Enc.str(v.blockingPolicyVersion),
      "featureSetVersion" -> Enc.str(v.featureSetVersion),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): CandidateSide = {
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val normalizedName = r.optString("normalizedName")
    val position = r.optInt("position")
    val normalizedTitle = r.string("normalizedTitle")
    val year = r.optInt("year")
    val authorNames = r.stringVector("authorNames")
    val identifiers = r.recordVector("identifiers", CandidateSideIdentifier)
    val conflictIds = r.idVector("conflictIds", ExactConflictId)
    val venueName = r.optString("venueName")
    val institutions = r.recordVector("institutions", CandidateSideInstitution)
    val blockingPolicyVersion = r.string("blockingPolicyVersion")
    val featureSetVersion = r.string("featureSetVersion")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      CandidateSide.onlyPair(
        CandidateSide.create(
          subjectKind,
          subjectId,
          normalizedName,
          position,
          normalizedTitle,
          year,
          authorNames,
          identifiers,
          conflictIds,
          venueName,
          institutions,
          blockingPolicyVersion,
          featureSetVersion,
          provenance
        ),
        v2 = true
      )
    )
  }
}

/** Label-directed access to the two side codecs: a side is written by the codec of its label pair,
  * and a side text is read by the codec its `schemaVersion` names. Nothing else is accepted.
  */
object CandidateSides {

  /** The side codec of a blocking label, or None for an unsupported one. */
  def codecFor(blockingPolicyVersion: String): Option[WireCodec[CandidateSide]] =
    if (blockingPolicyVersion == BlockingPolicy.Version) Some(CandidateSide)
    else if (blockingPolicyVersion == BlockingPolicy.VersionV2) Some(CandidateSideV2)
    else None

  /** The text of `side`, written by the codec of its label pair. */
  def write(side: CandidateSide): String =
    if (CandidateSide.isV2Pair(side)) CandidateSideV2.write(side) else CandidateSide.write(side)

  /** Decodes a side by its `schemaVersion`: `candidate-side-v1` or `candidate-side-v2`. */
  def decode(value: WireValue): Either[Vector[ValidationError], CandidateSide] =
    value match {
      case WireValue.WObject(fields) =>
        fields.find(_._1 == "schemaVersion").map(_._2) match {
          case Some(WireValue.WString(v)) if v == CandidateSideV2.schemaVersion =>
            CandidateSideV2.decode(value)
          case _ => CandidateSide.decode(value)
        }
      case _ => CandidateSide.decode(value)
    }

  def read(text: String): Either[Vector[ValidationError], CandidateSide] =
    WireJson.parse(text).flatMap(decode)
}

/** The registry of the Phase 4E candidate records. It is separate from DomainContracts,
  * SourceAssertionContracts and ExactIdentifierContracts, which are unchanged. `records` are the
  * five published records; `internal` is the side codec, which is never published. `internalV2` is
  * the `candidate-side-v2` codec of `blocking-key-v2`, also never published; it is listed apart so
  * that `internal` keeps its v1 contents (PC-35, work order 5A-DOM-1).
  */
object CandidateContracts {
  val records: Vector[WireCodec[_]] =
    Vector(CandidateBlock, CandidateCoverage, MatchCandidate, CandidateBlockLink, CandidateOverflow)

  val internal: Vector[WireCodec[_]] = Vector(CandidateSide)

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)

  val internalSchemaVersions: Vector[String] = internal.map(_.schemaVersion)

  val internalV2: Vector[WireCodec[_]] = Vector(CandidateSideV2)

  val internalV2SchemaVersions: Vector[String] = internalV2.map(_.schemaVersion)
}
