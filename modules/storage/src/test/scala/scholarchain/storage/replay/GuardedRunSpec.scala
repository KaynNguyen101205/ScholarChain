package scholarchain.storage.replay

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.neptune.*
import scholarchain.storage.replay.PreWriteGuardSpec.{
  Call,
  CallKind,
  CallLog,
  SpyNeptune,
  SpyObjects,
  SpyTables,
  SpyVectors,
  run2,
  topicDoc,
  topicKey,
  topicPart,
  topicSpec,
  trace
}
import scholarchain.storage.replay.StageHarness as H
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** WO-7C-3: the production whole-run entry point `GuardedRunCoordinator.execute`, with the
  * production `GraphStage` and `VectorStage` over fake ports. LOCAL FIXTURE RESULTS.
  *
  * Every port is wrapped in a spy that records each call at method ENTRY, so a failed or
  * rolled-back write is still visible. Seeding uses the raw fakes before any spied call. Attempted
  * writes are counted in three groups: coordination (RunLedger table: ledger, stage, target-set and
  * lock items), stage data (every other write), and publication-pointer writes.
  */
class GuardedRunSpec extends AnyFunSuite {

  import GuardedRunSpec.*

  // ---- T1: late collision and late read failures ------------------------------------------------

  test("T1 a foreign vector in the second batch stops the run: zero data and pointer writes") {
    val w = new World
    w.seedVectors(topicSpec, Vector(topicDoc(120, run2)))
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(withTopic), "t1-collision")
    info("T1 collision trace: " + trace(w.log))
    assert(r.outcome == GuardedRunOutcome.GuardStopped)
    r.guard match {
      case Some(PreWriteOutcome.Refused(fs, _)) =>
        assert(
          fs.map(f => f.kind -> f.subject) ==
            Vector(
              FindingKind.ForeignOwnership -> ("vector " + topicSpec.indexName + " " + topicKey(
                120
              ))
            )
        )
      case other => fail("expected a refusal, got " + other)
    }
    assert(r.acquire.exists(_.acquired))
    assert(getVectorsOf(w.log.calls, topicSpec.indexName) == Vector("keys=100", "keys=50"))
    assertNoDataOrPointer(w.log.calls, r)
    assert(r.ledgerPath == Vector(RunState.Planned))
    assert(w.state(F.runId) == RunState.Planned, "the guard leaves the ledger state unchanged")
    assert(r.release.isEmpty, "the locks are kept")
  }

  test("T1 a failed second vector batch stops the run; a retry with a fresh token publishes") {
    val w = new World(Map(2 -> Left(StoreFailure.transient("injected second batch failure"))))
    w.seedVectors(topicSpec, Vector(topicDoc(7)))
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(withTopic), "t1-read-a")
    info("T1 vector read-failure trace: " + trace(w.log))
    assert(r.outcome == GuardedRunOutcome.GuardStopped)
    r.guard match {
      case Some(PreWriteOutcome.ReadFailed(fs, rs, _)) =>
        assert(fs.map(_.subject) == Vector("index " + topicSpec.indexName + " batch 1"))
        assert(rs.isEmpty)
      case other => fail("expected a read failure, got " + other)
    }
    assertNoDataOrPointer(w.log.calls, r)
    assert(w.state(F.runId) == RunState.Planned)

    val from = w.log.calls.size
    val retry = w.coordinator().execute(H.ledgerEntry, w.fullStages(withTopic), "t1-read-b")
    assert(retry.published, retry.outcome)
    assert(
      retry.acquire.exists(
        _.locks.forall(_.classification.isInstanceOf[LockClassification.Adopted])
      )
    )
    assertGuardBeforeData(w.log.calls.drop(from), retry)
  }

  test("T1 a graph read failure after earlier graph lookups stops the run") {
    val w = new World
    w.b.graph.faults.inject("neptune.read", Fault.FailBefore(FailureClass.Transient))(
      _ == F.edge.edgeId.value
    )
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "t1-graph")
    info("T1 graph read-failure trace: " + trace(w.log))
    assert(r.outcome == GuardedRunOutcome.GuardStopped)
    r.guard match {
      case Some(PreWriteOutcome.ReadFailed(fs, _, _)) =>
        assert(fs.map(_.subject) == Vector("relationship " + F.edge.edgeId.value))
      case other => fail("expected a read failure, got " + other)
    }
    val calls = w.log.calls
    val failedAt = calls.indexWhere(_.detail == F.edge.edgeId.value)
    assert(calls.take(failedAt).count(_.op == "neptune.node") == 14)
    assertNoDataOrPointer(calls, r)
  }

  // ---- T2: a valid plan ---------------------------------------------------------------------------

  test("T2 a valid run confirms every lock, completes the guard, then writes, then releases") {
    val w = new World
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "t2-valid")
    info("T2 trace: " + trace(w.log))
    assert(r.published, r.outcome)
    val a = r.acquire.get
    assert(a.acquired && a.locks.size == 4)
    assert(a.locks.forall(_.classification == LockClassification.NewlyAcquired))
    assert(r.guard == Some(PreWriteOutcome.Passed(GuardReads(14, 17, 3, 3, 0, 0))))
    val calls = w.log.calls
    val (guardStart, guardEnd) = assertGuardBeforeData(calls, r)
    info(
      "T2 final guard read: " + calls(guardEnd) + "; first data write: " +
        calls(calls.indexWhere(isData))
    )
    assert(
      calls(guardEnd) == Call(
        CallKind.Read,
        "s3.get",
        PreWriteGuardSpec.bindingTail(G.spec(VectorIndexKind.CollaborationPath))
      )
    )
    val firstData = calls(calls.indexWhere(isData))
    assert(firstData.op == "s3.putIfAbsent" && !isPointer(firstData), "S3 staging comes first")
    assert(r.writes.stageDispatches == 4 && r.writes.pointerWrites == 1)
    assert(r.ledgerPath == Vector(RunState.Planned, RunState.Published))
    assert(
      r.release.exists(rel =>
        rel.refused.isEmpty && rel.resources.size == 4 &&
          rel.resources.forall(_._2 == ReleaseOutcome.Released)
      )
    )
    assert(H.coordinator(w.b).isPublished(F.runId) == Right(true))
  }

  // ---- T3: overlap and recovery --------------------------------------------------------------------

  test("T3 different graphs, one shared index: B is blocked while A is FAILED, then proceeds") {
    val w = new World
    w.b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    val aParts = Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha)))
    val bParts = Vector(VectorPlanPart(profileSpec, Vector(G.profileBeta.copy(runId = run2))))
    val aEntry = twoStoreEntry(F.runId)
    val bEntry = twoStoreEntry(run2)
    def aStages = Vector(w.graphStage(G.neptuneInput()), w.vectorStage(aParts))
    def bStages =
      Vector(w.graphStage(G.neptuneInput(run2), w.target2), w.vectorStage(bParts))

    val a1 = w.coordinator().execute(aEntry, aStages, "a-1")
    assert(a1.acquire.exists(_.acquired))
    assert(a1.outcome.isInstanceOf[GuardedRunOutcome.NotPublished], a1.outcome)
    assert(w.state(F.runId) == RunState.Failed && a1.release.isEmpty)

    val beforeB = w.log.calls.size
    val b1 = w.coordinator(w.target2).execute(bEntry, bStages, "b-1")
    assert(b1.outcome.isInstanceOf[GuardedRunOutcome.LocksNotAcquired], b1.outcome)
    assert(
      b1.acquire
        .flatMap(_.stoppedAt)
        .exists(_.classification match {
          case LockClassification.Refused(_, Some(holder)) => holder == F.runId
          case _                                           => false
        })
    )
    assertNoDataOrPointer(w.log.calls.drop(beforeB), b1)
    assert(b1.guard.isEmpty)

    val beforeResume = w.log.calls.size
    val a2 = w.coordinator().execute(aEntry, aStages, "a-2")
    info("T3b resume trace: " + trace(logOf(w.log.calls.drop(beforeResume))))
    assert(a2.published, a2.outcome)
    assert(
      a2.acquire.exists(_.locks.forall(_.classification.isInstanceOf[LockClassification.Adopted]))
    )
    assert(a2.ledgerPath == Vector(RunState.Failed, RunState.Published))
    assertGuardBeforeData(w.log.calls.drop(beforeResume), a2)
    assert(a2.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))

    val b2 = w.coordinator(w.target2).execute(bEntry, bStages, "b-2")
    assert(b2.published, b2.outcome)
    assert(b2.acquire.exists(_.locks.forall(_.classification == LockClassification.NewlyAcquired)))

    // Terminal replay of A: no acquire, guard or dispatch; pointer confirmed; nothing to release.
    val beforeReplay = w.log.calls.size
    val a3 = w.coordinator().execute(aEntry, aStages, "a-3")
    val replay = w.log.calls.drop(beforeReplay)
    assert(a3.published && a3.acquire.isEmpty && a3.guard.isEmpty && a3.dispatch.isEmpty)
    assert(a3.pointer.exists(_.outcome == ItemOutcome.Unchanged))
    assert(a3.release.exists(_.resources.forall(_._2 == ReleaseOutcome.AlreadyFree)))
    assert(a3.writes.stageDispatches == 0 && a3.writes.pointerWrites == 1)
    assert(!replay.exists(_.op == "ddb.updateItem"), "no lock or ledger compare-and-set")
    assert(!replay.exists(isData))
  }

  test("T3 same graph, different indexes: B is blocked while A is FAILED; ABANDONED releases B") {
    val w = new World
    w.b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    val aParts = Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha)))
    val bParts = Vector(VectorPlanPart(abstractSpec, Vector(G.abstract1.copy(runId = run2))))
    def aStages = Vector(w.graphStage(G.neptuneInput()), w.vectorStage(aParts))
    def bStages = Vector(w.graphStage(G.neptuneInput(run2)), w.vectorStage(bParts))

    val a1 = w.coordinator().execute(twoStoreEntry(F.runId), aStages, "a-1")
    assert(w.state(F.runId) == RunState.Failed && a1.acquire.exists(_.acquired))

    val beforeB = w.log.calls.size
    val b1 = w.coordinator().execute(twoStoreEntry(run2), bStages, "b-1")
    assert(b1.outcome.isInstanceOf[GuardedRunOutcome.LocksNotAcquired], b1.outcome)
    assertNoDataOrPointer(w.log.calls.drop(beforeB), b1)

    val a2 = w.coordinator().execute(twoStoreEntry(F.runId), aStages, "a-2")
    assert(a2.published, a2.outcome)

    // B now acquires the shared graph target. Its graph rows are A's run-owned elements, so the
    // guard refuses them (D-3 single-run ownership); B stays PLANNED with its locks.
    val beforeB2 = w.log.calls.size
    val b2 = w.coordinator().execute(twoStoreEntry(run2), bStages, "b-2")
    assert(b2.acquire.exists(_.acquired))
    assert(b2.outcome == GuardedRunOutcome.GuardStopped)
    assert(b2.guard.exists {
      case PreWriteOutcome.Refused(fs, _) => fs.forall(_.kind == FindingKind.ForeignOwnership)
      case _                              => false
    })
    assertNoDataOrPointer(w.log.calls.drop(beforeB2), b2)
    assert(w.state(run2) == RunState.Planned)

    // B is abandonable: ABANDONED replay only cleans up its locks over the recorded set.
    assert(w.rawLedger.transition(run2, RunState.Planned, RunState.Abandoned).outcome.succeeded)
    val beforeAbandon = w.log.calls.size
    val b3 = w.coordinator().execute(twoStoreEntry(run2), bStages, "b-3")
    assert(b3.outcome == GuardedRunOutcome.Abandoned)
    assert(b3.acquire.isEmpty && b3.guard.isEmpty && b3.dispatch.isEmpty && b3.pointer.isEmpty)
    assert(
      b3.release.exists(r =>
        r.resources.size == 2 && r.resources.forall(_._2 == ReleaseOutcome.Released)
      )
    )
    assertNoDataOrPointer(w.log.calls.drop(beforeAbandon), b3)
  }

  test("a resume with another target set is refused before any lock or data write") {
    val w = new World
    w.b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    val parts = Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha)))
    w.coordinator()
      .execute(
        twoStoreEntry(F.runId),
        Vector(w.graphStage(G.neptuneInput()), w.vectorStage(parts)),
        "a-1"
      )
    assert(w.state(F.runId) == RunState.Failed)
    val wider = parts :+ VectorPlanPart(abstractSpec, Vector(G.abstract1))
    val before = w.log.calls.size
    val r = w
      .coordinator()
      .execute(
        twoStoreEntry(F.runId),
        Vector(w.graphStage(G.neptuneInput()), w.vectorStage(wider)),
        "a-2"
      )
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.TargetsRefused], r.outcome)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    val slice = w.log.calls.drop(before)
    assert(!slice.exists(_.op == "ddb.updateItem"), "no lock or ledger compare-and-set")
    assertNoDataOrPointer(slice, r)
    assert(w.coordinator().readTargets(F.runId).map(_.map(_.size)) == Right(Some(2)))
  }

  test("VALIDATING recovery confirms the recorded locks and publishes with no stage dispatch") {
    val w = new World
    var runUpdates = 0
    w.b.tables.faults.inject("ddb.update", Fault.Crash) { key =>
      key == "RUN#" + F.runId.value + " | LEDGER" && { runUpdates += 1; runUpdates == 3 }
    }
    val parts = Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha)))
    def stages = Vector(w.graphStage(G.neptuneInput()), w.vectorStage(parts))
    intercept[SimulatedCrash](w.coordinator().execute(twoStoreEntry(F.runId), stages, "v-1"))
    assert(w.state(F.runId) == RunState.Validating)
    w.b.tables.faults.clear()
    val before = w.log.calls.size
    val r = w.coordinator().execute(twoStoreEntry(F.runId), stages, "v-2")
    assert(r.published, r.outcome)
    assert(r.ledgerPath == Vector(RunState.Validating, RunState.Published))
    assert(r.guard.isEmpty && r.writes.stageDispatches == 0 && r.writes.pointerWrites == 1)
    assert(
      r.acquire.exists(_.locks.forall(_.classification.isInstanceOf[LockClassification.Adopted]))
    )
    assert(r.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))
    assert(!w.log.calls.drop(before).exists(isData))
  }

  // ---- post-PUBLISHED pointer recovery ----------------------------------------------------------------

  test("a crash after PUBLISHED is recovered with zero dispatches and one pointer write") {
    val w = new World
    w.b.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    intercept[SimulatedCrash](
      w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "p-1")
    )
    w.b.objects.faults.clear()
    assert(w.state(F.runId) == RunState.Published)
    assert(H.coordinator(w.b).isPublished(F.runId) == Right(false))

    val before = w.log.calls.size
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "p-2")
    val slice = w.log.calls.drop(before)
    info("pointer recovery trace: " + trace(logOf(slice)))
    assert(r.published, r.outcome)
    assert(r.pointer.exists(_.outcome == ItemOutcome.Created))
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    assert(r.writes.stageDispatches == 0 && r.writes.pointerWrites == 1)
    assert(slice.count(isPointer) == 1 && !slice.exists(isData))
    assert(
      r.release.exists(rel =>
        rel.resources.size == 4 && rel.resources.forall(_._2 == ReleaseOutcome.Released)
      )
    )
    assert(H.coordinator(w.b).isPublished(F.runId) == Right(true))

    // A matching existing pointer is success; the residual locks are already free.
    val again = w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "p-3")
    assert(again.published && again.pointer.exists(_.outcome == ItemOutcome.Unchanged))
    assert(again.release.exists(_.resources.forall(_._2 == ReleaseOutcome.AlreadyFree)))
  }

  test("a conflicting or unresolved pointer after PUBLISHED is reported, with no dispatch") {
    val conflict = new World
    conflict.b.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    intercept[SimulatedCrash](
      conflict.coordinator().execute(H.ledgerEntry, conflict.fullStages(H.vectorParts), "c-1")
    )
    conflict.b.objects.faults.clear()
    conflict.b.objects.replaceOutOfBand(
      H.coordinator(conflict.b).pointerRef(F.runId),
      ByteContent.utf8("{\"other\": true}\n")
    )
    val c = conflict.coordinator().execute(H.ledgerEntry, conflict.fullStages(H.vectorParts), "c-2")
    assert(!c.published)
    c.outcome match {
      case GuardedRunOutcome.NotPublished(rs) => assert(rs.exists(_.contains("conflicts")), rs)
      case other                              => fail("expected NotPublished, got " + other)
    }
    assert(c.pointer.exists(_.outcome.isInstanceOf[ItemOutcome.Rejected]))
    assert(c.writes.stageDispatches == 0 && c.dispatch.isEmpty && c.acquire.isEmpty)

    val unknown = new World
    unknown.b.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    intercept[SimulatedCrash](
      unknown.coordinator().execute(H.ledgerEntry, unknown.fullStages(H.vectorParts), "u-1")
    )
    unknown.b.objects.faults.clear()
    unknown.b.objects.faults.inject(
      "s3.put",
      Fault.FailBefore(FailureClass.Transient),
      times = 20
    )(_.endsWith("/_PUBLISHED.json"))
    val u = unknown.coordinator().execute(H.ledgerEntry, unknown.fullStages(H.vectorParts), "u-2")
    u.outcome match {
      case GuardedRunOutcome.NotPublished(rs) => assert(rs.exists(_.contains("unresolved")), rs)
      case other                              => fail("expected NotPublished, got " + other)
    }
    assert(u.pointer.exists(_.outcome.isInstanceOf[ItemOutcome.Failed]))
    assert(u.writes.stageDispatches == 0 && u.writes.pointerWrites >= 1)
  }

  // ---- declarations rejected before any write ---------------------------------------------------------

  test("missing, mismatched or ambiguous declarations are rejected with no store call") {
    val cases: Vector[(String, World => (RunLedgerEntry, Vector[PlannedStageLoader], String))] =
      Vector(
        (
          "missing vector stage",
          w => (H.ledgerEntry, w.fullStages(H.vectorParts).dropRight(1), "x-1")
        ),
        (
          "NEPTUNE stage that is not a GraphStage",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.Neptune) new Declaring(StoreKind.Neptune, s.guardInput)
                  else s
                ),
              "x-2"
            )
        ),
        (
          "S3_VECTORS stage that is not a VectorStage",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.S3Vectors)
                    new Declaring(StoreKind.S3Vectors, s.guardInput)
                  else s
                ),
              "x-3"
            )
        ),
        (
          "S3 stage declaring a graph input",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.S3)
                    new Declaring(
                      StoreKind.S3,
                      GuardInput.Graph(G.neptuneInput(), w.target1.target)
                    )
                  else s
                ),
              "x-4"
            )
        ),
        (
          "NotGraphOrVector without a reason",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.DynamoDb)
                    new Declaring(StoreKind.DynamoDb, GuardInput.NotGraphOrVector(""))
                  else s
                ),
              "x-5"
            )
        ),
        (
          "graph input of another run",
          w => (H.ledgerEntry, w.fullStages(H.vectorParts, G.neptuneInput(run2)), "x-6")
        ),
        (
          "ledger window differs from the graph input",
          w =>
            (
              H.ledgerEntry.copy(window =
                TimeWindow.create(2020, 2021).fold(e => sys.error(e.toString), identity)
              ),
              w.fullStages(H.vectorParts),
              "x-7"
            )
        ),
        (
          "graph stage bound to other ports",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.Neptune)
                    w.graphStage(
                      G.neptuneInput(),
                      new GraphTargetPorts(w.target1.target, w.target1.loader, w.target1.graph)
                    )
                  else s
                ),
              "x-8"
            )
        ),
        (
          "vector bucket differs from the guard's",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(H.vectorParts)
                .map(s =>
                  if (s.store == StoreKind.S3Vectors)
                    w.vectorStage(H.vectorParts, "other-vector-bucket")
                  else s
                ),
              "x-9"
            )
        ),
        (
          "two parts bind one index",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(
                Vector(
                  VectorPlanPart(profileSpec, Vector(G.profileAlpha)),
                  VectorPlanPart(profileSpec, Vector(G.profileBeta))
                )
              ),
              "x-10"
            )
        ),
        (
          "vector document of another run",
          w =>
            (
              H.ledgerEntry,
              w.fullStages(
                Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha.copy(runId = run2))))
              ),
              "x-11"
            )
        ),
        ("invalid attempt token", w => (H.ledgerEntry, w.fullStages(H.vectorParts), "FREE"))
      )
    cases.foreach { (label, build) =>
      val w = new World
      val (entry, stages, token) = build(w)
      val r = w.coordinator().execute(entry, stages, token)
      assert(r.outcome.isInstanceOf[GuardedRunOutcome.Rejected], label + ": " + r.outcome)
      assert(w.log.calls.isEmpty, label + ": " + w.log.calls)
      assert(w.b.tables.writeCallCount == 0 && w.b.objects.putCallCount == 0, label)
      assert(r.writes == WriteTally(0, 0, 0), label)
    }
  }

  // ---- S7: runs that exist without a TARGETS item (seeded directly, not through execute) -----------

  test("S7 seeded PLANNED run without TARGETS initializes them create-only, then proceeds") {
    val w = new World
    seed(w, seededEntry, RunState.Planned)
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-planned")
    assert(r.published, r.outcome)
    assert(r.targets.exists(_.outcome == ItemOutcome.Created))
    assert(r.acquire.exists(_.locks.forall(_.classification == LockClassification.NewlyAcquired)))
    assert(w.coordinator().readTargets(F.runId) == Right(Some(seededTargets)))
    assert(r.ledgerPath == Vector(RunState.Planned, RunState.Published))
    // TARGETS (putItem) precedes the first lock compare-and-set (updateItem).
    val calls = w.log.calls
    assert(calls.count(_.op == "ddb.putItem") >= 4)
    assert(r.writes.stageDispatches == 2 && r.writes.pointerWrites == 1)
  }

  test("S7 seeded PLANNED run with a different recorded target set is refused before any lock") {
    val w = new World
    seed(w, seededEntry, RunState.Planned)
    w.rawPut(w.coordinator().targetsItem(F.runId, Vector(LoadResource.GraphTarget("graph-other"))))
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-planned-mismatch")
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.TargetsRefused], r.outcome)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.pointer.isEmpty)
    assert(w.log.calls.count(_.op == "ddb.updateItem") == 0)
    assert(lockItems(w).isEmpty)
    assert(w.state(F.runId) == RunState.Planned)
  }

  test("S7 seeded LOADING and FAILED runs without TARGETS are refused; valid targets not adopted") {
    // Control: the same entry and stages on a fresh run pass the guard and publish, so the caller's
    // target set is valid and would be used if it were adopted.
    val control = new World
    val c = control.coordinator().execute(seededEntry, seededStages(control), "s7-control")
    assert(c.published && c.guard.exists(_.passed), c.outcome)

    Vector(RunState.Loading, RunState.Failed).foreach { state =>
      val w = new World
      seed(w, seededEntry, state)
      val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-" + state.wire)
      r.outcome match {
        case GuardedRunOutcome.TargetsRefused(m) =>
          assert(m.contains("no recorded target set"), m)
        case other => fail(state.wire + ": expected TargetsRefused, got " + other)
      }
      assertSeededRefusal(w, r, state)
    }
  }

  test("S7 an unreadable recorded TARGETS item refuses a LOADING run with no write") {
    val w = new World
    seed(w, seededEntry, RunState.Loading)
    val good = w.coordinator().targetsItem(F.runId, seededTargets)
    w.rawPut(
      Item(good.attributes.updated("contentHash", AttrValue.S("sha256:" + ("0" * 64))))
    )
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-unreadable")
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.TargetsRefused], r.outcome)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.pointer.isEmpty)
    assert(r.writes == WriteTally(3, 0, 0), r.writes)
    assert(w.log.calls.count(_.op == "ddb.updateItem") == 0)
    assert(lockItems(w).isEmpty && w.state(F.runId) == RunState.Loading)
  }

  test("S7 seeded LOADING run with matching recorded TARGETS resumes and publishes") {
    val w = new World
    seed(w, seededEntry, RunState.Loading)
    w.rawPut(w.coordinator().targetsItem(F.runId, seededTargets))
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-matching")
    assert(r.published, r.outcome)
    assert(r.targets.isEmpty, "a LOADING run never writes TARGETS")
    assert(r.recordedTargets == seededTargets)
    assert(r.acquire.exists(_.acquired) && r.guard.exists(_.passed))
    assert(r.ledgerPath == Vector(RunState.Loading, RunState.Published))
    assert(r.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))
  }

  test("S7 seeded VALIDATING run without TARGETS is refused with no write beyond ledger create") {
    val w = new World
    seed(w, seededEntry, RunState.Validating)
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-validating")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("no recorded target set"), m)
      case other                               => fail("expected TargetsRefused, got " + other)
    }
    assertSeededRefusal(w, r, RunState.Validating)
  }

  test("S7 seeded PUBLISHED run without TARGETS: pointer completion only, zero lock writes") {
    val w = new World
    seed(w, seededEntry, RunState.Published)
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-published")
    assert(r.published, r.outcome)
    assert(r.pointer.exists(_.outcome == ItemOutcome.Created))
    assert(r.release.isEmpty, "no recorded set: nothing is released from caller input")
    assert(r.notes.exists(_.contains("no recorded target set")))
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.targets.isEmpty)
    // Pointer attempts and lock writes, reported separately.
    val calls = w.log.calls
    assert(r.writes == WriteTally(3, 0, 1), r.writes)
    assert(calls.count(isPointer) == 1)
    assert(calls.count(_.op == "ddb.updateItem") == 0, "zero lock writes")
    assert(calls.count(_.op == "ddb.putItem") == 3, "only the ledger create re-attempts")
    assert(!calls.exists(isData) && lockItems(w).isEmpty)
    assert(w.coordinator().readTargets(F.runId) == Right(None))
  }

  test("S7 seeded ABANDONED run without TARGETS writes no pointer and no lock") {
    val w = new World
    seed(w, seededEntry, RunState.Abandoned)
    val r = w.coordinator().execute(seededEntry, seededStages(w), "s7-abandoned")
    assert(r.outcome == GuardedRunOutcome.Abandoned)
    assert(r.pointer.isEmpty && r.release.isEmpty && r.acquire.isEmpty && r.targets.isEmpty)
    assertSeededRefusal(w, r, RunState.Abandoned)
  }

  test("the target-set item records the sorted resources and is read back exactly") {
    val w = new World
    val r = w.coordinator().execute(H.ledgerEntry, w.fullStages(H.vectorParts), "ts-1")
    assert(r.published)
    val expected = Vector[LoadResource](
      LoadResource.GraphTarget("graph-one"),
      LoadResource.VectorIndex(G.VectorBucket, "collaboration-path-v1"),
      LoadResource.VectorIndex(G.VectorBucket, "paper-abstract-v1"),
      LoadResource.VectorIndex(G.VectorBucket, "researcher-profile-v1")
    )
    assert(w.coordinator().readTargets(F.runId) == Right(Some(expected)))
    assert(r.recordedTargets == expected)
    assert(r.targets.exists(_.outcome == ItemOutcome.Created))
    val item = w.b.tables
      .items(TestSupport.tableNames(LogicalTable.RunLedger))
      .find(_.key.contains(w.coordinator().targetsKey(F.runId)))
      .get
    assert(item.string("recordType").contains(GuardedRunCoordinator.TargetsRecordType))
  }
}

