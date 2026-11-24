package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*

// Adversarial bounded-retry and lost-acknowledgement tests, all on a manual clock with a recording
// sleeper: no test sleeps. Expectations come from modules/storage/STORAGE.md, sections "Write
// outcomes and counts" and "Failure classes and bounded retry", and the per-store lost
// acknowledgement rows. Owner of any production defect these expose: storage-engineer.
class RetryAdversarialSpec extends AnyFunSuite {

  private def always(f: StoreFailure): Int => Either[StoreFailure, Int] = _ => Left(f)

  test("retries stop at maxAttempts with the documented exponential, capped, jitter-free delays") {
    val t = timing(maxAttempts = 6, initialBackoffMillis = 100L, maxBackoffMillis = 250L)
    var seen = Vector.empty[Int]
    val result = t.retrier.run { n => seen :+= n; Left(StoreFailure.transient("down")) }
    assert(result.attempts == 6)
    assert(seen == Vector(1, 2, 3, 4, 5, 6))
    assert(result.stopReason.contains(StopReason.AttemptsExhausted))
    assert(result.failures.size == 6)
    assert(t.sleeper.sleeps == Vector(100L, 200L, 250L, 250L, 250L))
    assert(t.clock.nowMillis() - StartMillis == 1050L)
  }

  test("every retryable class is retried to the bound") {
    Vector(
      StoreFailure.transient("t"),
      StoreFailure.throttled("x"),
      StoreFailure.unknownOutcome("u")
    ).foreach { f =>
      val t = timing(maxAttempts = 3)
      val result = t.retrier.run(always(f))
      assert(result.attempts == 3 && result.stopReason.contains(StopReason.AttemptsExhausted), f)
    }
  }

  test("retries stop before a backoff that would end after maxElapsedMillis") {
    // Delays 100 then 200: the second ends exactly at 300, which is allowed; the third (400) is not.
    val exact = timing(maxAttempts = 50, maxElapsedMillis = 300L)
    val r1 = exact.retrier.run(always(StoreFailure.transient("down")))
    assert(r1.attempts == 3 && r1.stopReason.contains(StopReason.ElapsedExhausted))
    assert(exact.sleeper.sleeps == Vector(100L, 200L))

    val tight = timing(maxAttempts = 50, maxElapsedMillis = 299L)
    val r2 = tight.retrier.run(always(StoreFailure.transient("down")))
    assert(r2.attempts == 2 && r2.stopReason.contains(StopReason.ElapsedExhausted))
    assert(tight.sleeper.sleeps == Vector(100L))

    val none = timing(maxAttempts = 50, maxElapsedMillis = 0L)
    val r3 = none.retrier.run(always(StoreFailure.transient("down")))
    assert(r3.attempts == 1 && none.sleeper.sleeps.isEmpty)
  }

  test("time spent inside an attempt counts toward the elapsed bound") {
    val t = timing(maxAttempts = 50, maxElapsedMillis = 500L)
    val result = t.retrier.run { _ =>
      t.clock.advance(250L)
      Left(StoreFailure.transient("slow"))
    }
    // Attempt 1 ends at 250, +100 backoff = 350; attempt 2 ends at 600 > 500 before any backoff.
    assert(result.attempts == 2, result)
    assert(result.stopReason.contains(StopReason.ElapsedExhausted))
    assert(t.sleeper.sleeps == Vector(100L))
  }

  test("a permanent validation failure is never retried, even after retryable failures") {
    val t = timing(maxAttempts = 10)
    val first = t.retrier.run(always(StoreFailure.permanent("bad request")))
    assert(first.attempts == 1 && first.stopReason.contains(StopReason.Permanent))
    assert(t.sleeper.sleeps.isEmpty)

    val t2 = timing(maxAttempts = 10)
    val mixed = t2.retrier.run { n =>
      if (n < 3) Left(StoreFailure.throttled("slow down")) else Left(StoreFailure.permanent("bad"))
    }
    assert(mixed.attempts == 3 && mixed.stopReason.contains(StopReason.Permanent))
    assert(t2.sleeper.sleeps == Vector(100L, 200L))
  }

  test("an invalid retry policy is refused") {
    assert(RetryPolicy.create(0, 1000L, 100L, 1000L).isLeft)
    assert(RetryPolicy.create(3, -1L, 100L, 1000L).isLeft)
    assert(RetryPolicy.create(3, 1000L, -1L, 1000L).isLeft)
    assert(RetryPolicy.create(3, 1000L, 500L, 100L).isLeft)
  }

