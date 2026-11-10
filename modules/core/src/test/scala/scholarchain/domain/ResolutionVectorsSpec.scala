package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** The frozen vectors of the Phase 5A resolution contracts that are not golden lines: the
  * `match-decision-v2` line vectors (score text, escapes, member order, per-kind structure), the
  * stable-ID and digest vectors, the vectors of every grammar policy section 3.1 cites by reference
  * (record 265 finding 11), and the review-fact shapes. Shared test source: core and core212.
  */
class ResolutionVectorsSpec extends AnyFunSuite {

  // ---- match-decision-v2 decision lines ---------------------------------------------------------

  private val lines = items(vectors("match-decision-v2-line-vectors"))

  private def decodes(bytes: Array[Byte]): Boolean =
    !bytes.contains(0x0a.toByte) &&
      StrictUtf8.decode(bytes).flatMap(WireJson.parse).flatMap(MatchDecisionV2.decode).isRight

  test("the line vectors cover every case the generator wrote") {
    assertResult(48)(lines.size)
  }

  lines.foreach { v =>
    val name = str(member(v, "name"))
    test("decision line " + name + ": " + str(member(v, "note"))) {
      val bytes = unhex(str(member(v, "hex")))
      assertResult(bool(member(v, "decodes")), "decodes")(decodes(bytes))
      val record = MatchDecisionV2.readLine(bytes)
      assertResult(bool(member(v, "record")), "is a decision record: " + record)(record.isRight)
      record.foreach(r =>
        assertResult(bytes.toVector)(ResolutionWire.encodeLine(MatchDecisionV2, r).toVector)
      )
    }
  }

  test("a reversed pair decodes with its stored order kept, and the producer refuses it") {
    val v = lines.find(x => str(member(x, "name")) == "mm-reversed-pair").get
    val record = ok(MatchDecisionV2.readLine(unhex(str(member(v, "hex")))))
    assertResult(mention("o1").value)(record.leftId)
    assertResult(mention("d1").value)(record.rightId)
    assert(!PairOrder.isCanonical(record.leftId, record.rightId))
  }

  // ---- score canonical text (record 301 test gap; record 302 finding 4) --------------------------
  //
  // The canonical text of a score is the encoder's: Enc.dbl, ujson's double renderer from the one
  // upickle version of project/versions.properties (4.4.1 when these vectors were written). These
  // vectors pin it for the exponent range and the boundaries of [0, 1] in both build variants. A
  // upickle update that changes any canonical text fails here, and is a contract change under the
  // policy's freeze rule (section 9.1), not a routine version bump.

  private val scoreTexts = items(vectors("match-decision-v2-score-text-vectors"))

  private val mmGolden = golden("match-decision-v2-mention-mention")

  private def withScore(text: String): Array[Byte] = {
    assert(mmGolden.contains("\"score\":0.75,"))
    Utf8.encode(mmGolden.replace("\"score\":0.75,", "\"score\":" + text + ","))
  }

  test("score text vectors: exponent-range and boundary values in both directions") {
    assert(scoreTexts.size >= 30)
    val canon = scoreTexts.map(v => member(v, "canonical")).collect { case WString(s) => s }
    Vector("1.0E-7", "1.0E-300", "4.9E-324", "9.9E-324", "0.30000000000000004")
      .foreach(t => assert(canon.contains(t), t))
    assert(canon.contains("0.9999999999999999"))
    assert(scoreTexts.exists(v => !bool(member(v, "decodes"))))
  }

  scoreTexts.foreach { v =>
    val text = str(member(v, "text"))
    test("score text " + text + ": " + str(member(v, "note"))) {
      val bytes = withScore(text)
      val decodesExpected = bool(member(v, "decodes"))
      assertResult(decodesExpected, "decodes")(decodes(bytes))
      member(v, "canonical") match {
        case WString(canonical) =>
          val decoded = ok(MatchDecisionV2.read(new String(bytes, "UTF-8")))
          val value = decoded.scoring.score.get
          assertResult(canonical, "the encoder's text of " + text)(
            WireJson.render(Enc.dbl(value))
          )
          assertResult(text == canonical, "is a decision record")(
            MatchDecisionV2.readLine(bytes).isRight
          )
          val canonicalLine = ok(MatchDecisionV2.readLine(withScore(canonical)))
          assertResult(Some(value))(canonicalLine.scoring.score)
          assertResult(withScore(canonical).toVector)(
            ResolutionWire.encodeLine(MatchDecisionV2, decoded).toVector
          )
        case WNull =>
          assert(!decodesExpected)
          assert(MatchDecisionV2.readLine(bytes).isLeft)
        case other => fail("canonical is " + other)
      }
    }
  }

