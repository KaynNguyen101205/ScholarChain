package scholarchain.spark

import java.io.{
  BufferedInputStream,
  ByteArrayOutputStream,
  FileNotFoundException,
  FilterInputStream,
  InputStream
}
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}
import java.security.MessageDigest

import scala.util.control.NonFatal

import org.apache.hadoop.fs.{ChecksumException, ChecksumFileSystem, FileStatus, FileSystem, Path}
import org.apache.spark.SparkContext
import org.apache.spark.input.PortableDataStream
import org.apache.spark.rdd.RDD
import org.apache.spark.sql.SparkSession
import org.apache.spark.storage.StorageLevel

import scholarchain.domain._
import scholarchain.domain.WireValue.{WObject, WString}

/** The Spark reader of one published J09 graph export (`graph-export-manifest-v1`), mention level.
  *
  * Authority: docs/agent-runs/phase-04/phase-4j/12 section 8, as amended by 14 B-2.2, B-7 (b),
  * B-11, B-12 and B-14, 16 C-5 and C-6, and 19 S-3. Scala 2.12; it depends on `core212` only and on
  * no Hadoop-module class. The refusal codes are Spark-local (SP-7).
  *
  * WHAT IT MEASURES. Nothing: it validates and exposes the four tables. The graph it exposes is the
  * mention-level graph of human decision H-B: work nodes, mention nodes, one mention-to-work edge
  * per mention and mention-pair edges within one work, a disjoint union of per-work cliques. No row
  * names a researcher, and no measure here is a researcher, author or collaboration measure. Every
  * row keeps its upstream provenance (source record, upstream run ID, upstream policy) byte for
  * byte; the export run ID and export policy are in `ValidatedExport.manifest`.
  *
  * TRUST (H-C (7)). The trust anchor is the manifest itself, which is unsigned. The reader checks
  * the files against the manifest and the rows against each other; it does NOT recompute or verify
  * any table's `maskedDigest` (SP-5). A consistent rewrite of the data files together with the
  * manifest's file list, counts and digests is undetectable here. The reader cannot see the
  * Hadoop-local `run-outcome.json`, so a REVOCATION_FAILED run looks published (H-C (1)).
  *
  * NO COLLECT. The only driver-returning action is `count()`, and every Spark job the reader runs
  * is in the job group `JobGroupId` with a call site starting `count at` (16 C-5). Data files are
  * read only through `binaryFiles` on the explicit manifest-listed paths: no directory read, glob
  * or partition discovery. The driver itself reads only the manifest text and directory listings.
  *
  * ONE READ PER FILE. Each listed file is read once, by `decodeFile`, which frames and decodes its
  * rows and computes its byte count and SHA-256 over exactly the bytes it framed. The result is
  * persisted, and stages 3 to 6 all run on it, so the rows that pass are the rows of the hashed
  * bytes. A re-read (a lost cached block) recomputes and re-compares the digest, and a changed file
  * then fails the job instead of yielding rows (see `ValidatedExport`). The read is bounded (4K-0,
  * N-1): it obtains at most the listed byte count + 1 from the `FileSystem.open` stream, and a file
  * whose digest does not match the manifest contributes its digest and no row.
  *
  * Fail-closed, in this order; each stage runs only if every earlier stage passed, and the first
  * failure is the only result:
  *   1. NOT_PUBLISHED, AMBIGUOUS_COMPLETION, UNSUPPORTED_MANIFEST_SCHEMA, MANIFEST_MALFORMED (19
  *      S-3). Decoding includes the core validator, so the table set, record schemas, evidence
  *      class and level are part of MANIFEST_MALFORMED.
  *   2. Layout by name listing (14 B-7 (b)): MISSING_PARTITION, EXTRA_PARTITION, MISSING_FILE,
  *      UNLISTED_FILE, in that order.
  *   3. Every listed file's byte count and SHA-256, on executors, computed in the same read that
  *      decodes its rows: FILE_DIGEST_MISMATCH. It is decided before any stage-4 outcome.
  *   4. Every row decoded with the core codec of its table, in `mapPartitions`: ROW_DECODE_FAILED,
  *      ROW_PARTITION_MISMATCH, NOT_MENTION_LEVEL (14 B-12), in that order.
  *   5. Per-partition row counts and the isolated-mention and zero-author-work counts against the
  *      manifest, by a distributed join: COUNT_MISMATCH.
  *   6. Cross-table checks (12 section 8 step 6 and 14 B-14): CROSS_TABLE_MISMATCH.
  */
object GraphExportReader {

  /** The job group of every Spark job the reader runs. The caller's group is restored afterwards.
    */
  val JobGroupId: String = "scholarchain.graph-export-reader"

  /** The manifest is metadata read on the driver; a larger file is MANIFEST_MALFORMED. */
  val MaxManifestBytes: Int = 16 * 1024 * 1024

  /** J09's own record bound (`maxRecordBytes`, 12 section 5). A longer row is ROW_DECODE_FAILED. */
  val MaxRowBytes: Int = 8 * 1024 * 1024

  /** Names the export root may hold besides the table directories (14 B-7 (b)). They are never read
    * as data. `fixture-provenance.json` is the tracked fixtures' sidecar (14 B-7 (c)).
    */
  val PermittedRootFiles: Vector[String] =
    Vector(
      GraphExportManifest.FileName,
      "job-completion.json",
      "_SUCCESS",
      "fixture-provenance.json"
    )

