package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.ok
import Samples._
import scholarchain.domain.WireValue._

class PairOrderSpec extends AnyFunSuite {

  private val fullwidthTilde = "～"
  private val grinning = new String(Character.toChars(0x1f600))

  test("U+FF5E and U+1F600 sort oppositely in UTF-16 and in unsigned UTF-8 order") {
    // This is the case that String.compareTo gets wrong for Spark SQL.
    assert(fullwidthTilde.compareTo(grinning) > 0)
    assert(UnsignedUtf8.compare(fullwidthTilde, grinning) < 0)
    assert(UnsignedUtf8.compare(grinning, fullwidthTilde) > 0)
    assertResult(Right((fullwidthTilde, grinning)))(
      PairOrder.canonicalize(grinning, fullwidthTilde)
    )
    assertResult(Right((fullwidthTilde, grinning)))(
      PairOrder.canonicalize(fullwidthTilde, grinning)
    )
  }

  test("the unsigned order is code point order for ASCII, two-, three-, and four-byte characters") {
    val ordered = Vector("a", "b", "é", "ࠀ", "～", grinning)
    assertResult(ordered)(ordered.reverse.sorted(UnsignedUtf8.ordering))
    assertResult(ordered)(UnsignedUtf8.sorted(scala.util.Random.shuffle(ordered)))
  }

  test("a prefix sorts before its extension, and equal strings compare equal") {
    assert(UnsignedUtf8.compare("ab", "abc") < 0)
    assert(UnsignedUtf8.compare("abc", "ab") > 0)
    assertResult(0)(UnsignedUtf8.compare("abc", "abc"))
    assertResult(0)(UnsignedUtf8.compare("", ""))
  }

  test("bytes above 0x7f compare as unsigned, not as negative Java bytes") {
    assert(UnsignedUtf8.compare("é", "z") > 0)
    assert(UnsignedUtf8.compare("z", "é") < 0)
  }

  test("canonicalize sorts a pair, and endpoint swap gives the same result") {
    assertResult(Right(("a", "b")))(PairOrder.canonicalize("a", "b"))
    assertResult(Right(("a", "b")))(PairOrder.canonicalize("b", "a"))
    assertResult(PairOrder.canonicalize("scr1:ff", "orcid:x"))(
      PairOrder.canonicalize("orcid:x", "scr1:ff")
    )
  }

  test("canonicalize rejects a self-pair, in either argument order") {
    assert(PairOrder.canonicalize("a", "a").errs.head.message.contains("self-pair"))
    assert(PairOrder.canonicalize(grinning, grinning).isLeft)
  }

  test("problem names the failure: equal, reversed, or none") {
    assert(PairOrder.problem("a", "a").exists(_.contains("self-pair")))
    assert(PairOrder.problem("b", "a").exists(_.contains("reversed")))
    assertResult(None)(PairOrder.problem("a", "b"))
    assert(PairOrder.isCanonical("a", "b"))
    assert(!PairOrder.isCanonical("b", "a"))
    assert(!PairOrder.isCanonical("a", "a"))
  }

  test("strict ascending order rejects duplicates and reversals") {
    assert(UnsignedUtf8.isStrictlyAscending(Vector()))
    assert(UnsignedUtf8.isStrictlyAscending(Vector("a")))
    assert(UnsignedUtf8.isStrictlyAscending(Vector("a", "b", "c")))
    assert(!UnsignedUtf8.isStrictlyAscending(Vector("a", "a")))
    assert(!UnsignedUtf8.isStrictlyAscending(Vector("b", "a")))
  }

  test("a CoauthorEdge with reversed or equal researchers is rejected") {
    def build(a: ResearcherId, b: ResearcherId) =
      CoauthorEdge.create(
        coauthorEdgeId,
        a,
        b,
        2020,
        2024,
        3L,
        2021,
        2024,
        Vector(work2021, workId),
        None,
        None,
        policy,
        prov
      )
    assert(build(r1, r2).isRight)
    val reversed = build(r2, r1)
    assert(reversed.errs.exists(e => e.path == "researcherB" && e.message.contains("reversed")))
    val self = build(r1, r1)
    assert(self.errs.exists(e => e.path == "researcherB" && e.message.contains("self-pair")))
  }

  test("a CoauthorPairCandidate has the same pair rules, on mention IDs") {
    def build(a: MentionId, b: MentionId) =
      CoauthorPairCandidate.create(a, b, workId, Some(2024), 0, 1, 2, prov)
    assert(build(m0, m1).isRight)
    assert(build(m1, m0).errs.exists(_.message.contains("reversed")))
    assert(build(m0, m0).errs.exists(_.message.contains("self-pair")))
  }

