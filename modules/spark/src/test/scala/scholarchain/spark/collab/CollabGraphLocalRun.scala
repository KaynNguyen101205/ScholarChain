package scholarchain.spark.collab

import java.nio.file.Paths

import org.apache.spark.sql.SparkSession

import scholarchain.spark.collab.CollabGraphJob.{InputSource, MappingResolver}

/** The src/test local runner of `CollabGraphJob` (Provided Spark is not on the Compile classpath).
  * It adds two test-only sources to the production CLI:
  *   - `--synthetic-known-graph core|w7`: the SYNTHETIC record 00 fixture as flat input, with its
  *     fixture mapping;
  *   - `--mapping-kind fixture --fixture-mapping <tsv>`: a SYNTHETIC fixture mapping over a J09
  *     export (for example S2), labelled spark-fixture-mapping-v0.
  * `--mapping-kind resolution` goes to the production resolver unchanged.
  *
  * {{{
  * sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun <flags>"
  * }}}
  * Spark runs local[2].
  */
object CollabGraphLocalRun {

  private def knownGraph(args: Map[String, String]): Option[Vector[KnownGraph.Work]] =
    args.get("synthetic-known-graph").map {
      case "core" => KnownGraph.Core
      case "w7"   => KnownGraph.Core :+ KnownGraph.W7
      case other  =>
        throw new IllegalArgumentException("--synthetic-known-graph core|w7, got " + other)
    }

  object LocalInput extends InputSource {
    def open(spark: SparkSession, args: Map[String, String]): Either[CollabRefusal, CollabInput] =
      knownGraph(args) match {
        case Some(works) => Right(KnownGraph.inputOf(spark, works))
        case None        => CollabGraphJob.ExportSource.open(spark, args)
      }
  }

  object LocalResolver extends MappingResolver {
    def resolve(
        spark: SparkSession,
        args: Map[String, String],
        input: CollabInput
    ): Either[CollabRefusal, MentionMapping] =
      knownGraph(args) match {
        case Some(works) => Right(KnownGraph.mappingOf(works))
        case None        =>
          args.get("mapping-kind") match {
            case Some("fixture") =>
              args.get("fixture-mapping") match {
                case Some(f) => Right(FixtureMappingSource.fromTsv(Paths.get(f)))
                case None    =>
                  Left(CollabRefusal(CollabRefusal.InvalidConfig, "--fixture-mapping is required"))
              }
            case _ => CollabGraphJob.ProductionResolver.resolve(spark, args, input)
          }
      }
  }

  /** `--verify-run <run dir> [--mapping-file <tsv>]`: readVerified one written run and print its
    * result per table, then the mapping-content binding its manifest records
    * (`CollabOutputs.inspectMappingContent`). With `--mapping-file`, the consumer helper re-hashes
    * that file against the binding (`MappingContent.verifyFile`) and prints MATCH, MISMATCH,
    * FILE_MISSING or NOT_BOUND. Exit 0 only if the run verified and, when a file is given, it
    * MATCHes; 3 if the run is refused; 4 if the file check is not MATCH.
    */
  private def verify(spark: SparkSession, dir: String, mappingFile: Option[String]): Int = {
    val runDir = new org.apache.hadoop.fs.Path(dir)
    val verified = CollabOutputs.readVerified(spark, runDir) match {
      case Left(r) =>
        System.out.println("CollabGraphLocalRun: verify refused " + r.code + ": " + r.detail)
        3
      case Right(frames) =>
        frames.toVector.sortBy(_._1).foreach { case (t, df) =>
          System.out.println("CollabGraphLocalRun: verified " + t + " rows " + df.count())
        }
        System.out.println("CollabGraphLocalRun: verify ACCEPTED " + frames.size + " tables")
        0
    }
    val binding = CollabOutputs.inspectMappingContent(spark, runDir)
    binding match {
      case Left(r) =>
        System.out.println(
          "CollabGraphLocalRun: mapping content binding refused " + r.code + ": " + r.detail
        )
      case Right(b) =>
        System.out.println("CollabGraphLocalRun: mapping content binding " + b.render)
    }
    val fileCode = mappingFile match {
      case None    => 0
      case Some(f) =>
        val check = binding match {
          case Left(r)  => "UNREADABLE_BINDING(" + r.code + ")"
          case Right(b) =>
            MappingContent
              .verifyFile(
                b,
                new org.apache.hadoop.fs.Path(f),
                spark.sparkContext.hadoopConfiguration
              )
              .render
        }
        System.out.println("CollabGraphLocalRun: mapping file check " + f + " " + check)
        if (check.startsWith("MATCH(")) 0 else 4
    }
    if (verified != 0) verified else fileCode
  }

  def main(argv: Array[String]): Unit = {
    val verifyFile =
      if (argv.length == 4 && argv(2) == "--mapping-file") Some(argv(3)) else None
    if ((argv.length == 2 || verifyFile.isDefined) && argv(0) == "--verify-run") {
      val spark = LocalSpark.session("CollabGraphLocalRun-verify")
      val code =
        try verify(spark, argv(1), verifyFile)
        finally spark.stop()
      if (code != 0) sys.exit(code)
      return
    }
    val spark = LocalSpark.session("CollabGraphLocalRun")
    val outcome =
      try
        CollabGraphJob.run(
          spark,
          argv,
          LocalInput,
          LocalResolver,
          Vector(
            "runner" -> "CollabGraphLocalRun (src/test)",
            "sparkMaster" -> spark.sparkContext.master
          )
        )
      finally spark.stop()
    System.out.println("CollabGraphLocalRun: exit " + outcome.exitCode + "; " + outcome.message)
    if (outcome.exitCode != 0) sys.exit(outcome.exitCode)
  }
}