  test("the score producer and the encoder agree on the pinned texts") {
    val mm = ok(MatchDecisionV2.readLine(Utf8.encode(mmGolden)))
    scoreTexts.foreach { v =>
      member(v, "canonical") match {
        case WString(canonical) =>
          val built = ok(
            MatchDecisionV2.pair(
              mm.subjectKind,
              mm.leftId,
              mm.rightId,
              mm.outcome,
              mm.matchPath.get,
              mm.candidateId.get,
              mm.decisionPolicyVersion,
              mm.dblpSnapshot,
              mm.openalexSnapshot,
              mm.inputDigest,
              mm.rulesFired,
              mm.scoring.copy(score = Some(canonical.toDouble)),
              mm.provenance
            )
          )
          assertResult(withScore(canonical).toVector, canonical)(
            ResolutionWire.encodeLine(MatchDecisionV2, built).toVector
          )
        case _ => ()
      }
    }
    Vector(-0.0, -Double.MinPositiveValue, Math.nextUp(1.0), Double.NaN, Double.PositiveInfinity)
      .foreach { d =>
        val result = MatchDecisionV2.pair(
          mm.subjectKind,
          mm.leftId,
          mm.rightId,
          mm.outcome,
          mm.matchPath.get,
          mm.candidateId.get,
          mm.decisionPolicyVersion,
          mm.dblpSnapshot,
          mm.openalexSnapshot,
          mm.inputDigest,
          mm.rulesFired,
          mm.scoring.copy(score = Some(d)),
          mm.provenance
        )
        assert(result.isLeft, d)
      }
  }

  // ---- stable IDs and digests --------------------------------------------------------------------

  private val ids = vectors("resolution-id-vectors")

  test("md2 vectors: the preimage bytes, the SHA-256 and the ID") {
    items(member(ids, "md2")).foreach { e =>
      val f = strings(member(e, "fields"))
      val kind = DecisionSubjectKind.fromWire(f(0)).get
      val pre = IdHash.preimage(ResolutionIds.MatchDecisionV2Tag, "v1", f)
      assertResult(str(member(e, "preimageHex")))(IdHash.hex(pre))
      assertResult(str(member(e, "sha256")))(IdHash.hex(IdHash.sha256(pre)))
      val id = ok(ResolutionIds.matchDecisionV2Id(kind, f(1), f(2), f(3), f(4), f(5), f(6)))
      assertResult(str(member(e, "value")))(id.value)
    }
  }

  test("OC-5 mapping input digest vectors, with and without a group") {
    items(member(ids, "mappingInputDigest")).foreach { e =>
      val f = strings(member(e, "fields"))
      val n = f(1).toInt
      val cited = f.slice(2, 2 + n).map(s => ok(MatchDecisionV2Id.parse(s)))
      val rules = f.slice(2 + n, 4 + n)
      val m = f(4 + n).toInt
      val obs = f.slice(5 + n, 5 + n + m).map(s => ok(ExactObservationId.parse(s)))
      val group = Some(f(5 + n + m)).filter(_.nonEmpty).map(s => ok(ExactGroupId.parse(s)))
      val rid = ok(ResearcherId.parse(f(6 + n + m)))
      val pre = ok(ResolutionIds.mappingInputPreimage(f(0), cited, rules, obs, group, rid))
      assertResult(str(member(e, "preimageHex")))(IdHash.hex(pre))
      assertResult(str(member(e, "value")))(
        ok(ResolutionIds.mappingInputDigest(f(0), cited.reverse, rules, obs.reverse, group, rid))
      )
    }
  }

  test("componentDigest vectors: distinct, sorted, each ID and one LF") {
    items(member(ids, "componentDigest")).foreach { e =>
      val members = strings(member(e, "members")).map(s => ok(MentionId.parse(s)))
      assertResult(str(member(e, "value")))(ResolutionIds.componentDigest(members))
      assertResult(str(member(e, "value")))(
        IdHash.hex(IdHash.sha256(unhex(str(member(e, "bytesHex")))))
      )
    }
  }

  test("rqi1 vectors for both kinds, with the exact preimage bytes of section 4.4") {
    val Vector(blocked, split) = items(member(ids, "rqi1"))
    val bf = strings(member(blocked, "fields"))
    assertResult(str(member(blocked, "value")))(
      ok(ResolutionIds.reviewItemIdComponentBlocked(bf(1))).value
    )
    assertResult(
      "30:scholarchain.review-queue-item,2:v1,17:COMPONENT_BLOCKED,64:" + bf(1) + ","
    )(new String(unhex(str(member(blocked, "preimageHex"))), "UTF-8"))
    val sf = strings(member(split, "fields"))
    val rids = sf.drop(2).map(s => ok(ResearcherId.parse(s)))
    assertResult(str(member(split, "value")))(
      ok(ResolutionIds.reviewItemIdOrcidSplit(rids.reverse)).value
    )
    assertResult(
      "30:scholarchain.review-queue-item,2:v1,30:ORCID_SPLIT_ACROSS_RESEARCHERS,1:2,37:" + sf(2) +
        ",37:" + sf(3) + ","
    )(new String(unhex(str(member(split, "preimageHex"))), "UTF-8"))
  }

