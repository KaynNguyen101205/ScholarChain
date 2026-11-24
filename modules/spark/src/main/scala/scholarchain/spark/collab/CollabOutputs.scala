package scholarchain.spark.collab

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import scala.collection.mutable.ArrayBuffer

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{ChecksumFileSystem, FileSystem, Path}
import org.apache.spark.sql.{DataFrame, Row, SparkSession}
import org.apache.spark.sql.functions.{col, lit, sum}
import org.apache.spark.sql.types.StructType

import scholarchain.domain.{IdHash, WireJson, WireValue}
import scholarchain.domain.WireValue._

/** Writes a built graph run: partitioned Parquet tables, readback checks, per-file digests, then
  * the run manifest LAST. A run directory is never overwritten.
  *
  * Layout: `<out>/run=<graphRunId>/<table>/[window=<start>-<end>/]part-*.parquet` and
  * `<out>/run=<graphRunId>/collab-graph-run-manifest.json`. Spark names part files with a write
  * UUID, so file names differ between reruns; table content is compared semantically.
  *
  * Driver actions: `count()`, plus the `collect` of the small per-file digest list (path, bytes,
  * SHA-256), computed on executors in the job group `DigestJobGroupId`: two passes in `write`
  * (before and after the verified readback) and two in `readVerified` (before and after
  * materialization). `readVerified` also merges the Parquet footers' schemas (metadata only).
  */
object CollabOutputs {

  val ManifestFileName: String = "collab-graph-run-manifest.json"

  /** The revision this writer publishes: `collab-graph-run-manifest-v1`, a Spark-local DRAFT
    * (SP-7). It is v0 plus `inputs.mapping.contentOrigin` and `inputs.mapping.contentSha256` (see
    * `MappingContent`), with the publishing rule that a TSV_FILE mapping carries a well-formed
    * digest. Every other field keeps its v0 meaning.
    */
  val ManifestSchemaVersion: String = "collab-graph-run-manifest-v1"

  /** The historical revision. `readVerified` reads it under its original rules, unchanged; it has
    * no mapping content digest, and none is invented (`inspectMappingContent` reports
    * UNAVAILABLE_FOR_BYTE_VERIFICATION).
    */
  val ManifestSchemaVersionV0: String = "collab-graph-run-manifest-v0"

  /** SP-PROJ-1, a Spark-local DRAFT: v1 plus `inputs.mapping.projection`, the
    * `ResolutionMappingProjection` rule (`dblp-source-projection-v0`) and its counts
    * (`ResolutionMappingProjection.manifestBlock`). The writer publishes it exactly when the
    * mapping carries a projection (a projected `ResolutionMappingSource`); every other run is
    * published as v1, byte-for-byte as before. Compatibility: `readVerified` reads v0 under its
    * original rules, v1 under the v1 rules, and v2 under the v1 rules plus the projection rule
    * (`ResolutionMappingProjection.manifestProblem`); `inspectMappingContent` reads v2 as v1.
    *
    * SP-PROJ-2 changed this DRAFT revision's field set before any publication or acceptance: the
    * projection block now also records `export` (`exportRunId`, `manifestSha256` of the J09 export
    * projected onto), checked at write and read. `readVerified` also refuses a projection block
    * under any other `schemaVersion`, and a block whose exclusions contradict its declared sources.
    */
  val ManifestSchemaVersionV2: String = "collab-graph-run-manifest-v2"

  /** SP-G4-1, a Spark-local DRAFT: v2's fields plus the top-level `incompleteWorkPolicy` block
    * (`G4Manifest`). Published exactly when the run's policy is G4-RESOLVED-PAIRS-v0. Named
    * `-v3-g4` because the bare `-v3` literal is pinned as an unknown revision by an existing test.
    */
  val ManifestSchemaVersionV3G4: String = "collab-graph-run-manifest-v3-g4"

  /** The revision a result is published under: v2 with a projection, v1 otherwise. */
  def revisionOf(mapping: MappingProvenance): String =
    if (mapping.projection.isDefined) ManifestSchemaVersionV2 else ManifestSchemaVersion

  /** The revision of a result: v3-g4 under G4-RESOLVED-PAIRS-v0, else `revisionOf(mapping)`. */
  def revisionOfResult(r: CollabResult): String =
    if (r.isG4) ManifestSchemaVersionV3G4 else revisionOf(r.mapping)
  val DigestJobGroupId: String = "scholarchain.collab-graph.digests"

  private val PathMetacharacters: String = ",{}[]*?\\"

  final case class FileDigest(path: String, bytes: Long, sha256: String)

  final case class Written(
      runDir: Path,
      manifestPath: Path,
      manifestSha256: String,
      status: String,
      readbackPassed: Boolean
  )

  def runDir(outRoot: Path, graphRunId: String): Path = new Path(outRoot, "run=" + graphRunId)

  def tablePath(runDir: Path, table: String): Path = new Path(runDir, table)

  /** Legitimate metadata a table directory may hold besides its data files. */
  val SuccessMarker: String = "_SUCCESS"

  /** One closed-world listing of a run directory, classified.
    *
    *   - data: per table, every file under the table directory that is not legitimate metadata;
    *   - metadata: `<table>/_SUCCESS`, the run manifest at the root, and a `.<name>.crc` sidecar
    *     whose sibling `<name>` is a data file (manifest-listed, for the reader), `_SUCCESS` or the
    *     manifest;
    *   - unexpected: everything else (a file outside every table directory, a sidecar of nothing, a
    *     name holding a Hadoop path-list or glob character), and every directory that is neither a
    *     declared table's nor a `<column>=<value>` partition directory holding a data file.
    *
    * The rule never guesses which names Spark would read: every file is accounted for.
    */
  final case class Inventory(
      data: Map[String, Vector[String]],
      metadata: Vector[String],
      unexpected: Vector[String]
  ) {
    def dataFiles: Vector[String] = data.values.flatten.toVector.sorted
  }

  private def rawLister(fs: FileSystem): FileSystem =
    fs match {
      case checksummed: ChecksumFileSystem => checksummed.getRawFileSystem
      case other                           => other
    }

  /** One recursive listing of the raw file system (so checksum sidecars are seen too): every file
    * and every directory under `dir`, relative.
    */
  final case class Listing(files: Vector[String], dirs: Vector[String])

  private def listAll(fs: FileSystem, dir: Path): Listing = {
    val files = ArrayBuffer.empty[String]
    val dirs = ArrayBuffer.empty[String]
    val raw = rawLister(fs)
    def walk(p: Path): Unit =
      raw.listStatus(p).foreach { st =>
        if (st.isDirectory) {
          dirs += relativeTo(dir, st.getPath)
          walk(st.getPath)
        } else files += relativeTo(dir, st.getPath)
      }
    if (raw.exists(dir)) walk(dir)
    Listing(files.toVector.sorted, dirs.toVector.sorted)
  }

  private def classify(
      listing: Listing,
      partitionOf: Map[String, Option[String]],
      listed: Option[Set[String]]
  ): Inventory = {
    val all = listing.files
    val tables = partitionOf.keySet
    val present = all.toSet
    def isDataName(rel: String): Boolean = {
      val name = rel.split("/").last
      name != SuccessMarker && !(name.startsWith(".") && name.endsWith(".crc"))
    }
    val data = ArrayBuffer.empty[(String, String)]
    val metadata = ArrayBuffer.empty[String]
    val unexpected = ArrayBuffer.empty[String]
    all.foreach { rel =>
      val segs = rel.split("/").toVector
      val name = segs.last
      val isSidecar = name.startsWith(".") && name.endsWith(".crc") && name.length > 5
      def sibling: String = (segs.init :+ name.substring(1, name.length - 4)).mkString("/")
      if (rel.exists(c => PathMetacharacters.indexOf(c) >= 0)) unexpected += rel
      else if (segs.size == 1) {
        if (name == ManifestFileName) metadata += rel
        else if (isSidecar && sibling == ManifestFileName && present(ManifestFileName))
          metadata += rel
        else unexpected += rel
      } else if (!tables.contains(segs.head)) unexpected += rel
      else if (segs.size == 2 && name == SuccessMarker) metadata += rel
      else if (isSidecar) {
        val sib = sibling
        val ok =
          (sib == segs.head + "/" + SuccessMarker && present(sib)) ||
            (present(sib) && isDataName(sib) && listed.forall(_.contains(sib)))
        if (ok) metadata += rel else unexpected += rel
      } else data += (segs.head -> rel)
    }
    // Closed world on directories too: a declared table's directory, and, for a partitioned
    // table, `<table>/<column>=<value>` directories that hold a data file (listed, for the
    // reader). Any other directory, empty or not, is unexpected.
    val dataFiles = data.map(_._2).filter(f => listed.forall(_.contains(f)))
    listing.dirs.foreach { rel =>
      val segs = rel.split("/").toVector
      val ok =
        if (segs.size == 1) tables.contains(segs.head)
        else
          segs.size == 2 && tables.contains(segs.head) &&
          partitionOf(segs.head).exists(c => segs(1).startsWith(c + "=")) &&
          dataFiles.exists(_.startsWith(rel + "/"))
      if (!ok) unexpected += rel + "/"
    }
    Inventory(
      data.groupBy(_._1).map { case (t, v) => t -> v.map(_._2).toVector.sorted },
      metadata.toVector,
      unexpected.toVector
    )
  }

