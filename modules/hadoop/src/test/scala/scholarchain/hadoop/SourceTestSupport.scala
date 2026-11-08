package scholarchain.hadoop

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import scholarchain.domain.{RunId, RunIdAllocator, SourceType, WireJson, WireValue}

// Shared helpers for the J02 specs. Every input is SYNTHETIC, built here or in a spec, except the
// tracked samples that OpenAlexTrackedInputsSpec names. Runs go under modules/hadoop/target only.
object SourceTestSupport {
  import DblpTestSupport.{runId as fixedRunId, snapshot, utf8}

  val job: String = SourceJobNames.Normalize

  /** Small record limits for the field-rule specs, so a bound is cheap to reach. */
  val records: OpenAlexLimits = SourceBounds.design.records

  val testBounds: SourceBounds =
    SourceBounds.design.copy(deadline = 60.seconds, killGrace = 5.seconds)

  /** Lines joined with LF, with a final LF. */
  def jsonl(lines: String*): Array[Byte] = utf8(lines.map(_ + "\n").mkString)

  /** A minimal valid OpenAlex work line. `rest` follows the `id` field. */
  def work(id: String = "W1", rest: String = """"title":"T""""): String =
    s"""{"id":"https://openalex.org/$id",$rest}"""

  /** A work with one authorship. */
  def authored(id: String, authorship: String, extra: String = ""): String =
    work(id, s""""title":"T","authorships":[$authorship]$extra""")

  def params(
      root: Path,
      input: Path,
      bounds: SourceBounds = testBounds,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      label: String = snapshot,
      source: SourceType = SourceType.OpenAlex,
      openAlexPolicy: String = SourceRunParams.UnsetOpenAlexPolicy
  ): SourceRunParams =
    SourceRunParams(
      input,
      source,
      evidence,
      label,
      run,
      root.resolve("runs"),
      PipelineTestSupport.baseCommit,
      PipelineTestSupport.treeStatement,
      splitBytes,
      reducers,
      bounds,
      openAlexPolicy
    )

  /** Runs one input through the real job, under a fresh root. */
  def runBytes(
      label: String,
      bytes: Array[Byte],
      bounds: SourceBounds = testBounds,
      seams: SourceSeams = SourceSeams.production,
      name: String = "input.jsonl",
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      run: RunId = new RunIdAllocator().allocate(),
      openAlexPolicy: String = SourceRunParams.UnsetOpenAlexPolicy
  ): SourceRunResult = {
    val root = PipelineTestSupport.freshRoot(label)
    val input = PipelineTestSupport.writeInput(root, name, bytes)
    SourcePipeline.run(
      params(root, input, bounds, run, splitBytes, reducers, openAlexPolicy = openAlexPolicy),
      seams
    )
  }

  def outputDir(result: SourceRunResult): Path =
    result.runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

  /** Every line of one named output, files sorted by name. */
  def lines(result: SourceRunResult, output: String): Vector[String] =
    PipelineTestSupport
      .regularFiles(outputDir(result).resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
      .flatMap(Files.readAllLines(_, StandardCharsets.UTF_8).asScala.toVector)

  /** Part files as `(path below the output directory, bytes)`, sorted. */
  def partFiles(result: SourceRunResult): Vector[(String, Vector[Byte])] = {
    val root = outputDir(result)
    PipelineTestSupport
      .regularFiles(root)
      .filter(_.getFileName.toString.startsWith("part-"))
      .map(file => root.relativize(file).toString -> Files.readAllBytes(file).toVector)
      .sortBy(_._1)
  }

  /** Every OPENALEX named output, `venues` included (empty under `openalex-slice-v1`). */
  def multisets(result: SourceRunResult): Map[String, Vector[String]] =
    SourceOutputs.OpenAlexV2All.map { o =>
      o.directory -> (if (Files.isDirectory(outputDir(result).resolve(o.directory)))
                        lines(result, o.directory).sorted
                      else Vector.empty)
    }.toMap

  def report(result: SourceRunResult): JobReport =
    result.jobs.find(_.job == job).getOrElse(throw new AssertionError("no J02 report"))

  def counter(result: SourceRunResult, name: CounterName): Long = report(result).counter(name)

  /** The `field-tallies` output as a map. */
  def tallies(result: SourceRunResult): Map[String, Long] =
    lines(result, SourceOutputs.FieldTallies.directory).map { line =>
      WireJson.parse(line) match {
        case Right(
              WireValue.WObject(
                Vector(("tally", WireValue.WString(n)), ("count", WireValue.WNumber(c)))
              )
            ) =>
          n -> c.toLong
        case other => throw new AssertionError("a tally line: " + other)
      }
    }.toMap

  def rejects(result: SourceRunResult): Vector[SourceRejectRecord] =
    lines(result, SourceOutputs.Rejects.directory).map(line =>
      SourceRejectRecord.read(line).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def openSource(result: SourceRunResult) =
    PublicationGate.openSource(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(result.runDir),
      result.runId,
      snapshot,
      SourceType.OpenAlex
    )

  def outcomeText(result: SourceRunResult): String =
    new String(
      Files.readAllBytes(result.runDir.resolve(SourcePipeline.RunOutcomeFile)),
      StandardCharsets.UTF_8
    )

  // ---- assembly without Hadoop ----------------------------------------------------------------

  def plainInput(bytes: Array[Byte], name: String = "input.jsonl"): DblpInput =
    DblpInput
      .open(name, new ByteArrayInputStream(bytes))
      .fold(r => throw new AssertionError(r.toString), identity)

  val lineLimits: JsonLinesLimits = SourceBounds.design.lines

  def planOf(
      bytes: Array[Byte],
      limits: JsonLinesLimits = lineLimits,
      splitBytes: Long = 1L << 30,
      name: String = "input.jsonl"
  ): Either[SourceRefusal, JsonLinesPlan] =
    JsonLinesPlanner.plan(plainInput(bytes, name), limits, splitBytes)

  def planned(
      bytes: Array[Byte],
      limits: JsonLinesLimits = lineLimits,
      splitBytes: Long = 1L << 30
  ): JsonLinesPlan =
    planOf(bytes, limits, splitBytes).fold(r => throw new AssertionError(r.toString), identity)

  /** The lines of one range of plain bytes, read as a task does: from the byte before the range. */
  def readRange(
      bytes: Array[Byte],
      range: JsonLinesRange,
      maxRecordBytes: Int = lineLimits.maxRecordBytes
  ): Either[SourceRefusal, Vector[FramedLine]] = {
    val from = Math.max(0L, range.start - 1L).toInt
    val stream = new ByteArrayInputStream(bytes, from, bytes.length - from)
    val reader = new JsonLinesLineReader(stream, from.toLong, range, maxRecordBytes, -1L)
    var out = Vector.empty[FramedLine]
    var result: Option[Either[SourceRefusal, Vector[FramedLine]]] = None
    while (result.isEmpty)
      reader.next() match {
        case Left(refusal)     => result = Some(Left(refusal))
        case Right(None)       => result = Some(Right(out))
        case Right(Some(line)) => out = out :+ line
      }
    result.get
  }

  /** Every line of a plain input, through the planner and the reader. */
  def framed(
      bytes: Array[Byte],
      maxRecordBytes: Int = lineLimits.maxRecordBytes
  ): Vector[FramedLine] = {
    val limits = lineLimits.copy(maxRecordBytes = maxRecordBytes)
    val plan = planned(bytes, limits)
    plan.ranges.flatMap(r =>
      readRange(bytes, r, maxRecordBytes).fold(e => throw new AssertionError(e.toString), identity)
    )
  }

  def assembler(
      limits: OpenAlexLimits = records,
      policy: String = OpenAlexWorkAssembly.PolicyVersion
  ): OpenAlexWorkAssembler =
    new OpenAlexWorkAssembler(
      SourceAssemblyContext
        .create(job, snapshot, fixedRunId, OffsetBasis.FileByte, limits)
        .fold(m => throw new AssertionError(m), identity),
      policy
    )

  /** The outcome of one line of text, with the tallies it produced. */
  def assemble(
      text: String,
      limits: OpenAlexLimits = records,
      policy: String = OpenAlexWorkAssembly.PolicyVersion
  ): (SourceOutcome, FieldTallies) = {
    val tallies = new FieldTallies
    val line = framed(utf8(text + "\n")).head
    (assembler(limits, policy).assemble(line, tallies), tallies)
  }

  def accepted(
      text: String,
      limits: OpenAlexLimits = records,
      policy: String = OpenAlexWorkAssembly.PolicyVersion
  ): AcceptedWork =
    assemble(text, limits, policy)._1 match {
      case a: AcceptedWork    => a
      case RejectedLine(r, _) =>
        throw new AssertionError(s"rejected ${r.reason.wire} at ${r.fieldPath}: $text")
    }

  def rejected(
      text: String,
      limits: OpenAlexLimits = records,
      policy: String = OpenAlexWorkAssembly.PolicyVersion
  ): SourceRejectRecord =
    assemble(text, limits, policy)._1 match {
      case RejectedLine(r, _) => r
      case a: AcceptedWork    => throw new AssertionError("accepted: " + text)
    }

  def bundleOf(a: AcceptedWork): SourceBundle.Parsed =
    SourceBundle.read(a.bundle).fold(m => throw new AssertionError(m), identity)
}
