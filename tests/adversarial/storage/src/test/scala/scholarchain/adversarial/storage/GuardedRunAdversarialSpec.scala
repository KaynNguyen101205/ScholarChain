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

// Work order T4 (Phase 7C, WO-7C-3): shared fixtures for the guarded-run adversarial suites.
//
// Every port the coordinator, the guard or a production stage can reach is wrapped by a test-local
// spy that appends to ONE shared call log at method ENTRY, before delegating, so a failed, rejected
// or crashing call is still recorded. Write calls are classified into three groups:
//   A  ledger/lock coordination: putItem and updateItem on the coordinator's table port (ledger run
//      and stage items, the TARGETS item, lock items);
//   B  stage data writes: every other object putIfAbsent (S3 staging, manifests, completion, Neptune
//      load files, vector text and binding), Neptune startLoad, vector createIndex and putVectors,
//      and putItem/updateItem on the DynamoDB stage's own table port;
//   C  per-run publication-pointer writes: putIfAbsent of reports runs/run=<id>/_PUBLISHED.json.
// Reads are logged as group r. Fixtures are seeded through the RAW fakes before observation. Fake
// results are LOCAL FIXTURE RESULTS, not evidence of any AWS service's behavior.
object GuardedRunFixtures {

  enum Group(val tag: String) {
    case Coordination extends Group("A")
    case StageData extends Group("B")
    case Pointer extends Group("C")

    /** WO-7C-4: provisioning mutations (binding object writes and createIndex). */
    case Provisioning extends Group("P")
    case Read extends Group("r")
    case Marker extends Group("=")
  }

  final case class Call(
      group: Group,
      op: String,
      target: String,
      keys: Vector[String] = Vector.empty
  ) {
    def isWrite: Boolean =
      group == Group.Coordination || group == Group.StageData || group == Group.Pointer ||
        group == Group.Provisioning
  }

  final case class Tally(coordination: Int, stageData: Int, pointer: Int, provisioning: Int = 0) {
    override def toString: String =
      "coordination=" + coordination + ", stageData=" + stageData + ", pointer=" + pointer +
        ", provisioning=" + provisioning
  }

  def tally(calls: Vector[Call]): Tally =
    Tally(
      calls.count(_.group == Group.Coordination),
      calls.count(_.group == Group.StageData),
      calls.count(_.group == Group.Pointer),
      calls.count(_.group == Group.Provisioning)
    )

  /** A binding object key (v1 or v2 location). */
  def isBindingKey(key: String): Boolean = key.contains("/vector-index-bindings/")

  final class CallLog {
    val calls: ArrayBuffer[Call] = ArrayBuffer.empty

    /** Runs at method entry for every logged call, before the call is delegated. */
    var onEntry: Call => Unit = _ => ()

    def +=(c: Call): Unit = {
      calls += c
      onEntry(c)
    }

    /** Appends a phase marker and returns the index of the first call after it. */
    def mark(label: String): Int = {
      calls += Call(Group.Marker, "mark", label)
      calls.size
    }

    def since(from: Int): Vector[Call] = calls.drop(from).toVector
    def all: Vector[Call] = calls.toVector
  }

  private val PointerKey = "^.*/runs/run=[^/]+/_PUBLISHED\\.json$".r
  def isPointerKey(key: String): Boolean = PointerKey.matches(key)

  /** The read operations only the guard and the stages' verification make on graph and vectors. */
  val GuardPortOps: Set[String] =
    Set("graph.node", "graph.relationship", "vectors.getIndex", "vectors.getVectors")

  /** Every read operation the guard makes (its binding read is an object get). */
  val GuardReadOps: Set[String] = GuardPortOps + "s3.get"

  // ---- spies ---------------------------------------------------------------------------------

