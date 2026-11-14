package scholarchain.adversarial.storage

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*

// Adversarial S3 Vectors tests. Expectations come from modules/storage/STORAGE.md, section
// "S3 Vectors" (record-003 limits table, keys, filters, write path), and from record 003 rows for
// PutVectors, PutInputVector, metadata filtering, limitations and CreateIndex. Owner of any
// production defect these expose: storage-engineer.
class VectorStoreAdversarialSpec extends AnyFunSuite {

  private val VectorBucket = "adv-vector-bucket"
  private val pin = EmbeddingPin("adv-embedding-model-v1", "adv-embedding-config-v1")
  private val run = runId("vectors")
  private val win = window(2020, 2022)

  private def spec(
      kind: VectorIndexKind = VectorIndexKind.ResearcherProfile,
      name: String = "researcher-profile-v1",
      dim: Int = 8,
      metric: DistanceMetric = DistanceMetric.Cosine,
      embedding: EmbeddingPin = pin,
      mode: IndexMode = IndexMode.Classic
  ): VectorIndexSpec =
    VectorIndexSpec(
      kind,
      IndexDefinition(name, VectorLimits.DataType, dim, metric, MetadataSchema.NonFilterableKeys),
      embedding,
      mode
    )

  /** A non-zero vector of exactly representable float32 values. */
  private def vec(seed: Int, dim: Int = 8): Vector[Double] =
    (0 until dim).toVector.map(i => ((seed * 31 + i * 7) % 13 - 6).toDouble / 8.0 + 0.0625)

  private def profile(
      subject: ResearcherId,
      text: String = "adversarial profile text",
      embedding: Vector[Double] = vec(1),
      references: Option[Map[String, MetaValue]] = None,
      ordinal: Int = 0
  ): VectorDocument =
    VectorDocument(
      VectorIndexKind.ResearcherProfile,
      Vector(subject.value),
      win,
      ordinal,
      chunk(text + "|" + subject.value + "|" + ordinal),
      text,
      SourceType.Dblp,
      references.getOrElse(Map("researcherId" -> MetaValue.Str(subject.value))),
      run,
      embedding
    )

  /** The key format STORAGE.md publishes: `<documentType>|<subject>|<start>-<end>|<ordinal>`. */
  private def profileKey(subject: ResearcherId, ordinal: Int = 0): String =
    "researcher-profile|" + subject.value + "|2020-2022|" + ordinal

  /** Records the size and keys of every put and get, then forwards. */
  private final class RecordingVectors(inner: VectorStorePort) extends VectorStorePort {
    val puts: ArrayBuffer[Vector[String]] = ArrayBuffer.empty
    val gets: ArrayBuffer[Int] = ArrayBuffer.empty
    def createIndex(bucket: String, d: IndexDefinition) = inner.createIndex(bucket, d)
    def getIndex(bucket: String, name: String) = inner.getIndex(bucket, name)
    def putVectors(bucket: String, name: String, vs: Vector[VectorRecord]) = {
      puts += vs.map(_.key)
      inner.putVectors(bucket, name, vs)
    }
    def getVectors(bucket: String, name: String, keys: Vector[String]) = {
      gets += keys.size
      inner.getVectors(bucket, name, keys)
    }
    def queryVectors(
        bucket: String,
        name: String,
        q: Vector[Float],
        k: Int,
        f: Option[VectorFilter]
    ) = inner.queryVectors(bucket, name, q, k, f)
  }

  private final class Env(mode: IndexMode = IndexMode.Classic) {
    val time: Timing = timing()
    val objects = new InMemoryObjectStore()
    val store = new InMemoryVectorStore(mode)
    val port = new RecordingVectors(store)
    def loader(): VectorLoader = new VectorLoader(port, objects, zones, VectorBucket, time.retrier)

