package scholarchain.hadoop

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import org.apache.hadoop.fs.{FileSystem, Path}

import scholarchain.domain.{Enc, IdHash, SourceType, WireJson}

// Publication of a source run (J02). The protocol is the accepted 4B2 one, with its own completion
// record and file names, so a source run and a DBLP run can never be taken for each other. The
// gate is PublicationGate.openSource.

/** The physical names of a source run's completion. */
object SourcePublicationLayout {
  val CompletionFile = "source-run-completion.json"
  val StagedFile: String = "_" + CompletionFile + ".tmp"
  val RevokedFile: String = "_" + CompletionFile + ".revoked"
}

/** The content of a `source-run-completion.json`. */
final case class SourceRunCompletion(
    runId: String,
    snapshot: String,
    source: String,
    job: String,
    completionSha256: String,
    inputRecords: Long,
    acceptedRecords: Long,
    rejectedRecords: Long
)

/** `source-run-completion-v1`. Neither signed nor authenticated: these rules are structure, not
  * trust.
  */
object SourceRunCompletionCodec {
  val SchemaVersion = "source-run-completion-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "source",
    "job",
    "completionSha256",
    "inputRecords",
    "acceptedRecords",
    "rejectedRecords"
  )

  def render(completion: SourceRunCompletion): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "runId" -> Enc.str(completion.runId),
        "snapshot" -> Enc.str(completion.snapshot),
        "source" -> Enc.str(completion.source),
        "job" -> Enc.str(completion.job),
        "completionSha256" -> Enc.str(completion.completionSha256),
        "inputRecords" -> Enc.long(completion.inputRecords),
        "acceptedRecords" -> Enc.long(completion.acceptedRecords),
        "rejectedRecords" -> Enc.long(completion.rejectedRecords)
      )
    )

  /** The strict reading. Every rule must hold, or the whole record is malformed:
    *   - a JSON object with exactly the nine fields of [[Fields]], and `schemaVersion` equal to
    *     `source-run-completion-v1`; a duplicate key is refused by the parser;
    *   - `runId`, `snapshot` and `job` non-empty strings;
    *   - `source` a known SourceType wire value;
    *   - `completionSha256` of the form `sha256:<64 lowercase hex>`;
    *   - the three counts non-negative integers written as digits only, with `inputRecords` equal
    *     to `acceptedRecords + rejectedRecords` in exact arithmetic.
    * Nothing is filtered, skipped or defaulted.
    */
  def parse(text: String): Option[SourceRunCompletion] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      runId <- StrictJson.string(fields("runId"))
      snapshot <- StrictJson.string(fields("snapshot"))
      source <- StrictJson.string(fields("source")) if SourceType.fromWire(source).isDefined
      job <- StrictJson.string(fields("job"))
      sha <- StrictJson.textHash(fields("completionSha256"))
      input <- StrictJson.count(fields("inputRecords"))
      accepted <- StrictJson.count(fields("acceptedRecords"))
      rejected <- StrictJson.count(fields("rejectedRecords"))
      sum <- scala.util.Try(Math.addExact(accepted, rejected)).toOption if sum == input
    } yield SourceRunCompletion(runId, snapshot, source, job, sha, input, accepted, rejected)
}

/** Stage, commit and withdraw of a source run's completion. Nothing here deletes or overwrites. */
object SourcePublicationWriter {

  def staged(runDir: Path): Path = new Path(runDir, SourcePublicationLayout.StagedFile)
  def committed(runDir: Path): Path = new Path(runDir, SourcePublicationLayout.CompletionFile)
  def revoked(runDir: Path): Path = new Path(runDir, SourcePublicationLayout.RevokedFile)

  /** Writes the completion under its staged name. Nothing reads that name. It refuses to replace a
    * staged file.
    */
  def stage(fs: FileSystem, runDir: Path, completion: SourceRunCompletion): Path = {
    val raw = PublicationIo.raw(fs)
    val target = staged(runDir)
    val stream = raw.create(target, false)
    try stream.write(SourceRunCompletionCodec.render(completion).getBytes(StandardCharsets.UTF_8))
    finally stream.close()
    target
  }

  /** The commit point: the rename of the staged completion to its final name. It refuses when the
    * final name exists. The existence check and the rename are two steps (RR2).
    */
  def commit(fs: FileSystem, runDir: Path): Unit = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    if (raw.exists(target)) throw new IOException("refusing to replace " + target)
    if (!raw.rename(staged(runDir), target)) throw new IOException("could not commit " + target)
  }

  /** Withdraws a commit by renaming it aside, keeping its bytes. An existing revoked name is never
    * replaced. Returns the new name.
    */
  def revoke(fs: FileSystem, runDir: Path): Option[Path] = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    val aside = revoked(runDir)
    if (raw.exists(target) && !raw.exists(aside) && raw.rename(target, aside)) Some(aside)
    else None
  }
}

private[hadoop] object SourcePublicationIo {

  /** The SHA-256 and the LF count of one file, from one read of its bytes. */
  def sha256AndLines(fs: FileSystem, path: Path): (String, Long) = {
    val digest = MessageDigest.getInstance("SHA-256")
    val stream = fs.open(path)
    try {
      val buffer = new Array[Byte](64 * 1024)
      var lines = 0L
      var n = stream.read(buffer)
      while (n >= 0) {
        digest.update(buffer, 0, n)
        var i = 0
        while (i < n) {
          if (buffer(i) == '\n'.toByte) lines += 1L
          i += 1
        }
        n = stream.read(buffer)
      }
      ("sha256:" + IdHash.hex(digest.digest()), lines)
    } finally stream.close()
  }
}
