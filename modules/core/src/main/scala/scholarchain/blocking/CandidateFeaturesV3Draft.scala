package scholarchain.blocking

import scholarchain.domain.{
  CandidateFeature,
  CandidateSide,
  Errors,
  ExactIdentifierRulesV2Draft,
  FeatureStatus,
  IdentifierNamespace,
  PairOrder,
  SourceAssertionRules,
  SourceIdentifierNormalization,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  StableIds,
  Text,
  UnsignedUtf8,
  ValidationError
}

// DRAFT policy candidate-features-v3: citation-neighbourhood and source-reliability features.
// The only specification is the DRAFT modules/entity-resolution/policy/candidate-features-v3.md,
// revision D7 (SHA-256 a0479ed8...f7b4, owner entity-resolution-engineer; D7 changed only text
// and added IX18 and IX19 over D6 a7a0835f...2bdd), written against the DRAFT
// exact-identifier-v2.md D6 (3c90056e...9d80). It is NOT ACCEPTED and adopted by nothing (work
// order 5A-DOM-CF3, record 826; the D4 delta PC-46, work order 5A-DOM-EI2, record 838; the D6
// identifier entries, work order 5A-DOM-876, record 885). Sections 2.7 to 2.9 are in
// IdentifierBindingV3Draft.scala.
//
// UNWIRED. Nothing here is reachable from a run, a configuration or a codec. This file does not
// add the label to CandidateFeatures.supported, labelPairs or bindingFor, to BlockingPolicy, to the
// MatchCandidates side codecs (codecFor, CandidateSide.schemaVersion, isV1Pair/isV2Pair/onlyPair)
// or to any candidate ID. There is no candidate-side-v3 codec and no blocking-key-v3: the values a
// v3 side would add are held in memory only ([[SideExtrasV3]]), with no wire form and no schema
// version. Adoption needs every item of the spec's section 11.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. A feature is a measured fact about two
// records. Citation absence is never negative evidence, a source class is a nominal code, not a
// reliability weight, and a 0, MISSING or NOT_APPLICABLE identifier entry is never negative
// evidence (spec section 8).
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes, case objects and pattern-match tables only.

/** The kind of a DRAFT v3 feature value: the three v1 kinds and `CODE` (spec section 1). */
sealed abstract class FeatureKindV3(val wire: String) extends java.io.Serializable

object FeatureKindV3 {
  case object Count extends FeatureKindV3("COUNT")
  case object Flag extends FeatureKindV3("FLAG")
  case object Distance extends FeatureKindV3("DISTANCE")

  /** An integer from the closed code table of the entry. Equality is the only defined relation: a
    * code has no order, no magnitude and no arithmetic.
    */
  case object Code extends FeatureKindV3("CODE")

  val values: Vector[FeatureKindV3] = Vector(Count, Flag, Distance, Code)

  /** The v3 kind of a v1 or v2 kind, unchanged. */
  def of(kind: FeatureKind): FeatureKindV3 =
    kind match {
      case FeatureKind.Count    => Count
      case FeatureKind.Flag     => Flag
      case FeatureKind.Distance => Distance
    }
}

/** One DRAFT v3 catalog entry. `codeTable` is the closed code table of a `CODE` entry, and empty
  * for every other kind.
  */
final case class FeatureSpecV3(
    name: String,
    kind: FeatureKindV3,
    allowed: Vector[FeatureStatus],
    codeTable: Vector[Long]
) {

  /** None when `value` is a value of this entry, otherwise the reason. A `CODE` value outside the
    * entry's table is invalid (spec section 1, vector C5).
    */
  def valueProblem(value: Long): Option[String] =
    kind match {
      case FeatureKindV3.Code =>
        if (codeTable.contains(value)) None
        else
          Some(
            "a CODE value of " + name + " is one of the code table " +
              codeTable.mkString("{", ", ", "}") + ", got " + value
          )
      case FeatureKindV3.Flag =>
        if (value == 0L || value == 1L) None else Some("a FLAG is 0 or 1, got " + value)
      case _ => if (value >= 0L) None else Some("a " + kind.wire + " is at least 0, got " + value)
    }
}

/** The reference namespace `RNS` of a side, fixed by its source type and never by its data (spec
  * section 2.1). `dblp-key` is a reference-element namespace of the DRAFT label only: it is not an
  * `IdentifierNamespace`, J03 does not index it, and it is never an observation.
  */
sealed abstract class ReferenceNamespace(val wire: String) extends java.io.Serializable

object ReferenceNamespace {
  case object DblpKey extends ReferenceNamespace("dblp-key")
  case object OpenAlexWork extends ReferenceNamespace("openalex-work")
  case object Doi extends ReferenceNamespace("doi")

  val values: Vector[ReferenceNamespace] = Vector(DblpKey, OpenAlexWork, Doi)

  /** The DBLP `<cite>` placeholder, always dropped. */
  val DblpCitePlaceholder: String = "..."

  /** `RNS` of a source type: DBLP, OPENALEX and CROSSREF only. Any other is invalid under v3. */
  def forSourceType(sourceType: SourceType): Option[ReferenceNamespace] =
    sourceType match {
      case SourceType.Dblp     => Some(DblpKey)
      case SourceType.OpenAlex => Some(OpenAlexWork)
      case SourceType.Crossref => Some(Doi)
      case _                   => None
    }

