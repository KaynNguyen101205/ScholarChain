package scholarchain.services.common

import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.LongAdder

import scala.jdk.CollectionConverters.*

import scholarchain.domain.WireValue

/** One JSON line per event on a sink (stdout by default). Callers pass only fields that are safe to
  * log: never an Authorization value, a token, the auth file, a raw body, the question text,
  * `RuntimeFailure.detail` or `PlanError.message` (record 002 §3).
  */
final class JsonLog(unit: String, sink: String => Unit) {
  def event(name: String, fields: (String, WireValue)*): Unit =
    sink(
      J.render(
        J.objV(
          Vector(
            "ts" -> J.str(Times.iso(System.currentTimeMillis())),
            "unit" -> J.str(unit),
            "event" -> J.str(name)
          ) ++ fields.toVector
        )
      )
    )
}

object JsonLog {
  private lazy val out = new PrintStream(System.out, true, StandardCharsets.UTF_8)

  /** One line per event on stdout, UTF-8. */
  val stdoutSink: String => Unit = line => out.println(line)
}

/** Process-local metrics in the Prometheus text format (record 002 §11). */
final class Metrics(val unit: String) {
  private val counters = new ConcurrentHashMap[String, LongAdder]()
  private val gauges = new ConcurrentHashMap[String, () => Long]()
  private val window = 1024
  private val latencies = new Array[Long](window)
  private var latencyCount = 0L
  private var latencySum = 0L

  private def key(name: String, labels: Seq[(String, String)]): String = {
    val all = ("unit" -> unit) +: labels
    name + all
      .map { case (k, v) => k + "=\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
      .mkString("{", ",", "}")
  }

  def inc(name: String, labels: (String, String)*): Unit = add(name, 1L, labels*)

  def add(name: String, n: Long, labels: (String, String)*): Unit =
    counters.computeIfAbsent(key(name, labels), _ => new LongAdder).add(n)

  def get(name: String, labels: (String, String)*): Long =
    Option(counters.get(key(name, labels))).map(_.sum()).getOrElse(0L)

  def gauge(name: String, labels: (String, String)*)(f: () => Long): Unit =
    gauges.put(key(name, labels), f)

  def observeLatency(ms: Long): Unit = synchronized {
    latencies((latencyCount % window).toInt) = ms
    latencyCount += 1
    latencySum += ms
  }

  private def quantiles: Vector[(String, Long)] = synchronized {
    val n = math.min(latencyCount, window.toLong).toInt
    val sorted = latencies.take(n).sorted
    def q(p: Double): Long =
      if (n == 0) 0L else sorted(math.min(n - 1, (p * n).ceil.toInt - 1).max(0))
    Vector("0.5" -> q(0.5), "0.95" -> q(0.95), "0.99" -> q(0.99))
  }

  def render(): String = {
    val sb = new StringBuilder
    sb.append("# Labels: every value below comes from SYNTHETIC_FIXTURE data.\n")
    sb.append(
      "p10_service_info{unit=\"" + unit + "\",dataMode=\"" + Labels.DataMode + "\",fixture=\"" +
        Labels.Fixture + "\"} 1\n"
    )
    counters.asScala.toVector.sortBy(_._1).foreach { case (k, v) =>
      sb.append(k).append(' ').append(v.sum()).append('\n')
    }
    gauges.asScala.toVector.sortBy(_._1).foreach { case (k, f) =>
      sb.append(k).append(' ').append(f()).append('\n')
    }
    val (count, sum) = synchronized((latencyCount, latencySum))
    quantiles.foreach { case (q, v) =>
      sb.append("p10_http_request_duration_ms{unit=\"" + unit + "\",quantile=\"" + q + "\"} " + v)
      sb.append('\n')
    }
    sb.append("p10_http_request_duration_ms_count{unit=\"" + unit + "\"} " + count + "\n")
    sb.append("p10_http_request_duration_ms_sum{unit=\"" + unit + "\"} " + sum + "\n")
    sb.toString
  }
}

/** A per-downstream circuit breaker (record 002 §11). Only retryable failures are reported as
  * failures. After `threshold` consecutive failures it opens for `openMs`; then it is half-open and
  * admits one trial call, whose success closes it and whose failure opens it again.
  */
final class Breaker(val name: String, threshold: Int, openMs: Long, clock: Clock) {
  private var state: Breaker.State = Breaker.State.CLOSED
  private var consecutive = 0
  private var openedAt = 0L
  private var trialInFlight = false

  /** None when the call may proceed; otherwise the wait in milliseconds until a trial. */
  def acquire(): Option[Long] = synchronized {
    state match {
      case Breaker.State.CLOSED => None
      case Breaker.State.OPEN   =>
        val elapsed = clock.millis() - openedAt
        if (elapsed >= openMs) {
          state = Breaker.State.HALF_OPEN
          trialInFlight = true
          None
        } else Some(openMs - elapsed)
      case Breaker.State.HALF_OPEN =>
        if (trialInFlight) Some(math.min(1000L, openMs))
        else {
          trialInFlight = true
          None
        }
    }
  }

  def success(): Unit = synchronized {
    consecutive = 0
    if (state == Breaker.State.HALF_OPEN) {
      state = Breaker.State.CLOSED
      trialInFlight = false
    }
  }

  def failure(): Unit = synchronized {
    state match {
      case Breaker.State.HALF_OPEN => open()
      case Breaker.State.CLOSED    =>
        consecutive += 1
        if (consecutive >= threshold) open()
      case Breaker.State.OPEN => ()
    }
  }

  /** An admitted call that ended without a verdict on the dependency (for example it expired in the
    * queue). A half-open trial slot is freed.
    */
  def neutral(): Unit = synchronized {
    if (state == Breaker.State.HALF_OPEN) trialInFlight = false
  }

  private def open(): Unit = {
    state = Breaker.State.OPEN
    openedAt = clock.millis()
    consecutive = 0
    trialInFlight = false
  }

  /** The externally visible state. OPEN turns HALF_OPEN once the open period has passed. */
  def current: Breaker.State = synchronized {
    if (state == Breaker.State.OPEN && clock.millis() - openedAt >= openMs)
      Breaker.State.HALF_OPEN
    else state
  }

  def isOpen: Boolean = current == Breaker.State.OPEN

  def gaugeValue: Long = current match {
    case Breaker.State.CLOSED    => 0L
    case Breaker.State.OPEN      => 1L
    case Breaker.State.HALF_OPEN => 2L
  }
}

object Breaker {
  enum State {
    case CLOSED, OPEN, HALF_OPEN
  }

  def retryAfterSeconds(waitMs: Long): Int = math.max(1L, (waitMs + 999L) / 1000L).toInt
}
