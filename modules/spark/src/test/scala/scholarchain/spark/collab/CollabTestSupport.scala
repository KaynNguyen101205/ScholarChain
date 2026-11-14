package scholarchain.spark.collab

import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}

import scala.collection.mutable.ArrayBuffer

import org.apache.hadoop.fs.{Path => HPath}
import org.apache.spark.sql.{DataFrame, Dataset, Row, SparkSession}
import org.apache.spark.sql.functions.col
import org.scalatest.{BeforeAndAfterAll, Suite}

import scholarchain.domain.{StableIds, WorkId}
import scholarchain.spark.GraphExportReaderSpec

/** A local Spark session per suite, bounded to local[2] for a shared host. Auto-broadcast is off,
  * as in the graph job, so no join collects a side to the driver.
  */
trait LocalSparkSuite extends BeforeAndAfterAll { this: Suite =>

  protected var spark: SparkSession = _

  protected def appName: String = getClass.getSimpleName

  override def beforeAll(): Unit = {
    super.beforeAll()
    spark = LocalSpark.session(appName)
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally super.afterAll()

  /** A fresh directory under modules/spark/target/collab-spec/<suite>/. */
  protected def freshDir(name: String): JPath = CollabTestSupport.freshDir(appName, name)
}

object LocalSpark {
  def session(appName: String): SparkSession =
    SparkSession
      .builder()
      .appName("scholarchain-" + appName)
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .config("spark.sql.autoBroadcastJoinThreshold", "-1")
      // Fewer jobs per action on a loaded host; the graph job itself does not depend on AQE.
      .config("spark.sql.adaptive.enabled", "false")
      // Interpreted stages: tiny fixtures spend more time compiling generated code than running it.
      .config("spark.sql.codegen.wholeStage", "false")
      .getOrCreate()
}

object CollabTestSupport {

  /** modules/spark/target, found from the tracked S2 fixture on the test classpath. */
  lazy val sparkTarget: JPath =
    GraphExportReaderSpec.sparkTarget(GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2))

  def freshDir(suite: String, name: String): JPath = {
    val base = sparkTarget.resolve("collab-spec").resolve(suite)
    Files.createDirectories(base)
    Files.createTempDirectory(base, name + "-")
  }

  def hadoopPath(p: JPath): HPath = new HPath(p.toAbsolutePath.toString)

  def resourcePath(name: String): JPath = {
    val url = getClass.getResource("/" + name)
    require(url != null, "test resource missing: " + name)
    Paths.get(url.toURI)
  }

  /** Test-only bounded collect of a small frame. */
  def rows(df: DataFrame): Vector[Row] = df.collect().toVector

  def rowsIn(df: DataFrame, window: String): Vector[Row] =
    rows(df.filter(col("window") === window))

  def strings(row: Row, field: String): Vector[String] =
    if (row.isNullAt(row.fieldIndex(field))) Vector.empty
    else row.getAs[Seq[String]](field).toVector

  def optLong(row: Row, field: String): Option[Long] =
    if (row.isNullAt(row.fieldIndex(field))) None
    else
      Some(row.get(row.fieldIndex(field)) match {
        case i: java.lang.Integer => i.longValue
        case l: java.lang.Long    => l.longValue
        case other                => throw new IllegalStateException(field + ": " + other)
      })

  def long(row: Row, field: String): Long =
    optLong(row, field).getOrElse(throw new IllegalStateException(field + " is null"))

  /** Two frames hold the same multiset of rows (columns compared by name). */
  def sameRows(a: DataFrame, b: DataFrame): Boolean = {
    val cols = a.columns.sorted.map(col)
    val x = a.select(cols: _*)
    val y = b.select(cols: _*)
    x.exceptAll(y).count() == 0L && y.exceptAll(x).count() == 0L
  }

  /** Row-provenance columns every output table carries (record 15, B2). */
  val ProvenanceColumns: Vector[String] = Vector(
    "graphRunId",
    "mappingKind",
    "mappingLabel",
    "mappingPolicyVersion",
    "mappingRunId",
    "evidenceClass"
  )

  /** Tables derived from the canonical graph, which also carry metricVersion. */
  val EvidenceOnlyTables: Set[String] =
    Set("mention-evidence", "unresolved-mentions", "work-inclusion", "rejected-records")

