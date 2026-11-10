package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `decision-run-completion-v1` (Dc) and `researcher-resolution-run-config-v1` (CFG), the input
// contracts of policy `researcher-resolution-v1` (DRAFT, sections 2.1 and 2.2; Appendix A.3). Both
// are read strictly (strict UTF-8, strict JSON, exactly the member set at every level) and neither is
// byte-canonical: member order and insignificant whitespace are free. The codecs are lexical only:
// they open no file, read no attribute and resolve no path. Every file-system check (the run
// directory, the completion and outcome reads, segments, identity, byte bound, file-name encoding)
// is the decision-run gate's, in modules/hadoop. Shared source for core and core212.

/** One listed decision file: its relative path, byte length and SHA-256. */
final case class DcListedFile(path: String, bytes: Long, sha256: String)

/** The candidate entry of Dc. */
final case class DcCandidateEntry(
    runId: RunId,
    snapshot: String,
    runDir: String,
    blockingPolicyVersion: String,
    featureSetVersion: String,
    evidenceClass: String,
    completionSha256: String
)

/** One role entry of Dc (`IDENTIFIER`, `DBLP_EXTRACT` or `SOURCE_NORMALIZE`). `policyVersion` is
  * present exactly on `DBLP_EXTRACT` and `SOURCE_NORMALIZE`; on `IDENTIFIER` the member is absent
  * from the wire, and present there it makes the record not strict.
  */
final case class DcRoleEntry(
    role: DcRole,
    runId: RunId,
    snapshot: String,
    runDir: String,
    policyVersion: Option[String],
    evidenceClass: String,
    completionSha256: String
)

/** One job of a completion's `jobs`: the job's name and the SHA-256 of its job completion. */
final case class DcJob(job: String, completionSha256: String)

/** The shape of the `jobs` member of Dc (and, in part 2, of `resolution-run-completion-v1`), as
  * modules/hadoop/JOBS.md fixes it ("The `jobs` member of both completions"): a JSON array with at
  * least one element, in run order, kept as written (the decoder neither sorts it nor requires a
  * sort); each element exactly `job` and `completionSha256`; `job` 1 to 128 characters, an ASCII
  * upper-case letter followed by ASCII letters or digits, distinct across elements;
  * `completionSha256` `sha256:` and 64 lowercase hex. The exact job list is the gates', never the
  * codec's.
  */
object DcJob {

  val MaxJobNameLength: Int = 128

  def isJobName(s: String): Boolean = {
    def upper(c: Char) = c >= 'A' && c <= 'Z'
    def rest(c: Char) = upper(c) || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
    s != null && s.nonEmpty && s.length <= MaxJobNameLength && upper(s.charAt(0)) && s.forall(rest)
  }

  def checkJobs(e: Errors, path: String, jobs: Vector[DcJob]): Unit =
    if (jobs == null || jobs.contains(null)) e.add(path, "must not hold null")
    else {
      e.when(jobs.isEmpty, path, "must hold at least one job")
      jobs.zipWithIndex.foreach { case (j, i) =>
        e.when(
          !isJobName(j.job),
          path + "[" + i + "].job",
          "must be 1 to 128 characters: an ASCII upper-case letter, then ASCII letters or digits"
        )
        e.textHash(path + "[" + i + "].completionSha256", j.completionSha256)
      }
      val names = jobs.map(_.job)
      e.when(names.distinct.size != names.size, path, "must not name a job twice")
    }
}

/** The upstream roles of Dc, sorted under UnsignedUtf8. */
sealed abstract class DcRole(val wire: String, val hasPolicyVersion: Boolean) extends WireEnum

object DcRole extends WireEnumCompanion[DcRole]("DcRole") {
  case object DblpExtract extends DcRole("DBLP_EXTRACT", true)
  case object Identifier extends DcRole("IDENTIFIER", false)
  case object SourceNormalize extends DcRole("SOURCE_NORMALIZE", true)

  val values: Vector[DcRole] = Vector(DblpExtract, Identifier, SourceNormalize)
}