    // WO-7C-4 (E2, E7): the loader is consume-only, so each physical index is provisioned once,
    // test-side, on the RAW fakes, the first time a load names it. A later load of another spec
    // under an already provisioned name meets the ORIGINAL binding and index (the mismatch cases).
    private val provisioned = scala.collection.mutable.Set.empty[String]
    def ensure(s: VectorIndexSpec): Unit =
      if (provisioned.add(s.indexName))
        AdversarialProvisioning.provision(store, objects, zones, VectorBucket, s)
    def load(s: VectorIndexSpec, docs: Vector[VectorDocument]): VectorLoadReport = {
      ensure(s)
      loader().load(s, docs)
    }
    def stored(name: String = "researcher-profile-v1"): Vector[VectorRecord] =
      store.vectorsOf(VectorBucket, name)
    def textObjects: Vector[String] =
      objects.snapshot.map(_._1.key).filter(_.contains("/semantic-text/"))
  }

  private val r1 = researcher("vector-1")
  private val r2 = researcher("vector-2")
  private val r3 = researcher("vector-3")

  // ---- duplicate keys ---------------------------------------------------------------------------

  test("every document of a key that appears twice in one load is Rejected before any call") {
    val env = new Env()
    val a = profile(r1, text = "text a")
    val conflicting = profile(r1, text = "text b", embedding = vec(2))
    val identical = profile(r2)
    val other = profile(r3)
    val report = env.load(spec(), Vector(a, conflicting, identical, identical, other))
    val results = report.vectors
    assert(results.size == 5)
    assert(results.take(4).forall(r => isRejected(r.outcome) && r.attempts == 0), results)
    assert(results(4).key == profileKey(r3))
    assert(results(4).outcome == ItemOutcome.Created)
    assert(env.port.puts.flatten.toVector == Vector(profileKey(r3)))
    assert(env.stored().map(_.key) == Vector(profileKey(r3)))
    // STORAGE.md: duplicates are Rejected "before any call", so their texts are not written either.
    assert(env.textObjects.size == 1, env.textObjects)
  }

  test("a PutVectors request holding one key twice is refused whole and stores nothing") {
    val store = new InMemoryVectorStore(IndexMode.Classic)
    val d = spec().definition
    assert(store.createIndex(VectorBucket, d) == Right(CreateIndexOutcome.Created))
    val one = VectorRecord("k-1", vec(1).map(_.toFloat), Map.empty)
    val twin = VectorRecord("k-1", vec(2).map(_.toFloat), Map.empty)
    val other = VectorRecord("k-2", vec(3).map(_.toFloat), Map.empty)
    val result = store.putVectors(VectorBucket, d.indexName, Vector(one, other, twin))
    assert(result.left.map(_.failureClass) == Left(FailureClass.PermanentValidation))
    assert(store.vectorsOf(VectorBucket, d.indexName).isEmpty)
  }

  // ---- same key, conflicting content -------------------------------------------------------------

  test(
    "the same key with different content in a later load is a conflict and is never overwritten"
  ) {
    val env = new Env()
    val first = env.load(spec(), Vector(profile(r1)))
    assert(first.vectors.map(_.outcome) == Vector(ItemOutcome.Created))
    val before = env.stored()
    val putsBefore = env.store.putCallCount

    val changedVector = env.load(spec(), Vector(profile(r1, embedding = vec(9))))
    assert(isRejected(changedVector.vectors.head.outcome), changedVector.vectors)
    val changedText = env.load(spec(), Vector(profile(r1, text = "a different text")))
    assert(isRejected(changedText.vectors.head.outcome), changedText.vectors)

    assert(env.store.putCallCount == putsBefore)
    assert(env.stored().map(_.contentHash) == before.map(_.contentHash))
  }

  test("an identical replay by a fresh loader is Unchanged and issues no put") {
    val env = new Env()
    env.load(spec(), Vector(profile(r1), profile(r2)))
    val puts = env.store.putCallCount
    val replay = env.load(spec(), Vector(profile(r1), profile(r2)))
    assert(replay.vectors.map(_.outcome) == Vector(ItemOutcome.Unchanged, ItemOutcome.Unchanged))
    assert(replay.counts == WriteCounts(0, 2, 0, 0, 0))
    assert(env.store.putCallCount == puts)
  }

  // ---- model or configuration revision -----------------------------------------------------------

