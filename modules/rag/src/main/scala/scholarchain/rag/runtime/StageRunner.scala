package scholarchain.rag.runtime

import java.util.concurrent.{
  Callable,
  ExecutionException,
  ExecutorService,
  Executors,
  ThreadFactory,
  TimeUnit,
  TimeoutException
}
import java.util.concurrent.atomic.AtomicInteger

/** Typed runtime errors. `httpStatusHint` is the HTTP status Phase 9 proposes; Phase 10 owns the
  * final mapping and the error body.
  *   - PLAN_REJECTED 422: plan bounds or unsupported constraints, checked before any retrieval
  *     (assignment line 2562, "Valid JSON with unsupported constraints or retrieval plan").
  *   - DEPENDENCY_FAILURE 502, STAGE_TIMEOUT 504 (record 002 §9).
  *   - BUNDLE_OVER_BUDGET 429 (P9-R6): the per-query context budget (record 002 §5.6, at most 64
  *     evidence items) was exceeded at EVIDENCE after a valid, supported plan ran. That is
  *     assignment line 2563, "Rate or budget limit exceeded", and line 1556 "Apply context and
  *     token budgets". The identical request exceeds the same budget again, so it is not retryable
  *     as is; the client remedy is to narrow the request (for example a lower limit).
  *   - INTERNAL_ERROR 500.
  */
enum RuntimeErrorCode(val httpStatusHint: Int) {
  case PLAN_REJECTED extends RuntimeErrorCode(422)
  case DEPENDENCY_FAILURE extends RuntimeErrorCode(502)
  case STAGE_TIMEOUT extends RuntimeErrorCode(504)
  case BUNDLE_OVER_BUDGET extends RuntimeErrorCode(429)
  case INTERNAL_ERROR extends RuntimeErrorCode(500)
}

final case class RuntimeFailure(
    code: RuntimeErrorCode,
    stage: StageName,
    detail: String,
    planError: Option[PlanError] = None
)

enum StageStatus {
  case OK, FAILED, TIMEOUT, SKIPPED, DEGRADED
}

/** One stage execution. `latencyMillis` is non-deterministic and appears only in the audit. */
final case class StageRecord(
    stage: StageName,
    status: StageStatus,
    latencyMillis: Long,
    detail: Option[String]
)

/** Runs each stage on a bounded worker pool under its configured timeout. A stage that exceeds it
  * is abandoned (its thread is interrupted and any injected hang released) and reported as
  * STAGE_TIMEOUT. Workers are daemon threads, so a stuck stage cannot keep the JVM alive.
  */
final class StageRunner(config: RuntimeConfig, faults: FaultInjector) extends AutoCloseable {
  private val counter = new AtomicInteger(0)
  private val pool: ExecutorService = Executors.newFixedThreadPool(
    math.max(1, config.stageThreads),
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, "p9-runtime-stage-" + counter.incrementAndGet())
        t.setDaemon(true)
        t
      }
    }
  )
  private val records = Vector.newBuilder[StageRecord]

  def recorded: Vector[StageRecord] = records.result()

  def skip(stage: StageName, why: String): Unit =
    records += StageRecord(stage, StageStatus.SKIPPED, 0L, Some(why))

  def note(stage: StageName, status: StageStatus, detail: String): Unit =
    records += StageRecord(stage, status, 0L, Some(detail))

  def run[A](stage: StageName)(body: => Either[RuntimeFailure, A]): Either[RuntimeFailure, A] = {
    val timeout = config.timeoutMs(stage)
    val started = System.nanoTime()
    val future = pool.submit(new Callable[Either[RuntimeFailure, A]] { def call() = body })
    val result: Either[RuntimeFailure, A] =
      try future.get(timeout, TimeUnit.MILLISECONDS)
      catch {
        case _: TimeoutException =>
          future.cancel(true)
          faults.releaseHung()
          Left(
            RuntimeFailure(
              RuntimeErrorCode.STAGE_TIMEOUT,
              stage,
              "the stage exceeded its configured timeout of " + timeout + " ms"
            )
          )
        case e: ExecutionException =>
          Left(
            RuntimeFailure(
              RuntimeErrorCode.INTERNAL_ERROR,
              stage,
              StageRunner.describe(Option(e.getCause).getOrElse(e))
            )
          )
      }
    val latency = (System.nanoTime() - started) / 1000000L
    val (status, detail) = result match {
      case Right(_) => (StageStatus.OK, None)
      case Left(f)  =>
        (
          if (f.code == RuntimeErrorCode.STAGE_TIMEOUT) StageStatus.TIMEOUT else StageStatus.FAILED,
          Some(f.code.toString)
        )
    }
    records += StageRecord(stage, status, latency, detail)
    result
  }

  /** Marks the last record of a stage as DEGRADED (semantic failure the answer continues past). */
  def degrade(stage: StageName, detail: String): Unit = {
    val all = records.result()
    records.clear()
    val i = all.lastIndexWhere(_.stage == stage)
    all.zipWithIndex.foreach { case (r, j) =>
      records += (if (j == i) r.copy(status = StageStatus.DEGRADED, detail = Some(detail)) else r)
    }
  }

  def close(): Unit = pool.shutdownNow()
}

object StageRunner {

  /** Class name and message of an unexpected exception (CR1-12). The fixture holds no secrets. */
  def describe(e: Throwable): String =
    "unexpected " + e.getClass.getName + Option(e.getMessage).map(": " + _).getOrElse("")
}

object StoreFailures {
  def toFailure(stage: StageName)(e: StoreError): RuntimeFailure =
    RuntimeFailure(RuntimeErrorCode.DEPENDENCY_FAILURE, stage, e.port.toString + ": " + e.message)
}
