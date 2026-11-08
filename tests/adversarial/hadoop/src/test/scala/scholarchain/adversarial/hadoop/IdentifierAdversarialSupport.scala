package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardCopyOption}

import scala.concurrent.duration._

import org.apache.hadoop.mapreduce.{Job, Reducer}
import org.apache.hadoop.io.{NullWritable, Text}
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent J03/J04 tests of work order 4D-TEST-ADVERSARIAL-1.
//
// Every expectation in the specs is written from the frozen design (phase-4d 08, 10, 11 and 16, with
// 04 section 5 as amended) and from the J03/J04 section of modules/hadoop/JOBS.md, never from
// hadoop-engineer's tests. This file only builds synthetic upstream runs with the accepted public
// drivers (DblpPipeline.run and SourcePipeline.run), runs the public IdentifierPipeline.run, and
// reads what it wrote. Published identifier output is read only through
// PublicationGate.openIdentifier. Physical files of a failed run are read directly, because no gate
// accepts them. Every input built here is synthetic and invented, except the two tracked samples
// that IdentifierDemoAdversarialSpec names. Nothing here deletes: a tamper works on a copy, and a
// withdrawal is a rename.
object IdentifierAdversarialSupport {

  val DblpSnap = "adv-dblp-synthetic"
  val SourceSnap = "adv-openalex-synthetic"
  val Label: String = DblpSnap + "__" + SourceSnap
  val BaseCommit = "0000000000000000000000000000000000000000"
  val TreeStatement = "test-engineer adversarial J03/J04 run on an uncommitted working tree"

  val Index: String = IdentifierJobNames.Index
  val Join: String = IdentifierJobNames.Join

  val testBounds: IdentifierBounds =
    IdentifierBounds.design.copy(deadline = 120.seconds, killGrace = 10.seconds)