  /** Reads exactly the given files of one table, with the given schema and column order. The table
    * directory is the base path, so a `window=` directory still yields the partition column. No
    * file is discovered: an empty list gives an empty frame of the schema.
    */
  private def readFiles(
      spark: SparkSession,
      dir: Path,
      table: String,
      rels: Vector[String],
      schema: StructType
  ): DataFrame =
    if (rels.isEmpty) spark.createDataFrame(spark.sparkContext.emptyRDD[Row], schema)
    else
      spark.read
        .schema(schema)
        .option("basePath", tablePath(dir, table).toString)
        .parquet(rels.map(r => new Path(dir, r).toString): _*)
        .select(schema.fieldNames.map(col): _*)

  /** The files a frame will actually read, in the canonical identity of `relativeTo` (driver
    * metadata, no job). `inputFiles` returns URI strings, already percent-encoded; they are parsed
    * as URIs. `new Path(String)` would treat them as plain paths and encode `%` again, so a run
    * under a directory such as `a b` or `p%20q` would never match (record 30, N-g).
    */
  private def filesRead(dir: Path, df: DataFrame): Set[String] =
    df.inputFiles.map(f => relativeTo(dir, pathOfUri(f))).toSet

  /** A Hadoop path from a URI string that is already encoded (as Spark's `inputFiles` returns). */
  private[collab] def pathOfUri(uri: String): Path = new Path(new java.net.URI(uri))

  /** Rows of `a` and `b` whose multiplicities differ (distinct row groups), in one job. */
  private def differingRows(a: DataFrame, b: DataFrame): Long =
    a.withColumn("__side", lit(1L))
      .unionByName(b.select(a.columns.map(col): _*).withColumn("__side", lit(-1L)))
      .groupBy(a.columns.map(col): _*)
      .agg(sum("__side").as("__net"))
      .filter(col("__net") =!= lit(0L))
      .count()

  /** Writes the run. Before anything is created, the mapping's content binding must satisfy the v1
    * publishing rule (`MappingContent.problem`; refusal `MAPPING_CONTENT_DIGEST_INVALID`), as
    * `CollabGraph.build` already checked, and a projection record the v2 publishing rule
    * (`ResolutionMappingProjection.publishingProblem`; refusal `MAPPING_PROJECTION_INVALID`), and a
    * G4 result the policy-record rule (`G4Manifest.publishingProblem`; refusal
    * `POLICY_RECORD_INVALID`). The manifest revision is `revisionOfResult(result)`: v3-g4 under
    * G4-RESOLVED-PAIRS-v0, else `revisionOf(result.mapping)`. Order (record 23, P1):
    *   1. write every table;
    *   2. one closed-world listing, and the digests of exactly its data files;
    *   3. read back only those files and compare each table with its computed rows;
    *   4. list and digest again: the file set and every digest must be unchanged, with nothing
    *      unexpected;
    *   5. write the manifest, LAST, listing the step-2 files and digests.
    * The status is COMPLETE only if the invariants passed, the readback of the digested files
    * equals the computed rows, and step 4 found no change: otherwise INVARIANT_FAILED,
    * READBACK_FAILED or VERIFY_FAILED, in that order. A run directory is never overwritten.
    */
  def write(
      spark: SparkSession,
      result: CollabResult,
      outRoot: Path,
      toolVersions: Vector[(String, String)]
  ): Either[CollabRefusal, Written] = {
    val sc = spark.sparkContext
    val fs = outRoot.getFileSystem(sc.hadoopConfiguration)
    val dir = fs.makeQualified(runDir(outRoot, result.config.graphRunId))
    val dirText = dir.toUri.getPath
    val badName = result.tables.map(_.name).find(n => tableNameProblem(n).isDefined)
    val contentProblem = MappingContent.problem(result.mapping)
    val projectionProblem = ResolutionMappingProjection.publishingProblem(
      result.mapping,
      result.input,
      result.counts.find(_._1 == "mapping.rows").map(_._2)
    )
    val policyProblem = G4Manifest.publishingProblem(result)
    if (contentProblem.isDefined)
      Left(CollabRefusal(CollabRefusal.MappingContentDigestInvalid, contentProblem.get))
    else if (projectionProblem.isDefined)
      Left(CollabRefusal(CollabRefusal.MappingProjectionInvalid, projectionProblem.get))
    else if (policyProblem.isDefined)
      Left(CollabRefusal(CollabRefusal.PolicyRecordInvalid, policyProblem.get))
    else if (dirText.exists(c => PathMetacharacters.indexOf(c) >= 0))
      Left(
        CollabRefusal(
          CollabRefusal.OutputInvalid,
          "output path holds a Hadoop path-list or glob character: " + dirText
        )
      )
    else if (badName.isDefined)
      Left(CollabRefusal(CollabRefusal.OutputInvalid, "invalid table name: " + badName.get))
    else if (fs.exists(dir))
      Left(CollabRefusal(CollabRefusal.OutputExists, "run directory exists: " + dir))
    else {
      CollabGraph.prepareSession(spark, result.config)
      CollabGraph.inJobGroup(spark, CollabGraph.JobGroupId, "CollabOutputs.write") {
        val n = result.config.outputPartitions
        result.tables.foreach { t =>
          val path = tablePath(dir, t.name).toString
          val sorted =
            if (t.windowed)
              t.frame
                .repartition(n, col("window"))
                .sortWithinPartitions(("window" +: t.sortKeys).map(col): _*)
            else t.frame.repartition(n).sortWithinPartitions(t.sortKeys.map(col): _*)
          val writer = sorted.write.mode("errorifexists")
          if (t.windowed) writer.partitionBy("window").parquet(path) else writer.parquet(path)
        }
      }
      val partitionOf: Map[String, Option[String]] =
        result.tables.map(t => t.name -> (if (t.windowed) Some("window") else None)).toMap
      val first = classify(listAll(fs, dir), partitionOf, None)
      val digests = CollabGraph.inJobGroup(spark, DigestJobGroupId, "CollabOutputs.digests")(
        fileDigests(spark, dir, first.dataFiles)
      )
      val readback =
        CollabGraph.inJobGroup(spark, CollabGraph.JobGroupId, "CollabOutputs.readback") {
          result.tables.map { t =>
            val files = first.data.getOrElse(t.name, Vector.empty)
            val back = readFiles(spark, dir, t.name, files, t.frame.schema)
            val expected = t.frame.count()
            // Every digested file must be one Spark reads; a file it would skip fails the readback.
            val unread =
              if (files.isEmpty) 0L else (files.toSet -- filesRead(dir, back)).size.toLong
            val differing = differingRows(t.frame, back) + unread
            val actual = if (differing == 0L) expected else back.count()
            (t.name, expected, actual, differing)
          }
        }
      val second = classify(listAll(fs, dir), partitionOf, None)
      val again = CollabGraph.inJobGroup(spark, DigestJobGroupId, "CollabOutputs.redigest")(
        fileDigests(spark, dir, second.dataFiles)
      )
      val changed =
        (digests.toSet.diff(again.toSet) ++ again.toSet
          .diff(digests.toSet)).map(_.path).toVector.sorted
      val noMarker = result.tables
        .map(t => t.name + "/" + SuccessMarker)
        .filterNot(second.metadata.toSet.contains)
      val unexpected = (first.unexpected ++ second.unexpected ++ noMarker).distinct.sorted
      val readbackPassed = readback.forall { case (_, e, a, d) => e == a && d == 0L }
      val verified = unexpected.isEmpty && changed.isEmpty
      val status =
        if (!result.invariantsPassed) "INVARIANT_FAILED"
        else if (!readbackPassed) "READBACK_FAILED"
        else if (!verified) "VERIFY_FAILED"
        else "COMPLETE"
      val publication = obj(
        "order" -> WString(
          "tables written; one closed-world listing and its digests; readback of exactly the " +
            "digested files compared with the computed rows; second listing and digests compared " +
            "with the first; manifest written last"
        ),
        "listings" -> num(2L),
        "unexpectedFiles" -> WArray(unexpected.map(WString)),
        "changedAfterReadback" -> WArray(changed.map(WString)),
        "verified" -> WBool(verified)
      )
      val manifest =
        manifestJson(spark, result, dir, readback, digests, toolVersions, status, publication)
      val bytes = WireJson.render(manifest).getBytes(StandardCharsets.UTF_8)
      val manifestPath = new Path(dir, ManifestFileName)
      val out = fs.create(manifestPath, false)
      try out.write(bytes)
      finally out.close()
      val sha = "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
      Right(Written(dir, manifestPath, sha, status, readbackPassed))
    }
  }

