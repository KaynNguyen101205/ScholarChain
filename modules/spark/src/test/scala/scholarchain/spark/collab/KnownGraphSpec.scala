package scholarchain.spark.collab

import scala.collection.JavaConverters._

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.{letter, workName, ResearcherOf}
import scholarchain.spark.collab.KnownGraphExpected._

/** Known-graph acceptance for the core fixture w1-w6 (SYNTHETIC). Every value of record 02 is
  * asserted for each of the three windows; records 02 and 08 are the independent expectations.
  */
class KnownGraphSpec extends AnyFunSuite with LocalSparkSuite with Record02Checks {

  private lazy val runDir = freshDir("core")

  private lazy val result: CollabResult = ok(
    CollabGraph.build(
      spark,
      KnownGraph.inputOf(spark, KnownGraph.Core),
      KnownGraph.mappingOf(KnownGraph.Core),
      KnownGraph.config(
        "run-00000000000000000000000000060610",
        runDir.resolve("checkpoints").toString
      )
    )
  )

  test("the run is SYNTHETIC, every invariant passes, and nothing was rejected") {
    assertResult("SYNTHETIC")(result.evidenceClass)
    result.invariants.foreach(i =>
      info((if (i.passed) "PASS " else "FAIL ") + i.name + " = " + i.actual)
    )
    assert(result.invariantsPassed, result.invariants.filterNot(_.passed).mkString("\n"))
    assertResult(0L)(result.count("rejected.total"))
    assertResult(6L)(result.count("works.included"))
    assertResult(0L)(result.count("works.excluded"))
    // w1-w6 mentions: 3 + 3 + 2 + 2 + 3 + 1 = 14.
    assertResult(14L)(result.count("mentions.valid"))
    // w5: three mentions collapse to two canonical authorships (D, E); E has two mentions.
    // Canonical authorships: 3 + 3 + 2 + 2 + 2 + 1 = 13.
    assertResult(13L)(result.count("canonicalAuthorships"))
  }

  test("w5: two distinct researchers, E counted once, no E-E self-pair, D-E once for w5") {
    val w5 = rows(
      result
        .table("canonical-authorships")
        .filter(col("canonicalWorkId") === KnownGraph.workId("w5"))
    )
    assertResult(Map("D" -> 1L, "E" -> 2L))(
      w5.map(r => letter(r.getAs[String]("researcherId")) -> long(r, "mentionCount")).toMap
    )
    val selfPairs = result.table("coauthor-edges").filter(col("researcherA") === col("researcherB"))
    assertResult(0L)(selfPairs.count())
    val de = rowsIn(result.table("coauthor-edges"), "2021-2021")
      .filter(r =>
        letter(r.getAs[String]("researcherA")) == "D" && letter(
          r.getAs[String]("researcherB")
        ) == "E"
      )
    assertResult(Vector(1L))(de.map(long(_, "weight")))
  }

  protected def checked: CollabResult = result
  protected def workCounts: Map[String, (Long, Long, Long)] =
    All.map(w => w.id -> ((w.inputWorks, w.includedWorks, w.excludedWorks))).toMap

  record02Tests("w1-w6")

  test("temporal comparison 2020-2020 > 2021-2021: continuing, new and ended collaborations") {
    val edges = rows(result.table("edge-temporal")).map { r =>
      (letter(r.getAs[String]("researcherA")) + "-" + letter(r.getAs[String]("researcherB"))) ->
        r.getAs[String]("status")
    }.toMap
    assertResult(
      Map(
        "A-B" -> "CONTINUING",
        "D-E" -> "CONTINUING",
        "C-D" -> "NEW",
        "A-C" -> "ENDED",
        "B-C" -> "ENDED",
        "D-F" -> "ENDED",
        "E-F" -> "ENDED"
      )
    )(edges)
    val people = rows(result.table("researcher-temporal")).map { r =>
      letter(r.getAs[String]("researcherId")) -> r.getAs[String]("status")
    }.toMap
    assertResult(
      Map(
        "A" -> "CONTINUING",
        "B" -> "CONTINUING",
        "C" -> "CONTINUING",
        "D" -> "CONTINUING",
        "E" -> "CONTINUING",
        "F" -> "EXITED",
        "G" -> "ENTERED"
      )
    )(people)
  }