  // ---- grammars cited by reference (frozen at acceptance) ----------------------------------------

  private val grammars = vectors("resolution-grammar-vectors")

  private def grammarCases(name: String): Vector[(WireValue, Boolean)] =
    items(member(grammars, name)).map(c => (member(c, "value"), bool(member(c, "valid"))))

  private def stringCases(name: String): Vector[(String, Boolean)] =
    grammarCases(name).map { case (v, b) => (str(v), b) }

  private val stringGrammars: Vector[(String, String => Boolean)] = Vector(
    "token" -> Text.isToken,
    "versionLabel" -> Text.isVersionLabel,
    "mnt1" -> MentionId.isValid,
    "mc1" -> MatchCandidateId.isValid,
    "eig1" -> ExactGroupId.isValid,
    "exc1" -> ExactConflictId.isValid,
    "eio1" -> ExactObservationId.isValid,
    "md2" -> MatchDecisionV2Id.isValid,
    "rqi1" -> ReviewQueueItemId.isValid,
    "WorkId" -> WorkId.isValid,
    "ResearcherId" -> ResearcherId.isValid,
    "VenueId" -> VenueId.isValid,
    "InstitutionId" -> InstitutionId.isValid,
    "TopicId" -> TopicId.isValid,
    "count" -> ((s: String) => ResolutionLex.countText(s).isDefined),
    "listedPath" ->
      ((s: String) => ResolutionLex.listedPathProblem(s, DecisionRunCompletion.FileName).isEmpty),
    "runDir" -> ((s: String) => ResolutionLex.runDirProblem(s).isEmpty)
  )

  stringGrammars.foreach { case (name, accepts) =>
    test("grammar vectors: " + name) {
      val cases = stringCases(name)
      assert(cases.exists(_._2) && cases.exists(!_._2), name)
      cases.foreach { case (value, valid) =>
        assertResult(valid, name + " " + value)(accepts(value))
      }
    }
  }

  test("grammar vectors: CandidateFeature, decoded by its frozen codec") {
    grammarCases("CandidateFeature").foreach { case (value, valid) =>
      assertResult(valid, value)(CandidateFeature.decode(value).isRight)
    }
  }

  test("grammar vectors: every FeatureStatus value is both accepted and refused (finding 3)") {
    val cases = grammarCases("CandidateFeature").collect {
      case (o: WObject, valid) if o.fields.exists(_._1 == "status") =>
        (str(member(o, "status")), valid)
    }
    FeatureStatus.values.map(_.wire).foreach { s =>
      assert(cases.contains((s, true)), s + " accepted")
      assert(cases.contains((s, false)), s + " refused")
    }
    val line = lines.find(x => str(member(x, "name")) == "mm-features-every-status").get
    val record = ok(MatchDecisionV2.readLine(unhex(str(member(line, "hex")))))
    assertResult(FeatureStatus.values)(record.scoring.features.map(_.status))
  }

  test("grammar vectors: provenance-v1, decoded by its frozen codec") {
    grammarCases("provenance-v1").foreach { case (value, valid) =>
      assertResult(valid, value)(Provenance.decode(value).isRight)
    }
  }

  test("count vectors also hold as JSON number tokens inside a record") {
    val golden = goldenObject("researcher-membership-uncovered")
    stringCases("count").filter(c => c._1.nonEmpty && c._1 != "+1").foreach { case (t, valid) =>
      val doc = Fixtures.replacing(golden, "position", WNumber(t))
      assertResult(valid, t)(ResearcherMembership.decode(doc).isRight)
    }
  }

  // ---- review facts ------------------------------------------------------------------------------

  test("review fact vectors: every check's fact shape decodes and writes back unchanged") {
    val facts = items(vectors("review-fact-vectors"))
    assertResult(ContradictionCheck.values.map(_.wire))(
      facts.map(f => str(member(f, "check"))).sorted
    )
    facts.foreach { f =>
      val text = str(member(f, "text"))
      val fact = ok(ReviewFact.Codec.read(text))
      assertResult(str(member(f, "check")))(fact.check.wire)
      assertResult(text)(ReviewFact.Codec.write(fact))
    }
  }
}
