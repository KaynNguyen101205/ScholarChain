package scholarchain.hadoop

import java.io.{BufferedReader, FileNotFoundException, IOException, InputStreamReader}
import java.nio.charset.{CharsetDecoder, CodingErrorAction, StandardCharsets}
import java.security.MessageDigest

import org.apache.hadoop.fs.{FileSystem, LocalFileSystem, Path}

import scholarchain.domain.{Enc, IdHash, RunId, StrictUtf8, WireJson, WireValue}
import scholarchain.domain.SourceType
import scholarchain.domain.{GraphExportCanonical, GraphExportFile, GraphExportManifest}

// Publication semantics, design section 7. A failed run may leave temporary or partial physical
// files. Nothing here deletes them, and nothing claims they are absent. A reader decides what to
// trust by asking PublicationGate, which is the only way to read a predecessor's output.

/** Why a job's output is not published. */
enum PublicationRefusal(val wire: String) {
  case MissingSuccess extends PublicationRefusal("MISSING_SUCCESS")
  case MissingManifest extends PublicationRefusal("MISSING_MANIFEST")
  case MalformedManifest extends PublicationRefusal("MALFORMED_MANIFEST")
  case WrongJob extends PublicationRefusal("WRONG_JOB")
  case WrongRunId extends PublicationRefusal("WRONG_RUN_ID")
  case WrongSnapshot extends PublicationRefusal("WRONG_SNAPSHOT")
  case MissingFile extends PublicationRefusal("MISSING_FILE")
  case WrongSize extends PublicationRefusal("WRONG_SIZE")
  case WrongHash extends PublicationRefusal("WRONG_HASH")
  case UnlistedFile extends PublicationRefusal("UNLISTED_FILE")
  case MissingRunCompletion extends PublicationRefusal("MISSING_RUN_COMPLETION")
  case MalformedRunCompletion extends PublicationRefusal("MALFORMED_RUN_COMPLETION")
  case CompletionMismatch extends PublicationRefusal("COMPLETION_MISMATCH")
  case ReadFailed extends PublicationRefusal("READ_FAILED")

  /** J08 output asked for at a path that is not `<runDir>/CoauthorPairExpansionJob/output`, so no
    * run completion can be found for it.
    */
  case NotInRunLayout extends PublicationRefusal("NOT_IN_RUN_LAYOUT")

  /** A source run asked for, or recorded, with a source other than the one requested, or with a
    * source this slice does not read (Phase 4C: OPENALEX only).
    */
  case WrongSource extends PublicationRefusal("WRONG_SOURCE")

  /** J02 output asked for through `open`. A source run is read only through `openSource`. */
  case SourceGateRequired extends PublicationRefusal("SOURCE_GATE_REQUIRED")

  /** J03 or J04 output asked for through `open`. An identifier run is read only through
    * `openIdentifier`.
    */
  case IdentifierGateRequired extends PublicationRefusal("IDENTIFIER_GATE_REQUIRED")

  /** Output of a candidate-run job (J05i, J05s, J05-L0 to L2, J06a, J06b) asked for through `open`.
    * A candidate run is read only through `CandidateGate.openCandidate`.
    */
  case CandidateGateRequired extends PublicationRefusal("CANDIDATE_GATE_REQUIRED")

  /** An upstream an identifier run names is refused by its own gate. */
  case UpstreamRefused extends PublicationRefusal("UPSTREAM_REFUSED")

  /** An upstream an identifier run names is accepted, but not with the texts or files recorded. */
  case UpstreamMismatch extends PublicationRefusal("UPSTREAM_MISMATCH")

  /** A run's `run-outcome.json` is missing, not strict, or not SUCCEEDED with a COMMITTED
    * completion.
    */
  case OutcomeNotSucceeded extends PublicationRefusal("OUTCOME_NOT_SUCCEEDED")

  // ---- Phase 4J additions (additive only; the cases above are unchanged) -----------------------

  /** Output of J09 `GraphCandidateExportJob` asked for through `open`. A graph export is read only
    * through `openGraphExport`.
    */
  case GraphExportGateRequired extends PublicationRefusal("GRAPH_EXPORT_GATE_REQUIRED")

  /** J09's opener: `run-completion.json` or `run-outcome.json` differs, on re-read, from the text
    * the first gate step hashed, or a J07 or J08 completion is not the one the run completion names
    * (19 S-7 items 1, 2, 3 and 5).
    */
  case UpstreamChangedDuringGate extends PublicationRefusal("UPSTREAM_CHANGED_DURING_GATE")

  /** J09's opener: J07's inputs are not J01's published `works`, or J08's inputs are not J07's
    * published `teams`.
    */
  case ChainMismatch extends PublicationRefusal("CHAIN_MISMATCH")

  /** J09's opener: the upstream `run-manifest.json` is absent. */
  case MissingRunManifest extends PublicationRefusal("MISSING_RUN_MANIFEST")

  /** J09's opener: `run-manifest.json` is not a strict `run-manifest-v1` record for this run and
    * snapshot.
    */
  case RunManifestMismatch extends PublicationRefusal("RUN_MANIFEST_MISMATCH")

  /** J09's opener: the run manifest's evidence class differs from the outcome's. */
  case EvidenceClassMismatch extends PublicationRefusal("EVIDENCE_CLASS_MISMATCH")

  /** J09's opener: the run manifest's `policyVersion` is not an accepted DBLP label. */
  case UnsupportedUpstreamPolicy extends PublicationRefusal("UNSUPPORTED_UPSTREAM_POLICY")

  /** `openGraphExport` G1: no `graph-export-manifest.json` at its final name. */
  case NotPublished extends PublicationRefusal("NOT_PUBLISHED")

  /** `openGraphExport` G2: the final manifest has a staged or revoked sibling. */
  case AmbiguousCompletion extends PublicationRefusal("AMBIGUOUS_COMPLETION")

  /** `openGraphExport` G3: the manifest does not parse, decode or validate. */
  case ExportManifestMalformed extends PublicationRefusal("EXPORT_MANIFEST_MALFORMED")

  /** `openGraphExport` G4: the run outcome is absent, not strict, or not a committed success. */
  case ExportNotCommitted extends PublicationRefusal("EXPORT_NOT_COMMITTED")

  /** `openGraphExport` G5: the manifest is not the one the outcome names, or names another run or
    * snapshot.
    */
  case ExportManifestMismatch extends PublicationRefusal("EXPORT_MANIFEST_MISMATCH")

  /** `openGraphExport` G6: the listed file sizes sum above 64 MiB, or overflow. */
  case ExportLimitExceeded extends PublicationRefusal("EXPORT_LIMIT_EXCEEDED")

  /** `openGraphExport` G8: a listed file is absent, or differs in size or SHA-256. */
  case ExportFileMismatch extends PublicationRefusal("EXPORT_FILE_MISMATCH")

  /** `openGraphExport` G9: a partition's LF count differs from its listed row count. */
  case ExportCountMismatch extends PublicationRefusal("EXPORT_COUNT_MISMATCH")

  /** `openGraphExport` G10: a table's recomputed masked digest differs from the listed one. */
  case ExportDigestMismatch extends PublicationRefusal("EXPORT_DIGEST_MISMATCH")

  // ---- Phase 5A additions (additive only; the cases above are unchanged) -----------------------

  /** Output of J10 `MatchDecisionJob` asked for through `open`. A decision run is read only through
    * `DecisionRunGate.openDecisionRun`.
    */
  case DecisionGateRequired extends PublicationRefusal("DECISION_GATE_REQUIRED")

  /** Output of a J11 job (`ResolutionJobNames.All`) asked for through `open`. A resolution run is
    * read only through its own gate.
    */
  case ResolutionGateRequired extends PublicationRefusal("RESOLUTION_GATE_REQUIRED")
}

final case class PublicationRefused(reason: PublicationRefusal, detail: String)

/** One listed output file. `path` is relative to the job's output directory. */
final case class PublishedFile(path: String, bytes: Long, sha256: String)

/** One input a job read. */
final case class InputDigest(path: String, bytes: Long, sha256: String)

/** The content of a `job-completion.json`. */
final case class JobCompletion(
    job: String,
    runId: String,
    snapshot: String,
    inputs: Vector[InputDigest],
    files: Vector[PublishedFile]
)

/** Output that passed the gate. It is the only value a job may read a predecessor from. */
final class PublishedOutput private[hadoop] (
    val root: Path,
    val completion: JobCompletion,
    val completionSha256: String
) {

  /** The files of one named output, sorted, as paths for a job's input. */
  def paths(output: NamedOutput): Vector[Path] =
    completion.files
      .filter(_.path.startsWith(output.directory + "/"))
      .map(file => new Path(root, file.path))
}

/** The physical layout of one job's output and of a run's completion. */
object PublicationLayout {
  val SuccessMarker = "_SUCCESS"
  val JobCompletionFile = "job-completion.json"
  val RunCompletionFile = "run-completion.json"
  val OutputDirName = "output"
  val SignalsDirName = "signals"

  /** A job's output directory under a run directory. */
  def outputOf(runDir: Path, job: String): Path =
    new Path(new Path(runDir, job), OutputDirName)
}

