package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import scholarchain.domain.{
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  IdHash,
  RunId,
  RunIdAllocator,
  SourceIdentifierAssertion,
  WorkRecord
}

// Shared helpers for the J03/J04 specs. Every input is SYNTHETIC, built here or in a spec, except
// the tracked samples that IdentifierRealSampleSpec names. Upstream runs are real DBLP and J02 runs
// of the accepted drivers, made under modules/hadoop/target only.
object IdentifierTestSupport {
  import DblpTestSupport.{snapshot, utf8}

  val label: String = snapshot + "__" + snapshot

  val testBounds: IdentifierBounds =
    IdentifierBounds.design.copy(deadline = 60.seconds, killGrace = 5.seconds)

  /** A bare ORCID iD with its ISO 7064 MOD 11-2 check character, from 15 digits. Synthetic. */
  def orcid(digits: String): String = {
    require(digits.length == 15 && digits.forall(_.isDigit))
    var total = 0
    digits.foreach(c => total = ((total + (c - '0')) * 2) % 11)
    val check = (12 - total) % 11
    val all = digits + (if (check == 10) "X" else check.toString)
    all.grouped(4).mkString("-")
  }

  // ---- inputs ---------------------------------------------------------------------------------

  /** A DBLP `inproceedings` with authors `(name, orcid attribute)` and `ee` links. */
  def dblpWork(
      key: String,
      authors: Vector[(String, Option[String])],
      links: Vector[String]
  ): String =
    DblpTestSupport.inproceedings(
      key,
      authors.map {
        case (name, Some(id)) => s"""<author orcid="$id">$name</author>"""
        case (name, None)     => s"<author>$name</author>"
      }.mkString + "<title>T " + key + "</title><year>2001</year>" +
        links.map(l => s"<ee>$l</ee>").mkString
    )

