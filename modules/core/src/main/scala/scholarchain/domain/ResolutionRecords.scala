package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `researcher-membership-v1` and `review-queue-item-v1`, and the output builders of policy
// `researcher-resolution-v1` (DRAFT) for the frozen `authorship-v1` and `researcher-v1` contracts,
// which are reused unchanged. Every output codec checks only what Appendix A's Type and Null
// columns, list order and distinctness, and in-record stable-ID formulas state (policy section 7.6,
// record 239 design rule): the label's values stay with its invariants (T-1 to T-14). Shared source
// for core and core212.

/** The five mention classes of policy section 6.1, in their order of precedence. */
sealed abstract class MentionClass(val wire: String) extends WireEnum

object MentionClass extends WireEnumCompanion[MentionClass]("MentionClass") {
  case object Mapped extends MentionClass("MAPPED")
  case object Conflict extends MentionClass("CONFLICT")
  case object Unresolved extends MentionClass("UNRESOLVED")
  case object CoveredAllRejected extends MentionClass("COVERED_ALL_REJECTED")
  case object Uncovered extends MentionClass("UNCOVERED")

  val values: Vector[MentionClass] =
    Vector(Mapped, Conflict, Unresolved, CoveredAllRejected, Uncovered)
}

/** The contradiction checks C-1 to C-8 of policy section 4.3, written as exactly those strings. */
sealed abstract class ContradictionCheck(val wire: String) extends WireEnum

object ContradictionCheck extends WireEnumCompanion[ContradictionCheck]("ContradictionCheck") {
  case object C1 extends ContradictionCheck("C-1")
  case object C2 extends ContradictionCheck("C-2")
  case object C3 extends ContradictionCheck("C-3")
  case object C4 extends ContradictionCheck("C-4")
  case object C5 extends ContradictionCheck("C-5")
  case object C6 extends ContradictionCheck("C-6")
  case object C7 extends ContradictionCheck("C-7")
  case object C8 extends ContradictionCheck("C-8")

  val values: Vector[ContradictionCheck] = Vector(C1, C2, C3, C4, C5, C6, C7, C8)
}

/** The two review-item kinds of policy section 4.4. */
sealed abstract class ReviewItemKind(val wire: String) extends WireEnum

object ReviewItemKind extends WireEnumCompanion[ReviewItemKind]("ReviewItemKind") {
  case object ComponentBlocked extends ReviewItemKind("COMPONENT_BLOCKED")
  case object OrcidSplitAcrossResearchers extends ReviewItemKind("ORCID_SPLIT_ACROSS_RESEARCHERS")

  val values: Vector[ReviewItemKind] = Vector(ComponentBlocked, OrcidSplitAcrossResearchers)
}

/** The constants of policy `researcher-resolution-v1` that its output contracts carry, and the
  * output builders (policy sections 6.3, 7.5, 7.6). These are constants of the label, not tunable
  * values: changing one is a change of the label.
  */
object ResolutionOutputs {

  /** The policy label every output carries (`provenance.policyVersion`). */
  val PolicyLabel: String = "researcher-resolution-v1"

  /** PRD: the resolution job's name, written as `provenance.producer` (section 7.6). */
  val Producer: String = "ResearcherResolutionJob"

  /** The one valid anchor provenance `rulesFired` under this label (section 7.5). */
  val Rung2RulesFired: Vector[String] =
    Vector("researcher-resolution-v1/S-4.2", "SOURCE_AUTHOR_KEY")

  /** The CONFLICT reason tokens of section 6.1, sorted under UnsignedUtf8. */
  val ConflictReasons: Vector[String] =
    ContradictionCheck.values.map(c => "COMPONENT_CONTRADICTION(" + c.wire + ")") ++
      Vector("DUPLICATE_DISAGREES", "PAIR_CONFLICT")

  /** The UNRESOLVED reason tokens of section 6.1, sorted under UnsignedUtf8. */
  val UnresolvedReasons: Vector[String] = Vector("DECISION_UNRESOLVED", "UNANCHORED_COMPONENT")

  /** The one UNCOVERED marker of section 6.1. */
  val UncoveredMarker: String = "UNCOVERED_REASON_RUN_LEVEL_ONLY"

  /** Every token a membership row's `reasons` may hold (section 6.1, "Reason byte forms"). */
  val MembershipReasons: Vector[String] = ConflictReasons ++ UnresolvedReasons :+ UncoveredMarker

