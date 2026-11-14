package scholarchain.services.common

import scholarchain.domain.WireValue
import scholarchain.rag.runtime.{PlanErrorCode, RuntimeErrorCode, RuntimeFailure}

/** One `p10-error-v1` error (record 002 §4, R14, S5). `details` keys are restricted to the S5 list;
  * `message` is a fixed text per code and never echoes user text, `RuntimeFailure.detail`,
  * `PlanError.message` or exception text.
  */
final case class ApiError(
    status: Int,
    code: String,
    retryable: Boolean,
    field: Option[String] = None,
    stage: Option[String] = None,
    runtimeCode: Option[String] = None,
    planErrorCode: Option[String] = None,
    planErrorField: Option[String] = None,
    cause: Option[(String, Boolean)] = None,
    retryAfterSeconds: Option[Int] = None,
    queryId: Option[String] = None,
    extraHeaders: Vector[(String, String)] = Vector.empty
) {
  def withQueryId(id: String): ApiError = copy(queryId = Some(id))

  def details: WireValue =
    J.objV(
      Vector(
        field.map(f => "field" -> J.str(f)),
        stage.map(s => "stage" -> J.str(s)),
        runtimeCode.map(c => "runtimeCode" -> J.str(c)),
        planErrorCode.map(c => "planErrorCode" -> J.str(c)),
        planErrorField.map(f => "planErrorField" -> J.str(f)),
        cause.map { case (e, r) =>
          "cause" -> J.obj("error" -> J.str(e), "retryable" -> J.bool(r))
        },
        retryAfterSeconds.map(s => "retryAfterSeconds" -> J.int(s)),
        queryId.map(q => "queryId" -> J.str(q))
      ).flatten
    )

  def body(ids: RequestIds): WireValue =
    J.obj(
      "error" -> J.str(code),
      "message" -> J.str(ApiError.message(code)),
      "traceId" -> J.str(ids.traceId),
      "requestId" -> J.str(ids.requestId),
      "retryable" -> J.bool(retryable),
      "details" -> details,
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture)
    )

  def headers: Vector[(String, String)] =
    retryAfterSeconds.map(s => "Retry-After" -> s.toString).toVector ++ extraHeaders

  /** The `{error, message, retryable, httpStatus}` object a failed job carries (§5.4). */
  def jobError: WireValue =
    J.obj(
      "error" -> J.str(code),
      "message" -> J.str(ApiError.message(code)),
      "retryable" -> J.bool(retryable),
      "httpStatus" -> J.int(status)
    )
}

object ApiError {

  /** Fixed safe text per code. */
  val messages: Map[String, String] = Map(
    "INVALID_REQUEST" -> "The request is not valid for this route.",
    "UNKNOWN_FIELD" -> "The request body contains a field that this API does not define.",
    "UNKNOWN_PARAMETER" -> "The request contains a query parameter that this route does not define.",
    "INVALID_PARAMETER" -> "A query parameter has an invalid value.",
    "INVALID_CURSOR" -> "The cursor is not valid for this request.",
    "INVALID_IDEMPOTENCY_KEY" -> "The Idempotency-Key header is not valid.",
    "INVALID_QUERY_ID" -> "The query ID is not valid.",
    "INVALID_JOB_ID" -> "The job ID is not valid.",
    "INVALID_EVIDENCE_ID" -> "The evidence ID is not valid.",
    "INVALID_NODE_ID" -> "The node ID is not valid.",
    "UNAUTHENTICATED" -> "A valid bearer token is required.",
    "FORBIDDEN" -> "The token does not grant the scope this route needs.",
    "QUERY_NOT_FOUND" -> "No query with this ID is visible to the caller.",
    "JOB_NOT_FOUND" -> "No job with this ID is visible to the caller.",
    "EVIDENCE_NOT_FOUND" -> "No evidence with this ID is visible to the caller.",
    "NODE_NOT_FOUND" -> "No graph node with this ID exists in the bound graph.",
    "ROUTE_NOT_FOUND" -> "No route matches this path.",
    "METHOD_NOT_ALLOWED" -> "This route does not support the request method.",
    "IDEMPOTENCY_KEY_REUSED" -> "The Idempotency-Key was already used with a different request.",
    "IDEMPOTENCY_IN_PROGRESS" -> "A request with this Idempotency-Key is still in progress.",
    "JOB_NOT_COMPLETE" -> "The job has not completed yet.",
    "JOB_FAILED" -> "The job failed; see details.cause.",
    "PAYLOAD_TOO_LARGE" -> "The request body exceeds the configured size limit.",
    "UNSUPPORTED_MEDIA_TYPE" -> "The request body must be application/json.",
    "UNSUPPORTED_CONSTRAINT" -> "The request uses a constraint that this service cannot honour.",
    "BOUND_VIOLATION" -> "A value is outside its allowed bound.",
    "UNSUPPORTED_EDGE_TYPE" -> "The bound graph source does not serve this edge type.",
    "UNSUPPORTED_PLAN" -> "The runtime rejected the query plan.",
    "CONTEXT_BUDGET_EXCEEDED" ->
      "The query exceeded its context budget; narrow the request (for example a lower retrieval.graphLimit).",
    "QUEUE_FULL" -> "The pending query limit is reached; retry later.",
    "DOWNSTREAM_FAILURE" -> "A downstream dependency failed.",
    "DEPENDENCY_UNAVAILABLE" -> "A dependency is unavailable; retry later.",
    "IDEMPOTENCY_STORE_FULL" -> "The idempotency store is full; retry later.",
    "DOWNSTREAM_TIMEOUT" -> "A downstream stage timed out.",
    "WORKFLOW_TIMEOUT" -> "The query did not complete within its deadline.",
    "STORE_TIMEOUT" -> "The record store did not answer within its timeout.",
    "GRAPH_TIMEOUT" -> "The graph source did not answer within its timeout.",
    "INTERNAL_ERROR" -> "An internal error occurred."
  )

