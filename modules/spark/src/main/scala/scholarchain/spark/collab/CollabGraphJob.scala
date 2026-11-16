package scholarchain.spark.collab

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.nio.file.{InvalidPathException, Paths}

import scala.collection.mutable.ArrayBuffer

import org.apache.hadoop.fs.Path
import org.apache.spark.sql.SparkSession

import scholarchain.domain.{RunId, RunIdAllocator}

/** The spark-submit entry point of the temporal collaboration graph.
  *
  * {{{
  * spark-submit --class scholarchain.spark.collab.CollabGraphJob <jar> \
  *   --export <J09 export root> \
  *   --mapping-kind resolution --resolution-run <J11 run dir> \
  *   --resolution-run-id <run-...> --resolution-snapshot <J11 snapshot> \
  *   --windows 2020-2020,2021-2021,2020-2021 \
  *   [--compare 2020-2020>2021-2021] [--path-pairs-file <tsv>] \
  *   [--supplied-partition-file <tsv> --supplied-partition-label <label>] \
  *   [--graph-run-id run-<32 hex>] [--lpa-seed 0] [--lpa-max-iterations 50] \
  *   [--checkpoint-interval 5] [--max-path-depth 50] [--output-partitions 2] \
  *   [--max-component-iterations 100] [--max-coreness-rounds 1000] [--max-path-walk-steps n] \
  *   [--authorize-fixture-rule-on-real-input | --incomplete-work-policy G4-RESOLVED-PAIRS-v0] \
  *   --checkpoint-dir <dir> --out <dir>
  * }}}
  *
  * `--incomplete-work-policy <name>` (SP-G4-1) selects the incomplete-work policy by name:
  * `G4-RESOLVED-PAIRS-v0`, the owner's real-input rule (integration-02 record 00), or
  * `FX-COMPLETE-WORK-1`, the historical fixture rule. Without it the fixture rule applies and a
  * RESOLUTION mapping or real input keeps its unchanged refusal (no silent default). G4 together
  * with `--authorize-fixture-rule-on-real-input` is a usage error.
  *
  * `--mapping-kind resolution` opens `ResolutionMappingSource` (gate G1) on the local J11 run
  * directory `--resolution-run`, with the J11 run's OWN identity: `--resolution-run-id` and
  * `--resolution-snapshot`, the J11 run's own (composite) snapshot, for example
  * `2026-10-03__openalex-venue-year-2026-11-11`. It is not the extraction snapshot: the export is
  * bound through the run's DBLP_EXTRACT upstream, which must equal the export manifest's upstream
  * run and snapshot (MAPPING_NOT_BOUND), and `CollabGraph.build` checks that binding again. The
  * validated run is then projected onto the export's DBLP mentions (`ResolutionMappingProjection`,
  * SP-PROJ-1): any projection error is MAPPING_PROJECTION_REFUSED with every error category's
  * count. A missing argument is MAPPING_SOURCE_UNAVAILABLE; a reader refusal is
  * MAPPING_SOURCE_REFUSED with the reader's code first in the detail. The projected mapping is then
  * still refused by `CollabGraph.build` as FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED unless
  * `--authorize-fixture-rule-on-real-input` is given for a human-authorized narrow real-input test
  * (gate G4 open). Fixture mappings are test only; the src/test runner `CollabGraphLocalRun`
  * supplies them through `MappingResolver`.
  *
  * Exit codes: 0 COMPLETE; 1 written with a status other than COMPLETE (INVARIANT_FAILED,
  * READBACK_FAILED or VERIFY_FAILED); 2 usage or configuration; 3 refusal (input, mapping,
  * iteration limit, output).
  */
object CollabGraphJob {

  /** Chooses the mapping for a run. Production resolves `resolution` only. */
  trait MappingResolver {
    def resolve(
        spark: SparkSession,
        args: Map[String, String],
        input: CollabInput
    ): Either[CollabRefusal, MentionMapping]
  }

  object ProductionResolver extends MappingResolver {

    /** The arguments `--mapping-kind resolution` needs. */
    val ResolutionArguments: Vector[String] =
      Vector("resolution-run", "resolution-run-id", "resolution-snapshot")

