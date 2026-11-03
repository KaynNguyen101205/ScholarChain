package scholarchain.adversarial.hadoop

import java.io.IOException
import java.nio.file.{FileVisitResult, Files, Path, SimpleFileVisitor}
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.atomic.AtomicLong

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

/** Wraps J08's control. On the first `succeeded` call that reports success, the last call the
  * driver makes before its final job-level watchdog check, it waits on conditions, not on time,
  * then writes a filler file into the run directory so the measured total is exactly
  * `limit - margin`. Bytes written after that call are what finalization writes.
  *
  * The conditions, checked in this order and restarted from the first on any failure: no regular
  * file is left under the run directory's Hadoop scratch, which is where the local runner's
  * post-completion cleanup deletes; two consecutive walks agree; and the scratch is still empty.
  * Because the scratch is empty before the walks, no cleanup can delete counted bytes after them,
  * so the arithmetic below holds without a race.
  */
final class FillBeforeFinalCheckControl(inner: JobControl, runDir: Path, limit: Long, margin: Long)
    extends JobControl {
  val beforeFill = new AtomicLong(-1L)
  val fillerBytes = new AtomicLong(-1L)
  val afterFill = new AtomicLong(-1L)
  @volatile var filesAtFill: Set[String] = Set.empty
  @volatile var settleAttempts: Int = 0
  @volatile var problem: Option[String] = None
  val fillerName = "adversarial-finalization-filler.bin"

  def submit(): Unit = inner.submit()
  def isComplete: Boolean = inner.isComplete
  def kill(): Unit = inner.kill()
  def jobId: String = inner.jobId
  def finalState: String = inner.finalState
  def counters: Map[String, Map[String, Long]] = inner.counters

  def succeeded: Boolean = {
    val ok = inner.succeeded
    if (ok && fillerBytes.get < 0L) fill()
    ok
  }

  // One settle attempt, in an order with no window for a stale total: the scratch is already
  // empty, so the local runner's cleanup has nothing left to delete before either walk; two
  // walks then agree; and the scratch is still empty after them, so nothing reappeared. Any
  // failed step makes the attempt fail, and the caller starts over from the first step.
  private def settledTotal(scratch: Path): Option[Long] =
    if (regularFiles(scratch).nonEmpty) None
    else {
      val first = FillBeforeFinalCheckControl.walk(runDir)
      val second = FillBeforeFinalCheckControl.walk(runDir)
      if (first != second || regularFiles(scratch).nonEmpty) None else Some(second)
    }

  private def fill(): Unit = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val until = System.nanoTime + 120L * 1000000000L
    var attempts = 1
    var settled = settledTotal(scratch)
    while (settled.isEmpty && System.nanoTime < until) {
      attempts += 1
      settled = settledTotal(scratch)
    }
    settleAttempts = attempts
    if (settled.isEmpty)
      problem = Some(s"the run directory did not settle: scratch=${regularFiles(scratch)}")
    else {
      val current = settled.get
      val size = limit - margin - current
      if (size < 0L) problem = Some(s"already $current bytes, above ${limit - margin}")
      else {
        beforeFill.set(current)
        Files.write(runDir.resolve(fillerName), new Array[Byte](size.toInt))
        fillerBytes.set(size)
        afterFill.set(FillBeforeFinalCheckControl.walk(runDir))
        filesAtFill = FillBeforeFinalCheckControl.files(runDir)
      }
    }
  }
}

object FillBeforeFinalCheckControl {

  /** The total size of every file below `root`, summed the way a polled walk of a directory does:
    * one `size` per visited file, directories not counted.
    */
  def walk(root: Path): Long = {
    val total = new AtomicLong(0L)
    Files.walkFileTree(
      root,
      new SimpleFileVisitor[Path] {
        override def visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult = {
          total.addAndGet(attributes.size)
          FileVisitResult.CONTINUE
        }
        override def visitFileFailed(file: Path, e: IOException): FileVisitResult =
          FileVisitResult.CONTINUE
      }
    )
    total.get
  }

  def files(root: Path): Set[String] = regularFiles(root).map(root.relativize(_).toString).toSet
}

// EXT-1, deterministic, on real jobs through DblpPipeline.run.
//
// Specification: design section 8 (maxWorkDirBytes is a run limit; a breach is BOUND_EXCEEDED,
// exit 4; the watchdog is polled and may overshoot, but it is the bound on the run directory),
// section 7 and amendment 4 (pairs are accepted only from a run whose completion is finalized),
// and the human order ext/00: "an observed breach must not be reported as success", requiring
// BOUND_EXCEEDED, a nonzero result and refusal through the public pair gate.
//
// Design of the trigger: see FillBeforeFinalCheckControl. With margin 64 bytes, finalization's
// own writes (at least J08's job-completion.json) cross the limit after the last job check. The
// control uses a margin of 1 MiB, which no metadata here approaches, and must succeed.
class DblpFinalizationBreachAdversarialSpec extends AnyFunSuite {

