package scholarchain.spark.collab

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path => JPath, Paths}

import scala.collection.mutable.ArrayBuffer

import org.apache.hadoop.fs.{Path => HPath}
import org.apache.spark.sql.{DataFrame, Row, SparkSession}
import org.apache.spark.sql.functions.{col, count, lit}

import scholarchain.domain.{ResolutionUpstreamRole, RunId}
import scholarchain.spark.collab.ResolutionMappingSource.ExtractionBinding

/** READ-AND-VALIDATE-ONLY cohort probe of gate G1 (phase-06 integration-01, SP-G1-1; projection
  * step SP-PROJ-1). Test classpath only. For one cohort it:
  *   1. opens the J09 export with `ExportInput.open`, which calls `GraphExportReader.open`
  *      unchanged, and records the reader's result, the manifest SHA-256 as
  *      `ExportInput.manifestSha256` computes it, and the works, authorships and pairs counts by
  *      `count()`, compared with the expected values given on the command line;
  *   2. opens the J11 run through `ResolutionMappingSource.open`: the production `ResolutionReader`
  *      with `ResolutionAcceptance.Production`, the J11 run's own runId and (composite) snapshot,
  *      and the J09 manifest's upstream run and snapshot as the expected DBLP_EXTRACT binding;
  *   3. reports counts only of the UNPROJECTED source: mapping rows by status, rows inside and
  *      outside the J09 mention set, J09 mentions without a mapping row, the row split by the typed
  *      `provenance.sources` of each authorship (an independent cross-check of the projection), and
  *      the data-free checks `MentionMapping.labelProblem` and `MappingContent.problem`;
  *   4. (SP-PROJ-1) applies `ResolutionMappingSource.project` onto the J09 export, exactly as the
  *      production resolver does, and reports its result (projected or the typed refusal) and its
  *      typed diagnostics with the reconciliation; when projected, the projected rows are counted
  *      again by status, independently of the diagnostics.
  *
  * It never calls `CollabGraph.build`, never invokes the graph CLI, never passes the fixture-rule
  * authorization, builds no graph and writes only its report file under
  * `modules/spark/target/phase06-int/g1-proj/` of the repository it runs in (and Spark's local
  * scratch below it); `outputTargetIn` refuses any other place, the earlier `g1/` included.
  * Collected to the driver: aggregated counts only (a handful of rows), never records.
  *
  * {{{
  * sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.ResolutionMappingCohortProbe
  *   --cohort b2 --export <J09 export root> --resolution-run <J11 run dir>
  *   --resolution-run-id <J11 runId> --resolution-snapshot <J11 snapshot>
  *   --expect-manifest-sha256 <hex> --expect-works n --expect-authorships n --expect-pairs n
  *   --out <file under modules/spark/target/phase06-int/g1-proj/>"
  * }}}
  */
object ResolutionMappingCohortProbe {

  private val Flags = Set(
    "cohort",
    "export",
    "resolution-run",
    "resolution-run-id",
    "resolution-snapshot",
    "expect-manifest-sha256",
    "expect-works",
    "expect-authorships",
    "expect-pairs",
    "out"
  )

  /** `modules/spark/target/phase06-int/g1-proj`, relative to a repository root (SP-PROJ-1; the
    * SP-G1 probe wrote under `g1`, which this probe no longer writes to).
    */
  val ProbeTail: String = "modules/spark/target/phase06-int/g1-proj"

  /** This module's reader source, relative to `modules/spark`: what marks this module's tree. */
  private val ReaderSource: String = "src/main/scala/scholarchain/spark/ResolutionReader.scala"

  /** The probe's validated output: `root` is `<repo>/modules/spark/target/phase06-int/g1-proj` of
    * the repository the probe runs in, and `out` the report file, strictly under `root`, with every
    * existing component's symbolic links resolved.
    */
  final case class OutputTarget(root: JPath, out: JPath)