  /** Reads a written table back with its own schema (no inference) and its column order.
    * UNVERIFIED: it reads whatever Spark finds under the table directory. Consumers use
    * `readVerified`.
    */
  def read(spark: SparkSession, dir: Path, t: OutputTable): DataFrame = {
    val schema = t.frame.schema
    spark.read
      .schema(schema)
      .parquet(tablePath(dir, t.name).toString)
      .select(schema.fieldNames.map(col): _*)
  }

  /** THE canonical file identity, shared by the listing, the digests, write's readback check and
    * readVerified: the DECODED path of `p` (its URI path component, so `%20` in a URI is a space
    * and a literal `%` stays `%`) relative to the decoded path of `dir`. Every comparison of file
    * sets goes through this one function, so write and readVerified cannot diverge.
    */
  private def relativeTo(dir: Path, p: Path): String = {
    val root = dir.toUri.getPath.stripSuffix("/") + "/"
    val path = p.toUri.getPath
    if (path.startsWith(root)) path.substring(root.length) else path
  }

  /** The digest value of a file whose Hadoop checksum sidecar disagrees with its bytes. */
  val ChecksumSidecarMismatch: String = "checksum sidecar mismatch"

  /** The Hadoop configuration, shipped to executors (Configuration itself is not Serializable). */
  private final class ConfBox(@transient var conf: Configuration) extends Serializable {
    private def writeObject(out: java.io.ObjectOutputStream): Unit = {
      out.defaultWriteObject()
      conf.write(out)
    }
    private def readObject(in: java.io.ObjectInputStream): Unit = {
      in.defaultReadObject()
      conf = new Configuration(false)
      conf.readFields(in)
    }
  }

  /** The digest value of a listed file that no longer exists when it is read. */
  val FileVanished: String = "file vanished"

  /** Byte count and SHA-256 of exactly the given files (relative to `dir`), on executors. Each task
    * opens its file by explicit path through the file system, so no input-format path filter
    * (Hadoop skips names starting with `_` or `.`) can drop or reject a file.
    */
  private def fileDigests(
      spark: SparkSession,
      dir: Path,
      rels: Vector[String]
  ): Vector[FileDigest] =
    if (rels.isEmpty) Vector.empty
    else {
      val sc = spark.sparkContext
      val box = new ConfBox(sc.hadoopConfiguration)
      val targets = rels.map(r => (r, new Path(dir, r).toString))
      sc.parallelize(targets, math.max(1, math.min(targets.size, sc.defaultParallelism)))
        .map { case (rel, location) =>
          val path = new Path(location)
          try {
            val in = path.getFileSystem(box.conf).open(path)
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            try {
              val buffer = new Array[Byte](1 << 16)
              var n = in.read(buffer)
              while (n >= 0) {
                digest.update(buffer, 0, n)
                total += n.toLong
                n = in.read(buffer)
              }
            } finally in.close()
            FileDigest(rel, total, "sha256:" + IdHash.hex(digest.digest()))
          } catch {
            case _: org.apache.hadoop.fs.ChecksumException =>
              FileDigest(rel, -1L, ChecksumSidecarMismatch)
            case _: java.io.FileNotFoundException => FileDigest(rel, -1L, FileVanished)
          }
        }
        .collect()
        .toVector
        .sortBy(_.path)
    }

  /** A table name must be one plain path segment. */
  def tableNameProblem(name: String): Option[String] =
    if (name == null || name.isEmpty) Some("empty table name")
    else if (name == "." || name == "..") Some("table name is a relative path segment: " + name)
    else if (name.exists(c => c == '/' || c == '\\' || c == ':'))
      Some("table name holds a path separator: " + name)
    else if (name.startsWith(".") || name.startsWith("_"))
      Some("table name starts with a hidden or metadata prefix: " + name)
    else if (name.exists(c => PathMetacharacters.indexOf(c) >= 0))
      Some("table name holds a Hadoop path-list or glob character: " + name)
    else None

  /** One manifest output entry, as declared. */
  private final case class Declared(
      table: String,
      partitionColumn: Option[String],
      schema: StructType,
      files: Vector[FileDigest],
      rows: Long
  )

  private def readText(fs: FileSystem, path: Path): String = {
    val in = fs.open(path)
    try {
      val out = new java.io.ByteArrayOutputStream()
      val buffer = new Array[Byte](1 << 16)
      var n = in.read(buffer)
      while (n >= 0) {
        out.write(buffer, 0, n)
        n = in.read(buffer)
      }
      new String(out.toByteArray, StandardCharsets.UTF_8)
    } finally in.close()
  }

  private def declaredOf(entry: WireValue): Either[String, Declared] =
    entry match {
      case WObject(o) =>
        val m = o.toMap
        (
          m.get("table"),
          m.get("partitionColumn"),
          m.get("schema"),
          m.get("files"),
          m.get("rows")
        ) match {
          case (
                Some(WString(t)),
                Some(pc),
                Some(WArray(cols)),
                Some(WArray(fs)),
                Some(WNumber(r))
              ) =>
            val part: Either[String, Option[String]] = pc match {
              case WNull             => Right(None)
              case WString("window") => Right(Some("window"))
              case other => Left(t + ": unsupported partitionColumn " + WireJson.render(other))
            }
            val columns = cols.map {
              case WObject(c) =>
                (c.toMap.get("name"), c.toMap.get("type")) match {
                  case (Some(WString(n)), Some(WString(ty))) if n.nonEmpty && ty.nonEmpty =>
                    Right((n, ty))
                  case _ => Left(t + ": a schema entry lacks name or type")
                }
              case _ => Left(t + ": a schema entry is not an object")
            }
            val files = fs.map {
              case WObject(f) =>
                (f.toMap.get("path"), f.toMap.get("bytes"), f.toMap.get("sha256")) match {
                  case (Some(WString(p)), Some(WNumber(b)), Some(WString(h))) =>
                    scala.util.Try(b.toLong).toOption match {
                      case Some(bytes) => Right(FileDigest(p, bytes, h))
                      case None        => Left(t + ": a file entry has a non-integer byte count")
                    }
                  case _ => Left(t + ": a file entry lacks path, bytes or sha256")
                }
              case _ => Left(t + ": a file entry is not an object")
            }
            for {
              _ <- tableNameProblem(t).toLeft(())
              p <- part
              cs <- columns
                .collectFirst { case Left(e) => e }
                .toLeft(columns.collect { case Right(c) => c })
              schema <- scala.util
                .Try(
                  StructType.fromDDL(cs.map { case (n, ty) => "`" + n + "` " + ty }.mkString(", "))
                )
                .toOption
                .filter(_.fieldNames.toVector == cs.map(_._1))
                .toRight(t + ": the schema does not parse")
              _ <- p match {
                case Some(c) if !schema.fieldNames.contains(c) =>
                  Left(t + ": partition column " + c + " is not in the schema")
                case _ => Right(())
              }
              fl <- files
                .collectFirst { case Left(e) => e }
                .toLeft(files.collect { case Right(f) => f })
              _ <- fl
                .map(_.path)
                .find { path =>
                  val segs = path.split("/", -1).toVector
                  val placed = p match {
                    case Some(c) => segs.size == 3 && segs(1).startsWith(c + "=")
                    case None    => segs.size == 2
                  }
                  segs.head != t || !placed || segs.exists(s =>
                    s.isEmpty || s == "." || s == ".."
                  ) ||
                  path.exists(ch => PathMetacharacters.indexOf(ch) >= 0)
                }
                .map(path => t + ": file path outside the declared layout: " + path)
                .toLeft(())
              rows <- scala.util
                .Try(r.toLong)
                .toOption
                .filter(_ >= 0L)
                .toRight(t + ": invalid rows")
            } yield Declared(t, p, schema, fl, rows)
          case _ => Left("an outputs entry lacks table, partitionColumn, schema, files or rows")
        }
      case _ => Left("an outputs entry is not an object")
    }

