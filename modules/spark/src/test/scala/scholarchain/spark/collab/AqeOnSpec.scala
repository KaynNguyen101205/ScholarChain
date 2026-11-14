package scholarchain.spark.collab

import java.util.concurrent.ConcurrentLinkedQueue

import scala.collection.JavaConverters._

import org.apache.spark.scheduler.{SparkListener, SparkListenerEvent}
import org.apache.spark.sql.execution.ui.{
  SparkListenerSQLAdaptiveExecutionUpdate,
  SparkListenerSQLExecutionStart
}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._

/** CR-2 F6: the known graph under the production default, adaptive query execution ON (with
  * whole-stage code generation on), against the AQE-off run the other specs use. Results must be
  * identical, and no plan, including every AQE re-optimized final plan, may hold a broadcast.
  * SYNTHETIC core fixture w1-w6.
  */
class AqeOnSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("aqe")

  /** Every physical plan description: execution starts and AQE plan updates. */
  private final class PlanRecorder extends SparkListener {
    val starts = new ConcurrentLinkedQueue[String]()
    val adaptive = new ConcurrentLinkedQueue[String]()
    val descriptions = new ConcurrentLinkedQueue[String]()
    override def onOtherEvent(event: SparkListenerEvent): Unit =
      event match {
        case e: SparkListenerSQLExecutionStart =>
          starts.add(e.physicalPlanDescription)
          descriptions.add(e.description)
          ()
        case e: SparkListenerSQLAdaptiveExecutionUpdate =>
          adaptive.add(e.physicalPlanDescription); ()
        case _ => ()
      }
  }

  private def build(name: String): CollabResult =
    ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, KnownGraph.Core),
        KnownGraph.mappingOf(KnownGraph.Core),
        KnownGraph.config("run-00000000000000000000000000060697", dir.resolve(name).toString)
      )
    )

  private def withConf[T](pairs: (String, String)*)(body: => T): T = {
    val previous = pairs.map { case (k, _) => k -> spark.conf.getOption(k) }
    pairs.foreach { case (k, v) => spark.conf.set(k, v) }
    try body
    finally
      previous.foreach {
        case (k, Some(v)) => spark.conf.set(k, v)
        case (k, None)    => spark.conf.unset(k)
      }
  }

  private val recorder = new PlanRecorder

  private lazy val aqeOn: CollabResult = {
    spark.sparkContext.addSparkListener(recorder)
    try
      withConf("spark.sql.adaptive.enabled" -> "true", "spark.sql.codegen.wholeStage" -> "true") {
        val r = build("cp-on")
        // Materialize every table under AQE before the setting is restored.
        r.tables.foreach(t => t.frame.count())
        r
      }
    finally {
      // Listener events arrive in order: once the sentinel query's start is seen, every earlier
      // plan event has been delivered.
      val sc = spark.sparkContext
      sc.setJobDescription("aqe-on-spec-sentinel")
      try spark.range(1).count()
      finally sc.setJobDescription(null)
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (
        !recorder.descriptions.asScala.exists(_ == "aqe-on-spec-sentinel") &&
        System.nanoTime() < deadline
      ) Thread.sleep(20L)
      sc.removeSparkListener(recorder)
    }
  }

  private lazy val aqeOff: CollabResult =
    withConf("spark.sql.adaptive.enabled" -> "false")(build("cp-off"))

  test("AQE on: every invariant passes and every table equals the AQE-off run") {
    assert(aqeOn.invariantsPassed, aqeOn.invariants.filterNot(_.passed).mkString("\n"))
    assertResult(aqeOff.tables.map(_.name))(aqeOn.tables.map(_.name))
    aqeOn.tables.map(_.name).foreach { t =>
      assert(sameRows(aqeOff.table(t), aqeOn.table(t)), t + " differs between AQE on and off")
    }
    assertResult(aqeOff.counts)(aqeOn.counts)
  }

  test("AQE on: no broadcast in any initial or final adaptive plan") {
    aqeOn
    val adaptive = recorder.adaptive.asScala.toVector
    val starts = recorder.starts.asScala.toVector
    info("plans observed: " + starts.size + " executions, " + adaptive.size + " adaptive updates")
    assert(adaptive.nonEmpty, "no AQE plan update was observed: AQE was not active")
    val broadcast = (starts ++ adaptive).filter(p =>
      p.contains("BroadcastExchange") || p.contains("BroadcastHashJoin") ||
        p.contains("BroadcastNestedLoopJoin")
    )
    assert(broadcast.isEmpty, broadcast.headOption.getOrElse("").take(2000))
  }
}
