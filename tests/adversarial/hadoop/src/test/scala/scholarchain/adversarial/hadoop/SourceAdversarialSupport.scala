package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.Mapper
import scholarchain.domain.{RunId, RunIdAllocator, SourceType, WireJson, WireValue}
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent J02 tests of work order 4C-TEST-ADVERSARIAL-1.
//
// Every expectation in the specs is written from the frozen design, 08-frozen-design.md and
// 11-frozen-design-addendum-1.md, and from the J02 section of modules/hadoop/JOBS.md, never from
// hadoop-engineer's tests. This file only builds synthetic inputs, runs the public driver
// `SourcePipeline.run`, and reads what it wrote. Published output is read only through
// `PublicationGate.openSource`. Physical files of a failed run are read directly, because no gate
// would accept them. Every input built here is synthetic and invented. Nothing here deletes.
object SourceAdversarialSupport {

  val Snapshot = "adv-openalex-synthetic"
  val BaseCommit = "0000000000000000000000000000000000000000"
  val TreeStatement = "test-engineer adversarial J02 run on an uncommitted working tree"
  val Job: String = SourceJobNames.Normalize

  // The two OpenAlex J02 labels (JOBS.md J02, "Two OpenAlex labels", 4C-HE-1), written as literals
  // so that a test pinning one does not follow a change of the production default. A run built
  // without `openAlexPolicy` uses the production default, `openalex-slice-v2` since 4C-HE-1.
  val OpenAlexV1 = "openalex-slice-v1"
  val OpenAlexV2 = "openalex-slice-v2"

  def freshRunId(): RunId = new RunIdAllocator().allocate()
  def localFs: FileSystem = FileSystem.getLocal(new Configuration())
  def hadoopPath(path: Path): HadoopPath = new HadoopPath(path.toUri)
  def localOf(path: HadoopPath): Path = Paths.get(path.toUri)
  def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  // ---- JSON text builders -----------------------------------------------------------------------

  /** A JSON string literal. */
  def s(text: String): String = ujson.write(ujson.Str(text))

  /** An object from fields whose values are JSON text, in the given order (duplicates allowed). */
  def obj(fields: (String, String)*): String =
    fields.map { case (k, v) => s(k) + ":" + v }.mkString("{", ",", "}")

  def arr(items: String*): String = items.mkString("[", ",", "]")

  def workUrl(n: Long): String = "https://openalex.org/W" + n
  def workId(n: Long): String = "openalex:W" + n

  def author(
      id: Option[String] = Some("https://openalex.org/A7100000001"),
      name: String = "Adv Author One",
      extra: Seq[(String, String)] = Nil
  ): String =
    obj((id.map(i => "id" -> s(i)).toSeq ++ Seq("display_name" -> s(name)) ++ extra)*)

  def authorship(
      name: String = "Adv Author One",
      author: String = SourceAdversarialSupport.author(),
      extra: Seq[(String, String)] = Nil
  ): String = obj((Seq("author" -> author, "raw_author_name" -> s(name)) ++ extra)*)

  def institution(id: String, name: String, ror: Option[String] = None): String =
    obj((Seq("id" -> s(id), "display_name" -> s(name)) ++ ror.map(r => "ror" -> s(r)).toSeq)*)

  def topic(id: String, name: String, score: Option[String] = None): String =
    obj((Seq("id" -> s(id), "display_name" -> s(name)) ++ score.map("score" -> _).toSeq)*)

  /** A minimal valid OpenAlex work line. `fields` replace or extend the default fields by name;
    * `drop` removes default fields; `raw` appends fields verbatim (for duplicate keys).
    */
  def work(
      n: Long,
      fields: Seq[(String, String)] = Nil,
      drop: Set[String] = Set.empty,
      raw: Seq[(String, String)] = Nil
  ): String = {
    val defaults = Vector(
      "id" -> s(workUrl(n)),
      "title" -> s("Synthetic adversarial work " + n),
      "authorships" -> arr(authorship())
    )
    val replaced = defaults.filterNot { case (k, _) => drop(k) || fields.exists(_._1 == k) }
    obj((replaced ++ fields ++ raw)*)
  }

