package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.replay.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*

// Adversarial cross-store publication tests. Expectations come from modules/storage/STORAGE.md,
// section "Cross-store publication rule": no consumable run without `_PUBLISHED.json` holding the
// expected bytes, recovery by a fresh coordinator over retained state, VERIFIED stages skipped,
// and the publication order S3, NEPTUNE, S3_VECTORS, DYNAMODB. Owner of any production defect these
// expose: storage-engineer.
class CrossStoreAdversarialSpec extends AnyFunSuite {

  private val run = runId("cross-store")

  /** Retained backends shared by every coordinator and loader instance of one scenario. */
  private final class World {
    val time: Timing = timing()
    val objectFaults = new FaultInjector
    val tableFaults = new FaultInjector
    val objects = new InMemoryObjectStore(objectFaults)
    val backend: InMemoryTables = tables(tableFaults)
    val plan: RunPlan = twoArtifactPlan(run)
    val entry: RunLedgerEntry = ledgerEntry(run, StoreKind.values.toVector)
    val calls = scala.collection.mutable.Map.empty[StoreKind, Int].withDefaultValue(0)
    var failNeptune = false
    var crashIn: Option[StoreKind] = None

    def ledger(): RunLedgerStore = new RunLedgerStore(backend, tableNames, time.retrier, time.clock)
    def publisher(): CrossStorePublisher =
      new CrossStorePublisher(ledger(), objects, zones, time.retrier)

    private def counted(store: StoreKind)(body: => StageResult): StageResult = {
      calls(store) += 1
      if (crashIn.contains(store)) {
        crashIn = None
        throw new SimulatedCrash("crash inside the " + store.wire + " loader")
      }
      body
    }

    /** Fresh loader instances: S3 publishes the plan for real, DYNAMODB registers the published run
      * for real, NEPTUNE and S3_VECTORS are idempotent stand-ins.
      */
    def loaders(): Vector[StageLoader] = Vector(
      new StageLoader {
        val store = StoreKind.S3
        def loadAndVerify() = counted(store) {
          val report = new S3RunPublisher(objects, zones, time.retrier).publish(plan)
          val opened = new S3RunReader(objects, zones).open(run)
          StageResult(report.published && opened.isRight, report.counts, Vector.empty)
        }
      },
      new StageLoader {
        val store = StoreKind.Neptune
        def loadAndVerify() = counted(store) {
          if (failNeptune) StageResult(false, WriteCounts.zero, Vector("injected verify failure"))
          else StageResult(true, WriteCounts.zero, Vector.empty)
        }
      },
      new StageLoader {
        val store = StoreKind.S3Vectors
        def loadAndVerify() = counted(store)(StageResult(true, WriteCounts.zero, Vector.empty))
      },
      new StageLoader {
        val store = StoreKind.DynamoDb
        def loadAndVerify() = counted(store) {
          val registry =
            new ArtifactRegistryStore(backend, tableNames, time.retrier, time.clock)
          new S3RunReader(objects, zones).open(run) match {
            case Left(m)          => StageResult(false, WriteCounts.zero, Vector(m))
            case Right(published) =>
              registry.registerRun(published) match {
                case Left(m)        => StageResult(false, WriteCounts.zero, Vector(m))
                case Right(results) =>
                  val ids = published.manifest.artifacts.flatMap(_.artifactId.toOption)
                  val readBack = ids.forall(id => registry.get(id, run).exists(_.isDefined))
                  StageResult(
                    results.forall(_.outcome.succeeded) && readBack,
                    WriteCounts.of(results),
                    Vector.empty
                  )
              }
          }
        }
      }
    )

    def consumable: Boolean = ok(publisher().isPublished(entry))
    def pointerPresent: Boolean = objects.snapshot.exists(_._1 == publisher().pointerRef(run))
    def stageStates: Map[StoreKind, StageState] =
      ledger().stages(run).toOption.getOrElse(Vector.empty).toMap
    def runState: Option[RunState] = ledger().read(run).toOption.flatten.map(_.state)
  }

  private def cleanCounts(): (Int, Int, World) = {
    val w = new World
    val report = w.publisher().publish(w.entry, w.loaders())
    assert(report.published, report.state)
    (w.tableFaults.persisted, w.objectFaults.persisted, w)
  }

  /** Crash after `n` persists in one backend, check nothing is consumable, then recover. */
  private def crashThenRecover(n: Int, inTables: Boolean, reference: World): Unit = {
    val w = new World
    (if (inTables) w.tableFaults else w.objectFaults).crashAfterPersists(n)
    assertThrows[SimulatedCrash](w.publisher().publish(w.entry, w.loaders()))
    val label = (if (inTables) "tables" else "objects") + " crash after " + n + " persists"
    assert(!w.consumable, label)
    assert(!w.pointerPresent, label)
    assert(w.runState != Some(RunState.Published) || !w.pointerPresent, label)

    val verifiedAtCrash = w.stageStates.collect { case (s, StageState.Verified) => s }.toSet
    w.tableFaults.clear()
    w.objectFaults.clear()
    w.calls.clear()
    val recovery = w.publisher().publish(w.entry, w.loaders())
    assert(recovery.published, (label, recovery.state))
    assert(w.consumable, label)
    verifiedAtCrash.foreach(s => assert(w.calls(s) == 0, (label, s, w.calls)))
    assert(w.stageStates.values.forall(_ == StageState.Verified), label)
    assert(w.runState == Some(RunState.Published), label)
    // Recovery converges to exactly the clean state of every store.
    assert(w.objects.snapshot == reference.objects.snapshot, label)
    LogicalTable.values.foreach { t =>
      val strip = (i: Item) => i.attributes -- Set("createdAtMillis", "updatedAtMillis")
      assert(
        w.backend
          .items(tableNames(t))
          .map(strip) == reference.backend.items(tableNames(t)).map(strip),
        (label, t)
      )
    }
  }