  test("another embedding model or configuration revision for an index is refused whole") {
    val env = new Env()
    env.load(spec(), Vector(profile(r1)))
    val before = env.stored()
    val puts = env.store.putCallCount

    val otherModel = spec(embedding = EmbeddingPin("adv-embedding-model-v2", pin.configRevision))
    val otherConfig = spec(embedding = EmbeddingPin(pin.model, "adv-embedding-config-v2"))
    Vector(otherModel, otherConfig).foreach { s =>
      val report = env.load(s, Vector(profile(r1), profile(r2)))
      assert(isRejected(report.binding.outcome), report.binding)
      assert(report.vectors.forall(r => isRejected(r.outcome)), report.vectors)
      assert(report.counts.created == 0)
    }
    assert(env.store.putCallCount == puts)
    assert(env.stored() == before)

    // The migration path is a rebuild into a new index version with its own binding.
    val rebuilt = spec(
      name = "researcher-profile-v2",
      embedding = EmbeddingPin("adv-embedding-model-v2", pin.configRevision)
    )
    val report = env.load(rebuilt, Vector(profile(r1), profile(r2)))
    assert(report.vectors.map(_.outcome) == Vector(ItemOutcome.Created, ItemOutcome.Created))
    assert(env.stored() == before)
  }

  test("a stored vector of another model under the same key is Rejected, not overwritten") {
    val env = new Env()
    env.load(spec(), Vector(profile(r1)))
    val original = env.stored().head
    val foreign = original.copy(metadata =
      original.metadata + ("embeddingModel" -> MetaValue.Str("foreign-model-v9"))
    )
    assert(env.store.putVectors(VectorBucket, "researcher-profile-v1", Vector(foreign)).isRight)
    val puts = env.store.putCallCount

    val report = env.load(spec(), Vector(profile(r1)))
    val outcome = report.vectors.head.outcome
    assert(isRejected(outcome), outcome)
    assert(rejectedReason(outcome).toLowerCase.contains("model"), outcome)
    assert(env.store.putCallCount == puts)
    assert(env.stored() == Vector(foreign))
  }

  // ---- dimension, NaN, Infinity, zero ------------------------------------------------------------

  test("a vector whose dimension differs from the index is Rejected before any put") {
    val env = new Env()
    val report =
      env
        .loader()
        .load(
          spec(),
          Vector(profile(r1, embedding = vec(1, 7)), profile(r2, embedding = vec(1, 9)))
        )
    assert(report.vectors.forall(r => isRejected(r.outcome) && r.attempts == 0), report.vectors)
    assert(env.port.puts.isEmpty)

    val store = new InMemoryVectorStore(IndexMode.Classic)
    store.createIndex(VectorBucket, spec().definition)
    val wrong = VectorRecord("k", vec(1, 7).map(_.toFloat), Map.empty)
    assert(store.putVectors(VectorBucket, "researcher-profile-v1", Vector(wrong)).isLeft)
    assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").isEmpty)
    assert(env.loader().query(spec(), vec(1, 9), 5, None).isLeft)
  }

  test("NaN, +Infinity, -Infinity and float32 overflow are refused for every metric") {
    val bad = Vector(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, Double.MaxValue)
    Vector(DistanceMetric.Cosine, DistanceMetric.Euclidean).foreach { metric =>
      val s = spec(metric = metric)
      bad.foreach { v =>
        val values = vec(1).updated(3, v)
        assert(VectorChecks.data(values, s.definition).isLeft, (metric, v))
        val env = new Env()
        val report = env.load(s, Vector(profile(r1, embedding = values)))
        assert(isRejected(report.vectors.head.outcome), (metric, v, report.vectors))
        assert(env.port.puts.isEmpty)
        assert(env.loader().query(s, values, 3, None).isLeft, (metric, v))
      }
    }
    val store = new InMemoryVectorStore(IndexMode.Classic)
    store.createIndex(VectorBucket, spec().definition)
    Vector(Float.NaN, Float.PositiveInfinity, Float.NegativeInfinity).foreach { f =>
      val r = VectorRecord("k", vec(1).map(_.toFloat).updated(0, f), Map.empty)
      assert(store.putVectors(VectorBucket, "researcher-profile-v1", Vector(r)).isLeft, f)
    }
    assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").isEmpty)
  }

