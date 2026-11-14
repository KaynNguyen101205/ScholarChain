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

/** The result of a read-only presence check: whether every piece of data a stage is responsible for
  * is readable and equal to what its inputs require, and every reason it is not.
  */
final case class PresenceResult(present: Boolean, reasons: Vector[String])

object PresenceResult {
  def of(reasons: Vector[String]): PresenceResult = PresenceResult(reasons.isEmpty, reasons)
}

/** A stage loader that declares its guard input and can check, read-only, that its data is present.
  *
  * `verifyPresent` (WO-7C-4) must only read, through the stage's original inputs and ports. The
  * internal dispatch calls it for every stage, VERIFIED ones included, before LOADING -> VALIDATING
  * and before VALIDATING -> PUBLISHED, and `execute` calls it for the VERIFIED stages of a resumed
  * run before any new data write. It proves content, not physical incarnation: a recreated index or
  * graph with identical contents is indistinguishable through these ports.
  */
trait PlannedStageLoader extends StageLoader {
  def guardInput: GuardInput
  def verifyPresent(): PresenceResult
}

/** One graph load target: a caller-supplied `LoadResource.GraphTarget` ID bound to the bulk-loader
  * and graph-read ports of that target. The coordinator and every [[GraphStage]] must hold the SAME
  * instance, so the ID that is locked names exactly the graph the guard reads and the loader
  * writes. Mapping the ID to one physical graph is the composing caller's obligation.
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

  /** Reads every planned node and relationship by ID through the graph-read port and requires it to
    * equal its load row (label or type, endpoints and properties).
    */
  def verifyPresent(): PresenceResult =
    LoadFileBuilder.build(input) match {
      case Left(problems) => PresenceResult.of(problems.map("graph input: " + _))
      case Right(files)   =>
        val parsed = files.map(f => LoadFileParser.parse(f.fileName, f.content))
        val errors = parsed.collect { case Left(e) => e }.flatten
        if (errors.nonEmpty) PresenceResult.of(errors)
        else
          PresenceResult.of(parsed.collect { case Right(p) => p }.flatMap {
            case ParsedFile.NodeFile(_, _, rows) =>
              rows.flatMap { r =>
                retrier.run(_ => ports.graph.node(r.id)).result match {
                  case Left(f)        => Vector("read node " + r.id + " failed: " + f)
                  case Right(None)    => Vector("node " + r.id + " is missing")
                  case Right(Some(n)) =>
                    if (n.label == r.label && n.properties == r.properties) Vector.empty
                    else Vector("node " + r.id + " differs from its load row")
                }
              }
            case ParsedFile.RelationshipFile(_, _, rows) =>
              rows.flatMap { r =>
                retrier.run(_ => ports.graph.relationship(r.id)).result match {
                  case Left(f)        => Vector("read relationship " + r.id + " failed: " + f)
                  case Right(None)    => Vector("relationship " + r.id + " is missing")
                  case Right(Some(s)) =>
                    val same = s.relType == r.relType && s.start == r.start && s.end == r.end &&
                      s.properties == r.properties
                    if (same) Vector.empty
                    else Vector("relationship " + r.id + " differs from its load row")
                }
              }
          })
    }
}

/** The production S3_VECTORS stage. It declares the release, the bucket, every bound physical index
  * with its documents, and per index the binding it expects (generation and model fingerprint). It
  * loads exactly those parts into `bucket` through the consume-only loader (no binding write, no
  * index creation), then reads every vector back (at most 100 keys per call) and checks its content
  * hash and its text.
  */