  final class SpyObjects(inner: ObjectStorePort, log: CallLog) extends ObjectStorePort {
    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] = {
      log += Call(
        if (isPointerKey(ref.key)) Group.Pointer
        else if (isBindingKey(ref.key)) Group.Provisioning
        else Group.StageData,
        "s3.putIfAbsent",
        ref.key
      )
      inner.putIfAbsent(ref, content)
    }
    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = {
      log += Call(Group.Read, "s3.get", ref.key)
      inner.get(ref)
    }
    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] = {
      log += Call(Group.Read, "s3.list", prefix)
      inner.list(bucket, prefix, maxKeys)
    }
  }

  final class SpyLoader(inner: NeptuneLoaderPort, log: CallLog) extends NeptuneLoaderPort {
    def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] = {
      log += Call(Group.StageData, "neptune.startLoad", source.key)
      inner.startLoad(source, parameters)
    }
    def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] = {
      log += Call(Group.Read, "neptune.jobStatus", jobId)
      inner.jobStatus(jobId)
    }
  }

  final class SpyGraph(inner: GraphReadPort, log: CallLog) extends GraphReadPort {
    def node(id: String): Either[StoreFailure, Option[StoredNode]] = {
      log += Call(Group.Read, "graph.node", id)
      inner.node(id)
    }
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] = {
      log += Call(Group.Read, "graph.relationship", id)
      inner.relationship(id)
    }
  }

  final class SpyVectors(inner: VectorStorePort, log: CallLog) extends VectorStorePort {
    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = {
      log += Call(Group.Provisioning, "vectors.createIndex", definition.indexName)
      inner.createIndex(bucket, definition)
    }
    def getIndex(
        bucket: String,
        indexName: String
    ): Either[StoreFailure, Option[IndexDefinition]] = {
      log += Call(Group.Read, "vectors.getIndex", indexName)
      inner.getIndex(bucket, indexName)
    }
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] = {
      log += Call(Group.StageData, "vectors.putVectors", indexName, vectors.map(_.key))
      inner.putVectors(bucket, indexName, vectors)
    }
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] = {
      log += Call(Group.Read, "vectors.getVectors", indexName, keys)
      inner.getVectors(bucket, indexName, keys)
    }
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] = {
      log += Call(Group.Read, "vectors.queryVectors", indexName)
      inner.queryVectors(bucket, indexName, query, topK, filter)
    }
  }

  /** A table spy whose writes are classified as `writeGroup`. */
  final class SpyTables(inner: ConditionalTablePort, log: CallLog, writeGroup: Group)
      extends ConditionalTablePort {
    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      log += Call(Group.Read, "ddb.getItem", key.toString)
      inner.getItem(table, key)
    }
    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      log += Call(writeGroup, "ddb.putItem", item.keyText)
      inner.putItem(table, item, condition)
    }
    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = {
      log += Call(writeGroup, "ddb.updateItem", key.toString)
      inner.updateItem(table, key, set, condition)
    }
    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = {
      log += Call(Group.Read, "ddb.query", partitionKey)
      inner.query(table, partitionKey, sortKeyPrefix, limit)
    }
  }

  // ---- scripted fixture layers (below the spies) ---------------------------------------------

  /** Scripted graph read failures by element ID, layered over the fake graph. */
  final class SeededGraph(inner: GraphReadPort) extends GraphReadPort {
    val failing: mutable.Map[String, FailureClass] = mutable.Map.empty
    def node(id: String): Either[StoreFailure, Option[StoredNode]] =
      failing.get(id) match {
        case Some(c) => Left(StoreFailure(c, "scripted graph read failure for " + id))
        case None    => inner.node(id)
      }
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] =
      failing.get(id) match {
        case Some(c) => Left(StoreFailure(c, "scripted graph read failure for " + id))
        case None    => inner.relationship(id)
      }
  }

  /** Scripted getVectors failures on the n-th (0-based) getVectors call of an index. */
  final class ScriptedVectors(inner: VectorStorePort) extends VectorStorePort {
    val getVectorsFailures: mutable.Map[(String, Int), FailureClass] = mutable.Map.empty
    private val getCalls = mutable.Map.empty[String, Int]

    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = inner.createIndex(bucket, definition)
    def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]] =
      inner.getIndex(bucket, indexName)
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
        case None => inner.getVectors(bucket, indexName, keys)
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

  /** WO-7C-4 (T6): physical index incarnations, below the spies. The fakes cannot delete an index,
    * so this layer models, per index name: `lose` (the index is gone: getIndex is Right(None) and
    * every data call fails as the fake does for a missing index), `recreateEmpty` (a NEW, empty
    * incarnation with the same definition) and `restoreIdentical` (a new incarnation holding a copy
    * of the lost records). Unaffected names reach the base store.
    */
  final class IncarnationVectors(base: InMemoryVectorStore, bucketOf: String)
      extends VectorStorePort {
    private val lost = mutable.Set.empty[String]
    private val replaced = mutable.Map.empty[String, InMemoryVectorStore]

    def lose(name: String): Unit = { lost += name; replaced -= name }

    private def incarnation(name: String, d: IndexDefinition): InMemoryVectorStore = {
      val s = new InMemoryVectorStore(IndexMode.Classic)
      assert(s.createIndex(bucketOf, d) == Right(CreateIndexOutcome.Created))
      lost -= name
      replaced(name) = s
      s
    }
    def recreateEmpty(name: String, d: IndexDefinition): Unit = incarnation(name, d)
    def restoreIdentical(name: String, d: IndexDefinition, records: Vector[VectorRecord]): Unit =
      if (records.nonEmpty) assert(incarnation(name, d).putVectors(bucketOf, name, records).isRight)
      else incarnation(name, d)

    private def route(name: String): Option[VectorStorePort] =
      if (lost(name)) None else Some(replaced.getOrElse(name, base))
    private def missing[A](name: String): Either[StoreFailure, A] =
      Left(StoreFailure.permanent("index " + name + " not found"))

    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] =
      route(definition.indexName) match {
        case None    => missing[CreateIndexOutcome](definition.indexName)
        case Some(p) => p.createIndex(bucket, definition)
      }
    def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]] =
      route(indexName) match {
        case None    => Right(None)
        case Some(p) => p.getIndex(bucket, indexName)
      }
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] =
      route(indexName) match {
        case None    => missing[Unit](indexName)
        case Some(p) => p.putVectors(bucket, indexName, vectors)
      }
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] =
      route(indexName) match {
        case None    => missing[Vector[VectorRecord]](indexName)
        case Some(p) => p.getVectors(bucket, indexName, keys)
      }
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] =
      route(indexName) match {
        case None    => missing[Vector[QueryMatch]](indexName)
        case Some(p) => p.queryVectors(bucket, indexName, query, topK, filter)
      }
  }

  /** WO-7C-4 (E1): rewrites the entity tag of binding objects on read, below the spies, so a test
    * can change the etag while the bytes (and their SHA-256) stay equal.
    */
  final class EtagObjects(inner: ObjectStorePort) extends ObjectStorePort {
    var bindingEtagSuffix: String = ""
    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] =
      inner.putIfAbsent(ref, content)
    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] =
      inner
        .get(ref)
        .map(
          _.map(o =>
            if (isBindingKey(ref.key) && bindingEtagSuffix.nonEmpty)
              o.copy(etag = o.etag + bindingEtagSuffix)
            else o
          )
        )
    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] =
      inner.list(bucket, prefix, maxKeys)
  }

  // ---- data fixtures -------------------------------------------------------------------------

  val VectorBucket = "adv-guarded-vector-bucket"
  private val pin = EmbeddingPin("adv-guarded-model-v1", "adv-guarded-config-v1")
  private val producer = runId("guarded-producer")
  val win: TimeWindow = window(2020, 2022)

  private def spec(kind: VectorIndexKind, name: String): VectorIndexSpec =
    VectorIndexSpec(
      kind,
      IndexDefinition(
        name,
        VectorLimits.DataType,
        8,
        DistanceMetric.Cosine,
        MetadataSchema.NonFilterableKeys
      ),
      pin,
      IndexMode.Classic
    )

  val topicSpec: VectorIndexSpec =
    spec(VectorIndexKind.TopicInstitutionSummary, "adv-guarded-topic-v1")
  val profileSpec: VectorIndexSpec =
    spec(VectorIndexKind.ResearcherProfile, "adv-guarded-profile-v1")

  /** WO-7C-4 Case 2: V0, a distinct physical index serving the same logical index and fingerprint
    * as V1 (`topicSpec`).
    */
  val topicV0Spec: VectorIndexSpec =
    spec(VectorIndexKind.TopicInstitutionSummary, "adv-guarded-topic-v0")

  /** A non-zero vector of exactly representable float32 values. */
  private def vec(seed: Int): Vector[Double] =
    (0 until 8).toVector.map(i => ((seed * 31 + i * 7) % 13 - 6).toDouble / 8.0 + 0.0625)

  private def topicId(n: Int): String = f"adv-guarded-topic-$n%03d"

  def topicDoc(n: Int, run: RunId): VectorDocument = {
    val t = "guarded topic summary " + n
    VectorDocument(
      VectorIndexKind.TopicInstitutionSummary,
      Vector(topicId(n)),
      win,
      0,
      chunk("guarded-topic/" + n),
      t,
      SourceType.Dblp,
      Map("topicId" -> MetaValue.Str(topicId(n))),
      run,
      vec(n)
    )
  }

  def topicDocs(run: RunId, range: Range): Vector[VectorDocument] =
    range.toVector.map(topicDoc(_, run))

  def profileDoc(n: Int, run: RunId): VectorDocument = {
    val subject = researcher("guarded-profile-" + n)
    VectorDocument(
      VectorIndexKind.ResearcherProfile,
      Vector(subject.value),
      win,
      0,
      chunk("guarded-profile/" + n),
      "guarded profile " + n,
      SourceType.Dblp,
      Map("researcherId" -> MetaValue.Str(subject.value)),
      run,
      vec(100 + n)
    )
  }

  def profileDocs(run: RunId, range: Range): Vector[VectorDocument] =
    range.toVector.map(profileDoc(_, run))

  private def recordId(n: Int): String = "adv/guarded/work-" + n
  def workNodeId(n: Int): String = ok(StableIds.workId(SourceType.Dblp, recordId(n))).value

  private def workRecord(n: Int): WorkRecord =
    ok(
      WorkRecord.create(
        ok(StableIds.workId(SourceType.Dblp, recordId(n))),
        SourceType.Dblp,
        recordId(n),
        "Guarded Work " + n,
        "guarded work " + n,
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
            "adv-guarded-producer",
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
  def graphInput(run: RunId, works: Vector[Int]): NeptuneLoadInput =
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

  /** The planned DERIVED_FROM relationship ID of work `n` in `run`'s graph input. */
  def relationshipId(run: RunId, works: Vector[Int], n: Int): String =
    ok(LoadFileBuilder.rows(graphInput(run, works)))._2.find(_.start == workNodeId(n)).get.id

  // ---- environment ---------------------------------------------------------------------------

  /** Retained backends shared by every coordinator, stage and run of one scenario.
    *
    * WO-7C-4: the indexes in `provisioned` are provisioned through the shared test-side helper
    * (index plus binding v2 for [[AdversarialProvisioning.Release]]) on the RAW fakes at
    * construction, before observation, because the release loader no longer provisions.
    */
  final class GuardedBackends(
      provisioned: Vector[VectorIndexSpec] = Vector(topicSpec, profileSpec)
  ) {
    val time: Timing = timing()
    val objectFaults = new FaultInjector
    val tableFaults = new FaultInjector
    val vectorFaults = new FaultInjector
    val objects = new InMemoryObjectStore(objectFaults)
    val tbl: InMemoryTables = tables(tableFaults)
    val vectorStore = new InMemoryVectorStore(IndexMode.Classic, vectorFaults)
    val incarnations = new IncarnationVectors(vectorStore, VectorBucket)
    val scripted = new ScriptedVectors(incarnations)
    val etags = new EtagObjects(objects)

    provisioned.foreach(s =>
      AdversarialProvisioning.provision(vectorStore, objects, zones, VectorBucket, s)
    )

    /** Object persists made by the test-side provisioning, before any observed call. */
    val provisioningObjectPersists: Int = objectFaults.persisted

    val log = new CallLog
    val spyObjects = new SpyObjects(etags, log)
    val coordTables = new SpyTables(tbl, log, Group.Coordination)
    val stageTables = new SpyTables(tbl, log, Group.StageData)
    val spyVectors = new SpyVectors(scripted, log)

    /** loadAndVerify calls of the S3 and DYNAMODB test stages. */
    val stageCalls: mutable.Map[StoreKind, Int] =
      mutable.Map.empty[StoreKind, Int].withDefaultValue(0)

    /** verifyPresent calls of the S3 and DYNAMODB test stages. */
    val presenceCalls: mutable.Map[StoreKind, Int] =
      mutable.Map.empty[StoreKind, Int].withDefaultValue(0)

    def rawLedger: RunLedgerStore = new RunLedgerStore(tbl, tableNames, time.retrier, time.clock)
    def state(run: RunId): Option[RunState] = rawLedger.read(run).toOption.flatten.map(_.state)
    def stageStates(run: RunId): Map[StoreKind, StageState] =
      rawLedger.stages(run).toOption.getOrElse(Vector.empty).toMap

    /** The raw lock item's (holder, holderRun), read below the spies. */
    def lockHolder(r: LoadResource): Option[(String, Option[String])] =
      tbl
        .getItem(tableNames(LogicalTable.RunLedger), LoadLockKeys.key(r))
        .toOption
        .flatten
        .map(i => (i.string(LoadLocks.Holder).getOrElse("?"), i.string(LoadLocks.HolderRun)))

    def publisher: CrossStorePublisher =
      new CrossStorePublisher(rawLedger, objects, zones, time.retrier)
    def pointerRef(run: RunId): ObjectRef = publisher.pointerRef(run)
    def pointer(run: RunId): Option[ByteContent] =
      objects.snapshot.find(_._1 == pointerRef(run)).map(_._2)

    def rawVectorLoader: VectorLoader =
      new VectorLoader(vectorStore, objects, zones, VectorBucket, timing().retrier)
    def seedVectors(spec: VectorIndexSpec, docs: Vector[VectorDocument]): Unit = {
      val r = rawVectorLoader.load(spec, docs)
      assert(r.vectors.forall(_.outcome.succeeded), r.vectors)
    }
    def seedIndex(d: IndexDefinition): Unit =
      assert(vectorStore.createIndex(VectorBucket, d) == Right(CreateIndexOutcome.Created))
    def plannedKey(spec: VectorIndexSpec, doc: VectorDocument): String =
      ok(rawVectorLoader.record(spec, doc)).key
  }

  /** One graph load target: its own fake graph, bound to one stable target ID. */
  final class GraphTargetWorld(val id: String, b: GuardedBackends) {
    val faults = new FaultInjector
    val neptune = new InMemoryNeptune(b.objects, faults)
    val seeded = new SeededGraph(neptune)
    val resource: LoadResource.GraphTarget = LoadResource.GraphTarget(id)
    val ports: GraphTargetPorts =
      new GraphTargetPorts(resource, new SpyLoader(neptune, b.log), new SpyGraph(seeded, b.log))

    /** A fresh coordinator (a fresh process) over the shared, retained backends. Whole-run calls
      * use [[exec]] (the default release) or `execute(..., releaseId)` directly.
      */
    def coordinator: GuardedRunCoordinator =
      new GuardedRunCoordinator(
        b.coordTables,
        tableNames,
        b.spyObjects,
        zones,
        ports,
        b.spyVectors,
        VectorBucket,
        b.time.retrier,
        b.time.clock
      )
  }

  /** The production S3 stage stand-in: real S3 staging of the run plan, explicitly no graph or
    * vector input.
    */
  def s3Stage(b: GuardedBackends, run: RunId): PlannedStageLoader =
    new PlannedStageLoader {
      val store: StoreKind = StoreKind.S3
      def guardInput: GuardInput = GuardInput.NotGraphOrVector("ordinary S3 staging of the run")
      def loadAndVerify(): StageResult = {
        b.stageCalls(store) += 1
        val report =
          new S3RunPublisher(b.spyObjects, zones, b.time.retrier).publish(twoArtifactPlan(run))
        val opened = new S3RunReader(b.spyObjects, zones).open(run)
        StageResult(report.published && opened.isRight, report.counts, Vector.empty)
      }

      /** Read-only: opens the run through the completion pointer and the manifest (checksum pinned
        * by the pointer), then reads every manifest artifact and checks it against the manifest
        * checksum (S3RunReader.read), all through the observed object port.
        */
      def verifyPresent(): PresenceResult = {
        b.presenceCalls(store) += 1
        val reader = new S3RunReader(b.spyObjects, zones)
        reader.open(run) match {
          case Left(m)          => PresenceResult.of(Vector("S3 run " + run.value + ": " + m))
          case Right(published) =>
            PresenceResult.of(
              published.manifest.artifacts.flatMap(_.artifactId.toOption).flatMap { id =>
                reader.read(published, id).left.toOption.map("S3 artifact " + id + ": " + _)
              }
            )
        }
      }
    }

  /** The DYNAMODB stage: registers the S3-published run in ArtifactRegistry and reads it back. */
  def dynamoStage(b: GuardedBackends, run: RunId): PlannedStageLoader =
    new PlannedStageLoader {
      val store: StoreKind = StoreKind.DynamoDb
      def guardInput: GuardInput = GuardInput.NotGraphOrVector("runtime table registration")
      def loadAndVerify(): StageResult = {
        b.stageCalls(store) += 1
        val registry =
          new ArtifactRegistryStore(b.stageTables, tableNames, b.time.retrier, b.time.clock)
        new S3RunReader(b.spyObjects, zones).open(run) match {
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

      /** Read-only: every ArtifactRegistry item this stage registers is read back by ID and run
        * through the stage's own (observed) table port; the expected IDs come from the S3 run.
        */
      def verifyPresent(): PresenceResult = {
        b.presenceCalls(store) += 1
        val registry =
          new ArtifactRegistryStore(b.stageTables, tableNames, b.time.retrier, b.time.clock)
        new S3RunReader(b.spyObjects, zones).open(run) match {
          case Left(m)          => PresenceResult.of(Vector("registry source run: " + m))
          case Right(published) =>
            PresenceResult.of(
              published.manifest.artifacts.flatMap(_.artifactId.toOption).flatMap { id =>
                registry.get(id, run) match {
                  case Right(Some(_)) => Vector.empty
                  case other          => Vector("registry item " + id + ": " + other)
                }
              }
            )
        }
      }
    }

  /** Whole-run calls with the default release (WO-7C-4 added the explicit releaseId). */
  extension (c: GuardedRunCoordinator)
    def exec(
        entry: RunLedgerEntry,
        stages: Vector[PlannedStageLoader],
        token: String
    ): GuardedRunReport = c.execute(entry, stages, token, AdversarialProvisioning.Release)

  /** One run's inputs: its graph target and works, and its vector parts. */
  final case class RunSetup(
      run: RunId,
      graph: GraphTargetWorld,
      works: Vector[Int],
      parts: Vector[VectorPlanPart]
  ) {
    val entry: RunLedgerEntry = ledgerEntry(run, StoreKind.values.toVector)
    def input: NeptuneLoadInput = graphInput(run, works)
    def resources: Vector[LoadResource] =
      graph.resource +: parts.map(p => LoadResource.VectorIndex(VectorBucket, p.spec.indexName))

    def graphStage(b: GuardedBackends): GraphStage =
      new GraphStage(graph.ports, b.spyObjects, zones, b.time.retrier, input)
    def vectorStage(b: GuardedBackends, ps: Vector[VectorPlanPart] = parts): VectorStage =
      new VectorStage(
        b.spyVectors,
        b.spyObjects,
        zones,
        VectorBucket,
        b.time.retrier,
        AdversarialProvisioning.Release,
        ps,
        AdversarialProvisioning.declarations(ps)
      )

    /** Fresh stage instances, in publication order. */
    def stages(b: GuardedBackends): Vector[PlannedStageLoader] =
      Vector(s3Stage(b, run), graphStage(b), vectorStage(b), dynamoStage(b, run))
  }

  // ---- traces --------------------------------------------------------------------------------

  /** The call log with consecutive calls of one group, operation and key kind collapsed, one
    * segment per phase marker, each followed by its three write counts.
    */
  def render(calls: Vector[Call], names: Map[String, String]): String = {
    def rename(s: String): String = names.foldLeft(s) { case (acc, (k, v)) => acc.replace(k, v) }
    def kind(c: Call): String =
      if (c.op.startsWith("ddb.")) {
        val parts = c.target.split(" \\| ", 2)
        parts(0).takeWhile(_ != '#') + "|" +
          (if (parts.length > 1) parts(1).takeWhile(_ != '#') else "")
      } else if (c.op.startsWith("s3.")) {
        val segs = c.target.split('/')
        val last = segs.last
        if (segs.length == 1) c.target
        else if (last.startsWith("_") || last.endsWith(".json")) segs.head + "/.../" + last
        else segs.head + "/..."
      } else if (c.op.startsWith("vectors.")) c.target
      else ""

    val segments = ArrayBuffer.empty[(String, ArrayBuffer[Call])]
    calls.foreach { c =>
      if (c.group == Group.Marker) segments += (rename(c.target) -> ArrayBuffer.empty[Call])
      else {
        if (segments.isEmpty) segments += ("(unmarked)" -> ArrayBuffer.empty[Call])
        segments.last._2 += c
      }
    }
    val lines = ArrayBuffer.empty[String]
    segments.foreach { case (label, cs) =>
      lines += "== " + label
      var prev: Option[(Group, String, String)] = None
      var n = 0
      def flush(): Unit = prev.foreach { case (g, op, k) =>
        lines += "  [" + g.tag + "] " + op + (if (k.isEmpty) "" else " " + k) +
          (if (n > 1) " x" + n else "")
      }
      cs.foreach { c =>
        val k = (c.group, c.op, kind(c))
        if (prev.contains(k)) n += 1
        else {
          flush()
          prev = Some(k)
          n = 1
        }
      }
      flush()
      lines += "  counts: " + tally(cs.toVector)
    }
    lines.mkString("\n")
  }
}

// Work order T4 (Phase 7C, WO-7C-3): independent adversarial tests of the guarded whole-run entry
// point, derived from record 026 section 1 item 5 (T1-T3 and the post-PUBLISHED pointer recovery).
// Every whole-run call goes through GuardedRunCoordinator.execute with the production GraphStage
// and VectorStage over fake ports; faults are injected through the fake ports only. The module's
// own GuardedRunSpec and record 027 were deliberately not read. Owner of any production defect
// these expose: storage-engineer.
class GuardedRunAdversarialSpec extends AnyFunSuite {

  import GuardedRunFixtures.*

  private val runA = runId("guarded-run-a")
  private val runB = runId("guarded-run-b")
  private val names = Map(runA.value -> "<A>", runB.value -> "<B>")

  private def traced(b: GuardedBackends, label: String)(
      body: => GuardedRunReport
  ): (GuardedRunReport, Vector[Call]) = {
    val from = b.log.mark(label)
    val r = body
    (r, b.log.since(from))
  }

  private def crashed(b: GuardedBackends, label: String)(body: => Any): Vector[Call] = {
    val from = b.log.mark(label)
    assertThrows[SimulatedCrash](body)
    b.log.since(from)
  }

  /** The spies' counts, checked against the coordinator's own tally. */
  private def accounting(r: GuardedRunReport, slice: Vector[Call]): Tally = {
    val t = tally(slice)
    assert(t.coordination == r.writes.coordination, ("coordination: spy vs report", t, r.writes))
    assert(t.pointer == r.writes.pointerWrites, ("pointer: spy vs report", t, r.writes))
    t
  }

  private def firstIndex(slice: Vector[Call])(p: Call => Boolean): Int = slice.indexWhere(p)
  private def lastIndex(slice: Vector[Call])(p: Call => Boolean): Int = slice.lastIndexWhere(p)
  private def isLockWrite(c: Call): Boolean =
    c.group == Group.Coordination && c.target.startsWith("LOCK#")
  private def isDataOrPointer(c: Call): Boolean =
    c.group == Group.StageData || c.group == Group.Pointer

  /** Group A split by item: (ledger create-only puts, ledger updates, TARGETS writes, lock writes).
    * Every execute re-attempts the create-only ledger puts (run item plus one per required store).
    */
  private final case class CoordSplit(ledgerPuts: Int, ledgerUpdates: Int, targets: Int, locks: Int)

  private def coordSplit(slice: Vector[Call]): CoordSplit = {
    val a = slice.filter(_.group == Group.Coordination)
    val targets = a.filter(_.target.endsWith("| TARGETS"))
    val locks = a.filter(isLockWrite)
    val ledger = a.filter(c => c.target.startsWith("RUN#") && !c.target.endsWith("| TARGETS"))
    assert(targets.size + locks.size + ledger.size == a.size, a)
    CoordSplit(
      ledger.count(_.op == "ddb.putItem"),
      ledger.count(_.op == "ddb.updateItem"),
      targets.size,
      locks.size
    )
  }

  /** Ledger create-only attempts of one execute: the run item and one stage item per store. */
  private val LedgerCreatePuts = 1 + StoreKind.values.size

  private def held(b: GuardedBackends, rs: Vector[LoadResource], token: String, run: RunId): Unit =
    rs.foreach(r => assert(b.lockHolder(r) == Some((token, Some(run.value))), (r, b.lockHolder(r))))

  private def free(b: GuardedBackends, rs: Vector[LoadResource]): Unit =
    rs.foreach(r => assert(b.lockHolder(r) == Some((LoadLocks.Free, None)), (r, b.lockHolder(r))))

  private def guardReads(o: PreWriteOutcome): GuardReads = o match {
    case PreWriteOutcome.Passed(r)           => r
    case PreWriteOutcome.Refused(_, r)       => r
    case PreWriteOutcome.ReadFailed(_, _, r) => r
    case PreWriteOutcome.InvalidPlan(_)      => GuardReads.zero
  }

  /** The guard window of a slice: from the first guard port read up to the first write after it. */
  private def guardWindow(slice: Vector[Call]): (Int, Int) = {
    val first = firstIndex(slice)(c => GuardPortOps(c.op))
    assert(first >= 0, "no guard read")
    val after = slice.indexWhere(_.isWrite, first)
    (first, if (after < 0) slice.size else after)
  }

  /** Every lock write of the acquisition precedes the guard, and every stage data or pointer write
    * follows the last guard read; the window holds exactly the guard's reads.
    */
  private def assertGuardBeforeData(r: GuardedRunReport, slice: Vector[Call]): Unit = {
    val (first, end) = guardWindow(slice)
    val window = slice.slice(first, end)
    // WO-7C-4: on a resume, the read-only verifyPresent of the VERIFIED stages follows the guard
    // inside the same write-free window, so the window starts with exactly the guard's reads.
    val guardCalls = guardReads(r.guard.get).calls
    assert(window.size >= guardCalls, (window.size, r.guard))
    assert(window.take(guardCalls).forall(c => GuardReadOps(c.op)), window)
    val acquireWrites = slice.indices.filter(i => isLockWrite(slice(i)) && i < first)
    assert(
      acquireWrites.nonEmpty || r.acquire.exists(
        _.locks.forall(l => l.classification == LockClassification.HeldOnEntry)
      )
    )
    assert(slice.take(end).forall(c => !isDataOrPointer(c)), "a data write before the guard ended")
  }

  // ---- T1: late collision and late read failure ----------------------------------------------

  private val TopicCount = 150

  private def t1(label: String)(prepare: (GuardedBackends, GraphTargetWorld) => Unit)(
      check: (PreWriteOutcome, Vector[Call]) => Unit
  ): Unit = {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-a", b)
    val a = RunSetup(
      runA,
      g,
      Vector(1, 2),
      Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until TopicCount)))
    )
    prepare(b, g)
    assert(b.log.all.isEmpty, "seeding must not pass through the spies")
    val objectsBefore = b.objects.snapshot
    val vectorPutsBefore = b.vectorStore.putCallCount

    val (r, slice) =
      traced(b, "T1 " + label + ": A execute, token a-1")(
        g.coordinator.exec(a.entry, a.stages(b), "a-1")
      )
    assert(r.outcome == GuardedRunOutcome.GuardStopped, r)
    check(r.guard.getOrElse(fail("no guard outcome: " + r)), slice)

    val t = accounting(r, slice)
    assert(t.stageData == 0, slice.filter(_.group == Group.StageData))
    assert(t.pointer == 0)
    assert(r.writes.stageDispatches == 0)
    assert(r.dispatch.isEmpty && r.pointer.isEmpty && r.release.isEmpty)
    assert(b.stageCalls.values.sum == 0)
    assert(g.neptune.jobHistory.isEmpty)
    assert(b.vectorStore.putCallCount == vectorPutsBefore)
    assert(b.objects.snapshot == objectsBefore)

    // Locks confirmed before the guard and kept; the ledger state is unchanged.
    assert(r.acquire.exists(_.acquired))
    val (first, _) = guardWindow(slice)
    assert(slice.indices.filter(i => isLockWrite(slice(i))).forall(_ < first))
    assert(slice.drop(first).forall(!_.isWrite), "a write after the first guard read")
    held(b, a.resources, "a-1", runA)
    assert(b.state(runA) == Some(RunState.Planned))
    info(render(b.log.all, names) + "\n  stageDispatches=" + r.writes.stageDispatches)
  }

  test(
    "T1a: a collision in the SECOND vector batch stops the run with zero data and pointer writes"
  ) {
    var key = ""
    t1("collision in batch 2") { (b, _) =>
      key = b.plannedKey(topicSpec, topicDoc(120, runA))
      b.seedVectors(topicSpec, Vector(topicDoc(120, runB)))
    } { (o, slice) =>
      o match {
        case PreWriteOutcome.Refused(findings, reads) =>
          assert(reads.vectorGets == 2, reads)
          assert(findings.nonEmpty)
          assert(findings.forall(_.kind == FindingKind.ForeignOwnership), findings)
          assert(findings.forall(_.toString.contains(key)), findings)
        case other => fail("expected Refused, got " + other)
      }
      val gets = slice.filter(_.op == "vectors.getVectors")
      assert(gets.size == 2)
      assert(gets(0).keys.size == 100 && gets(1).keys.size == TopicCount - 100)
      assert(!gets(0).keys.contains(key) && gets(1).keys.contains(key))
    }
  }

  test(
    "T1b: a read failure in the SECOND vector batch stops the run with zero data and pointer writes"
  ) {
    t1("read failure in batch 2") { (b, _) =>
      // WO-7C-4: the index is already provisioned (empty) by the test-side helper.
      b.scripted.getVectorsFailures((topicSpec.indexName, 1)) = FailureClass.Transient
    } { (o, slice) =>
      o match {
        case PreWriteOutcome.ReadFailed(failures, refusals, reads) =>
          assert(reads.vectorGets == 2, reads)
          assert(failures.size == 1, failures)
          assert(failures.forall(_.kind.wire == "READ_FAILURE"), failures)
          assert(refusals.isEmpty, refusals)
        case other => fail("expected ReadFailed, got " + other)
      }
      assert(slice.count(_.op == "vectors.getVectors") == 2)
    }
  }

  test(
    "T1c: a graph read failure after an earlier graph lookup succeeded stops the run with zero writes"
  ) {
    val failing = relationshipId(runA, Vector(1, 2), 2)
    t1("graph read failure after a successful lookup") { (_, g) =>
      g.seeded.failing(failing) = FailureClass.Transient
    } { (o, slice) =>
      o match {
        case PreWriteOutcome.ReadFailed(failures, refusals, reads) =>
          assert(reads.nodes >= 1, reads)
          assert(failures.size == 1 && failures.head.toString.contains(failing), failures)
          assert(refusals.isEmpty, refusals)
        case other => fail("expected ReadFailed, got " + other)
      }
      val firstNode = firstIndex(slice)(_.op == "graph.node")
      val failed = firstIndex(slice)(c => c.op == "graph.relationship" && c.target == failing)
      assert(firstNode >= 0 && failed > firstNode, (firstNode, failed))
    }
  }

  // ---- T2: a valid run -----------------------------------------------------------------------

  test(
    "T2: every lock is confirmed before the first guard read, the guard ends before S3 staging"
  ) {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-a", b)
    val a = RunSetup(
      runA,
      g,
      Vector(1, 2),
      Vector(
        VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5)),
        VectorPlanPart(profileSpec, profileDocs(runA, 0 until 3))
      )
    )
    var atFirstGuardRead: Option[Vector[Option[(String, Option[String])]]] = None
    b.log.onEntry = c =>
      if (atFirstGuardRead.isEmpty && GuardPortOps(c.op))
        atFirstGuardRead = Some(a.resources.map(b.lockHolder))

    val (r, slice) =
      traced(b, "T2: A execute, token a-1")(g.coordinator.exec(a.entry, a.stages(b), "a-1"))
    b.log.onEntry = _ => ()
    assert(r.outcome == GuardedRunOutcome.Published, r)

    // Every required lock confirmed: by the acquire result and by the stored items at the moment
    // of the first guard read.
    val acquired = r.acquire.getOrElse(fail("no acquire"))
    assert(acquired.acquired)
    assert(acquired.locks.map(_.resource).toSet == a.resources.toSet)
    assert(acquired.locks.forall(_.classification == LockClassification.NewlyAcquired))
    assert(atFirstGuardRead.contains(a.resources.map(_ => Some(("a-1", Some(runA.value))))))

    val (first, end) = guardWindow(slice)
    val lockWrites = slice.indices.filter(i => isLockWrite(slice(i)))
    val acquireWrites = lockWrites.filter(_ < first)
    assert(acquireWrites.size == 2 * a.resources.size, acquireWrites)
    assertGuardBeforeData(r, slice)
    assert(r.guard.exists(_.passed))
    val lastGuardRead = lastIndex(slice.take(end))(c => GuardReadOps(c.op))
    val firstData = firstIndex(slice)(_.group == Group.StageData)
    assert(lastGuardRead >= first && firstData > lastGuardRead, (lastGuardRead, firstData))
    assert(slice(firstData).op == "s3.putIfAbsent", slice(firstData))
    assert(slice(firstData).target.startsWith("adv-" + LogicalZone.Curated.wire + "/"))
    // Nothing but ledger coordination between the guard and the first S3 staging write.
    assert(slice.slice(end, firstData).forall(c => !c.isWrite || c.group == Group.Coordination))

    // Normal completion.
    val t = accounting(r, slice)
    assert(t.pointer == 1)
    assert(r.writes.stageDispatches == 4)
    assert(r.ledgerPath == Vector(RunState.Planned, RunState.Published))
    assert(r.pointer.map(_.outcome) == Some(ItemOutcome.Created))
    assert(ok(g.coordinator.isPublished(runA)))
    val pointerAt = firstIndex(slice)(_.group == Group.Pointer)
    val releaseWrites = lockWrites.filter(_ > pointerAt)
    assert(releaseWrites.size == a.resources.size, releaseWrites)
    assert(
      r.release.exists(rr =>
        rr.refused.isEmpty && rr.resources.forall(_._2 == ReleaseOutcome.Released)
      )
    )
    free(b, a.resources)
    info(render(b.log.all, names) + "\n  stageDispatches=" + r.writes.stageDispatches)
  }

  // ---- T3: shared resources ------------------------------------------------------------------

  /** Run A fails after confirmed acquisition (a permanent vector put failure), then B is tried. */
  private final class SharedScenario(sameGraph: Boolean) {
    val b = new GuardedBackends
    val gA = new GraphTargetWorld("adv-graph-a", b)
    val gB: GraphTargetWorld = if (sameGraph) gA else new GraphTargetWorld("adv-graph-b", b)
    val a: RunSetup =
      RunSetup(
        runA,
        gA,
        Vector(1, 2),
        Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5)))
      )
    val bRun: RunSetup =
      if (sameGraph)
        RunSetup(
          runB,
          gA,
          Vector(3, 4),
          Vector(VectorPlanPart(profileSpec, profileDocs(runB, 0 until 3)))
        )
      else
        RunSetup(
          runB,
          gB,
          Vector(1, 2),
          Vector(VectorPlanPart(topicSpec, topicDocs(runB, 10 until 15)))
        )
    val shared: Vector[LoadResource] = a.resources.intersect(bRun.resources)
    assert(shared.size == 1, shared)

    def failA(): (GuardedRunReport, Vector[Call]) = {
      b.vectorFaults.inject("vectors.put", Fault.FailBefore(FailureClass.PermanentValidation))(
        _ == topicSpec.indexName
      )
      val (r, slice) =
        traced(b, "A execute, token a-1 (vector put fails permanently)")(
          gA.coordinator.exec(a.entry, a.stages(b), "a-1")
        )
      b.vectorFaults.clear()
      assert(r.acquire.exists(_.acquired), r)
      assert(r.guard.exists(_.passed), r)
      assert(r.outcome.isInstanceOf[GuardedRunOutcome.NotPublished], r.outcome)
      assert(b.state(runA) == Some(RunState.Failed))
      assert(b.stageStates(runA)(StoreKind.S3Vectors) == StageState.Failed)
      assert(r.release.isEmpty)
      held(b, a.resources, "a-1", runA)
      assert(b.pointer(runA).isEmpty)
      accounting(r, slice)
      (r, slice)
    }

    def blockedB(token: String): (GuardedRunReport, Vector[Call]) = {
      val (r, slice) =
        traced(b, "B execute, token " + token + " (A holds the shared lock)")(
          gB.coordinator.exec(bRun.entry, bRun.stages(b), token)
        )
      r.outcome match {
        case GuardedRunOutcome.LocksNotAcquired(_) => ()
        case other                                 => fail("B was not blocked: " + other)
      }
      val acq = r.acquire.getOrElse(fail("no acquire"))
      assert(!acq.acquired)
      val stop = acq.stoppedAt.getOrElse(fail("no stop point: " + acq))
      assert(stop.resource == shared.head, stop)
      stop.classification match {
        case LockClassification.Refused(_, holder) => assert(holder == Some(runA), holder)
        case other                                 => fail("expected Refused, got " + other)
      }
      assert(acq.heldByRun.isEmpty && acq.possiblyHeldByRun.isEmpty, acq)
      assert(r.guard.isEmpty && r.dispatch.isEmpty && r.pointer.isEmpty)
      val t = accounting(r, slice)
      assert(t.stageData == 0 && t.pointer == 0, t)
      assert(r.writes.stageDispatches == 0)
      assert(slice.forall(c => !GuardPortOps(c.op)), "B read graph or vectors")
      assert(coordSplit(slice).ledgerUpdates == 0, "B's ledger state moved")
      held(b, shared, "a-1", runA)
      bRun.resources
        .filterNot(shared.contains)
        .foreach(res =>
          assert(b.lockHolder(res).forall(_._1 == LoadLocks.Free), (res, b.lockHolder(res)))
        )
      assert(b.state(runB) == Some(RunState.Planned))
      (r, slice)
    }

    def bProceeds(token: String): (GuardedRunReport, Vector[Call]) = {
      val (r, slice) =
        traced(b, "B execute, token " + token + " (after A released)")(
          gB.coordinator.exec(bRun.entry, bRun.stages(b), token)
        )
      val acq = r.acquire.getOrElse(fail("no acquire"))
      assert(acq.acquired, acq)
      assert(
        acq.locks.find(_.resource == shared.head).map(_.classification) ==
          Some(LockClassification.NewlyAcquired)
      )
      assert(r.guard.exists(_.passed), r.guard)
      assertGuardBeforeData(r, slice)
      assert(r.outcome == GuardedRunOutcome.Published, r)
      accounting(r, slice)
      free(b, bRun.resources)
      (r, slice)
    }
  }

  private def t3(label: String, sameGraph: Boolean): Unit = {
    val s = new SharedScenario(sameGraph)
    import s.*
    val (a1, s1) = failA()
    val aStageWritesBefore = tally(s1).stageData
    assert(aStageWritesBefore > 0)
    blockedB("b-1")
    assert(b.state(runA) == Some(RunState.Failed))

    // Resume A with a FRESH token: the guard reruns before any further data write.
    val (a2, s2) =
      traced(b, "A resume, fresh token a-2")(gA.coordinator.exec(a.entry, a.stages(b), "a-2"))
    val acq = a2.acquire.getOrElse(fail("no acquire"))
    assert(acq.acquired)
    assert(acq.locks.forall(_.classification == LockClassification.Adopted("a-1")), acq.locks)
    // Record 035: a FAILED resume reads the recorded set and never writes TARGETS.
    assert(a2.targets.isEmpty, a2.targets)
    assert(coordSplit(s2).targets == 0)
    assert(a2.recordedTargets.toSet == a.resources.toSet)
    assert(a2.guard.exists(_.passed), a2.guard)
    assertGuardBeforeData(a2, s2)
    assert(tally(s2).stageData > 0)
    assert(a2.outcome == GuardedRunOutcome.Published, a2)
    assert(a2.ledgerPath == Vector(RunState.Failed, RunState.Published))
    val actions = a2.dispatch.get.stages.map(x => x.store -> x.result.isDefined)
    assert(
      actions == Vector(
        StoreKind.S3 -> false,
        StoreKind.Neptune -> false,
        StoreKind.S3Vectors -> true,
        StoreKind.DynamoDb -> true
      ),
      actions
    )
    assert(a2.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))
    free(b, a.resources)
    accounting(a2, s2)

    // B can then acquire the shared resource, and publishes.
    bProceeds("b-2")
    info(label + "\n" + render(b.log.all, names))
  }

  test("T3(i): same graph, different indexes: B stays blocked while A is FAILED; resume, release") {
    t3("T3(i) same graph, different indexes", sameGraph = true)
  }

  test("T3(ii): different graphs, one shared index: B stays blocked while A is FAILED; resume") {
    t3("T3(ii) different graphs, shared index", sameGraph = false)
  }

  test(
    "T3: an ABANDONED run releases only its recorded locks, with no data write, then B proceeds"
  ) {
    val s = new SharedScenario(sameGraph = false)
    import s.*
    failA()
    blockedB("b-1")
    b.log.mark("setup (raw ledger, unobserved): A FAILED -> ABANDONED")
    assert(b.rawLedger.transition(runA, RunState.Failed, RunState.Abandoned).outcome.succeeded)
    val (r, slice) =
      traced(b, "A execute, fresh token a-2 (ABANDONED)")(
        gA.coordinator.exec(a.entry, a.stages(b), "a-2")
      )
    assert(r.outcome == GuardedRunOutcome.Abandoned, r)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.pointer.isEmpty)
    assert(r.writes.stageDispatches == 0)
    assert(r.recordedTargets.toSet == a.resources.toSet)
    val rel = r.release.getOrElse(fail("no release"))
    assert(rel.refused.isEmpty && rel.resources.forall(_._2 == ReleaseOutcome.Released), rel)
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer == 0, t)
    // Only the create-only ledger re-attempts (no state change) and one release write per lock.
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, a.resources.size))
    assert(slice.forall(c => !GuardPortOps(c.op)))
    assert(b.state(runA) == Some(RunState.Abandoned))
    free(b, a.resources)
    assert(b.pointer(runA).isEmpty)
    bProceeds("b-2")
    info(render(b.log.all, names))
  }

  test(
    "T3: terminal replay of a PUBLISHED run: no acquire, no guard, no dispatch; residual locks released"
  ) {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-a", b)
    val a =
      RunSetup(runA, g, Vector(1, 2), Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5))))
    // Crash at the first lock-release write, after the pointer: the run keeps its locks.
    b.log.onEntry = c =>
      if (c.group == Group.Pointer)
        b.tableFaults.inject("ddb.update", Fault.Crash)(_.startsWith("LOCK#"))
    crashed(b, "A execute, token a-1 (crash at the first release write)")(
      g.coordinator.exec(a.entry, a.stages(b), "a-1")
    )
    b.log.onEntry = _ => ()
    b.tableFaults.clear()
    assert(b.state(runA) == Some(RunState.Published))
    assert(b.pointer(runA).isDefined)
    held(b, a.resources, "a-1", runA)
    val objectsBefore = b.objects.snapshot

    val (r, slice) =
      traced(b, "A terminal replay, fresh token a-2")(
        g.coordinator.exec(a.entry, a.stages(b), "a-2")
      )
    assert(r.outcome == GuardedRunOutcome.Published, r)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty, r)
    assert(r.writes.stageDispatches == 0)
    assert(r.pointer.map(_.outcome) == Some(ItemOutcome.Unchanged))
    assert(r.release.exists(_.resources.forall(_._2 == ReleaseOutcome.Released)))
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer == 1, t)
    // No acquire: the only lock writes are one release per residual lock.
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, a.resources.size))
    assert(slice.filter(isLockWrite).forall(_.op == "ddb.updateItem"))
    assert(slice.forall(c => !GuardPortOps(c.op)), "terminal replay read graph or vectors")
    assert(b.stageCalls.values.sum == 1 + 1) // only the first, crashed execute dispatched S3, DDB
    assert(b.objects.snapshot == objectsBefore)
    free(b, a.resources)

    // A second replay with the locks already free writes nothing.
    val (r2, slice2) =
      traced(b, "A terminal replay again, fresh token a-3")(
        g.coordinator.exec(a.entry, a.stages(b), "a-3")
      )
    assert(r2.outcome == GuardedRunOutcome.Published)
    assert(r2.release.exists(_.resources.forall(_._2 == ReleaseOutcome.AlreadyFree)))
    assert(accounting(r2, slice2) == Tally(LedgerCreatePuts, 0, 1))
    assert(coordSplit(slice2) == CoordSplit(LedgerCreatePuts, 0, 0, 0))
    info(render(b.log.all, names))
  }

  // ---- rejection before any write ------------------------------------------------------------

  private final class CountingStage(val store: StoreKind, val guardInput: GuardInput)
      extends PlannedStageLoader {
    var calls = 0
    def loadAndVerify(): StageResult = {
      calls += 1
      StageResult(true, WriteCounts.zero, Vector.empty)
    }
    def verifyPresent(): PresenceResult = {
      calls += 1
      PresenceResult.of(Vector.empty)
    }
  }

  private def stageWith(
      b: GuardedBackends,
      vectors: VectorStorePort,
      bucket: String,
      release: String,
      parts: Vector[VectorPlanPart],
      decls: Map[String, BindingDeclaration]
  ): VectorStage =
    new VectorStage(vectors, b.spyObjects, zones, bucket, b.time.retrier, release, parts, decls)

  test(
    "T3: a writing stage with a missing or mismatched guard input is rejected before any store call"
  ) {
    type Build = (GuardedBackends, GraphTargetWorld, RunSetup) => Vector[PlannedStageLoader]
    def replace(stages: Vector[PlannedStageLoader], s: PlannedStageLoader) =
      stages.map(x => if (x.store == s.store) s else x)
    val cases: Vector[(String, Build)] = Vector(
      "NEPTUNE stage declaring no graph input" -> { (b, _, a) =>
        replace(a.stages(b), new CountingStage(StoreKind.Neptune, GuardInput.NotGraphOrVector("x")))
      },
      "NEPTUNE stage declaring the graph input, not the production GraphStage" -> { (b, g, a) =>
        replace(
          a.stages(b),
          new CountingStage(StoreKind.Neptune, GuardInput.Graph(a.input, g.resource))
        )
      },
      "S3_VECTORS stage declaring the vector input, not the production VectorStage" -> {
        (b, _, a) =>
          replace(
            a.stages(b),
            new CountingStage(StoreKind.S3Vectors, GuardInput.Vectors(VectorBucket, a.parts))
          )
      },
      "S3 stage declaring a vector input" -> { (b, _, a) =>
        replace(
          a.stages(b),
          new CountingStage(StoreKind.S3, GuardInput.Vectors(VectorBucket, a.parts))
        )
      },
      "S3 stage declaring a graph input" -> { (b, g, a) =>
        replace(a.stages(b), new CountingStage(StoreKind.S3, GuardInput.Graph(a.input, g.resource)))
      },
      "DYNAMODB stage with an empty NotGraphOrVector reason" -> { (b, _, a) =>
        replace(a.stages(b), new CountingStage(StoreKind.DynamoDb, GuardInput.NotGraphOrVector("")))
      },
      "VectorStage writing another bucket" -> { (b, _, a) =>
        replace(
          a.stages(b),
          stageWith(
            b,
            b.spyVectors,
            "adv-other-vector-bucket",
            AdversarialProvisioning.Release,
            a.parts,
            AdversarialProvisioning.declarations(a.parts)
          )
        )
      },
      "VectorStage over another vector port" -> { (b, _, a) =>
        replace(
          a.stages(b),
          stageWith(
            b,
            b.vectorStore,
            VectorBucket,
            AdversarialProvisioning.Release,
            a.parts,
            AdversarialProvisioning.declarations(a.parts)
          )
        )
      },
      "VectorStage declaring another release than execute (E4)" -> { (b, _, a) =>
        replace(
          a.stages(b),
          stageWith(
            b,
            b.spyVectors,
            VectorBucket,
            "adv-release-other",
            a.parts,
            AdversarialProvisioning.declarations(a.parts)
          )
        )
      },
      "VectorStage with no binding declaration for a planned index" -> { (b, _, a) =>
        replace(
          a.stages(b),
          stageWith(b, b.spyVectors, VectorBucket, AdversarialProvisioning.Release, a.parts, Map())
        )
      },
      "VectorStage with a malformed fingerprint declaration" -> { (b, _, a) =>
        replace(
          a.stages(b),
          stageWith(
            b,
            b.spyVectors,
            VectorBucket,
            AdversarialProvisioning.Release,
            a.parts,
            a.parts
              .map(p =>
                p.spec.indexName -> BindingDeclaration(
                  GenerationRef(p.spec.kind.logicalName, "efp1-not-hex"),
                  AdversarialProvisioning.fingerprint("m")
                )
              )
              .toMap
          )
        )
      },
      "GraphStage bound to other ports with the same target ID" -> { (b, g, a) =>
        val other = new GraphTargetPorts(g.resource, g.ports.loader, g.ports.graph)
        replace(a.stages(b), new GraphStage(other, b.spyObjects, zones, b.time.retrier, a.input))
      },
      "GraphStage input of another run" -> { (b, g, a) =>
        replace(
          a.stages(b),
          new GraphStage(
            g.ports,
            b.spyObjects,
            zones,
            b.time.retrier,
            graphInput(runB, Vector(1, 2))
          )
        )
      },
      "two vector parts binding one index" -> { (b, _, a) =>
        replace(
          a.stages(b),
          a.vectorStage(
            b,
            Vector(
              VectorPlanPart(topicSpec, topicDocs(runA, 0 until 2)),
              VectorPlanPart(topicSpec, topicDocs(runA, 2 until 4))
            )
          )
        )
      },
      "a vector document naming another run" -> { (b, _, a) =>
        replace(
          a.stages(b),
          a.vectorStage(b, Vector(VectorPlanPart(topicSpec, Vector(topicDoc(0, runB)))))
        )
      },
      "the required NEPTUNE stage is missing" -> { (b, _, a) =>
        a.stages(b).filterNot(_.store == StoreKind.Neptune)
      },
      "the required S3_VECTORS stage is missing" -> { (b, _, a) =>
        a.stages(b).filterNot(_.store == StoreKind.S3Vectors)
      },
      "two stages for one store" -> { (b, _, a) =>
        a.stages(b) :+ s3Stage(b, runA)
      }
    )
    val traces = ArrayBuffer.empty[String]
    cases.foreach { case (label, build) =>
      val b = new GuardedBackends
      val g = new GraphTargetWorld("adv-graph-a", b)
      val a = RunSetup(
        runA,
        g,
        Vector(1, 2),
        Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until 3)))
      )
      val stages = build(b, g, a)
      val (r, slice) =
        traced(b, "rejected: " + label)(g.coordinator.exec(a.entry, stages, "a-1"))
      r.outcome match {
        case GuardedRunOutcome.Rejected(reasons) => assert(reasons.nonEmpty, label)
        case other => fail(label + ": expected Rejected, got " + other)
      }
      assert(slice.isEmpty, (label, slice))
      assert(r.writes == WriteTally(0, 0, 0), (label, r.writes))
      assert(b.stageCalls.values.sum == 0, label)
      stages.collect { case c: CountingStage => c }.foreach(c => assert(c.calls == 0, label))
      // WO-7C-4: only the test-side provisioning (before observation) wrote objects.
      assert(
        b.tbl.writeCallCount == 0 &&
          b.objects.putCallCount == b.provisioningObjectPersists,
        label
      )
      traces += render(b.log.all, names) + "  reasons: " + r.outcome
    }
    info(traces.mkString("\n"))
  }

  test("T3: a resume with a different target set is refused with no lock and no data write") {
    val s = new SharedScenario(sameGraph = false)
    import s.*
    failA()
    // (1) one more index than recorded
    val wider = a.parts :+ VectorPlanPart(profileSpec, profileDocs(runA, 0 until 2))
    val widerStages =
      a.stages(b).map(x => if (x.store == StoreKind.S3Vectors) a.vectorStage(b, wider) else x)
    val (r1, s1) =
      traced(b, "A resume, fresh token a-2, one more index")(
        gA.coordinator.exec(a.entry, widerStages, "a-2")
      )
    // (2) another graph target
    val gC = new GraphTargetWorld("adv-graph-c", b)
    val c = a.copy(graph = gC)
    val (r2, s2) =
      traced(b, "A resume, fresh token a-3, another graph target")(
        gC.coordinator.exec(c.entry, c.stages(b), "a-3")
      )
    Seq((r1, s1), (r2, s2)).foreach { case (r, slice) =>
      r.outcome match {
        case GuardedRunOutcome.TargetsRefused(_) => ()
        case other                               => fail("expected TargetsRefused, got " + other)
      }
      assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty && r.release.isEmpty, r)
      val t = accounting(r, slice)
      assert(t.stageData == 0 && t.pointer == 0, t)
      // Record 035: a FAILED run reads its recorded set; a mismatch is refused with no TARGETS
      // write and no lock write. Only the create-only ledger re-attempts remain.
      assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0), slice)
      assert(slice.exists(c => c.op == "ddb.getItem" && c.target.endsWith("| TARGETS")))
      assert(slice.forall(x => !GuardPortOps(x.op)))
      assert(r.writes.stageDispatches == 0)
    }
    held(b, a.resources, "a-1", runA)
    assert(b.lockHolder(LoadResource.VectorIndex(VectorBucket, profileSpec.indexName)).isEmpty)
    assert(b.lockHolder(gC.resource).isEmpty)
    assert(b.state(runA) == Some(RunState.Failed))
    info(render(b.log.all, names))
  }

  // ---- T5: six seeded ledger states with no TARGETS item (record 035 section 1) ---------------
  //
  // The ledger run and its stage items are created DIRECTLY through a raw RunLedgerStore on the
  // unobserved table port, using only transitions RunState.transitions allows; no TARGETS item is
  // written. The caller then supplies an alternative, valid target set through execute.

  /** Seeds run A in `state` with every stage PENDING (VALIDATING and PUBLISHED: every stage
    * VERIFIED), through allowed transitions only, and no TARGETS item.
    */
  private def seed(b: GuardedBackends, entry: RunLedgerEntry, state: RunState): Unit = {
    val l = b.rawLedger
    def step(from: RunState, to: RunState): Unit =
      assert(l.transition(entry.runId, from, to).outcome.succeeded, (from, to))
    def verifyAll(): Unit = StoreKind.values.foreach { s =>
      Vector(
        StageState.Pending -> StageState.Loading,
        StageState.Loading -> StageState.Loaded,
        StageState.Loaded -> StageState.Verified
      ).foreach { case (f, t) =>
        assert(l.transitionStage(entry.runId, s, f, t).outcome.succeeded, (s, f, t))
      }
    }
    assert(l.create(entry).forall(_.outcome.succeeded))
    state match {
      case RunState.Planned => ()
      case RunState.Loading => step(RunState.Planned, RunState.Loading)
      case RunState.Failed  =>
        step(RunState.Planned, RunState.Loading)
        step(RunState.Loading, RunState.Failed)
      case RunState.Validating =>
        step(RunState.Planned, RunState.Loading)
        verifyAll()
        step(RunState.Loading, RunState.Validating)
      case RunState.Published =>
        step(RunState.Planned, RunState.Loading)
        verifyAll()
        step(RunState.Loading, RunState.Validating)
        step(RunState.Validating, RunState.Published)
      case RunState.Abandoned => step(RunState.Planned, RunState.Abandoned)
    }
    assert(b.state(entry.runId) == Some(state))
  }

  /** A seeded world: run A in `state`, and the caller's alternative target set (graph target
    * adv-graph-alt plus the profile index), valid and unused by any other run.
    */
  private final class Seeded(state: RunState) {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-alt", b)
    val alt: RunSetup =
      RunSetup(
        runA,
        g,
        Vector(1, 2),
        Vector(VectorPlanPart(profileSpec, profileDocs(runA, 0 until 3)))
      )
    seed(b, alt.entry, state)
    val targetsKey: ItemKey = g.coordinator.targetsKey(runA)
    def targetsItem: Option[Item] =
      b.tbl.getItem(tableNames(LogicalTable.RunLedger), targetsKey).toOption.flatten
    assert(targetsItem.isEmpty)
    assert(b.log.all.isEmpty, "seeding must not pass through the spies")

    def executeAlt(token: String): (GuardedRunReport, Vector[Call]) =
      traced(
        b,
        "seeded " + state.wire +
          (if (targetsItem.isDefined) ", recorded matching TARGETS" else ", no TARGETS") +
          ": A execute, token " + token
      )(
        g.coordinator.exec(alt.entry, alt.stages(b), token)
      )

    /** The guard, read-only over the raw ports, on the alternative plan: would it pass? */
    /** The v2 pins the alternative set would record (actual binding digest, observed etag). */
    def altPins: Vector[BindingPin] =
      alt.parts.map { p =>
        val ref = IndexBinding.ref(zones, VectorBucket, p.spec.indexName)
        val o = b.objects.get(ref).toOption.flatten.getOrElse(fail("no binding at " + ref))
        BindingPin(
          VectorBucket,
          p.spec.indexName,
          IndexBinding.relativeKey(VectorBucket, p.spec.indexName),
          o.content.checksum,
          o.etag
        )
      }

    /** WO-7C-4: the STRICT guard, read-only over the raw ports, on the alternative plan. */
    def guardControl(): PreWriteOutcome =
      new PreWriteGuard(g.neptune, b.vectorStore, b.objects, zones, VectorBucket)
        .checkProvisioned(
          PreWritePlan(runA, Some(alt.input), alt.parts),
          alt.parts.map { p =>
            p.spec.indexName -> ProvisionedTarget(
              AdversarialProvisioning.binding(p.spec, VectorBucket),
              altPins.find(_.indexName == p.spec.indexName).get.sha256
            )
          }.toMap
        )

    /** Lock items held for run A under a legacy token, seeded raw before observation. */
    def seedLegacyLocks(): Unit = {
      val r = new LoadLocks(b.tbl, tableNames, b.time.retrier, b.time.clock)
        .acquire(runA, "legacy-1", alt.resources)
      assert(r.acquired, r)
    }
  }

  private def assertNothingButLedgerReattempts(r: GuardedRunReport, slice: Vector[Call]): Unit = {
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer == 0, t)
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0), slice)
    assert(slice.forall(c => !c.target.startsWith("LOCK#")), "a lock item was touched")
    assert(slice.forall(c => !GuardPortOps(c.op)), "the guard ran")
    assert(r.writes.stageDispatches == 0)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty, r)
    assert(r.pointer.isEmpty && r.release.isEmpty && r.targets.isEmpty, r)
  }

  test(
    "T5 seeded PLANNED without TARGETS: execute initializes TARGETS create-only, then proceeds"
  ) {
    val s = new Seeded(RunState.Planned)
    import s.*
    val (r, slice) = executeAlt("a-1")
    assert(r.targets.map(_.outcome) == Some(ItemOutcome.Created), r.targets)
    assert(targetsItem.isDefined)
    assert(r.recordedTargets.toSet == alt.resources.toSet)
    val split = coordSplit(slice)
    assert(split.targets == 1, split)
    val targetsAt = firstIndex(slice)(c => c.isWrite && c.target.endsWith("| TARGETS"))
    val firstLock = firstIndex(slice)(isLockWrite)
    assert(0 <= targetsAt && targetsAt < firstLock, (targetsAt, firstLock))
    assert(r.acquire.exists(_.acquired) && r.guard.exists(_.passed))
    assertGuardBeforeData(r, slice)
    assert(r.outcome == GuardedRunOutcome.Published, r)
    accounting(r, slice)
    free(b, alt.resources)
    info(render(b.log.all, names) + "\n  outcome: " + r.outcome)
  }

  private def nonterminalRefused(state: RunState): Unit = {
    // Control 1: the same seeded state WITH a recorded matching TARGETS item proceeds, so the
    // alternative set is valid and would pass the guard if adopted.
    val c = new Seeded(state)
    assert(
      c.b.tbl.putItem(
        tableNames(LogicalTable.RunLedger),
        // WO-7C-4 (E6): a nonterminal resume needs run-targets-v2 with the binding pins.
        c.g.coordinator
          .targetsItemV2(runA, AdversarialProvisioning.Release, c.alt.resources, c.altPins),
        Condition.AttributeNotExists(KeySchema.PartitionKey)
      ) == Right(WriteAck.Applied)
    )
    val (cr, cslice) = c.executeAlt("c-1")
    assert(cr.acquire.exists(_.acquired), cr)
    assert(cr.guard.exists(_.passed), cr.guard)
    assert(cr.outcome == GuardedRunOutcome.Published, cr.outcome)
    assert(coordSplit(cslice).targets == 0)

    // The refusal: no TARGETS item, the same alternative set.
    val s = new Seeded(state)
    import s.*
    val (r, slice) = executeAlt("a-1")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(_) => ()
      case other => fail(state.wire + ": expected TargetsRefused, got " + other)
    }
    assertNothingButLedgerReattempts(r, slice)
    assert(b.state(runA) == Some(state))
    assert(b.stageStates(runA).values.forall(_ == StageState.Pending))
    assert(targetsItem.isEmpty, "a TARGETS item was created")
    alt.resources.foreach(res => assert(b.lockHolder(res).isEmpty, res))
    assert(b.pointer(runA).isEmpty)
    assert(b.stageCalls.values.sum == 0)
    assert(g.neptune.jobHistory.isEmpty)
    // Control 2: the guard, read-only, would pass the alternative plan in this very world.
    assert(guardControl().passed)
    info(
      "control (recorded matching TARGETS):\n" + render(c.b.log.all, names) +
        "\nrefusal:\n" + render(b.log.all, names) + "\n  outcome: " + r.outcome
    )
  }

  test("T5 seeded LOADING without TARGETS: a valid alternative set is refused, nothing written") {
    nonterminalRefused(RunState.Loading)
  }

  test("T5 seeded FAILED without TARGETS: a valid alternative set is refused, nothing written") {
    nonterminalRefused(RunState.Failed)
  }

  test("T5 seeded VALIDATING without TARGETS: refused, nothing written") {
    val s = new Seeded(RunState.Validating)
    import s.*
    val (r, slice) = executeAlt("a-1")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(_) => ()
      case other                               => fail("expected TargetsRefused, got " + other)
    }
    assertNothingButLedgerReattempts(r, slice)
    assert(b.state(runA) == Some(RunState.Validating))
    assert(targetsItem.isEmpty)
    assert(b.pointer(runA).isEmpty)
    info(render(b.log.all, names) + "\n  outcome: " + r.outcome)
  }

  test(
    "T5 seeded PUBLISHED without TARGETS: pointer completed, zero lock writes, no caller release"
  ) {
    val s = new Seeded(RunState.Published)
    import s.*
    seedLegacyLocks()
    val (r, slice) = executeAlt("a-1")
    assert(r.outcome == GuardedRunOutcome.Published, r)
    val t = accounting(r, slice)
    // Pointer attempts and lock writes reported separately.
    assert(t.pointer == 1 && t.stageData == 0, t)
    assert(r.pointer.map(_.outcome) == Some(ItemOutcome.Created))
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0), slice)
    assert(slice.forall(c => !c.target.startsWith("LOCK#")), "a lock item was touched")
    assert(r.release.isEmpty && r.recordedTargets.isEmpty, r)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    assert(r.writes.stageDispatches == 0)
    // The caller's set was never used to release: the run's legacy locks are untouched.
    held(b, alt.resources, "legacy-1", runA)
    assert(targetsItem.isEmpty)
    assert(b.pointer(runA) == Some(b.publisher.pointerBytes(alt.entry)))
    assert(b.state(runA) == Some(RunState.Published))
    info(
      render(b.log.all, names) + "\n  pointer attempts=" + t.pointer + ", lock writes=" +
        coordSplit(slice).locks + ", notes: " + r.notes
    )
  }

  test("T5 seeded ABANDONED without TARGETS: no pointer write and no lock write") {
    val s = new Seeded(RunState.Abandoned)
    import s.*
    seedLegacyLocks()
    val (r, slice) = executeAlt("a-1")
    assert(r.outcome == GuardedRunOutcome.Abandoned, r)
    assertNothingButLedgerReattempts(r, slice)
    held(b, alt.resources, "legacy-1", runA)
    assert(targetsItem.isEmpty)
    assert(b.pointer(runA).isEmpty)
    assert(b.state(runA) == Some(RunState.Abandoned))
    info(render(b.log.all, names) + "\n  notes: " + r.notes)
  }

  // ---- post-PUBLISHED pointer recovery -------------------------------------------------------

  /** A run that crashed after PUBLISHED and before its pointer was created. */
  private def publishedWithoutPointer(): (GuardedBackends, GraphTargetWorld, RunSetup) = {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-a", b)
    val a =
      RunSetup(runA, g, Vector(1, 2), Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5))))
    b.objectFaults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    crashed(b, "A execute, token a-1 (crash at the pointer write)")(
      g.coordinator.exec(a.entry, a.stages(b), "a-1")
    )
    b.objectFaults.clear()
    assert(b.state(runA) == Some(RunState.Published))
    assert(b.pointer(runA).isEmpty)
    assert(!ok(g.coordinator.isPublished(runA)))
    held(b, a.resources, "a-1", runA)
    (b, g, a)
  }

  test("pointer recovery: a crash after PUBLISHED is completed by execute with zero dispatches") {
    val (b, g, a) = publishedWithoutPointer()
    val dataBefore = b.objects.snapshot
    val (r, slice) =
      traced(b, "A recovery, fresh token a-2")(g.coordinator.exec(a.entry, a.stages(b), "a-2"))
    assert(r.outcome == GuardedRunOutcome.Published, r)
    assert(r.ledgerPath == Vector(RunState.Published))
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    assert(r.writes.stageDispatches == 0)
    assert(r.pointer.map(_.outcome) == Some(ItemOutcome.Created))
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer == 1, t) // exactly the one pointer write
    // Ledger create-only re-attempts and one release write per residual lock; no acquire.
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, a.resources.size))
    assert(slice.filter(isLockWrite).forall(_.op == "ddb.updateItem"))
    assert(slice.forall(c => !GuardPortOps(c.op)))
    assert(b.objects.snapshot.filterNot(_._1 == b.pointerRef(runA)) == dataBefore)
    assert(b.pointer(runA) == Some(b.publisher.pointerBytes(a.entry)))
    assert(ok(g.coordinator.isPublished(runA)))
    free(b, a.resources)
    info(render(b.log.all, names))
  }

  test("pointer recovery: a matching existing pointer is success with no new data write") {
    val b = new GuardedBackends
    val g = new GraphTargetWorld("adv-graph-a", b)
    val a =
      RunSetup(runA, g, Vector(1, 2), Vector(VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5))))
    val (first, _) =
      traced(b, "A execute, token a-1")(g.coordinator.exec(a.entry, a.stages(b), "a-1"))
    assert(first.published)
    val before = b.objects.snapshot
    val (r, slice) =
      traced(b, "A replay, fresh token a-2 (pointer exists and matches)")(
        g.coordinator.exec(a.entry, a.stages(b), "a-2")
      )
    assert(r.outcome == GuardedRunOutcome.Published, r)
    assert(r.pointer.map(_.outcome) == Some(ItemOutcome.Unchanged))
    assert(r.writes.stageDispatches == 0)
    // One create-only pointer attempt, nothing written; ledger re-attempts only; no lock write.
    assert(accounting(r, slice) == Tally(LedgerCreatePuts, 0, 1))
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0))
    assert(b.objects.snapshot == before)
    assert(ok(g.coordinator.isPublished(runA)))
    info(render(b.log.all, names))
  }

  test(
    "pointer recovery: a conflicting existing pointer is reported, never success, never replaced"
  ) {
    val (b, g, a) = publishedWithoutPointer()
    val forged = ByteContent.utf8("{\"forged\":true}\n")
    b.objects.replaceOutOfBand(b.pointerRef(runA), forged)
    val (r, slice) =
      traced(b, "A recovery, fresh token a-2 (conflicting pointer)")(
        g.coordinator.exec(a.entry, a.stages(b), "a-2")
      )
    r.outcome match {
      case GuardedRunOutcome.NotPublished(reasons) =>
        assert(reasons.exists(_.contains("conflict")), reasons)
      case other => fail("a conflicting pointer was reported as " + other)
    }
    assert(!r.published)
    assert(r.pointer.exists(p => isRejected(p.outcome)), r.pointer)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.dispatch.isEmpty)
    assert(r.writes.stageDispatches == 0)
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer == 1, t)
    assert(b.pointer(runA) == Some(forged))
    assert(!ok(g.coordinator.isPublished(runA)))
    info(render(b.log.all, names) + "\n  release: " + r.release + "\n  outcome: " + r.outcome)
  }

  test("pointer recovery: an unresolved pointer write outcome is reported, never success") {
    val (b, g, a) = publishedWithoutPointer()
    b.objectFaults.inject("s3.put", Fault.FailBefore(FailureClass.Transient), times = 50)(
      _.endsWith("/_PUBLISHED.json")
    )
    val (r, slice) =
      traced(b, "A recovery, fresh token a-2 (pointer write keeps failing)")(
        g.coordinator.exec(a.entry, a.stages(b), "a-2")
      )
    r.outcome match {
      case GuardedRunOutcome.NotPublished(reasons) =>
        assert(reasons.exists(_.contains("unresolved")), reasons)
      case other => fail("an unresolved pointer write was reported as " + other)
    }
    assert(r.pointer.exists(p => isFailed(p.outcome)), r.pointer)
    assert(r.writes.stageDispatches == 0)
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.pointer >= 1, t)
    assert(b.pointer(runA).isEmpty)
    assert(!ok(g.coordinator.isPublished(runA)))
    info(render(b.log.all, names) + "\n  outcome: " + r.outcome)
  }
}