  /** The root files whose Hadoop checksum sidecar `.<name>.crc` is permitted (14 B-7 (a)). */
  val ChecksummedRootFiles: Vector[String] =
    Vector(GraphExportManifest.FileName, "job-completion.json", "_SUCCESS")

  /** B-12: an ID-typed value beginning with one of these is not mention level. */
  val NonMentionIdPrefixes: Vector[String] = Vector("orcid:", "scr1:", "md1:", "ce1:", "ge1:")

  // Characters that Hadoop's comma-separated path list or glob syntax would interpret.
  private val PathMetacharacters: String = ",{}[]*?\\"

  sealed abstract class RefusalCode(val wire: String, val stage: Int)
      extends Product
      with Serializable

  object RefusalCode {
    case object NotPublished extends RefusalCode("NOT_PUBLISHED", 1)
    case object AmbiguousCompletion extends RefusalCode("AMBIGUOUS_COMPLETION", 1)
    case object UnsupportedManifestSchema extends RefusalCode("UNSUPPORTED_MANIFEST_SCHEMA", 1)
    case object ManifestMalformed extends RefusalCode("MANIFEST_MALFORMED", 1)
    case object MissingPartition extends RefusalCode("MISSING_PARTITION", 2)
    case object ExtraPartition extends RefusalCode("EXTRA_PARTITION", 2)
    case object MissingFile extends RefusalCode("MISSING_FILE", 2)
    case object UnlistedFile extends RefusalCode("UNLISTED_FILE", 2)
    case object FileDigestMismatch extends RefusalCode("FILE_DIGEST_MISMATCH", 3)
    case object RowDecodeFailed extends RefusalCode("ROW_DECODE_FAILED", 4)
    case object RowPartitionMismatch extends RefusalCode("ROW_PARTITION_MISMATCH", 4)
    case object NotMentionLevel extends RefusalCode("NOT_MENTION_LEVEL", 4)
    case object CountMismatch extends RefusalCode("COUNT_MISMATCH", 5)
    case object CrossTableMismatch extends RefusalCode("CROSS_TABLE_MISMATCH", 6)

    val values: Vector[RefusalCode] = Vector(
      NotPublished,
      AmbiguousCompletion,
      UnsupportedManifestSchema,
      ManifestMalformed,
      MissingPartition,
      ExtraPartition,
      MissingFile,
      UnlistedFile,
      FileDigestMismatch,
      RowDecodeFailed,
      RowPartitionMismatch,
      NotMentionLevel,
      CountMismatch,
      CrossTableMismatch
    )
  }

  /** A typed refusal. Callers and tests assert `code`; `detail` is for people only. */
  final case class Refusal(code: RefusalCode, detail: String)

  /** An export that passed every stage. The four handles are the decoded rows of the listed files,
    * persisted at MEMORY_AND_DISK during validation; the persisted rows are the rows of the bytes
    * whose byte count and SHA-256 stage 3 accepted.
    *
    * If a cached block is lost, or after `unpersist`, Spark recomputes it by re-reading the listed
    * files. Each re-read recomputes the file's byte count and SHA-256 in the same read and compares
    * them with the manifest entry captured at `open`. On any difference the task throws
    * `ListedFileChangedException`, so the job fails closed and no row of the changed file is
    * yielded. Only the byte count and SHA-256 comparison is repeated on a re-read; the row, count
    * and cross-table checks are not re-run, which relies on SHA-256: bytes that match decode to the
    * validated rows. A manifest edited after `open` has no effect.
    */
  final class ValidatedExport private[GraphExportReader] (
      val exportRoot: Path,
      val manifest: GraphExportManifest,
      val works: RDD[WorkRecord],
      val authorships: RDD[AuthorshipRecord],
      val teams: RDD[PublicationTeam],
      val pairs: RDD[CoauthorPairCandidate],
      decoded: RDD[Element]
  ) {

    /** Releases the cached rows. The handles stay usable and recompute from the files. */
    def unpersist(): Unit = {
      decoded.unpersist(blocking = false)
      ()
    }
  }

  /** Thrown inside a task when a listed file re-read after validation no longer has the byte count
    * and SHA-256 of its manifest entry. It fails the job; it is never a refusal.
    */
  final class ListedFileChangedException(val path: String)
      extends IllegalStateException(
        "listed file changed after validation (byte count or SHA-256 differs from the manifest): " +
          path
      )

  // Row outcomes of stage 4.
  private[spark] val Ok: Int = 0
  private[spark] val DecodeFailed: Int = 1
  private[spark] val PartitionMismatch: Int = 2
  private[spark] val NotMention: Int = 3

  /** One element of the single read: a file's digest result or one of its lines. */
  private[spark] sealed abstract class Element extends Product with Serializable

  /** The byte count and SHA-256 of exactly the bytes `decodeFile` framed, and whether both equal
    * the manifest entry captured at `open`. It precedes the file's rows in its partition.
    */
  private[spark] final case class FileDigest(
      path: String,
      bytes: Long,
      sha256: String,
      matches: Boolean
  ) extends Element

  /** One line of one listed file after stage 4. */
  private[spark] sealed abstract class Row extends Element {
    def table: String
    def partition: String
    def outcome: Int
  }

  private[spark] final case class FailedRow(table: String, partition: String, outcome: Int)
      extends Row

  private[spark] final case class WorkRow(partition: String, record: WorkRecord) extends Row {
    def table: String = ExportTable.Works.wire
    def outcome: Int = Ok
  }

