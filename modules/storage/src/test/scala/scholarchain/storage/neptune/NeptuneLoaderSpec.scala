package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.*

/** Bounded local loads of the fixture graph. Every load uses a FRESH loader over retained fake
  * state (staging store and graph), so idempotency comes from the backend.
  */
class NeptuneLoaderSpec extends AnyFunSuite {

  private final case class Backend(objects: InMemoryObjectStore, graph: InMemoryNeptune)

  private def backend(): Backend = {
    val objects = new InMemoryObjectStore
    Backend(objects, new InMemoryNeptune(objects))
  }

  private def loader(b: Backend, maxAttempts: Int = 4) =
    new NeptuneGraphLoader(
      b.objects,
      TestSupport.zones,
      b.graph,
      b.graph,
      TestSupport.timing(maxAttempts = maxAttempts).retrier
    )

  private def state(b: Backend) = (b.graph.allNodes, b.graph.allRelationships)

  test(
    "a clean load stages ten files and a manifest, loads 14 nodes and 17 relationships, and verifies"
  ) {
    val b = backend()
    val r = loader(b).load(G.neptuneInput())
    assert(r.loaded, r.state)
    assert(r.counts == WriteCounts(10, 0, 0, 0, 0))
    assert(WriteCounts.of(r.staged) == WriteCounts(11, 0, 0, 0, 0))
    assert(b.graph.allNodes.size == G.NodeCount)
    assert(b.graph.allRelationships.size == G.RelationshipCount)
    assert(r.jobs.size == 1 && r.jobs.head.inserted == 31 && r.jobs.head.identical == 0)
    assert(r.manifest.get.parameters == LoaderParameters.Default)
  }

  test("an identical repeat with a fresh loader skips every file and changes nothing") {
    val b = backend()
    loader(b).load(G.neptuneInput())
    val before = state(b)
    val again = loader(b).load(G.neptuneInput())
    assert(again.loaded)
    assert(again.counts == WriteCounts(0, 10, 0, 0, 0))
    assert(WriteCounts.of(again.staged) == WriteCounts(0, 11, 0, 0, 0))
    assert(state(b) == before)
    assert(again.jobs.head.inserted == 0)
  }

  test(
    "an interrupted load keeps what it loaded; a fresh loader resumes it; a replay is unchanged"
  ) {
    val b = backend()
    b.graph.faults.crashAfterPersists(16)
    assertThrows[SimulatedCrash](loader(b).load(G.neptuneInput()))
    assert(b.graph.allNodes.size == 14 && b.graph.allRelationships.size == 2)
    assert(b.graph.loadedFileRefs.size == 5)
    b.graph.faults.clear()
    val recovery = loader(b).load(G.neptuneInput())
    assert(recovery.loaded, recovery.state)
    assert(recovery.counts == WriteCounts(5, 5, 0, 0, 0))
    assert(
      recovery.jobs.head.identical == 2,
      "the two AUTHORED rows loaded before the crash are no-ops"
    )
    val replay = loader(b).load(G.neptuneInput())
    assert(replay.counts == WriteCounts(0, 10, 0, 0, 0))
    val clean = backend()
    loader(clean).load(G.neptuneInput())
    assert(state(b) == state(clean))
  }

  test("a lost acknowledgement of a persisted load is retried and resolved from backend state") {
    val b = backend()
    b.graph.faults.inject("neptune.start", Fault.LoseAcknowledgement)()
    val r = loader(b).load(G.neptuneInput())
    assert(r.loaded)
    assert(r.jobAttempts == 2)
    assert(r.counts == WriteCounts(0, 10, 0, 1, 0))
    assert(b.graph.jobHistory.size == 2)
    assert(b.graph.jobHistory(1).files.forall(_._2 == FileLoadResult.SkippedAlreadyLoaded))
    assert(b.graph.allRelationships.size == G.RelationshipCount)
  }

  test("a transient file failure fails the job; the RESUME resubmission loads only what is left") {
    val b = backend()
    b.graph.faults.inject("neptune.file", Fault.FailBefore(FailureClass.Transient))(
      _.endsWith("relationships-COAUTHORED_WITH.csv")
    )
    val r = loader(b).load(G.neptuneInput())
    assert(r.loaded)
    assert(r.counts == WriteCounts(10, 0, 0, 1, 0))
    assert(b.graph.jobHistory.size == 2)
    assert(b.graph.jobHistory(1).files.count(_._2 == FileLoadResult.SkippedAlreadyLoaded) == 6)
  }