  private def provenance(
      sources: Vector[SourceRef],
      pointer: Option[String],
      runId: RunId
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(Producer, sources, pointer, runId, Some(PolicyLabel), None, None, None)

  /** Provenance of an `authorship-v1` line, a membership row or a derived decision: `sources`
    * exactly the mention line's one source entry, as decoded, and `sourcesPointer` null.
    */
  def mentionProvenance(
      source: SourceRef,
      runId: RunId
  ): Either[Vector[ValidationError], Provenance] =
    provenance(Vector(source), None, runId)

  /** Provenance of a `researcher-v1` row: no sources, `sourcesPointer` the bare researcher ID. */
  def researcherProvenance(
      researcherId: ResearcherId,
      runId: RunId
  ): Either[Vector[ValidationError], Provenance] =
    if (researcherId == null) Left(Vector(ValidationError("researcherId", "must not be null")))
    else provenance(Vector.empty, Some(researcherId.value), runId)

  /** Provenance of a review item: no sources, `sourcesPointer` the bare item ID. */
  def reviewItemProvenance(
      itemId: ReviewQueueItemId,
      runId: RunId
  ): Either[Vector[ValidationError], Provenance] =
    if (itemId == null) Left(Vector(ValidationError("reviewItemId", "must not be null")))
    else provenance(Vector.empty, Some(itemId.value), runId)

  /** Provenance of the `researcher-count-v1` record: no sources, `sourcesPointer` the RunId. */
  def countProvenance(runId: RunId): Either[Vector[ValidationError], Provenance] =
    if (runId == null) Left(Vector(ValidationError("runId", "must not be null")))
    else provenance(Vector.empty, Some(runId.value), runId)

  /** One `authorship-v1` line as this label emits it (section 6.3): `confidence` null on every
    * line, `researcherId` set exactly for ACCEPTED, `resolution` null for UNCOVERED, and the
    * mention-level output provenance. Built through the frozen `AuthorshipRecord.create`.
    */
  def authorship(
      workId: WorkId,
      mentionId: MentionId,
      position: Int,
      year: Option[Int],
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      source: SourceRef,
      runId: RunId
  ): Either[Vector[ValidationError], AuthorshipRecord] = {
    // The frozen AuthorshipRecord.validate checks neither a null workId or mentionId nor
    // Some(null), and its encoder dereferences all three, so this builder refuses them first
    // (record 302 finding 2). The frozen contract itself is unchanged.
    val e = new Errors
    e.when(workId == null, "workId", "must not be null")
    e.when(mentionId == null, "mentionId", "must not be null")
    ResolutionLex.noNullOption(e, "year", year)
    ResolutionLex.noNullOption(e, "researcherId", researcherId)
    ResolutionLex.noNullOption(e, "resolution", resolution)
    if (e.result.nonEmpty) Left(e.result)
    else
      mentionProvenance(source, runId).flatMap(p =>
        AuthorshipRecord
          .create(workId, mentionId, position, year, researcherId, resolution, None, p)
      )
  }

  /** One `researcher-v1` row as this label emits it (section 7.6): researcher ID `scr1:` through
    * `AnchorKey(OPENALEX, anchorValue)`, `displayName` and `nameVariants` as given (S-5 is the
    * caller's), no external IDs, basis SOURCE_AUTHOR_KEY, `identityConfidence` null, no superseded
    * IDs, and the researcher provenance. Built through the frozen `AnchorKey.create` and
    * `CanonicalResearcher.create`; a Left is the X-15 condition and nothing is altered or dropped.
    */
  def researcherRow(
      displayName: String,
      nameVariants: Vector[String],
      anchorValue: String,
      runId: RunId
  ): Either[Vector[ValidationError], CanonicalResearcher] =
    AnchorKey.create(SourceType.OpenAlex, anchorValue).flatMap { anchor =>
      val researcherId = StableIds.researcherIdFromAnchor(anchor)
      researcherProvenance(researcherId, runId).flatMap { p =>
        CanonicalResearcher.create(
          researcherId,
          displayName,
          nameVariants,
          Vector.empty,
          IdentityBasis.SourceAuthorKey,
          Some(anchor),
          None,
          Vector.empty,
          p
        )
      }
    }
}

/** One `researcher-membership-v1` row: the traceable class of one mention (policy section 7.5).
  *
  * Type and null rules (Appendix A.4): `source` DBLP or OPENALEX; `position` a count; `reasons`
  * tokens of section 6.1, distinct and sorted; `researcherId` present exactly for MAPPED;
  * `componentDigest` 64 lowercase hex or null; `acceptedDecisionIds` distinct and sorted (empty for
  * a singleton); `blockingChecks` null, or check IDs distinct and sorted, and only on a CONFLICT
  * row; `rulesFired` and `anchorObservationIds` present exactly for MAPPED (the latter non-empty,
  * distinct and sorted); `anchorGroupId` null outside MAPPED.
  *
  * `create` is a validating constructor and normalizes nothing (record 302 finding 5): `reasons`,
  * `acceptedDecisionIds`, `blockingChecks` and `anchorObservationIds` must already be distinct and
  * sorted, and `rulesFired` keeps its given order, so a caller's ordering defect is a Left, never
  * silently repaired. Null, `Some(null)` and a null list element are a Left, never an exception.
  */
sealed abstract case class ResearcherMembership(
    mentionId: MentionId,
    workId: WorkId,
    source: SourceType,
    position: Long,
    mentionClass: MentionClass,
    reasons: Vector[String],
    researcherId: Option[ResearcherId],
    componentDigest: Option[String],
    acceptedDecisionIds: Vector[MatchDecisionV2Id],
    blockingChecks: Option[Vector[ContradictionCheck]],
    rulesFired: Option[Vector[String]],
    anchorObservationIds: Option[Vector[ExactObservationId]],
    anchorGroupId: Option[ExactGroupId],
    provenance: Provenance
) {
  def schemaVersion: String = ResearcherMembership.schemaVersion
}

object ResearcherMembership extends WireCodec[ResearcherMembership] {
  val typeName = "ResearcherMembership"
  val schemaVersion = "researcher-membership-v1"

