package scholarchain.adversarial.storage

import java.nio.charset.StandardCharsets

import scala.collection.mutable.ArrayBuffer

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.s3.*

// Shared builders for the independent adversarial storage suites (work order T1, Phase 7A).
//
// Every value here is synthetic and local: the bucket, table and index names are obviously fake,
// no clock is the wall clock, and no sleeper blocks. Nothing is copied from the module's own
// fixture; IDs are built through the published core grammar and StableIds formulas.
object AdversarialStorageSupport {

  /** The Right of a fixture construction, or an AssertionError naming what failed. */
  def ok[A](e: Either[?, A]): A = e match {
    case Right(a)  => a
    case Left(err) => throw new AssertionError("adversarial fixture construction failed: " + err)
  }

  def hex32(seed: String): String =
    IdHash.hex(IdHash.sha256(seed.getBytes(StandardCharsets.UTF_8))).take(32)

  def runId(seed: String): RunId = ok(RunId.parse("run-" + hex32("adv-run/" + seed)))

  def researcher(seed: String): ResearcherId =
    ok(ResearcherId.parse("scr1:" + hex32("adv-researcher/" + seed)))

  def work(n: Int): WorkId = ok(WorkId.parse("dblp:adv/work-" + n))

  def chunk(seed: String): ChunkId = ok(ChunkId.parse("chk1:" + hex32("adv-chunk/" + seed)))

  def window(start: Int, end: Int): TimeWindow = ok(TimeWindow.create(start, end))

  /** The pair in canonical (unsigned UTF-8 ascending) order. */
  def ordered(x: ResearcherId, y: ResearcherId): (ResearcherId, ResearcherId) =
    if (UnsignedUtf8.compare(x.value, y.value) < 0) (x, y) else (y, x)

  val Bucket = "adv-local-bucket"

  /** All six zones in one fake bucket, each under its own non-nesting prefix. */
  val zones: ZoneMap =
    ok(
      ZoneMap.create(
        LogicalZone.values.toVector
          .map(z => z -> ok(ZoneLocation.create(Bucket, "adv-" + z.wire)))
          .toMap
      )
    )

  val tableNames: TableNames =
    ok(TableNames.create(LogicalTable.values.toVector.map(t => t -> ("adv-" + t.wire)).toMap))

  def tables(faults: FaultInjector = new FaultInjector): InMemoryTables =
    new InMemoryTables(LogicalTable.values.toVector.map(t => tableNames(t)).toSet, faults)

  /** A manual clock, a recording sleeper that advances it, and a retrier over both. */
  final case class Timing(clock: ManualClock, sleeper: RecordingSleeper, retrier: Retrier)

  val StartMillis = 1767225600000L

  def timing(
      maxAttempts: Int = 4,
      maxElapsedMillis: Long = 60000L,
      initialBackoffMillis: Long = 100L,
      maxBackoffMillis: Long = 1000L
  ): Timing = {
    val clock = new ManualClock(StartMillis)
    val sleeper = new RecordingSleeper(clock)
    val policy =
      ok(RetryPolicy.create(maxAttempts, maxElapsedMillis, initialBackoffMillis, maxBackoffMillis))
    Timing(clock, sleeper, new Retrier(policy, clock, sleeper))
  }

  def isRejected(o: ItemOutcome): Boolean = o.isInstanceOf[ItemOutcome.Rejected]
  def isFailed(o: ItemOutcome): Boolean = o.isInstanceOf[ItemOutcome.Failed]

  def rejectedReason(o: ItemOutcome): String = o match {
    case ItemOutcome.Rejected(r) => r
    case other                   => throw new AssertionError("expected Rejected, got " + other)
  }

  def failure(o: ItemOutcome): StoreFailure = o match {
    case ItemOutcome.Failed(f) => f
    case other                 => throw new AssertionError("expected Failed, got " + other)
  }