  test(
    "work identity: canonical work = J09 workId (identity-v0); duplicate source works are not merged"
  ) {
    val wi = result.table("work-inclusion")
    assertResult(0L)(wi.filter(col("canonicalWorkId") =!= col("workId")).count())
    assertResult(0L)(wi.filter(col("workCanonicalizer") =!= CollabModel.WorkCanonicalizer).count())
  }

  test(
    "detected communities: coverage, sizes, cross-community edges and independent bridge check"
  ) {
    info(
      "label propagation: " + result.algorithms
        .filter(_._1.startsWith("communities"))
        .mkString("; ")
    )
    for (w <- All) {
      val members = rowsIn(result.table("communities"), w.id)
        .map(r => letter(r.getAs[String]("researcherId")) -> letter(r.getAs[String]("communityId")))
        .toMap
      assertResult(w.nodes.keySet, "coverage")(members.keySet)
      val groups = members.groupBy(_._2).map { case (c, m) => c -> m.keySet }
      info(
        w.id + " detected communities: " + groups.values
          .map(_.toVector.sorted.mkString("{", ",", "}"))
          .toVector
          .sorted
          .mkString(" ")
      )
      groups.foreach { case (c, m) => assertResult(m.min, "communityId = smallest member")(c) }
      val summary = rowsIn(result.table("community-summary"), w.id)
        .map(r => letter(r.getAs[String]("communityId")) -> r)
        .toMap
      assertResult(groups.keySet)(summary.keySet)
      groups.foreach { case (c, m) =>
        assertResult(m.size.toLong)(long(summary(c), "communitySize"))
        val internal = w.edges.filter(e => m(e.a) && m(e.b))
        val crossing = w.edges.filter(e => m(e.a) != m(e.b))
        assertResult(internal.size.toLong)(long(summary(c), "internalEdges"))
        assertResult(internal.map(_.weight).sum)(long(summary(c), "internalWeight"))
        assertResult(crossing.size.toLong)(long(summary(c), "crossEdges"))
      }
      // Bridge metrics against the detected partition, recomputed here from the expected edges.
      val detected =
        rowsIn(result.table("bridge-metrics").filter(col("partitionKind") === "DETECTED"), w.id)
          .map(r => letter(r.getAs[String]("researcherId")) -> r)
          .toMap
      w.nodes.keys.foreach { l =>
        val nbrs = w.edges.collect {
          case e if e.a == l => e.b -> e.weight
          case e if e.b == l => e.a -> e.weight
        }
        val k = nbrs.size.toLong
        val r = detected(l)
        val cross = nbrs.filter(x => members(x._1) != members(l))
        assertResult(k)(long(r, "degree"))
        assertResult(cross.size.toLong)(long(r, "crossCommunityDegree"))
        assertResult(cross.map(_._2).sum)(long(r, "crossCommunityWeight"))
        assertResult(cross.map(x => members(x._1)).distinct.size.toLong)(
          long(r, "externalCommunities")
        )
        if (k == 0L) assert(r.isNullAt(r.fieldIndex("participation")))
        else {
          val sumSq = nbrs.groupBy(x => members(x._1)).values.map(v => v.size.toLong * v.size).sum
          assertResult(k * k - sumSq)(long(r, "participationNumerator"))
          assertResult(k * k)(long(r, "participationDenominator"))
        }
      }
    }
  }

  test("supplied vs detected partitions are compared without label IDs") {
    val cmp = rows(result.table("partition-comparison"))
    assertResult(All.map(_.id).toSet)(cmp.map(_.getAs[String]("window")).toSet)
    cmp.foreach { r =>
      val identical = r.getAs[Boolean]("identical")
      info(
        r.getAs[String]("window") + ": detected vs supplied identical = " + identical + ", cells " +
          long(r, "jointCells") + ", detected " + long(r, "xCommunities") + ", supplied " + long(
            r,
            "yCommunities"
          )
      )
      assertResult(
        long(r, "jointCells") == long(r, "xCommunities") && long(r, "jointCells") == long(
          r,
          "yCommunities"
        ) &&
          long(r, "onlyInX") == 0L && long(r, "onlyInY") == 0L
      )(identical)
      // The supplied partition is applied to every window, but only window nodes are compared.
      assertResult(0L)(long(r, "onlyInX"))
      assertResult(0L)(long(r, "onlyInY"))
    }
  }