  /** Job group of readVerified's verification jobs (reads, materialization, counts). */
  val VerifyJobGroupId: String = "scholarchain.collab-graph.verify"

  /** Job group of readVerified's Parquet footer schema merge (metadata only). */
  val FooterJobGroupId: String = "scholarchain.collab-graph.verify.footers"

  /** TEST-ONLY seam: called between materialization and the second digest pass of readVerified,
    * with the run directory. It does nothing unless a test sets it, and production code never does.
    * It exists so the VERIFY_CHANGED_DURING_READ branch has a deterministic test. `private[collab]`
    * restricts it in Scala source to this package only: in bytecode it is public, so Java code or
    * reflection could still set it (record 28, N-d).
    */
  @volatile private[collab] var afterMaterializationHook: Path => Unit = (_: Path) => ()

  /** The first symbolic link under a local run directory, if any. Object stores have no links; for
    * any other scheme no check is made (documented limit).
    */
  private def symlinkUnder(dir: Path): Option[String] =
    if (dir.toUri.getScheme != "file") None
    else {
      // The decoded path string, not the URI: java.nio rejects a raw non-ASCII URI ("Bad escape").
      val root = java.nio.file.Paths.get(dir.toUri.getPath)
      if (!java.nio.file.Files.isDirectory(root)) None
      else {
        val stream = java.nio.file.Files.walk(root)
        try {
          val it = stream.iterator()
          var found: Option[String] = None
          while (found.isEmpty && it.hasNext) {
            val p = it.next()
            if (java.nio.file.Files.isSymbolicLink(p)) found = Some(root.relativize(p).toString)
          }
          found
        } finally stream.close()
      }
    }

  /** A run directory returned only after it is verified against its own manifest. Steps, in order;
    * the first failure is the only result and no table is returned, in exactly this order:
    *   1. the run path holds no Hadoop path-list or glob character (`VERIFY_PATH_INVALID`);
    *   2. the manifest exists (`VERIFY_NOT_PUBLISHED`);
    *   3. on a local file system, no symbolic link lies under the run directory
    *      (`VERIFY_PATH_INVALID`);
    *   4. the manifest reads (a checksum-sidecar mismatch is a refusal) and parses
    *      (`VERIFY_MANIFEST_MALFORMED`: table names are one plain segment, files lie in the
    *      declared layout, schemas parse; for revisions v1 and v2, the mapping content binding is
    *      BOUND or NOT_APPLICABLE, so a v1 TSV_FILE mapping without a well-formed digest is
    *      malformed; for v2 only, `inputs.mapping.projection` meets
    *      `ResolutionMappingProjection.manifestProblem`; under any other `schemaVersion`, known,
    *      unknown or absent, an `inputs.mapping.projection` key is malformed). A v0 manifest
    *      without that key is read under exactly its original rules: no digest is required and none
    *      is invented;
    *   5. its status is COMPLETE (`VERIFY_STATUS_NOT_COMPLETE`);
    *   6. ONE closed-world listing of files and directories: every file is a manifest-listed data
    *      file or legitimate metadata (`_SUCCESS`, the sidecar of a listed file or of `_SUCCESS`,
    *      the manifest); every directory is a declared table's, or a `<column>=<value>` directory
    *      of a partitioned table that holds a listed file. A listed file absent, or a declared
    *      table without its directory and `<table>/_SUCCESS` (a declared-empty table included), is
    *      `VERIFY_MISSING_FILE`; any other file or directory present, empty or not, is
    *      `VERIFY_UNLISTED_FILE`;
    *   7. every listed file's bytes and SHA-256 equal the manifest (`VERIFY_DIGEST_MISMATCH`);
    *   8. the files' own Parquet schemas equal the manifest schema (`VERIFY_SCHEMA_MISMATCH`);
    *   9. each table is read from exactly its listed files; the frame's input files must equal them
    *      in both directions (`VERIFY_UNREAD_FILE`); that same frame is MATERIALIZED (an eager
    *      local checkpoint); then the same files are digested again (`VERIFY_CHANGED_DURING_READ`);
    *   10. per-table row counts equal the manifest (`VERIFY_ROW_COUNT_MISMATCH`), and no row's
    *       graphRunId or evidenceClass differs from the manifest (`VERIFY_PROVENANCE_MISMATCH`);
    *   11. v3-g4 only (SP-G4-1R, R5): the `incompleteWorkPolicy.counts` that one verified table
    *       recounts (`g4CountProblem`) equal those recounts (`VERIFY_ROW_COUNT_MISMATCH`).
    *
    * Jobs: digest collects in `DigestJobGroupId`, the footer schema merge in `FooterJobGroupId`,
    * everything else in `VerifyJobGroupId`. No graph data is collected to the driver.
    *
    * Guarantee: the returned frames hold exactly the rows of files whose bytes matched the manifest
    * before and after they were read, and the run directory held no other file or directory than
    * those listed above; the frames never read the files again, so later changes to the directory
    * cannot alter them (a lost checkpoint block fails the job instead of re-reading). Limits: the
    * manifest is unsigned, so a consistent rewrite of data files and manifest together is not
    * detected; a file changed and restored between the two digest passes is not detected;
    * materialization holds every table in executor storage; symbolic links are checked on the local
    * file system only; it verifies the run's own outputs, not its external inputs: whether a
    * mapping TSV still matches the recorded `inputs.mapping.contentSha256` is a separate consumer
    * check (`inspectMappingContent` plus `MappingContent.verifyFile`).
    */
  def readVerified(
      spark: SparkSession,
      runDir: Path
  ): Either[CollabRefusal, Map[String, DataFrame]] = {
    val fs = runDir.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val dir = fs.makeQualified(runDir)
    val manifestPath = new Path(dir, ManifestFileName)
    def refuse(code: String, detail: String) = Left(CollabRefusal(code, detail))
    val dirText = dir.toUri.getPath
    if (dirText.exists(c => PathMetacharacters.indexOf(c) >= 0))
      refuse(
        CollabRefusal.VerifyPathInvalid,
        "run path holds a Hadoop path-list or glob character: " + dirText
      )
    else if (!fs.exists(manifestPath))
      refuse(CollabRefusal.VerifyNotPublished, "no " + ManifestFileName)
    else
      symlinkUnder(dir) match {
        case Some(link) =>
          refuse(CollabRefusal.VerifyPathInvalid, "symbolic link in the run directory: " + link)
        case None =>
          val text: Either[String, String] =
            try Right(readText(fs, manifestPath))
            catch {
              case e: org.apache.hadoop.fs.ChecksumException =>
                Left("the manifest does not match its checksum sidecar: " + e.getMessage)
            }
          val parsed: Either[String, (Map[String, WireValue], Vector[Declared])] =
            text.flatMap { t =>
              WireJson.parse(t) match {
                case Left(errors)           => Left(errors.mkString("; "))
                case Right(WObject(fields)) =>
                  val m = fields.toMap
                  m.get("outputs") match {
                    case Some(WArray(outs)) =>
                      val ds = outs.map(declaredOf)
                      ds.collectFirst { case Left(e) => e } match {
                        case Some(e) => Left(e)
                        case None    =>
                          val decl = ds.collect { case Right(d) => d }
                          if (decl.map(_.table).distinct.size != decl.size)
                            Left("a table is declared twice")
                          else revisionMappingProblem(m).toLeft((m, decl))
                      }
                    case _ => Left("no outputs array")
                  }
                case Right(_) => Left("the manifest is not an object")
              }
            }
          parsed match {
            case Left(problem)    => refuse(CollabRefusal.VerifyManifestMalformed, problem)
            case Right((m, decl)) =>
              def field(k: String): Option[String] = m.get(k) match {
                case Some(WString(v)) => Some(v)
                case _                => None
              }
              (field("status"), field("graphRunId"), field("evidenceClass")) match {
                case (None, _, _) | (_, None, _) | (_, _, None) =>
                  refuse(
                    CollabRefusal.VerifyManifestMalformed,
                    "status, graphRunId and evidenceClass are required"
                  )
                case (Some(status), _, _) if status != "COMPLETE" =>
                  refuse(CollabRefusal.VerifyStatusNotComplete, "manifest status " + status)
                case (Some(_), Some(runIdValue), Some(evidence)) =>
                  verifyComplete(spark, fs, dir, decl, runIdValue, evidence).flatMap { frames =>
                    g4CountProblem(spark, m, frames) match {
                      case Some(problem) => refuse(CollabRefusal.VerifyRowCountMismatch, problem)
                      case None          => Right(frames)
                    }
                  }
              }
          }
      }
  }

