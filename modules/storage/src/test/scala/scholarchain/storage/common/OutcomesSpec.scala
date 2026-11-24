package scholarchain.storage.common

import org.scalatest.funsuite.AnyFunSuite

class OutcomesSpec extends AnyFunSuite {

  test("counts put each item in exactly one bucket and sum extra attempts as retried") {
    val results = Vector(
      ItemResult("a", ItemOutcome.Created, 1),
      ItemResult("b", ItemOutcome.Unchanged, 2),
      ItemResult("c", ItemOutcome.Rejected("conflict"), 1),
      ItemResult("d", ItemOutcome.Failed(StoreFailure.transient("x")), 4),
      ItemResult("e", ItemOutcome.Rejected("invalid"), 0)
    )
    val counts = WriteCounts.of(results)
    assert(counts == WriteCounts(created = 1, unchanged = 1, rejected = 2, retried = 4, failed = 1))
    assert(counts.items == results.size)
    assert(counts + WriteCounts.zero == counts)
  }

  test("only TRANSIENT, THROTTLED and UNKNOWN_OUTCOME are retryable") {
    assert(
      FailureClass.values.filter(_.retryable).map(_.wire).toSet == Set(
        "TRANSIENT",
        "THROTTLED",
        "UNKNOWN_OUTCOME"
      )
    )
    assert(!FailureClass.PermanentValidation.retryable)
  }

  test("only Created and Unchanged succeed") {
    assert(ItemOutcome.Created.succeeded && ItemOutcome.Unchanged.succeeded)
    assert(!ItemOutcome.Rejected("r").succeeded)
    assert(!ItemOutcome.Failed(StoreFailure.transient("t")).succeeded)
  }
}
