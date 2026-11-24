package scholarchain.storage.replay

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.Provisioning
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
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(withTopic), "t1-collision")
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
    // Every fixture index is provisioned, so the guard reads profile (1), abstract (2), path (3),
    // then topic batch 0 (4) and batch 1 (5).
    val w = new World(Map(5 -> Left(StoreFailure.transient("injected second batch failure"))))
    w.seedVectors(topicSpec, Vector(topicDoc(7)))
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(withTopic), "t1-read-a")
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
    val retry = w.coordinator().exec(H.ledgerEntry, w.fullStages(withTopic), "t1-read-b")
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
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "t1-graph")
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
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "t2-valid")
    info("T2 trace: " + trace(w.log))
    assert(r.published, r.outcome)
    val a = r.acquire.get
    assert(a.acquired && a.locks.size == 4)
    assert(a.locks.forall(_.classification == LockClassification.NewlyAcquired))
    // Strict mode over provisioned, empty indexes: 3 getIndex, 3 binding reads, 3 getVectors.
    assert(r.guard == Some(PreWriteOutcome.Passed(GuardReads(14, 17, 3, 3, 3, 5))))
    val calls = w.log.calls
    val (guardStart, guardEnd) = assertGuardBeforeData(calls, r)
    info(
      "T2 final guard read: " + calls(guardEnd) + "; first data write: " +
        calls(calls.indexWhere(isData))
    )
    assert(
      calls(guardEnd) == Call(CallKind.Read, "vectors.getVectors", "collaboration-path-v1 keys=1")
    )
    val firstData = calls(calls.indexWhere(isData))
    assert(firstData.op == "s3.putIfAbsent" && !isPointer(firstData), "S3 staging comes first")
    assert(r.writes.stageDispatches == 4 && r.writes.pointerWrites == 1)
    // Zero provisioning calls: no createIndex and no binding write on the release path.
    assert(!calls.exists(isProvisioning), calls.filter(isProvisioning))
    // verifyPresent ran for all four stages before VALIDATING and before PUBLISHED, all present,
    // and it read S3 artifacts, graph elements, vectors and DynamoDB items after the last data write.
    assert(r.presence.map(_._1) == Vector.fill(2)(CrossStorePublisher.PublicationOrder).flatten)
    assert(r.presence.forall(_._2.present))
    val lastData = calls.lastIndexWhere(isData)
    val after = calls.drop(lastData + 1)
    assert(after.exists(c => c.op == "s3.get" && c.detail.contains("/schema=")), "S3 artifacts")
    assert(after.exists(_.op == "neptune.node") && after.exists(_.op == "neptune.relationship"))
    assert(after.exists(_.op == "vectors.getIndex") && after.exists(_.op == "vectors.getVectors"))
    assert(after.exists(c => c.op == "ddb.getItem" && c.detail != LedgerTable), "DynamoDB items")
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

    val a1 = w.coordinator().exec(aEntry, aStages, "a-1")
    assert(a1.acquire.exists(_.acquired))
    assert(a1.outcome.isInstanceOf[GuardedRunOutcome.NotPublished], a1.outcome)
    assert(w.state(F.runId) == RunState.Failed && a1.release.isEmpty)

    val beforeB = w.log.calls.size
    val b1 = w.coordinator(w.target2).exec(bEntry, bStages, "b-1")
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
    val a2 = w.coordinator().exec(aEntry, aStages, "a-2")
    info("T3b resume trace: " + trace(logOf(w.log.calls.drop(beforeResume))))
    assert(a2.published, a2.outcome)
    assert(
      a2.acquire.exists(_.locks.forall(_.classification.isInstanceOf[LockClassification.Adopted]))
    )
    assert(a2.ledgerPath == Vector(RunState.Failed, RunState.Published))
    assertGuardBeforeData(w.log.calls.drop(beforeResume), a2)
    assert(a2.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))

    val b2 = w.coordinator(w.target2).exec(bEntry, bStages, "b-2")
    assert(b2.published, b2.outcome)
    assert(b2.acquire.exists(_.locks.forall(_.classification == LockClassification.NewlyAcquired)))

    // Terminal replay of A: no acquire, guard or dispatch; pointer confirmed; nothing to release.
    val beforeReplay = w.log.calls.size
    val a3 = w.coordinator().exec(aEntry, aStages, "a-3")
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

    val a1 = w.coordinator().exec(twoStoreEntry(F.runId), aStages, "a-1")
    assert(w.state(F.runId) == RunState.Failed && a1.acquire.exists(_.acquired))

    val beforeB = w.log.calls.size
    val b1 = w.coordinator().exec(twoStoreEntry(run2), bStages, "b-1")
    assert(b1.outcome.isInstanceOf[GuardedRunOutcome.LocksNotAcquired], b1.outcome)
    assertNoDataOrPointer(w.log.calls.drop(beforeB), b1)

    val a2 = w.coordinator().exec(twoStoreEntry(F.runId), aStages, "a-2")
    assert(a2.published, a2.outcome)

    // B now acquires the shared graph target. Its graph rows are A's run-owned elements, so the
    // guard refuses them (D-3 single-run ownership); B stays PLANNED with its locks.
    val beforeB2 = w.log.calls.size
    val b2 = w.coordinator().exec(twoStoreEntry(run2), bStages, "b-2")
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
    val b3 = w.coordinator().exec(twoStoreEntry(run2), bStages, "b-3")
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
      .exec(
        twoStoreEntry(F.runId),
        Vector(w.graphStage(G.neptuneInput()), w.vectorStage(parts)),
        "a-1"
      )
    assert(w.state(F.runId) == RunState.Failed)
    val wider = parts :+ VectorPlanPart(abstractSpec, Vector(G.abstract1))
    val before = w.log.calls.size
    val r = w
      .coordinator()
      .exec(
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
    intercept[SimulatedCrash](w.coordinator().exec(twoStoreEntry(F.runId), stages, "v-1"))
    assert(w.state(F.runId) == RunState.Validating)
    w.b.tables.faults.clear()
    val before = w.log.calls.size
    val r = w.coordinator().exec(twoStoreEntry(F.runId), stages, "v-2")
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
      w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "p-1")
    )
    w.b.objects.faults.clear()
    assert(w.state(F.runId) == RunState.Published)
    assert(H.coordinator(w.b).isPublished(F.runId) == Right(false))

    val before = w.log.calls.size
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "p-2")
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
    val again = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "p-3")
    assert(again.published && again.pointer.exists(_.outcome == ItemOutcome.Unchanged))
    assert(again.release.exists(_.resources.forall(_._2 == ReleaseOutcome.AlreadyFree)))
  }

  test("a conflicting or unresolved pointer after PUBLISHED is reported, with no dispatch") {
    val conflict = new World
    conflict.b.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    intercept[SimulatedCrash](
      conflict.coordinator().exec(H.ledgerEntry, conflict.fullStages(H.vectorParts), "c-1")
    )
    conflict.b.objects.faults.clear()
    conflict.b.objects.replaceOutOfBand(
      H.coordinator(conflict.b).pointerRef(F.runId),
      ByteContent.utf8("{\"other\": true}\n")
    )
    val c = conflict.coordinator().exec(H.ledgerEntry, conflict.fullStages(H.vectorParts), "c-2")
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
      unknown.coordinator().exec(H.ledgerEntry, unknown.fullStages(H.vectorParts), "u-1")
    )
    unknown.b.objects.faults.clear()
    unknown.b.objects.faults.inject(
      "s3.put",
      Fault.FailBefore(FailureClass.Transient),
      times = 20
    )(_.endsWith("/_PUBLISHED.json"))
    val u = unknown.coordinator().exec(H.ledgerEntry, unknown.fullStages(H.vectorParts), "u-2")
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
      // The World provisions the fixture indexes through the raw backends at construction (one
      // binding put per index, no table write). Baseline after that, so the raw counters below
      // measure execute alone.
      val tablesBefore = w.b.tables.writeCallCount
      val putsBefore = w.b.objects.putCallCount
      assert(
        tablesBefore == 0 && putsBefore == fixtureSpecs.size,
        label + ": provisioning baseline"
      )
      val (entry, stages, token) = build(w)
      val r = w.coordinator().exec(entry, stages, token)
      assert(r.outcome.isInstanceOf[GuardedRunOutcome.Rejected], label + ": " + r.outcome)
      assert(w.log.calls.isEmpty, label + ": " + w.log.calls)
      assert(
        w.b.tables.writeCallCount == tablesBefore && w.b.objects.putCallCount == putsBefore,
        label
      )
      assert(r.writes == WriteTally(0, 0, 0), label)
    }
  }

  // ---- S7: runs that exist without a TARGETS item (seeded directly, not through execute) -----------

  test("S7 seeded PLANNED run without TARGETS initializes them create-only, then proceeds") {
    val w = new World
    seed(w, seededEntry, RunState.Planned)
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-planned")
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
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-planned-mismatch")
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
    val c = control.coordinator().exec(seededEntry, seededStages(control), "s7-control")
    assert(c.published && c.guard.exists(_.passed), c.outcome)

    Vector(RunState.Loading, RunState.Failed).foreach { state =>
      val w = new World
      seed(w, seededEntry, state)
      val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-" + state.wire)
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
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-unreadable")
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.TargetsRefused], r.outcome)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.pointer.isEmpty)
    assert(r.writes == WriteTally(3, 0, 0), r.writes)
    assert(w.log.calls.count(_.op == "ddb.updateItem") == 0)
    assert(lockItems(w).isEmpty && w.state(F.runId) == RunState.Loading)
  }

  test("S7 seeded LOADING run with matching recorded TARGETS resumes and publishes") {
    val w = new World
    seed(w, seededEntry, RunState.Loading)
    // WO-7C-4: a resumable run records run-targets-v2 with its binding pin. The etag recorded here
    // differs from the store's; only the SHA-256 is compared.
    w.rawPut(
      w.coordinator()
        .targetsItemV2(
          F.runId,
          Provisioning.ReleaseId,
          seededTargets,
          Vector(fixturePin(profileSpec))
        )
    )
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-matching")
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
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-validating")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("no recorded target set"), m)
      case other                               => fail("expected TargetsRefused, got " + other)
    }
    assertSeededRefusal(w, r, RunState.Validating)
  }

  test("S7 seeded PUBLISHED run without TARGETS: pointer completion only, zero lock writes") {
    val w = new World
    seed(w, seededEntry, RunState.Published)
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-published")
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
    val r = w.coordinator().exec(seededEntry, seededStages(w), "s7-abandoned")
    assert(r.outcome == GuardedRunOutcome.Abandoned)
    assert(r.pointer.isEmpty && r.release.isEmpty && r.acquire.isEmpty && r.targets.isEmpty)
    assertSeededRefusal(w, r, RunState.Abandoned)
  }

  // ---- S9 (WO-7C-4): provisioned release targets and immutable bindings ---------------------------

  test(
    "S9 Case 1 fresh: an unprovisioned or invalid target stops with zero data/P/pointer writes"
  ) {
    val other = Provisioning.fingerprint("synthetic/phase7c/another-model")
    val loader =
      (w: World) => new VectorLoader(w.b.vectors, w.b.objects, zones, G.VectorBucket, w.retrier)
    val cases: Vector[(String, World => Unit, GuardedRunReport => Boolean)] = Vector(
      ("nothing provisioned", _ => (), r => refused(r, "is missing")),
      (
        "index without binding",
        w => Provisioning.createIndex(w.b.vectors, profileSpec.definition, G.VectorBucket),
        r => refused(r, "is missing")
      ),
      (
        "binding without index",
        w => Provisioning.publishBinding(w.b.objects, zones, Provisioning.binding(profileSpec)),
        r => guardFinds(r, FindingKind.TargetUnavailable)
      ),
      (
        "legacy v1 binding bytes at the v2 location",
        w => {
          Provisioning.createIndex(w.b.vectors, profileSpec.definition, G.VectorBucket)
          Provisioning
            .publishBytes(w.b.objects, bindingRef(profileSpec), loader(w).bindingBytes(profileSpec))
        },
        r => refused(r, "is invalid")
      ),
      (
        "binding of another release",
        w =>
          Provisioning.provision(
            w.b.vectors,
            w.b.objects,
            zones,
            profileSpec,
            releaseId = "fixture-release-0"
          ),
        r => refused(r, "releaseId")
      ),
      (
        "binding of another model fingerprint",
        w =>
          Provisioning.provision(
            w.b.vectors,
            w.b.objects,
            zones,
            profileSpec,
            decl = Some(Provisioning.declaration(profileSpec, other))
          ),
        r => refused(r, "modelFingerprint")
      ),
      (
        "index of another definition",
        w => {
          Provisioning.createIndex(
            w.b.vectors,
            profileSpec.definition.copy(distanceMetric = DistanceMetric.Euclidean),
            G.VectorBucket
          )
          Provisioning.publishBinding(w.b.objects, zones, Provisioning.binding(profileSpec))
        },
        r => guardFinds(r, FindingKind.IndexDefinitionIncompatible)
      ),
      (
        "binding read failure",
        w => {
          Provisioning.provision(w.b.vectors, w.b.objects, zones, profileSpec)
          w.b.objects.faults.inject("s3.get", Fault.FailBefore(FailureClass.Transient), times = 20)(
            _ == bindingRef(profileSpec).toString
          )
        },
        r => r.outcome.isInstanceOf[GuardedRunOutcome.TargetReadFailed]
      ),
      (
        "getIndex read failure",
        w => {
          Provisioning.provision(w.b.vectors, w.b.objects, zones, profileSpec)
          w.b.vectors.faults.inject("vectors.getIndex", Fault.FailBefore(FailureClass.Throttled))(
            _ == profileSpec.indexName
          )
        },
        r =>
          r.guard.exists {
            case PreWriteOutcome.ReadFailed(_, _, _) => true
            case _                                   => false
          }
      )
    )
    cases.foreach { (label, setup, expected) =>
      val w = new World(provisioned = false)
      setup(w)
      val r = w.coordinator().exec(seededEntry, seededStages(w), "s9-" + label.replace(' ', '-'))
      assert(expected(r), label + ": " + r.outcome + " / " + r.guard)
      assert(!r.published, label)
      assertNoDataOrPointer(w.log.calls, r)
      assert(!w.log.calls.exists(isProvisioning), label)
      assert(w.state(F.runId) == RunState.Planned, label)
    }
  }

  test("S9 Case 1 FAILED resume: a removed or replaced binding is refused; identical bytes pass") {
    def failedRun(): World = {
      val w = new World
      w.b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
      val a = w.coordinator().exec(seededEntry, seededStages(w), "a-1")
      assert(w.state(F.runId) == RunState.Failed && a.acquire.exists(_.acquired))
      assert(a.pins.map(_.sha256) == Vector(Provisioning.binding(profileSpec).bytes.checksum))
      w
    }
    val removed = failedRun()
    removed.b.objects.deleteOutOfBand(bindingRef(profileSpec))
    val before = removed.log.calls.size
    val r1 = removed.coordinator().exec(seededEntry, seededStages(removed), "a-2")
    assert(guardFinds(r1, FindingKind.BindingMissing), r1.guard)
    assertNoDataOrPointer(removed.log.calls.drop(before), r1)
    assert(!removed.log.calls.drop(before).exists(isProvisioning))

    val replaced = failedRun()
    val alien = Provisioning
      .binding(
        profileSpec,
        decl = Some(
          Provisioning.declaration(profileSpec, Provisioning.fingerprint("synthetic/phase7c/x"))
        )
      )
      .bytes
    replaced.b.objects.replaceOutOfBand(bindingRef(profileSpec), alien)
    val before2 = replaced.log.calls.size
    val r2 = replaced.coordinator().exec(seededEntry, seededStages(replaced), "a-2")
    assert(guardFinds(r2, FindingKind.BindingConflict), r2.guard)
    assertNoDataOrPointer(replaced.log.calls.drop(before2), r2)

    // Rewriting identical bytes (a new object; the digest is the pin) passes.
    replaced.b.objects
      .replaceOutOfBand(bindingRef(profileSpec), Provisioning.binding(profileSpec).bytes)
    val r3 = replaced.coordinator().exec(seededEntry, seededStages(replaced), "a-3")
    assert(r3.published, r3.outcome)
  }

  test("S9 a resume cannot substitute the release or its binding digests") {
    val w = new World
    w.b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    w.coordinator().exec(seededEntry, seededStages(w), "a-1")
    assert(w.state(F.runId) == RunState.Failed)
    val parts = Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha)))

    val before = w.log.calls.size
    val otherRelease = "fixture-release-2"
    val r1 = w
      .coordinator()
      .execute(
        seededEntry,
        Vector(
          w.graphStage(G.neptuneInput()),
          w.vectorStage(parts, releaseId = otherRelease)
        ),
        "a-2",
        otherRelease
      )
    r1.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) =>
        assert(m.contains("is not the recorded release") && m.contains("substitute"), m)
      case other => fail("expected TargetsRefused, got " + other)
    }
    val otherFingerprint = Provisioning.fingerprint("synthetic/phase7c/substitute")
    val r2 = w
      .coordinator()
      .exec(
        seededEntry,
        Vector(
          w.graphStage(G.neptuneInput()),
          w.vectorStage(
            parts,
            declarations = Some(
              Map(profileSpec.indexName -> Provisioning.declaration(profileSpec, otherFingerprint))
            )
          )
        ),
        "a-3"
      )
    r2.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("substitute a binding"), m)
      case other                               => fail("expected TargetsRefused, got " + other)
    }
    val slice = w.log.calls.drop(before)
    assert(!slice.exists(_.op == "ddb.updateItem"), "no lock or ledger compare-and-set")
    assert(!slice.exists(isData) && !slice.exists(isPointer) && !slice.exists(isProvisioning))
    assert(r1.acquire.isEmpty && r2.acquire.isEmpty && r1.guard.isEmpty && r2.guard.isEmpty)
  }

  test("S9 I1/I2 a binding lost before VALIDATING fails publication; refused while missing") {
    val w = new World
    val lose = () => w.b.objects.deleteOutOfBand(bindingRef(profileSpec))
    val stages = w.fullStages(H.vectorParts).map {
      case _: DynamoStage => new DynamoStage(w, lose)
      case s              => s
    }
    val r1 = w.coordinator().exec(H.ledgerEntry, stages, "i1-a")
    info("I1/I2 trace: " + trace(w.log))
    r1.outcome match {
      case GuardedRunOutcome.NotPublished(rs) =>
        assert(rs.exists(_.contains("required data not present before LOADING -> VALIDATING")), rs)
      case other => fail("expected NotPublished, got " + other)
    }
    assert(w.state(F.runId) == RunState.Failed)
    assert(r1.pointer.isEmpty && r1.writes.pointerWrites == 0 && r1.release.isEmpty)
    assert(r1.presence.exists { case (s, p) => s == StoreKind.S3Vectors && !p.present })
    assert(H.ledgerStates(w.b).contains("S3_VECTORS VERIFIED"))

    // Refused while the target is missing: the strict guard, before any new data write.
    val before = w.log.calls.size
    val r2 = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "i1-b")
    assert(guardFinds(r2, FindingKind.BindingMissing), r2.guard)
    assert(
      r2.acquire.exists(_.locks.forall(_.classification.isInstanceOf[LockClassification.Adopted]))
    )
    assertNoDataOrPointer(w.log.calls.drop(before), r2)

    // Restoring IDENTICAL bytes is indistinguishable from the original through these ports: the
    // guard and verifyPresent pass, and the run publishes with no stage dispatch.
    Provisioning.publishBinding(w.b.objects, zones, Provisioning.binding(profileSpec))
    val r3 = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "i1-c")
    assert(r3.published, r3.outcome)
    assert(r3.writes.stageDispatches == 0 && r3.writes.pointerWrites == 1)
    assert(r3.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))
  }

  test("S9 a recreated empty index does not satisfy a VERIFIED vector stage on resume") {
    val w = new World
    crashOnRunUpdate(w, 2) // LOADING -> VALIDATING: every stage is already VERIFIED
    intercept[SimulatedCrash](
      w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "r-1")
    )
    w.b.tables.faults.clear()
    assert(w.state(F.runId) == RunState.Loading)
    w.recreatable.recreateEmpty(profileSpec.indexName)
    val before = w.log.calls.size
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "r-2")
    assert(r.guard.exists(_.passed), "an empty provisioned index passes the strict guard")
    r.outcome match {
      case GuardedRunOutcome.NotPresent(rs) => assert(rs.exists(_.startsWith("S3_VECTORS")), rs)
      case other                            => fail("expected NotPresent, got " + other)
    }
    assert(w.state(F.runId) == RunState.Loading, "ledger state unchanged")
    assert(r.release.isEmpty)
    assertNoDataOrPointer(w.log.calls.drop(before), r)
  }

  test("S9 I3 VALIDATING recovery with a lost target moves the run to FAILED, no pointer") {
    val w = new World
    crashOnRunUpdate(w, 3) // VALIDATING -> PUBLISHED
    intercept[SimulatedCrash](
      w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "v-1")
    )
    w.b.tables.faults.clear()
    assert(w.state(F.runId) == RunState.Validating)
    w.b.objects.deleteOutOfBand(bindingRef(profileSpec))
    val before = w.log.calls.size
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "v-2")
    r.outcome match {
      case GuardedRunOutcome.NotPublished(rs) =>
        assert(rs.exists(_.contains("before VALIDATING -> PUBLISHED")), rs)
      case other => fail("expected NotPublished, got " + other)
    }
    assert(w.state(F.runId) == RunState.Failed)
    assert(r.pointer.isEmpty && r.release.isEmpty && r.writes.stageDispatches == 0)
    val slice = w.log.calls.drop(before)
    assert(!slice.exists(isData) && !slice.exists(isPointer) && !slice.exists(isProvisioning))
  }

  test("S9 run-targets-v1: nonterminal resume refused; ABANDONED cleanup uses the v1 resources") {
    val w = new World
    seed(w, seededEntry, RunState.Loading)
    w.rawPut(w.coordinator().targetsItem(F.runId, seededTargets))
    val r = w.coordinator().exec(seededEntry, seededStages(w), "v1-resume")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("run-targets-v1"), m)
      case other                               => fail("expected TargetsRefused, got " + other)
    }
    assertSeededRefusal(w, r, RunState.Loading, targetsSeeded = true)

    val t = TestSupport.timing()
    val legacy = new LoadLocks(w.b.tables, TestSupport.tableNames, t.retrier, t.clock)
    assert(legacy.acquire(F.runId, "legacy-attempt-1", seededTargets).acquired)
    assert(w.rawLedger.transition(F.runId, RunState.Loading, RunState.Failed).outcome.succeeded)
    assert(w.rawLedger.transition(F.runId, RunState.Failed, RunState.Abandoned).outcome.succeeded)
    val a = w.coordinator().exec(seededEntry, seededStages(w), "v1-cleanup")
    assert(a.outcome == GuardedRunOutcome.Abandoned)
    assert(a.recordedTargets == seededTargets)
    assert(
      a.release.exists(rel =>
        rel.resources.size == 2 && rel.resources.forall(_._2 == ReleaseOutcome.Released)
      )
    )
    assert(a.pointer.isEmpty && a.acquire.isEmpty && a.guard.isEmpty)
  }

  test("the target-set item records the sorted resources and is read back exactly") {
    val w = new World
    val r = w.coordinator().exec(H.ledgerEntry, w.fullStages(H.vectorParts), "ts-1")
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
    assert(item.string("recordType").contains(GuardedRunCoordinator.TargetsRecordTypeV2))
    assert(item.string("releaseId").contains(Provisioning.ReleaseId))
    assert(
      w.coordinator().readTargetRecord(F.runId).map(_.map(_.pins.map(_.identity))) ==
        Right(Some(H.vectorParts.map(p => fixturePin(p.spec).identity).sortBy(t => (t._1, t._2))))
    )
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
  def assertSeededRefusal(
      w: World,
      r: GuardedRunReport,
      state: RunState,
      targetsSeeded: Boolean = false
  ): Unit = {
    val calls = w.log.calls
    assert(w.state(F.runId) == state, "state unchanged")
    if (targetsSeeded)
      assert(
        w.coordinator().readTargetRecord(F.runId).map(_.map(_.recordType)) ==
          Right(Some(GuardedRunCoordinator.TargetsRecordType)),
        "the seeded v1 item is unchanged"
      )
    else assert(w.coordinator().readTargets(F.runId) == Right(None), "no TARGETS item created")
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

  /** Provisioning calls (group P): `createIndex`, or a write of a binding object. Never expected
    * through `execute` or the loader (WO-7C-4).
    */
  def isProvisioning(c: Call): Boolean =
    c.kind == CallKind.Mutation && (c.op == "vectors.createIndex" ||
      (c.op == "s3.putIfAbsent" && c.detail.contains("vector-index-bindings/")))

  /** Models a physical index that was deleted and recreated EMPTY under the same name and
    * definition (the fake cannot delete): after `recreateEmpty(index)`, `getVectors` on it returns
    * nothing; `getIndex` still shows the same definition. Every other call passes through.
    */
  final class Recreatable(u: VectorStorePort) extends VectorStorePort {
    private var emptied = Set.empty[String]
    def recreateEmpty(indexName: String): Unit = emptied += indexName
    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = u.createIndex(bucket, definition)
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
    ): Either[StoreFailure, Vector[VectorRecord]] =
      if (emptied.contains(indexName)) u.getVectors(bucket, indexName, keys).map(_ => Vector.empty)
      else u.getVectors(bucket, indexName, keys)
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] =
      u.queryVectors(bucket, indexName, query, topK, filter)
  }

  def refused(r: GuardedRunReport, fragment: String): Boolean = r.outcome match {
    case GuardedRunOutcome.TargetsRefused(m) => m.contains(fragment)
    case _                                   => false
  }

  def guardFinds(r: GuardedRunReport, kind: FindingKind): Boolean =
    r.outcome == GuardedRunOutcome.GuardStopped && r.guard.exists {
      case PreWriteOutcome.Refused(fs, _)       => fs.exists(_.kind == kind)
      case PreWriteOutcome.ReadFailed(_, rs, _) => rs.exists(_.kind == kind)
      case _                                    => false
    }

  def bindingRef(spec: VectorIndexSpec): ObjectRef =
    IndexBinding.ref(zones, G.VectorBucket, spec.indexName)

  /** Crashes the `n`-th update of the run item (1: PLANNED -> LOADING, 2: LOADING -> VALIDATING, 3:
    * VALIDATING -> PUBLISHED).
    */
  def crashOnRunUpdate(w: World, n: Int): Unit = {
    var seen = 0
    w.b.tables.faults.inject("ddb.update", Fault.Crash) { key =>
      key == "RUN#" + F.runId.value + " | LEDGER" && { seen += 1; seen == n }
    }
  }

  /** The v2 pin the fixture release records for one provisioned index. */
  def fixturePin(spec: VectorIndexSpec): BindingPin =
    BindingPin(
      G.VectorBucket,
      spec.indexName,
      IndexBinding.relativeKey(G.VectorBucket, spec.indexName),
      Provisioning.binding(spec).bytes.checksum,
      "\"etag-observed-at-pin\""
    )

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
    def verifyPresent(): PresenceResult =
      throw new AssertionError("a rejected stage was checked")
  }

  /** Retained fakes with spied ports. Seed through the raw fakes in `b` before any spied call. */
  /** Every fixture call goes through `execute` with the fixture release (WO-7C-4). */
  extension (c: GuardedRunCoordinator)
    def exec(
        entry: RunLedgerEntry,
        stages: Vector[PlannedStageLoader],
        token: String
    ): GuardedRunReport = c.execute(entry, stages, token, Provisioning.ReleaseId)

  /** Every fixture vector index; a World provisions them (test-only, raw ports) unless told not to.
    */
  lazy val fixtureSpecs: Vector[VectorIndexSpec] =
    G.replayLoads.map(_._1) :+ topicSpec

  final class World(
      script: Map[Int, Either[StoreFailure, Vector[VectorRecord]]] = Map.empty,
      provisioned: Boolean = true
  ) {
    val b = new Backends
    if (provisioned)
      fixtureSpecs.foreach(s => Provisioning.provision(b.vectors, b.objects, zones, s))
    val log = new CallLog
    val tables = new SpyTables(b.tables, log)
    val objects = new SpyObjects(b.objects, log)
    val recreatable = new Recreatable(b.vectors)
    val vectors = new SpyVectors(recreatable, log, script)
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
        bucket: String = G.VectorBucket,
        releaseId: String = Provisioning.ReleaseId,
        declarations: Option[Map[String, BindingDeclaration]] = None
    ): VectorStage =
      new VectorStage(
        vectors,
        objects,
        zones,
        bucket,
        t.retrier,
        releaseId,
        parts,
        declarations.getOrElse(Provisioning.declarations(parts.map(_.spec)))
      )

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

    /** Test-only seeding through the raw ports: provision the index, then load the documents. */
    def seedVectors(spec: VectorIndexSpec, docs: Vector[VectorDocument]): Unit = {
      Provisioning.provision(b.vectors, b.objects, zones, spec)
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

    /** Opens the run (completion pointer and manifest), then reads every manifest artifact and
      * checks its checksum, all through the spied object port.
      */
    def verifyPresent(): PresenceResult =
      new S3RunReader(w.objects, zones).open(F.runId) match {
        case Left(m)    => PresenceResult.of(Vector("S3 run not open: " + m))
        case Right(run) =>
          PresenceResult.of(run.manifest.artifacts.flatMap { a =>
            w.objects.get(ArtifactKeys.ref(zones, a.zone, a.relativeKey)) match {
              case Left(f)        => Vector("read " + a.relativeKey + " failed: " + f)
              case Right(None)    => Vector(a.relativeKey + " is missing")
              case Right(Some(o)) =>
                Option
                  .when(o.content.checksum != a.contentChecksum)(a.relativeKey + " differs")
                  .toVector
            }
          })
      }
  }

  /** The DynamoDB stage. `afterLoad` is a test hook that runs after the stage's writes (used to
    * inject a target loss between the vector stage and VALIDATING, injection point I1/I2).
    */
  final class DynamoStage(w: World, afterLoad: () => Unit = () => ()) extends PlannedStageLoader {
    val store: StoreKind = StoreKind.DynamoDb
    def guardInput: GuardInput = GuardInput.NotGraphOrVector("DynamoDB runtime items")
    private def stores = {
      val t = TestSupport.timing()
      val names = TestSupport.tableNames
      (
        new EntityLinkCacheStore(w.tables, names, t.retrier, t.clock),
        new ArtifactRegistryStore(w.tables, names, t.retrier, t.clock),
        new EvidenceBundleStore(w.tables, names, t.retrier, t.clock)
      )
    }
    def loadAndVerify(): StageResult = {
      val (links, registry, bundles) = stores
      val result = new S3RunReader(w.objects, zones).open(F.runId).flatMap { run =>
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
      afterLoad()
      result
    }

    /** Reads every expected item back through the spied table port. */
    def verifyPresent(): PresenceResult = {
      val (links, registry, bundles) = stores
      val missing =
        H.linkEntries
          .filterNot(e => links.get(e.mentionId, e.policyVersion) == Right(Some(e)))
          .map(e => "entity link " + e.mentionId.value) ++
          H.registryEntries
            .filterNot(e => registry.get(e.artifactId, e.runId) == Right(Some(e)))
            .map(e => "registry entry " + e.artifactId) ++
          Option
            .when(bundles.get(F.queryId, F.bundle.bundleId) != Right(Some(F.bundle)))(
              "evidence bundle"
            )
            .toVector
      PresenceResult.of(missing.map(_ + " is not readable"))
    }
  }
}
