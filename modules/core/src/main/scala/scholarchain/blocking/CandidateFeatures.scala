package scholarchain.blocking

import scholarchain.domain.{
  CandidateFeature,
  CandidateSide,
  ExactConflictId,
  ExactConflictKind,
  ExactGroupId,
  ExactIdentifierConflict,
  ExactIdentifierObservation,
  FeatureStatus,
  IdentifierNamespace,
  PairOrder,
  SourceRef,
  SourceSubjectKind,
  UnsignedUtf8,
  ValidationError
}

// Policy candidate-features-v1. The only specification is
// modules/entity-resolution/policy/candidate-features-v1.md (owner entity-resolution-engineer).
// This file implements it; a change of a name, kind, definition, allowed status or missing rule
// needs a new label and an entity-resolution-engineer consult review.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. A feature is a measured fact about two
// records that a blocking key brought together. It is not a score, a similarity judgement, a
// threshold, a confidence or a match decision, and nothing here combines features.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes, case objects and pattern-match tables only.

/** The kind of a feature value: COUNT (>= 0), FLAG (0 or 1) or DISTANCE (>= 0). */
sealed abstract class FeatureKind(val wire: String)

object FeatureKind {
  case object Count extends FeatureKind("COUNT")
  case object Flag extends FeatureKind("FLAG")
  case object Distance extends FeatureKind("DISTANCE")

  val values: Vector[FeatureKind] = Vector(Count, Flag, Distance)

  /** None when `value` is a value of `kind`, otherwise the reason. */
  def valueProblem(kind: FeatureKind, value: Long): Option[String] =
    kind match {
      case Flag => if (value == 0L || value == 1L) None else Some("a FLAG is 0 or 1, got " + value)
      case _ => if (value >= 0L) None else Some("a " + kind.wire + " is at least 0, got " + value)
    }
}

/** One catalog entry: its name, its kind and the statuses it allows. */
final case class FeatureSpec(name: String, kind: FeatureKind, allowed: Vector[FeatureStatus])

/** The pure functions of `candidate-features-v1`. They read the two `candidate-side-v1` values
  * only: no block, block size, run bound or corpus statistic.
  */
object CandidateFeatures {

  /** The label of this feature set. Records carry it as `featureSetVersion`. */
  val Version: String = "candidate-features-v1"

  /** The exact allowlist of feature labels a record may carry. */
  val supported: Vector[String] = Vector(Version)

  /** The policy constant of section 2.4: a family longer than this many code points is not measured
    * by `name.familyEditDistance`.
    */
  val FamilyLengthLimit: Int = 128

  /** Pins the side codec the features read, and the blocking label whose text rules they use. A
    * change of either needs a new feature label.
    */
  def binding: Vector[(String, String)] =
    Vector(
      "candidate-side" -> CandidateSide.schemaVersion,
      "blocking-key" -> BlockingPolicy.Version
    )

  private def bySide: Vector[FeatureStatus] =
    Vector(
      FeatureStatus.MissingLeft,
      FeatureStatus.MissingRight,
      FeatureStatus.MissingBoth,
      FeatureStatus.Present
    )

  private def presentOnly: Vector[FeatureStatus] = Vector(FeatureStatus.Present)

  private def notApplicableOnly: Vector[FeatureStatus] = Vector(FeatureStatus.NotApplicable)

  private def all: Vector[FeatureStatus] = FeatureStatus.NotApplicable +: bySide

  private def spec(name: String, kind: FeatureKind, allowed: Vector[FeatureStatus]): FeatureSpec =
    FeatureSpec(name, kind, allowed)