/** `decision-run-completion-v1`: the completion of one decision run (policy section 2.1, "Decision-
  * run completion"; record 239 A.3 and D-3; record 237 H-8).
  *
  * Lexical rules: every `runId` a RunId; every `snapshot` and `evidenceClass` a token;
  * `decisionPolicyVersion` and every label a version label; every SHA-256 member `sha256:` and 64
  * lowercase hex; every `runDir` the lexical pin (starts with `/`, no U+0000, well-formed); `bytes`
  * and `records` counts (digits only, signed 64-bit range); `producer` exactly `MatchDecisionJob`;
  * `files` paths under the lexical listed-path rule, none listed twice; `upstreams` exactly the
  * three roles sorted by role. Every JSON string is well-formed UTF-16 after decoding. `jobs` has
  * the shape of `DcJob.checkJobs` (JOBS.md); which jobs, and in which order, is the gate's (J10).
  */
sealed abstract case class DecisionRunCompletion(
    runId: RunId,
    snapshot: String,
    decisionPolicyVersion: String,
    evidenceClass: String,
    files: Vector[DcListedFile],
    candidate: DcCandidateEntry,
    upstreams: Vector[DcRoleEntry],
    records: Long,
    producer: String,
    jobs: Vector[DcJob]
) {
  def schemaVersion: String = DecisionRunCompletion.schemaVersion
}

object DecisionRunCompletion extends WireCodec[DecisionRunCompletion] {
  val typeName = "DecisionRunCompletion"
  val schemaVersion = "decision-run-completion-v1"

  /** The completion's file name, one segment directly in the decision run's directory. */
  val FileName: String = "decision-run-completion.json"

  /** The one accepted `producer` (record 237 H-1). */
  val Producer: String = "MatchDecisionJob"

  def create(
      runId: RunId,
      snapshot: String,
      decisionPolicyVersion: String,
      evidenceClass: String,
      files: Vector[DcListedFile],
      candidate: DcCandidateEntry,
      upstreams: Vector[DcRoleEntry],
      records: Long,
      producer: String,
      jobs: Vector[DcJob]
  ): Either[Vector[ValidationError], DecisionRunCompletion] =
    Validated.build[DecisionRunCompletion](
      new DecisionRunCompletion(
        runId,
        snapshot,
        decisionPolicyVersion,
        evidenceClass,
        files,
        candidate,
        upstreams,
        records,
        producer,
        jobs
      ) {}
    )(validate)

  private def runDir(e: Errors, path: String, s: String): Unit =
    ResolutionLex.runDirProblem(s).foreach(m => e.add(path, m))