  val Members: Vector[String] = Vector(
    "schemaVersion",
    "mentionId",
    "workId",
    "source",
    "position",
    "class",
    "reasons",
    "researcherId",
    "componentDigest",
    "acceptedDecisionIds",
    "blockingChecks",
    "rulesFired",
    "anchorObservationIds",
    "anchorGroupId",
    "provenance"
  )

  def create(
      mentionId: MentionId,
      workId: WorkId,
      source: SourceType,
      position: Long,
      mentionClass: MentionClass,
      reasons: Vector[String],
      researcherId: Option[ResearcherId],
      componentDigest: Option[String],
      acceptedDecisionIds: Vector[MatchDecisionV2Id],
      blockingChecks: Option[Vector[ContradictionCheck]],
      rulesFired: Option[Vector[String]],
      anchorObservationIds: Option[Vector[ExactObservationId]],
      anchorGroupId: Option[ExactGroupId],
      provenance: Provenance
  ): Either[Vector[ValidationError], ResearcherMembership] =
    Validated.build[ResearcherMembership](
      new ResearcherMembership(
        mentionId,
        workId,
        source,
        position,
        mentionClass,
        reasons,
        researcherId,
        componentDigest,
        acceptedDecisionIds,
        blockingChecks,
        rulesFired,
        anchorObservationIds,
        anchorGroupId,
        provenance
      ) {}
    )(validate)

