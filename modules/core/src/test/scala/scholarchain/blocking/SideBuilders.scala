package scholarchain.blocking

import scholarchain.domain._

/** Builds synthetic `candidate-side-v1` values for the specs. Every key, name and run is invented.
  * Shared test source for the `core` and `core212` variants.
  */
object SideBuilders {
  import Fixtures.ok

  val run: RunId = Samples.runId
  val producer = "synthetic.fixture-producer"

  def dblp(key: String): SourceRef =
    ok(SourceRef.create(SourceType.Dblp, "synthetic-snapshot-1", key))

  def openAlex(w: String): SourceRef =
    ok(SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-2", w))

  def workIdOf(src: SourceRef): String = ok(StableIds.workId(src.sourceType, src.recordId)).value

  def prov(src: SourceRef): Provenance =
    ok(
      Provenance.create(
        producer,
        Vector(src),
        None,
        run,
        Some(BlockingPolicy.Version),
        None,
        None,
        None
      )
    )

  def ident(ns: IdentifierNamespace, value: String, group: Option[ExactGroupId] = None) =
    ok(CandidateSideIdentifier.create(ns, value, group))

  def work(
      src: SourceRef,
      title: String,
      year: Option[Int],
      authors: Vector[String],
      ids: Vector[CandidateSideIdentifier] = Vector(),
      conflicts: Vector[ExactConflictId] = Vector()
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
        conflicts,
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        prov(src)
      )
    )

  def mentionId(src: SourceRef, position: Int, name: String): String =
    ok(StableIds.mentionId(ok(WorkId.parse(workIdOf(src))), position, name)).value

  def mention(
      src: SourceRef,
      title: String,
      year: Option[Int],
      authors: Vector[String],
      position: Int,
      ids: Vector[CandidateSideIdentifier] = Vector(),
      conflicts: Vector[ExactConflictId] = Vector()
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
        conflicts,
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        prov(src)
      )
    )

  /** A string of code points. */
  def cps(codePoints: Int*): String = BlockingText.fromCodePoints(codePoints.toVector)
}
