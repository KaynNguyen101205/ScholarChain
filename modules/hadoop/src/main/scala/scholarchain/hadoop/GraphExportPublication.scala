package scholarchain.hadoop

import java.io.IOException

import org.apache.hadoop.fs.{FileSystem, Path}

import scholarchain.domain.{ExportTable, GraphExportManifest, RunId, WireJson, WireValue}

// Publication of a J09 graph-export run (Phase 4J). J09 is a standalone run with its own driver,
// GraphExportPipeline, that reads exactly one committed DBLP pipeline run (J01, J07, J08). Its commit
// point is the single atomic rename of `_graph-export-manifest.json.tmp` to
// `graph-export-manifest.json` in the export root. The gates are PublicationGate.openDblpRunForExport
// (the J09-only upstream opener) and PublicationGate.openGraphExport (the public J09 gate).
//
// Authority: docs/agent-runs/phase-04/phase-4j/12 sections 1, 2, 5 and 6, as amended by 14, 16, 17
// section 2 and 19 (corrected by 20). The contract `graph-export-manifest-v1` is the 4J-B core
// contract in modules/core; nothing here redefines it.

/** The J09 job name, which is also its directory and its producer, and the export policy label. */
object GraphExportJobNames {
  val Export = "GraphCandidateExportJob"

  /** `content.exportPolicyVersion` of every manifest this build writes. Owned by hadoop-engineer.
    */
  val PolicyVersion = "graph-export-v1"
}

/** The upstream evidence classes J09 accepts (D-J2; 12 section 2.3). An explicit list of three,
  * never derived from `EvidenceClass.values`, read only by `PublicationGate.openDblpRunForExport`.
  * Every other evidence-class set (`UpstreamRoles.evidenceClasses`,
  * `UpstreamRoles.identifierEvidenceClasses`, `RunOutcomeReader.dblp`, `CandidateUpstreams`) is
  * unchanged, and `GraphExportEvidencePinSpec` pins them.
  */
object GraphExportUpstream {
  val EvidenceClasses: Set[String] = Set(
    EvidenceClass.RealReserialized.wire,
    EvidenceClass.Synthetic.wire,
    EvidenceClass.RealRawExtract.wire
  )
}

/** The listed-export-bytes bound (19 S-5, 20 E1). Hadoop-local, not a core constant. */
object GraphExportLimits {

  /** 64 x 1024 x 1024. The gate refuses a manifest whose listed `files[].bytes` sum above it, and
    * J09 refuses a `maxExportBytes` above it.
    */
  val MaxListedExportBytes: Long = 64L * 1024L * 1024L

  /** The exact sum of listed file sizes, with `Math.addExact`. None on overflow of a Long: the
    * `ArithmeticException` path, which both J09 and the gate treat as above the bound.
    */
  def listedBytes(values: Iterable[Long]): Option[Long] = {
    var total = 0L
    var ok = true
    val it = values.iterator
    while (ok && it.hasNext) {
      val next = it.next()
      try total = Math.addExact(total, next)
      catch { case _: ArithmeticException => ok = false }
    }
    if (ok) Some(total) else None
  }

  /** True when the listed sizes stay within `limit`: exactly `limit` is accepted, an overflow is
    * not.
    */
  def withinLimit(values: Iterable[Long], limit: Long): Boolean =
    listedBytes(values).exists(_ <= limit)
}

/** The physical layout of a J09 run. The export root is `<runDir>/GraphCandidateExportJob/output/`.
  */
object GraphExportLayout {
  val ManifestFile: String = GraphExportManifest.FileName
  val StagedManifestFile: String = "_" + ManifestFile + ".tmp"
  val RevokedManifestFile: String = "_" + ManifestFile + ".revoked"

  def exportRoot(runDir: Path): Path =
    PublicationLayout.outputOf(runDir, GraphExportJobNames.Export)

  /** The directory of one table under the export root, which is also its named output. */
  def tableOutput(table: ExportTable): NamedOutput = NamedOutput(table.wire)

  /** `<table>/year=<label>/part`, the MultipleOutputs base of one table partition. */
  def partBase(table: ExportTable, label: String): String =
    table.wire + "/year=" + label + "/part"
}

/** One `jobs[]` member of a DBLP `run-outcome-v1`. */
final case class DblpJobOutcome(
    job: String,
    finalState: String,
    counters: Map[String, Map[String, Long]]
) {

  /** A counter, 0 when absent (14 B-3: Hadoop registers a counter only when it fires). */
  def counter(name: CounterName): Long =
    counters.get(name.group).flatMap(_.get(name.name)).getOrElse(0L)
}

/** What J09 reads from the DBLP `run-outcome.json` beyond the outcome rule: the per-job counters
  * and the optional top-level `teams` and `pairBudget`. A top-level value that is null or not a
  * count is None, never 0 (16 C-4).
  */
