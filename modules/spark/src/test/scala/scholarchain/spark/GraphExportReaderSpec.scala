package scholarchain.spark

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path => JPath, Paths}
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue

import scala.collection.JavaConverters._
import scala.reflect.ClassTag

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HPath}
import org.apache.spark.{SparkContext, SparkException}
import org.apache.spark.rdd.RDD
import org.apache.spark.scheduler.{SparkListener, SparkListenerJobStart}
import org.apache.spark.sql.SparkSession
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.compat.SparkCompatibilitySpec.classLoads
import scholarchain.domain._
import scholarchain.domain.WireValue._
import scholarchain.spark.GraphExportReader.{RefusalCode, ValidatedExport}

// Fixture-handling and comparison helpers live in the companion, so that no Spark closure captures
// the spec instance. Every assertion about export content is a distributed count or aggregation
// whose only driver-side result is a Long.
object GraphExportReaderSpec {

  /** The class-load probe's only mention of the Hadoop module (12 section 8). */
  val HadoopGateClass: String = "scholarchain.hadoop.PublicationGate"

  val ControlGroup: String = "scholarchain.graph-export-reader-spec.control"

  /** Frozen expectations: 12 section 7.1, 14 B-2.1, 22, and the 4J-C manifest pins (26 section 3).
    * `years` is (label, works, authorships, pairs); teams equal works per partition.
    */
  final case class Fixture(
      name: String,
      resource: String,
      manifestSha256: String,
      exportRunId: String,
      upstreamRunId: String,
      snapshot: String,
      evidenceClass: String,
      works: Long,
      mentions: Long,
      edges: Long,
      pairs: Long,
      isolated: Long,
      zeroAuthor: Long,
      years: Vector[(String, Long, Long, Long)],
      histogram: Vector[(Int, Long)],
      partitionDirs: (Long, Long, Long, Long) // works, teams, authorships, pairs
  )

  val Null: String = GraphExportPartitions.NullValue

  val S2: Fixture = Fixture(
    "S2",
    "graph-export",
    "sha256:ea14826e85a056282dadd978170b7314d429bc7c3c65c8dfb17bb25b132d67c5",
    "run-0000000000000000000000004a020e01",
    "run-0000000000000000000000004a020d01",
    "2026-10-03",
    "REAL_RESERIALIZED",
    10L,
    25L,
    25L,
    38L,
    5L,
    0L,
    Vector(
      ("1973", 1L, 1L, 0L),
      ("1978", 1L, 1L, 0L),
      ("1981", 1L, 1L, 0L),
      ("1983", 1L, 2L, 1L),
      ("1988", 1L, 1L, 0L),
      ("2002", 1L, 3L, 3L),
      ("2005", 1L, 1L, 0L),
      ("2007", 1L, 5L, 10L),
      ("2017", 1L, 3L, 3L),
      ("2022", 1L, 7L, 21L)
    ),
    Vector(1 -> 5L, 2 -> 1L, 3 -> 2L, 5 -> 1L, 7 -> 1L),
    (10L, 10L, 10L, 5L)
  )

  val S1: Fixture = Fixture(
    "S1",
    "graph-export-s1",
    "sha256:9a6660bee3e8fdb7d02221e42639a8526ede69074f19fb5bd25b451e60e760a4",
    "run-0000000000000000000000004a010e01",
    "run-0000000000000000000000004a010d01",
    "2026-10-03-raw-s1",
    "REAL_RAW_EXTRACT",
    32L,
    43L,
    43L,
    239L,
    13L,
    15L,
    Vector(
      ("1993", 1L, 2L, 1L),
      ("1997", 1L, 1L, 0L),
      ("2005", 2L, 1L, 0L),
      ("2006", 1L, 1L, 0L),
      ("2007", 1L, 1L, 0L),
      ("2009", 1L, 1L, 0L),
      ("2011", 7L, 7L, 1L),
      ("2013", 1L, 0L, 0L),
      ("2014", 6L, 1L, 0L),
      ("2015", 2L, 1L, 0L),
      ("2016", 1L, 0L, 0L),
      ("2017", 1L, 0L, 0L),
      ("2018", 1L, 22L, 231L),
      ("2020", 1L, 1L, 0L),
      ("2023", 1L, 0L, 0L),
      ("2024", 1L, 4L, 6L),
      (Null, 3L, 0L, 0L)
    ),
    Vector(0 -> 15L, 1 -> 13L, 2 -> 2L, 4 -> 1L, 22 -> 1L),
    (17L, 17L, 12L, 4L)
  )

  val ProducingCommit: String = "c356db28efa23894bf61fb4f7a0a6973a3db1968"
  val FixtureRunsPin: String =
    "sha256:aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358"

  // ----- locating fixtures (getResource on a marker, then Paths.get(url.toURI)) -----

  def fixtureRoot(f: Fixture): JPath = {
    val url =
      classOf[GraphExportReaderSpec].getResource(
        "/" + f.resource + "/" + GraphExportManifest.FileName
      )
    require(url != null, "fixture marker not on the test classpath: " + f.resource)
    Paths.get(url.toURI).getParent
  }

  /** modules/spark/target, found by walking up from the classpath copy of a fixture. */
  def sparkTarget(from: JPath): JPath =
    Iterator
      .iterate(from)(_.getParent)
      .takeWhile(_ != null)
      .find(p =>
        p.getFileName != null && p.getFileName.toString == "target" &&
          Files.isDirectory(p.resolveSibling("src").resolve("test").resolve("resources"))
      )
      .getOrElse(throw new IllegalStateException("no target directory above " + from))

  def hadoopPath(p: JPath): HPath = new HPath(p.toAbsolutePath.toString)

  def files(root: JPath): Vector[JPath] = {
    val stream = Files.walk(root)
    try stream.iterator.asScala.filter(p => Files.isRegularFile(p)).toVector
    finally stream.close()
  }

  def relative(root: JPath, p: JPath): String = root.relativize(p).toString.replace('\\', '/')

  def copyTree(from: JPath, to: JPath): Unit = {
    val stream = Files.walk(from)
    try
      stream.iterator.asScala.foreach { p =>
        val target = to.resolve(relative(from, p))
        if (Files.isDirectory(p)) Files.createDirectories(target) else Files.copy(p, target)
      }
    finally stream.close()
  }

