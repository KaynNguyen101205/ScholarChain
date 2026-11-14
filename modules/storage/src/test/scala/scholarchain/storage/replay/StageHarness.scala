package scholarchain.storage.replay

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.Provisioning
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** Retained fake backends of all four stores. They outlive every loader instance. */
final class Backends(vectorMode: IndexMode = IndexMode.Classic) {
  val objects = new InMemoryObjectStore
  val graph = new InMemoryNeptune(objects)
  val vectors = new InMemoryVectorStore(vectorMode)
  val tables: InMemoryTables = TestSupport.freshTables()

  /** The one graph target of these backends, bound to the fake graph's loader and read ports. */
  lazy val graphPorts: GraphTargetPorts =
    new GraphTargetPorts(LoadResource.GraphTarget(StageHarness.GraphTargetId), graph, graph)

  private var tokens = 0

  /** A fresh attempt token per live invocation (LoadLocks L1). */
  def nextToken(): String = synchronized {
    tokens += 1
    "harness-attempt-" + tokens
  }
}

/** Fixture stage loaders and backend observers. Every loader is built FRESH per call, with a fresh
  * fake clock and retrier, so no state survives between calls except the backends.
  */
object StageHarness {

  val zones: ZoneMap = TestSupport.zones
  private def timing = TestSupport.timing()

  def reader(b: Backends) = new S3RunReader(b.objects, zones)

  // ---- S3 ------------------------------------------------------------------------------------

  def loadS3(b: Backends): PublicationReport =
    new S3RunPublisher(b.objects, zones, timing.retrier).publish(F.plan())

  final class S3Stage(b: Backends) extends PlannedStageLoader {
    val store: StoreKind = StoreKind.S3
    def guardInput: GuardInput =
      GuardInput.NotGraphOrVector("S3 run artifacts: create-only objects, not graph or vectors")
    def loadAndVerify(): StageResult = {
      val r = loadS3(b)
      val opened = reader(b).open(F.runId)
      StageResult(
        r.published && opened.isRight,
        r.counts,
        r.state match {
          case PublicationState.NotPublished(rs) => rs
          case _                                 => opened.left.toOption.toVector
        }
      )
    }

    /** Opens the run through its completion pointer and manifest, then reads every manifest
      * artifact and checks its checksum. Reads only.
      */
    def verifyPresent(): PresenceResult = s3Present(b)
  }

  def s3Present(b: Backends): PresenceResult =
    reader(b).open(F.runId) match {
      case Left(m)    => PresenceResult.of(Vector("S3 run not open: " + m))
      case Right(run) =>
        PresenceResult.of(run.manifest.artifacts.flatMap { a =>
          b.objects.get(ArtifactKeys.ref(zones, a.zone, a.relativeKey)) match {
            case Left(f)        => Vector("read " + a.relativeKey + " failed: " + f)
            case Right(None)    => Vector(a.relativeKey + " is missing")
            case Right(Some(o)) =>
              Option
                .when(o.content.checksum != a.contentChecksum)(a.relativeKey + " checksum differs")
                .toVector
          }
        })
    }

  // ---- Neptune -------------------------------------------------------------------------------

  def loadNeptune(b: Backends): NeptuneLoadReport = {
    val t = timing
    new NeptuneGraphLoader(b.objects, zones, b.graph, b.graph, t.retrier).load(G.neptuneInput())
  }

  val GraphTargetId = "local-fixture-graph"

  /** The production NEPTUNE stage over the fixture input, bound to the backends' graph target. */
  def graphStage(b: Backends, input: NeptuneLoadInput = G.neptuneInput()): GraphStage =
    new GraphStage(b.graphPorts, b.objects, zones, timing.retrier, input)

  // ---- DynamoDB ------------------------------------------------------------------------------

  final case class DynamoStores(
      links: EntityLinkCacheStore,
      registry: ArtifactRegistryStore,
      bundles: EvidenceBundleStore
  )

  def dynamoStores(b: Backends): DynamoStores = {
    val t = timing
    DynamoStores(
      new EntityLinkCacheStore(b.tables, TestSupport.tableNames, t.retrier, t.clock),
      new ArtifactRegistryStore(b.tables, TestSupport.tableNames, t.retrier, t.clock),
      new EvidenceBundleStore(b.tables, TestSupport.tableNames, t.retrier, t.clock)
    )
  }

  lazy val linkEntries: Vector[EntityLinkEntry] =
    F.authorships.map(a => EntityLinkEntry.fromAuthorship(a).toOption.get)

  /** The registry entries the fixture run yields, computed from the plan alone, with no store. */
  lazy val registryEntries: Vector[ArtifactRegistryEntry] = {
    val manifest = F.plan().manifest.toOption.get
    val key = ArtifactKeys.manifestRelativeKey(F.runId)
    val pointer =
      CompletionPointer(F.runId, key, manifest.bytes.checksum, manifest.artifacts.size.toLong)
    ArtifactRegistryEntry.fromPublishedRun(PublishedRun(pointer, manifest)).toOption.get
  }