  /** The reference element value of one raw element, or None when it does not normalize (and is
    * dropped).
    *
    *   - `dblp-key`: the DBLP element rule of spec D4 section 2.1 (PC-45): the text unchanged,
    *     exactly when it is not `...`, is a `Text` token, and `dblp:<text>` parses as a work ID.
    *     Nothing is trimmed, folded or decoded.
    *   - `openalex-work`: `source-identifier-normalization-v1`, the bare `W<digits>`.
    *   - `doi`: `source-identifier-normalization-v1`, with no routing. The Crossref element rule
    *     (PC-47) selects the string `DOI` members before this call: a member with no `DOI`, a null
    *     or non-string `DOI`, or a member that is not an object gives no element, and that
    *     selection is slice-level, outside the core.
    */
  def normalize(namespace: ReferenceNamespace, raw: String): Option[String] =
    if (namespace == null || raw == null) None
    else
      namespace match {
        case DblpKey =>
          if (
            raw != DblpCitePlaceholder && Text.isToken(raw) &&
            StableIds.workId(SourceType.Dblp, raw).isRight
          ) Some(raw)
          else None
        case OpenAlexWork =>
          SourceIdentifierNormalization.normalize(IdentifierNamespace.OpenAlexWork, raw)
        case Doi => SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, raw)
      }

  /** True when `value` is a fixed point of the namespace's rule (spec section 7). */
  def isFixedPoint(namespace: ReferenceNamespace, value: String): Boolean =
    value != null && normalize(namespace, value).contains(value)
}

/** One `(RNS, value)` pair: a reference element, a citer, or the own identifier `OWN(w)`. */
final case class ReferenceElement(namespace: ReferenceNamespace, value: String)

object ReferenceElement {

  /** By namespace, then by value, both under UnsignedUtf8. */
  def compare(a: ReferenceElement, b: ReferenceElement): Int = {
    val n = UnsignedUtf8.compare(a.namespace.wire, b.namespace.wire)
    if (n != 0) n else UnsignedUtf8.compare(a.value, b.value)
  }

  val ordering: Ordering[ReferenceElement] =
    Ordering.fromLessThan[ReferenceElement]((a, b) => compare(a, b) < 0)

  /** Distinct and strictly ascending. */
  def sortedDistinct(elements: Vector[ReferenceElement]): Vector[ReferenceElement] =
    elements.distinct.sorted(ordering)

  /** Strictly ascending by (namespace, value) under UnsignedUtf8. False, never a throw, for a null
    * list, a null element, namespace or value, or a value that is not well-formed UTF-16 (an
    * unpaired surrogate), so that UnsignedUtf8.compare is never reached with them (record 895, O1).
    */
  def isStrictlyAscending(elements: Vector[ReferenceElement]): Boolean =
    elements != null &&
      elements.forall(x =>
        x != null && x.namespace != null && x.value != null && Text.isWellFormed(x.value)
      ) &&
      !elements.sliding(2).exists(p => p.size == 2 && compare(p(0), p(1)) >= 0)
}

/** The nominal source class `SC(x)` (spec section 2.5). The code has no order: 1 < 3 says nothing
  * about reliability. The class names describe how a source produces records, not a weight.
  */
sealed abstract class SourceClass(val code: Long, val wire: String, val sourceType: SourceType)
    extends java.io.Serializable

object SourceClass {
  case object CuratedBibliography extends SourceClass(1L, "CURATED_BIBLIOGRAPHY", SourceType.Dblp)
  case object PublisherDeposit extends SourceClass(2L, "PUBLISHER_DEPOSIT", SourceType.Crossref)
  case object AggregatedIndex extends SourceClass(3L, "AGGREGATED_INDEX", SourceType.OpenAlex)

  val values: Vector[SourceClass] = Vector(CuratedBibliography, PublisherDeposit, AggregatedIndex)

  /** The closed code table of `source.classLeft` and `source.classRight`. */
  val codeTable: Vector[Long] = values.map(_.code)

  def forSourceType(sourceType: SourceType): Option[SourceClass] =
    values.find(_.sourceType == sourceType)
}

/** The completeness checklist `K(w)` of a side's (own) work (spec section 2.6). Each item is a
  * named field the record carries; the sum is not a quality grade. Built only by
  * [[CompletenessChecklist.of]], so K3 implies K2.
  */
sealed abstract case class CompletenessChecklist(
    yearPresent: Boolean,
    teamAtLeastOne: Boolean,
    allAuthorsHaveFamily: Boolean,
    doiObserved: Boolean,
    venueNamePresent: Boolean,
    recordTypePresent: Boolean
) {

  /** K1 to K6, in order. */
  def items: Vector[Boolean] =
    Vector(
      yearPresent,
      teamAtLeastOne,
      allAuthorsHaveFamily,
      doiObserved,
      venueNamePresent,
      recordTypePresent
    )

  /** `K(w)`, an integer from 0 to 6. */
  def value: Long = items.count(b => b).toLong
}

object CompletenessChecklist {