  def sha256(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  def treeDigests(root: JPath): Map[String, String] =
    files(root).map(p => relative(root, p) -> sha256(Files.readAllBytes(p))).toMap

  // ----- manifest editing through the core212 contract (every edit keeps the manifest valid) -----

  def ok[T](e: Either[Vector[ValidationError], T]): T =
    e match {
      case Right(v)     => v
      case Left(errors) => throw new AssertionError(errors.mkString("; "))
    }

  def manifestPath(root: JPath): JPath = root.resolve(GraphExportManifest.FileName)

  def readManifest(root: JPath): GraphExportManifest =
    ok(GraphExportManifest.read(new String(Files.readAllBytes(manifestPath(root)), UTF_8)))

  def writeManifest(root: JPath, m: GraphExportManifest): Unit = {
    Files.write(manifestPath(root), GraphExportManifest.write(m).getBytes(UTF_8))
    ()
  }

  def withFiles(m: GraphExportManifest)(
      f: Vector[GraphExportFile] => Vector[GraphExportFile]
  ): GraphExportManifest = {
    val r = m.run
    val run = ok(
      GraphExportRun.create(
        r.exportRunId,
        r.producingCommit,
        r.upstream,
        r.exportJobCompletionSha256,
        f(r.files),
        r.provenance
      )
    )
    ok(GraphExportManifest.create(m.content, run))
  }

  def withContent(m: GraphExportManifest)(
      tables: Vector[GraphExportTable] = m.content.tables,
      mentionPairEdgeCount: Long = m.content.mentionPairEdgeCount,
      isolated: Long = m.content.isolatedMentionCount,
      zeroAuthor: Long = m.content.zeroAuthorWorkCount,
      mentionNodes: Long = m.content.mentionNodeCount,
      authoredEdges: Long = m.content.authoredEdgeCount
  ): GraphExportManifest = {
    val c = m.content
    val content = ok(
      GraphExportContent.create(
        c.level,
        c.source,
        c.snapshot,
        c.evidenceClass,
        c.upstreamPolicyVersion,
        c.exportPolicyVersion,
        tables,
        c.workNodeCount,
        mentionNodes,
        authoredEdges,
        mentionPairEdgeCount,
        isolated,
        zeroAuthor
      )
    )
    ok(GraphExportManifest.create(content, m.run))
  }

  /** A manifest with new tables and files, validated once as a whole. */
  def rebuild(
      m: GraphExportManifest,
      tables: Vector[GraphExportTable],
      files: Vector[GraphExportFile]
  ): GraphExportManifest = {
    val c = m.content
    val r = m.run
    ok(
      GraphExportManifest.create(
        ok(
          GraphExportContent.create(
            c.level,
            c.source,
            c.snapshot,
            c.evidenceClass,
            c.upstreamPolicyVersion,
            c.exportPolicyVersion,
            tables,
            c.workNodeCount,
            c.mentionNodeCount,
            c.authoredEdgeCount,
            c.mentionPairEdgeCount,
            c.isolatedMentionCount,
            c.zeroAuthorWorkCount
          )
        ),
        ok(
          GraphExportRun.create(
            r.exportRunId,
            r.producingCommit,
            r.upstream,
            r.exportJobCompletionSha256,
            files,
            r.provenance
          )
        )
      )
    )
  }

  def table(
      t: GraphExportTable
  )(rowCount: Long = t.rowCount, digest: String = t.maskedDigest)(
      partitions: Vector[GraphExportPartition] = t.partitions
  ): GraphExportTable = ok(GraphExportTable.create(t.name, rowCount, digest, partitions))

  def partition(value: String, rowCount: Long): GraphExportPartition =
    ok(GraphExportPartition.create(value, rowCount))

  /** The relative path of the first listed file of a table partition. */
  def fileOf(root: JPath, t: ExportTable, label: String): String =
    readManifest(root).run.files
      .find(f => f.table == t && f.partitionValue == label)
      .map(_.path)
      .getOrElse(throw new IllegalStateException("no file for " + t.wire + "/" + label))

  /** Rewrites a listed part file and its manifest entry (bytes and SHA-256), nothing else. */
  def rewritePart(root: JPath, rel: String)(f: Array[Byte] => Array[Byte]): Unit = {
    val bytes = f(Files.readAllBytes(root.resolve(rel)))
    Files.write(root.resolve(rel), bytes)
    val m = readManifest(root)
    writeManifest(
      root,
      withFiles(m)(_.map { x =>
        if (x.path == rel)
          ok(GraphExportFile.create(x.table, x.path, bytes.length.toLong, sha256(bytes)))
        else x
      })
    )
  }

  def linesOf(bytes: Array[Byte]): Vector[String] =
    new String(bytes, UTF_8).split("\n", -1).toVector.dropRight(1)

  def rewriteLines(root: JPath, rel: String)(f: Vector[String] => Vector[String]): Unit =
    rewritePart(root, rel)(b => f(linesOf(b)).map(_ + "\n").mkString.getBytes(UTF_8))

  def editFields(line: String)(
      f: Vector[(String, WireValue)] => Vector[(String, WireValue)]
  ): String =
    WireJson.parse(line) match {
      case Right(WObject(fields)) => WireJson.render(WObject(f(fields)))
      case other                  => throw new IllegalStateException("not an object: " + other)
    }

  def set(key: String, value: WireValue)(
      fields: Vector[(String, WireValue)]
  ): Vector[(String, WireValue)] =
    fields.map { case (k, v) => if (k == key) (k, value) else (k, v) }

  def editManifestText(root: JPath)(f: String => String): Unit = {
    val text = new String(Files.readAllBytes(manifestPath(root)), UTF_8)
    val edited = f(text)
    require(edited != text, "the manifest edit changed nothing")
    Files.write(manifestPath(root), edited.getBytes(UTF_8))
    ()
  }

  def replaceOnce(target: String, replacement: String)(text: String): String = {
    val i = text.indexOf(target)
    require(i >= 0, "not found: " + target)
    text.substring(0, i) + replacement + text.substring(i + target.length)
  }

  /** Rewrites a file through Hadoop's local file system, which writes a valid `.crc` sidecar. */
  def writeWithChecksum(p: JPath, bytes: Array[Byte]): Unit = {
    val local = FileSystem.getLocal(new Configuration())
    val path = hadoopPath(p)
    local.delete(path, false)
    val out = local.create(path)
    try out.write(bytes)
    finally out.close()
  }

  // ----- stage-6 isolating mutations (F-1) and the canonical row rewrite (F-2) -----

  /** One line, rewritten in its canonical form, with every ID, the year and the schema kept. */
  def retitled(line: String): String = editFields(line)(set("title", WString("A rewritten title")))

  /** The S2 works/year=2017 part file with its one row retitled; the manifest is not touched. */
  def retitledWorks2017(root: JPath): (String, Array[Byte]) = {
    val rel = fileOf(root, ExportTable.Works, "2017")
    val lines = linesOf(Files.readAllBytes(root.resolve(rel)))
    require(lines.size == 1, "S2 works/year=2017 holds one row")
    (rel, lines.map(l => retitled(l) + "\n").mkString.getBytes(UTF_8))
  }

  /** Year only. The literal "teams/year=2017 moved to 2016" cannot be expressed: the core validator
    * requires works and teams to list identical partitions (see the companion test). So the S2 team
    * rows of 2017 and 2022 swap partition files, each relabelled with its new directory's year.
    * Every partition, row count and file entry stays consistent, each row's year equals its
    * directory, and no ID, position, team size or multiplicity changes. Two works then have a team
    * year that differs from their work year.
    */
  def swapTeamYears(root: JPath): Unit = {
    val a = fileOf(root, ExportTable.Teams, "2017")
    val b = fileOf(root, ExportTable.Teams, "2022")
    val linesA = linesOf(Files.readAllBytes(root.resolve(a)))
    val linesB = linesOf(Files.readAllBytes(root.resolve(b)))
    require(linesA.size == 1 && linesB.size == 1, "S2 teams partitions hold one row each")
    rewriteLines(root, a)(_ => linesB.map(l => editFields(l)(set("year", WNumber("2017")))))
    rewriteLines(root, b)(_ => linesA.map(l => editFields(l)(set("year", WNumber("2022")))))
  }

  /** Multiplicity only. A paired mention's authorship line (S2 2017, whose three mentions all have
    * pairs) is duplicated, and the authorships rowCount, the 2017 partition, mentionNodeCount and
    * authoredEdgeCount rise by 1, with the file entry updated. The isolated-mention count is
    * unchanged because the mention is paired, and set-based comparisons see no new triple.
    */
  def duplicatePairedAuthorship(root: JPath): Unit = {
    val rel = fileOf(root, ExportTable.Authorships, "2017")
    rewriteLines(root, rel)(ls => ls(0) +: ls)
    val m = readManifest(root)
    val tables = m.content.tables.map { t =>
      if (t.name == ExportTable.Authorships)
        table(t)(rowCount = t.rowCount + 1L)(
          t.partitions.map(p => if (p.value == "2017") partition(p.value, p.rowCount + 1L) else p)
        )
      else t
    }
    writeManifest(
      root,
      withContent(m)(
        tables = tables,
        mentionNodes = m.content.mentionNodeCount + 1L,
        authoredEdges = m.content.authoredEdgeCount + 1L
      )
    )
  }

  // ----- distributed comparisons: only a Long reaches the driver -----

  /** The number of keys whose count differs from `expected` (absent means 0). */
  def countMismatches[K: ClassTag](
      sc: SparkContext,
      actual: RDD[K],
      expected: Seq[(K, Long)]
  ): Long =
    actual
      .map(k => (k, 1L))
      .reduceByKey(_ + _)
      .fullOuterJoin(sc.parallelize(expected, 2))
      .filter { case (_, (a, e)) => a.getOrElse(0L) != e.getOrElse(0L) }
      .count()

  def label(year: Option[Int]): String = ok(GraphExportPartitions.label(year))

  // ----- absolute-path scan of fixture files (text level and JSON-string level) -----

  val AbsoluteText: scala.util.matching.Regex =
    "(^|[^A-Za-z0-9._:/-])/(home|tmp|Users|mnt|usr|var|opt|root|etc|private|proc|srv)/|file:/|[A-Za-z]:\\\\".r

  def strings(v: WireValue): Vector[String] =
    v match {
      case WString(s)      => Vector(s)
      case WArray(items)   => items.flatMap(strings)
      case WObject(fields) => fields.flatMap { case (k, x) => k +: strings(x) }
      case _               => Vector.empty
    }

  def absoluteProblems(p: JPath): Vector[String] = {
    val text = new String(Files.readAllBytes(p), UTF_8)
    val docs =
      if (p.getFileName.toString.endsWith(".json")) Vector(text)
      else text.split("\n").toVector.filter(_.nonEmpty)
    val values = docs.flatMap(d => strings(ok(WireJson.parse(d))))
    AbsoluteText.findFirstIn(text).toVector.map("text: " + _) ++
      values
        .filter(s =>
          s.startsWith("/") || s.startsWith("~") || s.startsWith("file:") || s.matches(
            "^[A-Za-z]:[\\\\/].*"
          )
        )
        .map("value: " + _)
  }

  // ----- the no-collect listener (16 C-5) -----

  final class JobRecorder extends SparkListener {
    val jobs = new ConcurrentLinkedQueue[(String, String)]()

    override def onJobStart(event: SparkListenerJobStart): Unit = {
      val group = Option(event.properties).flatMap(p => Option(p.getProperty("spark.jobGroup.id")))
      val resultStage = event.stageInfos.maxBy(_.stageId)
      jobs.add((group.getOrElse(""), resultStage.name))
      ()
    }

    def inGroup(group: String): Vector[String] =
      jobs.asScala.toVector.filter(_._1 == group).map(_._2)
  }

  final case class RefusalCase(
      name: String,
      fixture: Fixture,
      code: RefusalCode,
      mutate: JPath => Unit
  )
}

class GraphExportReaderSpec extends AnyFunSuite with BeforeAndAfterAll {
  import GraphExportReaderSpec._

