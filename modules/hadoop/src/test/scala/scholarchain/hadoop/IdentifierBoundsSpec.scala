package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.{Job, Mapper, Reducer}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import IdentifierTestSupport.*

// Test classes, top-level for Hadoop's reflection. Each sleep is finite.
class SlowJoinMapper extends Mapper[LongWritable, Text, Text, Text] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, Text]#Context
  ): Unit = Thread.sleep(30000L)
}

class ThrowingIndexReducer extends Reducer[Text, Text, NullWritable, Text] {
  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = throw new IllegalStateException("reducer failure on purpose")
}

// Every identifier-run bound (04 §4, 08 §3, 10 N5) at or past its limit, each with its typed
// outcome, the refusals of the parameters, and the INTEGRITY precedence of 10 N6. SYNTHETIC inputs.
class IdentifierBoundsSpec extends AnyFunSuite {

  private val o1 = orcid("000000021825009")

  private lazy val dblp = dblpRun(
    "bounds-dblp",
    dblpWork("conf/b/1", Vector("Ann A" -> Some(o1)), Vector("https://doi.org/10.5555/b1")),
    dblpWork("conf/b/2", Vector("Bob B" -> None), Vector("http://example.org/b2"))
  )

  private lazy val openAlex = sourceRun(
    "bounds-openalex",
    openAlexWork("W1", Some("10.5555/b1"), Vector(("Ann A", Some("A1"), Some(o1))))
  )

  private def upstreams = Vector(upstream(dblp), upstream(openAlex))