  /** The checklist of a work from its v1 side values (`year`, the `normalizedName`s of its authors
    * in position order, whether `DX(w)` is non-empty), its `VN` presence and its `recordType`
    * presence. "Has a family" is exactly `blocking-key-v1` section 3 ([[BlockingText.name]]).
    */
  def of(
      year: Option[Int],
      authorNames: Vector[String],
      doiObserved: Boolean,
      venueNamePresent: Boolean,
      recordTypePresent: Boolean
  ): CompletenessChecklist = {
    val names = if (authorNames == null) Vector.empty[String] else authorNames
    val team = names.nonEmpty
    new CompletenessChecklist(
      year != null && year.isDefined,
      team,
      team && names.forall(n => n != null && BlockingText.name(n).family.isDefined),
      doiObserved,
      venueNamePresent,
      recordTypePresent
    ) {}
  }

  /** The checklist of a `candidate-side-v2` side. K1 to K4 are read from the side; `DX` is its
    * `doi` identifiers. K5 is the side's `VN` on a WORK side, and `venueNamePresent` must agree
    * with it; on a MENTION side, which carries no `VN` under v2, it is `venueNamePresent`. K6 is
    * `recordTypePresent`.
    */
  def fromSide(
      side: CandidateSide,
      venueNamePresent: Boolean,
      recordTypePresent: Boolean
  ): Either[Vector[ValidationError], CompletenessChecklist] =
    if (side == null) Left(Vector(ValidationError("side", "must not be null")))
    else if (
      side.blockingPolicyVersion != BlockingPolicy.VersionV2 ||
      side.featureSetVersion != CandidateFeatures.VersionV2
    )
      Left(
        Vector(
          ValidationError(
            "side.featureSetVersion",
            "must be a candidate-side-v2 side: the label pair (" + BlockingPolicy.VersionV2 +
              ", " + CandidateFeatures.VersionV2 + ")"
          )
        )
      )
    else if (
      side.subjectKind == SourceSubjectKind.Work && side.venueName.isDefined != venueNamePresent
    )
      Left(
        Vector(
          ValidationError("venueNamePresent", "must equal the WORK side's venueName presence")
        )
      )
    else
      Right(
        of(
          side.year,
          side.authorNames,
          side.identifiers.exists(_.namespace == IdentifierNamespace.Doi),
          venueNamePresent,
          recordTypePresent
        )
      )
}

/** The values a DRAFT `candidate-side-v3` would add to a `candidate-side-v2` side (spec section 7),
  * held in memory only. This is not a codec: it has no wire form and no schema version.
  *
  *   - `source`: the subject's single source record; its source type fixes `RNS`, `SC` and `OWN`.
  *   - `references`: `RF` of the (own) work. None when absent; otherwise non-empty and strictly
  *     ascending.
  *   - `citers`: `CB` of the work. Always None on a MENTION side. On a WORK side, None when absent;
  *     otherwise strictly ascending and possibly empty.
  *   - `completeness`: `K` of the (own) work.
  *   - `identifierBinding` (D6): the bound identifier label of the run (section 2.7). The run's
  *     blocking label would state it; no blocking label does yet, so it is carried here.
  *   - `identifierSets` (D6): `AX`, `S2P`, `S2C` and `RU` of the work (section 2.8). Present on a
  *     WORK side under an `exact-identifier-v2` binding, absent otherwise.
  */
sealed abstract case class SideExtrasV3(
    subjectKind: SourceSubjectKind,
    subjectId: String,
    source: SourceRef,
    references: Option[Vector[ReferenceElement]],
    citers: Option[Vector[ReferenceElement]],
    completeness: CompletenessChecklist,
    identifierBinding: IdentifierBindingV3Draft,
    identifierSets: Option[WorkIdentifierSetsV3Draft]
) {

  def sourceType: SourceType = source.sourceType

  /** `RNS` of the side. */
  def namespace: ReferenceNamespace = ReferenceNamespace.forSourceType(source.sourceType).get

  /** `OWN(w)` of the (own) work. */
  def own: ReferenceElement = ReferenceElement(namespace, source.recordId)

  /** `SC(x)` of the side. */
  def sourceClass: SourceClass = SourceClass.forSourceType(source.sourceType).get
}

object SideExtrasV3 {

  def create(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      references: Option[Vector[ReferenceElement]],
      citers: Option[Vector[ReferenceElement]],
      completeness: CompletenessChecklist,
      identifierBinding: IdentifierBindingV3Draft,
      identifierSets: Option[WorkIdentifierSetsV3Draft]
  ): Either[Vector[ValidationError], SideExtrasV3] = {
    val errors = problems(
      subjectKind,
      subjectId,
      source,
      references,
      citers,
      completeness,
      identifierBinding,
      identifierSets
    )
    if (errors.nonEmpty) Left(errors)
    else
      Right(
        new SideExtrasV3(
          subjectKind,
          subjectId,
          source,
          references,
          citers,
          completeness,
          identifierBinding,
          identifierSets
        ) {}
      )
  }