  /** The block counts a v3-g4 run's materialized tables confirm (SP-G4-1R, R5), each recounted from
    * the verified frame: `mentionPairCandidates` (rows of `mention-pair-candidates`), the four
    * per-status counts `pairsOnExcludedWorks`, `pairsExcludedUnresolvedEndpoint`,
    * `pairsExcludedCanonicalSelfPair`, `pairsKept` (rows of that table by `pairStatus`), and
    * `worksComplete`, `worksIncomplete` (INCLUDED rows of `work-inclusion` by
    * `resolutionCoverage`). Count jobs only, in `VerifyJobGroupId`; nothing is collected.
    *
    * NOT cross-checked here: `edgeEvidenceRows` against the `edge-evidence` row count (R5's first
    * item, BLOCKED in SP-G4-1R: test-engineer's re-seal helper rewrites `edge-evidence` without
    * re-sealing this count, so the check would refuse every re-sealed copy its R4 tests rely on);
    * the per-endpoint-status counts, `workContributions` and `consolidatedDuplicateMentionPairs`
    * (they need joins, not a recount of one table). Other revisions: None.
    */
  private def g4CountProblem(
      spark: SparkSession,
      m: Map[String, WireValue],
      frames: Map[String, DataFrame]
  ): Option[String] =
    if (m.get("schemaVersion") != Some(WString(ManifestSchemaVersionV3G4))) None
    else {
      import IncompleteWorkPolicy._
      val declared: Map[String, Long] = m.get(G4Manifest.BlockKey) match {
        case Some(WObject(b)) =>
          b.toMap.get("counts") match {
            case Some(WObject(c)) =>
              c.flatMap {
                case (k, WNumber(t)) => scala.util.Try(t.toLong).toOption.map(k -> _)
                case _               => None
              }.toMap
            case _ => Map.empty
          }
        case _ => Map.empty
      }
      val candidates = frames.get(CandidateTable)
      val inclusion = frames.get("work-inclusion")
      if (candidates.isEmpty || inclusion.isEmpty)
        Some("v3-g4 run: " + CandidateTable + " and work-inclusion are required")
      else if (
        !candidates.get.columns.contains("pairStatus") ||
        !inclusion.get.columns.contains("resolutionCoverage")
      )
        Some("v3-g4 run: pairStatus or resolutionCoverage column missing")
      else
        CollabGraph.inJobGroup(spark, VerifyJobGroupId, "CollabOutputs.verify.g4Counts") {
          val c = candidates.get
          val included = inclusion.get.filter(col("status") === lit("INCLUDED"))
          val recounted: Vector[(String, Long)] = Vector(
            "mentionPairCandidates" -> c.count(),
            "pairsOnExcludedWorks" -> c
              .filter(col("pairStatus") === lit(PairOnExcludedWork))
              .count(),
            "pairsExcludedUnresolvedEndpoint" ->
              c.filter(col("pairStatus") === lit(PairUnresolvedEndpoint)).count(),
            "pairsExcludedCanonicalSelfPair" ->
              c.filter(col("pairStatus") === lit(PairCanonicalSelfPair)).count(),
            "pairsKept" -> c.filter(col("pairStatus") === lit(PairKept)).count(),
            "worksComplete" ->
              included.filter(col("resolutionCoverage") === lit(CoverageComplete)).count(),
            "worksIncomplete" ->
              included.filter(col("resolutionCoverage") === lit(CoverageResolvedSubset)).count()
          )
          val bad = recounted.filterNot { case (k, n) => declared.get(k).contains(n) }
          if (bad.isEmpty) None
          else
            Some(
              "v3-g4 " + G4Manifest.BlockKey + ".counts disagree with the verified tables: " +
                bad
                  .map { case (k, n) =>
                    k + " declared " + declared
                      .get(k)
                      .fold("(absent)")(_.toString) + ", tables " + n
                  }
                  .mkString("; ")
            )
        }
    }

  /** The revision rules of `readVerified`:
    *   - (SP-PROJ-2, TE P-20, CR-PROJ-1 finding 1, narrow part) an `inputs.mapping.projection` key,
    *     whatever its value (null included), is malformed under any `schemaVersion` other than v2:
    *     v0, v1, an unknown string, a non-string value or none. The writer records a projection
    *     only under v2 (`revisionOf`), so a relabelled or downgraded v2 manifest never passes with
    *     an unchecked projection record;
    *   - for v1 and v2 the mapping content binding must be BOUND or NOT_APPLICABLE; for v2 the
    *     projection block must also meet `ResolutionMappingProjection.manifestProblem`.
    *   - (SP-G4-1R, R4) under v0, v1 and v2, `preG4RuleProblem`: `scope.incompleteWorkRule`, where
    *     present, must be a fixture-rule value of the revision, and the G4-only outputs
    *     `edge-evidence` and `mention-pair-candidates` must not be declared.
    * STILL ACCEPTED, unchanged (no revision allow-list; CR-6 F3 stays open and needs its own
    * order): a manifest WITHOUT those keys whose `schemaVersion` is v0 (its original rules plus
    * R4), or is an unknown string, a non-string value or absent (no revision rule here at all, so a
    * G4 run relabelled with an unknown or absent revision and its block removed still reads
    * VERIFIED; the R4 verifier refuses it as R4_NOT_APPLICABLE); v1 under the v1 rules plus R4. A
    * consistent rewrite to a pre-G4 revision that also sets the rule to the fixture rule and drops
    * the G4-only tables is the unsigned-manifest class (P-L1) and is not detected.
    */
  private def revisionMappingProblem(m: Map[String, WireValue]): Option[String] = {
    val version = m.get("schemaVersion")
    val isV3G4 = version == Some(WString(ManifestSchemaVersionV3G4))
    if (!isV3G4 && m.contains(G4Manifest.BlockKey))
      Some(
        G4Manifest.BlockKey + " is recorded only under " + ManifestSchemaVersionV3G4 +
          ", found under schemaVersion " + (version match {
            case Some(WString(v)) => v
            case Some(_)          => "(not a string)"
            case None             => "(absent)"
          })
      )
    else if (version != Some(WString(ManifestSchemaVersionV2)) && !isV3G4 && hasProjectionKey(m))
      Some(
        "inputs.mapping.projection is recorded only under " + ManifestSchemaVersionV2 +
          ", found under schemaVersion " + (version match {
            case Some(WString(v)) => v
            case Some(_)          => "(not a string)"
            case None             => "(absent)"
          })
      )
    else revisionRuleProblem(m)
  }

  /** Whether `inputs.mapping` is an object holding a `projection` key (any value). */
  private def hasProjectionKey(m: Map[String, WireValue]): Boolean =
    m.get("inputs") match {
      case Some(WObject(inputs)) =>
        inputs.exists {
          case ("mapping", WObject(mapping)) => mapping.exists(_._1 == "projection")
          case _                             => false
        }
      case _ => false
    }

  /** The `scope.incompleteWorkRule` values each pre-G4 revision accepts (SP-G4-1R, R4). v1 and v2
    * were only ever written under FX-COMPLETE-WORK-1. v0 also accepts FX-COMPLETE-WORK-0, the label
    * the historical local-prep v0 runs carry (for example runs 60680 to 60683 of the phase-06
    * local-prep worktree), so those historical manifests keep verifying unchanged.
    */
  val PreG4IncompleteWorkRules: Map[String, Vector[String]] = Map(
    ManifestSchemaVersionV0 -> Vector("FX-COMPLETE-WORK-0", CollabModel.IncompleteWorkRule),
    ManifestSchemaVersion -> Vector(CollabModel.IncompleteWorkRule),
    ManifestSchemaVersionV2 -> Vector(CollabModel.IncompleteWorkRule)
  )

