package scholarchain.adversarial.spark.collab

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}
import java.security.MessageDigest

import scala.collection.JavaConverters._

import org.apache.spark.sql.DataFrame
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok, rows}

import Te1Json._

/** TE-5, PHASE-06-LOCAL-PREP-01: independent adversarial tests of SP-7, the binding of a graph run
  * to the exact bytes of its fixture mapping TSV (records 35, 36; implementation claims in record
  * 37, treated as claims only).
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only.
  *
  * Independence:
  *   - every digest compared here is computed by `mySha`, this file's own `MessageDigest` plus
  *     `%02x` hex code (not `MappingContent.sha256Of`, not `IdHash.hex`, not `Te1.sha256`);
  *   - the mapping TSV files are written by this file in its own serialization of its own fixture;
  *     spark-engineer's resources are used only where record 35 names them (the fresh runs
  *     60693/60694 are bound to them);
  *   - manifest fields are read from the JSON bytes on disk with the core strict parser, and the
  *     literals `collab-graph-run-manifest-v1`, `-v0`, `TSV_FILE`, `IN_MEMORY`, `RESOLUTION_RUN`,
  *     `MAPPING_CONTENT_DIGEST_INVALID`, `HISTORICAL_V0_NO_CONTENT_DIGEST` are written out here
  *     from records 35 and 37, never taken from the implementation's constants.
  *
  * SYNTHETIC FIXTURE EVIDENCE; never real researcher evidence. The RESOLUTION mapping below is a
  * test stub with production labels over synthetic rows; it exercises gates only.
  *
  * Fixture (work: year: mentions; `?X` is UNRESOLVED):
  *   - te5/w1: 2020: A, B, C
  *   - te5/w2: 2021: C, D
  *   - te5/w3: 2021: E, F
  *   - te5/w4: 2020: A, ?X
  */
class Te1MappingContentSpec extends AnyFunSuite with LocalSparkSuite {
  import Te1._

  // ---- literals from records 35 and 37 ------------------------------------------------------------

  private val V1 = "collab-graph-run-manifest-v1"
  private val V0 = "collab-graph-run-manifest-v0"
  private val TsvFile = "TSV_FILE"
  private val InMemory = "IN_MEMORY"
  private val ResolutionRun = "RESOLUTION_RUN"
  private val DigestInvalid = "MAPPING_CONTENT_DIGEST_INVALID"
  private val HistoricalV0 = "HISTORICAL_V0_NO_CONTENT_DIGEST"
  private val Malformed = "VERIFY_MANIFEST_MALFORMED"

  /** v1 mapping block, record 35 item 2: the eight v0 fields plus the two new ones, nothing else.
    */
  private val V1MappingKeys = Set(
    "kind",
    "label",
    "policyVersion",
    "policySha256",
    "evidenceClass",
    "mappingRunId",
    "boundUpstreamRunId",
    "boundSnapshot",
    "contentOrigin",
    "contentSha256"
  )

  // ---- independent hashing ------------------------------------------------------------------------

  /** `sha256:` + lowercase hex of the JDK SHA-256 of exactly these bytes; own hex encoding. */
  private def mySha(bytes: Array[Byte]): String = {
    val d = MessageDigest.getInstance("SHA-256").digest(bytes)
    "sha256:" + d.map(b => "%02x".format(b & 0xff)).mkString
  }

  private def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  // ---- fixture ------------------------------------------------------------------------------------

  private val P = "te5/"
  private val Works: Vector[Work] = Vector(
    work(P + "w1", 2020, "A", "B", "C"),
    work(P + "w2", 2021, "C", "D"),
    work(P + "w3", 2021, "E", "F"),
    work(P + "w4", 2020, "A", "?X")
  )
  private val Rows: Vector[MappingRow] = mappingRows(Works)