    def resolve(
        spark: SparkSession,
        args: Map[String, String],
        input: CollabInput
    ): Either[CollabRefusal, MentionMapping] =
      args.get("mapping-kind") match {
        case Some("resolution") =>
          val missing = ResolutionArguments.filterNot(args.contains)
          if (missing.nonEmpty)
            Left(
              CollabRefusal(
                CollabRefusal.MappingSourceUnavailable,
                MentionMapping.ResolutionPending +
                  " Missing arguments: " + missing.map("--" + _).mkString(", ") + "." +
                  " Required input: an accepted researcher-resolution-v1 J11 run (policy " +
                  MentionMapping.ProductionAcceptedRendered + ") whose DBLP_EXTRACT upstream " +
                  "equals " +
                  "the export's " + input.provenance.upstreamRunId + " / " +
                  input.provenance.snapshot + "."
              )
            )
          else {
            val runIdText = args("resolution-run-id")
            val runDirText = args("resolution-run")
            RunId.parse(runIdText) match {
              case Left(errors) =>
                Left(
                  CollabRefusal(
                    CollabRefusal.InvalidConfig,
                    "--resolution-run-id is not a RunId: " + errors.mkString("; ")
                  )
                )
              case Right(runId) =>
                val runDir: Either[CollabRefusal, java.nio.file.Path] =
                  try Right(Paths.get(runDirText))
                  catch {
                    case e: InvalidPathException =>
                      Left(
                        CollabRefusal(
                          CollabRefusal.InvalidConfig,
                          "--resolution-run is not a local path: " + e.getMessage
                        )
                      )
                  }
                runDir.flatMap(dir =>
                  ResolutionMappingSource
                    .openProjected(spark, dir, runId, args("resolution-snapshot"), input)
                    .left
                    .map(_.toCollab)
                )
            }
          }
        case Some(other) =>
          Left(
            CollabRefusal(
              CollabRefusal.InvalidConfig,
              "the production CLI accepts --mapping-kind resolution only (got " + other +
                "); fixture mappings are test-only"
            )
          )
        case None => Left(CollabRefusal(CollabRefusal.InvalidConfig, "--mapping-kind is required"))
      }
  }

  /** Reads the input of a run. Production reads a J09 export. */
  trait InputSource {
    def open(spark: SparkSession, args: Map[String, String]): Either[CollabRefusal, CollabInput]
  }

  object ExportSource extends InputSource {
    def open(spark: SparkSession, args: Map[String, String]): Either[CollabRefusal, CollabInput] =
      args.get("export") match {
        case None       => Left(CollabRefusal(CollabRefusal.InvalidConfig, "--export is required"))
        case Some(root) => ExportInput.open(spark, new Path(root))
      }
  }

  val Flags: Set[String] = Set(
    "export",
    "mapping-kind",
    "resolution-run",
    "resolution-run-id",
    "resolution-snapshot",
    "fixture-mapping",
    "windows",
    "compare",
    "path-pairs-file",
    "supplied-partition-file",
    "supplied-partition-label",
    "graph-run-id",
    "lpa-seed",
    "lpa-max-iterations",
    "checkpoint-interval",
    "max-path-depth",
    "output-partitions",
    "max-component-iterations",
    "max-coreness-rounds",
    "max-path-walk-steps",
    "authorize-fixture-rule-on-real-input",
    "incomplete-work-policy",
    "checkpoint-dir",
    "out",
    "synthetic-known-graph"
  )

  /** Flags that take no value: present means true. */
  val BooleanFlags: Set[String] = Set("authorize-fixture-rule-on-real-input")

