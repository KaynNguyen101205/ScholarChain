package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  LinkOption,
  Path,
  StandardCopyOption,
  StandardOpenOption
}

import scala.util.control.NonFatal

import scholarchain.domain.{
  DecisionSubjectKind,
  Enc,
  MatchDecisionV2,
  MatchOutcome,
  ResolutionWire,
  RunId,
  StrictUtf8,
  UnsignedUtf8,
  WireJson,
  WireValue
}

// Phase 5A, work order 5A-HE-RB11 (record 773, human order 768 item 2; record 558 R-B11;
// match-scoring-v1 section 12, Hadoop row; JOBS.md, "The README layout export of a J10 run"). The
// local export of one committed J10 decision run to the README layout
// `<exportRoot>/match-decisions/policy=<decisionPolicyVersion>/run_id=<runId>/`. It reads the decision
// run only through `DecisionRunGate.openDecisionRun` (Dc and every listed file verified by SHA-256),
// copies each listed decision part file byte for byte from the gate's verified channel bytes, writes
// a Hadoop-local manifest `decision-export-completion-v1`, and publishes the whole directory by one
// rename of a staging directory. It never overwrites, never writes into the decision run, and writes
// nothing to S3 (the S3 copy is storage-engineer's, Phase 7). It decides no identity: every decision
// line is J10's, decoded only to count and to check that it belongs to the run, never re-encoded.

/** The parameters of an export. `decisionRunId` and `decisionSnapshot` are the run the caller asks
  * for: the gate must bind the run directory for exactly them.
  */
final case class DecisionExportParams(
    decisionRunDir: Path,
    decisionRunId: RunId,
    decisionSnapshot: String,
    exportRoot: Path,
    baseCommit: String
)

/** One exported part file. `path` is relative to the export directory; `sourcePath` is the path Dc
  * lists, relative to the decision run directory.
  */
final case class ExportedFile(
    path: String,
    sourcePath: String,
    bytes: Long,
    sha256: String,
    records: Long
)

/** What the export binds of its decision run. */
final case class ExportSource(
    runId: String,
    snapshot: String,
    runDir: String,
    completionSha256: String,
    evidenceClass: String,
    decisionPolicyVersion: String,
    baseCommit: String
)

/** The counts of the exported decision lines. Every map holds every key of its closed set, in the
  * order of `MatchOutcome.values` and `DecisionSubjectKind.values`. `thresholdSetVersions` maps
  * each distinct `thresholdSetVersion` (None for a null one) to its line count.
  */
final case class DecisionTally(
    records: Long,
    byOutcome: Vector[(String, Long)],
    byKind: Vector[(String, Long)],
    byKindAndOutcome: Vector[(String, Vector[(String, Long)])],
    thresholdSetVersions: Vector[(Option[String], Long)]
) {
  def outcome(wire: String): Long = byOutcome.find(_._1 == wire).fold(0L)(_._2)
  def kind(wire: String): Long = byKind.find(_._1 == wire).fold(0L)(_._2)
}

/** The typed result of an export. Exactly one of `refusalCode` and `failureReason` is set on every
  * outcome but SUCCEEDED, which sets neither.
  */
final case class DecisionExportResult(
    outcome: RunOutcome,
    detail: String,
    refusalCode: Option[String],
    failureReason: Option[String],
    exportDir: Option[Path],
    manifestSha256: Option[String],
    source: Option[ExportSource],
    files: Vector[ExportedFile],
    tally: Option[DecisionTally]
) {
  def exitCode: Int = outcome.exitCode
  def resultLine: String =
    s"RESULT outcome=${outcome.wire} code=${refusalCode.orElse(failureReason).getOrElse("none")}"
}

/** The test seams of an export (work order 5A-HE-RB11-2, record 786; review 785 F1 and F3). Each is
  * a no-op in `DecisionExportSeams.Production`, the only value `DecisionExport.run` uses; tests
  * reach the others through `DecisionExport.runWith`. `afterWrite` sees each staged file just after
  * its write and before its read-back; `afterStaged` sees the staging directory after every file is
  * written and verified, before the second gate pass; `beforeRename` sees the target after the step
  * 12 target check and before the move; `afterRename` sees the target after the move and before
  * `openExport` verifies it.
  */
final case class DecisionExportSeams(
    afterWrite: Path => Unit = _ => (),
    afterStaged: Path => Unit = _ => (),
    beforeRename: Path => Unit = _ => (),
    afterRename: Path => Unit = _ => ()
)

object DecisionExportSeams {
  val Production: DecisionExportSeams = DecisionExportSeams()
}

/** A verified export, as `DecisionExport.openExport` read it. */
final case class OpenedExport(
    exportDir: Path,
    manifestSha256: String,
    source: ExportSource,
    files: Vector[ExportedFile],
    tally: DecisionTally
)