  /** 6 entity links, then 6 registry entries of the published run, then 1 evidence bundle. */
  def loadDynamo(b: Backends): Either[String, Vector[ItemResult]] = {
    val s = dynamoStores(b)
    reader(b).open(F.runId).flatMap { run =>
      val links = linkEntries.map(s.links.put)
      s.registry.registerRun(run).map(reg => links ++ reg :+ s.bundles.put(F.bundle))
    }
  }

  /** Reads every expected item back and checks it decodes to the expected record. */
  def dynamoReadable(b: Backends): Int = {
    val s = dynamoStores(b)
    linkEntries.count(e => s.links.get(e.mentionId, e.policyVersion) == Right(Some(e))) +
      registryEntries.count(e => s.registry.get(e.artifactId, e.runId) == Right(Some(e))) +
      (if (s.bundles.get(F.queryId, F.bundle.bundleId) == Right(Some(F.bundle))) 1 else 0)
  }

  val DynamoItemCount = 13

  final class DynamoStage(b: Backends) extends PlannedStageLoader {
    val store: StoreKind = StoreKind.DynamoDb
    def guardInput: GuardInput =
      GuardInput.NotGraphOrVector(
        "DynamoDB runtime items: conditional writes, not graph or vectors"
      )
    def loadAndVerify(): StageResult =
      loadDynamo(b) match {
        case Left(m)        => StageResult(false, WriteCounts.zero, Vector(m))
        case Right(results) =>
          val readable = dynamoReadable(b)
          StageResult(
            results.forall(_.outcome.succeeded) && readable == DynamoItemCount,
            WriteCounts.of(results),
            results.collect { case r if !r.outcome.succeeded => r.toString }
          )
      }

    /** Reads every expected item back and checks it decodes to the expected record. */
    def verifyPresent(): PresenceResult = {
      val readable = dynamoReadable(b)
      PresenceResult.of(
        Option
          .when(readable != DynamoItemCount)(
            readable + "/" + DynamoItemCount + " DynamoDB items readable and valid"
          )
          .toVector
      )
    }
  }

  // ---- S3 Vectors ----------------------------------------------------------------------------

  def vectorLoader(b: Backends): VectorLoader =
    new VectorLoader(b.vectors, b.objects, zones, G.VectorBucket, timing.retrier)

  /** TEST-ONLY provisioning (P12/P14 stand-in) of the three replay indexes and their bindings v2,
    * through the raw ports. Idempotent.
    */
  def provisionVectors(b: Backends): Unit =
    G.replayLoads.foreach { case (spec, _) =>
      Provisioning.provision(b.vectors, b.objects, zones, spec)
    }

  /** The replay load through the consume-only loader, after test provisioning. */
  def loadVectors(b: Backends): Vector[VectorLoadReport] = {
    provisionVectors(b)
    G.replayLoads.map { case (spec, docs) =>
      vectorLoader(b).load(spec, docs, Some(Provisioning.binding(spec)))
    }
  }

  lazy val expectedVectors: Vector[(String, VectorRecord)] = {
    val b = new Backends
    G.replayLoads.flatMap { case (spec, docs) =>
      docs.map(d => spec.indexName -> vectorLoader(b).record(spec, d).toOption.get)
    }
  }

  /** Vectors stored identically to the expected records whose text resolves by hash. */
  def vectorsResolvable(b: Backends): Int = {
    val l = vectorLoader(b)
    expectedVectors.count { case (index, r) =>
      b.vectors
        .getVectors(G.VectorBucket, index, Vector(r.key))
        .toOption
        .flatMap(_.headOption) match {
        case Some(s) => s.contentHash == r.contentHash && l.resolveText(s).isRight
        case None    => false
      }
    }
  }

  lazy val vectorParts: Vector[VectorPlanPart] =
    G.replayLoads.map { case (spec, docs) => VectorPlanPart(spec, docs) }

  /** The production S3_VECTORS stage over the replay load, in the backends' vector bucket, for the
    * fixture release, with the fixture binding declaration of every part.
    */
  def vectorStage(b: Backends, parts: Vector[VectorPlanPart] = vectorParts): VectorStage =
    new VectorStage(
      b.vectors,
      b.objects,
      zones,
      G.VectorBucket,
      timing.retrier,
      Provisioning.ReleaseId,
      parts,
      Provisioning.declarations(parts.map(_.spec))
    )

  def stages(b: Backends): Vector[PlannedStageLoader] =
    Vector(new S3Stage(b), graphStage(b), new DynamoStage(b), vectorStage(b))

  // ---- the cross-store run --------------------------------------------------------------------

