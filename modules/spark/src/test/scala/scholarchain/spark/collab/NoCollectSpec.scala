package scholarchain.spark.collab

import java.util.concurrent.ConcurrentLinkedQueue

import scala.collection.JavaConverters._

import org.apache.spark.scheduler.{SparkListener, SparkListenerEvent, SparkListenerJobStart}
import org.apache.spark.sql.execution.ui.SparkListenerSQLExecutionStart
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._

object NoCollectSpec {

  /** One started job: group, result-stage call site, description, and the call-site detail lines.
    */
  final case class Job(
      group: String,
      name: String,
      description: String,
      details: String,
      executionId: String
  )

  final class JobRecorder extends SparkListener {
    val jobs = new ConcurrentLinkedQueue[Job]()
    val plans = new java.util.concurrent.ConcurrentHashMap[String, String]()

    override def onJobStart(event: SparkListenerJobStart): Unit = {
      def prop(k: String) =
        Option(event.properties).flatMap(p => Option(p.getProperty(k))).getOrElse("")
      val result = event.stageInfos.maxBy(_.stageId)
      jobs.add(
        Job(
          prop("spark.jobGroup.id"),
          result.name,
          prop("spark.job.description"),
          result.details.split("\n").take(12).mkString(" | "),
          prop("spark.sql.execution.id")
        )
      )
      ()
    }

    /** The physical plan of every SQL execution, by execution ID. */
    override def onOtherEvent(event: SparkListenerEvent): Unit =
      event match {
        case e: SparkListenerSQLExecutionStart =>
          plans.put(e.executionId.toString, e.physicalPlanDescription)
          ()
        case _ => ()
      }

    def all: Vector[Job] = jobs.asScala.toVector
    def inGroup(group: String): Vector[String] = all.filter(_.group == group).map(_.name)
  }
}

/** Production graph paths collect nothing to the driver except count() and the small per-file
  * digest list. Every job of a build plus a write is recorded by a listener; a positive control in
  * another group proves that a collect is seen.
  */
class NoCollectSpec extends AnyFunSuite with LocalSparkSuite {
  import NoCollectSpec._

  private val Control = "scholarchain.collab-graph-spec.control"

  /** Result-stage call sites that return data to the driver. */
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
    "tail at "
  )

  test("a build and write run only count, checkpoint and write jobs; two digest collects") {
    val dir = freshDir("nocollect")
    val recorder = new JobRecorder
    val sc = spark.sparkContext
    sc.addSparkListener(recorder)
    try {
      val result = ok(
        CollabGraph.build(
          spark,
          KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7),
          KnownGraph.mappingOf(KnownGraph.Core :+ KnownGraph.W7),
          KnownGraph.config("run-00000000000000000000000000060650", dir.resolve("cp").toString)
        )
      )
      val written =
        ok(CollabOutputs.write(spark, result, hadoopPath(dir.resolve("out")), Vector.empty))
      assertResult("COMPLETE")(written.status)

      sc.setJobGroup(Control, "positive control", interruptOnCancel = false)
      try assertResult(Vector(1, 2, 3, 4))(sc.parallelize(1 to 4, 2).collect().toVector)
      finally sc.clearJobGroup()
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (recorder.inGroup(Control).isEmpty && System.nanoTime() < deadline) Thread.sleep(20L)
      val control = recorder.inGroup(Control)
      assert(
        control.nonEmpty && control.forall(_.startsWith("collect at ")),
        control.mkString("\n")
      )

      val graphJobs = recorder.inGroup(CollabGraph.JobGroupId)
      val digestJobs = recorder.inGroup(CollabOutputs.DigestJobGroupId)
      info("graph jobs: " + graphJobs.size + "; digest jobs: " + digestJobs.size)
      graphJobs.map(_.takeWhile(_ != ':')).groupBy(identity).toVector.sortBy(_._1).foreach {
        case (site, n) => info("graph call site " + site + " x" + n.size)
      }
      val known = Vector("count at ", "checkpoint at ", "parquet at ")
      recorder.all
        .filter(j => j.group == CollabGraph.JobGroupId && !known.exists(j.name.startsWith))
        .foreach(j =>
          info("other graph job: " + j.name + " / " + j.description + " / " + j.details)
        )
      // A job started from a captured thread (SQLExecution.withThreadLocalCaptured) belongs to a
      // query whose physical plan is recorded: report what the plan holds, and refuse any
      // broadcast exchange, which would collect a join side to the driver.
      val graphExecutions = recorder.all
        .filter(_.group == CollabGraph.JobGroupId)
        .map(_.executionId)
        .filter(_.nonEmpty)
        .distinct
      val withBroadcast = graphExecutions.filter { id =>
        Option(recorder.plans.get(id)).exists(_.contains("BroadcastExchange"))
      }
      recorder.all
        .filter(j =>
          j.group == CollabGraph.JobGroupId && j.name.contains("withThreadLocalCaptured")
        )
        .foreach { j =>
          val plan = Option(recorder.plans.get(j.executionId)).getOrElse("")
          val lines = plan.split("\n").toVector
          val marks = lines.take(3) ++ lines
            .filter(l =>
              l.contains("Subquery") || l.contains("Broadcast") || l.contains("Union") ||
                l.contains("Generate") || l.contains("LocalTableScan")
            )
            .take(8)
          info("captured-thread job, execution " + j.executionId + ": " + marks.mkString(" | "))
        }
      assert(withBroadcast.isEmpty, "graph executions with a broadcast exchange: " + withBroadcast)
      val withSubquery = graphExecutions.filter { id =>
        Option(recorder.plans.get(id)).exists(_.contains("Subquery"))
      }
      assert(withSubquery.isEmpty, "graph executions with a scalar subquery: " + withSubquery)
      val captured = graphJobs.filter(_.contains("withThreadLocalCaptured"))
      assert(captured.isEmpty, "captured-thread jobs: " + captured.mkString("\n"))
      val collecting = graphJobs.filter(name => Collecting.exists(name.startsWith))
      assert(collecting.isEmpty, collecting.mkString("\n"))
      assert(graphJobs.nonEmpty)
      // Two digest passes (before and after the verified readback, record 23 P1).
      assertResult(2)(digestJobs.size)
      assert(
        digestJobs.forall(_.startsWith("collect at CollabOutputs.scala:")),
        digestJobs.mkString("\n")
      )
      val others = recorder.all
        .map(j => (j.group, j.name))
        .filterNot { case (g, _) =>
          g == CollabGraph.JobGroupId || g == CollabOutputs.DigestJobGroupId || g == Control
        }
      assert(others.isEmpty, "jobs outside the graph groups: " + others.mkString("\n"))
    } finally sc.removeSparkListener(recorder)
  }
}
