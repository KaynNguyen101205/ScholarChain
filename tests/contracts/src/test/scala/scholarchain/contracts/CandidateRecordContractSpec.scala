package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.blocking._
import scholarchain.domain._

import CandidateCorpus._
import ContractSupport._

// Work order 4E-TEST-CONTRACTS-B: adversarial contract cases for the five published C1 records
// (candidate-block-v1, candidate-coverage-v1, match-candidate-v1, candidate-block-link-v1,
// candidate-overflow-v1) and the internal side codec candidate-side-v1. Build variant:
// contractTests, Scala 3, against `core` only. Public core API only. Inputs are the synthetic
// corpora of contracts/candidate-vectors.independent.json. A failing test marks a core defect
// (owner domain-engineer) and is left in place.
class CandidateRecordContractSpec extends AnyFunSuite {

  private val doc = ujson.read(resourceText("contracts/candidate-vectors.independent.json"))
  private val fc: Corpus =
    corpus(doc("corpora").arr.find(_("name").str == "features").get)

  private val runId: RunId = CandidateCorpus.run

  private def work(rec: String): Work = fc.works.find(_.source.recordId == rec).get
  private def mentionAt(w: Work, p: Int): String = w.authors.find(_.position == p).get.mentionId

  private def sideOf(kind: String, id: String): CandidateSide =
    right(CandidateCorpus.side(fc, Vector(), kind, id), s"$kind $id")

  // The CF s9 worked example: a DBLP and an OpenAlex mention, and their works.
  private val wD = work("conf/synthetic/Survey2019")
  private val wO = work("W9100000001")
  private val wD2 = work("conf/synthetic/Solo")
  private val mD = sideOf("MENTION", mentionAt(wD, 0))
  private val mO = sideOf("MENTION", mentionAt(wO, 1))
  private val mD2 = sideOf("MENTION", mentionAt(wD2, 0))
  private val workD = sideOf("WORK", wD.workId)
  private val workO = sideOf("WORK", wO.workId)

  private def blockId(kind: SourceSubjectKind, f: BlockingFamily, level: Int, key: String) =
    right(StableIds.candidateBlockId(BlockingPolicy.Version, kind, f, level, key))

  private def member(s: CandidateSide): CandidateBlockMember =
    right(CandidateBlockMember.create(s.subjectId, s.source))

  private val digest = "sha256:" + "cd" * 32

  // ---- strict decoding, shared by every record --------------------------------------------------

  private def strict[T](codec: WireCodec[T], value: T): Unit = {
    val text = codec.write(value)
    assertResult(Right(value), codec.typeName)(codec.read(text))
    assertResult(text, codec.typeName)(codec.write(right(codec.read(text))))
    val keys = topLevelKeys(text)
    assertResult("schemaVersion", codec.typeName)(keys.head)
    keys.foreach { k =>
      assert(codec.read(removeKey(text, k)).isLeft, s"${codec.typeName}: missing $k accepted")
    }
    assert(codec.read(addKey(text, "decision", ujson.Str("x"))).isLeft, codec.typeName)
    assert(codec.read(addKey(text, "score", ujson.Num(1))).isLeft, codec.typeName)
    keys.foreach { k =>
      val json = ujson.read(text)
      val dup = "{" + ujson.write(ujson.Str(k)) + ":" + ujson.write(json(k)) + "," + text.drop(1)
      assert(codec.read(dup).isLeft, s"${codec.typeName}: duplicate $k accepted")
    }
    val wrong = ujson.read(text)
    wrong("schemaVersion") = codec.schemaVersion.replace("-v1", "-v2")
    assert(codec.read(ujson.write(wrong)).isLeft, codec.typeName)
    wrong("schemaVersion") = ujson.Null
    assert(codec.read(ujson.write(wrong)).isLeft, codec.typeName)
    assert(codec.read(text + "x").isLeft, codec.typeName)
    assert(codec.read("[]").isLeft, codec.typeName)
  }

  private def edited[T](codec: WireCodec[T], value: T, key: String, v: ujson.Value) = {
    val json = ujson.read(codec.write(value))
    json(key) = v
    codec.read(ujson.write(json))
  }

  // ---- candidate-side-v1 --------------------------------------------------------------------------

  test("side: registry, strict decoding and round trip, for both kinds") {
    assertResult(Vector(CandidateSide))(CandidateContracts.internal)
    assert(!CandidateContracts.records.contains(CandidateSide), "the side is never published")
    assertResult(
      Vector(
        "candidate-block-v1",
        "candidate-coverage-v1",
        "match-candidate-v1",
        "candidate-block-link-v1",
        "candidate-overflow-v1"
      )
    )(CandidateContracts.schemaVersions)
    Vector(mD, mO, workD, workO).foreach(s => strict(CandidateSide, s))
    assertResult(
      Vector(
        "candidate-side" -> CandidateSide.schemaVersion,
        "blocking-key" -> BlockingPolicy.Version
      )
    )(
      CandidateFeatures.binding
    )
  }