  def validate(v: DecisionRunCompletion): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.runId == null, "runId", "must not be null")
    e.token("snapshot", v.snapshot)
    e.versionLabel("decisionPolicyVersion", v.decisionPolicyVersion)
    e.token("evidenceClass", v.evidenceClass)
    e.when(v.records < 0L, "records", "must not be negative")
    e.when(v.producer != Producer, "producer", "must be exactly " + Producer)
    if (v.files == null || v.files.contains(null)) e.add("files", "must not hold null")
    else {
      v.files.zipWithIndex.foreach { case (f, i) =>
        val at = "files[" + i + "]"
        ResolutionLex.listedPathProblem(f.path, FileName).foreach(m => e.add(at + ".path", m))
        e.when(f.bytes < 0L, at + ".bytes", "must not be negative")
        e.textHash(at + ".sha256", f.sha256)
      }
      val paths = v.files.map(_.path)
      e.when(paths.distinct.size != paths.size, "files", "must not list a path twice")
    }
    if (v.candidate == null) e.add("candidate", "must not be null")
    else {
      val c = v.candidate
      e.when(c.runId == null, "candidate.runId", "must not be null")
      e.token("candidate.snapshot", c.snapshot)
      runDir(e, "candidate.runDir", c.runDir)
      e.versionLabel("candidate.blockingPolicyVersion", c.blockingPolicyVersion)
      e.versionLabel("candidate.featureSetVersion", c.featureSetVersion)
      e.token("candidate.evidenceClass", c.evidenceClass)
      e.textHash("candidate.completionSha256", c.completionSha256)
    }
    if (v.upstreams == null || v.upstreams.contains(null)) e.add("upstreams", "must not hold null")
    else {
      e.when(
        v.upstreams.map(_.role) != DcRole.values,
        "upstreams",
        "must be exactly DBLP_EXTRACT, IDENTIFIER and SOURCE_NORMALIZE, sorted by role"
      )
      v.upstreams.zipWithIndex.foreach { case (u, i) =>
        val at = "upstreams[" + i + "]"
        e.when(u.runId == null, at + ".runId", "must not be null")
        e.token(at + ".snapshot", u.snapshot)
        runDir(e, at + ".runDir", u.runDir)
        if (ResolutionLex.isNullOption(u.policyVersion))
          ResolutionLex.noNullOption(e, at + ".policyVersion", u.policyVersion)
        else if (u.role != null) {
          if (u.role.hasPolicyVersion)
            u.policyVersion match {
              case Some(p) => e.versionLabel(at + ".policyVersion", p)
              case None    => e.add(at + ".policyVersion", "is required on " + u.role.wire)
            }
          else
            e.when(
              u.policyVersion.isDefined,
              at + ".policyVersion",
              "must be absent on " + u.role.wire
            )
        }
        e.token(at + ".evidenceClass", u.evidenceClass)
        e.textHash(at + ".completionSha256", u.completionSha256)
      }
    }
    DcJob.checkJobs(e, "jobs", v.jobs)
    e.result
  }

  protected def encodeFields(v: DecisionRunCompletion): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "snapshot" -> Enc.str(v.snapshot),
      "decisionPolicyVersion" -> Enc.str(v.decisionPolicyVersion),
      "evidenceClass" -> Enc.str(v.evidenceClass),
      "files" -> Enc.array(v.files)(f =>
        Enc.obj(
          "path" -> Enc.str(f.path),
          "bytes" -> Enc.long(f.bytes),
          "sha256" -> Enc.str(f.sha256)
        )
      ),
      "candidate" -> Enc.obj(
        "runId" -> Enc.str(v.candidate.runId.value),
        "snapshot" -> Enc.str(v.candidate.snapshot),
        "runDir" -> Enc.str(v.candidate.runDir),
        "blockingPolicyVersion" -> Enc.str(v.candidate.blockingPolicyVersion),
        "featureSetVersion" -> Enc.str(v.candidate.featureSetVersion),
        "evidenceClass" -> Enc.str(v.candidate.evidenceClass),
        "completionSha256" -> Enc.str(v.candidate.completionSha256)
      ),
      "upstreams" -> Enc.array(v.upstreams)(u =>
        WireValue.WObject(
          Vector(
            "role" -> Enc.str(u.role.wire),
            "runId" -> Enc.str(u.runId.value),
            "snapshot" -> Enc.str(u.snapshot),
            "runDir" -> Enc.str(u.runDir)
          ) ++ u.policyVersion.toVector.map(p => "policyVersion" -> Enc.str(p)) ++ Vector(
            "evidenceClass" -> Enc.str(u.evidenceClass),
            "completionSha256" -> Enc.str(u.completionSha256)
          )
        )
      ),
      "records" -> Enc.long(v.records),
      "producer" -> Enc.str(v.producer),
      "jobs" -> Enc.array(v.jobs)(j =>
        Enc.obj("job" -> Enc.str(j.job), "completionSha256" -> Enc.str(j.completionSha256))
      )
    )

  private object FileCodec extends ValueCodec[DcListedFile] {
    val typeName = "DcListedFile"
    protected def encodeFields(v: DcListedFile): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): DcListedFile = {
      val path = r.string("path")
      val bytes = ResolutionLex.count(r, "bytes")
      val sha = r.string("sha256")
      r.finish()
      DcListedFile(path, bytes, sha)
    }
  }

  private object CandidateCodec extends ValueCodec[DcCandidateEntry] {
    val typeName = "DcCandidateEntry"
    protected def encodeFields(v: DcCandidateEntry): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): DcCandidateEntry = {
      val runId = r.id("runId", RunId)
      val snapshot = r.string("snapshot")
      val dir = r.string("runDir")
      val blocking = r.string("blockingPolicyVersion")
      val features = r.string("featureSetVersion")
      val evidence = r.string("evidenceClass")
      val sha = r.string("completionSha256")
      r.finish()
      DcCandidateEntry(runId, snapshot, dir, blocking, features, evidence, sha)
    }
  }

  private object RoleCodec extends ValueCodec[DcRoleEntry] {
    val typeName = "DcRoleEntry"
    protected def encodeFields(v: DcRoleEntry): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): DcRoleEntry = {
      val role = r.enumValue("role", DcRole)
      val runId = r.id("runId", RunId)
      val snapshot = r.string("snapshot")
      val dir = r.string("runDir")
      // Read only where the role carries it, so an IDENTIFIER entry that holds one fails as an
      // unknown key at finish().
      val policy = if (role.hasPolicyVersion) Some(r.string("policyVersion")) else None
      val evidence = r.string("evidenceClass")
      val sha = r.string("completionSha256")
      r.finish()
      DcRoleEntry(role, runId, snapshot, dir, policy, evidence, sha)
    }
  }

  private object JobCodec extends ValueCodec[DcJob] {
    val typeName = "DcJob"
    protected def encodeFields(v: DcJob): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): DcJob = {
      val job = r.string("job")
      val sha = r.string("completionSha256")
      r.finish()
      DcJob(job, sha)
    }
  }

  protected def decodeFields(r: ObjReader): DecisionRunCompletion = {
    val runId = r.id("runId", RunId)
    val snapshot = r.string("snapshot")
    val decisionPolicyVersion = r.string("decisionPolicyVersion")
    val evidenceClass = r.string("evidenceClass")
    val files = r.recordVector("files", FileCodec)
    val candidate = r.record("candidate", CandidateCodec)
    val upstreams = r.recordVector("upstreams", RoleCodec)
    val records = ResolutionLex.count(r, "records")
    val producer = r.string("producer")
    val jobs = r.recordVector("jobs", JobCodec)
    r.finish()
    built(r)(
      create(
        runId,
        snapshot,
        decisionPolicyVersion,
        evidenceClass,
        files,
        candidate,
        upstreams,
        records,
        producer,
        jobs
      )
    )
  }

  /** The codec's strict reading of the bytes the gate's completion read (c) hands it: strict UTF-8,
    * strict JSON and every lexical rule. Right exactly when Dc reads strictly as far as the codec
    * decides; the gate's file-system checks are separate.
    */
  def readBytes(bytes: Array[Byte]): Either[Vector[ValidationError], DecisionRunCompletion] =
    ResolutionWire.decodeStrict(this, bytes)
}

