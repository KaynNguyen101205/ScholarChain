package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*

// Adversarial DynamoDB tests. Expectations come from modules/storage/STORAGE.md, section "DynamoDB"
// (common rules, TTL policy, RunLedger state machine, EntityLinkCache, QuerySession) and from
// record 003 rows for BatchWriteItem, condition expressions and TTL. Owner of any production defect
// these expose: storage-engineer.
class DynamoDbAdversarialSpec extends AnyFunSuite {

  private final class Env(maxAttempts: Int = 4, maxElapsed: Long = 60000L) {
    val time: Timing = timing(maxAttempts = maxAttempts, maxElapsedMillis = maxElapsed)
    val faults = new FaultInjector
    val backend: InMemoryTables = tables(faults)
    val port = new RecordingTables(backend)
    def ledger(): RunLedgerStore = new RunLedgerStore(port, tableNames, time.retrier, time.clock)
    def ledgerItems: Vector[Item] = backend.items(tableNames(LogicalTable.RunLedger))
  }

  private val run = runId("ledger")

  private def stateOf(env: Env, r: RunId = run): RunState = ok(env.ledger().read(r)).get.state

  private def stagesOf(env: Env, r: RunId = run): Map[StoreKind, StageState] =
    ok(env.ledger().stages(r)).toMap

  // ---- conditional create -----------------------------------------------------------------------

  test("a different identity under one run ID is Rejected and no stage item is written") {
    val env = new Env()
    val entry = ledgerEntry(run, Vector(StoreKind.S3))
    val first = env.ledger().create(entry)
    assert(first.map(_.outcome) == Vector(ItemOutcome.Created, ItemOutcome.Created))
    val replay = env.ledger().create(entry)
    assert(replay.map(_.outcome) == Vector(ItemOutcome.Unchanged, ItemOutcome.Unchanged))

    val other = ledgerEntry(run, StoreKind.values.toVector, ContentHash.ofText("another plan"))
    val conflict = env.ledger().create(other)
    assert(conflict.size == 1 && isRejected(conflict.head.outcome), conflict)
    assert(env.ledgerItems.size == 2, env.ledgerItems.map(_.keyText))
    assert(ok(env.ledger().read(run)).get.entry == entry)
  }

  test("a conflicting create-only item is never overwritten, and an identical one is Unchanged") {
    val env = new Env()
    val writer = new ConditionalItemWriter(env.port, "adv-entity-link-cache", env.time.retrier)
    def item(hashSeed: String, payload: String) = Item.of(
      "pk" -> AttrValue.S("ADV#1"),
      "sk" -> AttrValue.S("ITEM"),
      "payload" -> AttrValue.S(payload),
      "contentHash" -> AttrValue.S(ContentHash.ofText(hashSeed))
    )
    assert(writer.createOnly(item("one", "first")).outcome == ItemOutcome.Created)
    assert(writer.createOnly(item("one", "first")).outcome == ItemOutcome.Unchanged)
    assert(isRejected(writer.createOnly(item("two", "second")).outcome))
    assert(
      env.backend.items("adv-entity-link-cache").map(_.string("payload")) == Vector(Some("first"))
    )

    val calls = env.port.calls.size
    val noHash = Item.of("pk" -> AttrValue.S("ADV#2"), "sk" -> AttrValue.S("ITEM"))
    val r = writer.createOnly(noHash)
    assert(isRejected(r.outcome) && r.attempts == 0)
    assert(env.port.calls.size == calls)
  }

