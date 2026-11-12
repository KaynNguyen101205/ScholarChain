package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scholarchain.domain.{LlmAdjudicationLabel, StrictUtf8}

final case class PolicyPin(
    label: String,
    path: String,
    sha256: String,
    status: String,
    acceptanceRecord: String
)
final case class FilePin(path: String, sha256: String)
final case class PromptPin(
    pinPath: String,
    pinSha256: String,
    promptVersion: String,
    promptPath: String,
    promptSha256: String
)
final case class AdjudicatorPin(
    policyVersion: String,
    promptVersion: String,
    modelVersion: String,
    promptSha256: String,
    maxAdjudicationsPerFill: String,
    promptPin: PromptPin
)
final case class ThresholdPin(
    thresholdSetVersion: String,
    tA: Long,
    tL: Long,
    tR: Long,
    gS: Long,
    scoreFunction: String,
    guards: Vector[String]
)
final case class CodePin(
    commit: String,
    cleanTrees: Vector[String],
    cleanTreeStatement: String,
    scorerSources: Vector[FilePin],
    toolSources: Vector[FilePin],
    j10BuildVariant: String
)
final case class ContractPin(name: String, pin: String)
final case class RunBinding(
    baseRunId: String,
    baseCompletionSha256: String,
    decisionRunId: String,
    dcSha256: String,
    dcEvidenceClass: String,
    decisionFiles: Vector[FilePin],
    runOutcomeSha256: String,
    j11RunId: String,
    j11CompletionSha256: String,
    j11EvidenceClass: String
)
final case class SetPin(
    set: String,
    binding: Option[RunBinding],
    notEvaluableReason: Option[String],
    zipSha256: Option[String],
    membershipSha256: String,
    keyLineSha256: Option[String]
)
final case class DevelopmentPin(
    selected: Boolean,
    statement: String,
    selectionToolSha256: Option[String],
    reviewRecord: Option[String],
    selectionReportSha256: Option[String],
    membershipSha256: Option[String],
    selectedByKind: Map[String, Long],
    exclusionsByKind: Map[String, Map[String, Long]],
    intersections: Map[String, Map[String, Long]]
)
final case class LeakagePin(
    l1Record: String,
    l2Record: String,
    l3ScanToolSha256: String,
    l3Counts: Map[String, Long],
    l4Statement: String
)
final case class GridPin(
    accept: Vector[Long],
    reject: Vector[Long],
    tl: Vector[Long],
    gs: Vector[Long],
    errorSalt: String
)

/** `er-evaluation-freeze-v1` (EV §8). Written and committed before any label is read. It holds no
  * candidate ID (review 577 N10).
  */
final case class FreezeManifest(
    evidenceClass: String,
    writtenAtUtc: String,
    policies: Vector[PolicyPin],
    laPinnedSha256: String,
    thresholds: ThresholdPin,
    adjudicator: AdjudicatorPin,
    code: CodePin,
    featureSetVersion: String,
    blockingPolicyVersion: String,
    contracts: Vector[ContractPin],
    sets: Vector[SetPin],
    development: DevelopmentPin,
    leakage: LeakagePin,
    grid: GridPin
) {
  def policy(label: String): Option[PolicyPin] = policies.find(_.label == label)
  def set(name: String): Option[SetPin] = sets.find(_.set == name)
}

object FreezeManifest {

  val SchemaVersion = "er-evaluation-freeze-v1"

  val RequiredPolicies: Vector[String] = Vector(
    "match-scoring-v1",
    "llm-adjudication-v1",
    "er-evaluation-v1",
    "candidate-features-v1",
    "blocking-key-v1",
    "researcher-resolution-v1"
  )

  /** Evaluate mode refuses unless each of these is recorded in the freeze manifest as ACCEPTED with
    * an acceptance record (work order 643 item 15 adds `er-evaluation-v1`). The check reads the
    * manifest's recorded status, acceptance record and SHA-256, and the binding check compares the
    * file bytes with that SHA-256; no policy's Status row is ever parsed (EV: "no rule reads this
    * row").
    */
  val PoliciesNeedingAcceptance: Vector[String] =
    Vector(
      "match-scoring-v1",
      "llm-adjudication-v1",
      "er-evaluation-v1",
      "researcher-resolution-v1"
    )
  val RrAcceptedSha256 = "d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"
  val RequiredContracts: Vector[String] = Vector(
    "match-decision-v2",
    "match-candidate-v1",
    "provenance-v1",
    "decision-run-completion-v1",
    "resolution-run-completion-v1"
  )
  val CleanTrees: Vector[String] =
    Vector("modules/core", "modules/hadoop", "modules/entity-resolution")
  val Guards: Vector[String] =
    Vector("P-SINGLE-GROUP-GUARD", "P-SIDE-CONFLICT-GUARD", "P-SAME-WORK-POSITION-GUARD")
  // The stub identity comes from the core label constants (record 664; work order 643 item 16).
  val StubModelVersion: String = LlmAdjudicationLabel.StubModelVersion
  val StubPromptVersion: String = LlmAdjudicationLabel.StubPromptVersion
  val AdjudicationPolicyVersion: String = LlmAdjudicationLabel.PolicyVersion
  val PromptPinPath = "prompts/adjudication/llm-adjudication-v1/prompt-pin.json"