  private var spark: SparkSession = _
  private def sc: SparkContext = spark.sparkContext

  private lazy val target: JPath = sparkTarget(fixtureRoot(S2))
  private lazy val copiesBase: JPath = target.resolve("graph-export-reader-spec")
  private lazy val classpathDigests: Map[String, Map[String, String]] =
    Map(S2.name -> treeDigests(fixtureRoot(S2)), S1.name -> treeDigests(fixtureRoot(S1)))

  override def beforeAll(): Unit = {
    super.beforeAll()
    require(classpathDigests.size == 2)
    spark = SparkSession
      .builder()
      .appName("scholarchain-graph-export-reader-spec")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .getOrCreate()
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally super.afterAll()

  /** A temporary copy of a fixture under modules/spark/target. The tracked fixture is never
    * written.
    */
  private def freshCopy(f: Fixture): JPath = {
    Files.createDirectories(copiesBase)
    val dir = Files.createTempDirectory(copiesBase, f.name.toLowerCase + "-")
    val root = dir.resolve("export")
    copyTree(fixtureRoot(f), root)
    root
  }

  private def open(root: JPath) = GraphExportReader.open(spark, hadoopPath(root))

  private def accepted(root: JPath): ValidatedExport =
    open(root) match {
      case Right(v) => v
      case Left(r)  => fail("refused " + r.code.wire + ": " + r.detail)
    }

  // ----- acceptance and the frozen counts, through the normal entry point -----

  private def assertFrozenCounts(f: Fixture, e: ValidatedExport): Unit = {
    // In order: works, mention nodes, mention-to-work edges, mention-pair edges.
    val works = e.works.count()
    val mentionNodes = e.authorships.map(_.mentionId.value).distinct().count()
    val mentionToWorkEdges = e.authorships
      .map(a => (a.workId.value, a.mentionId.value))
      .join(e.works.map(w => (w.workId.value, ())))
      .count()
    val mentionPairEdges = e.pairs.count()
    info(
      f.name + ": works " + works + ", mention nodes " + mentionNodes + ", mention-to-work edges " +
        mentionToWorkEdges + ", mention-pair edges " + mentionPairEdges
    )
    assertResult(f.works)(works)
    assertResult(f.mentions)(mentionNodes)
    assertResult(f.edges)(mentionToWorkEdges)
    assertResult(f.pairs)(mentionPairEdges)

    assertResult(f.works)(e.teams.count())
    assertResult(f.mentions)(e.authorships.count())

    val isolated = e.authorships
      .map(a => (a.mentionId.value, ()))
      .subtractByKey(
        e.pairs.flatMap(p => Iterator((p.mentionIdA.value, ()), (p.mentionIdB.value, ())))
      )
      .count()
    val zeroAuthor = e.works.filter(_.authors.size == 0).count()
    info(f.name + ": isolated mentions " + isolated + ", zero-author works " + zeroAuthor)
    assertResult(f.isolated)(isolated)
    assertResult(f.zeroAuthor)(zeroAuthor)

    val years = f.years
    assertResult(0L)(
      countMismatches(sc, e.works.map(w => label(w.year)), years.map(y => (y._1, y._2)))
    )
    assertResult(0L)(
      countMismatches(sc, e.teams.map(t => label(t.year)), years.map(y => (y._1, y._2)))
    )
    assertResult(0L)(
      countMismatches(sc, e.authorships.map(a => label(a.year)), years.map(y => (y._1, y._3)))
    )
    assertResult(0L)(
      countMismatches(sc, e.pairs.map(p => label(p.year)), years.map(y => (y._1, y._4)))
    )
    assertResult(f.partitionDirs)(
      (
        e.works.map(w => label(w.year)).distinct().count(),
        e.teams.map(t => label(t.year)).distinct().count(),
        e.authorships.map(a => label(a.year)).distinct().count(),
        e.pairs.map(p => label(p.year)).distinct().count()
      )
    )
    assertResult(0L)(countMismatches(sc, e.teams.map(_.teamSize), f.histogram))
  }

  test("S2 is accepted through open, with the frozen counts in order") {
    val e = accepted(fixtureRoot(S2))
    assertFrozenCounts(S2, e)
    e.unpersist()
  }

  test("S1 is accepted through open, with the frozen counts in order") {
    val e = accepted(fixtureRoot(S1))
    assertFrozenCounts(S1, e)
    // The null-year partition holds works and teams only.
    assertResult(3L)(e.works.filter(_.year == None).count())
    assertResult(3L)(e.teams.filter(_.year == None).count())
    assertResult(0L)(e.authorships.filter(_.year == None).count())
    assertResult(0L)(e.pairs.filter(_.year == None).count())
    e.unpersist()
  }

  test("the validated manifest is the pinned 4J-C manifest, mention level, with its run IDs") {
    Seq(S2, S1).foreach { f =>
      val root = fixtureRoot(f)
      assertResult(f.manifestSha256)(sha256(Files.readAllBytes(manifestPath(root))))
      val m = accepted(root).manifest
      assertResult(ExportLevel.Mention)(m.content.level)
      assertResult(f.snapshot)(m.content.snapshot)
      assertResult(f.evidenceClass)(m.content.evidenceClass.wire)
      assertResult(f.exportRunId)(m.run.exportRunId.value)
      assertResult(f.upstreamRunId)(m.run.upstream.runId.value)
      assertResult(ProducingCommit)(m.run.producingCommit)
    }
  }

  // ----- per-work mention semantics (H-B) -----

  private def assertMentionSemantics(e: ValidatedExport): Unit = {
    // Mention IDs are distinct per occurrence.
    val occurrences = e.works.flatMap(_.authors.map(_.mentionId.value))
    assertResult(occurrences.count())(occurrences.distinct().count())
    assertResult(e.authorships.count())(e.authorships.map(_.mentionId.value).distinct().count())
    // Each mention has exactly one work.
    val worksPerMention = e.authorships
      .map(a => (a.mentionId.value, a.workId.value))
      .union(e.works.flatMap(w => w.authors.map(a => (a.mentionId.value, w.workId.value))))
      .distinct()
      .map { case (m, _) => (m, 1L) }
      .reduceByKey(_ + _)
    assertResult(0L)(worksPerMention.filter(_._2 != 1L).count())
    // Pairs lie within one work, and no pair crosses works.
    val mentionWork = e.authorships.map(a => (a.mentionId.value, a.workId.value))
    val endpointsWork = e.pairs
      .map(p => (p.mentionIdA.value, (p.mentionIdB.value, p.workId.value)))
      .join(mentionWork)
      .map { case (_, ((b, pairWork), workA)) => (b, (pairWork, workA)) }
      .join(mentionWork)
    assertResult(e.pairs.count())(endpointsWork.count())
    assertResult(0L)(
      endpointsWork
        .filter { case (_, ((pairWork, workA), workB)) =>
          workA != pairWork || workB != pairWork
        }
        .count()
    )
    // Multiplicity 1, and each unordered pair appears once in canonical order only.
    val ordered = e.pairs.map(p => (p.mentionIdA.value, p.mentionIdB.value))
    assertResult(e.pairs.count())(ordered.distinct().count())
    assertResult(0L)(ordered.map(_.swap).intersection(ordered).count())
    assertResult(0L)(
      e.pairs.filter(p => UnsignedUtf8.compare(p.mentionIdA.value, p.mentionIdB.value) >= 0).count()
    )
    // Each work's pairs are exactly C(n, 2) of its team.
    val expectedPairs = e.teams.map(t => (t.workId.value, t.teamSize.toLong * (t.teamSize - 1) / 2))
    val actualPairs = e.pairs.map(p => (p.workId.value, 1L)).reduceByKey(_ + _)
    assertResult(0L)(
      expectedPairs
        .leftOuterJoin(actualPairs)
        .filter { case (_, (n, a)) => a.getOrElse(0L) != n }
        .count()
    )
  }

  test("S2 and S1 keep per-work mention semantics") {
    Seq(S2, S1).foreach { f =>
      val e = accepted(fixtureRoot(f))
      assertMentionSemantics(e)
      e.unpersist()
    }
  }

  test("S2 traced example dblp:conf/igarss/ChenHW17: 1 work, 3 mentions, 3 mention-pair edges") {
    val e = accepted(fixtureRoot(S2))
    val work = "dblp:conf/igarss/ChenHW17"
    val m0 = "mnt1:127334e7f24d8d50ca5b4c1c2b45d4a4"
    val m1 = "mnt1:c787b8174b7cddb3fe877737a62b493d"
    val m2 = "mnt1:14af081080bd78e4a7b776412f97b239"
    assertResult(1L)(e.works.filter(_.workId.value == work).count())
    val triples = e.authorships
      .filter(_.workId.value == work)
      .map(a => (a.position, a.mentionId.value, a.year))
    assertResult(0L)(
      bothWays(
        triples,
        sc.parallelize(
          Seq[(Int, String, Option[Int])](
            (0, m0, Some(2017)),
            (1, m1, Some(2017)),
            (2, m2, Some(2017))
          )
        )
      ).count()
    )
    val pairs = e.pairs
      .filter(_.workId.value == work)
      .map(p => (p.mentionIdA.value, p.mentionIdB.value, p.positionA, p.positionB))
    val expected = sc.parallelize(Seq((m0, m2, 0, 2), (m0, m1, 0, 1), (m2, m1, 2, 1)))
    assertResult(3L)(pairs.count())
    assertResult(0L)(bothWays(pairs, expected).count())
    e.unpersist()
  }

  private def bothWays[T](a: RDD[T], b: RDD[T]): RDD[T] = a.subtract(b).union(b.subtract(a))

  // ----- the closed fixture set and its sidecar (14 B-7 (c), criterion 14) -----

  test(
    "each fixture holds exactly its listed part files, the manifest and fixture-provenance.json"
  ) {
    Seq(S2, S1).foreach { f =>
      val root = fixtureRoot(f)
      val listed = readManifest(root).run.files.map(_.path).toSet
      val present = files(root).map(p => relative(root, p)).toSet
      assertResult(listed ++ Set(GraphExportManifest.FileName, "fixture-provenance.json"))(present)
    }
  }

  test("no fixture file holds an absolute path, at text or JSON-string level") {
    Seq(S2, S1).foreach { f =>
      val root = fixtureRoot(f)
      val problems = files(root).flatMap(p => absoluteProblems(p).map(relative(root, p) + ": " + _))
      assert(problems.isEmpty, problems.mkString("\n"))
    }
  }

  test("fixture-provenance.json records the pinned run, commit, inventory pin and attribution") {
    Seq(S2, S1).foreach { f =>
      val root = fixtureRoot(f)
      val tree = ok(
        WireJson.parse(
          new String(Files.readAllBytes(root.resolve("fixture-provenance.json")), UTF_8)
        )
      )
      val fields = tree match {
        case WObject(fs) => fs.toMap
        case other       => fail("not an object: " + other)
      }
      def str(key: String): String = fields.get(key) match {
        case Some(WString(s)) => s
        case other            => fail(key + ": " + other)
      }
      assertResult(f.exportRunId)(str("exportRunId"))
      assertResult(f.upstreamRunId)(str("upstreamRunId"))
      assertResult(f.snapshot)(str("snapshot"))
      assertResult(f.evidenceClass)(str("evidenceClass"))
      assertResult(ProducingCommit)(str("producingCommit"))
      assertResult(f.manifestSha256)(str("graphExportManifestSha256"))
      assert(str("producingTree").contains("pre-repair 4J-C J09 code"))
      assert(str("orcidAttribution").contains("works.authors[].sourceAuthorIds"))
      val runs = fields("fixtureRuns") match {
        case WObject(fs) => fs.toMap
        case other       => fail("fixtureRuns: " + other)
      }
      assertResult(Some(WString(FixtureRunsPin)))(runs.get("sha256"))
      assertResult(f.name == "S1")(fields.get("declarations").exists(_ != WNull))
    }
  }

  // ----- the no-collect proof (16 C-5) -----

  test("every reader job is a count, and a collect control in another group is seen as collect") {
    val recorder = new JobRecorder
    sc.addSparkListener(recorder)
    try {
      val before = sc.getLocalProperty("spark.jobGroup.id")
      Seq(S2, S1).foreach(f => accepted(fixtureRoot(f)).unpersist())
      assertResult(before)(sc.getLocalProperty("spark.jobGroup.id"))

      sc.setJobGroup(ControlGroup, "positive control", interruptOnCancel = false)
      try assertResult(Vector(1, 2, 3, 4))(sc.parallelize(1 to 4, 2).collect().toVector)
      finally sc.clearJobGroup()

      // Bounded wait: the listener bus delivers events in order, so once the control job is seen,
      // every earlier reader job has been seen too.
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (recorder.inGroup(ControlGroup).isEmpty && System.nanoTime() < deadline)
        Thread.sleep(20L)

      val control = recorder.inGroup(ControlGroup)
      assert(control.nonEmpty, "the control job was not observed within 30 s")
      assert(control.forall(_.startsWith("collect at ")), control.mkString("\n"))

      val reader = recorder.inGroup(GraphExportReader.JobGroupId)
      info("reader jobs observed for two accepted opens: " + reader.size)
      reader.distinct.sorted.foreach(name => info("reader call site: " + name))
      // 11 counts per accepted open: 1 (stage 3) + 3 (stage 4) + 1 (stage 5) + 6 (stage 6). The
      // F-2 repair merged the stage-3 read into the stage-4 read: stage 3's count now materializes
      // the single persisted read, and no job was added or removed, so the number stays 22.
      assertResult(22)(reader.size)
      assert(
        reader.forall(n => n.startsWith("count at GraphExportReader.scala:")),
        reader.mkString("\n")
      )
    } finally sc.removeSparkListener(recorder)
  }

  // ----- the class-load probe -----

  test("the Hadoop-module gate class does not load on the driver or in tasks") {
    assert(classLoads("scholarchain.spark.GraphExportReader$"), "positive control")
    assert(classLoads("scholarchain.domain.GraphExportManifest$"), "core212 contract")
    assert(!classLoads(HadoopGateClass))
    val probe = HadoopGateClass
    assertResult(0L)(sc.parallelize(0 until 4, 4).filter(_ => classLoads(probe)).count())
    assertResult(4L)(
      sc.parallelize(0 until 4, 4)
        .filter(_ => classLoads("scholarchain.spark.GraphExportReader$"))
        .count()
    )
  }

  // ----- accepted variants on temporary copies -----

  test(
    "a real-export root with _SUCCESS, job-completion.json and valid .crc sidecars is accepted"
  ) {
    val root = freshCopy(S2)
    writeWithChecksum(root.resolve("_SUCCESS"), Array.emptyByteArray)
    Files.write(root.resolve("job-completion.json"), "never read as data".getBytes(UTF_8))
    val part = fileOf(root, ExportTable.Pairs, "2017")
    writeWithChecksum(root.resolve(part), Files.readAllBytes(root.resolve(part)))
    val partPath = root.resolve(part)
    assert(Files.exists(root.resolve("._SUCCESS.crc")))
    assert(Files.exists(partPath.resolveSibling("." + partPath.getFileName + ".crc")))
    accepted(root).unpersist()
  }

  test("only maskedDigest rewritten: Spark accepts (H-C (7), the reader does not verify it)") {
    val root = freshCopy(S2)
    val m = readManifest(root)
    val tables = m.content.tables.map { t =>
      if (t.name == ExportTable.Pairs) table(t)(digest = sha256("not the digest".getBytes(UTF_8)))()
      else t
    }
    writeManifest(root, withContent(m)(tables = tables))
    accepted(root).unpersist()
  }

  test("a synthetic null-year work with an authorship row is accepted in the null partition") {
    val root = freshCopy(S2)
    val moved = Vector(ExportTable.Works, ExportTable.Teams, ExportTable.Authorships)
    val m = readManifest(root)
    val renamed: Map[String, (ExportTable, String, Array[Byte])] = moved.map { t =>
      val rel = fileOf(root, t, "1973")
      val name = rel.split("/")(2)
      val bytes = linesOf(Files.readAllBytes(root.resolve(rel)))
        .map(line => editFields(line)(set("year", WNull)) + "\n")
        .mkString
        .getBytes(UTF_8)
      val target = t.wire + "/year=" + Null + "/" + name
      Files.createDirectories(root.resolve(target).getParent)
      Files.write(root.resolve(target), bytes)
      Files.delete(root.resolve(rel))
      Files.delete(root.resolve(rel).getParent)
      rel -> ((t, target, bytes))
    }.toMap
    // Files and partitions change together, so the manifest is rebuilt in one validated step. The
    // null token sorts after every year, so it is appended; files keep J09's ascending path order.
    val files = m.run.files
      .map { f =>
        renamed.get(f.path) match {
          case Some((t, target, bytes)) =>
            ok(GraphExportFile.create(t, target, bytes.length.toLong, sha256(bytes)))
          case None => f
        }
      }
      .sortWith((a, b) => UnsignedUtf8.compare(a.path, b.path) < 0)
    val tables = m.content.tables.map { t =>
      if (moved.contains(t.name))
        table(t)()(t.partitions.filter(_.value != "1973") :+ partition(Null, 1L))
      else t
    }
    writeManifest(root, rebuild(m, tables, files))
    val e = accepted(root)
    assertResult(1L)(e.authorships.filter(_.year == None).count())
    assertResult(1L)(e.works.filter(_.year == None).count())
    assertResult(1L)(e.teams.filter(_.year == None).count())
    assertResult(0L)(e.works.filter(_.year == Some(1973)).count())
    e.unpersist()
  }

  // ----- every refusal of B-2.2 and S-3, each on a temporary copy -----

  private def authorships2017(root: JPath): String = fileOf(root, ExportTable.Authorships, "2017")
  private def pairs2017(root: JPath): String = fileOf(root, ExportTable.Pairs, "2017")
  private def teams2017(root: JPath): String = fileOf(root, ExportTable.Teams, "2017")

  private def editFirstLine(root: JPath, rel: String)(f: String => String): Unit =
    rewriteLines(root, rel)(ls => f(ls(0)) +: ls.drop(1))

  private val refusalCases: Vector[RefusalCase] = Vector(
    // Stage 1 (19 S-3).
    RefusalCase(
      "the final manifest is absent",
      S2,
      RefusalCode.NotPublished,
      r => Files.delete(manifestPath(r))
    ),
    RefusalCase(
      "only _graph-export-manifest.json.tmp is present",
      S2,
      RefusalCode.NotPublished,
      r => {
        Files.move(manifestPath(r), r.resolve("_graph-export-manifest.json.tmp")); ()
      }
    ),
    RefusalCase(
      "only _graph-export-manifest.json.revoked is present",
      S2,
      RefusalCode.NotPublished,
      r => {
        Files.move(manifestPath(r), r.resolve("_graph-export-manifest.json.revoked")); ()
      }
    ),
    RefusalCase(
      "the export root is absent",
      S2,
      RefusalCode.NotPublished,
      r => {
        Files.move(r, r.resolveSibling("moved-away")); ()
      }
    ),
    RefusalCase(
      "a .tmp manifest sits beside the final one",
      S2,
      RefusalCode.AmbiguousCompletion,
      r => {
        Files.copy(manifestPath(r), r.resolve("_graph-export-manifest.json.tmp")); ()
      }
    ),
    RefusalCase(
      "a .revoked manifest sits beside the final one",
      S2,
      RefusalCode.AmbiguousCompletion,
      r => {
        Files.copy(manifestPath(r), r.resolve("_graph-export-manifest.json.revoked")); ()
      }
    ),
    RefusalCase(
      "schemaVersion graph-export-manifest-v2",
      S2,
      RefusalCode.UnsupportedManifestSchema,
      r => editManifestText(r)(replaceOnce("graph-export-manifest-v1", "graph-export-manifest-v2"))
    ),
    RefusalCase(
      "truncated manifest JSON",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(t => t.substring(0, t.length - 10))
    ),
    RefusalCase(
      "manifest bytes are not UTF-8",
      S2,
      RefusalCode.ManifestMalformed,
      r => {
        Files.write(
          manifestPath(r),
          Array[Byte](0xc3.toByte, 0x28.toByte) ++ Files.readAllBytes(manifestPath(r))
        );
        ()
      }
    ),
    RefusalCase(
      "no schemaVersion",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(replaceOnce("\"schemaVersion\":\"graph-export-manifest-v1\",", ""))
    ),
    RefusalCase(
      "a validator failure (workNodeCount 11)",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(replaceOnce("\"workNodeCount\":10", "\"workNodeCount\":11"))
    ),
    RefusalCase(
      "level RESEARCHER (withdrawn stage-1 NOT_MENTION_LEVEL)",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(replaceOnce("\"level\":\"MENTION\"", "\"level\":\"RESEARCHER\""))
    ),
    RefusalCase(
      "evidence class REAL_API_SAMPLE (withdrawn REFUSED_EVIDENCE_CLASS)",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(replaceOnce("\"REAL_RESERIALIZED\"", "\"REAL_API_SAMPLE\""))
    ),
    RefusalCase(
      "record schema work-v2 (withdrawn UNSUPPORTED_TABLE_SCHEMA)",
      S2,
      RefusalCode.ManifestMalformed,
      r =>
        editManifestText(r)(
          replaceOnce("\"recordSchemaVersion\":\"work-v1\"", "\"recordSchemaVersion\":\"work-v2\"")
        )
    ),
    RefusalCase(
      "table set changed (withdrawn TABLE_SET_MISMATCH)",
      S2,
      RefusalCode.ManifestMalformed,
      r => editManifestText(r)(replaceOnce("{\"name\":\"pairs\"", "{\"name\":\"edges\""))
    ),
    // Stage 2 (14 B-7 (b)).
    RefusalCase(
      "a listed partition directory is absent",
      S2,
      RefusalCode.MissingPartition,
      r => {
        val part = r.resolve(pairs2017(r)); Files.delete(part); Files.delete(part.getParent)
      }
    ),
    RefusalCase(
      "an unlisted year directory",
      S2,
      RefusalCode.ExtraPartition,
      r => {
        Files.createDirectories(r.resolve("pairs/year=1973")); ()
      }
    ),
    RefusalCase(
      "a listed part file is absent",
      S2,
      RefusalCode.MissingFile,
      r => Files.delete(r.resolve(pairs2017(r)))
    ),
    RefusalCase(
      "a listed part file is absent (S1, a two-file partition)",
      S1,
      RefusalCode.MissingFile,
      r => Files.delete(r.resolve("works/year=2011/part-r-00001"))
    ),
    RefusalCase(
      "an unlisted part file in a listed partition",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        val part = r.resolve(pairs2017(r)); Files.copy(part, part.resolveSibling("part-r-00009"));
        ()
      }
    ),
    RefusalCase(
      "an unlisted root file",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        Files.write(r.resolve("notes.txt"), "x".getBytes(UTF_8)); ()
      }
    ),
    RefusalCase(
      "an unlisted _-prefixed root directory",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        Files.createDirectories(r.resolve("_temporary")); ()
      }
    ),
    RefusalCase(
      "a hidden file in a partition directory",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        Files
          .write(r.resolve(pairs2017(r)).resolveSibling(".part-r-00000.swp"), "x".getBytes(UTF_8));
        ()
      }
    ),
    RefusalCase(
      "a .crc sidecar of no permitted root file",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        Files.write(r.resolve(".stray.crc"), "x".getBytes(UTF_8)); ()
      }
    ),
    RefusalCase(
      "a file directly in a table directory",
      S2,
      RefusalCode.UnlistedFile,
      r => {
        Files.write(r.resolve("works/README"), "x".getBytes(UTF_8)); ()
      }
    ),
    // Stage 3.
    RefusalCase(
      "one byte flipped, same length",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val p = r.resolve(pairs2017(r)); val b = Files.readAllBytes(p); b(10) = (b(10) ^ 1).toByte
        Files.write(p, b); ()
      }
    ),
    RefusalCase(
      "one byte appended",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val p = r.resolve(pairs2017(r)); Files.write(p, Files.readAllBytes(p) :+ '\n'.toByte); ()
      }
    ),
    RefusalCase(
      "a listed sha256 set to another valid value (S-6 row 3)",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val rel = pairs2017(r)
        writeManifest(
          r,
          withFiles(readManifest(r))(
            _.map(f =>
              if (f.path == rel)
                ok(
                  GraphExportFile.create(f.table, f.path, f.bytes, sha256("other".getBytes(UTF_8)))
                )
              else f
            )
          )
        )
      }
    ),
    RefusalCase(
      "a listed byte count raised by one",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val rel = pairs2017(r)
        writeManifest(
          r,
          withFiles(readManifest(r))(
            _.map(f =>
              if (f.path == rel) ok(GraphExportFile.create(f.table, f.path, f.bytes + 1L, f.sha256))
              else f
            )
          )
        )
      }
    ),
    RefusalCase(
      "a Hadoop .crc sidecar disagrees with bytes the manifest lists",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val rel = pairs2017(r)
        writeWithChecksum(r.resolve(rel), Files.readAllBytes(r.resolve(rel)))
        rewritePart(r, rel) { b =>
          val c = b.clone(); c(10) = (c(10) ^ 1).toByte; c
        }
      }
    ),
    // Stage 4 (B-12 for NOT_MENTION_LEVEL).
    RefusalCase(
      "a row that is not JSON",
      S2,
      RefusalCode.RowDecodeFailed,
      r => editFirstLine(r, pairs2017(r))(_ => "{not json")
    ),
    RefusalCase(
      "researcherId without a resolution fails the codec",
      S2,
      RefusalCode.RowDecodeFailed,
      r =>
        editFirstLine(r, authorships2017(r))(l =>
          editFields(l)(set("researcherId", WString("scr1:0123456789abcdef0123456789abcdef")))
        )
    ),
    RefusalCase(
      "an unknown row schema",
      S2,
      RefusalCode.RowDecodeFailed,
      r => editFirstLine(r, authorships2017(r))(replaceOnce("authorship-v1", "authorship-v9"))
    ),
    RefusalCase(
      "a row that is not the canonical encoding",
      S2,
      RefusalCode.RowDecodeFailed,
      r => editFirstLine(r, authorships2017(r))(l => "{ " + l.substring(1))
    ),
    RefusalCase(
      "a CRLF line ending",
      S2,
      RefusalCode.RowDecodeFailed,
      r => editFirstLine(r, authorships2017(r))(_ + "\r")
    ),
    RefusalCase(
      "bytes after the last LF",
      S2,
      RefusalCode.RowDecodeFailed,
      r => rewritePart(r, authorships2017(r))(b => b.dropRight(1))
    ),
    RefusalCase(
      "a row that is not UTF-8",
      S2,
      RefusalCode.RowDecodeFailed,
      r =>
        rewritePart(r, fileOf(r, ExportTable.Works, "2017")) { b =>
          val text = new String(b, UTF_8); val i = text.indexOf("\"title\":\"") + 9
          b.take(i) ++ Array(0xff.toByte) ++ b.drop(i)
        }
    ),
    RefusalCase(
      "a year that differs from its directory",
      S2,
      RefusalCode.RowPartitionMismatch,
      r => editFirstLine(r, authorships2017(r))(l => editFields(l)(set("year", WNumber("2016"))))
    ),
    RefusalCase(
      "a null-year authorship row in a year directory",
      S2,
      RefusalCode.RowPartitionMismatch,
      r => editFirstLine(r, authorships2017(r))(l => editFields(l)(set("year", WNull)))
    ),
    RefusalCase(
      "an ACCEPTED researcherId on an authorship",
      S2,
      RefusalCode.NotMentionLevel,
      r =>
        editFirstLine(r, authorships2017(r))(l =>
          editFields(l)(fs =>
            set("confidence", WNumber("0.9"))(
              set("resolution", WString("ACCEPTED"))(
                set("researcherId", WString("scr1:0123456789abcdef0123456789abcdef"))(fs)
              )
            )
          )
        )
    ),
    RefusalCase(
      "a resolution without a researcherId",
      S2,
      RefusalCode.NotMentionLevel,
      r =>
        editFirstLine(r, authorships2017(r))(l =>
          editFields(l)(set("resolution", WString("UNRESOLVED")))
        )
    ),
    RefusalCase(
      "an orcid:-prefixed sourceAuthorIds value",
      S2,
      RefusalCode.NotMentionLevel,
      r =>
        editFirstLine(r, fileOf(r, ExportTable.Works, "2022"))(
          replaceOnce("\"sourceAuthorIds\":[\"0000-", "\"sourceAuthorIds\":[\"orcid:0000-")
        )
    ),
    // Stage 5.
    RefusalCase(
      "pairs rowCount, one partition and mentionPairEdgeCount + 1 (S-6 row 2)",
      S2,
      RefusalCode.CountMismatch,
      r => {
        val m = readManifest(r)
        val tables = m.content.tables.map { t =>
          if (t.name == ExportTable.Pairs)
            table(t)(rowCount = t.rowCount + 1L)(
              t.partitions
                .map(p => if (p.value == "2017") partition(p.value, p.rowCount + 1L) else p)
            )
          else t
        }
        writeManifest(
          r,
          withContent(m)(
            tables = tables,
            mentionPairEdgeCount = m.content.mentionPairEdgeCount + 1L
          )
        )
      }
    ),
    RefusalCase(
      "isolatedMentionCount + 1",
      S2,
      RefusalCode.CountMismatch,
      r => {
        val m = readManifest(r);
        writeManifest(r, withContent(m)(isolated = m.content.isolatedMentionCount + 1L))
      }
    ),
    RefusalCase(
      "zeroAuthorWorkCount + 1",
      S2,
      RefusalCode.CountMismatch,
      r => {
        val m = readManifest(r);
        writeManifest(r, withContent(m)(zeroAuthor = m.content.zeroAuthorWorkCount + 1L))
      }
    ),
    RefusalCase(
      "a pairs row removed, file entry updated, counts not",
      S2,
      RefusalCode.CountMismatch,
      r => rewriteLines(r, pairs2017(r))(_.drop(1))
    ),
    // Stage 6 (14 B-14 and 12 section 8 step 6).
    RefusalCase(
      "a team's mention order differs from its work",
      S2,
      RefusalCode.CrossTableMismatch,
      r =>
        editFirstLine(r, teams2017(r)) { l =>
          editFields(l)(fs =>
            fs.map {
              case ("mentionIds", WArray(items)) =>
                ("mentionIds", WArray(items(1) +: items(0) +: items.drop(2)))
              case other => other
            }
          )
        }
    ),
    RefusalCase(
      "a pair row duplicated in place of another",
      S2,
      RefusalCode.CrossTableMismatch,
      r => rewriteLines(r, pairs2017(r))(ls => ls(0) +: ls(0) +: ls.drop(2))
    ),
    RefusalCase(
      "an authorship position differs from its team",
      S2,
      RefusalCode.CrossTableMismatch,
      r => editFirstLine(r, authorships2017(r))(l => editFields(l)(set("position", WNumber("5"))))
    ),
    RefusalCase(
      "a team names a work the works table lacks",
      S2,
      RefusalCode.CrossTableMismatch,
      r =>
        editFirstLine(r, teams2017(r))(
          replaceOnce("dblp:conf/igarss/ChenHW17", "dblp:conf/igarss/OtherHW17")
        )
    ),
    // 4J-D-SE-2, F-4: A3's wider scope, and combined faults decided by the earliest code.
    RefusalCase(
      "A3: _other.tmp sits beside the final manifest",
      S2,
      RefusalCode.AmbiguousCompletion,
      r => {
        Files.write(r.resolve("_other.tmp"), "x".getBytes(UTF_8)); ()
      }
    ),
    RefusalCase(
      "combined stage 2: missing partition, extra partition, missing file and unlisted root file",
      S2,
      RefusalCode.MissingPartition,
      r => {
        val part = r.resolve(pairs2017(r)); Files.delete(part); Files.delete(part.getParent)
        Files.createDirectories(r.resolve("pairs/year=1973"))
        Files.delete(r.resolve(authorships2017(r)))
        Files.write(r.resolve("notes.txt"), "x".getBytes(UTF_8)); ()
      }
    ),
    RefusalCase(
      "combined stage 2: missing file and unlisted root file",
      S2,
      RefusalCode.MissingFile,
      r => {
        Files.delete(r.resolve(authorships2017(r)))
        Files.write(r.resolve("notes.txt"), "x".getBytes(UTF_8)); ()
      }
    ),
    RefusalCase(
      "combined stage 4: a decode failure in pairs and NOT_MENTION_LEVEL in authorships",
      S2,
      RefusalCode.RowDecodeFailed,
      r => {
        editFirstLine(r, authorships2017(r))(l =>
          editFields(l)(set("resolution", WString("UNRESOLVED")))
        )
        editFirstLine(r, pairs2017(r))(_ => "{not json")
      }
    ),
    RefusalCase(
      "combined stage 4: a partition mismatch in authorships and NOT_MENTION_LEVEL in works",
      S2,
      RefusalCode.RowPartitionMismatch,
      r => {
        editFirstLine(r, fileOf(r, ExportTable.Works, "2022"))(
          replaceOnce("\"sourceAuthorIds\":[\"0000-", "\"sourceAuthorIds\":[\"orcid:0000-")
        )
        editFirstLine(r, authorships2017(r))(l => editFields(l)(set("year", WNumber("2016"))))
      }
    ),
    // 4J-D-SE-2, F-2: a canonical row rewrite before open, manifest entry not updated.
    RefusalCase(
      "a row rewritten canonically (IDs and year kept), file entry not updated",
      S2,
      RefusalCode.FileDigestMismatch,
      r => {
        val (rel, bytes) = retitledWorks2017(r); Files.write(r.resolve(rel), bytes); ()
      }
    )
  )

  test("the refusal cases cover every reader refusal code") {
    assertResult(RefusalCode.values.toSet)(refusalCases.map(_.code).toSet)
  }

  refusalCases.foreach { c =>
    test("refuses " + c.code.wire + " (stage " + c.code.stage + "): " + c.name) {
      val root = freshCopy(c.fixture)
      c.mutate(root)
      open(root) match {
        case Left(r)  => assertResult(c.code)(r.code)
        case Right(e) =>
          e.unpersist()
          fail("accepted; expected " + c.code.wire)
      }
    }
  }

  // ----- F-2: the exposed rows are bound to the hashed bytes -----

  test("F-2 control: the canonical row rewrite with its file entry updated is accepted") {
    // So the rewrite used below changes nothing stages 4 to 6 can see; only the digest binds it.
    val root = freshCopy(S2)
    val (rel, bytes) = retitledWorks2017(root)
    rewritePart(root, rel)(_ => bytes)
    val e = accepted(root)
    assertResult(1L)(e.works.filter(_.title == "A rewritten title").count())
    e.unpersist()
  }

  test("F-2: a file rewritten after open fails the job on recompute and yields no row") {
    val root = freshCopy(S2)
    val e = accepted(root)
    val (rel, bytes) = retitledWorks2017(root)
    val manifestBefore = Files.readAllBytes(manifestPath(root))
    Files.write(root.resolve(rel), bytes)
    // Still cached: the handles serve the validated rows, and nothing re-reads the file.
    assertResult(S2.works)(e.works.count())
    assertResult(0L)(e.works.filter(_.title == "A rewritten title").count())
    // Force a recompute: every handle re-reads every listed file, and the changed one throws.
    e.unpersist()
    val handles: Vector[(String, () => Long)] = Vector(
      "works" -> (() => e.works.count()),
      "authorships" -> (() => e.authorships.count()),
      "teams" -> (() => e.teams.count()),
      "pairs" -> (() => e.pairs.count()),
      "works with the rewritten title" -> (() =>
        e.works.filter(_.title == "A rewritten title").count()
      )
    )
    handles.foreach { case (name, job) =>
      val thrown = intercept[SparkException](job())
      val text = thrown.getMessage
      assert(text.contains("ListedFileChangedException"), name + ": " + text)
      assert(text.contains("listed file changed after validation"), name + ": " + text)
      assert(text.contains(rel), name + ": " + text)
    }
    assert(java.util.Arrays.equals(manifestBefore, Files.readAllBytes(manifestPath(root))))
  }

  // ----- F-1: each stage-6 check below is the only one that sees its fault -----

  private def crossTableDifferences(root: JPath): Vector[(String, Long)] = {
    val rows = GraphExportReader.verified(
      GraphExportReader.readFiles(sc, hadoopPath(root), readManifest(root))
    )
    GraphExportReader
      .crossTableChecks(GraphExportReader.handlesOf(rows))
      .map { case (name, check) => name -> check() }
  }

  private val isolationCases: Vector[(String, JPath => Unit, String)] = Vector(
    (
      "the 2017 and 2022 team rows swap partitions, relabelled (year)",
      swapTeamYears _,
      GraphExportReader.YearCheck
    ),
    (
      "a paired mention's authorship line duplicated, counts raised (multiplicity)",
      duplicatePairedAuthorship _,
      GraphExportReader.MultiplicityCheck
    )
  )

  isolationCases.foreach { case (name, mutate, check) =>
    test("refuses CROSS_TABLE_MISMATCH (stage 6), caught only by " + check + ": " + name) {
      val root = freshCopy(S2)
      mutate(root)
      val differences = crossTableDifferences(root)
      differences.foreach { case (n, d) => info(n + ": " + d) }
      assertResult(6)(differences.size)
      assertResult(Vector(check))(differences.filter(_._2 > 0L).map(_._1))
      open(root) match {
        case Left(r) =>
          assertResult(RefusalCode.CrossTableMismatch)(r.code)
          assert(r.detail.startsWith(check + ": "), r.detail)
        case Right(e) =>
          e.unpersist()
          fail("accepted; expected CROSS_TABLE_MISMATCH")
      }
    }
  }

  test("the literal teams 2017-to-2016 move is MANIFEST_MALFORMED by the core validator") {
    // Read-only use of the tracked manifest: nothing is written.
    val m = readManifest(fixtureRoot(S2))
    val c = m.content
    val tables = c.tables.map { t =>
      if (t.name == ExportTable.Teams)
        table(t)()(
          t.partitions.map(p => if (p.value == "2017") partition("2016", p.rowCount) else p)
        )
      else t
    }
    val built = GraphExportContent.create(
      c.level,
      c.source,
      c.snapshot,
      c.evidenceClass,
      c.upstreamPolicyVersion,
      c.exportPolicyVersion,
      tables,
      c.workNodeCount,
      c.mentionNodeCount,
      c.authoredEdgeCount,
      c.mentionPairEdgeCount,
      c.isolatedMentionCount,
      c.zeroAuthorWorkCount
    )
    built match {
      case Left(errors) =>
        assert(errors.mkString("; ").contains("works and teams must list identical partitions"))
      case Right(_) => fail("the core validator accepted differing works and teams partitions")
    }
  }

  // ----- F-3: A5, the path-metacharacter precondition -----

  test("A5: a root path holding ',' or '*' throws IllegalArgumentException before any read") {
    Files.createDirectories(copiesBase)
    Seq(",", "*").foreach { c =>
      val dir = Files.createTempDirectory(copiesBase, "a5" + c)
      val root = dir.resolve("export")
      copyTree(fixtureRoot(S2), root)
      // An otherwise valid export copy at the metacharacter path.
      val before = sc.getLocalProperty("spark.jobGroup.id")
      val thrown = intercept[IllegalArgumentException](open(root))
      assert(thrown.getMessage.contains("glob character"), thrown.getMessage)
      assertResult(before)(sc.getLocalProperty("spark.jobGroup.id"))
      // An absent root: a read would have given NOT_PUBLISHED, so the check precedes every read.
      val absent = dir.resolve("absent" + c + "root")
      assert(!Files.exists(absent))
      intercept[IllegalArgumentException](open(absent))
    }
  }

  test("the classpath fixtures are unchanged after every case") {
    assertResult(classpathDigests(S2.name))(treeDigests(fixtureRoot(S2)))
    assertResult(classpathDigests(S1.name))(treeDigests(fixtureRoot(S1)))
  }
}
