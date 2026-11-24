package scholarchain.spark.collab

import java.nio.file.{Files, Path => JPath, Paths, StandardCopyOption}
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

import scala.collection.JavaConverters._

import org.apache.spark.scheduler.{SparkListener, SparkListenerJobStart}
import org.apache.spark.sql.Row
import org.apache.spark.sql.functions.{col, lit, udf}
import org.apache.spark.sql.types.{LongType, StringType, StructField, StructType}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, WireJson}
import scholarchain.domain.WireValue._
import scholarchain.spark.GraphExportReaderSpec.copyTree
import scholarchain.spark.collab.CollabTestSupport._

/** Planting state for the publication test: a UDF on an executor thread (local mode) plants one
  * file once, after the trigger table's own `_SUCCESS` exists, that is during write's readback.
  */
object ReaderHardeningSpecPlant {
  val fired = new AtomicBoolean(false)
  @volatile var success: String = ""
  @volatile var source: String = ""
  @volatile var target: String = ""

  def plant(): Long = {
    if (success.nonEmpty && Files.exists(Paths.get(success)) && fired.compareAndSet(false, true))
      Files.copy(Paths.get(source), Paths.get(target))
    0L
  }
}

/** Planting state for the write-time unread-file test: plants once, on the trigger table's first
  * evaluation (its own write), which comes after every other table is written and before the first
  * listing.
  */
object ReaderHardeningSpecHidden {
  val fired = new AtomicBoolean(false)
  @volatile var tableDir: String = ""

  def plant(): Long = {
    val d = if (tableDir.isEmpty) null else Paths.get(tableDir)
    if (d != null && Files.isDirectory(d) && fired.compareAndSet(false, true)) {
      val s = Files.list(d)
      val part =
        try s.iterator().asScala.find(_.getFileName.toString.startsWith("part-")).get
        finally s.close()
      Files.copy(part, d.resolve(".x.parquet"))
    }
    0L
  }
}

/** SP-4 (record 26): the fail-closed branches of write and readVerified, each with a deterministic
  * test that fails if its branch is removed, plus N2, N3 and N6. SYNTHETIC core fixture w1-w6.
  */
class ReaderHardeningSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("hardening")

  private lazy val result: CollabResult = ok(
    CollabGraph.build(
      spark,
      KnownGraph.inputOf(spark, KnownGraph.Core),
      KnownGraph.mappingOf(KnownGraph.Core),
      KnownGraph.config("run-00000000000000000000000000060698", dir.resolve("cp").toString)
    )
  )

  private lazy val base: JPath = {
    val w = ok(CollabOutputs.write(spark, result, hadoopPath(dir.resolve("base")), Vector.empty))
    assertResult("COMPLETE")(w.status)
    Paths.get(w.runDir.toUri)
  }

  private def copyOf(name: String): JPath = {
    val to = dir.resolve("copy-" + name).resolve("run")
    copyTree(base, to)
    to
  }

  private def code(d: JPath): String =
    CollabOutputs
      .readVerified(spark, hadoopPath(d))
      .left
      .map(_.code)
      .fold(identity, _ => "ACCEPTED")

  private def sha256(p: JPath): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)))

  private def sidecar(p: JPath): JPath = p.resolveSibling("." + p.getFileName.toString + ".crc")

  private def parts(d: JPath): Vector[JPath] = {
    val s = Files.list(d)
    try s.iterator().asScala.filter(_.getFileName.toString.startsWith("part-")).toVector.sorted
    finally s.close()
  }

  private def manifestTree(d: JPath) =
    ok(
      WireJson.parse(
        new String(Files.readAllBytes(d.resolve(CollabOutputs.ManifestFileName)), "UTF-8")
      )
    )

  // ---- B1 (a): write publishes VERIFY_FAILED when a file appears after the verified readback ----

  test("B1a: a file appearing between readback and the second listing gives VERIFY_FAILED") {
    val out = dir.resolve("late").resolve("out")
    val run = out.resolve("run=" + result.config.graphRunId)
    // A valid Parquet file of coauthor-edges' on-disk schema, to plant.
    val payloadDir = dir.resolve("late-payload")
    result
      .table("coauthor-edges")
      .filter(col("window") === "2020-2021")
      .drop("window")
      .limit(1)
      .coalesce(1)
      .write
      .parquet(payloadDir.toString)
    val payload = parts(payloadDir).head
    ReaderHardeningSpecPlant.fired.set(false)
    ReaderHardeningSpecPlant.source = payload.toString
    ReaderHardeningSpecPlant.target = run
      .resolve("coauthor-edges")
      .resolve("window=2020-2021")
      .resolve("part-99999-late.snappy.parquet")
      .toString
    ReaderHardeningSpecPlant.success = run.resolve("probe-trigger").resolve("_SUCCESS").toString
    val plant = udf(() => ReaderHardeningSpecPlant.plant()).asNondeterministic()
    // Written last; its first evaluation after its own _SUCCESS exists is its readback, which
    // comes after the first listing and digests and before the second listing.
    val trigger = OutputTable(
      "probe-trigger",
      spark.range(2).select(col("id").as("x"), plant().as("p")),
      windowed = false,
      Seq("x")
    )
    val withTrigger = new CollabResult(
      result.config,
      result.input,
      result.mapping,
      result.evidenceClass,
      result.tables :+ trigger,
      result.counts,
      result.invariants,
      result.algorithms,
      result.shuffleEvidence,
      result.inputPartitions,
      Vector.empty
    )
    val w =
      try ok(CollabOutputs.write(spark, withTrigger, hadoopPath(out), Vector.empty))
      finally ReaderHardeningSpecPlant.success = ""
    assert(ReaderHardeningSpecPlant.fired.get, "the late file was planted during the readback")
    assert(w.readbackPassed, "the readback of the digested files itself passed")
    assertResult("VERIFY_FAILED")(w.status)
    val WObject(top) = manifestTree(run)
    val WObject(pub) = top.toMap.apply("publication")
    assertResult(WBool(false))(pub.toMap.apply("verified"))
    assertResult(
      WArray(Vector(WString("coauthor-edges/window=2020-2021/part-99999-late.snappy.parquet")))
    )(pub.toMap.apply("changedAfterReadback"))
    val listed = WireJson.render(top.toMap.apply("outputs"))
    assert(!listed.contains("part-99999-late"), "the late file is not listed in the manifest")
    assertResult(CollabRefusal.VerifyStatusNotComplete)(code(run))
  }

  // ---- B1 (b): VERIFY_UNREAD_FILE ---------------------------------------------------------------

  test("B1b: a listed, correctly digested file that Spark hides is refused as VERIFY_UNREAD_FILE") {
    val d = copyOf("unread")
    val wdir = d.resolve("coauthor-edges").resolve("window=2020-2021")
    val hidden = wdir.resolve(".x.parquet")
    Files.copy(parts(wdir).head, hidden)
    val rel = "coauthor-edges/window=2020-2021/.x.parquet"
    // List the hidden file in the manifest with its true bytes and digest; rows stay as declared,
    // so only the unread-file branch can refuse this run.
    val edited = manifestTree(d) match {
      case WObject(fs) =>
        WObject(fs.map {
          case ("outputs", WArray(items)) =>
            "outputs" -> WArray(items.map {
              case WObject(o) if o.toMap.get("table").contains(WString("coauthor-edges")) =>
                WObject(o.map {
                  case ("files", WArray(files)) =>
                    "files" -> WArray(
                      files :+ WObject(
                        Vector(
                          "path" -> WString(rel),
                          "bytes" -> WNumber(Files.size(hidden).toString),
                          "sha256" -> WString(sha256(hidden))
                        )
                      )
                    )
                  case other => other
                })
              case other => other
            })
          case other => other
        })
      case other => other
    }
    val m = d.resolve(CollabOutputs.ManifestFileName)
    Files.write(m, WireJson.render(edited).getBytes("UTF-8"))
    Files.deleteIfExists(sidecar(m))
    val r = CollabOutputs.readVerified(spark, hadoopPath(d))
    assertResult(Left(CollabRefusal.VerifyUnreadFile))(r.left.map(_.code))
    assert(r.left.get.detail.contains(rel), r.left.get.detail)
  }

  // ---- B1 (c): VERIFY_CHANGED_DURING_READ --------------------------------------------------------

  test(
    "B1c: a listed file changed after materialization is refused as VERIFY_CHANGED_DURING_READ"
  ) {
    val d = copyOf("changed")
    val target = parts(d.resolve("canonical-authorships")).head
    val touched = new AtomicBoolean(false)
    // Deterministic: the test-only seam runs exactly between materialization and the re-digest.
    CollabOutputs.afterMaterializationHook = _ => {
      Files.write(target, Array[Byte](0), java.nio.file.StandardOpenOption.APPEND)
      Files.deleteIfExists(sidecar(target))
      touched.set(true)
    }
    val r =
      try CollabOutputs.readVerified(spark, hadoopPath(d))
      finally CollabOutputs.afterMaterializationHook = _ => ()
    assert(touched.get, "the hook ran")
    assertResult(Left(CollabRefusal.VerifyChangedDuringRead))(r.left.map(_.code))
    assert(
      r.left.get.detail.contains("canonical-authorships/" + target.getFileName),
      r.left.get.detail
    )
    // With the seam inert again, the same untouched copy verifies.
    assertResult("ACCEPTED")(code(copyOf("unchanged")))
  }

  // ---- N2: the run path ------------------------------------------------------------------------

  test("N2: a run path with a glob or path-list character is refused as VERIFY_PATH_INVALID") {
    val d = dir.resolve("glob{1}").resolve("run")
    copyTree(base, d)
    assertResult(CollabRefusal.VerifyPathInvalid)(code(d))
  }

  // ---- N3: a missing or emptied declared table ---------------------------------------------------

  private lazy val withEmpty: JPath = {
    val schema = StructType(Vector(StructField("x", LongType), StructField("window", StringType)))
    val empty = OutputTable(
      "probe-empty",
      spark.createDataFrame(spark.sparkContext.emptyRDD[Row], schema),
      windowed = true,
      Seq("x")
    )
    val r = new CollabResult(
      result.config,
      result.input,
      result.mapping,
      result.evidenceClass,
      result.tables :+ empty,
      result.counts,
      result.invariants,
      result.algorithms,
      result.shuffleEvidence,
      result.inputPartitions,
      Vector.empty
    )
    val w = ok(
      CollabOutputs.write(spark, r, hadoopPath(dir.resolve("empty").resolve("out")), Vector.empty)
    )
    assertResult("COMPLETE")(w.status)
    Paths.get(w.runDir.toUri)
  }

  test("N3: a legitimately empty declared table verifies as empty") {
    val m = WireJson.render(manifestTree(withEmpty))
    assert(m.contains("\"table\":\"probe-empty\""))
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(withEmpty)))
    assertResult(0L)(frames("probe-empty").count())
  }

  test("N3: a declared-empty table whose directory or _SUCCESS is gone is refused") {
    val gone = dir.resolve("empty-gone").resolve("run")
    copyTree(withEmpty, gone)
    val s = Files.walk(gone.resolve("probe-empty"))
    try s.iterator().asScala.toVector.reverse.foreach(p => Files.delete(p))
    finally s.close()
    assertResult(CollabRefusal.VerifyMissingFile)(code(gone))
    val noMarker = dir.resolve("empty-nomarker").resolve("run")
    copyTree(withEmpty, noMarker)
    Files.delete(noMarker.resolve("probe-empty").resolve("_SUCCESS"))
    Files.deleteIfExists(noMarker.resolve("probe-empty").resolve("._SUCCESS.crc"))
    assertResult(CollabRefusal.VerifyMissingFile)(code(noMarker))
  }

  // ---- N6: job groups, manifest checksum, symbolic links ------------------------------------------

  private final class Recorder extends SparkListener {
    val jobs = new ConcurrentLinkedQueue[(String, String)]()
    override def onJobStart(e: SparkListenerJobStart): Unit = {
      val g =
        Option(e.properties).flatMap(p => Option(p.getProperty("spark.jobGroup.id"))).getOrElse("")
      jobs.add((g, e.stageInfos.maxBy(_.stageId).name)); ()
    }
  }

  private val Collecting = Vector(
    "collect at ",
    "take at ",
    "head at ",
    "first at ",
    "toLocalIterator at ",
    "reduce at ",
    "treeAggregate at ",
    "aggregate at ",
    "fold at ",
    "tail at "
  )

  test("N6: readVerified's jobs: digest collects only in the digest group, no graph collect") {
    val d = copyOf("jobs")
    val rec = new Recorder
    val sc = spark.sparkContext
    sc.addSparkListener(rec)
    try {
      ok(CollabOutputs.readVerified(spark, hadoopPath(d)))
      sc.setJobGroup("hardening.control", "control", interruptOnCancel = false)
      try sc.parallelize(1 to 2, 1).collect()
      finally sc.clearJobGroup()
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (!rec.jobs.asScala.exists(_._1 == "hardening.control") && System.nanoTime() < deadline)
        Thread.sleep(20L)
    } finally sc.removeSparkListener(rec)
    val jobs = rec.jobs.asScala.toVector.filterNot(_._1 == "hardening.control")
    def in(g: String) = jobs.filter(_._1 == g).map(_._2)
    jobs
      .map(_._1)
      .distinct
      .foreach(g =>
        info("group " + g + ": " + in(g).map(_.takeWhile(_ != ':')).distinct.mkString(", "))
      )
    val groups = Set(
      CollabOutputs.DigestJobGroupId,
      CollabOutputs.FooterJobGroupId,
      CollabOutputs.VerifyJobGroupId
    )
    assert(
      jobs.forall(j => groups.contains(j._1)),
      "jobs outside the verify groups: " + jobs.filterNot(j => groups.contains(j._1))
    )
    val digest = in(CollabOutputs.DigestJobGroupId)
    assertResult(2)(digest.size)
    assert(digest.forall(_.startsWith("collect at CollabOutputs.scala:")), digest.mkString("\n"))
    val verify = in(CollabOutputs.VerifyJobGroupId)
    assert(verify.nonEmpty)
    val collecting = verify.filter(n => Collecting.exists(n.startsWith))
    assert(
      collecting.isEmpty,
      "graph data collected in the verify group: " + collecting.mkString("\n")
    )
    // The footer group merges Parquet schemas (metadata); it never runs CollabOutputs' collect.
    assert(
      !in(CollabOutputs.FooterJobGroupId).exists(_.startsWith("collect at CollabOutputs.scala"))
    )
  }

  test("N6: a manifest that disagrees with its checksum sidecar is refused, not thrown") {
    val d = copyOf("manifest-crc")
    val m = d.resolve(CollabOutputs.ManifestFileName)
    assert(Files.exists(sidecar(m)), "the written manifest has a checksum sidecar")
    Files.write(m, Array[Byte](' '), java.nio.file.StandardOpenOption.APPEND)
    assertResult(CollabRefusal.VerifyManifestMalformed)(code(d))
  }

  test("N6: a symbolic link anywhere in the run directory is refused as VERIFY_PATH_INVALID") {
    val d = copyOf("symlink")
    val wdir = d.resolve("coauthor-edges").resolve("window=2020-2021")
    Files.createSymbolicLink(wdir.resolve("link.parquet"), parts(wdir).head)
    assertResult(CollabRefusal.VerifyPathInvalid)(code(d))
    // A directory link cycle is refused the same way, without looping.
    val cyc = copyOf("cycle")
    Files.createSymbolicLink(
      cyc.resolve("coauthor-edges").resolve("loop"),
      cyc.resolve("coauthor-edges")
    )
    assertResult(CollabRefusal.VerifyPathInvalid)(code(cyc))
  }

  // ---- N-a (record 28): write's own unread-file branch -------------------------------------------

  test("N-a: a hidden data file present at the first listing makes write's readback fail") {
    val out = dir.resolve("hidden").resolve("out")
    val run = out.resolve("run=" + result.config.graphRunId)
    ReaderHardeningSpecHidden.fired.set(false)
    ReaderHardeningSpecHidden.tableDir = run.resolve("canonical-authorships").toString
    val plant = udf(() => ReaderHardeningSpecHidden.plant()).asNondeterministic()
    val trigger = OutputTable(
      "probe-hidden",
      spark.range(2).select(col("id").as("x"), plant().as("p")),
      windowed = false,
      Seq("x")
    )
    val r = new CollabResult(
      result.config,
      result.input,
      result.mapping,
      result.evidenceClass,
      result.tables :+ trigger,
      result.counts,
      result.invariants,
      result.algorithms,
      result.shuffleEvidence,
      result.inputPartitions,
      Vector.empty
    )
    val w =
      try ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty))
      finally ReaderHardeningSpecHidden.tableDir = ""
    assert(
      ReaderHardeningSpecHidden.fired.get,
      "the hidden file was planted before the first listing"
    )
    // The hidden copy is digested as a data file, but Spark does not read it: rows alone would
    // still match, so only the unread-file branch fails the readback.
    assert(!w.readbackPassed)
    assertResult("READBACK_FAILED")(w.status)
    val listed = WireJson.render(manifestTree(run))
    assert(
      listed.contains("canonical-authorships/.x.parquet"),
      "the hidden file was digested and listed"
    )
    assertResult(CollabRefusal.VerifyStatusNotComplete)(code(run))
  }

  // ---- N-b (record 28): closed world on directories ------------------------------------------------

  test("N-b: an unexpected directory, empty or not, is refused; partition directories pass") {
    val cases = Vector(
      "stray",
      "canonical-authorships/extra",
      "coauthor-edges/window=2099-2099",
      "coauthor-edges/window=2020-2021/nested"
    )
    cases.foreach { rel =>
      val d = copyOf("dir-" + rel.replace('/', '_').replace('=', '_'))
      Files.createDirectories(d.resolve(rel))
      val r = CollabOutputs.readVerified(spark, hadoopPath(d))
      assertResult(Left(CollabRefusal.VerifyUnlistedFile), rel)(r.left.map(_.code))
      assert(r.left.get.detail.contains(rel + "/"), rel + ": " + r.left.get.detail)
    }
    // The untouched run, with its window= partition directories, verifies.
    assertResult("ACCEPTED")(code(copyOf("dir-untouched")))
  }

  // ---- N-g (record 30): run directories whose names hold a space, %, # or non-ASCII --------------

  /** Writes the core run under `<dir>/odd/<parent>/out`; returns the write status, the run
    * directory and readVerified's outcome.
    */
  private def writeUnder(
      parent: String
  ): (String, JPath, Either[CollabRefusal, Map[String, org.apache.spark.sql.DataFrame]]) = {
    val out = dir.resolve("odd").resolve(parent).resolve("out")
    Files.createDirectories(out.getParent)
    val w = ok(CollabOutputs.write(spark, result, hadoopPath(out), Vector.empty))
    val run = Paths.get(w.runDir.toUri.getPath)
    assert(Files.isDirectory(run), "the run directory exists under the literal name: " + run)
    assert(run.toString.contains(parent), run.toString)
    (w.status, run, CollabOutputs.readVerified(spark, hadoopPath(run)))
  }

  private val OddNames = Vector(
    "space" -> "a b",
    "literal %20" -> "p%20q",
    "literal %25" -> "p%25q",
    "hash" -> "h#q",
    "non-ASCII" -> "caf\u00e9-\u00fc\u4e2d"
  )

  for ((label, parent) <- OddNames) {
    test(
      "N-g: a run under a directory named '" + parent + "' (" + label + ") is COMPLETE and verifies"
    ) {
      val (status, run, verified) = writeUnder(parent)
      assertResult("COMPLETE")(status)
      val frames = verified match {
        case Right(m) => m
        case Left(r)  => fail("readVerified refused " + r.code + ": " + r.detail.take(300))
      }
      assertResult(result.tables.map(_.name).toSet)(frames.keySet)
      val WObject(top) = manifestTree(run)
      val WArray(outs) = top.toMap.apply("outputs")
      outs.foreach {
        case WObject(o) =>
          val m = o.toMap
          val WString(t) = m("table")
          val WNumber(rowsDeclared) = m("rows")
          assertResult(rowsDeclared.toLong, t)(frames(t).count())
        case other => fail(other.toString)
      }
      assert(sameRows(result.table("coauthor-edges"), frames("coauthor-edges")))
      assert(sameRows(result.table("researcher-metrics"), frames("researcher-metrics")))
    }
  }

  test("N-g: path-list and glob characters are refused by design, by write and by readVerified") {
    Vector("g{1}", "c,d", "s*t", "q?r", "b[1]").foreach { parent =>
      val out = dir.resolve("odd-refused").resolve(parent).resolve("out")
      Files.createDirectories(out.getParent)
      val w = CollabOutputs.write(spark, result, hadoopPath(out), Vector.empty)
      assertResult(Left(CollabRefusal.OutputInvalid), parent)(w.left.map(_.code))
      val copy = dir.resolve("odd-refused-copy").resolve(parent).resolve("run")
      copyTree(base, copy)
      assertResult(CollabRefusal.VerifyPathInvalid, parent)(code(copy))
    }
  }
}
