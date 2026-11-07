package scholarchain.adversarial.hadoop

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import scholarchain.domain.{RunId, RunIdAllocator, WireJson, WireValue}
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent DBLP slice tests of work order 4B2-TEST-1.
//
// Every expectation in the specs is written by hand from the specification: 00-work-order.txt,
// 04-design-addendum-1.md and 01-frozen-design.md. This file only builds inputs, runs the public
// driver `DblpPipeline.run`, and reads what it wrote. Published output is read only through
// `PublicationGate`, as a downstream consumer must. Physical files of a failed run are read
// directly, because no gate would accept them.
//
// Every run writes below a fresh directory in modules/hadoop/target/adversarial-hadoop. Nothing
// here deletes anything.
object DblpAdversarialSupport {

  val Snapshot = "adv-synthetic"
  val BaseCommit = "0000000000000000000000000000000000000000"
  val TreeStatement = "test-engineer adversarial run on an uncommitted working tree"

  def freshRunId(): RunId = new RunIdAllocator().allocate()

  def localFs: FileSystem = FileSystem.getLocal(new Configuration())

  def hadoopPath(path: Path): HadoopPath = new HadoopPath(path.toUri)

  /** One run of the public driver, with everything a test needs to read it back. */
  final case class Run(root: Path, input: Path, params: PipelineParams, result: PipelineResult) {
    def runDir: Path = result.runDir
    def outcome: RunOutcome = result.outcome
    def runId: RunId = result.runId
    def snapshot: String = params.snapshot

    def report(job: String): Option[JobReport] = result.jobs.find(_.job == job)

    def counter(job: String, name: CounterName): Long =
      report(job).map(_.counter(name)).getOrElse(0L)

    def extract(name: CounterName): Long = counter(JobNames.Extract, name)
    def team(name: CounterName): Long = counter(JobNames.Team, name)
    def pairs(name: CounterName): Long = counter(JobNames.Pairs, name)

    def outputDir(job: String): Path = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

    def describe: String =
      s"outcome=${outcome.wire} detail=${result.detail} refusal=${result.refusal} " +
        s"kill=${result.killStates.map(_.wire)} jobs=${result.jobs.map(_.job)}"
  }

  /** A fresh root holding `input/<fileName>` with `bytes`, and `runs/` for the run root. */
  def stage(label: String, fileName: String, bytes: Array[Byte]): (Path, Path) = {
    val root = freshWorkDir(label)
    val input = Files.createDirectories(root.resolve("input")).resolve(fileName)
    Files.write(input, bytes)
    (root, input)
  }

  def paramsFor(
      root: Path,
      input: Path,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      bounds: PipelineBounds = PipelineBounds.design,
      declarations: Option[Path] = None,
      runId: RunId = freshRunId(),
      snapshot: String = Snapshot,
      evidence: EvidenceClass = EvidenceClass.Synthetic,
      runRoot: Option[Path] = None
  ): PipelineParams =
    PipelineParams(
      input = input,
      evidenceClass = evidence,
      snapshot = snapshot,
      runId = runId,
      runRoot = runRoot.getOrElse(root.resolve("runs")),
      baseCommit = BaseCommit,
      treeStatement = TreeStatement,
      splitBytes = splitBytes,
      reducers = reducers,
      declarations = declarations,
      bounds = bounds
    )

  def runParams(
      root: Path,
      params: PipelineParams,
      seams: PipelineSeams = PipelineSeams.production
  ): Run = Run(root, params.input, params, DblpPipeline.run(params, seams))

  def runBytes(
      label: String,
      bytes: Array[Byte],
      fileName: String = "input.xml",
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      bounds: PipelineBounds = PipelineBounds.design,
      declarations: Option[Path] = None,
      seams: PipelineSeams = PipelineSeams.production,
      runId: RunId = freshRunId(),
      snapshot: String = Snapshot
  ): Run = {
    val (root, input) = stage(label, fileName, bytes)
    val params =
      paramsFor(root, input, splitBytes, reducers, bounds, declarations, runId, snapshot)
    runParams(root, params, seams)
  }

  // ---- documents ------------------------------------------------------------------------------

