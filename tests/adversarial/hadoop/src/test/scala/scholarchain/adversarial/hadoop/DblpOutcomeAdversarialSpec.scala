package scholarchain.adversarial.hadoop

import java.nio.file.Files

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 7, bounds and outcomes, in process through DblpPipeline.run.
//
// Specification: design section 8 (outcome table and exit codes, deadline clock before
// submission, bounded submission, polled watchdog with possible overshoot, kill states) and
// amendments 1 and 5. A JobControl stand-in is used only where a real job cannot be made to
// misbehave on demand; it is installed through the driver's public PipelineSeams.
class DblpOutcomeAdversarialSpec extends AnyFunSuite {

  private val small = document(
    inproceedings("out/1", Seq("Out One", "Out Two"), "Outcome One"),
    inproceedings("out/2", Seq("Out Three"), "Outcome Two")
  )

  private val everyResult = new java.util.concurrent.ConcurrentLinkedQueue[PipelineResult]()

  private def run(
      label: String,
      bytes: Array[Byte] = small,
      bounds: PipelineBounds = PipelineBounds.design,
      seams: PipelineSeams = PipelineSeams.production
  ): (Run, Long) = {
    val started = System.nanoTime
    val r = runBytes(label, bytes, bounds = bounds, seams = seams)
    everyResult.add(r.result)
    (r, (System.nanoTime - started) / 1000000L)
  }

  private def assertNothingPublished(r: Run): Unit = {
    assert(!r.result.pairsPublished)
    assert(publishedPairs(r).isLeft)
    assert(!Files.exists(r.runDir.resolve(PublicationLayout.RunCompletionFile)))
  }

  test("the outcome table and exit codes are exactly those of design section 8") {
    assertResult(
      Map(
        "SUCCEEDED" -> 0,
        "REFUSED" -> 2,
        "FAILED" -> 3,
        "BOUND_EXCEEDED" -> 4,
        "TIMED_OUT" -> 5,
        "TIMED_OUT_KILL_UNCONFIRMED" -> 6
      )
    )(RunOutcome.values.map(o => o.wire -> o.exitCode).toMap)
    assertResult(Set("KILL_REQUESTED", "KILL_ACKNOWLEDGED", "KILL_CONFIRMED", "KILL_UNCONFIRMED"))(
      KillState.values.map(_.wire).toSet
    )
  }

  test("REFUSED: maxInputBytes is a bound on the file, refused before any job; equal passes") {
    val (over, _) =
      run("out-input-over", bounds = PipelineBounds.design.copy(maxInputBytes = small.length - 1L))
    assertResult(RunOutcome.Refused, over.describe)(over.outcome)
    assertResult(Vector.empty)(over.result.jobs)
    assertNothingPublished(over)
    val (equal, _) = run(
      "out-input-equal",
      bounds = PipelineBounds.design.copy(maxInputBytes = small.length.toLong)
    )
    assertResult(RunOutcome.Succeeded, equal.describe)(equal.outcome)
  }

  test("REFUSED: existing output is refused and left byte for byte as it was") {
    val (first, _) = run("out-existing")
    assertResult(RunOutcome.Succeeded, first.describe)(first.outcome)
    // The run's own post-completion cleanup must be over before the first snapshot (4J-0 G-3).
    VanishTolerance.awaitScratchSettled(first.runDir)
    val before = treeDigest(first.runDir)
    val second = runParams(first.root, first.params)
    everyResult.add(second.result)
    assertResult(RunOutcome.Refused, second.describe)(second.outcome)
    assertResult(Vector.empty)(second.result.jobs)
    assertResult(before)(treeDigest(first.runDir))
  }

  test("REFUSED: a missing input and an invalid reducer count are refused before any job") {
    val (root, input) = stage("out-missing", "input.xml", small)
    val missing = runParams(root, paramsFor(root, input.resolveSibling("absent.xml")))
    assertResult(RunOutcome.Refused, missing.describe)(missing.outcome)
    assertResult(Vector.empty)(missing.result.jobs)
    val zero = runParams(root, paramsFor(root, input, reducers = 0))
    assertResult(RunOutcome.Refused, zero.describe)(zero.outcome)
    assertResult(Vector.empty)(zero.result.jobs)
  }