/** One run entry of a slot: the run directory, RunId and snapshot with which the run is opened.
  * They are kept as written, with no grammar applied: whether the run binds is B-2's question.
  */
final case class RunConfigEntry(runDir: String, runId: String, snapshot: String)

/** `researcher-resolution-run-config-v1` (CFG; policy section 2.2, "Run configuration contract",
  * record 237 F-16).
  *
  * It represents, without rejecting, every state a rule of the policy decides: zero, one or more
  * entries in each of the five slots (X-1, X-2); any list of identity option values, unknown,
  * missing and repeated ones included, each kept as the JSON value written (X-9);
  * `maxClusterMembers` absent or any JSON value, a number kept as its exact token text (X-9,
  * section 2.2 "Numeric forms" item (1)); and every input presented outside the five slots, kept as
  * the JSON value written (X-6). It is read as strict UTF-8 and strict JSON, never through the
  * HOCON ConfigLoader. A document that is not strict JSON, is not this contract's member set, or
  * lacks a member that presents an entry (`runDir`, `runId`, `snapshot`, each a string) cannot be
  * read: an operational stop, not a refusal. Every JSON string, nested ones included, must be
  * well-formed UTF-16 after decoding. A kept value nested more than `MaxKeptValueDepth` levels
  * cannot be read either (record 320; a JSON reader's nesting limit, RFC 8259 section 9): the check
  * is iterative, so such a value gives a Left and never a StackOverflowError, and every later
  * recursive walk of a kept value (the validator, the encoder, equality and hashing) is bounded.
  */
