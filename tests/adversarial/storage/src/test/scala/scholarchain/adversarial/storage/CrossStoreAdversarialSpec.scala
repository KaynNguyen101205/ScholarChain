package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.replay.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*
import GuardedRunFixtures.*

// Adversarial cross-store publication tests. Expectations come from modules/storage/STORAGE.md,
// sections "Cross-store publication rule" and "Guarded run": no consumable run without
// `_PUBLISHED.json` holding the expected bytes, recovery by a fresh coordinator over retained
// state, VERIFIED stages skipped, and the publication order S3, NEPTUNE, S3_VECTORS, DYNAMODB.
//
// Since WO-7C-3 the whole-run dispatch is internal, so every whole-run call goes through the
// production entry point GuardedRunCoordinator.execute, with the production GraphStage and
// VectorStage over fake ports, and S3 and DYNAMODB stages declaring NotGraphOrVector. Crashes and
// failures are injected through the fake ports (FaultInjector), never through stage wrappers.
// Every execute uses a fresh attempt token. Owner of any production defect these expose:
// storage-engineer.
class CrossStoreAdversarialSpec extends AnyFunSuite {

  private val run = runId("cross-store")

  /** Retained backends shared by every coordinator and stage instance of one scenario. */
  private final class World {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-cross-graph", b)
    val setup: RunSetup =
      RunSetup(run, g, Vector(1, 2), Vector(VectorPlanPart(topicSpec, topicDocs(run, 0 until 3))))
    val entry: RunLedgerEntry = setup.entry
    private var tokens = 0

    /** One live invocation with a fresh token and fresh stage instances. */
    def execute(
        e: RunLedgerEntry = entry,
        stages: Vector[PlannedStageLoader] = setup.stages(b)
    ): GuardedRunReport = {
      tokens += 1
      g.coordinator.exec(e, stages, "cross-" + tokens)
    }

    def objectFaults: FaultInjector = b.objectFaults
    def tableFaults: FaultInjector = b.tableFaults
    def consumable: Boolean = ok(g.coordinator.isPublished(run))
    def pointerPresent: Boolean = b.pointer(run).isDefined
    def stageStates: Map[StoreKind, StageState] = b.stageStates(run)
    def runState: Option[RunState] = b.state(run)
    def locksFree: Boolean = setup.resources.forall(r => b.lockHolder(r).forall(_._1 == "FREE"))

    /** Stores the dispatch loaded (not skipped) in one report, in dispatch order. */
    def loaded(r: GuardedRunReport): Vector[StoreKind] =
      r.dispatch.toVector.flatMap(_.stages.filter(_.result.isDefined).map(_.store))

    def dataWrites(from: Int): Vector[Call] =
      b.log.since(from).filter(_.group == Group.StageData)
  }

  /** A clean run, with the table persist count at the moment the pointer write is attempted. */
  private def cleanCounts(): (Int, Int, Int, World) = {
    val w = new World
    var tablesAtPointer = -1
    w.b.log.onEntry = c => if (c.group == Group.Pointer) tablesAtPointer = w.tableFaults.persisted
    val report = w.execute()
    w.b.log.onEntry = _ => ()
    assert(report.published, report.outcome)
    assert(tablesAtPointer > 0)
    // WO-7C-4: the test-side provisioning persisted binding objects before the run; they are not
    // crash points of the run.
    (
      w.tableFaults.persisted,
      w.objectFaults.persisted - w.b.provisioningObjectPersists,
      tablesAtPointer,
      w
    )
  }

  private def strip(i: Item): Map[String, AttrValue] =
    i.attributes -- Set("createdAtMillis", "updatedAtMillis")