  test(
    "a crash after any number of table persists leaves no consumable run, and recovery completes it"
  ) {
    val (tablePersists, _, reference) = cleanCounts()
    assert(tablePersists > 0)
    (0 until tablePersists).foreach(n => crashThenRecover(n, inTables = true, reference))
  }

  test(
    "a crash after any number of object persists leaves no consumable run, and recovery completes it"
  ) {
    val (_, objectPersists, reference) = cleanCounts()
    assert(objectPersists == 5)
    (0 until objectPersists).foreach(n => crashThenRecover(n, inTables = false, reference))
  }

  test(
    "stages run in publication order S3, NEPTUNE, S3_VECTORS, DYNAMODB whatever the loader order"
  ) {
    val w = new World
    var order = Vector.empty[StoreKind]
    val wrapped = w.loaders().reverse.map { l =>
      new StageLoader {
        val store = l.store
        def loadAndVerify() = { order :+= store; l.loadAndVerify() }
      }
    }
    assert(w.publisher().publish(w.entry, wrapped).published)
    assert(
      order == Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors, StoreKind.DynamoDb)
    )
  }

  test("a failed stage leaves the run FAILED and unconsumable; recovery skips the VERIFIED stage") {
    val w = new World
    w.failNeptune = true
    val failed = w.publisher().publish(w.entry, w.loaders())
    assert(!failed.published)
    assert(w.runState == Some(RunState.Failed))
    assert(w.stageStates(StoreKind.S3) == StageState.Verified)
    assert(w.stageStates(StoreKind.Neptune) == StageState.Failed)
    assert(w.stageStates(StoreKind.S3Vectors) == StageState.Pending)
    assert(w.calls(StoreKind.S3Vectors) == 0 && w.calls(StoreKind.DynamoDb) == 0)
    assert(!w.consumable && !w.pointerPresent)

    w.failNeptune = false
    w.calls.clear()
    val recovered = w.publisher().publish(w.entry, w.loaders())
    assert(recovered.published, recovered.state)
    assert(w.calls(StoreKind.S3) == 0)
    assert(w.calls(StoreKind.Neptune) == 1)
    assert(w.consumable)
  }

  test("a crash inside a stage loader is resumed by rerunning that stage only") {
    val w = new World
    w.crashIn = Some(StoreKind.S3Vectors)
    assertThrows[SimulatedCrash](w.publisher().publish(w.entry, w.loaders()))
    assert(w.stageStates(StoreKind.S3Vectors) == StageState.Loading)
    assert(!w.consumable)
    w.calls.clear()
    assert(w.publisher().publish(w.entry, w.loaders()).published)
    assert(w.calls(StoreKind.S3) == 0 && w.calls(StoreKind.Neptune) == 0)
    assert(w.calls(StoreKind.S3Vectors) == 1 && w.calls(StoreKind.DynamoDb) == 1)
  }

  test(
    "a run PUBLISHED in the ledger without its pointer is not consumable until the pointer is written"
  ) {
    val w = new World
    w.objectFaults.inject("s3.put", Fault.Crash)(_.endsWith("_PUBLISHED.json"))
    assertThrows[SimulatedCrash](w.publisher().publish(w.entry, w.loaders()))
    assert(w.runState == Some(RunState.Published))
    assert(!w.consumable)
    w.objectFaults.clear()
    w.calls.clear()
    val report = w.publisher().publish(w.entry, w.loaders())
    assert(report.published)
    assert(report.pointer.map(_.outcome) == Some(ItemOutcome.Created))
    assert(w.calls.values.sum == 0, w.calls)
    assert(w.consumable)
  }

  test("an identical replay loads no stage and leaves the pointer Unchanged") {
    val w = new World
    assert(w.publisher().publish(w.entry, w.loaders()).published)
    w.calls.clear()
    val replay = w.publisher().publish(w.entry, w.loaders())
    assert(replay.published)
    assert(replay.pointer.map(_.outcome) == Some(ItemOutcome.Unchanged))
    assert(w.calls.values.sum == 0)
  }

  test("a pointer with unexpected bytes is not consumable and is never replaced") {
    val w = new World
    val forged = ByteContent.utf8("{\"forged\":true}\n")
    w.objects.replaceOutOfBand(w.publisher().pointerRef(run), forged)
    assert(!w.consumable)
    val report = w.publisher().publish(w.entry, w.loaders())
    assert(!report.published)
    assert(!w.consumable)
    assert(w.objects.snapshot.find(_._1 == w.publisher().pointerRef(run)).map(_._2) == Some(forged))
  }

  test("an ABANDONED run loads nothing and never becomes consumable") {
    val w = new World
    assert(w.ledger().create(w.entry).forall(_.outcome.succeeded))
    assert(
      w.ledger()
        .transition(run, RunState.Planned, RunState.Abandoned)
        .outcome == ItemOutcome.Created
    )
    val report = w.publisher().publish(w.entry, w.loaders())
    assert(!report.published)
    assert(w.calls.values.sum == 0)
    assert(!w.consumable && !w.pointerPresent)
  }

  test("a different ledger identity under the same run ID publishes nothing") {
    val w = new World
    assert(w.publisher().publish(w.entry, w.loaders()).published)
    val other = ledgerEntry(run, StoreKind.values.toVector, ContentHash.ofText("other plan"))
    w.calls.clear()
    val report = w.publisher().publish(other, w.loaders())
    assert(!report.published)
    assert(w.calls.values.sum == 0)
    assert(!ok(w.publisher().isPublished(other)))
    assert(w.consumable)
  }
}