  /** The live prompt pin (records 632 and 651): `prompt.md` of label `llm-adjudication-prompt-v3`.
    * Labels v1 and v2 are retired. The stub reads no prompt; this pin binds the bytes only.
    */
  val PinnedPromptSha256 = "d83c7721b2a16ba3256226b914692fc7be38ef79154a824f9de93093cd781ded"
  val PinnedPromptVersion = "llm-adjudication-prompt-v3"
  val IntersectionKeys: Vector[String] =
    Vector("candidateId", "K", "P", "dblpKey", "openalexWorkId")
  val ProtectedLists: Vector[String] = Vector("vs24", "vs176")
  val ExclusionReasons: Vector[String] = Vector("a", "b", "c", "d")
  val L3RefusingClasses: Vector[String] = Vector("prompts", "policy", "fixtures")
  val L3Classes: Vector[String] = L3RefusingClasses ++ Vector("testResources", "other")

  /** Constants of EV §1.1 that a REAL manifest must carry. The `4e` digest is checked only by its
    * published prefix and suffix: its full value is open (review 577 N10).
    */
  object Real {
    val SetB2 = "b2"
    val SetFourE = "4e"
    val B2BaseRun = "run-5ab20000000000000000000000003d0a"
    val B2Membership = "6f5902db8b952bc7a248988a7dc00b1c2c1eff0b6dd0d377e49d411008430c93"
    val B2KeyLine = "0a29a47b7393ea0999deb6ba0262d03666053612e2cec312ff794703497cfd00"
    val B2Zip = "9c632e4dbdba1a53d5e54db19162abb82ec4ed7e99937f91d01d818f2bf6e96c"
    val FourEBaseRun = "run-4e000000000000000000000000000d0a"
    val FourEMembershipPrefix = "3f1e11fa"
    val FourEMembershipSuffix = "49a4"
  }

  /** ID shapes refused anywhere in the manifest, keys included (review 577 N10; review 605 finding
    * 8). Every structured member (digests, run IDs, labels, repository-relative paths) has a fixed
    * form that none of these matches, so the scan covers the free-text members (statements, record
    * references, reasons) without naming them. A match is reported by its class only, never by
    * value.
    */
  private val IdShapes: Vector[(scala.util.matching.Regex, String)] = Vector(
    "mc1:[0-9a-f]{32}".r -> "a candidate ID",
    "mnt1:[0-9a-f]{32}".r -> "a mention ID",
    "(?<![A-Za-z0-9])(dblp|openalex):".r -> "a dblp: or openalex: work ID",
    "(?<![A-Za-z0-9])W[0-9]{4,}(?![0-9])".r -> "an OpenAlex work ID (W<digits>)",
    "(?<![A-Za-z0-9])A[0-9]{4,}(?![0-9])".r -> "an OpenAlex author ID (A<digits>)",
    ("(?<![A-Za-z0-9_./-])(conf|journals|books|series|reference|phd|ms|tr|homepages|persons|www)" +
      "/[A-Za-z0-9_.-]+/[^\\s]+").r -> "a DBLP key"
  )

  /** The ID classes found in `texts`, in `IdShapes` order. */
  def idClassesIn(texts: Vector[String]): Vector[String] =
    IdShapes.collect {
      case (shape, what) if texts.exists(t => shape.findFirstIn(t).isDefined) => what
    }

  private val Commit = "^[0-9a-f]{40}$".r
  private val RunIdShape = "^run-[0-9a-f]{32}$".r
  private val Utc = "^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$".r

  // ---- JSON ----------------------------------------------------------------------------------

  private def strs(v: Vector[String]): ujson.Value = ujson.Arr.from(v.map(ujson.Str(_)))
  private def longs(v: Vector[Long]): ujson.Value =
    ujson.Arr.from(v.map(x => ujson.Num(x.toDouble)))
  private def opt(v: Option[String]): ujson.Value = v.fold[ujson.Value](ujson.Null)(ujson.Str(_))
  private def counts(m: Map[String, Long]): ujson.Value =
    ujson.Obj.from(m.toVector.sortBy(_._1).map { case (k, v) => k -> ujson.Num(v.toDouble) })
  private def filePins(v: Vector[FilePin]): ujson.Value =
    ujson.Arr.from(v.map(f => ujson.Obj("path" -> f.path, "sha256" -> f.sha256)))

