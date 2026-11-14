package scholarchain.storage.replay

import scala.collection.mutable

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** What a stage of a guarded run declares it will write (WO-7C-3).
  *
  *   - `Graph`: the complete Neptune load input and the graph target it writes.
  *   - `Vectors`: the vector bucket and every bound physical index with all of its documents.
  *   - `NotGraphOrVector`: an explicit declaration that the stage writes neither (the S3 and
  *     DynamoDB stages). The guard does not check its content, but its writes still follow the
  *     guard.
  */
enum GuardInput {
  case Graph(input: NeptuneLoadInput, target: LoadResource.GraphTarget)
  case Vectors(bucket: String, parts: Vector[VectorPlanPart])
  case NotGraphOrVector(reason: String)
}

/** A stage loader that declares its guard input. */
trait PlannedStageLoader extends StageLoader {
  def guardInput: GuardInput
}

/** One graph load target: its stable, configuration-derived ID bound to the bulk-loader and
  * graph-read ports of that target. The coordinator and every [[GraphStage]] must hold the SAME
  * instance, so the ID that is locked names exactly the graph the guard reads and the loader
  * writes.
  */
final class GraphTargetPorts(
    val target: LoadResource.GraphTarget,
    val loader: NeptuneLoaderPort,
    val graph: GraphReadPort
)

/** The production NEPTUNE stage. It executes exactly the input it declares, through the ports bound
  * to its graph target.
  */
final class GraphStage(
    val ports: GraphTargetPorts,
    objects: ObjectStorePort,
    val zones: ZoneMap,
    retrier: Retrier,
    val input: NeptuneLoadInput
) extends PlannedStageLoader {

  val store: StoreKind = StoreKind.Neptune

  def guardInput: GuardInput = GuardInput.Graph(input, ports.target)

  def loadAndVerify(): StageResult = {
    val r = new NeptuneGraphLoader(objects, zones, ports.loader, ports.graph, retrier).load(input)
    StageResult(
      r.loaded,
      r.counts,
      r.state match {
        case LoadState.NotLoaded(rs) => rs
        case LoadState.Loaded        => Vector.empty
      }
    )
  }
}

/** The production S3_VECTORS stage. It loads exactly the parts it declares into `bucket`, then
  * reads every vector back (at most 100 keys per call) and checks its content hash and its text.
  */
final class VectorStage(
    val vectors: VectorStorePort,
    val objects: ObjectStorePort,
    val zones: ZoneMap,
    val bucket: String,
    retrier: Retrier,
    val parts: Vector[VectorPlanPart]
) extends PlannedStageLoader {

  val store: StoreKind = StoreKind.S3Vectors

  def guardInput: GuardInput = GuardInput.Vectors(bucket, parts)

  def loadAndVerify(): StageResult = {
    val loader = new VectorLoader(vectors, objects, zones, bucket, retrier)
    val reports = parts.map(p => loader.load(p.spec, p.documents))
    val counts = reports.map(_.counts).foldLeft(WriteCounts.zero)(_ + _)
    val writeProblems = reports.flatMap(r =>
      (Vector(r.binding, r.index) ++ r.vectors).collect {
        case i if !i.outcome.succeeded => r.indexName + " " + i.key + ": " + i.outcome
      }
    )
    val readBack =
      if (writeProblems.nonEmpty) Vector.empty else parts.flatMap(p => readBackProblems(loader, p))
    StageResult(writeProblems.isEmpty && readBack.isEmpty, counts, writeProblems ++ readBack)
  }

  private def readBackProblems(loader: VectorLoader, part: VectorPlanPart): Vector[String] = {
    val name = part.spec.indexName
    val records = part.documents.flatMap(d => loader.record(part.spec, d).toOption)
    records.grouped(VectorLimits.MaxGetVectors).toVector.flatMap { group =>
      retrier.run(_ => vectors.getVectors(bucket, name, group.map(_.key))).result match {
        case Left(f)       => Vector("read back of " + name + " failed: " + f)
        case Right(stored) =>
          val byKey = stored.map(s => s.key -> s).toMap
          group.flatMap { r =>
            byKey.get(r.key) match {
              case None => Vector(name + " " + r.key + " is missing")
              case Some(s) if s.contentHash != r.contentHash =>
                Vector(name + " " + r.key + " differs from its record")
              case Some(s) =>
                loader.resolveText(s).left.toOption.map(m => name + " " + r.key + ": " + m).toVector
            }
          }
      }
    }
  }
}