  def parseArgs(argv: Array[String]): Either[String, Map[String, String]] = {
    val out = scala.collection.mutable.LinkedHashMap.empty[String, String]
    var i = 0
    var error: Option[String] = None
    while (error.isEmpty && i < argv.length) {
      val a = argv(i)
      if (!a.startsWith("--")) error = Some("unexpected argument " + a)
      else {
        val name = a.substring(2)
        if (!Flags.contains(name)) error = Some("unknown flag --" + name)
        else if (out.contains(name)) error = Some("repeated flag --" + name)
        else if (BooleanFlags.contains(name)) out += name -> "true"
        else if (i + 1 >= argv.length || argv(i + 1).startsWith("--"))
          error = Some("flag --" + name + " needs a value")
        else {
          out += name -> argv(i + 1)
          i += 1
        }
      }
      i += 1
    }
    error.toLeft(out.toMap)
  }

  private def textLines(spark: SparkSession, file: String): Vector[String] = {
    val path = new Path(file)
    val fs = path.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val reader = new BufferedReader(new InputStreamReader(fs.open(path), StandardCharsets.UTF_8))
    try {
      val lines = ArrayBuffer.empty[String]
      var line = reader.readLine()
      while (line != null) {
        val t = line.trim
        if (t.nonEmpty && !t.startsWith("#")) lines += t
        line = reader.readLine()
      }
      lines.toVector
    } finally reader.close()
  }

  private def tsvPairs(
      lines: Vector[String],
      what: String
  ): Either[String, Vector[(String, String)]] = {
    val parsed = lines.map(_.split("\t", -1))
    parsed.find(_.length != 2) match {
      case Some(bad) => Left(what + " lines need two tab-separated fields: " + bad.mkString("\\t"))
      case None      => Right(parsed.map(p => (p(0), p(1))))
    }
  }

  private def int(args: Map[String, String], key: String, default: Int): Either[String, Int] =
    args.get(key) match {
      case None    => Right(default)
      case Some(v) =>
        try Right(v.toInt)
        catch { case _: NumberFormatException => Left("--" + key + " must be an integer") }
    }

  /** Builds the configuration from parsed arguments. Small config files are read on the driver. */
  def configOf(spark: SparkSession, args: Map[String, String]): Either[String, CollabConfig] = {
    def sequence[A](xs: Vector[Either[String, A]]): Either[String, Vector[A]] =
      xs.collectFirst { case Left(e) => e }.toLeft(xs.collect { case Right(a) => a })
    for {
      windowsText <- args.get("windows").toRight("--windows is required")
      windows <- sequence(windowsText.split(",").toVector.map(TimeWindowSpec.parse))
      comparisons <- sequence(
        args
          .get("compare")
          .toVector
          .flatMap(_.split(",").toVector)
          .map { c =>
            c.split(">", -1) match {
              case Array(e, l) =>
                for {
                  ew <- TimeWindowSpec.parse(e)
                  lw <- TimeWindowSpec.parse(l)
                } yield WindowComparison(ew, lw)
              case _ => Left("--compare entries are <window>><window>: " + c)
            }
          }
      )
      paths <- args.get("path-pairs-file") match {
        case None    => Right(Vector.empty[(String, String)])
        case Some(f) => tsvPairs(textLines(spark, f), "path pair")
      }
      supplied <- args.get("supplied-partition-file") match {
        case None    => Right(None)
        case Some(f) =>
          args.get("supplied-partition-label") match {
            case None => Left("--supplied-partition-label is required with a supplied partition")
            case Some(label) =>
              tsvPairs(textLines(spark, f), "supplied partition").map(m =>
                Some(SuppliedPartition(label, m))
              )
          }
      }
      seed <- args.get("lpa-seed") match {
        case None    => Right(CollabConfig.DefaultLpa.seed)
        case Some(v) =>
          try Right(v.toLong)
          catch { case _: NumberFormatException => Left("--lpa-seed must be an integer") }
      }
      maxIter <- int(args, "lpa-max-iterations", CollabConfig.DefaultLpa.maxIterations)
      interval <- int(args, "checkpoint-interval", CollabConfig.DefaultCheckpointInterval)
      depth <- int(args, "max-path-depth", CollabConfig.DefaultMaxPathDepth)
      parts <- int(args, "output-partitions", CollabConfig.DefaultOutputPartitions)
      componentIterations <-
        int(args, "max-component-iterations", CollabConfig.DefaultMaxComponentIterations)
      corenessRounds <- int(args, "max-coreness-rounds", CollabConfig.DefaultMaxCorenessRounds)
      walkSteps <- args.get("max-path-walk-steps") match {
        case None    => Right(None)
        case Some(_) => int(args, "max-path-walk-steps", 0).map(n => Some(n))
      }
      checkpointDir <- args.get("checkpoint-dir").toRight("--checkpoint-dir is required")
    } yield CollabConfig(
      graphRunId = args.getOrElse("graph-run-id", new RunIdAllocator().allocate().value),
      windows = windows,
      pathQueries = paths.map { case (s, t) => PathQuery(s, t) },
      suppliedPartition = supplied,
      comparisons = comparisons,
      lpa = LpaParams(seed, maxIter),
      checkpointDir = checkpointDir,
      checkpointInterval = interval,
      maxComponentIterations = componentIterations,
      maxCorenessRounds = corenessRounds,
      maxPathDepth = depth,
      outputPartitions = parts,
      maxPathWalkSteps = walkSteps,
      authorizeFixtureRuleOnRealInput = args.contains("authorize-fixture-rule-on-real-input"),
      incompleteWorkPolicy = args.get("incomplete-work-policy")
    )
  }