  def toJson(m: FreezeManifest): ujson.Value = ujson.Obj(
    "schemaVersion" -> SchemaVersion,
    "evidenceClass" -> m.evidenceClass,
    "writtenAtUtc" -> m.writtenAtUtc,
    "policies" -> ujson.Arr.from(m.policies.map { p =>
      ujson.Obj(
        "label" -> p.label,
        "path" -> p.path,
        "sha256" -> p.sha256,
        "status" -> p.status,
        "acceptanceRecord" -> p.acceptanceRecord
      )
    }),
    "laPinnedSha256" -> m.laPinnedSha256,
    "thresholds" -> ujson.Obj(
      "thresholdSetVersion" -> m.thresholds.thresholdSetVersion,
      "T_A" -> m.thresholds.tA.toDouble,
      "T_L" -> m.thresholds.tL.toDouble,
      "T_R" -> m.thresholds.tR.toDouble,
      "G_S" -> m.thresholds.gS.toDouble,
      "scoreFunction" -> m.thresholds.scoreFunction,
      "guards" -> strs(m.thresholds.guards)
    ),
    "adjudicator" -> ujson.Obj(
      "policyVersion" -> m.adjudicator.policyVersion,
      "promptVersion" -> m.adjudicator.promptVersion,
      "modelVersion" -> m.adjudicator.modelVersion,
      "promptSha256" -> m.adjudicator.promptSha256,
      "maxAdjudicationsPerFill" -> m.adjudicator.maxAdjudicationsPerFill,
      "promptPin" -> ujson.Obj(
        "pinPath" -> m.adjudicator.promptPin.pinPath,
        "pinSha256" -> m.adjudicator.promptPin.pinSha256,
        "promptVersion" -> m.adjudicator.promptPin.promptVersion,
        "promptPath" -> m.adjudicator.promptPin.promptPath,
        "promptSha256" -> m.adjudicator.promptPin.promptSha256
      )
    ),
    "code" -> ujson.Obj(
      "commit" -> m.code.commit,
      "cleanTrees" -> strs(m.code.cleanTrees),
      "cleanTreeStatement" -> m.code.cleanTreeStatement,
      "scorerSources" -> filePins(m.code.scorerSources),
      "toolSources" -> filePins(m.code.toolSources),
      "j10BuildVariant" -> m.code.j10BuildVariant
    ),
    "featureSetVersion" -> m.featureSetVersion,
    "blockingPolicyVersion" -> m.blockingPolicyVersion,
    "contracts" -> ujson.Arr.from(
      m.contracts.map(c => ujson.Obj("name" -> c.name, "pin" -> c.pin))
    ),
    "sets" -> ujson.Arr.from(m.sets.map { s =>
      ujson.Obj(
        "set" -> s.set,
        "binding" -> s.binding.fold[ujson.Value](ujson.Null) { b =>
          ujson.Obj(
            "baseRunId" -> b.baseRunId,
            "baseCompletionSha256" -> b.baseCompletionSha256,
            "decisionRunId" -> b.decisionRunId,
            "dcSha256" -> b.dcSha256,
            "dcEvidenceClass" -> b.dcEvidenceClass,
            "decisionFiles" -> filePins(b.decisionFiles),
            "runOutcomeSha256" -> b.runOutcomeSha256,
            "j11RunId" -> b.j11RunId,
            "j11CompletionSha256" -> b.j11CompletionSha256,
            "j11EvidenceClass" -> b.j11EvidenceClass
          )
        },
        "notEvaluableReason" -> opt(s.notEvaluableReason),
        "zipSha256" -> opt(s.zipSha256),
        "membershipSha256" -> s.membershipSha256,
        "keyLineSha256" -> opt(s.keyLineSha256)
      )
    }),
    "development" -> ujson.Obj(
      "selected" -> m.development.selected,
      "statement" -> m.development.statement,
      "selectionToolSha256" -> opt(m.development.selectionToolSha256),
      "reviewRecord" -> opt(m.development.reviewRecord),
      "selectionReportSha256" -> opt(m.development.selectionReportSha256),
      "membershipSha256" -> opt(m.development.membershipSha256),
      "selectedByKind" -> counts(m.development.selectedByKind),
      "exclusionsByKind" -> ujson.Obj.from(
        m.development.exclusionsByKind.toVector.sortBy(_._1).map { case (k, v) => k -> counts(v) }
      ),
      "intersections" -> ujson.Obj.from(
        m.development.intersections.toVector.sortBy(_._1).map { case (k, v) => k -> counts(v) }
      )
    ),
    "leakageGuard" -> ujson.Obj(
      "l1Record" -> m.leakage.l1Record,
      "l2Record" -> m.leakage.l2Record,
      "l3ScanToolSha256" -> m.leakage.l3ScanToolSha256,
      "l3CountsByPathClass" -> counts(m.leakage.l3Counts),
      "l4Statement" -> m.leakage.l4Statement
    ),
    "grid" -> ujson.Obj(
      "accept" -> longs(m.grid.accept),
      "reject" -> longs(m.grid.reject),
      "tl" -> longs(m.grid.tl),
      "gs" -> longs(m.grid.gs),
      "errorSalt" -> m.grid.errorSalt
    )
  )