sealed abstract case class ResolutionRunConfig(
    decision: Vector[RunConfigEntry],
    candidate: Vector[RunConfigEntry],
    identifier: Vector[RunConfigEntry],
    dblpExtract: Vector[RunConfigEntry],
    sourceNormalize: Vector[RunConfigEntry],
    identityOptions: Vector[WireValue],
    maxClusterMembers: Option[WireValue],
    otherInputs: Vector[WireValue]
) {
  def schemaVersion: String = ResolutionRunConfig.schemaVersion

  /** The exact JSON number token of `maxClusterMembers`, when it is a number. */
  def maxClusterMembersToken: Option[String] =
    maxClusterMembers match {
      case Some(WireValue.WNumber(text)) => Some(text)
      case _                             => None
    }
}

object ResolutionRunConfig extends WireCodec[ResolutionRunConfig] {
  val typeName = "ResolutionRunConfig"
  val schemaVersion = "researcher-resolution-run-config-v1"

  val SlotMembers: Vector[String] =
    Vector("decision", "candidate", "identifier", "dblpExtract", "sourceNormalize")

  /** The deepest kept value accepted: a scalar is 1 level, and an array or object is one level more
    * than its deepest element. It bounds the recursion of every walk of a kept value; it is a limit
    * of the strict reading, not a rule of the policy (record 320).
    */
  val MaxKeptValueDepth: Int = 64

  /** True when `v` is nested more than `limit` levels. Iterative (an explicit stack), so it never
    * overflows the thread's stack however deep `v` is; a null node counts as a scalar here and is
    * refused by `treeProblem`.
    */
  private def deeperThan(v: WireValue, limit: Int): Boolean = {
    val stack = new java.util.ArrayDeque[(WireValue, Int)]
    stack.push((v, 1))
    var deep = false
    while (!deep && !stack.isEmpty) {
      val (node, depth) = stack.pop()
      if (depth > limit) deep = true
      else
        node match {
          case WireValue.WArray(items) if items != null =>
            items.foreach(x => stack.push((x, depth + 1)))
          case WireValue.WObject(fields) if fields != null =>
            fields.foreach(f => if (f != null) stack.push((f._2, depth + 1)))
          case _ => ()
        }
    }
    deep
  }

  /** `treeProblem` behind the depth bound, so its recursion is bounded. */
  private def keptProblem(v: WireValue): Option[String] =
    if (deeperThan(v, MaxKeptValueDepth))
      Some("is nested more than " + MaxKeptValueDepth + " levels")
    else treeProblem(v)

  def create(
      decision: Vector[RunConfigEntry],
      candidate: Vector[RunConfigEntry],
      identifier: Vector[RunConfigEntry],
      dblpExtract: Vector[RunConfigEntry],
      sourceNormalize: Vector[RunConfigEntry],
      identityOptions: Vector[WireValue],
      maxClusterMembers: Option[WireValue],
      otherInputs: Vector[WireValue]
  ): Either[Vector[ValidationError], ResolutionRunConfig] =
    Validated.build[ResolutionRunConfig](
      new ResolutionRunConfig(
        decision,
        candidate,
        identifier,
        dblpExtract,
        sourceNormalize,
        identityOptions,
        maxClusterMembers,
        otherInputs
      ) {}
    )(validate)

  /** The first reason a kept JSON value cannot be written as the strict JSON it was read from, if
    * any. A decoded value never has one: these are the states only a hand-built tree can hold (a
    * null anywhere, a number text that is not a JSON number, a repeated key), each of which would
    * otherwise make the encoder throw or write text that does not read back (record 302 finding 2).
    */
  private def treeProblem(v: WireValue): Option[String] =
    v match {
      case null                 => Some("must not be null")
      case WireValue.WString(s) =>
        if (s == null) Some("must not hold null")
        else if (Text.isWellFormed(s)) None
        else Some("ill-formed string")
      case WireValue.WNumber(t) =>
        if (ResolutionLex.isJsonNumber(t)) None else Some("is not a JSON number token")
      case WireValue.WArray(items) =>
        if (items == null) Some("must not hold null")
        else items.iterator.map(treeProblem).collectFirst { case Some(m) => m }
      case WireValue.WObject(items) =>
        if (items == null || items.contains(null)) Some("must not hold null")
        else if (items.map(_._1).distinct.size != items.size) Some("repeats a key")
        else
          items.iterator
            .map { case (k, x) =>
              if (k == null || !Text.isWellFormed(k)) Some("ill-formed key") else treeProblem(x)
            }
            .collectFirst { case Some(m) => m }
      case _ => None
    }

