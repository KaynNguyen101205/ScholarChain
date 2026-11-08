package scholarchain.blocking

import scholarchain.domain._

/** Builds synthetic `candidate-side-v2` values (label pair `blocking-key-v2`,
  * `candidate-features-v2`) for the v2 specs. Every key, name, venue, institution ID and run is
  * invented. Shared test source for the `core` and `core212` variants.
  */
object SideBuildersV2 {
  import Fixtures.ok
  import SideBuilders.{mentionId, producer, run, workIdOf}

  val B1: String = BlockingPolicy.Version
  val F1: String = CandidateFeatures.Version
  val B2: String = BlockingPolicy.VersionV2
  val F2: String = CandidateFeatures.VersionV2

  def prov2(src: SourceRef): Provenance =
    ok(Provenance.create(producer, Vector(src), None, run, Some(B2), None, None, None))

  def inst(value: String): CandidateSideInstitution =
    ok(CandidateSideInstitution.create(IdentifierNamespace.OpenAlexInstitution, value))

  def work2(
      src: SourceRef,
      title: String,
      year: Option[Int],
      authors: Vector[String],
      venue: Option[String],
      ids: Vector[CandidateSideIdentifier] = Vector()
  ): CandidateSide =
    ok(
      CandidateSide.create(
        SourceSubjectKind.Work,
        workIdOf(src),
        None,
        None,
        title,
        year,
        authors,
        ok(CandidateSide.sortedIdentifiers(ids)),
        Vector(),
        venue,
        Vector(),
        B2,
        F2,
        prov2(src)
      )
    )

  def mention2(
      src: SourceRef,
      title: String,
      year: Option[Int],
      authors: Vector[String],
      position: Int,
      institutions: Vector[CandidateSideInstitution] = Vector(),
      ids: Vector[CandidateSideIdentifier] = Vector()
  ): CandidateSide =
    ok(
      CandidateSide.create(
        SourceSubjectKind.Mention,
        mentionId(src, position, authors(position)),
        Some(authors(position)),
        Some(position),
        title,
        year,
        authors,
        ok(CandidateSide.sortedIdentifiers(ids)),
        Vector(),
        None,
        ok(CandidateSide.sortedInstitutions(institutions)),
        B2,
        F2,
        prov2(src)
      )
    )

  /** The same subject as a `candidate-side-v1` value: every v1 field equal, no VN and no IA. */
  def asV1(s: CandidateSide): CandidateSide =
    ok(
      CandidateSide.create(
        s.subjectKind,
        s.subjectId,
        s.normalizedName,
        s.position,
        s.normalizedTitle,
        s.year,
        s.authorNames,
        s.identifiers,
        s.conflictIds,
        B1,
        F1,
        SideBuilders.prov(s.source)
      )
    )

  /** The pair in `PairOrder` canonical order. */
  def ordered(a: CandidateSide, b: CandidateSide): (CandidateSide, CandidateSide) =
    if (UnsignedUtf8.compare(a.subjectId, b.subjectId) < 0) (a, b) else (b, a)
}