  /** The manifest bytes: ujson with two-space indentation, plus one LF. */
  def write(m: FreezeManifest): Array[Byte] =
    (ujson.write(toJson(m), indent = 2) + "\n").getBytes(StandardCharsets.UTF_8)

  private def ostr(v: ujson.Value): Option[String] = if (v.isNull) None else Some(v.str)
  private def lmap(v: ujson.Value): Map[String, Long] =
    v.obj.toVector.map { case (k, x) => k -> x.num.toLong }.toMap
  private def pins(v: ujson.Value): Vector[FilePin] =
    v.arr.toVector.map(f => FilePin(f("path").str, f("sha256").str))

  private def fromJson(v: ujson.Value): FreezeManifest = {
    require(v("schemaVersion").str == SchemaVersion)
    val t = v("thresholds")
    val a = v("adjudicator")
    val pp = a("promptPin")
    val c = v("code")
    val d = v("development")
    val l = v("leakageGuard")
    val g = v("grid")
    FreezeManifest(
      v("evidenceClass").str,
      v("writtenAtUtc").str,
      v("policies").arr.toVector.map(p =>
        PolicyPin(
          p("label").str,
          p("path").str,
          p("sha256").str,
          p("status").str,
          p("acceptanceRecord").str
        )
      ),
      v("laPinnedSha256").str,
      ThresholdPin(
        t("thresholdSetVersion").str,
        t("T_A").num.toLong,
        t("T_L").num.toLong,
        t("T_R").num.toLong,
        t("G_S").num.toLong,
        t("scoreFunction").str,
        t("guards").arr.toVector.map(_.str)
      ),
      AdjudicatorPin(
        a("policyVersion").str,
        a("promptVersion").str,
        a("modelVersion").str,
        a("promptSha256").str,
        a("maxAdjudicationsPerFill").str,
        PromptPin(
          pp("pinPath").str,
          pp("pinSha256").str,
          pp("promptVersion").str,
          pp("promptPath").str,
          pp("promptSha256").str
        )
      ),
      CodePin(
        c("commit").str,
        c("cleanTrees").arr.toVector.map(_.str),
        c("cleanTreeStatement").str,
        pins(c("scorerSources")),
        pins(c("toolSources")),
        c("j10BuildVariant").str
      ),
      v("featureSetVersion").str,
      v("blockingPolicyVersion").str,
      v("contracts").arr.toVector.map(x => ContractPin(x("name").str, x("pin").str)),
      v("sets").arr.toVector.map { s =>
        val b = s("binding")
        SetPin(
          s("set").str,
          if (b.isNull) None
          else
            Some(
              RunBinding(
                b("baseRunId").str,
                b("baseCompletionSha256").str,
                b("decisionRunId").str,
                b("dcSha256").str,
                b("dcEvidenceClass").str,
                pins(b("decisionFiles")),
                b("runOutcomeSha256").str,
                b("j11RunId").str,
                b("j11CompletionSha256").str,
                b("j11EvidenceClass").str
              )
            ),
          ostr(s("notEvaluableReason")),
          ostr(s("zipSha256")),
          s("membershipSha256").str,
          ostr(s("keyLineSha256"))
        )
      },
      DevelopmentPin(
        d("selected").bool,
        d("statement").str,
        ostr(d("selectionToolSha256")),
        ostr(d("reviewRecord")),
        ostr(d("selectionReportSha256")),
        ostr(d("membershipSha256")),
        lmap(d("selectedByKind")),
        d("exclusionsByKind").obj.toVector.map { case (k, x) => k -> lmap(x) }.toMap,
        d("intersections").obj.toVector.map { case (k, x) => k -> lmap(x) }.toMap
      ),
      LeakagePin(
        l("l1Record").str,
        l("l2Record").str,
        l("l3ScanToolSha256").str,
        lmap(l("l3CountsByPathClass")),
        l("l4Statement").str
      ),
      GridPin(
        g("accept").arr.toVector.map(_.num.toLong),
        g("reject").arr.toVector.map(_.num.toLong),
        g("tl").arr.toVector.map(_.num.toLong),
        g("gs").arr.toVector.map(_.num.toLong),
        g("errorSalt").str
      )
    )
  }

