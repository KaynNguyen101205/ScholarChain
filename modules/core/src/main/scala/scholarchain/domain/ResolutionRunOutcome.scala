package scholarchain.domain

import java.time.Instant

import scala.util.control.NonFatal

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `resolution-run-outcome-v1` and the one outcome rule `ResolutionOutcomeRule` (policy
// `researcher-resolution-v1`, DRAFT, section 7.6 reader (g) and Appendix A.9; the member set, the
// in-record rules R1 to R10 and the rule's states are hadoop-engineer's, modules/hadoop/JOBS.md, J11,
// "`resolution-run-outcome-v1`"). Read strictly (strict UTF-8, strict JSON, exactly the member set,
// every member present, a null one as JSON null) and not byte-canonical; the encoder fixes every
// member order, so the bytes are a function of the record alone in core and core212. Shared source:
// no clock, locale or default charset (Instant is only parsed, never read from a clock).

/** The outcomes a resolution run writes (`REFUSED` is never written), each with its exit code. */
sealed abstract class ResolutionOutcomeKind(val wire: String, val exitCode: Long) extends WireEnum

object ResolutionOutcomeKind extends WireEnumCompanion[ResolutionOutcomeKind]("ResolutionOutcome") {
  case object Succeeded extends ResolutionOutcomeKind("SUCCEEDED", 0L)
  case object Failed extends ResolutionOutcomeKind("FAILED", 3L)
  case object BoundExceeded extends ResolutionOutcomeKind("BOUND_EXCEEDED", 4L)
  case object TimedOut extends ResolutionOutcomeKind("TIMED_OUT", 5L)
  case object TimedOutKillUnconfirmed
      extends ResolutionOutcomeKind("TIMED_OUT_KILL_UNCONFIRMED", 6L)

  val values: Vector[ResolutionOutcomeKind] =
    Vector(Succeeded, Failed, BoundExceeded, TimedOut, TimedOutKillUnconfirmed)
}

/** The state of the run's completion (`resolutionRunCompletion`). */
sealed abstract class ResolutionCompletionState(val wire: String) extends WireEnum

object ResolutionCompletionState
    extends WireEnumCompanion[ResolutionCompletionState]("ResolutionCompletionState") {
  case object NotStaged extends ResolutionCompletionState("NOT_STAGED")
  case object StagedNotCommitted extends ResolutionCompletionState("STAGED_NOT_COMMITTED")
  case object Committed extends ResolutionCompletionState("COMMITTED")
  case object Revoked extends ResolutionCompletionState("REVOKED")
  case object RevocationFailed extends ResolutionCompletionState("REVOCATION_FAILED")

  val values: Vector[ResolutionCompletionState] =
    Vector(NotStaged, StagedNotCommitted, Committed, Revoked, RevocationFailed)
}

/** The kill states a run records (JOBS.md, "Outcomes and kill states"; `KILL_CONFIRMED` is the
  * supervisor's, never the driver's).
  */
sealed abstract class ResolutionKillState(val wire: String) extends WireEnum

object ResolutionKillState extends WireEnumCompanion[ResolutionKillState]("ResolutionKillState") {
  case object KillRequested extends ResolutionKillState("KILL_REQUESTED")
  case object KillAcknowledged extends ResolutionKillState("KILL_ACKNOWLEDGED")
  case object KillUnconfirmed extends ResolutionKillState("KILL_UNCONFIRMED")

  val values: Vector[ResolutionKillState] = Vector(KillRequested, KillAcknowledged, KillUnconfirmed)
}

/** One job report of the outcome. `counters` maps a group name to a map from a counter name to its
  * count. Both maps are written with keys ascending under UnsignedUtf8 (never `String` order, never
  * a hash-map iteration order), so the order in which they were built does not matter.
  */
final case class ResolutionOutcomeJob(
    job: String,
    jobId: String,
    finalState: String,
    counters: Map[String, Map[String, Long]]
)

/** `resolution-run-outcome-v1`: 26 members, in encoder order `schemaVersion`, `runId`, `snapshot`,
  * `evidenceClass`, `outcome`, `exitCode`, `detail`, `failureReason`, `innerReason`, `boundKind`,
  * `policyRefusals`, `failedInvariants`, `unrepresentableResearchers`, `killStates`,
  * `peakWorkDirBytes`, `maxWorkDirBytes`, `overshootBytes`, `decisionGateByteBound`,
  * `policySha256`, `resolutionRunCompletion`, `resolutionPublished`,
  * `resolutionRunCompletionSha256`, `manifestWritten`, `jobs`, `startedAt`, `endedAt` (JOBS.md
  * table, rows 1 to 23).
  *
  * Member types: `runId` a RunId; `snapshot` a token; `evidenceClass` `SYNTHETIC` or
  * `REAL_SAMPLE_DERIVED`; `outcome`, `resolutionRunCompletion` and `killStates` (distinct, in the
  * order they occurred) closed sets; every count digits only within a signed 64-bit integer;
  * `detail` 0 to 1,024 characters, each U+0020 to U+007E; `failureReason`, `innerReason` and
  * `boundKind` tokens (form only, so their catalogs can grow without a core change);
  * `policyRefusals` `[]`, `["X-10"]` or `["X-15"]`; `failedInvariants` distinct `T-1` to `T-14`
  * ascending by number; `unrepresentableResearchers` a count of at least 1; `policySha256` and
  * `resolutionRunCompletionSha256` the hash form; `jobs` elements with a job name of the `jobs`
  * form, token `jobId` and `finalState`, and counters whose group names begin with `ScholarChain`
  * and whose group and counter names are tokens; `startedAt` and `endedAt` the text of
  * `Instant.toString`, which `Instant.parse` reads back to equal text.
  *
  * In-record rules, checked on decode and on encode: R1 `exitCode` is the outcome's; R2 `SUCCEEDED`
  * exactly when `failureReason` is null, and a `SUCCEEDED` record has `innerReason` and `boundKind`
  * null, `policyRefusals` and `failedInvariants` empty, `unrepresentableResearchers` null,
  * `COMMITTED` and `resolutionPublished` true; R3 `COMMITTED` only with `SUCCEEDED`; R4 `boundKind`
  * non-null exactly when `BOUND_EXCEEDED`; R5 `policyRefusals` non-empty exactly when
  * `failureReason` is `POLICY_REFUSED`, and then `FAILED` and `NOT_STAGED`; R6 `failedInvariants`
  * non-empty exactly when `policyRefusals` is `["X-10"]`, and `unrepresentableResearchers` non-null
  * exactly when it is `["X-15"]`; R7 `REVOKED` implies not published and `REVOCATION_FAILED`
  * published; R8 `resolutionRunCompletionSha256` null exactly when `NOT_STAGED`; R9 `NOT_STAGED`
  * implies not published; R10 `jobs[].job` distinct (human decision D7). `STAGED_NOT_COMMITTED`
  * with `resolutionPublished` true stays decodable (Q-1 option (a)).
  */
sealed abstract case class ResolutionRunOutcome(
    runId: RunId,
    snapshot: String,
    evidenceClass: String,
    outcome: ResolutionOutcomeKind,
    exitCode: Long,
    detail: String,
    failureReason: Option[String],
    innerReason: Option[String],
    boundKind: Option[String],
    policyRefusals: Vector[String],
    failedInvariants: Vector[String],
    unrepresentableResearchers: Option[Long],
    killStates: Vector[ResolutionKillState],
    peakWorkDirBytes: Long,
    maxWorkDirBytes: Long,
    overshootBytes: Long,
    decisionGateByteBound: Long,
    policySha256: String,
    resolutionRunCompletion: ResolutionCompletionState,
    resolutionPublished: Boolean,
    resolutionRunCompletionSha256: Option[String],
    manifestWritten: Boolean,
    jobs: Vector[ResolutionOutcomeJob],
    startedAt: String,
    endedAt: String
) {
  def schemaVersion: String = ResolutionRunOutcome.schemaVersion
}

object ResolutionRunOutcome extends WireCodec[ResolutionRunOutcome] {
  import ResolutionCompletionState.{Committed, NotStaged, RevocationFailed, Revoked}
  import ResolutionOutcomeKind.{BoundExceeded, Failed, Succeeded}

  val typeName = "ResolutionRunOutcome"
  val schemaVersion = "resolution-run-outcome-v1"

  /** The outcome's file name, one segment directly in the resolution run's directory. */
  val FileName: String = "run-outcome.json"

  /** The `failureReason` that R5 ties to `policyRefusals`. */
  val PolicyRefused: String = "POLICY_REFUSED"

  /** The three `policyRefusals` values (JOBS.md row 11). */
  val PolicyRefusalLists: Vector[Vector[String]] = Vector(Vector(), Vector("X-10"), Vector("X-15"))

  /** Every group name of `jobs[].counters` begins with these twelve characters. */
  val CounterGroupPrefix: String = "ScholarChain"

  /** The longest `detail`, in characters. */
  val MaxDetailLength: Int = 1024

  /** The members, in encoder order. */
  val Members: Vector[String] = Vector(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "failureReason",
    "innerReason",
    "boundKind",
    "policyRefusals",
    "failedInvariants",
    "unrepresentableResearchers",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "decisionGateByteBound",
    "policySha256",
    "resolutionRunCompletion",
    "resolutionPublished",
    "resolutionRunCompletionSha256",
    "manifestWritten",
    "jobs",
    "startedAt",
    "endedAt"
  )

  def create(
      runId: RunId,
      snapshot: String,
      evidenceClass: String,
      outcome: ResolutionOutcomeKind,
      exitCode: Long,
      detail: String,
      failureReason: Option[String],
      innerReason: Option[String],
      boundKind: Option[String],
      policyRefusals: Vector[String],
      failedInvariants: Vector[String],
      unrepresentableResearchers: Option[Long],
      killStates: Vector[ResolutionKillState],
      peakWorkDirBytes: Long,
      maxWorkDirBytes: Long,
      overshootBytes: Long,
      decisionGateByteBound: Long,
      policySha256: String,
      resolutionRunCompletion: ResolutionCompletionState,
      resolutionPublished: Boolean,
      resolutionRunCompletionSha256: Option[String],
      manifestWritten: Boolean,
      jobs: Vector[ResolutionOutcomeJob],
      startedAt: String,
      endedAt: String
  ): Either[Vector[ValidationError], ResolutionRunOutcome] =
    Validated.build[ResolutionRunOutcome](
      new ResolutionRunOutcome(
        runId,
        snapshot,
        evidenceClass,
        outcome,
        exitCode,
        detail,
        failureReason,
        innerReason,
        boundKind,
        policyRefusals,
        failedInvariants,
        unrepresentableResearchers,
        killStates,
        peakWorkDirBytes,
        maxWorkDirBytes,
        overshootBytes,
        decisionGateByteBound,
        policySha256,
        resolutionRunCompletion,
        resolutionPublished,
        resolutionRunCompletionSha256,
        manifestWritten,
        jobs,
        startedAt,
        endedAt
      ) {}
    )(validate)

  /** True for `T-1` to `T-14`, written without a leading zero. */
  private def invariantNumber(s: String): Option[Int] =
    if (s == null || !s.startsWith("T-")) None
    else
      ResolutionLex.countText(s.substring(2)) match {
        case Some(n) if n >= 1L && n <= 14L => Some(n.toInt)
        case _                              => None
      }

  /** The text of `Instant.toString` that `Instant.parse` reads back to equal text. */
  def isInstantText(s: String): Boolean =
    s != null && (try Instant.parse(s).toString == s
    catch { case NonFatal(_) => false })

  private def isDetailChar(c: Char): Boolean = c >= ' ' && c <= '~'

  private def checkCount(e: Errors, path: String, n: Long): Unit =
    e.when(n < 0L, path, "must not be negative")

  private def checkJob(e: Errors, at: String, j: ResolutionOutcomeJob): Unit =
    if (j == null) e.add(at, "must not be null")
    else {
      e.when(
        !DcJob.isJobName(j.job),
        at + ".job",
        "must be 1 to 128 characters: an ASCII upper-case letter, then ASCII letters or digits"
      )
      e.token(at + ".jobId", j.jobId)
      e.token(at + ".finalState", j.finalState)
      if (j.counters == null) e.add(at + ".counters", "must not be null")
      else if (!wellFormedNames(j.counters.keys))
        e.add(at + ".counters", "must hold only non-null, well-formed group names")
      else
        // Sorted under UnsignedUtf8 so the error order never depends on a hash-map iteration
        // order; only well-formed names reach the sort, which throws on an unpaired surrogate.
        UnsignedUtf8.sorted(j.counters.keys.toVector).foreach { g =>
          val gp = at + ".counters." + g
          e.token(gp, g)
          e.when(
            !g.startsWith(CounterGroupPrefix),
            gp,
            "a counter group name must begin with " + CounterGroupPrefix
          )
          val group = j.counters(g)
          if (group == null) e.add(gp, "must not be null")
          else if (!wellFormedNames(group.keys))
            e.add(gp, "must hold only non-null, well-formed counter names")
          else if (ResolutionLex.hasNull(group.values.toVector))
            e.add(gp, "must not hold a null count")
          else
            UnsignedUtf8.sorted(group.keys.toVector).foreach { c =>
              e.token(gp + "." + c, c)
              checkCount(e, gp + "." + c, group(c))
            }
        }
    }

  private def wellFormedNames(names: Iterable[String]): Boolean =
    names.forall(n => n != null && Text.isWellFormed(n))

  def validate(v: ResolutionRunOutcome): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.runId == null, "runId", "must not be null")
    e.token("snapshot", v.snapshot)
    e.when(
      !ResolutionRunCompletion.EvidenceClasses.contains(v.evidenceClass),
      "evidenceClass",
      "must be one of " + ResolutionRunCompletion.EvidenceClasses.mkString(", ")
    )
    e.when(v.outcome == null, "outcome", "must not be null")
    checkCount(e, "exitCode", v.exitCode)
    if (v.detail == null) e.add("detail", "must not be null")
    else
      e.when(
        v.detail.length > MaxDetailLength || !v.detail.forall(isDetailChar),
        "detail",
        "must be 0 to " + MaxDetailLength + " characters, each U+0020 to U+007E"
      )
    val nullOptions = Vector(
      "failureReason" -> v.failureReason,
      "innerReason" -> v.innerReason,
      "boundKind" -> v.boundKind,
      "unrepresentableResearchers" -> v.unrepresentableResearchers,
      "resolutionRunCompletionSha256" -> v.resolutionRunCompletionSha256
    ).filter { case (_, o) => ResolutionLex.isNullOption(o) }
    nullOptions.foreach { case (k, o) => ResolutionLex.noNullOption(e, k, o) }
    val lists = Vector(
      "policyRefusals" -> v.policyRefusals,
      "failedInvariants" -> v.failedInvariants,
      "killStates" -> v.killStates,
      "jobs" -> v.jobs
    ).filter { case (_, l) => ResolutionLex.hasNull(l) }
    lists.foreach { case (k, _) => e.add(k, "must not be null or hold null") }
    e.when(v.resolutionRunCompletion == null, "resolutionRunCompletion", "must not be null")
    // Every rule below reads only members that are free of null, so a validator never throws.
    if (
      nullOptions.isEmpty && lists.isEmpty && v.outcome != null && v.resolutionRunCompletion != null
    )
      checkRules(e, v)
    e.result
  }

  private def checkRules(e: Errors, v: ResolutionRunOutcome): Unit = {
    v.failureReason.foreach(x => e.token("failureReason", x))
    v.innerReason.foreach(x => e.token("innerReason", x))
    v.boundKind.foreach(x => e.token("boundKind", x))
    e.when(
      !PolicyRefusalLists.contains(v.policyRefusals),
      "policyRefusals",
      "must be [], [\"X-10\"] or [\"X-15\"]"
    )
    val numbers = v.failedInvariants.map(invariantNumber)
    e.when(numbers.exists(_.isEmpty), "failedInvariants", "must hold only T-1 to T-14")
    if (numbers.forall(_.isDefined)) {
      val ns = numbers.flatten
      e.when(
        ns.zip(ns.drop(1)).exists { case (a, b) => a >= b },
        "failedInvariants",
        "must be distinct and ascending by number"
      )
    }
    v.unrepresentableResearchers.foreach(n =>
      e.when(n < 1L, "unrepresentableResearchers", "must be at least 1")
    )
    e.when(
      v.killStates.distinct.size != v.killStates.size,
      "killStates",
      "must not repeat a kill state"
    )
    checkCount(e, "peakWorkDirBytes", v.peakWorkDirBytes)
    checkCount(e, "maxWorkDirBytes", v.maxWorkDirBytes)
    checkCount(e, "overshootBytes", v.overshootBytes)
    checkCount(e, "decisionGateByteBound", v.decisionGateByteBound)
    e.textHash("policySha256", v.policySha256)
    v.resolutionRunCompletionSha256.foreach(x => e.textHash("resolutionRunCompletionSha256", x))
    v.jobs.zipWithIndex.foreach { case (j, i) => checkJob(e, "jobs[" + i + "]", j) }
    e.when(!isInstantText(v.startedAt), "startedAt", "must be the text of Instant.toString")
    e.when(!isInstantText(v.endedAt), "endedAt", "must be the text of Instant.toString")

    val succeeded = v.outcome == Succeeded
    // R1
    e.when(
      v.exitCode != v.outcome.exitCode,
      "exitCode",
      "R1: must be " + v.outcome.exitCode + " for " + v.outcome.wire
    )
    // R2
    e.when(
      succeeded != v.failureReason.isEmpty,
      "failureReason",
      "R2: must be null exactly when the outcome is SUCCEEDED"
    )
    if (succeeded) {
      e.when(v.innerReason.isDefined, "innerReason", "R2: must be null when SUCCEEDED")
      e.when(v.boundKind.isDefined, "boundKind", "R2: must be null when SUCCEEDED")
      e.when(v.policyRefusals.nonEmpty, "policyRefusals", "R2: must be [] when SUCCEEDED")
      e.when(v.failedInvariants.nonEmpty, "failedInvariants", "R2: must be [] when SUCCEEDED")
      e.when(
        v.unrepresentableResearchers.isDefined,
        "unrepresentableResearchers",
        "R2: must be null when SUCCEEDED"
      )
      e.when(
        v.resolutionRunCompletion != Committed,
        "resolutionRunCompletion",
        "R2: must be COMMITTED when SUCCEEDED"
      )
      e.when(!v.resolutionPublished, "resolutionPublished", "R2: must be true when SUCCEEDED")
    }
    // R3
    e.when(
      v.resolutionRunCompletion == Committed && !succeeded,
      "resolutionRunCompletion",
      "R3: COMMITTED only with SUCCEEDED"
    )
    // R4
    e.when(
      v.boundKind.isDefined != (v.outcome == BoundExceeded),
      "boundKind",
      "R4: must be non-null exactly when the outcome is BOUND_EXCEEDED"
    )
    // R5
    val policyRefused = v.failureReason.contains(PolicyRefused)
    e.when(
      v.policyRefusals.nonEmpty != policyRefused,
      "policyRefusals",
      "R5: must be non-empty exactly when failureReason is " + PolicyRefused
    )
    if (v.policyRefusals.nonEmpty) {
      e.when(v.outcome != Failed, "outcome", "R5: must be FAILED with a policy refusal")
      e.when(
        v.resolutionRunCompletion != NotStaged,
        "resolutionRunCompletion",
        "R5: must be NOT_STAGED with a policy refusal"
      )
    }
    // R6
    e.when(
      v.failedInvariants.nonEmpty != (v.policyRefusals == Vector("X-10")),
      "failedInvariants",
      "R6: must be non-empty exactly when policyRefusals is [\"X-10\"]"
    )
    e.when(
      v.unrepresentableResearchers.isDefined != (v.policyRefusals == Vector("X-15")),
      "unrepresentableResearchers",
      "R6: must be non-null exactly when policyRefusals is [\"X-15\"]"
    )
    // R7
    e.when(
      v.resolutionRunCompletion == Revoked && v.resolutionPublished,
      "resolutionPublished",
      "R7: must be false when REVOKED"
    )
    e.when(
      v.resolutionRunCompletion == RevocationFailed && !v.resolutionPublished,
      "resolutionPublished",
      "R7: must be true when REVOCATION_FAILED"
    )
    // R8
    e.when(
      v.resolutionRunCompletionSha256.isEmpty != (v.resolutionRunCompletion == NotStaged),
      "resolutionRunCompletionSha256",
      "R8: must be null exactly when the state is NOT_STAGED"
    )
    // R9 (human decision D7, BD-W9): a run that never staged claims no publication.
    e.when(
      v.resolutionRunCompletion == NotStaged && v.resolutionPublished,
      "resolutionPublished",
      "R9: must be false when the state is NOT_STAGED"
    )
    // R10 (human decision D7, BD-W11): the outcome's job names are distinct.
    if (v.jobs != null && !v.jobs.contains(null)) {
      val names = v.jobs.map(_.job)
      e.when(names.distinct.size != names.size, "jobs", "R10: job names must be distinct")
    }
  }

  private def countersWire(counters: Map[String, Map[String, Long]]): WireValue =
    Enc.sortedMap(counters)(group => Enc.sortedMap(group)(n => Enc.long(n)))

  protected def encodeFields(v: ResolutionRunOutcome): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "snapshot" -> Enc.str(v.snapshot),
      "evidenceClass" -> Enc.str(v.evidenceClass),
      "outcome" -> Enc.str(v.outcome.wire),
      "exitCode" -> Enc.long(v.exitCode),
      "detail" -> Enc.str(v.detail),
      "failureReason" -> Enc.optional(v.failureReason)(Enc.str),
      "innerReason" -> Enc.optional(v.innerReason)(Enc.str),
      "boundKind" -> Enc.optional(v.boundKind)(Enc.str),
      "policyRefusals" -> Enc.strings(v.policyRefusals),
      "failedInvariants" -> Enc.strings(v.failedInvariants),
      "unrepresentableResearchers" -> Enc.optional(v.unrepresentableResearchers)(Enc.long),
      "killStates" -> Enc.array(v.killStates)(k => Enc.str(k.wire)),
      "peakWorkDirBytes" -> Enc.long(v.peakWorkDirBytes),
      "maxWorkDirBytes" -> Enc.long(v.maxWorkDirBytes),
      "overshootBytes" -> Enc.long(v.overshootBytes),
      "decisionGateByteBound" -> Enc.long(v.decisionGateByteBound),
      "policySha256" -> Enc.str(v.policySha256),
      "resolutionRunCompletion" -> Enc.str(v.resolutionRunCompletion.wire),
      "resolutionPublished" -> Enc.bool(v.resolutionPublished),
      "resolutionRunCompletionSha256" -> Enc.optional(v.resolutionRunCompletionSha256)(Enc.str),
      "manifestWritten" -> Enc.bool(v.manifestWritten),
      "jobs" -> Enc.array(v.jobs)(j =>
        Enc.obj(
          "job" -> Enc.str(j.job),
          "jobId" -> Enc.str(j.jobId),
          "finalState" -> Enc.str(j.finalState),
          "counters" -> countersWire(j.counters)
        )
      ),
      "startedAt" -> Enc.str(v.startedAt),
      "endedAt" -> Enc.str(v.endedAt)
    )

  private def failAt(path: String, message: String): Nothing =
    throw new DecodeFailure(Vector(ValidationError(path, message)))

  /** An object member as its fields, refusing a repeated name. The parser already refuses one in
    * any text; this also covers a hand-built tree, so no repeat is resolved to one value.
    */
  private def objectFields(path: String, v: WireValue): Vector[(String, WireValue)] =
    v match {
      case WireValue.WObject(fields) =>
        val names = fields.map(_._1)
        if (names.distinct.size != names.size) failAt(path, "repeats a member name")
        fields
      case other => failAt(path, "expected an object, got " + WireJson.describe(other))
    }

  private object JobCodec extends ValueCodec[ResolutionOutcomeJob] {
    val typeName = "ResolutionOutcomeJob"
    protected def encodeFields(v: ResolutionOutcomeJob): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): ResolutionOutcomeJob = {
      val job = r.string("job")
      val jobId = r.string("jobId")
      val finalState = r.string("finalState")
      val at = r.at("counters")
      val counters = objectFields(at, r.value("counters")).map { case (g, gv) =>
        val gp = at + "." + g
        g -> objectFields(gp, gv).map {
          case (c, WireValue.WNumber(text)) =>
            c -> ResolutionLex
              .countText(text)
              .getOrElse(failAt(gp + "." + c, "expected a count, got " + text))
          case (c, other) =>
            failAt(gp + "." + c, "expected a count, got " + WireJson.describe(other))
        }.toMap
      }.toMap
      r.finish()
      ResolutionOutcomeJob(job, jobId, finalState, counters)
    }
  }

  protected def decodeFields(r: ObjReader): ResolutionRunOutcome = {
    val runId = r.id("runId", RunId)
    val snapshot = r.string("snapshot")
    val evidenceClass = r.string("evidenceClass")
    val outcome = r.enumValue("outcome", ResolutionOutcomeKind)
    val exitCode = ResolutionLex.count(r, "exitCode")
    val detail = r.string("detail")
    val failureReason = r.optString("failureReason")
    val innerReason = r.optString("innerReason")
    val boundKind = r.optString("boundKind")
    val policyRefusals = r.stringVector("policyRefusals")
    val failedInvariants = r.stringVector("failedInvariants")
    val unrepresentable = ResolutionLex.optCount(r, "unrepresentableResearchers")
    val killStates = r.enumVector("killStates", ResolutionKillState)
    val peak = ResolutionLex.count(r, "peakWorkDirBytes")
    val max = ResolutionLex.count(r, "maxWorkDirBytes")
    val overshoot = ResolutionLex.count(r, "overshootBytes")
    val gateBound = ResolutionLex.count(r, "decisionGateByteBound")
    val policySha = r.string("policySha256")
    val state = r.enumValue("resolutionRunCompletion", ResolutionCompletionState)
    val published = r.boolean("resolutionPublished")
    val completionSha = r.optString("resolutionRunCompletionSha256")
    val manifest = r.boolean("manifestWritten")
    val jobs = r.recordVector("jobs", JobCodec)
    val startedAt = r.string("startedAt")
    val endedAt = r.string("endedAt")
    r.finish()
    built(r)(
      create(
        runId,
        snapshot,
        evidenceClass,
        outcome,
        exitCode,
        detail,
        failureReason,
        innerReason,
        boundKind,
        policyRefusals,
        failedInvariants,
        unrepresentable,
        killStates,
        peak,
        max,
        overshoot,
        gateBound,
        policySha,
        state,
        published,
        completionSha,
        manifest,
        jobs,
        startedAt,
        endedAt
      )
    )
  }

  /** The codec's strict reading of the bytes of a reader's outcome read (g): strict UTF-8, strict
    * JSON and every rule above. A Left never reaches `ResolutionOutcomeRule`.
    */
  def readBytes(bytes: Array[Byte]): Either[Vector[ValidationError], ResolutionRunOutcome] =
    ResolutionWire.decodeStrict(this, bytes)
}

