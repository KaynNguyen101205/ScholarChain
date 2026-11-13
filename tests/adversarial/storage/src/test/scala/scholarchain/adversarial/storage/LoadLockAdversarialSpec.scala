package scholarchain.adversarial.storage

import scala.collection.mutable

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*

import AdversarialStorageSupport.*

/** The observable state of one lock item in the store, read directly from the fake. */
private enum AdvLock {
  case Absent, Free
  case Held(token: String, run: String)
  case Odd(text: String)
}

/** A conditional table port that forwards to another port and can run an action before a chosen
  * call: before the n-th call overall, or before the n-th call of one operation on one key. The
  * action runs on the same thread, so every interleaving is deterministic.
  */
private final class HookPort(inner: ConditionalTablePort) extends ConditionalTablePort {

  private final case class Targeted(op: String, key: String, n: Int, action: () => Unit)

  val log: mutable.ArrayBuffer[String] = mutable.ArrayBuffer.empty
  private var total = 0
  private val perKey = mutable.Map.empty[(String, String), Int]
  private var global = Map.empty[Int, () => Unit]
  private var targeted = Vector.empty[Targeted]

  def callCount: Int = total

  def beforeCall(n: Int)(action: => Unit): Unit = global += (n -> (() => action))

  def beforeNth(op: String, key: ItemKey, n: Int)(action: => Unit): Unit =
    targeted :+= Targeted(op, key.toString, n, () => action)

  private def tick(op: String, key: String): Unit = {
    total += 1
    log += op + " " + key
    val c = perKey.getOrElse((op, key), 0) + 1
    perKey((op, key)) = c
    global.get(total).foreach { a =>
      global -= total
      a()
    }
    val (fire, keep) = targeted.partition(t => t.op == op && t.key == key && t.n == c)
    targeted = keep
    fire.foreach(_.action())
  }

  def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
    tick("get", key.toString)
    inner.getItem(table, key)
  }

  def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
    tick("put", item.keyText)
    inner.putItem(table, item, condition)
  }

  def updateItem(
      table: String,
      key: ItemKey,
      set: Map[String, AttrValue],
      condition: Condition
  ): Either[StoreFailure, WriteAck] = {
    tick("update", key.toString)
    inner.updateItem(table, key, set, condition)
  }

  def query(
      table: String,
      partitionKey: String,
      sortKeyPrefix: Option[String],
      limit: Int
  ): Either[StoreFailure, Vector[Item]] = {
    tick("query", partitionKey)
    inner.query(table, partitionKey, sortKeyPrefix, limit)
  }
}

// Adversarial tests for the per-resource load lock (WO-7C-1, R8-2). Expectations come only from
// docs/agent-runs/phase-07/phase-7c/001-human-authorization-and-amended-wo-7c-1.md, sections 4
// and 5.2, and from the public API of LoadLocks.scala. Assertions are on the returned result and on
// the stored lock items. Owner of any production defect these expose: storage-engineer.
class LoadLockAdversarialSpec extends AnyFunSuite {

  private final class Env(maxAttempts: Int = 4) {
    val time: Timing = timing(maxAttempts = maxAttempts)
    val faults = new FaultInjector
    val backend: InMemoryTables = tables(faults)
    val port = new HookPort(backend)
    val table: String = tableNames(LogicalTable.RunLedger)

    /** Locks over the hooked port with this environment's policy, or with `attempts`. */
    def locks(attempts: Int = maxAttempts): LoadLocks =
      new LoadLocks(port, tableNames, timing(maxAttempts = attempts).retrier, time.clock)

    /** Locks for another process: straight to the backend, so no hook counts or fires on them. */
    def side: LoadLocks = new LoadLocks(backend, tableNames, timing().retrier, time.clock)

    def ledger: RunLedgerStore =
      new RunLedgerStore(backend, tableNames, timing().retrier, time.clock)

    def item(r: LoadResource): Option[Item] =
      backend.items(table).find(_.key.contains(LoadLockKeys.key(r)))

    def state(r: LoadResource): AdvLock =
      item(r) match {
        case None    => AdvLock.Absent
        case Some(i) =>
          (i.get(LoadLocks.Holder), i.get(LoadLocks.HolderRun)) match {
            case (Some(AttrValue.S(LoadLocks.Free)), None | Some(AttrValue.Null)) => AdvLock.Free
            case (Some(AttrValue.S(t)), Some(AttrValue.S(run))) if t != LoadLocks.Free =>
              AdvLock.Held(t, run)
            case other => AdvLock.Odd(other.toString)
          }
      }

    def lockItems: Vector[Item] =
      backend.items(table).filter(_.key.exists(_.pk.startsWith(LoadLockKeys.PartitionPrefix)))

    def plant(i: Item): Unit = backend.replaceOutOfBand(table, i)
  }

  private val A = runId("lock-a")
  private val B = runId("lock-b")
  private val C = runId("lock-c")

  private def graph(id: String): LoadResource = LoadResource.GraphTarget(id)
  private def idx(bucket: String, name: String): LoadResource =
    LoadResource.VectorIndex(bucket, name)

  private def held(token: String, run: RunId): AdvLock = AdvLock.Held(token, run.value)

  private def lockOf(r: AcquireResult, res: LoadResource): ResourceLock =
    r.locks.find(_.resource == res).getOrElse(fail("no lock entry for " + res + " in " + r))

  private def cls(r: AcquireResult, res: LoadResource): LockClassification =
    lockOf(r, res).classification

  private def rollbackOf(r: AcquireResult, res: LoadResource): Option[RollbackResult] =
    lockOf(r, res).rollback

  private def refusedBy(c: LockClassification): Option[RunId] = c match {
    case LockClassification.Refused(_, holder) => holder
    case other                                 => fail("expected Refused, got " + other)
  }

  private def refusedReason(c: LockClassification): String = c match {
    case LockClassification.Refused(reason, _) => reason
    case other                                 => fail("expected Refused, got " + other)
  }

  private def isUncertain(c: LockClassification): Boolean =
    c.isInstanceOf[LockClassification.Uncertain]

  private def isRetained(r: Option[RollbackResult]): Boolean =
    r.exists(_.isInstanceOf[RollbackResult.RetainedUncertain])

  /** What a reported rollback promises about the store must be what the store shows. */
  private def assertRollbackConsistent(
      env: Env,
      result: AcquireResult,
      res: LoadResource,
      token: String,
      run: RunId
  ): Unit =
    rollbackOf(result, res) match {
      case Some(RollbackResult.RolledBack) =>
        assert(
          env.state(res) == AdvLock.Free,
          "reported RolledBack but store shows " + env.state(res)
        )
      case Some(RollbackResult.RetainedUncertain(_)) =>
        // Unconfirmed: the store may show this attempt, FREE, or a newer attempt of the same run
        // (whose protection the rollback must not have touched), but never another run.
        val s = env.state(res)
        assert(
          s == held(token, run) || s == AdvLock.Free ||
            (s.isInstanceOf[AdvLock.Held] && s.asInstanceOf[AdvLock.Held].run == run.value),
          s
        )
        assert(result.possiblyHeldByRun.contains(res), result)
      case Some(RollbackResult.NotHeld(t, r)) =>
        assert(r.isDefined && env.state(res) == AdvLock.Held(t, r.get.value), env.state(res))
      case None => fail("expected a rollback for " + res + " in " + result)
    }

