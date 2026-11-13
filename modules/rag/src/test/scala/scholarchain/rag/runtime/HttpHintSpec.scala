package scholarchain.rag.runtime

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Work order P9-R6: the proposed Phase 10 HTTP hints. BUNDLE_OVER_BUDGET is a budget limit
  * exceeded (assignment line 2563, 429). PLAN_REJECTED is an unsupported constraint or retrieval
  * plan (line 2562, 422).
  */
final class HttpHintSpec extends AnyFunSuite with RuntimeTestSupport {

  test(
    "BUNDLE_OVER_BUDGET: RQ3-V over a bound below its bundle size fails at EVIDENCE with hint 429, in the result, trace and audit"
  ) {
    val full = run("RQ3-V").evidence.get.records.size
    val r = run("RQ3-V", config = RuntimeConfig.default.copy(maxBundleItems = full - 1))
    val f = r.failure.get
    assert(f.code == RuntimeErrorCode.BUNDLE_OVER_BUDGET && f.stage == StageName.EVIDENCE)
    assert(f.code.httpStatusHint == 429)
    assert(r.answer.isEmpty)
    val trace = WireJson.render(TraceJson.trace(r))
    assert(trace.contains("\"error\":{\"code\":\"BUNDLE_OVER_BUDGET\",\"stage\":\"EVIDENCE\""))
    assert(trace.contains("\"httpStatusHint\":429"))
    val audit = WireJson.render(TraceJson.audit(r.audit))
    assert(
      audit.contains("\"code\":\"BUNDLE_OVER_BUDGET\"") && audit.contains("\"httpStatusHint\":429")
    )
    assert(!audit.contains("\"httpStatusHint\":422"))
  }

  test("PLAN_REJECTED keeps hint 422; INVALID_QUERY_ID keeps 400; the other codes are unchanged") {
    val r = RuntimePipeline
      .fixture(fixture = fixture)
      .run(request("RQ1-V").copy(limit = Some(101)), Vector.empty, None)
    val f = r.failure.get
    assert(f.code == RuntimeErrorCode.PLAN_REJECTED && f.code.httpStatusHint == 422)
    assert(
      f.planError.get.code == PlanErrorCode.BOUND_VIOLATION && f.planError.get.httpStatusHint == 422
    )
    assert(WireJson.render(TraceJson.audit(r.audit)).contains("\"httpStatusHint\":422"))
    assert(PlanError(PlanErrorCode.INVALID_QUERY_ID, "queryId", "x").httpStatusHint == 400)
    assert(RuntimeErrorCode.DEPENDENCY_FAILURE.httpStatusHint == 502)
    assert(RuntimeErrorCode.STAGE_TIMEOUT.httpStatusHint == 504)
    assert(RuntimeErrorCode.INTERNAL_ERROR.httpStatusHint == 500)
  }

  test(
    "FixtureTraceMain --max-bundle-items triggers BUNDLE_OVER_BUDGET (exit 3) and writes 429 to trace and audit"
  ) {
    val dir = "modules/rag/target/p9l1-test/over-budget"
    val out = new ByteArrayOutputStream
    val err = new ByteArrayOutputStream
    val code = FixtureTraceMain.execute(
      Array("--question", "RQ3-V", "--max-bundle-items", "10", "--out", dir),
      new PrintStream(out, true, "UTF-8"),
      new PrintStream(err, true, "UTF-8")
    )
    assert(code == 3 && err.toString("UTF-8").contains("BUNDLE_OVER_BUDGET"))
    val audit = new String(Files.readAllBytes(Paths.get(dir, "audit.json")), StandardCharsets.UTF_8)
    assert(audit.contains("\"httpStatusHint\": 429"))
  }
}