  /** An OpenAlex work line with a DOI and authorships `(name, author id, orcid)`. */
  def openAlexWork(
      id: String,
      doi: Option[String],
      authors: Vector[(String, Option[String], Option[String])],
      extra: String = ""
  ): String = {
    val authorships = authors.map { case (name, authorId, orcid) =>
      val fields = authorId.map(a => s""""id":"https://openalex.org/$a"""").toVector ++
        orcid.map(o => s""""orcid":"https://orcid.org/$o"""").toVector
      s"""{"author":{${fields.mkString(",")}},"raw_author_name":"$name"}"""
    }
    val doiField = doi.map(d => s""","doi":"https://doi.org/$d"""").getOrElse("")
    s"""{"id":"https://openalex.org/$id","title":"T $id"$doiField,"authorships":[${authorships
        .mkString(",")}]$extra}"""
  }

  // ---- upstream runs --------------------------------------------------------------------------

  def dblpRun(name: String, works: String*): PipelineResult = {
    val result = PipelineTestSupport.runDocument(name, DblpTestSupport.doc(works.mkString("\n")))
    if (result.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the DBLP upstream did not succeed: " + result.detail)
    result
  }

  def sourceRun(name: String, lines: String*): SourceRunResult =
    sourceRunUnder(OpenAlexWorkAssembly.PolicyVersion, name, lines*)

  /** An OPENALEX J02 run under an explicit label, for example `openalex-slice-v1`, the one label
    * the candidate run accepts.
    */
  def sourceRunUnder(policy: String, name: String, lines: String*): SourceRunResult = {
    val result =
      SourceTestSupport.runBytes(name, SourceTestSupport.jsonl(lines*), openAlexPolicy = policy)
    if (result.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the source upstream did not succeed: " + result.detail)
    result
  }

  def upstream(r: PipelineResult): UpstreamRun =
    UpstreamRun(UpstreamRole.DblpExtract, r.runDir, r.runId, snapshot)

  def upstream(r: SourceRunResult): UpstreamRun =
    UpstreamRun(UpstreamRole.SourceNormalize, r.runDir, r.runId, snapshot)

  // ---- identifier runs ------------------------------------------------------------------------

  def params(
      root: Path,
      upstreams: Vector[UpstreamRun],
      bounds: IdentifierBounds = testBounds,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      runLabel: String = label
  ): IdentifierRunParams =
    IdentifierRunParams(
      upstreams,
      runLabel,
      run,
      root.resolve("identifier-runs"),
      PipelineTestSupport.baseCommit,
      PipelineTestSupport.treeStatement,
      splitBytes,
      reducers,
      bounds
    )

  def runIdentifier(
      name: String,
      upstreams: Vector[UpstreamRun],
      bounds: IdentifierBounds = testBounds,
      seams: IdentifierSeams = IdentifierSeams.production,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2
  ): IdentifierRunResult =
    IdentifierPipeline.run(
      params(PipelineTestSupport.freshRoot(name), upstreams, bounds, run, splitBytes, reducers),
      seams
    )

  def outputDir(r: IdentifierRunResult, job: String): Path =
    r.runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

  /** Every line of one named output, files sorted by name. */
  def lines(r: IdentifierRunResult, job: String, output: NamedOutput): Vector[String] =
    PipelineTestSupport
      .regularFiles(outputDir(r, job).resolve(output.directory))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
      .flatMap(Files.readAllLines(_, StandardCharsets.UTF_8).asScala.toVector)

  def observations(r: IdentifierRunResult): Vector[ExactIdentifierObservation] =
    lines(r, IdentifierJobNames.Index, IdentifierOutputs.Observations).map(l =>
      ExactIdentifierObservation.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def groups(r: IdentifierRunResult): Vector[ExactIdentifierGroup] =
    lines(r, IdentifierJobNames.Join, IdentifierOutputs.Groups).map(l =>
      ExactIdentifierGroup.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def conflicts(r: IdentifierRunResult): Vector[ExactIdentifierConflict] =
    lines(r, IdentifierJobNames.Join, IdentifierOutputs.Conflicts).map(l =>
      ExactIdentifierConflict.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def rejects(r: IdentifierRunResult): Vector[IdentifierRejectRecord] =
    lines(r, IdentifierJobNames.Index, IdentifierOutputs.Rejects).map(l =>
      IdentifierRejectRecord.read(l).fold(m => throw new AssertionError(m), identity)
    )

  def report(r: IdentifierRunResult, job: String): JobReport =
    r.jobs.find(_.job == job).getOrElse(throw new AssertionError("no report for " + job))

  def index(r: IdentifierRunResult, name: CounterName): Long =
    report(r, IdentifierJobNames.Index).counter(name)

  def join(r: IdentifierRunResult, name: CounterName): Long =
    report(r, IdentifierJobNames.Join).counter(name)

  def multisets(r: IdentifierRunResult): Map[String, Vector[String]] =
    (IdentifierOutputs.Index.map(o => IdentifierJobNames.Index -> o) ++
      IdentifierOutputs.Join.map(o => IdentifierJobNames.Join -> o)).map { case (job, o) =>
      (job + "/" + o.directory) -> lines(r, job, o).sorted
    }.toMap

  /** Part files of both jobs as `(job/path, bytes)`, sorted. */
  def partFiles(r: IdentifierRunResult): Vector[(String, Vector[Byte])] =
    IdentifierJobNames.All
      .flatMap { job =>
        val root = outputDir(r, job)
        PipelineTestSupport
          .regularFiles(root)
          .filter(_.getFileName.toString.startsWith("part-"))
          .map(f => (job + "/" + root.relativize(f).toString) -> Files.readAllBytes(f).toVector)
      }
      .sortBy(_._1)

  def openIdentifier(r: IdentifierRunResult) =
    PublicationGate.openIdentifier(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )

  def openInRun(r: IdentifierRunResult) =
    PublicationGate.openIdentifierInRun(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )

  def outcomeText(r: IdentifierRunResult): String =
    new String(Files.readAllBytes(r.runDir.resolve(IdentifierPipeline.RunOutcomeFile)), "UTF-8")

  def committed(r: IdentifierRunResult): Path =
    r.runDir.resolve(IdentifierPublicationLayout.CompletionFile)

  def staged(r: IdentifierRunResult): Path =
    r.runDir.resolve(IdentifierPublicationLayout.StagedFile)

  def revoked(r: IdentifierRunResult): Path =
    r.runDir.resolve(IdentifierPublicationLayout.RevokedFile)

  // ---- hash-consistent tampering of an upstream copy ----------------------------------------

  /** Copies an upstream run directory to a fresh place, so it can be tampered with. */
  def copyRun(from: Path, name: String): Path = {
    val to = PipelineTestSupport.freshRoot(name).resolve("run")
    PipelineTestSupport.copyTree(from, to)
    to
  }

  private def rewrite(path: Path, text: String): Unit = { Files.write(path, utf8(text)); () }

  /** Rewrites a part file through Hadoop's checksummed local file system, so its `.crc` sidecar
    * stays consistent and the job's reader does not refuse it.
    */
  private def rewritePart(path: Path, text: String): Unit = {
    val stream =
      PipelineTestSupport.localFileSystem.create(PipelineTestSupport.hadoopPath(path), true)
    try stream.write(utf8(text))
    finally stream.close()
  }

  private def sha(path: Path): String =
    "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(path)))

  /** Rewrites every line of one output of `job` in `runDir`, then makes the job completion and the
    * run completion consistent again, as a writer who knows the protocol could. The outcome file is
    * not touched.
    */
  def tamperConsistently(runDir: Path, job: String, output: String)(
      edit: Vector[String] => Vector[String]
  ): Unit = {
    val out = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)
    val parts = PipelineTestSupport
      .regularFiles(out.resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
    val first = parts.head
    val all = parts.flatMap(p => Files.readAllLines(p, StandardCharsets.UTF_8).asScala.toVector)
    parts.foreach(p => rewritePart(p, ""))
    rewritePart(first, edit(all).map(_ + "\n").mkString)
    val manifestPath = out.resolve(PublicationLayout.JobCompletionFile)
    val manifest = JobCompletionCodec
      .parse(new String(Files.readAllBytes(manifestPath), StandardCharsets.UTF_8))
      .getOrElse(throw new AssertionError("a job completion"))
    val files = manifest.files.map { f =>
      val p = out.resolve(f.path)
      PublishedFile(f.path, Files.size(p), sha(p))
    }
    val text = JobCompletionCodec.render(manifest.copy(files = files))
    rewrite(manifestPath, text)
    val jobSha = IdHash.textHash(text)
    val dblpCompletion = runDir.resolve(PublicationLayout.RunCompletionFile)
    val sourceCompletion = runDir.resolve(SourcePublicationLayout.CompletionFile)
    if (Files.exists(dblpCompletion)) {
      val c = RunCompletionCodec
        .parse(new String(Files.readAllBytes(dblpCompletion), StandardCharsets.UTF_8))
        .get
      rewrite(
        dblpCompletion,
        RunCompletionCodec.render(c.copy(jobs = c.jobs.map {
          case (`job`, _) => (job, jobSha)
          case other      => other
        }))
      )
    } else {
      val c = SourceRunCompletionCodec
        .parse(new String(Files.readAllBytes(sourceCompletion), StandardCharsets.UTF_8))
        .get
      val rejects = PipelineTestSupport
        .regularFiles(out.resolve(SourceOutputs.Rejects.directory))
        .map(p => Files.readAllLines(p).size.toLong)
        .sum
      rewrite(
        sourceCompletion,
        SourceRunCompletionCodec.render(
          c.copy(
            completionSha256 = jobSha,
            rejectedRecords = rejects,
            acceptedRecords = c.inputRecords - rejects
          )
        )
      )
    }
  }

  /** Edits the J01 works of a DBLP upstream copy. */
  def tamperWorks(runDir: Path)(edit: WorkRecord => WorkRecord): Unit =
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Works.directory)(
      _.map(l =>
        WorkRecord.write(
          edit(WorkRecord.read(l).fold(e => throw new AssertionError(e.mkString), identity))
        )
      )
    )

  /** Edits the J02 assertions of a source upstream copy, line by line. */
  def tamperAssertions(runDir: Path)(edit: Vector[String] => Vector[String]): Unit =
    tamperConsistently(runDir, SourceJobNames.Normalize, SourceOutputs.Assertions.directory)(edit)

  def assertionLines(r: SourceRunResult): Vector[SourceIdentifierAssertion] =
    SourceTestSupport
      .lines(r, SourceOutputs.Assertions.directory)
      .map(l =>
        SourceIdentifierAssertion.read(l).fold(e => throw new AssertionError(e.mkString), identity)
      )
}
