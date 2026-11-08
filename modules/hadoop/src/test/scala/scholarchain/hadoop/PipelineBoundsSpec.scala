package scholarchain.hadoop

import java.io.{FileNotFoundException, IOException}
import java.nio.file.{Files, Path}
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import org.apache.hadoop.mapreduce.{Job, Mapper}
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// Every outcome and exit code, and every run bound, through the driver.
class PipelineBoundsSpec extends AnyFunSuite {

  private def assertOutcome(result: PipelineResult, outcome: RunOutcome, exit: Int): Unit = {
    assertResult(outcome, result.detail)(result.outcome)
    assertResult(exit)(result.outcome.exitCode)
    assert(!result.pairsPublished, result)
    assert(!result.killStates.contains(KillState.KillConfirmed), result.killStates)
  }

  private def extractMapper(mapper: Class[? <: Mapper[?, ?, ?, ?]]): PipelineSeams =
    PipelineSeams.production.copy(customize =
      (name, job) => if (name == JobNames.Extract) job.setMapperClass(mapper)
    )

  private val small = doc(inproceedings("a/1"))

  // A slow J01 mapper, and a driver whose first look at J01 waits, bounded, until that task has
  // started. A kill then always reaches a running task, whatever the load, so a test can state
  // exactly which kill states follow. Before this, a kill could land while LocalJobRunner was
  // still starting the job, and no acknowledgement came within killGrace.
  private def startedSlowMapper(): PipelineSeams = {
    val marker = freshRoot("started-marker").resolve("started")
    Files.createDirectories(marker.getParent)
    PipelineSeams(
      control = (job: Job) =>
        new HadoopJobControl(job) {
          private var started = job.getJobName != JobNames.Extract
          override def isComplete: Boolean = {
            val limit = System.nanoTime + 60.seconds.toNanos
            while (!started && System.nanoTime - limit < 0L) {
              started = Files.exists(marker)
              if (!started) Thread.sleep(20L)
            }
            super.isComplete
          }
        },
      customize = (name, job) =>
        if (name == JobNames.Extract) {
          job.setMapperClass(classOf[MarkedSlowExtractMapper])
          job.getConfiguration.set(MarkedSlowExtractMapper.MarkerKey, marker.toString)
        }
    )
  }

  private val fiveAuthors = doc(
    inproceedings(
      "a/1",
      (0 until 5).map(i => s"<author>A$i</author>").mkString + "<title>T</title>"
    )
  )

  test("each outcome has the design's exit code") {
    assertResult(Vector(0, 2, 3, 4, 5, 6))(RunOutcome.values.toVector.map(_.exitCode))
    assertResult(
      Vector(
        "SUCCEEDED",
        "REFUSED",
        "FAILED",
        "BOUND_EXCEEDED",
        "TIMED_OUT",
        "TIMED_OUT_KILL_UNCONFIRMED"
      )
    )(RunOutcome.values.toVector.map(_.wire))
  }

  test("REFUSED: an input above maxInputBytes, before planning, with no job") {
    val result = runDocument("max-input", small, testBounds.copy(maxInputBytes = 8L))
    assertOutcome(result, RunOutcome.Refused, 2)
    assertResult(Vector.empty)(result.jobs)
    assert(!Files.exists(result.runDir.resolve(DblpPipeline.RunManifestFile)))
    assert(Files.exists(result.runDir.resolve(DblpPipeline.RunOutcomeFile)))
  }

  test("REFUSED: a framing failure, typed, with its offset, and no job exists") {
    val result = runDocument("framing", "<dblp><a/>")
    assertOutcome(result, RunOutcome.Refused, 2)
    result.refusal match {
      case Some(FramingFailed(FramingReason.DocumentTruncated, 10L, _)) => ()
      case other                                                        => fail(other.toString)
    }
    assertResult(Vector.empty)(result.jobs)
    assert(outcomeFile(result).contains("\"refusalCode\":\"FRAMING_FAILED\""))
  }

