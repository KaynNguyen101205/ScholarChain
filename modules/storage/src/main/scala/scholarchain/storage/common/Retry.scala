package scholarchain.storage.common

import scala.annotation.tailrec

/** A source of the current time in milliseconds. Injected so tests control time. */
trait Clock {
  def nowMillis(): Long
}

object Clock {

  /** The wall clock, for production wiring only. Tests use [[ManualClock]]. */
  val system: Clock = new Clock { def nowMillis(): Long = System.currentTimeMillis() }
}

/** Waits between attempts. Injected so tests never really sleep. */
trait Sleeper {
  def sleep(millis: Long): Unit
}

object Sleeper {

  /** Thread.sleep, for production wiring only. Tests use [[RecordingSleeper]]. */
  val thread: Sleeper = new Sleeper { def sleep(millis: Long): Unit = Thread.sleep(millis) }
}

/** A clock that moves only when told to. */
final class ManualClock(startMillis: Long) extends Clock {
  private var now = startMillis
  def nowMillis(): Long = synchronized(now)
  def advance(millis: Long): Unit = synchronized {
    require(millis >= 0, "a clock cannot go backwards")
    now += millis
  }
}

/** Records each requested sleep and advances a manual clock by it instead of blocking. */
final class RecordingSleeper(clock: ManualClock) extends Sleeper {
  private val recorded = Vector.newBuilder[Long]
  private var count = 0
  def sleep(millis: Long): Unit = synchronized {
    recorded += millis
    count += 1
    clock.advance(millis)
  }
  def sleeps: Vector[Long] = synchronized(recorded.result())
  def sleepCount: Int = synchronized(count)
}

/** Bounded retry. An operation runs at most `maxAttempts` times, and no backoff starts that would
  * end later than `maxElapsedMillis` after the first attempt began. The delay before attempt `n` (n
  * >= 2) is `min(maxBackoffMillis, initialBackoffMillis * 2^(n-2))`: deterministic, with no jitter,
  * so tests are exact. A production caller that needs jitter wraps the Sleeper.
  */
final case class RetryPolicy private (
    maxAttempts: Int,
    maxElapsedMillis: Long,
    initialBackoffMillis: Long,
    maxBackoffMillis: Long
) {

  /** The delay before attempt `attempt` (the first retry is attempt 2). */
  def backoffBefore(attempt: Int): Long =
    if (attempt <= 1) 0L
    else {
      val shift = math.min(attempt - 2, 30)
      val raw = initialBackoffMillis * (1L << shift)
      if (raw < 0L || raw > maxBackoffMillis) maxBackoffMillis else raw
    }
}

object RetryPolicy {

  def create(
      maxAttempts: Int,
      maxElapsedMillis: Long,
      initialBackoffMillis: Long,
      maxBackoffMillis: Long
  ): Either[Vector[String], RetryPolicy] = {
    val problems = Vector(
      Option.when(maxAttempts < 1)("maxAttempts must be at least 1, got " + maxAttempts),
      Option.when(maxElapsedMillis < 0)("maxElapsedMillis must not be negative"),
      Option.when(initialBackoffMillis < 0)("initialBackoffMillis must not be negative"),
      Option.when(maxBackoffMillis < initialBackoffMillis)(
        "maxBackoffMillis must not be less than initialBackoffMillis"
      )
    ).flatten
    if (problems.nonEmpty) Left(problems)
    else
      Right(new RetryPolicy(maxAttempts, maxElapsedMillis, initialBackoffMillis, maxBackoffMillis))
  }

  /** One attempt and no retry. */
  val noRetry: RetryPolicy = new RetryPolicy(1, 0L, 0L, 0L)
}

/** Why a retry loop stopped without success. */
enum StopReason(val wire: String) {
  case Permanent extends StopReason("PERMANENT")
  case AttemptsExhausted extends StopReason("ATTEMPTS_EXHAUSTED")
  case ElapsedExhausted extends StopReason("ELAPSED_EXHAUSTED")
}

/** The result of a retry loop: the final value or failure, the number of attempts made, why it
  * stopped (None on success), and every failure seen, in order.
  */
final case class RetryResult[A](
    result: Either[StoreFailure, A],
    attempts: Int,
    stopReason: Option[StopReason],
    failures: Vector[StoreFailure]
)

/** Runs an operation under a [[RetryPolicy]] with an injected clock and sleeper. The operation
  * receives the 1-based attempt number. Only failures whose class is retryable are retried.
  */
final class Retrier(val policy: RetryPolicy, clock: Clock, sleeper: Sleeper) {

  def run[A](operation: Int => Either[StoreFailure, A]): RetryResult[A] = {
    val start = clock.nowMillis()

    @tailrec
    def loop(attempt: Int, failures: Vector[StoreFailure]): RetryResult[A] =
      operation(attempt) match {
        case Right(value)  => RetryResult(Right(value), attempt, None, failures)
        case Left(failure) =>
          val seen = failures :+ failure
          if (!failure.failureClass.retryable)
            RetryResult(Left(failure), attempt, Some(StopReason.Permanent), seen)
          else if (attempt >= policy.maxAttempts)
            RetryResult(Left(failure), attempt, Some(StopReason.AttemptsExhausted), seen)
          else {
            val delay = policy.backoffBefore(attempt + 1)
            val elapsed = clock.nowMillis() - start
            if (elapsed + delay > policy.maxElapsedMillis)
              RetryResult(Left(failure), attempt, Some(StopReason.ElapsedExhausted), seen)
            else {
              if (delay > 0) sleeper.sleep(delay)
              loop(attempt + 1, seen)
            }
          }
      }

    loop(1, Vector.empty)
  }
}
