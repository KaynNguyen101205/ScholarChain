package scholarchain.storage.common

import org.scalatest.funsuite.AnyFunSuite

class RetrySpec extends AnyFunSuite {

  private def retrier(attempts: Int, elapsed: Long, initial: Long = 100L, max: Long = 1000L) = {
    val clock = new ManualClock(0L)
    val sleeper = new RecordingSleeper(clock)
    val policy = RetryPolicy.create(attempts, elapsed, initial, max).toOption.get
    (new Retrier(policy, clock, sleeper), clock, sleeper)
  }

  /** Fails with the given failures in order, then succeeds. */
  private def script(failures: StoreFailure*): Int => Either[StoreFailure, String] = { attempt =>
    if (attempt <= failures.size) Left(failures(attempt - 1)) else Right("done")
  }

  test("a first-attempt success makes one attempt and never sleeps") {
    val (r, _, s) = retrier(4, 10000L)
    val result = r.run(script())
    assert(result == RetryResult(Right("done"), 1, None, Vector.empty))
    assert(s.sleeps.isEmpty)
  }

  test("transient, throttled and unknown-outcome failures are retried with exponential backoff") {
    val (r, clock, s) = retrier(4, 10000L)
    val failures = Vector(
      StoreFailure.transient("t"),
      StoreFailure.throttled("x"),
      StoreFailure.unknownOutcome("u")
    )
    val result = r.run(script(failures*))
    assert(result.result == Right("done"))
    assert(result.attempts == 4)
    assert(result.failures == failures)
    assert(s.sleeps == Vector(100L, 200L, 400L))
    assert(clock.nowMillis() == 700L)
  }

  test("a permanent validation failure is never retried") {
    val (r, _, s) = retrier(4, 10000L)
    val result = r.run(script(StoreFailure.permanent("bad key")))
    assert(result.attempts == 1)
    assert(result.stopReason.contains(StopReason.Permanent))
    assert(
      result.result.left.toOption.map(_.failureClass).contains(FailureClass.PermanentValidation)
    )
    assert(s.sleeps.isEmpty)
  }

  test("retries stop at maxAttempts") {
    val (r, _, s) = retrier(3, 10000L)
    val result = r.run(_ => Left(StoreFailure.transient("down")))
    assert(result.attempts == 3)
    assert(result.stopReason.contains(StopReason.AttemptsExhausted))
    assert(s.sleeps == Vector(100L, 200L))
  }

  test("retries stop before a backoff would pass maxElapsedMillis") {
    val (r, clock, s) = retrier(10, 250L)
    val result = r.run(_ => Left(StoreFailure.throttled("slow down")))
    // attempt 1 fails at t=0, sleeps 100; attempt 2 fails at t=100, and 100 + 200 > 250.
    assert(result.attempts == 2)
    assert(result.stopReason.contains(StopReason.ElapsedExhausted))
    assert(s.sleeps == Vector(100L))
    assert(clock.nowMillis() == 100L)
  }

  test("time spent inside the operation counts toward maxElapsedMillis") {
    val (r, clock, s) = retrier(10, 1000L)
    val result = r.run { _ =>
      clock.advance(600L)
      Left(StoreFailure.transient("slow"))
    }
    // attempt 1 ends at t=600 and 600 + 100 <= 1000; attempt 2 ends at t=1300 and 1300 + 200 > 1000.
    assert(result.attempts == 2)
    assert(result.stopReason.contains(StopReason.ElapsedExhausted))
    assert(s.sleeps == Vector(100L))
    assert(clock.nowMillis() == 1300L)
  }

  test("backoff is capped at maxBackoffMillis") {
    val policy = RetryPolicy.create(20, Long.MaxValue, 100L, 1000L).toOption.get
    assert(
      (1 to 8).map(policy.backoffBefore) == Vector(0L, 100L, 200L, 400L, 800L, 1000L, 1000L, 1000L)
    )
    assert(policy.backoffBefore(200) == 1000L)
  }

  test("invalid policies are rejected") {
    assert(RetryPolicy.create(0, 1L, 1L, 1L).isLeft)
    assert(RetryPolicy.create(1, -1L, 1L, 1L).isLeft)
    assert(RetryPolicy.create(1, 1L, -1L, 1L).isLeft)
    assert(RetryPolicy.create(1, 1L, 10L, 5L).isLeft)
  }

  test("an hour of requested backoff takes no real time with the injected sleeper") {
    val (r, clock, s) = retrier(5, Long.MaxValue, 3600000L, 3600000L)
    val wallStart = System.nanoTime()
    val result = r.run(_ => Left(StoreFailure.transient("down")))
    val wallMillis = (System.nanoTime() - wallStart) / 1000000L
    assert(result.attempts == 5)
    assert(s.sleeps.sum == 4L * 3600000L)
    assert(clock.nowMillis() == 4L * 3600000L)
    assert(wallMillis < 5000L)
  }
}
