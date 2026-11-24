package scholarchain.adversarial.spark.collab

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, StandardCopyOption}

import scala.collection.JavaConverters._

import org.apache.spark.sql.{DataFrame, Row}
import org.apache.spark.sql.functions.{col, instr, lit, struct, to_json, when}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok, rows}

import Te1Json._

/** TE-1, PHASE-06-LOCAL-PREP-01. The record 00 section 3-4 fixture (w1-w7), built through the
  * implementation, checked against the orchestrator's pure-Python oracle (record 02; its output is
  * copied byte for byte to te1/oracle.out.json and its SHA-256 is checked against record 02), the
  * w7 rule (record 08; versioned FX-COMPLETE-WORK-1 by record 21, w1-w7 results identical) and the
  * mention totals of the record 13 erratum. Then the written outputs, the manifest, tampering,
  * driver collection and partition invariance.
  *
  * SYNTHETIC FIXTURE EVIDENCE; never real researcher evidence.
  *
  * Fixture, in TE-1's own encoding (work: year: mentions): w1: 2020: A, B, C w2: 2020: D, E, F w3:
  * 2021: C, D w4: 2021: A, B w5: 2021: D, E~alias_1, E~alias_2 (both aliases -> E) w6: 2021: G w7:
  * 2021: A, ?U (U UNRESOLVED)
  */
class Te1CoreFixtureSpec extends AnyFunSuite with LocalSparkSuite {
  import Te1._

  // Record 02 states this SHA-256 for oracle/oracle.out.json.
  private val OracleSha256 =
    "sha256:be00cbeb241eb2b55ce413d427e1dfc0c0ca752549a5148446fb450bf8b58174"

  private val Letters = Vector("A", "B", "C", "D", "E", "F", "G")
  private val LetterOf: Map[String, String] = (Letters :+ "U").map(l => rid(l) -> l).toMap
  private def letter(id: String): String = LetterOf.getOrElse(id, id)

  private val Prefix = "core/"
  private def workName(id: String): String = id.stripPrefix(wid(Prefix))

  private val Works: Vector[Work] = Vector(
    work(Prefix + "w1", 2020, "A", "B", "C"),
    work(Prefix + "w2", 2020, "D", "E", "F"),
    work(Prefix + "w3", 2021, "C", "D"),
    work(Prefix + "w4", 2021, "A", "B"),
    work(Prefix + "w5", 2021, "D", "E~alias_1", "E~alias_2"),
    work(Prefix + "w6", 2021, "G"),
    work(Prefix + "w7", 2021, "A", "?U")
  )

  private val W7 = wid(Prefix + "w7")
  private val UMention = mid(Prefix + "w7", 1, "?U")
  private val AMentionW7 = mid(Prefix + "w7", 0, "A")