  /** The 22 MENTION entries of section 3, in name order. */
  def mentionCatalog: Vector[FeatureSpec] =
    Vector(
      spec("affiliation.institutionInter", FeatureKind.Count, notApplicableOnly),
      spec("coauthor.keyInter", FeatureKind.Count, bySide),
      spec("coauthor.keyUnion", FeatureKind.Count, bySide),
      spec("exactId.conflictsLeft", FeatureKind.Count, presentOnly),
      spec("exactId.conflictsRight", FeatureKind.Count, presentOnly),
      spec("exactId.orcidDisjoint", FeatureKind.Flag, bySide),
      spec("exactId.orcidShared", FeatureKind.Flag, bySide),
      spec("name.familyEditDistance", FeatureKind.Distance, all),
      spec("name.familyEqual", FeatureKind.Flag, bySide),
      spec("name.firstGivenEqual", FeatureKind.Flag, all),
      spec("name.foldedEqual", FeatureKind.Flag, presentOnly),
      spec("name.initialsCompatible", FeatureKind.Flag, bySide),
      spec("name.tokenInter", FeatureKind.Count, presentOnly),
      spec("name.tokenUnion", FeatureKind.Count, presentOnly),
      spec("position.left", FeatureKind.Count, presentOnly),
      spec("position.right", FeatureKind.Count, presentOnly),
      spec("teamSize.left", FeatureKind.Count, presentOnly),
      spec("teamSize.right", FeatureKind.Count, presentOnly),
      spec("work.exactIdShared", FeatureKind.Flag, bySide),
      spec("work.titleTokenInter", FeatureKind.Count, presentOnly),
      spec("work.titleTokenUnion", FeatureKind.Count, presentOnly),
      spec("work.yearDistance", FeatureKind.Distance, bySide)
    )

  /** The 18 WORK entries of section 4, in name order. */
  def workCatalog: Vector[FeatureSpec] =
    Vector(
      spec("authors.countLeft", FeatureKind.Count, presentOnly),
      spec("authors.countRight", FeatureKind.Count, presentOnly),
      spec("authors.firstFamilyEqual", FeatureKind.Flag, bySide),
      spec("authors.keyInter", FeatureKind.Count, presentOnly),
      spec("authors.keyUnion", FeatureKind.Count, presentOnly),
      spec("authors.positionalFamilyEqualCount", FeatureKind.Count, presentOnly),
      spec("exactId.conflictsLeft", FeatureKind.Count, presentOnly),
      spec("exactId.conflictsRight", FeatureKind.Count, presentOnly),
      spec("exactId.doiDisjoint", FeatureKind.Flag, bySide),
      spec("exactId.doiShared", FeatureKind.Flag, bySide),
      spec("title.foldedEqual", FeatureKind.Flag, presentOnly),
      spec("title.tokenCountLeft", FeatureKind.Count, presentOnly),
      spec("title.tokenCountRight", FeatureKind.Count, presentOnly),
      spec("title.tokenInter", FeatureKind.Count, presentOnly),
      spec("title.tokenUnion", FeatureKind.Count, presentOnly),
      spec("title.tokensEqual", FeatureKind.Flag, presentOnly),
      spec("venue.equal", FeatureKind.Flag, notApplicableOnly),
      spec("year.distance", FeatureKind.Distance, bySide)
    )

  /** The closed catalog of a subject kind: MENTION or WORK. Empty for any other kind. */
  def catalog(kind: SourceSubjectKind): Vector[FeatureSpec] =
    kind match {
      case SourceSubjectKind.Mention => mentionCatalog
      case SourceSubjectKind.Work    => workCatalog
      case _                         => Vector.empty
    }

  /** The catalog of a supported feature label, or None for an unsupported one. */
  def catalog(featureSetVersion: String, kind: SourceSubjectKind): Option[Vector[FeatureSpec]] =
    if (featureSetVersion == Version) Some(catalog(kind)) else None

  // ---- shared definitions (section 2) --------------------------------------------------------------

  /** The values of one side that the features read. */
  private final class SideValues(val side: CandidateSide) {
    val name: Option[NameParts] = side.normalizedName.map(BlockingText.name)
    val authors: Vector[NameParts] = side.authorNames.map(BlockingText.name)
    val teamSize: Long = side.authorNames.size.toLong
    val title: TitleParts = BlockingText.title(side.normalizedTitle)
    val titleSet: Set[String] = title.tokens.toSet
    val firstFamily: Option[String] = authors.headOption.flatMap(_.family)

    private def authorKey(np: NameParts): Option[String] =
      np.family.map(f => f + "|" + np.i1.getOrElse("_"))