  /** Test-only: every table has the provenance columns, all non-null; returns problems found. */
  def provenanceProblems(r: CollabResult): Vector[String] =
    r.tables.flatMap { t =>
      val wanted =
        ProvenanceColumns ++ (if (EvidenceOnlyTables.contains(t.name)) Vector.empty
                              else Vector("metricVersion"))
      val missing = wanted.filterNot(c => t.frame.columns.contains(c))
      if (missing.nonEmpty) Vector(t.name + " lacks " + missing.mkString(", "))
      else {
        val nulls = wanted.filter(c => t.frame.filter(col(c).isNull).count() > 0L)
        nulls.map(c => t.name + "." + c + " has null rows")
      }
    }

  def ok[A](e: Either[_, A]): A =
    e match {
      case Right(a) => a
      case Left(l)  => throw new AssertionError(String.valueOf(l))
    }
}

/** The test-only fixture mapping adapter of human decision 3: label `spark-fixture-mapping-v0`,
  * evidence class SYNTHETIC. It is never named `researcher-resolution-v1` and is not a Phase 5
  * contract.
  */
final case class FixtureMappingSource(
    mappingRows: Vector[MappingRow],
    mappingRunId: String,
    boundUpstreamRunId: String,
    boundSnapshot: String,
    label: String = MentionMapping.FixtureLabel,
    evidenceClass: String = "SYNTHETIC",
    partitions: Int = 2,
    contentOrigin: String = MappingContent.OriginInMemory,
    contentSha256: Option[String] = None
) extends MentionMapping {
  val provenance: MappingProvenance = MappingProvenance(
    kind = MentionMapping.KindFixture,
    label = label,
    policyVersion = MentionMapping.FixtureLabel,
    policySha256 = None,
    evidenceClass = evidenceClass,
    mappingRunId = mappingRunId,
    boundUpstreamRunId = boundUpstreamRunId,
    boundSnapshot = boundSnapshot,
    contentOrigin = contentOrigin,
    contentSha256 = contentSha256
  )

  def rows(spark: SparkSession): Dataset[MappingRow] = {
    import spark.implicits._
    spark.createDataset(mappingRows).repartition(partitions)
  }
}

object FixtureMappingSource {

  /** Reads a fixture mapping TSV from ONE byte snapshot (SP-7): the file is read once, in full,
    * into a byte array (`readBytes`, by default `Files.readAllBytes`); the content digest is the
    * SHA-256 of exactly that array; the rows are parsed from that same array. The file is never
    * opened again, and the bytes are never normalized or reserialized before hashing. The result is
    * `TSV_FILE` with `contentSha256`.
    *
    * `readBytes` is a test seam only (a test replaces the file inside it to show that the snapshot,
    * not the file, is parsed).
    */
  def fromTsv(
      file: JPath,
      readBytes: JPath => Array[Byte] = (f: JPath) => Files.readAllBytes(f)
  ): FixtureMappingSource = {
    val bytes = readBytes(file)
    fromTsvBytes(bytes).copy(
      contentOrigin = MappingContent.OriginTsvFile,
      contentSha256 = Some(MappingContent.sha256Of(bytes))
    )
  }

  /** Parses a fixture mapping TSV snapshot. The result carries no content binding (`fromTsv` adds
    * it); it is the parser only.
    *
    * DECODING, unchanged from the pre-SP-7 streaming parser (an `InputStreamReader` in UTF-8 under
    * a `BufferedReader`) for every input that parser accepted:
    *   - the bytes are decoded as UTF-8; a malformed sequence becomes U+FFFD, as the old reader did
    *     (the digest still covers the raw bytes, so a replacement never hides a byte difference); a
    *     byte-order mark is not stripped;
    *   - lines are split by `BufferedReader.readLine` over the decoded text: LF, CR or CRLF ends a
    *     line, and a final line without a terminator still counts;
    *   - a line starting with `#` is a comment; a comment `# key: value` is a header binding, and
    *     the required ones are `mapping-run-id`, `bound-upstream-run-id` and `bound-snapshot`;
    *   - a blank (whitespace-only) line is skipped;
    *   - every other line is `mentionId TAB workId TAB resolution TAB researcherId-or-empty`, split
    *     on tab with trailing empty fields kept; exactly four fields are required.
    */
  def fromTsvBytes(bytes: Array[Byte]): FixtureMappingSource = {
    val reader = new BufferedReader(
      new java.io.StringReader(new String(bytes, StandardCharsets.UTF_8))
    )
    val header = scala.collection.mutable.Map.empty[String, String]
    val out = ArrayBuffer.empty[MappingRow]
    try {
      var line = reader.readLine()
      while (line != null) {
        if (line.startsWith("#")) {
          val t = line.substring(1).trim
          val i = t.indexOf(':')
          if (i > 0) header += t.substring(0, i).trim -> t.substring(i + 1).trim
        } else if (line.trim.nonEmpty) {
          val f = line.split("\t", -1)
          require(f.length == 4, "fixture mapping line needs 4 fields: " + line)
          out += MappingRow(f(0), f(1), f(2), if (f(3).isEmpty) None else Some(f(3)))
        }
        line = reader.readLine()
      }
    } finally reader.close()
    FixtureMappingSource(
      out.toVector,
      header("mapping-run-id"),
      header("bound-upstream-run-id"),
      header("bound-snapshot")
    )
  }
}

