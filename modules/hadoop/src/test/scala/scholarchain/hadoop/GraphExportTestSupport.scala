package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardCopyOption}

import scala.concurrent.duration.*

import scholarchain.domain.{
  ExportTable,
  GraphExportManifest,
  IdHash,
  RunId,
  RunIdAllocator,
  WireJson,
  WireValue
}

// Shared helpers for the J09 specs. Upstream runs are real DBLP runs of the accepted driver over the
// tracked SYNTHETIC seed fixture (datasets/samples/fixtures/dblp-seed-works.synthetic.xml) or an
// in-memory document, made under modules/hadoop/target only. Every walk of a run tree goes through
// the 4J-0 hardened helpers of PipelineTestSupport (walkTolerant, settledRun, copyTree): G-3.
// Tampering happens on copies, never on a run another spec reads.
object GraphExportTestSupport {
  import PipelineTestSupport.{freshRoot, hadoopPath, localFileSystem, walkTolerant}

  /** The seed fixture's snapshot label, which every in-process upstream here uses. */
  val label: String = DblpTestSupport.snapshot

  val seedPath: Path = DblpTestSupport.repositoryRoot.resolve(PipelineTestSupport.fixture)

  val testBounds: GraphExportBounds =
    GraphExportBounds.design.copy(deadline = 60.seconds, killGrace = 5.seconds)

  def allocate(): RunId = new RunIdAllocator().allocate()

  def runIdOf(text: String): RunId =
    RunId.parse(text).fold(e => throw new AssertionError(e.mkString), identity)

  // ---- upstream runs ----------------------------------------------------------------------------

