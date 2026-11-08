package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures}

import Fixtures._
import CandidateSamples._
import scholarchain.domain.WireValue._

/** Work order 5A-DOM-1, `blocking-key-v2` section 16 items D1a, D4 and D6 (PC-35): the published
  * candidate schemas keep their `-v1` names and bytes, and their validation of family, tag and
  * feature catalog is scoped to each record's own label; the two allowed label pairs; the new
  * internal codec `candidate-side-v2` with its frozen wire examples; and `cbk1` and `mc1` that
  * differ between labels. Candidate generation only; not identity, not a match. Every value is
  * synthetic.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateLabelScopeSpec extends AnyFunSuite {

  private val B1 = BlockingPolicy.Version
  private val F1 = CandidateFeatures.Version
  private val B2 = BlockingPolicy.VersionV2
  private val F2 = CandidateFeatures.VersionV2

  private def prov2(src: SourceRef): Provenance =
    ok(Provenance.create(producer, Vector(src), None, sampleRun, Some(B2), None, None, None))

  private def inst(v: String): CandidateSideInstitution =
    ok(CandidateSideInstitution.create(IdentifierNamespace.OpenAlexInstitution, v))

  private def toV2(
      s: CandidateSide,
      venue: Option[String],
      insts: Vector[CandidateSideInstitution]
  ): CandidateSide =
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
        venue,
        ok(CandidateSide.sortedInstitutions(insts)),
        B2,
        F2,
        prov2(s.source)
      )
    )

  private val wL2 = toV2(workLeft, Some("bioinformatics"), Vector())
  private val wR2 = toV2(workRight, Some("bioinformatics"), Vector())
  private val mL2 = toV2(mentionLeft, None, Vector())
  private val mR2 = toV2(mentionRight, None, Vector(inst("I9000002"), inst("I9000001")))

  private def member(s: CandidateSide): CandidateBlockMember =
    ok(CandidateBlockMember.create(s.subjectId, s.source))

  private def errors[T](codec: WireCodec[T], file: String)(change: WObject => WObject) =
    codec.decode(change(goldenObject(file))).errs

  private def has(es: Vector[ValidationError], path: String): Boolean = es.exists(_.path == path)

  // ---- v1 byte identity -----------------------------------------------------------------------

  private def unchanged[T](codec: WireCodec[T], file: String): Unit = {
    val text = goldenText(file)
    assertResult(text, file)(codec.write(ok(codec.read(text))))
  }

  test("v1-labelled published records and sides: every golden file round-trips byte for byte") {
    unchanged(CandidateBlock, "candidate-block")
    unchanged(CandidateBlock, "candidate-block-oversize")
    unchanged(CandidateBlock, "candidate-block-level")
    unchanged(CandidateCoverage, "candidate-coverage")
    unchanged(CandidateCoverage, "candidate-coverage-no-block")
    unchanged(MatchCandidate, "match-candidate")
    unchanged(MatchCandidate, "match-candidate-pointer")
    unchanged(CandidateBlockLink, "candidate-block-link")
    unchanged(CandidateOverflow, "candidate-overflow")
    unchanged(CandidateSide, "candidate-side-mention-dblp")
    unchanged(CandidateSide, "candidate-side-mention-openalex")
    unchanged(CandidateSide, "candidate-side-work-dblp")
    unchanged(CandidateSide, "candidate-side-work-openalex")
    assertResult(goldenText("candidate-side-work-dblp"))(CandidateSides.write(workLeft))
    assertResult("candidate-side-v1")(workLeft.schemaVersion)
  }

  test("a v1 record naming WV or RA decodes the name and is then rejected under blocking-key-v1") {
    def wv(o: WObject) = replacing(o, "family", WString("WV"))
    def ra(o: WObject) = replacing(o, "family", WString("RA"))
    val notV1 = (es: Vector[ValidationError], f: String) =>
      es.exists(e => e.path == "family" && e.message == f + " is not a family of blocking-key-v1")
    assert(notV1(errors(CandidateBlock, "candidate-block")(wv), "WV"))
    assert(notV1(errors(CandidateBlock, "candidate-block")(ra), "RA"))
    assert(notV1(errors(CandidateCoverage, "candidate-coverage")(wv), "WV"))
    assert(notV1(errors(CandidateCoverage, "candidate-coverage-no-block")(ra), "RA"))
    assert(notV1(errors(CandidateBlockLink, "candidate-block-link")(wv), "WV"))
    // an unknown family name is still a decode failure at its path
    val unknown =
      errors(CandidateBlock, "candidate-block")(o => replacing(o, "family", WString("ZZ")))
    assert(unknown.exists(e => e.path == "family" && e.message.contains("unknown BlockingFamily")))
  }

  test("a v1 match candidate carrying the v2 catalog (venue.name*) is rejected") {
    val v2 = ok(CandidateFeatures.compute(wL2, wR2))
    assert(v2.exists(_.name == "venue.nameEqual"))
    val es = errors(MatchCandidate, "match-candidate-pointer")(o =>
      replacing(o, "features", WArray(v2.map(f => CandidateFeature.toWire(f))))
    )
    assert(has(es, "features"))
  }

  // ---- v2 records under the -v1 schemas -------------------------------------------------------

  private val wvBlock = ok(
    CandidateBlock.fromMembers(
      B2,
      BlockingFamily.WV,
      0,
      "WV|bioinformatics|2019",
      Vector(member(wL2), member(wR2)),
      2,
      None,
      producer,
      sampleRun
    )
  )

  private val raBlock = ok(
    CandidateBlock.fromMembers(
      B2,
      BlockingFamily.RA,
      0,
      "RA|openalex-institution|muller|j|I9000001",
      Vector(member(mL2), member(mR2)),
      2,
      None,
      producer,
      sampleRun
    )
  )

  private def roundTrip[T](codec: WireCodec[T], v: T): Unit = {
    val text = codec.write(v)
    assertResult(Right(v))(codec.read(text))
    assertResult(text)(codec.write(ok(codec.read(text))))
  }

  test("blocking-key-v2 blocks and coverage of WV and RA validate and round-trip as -v1 schemas") {
    assertResult("candidate-block-v1")(wvBlock.schemaVersion)
    assertResult(BlockDisposition.Expanded)(wvBlock.disposition)
    roundTrip(CandidateBlock, wvBlock)
    roundTrip(CandidateBlock, raBlock)
    val level2 = ok(
      CandidateBlock.fromMembers(
        B2,
        BlockingFamily.WV,
        2,
        "WVAT|bioinformatics|2019|muller|survey",
        Vector(member(wL2)),
        2,
        None,
        producer,
        sampleRun
      )
    )
    assertResult(
      Some(
        ok(
          StableIds.candidateBlockId(
            B2,
            SourceSubjectKind.Work,
            BlockingFamily.WV,
            0,
            "WV|bioinformatics|2019"
          )
        )
      )
    )(level2.rootBlockId)
    roundTrip(CandidateBlock, level2)
    // RA cites no J04 group; a v2 family under the v1 label is refused
    val g = Some(ok(ExactGroupId.parse("eig1:" + "3" * 32)))
    assert(
      CandidateBlock
        .fromMembers(
          B2,
          BlockingFamily.RA,
          0,
          raBlock.keyText,
          Vector(member(mL2)),
          2,
          g,
          producer,
          sampleRun
        )
        .isLeft
    )
    assert(
      CandidateBlock
        .fromMembers(
          B1,
          BlockingFamily.WV,
          0,
          "WV|bioinformatics|2019",
          Vector(member(workLeft)),
          2,
          None,
          producer,
          sampleRun
        )
        .isLeft
    )
    roundTrip(
      CandidateCoverage,
      ok(CandidateCoverage.membership(wL2.subjectId, wL2.source, wvBlock, producer, sampleRun))
    )
    val noKey = ok(
      CandidateCoverage.noBlock(
        SourceSubjectKind.Mention,
        mL2.subjectId,
        mL2.source,
        BlockingFamily.RA,
        0,
        NoBlockOutcome.NoKey,
        0L,
        B2,
        producer,
        sampleRun
      )
    )
    roundTrip(CandidateCoverage, noKey)
    assert(
      CandidateCoverage
        .noBlock(
          SourceSubjectKind.Mention,
          mL2.subjectId,
          mL2.source,
          BlockingFamily.RA,
          0,
          NoBlockOutcome.NoKey,
          0L,
          B1,
          producer,
          sampleRun
        )
        .isLeft
    )
  }

  private val workCandidate2 =
    ok(MatchCandidate.fromSides(wR2, wL2, Vector(wvBlock.blockId), 0, producer, sampleRun))
  private val mentionCandidate2 =
    ok(MatchCandidate.fromSides(mR2, mL2, Vector(raBlock.blockId), 32, producer, sampleRun))

  test("blocking-key-v2 candidates, links and overflow validate and round-trip as -v1 schemas") {
    assertResult((B2, F2, 21))(
      (
        workCandidate2.blockingPolicyVersion,
        workCandidate2.featureSetVersion,
        workCandidate2.features.size
      )
    )
    assertResult(22)(mentionCandidate2.features.size)
    assertResult("MISSING_" + (if (mentionCandidate2.leftId == mL2.subjectId) "LEFT" else "RIGHT"))(
      mentionCandidate2.features.head.status.wire
    )
    assert(workCandidate2.isPointerForm)
    roundTrip(MatchCandidate, workCandidate2)
    roundTrip(MatchCandidate, mentionCandidate2)
    val link = ok(
      CandidateBlockLink.of(
        workCandidate2,
        wvBlock.blockId,
        BlockingFamily.WV,
        0,
        producer,
        sampleRun
      )
    )
    roundTrip(CandidateBlockLink, link)
    assert(
      CandidateBlockLink
        .of(workCandidate2, wvBlock.blockId, BlockingFamily.WV, 3, producer, sampleRun)
        .isLeft
    )
    assert(
      CandidateBlockLink
        .of(workCandidate, blockWx.blockId, BlockingFamily.WV, 0, producer, sampleRun)
        .isLeft
    )
    val over =
      ok(CandidateOverflow.of(mR2.subjectId, mR2.source, 2L, 1, B2, F2, producer, sampleRun))
    roundTrip(CandidateOverflow, over)
  }

  test("cbk1 and mc1 differ between the labels for the same key text and the same pair") {
    Vector(
      (SourceSubjectKind.Work, BlockingFamily.W1, 0, "W1|a survey of graph databases"),
      (SourceSubjectKind.Mention, BlockingFamily.R1, 0, "R1|muller|j"),
      (SourceSubjectKind.Work, BlockingFamily.WX, 0, "WX|doi|10.1/abc")
    ).foreach { case (k, f, l, key) =>
      assert(
        ok(StableIds.candidateBlockId(B1, k, f, l, key)) != ok(
          StableIds.candidateBlockId(B2, k, f, l, key)
        ),
        key
      )
    }
    val v1 = ok(
      MatchCandidate.fromSides(
        workLeft,
        workRight,
        Vector(blockWx.blockId),
        32,
        producer,
        sampleRun
      )
    )
    val v2 = ok(
      MatchCandidate.fromSides(
        toV2(workLeft, None, Vector()),
        toV2(workRight, None, Vector()),
        Vector(blockWx.blockId),
        32,
        producer,
        sampleRun
      )
    )
    assertResult((v1.leftId, v1.rightId, v1.left, v1.right))(
      (v2.leftId, v2.rightId, v2.left, v2.right)
    )
    assert(v1.candidateId != v2.candidateId)
  }

  // ---- label pairs (D1a, D4) ------------------------------------------------------------------

  private def relabel(
      c: MatchCandidate,
      b: String,
      f: String,
      features: Vector[CandidateFeature]
  ): Either[Vector[ValidationError], MatchCandidate] = {
    val id = ok(
      StableIds.matchCandidateId(c.subjectKind, c.leftId, c.rightId, c.left, c.right, b, f)
    )
    val p = ok(
      Provenance.create(producer, c.provenance.sources, None, sampleRun, Some(b), None, None, None)
    )
    MatchCandidate.create(
      id,
      c.subjectKind,
      c.leftId,
      c.rightId,
      c.left,
      c.right,
      c.blockCount,
      c.blockDigest,
      c.blockIds,
      c.exactGroupIds,
      c.exactConflictIds,
      features,
      b,
      f,
      p
    )
  }

  test("label pairs: a match candidate with (v2, features-v1) or (v1, features-v2) is rejected") {
    val c = mentionCandidate
    val v1f = c.features
    val v2f = ok(
      CandidateFeatures.compute(
        toV2(mentionLeft, None, Vector()),
        toV2(mentionRight, None, Vector())
      )
    )
    assertResult(Right(c))(relabel(c, B1, F1, v1f))
    assert(relabel(c, B2, F2, v2f).isRight)
    Vector((B2, F1, v1f), (B1, F2, v2f)).foreach { case (b, f, fs) =>
      val es = relabel(c, b, f, fs).errs
      assert(
        es.exists(e => e.path == "featureSetVersion" && e.message.contains("label pair")),
        (b, f)
      )
    }
  }

  test("label pairs: an overflow record with (v2, features-v1) or (v1, features-v2) is rejected") {
    def of(b: String, f: String) =
      CandidateOverflow.of(
        mentionRight.subjectId,
        mentionRight.source,
        2L,
        1,
        b,
        f,
        producer,
        sampleRun
      )
    assertResult(Right(overflow))(of(B1, F1))
    assert(of(B2, F2).isRight)
    Vector((B2, F1), (B1, F2)).foreach { case (b, f) =>
      assert(
        of(b, f).errs.exists(e =>
          e.path == "featureSetVersion" && e.message.contains("label pair")
        ),
        (b, f)
      )
    }
    // the edited wire record is refused as well
    assert(
      has(
        errors(CandidateOverflow, "candidate-overflow")(o =>
          replacing(o, "featureSetVersion", WString(F2))
        ),
        "featureSetVersion"
      )
    )
  }

  test("fromSides: a v1 side and a v2 side fail, in either order") {
    // record 46 Finding 3: the error is the fromSides guard's own, not a later refusal by compute
    val guard = Vector(
      ValidationError(
        "$",
        "both sides must carry the same blockingPolicyVersion and featureSetVersion"
      )
    )
    assertResult(guard)(
      MatchCandidate
        .fromSides(mentionLeft, mR2, Vector(blockR1.blockId), 32, producer, sampleRun)
        .errs
    )
    assertResult(guard)(
      MatchCandidate
        .fromSides(mR2, mentionLeft, Vector(blockR1.blockId), 32, producer, sampleRun)
        .errs
    )
    assertResult(guard)(
      MatchCandidate
        .fromSides(wL2, workRight, Vector(blockWx.blockId), 32, producer, sampleRun)
        .errs
    )
  }

  test("a side written by the other label's codec is refused on every read path") {
    // record 43 Finding 1: CandidateSide.write of a v2 side and CandidateSideV2.write of a v1 side
    // produce texts that no reader accepts (fail closed)
    def refusedPair(r: Either[Vector[ValidationError], CandidateSide]): Boolean =
      r.isLeft && r.errs.exists(e =>
        e.path == "blockingPolicyVersion" && e.message.contains("carries only the label pair")
      )
    Vector(mR2, mL2, wL2, wR2).foreach { v2Side =>
      val text = CandidateSide.write(v2Side)
      assert(text.startsWith("{\"schemaVersion\":\"candidate-side-v1\""), v2Side.subjectId)
      assert(refusedPair(CandidateSide.read(text)), v2Side.subjectId)
      assert(refusedPair(CandidateSides.read(text)), v2Side.subjectId)
    }
    Vector(mentionLeft, mentionRight, workLeft, workRight).foreach { v1Side =>
      val text = CandidateSideV2.write(v1Side)
      assert(text.startsWith("{\"schemaVersion\":\"candidate-side-v2\""), v1Side.subjectId)
      assert(refusedPair(CandidateSideV2.read(text)), v1Side.subjectId)
      assert(refusedPair(CandidateSides.read(text)), v1Side.subjectId)
    }
  }

  test("candidate-side-v1 takes only (v1, features-v1); candidate-side-v2 only (v2, features-v2)") {
    // each codec refuses the other's schema version first
    assert(CandidateSide.read(CandidateSideV2.write(mR2)).errs.exists(_.path == "schemaVersion"))
    assert(
      CandidateSideV2.read(CandidateSide.write(mentionRight)).errs.exists(_.path == "schemaVersion")
    )
    // a v1 document relabelled to the v2 pair, and a v2 document relabelled to the v1 pair
    val v1Text = CandidateSide.write(mentionRight).replace(B1, B2).replace(F1, F2)
    assert(
      CandidateSide.read(v1Text).errs.exists(_.message.contains("carries only the label pair"))
    )
    val v2Text = CandidateSideV2.write(mL2).replace(B2, B1).replace(F2, F1)
    assert(
      CandidateSideV2.read(v2Text).errs.exists(_.message.contains("carries only the label pair"))
    )
    // mixed pairs are invalid sides
    def side(b: String, f: String) =
      CandidateSide.create(
        SourceSubjectKind.Work,
        workLeft.subjectId,
        None,
        None,
        workLeft.normalizedTitle,
        workLeft.year,
        workLeft.authorNames,
        workLeft.identifiers,
        Vector(),
        b,
        f,
        ok(
          Provenance.create(
            producer,
            Vector(workLeft.source),
            None,
            sampleRun,
            Some(b),
            None,
            None,
            None
          )
        )
      )
    assert(side(B1, F1).isRight)
    assert(side(B2, F2).isRight)
    assert(side(B2, F1).errs.exists(_.path == "featureSetVersion"))
    assert(side(B1, F2).errs.exists(_.path == "featureSetVersion"))
  }

  test(
    "side fields: VN only on v2 WORK sides, IA only on v2 MENTION sides, IA strictly ascending"
  ) {
    def v(
        s: CandidateSide,
        venue: Option[String],
        insts: Vector[CandidateSideInstitution],
        b: String,
        f: String
    ) =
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
        venue,
        insts,
        b,
        f,
        if (b == B2) prov2(s.source) else s.provenance
      )
    assert(v(workLeft, Some("x"), Vector(), B1, F1).errs.exists(_.path == "venueName"))
    assert(v(mentionLeft, None, Vector(inst("I1")), B1, F1).errs.exists(_.path == "institutions"))
    assert(v(workLeft, None, Vector(inst("I1")), B2, F2).errs.exists(_.path == "institutions"))
    assert(v(mentionLeft, Some("x"), Vector(), B2, F2).errs.exists(_.path == "venueName"))
    assert(
      v(mentionLeft, None, Vector(inst("I2"), inst("I1")), B2, F2).errs
        .exists(_.path == "institutions")
    )
    assert(v(mentionLeft, None, Vector(inst("I1"), inst("I1")), B2, F2).isLeft)
    assert(v(workLeft, Some(" "), Vector(), B2, F2).errs.exists(_.path == "venueName"))
    assert(v(workLeft, None, Vector(), B2, F2).isRight)
    assert(v(mentionLeft, None, Vector(), B2, F2).isRight)
    // "I10" sorts before "I9" under UnsignedUtf8
    assertResult(Vector("I10", "I9"))(
      ok(CandidateSide.sortedInstitutions(Vector(inst("I9"), inst("I10"), inst("I9")))).map(_.value)
    )
  }

  test(
    "institution values: openalex-institution and I<ASCII digits> only; from an association toId"
  ) {
    assert(CandidateSideInstitution.create(IdentifierNamespace.Ror, "I1").isLeft)
    Vector("I", "i12", "I12a", "12", "I" + new String(Character.toChars(0x0661)), "I 1", "")
      .foreach(x =>
        assert(
          CandidateSideInstitution.create(IdentifierNamespace.OpenAlexInstitution, x).isLeft,
          x
        )
      )
    assert(CandidateSideInstitution.create(IdentifierNamespace.OpenAlexInstitution, "I0").isRight)
    assertResult(Some(inst("I9000001")))(
      CandidateSideInstitution.fromAssociationToId("openalex:I9000001")
    )
    Vector("openalex:W1", "I9000001", "openalex:I", "openalex:i1", "ror:I1", null)
      .foreach(x =>
        assertResult(None, String.valueOf(x))(CandidateSideInstitution.fromAssociationToId(x))
      )
  }

  // ---- candidate-side-v2: frozen wire examples ------------------------------------------------

  private val frozenWork =
    """{"schemaVersion":"candidate-side-v2","subjectKind":"WORK","subjectId":"dblp:conf/synthetic/CandA2019","normalizedName":null,"position":null,"normalizedTitle":"a survey of graph databases","year":2019,"authorNames":["jürgen müller","anna schmidt"],"identifiers":[{"namespace":"doi","normalizedValue":"10.1/abc","groupId":"eig1:5bc5080b9afe4a3f72e6d150b1875cf2"}],"conflictIds":[],"venueName":"bioinformatics","institutions":[],"blockingPolicyVersion":"blocking-key-v2","featureSetVersion":"candidate-features-v2","provenance":{"schemaVersion":"provenance-v1","producer":"synthetic.fixture-producer","sources":[{"sourceType":"DBLP","snapshot":"synthetic-snapshot-1","recordId":"conf/synthetic/CandA2019"}],"sourcesPointer":null,"runId":"run-00112233445566778899aabbccddeeff","policyVersion":"blocking-key-v2","modelVersion":null,"promptVersion":null,"textHash":null}}"""

  private val frozenMention =
    """{"schemaVersion":"candidate-side-v2","subjectKind":"MENTION","subjectId":"mnt1:fbe24cfc38f31ff31f8bbaa7c9026e20","normalizedName":"j. muller","position":1,"normalizedTitle":"a survey of graph databases.","year":2020,"authorNames":["anna schmidt","j. muller","bo li"],"identifiers":[{"namespace":"doi","normalizedValue":"10.1/abc","groupId":"eig1:5bc5080b9afe4a3f72e6d150b1875cf2"}],"conflictIds":[],"venueName":null,"institutions":[{"namespace":"openalex-institution","value":"I9000001"},{"namespace":"openalex-institution","value":"I9000002"}],"blockingPolicyVersion":"blocking-key-v2","featureSetVersion":"candidate-features-v2","provenance":{"schemaVersion":"provenance-v1","producer":"synthetic.fixture-producer","sources":[{"sourceType":"OPENALEX","snapshot":"synthetic-snapshot-2","recordId":"W9000000004"}],"sourcesPointer":null,"runId":"run-00112233445566778899aabbccddeeff","policyVersion":"blocking-key-v2","modelVersion":null,"promptVersion":null,"textHash":null}}"""

  private val sideV2Fields = Vector(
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
    "venueName",
    "institutions",
    "blockingPolicyVersion",
    "featureSetVersion",
    "provenance"
  )

  test("candidate-side-v2: the frozen wire examples, byte for byte, and their round trip") {
    Vector(wL2 -> frozenWork, mR2 -> frozenMention).foreach { case (side, text) =>
      assertResult(text)(CandidateSideV2.write(side))
      assertResult(text)(CandidateSides.write(side))
      assertResult(Right(side))(CandidateSideV2.read(text))
      assertResult(Right(side))(CandidateSides.read(text))
      assertResult("candidate-side-v2")(side.schemaVersion)
      assertResult(sideV2Fields)(parse(text).asInstanceOf[WObject].fields.map(_._1))
    }
  }

  test("candidate-side-v2: strict decoding - unknown, missing and wrong-version documents fail") {
    val o = parse(frozenMention).asInstanceOf[WObject]
    assert(
      CandidateSideV2
        .decode(adding(o, "decision", WString("x")))
        .errs
        .exists(_.message == "unknown key")
    )
    sideV2Fields.filterNot(_ == "schemaVersion").foreach { k =>
      assert(
        CandidateSideV2
          .decode(without(o, k))
          .errs
          .exists(e => e.path == k && e.message.contains("missing")),
        k
      )
    }
    Vector("candidate-side-v1", "candidate-side-v3", "").foreach { v =>
      val es = CandidateSideV2.decode(replacing(o, "schemaVersion", WString(v))).errs
      assertResult(1, v)(es.size)
      assertResult("schemaVersion")(es.head.path)
    }
    assertResult(Vector("candidate-side-v2"))(CandidateSideV2.supportedSchemaVersions)
    val badInst = replacing(
      o,
      "institutions",
      WArray(Vector(WObject(Vector("namespace" -> WString("ror"), "value" -> WString("I1")))))
    )
    assert(CandidateSideV2.decode(badInst).isLeft)
    (0 until frozenMention.length by 7).foreach(n =>
      assert(CandidateSideV2.read(frozenMention.substring(0, n)).isLeft, n)
    )
  }

  test("CandidateSides: the codec of each label; reading dispatches on schemaVersion only") {
    assertResult(Some(CandidateSide))(CandidateSides.codecFor(B1))
    assertResult(Some(CandidateSideV2))(CandidateSides.codecFor(B2))
    assertResult(None)(CandidateSides.codecFor("blocking-key-v3"))
    assertResult(goldenText("candidate-side-mention-openalex"))(CandidateSides.write(mentionRight))
    assertResult(Right(mentionRight))(
      CandidateSides.read(goldenText("candidate-side-mention-openalex"))
    )
    assert(CandidateSides.read("[]").isLeft)
    assert(CandidateSides.read(frozenWork.replace("candidate-side-v2", "candidate-side-v3")).isLeft)
  }

  test(
    "registry: published schemas and `internal` stay -v1; `internalV2` lists candidate-side-v2"
  ) {
    assertResult(
      Vector(
        "candidate-block-v1",
        "candidate-coverage-v1",
        "match-candidate-v1",
        "candidate-block-link-v1",
        "candidate-overflow-v1"
      )
    )(CandidateContracts.schemaVersions)
    assertResult(Vector(CandidateSide))(CandidateContracts.internal)
    assertResult(Vector(CandidateSideV2))(CandidateContracts.internalV2)
    assertResult(Vector("candidate-side-v2"))(CandidateContracts.internalV2SchemaVersions)
    val all = CandidateContracts.schemaVersions ++ CandidateContracts.internalSchemaVersions ++
      CandidateContracts.internalV2SchemaVersions ++ ExactIdentifierContracts.schemaVersions ++
      DomainContracts.schemaVersions
    assertResult(all.size)(all.distinct.size)
  }
}