  def message(code: String): String = messages.getOrElse(code, "An internal error occurred.")

  def invalidRequest(field: String): ApiError = ApiError(400, "INVALID_REQUEST", false, Some(field))
  def unknownField(field: String): ApiError = ApiError(400, "UNKNOWN_FIELD", false, Some(field))
  def unknownParameter(name: String): ApiError =
    ApiError(400, "UNKNOWN_PARAMETER", false, Some(name))
  def invalidParameter(name: String): ApiError =
    ApiError(400, "INVALID_PARAMETER", false, Some(name))
  def invalidCursor: ApiError = ApiError(400, "INVALID_CURSOR", false, Some("cursor"))
  def invalidId(code: String): ApiError = ApiError(400, code, false)
  def notFound(code: String): ApiError = ApiError(404, code, false)
  val unauthenticated: ApiError = ApiError(
    401,
    "UNAUTHENTICATED",
    false,
    extraHeaders = Vector("WWW-Authenticate" -> "Bearer realm=\"scholarchain-local\"")
  )
  val forbidden: ApiError = ApiError(403, "FORBIDDEN", false)
  val routeNotFound: ApiError = ApiError(404, "ROUTE_NOT_FOUND", false)
  def methodNotAllowed(allow: Seq[String]): ApiError =
    ApiError(
      405,
      "METHOD_NOT_ALLOWED",
      false,
      extraHeaders = Vector("Allow" -> allow.mkString(", "))
    )
  val payloadTooLarge: ApiError = ApiError(413, "PAYLOAD_TOO_LARGE", false)
  val unsupportedMediaType: ApiError = ApiError(415, "UNSUPPORTED_MEDIA_TYPE", false)
  def unsupportedConstraint(field: String): ApiError =
    ApiError(422, "UNSUPPORTED_CONSTRAINT", false, Some(field))
  def boundViolation(field: String): ApiError = ApiError(422, "BOUND_VIOLATION", false, Some(field))
  def unsupportedEdgeType: ApiError =
    ApiError(422, "UNSUPPORTED_EDGE_TYPE", false, Some("edgeTypes"))
  val queueFull: ApiError = ApiError(429, "QUEUE_FULL", true, retryAfterSeconds = Some(1))
  def dependencyUnavailable(retryAfter: Int): ApiError =
    ApiError(503, "DEPENDENCY_UNAVAILABLE", true, retryAfterSeconds = Some(retryAfter))
  def idempotencyStoreFull(retryAfter: Int): ApiError =
    ApiError(503, "IDEMPOTENCY_STORE_FULL", true, retryAfterSeconds = Some(retryAfter))
  val keyReused: ApiError = ApiError(409, "IDEMPOTENCY_KEY_REUSED", false)
  val inProgress: ApiError =
    ApiError(409, "IDEMPOTENCY_IN_PROGRESS", true, retryAfterSeconds = Some(1))
  val jobNotComplete: ApiError =
    ApiError(409, "JOB_NOT_COMPLETE", true, retryAfterSeconds = Some(1))
  def jobFailed(cause: String, retryable: Boolean): ApiError =
    ApiError(409, "JOB_FAILED", false, cause = Some(cause -> retryable))
  val workflowTimeout: ApiError = ApiError(504, "WORKFLOW_TIMEOUT", true)
  val storeTimeout: ApiError = ApiError(504, "STORE_TIMEOUT", true)
  val graphTimeout: ApiError = ApiError(504, "GRAPH_TIMEOUT", true)
  val internal: ApiError = ApiError(500, "INTERNAL_ERROR", false)
}