    /** `CK(m)`: the author keys of the other authors of the mention's own work. */
    val coauthorKeys: Set[String] =
      authors.zipWithIndex
        .collect {
          case (np, p) if !side.position.contains(p) => authorKey(np)
        }
        .flatten
        .toSet

    /** `AK(w)`: the author keys of all the work's authors. */
    val authorKeys: Set[String] = authors.flatMap(authorKey).toSet

    private def valuesOf(ns: IdentifierNamespace): Set[String] =
      side.identifiers.filter(_.namespace == ns).map(_.normalizedValue).toSet

    val orcids: Set[String] = valuesOf(IdentifierNamespace.Orcid)
    val dois: Set[String] = valuesOf(IdentifierNamespace.Doi)

    /** `WV`: the (namespace, value) pairs in the work namespaces. */
    val workValues: Set[(IdentifierNamespace, String)] =
      side.identifiers
        .filter(i =>
          i.namespace == IdentifierNamespace.Doi || i.namespace == IdentifierNamespace.OpenAlexWork
        )
        .map(i => (i.namespace, i.normalizedValue))
        .toSet

    val conflictCount: Long = side.conflictIds.distinct.size.toLong
  }

  private def flag(b: Boolean): Long = if (b) 1L else 0L

  /** One computed feature, before it is checked by the record factory. */
  private final case class Computed(status: FeatureStatus, value: Option[Long])

  private def present(value: Long): Computed = Computed(FeatureStatus.Present, Some(value))

  private val notApplicable: Computed = Computed(FeatureStatus.NotApplicable, None)

  /** "MISSING by side": BOTH when both sides lack the input, LEFT or RIGHT for one side. */
  private def missingBySide(leftMissing: Boolean, rightMissing: Boolean)(
      value: => Long
  ): Computed =
    if (leftMissing && rightMissing) Computed(FeatureStatus.MissingBoth, None)
    else if (leftMissing) Computed(FeatureStatus.MissingLeft, None)
    else if (rightMissing) Computed(FeatureStatus.MissingRight, None)
    else present(value)

  private def mentionValues(l: SideValues, r: SideValues): Vector[Computed] = {
    val ln = l.name.getOrElse(BlockingText.name(""))
    val rn = r.name.getOrElse(BlockingText.name(""))
    val lFamily = ln.family
    val rFamily = rn.family
    val longFamily =
      lFamily.exists(f => BlockingText.codePointLength(f) > FamilyLengthLimit) ||
        rFamily.exists(f => BlockingText.codePointLength(f) > FamilyLengthLimit)
    val initialG1 =
      ln.g1.exists(g => BlockingText.codePointLength(g) == 1) ||
        rn.g1.exists(g => BlockingText.codePointLength(g) == 1)
    val lNames = ln.tokens.toSet
    val rNames = rn.tokens.toSet
    Vector(
      notApplicable,
      missingBySide(l.teamSize == 1L, r.teamSize == 1L)(
        (l.coauthorKeys intersect r.coauthorKeys).size.toLong
      ),
      missingBySide(l.teamSize == 1L, r.teamSize == 1L)(
        (l.coauthorKeys union r.coauthorKeys).size.toLong
      ),
      present(l.conflictCount),
      present(r.conflictCount),
      missingBySide(l.orcids.isEmpty, r.orcids.isEmpty)(
        flag((l.orcids intersect r.orcids).isEmpty)
      ),
      missingBySide(l.orcids.isEmpty, r.orcids.isEmpty)(
        flag((l.orcids intersect r.orcids).nonEmpty)
      ),
      if (longFamily) notApplicable
      else
        missingBySide(lFamily.isEmpty, rFamily.isEmpty)(
          BlockingText.levenshtein(lFamily.getOrElse(""), rFamily.getOrElse("")).toLong
        ),
      missingBySide(lFamily.isEmpty, rFamily.isEmpty)(flag(lFamily == rFamily)),
      if (initialG1) notApplicable
      else missingBySide(ln.g1.isEmpty, rn.g1.isEmpty)(flag(ln.g1 == rn.g1)),
      present(flag(l.side.normalizedName == r.side.normalizedName)),
      missingBySide(ln.givenTokens.isEmpty, rn.givenTokens.isEmpty)(
        flag(ln.initials.startsWith(rn.initials) || rn.initials.startsWith(ln.initials))
      ),
      present((lNames intersect rNames).size.toLong),
      present((lNames union rNames).size.toLong),
      present(l.side.position.getOrElse(0).toLong),
      present(r.side.position.getOrElse(0).toLong),
      present(l.teamSize),
      present(r.teamSize),
      missingBySide(l.workValues.isEmpty, r.workValues.isEmpty)(
        flag((l.workValues intersect r.workValues).nonEmpty)
      ),
      present((l.titleSet intersect r.titleSet).size.toLong),
      present((l.titleSet union r.titleSet).size.toLong),
      missingBySide(l.side.year.isEmpty, r.side.year.isEmpty)(
        math.abs(l.side.year.getOrElse(0).toLong - r.side.year.getOrElse(0).toLong)
      )
    )
  }