  test("an all-zero vector is refused under cosine, including -0.0 and float32 underflow") {
    val zeros = Vector.fill(8)(0.0)
    val negativeZeros = Vector.fill(8)(-0.0)
    val underflow = Vector.fill(8)(1e-50)
    Vector(zeros, negativeZeros, underflow).foreach { values =>
      val env = new Env()
      val report = env.load(spec(), Vector(profile(r1, embedding = values)))
      assert(isRejected(report.vectors.head.outcome), (values, report.vectors))
      assert(env.port.puts.isEmpty)
      assert(env.loader().query(spec(), values, 3, None).isLeft)
    }
    // Record 003 states the all-zero rule for cosine only, so euclidean accepts it.
    val env = new Env()
    val euclid = spec(name = "researcher-profile-euclid-v1", metric = DistanceMetric.Euclidean)
    val report = env.load(euclid, Vector(profile(r1, embedding = zeros)))
    assert(report.vectors.map(_.outcome) == Vector(ItemOutcome.Created))
  }

  // ---- metadata ---------------------------------------------------------------------------------

  test("documents missing required metadata are Rejected while a complete one is stored") {
    val env = new Env()
    val missing = profile(r1, references = Some(Map.empty))
    val complete = profile(r2)
    val report = env.load(spec(), Vector(missing, complete))
    assert(isRejected(report.vectors(0).outcome), report.vectors)
    assert(report.vectors(1).outcome == ItemOutcome.Created)

    val pathSpec = spec(kind = VectorIndexKind.CollaborationPath, name = "collaboration-path-v1")
    def path(refs: Map[String, MetaValue], seed: String) =
      VectorDocument(
        VectorIndexKind.CollaborationPath,
        Vector(r1.value, r2.value),
        win,
        0,
        chunk(seed),
        "path text " + seed,
        SourceType.Dblp,
        refs,
        run,
        vec(4)
      )
    val full = Map(
      "startResearcherId" -> MetaValue.Str(r1.value),
      "endResearcherId" -> MetaValue.Str(r2.value),
      "pathLength" -> MetaValue.num(1),
      "edgeIds" -> MetaValue.StrList(Vector("ce1:" + hex32("adv-edge")))
    )
    Vector("edgeIds", "pathLength", "startResearcherId").foreach { dropped =>
      val r = new Env().load(pathSpec, Vector(path(full - dropped, dropped)))
      assert(isRejected(r.vectors.head.outcome), (dropped, r.vectors))
    }
    val good = new Env().load(pathSpec, Vector(path(full, "full")))
    assert(good.vectors.map(_.outcome) == Vector(ItemOutcome.Created), good.vectors)

    val topicSpec =
      spec(kind = VectorIndexKind.TopicInstitutionSummary, name = "topic-institution-summary-v1")
    val topic = "sct1:" + hex32("adv-topic")
    def summary(refs: Map[String, MetaValue]) =
      VectorDocument(
        VectorIndexKind.TopicInstitutionSummary,
        Vector(topic),
        win,
        0,
        chunk("summary" + refs.size),
        "summary text",
        SourceType.Dblp,
        refs,
        run,
        vec(5)
      )
    val neither = new Env().load(topicSpec, Vector(summary(Map.empty)))
    assert(isRejected(neither.vectors.head.outcome), neither.vectors)
    val withTopic =
      new Env().load(topicSpec, Vector(summary(Map("topicId" -> MetaValue.Str(topic)))))
    assert(withTopic.vectors.map(_.outcome) == Vector(ItemOutcome.Created), withTopic.vectors)
  }

  test("oversized filterable metadata is Rejected by the loader before any put") {
    val env = new Env()
    val big = profile(
      r1,
      references = Some(
        Map("researcherId" -> MetaValue.Str(r1.value), "topicId" -> MetaValue.Str("t" * 2100))
      )
    )
    val small = profile(
      r2,
      references = Some(
        Map("researcherId" -> MetaValue.Str(r2.value), "topicId" -> MetaValue.Str("sct1:x"))
      )
    )
    val report = env.load(spec(), Vector(big, small))
    assert(isRejected(report.vectors(0).outcome), report.vectors)
    assert(report.vectors(1).outcome == ItemOutcome.Created, report.vectors)
    assert(env.port.puts.flatten.toVector == Vector(profileKey(r2)))
  }

