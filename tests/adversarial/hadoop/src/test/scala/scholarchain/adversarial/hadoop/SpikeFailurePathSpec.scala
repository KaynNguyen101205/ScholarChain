package scholarchain.adversarial.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.spike.{
  LocalJobSpike,
  SpikeOutcome,
  SpikeTokenMapper,
  SpikeVerificationFailed
}

import AdversarialHadoopSupport._

// Failure paths of the spike, driven through real jobs. A failed, wrong or stuck job must never
// pass as a verified success, and a verifier that always passes must be caught here.
class SpikeFailurePathSpec extends AnyFunSuite {

  private val stated = Vector("alpha beta alpha", "omega beta alpha", "zeta")
  private val generous = LocalJobSpike.DefaultDeadline
  // The one short deadline. It must outlast job start-up under parallel suites, because the hang
  // tests also assert that the mapper started.
  private val short = 8.seconds

  private def discard = new PrintStream(new ByteArrayOutputStream, true, StandardCharsets.UTF_8)

  private def assertNotVerifiable(outcome: SpikeOutcome): Unit =
    assert(LocalJobSpike.verify(outcome).nonEmpty, outcome)

  private def successMarkerOnDisk(workDir: Path): Boolean =
    Files.exists(LocalJobSpike.outputDir(workDir).resolve("_SUCCESS"))

  private def mapped(outcome: SpikeOutcome, name: String): Long =
    outcome.counters(TaskCounterGroup)(name)

  private lazy val real: SpikeOutcome =
    LocalJobSpike.run(
      freshWorkDir("failure-baseline"),
      stated,
      classOf[SpikeTokenMapper],
      generous
    )

  test("a throwing mapper fails the job, and the failure does not verify") {
    val workDir = freshWorkDir("failure-throwing")
    val outcome = LocalJobSpike.run(workDir, stated, classOf[ThrowingMapper], generous)
    assertResult("FAILED")(outcome.finalState)
    assert(!outcome.succeeded)
    assert(!outcome.timedOut)
    assert(!outcome.successMarker)
    assert(outcome.failure.isDefined)
    assert(!successMarkerOnDisk(workDir))
    assertNotVerifiable(outcome)
  }

  test("runVerified throws for a throwing mapper") {
    val workDir = freshWorkDir("failure-throwing-verified")
    val failed = intercept[SpikeVerificationFailed] {
      LocalJobSpike.runVerified(workDir, stated, classOf[ThrowingMapper], generous, discard)
    }
    assert(failed.mismatches.nonEmpty)
    assert(failed.mismatches.forall(!_.matches))
  }

  test("wrong values with right record counts produce mismatches") {
    val outcome =
      LocalJobSpike.run(freshWorkDir("failure-doubling"), stated, classOf[DoublingMapper], generous)
    // The job itself is healthy, and its output is the hand-derived wrong answer.
    assert(outcome.succeeded)
    assertResult(
      Map(
        "part-r-00000" -> Vector("alpha\t6", "beta\t4"),
        "part-r-00001" -> Vector("omega\t2", "zeta\t2")
      )
    )(outcome.partFiles)
    assertResult(7L)(mapped(outcome, "MAP_OUTPUT_RECORDS"))
    val mismatches = LocalJobSpike.verify(outcome)
    assertResult(2, mismatches)(mismatches.size)
    assert(mismatches.forall(check => check.expected != check.observed))
  }

  test("runVerified throws for wrong values, reporting the same mismatches") {
    val failed = intercept[SpikeVerificationFailed] {
      LocalJobSpike.runVerified(
        freshWorkDir("failure-doubling-verified"),
        stated,
        classOf[DoublingMapper],
        generous,
        discard
      )
    }
    assertResult(2, failed.mismatches)(failed.mismatches.size)
  }

  test("a lost key produces mismatches and makes runVerified throw") {
    val outcome =
      LocalJobSpike.run(freshWorkDir("failure-dropping"), stated, classOf[DroppingMapper], generous)
    assert(outcome.succeeded)
    assertResult(6L)(mapped(outcome, "MAP_OUTPUT_RECORDS"))
    assertResult(3L)(mapped(outcome, "REDUCE_INPUT_GROUPS"))
    assertResult(Vector("omega\t1"))(outcome.partFiles("part-r-00001"))
    assertNotVerifiable(outcome)
    intercept[SpikeVerificationFailed] {
      LocalJobSpike.runVerified(
        freshWorkDir("failure-dropping-verified"),
        stated,
        classOf[DroppingMapper],
        generous,
        discard
      )
    }
  }