  test("FAILED: a failing J01 mapper fails the run and publishes nothing") {
    val seams = AdversarialSeams.forJob(
      JobNames.Extract,
      customize = _.setMapperClass(classOf[AdvThrowingExtractMapper])
    )
    val (r, _) = run("out-failed", seams = seams)
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(3)(r.outcome.exitCode)
    assert(publishedOutput(r, JobNames.Extract).isLeft)
    assertNothingPublished(r)
  }

  test("BOUND_EXCEEDED: more distinct values than maxGroupValues in one reducer group") {
    def same(title: String) = inproceedings("out/group", Seq("G"), title)
    val bounds = PipelineBounds.design.copy(maxGroupValues = 2)
    val (three, _) = run("out-group-3", document(same("A"), same("B"), same("C")), bounds)
    assertResult(RunOutcome.BoundExceeded, three.describe)(three.outcome)
    assertResult(4)(three.outcome.exitCode)
    assertNothingPublished(three)
    // Two distinct values fit: a conflict, not a breach.
    val (two, _) = run("out-group-2", document(same("A"), same("B")), bounds)
    assertResult(RunOutcome.Succeeded, two.describe)(two.outcome)
    assertResult(1L)(two.extract(DblpCounters.Conflict))
    // Repeats are not distinct values: five equal copies under a bound of 1.
    val one = PipelineBounds.design.copy(maxGroupValues = 1)
    val (repeats, _) = run("out-group-repeat", document(Seq.fill(5)(same("A"))*), one)
    assertResult(RunOutcome.Succeeded, repeats.describe)(repeats.outcome)
    assertResult(4L)(repeats.extract(DblpCounters.Duplicate))
  }

  test("TIMED_OUT: past the deadline the kill is requested, then acknowledged") {
    val control = new KillAcknowledgingControl
    val seams = AdversarialSeams.forJob(JobNames.Extract, control = _ => control)
    val (r, elapsed) =
      run("out-timed-out", bounds = PipelineBounds.design.copy(deadline = 2.seconds), seams = seams)
    assertResult(RunOutcome.TimedOut, r.describe)(r.outcome)
    assertResult(5)(r.outcome.exitCode)
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(r.result.killStates)
    assert(elapsed >= 2000L, elapsed)
    assert(elapsed < 2000L + 10000L + 5000L, elapsed)
    assertNothingPublished(r)
  }

  test("TIMED_OUT_KILL_UNCONFIRMED: no acknowledgement within killGrace") {
    val control = new NeverCompletingControl
    val seams = AdversarialSeams.forJob(JobNames.Extract, control = _ => control)
    val bounds = PipelineBounds.design.copy(deadline = 2.seconds, killGrace = 2.seconds)
    val (r, elapsed) = run("out-unconfirmed", bounds = bounds, seams = seams)
    assertResult(RunOutcome.TimedOutKillUnconfirmed, r.describe)(r.outcome)
    assertResult(6)(r.outcome.exitCode)
    assertResult(Vector(KillState.KillRequested, KillState.KillUnconfirmed))(r.result.killStates)
    assert(control.killCalls >= 1)
    // The driver waited the whole grace after the deadline, and not much longer.
    assert(elapsed >= 4000L - 200L, elapsed)
    assert(elapsed < 4000L + 5000L, elapsed)
    assertNothingPublished(r)
  }

  test("the deadline clock includes submission: a slow submission plus a short job times out") {
    // Submission takes 3 s and the job reports complete 4 s after it. A clock started after
    // submission would end at 8 s and see completion at 7 s. A clock started before it ends at 5 s.
    var slow: SlowSubmitControl = null
    val seams = AdversarialSeams.forJob(
      JobNames.Extract,
      control = inner => { slow = new SlowSubmitControl(inner, 3000L, 4000L); slow }
    )
    val started = System.nanoTime
    val (r, _) = run(
      "out-submit-clock",
      bounds = PipelineBounds.design.copy(deadline = 5.seconds),
      seams = seams
    )
    assertResult(RunOutcome.TimedOut, r.describe)(r.outcome)
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(r.result.killStates)
    val killAfterStart = (slow.killedAt - started) / 1000000L
    val killAfterSubmit = (slow.killedAt - slow.submitReturnedAt) / 1000000L
    measure(
      s"deadline-includes-submission killAfterRunStart=${killAfterStart}ms killAfterSubmitReturned=${killAfterSubmit}ms"
    )
    assert(slow.killedAt != 0L && slow.submitReturnedAt != 0L)
    assert(killAfterSubmit < 5000L, "the deadline was counted from the end of submission")
    assert(killAfterStart >= 5000L - 200L && killAfterStart < 5000L + 2000L, killAfterStart)
  }