private[hadoop] object PublicationIo {

  /** The raw form of a local file system. Its checksummed form fails on a changed byte with an
    * exception of its own, which would hide the reason from the gate, and it would write a `.crc`
    * beside each completion file.
    */
  def raw(fs: FileSystem): FileSystem =
    fs match {
      case local: LocalFileSystem => local.getRaw
      case other                  => other
    }

  def sha256(fs: FileSystem, path: Path): (Long, String) = {
    val digest = MessageDigest.getInstance("SHA-256")
    val stream = fs.open(path)
    try {
      val buffer = new Array[Byte](64 * 1024)
      var total = 0L
      var n = stream.read(buffer)
      while (n >= 0) {
        digest.update(buffer, 0, n)
        total += n.toLong
        n = stream.read(buffer)
      }
      (total, "sha256:" + IdHash.hex(digest.digest()))
    } finally stream.close()
  }

  def readText(fs: FileSystem, path: Path): String = {
    val stream = fs.open(path)
    try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
    finally stream.close()
  }

  // ---- strict UTF-8 (human decision D9, record phase-5a/358; JOBS.md "ID-1") -------------------
  // Used only at the 26 call sites of the 19 rows of JOBS.md's ID-1 table. `readText` and
  // `forEachLine` above and below stay for every other caller, so nothing outside that scope
  // changes. On well-formed UTF-8 a strict decoder gives the same String as `new String(bytes,
  // UTF_8)`, so every parse, every `IdHash.textHash` and every gate result on valid input is
  // unchanged; a malformed or unmappable sequence is refused, never replaced by U+FFFD.

  /** A UTF-8 decoder that reports malformed and unmappable input. A new one per stream. */
  def strictDecoder(): CharsetDecoder =
    StandardCharsets.UTF_8
      .newDecoder()
      .onMalformedInput(CodingErrorAction.REPORT)
      .onUnmappableCharacter(CodingErrorAction.REPORT)

  /** The file's text when its bytes are well-formed UTF-8, otherwise None. A failed read throws, as
    * `readText` does.
    */
  def readStrictText(fs: FileSystem, path: Path): Option[String] = {
    val stream = fs.open(path)
    val bytes =
      try stream.readAllBytes()
      finally stream.close()
    StrictUtf8.decode(bytes).toOption
  }

  /** A line reader whose decoding throws `java.nio.charset.CharacterCodingException` (an
    * `IOException`) on malformed or unmappable input. Callers catch it at the read and give the
    * read's own code, never READ_FAILED.
    */
  def strictLineReader(fs: FileSystem, path: Path): BufferedReader =
    new BufferedReader(new InputStreamReader(fs.open(path), strictDecoder()))

  /** Lines of a file, one at a time. The reader holds one line. */
  def forEachLine(fs: FileSystem, path: Path)(handle: String => Unit): Unit = {
    val reader = new BufferedReader(new InputStreamReader(fs.open(path), StandardCharsets.UTF_8))
    try {
      var line = reader.readLine()
      while (line != null) {
        handle(line)
        line = reader.readLine()
      }
    } finally reader.close()
  }

  /** Writes under a temporary name, then renames, so the final name never holds a partial file. */
  def writeAtomically(fs: FileSystem, target: Path, text: String): Unit = {
    // Checked before anything is written, so a refusal leaves no temporary file behind. It is
    // checked again before the rename.
    if (fs.exists(target)) throw new IOException("refusing to replace " + target)
    val temporary = new Path(target.getParent, "_" + target.getName + ".tmp")
    val stream = fs.create(temporary, false)
    try stream.write(text.getBytes(StandardCharsets.UTF_8))
    finally stream.close()
    if (fs.exists(target)) throw new IOException("refusing to replace " + target)
    if (!fs.rename(temporary, target)) throw new IOException("could not finalize " + target)
  }

  /** Every regular file below a directory, relative to it, sorted, without checksum sidecars. */
  def filesBelow(fs: FileSystem, root: Path): Vector[String] = {
    val prefix = root.toUri.getPath.stripSuffix("/") + "/"
    val iterator = fs.listFiles(root, true)
    val out = Vector.newBuilder[String]
    while (iterator.hasNext) {
      val name = iterator.next().getPath.toUri.getPath.stripPrefix(prefix)
      val last = name.substring(name.lastIndexOf('/') + 1)
      if (!(last.startsWith(".") && last.endsWith(".crc"))) out += name
    }
    out.result().sorted
  }
}

/** The JSON of `job-completion.json`. Its `path` values are physical facts and appear only here. */
object JobCompletionCodec {
  val SchemaVersion = "job-completion-v1"

  def render(completion: JobCompletion): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "job" -> Enc.str(completion.job),
        "runId" -> Enc.str(completion.runId),
        "snapshot" -> Enc.str(completion.snapshot),
        "inputs" -> Enc.array(completion.inputs)(input =>
          Enc.obj(
            "path" -> Enc.str(input.path),
            "bytes" -> Enc.long(input.bytes),
            "sha256" -> Enc.str(input.sha256)
          )
        ),
        "files" -> Enc.array(completion.files)(file =>
          Enc.obj(
            "path" -> Enc.str(file.path),
            "bytes" -> Enc.long(file.bytes),
            "sha256" -> Enc.str(file.sha256)
          )
        )
      )
    )

  private def digest(
      member: WireValue,
      validPath: String => Boolean
  ): Option[(String, Long, String)] =
    for {
      fields <- StrictJson.exactly(member, Set("path", "bytes", "sha256"))
      path <- StrictJson.string(fields("path")).filter(validPath)
      bytes <- StrictJson.count(fields("bytes"))
      sha <- StrictJson.textHash(fields("sha256"))
    } yield (path, bytes, sha)

  /** A listed output file's path: relative to the output directory, with no empty, `.` or `..`
    * segment, so it can only name a file inside that directory.
    */
  private def outputRelative(path: String): Boolean =
    !path.startsWith("/") && path
      .split("/", -1)
      .forall(seg => seg.nonEmpty && seg != "." && seg != "..")

  /** The strict reading. Every rule must hold, or the whole manifest is malformed:
    *   - a JSON object with exactly the fields `schemaVersion`, `job`, `runId`, `snapshot`,
    *     `inputs`, `files`, and `schemaVersion` equal to `job-completion-v1`;
    *   - `job`, `runId` and `snapshot` non-empty strings;
    *   - `inputs` and `files` arrays, either of which may be empty;
    *   - every member of either an object with exactly `path`, `bytes`, `sha256`: `path` a
    *     non-empty string, `bytes` a non-negative integer, `sha256` of the form
    *     `sha256:<64 lowercase hex>`;
    *   - a `files` path relative to the output directory, with no `.` or `..` segment, and no path
    *     listed twice.
    * No member is ever skipped: one invalid member refuses the manifest.
    */
  def parse(text: String): Option[JobCompletion] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(
        tree,
        Set("schemaVersion", "job", "runId", "snapshot", "inputs", "files")
      )
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      job <- StrictJson.string(fields("job"))
      runId <- StrictJson.string(fields("runId"))
      snapshot <- StrictJson.string(fields("snapshot"))
      inputs <- StrictJson.array(fields("inputs"))(digest(_, _ => true))
      files <- StrictJson.array(fields("files"))(digest(_, outputRelative))
      if files.map(_._1).distinct.size == files.size
    } yield JobCompletion(
      job,
      runId,
      snapshot,
      inputs.map { case (path, bytes, sha) => InputDigest(path, bytes, sha) },
      files.map { case (path, bytes, sha) => PublishedFile(path, bytes, sha) }
    )
}

/** Structural reading of completion manifests. Each function returns None for any value that is not
  * exactly what it reads, and nothing here filters, skips or defaults a value.
  */
private[hadoop] object StrictJson {

  /** An object with exactly these field names. Duplicate keys never reach here: the parser refuses
    * them.
    */
  def exactly(value: WireValue, names: Set[String]): Option[Map[String, WireValue]] =
    value match {
      case WireValue.WObject(fields)
          if fields.map(_._1).toSet == names && fields.size == names.size =>
        Some(fields.toMap)
      case _ => None
    }

  def string(value: WireValue): Option[String] =
    value match {
      case WireValue.WString(text) if text.nonEmpty => Some(text)
      case _                                        => None
    }

  /** A non-negative integer written as digits only, within a Long. */
  def count(value: WireValue): Option[Long] =
    value match {
      case WireValue.WNumber(text)
          if text.nonEmpty && text.length <= 19 && text.forall(c => c >= '0' && c <= '9') =>
        val number = BigInt(text)
        if (number.isValidLong) Some(number.toLong) else None
      case _ => None
    }

  def textHash(value: WireValue): Option[String] =
    string(value).filter(scholarchain.domain.Text.isTextHash)

  /** Every member read by `member`, or None if any one of them fails. An empty array is valid. */
  def array[A](value: WireValue)(member: WireValue => Option[A]): Option[Vector[A]] =
    value match {
      case WireValue.WArray(items) =>
        val read = items.map(member)
        if (read.forall(_.isDefined)) Some(read.flatten) else None
      case _ => None
    }
}

/** The content of a `run-completion.json`. */
final case class RunCompletion(
    runId: String,
    snapshot: String,
    jobs: Vector[(String, String)],
    pairBudget: Long,
    emittedPairs: Long
)

object RunCompletionCodec {
  val SchemaVersion = "run-completion-v1"