object DecisionExport {

  val Producer: String = "DecisionRunExport"
  val ManifestSchema: String = "decision-export-completion-v1"

  /** The manifest's name in the export directory. The leading `_` keeps it out of Hadoop and Spark
    * input listings of the decision part files.
    */
  val ManifestName: String = "_decision-export-completion.json"

  /** The README layout's top segment (record 558 R-B11). */
  val LayoutRoot: String = "match-decisions"

  /** The only listed-path shape a J10 Dc has; group 1 is the exported file name. */
  private val SourcePath = "MatchDecisionJob/output/decisions/(part-r-[0-9]{5})".r

  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val FileNameEncoding: String = DecisionRunGate.EncodingStop

    /** The gate's completion read found no `decision-run-completion.json` (never committed, staged
      * only, or revoked).
      */
    val NotCommitted = "DECISION_RUN_NOT_COMMITTED"

    /** The gate sorted the run *not strict*; `detail` names the row and the path. */
    val NotStrict = "DECISION_RUN_NOT_STRICT"

    /** Dc's `runId` or `snapshot` is not the asked-for one. */
    val NotBound = "DECISION_RUN_NOT_BOUND"

    /** Dc's producer or job list is not J10's. */
    val NotJ10 = "DECISION_RUN_NOT_J10"
    val FileAbsent = "DECISION_FILE_ABSENT"

    /** A listed file's bytes do not have its listed SHA-256 or byte count. */
    val HashMismatch = "DECISION_FILE_HASH_MISMATCH"
    val EvidenceClassMismatch = "DECISION_EVIDENCE_CLASS_MISMATCH"
    val UnsupportedSourcePath = "UNSUPPORTED_SOURCE_PATH"
    val RecordNotReadable = "DECISION_RECORD_NOT_READABLE"
    val RecordCountMismatch = "DECISION_RECORD_COUNT_MISMATCH"
    val RunIdMismatch = "DECISION_RUN_ID_MISMATCH"
    val PolicyMismatch = "DECISION_POLICY_MISMATCH"
    val DuplicateDecisionId = "DUPLICATE_DECISION_ID"

    /** Something already exists at the target `run_id=<runId>` directory. */
    val TargetExists = "EXPORT_TARGET_EXISTS"