  private def freshStore(): InMemoryVectorStore = {
    val store = new InMemoryVectorStore(IndexMode.Classic)
    assert(store.createIndex(VectorBucket, spec().definition) == Right(CreateIndexOutcome.Created))
    store
  }

  private def putOne(store: InMemoryVectorStore, metadata: Map[String, MetaValue]) =
    store.putVectors(
      VectorBucket,
      "researcher-profile-v1",
      Vector(VectorRecord("meta-key", vec(1).map(_.toFloat), metadata))
    )

  test(
    "under storage's ASSUMED byte accounting, the filterable 2 KB, total 40 KB and 50-key metadata limits hold at their boundaries"
  ) {
    // What this pins (record 019, R2 weakness b): the 2048/40960 byte limits and the 50-key limit
    // are record 003 values, but the boundary arithmetic below (key UTF-8 bytes plus value UTF-8
    // bytes, KB = 1024) is storage's own ASSUMPTION, "not in record 003" (STORAGE.md "Record-003
    // limits enforced", ASSUMPTIONS paragraph). So the at-limit and one-over cases test the local
    // fake and validator against that assumption only; they say nothing about how S3 Vectors itself
    // counts metadata bytes. Only the 50/51-key cases are independent of the assumption.
    val filterableAtLimit = Map("documentType" -> MetaValue.Str("d" * (2048 - 12)))
    val filterableOver = Map("documentType" -> MetaValue.Str("d" * (2048 - 12 + 1)))
    // chunkId is non-filterable: 40 KB of it is legal although it is far over 2 KB.
    val totalAtLimit = Map("chunkId" -> MetaValue.Str("c" * (40960 - 7)))
    val totalOver = Map("chunkId" -> MetaValue.Str("c" * (40960 - 7 + 1)))
    val mixedOver = Map(
      "documentType" -> MetaValue.Str("d" * 1000),
      "chunkId" -> MetaValue.Str("c" * (40960 - 7 - 1000))
    )
    val keys50 = (0 until 50).map(i => f"k$i%02d" -> MetaValue.Bool(true)).toMap
    val keys51 = (0 until 51).map(i => f"k$i%02d" -> MetaValue.Bool(true)).toMap

    Vector(filterableAtLimit, totalAtLimit, keys50).foreach { m =>
      val store = freshStore()
      assert(putOne(store, m).isRight, m.keys)
      assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").size == 1)
    }
    Vector(filterableOver, totalOver, mixedOver, keys51).foreach { m =>
      val store = freshStore()
      val result = putOne(store, m)
      assert(result.left.map(_.failureClass) == Left(FailureClass.PermanentValidation), m.keys)
      assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").isEmpty)
    }
  }

  test("metadata keys outside the contract are Rejected by the loader") {
    val env = new Env()
    val extra = profile(
      r1,
      references = Some(
        Map("researcherId" -> MetaValue.Str(r1.value), "venueId" -> MetaValue.Str("scv1:x"))
      )
    )
    val overlap = profile(
      r2,
      references = Some(
        Map("researcherId" -> MetaValue.Str(r2.value), "runId" -> MetaValue.Str("forged"))
      )
    )
    val report = env.load(spec(), Vector(extra, overlap))
    assert(report.vectors.forall(r => isRejected(r.outcome)), report.vectors)
    assert(env.port.puts.isEmpty)
  }

  // ---- request sizes ----------------------------------------------------------------------------

  test("a PutVectors request holds 1 to 500 vectors") {
    def records(n: Int) =
      (0 until n).toVector.map(i => VectorRecord("bulk-" + i, vec(i).map(_.toFloat), Map.empty))
    val store = freshStore()
    Vector(0, 501).foreach { n =>
      val result = store.putVectors(VectorBucket, "researcher-profile-v1", records(n))
      assert(result.left.map(_.failureClass) == Left(FailureClass.PermanentValidation), n)
    }
    assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").isEmpty)
    assert(store.putVectors(VectorBucket, "researcher-profile-v1", records(500)).isRight)
    assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").size == 500)
  }

