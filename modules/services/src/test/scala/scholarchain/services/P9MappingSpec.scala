package scholarchain.services

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.rag.runtime.{
  PlanError,
  PlanErrorCode,
  RuntimeErrorCode,
  RuntimeFailure,
  StageName
}
import scholarchain.services.common.P9Mapping

/** Record 002 §4, R18, S6 and T2: the exact P9 mapping over the 14-pair domain, plus the 4
  * constructed pairs that break the P9 contract.
  */
final class P9MappingSpec extends AnyFunSuite {
  import PlanErrorCode.*
  import RuntimeErrorCode.*

  /** Literal expectations written in the test (S6); not computed by the code under test. */
  private val table: Map[(RuntimeErrorCode, Option[PlanErrorCode]), (Int, String, Boolean)] = Map(
    (PLAN_REJECTED, Some(INVALID_QUERY_ID)) -> (400, "INVALID_QUERY_ID", false),
    (PLAN_REJECTED, Some(UNSUPPORTED_QUESTION)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(INVALID_PARAMETER)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(CONFLICTING_PARAMETER)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(BOUND_VIOLATION)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(UNKNOWN_OPERATION)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(UNSUPPORTED_OPERATION)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(UNKNOWN_TEMPLATE)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, Some(TEMPLATE_NOT_APPLICABLE)) -> (422, "UNSUPPORTED_PLAN", false),
    (PLAN_REJECTED, None) -> (422, "UNSUPPORTED_PLAN", false),
    (DEPENDENCY_FAILURE, None) -> (502, "DOWNSTREAM_FAILURE", true),
    (STAGE_TIMEOUT, None) -> (504, "DOWNSTREAM_TIMEOUT", true),
    (BUNDLE_OVER_BUDGET, None) -> (429, "CONTEXT_BUDGET_EXCEEDED", false),
    (INTERNAL_ERROR, None) -> (500, "INTERNAL_ERROR", false)
  )

  private def failure(code: RuntimeErrorCode, plan: Option[PlanErrorCode]): RuntimeFailure =
    RuntimeFailure(
      code,
      StageName.PLAN,
      "detail text that must never be served",
      plan.map(p => PlanError(p, "question", "plan message that must never be served"))
    )

  test(
    "T2: the domain is exactly the 9 + 5 = 14 pairs and the table has no missing or extra pair"
  ) {
    val domain =
      PlanErrorCode.values.toVector.map(p => (PLAN_REJECTED, Some(p))) ++
        RuntimeErrorCode.values.toVector.map(c => (c, Option.empty[PlanErrorCode]))
    assert(domain.size == 14)
    assert(domain.toSet == table.keySet)
  }

  test("T2: status, error and retryable of every pair match the literal table") {
    table.foreach { case ((code, plan), (status, error, retryable)) =>
      val f = failure(code, plan)
      val m = P9Mapping.map(f)
      assert(m.status == status, s"$code/$plan status")
      assert(m.error == error, s"$code/$plan error")
      assert(m.retryable == retryable, s"$code/$plan retryable")
      // The status rule, restated: planError.map(_.httpStatusHint).getOrElse(code.httpStatusHint).
      assert(m.status == f.planError.map(_.httpStatusHint).getOrElse(f.code.httpStatusHint))
    }
  }

  test("T2: the 4 constructed non-PLAN_REJECTED pairs with a planError map to 500 INTERNAL_ERROR") {
    val constructed = Vector(DEPENDENCY_FAILURE, STAGE_TIMEOUT, BUNDLE_OVER_BUDGET, INTERNAL_ERROR)
    assert(constructed.size == 4)
    constructed.foreach { c =>
      val m = P9Mapping.map(failure(c, Some(UNSUPPORTED_QUESTION)))
      assert(m == P9Mapping.Mapped(500, "INTERNAL_ERROR", false), c.toString)
      val e = P9Mapping.toApiError(failure(c, Some(UNSUPPORTED_QUESTION)), "qry-" + "A" * 26)
      assert(e.status == 500 && e.code == "INTERNAL_ERROR" && !e.retryable)
      assert(e.field.isEmpty)
    }
  }

  test(
    "the API error carries codes only: never detail or the plan message; field paths are REST paths"
  ) {
    val e = P9Mapping.toApiError(failure(PLAN_REJECTED, Some(INVALID_PARAMETER)), "qry-" + "B" * 26)
    val body = scholarchain.services.common.J.render(
      e.body(scholarchain.services.common.RequestIds("r1", "0" * 31 + "1"))
    )
    assert(!body.contains("must never be served"))
    assert(e.field.contains("question") && e.planErrorField.contains("question"))
    assert(e.runtimeCode.contains("PLAN_REJECTED") && e.planErrorCode.contains("INVALID_PARAMETER"))
    assert(e.queryId.contains("qry-" + "B" * 26))
    val budget = P9Mapping.toApiError(
      RuntimeFailure(BUNDLE_OVER_BUDGET, StageName.EVIDENCE, "x", None),
      "qry-" + "C" * 26
    )
    assert(
      budget.status == 429 && budget.stage.contains("EVIDENCE") && budget.retryAfterSeconds.isEmpty
    )
  }
}