/** Why a guarded run stopped, or how it ended. */
enum GuardedRunOutcome {

  /** The stages, declarations, entry or token are invalid. No store call was made. */
  case Rejected(reasons: Vector[String])

  /** The ledger entry could not be created, read or decoded, or conflicts with another identity. */
  case LedgerUnavailable(reason: String)

  /** The target set could not be recorded, differs from the recorded one, or is unreadable. */
  case TargetsRefused(reason: String)

  /** The full target set is not confirmed held by this attempt. No guard read, no data write. */
  case LocksNotAcquired(reason: String)

  /** The whole-plan guard did not pass. Locks are kept; the ledger state is unchanged. */
  case GuardStopped

  /** The run is ABANDONED; only lock cleanup ran. */
  case Abandoned

  /** The run is PUBLISHED and its pointer exists with the expected bytes. */
  case Published

  /** The dispatch, or the terminal pointer completion, ended without a consumable run. */
  case NotPublished(reasons: Vector[String])
}

/** Attempted writes of one `execute` call, counted at method entry, in three separate groups:
  *
  *   - `coordination`: every `putItem` and `updateItem` on the coordinator's table port (ledger run
  *     and stage items, the target-set item, lock items), including writes that fail;
  *   - `stageDispatches`: `loadAndVerify` calls of data stages (their own port writes are the
  *     stages' data writes, which the coordinator does not see; tests count them with spies);
  *   - `pointerWrites`: `putIfAbsent` calls for the per-run publication pointer.
  */
final case class WriteTally(coordination: Int, stageDispatches: Int, pointerWrites: Int)

/** What one `execute` call did. `ledgerPath` holds the run state read at the start and, after a
  * dispatch, the state read at the end. `recordedTargets` is the target set the run is bound to.
  */
final case class GuardedRunReport(
    runId: RunId,
    attemptToken: String,
    ledger: Vector[ItemResult],
    ledgerPath: Vector[RunState],
    targets: Option[ItemResult],
    recordedTargets: Vector[LoadResource],
    acquire: Option[AcquireResult],
    guard: Option[PreWriteOutcome],
    dispatch: Option[CrossStoreReport],
    pointer: Option[ItemResult],
    release: Option[ReleaseResult],
    notes: Vector[String],
    writes: WriteTally,
    outcome: GuardedRunOutcome
) {
  def published: Boolean = outcome == GuardedRunOutcome.Published
}

/** The production whole-run entry point (WO-7C-3): fresh loads and resumes use [[execute]].
  *
  * The coordinator builds the [[PreWriteGuard]] from the same ports the production stages must
  * hold: the graph target's ports, the vector port, the object port, the zone map and the vector
  * bucket. `execute` rejects any stage set that does not use them.
  *
  * Operating rules: loads stay serialized, and at most one live invocation per run exists at a
  * time. The caller supplies a fresh attempt token per live invocation (LoadLocks L1); the
  * coordinator checks its grammar but cannot prove uniqueness.
  */