  test("the correct mapper on a different input does not verify") {
    val outcome = LocalJobSpike.run(
      freshWorkDir("failure-other-input"),
      Vector("alpha beta", "omega"),
      classOf[SpikeTokenMapper],
      generous
    )
    assert(outcome.succeeded)
    assertResult(2L)(mapped(outcome, "MAP_INPUT_RECORDS"))
    assertNotVerifiable(outcome)
  }

  test("output above the bound is a failing outcome and is not read") {
    val outcome = LocalJobSpike.run(
      freshWorkDir("failure-flood"),
      Vector("alpha"),
      classOf[FloodingMapper],
      generous
    )
    assert(!outcome.succeeded)
    assertResult(Map.empty)(outcome.partFiles)
    assert(outcome.failure.isDefined)
    assertNotVerifiable(outcome)
  }

  test("a hanging mapper hits a short deadline and the result does not verify") {
    val workDir = freshWorkDir("failure-hanging")
    val startedAt = System.nanoTime
    try {
      val outcome = LocalJobSpike.run(workDir, stated, classOf[HangingMapper], short)
      val elapsed = (System.nanoTime - startedAt).nanos
      assert(HangingMapper.started.get, "the deadline passed before the mapper started")
      assert(outcome.timedOut)
      assert(!outcome.succeeded)
      assert(!outcome.successMarker)
      assert(outcome.failure.isDefined)
      assert(elapsed >= short, elapsed)
      assert(elapsed < short + LocalJobSpike.KillGrace + 30.seconds, elapsed)
      assert(!successMarkerOnDisk(workDir))
      assertNotVerifiable(outcome)
    } finally HangingMapper.release.countDown()
  }

  test("a mapper that ignores interruption still ends in a bounded, failing outcome") {
    val workDir = freshWorkDir("failure-stubborn")
    val startedAt = System.nanoTime
    try {
      val outcome = LocalJobSpike.run(workDir, stated, classOf[StubbornMapper], short)
      val elapsed = (System.nanoTime - startedAt).nanos
      assert(StubbornMapper.started.get, "the deadline passed before the mapper started")
      assert(outcome.timedOut)
      assert(!outcome.succeeded)
      assert(elapsed < short + LocalJobSpike.KillGrace + 30.seconds, elapsed)
      assertNotVerifiable(outcome)
    } finally StubbornMapper.release.countDown()
  }

  // ---- mutating a real successful outcome -----------------------------------------------------

  private val partZero = "part-r-00000"
  private val partOne = "part-r-00001"

  private def withPart(outcome: SpikeOutcome, name: String, lines: Vector[String]) =
    outcome.copy(partFiles = outcome.partFiles.updated(name, lines))

  private def withCounter(outcome: SpikeOutcome, group: String, name: String, value: Long) =
    outcome.copy(counters =
      outcome.counters.updated(group, outcome.counters(group).updated(name, value))
    )

  private def withoutCounter(outcome: SpikeOutcome, group: String, name: String) =
    outcome.copy(counters = outcome.counters.updated(group, outcome.counters(group) - name))

  private val countersUnderTest: Vector[(String, String, Long)] = Vector(
    (TaskCounterGroup, "MAP_INPUT_RECORDS", 3L),
    (TaskCounterGroup, "MAP_OUTPUT_RECORDS", 7L),
    (TaskCounterGroup, "REDUCE_INPUT_GROUPS", 4L),
    (TaskCounterGroup, "REDUCE_INPUT_RECORDS", 7L),
    (TaskCounterGroup, "REDUCE_OUTPUT_RECORDS", 4L),
    ("scholarchain.hadoop.spike", "REDUCE_TASKS_FINISHED", 2L)
  )