  def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  /** Character data with the three characters that XML text and attributes cannot hold raw. */
  def esc(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

  val XmlDeclaration = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"

  def documentText(records: Seq[String], prolog: String = XmlDeclaration): String =
    prolog + "<dblp>\n" + records.map(_ + "\n").mkString + "</dblp>\n"

  def document(records: String*): Array[Byte] = utf8(documentText(records))

  /** An `inproceedings` record. Text values are escaped here, so they are the exact parsed text. */
  def inproceedings(
      key: String,
      authors: Seq[String] = Seq("Adv Author One"),
      title: String = "An Adversarial Title",
      year: Option[String] = Some("2020"),
      booktitle: Option[String] = Some("ADV"),
      links: Seq[(String, String)] = Nil,
      extra: String = ""
  ): String = {
    val sb = new StringBuilder
    sb.append("<inproceedings key=\"").append(esc(key)).append("\">")
    authors.foreach(a => sb.append("<author>").append(esc(a)).append("</author>"))
    sb.append("<title>").append(esc(title)).append("</title>")
    year.foreach(y => sb.append("<year>").append(esc(y)).append("</year>"))
    booktitle.foreach(b => sb.append("<booktitle>").append(esc(b)).append("</booktitle>"))
    links.foreach { case (tag, value) =>
      sb.append('<').append(tag).append('>').append(esc(value)).append("</").append(tag).append('>')
    }
    sb.append(extra)
    sb.append("</inproceedings>")
    sb.toString
  }

  def ee(value: String): (String, String) = "ee" -> value
  def url(value: String): (String, String) = "url" -> value

  def gzip(bytes: Array[Byte]): Array[Byte] = {
    val out = new ByteArrayOutputStream()
    val gz = new GZIPOutputStream(out)
    gz.write(bytes)
    gz.close()
    out.toByteArray
  }

  def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  // ---- reading output ---------------------------------------------------------------------------

  def publishedOutput(run: Run, job: String): Either[PublicationRefused, PublishedOutput] =
    PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(run.runDir), job),
      job,
      run.runId,
      run.snapshot
    )

  def publishedPairs(run: Run): Either[PublicationRefused, PublishedOutput] =
    PublicationGate.openPairs(localFs, hadoopPath(run.runDir), run.runId, run.snapshot)

  def linesOf(file: Path): Vector[String] = {
    val text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
    if (text.isEmpty) Vector.empty else text.split("\n", -1).toVector.dropRight(1)
  }

  private def localOf(path: HadoopPath): Path = java.nio.file.Paths.get(path.toUri)

  /** Lines of one named output, read through the gate. A refusal fails the calling test. */
  def published(run: Run, job: String, output: NamedOutput): Vector[String] =
    publishedOutput(run, job) match {
      case Left(refused) =>
        throw new AssertionError(s"$job not published: $refused; ${run.describe}")
      case Right(out) => out.paths(output).flatMap(p => linesOf(localOf(p)))
    }

  def publishedPairLines(run: Run): Vector[String] =
    publishedPairs(run) match {
      case Left(refused) => throw new AssertionError(s"pairs not published: $refused")
      case Right(out)    => out.paths(PairOutputs.Pairs).flatMap(p => linesOf(localOf(p)))
    }

  /** Regular files below `root`, links not followed, in `Files.walk` order. An entry that vanishes
    * under the run's `hadoop-tmp` while it is walked is counted and skipped (4J-0 G-3); a vanish
    * anywhere else, and every other error, is rethrown.
    */
  def regularFiles(root: Path): Vector[Path] =
    if (!Files.exists(root)) Vector.empty
    else VanishTolerance.walkTolerant(root, VanishTolerance.vanishableRootOf(root)).files

  /** Physical part files of one named output, whether or not anything published them. */
  def physicalPartFiles(run: Run, job: String, output: String): Vector[Path] =
    regularFiles(run.outputDir(job).resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.toString)

  def physicalLines(run: Run, job: String, output: String): Vector[String] =
    physicalPartFiles(run, job, output).flatMap(linesOf)

  /** Every file below `root`, relative, with its SHA-256. A file that vanishes under the run's
    * `hadoop-tmp` between the walk and its read is counted and left out.
    */
  def treeDigest(root: Path): Map[String, String] = {
    val vanishable = VanishTolerance.vanishableRootOf(root)
    regularFiles(root).flatMap { f =>
      VanishTolerance
        .readTolerant(f, vanishable)
        .map(bytes => root.relativize(f).toString -> sha256Hex(bytes))
    }.toMap
  }

  // ---- JSON -------------------------------------------------------------------------------------

  def jsonObject(text: String): Map[String, WireValue] =
    WireJson.parse(text) match {
      case Right(WireValue.WObject(fields)) => fields.toMap
      case other => throw new AssertionError(s"not a JSON object: $other")
    }

  def jsonFile(path: Path): Map[String, WireValue] =
    jsonObject(new String(Files.readAllBytes(path), StandardCharsets.UTF_8))

  def str(fields: Map[String, WireValue], name: String): Option[String] =
    fields.get(name).collect { case WireValue.WString(s) => s }

  def num(fields: Map[String, WireValue], name: String): Option[Long] =
    fields.get(name).collect { case WireValue.WNumber(n) => n.toLong }

  def manifest(run: Run): Map[String, WireValue] =
    jsonFile(run.runDir.resolve(DblpPipeline.RunManifestFile))

  def outcomeFile(run: Run): Map[String, WireValue] =
    jsonFile(run.runDir.resolve(DblpPipeline.RunOutcomeFile))

  /** A line printed for the report. The prefix makes it easy to find in the raw log. */
  def measure(text: String): Unit = println("ADVERSARIAL-MEASURE " + text)
}
