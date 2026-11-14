package scholarchain.services.query

import scala.collection.mutable

import scholarchain.services.common.Clock

/** A stored final outcome: replayed byte for byte (record 002 §6.3, R7(b)). */
final case class StoredOutcome(
    status: Int,
    body: Array[Byte],
    headers: Vector[(String, String)],
    originalTraceId: String,
    jobId: Option[String],
    errorCode: Option[String] = None
)

/** The handle of one reservation, so only its owner completes or releases it. */
final class Reservation private[query] (val scope: String, val fingerprint: String)

enum IdemDecision {
  case Reserved(token: Reservation)
  case Replay(outcome: StoredOutcome)
  case InProgress
  case KeyReused
  case Full(retryAfterSeconds: Int)
}

/** Process-local idempotency records (record 002 §6.3, R7, S11, U2, V5). Scope is (principal,
  * `POST /v1/query`, key). Reservation is atomic. In-flight entries are never evicted; stored
  * entries expire after the TTL, measured from the time the outcome was stored.
  */
final class IdempotencyStore(ttlMillis: Long, maxEntries: Int, clock: Clock) {
  private final class Entry(val token: Reservation) {
    var outcome: Option[StoredOutcome] = None
    var expiresAt: Long = Long.MaxValue
  }
  private val entries = mutable.HashMap.empty[String, Entry]

  private def scopeOf(principal: String, key: String): String =
    principal + "\u0000POST /v1/query\u0000" + key

  private def evictExpired(now: Long): Unit = {
    val dead = entries.collect { case (k, e) if e.outcome.nonEmpty && e.expiresAt <= now => k }
    dead.foreach(entries.remove)
  }

  def reserve(principal: String, key: String, fingerprint: String): IdemDecision = synchronized {
    val now = clock.millis()
    evictExpired(now)
    val scope = scopeOf(principal, key)
    entries.get(scope) match {
      case Some(e) if e.token.fingerprint != fingerprint => IdemDecision.KeyReused
      case Some(e)                                       =>
        e.outcome match {
          case Some(o) => IdemDecision.Replay(o)
          case None    => IdemDecision.InProgress
        }
      case None =>
        if (entries.size >= maxEntries) {
          val soonest = entries.values.filter(_.outcome.nonEmpty).map(_.expiresAt)
          val wait = if (soonest.isEmpty) 1000L else math.max(1000L, soonest.min - now)
          IdemDecision.Full(((wait + 999L) / 1000L).toInt)
        } else {
          val token = new Reservation(scope, fingerprint)
          entries.put(scope, new Entry(token))
          IdemDecision.Reserved(token)
        }
    }
  }

  /** Records a final outcome. Called before the response bytes are written (I-p). */
  def complete(token: Reservation, outcome: StoredOutcome): Unit = synchronized {
    entries.get(token.scope).filter(_.token eq token).foreach { e =>
      e.outcome = Some(outcome)
      e.expiresAt = clock.millis() + ttlMillis
    }
  }

  /** Releases a reservation whose outcome is not stored (S11). */
  def release(token: Reservation): Unit = synchronized {
    entries.get(token.scope).filter(e => (e.token eq token) && e.outcome.isEmpty).foreach { _ =>
      entries.remove(token.scope)
    }
  }

  /** R7(c): evicting a job evicts every entry that refers to it. */
  def evictJob(jobId: String): Unit = synchronized {
    val refs = entries.collect { case (k, e) if e.outcome.exists(_.jobId.contains(jobId)) => k }
    refs.foreach(entries.remove)
  }

  def size: Int = synchronized(entries.size)
}
