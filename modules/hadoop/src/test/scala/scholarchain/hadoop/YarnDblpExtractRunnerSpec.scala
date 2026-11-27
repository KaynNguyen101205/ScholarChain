package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// The YARN demonstration runner, run through its local framework flag against the real sample.
class YarnDblpExtractRunnerSpec extends AnyFunSuite {

  private def localArgs(root: Path, input: Path): Seq[String] =
    Seq(
      "--input",
      input.toAbsolutePath.toString,
      "--output",
      root.resolve("j01").toAbsolutePath.toString,
      "--demo-run-id",
      "demo-test-01",
      "--framework",
      "local",
      "--scratch",
      root.resolve("scratch").toAbsolutePath.toString
    )

  private def parsed(args: Seq[String]): YarnExtractArguments =
    YarnExtractArguments.parse(args).fold(m => throw new AssertionError(m), identity)

  private def refusal(args: Seq[String]): String =
    YarnExtractArguments.parse(args).left.getOrElse(throw new AssertionError("accepted"))

  private val base = Seq(
    "--input",
    "s3://bucket/in.xml",
    "--output",
    "s3://bucket/out",
    "--demo-run-id",
    "demo-test-01"
  )

  test("local run on the real sample: MAP_INPUT_RECORDS is 10 and outputs equal the driver's J01") {
    val reference =
      DblpPipeline.run(params(freshRoot("yarn-ref"), repositoryRoot.resolve(realSample)))
    assertResult(RunOutcome.Succeeded, reference.detail)(reference.outcome)
    val root = freshRoot("yarn-local")
    val args = parsed(localArgs(root, repositoryRoot.resolve(realSample)))
    val result = YarnDblpExtractRunner.run(args)
    assert(result.success)
    assertResult(10L)(result.mapInputRecords)
    assertResult(10L)(result.input)
    assertResult(10L)(result.accepted)
    assertResult(0L)(result.rejected)
    assert(result.applicationId.startsWith("application_"), result.applicationId)
    ExtractOutputs.All.foreach { output =>
      assertResult(
        lines(reference, JobNames.Extract, output.directory).size.toLong,
        output.directory
      )(result.outputLines(output.directory))
    }
    assertResult(10L)(result.outputLines("works"))
    val names = regularFiles(root).map(_.getFileName.toString)
    assert(!names.exists(_.contains("completion")), names)
    assert(YarnDblpExtractRunner.report(args, result).contains("MAP_INPUT_RECORDS=10"))
  }

  test("an output that already exists is refused before a job is submitted") {
    val root = freshRoot("yarn-exists")
    Files.createDirectories(root.resolve("j01"))
    val args = parsed(localArgs(root, repositoryRoot.resolve(realSample)))
    assertThrows[IllegalArgumentException](YarnDblpExtractRunner.run(args))
  }

  test("arguments: defaults are yarn, 2 reducers and a 1 GiB split") {
    val args = parsed(base)
    assertResult("yarn")(args.framework)
    assertResult(2)(args.reducers)
    assertResult(1L << 30)(args.splitBytes)
    assertResult(None)(args.scratch)
  }

  test("arguments: each required argument is needed") {
    Vector("--input", "--output", "--demo-run-id").foreach { key =>
      val without = base.grouped(2).filterNot(_.head == key).flatten.toSeq
      assert(refusal(without).contains(key), key)
    }
  }

  test("arguments: unknown, repeated and valueless arguments are refused") {
    assert(refusal(base ++ Seq("--bogus", "x")).contains("unknown"))
    assert(refusal(base ++ Seq("--input", "s3://bucket/other")).contains("repeated"))
    assert(refusal(base ++ Seq("--reducers")).contains("no value"))
  }

  test("arguments: framework, reducers, split, run id, scratch and path rules") {
    assert(refusal(base ++ Seq("--framework", "spark")).contains("yarn or local"))
    assert(refusal(base ++ Seq("--reducers", "0")).contains("--reducers"))
    assert(refusal(base ++ Seq("--split-bytes", "10")).contains("--split-bytes"))
    assert(refusal(base.take(4) ++ Seq("--demo-run-id", "bad id!")).contains("--demo-run-id"))
    assert(refusal(base ++ Seq("--scratch", "/tmp/x")).contains("local only"))
    assert(refusal(base ++ Seq("--framework", "local")).contains("needs --scratch"))
    assert(
      refusal(Seq("--input", "s3://b/x", "--output", "s3://b/x", "--demo-run-id", "demo-test-01"))
        .contains("must differ")
    )
  }
}