/** The exact P9 mapping (record 002 §4, R18, S6, T2). */
object P9Mapping {
  final case class Mapped(status: Int, error: String, retryable: Boolean)

  /** The `error` code and `retryable` for one (RuntimeErrorCode, PlanErrorCode) pair, by an
    * exhaustive match. A non-PLAN_REJECTED failure carrying a planError breaks the P9 contract and
    * maps to 500 INTERNAL_ERROR (T2).
    */
  def codeAndRetryable(code: RuntimeErrorCode, plan: Option[PlanErrorCode]): (String, Boolean) =
    (code, plan) match {
      case (RuntimeErrorCode.PLAN_REJECTED, Some(PlanErrorCode.INVALID_QUERY_ID)) =>
        ("INVALID_QUERY_ID", false)
      case (
            RuntimeErrorCode.PLAN_REJECTED,
            Some(
              PlanErrorCode.UNSUPPORTED_QUESTION | PlanErrorCode.INVALID_PARAMETER |
              PlanErrorCode.CONFLICTING_PARAMETER | PlanErrorCode.BOUND_VIOLATION |
              PlanErrorCode.UNKNOWN_OPERATION | PlanErrorCode.UNSUPPORTED_OPERATION |
              PlanErrorCode.UNKNOWN_TEMPLATE | PlanErrorCode.TEMPLATE_NOT_APPLICABLE
            )
          ) =>
        ("UNSUPPORTED_PLAN", false)
      case (RuntimeErrorCode.PLAN_REJECTED, None)      => ("UNSUPPORTED_PLAN", false)
      case (RuntimeErrorCode.DEPENDENCY_FAILURE, None) => ("DOWNSTREAM_FAILURE", true)
      case (RuntimeErrorCode.STAGE_TIMEOUT, None)      => ("DOWNSTREAM_TIMEOUT", true)
      case (RuntimeErrorCode.BUNDLE_OVER_BUDGET, None) => ("CONTEXT_BUDGET_EXCEEDED", false)
      case (RuntimeErrorCode.INTERNAL_ERROR, None)     => ("INTERNAL_ERROR", false)
      case (
            RuntimeErrorCode.DEPENDENCY_FAILURE | RuntimeErrorCode.STAGE_TIMEOUT |
            RuntimeErrorCode.BUNDLE_OVER_BUDGET | RuntimeErrorCode.INTERNAL_ERROR,
            Some(_)
          ) =>
        ("INTERNAL_ERROR", false)
    }

  /** Status, error and retryable for one failure. For PLAN_REJECTED, and for every failure without
    * a planError, the status is `planError.map(_.httpStatusHint).getOrElse(code.httpStatusHint)`.
    */
  def map(f: RuntimeFailure): Mapped = {
    val (error, retryable) = codeAndRetryable(f.code, f.planError.map(_.code))
    val status =
      if (f.code == RuntimeErrorCode.PLAN_REJECTED || f.planError.isEmpty)
        f.planError.map(_.httpStatusHint).getOrElse(f.code.httpStatusHint)
      else 500
    Mapped(status, error, retryable)
  }

  /** P9 plan-error fields that map mechanically onto a REST JSON path (R18). */
  private val restPaths: Map[String, String] = Map(
    "question" -> "question",
    "limit" -> "retrieval.graphLimit",
    "vectorLimit" -> "retrieval.vectorLimit",
    "maxPathDepth" -> "retrieval.maxPathDepth",
    "yearFrom" -> "constraints.yearFrom",
    "yearTo" -> "constraints.yearTo",
    "operations" -> "analysis.operations",
    "templateIds" -> "retrieval.templateIds"
  )

  private val FieldPattern = "[A-Za-z0-9_.\\[\\]-]{1,64}".r

  /** The full §4 error for a P9 failure. Only codes and pattern-checked field names are copied;
    * `detail` and `PlanError.message` are never read.
    */
  def toApiError(f: RuntimeFailure, queryId: String): ApiError = {
    val m = map(f)
    val planField = f.planError.map(_.field).filter(FieldPattern.matches)
    val withheldPlan = f.code != RuntimeErrorCode.PLAN_REJECTED && f.planError.nonEmpty
    ApiError(
      m.status,
      m.error,
      m.retryable,
      field = if (withheldPlan) None else planField.flatMap(restPaths.get),
      stage = Some(f.stage.toString),
      runtimeCode = Some(f.code.toString),
      planErrorCode = f.planError.map(_.code.toString),
      planErrorField = planField,
      queryId = Some(queryId)
    )
  }

  def retryableRuntime(f: RuntimeFailure): Boolean =
    f.planError.isEmpty &&
      (f.code == RuntimeErrorCode.DEPENDENCY_FAILURE || f.code == RuntimeErrorCode.STAGE_TIMEOUT)
}