  // ---- 1. graph-only overlap --------------------------------------------------------------------

  test("graph-only overlap: refused on the graph lock naming the holder, nothing of B remains") {
    val env = new Env()
    val g = graph("graph-shared")
    val a = env.locks().acquire(A, "a-1", Vector(g, idx("bkt-a", "idx-a")))
    assert(a.acquired, a)
    val aSnapshot = env.lockItems

    val bReq = Vector(g, idx("bkt-b", "idx-b1"), idx("bkt-b", "idx-b2"))
    val b = env.locks().acquire(B, "b-1", bReq)
    assert(!b.acquired && b.rejected.isEmpty, b)
    assert(refusedBy(cls(b, g)).contains(A), b)
    assert(refusedReason(cls(b, g)).contains(A.value), b)
    assert(b.stoppedAt.map(_.resource).contains(g), b)
    assert(b.heldByRun.isEmpty && b.possiblyHeldByRun.isEmpty, b)
    assert(env.lockItems == aSnapshot, "A's locks changed or B left a lock item")
    assert(env.lockItems.forall(i => !i.string(LoadLocks.HolderRun).contains(B.value)))
  }

  test("graph-only overlap after an earlier graph target: B's newly acquired lock is rolled back") {
    val env = new Env()
    val shared = graph("graph-shared")
    val a = env.locks().acquire(A, "a-1", Vector(shared, idx("bkt-a", "idx-a")))
    assert(a.acquired, a)
    val aState = Vector(shared, idx("bkt-a", "idx-a")).map(env.state)

    // "graph-early" sorts before "graph-shared", so B newly acquires it before the refusal.
    val early = graph("graph-early")
    val b = env.locks().acquire(B, "b-1", Vector(early, shared, idx("bkt-b", "idx-b1")))
    assert(!b.acquired, b)
    assert(cls(b, early) == LockClassification.NewlyAcquired, b)
    assert(rollbackOf(b, early).contains(RollbackResult.RolledBack), b)
    assert(refusedBy(cls(b, shared)).contains(A), b)
    assert(cls(b, idx("bkt-b", "idx-b1")) == LockClassification.NotAttempted, b)
    assert(env.state(early) == AdvLock.Free)
    assert(env.state(idx("bkt-b", "idx-b1")) == AdvLock.Absent)
    assert(Vector(shared, idx("bkt-a", "idx-a")).map(env.state) == aState)
    assert(b.heldByRun.isEmpty && b.possiblyHeldByRun.isEmpty, b)
  }

  // ---- 2. index-only overlap --------------------------------------------------------------------

  test("index-only overlap: refused on the shared index, B's new locks rolled back, A untouched") {
    val env = new Env()
    val shared = idx("bkt-shared", "idx-m")
    val aReq = Vector(graph("graph-a"), shared)
    val a = env.locks().acquire(A, "a-1", aReq)
    assert(a.acquired, a)
    val aState = aReq.map(env.state)

    val before = idx("bkt-shared", "idx-a")
    val after = idx("bkt-shared", "idx-z")
    val b = env.locks().acquire(B, "b-1", Vector(after, shared, graph("graph-b"), before))
    assert(!b.acquired, b)
    assert(b.locks.map(_.resource) == Vector(graph("graph-b"), before, shared, after), b)
    assert(cls(b, graph("graph-b")) == LockClassification.NewlyAcquired, b)
    assert(cls(b, before) == LockClassification.NewlyAcquired, b)
    assert(refusedBy(cls(b, shared)).contains(A), b)
    assert(refusedReason(cls(b, shared)).contains(A.value), b)
    assert(cls(b, after) == LockClassification.NotAttempted, b)
    assert(rollbackOf(b, graph("graph-b")).contains(RollbackResult.RolledBack), b)
    assert(rollbackOf(b, before).contains(RollbackResult.RolledBack), b)
    assert(rollbackOf(b, shared).isEmpty && rollbackOf(b, after).isEmpty, b)
    assert(env.state(graph("graph-b")) == AdvLock.Free)
    assert(env.state(before) == AdvLock.Free)
    assert(env.state(after) == AdvLock.Absent)
    assert(aReq.map(env.state) == aState)
    assert(env.state(shared) == held("a-1", A))
  }

  // ---- 3. disjoint ------------------------------------------------------------------------------

  test("disjoint resources: both runs acquire everything") {
    val env = new Env()
    val aReq = Vector(graph("graph-a"), idx("bkt", "idx-a1"), idx("bkt", "idx-a2"))
    val bReq = Vector(graph("graph-b"), idx("bkt", "idx-b1"), idx("bkt-2", "idx-a1"))
    val a = env.locks().acquire(A, "a-1", aReq)
    val b = env.locks().acquire(B, "b-1", bReq)
    assert(a.acquired && b.acquired, (a, b))
    assert(a.locks.forall(_.classification == LockClassification.NewlyAcquired))
    assert(b.locks.forall(_.classification == LockClassification.NewlyAcquired))
    assert(a.locks.forall(_.rollback.isEmpty) && b.locks.forall(_.rollback.isEmpty))
    assert(a.stoppedAt.isEmpty && b.stoppedAt.isEmpty)
    assert(a.heldByRun.toSet == aReq.toSet && b.heldByRun.toSet == bReq.toSet)
    aReq.foreach(r => assert(env.state(r) == held("a-1", A), r))
    bReq.foreach(r => assert(env.state(r) == held("b-1", B), r))
  }

  // ---- 4. partial acquisition -------------------------------------------------------------------

  test("partial acquisition rolls back only what this invocation moved from FREE") {
    val env = new Env()
    val g = graph("graph-1") // held on entry by this attempt
    val x1 = idx("bkt-1", "idx-1") // held by another attempt of A: adopted
    val x2 = idx("bkt-1", "idx-2") // FREE: newly acquired
    val x3 = idx("bkt-1", "idx-3") // held by B: refused
    val x4 = idx("bkt-1", "idx-4") // after the stop: not attempted
    assert(env.side.acquire(A, "a-attempt-1", Vector(g)).acquired)
    assert(env.side.acquire(A, "a-attempt-0", Vector(x1)).acquired)
    assert(env.side.acquire(B, "b-1", Vector(x3)).acquired)

    val r = env.locks().acquire(A, "a-attempt-1", Vector(x4, x3, x2, x1, g))
    assert(!r.acquired && r.rejected.isEmpty, r)
    assert(r.locks.map(_.resource) == Vector(g, x1, x2, x3, x4), "canonical order")
    assert(cls(r, g) == LockClassification.HeldOnEntry, r)
    assert(cls(r, x1) == LockClassification.Adopted("a-attempt-0"), r)
    assert(cls(r, x2) == LockClassification.NewlyAcquired, r)
    assert(refusedBy(cls(r, x3)).contains(B), r)
    assert(cls(r, x4) == LockClassification.NotAttempted, r)
    assert(rollbackOf(r, g).isEmpty && rollbackOf(r, x1).isEmpty, r)
    assert(rollbackOf(r, x2).contains(RollbackResult.RolledBack), r)
    assert(rollbackOf(r, x3).isEmpty && rollbackOf(r, x4).isEmpty, r)
    assert(r.stoppedAt.map(_.resource).contains(x3), r)
    assert(r.heldByRun.toSet == Set(g, x1), r)

    assert(env.state(g) == held("a-attempt-1", A))
    assert(env.state(x1) == held("a-attempt-1", A))
    assert(env.state(x2) == AdvLock.Free)
    assert(env.state(x3) == held("b-1", B))
    assert(env.state(x4) == AdvLock.Absent)
  }