  test("a load of 501 documents is split into puts of at most 500 and reads of at most 100") {
    val env = new Env()
    val docs = (0 until 501).toVector.map(i =>
      profile(researcher("bulk-" + i), text = "bulk text " + i, embedding = vec(i))
    )
    val report = env.load(spec(), docs)
    assert(report.counts == WriteCounts(501, 0, 0, 0, 0), report.counts)
    assert(env.port.puts.nonEmpty && env.port.puts.forall(p => p.nonEmpty && p.size <= 500))
    assert(env.port.puts.map(_.size).sum == 501)
    assert(env.port.gets.forall(n => n >= 1 && n <= 100), env.port.gets)
    assert(env.stored().size == 501)
  }

  // ---- keys -------------------------------------------------------------------------------------

  test("vector keys are 1 to 1024 characters of well-formed text") {
    assert(VectorChecks.keyProblem("").isDefined)
    assert(VectorChecks.keyProblem("k").isEmpty)
    assert(VectorChecks.keyProblem("k" * 1024).isEmpty)
    assert(VectorChecks.keyProblem("k" * 1025).isDefined)
    assert(VectorChecks.keyProblem("ab\uD800cd").isDefined)

    val store = freshStore()
    def put(key: String) =
      store.putVectors(
        VectorBucket,
        "researcher-profile-v1",
        Vector(VectorRecord(key, vec(1).map(_.toFloat), Map.empty))
      )
    assert(put("").isLeft)
    assert(put("k" * 1025).isLeft)
    assert(store.vectorsOf(VectorBucket, "researcher-profile-v1").isEmpty)
    assert(put("k" * 1024).isRight)
  }

  // ---- filters ----------------------------------------------------------------------------------

  private val classic = spec()
  private val enhanced = spec(mode = IndexMode.Enhanced)
  private val pathSpec =
    spec(kind = VectorIndexKind.CollaborationPath, name = "collaboration-path-v1")

  private def parse(text: String, s: VectorIndexSpec = classic) = VectorFilters.parseText(text, s)

  test("$startsWith is accepted only on an index declared ENHANCED") {
    val f = """{"documentType":{"$startsWith":"research"}}"""
    val nested = """{"$and":[{"windowStartYear":2020},{"researcherId":{"$startsWith":"scr1"}}]}"""
    assert(parse(f, classic).isLeft)
    assert(parse(nested, classic).isLeft)
    assert(parse(f, enhanced).isRight)
    assert(parse(nested, enhanced).isRight)
    assert(parse("""{"documentType":{"$startsWith":5}}""", enhanced).isLeft)
    assert(parse("""{"windowStartYear":{"$startsWith":"20"}}""", enhanced).isLeft)

    val store = freshStore()
    val q = store.queryVectors(
      VectorBucket,
      "researcher-profile-v1",
      vec(1).map(_.toFloat),
      3,
      Some(VectorFilter.Compare("documentType", "$startsWith", MetaValue.Str("r")))
    )
    assert(q.left.map(_.failureClass) == Left(FailureClass.PermanentValidation))
  }

  test("empty $and, $or, $in and $nin are refused") {
    Vector(
      """{"$and":[]}""",
      """{"$or":[]}""",
      """{"researcherId":{"$in":[]}}""",
      """{"researcherId":{"$nin":[]}}"""
    ).foreach(f => assert(parse(f).isLeft, f))
  }

