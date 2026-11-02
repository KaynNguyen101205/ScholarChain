package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Adversarial cases for the domain contracts, all through the public API of core (Scala 3 only).
// Each test names the rule it attacks. A failing test here marks a defect in core and is reported
// to the domain-engineer, not weakened.
class AdversarialContractSpec extends AnyFunSuite {

  private def txt(name: String): String = resourceText(s"contracts/records/$name.independent.json")
  private val vectors =
    ujson.read(resourceText("contracts/id-vectors.independent.json"))("vectors").arr
  private def vid(name: String): String = vectors.find(_("name").str == name).get("id").str

  private val edgeText = txt("coauthor-edge")
  private val edge = right(CoauthorEdge.read(edgeText))
  private val resA = edge.researcherA.value
  private val resB = edge.researcherB.value
  private val authorshipText = txt("authorship-accepted")

  // Values the compile-time tests use, defined at class level so the macro sees them.
  private val rA: ResearcherId = edge.researcherA
  private val rB: ResearcherId = edge.researcherB
  private val aMention: MentionId = right(MentionId.parse(vid("mention-ascii")))
  private val aWindow: TimeWindow = right(TimeWindow.create(2015, 2019))
  private val anAnchor: AnchorKey = right(AnchorKey.create(SourceType.Dblp, "homepages/z/ZetaQ"))

  // ---- pair semantics ---------------------------------------------------------------------------------

  test("a reversed pair is rejected even when the edge ID was recomputed for the reversed order") {
    val swappedId = vid("coauthor-edge-swapped-reference")
    val reversed = replaceOnce(
      replaceOnce(
        replaceOnce(edgeText, "\"researcherA\":\"" + resA + "\"", "\"researcherA\":\"@@B@@\""),
        "\"researcherB\":\"" + resB + "\"",
        "\"researcherB\":\"" + resA + "\""
      ),
      "@@B@@",
      resB
    )
    val withRecomputedId = replaceOnce(reversed, edge.edgeId.value, swappedId)
    val errors = left(CoauthorEdge.read(withRecomputedId))
    assert(errors.exists(_.path == "researcherB"), messages(errors))
    assert(messages(errors).contains("reversed"), messages(errors))
    left(CoauthorEdge.read(reversed))
  }

  test("a reversed pair is rejected by create as well, with the ID of the reversed order") {
    val swappedId = right(CoauthorEdgeId.parse(vid("coauthor-edge-swapped-reference")))
    val errors = left(
      CoauthorEdge.create(
        swappedId,
        edge.researcherB,
        edge.researcherA,
        edge.windowStartYear,
        edge.windowEndYear,
        edge.jointPublicationCount,
        edge.firstCollaborationYear,
        edge.lastCollaborationYear,
        edge.representativeWorkIds,
        edge.supportingWorksPointer,
        edge.minIdentityConfidence,
        edge.policyVersion,
        edge.provenance
      )
    )
    assert(errors.exists(_.path == "researcherB"), messages(errors))
  }

  test("a self pair is rejected even when the edge ID was recomputed for it") {
    val selfId = vid("coauthor-edge-self-pair-reference")
    val self = replaceOnce(
      replaceOnce(edgeText, "\"researcherB\":\"" + resB + "\"", "\"researcherB\":\"" + resA + "\""),
      edge.edgeId.value,
      selfId
    )
    val errors = left(CoauthorEdge.read(self))
    assert(errors.exists(_.path == "researcherB"), messages(errors))
    assert(messages(errors).contains("self-pair"), messages(errors))
  }

  test("an ID of another kind in a researcher slot of a coauthor edge is rejected") {
    val foreign = Seq(
      vid("mention-ascii"),
      vid("coauthor-edge-orcid-scr"),
      "dblp:conf/synthetic/Contract2023",
      "openalex:A5023888391",
      "chk1:11d280997378bd8b123d1748e003bb39",
      "mnt1:" + "0" * 32,
      "Quincy Contract"
    )
    foreign.foreach { id =>
      val inA =
        replaceOnce(edgeText, "\"researcherA\":\"" + resA + "\"", "\"researcherA\":\"" + id + "\"")
      assert(left(CoauthorEdge.read(inA), id).exists(_.path.startsWith("researcherA")), id)
      val inB =
        replaceOnce(edgeText, "\"researcherB\":\"" + resB + "\"", "\"researcherB\":\"" + id + "\"")
      assert(left(CoauthorEdge.read(inB), id).exists(_.path.startsWith("researcherB")), id)
    }
  }

  test("a mention pair candidate is canonical only in ascending mention-ID order") {
    val golden = resourceText("domain/coauthor-pair-candidate.synthetic.golden.json")
    val pair = right(CoauthorPairCandidate.read(golden))
    val a = pair.mentionIdA.value
    val b = pair.mentionIdB.value
    assert(UnsignedUtf8.compare(a, b) < 0)
    val swapped = golden
      .replace(a, "@@")
      .replace(b, a)
      .replace("@@", b)
    val errors = left(CoauthorPairCandidate.read(swapped))
    assert(errors.exists(_.path == "mentionIdB"), messages(errors))
    val self = golden.replace(b, a)
    assert(left(CoauthorPairCandidate.read(self)).exists(_.path == "mentionIdB"))
    // a researcher ID cannot stand in for a mention
    left(CoauthorPairCandidate.read(golden.replace(a, resA)))
  }