  private def elementProblems(
      e: Errors,
      path: String,
      elements: Vector[ReferenceElement],
      rns: ReferenceNamespace,
      own: ReferenceElement
  ): Unit =
    if (elements == null || elements.exists(_ == null))
      e.add(path, "must not be null or contain null")
    else {
      var allValid = true
      elements.zipWithIndex.foreach { case (x, i) =>
        if (x.namespace != rns) {
          allValid = false
          e.add(
            path + "[" + i + "].namespace",
            "must be " + rns.wire + ", the RNS of the side's source type"
          )
        } else if (!ReferenceNamespace.isFixedPoint(rns, x.value)) {
          allValid = false
          e.add(path + "[" + i + "].value", "must be a fixed point of the " + rns.wire + " rule")
        }
      }
      // The order is checked only when every element passed, so UnsignedUtf8.compare is never
      // reached with a null or an unpaired surrogate (record 895, O1).
      if (allValid && !ReferenceElement.isStrictlyAscending(elements))
        e.add(path, "must be strictly ascending by (namespace, value) under UnsignedUtf8")
      e.when(
        elements.contains(own),
        path,
        "must not contain the side's own OWN: a self-citation is dropped (PC-44)"
      )
    }

  /** Spec section 7, "Validation of a side". Any other side is invalid and is never repaired. The
    * D6 rules: the binding is `exact-identifier-v1` or `exact-identifier-v2`; under v1 the four
    * identifier sets are absent; under v2 they are present on a WORK side and absent on a MENTION
    * side (each set's elements are checked by [[WorkIdentifierSetsV3Draft.create]]). The rule that
    * no `DX` or `WIDV` value has a routed prefix reads the v2 side and is checked by
    * [[CandidateFeaturesV3Draft.compute]].
    */
  def problems(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      source: SourceRef,
      references: Option[Vector[ReferenceElement]],
      citers: Option[Vector[ReferenceElement]],
      completeness: CompletenessChecklist,
      identifierBinding: IdentifierBindingV3Draft,
      identifierSets: Option[WorkIdentifierSetsV3Draft]
  ): Vector[ValidationError] = {
    val e = new Errors
    e.when(
      identifierBinding == null,
      "identifierBinding",
      "is required: exact-identifier-v1 or exact-identifier-v2"
    )
    e.when(identifierSets == null, "identifierSets", "must not be null")
    if (identifierBinding != null && identifierSets != null)
      identifierBinding match {
        case IdentifierBindingV3Draft.ExactIdentifierV1 =>
          e.when(
            identifierSets.isDefined,
            "identifierSets",
            "must be absent under an exact-identifier-v1 binding"
          )
        case IdentifierBindingV3Draft.ExactIdentifierV2 =>
          e.when(
            subjectKind == SourceSubjectKind.Work && identifierSets.isEmpty,
            "identifierSets",
            "must be present on a WORK side under an exact-identifier-v2 binding"
          )
          e.when(
            subjectKind == SourceSubjectKind.Mention && identifierSets.isDefined,
            "identifierSets",
            "must be absent on a MENTION side"
          )
      }
    e.when(
      subjectKind != SourceSubjectKind.Work && subjectKind != SourceSubjectKind.Mention,
      "subjectKind",
      "must be WORK or MENTION"
    )
    e.when(source == null, "source", "is required")
    e.when(references == null, "references", "must not be null")
    e.when(citers == null, "citers", "must not be null")
    e.when(completeness == null, "completeness", "is required")
    val rns = if (source == null) None else ReferenceNamespace.forSourceType(source.sourceType)
    if (source != null && rns.isEmpty)
      e.add(
        "source.sourceType",
        "must be DBLP, CROSSREF or OPENALEX under candidate-features-v3, got " +
          source.sourceType.wire
      )
    if (e.result.isEmpty) {
      val ns = rns.get
      val own = ReferenceElement(ns, source.recordId)
      SourceAssertionRules
        .subjectProblem(subjectKind, subjectId, Some(source))
        .foreach(m => e.add("subjectId", m))
      e.when(
        !ReferenceNamespace.isFixedPoint(ns, source.recordId),
        "source.recordId",
        "OWN must be a fixed point of the " + ns.wire + " rule"
      )
      references.foreach { rf =>
        e.when(rf != null && rf.isEmpty, "references", "must be absent, not empty (PC-37)")
        elementProblems(e, "references", rf, ns, own)
      }
      citers.foreach { cb =>
        e.when(
          subjectKind == SourceSubjectKind.Mention,
          "citers",
          "must be absent on a MENTION side"
        )
        elementProblems(e, "citers", cb, ns, own)
      }
      e.when(
        subjectKind == SourceSubjectKind.Mention && !completeness.teamAtLeastOne,
        "completeness",
        "K2 is always 1 on a MENTION side"
      )
    }
    e.result
  }
}

/** The pure functions of the DRAFT `candidate-features-v3`, unwired (see the file header). */
object CandidateFeaturesV3Draft {

  /** The DRAFT label `candidate-features-v3`. NOT ACCEPTED, adopted by nothing: no configuration,
    * allowlist, label pair, binding or codec reads it.
    */
  val Version: String = "candidate-features-v3"

  // ---- catalog (sections 3 and 4) ------------------------------------------------------------------

  private def citationStatuses: Vector[FeatureStatus] =
    Vector(
      FeatureStatus.NotApplicable,
      FeatureStatus.MissingLeft,
      FeatureStatus.MissingRight,
      FeatureStatus.MissingBoth,
      FeatureStatus.Present
    )

  private def presentOnly: Vector[FeatureStatus] = Vector(FeatureStatus.Present)

  private def spec(name: String, kind: FeatureKindV3, allowed: Vector[FeatureStatus]) =
    FeatureSpecV3(name, kind, allowed, Vector.empty[Long])