  test("REFUSED: each planning bound, and an unsupported encoding, compression and entity table") {
    val framing = testBounds.framing
    Vector(
      (
        "depth",
        doc("<a><b><c>x</c></b></a>"),
        testBounds.copy(framing = framing.copy(maxXmlDepth = 2))
      ),
      (
        "prolog",
        "<!-- padding --><dblp/>",
        testBounds.copy(framing = framing.copy(maxPrologBytes = 8))
      ),
      (
        "resync",
        "<dblp><a>" + ("x" * 200) + "</a></dblp>",
        testBounds.copy(framing = framing.copy(maxRecordBytes = 8, maxResyncBytes = 8L))
      ),
      ("encoding", "<?xml version='1.0' encoding='UTF-16'?><dblp/>", testBounds),
      ("entities", "<!DOCTYPE d [<!ENTITY e SYSTEM 'x'>]><dblp/>", testBounds)
    ).foreach { case (label, xml, bounds) =>
      val result = runDocument("refusal-" + label, xml, bounds)
      assertOutcome(result, RunOutcome.Refused, 2)
      assert(result.refusal.isDefined, label)
      assertResult(Vector.empty, label)(result.jobs)
    }
  }

  test("REFUSED: an unsupported compression") {
    val root = freshRoot("compression")
    val input = writeInput(root, "input.xml.bz2", utf8(small))
    val result = DblpPipeline.run(params(root, input))
    assertOutcome(result, RunOutcome.Refused, 2)
    assertResult(Some("UNSUPPORTED_COMPRESSION"))(result.refusal.map(_.code))
  }

  test("REFUSED: DECOMPRESSED_LIMIT_EXCEEDED on a .gz input") {
    val root = freshRoot("decompressed")
    val input = writeInput(root, "input.xml.gz", gzip(utf8(doc("<a/>" * 100))))
    val bounds =
      testBounds.copy(framing = testBounds.framing.copy(maxDecompressedBytes = 32L))
    val result = DblpPipeline.run(params(root, input, bounds))
    assertOutcome(result, RunOutcome.Refused, 2)
    result.refusal match {
      case Some(FramingFailed(FramingReason.DecompressedLimitExceeded, 32L, _)) => ()
      case other => fail(other.toString)
    }
  }

  test("REFUSED: existing output, with nothing written, and a new attempt needs a new run ID") {
    val root = freshRoot("existing")
    val input = writeInput(root, "input.xml", utf8(small))
    val first = params(root, input)
    assertResult(RunOutcome.Succeeded)(DblpPipeline.run(first).outcome)
    // Each snapshot waits until the first run's local-runner cleanup is over (4J-0, E5).
    val firstRunDir =
      first.runRoot.resolve("snapshot=" + first.snapshot).resolve("run=" + first.runId.value)
    settledRun(firstRunDir)
    val before = regularFiles(root.resolve("runs")).map(_.toString).toSet
    val second = DblpPipeline.run(first)
    assertOutcome(second, RunOutcome.Refused, 2)
    assert(second.detail.contains("already holds output"), second.detail)
    settledRun(firstRunDir)
    assertResult(before)(regularFiles(root.resolve("runs")).map(_.toString).toSet)
  }

  test("REFUSED: a snapshot label that is not safe, a missing input, and bad numbers") {
    val root = freshRoot("parameters")
    val input = writeInput(root, "input.xml", utf8(small))
    val good = params(root, input)
    Vector(
      good.copy(snapshot = "a/b"),
      good.copy(snapshot = "a b"),
      good.copy(snapshot = ".."),
      good.copy(evidenceClass = null),
      good.copy(baseCommit = " "),
      good.copy(treeStatement = ""),
      good.copy(splitBytes = 0L),
      good.copy(reducers = 0),
      good.copy(input = root.resolve("no-such-file.xml"))
    ).foreach { value =>
      assertResult(RunOutcome.Refused, value)(DblpPipeline.run(value).outcome)
    }
  }

