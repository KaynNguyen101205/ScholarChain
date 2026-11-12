package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The adjudication contracts of policy `llm-adjudication-v1` (DRAFT,
// modules/entity-resolution/policy/llm-adjudication-v1.md, sections 2.2 to 2.4, 3 and 5):
// `llm-adjudication-output-v1` (the model output) and `llm-adjudication-record-v1` (one cache entry).
// Their semantics are entity-resolution-engineer's; the code, serialization and stable forms are
// domain-engineer's. Shared source for core (Scala 3) and core212 (Scala 2.12).
//
// Label constants (record 619 ruling N1): the values below are bound to the label
// `llm-adjudication-v1`. No configuration, flag, property or environment variable selects or
// changes them; a change needs a successor label.

/** The constants of the label `llm-adjudication-v1` (section 4 and section 5). */
object LlmAdjudicationLabel {

  /** The adjudication policy label, the `policyVersion` of every record and cache key. */
  val PolicyVersion: String = "llm-adjudication-v1"

  /** The stub's model label (section 5, "Identity"). A label, not a model. */
  val StubModelVersion: String = "llm-offline-stub-v1"

  /** The stub's prompt label (section 5). The stub reads no prompt, so it has no prompt SHA-256. */
  val StubPromptVersion: String = "llm-offline-stub-noprompt-v1"

  /** The stub record's `provenance.producer` (section 5, "Stub record"). */
  val StubProducer: String = "LlmOfflineStubAdjudicator"

  /** Section 3 check 1: the largest output, in bytes, whitespace included. */
  val MaxOutputBytes: Int = 4096

  /** Section 1 item 3: the largest request canonical form, in bytes (live only). */
  val MaxRequestBytes: Int = 16384

  /** Section 2.2: the most `reasons` items. */
  val MaxReasons: Int = 6

  /** The `adjudicationRef` prefix (section 4). */
  val RefPrefix: String = "adj1:"
}

/** A model verdict (section 2.4). */
sealed abstract class AdjudicationVerdict(val wire: String) extends WireEnum

object AdjudicationVerdict extends WireEnumCompanion[AdjudicationVerdict]("AdjudicationVerdict") {
  case object Accept extends AdjudicationVerdict("ACCEPT")
  case object Reject extends AdjudicationVerdict("REJECT")
  case object Abstain extends AdjudicationVerdict("ABSTAIN")

  val values: Vector[AdjudicationVerdict] = Vector(Accept, Reject, Abstain)
}

/** The verdict member of a record: the validated verdict, or INVALID (section 2.3). */
sealed abstract class RecordedVerdict(val wire: String) extends WireEnum

object RecordedVerdict extends WireEnumCompanion[RecordedVerdict]("RecordedVerdict") {
  case object Accept extends RecordedVerdict("ACCEPT")
  case object Reject extends RecordedVerdict("REJECT")
  case object Abstain extends RecordedVerdict("ABSTAIN")
  case object Invalid extends RecordedVerdict("INVALID")

  val values: Vector[RecordedVerdict] = Vector(Accept, Reject, Abstain, Invalid)

  def of(v: AdjudicationVerdict): RecordedVerdict =
    v match {
      case AdjudicationVerdict.Accept  => Accept
      case AdjudicationVerdict.Reject  => Reject
      case AdjudicationVerdict.Abstain => Abstain
    }
}

/** The closed reason list of section 2.4, in the order of its table. */
sealed abstract class AdjudicationReason(val wire: String) extends WireEnum

object AdjudicationReason extends WireEnumCompanion[AdjudicationReason]("AdjudicationReason") {
  case object TitleAgrees extends AdjudicationReason("TITLE_AGREES")
  case object TitleDisagrees extends AdjudicationReason("TITLE_DISAGREES")
  case object AuthorsAgree extends AdjudicationReason("AUTHORS_AGREE")
  case object AuthorsDisagree extends AdjudicationReason("AUTHORS_DISAGREE")
  case object YearAgrees extends AdjudicationReason("YEAR_AGREES")
  case object YearDisagrees extends AdjudicationReason("YEAR_DISAGREES")
  case object NameAgrees extends AdjudicationReason("NAME_AGREES")
  case object NameDisagrees extends AdjudicationReason("NAME_DISAGREES")
  case object CoauthorsAgree extends AdjudicationReason("COAUTHORS_AGREE")
  case object VersionDifference extends AdjudicationReason("VERSION_DIFFERENCE")
  case object InsufficientEvidence extends AdjudicationReason("INSUFFICIENT_EVIDENCE")
  case object RecordsContradict extends AdjudicationReason("RECORDS_CONTRADICT")

  val values: Vector[AdjudicationReason] = Vector(
    TitleAgrees,
    TitleDisagrees,
    AuthorsAgree,
    AuthorsDisagree,
    YearAgrees,
    YearDisagrees,
    NameAgrees,
    NameDisagrees,
    CoauthorsAgree,
    VersionDifference,
    InsufficientEvidence,
    RecordsContradict
  )

  /** The reasons for "different" (section 3 check 10 (a) and (b)). */
  val Disagreements: Vector[AdjudicationReason] =
    Vector(TitleDisagrees, AuthorsDisagree, YearDisagrees, NameDisagrees, RecordsContradict)

  /** The reasons that apply to MENTION_MENTION only (section 2.4; check 10 (d)). */
  val MentionOnly: Vector[AdjudicationReason] = Vector(NameAgrees, NameDisagrees, CoauthorsAgree)
}

/** The `validation` member of a record: VALID or the first failure code of section 3. */
sealed abstract class AdjudicationValidation(val wire: String) extends WireEnum

object AdjudicationValidation
    extends WireEnumCompanion[AdjudicationValidation]("AdjudicationValidation") {
  case object Valid extends AdjudicationValidation("VALID")
  case object OutputTooLarge extends AdjudicationValidation("OUTPUT_TOO_LARGE")
  case object NotUtf8 extends AdjudicationValidation("NOT_UTF8")
  case object NotJson extends AdjudicationValidation("NOT_JSON")
  case object MemberSet extends AdjudicationValidation("MEMBER_SET")
  case object TypeMismatch extends AdjudicationValidation("TYPE")
  case object SchemaVersion extends AdjudicationValidation("SCHEMA_VERSION")
  case object IdEchoMismatch extends AdjudicationValidation("ID_ECHO_MISMATCH")
  case object VerdictEnum extends AdjudicationValidation("VERDICT_ENUM")
  case object Reasons extends AdjudicationValidation("REASONS")
  case object ReasonsInconsistent extends AdjudicationValidation("REASONS_INCONSISTENT")
  case object Transport extends AdjudicationValidation("TRANSPORT")

  /** VALID, then checks 1 to 11 in the order of section 3. */
  val values: Vector[AdjudicationValidation] = Vector(
    Valid,
    OutputTooLarge,
    NotUtf8,
    NotJson,
    MemberSet,
    TypeMismatch,
    SchemaVersion,
    IdEchoMismatch,
    VerdictEnum,
    Reasons,
    ReasonsInconsistent,
    Transport
  )
}

/** The `evidenceClass` of a record (section 2.3). */
sealed abstract class AdjudicationEvidenceClass(val wire: String) extends WireEnum

object AdjudicationEvidenceClass
    extends WireEnumCompanion[AdjudicationEvidenceClass]("AdjudicationEvidenceClass") {
  case object SyntheticOffline extends AdjudicationEvidenceClass("SYNTHETIC_OFFLINE")
  case object LiveModel extends AdjudicationEvidenceClass("LIVE_MODEL")

  val values: Vector[AdjudicationEvidenceClass] = Vector(SyntheticOffline, LiveModel)
}

/** One `llm-adjudication-output-v1` object (section 2.2), as a typed value.
  *
  * The codec checks only what one object can show: the member set, the member types, the schema
  * version, the verdict enum and the reasons rule (closed list, distinct, at most 6), in the item
  * order received (section 2.3, domain note N11). The echo equality (check 7) and the verdict and
  * kind consistency (check 10) need the request, so they are the validator's
  * (`scholarchain.matching.LlmOutputValidator`), which is the only reader of raw model bytes. The
  * three echoes are kept as decoded strings, because they are compared with the request as decoded
  * strings (section 2.2, "Echo equality"), not parsed as IDs.
  */
sealed abstract case class LlmAdjudicationOutput(
    candidateId: String,
    leftId: String,
    rightId: String,
    verdict: AdjudicationVerdict,
    reasons: Vector[AdjudicationReason]
) {
  def schemaVersion: String = LlmAdjudicationOutput.schemaVersion
}

object LlmAdjudicationOutput extends WireCodec[LlmAdjudicationOutput] {
  val typeName = "LlmAdjudicationOutput"
  val schemaVersion = "llm-adjudication-output-v1"

  /** The six members, in the order this codec writes them. Any order is read (section 2.2). */
  val Members: Vector[String] =
    Vector("schemaVersion", "candidateId", "leftId", "rightId", "verdict", "reasons")

  def create(
      candidateId: String,
      leftId: String,
      rightId: String,
      verdict: AdjudicationVerdict,
      reasons: Vector[AdjudicationReason]
  ): Either[Vector[ValidationError], LlmAdjudicationOutput] =
    Validated.build[LlmAdjudicationOutput](
      new LlmAdjudicationOutput(candidateId, leftId, rightId, verdict, reasons) {}
    )(validate)

  private def wellFormed(e: Errors, path: String, v: String): Unit =
    if (v == null) e.add(path, "must not be null")
    else if (!Text.isWellFormed(v)) e.add(path, "contains an unpaired surrogate")

  def validate(v: LlmAdjudicationOutput): Vector[ValidationError] = {
    val e = new Errors
    wellFormed(e, "candidateId", v.candidateId)
    wellFormed(e, "leftId", v.leftId)
    wellFormed(e, "rightId", v.rightId)
    e.when(v.verdict == null, "verdict", "must not be null")
    if (ResolutionLex.hasNull(v.reasons)) e.add("reasons", "must not be or hold null")
    else {
      e.when(
        v.reasons.size > LlmAdjudicationLabel.MaxReasons,
        "reasons",
        "holds at most " + LlmAdjudicationLabel.MaxReasons + " items"
      )
      e.when(v.reasons.distinct.size != v.reasons.size, "reasons", "must not repeat an item")
    }
    e.result
  }

  protected def encodeFields(v: LlmAdjudicationOutput): Vector[(String, WireValue)] =
    Vector(
      "candidateId" -> Enc.str(v.candidateId),
      "leftId" -> Enc.str(v.leftId),
      "rightId" -> Enc.str(v.rightId),
      "verdict" -> Enc.str(v.verdict.wire),
      "reasons" -> Enc.strings(v.reasons.map(_.wire))
    )

  protected def decodeFields(r: ObjReader): LlmAdjudicationOutput = {
    val candidateId = r.string("candidateId")
    val leftId = r.string("leftId")
    val rightId = r.string("rightId")
    val verdict = r.enumValue("verdict", AdjudicationVerdict)
    val reasons = r.enumVector("reasons", AdjudicationReason)
    r.finish()
    built(r)(create(candidateId, leftId, rightId, verdict, reasons))
  }
}

/** One `llm-adjudication-record-v1` (section 2.3): one cache entry.
  *
  * Members, all present, in the order of `Members`, null as JSON null. Rules checked here:
  *   - `cacheKey` and `inputHash` 64 lowercase hex; `adjudicationRef` is `adj1:` and the first 32
  *     hex characters of `cacheKey` (section 4); `promptSha256` null or 64 lowercase hex, never
  *     `sha256:`-prefixed (section 4, "Hash forms"); `requestTextSha256` and `rawOutputSha256` null
  *     or `sha256:` and 64 lowercase hex;
  *   - `policyVersion` is `llm-adjudication-v1`; `promptVersion` and `modelVersion` version labels;
  *     `candidateId` an `mc1` ID;
  *   - `validation` VALID exactly when `verdict` is not INVALID; an INVALID record has no reasons;
  *     `reasons` distinct, at most 6, kept in the received order (N11);
  *   - SYNTHETIC_OFFLINE: exactly the stub record of section 5 (the stub identity, null prompt and
  *     audit hashes, VALID, ABSTAIN, [INSUFFICIENT_EVIDENCE], and the exact stub provenance members
  *     with two sources);
  *   - LIVE_MODEL: `promptSha256` and `requestTextSha256` present; `rawOutputSha256` present unless
  *     the code is TRANSPORT (a failed call may have no body). Not authorized under this label; the
  *     codec reads it so that a future cache-reading adjudicator has a contract.
  */
sealed abstract case class LlmAdjudicationRecord(
    cacheKey: String,
    adjudicationRef: String,
    inputHash: String,
    policyVersion: String,
    promptVersion: String,
    promptSha256: Option[String],
    modelVersion: String,
    candidateId: MatchCandidateId,
    requestTextSha256: Option[String],
    rawOutputSha256: Option[String],
    validation: AdjudicationValidation,
    verdict: RecordedVerdict,
    reasons: Vector[AdjudicationReason],
    evidenceClass: AdjudicationEvidenceClass,
    provenance: Provenance
) {
  def schemaVersion: String = LlmAdjudicationRecord.schemaVersion
}

object LlmAdjudicationRecord extends WireCodec[LlmAdjudicationRecord] {
  val typeName = "LlmAdjudicationRecord"
  val schemaVersion = "llm-adjudication-record-v1"

  val Members: Vector[String] = Vector(
    "schemaVersion",
    "cacheKey",
    "adjudicationRef",
    "inputHash",
    "policyVersion",
    "promptVersion",
    "promptSha256",
    "modelVersion",
    "candidateId",
    "requestTextSha256",
    "rawOutputSha256",
    "validation",
    "verdict",
    "reasons",
    "evidenceClass",
    "provenance"
  )

  def create(
      cacheKey: String,
      adjudicationRef: String,
      inputHash: String,
      policyVersion: String,
      promptVersion: String,
      promptSha256: Option[String],
      modelVersion: String,
      candidateId: MatchCandidateId,
      requestTextSha256: Option[String],
      rawOutputSha256: Option[String],
      validation: AdjudicationValidation,
      verdict: RecordedVerdict,
      reasons: Vector[AdjudicationReason],
      evidenceClass: AdjudicationEvidenceClass,
      provenance: Provenance
  ): Either[Vector[ValidationError], LlmAdjudicationRecord] =
    Validated.build[LlmAdjudicationRecord](
      new LlmAdjudicationRecord(
        cacheKey,
        adjudicationRef,
        inputHash,
        policyVersion,
        promptVersion,
        promptSha256,
        modelVersion,
        candidateId,
        requestTextSha256,
        rawOutputSha256,
        validation,
        verdict,
        reasons,
        evidenceClass,
        provenance
      ) {}
    )(validate)

  /** True for `adj1:` followed by 32 lowercase hex characters. */
  def isAdjudicationRef(s: String): Boolean =
    s != null && s.length == LlmAdjudicationLabel.RefPrefix.length + 32 &&
      s.startsWith(LlmAdjudicationLabel.RefPrefix) &&
      IdGrammar.isLowerHex(s, LlmAdjudicationLabel.RefPrefix.length)

  def validate(v: LlmAdjudicationRecord): Vector[ValidationError] = {
    val e = new Errors
    e.when(!ResolutionLex.isHex64(v.cacheKey), "cacheKey", "must be 64 lowercase hex")
    e.when(!ResolutionLex.isHex64(v.inputHash), "inputHash", "must be 64 lowercase hex")
    e.when(
      !isAdjudicationRef(v.adjudicationRef),
      "adjudicationRef",
      "must be adj1: and 32 lowercase hex"
    )
    if (ResolutionLex.isHex64(v.cacheKey) && isAdjudicationRef(v.adjudicationRef))
      e.when(
        v.adjudicationRef != LlmAdjudicationLabel.RefPrefix + v.cacheKey.substring(0, 32),
        "adjudicationRef",
        "must be adj1: and the first 32 hex characters of cacheKey"
      )
    e.when(
      v.policyVersion != LlmAdjudicationLabel.PolicyVersion,
      "policyVersion",
      "must be " + LlmAdjudicationLabel.PolicyVersion
    )
    e.versionLabel("promptVersion", v.promptVersion)
    ResolutionLex.noNullOption(e, "promptSha256", v.promptSha256)
    if (!ResolutionLex.isNullOption(v.promptSha256))
      v.promptSha256.foreach(h =>
        e.when(!ResolutionLex.isHex64(h), "promptSha256", "must be 64 lowercase hex, no prefix")
      )
    e.versionLabel("modelVersion", v.modelVersion)
    e.when(v.candidateId == null, "candidateId", "must not be null")
    e.optTextHash("requestTextSha256", v.requestTextSha256)
    e.optTextHash("rawOutputSha256", v.rawOutputSha256)
    e.when(v.validation == null, "validation", "must not be null")
    e.when(v.verdict == null, "verdict", "must not be null")
    e.when(v.evidenceClass == null, "evidenceClass", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (ResolutionLex.hasNull(v.reasons)) e.add("reasons", "must not be or hold null")
    if (e.result.isEmpty) {
      val valid = v.validation == AdjudicationValidation.Valid
      e.when(
        valid == (v.verdict == RecordedVerdict.Invalid),
        "verdict",
        "is INVALID exactly when validation is not VALID"
      )
      e.when(!valid && v.reasons.nonEmpty, "reasons", "must be empty when the output is invalid")
      e.when(
        v.reasons.size > LlmAdjudicationLabel.MaxReasons,
        "reasons",
        "holds at most " + LlmAdjudicationLabel.MaxReasons + " items"
      )
      e.when(v.reasons.distinct.size != v.reasons.size, "reasons", "must not repeat an item")
      v.evidenceClass match {
        case AdjudicationEvidenceClass.SyntheticOffline => stubRules(e, v)
        case AdjudicationEvidenceClass.LiveModel        =>
          e.when(v.promptSha256.isEmpty, "promptSha256", "is required on a LIVE_MODEL record")
          e.when(
            v.requestTextSha256.isEmpty,
            "requestTextSha256",
            "is required on a LIVE_MODEL record"
          )
          e.when(
            v.rawOutputSha256.isEmpty && v.validation != AdjudicationValidation.Transport,
            "rawOutputSha256",
            "is required on a LIVE_MODEL record unless the code is TRANSPORT"
          )
          e.when(
            v.modelVersion == LlmAdjudicationLabel.StubModelVersion,
            "modelVersion",
            "a LIVE_MODEL record never carries the stub's model label"
          )
      }
    }
    e.result
  }

  private def stubRules(e: Errors, v: LlmAdjudicationRecord): Unit = {
    val L = LlmAdjudicationLabel
    def must(bad: Boolean, path: String, what: String): Unit =
      e.when(bad, path, "must be " + what + " on a SYNTHETIC_OFFLINE (stub) record")
    must(v.promptVersion != L.StubPromptVersion, "promptVersion", L.StubPromptVersion)
    must(v.promptSha256.isDefined, "promptSha256", "null")
    must(v.modelVersion != L.StubModelVersion, "modelVersion", L.StubModelVersion)
    must(v.requestTextSha256.isDefined, "requestTextSha256", "null")
    must(v.rawOutputSha256.isDefined, "rawOutputSha256", "null")
    must(v.validation != AdjudicationValidation.Valid, "validation", "VALID")
    must(v.verdict != RecordedVerdict.Abstain, "verdict", "ABSTAIN")
    must(
      v.reasons != Vector(AdjudicationReason.InsufficientEvidence),
      "reasons",
      "[INSUFFICIENT_EVIDENCE]"
    )
    val p = v.provenance
    must(p.producer != L.StubProducer, "provenance.producer", L.StubProducer)
    must(p.sources.size != 2, "provenance.sources", "the decision's two sources")
    must(p.sourcesPointer.isDefined, "provenance.sourcesPointer", "null")
    must(!p.policyVersion.contains(L.PolicyVersion), "provenance.policyVersion", L.PolicyVersion)
    must(
      !p.modelVersion.contains(L.StubModelVersion),
      "provenance.modelVersion",
      L.StubModelVersion
    )
    must(
      !p.promptVersion.contains(L.StubPromptVersion),
      "provenance.promptVersion",
      L.StubPromptVersion
    )
    must(p.textHash.isDefined, "provenance.textHash", "null")
  }

  protected def encodeFields(v: LlmAdjudicationRecord): Vector[(String, WireValue)] =
    Vector(
      "cacheKey" -> Enc.str(v.cacheKey),
      "adjudicationRef" -> Enc.str(v.adjudicationRef),
      "inputHash" -> Enc.str(v.inputHash),
      "policyVersion" -> Enc.str(v.policyVersion),
      "promptVersion" -> Enc.str(v.promptVersion),
      "promptSha256" -> Enc.optional(v.promptSha256)(Enc.str),
      "modelVersion" -> Enc.str(v.modelVersion),
      "candidateId" -> Enc.str(v.candidateId.value),
      "requestTextSha256" -> Enc.optional(v.requestTextSha256)(Enc.str),
      "rawOutputSha256" -> Enc.optional(v.rawOutputSha256)(Enc.str),
      "validation" -> Enc.str(v.validation.wire),
      "verdict" -> Enc.str(v.verdict.wire),
      "reasons" -> Enc.strings(v.reasons.map(_.wire)),
      "evidenceClass" -> Enc.str(v.evidenceClass.wire),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): LlmAdjudicationRecord = {
    val cacheKey = r.string("cacheKey")
    val adjudicationRef = r.string("adjudicationRef")
    val inputHash = r.string("inputHash")
    val policyVersion = r.string("policyVersion")
    val promptVersion = r.string("promptVersion")
    val promptSha256 = r.optString("promptSha256")
    val modelVersion = r.string("modelVersion")
    val candidateId = r.id("candidateId", MatchCandidateId)
    val requestTextSha256 = r.optString("requestTextSha256")
    val rawOutputSha256 = r.optString("rawOutputSha256")
    val validation = r.enumValue("validation", AdjudicationValidation)
    val verdict = r.enumValue("verdict", RecordedVerdict)
    val reasons = r.enumVector("reasons", AdjudicationReason)
    val evidenceClass = r.enumValue("evidenceClass", AdjudicationEvidenceClass)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        cacheKey,
        adjudicationRef,
        inputHash,
        policyVersion,
        promptVersion,
        promptSha256,
        modelVersion,
        candidateId,
        requestTextSha256,
        rawOutputSha256,
        validation,
        verdict,
        reasons,
        evidenceClass,
        provenance
      )
    )
  }

  /** A record line: strict UTF-8, decodes, and is the canonical encoding of the decoded record. */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], LlmAdjudicationRecord] =
    ResolutionWire.decodeLine(this, line)
}