final class GuardedRunCoordinator(
    tablePort: ConditionalTablePort,
    tables: TableNames,
    objects: ObjectStorePort,
    zones: ZoneMap,
    graph: GraphTargetPorts,
    vectors: VectorStorePort,
    vectorBucket: String,
    retrier: Retrier,
    clock: Clock
) extends PublishedRuns {

  import GuardedRunCoordinator.*

  private val guard = new PreWriteGuard(graph.graph, vectors, objects, zones, vectorBucket)

  private val gate =
    new CrossStorePublisher(
      new RunLedgerStore(tablePort, tables, retrier, clock),
      objects,
      zones,
      retrier
    )

  /** The public run gate, unchanged: ledger PUBLISHED and the pointer with the expected bytes. */
  def isPublished(runId: RunId): Either[String, Boolean] = gate.isPublished(runId)

  def targetsKey(runId: RunId): ItemKey = ItemKey("RUN#" + runId.value, TargetsSortKey)

  /** The create-only target-set item: the sorted lock partition keys of every resource. */
  def targetsItem(runId: RunId, resources: Vector[LoadResource]): Item = {
    val key = targetsKey(runId)
    val pks = sortedKeys(resources)
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S(key.pk),
      KeySchema.SortKey -> AttrValue.S(key.sk),
      CommonAttributes.RecordType -> AttrValue.S(TargetsRecordType),
      "runId" -> AttrValue.S(runId.value),
      "resources" -> AttrValue.L(pks.map(AttrValue.S(_))),
      CommonAttributes.ContentHash -> AttrValue.S(targetsHash(runId, pks))
    )
  }

  /** The recorded target set of a run, checked against its key, record type, run and hash. */
  def readTargets(runId: RunId): Either[String, Option[Vector[LoadResource]]] =
    readTargetsWith(tablePort, runId)

  private def readTargetsWith(
      port: ConditionalTablePort,
      runId: RunId
  ): Either[String, Option[Vector[LoadResource]]] = {
    val key = targetsKey(runId)
    retrier.run(_ => port.getItem(tables(LogicalTable.RunLedger), key)).result match {
      case Left(f)           => Left("target set of " + runId.value + " unreadable: " + f)
      case Right(None)       => Right(None)
      case Right(Some(item)) =>
        val pks: Either[String, Vector[String]] = item.get("resources") match {
          case Some(AttrValue.L(vs)) =>
            vs.foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) {
              case (acc, AttrValue.S(s)) => acc.map(_ :+ s)
              case (_, other)            => Left("target set holds a non-string " + other)
            }
          case other => Left("target set has no resource list (got " + other + ")")
        }
        for {
          _ <- Either.cond(
            item.string(CommonAttributes.RecordType).contains(TargetsRecordType),
            (),
            "target set record type is not " + TargetsRecordType
          )
          _ <- Either.cond(item.key.contains(key), (), "target set key is not " + key)
          _ <- Either.cond(
            item.string("runId").contains(runId.value),
            (),
            "target set names another run"
          )
          list <- pks
          resources <- list.foldLeft[Either[String, Vector[LoadResource]]](Right(Vector.empty)) {
            (acc, pk) =>
              acc.flatMap(v =>
                LoadLockKeys
                  .resourceOf(pk)
                  .toRight("target set holds an invalid key " + pk)
                  .map(v :+ _)
              )
          }
          _ <- Either.cond(
            item.string(CommonAttributes.ContentHash).contains(targetsHash(runId, list)) &&
              list == sortedKeys(resources),
            (),
            "target set content hash or order does not match its resources"
          )
        } yield Some(resources)
    }
  }

  // ---- declarations ------------------------------------------------------------------------------

  private final case class Declared(
      graph: Option[GraphStage],
      vectors: Option[VectorStage],
      resources: Vector[LoadResource]
  ) {
    def plan(runId: RunId): PreWritePlan =
      PreWritePlan(runId, graph.map(_.input), vectors.map(_.parts).getOrElse(Vector.empty))
  }

  private def validate(
      entry: RunLedgerEntry,
      stages: Vector[PlannedStageLoader],
      token: String
  ): Either[Vector[String], Declared] = {
    val problems = Vector.newBuilder[String]
    AttemptToken.problem(token).foreach(problems += _)
    if (entry == null) return Left(Vector("the ledger entry must not be null"))
    problems ++= entry.problems.map("ledger entry: " + _)
    val stores = stages.map(_.store)
    if (stores.distinct.size != stores.size)
      problems += "two stages declare one store: " + stores.map(_.wire).mkString(", ")
    if (stores.toSet != entry.requiredStores.toSet)
      problems += "stages must cover the required stores exactly once: required " +
        entry.requiredStores.map(_.wire).mkString(", ") + ", got " + stores
          .map(_.wire)
          .mkString(", ")

    var graphStage: Option[GraphStage] = None
    var vectorStage: Option[VectorStage] = None
    stages.foreach { stage =>
      val label = "stage " + stage.store.wire + ": "
      stage.store match {
        case StoreKind.Neptune =>
          stage match {
            case g: GraphStage =>
              graphStage = Some(g)
              val in = g.input
              if (!(g.ports eq graph))
                problems += label + "bound to another graph target or port than the guard's"
              if (!(g.zones eq zones)) problems += label + "uses another zone map than the guard's"
              if (in.runId != entry.runId)
                problems += label + "input run " + in.runId.value + " is not the ledger run"
              if (in.window != entry.window)
                problems += label + "input window differs from the ledger"
              if (in.snapshot != entry.snapshot)
                problems += label + "input snapshot differs from the ledger"
              if (in.schemaRevision != entry.schemaRevision)
                problems += label + "input schema revision differs from the ledger"
              if (in.policyRevision != entry.policyRevision)
                problems += label + "input policy revision differs from the ledger"
            case _ => problems += label + "must be the production GraphStage"
          }
        case StoreKind.S3Vectors =>
          stage match {
            case v: VectorStage =>
              vectorStage = Some(v)
              if (!(v.vectors eq vectors))
                problems += label + "uses another vector port than the guard's"
              if (!(v.objects eq objects))
                problems += label + "uses another object port than the guard's"
              if (!(v.zones eq zones)) problems += label + "uses another zone map than the guard's"
              if (v.bucket != vectorBucket)
                problems += label + "bucket " + v.bucket + " is not the guard's bucket " + vectorBucket
              if (v.parts.isEmpty) problems += label + "declares no vector index"
              val names = v.parts.map(_.spec.indexName)
              names
                .groupBy(identity)
                .collect { case (n, xs) if xs.size > 1 => n }
                .toVector
                .sorted
                .foreach(n => problems += label + "two parts bind index " + n)
              v.parts.foreach(p =>
                p.documents.zipWithIndex
                  .filter(_._1.runId != entry.runId)
                  .foreach { (d, i) =>
                    problems += label + p.spec.indexName + " document " + i + " names run " +
                      d.runId.value + ", not the ledger run"
                  }
              )
            case _ => problems += label + "must be the production VectorStage"
          }
        case _ =>
          stage.guardInput match {
            case GuardInput.NotGraphOrVector(reason) if reason != null && reason.nonEmpty => ()
            case GuardInput.NotGraphOrVector(_)                                           =>
              problems += label + "a NotGraphOrVector declaration needs a reason"
            case _ =>
              problems += label + "declares a graph or vector input but is not a graph or vector stage"
          }
      }
    }
    val resources =
      graphStage.map(_.ports.target).toVector ++
        vectorStage.toVector
          .flatMap(v => v.parts.map(p => LoadResource.VectorIndex(v.bucket, p.spec.indexName)))
          .distinct
    resources.flatMap(LoadLockKeys.problems).foreach(problems += "target: " + _)
    if (resources.isEmpty) problems += "a guarded run needs at least one graph or vector target"
    val all = problems.result()
    if (all.nonEmpty) Left(all) else Right(Declared(graphStage, vectorStage, resources))
  }

  // ---- execution ---------------------------------------------------------------------------------

  /** Validates the stages, then drives the run by its ledger state. See STORAGE.md, "Guarded run".
    */
  def execute(
      entry: RunLedgerEntry,
      stages: Vector[PlannedStageLoader],
      attemptToken: String
  ): GuardedRunReport = {
    val counted = new CountingTablePort(tablePort)
    val countedObjects = new CountingObjectStore(objects)
    val ledger = new RunLedgerStore(counted, tables, retrier, clock)
    val locks = new LoadLocks(counted, tables, retrier, clock)
    val targetWriter = new ConditionalItemWriter(counted, ledger.table, retrier)
    val publisher = new CrossStorePublisher(ledger, countedObjects, zones, retrier)
    var dispatches = 0

    val runId = if (entry == null) null else entry.runId
    var ledgerLog = Vector.empty[ItemResult]
    val path = mutable.ArrayBuffer.empty[RunState]
    var targets: Option[ItemResult] = None
    var recorded = Vector.empty[LoadResource]
    var acquired: Option[AcquireResult] = None
    var guardOutcome: Option[PreWriteOutcome] = None
    var dispatch: Option[CrossStoreReport] = None
    var pointer: Option[ItemResult] = None
    var release: Option[ReleaseResult] = None
    val notes = Vector.newBuilder[String]

    def finish(outcome: GuardedRunOutcome): GuardedRunReport =
      GuardedRunReport(
        runId,
        attemptToken,
        ledgerLog,
        path.toVector,
        targets,
        recorded,
        acquired,
        guardOutcome,
        dispatch,
        pointer,
        release,
        notes.result(),
        WriteTally(counted.writes, dispatches, countedObjects.writes),
        outcome
      )

    def counting(stage: StageLoader): StageLoader =
      new StageLoader {
        val store: StoreKind = stage.store
        def loadAndVerify(): StageResult = {
          dispatches += 1
          stage.loadAndVerify()
        }
      }

    def sameSet(a: Vector[LoadResource], b: Vector[LoadResource]): Boolean =
      sortedKeys(a) == sortedKeys(b)

    def releaseRecorded(): Unit =
      readTargetsWith(counted, runId) match {
        case Left(m)         => notes += "residual locks not released: " + m
        case Right(None)     => notes += "no recorded target set: no residual lock to release"
        case Right(Some(rs)) =>
          recorded = rs
          release = Some(locks.release(runId, rs))
      }

    def readFinalState(): Option[RunState] =
      ledger.read(runId) match {
        case Right(Some(v)) =>
          path += v.state
          Some(v.state)
        case other =>
          notes += "final ledger read: " + other
          None
      }

    def dispatchAndRelease(declared: Declared): GuardedRunOutcome = {
      val report = publisher.publish(entry, stages.map(counting))
      dispatch = Some(report)
      pointer = report.pointer
      if (readFinalState().contains(RunState.Published))
        release = Some(locks.release(runId, recorded))
      else notes += "the run is not PUBLISHED: its locks are kept"
      report.state match {
        case CrossStoreState.Published        => GuardedRunOutcome.Published
        case CrossStoreState.NotPublished(rs) => GuardedRunOutcome.NotPublished(rs)
      }
    }

    def acquireAll(set: Vector[LoadResource]): Option[GuardedRunOutcome] = {
      val a = locks.acquire(runId, attemptToken, set)
      acquired = Some(a)
      if (a.acquired) None
      else
        Some(
          GuardedRunOutcome.LocksNotAcquired(
            a.rejected
              .orElse(a.stoppedAt.map(l => l.key.toString + ": " + l.classification))
              .getOrElse("not every target lock is held")
          )
        )
    }

    /** The recorded set is confirmed: acquire it in full, run the whole guard, then dispatch. */
    def proceedWith(
        declared: Declared,
        set: Vector[LoadResource],
        state: RunState
    ): GuardedRunReport = {
      recorded = set.sorted(using LoadLockKeys.ordering)
      acquireAll(recorded) match {
        case Some(stopped) => finish(stopped)
        case None          =>
          val g = guard.check(declared.plan(runId))
          guardOutcome = Some(g)
          if (!g.passed) {
            notes += "guard did not pass: locks kept, ledger state " + state.wire + " unchanged"
            finish(GuardedRunOutcome.GuardStopped)
          } else finish(dispatchAndRelease(declared))
      }
    }

    validate(entry, stages, attemptToken) match {
      case Left(reasons)   => finish(GuardedRunOutcome.Rejected(reasons))
      case Right(declared) =>
        ledgerLog = ledger.create(entry)
        if (!ledgerLog.forall(_.outcome.succeeded))
          finish(GuardedRunOutcome.LedgerUnavailable("ledger create: " + ledgerLog.mkString("; ")))
        else
          ledger.read(runId) match {
            case Left(m)     => finish(GuardedRunOutcome.LedgerUnavailable("ledger read: " + m))
            case Right(None) =>
              finish(GuardedRunOutcome.LedgerUnavailable("run missing after create"))
            case Right(Some(view)) =>
              path += view.state
              view.state match {
                case RunState.Published =>
                  // Terminal replay: no acquire, no guard, no stage dispatch, no promotion.
                  val p = publisher.completePointer(entry)
                  pointer = Some(p)
                  releaseRecorded()
                  p.outcome match {
                    case ItemOutcome.Created | ItemOutcome.Unchanged =>
                      finish(GuardedRunOutcome.Published)
                    case ItemOutcome.Rejected(r) =>
                      finish(
                        GuardedRunOutcome.NotPublished(
                          Vector("publication pointer conflicts: " + r)
                        )
                      )
                    case ItemOutcome.Failed(f) =>
                      finish(
                        GuardedRunOutcome.NotPublished(
                          Vector("publication pointer outcome unresolved: " + f)
                        )
                      )
                  }
                case RunState.Abandoned =>
                  releaseRecorded()
                  finish(GuardedRunOutcome.Abandoned)
                case RunState.Validating =>
                  // Existing recovery: every stage is VERIFIED, so nothing is dispatched. Ownership
                  // is confirmed by acquiring the recorded set (held on entry or adopted).
                  readTargetsWith(counted, runId) match {
                    case Left(m)     => finish(GuardedRunOutcome.TargetsRefused(m))
                    case Right(None) =>
                      finish(
                        GuardedRunOutcome.TargetsRefused(
                          "no recorded target set: lock ownership cannot be confirmed"
                        )
                      )
                    case Right(Some(rs)) =>
                      recorded = rs
                      if (!sameSet(rs, declared.resources))
                        finish(
                          GuardedRunOutcome.TargetsRefused(
                            "declared targets " + sortedKeys(declared.resources).mkString(", ") +
                              " differ from the recorded " + sortedKeys(rs).mkString(", ")
                          )
                        )
                      else
                        acquireAll(rs).map(finish).getOrElse(finish(dispatchAndRelease(declared)))
                  }
                case RunState.Planned =>
                  // Only a PLANNED run may initialize its target set (create-only, before any
                  // lock). An existing item must match exactly: a different contentHash is a
                  // conflict, and an Unchanged result is confirmed by reading the item back.
                  val t = targetWriter.createOnly(targetsItem(runId, declared.resources))
                  targets = Some(t)
                  t.outcome match {
                    case ItemOutcome.Rejected(r) =>
                      finish(
                        GuardedRunOutcome.TargetsRefused(
                          "the declared target set differs from the recorded one: " + r
                        )
                      )
                    case ItemOutcome.Failed(f) =>
                      finish(GuardedRunOutcome.TargetsRefused("target set write unresolved: " + f))
                    case ItemOutcome.Created =>
                      proceedWith(declared, declared.resources, view.state)
                    case ItemOutcome.Unchanged =>
                      readTargetsWith(counted, runId) match {
                        case Right(Some(rs)) if sameSet(rs, declared.resources) =>
                          proceedWith(declared, rs, view.state)
                        case other =>
                          finish(
                            GuardedRunOutcome.TargetsRefused(
                              "the recorded target set does not match the declared one exactly: " +
                                other
                            )
                          )
                      }
                  }
                case RunState.Loading | RunState.Failed =>
                  // An existing LOADING or FAILED run must already have a recorded target set
                  // (execute writes it while the run is still PLANNED). Absent, unreadable or
                  // mismatched: refuse before any TARGETS write, lock call, guard, dispatch or
                  // pointer write. The caller's targets are never adopted for such a run.
                  readTargetsWith(counted, runId) match {
                    case Left(m) =>
                      finish(
                        GuardedRunOutcome.TargetsRefused(
                          "existing " + view.state.wire + " run: " + m
                        )
                      )
                    case Right(None) =>
                      finish(
                        GuardedRunOutcome.TargetsRefused(
                          "existing " + view.state.wire + " run has no recorded target set; it " +
                            "predates guarded runs or was loaded outside execute, so its original " +
                            "targets cannot be verified"
                        )
                      )
                    case Right(Some(rs)) if !sameSet(rs, declared.resources) =>
                      recorded = rs
                      finish(
                        GuardedRunOutcome.TargetsRefused(
                          "declared targets " + sortedKeys(declared.resources).mkString(", ") +
                            " differ from the recorded " + sortedKeys(rs).mkString(", ")
                        )
                      )
                    case Right(Some(rs)) => proceedWith(declared, rs, view.state)
                  }
              }
          }
    }
  }
}