  /** Crash after `n` persists in one backend, check what is consumable, then recover. */
  private def crashThenRecover(
      n: Int,
      faults: World => FaultInjector,
      backend: String,
      pointerWrittenFrom: Int,
      reference: World
  ): Unit = {
    val w = new World
    faults(w).crashAfterPersists(n)
    assertThrows[SimulatedCrash](w.execute())
    val label = backend + " crash after " + n + " persists"
    if (n < pointerWrittenFrom) {
      assert(!w.consumable, label)
      assert(!w.pointerPresent, label)
    } else {
      // Changed expectation: the lock release follows the pointer, so a crash there leaves an
      // already consumable run whose locks recovery must release.
      assert(w.consumable && w.runState == Some(RunState.Published), label)
    }
    assert(w.runState != Some(RunState.Published) || w.consumable == w.pointerPresent, label)

    val verifiedAtCrash = w.stageStates.collect { case (s, StageState.Verified) => s }.toSet
    w.b.objectFaults.clear()
    w.b.tableFaults.clear()
    w.b.vectorFaults.clear()
    w.g.faults.clear()
    w.b.stageCalls.clear()
    val recovery = w.execute()
    assert(recovery.published, (label, recovery.outcome))
    assert(w.consumable, label)
    verifiedAtCrash.foreach(s => assert(!w.loaded(recovery).contains(s), (label, s, recovery)))
    verifiedAtCrash
      .filter(s => s == StoreKind.S3 || s == StoreKind.DynamoDb)
      .foreach(s => assert(w.b.stageCalls(s) == 0, (label, s)))
    assert(w.stageStates.values.forall(_ == StageState.Verified), label)
    assert(w.runState == Some(RunState.Published), label)
    assert(w.locksFree, label)
    // Recovery converges to exactly the clean state of every store.
    assert(w.b.objects.snapshot == reference.b.objects.snapshot, label)
    LogicalTable.values.foreach { t =>
      assert(
        w.b.tbl.items(tableNames(t)).map(strip) == reference.b.tbl.items(tableNames(t)).map(strip),
        (label, t)
      )
    }
    assert(
      w.b.vectorStore.vectorsOf(VectorBucket, topicSpec.indexName) ==
        reference.b.vectorStore.vectorsOf(VectorBucket, topicSpec.indexName),
      label
    )
    assert(w.g.neptune.allNodes.toSet == reference.g.neptune.allNodes.toSet, label)
    assert(w.g.neptune.allRelationships.toSet == reference.g.neptune.allRelationships.toSet, label)
  }

  test(
    "a crash after any number of table persists leaves no consumable run before the pointer, and recovery completes it"
  ) {
    val (tablePersists, _, tablesAtPointer, reference) = cleanCounts()
    assert(tablePersists > tablesAtPointer)
    (0 until tablePersists).foreach(n =>
      crashThenRecover(n, _.tableFaults, "tables", tablesAtPointer, reference)
    )
    info("table crash points: " + tablePersists + "; pointer attempted after " + tablesAtPointer)
  }

  test(
    "a crash after any number of object persists leaves no consumable run, and recovery completes it"
  ) {
    val (_, objectPersists, _, reference) = cleanCounts()
    // S3 staging (2 artifacts, manifest, completion), Neptune load files, vector text and binding,
    // and the pointer, which is the last object persisted.
    assert(objectPersists > 5)
    assert(reference.b.objects.persistOrder.last == reference.b.pointerRef(run))
    (0 until objectPersists).foreach(n =>
      crashThenRecover(n, _.objectFaults, "objects", objectPersists, reference)
    )
    info("object crash points: " + objectPersists)
  }

  test("a crash after any number of vector row persists inside VectorStage is recovered") {
    val (_, _, _, reference) = cleanCounts()
    val rows = reference.b.vectorFaults.persisted
    assert(rows == 3)
    (0 until rows).foreach(n =>
      crashThenRecover(n, _.b.vectorFaults, "vector rows", Int.MaxValue, reference)
    )
  }

  test("a crash after any number of graph row persists inside GraphStage is recovered") {
    val (_, _, _, reference) = cleanCounts()
    val rows = reference.g.faults.persisted
    assert(rows > 0)
    (0 until rows).foreach(n =>
      crashThenRecover(n, _.g.faults, "graph rows", Int.MaxValue, reference)
    )
    info("graph row crash points: " + rows)
  }

