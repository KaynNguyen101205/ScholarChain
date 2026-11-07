package scholarchain.adversarial.hadoop

import java.nio.charset.{CodingErrorAction, StandardCharsets}
import java.nio.file.{Files, Path, StandardCopyOption}

import scala.concurrent.duration._

import scholarchain.domain.{ExportTable, GraphExportManifest, RunId, WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent J09 tests of work order 4J-E-TE-1 (phase-4j 30, 4J-E only).
//
// Every expectation in the specs is written from the frozen design (phase-4j 12, as amended by 14,
// 16, 17 section 2 and 19 with 20) and from the frozen expectations (22), never from hadoop-engineer's
// module tests. This file builds inputs, runs the public drivers DblpPipeline.run and
// GraphExportPipeline.run in process, and reads a J09 export only through
// PublicationGate.openGraphExport. Every run writes below a fresh directory in
// modules/hadoop/target/adversarial-hadoop. Tampering happens on copies. Nothing here deletes, and
// nothing changes a permission bit.
object GraphExportAdversarialSupport {

  /** The commit the accepted J09 fixtures name as `producingCommit` (the repository HEAD). */
  val ProducingCommit = "c356db28efa23894bf61fb4f7a0a6973a3db1968"
  val TreeStatement = "test-engineer 4J-E run on an uncommitted working tree based on c356db2"
  val Reducers = 2
  val SplitBytes: Long = 1L << 30

  val testBounds: GraphExportBounds =
    GraphExportBounds.design.copy(deadline = 120.seconds, killGrace = 10.seconds)

  def runIdOf(text: String): RunId =
    RunId.parse(text).fold(e => throw new AssertionError(e.mkString), identity)

  // ---- the frozen inputs (22; graph-export.expected.json) ---------------------------------------

  /** One frozen input and its pinned RunIds (22: run- + 24 zeros + 4a + input + role + attempt). */
  final case class Input(
      name: String,
      path: String,
      declarations: Option[String],
      evidence: EvidenceClass,
      snapshot: String,
      code: String
  ) {
    def upstreamRunId: RunId = runIdOf("run-000000000000000000000000" + "4a" + code + "0d01")
    def exportRunId: RunId = runIdOf("run-000000000000000000000000" + "4a" + code + "0e01")
    def altUpstreamRunId: RunId = runIdOf("run-000000000000000000000000" + "4a" + code + "0d02")
    def altExportRunId: RunId = runIdOf("run-000000000000000000000000" + "4a" + code + "0e02")
    def file: Path = repositoryRoot.resolve(path)
    def declarationsFile: Option[Path] = declarations.map(repositoryRoot.resolve)
  }

  val S2: Input = Input(
    "S2",
    "datasets/samples/dblp-real/dblp-real-sample.xml",
    None,
    EvidenceClass.RealReserialized,
    "2026-10-03",
    "02"
  )
  val S1: Input = Input(
    "S1",
    "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml",
    Some("datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"),
    EvidenceClass.RealRawExtract,
    "2026-10-03-raw-s1",
    "01"
  )
  val Synthetic: Input = Input(
    "SYNTHETIC",
    "tests/adversarial/hadoop/src/test/resources/graph-export/graph-export.synthetic.xml",
    None,
    EvidenceClass.Synthetic,
    "graph-export-synthetic",
    "0a"
  )
  val Seed: Input = Input(
    "SEED",
    "datasets/samples/fixtures/dblp-seed-works.synthetic.xml",
    None,
    EvidenceClass.Synthetic,
    "fixture-synthetic",
    "0b"
  )

  // ---- J09 runs ----------------------------------------------------------------------------------

  /** One J09 run with what a test needs to read it back. */
  final case class Export(root: Path, params: GraphExportParams, result: GraphExportRunResult) {
    def runDir: Path = result.runDir
    def runId: RunId = result.runId
    def snapshot: String = params.snapshot
    def outcome: RunOutcome = result.outcome
    def exportRoot: Path = runDir.resolve(GraphExportJobNames.Export).resolve("output")
    def describe: String =
      s"outcome=${outcome.wire} refusal=${result.refusal} inner=${result.innerReason} " +
        s"identity=${result.identity.map(_.wire)} failure=${result.failureReason.map(_.wire)} " +
        s"bound=${result.boundKind.map(_.wire)} completion=${result.exportRunCompletion} " +
        s"detail=${result.detail}"

    def open(): Either[PublicationRefused, GraphExportPublished] =
      openGraphExport(runDir, runId, snapshot)

    def published: GraphExportPublished =
      open().fold(r => throw new AssertionError("refused: " + r + "; " + describe), identity)
  }

  def openGraphExport(
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Either[PublicationRefused, GraphExportPublished] =
    PublicationGate.openGraphExport(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(runDir),
      runId,
      snapshot
    )

  def reason[A](gate: Either[PublicationRefused, A]): Option[String] =
    gate.left.toOption.map(_.reason.wire)

  def exportParams(
      root: Path,
      upstreamDir: Path,
      upstreamRunId: RunId,
      snapshot: String,
      runId: RunId,
      reducers: Int = Reducers,
      bounds: GraphExportBounds = testBounds,
      runRoot: Option[Path] = None
  ): GraphExportParams =
    GraphExportParams(
      ExportUpstreamRun(upstreamDir, upstreamRunId),
      snapshot,
      runId,
      runRoot.getOrElse(root.resolve("export-runs")),
      ProducingCommit,
      TreeStatement,
      SplitBytes,
      reducers,
      bounds
    )

  def runExport(
      label: String,
      upstreamDir: Path,
      upstreamRunId: RunId,
      snapshot: String,
      runId: RunId = DblpAdversarialSupport.freshRunId(),
      reducers: Int = Reducers,
      bounds: GraphExportBounds = testBounds,
      seams: GraphExportSeams = GraphExportSeams.production
  ): Export = {
    val root = freshWorkDir(label)
    val p = exportParams(root, upstreamDir, upstreamRunId, snapshot, runId, reducers, bounds)
    Export(root, p, GraphExportPipeline.run(p, seams))
  }

  def runExportOf(
      label: String,
      upstream: DblpAdversarialSupport.Run,
      runId: RunId = DblpAdversarialSupport.freshRunId(),
      bounds: GraphExportBounds = testBounds,
      seams: GraphExportSeams = GraphExportSeams.production
  ): Export =
    runExport(
      label,
      upstream.runDir,
      upstream.runId,
      upstream.snapshot,
      runId,
      bounds = bounds,
      seams = seams
    )

  def requireSucceeded(e: Export): Export = {
    if (e.outcome != RunOutcome.Succeeded) throw new AssertionError("J09: " + e.describe)
    e
  }

  // ---- DBLP upstreams ----------------------------------------------------------------------------

  /** The DBLP pipeline over a frozen input, through `paramsFor`, with the given RunId. */
  def runUpstream(
      label: String,
      input: Input,
      runId: RunId,
      reducers: Int = Reducers
  ): DblpAdversarialSupport.Run = {
    val root = freshWorkDir(label)
    val params = DblpAdversarialSupport.paramsFor(
      root,
      input.file,
      reducers = reducers,
      declarations = input.declarationsFile,
      runId = runId,
      snapshot = input.snapshot,
      evidence = input.evidence
    )
    IdentifierAdversarialSupport.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
  }

  /** A DBLP upstream over an in-memory document. */
  def runDocument(
      label: String,
      records: Seq[String],
      snapshot: String,
      declarations: Option[Path] = None,
      bounds: PipelineBounds = PipelineBounds.design
  ): DblpAdversarialSupport.Run =
    DblpAdversarialSupport.runBytes(
      label,
      DblpAdversarialSupport.document(records*),
      snapshot = snapshot,
      declarations = declarations,
      bounds = bounds
    )

  /** A pinned pair (upstream, J09) over one frozen input. */
  final case class Pinned(input: Input, upstream: DblpAdversarialSupport.Run, j09: Export)

  def pinned(input: Input, alternate: Boolean): Pinned = {
    val tag = input.name.toLowerCase + (if (alternate) "-alt" else "-pin")
    val up = runUpstream(
      "j09e-" + tag + "-dblp",
      input,
      if (alternate) input.altUpstreamRunId else input.upstreamRunId
    )
    val ex = requireSucceeded(
      runExport(
        "j09e-" + tag + "-export",
        up.runDir,
        up.runId,
        input.snapshot,
        if (alternate) input.altExportRunId else input.exportRunId
      )
    )
    Pinned(input, up, ex)
  }

  // Each pinned run is made once per JVM and shared by the specs that read it (they only read).
  lazy val s2Pinned: Pinned = pinned(S2, alternate = false)
  lazy val s1Pinned: Pinned = pinned(S1, alternate = false)
  lazy val syntheticPinned: Pinned = pinned(Synthetic, alternate = false)
  lazy val s2Alternate: Pinned = pinned(S2, alternate = true)
  lazy val s1Alternate: Pinned = pinned(S1, alternate = true)
  lazy val syntheticAlternate: Pinned = pinned(Synthetic, alternate = true)

  // ---- reading lines -----------------------------------------------------------------------------

  /** The LF-terminated lines of a file, strict UTF-8. Bytes after the last LF fail the caller. */
  def strictLines(file: Path): Vector[String] = {
    val bytes = Files.readAllBytes(file)
    if (bytes.nonEmpty && bytes.last != '\n'.toByte)
      throw new AssertionError(file.toString + ": bytes follow the last LF")
    val text = StandardCharsets.UTF_8
      .newDecoder()
      .onMalformedInput(CodingErrorAction.REPORT)
      .onUnmappableCharacter(CodingErrorAction.REPORT)
      .decode(java.nio.ByteBuffer.wrap(bytes))
      .toString
    if (text.isEmpty) Vector.empty else text.split("\n", -1).toVector.dropRight(1)
  }

  /** The lines of each table and partition of an export the gate accepted, by listed path only. */
  def gateLines(p: GraphExportPublished): Map[(String, String), Vector[String]] = {
    val root = java.nio.file.Paths.get(p.exportRoot.toUri)
    p.manifest.run.files
      .groupBy(f => (f.table.wire, f.partitionValue))
      .map { case (k, fs) => k -> fs.flatMap(f => strictLines(root.resolve(f.path))) }
  }

  def tableLines(
      byPartition: Map[(String, String), Vector[String]],
      table: String
  ): Vector[String] =
    byPartition.toVector.filter(_._1._1 == table).sortBy(_._1._2).flatMap(_._2)

  val Tables: Vector[String] = Vector("authorships", "pairs", "teams", "works")

  def exportTable(name: String): ExportTable = ExportTable.values.find(_.wire == name).get

  // ---- the S-8 listing ---------------------------------------------------------------------------

  /** One entry of a recursive listing: relative path, kind, size and SHA-256 (files only). */
  final case class Listed(path: String, kind: String, size: Long, sha256: String)

  /** The recursive listing under `root` (19 S-8), or None when it does not exist. */
  def listing(root: Path): Option[Vector[Listed]] =
    if (!Files.exists(root)) None
    else {
      val vanishable = VanishTolerance.vanishableRootOf(root)
      val scan = VanishTolerance.walkTolerant(root, vanishable)
      Some(
        scan.entries
          .flatMap { e =>
            val rel = root.relativize(e.path).toString
            e.kind match {
              case VanishTolerance.Kind.RegularFile =>
                VanishTolerance
                  .readTolerant(e.path, vanishable)
                  .map(b => Listed(rel, "file", e.size, GraphExportIndependentOracle.sha256(b)))
              case VanishTolerance.Kind.Directory => Some(Listed(rel, "dir", 0L, ""))
              case VanishTolerance.Kind.Other     => Some(Listed(rel, "other", e.size, ""))
            }
          }
          .sortBy(_.path)
      )
    }

  // ---- copies and edits --------------------------------------------------------------------------

  /** Copies a tree to `to`, which must not exist. A vanish under the source's `hadoop-tmp` is
    * tolerated and counted (G-3).
    */
  def copyTree(from: Path, to: Path): Path = {
    val vanishable = VanishTolerance.vanishableRootOf(from)
    VanishTolerance.walkTolerant(from, vanishable).entries.foreach { e =>
      val target = to.resolve(from.relativize(e.path).toString)
      if (e.kind == VanishTolerance.Kind.Directory) Files.createDirectories(target)
      else {
        Files.createDirectories(target.getParent)
        VanishTolerance.tolerating(e.path, vanishable)(
          Files.copy(e.path, target, StandardCopyOption.COPY_ATTRIBUTES)
        )
      }
    }
    to
  }

  def copyRun(from: Path, label: String): Path = copyTree(from, freshWorkDir(label).resolve("run"))

  def text(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  def writeText(path: Path, value: String): Unit = {
    Files.write(path, value.getBytes(StandardCharsets.UTF_8))
    ()
  }

  /** Moves a file aside within its directory (a rename, never a delete). */
  def rename(path: Path, newName: String): Path =
    Files.move(path, path.resolveSibling(newName))

  def tree(text: String): WireValue =
    WireJson.parse(text).fold(e => throw new AssertionError(e.mkString), identity)

  /** Replaces the value at an object path; every step must exist. */
  def setAt(node: WireValue, path: List[String], value: WireValue): WireValue =
    (node, path) match {
      case (_, Nil)                        => value
      case (WObject(fields), step :: rest) =>
        val i = fields.indexWhere(_._1 == step)
        if (i < 0) throw new AssertionError("no field " + step)
        WObject(fields.updated(i, (step, setAt(fields(i)._2, rest, value))))
      case (other, step :: _) => throw new AssertionError("not an object at " + step + ": " + other)
    }

  def getAt(node: WireValue, path: List[String]): WireValue =
    (node, path) match {
      case (_, Nil)                        => node
      case (WObject(fields), step :: rest) =>
        getAt(fields.find(_._1 == step).map(_._2).getOrElse(WNull), rest)
      case _ => WNull
    }

  def withoutField(node: WireValue, name: String): WireValue = node match {
    case WObject(fields) => WObject(fields.filterNot(_._1 == name))
    case other           => other
  }

  def editJson(file: Path)(edit: WireValue => WireValue): Unit =
    writeText(file, WireJson.render(edit(tree(text(file)))))

  /** In a DBLP `run-outcome.json` tree: sets one counter of one job (adding it when absent). */
  def setCounter(outcome: WireValue, job: String, group: String, name: String, n: Long): WireValue =
    outcome match {
      case WObject(fields) =>
        WObject(fields.map {
          case ("jobs", WArray(items)) =>
            "jobs" -> WArray(items.map { item =>
              if (getAt(item, List("job")) != WString(job)) item
              else {
                val counters = getAt(item, List("counters")) match {
                  case WObject(gs) => gs
                  case _           => Vector.empty
                }
                val groupFields = counters.find(_._1 == group).map(_._2) match {
                  case Some(WObject(cs)) => cs
                  case _                 => Vector.empty
                }
                val updatedGroup =
                  if (groupFields.exists(_._1 == name))
                    groupFields.map(c => if (c._1 == name) name -> WNumber(n.toString) else c)
                  else groupFields :+ (name -> WNumber(n.toString))
                val updatedCounters =
                  if (counters.exists(_._1 == group))
                    counters.map(g => if (g._1 == group) group -> WObject(updatedGroup) else g)
                  else counters :+ (group -> WObject(updatedGroup))
                setAt(item, List("counters"), WObject(updatedCounters))
              }
            })
          case other => other
        })
      case other => other
    }

  def counterOf(outcome: WireValue, job: String, group: String, name: String): Long =
    getAt(outcome, List("jobs")) match {
      case WArray(items) =>
        items
          .find(i => getAt(i, List("job")) == WString(job))
          .map(i => getAt(i, List("counters", group, name)))
          .collect { case WNumber(t) => t.toLong }
          .getOrElse(0L)
      case _ => 0L
    }

  def number(n: Long): WireValue = WNumber(n.toString)

  /** Re-binds a run completion to the current text of one job's `job-completion.json`. */
  def rebindJob(runDir: Path, job: String): Unit = {
    val completionFile = runDir.resolve(PublicationLayout.RunCompletionFile)
    val jobFile = runDir.resolve(job).resolve("output").resolve(PublicationLayout.JobCompletionFile)
    val digest = GraphExportIndependentOracle.sha256(Files.readAllBytes(jobFile))
    val c = RunCompletionCodec.parse(text(completionFile)).get
    writeText(
      completionFile,
      RunCompletionCodec.render(c.copy(jobs = c.jobs.map {
        case (`job`, _) => (job, digest)
        case other      => other
      }))
    )
  }

  /** The part files a job completion lists for one named output, relative to the job output. */
  def listedParts(runDir: Path, job: String, output: String): Vector[Path] = {
    val out = runDir.resolve(job).resolve("output")
    val c = JobCompletionCodec.parse(text(out.resolve(PublicationLayout.JobCompletionFile))).get
    c.files.filter(_.path.startsWith(output + "/")).map(f => out.resolve(f.path))
  }

  // ---- J09 export edits --------------------------------------------------------------------------

  def manifestFile(runDir: Path): Path =
    runDir
      .resolve(GraphExportJobNames.Export)
      .resolve("output")
      .resolve(GraphExportManifest.FileName)

  def outcomeFile(runDir: Path): Path = runDir.resolve(GraphExportPipeline.RunOutcomeFile)

  /** Rewrites a copied export's manifest, and, when `rebind`, the outcome's `exportManifestSha256`
    * to the new text's SHA-256 (the "outcome rewritten to match" constructions of 19 S-6).
    * `mustStayValid` asserts that the edited manifest still decodes (M2): the S-6 rows keep it
    * valid.
    */
  def rewriteManifest(runDir: Path, rebind: Boolean, mustStayValid: Boolean = true)(
      edit: WireValue => WireValue
  ): String = {
    val file = manifestFile(runDir)
    val before = text(file)
    val after = WireJson.render(edit(tree(before)))
    if (mustStayValid)
      GraphExportManifest.read(after).fold(e => throw new AssertionError(e.mkString), identity)
    writeText(file, after)
    val oldSha = GraphExportIndependentOracle.sha256(GraphExportIndependentOracle.utf8(before))
    val newSha = GraphExportIndependentOracle.sha256(GraphExportIndependentOracle.utf8(after))
    if (rebind) {
      val o = text(outcomeFile(runDir))
      if (!o.contains("\"exportManifestSha256\":\"" + oldSha + "\""))
        throw new AssertionError("the outcome does not name the manifest")
      writeText(outcomeFile(runDir), o.replace(oldSha, newSha))
    }
    after
  }

  /** The `content.tables[name=table]` object of a manifest tree, edited. */
  def editTable(m: WireValue, table: String)(edit: WireValue => WireValue): WireValue = {
    val tables = getAt(m, List("content", "tables")) match {
      case WArray(items) =>
        WArray(items.map(t => if (getAt(t, List("name")) == WString(table)) edit(t) else t))
      case other => throw new AssertionError("no tables: " + other)
    }
    setAt(m, List("content", "tables"), tables)
  }

  def editFiles(m: WireValue)(edit: Vector[WireValue] => Vector[WireValue]): WireValue =
    getAt(m, List("run", "files")) match {
      case WArray(items) => setAt(m, List("run", "files"), WArray(edit(items)))
      case other         => throw new AssertionError("no files: " + other)
    }

  def longAt(node: WireValue, path: List[String]): Long = getAt(node, path) match {
    case WNumber(t) => t.toLong
    case other      => throw new AssertionError("not a number at " + path + ": " + other)
  }

  // ---- access recording (4J-F F-1) ---------------------------------------------------------------

  /** One recorded file-system call: the operation and the absolute path it named. */
  final case class Access(op: String, path: String) {
    def name: String = path.substring(path.lastIndexOf('/') + 1)
  }

  /** A test-only file system over the raw local one that records, in call order, every path-naming
    * call a reader can use to learn about a file: exists, getFileStatus (which the base isFile and
    * isDirectory call), open, listStatus, listFiles and listLocatedStatus. It changes nothing and
    * answers as the raw file system does. It is a `FilterFileSystem`, not a `LocalFileSystem`, so
    * `PublicationIo.raw` passes it through unchanged and the gate makes every call through it.
    */
  final class AccessRecordingFileSystem(raw: org.apache.hadoop.fs.FileSystem)
      extends org.apache.hadoop.fs.FilterFileSystem(raw) {
    private val log = scala.collection.mutable.ArrayBuffer.empty[Access]
    def accesses: Vector[Access] = synchronized(log.toVector)
    private def note(op: String, f: org.apache.hadoop.fs.Path): Unit =
      synchronized { log += Access(op, f.toUri.getPath); () }

    override def exists(f: org.apache.hadoop.fs.Path): Boolean = {
      note("exists", f); super.exists(f)
    }
    override def getFileStatus(f: org.apache.hadoop.fs.Path): org.apache.hadoop.fs.FileStatus = {
      note("getFileStatus", f); super.getFileStatus(f)
    }
    override def open(
        f: org.apache.hadoop.fs.Path,
        bufferSize: Int
    ): org.apache.hadoop.fs.FSDataInputStream = { note("open", f); super.open(f, bufferSize) }
    override def open(f: org.apache.hadoop.fs.Path): org.apache.hadoop.fs.FSDataInputStream =
      open(f, 4096)
    override def listStatus(
        f: org.apache.hadoop.fs.Path
    ): Array[org.apache.hadoop.fs.FileStatus] = {
      note("listStatus", f); super.listStatus(f)
    }
    override def listFiles(
        f: org.apache.hadoop.fs.Path,
        recursive: Boolean
    ): org.apache.hadoop.fs.RemoteIterator[org.apache.hadoop.fs.LocatedFileStatus] = {
      note("listFiles", f); super.listFiles(f, recursive)
    }
    override def listLocatedStatus(
        f: org.apache.hadoop.fs.Path
    ): org.apache.hadoop.fs.RemoteIterator[org.apache.hadoop.fs.LocatedFileStatus] = {
      note("listLocatedStatus", f); super.listLocatedStatus(f)
    }
  }

  /** A fresh recorder over the raw local file system. */
  def recordingFs(): AccessRecordingFileSystem =
    new AccessRecordingFileSystem(
      org.apache.hadoop.fs.FileSystem.getLocal(new org.apache.hadoop.conf.Configuration()).getRaw
    )

  /** `openGraphExport` through a recorder; the result and every call the gate made. */
  def openGraphExportRecorded(
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): (Either[PublicationRefused, GraphExportPublished], Vector[Access]) = {
    val fs = recordingFs()
    val r = PublicationGate.openGraphExport(
      fs,
      DblpAdversarialSupport.hadoopPath(runDir),
      runId,
      snapshot
    )
    (r, fs.accesses)
  }

  /** The absolute path string a recorder logs for a local file. */
  def recordedPath(file: Path): String = file.toAbsolutePath.normalize.toString
}