  test("the one repair for a reversed pair is canonicalize, and it is symmetric") {
    val (x, y) = right(PairOrder.canonicalizeIds(rB, rA))
    assertResult((rA, rB))((x, y))
    assertResult((rA, rB))(right(PairOrder.canonicalizeIds(rA, rB)))
    left(PairOrder.canonicalizeIds(rA, rA))
  }

  test(
    "graph edges: a reversed COAUTHORED_WITH edge, a self edge and a mention endpoint are rejected"
  ) {
    val text = txt("graph-edge")
    val ge = right(GraphEdge.read(text))
    val from = ge.fromId
    val to = ge.toId
    val reversed = replaceOnce(
      replaceOnce(text, "\"fromId\":\"" + from + "\"", "\"fromId\":\"@@\""),
      "\"toId\":\"" + to + "\"",
      "\"toId\":\"" + from + "\""
    ).replace("@@", to)
    assert(left(GraphEdge.read(reversed)).nonEmpty)
    val self = replaceOnce(text, "\"toId\":\"" + to + "\"", "\"toId\":\"" + from + "\"")
    assert(left(GraphEdge.read(self)).nonEmpty)
    val mention = replaceOnce(
      text,
      "\"fromId\":\"" + from + "\"",
      "\"fromId\":\"" + vid("mention-ascii") + "\""
    )
    assert(left(GraphEdge.read(mention)).exists(_.path.startsWith("fromId")))
    // a directed edge keeps its direction: the reversed AUTHORED edge is a different, valid edge
    // only when the endpoints are valid node IDs, and it must carry its own ID
    val authored = txt("graph-edge-authored")
    val ga = right(GraphEdge.read(authored))
    val flipped = replaceOnce(
      replaceOnce(authored, "\"fromId\":\"" + ga.fromId + "\"", "\"fromId\":\"@@\""),
      "\"toId\":\"" + ga.toId + "\"",
      "\"toId\":\"" + ga.fromId + "\""
    ).replace("@@", ga.toId)
    assert(left(GraphEdge.read(flipped)).exists(_.path == "edgeId"))
  }

  test(
    "multibyte ordering through public records: sorted lists follow UTF-8 byte order, not UTF-16"
  ) {
    val small = "dblp:conf/synthetic/\uff5e"
    val big = "dblp:conf/synthetic/\ud83d\ude00"
    assert(utf8Compare(small, big) < 0)
    assert(small.compareTo(big) > 0, "the two rules disagree for this pair")
    val original = "[\"dblp:conf/synthetic/Contract2016\",\"dblp:conf/synthetic/Contract2019\"]"
    def withWorks(ids: Seq[String]) =
      replaceOnce(edgeText, original, ids.map("\"" + _ + "\"").mkString("[", ",", "]"))
    val ascending = withWorks(Seq(small, big))
    val decoded = right(CoauthorEdge.read(ascending))
    assertResult(Vector(small, big))(decoded.representativeWorkIds.map(_.value))
    assertResult(ascending.stripSuffix("\n"))(CoauthorEdge.write(decoded))
    left(CoauthorEdge.read(withWorks(Seq(big, small))))
    left(CoauthorEdge.read(withWorks(Seq(small, small))))
    val metricsText = txt("researcher-metrics")
    val workIds = "[\"dblp:conf/synthetic/Contract2016\",\"dblp:conf/synthetic/Contract2019\"]"
    right(
      ResearcherMetrics.read(
        replaceOnce(metricsText, workIds, "[\"" + small + "\",\"" + big + "\"]")
      )
    )
    left(
      ResearcherMetrics.read(
        replaceOnce(metricsText, workIds, "[\"" + big + "\",\"" + small + "\"]")
      )
    )
  }

  test("multibyte ordering through wire maps: keys are written in UTF-8 byte order") {
    val text = txt("graph-edge")
    val keyLow = "x\uff5e"
    val keyHigh = "x\ud83d\ude00"
    val reversedInput = replaceOnce(
      text,
      "\"properties\":{",
      "\"properties\":{\"" + keyHigh + "\":\"b\",\"" + keyLow + "\":\"a\","
    )
    val decoded = right(GraphEdge.read(reversedInput))
    val written = GraphEdge.write(decoded)
    val keys = ujson.read(written)("properties").obj.keys.toVector
    assertResult(keys.sortWith((a, b) => utf8Compare(a, b) < 0), "wire keys follow UTF-8 order")(
      keys
    )
    assert(keys.indexOf(keyLow) < keys.indexOf(keyHigh), keys.toString)
    // and the order does not depend on the input order
    val forwardInput = replaceOnce(
      text,
      "\"properties\":{",
      "\"properties\":{\"" + keyLow + "\":\"a\",\"" + keyHigh + "\":\"b\","
    )
    assertResult(written)(GraphEdge.write(right(GraphEdge.read(forwardInput))))
  }

  // ---- identity: names are never identities -----------------------------------------------------------------------

  private def researcherWithAnchor(
      display: String,
      anchor: String,
      variants: Vector[String] = Vector.empty
  ) = {
    val key = right(AnchorKey.create(SourceType.Dblp, anchor))
    CanonicalResearcher.create(
      StableIds.researcherIdFromAnchor(key),
      display,
      variants,
      Vector.empty,
      IdentityBasis.SourceAuthorKey,
      Some(key),
      Some(0.75),
      Vector.empty,
      right(Provenance.read(txt("provenance")))
    )
  }