final case class DblpOutcomeFacts(
    jobs: Vector[DblpJobOutcome],
    teams: Option[Long],
    pairBudget: Option[Long]
) {

  /** The counter of one job, 0 when the counter is absent. A job that is not listed is refused by
    * the opener before any counter is read.
    */
  def counter(job: String, name: CounterName): Long =
    jobs.find(_.job == job).map(_.counter(name)).getOrElse(0L)
}

object DblpOutcomeFacts {

  private val JobFields = Set("job", "jobId", "finalState", "counters")

  private def counts(value: WireValue): Option[Map[String, Long]] =
    value match {
      case WireValue.WObject(fields) =>
        val read = fields.map { case (name, v) => StrictJson.count(v).map(name -> _) }
        if (read.forall(_.isDefined)) Some(read.flatten.toMap) else None
      case _ => None
    }

  private def groups(value: WireValue): Option[Map[String, Map[String, Long]]] =
    value match {
      case WireValue.WObject(fields) =>
        val read = fields.map { case (name, v) => counts(v).map(name -> _) }
        if (read.forall(_.isDefined)) Some(read.flatten.toMap) else None
      case _ => None
    }

  private def job(member: WireValue): Option[DblpJobOutcome] =
    for {
      fields <- StrictJson.exactly(member, JobFields)
      name <- StrictJson.string(fields("job"))
      _ <- fields("jobId") match {
        case WireValue.WString(_) => Some(())
        case _                    => None
      }
      state <- StrictJson.string(fields("finalState"))
      counters <- groups(fields("counters"))
    } yield DblpJobOutcome(name, state, counters)

  /** Reads the facts from an outcome text that already passed the outcome rule. None when `jobs` is
    * not an array of exactly-shaped members with count-valued counters.
    */
  def read(text: String): Option[DblpOutcomeFacts] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- tree match {
        case WireValue.WObject(f) => Some(f.toMap)
        case _                    => None
      }
      jobsValue <- fields.get("jobs")
      jobs <- StrictJson.array(jobsValue)(job)
    } yield DblpOutcomeFacts(
      jobs,
      fields.get("teams").flatMap(StrictJson.count),
      fields.get("pairBudget").flatMap(StrictJson.count)
    )
}

/** The strict reading of a DBLP `run-manifest.json` (`run-manifest-v1`), for J09's opener: exactly
  * the field set `DblpPipeline` writes, the schema version, and string `runId`, `snapshot`,
  * `evidenceClass` and `policyVersion`.
  *
  * Acceptance is by this exact 28-field set, whatever the policy label. Every tracked
  * `run-manifest-v1` of a DBLP run, `dblp-slice-v1` (from 4B2 on) and `dblp-slice-v2` alike, has
  * exactly this set, and `GraphExportRefusalSpec` reads two `dblp-slice-v1` ones by explicit path.
  * A manifest of any era with another field set, one field more or less, is refused
  * (`RUN_MANIFEST_MISMATCH`); there is no per-era field set and no tolerance.
  */
object DblpRunManifestReader {
  val SchemaVersion = "run-manifest-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "inputPath",
    "inputSha256",
    "inputBytes",
    "offsetBasis",
    "encoding",
    "declaredEncoding",
    "bomPresent",
    "rootElement",
    "doctypeName",
    "doctypePublicId",
    "doctypeSystemId",
    "entityTableDigest",
    "entityCount",
    "ignoredDeclarations",
    "declarationsPath",
    "framedRecords",
    "oversizeRecords",
    "splits",
    "parameters",
    "normalizationVersion",
    "policyVersion",
    "baseCommit",
    "treeStatement",
    "startedAt"
  )

  /** The manifest's `evidenceClass` and `policyVersion`, or None unless it is a strict
    * `run-manifest-v1` record naming this run and snapshot.
    */
  def read(text: String, runId: RunId, snapshot: String): Option[(String, String)] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      id <- StrictJson.string(fields("runId")) if id == runId.value
      label <- StrictJson.string(fields("snapshot")) if label == snapshot
      evidence <- StrictJson.string(fields("evidenceClass"))
      policy <- StrictJson.string(fields("policyVersion"))
    } yield (evidence, policy)
}

/** What `PublicationGate.openDblpRunForExport` accepted: the J01 evidence of the unchanged
  * `openDblpExtractEvidenceAccepting`, the J07 and J08 outputs re-verified against the same run
  * completion, the completion itself, the outcome facts, and the hash of `run-manifest.json` with
  * its policy label.
  */