  lazy val ledgerEntry: RunLedgerEntry =
    RunLedgerEntry(
      F.runId,
      F.Snapshot,
      F.SchemaRevision,
      F.ResolutionPolicy,
      None,
      None,
      F.window,
      F.plan().manifest.toOption.get.bytes.checksum,
      Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.DynamoDb, StoreKind.S3Vectors)
    )

  def ledger(b: Backends): RunLedgerStore = {
    val t = timing
    new RunLedgerStore(b.tables, TestSupport.tableNames, t.retrier, t.clock)
  }

  /** The publisher, for its public run gate, pointer key and pointer bytes only. */
  def coordinator(b: Backends): CrossStorePublisher =
    new CrossStorePublisher(ledger(b), b.objects, zones, timing.retrier)

  /** The production whole-run entry point over the backends. */
  def guarded(b: Backends): GuardedRunCoordinator = {
    val t = timing
    new GuardedRunCoordinator(
      b.tables,
      TestSupport.tableNames,
      b.objects,
      zones,
      b.graphPorts,
      b.vectors,
      G.VectorBucket,
      t.retrier,
      t.clock
    )
  }

  /** One live invocation of `execute` with a fresh token, for the fixture release. The replay
    * indexes are provisioned first (test-only, idempotent, through the raw ports), as P12/P14 would
    * have done before a release run.
    */
  def execute(
      b: Backends,
      entry: RunLedgerEntry = ledgerEntry,
      stages: Option[Vector[PlannedStageLoader]] = None
  ): GuardedRunReport = {
    provisionVectors(b)
    guarded(b).execute(
      entry,
      stages.getOrElse(this.stages(b)),
      b.nextToken(),
      Provisioning.ReleaseId
    )
  }

  def ledgerStates(b: Backends): String = {
    val l = ledger(b)
    val run = l.read(F.runId).toOption.flatten.map(_.state.wire).getOrElse("<none>")
    val st = l.stages(F.runId).toOption.getOrElse(Vector.empty)
    val ordered = CrossStorePublisher.PublicationOrder.flatMap(s => st.find(_._1 == s))
    "run " + run + "; " + ordered.map { case (s, x) => s.wire + " " + x.wire }.mkString(", ")
  }

  // ---- evidence-pointer resolution ------------------------------------------------------------

  val expectedWorks: String = F.supportingWorks.workIds.map(_.value).mkString(",")

  def resolveEdge(b: Backends, edgeId: String): Either[String, Vector[WorkId]] = {
    val r = reader(b)
    for {
      run <- r.open(F.runId)
      bytes <- r.read(run, F.coauthorEdgesArtifact)
      text <- bytes.decodeUtf8
      edge <- text.linesIterator
        .filter(_.nonEmpty)
        .map(CoauthorEdge.read)
        .collectFirst { case Right(e) if e.edgeId.value == edgeId => e }
        .toRight("edge " + edgeId + " not in the published coauthor-edges artifact")
      works <- r.resolveSupportingWorks(run, edge)
    } yield works
  }

  def s3Evidence(b: Backends): String =
    resolveEdge(b, F.edge.edgeId.value).fold(_ => "unresolved", _.map(_.value).mkString(","))

  def neptuneEvidence(b: Backends): String =
    b.graph.relationship(F.edge.edgeId.value).toOption.flatten match {
      case None      => "unresolved"
      case Some(rel) =>
        val pointerOk =
          rel.properties.get("supportingWorksPointer").map(_.text) == F.edge.supportingWorksPointer
        resolveEdge(b, rel.id) match {
          case Right(works) if pointerOk =>
            val authored = works.forall { w =>
              val authors = b.graph.allRelationships
                .filter(r => r.relType == "AUTHORED" && r.end == w.value)
                .map(_.start)
                .toSet
              b.graph.node(w.value).toOption.flatten.exists(_.label == "Work") &&
              authors.contains(rel.start) && authors.contains(rel.end)
            }
            works.map(_.value).mkString(",") + (if (authored)
                                                  "; Work nodes AUTHORED by both endpoints"
                                                else "; NOT authored by both endpoints")
          case _ => "unresolved"
        }
    }

  def dynamoEvidence(b: Backends): String = {
    val s = dynamoStores(b)
    val resolved = for {
      entry <- s.registry
        .get(F.supportingWorksArtifact, F.runId)
        .flatMap(_.toRight("not registered"))
      obj <- b.objects
        .get(ArtifactKeys.ref(zones, entry.artifactId.zone, entry.relativeKey))
        .left
        .map(_.toString)
        .flatMap(_.toRight("object missing"))
      _ <- Either.cond(obj.content.checksum == entry.contentChecksum, (), "checksum mismatch")
      text <- obj.content.decodeUtf8
      set <- text.linesIterator
        .filter(_.nonEmpty)
        .map(SupportingWorks.read)
        .collectFirst { case Right(sw) if sw.edgeId == F.edge.edgeId => sw }
        .toRight("no set")
    } yield set.workIds
    resolved.fold(_ => "unresolved", _.map(_.value).mkString(","))
  }

  def vectorEvidence(b: Backends): String = {
    val (pathIndex, pathRecord) = expectedVectors.find(_._1 == "collaboration-path-v1").get
    b.vectors
      .getVectors(G.VectorBucket, pathIndex, Vector(pathRecord.key))
      .toOption
      .flatMap(_.headOption) match {
      case None    => "unresolved"
      case Some(v) =>
        v.metadata.get("edgeIds") match {
          case Some(MetaValue.StrList(Vector(edgeId))) =>
            resolveEdge(b, edgeId).fold(_ => "unresolved", _.map(_.value).mkString(","))
          case _ => "unresolved"
        }
    }
  }
}