  test("FAILED: a job failure, exit 3, and nothing downstream runs") {
    val result =
      runDocument("failed", small, seams = extractMapper(classOf[ThrowingExtractMapper]))
    assertOutcome(result, RunOutcome.Failed, 3)
    assertResult(Vector(JobNames.Extract))(result.jobs.map(_.job))
    assertResult(None)(result.teamFacts)
  }

  test("BOUND_EXCEEDED: maxGroupValues, from the J01 reducer, naming the key") {
    val records =
      (0 until 3).map(i => inproceedings("d/1", s"<title>T$i</title>")).mkString("\n")
    val result = runDocument("group", doc(records), testBounds.copy(maxGroupValues = 2))
    assertOutcome(result, RunOutcome.BoundExceeded, 4)
    assert(result.detail.contains("MAX_GROUP_VALUES"), result.detail)
    assert(result.detail.contains("dblp:d/1"), result.detail)
  }

  test("maxGroupValues itself passes") {
    val records =
      (0 until 2).map(i => inproceedings("d/1", s"<title>T$i</title>")).mkString("\n")
    val result = runDocument("group-at", doc(records), testBounds.copy(maxGroupValues = 2))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
  }

  test("BOUND_EXCEEDED: maxPairsTotal from J07 stats, and J08 is never submitted") {
    val result = runDocument("budget", fiveAuthors, testBounds.copy(maxPairsTotal = 9L))
    assertOutcome(result, RunOutcome.BoundExceeded, 4)
    assert(result.detail.contains("J08 was not submitted"), result.detail)
    assertResult(Vector(JobNames.Extract, JobNames.Team))(result.jobs.map(_.job))
    assert(!Files.exists(result.runDir.resolve(JobNames.Pairs)))
    assertResult(Some(10L))(result.teamFacts.flatMap(_.pairBudget))
  }

  test("maxPairsTotal itself passes") {
    val result = runDocument("budget-at", fiveAuthors, testBounds.copy(maxPairsTotal = 10L))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
  }

  test("BOUND_EXCEEDED: maxPairsPerTask, from the J08 mapper, naming the work and team size") {
    val result = runDocument("pairs-task", fiveAuthors, testBounds.copy(maxPairsPerTask = 9L))
    assertOutcome(result, RunOutcome.BoundExceeded, 4)
    assert(result.detail.contains("MAX_PAIRS_PER_TASK"), result.detail)
    assert(result.detail.contains("dblp:a/1"), result.detail)
    assert(result.detail.contains("team size 5"), result.detail)
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
  }

  test("maxPairsPerTask itself passes") {
    val result = runDocument("pairs-task-at", fiveAuthors, testBounds.copy(maxPairsPerTask = 10L))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
  }

  test("BOUND_EXCEEDED: the watchdog requests a kill, with peak and overshoot recorded") {
    val bounds = testBounds.copy(maxWorkDirBytes = 1L, watchdogInterval = 50.millis)
    val result = runDocument("watchdog", small, bounds, startedSlowMapper())
    assertOutcome(result, RunOutcome.BoundExceeded, 4)
    assert(result.detail.contains("maxWorkDirBytes"), result.detail)
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(result.killStates)
    assert(result.peakWorkDirBytes > 1L, result)
    assertResult(result.peakWorkDirBytes - 1L)(result.workDirOvershootBytes)
    val recorded = outcomeFile(result)
    assert(recorded.contains("\"peakWorkDirBytes\":" + result.peakWorkDirBytes), recorded)
    assert(recorded.contains("\"overshootBytes\":" + result.workDirOvershootBytes), recorded)
  }

  test("BOUND_EXCEEDED: a job that ends between polls is caught after it, and not published") {
    val bounds = testBounds.copy(maxWorkDirBytes = 1L, watchdogInterval = 1.hour)
    val root = freshRoot("watchdog-after")
    val input = writeInput(root, "input.xml", utf8(small))
    val result = DblpPipeline.run(params(root, input, bounds))
    assertOutcome(result, RunOutcome.BoundExceeded, 4)
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
  }