final case class GraphExportUpstreamEvidence(
    extract: UpstreamEvidence,
    teams: PublishedOutput,
    pairs: PublishedOutput,
    completion: RunCompletion,
    outcome: DblpOutcomeFacts,
    runManifestSha256: String,
    policyVersion: String
) {
  def evidenceClass: String = extract.evidenceClass
  def runCompletionSha256: String = extract.runCompletionSha256
  def runOutcomeSha256: String = extract.runOutcomeSha256

  /** Every hash that binds the upstream, in a fixed order: U2 and U3 compare it with U1's. */
  def binding: Vector[String] = Vector(
    extract.runCompletionSha256,
    extract.output.completionSha256,
    teams.completionSha256,
    pairs.completionSha256,
    extract.runOutcomeSha256,
    runManifestSha256
  )
}

/** `graph-export-run-outcome-v1`, Hadoop-local. Written only after the J09 run directory exists (a
  * refusal never writes one, 14 B-6). `openGraphExport` reads it strictly at G4.
  */
object GraphExportRunOutcomeCodec {
  val SchemaVersion = "graph-export-run-outcome-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "failureReason",
    "innerReason",
    "boundKind",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "exportBytes",
    "maxExportBytes",
    "exportPublished",
    "exportRunCompletion",
    "stagedExportManifest",
    "exportManifestSha256",
    "manifestWritten",
    "upstream",
    "jobs",
    "startedAt",
    "endedAt"
  )

  private def str(fields: Map[String, WireValue], name: String): Option[String] =
    fields.get(name).collect { case WireValue.WString(v) => v }

  /** The committed reading (19 S-1 G4): a strict record for this run and snapshot with `outcome =
    * SUCCEEDED`, `exitCode = 0` and `exportRunCompletion = COMMITTED`. Right is its
    * `exportManifestSha256`; Left says which rule failed.
    */
  def readCommitted(text: String, runId: RunId, snapshot: String): Either[String, String] =
    WireJson.parse(text).toOption.flatMap(StrictJson.exactly(_, Fields)) match {
      case None    => Left("not a strict " + SchemaVersion + " record")
      case Some(f) =>
        if (!str(f, "schemaVersion").contains(SchemaVersion)) Left("its schema version differs")
        else if (!str(f, "runId").contains(runId.value)) Left("it names another run")
        else if (!str(f, "snapshot").contains(snapshot)) Left("it names another snapshot")
        else if (!str(f, "outcome").contains(RunOutcome.Succeeded.wire))
          Left("its outcome is not SUCCEEDED")
        else if (!f.get("exitCode").contains(WireValue.WNumber("0")))
          Left("its exit code is not 0")
        else if (!str(f, "exportRunCompletion").contains(DblpPipeline.CommittedState))
          Left("its exportRunCompletion is not COMMITTED")
        else
          f.get("exportManifestSha256").flatMap(StrictJson.textHash) match {
            case Some(sha) => Right(sha)
            case None      => Left("its exportManifestSha256 is not a sha256 hash")
          }
    }
}

/** Stage, commit and withdrawal of an export manifest. Nothing here deletes or overwrites. */
object GraphExportPublicationWriter {

  def staged(runDir: Path): Path =
    new Path(GraphExportLayout.exportRoot(runDir), GraphExportLayout.StagedManifestFile)

  def committed(runDir: Path): Path =
    new Path(GraphExportLayout.exportRoot(runDir), GraphExportLayout.ManifestFile)

  def revoked(runDir: Path): Path =
    new Path(GraphExportLayout.exportRoot(runDir), GraphExportLayout.RevokedManifestFile)

  /** Writes the manifest bytes under the staged name, which no gate reads. Refuses to replace one.
    */
  def stage(fs: FileSystem, runDir: Path, bytes: Array[Byte]): Path = {
    val raw = PublicationIo.raw(fs)
    val target = staged(runDir)
    val stream = raw.create(target, false)
    try stream.write(bytes)
    finally stream.close()
    target
  }

  /** The commit point: the rename of the staged manifest to its final name. It refuses when the
    * final name exists. The existence check and the rename are two steps, as in every protocol.
    */
  def commit(fs: FileSystem, runDir: Path): Unit = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    if (raw.exists(target)) throw new IOException("refusing to replace " + target)
    if (!raw.rename(staged(runDir), target)) throw new IOException("could not commit " + target)
  }

  /** Withdraws a commit by renaming the manifest aside, keeping its bytes. An existing revoked name
    * is never replaced.
    */
  def revoke(fs: FileSystem, runDir: Path): Option[Path] = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    val aside = revoked(runDir)
    if (raw.exists(target) && !raw.exists(aside) && raw.rename(target, aside)) Some(aside)
    else None
  }
}

/** A J09 export that passed `openGraphExport`: its export root, the decoded manifest, and the
  * SHA-256 of the exact manifest bytes the gate read.
  */
final class GraphExportPublished private[hadoop] (
    val exportRoot: Path,
    val manifest: GraphExportManifest,
    val manifestSha256: String
) {

  /** The listed files of one table, in manifest order. */
  def paths(table: ExportTable): Vector[Path] =
    manifest.run.files.filter(_.table == table).map(f => new Path(exportRoot, f.path))
}