  test("an anchor key that is a display name or a name variant is rejected, in every spelling") {
    val spellings = Seq(
      "AdaLovelace",
      "adalovelace",
      "ADALOVELACE",
      "Ada.Lovelace",
      "Ada_Lovelace",
      "ada-lovelace",
      "Ada/Lovelace",
      "Ada:Lovelace"
    )
    spellings.foreach { s =>
      val errors = left(researcherWithAnchor("Ada Lovelace", s), s)
      assert(errors.exists(_.path == "anchorKey"), s"$s: ${messages(errors)}")
    }
    val viaVariant = left(researcherWithAnchor("Countess", "adalovelace", Vector("Ada Lovelace")))
    assert(viaVariant.exists(_.path == "anchorKey"), messages(viaVariant))
    // a source-assigned key that is not a name is accepted, so the rule is not a blanket refusal
    right(researcherWithAnchor("Ada Lovelace", "homepages/l/AdaL"))
  }

  test("an anchor key with whitespace, a blank or a control character is not a token") {
    Seq(
      "Ada Lovelace",
      "Lovelace, Ada",
      "Ada\u00a0Lovelace",
      "Ada\tLovelace",
      " ",
      "",
      "Ada\u0000L",
      "a\u2028b"
    ).foreach(bad => left(AnchorKey.create(SourceType.Dblp, bad), bad))
    left(AnchorKey.create(SourceType.Orcid, "x"))
    left(AnchorKey.create(SourceType.UserQuery, "x"))
    left(AnchorKey.create(SourceType.ScholarchainDerived, "x"))
    left(AnchorKey.create(SourceType.Dblp, "\ud800x"))
    left(AnchorKey.create(SourceType.Dblp, null))
  }

  test("a researcher ID computed from a name is rejected when its anchor says otherwise") {
    val golden = resourceText("domain/canonical-researcher.synthetic.golden.json")
    val value = right(CanonicalResearcher.read(golden))
    val nameHashed = "scr1:" + IdHash.digest128(
      IdHash.preimage("scholarchain.researcher", "v1", Vector("DBLP", value.displayName))
    )
    val forged = replaceOnce(golden, value.researcherId.value, nameHashed)
    val errors = left(CanonicalResearcher.read(forged))
    assert(errors.exists(_.path == "researcherId"), messages(errors))
    // changing only the display name never changes the identity
    val renamed =
      golden.replace("\"displayName\":\"Bo M\u00fcller\"", "\"displayName\":\"Someone Else\"")
    assert(renamed != golden)
    assertResult(value.researcherId)(right(CanonicalResearcher.read(renamed)).researcherId)
  }

  test(
    "external IDs: a name, a lone OpenAlex ID or two conflicting ORCID iDs never form an identity"
  ) {
    left(ResearcherId.parse("Ada Lovelace"))
    left(ResearcherId.parse("name:ada lovelace"))
    left(ResearcherId.parse("ada-lovelace"))
    left(ResearcherId.parse("scr1:Ada Lovelace"))
    left(ResearcherId.parse("openalex:A5023888391"))
    left(StableIds.researcherIdFromExternalIds(Vector.empty))
    val openalex = right(ExternalId.create("openalex", "A5023888391"))
    left(StableIds.researcherIdFromExternalIds(Vector(openalex)))
    val o1 = right(ExternalId.orcid("0000-0002-1825-0097"))
    val o2 = right(ExternalId.orcid("0000-0001-1234-567X"))
    val conflict = left(StableIds.researcherIdFromExternalIds(Vector(o1, o2)))
    assert(messages(conflict).contains("conflicting"), messages(conflict))
    assertResult("orcid:0000-0002-1825-0097")(
      right(StableIds.researcherIdFromExternalIds(Vector(openalex, o1))).value
    )
  }

  test("ID grammars: wrong case, wrong length, padding and look-alike digits are rejected") {
    val hex = "7b3e9b512736639701c2faa3a148024e"
    right(ResearcherId.parse("scr1:" + hex))
    Seq(
      "scr1:" + hex.toUpperCase,
      "scr1:" + hex.dropRight(1),
      "scr1:" + hex + "0",
      "scr1:" + hex + " ",
      " scr1:" + hex,
      "SCR1:" + hex,
      "scr1:" + hex.dropRight(1) + "g",
      "scr1:" + hex.dropRight(1) + "\uff10",
      "scr1:",
      "scr1",
      "",
      "orcid:0000-0002-1825-009X",
      "orcid:0000-0002-1825-0097 ",
      "ORCID:0000-0002-1825-0097",
      "orcid:\u0660\u0660\u0660\u0660-0002-1825-0097",
      "orcid:0000-0002-1825-0097\n"
    ).foreach(bad => left(ResearcherId.parse(bad), bad))
    left(ResearcherId.parse(null))
    left(MentionId.parse("scr1:" + hex))
    left(WorkId.parse("scw1:" + hex.toUpperCase))
    left(WorkId.parse("scw1:abc"))
    left(WorkId.parse("ce1:" + hex))
    left(WorkId.parse("dblp:"))
    left(WorkId.parse("dblp: x"))
    left(WorkId.parse("dblp:a\u0000b"))
    left(WorkId.parse("DBLP:x/y"))
    left(WorkId.parse("unknownsource:x"))
    left(WorkId.parse("orcid:0000-0002-1825-0097"))
    left(WorkId.parse("dblp:\ud800"))
    right(WorkId.parse("dblp:conf/x/\ud83d\ude00"))
    left(QueryId.parse("qry-short"))
    left(QueryId.parse("qry-" + "a" * 65))
    left(QueryId.parse("query-0123456789"))
  }