  def validate(v: ResearcherMembership): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.mentionId == null, "mentionId", "must not be null")
    e.when(v.workId == null, "workId", "must not be null")
    e.when(
      v.source != SourceType.Dblp && v.source != SourceType.OpenAlex,
      "source",
      "must be DBLP or OPENALEX"
    )
    e.when(v.position < 0L, "position", "must not be negative")
    e.when(v.mentionClass == null, "class", "must not be null")
    ResolutionLex.ascending(e, "reasons", v.reasons)
    if (v.reasons != null)
      v.reasons.zipWithIndex.foreach { case (r, i) =>
        e.when(
          !ResolutionOutputs.MembershipReasons.contains(r),
          "reasons[" + i + "]",
          "is not a reason token of policy section 6.1"
        )
      }
    ResolutionLex.noNullOption(e, "researcherId", v.researcherId)
    ResolutionLex.noNullOption(e, "componentDigest", v.componentDigest)
    if (!ResolutionLex.isNullOption(v.componentDigest))
      v.componentDigest.foreach(d =>
        e.when(!ResolutionLex.isHex64(d), "componentDigest", "must be 64 lowercase hex")
      )
    ResolutionLex.ascendingIds(e, "acceptedDecisionIds", v.acceptedDecisionIds)
    ResolutionLex.noNullOption(e, "blockingChecks", v.blockingChecks)
    ResolutionLex.noNullOption(e, "rulesFired", v.rulesFired)
    ResolutionLex.noNullOption(e, "anchorObservationIds", v.anchorObservationIds)
    ResolutionLex.noNullOption(e, "anchorGroupId", v.anchorGroupId)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      v.blockingChecks.foreach { checks =>
        e.when(checks.contains(null), "blockingChecks", "must not contain null elements")
        if (!checks.contains(null)) ResolutionLex.ascending(e, "blockingChecks", checks.map(_.wire))
        e.when(
          v.mentionClass != MentionClass.Conflict,
          "blockingChecks",
          "must be null unless the mention is a member of a blocked component (class CONFLICT)"
        )
      }
      val mapped = v.mentionClass == MentionClass.Mapped
      e.when(mapped && v.researcherId.isEmpty, "researcherId", "is required for MAPPED")
      e.when(!mapped && v.researcherId.isDefined, "researcherId", "must be null outside MAPPED")
      e.when(mapped && v.rulesFired.isEmpty, "rulesFired", "is required for MAPPED")
      e.when(!mapped && v.rulesFired.isDefined, "rulesFired", "must be null outside MAPPED")
      v.rulesFired.foreach(rules => e.tokens("rulesFired", rules))
      e.when(
        mapped && v.anchorObservationIds.isEmpty,
        "anchorObservationIds",
        "is required for MAPPED"
      )
      e.when(
        !mapped && v.anchorObservationIds.isDefined,
        "anchorObservationIds",
        "must be null outside MAPPED"
      )
      v.anchorObservationIds.foreach { ids =>
        e.nonEmpty("anchorObservationIds", ids)
        ResolutionLex.ascendingIds(e, "anchorObservationIds", ids)
      }
      e.when(!mapped && v.anchorGroupId.isDefined, "anchorGroupId", "must be null outside MAPPED")
    }
    e.result
  }

  protected def encodeFields(v: ResearcherMembership): Vector[(String, WireValue)] =
    Vector(
      "mentionId" -> Enc.str(v.mentionId.value),
      "workId" -> Enc.str(v.workId.value),
      "source" -> Enc.str(v.source.wire),
      "position" -> Enc.long(v.position),
      "class" -> Enc.str(v.mentionClass.wire),
      "reasons" -> Enc.strings(v.reasons),
      "researcherId" -> Enc.optional(v.researcherId)(x => Enc.str(x.value)),
      "componentDigest" -> Enc.optional(v.componentDigest)(Enc.str),
      "acceptedDecisionIds" -> Enc.ids(v.acceptedDecisionIds),
      "blockingChecks" -> Enc.optional(v.blockingChecks)(cs => Enc.strings(cs.map(_.wire))),
      "rulesFired" -> Enc.optional(v.rulesFired)(Enc.strings),
      "anchorObservationIds" -> Enc.optional(v.anchorObservationIds)(Enc.ids),
      "anchorGroupId" -> Enc.optional(v.anchorGroupId)(g => Enc.str(g.value)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ResearcherMembership = {
    val mentionId = r.id("mentionId", MentionId)
    val workId = r.id("workId", WorkId)
    val source = r.enumValue("source", SourceType)
    val position = ResolutionLex.count(r, "position")
    val mentionClass = r.enumValue("class", MentionClass)
    val reasons = r.stringVector("reasons")
    val researcherId = r.optId("researcherId", ResearcherId)
    val componentDigest = r.optString("componentDigest")
    val acceptedDecisionIds = r.idVector("acceptedDecisionIds", MatchDecisionV2Id)
    val blockingChecks = r.value("blockingChecks") match {
      case WireValue.WNull => None
      case _               => Some(r.enumVector("blockingChecks", ContradictionCheck))
    }
    val rulesFired = r.optStringVector("rulesFired")
    val anchorObservationIds =
      ResolutionLex.optIdVector(r, "anchorObservationIds", ExactObservationId)
    val anchorGroupId = r.optId("anchorGroupId", ExactGroupId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        mentionId,
        workId,
        source,
        position,
        mentionClass,
        reasons,
        researcherId,
        componentDigest,
        acceptedDecisionIds,
        blockingChecks,
        rulesFired,
        anchorObservationIds,
        anchorGroupId,
        provenance
      )
    )
  }

  /** One artifact line: strict UTF-8 and the canonical encoding (see `ResolutionWire`). */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], ResearcherMembership] =
    ResolutionWire.decodeLine(this, line)
}

/** The contradicting fact of one fired check (policy section 4.4, "Record members"). Every count
  * and position is a count (a JSON number), not a string. The item that holds a fact validates it.
  */
sealed abstract class ReviewFact {
  def check: ContradictionCheck
}

object ReviewFact {

  /** C-1 or C-2: every record ID cited by the effective REJECTED, or CONFLICT, decisions between
    * two members, distinct and sorted.
    */
  final case class Decisions(check: ContradictionCheck, decisionIds: Vector[MatchDecisionV2Id])
      extends ReviewFact

  /** C-3: one entry per shared `workId`, sorted by `workId`. */
  final case class SharedWorks(works: Vector[SharedWork]) extends ReviewFact {
    def check: ContradictionCheck = ContradictionCheck.C3
  }

  /** One C-3 entry: the work and the members' distinct positions on it, ascending. */
  final case class SharedWork(workId: WorkId, positions: Vector[Long])

  /** C-4 or C-5: the namespace and its count of distinct normalized values. */
  final case class DistinctValues(
      check: ContradictionCheck,
      namespace: String,
      distinctValues: Long
  ) extends ReviewFact

  /** C-6: the member count and `maxClusterMembers`. */
  final case class Oversize(memberCount: Long, maxClusterMembers: Long) extends ReviewFact {
    def check: ContradictionCheck = ContradictionCheck.C6
  }

  /** C-7: one entry per anchor namespace through which it fires, sorted by namespace. */
  final case class AnchorShared(entries: Vector[AnchorShare]) extends ReviewFact {
    def check: ContradictionCheck = ContradictionCheck.C7
  }

  /** One C-7 entry: the namespace and the other M0 components' digests, distinct and sorted. */
  final case class AnchorShare(namespace: String, componentDigests: Vector[String])