  // The deadline also covers planning and submission, which under load took more than 1 s and gave
  // outcome 6 with KILL_UNCONFIRMED alone. 10 s covers both, and the marker wait in
  // startedSlowMapper makes the deadline pass while the slow task runs, well inside its 30 s.
  test("TIMED_OUT: the deadline passes and the job acknowledges the kill, which is not confirmed") {
    val bounds = testBounds.copy(deadline = 10.seconds)
    val result = runDocument("deadline", small, bounds, startedSlowMapper())
    assertOutcome(result, RunOutcome.TimedOut, 5)
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(result.killStates)
  }

  // A job that never submits or never completes, which a real job cannot be made to do on demand.
  private class FakeControl extends JobControl {
    val killed = new AtomicInteger(0)
    def submit(): Unit = ()
    def isComplete: Boolean = false
    def succeeded: Boolean = false
    def kill(): Unit = killed.incrementAndGet()
    def jobId: String = "fake"
    def finalState: String = "RUNNING"
    def counters: Map[String, Map[String, Long]] = Map.empty
  }

  // F5: the sub-second deadlines below bound submission and waiting on a faked job. Planning a
  // real split runs first and may take longer on a cold JVM, so the job deadline restarts after
  // planning (a test-only seam); planning itself stays bounded by the full deadline.
  private def withControl(control: JobControl): PipelineSeams =
    PipelineSeams.production.copy(control = (_: Job) => control, deadlineAfterPlanning = true)

  test("TIMED_OUT_KILL_UNCONFIRMED: no acknowledgement within killGrace") {
    val control = new FakeControl
    val bounds = testBounds.copy(deadline = 300.millis, killGrace = 300.millis)
    val result = runDocument("unconfirmed", small, bounds, withControl(control))
    assertOutcome(result, RunOutcome.TimedOutKillUnconfirmed, 6)
    assertResult(Vector(KillState.KillRequested, KillState.KillUnconfirmed))(result.killStates)
    assertResult(1)(control.killed.get)
  }

  test("a kill request that itself fails is unconfirmed, not a crash") {
    val control = new FakeControl {
      override def kill(): Unit = throw new IOException("no such job")
    }
    val bounds = testBounds.copy(deadline = 200.millis, killGrace = 200.millis)
    val result = runDocument("kill-fails", small, bounds, withControl(control))
    assertOutcome(result, RunOutcome.TimedOutKillUnconfirmed, 6)
  }

  test("submission is bounded on its own thread, and the clock started before it") {
    val entered = new CountDownLatch(1)
    val release = new CountDownLatch(1)
    val interrupted = new AtomicBoolean(false)
    val control = new FakeControl {
      override def submit(): Unit = {
        entered.countDown()
        try release.await()
        catch {
          case e: InterruptedException =>
            interrupted.set(true)
            throw e
        }
      }
    }
    val bounds = testBounds.copy(deadline = 500.millis)
    val started = System.nanoTime
    val result = runDocument("submit", small, bounds, withControl(control))
    val elapsed = (System.nanoTime - started).nanos
    release.countDown()
    assert(entered.getCount == 0L)
    assertOutcome(result, RunOutcome.TimedOutKillUnconfirmed, 6)
    assertResult(Vector(KillState.KillUnconfirmed))(result.killStates)
    assert(result.detail.contains("submission"), result.detail)
    assert(elapsed < 30.seconds, elapsed)
    assert(interrupted.get)
    assertResult(Vector.empty)(result.jobs)
  }