  private[spark] final case class AuthorshipRow(partition: String, record: AuthorshipRecord)
      extends Row {
    def table: String = ExportTable.Authorships.wire
    def outcome: Int = Ok
  }

  private[spark] final case class TeamRow(partition: String, record: PublicationTeam) extends Row {
    def table: String = ExportTable.Teams.wire
    def outcome: Int = Ok
  }

  private[spark] final case class PairRow(partition: String, record: CoauthorPairCandidate)
      extends Row {
    def table: String = ExportTable.Pairs.wire
    def outcome: Int = Ok
  }

  private def refuse(code: RefusalCode, detail: String): Left[Refusal, Nothing] =
    Left(Refusal(code, detail))

  /** Opens and validates the export at `exportRoot`. Every refusal of stages 1 to 6 is the Left.
    *
    * It throws instead of returning a Left, failing closed, in these cases:
    *   - IllegalArgumentException, before any read, for a root whose path holds a character that
    *     Hadoop's input-path list or glob syntax would interpret (`, { } [ ] * ? \`), because the
    *     pinned read API cannot then name the listed files exactly (A5);
    *   - any I/O or Spark failure other than a part file's Hadoop checksum error, which is
    *     FILE_DIGEST_MISMATCH. That includes a manifest whose `.crc` sidecar disagrees with it, an
    *     unreadable directory, and a listed file that vanishes between stage 2 and stage 3 (A6);
    *   - ListedFileChangedException, inside a failed Spark job, when a listed file changes between
    *     the stage-3 read and a later recompute of an evicted block during validation.
    */
  def open(spark: SparkSession, exportRoot: Path): Either[Refusal, ValidatedExport] = {
    val sc = spark.sparkContext
    val fs = exportRoot.getFileSystem(sc.hadoopConfiguration)
    val root = fs.makeQualified(exportRoot)
    val rootText = root.toUri.getPath
    require(
      !rootText.exists(c => PathMetacharacters.indexOf(c) >= 0),
      "the export root path holds a Hadoop path-list or glob character: " + rootText
    )
    val previous =
      Vector("spark.jobGroup.id", "spark.job.description", "spark.job.interruptOnCancel")
        .map(key => key -> sc.getLocalProperty(key))
    sc.setJobGroup(JobGroupId, "GraphExportReader.open", interruptOnCancel = false)
    try run(sc, fs, root)
    finally previous.foreach { case (key, value) => sc.setLocalProperty(key, value) }
  }

  private def run(
      sc: SparkContext,
      fs: FileSystem,
      root: Path
  ): Either[Refusal, ValidatedExport] =
    for {
      manifest <- stage1(fs, root)
      _ <- stage2(fs, root, manifest)
      validated <- stagesThreeToSix(sc, root, manifest)
    } yield validated

  // ---------------------------------------------------------------------------------------------
  // Stage 1: publication state and the manifest, on the driver (19 S-3).

  private def lister(fs: FileSystem): FileSystem =
    fs match {
      case checksummed: ChecksumFileSystem => checksummed.getRawFileSystem
      case other                           => other
    }

  private def statusOf(fs: FileSystem, path: Path): Option[FileStatus] =
    try Some(fs.getFileStatus(path))
    catch { case _: FileNotFoundException => None }

  private def listing(fs: FileSystem, dir: Path): Vector[FileStatus] =
    lister(fs).listStatus(dir).toVector

  private def isPendingOrRevoked(name: String): Boolean =
    name.startsWith("_") && (name.endsWith(".tmp") || name.endsWith(".revoked"))

  private def stage1(fs: FileSystem, root: Path): Either[Refusal, GraphExportManifest] = {
    val manifestPath = new Path(root, GraphExportManifest.FileName)
    statusOf(fs, root) match {
      case Some(status) if status.isDirectory =>
        statusOf(fs, manifestPath) match {
          case None =>
            refuse(RefusalCode.NotPublished, "no " + GraphExportManifest.FileName + " at the root")
          case Some(manifestStatus) =>
            val pending = listing(fs, root).map(_.getPath.getName).filter(isPendingOrRevoked)
            if (pending.nonEmpty)
              refuse(
                RefusalCode.AmbiguousCompletion,
                "the final manifest sits beside " + pending.sorted.mkString(", ")
              )
            else if (!manifestStatus.isFile)
              refuse(RefusalCode.ManifestMalformed, "the manifest name is not a regular file")
            else if (manifestStatus.getLen > MaxManifestBytes)
              refuse(RefusalCode.ManifestMalformed, "the manifest exceeds " + MaxManifestBytes)
            else decodeManifest(readManifest(fs, manifestPath))
        }
      case _ => refuse(RefusalCode.NotPublished, "the export root is not a directory")
    }
  }

  private def readManifest(fs: FileSystem, path: Path): Option[String] = {
    val in = fs.open(path)
    try {
      val bytes = new ByteArrayOutputStream()
      val buffer = new Array[Byte](1 << 16)
      var n = in.read(buffer)
      while (n >= 0 && bytes.size() <= MaxManifestBytes) {
        bytes.write(buffer, 0, n)
        n = in.read(buffer)
      }
      if (bytes.size() > MaxManifestBytes) None else strictUtf8(bytes.toByteArray)
    } finally in.close()
  }