  private val outputMutations: Vector[(String, SpikeOutcome => SpikeOutcome)] = Vector(
    "a value changes" -> (withPart(_, partZero, Vector("alpha\t4", "beta\t2"))),
    "a key changes" -> (withPart(_, partZero, Vector("alfa\t3", "beta\t2"))),
    "a line is dropped" -> (withPart(_, partZero, Vector("alpha\t3"))),
    "a line is added" -> (withPart(_, partZero, Vector("alpha\t3", "beta\t2", "gamma\t1"))),
    "lines swap order" -> (withPart(_, partZero, Vector("beta\t2", "alpha\t3"))),
    "the tab becomes a space" -> (withPart(_, partZero, Vector("alpha 3", "beta\t2"))),
    "a line gains trailing text" -> (withPart(_, partZero, Vector("alpha\t3 ", "beta\t2"))),
    "the second file changes" -> (withPart(_, partOne, Vector("omega\t1", "zeta\t2"))),
    "a file is emptied" -> (withPart(_, partOne, Vector.empty)),
    "a file is removed" -> (o => o.copy(partFiles = o.partFiles - partOne)),
    "all files are removed" -> (_.copy(partFiles = Map.empty)),
    "a file is added" -> (withPart(_, "part-r-00002", Vector("x\t1"))),
    "a file is renamed" -> (o =>
      o.copy(partFiles = (o.partFiles - partOne).updated("part-00001", o.partFiles(partOne)))
    ),
    "lines swap between files" -> (o =>
      o.copy(partFiles = Map(partZero -> o.partFiles(partOne), partOne -> o.partFiles(partZero)))
    )
  )

  private val statusMutations: Vector[(String, SpikeOutcome => SpikeOutcome)] = Vector(
    "the marker disappears" -> (_.copy(successMarker = false)),
    "the job is not successful" -> (_.copy(succeeded = false)),
    "the job timed out" -> (_.copy(timedOut = true)),
    "the state is FAILED" -> (_.copy(finalState = "FAILED")),
    "the state is KILLED" -> (_.copy(finalState = "KILLED"))
  )

  private def undetected(mutations: Vector[(String, SpikeOutcome => SpikeOutcome)]) =
    mutations.filter { case (_, mutate) => LocalJobSpike.verify(mutate(real)).isEmpty }.map(_._1)

  test("the unmutated outcome verifies, so each mutation below is the only change") {
    assertResult(Vector.empty)(LocalJobSpike.verify(real))
  }

  test("verify detects every mutation of the output files") {
    assertResult(Vector.empty)(undetected(outputMutations))
  }

  test("verify detects every mutation of the job status") {
    assertResult(Vector.empty)(undetected(statusMutations))
  }

  test("verify detects every counter moved up, moved down, zeroed or removed") {
    val mutations = countersUnderTest.flatMap { case (group, name, value) =>
      Vector[(String, SpikeOutcome => SpikeOutcome)](
        s"$name + 1" -> (withCounter(_, group, name, value + 1L)),
        s"$name - 1" -> (withCounter(_, group, name, value - 1L)),
        s"$name = 0" -> (withCounter(_, group, name, 0L)),
        s"$name removed" -> (withoutCounter(_, group, name))
      )
    }
    assertResult(24)(mutations.size)
    assertResult(Vector.empty)(undetected(mutations))
  }

  test("verify detects a whole counter group going missing") {
    val mutations = Vector[(String, SpikeOutcome => SpikeOutcome)](
      "task counters" -> (o => o.copy(counters = o.counters - TaskCounterGroup)),
      "custom counters" -> (o => o.copy(counters = o.counters - "scholarchain.hadoop.spike")),
      "all counters" -> (_.copy(counters = Map.empty))
    )
    assertResult(Vector.empty)(undetected(mutations))
  }

  test("a mismatch names both the expected and the observed value") {
    val mutated = withPart(real, partZero, Vector("alpha\t4", "beta\t2"))
    val mismatches = LocalJobSpike.verify(mutated)
    assertResult(1, mismatches)(mismatches.size)
    assert(mismatches.head.observed.contains("alpha"), mismatches)
    assert(mismatches.head.observed.contains("4"), mismatches)
    assert(mismatches.head.expected.contains("3"), mismatches)
  }
}