  private val Windows =
    Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021))
  private val WindowIds = Windows.map(_.id)

  // Oracle queries A-F, A-G, A-C, plus three queries that name U: its mention ID, a well-formed
  // researcher ID that U would have if it had been (wrongly) made canonical, and U as both ends.
  private val Queries = Vector(
    q("A", "F"),
    q("A", "G"),
    q("A", "C"),
    PathQuery(rid("A"), UMention),
    PathQuery(rid("U"), rid("A")),
    PathQuery(UMention, UMention)
  )

  private val Supplied = SuppliedPartition(
    "te1-reference-ABC-DEF-G",
    Vector("A" -> "ABC", "B" -> "ABC", "C" -> "ABC", "D" -> "DEF", "E" -> "DEF", "F" -> "DEF")
      .map { case (l, c) => rid(l) -> c } :+ (rid("G") -> "G")
  )

  private val GraphRunId = runId(0x7e1c0001L)

  private def cfg(cp: String): CollabConfig =
    config(
      GraphRunId,
      cp,
      Windows,
      Queries,
      Some(Supplied),
      Vector(WindowComparison(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021)))
    )

  private lazy val oracleBytes: Array[Byte] = {
    val in = getClass.getResourceAsStream("/te1/oracle.out.json")
    require(in != null, "te1/oracle.out.json is not on the test classpath")
    try {
      val out = new java.io.ByteArrayOutputStream()
      val buf = new Array[Byte](1 << 14)
      var n = in.read(buf)
      while (n >= 0) { out.write(buf, 0, n); n = in.read(buf) }
      out.toByteArray
    } finally in.close()
  }
  private lazy val oracle = parse(new String(oracleBytes, StandardCharsets.UTF_8))

  // ---- run 1: build and write under a job recorder --------------------------------------------

  private val Control = "te1.control"

  private final class Run1(
      val result: CollabResult,
      val written: CollabOutputs.Written,
      val jobs: Vector[Te1JobRecorder.Job],
      val plans: Map[String, String]
  )

  private lazy val baseDir: JPath = freshDir("core")

  private lazy val run1: Run1 = {
    val sc = spark.sparkContext
    val input = inputOf(spark, Works)
    val mapping = Te1.mapping(mappingRows(Works))
    val recorder = new Te1JobRecorder
    sc.addSparkListener(recorder)
    try {
      val result =
        ok(CollabGraph.build(spark, input, mapping, cfg(baseDir.resolve("cp1").toString)))
      val written = ok(
        CollabOutputs.write(spark, result, hadoopPath(baseDir.resolve("out")), Vector("te1" -> "1"))
      )
      sc.setJobGroup(Control, "te1 positive control", interruptOnCancel = false)
      try assertResult(Vector(1, 2, 3, 4))(sc.parallelize(1 to 4, 2).collect().toVector)
      finally sc.clearJobGroup()
      val deadline = System.nanoTime() + 60L * 1000L * 1000L * 1000L
      while (!recorder.all.exists(_.group == Control) && System.nanoTime() < deadline)
        Thread.sleep(20L)
      new Run1(result, written, recorder.all, recorder.plans.asScala.toMap)
    } finally sc.removeSparkListener(recorder)
  }

  private def result: CollabResult = run1.result
  private def t(name: String): DataFrame = result.table(name)

  // ---- oracle -----------------------------------------------------------------------------------

  test("the oracle resource is record 02's oracle output byte for byte (SHA-256)") {
    assertResult(OracleSha256)(sha256(oracleBytes))
    assertResult(Set("2020-2020", "2021-2021", "2020-2021"))(oracle.fields.map(_._1).toSet)
  }

  test("the run is SYNTHETIC, every invariant passes, and the write status is COMPLETE") {
    val failed = result.invariants.filterNot(_.passed)
    assert(failed.isEmpty, failed.mkString("\n"))
    assertResult("SYNTHETIC")(result.evidenceClass)
    assertResult("COMPLETE")(run1.written.status)
    assert(run1.written.readbackPassed)
  }

  WindowIds.foreach { w =>
    test(w + ": nodes and edges (weight, first and last year, supporting works) equal the oracle") {
      val o = oracle / w
      val nodes =
        inWindow(t("researcher-metrics"), w).map(r => letter(r.getAs[String]("researcherId")))
      assertResult((o / "nodes").strings.sorted)(nodes.sorted)
      assertResult((o / "nodeCount").long)(nodes.size.toLong)

      val edges = inWindow(t("coauthor-edges"), w).map { r =>
        letter(r.getAs[String]("researcherA")) + "-" + letter(r.getAs[String]("researcherB")) -> r
      }.toMap
      val oe = (o / "edges").fields.toMap
      assertResult(oe.keySet)(edges.keySet)
      oe.foreach { case (k, v) =>
        val r = edges(k)
        assertResult((v / "weight").long, k + " weight")(lng(r, "weight"))
        assertResult((v / "first").long, k + " first")(lng(r, "firstYear"))
        assertResult((v / "last").long, k + " last")(lng(r, "lastYear"))
        assertResult((v / "works").strings, k + " works")(
          strs(r, "supportingWorkIds").map(workName)
        )
      }
      assertResult((o / "edgeCount").long)(edges.size.toLong)
      assertResult((o / "totalWeight").long)(edges.values.map(lng(_, "weight")).sum)
    }

    test(w + ": P C T A M W, every tied max work, and maxTeamSize equal the oracle") {
      val o = (oracle / w / "metrics").fields.toMap
      val got = inWindow(t("researcher-metrics"), w)
        .map(r => letter(r.getAs[String]("researcherId")) -> r)
        .toMap
      assertResult(o.keySet)(got.keySet)
      o.foreach { case (l, m) =>
        val r = got(l)
        assertResult((m / "P").long, l + " P")(lng(r, "works"))
        assertResult((m / "C").long, l + " C")(lng(r, "distinctCoauthors"))
        assertResult((m / "T").long, l + " T")(lng(r, "coauthorSlots"))
        val (an, ad) = fraction((m / "A").str)
        assert(sameFraction(lng(r, "coauthorSlots"), lng(r, "works"), an, ad), l + " A as T/P")
        assert(
          math.abs(r.getAs[Double]("avgCoauthorsPerWork") - an.toDouble / ad) < 1e-12,
          l + " A"
        )
        assertResult((m / "M").long, l + " M")(lng(r, "maxCoauthors"))
        assertResult((m / "M_works").strings, l + " M works")(
          strs(r, "maxCoauthorWorkIds").map(workName)
        )
        assertResult((m / "maxTeamSize").long, l + " maxTeamSize")(lng(r, "maxTeamSize"))
        assertResult((m / "W").long, l + " W")(lng(r, "weightedDegree"))
      }
    }

    test(
      w + ": components, largest fraction with its tie, singletons and degree sums equal the oracle"
    ) {
      val o = oracle / w
      val comps = inWindow(t("components"), w)
        .groupBy(_.getAs[String]("componentId"))
        .values
        .map { rs =>
          rs.foreach(r => assertResult(rs.size.toLong)(lng(r, "componentSize")))
          rs.map(r => letter(r.getAs[String]("researcherId"))).toSet
        }
        .toSet
      assertResult((o / "components").items.map(_.strings.toSet).toSet)(comps)

      val Vector(s) = inWindow(t("window-summary"), w)
      val (fn, fd) = fraction((o / "largestComponentFraction").str)
      assert(
        sameFraction(
          lng(s, "largestComponentFractionNumerator"),
          lng(s, "largestComponentFractionDenominator"),
          fn,
          fd
        ),
        "largest fraction"
      )
      // Tie handling: the oracle flags a tie when two components share the largest size. The
      // implementation must then report a tie count >= 2 and mark every tied component largest.
      val tie = (o / "largestComponentTie").bool
      val tieCount = lng(s, "largestComponentTieCount")
      if (tie) assert(tieCount >= 2L, "tie count " + tieCount) else assertResult(1L)(tieCount)
      val largestFlags = inWindow(t("component-summary"), w).count(_.getAs[Boolean]("isLargest"))
      assertResult(tieCount)(largestFlags.toLong)
      assertResult((o / "singletons").long)(lng(s, "singletons"))
      assertResult((o / "sumDegree").long)(lng(s, "sumDegree"))
      assertResult((o / "sumWeightedDegree").long)(lng(s, "sumWeightedDegree"))
      assertResult((o / "nodeCount").long)(lng(s, "nodes"))
      assertResult((o / "edgeCount").long)(lng(s, "edges"))
      assertResult((o / "totalWeight").long)(lng(s, "totalWeight"))
      assertResult((o / "components").items.size.toLong)(lng(s, "components"))
    }

    test(w + ": coreness equals the oracle") {
      val o = (oracle / w / "coreness").fields.map { case (l, v) => l -> v.long }.toMap
      val got = inWindow(t("researcher-metrics"), w)
        .map(r => letter(r.getAs[String]("researcherId")) -> lng(r, "coreness"))
        .toMap
      assertResult(o)(got)
    }

    test(w + ": path statuses, hops, paths and per-hop evidence equal the oracle") {
      val paths = inWindow(t("paths"), w)
      val hops = inWindow(t("path-hops"), w)
      Vector("pathAF" -> "F", "pathAG" -> "G", "pathAC" -> "C").foreach { case (key, target) =>
        val o = oracle / w / key
        val Vector(p) = paths.filter(r =>
          r.getAs[String]("sourceId") == rid("A") && r.getAs[String]("targetId") == rid(target)
        )
        val status = (o / "status").str
        assertResult(status, key)(p.getAs[String]("status"))
        status match {
          case "REACHABLE" =>
            assertResult((o / "hops").long, key)(lng(p, "hops"))
            assertResult((o / "path").strings, key)(strs(p, "path").map(letter))
            val evidence = hops
              .filter(h =>
                h.getAs[String]("sourceId") == rid("A") && h.getAs[String]("targetId") == rid(
                  target
                )
              )
              .sortBy(lng(_, "hopIndex"))
              .map(h => strs(h, "supportingWorkIds").map(workName))
            assertResult((o / "evidence").items.map(_.strings), key)(evidence)
          case "MISSING_RESEARCHER" =>
            assertResult((o / "missing").strings, key)(strs(p, "missingEndpoints").map(letter))
            assert(isNull(p, "hops") && isNull(p, "path"), key)
          case "UNREACHABLE" =>
            assert(isNull(p, "hops") && isNull(p, "path"), key)
            assert(strs(p, "missingEndpoints").isEmpty, key)
          case other => fail("unexpected oracle status " + other)
        }
      }
    }

    test(
      w + ": supplied-partition bridges equal the oracle; isolates follow the stated convention"
    ) {
      val o = (oracle / w / "suppliedPartitionBridges").fields.toMap
      val got = inWindow(t("bridge-metrics").filter(col("partitionKind") === "SUPPLIED"), w)
        .map(r => letter(r.getAs[String]("researcherId")) -> r)
        .toMap
      assertResult(o.keySet)(got.keySet)
      o.foreach { case (l, b) =>
        val r = got(l)
        assertResult((b / "crossDegree").long, l)(lng(r, "crossCommunityDegree"))
        assertResult((b / "externalCommunities").long, l)(lng(r, "externalCommunities"))
        val pc = (b / "participation").str
        if (pc.contains("isolate")) {
          // Oracle convention 0; the implementation states ISOLATE with participation null in the
          // manifest (bridgeIsolateConvention). Record 02 accepts either if stated and asserted.
          assertResult("ISOLATE", l)(r.getAs[String]("status"))
          assertResult(0L, l)(lng(r, "degree"))
          assert(isNull(r, "participation") && isNull(r, "participationNumerator"), l)
        } else {
          assertResult("OK", l)(r.getAs[String]("status"))
          val (n, d) = fraction(pc)
          assert(
            sameFraction(
              lng(r, "participationNumerator"),
              lng(r, "participationDenominator"),
              n,
              d
            ),
            l + " participation " + pc
          )
        }
      }
    }
  }

  // ---- uncertainty: w7 and U --------------------------------------------------------------------

  test("record 08: input, included and excluded works per window; w7 excluded with its reason") {
    // Hand count: 2020 holds w1 w2 (2 in, 2 included); 2021 holds w3-w7 (5 in, w7 excluded);
    // 2020-2021 holds all 7 (6 included, 1 excluded).
    val expected =
      Map("2020-2020" -> (2L, 2L, 0L), "2021-2021" -> (5L, 4L, 1L), "2020-2021" -> (7L, 6L, 1L))
    expected.foreach { case (w, (in, inc, exc)) =>
      val Vector(s) = inWindow(t("window-summary"), w)
      assertResult((in, inc, exc), w)(
        (lng(s, "inputWorks"), lng(s, "includedWorks"), lng(s, "excludedWorks"))
      )
      assertResult(in, w)(result.count("window." + w + ".inputWorks"))
      assertResult(exc, w)(result.count("window." + w + ".excludedWorks"))
      // Record 21 versions the rule FX-COMPLETE-WORK-1 (supersedes -0 of record 08; identical
      // w1-w7 results). Fixture rule, not an accepted real-data policy.
      assertResult("FX-COMPLETE-WORK-1")(s.getAs[String]("incompleteWorkRule"))
    }
    val Vector(w7) = rows(t("work-inclusion").filter(col("workId") === W7))
    assertResult("EXCLUDED")(w7.getAs[String]("status"))
    assertResult("INCOMPLETE_UNRESOLVED_MENTION")(w7.getAs[String]("exclusionReason"))
    assertResult((2L, 1L, 1L))(
      (lng(w7, "mentionCount"), lng(w7, "acceptedMentionCount"), lng(w7, "nonAcceptedMentionCount"))
    )
    assertResult(1L)(result.count("works.excluded"))
    assertResult(1L)(result.count("works.excluded.INCOMPLETE_UNRESOLVED_MENTION"))
  }

  test("record 13 erratum: 16 mention rows, 14 on included works, 2 on excluded, 1 unresolved") {
    // Hand count: 3+3+2+2+3+1+2 = 16; without w7 3+3+2+2+3+1 = 14; w7 has 2; only U is unresolved.
    assertResult(16L)(result.count("input.mentionRows"))
    assertResult(16L)(result.count("mentions.valid"))
    assertResult(14L)(result.count("mentions.onIncludedWorks"))
    assertResult(2L)(result.count("mentions.onExcludedWorks"))
    assertResult(1L)(result.count("mentions.nonAccepted"))
  }

  test("evidence tables keep both w7 mention rows: A ACCEPTED (work EXCLUDED) and U UNRESOLVED") {
    val ev = rows(t("mention-evidence").filter(col("workId") === W7))
      .map(r => r.getAs[String]("mentionId") -> r)
      .toMap
    assertResult(Set(AMentionW7, UMention))(ev.keySet)
    assertResult("ACCEPTED")(ev(AMentionW7).getAs[String]("resolution"))
    assertResult(rid("A"))(ev(AMentionW7).getAs[String]("researcherId"))
    assertResult("UNRESOLVED")(ev(UMention).getAs[String]("resolution"))
    assert(isNull(ev(UMention), "researcherId"))
    ev.values.foreach { r =>
      assertResult("EXCLUDED")(r.getAs[String]("workStatus"))
      assertResult("INCOMPLETE_UNRESOLVED_MENTION")(r.getAs[String]("exclusionReason"))
    }
    val un = rows(t("unresolved-mentions"))
    assertResult(Vector(UMention))(un.map(_.getAs[String]("mentionId")))
  }

  // A table "contains" a needle when the needle occurs anywhere in the JSON text of a row.
  private def rowsContaining(df: DataFrame, needle: String): DataFrame =
    df.filter(instr(to_json(struct(df.columns.map(col): _*)), needle) > 0)

  test("U, w7 and A's w7 mention appear in no graph, metric, path-evidence or summary table") {
    val evidenceTables = Set("mention-evidence", "unresolved-mentions", "work-inclusion")
    val needles = Vector(UMention, W7, AMentionW7, rid("U"))
    val leaks = result.tables.map(_.name).filterNot(evidenceTables.contains).flatMap { table =>
      val f = t(table)
      // Rows of a query that names U legitimately carry U as an endpoint; they must be
      // MISSING_RESEARCHER (checked in the next test) and are not a leak.
      val frame = if (table == "paths") f.filter(col("status") =!= "MISSING_RESEARCHER") else f
      needles.flatMap { needle =>
        val n = rowsContaining(frame, needle).count()
        if (n > 0L) Some(table + " holds " + needle + " in " + n + " row(s)") else None
      }
    }
    assert(leaks.isEmpty, leaks.mkString("\n"))
    // The graph uses no w7 authorship: A has no canonical authorship on w7.
    assertResult(0L)(t("canonical-authorships").filter(col("canonicalWorkId") === W7).count())
  }

  test("every query naming U is MISSING_RESEARCHER in every window, never UNREACHABLE") {
    val uEnds = Set(UMention, rid("U"))
    val named = rows(
      t("paths").filter(
        col("sourceId").isin(uEnds.toSeq: _*) || col("targetId").isin(uEnds.toSeq: _*)
      )
    )
    // 3 U-naming queries x 3 windows.
    assertResult(9)(named.size)
    named.foreach { r =>
      assertResult("MISSING_RESEARCHER", r.toString)(r.getAs[String]("status"))
      assert(strs(r, "missingEndpoints").exists(uEnds.contains), r.toString)
      assert(!strs(r, "missingEndpoints").contains(rid("A")), r.toString)
    }
    assertResult(0L)(t("path-hops").filter(col("toId").isin(uEnds.toSeq: _*)).count())
  }

  // ---- outputs: manifest, readback, tampering ---------------------------------------------------

  private def runDirPath: JPath = java.nio.file.Paths.get(run1.written.runDir.toUri)

  private lazy val manifestText: String =
    new String(
      Files.readAllBytes(java.nio.file.Paths.get(run1.written.manifestPath.toUri)),
      StandardCharsets.UTF_8
    )
  private lazy val manifest = parse(manifestText)

  /** Every regular file under the run directory except the run manifest, relative, sorted. */
  private def allFiles(dir: JPath): Vector[String] = {
    val s = Files.walk(dir)
    try
      s.iterator()
        .asScala
        .filter(Files.isRegularFile(_))
        .map(p => dir.relativize(p).toString.replace('\\', '/'))
        .filterNot(_ == CollabOutputs.ManifestFileName)
        .toVector
        .sorted
    finally s.close()
  }

  /** Files Spark reads as table data: the path below `<table>/` passes Spark 3.5's file-index
    * filter as established by execution in Te1ReaderContractSpec (TE-2). This replaces TE-1's
    * name-only `_`/`.` exclusion, which shared readVerified's blind spot for `_x=1.snappy.parquet`
    * (CR-2 F1).
    */
  private def dataFiles(dir: JPath): Vector[String] =
    allFiles(dir).filter { rel =>
      val i = rel.indexOf('/')
      i > 0 && Te1SparkFiles.readAsData(rel.substring(i + 1))
    }

  /** Independent verifier: every manifest-listed file exists with its bytes and SHA-256; every file
    * Spark would read as data is listed; and every other file is legitimate writer metadata
    * (`_SUCCESS`, or the `.crc` sidecar of an existing file). Returns the problems found.
    */
  private def verify(dir: JPath): Vector[String] = {
    val listed = (manifest / "outputs").items.flatMap(o => (o / "files").items).map { f =>
      ((f / "path").str, (f / "bytes").long, (f / "sha256").str)
    }
    val problems = Vector.newBuilder[String]
    listed.foreach { case (p, bytes, sha) =>
      val file = dir.resolve(p)
      if (!Files.isRegularFile(file)) problems += "MISSING " + p
      else {
        val b = Files.readAllBytes(file)
        if (b.length.toLong != bytes) problems += "SIZE " + p
        if (sha256(b) != sha) problems += "DIGEST " + p
      }
    }
    val names = listed.map(_._1).toSet
    val data = dataFiles(dir).toSet
    data.toVector.sorted.filterNot(names.contains).foreach(p => problems += "UNLISTED " + p)
    allFiles(dir)
      .filterNot(p => data.contains(p) || names.contains(p))
      .filterNot(p => Te1SparkFiles.legitimateMetadata(dir.resolve(p)))
      .foreach(p => problems += "UNEXPECTED " + p)
    problems.result()
  }

  test("manifest: lists every table and every data file with bytes and SHA-256; a rehash matches") {
    val m = manifest
    assertResult("COMPLETE")((m / "status").str)
    assertResult(GraphRunId)((m / "graphRunId").str)
    assertResult(run1.written.manifestSha256)(sha256(manifestText.getBytes(StandardCharsets.UTF_8)))
    val tables = (m / "outputs").items.map(o => (o / "table").str)
    // 16 base tables + partition-comparison + researcher-temporal + edge-temporal.
    assertResult(19)(tables.size)
    assertResult(result.tables.map(_.name).toSet)(tables.toSet)
    (m / "outputs").items.foreach { o =>
      val name = (o / "table").str
      val files = (o / "files").items
      assertResult(files.size.toLong, name)((o / "fileCount").long)
      files.foreach(f => assert((f / "path").str.startsWith(name + "/"), (f / "path").str))
      files.foreach(f => assert((f / "sha256").str.matches("sha256:[0-9a-f]{64}"), name))
    }
    assert(dataFiles(runDirPath).nonEmpty)
    val problems = verify(runDirPath)
    assert(problems.isEmpty, problems.mkString("\n"))
    (m / "readback").items.foreach(r => assert((r / "passed").bool, (r / "table").str))
  }

  test("manifest: written last (no file of the run directory is newer than the manifest)") {
    val manifestTime =
      Files.getLastModifiedTime(java.nio.file.Paths.get(run1.written.manifestPath.toUri))
    val s = Files.walk(runDirPath)
    val newer =
      try
        s.iterator()
          .asScala
          .filter(Files.isRegularFile(_))
          .filter(p => Files.getLastModifiedTime(p).compareTo(manifestTime) > 0)
          .map(_.toString)
          .toVector
      finally s.close()
    assert(newer.isEmpty, newer.mkString("\n"))
  }

  /** Reads one written table with plain Spark (partition types not inferred), independent of the
    * implementation's CollabOutputs.read.
    */
  private def readBack(dir: JPath, table: OutputTable): DataFrame = {
    val key = "spark.sql.sources.partitionColumnTypeInference.enabled"
    val before = spark.conf.getOption(key)
    spark.conf.set(key, "false")
    try {
      val df = spark.read.parquet(dir.resolve(table.name).toString)
      // Force analysis now, while the setting holds.
      df.schema
      df.select(table.frame.columns.map(col): _*)
    } finally
      before match {
        case Some(v) => spark.conf.set(key, v)
        case None    => spark.conf.unset(key)
      }
  }

  test(
    "readback: every table read independently equals the computed rows, and manifest row counts"
  ) {
    val counts = (manifest / "outputs").items.map(o => (o / "table").str -> (o / "rows").long).toMap
    result.tables.foreach { table =>
      val back = readBack(runDirPath, table)
      val (missing, extra) = sameMultiset(table.frame, back)
      assertResult((0L, 0L), table.name + " (computed-not-read, read-not-computed)")(
        (missing, extra)
      )
      assertResult(counts(table.name), table.name)(back.count())
    }
  }

  /** A full copy of the written run directory, including manifest and checksum sidecars. */
  private def copyRun(name: String): JPath = {
    val copy = freshDir(name).resolve("run")
    val s = Files.walk(runDirPath)
    try
      s.iterator().asScala.foreach { p =>
        val target = copy.resolve(runDirPath.relativize(p).toString)
        if (Files.isDirectory(p)) Files.createDirectories(target)
        else Files.copy(p, target, StandardCopyOption.COPY_ATTRIBUTES)
      }
    finally s.close()
    copy
  }

  /** The Hadoop local-FS checksum sidecar of a data file, `.<name>.crc`. */
  private def sidecar(file: JPath): JPath =
    file.resolveSibling("." + file.getFileName.toString + ".crc")

  /** A valid Parquet rewrite of coauthor-edges/window=2020-2021 in which A-B weighs 3, not 2. */
  private def forgedEdgesPart(): JPath = {
    val forged = t("coauthor-edges")
      .filter(col("window") === "2020-2021")
      .withColumn(
        "weight",
        when(col("researcherA") === rid("A") && col("researcherB") === rid("B"), lit(3L))
          .otherwise(col("weight"))
      )
      .drop("window")
    val forgedDir = freshDir("forged").resolve("p")
    forged.coalesce(1).write.parquet(forgedDir.toString)
    Files
      .list(forgedDir)
      .iterator()
      .asScala
      .find(_.getFileName.toString.endsWith(".parquet"))
      .get
  }

  private def verifiedCode(dir: JPath): String =
    CollabOutputs.readVerified(spark, hadoopPath(dir)).fold(_.code, _ => "VERIFIED")

  private def verifiedDetail(dir: JPath): String =
    CollabOutputs.readVerified(spark, hadoopPath(dir)).fold(_.detail, _ => "")

  test("tampering: manifest digests detect a same-size byte flip and a swapped valid part file") {
    val copy = copyRun("tamper")
    assert(verify(copy).isEmpty, "the untouched copy verifies")

    // 1. Same-size byte flip in one researcher-metrics file.
    val flipped = dataFiles(copy).filter(_.startsWith("researcher-metrics/")).head
    val bytes = Files.readAllBytes(copy.resolve(flipped))
    bytes(bytes.length / 2) = (bytes(bytes.length / 2) ^ 0x01).toByte
    Files.write(copy.resolve(flipped), bytes)

    // 2. A valid Parquet replacement of coauthor-edges/window=2020-2021 in which A-B weighs 3, not 2.
    val edgesTable = result.tables.find(_.name == "coauthor-edges").get
    val partition = copy.resolve("coauthor-edges").resolve("window=2020-2021")
    val forged = t("coauthor-edges")
      .filter(col("window") === "2020-2021")
      .withColumn(
        "weight",
        when(col("researcherA") === rid("A") && col("researcherB") === rid("B"), lit(3L))
          .otherwise(col("weight"))
      )
      .drop("window")
    val forgedDir = freshDir("forged").resolve("p")
    forged.coalesce(1).write.parquet(forgedDir.toString)
    val oldFiles = Files.list(partition).iterator().asScala.toVector
    oldFiles.foreach(Files.delete)
    val forgedPart = Files
      .list(forgedDir)
      .iterator()
      .asScala
      .find(_.getFileName.toString.endsWith(".parquet"))
      .get
    Files.copy(forgedPart, partition.resolve("part-99999-te1-forged.snappy.parquet"))

    val problems = verify(copy)
    info("independent verifier: " + problems.mkString("; "))
    assert(problems.contains("DIGEST " + flipped), "byte flip detected by digest")
    assert(!problems.contains("SIZE " + flipped), "the flip kept the size; only the digest sees it")
    assert(
      problems.contains(
        "UNLISTED coauthor-edges/window=2020-2021/part-99999-te1-forged.snappy.parquet"
      )
    )
    assert(problems.exists(_.startsWith("MISSING coauthor-edges/window=2020-2021/")))
    // Nothing else is reported: detection is specific to the two tampered places.
    assert(
      problems.forall(p => p.contains(flipped) || p.contains("coauthor-edges/window=2020-2021/")),
      problems.mkString("\n")
    )

    // SP-2 added CollabOutputs.readVerified; it must refuse this copy. The unverified read is
    // still reported for the record.
    assert(verifiedCode(copy).startsWith("VERIFY_"), verifiedCode(copy))
    val implRead = CollabOutputs.read(spark, hadoopPath(copy), edgesTable)
    val ab = rows(
      implRead.filter(
        col("window") === "2020-2021" && col("researcherA") === rid("A") && col(
          "researcherB"
        ) === rid("B")
      )
    ).map(lng(_, "weight"))
    info(
      "unverified CollabOutputs.read on the forged run returned A-B weight(s) " +
        ab.mkString(",") + "; readVerified refused with " + verifiedCode(copy)
    )
  }

  test("readVerified: accepts the untouched run and refuses each tampering on its own") {
    // Positive control: the written run verifies, lists every table, and returns computed rows.
    val back = ok(CollabOutputs.readVerified(spark, hadoopPath(runDirPath)))
    assertResult(result.tables.map(_.name).toSet)(back.keySet)
    Vector("coauthor-edges", "researcher-metrics", "work-inclusion").foreach { n =>
      assertResult((0L, 0L), n)(sameMultiset(t(n), back(n)))
    }
    val edges = "coauthor-edges/window=2020-2021/"
    val listedEdges = dataFiles(runDirPath).filter(_.startsWith(edges))
    assert(listedEdges.nonEmpty)
    val metricsFile = dataFiles(runDirPath).filter(_.startsWith("researcher-metrics/")).head

    // 1. Same-size byte flip with the .crc sidecar removed (as on S3, where no sidecar exists):
    //    only the SHA-256 can see it.
    val c1 = copyRun("rv-flip")
    val f1 = c1.resolve(metricsFile)
    val b1 = Files.readAllBytes(f1)
    b1(b1.length / 2) = (b1(b1.length / 2) ^ 0x01).toByte
    Files.write(f1, b1)
    Files.deleteIfExists(sidecar(f1))
    assertResult("VERIFY_DIGEST_MISMATCH")(verifiedCode(c1))
    assert(verifiedDetail(c1).contains(metricsFile), verifiedDetail(c1))

    // 2. A forged but valid Parquet file written under the LISTED name (sidecar removed): the
    //    file set is unchanged, so only the digest can refuse it.
    val c2 = copyRun("rv-forged-same-name")
    val f2 = c2.resolve(listedEdges.head)
    Files.copy(forgedEdgesPart(), f2, StandardCopyOption.REPLACE_EXISTING)
    Files.deleteIfExists(sidecar(f2))
    assertResult("VERIFY_DIGEST_MISMATCH")(verifiedCode(c2))

    // 3. A listed part file removed.
    val c3 = copyRun("rv-removed")
    val f3 = c3.resolve(listedEdges.head)
    Files.delete(f3)
    Files.deleteIfExists(sidecar(f3))
    assertResult("VERIFY_MISSING_FILE")(verifiedCode(c3))
    assert(verifiedDetail(c3).contains(listedEdges.head), verifiedDetail(c3))

    // 4. An extra, unlisted but valid part file added next to the listed ones.
    val c4 = copyRun("rv-unlisted")
    Files.copy(forgedEdgesPart(), c4.resolve(edges + "part-99998-te1-extra.snappy.parquet"))
    assertResult("VERIFY_UNLISTED_FILE")(verifiedCode(c4))

    // 5. The manifest removed: nothing is published.
    val c5 = copyRun("rv-no-manifest")
    Files.delete(c5.resolve(CollabOutputs.ManifestFileName))
    assertResult("VERIFY_NOT_PUBLISHED")(verifiedCode(c5))
  }

  // ---- self-contained Run A (19 tables) and Run B (18 tables) ---------------------------------------

  // Run B: the S2-style run, built here from the committed J09 graph-export fixture (S2, read
  // through the unchanged GraphExportReader via ExportInput.open) and the committed S2 fixture
  // mapping (spark-engineer's test resource, a SYNTHETIC fixture mapping bound to the S2 upstream).
  // Evidence class SYNTHETIC_DERIVED: not real integration. Configured like the S2 local run:
  // three windows, one temporal comparison 1973-1999>2000-2022, and NO supplied partition.
  private lazy val runB: (CollabResult, CollabOutputs.Written) = {
    val b = baseDir.resolve("runB")
    val input = ok(
      ExportInput.open(
        spark,
        hadoopPath(
          scholarchain.spark.GraphExportReaderSpec
            .fixtureRoot(scholarchain.spark.GraphExportReaderSpec.S2)
        )
      )
    )
    val mapping = FixtureMappingSource.fromTsv(
      CollabTestSupport.resourcePath("collab/s2-fixture-mapping.tsv")
    )
    val ws =
      Vector(TimeWindowSpec(1973, 1999), TimeWindowSpec(2000, 2022), TimeWindowSpec(1973, 2022))
    val r = ok(
      CollabGraph.build(
        spark,
        input,
        mapping,
        config(
          runId(0x7e1c0b02L),
          b.resolve("cp").toString,
          ws,
          Vector(PathQuery("te1-not-a-researcher-a", "te1-not-a-researcher-b")),
          None,
          Vector(WindowComparison(ws(0), ws(1)))
        )
      )
    )
    (r, ok(CollabOutputs.write(spark, r, hadoopPath(b.resolve("out")), Vector("te1" -> "B"))))
  }

  test(
    "self-contained: Run A (19 tables) and Run B (18 tables) each verify against their own manifest"
  ) {
    // Hand derivation of the inventories. Every run has 16 base tables (mention-evidence,
    // unresolved-mentions, work-inclusion, canonical-authorships, rejected-records, coauthor-edges,
    // researcher-metrics, components, component-summary, communities, community-summary,
    // bridge-metrics, paths, path-hops, window-summary, semantic-summaries). A comparison adds
    // researcher-temporal and edge-temporal (+2). partition-comparison compares detected
    // communities with a SUPPLIED partition, so it exists only when one is configured (+1).
    //   Run A (this suite's w1-w7 run): supplied partition + 1 comparison: 16 + 2 + 1 = 19.
    //   Run B (S2 above): no supplied partition + 1 comparison: 16 + 2 = 18.
    val (rb, wb) = runB
    val dirA = runDirPath
    val dirB = java.nio.file.Paths.get(wb.runDir.toUri)
    val checked = Vector("A" -> ((dirA, result)), "B" -> ((dirB, rb))).map { case (k, (d, r)) =>
      val m = parse(
        new String(
          Files.readAllBytes(d.resolve(CollabOutputs.ManifestFileName)),
          StandardCharsets.UTF_8
        )
      )
      assertResult("COMPLETE", k)((m / "status").str)
      val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(d)))
      val declared = (m / "outputs").items.map(o => (o / "table").str -> (o / "rows").long).toMap
      assertResult(r.tables.map(_.name).toSet, k)(declared.keySet)
      assertResult(declared.keySet, k)(frames.keySet)
      declared.foreach { case (n, rows) => assertResult(rows, k + " " + n)(frames(n).count()) }
      // Each verified table equals the rows that run computed.
      r.tables.foreach(t =>
        assertResult((0L, 0L), k + " " + t.name)(sameMultiset(t.frame, frames(t.name)))
      )
      k -> m
    }.toMap
    val ta = (checked("A") / "outputs").items.map(o => (o / "table").str).toSet
    val tb = (checked("B") / "outputs").items.map(o => (o / "table").str).toSet
    assertResult(19)(ta.size)
    assertResult(18)(tb.size)
    assertResult(Set("partition-comparison"))(ta -- tb)
    assert((tb -- ta).isEmpty)
    // The difference, from the manifests: A declares a supplied partition, B declares none; both
    // declare one comparison.
    assert(checked("A") / "parameters" / "suppliedPartition" != scholarchain.domain.WireValue.WNull)
    assertResult(scholarchain.domain.WireValue.WNull)(
      checked("B") / "parameters" / "suppliedPartition"
    )
    assertResult(1)((checked("A") / "parameters" / "comparisons").items.size)
    assertResult(1)((checked("B") / "parameters" / "comparisons").items.size)
    assertResult("SYNTHETIC")((checked("A") / "evidenceClass").str)
    assertResult("SYNTHETIC_DERIVED")((checked("B") / "evidenceClass").str)
    assertResult("FIXTURE")((checked("A") / "integration" / "integrationLevel").str)
    assertResult("SYNTHETIC_DERIVED")((checked("B") / "integration" / "integrationLevel").str)
  }

  // ---- distribution -----------------------------------------------------------------------------

  private val Collecting = Vector(
    "collect at ",
    "collectAsList at ",
    "take at ",
    "head at ",
    "first at ",
    "toLocalIterator at ",
    "reduce at ",
    "fold at ",
    "aggregate at ",
    "treeAggregate at ",
    "treeReduce at ",
    "countByKey at ",
    "countByValue at ",
    "isEmpty at ",
    "tail at ",
    "takeOrdered at ",
    "top at ",
    "lookup at ",
    "collectAsMap at ",
    "showString at ",
    "toPandas at "
  )

  test(
    "no collect in the graph job group, two bounded digest collects, no broadcast or subquery plans"
  ) {
    val jobs = run1.jobs
    val graph = jobs.filter(_.group == CollabGraph.JobGroupId)
    val digest = jobs.filter(_.group == CollabOutputs.DigestJobGroupId)
    val other = jobs.filterNot(j =>
      j.group == CollabGraph.JobGroupId || j.group == CollabOutputs.DigestJobGroupId || j.group == Control
    )
    info("graph jobs " + graph.size + ", digest jobs " + digest.size + ", other " + other.size)
    assert(graph.nonEmpty)
    assert(jobs.exists(_.group == Control), "the positive control was recorded")
    val collecting = graph.filter(j => Collecting.exists(j.callSite.startsWith))
    assert(collecting.isEmpty, collecting.map(_.callSite).mkString("\n"))
    // SP-3 write contract (P1 repair): the tables are written; ONE closed-world listing is digested
    // (pass 1); the readback reads exactly those files; a SECOND listing is digested (pass 2) to
    // detect late or changed files; the manifest is written last. Each pass is one fileDigests
    // call = one parallelize(...).collect() over a non-empty file list, in DigestJobGroupId. A
    // build plus a write therefore records exactly 2 digest jobs, each the bounded per-file digest
    // collect (path, bytes, SHA-256), never graph data.
    assertResult(2)(digest.size)
    digest.foreach(j => assert(j.callSite.startsWith("collect at CollabOutputs.scala"), j.callSite))
    assert(other.isEmpty, "jobs outside the graph groups: " + other.map(_.callSite).mkString("\n"))
    val executions = graph.map(_.executionId).filter(_.nonEmpty).distinct
    val bad = executions.filter { id =>
      run1.plans.get(id).exists(p => p.contains("BroadcastExchange") || p.contains("Subquery"))
    }
    assert(bad.isEmpty, "graph executions with broadcast or subquery: " + bad)
  }

  test("repartitioned, reordered input and 11 shuffle partitions give identical tables") {
    val r1 = result
    val key = "spark.sql.shuffle.partitions"
    val before = spark.conf.get(key)
    spark.conf.set(key, "11")
    val r2 =
      try {
        // Works in 1 partition, mentions reversed in 5, pairs reversed with endpoints swapped in 3,
        // mapping reversed in 4.
        val in = input(
          spark,
          workRows(Works).reverse,
          mentionRows(Works).reverse,
          Some(
            pairRows(Works).reverse.map(p =>
              p.copy(mentionIdA = p.mentionIdB, mentionIdB = p.mentionIdA)
            )
          ),
          workParts = 1,
          mentionParts = 5,
          pairParts = 3
        )
        ok(
          CollabGraph.build(
            spark,
            in,
            Te1.mapping(mappingRows(Works).reverse, parts = 4),
            cfg(baseDir.resolve("cp2").toString)
          )
        )
      } finally spark.conf.set(key, before)
    assert(r2.invariantsPassed, r2.invariants.filterNot(_.passed).mkString("\n"))
    assertResult(r1.tables.map(_.name))(r2.tables.map(_.name))
    val differing = r1.tables.flatMap { a =>
      val (x, y) = sameMultiset(a.frame, r2.table(a.name))
      if (x == 0L && y == 0L) None else Some(a.name + " differs: " + x + " / " + y)
    }
    assert(differing.isEmpty, differing.mkString("\n"))
    val countDiff = r1.counts.filterNot(c => r2.counts.contains(c))
    assert(countDiff.isEmpty, countDiff.mkString("\n"))
    info("partition counts run 2: " + r2.inputPartitions.mkString(", "))
  }
}
