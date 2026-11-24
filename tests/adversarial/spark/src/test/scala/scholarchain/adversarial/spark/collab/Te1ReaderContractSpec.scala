package scholarchain.adversarial.spark.collab

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths, StandardCopyOption}

import scala.collection.JavaConverters._
import scala.util.{Failure, Success, Try}

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.functions.{col, lit}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok, rows}

import Te1Json._

/** TE-2, PHASE-06-LOCAL-PREP-01: an executed reproduction of CR-2 F1 (a reader bypass through file
  * names that the verifier skips and Spark still reads), and checks of the verified-reader
  * contract. Production code is frozen; nothing here repairs it. SYNTHETIC FIXTURE EVIDENCE.
  *
  * Base run: d1 2020 (A, B, C), d2 2021 (B, C), one window 2020-2021, built by CollabGraph.build
  * and written by CollabOutputs.write: 16 tables. Every tampering variant works on its own
  * filesystem copy of that run directory. A forged payload is a valid Parquet file of the table's
  * own schema whose one row names the researcher FORGED, so it can be counted in whatever a reader
  * returns.
  *
  * Defect criterion (TE-2 order): readVerified reports success AND the rows it returns differ from
  * the manifest-declared data (unexpected rows, or declared rows missing).
  */
class Te1ReaderContractSpec extends AnyFunSuite with LocalSparkSuite {
  import Te1._
  import Te1ReaderContractSpec._

  private val Works = Vector(work("d1", 2020, "A", "B", "C"), work("d2", 2021, "B", "C"))
  private val W = "window=2020-2021"
  private val Forged = rid("FORGED")
  private val Edges = "coauthor-edges"
  private val Authorships = "canonical-authorships"

  private lazy val baseDir: JPath = freshDir("reader")

  private lazy val result: CollabResult = ok(
    CollabGraph.build(
      spark,
      inputOf(spark, Works),
      mapping(mappingRows(Works)),
      config(
        runId(0x7e1c0300L),
        baseDir.resolve("cp").toString,
        Vector(TimeWindowSpec(2020, 2021)),
        Vector(q("A", "C"))
      )
    )
  )

  private lazy val written: CollabOutputs.Written =
    ok(CollabOutputs.write(spark, result, hadoopPath(baseDir.resolve("out")), Vector.empty))

  private def runDir: JPath = Paths.get(written.runDir.toUri)

  private def t(name: String): DataFrame = result.table(name)
  private def table(name: String): OutputTable = result.tables.find(_.name == name).get