/** The outcome rule's refusals, in the order the rule checks them (JOBS.md, "The outcome rule"). */
sealed abstract class ResolutionOutcomeRefusal(val wire: String) extends WireEnum

object ResolutionOutcomeRefusal
    extends WireEnumCompanion[ResolutionOutcomeRefusal]("ResolutionOutcomeRefusal") {
  case object WrongRun extends ResolutionOutcomeRefusal("OUTCOME_WRONG_RUN")
  case object WrongSnapshot extends ResolutionOutcomeRefusal("OUTCOME_WRONG_SNAPSHOT")
  case object NotSucceeded extends ResolutionOutcomeRefusal("OUTCOME_NOT_SUCCEEDED")
  case object NotCommitted extends ResolutionOutcomeRefusal("OUTCOME_NOT_COMMITTED")
  case object NotPublished extends ResolutionOutcomeRefusal("OUTCOME_NOT_PUBLISHED")

  val values: Vector[ResolutionOutcomeRefusal] =
    Vector(WrongRun, WrongSnapshot, NotSucceeded, NotCommitted, NotPublished)
}

/** The one outcome rule of `resolution-run-outcome-v1` (policy section 7.6 (g); JOBS.md, "The
  * outcome rule"): a pure function of the decoded outcome and the asked-for RunId and snapshot,
  * called by the Scala 3 gate `ResolutionGate.openResolution` and by the Scala 2.12 reader alike.
  * The first failure, in this order, is the result; None means accepted:
  *
  *   1. `runId` is not the asked-for RunId: `OUTCOME_WRONG_RUN`;
  *   2. `snapshot` is not the asked-for snapshot: `OUTCOME_WRONG_SNAPSHOT`;
  *   3. `outcome` is not `SUCCEEDED`, or `exitCode` is not 0: `OUTCOME_NOT_SUCCEEDED`;
  *   4. `resolutionRunCompletion` is not `COMMITTED`: `OUTCOME_NOT_COMMITTED`;
  *   5. `resolutionPublished` is not true: `OUTCOME_NOT_PUBLISHED`.
  *
  * Steps 4 and 5 are implied by step 3 for a decoded record (R2) and are checked anyway. Bytes that
  * do not decode never reach the rule: the reader refuses them first. The function is total: a null
  * outcome names no run and fails step 1; a null asked-for value equals nothing.
  */