  /** Records every call on a conditional table port, then forwards it. */
  final class RecordingTables(inner: ConditionalTablePort) extends ConditionalTablePort {
    val calls: ArrayBuffer[String] = ArrayBuffer.empty

    /** Runs once before the next updateItem is forwarded, then clears itself. */
    var beforeNextUpdate: Option[() => Unit] = None

    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      calls += "get " + key
      inner.getItem(table, key)
    }

    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      calls += "put " + item.keyText
      inner.putItem(table, item, condition)
    }

    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = {
      calls += "update " + key
      val hook = beforeNextUpdate
      beforeNextUpdate = None
      hook.foreach(_())
      inner.updateItem(table, key, set, condition)
    }

    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = {
      calls += "query " + partitionKey
      inner.query(table, partitionKey, sortKeyPrefix, limit)
    }
  }

  /** Records every object-store call in order, with an optional hook before each get. */
  final class RecordingObjects(inner: ObjectStorePort) extends ObjectStorePort {
    val calls: ArrayBuffer[(String, String)] = ArrayBuffer.empty
    var beforeGet: ObjectRef => Unit = _ => ()

    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] = {
      calls += ("put" -> ref.key)
      inner.putIfAbsent(ref, content)
    }

    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = {
      calls += ("get" -> ref.key)
      beforeGet(ref)
      inner.get(ref)
    }

    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] = {
      calls += ("list" -> prefix)
      inner.list(bucket, prefix, maxKeys)
    }
  }

  // ---- ordinary S3 run plans ------------------------------------------------------------------

  val Snapshot = "adv-snapshot-v1"
  val SchemaRevision = "adv-schema-v1"
  val PolicyRevision = "adv-policy-v1"

  def artifactId(zone: LogicalZone, name: String): ArtifactId = ok(ArtifactId.create(zone, name))

  def artifact(
      zone: LogicalZone,
      name: String,
      text: String,
      evidence: Vector[EvidenceRef] = Vector.empty
  ): ArtifactSpec =
    ArtifactSpec(
      artifactId(zone, name),
      "part-00000.jsonl",
      SchemaRevision,
      ByteContent.utf8(text),
      text.count(_ == '\n').toLong,
      Vector("dblp:adv/work-1"),
      evidence
    )

  def plan(run: RunId, artifacts: Vector[ArtifactSpec]): RunPlan =
    RunPlan(run, Snapshot, SchemaRevision, PolicyRevision, window(2020, 2022), artifacts)

  /** Two artifacts where the second cites the first, pinned by checksum. */
  def twoArtifactPlan(run: RunId, works: String = "{\"w\":1}\n{\"w\":2}\n"): RunPlan = {
    val base = artifact(LogicalZone.Curated, "works", works)
    val draft = plan(run, Vector(base))
    val ref = draft.evidenceRefTo(base.id).get
    plan(
      run,
      Vector(
        base,
        artifact(LogicalZone.Graph, "edges/window=2020-2022", "{\"e\":1}\n", Vector(ref))
      )
    )
  }

  def ref(zone: LogicalZone, relativeKey: String): ObjectRef =
    ArtifactKeys.ref(zones, zone, relativeKey)

  def completionRef(run: RunId): ObjectRef =
    ref(LogicalZone.Reports, ArtifactKeys.completionRelativeKey(run))

  def manifestRef(run: RunId): ObjectRef =
    ref(LogicalZone.Reports, ArtifactKeys.manifestRelativeKey(run))

  // ---- run ledger -----------------------------------------------------------------------------

  def ledgerEntry(
      run: RunId,
      stores: Vector[StoreKind] = StoreKind.values.toVector,
      planHash: String = ContentHash.ofText("adv-plan")
  ): RunLedgerEntry =
    RunLedgerEntry(
      run,
      Snapshot,
      SchemaRevision,
      PolicyRevision,
      None,
      None,
      window(2020, 2022),
      planHash,
      stores
    )
}
