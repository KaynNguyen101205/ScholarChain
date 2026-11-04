package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  ExactConflictKind,
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactMemberDigest,
  IdentifierNamespace,
  SourceType
}

import IdentifierTestSupport.*

// J03 and J04 end to end on SYNTHETIC upstreams (real DBLP and J02 runs of synthetic inputs):
// agreement groups, singletons, the three PROPOSED conflict kinds, DUPLICATE and oversize records.
// Every group and conflict states identifier agreement or a structural inconsistency only.
class IdentifierJoinJobSpec extends AnyFunSuite {

  private val o1 = orcid("000000021825009")
  private val o2 = orcid("000000034000000")
  private val o3 = orcid("000000051234567")

  // DBLP: d1 shares a DOI and an ORCID with OpenAlex W1; d2 and d3 share one DOI (a DBLP
  // record-level conflict); d4 carries two DOIs (a multi-value subject); d5 has a mention that
  // repeats an ORCID of another mention of the same work.
  private lazy val dblp = dblpRun(
    "join-dblp",
    dblpWork(
      "conf/x/d1",
      Vector("Ann A" -> Some(o1), "Bob B" -> None),
      Vector("https://doi.org/10.5555/SHARED.1")
    ),
    dblpWork("conf/x/d2", Vector("Cy C" -> None), Vector("https://doi.org/10.5555/twice")),
    dblpWork("conf/x/d3", Vector("Di D" -> None), Vector("https://doi.org/10.5555/twice")),
    dblpWork(
      "conf/x/d4",
      Vector("Ed E" -> None),
      Vector("https://doi.org/10.5555/four.a", "https://doi.org/10.5555/four.b")
    ),
    dblpWork(
      "conf/x/d5",
      Vector("Fa F" -> Some(o3), "Gi G" -> Some(o3)),
      Vector("http://example.org/x")
    )
  )

  private lazy val openAlex = sourceRun(
    "join-openalex",
    openAlexWork("W1", Some("10.5555/shared.1"), Vector(("Ann A", Some("A1"), Some(o1)))),
    openAlexWork("W2", Some("10.5555/w2"), Vector(("Hal H", Some("A2"), Some(o2))))
  )

  private lazy val result =
    runIdentifier("join", Vector(upstream(dblp), upstream(openAlex)))

  test("the run SUCCEEDS, commits, and passes the public gate") {
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assertResult(IdentifierPipeline.CommittedState)(result.identifierRunCompletion)
    assert(result.identifierPublished)
    assert(openIdentifier(result).isRight, openIdentifier(result))
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(result.evidenceClass)
  }

  test("a DOI and an ORCID agreed on by DBLP and OpenAlex form cross-source groups") {
    val byKey = groups(result).map(g => (g.namespace, g.normalizedValue) -> g).toMap
    val doi = byKey((IdentifierNamespace.Doi, "10.5555/shared.1"))
    assertResult(2L)(doi.subjectCount)
    assertResult(2L, "one DBLP link and the OpenAlex doi")(doi.memberCount)
    assertResult(Set(SourceType.Dblp, SourceType.OpenAlex))(
      doi.members.map(_.source.sourceType).toSet
    )
    val orcidGroup = byKey((IdentifierNamespace.Orcid, o1))
    assertResult(2L)(orcidGroup.subjectCount)
    assert(!doi.oversize && !orcidGroup.oversize)
    assert(join(result, IdentifierCounters.GroupsCrossSource) >= 2L)
  }

  test("the three PROPOSED conflict kinds are each found, and no group is suppressed") {
    val all = conflicts(result)
    val kinds = all.groupBy(_.kind).map { case (k, v) => k -> v.size }
    assertResult(Some(1))(kinds.get(ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot))
    assertResult(Some(1))(kinds.get(ExactConflictKind.MultipleValuesOnSubject))
    assertResult(Some(1))(kinds.get(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord))
    assert(
      groups(result).exists(_.normalizedValue == "10.5555/twice"),
      "the twice DOI still groups"
    )
    assertResult(all.size.toLong)(join(result, IdentifierCounters.Conflict))
  }

  test("a key on one subject is counted, not grouped") {
    assert(join(result, IdentifierCounters.SingleSubjectKeys) > 0L)
    assert(!groups(result).exists(_.normalizedValue == "10.5555/w2"))
    assertResult(0L)(join(result, IdentifierCounters.EmittedPair))
  }