  private def decodeManifest(text: Option[String]): Either[Refusal, GraphExportManifest] =
    text match {
      case None => refuse(RefusalCode.ManifestMalformed, "the manifest is not UTF-8 or too large")
      case Some(t) =>
        WireJson.parse(t) match {
          case Left(errors) =>
            refuse(RefusalCode.ManifestMalformed, "not JSON: " + errors.mkString("; "))
          case Right(tree) =>
            val version = tree match {
              case WObject(fields) =>
                fields.find(_._1 == "schemaVersion").map(_._2) match {
                  case Some(WString(v)) => Some(v)
                  case _                => None
                }
              case _ => None
            }
            version match {
              case Some(v) if v != GraphExportManifest.schemaVersion =>
                refuse(RefusalCode.UnsupportedManifestSchema, "schemaVersion " + v)
              case _ =>
                GraphExportManifest.decode(tree) match {
                  case Left(errors) =>
                    refuse(RefusalCode.ManifestMalformed, errors.mkString("; "))
                  case Right(manifest) => Right(manifest)
                }
            }
        }
    }

  // ---------------------------------------------------------------------------------------------
  // Stage 2: the layout, by listing names only (14 B-7 (b)). No data file is opened.

  private def stage2(
      fs: FileSystem,
      root: Path,
      manifest: GraphExportManifest
  ): Either[Refusal, Unit] = {
    val tables = manifest.content.tables
    val expected: Map[String, Vector[String]] =
      tables.map(t => t.name.wire -> t.partitions.map(_.value)).toMap
    val listedNames: Map[(String, String), Set[String]] =
      manifest.run.files
        .groupBy(f => (f.table.wire, f.partitionValue))
        .map { case (key, files) => key -> files.map(f => f.path.split("/")(2)).toSet }

    val rootEntries = listing(fs, root)
    val tableDirs: Map[String, Vector[FileStatus]] =
      rootEntries
        .filter(s => s.isDirectory && expected.contains(s.getPath.getName))
        .map(s => s.getPath.getName -> listing(fs, s.getPath))
        .toMap
    def partitionDir(table: String, label: String): Option[FileStatus] =
      tableDirs
        .getOrElse(table, Vector.empty)
        .find(s => s.isDirectory && s.getPath.getName == GraphExportPartitions.Column + "=" + label)
    val partitionEntries: Map[(String, String), Vector[FileStatus]] =
      (for {
        t <- tables
        label <- t.partitions.map(_.value)
        dir <- partitionDir(t.name.wire, label).toVector
      } yield (t.name.wire, label) -> listing(fs, dir.getPath)).toMap

    val missingPartition =
      for {
        t <- tables
        label <- t.partitions.map(_.value)
        if !partitionEntries.contains((t.name.wire, label))
      } yield t.name.wire + "/year=" + label
    val yearPrefix = GraphExportPartitions.Column + "="
    val extraPartition =
      for {
        (table, entries) <- tableDirs.toVector
        entry <- entries
        name = entry.getPath.getName
        if entry.isDirectory && name.startsWith(yearPrefix)
        label = name.substring(yearPrefix.length)
        if GraphExportPartitions.isValidLabel(label) && !expected(table).contains(label)
      } yield table + "/" + name
    val missingFile =
      manifest.run.files.filterNot { f =>
        partitionEntries
          .getOrElse((f.table.wire, f.partitionValue), Vector.empty)
          .exists(s => s.isFile && s.getPath.getName == f.path.split("/")(2))
      }

    val presentRootFiles = rootEntries.filter(_.isFile).map(_.getPath.getName).toSet
    def rootAllowed(s: FileStatus): Boolean = {
      val name = s.getPath.getName
      if (s.isDirectory) expected.get(name).exists(_.nonEmpty)
      else
        PermittedRootFiles.contains(name) ||
        ChecksummedRootFiles.exists(base =>
          name == "." + base + ".crc" && presentRootFiles.contains(base)
        )
    }
    val unlistedRoot = rootEntries.filterNot(rootAllowed).map(_.getPath.getName)
    val unlistedTable =
      for {
        (table, entries) <- tableDirs.toVector
        entry <- entries
        name = entry.getPath.getName
        if !(entry.isDirectory && name.startsWith(yearPrefix) &&
          expected(table).contains(name.substring(yearPrefix.length)))
      } yield table + "/" + name
    val unlistedPartition =
      for {
        ((table, label), entries) <- partitionEntries.toVector
        entry <- entries
        name = entry.getPath.getName
        names = listedNames.getOrElse((table, label), Set.empty[String])
        if !(entry.isFile && (names.contains(name) || names.exists(n => name == "." + n + ".crc")))
      } yield table + "/year=" + label + "/" + name

    def joined(found: Vector[String]): String = found.sorted.mkString(", ")
    if (missingPartition.nonEmpty) refuse(RefusalCode.MissingPartition, joined(missingPartition))
    else if (extraPartition.nonEmpty) refuse(RefusalCode.ExtraPartition, joined(extraPartition))
    else if (missingFile.nonEmpty) refuse(RefusalCode.MissingFile, joined(missingFile.map(_.path)))
    else {
      val unlisted = unlistedRoot ++ unlistedTable ++ unlistedPartition
      if (unlisted.nonEmpty) refuse(RefusalCode.UnlistedFile, joined(unlisted)) else Right(())
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Stage 3: bytes and SHA-256 of every listed file, on executors, from the single read.

  private def listedPaths(root: Path, manifest: GraphExportManifest): String =
    manifest.run.files.map(f => new Path(root, f.path).toString).mkString(",")

  private def slices(n: Int): Int = if (n < 1) 1 else if (n > 64) 64 else n

  // The full outer join also refuses a listed file that the read did not return.
  private def stage3(
      sc: SparkContext,
      manifest: GraphExportManifest,
      decoded: RDD[Element]
  ): Either[Refusal, Unit] = {
    val files = manifest.run.files
    if (files.size == 0) Right(())
    else {
      val expected = sc.parallelize(
        files.map(f => (f.path, (f.bytes, f.sha256))),
        slices(sc.defaultParallelism)
      )
      val actual = decoded.flatMap {
        case d: FileDigest => Iterator.single((d.path, (d.bytes, d.sha256)))
        case _             => Iterator.empty
      }
      val mismatches = expected
        .fullOuterJoin(actual)
        .filter { case (_, (e, a)) => e != a }
        .count()
      if (mismatches > 0L)
        refuse(RefusalCode.FileDigestMismatch, mismatches + " listed file(s) differ")
      else Right(())
    }
  }

  private[spark] def relativePath(rootText: String, key: String): String = {
    val path = new Path(key).toUri.getPath
    val prefix = rootText.stripSuffix("/") + "/"
    if (path.startsWith(prefix)) path.substring(prefix.length) else key
  }

  /** Counts and hashes every byte read through it. `skip` is refused so no byte can bypass it. */
  private[spark] final class DigestingStream(in: InputStream) extends FilterInputStream(in) {
    private val sha = MessageDigest.getInstance("SHA-256")
    private var total = 0L

    override def read(): Int = {
      val b = super.read()
      if (b >= 0) {
        sha.update(b.toByte)
        total += 1L
      }
      b
    }

    override def read(buffer: Array[Byte], offset: Int, length: Int): Int = {
      val n = super.read(buffer, offset, length)
      if (n > 0) {
        sha.update(buffer, offset, n)
        total += n.toLong
      }
      n
    }

    override def skip(n: Long): Long = throw new UnsupportedOperationException("skip")
    override def markSupported(): Boolean = false

    def bytes: Long = total

    /** Call once, after end of stream. */
    def sha256(): String = "sha256:" + IdHash.hex(sha.digest())
  }

  /** How many bytes `decodeFile` may obtain from a listed file of `bytes` listed bytes: one more
    * than listed, so that a longer file is seen to be longer, saturating instead of overflowing
    * (4K-0, K-N1; 04 A-6 (b)).
    */
  private[spark] def readAllowance(bytes: Long): Long =
    if (bytes < 0L) 0L else if (bytes == Long.MaxValue) Long.MaxValue else bytes + 1L

  /** Delivers at most `allowance` bytes of `in`, then end of stream (4K-0, N-1). It never asks `in`
    * for more than the remaining allowance, so a file longer than listed is read no further than
    * listed + 1 bytes at the `FileSystem.open` stream. `skip`, `mark` and `reset` are refused or
    * inert so that no byte can bypass the count above it.
    */
  private[spark] final class BoundedStream(in: InputStream, allowance: Long)
      extends FilterInputStream(in) {
    require(allowance >= 0L, "negative allowance")
    private var remaining = allowance

    override def read(): Int =
      if (remaining <= 0L) -1
      else {
        val b = in.read()
        if (b >= 0) remaining -= 1L
        b
      }

    override def read(buffer: Array[Byte]): Int = read(buffer, 0, buffer.length)

    override def read(buffer: Array[Byte], offset: Int, length: Int): Int =
      if (offset < 0 || length < 0 || length > buffer.length - offset)
        throw new IndexOutOfBoundsException("offset " + offset + ", length " + length)
      else if (length == 0) 0
      else if (remaining <= 0L) -1
      else {
        val n = in.read(buffer, offset, math.min(length.toLong, remaining).toInt)
        if (n > 0) remaining -= n.toLong
        n
      }

    override def available(): Int = math.min(in.available().toLong, remaining).toInt

    override def skip(n: Long): Long = throw new UnsupportedOperationException("skip")
    override def markSupported(): Boolean = false
    override def mark(readLimit: Int): Unit = ()
    override def reset(): Unit = throw new java.io.IOException("reset is not supported")
  }

  /** The digest value of a part file whose Hadoop checksum sidecar disagrees with its bytes. No
    * manifest entry can hold it.
    */
  private[spark] val ChecksumSidecarMismatch: String = "checksum sidecar mismatch"

  // ---------------------------------------------------------------------------------------------
  // Stage 4: rows, decoded with the core212 codecs on executors.

  private[spark] def strictUtf8(bytes: Array[Byte]): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString
      )
    catch { case _: CharacterCodingException => None }

  /** LF-framed lines, each strictly UTF-8. None marks a line that is not UTF-8, is longer than
    * `maxLineBytes`, or is a final segment with no LF.
    */
  private[spark] def framedLines(in: InputStream, maxLineBytes: Int): Vector[Option[String]] = {
    val out = Vector.newBuilder[Option[String]]
    val buffered = new BufferedInputStream(in, 1 << 16)
    val line = new ByteArrayOutputStream()
    var oversize = false
    var b = buffered.read()
    while (b >= 0) {
      if (b == '\n'.toInt) {
        out += (if (oversize) None else strictUtf8(line.toByteArray))
        line.reset()
        oversize = false
      } else if (line.size() >= maxLineBytes) oversize = true
      else line.write(b)
      b = buffered.read()
    }
    if (line.size() > 0 || oversize) out += None
    out.result()
  }

  private def idIsMentionLevel(value: String): Boolean =
    !NonMentionIdPrefixes.exists(prefix => value.startsWith(prefix))

  private[spark] def workIsMentionLevel(w: WorkRecord): Boolean =
    idIsMentionLevel(w.workId.value) &&
      w.venueId.forall(v => idIsMentionLevel(v.value)) &&
      w.authors.forall(a =>
        idIsMentionLevel(a.mentionId.value) && idIsMentionLevel(a.workId.value) &&
          !a.sourceAuthorIds.exists(_.startsWith("orcid:"))
      )

  private[spark] def authorshipIsMentionLevel(a: AuthorshipRecord): Boolean =
    !a.researcherId.isDefined && !a.resolution.isDefined && !a.confidence.isDefined &&
      idIsMentionLevel(a.workId.value) && idIsMentionLevel(a.mentionId.value)

  private[spark] def teamIsMentionLevel(t: PublicationTeam): Boolean =
    idIsMentionLevel(t.workId.value) && t.mentionIds.forall(m => idIsMentionLevel(m.value))

  private[spark] def pairIsMentionLevel(p: CoauthorPairCandidate): Boolean =
    idIsMentionLevel(p.mentionIdA.value) && idIsMentionLevel(p.mentionIdB.value) &&
      idIsMentionLevel(p.workId.value)

  /** The partition label of a year, or a value no directory can carry. */
  private[spark] def labelOf(year: Option[Int]): String =
    GraphExportPartitions.label(year) match {
      case Right(label) => label
      case Left(_)      => "<invalid year>"
    }

  // Decode, require the canonical encoding (the line is exactly what the codec writes), then the
  // partition, then mention level.
  private def checked[T](
      codec: WireCodec[T],
      line: String,
      partition: String,
      year: T => Option[Int],
      mentionLevel: T => Boolean
  ): Either[Int, T] = {
    val decoded =
      try codec.read(line)
      catch { case NonFatal(_) => Left(Vector.empty) }
    decoded match {
      case Left(_)  => Left(DecodeFailed)
      case Right(v) =>
        if (codec.write(v) != line) Left(DecodeFailed)
        else if (labelOf(year(v)) != partition) Left(PartitionMismatch)
        else if (!mentionLevel(v)) Left(NotMention)
        else Right(v)
    }
  }

  private[spark] def decodeLine(table: ExportTable, partition: String, line: String): Row = {
    def failed(outcome: Int): Row = FailedRow(table.wire, partition, outcome)
    table match {
      case ExportTable.Works =>
        checked[WorkRecord](WorkRecord, line, partition, _.year, workIsMentionLevel) match {
          case Right(v) => WorkRow(partition, v)
          case Left(o)  => failed(o)
        }
      case ExportTable.Authorships =>
        checked[AuthorshipRecord](
          AuthorshipRecord,
          line,
          partition,
          _.year,
          authorshipIsMentionLevel
        ) match {
          case Right(v) => AuthorshipRow(partition, v)
          case Left(o)  => failed(o)
        }
      case ExportTable.Teams =>
        checked[PublicationTeam](
          PublicationTeam,
          line,
          partition,
          _.year,
          teamIsMentionLevel
        ) match {
          case Right(v) => TeamRow(partition, v)
          case Left(o)  => failed(o)
        }
      case ExportTable.Pairs =>
        checked[CoauthorPairCandidate](
          CoauthorPairCandidate,
          line,
          partition,
          _.year,
          pairIsMentionLevel
        ) match {
          case Right(v) => PairRow(partition, v)
          case Left(o)  => failed(o)
        }
    }
  }

  /** The single read of one listed file. It frames the file into LF lines while counting and
    * hashing the same bytes, then emits the file's `FileDigest` first and, only if that digest
    * equals the manifest entry, its decoded rows after it. `expected` is the manifest's (bytes,
    * sha256) per relative path, captured at `open`.
    *
    * The read is bounded (4K-0, N-1): at most `readAllowance(bytes)` bytes are obtained from the
    * `FileSystem.open` stream, and 0 for a path with no expected entry. A file longer than listed
    * therefore yields a digest over listed + 1 bytes, which cannot match. A file whose digest does
    * not match yields its `FileDigest` alone and no row; stage 3 refuses it before anything
    * consumes rows, so refusal codes and their order are unchanged. A Hadoop checksum sidecar that
    * disagrees with the bytes (ChecksumException) gives a digest no manifest entry can hold and no
    * row. Every other exception propagates and fails the job.
    */
  private[spark] def decodeFile(
      rootText: String,
      expected: Map[String, (Long, String)],
      key: String,
      stream: PortableDataStream
  ): Vector[Element] = {
    val rel = relativePath(rootText, key)
    val segments = rel.split("/", -1).toVector
    val yearPrefix = GraphExportPartitions.Column + "="
    val table =
      if (segments.size == 3 && segments(1).startsWith(yearPrefix))
        ExportTable.values.find(_.wire == segments(0))
      else None
    val allowance = expected.get(rel) match {
      case Some((bytes, _)) => readAllowance(bytes)
      case None             => 0L
    }
    val read: Option[(Long, String, Vector[Option[String]])] =
      try {
        val in = new DigestingStream(new BoundedStream(stream.open(), allowance))
        try {
          val lines = framedLines(in, MaxRowBytes)
          Some((in.bytes, in.sha256(), lines))
        } finally in.close()
      } catch {
        case _: ChecksumException => None
      }
    read match {
      case None                      => Vector(FileDigest(rel, -1L, ChecksumSidecarMismatch, false))
      case Some((bytes, sha, lines)) =>
        val matches = expected.get(rel).contains((bytes, sha))
        val digest = FileDigest(rel, bytes, sha, matches)
        if (!matches) Vector(digest)
        else {
          val rows: Vector[Row] = table match {
            case None    => Vector(FailedRow("<unknown>", "<unknown>", DecodeFailed))
            case Some(t) =>
              val partition = segments(1).substring(yearPrefix.length)
              lines.map {
                case Some(line) => decodeLine(t, partition, line)
                case None       => FailedRow(t.wire, partition, DecodeFailed)
              }
          }
          digest +: rows
        }
    }
  }

  /** The single read of every listed file (not yet persisted). */
  private[spark] def readFiles(
      sc: SparkContext,
      root: Path,
      manifest: GraphExportManifest
  ): RDD[Element] = {
    val rootText = root.toUri.getPath
    val expected: Map[String, (Long, String)] =
      manifest.run.files.map(f => f.path -> ((f.bytes, f.sha256))).toMap
    if (manifest.run.files.size == 0) sc.emptyRDD[Element]
    else
      sc.binaryFiles(listedPaths(root, manifest), sc.defaultMinPartitions)
        .mapPartitions(_.flatMap { case (key, stream) =>
          decodeFile(rootText, expected, key, stream)
        })
  }

  /** The rows of the single read, guarded: a file whose digest differs from the manifest throws
    * when its `FileDigest` is reached; `decodeFile` emits no row for such a file. During validation
    * stage 3 has already refused such a file, so the guard can fire only on a re-read.
    */
  private[spark] def verified(decoded: RDD[Element]): RDD[Row] =
    decoded.flatMap {
      case d: FileDigest =>
        if (d.matches) Iterator.empty else throw new ListedFileChangedException(d.path)
      case r: Row => Iterator.single(r)
    }

  /** The four typed handles over guarded rows. */
  private[spark] final case class Handles(
      works: RDD[WorkRecord],
      authorships: RDD[AuthorshipRecord],
      teams: RDD[PublicationTeam],
      pairs: RDD[CoauthorPairCandidate]
  )

  private[spark] def handlesOf(rows: RDD[Row]): Handles =
    Handles(
      rows.flatMap {
        case WorkRow(_, w) => Iterator.single(w)
        case _             => Iterator.empty
      },
      rows.flatMap {
        case AuthorshipRow(_, a) => Iterator.single(a)
        case _                   => Iterator.empty
      },
      rows.flatMap {
        case TeamRow(_, t) => Iterator.single(t)
        case _             => Iterator.empty
      },
      rows.flatMap {
        case PairRow(_, p) => Iterator.single(p)
        case _             => Iterator.empty
      }
    )

  private def stagesThreeToSix(
      sc: SparkContext,
      root: Path,
      manifest: GraphExportManifest
  ): Either[Refusal, ValidatedExport] = {
    val decoded = readFiles(sc, root, manifest)
    decoded.persist(StorageLevel.MEMORY_AND_DISK)
    val rows = verified(decoded)
    val h = handlesOf(rows)

    val result = for {
      _ <- stage3(sc, manifest, decoded)
      _ <- stage4(rows)
      _ <- stage5(sc, manifest, rows, h.works, h.authorships, h.pairs)
      _ <- stage6(h)
    } yield new ValidatedExport(root, manifest, h.works, h.authorships, h.teams, h.pairs, decoded)
    result match {
      case Left(_) =>
        decoded.unpersist(blocking = false)
        result
      case Right(_) => result
    }
  }

  private def stage4(rows: RDD[Row]): Either[Refusal, Unit] = {
    val decodeFailures = rows.filter(_.outcome == DecodeFailed).count()
    if (decodeFailures > 0L)
      refuse(RefusalCode.RowDecodeFailed, decodeFailures + " row(s) do not decode canonically")
    else {
      val partitionMismatches = rows.filter(_.outcome == PartitionMismatch).count()
      if (partitionMismatches > 0L)
        refuse(
          RefusalCode.RowPartitionMismatch,
          partitionMismatches + " row(s) have a year that differs from their directory"
        )
      else {
        val notMention = rows.filter(_.outcome == NotMention).count()
        if (notMention > 0L)
          refuse(RefusalCode.NotMentionLevel, notMention + " row(s) are not mention level")
        else Right(())
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Stage 5: counts against the manifest, by a distributed full outer join. Only a Long returns.

  private val ContentKey = "#content"

  private def stage5(
      sc: SparkContext,
      manifest: GraphExportManifest,
      rows: RDD[Row],
      works: RDD[WorkRecord],
      authorships: RDD[AuthorshipRecord],
      pairs: RDD[CoauthorPairCandidate]
  ): Either[Refusal, Unit] = {
    val content = manifest.content
    // Per-partition counts imply every table total, because the validated manifest's partition
    // counts sum to each table's rowCount and its six graph counts are tied to those rowCounts.
    // isolatedMentionCount and zeroAuthorWorkCount are not tied by the validator, so they are
    // reconciled here.
    val expected: Vector[((String, String), Long)] =
      content.tables.flatMap(t => t.partitions.map(p => ((t.name.wire, p.value), p.rowCount))) ++
        Vector(
          ((ContentKey, "isolatedMentionCount"), content.isolatedMentionCount),
          ((ContentKey, "zeroAuthorWorkCount"), content.zeroAuthorWorkCount)
        )
    val rowCounts = rows.map(r => ((r.table, r.partition), 1L))
    // A mention is isolated when its pair-degree is 0.
    val endpoints = pairs.flatMap(p => Iterator((p.mentionIdA.value, ()), (p.mentionIdB.value, ())))
    val isolated = authorships
      .map(a => (a.mentionId.value, ()))
      .subtractByKey(endpoints)
      .map(_ => ((ContentKey, "isolatedMentionCount"), 1L))
    val zeroAuthor = works
      .filter(w => w.authors.size == 0)
      .map(_ => ((ContentKey, "zeroAuthorWorkCount"), 1L))
    val actual = rowCounts.union(isolated).union(zeroAuthor).reduceByKey(_ + _)
    val mismatches = sc
      .parallelize(expected, slices(sc.defaultParallelism))
      .fullOuterJoin(actual)
      .filter { case (_, (e, a)) => e.getOrElse(0L) != a.getOrElse(0L) }
      .count()
    if (mismatches > 0L)
      refuse(RefusalCode.CountMismatch, mismatches + " count(s) differ from the manifest")
    else Right(())
  }

  // ---------------------------------------------------------------------------------------------
  // Stage 6: cross-table checks. Each is one count() that must be 0.

  private def bothWays[T](a: RDD[T], b: RDD[T]): RDD[T] = a.subtract(b).union(b.subtract(a))

  /** The pairs a team implies: every i < j, endpoints in canonical unsigned UTF-8 order. */
  private[spark] def pairsOf(t: PublicationTeam): Vector[(String, String, String, Int, Int, Int)] =
    for {
      i <- t.mentionIds.indices.toVector
      j <- (i + 1) until t.mentionIds.size
    } yield {
      val x = t.mentionIds(i).value
      val y = t.mentionIds(j).value
      if (UnsignedUtf8.compare(x, y) < 0) (x, y, t.workId.value, i, j, t.teamSize)
      else (y, x, t.workId.value, j, i, t.teamSize)
    }

  private[spark] val MultiplicityCheck: String = "distinct keys and row counts (multiplicity 1)"

  private[spark] val YearCheck: String = "per-work year across works, teams, authorships and pairs"

  /** The six stage-6 checks, in order; each is one count() that must be 0. */
  private[spark] def crossTableChecks(h: Handles): Vector[(String, () => Long)] = {
    val works = h.works
    val authorships = h.authorships
    val teams = h.teams
    val pairs = h.pairs
    val workIds = works.map(_.workId.value)
    val teamIds = teams.map(_.workId.value)
    val workTriples =
      works.flatMap(w => w.authors.map(a => (w.workId.value, a.position, a.mentionId.value)))
    val teamTriples =
      teams.flatMap(t => t.mentionIds.indices.map(i => (t.workId.value, i, t.mentionIds(i).value)))
    val authorshipTriples = authorships.map(a => (a.workId.value, a.position, a.mentionId.value))
    val pairTuples = pairs.map(p =>
      (p.mentionIdA.value, p.mentionIdB.value, p.workId.value, p.positionA, p.positionB, p.teamSize)
    )
    val keys = workIds
      .map(k => ("works", k))
      .union(teamIds.map(k => ("teams", k)))
      .union(authorships.map(a => ("authorships", a.mentionId.value)))
      .union(pairs.map(p => ("pairs", p.mentionIdA.value + " " + p.mentionIdB.value)))
      .union(works.flatMap(w => w.authors.map(a => ("works.authors", a.mentionId.value))))
      .union(teams.flatMap(t => t.mentionIds.map(m => ("teams.mentionIds", m.value))))
    val workYears = works.map(w => (w.workId.value, labelOf(w.year)))
    val teamYears = teams.map(t => (t.workId.value, labelOf(t.year)))
    val otherYears = teamYears
      .union(authorships.map(a => (a.workId.value, labelOf(a.year))))
      .union(pairs.map(p => (p.workId.value, labelOf(p.year))))

    Vector(
      "works and teams workId sets" -> (() => bothWays(workIds, teamIds).count()),
      "works.authors and teams.mentionIds (workId, position, mentionId)" ->
        (() => bothWays(workTriples, teamTriples).count()),
      "teams.mentionIds and authorships (workId, position, mentionId)" ->
        (() => bothWays(teamTriples, authorshipTriples).count()),
      "pairs re-derived from teams and the pairs table" ->
        (() => bothWays(teams.flatMap(pairsOf), pairTuples).count()),
      MultiplicityCheck ->
        (() => keys.map(k => (k, 1L)).reduceByKey(_ + _).filter(_._2 > 1L).count()),
      YearCheck ->
        (() =>
          otherYears.subtract(workYears).union(workYears.subtract(teamYears)).distinct().count()
        )
    )
  }

  private def stage6(h: Handles): Either[Refusal, Unit] =
    crossTableChecks(h).foldLeft[Either[Refusal, Unit]](Right(())) { case (acc, (name, check)) =>
      acc.flatMap { _ =>
        val n = check()
        if (n > 0L) refuse(RefusalCode.CrossTableMismatch, name + ": " + n + " difference(s)")
        else Right(())
      }
    }
}
