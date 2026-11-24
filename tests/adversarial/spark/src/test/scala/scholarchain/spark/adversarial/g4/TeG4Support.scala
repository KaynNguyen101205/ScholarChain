package scholarchain.spark.adversarial.g4

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}
import java.security.MessageDigest

import scala.collection.JavaConverters._

import org.apache.spark.sql.{DataFrame, Row, SparkSession}
import org.apache.spark.sql.functions.col
import org.apache.spark.sql.types.StructType

import scholarchain.adversarial.spark.collab.{Te1, Te1Json}
import scholarchain.domain._
import scholarchain.domain.ResolutionRunSamples.OutcomeArgs
import scholarchain.domain.WireValue._
import scholarchain.spark.{ResolutionAcceptance, ResolutionRunFixture}
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok}
import scholarchain.spark.collab.ResolutionMappingSource.ExtractionBinding

/** TE-G4-1 (phase-06 integration-02, orchestrator record 05): this file's own fixture builder for
  * the independent G4-RESOLVED-PAIRS-v0 and R4 tests. Scala 2.12, sbt project `sparkAnalytics`,
  * `core212` only.
  *
  * SYNTHETIC FIXTURE EVIDENCE ONLY. Work, mention and pair rows come from the TE-1 encoding (`Te1`:
  * `X` ACCEPTED to X, `X~t` alias of X, `?t` UNRESOLVED, `%t` CONFLICT, `!t` REJECTED, `^t`
  * UNCOVERED / null J11 resolution, `@yyyy` a mention-row year). A J11 run, when one is needed, is
  * written with the `core212` encoders through `ResolutionRunFixture.write`: its AUTHORSHIPS lines
  * are this file's own records, it states the accepted policy SHA-256 and REAL_SAMPLE_DERIVED so
  * the production reader opens it, and its bytes are synthetic. No real cohort artifact is read.
  *
  * Every policy, status, revision and reason literal is written out here, never read from the
  * implementation, so a renamed constant fails a test instead of silently passing.
  */
object TeG4 {

  // ---- literals (written out) -------------------------------------------------------------------

  val G4: String = "G4-RESOLVED-PAIRS-v0"
  val FX: String = "FX-COMPLETE-WORK-1"
  val V0: String = "collab-graph-run-manifest-v0"
  val V1: String = "collab-graph-run-manifest-v1"
  val V2: String = "collab-graph-run-manifest-v2"
  val V3G4: String = "collab-graph-run-manifest-v3-g4"
  val BlockKey: String = "incompleteWorkPolicy"
  val EvidenceTable: String = "edge-evidence"
  val CandidateTable: String = "mention-pair-candidates"
  val EvidenceVersion: String = "edge-evidence-v0"
  val ProjectionRule: String = "dblp-source-projection-v0"
  val EdgePolicy: String = "collab-graph-v0"

  val PairOnExcluded: String = "PAIR_ON_EXCLUDED_WORK"
  val PairUnresolved: String = "PAIR_EXCLUDED_UNRESOLVED_ENDPOINT"
  val PairSelf: String = "PAIR_EXCLUDED_CANONICAL_SELF_PAIR"
  val PairKept: String = "PAIR_KEPT"

  val Complete: String = "COMPLETE"
  val ResolvedSubset: String = "RESOLVED_SUBSET"
  val NoMentions: String = "NO_MENTIONS"

  val ExIntegrityMention: String = "INCOMPLETE_INTEGRITY_REJECTED_MENTION"
  val ExIntegrityPair: String = "INCOMPLETE_INTEGRITY_REJECTED_PAIR"
  val ExNoMentions: String = "NO_AUTHOR_MENTIONS"
  val ExUnresolved: String = "INCOMPLETE_UNRESOLVED_MENTION"
  val ExConflict: String = "INCOMPLETE_CONFLICT_MENTION"
  val ExMappingRejected: String = "INCOMPLETE_MAPPING_REJECTED_MENTION"
  val ExUncovered: String = "INCOMPLETE_UNCOVERED_MENTION"

  val InvalidConfig: String = "INVALID_CONFIG"
  val FixtureRuleRefusal: String = "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"
  val PairsRequired: String = "POLICY_PAIRS_REQUIRED"
  val PolicyRecordInvalid: String = "POLICY_RECORD_INVALID"
  val Malformed: String = "VERIFY_MANIFEST_MALFORMED"

  // ---- identities: four roles, four different run IDs --------------------------------------------