  private def workValues(l: SideValues, r: SideValues): Vector[Computed] = {
    val positional = l.authors
      .zip(r.authors)
      .count { case (a, b) => a.family.isDefined && a.family == b.family }
      .toLong
    Vector(
      present(l.teamSize),
      present(r.teamSize),
      missingBySide(l.firstFamily.isEmpty, r.firstFamily.isEmpty)(
        flag(l.firstFamily == r.firstFamily)
      ),
      present((l.authorKeys intersect r.authorKeys).size.toLong),
      present((l.authorKeys union r.authorKeys).size.toLong),
      present(positional),
      present(l.conflictCount),
      present(r.conflictCount),
      missingBySide(l.dois.isEmpty, r.dois.isEmpty)(flag((l.dois intersect r.dois).isEmpty)),
      missingBySide(l.dois.isEmpty, r.dois.isEmpty)(flag((l.dois intersect r.dois).nonEmpty)),
      present(flag(l.side.normalizedTitle == r.side.normalizedTitle)),
      present(l.titleSet.size.toLong),
      present(r.titleSet.size.toLong),
      present((l.titleSet intersect r.titleSet).size.toLong),
      present((l.titleSet union r.titleSet).size.toLong),
      present(flag(l.title.tokens == r.title.tokens)),
      notApplicable,
      missingBySide(l.side.year.isEmpty, r.side.year.isEmpty)(
        math.abs(l.side.year.getOrElse(0).toLong - r.side.year.getOrElse(0).toLong)
      )
    )
  }

  private def pairProblems(left: CandidateSide, right: CandidateSide): Vector[ValidationError] =
    if (left == null || right == null) Vector(ValidationError("$", "both sides are required"))
    else {
      val b = Vector.newBuilder[ValidationError]
      if (left.subjectKind != right.subjectKind)
        b += ValidationError("right.subjectKind", "must equal the left side's subject kind")
      if (
        left.subjectKind != SourceSubjectKind.Mention && left.subjectKind != SourceSubjectKind.Work
      )
        b += ValidationError("left.subjectKind", "must be WORK or MENTION")
      PairOrder.problem(left.subjectId, right.subjectId).foreach { m =>
        b += ValidationError("right.subjectId", m)
      }
      Vector(left -> "left", right -> "right").foreach { case (s, p) =>
        if (s.featureSetVersion != Version)
          b += ValidationError(p + ".featureSetVersion", "must be " + Version)
        if (!BlockingPolicy.supported.contains(s.blockingPolicyVersion))
          b += ValidationError(p + ".blockingPolicyVersion", "is not a supported blocking label")
      }
      b.result()
    }

