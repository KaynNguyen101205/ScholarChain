package scholarchain.domain

import scholarchain.domain.WireValue._

/** The synthetic values that the Phase 4D exact-identifier golden files freeze. Every value is
  * invented: the DBLP keys, `W9000000001`, the DOI `10.1234/synthetic.1`, the run IDs, the policy
  * labels and the names. `0000-0002-1825-0097` and `0000-0001-5109-3700` are ORCID's published
  * example iDs, used only for their known check characters; they name nobody. Nothing here is an
  * identity or a match. Shared test source: it compiles for core and core212.
  */
object ExactSamples {
  import Fixtures.ok

  val snapshot = "synthetic-snapshot-1"
  val exactRun: RunId = Samples.runId
  val dblpRun: RunId = ok(RunId.format(Fixtures.bytes("a0a1a2a3a4a5a6a7a8a9aaabacadaeaf")))
  val oaRun: RunId = ok(RunId.format(Fixtures.bytes("b0b1b2b3b4b5b6b7b8b9babbbcbdbebf")))
  val originPolicy = "example-upstream-policy-v0"
  val exactPolicy = "example-exact-policy-v0"
  val producer = "synthetic.fixture-producer"
  val ada: String = Samples.adaOrcid
  val otherOrcid = "0000-0001-5109-3700"
  val doi = "10.1234/synthetic.1"
  val doiUrl = "https://doi.org/10.1234/SYNTHETIC.1"
  val landing = "https://example.invalid/landing/ExactA2024"

  val keyA = "conf/synthetic/ExactA2024"
  val keyB = "conf/synthetic/ExactB2024"
  val srcA: SourceRef = ok(SourceRef.create(SourceType.Dblp, snapshot, keyA))
  val srcB: SourceRef = ok(SourceRef.create(SourceType.Dblp, snapshot, keyB))
  val oaSource: SourceRef = Samples.oaSource

  def upstreamProv(src: SourceRef, run: RunId): Provenance =
    ok(
      Provenance.create(
        "synthetic.upstream-producer",
        Vector(src),
        None,
        run,
        Some(originPolicy),
        None,
        None,
        None
      )
    )

  def exactProv(src: SourceRef): Provenance =
    ok(
      Provenance.create(producer, Vector(src), None, exactRun, Some(exactPolicy), None, None, None)
    )

  def mention(work: WorkId, position: Int, name: String, ids: Vector[String], src: SourceRef) =
    ok(
      AuthorMention.create(
        ok(StableIds.mentionId(work, position, name)),
        work,
        position,
        name,
        ok(TextNormalization.folded(name)),
        None,
        ids,
        Vector(),
        upstreamProv(src, dblpRun)
      )
    )

  def dblpWork(
      key: String,
      urls: Vector[String],
      doiField: Option[String],
      authors: Vector[(String, Vector[String])]
  ): WorkRecord = {
    val src = ok(SourceRef.create(SourceType.Dblp, snapshot, key))
    val id = ok(StableIds.workId(SourceType.Dblp, key))
    ok(
      WorkRecord.create(
        id,
        SourceType.Dblp,
        key,
        "A Synthetic Exact Study",
        "a synthetic exact study",
        Some(2024),
        None,
        doiField,
        None,
        Some("inproceedings"),
        urls,
        authors.zipWithIndex.map { case ((name, ids), i) => mention(id, i, name, ids, src) },
        None,
        upstreamProv(src, dblpRun)
      )
    )
  }

  val workA: WorkRecord = dblpWork(
    keyA,
    Vector(doiUrl, landing),
    Some(doi),
    Vector("Ada Example" -> Vector(ada), "Grace Example" -> Vector(ada))
  )
  val workB: WorkRecord = dblpWork(keyB, Vector(doiUrl), Some(doi), Vector())

  def oaAssertion(
      kind: SourceSubjectKind,
      subject: String,
      ns: IdentifierNamespace,
      path: String,
      raw: String
  ): SourceIdentifierAssertion =
    ok(
      SourceIdentifierAssertion.derive(kind, subject, ns, path, raw, upstreamProv(oaSource, oaRun))
    )

  val oaMention: MentionId = Samples.oaMention
  val oaWork: WorkId = Samples.oaWorkId