  /** R4 (SP-G4-1R; CR-G4-1 LOW 1) under v0, v1 and v2 only: a G4 run relabelled to a pre-G4
    * revision is refused when its `scope.incompleteWorkRule`, where present, is not a fixture-rule
    * value of that revision (`PreG4IncompleteWorkRules`), or when it declares the G4-only outputs
    * `edge-evidence` or `mention-pair-candidates`. A manifest with no `scope` object or no rule key
    * is unchanged (the rule applies where present). Unknown or absent revision strings are NOT
    * covered (no revision allow-list; CR-6 F3).
    */
  private def preG4RuleProblem(m: Map[String, WireValue], version: String): Option[String] = {
    val allowed = PreG4IncompleteWorkRules(version)
    val rule = m.get("scope") match {
      case Some(WObject(scope)) => scope.find(_._1 == "incompleteWorkRule").map(_._2)
      case _                    => None
    }
    val ruleProblem = rule match {
      case None                                    => None
      case Some(WString(r)) if allowed.contains(r) => None
      case Some(other)                             =>
        Some(
          version + " manifest: scope.incompleteWorkRule " + (other match {
            case WString(r) => r
            case _          => "(not a string)"
          }) + " is not " + allowed.mkString(" or ") + "; a " +
            IncompleteWorkPolicy.G4ResolvedPairs + " run is published only as " +
            ManifestSchemaVersionV3G4
        )
    }
    ruleProblem.orElse {
      val g4Only = Vector(IncompleteWorkPolicy.EvidenceTable, IncompleteWorkPolicy.CandidateTable)
      val declared = m.get("outputs") match {
        case Some(WArray(items)) =>
          items.collect { case WObject(f) => f.toMap.get("table") }.collect {
            case Some(WString(t)) => t
          }
        case _ => Vector.empty
      }
      val found = g4Only.filter(declared.contains)
      if (found.isEmpty) None
      else
        Some(
          version + " manifest declares " + found.mkString(", ") + ", recorded only under " +
            ManifestSchemaVersionV3G4
        )
    }
  }

  private def revisionRuleProblem(m: Map[String, WireValue]): Option[String] =
    m.get("schemaVersion") match {
      case Some(WString(v)) if v == ManifestSchemaVersionV3G4 =>
        // v3-g4 (SP-G4-1): the v1 mapping-content rule, the v2 projection rule when the block is
        // present, and the G4 policy block.
        val binding = MappingContent.bindingOf(m) match {
          case Left(problem)                                           => Some(problem)
          case Right(u: MappingContent.UnavailableForByteVerification) =>
            Some("v3-g4 manifest: a TSV_FILE mapping without its content digest (" + u.reason + ")")
          case Right(_) => None
        }
        binding
          .orElse(
            if (hasProjectionKey(m)) ResolutionMappingProjection.manifestProblem(m) else None
          )
          .orElse(G4Manifest.manifestProblem(m))
      case Some(WString(v)) if v == ManifestSchemaVersion || v == ManifestSchemaVersionV2 =>
        val binding = MappingContent.bindingOf(m) match {
          case Left(problem)                                           => Some(problem)
          case Right(u: MappingContent.UnavailableForByteVerification) =>
            Some("v1 manifest: a TSV_FILE mapping without its content digest (" + u.reason + ")")
          case Right(_) => None
        }
        preG4RuleProblem(m, v)
          .orElse(binding)
          .orElse(
            if (v == ManifestSchemaVersionV2) ResolutionMappingProjection.manifestProblem(m)
            else None
          )
      case Some(WString(v)) if v == ManifestSchemaVersionV0 => preG4RuleProblem(m, v)
      case _                                                => None
    }

  /** The mapping-content binding a run's manifest records, from the manifest alone (no data file is
    * read): `BOUND(sha)` for v1 TSV_FILE, `NOT_APPLICABLE(origin)` for v1 IN_MEMORY or
    * RESOLUTION_RUN, `UNAVAILABLE_FOR_BYTE_VERIFICATION` for a historical v0 manifest. Refusals:
    * `VERIFY_NOT_PUBLISHED` (no manifest) and `VERIFY_MANIFEST_MALFORMED` (unreadable, unknown
    * revision, malformed mapping block).
    *
    * VERIFICATION BOUNDARY: this reports what the producer recorded, the SHA-256 of the mapping
    * bytes it consumed. To check an available TSV against it, a consumer or replay re-hashes the
    * file with `MappingContent.verifyFile`. Neither this API nor `readVerified` (which checks the
    * run's own output files) proves that an external input still matches. No signature and no
    * shared input location or completion contract are introduced. Call `readVerified` as well: this
    * API does not verify the run.
    */
  def inspectMappingContent(
      spark: SparkSession,
      runDir: Path
  ): Either[CollabRefusal, MappingContent.Binding] = {
    val fs = runDir.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val manifestPath = new Path(fs.makeQualified(runDir), ManifestFileName)
    if (!fs.exists(manifestPath))
      Left(CollabRefusal(CollabRefusal.VerifyNotPublished, "no " + ManifestFileName))
    else {
      val fields: Either[String, Map[String, WireValue]] =
        (try Right(readText(fs, manifestPath))
        catch {
          case e: org.apache.hadoop.fs.ChecksumException =>
            Left("the manifest does not match its checksum sidecar: " + e.getMessage)
        }).flatMap { t =>
          WireJson.parse(t) match {
            case Left(errors)           => Left(errors.mkString("; "))
            case Right(WObject(fields)) => Right(fields.toMap)
            case Right(_)               => Left("the manifest is not an object")
          }
        }
      fields
        .flatMap(MappingContent.bindingOf)
        .left
        .map(p => CollabRefusal(CollabRefusal.VerifyManifestMalformed, p))
    }
  }

  private def verifyComplete(
      spark: SparkSession,
      fs: FileSystem,
      dir: Path,
      decl: Vector[Declared],
      runIdValue: String,
      evidence: String
  ): Either[CollabRefusal, Map[String, DataFrame]] = {
    def refuse(code: String, detail: String) = Left(CollabRefusal(code, detail))
    val expected = decl.flatMap(_.files)
    val listedPaths = expected.map(_.path).toSet
    val inventory =
      classify(
        listAll(fs, dir),
        decl.map(d => d.table -> d.partitionColumn).toMap,
        Some(listedPaths)
      )
    val present = inventory.dataFiles.toSet
    val markers = inventory.metadata.toSet
    val missing =
      (expected.map(_.path).filterNot(present.contains) ++
        decl.map(_.table + "/" + SuccessMarker).filterNot(markers.contains)).sorted
    val unlisted = (present.diff(listedPaths).toVector ++ inventory.unexpected).distinct.sorted
    if (missing.nonEmpty) refuse(CollabRefusal.VerifyMissingFile, missing.mkString(", "))
    else if (unlisted.nonEmpty) refuse(CollabRefusal.VerifyUnlistedFile, unlisted.mkString(", "))
    else {
      val paths = expected.map(_.path).sorted
      val before = CollabGraph.inJobGroup(spark, DigestJobGroupId, "CollabOutputs.verify.digest")(
        fileDigests(spark, dir, paths)
      )
      val bad = expected.toSet.diff(before.toSet).map(_.path).toVector.sorted
      if (bad.nonEmpty) refuse(CollabRefusal.VerifyDigestMismatch, bad.mkString(", "))
      else {
        val schemaProblems =
          CollabGraph.inJobGroup(spark, FooterJobGroupId, "CollabOutputs.verify.footers")(
            decl.flatMap(d => schemaProblem(spark, dir, d).toVector)
          )
        if (schemaProblems.nonEmpty)
          refuse(CollabRefusal.VerifySchemaMismatch, schemaProblems.mkString("; "))
        else
          CollabGraph.inJobGroup(spark, VerifyJobGroupId, "CollabOutputs.verify")(
            readAndMaterialize(spark, dir, decl, expected, runIdValue, evidence)
          )
      }
    }
  }

  /** The files' own (merged) Parquet schema against the declared schema, partition column aside. */
  private def schemaProblem(spark: SparkSession, dir: Path, d: Declared): Option[String] = {
    val declared = d.schema.fields.toVector
      .filterNot(f => d.partitionColumn.contains(f.name))
      .map(f => (f.name, f.dataType.simpleString))
      .sorted
    if (d.files.isEmpty) None
    else
      scala.util.Try(
        spark.read
          .option("mergeSchema", "true")
          .option("basePath", tablePath(dir, d.table).toString)
          .parquet(d.files.map(f => new Path(dir, f.path).toString): _*)
          .schema
      ) match {
        case scala.util.Failure(e) =>
          Some(d.table + ": " + String.valueOf(e.getMessage).split("\n").head)
        case scala.util.Success(fileSchema) =>
          val found = fileSchema.fields.toVector
            .filterNot(f => d.partitionColumn.contains(f.name))
            .map(f => (f.name, f.dataType.simpleString))
            .sorted
          if (found == declared) None
          else
            Some(
              d.table + ": files " + found.mkString(",") + " vs manifest " + declared.mkString(",")
            )
      }
  }

