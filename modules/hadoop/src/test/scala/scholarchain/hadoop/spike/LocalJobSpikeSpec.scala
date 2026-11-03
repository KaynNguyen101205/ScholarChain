package scholarchain.hadoop.spike

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.apache.hadoop.io.{IntWritable, LongWritable, Text}
import org.apache.hadoop.mapreduce.Mapper
import org.scalatest.funsuite.AnyFunSuite

import LocalJobSpike.{DefaultDeadline, InputLines}

// Test mappers. Each has the Mapper types of SpikeTokenMapper and is created by Hadoop reflection,
// so each is top-level. Their contracts are in their names: only what breaks the job differs.

object SpikeProbeMapper {
  val calls = new AtomicInteger(0)
}

// Records that map ran, then behaves as SpikeTokenMapper.
class SpikeProbeMapper extends SpikeTokenMapper {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = {
    SpikeProbeMapper.calls.incrementAndGet()
    super.map(offset, line, context)
  }
}

class SpikeThrowingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = throw new IllegalStateException("spike mapper failure on purpose")
}

// Emits each word with a count of 2, so the job succeeds with wrong totals.
class SpikeWrongCountMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    line.toString
      .split(" ", -1)
      .foreach(token => context.write(new Text(token), new IntWritable(2)))
}

object SpikeHangingMapper {
  val started = new AtomicBoolean(false)
}

// Sleeps far past the test deadline. The sleep is finite, so a missed kill cannot leak a thread
// forever, and the kill interrupts it.
class SpikeHangingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = {
    SpikeHangingMapper.started.set(true)
    Thread.sleep(60000L)
  }
}

// Emits about 7 KiB of distinct words, so the job succeeds above the output bound.
class SpikeFloodMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = (1000 until 2000).foreach { i =>
    context.write(new Text(s"a$i"), new IntWritable(1))
  }
}

class LocalJobSpikeSpec extends AnyFunSuite {

  private val specRoot = LocalJobSpike.targetRoot.resolve("hadoop-spike-spec")

  // An existing empty directory is accepted, and each call gives a new one.
  private def freshDir(): Path = {
    Files.createDirectories(specRoot)
    Files.createTempDirectory(specRoot, "job-")
  }

  private def entries(directory: Path): Set[String] =
    Using.resource(Files.list(directory))(_.iterator.asScala.map(_.getFileName.toString).toSet)

  private def tokenRun(lines: Seq[String] = InputLines): SpikeOutcome =
    LocalJobSpike.run(freshDir(), lines, classOf[SpikeTokenMapper], DefaultDeadline)

  private lazy val realOutcome = tokenRun()

  private def counter(outcome: SpikeOutcome, group: String, name: String): Option[Long] =
    outcome.counters.get(group).flatMap(_.get(name))

  test("the real job passes verification with the hand-checked result") {
    val outcome = realOutcome
    assert(LocalJobSpike.verify(outcome).isEmpty)
    assert(outcome.jobId.startsWith("job_local"))
    assertResult("SUCCEEDED")(outcome.finalState)
    assert(outcome.succeeded && !outcome.timedOut && outcome.successMarker)
    assertResult(None)(outcome.failure)
    assertResult(
      Map(
        "part-r-00000" -> Vector("alpha\t3", "beta\t2"),
        "part-r-00001" -> Vector("omega\t1", "zeta\t1")
      )
    )(outcome.partFiles)
    val group = "org.apache.hadoop.mapreduce.TaskCounter"
    assertResult(Some(3L))(counter(outcome, group, "MAP_INPUT_RECORDS"))
    assertResult(Some(7L))(counter(outcome, group, "MAP_OUTPUT_RECORDS"))
    assertResult(Some(4L))(counter(outcome, group, "REDUCE_INPUT_GROUPS"))
    assertResult(Some(7L))(counter(outcome, group, "REDUCE_INPUT_RECORDS"))
    assertResult(Some(4L))(counter(outcome, group, "REDUCE_OUTPUT_RECORDS"))
    assertResult(Some(2L))(
      counter(outcome, SpikeCounters.Group, SpikeCounters.ReduceTasksFinished)
    )
  }

  test("a second run in another directory gives the same output and record counters") {
    val again = tokenRun()
    assertResult(realOutcome.partFiles)(again.partFiles)
    assert(LocalJobSpike.verify(again).isEmpty)
  }

  test("runVerified prints the evidence and returns only a verified outcome") {
    val captured = new ByteArrayOutputStream()
    val out = new PrintStream(captured, true, StandardCharsets.UTF_8)
    val outcome = LocalJobSpike
      .runVerified(freshDir(), InputLines, classOf[SpikeTokenMapper], DefaultDeadline, out)
    val printed = captured.toString(StandardCharsets.UTF_8)
    assert(printed.contains(s"job.id=${outcome.jobId}"))
    assert(printed.contains("job.finalState=SUCCEEDED"))
    assert(printed.contains("alpha\t3"))
    assert(printed.contains("verification mismatches=0"))
  }