  test("side: bound to its source; kind, position and name rules hold") {
    // a WORK side whose subject is not the work of its source
    assert(edited(CandidateSide, workD, "subjectId", ujson.Str(wO.workId)).isLeft)
    // a MENTION side whose position names no author, or whose name differs from its author
    assert(edited(CandidateSide, mD, "position", ujson.Num(7)).isLeft)
    assert(edited(CandidateSide, mD, "normalizedName", ujson.Str("someone else")).isLeft)
    // a WORK side with a name or position; a MENTION side without
    assert(edited(CandidateSide, workD, "position", ujson.Num(0)).isLeft)
    assert(edited(CandidateSide, workD, "normalizedName", ujson.Str("anna schmidt")).isLeft)
    assert(edited(CandidateSide, mD, "position", ujson.Null).isLeft)
    // a mention ID where a work ID belongs, and the other way round
    assert(edited(CandidateSide, workD, "subjectId", ujson.Str(mD.subjectId)).isLeft)
    assert(edited(CandidateSide, mD, "subjectKind", ujson.Str("WORK")).isLeft)
    // only WORK or MENTION
    assert(edited(CandidateSide, mD, "subjectKind", ujson.Str("INSTITUTION")).isLeft)
    // labels and provenance
    assert(edited(CandidateSide, mD, "blockingPolicyVersion", ujson.Str("blocking-key-v2")).isLeft)
    assert(
      edited(CandidateSide, mD, "featureSetVersion", ujson.Str("candidate-features-v2")).isLeft
    )
    val json = ujson.read(CandidateSide.write(mD))
    json("provenance")("policyVersion") = "exact-identifier-v1"
    assert(CandidateSide.read(ujson.write(json)).isLeft)
    val two = ujson.read(CandidateSide.write(mD))
    two("provenance")("sources") = ujson.Arr(
      ujson.read(SourceRef.write(mD.source)),
      ujson.read(SourceRef.write(mO.source))
    )
    assert(CandidateSide.read(ujson.write(two)).isLeft)
  }

  test("side: carried identifiers are normalized keys, of the side's namespaces, strictly sorted") {
    val orcid = right(CandidateSideIdentifier.create(ns("orcid"), "0000-0002-1825-0097", None))
    val doi = right(CandidateSideIdentifier.create(ns("doi"), "10.1/abc", None))
    // ORCID and openalex-author are MENTION-only
    assert(
      CandidateSide
        .create(
          SourceSubjectKind.Work,
          workD.subjectId,
          None,
          None,
          workD.normalizedTitle,
          workD.year,
          workD.authorNames,
          Vector(doi, orcid),
          Vector(),
          BlockingPolicy.Version,
          CandidateFeatures.Version,
          workD.provenance
        )
        .isLeft
    )
    // unsorted
    val unsorted = ujson.read(
      CandidateSide.write(right(CandidateCorpus.side(fc, Vector(), "MENTION", mentionAt(wD2, 0))))
    )
    val ids = unsorted("identifiers").arr
    ids.prepend(
      ujson.read(
        CandidateSideIdentifier.write(
          right(CandidateSideIdentifier.create(ns("doi"), "10.9/z", None))
        )
      )
    )
    ids.append(
      ujson.read(
        CandidateSideIdentifier.write(
          right(CandidateSideIdentifier.create(ns("doi"), "10.0/a", None))
        )
      )
    )
    assert(CandidateSide.read(ujson.write(unsorted)).isLeft)
    // not a fixed point of the normalizer, and a checksum-invalid ORCID iD
    assert(CandidateSideIdentifier.create(ns("doi"), "10.1/ABC", None).isLeft)
    assert(CandidateSideIdentifier.create(ns("orcid"), "0000-0003-1415-9265", None).isLeft)
    assert(CandidateSideIdentifier.create(ns("mag"), "123", None).isLeft)
    // one key, two groups
    val g1 = right(ExactGroupId.parse("eig1:" + "1" * 32))
    val g2 = right(ExactGroupId.parse("eig1:" + "2" * 32))
    assert(
      CandidateSide
        .sortedIdentifiers(
          Vector(
            right(CandidateSideIdentifier.create(ns("doi"), "10.1/abc", Some(g1))),
            right(CandidateSideIdentifier.create(ns("doi"), "10.1/abc", Some(g2)))
          )
        )
        .isLeft
    )
  }

  // ---- candidate-block-v1 --------------------------------------------------------------------------

  private def block(
      f: BlockingFamily,
      level: Int,
      key: String,
      ms: Vector[CandidateSide],
      max: Int,
      group: Option[ExactGroupId] = None
  ) =
    CandidateBlock.fromMembers(
      BlockingPolicy.Version,
      f,
      level,
      key,
      ms.map(member),
      max,
      group,
      producer,
      runId
    )