  private def allStrings(v: ujson.Value): Vector[String] = v match {
    case ujson.Str(s)  => Vector(s)
    case ujson.Arr(xs) => xs.toVector.flatMap(allStrings)
    case ujson.Obj(kv) => kv.toVector.flatMap { case (k, x) => k +: allStrings(x) }
    case _             => Vector.empty
  }

  /** Parses and validates the structure, for the given mode, against the fixed EV §1.1 constants
    * (`RealConstants.Fixed`). No caller can supply other constants.
    */
  def parse(bytes: Array[Byte], mode: Mode): Either[Vector[String], FreezeManifest] =
    parseWith(bytes, mode, RealConstants.Fixed)

  /** Test seam (review 605 finding 2): the same parse against injected constants. Package-private,
    * and `RealConstants` can be built only inside this package.
    */
  private[evaluation] def parseWith(
      bytes: Array[Byte],
      mode: Mode,
      constants: RealConstants
  ): Either[Vector[String], FreezeManifest] =
    StrictUtf8.decode(bytes) match {
      case Left(_)     => Left(Vector("the freeze manifest is not UTF-8"))
      case Right(text) =>
        scala.util.Try(ujson.read(text)).toOption match {
          case None       => Left(Vector("the freeze manifest is not JSON"))
          case Some(json) =>
            val found = idClassesIn(allStrings(json))
            if (found.nonEmpty)
              Left(found.map(what => "the freeze manifest holds " + what + " (review 577 N10)"))
            else
              scala.util.Try(fromJson(json)).toOption match {
                case None    => Left(Vector("the freeze manifest does not follow " + SchemaVersion))
                case Some(m) =>
                  val p = structuralProblemsWith(m, mode, constants)
                  if (p.nonEmpty) Left(p) else Right(m)
              }
        }
    }

  private def hex(
      out: scala.collection.mutable.Builder[String, Vector[String]],
      what: String,
      s: String
  ): Unit =
    if (!Digests.isHex64(s)) out += what + " is not 64 lowercase hex"

  /** Every EV §8 item present and well formed, the constants exact, and the mode rule. */
  def structuralProblems(m: FreezeManifest, mode: Mode): Vector[String] =
    structuralProblemsWith(m, mode, RealConstants.Fixed)