  private val doc = document(
    inproceedings("fin/1", Seq("Fin One", "Fin Two", "Fin Three"), "Finalization One"),
    inproceedings("fin/2", Seq("Fin Four", "Fin Five"), "Finalization Two")
  )
  private val limit = 4L * 1024 * 1024

  private final case class Observed(run: Run, control: FillBeforeFinalCheckControl) {
    def j08Open =
      PublicationGate.open(
        localFs,
        PublicationLayout.outputOf(hadoopPath(run.runDir), JobNames.Pairs),
        JobNames.Pairs,
        run.runId,
        run.snapshot
      )
  }

  private def runWithMargin(label: String, margin: Long): Observed = {
    val (root, input) = stage(label, "input.xml", doc)
    val params =
      paramsFor(root, input, bounds = PipelineBounds.design.copy(maxWorkDirBytes = limit))
    val runDir =
      root
        .resolve("runs")
        .resolve("snapshot=" + params.snapshot)
        .resolve("run=" + params.runId.value)
    var control: FillBeforeFinalCheckControl = null
    val seams = AdversarialSeams.forJob(
      JobNames.Pairs,
      control = inner => {
        control = new FillBeforeFinalCheckControl(inner, runDir, limit, margin); control
      }
    )
    val run = runParams(root, params, seams)
    val finalTotal = FillBeforeFinalCheckControl.walk(run.runDir)
    val after = FillBeforeFinalCheckControl.files(run.runDir)
    val written = (after -- control.filesAtFill).toVector.sorted
      .map(rel => rel + "=" + Files.size(run.runDir.resolve(rel)))
    val outcomeBytes = Files.size(run.runDir.resolve(DblpPipeline.RunOutcomeFile))
    measure(
      s"ext1 margin=$margin limit=$limit beforeFill=${control.beforeFill.get} filler=${control.fillerBytes.get} " +
        s"afterFill=${control.afterFill.get} settleAttempts=${control.settleAttempts} finalTotal=$finalTotal " +
        s"finalTotalWithoutRunOutcome=${finalTotal - outcomeBytes} writtenAfterFill=$written " +
        s"peak=${run.result.peakWorkDirBytes} overshoot=${run.result.workDirOvershootBytes} " +
        s"outcome=${run.outcome.wire} exit=${run.outcome.exitCode} detail=${run.result.detail} " +
        s"pairsPublished=${run.result.pairsPublished} problem=${control.problem}"
    )
    Observed(run, control)
  }

  private def assertTriggerHeld(o: Observed, margin: Long): Unit = {
    assertResult(None, "the trigger could not be set up")(o.control.problem)
    assert(o.control.fillerBytes.get >= 0L, "J08 never reported success, so no filler was written")
    // Exactly limit - margin at the driver's last job-level check: no breach was there to see.
    assertResult(limit - margin)(o.control.afterFill.get)
  }

  test(
    "a breach caused only by finalization after J08's last check is BOUND_EXCEEDED, with no pairs"
  ) {
    val o = runWithMargin("ext1-breach", 64L)
    assertTriggerHeld(o, 64L)
    val r = o.run
    // The bytes written after the check really cross the limit: finalization alone did it.
    assert(FillBeforeFinalCheckControl.walk(r.runDir) > limit)
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assert(r.outcome.exitCode != 0)
    assert(
      !r.result.pairsPublished,
      "pairs published by a run whose work directory passed its bound"
    )
    assert(publishedPairs(r).isLeft, "PublicationGate.openPairs accepted pairs of a breached run")
    assert(o.j08Open.isLeft, "PublicationGate.open accepted J08 output of a breached run")
  }

  test("control: the same trigger with a 1 MiB margin stays under the limit and succeeds") {
    val margin = 1024L * 1024
    val o = runWithMargin("ext1-control", margin)
    assertTriggerHeld(o, margin)
    val r = o.run
    assert(FillBeforeFinalCheckControl.walk(r.runDir) < limit)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(0)(r.outcome.exitCode)
    assert(r.result.pairsPublished)
    assertResult(4)(publishedPairLines(r).size)
    assert(o.j08Open.isRight)
  }
}