    /** Something already exists at the staging directory (another export, or a leftover). */
    val StagingOccupied = "EXPORT_STAGING_OCCUPIED"
    val PreconditionFailed = "PRECONDITION_FAILED"
  }

  object Failure {
    val DirectoryCreateFailed = "EXPORT_DIRECTORY_CREATE_FAILED"
    val WriteFailed = "EXPORT_WRITE_FAILED"

    /** A staged copy, read back from disk, does not have its source file's SHA-256. */
    val CopyMismatch = "EXPORT_COPY_MISMATCH"

    /** The second gate pass, after staging, differs from the first or does not bind. */
    val SourceChanged = "SOURCE_CHANGED"
    val PublishFailed = "EXPORT_PUBLISH_FAILED"

    /** Published, but `openExport` on the published directory did not verify it. */
    val VerifyFailed = "EXPORT_VERIFY_FAILED"
  }

  /** `<exportRoot>/match-decisions/policy=<policy>`. */
  def policyDir(exportRoot: Path, policy: String): Path =
    exportRoot.resolve(LayoutRoot).resolve("policy=" + policy)

  /** The README-layout directory of one decision run. */
  def exportDirOf(exportRoot: Path, policy: String, runId: RunId): Path =
    policyDir(exportRoot, policy).resolve("run_id=" + runId.value)

  /** The staging directory, a sibling of the target, so the publish is one same-directory rename.
    */
  def stagingDirOf(exportRoot: Path, policy: String, runId: RunId): Path =
    policyDir(exportRoot, policy).resolve("_staging.run_id=" + runId.value)

  def layoutOf(policy: String, runId: String): String =
    LayoutRoot + "/policy=" + policy + "/run_id=" + runId + "/"

  def run(params: DecisionExportParams): DecisionExportResult =
    runWith(params, System.getProperty("sun.jnu.encoding"))

  /** The test seams: `fileNameEncoding`, and `seams` (`DecisionExportSeams`). `run` uses the JVM's
    * `sun.jnu.encoding` and `DecisionExportSeams.Production` only.
    */
  private[hadoop] def runWith(
      params: DecisionExportParams,
      fileNameEncoding: String,
      seams: DecisionExportSeams = DecisionExportSeams.Production
  ): DecisionExportResult =
    try
      prepare(params, fileNameEncoding) match {
        case Left((code, detail)) => refused(code, detail)
        case Right(p)             => publish(params, fileNameEncoding, p, seams)
      }
    catch {
      case NonFatal(e) =>
        refused(Refusal.PreconditionFailed, "the export stopped on " + e.getClass.getName)
    }

  private def refused(code: String, detail: String): DecisionExportResult =
    DecisionExportResult(
      RunOutcome.Refused,
      detail,
      Some(code),
      None,
      None,
      None,
      None,
      Vector.empty,
      None
    )

  private def failed(
      reason: String,
      detail: String,
      exportDir: Option[Path],
      p: Prepared
  ): DecisionExportResult =
    DecisionExportResult(
      RunOutcome.Failed,
      reason + ": " + detail,
      None,
      Some(reason),
      exportDir,
      None,
      Some(p.source),
      p.files,
      Some(p.tally)
    )

  /** Everything decided before any write. */
  private final case class Prepared(
      source: ExportSource,
      contents: Vector[Array[Byte]],
      files: Vector[ExportedFile],
      tally: DecisionTally,
      manifest: Array[Byte]
  )

  private def safePath(p: Path): Boolean =
    ResolutionPipeline.isSafeRunPath(p) && p.normalize == p

  /** The prefixes of an absolute path, the root's first name first and `p` last. */
  private def prefixes(p: Path): Vector[Path] =
    (1 to p.getNameCount).toVector.map(i => p.getRoot.resolve(p.subpath(0, i)))

  /** The first prefix of `p`, in `prefixes` order, that is a symbolic link. Only prefixes that
    * exist (without following the last name) are looked at, so a link anywhere on the existing part
    * of the path is found, a dangling one included.
    */
  private[hadoop] def firstLink(p: Path): Option[Path] =
    prefixes(p).iterator
      .takeWhile(q => Files.exists(q, LinkOption.NOFOLLOW_LINKS))
      .find(q => Files.isSymbolicLink(q))

  /** `p` with its deepest existing ancestor (following links) replaced by that ancestor's real path
    * and the rest of `p` appended unchanged. Left when the real path cannot be read.
    */
  private[hadoop] def realOf(p: Path): Either[String, Path] =
    try {
      var q = p
      var rest = List.empty[Path]
      while (q.getParent != null && !Files.exists(q)) {
        rest = q.getFileName :: rest
        q = q.getParent
      }
      Right(rest.foldLeft(q.toRealPath())(_ resolve _))
    } catch {
      case NonFatal(e) =>
        Left(p.toString + " has no readable real path: " + e.getClass.getSimpleName)
    }

  /** Step 2's overlap and link rule (review 785 F2): None when the real paths of the decision run
    * directory and the export root do not contain each other, in either direction, and neither path
    * traverses a symbolic link; otherwise the reason.
    */
  private[hadoop] def overlapProblem(runDir: Path, exportRoot: Path): Option[String] =
    (realOf(runDir), realOf(exportRoot)) match {
      case (Left(why), _)                                    => Some(why)
      case (_, Left(why))                                    => Some(why)
      case (Right(run), Right(root)) if root.startsWith(run) =>
        Some(
          "the export root lies inside the decision run directory (real paths " + root + " and " +
            run + ")"
        )
      case (Right(run), Right(root)) if run.startsWith(root) =>
        Some(
          "the decision run directory lies inside the export root (real paths " + run + " and " +
            root + ")"
        )
      case _ =>
        firstLink(runDir)
          .map(l => "the decision run directory traverses the symbolic link " + l)
          .orElse(
            firstLink(exportRoot).map(l => "the export root traverses the symbolic link " + l)
          )
    }

  /** Steps 1 to 7 (JOBS.md, "The README layout export"): REFUSED with nothing written. */
  private def prepare(
      p: DecisionExportParams,
      encoding: String
  ): Either[(String, String), Prepared] =
    if (
      p == null || p.decisionRunDir == null || p.decisionRunId == null ||
      p.decisionSnapshot == null || p.exportRoot == null || p.baseCommit == null ||
      !p.baseCommit.matches("[0-9a-f]{40}")
    )
      Left(Refusal.InvalidParameter -> "every parameter is required; the base commit is 40 hex")
    else if (
      !safePath(p.decisionRunDir) || !safePath(p.exportRoot) ||
      !DblpPipeline.isSafeLabel(p.decisionSnapshot)
    )
      Left(
        Refusal.UnsafeRunPath ->
          "the paths must be absolute, normalized and safe, the snapshot a label"
      )
    else
      overlapProblem(p.decisionRunDir, p.exportRoot) match {
        case Some(why) => Left(Refusal.UnsafeRunPath -> why)
        case None if encoding != DecisionRunGate.RequiredEncoding =>
          Left(Refusal.FileNameEncoding -> ("sun.jnu.encoding is " + encoding + ", not UTF-8"))
        case None =>
          DecisionRunGate.openDecisionRunWith(
            p.decisionRunDir,
            DecisionRunGate.ByteBound,
            encoding
          ) match {
            case DecisionRunRead.EncodingUnsupported(e) =>
              Left(Refusal.FileNameEncoding -> ("sun.jnu.encoding is " + e + ", not UTF-8"))
            case DecisionRunRead.Absent =>
              Left(
                Refusal.NotCommitted ->
                  ("no " + DecisionRunGate.CompletionName + " in the decision run directory")
              )
            case DecisionRunRead.NotStrict(row, at, detail) =>
              Left(Refusal.NotStrict -> (row.wire + " at " + at + ": " + detail))
            case present: DecisionRunRead.Present => verify(p, present)
          }
      }

  private def verify(
      p: DecisionExportParams,
      present: DecisionRunRead.Present
  ): Either[(String, String), Prepared] = {
    val dc = present.completion
    val listed = present.files
    def firstOf[A](xs: Iterable[A])(test: A => Option[(String, String)]) =
      xs.iterator.map(test).collectFirst { case Some(r) => r }
    val fileProblem = firstOf(listed) {
      case a: DecisionListedRead.Absent =>
        Some(Refusal.FileAbsent -> (a.listed.path + " (" + a.row.wire + " at " + a.at + ")"))
      case f: DecisionListedRead.Present if !f.hasListedSha256 =>
        Some(
          Refusal.HashMismatch ->
            (f.listed.path + " has " + f.sha256 + ", Dc lists " + f.listed.sha256)
        )
      case f: DecisionListedRead.Present if f.length != f.listed.bytes =>
        Some(
          Refusal.HashMismatch ->
            (f.listed.path + " has " + f.length + " bytes, Dc lists " + f.listed.bytes)
        )
      case _ => None
    }
    if (dc.runId != p.decisionRunId || dc.snapshot != p.decisionSnapshot)
      Left(
        Refusal.NotBound ->
          ("Dc names " + dc.runId.value + " at " + dc.snapshot + ", not the asked-for " +
            p.decisionRunId.value + " at " + p.decisionSnapshot)
      )
    else if (
      dc.producer != DecisionJobNames.Decision ||
      dc.jobs.map(_.job) != DecisionJobNames.All
    )
      Left(Refusal.NotJ10 -> ("Dc's producer is " + dc.producer + ", not a J10 run"))
    else if (fileProblem.isDefined) Left(fileProblem.get)
    else if (!DecisionRunGate.binds(present, p.decisionRunId, p.decisionSnapshot))
      Left(Refusal.NotBound -> "the gate does not bind the decision run")
    else if (dc.evidenceClass != present.outcomeEvidenceClass)
      Left(
        Refusal.EvidenceClassMismatch ->
          ("Dc's evidence class is " + dc.evidenceClass + ", the decision outcome's " +
            present.outcomeEvidenceClass)
      )
    else if (!DblpPipeline.isSafeLabel(dc.decisionPolicyVersion))
      Left(Refusal.UnsafeRunPath -> "the decision policy label is not a safe path segment")
    else {
      val read = listed.collect { case f: DecisionListedRead.Present => f }
      val names = read.map(f =>
        f.listed.path match {
          case SourcePath(name) => Right(name)
          case other            => Left(other)
        }
      )
      names.collectFirst { case Left(path) => path } match {
        case Some(path) =>
          Left(
            Refusal.UnsupportedSourcePath ->
              (path + " is not MatchDecisionJob/output/decisions/part-r-NNNNN")
          )
        case None =>
          val exportNames = names.collect { case Right(n) => n }
          if (exportNames.distinct.size != exportNames.size)
            Left(Refusal.UnsupportedSourcePath -> "two listed files share one file name")
          else {
            val contents = read.map(_.content)
            tally(
              exportNames.zip(read.map(_.listed.path)).zip(contents).map { case ((n, s), c) =>
                (n, s, c)
              },
              dc.runId.value,
              dc.decisionPolicyVersion
            ).flatMap { case (files, t) =>
              if (t.records != dc.records)
                Left(
                  Refusal.RecordCountMismatch ->
                    ("the listed files hold " + t.records + " lines, Dc records " + dc.records)
                )
              else {
                val source = ExportSource(
                  dc.runId.value,
                  dc.snapshot,
                  p.decisionRunDir.toString,
                  present.completionSha256,
                  dc.evidenceClass,
                  dc.decisionPolicyVersion,
                  p.baseCommit
                )
                Right(Prepared(source, contents, files, t, render(source, files, t)))
              }
            }
          }
      }
    }
  }

  /** Every line of every file, in the given order: the file ends with LF (or is empty), each line
    * decodes strictly and canonically as `match-decision-v2` (`ResolutionWire.decodeLine`), names
    * `runId` in `provenance.runId` and `policy` in `decisionPolicyVersion`, and no two lines share
    * a `decisionId`. Left with the first failure. Shared by the writer and `openExport`.
    */
  private[hadoop] def tally(
      files: Vector[(String, String, Array[Byte])],
      runId: String,
      policy: String
  ): Either[(String, String), (Vector[ExportedFile], DecisionTally)] = {
    val outcomes = MatchOutcome.values.map(_.wire)
    val kinds = DecisionSubjectKind.values.map(_.wire)
    val cells = scala.collection.mutable.HashMap.empty[(String, String), Long]
    val thresholds = scala.collection.mutable.HashMap.empty[Option[String], Long]
    val ids = scala.collection.mutable.HashSet.empty[String]
    val out = Vector.newBuilder[ExportedFile]
    var problem: Option[(String, String)] = None
    val it = files.iterator
    while (problem.isEmpty && it.hasNext) {
      val (name, sourcePath, content) = it.next()
      if (content.nonEmpty && content.last != 0x0a)
        problem = Some(Refusal.RecordNotReadable -> (sourcePath + ": bytes after the last LF"))
      else {
        val lines = DecisionRunGate.splitLines(content)
        val li = lines.iterator.zipWithIndex
        while (problem.isEmpty && li.hasNext) {
          val (line, i) = li.next()
          val at = sourcePath + " line " + (i + 1)
          ResolutionWire.decodeLine(MatchDecisionV2, line) match {
            case Left(_) =>
              problem = Some(Refusal.RecordNotReadable -> at)
            case Right(d) if d.provenance.runId.value != runId =>
              problem = Some(
                Refusal.RunIdMismatch -> (at + " names " + d.provenance.runId.value + ", not " + runId)
              )
            case Right(d) if d.decisionPolicyVersion != policy =>
              problem = Some(
                Refusal.PolicyMismatch -> (at + " names " + d.decisionPolicyVersion + ", not " + policy)
              )
            case Right(d) if !ids.add(d.decisionId.value) =>
              problem = Some(
                Refusal.DuplicateDecisionId -> (d.decisionId.value + " again at " + at)
              )
            case Right(d) =>
              val cell = (d.subjectKind.wire, d.outcome.wire)
              cells.update(cell, cells.getOrElse(cell, 0L) + 1L)
              val t = d.scoring.thresholdSetVersion
              thresholds.update(t, thresholds.getOrElse(t, 0L) + 1L)
          }
        }
        out += ExportedFile(
          name,
          sourcePath,
          content.length.toLong,
          DecisionRunGate.sha256Of(content),
          lines.size.toLong
        )
      }
    }
    problem match {
      case Some(p) => Left(p)
      case None    =>
        def cell(k: String, o: String) = cells.getOrElse((k, o), 0L)
        val byKindAndOutcome = kinds.map(k => k -> outcomes.map(o => o -> cell(k, o)))
        val thresholdOrder = thresholds.toVector.sortWith {
          case ((None, _), (Some(_), _))    => true
          case ((Some(_), _), (None, _))    => false
          case ((Some(a), _), (Some(b), _)) => UnsignedUtf8.compare(a, b) < 0
          case _                            => false
        }
        Right(
          (
            out.result(),
            DecisionTally(
              cells.values.sum,
              outcomes.map(o => o -> kinds.map(k => cell(k, o)).sum),
              kinds.map(k => k -> outcomes.map(o => cell(k, o)).sum),
              byKindAndOutcome,
              thresholdOrder
            )
          )
        )
    }
  }

  /** The members of `decision-export-completion-v1`, in the writer's order. */
  val ManifestMembers: Vector[String] = Vector(
    "schemaVersion",
    "producer",
    "layout",
    "decisionPolicyVersion",
    "evidenceClass",
    "sourceRun",
    "thresholdSetVersions",
    "files",
    "records",
    "recordsByOutcome",
    "recordsByKind",
    "recordsByKindAndOutcome",
    "baseCommit"
  )

  /** The manifest bytes: a deterministic function of the source, the files and the tally, with no
    * time, host or export-root path, ended by one LF.
    */
  private[hadoop] def render(
      source: ExportSource,
      files: Vector[ExportedFile],
      t: DecisionTally
  ): Array[Byte] = {
    def counts(xs: Vector[(String, Long)]): WireValue =
      Enc.obj(xs.map { case (k, v) => k -> Enc.long(v) }*)
    val text = WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(ManifestSchema),
        "producer" -> Enc.str(Producer),
        "layout" -> Enc.str(layoutOf(source.decisionPolicyVersion, source.runId)),
        "decisionPolicyVersion" -> Enc.str(source.decisionPolicyVersion),
        "evidenceClass" -> Enc.str(source.evidenceClass),
        "sourceRun" -> Enc.obj(
          "runId" -> Enc.str(source.runId),
          "snapshot" -> Enc.str(source.snapshot),
          "runDir" -> Enc.str(source.runDir),
          "completion" -> Enc.str(DecisionRunGate.CompletionName),
          "completionSha256" -> Enc.str(source.completionSha256),
          "producer" -> Enc.str(DecisionJobNames.Decision)
        ),
        "thresholdSetVersions" -> Enc.array(t.thresholdSetVersions) { case (v, n) =>
          Enc.obj(
            "thresholdSetVersion" -> Enc.optional(v)(Enc.str),
            "records" -> Enc.long(n)
          )
        },
        "files" -> Enc.array(files)(f =>
          Enc.obj(
            "path" -> Enc.str(f.path),
            "sourcePath" -> Enc.str(f.sourcePath),
            "bytes" -> Enc.long(f.bytes),
            "sha256" -> Enc.str(f.sha256),
            "records" -> Enc.long(f.records)
          )
        ),
        "records" -> Enc.long(t.records),
        "recordsByOutcome" -> counts(t.byOutcome),
        "recordsByKind" -> counts(t.byKind),
        "recordsByKindAndOutcome" -> Enc.obj(t.byKindAndOutcome.map { case (k, xs) =>
          k -> counts(xs)
        }*),
        "baseCommit" -> Enc.str(source.baseCommit)
      )
    ) + "\n"
    text.getBytes(StandardCharsets.UTF_8)
  }

  /** Anything at `path`: a file, a directory, or a link, a dangling one included. */
  private def occupied(path: Path): Boolean =
    Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path)

  /** Steps 8 to 13: target check, staging, copies, read-back, second gate pass, rename, verify. */
  private def publish(
      params: DecisionExportParams,
      encoding: String,
      p: Prepared,
      seams: DecisionExportSeams
  ): DecisionExportResult = {
    val policy = p.source.decisionPolicyVersion
    val policyPath = policyDir(params.exportRoot, policy)
    val target = exportDirOf(params.exportRoot, policy, params.decisionRunId)
    val staging = stagingDirOf(params.exportRoot, policy, params.decisionRunId)
    firstLink(policyPath) match {
      case Some(link) =>
        refused(
          Refusal.UnsafeRunPath,
          policyPath.toString + " traverses the symbolic link " + link
        )
      case None if occupied(target) =>
        refused(
          Refusal.TargetExists,
          target.toString + " already exists; an export never overwrites"
        )
      case None if occupied(staging) =>
        refused(Refusal.StagingOccupied, staging.toString + " already exists")
      case None =>
        createStaging(policyPath, staging, p) match {
          case Left(r)   => r
          case Right(()) =>
            val written = scala.collection.mutable.ArrayBuffer.empty[Path]
            def cleanUp(): Unit = {
              written.reverseIterator.foreach(f =>
                try Files.deleteIfExists(f)
                catch { case NonFatal(_) => () }
              )
              try Files.deleteIfExists(staging)
              catch { case NonFatal(_) => () }
            }
            val result: Either[DecisionExportResult, Unit] =
              try
                stage(staging, p, written, seams.afterWrite) match {
                  case Left((reason, detail)) => Left(failed(reason, detail, None, p))
                  case Right(())              =>
                    seams.afterStaged(staging)
                    recheck(params, encoding, p) match {
                      case Some(detail) => Left(failed(Failure.SourceChanged, detail, None, p))
                      case None         => rename(staging, target, p, seams.beforeRename)
                    }
                }
              catch {
                case NonFatal(e) =>
                  Left(
                    failed(Failure.WriteFailed, "staging stopped on " + e.getClass.getName, None, p)
                  )
              }
            result match {
              case Left(r) =>
                cleanUp()
                r
              case Right(()) =>
                try {
                  seams.afterRename(target)
                  verifyPublished(params, target, p)
                } catch {
                  case NonFatal(e) =>
                    failed(Failure.VerifyFailed, e.getClass.getSimpleName, Some(target), p)
                }
            }
        }
    }
  }

  /** Step 9: `policy=<p>` and its parents (any failure FAILED `EXPORT_DIRECTORY_CREATE_FAILED`, a
    * non-directory in the way included), then the staging directory fail-if-exists (REFUSED
    * `EXPORT_STAGING_OCCUPIED` when it exists, otherwise FAILED as above).
    */
  private def createStaging(
      policyPath: Path,
      staging: Path,
      p: Prepared
  ): Either[DecisionExportResult, Unit] =
    try {
      Files.createDirectories(policyPath)
      try {
        Files.createDirectory(staging)
        Right(())
      } catch {
        case _: FileAlreadyExistsException =>
          Left(refused(Refusal.StagingOccupied, staging.toString + " already exists"))
        case NonFatal(e) =>
          Left(failed(Failure.DirectoryCreateFailed, e.getClass.getSimpleName, None, p))
      }
    } catch {
      case NonFatal(e) =>
        Left(
          failed(
            Failure.DirectoryCreateFailed,
            policyPath.toString + ": " + e.getClass.getSimpleName,
            None,
            p
          )
        )
    }

  /** Writes each copy (CREATE_NEW) from the gate's verified bytes, reads it back and hashes it,
    * then writes the manifest the same way. `written` collects every path created, for clean-up.
    */
  private def stage(
      staging: Path,
      p: Prepared,
      written: scala.collection.mutable.ArrayBuffer[Path],
      afterWrite: Path => Unit
  ): Either[(String, String), Unit] = {
    def put(name: String, bytes: Array[Byte], sha: String): Either[(String, String), Unit] =
      try {
        val path = staging.resolve(name)
        Files.write(path, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        written += path
        afterWrite(path)
        val back = DecisionRunGate.sha256Of(Files.readAllBytes(path))
        if (back == sha) Right(())
        else Left(Failure.CopyMismatch -> (name + " reads back as " + back + ", not " + sha))
      } catch {
        case NonFatal(e) => Left(Failure.WriteFailed -> (name + ": " + e.getClass.getSimpleName))
      }
    val copies = p.files.zip(p.contents).iterator.map { case (f, c) => put(f.path, c, f.sha256) }
    copies.collectFirst { case Left(e) => e } match {
      case Some(e) => Left(e)
      case None    =>
        put(ManifestName, p.manifest, DecisionRunGate.sha256Of(p.manifest))
    }
  }

  /** The second gate pass: None when it gives the same Dc bytes, binds, and lists the same files
    * with the same SHA-256 values; otherwise the reason.
    */
  private def recheck(
      params: DecisionExportParams,
      encoding: String,
      p: Prepared
  ): Option[String] =
    DecisionRunGate.openDecisionRunWith(
      params.decisionRunDir,
      DecisionRunGate.ByteBound,
      encoding
    ) match {
      case again: DecisionRunRead.Present
          if again.completionSha256 == p.source.completionSha256 &&
            DecisionRunGate.binds(again, params.decisionRunId, params.decisionSnapshot) &&
            again.files.collect { case f: DecisionListedRead.Present => f.sha256 } ==
            p.files.map(_.sha256) =>
        None
      case other => Some("the second gate pass gave " + other)
    }

  /** Step 12, the commit point: one rename of the staging directory to the target, which must not
    * exist. When the move fails, the target is looked at again (review 785 F1): anything there (it
    * appeared during the rename; Java 17 reports `rename(2)`'s ENOTEMPTY and ENOTDIR only as a
    * plain `FileSystemException`) is REFUSED `EXPORT_TARGET_EXISTS`; otherwise the failure is
    * FAILED `EXPORT_PUBLISH_FAILED`. The caller removes the staging directory in both cases.
    */
  private def rename(
      staging: Path,
      target: Path,
      p: Prepared,
      beforeRename: Path => Unit
  ): Either[DecisionExportResult, Unit] =
    if (occupied(target))
      Left(refused(Refusal.TargetExists, target.toString + " appeared before the rename"))
    else {
      beforeRename(target)
      try {
        Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE)
        Right(())
      } catch {
        case NonFatal(e) if occupied(target) =>
          Left(
            refused(
              Refusal.TargetExists,
              target.toString + " appeared during the rename (" + e.getClass.getSimpleName + ")"
            )
          )
        case NonFatal(e) =>
          Left(failed(Failure.PublishFailed, e.getClass.getSimpleName, None, p))
      }
    }

  private def verifyPublished(
      params: DecisionExportParams,
      target: Path,
      p: Prepared
  ): DecisionExportResult =
    openExport(target, params.decisionRunId, p.source.decisionPolicyVersion) match {
      case Right(opened)
          if opened.manifestSha256 == DecisionRunGate.sha256Of(p.manifest) &&
            opened.files == p.files =>
        DecisionExportResult(
          RunOutcome.Succeeded,
          "",
          None,
          None,
          Some(target),
          Some(opened.manifestSha256),
          Some(p.source),
          p.files,
          Some(p.tally)
        )
      case Right(_) =>
        failed(
          Failure.VerifyFailed,
          "the published export differs from the staged one",
          Some(target),
          p
        )
      case Left(why) => failed(Failure.VerifyFailed, why, Some(target), p)
    }

  private def regularBytes(path: Path): Either[String, Array[Byte]] =
    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
      Left(path.getFileName.toString + " is not a regular file")
    else if (Files.size(path) > DecisionRunGate.ByteBound)
      Left(path.getFileName.toString + " is larger than " + DecisionRunGate.ByteBound + " bytes")
    else Right(Files.readAllBytes(path))

  private def member(f: Map[String, WireValue], n: String): Option[String] =
    f.get(n).collect { case WireValue.WString(v) => v }

  /** Opens a published export (JOBS.md, "The README layout export", Reader). Left with the first
    * failure, in this order: (1) `exportDir` is a directory, not a link, named `run_id=<runId>`
    * below `match-decisions/policy=<policy>`; (2) the manifest is a regular file within GB, strict
    * UTF-8 and strict JSON with exactly `ManifestMembers` in order, and names this schema,
    * producer, policy and RunId; (3) the directory holds exactly the manifest and the listed files,
    * each a regular file; (4) the files' lines pass `tally`; (5) the manifest's bytes equal the
    * writer's rendering of what (2) to (4) read, so every count, size and SHA-256 it records is the
    * content's. It does not re-open the decision run.
    */
  def openExport(exportDir: Path, runId: RunId, policy: String): Either[String, OpenedExport] =
    try {
      val parent = Option(exportDir.getParent)
      for {
        _ <- Either.cond(
          Files.isDirectory(exportDir, LinkOption.NOFOLLOW_LINKS) &&
            exportDir.getFileName.toString == "run_id=" + runId.value &&
            parent.exists(_.getFileName.toString == "policy=" + policy) &&
            parent.flatMap(q => Option(q.getParent)).exists(_.getFileName.toString == LayoutRoot),
          (),
          exportDir.toString + " is not a directory " + layoutOf(policy, runId.value)
        )
        bytes <- regularBytes(exportDir.resolve(ManifestName))
        tree <- StrictUtf8
          .decode(bytes)
          .toOption
          .flatMap(t => WireJson.parse(t).toOption)
          .toRight("the manifest is not strict JSON")
        f <- (tree match {
          case WireValue.WObject(fields) if fields.map(_._1) == ManifestMembers =>
            Some(fields.toMap)
          case _ => None
        }).toRight("the manifest's members are not exactly " + ManifestMembers.mkString(", "))
        _ <- Either.cond(member(f, "schemaVersion").contains(ManifestSchema), (), "another schema")
        _ <- Either.cond(member(f, "producer").contains(Producer), (), "another producer")
        _ <- Either.cond(
          member(f, "decisionPolicyVersion").contains(policy),
          (),
          "another decisionPolicyVersion"
        )
        s <- (f("sourceRun") match {
          case WireValue.WObject(fields) => Some(fields.toMap)
          case _                         => None
        }).toRight("sourceRun is not an object")
        _ <- Either.cond(
          member(s, "runId").contains(runId.value),
          (),
          "sourceRun names another run"
        )
        source <- (for {
          snapshot <- member(s, "snapshot")
          runDir <- member(s, "runDir")
          sha <- member(s, "completionSha256")
          evidence <- member(f, "evidenceClass")
          base <- member(f, "baseCommit")
        } yield ExportSource(runId.value, snapshot, runDir, sha, evidence, policy, base))
          .toRight("the manifest's source members are not strings")
        listed <- StrictJson
          .array(f("files"))(v =>
            v match {
              case WireValue.WObject(fields) =>
                val m = fields.toMap
                for { a <- member(m, "path"); b <- member(m, "sourcePath") } yield (a, b)
              case _ => None
            }
          )
          .toRight("files is not an array of path and sourcePath objects")
        _ <- {
          val stream = Files.list(exportDir)
          val names =
            try
              scala.jdk.CollectionConverters
                .IteratorHasAsScala(stream.iterator())
                .asScala
                .map(_.getFileName.toString)
                .toSet
            finally stream.close()
          val expected = listed.map(_._1).toSet + ManifestName
          Either.cond(
            names == expected && expected.size == listed.size + 1,
            (),
            "the directory holds " + names.toVector.sorted.mkString(", ") + ", not exactly " +
              expected.toVector.sorted.mkString(", ")
          )
        }
        contents <- listed.foldLeft[Either[String, Vector[(String, String, Array[Byte])]]](
          Right(Vector.empty)
        ) { case (acc, (name, sourcePath)) =>
          acc.flatMap(xs =>
            regularBytes(exportDir.resolve(name)).map(b => xs :+ (name, sourcePath, b))
          )
        }
        counted <- tally(contents, runId.value, policy).left.map { case (c, d) => c + ": " + d }
        (files, t) = counted
        _ <- Either.cond(
          java.util.Arrays.equals(render(source, files, t), bytes),
          (),
          "the manifest does not record the directory's content"
        )
      } yield OpenedExport(exportDir, DecisionRunGate.sha256Of(bytes), source, files, t)
    } catch { case NonFatal(e) => Left("a read failed: " + e.getClass.getSimpleName) }
}