  // ---- through the stores --------------------------------------------------------------------------

  private val target = ref(LogicalZone.Curated, "retry/object")

  test("S3 writes: retryable failures end Failed at the bound, permanent ones Rejected at once") {
    val faults = new FaultInjector
    val store = new InMemoryObjectStore(faults)
    val t = timing(maxAttempts = 4)
    faults.inject("s3.put", Fault.FailBefore(FailureClass.Transient), times = 100)()
    val failed = new ImmutableObjectWriter(store, t.retrier).write(target, ByteContent.utf8("x"))
    assert(isFailed(failed.outcome) && failed.attempts == 4, failed)
    assert(WriteCounts.of(Vector(failed)) == WriteCounts(0, 0, 0, 3, 1))
    assert(store.snapshot.isEmpty)

    faults.clear()
    val t2 = timing(maxAttempts = 4)
    faults.inject("s3.put", Fault.FailBefore(FailureClass.PermanentValidation), times = 100)()
    val rejected = new ImmutableObjectWriter(store, t2.retrier).write(target, ByteContent.utf8("x"))
    assert(isRejected(rejected.outcome) && rejected.attempts == 1, rejected)
    assert(t2.sleeper.sleeps.isEmpty)
  }

  test("S3 writes: a lost acknowledgement is Unchanged with one retry and one stored object") {
    val faults = new FaultInjector
    val store = new InMemoryObjectStore(faults)
    faults.inject("s3.put", Fault.LoseAcknowledgement)()
    val r = new ImmutableObjectWriter(store, timing().retrier).write(target, ByteContent.utf8("x"))
    assert(r.outcome == ItemOutcome.Unchanged && r.attempts == 2, r)
    assert(WriteCounts.of(Vector(r)) == WriteCounts(0, 1, 0, 1, 0))
    assert(store.persistOrder == Vector(target))
  }

  test(
    "S3 writes: a lost acknowledgement followed only by failed read-backs ends Failed, not Created"
  ) {
    val faults = new FaultInjector
    val store = new InMemoryObjectStore(faults)
    faults.inject("s3.put", Fault.LoseAcknowledgement)()
    faults.inject("s3.get", Fault.FailBefore(FailureClass.Transient), times = 100)()
    val r = new ImmutableObjectWriter(store, timing(maxAttempts = 3).retrier)
      .write(target, ByteContent.utf8("x"))
    assert(isFailed(r.outcome), r)
    assert(store.persistOrder == Vector(target))
  }

  test(
    "DynamoDB: a lost acknowledgement on create and on compare-and-set is Unchanged, applied once"
  ) {
    val faults = new FaultInjector
    val backend = tables(faults)
    val t = timing()
    val ledger = new RunLedgerStore(backend, tableNames, t.retrier, t.clock)
    val run = runId("retry-ledger")
    faults.inject("ddb.put", Fault.LoseAcknowledgement)(_.contains("LEDGER"))
    val created = ledger.create(ledgerEntry(run, Vector(StoreKind.S3)))
    assert(created.head.outcome == ItemOutcome.Unchanged && created.head.attempts == 2, created)
    assert(created(1).outcome == ItemOutcome.Created)

    faults.inject("ddb.update", Fault.LoseAcknowledgement)()
    val moved = ledger.transition(run, RunState.Planned, RunState.Loading)
    assert(moved.outcome == ItemOutcome.Unchanged && moved.attempts == 2, moved)
    val view = ok(ledger.read(run)).get
    assert(view.state == RunState.Loading && view.version == 2L, view)
  }

  test("DynamoDB: a permanent failure on a conditional write is Rejected after one attempt") {
    val faults = new FaultInjector
    val backend = tables(faults)
    val t = timing(maxAttempts = 5)
    faults.inject("ddb.put", Fault.FailBefore(FailureClass.PermanentValidation), times = 10)()
    val r = new RunLedgerStore(backend, tableNames, t.retrier, t.clock)
      .create(ledgerEntry(runId("retry-perm")))
    assert(r.size == 1 && isRejected(r.head.outcome) && r.head.attempts == 1, r)
    assert(t.sleeper.sleeps.isEmpty)
    assert(backend.items(tableNames(LogicalTable.RunLedger)).isEmpty)
  }

