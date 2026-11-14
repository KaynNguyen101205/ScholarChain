package scholarchain.services.query

import scala.collection.mutable

import scholarchain.domain.WireValue
import scholarchain.services.common.{ApiError, Clock, J, Labels, Times}

enum JobState {
  case QUEUED, RUNNING, SUCCEEDED, FAILED
}

/** The service stage only (IR-P10-2): P9 exposes no progress callback. */
enum JobStage {
  case QUEUED, RUNTIME, PERSIST, DONE
}

/** One asynchronous job (record 002 §5.4, T3, U2). */
final case class Job(
    jobId: String,
    queryId: String,
    principal: String,
    createdAt: Long,
    updatedAt: Long,
    startedAt: Option[Long],
    completedAt: Option[Long],
    state: JobState,
    stage: JobStage,
    lastRuntimeStage: Option[String],
    attempts: Int,
    error: Option[ApiError],
    result: Option[Array[Byte]]
) {
  def terminal: Boolean = state == JobState.SUCCEEDED || state == JobState.FAILED

  def statusJson: WireValue =
    J.obj(
      "schemaVersion" -> J.str("p10-job-status-v1"),
      "jobId" -> J.str(jobId),
      "queryId" -> J.str(queryId),
      "state" -> J.str(state.toString),
      "stage" -> J.str(stage.toString),
      "lastRuntimeStage" -> J.optStr(lastRuntimeStage),
      "createdAt" -> J.str(Times.iso(createdAt)),
      "updatedAt" -> J.str(Times.iso(updatedAt)),
      "startedAt" -> J.optStr(startedAt.map(Times.iso)),
      "completedAt" -> J.optStr(completedAt.map(Times.iso)),
      "attempts" -> J.int(attempts),
      "resultUrl" -> J.optStr(
        Option.when(state == JobState.SUCCEEDED)("/v1/jobs/" + jobId + "/result")
      ),
      "error" -> error.fold(J.nul)(_.jobError),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture)
    )
}

/** Process-local jobs (record 002 §6.3 limits, R7(c)). Terminal jobs expire `ttlMillis` after
  * completion; non-terminal jobs are never evicted. Evicting a job calls `onEvict`, which removes
  * its idempotency entries.
  */
final class JobStore(ttlMillis: Long, maxEntries: Int, clock: Clock, onEvict: String => Unit) {
  private val jobs = mutable.LinkedHashMap.empty[String, Job]

  private def evict(ids: Iterable[String]): Unit = ids.toVector.foreach { id =>
    jobs.remove(id)
    onEvict(id)
  }

  private def evictExpired(now: Long): Unit =
    evict(jobs.collect {
      case (id, j) if j.terminal && j.completedAt.exists(_ + ttlMillis <= now) => id
    })

  /** Adds a job, evicting expired jobs and then the oldest terminal job when full. False when the
    * store is full of live jobs.
    */
  def create(job: Job): Boolean = synchronized {
    evictExpired(clock.millis())
    if (jobs.size >= maxEntries)
      jobs.find(_._2.terminal).foreach { case (id, _) => evict(Vector(id)) }
    if (jobs.size >= maxEntries) false
    else {
      jobs.put(job.jobId, job)
      true
    }
  }

  def get(jobId: String): Option[Job] = synchronized {
    evictExpired(clock.millis())
    jobs.get(jobId)
  }

  /** Applies `f` to a job; `updatedAt` never decreases. F1: a terminal job (SUCCEEDED or FAILED) is
    * final: no update applies to it, so a late worker write can never move a job that the deadline
    * already FAILED back to RUNNING, and terminal jobs stay evictable.
    */
  def update(jobId: String)(f: (Job, Long) => Job): Option[Job] = synchronized {
    jobs.get(jobId).map { j =>
      if (j.terminal) j
      else {
        val now = math.max(clock.millis(), j.updatedAt)
        val next = f(j, now).copy(updatedAt = now)
        jobs.put(jobId, next)
        next
      }
    }
  }

  def count(state: JobState): Long = synchronized(jobs.values.count(_.state == state).toLong)
}