  /** C-8: the field name and its count of distinct non-empty values. */
  final case class Suffixes(field: String, distinctValues: Long) extends ReviewFact {
    def check: ContradictionCheck = ContradictionCheck.C8
  }

  /** Type, list order and distinctness of one fact, at `path`. */
  def check(e: Errors, path: String, fact: ReviewFact): Unit =
    fact match {
      case null              => e.add(path, "must not be null")
      case Decisions(c, ids) =>
        e.when(
          c != ContradictionCheck.C1 && c != ContradictionCheck.C2,
          path + ".check",
          "a decisionIds fact is C-1 or C-2"
        )
        ResolutionLex.ascendingIds(e, path + ".decisionIds", ids)
      case SharedWorks(works) =>
        if (works == null || works.contains(null)) e.add(path + ".works", "must not hold null")
        else {
          works.zipWithIndex.foreach { case (w, i) =>
            val at = path + ".works[" + i + "]"
            e.when(w.workId == null, at + ".workId", "must not be null")
            if (ResolutionLex.hasNull(w.positions)) e.add(at + ".positions", "must not hold null")
            else {
              e.when(w.positions.exists(_ < 0L), at + ".positions", "must not be negative")
              e.when(
                w.positions.zip(w.positions.drop(1)).exists { case (a, b) => a >= b },
                at + ".positions",
                "must be distinct and ascending"
              )
            }
          }
          if (!works.exists(_.workId == null))
            ResolutionLex.ascending(e, path + ".works", works.map(_.workId.value))
        }
      case DistinctValues(c, namespace, n) =>
        e.when(
          c != ContradictionCheck.C4 && c != ContradictionCheck.C5,
          path + ".check",
          "a namespace fact is C-4 or C-5"
        )
        e.token(path + ".namespace", namespace)
        e.when(n < 0L, path + ".distinctValues", "must not be negative")
      case Oversize(members, max) =>
        e.when(members < 0L, path + ".memberCount", "must not be negative")
        e.when(max < 0L, path + ".maxClusterMembers", "must not be negative")
      case AnchorShared(entries) =>
        if (entries == null || entries.contains(null))
          e.add(path + ".entries", "must not hold null")
        else {
          entries.zipWithIndex.foreach { case (x, i) =>
            val at = path + ".entries[" + i + "]"
            e.token(at + ".namespace", x.namespace)
            ResolutionLex.ascending(e, at + ".componentDigests", x.componentDigests)
            if (x.componentDigests != null)
              e.when(
                x.componentDigests.exists(d => !ResolutionLex.isHex64(d)),
                at + ".componentDigests",
                "must hold 64 lowercase hex digests"
              )
          }
          if (entries.forall(x => x.namespace != null && Text.isWellFormed(x.namespace)))
            ResolutionLex.ascending(e, path + ".entries", entries.map(_.namespace))
        }
      case Suffixes(field, n) =>
        e.token(path + ".field", field)
        e.when(n < 0L, path + ".distinctValues", "must not be negative")
    }

  /** The wire codec of one fact: `check` first, then the members of that check. */
  object Codec extends ValueCodec[ReviewFact] {
    val typeName = "ReviewFact"

    protected def encodeFields(v: ReviewFact): Vector[(String, WireValue)] =
      Vector("check" -> Enc.str(v.check.wire)) ++ (v match {
        case Decisions(_, ids)  => Vector("decisionIds" -> Enc.ids(ids))
        case SharedWorks(works) =>
          Vector("works" -> Enc.array(works) { w =>
            Enc.obj(
              "workId" -> Enc.str(w.workId.value),
              "positions" -> Enc.array(w.positions)(Enc.long)
            )
          })
        case DistinctValues(_, ns, n) =>
          Vector("namespace" -> Enc.str(ns), "distinctValues" -> Enc.long(n))
        case Oversize(m, x) =>
          Vector("memberCount" -> Enc.long(m), "maxClusterMembers" -> Enc.long(x))
        case AnchorShared(entries) =>
          Vector("entries" -> Enc.array(entries) { x =>
            Enc.obj(
              "namespace" -> Enc.str(x.namespace),
              "componentDigests" -> Enc.strings(x.componentDigests)
            )
          })
        case Suffixes(f, n) => Vector("field" -> Enc.str(f), "distinctValues" -> Enc.long(n))
      })

    private object WorkCodec extends ValueCodec[SharedWork] {
      val typeName = "SharedWork"
      protected def encodeFields(v: SharedWork): Vector[(String, WireValue)] = Vector.empty
      protected def decodeFields(r: ObjReader): SharedWork = {
        val workId = r.id("workId", WorkId)
        val positions = ResolutionLex.countVector(r, "positions")
        r.finish()
        SharedWork(workId, positions)
      }
    }

