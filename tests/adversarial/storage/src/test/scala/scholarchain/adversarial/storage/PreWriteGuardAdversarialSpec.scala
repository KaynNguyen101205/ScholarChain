package scholarchain.adversarial.storage

import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.neptune.*
import scholarchain.storage.replay.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*

// Work order T3 (Phase 7C, WO-7C-2): independent adversarial tests of the pre-write collision guard.
//
// Expectations come from phase-7c record 016 section 1 (the human authorization: Graph behavior,
// Vector behavior - retain R8-1, Boundary, required tests T1-T5 and the instrumentation rules) and
// the guard contract of section 4. The module's own PreWriteGuardSpec was deliberately not read.
//
// Instrumentation: every port the guard or the per-store loaders can reach is wrapped by a
// test-local spy that appends to ONE shared call log at method ENTRY, before delegating, so a
// failed or rejected call is still recorded. Mutators: ObjectStorePort.putIfAbsent,
// NeptuneLoaderPort.startLoad, VectorStorePort.createIndex and putVectors,
// ConditionalTablePort.putItem and updateItem, BatchWritePort.batchPut. Reads are logged too.
// Fixtures are seeded through the RAW fakes before the guard runs, so the log starts empty.
// A local driver runs the guard and, only on Passed, appends a STEP marker and runs one recording
// write step (the real NeptuneGraphLoader and VectorLoader through the spies, plus one table put
// and one batch put). Production orchestration is NOT wired (record 016 section 3), so this driver
// is the only ordering evidence. Fake results are not evidence of any AWS service's behavior.
// Owner of any production defect these expose: storage-engineer.
class PreWriteGuardAdversarialSpec extends AnyFunSuite {

  // ---- call log and spies ------------------------------------------------------------------------

  private enum Kind {
    case Read, Write, Step
  }

  private final case class Call(
      kind: Kind,
      op: String,
      target: String,
      keys: Vector[String] = Vector.empty
  )

  private final class Log {
    val calls: ArrayBuffer[Call] = ArrayBuffer.empty
    def +=(c: Call): Unit = calls += c
    def all: Vector[Call] = calls.toVector
    def writes: Vector[Call] = all.filter(_.kind == Kind.Write)
    def positions(op: String, target: String): Vector[Int] =
      all.indices.filter(i => all(i).op == op && all(i).target == target).toVector
    def stepIndex: Int = all.indexWhere(_.kind == Kind.Step)
  }

  private val MutatorOps = Vector(
    "s3.putIfAbsent",
    "neptune.startLoad",
    "vectors.createIndex",
    "vectors.putVectors",
    "ddb.putItem",
    "ddb.updateItem",
    "ddb.batchPut"
  )