  test("entity-link decisions are create-only per mention and policy revision") {
    val env = new Env()
    val store = new EntityLinkCacheStore(env.port, tableNames, env.time.retrier, env.time.clock)
    val mention = ok(MentionId.parse("mnt1:" + hex32("adv-mention")))
    def entry(r: Option[ResearcherId], outcome: MatchOutcome, policy: String = "adv-policy-v1") =
      EntityLinkEntry(mention, work(1), policy, outcome, r, None, run)
    val alpha = researcher("link-alpha")
    assert(store.put(entry(Some(alpha), MatchOutcome.Accepted)).outcome == ItemOutcome.Created)
    // A later run reaching the same decision is an identical replay.
    val laterRun = entry(Some(alpha), MatchOutcome.Accepted).copy(runId = runId("later"))
    assert(store.put(laterRun).outcome == ItemOutcome.Unchanged)
    assert(
      isRejected(store.put(entry(Some(researcher("link-beta")), MatchOutcome.Accepted)).outcome)
    )
    assert(isRejected(store.put(entry(None, MatchOutcome.Unresolved)).outcome))
    assert(ok(store.get(mention, "adv-policy-v1")).flatMap(_.researcherId) == Some(alpha))
    // A new policy revision is a new key, never a reuse.
    assert(
      store
        .put(entry(None, MatchOutcome.Unresolved, "adv-policy-v2"))
        .outcome == ItemOutcome.Created
    )
    // An unresolved mention is never cached as an identity.
    val forged = entry(Some(alpha), MatchOutcome.Unresolved, "adv-policy-v3")
    val r = store.put(forged)
    assert(isRejected(r.outcome) && r.attempts == 0)
  }

  test("readers recompute contentHash and refuse a tampered item") {
    val env = new Env()
    env.ledger().create(ledgerEntry(run))
    val key = env.ledger().runKey(run)
    val stored = env.ledgerItems.find(_.key.contains(key)).get
    env.backend.replaceOutOfBand(
      tableNames(LogicalTable.RunLedger),
      stored.updated("snapshot", AttrValue.S("tampered-snapshot"))
    )
    assert(env.ledger().read(run).isLeft)
    env.backend.replaceOutOfBand(
      tableNames(LogicalTable.RunLedger),
      stored.updated("recordType", AttrValue.S("run-ledger-v0"))
    )
    assert(env.ledger().read(run).isLeft)
  }

  // ---- RunLedger transitions ---------------------------------------------------------------------

  // Transcribed from STORAGE.md "RunLedger", independently of the implementation's tables.
  private val specRun: Set[(RunState, RunState)] = {
    import RunState.*
    Set(
      Planned -> Loading,
      Loading -> Validating,
      Validating -> Published,
      Planned -> Abandoned,
      Loading -> Failed,
      Validating -> Failed,
      Failed -> Loading,
      Failed -> Abandoned
    )
  }
  private val specStage: Set[(StageState, StageState)] = {
    import StageState.*
    Set(
      Pending -> Loading,
      Loading -> Loaded,
      Loaded -> Verified,
      Loading -> Failed,
      Loaded -> Failed,
      Failed -> Loading
    )
  }

  test(
    "every run and stage transition outside the published state machine is Rejected with no store call"
  ) {
    val env = new Env()
    env.ledger().create(ledgerEntry(run))
    for (from <- RunState.values; to <- RunState.values if !specRun.contains(from -> to)) {
      val calls = env.port.calls.size
      val r = env.ledger().transition(run, from, to)
      assert(isRejected(r.outcome) && r.attempts == 0, (from, to, r))
      assert(env.port.calls.size == calls, (from, to))
    }
    for (from <- StageState.values; to <- StageState.values if !specStage.contains(from -> to)) {
      val calls = env.port.calls.size
      val r = env.ledger().transitionStage(run, StoreKind.S3, from, to)
      assert(isRejected(r.outcome) && r.attempts == 0, (from, to, r))
      assert(env.port.calls.size == calls, (from, to))
    }
    assert(stateOf(env) == RunState.Planned)
    assert(stagesOf(env).values.forall(_ == StageState.Pending))
  }

  test("every transition of the published state machine is accepted from its source state") {
    for ((from, to) <- specRun) {
      val env = new Env()
      env.ledger().create(ledgerEntry(run, Vector(StoreKind.S3)))
      walkTo(env, from)
      if (to == RunState.Published) verifyAll(env, Vector(StoreKind.S3))
      val r = env.ledger().transition(run, from, to)
      assert(r.outcome == ItemOutcome.Created, (from, to, r))
      assert(stateOf(env) == to)
    }
  }