  /** The J09 export run (graph input) and its manifest digest. */
  val ExportRun: String = Te1.runId(0x6409L)
  val ExportSha: String = "sha256:" + "6a" * 32

  /** The DBLP_EXTRACT run and snapshot: TE-1's synthetic upstream. */
  val DblpRun: String = Te1.Upstream
  val DblpSnap: String = Te1.Snapshot

  /** The J11 run's OWN identity, with a composite snapshot. */
  val J11Run: String = Te1.runId(0x6411L)
  val OaRun: String = Te1.runId(0x640aL)
  val OaSnap: String = "te-g4-openalex-v0"
  val J11Snap: String = DblpSnap + "__" + OaSnap

  lazy val AcceptedSha: String = {
    require(ResolutionAcceptance.Production.Accepted.size == 1, "one accepted policy expected")
    ResolutionAcceptance.Production.Accepted.head
  }

  def rid(s: String): RunId = ok(RunId.parse(s))

  // ---- input -------------------------------------------------------------------------------------

  /** TE-1's synthetic provenance, given a J09 export identity so the export role is bound. */
  val provenance: InputProvenance =
    Te1.provenance.copy(
      kind = InputProvenance.KindJ09Export,
      exportRunId = Some(ExportRun),
      manifestSha256 = Some(ExportSha)
    )

  def inputOf(
      spark: SparkSession,
      ws: Vector[Te1.Work],
      pairs: Vector[MentionPairIn] => Option[Vector[MentionPairIn]] = p => Some(p),
      works: Vector[WorkIn] => Vector[WorkIn] = identity,
      mentions: Vector[MentionIn] => Vector[MentionIn] = identity
  ): CollabInput =
    Te1
      .input(
        spark,
        works(Te1.workRows(ws)),
        mentions(Te1.mentionRows(ws)),
        pairs(Te1.pairRows(ws))
      )
      .copy(provenance = provenance)

  def fixtureMapping(ws: Vector[Te1.Work]): FixtureMappingSource = Te1.mapping(Te1.mappingRows(ws))

  def config(
      graphRunId: String,
      checkpointDir: String,
      windows: Vector[TimeWindowSpec],
      policy: Option[String],
      authorize: Boolean = false
  ): CollabConfig =
    Te1
      .config(graphRunId, checkpointDir, windows, Vector.empty)
      .copy(incompleteWorkPolicy = policy, authorizeFixtureRuleOnRealInput = authorize)