  private def code(name: String): FeatureSpecV3 =
    FeatureSpecV3(name, FeatureKindV3.Code, presentOnly, SourceClass.codeTable)

  private def lift(s: FeatureSpec): FeatureSpecV3 =
    FeatureSpecV3(s.name, FeatureKindV3.of(s.kind), s.allowed, Vector.empty[Long])

  private def completenessAndClass: Vector[FeatureSpecV3] =
    Vector(
      spec("record.completenessLeft", FeatureKindV3.Count, presentOnly),
      spec("record.completenessRight", FeatureKindV3.Count, presentOnly),
      code("source.classLeft"),
      code("source.classRight")
    )

  /** The 7 entries v3 adds to a MENTION pair, in name order. */
  def newMentionEntries: Vector[FeatureSpecV3] =
    completenessAndClass ++ Vector(
      spec("work.citationDirectCite", FeatureKindV3.Flag, citationStatuses),
      spec("work.citationRefInter", FeatureKindV3.Count, citationStatuses),
      spec("work.citationRefUnion", FeatureKindV3.Count, citationStatuses)
    )

  /** The five identifier entries of D6 (WORK entries 14, 15, 20, 21 and 22), in name order. FLAG,
    * with NOT_APPLICABLE under an `exact-identifier-v1` binding (PC-48). There is no `…Disjoint`
    * entry for `repository-url` or Semantic Scholar (EI-PC-8).
    */
  def identifierEntries: Vector[FeatureSpecV3] =
    Vector(
      "exactId.arxivDisjoint",
      "exactId.arxivShared",
      "exactId.repositoryShared",
      "exactId.s2CorpusShared",
      "exactId.s2PaperShared"
    ).map(n => spec(n, FeatureKindV3.Flag, citationStatuses))

  /** The 16 entries v3 adds to a WORK pair, in name order: 11 of D5 and the 5 identifier entries.
    */
  def newWorkEntries: Vector[FeatureSpecV3] =
    Vector(
      spec("citation.coCitedByInter", FeatureKindV3.Count, citationStatuses),
      spec("citation.coCitedByUnion", FeatureKindV3.Count, citationStatuses),
      spec("citation.directCite", FeatureKindV3.Flag, citationStatuses),
      spec(
        "citation.refCountLeft",
        FeatureKindV3.Count,
        Vector(FeatureStatus.NotApplicable, FeatureStatus.MissingLeft, FeatureStatus.Present)
      ),
      spec(
        "citation.refCountRight",
        FeatureKindV3.Count,
        Vector(FeatureStatus.NotApplicable, FeatureStatus.MissingRight, FeatureStatus.Present)
      ),
      spec("citation.refInter", FeatureKindV3.Count, citationStatuses),
      spec("citation.refUnion", FeatureKindV3.Count, citationStatuses)
    ) ++ identifierEntries ++ completenessAndClass

  private def byName(specs: Vector[FeatureSpecV3]): Vector[FeatureSpecV3] =
    specs.sortBy(_.name)(UnsignedUtf8.ordering)

  /** The 29 MENTION entries of section 3, in name order: the 22 v2 entries, unchanged, and the 7
    * new ones.
    */
  def mentionCatalog: Vector[FeatureSpecV3] =
    byName(CandidateFeatures.mentionCatalogV2.map(lift) ++ newMentionEntries)

  /** The 37 WORK entries of section 4, in name order: the 21 v2 entries, unchanged, and the 16 new
    * ones (D6: 32 -> 37).
    */
  def workCatalog: Vector[FeatureSpecV3] =
    byName(CandidateFeatures.workCatalogV2.map(lift) ++ newWorkEntries)

  /** The DRAFT catalog of a subject kind: MENTION or WORK. Empty for any other kind. */
  def catalog(kind: SourceSubjectKind): Vector[FeatureSpecV3] =
    kind match {
      case SourceSubjectKind.Mention => mentionCatalog
      case SourceSubjectKind.Work    => workCatalog
      case _                         => Vector.empty[FeatureSpecV3]
    }

  private def newEntries(kind: SourceSubjectKind): Vector[FeatureSpecV3] =
    kind match {
      case SourceSubjectKind.Mention => newMentionEntries
      case SourceSubjectKind.Work    => newWorkEntries
      case _                         => Vector.empty[FeatureSpecV3]
    }