  // ---- runs -------------------------------------------------------------------------------------

  /** One run of the public driver, with everything a test needs to read it back. */
  final case class SRun(root: Path, input: Path, params: SourceRunParams, result: SourceRunResult) {
    def runDir: Path = result.runDir
    def outcome: RunOutcome = result.outcome
    def runId: RunId = result.runId
    def snapshot: String = params.snapshot
    def report: Option[JobReport] = result.jobs.find(_.job == Job)
    def counter(name: CounterName): Long = report.map(_.counter(name)).getOrElse(0L)
    def counter(group: String, name: String): Long =
      report.flatMap(_.counters.get(group)).flatMap(_.get(name)).getOrElse(0L)
    def outputDir: Path = runDir.resolve(Job).resolve(PublicationLayout.OutputDirName)
    def describe: String =
      s"outcome=${outcome.wire} detail=${result.detail} refusal=${result.refusal} " +
        s"completion=${result.sourceRunCompletion} published=${result.sourcePublished}"
  }

  def stage(label: String, bytes: Array[Byte], fileName: String = "input.jsonl"): (Path, Path) = {
    val root = freshWorkDir(label)
    val input = Files.createDirectories(root.resolve("input")).resolve(fileName)
    Files.write(input, bytes)
    (root, input)
  }

  def paramsFor(
      root: Path,
      input: Path,
      bounds: SourceBounds = SourceBounds.design,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      runId: RunId = freshRunId(),
      snapshot: String = Snapshot,
      source: SourceType = SourceType.OpenAlex,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      openAlexPolicy: Option[String] = None
  ): SourceRunParams = {
    val params = SourceRunParams(
      input,
      source,
      evidence,
      snapshot,
      runId,
      root.resolve("runs"),
      BaseCommit,
      TreeStatement,
      splitBytes,
      reducers,
      bounds
    )
    openAlexPolicy.fold(params)(p => params.copy(openAlexPolicy = p))
  }

  def runParams(
      root: Path,
      params: SourceRunParams,
      seams: SourceSeams = SourceSeams.production
  ): SRun = SRun(root, params.input, params, SourcePipeline.run(params, seams))

  def runBytes(
      label: String,
      bytes: Array[Byte],
      bounds: SourceBounds = SourceBounds.design,
      seams: SourceSeams = SourceSeams.production,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      fileName: String = "input.jsonl"
  ): SRun = {
    val (root, input) = stage(label, bytes, fileName)
    runParams(root, paramsFor(root, input, bounds, splitBytes, reducers), seams)
  }

  def runLines(
      label: String,
      lines: Seq[String],
      bounds: SourceBounds = SourceBounds.design
  ): SRun =
    runBytes(label, utf8(lines.map(_ + "\n").mkString), bounds)

  /** The byte offset of each line's first byte when `lines` are joined with LF. */
  def offsets(lines: Seq[Array[Byte]]): Vector[Long] =
    lines.scanLeft(0L)((at, line) => at + line.length + 1L).toVector.dropRight(1)