  // ---- years ------------------------------------------------------------------------------------------------------

  test(
    "startYear > endYear is rejected in a window, an edge, metrics, an answer and a query plan"
  ) {
    left(TimeWindow.create(2020, 2019))
    right(TimeWindow.create(2020, 2020))
    left(TimeWindow.create(999, 2000))
    left(TimeWindow.create(2000, 10000))
    left(TimeWindow.create(-5, 2000))
    left(TimeWindow.create(Int.MaxValue, Int.MaxValue))
    val edgeErrors = left(
      CoauthorEdge.read(
        replaceOnce(edgeText, "\"windowStartYear\":2015", "\"windowStartYear\":2020")
      )
    )
    assert(edgeErrors.exists(_.path == "windowEndYear"), messages(edgeErrors))
    val metrics = left(
      ResearcherMetrics.read(
        replaceOnce(
          txt("researcher-metrics"),
          "\"windowStartYear\":2015",
          "\"windowStartYear\":2020"
        )
      )
    )
    assert(metrics.exists(_.path == "windowEndYear"), messages(metrics))
    val answer = txt("answer-response")
    val badAnswer =
      answer.replace("\"startYear\":2015,\"endYear\":2019", "\"startYear\":2020,\"endYear\":2019")
    assert(badAnswer != answer)
    val ansErrors = left(AnswerResponse.read(badAnswer))
    assert(ansErrors.exists(_.path.endsWith("endYear")), messages(ansErrors))
    val plan = resourceText("domain/query-plan.synthetic.golden.json")
    val badPlan = replaceOnce(
      plan,
      "\"startYear\":2020,\"endYear\":2024",
      "\"startYear\":2025,\"endYear\":2024"
    )
    assert(left(QueryPlan.read(badPlan)).exists(_.path.endsWith("endYear")))
    // years outside the structural bound
    left(
      ResearcherMetrics.read(
        replaceOnce(txt("researcher-metrics"), "\"windowEndYear\":2019", "\"windowEndYear\":10000")
      )
    )
    // a window with a missing or extra key
    left(TimeWindow.read("{\"startYear\":2015}"))
    left(TimeWindow.read("{\"startYear\":2015,\"endYear\":2019,\"x\":1}"))
    assertResult(right(TimeWindow.create(2015, 2019)))(
      right(TimeWindow.read("{\"startYear\":2015,\"endYear\":2019}"))
    )
  }

  // ---- numbers: confidence and counts ------------------------------------------------------------------------------

  private def withConfidence(literal: String): String =
    replaceOnce(authorshipText, "\"confidence\":0.875", "\"confidence\":" + literal)

  test("confidence outside [0,1], non-finite, negative zero or not a JSON number is rejected") {
    Seq(
      "NaN",
      "nan",
      "Infinity",
      "-Infinity",
      "+Infinity",
      "1e999",
      "-1e999",
      "-0.0",
      "-0",
      "-0e0",
      "-1e-400",
      "1.0000001",
      "1.0000000000000002",
      "-0.0000001",
      "2",
      "-1",
      "1e1",
      "\"0.5\"",
      "\"NaN\"",
      "true",
      "[0.5]",
      "{}",
      "0x1",
      "1.",
      ".5",
      "+0.5",
      "04",
      "0.5.5",
      "1e",
      "--1"
    ).foreach(lit => left(AuthorshipRecord.read(withConfidence(lit)), lit))
  }

  test("confidence at the boundaries is accepted and its value is exact") {
    assertResult(Some(0.0))(right(AuthorshipRecord.read(withConfidence("0"))).confidence)
    assertResult(Some(0.0))(right(AuthorshipRecord.read(withConfidence("0.0"))).confidence)
    assertResult(Some(1.0))(right(AuthorshipRecord.read(withConfidence("1"))).confidence)
    assertResult(Some(1.0))(right(AuthorshipRecord.read(withConfidence("1.0"))).confidence)
    assertResult(Some(1.0))(right(AuthorshipRecord.read(withConfidence("1e0"))).confidence)
    assertResult(Some(Double.MinPositiveValue))(
      right(AuthorshipRecord.read(withConfidence("5e-324"))).confidence
    )
    assertResult(Some(0.5))(right(AuthorshipRecord.read(withConfidence("5E-1"))).confidence)
    val third = right(AuthorshipRecord.read(withConfidence("0.1")))
    assertResult(third)(right(AuthorshipRecord.read(AuthorshipRecord.write(third))))
  }

  private def authorshipWith(confidence: Option[Double]) = {
    val a = right(AuthorshipRecord.read(authorshipText))
    AuthorshipRecord.create(
      a.workId,
      a.mentionId,
      a.position,
      a.year,
      a.researcherId,
      a.resolution,
      confidence,
      a.provenance
    )
  }

  test("create rejects NaN, infinities, negative zero, and values just outside [0,1]") {
    Seq(
      Double.NaN,
      Double.PositiveInfinity,
      Double.NegativeInfinity,
      -0.0,
      1.0000001,
      math.nextUp(1.0),
      math.nextDown(0.0),
      -1e-300,
      2.0,
      Double.MaxValue,
      -Double.MinPositiveValue
    ).foreach(c => left(authorshipWith(Some(c)), c.toString))
    Seq(0.0, 1.0, 0.5, math.nextDown(1.0), Double.MinPositiveValue).foreach(c =>
      right(authorshipWith(Some(c)), c.toString)
    )
    right(authorshipWith(None))
  }

