package scholarchain.spark.collab

import java.io.{BufferedReader, ByteArrayInputStream, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}
import java.security.MessageDigest

import scala.collection.mutable.ArrayBuffer

import org.apache.spark.sql.{DataFrame, Dataset, SparkSession}
import org.apache.spark.sql.functions.{col, max, regexp_replace, when}
import org.apache.spark.sql.types.StringType
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.spark.GraphExportReaderSpec
import scholarchain.spark.collab.CollabTestSupport._

/** SP-7 (record 35): the run manifest revision `collab-graph-run-manifest-v1` binds the exact bytes
  * of a TSV-backed fixture mapping (`inputs.mapping.contentOrigin`,
  * `inputs.mapping.contentSha256`).
  *
  * Covered: the one-snapshot parse; parser equivalence with the pre-SP-7 streaming parser;
  * parse-equivalent TSVs with different bytes (a header comment, the trailing newline, LF versus
  * CRLF) giving different digests and identical rows and graph tables; a replaced backing file
  * (MISMATCH, distinct from FILE_MISSING and NOT_BOUND); the v1 publishing refusal; IN_MEMORY and
  * RESOLUTION_RUN origins; FIXTURE policySha256 null; v0 manifests read under their original rules,
  * reported UNAVAILABLE_FOR_BYTE_VERIFICATION, and invalid v0 manifests still refused.
  *
  * Every value here is SYNTHETIC or SYNTHETIC_DERIVED fixture evidence.
  */
class MappingContentSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("content")

  private val original = resourcePath("collab/s2-fixture-mapping.tsv")
  private val byteVariant = resourcePath("collab/s2-fixture-mapping-bytevariant.tsv")
  private lazy val originalBytes = Files.readAllBytes(original)

  /** Independent of `MappingContent.sha256Of`: the JDK digest, hex by hand. */
  private def independentSha(bytes: Array[Byte]): String =
    "sha256:" + MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => "%02x".format(b & 0xff))
      .mkString

  private def text(b: Array[Byte]) = new String(b, StandardCharsets.UTF_8)
  private def bytes(s: String) = s.getBytes(StandardCharsets.UTF_8)

  /** Parse-equivalent byte variants of the original TSV (which ends with one LF). */
  private lazy val variants: Vector[(String, Array[Byte])] = {
    val t = text(originalBytes)
    require(t.endsWith("\n") && !t.contains("\r"))
    Vector(
      "original" -> originalBytes,
      "resource byte variant (header comment)" -> Files.readAllBytes(byteVariant),
      "no trailing newline" -> bytes(t.stripSuffix("\n")),
      "extra trailing newline" -> bytes(t + "\n"),
      "CRLF line endings" -> bytes(t.replace("\n", "\r\n")),
      "CRLF, no trailing newline" -> bytes(t.replace("\n", "\r\n").stripSuffix("\r\n"))
    )
  }

  private def writeTemp(name: String, b: Array[Byte]): JPath = {
    val f = dir.resolve(name)
    Files.write(f, b)
    f
  }

  private def conf = spark.sparkContext.hadoopConfiguration

  // ---- byte snapshot -------------------------------------------------------------------------

  test(
    "byte snapshot: one read, hashed and parsed; a file replaced after the read changes nothing"
  ) {
    val file = writeTemp("snapshot.tsv", originalBytes)
    val replacement = bytes(
      text(originalBytes).split("\n", -1).filterNot(_.contains("ChenHW17")).mkString("\n")
    )
    var reads = 0
    val m = FixtureMappingSource.fromTsv(
      file,
      (f: JPath) => {
        reads += 1
        val b = Files.readAllBytes(f)
        Files.write(f, replacement) // replaced right after the snapshot is taken
        b
      }
    )
    assertResult(1)(reads)
    assertResult(MappingContent.OriginTsvFile)(m.provenance.contentOrigin)
    assertResult(Some(independentSha(originalBytes)))(m.provenance.contentSha256)
    assertResult(FixtureMappingSource.fromTsvBytes(originalBytes).mappingRows)(m.mappingRows)
    assert(m.mappingRows.exists(_.workId.contains("ChenHW17")))
    // The already-built mapping keeps its digest; the consumer helper sees the replacement.
    val bound = MappingContent.Bound(m.provenance.contentSha256.get)
    val check = MappingContent.verifyFile(bound, hadoopPath(file), conf)
    assertResult(MappingContent.Mismatch(bound.contentSha256, independentSha(replacement)))(check)
    assertResult("MISMATCH")(check.status)
    Files.write(file, originalBytes)
    assertResult(MappingContent.Match(bound.contentSha256))(
      MappingContent.verifyFile(bound, hadoopPath(file), conf)
    )
    Files.delete(file)
    val missing = MappingContent.verifyFile(bound, hadoopPath(file), conf)
    assertResult("FILE_MISSING")(missing.status)
    val notBound = MappingContent.verifyFile(
      MappingContent.UnavailableForByteVerification(MappingContent.ReasonHistoricalV0),
      hadoopPath(original),
      conf
    )
    assertResult("NOT_BOUND")(notBound.status)
    assertResult(4)(Set(check.status, "MATCH", missing.status, notBound.status).size)
  }

  /** The pre-SP-7 parser, verbatim except for its input: a stream over the bytes. */
  private def legacyParse(b: Array[Byte]): (Vector[MappingRow], Map[String, String]) = {
    val reader = new BufferedReader(
      new InputStreamReader(new ByteArrayInputStream(b), StandardCharsets.UTF_8)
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
    (out.toVector, header.toMap)
  }

  private def outcome(f: => FixtureMappingSource): Either[String, FixtureMappingSource] =
    try Right(f)
    catch { case e: Exception => Left(e.getClass.getName + ": " + e.getMessage) }

  test("decoding: the snapshot parser equals the pre-SP-7 streaming parser, refusals included") {
    val t = text(originalBytes)
    val malformed = originalBytes.clone()
    // An invalid UTF-8 byte inside the first comment line: both decoders yield U+FFFD.
    malformed(2) = 0xff.toByte
    val inField = bytes(t.replace("scr1:00000000000000000000000000005201", "scr1:X")) ++
      Array[Byte](0xc3.toByte, 0x28.toByte, '\n'.toByte)
    val inputs = variants ++ Vector(
      "CR only" -> bytes(t.replace("\n", "\r")),
      "malformed UTF-8 in a comment" -> malformed,
      "malformed UTF-8 trailing line (refused by both)" -> inField,
      "byte-order mark (refused by both)" -> (Array(0xef, 0xbb, 0xbf)
        .map(_.toByte) ++ originalBytes),
      "three fields (refused by both)" -> bytes(t + "a\tb\tc\n"),
      "no header binding (refused by both)" -> bytes(t.replace("# bound-snapshot:", "# x"))
    )
    inputs.foreach { case (name, b) =>
      val legacy = outcome {
        val (rows, h) = legacyParse(b)
        FixtureMappingSource(
          rows,
          h("mapping-run-id"),
          h("bound-upstream-run-id"),
          h("bound-snapshot")
        )
      }
      val now = outcome(FixtureMappingSource.fromTsvBytes(b))
      assertResult(legacy, name)(now)
      if (name.contains("refused")) assert(now.isLeft, name)
      else assert(now.isRight, name)
    }
  }

  test("(a) parse-equivalent byte variants: distinct digests of the raw bytes, identical rows") {
    val parsed = variants.map { case (name, b) =>
      val f = writeTemp("variant-" + name.replaceAll("[^a-zA-Z]+", "-") + ".tsv", b)
      (name, b, FixtureMappingSource.fromTsv(f))
    }
    parsed.foreach { case (name, b, m) =>
      assertResult(Some(independentSha(b)), name)(m.provenance.contentSha256)
      assertResult(parsed.head._3.copy(contentSha256 = m.contentSha256), name)(m)
    }
    assertResult(variants.size)(parsed.flatMap(_._3.provenance.contentSha256).distinct.size)
    assertResult(Some(independentSha(Files.readAllBytes(byteVariant))))(
      FixtureMappingSource.fromTsv(byteVariant).contentSha256
    )
  }

  // ---- graph results: original versus byte variants ------------------------------------------

  private val s2Root = GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2)
  private val s2Windows =
    Vector(TimeWindowSpec(1973, 1999), TimeWindowSpec(2000, 2022), TimeWindowSpec(1973, 2022))

  private def s2Config(runId: String) = CollabConfig(
    graphRunId = runId,
    windows = s2Windows,
    pathQueries = Vector(
      PathQuery("scr1:00000000000000000000000000005218", "scr1:00000000000000000000000000005212"),
      PathQuery("scr1:0000000000000000000000000000520b", "scr1:00000000000000000000000000005212")
    ),
    suppliedPartition = None,
    comparisons = Vector(WindowComparison(s2Windows(0), s2Windows(1))),
    lpa = CollabConfig.DefaultLpa,
    checkpointDir = dir.resolve("cp-" + runId).toString,
    checkpointInterval = 3,
    maxComponentIterations = CollabConfig.DefaultMaxComponentIterations,
    maxCorenessRounds = CollabConfig.DefaultMaxCorenessRounds,
    maxPathDepth = CollabConfig.DefaultMaxPathDepth,
    outputPartitions = 2
  )

  private lazy val s2Input = ok(ExportInput.open(spark, hadoopPath(s2Root)))

  private def s2Build(mapping: MentionMapping, runId: String) =
    ok(CollabGraph.build(spark, s2Input, mapping, s2Config(runId)))

  private val RunOriginal = "run-000000000000000000000000000607a1"
  private val RunVariant = "run-000000000000000000000000000607a2"
  private val RunCrlf = "run-000000000000000000000000000607a3"

  private lazy val builtOriginal = s2Build(FixtureMappingSource.fromTsv(original), RunOriginal)
  private lazy val builtVariant = s2Build(FixtureMappingSource.fromTsv(byteVariant), RunVariant)
  private lazy val builtCrlf = s2Build(
    FixtureMappingSource.fromTsv(
      writeTemp(
        "crlf-no-final-newline.tsv",
        variants.find(_._1 == "CRLF, no trailing newline").get._2
      )
    ),
    RunCrlf
  )

  private lazy val writtenOriginal =
    ok(CollabOutputs.write(spark, builtOriginal, hadoopPath(dir.resolve("out")), Vector.empty))
  private lazy val writtenVariant =
    ok(CollabOutputs.write(spark, builtVariant, hadoopPath(dir.resolve("out")), Vector.empty))

  /** String columns of `df` in which some value contains `text` (one aggregate job, test only). */
  private def columnsContaining(df: DataFrame, text: String): Set[String] = {
    val strings = df.schema.fields.filter(_.dataType == StringType).map(_.name).toVector
    val row = df
      .agg(
        max(when(col(strings.head).contains(text), 1).otherwise(0)).as(strings.head),
        strings.tail.map(c => max(when(col(c).contains(text), 1).otherwise(0)).as(c)): _*
      )
      .collect()
      .head
    strings.filter(c => !row.isNullAt(row.fieldIndex(c)) && row.getAs[Int](c) == 1).toSet
  }

  /** The run ID legitimately differs between two runs, and only where each run stamps it: the
    * `graphRunId` column of every table, and the closing provenance sentence of
    * `semantic-summaries.text` ("... graph run <id>.").
    */
  private def runIdColumns(table: String): Set[String] =
    if (table == "semantic-summaries") Set("graphRunId", "text") else Set("graphRunId")

  test("(a) graph results: every table identical across byte variants except the run ID") {
    Vector(builtVariant -> RunVariant, builtCrlf -> RunCrlf).foreach { case (other, otherId) =>
      assertResult(builtOriginal.tables.map(_.name))(other.tables.map(_.name))
      builtOriginal.tables.foreach { t =>
        val a = t.frame
        val b = other.table(t.name)
        withClue(t.name + " vs " + otherId + ": ") {
          assertResult(a.columns.toVector)(b.columns.toVector)
          assertResult(0L)(a.filter(col("graphRunId") =!= RunOriginal).count())
          assertResult(0L)(b.filter(col("graphRunId") =!= otherId).count())
          // An empty table (rejected-records on S2) holds no run ID anywhere.
          val expected = if (a.limit(1).count() == 0L) Set.empty[String] else runIdColumns(t.name)
          assertResult(expected)(columnsContaining(a, RunOriginal))
          assertResult(expected)(columnsContaining(b, otherId))
          // With the other run's ID written as the original's, every row of every column agrees.
          val normalized = b.select(b.schema.fields.toVector.map { f =>
            if (f.dataType == StringType)
              regexp_replace(col(f.name), otherId, RunOriginal).as(f.name)
            else col(f.name)
          }: _*)
          assert(sameRows(a, normalized))
        }
      }
      assertResult(builtOriginal.counts)(other.counts)
      assertResult(builtOriginal.invariants)(other.invariants)
      assert(other.invariantsPassed)
    }
    // The mapping provenance differs only in its content digest.
    assertResult(builtOriginal.mapping.copy(contentSha256 = builtVariant.mapping.contentSha256))(
      builtVariant.mapping
    )
    assert(builtOriginal.mapping.contentSha256 != builtVariant.mapping.contentSha256)
    assert(builtOriginal.mapping.contentSha256 != builtCrlf.mapping.contentSha256)
  }

  private def manifestOf(w: CollabOutputs.Written): Map[String, WireValue] = {
    val WObject(f) = ok(
      WireJson.parse(new String(Files.readAllBytes(Paths.get(w.manifestPath.toUri)), "UTF-8"))
    )
    f.toMap
  }

  private def mappingBlock(m: Map[String, WireValue]): Map[String, WireValue] = {
    val WObject(in) = m("inputs")
    val WObject(mp) = in.toMap.apply("mapping")
    mp.toMap
  }

  test("v1 TSV_FILE manifests: digest of the actual file, BOUND, consumer MATCH and MISMATCH") {
    Vector(writtenOriginal -> original, writtenVariant -> byteVariant).foreach { case (w, file) =>
      assertResult("COMPLETE")(w.status)
      val m = manifestOf(w)
      val mp = mappingBlock(m)
      val sha = independentSha(Files.readAllBytes(file))
      assertResult(WString(CollabOutputs.ManifestSchemaVersion))(m("schemaVersion"))
      assertResult(WString("collab-graph-run-manifest-v1"))(m("schemaVersion"))
      assertResult(WString("TSV_FILE"))(mp("contentOrigin"))
      assertResult(WString(sha))(mp("contentSha256"))
      assertResult(WNull)(mp("policySha256")) // FIXTURE: no policy digest
      assertResult(WString("run-00000000000000000000000000060660"))(mp("mappingRunId"))
      assertResult(WString(MentionMapping.KindFixture))(mp("kind"))
      val binding = ok(CollabOutputs.inspectMappingContent(spark, w.runDir))
      assertResult(MappingContent.Bound(sha))(binding)
      assertResult(MappingContent.Match(sha))(
        MappingContent.verifyFile(binding, hadoopPath(file), conf)
      )
      val other = if (file == original) byteVariant else original
      assertResult("MISMATCH")(MappingContent.verifyFile(binding, hadoopPath(other), conf).status)
    }
    assert(
      mappingBlock(manifestOf(writtenOriginal))("contentSha256") !=
        mappingBlock(manifestOf(writtenVariant))("contentSha256")
    )
  }

  // ---- the v1 publishing refusal -------------------------------------------------------------

  private lazy val kgDir = freshDir("kg")
  private val Works = KnownGraph.Core :+ KnownGraph.W7
  private lazy val kgInput = KnownGraph.inputOf(spark, Works)

  private val malformedDigests = Vector(
    "sha256:" + "A" * 64,
    "sha256:" + "0" * 63,
    "sha256:" + "0" * 65,
    "0" * 64,
    "sha512:" + "0" * 64,
    "sha256:" + "g" * 64,
    ""
  )

  test("(c) v1 refusal: a TSV_FILE mapping without a well-formed digest cannot build") {
    val noDigest = KnownGraph.mappingOf(Works).copy(contentOrigin = MappingContent.OriginTsvFile)
    val config = KnownGraph.config("run-000000000000000000000000000607b1", kgDir.toString)
    val r = CollabGraph.build(spark, kgInput, noDigest, config)
    assertResult(Left(CollabRefusal.MappingContentDigestInvalid))(r.left.map(_.code))
    assert(r.left.get.detail.contains("contentSha256"))
    malformedDigests.foreach { d =>
      val bad = noDigest.copy(contentSha256 = Some(d))
      val res = CollabGraph.build(spark, kgInput, bad, config)
      assertResult(Left(CollabRefusal.MappingContentDigestInvalid), d)(res.left.map(_.code))
    }
  }

  test("(c) the publishing rule: origins, kinds and digests") {
    val fixture = KnownGraph.mappingOf(Works).provenance
    val sha = Some("sha256:" + "0" * 64)
    val resolution = fixture.copy(
      kind = MentionMapping.KindResolution,
      label = MentionMapping.ProductionPolicyLabel,
      policyVersion = MentionMapping.ProductionPolicyLabel,
      policySha256 = Some(MentionMapping.ProductionPolicySha256),
      evidenceClass = "REAL_SAMPLE"
    )
    assertResult(None)(MappingContent.problem(fixture))
    assertResult(None)(
      MappingContent.problem(fixture.copy(contentOrigin = "TSV_FILE", contentSha256 = sha))
    )
    assertResult(None)(MappingContent.problem(resolution))
    assertResult(None)(MappingContent.problem(resolution.copy(contentOrigin = "RESOLUTION_RUN")))
    Vector(
      fixture.copy(contentOrigin = "TSV_FILE"),
      fixture.copy(contentSha256 = sha),
      fixture.copy(contentOrigin = "RESOLUTION_RUN"),
      fixture.copy(contentOrigin = "tsv_file", contentSha256 = sha),
      fixture.copy(contentOrigin = ""),
      resolution.copy(contentOrigin = "TSV_FILE", contentSha256 = sha),
      resolution.copy(contentOrigin = "RESOLUTION_RUN", contentSha256 = sha)
    ).foreach(p => assert(MappingContent.problem(p).isDefined, p.toString))
    // The FIXTURE label rules are unchanged: a TSV_FILE fixture still carries no policy digest.
    assertResult(None)(
      MentionMapping.labelProblem(fixture.copy(contentOrigin = "TSV_FILE", contentSha256 = sha))
    )
    assert(
      MentionMapping
        .labelProblem(
          fixture.copy(contentOrigin = "TSV_FILE", contentSha256 = sha, policySha256 = sha)
        )
        .isDefined
    )
  }

  /** The SYNTHETIC known graph with its in-memory fixture mapping, built and written once. */
  private lazy val kgBuilt = ok(
    CollabGraph.build(
      spark,
      kgInput,
      KnownGraph.mappingOf(Works),
      KnownGraph.config("run-000000000000000000000000000607b2", kgDir.resolve("cp").toString)
    )
  )
  private lazy val kgWritten =
    ok(CollabOutputs.write(spark, kgBuilt, hadoopPath(kgDir.resolve("out")), Vector.empty))

  test("(c) the writer refuses a TSV_FILE result without a digest before creating anything") {
    val built = kgBuilt
    val out = kgDir.resolve("refused-out")
    malformedDigests.map(Option(_)).:+(Option.empty[String]).foreach { d =>
      val forged = new CollabResult(
        built.config,
        built.input,
        built.mapping.copy(contentOrigin = MappingContent.OriginTsvFile, contentSha256 = d),
        built.evidenceClass,
        built.tables,
        built.counts,
        built.invariants,
        built.algorithms,
        built.shuffleEvidence,
        built.inputPartitions,
        Vector.empty
      )
      val r = CollabOutputs.write(spark, forged, hadoopPath(out), Vector.empty)
      assertResult(Left(CollabRefusal.MappingContentDigestInvalid), d)(r.left.map(_.code))
      assert(!Files.exists(out), "nothing may be written: " + out)
    }
  }

  // ---- IN_MEMORY and RESOLUTION_RUN ------------------------------------------------------------

  test("IN_MEMORY: published with a null digest, NOT_APPLICABLE, policySha256 null, verifies") {
    val w = kgWritten
    assertResult("COMPLETE")(w.status)
    val m = manifestOf(w)
    val mp = mappingBlock(m)
    assertResult(WString("collab-graph-run-manifest-v1"))(m("schemaVersion"))
    assertResult(WString("IN_MEMORY"))(mp("contentOrigin"))
    assertResult(WNull)(mp("contentSha256"))
    assertResult(WNull)(mp("policySha256"))
    assertResult(WString(KnownGraph.MappingRunId))(mp("mappingRunId"))
    val binding = ok(CollabOutputs.inspectMappingContent(spark, w.runDir))
    assertResult(MappingContent.NotApplicable("IN_MEMORY"))(binding)
    assertResult("NOT_BOUND")(MappingContent.verifyFile(binding, hadoopPath(original), conf).status)
    assertResult(19)(ok(CollabOutputs.readVerified(spark, w.runDir)).size)
  }

  /** Test-only stand-in for the pending ResolutionMappingSource (as in RealInputGateSpec). */
  private final case class ResolutionStub(rowsSeq: Vector[MappingRow]) extends MentionMapping {
    val provenance: MappingProvenance = MappingProvenance(
      kind = MentionMapping.KindResolution,
      label = MentionMapping.ProductionPolicyLabel,
      policyVersion = MentionMapping.ProductionPolicyLabel,
      policySha256 = Some(MentionMapping.ProductionPolicySha256),
      evidenceClass = "REAL_SAMPLE",
      mappingRunId = KnownGraph.MappingRunId,
      boundUpstreamRunId = KnownGraph.UpstreamRunId,
      boundSnapshot = KnownGraph.Snapshot,
      contentOrigin = MappingContent.OriginResolutionRun
    )
    def rows(spark: SparkSession): Dataset[MappingRow] = {
      import spark.implicits._
      spark.createDataset(rowsSeq)
    }
  }

  test("RESOLUTION_RUN: published with a null digest (G1), NOT_APPLICABLE, production policy") {
    val resDir = freshDir("resolution")
    val input = kgInput.copy(provenance =
      kgInput.provenance
        .copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
    )
    val built = ok(
      CollabGraph.build(
        spark,
        input,
        ResolutionStub(KnownGraph.mappingRows(Works)),
        KnownGraph
          .config("run-000000000000000000000000000607b3", resDir.resolve("cp").toString)
          .copy(authorizeFixtureRuleOnRealInput = true)
      )
    )
    val w = ok(CollabOutputs.write(spark, built, hadoopPath(resDir.resolve("out")), Vector.empty))
    assertResult("COMPLETE")(w.status)
    val mp = mappingBlock(manifestOf(w))
    assertResult(WString("RESOLUTION_RUN"))(mp("contentOrigin"))
    assertResult(WNull)(mp("contentSha256"))
    assertResult(WString(MentionMapping.ProductionPolicySha256))(mp("policySha256"))
    assertResult(MappingContent.NotApplicable("RESOLUTION_RUN"))(
      ok(CollabOutputs.inspectMappingContent(spark, w.runDir))
    )
  }

  test(
    "production resolver: without its J11 run arguments MAPPING_SOURCE_UNAVAILABLE, naming them; " +
      "with them it opens the run (an absent run: MAPPING_SOURCE_REFUSED)"
  ) {
    // SP-G1-2 (CR-G1-1 finding 4): the source is no longer pending. Only missing arguments give
    // MAPPING_SOURCE_UNAVAILABLE; given them, the resolver opens the run through the reader.
    val missing = CollabGraphJob.ProductionResolver.resolve(
      spark,
      Map("mapping-kind" -> "resolution"),
      kgInput
    )
    assertResult(Left(CollabRefusal.MappingSourceUnavailable))(missing.left.map(_.code))
    val detail = missing.left.get.detail
    assert(
      detail.contains(
        "Missing arguments: " +
          CollabGraphJob.ProductionResolver.ResolutionArguments.map("--" + _).mkString(", ") + "."
      ),
      detail
    )
    assert(detail.contains(MentionMapping.ProductionAcceptedRendered), detail)
    val absent = CollabGraphJob.ProductionResolver.resolve(
      spark,
      Map(
        "mapping-kind" -> "resolution",
        "resolution-run" -> dir.resolve("no-such-j11-run").toString,
        "resolution-run-id" -> "run-000000000000000000000000000607b4",
        "resolution-snapshot" -> "synthetic-no-such-snapshot"
      ),
      kgInput
    )
    assertResult(Left(CollabRefusal.MappingSourceRefused))(absent.left.map(_.code))
    assert(absent.left.get.detail.startsWith("RUN_DIRECTORY_NOT_OPENED: "), absent.left.get.detail)
  }

  // ---- v0 compatibility and v1 read rules ------------------------------------------------------

  private def edit(
      v: WireValue
  )(f: PartialFunction[(String, WireValue), Option[(String, WireValue)]]): WireValue =
    v match {
      case WObject(fs) =>
        WObject(fs.flatMap(kv => if (f.isDefinedAt(kv)) f(kv).toVector else Vector(kv)))
      case other => other
    }

  private def editMapping(top: WireValue)(
      f: PartialFunction[(String, WireValue), Option[(String, WireValue)]]
  ): WireValue =
    edit(top) { case ("inputs", in) =>
      Some("inputs" -> edit(in) { case ("mapping", mp) => Some("mapping" -> edit(mp)(f)) })
    }

  /** A copy of a written run with its manifest rewritten by `f` (sidecar removed). */
  private def derived(w: CollabOutputs.Written, name: String)(f: WireValue => WireValue): JPath = {
    val to = dir.resolve("derived-" + name)
    GraphExportReaderSpec.copyTree(Paths.get(w.runDir.toUri), to)
    val m = to.resolve(CollabOutputs.ManifestFileName)
    val tree = ok(WireJson.parse(new String(Files.readAllBytes(m), "UTF-8")))
    Files.write(m, WireJson.render(f(tree)).getBytes("UTF-8"))
    Files.deleteIfExists(m.resolveSibling("." + CollabOutputs.ManifestFileName + ".crc"))
    to
  }

  /** The historical v0 form of a v1 manifest: v0 label, no contentOrigin or contentSha256. */
  private def asV0(t: WireValue): WireValue =
    editMapping(edit(t) {
      case ("schemaVersion", _) =>
        Some("schemaVersion" -> WString(CollabOutputs.ManifestSchemaVersionV0))
      case ("contractStatus", _) =>
        Some(
          "contractStatus" -> WString(
            "DRAFT Spark-local manifest; output schemas collab-metrics-v0 are not published " +
              "modules/core contracts"
          )
        )
    }) {
      case ("contentOrigin", _) => None
      case ("contentSha256", _) => None
    }

  test("v0: a valid historical manifest still verifies and is UNAVAILABLE_FOR_BYTE_VERIFICATION") {
    Vector("kg" -> kgWritten, "tsv" -> writtenVariant).foreach { case (name, w) =>
      val v0 = derived(w, "v0-" + name)(asV0)
      val text = new String(Files.readAllBytes(v0.resolve(CollabOutputs.ManifestFileName)), "UTF-8")
      assert(text.contains("\"collab-graph-run-manifest-v0\""))
      val mp = mappingBlock(ok(WireJson.parse(text)) match { case WObject(f) => f.toMap })
      assert(!mp.contains("contentOrigin") && !mp.contains("contentSha256"), mp.keySet)
      assertResult(
        Right(MappingContent.UnavailableForByteVerification(MappingContent.ReasonHistoricalV0))
      )(CollabOutputs.inspectMappingContent(spark, hadoopPath(v0)))
      val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(v0)))
      assertResult(if (name == "kg") 19 else 18)(frames.size)
      // No digest is invented for v0: the consumer helper has nothing to compare.
      assertResult("NOT_BOUND")(
        MappingContent
          .verifyFile(
            ok(CollabOutputs.inspectMappingContent(spark, hadoopPath(v0))),
            hadoopPath(byteVariant),
            conf
          )
          .status
      )
    }
  }

  test("(d) v0: an invalid historical manifest is still refused, as before") {
    def code(p: JPath) = CollabOutputs.readVerified(spark, hadoopPath(p)).left.map(_.code)
    val notComplete = derived(kgWritten, "v0-status")(t =>
      edit(asV0(t)) { case ("status", _) => Some("status" -> WString("INVARIANT_FAILED")) }
    )
    assertResult(Left(CollabRefusal.VerifyStatusNotComplete))(code(notComplete))
    val noRunId =
      derived(kgWritten, "v0-norunid")(t => edit(asV0(t)) { case ("graphRunId", _) => None })
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(code(noRunId))
    val extra = derived(kgWritten, "v0-extra")(asV0)
    Files.write(extra.resolve("stray.txt"), bytes("not listed"))
    assertResult(Left(CollabRefusal.VerifyUnlistedFile))(code(extra))
  }

  test("v1 read rule: a TSV_FILE manifest without its digest, or with a bad one, is malformed") {
    def code(p: JPath) = CollabOutputs.readVerified(spark, hadoopPath(p)).left.map(_.code)
    val nullDigest = derived(writtenVariant, "v1-null")(t =>
      editMapping(t) { case ("contentSha256", _) => Some("contentSha256" -> WNull) }
    )
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(code(nullDigest))
    assertResult(
      Right(MappingContent.UnavailableForByteVerification(MappingContent.ReasonV1DigestMissing))
    )(CollabOutputs.inspectMappingContent(spark, hadoopPath(nullDigest)))
    val badDigest = derived(writtenVariant, "v1-bad")(t =>
      editMapping(t) { case ("contentSha256", _) =>
        Some("contentSha256" -> WString("sha256:" + "Z" * 64))
      }
    )
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(code(badDigest))
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(badDigest)).left.map(_.code)
    )
    val digestOnInMemory = derived(kgWritten, "v1-inmemory-digest")(t =>
      editMapping(t) { case ("contentSha256", _) =>
        Some("contentSha256" -> WString("sha256:" + "0" * 64))
      }
    )
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(code(digestOnInMemory))
    val unknownVersion = derived(kgWritten, "v9")(t =>
      edit(t) { case ("schemaVersion", _) =>
        Some("schemaVersion" -> WString("collab-graph-run-manifest-v9"))
      }
    )
    assertResult(Left(CollabRefusal.VerifyManifestMalformed))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(unknownVersion)).left.map(_.code)
    )
  }
}