  private def readAndMaterialize(
      spark: SparkSession,
      dir: Path,
      decl: Vector[Declared],
      expected: Vector[FileDigest],
      runIdValue: String,
      evidence: String
  ): Either[CollabRefusal, Map[String, DataFrame]] = {
    def refuse(code: String, detail: String) = Left(CollabRefusal(code, detail))
    val read = decl.map { d =>
      val wanted = d.files.map(_.path).toSet
      val df = readFiles(spark, dir, d.table, wanted.toVector.sorted, d.schema)
      val actual = if (wanted.isEmpty) Set.empty[String] else filesRead(dir, df)
      (d, df, (wanted -- actual).toVector.sorted, (actual -- wanted).toVector.sorted)
    }
    val notRead = read.flatMap(_._3)
    val readUnverified = read.flatMap(_._4)
    if (notRead.nonEmpty || readUnverified.nonEmpty)
      refuse(
        CollabRefusal.VerifyUnreadFile,
        "verified but not read by Spark: " + notRead.mkString(", ") +
          "; read by Spark but not verified: " + readUnverified.mkString(", ")
      )
    else {
      // The frames whose input files were just checked are the ones materialized.
      val frames = read.map { case (d, df, _, _) => d -> df.localCheckpoint(eager = true) }
      afterMaterializationHook(dir)
      val after = CollabGraph.inJobGroup(spark, DigestJobGroupId, "CollabOutputs.verify.redigest")(
        fileDigests(spark, dir, expected.map(_.path).sorted)
      )
      val changed = expected.toSet.diff(after.toSet).map(_.path).toVector.sorted
      if (changed.nonEmpty) refuse(CollabRefusal.VerifyChangedDuringRead, changed.mkString(", "))
      else {
        val rowProblems = frames.collect {
          case (d, df) if df.count() != d.rows => d.table + ": declared " + d.rows
        }
        if (rowProblems.nonEmpty)
          refuse(CollabRefusal.VerifyRowCountMismatch, rowProblems.mkString("; "))
        else {
          val provenanceProblems = frames.flatMap { case (d, df) =>
            Vector("graphRunId" -> runIdValue, "evidenceClass" -> evidence).collect {
              case (c, v)
                  if df.columns.contains(c) &&
                    df.filter(col(c).isNull || col(c) =!= lit(v)).count() > 0L =>
                d.table + "." + c
            }
          }
          if (provenanceProblems.nonEmpty)
            refuse(CollabRefusal.VerifyProvenanceMismatch, provenanceProblems.mkString(", "))
          else Right(frames.map { case (d, df) => d.table -> df }.toMap)
        }
      }
    }
  }

  /** The integration level the run may claim and the gates still open (record 22). */
  def integrationBlock(r: CollabResult): WireValue =
    if (r.isG4) integrationBlockG4(r) else integrationBlockFixtureRule(r)

  /** SP-G4-1: the integration block of a G4 run. A real-input G4 run is LOCAL_REAL_INPUT_G4_DRAFT:
    * real inputs under an owner-authorized Spark-local draft policy, never integrated or canonical.
    */
  val G4RealInputLevel: String = "LOCAL_REAL_INPUT_G4_DRAFT"

  val G4Limitations: Vector[String] = Vector(
    IncompleteWorkPolicy.G3Limitation,
    "incomplete works under " + IncompleteWorkPolicy.G4ResolvedPairs + ", an owner-authorized " +
      "Spark-local draft policy (integration-02 record 00); not a policy published by " +
      "entity-resolution-engineer; acceptance pending",
    "team-size, coauthor-slot and average-coauthor metrics are RESOLVED-SUBSET measures, never " +
      "complete canonical author-team sizes",
    "Spark-local DRAFT output schemas collab-metrics-v0 and " + IncompleteWorkPolicy.EvidenceVersion +
      "; manifest " + ManifestSchemaVersionV3G4 + " is a local draft (G5 open)",
    "local execution only (G6 open)",
    "never canonical, integrated or accepted analytics"
  )

  private def integrationBlockG4(r: CollabResult): WireValue = {
    val level = r.evidenceClass match {
      case "REAL_SAMPLE_DERIVED" => G4RealInputLevel
      case other                 => CollabGraph.integrationLevelOf(other)
    }
    obj(
      "integrationLevel" -> WString(level),
      "openGates" -> WArray(CollabModel.OpenGates.map(WString)),
      "workCanonicalization" -> WString(CollabModel.WorkCanonicalization),
      "incompleteWorkRule" -> WString(r.policy),
      "incompleteWorkRuleStatus" -> WString(IncompleteWorkPolicy.G4Status),
      "fixtureRuleOnRealInputAuthorized" -> WBool(r.config.authorizeFixtureRuleOnRealInput),
      "limitations" -> WArray(G4Limitations.map(WString)),
      "claim" -> WString(level match {
        case "FIXTURE"           => "fixture-verified local implementation on SYNTHETIC input"
        case "SYNTHETIC_DERIVED" =>
          "real-derived mention rows with a SYNTHETIC mapping; no real identity, not integration"
        case G4RealInputLevel =>
          "local real-input run under the owner-authorized draft policy " + r.policy +
            "; not integrated, not canonical, no shared-contract conformance"
        case other => other
      })
    )
  }

  private def integrationBlockFixtureRule(r: CollabResult): WireValue = {
    val level = CollabGraph.integrationLevelOf(r.evidenceClass)
    obj(
      "integrationLevel" -> WString(level),
      "openGates" -> WArray(CollabModel.OpenGates.map(WString)),
      "workCanonicalization" -> WString(CollabModel.WorkCanonicalization),
      "incompleteWorkRule" -> WString(CollabModel.IncompleteWorkRule),
      "incompleteWorkRuleStatus" -> WString(CollabModel.IncompleteWorkRuleStatus),
      "fixtureRuleOnRealInputAuthorized" -> WBool(r.config.authorizeFixtureRuleOnRealInput),
      "limitations" -> WArray(
        (if (level == "NARROW_REAL_INPUT") CollabModel.NarrowRealInputLimitations
         else Vector.empty[String]).map(WString)
      ),
      "claim" -> WString(level match {
        case "FIXTURE"           => "fixture-verified local implementation on SYNTHETIC input"
        case "SYNTHETIC_DERIVED" =>
          "real-derived mention rows with a SYNTHETIC mapping; no real identity, not integration"
        case "NARROW_REAL_INPUT" =>
          "narrow real-input test under an explicit authorization; never canonical or integrated"
        case other => other
      })
    )
  }

  private def str(s: String): WireValue = if (s == null) WNull else WString(s)
  private def num(n: Long): WireValue = WNumber(n.toString)
  private def obj(fields: (String, WireValue)*): WireValue = WObject(fields.toVector)
  private def opt(s: Option[String]): WireValue = s.map(WString).getOrElse(WNull)

  private val SensitiveKey = "(?i).*(secret|password|token|credential|access\\.key|session\\.key).*"