  private[evaluation] def structuralProblemsWith(
      m: FreezeManifest,
      mode: Mode,
      c: RealConstants
  ): Vector[String] = {
    val out = Vector.newBuilder[String]
    EvidenceClasses.problem(mode, "freeze manifest", m.evidenceClass).foreach(out += _)
    if (!Utc.matches(m.writtenAtUtc)) out += "writtenAtUtc is not a UTC time statement"
    // 1. Policies.
    if (m.policies.map(_.label).sorted != RequiredPolicies.sorted)
      out += "policies must be exactly " + RequiredPolicies.mkString(", ")
    m.policies.foreach { p =>
      hex(out, "policy " + p.label + " sha256", p.sha256)
      if (p.path.isEmpty || p.path.startsWith("/"))
        out += "policy " + p.label + " path must be repository-relative"
      // Synthetic-label test mode runs before any acceptance, so only evaluate mode requires it.
      if (mode == Mode.Evaluate && PoliciesNeedingAcceptance.contains(p.label)) {
        if (p.status != "ACCEPTED") out += "policy " + p.label + " is not ACCEPTED"
        if (p.acceptanceRecord.trim.isEmpty)
          out += "policy " + p.label + " has no acceptance record"
      }
    }
    if (
      m.evidenceClass == EvidenceClasses.Real && !m
        .policy("researcher-resolution-v1")
        .exists(_.sha256 == c.rrAcceptedSha256)
    )
      out += "researcher-resolution-v1 is not the accepted bytes d537eacd..."
    if (!m.policy("llm-adjudication-v1").exists(_.sha256 == m.laPinnedSha256))
      out += "laPinnedSha256 differs from the llm-adjudication-v1 SHA-256"
    // 2. Thresholds.
    val t = m.thresholds
    if (
      t.thresholdSetVersion != "match-thresholds-v1" || t.tA != 38L || t.tL != 9L || t.tR != -9L || t.gS != 10L
    )
      out += "thresholds must be match-thresholds-v1 with T_A 38, T_L 9, T_R -9, G_S 10"
    if (t.scoreFunction.trim.isEmpty) out += "the score function text is missing"
    if (t.guards != Guards) out += "guards must be " + Guards.mkString(", ")
    // 3. Adjudicator (stub).
    val a = m.adjudicator
    if (
      a.policyVersion != AdjudicationPolicyVersion || a.modelVersion != StubModelVersion || a.promptVersion != StubPromptVersion
    )
      out += "the adjudicator must be the offline stub under llm-adjudication-v1"
    if (a.promptSha256 != "none: stub") out += "the stub prompt SHA-256 must read 'none: stub'"
    if (a.maxAdjudicationsPerFill != "stub: not applicable")
      out += "maxAdjudicationsPerFill must read 'stub: not applicable'"
    if (a.promptPin.pinPath != PromptPinPath) out += "the prompt pin path is not " + PromptPinPath
    hex(out, "prompt pin file sha256", a.promptPin.pinSha256)
    // The accepted prompt bytes are a real-configuration pin, so only evaluate mode requires them;
    // synthetic-label test mode binds its own SYN- prompt file by hash.
    if (mode == Mode.Evaluate && a.promptPin.promptSha256 != c.pinnedPromptSha256)
      out += "the pinned prompt SHA-256 is not d83c7721..."
    if (mode == Mode.Evaluate && a.promptPin.promptVersion != PinnedPromptVersion)
      out += "the pinned prompt label is not " + PinnedPromptVersion
    // 4. Code.
    if (!Commit.matches(m.code.commit)) out += "code commit is not a 40-hex commit"
    if (!CleanTrees.forall(m.code.cleanTrees.contains))
      out += "clean trees must name " + CleanTrees.mkString(", ")
    if (m.code.cleanTreeStatement.trim.isEmpty) out += "the clean-tree statement is missing"
    if (m.code.scorerSources.isEmpty) out += "no scorer source is pinned"
    if (m.code.toolSources.isEmpty) out += "no evaluation tool source is pinned"
    (m.code.scorerSources ++ m.code.toolSources).foreach(f =>
      hex(out, "source " + f.path, f.sha256)
    )
    if (m.code.j10BuildVariant != "core" && m.code.j10BuildVariant != "core212")
      out += "j10BuildVariant must be core or core212"
    if (
      m.featureSetVersion != "candidate-features-v1" || m.blockingPolicyVersion != "blocking-key-v1"
    )
      out += "feature and blocking labels must be candidate-features-v1 and blocking-key-v1"
    if (m.contracts.map(_.name).sorted != RequiredContracts.sorted)
      out += "contracts must pin exactly " + RequiredContracts.mkString(", ")
    m.contracts.foreach { c =>
      val ok = (c.pin.startsWith("commit:") && Commit.matches(c.pin.substring(7))) ||
        (c.pin.startsWith("sha256:") && Digests.isHex64(c.pin.substring(7)))
      if (!ok) out += "contract " + c.name + " must be pinned by commit:<40 hex> or sha256:<64 hex>"
    }
    // 5 and 6. Runs and packages.
    setProblems(m, mode, c).foreach(out += _)
    // 7. Development set.
    val d = m.development
    if (d.statement.trim.isEmpty) out += "the development statement is missing"
    if (d.selected) {
      Vector(d.selectionToolSha256, d.selectionReportSha256, d.membershipSha256).foreach {
        case Some(s) => hex(out, "development digest", s)
        case None    => out += "a development digest is missing"
      }
      if (d.reviewRecord.forall(_.trim.isEmpty))
        out += "the selection tool review record is missing"
      Kind.ordered.foreach { k =>
        if (!d.selectedByKind.contains(k.token))
          out += "development selected count missing for " + k.token
        if (!ExclusionReasons.forall(r => d.exclusionsByKind.get(k.token).exists(_.contains(r))))
          out += "development exclusion counts (a) to (d) missing for " + k.token
      }
      IntersectionKeys.foreach { key =>
        ProtectedLists.foreach { list =>
          d.intersections.get(key).flatMap(_.get(list)) match {
            case None     => out += "zero-intersection count missing: " + key + " " + list
            case Some(0L) => ()
            case Some(_)  => out += "zero-intersection count is not 0: " + key + " " + list
          }
        }
      }
    }
    // 8. Leakage guard.
    val l = m.leakage
    if (l.l1Record.trim.isEmpty || l.l2Record.trim.isEmpty)
      out += "leakage guard L1 or L2 record missing"
    hex(out, "L3 scan tool sha256", l.l3ScanToolSha256)
    L3Classes.foreach { c =>
      l.l3Counts.get(c) match {
        case None => out += "L3 count missing for " + c
        case Some(n) if n != 0L && L3RefusingClasses.contains(c) =>
          out += "L3 hit in " + c + " refuses the freeze"
        case _ => ()
      }
    }
    // 9. Grid and salt.
    val g = m.grid
    if (
      g.accept != Sensitivity.AcceptGrid || g.reject != Sensitivity.RejectGrid ||
      g.tl != Sensitivity.TlSweep || g.gs != Sensitivity.GsAblation || g.errorSalt != ErrorAnalysis.Salt
    ) out += "the grid or error salt differs from EV §5 and §6"
    out.result()
  }