  /** The repository root of the module tree that `loadedFrom` (a class directory or jar) lies in,
    * from the first ancestor that is either
    *   - `<repo>/modules/spark/target` whose module directory holds `ResolutionReader.scala` (the
    *     test-classes directory or the module's tests jar), or
    *   - `<repo>/target/bg-jobs` whose `<repo>` holds `modules/spark/` + `ResolutionReader.scala`:
    *     sbt's copy of the classpath for a forked `Test/runMain` (SP-PROJ-1: the SP-G1-2 anchor did
    *     not recognize it, so the probe refused before reading anything).
    * Real path. Anything else is refused.
    */
  def repositoryRootOf(loadedFrom: JPath): JPath = {
    def named(p: JPath, n: String): Boolean = p != null && p.getFileName != null &&
      p.getFileName.toString == n
    def moduleTarget(p: JPath): Option[JPath] = {
      val module = p.getParent
      if (
        named(p, "target") && named(module, "spark") && named(module.getParent, "modules") &&
        Files.isRegularFile(module.resolve(ReaderSource))
      ) Some(module.getParent.getParent)
      else None
    }
    def bgJobs(p: JPath): Option[JPath] = {
      val target = p.getParent
      val repo = if (target == null) null else target.getParent
      if (
        named(p, "bg-jobs") && named(target, "target") && repo != null &&
        Files.isRegularFile(repo.resolve("modules/spark").resolve(ReaderSource))
      ) Some(repo)
      else None
    }
    Iterator
      .iterate(loadedFrom.toAbsolutePath.normalize)(_.getParent)
      .takeWhile(_ != null)
      .map(p => moduleTarget(p).orElse(bgJobs(p)))
      .collectFirst { case Some(repo) => repo }
      .getOrElse(
        throw new IllegalStateException(
          "no modules/spark/target or target/bg-jobs directory above " + loadedFrom
        )
      )
      .toRealPath()
  }

