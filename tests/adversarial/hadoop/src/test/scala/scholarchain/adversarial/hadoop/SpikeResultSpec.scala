package scholarchain.adversarial.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.concurrent.Executors

import scala.concurrent.duration._
import scala.concurrent.{Await, ExecutionContext, Future}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.spike.{LocalJobSpike, SpikeOutcome, SpikeTokenMapper}

import AdversarialHadoopSupport._

// The actual LocalJobRunner result, compared with values derived by hand from the stated input:
//
//   line 1: alpha beta alpha   3 words
//   line 2: omega beta alpha   3 words
//   line 3: zeta               1 word
//
// That is 3 map input records and 7 map output records. The distinct words are alpha (3), beta (2),
// omega (1) and zeta (1), so 4 reduce groups, 7 reduce input records and 4 reduce output records.
// Words from a to m go to part-r-00000 and the rest to part-r-00001, so 2 reduce tasks finish.
// One input file gives one map, and each of the 2 reducers fetches its output: 2 shuffled maps.
class SpikeResultSpec extends AnyFunSuite {

  private val statedInput = Vector("alpha beta alpha", "omega beta alpha", "zeta")

  private def runStated(workDir: Path): SpikeOutcome =
    LocalJobSpike.run(
      workDir,
      LocalJobSpike.InputLines,
      classOf[SpikeTokenMapper],
      LocalJobSpike.DefaultDeadline
    )

  private lazy val workDir: Path = freshWorkDir("spike-result")
  private lazy val outcome: SpikeOutcome = runStated(workDir)
  private def output: Path = LocalJobSpike.outputDir(workDir)

  private def taskCounter(name: String): Long = outcome.counters(TaskCounterGroup)(name)

  test("the spike's input is the stated input") {
    assertResult(statedInput)(LocalJobSpike.InputLines)
  }

  test("the job really ran to success in the local runner") {
    assertResult("SUCCEEDED")(outcome.finalState)
    assert(outcome.succeeded)
    assert(!outcome.timedOut)
    assertResult(None)(outcome.failure)
    assert(outcome.jobId.startsWith("job_local"), outcome.jobId)
  }

  test("map counters: 3 input records and 7 output records") {
    assertResult(3L)(taskCounter("MAP_INPUT_RECORDS"))
    assertResult(7L)(taskCounter("MAP_OUTPUT_RECORDS"))
  }

  test("reduce counters: 4 groups, 7 input records, 4 output records") {
    assertResult(4L)(taskCounter("REDUCE_INPUT_GROUPS"))
    assertResult(7L)(taskCounter("REDUCE_INPUT_RECORDS"))
    assertResult(4L)(taskCounter("REDUCE_OUTPUT_RECORDS"))
  }

  test("2 reduce tasks finished, and each fetched the one map output") {
    val finished = outcome.counters("scholarchain.hadoop.spike")("REDUCE_TASKS_FINISHED")
    assertResult(2L)(finished)
    assertResult(2L)(taskCounter("SHUFFLED_MAPS"))
  }

  test("the outcome reports the hand-derived part files") {
    assertResult(
      Map(
        "part-r-00000" -> Vector("alpha\t3", "beta\t2"),
        "part-r-00001" -> Vector("omega\t1", "zeta\t1")
      )
    )(outcome.partFiles)
    assert(outcome.successMarker)
  }

  test("the files on disk hold the hand-derived bytes, not only the outcome") {
    outcome
    assertResult(Set("_SUCCESS", "part-r-00000", "part-r-00001"))(visibleEntryNames(output))
    assertResult("alpha\t3\nbeta\t2\n")(fileText(output.resolve("part-r-00000")))
    assertResult("omega\t1\nzeta\t1\n")(fileText(output.resolve("part-r-00001")))
    assertResult(0L)(Files.size(output.resolve("_SUCCESS")))
  }

  test("the work directory is below modules/hadoop/target") {
    outcome
    assert(workDir.toRealPath().startsWith(hadoopTarget.toRealPath()))
    assert(workDir.toRealPath() != hadoopTarget.toRealPath())
  }

  test("verify finds nothing on the real result, and comparison has real checks") {
    assertResult(Vector.empty)(LocalJobSpike.verify(outcome))
    val checks = LocalJobSpike.comparison(outcome)
    assert(checks.nonEmpty)
    assert(checks.forall(_.matches), checks)
  }

  test("runVerified returns a verified outcome and prints the evidence") {
    val bytes = new ByteArrayOutputStream
    val verified = LocalJobSpike.runVerified(
      freshWorkDir("spike-run-verified"),
      statedInput,
      classOf[SpikeTokenMapper],
      LocalJobSpike.DefaultDeadline,
      new PrintStream(bytes, true, StandardCharsets.UTF_8)
    )
    assert(verified.succeeded)
    assertResult(Vector.empty)(LocalJobSpike.verify(verified))
    val printed = bytes.toString(StandardCharsets.UTF_8)
    assert(printed.contains(verified.jobId), printed)
    assert(printed.contains("SUCCEEDED"), printed)
  }

  test("main completes on a fresh directory and leaves the hand-derived output") {
    val fresh = freshWorkDir("spike-main")
    LocalJobSpike.main(Array(fresh.toString))
    val mainOutput = LocalJobSpike.outputDir(fresh)
    assertResult(Set("_SUCCESS", "part-r-00000", "part-r-00001"))(visibleEntryNames(mainOutput))
    assertResult("alpha\t3\nbeta\t2\n")(fileText(mainOutput.resolve("part-r-00000")))
    assertResult("omega\t1\nzeta\t1\n")(fileText(mainOutput.resolve("part-r-00001")))
  }

  test("a different run gives the same part files and its own job") {
    val second = runStated(freshWorkDir("spike-repeat"))
    assertResult(outcome.partFiles)(second.partFiles)
    assert(second.jobId != outcome.jobId)
  }

  test("four concurrent jobs in this JVM do not interfere") {
    val pool = Executors.newFixedThreadPool(4)
    implicit val context: ExecutionContext = ExecutionContext.fromExecutor(pool)
    try {
      val runs = (1 to 4).map(i => Future(runStated(freshWorkDir(s"spike-concurrent-$i"))))
      val outcomes = runs.map(Await.result(_, 180.seconds))
      outcomes.foreach(o => assertResult(Vector.empty, o.jobId)(LocalJobSpike.verify(o)))
      assertResult(4)(outcomes.map(_.jobId).distinct.size)
    } finally pool.shutdownNow()
  }
}