  // Oversize: three DBLP works and one OpenAlex work (doi plus ids.doi) carry one DOI, so the key
  // has 5 observations of 4 subjects, and the DBLP record-level conflict has 3 observations. With
  // a memberLimit of 2 both are oversize: no member is listed, and the digest is streamed.
  private lazy val bigDblp = dblpRun(
    "oversize-dblp",
    dblpWork("conf/y/1", Vector("A A" -> None), Vector("https://doi.org/10.5555/big")),
    dblpWork("conf/y/2", Vector("B B" -> None), Vector("https://doi.org/10.5555/big")),
    dblpWork("conf/y/3", Vector("C C" -> None), Vector("https://doi.org/10.5555/big"))
  )

  private lazy val bigOpenAlex = sourceRun(
    "oversize-openalex",
    openAlexWork(
      "W30",
      Some("10.5555/big"),
      Vector(),
      extra =
        ""","ids":{"openalex":"https://openalex.org/W30","doi":"https://doi.org/10.5555/big"}"""
    )
  )

  private lazy val oversize = runIdentifier(
    "oversize",
    Vector(upstream(bigDblp), upstream(bigOpenAlex)),
    testBounds.copy(maxGroupObservations = 2)
  )

  private def bigObservations =
    observations(oversize).filter(o =>
      o.namespace == IdentifierNamespace.Doi && o.normalizedValue == "10.5555/big"
    )

  test("an oversize group lists no member, streams its digest, and its pointer resolves") {
    assertResult(RunOutcome.Succeeded, oversize.detail)(oversize.outcome)
    val g = groups(oversize).find(_.normalizedValue == "10.5555/big").get
    assert(g.oversize)
    assertResult(2)(g.memberLimit)
    assertResult(5L)(g.memberCount)
    assertResult(4L)(g.subjectCount)
    assert(g.members.isEmpty)
    assert(g.provenance.sources.isEmpty)
    assertResult(Some(ExactIdentifierGroup.PointerPrefix + g.groupId.value))(
      g.provenance.sourcesPointer
    )
    assertResult(5, "the pointer resolves to every observation of the key")(bigObservations.size)
    assertResult(Right(g.memberDigest))(
      ExactMemberDigest.group(bigObservations.map(_.observationId))
    )
    assertResult(1L)(join(oversize, IdentifierCounters.OversizeExactGroup))
  }

  test("an oversize conflict keeps its scope and counts, and lists nothing") {
    val c = conflicts(oversize)
      .find(_.kind == ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot)
      .get
    assert(c.oversize)
    assertResult(SourceType.Dblp)(c.sourceType)
    assertResult(Some("10.5555/big"))(c.normalizedValue)
    assertResult(3L)(c.observationCount)
    assertResult(3L)(c.recordCount)
    assertResult(3L)(c.subjectCount)
    assert(c.observationIds.isEmpty && c.subjectIds.isEmpty && c.normalizedValues.isEmpty)
    assertResult(Some(ExactIdentifierConflict.PointerPrefix + c.conflictId.value))(
      c.provenance.sourcesPointer
    )
    val dblpIds =
      bigObservations.filter(_.source.sourceType == SourceType.Dblp).map(_.observationId)
    assertResult(Right(c.memberDigest))(ExactMemberDigest.conflict(dblpIds))
    assertResult(1L)(join(oversize, IdentifierCounters.OversizeExactConflict))
  }

  test("DUPLICATE counts n - 1 per subject key: OpenAlex doi and ids.doi, id and ids.openalex") {
    assertResult(2L)(join(oversize, IdentifierCounters.Duplicate))
    assert(!conflicts(oversize).exists(_.kind == ExactConflictKind.MultipleValuesOnSubject))
  }

  test("an inline group lists every observation ascending, with its sources sorted") {
    val g = groups(result).find(_.normalizedValue == "10.5555/twice").get
    assert(!g.oversize)
    val ids = g.members.map(_.observationId.value)
    assertResult(scholarchain.domain.UnsignedUtf8.sorted(ids))(ids)
    assertResult(Right(g.memberDigest))(ExactMemberDigest.group(g.members.map(_.observationId)))
    assertResult(g.members.map(_.source).distinct.size)(g.provenance.sources.size)
  }

  test("the conflict records carry their kind's scope scalars exactly") {
    val all = conflicts(result)
    val multi = all.find(_.kind == ExactConflictKind.MultipleValuesOnSubject).get
    assertResult(Some("conf/x/d4"))(multi.recordId)
    assertResult(None)(multi.normalizedValue)
    assertResult(Vector("10.5555/four.a", "10.5555/four.b"))(multi.normalizedValues)
    val subjects = all.find(_.kind == ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord).get
    assertResult(Some("conf/x/d5"))(subjects.recordId)
    assertResult(None)(subjects.subjectId)
    assertResult(2L)(subjects.subjectCount)
    val records = all.find(_.kind == ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot).get
    assertResult(None)(records.recordId)
    assertResult(2L)(records.recordCount)
  }
}
