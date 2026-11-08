package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures}

import Fixtures._
import CandidateSamples._
import scholarchain.domain.WireValue._

/** The C1 candidate contracts: the frozen golden files (written by the retained independent
  * generator `modules/core/tools/gen_candidate_goldens.py`), strict decoding, the validation rules
  * of every record, the cbk1 and mc1 vectors, and the vocabulary rule. Candidate generation only;
  * not identity, not a match.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class MatchCandidateSpec extends AnyFunSuite {

  // ---- golden files: byte equality, round trip, frozen fields, strict decoding ---------------------

  private def goldenChecks[T](
      codec: WireCodec[T],
      file: String,
      sample: => T,
      fields: Vector[String],
      nullable: Set[String] = Set.empty
  ): Unit = {
    test(file + ": the golden text equals the sample written by core, byte for byte") {
      assertResult(goldenText(file))(codec.write(sample))
    }
    test(file + ": the golden text decodes to the sample, and write is stable") {
      assertResult(Right(sample))(codec.read(goldenText(file)))
      assertResult(goldenText(file))(codec.write(ok(codec.read(goldenText(file)))))
    }
    test(file + ": the wire field names and their order are frozen") {
      assertResult(fields)(goldenObject(file).fields.map(_._1))
      assert(goldenText(file).startsWith("{\"schemaVersion\":\"" + codec.schemaVersion + "\""))
    }
    test(file + ": an unknown key, every missing key and a repeated key are rejected") {
      val unknown = codec.decode(adding(goldenObject(file), "decision", WString("x")))
      assert(unknown.errs.exists(e => e.path == "decision" && e.message == "unknown key"))
      fields.filterNot(_ == "schemaVersion").foreach { key =>
        val result = codec.decode(without(goldenObject(file), key))
        assert(result.errs.exists(e => e.path == key && e.message.contains("missing")), key)
      }
      val text = goldenText(file)
      assert(
        codec
          .read(text.replace("{\"schemaVersion\"", "{\"" + fields(1) + "\":null,\"schemaVersion\""))
          .isLeft
      )
    }
    test(file + ": the schema version is checked first and exactly") {
      Vector(codec.schemaVersion.replace("-v1", "-v2"), "match-decision-v1", "").foreach { v =>
        val doc = adding(replacing(goldenObject(file), "schemaVersion", WString(v)), "x", WNull)
        val errors = codec.decode(doc).errs
        assertResult(1)(errors.size)
        assertResult("schemaVersion")(errors.head.path)
      }
      assert(codec.decode(without(goldenObject(file), "schemaVersion")).isLeft)
      assertResult(Vector(codec.schemaVersion))(codec.supportedSchemaVersions)
    }
    test(file + ": non-objects, truncated text and nulls are failures, never exceptions") {
      val text = goldenText(file)
      assert(codec.read("[]").isLeft)
      assert(codec.read("null").isLeft)
      (0 until text.length).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
      fields.filterNot(k => k == "schemaVersion" || nullable.contains(k)).foreach { key =>
        val o = goldenObject(file)
        field(o, key) match {
          case WNull => ()
          case _     => assert(codec.decode(replacing(o, key, WNull)).isLeft, key)
        }
      }
    }
  }

  private val sideFields = Vector(
    "schemaVersion",
    "subjectKind",
    "subjectId",
    "normalizedName",
    "position",
    "normalizedTitle",
    "year",
    "authorNames",
    "identifiers",
    "conflictIds",
    "blockingPolicyVersion",
    "featureSetVersion",
    "provenance"
  )
  private val blockFields = Vector(
    "schemaVersion",
    "blockId",
    "blockingPolicyVersion",
    "subjectKind",
    "family",
    "level",
    "rootBlockId",
    "keyText",
    "memberCount",
    "sourceCounts",
    "maxBlockSize",
    "oversize",
    "disposition",
    "exactGroupId",
    "memberDigest",
    "members",
    "provenance"
  )
  private val coverageFields = Vector(
    "schemaVersion",
    "subjectKind",
    "subjectId",
    "family",
    "level",
    "outcome",
    "blockId",
    "keyCount",
    "blockingPolicyVersion",
    "provenance"
  )
  private val candidateFields = Vector(
    "schemaVersion",
    "candidateId",
    "subjectKind",
    "leftId",
    "rightId",
    "left",
    "right",
    "blockCount",
    "blockDigest",
    "blockIds",
    "exactGroupIds",
    "exactConflictIds",
    "features",
    "blockingPolicyVersion",
    "featureSetVersion",
    "provenance"
  )
  private val linkFields =
    Vector("schemaVersion", "candidateId", "blockId", "family", "level", "provenance")
  private val overflowFields = Vector(
    "schemaVersion",
    "subjectKind",
    "subjectId",
    "source",
    "distinctCandidates",
    "cap",
    "withheldPairs",
    "blockingPolicyVersion",
    "featureSetVersion",
    "provenance"
  )

  goldenChecks(CandidateSide, "candidate-side-mention-dblp", mentionLeft, sideFields, Set("year"))
  goldenChecks(
    CandidateSide,
    "candidate-side-mention-openalex",
    mentionRight,
    sideFields,
    Set("year")
  )
  goldenChecks(CandidateSide, "candidate-side-work-dblp", workLeft, sideFields, Set("year"))
  goldenChecks(CandidateSide, "candidate-side-work-openalex", workRight, sideFields, Set("year"))
  goldenChecks(CandidateBlock, "candidate-block", blockWx, blockFields, Set("exactGroupId"))
  goldenChecks(CandidateBlock, "candidate-block-oversize", blockW1, blockFields)
  goldenChecks(CandidateBlock, "candidate-block-level", blockW1y, blockFields)
  goldenChecks(CandidateCoverage, "candidate-coverage", coverage, coverageFields)
  goldenChecks(CandidateCoverage, "candidate-coverage-no-block", coverageNoBlock, coverageFields)
  goldenChecks(MatchCandidate, "match-candidate", mentionCandidate, candidateFields)
  goldenChecks(MatchCandidate, "match-candidate-pointer", workCandidate, candidateFields)
  goldenChecks(CandidateBlockLink, "candidate-block-link", link, linkFields)
  goldenChecks(CandidateOverflow, "candidate-overflow", overflow, overflowFields)

  private def errors[T](codec: WireCodec[T], file: String)(change: WObject => WObject) =
    codec.decode(change(goldenObject(file))).errs

  private def has(es: Vector[ValidationError], path: String): Boolean = es.exists(_.path == path)

  private def num(n: Long): WireValue = WNumber(n.toString)

  // ---- registry and IDs ---------------------------------------------------------------------------

  test("the registry: five published records, one internal codec, no existing registry touched") {
    assertResult(
      Vector(
        "candidate-block-v1",
        "candidate-coverage-v1",
        "match-candidate-v1",
        "candidate-block-link-v1",
        "candidate-overflow-v1"
      )
    )(CandidateContracts.schemaVersions)
    assertResult(Vector("candidate-side-v1"))(CandidateContracts.internalSchemaVersions)
    val existing = ExactIdentifierContracts.schemaVersions
    (CandidateContracts.schemaVersions ++ CandidateContracts.internalSchemaVersions).foreach { v =>
      assert(!existing.contains(v), v)
    }
  }

  private case class Vec(
      name: String,
      tag: String,
      fields: Vector[String],
      preimageHex: String,
      id: String
  )

  private val idVectors: Vector[Vec] = {
    val root = parse(resource("domain/candidate-id-vectors.synthetic.json")).asInstanceOf[WObject]
    assertResult(WBool(true))(field(root, "synthetic"))
    field(root, "vectors").asInstanceOf[WArray].items.map { item =>
      val o = item.asInstanceOf[WObject]
      def s(k: String) = field(o, k).asInstanceOf[WString].value
      Vec(
        s("name"),
        s("tag"),
        field(o, "fields").asInstanceOf[WArray].items.map(_.asInstanceOf[WString].value),
        s("preimageHex"),
        s("id")
      )
    }
  }

  test("the ID vectors match the framing, hash and ID or digest of IdHash") {
    assert(idVectors.size > 50)
    assertResult(idVectors.size)(idVectors.map(_.name).distinct.size)
    idVectors.foreach { v =>
      val pre = IdHash.preimage(v.tag, "v1", v.fields)
      assertResult(v.preimageHex, v.name)(IdHash.hex(pre))
      if (v.id.startsWith("sha256:"))
        assertResult(v.id, v.name)("sha256:" + IdHash.hex(IdHash.sha256(pre)))
      else assertResult(v.id, v.name)(IdHash.id(v.id.takeWhile(_ != ':'), v.tag, "v1", v.fields))
    }
  }

  test(
    "cbk1 and mc1: the typed constructors reproduce the vectors, and the framing is documented"
  ) {
    def vec(prefix: String) = idVectors.filter(_.name.startsWith(prefix))
    val blocks = idVectors.filter(_.tag == "scholarchain.candidate-block")
    assert(blocks.size >= 6)
    blocks.foreach { v =>
      assertResult("scholarchain.candidate-block")(v.tag)
      assertResult(5, v.name)(v.fields.size)
      assertResult(v.id, v.name)(
        ok(
          StableIds.candidateBlockId(
            v.fields(0),
            SourceSubjectKind.fromWire(v.fields(1)).get,
            BlockingFamily.fromWire(v.fields(2)).get,
            v.fields(3).toInt,
            v.fields(4)
          )
        ).value
      )
    }
    val candidates = vec("candidate-mention") ++ vec("candidate-work")
    assertResult(2)(candidates.size)
    assertResult(Set(mentionCandidate.candidateId.value, workCandidate.candidateId.value))(
      candidates.map(_.id).toSet
    )
    assertResult(
      "28:scholarchain.candidate-block,2:v1,15:blocking-key-v1,4:WORK,2:WX,1:0,15:WX|doi|10.1/abc,"
    )(
      new String(
        IdHash.preimage(
          "scholarchain.candidate-block",
          "v1",
          Vector("blocking-key-v1", "WORK", "WX", "0", "WX|doi|10.1/abc")
        ),
        "UTF-8"
      )
    )
    assertResult(blockWx.blockId.value)(
      idVectors
        .find(v =>
          v.fields.lastOption.contains("WX|doi|10.1/abc") && v.tag == "scholarchain.candidate-block"
        )
        .get
        .id
    )
  }

  test("the ID functions validate their inputs and never hash a malformed one") {
    val ok1 =
      StableIds.candidateBlockId(blocking, SourceSubjectKind.Work, BlockingFamily.W1, 0, "W1|x")
    assert(ok1.isRight)
    assert(
      StableIds
        .candidateBlockId(blocking, SourceSubjectKind.Mention, BlockingFamily.W1, 0, "W1|x")
        .isLeft
    )
    assert(
      StableIds
        .candidateBlockId(blocking, SourceSubjectKind.Work, BlockingFamily.W1, 3, "W1|x")
        .isLeft
    )
    assert(
      StableIds.candidateBlockId(blocking, SourceSubjectKind.Work, BlockingFamily.W1, 0, "").isLeft
    )
    assert(
      StableIds
        .candidateBlockId("not a label", SourceSubjectKind.Work, BlockingFamily.W1, 0, "W1|x")
        .isLeft
    )
    assert(
      StableIds
        .candidateBlockId(
          blocking,
          SourceSubjectKind.Work,
          BlockingFamily.W1,
          0,
          "W1|" + new String(Array(0xd800.toChar))
        )
        .isLeft
    )
    val l = mentionLeft
    val r = mentionRight
    assert(
      StableIds
        .matchCandidateId(
          SourceSubjectKind.Mention,
          l.subjectId,
          r.subjectId,
          l.source,
          r.source,
          blocking,
          features
        )
        .isRight
    )
    assert(
      StableIds
        .matchCandidateId(
          SourceSubjectKind.Mention,
          r.subjectId,
          l.subjectId,
          r.source,
          l.source,
          blocking,
          features
        )
        .isLeft
    )
    assert(
      StableIds
        .matchCandidateId(
          SourceSubjectKind.Mention,
          l.subjectId,
          l.subjectId,
          l.source,
          l.source,
          blocking,
          features
        )
        .isLeft
    )
    assert(
      StableIds
        .matchCandidateId(
          SourceSubjectKind.Work,
          l.subjectId,
          r.subjectId,
          l.source,
          r.source,
          blocking,
          features
        )
        .isLeft
    )
    assert(
      StableIds
        .matchCandidateId(
          SourceSubjectKind.Topic,
          l.subjectId,
          r.subjectId,
          l.source,
          r.source,
          blocking,
          features
        )
        .isLeft
    )
    assertResult("candidateBlockId must be cbk1:<32 lowercase hex>")(
      CandidateBlockId.parse("cbk1:xyz").errs.head.message
    )
    assert(MatchCandidateId.parse("mc1:" + ("0" * 32)).isRight)
    // Not reserved (risk R-8): existing grammars are unchanged.
    assert(
      !IdGrammar.ReservedPrefixes.contains("cbk1") && !IdGrammar.ReservedPrefixes.contains("mc1")
    )
  }

  test("an ID ignores the run, the bounds, the members and the features") {
    val other = ok(RunId.format(bytes("ffeeddccbbaa99887766554433221100")))
    val again = ok(
      MatchCandidate.fromSides(
        mentionLeft,
        mentionRight,
        Vector(blockR1.blockId),
        0,
        "other.producer",
        other
      )
    )
    assertResult(mentionCandidate.candidateId)(again.candidateId)
    // Another maxBlockSize, run and member set: the same key gives the same block ID.
    val bigger = ok(
      CandidateBlock.fromMembers(
        blocking,
        BlockingFamily.WX,
        0,
        "WX|doi|10.1/abc",
        Vector(ok(CandidateBlockMember.create(workLeft.subjectId, workLeft.source))),
        9,
        None,
        "other.producer",
        other
      )
    )
    assertResult(blockWx.blockId)(bigger.blockId)
    assert(bigger.memberDigest != blockWx.memberDigest)
  }

  // ---- candidate-block-v1 -----------------------------------------------------------------------------

  test("block: the disposition table is a function of the fields") {
    assertResult(BlockDisposition.Expanded)(blockWx.disposition)
    assertResult(BlockDisposition.OversizeRekeyed)(blockW1.disposition)
    assertResult(BlockDisposition.Singleton)(blockW1y.disposition)
    assertResult(BlockDisposition.OversizeUnexpanded)(
      BlockDisposition.of(BlockingFamily.W1, 2, 3L, 2)
    )
    assertResult(BlockDisposition.OversizeUnexpanded)(
      BlockDisposition.of(BlockingFamily.RX, 0, 3L, 2)
    )
    assertResult(BlockDisposition.Expanded)(BlockDisposition.of(BlockingFamily.RX, 0, 2L, 2))
    assertResult(BlockDisposition.OversizeRekeyed)(BlockDisposition.of(BlockingFamily.W3, 0, 3L, 2))
    assertResult(BlockDisposition.OversizeUnexpanded)(
      BlockDisposition.of(BlockingFamily.W3, 1, 3L, 2)
    )
    val es = errors(CandidateBlock, "candidate-block")(o =>
      replacing(o, "disposition", WString("SINGLETON"))
    )
    assert(has(es, "disposition"))
    val es2 = errors(CandidateBlock, "candidate-block")(o => replacing(o, "oversize", WBool(true)))
    assert(has(es2, "oversize"))
  }

  test("block: inline members are complete, ascending, bound, counted and digested") {
    val swapped = errors(CandidateBlock, "candidate-block") { o =>
      val ms = field(o, "members").asInstanceOf[WArray].items
      replacing(o, "members", WArray(ms.reverse))
    }
    assert(has(swapped, "members"))
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "memberDigest", WString("sha256:" + ("0" * 64)))
        ),
        "memberDigest"
      )
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o => replacing(o, "memberCount", num(3))),
        "oversize"
      )
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block") { o =>
          replacing(
            o,
            "sourceCounts",
            WArray(Vector(WObject(Vector("sourceType" -> WString("DBLP"), "count" -> num(2)))))
          )
        },
        "sourceCounts"
      )
    )
    val wrongSubject = errors(CandidateBlock, "candidate-block") { o =>
      val ms = field(o, "members").asInstanceOf[WArray].items
      val first = ms.head.asInstanceOf[WObject]
      replacing(
        o,
        "members",
        WArray(replacing(first, "subjectId", WString("dblp:conf/synthetic/Other")) +: ms.tail)
      )
    }
    assert(has(wrongSubject, "members[0].subjectId") || has(wrongSubject, "members"))
  }

  test("block: an oversize block lists no member and points at its coverage lines") {
    assert(blockW1.oversize && blockW1.members.isEmpty)
    assertResult(Some("coverage-by-block:" + blockW1.blockId.value))(
      blockW1.provenance.sourcesPointer
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block-oversize") { o =>
          ExactSamples.withProvenance(
            o,
            "sourcesPointer",
            WString("coverage-by-block:" + blockWx.blockId.value)
          )
        },
        "provenance.sourcesPointer"
      )
    )
    // The record never lists a truncated member set.
    val listed = errors(CandidateBlock, "candidate-block-oversize") { o =>
      replacing(o, "members", field(goldenObject("candidate-block"), "members"))
    }
    assert(has(listed, "members"))
    assert(
      CandidateBlock
        .oversize(
          blocking,
          BlockingFamily.W1,
          0,
          "W1|x",
          1L,
          Vector(),
          blockW1.memberDigest,
          1,
          None,
          producer,
          sampleRun
        )
        .isLeft
    )
  }

  test("block: the oversize digest is recomputed from its coverage lines") {
    val lines = resource("domain/candidate-coverage-oversize-lines.synthetic.jsonl")
      .split("\n")
      .toVector
      .filter(_.nonEmpty)
    val coverage = lines.map(l => ok(CandidateCoverage.read(l)))
    assertResult(blockW1.memberCount)(coverage.size.toLong)
    coverage.foreach { c =>
      assertResult(Some(blockW1.blockId))(c.blockId)
      assertResult(blockW1.disposition)(c.outcome)
      assertResult((blockW1.family, blockW1.level))((c.family, c.level))
    }
    val builder = CandidateDigest.blockMembersBuilder()
    UnsignedUtf8.sorted(coverage.map(_.subjectId)).foreach(id => ok(builder.add(id)))
    assertResult(blockW1.memberDigest)(builder.result)
    assertResult(blockW1.memberCount)(builder.count)
    assertResult(Right(blockW1.memberDigest))(
      CandidateDigest.blockMembers(coverage.map(_.subjectId))
    )
    // The builder refuses an ID out of order and anything after the result.
    val b2 = CandidateDigest.blockMembersBuilder()
    ok(b2.add("b"))
    assert(b2.add("a").isLeft)
    assert(b2.add("b").isLeft)
    b2.result
    assert(b2.add("c").isLeft)
  }

  test(
    "block: rootBlockId is present exactly at level >= 1 and is recomputed through rootKeyText"
  ) {
    assertResult(None)(blockWx.rootBlockId)
    assertResult(Some(blockW1.blockId))(blockW1y.rootBlockId)
    assertResult(Right("W1|" + titleA))(
      BlockingPolicy.rootKeyText(BlockingFamily.W1, 1, blockW1y.keyText)
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block-level")(o =>
          replacing(o, "rootBlockId", WString(blockWx.blockId.value))
        ),
        "rootBlockId"
      )
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block-level")(o => replacing(o, "rootBlockId", WNull)),
        "rootBlockId"
      )
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "rootBlockId", WString(blockW1.blockId.value))
        ),
        "rootBlockId"
      )
    )
  }

  test(
    "block: the key text has the layout of its level; the ID is recomputed; groups only for RX, RW, WX"
  ) {
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "keyText", WString("WX|DOI|10.1/abc"))
        ),
        "keyText"
      )
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "blockId", WString(blockW1.blockId.value))
        ),
        "blockId"
      )
    )
    val grouped = errors(CandidateBlock, "candidate-block-oversize")(o =>
      replacing(o, "exactGroupId", WString(doiGroup.value))
    )
    assert(has(grouped, "exactGroupId"))
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "subjectKind", WString("MENTION"))
        ),
        "subjectKind"
      )
    )
    assert(
      has(errors(CandidateBlock, "candidate-block")(o => replacing(o, "level", num(1))), "level")
    )
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          replacing(o, "blockingPolicyVersion", WString("blocking-key-v3"))
        ),
        "blockingPolicyVersion"
      )
    )
    // 5A-DOM-1: blocking-key-v2 is a supported label, so relabelling a v1 block is not rejected by
    // the allowlist. Relabelling only blockingPolicyVersion is rejected by the provenance label;
    // the cbk1 recompute runs only after every earlier rule passes, so it is not reached here.
    val relabelled = errors(CandidateBlock, "candidate-block")(o =>
      replacing(o, "blockingPolicyVersion", WString("blocking-key-v2"))
    )
    assert(has(relabelled, "provenance.policyVersion"))
    // Relabelling both blockingPolicyVersion and provenance.policyVersion passes every other rule
    // (a level-0 WX block, no rootBlockId) and is rejected only by the recomputed cbk1, whose
    // preimage holds the label.
    val relabelledBoth = errors(CandidateBlock, "candidate-block")(o =>
      ExactSamples.withProvenance(
        replacing(o, "blockingPolicyVersion", WString("blocking-key-v2")),
        "policyVersion",
        WString("blocking-key-v2")
      )
    )
    assertResult(Vector("blockId"))(relabelledBoth.map(_.path))
    assert(relabelledBoth.head.message.startsWith("does not match cbk1:"))
    assert(
      has(
        errors(CandidateBlock, "candidate-block")(o =>
          ExactSamples.withProvenance(o, "modelVersion", WString("m-v1"))
        ),
        "provenance.modelVersion"
      )
    )
  }

  // ---- candidate-coverage-v1 ----------------------------------------------------------------------------

  test("coverage: membership lines need a block and no keyCount; no-block lines the reverse") {
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o => replacing(o, "keyCount", num(1))),
        "keyCount"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o => replacing(o, "blockId", WNull)),
        "blockId"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage-no-block")(o =>
          replacing(o, "blockId", WString(blockR1.blockId.value))
        ),
        "blockId"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage-no-block")(o =>
          replacing(o, "keyCount", WNull)
        ),
        "keyCount"
      )
    )
  }

  test("coverage: where each no-block outcome may occur, and its keyCount") {
    def line(f: BlockingFamily, level: Int, outcome: NoBlockOutcome, k: Long) =
      CandidateCoverage.noBlock(
        SourceSubjectKind.Mention,
        mentionRight.subjectId,
        mentionRight.source,
        f,
        level,
        outcome,
        k,
        blocking,
        producer,
        sampleRun
      )
    def wline(f: BlockingFamily, level: Int, outcome: NoBlockOutcome, k: Long) =
      CandidateCoverage.noBlock(
        SourceSubjectKind.Work,
        workRight.subjectId,
        workRight.source,
        f,
        level,
        outcome,
        k,
        blocking,
        producer,
        sampleRun
      )
    assert(line(BlockingFamily.R1, 0, NoBlockOutcome.NoKey, 0L).isRight)
    assert(line(BlockingFamily.R1, 1, NoBlockOutcome.NoKey, 0L).isLeft)
    assert(line(BlockingFamily.R1, 0, NoBlockOutcome.NoKey, 1L).isLeft)
    assert(line(BlockingFamily.R1, 2, NoBlockOutcome.NoFallbackKey, 0L).isRight)
    assert(line(BlockingFamily.R1, 1, NoBlockOutcome.NoFallbackKey, 0L).isLeft)
    assert(wline(BlockingFamily.W3, 1, NoBlockOutcome.NoFallbackKey, 0L).isRight)
    assert(wline(BlockingFamily.W1, 1, NoBlockOutcome.NoFallbackKey, 0L).isLeft)
    assert(line(BlockingFamily.R1, 2, NoBlockOutcome.ContextKeyOverflow, 2L).isRight)
    assert(line(BlockingFamily.R1, 2, NoBlockOutcome.ContextKeyOverflow, 1L).isLeft)
    assert(line(BlockingFamily.RX, 0, NoBlockOutcome.ContextKeyOverflow, 2L).isLeft)
    assert(line(BlockingFamily.RX, 0, NoBlockOutcome.TooManyKeys, 2L).isRight)
    assert(line(BlockingFamily.R1, 0, NoBlockOutcome.TooManyKeys, 2L).isLeft)
    assert(line(BlockingFamily.RX, 0, NoBlockOutcome.TooManyKeys, 1L).isLeft)
    assert(wline(BlockingFamily.W1, 2, NoBlockOutcome.KeyTooLong, 1L).isRight)
    assert(wline(BlockingFamily.W1, 2, NoBlockOutcome.KeyTooLong, 0L).isLeft)
    assert(line(BlockingFamily.W1, 0, NoBlockOutcome.NoKey, 0L).isLeft)
  }

  test("coverage: OVERSIZE_REKEYED below the last level and OVERSIZE_UNEXPANDED at it") {
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o =>
          replacing(o, "outcome", WString("OVERSIZE_UNEXPANDED"))
        ),
        "outcome"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o =>
          replacing(replacing(o, "level", num(2)), "outcome", WString("OVERSIZE_REKEYED"))
        ),
        "outcome"
      )
    )
  }

  test(
    "coverage: the subject is bound to its single source; provenance carries the blocking label"
  ) {
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o =>
          replacing(o, "subjectId", WString(workRight.subjectId))
        ),
        "subjectId"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o =>
          ExactSamples.withProvenance(o, "policyVersion", WString("other-v1"))
        ),
        "provenance.policyVersion"
      )
    )
    assert(
      has(
        errors(CandidateCoverage, "candidate-coverage")(o =>
          ExactSamples.withProvenance(o, "sources", WArray(Vector()))
        ),
        "provenance.sources"
      )
    )
  }

  // ---- match-candidate-v1 -----------------------------------------------------------------------------

  test("candidate: fromSides in either order gives one candidate; the features are the catalog") {
    val reversed = ok(
      MatchCandidate.fromSides(
        mentionLeft,
        mentionRight,
        Vector(blockR1.blockId, blockRw.blockId, blockR1.blockId),
        32,
        producer,
        sampleRun
      )
    )
    assertResult(mentionCandidate)(reversed)
    assertResult(mentionLeft.subjectId)(mentionCandidate.leftId)
    assertResult(Vector(doiGroup))(mentionCandidate.exactGroupIds)
    assertResult(CandidateFeatures.mentionCatalog.map(_.name))(
      mentionCandidate.features.map(_.name)
    )
    assertResult(Right(mentionCandidate.features))(
      CandidateFeatures.compute(mentionLeft, mentionRight)
    )
    assert(
      MatchCandidate
        .fromSides(mentionLeft, mentionLeft, Vector(blockR1.blockId), 32, producer, sampleRun)
        .isLeft
    )
  }

  test("candidate: the ID is recomputed; a tampered ID, pair order or side is rejected") {
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "candidateId", WString(workCandidate.candidateId.value))
        ),
        "candidateId"
      )
    )
    val swapped = errors(MatchCandidate, "match-candidate") { o =>
      replacing(replacing(o, "leftId", field(o, "rightId")), "rightId", field(o, "leftId"))
    }
    assert(has(swapped, "rightId"))
    val self =
      errors(MatchCandidate, "match-candidate")(o => replacing(o, "rightId", field(o, "leftId")))
    assert(has(self, "rightId"))
    val unbound = errors(MatchCandidate, "match-candidate-pointer")(o =>
      replacing(o, "leftId", WString("dblp:conf/synthetic/Other"))
    )
    assert(has(unbound, "leftId"))
  }

  test("candidate: P1, one DBLP and one OpenAlex side, and provenance of exactly {left, right}") {
    val sameSource =
      errors(MatchCandidate, "match-candidate")(o => replacing(o, "right", field(o, "left")))
    assert(has(sameSource, "right.sourceType"))
    val crossref = errors(MatchCandidate, "match-candidate") { o =>
      replacing(
        o,
        "right",
        replacing(field(o, "right").asInstanceOf[WObject], "sourceType", WString("CROSSREF"))
      )
    }
    assert(has(crossref, "right.sourceType"))
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          ExactSamples.withProvenance(o, "sources", WArray(Vector(field(o, "left"))))
        ),
        "provenance.sources"
      )
    )
  }

  test("candidate: inline and pointer forms, and the form rule as a parameter of validation") {
    assert(!mentionCandidate.isPointerForm)
    assert(workCandidate.isPointerForm)
    assertResult(Some("blocks-by-candidate:" + workCandidate.candidateId.value))(
      workCandidate.provenance.sourcesPointer
    )
    assertResult(Vector.empty[ValidationError])(MatchCandidate.formProblems(mentionCandidate, 32))
    assertResult(Vector.empty[ValidationError])(MatchCandidate.formProblems(mentionCandidate, 2))
    assert(MatchCandidate.formProblems(mentionCandidate, 1).nonEmpty)
    assertResult(Vector.empty[ValidationError])(MatchCandidate.formProblems(workCandidate, 1))
    assert(MatchCandidate.formProblems(workCandidate, 2).nonEmpty)
    assert(
      has(
        errors(MatchCandidate, "match-candidate-pointer")(o =>
          ExactSamples.withProvenance(o, "sourcesPointer", WNull)
        ),
        "provenance.sourcesPointer"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "blockDigest", WString("sha256:" + ("0" * 64)))
        ),
        "blockDigest"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o => replacing(o, "blockCount", num(3))),
        "blockIds"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "blockIds", WArray(field(o, "blockIds").asInstanceOf[WArray].items.reverse))
        ),
        "blockIds"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate-pointer")(o => replacing(o, "blockCount", num(0))),
        "blockCount"
      )
    )
    // The pointer digest still binds the full block set.
    assertResult(Right(workCandidate.blockDigest))(
      CandidateDigest.candidateBlocks(Vector(blockW2.blockId, blockWx.blockId))
    )
  }

  test(
    "candidate: exactGroupIds and exactConflictIds are inline, ascending and unbounded by maxInlineBlockIds"
  ) {
    assertResult(Vector(doiGroup))(workCandidate.exactGroupIds)
    val g = (1 to 40).map(i => ok(ExactGroupId.parse("eig1:%032x".format(i)))).toVector
    val es = errors(MatchCandidate, "match-candidate-pointer")(o =>
      replacing(o, "exactGroupIds", WArray(g.reverse.map(x => WString(x.value))))
    )
    assert(has(es, "exactGroupIds"))
    val many = MatchCandidate.decode(
      replacing(
        goldenObject("match-candidate-pointer"),
        "exactGroupIds",
        WArray(g.map(x => WString(x.value)))
      )
    )
    assert(many.isRight, many)
  }

  private def featureAt(o: WObject, i: Int): WObject =
    field(o, "features").asInstanceOf[WArray].items(i).asInstanceOf[WObject]

  private def withFeature(o: WObject, i: Int, f: WObject): WObject = {
    val fs = field(o, "features").asInstanceOf[WArray].items
    replacing(o, "features", WArray(fs.updated(i, f)))
  }

  test("candidate: allowed statuses, value presence, kinds and the closed catalog in order") {
    // affiliation.institutionInter allows NOT_APPLICABLE only.
    val present = errors(MatchCandidate, "match-candidate") { o =>
      withFeature(
        o,
        0,
        replacing(replacing(featureAt(o, 0), "status", WString("PRESENT")), "value", num(0))
      )
    }
    assert(has(present, "features[0].status"))
    // coauthor.keyInter does not allow NOT_APPLICABLE.
    val na = errors(MatchCandidate, "match-candidate") { o =>
      withFeature(
        o,
        1,
        replacing(replacing(featureAt(o, 1), "status", WString("NOT_APPLICABLE")), "value", WNull)
      )
    }
    assert(has(na, "features[1].status"))
    // A FLAG is 0 or 1 (name.familyEqual is index 8).
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          withFeature(o, 8, replacing(featureAt(o, 8), "value", num(2)))
        ),
        "features[8].value"
      )
    )
    // A value is present exactly when the status is PRESENT.
    assert(
      errors(MatchCandidate, "match-candidate")(o =>
        withFeature(o, 5, replacing(featureAt(o, 5), "value", num(1)))
      ).nonEmpty
    )
    assert(
      errors(MatchCandidate, "match-candidate")(o =>
        withFeature(o, 1, replacing(featureAt(o, 1), "value", WNull))
      ).nonEmpty
    )
    // The closed catalog: a missing entry, a reordering and an extra entry are rejected.
    val fs = field(goldenObject("match-candidate"), "features").asInstanceOf[WArray].items
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o => replacing(o, "features", WArray(fs.tail))),
        "features"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "features", WArray(fs.reverse))
        ),
        "features"
      )
    )
    val extra = WObject(
      Vector("name" -> WString("name.score"), "status" -> WString("PRESENT"), "value" -> num(1))
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "features", WArray(fs :+ extra))
        ),
        "features"
      )
    )
    // A WORK candidate cannot carry the MENTION catalog.
    assert(
      has(
        errors(MatchCandidate, "match-candidate-pointer")(o =>
          replacing(o, "features", WArray(fs))
        ),
        "features"
      )
    )
    assert(
      has(
        errors(MatchCandidate, "match-candidate")(o =>
          replacing(o, "featureSetVersion", WString("candidate-features-v2"))
        ),
        "featureSetVersion"
      )
    )
  }

  // ---- candidate-block-link-v1 and candidate-overflow-v1 ------------------------------------------------

  test("link: the candidate's two sources, one DBLP and one OpenAlex, and a level of its family") {
    assert(
      has(
        errors(CandidateBlockLink, "candidate-block-link")(o => replacing(o, "level", num(1))),
        "level"
      )
    )
    assert(
      has(
        errors(CandidateBlockLink, "candidate-block-link") { o =>
          val p = field(o, "provenance").asInstanceOf[WObject]
          val s = field(p, "sources").asInstanceOf[WArray].items
          ExactSamples.withProvenance(o, "sources", WArray(Vector(s.head)))
        },
        "provenance.sources"
      )
    )
    assert(
      has(
        errors(CandidateBlockLink, "candidate-block-link")(o =>
          ExactSamples.withProvenance(o, "policyVersion", WString("blocking-key-v9"))
        ),
        "provenance.policyVersion"
      )
    )
  }

  test("overflow: a MENTION above the cap, every candidate withheld, bound to its source") {
    assertResult(overflow.distinctCandidates)(overflow.withheldPairs)
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o => replacing(o, "cap", num(2))),
        "distinctCandidates"
      )
    )
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o => replacing(o, "withheldPairs", num(1))),
        "withheldPairs"
      )
    )
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o =>
          replacing(o, "subjectKind", WString("WORK"))
        ),
        "subjectKind"
      )
    )
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o =>
          replacing(
            o,
            "source",
            field(goldenObject("candidate-side-work-dblp"), "provenance")
              .asInstanceOf[WObject]
              .fields
              .find(_._1 == "sources")
              .get
              ._2
              .asInstanceOf[WArray]
              .items
              .head
          )
        ),
        "provenance.sources"
      )
    )
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o =>
          replacing(o, "subjectId", WString(workRight.subjectId))
        ),
        "subjectId"
      )
    )
  }

  // ---- candidate-side-v1 --------------------------------------------------------------------------------

  test(
    "side: a MENTION names its author; a WORK carries no name, no position and no mention values"
  ) {
    assert(
      has(
        errors(CandidateSide, "candidate-side-mention-dblp")(o => replacing(o, "position", num(1))),
        "normalizedName"
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-mention-dblp")(o => replacing(o, "position", num(5))),
        "position"
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-mention-dblp")(o => replacing(o, "position", WNull)),
        "position"
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o => replacing(o, "position", num(0))),
        "position"
      )
    )
    val orcid = WObject(
      Vector(
        "namespace" -> WString("orcid"),
        "normalizedValue" -> WString("0000-0002-1825-0097"),
        "groupId" -> WNull
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o =>
          replacing(o, "identifiers", WArray(Vector(orcid)))
        ),
        "identifiers[0].namespace"
      )
    )
    val withOrcid = goldenObject("candidate-side-mention-dblp")
    assert(
      CandidateSide
        .decode(
          replacing(
            withOrcid,
            "identifiers",
            WArray(field(withOrcid, "identifiers").asInstanceOf[WArray].items :+ orcid)
          )
        )
        .isRight
    )
  }

  test(
    "side: identifiers are normalized keys in (namespace, value) order; the subject is bound to its source"
  ) {
    val upper = WObject(
      Vector(
        "namespace" -> WString("doi"),
        "normalizedValue" -> WString("10.1/ABC"),
        "groupId" -> WNull
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o =>
          replacing(o, "identifiers", WArray(Vector(upper)))
        ),
        "identifiers[0].normalizedValue"
      )
    )
    val a = WObject(
      Vector(
        "namespace" -> WString("doi"),
        "normalizedValue" -> WString("10.1/b"),
        "groupId" -> WNull
      )
    )
    val b = WObject(
      Vector(
        "namespace" -> WString("doi"),
        "normalizedValue" -> WString("10.1/a"),
        "groupId" -> WNull
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o =>
          replacing(o, "identifiers", WArray(Vector(a, b)))
        ),
        "identifiers"
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o =>
          replacing(o, "subjectId", WString(workRight.subjectId))
        ),
        "subjectId"
      )
    )
    assert(
      has(
        errors(CandidateSide, "candidate-side-work-dblp")(o =>
          replacing(o, "featureSetVersion", WString("candidate-features-v0"))
        ),
        "featureSetVersion"
      )
    )
    assert(
      CandidateSide
        .sortedIdentifiers(
          Vector(doi, ok(CandidateSideIdentifier.create(IdentifierNamespace.Doi, "10.1/abc", None)))
        )
        .isLeft
    )
  }

  test("side: built from a work record, and the binding pins its schema version") {
    val record = ExactSamples.workA
    val side = ok(CandidateSide.forMention(record, 0, Vector(), Vector(), producer, sampleRun))
    assertResult(Some(0))(side.position)
    assertResult(record.authors.head.mentionId.value)(side.subjectId)
    assertResult(ExactSamples.srcA)(side.source)
    val w = ok(CandidateSide.forWork(record, Vector(), Vector(), producer, sampleRun))
    assertResult(record.workId.value)(w.subjectId)
    assert(CandidateSide.forMention(record, 9, Vector(), Vector(), producer, sampleRun).isLeft)
    assert(CandidateFeatures.binding.contains("candidate-side" -> CandidateSide.schemaVersion))
  }

  // ---- vocabulary --------------------------------------------------------------------------------------

  test(
    "no record field holds a decision, an outcome of matching, a confidence, a score or a researcher"
  ) {
    val bannedFields = Vector(
      "decision",
      "confidence",
      "score",
      "threshold",
      "rules",
      "researcher",
      "decidedat",
      "probability",
      "accept",
      "reject"
    )
    Vector(candidateFields, blockFields, linkFields, overflowFields, sideFields).flatten.foreach {
      f =>
        bannedFields.foreach(b => assert(!f.toLowerCase(java.util.Locale.ROOT).contains(b), f))
    }
    // The coverage `outcome` is a blocking outcome: its values are dispositions and no-block outcomes.
    assertResult(
      Vector(
        "SINGLETON",
        "EXPANDED",
        "OVERSIZE_REKEYED",
        "OVERSIZE_UNEXPANDED",
        "NO_KEY",
        "NO_FALLBACK_KEY",
        "CONTEXT_KEY_OVERFLOW",
        "TOO_MANY_KEYS",
        "KEY_TOO_LONG"
      )
    )(
      CoverageOutcome.values.map(_.wire)
    )
    assert(!candidateFields.contains("outcome"))
    assertResult(
      Vector("PRESENT", "MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "NOT_APPLICABLE")
    )(FeatureStatus.values.map(_.wire))
  }
}
