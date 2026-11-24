package scholarchain.adversarial.spark.collab

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue}

import scala.collection.JavaConverters._

import org.apache.spark.scheduler.{SparkListener, SparkListenerEvent, SparkListenerJobStart}
import org.apache.spark.sql.{DataFrame, Row, SparkSession}
import org.apache.spark.sql.execution.ui.SparkListenerSQLExecutionStart
import org.apache.spark.sql.functions.col

import scholarchain.domain.{IdHash, StableIds, WireJson, WireValue, WorkId}
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.ok

/** TE-1 (PHASE-06-LOCAL-PREP-01) independent fixture builder. SYNTHETIC FIXTURE EVIDENCE; never
  * real researcher evidence. Nothing here reuses spark-engineer's expected-value objects
  * (KnownGraphExpected, Record02Checks) or its KnownGraph fixture encoding; only the
  * LocalSparkSuite session trait, CollabTestSupport.ok/rows and the FixtureMappingSource adapter
  * are reused.
  *
  * Researcher IDs: `scr1:` + the ASCII hex of the name, right-padded with `0` to 32 hex digits. For
  * names without NUL this preserves string order, so "A" < "B" and "BA" < "BB" < "BS" hold for the
  * IDs exactly as for the names, and smallest-ID rules can be calculated on the names.
  *
  * Mention raw names: `X` maps ACCEPTED to researcher X; `X~tag` is an alias of X (ACCEPTED to X);
  * `?tag` is UNRESOLVED; `!tag` is REJECTED; `%tag` is CONFLICT; `^tag` is UNCOVERED (these four
  * carry no researcher). A suffix `@<year>` gives that one mention row its own year (for
  * YEAR_MISMATCH); it is not part of the researcher name.
  */
object Te1 {

  def hex32(s: String): String = {
    val h = s.getBytes(StandardCharsets.US_ASCII).map(b => "%02x".format(b & 0xff)).mkString
    require(h.length <= 32, "name too long for a TE-1 researcher ID: " + s)
    h + ("0" * (32 - h.length))
  }

  def rid(name: String): String = "scr1:" + hex32(name)

  def runId(n: Long): String = "run-" + "%032x".format(n)

  val Upstream: String = runId(0xe1e1L)
  val MappingRun: String = runId(0xe1e2L)
  val Snapshot: String = "te1-synthetic-v0"
  val UpstreamPolicy: String = "te1-synthetic-fixture-v0"

  final case class Work(name: String, year: Option[Int], mentions: Vector[String])

  def work(name: String, year: Int, mentions: String*): Work =
    Work(name, Some(year), mentions.toVector)

  def wid(name: String): String = "dblp:te1/" + name

  def mid(work: String, pos: Int, raw: String): String =
    ok(StableIds.mentionId(ok(WorkId.parse(wid(work))), pos, raw)).value

  def researcherOf(raw: String): Option[String] =
    if ("?!%^".exists(c => raw.startsWith(c.toString))) None
    else Some(raw.takeWhile(c => c != '~' && c != '@'))

  def resolutionOf(raw: String): String =
    raw.headOption match {
      case Some('?') => "UNRESOLVED"
      case Some('!') => "REJECTED"
      case Some('%') => "CONFLICT"
      case Some('^') => "UNCOVERED"
      case _         => "ACCEPTED"
    }

  /** The mention row's year: the work year, unless the raw name ends in `@<year>`. */
  def mentionYear(w: Work, raw: String): Option[Int] =
    raw.indexOf('@') match {
      case -1 => w.year
      case i  => Some(raw.substring(i + 1).toInt)
    }

  def workRows(ws: Vector[Work]): Vector[WorkIn] =
    ws.map(w => WorkIn(wid(w.name), w.year, "DBLP", "te1/" + w.name, Upstream, UpstreamPolicy))

  def mentionRows(ws: Vector[Work]): Vector[MentionIn] =
    for {
      w <- ws
      (raw, i) <- w.mentions.zipWithIndex
    } yield MentionIn(
      wid(w.name),
      mid(w.name, i, raw),
      i,
      mentionYear(w, raw),
      "te1/" + w.name,
      Upstream
    )

  /** Every unordered mention pair of every work, written in POSITION order (not ID order). */
  def pairRows(ws: Vector[Work]): Vector[MentionPairIn] =
    for {
      w <- ws
      i <- w.mentions.indices.toVector
      j <- (i + 1) until w.mentions.size
    } yield MentionPairIn(
      wid(w.name),
      mid(w.name, i, w.mentions(i)),
      mid(w.name, j, w.mentions(j)),
      w.year
    )