  def render(completion: RunCompletion): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "runId" -> Enc.str(completion.runId),
        "snapshot" -> Enc.str(completion.snapshot),
        "jobs" -> Enc.array(completion.jobs) { case (job, sha) =>
          Enc.obj("job" -> Enc.str(job), "completionSha256" -> Enc.str(sha))
        },
        "pairBudget" -> Enc.long(completion.pairBudget),
        "emittedPairs" -> Enc.long(completion.emittedPairs)
      )
    )

  private def job(member: WireValue): Option[(String, String)] =
    for {
      fields <- StrictJson.exactly(member, Set("job", "completionSha256"))
      name <- StrictJson.string(fields("job"))
      sha <- StrictJson.textHash(fields("completionSha256"))
    } yield (name, sha)

  /** The strict reading:
    *   - a JSON object with exactly `schemaVersion`, `runId`, `snapshot`, `jobs`, `pairBudget`,
    *     `emittedPairs`, and `schemaVersion` equal to `run-completion-v1`;
    *   - `runId` and `snapshot` non-empty strings; `pairBudget` and `emittedPairs` non-negative
    *     integers;
    *   - `jobs` an array whose every member is an object with exactly `job`, a non-empty string,
    *     and `completionSha256`, of the form `sha256:<64 lowercase hex>`, with no job named twice.
    *     An empty `jobs` array is structurally valid, and the gate then refuses it for naming no
    *     completion.
    */
  def parse(text: String): Option[RunCompletion] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(
        tree,
        Set("schemaVersion", "runId", "snapshot", "jobs", "pairBudget", "emittedPairs")
      )
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      runId <- StrictJson.string(fields("runId"))
      snapshot <- StrictJson.string(fields("snapshot"))
      jobs <- StrictJson.array(fields("jobs"))(job)
      if jobs.map(_._1).distinct.size == jobs.size
      budget <- StrictJson.count(fields("pairBudget"))
      emitted <- StrictJson.count(fields("emittedPairs"))
    } yield RunCompletion(runId, snapshot, jobs, budget, emitted)
}

object PublicationWriter {

  /** Lists every file of a succeeded job with its size and hash, then writes the manifest. Hidden
    * and marker files are not listed. An unexpected file is listed, so nothing goes unnoticed.
    */
  def writeJobCompletion(
      fs: FileSystem,
      output: Path,
      job: String,
      runId: RunId,
      snapshot: String,
      inputs: Vector[InputDigest]
  ): JobCompletion = {
    val rawFs = PublicationIo.raw(fs)
    val files = PublicationIo
      .filesBelow(rawFs, output)
      .filterNot(_ == PublicationLayout.SuccessMarker)
      .map { name =>
        val (bytes, sha) = PublicationIo.sha256(rawFs, new Path(output, name))
        PublishedFile(name, bytes, sha)
      }
    val completion = JobCompletion(job, runId.value, snapshot, inputs, files)
    PublicationIo.writeAtomically(
      rawFs,
      new Path(output, PublicationLayout.JobCompletionFile),
      JobCompletionCodec.render(completion)
    )
    completion
  }

  /** Finalizes a run by an atomic rename from a temporary name, after J08 is verified. */
  /** The temporary name a run completion is staged under before its commit. */
  def stagedRunCompletion(runDir: Path): Path =
    new Path(runDir, "_" + PublicationLayout.RunCompletionFile + ".tmp")

  /** Writes the run completion under its temporary name. Nothing reads that name: until the commit
    * the run is not finalized, and the gate refuses its pairs. Refuses to replace a staged file.
    */
  def stageRunCompletion(fs: FileSystem, runDir: Path, completion: RunCompletion): Path = {
    val raw = PublicationIo.raw(fs)
    val staged = stagedRunCompletion(runDir)
    val stream = raw.create(staged, false)
    try stream.write(RunCompletionCodec.render(completion).getBytes(StandardCharsets.UTF_8))
    finally stream.close()
    staged
  }

  /** The publication commit point: the atomic rename of the staged run completion to its final
    * name. Before this rename no pair is accepted, and after it the gate may accept them.
    */
  def commitRunCompletion(fs: FileSystem, runDir: Path): Unit = {
    val raw = PublicationIo.raw(fs)
    val target = new Path(runDir, PublicationLayout.RunCompletionFile)
    if (raw.exists(target)) throw new IOException("refusing to replace " + target)
    if (!raw.rename(stagedRunCompletion(runDir), target))
      throw new IOException("could not commit " + target)
  }

  /** Withdraws a commit by renaming the run completion aside. The bytes are kept, and the gate,
    * which reads only the final name, refuses the run's pairs again. Returns the new name.
    */
  def revokeRunCompletion(fs: FileSystem, runDir: Path): Option[Path] = {
    val raw = PublicationIo.raw(fs)
    val target = new Path(runDir, PublicationLayout.RunCompletionFile)
    val revoked = new Path(runDir, "_" + PublicationLayout.RunCompletionFile + ".revoked")
    if (raw.exists(target) && !raw.exists(revoked) && raw.rename(target, revoked)) Some(revoked)
    else None
  }

  /** Stages and commits in one step. */
  def finalizeRun(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      jobDigests: Vector[(String, String)],
      pairBudget: Long,
      emittedPairs: Long
  ): Unit = {
    val target = new Path(runDir, PublicationLayout.RunCompletionFile)
    if (PublicationIo.raw(fs).exists(target)) throw new IOException("refusing to replace " + target)
    stageRunCompletion(
      fs,
      runDir,
      RunCompletion(runId.value, snapshot, jobDigests, pairBudget, emittedPairs)
    )
    commitRunCompletion(fs, runDir)
  }
}

/** The only way to read a predecessor's output. It refuses unless all of these hold:
  *   1. `_SUCCESS` exists.
  *   1. `job-completion.json` exists and names this job, run and snapshot.
  *   1. Every listed file exists with its size and hash, and no unlisted file exists.
  *   1. For pair output, `run-completion.json` is also finalized and names these completions.
  *
  * A failed run may hold physical pair files. Their presence means nothing here. Spark cannot use
  * this class: that gap is reported for Phase 6, and no core contract was added for it.
  */
object PublicationGate {
  val RunCompletionVersion: String = RunCompletionCodec.SchemaVersion

  private type Gate[A] = Either[PublicationRefused, A]

  private def refuse[A](reason: PublicationRefusal, detail: String): Gate[A] =
    Left(PublicationRefused(reason, detail))

  private def check(ok: Boolean, reason: PublicationRefusal, detail: => String): Gate[Unit] =
    if (ok) Right(()) else refuse(reason, detail)

  private def guarded[A](body: => Gate[A]): Gate[A] =
    try body
    catch {
      case e: FileNotFoundException =>
        refuse(PublicationRefusal.ReadFailed, "a file vanished: " + e.getClass.getSimpleName)
      case e: IOException =>
        refuse(PublicationRefusal.ReadFailed, "a read failed: " + e.getClass.getSimpleName)
    }

  /** D9 (JOBS.md "ID-1"): the file's text read strictly, or `reason` when its bytes are not
    * well-formed UTF-8 (the code that read already gives for a file that does not read strictly).
    */
  private def strictText(
      fs: FileSystem,
      path: Path,
      reason: PublicationRefusal,
      detail: => String
  ): Gate[String] =
    PublicationIo
      .readStrictText(fs, path)
      .toRight(PublicationRefused(reason, detail + ": " + path.getName + " is not strict UTF-8"))

  /** D9: `IdHash.textHash` of the file's strictly decoded text; None when it is not well-formed
    * UTF-8, so a digest check fails on it instead of hashing replaced text.
    */
  private def strictTextHash(fs: FileSystem, path: Path): Option[String] =
    PublicationIo.readStrictText(fs, path).map(IdHash.textHash)

  private def checkFile(fs: FileSystem, root: Path, file: PublishedFile): Gate[Unit] = {
    val path = new Path(root, file.path)
    if (!fs.exists(path)) refuse(PublicationRefusal.MissingFile, file.path)
    else {
      val size = fs.getFileStatus(path).getLen
      if (size != file.bytes)
        refuse(
          PublicationRefusal.WrongSize,
          file.path + " holds " + size + " bytes, listed " + file.bytes
        )
      else {
        val (_, sha) = PublicationIo.sha256(fs, path)
        check(sha == file.sha256, PublicationRefusal.WrongHash, file.path)
      }
    }
  }

  private def checkFiles(fs: FileSystem, root: Path, listed: Vector[PublishedFile]): Gate[Unit] = {
    val failure = listed.iterator.map(checkFile(fs, root, _)).collectFirst { case Left(r) => r }
    failure.fold[Gate[Unit]] {
      val names = listed.map(_.path).toSet + PublicationLayout.SuccessMarker +
        PublicationLayout.JobCompletionFile
      PublicationIo.filesBelow(fs, root).find(!names(_)) match {
        case Some(extra) => refuse(PublicationRefusal.UnlistedFile, extra)
        case None        => Right(())
      }
    }(Left(_))
  }