  def freshRunId(): RunId = new RunIdAllocator().allocate()
  def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)
  def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  /** A bare ORCID iD with its ISO 7064 MOD 11-2 check character, from 15 digits. Synthetic. */
  def orcid(digits: String): String = {
    require(digits.length == 15 && digits.forall(_.isDigit))
    var total = 0
    digits.foreach(c => total = ((total + (c - '0')) * 2) % 11)
    val check = (12 - total) % 11
    (digits + (if (check == 10) "X" else check.toString)).grouped(4).mkString("-")
  }

  /** The same iD with a wrong check character. */
  def badOrcid(valid: String): String =
    valid.dropRight(1) + (if (valid.last == '0') "1" else "0")

  // ---- synthetic DBLP upstreams ------------------------------------------------------------------

  /** An `inproceedings` with authors `(name, orcid attribute)` and links `(tag, value)`. */
  def dblpRecord(
      key: String,
      authors: Seq[(String, Option[String])],
      links: Seq[(String, String)] = Nil
  ): String = {
    val esc = DblpAdversarialSupport.esc
    val sb = new StringBuilder
    sb.append("<inproceedings key=\"").append(esc(key)).append("\">")
    authors.foreach {
      case (n, Some(id)) =>
        sb.append("<author orcid=\"")
          .append(esc(id))
          .append("\">")
          .append(esc(n))
          .append("</author>")
      case (n, None) => sb.append("<author>").append(esc(n)).append("</author>")
    }
    sb.append("<title>Synthetic adversarial work ").append(esc(key)).append("</title>")
    sb.append("<year>2021</year><booktitle>ADV</booktitle>")
    links.foreach { case (t, v) =>
      sb.append('<').append(t).append('>').append(esc(v)).append("</").append(t).append('>')
    }
    sb.append("</inproceedings>")
    sb.toString
  }

  def dblpUpstream(
      label: String,
      records: Seq[String],
      snapshot: String = DblpSnap,
      reducers: Int = 2,
      seams: PipelineSeams = PipelineSeams.production
  ): DblpAdversarialSupport.Run = {
    val r = DblpAdversarialSupport.runBytes(
      label,
      DblpAdversarialSupport.document(records*),
      snapshot = snapshot,
      reducers = reducers,
      seams = seams
    )
    r
  }

  def sourceUpstream(
      label: String,
      lines: Seq[String],
      snapshot: String = SourceSnap,
      seams: SourceSeams = SourceSeams.production,
      reducers: Int = 2,
      openAlexPolicy: Option[String] = None
  ): SourceAdversarialSupport.SRun = {
    val (root, input) =
      SourceAdversarialSupport.stage(label, utf8(lines.map(_ + "\n").mkString))
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = snapshot,
      reducers = reducers,
      openAlexPolicy = openAlexPolicy
    )
    SourceAdversarialSupport.runParams(root, params, seams)
  }

  def requireSucceeded(r: DblpAdversarialSupport.Run): DblpAdversarialSupport.Run = {
    if (r.outcome != RunOutcome.Succeeded) throw new AssertionError("DBLP upstream: " + r.describe)
    r
  }

  def requireSucceeded(r: SourceAdversarialSupport.SRun): SourceAdversarialSupport.SRun = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError("source upstream: " + r.describe)
    r
  }

  def dblpRole(dir: Path, runId: RunId, snapshot: String = DblpSnap): UpstreamRun =
    UpstreamRun(UpstreamRole.DblpExtract, dir, runId, snapshot)

  def sourceRole(dir: Path, runId: RunId, snapshot: String = SourceSnap): UpstreamRun =
    UpstreamRun(UpstreamRole.SourceNormalize, dir, runId, snapshot)

  def up(r: DblpAdversarialSupport.Run): UpstreamRun = dblpRole(r.runDir, r.runId, r.snapshot)
  def up(r: SourceAdversarialSupport.SRun): UpstreamRun = sourceRole(r.runDir, r.runId, r.snapshot)

  // ---- identifier runs ---------------------------------------------------------------------------

  final case class IRun(root: Path, params: IdentifierRunParams, result: IdentifierRunResult) {
    def runDir: Path = result.runDir
    def outcome: RunOutcome = result.outcome
    def runId: RunId = result.runId
    def report(job: String): Option[JobReport] = result.jobs.find(_.job == job)
    def counter(job: String, name: String): Long =
      report(job)
        .map(r => r.counters.values.flatMap(_.get(name)).headOption.getOrElse(0L))
        .getOrElse(0L)
    def index(name: String): Long = counter(Index, name)
    def join(name: String): Long = counter(Join, name)
    def outputDir(job: String): Path = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)
    def describe: String =
      s"outcome=${outcome.wire} detail=${result.detail} refusal=${result.refusal} " +
        s"reason=${result.failureReason} completion=${result.identifierRunCompletion} " +
        s"published=${result.identifierPublished}"
  }

  def identifierParams(
      root: Path,
      upstreams: Vector[UpstreamRun],
      bounds: IdentifierBounds = testBounds,
      runId: RunId = freshRunId(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      snapshot: String = Label
  ): IdentifierRunParams =
    IdentifierRunParams(
      upstreams,
      snapshot,
      runId,
      root.resolve("identifier-runs"),
      BaseCommit,
      TreeStatement,
      splitBytes,
      reducers,
      bounds
    )

  def runIdentifier(
      label: String,
      upstreams: Vector[UpstreamRun],
      bounds: IdentifierBounds = testBounds,
      seams: IdentifierSeams = IdentifierSeams.production,
      runId: RunId = freshRunId(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      snapshot: String = Label
  ): IRun = {
    val root = freshWorkDir(label)
    val params = identifierParams(root, upstreams, bounds, runId, splitBytes, reducers, snapshot)
    IRun(root, params, IdentifierPipeline.run(params, seams))
  }

  def seams(
      customize: (String, Job) => Unit = (_, _) => (),
      afterIndex: Path => Unit = _ => (),
      beforeStage: Path => Unit = _ => (),
      beforeFinalSample: Path => Unit = _ => (),
      afterCommit: Path => Unit = _ => ()
  ): IdentifierSeams =
    IdentifierSeams(
      new HadoopJobControl(_),
      customize,
      afterIndex,
      beforeStage,
      beforeFinalSample,
      afterCommit
    )

  // ---- reading -----------------------------------------------------------------------------------

  def openIdentifier(
      r: IRun,
      snapshot: String = Label,
      runId: Option[RunId] = None
  ): Either[PublicationRefused, IdentifierPublished] =
    PublicationGate.openIdentifier(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(r.runDir),
      runId.getOrElse(r.runId),
      snapshot
    )

  def refusal(r: IRun): Option[String] = openIdentifier(r).left.toOption.map(_.reason.wire)

  def linesOf(file: Path): Vector[String] = DblpAdversarialSupport.linesOf(file)

  /** Lines of one output, read through openIdentifier. A refusal fails the calling test. */
  def published(r: IRun, job: String, output: NamedOutput): Vector[String] =
    openIdentifier(r) match {
      case Left(refused) => throw new AssertionError(s"not published: $refused; ${r.describe}")
      case Right(p)      =>
        val out = if (job == Index) p.index else p.join
        out.paths(output).flatMap(path => linesOf(java.nio.file.Paths.get(path.toUri)))
    }

  def physical(r: IRun, job: String, output: String): Vector[String] =
    partFiles(r.outputDir(job).resolve(output)).flatMap(linesOf)

  def partFiles(dir: Path): Vector[Path] =
    DblpAdversarialSupport
      .regularFiles(dir)
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.toString)

  def observations(r: IRun): Vector[ExactIdentifierObservation] =
    published(r, Index, IdentifierOutputs.Observations).map(l =>
      ExactIdentifierObservation.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def groups(r: IRun): Vector[ExactIdentifierGroup] =
    published(r, Join, IdentifierOutputs.Groups).map(l =>
      ExactIdentifierGroup.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  def conflicts(r: IRun): Vector[ExactIdentifierConflict] =
    published(r, Join, IdentifierOutputs.Conflicts).map(l =>
      ExactIdentifierConflict.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    )

  /** Every line of every output of both jobs, with this run's RunId masked, as sorted multisets. */
  def masked(r: IRun): Map[String, Vector[String]] = {
    val outs = IdentifierOutputs.Index.map(o => Index -> o) ++ IdentifierOutputs.Join.map(Join -> _)
    outs.map { case (job, o) =>
      (job + "/" + o.directory) ->
        physical(r, job, o.directory).map(_.replace(r.runId.value, "<RUN>")).sorted
    }.toMap
  }

  /** Part files of both jobs, relative path to bytes, with this run's RunId masked. */
  def maskedParts(r: IRun): Map[String, String] =
    IdentifierJobNames.All.flatMap { job =>
      val out = r.outputDir(job)
      partFiles(out).map(f =>
        (job + "/" + out.relativize(f)) ->
          new String(Files.readAllBytes(f), StandardCharsets.UTF_8).replace(r.runId.value, "<RUN>")
      )
    }.toMap

  def committed(r: IRun): Path = r.runDir.resolve(IdentifierPublicationLayout.CompletionFile)
  def staged(r: IRun): Path = r.runDir.resolve(IdentifierPublicationLayout.StagedFile)
  def revoked(r: IRun): Path = r.runDir.resolve(IdentifierPublicationLayout.RevokedFile)
  def outcomePath(r: IRun): Path = r.runDir.resolve(IdentifierPipeline.RunOutcomeFile)

  def outcomeFields(r: IRun): Map[String, WireValue] =
    DblpAdversarialSupport.jsonFile(outcomePath(r))

  def treeDigest(root: Path): Map[String, String] = DblpAdversarialSupport.treeDigest(root)

  // ---- copies and hash-consistent tampering --------------------------------------------------------

  /** Copies a run tree to a fresh place, skipping files whose name is in `skip`. An entry under the
    * source run's `hadoop-tmp` that vanishes during the copy is counted and left out (4J-0 G-3);
    * every other failure is rethrown.
    */
  def copyRun(from: Path, label: String, skip: Set[String] = Set.empty): Path = {
    val to = freshWorkDir(label).resolve("run")
    val vanishable = VanishTolerance.vanishableRootOf(from)
    VanishTolerance.walkTolerant(from, vanishable).entries.foreach { e =>
      val p = e.path
      val target = to.resolve(from.relativize(p).toString)
      if (e.kind == VanishTolerance.Kind.Directory) Files.createDirectories(target)
      else if (!skip(p.getFileName.toString)) {
        Files.createDirectories(target.getParent)
        VanishTolerance.tolerating(p, vanishable)(
          Files.copy(p, target, StandardCopyOption.COPY_ATTRIBUTES)
        )
      }
    }
    to
  }

  private def writeText(path: Path, text: String): Unit = { Files.write(path, utf8(text)); () }

  /** Rewrites a part file through Hadoop's checksummed local file system, so its `.crc` stays
    * consistent with the new bytes.
    */
  private def rewritePart(path: Path, text: String): Unit = {
    val stream =
      DblpAdversarialSupport.localFs.create(DblpAdversarialSupport.hadoopPath(path), true)
    try stream.write(utf8(text))
    finally stream.close()
  }

  /** Edits all lines of one output of `job` in a copied upstream run directory, then makes the job
    * completion and the run completion consistent again, as a writer who knows the protocol could.
    * The run outcome is not touched.
    */
  def tamper(runDir: Path, job: String, output: String)(
      edit: Vector[String] => Vector[String]
  ): Unit = {
    val out = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)
    val parts = partFiles(out.resolve(output))
    val all = parts.flatMap(linesOf)
    parts.foreach(p => rewritePart(p, ""))
    rewritePart(parts.head, edit(all).map(_ + "\n").mkString)
    val manifestPath = out.resolve(PublicationLayout.JobCompletionFile)
    val manifest = JobCompletionCodec.parse(fileText(manifestPath)).get
    val files = manifest.files.map { f =>
      val p = out.resolve(f.path)
      PublishedFile(f.path, Files.size(p), sha(Files.readAllBytes(p)))
    }
    val text = JobCompletionCodec.render(manifest.copy(files = files))
    writeText(manifestPath, text)
    val jobSha = IdHash.textHash(text)
    val dblp = runDir.resolve(PublicationLayout.RunCompletionFile)
    val source = runDir.resolve(SourcePublicationLayout.CompletionFile)
    if (Files.exists(dblp)) {
      val c = RunCompletionCodec.parse(fileText(dblp)).get
      writeText(
        dblp,
        RunCompletionCodec.render(c.copy(jobs = c.jobs.map {
          case (`job`, _) => (job, jobSha)
          case other      => other
        }))
      )
    } else {
      val c = SourceRunCompletionCodec.parse(fileText(source)).get
      writeText(source, SourceRunCompletionCodec.render(c.copy(completionSha256 = jobSha)))
    }
  }

  def tamperWorks(runDir: Path)(edit: Vector[String] => Vector[String]): Unit =
    tamper(runDir, JobNames.Extract, ExtractOutputs.Works.directory)(edit)

  def tamperAssertions(runDir: Path)(edit: Vector[String] => Vector[String]): Unit =
    tamper(runDir, SourceJobNames.Normalize, SourceOutputs.Assertions.directory)(edit)

  def readWork(line: String): WorkRecord =
    WorkRecord.read(line).fold(e => throw new AssertionError(e.mkString), identity)

  def readAssertion(line: String): SourceIdentifierAssertion =
    SourceIdentifierAssertion.read(line).fold(e => throw new AssertionError(e.mkString), identity)

  /** A work-v1 copy with one field set through `create`, so the result is a valid record. */
  def rebuildWork(
      w: WorkRecord,
      doi: Option[String] = null,
      sourceUrls: Vector[String] = null,
      provenance: Provenance = null,
      authors: Vector[AuthorMention] = null
  ): WorkRecord =
    WorkRecord
      .create(
        w.workId,
        w.source,
        w.sourceRecordId,
        w.title,
        w.normalizedTitle,
        w.year,
        w.venueId,
        if (doi == null) w.doi else doi,
        w.arxivId,
        w.recordType,
        if (sourceUrls == null) w.sourceUrls else sourceUrls,
        if (authors == null) w.authors else authors,
        w.abstractTextRef,
        if (provenance == null) w.provenance else provenance
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  def withPolicy(p: Provenance, policy: String): Provenance =
    Provenance
      .create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        p.runId,
        Some(policy),
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  def withSnapshot(p: Provenance, snapshot: String): Provenance =
    Provenance
      .create(
        p.producer,
        p.sources.map(s => SourceRef.create(s.sourceType, snapshot, s.recordId).toOption.get),
        p.sourcesPointer,
        p.runId,
        p.policyVersion,
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  def mentionWith(m: AuthorMention, provenance: Provenance): AuthorMention =
    AuthorMention
      .create(
        m.mentionId,
        m.workId,
        m.position,
        m.rawName,
        m.normalizedName,
        m.homonymSuffix,
        m.sourceAuthorIds,
        m.affiliationsRaw,
        provenance
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  def measure(text: String): Unit = println("ADVERSARIAL-MEASURE " + text)
}

/** A J03 reducer that, before reducing, writes a run-limit signal of the J03 bound kind
  * MAX_GROUP_BYTES without failing, so a run where the reducer then meets an integrity failure has
  * both signals. Placed through the `customize` seam for the INTEGRITY precedence test (10 N6).
  * Synthetic.
  */
class AdvBoundSignalIndexReducer extends ObservationIndexReducer {
  override protected def setup(
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    super.setup(context)
    TaskSignal.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      TaskSignal(IdentifierBoundKind.GroupBytes.wire, "adversarial planted bound signal")
    )
    ()
  }
}

/** The same planted bound signal, then a task failure with no integrity failure: the control. */
class AdvBoundOnlyIndexReducer extends ObservationIndexReducer {
  override protected def setup(
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    super.setup(context)
    throw TaskSignal.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      TaskSignal(IdentifierBoundKind.GroupBytes.wire, "adversarial planted bound signal")
    )
  }
}

/** A J03 reducer that fails every attempt with no signal, for I-G10. Synthetic. */
class AdvFailingIndexReducer extends ObservationIndexReducer {
  override protected def setup(
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = throw new IllegalStateException("adversarial J03 reducer failure (synthetic)")
}

/** A J04 reducer that fails every attempt, so J03 is published and J04 is not (I-G10). */
class AdvFailingJoinReducer extends ObservationJoinReducer {
  override protected def setup(
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = throw new IllegalStateException("adversarial J04 reducer failure (synthetic)")
}

/** A fatal error that NonFatal does not catch (10 N7), thrown after an identifier commit. */
final class AdvSimulatedFatalError extends LinkageError("adversarial simulated fatal error")