  test("transient failures past the attempt bound leave the load failed and unverified") {
    val b = backend()
    b.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.Throttled), times = 10)()
    val r = loader(b, maxAttempts = 3).load(G.neptuneInput())
    assert(!r.loaded)
    assert(r.counts == WriteCounts(0, 0, 0, 2, 10))
    assert(b.graph.allNodes.isEmpty)
  }

  test("conflicting content under existing IDs is detected and never replaces stored values") {
    val b = backend()
    loader(b).load(G.neptuneInput())
    val before = state(b)
    // A second run over the same graph: every element carries another runId.
    val run2 = RunId
      .format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-2")).take(RunId.ByteLength))
      .toOption
      .get
    val r = loader(b).load(G.neptuneInput(run2))
    assert(!r.loaded)
    assert(r.counts.rejected == 10)
    assert(r.jobs.head.state.isInstanceOf[JobState.Failed])
    assert(r.files.head._2.isInstanceOf[ItemOutcome.Rejected])
    assert(state(b) == before)
  }

  test("different bytes under the same run's staging key block the load before any job starts") {
    val b = backend()
    val input = G.neptuneInput()
    val l = loader(b)
    val key = l.fileRelativeKey(input, "nodes-Work.csv")
    b.objects.putIfAbsent(
      ArtifactKeys.ref(TestSupport.zones, LogicalZone.Graph, key),
      ByteContent.utf8("tampered\r\n")
    )
    val r = l.load(input)
    assert(!r.loaded)
    assert(r.jobs.isEmpty && b.graph.jobHistory.isEmpty)
    assert(r.counts.rejected == 10)
    assert(r.staged.exists(_.outcome.isInstanceOf[ItemOutcome.Rejected]))
  }

  test("an invalid load stages nothing") {
    val b = backend()
    val input = G.neptuneInput()
    val wrongCounts = input.copy(counts =
      SuppliedGraphCounts.create(4L, 3L, 6L, 1L, 1L, 1L, Vector(F.edge.edgeId -> 2L)).toOption.get
    )
    val r = loader(b).load(wrongCounts)
    assert(!r.loaded)
    assert(b.objects.putCallCount == 0 && b.graph.jobHistory.isEmpty)
  }

  test("replays never duplicate a relationship or accumulate an edge weight") {
    val b = backend()
    (1 to 3).foreach(_ => loader(b).load(G.neptuneInput()))
    val coauthor = b.graph.allRelationships.filter(_.relType == "COAUTHORED_WITH")
    assert(coauthor.size == 1)
    assert(coauthor.head.properties("jointPublicationCount").text == "2")
    assert(b.graph.allRelationships.map(_.id).distinct.size == G.RelationshipCount)
  }

  test(
    "the edge's evidence pointer resolves through the published S3 run to its supporting works"
  ) {
    val b = backend()
    val published = new S3RunPublisher(b.objects, TestSupport.zones, TestSupport.timing().retrier)
      .publish(F.plan())
    assert(published.published)
    assert(loader(b).load(G.neptuneInput()).loaded)
    val rel = b.graph.relationship(F.edge.edgeId.value).toOption.flatten.get
    val pointer = rel.properties("supportingWorksPointer").text
    assert(pointer == F.edge.supportingWorksPointer.get)
    val reader = new S3RunReader(b.objects, TestSupport.zones)
    val works =
      reader.open(F.runId).flatMap(run => reader.resolveSupportingWorks(run, F.edge)).toOption.get
    assert(works == Vector(F.workId(F.work1), F.workId(F.work2)))
    works.foreach { w =>
      assert(b.graph.node(w.value).toOption.flatten.exists(_.label == "Work"))
      val authors = b.graph.allRelationships
        .filter(r => r.relType == "AUTHORED" && r.end == w.value)
        .map(_.start)
        .toSet
      assert(authors.contains(rel.start) && authors.contains(rel.end))
    }
  }

  test("the fake refuses loader options it does not model") {
    val b = backend()
    val src = ObjectRef("local-fixture-bucket", "zone-graph/x")
    Vector(
      LoaderParameters.Default.copy(mode = LoadMode.Auto),
      LoaderParameters.Default.copy(failOnError = false),
      LoaderParameters.Default.copy(updateSingleCardinalityProperties = true),
      LoaderParameters.Default.copy(userProvidedEdgeIds = false)
    ).foreach(p =>
      assert(b.graph.startLoad(src, p).left.toOption.exists(!_.failureClass.retryable))
    )
  }
}