  test("a submission that returns after its bound kills the job it started") {
    val entered = new CountDownLatch(1)
    val lateKill = new CountDownLatch(1)
    val control = new FakeControl {
      override def submit(): Unit = {
        entered.countDown()
        // It ignores the interrupt, as a stuck client call may.
        val until = System.nanoTime + 700.millis.toNanos
        while (System.nanoTime - until < 0L)
          try Thread.sleep(20L)
          catch { case _: InterruptedException => () }
      }
      override def kill(): Unit = lateKill.countDown()
    }
    val bounds = testBounds.copy(deadline = 200.millis)
    val result = runDocument("late-submit", small, bounds, withControl(control))
    assertOutcome(result, RunOutcome.TimedOutKillUnconfirmed, 6)
    assert(lateKill.await(10L, java.util.concurrent.TimeUnit.SECONDS))
  }

  test("a client failure is FAILED, typed, and not a stack trace") {
    val control = new FakeControl {
      override def submit(): Unit = throw new FileNotFoundException("no such thing")
    }
    val result = runDocument("client", small, seams = withControl(control))
    assertOutcome(result, RunOutcome.Failed, 3)
    assert(result.detail.contains("FileNotFoundException"), result.detail)
  }

  test("a reader that sees the input change after planning fails the run through a signal") {
    val root = freshRoot("changed-input")
    val input: Path = writeInput(root, "input.xml", utf8(doc(inproceedings("a/1"))))
    val seams = PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def submit(): Unit = {
            Files.write(input, utf8("<dblp><a"))
            super.submit()
          }
        }
    )
    val result = DblpPipeline.run(params(root, input), seams)
    assertOutcome(result, RunOutcome.Failed, 3)
    assert(result.detail.contains("READER_REFUSAL"), result.detail)
    assert(result.detail.contains("FRAMING_FAILED"), result.detail)
  }

  private def changedOnSubmit(input: Path, replacement: String): PipelineSeams =
    PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def submit(): Unit = {
            if (job.getJobName == JobNames.Extract) Files.write(input, utf8(replacement))
            super.submit()
          }
        }
    )

  private def assertNothingPublishedAfterJ01(result: PipelineResult): Unit = {
    assertResult(Vector(JobNames.Extract))(result.jobs.map(_.job))
    assert(
      !Files.exists(
        outputDir(result, JobNames.Extract).resolve(PublicationLayout.JobCompletionFile)
      )
    )
    assert(!Files.exists(result.runDir.resolve(JobNames.Team)))
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
  }

  test("what a refusal writes: nothing before the run directory, then run-outcome.json alone") {
    def entries(result: PipelineResult): Set[String] =
      if (!Files.exists(result.runDir)) Set.empty
      else
        scala.util.Using.resource(Files.list(result.runDir))(
          _.iterator.asScala.map(_.getFileName.toString).toSet
        )
    val root = freshRoot("refusal-unsafe")
    val input = writeInput(root, "input.xml", utf8(small))
    val unsafe = DblpPipeline.run(params(root, input).copy(runRoot = root.resolve("a b")))
    assertResult(Some("UNSAFE_RUN_PATH"))(unsafe.refusal.map(_.code))
    assertResult(Set.empty)(entries(unsafe))
    val tooLarge = runDocument("refusal-input", small, testBounds.copy(maxInputBytes = 8L))
    assertResult(Set(DblpPipeline.RunOutcomeFile))(entries(tooLarge))
    val framing = runDocument("refusal-framing", "<dblp><a/>")
    assertResult(Set(DblpPipeline.RunOutcomeFile))(entries(framing))
  }

  test("F2: a record added after planning is a plan mismatch, and nothing is published") {
    val root = freshRoot("plan-mismatch")
    val one = doc(inproceedings("a/1"))
    val input = writeInput(root, "input.xml", utf8(one))
    val two = doc(inproceedings("a/1") + "\n" + inproceedings("a/2"))
    assert(two.length > one.length)
    val result = DblpPipeline.run(params(root, input), changedOnSubmit(input, two))
    assertOutcome(result, RunOutcome.Failed, 3)
    assert(result.detail.startsWith("PLAN_RECORD_MISMATCH"), result.detail)
    assertResult(2L)(report(result, JobNames.Extract).counter(DblpCounters.Input))
    assertNothingPublishedAfterJ01(result)
  }

  test("F2: a same-length change after hashing is caught by the second hash, before publishing") {
    val root = freshRoot("input-changed")
    val before = doc(inproceedings("a/1", "<title>T</title>"))
    val after = doc(inproceedings("a/1", "<title>U</title>"))
    assertResult(before.length)(after.length)
    val input = writeInput(root, "input.xml", utf8(before))
    val result = DblpPipeline.run(params(root, input), changedOnSubmit(input, after))
    assertOutcome(result, RunOutcome.Failed, 3)
    assert(result.detail.startsWith("INPUT_CHANGED"), result.detail)
    assertResult(1L)(report(result, JobNames.Extract).counter(DblpCounters.Input))
    assertNothingPublishedAfterJ01(result)
  }

  test("F2: a change after J01 has read the input is caught too") {
    val root = freshRoot("input-changed-late")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("a/1", "<title>T</title>"))))
    val seams = PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def succeeded: Boolean = {
            if (job.getJobName == JobNames.Extract)
              Files.write(input, utf8(doc(inproceedings("a/1", "<title>U</title>"))))
            super.succeeded
          }
        }
    )
    val result = DblpPipeline.run(params(root, input), seams)
    assertOutcome(result, RunOutcome.Failed, 3)
    assert(result.detail.startsWith("INPUT_CHANGED"), result.detail)
    assertNothingPublishedAfterJ01(result)
  }

  test("the submission guard gives the kill to exactly one side, in either order") {
    val returnedFirst = new SubmissionGuard
    assert(returnedFirst.submitted(), "submit returned while the driver still waited")
    assert(!returnedFirst.abandon(), "so the driver sees a submitted job and kills it itself")
    assert(returnedFirst.wasSubmitted)
    val abandonedFirst = new SubmissionGuard
    assert(abandonedFirst.abandon(), "the driver gave up while submit was still running")
    assert(!abandonedFirst.submitted(), "so the submitting thread kills the job itself")
    assert(!abandonedFirst.wasSubmitted)
  }

  test("the planning scan runs once: a second getSplits finds the stored plan") {
    val root = freshRoot("plan-once")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("a/1"))))
    val runDir = root.resolve("job")
    val job = Job.getInstance(LocalJobConfig.forRun(runDir))
    val conf = job.getConfiguration
    conf.set(JobKeys.InputPath, input.toUri.toString)
    conf.setLong(JobKeys.SplitBytes, 1024L)
    JobKeys.setLimits(conf, limits, entityLimits, recordLimits)
    val format = new DblpRecordInputFormat
    val first = format.getSplits(job)
    Files.write(input, utf8("not xml at all"))
    assertResult(first.toString)(format.getSplits(job).toString)
  }

  test("a refusal from getSplits is typed") {
    val root = freshRoot("plan-refused")
    val input = writeInput(root, "input.xml", utf8("<dblp>"))
    val job = Job.getInstance(LocalJobConfig.forRun(root.resolve("job")))
    val conf = job.getConfiguration
    conf.set(JobKeys.InputPath, input.toUri.toString)
    conf.setLong(JobKeys.SplitBytes, 1024L)
    JobKeys.setLimits(conf, limits, entityLimits, recordLimits)
    val thrown = intercept[PlanningRefused](new DblpRecordInputFormat().getSplits(job))
    assertResult("FRAMING_FAILED")(thrown.refusal.code)
  }

  test("a plan survives the job configuration, down to a root key with unusual bytes") {
    val name = "n" * 300
    val plan = planned(utf8(s"<$name><a/></$name>"), limits)
    val back = FramingPlanCodec.decode(FramingPlanCodec.encode(plan), entityLimits)
    assertResult(plan.header)(back.header)
    assertResult(plan.ranges)(back.ranges)
    assertResult(plan.entityTable.digest)(back.entityTable.digest)
    assertResult(plan.offsetBasis)(back.offsetBasis)
  }
}