object GuardedRunSpec {

  val zones: ZoneMap = TestSupport.zones
  val LedgerTable: String = TestSupport.tableNames(LogicalTable.RunLedger)

  val profileSpec: VectorIndexSpec = G.spec(VectorIndexKind.ResearcherProfile)
  val abstractSpec: VectorIndexSpec = G.spec(VectorIndexKind.PaperAbstract)

  lazy val withTopic: Vector[VectorPlanPart] = H.vectorParts :+ topicPart

  // ---- S7 seeding ----------------------------------------------------------------------------------

  lazy val seededEntry: RunLedgerEntry = twoStoreEntry(F.runId)

  val seededTargets: Vector[LoadResource] = Vector(
    LoadResource.GraphTarget("graph-one"),
    LoadResource.VectorIndex(G.VectorBucket, "researcher-profile-v1")
  )

  def seededStages(w: World): Vector[PlannedStageLoader] =
    Vector(
      w.graphStage(G.neptuneInput()),
      w.vectorStage(Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    )

  /** Creates the ledger entry and its stage items directly, then moves them to `state` through the
    * transitions the ledger allows. Uses the raw table port, so nothing is logged.
    */
  def seed(w: World, entry: RunLedgerEntry, state: RunState): Unit = {
    val l = w.rawLedger
    assert(l.create(entry).forall(_.outcome.succeeded))
    def to(from: RunState, next: RunState): Unit =
      assert(
        l.transition(entry.runId, from, next).outcome.succeeded,
        from.wire + " -> " + next.wire
      )
    def stage(s: StoreKind, from: StageState, next: StageState): Unit =
      assert(l.transitionStage(entry.runId, s, from, next).outcome.succeeded)
    state match {
      case RunState.Planned   => ()
      case RunState.Abandoned => to(RunState.Planned, RunState.Abandoned)
      case RunState.Loading   => to(RunState.Planned, RunState.Loading)
      case RunState.Failed    =>
        to(RunState.Planned, RunState.Loading)
        to(RunState.Loading, RunState.Failed)
      case RunState.Validating =>
        to(RunState.Planned, RunState.Loading)
        to(RunState.Loading, RunState.Validating)
      case RunState.Published =>
        to(RunState.Planned, RunState.Loading)
        entry.requiredStores.foreach { s =>
          stage(s, StageState.Pending, StageState.Loading)
          stage(s, StageState.Loading, StageState.Loaded)
          stage(s, StageState.Loaded, StageState.Verified)
        }
        to(RunState.Loading, RunState.Validating)
        to(RunState.Validating, RunState.Published)
    }
    assert(l.read(entry.runId).toOption.flatten.map(_.state).contains(state))
  }

  def lockItems(w: World): Vector[Item] =
    w.b.tables.items(LedgerTable).filter(_.key.exists(_.pk.startsWith("LOCK#")))

  /** The seeded-refusal evidence: state unchanged, no TARGETS item, no lock item, and, counted at
    * method entry, only the 3 ledger create re-attempts (run item and 2 stage items, all
    * ConditionFailed) as coordination writes: zero TARGETS writes, zero lock mutations, zero stage
    * dispatches, zero data writes and zero pointer writes.
    */
  def assertSeededRefusal(w: World, r: GuardedRunReport, state: RunState): Unit = {
    val calls = w.log.calls
    assert(w.state(F.runId) == state, "state unchanged")
    assert(w.coordinator().readTargets(F.runId) == Right(None), "no TARGETS item created")
    assert(lockItems(w).isEmpty, "no lock item")
    assert(r.writes == WriteTally(3, 0, 0), r.writes)
    assert(calls.count(_.op == "ddb.putItem") == 3, "only the ledger create re-attempts")
    assert(calls.count(_.op == "ddb.updateItem") == 0, "zero lock mutations")
    assert(!calls.exists(isData) && !calls.exists(isPointer))
    assert(r.targets.isEmpty && r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    assert(r.pointer.isEmpty)
  }

  def twoStoreEntry(run: RunId): RunLedgerEntry =
    H.ledgerEntry.copy(runId = run, requiredStores = Vector(StoreKind.Neptune, StoreKind.S3Vectors))

  /** A call log holding exactly `calls`, for tracing one slice of a longer log. */
  def logOf(calls: Vector[Call]): CallLog = {
    val l = new CallLog
    calls.foreach(c => l.add(c.kind, c.op, c.detail))
    l
  }

  def isCoordination(c: Call): Boolean =
    c.kind == CallKind.Mutation && c.op.startsWith("ddb.") && c.detail == LedgerTable
  def isPointer(c: Call): Boolean =
    c.kind == CallKind.Mutation && c.op == "s3.putIfAbsent" && c.detail.endsWith("_PUBLISHED.json")
  def isData(c: Call): Boolean = c.kind == CallKind.Mutation && !isCoordination(c) && !isPointer(c)

  def getVectorsOf(calls: Vector[Call], index: String): Vector[String] =
    calls
      .filter(c => c.op == "vectors.getVectors" && c.detail.startsWith(index + " "))
      .map(_.detail.drop(index.length + 1))

  /** Zero stage dispatches, zero data writes and zero pointer writes; the report's coordination
    * count equals the coordination writes the spies saw.
    */
  def assertNoDataOrPointer(calls: Vector[Call], r: GuardedRunReport): Unit = {
    assert(!calls.exists(isData), "data writes: " + calls.filter(isData))
    assert(!calls.exists(isPointer), "pointer writes: " + calls.filter(isPointer))
    assert(r.writes.stageDispatches == 0 && r.writes.pointerWrites == 0, r.writes)
    assert(r.dispatch.isEmpty)
    assert(r.writes.coordination == calls.count(isCoordination), r.writes)
  }

  /** The guard's reads are contiguous; every lock and ledger write before them is coordination; no
    * data or pointer write precedes the last guard read. Returns (first, last) guard read index.
    */
  def assertGuardBeforeData(calls: Vector[Call], r: GuardedRunReport): (Int, Int) = {
    val reads = r.guard match {
      case Some(PreWriteOutcome.Passed(rs)) => rs
      case other => throw new AssertionError("guard did not pass: " + other)
    }
    assert(r.acquire.exists(_.acquired))
    val start = calls.indexWhere(_.op == "neptune.node")
    val end = start + reads.calls - 1
    assert(start >= 0 && calls.slice(start, end + 1).forall(_.kind == CallKind.Read))
    assert(calls.take(start).forall(c => c.kind == CallKind.Read || isCoordination(c)))
    val firstData = calls.indexWhere(isData)
    assert(
      firstData > end,
      "first data write " + firstData + " precedes the last guard read " + end
    )
    (start, end)
  }

  /** A stage that declares anything but is not a production stage. */
  final class Declaring(val store: StoreKind, val guardInput: GuardInput)
      extends PlannedStageLoader {
    def loadAndVerify(): StageResult = throw new AssertionError("a rejected stage was dispatched")
  }

  /** Retained fakes with spied ports. Seed through the raw fakes in `b` before any spied call. */
  final class World(script: Map[Int, Either[StoreFailure, Vector[VectorRecord]]] = Map.empty) {
    val b = new Backends
    val log = new CallLog
    val tables = new SpyTables(b.tables, log)
    val objects = new SpyObjects(b.objects, log)
    val vectors = new SpyVectors(b.vectors, log, script)
    val graph2 = new InMemoryNeptune(b.objects)
    val spy1 = new SpyNeptune(b.graph, b.graph, log)
    val spy2 = new SpyNeptune(graph2, graph2, log)
    val target1 = new GraphTargetPorts(LoadResource.GraphTarget("graph-one"), spy1, spy1)
    val target2 = new GraphTargetPorts(LoadResource.GraphTarget("graph-two"), spy2, spy2)
    private val t = TestSupport.timing()
    def retrier: Retrier = t.retrier

    def coordinator(
        ports: GraphTargetPorts = target1,
        bucket: String = G.VectorBucket
    ): GuardedRunCoordinator =
      new GuardedRunCoordinator(
        tables,
        TestSupport.tableNames,
        objects,
        zones,
        ports,
        vectors,
        bucket,
        t.retrier,
        t.clock
      )

    def graphStage(input: NeptuneLoadInput, ports: GraphTargetPorts = target1): GraphStage =
      new GraphStage(ports, objects, zones, t.retrier, input)

    def vectorStage(
        parts: Vector[VectorPlanPart],
        bucket: String = G.VectorBucket
    ): VectorStage =
      new VectorStage(vectors, objects, zones, bucket, t.retrier, parts)

    /** S3, NEPTUNE, DYNAMODB and S3_VECTORS stages of the fixture run, all over the spies. */
    def fullStages(
        parts: Vector[VectorPlanPart],
        input: NeptuneLoadInput = G.neptuneInput()
    ): Vector[PlannedStageLoader] =
      Vector(new S3Stage(this), graphStage(input), new DynamoStage(this), vectorStage(parts))

    def rawLedger: RunLedgerStore =
      new RunLedgerStore(b.tables, TestSupport.tableNames, t.retrier, t.clock)

    def state(run: RunId): RunState = rawLedger.read(run).toOption.flatten.get.state

    /** Writes an item into the RunLedger table directly, unconditionally and unlogged (seeding). */
    def rawPut(item: Item): Unit =
      assert(b.tables.putItem(LedgerTable, item, Condition.Always) == Right(WriteAck.Applied))

    def seedVectors(spec: VectorIndexSpec, docs: Vector[VectorDocument]): Unit = {
      val r =
        new VectorLoader(b.vectors, b.objects, zones, G.VectorBucket, t.retrier).load(spec, docs)
      if (!r.vectors.forall(_.outcome.succeeded)) sys.error("seed failed: " + r.vectors)
    }
  }

  final class S3Stage(w: World) extends PlannedStageLoader {
    val store: StoreKind = StoreKind.S3
    def guardInput: GuardInput = GuardInput.NotGraphOrVector("S3 run artifacts")
    def loadAndVerify(): StageResult = {
      val r = new S3RunPublisher(w.objects, zones, w.retrier).publish(F.plan())
      val opened = new S3RunReader(w.objects, zones).open(F.runId)
      StageResult(r.published && opened.isRight, r.counts, opened.left.toOption.toVector)
    }
  }

  final class DynamoStage(w: World) extends PlannedStageLoader {
    val store: StoreKind = StoreKind.DynamoDb
    def guardInput: GuardInput = GuardInput.NotGraphOrVector("DynamoDB runtime items")
    def loadAndVerify(): StageResult = {
      val t = TestSupport.timing()
      val names = TestSupport.tableNames
      val links = new EntityLinkCacheStore(w.tables, names, t.retrier, t.clock)
      val registry = new ArtifactRegistryStore(w.tables, names, t.retrier, t.clock)
      val bundles = new EvidenceBundleStore(w.tables, names, t.retrier, t.clock)
      new S3RunReader(w.objects, zones).open(F.runId).flatMap { run =>
        registry
          .registerRun(run)
          .map(reg => H.linkEntries.map(links.put) ++ reg :+ bundles.put(F.bundle))
      } match {
        case Left(m)        => StageResult(false, WriteCounts.zero, Vector(m))
        case Right(results) =>
          StageResult(
            results.forall(_.outcome.succeeded),
            WriteCounts.of(results),
            results.collect { case r if !r.outcome.succeeded => r.toString }
          )
      }
    }
  }
}
