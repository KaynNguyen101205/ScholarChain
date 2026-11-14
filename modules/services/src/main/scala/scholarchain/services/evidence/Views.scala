package scholarchain.services.evidence

import scholarchain.domain.WireValue
import scholarchain.services.common.{EvidenceView, J, Labels}

/** `GET /v1/explain/{queryId}` body, `p10-explain-v1` (record 002 §8 with R1, R16, S1, S4, T6, T7,
  * U5, U6). Only the P9 consumer-contract allowlist is served; everything else is withheld and
  * named in `notServed`.
  */
object ExplainView {

  /** Keys that never appear anywhere in an explain body (T6, U5). */
  val ForbiddenKeys: Vector[String] = Vector(
    "detail",
    "message",
    "rawOutput",
    "freeText",
    "reasons",
    "untypedNumbers",
    "schemaErrors",
    "synthesisAttempts",
    "question"
  )

  val CandidateIdPath = "candidates[].candidateId"

  /** Audit paths that are always withheld (T7 generic path format). */
  val AlwaysWithheld: Vector[String] = Vector(
    "candidates[].atomOutcomes[].detail",
    "candidates[].atomOutcomes[].matchedEvidenceIds",
    "candidates[].atomOutcomes[].numericOrRelational",
    "candidates[].atoms",
    "candidates[].freeText",
    "candidates[].injectionCase",
    "candidates[].origin",
    "candidates[].reasons",
    "candidates[].untypedNumbers",
    "error.detail",
    "finishedAt",
    "injectedFaults",
    "injectionPremises",
    "nonDeterministicFields",
    "planError.message",
    "quarantineMarkerList",
    "questionId",
    "resolution",
    "stages[].detail",
    "startedAt",
    "synthesisAttempts",
    "synthesisAttempts[].rawOutput",
    "synthesisAttempts[].schemaErrors"
  ).sorted

  /** Every path `notServed` may contain (documented in SERVICES-LOCAL.md). */
  val WithholdablePaths: Vector[String] = (AlwaysWithheld :+ CandidateIdPath).sorted

  val NotAvailable: Vector[String] = Vector("scoreComponents", "indexesQueried")

  private val CandidateIdRe = "[A-Za-z0-9][A-Za-z0-9._-]{0,63}".r
  private val FieldRe = "[A-Za-z0-9_.\\[\\]-]{1,64}".r