  test("DynamoDB batch: a lost acknowledgement is resent and every item counts Created once") {
    val faults = new FaultInjector
    val backend = tables(faults)
    faults.inject("ddb.batch", Fault.LoseAcknowledgement)()
    val items = (1 to 3).toVector.map(n =>
      Item.of("pk" -> AttrValue.S("B#" + n), "sk" -> AttrValue.S("I"), "v" -> AttrValue.S("x"))
    )
    val result =
      new BatchPutDriver(backend, "adv-artifact-registry", timing().retrier).put(items)
    assert(result.calls == 2)
    assert(result.counts.created == 3 && result.counts.failed == 0, result.counts)
    assert(backend.items("adv-artifact-registry").size == 3)
  }

  test("S3 Vectors: a lost acknowledgement resolves by read-back as Unchanged with no second put") {
    val faults = new FaultInjector
    val vectors = new InMemoryVectorStore(IndexMode.Classic, faults)
    val objects = new InMemoryObjectStore()
    val t = timing()
    val loader = new VectorLoader(vectors, objects, zones, "adv-vector-bucket", t.retrier)
    val spec = VectorIndexSpec(
      VectorIndexKind.ResearcherProfile,
      IndexDefinition(
        "researcher-profile-v1",
        VectorLimits.DataType,
        4,
        DistanceMetric.Cosine,
        MetadataSchema.NonFilterableKeys
      ),
      EmbeddingPin("adv-embedding-model-v1", "adv-embedding-config-v1"),
      IndexMode.Classic
    )
    def doc(n: Int) = {
      val r = researcher("retry-vector-" + n)
      VectorDocument(
        VectorIndexKind.ResearcherProfile,
        Vector(r.value),
        window(2020, 2022),
        0,
        chunk("retry-" + n),
        "retry text " + n,
        SourceType.Dblp,
        Map("researcherId" -> MetaValue.Str(r.value)),
        runId("retry-vectors"),
        Vector(0.25, -0.5, 0.75 + n, 1.0)
      )
    }
    // WO-7C-4: the consume-only loader needs the index and binding v2 provisioned (test-side, raw).
    AdversarialProvisioning.provision(vectors, objects, zones, "adv-vector-bucket", spec)
    faults.inject("vectors.put", Fault.LoseAcknowledgement)()
    val report = loader.load(spec, Vector(doc(1), doc(2)))
    assert(report.vectors.map(_.outcome) == Vector(ItemOutcome.Unchanged, ItemOutcome.Unchanged))
    assert(report.vectors.forall(_.attempts == 2), report.vectors)
    assert(report.counts == WriteCounts(0, 2, 0, 2, 0), report.counts)
    assert(vectors.putCallCount == 1)
    assert(vectors.vectorsOf("adv-vector-bucket", "researcher-profile-v1").size == 2)
  }

  test("S3 Vectors: transient put failures end Failed at the elapsed bound with nothing stored") {
    val faults = new FaultInjector
    val vectors = new InMemoryVectorStore(IndexMode.Classic, faults)
    val t = timing(maxAttempts = 100, maxElapsedMillis = 1000L)
    val objects = new InMemoryObjectStore()
    val loader = new VectorLoader(vectors, objects, zones, "adv-vector-bucket", t.retrier)
    val spec = VectorIndexSpec(
      VectorIndexKind.ResearcherProfile,
      IndexDefinition(
        "researcher-profile-v1",
        VectorLimits.DataType,
        2,
        DistanceMetric.Euclidean,
        MetadataSchema.NonFilterableKeys
      ),
      EmbeddingPin("adv-embedding-model-v1", "adv-embedding-config-v1"),
      IndexMode.Classic
    )
    val r = researcher("retry-elapsed")
    val d = VectorDocument(
      VectorIndexKind.ResearcherProfile,
      Vector(r.value),
      window(2020, 2022),
      0,
      chunk("elapsed"),
      "elapsed text",
      SourceType.Dblp,
      Map("researcherId" -> MetaValue.Str(r.value)),
      runId("retry-elapsed"),
      Vector(1.0, 2.0)
    )
    // WO-7C-4: the consume-only loader needs the index and binding v2 provisioned (test-side, raw).
    AdversarialProvisioning.provision(vectors, objects, zones, "adv-vector-bucket", spec)
    faults.inject("vectors.put", Fault.FailBefore(FailureClass.Throttled), times = 1000)()
    val report = loader.load(spec, Vector(d))
    val result = report.vectors.head
    assert(isFailed(result.outcome), result)
    assert(failure(result.outcome).failureClass == FailureClass.Throttled)
    assert(t.clock.nowMillis() - StartMillis <= 1000L)
    assert(vectors.vectorsOf("adv-vector-bucket", "researcher-profile-v1").isEmpty)
  }
}