  test(
    "stages run in publication order S3, NEPTUNE, S3_VECTORS, DYNAMODB whatever the stage order"
  ) {
    val w = new World
    val from = w.b.log.mark("execute with reversed stages")
    val r = w.execute(stages = w.setup.stages(w.b).reverse)
    assert(r.published, r.outcome)
    val order = Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors, StoreKind.DynamoDb)
    assert(w.loaded(r) == order)
    // The same order observed at the ports: S3 completion, then the Neptune load, then the vector
    // index, then the DynamoDB stage's first item.
    val calls = w.b.log.since(from)
    val completion =
      calls.indexWhere(c => c.op == "s3.putIfAbsent" && c.target.endsWith("_COMPLETE.json"))
    val startLoad = calls.indexWhere(_.op == "neptune.startLoad")
    // WO-7C-4: the vector stage never calls createIndex (consume-only); its first data write is
    // putVectors, and no provisioning call may appear at all.
    val createIndex = calls.indexWhere(_.op == "vectors.putVectors")
    assert(calls.forall(_.group != Group.Provisioning), calls.filter(_.group == Group.Provisioning))
    val ddb = calls.indexWhere(c => c.group == Group.StageData && c.op.startsWith("ddb."))
    assert(
      0 <= completion && completion < startLoad && startLoad < createIndex && createIndex < ddb,
      (completion, startLoad, createIndex, ddb)
    )
  }

  test("a failed stage leaves the run FAILED and unconsumable; recovery skips the VERIFIED stage") {
    val w = new World
    w.g.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    val from = w.b.log.mark("execute with a permanent Neptune load-start failure")
    val failed = w.execute()
    assert(!failed.published)
    assert(w.runState == Some(RunState.Failed))
    assert(w.stageStates(StoreKind.S3) == StageState.Verified)
    assert(w.stageStates(StoreKind.Neptune) == StageState.Failed)
    assert(w.stageStates(StoreKind.S3Vectors) == StageState.Pending)
    assert(w.loaded(failed) == Vector(StoreKind.S3, StoreKind.Neptune))
    val after = w.dataWrites(from)
    assert(after.forall(c => !c.op.startsWith("vectors.") && !c.op.startsWith("ddb.")), after)
    assert(w.b.stageCalls(StoreKind.DynamoDb) == 0)
    assert(!w.consumable && !w.pointerPresent)
    assert(!w.locksFree) // a FAILED run keeps its locks

    w.g.faults.clear()
    w.b.stageCalls.clear()
    val recovered = w.execute()
    assert(recovered.published, recovered.outcome)
    assert(w.b.stageCalls(StoreKind.S3) == 0)
    assert(w.loaded(recovered).headOption == Some(StoreKind.Neptune))
    assert(w.loaded(recovered).count(_ == StoreKind.Neptune) == 1)
    assert(w.consumable && w.locksFree)
  }

  test("a crash inside a stage's port is resumed by rerunning that stage only") {
    val w = new World
    w.b.vectorFaults.inject("vectors.put", Fault.Crash)()
    assertThrows[SimulatedCrash](w.execute())
    assert(w.stageStates(StoreKind.S3Vectors) == StageState.Loading)
    assert(!w.consumable)
    w.b.stageCalls.clear()
    val r = w.execute()
    assert(r.published, r.outcome)
    assert(w.b.stageCalls(StoreKind.S3) == 0)
    assert(w.loaded(r) == Vector(StoreKind.S3Vectors, StoreKind.DynamoDb))
    assert(w.b.stageCalls(StoreKind.DynamoDb) == 1)
  }

  test(
    "a run PUBLISHED in the ledger without its pointer is not consumable until the pointer is written"
  ) {
    val w = new World
    w.objectFaults.inject("s3.put", Fault.Crash)(_.endsWith("_PUBLISHED.json"))
    assertThrows[SimulatedCrash](w.execute())
    assert(w.runState == Some(RunState.Published))
    assert(!w.consumable)
    w.objectFaults.clear()
    w.b.stageCalls.clear()
    val report = w.execute()
    assert(report.published)
    assert(report.pointer.map(_.outcome) == Some(ItemOutcome.Created))
    assert(report.dispatch.isEmpty && report.writes.stageDispatches == 0)
    assert(w.b.stageCalls.values.sum == 0, w.b.stageCalls)
    assert(w.consumable && w.locksFree)
  }

  test("an identical replay loads no stage and leaves the pointer Unchanged") {
    val w = new World
    assert(w.execute().published)
    w.b.stageCalls.clear()
    val replay = w.execute()
    assert(replay.published)
    assert(replay.pointer.map(_.outcome) == Some(ItemOutcome.Unchanged))
    assert(replay.writes.stageDispatches == 0)
    assert(w.b.stageCalls.values.sum == 0)
  }

  test("a pointer with unexpected bytes is not consumable and is never replaced") {
    val w = new World
    val forged = ByteContent.utf8("{\"forged\":true}\n")
    w.b.objects.replaceOutOfBand(w.b.pointerRef(run), forged)
    assert(!w.consumable)
    val report = w.execute()
    assert(!report.published)
    assert(!w.consumable)
    assert(w.b.pointer(run) == Some(forged))
  }

  test("an ABANDONED run loads nothing and never becomes consumable") {
    val w = new World
    assert(w.b.rawLedger.create(w.entry).forall(_.outcome.succeeded))
    assert(
      w.b.rawLedger
        .transition(run, RunState.Planned, RunState.Abandoned)
        .outcome == ItemOutcome.Created
    )
    val from = w.b.log.mark("execute an ABANDONED run")
    val report = w.execute()
    assert(report.outcome == GuardedRunOutcome.Abandoned)
    assert(report.writes.stageDispatches == 0)
    assert(w.dataWrites(from).isEmpty)
    assert(w.b.stageCalls.values.sum == 0)
    assert(!w.consumable && !w.pointerPresent)
  }

  test("a different ledger identity under the same run ID publishes nothing") {
    val w = new World
    assert(w.execute().published)
    val other = ledgerEntry(run, StoreKind.values.toVector, ContentHash.ofText("other plan"))
    w.b.stageCalls.clear()
    val from = w.b.log.mark("execute another identity under the same run ID")
    val report = w.execute(e = other)
    assert(!report.published)
    assert(report.writes.stageDispatches == 0)
    assert(w.dataWrites(from).isEmpty)
    assert(w.b.stageCalls.values.sum == 0)
    assert(!ok(w.b.publisher.isPublished(other)))
    assert(w.consumable)
  }
}