  private def manifestJson(
      spark: SparkSession,
      r: CollabResult,
      dir: Path,
      readback: Vector[(String, Long, Long, Long)],
      digests: Vector[FileDigest],
      toolVersions: Vector[(String, String)],
      status: String,
      publication: WireValue
  ): WireValue = {
    val c = r.config
    val sparkConf = spark.sparkContext.getConf.getAll.toVector
      .filter { case (k, _) => k.startsWith("spark.") && !k.matches(SensitiveKey) }
      .sortBy(_._1)
    val sqlKeys = Vector(
      "spark.sql.shuffle.partitions",
      "spark.sql.autoBroadcastJoinThreshold",
      "spark.sql.adaptive.autoBroadcastJoinThreshold",
      "spark.sql.optimizer.runtime.bloomFilter.enabled",
      "spark.sql.adaptive.enabled"
    )
    val sqlConf = sqlKeys.map(k => k -> spark.conf.getOption(k).getOrElse(""))
    // One value per key: the session's runtime value replaces the context's start-up value.
    val effectiveConf =
      (sparkConf.filterNot { case (k, _) => sqlKeys.contains(k) } ++ sqlConf).sortBy(_._1)
    val manifest = obj(
      "schemaVersion" -> WString(revisionOfResult(r)),
      "contractStatus" -> WString(
        if (r.isG4)
          "DRAFT Spark-local manifest revision " + ManifestSchemaVersionV3G4 + " (v2's fields plus " +
            "incompleteWorkPolicy: the " + r.policy + " policy, its counts and the " +
            IncompleteWorkPolicy.EvidenceVersion + " edge evidence); output schemas " +
            "collab-metrics-v0 are not published modules/core contracts"
        else if (r.mapping.projection.isDefined)
          "DRAFT Spark-local manifest revision v2 (v1 plus inputs.mapping.projection: the " +
            ResolutionMappingProjection.RuleVersion + " rule and its counts); output schemas " +
            "collab-metrics-v0 are not published modules/core contracts"
        else
          "DRAFT Spark-local manifest revision v1 (v0 plus inputs.mapping.contentOrigin and " +
            "contentSha256); output schemas collab-metrics-v0 are not published modules/core contracts"
      ),
      "graphRunId" -> WString(c.graphRunId),
      "status" -> WString(status),
      "evidenceClass" -> WString(r.evidenceClass),
      "evidenceNote" -> WString(CollabGraph.evidenceNoteOf(r.input, r.mapping)),
      "integration" -> integrationBlock(r),
      "publication" -> publication,
      "scope" -> obj(
        "workUniverse" -> WString(r.input.workUniverse),
        "workCanonicalizer" -> WString(CollabModel.WorkCanonicalizer),
        "workCanonicalizerNote" -> WString(
          "identity on the J09 workId; duplicate source works are NOT merged (no work-link-v1 contract)"
        ),
        "incompleteWorkRule" -> WString(r.policy),
        "incompleteWorkRuleStatus" -> WString(
          if (r.isG4) IncompleteWorkPolicy.G4Status else CollabModel.IncompleteWorkRuleStatus
        ),
        "incompleteWorkRuleDetail" -> WString(
          if (r.isG4) IncompleteWorkPolicy.G4RuleText else CollabModel.IncompleteWorkRuleDetail
        ),
        "nodeInclusionRule" -> WString(CollabModel.NodeInclusionRule),
        "windowSemantics" -> WString(CollabModel.WindowSemantics)
      ),
      "inputs" -> obj(
        "kind" -> WString(r.input.kind),
        "root" -> opt(r.input.root),
        "manifestSha256" -> opt(r.input.manifestSha256),
        "exportRunId" -> opt(r.input.exportRunId),
        "upstreamRunId" -> WString(r.input.upstreamRunId),
        "snapshot" -> WString(r.input.snapshot),
        "source" -> WString(r.input.source),
        "evidenceClass" -> WString(r.input.evidenceClass),
        "exportPolicyVersion" -> opt(r.input.exportPolicyVersion),
        "upstreamPolicyVersion" -> WString(r.input.upstreamPolicyVersion),
        "mapping" -> WObject(
          Vector(
            "kind" -> WString(r.mapping.kind),
            "label" -> WString(r.mapping.label),
            "policyVersion" -> WString(r.mapping.policyVersion),
            "policySha256" -> opt(r.mapping.policySha256),
            "evidenceClass" -> WString(r.mapping.evidenceClass),
            "mappingRunId" -> WString(r.mapping.mappingRunId),
            "boundUpstreamRunId" -> WString(r.mapping.boundUpstreamRunId),
            "boundSnapshot" -> WString(r.mapping.boundSnapshot),
            "contentOrigin" -> WString(r.mapping.contentOrigin),
            "contentSha256" -> opt(r.mapping.contentSha256)
          ) ++ r.mapping.projection.toVector.map(d =>
            "projection" -> ResolutionMappingProjection.manifestBlock(d)
          )
        )
      ),
      "windows" -> WArray(c.windows.map { w =>
        obj(
          "id" -> WString(w.id),
          "startYear" -> num(w.startYear.toLong),
          "endYear" -> num(w.endYear.toLong)
        )
      }),
      "parameters" -> obj(
        "metricVersion" -> WString(CollabModel.MetricVersion),
        "edgePolicyVersion" -> WString(CollabModel.EdgePolicyVersion),
        "lpaSeed" -> num(c.lpa.seed),
        "lpaMaxIterations" -> num(c.lpa.maxIterations.toLong),
        "maxComponentIterations" -> num(c.maxComponentIterations.toLong),
        "maxCorenessRounds" -> num(c.maxCorenessRounds.toLong),
        "maxPathDepth" -> num(c.maxPathDepth.toLong),
        "maxPathWalkSteps" -> num(c.maxPathWalkSteps.getOrElse(c.maxPathDepth).toLong),
        "checkpointInterval" -> num(c.checkpointInterval.toLong),
        "checkpointDir" -> WString(c.checkpointDir),
        "outputPartitions" -> num(c.outputPartitions.toLong),
        "pathQueries" -> WArray(
          c.pathQueries.map(q => obj("source" -> str(q.source), "target" -> str(q.target)))
        ),
        "suppliedPartition" -> c.suppliedPartition
          .map { p =>
            obj(
              "label" -> WString(p.label),
              "provenance" -> WString("SUPPLIED by the caller; not discovered"),
              "memberships" -> WArray(p.memberships.map { case (rid, comm) =>
                obj("researcherId" -> WString(rid), "community" -> WString(comm))
              })
            )
          }
          .getOrElse(WNull),
        "comparisons" -> WArray(c.comparisons.map(x => WString(x.id))),
        "bridgeIsolateConvention" -> WString(
          "degree 0: status ISOLATE, crossCommunityDegree 0, externalCommunities 0, participation null"
        ),
        "bridgeUnassignedConvention" -> WString(
          "node without a community: status UNASSIGNED, bridge values null; an unassigned neighbour " +
            "counts as its own singleton community"
        )
      ),
      "algorithms" -> WObject(r.algorithms.map { case (k, v) => k -> WString(v) }),
      "counts" -> WObject(r.counts.map { case (k, v) => k -> num(v) }),
      "rejectedRecords" -> obj(
        "table" -> WString("rejected-records"),
        "total" -> num(r.count("rejected.total")),
        "byReason" -> WObject(
          CollabModel.RejectReasons.map(x => x -> num(r.count("rejected." + x)))
        )
      ),
      "invariants" -> WArray(r.invariants.map { i =>
        obj(
          "name" -> WString(i.name),
          "expected" -> num(i.expected),
          "actual" -> num(i.actual),
          "passed" -> WBool(i.passed)
        )
      }),
      "readback" -> WArray(readback.map { case (name, e, a, d) =>
        obj(
          "table" -> WString(name),
          "writtenRows" -> num(e),
          "readRows" -> num(a),
          "differingDistinctRows" -> num(d),
          "passed" -> WBool(e == a && d == 0L)
        )
      }),
      "outputs" -> WArray(r.tables.map { t =>
        val prefix = t.name + "/"
        val files = digests.filter(_.path.startsWith(prefix))
        obj(
          "table" -> WString(t.name),
          "path" -> WString(t.name),
          "partitionColumn" -> (if (t.windowed) WString("window") else WNull),
          "schema" -> WArray(t.frame.schema.fields.toVector.map { f =>
            obj(
              "name" -> WString(f.name),
              "type" -> WString(f.dataType.simpleString),
              "nullable" -> WBool(f.nullable)
            )
          }),
          "rows" -> num(readback.find(_._1 == t.name).map(_._2).getOrElse(-1L)),
          "fileCount" -> num(files.size.toLong),
          "files" -> WArray(files.map { f =>
            obj("path" -> WString(f.path), "bytes" -> num(f.bytes), "sha256" -> WString(f.sha256))
          })
        )
      }),
      "partitionCounts" -> WObject(r.inputPartitions.map { case (k, v) => k -> num(v.toLong) }),
      "shuffleEvidence" -> obj(
        "note" -> WString(
          "Exchange operators in the physical plan of each stage frame before its checkpoint; " +
            "upstream checkpoints cut earlier exchanges"
        ),
        "exchangesByFrame" -> WObject(r.shuffleEvidence.map { case (k, v) => k -> num(v.toLong) })
      ),
      "tools" -> WObject(
        Vector(
          "spark" -> WString(spark.version),
          "scala" -> WString(scala.util.Properties.versionNumberString),
          "java" -> WString(System.getProperty("java.specification.version"))
        ) ++ toolVersions.map { case (k, v) => k -> WString(v) }
      ),
      "sparkConf" -> WObject(effectiveConf.map { case (k, v) => k -> WString(v) }),
      "runDirectory" -> WString(dir.toString)
    )
    // v3-g4 only: the policy block, placed right after `scope`. Other revisions are unchanged.
    manifest match {
      case WObject(fields) if r.isG4 =>
        WObject(fields.flatMap {
          case ("scope", v) => Vector("scope" -> v, G4Manifest.BlockKey -> G4Manifest.block(r))
          case other        => Vector(other)
        })
      case other => other
    }
  }
}