    private object ShareCodec extends ValueCodec[AnchorShare] {
      val typeName = "AnchorShare"
      protected def encodeFields(v: AnchorShare): Vector[(String, WireValue)] = Vector.empty
      protected def decodeFields(r: ObjReader): AnchorShare = {
        val namespace = r.string("namespace")
        val digests = r.stringVector("componentDigests")
        r.finish()
        AnchorShare(namespace, digests)
      }
    }

    protected def decodeFields(r: ObjReader): ReviewFact = {
      val check = r.enumValue("check", ContradictionCheck)
      val fact: ReviewFact = check match {
        case ContradictionCheck.C1 | ContradictionCheck.C2 =>
          Decisions(check, r.idVector("decisionIds", MatchDecisionV2Id))
        case ContradictionCheck.C3 => SharedWorks(r.recordVector("works", WorkCodec))
        case ContradictionCheck.C4 | ContradictionCheck.C5 =>
          val ns = r.string("namespace")
          DistinctValues(check, ns, ResolutionLex.count(r, "distinctValues"))
        case ContradictionCheck.C6 =>
          val m = ResolutionLex.count(r, "memberCount")
          Oversize(m, ResolutionLex.count(r, "maxClusterMembers"))
        case ContradictionCheck.C7 => AnchorShared(r.recordVector("entries", ShareCodec))
        case ContradictionCheck.C8 =>
          val f = r.string("field")
          Suffixes(f, ResolutionLex.count(r, "distinctValues"))
      }
      r.finish()
      val e = new Errors
      ReviewFact.check(e, "$", fact)
      built(r)(if (e.result.isEmpty) Right(fact) else Left(e.result.map(rootless)))
    }

    private def rootless(x: ValidationError): ValidationError =
      if (x.path.startsWith("$.")) ValidationError(x.path.substring(2), x.message) else x
  }
}

/** One `review-queue-item-v1` record (policy section 4.4; Appendix A.7).
  *
  * `reviewItemId` is recomputed from `kind` and the key: COMPONENT_BLOCKED by
  * `ResolutionIds.reviewItemIdComponentBlocked(componentDigest)`, with `componentDigest` itself
  * recomputed from `memberMentionIds`; ORCID_SPLIT_ACROSS_RESEARCHERS by
  * `ResolutionIds.reviewItemIdOrcidSplit(researcherIds)`. The members of the other kind are null.
  * `facts` holds one fact per fired check, in `firedChecks` order.
  *
  * The producers `componentBlocked` and `orcidSplit` normalize nothing (record 302 finding 5):
  * `memberMentionIds`, `acceptedDecisionIds`, `firedChecks`, `researcherIds` and
  * `orcidObservationIds` must already be distinct and sorted, and `facts` in `firedChecks` order,
  * or the result is a Left. The ID functions they call (`ResolutionIds.componentDigest`,
  * `reviewItemIdOrcidSplit`) take their input as a set by definition (sections 4.4 and 7.5), but
  * the record still holds the lists as given, so an unsorted or repeated list is refused, never
  * repaired. Null, `Some(null)` and a null list element are a Left, never an exception.
  */
sealed abstract case class ReviewQueueItem(
    reviewItemId: ReviewQueueItemId,
    kind: ReviewItemKind,
    componentDigest: Option[String],
    memberMentionIds: Option[Vector[MentionId]],
    acceptedDecisionIds: Option[Vector[MatchDecisionV2Id]],
    firedChecks: Option[Vector[ContradictionCheck]],
    facts: Option[Vector[ReviewFact]],
    researcherIds: Option[Vector[ResearcherId]],
    orcidObservationIds: Option[Vector[ExactObservationId]],
    provenance: Provenance
) {
  def schemaVersion: String = ReviewQueueItem.schemaVersion
}

object ReviewQueueItem extends WireCodec[ReviewQueueItem] {
  val typeName = "ReviewQueueItem"
  val schemaVersion = "review-queue-item-v1"

  val Members: Vector[String] = Vector(
    "schemaVersion",
    "reviewItemId",
    "kind",
    "componentDigest",
    "memberMentionIds",
    "acceptedDecisionIds",
    "firedChecks",
    "facts",
    "researcherIds",
    "orcidObservationIds",
    "provenance"
  )

  private def build(
      reviewItemId: ReviewQueueItemId,
      kind: ReviewItemKind,
      componentDigest: Option[String],
      memberMentionIds: Option[Vector[MentionId]],
      acceptedDecisionIds: Option[Vector[MatchDecisionV2Id]],
      firedChecks: Option[Vector[ContradictionCheck]],
      facts: Option[Vector[ReviewFact]],
      researcherIds: Option[Vector[ResearcherId]],
      orcidObservationIds: Option[Vector[ExactObservationId]],
      provenance: Provenance
  ): Either[Vector[ValidationError], ReviewQueueItem] =
    Validated.build[ReviewQueueItem](
      new ReviewQueueItem(
        reviewItemId,
        kind,
        componentDigest,
        memberMentionIds,
        acceptedDecisionIds,
        firedChecks,
        facts,
        researcherIds,
        orcidObservationIds,
        provenance
      ) {}
    )(validate)