  val orcidObserved: SourceIdentifierAssertion = oaAssertion(
    SourceSubjectKind.Mention,
    oaMention.value,
    IdentifierNamespace.Orcid,
    "authorships[0].author.observed_orcids[1]",
    "https://orcid.org/" + ada
  )
  val orcidAuthor: SourceIdentifierAssertion = oaAssertion(
    SourceSubjectKind.Mention,
    oaMention.value,
    IdentifierNamespace.Orcid,
    "authorships[0].author.orcid",
    "https://orcid.org/" + otherOrcid
  )
  val oaDoi: SourceIdentifierAssertion = oaAssertion(
    SourceSubjectKind.Work,
    oaWork.value,
    IdentifierNamespace.Doi,
    "doi",
    "https://doi.org/" + doi
  )
  val oaIdsDoi: SourceIdentifierAssertion = oaAssertion(
    SourceSubjectKind.Work,
    oaWork.value,
    IdentifierNamespace.Doi,
    "ids.doi",
    "https://doi.org/" + doi
  )

  def fromAssertion(a: SourceIdentifierAssertion): ExactIdentifierObservation =
    ok(ExactIdentifierObservation.fromAssertion(a, oaRun, exactProv(oaSource)))

  def fromWork(
      work: WorkRecord,
      ns: IdentifierNamespace,
      path: String
  ): ExactIdentifierObservation =
    ok(
      ExactIdentifierObservation.fromWorkField(
        work,
        ns,
        path,
        dblpRun,
        exactProv(work.provenance.sources.head)
      )
    )

  val obsOrcidObserved: ExactIdentifierObservation = fromAssertion(orcidObserved)
  val obsOrcidAuthor: ExactIdentifierObservation = fromAssertion(orcidAuthor)
  val obsOaDoi: ExactIdentifierObservation = fromAssertion(oaDoi)
  val obsOaIdsDoi: ExactIdentifierObservation = fromAssertion(oaIdsDoi)
  val obsDblpADoi: ExactIdentifierObservation =
    fromWork(workA, IdentifierNamespace.Doi, "sourceUrls[0]")
  val obsDblpBDoi: ExactIdentifierObservation =
    fromWork(workB, IdentifierNamespace.Doi, "sourceUrls[0]")
  val obsAda: ExactIdentifierObservation =
    fromWork(workA, IdentifierNamespace.Orcid, "authors[0].sourceAuthorIds[0]")
  val obsGrace: ExactIdentifierObservation =
    fromWork(workA, IdentifierNamespace.Orcid, "authors[1].sourceAuthorIds[0]")

  val doiObservations: Vector[ExactIdentifierObservation] =
    Vector(obsDblpADoi, obsOaDoi, obsOaIdsDoi)

  def group(observations: Vector[ExactIdentifierObservation], limit: Int) =
    ExactIdentifierGroup.fromObservations(observations, limit, producer, exactRun, exactPolicy)

  def conflict(
      kind: ExactConflictKind,
      observations: Vector[ExactIdentifierObservation],
      limit: Int
  ) =
    ExactIdentifierConflict.fromObservations(
      kind,
      observations,
      limit,
      producer,
      exactRun,
      exactPolicy
    )

  val doiGroup: ExactIdentifierGroup = ok(group(doiObservations, 4))
  val doiGroupOversize: ExactIdentifierGroup = ok(group(doiObservations, 2))

  val multipleValues: ExactIdentifierConflict =
    ok(
      conflict(
        ExactConflictKind.MultipleValuesOnSubject,
        Vector(obsOrcidObserved, obsOrcidAuthor),
        4
      )
    )
  val keyOnRecords: ExactIdentifierConflict =
    ok(
      conflict(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        Vector(obsDblpADoi, obsDblpBDoi),
        4
      )
    )
  val keyOnSubjects: ExactIdentifierConflict =
    ok(conflict(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, Vector(obsAda, obsGrace), 4))

  /** Rewrites one field of the provenance object nested in a record tree. */
  def withProvenance(o: WObject, key: String, value: WireValue): WObject = {
    val p = Fixtures.field(o, "provenance").asInstanceOf[WObject]
    Fixtures.replacing(o, "provenance", Fixtures.replacing(p, key, value))
  }

  /** Every object key in a tree, recursively. */
  def keys(v: WireValue): Vector[String] =
    v match {
      case WObject(fields) => fields.flatMap { case (k, x) => k +: keys(x) }
      case WArray(items)   => items.flatMap(keys)
      case _               => Vector()
    }
}
