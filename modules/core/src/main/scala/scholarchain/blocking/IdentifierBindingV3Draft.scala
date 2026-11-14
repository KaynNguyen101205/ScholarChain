package scholarchain.blocking

import scholarchain.domain.{
  Errors,
  ExactConflictKind,
  ExactIdentifierRulesV2Draft,
  IdentifierNamespaceV2Draft,
  SourceIdentifierNormalizationV2Draft,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  Text,
  UnsignedUtf8,
  ValidationError
}

// DRAFT policy candidate-features-v3, sections 2.7 to 2.9 (D6, OQ-EI-5): the bound identifier
// label, the identifier value sets AX, S2P, S2C and RU, and the restated conflict scopes S, K and M
// over the eight namespaces of the DRAFT exact-identifier-v2. Specification: the DRAFT
// modules/entity-resolution/policy/candidate-features-v3.md, revision D7 (SHA-256 a0479ed8...f7b4,
// owner entity-resolution-engineer; sections 2.7 to 2.9 as in D6 a7a0835f...2bdd), written against
// exact-identifier-v2.md D6 (3c90056e...9d80). NOT ACCEPTED, adopted by nothing (work order
// 5A-DOM-876, record 885; consult advisories V1 to V3 of record 893).
//
// UNWIRED. No blocking label states a bound identifier label yet (BlockingPolicy.bindingFor is
// unchanged and knows no blocking-key-v3), no exact-identifier-observation-v2 or -conflict-v2 record
// exists, and no codec, job or configuration reads anything here. The values below are in-memory
// only, with no wire form, no schema version and no ID.
//
// Identifier agreement is evidence inside a decision, never a decision by itself. No field read
// here is an explicit source link between a preprint and its publication (exact-identifier-v2
// section 5.1.2, EI-PC-12): nothing here can support SAME for such a pair.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12).

/** The bound identifier label of a candidate run (spec section 2.7): the `policyVersion` of the one
  * identifier run it binds. Fixed by the blocking label, never per run or per pair (PC-49).
  */
sealed abstract class IdentifierBindingV3Draft(val label: String) extends java.io.Serializable

object IdentifierBindingV3Draft {

  /** `exact-identifier-v1`: the five identifier entries are NOT_APPLICABLE (PC-48), and every other
    * entry has its D5 value.
    */
  case object ExactIdentifierV1 extends IdentifierBindingV3Draft("exact-identifier-v1")

  /** `exact-identifier-v2` (DRAFT): the value sets and `DX` of section 2.8, the `C(x)` of 2.9. */
  case object ExactIdentifierV2 extends IdentifierBindingV3Draft("exact-identifier-v2")

  val values: Vector[IdentifierBindingV3Draft] = Vector(ExactIdentifierV1, ExactIdentifierV2)

  /** The binding of a label; None for any other value, which is refused. */
  def fromLabel(label: String): Option[IdentifierBindingV3Draft] = values.find(_.label == label)
}

/** `AX(w)`, `S2P(w)`, `S2C(w)` and `RU(w)` of one work under an `exact-identifier-v2` binding (spec
  * section 2.8): the distinct normalized values of `arxiv`, `semantic-scholar-paper`,
  * `semantic-scholar-corpus` and `repository-url` observed on the work itself. Each is strictly
  * ascending under UnsignedUtf8 and may be empty. Built only by
  * [[WorkIdentifierSetsV3Draft.create]] or [[WorkIdentifierSetsV3Draft.fromObservations]]. None of
  * them is a carried value `CV(x)` (PC-50).
  */
sealed abstract case class WorkIdentifierSetsV3Draft(
    arxiv: Vector[String],
    s2Paper: Vector[String],
    s2Corpus: Vector[String],
    repository: Vector[String]
)

object WorkIdentifierSetsV3Draft {
  import IdentifierNamespaceV2Draft.{
    Arxiv,
    RepositoryUrl,
    SemanticScholarCorpus,
    SemanticScholarPaper
  }