/** The PHASE-06-LOCAL-PREP-01 synthetic acceptance fixture (record 00 section 3, record 08).
  * SYNTHETIC FIXTURE EVIDENCE; never real researcher evidence.
  *
  * Researcher IDs are synthetic `scr1:` values whose UnsignedUtf8 order equals the letter order A <
  * B < ... < G, so canonical pair order and smallest-ID tie-breaks read as letters.
  */
object KnownGraph {

  val Letters: Vector[String] = Vector("A", "B", "C", "D", "E", "F", "G")
  private val Hex = Vector("0a", "0b", "0c", "0d", "0e", "0f", "10")

  val ResearcherOf: Map[String, String] =
    Letters.zip(Hex).map { case (l, h) => l -> ("scr1:" + ("0" * 30) + h) }.toMap
  val LetterOf: Map[String, String] = ResearcherOf.map(_.swap)

  def letter(id: String): String = LetterOf.getOrElse(id, id)

  val UpstreamRunId: String = "run-00000000000000000000000000060601"
  val MappingRunId: String = "run-00000000000000000000000000060602"
  val Snapshot: String = "synthetic-phase06-v0"
  val UpstreamPolicy: String = "synthetic-fixture-v0"

  final case class Work(name: String, year: Option[Int], mentions: Vector[String])

  /** Core publications w1-w6 (record 00 section 3). */
  val Core: Vector[Work] = Vector(
    Work("w1", Some(2020), Vector("A", "B", "C")),
    Work("w2", Some(2020), Vector("D", "E", "F")),
    Work("w3", Some(2021), Vector("C", "D")),
    Work("w4", Some(2021), Vector("A", "B")),
    Work("w5", Some(2021), Vector("D", "E_alias_1", "E_alias_2")),
    Work("w6", Some(2021), Vector("G"))
  )

  /** The separate unresolved-mention work (record 00 section 4, record 08). */
  val W7: Work = Work("w7", Some(2021), Vector("A", "U"))

  /** Synthetic accepted mappings; every other raw name maps to its own letter. U is UNRESOLVED. */
  def mappedLetter(raw: String): Option[String] =
    raw match {
      case "E_alias_1" | "E_alias_2" => Some("E")
      case "U"                       => None
      case other                     => Some(other.takeWhile(_ != '_'))
    }

  def workId(name: String): String = "dblp:synthetic/phase06/" + name
  def workName(id: String): String = id.stripPrefix("dblp:synthetic/phase06/")

  def mentionId(work: String, position: Int, raw: String): String =
    CollabTestSupport
      .ok(
        StableIds.mentionId(CollabTestSupport.ok(WorkId.parse(workId(work))), position, raw)
      )
      .value