  test("an existing output path is refused, untouched, with no job submitted") {
    val workDir = freshDir()
    val sentinel = LocalJobSpike.outputDir(workDir).resolve("sentinel")
    Files.createDirectories(sentinel.getParent)
    Files.write(sentinel, "keep".getBytes(StandardCharsets.UTF_8))
    val before = SpikeProbeMapper.calls.get

    val refused = intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, InputLines, classOf[SpikeProbeMapper], DefaultDeadline)
    }

    assert(refused.getMessage.contains("already exists"))
    assertResult(before)(SpikeProbeMapper.calls.get)
    assertResult(Set("output"))(entries(workDir))
    assertResult(Set("sentinel"))(entries(LocalJobSpike.outputDir(workDir)))
    assertResult("keep")(new String(Files.readAllBytes(sentinel), StandardCharsets.UTF_8))
  }

  test("the probe mapper does run when nothing is refused") {
    val before = SpikeProbeMapper.calls.get
    val outcome =
      LocalJobSpike.run(freshDir(), InputLines, classOf[SpikeProbeMapper], DefaultDeadline)
    assert(LocalJobSpike.verify(outcome).isEmpty)
    assertResult(before + 3)(SpikeProbeMapper.calls.get)
  }

  test("a work directory that is not empty is refused and left alone") {
    val workDir = freshDir()
    Files.createDirectories(workDir.resolve("input"))
    intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, InputLines, classOf[SpikeTokenMapper], DefaultDeadline)
    }
    assertResult(Set("input"))(entries(workDir))
    assertResult(Set.empty[String])(entries(workDir.resolve("input")))
  }

  test("a mapper that throws gives a failing outcome") {
    val outcome =
      LocalJobSpike.run(freshDir(), InputLines, classOf[SpikeThrowingMapper], DefaultDeadline)
    assertResult("FAILED")(outcome.finalState)
    assert(!outcome.succeeded && !outcome.timedOut && !outcome.successMarker)
    assert(outcome.failure.isDefined)
    assert(LocalJobSpike.verify(outcome).nonEmpty)
    intercept[SpikeVerificationFailed] {
      LocalJobSpike.runVerified(
        freshDir(),
        InputLines,
        classOf[SpikeThrowingMapper],
        DefaultDeadline,
        new PrintStream(new ByteArrayOutputStream())
      )
    }
  }

  test("a first letter outside a to z fails the job in the partitioner") {
    val outcome = tokenRun(Vector("alpha Beta"))
    assertResult("FAILED")(outcome.finalState)
    assert(!outcome.succeeded)
  }

  test("an empty token is not dropped: it fails the job in the partitioner") {
    val outcome = tokenRun(Vector("alpha  beta"))
    assertResult("FAILED")(outcome.finalState)
    assert(!outcome.succeeded)
  }

  test("a mapper with wrong output completes and fails verification") {
    val outcome =
      LocalJobSpike.run(freshDir(), InputLines, classOf[SpikeWrongCountMapper], DefaultDeadline)
    assertResult("SUCCEEDED")(outcome.finalState)
    assert(outcome.succeeded)
    val mismatches = LocalJobSpike.verify(outcome).map(_.name).toSet
    assertResult(Set("part-r-00000", "part-r-00001"))(mismatches)
    val failed = intercept[SpikeVerificationFailed] {
      LocalJobSpike.runVerified(
        freshDir(),
        InputLines,
        classOf[SpikeWrongCountMapper],
        DefaultDeadline,
        new PrintStream(new ByteArrayOutputStream())
      )
    }
    assertResult(2)(failed.mismatches.size)
  }

  test("verify returns every mismatch, including absent evidence") {
    val tampered = realOutcome.copy(
      finalState = "FAILED",
      succeeded = false,
      timedOut = true,
      counters = Map.empty,
      partFiles = Map("part-r-00002" -> Vector("omega\t1")),
      successMarker = false
    )
    val names = LocalJobSpike.verify(tampered).map(_.name)
    assertResult(5 + LocalJobSpike.ExpectedCounters.size + 2)(names.size)
    assertResult(names.size)(names.distinct.size)
    val observed = LocalJobSpike.verify(tampered).map(_.observed).toSet
    assert(observed.contains("absent"))
    assert(observed.contains("part-r-00002"))
  }

  test("a mapper that hangs hits the deadline and the job is killed") {
    val startedAt = System.nanoTime
    val outcome =
      LocalJobSpike.run(freshDir(), InputLines, classOf[SpikeHangingMapper], 8.seconds)
    val elapsed = (System.nanoTime - startedAt).nanos
    assert(SpikeHangingMapper.started.get)
    assert(outcome.timedOut)
    assertResult("KILLED")(outcome.finalState)
    assert(!outcome.succeeded && !outcome.successMarker)
    assert(outcome.failure.exists(_.contains("timed out")))
    assert(LocalJobSpike.verify(outcome).nonEmpty)
    assert(elapsed < 8.seconds + LocalJobSpike.KillGrace + 5.seconds, s"took $elapsed")
  }

  test("input of exactly the bound runs, and one byte more is refused before any write") {
    val atBound = Vector.fill(1024)("abc")
    val outcome = tokenRun(atBound)
    assert(outcome.succeeded)
    assertResult(Map("part-r-00000" -> Vector("abc\t1024"), "part-r-00001" -> Vector.empty))(
      outcome.partFiles
    )

    val workDir = freshDir()
    val refused = intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, atBound :+ "", classOf[SpikeTokenMapper], DefaultDeadline)
    }
    assert(refused.getMessage.contains("4097"))
    assertResult(Set.empty[String])(entries(workDir))
  }

  test("output above the bound is a failing outcome and is not read") {
    val outcome =
      LocalJobSpike.run(freshDir(), InputLines, classOf[SpikeFloodMapper], DefaultDeadline)
    assertResult("SUCCEEDED")(outcome.finalState)
    assert(outcome.outputBytes > LocalJobSpike.MaxOutputBytes)
    assert(!outcome.succeeded)
    assert(outcome.failure.exists(_.contains("above")))
    assertResult(Map.empty[String, Vector[String]])(outcome.partFiles)
    assert(LocalJobSpike.verify(outcome).nonEmpty)
  }

  test("a work directory outside modules/hadoop/target is refused") {
    val target = LocalJobSpike.targetRoot
    val outside = Vector(
      Paths.get("modules/hadoop/target/hadoop-spike-relative"),
      target,
      target.getParent.resolve("hadoop-spike-outside"),
      target.resolve("..").resolve("hadoop-spike-outside")
    )
    outside.foreach { workDir =>
      intercept[SpikeRefused] {
        LocalJobSpike.run(workDir, InputLines, classOf[SpikeTokenMapper], DefaultDeadline)
      }
    }
    assert(!Files.exists(target.getParent.resolve("hadoop-spike-outside")))
  }

  test("the target directory is found from either class location, and from no other") {
    val target = LocalJobSpike.targetRoot
    val buildRoot = target.getParent.getParent.getParent
    val testClasses = target.resolve("scala-3.3.9").resolve("test-classes")
    val copiedJar = buildRoot.resolve("target").resolve("bg-jobs").resolve("hadoop-tests.jar")
    assertResult(Some(target))(LocalJobSpike.targetRootFrom(testClasses))
    assertResult(Some(target))(LocalJobSpike.targetRootFrom(copiedJar))
    assertResult(None)(LocalJobSpike.targetRootFrom(buildRoot.getParent))
  }

  test("a symbolic link that leaves modules/hadoop/target is refused") {
    val link = freshDir().resolve("leaving")
    Files.createSymbolicLink(link, LocalJobSpike.targetRoot.getParent)
    intercept[SpikeRefused] {
      LocalJobSpike.run(
        link.resolve("hadoop-spike-outside"),
        InputLines,
        classOf[SpikeTokenMapper],
        DefaultDeadline
      )
    }
    assert(!Files.exists(LocalJobSpike.targetRoot.getParent.resolve("hadoop-spike-outside")))
  }

  private def assertUnresolvableRefused(workDir: Path, resolving: String): Unit = {
    val before = SpikeProbeMapper.calls.get
    val refused = intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, InputLines, classOf[SpikeProbeMapper], DefaultDeadline)
    }
    assert(refused.getMessage.contains(resolving))
    assertResult(before)(SpikeProbeMapper.calls.get)
  }

  test("a dangling symbolic link that points inside the target is refused with no write") {
    val parent = freshDir()
    val link = parent.resolve("dangling")
    val destination = parent.resolve("not-there")
    Files.createSymbolicLink(link, destination)

    assertUnresolvableRefused(link, "cannot be resolved")
    assertUnresolvableRefused(link.resolve("child"), "cannot be resolved")

    assertResult(Set("dangling"))(entries(parent))
    assert(!Files.exists(destination, LinkOption.NOFOLLOW_LINKS))
  }

  test("a symbolic link loop is refused with no write") {
    val parent = freshDir()
    val link = parent.resolve("loop")
    Files.createSymbolicLink(link, link)

    assertUnresolvableRefused(link, "cannot be resolved")

    assertResult(Set("loop"))(entries(parent))
  }

  test("a work directory below a regular file is refused with no write") {
    val parent = freshDir()
    val file = parent.resolve("file")
    Files.write(file, "keep".getBytes(StandardCharsets.UTF_8))

    assertUnresolvableRefused(file.resolve("child"), "cannot be resolved")

    assertResult(Set("file"))(entries(parent))
    assertResult("keep")(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
  }

  test("a deadline that is not positive is refused before any write") {
    val workDir = freshDir()
    intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, InputLines, classOf[SpikeTokenMapper], Duration.Zero)
    }
    assertResult(Set.empty[String])(entries(workDir))
  }

  test("main refuses a bad argument list instead of finishing") {
    intercept[SpikeRefused](LocalJobSpike.main(Array.empty))
    intercept[SpikeRefused](LocalJobSpike.main(Array("relative/directory")))
  }
}