  /** The four sets in the order `AX`, `S2P`, `S2C`, `RU`, with their namespaces. */
  val namespaces: Vector[IdentifierNamespaceV2Draft] =
    Vector(Arxiv, SemanticScholarPaper, SemanticScholarCorpus, RepositoryUrl)

  /** Spec section 7: each set strictly ascending under UnsignedUtf8, and each element a fixed point
    * of its namespace's `source-identifier-normalization-v2` normalizer in the dedicated context
    * (the K1 test of exact-identifier-v2 section 1).
    */
  def create(
      arxiv: Vector[String],
      s2Paper: Vector[String],
      s2Corpus: Vector[String],
      repository: Vector[String]
  ): Either[Vector[ValidationError], WorkIdentifierSetsV3Draft] = {
    val e = new Errors
    Vector(
      "arxiv" -> arxiv,
      "s2Paper" -> s2Paper,
      "s2Corpus" -> s2Corpus,
      "repository" -> repository
    )
      .zip(namespaces)
      .foreach { case ((path, values), ns) =>
        if (values == null || values.exists(_ == null))
          e.add(path, "must not be null or contain null")
        else {
          val notFixed = values.zipWithIndex.filterNot { case (v, _) =>
            SourceIdentifierNormalizationV2Draft.isFixedPoint(ns, v)
          }
          notFixed.foreach { case (_, i) =>
            e.add(
              path + "[" + i + "]",
              "must be a normalized " + ns.wire + " value: a fixed point of " +
                SourceIdentifierNormalizationV2Draft.Version + " in the dedicated context"
            )
          }
          // The order is checked only over fixed points, which are well-formed tokens, so
          // UnsignedUtf8.compare is never reached with a null or an unpaired surrogate (record 895,
          // F1).
          if (notFixed.isEmpty && !UnsignedUtf8.isStrictlyAscending(values))
            e.add(path, "must be strictly ascending under UnsignedUtf8")
        }
      }
    if (e.result.nonEmpty) Left(e.result)
    else Right(new WorkIdentifierSetsV3Draft(arxiv, s2Paper, s2Corpus, repository) {})
  }

  /** The four sets of a work from its own observations, given as (namespace, normalized value).
    * Observations in `doi`, `openalex-work`, `orcid` and `openalex-author` are not read here; `DX`
    * and `WIDV` stay the side's v2 values.
    */
  def fromObservations(
      observations: Vector[(IdentifierNamespaceV2Draft, String)]
  ): Either[Vector[ValidationError], WorkIdentifierSetsV3Draft] =
    if (
      observations == null ||
      observations.exists(o => o == null || o._1 == null || o._2 == null)
    )
      Left(Vector(ValidationError("observations", "must not be null or contain null")))
    else if (observations.exists(o => namespaces.contains(o._1) && !Text.isToken(o._2)))
      // refused before sorting: UnsignedUtf8 is never reached with an unpaired surrogate (record
      // 895, F1)
      Left(
        Vector(
          ValidationError(
            "observations",
            "every arxiv, semantic-scholar and repository-url value must be a token"
          )
        )
      )
    else {
      def of(ns: IdentifierNamespaceV2Draft): Vector[String] =
        UnsignedUtf8.sorted(observations.filter(_._1 == ns).map(_._2).distinct)
      create(of(Arxiv), of(SemanticScholarPaper), of(SemanticScholarCorpus), of(RepositoryUrl))
    }

  /** The four sets, all empty. */
  def empty: WorkIdentifierSetsV3Draft =
    new WorkIdentifierSetsV3Draft(
      Vector.empty[String],
      Vector.empty[String],
      Vector.empty[String],
      Vector.empty[String]
    ) {}
}

/** One observation of the bound `exact-identifier-v2` run, held in memory (no
  * `exact-identifier-observation-v2` record exists): the subject, the namespace, the normalized
  * value and the observation's single source.
  */
final case class IdentifierObservationV3Draft(
    subjectKind: SourceSubjectKind,
    subjectId: String,
    namespace: IdentifierNamespaceV2Draft,
    normalizedValue: String,
    source: SourceRef
)