  private def walkTo(env: Env, target: RunState): Unit = {
    import RunState.*
    val path: Vector[(RunState, RunState)] = target match {
      case Planned    => Vector.empty
      case Loading    => Vector(Planned -> Loading)
      case Validating => Vector(Planned -> Loading, Loading -> Validating)
      case Failed     => Vector(Planned -> Loading, Loading -> Failed)
      case Abandoned  => Vector(Planned -> Abandoned)
      case Published  => Vector(Planned -> Loading, Loading -> Validating)
    }
    path.foreach { case (f, t) =>
      assert(env.ledger().transition(run, f, t).outcome == ItemOutcome.Created, (f, t))
    }
  }

  private def verifyAll(env: Env, stores: Vector[StoreKind]): Unit = {
    import StageState.*
    stores.foreach { s =>
      Vector(Pending -> Loading, Loading -> Loaded, Loaded -> Verified).foreach { case (f, t) =>
        env.ledger().transitionStage(run, s, f, t)
      }
    }
  }

  test("a stale transition is Rejected and leaves state and version untouched") {
    val env = new Env()
    env.ledger().create(ledgerEntry(run))
    val before = ok(env.ledger().read(run)).get
    Vector(
      RunState.Failed -> RunState.Loading,
      RunState.Loading -> RunState.Validating,
      RunState.Validating -> RunState.Failed
    ).foreach { case (f, t) =>
      assert(isRejected(env.ledger().transition(run, f, t).outcome), (f, t))
    }
    val after = ok(env.ledger().read(run)).get
    assert(after.state == before.state && after.version == before.version)

    val stage =
      env.ledger().transitionStage(run, StoreKind.Neptune, StageState.Loaded, StageState.Verified)
    assert(isRejected(stage.outcome))
    assert(stagesOf(env)(StoreKind.Neptune) == StageState.Pending)
  }

  test("requesting the state a run is already in is Unchanged and does not bump the version") {
    val env = new Env()
    env.ledger().create(ledgerEntry(run))
    assert(
      env
        .ledger()
        .transition(run, RunState.Planned, RunState.Loading)
        .outcome == ItemOutcome.Created
    )
    val v = ok(env.ledger().read(run)).get.version
    assert(
      env
        .ledger()
        .transition(run, RunState.Planned, RunState.Loading)
        .outcome == ItemOutcome.Unchanged
    )
    assert(ok(env.ledger().read(run)).get.version == v)
  }

  test("a concurrent change between read and update makes the transition stale, not applied") {
    val env = new Env()
    env.ledger().create(ledgerEntry(run))
    walkTo(env, RunState.Loading)
    val rival = new RunLedgerStore(env.backend, tableNames, env.time.retrier, env.time.clock)
    env.port.beforeNextUpdate = Some(() =>
      assert(
        rival.transition(run, RunState.Loading, RunState.Failed).outcome == ItemOutcome.Created
      )
    )
    val r = env.ledger().transition(run, RunState.Loading, RunState.Validating)
    assert(isRejected(r.outcome), r)
    assert(stateOf(env) == RunState.Failed)
  }