  test("block: dispositions are a function of memberCount, maxBlockSize and level") {
    val single = right(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mD), 2))
    assertResult(BlockDisposition.Singleton)(single.disposition)
    val expanded = right(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mO, mD), 2))
    assertResult(BlockDisposition.Expanded)(expanded.disposition)
    assertResult(Vector(mD.subjectId, mO.subjectId).sortWith((a, b) => utf8Compare(a, b) < 0))(
      expanded.members.map(_.subjectId)
    )
    assert(!expanded.oversize)
    assertResult(2L)(expanded.memberCount)
    assertResult(2L)(expanded.sourceCounts.map(_.count).sum)
    // more members than the bound: an oversize block listing none, its digest over all of them
    val three = right(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mO, mD, mD2), 2))
    assert(three.oversize && three.members.isEmpty)
    assertResult(BlockDisposition.OversizeRekeyed)(three.disposition)
    assertResult(3L)(three.memberCount)
    assertResult(
      right(
        CandidateDigest.blockMembers(
          Vector(mO, mD, mD2).map(_.subjectId).sortWith((a, b) => utf8Compare(a, b) < 0)
        )
      )
    )(three.memberDigest)
    assertResult(Vector(1L, 2L))(three.sourceCounts.map(_.count).sorted)
    def over(f: BlockingFamily, level: Int, key: String) =
      right(
        CandidateBlock.oversize(
          BlockingPolicy.Version,
          f,
          level,
          key,
          5L,
          Vector(
            right(CandidateSourceCount.create(SourceType.Dblp, 3L)),
            right(CandidateSourceCount.create(SourceType.OpenAlex, 2L))
          ),
          digest,
          4,
          None,
          producer,
          runId
        )
      )
    val rekeyed = over(BlockingFamily.R1, 0, "R1|muller|j")
    assertResult(BlockDisposition.OversizeRekeyed)(rekeyed.disposition)
    assert(rekeyed.oversize && rekeyed.members.isEmpty)
    assertResult(Some(CandidateBlock.PointerPrefix + rekeyed.blockId.value))(
      rekeyed.provenance.sourcesPointer
    )
    assert(rekeyed.provenance.sources.isEmpty)
    assertResult(BlockDisposition.OversizeUnexpanded)(
      over(BlockingFamily.R1, 2, "R1C|muller|jurgen|schmidt").disposition
    )
    assertResult(BlockDisposition.OversizeUnexpanded)(
      over(BlockingFamily.RX, 0, "RX|orcid|0000-0002-1825-0097").disposition
    )
    assertResult(BlockDisposition.OversizeRekeyed)(
      over(BlockingFamily.W3, 0, "W3|x|2019").disposition
    )
    assertResult(BlockDisposition.OversizeUnexpanded)(
      over(BlockingFamily.W3, 1, "W3T|x|2019|y").disposition
    )
    // an oversize factory call at or below the bound is refused
    assert(
      CandidateBlock
        .oversize(
          BlockingPolicy.Version,
          BlockingFamily.R1,
          0,
          "R1|muller|j",
          4L,
          Vector(right(CandidateSourceCount.create(SourceType.Dblp, 4L))),
          digest,
          4,
          None,
          producer,
          runId
        )
        .isLeft
    )
    Vector(single, expanded, rekeyed).foreach(b => strict(CandidateBlock, b))
    // the disposition, oversize flag and counts cannot be edited
    assert(edited(CandidateBlock, expanded, "disposition", ujson.Str("SINGLETON")).isLeft)
    assert(edited(CandidateBlock, expanded, "oversize", ujson.Bool(true)).isLeft)
    assert(edited(CandidateBlock, expanded, "memberCount", ujson.Num(3)).isLeft)
    assert(edited(CandidateBlock, expanded, "maxBlockSize", ujson.Num(1)).isLeft)
    assert(edited(CandidateBlock, rekeyed, "disposition", ujson.Str("OVERSIZE_UNEXPANDED")).isLeft)
  }

  test("block: the ID, root ID and member digest are recomputed; tampering is refused") {
    val b = right(block(BlockingFamily.R1, 1, "R1F|muller|jurgen", Vector(mD), 2))
    assertResult(blockId(SourceSubjectKind.Mention, BlockingFamily.R1, 1, "R1F|muller|jurgen"))(
      b.blockId
    )
    assertResult(Some(blockId(SourceSubjectKind.Mention, BlockingFamily.R1, 0, "R1|muller|j")))(
      b.rootBlockId
    )
    assertResult(None)(right(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mD), 2)).rootBlockId)
    val other = blockId(SourceSubjectKind.Mention, BlockingFamily.R1, 1, "R1F|muller|j")
    assert(edited(CandidateBlock, b, "blockId", ujson.Str(other.value)).isLeft)
    assert(edited(CandidateBlock, b, "rootBlockId", ujson.Str(other.value)).isLeft)
    assert(edited(CandidateBlock, b, "rootBlockId", ujson.Null).isLeft)
    assert(edited(CandidateBlock, b, "keyText", ujson.Str("R1F|muller|j")).isLeft)
    assert(edited(CandidateBlock, b, "memberDigest", ujson.Str(digest)).isLeft)
    assert(edited(CandidateBlock, b, "level", ujson.Num(2)).isLeft)
    assert(edited(CandidateBlock, b, "family", ujson.Str("W1")).isLeft)
    // a key text without the layout of its level has no block
    assert(block(BlockingFamily.R1, 1, "R1|muller|j", Vector(mD), 2).isLeft)
    assert(block(BlockingFamily.R1, 0, "R1F|muller|jurgen", Vector(mD), 2).isLeft)
    // a WORK member bound to another source (a mention ID cannot be bound without its work)
    CandidateBlockMember.create(workD.subjectId, workO.source) match {
      case Left(_)      => succeed
      case Right(wrong) =>
        assert(
          CandidateBlock
            .fromMembers(
              BlockingPolicy.Version,
              BlockingFamily.W1,
              0,
              "W1|x",
              Vector(wrong),
              2,
              None,
              producer,
              runId
            )
            .isLeft
        )
    }
    assert(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(workD), 2).isLeft)
    assert(block(BlockingFamily.W1, 0, "W1|x", Vector(mD), 2).isLeft)
    // An unsupported blocking label is refused. Work order 5A-TE-2: blocking-key-v2 became a
    // supported label (blocking-key-v2 s3, s7, s16 D3), so the refusal is now asserted for every
    // label outside the exact allowlist, for a v1-labelled block naming a v2-only family, and for a
    // v2 block relabelled v1 on the wire. Until 5A-DOM-1 this asserted that a blocking-key-v2 R1
    // block was refused.
    def underLabel(label: String, f: BlockingFamily, key: String, ms: Vector[CandidateSide]) =
      CandidateBlock.fromMembers(label, f, 0, key, ms.map(member), 2, None, producer, runId)
    val r1 = "R1|muller|j"
    val wv = "WV|systems|2021"
    val ra = "RA|openalex-institution|muller|j|I9000001"
    Vector(
      "blocking-key-v3",
      "blocking-key-v0",
      "Blocking-Key-V2",
      "blocking-key-v2 ",
      "blocking-key",
      "",
      "candidate-features-v2"
    ).foreach { l =>
      assert(underLabel(l, BlockingFamily.R1, r1, Vector(mD)).isLeft, s"R1 under '$l'")
      assert(underLabel(l, BlockingFamily.WV, wv, Vector(workD)).isLeft, s"WV under '$l'")
      assert(underLabel(l, BlockingFamily.RA, ra, Vector(mD)).isLeft, s"RA under '$l'")
    }
    assert(underLabel(null, BlockingFamily.R1, r1, Vector(mD)).isLeft, "null label")
    // a blocking-key-v1 block never names WV or RA (blocking-key-v2 s3, s7)
    assert(underLabel(BlockingPolicy.Version, BlockingFamily.WV, wv, Vector(workD)).isLeft)
    assert(underLabel(BlockingPolicy.Version, BlockingFamily.RA, ra, Vector(mD)).isLeft)
    // a blocking-key-v2 R1 block is valid: same key text, its own label and block ID
    val v2 = right(underLabel(BlockingPolicy.VersionV2, BlockingFamily.R1, r1, Vector(mD)))
    assertResult(BlockingPolicy.VersionV2)(v2.blockingPolicyVersion)
    assertResult(Some(BlockingPolicy.VersionV2))(v2.provenance.policyVersion)
    assertResult(
      right(
        StableIds.candidateBlockId(
          BlockingPolicy.VersionV2,
          SourceSubjectKind.Mention,
          BlockingFamily.R1,
          0,
          r1
        )
      )
    )(v2.blockId)
    assert(v2.blockId != blockId(SourceSubjectKind.Mention, BlockingFamily.R1, 0, r1))
    strict(CandidateBlock, v2)
    // the v2-only families are valid under blocking-key-v2
    val wvBlock = right(underLabel(BlockingPolicy.VersionV2, BlockingFamily.WV, wv, Vector(workD)))
    val raBlock = right(underLabel(BlockingPolicy.VersionV2, BlockingFamily.RA, ra, Vector(mD)))
    strict(CandidateBlock, wvBlock)
    strict(CandidateBlock, raBlock)
    // relabelling a v2 block on the wire is refused, whatever the target label
    Vector(v2, wvBlock, raBlock).foreach { b =>
      Vector(BlockingPolicy.Version, "blocking-key-v3").foreach { l =>
        assert(
          edited(CandidateBlock, b, "blockingPolicyVersion", ujson.Str(l)).isLeft,
          s"${b.family.wire} relabelled $l"
        )
      }
    }
  }

  test("block: an exact group is cited only by RX, RW and WX blocks") {
    val g = Some(right(ExactGroupId.parse("eig1:" + "3" * 32)))
    assert(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mD), 2, g).isLeft)
    assert(
      block(BlockingFamily.W1, 0, "W1|a survey of graph databases", Vector(workD), 2, g).isLeft
    )
    val rw = right(block(BlockingFamily.RW, 0, "RW|doi|muller|j|10.1/abc", Vector(mD, mO), 2, g))
    assertResult(g)(rw.exactGroupId)
    strict(CandidateBlock, rw)
    assert(
      right(
        block(BlockingFamily.WX, 0, "WX|doi|10.1/abc", Vector(workD, workO), 2, g)
      ).exactGroupId == g
    )
    assertResult(Some((ns("doi"), "10.1/x|y")))(
      BlockingPolicy.citedKey(BlockingFamily.WX, 0, "WX|doi|10.1/x|y")
    )
    assertResult(None)(BlockingPolicy.citedKey(BlockingFamily.W1, 0, "W1|x"))
  }

  // ---- candidate-coverage-v1 --------------------------------------------------------------------

  test("coverage: membership lines carry the block's disposition and no keyCount") {
    val b = right(block(BlockingFamily.R1, 0, "R1|muller|j", Vector(mO, mD), 2))
    val line = right(CandidateCoverage.membership(mD.subjectId, mD.source, b, producer, runId))
    assertResult(b.disposition)(line.outcome)
    assertResult(Some(b.blockId))(line.blockId)
    assertResult(None)(line.keyCount)
    assertResult(Vector(mD.source))(line.provenance.sources)
    assertResult(Some(BlockingPolicy.Version))(line.provenance.policyVersion)
    strict(CandidateCoverage, line)
    assert(edited(CandidateCoverage, line, "keyCount", ujson.Num(1)).isLeft)
    assert(edited(CandidateCoverage, line, "outcome", ujson.Str("NO_KEY")).isLeft)
    // RESIDUAL (step 4 review 21, finding 1): core cannot bind a mention ID to its source without
    // the work, so a DBLP mention with an OpenAlex SourceRef is accepted. The producer binds it
    // (J05s CandidateBinding, hadoop-engineer). A work ID carries its source, so it is refused.
    assert(CandidateCoverage.membership(mD.subjectId, mO.source, b, producer, runId).isRight)
    assert(CandidateCoverage.membership(workD.subjectId, workO.source, b, producer, runId).isLeft)
  }

  test("coverage: no-block outcomes occur only where the policy allows, with their keyCount") {
    def nb(f: BlockingFamily, level: Int, o: NoBlockOutcome, n: Long) =
      CandidateCoverage.noBlock(
        f.subjectKind,
        if (f.subjectKind == SourceSubjectKind.Work) workD.subjectId else mD.subjectId,
        mD.source,
        f,
        level,
        o,
        n,
        BlockingPolicy.Version,
        producer,
        runId
      )
    val ok = Vector(
      (BlockingFamily.R1, 0, NoBlockOutcome.NoKey, 0L),
      (BlockingFamily.WX, 0, NoBlockOutcome.NoKey, 0L),
      (BlockingFamily.R1, 2, NoBlockOutcome.NoFallbackKey, 0L),
      (BlockingFamily.W3, 1, NoBlockOutcome.NoFallbackKey, 0L),
      (BlockingFamily.R1, 2, NoBlockOutcome.ContextKeyOverflow, 5L),
      (BlockingFamily.RX, 0, NoBlockOutcome.TooManyKeys, 3L),
      (BlockingFamily.W1, 2, NoBlockOutcome.KeyTooLong, 1L),
      (BlockingFamily.R1, 2, NoBlockOutcome.KeyTooLong, 4L)
    )
    ok.foreach { case (f, l, o, n) =>
      val line = right(nb(f, l, o, n), s"${f.wire}/$l ${o.wire} $n")
      assertResult(None)(line.blockId)
      assertResult(Some(n))(line.keyCount)
      strict(CandidateCoverage, line)
    }
    val bad = Vector(
      (BlockingFamily.R1, 1, NoBlockOutcome.NoKey, 0L),
      (BlockingFamily.R1, 0, NoBlockOutcome.NoFallbackKey, 0L),
      (BlockingFamily.W1, 1, NoBlockOutcome.NoFallbackKey, 0L),
      (BlockingFamily.R1, 1, NoBlockOutcome.ContextKeyOverflow, 5L),
      (BlockingFamily.R1, 0, NoBlockOutcome.TooManyKeys, 3L),
      (BlockingFamily.R1, 2, NoBlockOutcome.TooManyKeys, 3L),
      (BlockingFamily.WX, 0, NoBlockOutcome.KeyTooLong, 0L),
      (BlockingFamily.R1, 0, NoBlockOutcome.NoKey, 1L),
      (BlockingFamily.W3, 2, NoBlockOutcome.NoFallbackKey, 0L)
    )
    bad.foreach { case (f, l, o, n) =>
      assert(nb(f, l, o, n).isLeft, s"${f.wire}/$l ${o.wire} $n accepted")
    }
  }

  // ---- match-candidate-v1 -------------------------------------------------------------------------

  private val b1 = blockId(SourceSubjectKind.Mention, BlockingFamily.R1, 0, "R1|muller|j")
  private val b2 =
    blockId(SourceSubjectKind.Mention, BlockingFamily.RW, 0, "RW|doi|muller|j|10.1/abc")

  test("candidate: inline and pointer forms; the form is a validation parameter") {
    val inline = right(MatchCandidate.fromSides(mD, mO, Vector(b2, b1, b1), 32, producer, runId))
    assertResult(2L)(inline.blockCount)
    assertResult(Vector(b1, b2).map(_.value).sortWith((a, b) => utf8Compare(a, b) < 0))(
      inline.blockIds.map(_.value)
    )
    assert(!inline.isPointerForm)
    assertResult(None)(inline.provenance.sourcesPointer)
    assert(MatchCandidate.formProblems(inline, 2).isEmpty)
    assert(MatchCandidate.formProblems(inline, 1).nonEmpty)
    val pointer = right(MatchCandidate.fromSides(mD, mO, Vector(b1, b2), 1, producer, runId))
    assert(pointer.isPointerForm)
    assertResult(2L)(pointer.blockCount)
    assertResult(inline.blockDigest)(pointer.blockDigest)
    assertResult(inline.candidateId)(pointer.candidateId)
    assertResult(Some(MatchCandidate.PointerPrefix + pointer.candidateId.value))(
      pointer.provenance.sourcesPointer
    )
    assert(MatchCandidate.formProblems(pointer, 1).isEmpty)
    assert(MatchCandidate.formProblems(pointer, 2).nonEmpty)
    Vector(inline, pointer).foreach(m => strict(MatchCandidate, m))
    assert(MatchCandidate.fromSides(mD, mO, Vector(), 32, producer, runId).isLeft)
    // the work pair too
    strict(
      MatchCandidate,
      right(MatchCandidate.fromSides(workO, workD, Vector(b1), 32, producer, runId))
    )
  }

  test("candidate: ID, order, digest and sources are recomputed; tampering is refused") {
    val m = right(MatchCandidate.fromSides(mO, mD, Vector(b1, b2), 32, producer, runId))
    assertResult(mD.subjectId)(m.leftId)
    val otherId = right(
      StableIds.matchCandidateId(
        SourceSubjectKind.Mention,
        mD.subjectId,
        mO.subjectId,
        mD.source,
        mO.source,
        BlockingPolicy.Version,
        "candidate-features-v0"
      )
    )
    assert(edited(MatchCandidate, m, "candidateId", ujson.Str(otherId.value)).isLeft)
    assert(edited(MatchCandidate, m, "leftId", ujson.Str(m.rightId)).isLeft)
    assert(edited(MatchCandidate, m, "rightId", ujson.Str(m.leftId)).isLeft)
    assert(edited(MatchCandidate, m, "blockDigest", ujson.Str(digest)).isLeft)
    assert(edited(MatchCandidate, m, "blockCount", ujson.Num(3)).isLeft)
    val reversed = m.blockIds.reverse.map(b => ujson.Str(b.value))
    assert(edited(MatchCandidate, m, "blockIds", ujson.Arr.from(reversed)).isLeft)
    assert(edited(MatchCandidate, m, "blockIds", ujson.Arr(m.blockIds.head.value)).isLeft)
    assert(
      edited(
        MatchCandidate,
        m,
        "exactGroupIds",
        ujson.Arr("eig1:" + "f" * 32, "eig1:" + "0" * 32)
      ).isLeft
    )
    assert(
      edited(MatchCandidate, m, "featureSetVersion", ujson.Str("candidate-features-v2")).isLeft
    )
    assert(edited(MatchCandidate, m, "blockingPolicyVersion", ujson.Str("blocking-key-v2")).isLeft)
    val json = ujson.read(MatchCandidate.write(m))
    json("provenance")("sources") = ujson.Arr(ujson.read(SourceRef.write(m.left)))
    assert(MatchCandidate.read(ujson.write(json)).isLeft)
    val model = ujson.read(MatchCandidate.write(m))
    model("provenance")("modelVersion") = "example-model-0"
    assert(MatchCandidate.read(ujson.write(model)).isLeft)
  }

  test("candidate: P1 cross-source only; no self-pair, no mixed kinds") {
    // two DBLP mentions
    assert(MatchCandidate.fromSides(mD, mD2, Vector(b1), 32, producer, runId).isLeft)
    // self pair
    assert(MatchCandidate.fromSides(mD, mD, Vector(b1), 32, producer, runId).isLeft)
    // a mention and a work
    assert(MatchCandidate.fromSides(mD, workO, Vector(b1), 32, producer, runId).isLeft)
    // RESIDUAL (21, finding 1): features are pair-local and do not apply P1; two DBLP mentions in
    // PairOrder get features. MatchCandidate.fromSides applies P1 (asserted above).
    val (s1, s2) = if (utf8Compare(mD.subjectId, mD2.subjectId) < 0) (mD, mD2) else (mD2, mD)
    assert(CandidateFeatures.compute(s1, s2).isRight)
    // features need PairOrder
    val (l, r) = if (utf8Compare(mD.subjectId, mO.subjectId) < 0) (mD, mO) else (mO, mD)
    assert(CandidateFeatures.compute(r, l).isLeft)
    assert(CandidateFeatures.compute(l, l).isLeft)
    assert(CandidateFeatures.compute(mD, workO).isLeft)
  }

  test("candidate: the catalog, allowed statuses and value kinds are enforced on read") {
    val m = right(MatchCandidate.fromSides(mD, mO, Vector(b1), 32, producer, runId))
    val text = MatchCandidate.write(m)
    def withFeatures(f: ujson.Arr => Unit) = {
      val json = ujson.read(text)
      f(new ujson.Arr(json("features").arr))
      MatchCandidate.read(ujson.write(json))
    }
    def feature(name: String)(a: ujson.Arr) = a.value.find(_("name").str == name).get
    // NOT_APPLICABLE-only entry given a value
    assert(withFeatures { a =>
      val x = feature("affiliation.institutionInter")(a); x("status") = "PRESENT"; x("value") = 0
    }.isLeft)
    // PRESENT-only entry made MISSING
    assert(withFeatures { a =>
      val x = feature("position.left")(a); x("status") = "MISSING_LEFT"; x("value") = ujson.Null
    }.isLeft)
    // a FLAG of 2, a negative COUNT, a PRESENT without a value, a value without PRESENT
    assert(withFeatures(a => feature("name.familyEqual")(a)("value") = 2).isLeft)
    assert(withFeatures(a => feature("name.tokenUnion")(a)("value") = -1).isLeft)
    assert(withFeatures(a => feature("name.tokenUnion")(a)("value") = ujson.Null).isLeft)
    assert(withFeatures { a =>
      val x = feature("exactId.orcidShared")(a); x("value") = 1
    }.isLeft)
    // missing, repeated, reordered and extra entries
    assert(withFeatures(a => a.value.remove(3)).isLeft)
    assert(withFeatures(a => a.value.append(a.value.head)).isLeft)
    assert(withFeatures { a =>
      val h = a.value.remove(0); a.value.append(h)
    }.isLeft)
    assert(withFeatures { a =>
      a.value.append(ujson.Obj("name" -> "zz.extra", "status" -> "PRESENT", "value" -> 1))
    }.isLeft)
    // a wrong status wire
    assert(withFeatures(a => feature("name.tokenUnion")(a)("status") = "INDETERMINATE").isLeft)
  }

  // ---- candidate-block-link-v1 and candidate-overflow-v1 ------------------------------------------

  test("link: strict, bound to its candidate and block") {
    val m = right(MatchCandidate.fromSides(mD, mO, Vector(b1, b2), 1, producer, runId))
    val link = right(CandidateBlockLink.of(m, b2, BlockingFamily.RW, 0, producer, runId))
    assertResult(m.candidateId)(link.candidateId)
    assertResult(m.provenance.sources)(link.provenance.sources)
    strict(CandidateBlockLink, link)
    // RESIDUAL (21, finding 1): a link's family and level are not checked against its block ID by
    // the record (b2 is an RW block); that consistency is a cross-record matter, and the J06b
    // in-run check compares only the link count and digest (hadoop-engineer).
    assert(CandidateBlockLink.of(m, b2, BlockingFamily.R1, 0, producer, runId).isRight)
    assert(CandidateBlockLink.of(m, b2, BlockingFamily.RW, 3, producer, runId).isLeft)
    assert(edited(CandidateBlockLink, link, "level", ujson.Num(5)).isLeft)
    assert(edited(CandidateBlockLink, link, "family", ujson.Str("R9")).isLeft)
    assert(edited(CandidateBlockLink, link, "candidateId", ujson.Str("mc1:xyz")).isLeft)
  }

  test("overflow: a MENTION above its cap, every candidate withheld, strict") {
    val o = right(
      CandidateOverflow.of(
        mD.subjectId,
        mD.source,
        5L,
        4,
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        producer,
        runId
      )
    )
    assertResult(SourceSubjectKind.Mention)(o.subjectKind)
    assertResult(5L)(o.withheldPairs)
    strict(CandidateOverflow, o)
    assert(edited(CandidateOverflow, o, "withheldPairs", ujson.Num(4)).isLeft)
    assert(edited(CandidateOverflow, o, "subjectKind", ujson.Str("WORK")).isLeft)
    assert(edited(CandidateOverflow, o, "subjectId", ujson.Str(workD.subjectId)).isLeft)
    // at or below the cap is no overflow
    Vector(4L, 3L, 0L).foreach { n =>
      assert(
        CandidateOverflow
          .of(
            mD.subjectId,
            mD.source,
            n,
            4,
            BlockingPolicy.Version,
            CandidateFeatures.Version,
            producer,
            runId
          )
          .isLeft,
        s"distinctCandidates $n with cap 4"
      )
    }
    // a mention ID is not bound to a source without its work: the producer binds it (residual)
    assert(
      CandidateOverflow
        .of(
          workD.subjectId,
          workD.source,
          5L,
          4,
          BlockingPolicy.Version,
          CandidateFeatures.Version,
          producer,
          runId
        )
        .isLeft
    )
  }

  // ---- vocabulary (12:178-181, CF s8) -------------------------------------------------------------

  test(
    "vocabulary: no family, tag, feature, status, outcome, disposition, kind or label is banned"
  ) {
    val banned = Vector(
      "score",
      "confidence",
      "probability",
      "decision",
      "accept",
      "reject",
      "threshold",
      "same",
      "identity",
      "resolved",
      "link"
    )
    val names =
      CandidateFeatures.mentionCatalog.map(_.name) ++ CandidateFeatures.workCatalog.map(_.name) ++
        BlockingFamily.values.map(_.wire) ++
        BlockingFamily.values.flatMap(f =>
          BlockingPolicy.levels(f).flatMap(BlockingFamily.tag(f, _))
        ) ++
        FeatureStatus.values.map(_.wire) ++ NoBlockOutcome.values.map(_.wire) ++
        BlockDisposition.values.map(_.wire) ++ FeatureKind.values.map(_.wire) ++
        Vector(BlockingPolicy.Version, CandidateFeatures.Version)
    assertResult(22)(CandidateFeatures.mentionCatalog.size)
    assertResult(18)(CandidateFeatures.workCatalog.size)
    assertResult(14)(
      BlockingFamily.values
        .flatMap(f => BlockingPolicy.levels(f).flatMap(BlockingFamily.tag(f, _)))
        .size
    )
    val hits = for {
      n <- names
      b <- banned
      if n.toLowerCase.contains(b)
    } yield s"$n contains $b"
    assert(hits.isEmpty, hits.mkString("\n"))
    // Work order 5A-TE-2. The label allowlists stay exact: until 5A-DOM-1 they were the v1 labels
    // alone; blocking-key-v2 s16 D3 and candidate-features-v2 s10 add exactly the v2 labels, so
    // any other label (a -v3, a mixed pair) is still outside them.
    assertResult(Vector("blocking-key-v1", "blocking-key-v2"))(BlockingPolicy.supported)
    assertResult(Vector("candidate-features-v1", "candidate-features-v2"))(
      CandidateFeatures.supported
    )
    assertResult(
      Vector(
        "blocking-key-v1" -> "candidate-features-v1",
        "blocking-key-v2" -> "candidate-features-v2"
      )
    )(CandidateFeatures.labelPairs)
    for {
      b <- Vector("blocking-key-v1", "blocking-key-v2", "blocking-key-v3")
      f <- Vector("candidate-features-v1", "candidate-features-v2", "candidate-features-v3")
    } assertResult(
      (b, f) == ("blocking-key-v1", "candidate-features-v1") ||
        (b, f) == ("blocking-key-v2", "candidate-features-v2"),
      s"($b, $f)"
    )(CandidateFeatures.isLabelPair(b, f))
    assert(!BlockingPolicy.supported.contains("blocking-key-v3"))
    assert(!CandidateFeatures.supported.contains("candidate-features-v3"))
    assertResult(None)(BlockingFamily.forLabel("blocking-key-v3"))
    assertResult(None)(CandidateFeatures.catalog("candidate-features-v3", SourceSubjectKind.Work))
    // The same vocabulary rule over the full v2 catalog (candidate-features-v2 s8): 22 MENTION
    // names, 21 WORK names, 9 families and 18 tags, plus the new literals and labels.
    val v2Families = rightOpt(BlockingFamily.forLabel(BlockingPolicy.VersionV2))
    val v2Tags = v2Families.flatMap(f => BlockingPolicy.levels(f).flatMap(BlockingFamily.tag(f, _)))
    val v2Names =
      CandidateFeatures.mentionCatalogV2.map(_.name) ++
        CandidateFeatures.workCatalogV2.map(_.name) ++ v2Families.map(_.wire) ++ v2Tags ++
        Vector(
          IdentifierNamespace.OpenAlexInstitution.wire,
          BlockingPolicy.VersionV2,
          CandidateFeatures.VersionV2,
          CandidateSideV2.schemaVersion
        )
    assertResult(22)(CandidateFeatures.mentionCatalogV2.size)
    assertResult(21)(CandidateFeatures.workCatalogV2.size)
    assertResult(Vector("R1", "RX", "RW", "RA", "W1", "W2", "W3", "WX", "WV"))(
      v2Families.map(_.wire)
    )
    assertResult(18)(v2Tags.size)
    assertResult(18)(v2Tags.distinct.size)
    val v2Hits = for {
      n <- v2Names
      b <- banned
      if n.toLowerCase.contains(b)
    } yield s"$n contains $b"
    assert(v2Hits.isEmpty, v2Hits.mkString("\n"))
  }

  private def rightOpt[A](o: Option[A]): A = o.getOrElse(fail("expected Some, got None"))
}