  private val Windows =
    Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021))
  private val Queries = Vector(q("A", "D"), q("A", "E"))

  // Every published TSV run uses the SAME graph run ID in its own output root, so the tables of
  // two runs (graphRunId and the semantic-summary sentence included) can be compared whole.
  private val GraphRunId = runId(0x7e5c0001L)

  private def cfg(cp: JPath): CollabConfig = config(GraphRunId, cp.toString, Windows, Queries)

  /** This file's own TSV serialization: comments, the three header bindings, then one row per
    * mention: mentionId TAB workId TAB resolution TAB researcherId-or-empty.
    */
  private def lines(comments: Vector[String], rs: Vector[MappingRow]): Vector[String] =
    comments ++ Vector(
      "# mapping-run-id: " + MappingRun,
      "# bound-upstream-run-id: " + Upstream,
      "# bound-snapshot: " + Snapshot
    ) ++ rs.map(r =>
      Vector(r.mentionId, r.workId, r.resolution, r.researcherId.getOrElse("")).mkString("\t")
    )

  private val BaseComments = Vector(
    "# TE-5 SYNTHETIC fixture mapping (test-engineer), test only, never researcher evidence",
    "# Columns mentionId, workId, resolution, researcherId"
  )
  private val BaseLines = lines(BaseComments, Rows)

  // Variants with identical mapping rows and header bindings, different bytes.
  //   base:    LF line ends, final LF.
  //   comment: one extra comment line (it holds a colon, so the parser also records a harmless
  //            extra header key `te5-note`; the three required bindings are unchanged).
  //   crlf:    CRLF line ends, final CRLF.
  //   nonl:    LF line ends, no final line end.
  //   cr:      CR-only line ends (mapping level only, not built).
  //   blank:   base plus one extra empty line at the end (mapping level only, not built).
  private val Variants: Vector[(String, Array[Byte])] = Vector(
    "base" -> utf8(BaseLines.mkString("\n") + "\n"),
    "comment" -> utf8(
      (lines(
        BaseComments.head +: "# te5-note: header-comment byte variant, rows unchanged" +:
          BaseComments.tail,
        Rows
      )).mkString("\n") + "\n"
    ),
    "crlf" -> utf8(BaseLines.mkString("\r\n") + "\r\n"),
    "nonl" -> utf8(BaseLines.mkString("\n")),
    "cr" -> utf8(BaseLines.mkString("\r") + "\r"),
    "blank" -> utf8(BaseLines.mkString("\n") + "\n\n")
  )
  private val BytesOf: Map[String, Array[Byte]] = Variants.toMap
  private val Built = Vector("base", "comment", "crlf", "nonl")
  private def baseBytes: Array[Byte] = BytesOf("base")

  /** Parse-valid bytes with DIFFERENT semantics: D's mention maps to researcher Z instead. */
  private val ReplacementBytes: Array[Byte] = utf8(
    lines(
      BaseComments,
      Rows.map(r =>
        if (r.researcherId.contains(rid("D"))) r.copy(researcherId = Some(rid("Z"))) else r
      )
    ).mkString("\n") + "\n"
  )

  private lazy val tsvDir: JPath = freshDir("tsv")
  private lazy val fileOf: Map[String, JPath] = Variants.map { case (n, b) =>
    val f = tsvDir.resolve(n + ".tsv")
    Files.write(f, b)
    n -> f
  }.toMap

  // ---- publishing ---------------------------------------------------------------------------------

  private final class Published(
      val name: String,
      val result: CollabResult,
      val written: CollabOutputs.Written
  ) {
    def dir: JPath = Paths.get(written.runDir.toUri)
    lazy val manifestBytes: Array[Byte] =
      Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName))
    lazy val manifest: WireValue = parse(new String(manifestBytes, StandardCharsets.UTF_8))
    def mappingBlock: WireValue = manifest / "inputs" / "mapping"
  }

  private def publish(
      name: String,
      input: CollabInput,
      mapping: MentionMapping,
      c: JPath => CollabConfig = cfg
  ): Published = {
    val base = freshDir("run-" + name)
    val r = ok(CollabGraph.build(spark, input, mapping, c(base.resolve("cp"))))
    val w =
      ok(CollabOutputs.write(spark, r, hadoopPath(base.resolve("out")), Vector("te5" -> name)))
    new Published(name, r, w)
  }

  private lazy val tsvRuns: Map[String, Published] =
    Built
      .map(n => n -> publish(n, inputOf(spark, Works), FixtureMappingSource.fromTsv(fileOf(n))))
      .toMap

  /** Item 4: mapping built from F (base bytes), then F overwritten with ReplacementBytes, then the
    * graph is built and published.
    */
  private lazy val replaced: (JPath, Published) = {
    val f = freshDir("replaced").resolve("mapping.tsv")
    Files.write(f, baseBytes)
    val m = FixtureMappingSource.fromTsv(f)
    Files.write(f, ReplacementBytes)
    (f, publish("replaced", inputOf(spark, Works), m))
  }

  private lazy val inMemoryRun: Published =
    publish("in-memory", inputOf(spark, Works), mapping(Rows))

  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "RIGHT")

  private def conf = spark.sparkContext.hadoopConfiguration

  private def readManifest(dir: JPath): WireValue =
    parse(
      new String(
        Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)),
        StandardCharsets.UTF_8
      )
    )

  // ---- run-directory copies and manifest edits ----------------------------------------------------

  private def copyTree(src: JPath, name: String): JPath = {
    val copy = freshDir(name).resolve("run")
    val s = Files.walk(src)
    try
      s.iterator().asScala.foreach { p =>
        val target = copy.resolve(src.relativize(p).toString)
        if (Files.isDirectory(p)) Files.createDirectories(target)
        else Files.copy(p, target)
      }
    finally s.close()
    copy
  }

  private def sidecar(file: JPath): JPath =
    file.resolveSibling("." + file.getFileName.toString + ".crc")

  /** Replaces (Some) or removes (None) the field at `path`; a missing last key is appended. */
  private def edit(v: WireValue, path: List[String], to: Option[WireValue]): WireValue =
    (v, path) match {
      case (WObject(fs), k :: Nil) =>
        val kept = to match {
          case Some(x) if fs.exists(_._1 == k) => fs.map(f => if (f._1 == k) k -> x else f)
          case Some(x)                         => fs :+ (k -> x)
          case None                            => fs.filterNot(_._1 == k)
        }
        WObject(kept)
      case (WObject(fs), k :: rest) =>
        WObject(fs.map(f => if (f._1 == k) k -> edit(f._2, rest, to) else f))
      case _ => throw new IllegalStateException("cannot edit " + path)
    }

  /** Rewrites the manifest of a COPY and removes its checksum sidecar (as on S3). */
  private def rewriteManifest(dir: JPath)(f: WireValue => WireValue): Unit = {
    val m = dir.resolve(CollabOutputs.ManifestFileName)
    val edited = f(readManifest(dir))
    Files.write(m, utf8(WireJson.render(edited)))
    Files.deleteIfExists(sidecar(m))
    ()
  }

  private def toV0(m: WireValue, keepDigest: Boolean): WireValue = {
    val a = edit(m, List("schemaVersion"), Some(WString(V0)))
    val b = edit(a, List("inputs", "mapping", "contentOrigin"), None)
    if (keepDigest) b else edit(b, List("inputs", "mapping", "contentSha256"), None)
  }

  private def verified(dir: JPath): Either[CollabRefusal, Map[String, DataFrame]] =
    CollabOutputs.readVerified(spark, hadoopPath(dir))

  private def binding(dir: JPath): Either[CollabRefusal, MappingContent.Binding] =
    CollabOutputs.inspectMappingContent(spark, hadoopPath(dir))

  /** Order-independent digest of a directory tree (relative path and file bytes). */
  private def treeDigest(dir: JPath): String = {
    val s = Files.walk(dir)
    val files =
      try s.iterator().asScala.filter(Files.isRegularFile(_)).toVector
      finally s.close()
    mySha(
      utf8(
        files
          .map(p => dir.relativize(p).toString + " " + mySha(Files.readAllBytes(p)))
          .sorted
          .mkString("\n")
      )
    )
  }

  private def letterOf(id: String): String =
    Vector("A", "B", "C", "D", "E", "F", "Z").find(l => rid(l) == id).getOrElse(id)

  // ================================================================================================

  test("(1) the recorded digest equals an independent SHA-256 of the exact TSV bytes consumed") {
    // Expectation: record 35 item 2 says contentSha256 is sha256:<64 lowercase hex> over the exact
    // bytes parsed. The bytes parsed are the bytes this test wrote to the file (fromTsv reads the
    // file once). So each manifest's inputs.mapping.contentSha256 must equal mySha(variant bytes),
    // and mySha of the file on disk (re-read now, unchanged) must be the same value.
    Built.foreach { n =>
      val p = tsvRuns(n)
      val mb = p.mappingBlock
      val mine = mySha(BytesOf(n))
      assertResult(mine, n)(mySha(Files.readAllBytes(fileOf(n))))
      info(n + ": independent " + mine)
      assertResult(V1, n)((p.manifest / "schemaVersion").str)
      assertResult("COMPLETE", n)((p.manifest / "status").str)
      assertResult(V1MappingKeys, n)(mb.fields.map(_._1).toSet)
      assertResult(TsvFile, n)((mb / "contentOrigin").str)
      assertResult(mine, n)((mb / "contentSha256").str)
      // The digest is a separate field: mappingRunId keeps the TSV's header binding, and the
      // FIXTURE policySha256 stays null (record 35: distinct from both).
      assertResult(MappingRun, n)((mb / "mappingRunId").str)
      assertResult(WNull, n)(mb / "policySha256")
      assertResult("FIXTURE", n)((mb / "kind").str)
      // Programmatic consumer view of the same manifest; and the run verifies.
      assertResult(Right(MappingContent.Bound(mine)), n)(binding(p.dir))
      assert(verified(p.dir).isRight, n + " " + verified(p.dir).left.map(_.toString))
    }
  }

  test("(2) different bytes, identical rows: distinct digests and identical graph results") {
    // Expectation: the four built variants hold the same mapping rows and header bindings (by
    // construction above), and SHA-256 is collision resistant, so: 4 distinct digests; identical
    // parsed rows; identical graph tables. Graph results are hand-derived for the base run as a
    // non-vacuity anchor:
    //   edges 2020-2020: A-B, A-C, B-C (w1; w4 has one resolved mention, so no edge)
    //   edges 2021-2021: C-D (w2), E-F (w3)
    //   edges 2020-2021: all five, each weight 1
    //   components 2020-2021: {A,B,C,D} size 4, {E,F} size 2
    //   distinct coauthors 2020-2021: A 2, B 2, C 3, D 1, E 1, F 1 (weighted degree equal: weights 1)
    val digests = Built.map(n => (tsvRuns(n).mappingBlock / "contentSha256").str)
    assertResult(4)(digests.distinct.size)
    Built.foreach { n =>
      assertResult(Rows.sortBy(_.mentionId), n)(
        FixtureMappingSource.fromTsv(fileOf(n)).mappingRows.sortBy(_.mentionId)
      )
    }

    val base = tsvRuns("base").result
    def edges(w: String): Set[(String, String, Long)] =
      inWindow(base.table("coauthor-edges"), w)
        .map(r =>
          (
            letterOf(r.getAs[String]("researcherA")),
            letterOf(r.getAs[String]("researcherB")),
            lng(r, "weight")
          )
        )
        .toSet
    assertResult(Set(("A", "B", 1L), ("A", "C", 1L), ("B", "C", 1L)))(edges("2020-2020"))
    assertResult(Set(("C", "D", 1L), ("E", "F", 1L)))(edges("2021-2021"))
    assertResult(edges("2020-2020") ++ edges("2021-2021"))(edges("2020-2021"))
    val comps = inWindow(base.table("components"), "2020-2021")
      .map(r =>
        letterOf(r.getAs[String]("researcherId")) -> ((
          r.getAs[String]("componentId"),
          lng(r, "componentSize")
        ))
      )
      .toMap
    assertResult(Set("A", "B", "C", "D", "E", "F"))(comps.keySet)
    Vector("A", "B", "C", "D").foreach(l => assertResult(4L, l)(comps(l)._2))
    Vector("E", "F").foreach(l => assertResult(2L, l)(comps(l)._2))
    assertResult(1)(Vector("A", "B", "C", "D").map(comps(_)._1).distinct.size)
    assertResult(comps("E")._1)(comps("F")._1)
    assert(comps("A")._1 != comps("E")._1)
    val metrics = inWindow(base.table("researcher-metrics"), "2020-2021")
      .map(r =>
        letterOf(r.getAs[String]("researcherId")) -> ((
          lng(r, "distinctCoauthors"),
          lng(r, "weightedDegree")
        ))
      )
      .toMap
    assertResult(
      Map(
        "A" -> ((2L, 2L)),
        "B" -> ((2L, 2L)),
        "C" -> ((3L, 3L)),
        "D" -> ((1L, 1L)),
        "E" -> ((1L, 1L)),
        "F" -> ((1L, 1L))
      )
    )(metrics)

    // Every other variant: same table set, every computed table identical to base (whole rows, the
    // shared graphRunId included), and the PUBLISHED (readVerified) edges, researcher metrics and
    // components identical to base's computed rows.
    Built.tail.foreach { n =>
      val r = tsvRuns(n).result
      assertResult(base.tables.map(_.name), n)(r.tables.map(_.name))
      base.tables.foreach { t =>
        assertResult((0L, 0L), n + " " + t.name)(sameMultiset(t.frame, r.table(t.name)))
      }
      val back = ok(verified(tsvRuns(n).dir))
      Vector("coauthor-edges", "researcher-metrics", "components").foreach { t =>
        assertResult((0L, 0L), n + " published " + t)(sameMultiset(base.table(t), back(t)))
      }
      // Manifest: the mapping block differs only in contentSha256; counts, invariants and
      // per-table row counts are identical.
      val (mb0, mb1) = (tsvRuns("base").mappingBlock, tsvRuns(n).mappingBlock)
      assertResult(mb0.fields.filterNot(_._1 == "contentSha256"), n)(
        mb1.fields.filterNot(_._1 == "contentSha256")
      )
      assert((mb0 / "contentSha256") != (mb1 / "contentSha256"), n)
      Vector("counts", "invariants").foreach { k =>
        assertResult(tsvRuns("base").manifest / k, n + " " + k)(tsvRuns(n).manifest / k)
      }
      def rowCounts(p: Published) =
        (p.manifest / "outputs").items.map(o => (o / "table").str -> (o / "rows").long).toMap
      assertResult(rowCounts(tsvRuns("base")), n)(rowCounts(tsvRuns(n)))
    }
  }

  test("(2b) mapping level: six byte variants give six distinct digests, each the raw-byte hash") {
    // Expectation: no build needed; fromTsv's digest is mySha(raw bytes) and rows are identical.
    // CR-only and an extra final blank line are both parse-valid under the documented decoding.
    val parsed = Variants.map { case (n, _) => n -> FixtureMappingSource.fromTsv(fileOf(n)) }
    parsed.foreach { case (n, m) =>
      assertResult(Some(mySha(BytesOf(n))), n)(m.contentSha256)
      assertResult(TsvFile, n)(m.contentOrigin)
      assertResult(TsvFile, n)(m.provenance.contentOrigin)
      assertResult(None, n)(m.provenance.policySha256)
      assertResult(Rows.sortBy(_.mentionId), n)(m.mappingRows.sortBy(_.mentionId))
      assertResult((MappingRun, Upstream, Snapshot), n)(
        (m.mappingRunId, m.boundUpstreamRunId, m.boundSnapshot)
      )
    }
    assertResult(Variants.size)(parsed.flatMap(_._2.contentSha256).distinct.size)
  }

  test("(3) the digest covers original bytes, never a row-normalized or line-normalized form") {
    // Five normalizations of the parsed content. All variants share the same rows, so every
    // row-only normalization is ONE value for all of them; if the implementation hashed it, the
    // recorded digests could not be distinct (test 2), and here no recorded digest may equal it.
    //   n1: data rows joined by LF, final LF          n2: the same, no final LF
    //   n4: data rows sorted, joined by LF            n5: MappingRow.toString joined by LF
    //   n3: ALL lines (comments included) with line ends normalized to LF, final LF.
    // n3 equals the base bytes by construction (asserted: the normalizer is sound), so n3 may equal
    // the base digest and must equal NONE of the variants that differ from base only in line ends
    // (crlf, nonl, cr, blank).
    val dataLines = Rows.map(r =>
      Vector(r.mentionId, r.workId, r.resolution, r.researcherId.getOrElse("")).mkString("\t")
    )
    val n1 = mySha(utf8(dataLines.mkString("\n") + "\n"))
    val n2 = mySha(utf8(dataLines.mkString("\n")))
    val n4 = mySha(utf8(dataLines.sorted.mkString("\n")))
    val n5 = mySha(utf8(Rows.map(_.toString).mkString("\n")))
    def lineNormalized(b: Array[Byte]): Array[Byte] =
      utf8(
        new String(b, StandardCharsets.UTF_8)
          .split("\r\n|\r|\n", -1)
          .toVector
          .reverse
          .dropWhile(_.isEmpty)
          .reverse
          .mkString("\n") + "\n"
      )
    assert(java.util.Arrays.equals(lineNormalized(baseBytes), baseBytes))

    val recorded: Map[String, String] =
      Built.map(n => n -> (tsvRuns(n).mappingBlock / "contentSha256").str).toMap ++
        Vector("cr", "blank").map(n =>
          n -> FixtureMappingSource.fromTsv(fileOf(n)).contentSha256.get
        )
    recorded.foreach { case (n, d) =>
      Vector("n1" -> n1, "n2" -> n2, "n4" -> n4, "n5" -> n5).foreach { case (k, h) =>
        assert(d != h, n + " recorded digest equals row-normalized " + k)
      }
      val n3 = mySha(lineNormalized(BytesOf(n)))
      if (n == "base") assertResult(n3)(d)
      else if (n != "comment")
        assert(d != n3, n + " recorded digest equals its line-normalized hash")
      assertResult(mySha(BytesOf(n)), n)(d)
    }
  }

  test("(4) the backing file replaced after ingestion: manifest keeps the original bytes' hash") {
    // Expectation: the mapping was built from F holding base bytes; F was then overwritten with
    // ReplacementBytes (parse-valid, D -> Z) before the graph was built and published. The run
    // consumed the base bytes, so the manifest digest is mySha(base), the graph is base's (D, not
    // Z), and the consumer helper must say: replaced F -> MISMATCH(bound base, actual replacement);
    // a copy of the original bytes -> MATCH(base); a missing path -> FILE_MISSING. Three distinct.
    val (f, p) = replaced
    val orig = mySha(baseBytes)
    val repl = mySha(ReplacementBytes)
    info("original " + orig + ", replacement " + repl)
    assert(orig != repl)
    assertResult(repl)(mySha(Files.readAllBytes(f)))
    assertResult(orig)((p.mappingBlock / "contentSha256").str)
    assertResult(Some(orig))(p.result.mapping.contentSha256)
    assertResult((0L, 0L))(
      sameMultiset(tsvRuns("base").result.table("coauthor-edges"), p.result.table("coauthor-edges"))
    )
    assert(
      rows(p.result.table("coauthor-edges")).forall(r =>
        r.getAs[String]("researcherA") != rid("Z") && r.getAs[String]("researcherB") != rid("Z")
      )
    )

    // The binding as a consumer obtains it, from the published manifest.
    val b = ok(binding(p.dir))
    assertResult(MappingContent.Bound(orig))(b)
    val copyOfOriginal = freshDir("orig-copy").resolve("mapping.tsv")
    Files.write(copyOfOriginal, baseBytes)
    val missing = freshDir("missing").resolve("no-such-mapping.tsv")
    assert(!Files.exists(missing))

    val onReplaced = MappingContent.verifyFile(b, hadoopPath(f), conf)
    val onCopy = MappingContent.verifyFile(b, hadoopPath(copyOfOriginal), conf)
    val onMissing = MappingContent.verifyFile(b, hadoopPath(missing), conf)
    info(onReplaced.render + " | " + onCopy.render + " | " + onMissing.render)
    assertResult(MappingContent.Mismatch(orig, repl))(onReplaced)
    assertResult(MappingContent.Match(orig))(onCopy)
    assert(onMissing.isInstanceOf[MappingContent.FileMissing], onMissing.render)
    assertResult(Set("MISMATCH", "MATCH", "FILE_MISSING"))(
      Set(onReplaced.status, onCopy.status, onMissing.status)
    )
  }

  test(
    "(4b) one read: a file swapped inside the read is never seen; rows and digest match the snapshot"
  ) {
    // Expectation: record 35 item 3, the file is read exactly once. The read seam returns the
    // base bytes and swaps the file to ReplacementBytes in the same call. A second read would
    // see Z or the replacement hash.
    val f = freshDir("one-read").resolve("mapping.tsv")
    Files.write(f, baseBytes)
    var calls = 0
    val m = FixtureMappingSource.fromTsv(
      f,
      (g: JPath) => {
        calls += 1
        val b = Files.readAllBytes(g)
        Files.write(g, ReplacementBytes)
        b
      }
    )
    assertResult(1)(calls)
    assertResult(Some(mySha(baseBytes)))(m.contentSha256)
    assertResult(Rows.sortBy(_.mentionId))(m.mappingRows.sortBy(_.mentionId))
    assertResult(mySha(ReplacementBytes))(mySha(Files.readAllBytes(f)))
  }

  // Malformed TSV_FILE digests, derived from the record 35 form sha256:<64 lowercase hex>.
  private lazy val BadDigests: Vector[(String, Option[String])] = {
    val good = mySha(baseBytes)
    val hex = good.stripPrefix("sha256:")
    Vector(
      "none" -> None,
      "empty" -> Some(""),
      "upper hex" -> Some("sha256:" + hex.toUpperCase),
      "upper prefix" -> Some("SHA256:" + hex),
      "no prefix" -> Some(hex),
      "63 hex" -> Some("sha256:" + hex.dropRight(1)),
      "65 hex" -> Some("sha256:" + hex + "0"),
      "trailing LF" -> Some(good + "\n"),
      "leading space" -> Some(" " + good),
      "sha-256 prefix" -> Some("sha-256:" + hex),
      "non-hex" -> Some("sha256:g" + hex.tail),
      "sha512 length" -> Some("sha512:" + hex + hex),
      "double prefix" -> Some("sha256:" + good)
    )
  }

  test("(5a) a TSV_FILE fixture without a well-formed digest is refused by the build") {
    // Expectation: record 35 item 5, MAPPING_CONTENT_DIGEST_INVALID before anything runs.
    // Positive control: the same construction with mySha(base) builds.
    BadDigests.foreach { case (k, d) =>
      val m = FixtureMappingSource(
        Rows,
        MappingRun,
        Upstream,
        Snapshot,
        contentOrigin = TsvFile,
        contentSha256 = d
      )
      assertResult(DigestInvalid, k)(
        code(
          CollabGraph.build(spark, inputOf(spark, Works), m, cfg(freshDir("refuse").resolve("cp")))
        )
      )
      assert(MappingContent.problem(m.provenance).isDefined, k)
    }
    val good = FixtureMappingSource(
      Rows,
      MappingRun,
      Upstream,
      Snapshot,
      contentOrigin = TsvFile,
      contentSha256 = Some(mySha(baseBytes))
    )
    assertResult(None)(MappingContent.problem(good.provenance))
    // An unknown origin spelling is refused too.
    assertResult(DigestInvalid)(
      code(
        CollabGraph.build(
          spark,
          inputOf(spark, Works),
          good.copy(contentOrigin = "tsv_file"),
          cfg(freshDir("refuse").resolve("cp"))
        )
      )
    )
  }

  test(
    "(5b) the writer refuses a forged TSV_FILE result without a valid digest; nothing is written"
  ) {
    // Expectation: CollabOutputs.write checks the rule before creating any path, so the output
    // root must not exist afterwards. The forged result is base's built result with only the
    // mapping provenance changed (public constructor). Positive control: the same forging with
    // mySha(base) writes a COMPLETE run, so the refusals are caused by the digest alone.
    val base = tsvRuns("base").result
    def forged(d: Option[String]): CollabResult =
      new CollabResult(
        base.config,
        base.input,
        base.mapping.copy(contentOrigin = TsvFile, contentSha256 = d),
        base.evidenceClass,
        base.tables,
        base.counts,
        base.invariants,
        base.algorithms,
        base.shuffleEvidence,
        base.inputPartitions,
        Vector.empty
      )
    BadDigests.foreach { case (k, d) =>
      val out = freshDir("forged-refused").resolve("out")
      assertResult(DigestInvalid, k)(
        code(CollabOutputs.write(spark, forged(d), hadoopPath(out), Vector("te5" -> k)))
      )
      assert(!Files.exists(out), k + ": the writer created " + out)
    }
    val out = freshDir("forged-ok").resolve("out")
    val w = ok(
      CollabOutputs.write(
        spark,
        forged(Some(mySha(baseBytes))),
        hadoopPath(out),
        Vector("te5" -> "ok")
      )
    )
    assertResult("COMPLETE")(w.status)
    assertResult(mySha(baseBytes))(
      (readManifest(Paths.get(w.runDir.toUri)) / "inputs" / "mapping" / "contentSha256").str
    )
  }

  test("(6a) IN_MEMORY fixture: null digest, NOT_APPLICABLE, null policySha256, same graph") {
    // Expectation: record 35 item 5, IN_MEMORY publishes a null content digest. The rows equal
    // the TSV rows and the graph run ID is shared, so the graph tables equal the TSV base run's.
    val p = inMemoryRun
    val mb = p.mappingBlock
    assertResult(V1)((p.manifest / "schemaVersion").str)
    assertResult(V1MappingKeys)(mb.fields.map(_._1).toSet)
    assertResult(InMemory)((mb / "contentOrigin").str)
    assertResult(WNull)(mb / "contentSha256")
    assertResult(WNull)(mb / "policySha256")
    assertResult(Right(MappingContent.NotApplicable(InMemory)))(binding(p.dir))
    assert(verified(p.dir).isRight)
    val bin = ok(binding(p.dir))
    assertResult("NOT_BOUND")(
      MappingContent.verifyFile(bin, hadoopPath(fileOf("base")), conf).status
    )
    tsvRuns("base").result.tables.foreach { t =>
      assertResult((0L, 0L), t.name)(sameMultiset(t.frame, p.result.table(t.name)))
    }
    // An IN_MEMORY fixture that claims a digest is refused.
    assertResult(DigestInvalid)(
      code(
        CollabGraph.build(
          spark,
          inputOf(spark, Works),
          mapping(Rows).copy(contentSha256 = Some(mySha(baseBytes))),
          cfg(freshDir("refuse").resolve("cp"))
        )
      )
    )
  }

  test(
    "(6b) FIXTURE policySha256 stays null in every published case and label rules are unchanged"
  ) {
    (Built.map(tsvRuns) :+ replaced._2 :+ inMemoryRun).foreach { p =>
      assertResult(WNull, p.name)(p.mappingBlock / "policySha256")
      assertResult("FIXTURE", p.name)((p.mappingBlock / "kind").str)
      assertResult("spark-fixture-mapping-v0", p.name)((p.mappingBlock / "label").str)
    }
    // A FIXTURE that carries a policy digest is still refused by the label rule, which runs
    // before the content rule (code MAPPING_LABEL_INVALID, not the new code), even with a
    // well-formed TSV_FILE digest.
    val prov = MappingProvenance(
      kind = "FIXTURE",
      label = "spark-fixture-mapping-v0",
      policyVersion = "spark-fixture-mapping-v0",
      policySha256 = Some(mySha(baseBytes)),
      evidenceClass = "SYNTHETIC",
      mappingRunId = MappingRun,
      boundUpstreamRunId = Upstream,
      boundSnapshot = Snapshot,
      contentOrigin = TsvFile,
      contentSha256 = Some(mySha(baseBytes))
    )
    assertResult("MAPPING_LABEL_INVALID")(
      code(
        CollabGraph.build(
          spark,
          inputOf(spark, Works),
          Te1ClaimingMapping(Rows, prov),
          cfg(freshDir("refuse").resolve("cp"))
        )
      )
    )
  }

  private def resolutionProv(origin: String, d: Option[String]): MappingProvenance =
    MappingProvenance(
      kind = "RESOLUTION",
      label = "researcher-resolution-v1",
      policyVersion = "researcher-resolution-v1",
      policySha256 = Some(MentionMapping.ProductionPolicySha256),
      evidenceClass = "REAL_SAMPLE",
      mappingRunId = MappingRun,
      boundUpstreamRunId = Upstream,
      boundSnapshot = Snapshot,
      contentOrigin = origin,
      contentSha256 = d
    )

  private def realInput: CollabInput = {
    val in = inputOf(spark, Works)
    in.copy(provenance =
      in.provenance.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
    )
  }

  private def authorized(cp: JPath): CollabConfig =
    cfg(cp).copy(authorizeFixtureRuleOnRealInput = true)

  test(
    "(6c) RESOLUTION: existing gate and authorization unchanged, never TSV_FILE, NOT_APPLICABLE"
  ) {
    // Existing behaviour (records 22, 23): without the explicit authorization a RESOLUTION mapping
    // over REAL-labelled input is refused FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED; the defaulted
    // origin is IN_MEMORY, so 8-argument constructions keep this behaviour.
    val legacy = Te1ClaimingMapping(Rows, resolutionProv(InMemory, None))
    assertResult("FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED")(
      code(CollabGraph.build(spark, realInput, legacy, cfg(freshDir("res").resolve("cp"))))
    )
    assertResult(
      "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"
    )(
      code(
        CollabGraph.build(
          spark,
          realInput,
          Te1ClaimingMapping(Rows, resolutionProv(ResolutionRun, None)),
          cfg(freshDir("res").resolve("cp"))
        )
      )
    )
    // Never TSV_FILE: even authorized, with a well-formed digest, a RESOLUTION mapping that claims
    // TSV_FILE is refused with the new code; RESOLUTION_RUN with a digest likewise.
    Vector(
      "tsv" -> resolutionProv(TsvFile, Some(mySha(baseBytes))),
      "resolution-run with digest" -> resolutionProv(ResolutionRun, Some(mySha(baseBytes)))
    ).foreach { case (k, prov) =>
      assertResult(DigestInvalid, k)(
        code(
          CollabGraph.build(
            spark,
            realInput,
            Te1ClaimingMapping(Rows, prov),
            authorized(freshDir("res").resolve("cp"))
          )
        )
      )
    }
    // A FIXTURE mapping may not claim RESOLUTION_RUN.
    assertResult(DigestInvalid)(
      code(
        CollabGraph.build(
          spark,
          inputOf(spark, Works),
          mapping(Rows).copy(contentOrigin = ResolutionRun),
          cfg(freshDir("res").resolve("cp"))
        )
      )
    )
    // Authorized RESOLUTION_RUN: published with a null digest and the production policy SHA-256,
    // binding NOT_APPLICABLE(RESOLUTION_RUN).
    val p = publish(
      "resolution",
      realInput,
      Te1ClaimingMapping(Rows, resolutionProv(ResolutionRun, None)),
      authorized
    )
    val mb = p.mappingBlock
    assertResult(ResolutionRun)((mb / "contentOrigin").str)
    assertResult(WNull)(mb / "contentSha256")
    assertResult(MentionMapping.ProductionPolicySha256)((mb / "policySha256").str)
    assert((mb / "policySha256").str != (mb / "mappingRunId").str)
    assertResult(Right(MappingContent.NotApplicable(ResolutionRun)))(binding(p.dir))
    assert(verified(p.dir).isRight)
    // The production resolver now opens ResolutionMappingSource (gate G1, SP-G1-1; updated by
    // TE-G1-1). The old `snapshot` key is not one of its arguments: given only that key, it refuses
    // MAPPING_SOURCE_UNAVAILABLE naming the missing --resolution-snapshot and opens nothing. With
    // the three G1 arguments over a run directory that does not exist, the reader's own refusal
    // surfaces typed as MAPPING_SOURCE_REFUSED with the reader code first in the detail.
    val noSuchRun = freshDir("res").resolve("no-such-run").toString
    val oldKey = CollabGraphJob.ProductionResolver.resolve(
      spark,
      Map(
        "mapping-kind" -> "resolution",
        "resolution-run" -> noSuchRun,
        "resolution-run-id" -> MappingRun,
        "snapshot" -> Snapshot
      ),
      inputOf(spark, Works)
    )
    assertResult("MAPPING_SOURCE_UNAVAILABLE")(code(oldKey))
    assert(oldKey.left.get.detail.contains("Missing arguments: --resolution-snapshot."), oldKey)
    val absentRun = CollabGraphJob.ProductionResolver.resolve(
      spark,
      Map(
        "mapping-kind" -> "resolution",
        "resolution-run" -> noSuchRun,
        "resolution-run-id" -> MappingRun,
        "resolution-snapshot" -> Snapshot
      ),
      inputOf(spark, Works)
    )
    assertResult("MAPPING_SOURCE_REFUSED")(code(absentRun))
    assert(absentRun.left.get.detail.startsWith("RUN_DIRECTORY_NOT_OPENED: "), absentRun)
  }

  // ---- (7) v0 versus v1 ---------------------------------------------------------------------------

  private lazy val localRun: JPath = CollabTestSupport.sparkTarget.resolve("phase06-local-run")
  private def onDisk(kind: String, n: Int): JPath =
    localRun.resolve(kind).resolve("run=run-" + "%032d".format(n))
  private lazy val sourceResources: JPath =
    CollabTestSupport.sparkTarget.getParent.resolve("src/test/resources/collab")

  test(
    "(7a) on disk, read-only: historical v0 60690/60691 ACCEPTED and UNAVAILABLE; fresh v1 bound"
  ) {
    val dirs = Vector(
      "v0-60690" -> onDisk("synthetic", 60690),
      "v0-60691" -> onDisk("s2", 60691),
      "v1-60692" -> onDisk("synthetic", 60692),
      "v1-60693" -> onDisk("s2", 60693),
      "v1-60694" -> onDisk("s2", 60694)
    )
    assume(
      dirs.forall(d => Files.isRegularFile(d._2.resolve(CollabOutputs.ManifestFileName))),
      "local runs absent"
    )
    val orig = sourceResources.resolve("s2-fixture-mapping.tsv")
    val variant = sourceResources.resolve("s2-fixture-mapping-bytevariant.tsv")
    assume(Files.isRegularFile(orig) && Files.isRegularFile(variant), "S2 mapping resources absent")
    val before = dirs.map { case (k, d) => k -> treeDigest(d) }

    val shaOrig = mySha(Files.readAllBytes(orig))
    val shaVariant = mySha(Files.readAllBytes(variant))
    info("independent s2-fixture-mapping.tsv " + shaOrig)
    info("independent s2-fixture-mapping-bytevariant.tsv " + shaVariant)
    assert(shaOrig != shaVariant)
    assertResult(
      FixtureMappingSource.fromTsvBytes(Files.readAllBytes(orig)).mappingRows
    )(FixtureMappingSource.fromTsvBytes(Files.readAllBytes(variant)).mappingRows)

    // Historical v0: accepted, unavailable for byte verification, nothing invented.
    Vector("v0-60690" -> 19, "v0-60691" -> 18).foreach { case (k, tables) =>
      val d = dirs.toMap.apply(k)
      val m = readManifest(d)
      assertResult(V0, k)((m / "schemaVersion").str)
      assert(!(m / "inputs" / "mapping").has("contentSha256"), k)
      assertResult(tables, k)(ok(verified(d)).size)
      assertResult(Right(MappingContent.UnavailableForByteVerification(HistoricalV0)), k)(
        binding(d)
      )
      assertResult("NOT_BOUND", k)(
        MappingContent.verifyFile(ok(binding(d)), hadoopPath(orig), conf).status
      )
    }
    // Fresh v1.
    val d92 = dirs.toMap.apply("v1-60692")
    assertResult(V1)((readManifest(d92) / "schemaVersion").str)
    assertResult(19)(ok(verified(d92)).size)
    assertResult(Right(MappingContent.NotApplicable(InMemory)))(binding(d92))
    Vector("v1-60693" -> ((shaOrig, orig, variant)), "v1-60694" -> ((shaVariant, variant, orig)))
      .foreach { case (k, (sha, own, other)) =>
        val d = dirs.toMap.apply(k)
        val mb = readManifest(d) / "inputs" / "mapping"
        assertResult(V1, k)((readManifest(d) / "schemaVersion").str)
        assertResult(TsvFile, k)((mb / "contentOrigin").str)
        assertResult(sha, k)((mb / "contentSha256").str)
        assertResult(WNull, k)(mb / "policySha256")
        assertResult(18, k)(ok(verified(d)).size)
        assertResult(Right(MappingContent.Bound(sha)), k)(binding(d))
        assertResult(MappingContent.Match(sha), k)(
          MappingContent.verifyFile(ok(binding(d)), hadoopPath(own), conf)
        )
        assertResult("MISMATCH", k)(
          MappingContent.verifyFile(ok(binding(d)), hadoopPath(other), conf).status
        )
      }
    // Read-only: every run directory is byte-identical afterwards.
    assertResult(before)(dirs.map { case (k, d) => k -> treeDigest(d) })
  }

  test("(7b) on disk, copied: a tampered copy of historical v0 60690 is still refused") {
    val src = onDisk("synthetic", 60690)
    assume(Files.isRegularFile(src.resolve(CollabOutputs.ManifestFileName)), "run 60690 absent")
    val before = treeDigest(src)
    // Control: the untouched copy verifies, so each refusal below is caused by its tampering.
    val control = copyTree(src, "v0-control")
    assert(verified(control).isRight, verified(control).left.map(_.toString))

    val status = copyTree(src, "v0-status")
    rewriteManifest(status)(m => edit(m, List("status"), Some(WString("INVARIANT_FAILED"))))
    assertResult("VERIFY_STATUS_NOT_COMPLETE")(code(verified(status)))

    val noRunId = copyTree(src, "v0-norunid")
    rewriteManifest(noRunId)(m => edit(m, List("graphRunId"), None))
    assertResult(Malformed)(code(verified(noRunId)))

    val flip = copyTree(src, "v0-flip")
    val listed = ((readManifest(flip) / "outputs").items
      .flatMap(o => (o / "files").items.map(f => (f / "path").str)))
      .find(_.startsWith("coauthor-edges/"))
      .get
    val target = flip.resolve(listed)
    val b = Files.readAllBytes(target)
    b(b.length / 2) = (b(b.length / 2) ^ 0x01).toByte
    Files.write(target, b)
    Files.deleteIfExists(sidecar(target))
    assertResult("VERIFY_DIGEST_MISMATCH")(code(verified(flip)))

    assertResult(before)(treeDigest(src))
  }

  test(
    "(7c) self-contained: a v0 relabelling of a fresh run reads under v0 rules; invalid v0 refused"
  ) {
    // A copy of this suite's base TSV run, relabelled v0 with the two new fields removed: the v0
    // rules accept it and the binding is UNAVAILABLE(HISTORICAL_V0_NO_CONTENT_DIGEST).
    val src = tsvRuns("base").dir
    val v0 = copyTree(src, "self-v0")
    rewriteManifest(v0)(toV0(_, keepDigest = false))
    assertResult(V0)((readManifest(v0) / "schemaVersion").str)
    assert(verified(v0).isRight, verified(v0).left.map(_.toString))
    assertResult(Right(MappingContent.UnavailableForByteVerification(HistoricalV0)))(binding(v0))
    assertResult("NOT_BOUND")(
      MappingContent.verifyFile(ok(binding(v0)), hadoopPath(fileOf("base")), conf).status
    )

    // A v0 manifest carrying a digest field is still v0: no digest is taken from it (v0 never had
    // byte-binding semantics), so it is UNAVAILABLE, not BOUND.
    val v0d = copyTree(src, "self-v0-digest")
    rewriteManifest(v0d)(toV0(_, keepDigest = true))
    assertResult(Right(MappingContent.UnavailableForByteVerification(HistoricalV0)))(binding(v0d))

    // Invalid v0 stays invalid.
    val bad = copyTree(src, "self-v0-status")
    rewriteManifest(bad)(m =>
      edit(toV0(m, keepDigest = false), List("status"), Some(WString("INVARIANT_FAILED")))
    )
    assertResult("VERIFY_STATUS_NOT_COMPLETE")(code(verified(bad)))
    val noId = copyTree(src, "self-v0-noid")
    rewriteManifest(noId)(m => edit(toV0(m, keepDigest = false), List("graphRunId"), None))
    assertResult(Malformed)(code(verified(noId)))
  }

  test(
    "(7d) v1 manifests whose mapping binding is missing or malformed are refused by readVerified"
  ) {
    // Record 35 item 6: a v1 TSV_FILE manifest without a digest "must not happen"; record 37
    // states readVerified refuses it as VERIFY_MANIFEST_MALFORMED. Each case edits one field of a
    // copy of the base TSV run.
    val src = tsvRuns("base").dir
    val good = mySha(baseBytes)
    val cases: Vector[(String, WireValue => WireValue)] = Vector(
      "digest removed" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentSha256"), None)
      ),
      "digest null" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentSha256"), Some(WNull))
      ),
      "digest upper" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentSha256"), Some(WString(good.toUpperCase)))
      ),
      "digest number" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentSha256"), Some(WNumber("1")))
      ),
      "origin removed" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentOrigin"), None)
      ),
      "origin IN_MEMORY with digest" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentOrigin"), Some(WString(InMemory)))
      ),
      "origin unknown" -> ((m: WireValue) =>
        edit(m, List("inputs", "mapping", "contentOrigin"), Some(WString("TSV")))
      )
    )
    cases.foreach { case (k, f) =>
      val c = copyTree(src, "v1-bad")
      rewriteManifest(c)(f)
      assertResult(Malformed, k)(code(verified(c)))
      // The inspection API never reports BOUND for these.
      assert(
        !binding(c).fold(_ => false, _.isInstanceOf[MappingContent.Bound]),
        k + " " + binding(c)
      )
    }

    // Boundary (record 35 item 6, record 37): a well-formed digest of OTHER bytes is not detected
    // by readVerified, which checks the run's own outputs only; the consumer re-hash detects it.
    val wrong = copyTree(src, "v1-wrong-digest")
    rewriteManifest(wrong)(m =>
      edit(m, List("inputs", "mapping", "contentSha256"), Some(WString(mySha(ReplacementBytes))))
    )
    assert(verified(wrong).isRight)
    val b = ok(binding(wrong))
    assertResult(MappingContent.Bound(mySha(ReplacementBytes)))(b)
    assertResult(MappingContent.Mismatch(mySha(ReplacementBytes), good))(
      MappingContent.verifyFile(b, hadoopPath(fileOf("base")), conf)
    )
  }
}