  def mappingRows(ws: Vector[Work]): Vector[MappingRow] =
    for {
      w <- ws
      (raw, i) <- w.mentions.zipWithIndex
    } yield MappingRow(
      mid(w.name, i, raw),
      wid(w.name),
      resolutionOf(raw),
      researcherOf(raw).map(rid)
    )

  def provenance: InputProvenance =
    InputProvenance(
      kind = InputProvenance.KindFlatSynthetic,
      root = None,
      manifestSha256 = None,
      exportRunId = None,
      upstreamRunId = Upstream,
      snapshot = Snapshot,
      source = "DBLP",
      evidenceClass = "SYNTHETIC",
      exportPolicyVersion = None,
      upstreamPolicyVersion = UpstreamPolicy,
      workUniverse = "TE-1 SYNTHETIC fixture works; DBLP-shaped work IDs"
    )

  def input(
      spark: SparkSession,
      works: Vector[WorkIn],
      mentions: Vector[MentionIn],
      pairs: Option[Vector[MentionPairIn]],
      workParts: Int = 2,
      mentionParts: Int = 2,
      pairParts: Int = 2
  ): CollabInput = {
    import spark.implicits._
    CollabInput(
      spark.createDataset(works).repartition(workParts),
      spark.createDataset(mentions).repartition(mentionParts),
      pairs.map(p => spark.createDataset(p).repartition(pairParts)),
      provenance
    )
  }

  def inputOf(spark: SparkSession, ws: Vector[Work]): CollabInput =
    input(spark, workRows(ws), mentionRows(ws), Some(pairRows(ws)))

  def mapping(rows: Vector[MappingRow], parts: Int = 2): FixtureMappingSource =
    FixtureMappingSource(rows, MappingRun, Upstream, Snapshot, partitions = parts)

  def config(
      graphRunId: String,
      checkpointDir: String,
      windows: Vector[TimeWindowSpec],
      queries: Vector[PathQuery],
      supplied: Option[SuppliedPartition] = None,
      comparisons: Vector[WindowComparison] = Vector.empty
  ): CollabConfig =
    CollabConfig(
      graphRunId = graphRunId,
      windows = windows,
      pathQueries = queries,
      suppliedPartition = supplied,
      comparisons = comparisons,
      lpa = LpaParams(seed = 0L, maxIterations = 50),
      checkpointDir = checkpointDir,
      checkpointInterval = 4,
      maxComponentIterations = 100,
      maxCorenessRounds = 1000,
      maxPathDepth = 50,
      outputPartitions = 2
    )

  def q(a: String, b: String): PathQuery = PathQuery(rid(a), rid(b))

  // ---- small readers over test-only collected rows -----------------------------------------------

  def strs(r: Row, f: String): Vector[String] =
    if (r.isNullAt(r.fieldIndex(f))) Vector.empty else r.getAs[Seq[String]](f).toVector

  def lng(r: Row, f: String): Long =
    r.get(r.fieldIndex(f)) match {
      case i: java.lang.Integer => i.longValue
      case l: java.lang.Long    => l.longValue
      case other                => throw new IllegalStateException(f + ": " + other)
    }

  def isNull(r: Row, f: String): Boolean = r.isNullAt(r.fieldIndex(f))

  def inWindow(df: DataFrame, w: String): Vector[Row] =
    CollabTestSupport.rows(df.filter(col("window") === w))

  /** Two frames hold the same multiset of rows, columns matched by name. */
  def sameMultiset(a: DataFrame, b: DataFrame): (Long, Long) = {
    val cols = a.columns.sorted.map(col)
    val x = a.select(cols: _*)
    val y = b.select(cols: _*)
    (x.exceptAll(y).count(), y.exceptAll(x).count())
  }

  /** Reduced-fraction equality a/b == c/d. */
  def sameFraction(a: Long, b: Long, c: Long, d: Long): Boolean = a * d == b * c

  def sha256(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
}

/** A minimal JSON navigator over the core strict tree (WireJson), used for the oracle and the run
  * manifest.
  */
object Te1Json {
  import WireValue._

  def parse(text: String): WireValue = ok(WireJson.parse(text))