  private def manifestOf(dir: JPath) =
    parse(
      new String(
        Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)),
        StandardCharsets.UTF_8
      )
    )

  private def declaredRows(dir: JPath): Map[String, Long] =
    (manifestOf(dir) / "outputs").items.map(o => (o / "table").str -> (o / "rows").long).toMap

  private def copyRun(from: JPath, name: String): JPath = {
    val copy = freshDir(name).resolve("run")
    val s = Files.walk(from)
    try
      s.iterator().asScala.foreach { p =>
        val target = copy.resolve(from.relativize(p).toString)
        if (Files.isDirectory(p)) Files.createDirectories(target)
        else Files.copy(p, target, StandardCopyOption.COPY_ATTRIBUTES)
      }
    finally s.close()
    copy
  }

  private def sidecar(file: JPath): JPath =
    file.resolveSibling("." + file.getFileName.toString + ".crc")

  /** A one-row valid Parquet file of `name`'s on-disk schema (no `window` column) naming FORGED. */
  private def payload(name: String, column: String): JPath = {
    val src = if (table(name).windowed) t(name).filter(col("window") === "2020-2021") else t(name)
    val df = src.limit(1).withColumn(column, lit(Forged))
    val out = freshDir("payload-" + name).resolve("p")
    (if (table(name).windowed) df.drop("window") else df).coalesce(1).write.parquet(out.toString)
    Files.list(out).iterator().asScala.find(_.getFileName.toString.endsWith(".parquet")).get
  }

  private lazy val edgesPayload = payload(Edges, "researcherA")
  private lazy val authorshipsPayload = payload(Authorships, "researcherId")

  private def forgedColumn(name: String): String =
    if (name == Edges) "researcherA" else "researcherId"

  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "ACCEPTED")

  /** What one reader returned for one table: forged rows, total rows, or the error. */
  private def observe(df: => DataFrame, name: String, declared: Long): (String, Boolean) =
    Try {
      val d = df
      (d.filter(col(forgedColumn(name)) === Forged).count(), d.count())
    } match {
      case Success((f, n)) =>
        val differs = f > 0L || n != declared
        ((if (f > 0L) "FORGED " + f else "no forged") + ", rows " + n + "/" + declared, differs)
      case Failure(e) =>
        (
          "ERROR " + e.getClass.getSimpleName + ": " +
            String.valueOf(e.getMessage).split("\n").head.take(120),
          false
        )
    }

  private def place(name: String, rel: String, src: => JPath)(dir: JPath): Unit = {
    val target = dir.resolve(name).resolve(rel)
    Files.createDirectories(target.getParent)
    Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING)
    Files.deleteIfExists(sidecar(target))
  }

  private def variant(id: String, name: String, rel: String): Variant =
    Variant(
      id,
      name,
      rel,
      place(name, rel, if (name == Edges) edgesPayload else authorshipsPayload)
    )

  private val Variants: Vector[Variant] = Vector(
    variant("V01", Authorships, "_x=1.snappy.parquet"),
    variant("V02", Edges, W + "/_x=1.snappy.parquet"),
    variant("V03", Edges, "_x=1.snappy.parquet"),
    variant("V04", Authorships, "_forged.snappy.parquet"),
    variant("V05", Authorships, "_SUCCESS"),
    variant("V06", Authorships, "_SUCCESS=1.snappy.parquet"),
    variant("V07", Authorships, "_metadata"),
    variant("V08", Authorships, "_common_metadata"),
    variant("V09", Authorships, ".hidden.snappy.parquet"),
    variant("V10", Authorships, ".forged.crc"),
    variant("V11", Edges, "_window=2020-2021/part-00000-te1.snappy.parquet"),
    variant("V12", Edges, ".window=2020-2021/part-00000-te1.snappy.parquet"),
    variant("V13", Edges, W + "/nested/part-00000-te1.snappy.parquet"),
    variant("V14", Edges, W + "/_nested/part-00000-te1.snappy.parquet"),
    variant("V15", Edges, W + "/_x=1/part-00000-te1.snappy.parquet"),
    variant("V16", Authorships, "part-99999-te1.snappy.parquet._COPYING_"),
    variant("V17", Edges, "window=2099-2099/part-00000-te1.snappy.parquet"),
    variant("V18", Authorships, "_temporary/0/part-00000-te1.snappy.parquet")
  )

  private lazy val observed: Vector[Observed] = Variants.map { v =>
    val dir = copyRun(runDir, "variant-" + v.id)
    v.prepare(dir)
    val declared = declaredRows(dir)(v.tableName)
    // readVerified itself may throw: partition discovery runs when it builds its frames.
    val (verify, viaVerified, defect) =
      Try(CollabOutputs.readVerified(spark, hadoopPath(dir))) match {
        case Failure(e) =>
          (
            "THREW " + e.getClass.getSimpleName + ": " +
              String.valueOf(e.getMessage).split("\n").head.take(120),
            "not returned (threw)",
            false
          )
        case Success(Left(r)) =>
          (r.code + " [" + r.detail.take(90) + "]", "not returned (refused)", false)
        case Success(Right(m)) =>
          val (seen, differs) = observe(m(v.tableName), v.tableName, declared)
          ("ACCEPTED", seen, differs)
      }
    val (viaRead, _) = observe(
      CollabOutputs.read(spark, hadoopPath(dir), table(v.tableName)),
      v.tableName,
      declared
    )
    val (viaSpark, _) =
      observe(spark.read.parquet(dir.resolve(v.tableName).toString), v.tableName, declared)
    Observed(
      v,
      verify,
      viaVerified,
      viaRead,
      viaSpark,
      defect,
      viaRead.startsWith("FORGED")
    )
  }

  // ---- F1 reproduction --------------------------------------------------------------------------

  test(
    "F1 reproduction: per variant, readVerified accepted AND returned data differs is a defect"
  ) {
    info(
      "Spark on the classpath: " + spark.version + " (org.apache.spark.SPARK_VERSION " +
        org.apache.spark.SPARK_VERSION + ")"
    )
    assertResult("COMPLETE")(written.status)
    observed.foreach { o =>
      info(
        o.v.id + " | " + o.v.tableName + "/" + o.v.rel + " | verify " + o.verify +
          " | readVerified: " + o.viaVerified + " | read: " + o.viaRead + " | spark.read: " +
          o.viaSpark + (if (o.defect) " | DEFECT" else "")
      )
    }
    val defects = observed.filter(_.defect).map(o => o.v.id + " " + o.v.tableName + "/" + o.v.rel)
    assert(
      defects.isEmpty,
      "verification accepted, returned data differs: " + defects.mkString("; ")
    )
  }

  test("TE-1 verifier rule covers every file Spark actually read in every variant") {
    // Te1SparkFiles.readAsData (used by Te1CoreFixtureSpec's verifier) must never miss a file whose
    // planted rows Spark returned. It may be conservative: V03 showed that Spark 3.5 ignores a file
    // directly under the table directory of a window-partitioned table, which the rule still treats
    // as data, so the verifier flags it (fail closed).
    val missed = observed
      .filter(o => o.readSawForged && !Te1SparkFiles.readAsData(o.v.rel))
      .map(o => o.v.id + " " + o.v.rel)
    val conservative = observed
      .filter(o =>
        !o.viaRead.startsWith("ERROR") && !o.readSawForged && Te1SparkFiles.readAsData(o.v.rel)
      )
      .map(o => o.v.id + " " + o.v.rel)
    info("rule conservative (flags, Spark did not read): " + conservative.mkString("; "))
    assert(missed.isEmpty, "Spark read files the rule skips: " + missed.mkString("\n"))
    // Positive evidence that the rule is not vacuous: Spark read the planted rows of V01, V02, V06,
    // V13 and V17 through the unverified read.
    assertResult(Set("V01", "V02", "V06", "V13", "V17"))(
      observed.filter(_.readSawForged).map(_.v.id).toSet
    )
  }

  test("F1 time-of-check: a listed file rewritten after readVerified returns is read unverified") {
    // readVerified returns lazy DataFrames. Rewrite a listed canonical-authorships part after
    // verification (sidecar removed, as on S3) and act on the returned frame.
    val dir = copyRun(runDir, "toctou")
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(dir)))
    val listed = Files
      .list(dir.resolve(Authorships))
      .iterator()
      .asScala
      .filter(_.getFileName.toString.startsWith("part-"))
      .toVector
    assert(listed.nonEmpty)
    // Rewrite the first listed part with the forged payload under the same name.
    Files.copy(authorshipsPayload, listed.head, StandardCopyOption.REPLACE_EXISTING)
    Files.deleteIfExists(sidecar(listed.head))
    val declared = declaredRows(dir)(Authorships)
    val (seen, differs) = observe(frames(Authorships), Authorships, declared)
    info("after verification, the returned frame read: " + seen)
    assert(!differs, "verified frame returned data that was never verified: " + seen)
  }

  // ---- contract checks --------------------------------------------------------------------------

  test(
    "contract: missing, extra, renamed and modified data files are refused with specific codes"
  ) {
    val listed = Files
      .list(runDir.resolve(Authorships))
      .iterator()
      .asScala
      .map(_.getFileName.toString)
      .filter(_.startsWith("part-"))
      .toVector
      .sorted
    val first = listed.head
    def withCopy(name: String)(f: JPath => Unit): String = {
      val d = copyRun(runDir, name)
      f(d)
      code(CollabOutputs.readVerified(spark, hadoopPath(d)))
    }
    val a = Authorships + "/"
    val got = Vector(
      "missing" -> withCopy("c-missing") { d =>
        Files.delete(d.resolve(a + first)); Files.deleteIfExists(sidecar(d.resolve(a + first)))
      },
      "extra" -> withCopy("c-extra") { d =>
        Files.copy(authorshipsPayload, d.resolve(a + "part-99999-te1-extra.snappy.parquet"))
      },
      "renamed" -> withCopy("c-renamed") { d =>
        Files.move(d.resolve(a + first), d.resolve(a + "part-77777-te1-renamed.snappy.parquet"))
        Files.deleteIfExists(sidecar(d.resolve(a + first)))
      },
      "renamed to a skipped name" -> withCopy("c-renamed-hidden") { d =>
        Files.move(d.resolve(a + first), d.resolve(a + "_renamed.snappy.parquet"))
        Files.deleteIfExists(sidecar(d.resolve(a + first)))
      },
      "modified" -> withCopy("c-modified") { d =>
        Files.copy(authorshipsPayload, d.resolve(a + first), StandardCopyOption.REPLACE_EXISTING)
        Files.deleteIfExists(sidecar(d.resolve(a + first)))
      },
      "missing table directory" -> withCopy("c-no-table") { d =>
        val s = Files.walk(d.resolve(Authorships))
        try s.iterator().asScala.toVector.reverse.foreach(p => Files.delete(p))
        finally s.close()
      },
      "every file of a table removed" -> withCopy("c-emptied") { d =>
        Files
          .list(d.resolve(Authorships))
          .iterator()
          .asScala
          .filterNot(_.getFileName.toString == "_SUCCESS")
          .foreach(p => Files.delete(p))
      }
    )
    info(got.map { case (k, v) => k + " -> " + v }.mkString("; "))
    assertResult(
      Vector(
        "missing" -> "VERIFY_MISSING_FILE",
        "extra" -> "VERIFY_UNLISTED_FILE",
        // A rename removes a listed name (checked first) and adds an unlisted one.
        "renamed" -> "VERIFY_MISSING_FILE",
        "renamed to a skipped name" -> "VERIFY_MISSING_FILE",
        "modified" -> "VERIFY_DIGEST_MISMATCH",
        "missing table directory" -> "VERIFY_MISSING_FILE",
        "every file of a table removed" -> "VERIFY_MISSING_FILE"
      )
    )(got)
  }

  test(
    "contract: an untouched run verifies; rows, schema, provenance and inventory match the manifest"
  ) {
    // Accepted with legitimate metadata present: _SUCCESS files, .crc sidecars and window=
    // partition directories are all in the written run.
    val all = {
      val s = Files.walk(runDir)
      try s.iterator().asScala.map(_.getFileName.toString).toVector
      finally s.close()
    }
    assert(all.contains("_SUCCESS") && all.exists(_.endsWith(".crc")) && all.contains(W))
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(runDir)))
    val m = manifestOf(runDir)
    val outs = (m / "outputs").items
    // Inventory: exactly the manifest's tables (16 here: no supplied partition, no comparison).
    assertResult(outs.map(o => (o / "table").str).toSet)(frames.keySet)
    assertResult(16)(frames.size)
    outs.foreach { o =>
      val name = (o / "table").str
      val df = frames(name)
      // Row count per table equals the manifest's declared rows.
      assertResult((o / "rows").long, name)(df.count())
      // Schema: names and types equal the manifest's.
      val declared = (o / "schema").items.map(c => ((c / "name").str, (c / "type").str))
      assertResult(declared, name)(
        df.schema.fields.toVector.map(f => (f.name, f.dataType.simpleString))
      )
      // Provenance: every row carries the manifest's run ID and evidence class.
      if (df.columns.contains("graphRunId"))
        assertResult(0L, name)(df.filter(col("graphRunId") =!= (m / "graphRunId").str).count())
      if (df.columns.contains("evidenceClass"))
        assertResult(0L, name)(
          df.filter(col("evidenceClass") =!= (m / "evidenceClass").str).count()
        )
      // Equal to the computed rows.
      assertResult((0L, 0L), name)(sameMultiset(t(name), df))
    }
    // A legitimately empty table is accepted and is empty, as declared.
    assertResult(0L)(declaredRows(runDir)("rejected-records"))
    assertResult(0L)(frames("rejected-records").count())
  }

  /** Local runs A (SYNTHETIC, 19 tables) and B (S2 with a fixture mapping, 18 tables) on disk: the
    * SP-2 pair 60682/60683, the SP-3 pair 60684/60685 and the SP-4 pair 60686/60687. Additional
    * evidence only; Te1CoreFixtureSpec builds and verifies both kinds of run self-contained.
    */
  private val RunPairs: Vector[(String, JPath, JPath)] = Vector(
    "60682/60683" -> "0682" -> "0683",
    "60684/60685" -> "0684" -> "0685",
    "60686/60687" -> "0686" -> "0687"
  ).map { case ((label, a), b) =>
    (
      label,
      Paths.get(
        "modules/spark/target/phase06-local-run/synthetic/run=run-0000000000000000000000000006" + a
      ),
      Paths.get(
        "modules/spark/target/phase06-local-run/s2/run=run-0000000000000000000000000006" + b
      )
    )
  }

  /** The project root: the forked test JVM's cwd is the project or the module directory. */
  private def underRoot(p: JPath): JPath = {
    val cwd = Paths.get("").toAbsolutePath
    Vector(cwd, cwd.getParent, cwd.getParent.getParent)
      .map(_.resolve(p))
      .find(Files.isDirectory(_))
      .getOrElse(cwd.resolve(p))
  }

  test("contract: Run A (19 tables) and Run B (18 tables) each verify against their own manifest") {
    val present = RunPairs
      .map { case (l, a, b) => (l, underRoot(a), underRoot(b)) }
      .filter { case (_, a, b) => Files.isDirectory(a) && Files.isDirectory(b) }
    assume(present.nonEmpty, "no local run pair A/B is present")
    present.foreach { case (label, a, b) =>
      val results =
        Vector("A" -> copyRun(a, "runA"), "B" -> copyRun(b, "runB")).map { case (k, d) =>
          val m = manifestOf(d)
          val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(d)))
          val declared =
            (m / "outputs").items.map(o => (o / "table").str -> (o / "rows").long).toMap
          assertResult(declared.keySet, label + " " + k)(frames.keySet)
          declared.foreach { case (n, r) =>
            assertResult(r, label + " " + k + " " + n)(frames(n).count())
          }
          assertResult("COMPLETE", label + " " + k)((m / "status").str)
          k -> ((m, declared.keySet))
        }.toMap
      val (ma, ta) = results("A")
      val (mb, tb) = results("B")
      assertResult(19, label)(ta.size)
      assertResult(18, label)(tb.size)
      // The one difference: partition-comparison exists only with a supplied partition (Run A).
      assertResult(Set("partition-comparison"), label)(ta -- tb)
      assertResult(Set.empty[String], label)(tb -- ta)
      assert(ma / "parameters" / "suppliedPartition" != WireValueNull, label)
      assertResult(WireValueNull, label)(mb / "parameters" / "suppliedPartition")
      info(label + ": A " + (ma / "evidenceClass").str + ", B " + (mb / "evidenceClass").str)
      // SP-3 manifests carry the integration block (record 22): FIXTURE for the SYNTHETIC run,
      // SYNTHETIC_DERIVED for the S2 run with a fixture mapping; gates G1-G6 open; never a claim
      // of integration.
      if (ma.has("integration")) {
        assertResult("FIXTURE", label)((ma / "integration" / "integrationLevel").str)
        assertResult("SYNTHETIC_DERIVED", label)((mb / "integration" / "integrationLevel").str)
        Vector(ma, mb).foreach { m =>
          assertResult((1 to 6).map("G" + _).toVector, label)(
            (m / "integration" / "openGates").strings
          )
          assert(!(m / "integration" / "claim").str.toLowerCase.contains("integrated"), label)
        }
      }
    }
  }

  private val WireValueNull = scholarchain.domain.WireValue.WNull

  // ---- publication ------------------------------------------------------------------------------

  /** The base result plus a trailing one-row table whose evaluation calls Te1Trigger.touch(). */
  private def withTrigger(extraInvariant: Option[InvariantResult] = None): CollabResult =
    new CollabResult(
      result.config,
      result.input,
      result.mapping,
      result.evidenceClass,
      result.tables :+ OutputTable(
        "te1-trigger",
        Te1Trigger.frame(spark),
        windowed = false,
        Seq("x")
      ),
      result.counts,
      result.invariants ++ extraInvariant.toVector,
      result.algorithms,
      result.shuffleEvidence,
      result.inputPartitions,
      Vector.empty
    )

  // CollabOutputs.runDir layout: <out>/run=<graphRunId>.
  private def runDirOf(outRoot: JPath): JPath = outRoot.resolve("run=" + result.config.graphRunId)

  test("publication: a forged file present before the write-time readback blocks COMPLETE") {
    // The trigger table is written last. Its first evaluation (its own write) happens after every
    // other table is written and before any readback: it plants _x=1.snappy.parquet into
    // coauthor-edges/window=2020-2021. The readback (unverified read) sees it.
    val out = freshDir("pub-before").resolve("out")
    val target = runDirOf(out).resolve(Edges).resolve(W).resolve("_x=1.snappy.parquet")
    Te1Trigger.arm(() => true, () => Files.copy(edgesPayload, target))
    val w =
      try ok(CollabOutputs.write(spark, withTrigger(), hadoopPath(out), Vector.empty))
      finally Te1Trigger.disarm()
    assert(Files.exists(target), "the planted file exists")
    info(
      "status " + w.status + "; readVerified: " +
        code(CollabOutputs.readVerified(spark, hadoopPath(runDirOf(out))))
    )
    assert(w.status != "COMPLETE", "status " + w.status)
  }

  test("publication: data planted after the write-time readback must not be published COMPLETE") {
    // The trigger fires on its first evaluation after its own _SUCCESS exists, that is during its
    // readback. Under SP-3's write order that is AFTER the first closed-world listing and its
    // digests (taken before any readback) and after every other table's readback, and BEFORE the
    // second listing and its digests. It plants a normal part file into
    // coauthor-edges/window=2020-2021. Contract: a COMPLETE run's verified data equals the rows
    // that were built and read back.
    val out = freshDir("pub-after").resolve("out")
    val dir = runDirOf(out)
    val target = dir.resolve(Edges).resolve(W).resolve("part-99999-te1-late.snappy.parquet")
    val success = dir.resolve("te1-trigger").resolve("_SUCCESS")
    Te1Trigger.arm(() => Files.exists(success), () => Files.copy(edgesPayload, target))
    val w =
      try ok(CollabOutputs.write(spark, withTrigger(), hadoopPath(out), Vector.empty))
      finally Te1Trigger.disarm()
    assert(Files.exists(target), "the trigger fired during the readback")
    val verified = CollabOutputs.readVerified(spark, hadoopPath(dir))
    val listed = (manifestOf(dir) / "outputs").items
      .flatMap(o => (o / "files").items)
      .exists(f => (f / "path").str.endsWith("part-99999-te1-late.snappy.parquet"))
    val forged = verified.toOption
      .map(_(Edges).filter(col("researcherA") === Forged).count())
      .getOrElse(-1L)
    info(
      "status " + w.status + "; late file listed in manifest: " + listed + "; readVerified " +
        code(verified) + "; forged rows returned " + forged
    )
    assert(
      !(w.status == "COMPLETE" && forged > 0L),
      "published COMPLETE with " + forged + " planted row(s) certified by the manifest digests"
    )
    // TE-3 (record 26, B1): the specific fail-closed branch, not only the negated conjunction.
    // The plant happens after the readback, so the readback itself passed; only the second
    // listing and its digests can see the late file. Hence:
    //   readbackPassed = true; status = VERIFY_FAILED (not READBACK_FAILED, not COMPLETE);
    //   publication.verified = false, and the late file is reported by the publication block;
    //   the late file is not a listed output; readVerified refuses the run on its status.
    val late = Edges + "/" + W + "/part-99999-te1-late.snappy.parquet"
    assert(w.readbackPassed, "the readback ran before the plant")
    assertResult("VERIFY_FAILED")(w.status)
    val m = manifestOf(dir)
    assertResult("VERIFY_FAILED")((m / "status").str)
    val publication = m / "publication"
    assertResult(false)((publication / "verified").bool)
    val reported = (publication / "changedAfterReadback").strings ++
      (publication / "unexpectedFiles").strings
    assert(reported.contains(late), "publication block: " + reported.mkString(", "))
    assert(!listed, "the late file is not a listed output")
    assertResult("VERIFY_STATUS_NOT_COMPLETE")(code(verified))
  }

  test("publication: readVerified refuses a run whose manifest status is not COMPLETE") {
    // Same clean data, one forced failing invariant: write publishes status INVARIANT_FAILED.
    // Contract: a failed run is never returned as a verified, successful result.
    Te1Trigger.disarm()
    val out = freshDir("pub-invariant").resolve("out")
    val w = ok(
      CollabOutputs.write(
        spark,
        withTrigger(Some(InvariantResult("te1 forced failure", 0L, 1L))),
        hadoopPath(out),
        Vector.empty
      )
    )
    assertResult("INVARIANT_FAILED")(w.status)
    val dir = runDirOf(out)
    assertResult("INVARIANT_FAILED")((manifestOf(dir) / "status").str)
    val verified = CollabOutputs.readVerified(spark, hadoopPath(dir))
    info("readVerified on an INVARIANT_FAILED run: " + code(verified))
    assert(
      verified.isLeft,
      "readVerified returned the tables of an INVARIANT_FAILED run as verified"
    )
    assertResult("VERIFY_STATUS_NOT_COMPLETE")(code(verified))
  }

  // ---- SP-3 declared-value checks and the integration block -------------------------------------

  import scholarchain.domain.{WireJson, WireValue}
  import scholarchain.domain.WireValue._

  /** Rewrites one field of the manifest JSON tree; `f` sees each (path, value). */
  private def rewrite(
      v: WireValue,
      path: Vector[String],
      f: (Vector[String], WireValue) => WireValue
  ): WireValue =
    f(
      path,
      v match {
        case WObject(fs) => WObject(fs.map { case (k, x) => k -> rewrite(x, path :+ k, f) })
        case WArray(xs)  => WArray(xs.map(x => rewrite(x, path, f)))
        case other       => other
      }
    )

  /** A copy of the base run whose manifest is edited (data files and their digests untouched). The
    * manifest's own .crc sidecar is removed, as Hadoop would otherwise refuse the edited bytes.
    */
  private def editedManifestRun(
      name: String
  )(f: (Vector[String], WireValue) => WireValue): JPath = {
    val d = copyRun(runDir, name)
    val m = d.resolve(CollabOutputs.ManifestFileName)
    val edited = rewrite(manifestOf(d), Vector.empty, f)
    Files.write(m, WireJson.render(edited).getBytes(StandardCharsets.UTF_8))
    Files.deleteIfExists(sidecar(m))
    d
  }

  test(
    "SP-3 declared values: manifest-only edits are refused (rows, schema, run ID, class, status)"
  ) {
    // Each edit leaves every data file and its listed digest intact, so only a declared-value check
    // can refuse it. Within the outputs entry of canonical-authorships (CA):
    //   rows: CA declares 5 rows; edited to 6.
    //   schema: CA column mentionCount is a long (bigint); declared as int.
    // Top level: graphRunId edited to another valid run ID; evidenceClass SYNTHETIC -> REAL_SAMPLE;
    // status COMPLETE -> READBACK_FAILED.
    val caRows = declaredRows(runDir)(Authorships)
    def inCaEntry(path: Vector[String], v: WireValue): Boolean = v match {
      case WObject(fs) if path == Vector("outputs") =>
        fs.exists { case (k, x) => k == "table" && x == WString(Authorships) }
      case _ => false
    }
    val edits: Vector[(String, (Vector[String], WireValue) => WireValue)] = Vector(
      "rows" -> { (path: Vector[String], v: WireValue) =>
        v match {
          case WObject(fs) if inCaEntry(path, v) =>
            WObject(fs.map {
              case ("rows", _) => "rows" -> WNumber((caRows + 1L).toString)
              case other       => other
            })
          case other => other
        }
      },
      "schema" -> { (path: Vector[String], v: WireValue) =>
        v match {
          case WObject(fs) if inCaEntry(path, v) =>
            WObject(fs.map {
              case ("schema", WArray(cols)) =>
                "schema" -> WArray(cols.map {
                  case WObject(c) if c.contains("name" -> WString("mentionCount")) =>
                    WObject(c.map {
                      case ("type", _) => "type" -> WString("int")
                      case x           => x
                    })
                  case x => x
                })
              case other => other
            })
          case other => other
        }
      },
      "graphRunId" -> { (path: Vector[String], v: WireValue) =>
        if (path == Vector("graphRunId")) WString(runId(0x7e1cdeadL)) else v
      },
      "evidenceClass" -> { (path: Vector[String], v: WireValue) =>
        if (path == Vector("evidenceClass")) WString("REAL_SAMPLE") else v
      },
      "status" -> { (path: Vector[String], v: WireValue) =>
        if (path == Vector("status")) WString("READBACK_FAILED") else v
      }
    )
    val got = edits.map { case (k, f) =>
      k -> code(CollabOutputs.readVerified(spark, hadoopPath(editedManifestRun("m-" + k)(f))))
    }
    info("manifest-only edits: " + got.map { case (k, c) => k + " -> " + c }.mkString("; "))
    got.foreach { case (k, c) => assert(c != "ACCEPTED", k + " edit was accepted") }
    // Status is a declared value with a dedicated code.
    assertResult("VERIFY_STATUS_NOT_COMPLETE")(got.toMap.apply("status"))
  }

  test(
    "SP-3 integration block: the base SYNTHETIC run is FIXTURE, gates G1-G6 open, no claim of integration"
  ) {
    val i = manifestOf(runDir) / "integration"
    assertResult("FIXTURE")((i / "integrationLevel").str)
    assertResult((1 to 6).map("G" + _).toVector)((i / "openGates").strings)
    assertResult("FX-COMPLETE-WORK-1")((i / "incompleteWorkRule").str)
    assert(!(i / "claim").str.toLowerCase.contains("integrated"), (i / "claim").str)
    assert(!(i / "fixtureRuleOnRealInputAuthorized").bool)
  }

  test("a declared-empty table must keep its directory and _SUCCESS (deleting either is refused)") {
    // Hand derivation: te1-empty is a windowed table with zero rows. partitionBy("window") on no
    // rows creates no window= directory and no data file, so the manifest declares rows 0 and
    // files []; only <table>/_SUCCESS marks the table as written. SP-4 requires that marker for
    // every declared table (record 26, N3: a missing table must not pass as a valid empty one).
    Te1Trigger.disarm()
    val empty = OutputTable(
      "te1-empty",
      t(Edges).filter(lit(false)),
      windowed = true,
      Seq("researcherA", "researcherB")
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
    val out = freshDir("declared-empty").resolve("out")
    val w = ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty))
    assertResult("COMPLETE")(w.status)
    val dir = runDirOf(out)
    val entry = (manifestOf(dir) / "outputs").items.find(o => (o / "table").str == "te1-empty").get
    assertResult(0L)((entry / "rows").long)
    assertResult(Vector.empty[WireValue])((entry / "files").items)
    assert(Files.isRegularFile(dir.resolve("te1-empty").resolve("_SUCCESS")))
    // A legitimately empty table is accepted and is empty.
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(dir)))
    assertResult(0L)(frames("te1-empty").count())
    // Its whole directory deleted: refused.
    val noDir = copyRun(dir, "empty-no-dir")
    val s1 = Files.walk(noDir.resolve("te1-empty"))
    try s1.iterator().asScala.toVector.reverse.foreach(p => Files.delete(p))
    finally s1.close()
    assertResult("VERIFY_MISSING_FILE")(code(CollabOutputs.readVerified(spark, hadoopPath(noDir))))
    // Only its _SUCCESS (and the sidecar) deleted: refused.
    val noMarker = copyRun(dir, "empty-no-marker")
    val marker = noMarker.resolve("te1-empty").resolve("_SUCCESS")
    Files.delete(marker)
    Files.deleteIfExists(sidecar(marker))
    assertResult("VERIFY_MISSING_FILE")(
      code(CollabOutputs.readVerified(spark, hadoopPath(noMarker)))
    )
  }

  // ---- N-g (CR-4): run directories whose path holds a space or a percent sign --------------------

  /** Writes the base run under `<fresh>/<parent>/out`, then reads it back verified. Returns the
    * write status, the readVerified outcome, and per-table (returned rows, declared rows, equal to
    * the computed rows) for every returned table.
    */
  private def runUnder(
      parent: String
  ): (String, String, Vector[(String, Long, Long, Boolean)], String) = {
    Te1Trigger.disarm()
    val out = freshDir("odd-path").resolve(parent).resolve("out")
    Files.createDirectories(out.getParent)
    val w = ok(CollabOutputs.write(spark, result, hadoopPath(out), Vector.empty))
    val dir = runDirOf(out)
    assert(
      Files.isDirectory(dir),
      "the run directory exists on disk under the literal name: " + dir
    )
    val declared = declaredRows(dir)
    val verified = Try(CollabOutputs.readVerified(spark, hadoopPath(dir)))
    val outcome = verified match {
      case Failure(e)        => "THREW " + e.getClass.getSimpleName + ": " + e.getMessage
      case Success(Left(r))  => r.code + ": " + r.detail.take(300)
      case Success(Right(_)) => "ACCEPTED"
    }
    val tables = verified match {
      case Success(Right(m)) =>
        m.toVector.sortBy(_._1).map { case (n, df) =>
          val (x, y) = sameMultiset(t(n), df)
          (n, df.count(), declared(n), x == 0L && y == 0L)
        }
      case _ => Vector.empty
    }
    info(
      "parent '" + parent + "': write status " + w.status + "; readVerified " + outcome +
        (if (tables.isEmpty) ""
         else
           "; rows returned/declared " +
             tables
               .map { case (n, a, b, eq) => n + " " + a + "/" + b + (if (eq) "" else " DIFFERS") }
               .mkString(", "))
    )
    // Diagnostic, to locate the defect for routing: the same run with only the manifest status
    // set to COMPLETE (data, digests and listings untouched; sidecar removed). This isolates
    // readVerified's own path handling from write's readback.
    val patched = copyRun(dir, "odd-path-patched")
    val m = patched.resolve(CollabOutputs.ManifestFileName)
    val edited = rewrite(
      manifestOf(patched),
      Vector.empty,
      (path: Vector[String], v: WireValue) =>
        if (path == Vector("status")) WString("COMPLETE") else v
    )
    Files.write(m, WireJson.render(edited).getBytes(StandardCharsets.UTF_8))
    Files.deleteIfExists(sidecar(m))
    val patchedOutcome = Try(CollabOutputs.readVerified(spark, hadoopPath(patched))) match {
      case Failure(e)        => "THREW " + e.getClass.getSimpleName
      case Success(Left(r))  => r.code + ": " + r.detail.take(200)
      case Success(Right(_)) => "ACCEPTED"
    }
    info(
      "parent '" + parent + "', manifest status patched to COMPLETE: readVerified " + patchedOutcome
    )
    (w.status, outcome, tables, patchedOutcome)
  }

  // Contract (record 21, TE-4 order): a legitimate run is COMPLETE and verifies wherever it is
  // written; the path characters below are not Hadoop glob or path-list characters, so write does
  // not refuse them. Hand expectation for the base run (d1, d2; one window 2020-2021): 16 tables,
  // each returned with exactly its declared rows and equal to the computed rows. A refusal here
  // would be a false negative (fail-closed, but a defect).
  Vector("space" -> "a b", "percent" -> "p%20q").foreach { case (label, parent) =>
    test(
      "N-g: a run written under a directory named '" + parent + "' (" + label + ") is COMPLETE and verifies"
    ) {
      val (status, outcome, tables, patchedOutcome) = runUnder(parent)
      // Every contract failure is reported together, so the evidence names write and reader.
      val problems = Vector(
        if (status != "COMPLETE") Some("write status " + status) else None,
        if (outcome != "ACCEPTED") Some("readVerified " + outcome.take(200)) else None,
        if (patchedOutcome != "ACCEPTED")
          Some("readVerified with status patched to COMPLETE: " + patchedOutcome.take(200))
        else None
      ).flatten
      assert(problems.isEmpty, problems.mkString(" | "))
      assertResult(16)(tables.size)
      tables.foreach { case (n, got, decl, equal) =>
        assertResult(decl, n)(got)
        assert(equal, n + " differs from the computed rows")
      }
    }
  }
}

object Te1ReaderContractSpec {
  final case class Variant(id: String, tableName: String, rel: String, prepare: JPath => Unit)

  final case class Observed(
      v: Variant,
      verify: String,
      viaVerified: String,
      viaRead: String,
      viaSpark: String,
      defect: Boolean,
      readSawForged: Boolean
  )
}