  test("PUBLISHED is refused until every required stage is VERIFIED") {
    val env = new Env()
    val stores = StoreKind.values.toVector
    env.ledger().create(ledgerEntry(run, stores))
    walkTo(env, RunState.Validating)
    def publish() = env.ledger().transition(run, RunState.Validating, RunState.Published)

    assert(isRejected(publish().outcome))
    verifyAll(env, Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors))
    assert(isRejected(publish().outcome))
    env.ledger().transitionStage(run, StoreKind.DynamoDb, StageState.Pending, StageState.Loading)
    env.ledger().transitionStage(run, StoreKind.DynamoDb, StageState.Loading, StageState.Loaded)
    assert(isRejected(publish().outcome))
    assert(stateOf(env) == RunState.Validating)
    env.ledger().transitionStage(run, StoreKind.DynamoDb, StageState.Loaded, StageState.Verified)
    assert(publish().outcome == ItemOutcome.Created)
    assert(stateOf(env) == RunState.Published)
  }

  test("a forged VERIFIED stage of another store does not satisfy a required stage") {
    val env = new Env()
    env.ledger().create(ledgerEntry(run, Vector(StoreKind.S3, StoreKind.Neptune)))
    walkTo(env, RunState.Validating)
    verifyAll(env, Vector(StoreKind.S3))
    // An out-of-band item claims to be the NEPTUNE stage but holds the S3 store attribute.
    val neptuneKey = env.ledger().stageKey(run, StoreKind.Neptune)
    val s3Item = env.ledgerItems.find(_.key.contains(env.ledger().stageKey(run, StoreKind.S3))).get
    env.backend.replaceOutOfBand(
      tableNames(LogicalTable.RunLedger),
      s3Item
        .updated("pk", AttrValue.S(neptuneKey.pk))
        .updated("sk", AttrValue.S(neptuneKey.sk))
    )
    assert(
      isRejected(env.ledger().transition(run, RunState.Validating, RunState.Published).outcome)
    )
    assert(stateOf(env) == RunState.Validating)
  }

  // ---- batch writes -----------------------------------------------------------------------------

  private def batchItem(n: Int, payload: String = "p"): Item =
    Item.of(
      "pk" -> AttrValue.S("BATCH#" + n),
      "sk" -> AttrValue.S("ITEM"),
      "payload" -> AttrValue.S(payload)
    )

  private val batchTable = "adv-artifact-registry"

  test("a batch with two requests for one item is refused whole before any call") {
    val env = new Env()
    val driver = new BatchPutDriver(env.backend, batchTable, env.time.retrier)
    val result = driver.put(Vector(batchItem(1, "a"), batchItem(2), batchItem(1, "b")))
    assert(result.calls == 0)
    assert(result.results.forall(r => isRejected(r.outcome) && r.attempts == 0))
    assert(env.backend.batchCallCount == 0)
    assert(env.backend.items(batchTable).isEmpty)

    val direct = env.backend.batchPut(batchTable, Vector(batchItem(1), batchItem(1)))
    assert(direct.left.map(_.failureClass) == Left(FailureClass.PermanentValidation))
    assert(env.backend.items(batchTable).isEmpty)
  }

  test("a batch holds at most 25 requests") {
    val env = new Env()
    val driver = new BatchPutDriver(env.backend, batchTable, env.time.retrier)
    val over = driver.put((1 to 26).toVector.map(batchItem(_)))
    assert(over.calls == 0 && over.counts.rejected == 26)
    assert(env.backend.items(batchTable).isEmpty)
    assert(
      env.backend
        .batchPut(batchTable, (1 to 26).toVector.map(batchItem(_)))
        .left
        .map(_.failureClass) ==
        Left(FailureClass.PermanentValidation)
    )
    val atLimit = driver.put((1 to 25).toVector.map(batchItem(_)))
    assert(atLimit.counts == WriteCounts(25, 0, 0, 0, 0))
    assert(env.backend.items(batchTable).size == 25)
  }

  test("an item over 400 KB or a key over its byte bound refuses the whole batch") {
    val env = new Env()
    val driver = new BatchPutDriver(env.backend, batchTable, env.time.retrier)
    val big = batchItem(1).updated("payload", AttrValue.S("x" * (400 * 1024)))
    val longPk = Item.of("pk" -> AttrValue.S("p" * 2049), "sk" -> AttrValue.S("s"))
    val longSk = Item.of("pk" -> AttrValue.S("p"), "sk" -> AttrValue.S("s" * 1025))
    Vector(big, longPk, longSk).foreach { bad =>
      val result = driver.put(Vector(batchItem(2), bad))
      assert(result.calls == 0 && result.counts.rejected == 2, bad.keyText.take(20))
    }
    assert(env.backend.items(batchTable).isEmpty)
    val atBounds = Item.of("pk" -> AttrValue.S("p" * 2048), "sk" -> AttrValue.S("s" * 1024))
    assert(driver.put(Vector(atBounds)).counts.created == 1)
  }

  test("persistent UnprocessedItems stop at the attempt bound and are reported Failed") {
    val env = new Env(maxAttempts = 4)
    env.backend.leaveUnprocessed(2, times = 50)
    val driver = new BatchPutDriver(env.backend, batchTable, env.time.retrier)
    val result = driver.put((1 to 5).toVector.map(batchItem(_)))
    assert(result.calls == 4)
    assert(result.stopReason.contains(StopReason.AttemptsExhausted))
    assert(result.counts.created == 3 && result.counts.failed == 2, result.counts)
    result.results.filter(r => isFailed(r.outcome)).foreach { r =>
      assert(failure(r.outcome).failureClass == FailureClass.Throttled, r)
      assert(r.attempts == 4)
    }
    assert(env.time.sleeper.sleeps == Vector(100L, 200L, 400L))
    assert(env.backend.batchCallCount == 4)
  }

  test("persistent UnprocessedItems stop at the elapsed bound before a backoff would overrun it") {
    val env = new Env(maxAttempts = 100, maxElapsed = 650L)
    env.backend.leaveUnprocessed(1, times = 100)
    val driver = new BatchPutDriver(env.backend, batchTable, env.time.retrier)
    val result = driver.put((1 to 3).toVector.map(batchItem(_)))
    // Delays 100, 200 (300 ms elapsed), then 400 would end at 700 > 650: three attempts.
    assert(result.stopReason.contains(StopReason.ElapsedExhausted))
    assert(result.calls == 3)
    assert(env.time.sleeper.sleeps == Vector(100L, 200L))
    assert(env.time.clock.nowMillis() - StartMillis <= 650L)
    assert(result.counts.failed == 1 && result.counts.created == 2, result.counts)
  }

  // ---- TTL --------------------------------------------------------------------------------------

  test("only QuerySession items carry the TTL attribute, as epoch seconds") {
    val env = new Env()
    val ttlSeconds = 3600L
    env.ledger().create(ledgerEntry(run))
    val links = new EntityLinkCacheStore(env.port, tableNames, env.time.retrier, env.time.clock)
    links.put(
      EntityLinkEntry(
        ok(MentionId.parse("mnt1:" + hex32("ttl"))),
        work(1),
        "adv-policy-v1",
        MatchOutcome.Unresolved,
        None,
        None,
        run
      )
    )
    val sessions =
      new QuerySessionStore(env.port, tableNames, env.time.retrier, env.time.clock, ttlSeconds)
    val queryId = ok(QueryId.parse("qry-adv0ttl01"))
    sessions.create(session(queryId))
    val bundles = new EvidenceBundleStore(env.port, tableNames, env.time.retrier, env.time.clock)
    assert(bundles.put(bundle(queryId)).outcome == ItemOutcome.Created)
    val objects = new InMemoryObjectStore()
    assert(
      new S3RunPublisher(objects, zones, env.time.retrier).publish(twoArtifactPlan(run)).published
    )
    val published = ok(new S3RunReader(objects, zones).open(run))
    val registry = new ArtifactRegistryStore(env.port, tableNames, env.time.retrier, env.time.clock)
    assert(ok(registry.registerRun(published)).forall(_.outcome == ItemOutcome.Created))

    val ttlNames = Set("expiresAt", "ttl", "expiry", "expiresAtEpochSeconds")
    LogicalTable.values.foreach { t =>
      val items = env.backend.items(tableNames(t))
      assert(items.nonEmpty, t)
      items.foreach { item =>
        val ttlAttrs = item.attributes.keySet.intersect(ttlNames)
        if (t == LogicalTable.QuerySession) {
          assert(ttlAttrs == Set("expiresAt"), item.keyText)
          assert(
            item.get("expiresAt") == Some(AttrValue.n(StartMillis / 1000L + ttlSeconds)),
            item.get("expiresAt")
          )
        } else assert(ttlAttrs.isEmpty, (t, item.keyText))
      }
    }
  }

  private def session(q: QueryId, model: String = "adv-model-v1"): QuerySession =
    QuerySession(
      q,
      ContentHash.ofText("question"),
      "adv-config-v1",
      "adv-prompt-v1",
      model,
      "adv-fusion-v1"
    )

  private def bundle(q: QueryId): EvidenceBundle = {
    val evidence = ok(
      StableIds.evidenceId(
        EvidenceType.GraphEdge,
        "ce1:" + hex32("ev"),
        "adv-payload",
        Some(run),
        None
      )
    )
    val provenance = ok(
      Provenance.create(
        "adv-producer",
        Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, "adv/work-1"))),
        None,
        run,
        Some("adv-policy-v1"),
        Some("adv-model-v1"),
        Some("adv-prompt-v1"),
        None
      )
    )
    ok(
      EvidenceBundle.create(
        ok(StableIds.evidenceBundleId(q, Vector(evidence))),
        q,
        Vector(researcher("bundle")),
        Vector(evidence),
        Vector.empty,
        Some(window(2020, 2022)),
        None,
        provenance
      )
    )
  }

  test("a session is absent to readers from the second its expiresAt is reached") {
    // N4 (Phase 7B, record 008): QuerySessionStore refuses a ttlSeconds below its retry policy's
    // minimum, ceil((maxElapsedMillis + 1000) / 1000) s. The default adversarial policy (60000 ms)
    // needs 61 s, so this TTL-60 test now uses maxElapsed 59000 ms, whose minimum is exactly 60 s.
    // No retry happens in this test, so every clock advance and assertion keeps its meaning.
    val env = new Env(maxElapsed = 59000L)
    val store = new QuerySessionStore(env.port, tableNames, env.time.retrier, env.time.clock, 60L)
    val q = ok(QueryId.parse("qry-adv0ttl02"))
    assert(store.create(session(q)).outcome == ItemOutcome.Created)
    env.time.clock.advance(59000L)
    assert(ok(store.get(q)).isDefined)
    env.time.clock.advance(1000L)
    assert(ok(store.get(q)).isEmpty)
    // The expired item is still physically present, as record 003 says TTL deletion lags.
    assert(env.backend.items(tableNames(LogicalTable.QuerySession)).size == 1)
    val bundleId = ok(EvidenceBundleId.parse("evb1:" + hex32("late")))
    assert(isRejected(store.markAnswered(q, bundleId).outcome))
  }

  test("a session replay with other versions is a conflict") {
    // N4 (Phase 7B, record 008): QuerySessionStore refuses a ttlSeconds below its retry policy's
    // minimum, ceil((maxElapsedMillis + 1000) / 1000) s. The default adversarial policy (60000 ms)
    // needs 61 s, so this TTL-60 test now uses maxElapsed 59000 ms, whose minimum is exactly 60 s.
    // No retry happens in this test, so every clock advance and assertion keeps its meaning.
    val env = new Env(maxElapsed = 59000L)
    val store = new QuerySessionStore(env.port, tableNames, env.time.retrier, env.time.clock, 60L)
    val q = ok(QueryId.parse("qry-adv0ttl03"))
    assert(store.create(session(q)).outcome == ItemOutcome.Created)
    assert(store.create(session(q)).outcome == ItemOutcome.Unchanged)
    assert(isRejected(store.create(session(q, "adv-model-v2")).outcome))
    assert(ok(store.get(q)).get.session.modelVersion == "adv-model-v1")
  }

  test("re-creating an expired session does not report success for a session readers cannot see") {
    // STORAGE.md: readers treat expiresAt <= now as absent; Unchanged means the backend already
    // holds the requested state. A create that returns Unchanged over an expired item leaves the
    // caller with a session that get() reports absent and markAnswered() refuses.
    // N4 (Phase 7B, record 008): QuerySessionStore refuses a ttlSeconds below its retry policy's
    // minimum, ceil((maxElapsedMillis + 1000) / 1000) s. The default adversarial policy (60000 ms)
    // needs 61 s, so this TTL-60 test now uses maxElapsed 59000 ms, whose minimum is exactly 60 s.
    // No retry happens in this test, so every clock advance and assertion keeps its meaning.
    val env = new Env(maxElapsed = 59000L)
    val store = new QuerySessionStore(env.port, tableNames, env.time.retrier, env.time.clock, 60L)
    val q = ok(QueryId.parse("qry-adv0ttl04"))
    assert(store.create(session(q)).outcome == ItemOutcome.Created)
    env.time.clock.advance(61000L)
    val again = store.create(session(q))
    assert(!again.outcome.succeeded || ok(store.get(q)).isDefined, again)
  }
}