  private def setProblems(m: FreezeManifest, mode: Mode, c: RealConstants): Vector[String] = {
    val out = Vector.newBuilder[String]
    val names = m.sets.map(_.set)
    if (names.isEmpty || names.distinct.size != names.size) out += "sets must be listed once each"
    m.sets.foreach { s =>
      val at = "set " + s.set + ": "
      hex(out, at + "membership digest", s.membershipSha256)
      s.zipSha256.foreach(z => hex(out, at + "ZIP sha256", z))
      s.keyLineSha256.foreach(z => hex(out, at + "key-line sha256", z))
      (s.binding, s.notEvaluableReason) match {
        case (Some(b), None) =>
          if (
            !RunIdShape.matches(b.baseRunId) || !RunIdShape.matches(b.decisionRunId) || !RunIdShape
              .matches(b.j11RunId)
          )
            out += at + "a run ID is malformed"
          Vector(b.baseCompletionSha256, b.dcSha256, b.runOutcomeSha256, b.j11CompletionSha256)
            .foreach(h => hex(out, at + "run digest", h))
          if (b.decisionFiles.isEmpty) out += at + "no decision file is pinned"
          b.decisionFiles.foreach(f => hex(out, at + "decision file " + f.path, f.sha256))
          EvidenceClasses.problem(mode, at + "decision run", b.dcEvidenceClass).foreach(out += _)
          EvidenceClasses.problem(mode, at + "J11 run", b.j11EvidenceClass).foreach(out += _)
        case (None, Some(r)) if r.trim.nonEmpty => ()
        case _ => out += at + "either a run binding or a not-evaluable reason, not both"
      }
    }
    if (mode == Mode.Evaluate) {
      def short(h: String) = h.take(8) + "..."
      m.set(c.setB2) match {
        case None    => out += "set b2 is missing"
        case Some(s) =>
          if (s.binding.isEmpty) out += "set b2 must be evaluable"
          if (!s.binding.forall(_.baseRunId == c.b2BaseRun))
            out += "set b2 base run is not " + c.b2BaseRun
          if (s.membershipSha256 != c.b2Membership)
            out += "set b2 membership digest is not " + short(c.b2Membership)
          if (!s.zipSha256.contains(c.b2Zip)) out += "set b2 ZIP digest is not " + short(c.b2Zip)
          if (!s.keyLineSha256.contains(c.b2KeyLine))
            out += "set b2 key-line digest is not " + short(c.b2KeyLine)
      }
      m.set(c.setFourE) match {
        case None    => out += "set 4e is missing (bind it or mark it not evaluable under A-1)"
        case Some(s) =>
          if (!s.binding.forall(_.baseRunId == c.fourEBaseRun))
            out += "set 4e base run is not " + c.fourEBaseRun
          if (
            !(s.membershipSha256.startsWith(c.fourEMembershipPrefix) && s.membershipSha256
              .endsWith(c.fourEMembershipSuffix))
          )
            out += "set 4e membership digest is not " + c.fourEMembershipPrefix + "..." +
              c.fourEMembershipSuffix
      }
      if (names.exists(n => n != c.setB2 && n != c.setFourE))
        out += "evaluate mode knows sets b2 and 4e only"
    } else if (!names.forall(_.startsWith("SYN-")))
      out += "synthetic-label test mode names SYN- sets only"
    out.result()
  }

  // ---- Bindings to bytes on disk (EV §8 last paragraph; L4) -----------------------------------

