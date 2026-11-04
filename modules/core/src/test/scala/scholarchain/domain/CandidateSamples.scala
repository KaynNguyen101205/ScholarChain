package scholarchain.domain

import scholarchain.blocking.{
  BlockingFamily,
  BlockingKeyBounds,
  BlockingPolicy,
  CandidateFeatures,
  KeyResult
}

/** The synthetic values that the Phase 4E golden files freeze, built here through the public core
  * factories (the generator built the same files independently, in Python). Every value is
  * invented: the DBLP key, the OpenAlex work ID, the DOI, the snapshots, the run and the names. The
  * MENTION and WORK pairs are the worked example of candidate-features-v1 section 9. Candidate
  * generation only; not identity, not a match. Shared test source for core and core212.
  */
object CandidateSamples {
  import Fixtures.ok

  val sampleRun: RunId = Samples.runId
  val producer = "synthetic.fixture-producer"
  val blocking: String = BlockingPolicy.Version
  val features: String = CandidateFeatures.Version

  val dblpA: SourceRef =
    ok(SourceRef.create(SourceType.Dblp, "synthetic-snapshot-1", "conf/synthetic/CandA2019"))
  val oaB: SourceRef = ok(
    SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-2", "W9000000004")
  )
  val workA: WorkId = ok(StableIds.workId(SourceType.Dblp, dblpA.recordId))
  val workB: WorkId = ok(StableIds.workId(SourceType.OpenAlex, oaB.recordId))

  val doiGroup: ExactGroupId = {
    val a = ok(
      StableIds.exactIdentifierObservationId(
        dblpA,
        ExactObservationOrigin.WorkField,
        "sourceUrls[0]",
        IdentifierNamespace.Doi
      )
    )
    val b = ok(
      StableIds.exactIdentifierObservationId(
        oaB,
        ExactObservationOrigin.SourceAssertion,
        "doi",
        IdentifierNamespace.Doi
      )
    )
    val digest = ok(ExactMemberDigest.group(Vector(a, b)))
    ok(StableIds.exactIdentifierGroupId(IdentifierNamespace.Doi, "10.1/abc", 2L, digest))
  }

  def prov(sources: Vector[SourceRef], pointer: Option[String] = None): Provenance =
    ok(Provenance.create(producer, sources, pointer, sampleRun, Some(blocking), None, None, None))

  val doi: CandidateSideIdentifier =
    ok(CandidateSideIdentifier.create(IdentifierNamespace.Doi, "10.1/abc", Some(doiGroup)))

  val namesA: Vector[String] = Vector("jürgen müller", "anna schmidt")
  val rawA: Vector[String] = Vector("Jürgen Müller", "Anna Schmidt")
  val namesB: Vector[String] = Vector("anna schmidt", "j. muller", "bo li")
  val rawB: Vector[String] = Vector("Anna Schmidt", "J. Muller", "Bo Li")
  val titleA = "a survey of graph databases"
  val titleB = "a survey of graph databases."

  private def side(
      kind: SourceSubjectKind,
      id: String,
      position: Option[Int],
      title: String,
      year: Int,
      names: Vector[String],
      src: SourceRef
  ): CandidateSide =
    ok(
      CandidateSide.create(
        kind,
        id,
        position.map(names),
        position,
        title,
        Some(year),
        names,
        Vector(doi),
        Vector(),
        blocking,
        features,
        prov(Vector(src))
      )
    )

  val mentionLeft: CandidateSide = side(
    SourceSubjectKind.Mention,
    ok(StableIds.mentionId(workA, 0, rawA(0))).value,
    Some(0),
    titleA,
    2019,
    namesA,
    dblpA
  )
  val mentionRight: CandidateSide = side(
    SourceSubjectKind.Mention,
    ok(StableIds.mentionId(workB, 1, rawB(1))).value,
    Some(1),
    titleB,
    2020,
    namesB,
    oaB
  )
  val workLeft: CandidateSide =
    side(SourceSubjectKind.Work, workA.value, None, titleA, 2019, namesA, dblpA)
  val workRight: CandidateSide =
    side(SourceSubjectKind.Work, workB.value, None, titleB, 2020, namesB, oaB)

  private def member(s: CandidateSide): CandidateBlockMember =
    ok(CandidateBlockMember.create(s.subjectId, s.source))

  private def block(
      family: BlockingFamily,
      level: Int,
      keyText: String,
      sides: Vector[CandidateSide],
      maxBlockSize: Int,
      group: Option[ExactGroupId]
  ): CandidateBlock =
    ok(
      CandidateBlock.fromMembers(
        blocking,
        family,
        level,
        keyText,
        sides.map(member),
        maxBlockSize,
        group,
        producer,
        sampleRun
      )
    )

  val blockWx: CandidateBlock =
    block(BlockingFamily.WX, 0, "WX|doi|10.1/abc", Vector(workLeft, workRight), 2, Some(doiGroup))
  val blockW1: CandidateBlock =
    block(BlockingFamily.W1, 0, "W1|" + titleA, Vector(workLeft, workRight), 1, None)
  val blockW1y: CandidateBlock =
    block(BlockingFamily.W1, 1, "W1Y|" + titleA + "|2019", Vector(workLeft), 1, None)
  val blockW2: CandidateBlock =
    block(BlockingFamily.W2, 0, "W2|survey graph databases", Vector(workLeft, workRight), 2, None)
  val blockR1: CandidateBlock =
    block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mentionLeft, mentionRight), 2, None)
  val blockRw: CandidateBlock = block(
    BlockingFamily.RW,
    0,
    "RW|doi|muller|j|10.1/abc",
    Vector(mentionLeft, mentionRight),
    2,
    Some(doiGroup)
  )

  val coverage: CandidateCoverage =
    ok(
      CandidateCoverage.membership(
        workLeft.subjectId,
        workLeft.source,
        blockW1,
        producer,
        sampleRun
      )
    )

  val coverageNoBlock: CandidateCoverage = {
    val bounds = ok(BlockingKeyBounds.create(64, 4096, 1))
    ok(BlockingPolicy.evaluate(mentionRight, BlockingFamily.R1, 2, bounds)) match {
      case KeyResult.NoBlock(outcome, keyCount) =>
        ok(
          CandidateCoverage.noBlock(
            SourceSubjectKind.Mention,
            mentionRight.subjectId,
            mentionRight.source,
            BlockingFamily.R1,
            2,
            outcome,
            keyCount,
            blocking,
            producer,
            sampleRun
          )
        )
      case other => throw new AssertionError("expected a no-block outcome, got " + other)
    }
  }

  val mentionCandidate: MatchCandidate = ok(
    MatchCandidate.fromSides(
      mentionRight,
      mentionLeft,
      Vector(blockRw.blockId, blockR1.blockId),
      32,
      producer,
      sampleRun
    )
  )

  val workCandidate: MatchCandidate = ok(
    MatchCandidate.fromSides(
      workLeft,
      workRight,
      Vector(blockWx.blockId, blockW2.blockId),
      1,
      producer,
      sampleRun
    )
  )

  val link: CandidateBlockLink =
    ok(
      CandidateBlockLink.of(
        workCandidate,
        blockWx.blockId,
        BlockingFamily.WX,
        0,
        producer,
        sampleRun
      )
    )

  val overflow: CandidateOverflow = ok(
    CandidateOverflow.of(
      mentionRight.subjectId,
      mentionRight.source,
      2L,
      1,
      blocking,
      features,
      producer,
      sampleRun
    )
  )
}
