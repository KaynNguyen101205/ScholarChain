package scholarchain.storage.vectors

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.Provisioning
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.*

/** Bounded local vector loads. Every load uses a FRESH loader over the retained fakes. */
class VectorLoaderSpec extends AnyFunSuite {

  private final case class Backend(vectors: InMemoryVectorStore, objects: InMemoryObjectStore)

  /** Fake backends with the profile index provisioned (test-only P12/P14 stand-in, WO-7C-4): the
    * loader is consume-only and never creates an index or writes a binding.
    */
  private def backend(mode: IndexMode = IndexMode.Classic, provisioned: Boolean = true) = {
    val b = Backend(new InMemoryVectorStore(mode), new InMemoryObjectStore)
    if (provisioned) Provisioning.provision(b.vectors, b.objects, TestSupport.zones, profile)
    b
  }

  /** Counts `createIndex` calls at method entry; everything else passes through. */
  private final class CountingVectors(u: VectorStorePort) extends VectorStorePort {
    var creates = 0
    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = {
      creates += 1
      u.createIndex(bucket, definition)
    }
    def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]] =
      u.getIndex(bucket, indexName)
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] = u.putVectors(bucket, indexName, vectors)
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] = u.getVectors(bucket, indexName, keys)
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] =
      u.queryVectors(bucket, indexName, query, topK, filter)
  }

  private def bindingWrites(b: Backend): Int =
    b.objects.persistOrder.count(_.key.contains("vector-index-bindings/"))

  private def loader(b: Backend, maxAttempts: Int = 4) =
    new VectorLoader(
      b.vectors,
      b.objects,
      TestSupport.zones,
      G.VectorBucket,
      TestSupport.timing(maxAttempts = maxAttempts).retrier
    )

  private val profile = G.spec(VectorIndexKind.ResearcherProfile)
  private val docs = Vector(G.profileAlpha, G.profileBeta)

  private def stored(b: Backend) = b.vectors.vectorsOf(G.VectorBucket, profile.indexName)

  test("golden examples: the index binding and one stored vector record") {
    val b = backend()
    val l = loader(b)
    assert(l.load(profile, docs).counts.created == 2)
    val record = stored(b).find(_.key.contains(G.profileAlpha.subjectIds.head)).get
    val wire = Enc.obj(
      "indexName" -> Enc.str(profile.indexName),
      "key" -> Enc.str(record.key),
      "data" -> Enc.array(record.data)(f => Enc.dbl(f.toDouble)),
      "metadata" -> MetadataSchema.toWire(record.metadata)
    )
    val mismatches = TestSupport.goldenMismatch(
      "phase7a/golden/vectors/index-binding.researcher-profile-v1.json",
      l.bindingBytes(profile).decodeUtf8.toOption.get
    ) ++ TestSupport.goldenMismatch(
      "phase7a/golden/vectors/vector-record.researcher-profile-v1.json",
      CanonicalJson.pretty(wire)
    )
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test("a clean load writes text first, then vectors; an identical repeat is Unchanged") {
    val b = backend()
    val first = loader(b).load(profile, docs)
    assert(first.counts == WriteCounts(2, 0, 0, 0, 0))
    assert(first.textCounts == WriteCounts(2, 0, 0, 0, 0))
    // WO-7C-4: the binding and the index are read, never written: Unchanged on every load.
    assert(
      first.binding.outcome == ItemOutcome.Unchanged && first.index.outcome == ItemOutcome.Unchanged
    )
    val before = stored(b)
    val again = loader(b).load(profile, docs)
    assert(again.counts == WriteCounts(0, 2, 0, 0, 0))
    assert(again.textCounts == WriteCounts(0, 2, 0, 0, 0))
    assert(
      again.binding.outcome == ItemOutcome.Unchanged && again.index.outcome == ItemOutcome.Unchanged
    )
    assert(stored(b) == before)
    assert(b.vectors.putCallCount == 1)
  }

  test("every stored vector resolves to its authoritative text in ordinary S3 by hash") {
    val b = backend()
    val l = loader(b)
    l.load(profile, docs)
    stored(b).foreach { r =>
      val text = l.resolveText(r).fold(e => fail(e), identity)
      assert(docs.exists(_.text == text))
    }
    val r = stored(b).head
    val uri = r.metadata("textS3Uri").asInstanceOf[MetaValue.Str].value
    val ref = ObjectRef(
      uri.stripPrefix("s3://").takeWhile(_ != '/'),
      uri.stripPrefix("s3://").dropWhile(_ != '/').drop(1)
    )
    b.objects.replaceOutOfBand(ref, ByteContent.utf8("tampered"))
    assert(l.resolveText(r).left.toOption.get.contains("text hash mismatch"))
  }

  test("a later run with identical text and embedding under the same key is a conflict (P8-12)") {
    val b = backend()
    assert(loader(b).load(profile, docs).counts == WriteCounts(2, 0, 0, 0, 0))
    val before = stored(b)
    val run2 = RunId
      .format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-2")).take(RunId.ByteLength))
      .toOption
      .get
    val r = loader(b).load(profile, docs.map(_.copy(runId = run2)))
    assert(r.counts == WriteCounts(0, 0, 2, 0, 0))
    assert(r.textCounts == WriteCounts(0, 2, 0, 0, 0), "the run-independent text is unchanged")
    assert(stored(b) == before, "the first run's vectors stay")
  }

  test("conflicting content under an existing key is rejected and the stored vector is kept") {
    val b = backend()
    loader(b).load(profile, docs)
    val before = stored(b)
    val changed = G.profileAlpha.copy(embedding = G.profileAlpha.embedding.map(_ * 0.5))
    val r = loader(b).load(profile, Vector(changed))
    assert(r.counts == WriteCounts(0, 0, 1, 0, 0))
    assert(r.vectors.head.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("conflict:"))
    assert(stored(b) == before)
  }

  test(
    "a different embedding model or configuration is rejected for the index; rebuild is the path"
  ) {
    val b = backend()
    loader(b).load(profile, docs)
    val before = stored(b)
    val v2 = G.spec(
      VectorIndexKind.ResearcherProfile,
      embedding = EmbeddingPin(G.EmbeddingModel, "synthetic-embedding-config-v2")
    )
    val r = loader(b).load(v2, docs)
    assert(
      r.binding.outcome
        .asInstanceOf[ItemOutcome.Rejected]
        .reason
        .contains("rebuild into a new index version")
    )
    assert(r.counts == WriteCounts(0, 0, 2, 0, 0))
    assert(stored(b) == before)
    // The migration path: the same pin under a new, separately provisioned index version loads
    // cleanly beside the old one.
    val rebuilt = v2.copy(definition = v2.definition.copy(indexName = "researcher-profile-v2"))
    Provisioning.provision(b.vectors, b.objects, TestSupport.zones, rebuilt)
    assert(loader(b).load(rebuilt, docs).counts == WriteCounts(2, 0, 0, 0, 0))
    assert(stored(b) == before)
  }

  test("a stored vector of another model under the same key is rejected as a model mismatch") {
    val b = backend()
    val l = loader(b)
    l.load(profile, Vector(G.profileBeta))
    val alien = l.record(profile, G.profileAlpha).toOption.get
    val other =
      alien.copy(metadata = alien.metadata + ("embeddingModel" -> MetaValue.Str("other-model")))
    assert(b.vectors.putVectors(G.VectorBucket, profile.indexName, Vector(other)).isRight)
    val r = loader(b).load(profile, docs)
    assert(
      r.vectors.head.outcome
        .asInstanceOf[ItemOutcome.Rejected]
        .reason
        .startsWith("model revision mismatch")
    )
    assert(r.vectors(1).outcome == ItemOutcome.Unchanged)
  }

  test("duplicate keys in one load are rejected before any call") {
    val b = backend()
    val r = loader(b).load(
      profile,
      Vector(
        G.profileAlpha,
        G.profileAlpha.copy(text = G.profileAlpha.text + " Again."),
        G.profileBeta
      )
    )
    assert(
      r.vectors
        .take(2)
        .forall(
          _.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("duplicate vector key")
        )
    )
    assert(r.counts == WriteCounts(1, 0, 2, 0, 0))
    assert(stored(b).size == 1)
  }

  test("invalid documents are rejected and valid ones in the same load still land") {
    val b = backend()
    val bad = G.profileBeta.copy(embedding = Vector.fill(8)(0.0))
    val r = loader(b).load(profile, Vector(G.profileAlpha, bad))
    assert(r.counts == WriteCounts(1, 0, 1, 0, 0))
    assert(r.texts.size == 1)
  }

  test("a persisted put with a lost acknowledgement resolves as Unchanged by reading back") {
    val b = backend()
    b.vectors.faults.inject("vectors.put", Fault.LoseAcknowledgement)()
    val r = loader(b).load(profile, docs)
    assert(r.counts == WriteCounts(0, 2, 0, 2, 0))
    assert(r.vectors.forall(_.attempts == 2))
    assert(b.vectors.putCallCount == 1)
    assert(stored(b).size == 2)
  }

  test("a batch interrupted after one vector is recovered by a fresh loader") {
    val b = backend()
    b.vectors.faults.crashAfterPersists(1)
    assertThrows[SimulatedCrash](loader(b).load(profile, docs))
    assert(stored(b).size == 1)
    b.vectors.faults.clear()
    val recovery = loader(b).load(profile, docs)
    assert(recovery.counts == WriteCounts(1, 1, 0, 0, 0))
    val replay = loader(b).load(profile, docs)
    assert(replay.counts == WriteCounts(0, 2, 0, 0, 0))
  }

  test(
    "transient put failures past the bound fail the vectors; their text stays harmlessly stored"
  ) {
    val b = backend()
    b.vectors.faults.inject("vectors.put", Fault.FailBefore(FailureClass.Throttled), times = 10)()
    val r = loader(b, maxAttempts = 3).load(profile, docs)
    assert(r.counts == WriteCounts(0, 0, 0, 4, 2))
    assert(stored(b).isEmpty)
    assert(r.textCounts.created == 2)
  }

  test("E7 a direct load never writes a binding and never calls createIndex") {
    val b = backend()
    val counting = new CountingVectors(b.vectors)
    val before = bindingWrites(b)
    val l = new VectorLoader(
      counting,
      b.objects,
      TestSupport.zones,
      G.VectorBucket,
      TestSupport.timing().retrier
    )
    assert(l.load(profile, docs).counts == WriteCounts(2, 0, 0, 0, 0))
    assert(l.load(profile, docs).counts == WriteCounts(0, 2, 0, 0, 0))
    assert(counting.creates == 0)
    assert(bindingWrites(b) == before)
  }

  test("E7 a missing index or binding refuses the load, with no fallback to creation") {
    val zones = TestSupport.zones
    // Nothing provisioned: the binding is missing; nothing is created or written.
    val none = backend(provisioned = false)
    val c1 = new CountingVectors(none.vectors)
    val l1 = new VectorLoader(c1, none.objects, zones, G.VectorBucket, TestSupport.timing().retrier)
    val r1 = l1.load(profile, docs)
    assert(r1.binding.outcome.asInstanceOf[ItemOutcome.Rejected].reason.contains("no binding v2"))
    assert(r1.counts == WriteCounts(0, 0, 2, 0, 0))
    assert(c1.creates == 0 && none.vectors.indexNames(G.VectorBucket).isEmpty)
    assert(none.objects.putCallCount == 0)

    // A binding without its index (the index disappeared): Rejected, never recreated.
    val gone = backend(provisioned = false)
    Provisioning.publishBinding(gone.objects, zones, Provisioning.binding(profile))
    val c2 = new CountingVectors(gone.vectors)
    val l2 = new VectorLoader(c2, gone.objects, zones, G.VectorBucket, TestSupport.timing().retrier)
    val r2 = l2.load(profile, docs)
    assert(r2.index.outcome.asInstanceOf[ItemOutcome.Rejected].reason.contains("never creates"))
    assert(r2.counts == WriteCounts(0, 0, 2, 0, 0))
    assert(c2.creates == 0 && gone.vectors.indexNames(G.VectorBucket).isEmpty)

    // A legacy v1 binding is not accepted on the release path.
    val legacy = backend(provisioned = false)
    Provisioning.createIndex(legacy.vectors, profile.definition, G.VectorBucket)
    Provisioning.publishBytes(
      legacy.objects,
      IndexBinding.ref(zones, G.VectorBucket, profile.indexName),
      loader(legacy).bindingBytes(profile)
    )
    val r3 = loader(legacy).load(profile, docs)
    assert(r3.binding.outcome.asInstanceOf[ItemOutcome.Rejected].reason.contains("not a valid v2"))
    assert(stored(legacy).isEmpty)
  }

  test("binding v2 renders canonically and the reader refuses anything else") {
    val b = Provisioning.binding(profile)
    val text = b.bytes.decodeUtf8.toOption.get
    assert(text.startsWith("{\n  \"bucket\": \"" + G.VectorBucket + "\",\n"))
    assert(text.contains("\"schemaVersion\": \"storage-vector-index-binding-v2\""))
    assert(IndexBinding.parse(b.bytes) == Right(b))
    // Non-canonical but equivalent bytes (compact JSON) are refused.
    assert(IndexBinding.parse(ByteContent.utf8(CanonicalJson.render(b.wire))).isLeft)
    // A bad fingerprint, an unknown field and V0/V1 locations.
    val bad = b.copy(modelFingerprint = "efp1-XYZ")
    assert(IndexBinding.parse(bad.bytes).left.toOption.get.exists(_.contains("modelFingerprint")))
    assert(
      IndexBinding.relativeKey(G.VectorBucket, "researcher-profile-v1") !=
        IndexBinding.relativeKey(G.VectorBucket, "researcher-profile-v2")
    )
  }

  test("a large load is split into puts of at most 500 vectors") {
    val b = backend()
    val many = (0 until 1001).toVector.map(i =>
      G.profileAlpha.copy(
        subjectIds = Vector("scr1:" + f"$i%032x"),
        references = Map("researcherId" -> MetaValue.Str("scr1:" + f"$i%032x")),
        text = G.profileAlpha.text + " Copy " + i + ".",
        embedding = G.profileAlpha.embedding.updated(0, (i % 7 + 1) / 8.0)
      )
    )
    val r = loader(b).load(profile, many)
    assert(r.counts.created == 1001)
    assert(b.vectors.putCallCount == 3)
  }
}