/** One conflict of the bound `exact-identifier-v2` run, held in memory (no
  * `exact-identifier-conflict-v2` record exists). The scope scalars follow the v1 record: an S
  * conflict carries its `subjectId` and `recordId`, a K conflict its `normalizedValue`, an M
  * conflict its `normalizedValue` and `recordId`. Oversize conflicts keep these scalars, so their
  * scope is exact.
  */
final case class IdentifierConflictV3Draft(
    kind: ExactConflictKind,
    namespace: IdentifierNamespaceV2Draft,
    sourceType: SourceType,
    snapshot: String,
    recordId: Option[String],
    subjectId: Option[String],
    normalizedValue: Option[String]
)

/** Spec section 2.9: the conflict scopes S, K and M restated for an `exact-identifier-v2` binding.
  * Under an `exact-identifier-v1` binding, `C(x)` stays `candidate-features-v1` section 2.7 exactly
  * (`CandidateFeatures.conflictContains`), which this object does not touch.
  */
object ConflictScopesV3Draft {
  import IdentifierNamespaceV2Draft._

  /** The closed applicability table of exact-identifier-v2 section 3.1: S on every namespace except
    * `repository-url`; K on `doi`, `openalex-work`, `arxiv`, `semantic-scholar-paper` and
    * `semantic-scholar-corpus`; M on `orcid` and `openalex-author` only. `repository-url` carries
    * no conflict at all (section 3.4), and the four new namespaces no M conflict.
    */
  def applies(kind: ExactConflictKind, namespace: IdentifierNamespaceV2Draft): Boolean =
    if (kind == null || namespace == null) false
    else
      kind match {
        case ExactConflictKind.MultipleValuesOnSubject           => namespace != RepositoryUrl
        case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
          Vector[IdentifierNamespaceV2Draft](
            Doi,
            OpenAlexWork,
            Arxiv,
            SemanticScholarPaper,
            SemanticScholarCorpus
          ).contains(namespace)
        case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
          namespace == Orcid || namespace == OpenAlexAuthor
      }

  /** None when `conflict` can be produced under `exact-identifier-v2`, otherwise the reason. A
    * conflict that cannot be produced (a `repository-url` conflict, an M conflict in a new
    * namespace, a K conflict in `orcid` or `openalex-author`) is never counted: a candidate run
    * that meets one refuses its identifier binding (section 2.9; section 11 item 5). A K or M key
    * in `doi` must also pass the `-v2` K1 rule, so a routed-prefix `doi` key is refused too. A
    * conflict that lacks the scope scalars of its kind (S: `subjectId` and `recordId`; K:
    * `normalizedValue`; M: `normalizedValue` and `recordId`) is refused, never read as an empty
    * scope (record 893, V3). Never throws.
    */
  def conflictProblem(conflict: IdentifierConflictV3Draft): Option[String] =
    if (conflict == null || conflict.kind == null || conflict.namespace == null)
      Some("a conflict, its kind and its namespace are required")
    else if (hasNullMember(conflict))
      Some("a conflict's source type, snapshot and scope members must not be null")
    else if (!Text.isToken(conflict.snapshot))
      Some("a conflict's snapshot must be a token")
    else if (missingScalars(conflict).nonEmpty)
      Some(
        "a " + conflict.kind.wire + " conflict must carry its scope scalars: " +
          missingScalars(conflict).mkString(", ") + " missing"
      )
    else if (malformedScalars(conflict).nonEmpty)
      Some(
        "a conflict's scope members must be tokens when present: " +
          malformedScalars(conflict).mkString(", ")
      )
    else if (!applies(conflict.kind, conflict.namespace))
      Some(
        "a " + conflict.kind.wire + " conflict in " + conflict.namespace.wire +
          " cannot be produced under exact-identifier-v2: the run refuses its identifier binding"
      )
    else
      conflict.normalizedValue.flatMap(v =>
        ExactIdentifierRulesV2Draft.keyProblem(conflict.namespace, v)
      )