  test("semantic summaries are deterministic text from computed values, marked PROPOSAL") {
    val s = result.table("semantic-summaries")
    assertResult(0L)(s.filter(col("summaryVersion") =!= CollabModel.SummaryVersion).count())
    val Vector(d) = rowsIn(
      s.filter(
        col("subjectKind") === "RESEARCHER_WINDOW" && col("subjectId") === ResearcherOf("D")
      ),
      "2020-2021"
    )
    info(d.getAs[String]("text"))
    assert(
      d.getAs[String]("text")
        .contains("3 works (P); 3 distinct coauthors (C); 4 coauthor slots (T)")
    )
    assert(d.getAs[String]("text").contains("average coauthors per work 4/3 (A)"))
    assert(d.getAs[String]("text").contains("collaboration weight 4 distinct shared works (W)"))
  }

  /** The run written once, whichever test asks first (no test depends on another's order). */
  private lazy val writtenRun: CollabOutputs.Written = ok(
    CollabOutputs.write(
      spark,
      result,
      hadoopPath(runDir.resolve("out")),
      Vector("runner" -> "KnownGraphSpec")
    )
  )

  test("outputs: partitioned Parquet, readback equal, manifest written last with digests") {
    val written = writtenRun
    assertResult("COMPLETE")(written.status)
    assert(written.readbackPassed)
    val manifest = new String(
      java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(written.manifestPath.toUri)),
      "UTF-8"
    )
    val sha = "sha256:" + scholarchain.domain.IdHash.hex(
      java.security.MessageDigest.getInstance("SHA-256").digest(manifest.getBytes("UTF-8"))
    )
    assertResult(written.manifestSha256)(sha)
    // The manifest is strict JSON (no repeated key), as the core parser requires.
    assert(scholarchain.domain.WireJson.parse(manifest).isRight)
    assert(manifest.contains("\"evidenceClass\":\"SYNTHETIC\""))
    assert(manifest.contains("\"incompleteWorkRule\":\"FX-COMPLETE-WORK-1\""))
    assert(manifest.contains("\"integrationLevel\":\"FIXTURE\""))
    assert(manifest.contains("\"openGates\":[\"G1\",\"G2\",\"G3\",\"G4\",\"G5\",\"G6\"]"))
    assert(manifest.contains("\"workCanonicalization\":\"IDENTITY_V0_NO_ACCEPTED_WORK_LINK\""))
    assert(manifest.contains("NOT_ACCEPTED_REAL_DATA_POLICY"))
    assert(
      java.nio.file.Files.isDirectory(
        java.nio.file.Paths
          .get(written.runDir.toUri)
          .resolve("coauthor-edges")
          .resolve("window=2020-2021")
      )
    )
    // The manifest is written last: no data file is newer than it.
    val runPath = java.nio.file.Paths.get(written.runDir.toUri)
    val manifestTime =
      java.nio.file.Files.getLastModifiedTime(runPath.resolve(CollabOutputs.ManifestFileName))
    val stream = java.nio.file.Files.walk(runPath)
    val newer =
      try
        stream.iterator().asScala.toVector.filter { f =>
          java.nio.file.Files.isRegularFile(f) &&
          f.getFileName.toString != CollabOutputs.ManifestFileName &&
          !f.getFileName.toString.startsWith(".") &&
          java.nio.file.Files.getLastModifiedTime(f).compareTo(manifestTime) > 0
        }
      finally stream.close()
    assert(newer.isEmpty, "files newer than the manifest: " + newer.mkString(", "))
    // A second write of the same run is refused: runs are immutable.
    assertResult(Left(CollabRefusal.OutputExists))(
      CollabOutputs
        .write(spark, result, hadoopPath(runDir.resolve("out")), Vector.empty)
        .left
        .map(_.code)
    )
    info("manifest " + written.manifestPath + " " + written.manifestSha256)
  }

  test("verified read: refuses a tampered, missing or unlisted file; reads an intact run") {
    val written = java.nio.file.Paths.get(writtenRun.runDir.toUri)
    val intact = ok(CollabOutputs.readVerified(spark, hadoopPath(written)))
    assertResult(result.tables.map(_.name).toSet)(intact.keySet)
    assert(sameRows(result.table("coauthor-edges"), intact("coauthor-edges")))

    def copy(name: String): java.nio.file.Path = {
      val to = runDir.resolve("tamper-" + name)
      scholarchain.spark.GraphExportReaderSpec.copyTree(written, to)
      to
    }
    def edgeFile(root: java.nio.file.Path): java.nio.file.Path = {
      val d = root.resolve("coauthor-edges").resolve("window=2020-2021")
      val s = java.nio.file.Files.list(d)
      try s.iterator().asScala.filter(_.getFileName.toString.startsWith("part-")).next()
      finally s.close()
    }
    def code(root: java.nio.file.Path): String =
      CollabOutputs
        .readVerified(spark, hadoopPath(root))
        .left
        .map(_.code)
        .fold(identity, _ => "READ")

    // A changed part file (its checksum sidecar removed, so only the SHA-256 can catch it).
    val changed = copy("changed")
    val f = edgeFile(changed)
    java.nio.file.Files.deleteIfExists(f.resolveSibling("." + f.getFileName + ".crc"))
    java.nio.file.Files.write(f, Array[Byte](0), java.nio.file.StandardOpenOption.APPEND)
    assertResult(CollabRefusal.VerifyDigestMismatch)(code(changed))

    // A changed part file whose stale checksum sidecar is kept.
    val stale = copy("stale-crc")
    java.nio.file.Files
      .write(edgeFile(stale), Array[Byte](0), java.nio.file.StandardOpenOption.APPEND)
    assertResult(CollabRefusal.VerifyDigestMismatch)(code(stale))

    val missing = copy("missing")
    java.nio.file.Files.delete(edgeFile(missing))
    assertResult(CollabRefusal.VerifyMissingFile)(code(missing))

    val extra = copy("extra")
    val e = edgeFile(extra)
    java.nio.file.Files.copy(e, e.resolveSibling("part-99999-forged.snappy.parquet"))
    assertResult(CollabRefusal.VerifyUnlistedFile)(code(extra))

    val unpublished = copy("unpublished")
    java.nio.file.Files.delete(unpublished.resolve(CollabOutputs.ManifestFileName))
    assertResult(CollabRefusal.VerifyNotPublished)(code(unpublished))
  }

  /** A copy of the written run with its manifest rewritten by `edit` (on the JSON tree). */
  private def withManifest(name: String)(
      edit: scholarchain.domain.WireValue => scholarchain.domain.WireValue
  ): java.nio.file.Path = {
    val from = java.nio.file.Paths.get(writtenRun.runDir.toUri)
    val to = runDir.resolve("manifest-" + name)
    scholarchain.spark.GraphExportReaderSpec.copyTree(from, to)
    val m = to.resolve(CollabOutputs.ManifestFileName)
    val tree = ok(
      scholarchain.domain.WireJson.parse(new String(java.nio.file.Files.readAllBytes(m), "UTF-8"))
    )
    java.nio.file.Files.write(m, scholarchain.domain.WireJson.render(edit(tree)).getBytes("UTF-8"))
    java.nio.file.Files
      .deleteIfExists(m.resolveSibling("." + CollabOutputs.ManifestFileName + ".crc"))
    to
  }

  import scholarchain.domain.WireValue._

  private def setTop(key: String, v: scholarchain.domain.WireValue)(
      t: scholarchain.domain.WireValue
  ) =
    t match {
      case WObject(fs) => WObject(fs.map { case (k, x) => if (k == key) k -> v else k -> x })
      case other       => other
    }

  /** Applies `f` to the outputs entry of `table`. */
  private def editOutput(
      table: String
  )(f: Map[String, scholarchain.domain.WireValue] => Map[String, scholarchain.domain.WireValue])(
      t: scholarchain.domain.WireValue
  ) =
    t match {
      case WObject(fs) =>
        WObject(fs.map {
          case ("outputs", WArray(items)) =>
            "outputs" -> WArray(items.map {
              case WObject(o) if o.toMap.get("table").contains(WString(table)) =>
                val edited = f(o.toMap)
                WObject(o.map(_._1).filter(edited.contains).map(k => k -> edited(k)))
              case other => other
            })
          case other => other
        })
      case other => other
    }

  private def verifyCode(dir: java.nio.file.Path): String =
    CollabOutputs.readVerified(spark, hadoopPath(dir)).left.map(_.code).fold(identity, _ => "READ")

  test(
    "verified read: manifest-declared status, rows, schema, provenance and layout are enforced"
  ) {
    val cases = Vector(
      "not complete" -> withManifest("status")(setTop("status", WString("READBACK_FAILED"))) ->
        CollabRefusal.VerifyStatusNotComplete,
      "rows" -> withManifest("rows")(
        editOutput("coauthor-edges")(m => m.updated("rows", WNumber("99")))
      ) ->
        CollabRefusal.VerifyRowCountMismatch,
      "provenance" -> withManifest("runid")(
        setTop("graphRunId", WString("run-" + ("0" * 31) + "1"))
      ) ->
        CollabRefusal.VerifyProvenanceMismatch,
      "schema type" -> withManifest("schema")(
        editOutput("components")(m =>
          m.updated(
            "schema",
            m("schema") match {
              case WArray(cols) =>
                WArray(cols.map {
                  case WObject(c) if c.toMap.get("name").contains(WString("componentSize")) =>
                    WObject(c.map { case (k, v) =>
                      if (k == "type") k -> WString("int") else k -> v
                    })
                  case other => other
                })
              case other => other
            }
          )
        )
      ) -> CollabRefusal.VerifySchemaMismatch,
      "unparsable schema type" -> withManifest("badtype")(
        editOutput("components")(m =>
          m.updated(
            "schema",
            WArray(
              Vector(WObject(Vector("name" -> WString("x"), "type" -> WString("not a type <"))))
            )
          )
        )
      ) -> CollabRefusal.VerifyManifestMalformed,
      "schema entry not an object" -> withManifest("schemaentry")(
        editOutput("components")(m =>
          m.updated("schema", WArray(Vector(WString("componentSize bigint"))))
        )
      ) -> CollabRefusal.VerifyManifestMalformed,
      "table name with .." -> withManifest("dotdot")(
        editOutput("components")(m => m.updated("table", WString("..")))
      ) -> CollabRefusal.VerifyManifestMalformed,
      "table name with a separator" -> withManifest("slash")(
        editOutput("components")(m => m.updated("table", WString("a/b")))
      ) -> CollabRefusal.VerifyManifestMalformed,
      "unknown partition column" -> withManifest("partition")(
        editOutput("components")(m => m.updated("partitionColumn", WString("year")))
      ) -> CollabRefusal.VerifyManifestMalformed,
      "partitioned table declared flat" -> withManifest("flat")(
        editOutput("components")(m => m.updated("partitionColumn", WNull))
      ) -> CollabRefusal.VerifyManifestMalformed,
      "rows missing" -> withManifest("norows")(editOutput("components")(m => m - "rows")) ->
        CollabRefusal.VerifyManifestMalformed,
      "not JSON" -> {
        val d = withManifest("notjson")(identity)
        java.nio.file.Files.write(d.resolve(CollabOutputs.ManifestFileName), "{".getBytes("UTF-8"))
        d
      } -> CollabRefusal.VerifyManifestMalformed
    )
    cases.foreach { case ((label, dir), expected) =>
      assertResult(expected, label)(verifyCode(dir))
    }
  }

  test("verified read: returned frames are materialized and never re-read the files") {
    val copy = runDir.resolve("toctou")
    scholarchain.spark.GraphExportReaderSpec
      .copyTree(java.nio.file.Paths.get(writtenRun.runDir.toUri), copy)
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(copy)))
    val before = frames("coauthor-edges").count()
    // Remove every coauthor-edges data file after verification: the frame must not change.
    val s = java.nio.file.Files.walk(copy.resolve("coauthor-edges"))
    try
      s.iterator()
        .asScala
        .toVector
        .filter(p => p.getFileName.toString.startsWith("part-"))
        .foreach(p => java.nio.file.Files.delete(p))
    finally s.close()
    assertResult(before)(frames("coauthor-edges").count())
    assert(sameRows(result.table("coauthor-edges"), frames("coauthor-edges")))
  }

  test("R6: G (single-author w6) is a node in every window with w6: 2021-2021 and 2020-2021") {
    val g =
      rows(result.table("researcher-metrics").filter(col("researcherId") === ResearcherOf("G")))
        .map(r => r.getAs[String]("window") -> (long(r, "works"), long(r, "distinctCoauthors")))
        .toMap
    assertResult(Map("2021-2021" -> ((1L, 0L)), "2020-2021" -> ((1L, 0L))))(g)
    val w6 = rows(result.table("work-inclusion").filter(col("workId") === KnownGraph.workId("w6")))
    assertResult(Vector("INCLUDED"))(w6.map(_.getAs[String]("status")))
  }
}
