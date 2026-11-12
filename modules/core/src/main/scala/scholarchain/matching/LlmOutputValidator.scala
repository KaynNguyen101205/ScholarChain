package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The strict output validator of policy `llm-adjudication-v1` (DRAFT) section 3. It is the only
// reader of raw model bytes. Shared source for core (Scala 3) and core212 (Scala 2.12), so J10 can
// call it (modules/hadoop depends on core only).

/** What the validator needs of the request: the three echoes and the subject kind (section 3). The
  * echoes are plain decoded strings, compared as sequences of Unicode scalar values.
  */
final case class AdjudicationRequestEcho(
    candidateId: String,
    leftId: String,
    rightId: String,
    subjectKind: DecisionSubjectKind
)

/** The result of one validation: `Valid` with the typed output, or `Invalid` with the first failure
  * code. A failed output is never repaired, trimmed, case-folded or retried.
  */
sealed abstract class LlmValidationResult {
  def code: AdjudicationValidation
}

object LlmValidationResult {
  final case class Valid(output: LlmAdjudicationOutput) extends LlmValidationResult {
    def code: AdjudicationValidation = AdjudicationValidation.Valid
  }
  final case class Invalid(code: AdjudicationValidation) extends LlmValidationResult
}

object LlmOutputValidator {
  import WireValue._

  /** Checks 1 to 10 of section 3, in order; the first failure decides the code. TRANSPORT (check
    * 11) is the live client's and never produced here. Left only for a null argument or a request
    * whose kind is not a pair kind (a caller error, not a model failure).
    */
  def validate(
      raw: Array[Byte],
      request: AdjudicationRequestEcho
  ): Either[Vector[ValidationError], LlmValidationResult] =
    if (raw == null) Left(Vector(ValidationError("raw", "must not be null")))
    else if (
      request == null || request.candidateId == null || request.leftId == null ||
      request.rightId == null || request.subjectKind == null ||
      !DecisionSubjectKind.isPairKind(request.subjectKind)
    ) Left(Vector(ValidationError("request", "needs three echoes and a pair subject kind")))
    else Right(run(raw, request))

  private def invalid(code: AdjudicationValidation): LlmValidationResult =
    LlmValidationResult.Invalid(code)

  /** True when the bytes hold EF BB BF anywhere (check 2). */
  def containsBom(raw: Array[Byte]): Boolean = {
    var i = 0
    var found = false
    while (!found && i + 2 < raw.length) {
      found = (raw(i) & 0xff) == 0xef && (raw(i + 1) & 0xff) == 0xbb && (raw(i + 2) & 0xff) == 0xbf
      i += 1
    }
    found
  }

  private def run(raw: Array[Byte], request: AdjudicationRequestEcho): LlmValidationResult = {
    import AdjudicationValidation._
    // 1. OUTPUT_TOO_LARGE: every byte counts, before decoding.
    if (raw.length > LlmAdjudicationLabel.MaxOutputBytes) invalid(OutputTooLarge)
    // 2. NOT_UTF8: strict RFC 3629 decoding (overlong forms and encoded surrogates refused), and
    // no raw EF BB BF anywhere.
    else if (containsBom(raw)) invalid(NotUtf8)
    else
      StrictUtf8.decode(raw) match {
        case Left(_)     => invalid(NotUtf8)
        case Right(text) =>
          // 3. NOT_JSON: strict RFC 8259, one top-level object.
          StrictJson.parse(text) match {
            case Right(WObject(fields)) => members(fields.toMap, request)
            case _                      => invalid(NotJson)
          }
      }
  }

  private def members(
      m: Map[String, WireValue],
      request: AdjudicationRequestEcho
  ): LlmValidationResult = {
    import AdjudicationValidation._
    // 4. MEMBER_SET: exactly the six members (duplicates were NOT_JSON already).
    if (m.keySet != LlmAdjudicationOutput.Members.toSet) invalid(MemberSet)
    else {
      def str(k: String): Option[String] = m(k) match {
        case WString(s) => Some(s)
        case _          => None
      }
      val scalars = Vector("schemaVersion", "candidateId", "leftId", "rightId", "verdict")
      val items: Option[Vector[WireValue]] = m("reasons") match {
        case WArray(xs) => Some(xs)
        case _          => None
      }
      // 5. TYPE: five strings, an array, and every item a string.
      if (scalars.exists(k => str(k).isEmpty)) invalid(TypeMismatch)
      else if (items.isEmpty || items.get.exists(!_.isInstanceOf[WString])) invalid(TypeMismatch)
      else {
        val reasonTexts = items.get.collect { case WString(s) => s }
        // 6. SCHEMA_VERSION.
        if (str("schemaVersion").get != LlmAdjudicationOutput.schemaVersion) invalid(SchemaVersion)
        // 7. ID_ECHO_MISMATCH: decoded-string equality, no trimming, folding or normalization.
        else if (
          str("candidateId").get != request.candidateId ||
          str("leftId").get != request.leftId ||
          str("rightId").get != request.rightId
        ) invalid(IdEchoMismatch)
        else
          // 8. VERDICT_ENUM: case sensitive.
          AdjudicationVerdict.fromWire(str("verdict").get) match {
            case None          => invalid(VerdictEnum)
            case Some(verdict) =>
              val reasons = reasonTexts.map(AdjudicationReason.fromWire)
              // 9. REASONS: closed list, no repeat, at most 6.
              if (
                reasons.exists(_.isEmpty) || reasonTexts.distinct.size != reasonTexts.size ||
                reasonTexts.size > LlmAdjudicationLabel.MaxReasons
              ) invalid(Reasons)
              else {
                val list = reasons.flatten
                // 10. REASONS_INCONSISTENT.
                if (inconsistent(verdict, list, request.subjectKind)) invalid(ReasonsInconsistent)
                else
                  LlmAdjudicationOutput.create(
                    request.candidateId,
                    request.leftId,
                    request.rightId,
                    verdict,
                    list
                  ) match {
                    case Right(output) => LlmValidationResult.Valid(output)
                    // Unreachable after checks 4 to 10; kept total.
                    case Left(_) => invalid(TypeMismatch)
                  }
              }
          }
      }
    }
  }

  /** Check 10 (F10), exactly its four cases. */
  def inconsistent(
      verdict: AdjudicationVerdict,
      reasons: Vector[AdjudicationReason],
      kind: DecisionSubjectKind
  ): Boolean = {
    import AdjudicationReason._
    val work = kind == DecisionSubjectKind.WorkWork
    val a = verdict == AdjudicationVerdict.Accept &&
      reasons.exists(r => Disagreements.contains(r) || r == InsufficientEvidence)
    val b = verdict == AdjudicationVerdict.Reject &&
      (reasons.contains(InsufficientEvidence) || !reasons.exists(Disagreements.contains))
    val c = work && reasons.contains(VersionDifference) && verdict != AdjudicationVerdict.Abstain
    val d = work && reasons.exists(MentionOnly.contains)
    a || b || c || d
  }
}
