package scholarchain.storage.replay

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.replay.StageHarness as H
import scholarchain.storage.vectors.*

/** R1 F3: loaded data is visible in Neptune and S3 Vectors before the run is published. The gate by
  * run ID and the publication-gated vector query keep an unpublished run out of runtime results.
  */
class PublishedRunGateSpec extends AnyFunSuite {

  private val spec = G.spec(VectorIndexKind.ResearcherProfile)
  private val probe = G.profileAlpha.embedding

  /** One run through the production entry point `GuardedRunCoordinator.execute` (WO-7C-3). */
  private def publish(b: Backends): Option[GuardedRunReport] =
    try Some(H.execute(b))
    catch { case _: SimulatedCrash => None }

  private def raw(b: Backends): Vector[QueryMatch] =
    H.vectorLoader(b).query(spec, probe, 10, None).fold(e => fail(e.mkString("; ")), identity)

  private def gated(b: Backends): Vector[QueryMatch] =
    H.vectorLoader(b)
      .publishedQuery(spec, probe, 10, None, H.coordinator(b))
      .fold(e => fail(e.mkString("; ")), identity)

  test("a crash inside the S3_VECTORS stage leaves vectors visible but not published") {
    val b = new Backends
    b.vectors.faults.crashAfterPersists(1)
    assert(publish(b).isEmpty)
    b.vectors.faults.clear()
    assert(raw(b).nonEmpty, "the partially loaded vector is visible to an ungated query")
    assert(H.coordinator(b).isPublished(F.runId) == Right(false))
    assert(gated(b).isEmpty)
    assert(
      b.graph.relationship(F.edge.edgeId.value).toOption.flatten.isDefined,
      "the graph of the unpublished run is loaded and visible too"
    )
  }

  test("a run PUBLISHED in the ledger but without its pointer stays gated; the pointer opens it") {
    val b = new Backends
    b.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    assert(publish(b).isEmpty)
    b.objects.faults.clear()
    assert(H.ledgerStates(b).startsWith("run PUBLISHED"))
    assert(H.coordinator(b).isPublished(F.runId) == Right(false))
    assert(raw(b).size == 2 && gated(b).isEmpty)
    val recovered = publish(b)
    assert(recovered.exists(_.published))
    // Terminal replay: no stage dispatch, one pointer write, no fresh acquisition.
    assert(recovered.exists(r => r.writes.stageDispatches == 0 && r.writes.pointerWrites == 1))
    assert(recovered.exists(r => r.acquire.isEmpty && r.guard.isEmpty))
    assert(H.coordinator(b).isPublished(F.runId) == Right(true))
    assert(gated(b) == raw(b))
  }

  test("an unknown run is not published, and a gate that cannot answer fails the query") {
    val b = new Backends
    assert(publish(b).exists(_.published))
    val run2 = RunId
      .format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-2")).take(RunId.ByteLength))
      .toOption
      .get
    assert(H.coordinator(b).isPublished(run2) == Right(false))
    val failing = new PublishedRuns {
      def isPublished(runId: RunId): Either[String, Boolean] = Left("ledger unreadable")
    }
    val r = H.vectorLoader(b).publishedQuery(spec, probe, 10, None, failing)
    assert(r.left.toOption.exists(_.exists(_.contains("ledger unreadable"))), r)
    val onlyRun2 = new PublishedRuns {
      def isPublished(runId: RunId): Either[String, Boolean] = Right(runId == run2)
    }
    assert(H.vectorLoader(b).publishedQuery(spec, probe, 10, None, onlyRun2) == Right(Vector.empty))
  }
}