  /** Every feature of the catalog of the pair's kind, in name order. `left` and `right` must be in
    * `PairOrder` canonical order: `left.subjectId < right.subjectId` under UnsignedUtf8.
    */
  def compute(
      left: CandidateSide,
      right: CandidateSide
  ): Either[Vector[ValidationError], Vector[CandidateFeature]] = {
    val problems = pairProblems(left, right)
    if (problems.nonEmpty) Left(problems)
    else {
      val l = new SideValues(left)
      val r = new SideValues(right)
      val specs = catalog(left.subjectKind)
      val computed =
        if (left.subjectKind == SourceSubjectKind.Mention) mentionValues(l, r) else workValues(l, r)
      val built = specs.zip(computed).map { case (s, c) =>
        CandidateFeature.create(s.name, c.status, c.value)
      }
      val errors = built.collect { case Left(es) => es }.flatten
      if (errors.nonEmpty) Left(errors) else Right(built.collect { case Right(f) => f })
    }
  }

  // ---- group and conflict citations (section 6) -----------------------------------------------------

  /** `exactGroupIds`: the groupId of every J04 group whose (namespace, normalizedValue) both sides
    * carry, sorted ascending under UnsignedUtf8 and distinct. A carried value with no group on
    * either side cites none. The two sides must agree on the group of a shared value, otherwise a
    * Left (their attachments disagree).
    */
  def exactGroupIds(
      left: CandidateSide,
      right: CandidateSide
  ): Either[Vector[ValidationError], Vector[ExactGroupId]] =
    if (left == null || right == null) Left(Vector(ValidationError("$", "both sides are required")))
    else {
      val rightByKey =
        right.identifiers.map(i => (i.namespace, i.normalizedValue) -> i.groupId).toMap
      val shared =
        left.identifiers.filter(i => rightByKey.contains((i.namespace, i.normalizedValue)))
      val disagreeing =
        shared.filter(i => rightByKey((i.namespace, i.normalizedValue)) != i.groupId)
      if (disagreeing.nonEmpty)
        Left(
          disagreeing.map(i =>
            ValidationError(
              "identifiers",
              "the two sides cite different groups for one shared " + i.namespace.wire + " value"
            )
          )
        )
      else {
        val ids = shared.flatMap(_.groupId).map(_.value).distinct
        val sorted = UnsignedUtf8.sorted(ids)
        Right(sorted.flatMap(v => ExactGroupId.parse(v).toOption))
      }
    }

  /** `exactConflictIds`: `C(left) ∪ C(right)`, sorted ascending under UnsignedUtf8 and distinct. */
  def exactConflictIds(left: CandidateSide, right: CandidateSide): Vector[ExactConflictId] = {
    val ids = UnsignedUtf8.sorted((left.conflictIds ++ right.conflictIds).map(_.value).distinct)
    ids.flatMap(v => ExactConflictId.parse(v).toOption)
  }

  /** Whether the scope of `conflict` contains the subject (section 2.7), given the subject's own
    * J03 observations. S: the conflict's `subjectId` is the subject and its (sourceType, snapshot,
    * recordId) is the subject's source (PC-9). K: a WORK with an observation of the conflict's key
    * from the conflict's (sourceType, snapshot). M: a MENTION with an observation of the conflict's
    * key from the conflict's (sourceType, snapshot, recordId). Oversize conflicts are included:
    * their scope scalars stay when their lists are empty.
    */
  def conflictContains(
      conflict: ExactIdentifierConflict,
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      observations: Vector[ExactIdentifierObservation]
  ): Boolean =
    if (conflict == null || subjectKind == null || subjectId == null || source == null) false
    else {
      def observed(sameRecord: Boolean): Boolean =
        observations != null && observations.exists { o =>
          o != null && o.subjectKind == subjectKind && o.subjectId == subjectId &&
          o.namespace == conflict.namespace && conflict.normalizedValue.contains(
            o.normalizedValue
          ) &&
          o.source.sourceType == conflict.sourceType && o.source.snapshot == conflict.snapshot &&
          (!sameRecord || conflict.recordId.contains(o.source.recordId))
        }
      conflict.kind match {
        case ExactConflictKind.MultipleValuesOnSubject =>
          conflict.subjectId.contains(subjectId) && conflict.sourceType == source.sourceType &&
          conflict.snapshot == source.snapshot && conflict.recordId.contains(source.recordId)
        case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
          subjectKind == SourceSubjectKind.Work && observed(sameRecord = false)
        case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
          subjectKind == SourceSubjectKind.Mention && observed(sameRecord = true)
      }
    }
}