  // ---- 5. same-run retry ------------------------------------------------------------------------

  test("same-run retry with the same token: every resource HeldOnEntry and no write") {
    val env = new Env()
    val req = Vector(graph("graph-1"), idx("bkt", "idx-1"), idx("bkt", "idx-2"))
    assert(env.locks().acquire(A, "a-1", req).acquired)
    val writes = env.backend.writeCallCount
    val snapshot = env.lockItems
    val again = env.locks().acquire(A, "a-1", req)
    assert(again.acquired, again)
    assert(again.locks.forall(_.classification == LockClassification.HeldOnEntry), again)
    assert(again.locks.forall(_.rollback.isEmpty), again)
    assert(env.backend.writeCallCount == writes, "a HeldOnEntry retry wrote to the store")
    assert(env.lockItems == snapshot)
  }

  test("same-run retry with a new token adopts, and stays protected after a later stop") {
    val env = new Env()
    val req = Vector(graph("graph-1"), idx("bkt", "idx-1"))
    assert(env.locks().acquire(A, "a-1", req).acquired)
    val adopt = env.locks().acquire(A, "a-2", req)
    assert(adopt.acquired, adopt)
    assert(adopt.locks.forall(_.classification == LockClassification.Adopted("a-1")), adopt)
    req.foreach(r => assert(env.state(r) == held("a-2", A), r))

    // The new attempt then stops at a resource held by B: its adopted locks are never rolled back.
    assert(env.side.acquire(B, "b-1", Vector(idx("bkt", "idx-9"))).acquired)
    val stop = env.locks().acquire(A, "a-3", req :+ idx("bkt", "idx-9"))
    assert(!stop.acquired)
    req.foreach { r =>
      assert(cls(stop, r) == LockClassification.Adopted("a-2"), stop)
      assert(rollbackOf(stop, r).isEmpty, stop)
      assert(env.state(r) == held("a-3", A), r)
    }
  }

  test("an older attempt's rollback after a newer attempt adopted its lock releases nothing") {
    val env = new Env()
    val mine = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    assert(env.side.acquire(B, "b-1", Vector(blocked)).acquired)
    // Attempt a-1 newly acquires `mine`, then is refused at `blocked`. Before it reads `blocked`,
    // a second attempt a-2 of the same run adopts `mine`.
    var adopted: Option[AcquireResult] = None
    env.port.beforeNth("get", LoadLockKeys.key(blocked), 1) {
      adopted = Some(env.side.acquire(A, "a-2", Vector(mine)))
    }
    val old = env.locks().acquire(A, "a-1", Vector(mine, blocked))
    assert(adopted.exists(_.acquired), adopted)
    assert(adopted.map(cls(_, mine)).contains(LockClassification.Adopted("a-1")), adopted)
    assert(!old.acquired)
    assert(cls(old, mine) == LockClassification.NewlyAcquired, old)
    assert(rollbackOf(old, mine).contains(RollbackResult.NotHeld("a-2", Some(A))), old)
    assert(env.state(mine) == held("a-2", A), "the old attempt released a-2's protection")
    assert(old.heldByRun.contains(mine), old)
  }

  test("adoption between the old attempt's rollback read and its rollback write survives") {
    for (attempts <- Vector(1, 4)) {
      val env = new Env(maxAttempts = attempts)
      val mine = graph("graph-1")
      val blocked = idx("bkt", "idx-held-by-b")
      assert(env.side.acquire(B, "b-1", Vector(blocked)).acquired)
      // Updates on `mine` by a-1: 1 = acquire compare-and-set, 2 = rollback compare-and-set.
      env.port.beforeNth("update", LoadLockKeys.key(mine), 2) {
        assert(env.side.acquire(A, "a-2", Vector(mine)).acquired)
      }
      val old = env.locks().acquire(A, "a-1", Vector(mine, blocked))
      assert(!old.acquired, attempts)
      assert(env.state(mine) == held("a-2", A), "attempts=" + attempts + ": " + old)
      assert(!rollbackOf(old, mine).contains(RollbackResult.RolledBack), old)
      assertRollbackConsistent(env, old, mine, "a-1", A)
    }
  }

  test("a different run presenting the holder's token is refused and changes nothing") {
    val env = new Env()
    val g = graph("graph-1")
    assert(env.locks().acquire(A, "shared-token", Vector(g)).acquired)
    val writes = env.backend.writeCallCount
    val b = env.locks().acquire(B, "shared-token", Vector(g))
    assert(!b.acquired)
    assert(refusedBy(cls(b, g)).contains(A), b)
    assert(env.state(g) == held("shared-token", A))
    assert(env.backend.writeCallCount == writes)
  }

  // ---- 6. lost acknowledgement ------------------------------------------------------------------

  test("lost ack, one attempt: not reported acquired, result matches store, retry recovers") {
    val env = new Env(maxAttempts = 1)
    val g = graph("graph-1")
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val first = env.locks().acquire(A, "a-1", Vector(g))
    assert(env.faults.persisted >= 1, "the lost-ack compare-and-set must really have applied")
    assert(!first.acquired, first)
    assert(isUncertain(cls(first, g)), first)
    assert(!first.heldByRun.contains(g) || first.possiblyHeldByRun.contains(g), first)
    assertRollbackConsistent(env, first, g, "a-1", A)

    for ((token, label) <- Vector("a-1" -> "same token", "a-2" -> "new token")) {
      val retry = env.locks(attempts = 4).acquire(A, token, Vector(g))
      assert(retry.acquired, label + ": " + retry)
      assert(env.state(g) == held(token, A), label)
    }
    assert(env.lockItems.size == 1)
  }

  test("lost ack on acquire and on rollback, one attempt: retained, reported, and recoverable") {
    val env = new Env(maxAttempts = 1)
    val g = graph("graph-1")
    val x1 = idx("bkt", "idx-1")
    val x2 = idx("bkt", "idx-2")
    // Two lost acks on x1: the acquiring compare-and-set and the rollback compare-and-set.
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement, times = 2)(
      _ == LoadLockKeys.key(x1).toString
    )
    val first = env.locks().acquire(A, "a-1", Vector(g, x1, x2))
    assert(!first.acquired, first)
    assert(cls(first, g) == LockClassification.NewlyAcquired, first)
    assert(isUncertain(cls(first, x1)), first)
    assert(cls(first, x2) == LockClassification.NotAttempted, first)
    assert(rollbackOf(first, g).contains(RollbackResult.RolledBack), first)
    assert(isRetained(rollbackOf(first, x1)), first)
    assert(first.possiblyHeldByRun.contains(x1), first)
    assert(!first.heldByRun.contains(x1), "an unconfirmed lock was reported held: " + first)
    assertRollbackConsistent(env, first, g, "a-1", A)
    assertRollbackConsistent(env, first, x1, "a-1", A)
    assert(env.state(g) == AdvLock.Free)
    assert(env.state(x1) == AdvLock.Free) // the second lost ack really freed it