  test("a decoded reversed pair is rejected by the same rule as a constructed one") {
    val doc = Fixtures.goldenObject("coauthor-pair-candidate")
    val a = Fixtures.field(doc, "mentionIdA")
    val b = Fixtures.field(doc, "mentionIdB")
    val swapped = Fixtures.replacing(Fixtures.replacing(doc, "mentionIdA", b), "mentionIdB", a)
    val decoded = CoauthorPairCandidate.decode(swapped)
    val constructed = CoauthorPairCandidate.create(m1, m0, workId, Some(2024), 0, 1, 2, prov)
    assertResult(constructed)(decoded)
  }

  test("a mention ID cannot stand in for a researcher ID, in code or on the wire") {
    assertTypeError("val notAResearcher: ResearcherId = Samples.m0")
    val doc =
      Fixtures.replacing(Fixtures.goldenObject("coauthor-edge"), "researcherA", WString(m0.value))
    val errors = CoauthorEdge.decode(doc).errs
    assertResult("researcherA")(errors.head.path)
    assert(errors.head.message.contains("researcherId"))
  }

  test("an undirected GraphEdge with reversed endpoints is rejected, and so is a self edge") {
    def build(from: String, to: String) = {
      val id = ok(
        StableIds.graphEdgeId(
          EdgeClass.CoauthoredWith,
          r1.value,
          r2.value,
          policy,
          coauthorEdgeId.value
        )
      )
      GraphEdge.create(
        id,
        from,
        EdgeClass.CoauthoredWith,
        to,
        policy,
        coauthorEdgeId.value,
        edge.properties,
        prov
      )
    }
    assert(build(r1.value, r2.value).isRight)
    assert(build(r2.value, r1.value).errs.exists(_.message.contains("reversed")))
    assert(build(r1.value, r1.value).errs.exists(_.message.contains("self-pair")))
  }

  test(
    "multibyte work IDs in representativeWorkIds must follow code point order, not UTF-16 order"
  ) {
    val low = ok(WorkId.parse("dblp:" + fullwidthTilde))
    val high = ok(WorkId.parse("dblp:" + grinning))
    def build(ids: Vector[WorkId]) =
      CoauthorEdge.create(
        coauthorEdgeId,
        r1,
        r2,
        2020,
        2024,
        3L,
        2021,
        2024,
        ids,
        None,
        None,
        policy,
        prov
      )
    assert(build(Vector(low, high)).isRight)
    assert(build(Vector(high, low)).errs.exists(_.path == "representativeWorkIds"))
    // Under String.compareTo the same two IDs would be in the opposite order.
    assert(low.value.compareTo(high.value) > 0)
  }

  test("multibyte map keys are written in code point order and read back in either order") {
    val props = Map(fullwidthTilde -> "low", grinning -> "high", "a" -> "ascii")
    val node = ok(GraphNode.create(r1.value, NodeClass.Researcher, None, props, prov))
    val text = GraphNode.write(node)
    assert(
      text.contains(
        "\"properties\":{\"a\":\"ascii\",\"" + fullwidthTilde + "\":\"low\",\"" + grinning + "\":\"high\"}"
      ),
      text
    )
    assertResult(Right(node))(GraphNode.read(text))
    val reordered = text.replace(
      "{\"a\":\"ascii\",\"" + fullwidthTilde + "\":\"low\",\"" + grinning + "\":\"high\"}",
      "{\"" + grinning + "\":\"high\",\"a\":\"ascii\",\"" + fullwidthTilde + "\":\"low\"}"
    )
    assertResult(Right(node))(GraphNode.read(reordered))
  }

  test("maximumTeamWorkIds is held to the same ascending rule") {
    val m = Samples.metrics
    def build(ids: Vector[WorkId]) = ResearcherMetrics.create(
      m.researcherId,
      m.publicationCount,
      m.distinctCoauthorCount,
      m.totalCoauthorOccurrences,
      m.averageCoauthorsPerPaper,
      m.maximumCoauthorsOnOnePaper,
      ids,
      m.weightedDegree,
      m.componentId,
      m.componentSize,
      m.communityId,
      m.bridgeScore,
      m.bridgeMeasureName,
      m.coreness,
      m.windowStartYear,
      m.windowEndYear,
      m.metricVersion,
      m.unresolvedMentionCount,
      m.provenance
    )
    assert(build(Vector(work2021, workId)).isRight)
    assert(build(Vector(workId, work2021)).isLeft)
    assert(build(Vector(workId, workId)).isLeft)
  }
}