object GuardedRunCoordinator {

  val TargetsSortKey = "TARGETS"
  val TargetsRecordType = "run-targets-v1"

  private def sortedKeys(resources: Vector[LoadResource]): Vector[String] =
    resources.map(LoadLockKeys.key(_).pk).distinct.sorted(using UnsignedUtf8.ordering)

  private def targetsHash(runId: RunId, pks: Vector[String]): String =
    ContentHash.ofWire(Enc.obj("runId" -> Enc.str(runId.value), "resources" -> Enc.strings(pks)))
}

/** Counts write attempts at method entry, including writes that fail. */
private final class CountingTablePort(u: ConditionalTablePort) extends ConditionalTablePort {
  var writes = 0
  def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] =
    u.getItem(table, key)
  def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
    writes += 1
    u.putItem(table, item, condition)
  }
  def updateItem(
      table: String,
      key: ItemKey,
      set: Map[String, AttrValue],
      condition: Condition
  ): Either[StoreFailure, WriteAck] = {
    writes += 1
    u.updateItem(table, key, set, condition)
  }
  def query(
      table: String,
      partitionKey: String,
      sortKeyPrefix: Option[String],
      limit: Int
  ): Either[StoreFailure, Vector[Item]] = u.query(table, partitionKey, sortKeyPrefix, limit)
}

/** Counts publication-pointer write attempts at method entry; the publisher writes nothing else. */
private final class CountingObjectStore(u: ObjectStorePort) extends ObjectStorePort {
  var writes = 0
  def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] = {
    writes += 1
    u.putIfAbsent(ref, content)
  }
  def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = u.get(ref)
  def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] =
    u.list(bucket, prefix, maxKeys)
}
