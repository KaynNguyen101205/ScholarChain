package scholarchain.adversarial.storage

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*

// Work order T1 (Phase 7B), Part C.2: an independent check of finding N3, item B2 (order S2).
//
// Expectations come from phase-7b record 001 work item 3 ("Avoid duplicate resubmission where the
// current contract permits checking an existing job"; B1, a lookup after a lost startLoad
// acknowledgement, is NOT adopted) and STORAGE.md "Loader parameters, replay and recovery": a
// lost startLoad acknowledgement, a missing job and a terminal retryable job failure are retried
// by submitting RESUME again; a retryable failure reading the status of a returned job ID is
// retried by re-reading that ID, with no second job; one retry budget covers both.
//
// Submissions are counted twice, independently of the loader's report: by a test-local wrapper
// around the port (every startLoad and jobStatus call, in order) and by the fake's jobHistory.
// No helper of the module's own NeptuneLoaderSpec is used. Fake results are not evidence of
// Neptune's behavior. Owner of any production defect these expose: storage-engineer.
class NeptuneJobRecoveryAdversarialSpec extends AnyFunSuite {

  /** Records every port call in order, then forwards it. */
  private final class CountingLoaderPort(inner: NeptuneLoaderPort) extends NeptuneLoaderPort {
    val calls: ArrayBuffer[String] = ArrayBuffer.empty
    val startParameters: ArrayBuffer[LoaderParameters] = ArrayBuffer.empty
    val startResults: ArrayBuffer[Either[StoreFailure, String]] = ArrayBuffer.empty

    def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] = {
      calls += "start"
      startParameters += parameters
      val r = inner.startLoad(source, parameters)
      startResults += r
      r
    }