  /** The repository this probe runs in, found from where its own class was loaded
    * (`<repo>/modules/spark/target/scala-2.12/test-classes`, the module's tests jar beside it, or
    * sbt's copy of that jar under `<repo>/target/bg-jobs/` for a forked `Test/runMain`), never from
    * `--out`.
    */
  lazy val ownRepositoryRoot: JPath =
    repositoryRootOf(Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI))

  /** The output target anchored on `repositoryRoot` (SP-G1-2, CR-G1-1 finding 3). `out` must lie
    * strictly under `<repositoryRoot>/modules/spark/target/phase06-int/g1-proj` after normalization
    * and after resolving the symbolic links of its deepest existing ancestor (looked up without
    * following a final link). So a look-alike tree in another checkout is refused even when it has
    * this module's layout and source, `..` cannot leave the root, and a link inside the root that
    * points elsewhere, or a dangling one, is refused.
    */
  def outputTargetIn(repositoryRoot: JPath, out: JPath): OutputTarget = {
    val root = repositoryRoot.toRealPath().resolve(ProbeTail)
    val normal = out.toAbsolutePath.normalize
    val existing = Iterator
      .iterate(normal)(_.getParent)
      .takeWhile(_ != null)
      .find(p => Files.exists(p, LinkOption.NOFOLLOW_LINKS))
    val resolved = existing match {
      case None    => normal
      case Some(e) =>
        val real =
          try e.toRealPath()
          catch {
            case x: java.io.IOException =>
              throw new IllegalArgumentException(
                "--out cannot be resolved: " + out + " (" + x + ")"
              )
          }
        real.resolve(e.relativize(normal)).normalize
    }
    require(
      resolved.startsWith(root) && resolved != root,
      "--out must be under this checkout's " + root + ": " + out
    )
    OutputTarget(root, resolved)
  }

  /** The output target in the repository this probe runs in. */
  def outputTargetOf(out: JPath): OutputTarget = outputTargetIn(ownRepositoryRoot, out)

  /** The output root for `out`: this repository's g1-proj directory, if `out` is allowed there. */
  def allowedRootOf(out: JPath): JPath = outputTargetOf(out).root

  private def parse(argv: Array[String]): Map[String, String] = {
    require(argv.length % 2 == 0, "flags come in pairs")
    argv
      .grouped(2)
      .map { case Array(k, v) =>
        require(k.startsWith("--") && Flags.contains(k.drop(2)), "unknown flag " + k)
        k.drop(2) -> v
      }
      .toMap
  }

  private def session(local: JPath): SparkSession =
    SparkSession
      .builder()
      .appName("scholarchain-ResolutionMappingCohortProbe")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .config("spark.sql.autoBroadcastJoinThreshold", "-1")
      .config("spark.sql.adaptive.enabled", "false")
      .config("spark.sql.codegen.wholeStage", "false")
      .config("spark.local.dir", local.toString)
      .getOrCreate()

  private def str(r: Row, i: Int): String = if (r.isNullAt(i)) "null" else r.get(i).toString

  /** A small aggregate, rendered one line per group, sorted. */
  private def groups(df: DataFrame): Vector[String] =
    df.collect().toVector.map(r => (0 until r.length).map(i => str(r, i)).mkString(" ")).sorted

  def main(argv: Array[String]): Unit = {
    val a = parse(argv)
    val target = outputTargetOf(Paths.get(a("out")))
    val out = target.out
    val allowedRoot = target.root
    require(!Files.exists(out), "--out exists; the probe does not overwrite: " + out)
    val local = allowedRoot.resolve("spark-local")
    Files.createDirectories(local)
    val lines = ArrayBuffer.empty[String]
    def put(k: String, v: Any): Unit = { lines += (k + "=" + v); println("PROBE " + k + "=" + v) }
    val cohort = a("cohort")
    put("cohort", cohort)
    put(
      "mode",
      "READ_AND_VALIDATE_ONLY; CollabGraph.build not called; graph CLI not invoked; no " +
        "fixture-rule authorization"
    )
    val spark = session(local)
    try {
      import spark.implicits._
      // ---- 1. J09 export read-back ----------------------------------------------------------------
      val input: Option[CollabInput] = a.get("export") match {
        case None =>
          put("j09.export", "NOT_GIVEN (J11 run probed alone)")
          None
        case Some(root) =>
          put("j09.export", root)
          ExportInput.open(spark, new HPath(root)) match {
            case Left(r) =>
              put("j09.reader", "LEFT " + r.code + " " + r.detail)
              None
            case Right(in) =>
              put("j09.reader", "RIGHT (GraphExportReader.open accepted the export)")
              val p = in.provenance
              val sha = ExportInput.manifestSha256(spark, new HPath(root))
              put("j09.manifestSha256", sha)
              put("j09.manifestSha256.inProvenance", p.manifestSha256.getOrElse("none"))
              a.get("expect-manifest-sha256").foreach { e =>
                put("j09.manifestSha256.expected", e)
                put("j09.manifestSha256.check", if (sha == "sha256:" + e) "EQUAL" else "DIFFERENT")
              }
              put("j09.exportRunId", p.exportRunId.getOrElse("none"))
              put("j09.upstreamRunId", p.upstreamRunId)
              put("j09.upstreamSnapshot", p.snapshot)
              put("j09.source", p.source)
              put("j09.evidenceClass", p.evidenceClass)
              put("j09.exportPolicyVersion", p.exportPolicyVersion.getOrElse("none"))
              put("j09.upstreamPolicyVersion", p.upstreamPolicyVersion)
              val counted = Vector(
                ("works", in.works.count(), a.get("expect-works")),
                ("authorships", in.mentions.count(), a.get("expect-authorships")),
                ("pairs", in.pairs.map(_.count()).getOrElse(-1L), a.get("expect-pairs"))
              )
              counted.foreach { case (t, n, e) =>
                put("j09.count." + t, n)
                e.foreach(x =>
                  put(
                    "j09.count." + t + ".vsManifest",
                    (if (x.toLong == n) "EQUAL " else "DIFFERENT ") + x
                  )
                )
              }
              Some(in)
          }
      }

      // ---- 2. J11 run through the adapter ---------------------------------------------------------
      val runDir = Paths.get(a("resolution-run"))
      val runId = RunId.parse(a("resolution-run-id")) match {
        case Right(r) => r
        case Left(e)  => throw new IllegalArgumentException(e.mkString("; "))
      }
      val snapshot = a("resolution-snapshot")
      put("j11.runDir", runDir)
      put("j11.openWith.runId", runId.value)
      put("j11.openWith.snapshot", snapshot + " (the J11 run's own snapshot)")
      val expected =
        input.map(in => ExtractionBinding(in.provenance.upstreamRunId, in.provenance.snapshot))
      put("binding.expected", expected.map(_.render).getOrElse("none (no J09 export read)"))
      val first = ResolutionMappingSource.open(spark, runDir, runId, snapshot, expected)
      val source: Option[ResolutionMappingSource] = first match {
        case Right(s) =>
          put(
            "j11.adapter",
            "RIGHT (production ResolutionReader.open, ResolutionAcceptance.Production)"
          )
          put("binding.check", if (expected.isDefined) "MATCH" else "NOT_CHECKED")
          Some(s)
        case Left(r) if r.code == CollabRefusal.MappingNotBound =>
          put("j11.adapter", "LEFT " + r.toCollab.code + " " + r.toCollab.detail)
          put("binding.check", "MISMATCH")
          ResolutionMappingSource.open(spark, runDir, runId, snapshot, None).toOption
        case Left(r) =>
          put("j11.adapter", "LEFT " + r.toCollab.code + " " + r.toCollab.detail)
          put("binding.check", "NOT_REACHED (the run was refused)")
          None
      }
      source.foreach { s =>
        val c = s.validated.completion
        put("j11.completion.runId", c.runId.value)
        put("j11.completion.snapshot", c.snapshot)
        put("j11.completion.policyVersion", c.policyVersion)
        put("j11.completion.policySha256", c.policySha256)
        put("j11.completion.evidenceClass", c.evidenceClass)
        c.artifacts.foreach(x => put("j11.completion.records." + x.artifact.wire, x.records))
        c.upstreams.filter(_.role == ResolutionUpstreamRole.DblpExtract).foreach { u =>
          put("j11.dblpExtract.runId", u.runId.value)
          put("j11.dblpExtract.snapshot", u.snapshot)
          put("j11.dblpExtract.completionSha256", u.completionSha256)
          put("j11.dblpExtract.labels", u.labels.mkString(","))
        }
        put("binding.bound", s.binding.render)
        val p = s.provenance
        put(
          "mapping.provenance",
          Vector(
            "kind=" + p.kind,
            "label=" + p.label,
            "policyVersion=" + p.policyVersion,
            "policySha256=" + p.policySha256.getOrElse("none"),
            "evidenceClass=" + p.evidenceClass,
            "mappingRunId=" + p.mappingRunId,
            "boundUpstreamRunId=" + p.boundUpstreamRunId,
            "boundSnapshot=" + p.boundSnapshot,
            "contentOrigin=" + p.contentOrigin,
            "contentSha256=" + p.contentSha256.getOrElse("null")
          ).mkString(" ")
        )
        put("mapping.labelProblem", MentionMapping.labelProblem(p).getOrElse("none"))
        put("mapping.contentProblem", MappingContent.problem(p).getOrElse("none"))

        // ---- 3. counts ----------------------------------------------------------------------------
        val rows = s.rows(spark).toDF().persist()
        put("rows.total", rows.count())
        put("rows.distinct", rows.dropDuplicates().count())
        put("rows.distinctMentionIds", rows.select("mentionId").distinct().count())
        groups(
          rows
            .groupBy("resolution")
            .agg(count(lit(1)).as("rows"), count(col("researcherId")).as("withResearcherId"))
        ).foreach(g => lines += ("rows.byStatus " + g))
        val sourced = s.validated.authorships
          .map(r =>
            (
              r.mentionId.value,
              r.workId.value,
              r.resolution.map(_.wire).getOrElse(ResolutionMappingSource.Uncovered),
              r.provenance.sources.map(_.sourceType.wire).distinct.sorted.mkString("+"),
              r.provenance.sources.map(_.snapshot).distinct.sorted.mkString("+")
            )
          )
          .toDF("mentionId", "workId", "resolution", "sourceTypes", "sourceSnapshots")
        input match {
          case None =>
            groups(
              sourced.groupBy("sourceTypes", "sourceSnapshots", "resolution").agg(count(lit(1)))
            ).foreach(g => lines += ("rows.bySource " + g))
          case Some(in) =>
            val mentions = in.mentions.select("mentionId", "workId").distinct().persist()
            put("j09.mentions.distinct", mentions.count())
            val inSet = rows.join(mentions, Seq("mentionId", "workId"), "left_semi").count()
            put("rows.inJ09MentionSet", inSet)
            put(
              "rows.outsideJ09MentionSet",
              rows.join(mentions, Seq("mentionId", "workId"), "left_anti").count()
            )
            put(
              "rows.mentionIdInJ09ButOtherWorkId",
              rows.join(mentions.select("mentionId"), Seq("mentionId"), "left_semi").count() - inSet
            )
            put(
              "j09.mentionsWithoutMappingRow",
              mentions.join(rows.select("mentionId"), Seq("mentionId"), "left_anti").count()
            )
            val marked = mentions.withColumn("inJ09", lit(true))
            groups(
              rows
                .join(marked, Seq("mentionId", "workId"), "left")
                .groupBy(col("resolution"), col("inJ09").isNotNull.as("inJ09"))
                .agg(count(lit(1)))
            ).foreach(g => lines += ("rows.byStatusAndInJ09 " + g))
            groups(
              sourced
                .join(marked, Seq("mentionId", "workId"), "left")
                .groupBy(
                  col("sourceTypes"),
                  col("sourceSnapshots"),
                  col("inJ09").isNotNull.as("inJ09"),
                  col("resolution")
                )
                .agg(count(lit(1)))
            ).foreach(g => lines += ("rows.bySourceInJ09Status " + g))
            mentions.unpersist()
        }
        rows.unpersist()

        // ---- 4. the projection (SP-PROJ-1), as the production resolver applies it ---------------
        input match {
          case None     => put("projection", "NOT_RUN (no J09 export read)")
          case Some(in) =>
            val diagnostics = ResolutionMappingSource.project(spark, s, in) match {
              case Right(p) =>
                put(
                  "projection.result",
                  "PROJECTED (" + ResolutionMappingProjection.RuleVersion + ")"
                )
                val projectedRows = p.rows(spark).toDF().persist()
                put("projection.rows.count", projectedRows.count())
                put(
                  "projection.rows.distinctMentionIds",
                  projectedRows.select("mentionId").distinct().count()
                )
                groups(
                  projectedRows
                    .groupBy("resolution")
                    .agg(
                      count(lit(1)).as("rows"),
                      count(col("researcherId")).as("withResearcherId")
                    )
                ).foreach(g => lines += ("projection.rows.byStatus " + g))
                projectedRows.unpersist()
                put(
                  "projection.manifestRevision",
                  CollabOutputs.revisionOf(
                    p.provenance
                  ) + " (recorded under inputs.mapping.projection)"
                )
                p.projection
              case Left(r) =>
                put("projection.result", "REFUSED " + r.toCollab.code)
                put("projection.refusal.detail", r.toCollab.detail)
                r.projection
            }
            diagnostics match {
              case Some(d) =>
                d.render.foreach(l => lines += ("projection.diagnostics " + l))
                put("projection.reconciles", d.reconciles)
                put("projection.hasErrors", d.hasErrors)
              case None => put("projection.diagnostics", "none (refused before classification)")
            }
        }
        s.release()
      }
      put("graph.build", "NOT CALLED")
    } finally spark.stop()
    Files.createDirectories(out.getParent)
    Files.write(out, (lines.mkString("\n") + "\n").getBytes(StandardCharsets.UTF_8))
    println("PROBE report " + out)
  }
}