  /** Opens one job's output, or says exactly why it is not published.
    *
    * J08 output is pairs, and pairs are accepted only from a finalized run: for J08 this applies
    * every rule of [[openPairs]], on the run directory that holds `output`. A J08 output whose own
    * files are complete, in a run whose `run-completion.json` is missing or names other
    * completions, is refused.
    */
  def open(
      fileSystem: FileSystem,
      output: Path,
      job: String,
      runId: RunId,
      snapshot: String
  ): Gate[PublishedOutput] =
    if (DecisionJobNames.All.contains(job))
      refuse(
        PublicationRefusal.DecisionGateRequired,
        "read a decision run through DecisionRunGate.openDecisionRun"
      )
    else if (ResolutionJobNames.All.contains(job))
      refuse(
        PublicationRefusal.ResolutionGateRequired,
        "read a resolution run through its resolution gate"
      )
    else if (CandidateJobNames.All.contains(job))
      refuse(
        PublicationRefusal.CandidateGateRequired,
        "read a candidate run through CandidateGate.openCandidate"
      )
    else if (IdentifierJobNames.All.contains(job))
      refuse(
        PublicationRefusal.IdentifierGateRequired,
        "read an identifier run through openIdentifier"
      )
    else if (job == SourceJobNames.Normalize)
      refuse(PublicationRefusal.SourceGateRequired, "read a source run through openSource")
    else if (job == GraphExportJobNames.Export)
      refuse(
        PublicationRefusal.GraphExportGateRequired,
        "read a graph export through openGraphExport"
      )
    else if (job != JobNames.Pairs) openJob(fileSystem, output, job, runId, snapshot)
    else {
      // A directory path built from a URI may end in '/', and then its last name is empty.
      val plain = new Path(output.toString.stripSuffix("/"))
      val jobDir = plain.getParent
      val runDir = if (jobDir == null) null else jobDir.getParent
      val inLayout = runDir != null && plain.getName == PublicationLayout.OutputDirName &&
        jobDir.getName == JobNames.Pairs
      if (!inLayout) refuse(PublicationRefusal.NotInRunLayout, output.toString)
      else openPairs(fileSystem, runDir, runId, snapshot)
    }