  def validate(v: ResolutionRunConfig): Vector[ValidationError] = {
    val e = new Errors
    Vector(v.decision, v.candidate, v.identifier, v.dblpExtract, v.sourceNormalize)
      .zip(SlotMembers)
      .foreach { case (slot, name) =>
        if (slot == null || slot.contains(null)) e.add(name, "must not hold null")
        else
          slot.zipWithIndex.foreach { case (x, i) =>
            Vector("runDir" -> x.runDir, "runId" -> x.runId, "snapshot" -> x.snapshot).foreach {
              case (k, s) =>
                if (s == null) e.add(name + "[" + i + "]." + k, "must not be null")
                else if (!Text.isWellFormed(s))
                  e.add(name + "[" + i + "]." + k, "contains an unpaired surrogate")
            }
          }
      }
    if (v.identityOptions == null) e.add("identityOptions", "must not be null")
    else
      v.identityOptions.zipWithIndex.foreach { case (x, i) =>
        keptProblem(x).foreach(m => e.add("identityOptions[" + i + "]", m))
      }
    if (v.maxClusterMembers == null) e.add("maxClusterMembers", "must not be null")
    else
      v.maxClusterMembers.foreach(x => keptProblem(x).foreach(m => e.add("maxClusterMembers", m)))
    if (v.otherInputs == null) e.add("otherInputs", "must not be null")
    else
      v.otherInputs.zipWithIndex.foreach { case (x, i) =>
        keptProblem(x).foreach(m => e.add("otherInputs[" + i + "]", m))
      }
    e.result
  }

  private def entriesWire(slot: Vector[RunConfigEntry]): WireValue =
    Enc.array(slot)(x =>
      Enc.obj(
        "runDir" -> Enc.str(x.runDir),
        "runId" -> Enc.str(x.runId),
        "snapshot" -> Enc.str(x.snapshot)
      )
    )

  protected def encodeFields(v: ResolutionRunConfig): Vector[(String, WireValue)] =
    Vector(
      "decision" -> entriesWire(v.decision),
      "candidate" -> entriesWire(v.candidate),
      "identifier" -> entriesWire(v.identifier),
      "dblpExtract" -> entriesWire(v.dblpExtract),
      "sourceNormalize" -> entriesWire(v.sourceNormalize),
      "identityOptions" -> WireValue.WArray(v.identityOptions)
    ) ++ v.maxClusterMembers.toVector.map(x => "maxClusterMembers" -> x) ++
      Vector("otherInputs" -> WireValue.WArray(v.otherInputs))

  private object EntryCodec extends ValueCodec[RunConfigEntry] {
    val typeName = "RunConfigEntry"
    protected def encodeFields(v: RunConfigEntry): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): RunConfigEntry = {
      val dir = r.string("runDir")
      val runId = r.string("runId")
      val snapshot = r.string("snapshot")
      r.finish()
      RunConfigEntry(dir, runId, snapshot)
    }
  }

  protected def decodeFields(r: ObjReader): ResolutionRunConfig = {
    val slots = SlotMembers.map(m => r.recordVector(m, EntryCodec))
    val options = r.array("identityOptions")
    // `maxClusterMembers` may be absent: read it only when present, so finish() still refuses any
    // member this contract does not name.
    val max =
      try Some(r.value("maxClusterMembers"))
      catch { case _: DecodeFailure => None }
    val others = r.array("otherInputs")
    r.finish()
    built(r)(create(slots(0), slots(1), slots(2), slots(3), slots(4), options, max, others))
  }

  /** Strict UTF-8 and strict JSON, then the contract (see `ResolutionWire.decodeStrict`). */
  def readBytes(bytes: Array[Byte]): Either[Vector[ValidationError], ResolutionRunConfig] =
    ResolutionWire.decodeStrict(this, bytes)
}