    def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] = {
      calls += "status " + jobId
      inner.jobStatus(jobId)
    }

    def starts: Int = calls.count(_ == "start")
    def statusReads: Vector[String] =
      calls.toVector.filter(_.startsWith("status ")).map(_.stripPrefix("status "))
  }

  private val run = runId("n3-recovery")
  private val win = window(2020, 2022)

  // Two works, so the load has three files: nodes-DatasetSnapshot.csv, nodes-Work.csv and
  // relationships-DERIVED_FROM.csv (STORAGE.md "Represented model": a Work derives from its
  // DatasetSnapshot). Files load in key order, node files first (STORAGE.md fake assumptions).
  private def input: NeptuneLoadInput = {
    def record(n: Int, year: Int): WorkRecord = {
      val recordId = "adv/n3/work-" + n
      ok(
        WorkRecord.create(
          ok(StableIds.workId(SourceType.Dblp, recordId)),
          SourceType.Dblp,
          recordId,
          "N3 Work " + n,
          "n3 work " + n,
          Some(year),
          None,
          None,
          None,
          None,
          Vector.empty,
          Vector.empty,
          None,
          ok(
            Provenance.create(
              "adv-n3-producer",
              Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, recordId))),
              None,
              run,
              Some(PolicyRevision),
              None,
              None,
              None
            )
          )
        )
      )
    }
    NeptuneLoadInput(
      run,
      SourceType.Dblp,
      Snapshot,
      SchemaRevision,
      PolicyRevision,
      win,
      GraphLoadInput(
        Vector.empty,
        Vector(record(1, 2020), record(2, 2021)),
        Vector.empty,
        Vector.empty,
        Vector.empty
      ),
      ok(SuppliedGraphCounts.create(0, 2, 0, 0, 0, 0, Vector.empty)),
      Vector.empty
    )
  }

  private val Files =
    Set("nodes-DatasetSnapshot.csv", "nodes-Work.csv", "relationships-DERIVED_FROM.csv")

  private final class Env(maxAttempts: Int = 4) {
    val objects = new InMemoryObjectStore()
    val faults = new FaultInjector
    val neptune = new InMemoryNeptune(objects, faults)
    val port = new CountingLoaderPort(neptune)
    val time: Timing = timing(maxAttempts = maxAttempts)
    def load(): NeptuneLoadReport =
      new NeptuneGraphLoader(objects, zones, port, neptune, time.retrier).load(input)
    // 2 Work nodes, 1 DatasetSnapshot node, 2 DERIVED_FROM relationships.
    def graphComplete: Boolean =
      neptune.allNodes.size == 3 && neptune.allRelationships.size == 2
  }

  private def fileNames(report: NeptuneLoadReport): Set[String] = report.files.map(_._1).toSet

  test("baseline: a clean load submits one job and reads its status once") {
    val env = new Env()
    val report = env.load()
    assert(report.loaded, report.state)
    assert(fileNames(report) == Files)
    assert(env.port.starts == 1 && env.neptune.jobHistory.size == 1)
    assert(env.port.calls.size == 2, env.port.calls)
    assert(report.counts == WriteCounts(3, 0, 0, 0, 0), report.counts)
  }

  test("N3 B2: a transient jobStatus failure on a known job ID causes no second startLoad") {
    val env = new Env()
    env.faults.inject("neptune.status", Fault.FailBefore(FailureClass.Transient))()
    val report = env.load()
    // Independent counts: one submission by the wrapper and by the fake's history.
    assert(env.port.starts == 1, env.port.calls)
    assert(env.neptune.jobHistory.size == 1, env.neptune.jobHistory.map(_.jobId))
    val id = env.port.startResults.head.toOption.get
    assert(env.port.calls.toVector == Vector("start", "status " + id, "status " + id))
    assert(report.loaded, report.state)
    assert(env.graphComplete)
    // The report agrees: 1 submission, 1 re-read, no resubmission, every file created once.
    assert(report.jobAttempts == 1 && report.statusRereads == 1, report)
    assert(report.counts == WriteCounts(3, 0, 0, 0, 0), report.counts)
    assert(env.time.sleeper.sleeps == Vector(100L))
  }

  test("N3 B2: lost and throttled status responses are re-read, still with a single job") {
    val env = new Env()
    env.faults.inject("neptune.status", Fault.LoseAcknowledgement)()
    env.faults.inject("neptune.status", Fault.FailBefore(FailureClass.Throttled))()
    val report = env.load()
    assert(env.port.starts == 1 && env.neptune.jobHistory.size == 1, env.port.calls)
    val id = env.port.startResults.head.toOption.get
    assert(env.port.statusReads == Vector(id, id, id))
    assert(report.loaded, report.state)
    assert(report.jobAttempts == 1 && report.statusRereads == 2, report)
    assert(report.counts.retried == 0, report.counts)
  }

  test("N3 B2: status failures for the whole budget never resubmit and end Failed (retryable)") {
    val env = new Env(maxAttempts = 4)
    env.faults.inject("neptune.status", Fault.FailBefore(FailureClass.Transient), times = 10)()
    val report = env.load()
    assert(env.port.starts == 1 && env.neptune.jobHistory.size == 1, env.port.calls)
    val id = env.port.startResults.head.toOption.get
    // One budget: 1 submission + 3 re-reads = 4 attempts = maxAttempts, 4 status reads.
    assert(env.port.statusReads == Vector.fill(4)(id))
    assert(report.jobAttempts + report.statusRereads == 4, report)
    assert(!report.loaded)
    assert(report.files.forall { case (_, o) => isFailed(o) }, report.files)
    assert(report.files.forall { case (_, o) => failure(o).failureClass.retryable }, report.files)
  }

  test("N3: a permanent jobStatus failure on a known job ID stops the load with one job") {
    val env = new Env()
    env.faults.inject("neptune.status", Fault.FailBefore(FailureClass.PermanentValidation))()
    val report = env.load()
    assert(env.port.starts == 1 && env.neptune.jobHistory.size == 1, env.port.calls)
    assert(env.port.statusReads.size == 1)
    assert(!report.loaded)
  }

  test("N3: a terminal retryable job failure still resubmits RESUME, which loads only the rest") {
    val env = new Env()
    env.faults.inject("neptune.file", Fault.FailBefore(FailureClass.Transient))(
      _.endsWith("/relationships-DERIVED_FROM.csv")
    )
    val report = env.load()
    assert(env.port.starts == 2, env.port.calls)
    assert(env.neptune.jobHistory.size == 2)
    assert(env.port.startParameters.forall(_.mode == LoadMode.Resume), env.port.startParameters)
    val history = env.neptune.jobHistory
    assert(history.size == 2, history.map(_.jobId))
    val (first, second) = (history(0), history(1))
    assert(first.state.isInstanceOf[JobState.Failed])
    assert(second.state == JobState.Completed)
    def named(s: LoadJobStatus, r: FileLoadResult): Set[String] =
      s.files.collect { case (n, x) if x == r => n }.toSet
    // The second job skips what the first loaded and loads only the failed file: no file twice.
    assert(
      named(first, FileLoadResult.Loaded) == Set("nodes-DatasetSnapshot.csv", "nodes-Work.csv")
    )
    assert(
      named(second, FileLoadResult.SkippedAlreadyLoaded) == named(first, FileLoadResult.Loaded)
    )
    assert(named(second, FileLoadResult.Loaded) == Set("relationships-DERIVED_FROM.csv"))
    assert(report.loaded, report.state)
    assert(env.graphComplete)
    assert(report.jobAttempts == 2 && report.statusRereads == 0, report)
    assert(report.counts.retried == 1, report.counts)
  }

  test("N3: a lost startLoad acknowledgement still resubmits RESUME (B1 is not adopted)") {
    val env = new Env()
    env.faults.inject("neptune.start", Fault.LoseAcknowledgement)()
    val report = env.load()
    assert(env.port.starts == 2, env.port.calls)
    assert(env.neptune.jobHistory.size == 2)
    assert(env.port.startResults.head.isLeft)
    // No job ID came back from the first submission, so no status read precedes the second.
    assert(env.port.calls.toVector.take(2) == Vector("start", "start"), env.port.calls)
    val history = env.neptune.jobHistory
    assert(history.size == 2, history.map(_.jobId))
    val (first, second) = (history(0), history(1))
    assert(first.files.forall(_._2 == FileLoadResult.Loaded), first.files)
    assert(second.files.forall(_._2 == FileLoadResult.SkippedAlreadyLoaded), second.files)
    assert(report.loaded, report.state)
    assert(report.jobAttempts == 2 && report.statusRereads == 0, report)
    assert(report.counts == WriteCounts(0, 3, 0, 1, 0), report.counts)
  }

  test("N3: a status failure, then a terminal retryable Failed, releases the ID and resubmits") {
    val env = new Env()
    env.faults.inject("neptune.file", Fault.FailBefore(FailureClass.Transient))(
      _.endsWith("/relationships-DERIVED_FROM.csv")
    )
    env.faults.inject("neptune.status", Fault.FailBefore(FailureClass.Transient))()
    val report = env.load()
    val ids = env.port.startResults.toVector.map(_.toOption.get)
    assert(ids.size == 2 && ids.distinct.size == 2, env.port.calls)
    assert(
      env.port.calls.toVector ==
        Vector("start", "status " + ids(0), "status " + ids(0), "start", "status " + ids(1))
    )
    assert(env.neptune.jobHistory.size == 2)
    assert(report.loaded, report.state)
    assert(report.jobAttempts == 2 && report.statusRereads == 1, report)
  }
}