  def joinBytes(lines: Seq[Array[Byte]]): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream()
    lines.foreach { l => out.write(l); out.write('\n') }
    out.toByteArray
  }

  // ---- reading ----------------------------------------------------------------------------------

  def openSource(run: SRun): Either[PublicationRefused, PublishedOutput] =
    PublicationGate.openSource(
      localFs,
      hadoopPath(run.runDir),
      run.runId,
      run.snapshot,
      SourceType.OpenAlex
    )

  def linesOf(file: Path): Vector[String] = {
    val text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
    if (text.isEmpty) Vector.empty else text.split("\n", -1).toVector.dropRight(1)
  }

  /** Lines of one named output, read through openSource. A refusal fails the calling test. */
  def published(run: SRun, output: NamedOutput): Vector[String] =
    openSource(run) match {
      case Left(refused) => throw new AssertionError(s"not published: $refused; ${run.describe}")
      case Right(out)    => out.paths(output).flatMap(p => linesOf(localOf(p)))
    }

  /** The same tolerant walk as `DblpAdversarialSupport.regularFiles` (4J-0 G-3). */
  def regularFiles(root: Path): Vector[Path] = DblpAdversarialSupport.regularFiles(root)

  def physicalLines(run: SRun, output: String): Vector[String] =
    regularFiles(run.outputDir.resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.toString)
      .flatMap(linesOf)

  def treeDigest(root: Path): Map[String, String] = DblpAdversarialSupport.treeDigest(root)

  def jsonObject(text: String): Map[String, WireValue] =
    WireJson.parse(text) match {
      case Right(WireValue.WObject(fields)) => fields.toMap
      case other => throw new AssertionError(s"not a JSON object: $other")
    }

  def str(fields: Map[String, WireValue], name: String): Option[String] =
    fields.get(name).collect { case WireValue.WString(v) => v }

  def num(fields: Map[String, WireValue], name: String): Option[Long] =
    fields.get(name).collect { case WireValue.WNumber(v) => v.toLong }

  /** Rejects read through the gate, keyed by line offset: (reason, fieldPath). */
  def rejectsByOffset(lines: Vector[String]): Map[Long, (String, Option[String])] =
    lines.map { line =>
      val r = SourceRejectRecord.read(line) match {
        case Right(v) => v
        case Left(e)  => throw new AssertionError("a reject line does not read: " + e)
      }
      r.offset -> (r.reason.wire, r.fieldPath)
    }.toMap

  /** `{"tally":name,"count":n}` lines as a map. */
  def tallies(lines: Vector[String]): Map[String, Long] =
    lines.map { l =>
      val f = jsonObject(l)
      str(f, "tally").get -> num(f, "count").get
    }.toMap

  def measure(text: String): Unit = println("ADVERSARIAL-MEASURE " + text)

  // ---- small bounds -----------------------------------------------------------------------------

  def withRecords(f: OpenAlexLimits => OpenAlexLimits): SourceBounds =
    SourceBounds.design.copy(records = f(SourceBounds.design.records))

  def withLines(f: JsonLinesLimits => JsonLinesLimits): SourceBounds =
    SourceBounds.design.copy(lines = f(SourceBounds.design.lines))
}

/** A J02 mapper that fails every task attempt on its first line, after nothing was written. It
  * places a task failure for G10, through the `customize` seam. Synthetic.
  */
class AdvFailingSourceMapper extends SourceNormalizeMapper {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = throw new IllegalStateException("adversarial task failure (synthetic)")
}

/** A J02 mapper that writes its normal output for each line and then fails on the last line of the
  * input, so physical partial files can exist when the job fails. Synthetic.
  */
class AdvLateFailingSourceMapper extends SourceNormalizeMapper {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = {
    super.map(offset, line, context)
    if (line.retained.startsWith("{\"fail\"".getBytes(StandardCharsets.UTF_8)))
      throw new IllegalStateException("adversarial late task failure (synthetic)")
  }
}

/** A JobControl whose every method but `submit` throws, for G8. */
final class AdvThrowingControl(inner: JobControl, after: String) extends JobControl {
  def submit(): Unit = inner.submit()
  private def boom(what: String): Nothing = throw new IllegalStateException("adv " + what)
  def isComplete: Boolean = if (after == "isComplete") boom("isComplete") else inner.isComplete
  def succeeded: Boolean = if (after == "succeeded") boom("succeeded") else inner.succeeded
  def kill(): Unit = inner.kill()
  def jobId: String = if (after == "jobId") boom("jobId") else inner.jobId
  def finalState: String = if (after == "finalState") boom("finalState") else inner.finalState
  def counters: Map[String, Map[String, Long]] =
    if (after == "counters") boom("counters") else inner.counters
}