  sealed abstract class Outcome(val exitCode: Int, val message: String)
  final case class Done(written: CollabOutputs.Written)
      extends Outcome(
        if (written.status == "COMPLETE") 0 else 1,
        "status " + written.status + "; manifest " + written.manifestPath + " " +
          written.manifestSha256
      )
  final case class Usage(problem: String) extends Outcome(2, "usage: " + problem)
  final case class Refused(refusal: CollabRefusal)
      extends Outcome(3, "refused " + refusal.code + ": " + refusal.detail)

  def run(
      spark: SparkSession,
      argv: Array[String],
      inputSource: InputSource,
      resolver: MappingResolver,
      toolVersions: Vector[(String, String)]
  ): Outcome =
    parseArgs(argv).flatMap(a => configOf(spark, a).map(c => (a, c))) match {
      case Left(problem)         => Usage(problem)
      case Right((args, config)) =>
        args.get("out") match {
          case None      => Usage("--out is required")
          case Some(out) =>
            val result = for {
              input <- inputSource.open(spark, args)
              mapping <- resolver.resolve(spark, args, input)
              built <- releasingMapping(mapping)(CollabGraph.build(spark, input, mapping, config))
              written <- CollabOutputs.write(spark, built, new Path(out), toolVersions)
            } yield written
            result match {
              case Left(r) =>
                if (r.code == CollabRefusal.InvalidConfig) Usage(r.detail) else Refused(r)
              case Right(w) => Done(w)
            }
        }
    }

  /** Runs `body` (the CLI path runs `CollabGraph.build`) and then releases the mapping's own cache,
    * whether `body` returns a refusal, a result or throws (SP-G1-2, CR-G1-1 finding 1). The only
    * mapping with a cache is `ResolutionMappingSource` (the reader's MEMORY_AND_DISK records), so a
    * narrow match on that concrete type calls its `release()`; every other `MentionMapping` is left
    * alone, and the trait is unchanged. Releasing after `build` costs no re-read: `build` evaluates
    * the mapping rows (more than once: the `mapping.rows` count and the frame it checkpoints) only
    * before its eager reliable checkpoint (the frame counted as `mapping.rowsDistinct`), and the
    * written outputs depend on that checkpoint, not on the reader's cache (CR-G1-2 NIT 1). Refusal
    * codes and exit codes are those of `body`.
    */
  private[collab] def releasingMapping[A](mapping: MentionMapping)(body: => A): A =
    try body
    finally
      mapping match {
        case r: ResolutionMappingSource => r.release()
        case _                          => ()
      }

  def main(argv: Array[String]): Unit = {
    val spark = SparkSession.builder().appName("scholarchain-collab-graph").getOrCreate()
    val outcome =
      try run(spark, argv, ExportSource, ProductionResolver, Vector.empty)
      finally spark.stop()
    System.err.println(outcome.message)
    if (outcome.exitCode != 0) sys.exit(outcome.exitCode)
  }
}