final class VectorStage(
    val vectors: VectorStorePort,
    val objects: ObjectStorePort,
    val zones: ZoneMap,
    val bucket: String,
    retrier: Retrier,
    val releaseId: String,
    val parts: Vector[VectorPlanPart],
    val declarations: Map[String, BindingDeclaration]
) extends PlannedStageLoader {

  val store: StoreKind = StoreKind.S3Vectors

  def guardInput: GuardInput = GuardInput.Vectors(bucket, parts)

  /** The binding the release expects for one declared part. Call only for a declared index. */
  def expected(part: VectorPlanPart): IndexBindingV2 =
    IndexBinding.expected(part.spec, bucket, releaseId, declarations(part.spec.indexName))

  private def loader = new VectorLoader(vectors, objects, zones, bucket, retrier)

  def loadAndVerify(): StageResult = {
    val l = loader
    val reports = parts.map(p => l.load(p.spec, p.documents, Some(expected(p))))
    val counts = reports.map(_.counts).foldLeft(WriteCounts.zero)(_ + _)
    val writeProblems = reports.flatMap(r =>
      (Vector(r.binding, r.index) ++ r.vectors).collect {
        case i if !i.outcome.succeeded => r.indexName + " " + i.key + ": " + i.outcome
      }
    )
    val readBack =
      if (writeProblems.nonEmpty) Vector.empty else parts.flatMap(p => readBackProblems(l, p))
    StageResult(writeProblems.isEmpty && readBack.isEmpty, counts, writeProblems ++ readBack)
  }

  /** Per part: `getIndex` (the index exists with the planned definition), the binding v2 object
    * (present, canonical and equal to the expected binding, so its digest is the expected one),
    * then every planned key, its content hash and its text.
    */
  def verifyPresent(): PresenceResult = {
    val l = loader
    PresenceResult.of(parts.flatMap { p =>
      val index = l.checkIndex(p.spec)
      val binding = l.checkBinding(p.spec, Some(expected(p)))
      val targetProblems = Vector(index, binding).collect {
        case i if !i.outcome.succeeded => i.key + ": " + i.outcome
      }
      if (targetProblems.nonEmpty) targetProblems else readBackProblems(l, p)
    })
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

  /** The stages, declarations, entry, release or token are invalid. No store call was made. */
  case Rejected(reasons: Vector[String])

  /** The ledger entry could not be created, read or decoded, or conflicts with another identity. */
  case LedgerUnavailable(reason: String)

  /** The target set or a target binding is absent, invalid, unverifiable or differs from the
    * recorded one. A refusal, not a read failure.
    */
  case TargetsRefused(reason: String)

  /** A read of the target set or of a target binding returned `Left` (WO-7C-4). Never treated as
    * absence; no lock and no data write follow.
    */
  case TargetReadFailed(reason: String)

  /** The full target set is not confirmed held by this attempt. No guard read, no data write. */
  case LocksNotAcquired(reason: String)

  /** The whole-plan guard did not pass. Locks are kept; the ledger state is unchanged. */
  case GuardStopped

  /** A resumed run's VERIFIED stage data is not present (WO-7C-4). Locks are kept; the ledger state
    * is unchanged; no data write happened.
    */
  case NotPresent(reasons: Vector[String])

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

/** One pinned target binding of `run-targets-v2`: the physical index, the binding object's relative
  * key, the SHA-256 of its bytes (the authoritative pin) and the entity tag observed when it was
  * pinned (diagnostic only; never compared).
  */
final case class BindingPin(
    bucket: String,
    indexName: String,
    bindingKey: String,
    sha256: String,
    etag: String
) {
  def identity: (String, String, String, String) = (bucket, indexName, bindingKey, sha256)
}

/** A decoded target-set item: `run-targets-v1` (lock resources only) or `run-targets-v2`
  * (resources, release and binding pins).
  */
final case class RecordedTargets(
    recordType: String,
    resources: Vector[LoadResource],
    releaseId: Option[String],
    pins: Vector[BindingPin]
)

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
    outcome: GuardedRunOutcome,
    pins: Vector[BindingPin] = Vector.empty,
    presence: Vector[(StoreKind, PresenceResult)] = Vector.empty
) {
  def published: Boolean = outcome == GuardedRunOutcome.Published
}

/** The production whole-run entry point (WO-7C-3, WO-7C-4): fresh loads and resumes use
  * [[execute]].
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

  private def baseAttributes(runId: RunId, recordType: String): Seq[(String, AttrValue)] = {
    val key = targetsKey(runId)
    Seq(
      KeySchema.PartitionKey -> AttrValue.S(key.pk),
      KeySchema.SortKey -> AttrValue.S(key.sk),
      CommonAttributes.RecordType -> AttrValue.S(recordType),
      "runId" -> AttrValue.S(runId.value)
    )
  }

  /** The legacy `run-targets-v1` item: the sorted lock partition keys of every resource. New runs
    * write `run-targets-v2` ([[targetsItemV2]]); v1 is still read for terminal cleanup.
    */
  def targetsItem(runId: RunId, resources: Vector[LoadResource]): Item = {
    val pks = sortedKeys(resources)
    Item.of(
      (baseAttributes(runId, TargetsRecordType) ++ Seq(
        "resources" -> AttrValue.L(pks.map(AttrValue.S(_))),
        CommonAttributes.ContentHash -> AttrValue.S(targetsHash(runId, pks))
      ))*
    )
  }

  /** The `run-targets-v2` item (WO-7C-4): the sorted lock partition keys, the release, and one pin
    * per vector target. The content hash covers the run, release, resources and each pin's physical
    * index, binding key and SHA-256; it excludes the etags, which are diagnostic only.
    */
  def targetsItemV2(
      runId: RunId,
      releaseId: String,
      resources: Vector[LoadResource],
      pins: Vector[BindingPin]
  ): Item = {
    val pks = sortedKeys(resources)
    val sortedPins = pins.sortBy(p => (p.bucket, p.indexName))
    Item.of(
      (baseAttributes(runId, TargetsRecordTypeV2) ++ Seq(
        "releaseId" -> AttrValue.S(releaseId),
        "resources" -> AttrValue.L(pks.map(AttrValue.S(_))),
        "bindings" -> AttrValue.L(sortedPins.map { p =>
          AttrValue.M(
            Map(
              "bucket" -> AttrValue.S(p.bucket),
              "indexName" -> AttrValue.S(p.indexName),
              "bindingKey" -> AttrValue.S(p.bindingKey),
              "bindingSha256" -> AttrValue.S(p.sha256),
              "etag" -> AttrValue.S(p.etag)
            )
          )
        }),
        CommonAttributes.ContentHash -> AttrValue.S(
          targetsHashV2(runId, releaseId, pks, sortedPins)
        )
      ))*
    )
  }

  /** The recorded lock resources of a run (v1 or v2), checked against key, record type, run and
    * hash. Left for a read failure or an invalid item.
    */
  def readTargets(runId: RunId): Either[String, Option[Vector[LoadResource]]] =
    readTargetRecord(runId).map(_.map(_.resources))

  /** The decoded target-set item of a run (v1 or v2). */
  def readTargetRecord(runId: RunId): Either[String, Option[RecordedTargets]] =
    readRecordWith(tablePort, runId).left.map(_.message)

  private enum TargetsError(val message: String) {
    case ReadFailed(m: String) extends TargetsError(m)
    case Invalid(m: String) extends TargetsError(m)
  }

  private def readRecordWith(
      port: ConditionalTablePort,
      runId: RunId
  ): Either[TargetsError, Option[RecordedTargets]] = {
    val key = targetsKey(runId)
    retrier.run(_ => port.getItem(tables(LogicalTable.RunLedger), key)).result match {
      case Left(f) =>
        Left(TargetsError.ReadFailed("target set of " + runId.value + " unreadable: " + f))
      case Right(None)       => Right(None)
      case Right(Some(item)) =>
        decodeTargets(item, runId).map(Some(_)).left.map(TargetsError.Invalid(_))
    }
  }

  private def strings(item: Item, name: String): Either[String, Vector[String]] =
    item.get(name) match {
      case Some(AttrValue.L(vs)) =>
        vs.foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) {
          case (acc, AttrValue.S(s)) => acc.map(_ :+ s)
          case (_, other)            => Left("target set " + name + " holds a non-string " + other)
        }
      case other => Left("target set has no " + name + " list (got " + other + ")")
    }

  private def decodeTargets(item: Item, runId: RunId): Either[String, RecordedTargets] = {
    val key = targetsKey(runId)
    def pin(v: AttrValue): Either[String, BindingPin] = v match {
      case AttrValue.M(m)
          if m.keySet == Set("bucket", "indexName", "bindingKey", "bindingSha256", "etag") =>
        def s(n: String) = m(n) match {
          case AttrValue.S(x) => Right(x)
          case other          => Left("binding pin " + n + " is not a string: " + other)
        }
        for {
          b <- s("bucket")
          i <- s("indexName")
          k <- s("bindingKey")
          h <- s("bindingSha256")
          e <- s("etag")
          _ <- Either.cond(ContentHash.isValid(h), (), "binding pin digest is not a sha256 hash")
          _ <- Either.cond(
            k == IndexBinding.relativeKey(b, i),
            (),
            "binding pin key " + k + " is not its index's"
          )
        } yield BindingPin(b, i, k, h, e)
      case other =>
        Left("a binding pin must be {bucket, indexName, bindingKey, bindingSha256, etag}")
    }
    for {
      recordType <- item
        .string(CommonAttributes.RecordType)
        .filter(t => t == TargetsRecordType || t == TargetsRecordTypeV2)
        .toRight(
          "target set record type is not " + TargetsRecordType + " or " + TargetsRecordTypeV2
        )
      _ <- Either.cond(item.key.contains(key), (), "target set key is not " + key)
      _ <- Either.cond(
        item.string("runId").contains(runId.value),
        (),
        "target set names another run"
      )
      list <- strings(item, "resources")
      resources <- list.foldLeft[Either[String, Vector[LoadResource]]](Right(Vector.empty)) {
        (acc, pk) =>
          acc.flatMap(v =>
            LoadLockKeys.resourceOf(pk).toRight("target set holds an invalid key " + pk).map(v :+ _)
          )
      }
      _ <- Either.cond(
        list == sortedKeys(resources),
        (),
        "target set resources are not in key order"
      )
      recorded <-
        if (recordType == TargetsRecordType)
          Either.cond(
            item.string(CommonAttributes.ContentHash).contains(targetsHash(runId, list)),
            RecordedTargets(recordType, resources, None, Vector.empty),
            "target set content hash does not match its resources"
          )
        else
          for {
            release <- item.string("releaseId").toRight("run-targets-v2 has no releaseId")
            pins <- item.get("bindings") match {
              case Some(AttrValue.L(vs)) =>
                vs.foldLeft[Either[String, Vector[BindingPin]]](Right(Vector.empty))((acc, v) =>
                  acc.flatMap(ps => pin(v).map(ps :+ _))
                )
              case other => Left("run-targets-v2 has no bindings list (got " + other + ")")
            }
            _ <- Either.cond(
              pins == pins.sortBy(p => (p.bucket, p.indexName)),
              (),
              "run-targets-v2 binding pins are not in order"
            )
            _ <- Either.cond(
              item
                .string(CommonAttributes.ContentHash)
                .contains(targetsHashV2(runId, release, list, pins)),
              (),
              "target set content hash does not match its resources, release and pins"
            )
          } yield RecordedTargets(recordType, resources, Some(release), pins)
    } yield recorded
  }

  // ---- declarations ------------------------------------------------------------------------------

  private final case class Declared(
      graph: Option[GraphStage],
      vectors: Option[VectorStage],
      resources: Vector[LoadResource]
  ) {
    def plan(runId: RunId): PreWritePlan =
      PreWritePlan(runId, graph.map(_.input), vectors.map(_.parts).getOrElse(Vector.empty))

    /** The expected binding of every declared vector part, by index name. */
    def expectedBindings: Vector[IndexBindingV2] =
      vectors.toVector.flatMap(v => v.parts.map(v.expected))
  }

  private def validate(
      entry: RunLedgerEntry,
      stages: Vector[PlannedStageLoader],
      token: String,
      releaseId: String
  ): Either[Vector[String], Declared] = {
    val problems = Vector.newBuilder[String]
    AttemptToken.problem(token).foreach(problems += _)
    IndexBinding.nameProblem("releaseId", releaseId).foreach(problems += _)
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
              if (v.releaseId != releaseId)
                problems += label + "declares release " + v.releaseId + ", not the run's " + releaseId
              if (v.parts.isEmpty) problems += label + "declares no vector index"
              val names = v.parts.map(_.spec.indexName)
              names
                .groupBy(identity)
                .collect { case (n, xs) if xs.size > 1 => n }
                .toVector
                .sorted
                .foreach(n => problems += label + "two parts bind index " + n)
              names.distinct
                .filterNot(v.declarations.contains)
                .foreach(n => problems += label + "no binding declaration for index " + n)
              v.declarations.keys.toVector.sorted
                .filterNot(names.contains)
                .foreach(n => problems += label + "binding declaration for unplanned index " + n)
              v.parts
                .filter(p => v.declarations.contains(p.spec.indexName))
                .foreach { p =>
                  IndexBinding
                    .problems(v.expected(p))
                    .foreach(m => problems += label + p.spec.indexName + " expected binding: " + m)
                }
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

  /** Validates the stages, then drives the run by its ledger state. See STORAGE.md, "Guarded run"
    * and "Provisioned release targets".
    *
    * `releaseId` is the caller-supplied release this run loads (WO-7C-4, E4). It need not equal the
    * ledger run ID; it is pinned durably in `run-targets-v2`, and every vector target's binding
    * must name it.
    */
  def execute(
      entry: RunLedgerEntry,
      stages: Vector[PlannedStageLoader],
      attemptToken: String,
      releaseId: String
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
    var pins = Vector.empty[BindingPin]
    var acquired: Option[AcquireResult] = None
    var guardOutcome: Option[PreWriteOutcome] = None
    var dispatch: Option[CrossStoreReport] = None
    var pointer: Option[ItemResult] = None
    var release: Option[ReleaseResult] = None
    val presence = Vector.newBuilder[(StoreKind, PresenceResult)]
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
        outcome,
        pins,
        presence.result() ++ dispatch.toVector.flatMap(_.presence)
      )

    def counting(stage: PlannedStageLoader): PlannedStageLoader =
      new PlannedStageLoader {
        val store: StoreKind = stage.store
        def guardInput: GuardInput = stage.guardInput
        def verifyPresent(): PresenceResult = stage.verifyPresent()
        def loadAndVerify(): StageResult = {
          dispatches += 1
          stage.loadAndVerify()
        }
      }

    def sameSet(a: Vector[LoadResource], b: Vector[LoadResource]): Boolean =
      sortedKeys(a) == sortedKeys(b)

    def releaseRecorded(): Unit =
      readRecordWith(counted, runId) match {
        case Left(e)         => notes += "residual locks not released: " + e.message
        case Right(None)     => notes += "no recorded target set: no residual lock to release"
        case Right(Some(rt)) =>
          recorded = rt.resources
          pins = rt.pins
          release = Some(locks.release(runId, rt.resources))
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

    def dispatchAndRelease(): GuardedRunOutcome = {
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

    /** PLANNED only: read every target binding, check it against the expected binding, and pin the
      * SHA-256 of its actual bytes (with the etag as a diagnostic). Reads only.
      */
    def pinBindings(declared: Declared): Either[GuardedRunOutcome, Vector[BindingPin]] =
      declared.expectedBindings.foldLeft[Either[GuardedRunOutcome, Vector[BindingPin]]](
        Right(Vector.empty)
      ) { (acc, expected) =>
        acc.flatMap { done =>
          val ref = IndexBinding.ref(zones, expected.bucket, expected.indexName)
          val subject = "binding of " + expected.bucket + "/" + expected.indexName
          retrier.run(_ => objects.get(ref)).result match {
            case Left(f)     => Left(GuardedRunOutcome.TargetReadFailed(subject + ": " + f))
            case Right(None) =>
              Left(
                GuardedRunOutcome.TargetsRefused(
                  subject + " is missing at " + ref + ": the target is not provisioned"
                )
              )
            case Right(Some(o)) =>
              IndexBinding.parse(o.content) match {
                case Left(ps) =>
                  Left(
                    GuardedRunOutcome.TargetsRefused(subject + " is invalid: " + ps.mkString("; "))
                  )
                case Right(b) =>
                  val diffs = IndexBinding.differences(b, expected)
                  if (diffs.nonEmpty)
                    Left(
                      GuardedRunOutcome.TargetsRefused(
                        subject + " differs: " + diffs.mkString("; ")
                      )
                    )
                  else
                    Right(
                      done :+ BindingPin(
                        expected.bucket,
                        expected.indexName,
                        IndexBinding.relativeKey(expected.bucket, expected.indexName),
                        o.content.checksum,
                        o.etag
                      )
                    )
              }
          }
        }
      }

    /** The declared pins a resume must find recorded: same physical indexes, keys and digests. */
    def declaredPinIdentities(declared: Declared): Vector[(String, String, String, String)] =
      declared.expectedBindings
        .map(b =>
          (b.bucket, b.indexName, IndexBinding.relativeKey(b.bucket, b.indexName), b.bytes.checksum)
        )
        .sortBy(t => (t._1, t._2))

    /** A nonterminal run's recorded target set must be v2 and equal, except etags, to the declared
      * resources, release and binding digests. The caller's targets are never adopted.
      */
    def checkRecorded(
        declared: Declared,
        state: RunState
    ): Either[GuardedRunOutcome, RecordedTargets] =
      readRecordWith(counted, runId) match {
        case Left(TargetsError.ReadFailed(m)) => Left(GuardedRunOutcome.TargetReadFailed(m))
        case Left(TargetsError.Invalid(m))    =>
          Left(GuardedRunOutcome.TargetsRefused("existing " + state.wire + " run: " + m))
        case Right(None) =>
          Left(
            GuardedRunOutcome.TargetsRefused(
              "existing " + state.wire + " run has no recorded target set; it predates guarded " +
                "runs or was loaded outside execute, so its original targets cannot be verified"
            )
          )
        case Right(Some(rt)) =>
          recorded = rt.resources
          pins = rt.pins
          val problems = Vector(
            Option.when(rt.recordType != TargetsRecordTypeV2)(
              "existing " + state.wire + " run records " + rt.recordType + ", which has no binding " +
                "pins; a guarded resume is refused"
            ),
            Option.when(!sameSet(rt.resources, declared.resources))(
              "declared targets " + sortedKeys(declared.resources).mkString(", ") +
                " differ from the recorded " + sortedKeys(rt.resources).mkString(", ")
            ),
            Option.when(rt.recordType == TargetsRecordTypeV2 && !rt.releaseId.contains(releaseId))(
              "release " + releaseId + " is not the recorded release " + rt.releaseId.getOrElse("")
            ),
            Option.when(
              rt.recordType == TargetsRecordTypeV2 &&
                rt.pins.map(_.identity) != declaredPinIdentities(declared)
            )(
              "the declared binding digests differ from the recorded pins: a resume cannot " +
                "substitute a binding"
            )
          ).flatten
          if (problems.nonEmpty) Left(GuardedRunOutcome.TargetsRefused(problems.mkString("; ")))
          else Right(rt)
      }

    /** The read-only presence check of a resumed run's VERIFIED stages, before any new data write.
      */
    def verifiedStagesPresent(): Option[GuardedRunOutcome] =
      ledger.stages(runId) match {
        case Left(m)      => Some(GuardedRunOutcome.LedgerUnavailable("ledger stages: " + m))
        case Right(found) =>
          val verified = found.collect { case (s, StageState.Verified) => s }.toSet
          val checked = stages
            .filter(s => verified.contains(s.store))
            .map(s => s.store -> s.verifyPresent())
          presence ++= checked
          val missing = checked.collect {
            case (s, p) if !p.present => s.wire + ": " + p.reasons.mkString("; ")
          }
          Option.when(missing.nonEmpty)(GuardedRunOutcome.NotPresent(missing))
      }

    /** The recorded set is confirmed: acquire it in full, run the whole strict guard, check that
      * the VERIFIED stages' data is present, then dispatch.
      */
    def proceedWith(declared: Declared, state: RunState): GuardedRunReport = {
      recorded = recorded.sorted(using LoadLockKeys.ordering)
      acquireAll(recorded) match {
        case Some(stopped) => finish(stopped)
        case None          =>
          val shaOf = pins.map(p => p.indexName -> p.sha256).toMap
          val provisioned = declared.expectedBindings
            .map(b => b.indexName -> ProvisionedTarget(b, shaOf.getOrElse(b.indexName, "")))
            .toMap
          val g = guard.checkProvisioned(declared.plan(runId), provisioned)
          guardOutcome = Some(g)
          if (!g.passed) {
            notes += "guard did not pass: locks kept, ledger state " + state.wire + " unchanged"
            finish(GuardedRunOutcome.GuardStopped)
          } else
            verifiedStagesPresent() match {
              case Some(stopped) =>
                notes += "VERIFIED stage data not present: locks kept, ledger state " +
                  state.wire + " unchanged"
                finish(stopped)
              case None => finish(dispatchAndRelease())
            }
      }
    }

    validate(entry, stages, attemptToken, releaseId) match {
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
                  // Existing recovery: every stage is VERIFIED, so nothing is dispatched. The
                  // recorded v2 set must match; ownership is confirmed by acquiring it (held on
                  // entry or adopted); the dispatch then checks presence before PUBLISHED.
                  checkRecorded(declared, view.state) match {
                    case Left(stopped) => finish(stopped)
                    case Right(_)      =>
                      recorded = recorded.sorted(using LoadLockKeys.ordering)
                      acquireAll(recorded).map(finish).getOrElse(finish(dispatchAndRelease()))
                  }
                case RunState.Planned =>
                  // Only a PLANNED run may initialize its target set: read and pin every target
                  // binding (reads only), then write run-targets-v2 create-only, before any lock.
                  // An existing item must match exactly (etags aside).
                  pinBindings(declared) match {
                    case Left(stopped) => finish(stopped)
                    case Right(found)  =>
                      pins = found
                      val t = targetWriter.createOnly(
                        targetsItemV2(runId, releaseId, declared.resources, found)
                      )
                      targets = Some(t)
                      t.outcome match {
                        case ItemOutcome.Rejected(r) =>
                          finish(
                            GuardedRunOutcome.TargetsRefused(
                              "the declared target set differs from the recorded one: " + r
                            )
                          )
                        case ItemOutcome.Failed(f) =>
                          finish(
                            GuardedRunOutcome.TargetsRefused("target set write unresolved: " + f)
                          )
                        case ItemOutcome.Created =>
                          recorded = declared.resources
                          proceedWith(declared, view.state)
                        case ItemOutcome.Unchanged =>
                          checkRecorded(declared, view.state) match {
                            case Left(stopped) => finish(stopped)
                            case Right(_)      => proceedWith(declared, view.state)
                          }
                      }
                  }
                case RunState.Loading | RunState.Failed =>
                  // An existing LOADING or FAILED run must already have a recorded v2 target set
                  // (execute writes it while the run is still PLANNED). Absent, unreadable, v1 or
                  // mismatched: refuse before any TARGETS write, lock call, guard, dispatch or
                  // pointer write. The caller's targets are never adopted for such a run.
                  checkRecorded(declared, view.state) match {
                    case Left(stopped) => finish(stopped)
                    case Right(_)      => proceedWith(declared, view.state)
                  }
              }
          }
    }
  }
}