  test("a submission that never returns is bounded by the deadline and reported unconfirmed") {
    val control = new BlockingSubmitControl
    val seams = AdversarialSeams.forJob(JobNames.Extract, control = _ => control)
    val bounds = PipelineBounds.design.copy(deadline = 2.seconds, killGrace = 1.second)
    val (r, elapsed) = run("out-submit-block", bounds = bounds, seams = seams)
    assertResult(RunOutcome.TimedOutKillUnconfirmed, r.describe)(r.outcome)
    assert(r.result.killStates.contains(KillState.KillUnconfirmed), r.describe)
    assert(!r.result.killStates.contains(KillState.KillAcknowledged), r.describe)
    assert(elapsed >= 2000L - 200L && elapsed < 2000L + 1000L + 5000L, elapsed)
    val waitUntil = System.nanoTime + 5000000000L
    while (control.interrupted.get == 0L && System.nanoTime < waitUntil) Thread.sleep(50)
    measure(
      s"blocked-submission elapsed=${elapsed}ms interrupted=${control.interrupted.get} kill=${r.result.killStates.map(_.wire)}"
    )
    assertNothingPublished(r)
  }

  test("the watchdog records the peak and the overshoot it actually saw, and ends the run") {
    val (root, input) = stage("out-watchdog", "input.xml", small)
    val limit = 8L * 1024 * 1024
    val params = paramsFor(
      root,
      input,
      bounds = PipelineBounds.design.copy(maxWorkDirBytes = limit, killGrace = 10.seconds)
    )
    val runDir = root
      .resolve("runs")
      .resolve("snapshot=" + params.snapshot)
      .resolve("run=" + params.runId.value)
    val seams = AdversarialSeams.forJob(
      JobNames.Extract,
      customize = { job =>
        job.setMapperClass(classOf[AdvFillingExtractMapper])
        AdversarialSeams.setConf(
          job,
          AdversarialKeys.FillDir -> runDir.resolve("adversarial-fill").toString,
          AdversarialKeys.FillBytes -> (24L * 1024 * 1024).toString
        )
      }
    )
    val started = System.nanoTime
    val r = runParams(root, params, seams)
    everyResult.add(r.result)
    val elapsed = (System.nanoTime - started) / 1000000L
    val o = outcomeFile(r)
    measure(
      s"watchdog limit=$limit peak=${r.result.peakWorkDirBytes} overshoot=${r.result.workDirOvershootBytes} " +
        s"kill=${r.result.killStates.map(_.wire)} elapsed=${elapsed}ms outcome=${r.outcome.wire}"
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assert(r.result.killStates.headOption.contains(KillState.KillRequested), r.describe)
    assert(r.result.peakWorkDirBytes > limit, r.result.peakWorkDirBytes)
    assertResult(r.result.peakWorkDirBytes - limit)(r.result.workDirOvershootBytes)
    assert(r.result.workDirOvershootBytes > 0L, "overshoot is measured, not assumed to be zero")
    assertResult(Some(r.result.peakWorkDirBytes))(num(o, "peakWorkDirBytes"))
    assertResult(Some(r.result.workDirOvershootBytes))(num(o, "overshootBytes"))
    assertResult(Some(limit))(num(o, "maxWorkDirBytes"))
    assert(elapsed < 50000L, "the mapper waits 60 s; only the watchdog's kill ends the run sooner")
    assert(publishedOutput(r, JobNames.Extract).isLeft)
    assertNothingPublished(r)
  }

  test("a run under its work-directory limit records a positive peak and zero overshoot") {
    val (r, _) = run("out-watchdog-ok")
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(r.result.peakWorkDirBytes > 0L)
    assertResult(0L)(r.result.workDirOvershootBytes)
    assertResult(Some(r.result.peakWorkDirBytes))(num(outcomeFile(r), "peakWorkDirBytes"))
  }

  test("no in-process result of this suite ever claims KILL_CONFIRMED") {
    // Runs last in this suite. ScalaTest runs a suite's tests in order.
    assert(everyResult.size >= 10, everyResult.size)
    everyResult.forEach(r => assert(!r.killStates.contains(KillState.KillConfirmed), r))
  }
}
