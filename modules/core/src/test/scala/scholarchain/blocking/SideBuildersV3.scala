package scholarchain.blocking

import scholarchain.domain._

/** Builds synthetic inputs for the DRAFT `candidate-features-v3` specs (spec D2, record 826; the D6
  * identifier binding, record 885). Every work ID, key, DOI, name and snapshot is invented. Shared
  * test source for the `core` and `core212` variants.
  */
object SideBuildersV3 {
  import Fixtures.ok
  import SideBuilders.{mentionId, workIdOf}

  type Refs = Option[Vector[ReferenceElement]]

  /** One row of a feature table: (status, value). */
  type Cell = (String, Option[Long])

  def P(v: Long): Cell = ("PRESENT", Some(v))
  val NA: Cell = ("NOT_APPLICABLE", None)
  val ML: Cell = ("MISSING_LEFT", None)
  val MR: Cell = ("MISSING_RIGHT", None)
  val MB: Cell = ("MISSING_BOTH", None)

  def oa(w: String, snapshot: String): SourceRef =
    ok(SourceRef.create(SourceType.OpenAlex, snapshot, w))

  def dblpIn(key: String, snapshot: String): SourceRef =
    ok(SourceRef.create(SourceType.Dblp, snapshot, key))

  def crossref(doi: String, snapshot: String): SourceRef =
    ok(SourceRef.create(SourceType.Crossref, snapshot, doi))

  def ow(w: String): ReferenceElement = ReferenceElement(ReferenceNamespace.OpenAlexWork, w)
  def dk(key: String): ReferenceElement = ReferenceElement(ReferenceNamespace.DblpKey, key)
  def doi(d: String): ReferenceElement = ReferenceElement(ReferenceNamespace.Doi, d)

  /** The `exact-identifier-v1` binding of every D5 vector (spec D6, section 9). */
  val V1: IdentifierBindingV3Draft = IdentifierBindingV3Draft.ExactIdentifierV1

  /** The `exact-identifier-v2` binding of the section 9.7 vectors (D6). */
  val V2: IdentifierBindingV3Draft = IdentifierBindingV3Draft.ExactIdentifierV2

  /** An arbitrary valid checklist, for vectors that do not read K. */
  val anyK: CompletenessChecklist =
    CompletenessChecklist.of(Some(2020), Vector("ana lopez"), false, false, true)

  /** One work of a snapshot: its source, `RF` and `CB`. */
  final case class SnapWork(source: SourceRef, rf: Refs, cb: Refs)

  /** `RF` and `CB` of every work of one snapshot, from the raw reference fields. */
  def snapshot(
      works: Vector[(SourceRef, Option[Vector[String]])],
      reads: Boolean
  ): Vector[SnapWork] = {
    val rfs = works.map { case (src, raw) =>
      (src, ok(CandidateFeaturesV3Draft.referenceSet(src, reads, raw)))
    }
    val cbs = ok(CandidateFeaturesV3Draft.citerSets(rfs, reads))
    rfs.zip(cbs).map { case ((src, rf), (_, cb)) => SnapWork(src, rf, cb) }
  }

  def workX(src: SourceRef, rf: Refs, cb: Refs, k: CompletenessChecklist = anyK): SideExtrasV3 =
    ok(SideExtrasV3.create(SourceSubjectKind.Work, workIdOf(src), src, rf, cb, k, V1, None))

  /** A WORK side under an `exact-identifier-v2` binding, with its four identifier sets. */
  def workX2(
      src: SourceRef,
      sets: WorkIdentifierSetsV3Draft,
      rf: Refs = None,
      cb: Refs = None,
      k: CompletenessChecklist = anyK
  ): SideExtrasV3 =
    ok(SideExtrasV3.create(SourceSubjectKind.Work, workIdOf(src), src, rf, cb, k, V2, Some(sets)))

  def workX(w: SnapWork): SideExtrasV3 = workX(w.source, w.rf, w.cb)

  def mentionX(
      src: SourceRef,
      position: Int,
      name: String,
      rf: Refs,
      k: CompletenessChecklist = anyK
  ): SideExtrasV3 =
    ok(
      SideExtrasV3.create(
        SourceSubjectKind.Mention,
        mentionId(src, position, name),
        src,
        rf,
        None,
        k,
        V1,
        None
      )
    )

  /** Author names for two mentions such that the mention at (`l`, `lp`) sorts before the one at
    * (`r`, `rp`) under `PairOrder`, so that a vector's listed left side is the canonical left.
    * Deterministic: the first such name, in a fixed sequence.
    */
  def listedNames(l: SourceRef, lp: Int, r: SourceRef, rp: Int): (String, String) = {
    val right = "synthetic author r"
    val rightId = mentionId(r, rp, right)
    val left = Iterator
      .from(0)
      .map(i => "synthetic author " + i)
      .find(n => UnsignedUtf8.compare(mentionId(l, lp, n), rightId) < 0)
      .get
    (left, right)
  }

  def features(
      l: SideExtrasV3,
      r: SideExtrasV3
  ): Map[String, CandidateFeature] =
    ok(CandidateFeaturesV3Draft.newFeatures(l, r)).map(f => f.name -> f).toMap

  def cells(fs: Map[String, CandidateFeature], names: Vector[String]): Vector[Cell] =
    names.map { n =>
      val f = fs(n)
      (f.status.wire, f.value)
    }

  /** The seven WORK citation entries in the column order of spec section 9.2. */
  val workCitationColumns: Vector[String] =
    Vector(
      "citation.refCountLeft",
      "citation.refCountRight",
      "citation.refInter",
      "citation.refUnion",
      "citation.coCitedByInter",
      "citation.coCitedByUnion",
      "citation.directCite"
    )

  /** The three MENTION citation entries in the column order of spec section 9.5. */
  val mentionCitationColumns: Vector[String] =
    Vector("work.citationDirectCite", "work.citationRefInter", "work.citationRefUnion")
}
