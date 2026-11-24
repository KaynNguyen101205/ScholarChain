package scholarchain.storage.vectors

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.fixture.GraphAndVectorFixture as G

class VectorFilterSpec extends AnyFunSuite {

  private val classic = G.spec(VectorIndexKind.ResearcherProfile)
  private val enhanced = G.spec(VectorIndexKind.ResearcherProfile, mode = IndexMode.Enhanced)

  private def ok(text: String, spec: VectorIndexSpec = classic): VectorFilter =
    VectorFilters.parseText(text, spec).fold(e => fail(text + ": " + e.mkString("; ")), identity)

  private def rejected(text: String, needle: String, spec: VectorIndexSpec = classic): Unit = {
    val r = VectorFilters.parseText(text, spec)
    assert(r.isLeft, text)
    assert(r.left.toOption.get.exists(_.contains(needle)), text + " -> " + r)
  }

  test("documented operators and value types are accepted") {
    ok("""{"researcherId": "scr1:abc"}""")
    ok("""{"researcherId": {"$eq": "scr1:abc"}}""")
    ok("""{"documentType": {"$ne": "researcher-profile"}}""")
    ok("""{"windowStartYear": {"$gte": 2020}}""")
    ok("""{"windowEndYear": {"$lt": 2023.5}}""")
    ok("""{"topicId": {"$in": ["sct1:a", "sct1:b"]}}""")
    ok("""{"institutionId": {"$nin": ["sci1:a"]}}""")
    ok("""{"topicId": {"$exists": true}}""")
    ok("""{"edgeIds": {"$exists": false}}""")
    val f = ok(
      """{"$and": [{"windowStartYear": {"$lte": 2020}}, {"$or": [{"researcherId": "a"}, {"researcherId": "b"}]}]}"""
    )
    assert(VectorFilters.constraintCount(f) == 3)
  }

  test("$startsWith is rejected unless the index is declared ENHANCED") {
    rejected("""{"researcherId": {"$startsWith": "scr1:"}}""", "declared CLASSIC")
    ok("""{"researcherId": {"$startsWith": "scr1:"}}""", enhanced)
    rejected(
      """{"windowStartYear": {"$startsWith": "20"}}""",
      "needs a string on a string field",
      enhanced
    )
  }

  test("malformed and unsupported filters are rejected") {
    rejected("""[]""", "must be an object")
    rejected("""{}""", "empty filter object")
    rejected("""{"researcherId": "a", "documentType": "b"}""", "exactly one key")
    rejected("""{"$and": []}""", "non-empty array")
    rejected("""{"$and": {"researcherId": "a"}}""", "non-empty array")
    rejected("""{"$not": {"researcherId": "a"}}""", "unsupported top-level operator")
    rejected("""{"researcherId": {"$regex": "a.*"}}""", "unsupported operator $regex")
    rejected("""{"researcherId": {"$eq": "a", "$ne": "b"}}""", "exactly one operator")
    rejected("""{"researcherId": null}""", "implicit value")
    rejected("""{"researcherId": {"$eq": null}}""", "needs a string, number or boolean")
    rejected("""{"researcherId": {"$in": []}}""", "non-empty array")
    rejected("""{"researcherId": {"$in": [{"a": 1}]}}""", "every element must be a primitive")
    rejected("""{"researcherId": {"$exists": "yes"}}""", "needs a boolean")
    rejected("""{"windowStartYear": {"$gt": "2020"}}""", "needs a number")
    rejected("""{"windowStartYear": "2020"}""", "expected number")
    rejected("""{"researcherId": 7}""", "expected string")
    rejected("""{"edgeIds": "ce1:x"}""", "accepts only $exists")
    rejected("""{"edgeIds": {"$in": ["ce1:x"]}}""", "accepts only $exists")
    rejected("""{"nickname": "x"}""", "unknown metadata key")
    rejected("""{"textS3Uri": "s3://x"}""", "non-filterable")
    rejected("""{"runId": {"$exists": true}}""", "non-filterable")
    rejected("""{"researcherId": """, "")
  }

  test("nesting depth and the constraint count are bounded") {
    val deep =
      (1 to 9).foldLeft("""{"researcherId": "a"}""")((acc, _) => """{"$and": [""" + acc + "]}")
    rejected(deep, "nesting deeper than 8")
    val many =
      (1 to 101).map(i => s"""{"researcherId": "r$i"}""").mkString("""{"$or": [""", ",", "]}")
    rejected(many, "101 constraints")
    val hundred =
      (1 to 100).map(i => s"""{"researcherId": "r$i"}""").mkString("""{"$or": [""", ",", "]}")
    ok(hundred)
  }

  test("fake evaluation: CLASSIC filters after top K, ENHANCED before") {
    val loaderOf = (mode: IndexMode) => {
      val store = new InMemoryVectorStore(mode)
      val objects = new scholarchain.storage.s3.InMemoryObjectStore
      val zones = scholarchain.storage.fixture.TestSupport.zones
      val l = new VectorLoader(
        store,
        objects,
        zones,
        G.VectorBucket,
        scholarchain.storage.fixture.TestSupport.timing().retrier
      )
      val spec = G.spec(VectorIndexKind.ResearcherProfile, mode = mode)
      // WO-7C-4: the loader is consume-only; provision the index and binding (test-only) first.
      scholarchain.storage.fixture.Provisioning.provision(store, objects, zones, spec)
      assert(l.load(spec, Vector(G.profileAlpha, G.profileBeta)).counts.created == 2)
      (l, spec)
    }
    val betaId = G.profileBeta.subjectIds.head
    val filter =
      Some(scholarchain.domain.Enc.obj("researcherId" -> scholarchain.domain.Enc.str(betaId)))
    val (enhancedLoader, enhancedSpec) = loaderOf(IndexMode.Enhanced)
    val (classicLoader, classicSpec) = loaderOf(IndexMode.Classic)
    // Query with alpha's own vector: alpha ranks first, so top-1 then filter leaves nothing.
    val q = G.profileAlpha.embedding
    assert(enhancedLoader.query(enhancedSpec, q, 1, filter).toOption.get.map(_.key).size == 1)
    assert(classicLoader.query(classicSpec, q, 1, filter).toOption.get.isEmpty)
    assert(classicLoader.query(classicSpec, q, 2, filter).toOption.get.size == 1)
    assert(classicLoader.query(classicSpec, q, 0, None).isLeft)
    assert(classicLoader.query(classicSpec, q, 10001, None).isLeft)
    assert(classicLoader.query(classicSpec, q.take(3), 1, None).isLeft)
  }
}