  implicit final class Nav(val v: WireValue) extends AnyVal {
    def /(key: String): WireValue =
      v match {
        case WObject(fs) =>
          fs.find(_._1 == key).map(_._2).getOrElse(throw new NoSuchElementException(key))
        case other => throw new IllegalStateException("not an object at " + key + ": " + other)
      }
    def has(key: String): Boolean = v match {
      case WObject(fs) => fs.exists(_._1 == key)
      case _           => false
    }
    def fields: Vector[(String, WireValue)] = v match {
      case WObject(fs) => fs
      case other       => throw new IllegalStateException("not an object: " + other)
    }
    def items: Vector[WireValue] = v match {
      case WArray(xs) => xs
      case other      => throw new IllegalStateException("not an array: " + other)
    }
    def str: String = v match {
      case WString(s) => s
      case other      => throw new IllegalStateException("not a string: " + other)
    }
    def long: Long = v match {
      case WNumber(t) => t.toLong
      case other      => throw new IllegalStateException("not a number: " + other)
    }
    def bool: Boolean = v match {
      case WBool(b) => b
      case other    => throw new IllegalStateException("not a boolean: " + other)
    }
    def strings: Vector[String] = items.map(x => new Nav(x).str)
  }

  /** "3/2" -> (3, 2); "2" -> (2, 1). */
  def fraction(s: String): (Long, Long) =
    s.split("/") match {
      case Array(n, d) => (n.trim.toLong, d.trim.toLong)
      case Array(n)    => (n.trim.toLong, 1L)
      case _           => throw new IllegalArgumentException(s)
    }
}

/** An independent job recorder: every started job's group, result-stage call site, and SQL
  * execution ID, plus the physical plan text of every SQL execution.
  */
final class Te1JobRecorder extends SparkListener {
  import Te1JobRecorder.Job

  private val jobs = new ConcurrentLinkedQueue[Job]()
  val plans = new ConcurrentHashMap[String, String]()

  override def onJobStart(event: SparkListenerJobStart): Unit = {
    def prop(k: String): String =
      Option(event.properties).flatMap(p => Option(p.getProperty(k))).getOrElse("")
    val resultStage = event.stageInfos.maxBy(_.stageId)
    jobs.add(Job(prop("spark.jobGroup.id"), resultStage.name, prop("spark.sql.execution.id")))
    ()
  }

  override def onOtherEvent(event: SparkListenerEvent): Unit =
    event match {
      case e: SparkListenerSQLExecutionStart =>
        plans.put(e.executionId.toString, e.physicalPlanDescription)
        ()
      case _ => ()
    }

  def all: Vector[Job] = jobs.asScala.toVector
}

object Te1JobRecorder {
  final case class Job(group: String, callSite: String, executionId: String)
}

/** Which files under a table directory Spark 3.5's file index reads as data, as established by
  * execution in Te1ReaderContractSpec (TE-2) and stated there per variant. A path component (a
  * directory or the file) is skipped when it starts with `.`, ends with `._COPYING_`, or starts
  * with `_` WITHOUT containing `=`. A `_` name that contains `=` (such as `_x=1.snappy.parquet`) is
  * read. Every component below the table directory must pass.
  */
object Te1SparkFiles {

  def componentSkipped(c: String): Boolean =
    (c.startsWith("_") && !c.contains("=")) || c.startsWith(".") || c.endsWith("._COPYING_")

  /** `relToTable` is the path below the table directory, `/`-separated. */
  def readAsData(relToTable: String): Boolean =
    relToTable.split("/").filter(_.nonEmpty).forall(c => !componentSkipped(c))

  /** Legitimate metadata the writer leaves: `_SUCCESS` and the `.<name>.crc` sidecar of an existing
    * file in the same directory.
    */
  def legitimateMetadata(file: java.nio.file.Path): Boolean = {
    val n = file.getFileName.toString
    n == "_SUCCESS" || (n.startsWith(".") && n.endsWith(".crc") &&
      java.nio.file.Files
        .isRegularFile(file.resolveSibling(n.stripPrefix(".").stripSuffix(".crc"))))
  }
}

/** A side-effecting trigger evaluated inside Spark tasks (local mode: same JVM). Used to place a
  * file into a run directory at a chosen moment of CollabOutputs.write.
  */
object Te1Trigger {
  private val fired = new java.util.concurrent.atomic.AtomicBoolean(false)
  @volatile private var condition: () => Boolean = () => false
  @volatile private var action: () => Unit = () => ()

  def arm(when: () => Boolean, act: () => Unit): Unit = {
    fired.set(false)
    condition = when
    action = act
  }

  def disarm(): Unit = arm(() => false, () => ())

  def hasFired: Boolean = fired.get

  def touch(): Unit =
    if (!fired.get && condition() && fired.compareAndSet(false, true)) action()

  /** One row; every evaluation calls touch(). */
  def frame(spark: SparkSession): DataFrame = {
    import spark.implicits._
    spark
      .range(0L, 1L, 1L, 1)
      .as[Long]
      .map { x =>
        Te1Trigger.touch()
        x
      }
      .toDF("x")
  }
}
