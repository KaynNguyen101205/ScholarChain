package scholarchain.spark

import java.nio.file.Paths

import org.apache.spark.sql.SparkSession

import scholarchain.spark.ResolutionReader.ReaderBounds
import scholarchain.spark.ResolutionRunFixture.{completionOf, defaultFiles, Rid, Snapshot}

/** Test-classpath child main of `ResolutionReaderFifoSpec`. It prints `PROBE-START` before it calls
  * the reader, so that a child stopped by the bound is known to have started the call, then one
  * result line:
  *
  *   - `driver <runDir>`: the guard, (a), (g) and (b) only (`ResolutionReader.checkRun`), with no
  *     Spark session. `PROBE result=REFUSED code=<code> preread=<detail names the pre-read>` or
  *     `PROBE result=CHECKED`.
  *   - `full <runDir>`: `ResolutionReader.openWith` on a `local[1]` Spark session.
  *     `PROBE result=REFUSED code=<code>` or `PROBE result=READ records=<n>`.
  *   - `partition <runDir>`: the executor read `ResolutionReader.readPartition` called directly,
  *     with no Spark session, on the listed tasks of the fixture's default completion.
  *     `PROBE result=REFUSED code=<least code> preread=<every detail names the pre-read>` or
  *     `PROBE result=READ files=<n>`.
  *   - `unlisted <runDir>`: check (e), `ResolutionReader.unlistedCheck`, called directly on the
  *     same tasks. `PROBE result=REFUSED code=<code> preread=<detail names the pre-read>` or
  *     `PROBE result=CHECKED`.
  *
  * Each line ends with `encoding=<sun.jnu.encoding>`. `driver` and `full` use the test-only
  * accepted set and the production bounds; `partition` and `unlisted` use no accepted set, and
  * `partition` uses the production line bound. SYNTHETIC.
  */
object ResolutionReaderProbeMain {

  def main(args: Array[String]): Unit = {
    require(args.length == 2, "usage: driver|full|partition|unlisted <runDir>")
    val runDir = Paths.get(args(1))
    // The listed tasks of the run `ResolutionRunFixture.write` makes by default, computed without
    // reading `runDir`.
    lazy val tasks = ResolutionReader.listedTasks(
      completionOf(
        defaultFiles,
        SyntheticResolutionAcceptance.StandInSha256,
        Rid,
        Snapshot,
        identity
      )
    )
    println("PROBE-START")
    System.out.flush()
    val result = args(0) match {
      case "driver" =>
        ResolutionReader.checkRun(
          runDir,
          Rid,
          Snapshot,
          SyntheticResolutionAcceptance,
          ReaderBounds.Production
        ) match {
          case Left(r) =>
            "result=REFUSED code=" + r.code.wire + " preread=" + r.detail.contains("pre-read")
          case Right(_) => "result=CHECKED"
        }
      case "full" =>
        val spark = SparkSession
          .builder()
          .appName("scholarchain-resolution-reader-probe")
          .master("local[1]")
          .config("spark.ui.enabled", "false")
          .config("spark.driver.host", "127.0.0.1")
          .config("spark.driver.bindAddress", "127.0.0.1")
          .getOrCreate()
        try
          ResolutionReader.openWith(
            spark,
            runDir,
            Rid,
            Snapshot,
            SyntheticResolutionAcceptance,
            ReaderBounds.Production
          ) match {
            case Left(r)  => "result=REFUSED code=" + r.code.wire
            case Right(v) =>
              val n = v.authorships.count() + v.counts.count() + v.derivedDecisions.count() +
                v.membership.count() + v.researchers.count() + v.reviewItems.count()
              "result=READ records=" + n
          }
        finally spark.stop()
      case "partition" =>
        val results = ResolutionReader
          .readPartition(runDir.toString, tasks, ReaderBounds.Production.maxLineBytes)
          .collect { case f: ResolutionReader.FileResult => f }
        require(results.size == tasks.size, "one result per listed task")
        val failed = results.filter(_.failure.isDefined)
        if (failed.isEmpty) "result=READ files=" + results.size
        else
          "result=REFUSED code=" + failed.map(_.failure.get.wire).min + " preread=" +
            failed.forall(_.detail.contains("pre-read"))
      case "unlisted" =>
        ResolutionReader.unlistedCheck(runDir, tasks) match {
          case Left(r) =>
            "result=REFUSED code=" + r.code.wire + " preread=" + r.detail.contains("pre-read")
          case Right(_) => "result=CHECKED"
        }
      case other => throw new IllegalArgumentException("unknown mode " + other)
    }
    println("PROBE " + result + " encoding=" + ResolutionNio.fileNameEncoding)
    System.out.flush()
    sys.exit(0)
  }
}