  def build(record: WireValue): WireValue = {
    val audit = J.get(record, "audit").getOrElse(J.nul)
    def a(k: String): WireValue = J.get(audit, k).getOrElse(J.nul)
    val claimIds =
      J.arrAt(record, "answer", "claims").flatMap(c => J.strAt(c, "claimId")).toSet
    val candidates = J.items(a("candidates")).zipWithIndex.map { case (c, i) =>
      val id =
        J.strAt(c, "candidateId").filter(s => claimIds.contains(s) && CandidateIdRe.matches(s))
      def f(k: String): WireValue = J.get(c, k).getOrElse(J.nul)
      val outcomes = J
        .items(f("atomOutcomes"))
        .map(o =>
          J.obj(
            "index" -> J.get(o, "index").getOrElse(J.nul),
            "type" -> J.get(o, "type").getOrElse(J.nul),
            "status" -> J.get(o, "status").getOrElse(J.nul)
          )
        )
      val fields = Vector("candidateIndex" -> J.int(i)) ++ id.map("candidateId" -> J.str(_)) ++
        Vector(
          "status" -> f("status"),
          "disposition" -> f("disposition"),
          "citedEvidenceIds" -> f("citedEvidenceIds"),
          "missingEvidenceIds" -> f("missingEvidenceIds"),
          "mismatchedEvidenceIds" -> f("mismatchedEvidenceIds"),
          "notEvaluatedEvidenceIds" -> f("notEvaluatedEvidenceIds"),
          "atomOutcomes" -> J.arr(outcomes)
        )
      (J.objV(fields), id.isEmpty)
    }
    val stages = J
      .items(a("stages"))
      .map(s =>
        J.obj(
          "stage" -> J.get(s, "stage").getOrElse(J.nul),
          "status" -> J.get(s, "status").getOrElse(J.nul),
          "latencyMillis" -> J.get(s, "latencyMillis").getOrElse(J.nul)
        )
      )
    val error = J
      .get(audit, "error")
      .filter(_ != J.nul)
      .fold(J.nul)(e =>
        J.obj(
          "code" -> J.get(e, "code").getOrElse(J.nul),
          "stage" -> J.get(e, "stage").getOrElse(J.nul),
          "httpStatusHint" -> J.get(e, "httpStatusHint").getOrElse(J.nul)
        )
      )
    val planError = J
      .get(audit, "planError")
      .filter(_ != J.nul)
      .fold(J.nul)(e =>
        J.obj(
          "code" -> J.get(e, "code").getOrElse(J.nul),
          "field" -> J.optStr(J.strAt(e, "field").filter(FieldRe.matches)),
          "httpStatusHint" -> J.get(e, "httpStatusHint").getOrElse(J.nul)
        )
      )
    val attempts = J.intAt(record, "attempts").getOrElse(0)
    val notServed =
      (AlwaysWithheld ++ Option.when(candidates.exists(_._2))(CandidateIdPath)).distinct.sorted
    J.obj(
      "schemaVersion" -> J.str("p10-explain-v1"),
      "queryId" -> J.get(record, "queryId").getOrElse(J.nul),
      "originTraceId" -> J.get(record, "originTraceId").getOrElse(J.nul),
      "createdAt" -> J.get(record, "createdAt").getOrElse(J.nul),
      "mode" -> J.get(record, "mode").getOrElse(J.nul),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture),
      "service" -> J.obj(
        "attempts" -> J.int(attempts),
        "retries" -> J.int(math.max(0, attempts - 1)),
        "idempotencyKeyPresent" -> J.bool(J.boolAt(record, "idempotencyKeyPresent").contains(true)),
        "cacheHits" -> J.int(0),
        "error" -> J.optStr(J.strAt(record, "error", "error")),
        "abandonedBySyncDeadline" ->
          J.bool(J.boolAt(record, "abandonedBySyncDeadline").contains(true)),
        "abandonedByJobDeadline" ->
          J.bool(J.boolAt(record, "abandonedByJobDeadline").contains(true))
      ),
      "runtime" -> J.obj(
        "plan" -> a("plan"),
        "templateCalls" -> a("templateCalls"),
        "graphRunId" -> a("graphRunId"),
        "window" -> a("window"),
        "windowSource" -> a("windowSource"),
        "deterministicEvidence" -> a("deterministicEvidence"),
        "semanticEvidence" -> a("semanticEvidence"),
        "metricDefinitionLabels" -> a("metricDefinitionLabels"),
        "semanticStatus" -> a("semanticStatus"),
        "versions" -> a("versions"),
        "providerExecution" -> a("providerExecution"),
        "tokenCounts" -> a("tokenCounts"),
        "tokenCountsNote" -> a("tokenCountsNote"),
        "stages" -> J.arr(stages),
        "retries" -> a("retries"),
        "candidates" -> J.arr(candidates.map(_._1)),
        "abstained" -> a("abstained"),
        "abstentionReason" -> a("abstentionReason"),
        "bundleId" -> a("bundleId"),
        "answerHash" -> a("answerHash"),
        "error" -> error,
        "planError" -> planError
      ),
      "notServed" -> J.strs(notServed),
      "notAvailable" -> J.strs(NotAvailable)
    )
  }
}

/** `GET /v1/evidence/{evidenceId}` body, `p10-evidence-v1` (record 002 §8 with R2, R3, R10, S2,
  * T4).
  */
object EvidenceItemView {
  val MaxListedQueries = 20

  /** The stored evidence entry for `evidenceId` inside one query record. */
  def entry(record: WireValue, evidenceId: String): Option[WireValue] =
    J.arrAt(record, "evidence").find(e => J.strAt(e, "item", "evidenceId").contains(evidenceId))

  def build(entry: WireValue, inBundleOf: Vector[String]): WireValue = {
    val item = J.get(entry, "item").getOrElse(J.nul)
    val rec = J.get(entry, "record").getOrElse(J.nul)
    val quarantined = J.boolAt(entry, "quarantined").contains(true)
    val kind = J.strAt(rec, "kind").getOrElse("DETERMINISTIC")
    val markers = J.arrAt(rec, "quarantineMarkers").flatMap(J.string)
    val (recordView, truncated) = EvidenceView.recordView(rec, quarantined)
    J.objV(
      Vector("schemaVersion" -> J.str("p10-evidence-v1")) ++
        EvidenceView.itemFields(item, kind, quarantined, markers, includeScore = true) ++
        Vector(
          "record" -> recordView,
          "recordTruncated" -> J.bool(truncated),
          "inBundleOfQueryIds" -> J.strs(inBundleOf.sorted.take(MaxListedQueries)),
          "dataMode" -> J.str(Labels.DataMode),
          "fixture" -> J.str(Labels.Fixture)
        )
    )
  }
}