  test("other scores: evidence score and metric averages reject non-finite values") {
    val ev = right(EvidenceItem.read(txt("evidence-item")))
    def withScore(s: Double) =
      EvidenceItem.create(
        ev.evidenceId,
        ev.evidenceType,
        ev.subjectId,
        ev.payloadRef,
        ev.workId,
        ev.sourceUri,
        ev.chunkId,
        ev.graphPath,
        s,
        ev.text,
        ev.provenance
      )
    Seq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, -0.0).foreach(s =>
      left(withScore(s), s.toString)
    )
    right(withScore(0.0))
    right(withScore(-3.5))
    right(withScore(1e300))
    Seq("1e999", "-1e999", "NaN", "Infinity").foreach(lit =>
      left(
        EvidenceItem.read(replaceOnce(txt("evidence-item"), "\"score\":0.5", "\"score\":" + lit)),
        lit
      )
    )
    val m = txt("researcher-metrics")
    Seq("-0.5", "1e999", "-0.0", "NaN").foreach(lit =>
      left(
        ResearcherMetrics.read(
          replaceOnce(m, "\"averageCoauthorsPerPaper\":1.25", "\"averageCoauthorsPerPaper\":" + lit)
        ),
        lit
      )
    )
    val bridge = txt("researcher-metrics-bridge")
    Seq("1e999", "-0.0", "NaN").foreach(lit =>
      left(
        ResearcherMetrics.read(
          replaceOnce(bridge, "\"bridgeScore\":0.5", "\"bridgeScore\":" + lit)
        ),
        lit
      )
    )
    val md = txt("match-decision")
    Seq("1.0000001", "-0.0", "NaN", "1e999").foreach(lit =>
      left(
        MatchDecision.read(replaceOnce(md, "\"confidence\":0.875", "\"confidence\":" + lit)),
        lit
      )
    )
    Seq("1e999", "NaN", "-0.0").foreach(lit =>
      left(MatchDecision.read(replaceOnce(md, "\"name_exact\":1", "\"name_exact\":" + lit)), lit)
    )
    Seq("1.5", "-0.0", "NaN").foreach(lit =>
      left(
        CoauthorEdge.read(
          replaceOnce(edgeText, "\"minIdentityConfidence\":0.5", "\"minIdentityConfidence\":" + lit)
        ),
        lit
      )
    )
  }

  private def withCount(literal: String): String =
    replaceOnce(edgeText, "\"jointPublicationCount\":4", "\"jointPublicationCount\":" + literal)

  test("a count of 2^53 is the maximum: 2^53+1 as a literal is rejected, not rounded") {
    val max = "9007199254740992"
    assertResult(9007199254740992L)(right(CoauthorEdge.read(withCount(max))).jointPublicationCount)
    val errors = left(CoauthorEdge.read(withCount("9007199254740993")))
    assert(errors.exists(_.path == "jointPublicationCount"), messages(errors))
    Seq(
      "9007199254740994",
      "9007199254740993.0",
      "9007199254740992.5",
      "9.007199254740993e15",
      "90071992547409930e-1",
      "9223372036854775807",
      "9223372036854775808",
      "18446744073709551616",
      "1e400",
      "\"9007199254740993\"",
      "\"4\"",
      "4.0",
      "4e0",
      "40E-1",
      "0",
      "-4",
      "-0",
      "04",
      "+4",
      "null",
      "true",
      "[4]",
      "NaN"
    ).foreach(lit => left(CoauthorEdge.read(withCount(lit)), lit))
    left(
      CoauthorEdge.create(
        edge.edgeId,
        edge.researcherA,
        edge.researcherB,
        edge.windowStartYear,
        edge.windowEndYear,
        (1L << 53) + 1L,
        edge.firstCollaborationYear,
        edge.lastCollaborationYear,
        edge.representativeWorkIds,
        edge.supportingWorksPointer,
        edge.minIdentityConfidence,
        edge.policyVersion,
        edge.provenance
      )
    )
    val metrics = txt("researcher-metrics")
    left(
      ResearcherMetrics.read(
        replaceOnce(metrics, "\"weightedDegree\":3", "\"weightedDegree\":9007199254740993")
      )
    )
    left(
      ResearcherMetrics.read(
        replaceOnce(metrics, "\"componentSize\":3", "\"componentSize\":9007199254740993")
      )
    )
    left(
      ResearcherMetrics.read(
        replaceOnce(metrics, "\"publicationCount\":4", "\"publicationCount\":-1")
      )
    )
  }

  test("integer fields of 32-bit width reject out-of-range, fractional and exponent forms") {
    Seq("2147483648", "-2147483649", "3.0", "3e0", "\"3\"", "-1", "null").foreach(lit =>
      left(
        AuthorshipRecord.read(replaceOnce(authorshipText, "\"position\":3", "\"position\":" + lit)),
        lit
      )
    )
    Seq("1e1", "2023.5", "99999999999").foreach(lit =>
      left(
        AuthorshipRecord.read(replaceOnce(authorshipText, "\"year\":2023", "\"year\":" + lit)),
        lit
      )
    )
  }

  // ---- JSON structure ---------------------------------------------------------------------------------------------------

  test("duplicate keys are rejected at every level, even when both values are equal") {
    val dupTop = replaceOnce(authorshipText, "\"position\":3,", "\"position\":3,\"position\":3,")
    assert(left(AuthorshipRecord.read(dupTop)).nonEmpty)
    left(
      AuthorshipRecord.read(
        replaceOnce(authorshipText, "\"position\":3,", "\"position\":3,\"position\":4,")
      )
    )
    left(
      AuthorshipRecord.read(
        replaceOnce(authorshipText, "\"position\":3,", "\"position\":3,\"posit\\u0069on\":4,")
      )
    )
    left(
      AuthorshipRecord.read(
        replaceOnce(
          authorshipText,
          "\"schemaVersion\":\"authorship-v1\",",
          "\"schemaVersion\":\"authorship-v1\",\"schemaVersion\":\"authorship-v1\","
        )
      )
    )
    left(
      AuthorshipRecord.read(
        replaceOnce(
          authorshipText,
          "\"producer\":\"contract.test-fixture\",",
          "\"producer\":\"contract.test-fixture\",\"producer\":\"other\","
        )
      )
    )
    left(
      MatchDecision.read(
        replaceOnce(
          txt("match-decision"),
          "\"name_exact\":1",
          "\"name_exact\":1,\"name_exact\":0.5"
        )
      )
    )
    left(
      GraphEdge.read(
        replaceOnce(
          txt("graph-edge"),
          "\"windowEndYear\":\"2019\"",
          "\"windowEndYear\":\"2019\",\"windowEndYear\":\"2018\""
        )
      )
    )
    left(TimeWindow.read("{\"startYear\":2015,\"endYear\":2019,\"endYear\":2019}"))
    // the same keys, distinct values: still a duplicate, not last-wins
    val lastWins = replaceOnce(authorshipText, "\"year\":2023,", "\"year\":2023,\"year\":2024,")
    left(AuthorshipRecord.read(lastWins))
  }

  test("a null or missing provenance is rejected for every record that requires one") {
    val files = Seq(
      "coauthor-edge" -> ((s: String) => CoauthorEdge.read(s).map(_ => ())),
      "authorship-accepted" -> ((s: String) => AuthorshipRecord.read(s).map(_ => ())),
      "match-decision" -> ((s: String) => MatchDecision.read(s).map(_ => ())),
      "graph-edge" -> ((s: String) => GraphEdge.read(s).map(_ => ())),
      "evidence-item" -> ((s: String) => EvidenceItem.read(s).map(_ => ())),
      "researcher-metrics" -> ((s: String) => ResearcherMetrics.read(s).map(_ => ())),
      "answer-response" -> ((s: String) => AnswerResponse.read(s).map(_ => ()))
    )
    files.foreach { case (name, read) =>
      val asNull = ujson.read(txt(name))
      asNull.obj("provenance") = ujson.Null
      val errors = left(read(ujson.write(asNull)), name)
      assert(errors.exists(_.path.startsWith("provenance")), s"$name: ${messages(errors)}")
      left(read(removeKey(txt(name), "provenance")), name)
      val emptyObject = ujson.read(txt(name))
      emptyObject.obj("provenance") = ujson.Obj()
      left(read(ujson.write(emptyObject)), name)
    }
    // provenance without any source, pointer or version label is not meaningful
    val prov = txt("provenance")
    left(
      Provenance.read(
        replaceOnce(prov, "\"policyVersion\":\"contract-policy-0\"", "\"policyVersion\":null")
      )
    )
    left(
      Provenance.read(
        replaceOnce(
          replaceOnce(
            prov,
            "\"sources\":[{\"sourceType\":\"DBLP\",\"snapshot\":\"snap-contract-1\",\"recordId\":\"conf/synthetic/Contract2023\"}]",
            "\"sources\":[]"
          ),
          "\"policyVersion\":\"contract-policy-0\"",
          "\"policyVersion\":\"contract-policy-0\""
        )
      )
    )
    left(
      Provenance.read(
        replaceOnce(prov, "\"runId\":\"run-f1f2f3f4f5f6f7f8f9fafbfcfdfeff01\"", "\"runId\":null")
      )
    )
    left(
      Provenance.read(
        replaceOnce(
          prov,
          "\"runId\":\"run-f1f2f3f4f5f6f7f8f9fafbfcfdfeff01\"",
          "\"runId\":\"dblp-run-f1f2f3f4f5f6f7f8f9fafbfcfdfeff01\""
        )
      )
    )
  }

  test("create with null arguments returns Left and never throws") {
    val a = right(AuthorshipRecord.read(authorshipText))
    val p = a.provenance
    left(
      AuthorshipRecord.create(
        a.workId,
        a.mentionId,
        a.position,
        a.year,
        a.researcherId,
        a.resolution,
        a.confidence,
        null
      )
    )
    left(
      AuthorshipRecord.create(
        a.workId,
        a.mentionId,
        a.position,
        null,
        a.researcherId,
        a.resolution,
        a.confidence,
        p
      )
    )
    left(
      AuthorshipRecord.create(
        a.workId,
        a.mentionId,
        a.position,
        a.year,
        null,
        a.resolution,
        a.confidence,
        p
      )
    )
    left(
      AuthorshipRecord.create(
        a.workId,
        a.mentionId,
        a.position,
        a.year,
        a.researcherId,
        null,
        a.confidence,
        p
      )
    )
    left(
      Provenance.create(
        null,
        p.sources,
        p.sourcesPointer,
        p.runId,
        p.policyVersion,
        None,
        None,
        None
      )
    )
    left(
      Provenance.create(
        p.producer,
        null,
        p.sourcesPointer,
        p.runId,
        p.policyVersion,
        None,
        None,
        None
      )
    )
    left(
      Provenance.create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        null,
        p.policyVersion,
        None,
        None,
        None
      )
    )
    left(
      Provenance.create(
        p.producer,
        Vector(null),
        p.sourcesPointer,
        p.runId,
        p.policyVersion,
        None,
        None,
        None
      )
    )
    left(
      Provenance.create(
        p.producer,
        p.sources,
        Some(null),
        p.runId,
        p.policyVersion,
        None,
        None,
        None
      )
    )
    left(
      Provenance.create(p.producer, p.sources, p.sourcesPointer, p.runId, null, None, None, None)
    )
    left(TimeWindow.create(2015, 2019).flatMap(_ => AnchorKey.create(null, "x")))
    left(SourceRef.create(SourceType.Dblp, null, "x"))
    left(ExternalId.create(null, "x"))
    left(StableIds.workIdFallback(SourceType.Dblp, null, None, Vector.empty))
    left(StableIds.workIdFallback(SourceType.Dblp, "t", None, null))
    left(StableIds.workIdFallback(SourceType.Dblp, "t", None, Vector(null)))
    left(StableIds.chunkId(null, "v", "d", None, "sha256:" + "0" * 64))
    left(StableIds.mentionId(a.workId, 0, null))
    left(StableIds.mentionId(a.workId, -1, "x"))
    left(StableIds.coauthorEdgeId(rA, rB, aWindow, null))
    left(StableIds.sourceEvidenceDigest(Vector(null)))
  }

  test("deeply nested JSON is rejected without an exception or a crash") {
    val depth = 200000
    val deepArray = "[" * depth + "]" * depth
    left(AuthorshipRecord.read(deepArray))
    left(AuthorshipRecord.read("[" * depth))
    val deepObject = "{\"a\":" * depth + "1" + "}" * depth
    left(AuthorshipRecord.read(deepObject))
    // nested inside an otherwise valid record: as an unknown key's value and as a known field's value
    val inUnknown =
      replaceOnce(authorshipText, "\"position\":3,", "\"position\":3,\"deep\":" + deepArray + ",")
    left(AuthorshipRecord.read(inUnknown))
    val inKnown = replaceOnce(authorshipText, "\"position\":3,", "\"position\":" + deepArray + ",")
    left(AuthorshipRecord.read(inKnown))
    val inProvenance = replaceOnce(
      authorshipText,
      "\"producer\":\"contract.test-fixture\"",
      "\"producer\":" + deepObject
    )
    left(AuthorshipRecord.read(inProvenance))
    // moderate nesting that is syntactically fine is still not a record
    left(AuthorshipRecord.read("[" * 500 + "]" * 500))
    // the same parser still works afterwards
    right(AuthorshipRecord.read(authorshipText))
  }

  test(
    "an unpaired surrogate escape is rejected wherever text is validated, a valid pair is kept"
  ) {
    val producerLiteral = "\"producer\":\"contract.test-fixture\""
    def inProducer(escaped: String) =
      replaceOnce(authorshipText, producerLiteral, "\"producer\":\"" + escaped + "\"")
    Seq("\\ud800", "\\udc00", "\\ude00\\ud83d", "\\ud83dA", "x\\ud800", "\\ud800\\ud800", "\\uDBFF")
      .foreach(e => left(AuthorshipRecord.read(inProducer(e)), e))
    // the same inside free text and inside a map key
    val golden = resourceText("domain/canonical-researcher.synthetic.golden.json")
    Seq("\\ud800", "\\udc00", "a\\ud83d").foreach { e =>
      left(
        CanonicalResearcher.read(
          replaceOnce(golden, "\"displayName\":\"Bo M\u00fcller\"", "\"displayName\":\"" + e + "\"")
        ),
        e
      )
    }
    left(
      AuthorshipRecord.read(addKey(authorshipText, "x", ujson.Null).replace("\"x\"", "\"\\ud800\""))
    )
    left(
      GraphEdge.read(
        replaceOnce(txt("graph-edge"), "\"properties\":{", "\"properties\":{\"k\\ud800\":\"v\",")
      )
    )
    // a raw unpaired surrogate in the Scala string, not an escape
    left(AuthorshipRecord.read(inProducer("\ud800")))
    left(AuthorshipRecord.read(inProducer("a\udc00b")))
    // a valid escaped pair is the same as the literal character and is written literally
    val escapedPair = replaceOnce(
      golden,
      "\"displayName\":\"Bo M\u00fcller\"",
      "\"displayName\":\"Bo \\ud83d\\ude00\""
    )
    val decoded = right(CanonicalResearcher.read(escapedPair))
    assertResult("Bo \ud83d\ude00")(decoded.displayName)
    assert(CanonicalResearcher.write(decoded).contains("\"displayName\":\"Bo \ud83d\ude00\""))
  }

  test("trailing garbage after the JSON value is rejected, trailing whitespace is not") {
    val t = authorshipText.stripSuffix("\n")
    Seq("x", "{}", " {}", ",", "]", "}", "\u0000", "//c", "/*c*/", "null", "1", "\"s\"", "\ud800")
      .foreach(g => left(AuthorshipRecord.read(t + g), g))
    right(AuthorshipRecord.read(t + "\n"))
    right(AuthorshipRecord.read(t + " \t\r\n"))
    left(AuthorshipRecord.read("\u0000" + t))
    left(AuthorshipRecord.read("{" + t))
    left(AuthorshipRecord.read(t.dropRight(1) + ",}"))
    left(AuthorshipRecord.read(t.replace("\"position\":3,", "\"position\":3,,")))
    left(AuthorshipRecord.read(t.replace("\"position\":3", "'position':3")))
    left(AuthorshipRecord.read(t.replace("\"position\":3,", "// comment\n\"position\":3,")))
  }

  test(
    "decoded then re-encoded is byte-stable, and layout or key order of the input does not leak"
  ) {
    val canonical = authorshipText.stripSuffix("\n")
    val value = right(AuthorshipRecord.read(canonical))
    assertResult(canonical)(AuthorshipRecord.write(value))
    val pretty = ujson.write(ujson.read(canonical), indent = 2)
    assert(pretty.contains("\n"))
    assertResult(value)(right(AuthorshipRecord.read(pretty)))
    assertResult(canonical)(AuthorshipRecord.write(right(AuthorshipRecord.read(pretty))))
    val json = ujson.read(canonical)
    val reordered = ujson.Obj.from(json.obj.toSeq.reverse)
    assertResult(value)(right(AuthorshipRecord.read(ujson.write(reordered))))
    assertResult(canonical)(
      AuthorshipRecord.write(right(AuthorshipRecord.read(ujson.write(reordered))))
    )
    val spelled = replaceOnce(canonical, "\"confidence\":0.875", "\"confidence\":8.75e-1")
    assertResult(canonical)(AuthorshipRecord.write(right(AuthorshipRecord.read(spelled))))
    // unicode escapes decode to the same value and are written as the plain character
    val escaped = replaceOnce(canonical, "contract.test-fixture", "contract\\u002etest-fixture")
    assertResult(canonical)(AuthorshipRecord.write(right(AuthorshipRecord.read(escaped))))
    // twenty rounds change nothing
    var text = canonical
    (1 to 20).foreach(_ => text = AuthorshipRecord.write(right(AuthorshipRecord.read(text))))
    assertResult(canonical)(text)
  }

  test("the evidence text with control characters and multibyte text survives write and read") {
    val text = txt("evidence-item").stripSuffix("\n")
    val ev = right(EvidenceItem.read(text))
    assert(ev.text.exists(_.contains("\n")))
    assertResult(text)(EvidenceItem.write(ev))
    assertResult(ev.text)(right(EvidenceItem.read(EvidenceItem.write(ev))).text)
    // a changed excerpt no longer matches the hash that cites it
    val tampered = replaceOnce(text, "synthetic abstract", "synthetic abstracT")
    val errors = left(EvidenceItem.read(tampered))
    assert(errors.exists(_.path == "provenance.textHash"), messages(errors))
  }

  // ---- compile-time guarantees ---------------------------------------------------------------------------------------------

  test("an ID cannot be formed from a name alone, and typed IDs cannot be forged or mixed") {
    assertCompiles("StableIds.researcherIdFromAnchor(anAnchor)")
    assertDoesNotCompile("StableIds.researcherIdFromAnchor(\"Ada Lovelace\")")
    assertDoesNotCompile("StableIds.researcherIdFromAnchor(SourceType.Dblp, \"Ada\")")
    assertCompiles("StableIds.coauthorEdgeId(rA, rB, aWindow, \"p\")")
    assertDoesNotCompile("StableIds.coauthorEdgeId(aMention, rB, aWindow, \"p\")")
    assertDoesNotCompile(
      "StableIds.coauthorEdgeId(\"orcid:0000-0002-1825-0097\", rB, aWindow, \"p\")"
    )
    assertCompiles("PairOrder.canonicalizeIds(rA, rB)")
    assertDoesNotCompile("ResearcherId(\"scr1:abc\")")
    assertDoesNotCompile("new ResearcherId(\"scr1:abc\")")
    assertDoesNotCompile("new ResearcherId(\"scr1:abc\") {}")
    assertDoesNotCompile("AnchorKey(SourceType.Dblp, \"x\")")
    assertDoesNotCompile("new AnchorKey(SourceType.Dblp, \"x\") {}")
    assertDoesNotCompile("rA.copy(value = \"orcid:0000-0000-0000-0000\")")
    assertCompiles("rA.value")
    assertDoesNotCompile("edge.copy(researcherA = rB)")
    assertDoesNotCompile("aWindow.copy(startYear = 3000)")
    assertDoesNotCompile(
      "CoauthorEdge(edge.edgeId, rA, rB, 2015, 2019, 4L, 2016, 2019, Vector.empty, None, None, \"p\", edge.provenance)"
    )
    assertDoesNotCompile("new RunId(\"run-00000000000000000000000000000000\")")
    assertDoesNotCompile("RunId(\"run-00000000000000000000000000000000\")")
  }

  // FINDING (defect exposed in core, kept failing on purpose): canonicalizeIds[A <: StableIdValue]
  // infers A as the common supertype, so a researcher ID and a mention ID are accepted as one pair.
  // The pair semantics are meant to hold between two IDs of the same kind.
  test("FINDING canonicalizeIds must not accept a researcher ID and a mention ID as one pair") {
    assertCompiles("PairOrder.canonicalizeIds(rA, rB)")
    assertDoesNotCompile("PairOrder.canonicalizeIds(rA, aMention)")
  }
}