  private final class SpyObjects(inner: ObjectStorePort, log: Log) extends ObjectStorePort {
    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] = {
      log += Call(Kind.Write, "s3.putIfAbsent", ref.key)
      inner.putIfAbsent(ref, content)
    }
    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = {
      log += Call(Kind.Read, "s3.get", ref.key)
      inner.get(ref)
    }
    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] = {
      log += Call(Kind.Read, "s3.list", prefix)
      inner.list(bucket, prefix, maxKeys)
    }
  }

  private final class SpyLoader(inner: NeptuneLoaderPort, log: Log) extends NeptuneLoaderPort {
    def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] = {
      log += Call(Kind.Write, "neptune.startLoad", source.key)
      inner.startLoad(source, parameters)
    }
    def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] = {
      log += Call(Kind.Read, "neptune.jobStatus", jobId)
      inner.jobStatus(jobId)
    }
  }

  private final class SpyGraph(inner: GraphReadPort, log: Log) extends GraphReadPort {
    def node(id: String): Either[StoreFailure, Option[StoredNode]] = {
      log += Call(Kind.Read, "graph.node", id)
      inner.node(id)
    }
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] = {
      log += Call(Kind.Read, "graph.relationship", id)
      inner.relationship(id)
    }
  }

  private final class SpyVectors(inner: VectorStorePort, log: Log) extends VectorStorePort {
    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = {
      log += Call(Kind.Write, "vectors.createIndex", definition.indexName)
      inner.createIndex(bucket, definition)
    }
    def getIndex(
        bucket: String,
        indexName: String
    ): Either[StoreFailure, Option[IndexDefinition]] = {
      log += Call(Kind.Read, "vectors.getIndex", indexName)
      inner.getIndex(bucket, indexName)
    }
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] = {
      log += Call(Kind.Write, "vectors.putVectors", indexName, vectors.map(_.key))
      inner.putVectors(bucket, indexName, vectors)
    }
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] = {
      log += Call(Kind.Read, "vectors.getVectors", indexName, keys)
      inner.getVectors(bucket, indexName, keys)
    }
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] = {
      log += Call(Kind.Read, "vectors.queryVectors", indexName)
      inner.queryVectors(bucket, indexName, query, topK, filter)
    }
  }

  private final class SpyTables(inner: ConditionalTablePort, log: Log)
      extends ConditionalTablePort {
    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      log += Call(Kind.Read, "ddb.getItem", key.toString)
      inner.getItem(table, key)
    }
    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      log += Call(Kind.Write, "ddb.putItem", item.keyText)
      inner.putItem(table, item, condition)
    }
    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = {
      log += Call(Kind.Write, "ddb.updateItem", key.toString)
      inner.updateItem(table, key, set, condition)
    }
    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = {
      log += Call(Kind.Read, "ddb.query", partitionKey)
      inner.query(table, partitionKey, sortKeyPrefix, limit)
    }
  }

  private final class SpyBatch(inner: BatchWritePort, log: Log) extends BatchWritePort {
    def batchPut(table: String, items: Vector[Item]): Either[StoreFailure, BatchAck] = {
      log += Call(Kind.Write, "ddb.batchPut", table)
      inner.batchPut(table, items)
    }
  }

  // ---- scripted fixture layers (below the spies) -------------------------------------------------

  /** Stored elements that the in-memory loader cannot produce (foreign, missing, malformed or
    * unknown), layered over the fake graph, plus scripted read failures by element ID.
    */
  private final class SeededGraph(inner: GraphReadPort) extends GraphReadPort {
    val nodes: mutable.Map[String, StoredNode] = mutable.Map.empty
    val rels: mutable.Map[String, StoredRelationship] = mutable.Map.empty
    val failing: mutable.Map[String, FailureClass] = mutable.Map.empty
    def node(id: String): Either[StoreFailure, Option[StoredNode]] =
      failing.get(id) match {
        case Some(c) => Left(StoreFailure(c, "scripted graph read failure for " + id))
        case None    => nodes.get(id).fold(inner.node(id))(n => Right(Some(n)))
      }
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] =
      failing.get(id) match {
        case Some(c) => Left(StoreFailure(c, "scripted graph read failure for " + id))
        case None    => rels.get(id).fold(inner.relationship(id))(r => Right(Some(r)))
      }
  }

  /** Scripted vector-read faults: a getIndex failure per index, a getVectors failure on the n-th
    * (0-based) getVectors call of an index, and extra records returned on an index's first get.
    */
  private final class ScriptedVectors(inner: VectorStorePort) extends VectorStorePort {
    val getIndexFailures: mutable.Map[String, FailureClass] = mutable.Map.empty
    val getVectorsFailures: mutable.Map[(String, Int), FailureClass] = mutable.Map.empty
    val extraOnFirstGet: mutable.Map[String, Vector[VectorRecord]] = mutable.Map.empty
    private val getCalls = mutable.Map.empty[String, Int]

    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = inner.createIndex(bucket, definition)
    def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]] =
      getIndexFailures.get(indexName) match {
        case Some(c) => Left(StoreFailure(c, "scripted getIndex failure for " + indexName))
        case None    => inner.getIndex(bucket, indexName)
      }
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] = inner.putVectors(bucket, indexName, vectors)
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] = {
      val n = getCalls.getOrElse(indexName, 0)
      getCalls(indexName) = n + 1
      getVectorsFailures.get(indexName -> n) match {
        case Some(c) =>
          Left(StoreFailure(c, "scripted getVectors failure on call " + n + " of " + indexName))
        case None =>
          inner
            .getVectors(bucket, indexName, keys)
            .map(rs => if (n == 0) rs ++ extraOnFirstGet.getOrElse(indexName, Vector.empty) else rs)
      }
    }
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] =
      inner.queryVectors(bucket, indexName, query, topK, filter)
  }

  // ---- fixtures ----------------------------------------------------------------------------------

  private val VectorBucket = "adv-prewrite-vector-bucket"
  private val pin = EmbeddingPin("adv-prewrite-model-v1", "adv-prewrite-config-v1")
  private val otherModel = EmbeddingPin("adv-prewrite-model-v2", "adv-prewrite-config-v1")
  private val otherConfig = EmbeddingPin("adv-prewrite-model-v1", "adv-prewrite-config-v2")
  private val runA = runId("prewrite-load-a")
  private val runB = runId("prewrite-foreign-b")
  private val producer = runId("prewrite-producer")
  private val win = window(2020, 2022)

  private def spec(
      kind: VectorIndexKind,
      name: String,
      embedding: EmbeddingPin = pin
  ): VectorIndexSpec =
    VectorIndexSpec(
      kind,
      IndexDefinition(
        name,
        VectorLimits.DataType,
        8,
        DistanceMetric.Cosine,
        MetadataSchema.NonFilterableKeys
      ),
      embedding,
      IndexMode.Classic
    )

  private val topicSpec = spec(VectorIndexKind.TopicInstitutionSummary, "adv-topic-summary-v1")
  private val profileSpec = spec(VectorIndexKind.ResearcherProfile, "adv-researcher-profile-v1")
  private val abstractSpec = spec(VectorIndexKind.PaperAbstract, "adv-paper-abstract-v1")

  /** A non-zero vector of exactly representable float32 values. */
  private def vec(seed: Int): Vector[Double] =
    (0 until 8).toVector.map(i => ((seed * 31 + i * 7) % 13 - 6).toDouble / 8.0 + 0.0625)

  private def topicId(n: Int): String = f"adv-topic-$n%03d"
  private def topicKey(n: Int): String = "topic-institution-summary|" + topicId(n) + "|2020-2022|0"

  private def topicDoc(n: Int, run: RunId = runA, text: String = ""): VectorDocument = {
    val t = if (text.isEmpty) "adversarial topic summary " + n else text
    VectorDocument(
      VectorIndexKind.TopicInstitutionSummary,
      Vector(topicId(n)),
      win,
      0,
      chunk("prewrite-topic/" + n + "/" + t),
      t,
      SourceType.Dblp,
      Map("topicId" -> MetaValue.Str(topicId(n))),
      run,
      vec(n)
    )
  }

  private val TopicCount = 150
  private def topicDocs(run: RunId = runA): Vector[VectorDocument] =
    (0 until TopicCount).toVector.map(topicDoc(_, run))

  private def profileSubject(n: Int): ResearcherId = researcher("prewrite-profile-" + n)

  private def profileDoc(n: Int, run: RunId = runA): VectorDocument =
    VectorDocument(
      VectorIndexKind.ResearcherProfile,
      Vector(profileSubject(n).value),
      win,
      0,
      chunk("prewrite-profile/" + n),
      "adversarial profile " + n,
      SourceType.Dblp,
      Map("researcherId" -> MetaValue.Str(profileSubject(n).value)),
      run,
      vec(100 + n)
    )

  private def abstractDoc(n: Int, run: RunId = runA): VectorDocument =
    VectorDocument(
      VectorIndexKind.PaperAbstract,
      Vector(work(n).value),
      win,
      0,
      chunk("prewrite-abstract/" + n),
      "adversarial abstract " + n,
      SourceType.Dblp,
      Map("workId" -> MetaValue.Str(work(n).value)),
      run,
      vec(200 + n)
    )

  private def recordId(n: Int): String = "adv/prewrite/work-" + n
  private def workNodeId(n: Int): String = ok(StableIds.workId(SourceType.Dblp, recordId(n))).value
  private val snapshotNodeId: String = ok(
    StableIds.datasetSnapshotNodeId(SourceType.Dblp, Snapshot)
  )

  private def workRecord(n: Int): WorkRecord =
    ok(
      WorkRecord.create(
        ok(StableIds.workId(SourceType.Dblp, recordId(n))),
        SourceType.Dblp,
        recordId(n),
        "Prewrite Work " + n,
        "prewrite work " + n,
        Some(2020 + n % 3),
        None,
        None,
        None,
        None,
        Vector.empty,
        Vector.empty,
        None,
        ok(
          Provenance.create(
            "adv-prewrite-producer",
            Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, recordId(n)))),
            None,
            producer,
            Some(PolicyRevision),
            None,
            None,
            None
          )
        )
      )
    )

  /** Works only: nodes-DatasetSnapshot, nodes-Work and relationships-DERIVED_FROM. */
  private def graphInput(run: RunId, works: Vector[Int] = Vector(1, 2)): NeptuneLoadInput =
    NeptuneLoadInput(
      run,
      SourceType.Dblp,
      Snapshot,
      SchemaRevision,
      PolicyRevision,
      win,
      GraphLoadInput(Vector.empty, works.map(workRecord), Vector.empty, Vector.empty, Vector.empty),
      ok(SuppliedGraphCounts.create(0, works.size.toLong, 0, 0, 0, 0, Vector.empty)),
      Vector.empty
    )

  private def plannedNodes(input: NeptuneLoadInput): Vector[NodeRow] =
    ok(LoadFileBuilder.rows(input))._1
  private def plannedRels(input: NeptuneLoadInput): Vector[RelationshipRow] =
    ok(LoadFileBuilder.rows(input))._2

  private def nodeRow(n: Int): NodeRow =
    plannedNodes(graphInput(runA)).find(_.id == workNodeId(n)).get
  private def snapshotRow: NodeRow = plannedNodes(graphInput(runA)).find(_.id == snapshotNodeId).get

  /** The planned DERIVED_FROM row from work `n` to the snapshot. */
  private def relRow(n: Int): RelationshipRow =
    plannedRels(graphInput(runA)).find(_.start == workNodeId(n)).get

  private def asStored(r: NodeRow): StoredNode = StoredNode(r.id, r.label, r.properties)
  private def asStored(r: RelationshipRow): StoredRelationship =
    StoredRelationship(r.id, r.relType, r.start, r.end, r.properties)

  private def s(v: String): PropertyValue = PropertyValue.string(v)

  // ---- environment and driver --------------------------------------------------------------------

  private final case class Counters(
      objectPuts: Int,
      vectorPuts: Int,
      indexes: Vector[String],
      neptuneJobs: Int,
      tableWrites: Int,
      tableBatches: Int
  )

  private final class Env {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    val store = new InMemoryVectorStore(IndexMode.Classic)
    val tbl: InMemoryTables = tables()
    val graph = new SeededGraph(neptune)
    val vectors = new ScriptedVectors(store)

    val log = new Log
    private val sObjects = new SpyObjects(objects, log)
    private val sLoader = new SpyLoader(neptune, log)
    private val sGraph = new SpyGraph(graph, log)
    private val sVectors = new SpyVectors(vectors, log)
    private val sTables = new SpyTables(tbl, log)
    private val sBatch = new SpyBatch(tbl, log)

    var writeSteps = 0
    var before: Option[Counters] = None
    val neptuneReports: ArrayBuffer[NeptuneLoadReport] = ArrayBuffer.empty
    val vectorReports: ArrayBuffer[VectorLoadReport] = ArrayBuffer.empty

    def counters: Counters =
      Counters(
        objects.putCallCount,
        store.putCallCount,
        store.indexNames(VectorBucket),
        neptune.jobHistory.size,
        tbl.writeCallCount,
        tbl.batchCallCount
      )

    // Seeding uses the RAW fakes only, never the spies.
    def seedGraph(input: NeptuneLoadInput): Unit = {
      val r = new NeptuneGraphLoader(objects, zones, neptune, neptune, timing().retrier).load(input)
      assert(r.loaded, r.state)
    }

    /** WO-7C-4 (E2): the loader is consume-only, so seeding first reproduces, test-side and raw,
      * the state the pre-WO-7C-4 loader left behind: the index (if absent) and the legacy v1
      * binding that the standalone default guard mode reads, plus the binding v2 the consume-only
      * loader now requires. Then the real loader writes the texts and vectors.
      */
    def provisionLikeLegacy(spec: VectorIndexSpec): Unit = {
      provisionV2(spec)
      val legacy = rawVectorLoader.bindingRef(spec)
      if (objects.get(legacy).toOption.flatten.isEmpty)
        assert(objects.putIfAbsent(legacy, rawVectorLoader.bindingBytes(spec)).isRight)
    }

    /** Test-side provisioning (P12/P14 stand-in): index if absent, binding v2 if absent. */
    def provisionV2(spec: VectorIndexSpec): Unit = {
      val needIndex = store.getIndex(VectorBucket, spec.indexName) == Right(None)
      val needBinding =
        objects.get(IndexBinding.ref(zones, VectorBucket, spec.indexName)).toOption.flatten.isEmpty
      if (needIndex || needBinding)
        AdversarialProvisioning.provision(
          store,
          objects,
          zones,
          VectorBucket,
          spec,
          createIndex = needIndex,
          writeBinding = needBinding
        )
    }

    def seedVectors(spec: VectorIndexSpec, docs: Vector[VectorDocument]): Unit = {
      provisionLikeLegacy(spec)
      val r = rawVectorLoader.load(spec, docs)
      assert(r.vectors.forall(_.outcome.succeeded), r.vectors)
    }
    def seedIndex(d: IndexDefinition): Unit =
      assert(store.createIndex(VectorBucket, d) == Right(CreateIndexOutcome.Created))
    def seedRecords(name: String, records: Vector[VectorRecord]): Unit =
      assert(store.putVectors(VectorBucket, name, records) == Right(()))
    def rawVectorLoader: VectorLoader =
      new VectorLoader(store, objects, zones, VectorBucket, timing().retrier)
    def plannedRecord(spec: VectorIndexSpec, doc: VectorDocument): VectorRecord =
      ok(rawVectorLoader.record(spec, doc))

    /** The local driver: the guard first; only on Passed, one recording write step. */
    def drive(plan: PreWritePlan): PreWriteOutcome = {
      assert(log.calls.isEmpty, "seeding must not pass through the spies: " + log.all)
      before = Some(counters)
      val outcome = new PreWriteGuard(sGraph, sVectors, sObjects, zones, VectorBucket).check(plan)
      if (outcome.passed) {
        writeSteps += 1
        log += Call(Kind.Step, "write-step", plan.loadRun.value)
        writeStep(plan)
      }
      outcome
    }

    private def writeStep(plan: PreWritePlan): Unit = {
      val retrier = timing().retrier
      plan.graph.foreach { input =>
        neptuneReports += new NeptuneGraphLoader(sObjects, zones, sLoader, sGraph, retrier)
          .load(input)
      }
      plan.vectors.foreach { p =>
        // WO-7C-4: the consume-only loader never provisions; the local driver provisions the
        // planned index test-side on the RAW fakes (unobserved) as P12/P14 would, then loads.
        provisionV2(p.spec)
        vectorReports += new VectorLoader(sVectors, sObjects, zones, VectorBucket, retrier)
          .load(p.spec, p.documents)
      }
      val marker = Item.of(
        KeySchema.PartitionKey -> AttrValue.S("adv-prewrite-marker"),
        KeySchema.SortKey -> AttrValue.S(plan.loadRun.value)
      )
      val ledger = tableNames(LogicalTable.RunLedger)
      assert(
        sTables.putItem(ledger, marker, Condition.AttributeNotExists(KeySchema.PartitionKey)) ==
          Right(WriteAck.Applied)
      )
      assert(sBatch.batchPut(tableNames(LogicalTable.ArtifactRegistry), Vector(marker)).isRight)
    }
  }

  // ---- assertions --------------------------------------------------------------------------------

  /** Zero attempted writes on every observed mutator, no write step, and an unchanged fake state.
    */
  private def assertNoWrites(env: Env): Unit = {
    MutatorOps.foreach { op =>
      assert(env.log.all.count(_.op == op) == 0, op + " was attempted: " + env.log.writes)
    }
    assert(env.log.writes.isEmpty, env.log.writes)
    assert(env.writeSteps == 0)
    assert(env.log.stepIndex == -1)
    assert(env.before.contains(env.counters), "fake state changed")
  }

  private def refused(o: PreWriteOutcome): Vector[GuardFinding] = o match {
    case PreWriteOutcome.Refused(fs, _) => fs
    case other                          => fail("expected Refused, got " + other)
  }

  private def readFailed(o: PreWriteOutcome): (Vector[GuardFinding], Vector[GuardFinding]) =
    o match {
      case PreWriteOutcome.ReadFailed(f, r, _) => (f, r)
      case other                               => fail("expected ReadFailed, got " + other)
    }

  private def kinds(fs: Vector[GuardFinding]): Set[(FindingKind, String)] =
    fs.map(f => f.kind -> f.subject).toSet

  /** The calls the GUARD made: everything before the write-step marker (or all, without one). */
  private def guardCalls(env: Env): Vector[Call] =
    if (env.log.stepIndex >= 0) env.log.all.take(env.log.stepIndex) else env.log.all

  private def getVectorsOn(env: Env, index: String): Vector[Call] =
    guardCalls(env).filter(c => c.op == "vectors.getVectors" && c.target == index)

  /** R8-1 per index, on the call log: each part's getIndex comes in plan order, every getVectors of
    * that index comes after its getIndex and before the next part's getIndex, every batch holds at
    * most 100 keys, and the batches of a read index cover the planned keys exactly, in plan order.
    */
  private def assertR81Order(env: Env, plan: PreWritePlan, readIndexes: Set[String]): Unit = {
    val calls = env.log.all
    val guardEnd = if (env.log.stepIndex >= 0) env.log.stepIndex else calls.size
    val guardCalls = calls.take(guardEnd)
    val gi = plan.vectors.map { p =>
      val ps = guardCalls.indices.filter { i =>
        guardCalls(i).op == "vectors.getIndex" && guardCalls(i).target == p.spec.indexName
      }
      assert(ps.size == 1, "getIndex calls for " + p.spec.indexName + ": " + ps)
      ps.head
    }
    assert(gi == gi.sorted, "getIndex not in plan order: " + gi)
    plan.vectors.zipWithIndex.foreach { (p, k) =>
      val name = p.spec.indexName
      val next = if (k + 1 < gi.size) gi(k + 1) else guardEnd
      val gets = guardCalls.indices.filter { i =>
        guardCalls(i).op == "vectors.getVectors" && guardCalls(i).target == name
      }
      gets.foreach { i =>
        assert(i > gi(k) && i < next, "getVectors on " + name + " at " + i + " out of order")
        assert(guardCalls(i).keys.size <= VectorLimits.MaxGetVectors, guardCalls(i).keys.size)
        assert(guardCalls(i).keys.nonEmpty)
      }
      if (readIndexes.contains(name)) {
        val planned = p.documents.map(d => ok(VectorKeys.key(d)))
        assert(gets.flatMap(i => guardCalls(i).keys).toVector == planned, name)
      } else assert(gets.isEmpty, "getVectors on " + name + " must be skipped")
    }
  }

  // ---- traces ------------------------------------------------------------------------------------

  private def short(c: Call): String = c.kind match {
    case Kind.Step => "STEP write-step"
    case k         =>
      val p = if (k == Kind.Read) "R " else "W "
      c.op match {
        case "graph.node" | "graph.relationship" => p + c.op
        case "s3.get" | "s3.putIfAbsent" if c.target.contains("vector-index-bindings/index=") =>
          p + c.op + " binding " + c.target.split("index=")(1).takeWhile(_ != '/')
        case "s3.get" | "s3.putIfAbsent" | "s3.list" =>
          p + c.op + " " + c.target.split('/').take(3).mkString("/")
        case "vectors.getVectors" | "vectors.putVectors" =>
          p + c.op + " " + c.target + " [" + c.keys.size + " keys]"
        case "neptune.jobStatus" => p + c.op
        case _                   => p + c.op + " " + c.target
      }
  }

  /** The call log with runs of identical (shortened) calls collapsed to `label xN`. */
  private def trace(env: Env): String = {
    val runs = ArrayBuffer.empty[(String, Int)]
    env.log.all.map(short).foreach { l =>
      if (runs.nonEmpty && runs.last._1 == l) runs(runs.size - 1) = (l, runs.last._2 + 1)
      else runs += (l -> 1)
    }
    runs.map { case (l, n) => if (n == 1) l else l + " x" + n }.mkString("\n  ", "\n  ", "")
  }

  // ---- the shared mixed plan (T1, T2, T5) --------------------------------------------------------

  /** Graph (2 works) + an ABSENT researcher-profile index (3 docs) + an EXISTING topic index with
    * 150 planned keys (two getVectors batches: 100 then 50).
    */
  private def mixedPlan: PreWritePlan =
    PreWritePlan(
      runA,
      Some(graphInput(runA)),
      Vector(
        VectorPlanPart(profileSpec, Vector(profileDoc(1), profileDoc(2), profileDoc(3))),
        VectorPlanPart(topicSpec, topicDocs())
      )
    )

  /** A clean store: another run's graph that shares only the run-less DatasetSnapshot, and the
    * topic index created by the load run itself with its first 5 planned vectors stored
    * identically.
    */
  private def seedClean(env: Env): Unit = {
    env.seedGraph(graphInput(runB, Vector(9)))
    env.seedVectors(topicSpec, topicDocs().take(5))
    assert(env.store.getIndex(VectorBucket, profileSpec.indexName) == Right(None))
    assert(env.neptune.node(snapshotNodeId).toOption.flatten.isDefined)
  }

  // ================================================================================================
  // T1 - late collision
  // ================================================================================================

  test("T1 late collision: a later-batch topicId key of another run is refused with zero writes") {
    val env = new Env
    seedClean(env)
    // Key 120 sits in the SECOND getVectors batch (keys 100-149) and belongs to run B.
    env.seedVectors(topicSpec, Vector(topicDoc(120, runB)))
    val plan = mixedPlan
    val outcome = env.drive(plan)
    info("T1 trace:" + trace(env))

    val fs = refused(outcome)
    assert(fs.map(_.kind) == Vector(FindingKind.ForeignOwnership), fs)
    assert(fs.head.subject.contains(topicKey(120)), fs)
    assertNoWrites(env)

    // Every graph read and the first vector batch were made, and passed (no other finding).
    assert(env.log.all.count(_.op == "graph.node") == 3)
    assert(env.log.all.count(_.op == "graph.relationship") == 2)
    val gets = getVectorsOn(env, topicSpec.indexName)
    assert(gets.map(_.keys.size) == Vector(100, 50))
    assert(!gets.head.keys.contains(topicKey(120)) && gets(1).keys.contains(topicKey(120)))
    assertR81Order(env, plan, Set(topicSpec.indexName))
  }

  // ================================================================================================
  // T2 - late read failure
  // ================================================================================================

  test("T2 late read failure: a failed later getVectors batch is a read failure, zero writes") {
    FailureClass.values.toVector.foreach { c =>
      val env = new Env
      seedClean(env)
      env.vectors.getVectorsFailures((topicSpec.indexName, 1)) = c
      val plan = mixedPlan
      val outcome = env.drive(plan)
      if (c == FailureClass.Transient) info("T2 (vector batch) trace:" + trace(env))
      val (failures, refusals) = readFailed(outcome)
      assert(failures.map(_.kind) == Vector(FindingKind.ReadFailure), failures)
      assert(failures.head.subject.contains(topicSpec.indexName), failures)
      assert(refusals.isEmpty, refusals)
      assert(getVectorsOn(env, topicSpec.indexName).map(_.keys.size) == Vector(100, 50), c)
      assertNoWrites(env)
    }
  }

  test("T2 late read failure: a graph node read failure after earlier lookups succeeded") {
    val env = new Env
    seedClean(env)
    // Read order: DatasetSnapshot (exists, identical), work 1 (absent), then work 2 fails.
    env.graph.failing(workNodeId(2)) = FailureClass.Throttled
    val outcome = env.drive(mixedPlan)
    info("T2 (graph node) trace:" + trace(env))
    val (failures, refusals) = readFailed(outcome)
    assert(kinds(failures) == Set(FindingKind.ReadFailure -> ("node " + workNodeId(2))), failures)
    assert(refusals.isEmpty, refusals)
    val snap = env.log.positions("graph.node", snapshotNodeId)
    val failed = env.log.positions("graph.node", workNodeId(2))
    assert(snap.size == 1 && failed.size == 1 && snap.head < failed.head)
    assertNoWrites(env)
  }

  test("T2 late read failure: a graph relationship read failure after node lookups succeeded") {
    val env = new Env
    seedClean(env)
    env.graph.failing(relRow(2).id) = FailureClass.Transient
    val outcome = env.drive(mixedPlan)
    info("T2 (graph relationship) trace:" + trace(env))
    val (failures, refusals) = readFailed(outcome)
    assert(
      kinds(failures) == Set(FindingKind.ReadFailure -> ("relationship " + relRow(2).id)),
      failures
    )
    assert(refusals.isEmpty, refusals)
    val firstNode = env.log.all.indexWhere(_.op == "graph.node")
    assert(firstNode >= 0 && firstNode < env.log.positions("graph.relationship", relRow(2).id).head)
    assertNoWrites(env)
  }

  // ================================================================================================
  // T3 - graph rules
  // ================================================================================================

  private def graphOnly(run: RunId = runA): PreWritePlan =
    PreWritePlan(run, Some(graphInput(run)), Vector.empty)

  test("T3 foreign node ownership is refused") {
    val env = new Env
    val r = nodeRow(1)
    env.graph.nodes(r.id) =
      asStored(r).copy(properties = r.properties.updated("runId", s(runB.value)))
    val fs = refused(env.drive(graphOnly()))
    assert(kinds(fs) == Set(FindingKind.ForeignOwnership -> ("node " + r.id)), fs)
    assertNoWrites(env)
  }

  test("T3 foreign ownership from a real other-run load of the same graph is refused") {
    val env = new Env
    env.seedGraph(graphInput(runB))
    val fs = refused(env.drive(graphOnly()))
    val expected = Set(
      FindingKind.ForeignOwnership -> ("node " + workNodeId(1)),
      FindingKind.ForeignOwnership -> ("node " + workNodeId(2)),
      FindingKind.ForeignOwnership -> ("relationship " + relRow(1).id),
      FindingKind.ForeignOwnership -> ("relationship " + relRow(2).id)
    )
    // The shared, identical DatasetSnapshot is not a finding.
    assert(kinds(fs) == expected, fs)
    assertNoWrites(env)
  }

  test("T3 foreign relationship ownership is refused") {
    val env = new Env
    val r = relRow(2)
    env.graph.rels(r.id) =
      asStored(r).copy(properties = r.properties.updated("runId", s(runB.value)))
    val fs = refused(env.drive(graphOnly()))
    assert(kinds(fs) == Set(FindingKind.ForeignOwnership -> ("relationship " + r.id)), fs)
    assertNoWrites(env)
  }

  test("T3 missing ownership on a node and on a relationship is refused") {
    val env = new Env
    val n = nodeRow(1)
    val r = relRow(1)
    env.graph.nodes(n.id) = asStored(n).copy(properties = n.properties - "runId")
    env.graph.rels(r.id) = asStored(r).copy(properties = r.properties - "runId")
    val fs = refused(env.drive(graphOnly()))
    assert(
      kinds(fs) == Set(
        FindingKind.MissingOwnership -> ("node " + n.id),
        FindingKind.MissingOwnership -> ("relationship " + r.id)
      ),
      fs
    )
    assertNoWrites(env)
  }

  test("T3 malformed ownership (not a run ID, empty, non-string type) is refused") {
    val variants = Vector(
      s("not-a-run-id"),
      s(""),
      s(runA.value.toUpperCase),
      s(" " + runA.value),
      PropertyValue(PropertyType.IntType, "7"),
      PropertyValue(PropertyType.LongType, "7")
    )
    variants.foreach { v =>
      val env = new Env
      val n = nodeRow(2)
      val r = relRow(2)
      env.graph.nodes(n.id) = asStored(n).copy(properties = n.properties.updated("runId", v))
      env.graph.rels(r.id) = asStored(r).copy(properties = r.properties.updated("runId", v))
      val fs = refused(env.drive(graphOnly()))
      assert(
        kinds(fs) == Set(
          FindingKind.MalformedOwnership -> ("node " + n.id),
          FindingKind.MalformedOwnership -> ("relationship " + r.id)
        ),
        v.toString + ": " + fs
      )
      assertNoWrites(env)
    }
  }

  test("T3 same-run identical replay passes and releases the write step once") {
    val env = new Env
    env.seedGraph(graphInput(runA))
    val outcome = env.drive(graphOnly())
    assert(outcome.passed, outcome)
    assert(env.writeSteps == 1)
    assert(env.log.all.take(env.log.stepIndex).forall(_.kind == Kind.Read))
    assert(env.neptuneReports.forall(_.loaded))
  }

  test("T3 same-run replay with different content is refused (node, relationship, label)") {
    val cases: Vector[Env => Unit] = Vector(
      env => {
        val n = nodeRow(1)
        env.graph.nodes(n.id) =
          asStored(n).copy(properties = n.properties.updated("title", s("Changed title")))
      },
      env => {
        val n = nodeRow(1)
        env.graph.nodes(n.id) = asStored(n).copy(label = NodeClass.Researcher.wire)
      },
      env => {
        val n = nodeRow(1)
        env.graph.nodes(n.id) = asStored(n).copy(properties = n.properties + ("extra" -> s("x")))
      },
      env => {
        val r = relRow(1)
        env.graph.rels(r.id) = asStored(r).copy(end = workNodeId(2))
      },
      env => {
        val r = relRow(1)
        env.graph.rels(r.id) = asStored(r).copy(relType = EdgeClass.SupportedBy.wire)
      }
    )
    cases.zipWithIndex.foreach { (seed, i) =>
      val env = new Env
      seed(env)
      val fs = refused(env.drive(graphOnly()))
      assert(fs.map(_.kind) == Vector(FindingKind.SameRunContentDiffers), "case " + i + ": " + fs)
      assertNoWrites(env)
    }
  }

  test("T3 an identical shared DatasetSnapshot from another run passes") {
    val env = new Env
    env.seedGraph(graphInput(runB, Vector(9)))
    assert(
      env.neptune.node(snapshotNodeId).toOption.flatten.map(_.properties) ==
        Some(snapshotRow.properties)
    )
    val outcome = env.drive(graphOnly())
    assert(outcome.passed, outcome)
    assert(guardCalls(env).count(c => c.op == "graph.node" && c.target == snapshotNodeId) == 1)
    assert(env.writeSteps == 1)
  }

  test("T3 a DatasetSnapshot with changed label or properties is refused") {
    val r = snapshotRow
    val variants: Vector[StoredNode] = Vector(
      asStored(r).copy(properties = r.properties.updated("snapshot", s("adv-snapshot-v2"))),
      asStored(r).copy(properties = r.properties + ("note" -> s("extra"))),
      asStored(r).copy(properties = r.properties + ("runId" -> s(runA.value))),
      asStored(r).copy(properties = r.properties - "source"),
      asStored(r).copy(label = NodeClass.Work.wire)
    )
    variants.foreach { stored =>
      val env = new Env
      env.graph.nodes(r.id) = stored
      val fs = refused(env.drive(graphOnly()))
      assert(
        kinds(fs) == Set(FindingKind.RunLessContentDiffers -> ("node " + r.id)),
        stored.toString + ": " + fs
      )
      assertNoWrites(env)
    }
  }

  test("T3 an unknown stored classification is refused (node label and relationship type)") {
    val nodeLabels = Vector("Venue", "Topic", "Institution", "Person", "work")
    nodeLabels.foreach { label =>
      val env = new Env
      val n = nodeRow(1)
      env.graph.nodes(n.id) = asStored(n).copy(label = label)
      val fs = refused(env.drive(graphOnly()))
      assert(kinds(fs) == Set(FindingKind.UnknownClassification -> ("node " + n.id)), label + fs)
      assertNoWrites(env)
    }
    Vector("HAS_TOPIC", "PUBLISHED_IN", "AFFILIATED_WITH", "derived_from").foreach { t =>
      val env = new Env
      val r = relRow(1)
      env.graph.rels(r.id) = asStored(r).copy(relType = t)
      val fs = refused(env.drive(graphOnly()))
      assert(
        kinds(fs) == Set(FindingKind.UnknownClassification -> ("relationship " + r.id)),
        t + fs
      )
      assertNoWrites(env)
    }
  }

  test("T3 an unknown planned classification is refused by the public guard rules") {
    // NeptuneLoadInput cannot build a pending class, so the planned side is checked through the
    // guard's public rule functions.
    val n = nodeRow(1)
    val venue = n.copy(label = "Venue")
    assert(
      PreWriteGuard.checkNode(runA, venue, asStored(n)).map(_.kind) ==
        Vector(FindingKind.UnknownClassification)
    )
    assert(PreWriteGuard.plannedRowProblems(runA, Vector(venue), Vector.empty).nonEmpty)
    val r = relRow(1)
    val hasTopic = r.copy(relType = "HAS_TOPIC")
    assert(
      PreWriteGuard.checkRelationship(runA, hasTopic, asStored(r)).map(_.kind) ==
        Vector(FindingKind.UnknownClassification)
    )
    assert(PreWriteGuard.plannedRowProblems(runA, Vector.empty, Vector(hasTopic)).nonEmpty)
    // Run-less rows must not carry runId; run-owned rows must carry the load run.
    val snapWithRun =
      snapshotRow.copy(properties = snapshotRow.properties + ("runId" -> s(runA.value)))
    assert(PreWriteGuard.plannedRowProblems(runA, Vector(snapWithRun), Vector.empty).nonEmpty)
    assert(PreWriteGuard.plannedRowProblems(runB, Vector(n), Vector(r)).size == 2)
    assert(PreWriteGuard.plannedRowProblems(runA, Vector(n, snapshotRow), Vector(r)).isEmpty)
  }

  test("T3 a collision after an earlier absent ID is still refused") {
    val env = new Env
    // Work 1 and the snapshot are absent; work 2 (read later) is foreign; then an absent
    // relationship is followed by a foreign one. Rows load in ID order within a file, so the
    // relationship read second is the one with the greater ID.
    val n = nodeRow(2)
    val relsInReadOrder = Vector(relRow(1), relRow(2)).sortBy(_.id)(UnsignedUtf8.ordering)
    val absentRel = relsInReadOrder.head
    val r = relsInReadOrder.last
    env.graph.nodes(n.id) =
      asStored(n).copy(properties = n.properties.updated("runId", s(runB.value)))
    env.graph.rels(r.id) =
      asStored(r).copy(properties = r.properties.updated("runId", s(runB.value)))
    val fs = refused(env.drive(graphOnly()))
    assert(
      kinds(fs) == Set(
        FindingKind.ForeignOwnership -> ("node " + n.id),
        FindingKind.ForeignOwnership -> ("relationship " + r.id)
      ),
      fs
    )
    assert(
      env.log.positions("graph.node", workNodeId(1)).head < env.log
        .positions("graph.node", n.id)
        .head
    )
    assert(
      env.log.positions("graph.relationship", absentRel.id).head <
        env.log.positions("graph.relationship", r.id).head
    )
    // Every planned ID was read exactly once.
    val input = graphInput(runA)
    assert(
      env.log.all.filter(_.op == "graph.node").map(_.target).sorted ==
        plannedNodes(input).map(_.id).sorted
    )
    assert(
      env.log.all.filter(_.op == "graph.relationship").map(_.target).sorted ==
        plannedRels(input).map(_.id).sorted
    )
    assertNoWrites(env)
  }

  // ================================================================================================
  // T4 - R8-1
  // ================================================================================================

  private def vectorPlan(parts: VectorPlanPart*): PreWritePlan =
    PreWritePlan(runA, None, parts.toVector)

  test("T4 an absent index skips its getVectors and the rest of the plan is still checked") {
    val env = new Env
    env.seedVectors(topicSpec, topicDocs().take(3))
    val plan = vectorPlan(
      VectorPlanPart(profileSpec, Vector(profileDoc(1))),
      VectorPlanPart(topicSpec, topicDocs())
    )
    val outcome = env.drive(plan)
    assert(outcome.passed, outcome)
    assertR81Order(env, plan, Set(topicSpec.indexName))
    assert(getVectorsOn(env, profileSpec.indexName).isEmpty)
  }

  test("T4 an absent FIRST index does not hide a collision in a LATER index") {
    val env = new Env
    env.seedVectors(topicSpec, Vector(topicDoc(3, runB)))
    val plan = vectorPlan(
      VectorPlanPart(profileSpec, Vector(profileDoc(1), profileDoc(2))),
      VectorPlanPart(abstractSpec, Vector(abstractDoc(1))),
      VectorPlanPart(topicSpec, topicDocs())
    )
    val fs = refused(env.drive(plan))
    assert(fs.map(_.kind) == Vector(FindingKind.ForeignOwnership), fs)
    assert(fs.head.subject.contains(topicKey(3)), fs)
    assertR81Order(env, plan, Set(topicSpec.indexName))
    assertNoWrites(env)
  }

  test("T4 a compatible existing index with identical same-run vectors passes") {
    val env = new Env
    env.seedVectors(topicSpec, topicDocs())
    val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs()))
    val outcome = env.drive(plan)
    assert(outcome.passed, outcome)
    assertR81Order(env, plan, Set(topicSpec.indexName))
    assert(env.writeSteps == 1)
  }

  test("T4 an incompatible definition is refused with no createIndex and no getVectors on it") {
    val variants = Vector(
      topicSpec.definition.copy(dimension = 16),
      topicSpec.definition.copy(distanceMetric = DistanceMetric.Euclidean),
      topicSpec.definition.copy(nonFilterableMetadataKeys =
        MetadataSchema.NonFilterableKeys.reverse
      )
    )
    variants.foreach { d =>
      val env = new Env
      env.seedIndex(d)
      // A later index holds a foreign key: the incompatible index must not stop the check.
      env.seedVectors(profileSpec, Vector(profileDoc(1, runB)))
      val plan = vectorPlan(
        VectorPlanPart(topicSpec, topicDocs()),
        VectorPlanPart(profileSpec, Vector(profileDoc(1)))
      )
      val fs = refused(env.drive(plan))
      assert(
        fs.map(_.kind).toSet ==
          Set(FindingKind.IndexDefinitionIncompatible, FindingKind.ForeignOwnership),
        d.toString + ": " + fs
      )
      assert(getVectorsOn(env, topicSpec.indexName).isEmpty)
      assert(env.log.all.count(_.op == "vectors.createIndex") == 0)
      assertR81Order(env, plan, Set(profileSpec.indexName))
      assertNoWrites(env)
    }
  }

  test("T4 model mismatch at the binding is refused (model and configuration revision)") {
    Vector(otherModel, otherConfig).foreach { other =>
      val env = new Env
      // Only the binding object of another model exists; the index itself is absent.
      val otherSpec = topicSpec.copy(embedding = other)
      val ref = env.rawVectorLoader.bindingRef(otherSpec)
      assert(env.objects.putIfAbsent(ref, env.rawVectorLoader.bindingBytes(otherSpec)).isRight)
      val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs().take(3)))
      val fs = refused(env.drive(plan))
      assert(fs.map(_.kind) == Vector(FindingKind.BindingConflict), other.toString + fs)
      assertNoWrites(env)
    }
  }

  test("T4 model mismatch from a real load of another model is refused at binding and record") {
    val env = new Env
    env.seedVectors(topicSpec.copy(embedding = otherModel), topicDocs().take(2))
    val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs().take(2)))
    val fs = refused(env.drive(plan))
    assert(fs.count(_.kind == FindingKind.BindingConflict) == 1, fs)
    assert(fs.count(_.kind == FindingKind.ModelRevisionMismatch) == 2, fs)
    assertNoWrites(env)
  }

  test("T4 record-level model mismatch is refused (model and configuration revision)") {
    Vector(
      "embeddingModel" -> "adv-prewrite-model-v2",
      "embeddingConfigRevision" -> "adv-prewrite-config-v2"
    ).foreach { (field, value) =>
      val env = new Env
      env.seedIndex(topicSpec.definition)
      val rec = env.plannedRecord(topicSpec, topicDoc(4))
      env.seedRecords(
        topicSpec.indexName,
        Vector(rec.copy(metadata = rec.metadata.updated(field, MetaValue.Str(value))))
      )
      val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs()))
      val fs = refused(env.drive(plan))
      assert(fs.map(_.kind) == Vector(FindingKind.ModelRevisionMismatch), field + fs)
      assert(fs.head.subject.contains(topicKey(4)))
      assertNoWrites(env)
    }
  }

  test("T4 every failure class on getIndex is a read failure, never absence") {
    FailureClass.values.toVector.foreach { c =>
      Vector(profileSpec.indexName, topicSpec.indexName).foreach { failing =>
        val env = new Env
        env.seedVectors(topicSpec, topicDocs().take(5))
        env.vectors.getIndexFailures(failing) = c
        val plan = vectorPlan(
          VectorPlanPart(profileSpec, Vector(profileDoc(1))),
          VectorPlanPart(topicSpec, topicDocs())
        )
        val (failures, refusals) = readFailed(env.drive(plan))
        assert(
          kinds(failures) == Set(FindingKind.ReadFailure -> ("index " + failing)),
          c.toString + " " + failing + ": " + failures
        )
        assert(refusals.isEmpty)
        assert(getVectorsOn(env, failing).isEmpty)
        assertNoWrites(env)
      }
    }
  }

  test("T4 every failure class on getVectors is a read failure, never absence") {
    FailureClass.values.toVector.foreach { c =>
      val env = new Env
      env.seedVectors(topicSpec, topicDocs().take(5))
      env.vectors.getVectorsFailures((topicSpec.indexName, 0)) = c
      val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs()))
      val (failures, refusals) = readFailed(env.drive(plan))
      assert(failures.map(_.kind) == Vector(FindingKind.ReadFailure), c.toString + failures)
      assert(refusals.isEmpty)
      assertR81Order(env, plan, Set(topicSpec.indexName))
      assertNoWrites(env)
    }
  }

  test("T4 every failure class on the binding read is a read failure, never absence") {
    FailureClass.values.toVector.foreach { c =>
      val env = new Env
      env.objects.faults.inject("s3.get", Fault.FailBefore(c))(_.contains("vector-index-bindings"))
      val plan = vectorPlan(VectorPlanPart(topicSpec, topicDocs().take(2)))
      val (failures, _) = readFailed(env.drive(plan))
      assert(failures.map(_.kind) == Vector(FindingKind.ReadFailure), c.toString + failures)
      assertNoWrites(env)
    }
  }

  test("T4 stored vector ownership that is missing or malformed is refused") {
    val variants: Vector[Map[String, MetaValue] => Map[String, MetaValue]] = Vector(
      m => m - "runId",
      m => m.updated("runId", MetaValue.Str("not-a-run-id")),
      m => m.updated("runId", MetaValue.num(7)),
      m => m.updated("runId", MetaValue.StrList(Vector(runA.value)))
    )
    val expected = Vector(
      FindingKind.MissingOwnership,
      FindingKind.MalformedOwnership,
      FindingKind.MalformedOwnership,
      FindingKind.MalformedOwnership
    )
    variants.zip(expected).foreach { (change, kind) =>
      val env = new Env
      env.seedIndex(topicSpec.definition)
      val rec = env.plannedRecord(topicSpec, topicDoc(110))
      env.seedRecords(topicSpec.indexName, Vector(rec.copy(metadata = change(rec.metadata))))
      val fs = refused(env.drive(vectorPlan(VectorPlanPart(topicSpec, topicDocs()))))
      assert(fs.map(_.kind) == Vector(kind), fs)
      assertNoWrites(env)
    }
  }

  test("T4 same run and model with different content under a planned key is refused") {
    val env = new Env
    env.seedVectors(topicSpec, Vector(topicDoc(7, text = "an earlier text of the same run")))
    val fs = refused(env.drive(vectorPlan(VectorPlanPart(topicSpec, topicDocs()))))
    assert(fs.map(_.kind) == Vector(FindingKind.VectorConflict), fs)
    assertNoWrites(env)
  }

  test("T4 a record the guard did not ask for is refused, not ignored") {
    val env = new Env
    env.seedIndex(topicSpec.definition)
    val stray = env.plannedRecord(topicSpec, topicDoc(140))
    env.vectors.extraOnFirstGet(topicSpec.indexName) = Vector(stray)
    val fs = refused(env.drive(vectorPlan(VectorPlanPart(topicSpec, topicDocs()))))
    assert(fs.map(_.kind) == Vector(FindingKind.UnexpectedRecord), fs)
    assertNoWrites(env)
  }

  test("T4 an invalid plan makes no read and no write") {
    val plans = Vector(
      "document of another run" -> vectorPlan(
        VectorPlanPart(topicSpec, topicDocs().updated(130, topicDoc(130, runB)))
      ),
      "graph of another run" -> PreWritePlan(runA, Some(graphInput(runB)), Vector.empty),
      "one index bound by two parts" -> vectorPlan(
        VectorPlanPart(topicSpec, topicDocs().take(2)),
        VectorPlanPart(topicSpec, topicDocs().drop(2).take(2))
      ),
      "duplicate key in one part" -> vectorPlan(
        VectorPlanPart(topicSpec, Vector(topicDoc(1), topicDoc(1)))
      ),
      "invalid spec" -> vectorPlan(
        VectorPlanPart(
          topicSpec.copy(definition = topicSpec.definition.copy(dimension = 0)),
          Vector(topicDoc(1))
        )
      )
    )
    plans.foreach { (label, plan) =>
      val env = new Env
      val outcome = env.drive(plan)
      assert(outcome.isInstanceOf[PreWriteOutcome.InvalidPlan], label + ": " + outcome)
      assert(env.log.all.isEmpty, label + ": " + env.log.all)
      assertNoWrites(env)
    }
  }

  // ================================================================================================
  // T5 - positive control
  // ================================================================================================

  test("T5 positive control: a clean mixed plan reaches the write step once, after the last read") {
    val env = new Env
    seedClean(env)
    val plan = mixedPlan
    val outcome = env.drive(plan)
    info("T5 trace:" + trace(env))
    assert(outcome.passed, outcome)
    assert(env.writeSteps == 1)
    assert(env.log.all.count(_.kind == Kind.Step) == 1)

    val step = env.log.stepIndex
    val guardCalls = env.log.all.take(step)
    // No mutator before the write step; every guard call is a read.
    assert(guardCalls.forall(_.kind == Kind.Read), guardCalls)
    assert(env.log.all.indexWhere(_.kind == Kind.Write) > step)

    // Every required read happened before the step, and the step follows the final one.
    val input = graphInput(runA)
    assert(
      guardCalls.filter(_.op == "graph.node").map(_.target).sorted ==
        plannedNodes(input).map(_.id).sorted
    )
    assert(
      guardCalls.filter(_.op == "graph.relationship").map(_.target).sorted ==
        plannedRels(input).map(_.id).sorted
    )
    assertR81Order(env, plan, Set(topicSpec.indexName))
    val last = guardCalls.last
    assert(last.op == "vectors.getVectors" && last.target == topicSpec.indexName, last)
    assert(last.keys == topicDocs().drop(100).map(d => ok(VectorKeys.key(d))))

    // The spies observe the writes the step makes, so the zero-write assertions are not vacuous.
    val after = env.log.all.drop(step + 1).map(_.op).toSet
    // WO-7C-4 (E7): the consume-only loader never calls createIndex, so the step must NOT show it.
    MutatorOps
      .filterNot(op => op == "ddb.updateItem" || op == "vectors.createIndex")
      .foreach(op => assert(after.contains(op), op))
    assert(!after.contains("vectors.createIndex"), "the write step created an index")
    assert(env.neptuneReports.size == 1 && env.neptuneReports.head.loaded)
    val byIndex = env.vectorReports.map(r => r.indexName -> r).toMap
    assert(byIndex(profileSpec.indexName).counts == WriteCounts(3, 0, 0, 0, 0))
    assert(byIndex(topicSpec.indexName).counts == WriteCounts(145, 5, 0, 0, 0))
  }
}