object ResolutionOutcomeRule {
  import ResolutionOutcomeRefusal.{
    NotCommitted,
    NotPublished,
    NotSucceeded,
    WrongRun,
    WrongSnapshot
  }

  def check(
      outcome: ResolutionRunOutcome,
      runId: RunId,
      snapshot: String
  ): Option[ResolutionOutcomeRefusal] =
    check(outcome, if (runId == null) null else runId.value, snapshot)

  /** The same rule with the asked-for RunId as text (equal to `outcome.runId.value`). */
  def check(
      outcome: ResolutionRunOutcome,
      runId: String,
      snapshot: String
  ): Option[ResolutionOutcomeRefusal] =
    if (outcome == null || outcome.runId == null || runId == null || outcome.runId.value != runId)
      Some(WrongRun)
    else if (snapshot == null || outcome.snapshot != snapshot) Some(WrongSnapshot)
    else if (outcome.outcome != ResolutionOutcomeKind.Succeeded || outcome.exitCode != 0L)
      Some(NotSucceeded)
    else if (outcome.resolutionRunCompletion != ResolutionCompletionState.Committed)
      Some(NotCommitted)
    else if (!outcome.resolutionPublished) Some(NotPublished)
    else None

  def accepts(outcome: ResolutionRunOutcome, runId: RunId, snapshot: String): Boolean =
    check(outcome, runId, snapshot).isEmpty
}