  private def refused(r: IdentifierRunResult, code: Option[String]): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(2)(r.outcome.exitCode)
    assertResult(code, r.detail)(r.refusal)
    assert(r.jobs.isEmpty, "no job ran")
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(!r.identifierPublished)
  }

  test("maxInputBytes: consumed upstream files above it are REFUSED INPUT_LIMIT_EXCEEDED") {
    val r = runIdentifier("b-bytes", upstreams, testBounds.copy(maxInputBytes = 1L))
    refused(r, Some(IdentifierPipeline.Refusal.InputLimitExceeded))
    assert(outcomeText(r).contains("\"refusalCode\":\"INPUT_LIMIT_EXCEEDED\""))
  }

  test("maxInputRecords: more lines are REFUSED RECORD_LIMIT_EXCEEDED, before any job") {
    refused(
      runIdentifier("b-records", upstreams, testBounds.copy(maxInputRecords = 2L)),
      Some(IdentifierPipeline.Refusal.RecordLimitExceeded)
    )
    val atLimit = runIdentifier("b-records-at", upstreams, testBounds.copy(maxInputRecords = 100L))
    assertResult(RunOutcome.Succeeded, atLimit.detail)(atLimit.outcome)
  }

  test("maxRecordBytes: a longer upstream line is REFUSED UPSTREAM_LINE_TOO_LARGE") {
    refused(
      runIdentifier("b-line", upstreams, testBounds.copy(maxRecordBytes = 16L)),
      Some(IdentifierPipeline.Refusal.UpstreamLineTooLarge)
    )
  }

  test("maxGroupBytes: an observation larger than it is BOUND_EXCEEDED MAX_GROUP_BYTES") {
    val r = runIdentifier("b-group-bytes", upstreams, testBounds.copy(maxGroupBytes = 16L))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.startsWith("MAX_GROUP_BYTES"), r.detail)
    assertResult(None)(r.failureReason)
    assert(openIdentifier(r).isLeft)
  }

  test("maxWorkDirBytes: a run directory above it is BOUND_EXCEEDED, and nothing is committed") {
    val r = runIdentifier("b-workdir", upstreams, testBounds.copy(maxWorkDirBytes = 4096L))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(!Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft)
  }

  test("deadline: a job past it is TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED, never committed") {
    val seams = IdentifierSeams.production.copy(customize =
      (job: String, hadoop: Job) =>
        if (job == IdentifierJobNames.Join) hadoop.setMapperClass(classOf[SlowJoinMapper])
    )
    val r = runIdentifier("b-deadline", upstreams, testBounds.copy(deadline = 4.seconds), seams)
    assert(
      Set(RunOutcome.TimedOut, RunOutcome.TimedOutKillUnconfirmed).contains(r.outcome),
      r.detail
    )
    assert(r.killStates.contains(KillState.KillRequested))
    assert(!Files.exists(committed(r)))
  }

  test("parameters are refused before anything is written") {
    val root = PipelineTestSupport.freshRoot("b-params")
    def run(p: IdentifierRunParams) = IdentifierPipeline.run(p)
    val base = params(root, upstreams)
    val cases = Vector(
      base.copy(bounds = testBounds.copy(maxGroupObservations = 1)) -> None,
      base.copy(bounds = testBounds.copy(maxObservationsPerRecord = 0)) -> None,
      base.copy(snapshot = "bad label") -> None,
      base.copy(reducers = 0) -> None,
      base.copy(upstreams = Vector.empty) -> Some(IdentifierPipeline.Refusal.UpstreamSetInvalid),
      base.copy(upstreams = Vector(upstream(dblp), upstream(dblp))) ->
        Some(IdentifierPipeline.Refusal.UpstreamSetInvalid),
      base.copy(upstreams = Vector(upstream(dblp).copy(snapshot = "bad label"))) ->
        Some(IdentifierPipeline.Refusal.UpstreamSetInvalid),
      base.copy(upstreams = Vector(upstream(dblp).copy(runDir = Paths.get("/tmp/has space")))) ->
        Some(IdentifierPipeline.Refusal.UnsafeRunPath)
    )
    cases.foreach { case (p, code) =>
      val r = run(p)
      assertResult(RunOutcome.Refused, p.toString)(r.outcome)
      assertResult(code, r.detail)(r.refusal)
      assert(!Files.exists(r.runDir), "nothing is written for a refused parameter")
    }
    val nested = base.copy(runId = new RunIdAllocator().allocate())
    val inside = nested.runRoot
      .resolve("snapshot=" + nested.snapshot)
      .resolve("run=" + nested.runId.value)
      .resolve("upstream")
    val r = run(nested.copy(upstreams = Vector(upstream(dblp).copy(runDir = inside))))
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid), r.detail)(r.refusal)
  }

  test("an occupied run directory is refused, and the earlier run's files are unchanged") {
    val root = PipelineTestSupport.freshRoot("b-occupied")
    val p = params(root, upstreams)
    val first = IdentifierPipeline.run(p)
    assertResult(RunOutcome.Succeeded, first.detail)(first.outcome)
    val before = Files.readAllBytes(committed(first)).toVector
    val second = IdentifierPipeline.run(p)
    assertResult(RunOutcome.Refused)(second.outcome)
    assert(second.detail.contains("already holds output"))
    assertResult(before)(Files.readAllBytes(committed(first)).toVector)
  }

  // ---- 10 N6: INTEGRITY takes precedence over a bound -----------------------------------------

  test("the classifier puts INTEGRITY before a bound, whatever the signal order") {
    val bound = TaskSignal(IdentifierBoundKind.GroupBytes.wire, "planted")
    val integrity = IntegrityFailure.signal(
      IntegrityFailure(IntegrityReason.DblpDoiInconsistent, "on purpose")
    )
    Vector(Vector(bound, integrity), Vector(integrity, bound)).foreach { signals =>
      IdentifierFailureClassifier.classify(signals) match {
        case IdentifierFailureClassifier.Integrity(reason, _) =>
          assertResult(IntegrityReason.DblpDoiInconsistent)(reason)
        case other => fail("expected INTEGRITY, got " + other)
      }
    }
    assert(
      IdentifierFailureClassifier
        .classify(Vector(bound))
        .isInstanceOf[IdentifierFailureClassifier.Bound]
    )
    assertResult(IdentifierFailureClassifier.NoSignal)(
      IdentifierFailureClassifier.classify(Vector())
    )
  }

  private def plantBound(job: Job): Unit = {
    val dir = Paths.get(new java.net.URI(job.getConfiguration.get(JobKeys.SignalsDir)))
    Files.createDirectories(dir)
    Files.write(
      dir.resolve(IdentifierBoundKind.GroupBytes.wire + "-planted"),
      """{"kind":"MAX_GROUP_BYTES","detail":"planted"}""".getBytes(StandardCharsets.UTF_8)
    )
    ()
  }

  test("10 N6, end to end: with a bound signal planted, an INTEGRITY failure is still FAILED") {
    val copy = copyRun(dblp.runDir, "precedence")
    tamperWorks(copy)(w =>
      if (w.sourceRecordId != "conf/b/2") w
      else
        scholarchain.domain.WorkRecord
          .create(
            w.workId,
            w.source,
            w.sourceRecordId,
            w.title,
            w.normalizedTitle,
            w.year,
            w.venueId,
            Some("10.5555/planted"),
            w.arxivId,
            w.recordType,
            w.sourceUrls,
            w.authors,
            w.abstractTextRef,
            w.provenance
          )
          .fold(e => throw new AssertionError(e.mkString), identity)
    )
    val seams = IdentifierSeams.production.copy(customize =
      (name: String, job: Job) => if (name == IdentifierJobNames.Index) plantBound(job)
    )
    val r = runIdentifier(
      "precedence-run",
      Vector(upstream(dblp).copy(runDir = copy), upstream(openAlex)),
      seams = seams
    )
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(IntegrityReason.DblpDoiInconsistent.wire))(r.failureReason)
  }

  test("control: the same planted bound decides a failure that has no INTEGRITY signal") {
    val seams = IdentifierSeams.production.copy(customize =
      (name: String, job: Job) =>
        if (name == IdentifierJobNames.Index) {
          plantBound(job)
          job.setReducerClass(classOf[ThrowingIndexReducer])
        }
    )
    val r = runIdentifier("precedence-control", upstreams, seams = seams)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assertResult(None)(r.failureReason)
  }
}