  /** The `llm-adjudication-v1.md` (LA) accepted SHA-256 written in the "Inputs, pinned" row of the
    * scoring bytes. Only that row is read (review 577 N9). Left for a placeholder or a missing pin.
    */
  def laPinFromScoring(scoringBytes: Array[Byte]): Either[String, String] = {
    val text = new String(scoringBytes, StandardCharsets.UTF_8)
    text.split("\n", -1).filter(_.startsWith("| Inputs, pinned |")).toVector match {
      case Vector(row) =>
        val at = row.indexOf("`llm-adjudication-v1.md` (LA)")
        val key = "accepted SHA-256 `"
        val k = if (at < 0) -1 else row.indexOf(key, at)
        if (k < 0) Left("the Inputs, pinned row names no LA accepted SHA-256")
        else {
          val start = k + key.length
          val end = row.indexOf('`', start)
          val value = if (end < 0) "" else row.substring(start, end)
          if (value == "PENDING-LA-ACCEPTANCE") Left("the LA pin is still the placeholder")
          else if (!Digests.isHex64(value)) Left("the LA pin is not 64 lowercase hex")
          else Right(value)
        }
      case _ => Left("the scoring file has no single Inputs, pinned row")
    }
  }

  private def readUnder(repoRoot: Path, rel: String): Either[String, Array[Byte]] = {
    val root = PathGuard.canonical(repoRoot)
    val p = root.resolve(rel).normalize
    if (!p.startsWith(root)) Left(rel + " leaves the repository")
    else if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
      Left(rel + " is not a regular file")
    else Right(Files.readAllBytes(p))
  }

  /** Every file hash in the manifest equals the file in the repository working tree, the LA pin in
    * the scoring bytes equals the LA hash, and the prompt pin agrees with the prompt bytes.
    */
  def bindingProblems(m: FreezeManifest, repoRoot: Path): Vector[String] = {
    val out = Vector.newBuilder[String]
    def same(rel: String, sha: String): Unit = readUnder(repoRoot, rel) match {
      case Left(problem) => out += problem
      case Right(bytes)  =>
        if (Digests.sha256Hex(bytes) != sha)
          out += rel + ": SHA-256 differs from the freeze manifest"
    }
    m.policies.foreach(p => same(p.path, p.sha256))
    m.policy("match-scoring-v1").foreach { p =>
      readUnder(repoRoot, p.path).foreach { bytes =>
        laPinFromScoring(bytes) match {
          case Left(problem) => out += problem
          case Right(la)     =>
            if (la != m.laPinnedSha256)
              out += "the LA pin in the scoring bytes differs from the LA SHA-256"
        }
      }
    }
    val pp = m.adjudicator.promptPin
    same(pp.pinPath, pp.pinSha256)
    same(pp.promptPath, pp.promptSha256)
    readUnder(repoRoot, pp.pinPath).foreach { bytes =>
      val pin = scala.util.Try(ujson.read(new String(bytes, StandardCharsets.UTF_8))).toOption
      val pinned = pin.flatMap(v => scala.util.Try(v("sha256").str).toOption)
      val label = pin.flatMap(v => scala.util.Try(v("promptVersion").str).toOption)
      if (!pinned.contains(pp.promptSha256))
        out += "the prompt pin file does not pin the prompt SHA-256"
      if (!label.contains(pp.promptVersion))
        out += "the prompt pin file does not name the pinned prompt label"
    }
    (m.code.scorerSources ++ m.code.toolSources).foreach(f => same(f.path, f.sha256))
    out.result()
  }
}

/** The constants of EV §1.1 and the accepted pins that an evaluate-mode freeze manifest must carry
  * (review 605 finding 2). Production code reads `RealConstants.Fixed` only:
  * `FreezeManifest.parse`, `EvaluationSession`'s public constructor and `Runner.evaluate` take no
  * constants, no CLI flag names one, and the constructor of this class is package-private, so no
  * input or flag can swap them. Tests inside this package inject SYN- values to run the whole
  * evaluate sequence.
  */
final case class RealConstants private[evaluation] (
    setB2: String,
    setFourE: String,
    b2BaseRun: String,
    b2Membership: String,
    b2KeyLine: String,
    b2Zip: String,
    fourEBaseRun: String,
    fourEMembershipPrefix: String,
    fourEMembershipSuffix: String,
    rrAcceptedSha256: String,
    pinnedPromptSha256: String
)

object RealConstants {
  val Fixed: RealConstants = RealConstants(
    FreezeManifest.Real.SetB2,
    FreezeManifest.Real.SetFourE,
    FreezeManifest.Real.B2BaseRun,
    FreezeManifest.Real.B2Membership,
    FreezeManifest.Real.B2KeyLine,
    FreezeManifest.Real.B2Zip,
    FreezeManifest.Real.FourEBaseRun,
    FreezeManifest.Real.FourEMembershipPrefix,
    FreezeManifest.Real.FourEMembershipSuffix,
    FreezeManifest.RrAcceptedSha256,
    FreezeManifest.PinnedPromptSha256
  )
}