  /** The catalog rules for a feature list of a kind: exactly the catalog's names in name order,
    * each status allowed, and each value a value of its entry (a `CODE` value inside its table).
    */
  def featureProblems(
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature]
  ): Vector[ValidationError] = {
    val specs = catalog(kind)
    val e = new Errors
    if (specs.isEmpty) e.add("subjectKind", "must be WORK or MENTION")
    else if (features == null || features.exists(_ == null))
      e.add("features", "must not be null or contain null")
    else if (features.map(_.name) != specs.map(_.name))
      e.add(
        "features",
        "must be exactly the " + specs.size + " " + kind.wire + " entries of " + Version +
          ", in name order"
      )
    else
      specs.zip(features).zipWithIndex.foreach { case ((s, f), i) =>
        val path = "features[" + i + "]"
        e.when(
          !s.allowed.contains(f.status),
          path + ".status",
          f.status.wire + " is not allowed for " + s.name
        )
        f.value.foreach(v => s.valueProblem(v).foreach(m => e.add(path + ".value", m)))
      }
    e.result
  }

  // ---- reference and citer sets (sections 2.1 to 2.3) ----------------------------------------------

  /** `OWN(w)` of the work of `source`, or the reason there is none. */
  def ownOf(source: SourceRef): Either[Vector[ValidationError], ReferenceElement] =
    if (source == null) Left(Vector(ValidationError("source", "is required")))
    else
      ReferenceNamespace.forSourceType(source.sourceType) match {
        case None =>
          Left(
            Vector(
              ValidationError(
                "source.sourceType",
                "must be DBLP, CROSSREF or OPENALEX under candidate-features-v3, got " +
                  source.sourceType.wire
              )
            )
          )
        case Some(ns) =>
          if (ReferenceNamespace.isFixedPoint(ns, source.recordId))
            Right(ReferenceElement(ns, source.recordId))
          else
            Left(
              Vector(
                ValidationError(
                  "source.recordId",
                  "OWN must be a fixed point of the " + ns.wire + " rule"
                )
              )
            )
      }

  /** `RF(w)` of the work of `source` (section 2.2): every raw element of its reference field
    * normalized under `RNS`, an element that does not normalize dropped, a self-citation (equal to
    * `OWN(w)`) dropped, then distinct and ascending. None (absent) when the bound slice does not
    * read the field (`sliceReadsReferences` false), the field is missing or null (`raw` None), the
    * list is empty, or no element remains. An empty set is never a present value.
    */
  def referenceSet(
      source: SourceRef,
      sliceReadsReferences: Boolean,
      raw: Option[Vector[String]]
  ): Either[Vector[ValidationError], Option[Vector[ReferenceElement]]] =
    ownOf(source).map { own =>
      if (!sliceReadsReferences || raw == null) None
      else
        raw.flatMap { elements =>
          val kept = (if (elements == null) Vector.empty[String] else elements)
            .flatMap(x => ReferenceNamespace.normalize(own.namespace, x).toList)
            .map(v => ReferenceElement(own.namespace, v))
            .filter(_ != own)
          if (kept.isEmpty) None else Some(ReferenceElement.sortedDistinct(kept))
        }
    }

  /** `CB(w)` of every work of one bound source snapshot (section 2.3), in input order. Each entry
    * of `snapshot` is a work's source and its `RF`. When the slice reads the reference field,
    * `CB(w)` is present: the distinct `OWN(c)` of every other work `c` whose `RF` contains
    * `OWN(w)`, ascending and possibly empty. When it does not, every `CB` is absent. Refused: works
    * of more than one (source type, snapshot), two works with one `OWN`, an `RF` that is invalid
    * for its work, or a present `RF` when the slice does not read the field.
    */
  def citerSets(
      snapshot: Vector[(SourceRef, Option[Vector[ReferenceElement]])],
      sliceReadsReferences: Boolean
  ): Either[Vector[ValidationError], Vector[(ReferenceElement, Option[Vector[ReferenceElement]])]] =
    if (snapshot == null || snapshot.exists(p => p == null || p._1 == null || p._2 == null))
      Left(Vector(ValidationError("snapshot", "must not be null or contain null")))
    else {
      val e = new Errors
      val owns = snapshot.zipWithIndex.map { case ((src, rf), i) =>
        ownOf(src) match {
          case Left(es) =>
            es.foreach(x => e.add("snapshot[" + i + "]." + x.path, x.message))
            None
          case Right(own) =>
            rf.foreach { refs =>
              e.when(
                !sliceReadsReferences,
                "snapshot[" + i + "].references",
                "must be absent when the slice does not read the reference field"
              )
              e.when(
                refs != null && refs.isEmpty,
                "snapshot[" + i + "].references",
                "must be absent, not empty"
              )
              if (refs == null || refs.exists(_ == null))
                e.add("snapshot[" + i + "].references", "must not contain null")
              else {
                e.when(
                  refs.exists(x => x.namespace != own.namespace) ||
                    refs.exists(x => !ReferenceNamespace.isFixedPoint(x.namespace, x.value)),
                  "snapshot[" + i + "].references",
                  "every element must be a fixed point in the RNS of the work's source type"
                )
                e.when(
                  !ReferenceElement.isStrictlyAscending(refs),
                  "snapshot[" + i + "].references",
                  "must be strictly ascending"
                )
                e.when(
                  refs.contains(own),
                  "snapshot[" + i + "].references",
                  "must not contain the work's own OWN (PC-44)"
                )
              }
            }
            Some(own)
        }
      }
      val scopes = snapshot.map(p => (p._1.sourceType, p._1.snapshot)).distinct
      e.when(scopes.size > 1, "snapshot", "must hold the works of one (source type, snapshot)")
      val known = owns.flatten
      e.when(known.distinct.size != known.size, "snapshot", "two works carry one OWN")
      if (e.result.nonEmpty) Left(e.result)
      else {
        val withRefs = known.zip(snapshot.map(_._2))
        Right(known.map { own =>
          if (!sliceReadsReferences) (own, Option.empty[Vector[ReferenceElement]])
          else {
            val citing = withRefs.collect {
              case (c, Some(rf)) if c != own && rf.contains(own) => c
            }
            (own, Option(ReferenceElement.sortedDistinct(citing)))
          }
        })
      }
    }

  // ---- pair features (sections 3 and 4) ------------------------------------------------------------

  private final case class Computed(status: FeatureStatus, value: Option[Long])

  private def present(value: Long): Computed = Computed(FeatureStatus.Present, Some(value))

  private val notApplicable: Computed = Computed(FeatureStatus.NotApplicable, None)

  private def flag(b: Boolean): Long = if (b) 1L else 0L

  /** NOT_APPLICABLE when not `applicable`, then MISSING by side, then PRESENT (sections 2.4, 1).
    */
  private def citation(applicable: Boolean, leftMissing: Boolean, rightMissing: Boolean)(
      value: => Long
  ): Computed =
    if (!applicable) notApplicable
    else if (leftMissing && rightMissing) Computed(FeatureStatus.MissingBoth, None)
    else if (leftMissing) Computed(FeatureStatus.MissingLeft, None)
    else if (rightMissing) Computed(FeatureStatus.MissingRight, None)
    else present(value)

  private def set(v: Option[Vector[ReferenceElement]]): Set[ReferenceElement] =
    v.getOrElse(Vector.empty[ReferenceElement]).toSet

  private def pairProblems(left: SideExtrasV3, right: SideExtrasV3): Vector[ValidationError] =
    if (left == null || right == null) Vector(ValidationError("$", "both sides are required"))
    else {
      val e = new Errors
      e.when(
        left.subjectKind != right.subjectKind,
        "right.subjectKind",
        "must equal the left side's subject kind"
      )
      PairOrder.problem(left.subjectId, right.subjectId).foreach(m => e.add("right.subjectId", m))
      e.when(
        left.identifierBinding != right.identifierBinding,
        "right.identifierBinding",
        "must equal the left side's: a run never mixes two identifier bindings (PC-49)"
      )
      e.result
    }

  /** The new entries of the DRAFT catalog of the pair's kind (7 MENTION, 16 WORK), in name order.
    * `left` and `right` must be in `PairOrder` canonical order. Two sides are comparable when their
    * `RNS` are equal; otherwise every citation entry is NOT_APPLICABLE before any presence check.
    * On a comparable WORK pair whose two sides' snapshots (`source.snapshot`) differ, the two
    * co-citation entries are NOT_APPLICABLE before any presence check, and the reference and
    * direct-citation entries stay defined (spec D4 section 2.4, "Snapshots", PC-46).
    *
    * The five identifier entries (D6): NOT_APPLICABLE under an `exact-identifier-v1` binding
    * (PC-48); otherwise MISSING by side when the side's set is empty, otherwise PRESENT. Identifier
    * values are compared across source types, so the comparability and snapshot rules of section
    * 2.4 do not reach them.
    */
  def newFeatures(
      left: SideExtrasV3,
      right: SideExtrasV3
  ): Either[Vector[ValidationError], Vector[CandidateFeature]] = {
    val problems = pairProblems(left, right)
    if (problems.nonEmpty) Left(problems)
    else {
      val comparable = left.namespace == right.namespace
      val lRf = set(left.references)
      val rRf = set(right.references)
      val lMissing = left.references.isEmpty
      val rMissing = right.references.isEmpty
      val direct = citation(comparable, lMissing, rMissing)(
        flag(rRf.contains(left.own) || lRf.contains(right.own))
      )
      val inter = citation(comparable, lMissing, rMissing)((lRf intersect rRf).size.toLong)
      val union = citation(comparable, lMissing, rMissing)((lRf union rRf).size.toLong)
      val kAndClass = Vector(
        present(left.completeness.value),
        present(right.completeness.value),
        present(left.sourceClass.code),
        present(right.sourceClass.code)
      )
      val computed =
        if (left.subjectKind == SourceSubjectKind.Mention)
          kAndClass ++ Vector(direct, inter, union)
        else {
          val lCb = set(left.citers)
          val rCb = set(right.citers)
          val lCbMissing = left.citers.isEmpty
          val rCbMissing = right.citers.isEmpty
          val oneSnapshot = left.source.snapshot == right.source.snapshot
          val coCited = comparable && oneSnapshot
          val bound = left.identifierBinding == IdentifierBindingV3Draft.ExactIdentifierV2
          def ids(f: WorkIdentifierSetsV3Draft => Vector[String]) = {
            val l = left.identifierSets.map(f).getOrElse(Vector.empty[String])
            val r = right.identifierSets.map(f).getOrElse(Vector.empty[String])
            (l.toSet, r.toSet)
          }
          def shared(f: WorkIdentifierSetsV3Draft => Vector[String], disjoint: Boolean) = {
            val (l, r) = ids(f)
            citation(bound, l.isEmpty, r.isEmpty)(flag((l intersect r).isEmpty == disjoint))
          }
          val identifiers = Vector(
            shared(_.arxiv, disjoint = true),
            shared(_.arxiv, disjoint = false),
            shared(_.repository, disjoint = false),
            shared(_.s2Corpus, disjoint = false),
            shared(_.s2Paper, disjoint = false)
          )
          Vector(
            citation(coCited, lCbMissing, rCbMissing)((lCb intersect rCb).size.toLong),
            citation(coCited, lCbMissing, rCbMissing)((lCb union rCb).size.toLong),
            direct,
            citation(comparable, lMissing, false)(lRf.size.toLong),
            citation(comparable, false, rMissing)(rRf.size.toLong),
            inter,
            union
          ) ++ identifiers ++ kAndClass
        }
      val specs = newEntries(left.subjectKind)
      val built = specs.zip(computed).map { case (s, c) =>
        CandidateFeature.create(s.name, c.status, c.value).flatMap { f =>
          val bad = (if (s.allowed.contains(f.status)) Vector.empty[String]
                     else Vector(f.status.wire + " is not allowed for " + s.name)) ++
            f.value.flatMap(v => s.valueProblem(v)).toList
          if (bad.isEmpty) Right(f) else Left(bad.map(m => ValidationError(s.name, m)))
        }
      }
      val errors = built.collect { case Left(es) => es }.flatten
      if (errors.nonEmpty) Left(errors) else Right(built.collect { case Right(f) => f })
    }
  }

  /** The full DRAFT catalog of `kind` in name order: the v2 features of the pair, unchanged, merged
    * with its new v3 features. Each part must be exactly its catalog's names, in name order.
    */
  def assemble(
      kind: SourceSubjectKind,
      v2Features: Vector[CandidateFeature],
      added: Vector[CandidateFeature]
  ): Either[Vector[ValidationError], Vector[CandidateFeature]] = {
    val v2Names = kind match {
      case SourceSubjectKind.Mention => CandidateFeatures.mentionCatalogV2.map(_.name)
      case SourceSubjectKind.Work    => CandidateFeatures.workCatalogV2.map(_.name)
      case _                         => Vector.empty[String]
    }
    val e = new Errors
    if (v2Names.isEmpty) e.add("subjectKind", "must be WORK or MENTION")
    else if (
      v2Features == null || added == null || v2Features.exists(_ == null) ||
      added.exists(_ == null)
    )
      e.add("features", "must not be null or contain null")
    else {
      e.when(
        v2Features.map(_.name) != v2Names,
        "v2Features",
        "must be the " + CandidateFeatures.VersionV2 + " " + kind.wire + " catalog, in name order"
      )
      e.when(
        added.map(_.name) != newEntries(kind).map(_.name),
        "added",
        "must be the new " + Version + " " + kind.wire + " entries, in name order"
      )
    }
    if (e.result.nonEmpty) Left(e.result)
    else {
      val merged = (v2Features ++ added).sortBy(_.name)(UnsignedUtf8.ordering)
      val problems = featureProblems(kind, merged)
      if (problems.nonEmpty) Left(problems) else Right(merged)
    }
  }

  /** Every feature of the DRAFT catalog of the pair's kind, in name order, from two
    * `candidate-side-v2` sides and the values a v3 side would add to each. The v2 entries are
    * exactly `CandidateFeatures.compute` of the two v2 sides; nothing reads a v3 label. Each extras
    * value must describe its side: the same kind, subject and source, and K1 to K4 (and K5 on a
    * WORK side) as the side gives them.
    */
  def compute(
      left: CandidateSide,
      right: CandidateSide,
      leftExtras: SideExtrasV3,
      rightExtras: SideExtrasV3
  ): Either[Vector[ValidationError], Vector[CandidateFeature]] =
    if (left == null || right == null || leftExtras == null || rightExtras == null)
      Left(Vector(ValidationError("$", "both sides and both extras are required")))
    else {
      val e = new Errors
      Vector((left, leftExtras, "left"), (right, rightExtras, "right")).foreach { case (s, x, p) =>
        e.when(
          s.blockingPolicyVersion != BlockingPolicy.VersionV2 ||
            s.featureSetVersion != CandidateFeatures.VersionV2,
          p + ".featureSetVersion",
          "must be a candidate-side-v2 side"
        )
        e.when(
          s.subjectKind != x.subjectKind || s.subjectId != x.subjectId || s.source != x.source,
          p + "Extras",
          "must have the side's subject kind, subject ID and source"
        )
        val c = x.completeness
        val fromSide = CompletenessChecklist.of(
          s.year,
          s.authorNames,
          s.identifiers.exists(_.namespace == IdentifierNamespace.Doi),
          if (s.subjectKind == SourceSubjectKind.Work) s.venueName.isDefined
          else c.venueNamePresent,
          c.recordTypePresent
        )
        e.when(
          fromSide != c,
          p + "Extras.completeness",
          "must equal the checklist the side's values give"
        )
        e.when(
          x.identifierBinding == IdentifierBindingV3Draft.ExactIdentifierV2 &&
            s.identifiers.exists(i =>
              i.namespace == IdentifierNamespace.Doi &&
                ExactIdentifierRulesV2Draft.isRoutedDoi(i.normalizedValue)
            ),
          p + ".identifiers",
          "no DX or WIDV value starts with " +
            ExactIdentifierRulesV2Draft.RoutedDoiPrefixes.mkString(" or ") +
            " under an exact-identifier-v2 binding"
        )
      }
      if (e.result.nonEmpty) Left(e.result)
      else
        for {
          v2 <- CandidateFeatures.compute(left, right)
          added <- newFeatures(leftExtras, rightExtras)
          all <- assemble(left.subjectKind, v2, added)
        } yield all
    }
}