  /** A COMPONENT_BLOCKED item. `componentDigest` and the ID are computed from the members. */
  def componentBlocked(
      memberMentionIds: Vector[MentionId],
      acceptedDecisionIds: Vector[MatchDecisionV2Id],
      firedChecks: Vector[ContradictionCheck],
      facts: Vector[ReviewFact],
      provenance: Provenance
  ): Either[Vector[ValidationError], ReviewQueueItem] =
    if (memberMentionIds == null || memberMentionIds.contains(null))
      Left(Vector(ValidationError("memberMentionIds", "must not hold null")))
    else {
      val digest = ResolutionIds.componentDigest(memberMentionIds)
      ResolutionIds.reviewItemIdComponentBlocked(digest).flatMap { id =>
        build(
          id,
          ReviewItemKind.ComponentBlocked,
          Some(digest),
          Some(memberMentionIds),
          Some(acceptedDecisionIds),
          Some(firedChecks),
          Some(facts),
          None,
          None,
          provenance
        )
      }
    }

  /** An ORCID_SPLIT_ACROSS_RESEARCHERS item. The ID is computed from the researcher IDs. */
  def orcidSplit(
      researcherIds: Vector[ResearcherId],
      orcidObservationIds: Vector[ExactObservationId],
      provenance: Provenance
  ): Either[Vector[ValidationError], ReviewQueueItem] =
    ResolutionIds.reviewItemIdOrcidSplit(researcherIds).flatMap { id =>
      build(
        id,
        ReviewItemKind.OrcidSplitAcrossResearchers,
        None,
        None,
        None,
        None,
        None,
        Some(researcherIds),
        Some(orcidObservationIds),
        provenance
      )
    }

  /** The provenance-free key of an item, so a writer can compute the ID before the provenance that
    * cites it: the ID of a COMPONENT_BLOCKED item over these members.
    */
  def componentBlockedId(
      memberMentionIds: Vector[MentionId]
  ): Either[Vector[ValidationError], ReviewQueueItemId] =
    if (memberMentionIds == null || memberMentionIds.contains(null))
      Left(Vector(ValidationError("memberMentionIds", "must not hold null")))
    else ResolutionIds.reviewItemIdComponentBlocked(ResolutionIds.componentDigest(memberMentionIds))

  private def nullOn(e: Errors, kind: ReviewItemKind, key: String, value: Option[_]): Unit =
    e.when(value.isDefined, key, "must be null on " + kind.wire)

