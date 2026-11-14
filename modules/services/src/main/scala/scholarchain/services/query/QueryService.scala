package scholarchain.services.query

import java.util.concurrent.{
  CompletableFuture,
  LinkedBlockingQueue,
  ScheduledThreadPoolExecutor,
  ThreadFactory,
  ThreadPoolExecutor,
  TimeUnit,
  TimeoutException
}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger, AtomicReference}

import scala.util.control.NonFatal

import scholarchain.domain.{AnswerResponse, EvidenceItem, WireValue}
import scholarchain.rag.runtime.{RuntimeResult, StageStatus, TraceJson}
import scholarchain.services.common.*

/** What the worker hands back to a waiting synchronous request: the response to send, and whether
  * its outcome is stored under the idempotency key (R7(a), S11, U4).
  */
final case class FinalResponse(
    status: Int,
    body: Array[Byte],
    headers: Vector[(String, String)],
    store: Boolean,
    errorCode: Option[String]
)

/** The query application service: idempotency, admission, the P9 run with retries, deadlines,
  * persistence and the response (record 002 §5, §6, T1, T3, U1-U4, V1, V5). Routes only parse and
  * authorize before calling [[submit]].
  */
final class QueryService(
    cfg: QueryConfig,
    factory: RuntimeFactory,
    val store: GuardedRecordStore,
    val runtimeBreaker: Breaker,
    val idem: IdempotencyStore,
    metrics: Metrics,
    log: JsonLog,
    clock: Clock,
    hooks: QueryHooks = QueryHooks.none
) {
  val jobs: JobStore =
    new JobStore(cfg.jobTtlSeconds * 1000L, cfg.jobMaxEntries, clock, idem.evictJob)

  private val workerCounter = new AtomicInteger(0)

  /** S3: a dedicated fixed pool of platform threads. Its queue is bounded by admission (step 7). */
  private val workers = new ThreadPoolExecutor(
    cfg.workers,
    cfg.workers,
    0L,
    TimeUnit.MILLISECONDS,
    new LinkedBlockingQueue[Runnable](),
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, "query-api-runtime-worker-" + workerCounter.incrementAndGet())
        t.setDaemon(true)
        t
      }
    }
  )
  private val timer = new ScheduledThreadPoolExecutor(
    1,
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, "query-api-deadline-timer")
        t.setDaemon(true)
        t
      }
    }
  )
  timer.setRemoveOnCancelPolicy(true)

  /** Executions whose deadline is still armed. The sweeper reads the injectable clock, so tests
    * drive deadlines with a manual clock instead of wall-clock sleeps (I-o).
    */
  private val armed = java.util.concurrent.ConcurrentHashMap.newKeySet[Execution]()
  timer.scheduleWithFixedDelay((() => sweep()): Runnable, 10L, 10L, TimeUnit.MILLISECONDS)

  private def sweep(): Unit =
    try {
      val now = clock.nanos()
      armed.forEach { ex =>
        if (now - ex.deadlineNanos >= 0L && armed.remove(ex))
          try fireDeadline(ex)
          catch {
            case NonFatal(e) =>
              // I-5: never lose a deadline. Keep it armed while its transition is still open.
              log.event(
                "deadline_fire_failed",
                "queryId" -> J.str(ex.queryId),
                "exceptionClass" -> J.str(e.getClass.getName)
              )
              val st = ex.state.get
              if (st == ExecState.QUEUED || st == ExecState.RUNNING) armed.add(ex)
          }
      }
    } catch { case NonFatal(_) => () }

  private val pending = new AtomicInteger(0)
  private val running = new AtomicInteger(0)

  metrics.gauge("p10_jobs_queued")(() => math.max(0, pending.get - running.get).toLong)
  metrics.gauge("p10_jobs_running")(() => running.get.toLong)
  metrics.gauge("p10_breaker_state", "breaker" -> "runtime")(() => runtimeBreaker.gaugeValue)
  metrics.gauge("p10_breaker_state", "breaker" -> "recordStore")(() => store.breaker.gaugeValue)

  def shutdown(): Unit = {
    // Normal shutdown never interrupts a running P9 worker (S3).
    workers.shutdown()
    timer.shutdown()
    store.shutdown()
  }

  private enum ExecState {
    case QUEUED, RUNNING, COMPLETED, ABANDONED, EXPIRED_QUEUED
  }

  private final class Execution(
      val queryId: String,
      val principal: String,
      val ids: RequestIds,
      val q: ValidQuery,
      val fingerprint: String,
      val idempotencyKeyPresent: Boolean,
      val createdAtMillis: Long,
      val deadlineNanos: Long,
      val jobId: Option[String]
  ) {
    val state = new AtomicReference[ExecState](ExecState.QUEUED)
    val client = new CompletableFuture[FinalResponse]()
    val released = new AtomicBoolean(false)
    @volatile var attempts: Int = 0
    @volatile var task: Runnable = null
    def asynchronous: Boolean = jobId.nonEmpty
    def ctx: CallContext = CallContext(ids.traceId, ids.requestId)
  }

  private def admit(): Boolean =
    if (pending.incrementAndGet() > cfg.maxPendingJobs) {
      pending.decrementAndGet()
      false
    } else true

  private def releasePending(ex: Execution): Unit =
    if (ex.released.compareAndSet(false, true)) pending.decrementAndGet()

  private def errorResponse(e: ApiError, ids: RequestIds, store: Boolean): FinalResponse =
    FinalResponse(e.status, J.bytes(e.body(ids)), e.headers, store, Some(e.code))

  // ---------------------------------------------------------------- submission (T1 steps 3-11)

  /** Runs T1 steps 3 to 11 for a request that passed steps 1 and 2. */
  def submit(
      principal: Principal,
      q: ValidQuery,
      key: Option[String],
      ids: RequestIds,
      receivedNanos: Long
  ): HttpResponse = {
    val fingerprint = q.fingerprint
    // Step 3: atomic reservation, replay or refusal.
    val reservation: Option[Reservation] = key match {
      case None    => None
      case Some(k) =>
        idem.reserve(principal.name, k, fingerprint) match {
          case IdemDecision.Reserved(t) => Some(t)
          case IdemDecision.Replay(o)   =>
            metrics.inc("p10_idempotency_replays_total")
            return HttpResponse(
              o.status,
              o.body,
              o.headers ++ Vector(
                "Idempotency-Replayed" -> "true",
                "Idempotency-Original-Trace-Id" -> o.originalTraceId
              ),
              o.errorCode // I-10: the replayed error code appears in the request log line
            )
          case IdemDecision.InProgress =>
            return HttpResponse.error(ApiError.inProgress, ids)
          case IdemDecision.KeyReused =>
            metrics.inc("p10_idempotency_conflicts_total")
            return HttpResponse.error(ApiError.keyReused, ids)
          case IdemDecision.Full(s) =>
            return HttpResponse.error(ApiError.idempotencyStoreFull(s), ids)
        }
    }
    var settled = false
    // I-p: the outcome is stored (or the reservation released) before the response is returned to
    // the server, which writes its bytes only afterwards.
    def finish(fr: FinalResponse, jobId: Option[String]): HttpResponse = {
      reservation.foreach { t =>
        if (fr.store)
          idem.complete(
            t,
            StoredOutcome(fr.status, fr.body, fr.headers, ids.traceId, jobId, fr.errorCode)
          )
        else idem.release(t)
      }
      settled = true
      HttpResponse(fr.status, fr.body, fr.headers, fr.errorCode)
    }
    try
      q.firstUnsupported match {
        case Some(f) =>
          // Step 4: known-but-unsupported fields (stored outcome, no query ID).
          finish(errorResponse(ApiError.unsupportedConstraint(f), ids, store = true), None)
        case None =>
          // Step 5: the only point where a query ID is created.
          val queryId = IdGen.queryId()
          runtimeBreaker.acquire() match {
            case Some(wait) =>
              // Step 6: runtime breaker open.
              val e =
                ApiError.dependencyUnavailable(Breaker.retryAfterSeconds(wait)).withQueryId(queryId)
              finish(errorResponse(e, ids, store = false), None)
            case None if !admit() =>
              // Step 7: queue admission.
              runtimeBreaker.neutral()
              metrics.inc("p10_queue_full_total")
              finish(errorResponse(ApiError.queueFull.withQueryId(queryId), ids, false), None)
            case None =>
              if (q.asynchronous)
                submitAsync(principal, q, fingerprint, key.nonEmpty, ids, queryId, finish)
              else
                submitSync(
                  principal,
                  q,
                  fingerprint,
                  key.nonEmpty,
                  ids,
                  queryId,
                  receivedNanos,
                  finish
                )
          }
      }
    finally if (!settled) reservation.foreach(idem.release)
  }

  private def submitAsync(
      principal: Principal,
      q: ValidQuery,
      fingerprint: String,
      keyPresent: Boolean,
      ids: RequestIds,
      queryId: String,
      finish: (FinalResponse, Option[String]) => HttpResponse
  ): HttpResponse = {
    val jobId = IdGen.jobId()
    val now = clock.millis()
    val job = Job(
      jobId,
      queryId,
      principal.name,
      now,
      now,
      None,
      None,
      JobState.QUEUED,
      JobStage.QUEUED,
      None,
      0,
      None,
      None
    )
    val ex = new Execution(
      queryId,
      principal.name,
      ids,
      q,
      fingerprint,
      keyPresent,
      now,
      clock.nanos() + cfg.jobDeadlineMs * 1000000L,
      Some(jobId)
    )
    if (!jobs.create(job)) {
      releasePending(ex)
      runtimeBreaker.neutral()
      metrics.inc("p10_queue_full_total")
      return finish(errorResponse(ApiError.queueFull.withQueryId(queryId), ids, false), None)
    }
    enqueue(ex)
    val statusUrl = "/v1/jobs/" + jobId
    val body = J.obj(
      "schemaVersion" -> J.str("p10-job-accepted-v1"),
      "queryId" -> J.str(queryId),
      "mode" -> J.str("asynchronous"),
      "jobId" -> J.str(jobId),
      "status" -> J.str("QUEUED"),
      "statusUrl" -> J.str(statusUrl),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture)
    )
    finish(
      FinalResponse(202, J.bytes(body), Vector("Location" -> statusUrl), true, None),
      Some(jobId)
    )
  }

  private def submitSync(
      principal: Principal,
      q: ValidQuery,
      fingerprint: String,
      keyPresent: Boolean,
      ids: RequestIds,
      queryId: String,
      receivedNanos: Long,
      finish: (FinalResponse, Option[String]) => HttpResponse
  ): HttpResponse = {
    val ex = new Execution(
      queryId,
      principal.name,
      ids,
      q,
      fingerprint,
      keyPresent,
      clock.millis(),
      // The deadline runs from receipt: the time already spent since receipt is carried over.
      clock.nanos() - (System.nanoTime() - receivedNanos) + cfg.syncDeadlineMs * 1000000L,
      None
    )
    enqueue(ex)
    // The sweeper completes `client` with a 504 when ABANDONED or EXPIRED_QUEUED wins; after
    // COMPLETED the worker completes it after steps 10-11. The bound below is a safety net only.
    val safety = cfg.syncDeadlineMs + cfg.storeTimeoutMs * 2L + 10000L
    val fr =
      try ex.client.get(safety, TimeUnit.MILLISECONDS)
      catch {
        case _: TimeoutException =>
          errorResponse(ApiError.internal.withQueryId(ex.queryId), ex.ids, store = false)
      }
    finish(fr, None)
  }

  private def enqueue(ex: Execution): Unit = {
    val task: Runnable = () => work(ex)
    ex.task = task
    armed.add(ex)
    workers.execute(task)
  }

  private def fireDeadline(ex: Execution): Unit =
    if (ex.asynchronous) onJobDeadline(ex) else onSyncDeadline(ex)

  /** V1: the deadline fired after COMPLETED won; it has no effect. Logged for observability. */
  private def deadlineAfterCompletion(ex: Execution): Unit =
    log.event(
      "deadline_after_completion",
      "queryId" -> J.str(ex.queryId),
      "traceId" -> J.str(ex.ids.traceId),
      "requestId" -> J.str(ex.ids.requestId)
    )

  // ------------------------------------------------------------------------------ deadlines

  /** U1 (a)/(b) and V1 for the synchronous path. */
  private def onSyncDeadline(ex: Execution): Unit = {
    val e = ApiError.workflowTimeout.withQueryId(ex.queryId)
    if (ex.state.compareAndSet(ExecState.QUEUED, ExecState.EXPIRED_QUEUED)) {
      workers.remove(ex.task)
      releasePending(ex)
      runtimeBreaker.neutral()
      metrics.inc("p10_sync_expired_queued_total")
      metrics.inc("p10_timeouts_total", "kind" -> "workflow")
      ex.client.complete(errorResponse(e, ex.ids, store = false))
    } else if (ex.state.compareAndSet(ExecState.RUNNING, ExecState.ABANDONED)) {
      metrics.inc("p10_sync_abandoned_total")
      metrics.inc("p10_timeouts_total", "kind" -> "workflow")
      log.event(
        "sync_deadline_abandoned",
        "queryId" -> J.str(ex.queryId),
        "traceId" -> J.str(ex.ids.traceId),
        "requestId" -> J.str(ex.ids.requestId)
      )
      ex.client.complete(errorResponse(e, ex.ids, store = false))
    } else if (ex.state.get == ExecState.COMPLETED) deadlineAfterCompletion(ex)
  }

  /** T3 for the asynchronous path. */
  private def onJobDeadline(ex: Execution): Unit = {
    val jobId = ex.jobId.get
    if (ex.state.compareAndSet(ExecState.QUEUED, ExecState.EXPIRED_QUEUED)) {
      workers.remove(ex.task)
      releasePending(ex)
      runtimeBreaker.neutral()
      metrics.inc("p10_job_expired_queued_total")
      metrics.inc("p10_timeouts_total", "kind" -> "workflow")
      jobs.update(jobId)((j, now) =>
        j.copy(
          state = JobState.FAILED,
          stage = JobStage.DONE,
          completedAt = Some(now),
          attempts = 0,
          error = Some(ApiError.workflowTimeout)
        )
      )
    } else if (ex.state.compareAndSet(ExecState.RUNNING, ExecState.ABANDONED)) {
      metrics.inc("p10_job_abandoned_total")
      metrics.inc("p10_timeouts_total", "kind" -> "workflow")
      jobs.update(jobId)((j, now) =>
        j.copy(
          state = JobState.FAILED,
          stage = JobStage.DONE,
          completedAt = Some(now),
          error = Some(ApiError.workflowTimeout)
        )
      )
    } else if (ex.state.get == ExecState.COMPLETED) deadlineAfterCompletion(ex)
  }

  // ---------------------------------------------------------------------------- the worker

  private def work(ex: Execution): Unit = {
    if (!ex.state.compareAndSet(ExecState.QUEUED, ExecState.RUNNING)) {
      releasePending(ex)
      armed.remove(ex)
      return
    }
    running.incrementAndGet()
    hooks.afterRunningCas(ex.queryId)
    ex.jobId.foreach(id =>
      jobs.update(id)((j, now) =>
        j.copy(state = JobState.RUNNING, stage = JobStage.RUNTIME, startedAt = Some(now))
      )
    )
    try {
      val result = runWithRetries(ex)
      result.failure match {
        case Some(f) if P9Mapping.retryableRuntime(f) => runtimeBreaker.failure()
        case _                                        => runtimeBreaker.success()
      }
      if (ex.state.compareAndSet(ExecState.RUNNING, ExecState.COMPLETED)) completed(ex, result)
      else lateAfterAbandon(ex, result)
    } catch {
      case _: InterruptedException => serviceFailure(ex, "InterruptedException")
      case NonFatal(e)             => serviceFailure(ex, e.getClass.getName)
    } finally {
      running.decrementAndGet()
      releasePending(ex)
      armed.remove(ex)
    }
  }

  /** §5.6: retries only DEPENDENCY_FAILURE and STAGE_TIMEOUT, at most `maxRetries`, with backoff
    * 100 ms x 2^n capped at 1 s, and only while the remaining deadline exceeds the backoff. No
    * retry starts after the deadline has fired (T3).
    */
  private def runWithRetries(ex: Execution): RuntimeResult = {
    val request = ex.q.planRequest(ex.queryId)
    var attempt = 0
    var result: RuntimeResult = null
    var again = true
    while (again) {
      attempt += 1
      ex.attempts = attempt
      ex.jobId.foreach(id => jobs.update(id)((j, _) => j.copy(attempts = attempt)))
      metrics.inc("p10_p9_runs_total")
      result = factory.newRun().run(request)
      again = false
      result.failure.foreach { f =>
        if (
          P9Mapping.retryableRuntime(f) && attempt <= cfg.maxRetries &&
          ex.state.get == ExecState.RUNNING
        ) {
          val backoff = math.min(100L << (attempt - 1), 1000L)
          val remainingMs = (ex.deadlineNanos - clock.nanos()) / 1000000L
          if (remainingMs > backoff) {
            Thread.sleep(backoff)
            if (ex.state.get == ExecState.RUNNING) {
              metrics.inc("p10_p9_retries_total")
              again = true
            }
          }
        }
      }
    }
    result
  }

  private def lastRuntimeStage(r: RuntimeResult): Option[String] =
    r.audit.stages.filter(_.status != StageStatus.SKIPPED).lastOption.map(_.stage.toString)

  private def recordFor(
      ex: Execution,
      result: RuntimeResult,
      error: Option[ApiError],
      abandonedSync: Boolean,
      abandonedJob: Boolean
  ): WireValue = {
    val records = result.evidence.toVector.flatMap(_.records)
    J.obj(
      "schemaVersion" -> J.str(QueryRecordSchema.Version),
      "queryId" -> J.str(ex.queryId),
      "principal" -> J.str(ex.principal),
      "originTraceId" -> J.str(ex.ids.traceId),
      "requestId" -> J.str(ex.ids.requestId),
      "fingerprint" -> J.str(ex.fingerprint),
      "mode" -> J.str(if (ex.asynchronous) "asynchronous" else "synchronous"),
      "jobId" -> J.optStr(ex.jobId),
      "createdAt" -> J.str(Times.iso(ex.createdAtMillis)),
      "completedAt" -> J.str(Times.iso(clock.millis())),
      "attempts" -> J.int(ex.attempts),
      "idempotencyKeyPresent" -> J.bool(ex.idempotencyKeyPresent),
      "abandonedBySyncDeadline" -> J.bool(abandonedSync),
      "abandonedByJobDeadline" -> J.bool(abandonedJob),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture),
      "lastRuntimeStage" -> J.optStr(lastRuntimeStage(result)),
      "error" -> error.fold(J.nul)(e =>
        J.obj(
          "error" -> J.str(e.code),
          "retryable" -> J.bool(e.retryable),
          "httpStatus" -> J.int(e.status)
        )
      ),
      "answer" -> result.answer.fold(J.nul)(a => AnswerResponse.toWire(a)),
      "abstentionReason" -> J.optStr(result.abstentionReason.map(_.toString)),
      "evidence" -> J.arr(records.map { r =>
        J.obj(
          "item" -> EvidenceItem.toWire(r.item),
          "quarantined" -> J.bool(r.quarantined),
          "record" -> TraceJson.record(r)
        )
      }),
      "audit" -> TraceJson.audit(result.audit)
    )
  }

  private def evidenceIds(result: RuntimeResult): Vector[String] =
    result.evidence.toVector.flatMap(_.records.map(_.id))

  /** The §5.2 body. `answer` is the core codec's wire form with no service rewrite. */
  private def responseBody(ex: Execution, result: RuntimeResult): WireValue = {
    val records = result.evidence.toVector.flatMap(_.records)
    J.objV(
      Vector(
        "schemaVersion" -> J.str("p10-query-response-v1"),
        "queryId" -> J.str(ex.queryId),
        "mode" -> J.str(if (ex.asynchronous) "asynchronous" else "synchronous")
      ) ++ ex.jobId.map(id => "jobId" -> J.str(id)).toVector ++ Vector(
        "dataMode" -> J.str(Labels.DataMode),
        "fixture" -> J.str(Labels.Fixture),
        "answer" -> AnswerResponse.toWire(result.answer.get),
        "abstentionReason" -> J.optStr(result.abstentionReason.map(_.toString))
      ) ++ Option
        .when(ex.q.includeEvidence)(
          "evidence" -> J.arr(records.map { r =>
            J.objV(
              EvidenceView.itemFields(
                EvidenceItem.toWire(r.item),
                r.kind.toString,
                r.quarantined,
                r.quarantineMarkers,
                ex.q.includeScores
              )
            )
          })
        )
        .toVector ++ Vector(
        "links" -> J.obj(
          "explain" -> J.str("/v1/explain/" + ex.queryId),
          "evidence" -> J.str("/v1/evidence/{evidenceId}")
        )
      )
    )
  }

  private def observe(result: RuntimeResult): Unit = {
    if (result.answer.exists(_.abstained)) metrics.inc("p10_abstentions_total")
    result.audit.candidates.foreach(c =>
      metrics.inc("p10_claim_verification_total", "status" -> c.status.wire)
    )
    val size = result.evidence.map(_.records.size).getOrElse(0)
    metrics.add("p10_evidence_bundle_items_sum", size.toLong)
    metrics.inc("p10_evidence_bundle_items_count")
    result.failure.foreach(f =>
      log.event(
        "runtime_failure",
        "runtimeCode" -> J.str(f.code.toString),
        "stage" -> J.str(f.stage.toString),
        "planErrorCode" -> J.optStr(f.planError.map(_.code.toString))
      )
    )
  }

  /** Steps 10 and 11 after COMPLETED won (V1, U2, U4, V3). */
  private def completed(ex: Execution, result: RuntimeResult): Unit = {
    ex.jobId.foreach(id => jobs.update(id)((j, _) => j.copy(stage = JobStage.PERSIST)))
    val p9Error = result.failure.map(f => P9Mapping.toApiError(f, ex.queryId))
    val record = recordFor(ex, result, p9Error, abandonedSync = false, abandonedJob = false)
    observe(result)
    val stepTen: Option[ApiError] =
      store.put(ex.queryId, J.bytes(record), evidenceIds(result), ex.ctx) match {
        case StoreOutcome.Ok(PutResult.Committed) => None
        case StoreOutcome.Ok(PutResult.Conflict)  => Some(ApiError.internal)
        case StoreOutcome.Ok(_)                   => Some(ApiError.storeTimeout)
        case other                                => Some(store.errorFor(other))
      }
    val last = lastRuntimeStage(result)
    stepTen match {
      case Some(e0) =>
        val e = e0.withQueryId(ex.queryId)
        log.event(
          "persist_failed",
          "queryId" -> J.str(ex.queryId),
          "error" -> J.str(e.code),
          "traceId" -> J.str(ex.ids.traceId),
          "requestId" -> J.str(ex.ids.requestId)
        )
        ex.jobId match {
          case Some(id) => failJob(id, e, last)
          case None     => ex.client.complete(errorResponse(e, ex.ids, store = false))
        }
      case None =>
        (ex.jobId, p9Error) match {
          case (Some(id), Some(e)) => failJob(id, e, last)
          case (Some(id), None)    =>
            val body = J.bytes(responseBody(ex, result))
            if (body.length > cfg.common.maxResponseBytes) {
              log.event("response_over_bound", "queryId" -> J.str(ex.queryId))
              failJob(id, ApiError.internal.withQueryId(ex.queryId), last)
            } else
              jobs.update(id)((j, now) =>
                j.copy(
                  state = JobState.SUCCEEDED,
                  stage = JobStage.DONE,
                  completedAt = Some(now),
                  lastRuntimeStage = last,
                  result = Some(body)
                )
              )
          case (None, Some(e)) =>
            // Stored: UNSUPPORTED_PLAN, INVALID_QUERY_ID, CONTEXT_BUDGET_EXCEEDED, INTERNAL_ERROR.
            // Released: DOWNSTREAM_FAILURE, DOWNSTREAM_TIMEOUT (retryable).
            ex.client.complete(errorResponse(e, ex.ids, store = !e.retryable))
          case (None, None) =>
            val body = J.bytes(responseBody(ex, result))
            if (body.length > cfg.common.maxResponseBytes) {
              log.event("response_over_bound", "queryId" -> J.str(ex.queryId))
              ex.client.complete(
                errorResponse(ApiError.internal.withQueryId(ex.queryId), ex.ids, store = true)
              )
            } else ex.client.complete(FinalResponse(200, body, Vector.empty, true, None))
        }
    }
  }

  private def failJob(jobId: String, e: ApiError, last: Option[String]): Unit =
    jobs.update(jobId)((j, now) =>
      j.copy(
        state = JobState.FAILED,
        stage = JobStage.DONE,
        completedAt = Some(now),
        lastRuntimeStage = last,
        error = Some(e)
      )
    )

  /** A run that completed after ABANDONED won: persisted with its flag; a persistence failure is
    * logged and counted only, and the job error stays WORKFLOW_TIMEOUT (I-n).
    */
  private def lateAfterAbandon(ex: Execution, result: RuntimeResult): Unit = {
    val p9Error = result.failure.map(f => P9Mapping.toApiError(f, ex.queryId))
    val record = recordFor(
      ex,
      result,
      p9Error,
      abandonedSync = !ex.asynchronous,
      abandonedJob = ex.asynchronous
    )
    observe(result)
    store.put(ex.queryId, J.bytes(record), evidenceIds(result), ex.ctx) match {
      case StoreOutcome.Ok(PutResult.Committed) =>
        log.event(
          "late_record_persisted",
          "queryId" -> J.str(ex.queryId),
          "traceId" -> J.str(ex.ids.traceId)
        )
      case other =>
        metrics.inc("p10_late_persist_failures_total")
        log.event(
          "late_persist_failed",
          "queryId" -> J.str(ex.queryId),
          "outcome" -> J.str(other.toString.takeWhile(_ != '(')),
          "traceId" -> J.str(ex.ids.traceId)
        )
    }
  }

  /** S3: an exception out of `run()` (for example an interrupt at shutdown) is a service-level
    * failure: no query record, the job FAILED INTERNAL_ERROR, the event logged.
    */
  private def serviceFailure(ex: Execution, what: String): Unit = {
    runtimeBreaker.neutral()
    log.event(
      "service_failure",
      "queryId" -> J.str(ex.queryId),
      "exceptionClass" -> J.str(what),
      "traceId" -> J.str(ex.ids.traceId)
    )
    if (
      ex.state.compareAndSet(ExecState.RUNNING, ExecState.COMPLETED) ||
      ex.state.get == ExecState.COMPLETED
    ) {
      val e = ApiError.internal.withQueryId(ex.queryId)
      ex.jobId match {
        case Some(id) => failJob(id, e, None)
        case None     => ex.client.complete(errorResponse(e, ex.ids, store = false))
      }
    }
  }

  // --------------------------------------------------------------------------- job reads

  private def visibleJob(principal: Principal, jobId: String): Either[ApiError, Job] =
    if (!jobId.matches(IdGen.JobIdPattern)) Left(ApiError.invalidId("INVALID_JOB_ID"))
    else
      jobs.get(jobId).filter(j => j.principal == principal.name || principal.auditAll) match {
        case Some(j) => Right(j)
        case None    => Left(ApiError.notFound("JOB_NOT_FOUND"))
      }

  def jobStatus(principal: Principal, jobId: String): Either[ApiError, WireValue] =
    visibleJob(principal, jobId).map(_.statusJson)

  def jobResult(principal: Principal, jobId: String): Either[ApiError, Array[Byte]] =
    visibleJob(principal, jobId).flatMap { j =>
      j.state match {
        case JobState.SUCCEEDED => j.result.toRight(ApiError.internal)
        case JobState.FAILED    =>
          val e = j.error.getOrElse(ApiError.internal)
          Left(ApiError.jobFailed(e.code, e.retryable))
        case _ => Left(ApiError.jobNotComplete)
      }
    }
}

object QueryRecordSchema {
  val Version: String = "p10-query-record-v1"
}