  val Windows: Vector[TimeWindowSpec] =
    Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021))

  val Supplied: SuppliedPartition = SuppliedPartition(
    "reference-ABC-DEF-G",
    Vector(
      "A" -> "ABC",
      "B" -> "ABC",
      "C" -> "ABC",
      "D" -> "DEF",
      "E" -> "DEF",
      "F" -> "DEF",
      "G" -> "G"
    ).map { case (l, c) => ResearcherOf(l) -> c }
  )

  def queries(extra: Vector[PathQuery] = Vector.empty): Vector[PathQuery] =
    Vector(("A", "F"), ("A", "G"), ("A", "C")).map { case (s, t) =>
      PathQuery(ResearcherOf(s), ResearcherOf(t))
    } ++ extra

  def config(
      graphRunId: String,
      checkpointDir: String,
      extraQueries: Vector[PathQuery] = Vector.empty,
      lpa: LpaParams = CollabConfig.DefaultLpa
  ): CollabConfig =
    CollabConfig(
      graphRunId = graphRunId,
      windows = Windows,
      pathQueries = queries(extraQueries),
      suppliedPartition = Some(Supplied),
      comparisons =
        Vector(WindowComparison(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021))),
      lpa = lpa,
      checkpointDir = checkpointDir,
      checkpointInterval = 3,
      maxComponentIterations = CollabConfig.DefaultMaxComponentIterations,
      maxCorenessRounds = CollabConfig.DefaultMaxCorenessRounds,
      maxPathDepth = CollabConfig.DefaultMaxPathDepth,
      outputPartitions = 2
    )

  def workRows(works: Vector[Work]): Vector[WorkIn] =
    works.map(w =>
      WorkIn(
        workId(w.name),
        w.year,
        "DBLP",
        "synthetic/phase06/" + w.name,
        UpstreamRunId,
        UpstreamPolicy
      )
    )

  def mentionRows(works: Vector[Work]): Vector[MentionIn] =
    for {
      w <- works
      (raw, i) <- w.mentions.zipWithIndex
    } yield MentionIn(
      workId(w.name),
      mentionId(w.name, i, raw),
      i,
      w.year,
      "synthetic/phase06/" + w.name,
      UpstreamRunId
    )

  /** Every unordered mention pair of every work, as J08 emits them (canonical mention order). */
  def pairRows(works: Vector[Work]): Vector[MentionPairIn] =
    for {
      w <- works
      i <- w.mentions.indices.toVector
      j <- (i + 1) until w.mentions.size
    } yield {
      val a = mentionId(w.name, i, w.mentions(i))
      val b = mentionId(w.name, j, w.mentions(j))
      MentionPairIn(workId(w.name), if (a < b) a else b, if (a < b) b else a, w.year)
    }

  def mappingRows(works: Vector[Work]): Vector[MappingRow] =
    for {
      w <- works
      (raw, i) <- w.mentions.zipWithIndex
    } yield mappedLetter(raw) match {
      case Some(l) =>
        MappingRow(mentionId(w.name, i, raw), workId(w.name), "ACCEPTED", Some(ResearcherOf(l)))
      case None => MappingRow(mentionId(w.name, i, raw), workId(w.name), "UNRESOLVED", None)
    }

  def provenance: InputProvenance =
    InputProvenance(
      kind = InputProvenance.KindFlatSynthetic,
      root = None,
      manifestSha256 = None,
      exportRunId = None,
      upstreamRunId = UpstreamRunId,
      snapshot = Snapshot,
      source = "DBLP",
      evidenceClass = "SYNTHETIC",
      exportPolicyVersion = None,
      upstreamPolicyVersion = UpstreamPolicy,
      workUniverse = "SYNTHETIC fixture works w1-w7 (record 00 section 3); DBLP-shaped work IDs"
    )

  def input(
      spark: SparkSession,
      works: Vector[WorkIn],
      mentions: Vector[MentionIn],
      pairs: Option[Vector[MentionPairIn]],
      partitions: Int = 2
  ): CollabInput = {
    import spark.implicits._
    CollabInput(
      spark.createDataset(works).repartition(partitions),
      spark.createDataset(mentions).repartition(partitions),
      pairs.map(p => spark.createDataset(p).repartition(partitions)),
      provenance
    )
  }

  def inputOf(spark: SparkSession, works: Vector[Work], partitions: Int = 2): CollabInput =
    input(spark, workRows(works), mentionRows(works), Some(pairRows(works)), partitions)

  def mapping(rows: Vector[MappingRow], partitions: Int = 2): FixtureMappingSource =
    FixtureMappingSource(rows, MappingRunId, UpstreamRunId, Snapshot, partitions = partitions)

  def mappingOf(works: Vector[Work], partitions: Int = 2): FixtureMappingSource =
    mapping(mappingRows(works), partitions)
}