  private def hasNullMember(conflict: IdentifierConflictV3Draft): Boolean =
    conflict.sourceType == null || conflict.snapshot == null || conflict.recordId == null ||
      conflict.subjectId == null || conflict.normalizedValue == null

  /** The scope scalars of the conflict's kind that it lacks. */
  private def missingScalars(conflict: IdentifierConflictV3Draft): Vector[String] = {
    val required: Vector[(String, Option[String])] = conflict.kind match {
      case ExactConflictKind.MultipleValuesOnSubject =>
        Vector("subjectId" -> conflict.subjectId, "recordId" -> conflict.recordId)
      case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
        Vector("normalizedValue" -> conflict.normalizedValue)
      case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
        Vector("normalizedValue" -> conflict.normalizedValue, "recordId" -> conflict.recordId)
    }
    required.collect { case (name, v) if !isScopeValue(v) => name }
  }

  /** A present scope value: `Some(v)` with `v` a non-null, non-empty, well-formed token. `None`,
    * `Some(null)`, an empty and a non-token value are not (record 895, F2).
    */
  private def isScopeValue(v: Option[String]): Boolean =
    v != null && v.exists(x => x != null && Text.isToken(x))

  /** The scope members that are present (`Some`) but not tokens, whatever the kind. */
  private def malformedScalars(conflict: IdentifierConflictV3Draft): Vector[String] =
    Vector(
      "recordId" -> conflict.recordId,
      "subjectId" -> conflict.subjectId,
      "normalizedValue" -> conflict.normalizedValue
    ).collect { case (name, v) if v.isDefined && !isScopeValue(v) => name }

  /** True when the conflict cannot be read safely: a null member, a non-token snapshot, a missing
    * scope scalar of its kind, or a present member that is not a token.
    */
  private def unreadable(conflict: IdentifierConflictV3Draft): Boolean =
    hasNullMember(conflict) || !Text.isToken(conflict.snapshot) ||
      missingScalars(conflict).nonEmpty || malformedScalars(conflict).nonEmpty

  /** Whether the scope of `conflict` contains the subject, given the subject's own observations in
    * the bound run (section 2.9). S: the conflict's `subjectId` is the subject and its (sourceType,
    * snapshot, recordId) is the subject's source (PC-9). K: a WORK with an observation of the
    * conflict's (namespace, value) from the conflict's (sourceType, snapshot). M: a MENTION with
    * such an observation from the conflict's (sourceType, snapshot, recordId).
    */
  def contains(
      conflict: IdentifierConflictV3Draft,
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      observations: Vector[IdentifierObservationV3Draft]
  ): Boolean =
    if (
      conflict == null || conflict.kind == null || subjectKind == null || subjectId == null ||
      source == null || unreadable(conflict)
    ) false
    else {
      def observed(sameRecord: Boolean): Boolean =
        observations != null && observations.exists { o =>
          o != null && o.source != null && o.subjectKind == subjectKind &&
          o.subjectId == subjectId && o.namespace == conflict.namespace &&
          conflict.normalizedValue.contains(o.normalizedValue) &&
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

  /** `C(x)` under an `exact-identifier-v2` binding: the distinct conflicts of the bound run whose
    * scope contains the subject, in input order. Refused (Left) when any conflict of the run cannot
    * be produced under `exact-identifier-v2` ([[conflictProblem]]): the binding is refused, never
    * repaired by dropping the conflict.
    */
  def conflictSet(
      conflicts: Vector[IdentifierConflictV3Draft],
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      observations: Vector[IdentifierObservationV3Draft]
  ): Either[Vector[ValidationError], Vector[IdentifierConflictV3Draft]] =
    if (conflicts == null) Left(Vector(ValidationError("conflicts", "must not be null")))
    else {
      val problems = conflicts.zipWithIndex.flatMap { case (c, i) =>
        conflictProblem(c).map(m => ValidationError("conflicts[" + i + "]", m)).toList
      }
      if (problems.nonEmpty) Left(problems)
      else
        Right(
          conflicts.distinct.filter(c => contains(c, subjectKind, subjectId, source, observations))
        )
    }
}