  /** A committed DBLP run over a tracked input, with an injectable RunId. */
  def dblpRun(
      name: String,
      input: Path = seedPath,
      evidence: EvidenceClass = EvidenceClass.Synthetic,
      snapshot: String = label,
      run: RunId = allocate(),
      reducers: Int = 2,
      declarations: Option[Path] = None
  ): PipelineResult = {
    val root = freshRoot(name)
    val result = DblpPipeline.run(
      PipelineTestSupport.params(
        root,
        input,
        evidence = evidence,
        label = snapshot,
        run = run,
        reducers = reducers,
        declarations = declarations
      )
    )
    if (result.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the DBLP upstream did not succeed: " + result.detail)
    result
  }

  /** A committed DBLP run over an in-memory document. */
  def documentRun(name: String, xml: String): PipelineResult = {
    val result = PipelineTestSupport.runDocument(name, xml)
    if (result.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the DBLP upstream did not succeed: " + result.detail)
    result
  }

  /** A copy of an upstream run directory, so it can be tampered with (G-3 `copyTree`). The copy
    * waits for the source's Hadoop cleanup to settle first, so the copy is complete.
    */
  def copyUpstream(from: PipelineResult, name: String): Path = {
    PipelineTestSupport.settledRun(from.runDir)
    val to = freshRoot(name).resolve("upstream")
    PipelineTestSupport.copyTree(from.runDir, to)
    to
  }

  // ---- J09 runs ---------------------------------------------------------------------------------

  def params(
      root: Path,
      upstreamDir: Path,
      upstreamRunId: RunId,
      snapshot: String = label,
      run: RunId = allocate(),
      reducers: Int = 2,
      bounds: GraphExportBounds = testBounds
  ): GraphExportParams =
    GraphExportParams(
      ExportUpstreamRun(upstreamDir, upstreamRunId),
      snapshot,
      run,
      root.resolve("export-runs"),
      PipelineTestSupport.baseCommit,
      PipelineTestSupport.treeStatement,
      1L << 30,
      reducers,
      bounds
    )

  def runExport(
      name: String,
      upstreamDir: Path,
      upstreamRunId: RunId,
      snapshot: String = label,
      run: RunId = allocate(),
      reducers: Int = 2,
      bounds: GraphExportBounds = testBounds,
      seams: GraphExportSeams = GraphExportSeams.production
  ): GraphExportRunResult =
    GraphExportPipeline.run(
      params(freshRoot(name), upstreamDir, upstreamRunId, snapshot, run, reducers, bounds),
      seams
    )

  def runExportOf(
      name: String,
      upstream: PipelineResult,
      seams: GraphExportSeams = GraphExportSeams.production,
      bounds: GraphExportBounds = testBounds
  ): GraphExportRunResult =
    runExport(name, upstream.runDir, upstream.runId, bounds = bounds, seams = seams)

  def exportRoot(r: GraphExportRunResult): Path =
    r.runDir.resolve(GraphExportJobNames.Export).resolve(PublicationLayout.OutputDirName)

  def exportRoot(runDir: Path): Path =
    runDir.resolve(GraphExportJobNames.Export).resolve(PublicationLayout.OutputDirName)

  def open(runDir: Path, runId: RunId, snapshot: String = label) =
    PublicationGate.openGraphExport(localFileSystem, hadoopPath(runDir), runId, snapshot)

  def open(r: GraphExportRunResult) =
    PublicationGate.openGraphExport(localFileSystem, hadoopPath(r.runDir), r.runId, label)

  def published(r: GraphExportRunResult, snapshot: String = label): GraphExportPublished =
    PublicationGate
      .openGraphExport(localFileSystem, hadoopPath(r.runDir), r.runId, snapshot)
      .fold(e => throw new AssertionError("the export is refused: " + e), identity)

  /** The reason of a refused gate call, or None. */
  def reasonOf[A](gate: Either[PublicationRefused, A]): Option[PublicationRefusal] =
    gate.left.toOption.map(_.reason)

  def manifestPath(runDir: Path): Path = exportRoot(runDir).resolve(GraphExportLayout.ManifestFile)
  def stagedPath(runDir: Path): Path =
    exportRoot(runDir).resolve(GraphExportLayout.StagedManifestFile)
  def revokedPath(runDir: Path): Path =
    exportRoot(runDir).resolve(GraphExportLayout.RevokedManifestFile)

  def outcomePath(runDir: Path): Path = runDir.resolve(GraphExportPipeline.RunOutcomeFile)

  def text(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  /** The LF-terminated lines of a file, byte for byte (no CR handling), as UTF-8 text. */
  def lfLines(path: Path): Vector[String] = text(path).split("\n", -1).toVector.dropRight(1)

  def sha(path: Path): String = "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(path)))

  /** Lines of the listed files of one table, by partition label, read by explicit listed path. */
  def tableLines(p: GraphExportPublished, table: ExportTable): Map[String, Vector[String]] =
    p.manifest.run.files
      .filter(_.table == table)
      .groupBy(_.partitionValue)
      .map { case (label, files) =>
        label -> files.flatMap(f => lfLines(Path.of(p.exportRoot.toUri).resolve(f.path)))
      }

  /** Every line of the listed files of one table. */
  def allLines(p: GraphExportPublished, table: ExportTable): Vector[String] =
    p.manifest.run.files
      .filter(_.table == table)
      .flatMap(f => lfLines(Path.of(p.exportRoot.toUri).resolve(f.path)))

  /** Every line of one named output of an upstream job, files as its job completion lists them. */
  def upstreamLines(runDir: Path, job: String, output: NamedOutput): Vector[String] = {
    val out = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)
    val completion = JobCompletionCodec
      .parse(text(out.resolve(PublicationLayout.JobCompletionFile)))
      .getOrElse(throw new AssertionError("a job completion"))
    completion.files
      .filter(_.path.startsWith(output.directory + "/"))
      .flatMap(f => lfLines(out.resolve(f.path)))
  }

  // ---- the S-8 listing --------------------------------------------------------------------------

  /** One entry of a recursive listing: relative path, type, size and SHA-256 (files only). */
  final case class Listed(path: String, kind: String, size: Long, sha256: String)

  /** The recursive listing under `root` through the tolerant walk (G-3), or None when it does not
    * exist. Used to show that a refused run changed nothing under its run root (19 S-8).
    */
  def listing(root: Path): Option[Vector[Listed]] =
    if (!Files.exists(root)) None
    else
      Some(
        walkTolerant(root).entries
          .map { e =>
            val rel = root.relativize(e.path).toString
            e.kind match {
              case PipelineTestSupport.EntryKind.RegularFile =>
                Listed(rel, "file", e.size, sha(e.path))
              case PipelineTestSupport.EntryKind.Directory => Listed(rel, "dir", 0L, "")
              case PipelineTestSupport.EntryKind.Other     => Listed(rel, "other", e.size, "")
            }
          }
          .sortBy(_.path)
      )

  // ---- tampering of an upstream copy, as a writer who knows the protocol could ------------------

  private def outputOf(runDir: Path, job: String): Path =
    runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

  /** Rewrites a part file through Hadoop's checksummed local file system, so its `.crc` sidecar
    * stays consistent and a job's reader does not refuse it.
    */
  def rewritePart(path: Path, content: String): Unit = {
    val stream = localFileSystem.create(hadoopPath(path), true)
    try stream.write(content.getBytes(StandardCharsets.UTF_8))
    finally stream.close()
  }

  private def write(path: Path, content: String): Unit = {
    Files.write(path, content.getBytes(StandardCharsets.UTF_8))
    ()
  }

  private def listedParts(runDir: Path, job: String, output: NamedOutput): Vector[Path] = {
    val out = outputOf(runDir, job)
    JobCompletionCodec
      .parse(text(out.resolve(PublicationLayout.JobCompletionFile)))
      .getOrElse(throw new AssertionError("a job completion"))
      .files
      .filter(_.path.startsWith(output.directory + "/"))
      .map(f => out.resolve(f.path))
  }

  /** Rewrites every line of one output: all its lines go to the first listed part file, the others
    * become empty. The job completions are not touched; [[rechain]] makes them consistent.
    */
  def editLines(runDir: Path, job: String, output: NamedOutput)(
      edit: Vector[String] => Vector[String]
  ): Unit = {
    val parts = listedParts(runDir, job, output)
    val all = parts.flatMap(p => lfLines(p))
    parts.foreach(p => rewritePart(p, ""))
    rewritePart(parts.head, edit(all).map(_ + "\n").mkString)
  }

  /** Makes a tampered DBLP run consistent again: every job completion lists its files with their
    * current sizes and hashes, J07's inputs are J01's `works` listing, J08's inputs are J07's
    * `teams` listing, and the run completion names the new completion hashes. The outcome and the
    * run manifest are not touched.
    */
  def rechain(runDir: Path): Unit = {
    def completionOf(job: String): JobCompletion =
      JobCompletionCodec
        .parse(text(outputOf(runDir, job).resolve(PublicationLayout.JobCompletionFile)))
        .getOrElse(throw new AssertionError("a job completion"))
    def relisted(job: String, c: JobCompletion): JobCompletion =
      c.copy(files =
        c.files.map(f =>
          PublishedFile(
            f.path,
            Files.size(outputOf(runDir, job).resolve(f.path)),
            sha(outputOf(runDir, job).resolve(f.path))
          )
        )
      )
    def inputsOf(c: JobCompletion, job: String, output: NamedOutput): Vector[InputDigest] =
      c.files
        .filter(_.path.startsWith(output.directory + "/"))
        .map(f => InputDigest(job + "/" + f.path, f.bytes, f.sha256))
    val j01 = relisted(JobNames.Extract, completionOf(JobNames.Extract))
    val j07 = relisted(JobNames.Team, completionOf(JobNames.Team))
      .copy(inputs = inputsOf(j01, JobNames.Extract, ExtractOutputs.Works))
    val j08 = relisted(JobNames.Pairs, completionOf(JobNames.Pairs))
      .copy(inputs = inputsOf(j07, JobNames.Team, TeamOutputs.Teams))
    val texts = Vector(JobNames.Extract -> j01, JobNames.Team -> j07, JobNames.Pairs -> j08).map {
      case (job, c) =>
        val t = JobCompletionCodec.render(c)
        write(outputOf(runDir, job).resolve(PublicationLayout.JobCompletionFile), t)
        job -> IdHash.textHash(t)
    }.toMap
    editRunCompletion(runDir)(c => c.copy(jobs = c.jobs.map { case (job, _) => job -> texts(job) }))
  }

  def editRunCompletion(runDir: Path)(edit: RunCompletion => RunCompletion): Unit = {
    val path = runDir.resolve(PublicationLayout.RunCompletionFile)
    val c = RunCompletionCodec.parse(text(path)).getOrElse(throw new AssertionError("completion"))
    write(path, RunCompletionCodec.render(edit(c)))
  }

  /** Rewrites a JSON object file through its tree, keeping a trailing LF if it had one. */
  def editJson(path: Path)(edit: WireValue => WireValue): Unit = {
    val before = text(path)
    val tree = WireJson.parse(before).fold(e => throw new AssertionError(e.mkString), identity)
    write(path, WireJson.render(edit(tree)) + (if (before.endsWith("\n")) "\n" else ""))
  }

  /** Sets one top-level field of an object. */
  def setField(name: String, value: WireValue)(tree: WireValue): WireValue =
    tree match {
      case WireValue.WObject(fields) =>
        WireValue.WObject(fields.map { case (k, v) => if (k == name) (k, value) else (k, v) })
      case other => other
    }

  /** Sets a counter of one job in a DBLP outcome's `jobs[]`, adding it when absent. */
  def setCounter(job: String, name: CounterName, value: Long)(tree: WireValue): WireValue =
    tree match {
      case WireValue.WObject(fields) =>
        WireValue.WObject(fields.map {
          case ("jobs", WireValue.WArray(items)) =>
            "jobs" -> WireValue.WArray(items.map {
              case WireValue.WObject(jf) if jf.contains("job" -> WireValue.WString(job)) =>
                WireValue.WObject(jf.map {
                  case ("counters", WireValue.WObject(groups)) =>
                    val present = groups.exists(_._1 == name.group)
                    val updated = groups.map { case (g, v) =>
                      if (g != name.group) (g, v)
                      else
                        v match {
                          case WireValue.WObject(cs) =>
                            val has = cs.exists(_._1 == name.name)
                            (
                              g,
                              WireValue.WObject(
                                if (has)
                                  cs.map { case (n, c) =>
                                    if (n == name.name) (n, WireValue.WNumber(value.toString))
                                    else (n, c)
                                  }
                                else cs :+ (name.name -> WireValue.WNumber(value.toString))
                              )
                            )
                          case other => (g, other)
                        }
                    }
                    "counters" -> WireValue.WObject(
                      if (present) updated
                      else
                        updated :+ (name.group -> WireValue.WObject(
                          Vector(name.name -> WireValue.WNumber(value.toString))
                        ))
                    )
                  case other => other
                })
              case other => other
            })
          case other => other
        })
      case other => other
    }

  /** Sets one field of one job in a DBLP outcome's `jobs[]`. */
  def setJobField(job: String, name: String, value: WireValue)(tree: WireValue): WireValue =
    tree match {
      case WireValue.WObject(fields) =>
        WireValue.WObject(fields.map {
          case ("jobs", WireValue.WArray(items)) =>
            "jobs" -> WireValue.WArray(items.map {
              case WireValue.WObject(jf) if jf.contains("job" -> WireValue.WString(job)) =>
                WireValue.WObject(jf.map { case (k, v) => if (k == name) (k, value) else (k, v) })
              case other => other
            })
          case other => other
        })
      case other => other
    }

  def editOutcome(runDir: Path)(edit: WireValue => WireValue): Unit =
    editJson(runDir.resolve(DblpPipeline.RunOutcomeFile))(edit)

  def editRunManifest(runDir: Path)(edit: WireValue => WireValue): Unit =
    editJson(runDir.resolve(DblpPipeline.RunManifestFile))(edit)

  /** A counter of one upstream job, read from its outcome. */
  def upstreamCounter(runDir: Path, job: String, name: CounterName): Long =
    DblpOutcomeFacts
      .read(text(runDir.resolve(DblpPipeline.RunOutcomeFile)))
      .getOrElse(throw new AssertionError("outcome facts"))
      .counter(job, name)

  /** Moves a file aside on a copy, so it is absent at its name. */
  def moveAside(path: Path): Unit = {
    Files.move(path, path.resolveSibling(path.getFileName.toString + ".aside"))
    ()
  }

  def str(s: String): WireValue = WireValue.WString(s)
  def num(n: Long): WireValue = WireValue.WNumber(n.toString)

  // ---- manifest edits for the gate specs (export copies only) ----------------------------------

  /** Copies a finished J09 run directory, so its export can be tampered with. */
  def copyExport(r: GraphExportRunResult, name: String): Path = {
    PipelineTestSupport.settledRun(r.runDir)
    val to = freshRoot(name).resolve("export")
    PipelineTestSupport.copyTree(r.runDir, to)
    to
  }

  /** Rewrites the export manifest of `runDir` from a decoded manifest, and, when `outcomeToo`, the
    * outcome's `exportManifestSha256` to the new manifest's hash.
    */
  def rewriteManifest(runDir: Path, manifestText: String, outcomeToo: Boolean): Unit = {
    write(manifestPath(runDir), manifestText)
    if (outcomeToo)
      editJson(outcomePath(runDir))(
        setField("exportManifestSha256", str(sha(manifestPath(runDir))))
      )
  }

  /** The decoded manifest at `runDir`. */
  def manifestOf(runDir: Path): GraphExportManifest =
    GraphExportManifest
      .read(text(manifestPath(runDir)))
      .fold(e => throw new AssertionError(e.mkString), identity)

  /** Edits the manifest as a JSON tree (keeping its compact form) and, when `outcomeToo`, rebinds
    * the outcome to it.
    */
  def editManifest(runDir: Path, outcomeToo: Boolean)(edit: WireValue => WireValue): Unit = {
    val tree =
      WireJson.parse(text(manifestPath(runDir))).fold(e => throw new AssertionError(e), identity)
    rewriteManifest(runDir, WireJson.render(edit(tree)), outcomeToo)
  }

  /** Replaces the value at a path of object keys and array indexes. */
  def at(path: List[Any], value: WireValue => WireValue)(tree: WireValue): WireValue =
    (path, tree) match {
      case (Nil, v)                                           => value(v)
      case ((key: String) :: rest, WireValue.WObject(fields)) =>
        WireValue.WObject(fields.map { case (k, v) =>
          if (k == key) (k, at(rest, value)(v)) else (k, v)
        })
      case ((index: Int) :: rest, WireValue.WArray(items)) =>
        WireValue.WArray(items.updated(index, at(rest, value)(items(index))))
      case _ => throw new AssertionError("no such path " + path)
    }

  def copyFile(from: Path, to: Path): Unit = {
    Files.copy(from, to, StandardCopyOption.COPY_ATTRIBUTES)
    ()
  }
}