  val Windows3: Vector[TimeWindowSpec] =
    Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021))

  // ---- a J11 run over the same synthetic works ---------------------------------------------------

  private def outcomeOf(raw: String): Option[MatchOutcome] =
    raw.headOption match {
      case Some('^') => None
      case Some('?') => Some(MatchOutcome.Unresolved)
      case Some('!') => Some(MatchOutcome.Rejected)
      case Some('%') => Some(MatchOutcome.Conflict)
      case _         => Some(MatchOutcome.Accepted)
    }

  private def record(w: Te1.Work, i: Int, j11Run: String): AuthorshipRecord = {
    val raw = w.mentions(i)
    ok(
      AuthorshipRecord.create(
        ok(WorkId.parse(Te1.wid(w.name))),
        ok(MentionId.parse(Te1.mid(w.name, i, raw))),
        i,
        w.year,
        Te1.researcherOf(raw).map(r => ok(ResearcherId.parse(Te1.rid(r)))),
        outcomeOf(raw),
        None,
        ok(
          Provenance.create(
            ResolutionOutputs.Producer,
            Vector(ok(SourceRef.create(SourceType.Dblp, DblpSnap, "te-g4/" + w.name + "/" + i))),
            None,
            rid(j11Run),
            Some(ResolutionOutputs.PolicyLabel),
            None,
            None,
            None
          )
        )
      )
    )
  }

  private def upstreams: Vector[RrcUpstream] =
    ResolutionRunSamples.upstreams.map { u =>
      if (u.role == ResolutionUpstreamRole.DblpExtract)
        u.copy(runId = rid(DblpRun), snapshot = DblpSnap)
      else if (u.role == ResolutionUpstreamRole.SourceNormalize)
        u.copy(runId = rid(OaRun), snapshot = OaSnap)
      else u
    }

  /** Writes a J11 run whose AUTHORSHIPS are exactly the DBLP mentions of `ws` (one file). */
  def writeJ11(dir: JPath, ws: Vector[Te1.Work]): ResolutionRunFixture.Written = {
    val lines = (for {
      w <- ws
      i <- w.mentions.indices.toVector
    } yield ResolutionWire.encodeLine(AuthorshipRecord, record(w, i, J11Run)) ++
      Array[Byte](0x0a)).flatten.toArray
    val authorshipDir = ResolutionRunFixture.Output + "/authorships/"
    val files = ResolutionRunFixture.defaultFiles.filterNot(_._1.startsWith(authorshipDir)) :+
      (ResolutionRunFixture.part(ResolutionArtifact.Authorships, 0) -> lines)
    ResolutionRunFixture.write(
      dir,
      files = files,
      policySha256 = AcceptedSha,
      completionRunId = rid(J11Run),
      completionSnapshot = J11Snap,
      outcome = (a: OutcomeArgs) => a.copy(runId = rid(J11Run), snapshot = J11Snap),
      upstreams = upstreams,
      evidenceClass = "REAL_SAMPLE_DERIVED"
    )
  }

  def openJ11(
      spark: SparkSession,
      w: ResolutionRunFixture.Written,
      input: CollabInput
  ): ResolutionMappingSource =
    ResolutionMappingSource.openProjected(spark, w.runDir, rid(J11Run), J11Snap, input) match {
      case Right(s) => s
      case Left(f)  => throw new AssertionError("J11 fixture refused: " + f)
    }

  val Export: ExtractionBinding = ExtractionBinding(DblpRun, DblpSnap)

  /** A bound mapping that reports `provenance` and `rows` of its own, for re-binding tests. */
  final case class Rebound(
      provenance: MappingProvenance,
      rowsOf: SparkSession => org.apache.spark.sql.Dataset[MappingRow]
  ) extends MentionMapping {
    def rows(spark: SparkSession): org.apache.spark.sql.Dataset[MappingRow] = rowsOf(spark)
  }

  // ---- edge identities ---------------------------------------------------------------------------

  /** The ce1 edge ID computed with the core API (letters are TE-1 researcher names). */
  def edgeId(a: String, b: String, w: TimeWindowSpec): String = {
    val (x, y) = if (Te1.rid(a) < Te1.rid(b)) (a, b) else (b, a)
    ok(
      StableIds.coauthorEdgeId(
        ok(ResearcherId.parse(Te1.rid(x))),
        ok(ResearcherId.parse(Te1.rid(y))),
        ok(TimeWindow.create(w.startYear, w.endYear)),
        EdgePolicy
      )
    ).value
  }

  // ---- run directories, manifests and consistent re-sealing --------------------------------------

  def sha256(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  def write(spark: SparkSession, r: CollabResult, out: JPath): JPath = {
    val w = ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector("te-g4" -> "fixture")))
    require(w.status == "COMPLETE", "run status " + w.status)
    Paths.get(w.runDir.toUri)
  }

  def manifestOf(dir: JPath): WireValue =
    Te1Json.parse(
      new String(
        Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)),
        StandardCharsets.UTF_8
      )
    )

  private def sidecar(file: JPath): JPath =
    file.resolveSibling("." + file.getFileName.toString + ".crc")

  def writeManifest(dir: JPath, v: WireValue): Unit = {
    val m = dir.resolve(CollabOutputs.ManifestFileName)
    Files.write(m, WireJson.render(v).getBytes(StandardCharsets.UTF_8))
    Files.deleteIfExists(sidecar(m))
    ()
  }

  def rewriteManifest(dir: JPath)(f: WireValue => WireValue): Unit =
    writeManifest(dir, f(manifestOf(dir)))

  /** `v` with the value at `path` replaced (`Some`) or removed (`None`); a missing last key is
    * appended.
    */
  def edit(v: WireValue, path: List[String], to: Option[WireValue]): WireValue =
    (v, path) match {
      case (WObject(fs), k :: Nil) =>
        to match {
          case Some(x) if fs.exists(_._1 == k) =>
            WObject(fs.map(f => if (f._1 == k) k -> x else f))
          case Some(x) => WObject(fs :+ (k -> x))
          case None    => WObject(fs.filterNot(_._1 == k))
        }
      case (WObject(fs), k :: rest) =>
        require(fs.exists(_._1 == k), "no key " + k)
        WObject(fs.map(f => if (f._1 == k) k -> edit(f._2, rest, to) else f))
      case _ => throw new IllegalStateException("cannot edit " + path)
    }

  def copyTree(src: JPath, copy: JPath): JPath = {
    val s = Files.walk(src)
    try
      s.iterator().asScala.foreach { p =>
        val target = copy.resolve(src.relativize(p).toString)
        if (Files.isDirectory(p)) Files.createDirectories(target)
        else {
          Files.createDirectories(target.getParent)
          Files.copy(p, target)
        }
      }
    finally s.close()
    copy
  }

  def deleteTree(root: JPath): Unit =
    if (Files.exists(root)) {
      val s = Files.walk(root)
      try s.iterator().asScala.toVector.reverse.foreach(p => Files.delete(p))
      finally s.close()
    }

  private def outputEntry(m: WireValue, table: String): Map[String, WireValue] =
    (m match {
      case WObject(fs) => fs.find(_._1 == "outputs").map(_._2)
      case _           => None
    }) match {
      case Some(WArray(items)) =>
        items
          .collect { case WObject(f) => f.toMap }
          .find(_.get("table").contains(WString(table)))
          .getOrElse(throw new NoSuchElementException("no output " + table))
      case _ => throw new IllegalStateException("no outputs array")
    }

  private def schemaOf(entry: Map[String, WireValue]): StructType = {
    val cols = entry("schema") match {
      case WArray(items) =>
        items.map {
          case WObject(c) =>
            val m = c.toMap
            (m("name"), m("type")) match {
              case (WString(n), WString(t)) => "`" + n + "` " + t
              case other                    => throw new IllegalStateException(other.toString)
            }
          case other => throw new IllegalStateException(other.toString)
        }
      case other => throw new IllegalStateException(other.toString)
    }
    StructType.fromDDL(cols.mkString(", "))
  }

  /** Rewrites one table of a published run through `f` and re-seals the manifest CONSISTENTLY: new
    * files, their bytes and SHA-256, and the row count, so `readVerified` accepts the result. The
    * manifest is unsigned, so this is exactly the rewrite R4 exists to catch. `scratch` must not
    * exist. Test data only: the table is small and is collected to the driver.
    */
  def reseal(spark: SparkSession, dir: JPath, table: String, scratch: JPath)(
      f: DataFrame => DataFrame
  ): Unit = {
    val m = manifestOf(dir)
    val entry = outputEntry(m, table)
    val schema = schemaOf(entry)
    val partitioned = entry("partitionColumn") match {
      case WString("window") => true
      case WNull             => false
      case other             => throw new IllegalStateException(other.toString)
    }
    val tableDir = dir.resolve(table)
    val current = spark.read
      .schema(schema)
      .option("basePath", tableDir.toString)
      .parquet(tableDir.toString)
      .select(schema.fieldNames.map(col): _*)
    val rows: Array[Row] = f(current).select(schema.fieldNames.map(col): _*).collect()
    val fresh = spark.createDataFrame(spark.sparkContext.parallelize(rows.toSeq, 1), schema)
    val writer = fresh.write.mode("errorifexists")
    if (partitioned) writer.partitionBy("window").parquet(scratch.toString)
    else writer.parquet(scratch.toString)
    deleteTree(tableDir)
    copyTree(scratch, tableDir)
    deleteTree(scratch)
    val all = {
      val s = Files.walk(tableDir)
      try s.iterator().asScala.filter(p => Files.isRegularFile(p)).toVector
      finally s.close()
    }
    all.filter(_.getFileName.toString.endsWith(".crc")).foreach(p => Files.delete(p))
    val data = all
      .filterNot(_.getFileName.toString.endsWith(".crc"))
      .filterNot(_.getFileName.toString == "_SUCCESS")
      .map(p => dir.relativize(p).toString.replace('\\', '/'))
      .sorted
    val files = data.map { rel =>
      val bytes = Files.readAllBytes(dir.resolve(rel))
      WObject(
        Vector(
          "path" -> WString(rel),
          "bytes" -> WNumber(bytes.length.toString),
          "sha256" -> WString(sha256(bytes))
        )
      )
    }
    val outputs = m match {
      case WObject(fs) =>
        fs.find(_._1 == "outputs").map(_._2) match {
          case Some(WArray(items)) =>
            WArray(items.map {
              case WObject(o) if o.toMap.get("table").contains(WString(table)) =>
                WObject(o.map {
                  case ("files", _)     => "files" -> WArray(files)
                  case ("rows", _)      => "rows" -> WNumber(rows.length.toString)
                  case ("fileCount", _) => "fileCount" -> WNumber(files.size.toString)
                  case other            => other
                })
              case other => other
            })
          case _ => throw new IllegalStateException("no outputs")
        }
      case _ => throw new IllegalStateException("manifest is not an object")
    }
    writeManifest(dir, edit(m, List("outputs"), Some(outputs)))
  }
}