  def validate(v: ReviewQueueItem): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.reviewItemId == null, "reviewItemId", "must not be null")
    e.when(v.kind == null, "kind", "must not be null")
    Vector(
      "componentDigest" -> v.componentDigest,
      "memberMentionIds" -> v.memberMentionIds,
      "acceptedDecisionIds" -> v.acceptedDecisionIds,
      "firedChecks" -> v.firedChecks,
      "facts" -> v.facts,
      "researcherIds" -> v.researcherIds,
      "orcidObservationIds" -> v.orcidObservationIds
    ).foreach { case (k, x) => ResolutionLex.noNullOption(e, k, x) }
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) v.kind match {
      case ReviewItemKind.ComponentBlocked =>
        nullOn(e, v.kind, "researcherIds", v.researcherIds)
        nullOn(e, v.kind, "orcidObservationIds", v.orcidObservationIds)
        blockedMembers(e, v)
      case ReviewItemKind.OrcidSplitAcrossResearchers =>
        Vector(
          "componentDigest" -> v.componentDigest,
          "memberMentionIds" -> v.memberMentionIds,
          "acceptedDecisionIds" -> v.acceptedDecisionIds,
          "firedChecks" -> v.firedChecks,
          "facts" -> v.facts
        ).foreach { case (k, x) => nullOn(e, v.kind, k, x) }
        v.researcherIds match {
          case None      => e.add("researcherIds", "is required on " + v.kind.wire)
          case Some(ids) =>
            ResolutionLex.ascendingIds(e, "researcherIds", ids)
            e.when(ids.size < 2, "researcherIds", "needs at least two researcher IDs")
            if (e.result.isEmpty)
              ResolutionIds.reviewItemIdOrcidSplit(ids) match {
                case Right(expected) =>
                  e.when(
                    expected != v.reviewItemId,
                    "reviewItemId",
                    "is not the rqi1 function of the key; expected " + expected.value
                  )
                case Left(errors) => e.addAll("reviewItemId", errors)
              }
        }
        v.orcidObservationIds match {
          case None      => e.add("orcidObservationIds", "is required on " + v.kind.wire)
          case Some(ids) =>
            e.nonEmpty("orcidObservationIds", ids)
            ResolutionLex.ascendingIds(e, "orcidObservationIds", ids)
        }
    }
    e.result
  }

  private def blockedMembers(e: Errors, v: ReviewQueueItem): Unit = {
    val k = v.kind.wire
    (v.memberMentionIds, v.acceptedDecisionIds, v.firedChecks, v.facts, v.componentDigest) match {
      case (Some(members), Some(accepted), Some(checks), Some(facts), Some(digest)) =>
        ResolutionLex.ascendingIds(e, "memberMentionIds", members)
        e.when(members.size < 2, "memberMentionIds", "needs at least two member mention IDs")
        e.nonEmpty("acceptedDecisionIds", accepted)
        ResolutionLex.ascendingIds(e, "acceptedDecisionIds", accepted)
        e.nonEmpty("firedChecks", checks)
        if (checks.contains(null)) e.add("firedChecks", "must not contain null elements")
        else ResolutionLex.ascending(e, "firedChecks", checks.map(_.wire))
        if (facts.contains(null)) e.add("facts", "must not contain null elements")
        else {
          facts.zipWithIndex.foreach { case (f, i) => ReviewFact.check(e, "facts[" + i + "]", f) }
          e.when(
            facts.size != checks.size || facts.zip(checks).exists { case (f, c) => f.check != c },
            "facts",
            "must hold one fact per fired check, in firedChecks order"
          )
        }
        e.when(!ResolutionLex.isHex64(digest), "componentDigest", "must be 64 lowercase hex")
        if (e.result.isEmpty) {
          val expected = ResolutionIds.componentDigest(members)
          e.when(
            expected != digest,
            "componentDigest",
            "is not the digest of memberMentionIds; expected " + expected
          )
          ResolutionIds.reviewItemIdComponentBlocked(digest) match {
            case Right(id) =>
              e.when(
                id != v.reviewItemId,
                "reviewItemId",
                "is not the rqi1 function of the key; expected " + id.value
              )
            case Left(errors) => e.addAll("reviewItemId", errors)
          }
        }
      case _ =>
        Vector(
          "componentDigest" -> v.componentDigest,
          "memberMentionIds" -> v.memberMentionIds,
          "acceptedDecisionIds" -> v.acceptedDecisionIds,
          "firedChecks" -> v.firedChecks,
          "facts" -> v.facts
        ).foreach { case (key, x) => e.when(x.isEmpty, key, "is required on " + k) }
    }
  }

  protected def encodeFields(v: ReviewQueueItem): Vector[(String, WireValue)] =
    Vector(
      "reviewItemId" -> Enc.str(v.reviewItemId.value),
      "kind" -> Enc.str(v.kind.wire),
      "componentDigest" -> Enc.optional(v.componentDigest)(Enc.str),
      "memberMentionIds" -> Enc.optional(v.memberMentionIds)(Enc.ids),
      "acceptedDecisionIds" -> Enc.optional(v.acceptedDecisionIds)(Enc.ids),
      "firedChecks" -> Enc.optional(v.firedChecks)(cs => Enc.strings(cs.map(_.wire))),
      "facts" -> Enc.optional(v.facts)(fs => Enc.array(fs)(f => ReviewFact.Codec.toWire(f))),
      "researcherIds" -> Enc.optional(v.researcherIds)(Enc.ids),
      "orcidObservationIds" -> Enc.optional(v.orcidObservationIds)(Enc.ids),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): ReviewQueueItem = {
    val reviewItemId = r.id("reviewItemId", ReviewQueueItemId)
    val kind = r.enumValue("kind", ReviewItemKind)
    val componentDigest = r.optString("componentDigest")
    val memberMentionIds = ResolutionLex.optIdVector(r, "memberMentionIds", MentionId)
    val acceptedDecisionIds = ResolutionLex.optIdVector(r, "acceptedDecisionIds", MatchDecisionV2Id)
    val firedChecks = r.value("firedChecks") match {
      case WireValue.WNull => None
      case _               => Some(r.enumVector("firedChecks", ContradictionCheck))
    }
    val facts = r.value("facts") match {
      case WireValue.WNull => None
      case _               => Some(r.recordVector("facts", ReviewFact.Codec))
    }
    val researcherIds = ResolutionLex.optIdVector(r, "researcherIds", ResearcherId)
    val orcidObservationIds =
      ResolutionLex.optIdVector(r, "orcidObservationIds", ExactObservationId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      build(
        reviewItemId,
        kind,
        componentDigest,
        memberMentionIds,
        acceptedDecisionIds,
        firedChecks,
        facts,
        researcherIds,
        orcidObservationIds,
        provenance
      )
    )
  }

  /** One artifact line: strict UTF-8 and the canonical encoding (see `ResolutionWire`). */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], ReviewQueueItem] =
    ResolutionWire.decodeLine(this, line)
}