  test("wrong operand types are refused") {
    Vector(
      """{"windowStartYear":{"$gt":"2020"}}""",
      """{"documentType":{"$gt":5}}""",
      """{"documentType":{"$lte":"z"}}""",
      """{"documentType":{"$eq":5}}""",
      """{"documentType":5}""",
      """{"windowStartYear":"2020"}""",
      """{"sourceDataset":true}""",
      """{"documentType":null}""",
      """{"documentType":{"$eq":null}}""",
      """{"documentType":{"$ne":["a"]}}""",
      """{"documentType":{"$in":"a"}}""",
      """{"documentType":{"$in":["a",{"x":1}]}}""",
      """{"documentType":{"$in":["a",null]}}""",
      """{"windowStartYear":{"$in":[2020,"2021"]}}""",
      """{"documentType":{"$exists":"true"}}""",
      """{"documentType":{"$exists":1}}""",
      """{"$and":{"documentType":"a"}}""",
      """{"$or":"x"}""",
      """{"$and":[5]}"""
    ).foreach(f => assert(parse(f).isLeft, f))
    assert(parse("""{"edgeIds":{"$eq":"x"}}""", pathSpec).isLeft)
    assert(parse("""{"edgeIds":"x"}""", pathSpec).isLeft)
    assert(parse("""{"edgeIds":{"$in":["x"]}}""", pathSpec).isLeft)
    assert(parse("""{"edgeIds":{"$exists":true}}""", pathSpec).isRight)
  }

  test("malformed, unsupported and non-filterable filters are refused") {
    Vector(
      "{",
      """{"documentType":"a",}""",
      "[]",
      "\"documentType\"",
      "{}",
      """{"documentType":{}}""",
      """{"documentType":{"$regex":"a"}}""",
      """{"$not":{"documentType":"a"}}""",
      """{"$nor":[{"documentType":"a"}]}""",
      """{"documentType":{"$eq":"a","$ne":"b"}}""",
      """{"documentType":"a","sourceDataset":"DBLP"}""",
      """{"textHash":"sha256:00"}""",
      """{"runId":{"$exists":true}}""",
      """{"noSuchKey":"a"}"""
    ).foreach(f => assert(parse(f).isLeft, f))
  }

  test("valid filters parse, and filters are bounded in constraints and depth") {
    Vector(
      """{"documentType":"researcher-profile"}""",
      """{"windowStartYear":{"$gte":2020}}""",
      """{"$or":[{"researcherId":{"$in":["a","b"]}},{"sourceDataset":{"$ne":"DBLP"}}]}""",
      """{"topicId":{"$exists":false}}""",
      """{"$and":[{"windowStartYear":{"$lte":2022}},{"windowEndYear":{"$gt":2019}}]}"""
    ).foreach(f => assert(parse(f).isRight, f))

    def and(n: Int) =
      (0 until n)
        .map(i => s"""{"windowStartYear":{"$$ne":${1000 + i}}}""")
        .mkString(
          """{"$and":[""",
          ",",
          "]}"
        )
    assert(parse(and(100)).isRight)
    assert(parse(and(101)).isLeft)

    def nest(depth: Int): String =
      if (depth == 0) """{"documentType":"a"}""" else """{"$and":[""" + nest(depth - 1) + "]}"
    assert(parse(nest(1)).isRight)
    assert(parse(nest(20)).isLeft)
  }

  test("query topK is bounded to 1 to 10,000") {
    val env = new Env()
    env.load(spec(), Vector(profile(r1)))
    assert(env.loader().query(spec(), vec(1), 0, None).isLeft)
    assert(env.loader().query(spec(), vec(1), 10001, None).isLeft)
    assert(env.loader().query(spec(), vec(1), 10000, None).map(_.size) == Right(1))
    val store = freshStore()
    Vector(0, 10001).foreach { k =>
      assert(
        store
          .queryVectors(VectorBucket, "researcher-profile-v1", vec(1).map(_.toFloat), k, None)
          .isLeft,
        k
      )
    }
  }

  test("a stored vector resolves to text whose hash it pins, and a tampered text is refused") {
    val env = new Env()
    env.load(spec(), Vector(profile(r1, text = "the authoritative text")))
    val stored = env.stored().head
    assert(env.loader().resolveText(stored) == Right("the authoritative text"))
    val textKey = env.textObjects.head
    env.objects.replaceOutOfBand(ObjectRef(Bucket, textKey), ByteContent.utf8("tampered"))
    assert(env.loader().resolveText(stored).isLeft)
  }
}
