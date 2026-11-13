package scholarchain.storage.dynamodb

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

class RunLedgerSpec extends AnyFunSuite {

  private val stores = StoreKind.values.toVector

  val entry: RunLedgerEntry = RunLedgerEntry(
    F.runId,
    F.Snapshot,
    F.SchemaRevision,
    F.ResolutionPolicy,
    None,
    None,
    F.window,
    F.plan().manifest.toOption.get.bytes.checksum,
    stores
  )

  private def fresh(tables: InMemoryTables = TestSupport.freshTables(), maxAttempts: Int = 4) = {
    val timing = TestSupport.timing(maxAttempts = maxAttempts)
    (
      new RunLedgerStore(tables, TestSupport.tableNames, timing.retrier, timing.clock),
      tables,
      timing
    )
  }

  private def state(ledger: RunLedgerStore): RunState =
    ledger.read(F.runId).toOption.flatten.get.state

  test("golden: the run item and a stage item exactly as created") {
    val (ledger, tables, _) = fresh()
    ledger.create(entry)
    val run = tables.items(ledger.table).find(_.string(KeySchema.SortKey).contains("LEDGER")).get
    val stage =
      tables.items(ledger.table).find(_.string(KeySchema.SortKey).contains("STAGE#S3")).get
    val mismatches = Vector(
      TestSupport.goldenMismatch("phase7a/golden/dynamodb/run-ledger.item.json", run.pretty),
      TestSupport.goldenMismatch("phase7a/golden/dynamodb/run-ledger-stage.item.json", stage.pretty)
    ).flatten
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test("conditional creation, identical replay and conflicting payload") {
    val (ledger, tables, _) = fresh()
    val created = ledger.create(entry)
    assert(WriteCounts.of(created) == WriteCounts(5, 0, 0, 0, 0))
    val view = ledger.read(F.runId).toOption.flatten.get
    assert(view.entry == entry && view.state == RunState.Planned && view.version == 1L)

    val (replayLedger, _, _) = fresh(tables)
    assert(WriteCounts.of(replayLedger.create(entry)) == WriteCounts(0, 5, 0, 0, 0))

    val before = tables.items(ledger.table)
    val conflicting = replayLedger.create(entry.copy(planHash = ContentHash.ofText("another plan")))
    assert(WriteCounts.of(conflicting) == WriteCounts(0, 0, 1, 0, 0))
    assert(
      conflicting.head.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("conflict:")
    )
    assert(tables.items(ledger.table) == before)
  }

  test("the transition table is exactly the documented state machine") {
    val expected = Set(
      "PLANNED->LOADING",
      "PLANNED->ABANDONED",
      "LOADING->VALIDATING",
      "LOADING->FAILED",
      "VALIDATING->PUBLISHED",
      "VALIDATING->FAILED",
      "FAILED->LOADING",
      "FAILED->ABANDONED"
    )
    val actual = for {
      from <- RunState.values.toSet
      to <- RunState.values.toSet
      if RunState.allowed(from, to)
    } yield from.wire + "->" + to.wire
    assert(actual == expected)
    val stageExpected =
      Set(
        "PENDING->LOADING",
        "LOADING->LOADED",
        "LOADING->FAILED",
        "LOADED->VERIFIED",
        "LOADED->FAILED",
        "FAILED->LOADING"
      )
    val stageActual = for {
      from <- StageState.values.toSet
      to <- StageState.values.toSet
      if StageState.allowed(from, to)
    } yield from.wire + "->" + to.wire
    assert(stageActual == stageExpected)
  }

  test(
    "valid transitions advance state and version; an invalid one is rejected with no store call"
  ) {
    val (ledger, tables, _) = fresh()
    ledger.create(entry)
    assert(
      ledger.transition(F.runId, RunState.Planned, RunState.Loading).outcome == ItemOutcome.Created
    )
    assert(state(ledger) == RunState.Loading)
    assert(ledger.read(F.runId).toOption.flatten.get.version == 2L)

    val writes = tables.writeCallCount
    val invalid = ledger.transition(F.runId, RunState.Loading, RunState.Published)
    assert(invalid.outcome.isInstanceOf[ItemOutcome.Rejected] && invalid.attempts == 0)
    assert(tables.writeCallCount == writes)
    assert(state(ledger) == RunState.Loading)
  }

  test("a replayed transition is Unchanged; a stale one is Rejected") {
    val (ledger, _, _) = fresh()
    ledger.create(entry)
    ledger.transition(F.runId, RunState.Planned, RunState.Loading)
    assert(
      ledger
        .transition(F.runId, RunState.Planned, RunState.Loading)
        .outcome == ItemOutcome.Unchanged
    )
    val stale = ledger.transition(F.runId, RunState.Planned, RunState.Abandoned)
    assert(stale.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("stale transition"))
    assert(state(ledger) == RunState.Loading)
    assert(ledger.read(F.runId).toOption.flatten.get.version == 2L)
  }

  test(
    "a persisted transition whose acknowledgement is lost resolves as Unchanged, without a second update"
  ) {
    val tables = TestSupport.freshTables()
    val (ledger, _, _) = fresh(tables)
    ledger.create(entry)
    tables.faults.inject("ddb.update", Fault.LoseAcknowledgement)()
    val result = ledger.transition(F.runId, RunState.Planned, RunState.Loading)
    assert(result.outcome == ItemOutcome.Unchanged && result.attempts == 2)
    val view = ledger.read(F.runId).toOption.flatten.get
    assert(view.state == RunState.Loading && view.version == 2L)
  }

  test("PUBLISHED needs every required stage VERIFIED") {
    val (ledger, _, _) = fresh()
    ledger.create(entry)
    ledger.transition(F.runId, RunState.Planned, RunState.Loading)
    ledger.transition(F.runId, RunState.Loading, RunState.Validating)
    val blocked = ledger.transition(F.runId, RunState.Validating, RunState.Published)
    assert(
      blocked.outcome.asInstanceOf[ItemOutcome.Rejected].reason.contains("stages not VERIFIED")
    )
    stores.foreach { s =>
      assert(
        ledger
          .transitionStage(F.runId, s, StageState.Pending, StageState.Loading)
          .outcome == ItemOutcome.Created
      )
      assert(
        ledger
          .transitionStage(F.runId, s, StageState.Loading, StageState.Loaded)
          .outcome == ItemOutcome.Created
      )
    }
    stores.init.foreach(s =>
      ledger.transitionStage(F.runId, s, StageState.Loaded, StageState.Verified)
    )
    assert(
      ledger
        .transition(F.runId, RunState.Validating, RunState.Published)
        .outcome
        .isInstanceOf[ItemOutcome.Rejected]
    )
    ledger.transitionStage(F.runId, stores.last, StageState.Loaded, StageState.Verified)
    assert(
      ledger
        .transition(F.runId, RunState.Validating, RunState.Published)
        .outcome == ItemOutcome.Created
    )
    assert(state(ledger) == RunState.Published)
    assert(
      ledger
        .transition(F.runId, RunState.Published, RunState.Loading)
        .outcome
        .isInstanceOf[ItemOutcome.Rejected]
    )
  }

  test("failure and recovery: LOADING -> FAILED -> LOADING, with stage recovery") {
    val (ledger, _, _) = fresh()
    ledger.create(entry)
    ledger.transition(F.runId, RunState.Planned, RunState.Loading)
    ledger.transitionStage(F.runId, StoreKind.S3, StageState.Pending, StageState.Loading)
    assert(
      ledger
        .transitionStage(F.runId, StoreKind.S3, StageState.Loading, StageState.Failed)
        .outcome == ItemOutcome.Created
    )
    assert(
      ledger.transition(F.runId, RunState.Loading, RunState.Failed).outcome == ItemOutcome.Created
    )
    assert(
      ledger.transition(F.runId, RunState.Failed, RunState.Loading).outcome == ItemOutcome.Created
    )
    assert(
      ledger
        .transitionStage(F.runId, StoreKind.S3, StageState.Failed, StageState.Loading)
        .outcome == ItemOutcome.Created
    )
    assert(ledger.stages(F.runId).toOption.get.toMap.apply(StoreKind.S3) == StageState.Loading)
  }

  test("a concurrent change between read and update is detected by the condition and re-read") {
    val tables = TestSupport.freshTables()
    val (ledger, _, _) = fresh(tables)
    ledger.create(entry)
    // Another writer moves the run between this caller's read and its update.
    val racing = new ConditionalTablePort {
      private var raced = false
      def getItem(t: String, k: ItemKey) = tables.getItem(t, k)
      def putItem(t: String, i: Item, c: Condition) = tables.putItem(t, i, c)
      def query(t: String, p: String, s: Option[String], l: Int) = tables.query(t, p, s, l)
      def updateItem(t: String, k: ItemKey, set: Map[String, AttrValue], c: Condition) = {
        if (!raced) {
          raced = true
          tables.updateItem(
            t,
            k,
            Map("state" -> AttrValue.S("ABANDONED"), "version" -> AttrValue.n(2)),
            Condition.Always
          )
        }
        tables.updateItem(t, k, set, c)
      }
    }
    val timing = TestSupport.timing()
    val racer = new RunLedgerStore(racing, TestSupport.tableNames, timing.retrier, timing.clock)
    val result = racer.transition(F.runId, RunState.Planned, RunState.Loading)
    assert(result.outcome.asInstanceOf[ItemOutcome.Rejected].reason.startsWith("stale transition"))
    assert(result.attempts == 2)
    assert(state(ledger) == RunState.Abandoned)
  }

  test("ledger items are retained: no TTL attribute") {
    val (ledger, tables, _) = fresh()
    ledger.create(entry)
    assert(tables.items(ledger.table).forall(_.get("expiresAt").isEmpty))
  }

  test("a tampered ledger item fails to decode") {
    val (ledger, tables, _) = fresh()
    ledger.create(entry)
    val run = tables.items(ledger.table).find(_.string(KeySchema.SortKey).contains("LEDGER")).get
    tables.replaceOutOfBand(ledger.table, run.updated("snapshot", AttrValue.S("other-snapshot")))
    assert(ledger.read(F.runId).left.toOption.get.contains("does not match the payload hash"))
  }
}