    // Same shape, but the rollback fails before it applies: the lock stays with a-1.
    val env2 = new Env(maxAttempts = 1)
    env2.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(x1).toString)
    env2.port.beforeNth("update", LoadLockKeys.key(x1), 2) {
      env2.faults.inject("ddb.update", Fault.FailBefore(FailureClass.UnknownOutcome))(
        _ == LoadLockKeys.key(x1).toString
      )
    }
    val r = env2.locks().acquire(A, "a-1", Vector(g, x1, x2))
    assert(!r.acquired && isRetained(rollbackOf(r, x1)), r)
    assert(env2.state(x1) == held("a-1", A))
    assert(r.possiblyHeldByRun == Vector(x1), r)

    // While it is retained, another run is refused on it, naming A.
    val b = env2.side.acquire(B, "b-1", Vector(x1))
    assert(!b.acquired && refusedBy(cls(b, x1)).contains(A), b)
    assert(env2.state(x1) == held("a-1", A))

    // Recovery by a new attempt of A: x1 adopted, the rest newly acquired, each held once by A.
    val retry = env2.locks(attempts = 4).acquire(A, "a-2", Vector(g, x1, x2))
    assert(retry.acquired, retry)
    assert(cls(retry, x1) == LockClassification.Adopted("a-1"), retry)
    assert(cls(retry, g) == LockClassification.NewlyAcquired, retry)
    assert(cls(retry, x2) == LockClassification.NewlyAcquired, retry)
    Vector(g, x1, x2).foreach(res => assert(env2.state(res) == held("a-2", A), res))
    assert(env2.lockItems.size == 3)
  }

  test("lost ack, several attempts: acquired only after a read shows this token") {
    val env = new Env(maxAttempts = 4)
    val g = graph("graph-1")
    val key = LoadLockKeys.key(g).toString
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == key)
    val r = env.locks().acquire(A, "a-1", Vector(g))
    assert(r.acquired, r)
    assert(cls(r, g) == LockClassification.NewlyAcquired, r)
    assert(env.state(g) == held("a-1", A))
    val updateAt = env.port.log.indexOf("update " + key)
    assert(updateAt >= 0, env.port.log)
    assert(
      env.port.log.indexWhere(_ == "get " + key, updateAt + 1) > updateAt,
      "no confirming read after the lost acknowledgement: " + env.port.log
    )
  }

  test("lost ack, several attempts, then a refusal: the confirmed own write is rolled back") {
    val env = new Env(maxAttempts = 4)
    val g = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    assert(env.side.acquire(B, "b-1", Vector(blocked)).acquired)
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r = env.locks().acquire(A, "a-1", Vector(g, blocked))
    assert(!r.acquired)
    // The lock was FREE on the first read: it must be NewlyAcquired, not HeldOnEntry, or it leaks.
    assert(cls(r, g) == LockClassification.NewlyAcquired, r)
    assert(rollbackOf(r, g).contains(RollbackResult.RolledBack), r)
    assert(env.state(g) == AdvLock.Free, "the lost-ack write leaked as a held lock")
    assert(env.state(blocked) == held("b-1", B))
  }

  test("lost ack on an adoption, several attempts: Adopted, and not rolled back at a stop") {
    val env = new Env(maxAttempts = 4)
    val g = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    assert(env.side.acquire(A, "a-1", Vector(g)).acquired)
    assert(env.side.acquire(B, "b-1", Vector(blocked)).acquired)
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r = env.locks().acquire(A, "a-2", Vector(g, blocked))
    assert(!r.acquired)
    assert(cls(r, g) == LockClassification.Adopted("a-1"), r)
    assert(rollbackOf(r, g).isEmpty, r)
    assert(env.state(g) == held("a-2", A))
    assert(r.heldByRun.contains(g), r)
  }

  test("lost ack on an adoption, one attempt: not reported held, never rolled back") {
    val env = new Env(maxAttempts = 1)
    val g = graph("graph-1")
    assert(env.side.acquire(A, "a-1", Vector(g)).acquired)
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r = env.locks().acquire(A, "a-2", Vector(g))
    assert(!r.acquired, r)
    assert(!cls(r, g).isHeld, r)
    assert(rollbackOf(r, g).isEmpty, r)
    assert(r.possiblyHeldByRun.contains(g), r)
    assert(env.state(g) == held("a-2", A)) // the adoption applied; the run is still protected
    val retry = env.locks(attempts = 4).acquire(A, "a-2", Vector(g))
    assert(retry.acquired && cls(retry, g) == LockClassification.HeldOnEntry, retry)
  }

  // ---- 7. ambiguous write outcomes on rollback and release ---------------------------------------

  private def stoppedAfterNew(env: Env, blocked: LoadResource): Unit =
    assert(env.side.acquire(B, "b-1", Vector(blocked)).acquired)

  test("unknown outcome on a rollback that did not apply: RetainedUncertain, lock still held") {
    val env = new Env(maxAttempts = 1)
    val mine = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    stoppedAfterNew(env, blocked)
    env.port.beforeNth("update", LoadLockKeys.key(mine), 2) {
      env.faults.inject("ddb.update", Fault.FailBefore(FailureClass.UnknownOutcome))(
        _ == LoadLockKeys.key(mine).toString
      )
    }
    val r = env.locks().acquire(A, "a-1", Vector(mine, blocked))
    assert(!r.acquired)
    assert(cls(r, mine) == LockClassification.NewlyAcquired, r)
    assert(isRetained(rollbackOf(r, mine)), r)
    assert(env.state(mine) == held("a-1", A))
    assert(r.possiblyHeldByRun.contains(mine), r)
    assertRollbackConsistent(env, r, mine, "a-1", A)
  }

  test("lost ack on a rollback that applied: never reported RolledBack without a read") {
    val env = new Env(maxAttempts = 1)
    val mine = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    stoppedAfterNew(env, blocked)
    env.port.beforeNth("update", LoadLockKeys.key(mine), 2) {
      env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
        _ == LoadLockKeys.key(mine).toString
      )
    }
    val r = env.locks().acquire(A, "a-1", Vector(mine, blocked))
    assert(!r.acquired)
    assert(env.state(mine) == AdvLock.Free) // it applied
    assert(isRetained(rollbackOf(r, mine)), "with one attempt there is no confirming read: " + r)
    assertRollbackConsistent(env, r, mine, "a-1", A)
  }

  test("lost ack on a rollback with retries: RolledBack confirmed by the read-back") {
    val env = new Env(maxAttempts = 4)
    val mine = graph("graph-1")
    val blocked = idx("bkt", "idx-held-by-b")
    stoppedAfterNew(env, blocked)
    env.port.beforeNth("update", LoadLockKeys.key(mine), 2) {
      env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
        _ == LoadLockKeys.key(mine).toString
      )
    }
    val r = env.locks().acquire(A, "a-1", Vector(mine, blocked))
    assert(rollbackOf(r, mine).contains(RollbackResult.RolledBack), r)
    assert(env.state(mine) == AdvLock.Free)
  }

  test("ambiguous release outcomes are never reported Released without confirmation") {
    val g = graph("graph-1")
    def setup(attempts: Int): Env = {
      val env = new Env(maxAttempts = attempts)
      assert(env.side.acquire(A, "a-1", Vector(g)).acquired)
      toState(env, A, RunState.Abandoned)
      env
    }
    // Unknown outcome, not applied, one attempt.
    val e1 = setup(1)
    e1.faults.inject("ddb.update", Fault.FailBefore(FailureClass.UnknownOutcome))(
      _ == LoadLockKeys.key(g).toString
    )
    val r1 = e1.locks().release(A, Vector(g))
    assert(r1.refused.isEmpty, r1)
    assert(r1.resources.map(_._2).forall(_.isInstanceOf[ReleaseOutcome.Failed]), r1)
    assert(e1.state(g) == held("a-1", A))
    // Lost ack, applied, one attempt.
    val e2 = setup(1)
    e2.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r2 = e2.locks().release(A, Vector(g))
    assert(r2.resources.map(_._2).forall(_.isInstanceOf[ReleaseOutcome.Failed]), r2)
    assert(e2.state(g) == AdvLock.Free)
    assert(e2.locks().release(A, Vector(g)).resources == Vector(g -> ReleaseOutcome.AlreadyFree))
    // Lost ack, applied, with retries: confirmed by a read.
    val e3 = setup(4)
    e3.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r3 = e3.locks().release(A, Vector(g))
    assert(r3.resources == Vector(g -> ReleaseOutcome.Released), r3)
    assert(e3.state(g) == AdvLock.Free)
  }

  // ---- 8. terminal release ----------------------------------------------------------------------

  private def toState(env: Env, run: RunId, target: RunState): Unit = {
    val l = env.ledger
    assert(l.create(ledgerEntry(run, Vector(StoreKind.S3))).forall(_.outcome.succeeded))
    def step(from: RunState, to: RunState): Unit = {
      val r = l.transition(run, from, to)
      assert(r.outcome.succeeded, r)
    }
    def stage(from: StageState, to: StageState): Unit = {
      val r = l.transitionStage(run, StoreKind.S3, from, to)
      assert(r.outcome.succeeded, r)
    }
    target match {
      case RunState.Planned    => ()
      case RunState.Loading    => step(RunState.Planned, RunState.Loading)
      case RunState.Validating =>
        step(RunState.Planned, RunState.Loading)
        step(RunState.Loading, RunState.Validating)
      case RunState.Published =>
        step(RunState.Planned, RunState.Loading)
        stage(StageState.Pending, StageState.Loading)
        stage(StageState.Loading, StageState.Loaded)
        stage(StageState.Loaded, StageState.Verified)
        step(RunState.Loading, RunState.Validating)
        step(RunState.Validating, RunState.Published)
      case RunState.Failed =>
        step(RunState.Planned, RunState.Loading)
        step(RunState.Loading, RunState.Failed)
      case RunState.Abandoned => step(RunState.Planned, RunState.Abandoned)
    }
    assert(ok(l.read(run)).map(_.state).contains(target))
  }

  private val nonTerminal: Vector[Option[RunState]] =
    Vector(None) ++
      Vector(RunState.Planned, RunState.Loading, RunState.Validating, RunState.Failed).map(Some(_))

  for (st <- nonTerminal) {
    val label = st.fold("an absent run")(_.wire)
    test("release is refused with no lock write for " + label) {
      val env = new Env()
      val req = Vector(graph("graph-1"), idx("bkt", "idx-1"))
      assert(env.side.acquire(A, "a-1", req).acquired)
      st.foreach(s => toState(env, A, s))
      val writes = env.backend.writeCallCount
      val snapshot = env.lockItems
      val r = env.locks().release(A, req)
      assert(r.refused.isDefined, r)
      assert(r.resources.isEmpty, r)
      assert(env.backend.writeCallCount == writes, "a refused release wrote")
      assert(env.lockItems == snapshot)
      req.foreach(res => assert(env.state(res) == held("a-1", A)))
      val b = env.side.acquire(B, "b-1", req)
      assert(!b.acquired, "B took a lock A still holds in " + label)
    }
  }

  for (terminal <- Vector(RunState.Published, RunState.Abandoned)) {
    test("after " + terminal.wire + " release frees only that run's locks; another run acquires") {
      val env = new Env()
      val mine = Vector(graph("graph-1"), idx("bkt", "idx-1"))
      val theirs = idx("bkt", "idx-2")
      assert(env.side.acquire(A, "a-1", mine).acquired)
      assert(env.side.acquire(B, "b-1", Vector(theirs)).acquired)
      toState(env, A, terminal)
      val r = env.locks().release(A, mine :+ theirs)
      assert(r.refused.isEmpty, r)
      val outcomes = r.resources.toMap
      mine.foreach(res => assert(outcomes.get(res).contains(ReleaseOutcome.Released), r))
      outcomes.get(theirs) match {
        case Some(ReleaseOutcome.Refused(_, holder)) => assert(holder.contains(B), r)
        case other => fail("expected Refused for B's lock, got " + other)
      }
      mine.foreach(res => assert(env.state(res) == AdvLock.Free))
      assert(env.state(theirs) == held("b-1", B))
      val c = env.locks().acquire(C, "c-1", mine)
      assert(c.acquired, c)
      mine.foreach(res => assert(env.state(res) == held("c-1", C)))
    }
  }

  test("FAILED keeps its locks until ABANDONED, then release frees them") {
    val env = new Env()
    val req = Vector(graph("graph-1"))
    assert(env.side.acquire(A, "a-1", req).acquired)
    toState(env, A, RunState.Failed)
    assert(env.locks().release(A, req).refused.isDefined)
    assert(env.state(req.head) == held("a-1", A))
    assert(env.ledger.transition(A, RunState.Failed, RunState.Abandoned).outcome.succeeded)
    val r = env.locks().release(A, req)
    assert(r.resources == Vector(req.head -> ReleaseOutcome.Released), r)
    assert(env.state(req.head) == AdvLock.Free)
  }

  // ---- 9. key aliasing and stored identity ------------------------------------------------------

  test("bucket/index pairs whose concatenations coincide never share a lock key") {
    val env = new Env()
    val p = idx("a.b", "c")
    val q = idx("a", "b.c")
    assert(LoadLockKeys.key(p) != LoadLockKeys.key(q))
    val a = env.locks().acquire(A, "a-1", Vector(p))
    val b = env.locks().acquire(B, "b-1", Vector(q))
    assert(a.acquired && b.acquired, (a, b))
    assert(env.state(p) == held("a-1", A) && env.state(q) == held("b-1", B))

    val g = graph("a.b")
    val gi = idx("a", "b")
    assert(LoadLockKeys.key(g) != LoadLockKeys.key(gi))
    assert(env.locks().acquire(A, "a-1", Vector(g)).acquired)
    assert(env.locks().acquire(B, "b-1", Vector(gi)).acquired)
    assert(env.state(g) == held("a-1", A) && env.state(gi) == held("b-1", B))
  }

  test("over a component alphabet, keys are injective and decode back to their resource") {
    val parts = Vector("a", "b", "c", "a.b", "b.c", "a.b.c", "a-b", "a_b", "ab", "abc", "0", "lock")
    val resources: Vector[LoadResource] =
      parts.map(graph) ++ (for { x <- parts; y <- parts } yield idx(x, y))
    val keys = resources.map(LoadLockKeys.key)
    assert(keys.distinct.size == resources.size)
    assert(keys.map(_.pk).distinct.size == resources.size)
    resources.foreach(r => assert(LoadLockKeys.resourceOf(LoadLockKeys.key(r).pk).contains(r), r))
    keys.foreach(k => assert(k.pk.startsWith("LOCK#") && !k.pk.startsWith("RUN#"), k))
  }

  test("separator-bearing or out-of-grammar components are rejected before any store call") {
    val bad = Vector(
      "a#b",
      "#",
      "a#",
      "#a",
      "LOCK#x",
      "a|b",
      "a/b",
      "a b",
      "A",
      "aB",
      "",
      "-a",
      ".a",
      "_a",
      "é",
      "a\u0000",
      "x" * 64
    )
    for (v <- bad; r <- Vector(graph(v), idx(v, "ok"), idx("ok", v))) {
      val env = new Env()
      val acq = env.locks().acquire(A, "a-1", Vector(graph("fine"), r))
      assert(acq.rejected.isDefined && !acq.acquired && acq.locks.isEmpty, r)
      val rel = env.locks().release(A, Vector(r))
      assert(rel.refused.isDefined && rel.resources.isEmpty, r)
      assert(env.port.callCount == 0, "store called for " + r + ": " + env.port.log)
      assert(env.lockItems.isEmpty)
    }
    assert(LoadLockKeys.componentProblem("c", "x" * 63).isEmpty)
  }

  test("a stored item whose identity differs from the request is refused, never free") {
    val env = new Env()
    val locks = env.locks()
    val requested = idx("a", "b.c")
    val key = LoadLockKeys.key(requested)
    val keyAttrs = Map(
      KeySchema.PartitionKey -> AttrValue.S(key.pk),
      KeySchema.SortKey -> AttrValue.S(key.sk)
    )
    val impostors: Vector[(String, Item)] = Vector(
      "another index's identity under this key" -> Item(
        locks.freeItem(idx("a.b", "c")).attributes ++ keyAttrs
      ),
      "a graph target's identity under this key" -> Item(
        locks.freeItem(graph("a.b.c")).attributes ++ keyAttrs
      ),
      "right fields, wrong contentHash" -> locks
        .freeItem(requested)
        .updated(CommonAttributes.ContentHash, AttrValue.S(locks.identityHash(idx("a.b", "c")))),
      "wrong recordType" -> locks
        .freeItem(requested)
        .updated(CommonAttributes.RecordType, AttrValue.S("load-lock-v0")),
      "missing indexName" -> Item(locks.freeItem(requested).attributes - "indexName"),
      "FREE with a holderRun" -> locks
        .freeItem(requested)
        .updated(LoadLocks.HolderRun, AttrValue.S(B.value)),
      "held with no holderRun" -> Item(
        locks.freeItem(requested).updated(LoadLocks.Holder, AttrValue.S("b-1")).attributes -
          LoadLocks.HolderRun
      ),
      "held with a NULL holderRun" -> locks
        .freeItem(requested)
        .updated(LoadLocks.Holder, AttrValue.S("b-1")),
      "held with a malformed holderRun" -> locks
        .freeItem(requested)
        .updated(LoadLocks.Holder, AttrValue.S("b-1"))
        .updated(LoadLocks.HolderRun, AttrValue.S("not-a-run")),
      "held by an out-of-grammar token" -> locks
        .freeItem(requested)
        .updated(LoadLocks.Holder, AttrValue.S("b 1"))
        .updated(LoadLocks.HolderRun, AttrValue.S(B.value)),
      "holder is not a string" -> locks
        .freeItem(requested)
        .updated(LoadLocks.Holder, AttrValue.n(0))
    )
    for ((label, planted) <- impostors) {
      val e = new Env()
      e.plant(planted)
      val updatesBefore = e.port.log.count(_.startsWith("update"))
      val r = e.locks().acquire(A, "a-1", Vector(requested))
      assert(!r.acquired, label + ": " + r)
      assert(cls(r, requested).isInstanceOf[LockClassification.Refused], label + ": " + r)
      assert(e.port.log.count(_.startsWith("update")) == updatesBefore, label + ": " + e.port.log)
      assert(e.lockItems == Vector(planted), label + ": the planted item was changed")
      // Release of the planted item is refused too (after a terminal ledger state).
      toState(e, A, RunState.Abandoned)
      val rel = e.locks().release(A, Vector(requested))
      assert(
        rel.resources.forall(_._2.isInstanceOf[ReleaseOutcome.Refused]),
        label + ": " + rel
      )
      assert(e.lockItems == Vector(planted), label + ": release changed the planted item")
    }
  }

  // ---- 10. interleavings ------------------------------------------------------------------------

  /** Runs B's whole acquire before each successive store call of A's acquire, and checks that at
    * most one run holds any resource, that exactly one run acquires, and that the loser leaves no
    * lock held.
    */
  private def interleave(aReq: Vector[LoadResource], bReq: Vector[LoadResource], attempts: Int) = {
    val probe = new Env(maxAttempts = attempts)
    assert(probe.locks().acquire(A, "a-1", aReq).acquired)
    val n = probe.port.callCount
    assert(n > 0)
    for (k <- 1 to n + 1) {
      val env = new Env(maxAttempts = attempts)
      var bOpt: Option[AcquireResult] = None
      env.port.beforeCall(k) { bOpt = Some(env.side.acquire(B, "b-1", bReq)) }
      val a = env.locks().acquire(A, "a-1", aReq)
      val b = bOpt.getOrElse(env.side.acquire(B, "b-1", bReq))
      val where = "attempts=" + attempts + " k=" + k + " of " + n + ": A=" + a + " B=" + b
      assert(!(a.acquired && b.acquired), where)
      assert(a.acquired ^ b.acquired, where)
      val all = (aReq ++ bReq).distinct
      all.foreach { r =>
        val s = env.state(r)
        assert(
          s == AdvLock.Absent || s == AdvLock.Free || s == held("a-1", A) || s == held("b-1", B),
          where + " " + r + " " + s
        )
      }
      val (win, winTok, winReq, loseRes) =
        if (a.acquired) (A, "a-1", aReq, b) else (B, "b-1", bReq, a)
      winReq.foreach(r => assert(env.state(r) == held(winTok, win), where + " " + r))
      assert(loseRes.possiblyHeldByRun.isEmpty && loseRes.heldByRun.isEmpty, where)
      assert(env.lockItems.forall(_.string(LoadLocks.HolderRun).forall(_ == win.value)), where)
    }
  }

  test("every interleaving of two runs over overlapping sets leaves one holder per resource") {
    val shared = graph("graph-shared")
    val x = idx("bkt", "idx-x")
    val y = idx("bkt", "idx-y")
    for (attempts <- Vector(1, 4)) {
      interleave(Vector(graph("graph-a"), shared, x), Vector(shared, y, x), attempts)
      interleave(Vector(graph("graph-a"), x, y), Vector(graph("graph-b"), y), attempts)
      interleave(Vector(x, y), Vector(y, x), attempts)
    }
  }

  test("an uncertain lock blocks another run until the holder recovers or rolls back") {
    val env = new Env(maxAttempts = 1)
    val g = graph("graph-1")
    env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    var during: Option[AcquireResult] = None
    // Between A's uncertain compare-and-set and A's rollback read, B tries.
    env.port.beforeNth("get", LoadLockKeys.key(g), 3) {
      during = Some(env.side.acquire(B, "b-1", Vector(g)))
    }
    val a = env.locks().acquire(A, "a-1", Vector(g))
    assert(!a.acquired)
    assert(during.isDefined, env.port.log)
    assert(!during.get.acquired && refusedBy(cls(during.get, g)).contains(A), during)
    assertRollbackConsistent(env, a, g, "a-1", A)
  }

  // ---- further adversarial cases ----------------------------------------------------------------

  test("invalid attempt tokens and requests are rejected before any store call") {
    val tokens: Vector[String] =
      Vector("FREE", "", "a b", "a#b", "-a", ".a", "x" * 129, null, "té", "a\nb")
    for (t <- tokens) {
      val env = new Env()
      val r = env.locks().acquire(A, t, Vector(graph("graph-1")))
      assert(r.rejected.isDefined && !r.acquired && r.locks.isEmpty, String.valueOf(t))
      assert(env.port.callCount == 0, String.valueOf(t))
    }
    assert(AttemptToken.problem("x" * 128).isEmpty)
    val requests: Vector[(RunId, Vector[LoadResource])] = Vector(
      (A, Vector.empty),
      (A, null),
      (A, Vector[LoadResource](null)),
      (A, Vector(graph("graph-1"), graph("graph-1"))),
      (null, Vector(graph("graph-1")))
    )
    for ((run, req) <- requests) {
      val env = new Env()
      val r = env.locks().acquire(run, "a-1", req)
      assert(r.rejected.isDefined && !r.acquired, String.valueOf(req))
      val rel = env.locks().release(run, req)
      assert(rel.refused.isDefined && rel.resources.isEmpty, String.valueOf(req))
      assert(env.port.callCount == 0, String.valueOf(req) + " " + env.port.log)
    }
  }

  test("a read failure is never treated as FREE") {
    for (
      cls0 <- Vector(FailureClass.Transient, FailureClass.Throttled, FailureClass.UnknownOutcome)
    ) {
      // The item exists FREE; every read of it fails.
      val env = new Env(maxAttempts = 4)
      val g = graph("graph-1")
      env.plant(env.locks().freeItem(g))
      env.faults.inject("ddb.get", Fault.FailBefore(cls0), times = 100)(
        _ == LoadLockKeys.key(g).toString
      )
      val r = env.locks().acquire(A, "a-1", Vector(g))
      assert(!r.acquired && !cls(r, g).isHeld, cls0.wire + ": " + r)
      assert(env.port.log.count(_.startsWith("update")) == 0, cls0.wire + ": " + env.port.log)
      assert(env.state(g) == AdvLock.Free)

      // The existence read succeeds, the classifying read fails.
      val env2 = new Env(maxAttempts = 1)
      env2.port.beforeNth("get", LoadLockKeys.key(g), 2) {
        env2.faults.inject("ddb.get", Fault.FailBefore(cls0))(_ == LoadLockKeys.key(g).toString)
      }
      val r2 = env2.locks().acquire(A, "a-1", Vector(g))
      assert(!r2.acquired && !cls(r2, g).isHeld, cls0.wire + ": " + r2)
      assert(env2.port.log.count(_.startsWith("update")) == 0, env2.port.log)
      assert(env2.state(g) != held("a-1", A))
    }
  }

  test("injected store failures never yield acquired without a confirming read") {
    val g = graph("graph-1")
    val key = LoadLockKeys.key(g).toString
    val faults: Vector[Fault] = Vector(
      Fault.FailBefore(FailureClass.Transient),
      Fault.FailBefore(FailureClass.Throttled),
      Fault.FailBefore(FailureClass.UnknownOutcome),
      Fault.FailBefore(FailureClass.PermanentValidation),
      Fault.LoseAcknowledgement
    )
    for (f <- faults; attempts <- Vector(1, 4); op <- Vector("ddb.update", "ddb.put")) {
      val env = new Env(maxAttempts = attempts)
      env.faults.inject(op, f, times = 10)(_ == key)
      val r = env.locks().acquire(A, "a-1", Vector(g))
      val where = f.toString + " on " + op + " attempts=" + attempts + ": " + r
      if (r.acquired) {
        assert(env.state(g) == held("a-1", A), where)
        val lastUpdate = env.port.log.lastIndexWhere(_.startsWith("update"))
        assert(env.port.log.indexWhere(_ == "get " + key, lastUpdate + 1) > lastUpdate, where)
      } else {
        assert(env.state(g) != held("a-1", A) || r.possiblyHeldByRun.contains(g), where)
        lockOf(r, g).rollback.foreach(_ => assertRollbackConsistent(env, r, g, "a-1", A))
      }
      if (f == Fault.FailBefore(FailureClass.PermanentValidation))
        assert(!r.acquired, where)
    }
  }

  test("a lock created by a lost-ack put is still classified and acquired safely") {
    val env = new Env(maxAttempts = 4)
    val g = graph("graph-1")
    env.faults.inject("ddb.put", Fault.LoseAcknowledgement)(_ == LoadLockKeys.key(g).toString)
    val r = env.locks().acquire(A, "a-1", Vector(g))
    assert(r.acquired && cls(r, g) == LockClassification.NewlyAcquired, r)
    assert(env.state(g) == held("a-1", A))
    assert(env.lockItems.size == 1)
  }

  test("an ABANDONED run cannot release a lock that another run took after it") {
    val env = new Env()
    val g = graph("graph-1")
    assert(env.side.acquire(A, "a-1", Vector(g)).acquired)
    toState(env, A, RunState.Abandoned)
    assert(env.locks().release(A, Vector(g)).resources == Vector(g -> ReleaseOutcome.Released))
    assert(env.side.acquire(B, "b-1", Vector(g)).acquired)
    val again = env.locks().release(A, Vector(g))
    again.resources.head._2 match {
      case ReleaseOutcome.Refused(_, holder) => assert(holder.contains(B), again)
      case other                             => fail("expected Refused, got " + other)
    }
    assert(env.state(g) == held("b-1", B))
  }

  // ---- R1-1: a same-token invocation lands between this invocation's read and its FREE CAS ---
  //
  // Record 006, R1-1. A ConditionFailed reply proves this invocation's write did not apply, so a
  // later read showing this token is HeldOnEntry, never NewlyAcquired, and is never rolled back.

  private val r11Stops = Vector("refused at Y", "reads of Y fail to the bound")

  for (stop <- r11Stops; attempts <- Vector(1, 4)) {
    test(
      "R1-1: a same-token acquire racing the FREE CAS is not rolled back (" + stop + ", " +
        attempts + " attempts)"
    ) {
      val env = new Env(maxAttempts = attempts)
      val x = graph("graph-x")
      val y = idx("bkt", "idx-y")
      if (stop == r11Stops(0)) assert(env.side.acquire(B, "b-1", Vector(y)).acquired)
      var i2: Option[AcquireResult] = None
      env.port.beforeNth("update", LoadLockKeys.key(x), 1) {
        // I2: same run, same token, returns holding X and may start writing under it.
        i2 = Some(env.side.acquire(A, "t-1", Vector(x)))
        if (stop == r11Stops(1))
          env.faults.inject("ddb.get", Fault.FailBefore(FailureClass.Transient), times = 1000)(
            _ == LoadLockKeys.key(y).toString
          )
      }
      val i1 = env.locks().acquire(A, "t-1", Vector(x, y))
      val where = stop + ", attempts=" + attempts + ": I1=" + i1 + " I2=" + i2
      assert(i2.exists(_.acquired), where)
      assert(i2.map(cls(_, x)).contains(LockClassification.NewlyAcquired), where)
      assert(!i1.acquired, where)

      val cx = cls(i1, x)
      // With retries I1 re-reads and finds its own token held on entry by I2. With one attempt the
      // ConditionFailed ends the loop: nothing of I1 is in effect, so it must not claim the lock.
      if (attempts > 1) {
        assert(cx == LockClassification.HeldOnEntry, where)
        if (stop == r11Stops(0)) assert(refusedBy(cls(i1, y)).contains(B), where)
        else assert(cls(i1, y).isInstanceOf[LockClassification.Failed], where)
      } else
        assert(cx.isInstanceOf[LockClassification.Failed], where)
      assert(cx != LockClassification.NewlyAcquired && !isUncertain(cx), where)
      assert(rollbackOf(i1, x).isEmpty, "I1 rolled back I2's protection: " + where)
      assert(!i1.possiblyHeldByRun.contains(x) || env.state(x) == held("t-1", A), where)

      assert(env.state(x) == held("t-1", A), "X freed under I2: " + where)
      env.faults.clear()
      val other = env.side.acquire(C, "c-1", Vector(x))
      assert(!other.acquired && refusedBy(cls(other, x)).contains(A), where + " C=" + other)
      assert(env.state(x) == held("t-1", A), where)
    }
  }

  // ---- R1-2: the adoption target is freed before the adoption CAS lands ----------------------
  //
  // Record 006, R1-2. When a later read shows FREE, a lock this invocation then takes from FREE is
  // NewlyAcquired (or Uncertain at the bound), never Adopted or AdoptionUncertain, and is rolled
  // back when acquisition stops.

  private def isAdoptionClass(c: LockClassification): Boolean =
    c.isInstanceOf[LockClassification.Adopted] ||
      c.isInstanceOf[LockClassification.AdoptionUncertain]

  private val r12Frees = Vector("out-of-band FREE", "release after ABANDONED")

  private def r12Env(attempts: Int, freeBy: String): (Env, LoadResource, LoadResource) = {
    val env = new Env(maxAttempts = attempts)
    val x = graph("graph-x")
    val y = idx("bkt", "idx-y")
    assert(env.side.acquire(A, "t-old", Vector(x)).acquired)
    assert(env.side.acquire(B, "b-1", Vector(y)).acquired)
    if (freeBy == r12Frees(1)) toState(env, A, RunState.Abandoned)
    // Update 1 on X by t-new is the adoption CAS; t-old's lock is freed just before it lands.
    env.port.beforeNth("update", LoadLockKeys.key(x), 1) {
      if (freeBy == r12Frees(0)) env.plant(env.side.freeItem(x))
      else {
        val rel = env.side.release(A, Vector(x))
        assert(rel.resources == Vector(x -> ReleaseOutcome.Released), rel)
      }
      assert(env.state(x) == AdvLock.Free)
    }
    (env, x, y)
  }

  for (freeBy <- r12Frees) {
    test(
      "R1-2: retaken from FREE after a failed adoption is NewlyAcquired and rolled back (" +
        freeBy + ")"
    ) {
      val (env, x, y) = r12Env(4, freeBy)
      val r = env.locks().acquire(A, "t-new", Vector(x, y))
      assert(!r.acquired, r)
      assert(cls(r, x) == LockClassification.NewlyAcquired, r)
      assert(!isAdoptionClass(cls(r, x)), r)
      assert(refusedBy(cls(r, y)).contains(B), r)
      assert(rollbackOf(r, x).contains(RollbackResult.RolledBack), r)
      assert(env.state(x) == AdvLock.Free, "the lock taken from FREE leaked")
      assert(!r.heldByRun.contains(x) && !r.possiblyHeldByRun.contains(x), r)
      assert(env.state(y) == held("b-1", B))
    }

    test(
      "R1-2: retaken from FREE with a lost ack, several attempts: NewlyAcquired, rolled back (" +
        freeBy + ")"
    ) {
      val (env, x, y) = r12Env(4, freeBy)
      // Update 2 on X is the FREE CAS: it applies and its acknowledgement is lost.
      env.port.beforeNth("update", LoadLockKeys.key(x), 2) {
        env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
          _ == LoadLockKeys.key(x).toString
        )
      }
      val r = env.locks().acquire(A, "t-new", Vector(x, y))
      assert(!r.acquired, r)
      assert(cls(r, x) == LockClassification.NewlyAcquired, r)
      assert(rollbackOf(r, x).contains(RollbackResult.RolledBack), r)
      assert(env.state(x) == AdvLock.Free, "the lost-ack write from FREE leaked")
      assert(!r.heldByRun.contains(x) && !r.possiblyHeldByRun.contains(x), r)
    }

    test(
      "R1-2: retaken from FREE with a lost ack at the bound: Uncertain, not AdoptionUncertain (" +
        freeBy + ")"
    ) {
      val (env, x, y) = r12Env(2, freeBy)
      env.port.beforeNth("update", LoadLockKeys.key(x), 2) {
        env.faults.inject("ddb.update", Fault.LoseAcknowledgement)(
          _ == LoadLockKeys.key(x).toString
        )
      }
      val r = env.locks().acquire(A, "t-new", Vector(x, y))
      assert(!r.acquired, r)
      assert(isUncertain(cls(r, x)), r)
      assert(!isAdoptionClass(cls(r, x)), r)
      assert(cls(r, y) == LockClassification.NotAttempted, r)
      assert(rollbackOf(r, x).isDefined, "an Uncertain lock taken from FREE was not rolled back")
      assertRollbackConsistent(env, r, x, "t-new", A)
      assert(env.state(x) == AdvLock.Free, r)
    }

    test(
      "R1-2: one attempt, adoption meets ConditionFailed: nothing claimed, X stays FREE (" +
        freeBy + ")"
    ) {
      val (env, x, y) = r12Env(1, freeBy)
      val r = env.locks().acquire(A, "t-new", Vector(x, y))
      assert(!r.acquired, r)
      assert(!cls(r, x).isHeld && !isAdoptionClass(cls(r, x)), r)
      assert(!r.heldByRun.contains(x) && !r.possiblyHeldByRun.contains(x), r)
      assert(env.state(x) == AdvLock.Free, r)
    }
  }

  // ---- R1-3: concurrent release reporting -----------------------------------------------------

  test("R1-3: a release whose CAS meets another caller's release reports AlreadyFree") {
    for (attempts <- Vector(1, 4)) {
      val env = new Env(maxAttempts = attempts)
      val x = graph("graph-x")
      assert(env.side.acquire(A, "t-1", Vector(x)).acquired)
      toState(env, A, RunState.Abandoned)
      var call2: Option[ReleaseResult] = None
      env.port.beforeNth("update", LoadLockKeys.key(x), 1) {
        call2 = Some(env.side.release(A, Vector(x)))
      }
      val call1 = env.locks().release(A, Vector(x))
      val where = "attempts=" + attempts + ": call1=" + call1 + " call2=" + call2
      assert(call2.map(_.resources).contains(Vector(x -> ReleaseOutcome.Released)), where)
      val outcome = call1.resources.toMap.get(x)
      assert(
        !outcome.contains(ReleaseOutcome.Released),
        "call1 claimed another call's write: " + where
      )
      if (attempts > 1) assert(outcome.contains(ReleaseOutcome.AlreadyFree), where)
      else assert(outcome.exists(_.isInstanceOf[ReleaseOutcome.Failed]), where)
      assert(env.state(x) == AdvLock.Free, where)
    }
  }
}
