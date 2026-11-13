package scholarchain.storage.dynamodb

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

/** WO-7C-1: per-resource load locks (record 001 §4, observable outcomes §5.2). */
class LoadLocksSpec extends AnyFunSuite {

  import scholarchain.storage.dynamodb.LockClassification as C
  import LoadResource.*

  /** Wraps the in-memory tables, logs updates, and scripts faults the injector cannot target (a
    * rollback update, or the n-th read). Unscripted calls pass through to the fake unchanged.
    */
  final class ScriptedPort(val inner: InMemoryTables) extends ConditionalTablePort {
    val updates = ArrayBuffer.empty[(ItemKey, Map[String, AttrValue])]
    var gets = 0
    var getFailure: (Int, ItemKey) => Option[StoreFailure] = (_, _) => None
    var beforeGet: ItemKey => Unit = _ => ()
    var onUpdate: (ItemKey, Map[String, AttrValue]) => Option[Fault] = (_, _) => None

    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      gets += 1
      beforeGet(key)
      getFailure(gets, key).toLeft(()).flatMap(_ => inner.getItem(table, key))
    }

    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] =
      inner.putItem(table, item, condition)

    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = {
      updates += ((key, set))
      onUpdate(key, set) match {
        case Some(Fault.LoseAcknowledgement) =>
          inner
            .updateItem(table, key, set, condition)
            .flatMap(_ => Left(StoreFailure.unknownOutcome("scripted lost acknowledgement")))
        case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "scripted failure before update"))
        case _                         => inner.updateItem(table, key, set, condition)
      }
    }

    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = inner.query(table, partitionKey, sortKeyPrefix, limit)
  }

  final case class Env(
      locks: LoadLocks,
      port: ScriptedPort,
      tables: InMemoryTables,
      ledger: RunLedgerStore
  ) {
    def holderOf(r: LoadResource): Option[(AttrValue, AttrValue)] =
      tables
        .items(locks.table)
        .find(_.key.contains(LoadLockKeys.key(r)))
        .map(i => (i.get(LoadLocks.Holder).get, i.get(LoadLocks.HolderRun).get))

    def lockItems: Vector[Item] =
      tables
        .items(locks.table)
        .filter(_.string(CommonAttributes.RecordType).contains(LoadLocks.RecordType))

    def writes: Int = tables.writeCallCount
  }

  private def env(maxAttempts: Int = 4): Env = {
    val tables = TestSupport.freshTables()
    val port = new ScriptedPort(tables)
    val timing = TestSupport.timing(maxAttempts = maxAttempts)
    Env(
      new LoadLocks(port, TestSupport.tableNames, timing.retrier, timing.clock),
      port,
      tables,
      new RunLedgerStore(port, TestSupport.tableNames, timing.retrier, timing.clock)
    )
  }

  private def runOf(label: String): RunId =
    RunId
      .format(IdHash.sha256(Utf8.encode("load-locks/" + label)).take(RunId.ByteLength))
      .toOption
      .get

  private val runR = F.runId
  private val runS = runOf("s")
  private val runT = runOf("t")

  private val gA = GraphTarget("graph-a")
  private val gB = GraphTarget("graph-b")
  private val g0 = GraphTarget("graph-0")
  private val gH = GraphTarget("graph-h")
  private val iA = VectorIndex("vec-bucket", "idx-a")
  private val iB = VectorIndex("vec-bucket", "idx-b")
  private val iY = VectorIndex("vec-bucket", "idx-y")
  private val iZ = VectorIndex("vec-bucket", "idx-z")

  private def held(token: String, run: RunId) = Some(AttrValue.S(token) -> AttrValue.S(run.value))
  private val free = Some(AttrValue.S(LoadLocks.Free) -> AttrValue.Null)

  private def classes(r: AcquireResult): Vector[(LoadResource, LockClassification)] =
    r.locks.map(l => l.resource -> l.classification)

  private def rollbacks(r: AcquireResult): Map[LoadResource, Option[RollbackResult]] =
    r.locks.map(l => l.resource -> l.rollback).toMap

  private def ledgerEntry(run: RunId): RunLedgerEntry =
    RunLedgerEntry(
      run,
      F.Snapshot,
      F.SchemaRevision,
      F.ResolutionPolicy,
      None,
      None,
      F.window,
      ContentHash.ofText("load-locks plan " + run.value),
      Vector(StoreKind.S3)
    )

  // ---- keys and grammar --------------------------------------------------------------------

  test("key aliasing: concatenation-equal bucket/index pairs map to distinct keys") {
    val pairs = Vector(
      VectorIndex("a.b", "c") -> VectorIndex("a", "b.c"),
      VectorIndex("a-b", "c") -> VectorIndex("a", "b-c"),
      VectorIndex("a_b", "c") -> VectorIndex("a", "b_c")
    )
    pairs.foreach { case (x, y) =>
      assert(LoadLockKeys.problems(x).isEmpty && LoadLockKeys.problems(y).isEmpty)
      assert(LoadLockKeys.key(x) != LoadLockKeys.key(y), (x, y))
    }
    val e = env()
    val (x, y) = pairs.head
    assert(e.locks.acquire(runR, "t-1", Vector(x)).acquired)
    val other = e.locks.acquire(runS, "t-2", Vector(y))
    assert(other.acquired && classes(other) == Vector(y -> C.NewlyAcquired))
  }

  test("key aliasing: keys are injective with a left inverse across graph targets and indexes") {
    val parts = Vector("a", "b", "c", "a.b", "b.c", "a-b", "b-c", "a_b", "0", "same-text")
    val resources: Vector[LoadResource] =
      parts.map(GraphTarget(_)) ++ (for { b <- parts; i <- parts } yield VectorIndex(b, i))
    val keys = resources.map(LoadLockKeys.key)
    assert(keys.distinct.size == resources.size)
    resources.foreach(r => assert(LoadLockKeys.resourceOf(LoadLockKeys.key(r).pk).contains(r), r))
    assert(
      LoadLockKeys.key(GraphTarget("same-text")) !=
        LoadLockKeys.key(VectorIndex("same-text", "same-text"))
    )
    keys.foreach { k =>
      assert(k.pk.startsWith("LOCK#") && k.sk == "HOLDER")
      assert(!k.pk.startsWith("RUN#"))
    }
    assert(LoadLockKeys.key(GraphTarget("g-1")).pk == "LOCK#GRAPH_TARGET#g-1")
    assert(LoadLockKeys.key(VectorIndex("b-1", "i-1")).pk == "LOCK#VECTOR_INDEX#b-1#i-1")
  }

  test("key aliasing: the grammar rejects the separator and other bad components before any call") {
    val bad = Vector(
      VectorIndex("a#b", "c"),
      VectorIndex("a", "b#c"),
      GraphTarget("x#y"),
      GraphTarget(""),
      GraphTarget("Upper"),
      GraphTarget(".lead"),
      GraphTarget("-lead"),
      GraphTarget("a/b"),
      GraphTarget("a b"),
      GraphTarget("é"),
      GraphTarget("a" * 64),
      GraphTarget(null),
      VectorIndex("ok", null)
    )
    bad.foreach(r => assert(LoadLockKeys.problems(r).nonEmpty, r))
    assert(LoadLockKeys.problems(GraphTarget("a" * 63)).isEmpty)
    val e = env()
    bad.foreach { r =>
      val result = e.locks.acquire(runR, "t-1", Vector(gA, r))
      assert(result.rejected.isDefined && result.locks.isEmpty && !result.acquired, r)
    }
    assert(e.port.gets == 0 && e.writes == 0)
  }

  test("invalid tokens, empty and duplicate requests are rejected with no store call") {
    val e = env()
    Vector("FREE", "", " t", "t/1", "x" * 129, null).foreach { t =>
      assert(e.locks.acquire(runR, t, Vector(gA)).rejected.isDefined, String.valueOf(t))
    }
    assert(e.locks.acquire(runR, "t-1", Vector.empty).rejected.isDefined)
    assert(e.locks.acquire(runR, "t-1", Vector(gA, gA)).rejected.isDefined)
    assert(e.locks.release(runR, Vector(gA, gA)).refused.isDefined)
    assert(e.port.gets == 0 && e.writes == 0)
    assert(AttemptToken.problem("Attempt-1:retry_2.x").isEmpty)
  }

  test("the lock item: identity-only content hash, FREE holder with NULL holderRun") {
    val e = env()
    assert(e.locks.acquire(runR, "t-1", Vector(iA)).acquired)
    val item = e.lockItems.head
    assert(
      item.attributes.keySet == Set(
        "pk",
        "sk",
        "recordType",
        "resourceKind",
        "bucket",
        "indexName",
        "contentHash",
        "holder",
        "holderRun"
      )
    )
    assert(item.string("recordType").contains("load-lock-v1"))
    assert(item.string("resourceKind").contains("VECTOR_INDEX"))
    assert(item.string("contentHash").contains(e.locks.identityHash(iA)))
    assert(
      e.locks.identityHash(iA) == ContentHash.ofText(
        """{"bucket":"vec-bucket","indexName":"idx-a","resourceKind":"VECTOR_INDEX"}"""
      )
    )
    assert(e.holderOf(iA) == held("t-1", runR))
    assert(e.locks.freeItem(gA).get(LoadLocks.HolderRun).contains(AttrValue.Null))
  }

  // ---- overlap ------------------------------------------------------------------------------

  test("graph-only overlap: the second run is refused on the graph lock, naming the holder run") {
    val e = env()
    assert(e.locks.acquire(runR, "r-1", Vector(gA, iA)).acquired)
    val second = e.locks.acquire(runS, "s-1", Vector(iB, gA))
    assert(!second.acquired)
    assert(classes(second) == Vector(gA -> classes(second).head._2, iB -> C.NotAttempted))
    second.locks.head.classification match {
      case C.Refused(reason, holder) =>
        assert(holder.contains(runR) && reason.contains(runR.value))
      case other => fail(other.toString)
    }
    assert(second.stoppedAt.map(_.resource).contains(gA))
    assert(e.holderOf(iB).isEmpty, "a resource after the stop is never touched")

    // With a newly acquired lock before the stop, it is rolled back.
    val third = e.locks.acquire(runS, "s-2", Vector(gA, g0, iB))
    assert(classes(third).map(_._1) == Vector(g0, gA, iB))
    assert(classes(third).head == (g0 -> C.NewlyAcquired))
    assert(rollbacks(third)(g0).contains(RollbackResult.RolledBack))
    assert(rollbacks(third)(gA).isEmpty)
    assert(e.holderOf(g0) == free)
    assert(e.holderOf(gA) == held("r-1", runR) && e.holderOf(iA) == held("r-1", runR))
    assert(third.heldByRun.isEmpty && third.possiblyHeldByRun.isEmpty)
  }

  test("index-only overlap: refused on the shared index; newly acquired locks are rolled back") {
    val e = env()
    assert(e.locks.acquire(runR, "r-1", Vector(gA, iZ)).acquired)
    val second = e.locks.acquire(runS, "s-1", Vector(gB, iZ))
    assert(!second.acquired)
    assert(classes(second).head == (gB -> C.NewlyAcquired))
    assert(rollbacks(second)(gB).contains(RollbackResult.RolledBack))
    second.locks(1).classification match {
      case C.Refused(_, holder) => assert(holder.contains(runR))
      case other                => fail(other.toString)
    }
    assert(e.holderOf(gB) == free && e.holderOf(iZ) == held("r-1", runR))
  }

  test("disjoint resources: both runs acquire everything") {
    val e = env()
    val a = e.locks.acquire(runR, "r-1", Vector(gA, iA))
    val b = e.locks.acquire(runS, "s-1", Vector(gB, iB))
    assert(a.acquired && b.acquired)
    assert(
      a.locks.forall(_.classification == C.NewlyAcquired) && a.locks.forall(_.rollback.isEmpty)
    )
    assert(b.locks.forall(_.classification == C.NewlyAcquired))
    assert(a.heldByRun.toSet == Set(gA, iA) && b.heldByRun.toSet == Set(gB, iB))
    assert(e.holderOf(gA) == held("r-1", runR) && e.holderOf(iB) == held("s-1", runS))
  }

  // ---- partial acquisition and same-run retries ---------------------------------------------

  test("partial acquisition: stop at the refusal, roll back only newly acquired, in reverse") {
    val e = env()
    assert(e.locks.acquire(runR, "t-2", Vector(gH)).acquired)
    assert(e.locks.acquire(runR, "t-1", Vector(gA)).acquired)
    assert(e.locks.acquire(runS, "s-1", Vector(iZ)).acquired)
    val before = e.port.updates.size

    val r = e.locks.acquire(runR, "t-2", Vector(iZ, iY, gH, gB, gA))
    assert(!r.acquired)
    assert(
      classes(r).map(_._1) == Vector(gA, gB, gH, iY, iZ),
      "resources are processed in canonical order"
    )
    assert(
      classes(r).take(4) == Vector(
        gA -> C.Adopted("t-1"),
        gB -> C.NewlyAcquired,
        gH -> C.HeldOnEntry,
        iY -> C.NewlyAcquired
      )
    )
    assert(r.locks(4).classification.isInstanceOf[C.Refused])
    assert(
      rollbacks(r) == Map(
        gA -> None,
        gB -> Some(RollbackResult.RolledBack),
        gH -> None,
        iY -> Some(RollbackResult.RolledBack),
        iZ -> None
      )
    )
    val rollbackKeys = e.port.updates.drop(before).collect {
      case (k, set) if set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free)) => k
    }
    assert(rollbackKeys == Vector(LoadLockKeys.key(iY), LoadLockKeys.key(gB)), "reverse order")
    assert(e.holderOf(gA) == held("t-2", runR), "Adopted is untouched by the rollback")
    assert(e.holderOf(gH) == held("t-2", runR), "HeldOnEntry is untouched by the rollback")
    assert(e.holderOf(gB) == free && e.holderOf(iY) == free)
    assert(e.holderOf(iZ) == held("s-1", runS))
    assert(r.heldByRun.toSet == Set(gA, gH) && r.possiblyHeldByRun.isEmpty)
  }

  test("same-run retry with the same token: every resource HeldOnEntry and no write") {
    val e = env()
    assert(e.locks.acquire(runR, "t-1", Vector(gA, iA, iB)).acquired)
    val writes = e.writes
    val updates = e.port.updates.size
    val again = e.locks.acquire(runR, "t-1", Vector(gA, iA, iB))
    assert(again.acquired && again.locks.forall(_.classification == C.HeldOnEntry))
    assert(e.writes == writes && e.port.updates.size == updates)
  }

  test("same-run retry with a new token adopts; the old attempt's rollback changes nothing") {
    val e = env()
    assert(e.locks.acquire(runS, "s-1", Vector(iZ)).acquired)
    // Attempt t-1 newly acquires gA, then is refused on iZ. Before it reads iZ, attempt t-2 of the
    // same run adopts gA. t-1's token-conditioned rollback must then leave gA alone.
    var interleaved: Option[AcquireResult] = None
    e.port.beforeGet = k =>
      if (k == LoadLockKeys.key(iZ) && interleaved.isEmpty)
        interleaved = Some(e.locks.acquire(runR, "t-2", Vector(gA)))
    val first = e.locks.acquire(runR, "t-1", Vector(gA, iZ))
    val adopted = interleaved.get
    assert(adopted.acquired && classes(adopted) == Vector(gA -> C.Adopted("t-1")))
    assert(classes(first).head == (gA -> C.NewlyAcquired))
    assert(rollbacks(first)(gA).contains(RollbackResult.NotHeld("t-2", Some(runR))))
    assert(e.holderOf(gA) == held("t-2", runR))
    assert(first.heldByRun == Vector(gA), "the run still holds gA through t-2")
  }

  // ---- lost acknowledgement -----------------------------------------------------------------

  test("lost acknowledgement with retries: NewlyAcquired, confirmed by the read-back") {
    val e = env(maxAttempts = 4)
    e.tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
      _ == LoadLockKeys.key(gA).toString
    )
    val r = e.locks.acquire(runR, "t-1", Vector(gA, iA))
    assert(r.acquired && classes(r) == Vector(gA -> C.NewlyAcquired, iA -> C.NewlyAcquired))
    assert(e.port.updates.count(_._1 == LoadLockKeys.key(gA)) == 1, "one write, then a read")
    assert(e.holderOf(gA) == held("t-1", runR))
  }

  test("lost acknowledgement, 1 attempt: Uncertain then RolledBack; a later invocation recovers") {
    val e = env(maxAttempts = 1)
    e.tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
      _ == LoadLockKeys.key(iA).toString
    )
    val first = e.locks.acquire(runR, "t-1", Vector(gA, iA))
    assert(!first.acquired, "an unknown outcome is never reported acquired")
    assert(classes(first).head == (gA -> C.NewlyAcquired))
    assert(first.locks(1).classification.isInstanceOf[C.Uncertain])
    // The rollback reads before it writes, so a FREE update to iA proves the lost-ack
    // compare-and-set really set holder = t-1 first.
    assert(
      e.port.updates.filter(_._1 == LoadLockKeys.key(iA)).map(_._2(LoadLocks.Holder)) ==
        Vector(AttrValue.S("t-1"), AttrValue.S(LoadLocks.Free))
    )
    assert(
      rollbacks(first) == Map(
        gA -> Some(RollbackResult.RolledBack),
        iA -> Some(RollbackResult.RolledBack)
      )
    )
    assert(e.holderOf(gA) == free && e.holderOf(iA) == free)

    val second = e.locks.acquire(runR, "t-2", Vector(gA, iA))
    assert(second.acquired && second.locks.forall(_.classification == C.NewlyAcquired))
    assert(e.lockItems.size == 2)
    assert(e.lockItems.forall(_.string(LoadLocks.HolderRun).contains(runR.value)))
    assert(e.holderOf(gA) == held("t-2", runR) && e.holderOf(iA) == held("t-2", runR))
  }

  test("lost acknowledgement, 1 attempt, rollback also unconfirmed: RetainedUncertain, recovered") {
    val e = env(maxAttempts = 1)
    e.tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
      _ == LoadLockKeys.key(gA).toString
    )
    e.port.onUpdate = (_, set) =>
      Option.when(set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free)))(
        Fault.FailBefore(FailureClass.Transient)
      )
    val first = e.locks.acquire(runR, "t-1", Vector(gA))
    assert(!first.acquired && first.locks.head.classification.isInstanceOf[C.Uncertain])
    assert(first.locks.head.rollback.exists(_.isInstanceOf[RollbackResult.RetainedUncertain]))
    assert(first.possiblyHeldByRun == Vector(gA))
    assert(e.holderOf(gA) == held("t-1", runR), "the lost-ack write really changed the holder")

    e.port.onUpdate = (_, _) => None
    val sameToken = e.locks.acquire(runR, "t-1", Vector(gA))
    assert(sameToken.acquired && classes(sameToken) == Vector(gA -> C.HeldOnEntry))
    val newToken = e.locks.acquire(runR, "t-2", Vector(gA))
    assert(newToken.acquired && classes(newToken) == Vector(gA -> C.Adopted("t-1")))
    assert(e.lockItems.size == 1 && e.holderOf(gA) == held("t-2", runR))
  }

  test("lost acknowledgement of an adoption, 1 attempt: AdoptionUncertain and never rolled back") {
    val e = env(maxAttempts = 1)
    assert(e.locks.acquire(runR, "t-1", Vector(gA)).acquired)
    e.tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
      _ == LoadLockKeys.key(gA).toString
    )
    val updates = e.port.updates.size
    val r = e.locks.acquire(runR, "t-2", Vector(gA))
    assert(!r.acquired)
    assert(r.locks.head.classification.isInstanceOf[C.AdoptionUncertain])
    assert(r.locks.head.rollback.isEmpty && e.port.updates.size == updates + 1)
    assert(r.possiblyHeldByRun == Vector(gA))
    assert(e.holderOf(gA) == held("t-2", runR))
    val retry = e.locks.acquire(runR, "t-2", Vector(gA))
    assert(retry.acquired && classes(retry) == Vector(gA -> C.HeldOnEntry))
  }

  // ---- ambiguous rollback -------------------------------------------------------------------

  private def refusedSetup(maxAttempts: Int): Env = {
    val e = env(maxAttempts)
    assert(e.locks.acquire(runS, "s-1", Vector(iZ)).acquired)
    e
  }

  test("ambiguous rollback outcome, 1 attempt: RetainedUncertain, never reported FREE") {
    val e = refusedSetup(maxAttempts = 1)
    e.port.onUpdate = (_, set) =>
      Option.when(set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free)))(
        Fault.LoseAcknowledgement
      )
    val r = e.locks.acquire(runR, "t-1", Vector(gA, iZ))
    assert(r.locks.head.rollback.exists(_.isInstanceOf[RollbackResult.RetainedUncertain]))
    assert(e.holderOf(gA) == free, "the rollback did apply; only its acknowledgement was lost")
    assert(r.possiblyHeldByRun == Vector(gA))
  }

  test("ambiguous rollback outcome with retries: confirmed by read, or retained if unreadable") {
    val confirmed = refusedSetup(maxAttempts = 4)
    var lost = false
    confirmed.port.onUpdate = (_, set) =>
      Option.when(set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free)) && !lost) {
        lost = true
        Fault.LoseAcknowledgement
      }
    val ok = confirmed.locks.acquire(runR, "t-1", Vector(gA, iZ))
    assert(rollbacks(ok)(gA).contains(RollbackResult.RolledBack))
    assert(confirmed.holderOf(gA) == free && ok.possiblyHeldByRun.isEmpty)

    val unreadable = refusedSetup(maxAttempts = 4)
    var rollbackSent = false
    unreadable.port.onUpdate = (_, set) =>
      Option.when(set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free))) {
        rollbackSent = true
        Fault.LoseAcknowledgement
      }
    unreadable.port.getFailure =
      (_, _) => Option.when(rollbackSent)(StoreFailure.transient("scripted read failure"))
    val r = unreadable.locks.acquire(runR, "t-1", Vector(gA, iZ))
    assert(r.locks.head.rollback.exists(_.isInstanceOf[RollbackResult.RetainedUncertain]))
    assert(unreadable.holderOf(gA) == free)
    assert(r.possiblyHeldByRun == Vector(gA))
  }

  // ---- store failures -----------------------------------------------------------------------

  test("store failures on the acquiring write never yield acquired without a confirming read") {
    Vector(FailureClass.Transient, FailureClass.Throttled).foreach { fc =>
      val retried = env(maxAttempts = 4)
      retried.tables.faults.inject("ddb.update", Fault.FailBefore(fc))()
      val ok = retried.locks.acquire(runR, "t-1", Vector(gA))
      assert(ok.acquired && classes(ok) == Vector(gA -> C.NewlyAcquired), fc)

      val once = env(maxAttempts = 1)
      once.tables.faults.inject("ddb.update", Fault.FailBefore(fc))()
      val r = once.locks.acquire(runR, "t-1", Vector(gA))
      assert(!r.acquired && r.locks.head.classification.isInstanceOf[C.Failed], fc)
      assert(r.locks.head.rollback.isEmpty && once.holderOf(gA) == free, fc)
    }

    val permanent = env(maxAttempts = 4)
    permanent.tables.faults
      .inject("ddb.update", Fault.FailBefore(FailureClass.PermanentValidation))()
    val p = permanent.locks.acquire(runR, "t-1", Vector(gA))
    assert(!p.acquired && p.locks.head.classification.isInstanceOf[C.Failed])
    assert(permanent.port.updates.size == 1 && permanent.holderOf(gA) == free)

    val unknown = env(maxAttempts = 1)
    unknown.tables.faults.inject("ddb.update", Fault.FailBefore(FailureClass.UnknownOutcome))()
    val u = unknown.locks.acquire(runR, "t-1", Vector(gA))
    assert(!u.acquired && u.locks.head.classification.isInstanceOf[C.Uncertain])
    assert(u.locks.head.rollback.contains(RollbackResult.RolledBack))
    assert(unknown.holderOf(gA) == free)
  }

  test("a read failure is never treated as FREE") {
    val atEnsure = env(maxAttempts = 2)
    atEnsure.port.getFailure = (_, _) => Some(StoreFailure.transient("scripted read failure"))
    val a = atEnsure.locks.acquire(runR, "t-1", Vector(gA))
    assert(!a.acquired && a.locks.head.classification.isInstanceOf[C.Failed])
    assert(atEnsure.writes == 0)

    val atClassify = env(maxAttempts = 1)
    assert(atClassify.locks.acquire(runS, "s-1", Vector(gA)).acquired)
    atClassify.port.gets = 0
    atClassify.port.getFailure = (n, _) => Option.when(n == 2)(StoreFailure.throttled("slow down"))
    val updates = atClassify.port.updates.size
    val c = atClassify.locks.acquire(runR, "t-1", Vector(gA))
    assert(!c.acquired && c.locks.head.classification.isInstanceOf[C.Failed])
    assert(atClassify.port.updates.size == updates)
    assert(atClassify.holderOf(gA) == held("s-1", runS))
  }

  test("a stored item whose identity or shape differs from the request is refused, never free") {
    def check(label: String, mutate: (LoadLocks, Item) => Item): Unit = {
      val e = env()
      val item = mutate(e.locks, e.locks.freeItem(iA))
      e.tables.replaceOutOfBand(e.locks.table, item)
      val r = e.locks.acquire(runR, "t-1", Vector(iA))
      assert(!r.acquired, label)
      r.locks.head.classification match {
        case C.Refused(_, None) => ()
        case other              => fail(label + ": " + other)
      }
      assert(e.port.updates.isEmpty, label)
    }
    val keyA = LoadLockKeys.key(iA)
    def rekey(i: Item) =
      i.updated("pk", AttrValue.S(keyA.pk)).updated("sk", AttrValue.S(keyA.sk))
    check("another index's identity under this key", (l, _) => rekey(l.freeItem(iB)))
    check("a graph target's identity under this key", (l, _) => rekey(l.freeItem(gA)))
    check(
      "stale contentHash",
      (_, i) => i.updated("contentHash", AttrValue.S(ContentHash.ofText("x")))
    )
    check("bucket edited", (_, i) => i.updated("bucket", AttrValue.S("vec-bucket2")))
    check("unknown recordType", (_, i) => i.updated("recordType", AttrValue.S("load-lock-v2")))
    check(
      "held with no holderRun",
      (_, i) => Item(i.attributes - "holderRun").updated("holder", AttrValue.S("t-9"))
    )
    check("held with NULL holderRun", (_, i) => i.updated("holder", AttrValue.S("t-9")))
    check(
      "held with a malformed run",
      (_, i) => i.updated("holder", AttrValue.S("t-9")).updated("holderRun", AttrValue.S("run-x"))
    )
    check("FREE with a holderRun", (_, i) => i.updated("holderRun", AttrValue.S(runS.value)))
    check("holder not a string", (_, i) => i.updated("holder", AttrValue.Null))
  }

  // ---- release ------------------------------------------------------------------------------

  test("terminal release: refused with no lock write unless PUBLISHED or ABANDONED") {
    val e = env()
    assert(e.locks.acquire(runR, "r-1", Vector(gA, iA)).acquired)
    assert(e.locks.acquire(runS, "s-1", Vector(gB)).acquired)

    def refusedNow(expected: String): Unit = {
      val writes = e.writes
      val r = e.locks.release(runR, Vector(gA, iA))
      assert(r.refused.exists(_.contains(expected)) && r.resources.isEmpty, expected)
      assert(e.writes == writes, expected)
      assert(e.holderOf(gA) == held("r-1", runR) && e.holderOf(iA) == held("r-1", runR))
    }

    refusedNow("no ledger entry")
    assert(e.ledger.create(ledgerEntry(runR)).forall(_.outcome.succeeded))
    refusedNow("PLANNED")
    assert(e.ledger.transition(runR, RunState.Planned, RunState.Loading).outcome.succeeded)
    refusedNow("LOADING")
    assert(e.ledger.transition(runR, RunState.Loading, RunState.Failed).outcome.succeeded)
    refusedNow("FAILED")
    assert(e.ledger.transition(runR, RunState.Failed, RunState.Loading).outcome.succeeded)
    assert(e.ledger.transition(runR, RunState.Loading, RunState.Validating).outcome.succeeded)
    refusedNow("VALIDATING")
    assert(e.ledger.transition(runR, RunState.Validating, RunState.Failed).outcome.succeeded)
    assert(e.ledger.transition(runR, RunState.Failed, RunState.Abandoned).outcome.succeeded)

    val released = e.locks.release(runR, Vector(iA, gA, gB, gH))
    assert(released.refused.isEmpty)
    assert(released.resources.map(_._1) == Vector(gA, gB, gH, iA))
    assert(released.resources(0)._2 == ReleaseOutcome.Released)
    assert(released.resources(1)._2 match {
      case ReleaseOutcome.Refused(_, holder) => holder.contains(runS)
      case _                                 => false
    })
    assert(released.resources(2)._2 == ReleaseOutcome.NoLockItem)
    assert(released.resources(3)._2 == ReleaseOutcome.Released)
    assert(e.holderOf(gA) == free && e.holderOf(iA) == free)
    assert(e.holderOf(gB) == held("s-1", runS), "another run's lock is untouched")

    val again = e.locks.release(runR, Vector(gA))
    assert(again.resources == Vector(gA -> ReleaseOutcome.AlreadyFree))
    val next = e.locks.acquire(runT, "t-1", Vector(gA, iA))
    assert(next.acquired && next.locks.forall(_.classification == C.NewlyAcquired))
  }

  test("terminal release after PUBLISHED frees only that run's locks; a lost ack is confirmed") {
    val e = env()
    assert(e.locks.acquire(runR, "r-1", Vector(gA)).acquired)
    assert(e.ledger.create(ledgerEntry(runR)).forall(_.outcome.succeeded))
    assert(e.ledger.transition(runR, RunState.Planned, RunState.Loading).outcome.succeeded)
    Vector(
      StageState.Pending -> StageState.Loading,
      StageState.Loading -> StageState.Loaded,
      StageState.Loaded -> StageState.Verified
    ).foreach { case (from, to) =>
      assert(e.ledger.transitionStage(runR, StoreKind.S3, from, to).outcome.succeeded)
    }
    assert(e.ledger.transition(runR, RunState.Loading, RunState.Validating).outcome.succeeded)
    assert(e.ledger.transition(runR, RunState.Validating, RunState.Published).outcome.succeeded)
    e.tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
      _ == LoadLockKeys.key(gA).toString
    )
    val r = e.locks.release(runR, Vector(gA))
    assert(r.refused.isEmpty && r.resources == Vector(gA -> ReleaseOutcome.Released))
    assert(e.holderOf(gA) == free)
    assert(e.locks.acquire(runS, "s-1", Vector(gA)).acquired)
  }

  // ---- R1 review findings (record 006) ------------------------------------------------------

  private def isFreeSet(set: Map[String, AttrValue]): Boolean =
    set.get(LoadLocks.Holder).contains(AttrValue.S(LoadLocks.Free))

  test("R1-1: a same-token acquire lands first; ConditionFailed then Held(T, R) is HeldOnEntry") {
    val e = env(maxAttempts = 4)
    assert(e.locks.acquire(runS, "s-1", Vector(iZ)).acquired)
    // Invocation I1 (run R, token T) reads gA FREE and sends its FREE-to-token compare-and-set.
    // Just before that write lands, I2 (same R and T, e.g. a client-timeout retry) acquires gA,
    // so I1's write meets ConditionFailed and I1 re-reads Held(T, R).
    var started = false
    var concurrent: Option[AcquireResult] = None
    e.port.onUpdate = (k, set) => {
      if (k == LoadLockKeys.key(gA) && !started && !isFreeSet(set)) {
        started = true
        concurrent = Some(e.locks.acquire(runR, "T", Vector(gA)))
      }
      None
    }
    val first = e.locks.acquire(runR, "T", Vector(gA, iZ))
    val second = concurrent.get
    assert(second.acquired && classes(second) == Vector(gA -> C.NewlyAcquired))
    assert(!first.acquired)
    assert(classes(first).head == (gA -> C.HeldOnEntry), "ConditionFailed proves I1 never wrote")
    assert(first.locks(1).classification.isInstanceOf[C.Refused])
    assert(rollbacks(first)(gA).isEmpty, "HeldOnEntry is never rolled back")
    assert(!e.port.updates.exists { case (k, set) => k == LoadLockKeys.key(gA) && isFreeSet(set) })
    assert(e.holderOf(gA) == held("T", runR), "I2 still holds gA")
    assert(first.heldByRun == Vector(gA))
    assert(!e.locks.acquire(runS, "s-2", Vector(gA)).acquired, "no second writer can enter")
  }

  /** Run R: t-old holds gA; run S holds iZ. t-new reads Held(t-old, R) and sends an adoption, which
    * meets ConditionFailed because t-old's lock is freed just before it lands. t-new then reads
    * FREE and sends the FREE-to-token compare-and-set, optionally losing its acknowledgement.
    */
  private def adoptionThenFree(maxAttempts: Int, loseFreeCasAck: Boolean): (Env, AcquireResult) = {
    val e = env(maxAttempts)
    assert(e.locks.acquire(runR, "t-old", Vector(gA)).acquired)
    assert(e.locks.acquire(runS, "s-1", Vector(iZ)).acquired)
    var adoptionSeen = false
    var freeCasSeen = false
    e.port.onUpdate = (k, set) =>
      if (k != LoadLockKeys.key(gA) || isFreeSet(set)) None
      else if (!adoptionSeen) {
        adoptionSeen = true
        assert(!set.contains(LoadLocks.HolderRun), "the first write is the adoption")
        e.tables.replaceOutOfBand(e.locks.table, e.locks.freeItem(gA)) // t-old's lock is freed
        None
      } else if (!freeCasSeen) {
        freeCasSeen = true
        assert(set.contains(LoadLocks.HolderRun), "the second write is the FREE compare-and-set")
        Option.when(loseFreeCasAck)(Fault.LoseAcknowledgement)
      } else None
    val r = e.locks.acquire(runR, "t-new", Vector(gA, iZ))
    assert(adoptionSeen && freeCasSeen)
    (e, r)
  }

  test("R1-2: adoption ConditionFailed, then FREE: NewlyAcquired and rolled back at the stop") {
    Vector(false, true).foreach { lose =>
      val (e, r) = adoptionThenFree(maxAttempts = 4, loseFreeCasAck = lose)
      assert(classes(r).head == (gA -> C.NewlyAcquired), lose)
      assert(r.locks(1).classification.isInstanceOf[C.Refused], lose)
      assert(rollbacks(r)(gA).contains(RollbackResult.RolledBack), lose)
      assert(e.holderOf(gA) == free, lose)
      assert(r.heldByRun.isEmpty && r.possiblyHeldByRun.isEmpty, lose)
    }
  }

  test("R1-2: adoption ConditionFailed, then a FREE CAS with a lost ack at the bound: Uncertain") {
    // Two attempts. The adoption's ConditionFailed uses the first attempt, so a one-attempt
    // policy can never reach the FREE compare-and-set; here that compare-and-set is the last
    // attempt, and its outcome is still unknown when the bound ends.
    val (e, r) = adoptionThenFree(maxAttempts = 2, loseFreeCasAck = true)
    assert(r.locks.head.classification.isInstanceOf[C.Uncertain], r.locks.head)
    assert(rollbacks(r)(gA).contains(RollbackResult.RolledBack))
    assert(e.holderOf(gA) == free)
    assert(r.possiblyHeldByRun.isEmpty)
  }

  test("R1-3: a release that meets ConditionFailed and then reads FREE reports AlreadyFree") {
    val e = env(maxAttempts = 4)
    assert(e.locks.acquire(runR, "r-1", Vector(gA)).acquired)
    assert(e.ledger.create(ledgerEntry(runR)).forall(_.outcome.succeeded))
    assert(e.ledger.transition(runR, RunState.Planned, RunState.Abandoned).outcome.succeeded)
    // Both calls read Held(r-1, R). The inner call frees gA just before the outer call's
    // compare-and-set lands, so the outer one meets ConditionFailed and then reads FREE.
    var started = false
    var concurrent: Option[ReleaseResult] = None
    e.port.onUpdate = (k, set) => {
      if (k == LoadLockKeys.key(gA) && isFreeSet(set) && !started) {
        started = true
        concurrent = Some(e.locks.release(runR, Vector(gA)))
      }
      None
    }
    val outer = e.locks.release(runR, Vector(gA))
    assert(concurrent.get.resources == Vector(gA -> ReleaseOutcome.Released))
    assert(outer.refused.isEmpty && outer.resources == Vector(gA -> ReleaseOutcome.AlreadyFree))
    assert(e.holderOf(gA) == free)
  }
}