  /** One job's own rules 1 to 3, with no run-level rule. Only the driver, verifying a job it just
    * ran, and [[openPairs]] call this, so it is not a way to accept pairs.
    */
  private[hadoop] def openJob(
      fileSystem: FileSystem,
      output: Path,
      job: String,
      runId: RunId,
      snapshot: String
  ): Gate[PublishedOutput] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val manifest = new Path(output, PublicationLayout.JobCompletionFile)
    for {
      _ <- check(
        fs.exists(new Path(output, PublicationLayout.SuccessMarker)),
        PublicationRefusal.MissingSuccess,
        job
      )
      _ <- check(fs.exists(manifest), PublicationRefusal.MissingManifest, job)
      text <- strictText(fs, manifest, PublicationRefusal.MalformedManifest, job)
      completion <- JobCompletionCodec
        .parse(text)
        .toRight(PublicationRefused(PublicationRefusal.MalformedManifest, job))
      _ <- check(completion.job == job, PublicationRefusal.WrongJob, completion.job)
      _ <- check(completion.runId == runId.value, PublicationRefusal.WrongRunId, completion.runId)
      _ <- check(
        completion.snapshot == snapshot,
        PublicationRefusal.WrongSnapshot,
        completion.snapshot
      )
      _ <- checkFiles(fs, output, completion.files)
    } yield new PublishedOutput(output, completion, IdHash.textHash(text))
  }

  /** Opens a run's pair output. This is the one call a downstream reader of pairs may make. Pairs
    * are all or nothing at the level of publication: without a finalized `run-completion.json` that
    * names this run and these completions, no pair is accepted.
    */
  def openPairs(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[PublishedOutput] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val completion = new Path(runDir, PublicationLayout.RunCompletionFile)
    for {
      _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
      completionText <- strictText(
        fs,
        completion,
        PublicationRefusal.MalformedRunCompletion,
        "not a valid run-completion-v1 record"
      )
      parsed <- RunCompletionCodec
        .parse(completionText)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "not a valid run-completion-v1 record"
          )
        )
      _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
      _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
      pairs <- openJob(
        fs,
        PublicationLayout.outputOf(runDir, JobNames.Pairs),
        JobNames.Pairs,
        runId,
        snapshot
      )
      digests = parsed.jobs.toMap
      _ <- check(
        digests.get(JobNames.Pairs).contains(pairs.completionSha256),
        PublicationRefusal.CompletionMismatch,
        JobNames.Pairs
      )
      _ <- Vector(JobNames.Extract, JobNames.Team).foldLeft[Gate[Unit]](Right(())) {
        (earlier, job) =>
          earlier.flatMap { _ =>
            val manifest = new Path(
              PublicationLayout.outputOf(runDir, job),
              PublicationLayout.JobCompletionFile
            )
            val named = digests.get(job)
            val matches = fs.exists(manifest) &&
              strictTextHash(fs, manifest).exists(hash => named.contains(hash))
            check(matches, PublicationRefusal.CompletionMismatch, job)
          }
      }
    } yield pairs
  }

  /** Opens a source run's J02 output. This is the one call a downstream reader of a source run may
    * make. It reads only the final `source-run-completion.json` (never the staged or revoked
    * names), J02's `_SUCCESS`, its `job-completion.json`, every listed file and the output's
    * listing, and refuses unless all of these hold:
    *   1. the requested source is one this slice reads (OPENALEX, CROSSREF or, from Phase 4K,
    *      ORCID);
    *   1. the completion exists at its final name and reads strictly as source-run-completion-v1;
    *   1. it names this run, snapshot and source, and the job `SourceNormalizeJob`;
    *   1. every rule of [[openJob]] holds for `<runDir>/SourceNormalizeJob/output`;
    *   1. its `completionSha256` is the hash of the same job-completion text read in rule 4;
    *   1. the job completion names exactly one input;
    *   1. the LF count summed over every listed `rejects/part-*` file, counted from bytes whose
    *      hash equals the listed one, equals `rejectedRecords`.
    */
  def openSource(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      source: SourceType
  ): Gate[PublishedOutput] =
    if (
      source != SourceType.OpenAlex && source != SourceType.Crossref && source != SourceType.Orcid
    )
      refuse(
        PublicationRefusal.WrongSource,
        "only OPENALEX, CROSSREF and ORCID are read in this slice"
      )
    else
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        val completion = SourcePublicationWriter.committed(runDir)
        val job = SourceJobNames.Normalize
        for {
          _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
          completionText <- strictText(
            fs,
            completion,
            PublicationRefusal.MalformedRunCompletion,
            "not a valid source-run-completion-v1 record"
          )
          parsed <- SourceRunCompletionCodec
            .parse(completionText)
            .toRight(
              PublicationRefused(
                PublicationRefusal.MalformedRunCompletion,
                "not a valid source-run-completion-v1 record"
              )
            )
          _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
          _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
          _ <- check(parsed.source == source.wire, PublicationRefusal.WrongSource, parsed.source)
          _ <- check(parsed.job == job, PublicationRefusal.WrongJob, parsed.job)
          output <- openJob(fs, PublicationLayout.outputOf(runDir, job), job, runId, snapshot)
          _ <- check(
            output.completionSha256 == parsed.completionSha256,
            PublicationRefusal.CompletionMismatch,
            job
          )
          _ <- check(
            output.completion.inputs.size == 1,
            PublicationRefusal.CompletionMismatch,
            "the job completion must name exactly one input"
          )
          rejectFiles = output.completion.files.filter(
            _.path.startsWith(SourceOutputs.Rejects.directory + "/")
          )
          counted = rejectFiles.map { file =>
            val (sha, lines) =
              SourcePublicationIo.sha256AndLines(fs, new Path(output.root, file.path))
            (sha == file.sha256, lines)
          }
          _ <- check(
            counted.forall(_._1),
            PublicationRefusal.WrongHash,
            "a rejects file changed while it was counted"
          )
          _ <- check(
            counted.map(_._2).sum == parsed.rejectedRecords,
            PublicationRefusal.CompletionMismatch,
            "the rejects hold " + counted.map(_._2).sum + " lines, and the completion names " +
              parsed.rejectedRecords
          )
        } yield output
      }

  // ---- Phase 4D additions (additive only) -------------------------------------------------------

  private def outcomeRule(
      fs: FileSystem,
      runDir: Path,
      read: String => Either[String, String]
  ): Gate[(String, String)] = {
    val file = new Path(runDir, DblpPipeline.RunOutcomeFile)
    if (!fs.exists(file))
      refuse(PublicationRefusal.OutcomeNotSucceeded, "run-outcome.json is missing")
    else
      PublicationIo.readStrictText(fs, file) match {
        case None =>
          refuse(PublicationRefusal.OutcomeNotSucceeded, "run-outcome.json is not strict UTF-8")
        case Some(text) =>
          read(text) match {
            case Right(evidence) => Right((IdHash.textHash(text), evidence))
            case Left(problem)   => refuse(PublicationRefusal.OutcomeNotSucceeded, problem)
          }
      }
  }

  /** Opens the J01 output of a committed DBLP run, with the hashes of the texts it read. It refuses
    * unless all of these hold:
    *   1. `run-completion.json` exists at its final name and reads strictly as run-completion-v1;
    *   1. it names this run and snapshot;
    *   1. its `jobs` name exactly J01, J07 and J08, and each digest is the hash of that job's
    *      `job-completion.json` text;
    *   1. every rule of [[openJob]] holds for J01, and the J01 digest is the hash of the same text
    *      `openJob` read;
    *   1. `run-outcome.json` reads strictly as run-outcome-v1 for this run and snapshot, with
    *      `outcome = SUCCEEDED`, `runCompletion = COMMITTED` and `pairsPublished = true`.
    *
    * It does not re-verify the J08 pair files, so it may accept a run whose pair files would fail
    * `openPairs` (08 §2 L3). `open` still reads J01 without this rule, because J07 depends on that;
    * J03 reads J01 only through this gate, which review enforces.
    */
  private[hadoop] def openDblpExtractEvidence(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[UpstreamEvidence] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val completion = new Path(runDir, PublicationLayout.RunCompletionFile)
    val three = Set(JobNames.Extract, JobNames.Team, JobNames.Pairs)
    for {
      _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
      text <- strictText(
        fs,
        completion,
        PublicationRefusal.MalformedRunCompletion,
        "not a valid run-completion-v1 record"
      )
      parsed <- RunCompletionCodec
        .parse(text)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "not a valid run-completion-v1 record"
          )
        )
      _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
      _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
      _ <- check(
        parsed.jobs.size == 3 && parsed.jobs.map(_._1).toSet == three,
        PublicationRefusal.CompletionMismatch,
        "the run completion must name exactly J01, J07 and J08"
      )
      digests = parsed.jobs.toMap
      _ <- Vector(JobNames.Team, JobNames.Pairs).foldLeft[Gate[Unit]](Right(())) { (earlier, job) =>
        earlier.flatMap { _ =>
          val manifest =
            new Path(PublicationLayout.outputOf(runDir, job), PublicationLayout.JobCompletionFile)
          check(
            fs.exists(manifest) &&
              strictTextHash(fs, manifest).exists(hash => digests.get(job).contains(hash)),
            PublicationRefusal.CompletionMismatch,
            job
          )
        }
      }
      extract <- openJob(
        fs,
        PublicationLayout.outputOf(runDir, JobNames.Extract),
        JobNames.Extract,
        runId,
        snapshot
      )
      _ <- check(
        digests.get(JobNames.Extract).contains(extract.completionSha256),
        PublicationRefusal.CompletionMismatch,
        JobNames.Extract
      )
      outcome <- outcomeRule(fs, runDir, RunOutcomeReader.dblp(_, runId, snapshot))
    } yield UpstreamEvidence(extract, IdHash.textHash(text), outcome._1, outcome._2)
  }

  /** The J01 output of a committed DBLP run: [[openDblpExtractEvidence]] without the hashes. */
  def openDblpExtract(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[PublishedOutput] =
    openDblpExtractEvidence(fileSystem, runDir, runId, snapshot).map(_.output)

  /** [[openSource]] plus the outcome rule (08 §2): `run-outcome.json` reads strictly as
    * source-run-outcome-v1 for this run and snapshot, with `outcome = SUCCEEDED`,
    * `sourceRunCompletion = COMMITTED` and `sourcePublished = true`. The completion text is hashed
    * from one read, which must still name the job completion `openSource` verified.
    */
  private[hadoop] def openSourceEvidence(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[UpstreamEvidence] =
    openSource(fileSystem, runDir, runId, snapshot, SourceType.OpenAlex).flatMap { output =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        for {
          text <- strictText(
            fs,
            SourcePublicationWriter.committed(runDir),
            PublicationRefusal.CompletionMismatch,
            "the source run completion read again"
          )
          _ <- check(
            SourceRunCompletionCodec
              .parse(text)
              .exists(c =>
                c.completionSha256 == output.completionSha256 && c.runId == runId.value &&
                  c.snapshot == snapshot
              ),
            PublicationRefusal.CompletionMismatch,
            "the source run completion changed while it was read"
          )
          outcome <- outcomeRule(fs, runDir, RunOutcomeReader.source(_, runId, snapshot))
        } yield UpstreamEvidence(output, IdHash.textHash(text), outcome._1, outcome._2)
      }
    }

  private[hadoop] def openUpstream(
      fileSystem: FileSystem,
      role: UpstreamRole,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[UpstreamEvidence] =
    role match {
      case UpstreamRole.DblpExtract => openDblpExtractEvidence(fileSystem, runDir, runId, snapshot)
      case UpstreamRole.SourceNormalize => openSourceEvidence(fileSystem, runDir, runId, snapshot)
      // Phase 4K: the candidate run never binds this role (record 21 R-2; JOBS.md S3).
      case UpstreamRole.OrcidClaims =>
        refuse(PublicationRefusal.WrongSource, "the candidate run does not read ORCID_CLAIMS")
    }

  // ---- Phase 4H additions (additive only; the functions above are unchanged) --------------------

  /** [[openDblpExtractEvidence]] with the outcome's evidence class checked against `accepted`
    * instead of the pinned `UpstreamRoles.evidenceClasses(DBLP_EXTRACT)` (`06` A-1). Every other
    * rule is the same, in the same order. Called only by [[openIdentifierUpstream]], with
    * `UpstreamRoles.identifierEvidenceClasses(DBLP_EXTRACT)`, and (Phase 4J) by J09's opener
    * [[openDblpRunForExport]], with `GraphExportUpstream.EvidenceClasses`; the candidate run and
    * [[openDblpExtract]] keep the pinned set.
    */
  private[hadoop] def openDblpExtractEvidenceAccepting(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      accepted: Set[String]
  ): Gate[UpstreamEvidence] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val completion = new Path(runDir, PublicationLayout.RunCompletionFile)
    val three = Set(JobNames.Extract, JobNames.Team, JobNames.Pairs)
    for {
      _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
      text <- strictText(
        fs,
        completion,
        PublicationRefusal.MalformedRunCompletion,
        "not a valid run-completion-v1 record"
      )
      parsed <- RunCompletionCodec
        .parse(text)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "not a valid run-completion-v1 record"
          )
        )
      _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
      _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
      _ <- check(
        parsed.jobs.size == 3 && parsed.jobs.map(_._1).toSet == three,
        PublicationRefusal.CompletionMismatch,
        "the run completion must name exactly J01, J07 and J08"
      )
      digests = parsed.jobs.toMap
      _ <- Vector(JobNames.Team, JobNames.Pairs).foldLeft[Gate[Unit]](Right(())) { (earlier, job) =>
        earlier.flatMap { _ =>
          val manifest =
            new Path(PublicationLayout.outputOf(runDir, job), PublicationLayout.JobCompletionFile)
          check(
            fs.exists(manifest) &&
              strictTextHash(fs, manifest).exists(hash => digests.get(job).contains(hash)),
            PublicationRefusal.CompletionMismatch,
            job
          )
        }
      }
      extract <- openJob(
        fs,
        PublicationLayout.outputOf(runDir, JobNames.Extract),
        JobNames.Extract,
        runId,
        snapshot
      )
      _ <- check(
        digests.get(JobNames.Extract).contains(extract.completionSha256),
        PublicationRefusal.CompletionMismatch,
        JobNames.Extract
      )
      outcome <- outcomeRule(
        fs,
        runDir,
        RunOutcomeReader.dblpAccepting(_, runId, snapshot, accepted)
      )
    } yield UpstreamEvidence(extract, IdHash.textHash(text), outcome._1, outcome._2)
  }

  /** [[openSourceEvidence]] for a given source: [[openSource]] as `source`, then the outcome rule
    * with `source = <source>`. The completion text is hashed from one read, which must still name
    * the job completion `openSource` verified, this run, snapshot and source. Called only by
    * [[openIdentifierUpstream]]; [[openSourceEvidence]] stays OPENALEX-only for the candidate run.
    */
  private[hadoop] def openSourceEvidenceOf(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      source: SourceType
  ): Gate[UpstreamEvidence] =
    openSource(fileSystem, runDir, runId, snapshot, source).flatMap { output =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        for {
          text <- strictText(
            fs,
            SourcePublicationWriter.committed(runDir),
            PublicationRefusal.CompletionMismatch,
            "the source run completion read again"
          )
          _ <- check(
            SourceRunCompletionCodec
              .parse(text)
              .exists(c =>
                c.completionSha256 == output.completionSha256 && c.runId == runId.value &&
                  c.snapshot == snapshot && c.source == source.wire
              ),
            PublicationRefusal.CompletionMismatch,
            "the source run completion changed while it was read"
          )
          outcome <- outcomeRule(fs, runDir, RunOutcomeReader.source(_, runId, snapshot, source))
        } yield UpstreamEvidence(output, IdHash.textHash(text), outcome._1, outcome._2)
      }
    }

  /** The identifier run's opener of one upstream (4H), used by the driver's bind and rechecks, the
    * in-run check and so [[openIdentifier]]. `source` is the source the run binds for `role`, and
    * must be one `IdentifierObservations.acceptedSources(role)` holds (WRONG_SOURCE otherwise,
    * before any read):
    *   - DBLP_EXTRACT: [[openDblpExtractEvidenceAccepting]] with
    *     `UpstreamRoles.identifierEvidenceClasses(DBLP_EXTRACT)`, which adds REAL_RAW_EXTRACT for
    *     identifier runs only (H-2);
    *   - SOURCE_NORMALIZE: [[openSourceEvidenceOf]] as `source`, OPENALEX or CROSSREF;
    *   - ORCID_CLAIMS (Phase 4K): [[openSourceEvidenceOf]] as ORCID.
    *
    * [[openUpstream]] is unchanged: the candidate run keeps opening DBLP with the pinned classes
    * and the source run as OPENALEX only.
    */
  private[hadoop] def openIdentifierUpstream(
      fileSystem: FileSystem,
      role: UpstreamRole,
      source: SourceType,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[UpstreamEvidence] =
    if (source == null || !IdentifierObservations.acceptedSources(role).contains(source))
      refuse(
        PublicationRefusal.WrongSource,
        role.wire + " does not accept the source " + Option(source).map(_.wire).getOrElse("null")
      )
    else
      role match {
        case UpstreamRole.DblpExtract =>
          openDblpExtractEvidenceAccepting(
            fileSystem,
            runDir,
            runId,
            snapshot,
            UpstreamRoles.identifierEvidenceClasses(role)
          )
        case UpstreamRole.SourceNormalize =>
          openSourceEvidenceOf(fileSystem, runDir, runId, snapshot, source)
        // Phase 4K (record 21 R-2): an ORCID run, by the same source rules as ORCID.
        case UpstreamRole.OrcidClaims =>
          openSourceEvidenceOf(fileSystem, runDir, runId, snapshot, source)
      }

  private def lineCount(fs: FileSystem, output: PublishedOutput, named: NamedOutput): Gate[Long] = {
    val counted = output.completion.files
      .filter(_.path.startsWith(named.directory + "/"))
      .map { file =>
        val (sha, lines) = SourcePublicationIo.sha256AndLines(fs, new Path(output.root, file.path))
        (sha == file.sha256, lines)
      }
    check(counted.forall(_._1), PublicationRefusal.WrongHash, named.directory + " changed")
      .map(_ => counted.map(_._2).sum)
  }

  /** The in-run identifier check, used only by the driver after its commit, before the outcome
    * exists (08 §5 H3). It refuses unless all of these hold:
    *   1. `identifier-run-completion.json` exists at its final name and reads strictly;
    *   1. it names this run and snapshot, and its `jobs` are exactly J03 then J04;
    *   1. every rule of [[openJob]] holds for J03 and J04, and each digest is the hash of the same
    *      text `openJob` read;
    *   1. J04's inputs are exactly J03's published `observations` files;
    *   1. each upstream, opened again through [[openIdentifierUpstream]] with the recorded role,
    *      source, directory, run and snapshot, is accepted (UPSTREAM_REFUSED), with the recorded
    *      completion, job-completion and outcome hashes and evidence class (UPSTREAM_MISMATCH);
    *   1. J03's inputs are exactly the consumed files those gates list (UPSTREAM_MISMATCH);
    *   1. the LF counts of J03 `rejects` and `observations` and J04 `groups` and `conflicts`, from
    *      bytes whose hash equals the listed one, equal the completion's counts.
    */
  private[hadoop] def openIdentifierInRun(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[IdentifierPublished] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val completion = IdentifierPublicationWriter.committed(runDir)
    for {
      _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
      text <- strictText(
        fs,
        completion,
        PublicationRefusal.MalformedRunCompletion,
        "not a valid identifier-run-completion-v1 record"
      )
      parsed <- IdentifierRunCompletionCodec
        .parse(text)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "not a valid identifier-run-completion-v1 record"
          )
        )
      _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
      _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
      digests = parsed.jobs.toMap
      index <- openJob(
        fs,
        PublicationLayout.outputOf(runDir, IdentifierJobNames.Index),
        IdentifierJobNames.Index,
        runId,
        snapshot
      )
      join <- openJob(
        fs,
        PublicationLayout.outputOf(runDir, IdentifierJobNames.Join),
        IdentifierJobNames.Join,
        runId,
        snapshot
      )
      _ <- check(
        digests.get(IdentifierJobNames.Index).contains(index.completionSha256),
        PublicationRefusal.CompletionMismatch,
        IdentifierJobNames.Index
      )
      _ <- check(
        digests.get(IdentifierJobNames.Join).contains(join.completionSha256),
        PublicationRefusal.CompletionMismatch,
        IdentifierJobNames.Join
      )
      _ <- check(
        join.completion.inputs == UpstreamRoles.joinInputs(index),
        PublicationRefusal.CompletionMismatch,
        "J04's inputs are not J03's published observations and ORCID index"
      )
      consumed <- parsed.upstreams.foldLeft[Gate[Vector[InputDigest]]](Right(Vector.empty)) {
        (earlier, u) =>
          earlier.flatMap { done =>
            val upstreamRunId = RunId.parse(u.runId).toOption.get
            openIdentifierUpstream(
              fs,
              u.role,
              u.source,
              new Path(java.nio.file.Paths.get(u.runDir).toUri),
              upstreamRunId,
              u.snapshot
            ).left
              .map(r =>
                PublicationRefused(
                  PublicationRefusal.UpstreamRefused,
                  u.role.wire + ": " + r.reason.wire + " " + r.detail
                )
              )
              .flatMap { evidence =>
                check(
                  evidence.runCompletionSha256 == u.runCompletionSha256 &&
                    evidence.output.completionSha256 == u.jobCompletionSha256 &&
                    evidence.runOutcomeSha256 == u.runOutcomeSha256 &&
                    evidence.evidenceClass == u.evidenceClass,
                  PublicationRefusal.UpstreamMismatch,
                  u.role.wire + ": the upstream texts differ from the recorded hashes"
                ).map(_ => done ++ UpstreamRoles.inputs(u.role, evidence.output))
              }
          }
      }
      _ <- check(
        index.completion.inputs == consumed,
        PublicationRefusal.UpstreamMismatch,
        "J03's inputs are not the consumed files of its upstreams"
      )
      rejects <- lineCount(fs, index, IdentifierOutputs.Rejects)
      observations <- lineCount(fs, index, IdentifierOutputs.Observations)
      groups <- lineCount(fs, join, IdentifierOutputs.Groups)
      conflicts <- lineCount(fs, join, IdentifierOutputs.Conflicts)
      _ <- check(
        rejects == parsed.rejectedRecords && observations == parsed.observations &&
          groups == parsed.groups && conflicts == parsed.conflicts,
        PublicationRefusal.CompletionMismatch,
        "the output line counts differ from the completion"
      )
    } yield IdentifierPublished(index, join, parsed, IdHash.textHash(text))
  }

  /** Opens an identifier run's J03 and J04 output. This is the one call a downstream reader of an
    * identifier run may make. Every rule of the in-run check holds, and also `run-outcome.json`
    * reads strictly as identifier-run-outcome-v1 for this run and snapshot, with `outcome =
    * SUCCEEDED`, `identifierRunCompletion = COMMITTED` and `identifierPublished = true`, and its
    * evidence class is the one the driver's rule derives from the recorded upstream classes, which
    * the in-run check verified against each upstream (4D L3): SYNTHETIC when any upstream is
    * SYNTHETIC, otherwise REAL_SAMPLE_DERIVED. Any other class is EVIDENCE_CLASS_MISMATCH. So a run
    * whose revocation failed, or one stopped after its commit before its outcome was written, is
    * refused. An upstream that was withdrawn, changed or deleted after the commit makes this gate
    * refuse for good (fail closed).
    */
  def openIdentifier(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[IdentifierPublished] =
    openIdentifierInRun(fileSystem, runDir, runId, snapshot).flatMap { published =>
      guarded {
        outcomeRule(
          PublicationIo.raw(fileSystem),
          runDir,
          RunOutcomeReader.identifier(_, runId, snapshot)
        ).flatMap { case (_, evidence) =>
          val derived =
            IdentifierEvidenceClass.derive(published.completion.upstreams.map(_.evidenceClass)).wire
          check(
            evidence == derived,
            PublicationRefusal.EvidenceClassMismatch,
            s"the outcome's evidence class $evidence is not $derived, the class its upstreams give"
          ).map(_ => published)
        }
      }
    }

  // ---- Phase 4J additions (additive only; the functions above are unchanged) --------------------

  /** The J07 or J08 job-completion inputs that one named output of a predecessor gives, exactly as
    * the DBLP driver writes them: `<job>/<path below the output>`, with the listed size and hash.
    */
  private def chainInputs(
      predecessor: PublishedOutput,
      job: String,
      output: NamedOutput
  ): Vector[InputDigest] =
    predecessor.completion.files
      .filter(_.path.startsWith(output.directory + "/"))
      .map(file => InputDigest(job + "/" + file.path, file.bytes, file.sha256))

  /** Reads a control file again and requires the hash the first gate step recorded. */
  private def reread(fs: FileSystem, file: Path, expected: String, name: String): Gate[String] =
    if (!fs.exists(file))
      refuse(PublicationRefusal.UpstreamChangedDuringGate, name + " is gone on re-read")
    else
      PublicationIo.readStrictText(fs, file) match {
        case Some(text) if IdHash.textHash(text) == expected => Right(text)
        case Some(_)                                         =>
          refuse(
            PublicationRefusal.UpstreamChangedDuringGate,
            name + " differs on re-read from the text the gate hashed"
          )
        case None =>
          refuse(
            PublicationRefusal.UpstreamChangedDuringGate,
            name + " is not strict UTF-8 on re-read"
          )
      }

  /** J09's opener of its one DBLP upstream (12 section 2.2, 16 C-3, 19 S-7). `private[hadoop]`:
    * only `GraphExportPipeline` calls it, at U1, U2 and U3. Each step runs only if every earlier
    * one passed, and the first failure is the only reason:
    *   1. [[openDblpExtractEvidenceAccepting]] with `GraphExportUpstream.EvidenceClasses`,
    *      unchanged: MISSING_RUN_COMPLETION, MALFORMED_RUN_COMPLETION, WRONG_RUN_ID,
    *      WRONG_SNAPSHOT, COMPLETION_MISMATCH, the J01 `openJob` reasons, then
    *      OUTCOME_NOT_SUCCEEDED (outcome or class);
    *   1. `run-completion.json` again: absent, or a hash other than the one step 1 recorded,
    *      UPSTREAM_CHANGED_DURING_GATE;
    *   1. J07: every `openJob` rule, then its `completionSha256` against the completion's digest
    *      (UPSTREAM_CHANGED_DURING_GATE); then J08 the same way. This re-verifies the J07 and J08
    *      files, which step 1 does not;
    *   1. CHAIN_MISMATCH: J07's inputs are J01's published `works`, and J08's inputs J07's
    *      published `teams`;
    *   1. `run-outcome.json` again: absent, or a hash other than step 1's,
    *      UPSTREAM_CHANGED_DURING_GATE;
    *   1. OUTCOME_NOT_SUCCEEDED: `jobs[]` holds exactly J01, J07 and J08, each SUCCEEDED, with
    *      count-valued counters;
    *   1. MISSING_RUN_MANIFEST, then RUN_MANIFEST_MISMATCH (not strict `run-manifest-v1`, or
    *      another run or snapshot), then EVIDENCE_CLASS_MISMATCH (its class is not the outcome's),
    *      then UNSUPPORTED_UPSTREAM_POLICY (its `policyVersion` is not in
    *      `DblpFieldAssembly.AcceptedPolicyVersions`).
    */
  private[hadoop] def openDblpRunForExport(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[GraphExportUpstreamEvidence] =
    openDblpExtractEvidenceAccepting(
      fileSystem,
      runDir,
      runId,
      snapshot,
      GraphExportUpstream.EvidenceClasses
    ).flatMap { evidence =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        val changed = PublicationRefusal.UpstreamChangedDuringGate
        val manifestFile = new Path(runDir, DblpPipeline.RunManifestFile)
        val three = Set(JobNames.Extract, JobNames.Team, JobNames.Pairs)
        for {
          completionText <- reread(
            fs,
            new Path(runDir, PublicationLayout.RunCompletionFile),
            evidence.runCompletionSha256,
            PublicationLayout.RunCompletionFile
          )
          // Defensive only: `reread` returned a text with the hash of the one step 1 parsed, so
          // this parse cannot fail without a SHA-256 collision, and no test reaches it.
          completion <- RunCompletionCodec
            .parse(completionText)
            .toRight(PublicationRefused(changed, "run-completion.json no longer reads strictly"))
          digests = completion.jobs.toMap
          teams <- openJob(
            fs,
            PublicationLayout.outputOf(runDir, JobNames.Team),
            JobNames.Team,
            runId,
            snapshot
          )
          _ <- check(digests.get(JobNames.Team).contains(teams.completionSha256), changed, "J07")
          pairs <- openJob(
            fs,
            PublicationLayout.outputOf(runDir, JobNames.Pairs),
            JobNames.Pairs,
            runId,
            snapshot
          )
          _ <- check(digests.get(JobNames.Pairs).contains(pairs.completionSha256), changed, "J08")
          _ <- check(
            teams.completion.inputs == chainInputs(
              evidence.output,
              JobNames.Extract,
              ExtractOutputs.Works
            ),
            PublicationRefusal.ChainMismatch,
            "J07's inputs are not J01's published works"
          )
          _ <- check(
            pairs.completion.inputs == chainInputs(teams, JobNames.Team, TeamOutputs.Teams),
            PublicationRefusal.ChainMismatch,
            "J08's inputs are not J07's published teams"
          )
          outcomeText <- reread(
            fs,
            new Path(runDir, DblpPipeline.RunOutcomeFile),
            evidence.runOutcomeSha256,
            DblpPipeline.RunOutcomeFile
          )
          facts <- DblpOutcomeFacts
            .read(outcomeText)
            .filter(f =>
              f.jobs.size == 3 && f.jobs.map(_.job).toSet == three &&
                f.jobs.forall(_.finalState == RunOutcome.Succeeded.wire)
            )
            .toRight(
              PublicationRefused(
                PublicationRefusal.OutcomeNotSucceeded,
                "the run outcome's jobs are not exactly J01, J07 and J08, each SUCCEEDED"
              )
            )
          _ <- check(
            fs.exists(manifestFile),
            PublicationRefusal.MissingRunManifest,
            DblpPipeline.RunManifestFile + " is missing"
          )
          manifestText <- strictText(
            fs,
            manifestFile,
            PublicationRefusal.RunManifestMismatch,
            "not a strict run-manifest-v1 record for this run and snapshot"
          )
          read <- DblpRunManifestReader
            .read(manifestText, runId, snapshot)
            .toRight(
              PublicationRefused(
                PublicationRefusal.RunManifestMismatch,
                "not a strict run-manifest-v1 record for this run and snapshot"
              )
            )
          _ <- check(
            read._1 == evidence.evidenceClass,
            PublicationRefusal.EvidenceClassMismatch,
            "the run manifest's evidence class is not the outcome's"
          )
          _ <- check(
            DblpFieldAssembly.AcceptedPolicyVersions.contains(read._2),
            PublicationRefusal.UnsupportedUpstreamPolicy,
            "the run manifest's policyVersion is not an accepted DBLP label"
          )
        } yield GraphExportUpstreamEvidence(
          evidence,
          teams,
          pairs,
          completion,
          facts,
          IdHash.textHash(manifestText),
          read._2
        )
      }
    }

  /** The manifest bytes `openGraphExport` read at G3, their SHA-256 and the decoded manifest. */
  private final case class ExportManifestRead(sha256: String, manifest: GraphExportManifest)

  /** One listed file as G8 read it: its LF-terminated lines (None for a line that is not UTF-8) and
    * whether bytes follow its last LF.
    */
  private final case class ListedRead(
      entry: GraphExportFile,
      lines: Vector[Option[String]],
      trailing: Boolean
  )

  // Reads 64 KiB chunks until the end of the file or until more than `cap` bytes are held, so the
  // result holds at most `cap` + 65,536 bytes. A caller compares its length with the listed size.
  private def readBytes(fs: FileSystem, path: Path, cap: Long): Array[Byte] = {
    val stream = fs.open(path)
    try {
      val out = new java.io.ByteArrayOutputStream
      val buffer = new Array[Byte](64 * 1024)
      var total = 0L
      var n = stream.read(buffer)
      while (n >= 0 && total <= cap) {
        out.write(buffer, 0, n)
        total += n.toLong
        if (total <= cap) n = stream.read(buffer)
      }
      out.toByteArray
    } finally stream.close()
  }

  private def strictUtf8(bytes: Array[Byte], from: Int, until: Int): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
          .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
          .decode(java.nio.ByteBuffer.wrap(bytes, from, until - from))
          .toString
      )
    catch { case _: java.nio.charset.CharacterCodingException => None }

  private def sha256Of(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  // G1 to G3.
  private def exportManifest(fs: FileSystem, runDir: Path): Gate[ExportManifestRead] = {
    val root = GraphExportLayout.exportRoot(runDir)
    val manifest = new Path(root, GraphExportLayout.ManifestFile)
    if (!fs.exists(manifest))
      refuse(PublicationRefusal.NotPublished, "no graph-export-manifest.json at its final name")
    else if (
      fs.exists(new Path(root, GraphExportLayout.StagedManifestFile)) ||
      fs.exists(new Path(root, GraphExportLayout.RevokedManifestFile))
    )
      refuse(
        PublicationRefusal.AmbiguousCompletion,
        "the final manifest has a staged or revoked sibling"
      )
    else {
      val bytes = readBytes(fs, manifest, Long.MaxValue - 1L)
      strictUtf8(bytes, 0, bytes.length).flatMap(t => GraphExportManifest.read(t).toOption) match {
        case None =>
          refuse(
            PublicationRefusal.ExportManifestMalformed,
            "graph-export-manifest.json does not parse, decode and validate"
          )
        case Some(decoded) => Right(ExportManifestRead(sha256Of(bytes), decoded))
      }
    }
  }

  // G4: the manifest SHA-256 the committed outcome names.
  private def exportOutcome(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[String] = {
    val file = new Path(runDir, DblpPipeline.RunOutcomeFile)
    if (!fs.exists(file))
      refuse(PublicationRefusal.ExportNotCommitted, "run-outcome.json is missing")
    else
      strictText(fs, file, PublicationRefusal.ExportNotCommitted, "the export outcome").flatMap {
        text =>
          GraphExportRunOutcomeCodec
            .readCommitted(text, runId, snapshot)
            .left
            .map(problem => PublicationRefused(PublicationRefusal.ExportNotCommitted, problem))
      }
  }

  // G7: the 14 B-7 (a) allow-list, by listing names only, in name order.
  private def exportAllowList(fs: FileSystem, root: Path, m: GraphExportManifest): Gate[Unit] = {
    def crc(name: String): String = "." + name + ".crc"
    def unlisted(at: String): Gate[Unit] = refuse(PublicationRefusal.UnlistedFile, at)
    def sorted(dir: Path) = fs.listStatus(dir).toVector.sortBy(_.getPath.getName)
    val files = m.run.files
    val tables: Map[String, Vector[GraphExportFile]] = files.groupBy(_.table.wire)
    val rootFiles = Set(
      GraphExportLayout.ManifestFile,
      PublicationLayout.JobCompletionFile,
      PublicationLayout.SuccessMarker
    )
    val rootAllowed = rootFiles ++ rootFiles.map(crc)
    def partitions(table: String): Map[String, Vector[GraphExportFile]] =
      tables(table).groupBy(f => f.path.split("/", -1)(1))
    def checkPartition(table: String, dir: String, at: Path): Gate[Unit] = {
      val names = partitions(table)(dir).map(_.path.split("/", -1)(2)).toSet
      sorted(at).iterator
        .map { status =>
          val name = status.getPath.getName
          if (names(name) || names.exists(n => crc(n) == name)) Right(())
          else unlisted(table + "/" + dir + "/" + name)
        }
        .collectFirst { case Left(r) => r }
        .fold[Gate[Unit]](Right(()))(Left(_))
    }
    def checkTable(table: String, at: Path): Gate[Unit] =
      sorted(at).iterator
        .map { status =>
          val name = status.getPath.getName
          if (status.isDirectory && partitions(table).contains(name))
            checkPartition(table, name, status.getPath)
          else unlisted(table + "/" + name)
        }
        .collectFirst { case Left(r) => r }
        .fold[Gate[Unit]](Right(()))(Left(_))
    sorted(root).iterator
      .map { status =>
        val name = status.getPath.getName
        if (tables.contains(name))
          if (status.isDirectory) checkTable(name, status.getPath) else unlisted(name)
        else if (rootAllowed(name)) Right(())
        else unlisted(name)
      }
      .collectFirst { case Left(r) => r }
      .fold[Gate[Unit]](Right(()))(Left(_))
  }

  // G8: one capped streaming read per listed file, in manifest order.
  private def exportRead(
      fs: FileSystem,
      root: Path,
      m: GraphExportManifest
  ): Gate[Vector[ListedRead]] =
    m.run.files.foldLeft[Gate[Vector[ListedRead]]](Right(Vector.empty)) { (earlier, f) =>
      earlier.flatMap { done =>
        val path = new Path(root, f.path)
        val mismatch = PublicationRefusal.ExportFileMismatch
        if (!fs.exists(path) || !fs.getFileStatus(path).isFile)
          refuse(mismatch, f.path + " is absent")
        else if (fs.getFileStatus(path).getLen != f.bytes)
          refuse(mismatch, f.path + " differs in size from its listing")
        else {
          val bytes = readBytes(fs, path, f.bytes)
          if (bytes.length.toLong != f.bytes || sha256Of(bytes) != f.sha256)
            refuse(mismatch, f.path + " differs in bytes or SHA-256 from its listing")
          else {
            val lines = Vector.newBuilder[Option[String]]
            var start = 0
            var i = 0
            while (i < bytes.length) {
              if (bytes(i) == '\n'.toByte) {
                lines += strictUtf8(bytes, start, i)
                start = i + 1
              }
              i += 1
            }
            Right(done :+ ListedRead(f, lines.result(), start < bytes.length))
          }
        }
      }
    }

  // G9: tables in manifest order, partitions ascending.
  private def exportCounts(m: GraphExportManifest, read: Vector[ListedRead]): Gate[Unit] =
    m.content.tables.iterator
      .flatMap(t => t.partitions.iterator.map(p => (t, p)))
      .map { case (t, p) =>
        val of = read.filter(r => r.entry.table == t.name && r.entry.partitionValue == p.value)
        val lines = of.map(_.lines.size.toLong).sum
        check(
          !of.exists(_.trailing) && lines == p.rowCount,
          PublicationRefusal.ExportCountMismatch,
          t.name.wire + "/year=" + p.value + " holds " + lines + " LF-terminated lines" +
            (if (of.exists(_.trailing)) " and bytes after its last LF" else "") + ", listed " +
            p.rowCount
        )
      }
      .collectFirst { case Left(r) => r }
      .fold[Gate[Unit]](Right(()))(Left(_))

  // G10: each table's masked digest, recomputed from the G8 lines.
  private def exportDigests(m: GraphExportManifest, read: Vector[ListedRead]): Gate[Unit] =
    m.content.tables.iterator
      .map { t =>
        val lines = read.filter(_.entry.table == t.name).flatMap(_.lines)
        val digest =
          if (lines.exists(_.isEmpty)) None
          else GraphExportCanonical.digest(t.name, lines.flatten).toOption
        check(
          digest.contains(t.maskedDigest),
          PublicationRefusal.ExportDigestMismatch,
          t.name.wire + ": the recomputed masked digest is not the listed one"
        )
      }
      .collectFirst { case Left(r) => r }
      .fold[Gate[Unit]](Right(()))(Left(_))

  // G5 to G10, given the manifest SHA-256 the run committed to.
  private def exportBody(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      read: ExportManifestRead,
      expectedSha256: String
  ): Gate[GraphExportPublished] = {
    val root = GraphExportLayout.exportRoot(runDir)
    val m = read.manifest
    for {
      _ <- check(
        read.sha256 == expectedSha256,
        PublicationRefusal.ExportManifestMismatch,
        "the manifest is not the one the run outcome names"
      )
      _ <- check(
        m.run.exportRunId.value == runId.value && m.content.snapshot == snapshot,
        PublicationRefusal.ExportManifestMismatch,
        "the manifest names another run or snapshot"
      )
      _ <- check(
        GraphExportLimits.withinLimit(
          m.run.files.map(_.bytes),
          GraphExportLimits.MaxListedExportBytes
        ),
        PublicationRefusal.ExportLimitExceeded,
        "the listed files sum above " + GraphExportLimits.MaxListedExportBytes + " bytes"
      )
      _ <- exportAllowList(fs, root, m)
      listed <- exportRead(fs, root, m)
      _ <- exportCounts(m, listed)
      _ <- exportDigests(m, listed)
    } yield new GraphExportPublished(root, m, read.sha256)
  }

  /** The public J09 gate (12 section 6.2, 16 C-1, 19 S-1). It is the one way a Hadoop-side consumer
    * reads a graph export. Each step runs only if every earlier step passed, and the first failure
    * is the only code; an I/O exception no step maps is READ_FAILED:
    *   - G1 NOT_PUBLISHED: no `graph-export-manifest.json` in the export root, whatever siblings
    *     exist, also when the root or `runDir` is absent;
    *   - G2 AMBIGUOUS_COMPLETION: `_graph-export-manifest.json.tmp` or `.revoked` beside it;
    *   - G3 EXPORT_MANIFEST_MALFORMED: the manifest, read once, does not parse, decode and validate
    *     (decoding includes the validator);
    *   - G4 EXPORT_NOT_COMMITTED: `run-outcome.json` is absent, not strict
    *     `graph-export-run-outcome-v1`, names another run or snapshot, or is not SUCCEEDED with
    *     exit 0 and `exportRunCompletion` COMMITTED;
    *   - G5 EXPORT_MANIFEST_MISMATCH: the SHA-256 of the G3 bytes is not the outcome's
    *     `exportManifestSha256`, or the manifest names another run or snapshot;
    *   - G6 EXPORT_LIMIT_EXCEEDED: the listed `files[].bytes` sum, with `Math.addExact`, is above
    *     67,108,864 or overflows; exactly 67,108,864 is accepted; no listed file is opened before;
    *   - G7 UNLISTED_FILE: a name outside the 14 B-7 (a) allow-list, by listing names only;
    *   - G8 EXPORT_FILE_MISMATCH: in manifest order, a listed file is absent or differs in size, or
    *     its one read differs in byte count or SHA-256. The read is in 64 KiB chunks and stops at
    *     the end of the file or after the first chunk that takes it past `bytes`, so it holds at
    *     most `bytes` + 65,536 bytes; any count other than `bytes` is a mismatch;
    *   - G9 EXPORT_COUNT_MISMATCH: in manifest order, partitions ascending, a partition's LF count
    *     is not its `rowCount`, or bytes follow a file's last LF;
    *   - G10 EXPORT_DIGEST_MISMATCH: in manifest order, `GraphExportCanonical` over a table's G8
    *     lines is Left or not its `maskedDigest`.
    *
    * It sorts each table's masked lines in memory, within the G6 bound (H-C (5), R-4J-A-1). It does
    * not re-check the upstream after the export's success (H-C (2)).
    */
  def openGraphExport(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[GraphExportPublished] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    for {
      read <- exportManifest(fs, runDir)
      sha <- exportOutcome(fs, runDir, runId, snapshot)
      published <- exportBody(fs, runDir, runId, snapshot, read, sha)
    } yield published
  }

  /** The in-run J09 check, used only by the driver after its commit, before its outcome exists:
    * [[openGraphExport]] with G4 replaced by the manifest SHA-256 the driver staged.
    */
  private[hadoop] def openGraphExportInRun(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      expectedManifestSha256: String
  ): Gate[GraphExportPublished] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    exportManifest(fs, runDir).flatMap(read =>
      exportBody(fs, runDir, runId, snapshot, read, expectedManifestSha256)
    )
  }
}