object GuardedRunCoordinator {

  val TargetsSortKey = "TARGETS"
  val TargetsRecordType = "run-targets-v1"
  val TargetsRecordTypeV2 = "run-targets-v2"

  private def sortedKeys(resources: Vector[LoadResource]): Vector[String] =
    resources.map(LoadLockKeys.key(_).pk).distinct.sorted(using UnsignedUtf8.ordering)

  private def targetsHash(runId: RunId, pks: Vector[String]): String =
    ContentHash.ofWire(Enc.obj("runId" -> Enc.str(runId.value), "resources" -> Enc.strings(pks)))

  private def targetsHashV2(
      runId: RunId,
      releaseId: String,
      pks: Vector[String],
      pins: Vector[BindingPin]
  ): String =
    ContentHash.ofWire(
      Enc.obj(
        "runId" -> Enc.str(runId.value),
        "releaseId" -> Enc.str(releaseId),
        "resources" -> Enc.strings(pks),
        "bindings" -> WireValue.WArray(pins.map { p =>
          Enc.obj(
            "bucket" -> Enc.str(p.bucket),
            "indexName" -> Enc.str(p.indexName),
            "bindingKey" -> Enc.str(p.bindingKey),
            "bindingSha256" -> Enc.str(p.sha256)
          )
        })
      )
    )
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
