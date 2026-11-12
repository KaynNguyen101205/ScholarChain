package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  InvalidPathException,
  LinkOption,
  Path,
  Paths,
  StandardCopyOption,
  StandardOpenOption
}
import java.time.Instant
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.concurrent.duration.*
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path as HadoopPath}
import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.input.{FileInputFormat, TextInputFormat}
import org.apache.hadoop.mapreduce.lib.output.{FileOutputFormat, MultipleOutputs}
import org.apache.hadoop.mapreduce.{Job, Mapper, Reducer}

import scholarchain.domain.{
  AuthorMention,
  AuthorshipRecord,
  CandidateRunRead,
  CanonicalResearcher,
  CompletionArtifact,
  CompletionUpstream,
  CompletionValue,
  DcJob,
  DecisionEntryRead,
  DecodedLines,
  Enc,
  EncodeRefusal,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  GroupRead,
  IdHash,
  IdentifierRunRead,
  ListedFileRead,
  MatchCandidate,
  MatchDecisionV2,
  ObservationRead,
  PreComputationResult,
  PublishedCandidate,
  RecordedCounter,
  RecordedUpstream,
  ResearcherCount,
  ResearcherMembership,
  ResolutionArtifact,
  ResolutionBoundary,
  ResolutionCompletionState,
  ResolutionGatePass,
  ResolutionInvariants,
  ResolutionKillState,
  ResolutionLex,
  ResolutionModel,
  ResolutionOutcomeJob,
  ResolutionOutcomeKind,
  ResolutionOutputs,
  ResolutionProducers,
  ResolutionRules,
  ResolutionRunCompletion,
  ResolutionRunConfig,
  ResolutionRunContext,
  ResolutionRunOutcome,
  ResolutionUpstreamRole,
  ResolutionWire,
  ResolutionWritten,
  ReviewQueueItem,
  RrcArtifact,
  RrcListedFile,
  RrcUpstream,
  RunConfigEntry,
  RunId,
  SourceRunRead,
  SourceSubjectKind,
  UnsignedUtf8,
  ValidationError,
  WireCodec,
  WireJson,
  WireValue,
  WorkRecord
}

// Phase 5A, obligation 4, plan I3 (JOBS.md, "J11 ResearcherResolutionJob, the resolution run";
// policy `researcher-resolution-v1`, accepted; work order 5A-HE-I3). The J11 driver: the steps before
// the run directory exists (parameters, paths, JVM and encoding guards, P, CFG, the slot `runDir`
// form of D1, the gate pass with its pre-scan, the rules decided before computation, the F-17 seam
// guard, the label, occupancy and the leaf), then the manifest, the copy pass, the computation, the
// job, U2, X-15 and X-10, the pre-staging bounds, the completion encoding, U3, staging, the final
// sample, the commit, the in-run check and `settle`. No identity comes from this file: every rule,
// binding state, listing, computed record, recomputation and invariant is a `modules/core` function
// (`ResolutionRules`, `ResolutionModel`, `ResolutionProducers`, `ResolutionInvariants`), called only
// under the accepted set the run was started with, and every record is encoded by its core codec.
// The public `run` refuses with X-9, before its run directory exists, every run whose policy bytes
// do not hash to a value of ACC (`ResolutionAcceptance.Production`: exactly the accepted RR SHA-256
// since work order 5A-HE-ACC); the other clauses of X-9 are the core rule function's.

/** The run bounds of J11 (JOBS.md, "J11 bounds (unevaluated)"). Each is explicit and recorded in
  * the manifest; none is policy, and all are unevaluated design values for bounded local testing.
  * The reader byte bounds (`ResolutionGate`) and GB (`DecisionRunGate.ByteBound`) are constants of
  * the gates, not parameters.
  */
final case class ResolutionRunBounds(
    maxPrescanBytes: Long,
    maxPrescanRecords: Long,
    maxOutputLineBytes: Long,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object ResolutionRunBounds {
  val design: ResolutionRunBounds = ResolutionRunBounds(
    maxPrescanBytes = 268435456L,
    maxPrescanRecords = 4000000L,
    maxOutputLineBytes = 8388608L,
    maxWorkDirBytes = 536870912L,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )

  def named(b: ResolutionRunBounds): Vector[(String, Long)] = Vector(
    "maxPrescanBytes" -> b.maxPrescanBytes,
    "maxPrescanRecords" -> b.maxPrescanRecords,
    "maxOutputLineBytes" -> b.maxOutputLineBytes,
    "maxWorkDirBytes" -> b.maxWorkDirBytes,
    "deadlineMillis" -> b.deadline.toMillis,
    "killGraceMillis" -> b.killGrace.toMillis,
    "watchdogIntervalMillis" -> b.watchdogInterval.toMillis
  )
}

/** The parameters of a resolution run (JOBS.md, "Parameters, the configuration and the policy
  * file"). `logDir` is the runner's log directory, checked by step 2 when given.
  */
final case class ResolutionRunParams(
    config: Path,
    policyFile: Path,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: ResolutionRunBounds,
    logDir: Option[Path] = None
)

/** The pre-run counts of the typed result and the manifest (JOBS.md, "Pre-run counts"). Per
  * decision entry: the completion's classification and the outcome's.
  */
final case class ResolutionPreRunCounts(
    decisionEntries: Long,
    entryClassifications: Vector[(String, String)],
    listedFilesPresent: Long,
    listedFilesAbsent: Long,
    listedFilesNotStrict: Long,
    decisionLines: Long,
    decisionRecords: Long,
    decisionNonRecords: Long,
    dblpMentions: Long,
    dblpWorks: Long,
    openalexMentions: Long,
    openalexWorks: Long,
    observations: Long,
    groups: Long,
    candidates: Long
) {
  def lines: Vector[String] =
    entryClassifications.zipWithIndex.map { case ((c, o), i) =>
      s"pre.decision.entry.$i completion=$c outcome=$o"
    } ++ Vector(
      "pre.decision.entries=" + decisionEntries,
      "pre.listed.present=" + listedFilesPresent,
      "pre.listed.absent=" + listedFilesAbsent,
      "pre.listed.notStrict=" + listedFilesNotStrict,
      "pre.decision.lines=" + decisionLines,
      "pre.decision.records=" + decisionRecords,
      "pre.decision.nonRecords=" + decisionNonRecords,
      "pre.j01.mentions=" + dblpMentions,
      "pre.j01.works=" + dblpWorks,
      "pre.j02.mentions=" + openalexMentions,
      "pre.j02.works=" + openalexWorks,
      "pre.j03.observations=" + observations,
      "pre.j04.groups=" + groups,
      "pre.candidates=" + candidates
    )

  def toWire: WireValue =
    Enc.obj(
      "decisionEntries" -> Enc.long(decisionEntries),
      "entries" -> Enc.array(entryClassifications) { case (c, o) =>
        Enc.obj("completion" -> Enc.str(c), "outcome" -> Enc.str(o))
      },
      "listedFilesPresent" -> Enc.long(listedFilesPresent),
      "listedFilesAbsent" -> Enc.long(listedFilesAbsent),
      "listedFilesNotStrict" -> Enc.long(listedFilesNotStrict),
      "decisionLines" -> Enc.long(decisionLines),
      "decisionRecords" -> Enc.long(decisionRecords),
      "decisionNonRecords" -> Enc.long(decisionNonRecords),
      "dblpMentions" -> Enc.long(dblpMentions),
      "dblpWorks" -> Enc.long(dblpWorks),
      "openalexMentions" -> Enc.long(openalexMentions),
      "openalexWorks" -> Enc.long(openalexWorks),
      "observations" -> Enc.long(observations),
      "groups" -> Enc.long(groups),
      "candidates" -> Enc.long(candidates)
    )
}

/** The typed result of a resolution run (JOBS.md, "The typed result"). `bindingState` is None when
  * step 7 was not completed. `resolutionRunCompletion` is None for a run with no run directory.
  */
final case class ResolutionRunResult(
    outcome: RunOutcome,
    detail: String,
    refusalCode: Option[String],
    bindingState: Option[String],
    policyRefusals: Vector[String],
    refusalCounts: Vector[(String, Long)],
    preRunCounts: Option[ResolutionPreRunCounts],
    failureReason: Option[String],
    innerReason: Option[String],
    boundKind: Option[String],
    failedInvariants: Vector[String],
    unrepresentableResearchers: Option[Long],
    runDir: Option[Path],
    evidenceClass: Option[String],
    resolutionRunCompletion: Option[String],
    resolutionPublished: Boolean,
    resolutionRunCompletionSha256: Option[String],
    outcomeWritten: Boolean,
    killStates: Vector[KillState],
    jobs: Vector[JobReport]
) {
  def exitCode: Int = outcome.exitCode

  /** The code the RESULT line prints: the refusal code, the failure reason, or none. */
  def code: String = refusalCode.orElse(failureReason).getOrElse("none")

  /** The one line the runner prints (JOBS.md, "The typed result"). */
  def resultLine: String =
    s"RESULT outcome=${outcome.wire} code=$code state=${bindingState.getOrElse("null")} " +
      "policyRefusals=" + policyRefusals.mkString(",")
}

/** What the candidate gate gives the gate pass: the published run, its outcome's evidence class and
  * the outcome text it accepted (CO's counters are read from that text).
  */
private[hadoop] final case class CandidateGateResult(
    published: CandidatePublished,
    evidenceClass: String,
    outcomeText: String
)

/** What the identifier gate gives the gate pass: its evidence and the outcome text it accepted. */
private[hadoop] final case class IdentifierGateResult(
    evidence: IdentifierEvidence,
    outcomeText: String
)

/** The gate calls of the gate pass, U2 and U3 (JOBS.md, step 7; D1's "gate-pass seam"). The
  * production value calls the gates unchanged; a spec's recording value proves that no gate is
  * called (D1) and which arguments each call gets (driver obligation (a), records 380 and 391). No
  * runner reaches another value.
  */
private[hadoop] trait ResolutionGateCalls {
  def decision(runDir: Path, byteBound: Long, fileNameEncoding: String): DecisionRunRead
  def candidate(
      fs: FileSystem,
      runDir: HadoopPath,
      runId: RunId,
      snapshot: String
  ): Either[PublicationRefused, CandidateGateResult]
  def identifier(
      fs: FileSystem,
      runDir: HadoopPath,
      runId: RunId,
      snapshot: String
  ): Either[PublicationRefused, IdentifierGateResult]
  def dblpExtract(
      fs: FileSystem,
      runDir: HadoopPath,
      runId: RunId,
      snapshot: String
  ): Either[PublicationRefused, UpstreamEvidence]
  def sourceNormalize(
      fs: FileSystem,
      runDir: HadoopPath,
      runId: RunId,
      snapshot: String
  ): Either[PublicationRefused, UpstreamEvidence]
}

private[hadoop] object ResolutionGateCalls {

  /** The gates, unchanged: `openDecisionRun`, `openCandidate`, `openIdentifier`, `openDblpExtract`
    * and `openSource` for OPENALEX with the outcome rule.
    */
  object Production extends ResolutionGateCalls {
    def decision(runDir: Path, byteBound: Long, fileNameEncoding: String): DecisionRunRead =
      DecisionRunGate.openDecisionRunWith(runDir, byteBound, fileNameEncoding)
    def candidate(fs: FileSystem, runDir: HadoopPath, runId: RunId, snapshot: String) =
      CandidateGate
        .openCandidateOutcome(fs, runDir, runId, snapshot)
        .map { case (p, e, t) => CandidateGateResult(p, e, t) }
    def identifier(fs: FileSystem, runDir: HadoopPath, runId: RunId, snapshot: String) =
      CandidateGate
        .openIdentifierOutcome(fs, runDir, runId, snapshot)
        .map { case (e, t) => IdentifierGateResult(e, t) }
    def dblpExtract(fs: FileSystem, runDir: HadoopPath, runId: RunId, snapshot: String) =
      PublicationGate.openDblpExtractEvidence(fs, runDir, runId, snapshot)
    def sourceNormalize(fs: FileSystem, runDir: HadoopPath, runId: RunId, snapshot: String) =
      PublicationGate.openSourceEvidence(fs, runDir, runId, snapshot)
  }
}

/** The test seams of J11 (JOBS.md, "Publication, the commit, the in-run check and `settle`"; F-17).
  * Only `ResolutionPipeline.runWith` takes them; the public `run` uses `Production`, whose every
  * hook is the production value, and no runner reaches another value. `rules`, `computation` and
  * `encodeCompletion` exist so that a spec can show the operational stops of driver obligation (c)
  * (record 380), which no input reaches; their production values are the core functions.
  */
private[hadoop] final case class ResolutionSeams(
    gates: ResolutionGateCalls = ResolutionGateCalls.Production,
    betweenPasses: Path => Unit = _ => (),
    afterCommit: Path => Unit = _ => (),
    control: Job => JobControl = new HadoopJobControl(_),
    customize: Job => Unit = _ => (),
    readerBounds: ResolutionBounds = ResolutionBounds.Production,
    decisionByteBound: Long = DecisionRunGate.ByteBound,
    walkReads: ResolutionWalkReads = ResolutionWalkReads.Production,
    rules: ResolutionGatePass => PreComputationResult = ResolutionRules.evaluate,
    computation: (ResolutionRules.BoundRuns, ResolutionRunContext) => ResolutionModel =
      ResolutionModel.compute,
    encodeCompletion: ResolutionRunCompletion => String = ResolutionRunCompletion.write,
    jvmSpecification: () => String = () => System.getProperty("java.specification.version"),
    fileNameEncoding: () => String = () => System.getProperty("sun.jnu.encoding")
)

private[hadoop] object ResolutionSeams {
  val Production: ResolutionSeams = ResolutionSeams()
}

/** The internal job's keys, counters and routing (JOBS.md, J11 "As implemented (I3)"). */
object ResolutionJobKeys {
  private val Prefix = "scholarchain.resolution."
  val MaxOutputLineBytes: String = Prefix + "max.output.line.bytes"
}

object ResolutionCounters {
  val Group = "ScholarChainResolution"

  private def resolution(name: String) = CounterName(Group, name, "records")

  def routed(directory: String): CounterName =
    resolution("ROUTED_" + directory.toUpperCase(java.util.Locale.ROOT).replace('-', '_'))

  val EncodeRefusals: CounterName = resolution("ENCODE_REFUSALS")

  /** The nine `ScholarChainIngest` counters every job touches. */
  val Ingest: Vector[CounterName] = Vector(
    DblpCounters.Input,
    DblpCounters.Accepted,
    DblpCounters.Rejected,
    DblpCounters.Duplicate,
    DblpCounters.Conflict,
    DblpCounters.OversizeBlock,
    DblpCounters.EmittedPair,
    DblpCounters.MissingKey,
    DblpCounters.SchemaFailure
  )

  /** The closed `ScholarChainResolution` catalog (6 of at most 64). */
  val Catalog: Vector[CounterName] =
    ResolutionRouting.Routed.map(r => routed(r._1)) :+ EncodeRefusals
}

/** The artifact directories and the routing of the internal job's input lines. */
object ResolutionRouting {

  /** The internal output of encode refusals (`resolution-encode-refusal-v1`); never published. */
  val EncodeRefusalsDir: String = "encode-refusals"
  val EncodeRefusalSchema: String = "resolution-encode-refusal-v1"

  def directoryOf(a: ResolutionArtifact): String =
    a match {
      case ResolutionArtifact.Authorships      => "authorships"
      case ResolutionArtifact.Counts           => "counts"
      case ResolutionArtifact.DerivedDecisions => "derived-decisions"
      case ResolutionArtifact.Membership       => "membership"
      case ResolutionArtifact.Researchers      => "researchers"
      case ResolutionArtifact.ReviewItems      => "review-items"
    }

  /** The artifacts the job writes (COUNTS is written by the driver after the job). */
  val Routed: Vector[(String, ResolutionArtifact)] =
    Vector(
      ResolutionArtifact.Authorships,
      ResolutionArtifact.DerivedDecisions,
      ResolutionArtifact.Membership,
      ResolutionArtifact.Researchers,
      ResolutionArtifact.ReviewItems
    ).map(a => directoryOf(a) -> a)

  val Outputs: Vector[NamedOutput] =
    Routed.map(r => NamedOutput(r._1)) :+ NamedOutput(EncodeRefusalsDir)

  /** True when `line` decodes, canonically, under the codec of the artifact at `directory`. */
  def decodes(directory: String, line: Array[Byte]): Boolean =
    directory match {
      case "authorships"       => ResolutionWire.decodeLine(AuthorshipRecord, line).isRight
      case "derived-decisions" => ResolutionWire.decodeLine(MatchDecisionV2, line).isRight
      case "membership"        => ResolutionWire.decodeLine(ResearcherMembership, line).isRight
      case "researchers"       => ResolutionWire.decodeLine(CanonicalResearcher, line).isRight
      case "review-items"      => ResolutionWire.decodeLine(ReviewQueueItem, line).isRight
      case _                   => false
    }

  /** The INTEGRITY reasons of J11's job (the catalog of JOBS.md's `failureReason`). */
  val PlanLineMalformed: String = "PLAN_LINE_MALFORMED"
  val OutputNotDecoded: String = "OUTPUT_NOT_DECODED"
  val OutputLineTooLarge: String = "MAX_OUTPUT_LINE_BYTES"
  val IntegrityReasons: Set[String] = Set(PlanLineMalformed, OutputNotDecoded)
}

/** The map side of `ResearcherResolutionJob`: each line of the driver's internal input
  * `resolution-input/part-00000` is `<directory> TAB <line>`, the line being a core encoder's
  * output. The whole line is the key, so the reducers see every line in byte order and a file's
  * content depends on the reducer count only. A line of any other form is INTEGRITY
  * `PLAN_LINE_MALFORMED`. No record is built, chosen or changed here.
  */
class ResolutionRouteMapper extends Mapper[LongWritable, Text, Text, Text] {
  private val empty = new Text()

  override def setup(context: Mapper[LongWritable, Text, Text, Text]#Context): Unit =
    (ResolutionCounters.Ingest ++ ResolutionCounters.Catalog).foreach(c =>
      context.getCounter(c.group, c.name).increment(0L)
    )

  override def map(
      key: LongWritable,
      value: Text,
      context: Mapper[LongWritable, Text, Text, Text]#Context
  ): Unit = {
    context.getCounter(DblpCounters.Input.group, DblpCounters.Input.name).increment(1L)
    val bytes = value.getBytes
    val n = value.getLength
    var tab = 0
    while (tab < n && bytes(tab) != '\t'.toByte) tab += 1
    val directory = new String(bytes, 0, tab, StandardCharsets.US_ASCII)
    val known =
      directory == ResolutionRouting.EncodeRefusalsDir ||
        ResolutionRouting.Routed.exists(_._1 == directory)
    if (tab >= n || !known)
      throw TaskSignal.raise(
        context.getConfiguration,
        context.getTaskAttemptID.toString,
        TaskSignal(ResolutionRouting.PlanLineMalformed, "input offset " + key.get)
      )
    val k = new Text()
    k.set(bytes, 0, n)
    context.write(k, empty)
  }
}

/** The reduce side: decodes each line under its artifact's core codec (a line that does not decode
  * is INTEGRITY `OUTPUT_NOT_DECODED`) and writes it, once per occurrence, to its artifact
  * directory.
  */
class ResolutionRouteReducer extends Reducer[Text, Text, NullWritable, Text] {
  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxLine: Long = 0L

  override def setup(context: Reducer[Text, Text, NullWritable, Text]#Context): Unit = {
    outputs = new MultipleOutputs(context)
    maxLine = context.getConfiguration.getLong(ResolutionJobKeys.MaxOutputLineBytes, 0L)
    (ResolutionCounters.Ingest ++ ResolutionCounters.Catalog).foreach(c =>
      context.getCounter(c.group, c.name).increment(0L)
    )
  }

  override def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    val bytes = key.getBytes
    val n = key.getLength
    var tab = 0
    while (tab < n && bytes(tab) != '\t'.toByte) tab += 1
    val directory = new String(bytes, 0, tab, StandardCharsets.US_ASCII)
    val line = java.util.Arrays.copyOfRange(bytes, tab + 1, n)
    def signal(kind: String, detail: String): RuntimeException =
      TaskSignal.raise(
        context.getConfiguration,
        context.getTaskAttemptID.toString,
        TaskSignal(kind, detail)
      )
    if (line.length.toLong > maxLine)
      throw signal(ResolutionRouting.OutputLineTooLarge, directory + ": " + line.length + " bytes")
    val refusal = directory == ResolutionRouting.EncodeRefusalsDir
    if (!refusal && !ResolutionRouting.decodes(directory, line))
      throw signal(ResolutionRouting.OutputNotDecoded, directory)
    val counter =
      if (refusal) ResolutionCounters.EncodeRefusals else ResolutionCounters.routed(directory)
    val text = new Text(line)
    val it = values.iterator()
    while (it.hasNext) {
      it.next()
      NamedOutput(directory).write(outputs, text)
      context.getCounter(DblpCounters.Accepted.group, DblpCounters.Accepted.name).increment(1L)
      context.getCounter(counter.group, counter.name).increment(1L)
    }
  }

  override def cleanup(context: Reducer[Text, Text, NullWritable, Text]#Context): Unit =
    if (outputs != null) outputs.close()
}

/** The J11 driver (JOBS.md, J11). `run` is the public entry and uses
  * `ResolutionAcceptance.Production` and the production seams only; `runWith` is the F-17 seam
  * (`private[hadoop]`), which synthetic tests call with the Test-classpath set.
  */
object ResolutionPipeline {

  /** The job list (JOBS.md, "The `jobs` member of both completions"): the gate's constant. */
  val JobNames: Vector[String] = ResolutionJobNames.All
  val Job: String = ResolutionJobNames.Resolution

  val ManifestSchemaVersion: String = "resolution-run-manifest-v1"
  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val DecisionInputDir: String = "decision-input"
  val ResolutionInputDir: String = "resolution-input"
  val StagedName: String = "_" + ResolutionRunCompletion.FileName + ".tmp"
  val RevokedName: String = "_" + ResolutionRunCompletion.FileName + ".revoked"

  /** REFUSED codes (before the run directory exists). */
  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val UnsupportedJvm = "UNSUPPORTED_JVM"
    val FileNameEncoding: String = DecisionRunGate.EncodingStop
    val PolicyFileUnreadable = "POLICY_FILE_UNREADABLE"
    val ConfigUnreadable = "CONFIG_UNREADABLE"
    val ConfigChanged = "CONFIG_CHANGED"
    val PrescanLimit = "PRESCAN_LIMIT_EXCEEDED"
    val PolicyRefused = "POLICY_REFUSED"
    val SyntheticRealInput = "SYNTHETIC_ACCEPTANCE_REAL_INPUT"

    /** SD-13: SYNTHETIC-derived input under `ResolutionAcceptance.Production` (step 8a). */
    val ProductionSyntheticInput = "PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT"
    val Occupied = "RUN_DIRECTORY_OCCUPIED"
    val PreconditionFailed = "PRECONDITION_FAILED"
  }

  /** `failureReason` tokens after the run directory exists. */
  object Failure {
    val PolicyRefused = "POLICY_REFUSED"
    val CopyPassRunDirectory = "COPY_PASS_RUN_DIRECTORY"
    val CopyPassCompletionNotPresent = "COPY_PASS_COMPLETION_NOT_PRESENT"
    val CopyPassCompletionChanged = "COPY_PASS_COMPLETION_CHANGED"
    val CopyPassOutcomeNotAccepted = "COPY_PASS_OUTCOME_NOT_ACCEPTED"
    val CopyPassFileNotPresent = "COPY_PASS_FILE_NOT_PRESENT"
    val CopyNotWritten = "COPY_NOT_WRITTEN"
    val CopyShaMismatch = "COPY_SHA_MISMATCH"
    val CompletionEncodeRefused = "COMPLETION_ENCODE_REFUSED"
    val UpstreamChanged = "UPSTREAM_CHANGED"
    val ResolutionCheckRefused = "RESOLUTION_CHECK_REFUSED"
    val InvariantMismatch = "INVARIANT_MISMATCH"
    val JobFailed = "JOB_FAILED"
    val RunBound = "RUN_BOUND"
    val Deadline = "DEADLINE"
    val RunProtocolFailed = "RUN_PROTOCOL_FAILED"
    val RunDirectoryCreateFailed = "RUN_DIRECTORY_CREATE_FAILED"
    val DecisionRunChanged = "DECISION_RUN_CHANGED"
  }

  /** `boundKind` tokens. */
  object Bound {
    val WorkDir = "MAX_WORK_DIR_BYTES"
    val OutputLine = "MAX_OUTPUT_LINE_BYTES"
    val ListedArtifacts = "MAX_LISTED_ARTIFACT_BYTES"
    val JobCompletion = "MAX_JOB_COMPLETION_BYTES"
    val Completion = "MAX_COMPLETION_BYTES"
  }

  /** Runs J11 under `ResolutionAcceptance.Production`, the only accepted set a runner uses. */
  def run(params: ResolutionRunParams): ResolutionRunResult =
    new ResolutionRun(params, ResolutionAcceptance.Production, ResolutionSeams.Production).execute()

  /** The F-17 seam: the same run under another accepted set and test seams. Test-only. */
  private[hadoop] def runWith(
      params: ResolutionRunParams,
      acceptance: PolicyAcceptance,
      seams: ResolutionSeams = ResolutionSeams.Production
  ): ResolutionRunResult =
    new ResolutionRun(params, acceptance, seams).execute()

  /** Step 2: absolute, and ASCII letters, digits and `/ . _ - =` only. */
  def isSafeRunPath(p: Path): Boolean =
    p != null && p.isAbsolute && {
      val s = p.toString
      s.nonEmpty && s.forall(c =>
        (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ||
          c == '/' || c == '.' || c == '_' || c == '-' || c == '='
      )
    }

  /** Step 6a (D1, R-W3): None when `runDir` parses as a local path, is absolute and has no name
    * element `.` or `..`; otherwise the reason. Works on the string only: nothing is resolved,
    * opened or read.
    */
  def slotRunDirProblem(runDir: String): Option[String] =
    (try Right(Paths.get(runDir))
    catch { case e: InvalidPathException => Left(e) }) match {
      case Left(e)  => Some("does not parse as a local path (" + e.getClass.getSimpleName + ")")
      case Right(p) =>
        if (!p.isAbsolute) Some("is not absolute")
        else if (ResolutionGate.hasDotElement(p)) Some("has a . or .. element")
        else None
    }

  /** The detail form of `resolution-run-outcome-v1`: every character outside U+0020 to U+007E is
    * replaced by `?`, and the text is truncated to 1,024 characters.
    */
  def outcomeDetail(text: String): String =
    String
      .valueOf(text)
      .map(c => if (c >= ' ' && c <= '~') c else '?')
      .take(1024)

  /** RecordedCounter of `name` in group `group` of the job report `job` of an outcome text: Value
    * only for a JSON number token in the one count form; NotRecorded when the job report, the group
    * or the counter is absent; OtherForm for any other value, or for two job reports of one name.
    */
  def recordedCounter(
      outcomeText: String,
      job: String,
      group: String,
      name: String
  ): RecordedCounter = {
    def field(v: WireValue, n: String): Option[WireValue] =
      v match {
        case WireValue.WObject(fs) => fs.collectFirst { case (`n`, x) => x }
        case _                     => None
      }
    WireJson.parse(outcomeText).toOption.flatMap(field(_, "jobs")) match {
      case Some(WireValue.WArray(items)) =>
        items.filter(i => field(i, "job").contains(WireValue.WString(job))) match {
          case Vector()    => RecordedCounter.NotRecorded
          case Vector(one) =>
            field(one, "counters").map(c => (c, field(c, group))) match {
              case None                                       => RecordedCounter.NotRecorded
              case Some((WireValue.WObject(_), None))         => RecordedCounter.NotRecorded
              case Some((WireValue.WObject(_), Some(groupV))) =>
                groupV match {
                  case WireValue.WObject(_) =>
                    field(groupV, name) match {
                      case None                       => RecordedCounter.NotRecorded
                      case Some(WireValue.WNumber(t)) =>
                        ResolutionLex
                          .countText(t)
                          .fold[RecordedCounter](RecordedCounter.OtherForm)(
                            RecordedCounter.Value(_)
                          )
                      case Some(_) => RecordedCounter.OtherForm
                    }
                  case _ => RecordedCounter.OtherForm
                }
              case Some(_) => RecordedCounter.OtherForm
            }
          case _ => RecordedCounter.OtherForm
        }
      case Some(_) => RecordedCounter.OtherForm
      case None    => RecordedCounter.NotRecorded
    }
  }

  private val PollInterval = 100.millis

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[String] = None,
      reason: Option[String] = None,
      inner: Option[String] = None,
      bound: Option[String] = None,
      policyRefusals: Vector[String] = Vector.empty,
      refusalCounts: Vector[(String, Long)] = Vector.empty,
      failedInvariants: Vector[String] = Vector.empty,
      unrepresentable: Option[Long] = None
  )

  private type Step[A] = Either[Stop, A]

  private final class PrescanLimit(detail: String) extends RuntimeException(detail)
  private final class UpstreamChangedDuringPrescan(detail: String) extends RuntimeException(detail)

  /** The gate pass, as the rules and the later steps read it. `decision` is the gate's result for
    * each decision entry; the other members are None when their gate was not called or refused.
    */
  private final case class GatePass(
      pass: ResolutionGatePass,
      decision: Vector[DecisionRunRead],
      candidate: Option[CandidateGateResult],
      identifier: Option[IdentifierGateResult],
      dblp: Option[UpstreamEvidence],
      source: Option[UpstreamEvidence],
      counts: ResolutionPreRunCounts
  )

  /** The computed output lines: per routed artifact directory, the encoded lines, in model order.
    */
  private final case class Plan(
      lines: Vector[(String, Array[Byte])],
      counts: Option[Array[Byte]],
      refusals: Vector[EncodeRefusal]
  )

  private final class ResolutionRun(
      params: ResolutionRunParams,
      acceptance: PolicyAcceptance,
      seams: ResolutionSeams
  ) {
    private val started = Instant.now()
    private var config: ResolutionRunConfig = null
    private var policySha256: String = null
    private var gatePass: GatePass = null
    private var preResult: Option[PreComputationResult] = None
    private var evidenceClass: Option[String] = None
    private var runDir: Path = null
    private var hadoopRunDir: HadoopPath = null
    private var snapshot: String = null
    private var fs: FileSystem = null
    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var manifestWritten = false
    private var state: ResolutionCompletionState = ResolutionCompletionState.NotStaged
    private var stagedSha256: Option[String] = None
    private var pendingOutcome: Option[(String, Long)] = None

    private def bounds = params.bounds
    private def refuse(code: String, detail: String): Stop =
      Stop(RunOutcome.Refused, detail, refusal = Some(code))
    private def fail(reason: String, detail: String, inner: Option[String] = None): Stop =
      Stop(RunOutcome.Failed, detail, reason = Some(reason), inner = inner)
    private def exceeded(kind: String, detail: String): Stop =
      Stop(
        RunOutcome.BoundExceeded,
        kind + ": " + detail,
        reason = Some(Failure.RunBound),
        bound = Some(kind)
      )
    private def noteKill(s: KillState): Unit = killStates = killStates :+ s

    // ---- steps 1 to 11: before the run directory exists ---------------------------------------

    private def checkParameters(): Step[Unit] = {
      val p = params
      def positive(d: FiniteDuration) = d != null && d.toNanos > 0L
      if (p == null) Left(refuse(Refusal.InvalidParameter, "no parameters"))
      else if (p.runId == null) Left(refuse(Refusal.InvalidParameter, "the RunId is required"))
      else if (p.runRoot == null || p.config == null || p.policyFile == null)
        Left(refuse(Refusal.InvalidParameter, "the run root, config and policy file are required"))
      else if (p.baseCommit == null || !p.baseCommit.matches("[0-9a-f]{40}"))
        Left(
          refuse(Refusal.InvalidParameter, "the base commit must be 40 lowercase hex characters")
        )
      else if (p.treeStatement == null || p.treeStatement.isBlank)
        Left(refuse(Refusal.InvalidParameter, "the tree statement is required"))
      else if (p.splitBytes <= 0L)
        Left(refuse(Refusal.InvalidParameter, "the split size must be positive"))
      else if (p.reducers <= 0)
        Left(refuse(Refusal.InvalidParameter, "the reducer count must be positive"))
      else if (
        p.bounds == null || p.bounds.maxPrescanBytes <= 0L || p.bounds.maxPrescanRecords <= 0L ||
        p.bounds.maxOutputLineBytes <= 0L || p.bounds.maxWorkDirBytes <= 0L ||
        !positive(p.bounds.deadline) || !positive(p.bounds.killGrace) ||
        !positive(p.bounds.watchdogInterval)
      ) Left(refuse(Refusal.InvalidParameter, "every bound must be positive"))
      else if (p.logDir == null) Left(refuse(Refusal.InvalidParameter, "logDir must not be null"))
      else Right(())
    }

    private def checkPaths(): Step[Unit] = {
      val named = Vector(
        "run root" -> params.runRoot,
        "config" -> params.config,
        "policy file" -> params.policyFile
      ) ++ params.logDir.map("log directory" -> _).toVector
      named.collectFirst { case (n, p) if !isSafeRunPath(p) => n } match {
        case Some(n) =>
          Left(
            refuse(
              Refusal.UnsafeRunPath,
              s"the $n must be absolute, with ASCII letters, digits and / . _ - = only"
            )
          )
        case None => Right(())
      }
    }

    private def checkJvm(): Step[Unit] = {
      val spec = seams.jvmSpecification()
      if (spec == "17") Right(())
      else
        Left(
          refuse(Refusal.UnsupportedJvm, "java.specification.version is " + spec + ", not 17")
        )
    }

    private def checkEncoding(): Step[Unit] = {
      val enc = seams.fileNameEncoding()
      if (enc == DecisionRunGate.RequiredEncoding) Right(())
      else
        Left(
          refuse(
            Refusal.FileNameEncoding,
            "sun.jnu.encoding is " + enc + ", not UTF-8; nothing was read"
          )
        )
    }

    private def readPolicy(): Step[Unit] =
      try {
        policySha256 = ResolutionAcceptance.policySha256(Files.readAllBytes(params.policyFile))
        Right(())
      } catch {
        case NonFatal(e) =>
          Left(
            refuse(
              Refusal.PolicyFileUnreadable,
              "the policy file cannot be read: " + e.getClass.getSimpleName
            )
          )
      }

    private def readConfig(): Step[Unit] = {
      val first =
        try Right(Files.readAllBytes(params.config))
        catch { case NonFatal(e) => Left(e) }
      first match {
        case Left(e) =>
          Left(
            refuse(
              Refusal.ConfigUnreadable,
              "the configuration cannot be read: " + e.getClass.getSimpleName
            )
          )
        case Right(bytes) =>
          val again =
            try Some(Files.readAllBytes(params.config))
            catch { case NonFatal(_) => None }
          if (!again.exists(a => java.util.Arrays.equals(a, bytes)))
            Left(refuse(Refusal.ConfigChanged, "the configuration changed while it was read"))
          else
            ResolutionRunConfig.readBytes(bytes) match {
              case Left(errors) =>
                Left(
                  refuse(
                    Refusal.ConfigUnreadable,
                    "the configuration is not a strict researcher-resolution-run-config-v1 " +
                      "document: " + errors
                        .take(3)
                        .map(e => e.path + ": " + e.message)
                        .mkString("; ")
                  )
                )
              case Right(c) =>
                config = c
                Right(())
            }
      }
    }

    private def slots: Vector[(String, Vector[RunConfigEntry])] =
      ResolutionRunConfig.SlotMembers.zip(
        Vector(
          config.decision,
          config.candidate,
          config.identifier,
          config.dblpExtract,
          config.sourceNormalize
        )
      )

    // Step 6a (D1): on CFG's decoded values only; no gate is called and nothing is read.
    private def checkSlotRunDirs(): Step[Unit] =
      slots.iterator
        .flatMap { case (slot, entries) =>
          entries.zipWithIndex.iterator.flatMap { case (e, i) =>
            slotRunDirProblem(e.runDir).map(p => s"$slot[$i].runDir $p")
          }
        }
        .nextOption() match {
        case Some(problem) => Left(refuse(Refusal.UnsafeRunPath, problem))
        case None          => Right(())
      }

    // ---- step 7: the gate pass and its pre-scan -------------------------------------------------

    private final class Prescan {
      var bytes = 0L
      var records = 0L
      def admitBytes(n: Long, what: String): Unit = {
        val next =
          try Math.addExact(bytes, n)
          catch { case _: ArithmeticException => Long.MaxValue }
        if (next > bounds.maxPrescanBytes)
          throw new PrescanLimit(
            s"$what: the pre-scan would hold $next bytes, above maxPrescanBytes ${bounds.maxPrescanBytes}"
          )
        bytes = next
      }
      def admitLines(n: Long, what: String): Unit = {
        records += n
        if (records > bounds.maxPrescanRecords)
          throw new PrescanLimit(
            s"$what: the pre-scan holds $records lines, above maxPrescanRecords ${bounds.maxPrescanRecords}"
          )
      }
    }

    private def entryRead(read: DecisionRunRead): DecisionEntryRead =
      read match {
        case p: DecisionRunRead.Present =>
          DecisionEntryRead.Present(
            p.completion,
            p.completionSha256,
            p.files.map {
              case a: DecisionListedRead.Absent  => ListedFileRead.Absent(a.listed.path)
              case f: DecisionListedRead.Present =>
                ListedFileRead.Present(f.listed.path, f.sha256, f.lines)
            }
          )
        case DecisionRunRead.Absent => DecisionEntryRead.Absent
        case _                      => DecisionEntryRead.NotStrict
      }

    private def classification(read: DecisionRunRead): (String, String) =
      read match {
        case _: DecisionRunRead.Present             => ("PRESENT", "ACCEPTED")
        case DecisionRunRead.Absent                 => ("ABSENT", "NOT_READ")
        case e: DecisionRunRead.EncodingUnsupported => (e.stop, "NOT_READ")
        case DecisionRunRead.NotStrict(row, _, _)   =>
          if (row.step == "(o)") ("PRESENT", "NOT_STRICT:" + row.wire)
          else ("NOT_STRICT:" + row.wire, "NOT_READ")
      }

    /** Reads one listed upstream file once, checks its length and SHA-256 against the listing, and
      * returns its lines split at LF.
      */
    private def readListed(
        output: PublishedOutput,
        file: PublishedFile,
        prescan: Prescan,
        what: String
    ): Vector[Array[Byte]] = {
      prescan.admitBytes(file.bytes, what + " " + file.path)
      val raw = PublicationIo.raw(fs)
      val stream = raw.open(new HadoopPath(output.root, file.path))
      val bytes =
        try stream.readNBytes(Math.min(file.bytes + 1L, Int.MaxValue - 8L).toInt)
        finally stream.close()
      if (bytes.length.toLong != file.bytes || DecisionRunGate.sha256Of(bytes) != file.sha256)
        throw new UpstreamChangedDuringPrescan(
          what + " " + file.path + " no longer has its listed length and SHA-256"
        )
      val lines = DecisionRunGate.splitLines(bytes)
      prescan.admitLines(lines.size.toLong, what + " " + file.path)
      lines
    }

    private def linesOf(
        output: PublishedOutput,
        named: NamedOutput,
        prescan: Prescan,
        what: String
    ): Vector[Array[Byte]] =
      output.completion.files
        .filter(_.path.startsWith(named.directory + "/"))
        .sortWith((a, b) => UnsignedUtf8.compare(a.path, b.path) < 0)
        .flatMap(f => readListed(output, f, prescan, what))

    private def decoded[T, A](lines: Vector[Array[Byte]], codec: WireCodec[T])(
        view: T => A
    ): DecodedLines[A] = {
      val ok = Vector.newBuilder[A]
      var bad = 0L
      lines.foreach { l =>
        ResolutionWire.decodeStrict(codec, l) match {
          case Right(v) => ok += view(v)
          case Left(_)  => bad += 1L
        }
      }
      DecodedLines(ok.result(), bad)
    }

    private def recorded(
        c: CandidateRunCompletion,
        role: CandidateRole
    ): Option[RecordedUpstream] =
      c.upstreams.filter(_.role == role) match {
        case Vector(u) =>
          Some(
            RecordedUpstream(
              u.runId,
              u.snapshot,
              Some(u.policyVersion),
              u.evidenceClass,
              u.runCompletionSha256
            )
          )
        case _ => None
      }

    private def runIdOf(entry: RunConfigEntry): Option[RunId] = RunId.parse(entry.runId).toOption

    private def hadoopDirOf(entry: RunConfigEntry): HadoopPath =
      new HadoopPath(Paths.get(entry.runDir).toUri)

    private def candidateRead(
        entry: RunConfigEntry,
        r: CandidateGateResult,
        prescan: Prescan
    ): CandidateRunRead = {
      val cc = r.published.completion
      val cap = r.published.jobs(CandidateJobNames.Cap)
      val lines = linesOf(cap, CandidateJoinOutputs.Candidates, prescan, "CANDIDATE")
      val candidates = lines.map { l =>
        ResolutionWire
          .decodeStrict(MatchCandidate, l)
          .fold(
            e =>
              throw new IllegalStateException(
                "a published candidate does not decode: " + e.headOption.fold("")(_.message)
              ),
            PublishedCandidate.of
          )
      }
      def co(job: String, c: CounterName) =
        recordedCounter(r.outcomeText, job, c.group, c.name)
      def without(reason: String) =
        co(
          CandidateJobNames.Cap,
          CandidateCounters.withoutCandidate(reason, SourceSubjectKind.Mention)
        )
      CandidateRunRead(
        cc.runId,
        cc.snapshot,
        cc.blockingPolicyVersion,
        cc.featureSetVersion,
        r.evidenceClass,
        r.published.completionSha256,
        recorded(cc, CandidateRole.Identifier),
        recorded(cc, CandidateRole.DblpExtract),
        recorded(cc, CandidateRole.SourceNormalize),
        candidates,
        co(CandidateJobNames.Subjects, CandidateCounters.SidesMention),
        without("NO_CROSS_SOURCE_PARTNER"),
        without("OVER_CAP"),
        without("ALL_PARTNERS_WITHHELD"),
        co(CandidateJobNames.Cap, CandidateCounters.PartnersWithWithheld)
      )
    }

    private def identifierRead(r: IdentifierGateResult, prescan: Prescan): IdentifierRunRead = {
      val p = r.evidence.published
      val obs = linesOf(p.index, IdentifierOutputs.Observations, prescan, "IDENTIFIER")
      val grp = linesOf(p.join, IdentifierOutputs.Groups, prescan, "IDENTIFIER")
      def io(ns: scholarchain.domain.IdentifierNamespace) = {
        val c = IdentifierCounters.notNormalized(ns)
        recordedCounter(r.outcomeText, IdentifierJobNames.Index, c.group, c.name)
      }
      IdentifierRunRead(
        p.completion.runId,
        p.completion.snapshot,
        r.evidence.evidenceClass,
        p.completionSha256,
        p.completion.rejectedRecords,
        decoded(obs, ExactIdentifierObservation)(ObservationRead.of),
        decoded(grp, ExactIdentifierGroup)(GroupRead.of),
        io(scholarchain.domain.IdentifierNamespace.Orcid),
        io(scholarchain.domain.IdentifierNamespace.OpenAlexAuthor)
      )
    }

    private def sourceRead(
        entry: RunConfigEntry,
        e: UpstreamEvidence,
        mentions: NamedOutput,
        works: NamedOutput,
        prescan: Prescan,
        what: String
    ): SourceRunRead = {
      val m = linesOf(e.output, mentions, prescan, what)
      val w = linesOf(e.output, works, prescan, what)
      SourceRunRead(
        entry.runId,
        entry.snapshot,
        e.evidenceClass,
        e.runCompletionSha256,
        decoded(m, AuthorMention)(identity),
        decoded(w, WorkRecord)(identity)
      )
    }

    /** Step 7. Each gate result is used only for its own slot entry: every gate is called with the
      * entry's run directory, RunId and snapshot, and a result naming another run is not used. No
      * gate is called after an unbound run (B-2): the candidate gate only when the decision run is
      * bound, and the identifier, J01 and J02 gates only when the candidate run is bound.
      */
    private def gatePassStep(): Step[Unit] = {
      val prescan = new Prescan
      val acc = acceptance.acceptedSha256s
      val encoding = seams.fileNameEncoding()
      val decisionReads = config.decision.map(e =>
        seams.gates.decision(Paths.get(e.runDir), seams.decisionByteBound, encoding)
      )
      decisionReads.collectFirst { case e: DecisionRunRead.EncodingUnsupported => e } match {
        case Some(e) =>
          Left(refuse(Refusal.FileNameEncoding, "the decision-run gate stopped: " + e.encoding))
        case None =>
          decisionReads.foreach {
            case p: DecisionRunRead.Present =>
              p.files.foreach {
                case f: DecisionListedRead.Present =>
                  prescan.admitBytes(f.length, "DECISION " + f.listed.path)
                  prescan.admitLines(f.lines.size.toLong, "DECISION " + f.listed.path)
                case _ => ()
              }
            case _ => ()
          }
          val entries = decisionReads.map(entryRead)
          val base = ResolutionGatePass(config, policySha256, acc, entries, None, None, None, None)
          var candidateResult: Option[CandidateGateResult] = None
          var identifierResult: Option[IdentifierGateResult] = None
          var dblpResult: Option[UpstreamEvidence] = None
          var sourceResult: Option[UpstreamEvidence] = None
          var pass = base
          if (ResolutionRules.boundDecision(base).isDefined && config.candidate.size == 1) {
            val e = config.candidate.head
            runIdOf(e).foreach { id =>
              seams.gates.candidate(fs, hadoopDirOf(e), id, e.snapshot) match {
                case Right(r)
                    if r.published.completion.runId == e.runId &&
                      r.published.completion.snapshot == e.snapshot =>
                  candidateResult = Some(r)
                  pass = pass.copy(candidate = Some(candidateRead(e, r, prescan)))
                case _ => ()
              }
            }
          }
          if (ResolutionRules.binding(pass).candidate) {
            if (config.identifier.size == 1) {
              val e = config.identifier.head
              runIdOf(e).foreach { id =>
                seams.gates.identifier(fs, hadoopDirOf(e), id, e.snapshot) match {
                  case Right(r)
                      if r.evidence.published.completion.runId == e.runId &&
                        r.evidence.published.completion.snapshot == e.snapshot =>
                    identifierResult = Some(r)
                    pass = pass.copy(identifier = Some(identifierRead(r, prescan)))
                  case _ => ()
                }
              }
            }
            if (config.dblpExtract.size == 1) {
              val e = config.dblpExtract.head
              runIdOf(e).foreach { id =>
                seams.gates.dblpExtract(fs, hadoopDirOf(e), id, e.snapshot) match {
                  case Right(r) =>
                    dblpResult = Some(r)
                    pass = pass.copy(dblpExtract =
                      Some(
                        sourceRead(
                          e,
                          r,
                          ExtractOutputs.Mentions,
                          ExtractOutputs.Works,
                          prescan,
                          "DBLP_EXTRACT"
                        )
                      )
                    )
                  case _ => ()
                }
              }
            }
            if (config.sourceNormalize.size == 1) {
              val e = config.sourceNormalize.head
              runIdOf(e).foreach { id =>
                seams.gates.sourceNormalize(fs, hadoopDirOf(e), id, e.snapshot) match {
                  case Right(r) =>
                    sourceResult = Some(r)
                    pass = pass.copy(sourceNormalize =
                      Some(
                        sourceRead(
                          e,
                          r,
                          SourceOutputs.Mentions,
                          SourceOutputs.Works,
                          prescan,
                          "SOURCE_NORMALIZE"
                        )
                      )
                    )
                  case _ => ()
                }
              }
            }
          }
          val classified = entries.collect { case p: DecisionEntryRead.Present =>
            ResolutionRules.classifyLines(ResolutionRules.decisionLines(p))
          }
          val listed = decisionReads.collect { case p: DecisionRunRead.Present => p.files }.flatten
          val notStrictFiles = decisionReads.count {
            case DecisionRunRead.NotStrict(row, _, _) =>
              Set("(ii)", "(iii)", "(iv)", "(v)").contains(row.step)
            case _ => false
          }
          def n[A](o: Option[DecodedLines[A]]): Long =
            o.fold(0L)(d => d.decoded.size.toLong + d.undecodable)
          val counts = ResolutionPreRunCounts(
            config.decision.size.toLong,
            decisionReads.map(classification),
            listed.count(_.isInstanceOf[DecisionListedRead.Present]).toLong,
            listed.count(_.isInstanceOf[DecisionListedRead.Absent]).toLong,
            notStrictFiles.toLong,
            entries.map(e => ResolutionRules.decisionLines(e).size.toLong).sum,
            classified.map(_.records.size.toLong).sum,
            classified.map(_.nonRecords).sum,
            n(pass.dblpExtract.map(_.mentions)),
            n(pass.dblpExtract.map(_.works)),
            n(pass.sourceNormalize.map(_.mentions)),
            n(pass.sourceNormalize.map(_.works)),
            n(pass.identifier.map(_.observations)),
            n(pass.identifier.map(_.groups)),
            pass.candidate.fold(0L)(_.candidates.size.toLong)
          )
          gatePass = GatePass(
            pass,
            decisionReads,
            candidateResult,
            identifierResult,
            dblpResult,
            sourceResult,
            counts
          )
          Right(())
      }
    }

    // Step 8: the rules decided before computation (core); step 8a: the F-17 seam guard.
    private def rulesStep(): Step[Unit] = {
      val r = seams.rules(gatePass.pass)
      preResult = Some(r)
      if (r.refused)
        Left(
          refuse(Refusal.PolicyRefused, "the rules decided before computation hold")
            .copy(
              policyRefusals = r.listing,
              refusalCounts = r.findings.map(f => f.rule -> f.count)
            )
        )
      else {
        // An empty listing is S4 (S1 to S3 always list X-1 or X-2), so the bound runs exist.
        val runs = ResolutionRules
          .boundRuns(gatePass.pass)
          .getOrElse(throw new IllegalStateException("an empty listing without bound runs"))
        val synthetic = ResolutionRules.ownClasses(runs).contains(ResolutionRules.Synthetic)
        val derived = if (synthetic) ResolutionRules.Synthetic else "REAL_SAMPLE_DERIVED"
        evidenceClass = Some(derived)
        if ((acceptance ne ResolutionAcceptance.Production) && derived != ResolutionRules.Synthetic)
          Left(
            refuse(
              Refusal.SyntheticRealInput,
              "a run under a test-only accepted set must derive the evidence class SYNTHETIC; " +
                "this run derives " + derived
            )
          )
        // SD-13 (match-scoring-v1 section 9.1 item 2; human order 609 section 2): under the
        // Production set, SYNTHETIC-derived input is refused at the same step, before the run
        // directory exists. It runs after step 8, so it changes no listing and no RR rule.
        else if ((acceptance eq ResolutionAcceptance.Production) && synthetic)
          Left(
            refuse(
              Refusal.ProductionSyntheticInput,
              "a run under the Production accepted set refuses SYNTHETIC-derived input " +
                "(SD-13); this run derives " + derived
            )
          )
        else Right(())
      }
    }

    private def decisionEntry: RunConfigEntry = config.decision.head

    private def directoryStep(): Step[Unit] = {
      snapshot = decisionEntry.snapshot
      if (!DblpPipeline.isSafeLabel(snapshot))
        Left(
          refuse(Refusal.UnsafeRunPath, "the decision entry's snapshot is not a safe path label")
        )
      else {
        runDir = params.runRoot.resolve("snapshot=" + snapshot).resolve("run=" + params.runId.value)
        hadoopRunDir = new HadoopPath(runDir.toUri)
        if (Files.exists(runDir, LinkOption.NOFOLLOW_LINKS))
          Left(refuse(Refusal.Occupied, "the run directory already exists"))
        else
          try {
            Files.createDirectories(runDir.getParent)
            Files.createDirectory(runDir)
            Right(())
          } catch {
            case _: FileAlreadyExistsException =>
              Left(refuse(Refusal.Occupied, "the run directory already exists"))
            case NonFatal(e) =>
              Left(
                fail(
                  Failure.RunDirectoryCreateFailed,
                  "the run directory could not be created: " + e.getClass.getSimpleName
                )
              )
          }
      }
    }

    private def beforeDirectory(): Step[Unit] =
      try
        for {
          _ <- checkParameters()
          _ <- checkPaths()
          _ <- checkJvm()
          _ <- checkEncoding()
          _ <- readPolicy()
          _ <- readConfig()
          _ <- checkSlotRunDirs()
          _ = fs = FileSystem.get(
            new java.net.URI("file:///"),
            LocalJobConfig.forRun(params.runRoot)
          )
          _ <-
            try gatePassStep()
            catch {
              case limit: PrescanLimit =>
                Left(refuse(Refusal.PrescanLimit, limit.getMessage))
            }
          _ <- rulesStep()
          _ <- directoryStep()
        } yield ()
      catch {
        case NonFatal(e) =>
          Left(
            refuse(
              Refusal.PreconditionFailed,
              "the run stopped before its directory existed on " + e.getClass.getName +
                Option(e.getMessage).fold("")(m => ": " + m)
            )
          )
      }

    // ---- after the run directory exists -------------------------------------------------------

    private def writeManifest(): Unit = {
      val text = WireJson.render(
        Enc.obj(
          "schemaVersion" -> Enc.str(ManifestSchemaVersion),
          "runId" -> Enc.str(params.runId.value),
          "snapshot" -> Enc.str(snapshot),
          "evidenceClass" -> Enc.optional(evidenceClass)(Enc.str),
          "policyFile" -> Enc.str(params.policyFile.toString),
          "policySha256" -> Enc.str(policySha256),
          "configuration" -> Enc.obj(
            "path" -> Enc.str(params.config.toString),
            "sha256" -> Enc.str(
              DecisionRunGate.sha256Of(
                ResolutionRunConfig.write(config).getBytes(StandardCharsets.UTF_8)
              )
            )
          ),
          "slots" -> Enc.obj(slots.map { case (slot, entries) =>
            slot -> Enc.array(entries)(e =>
              Enc.obj(
                "runDir" -> Enc.str(e.runDir),
                "runId" -> Enc.str(e.runId),
                "snapshot" -> Enc.str(e.snapshot)
              )
            )
          }*),
          "preRunCounts" -> gatePass.counts.toWire,
          "parameters" -> Enc.obj(
            (ResolutionRunBounds.named(bounds).map { case (k, v) => k -> Enc.long(v) } ++ Vector(
              "splitBytes" -> Enc.long(params.splitBytes),
              "reducers" -> Enc.int(params.reducers),
              "decisionGateByteBound" -> Enc.long(seams.decisionByteBound)
            ))*
          ),
          "jobs" -> Enc.array(JobNames)(Enc.str),
          "baseCommit" -> Enc.str(params.baseCommit),
          "treeStatement" -> Enc.str(params.treeStatement),
          "startedAt" -> Enc.str(started.toString)
        )
      ) + "\n"
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, RunManifestFile),
        text
      )
      manifestWritten = true
    }

    private def boundPresent: DecisionRunRead.Present =
      gatePass.decision.head match {
        case p: DecisionRunRead.Present => p
        case other => throw new IllegalStateException("the bound decision entry reads " + other)
      }

    private def copyStop(token: String, detail: String): Stop = fail(token, detail)

    /** The copy pass (JOBS.md, "The copy pass and the staged copy"). Returns the read-back bytes of
      * each copy, in the `UnsignedUtf8` order of the listed paths.
      */
    private def copyPass(): Step[Vector[Array[Byte]]] = {
      val gate = boundPresent
      val listed =
        gate.completion.files.sortWith((a, b) => UnsignedUtf8.compare(a.path, b.path) < 0)
      val numbers = listed.map(_.path).zipWithIndex.toMap
      val shaOf = listed.map(f => f.path -> f.sha256).toMap
      val inputDir = runDir.resolve(DecisionInputDir)
      var token: Option[Stop] = None
      val copies = Vector.newBuilder[Array[Byte]]
      val visitor = new DecisionVisitor {
        override def completion(bytes: Array[Byte]): Boolean =
          if (java.util.Arrays.equals(bytes, gate.completionContent)) true
          else {
            token = Some(
              copyStop(
                Failure.CopyPassCompletionChanged,
                "the decision-run completion's bytes differ from the gate pass's"
              )
            )
            false
          }
        override def file(
            l: scholarchain.domain.DcListedFile,
            result: Either[DecisionRunRead.NotStrict, DecisionListedRead]
        ): Boolean =
          result match {
            case Left(ns) =>
              token = Some(
                copyStop(
                  Failure.CopyPassFileNotPresent,
                  l.path + " is not strict, row " + ns.row.wire + ": " + ns.detail
                )
              )
              false
            case Right(a: DecisionListedRead.Absent) =>
              token = Some(
                copyStop(
                  Failure.CopyPassFileNotPresent,
                  l.path + " is absent, row " + a.row.wire + " at " + a.at
                )
              )
              false
            case Right(p: DecisionListedRead.Present) =>
              val target = inputDir.resolve("part-%05d".format(numbers(l.path)))
              val written =
                try {
                  if (!Files.isDirectory(inputDir, LinkOption.NOFOLLOW_LINKS))
                    Files.createDirectory(inputDir)
                  Files.write(
                    target,
                    p.content,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
                  )
                  None
                } catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }
              written match {
                case Some(why) =>
                  token = Some(
                    copyStop(
                      Failure.CopyNotWritten,
                      "the copy of " + l.path + " could not be written: " + why
                    )
                  )
                  false
                case None =>
                  val back =
                    try Some(Files.readAllBytes(target))
                    catch { case NonFatal(_) => None }
                  if (!back.exists(b => DecisionRunGate.sha256Of(b) == shaOf(l.path))) {
                    token = Some(
                      copyStop(
                        Failure.CopyShaMismatch,
                        "the copy of " + l.path + " read back from disk does not have the " +
                          "gate pass's listed SHA-256"
                      )
                    )
                    false
                  } else {
                    copies += back.get
                    true
                  }
              }
          }
      }
      val read = DecisionRunGate.openDecisionRunVisiting(
        Paths.get(decisionEntry.runDir),
        seams.decisionByteBound,
        seams.fileNameEncoding(),
        visitor
      )
      token match {
        case Some(s) => Left(s)
        case None    =>
          read match {
            case Some(_: DecisionRunRead.Present) => Right(copies.result())
            case Some(DecisionRunRead.Absent)     =>
              Left(
                copyStop(
                  Failure.CopyPassCompletionNotPresent,
                  "the decision-run completion is absent"
                )
              )
            case Some(DecisionRunRead.NotStrict(row, at, detail)) =>
              val token =
                if (row == DecisionGateRow.RunDirectory) Failure.CopyPassRunDirectory
                else if (row.step == "(o)") Failure.CopyPassOutcomeNotAccepted
                else if (row.step == "(c)" || row.step == "codec")
                  Failure.CopyPassCompletionNotPresent
                else Failure.CopyPassFileNotPresent
              Left(copyStop(token, "row " + row.wire + " at " + at + ": " + detail))
            case Some(e: DecisionRunRead.EncodingUnsupported) =>
              Left(fail(Failure.RunProtocolFailed, "the copy pass read nothing: " + e.encoding))
            case None =>
              Left(fail(Failure.RunProtocolFailed, "the copy pass stopped with no reason"))
          }
      }
    }

    private def context: ResolutionRunContext =
      ResolutionRunContext(params.runId, policySha256, config, Some(seams.decisionByteBound))

    /** The computation (core), only when the listing is empty (driver obligation (b)): its decision
      * records are those of the read-back copies, which have the gate pass's listed SHA-256 values.
      */
    private def computeStep(copies: Vector[Array[Byte]]): Step[ResolutionModel] = {
      val runs = ResolutionRules
        .boundRuns(gatePass.pass)
        .getOrElse(throw new IllegalStateException("no bound runs after an empty listing"))
      val lines = copies.flatMap(DecisionRunGate.splitLines)
      val fromCopy = runs.copy(decisionLines = ResolutionRules.classifyLines(lines))
      if (
        fromCopy.decisionLines.nonRecords != runs.decisionLines.nonRecords ||
        fromCopy.records.map(r => MatchDecisionV2.write(r)) !=
          runs.records.map(r => MatchDecisionV2.write(r))
      )
        Left(
          fail(
            Failure.RunProtocolFailed,
            "the staged copy's decision lines are not the gate pass's"
          )
        )
      else
        try Right(seams.computation(fromCopy, context))
        catch {
          case NonFatal(e) =>
            Left(
              fail(
                Failure.RunProtocolFailed,
                "the computation stopped (operational, no X-ID): " + e.getClass.getName +
                  Option(e.getMessage).fold("")(m => ": " + m)
              )
            )
        }
    }

    private def keyOf(i: Int, model: ResolutionModel): String =
      if (i < model.mentions.size) model.mentions(i).mentionId else "index-" + i

    /** The encoded output lines of every artifact, built by the core producers and encoded by the
      * core encoders (authorships through the D10 boundary); a record its producer or encoder
      * refuses is an encode refusal, never a dropped line.
      */
    private def planOf(model: ResolutionModel): Plan = {
      val o = ResolutionProducers.outputs(model)
      val lines = Vector.newBuilder[(String, Array[Byte])]
      val refusals = Vector.newBuilder[EncodeRefusal]
      def add[A](
          artifact: ResolutionArtifact,
          values: Vector[Either[Vector[ValidationError], A]],
          key: Int => String
      )(encode: A => Either[Vector[ValidationError], Array[Byte]]): Unit =
        values.zipWithIndex.foreach { case (v, i) =>
          v.flatMap(a =>
            try encode(a)
            catch { case NonFatal(e) => Left(Vector(ValidationError("$", e.getClass.getName))) }
          ) match {
            case Right(bytes) => lines += ResolutionRouting.directoryOf(artifact) -> bytes
            case Left(_)      => refusals += EncodeRefusal(artifact, key(i))
          }
        }
      def enc[A](codec: WireCodec[A])(a: A) = Right(ResolutionWire.encodeLine(codec, a))
      add(ResolutionArtifact.Authorships, o.authorships, keyOf(_, model))(
        ResolutionBoundary.encodeAuthorship
      )
      add(ResolutionArtifact.Membership, o.membership, keyOf(_, model))(enc(ResearcherMembership))
      add(ResolutionArtifact.DerivedDecisions, o.derivedDecisions, "derived-" + _)(
        enc(MatchDecisionV2)
      )
      add(ResolutionArtifact.Researchers, o.researchers, "researcher-" + _)(
        enc(CanonicalResearcher)
      )
      add(ResolutionArtifact.ReviewItems, o.reviewItems, "review-item-" + _)(enc(ReviewQueueItem))
      val counts =
        o.counts.flatMap(c =>
          try Right(ResolutionWire.encodeLine(ResearcherCount, c))
          catch { case NonFatal(e) => Left(Vector(ValidationError("$", e.getClass.getName))) }
        )
      if (counts.isLeft) refusals += EncodeRefusal(ResolutionArtifact.Counts, "COUNTS")
      Plan(lines.result(), counts.toOption, refusals.result())
    }

    private def refusalLine(r: EncodeRefusal): Array[Byte] =
      WireJson
        .render(
          Enc.obj(
            "schemaVersion" -> Enc.str(ResolutionRouting.EncodeRefusalSchema),
            "artifact" -> Enc.str(r.artifact.wire),
            "key" -> Enc.str(r.key),
            "reason" -> Enc.str("the core producer or encoder refused the record")
          )
        )
        .getBytes(StandardCharsets.UTF_8)

    private def planFile: HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, ResolutionInputDir), "part-00000")

    private def writePlan(plan: Plan): Step[InputDigest] = {
      val all =
        plan.lines ++ plan.refusals.map(r => ResolutionRouting.EncodeRefusalsDir -> refusalLine(r))
      all.find(_._2.length.toLong > bounds.maxOutputLineBytes) match {
        case Some((dir, bytes)) =>
          Left(
            exceeded(
              Bound.OutputLine,
              s"a $dir line of ${bytes.length} bytes passes maxOutputLineBytes ${bounds.maxOutputLineBytes}"
            )
          )
        case None =>
          val out = new java.io.ByteArrayOutputStream()
          all.foreach { case (dir, bytes) =>
            out.write(dir.getBytes(StandardCharsets.US_ASCII))
            out.write('\t')
            out.write(bytes)
            out.write('\n')
          }
          val content = out.toByteArray
          val raw = PublicationIo.raw(fs)
          val stream = raw.create(planFile, false)
          try stream.write(content)
          finally stream.close()
          Right(
            InputDigest(
              ResolutionInputDir + "/part-00000",
              content.length.toLong,
              DecisionRunGate.sha256Of(content)
            )
          )
      }
    }

    // ---- the job ------------------------------------------------------------------------------

    private def signalsDir: HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, Job), PublicationLayout.SignalsDirName)

    private def output: HadoopPath = PublicationLayout.outputOf(hadoopRunDir, Job)

    private def newJob(): org.apache.hadoop.mapreduce.Job = {
      val j = org.apache.hadoop.mapreduce.Job.getInstance(LocalJobConfig.forRun(runDir), Job)
      LocalJobConfig.applyCommon(j, params.reducers)
      j.setJarByClass(classOf[ResolutionRouteMapper])
      j.setInputFormatClass(classOf[TextInputFormat])
      FileInputFormat.addInputPath(j, planFile)
      j.setMapperClass(classOf[ResolutionRouteMapper])
      j.setReducerClass(classOf[ResolutionRouteReducer])
      LocalJobConfig.addNamedOutputs(j, ResolutionRouting.Outputs)
      FileOutputFormat.setOutputPath(j, output)
      val conf = j.getConfiguration
      conf.set(JobKeys.Snapshot, snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir.toString)
      conf.setLong("mapreduce.input.fileinputformat.split.maxsize", params.splitBytes)
      conf.setLong(ResolutionJobKeys.MaxOutputLineBytes, bounds.maxOutputLineBytes)
      j
    }

    private def timedOut(): RunOutcome =
      if (killStates.lastOption.contains(KillState.KillAcknowledged)) RunOutcome.TimedOut
      else RunOutcome.TimedOutKillUnconfirmed

    private def timeoutStop(detail: String): Stop =
      Stop(timedOut(), detail, reason = Some(Failure.Deadline))

    private def requestKill(control: JobControl): Unit = {
      noteKill(KillState.KillRequested)
      try control.kill()
      catch { case NonFatal(_) => () }
      val limit = System.nanoTime + bounds.killGrace.toNanos
      var complete = false
      while (!complete && System.nanoTime - limit < 0L) {
        complete =
          try control.isComplete
          catch { case NonFatal(_) => false }
        if (!complete) Thread.sleep(PollInterval.toMillis)
      }
      noteKill(if (complete) KillState.KillAcknowledged else KillState.KillUnconfirmed)
    }

    private def workDirStop(when: String): Stop =
      exceeded(
        Bound.WorkDir,
        s"$when: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}, at ${watchdog.peakBytes} bytes"
      )

    private def runJob(): Step[JobReport] = {
      val hadoopJob = newJob()
      seams.customize(hadoopJob)
      val deadline = System.nanoTime + bounds.deadline.toNanos
      try {
        val control = seams.control(hadoopJob)
        val guard = new SubmissionGuard
        val task = new FutureTask[Unit](() => {
          control.submit()
          if (!guard.submitted()) control.kill()
        })
        val thread = new Thread(task, "scholarchain-resolution-submit")
        thread.setDaemon(true)
        thread.start()
        val submitted: Step[Unit] =
          try {
            task.get(Math.max(0L, deadline - System.nanoTime), TimeUnit.NANOSECONDS)
            Right(())
          } catch {
            case _: TimeoutException =>
              if (guard.abandon()) {
                thread.interrupt()
                noteKill(KillState.KillUnconfirmed)
                Left(timeoutStop("the submission of " + Job + " passed the deadline"))
              } else {
                requestKill(control)
                Left(timeoutStop("the submission of " + Job + " returned at its deadline"))
              }
            case e: ExecutionException =>
              Left(
                fail(
                  Failure.JobFailed,
                  Job + " could not be submitted: " + e.getCause.getClass.getSimpleName
                )
              )
          }
        val finished = submitted.flatMap { _ =>
          var result: Option[Step[Unit]] = None
          while (result.isEmpty) {
            if (control.isComplete) result = Some(Right(()))
            else if (watchdog.breached) {
              requestKill(control)
              result = Some(Left(workDirStop(Job)))
            } else if (System.nanoTime - deadline >= 0L) {
              requestKill(control)
              result = Some(Left(timeoutStop(Job + " passed its deadline " + bounds.deadline)))
            } else Thread.sleep(PollInterval.toMillis)
          }
          result.get
        }
        val report = JobReport(Job, control.jobId, control.finalState, control.counters)
        if (guard.wasSubmitted) reports = reports :+ report
        finished.flatMap { _ =>
          if (!control.succeeded) {
            val signals = TaskSignal.read(hadoopJob.getConfiguration, signalsDir)
            Left(signals.headOption match {
              case Some(s) if ResolutionRouting.IntegrityReasons.contains(s.kind) =>
                fail(s.kind, "INTEGRITY " + s.kind + ": " + s.detail)
              case Some(s) if s.kind == ResolutionRouting.OutputLineTooLarge =>
                exceeded(Bound.OutputLine, s.detail)
              case Some(s) => fail(Failure.JobFailed, s.kind + ": " + s.detail)
              case None    => fail(Failure.JobFailed, Job + " ended in state " + report.finalState)
            })
          } else {
            watchdog.sample()
            if (watchdog.breached) Left(workDirStop("after " + Job)) else Right(report)
          }
        }
      } finally hadoopJob.close()
    }

    private def invariants(report: JobReport, plan: Plan, planLines: Long): Step[Unit] = {
      def c(n: CounterName) = report.counter(n)
      val routed = ResolutionRouting.Routed.map(_._1)
      val checks = Vector(
        ("INPUT = plan lines", planLines, c(DblpCounters.Input)),
        ("ACCEPTED = INPUT", c(DblpCounters.Input), c(DblpCounters.Accepted)),
        (
          "Σ ROUTED_* + ENCODE_REFUSALS = ACCEPTED",
          c(DblpCounters.Accepted),
          routed.map(d => c(ResolutionCounters.routed(d))).sum + c(
            ResolutionCounters.EncodeRefusals
          )
        ),
        (
          "ENCODE_REFUSALS = plan refusals",
          plan.refusals.size.toLong,
          c(ResolutionCounters.EncodeRefusals)
        ),
        ("SCHEMA_FAILURE = 0", 0L, c(DblpCounters.SchemaFailure))
      ) ++ routed.map(d =>
        (
          "ROUTED_" + d + " = plan lines",
          plan.lines.count(_._1 == d).toLong,
          c(ResolutionCounters.routed(d))
        )
      )
      checks.find(x => x._2 != x._3) match {
        case Some((name, expected, actual)) =>
          Left(fail(Failure.InvariantMismatch, s"$name: expected $expected, found $actual"))
        case None => Right(())
      }
    }

    private def writeCounts(plan: Plan): Unit =
      plan.counts.foreach { bytes =>
        val raw = PublicationIo.raw(fs)
        val target = new HadoopPath(
          new HadoopPath(output, ResolutionRouting.directoryOf(ResolutionArtifact.Counts)),
          "part-r-00000"
        )
        val stream = raw.create(target, false)
        try {
          stream.write(bytes)
          stream.write('\n')
        } finally stream.close()
      }

    // ---- U2 and U3 ----------------------------------------------------------------------------

    private def recheck(when: String, decisionToo: Boolean): Step[Unit] = {
      def changed(role: String, inner: Option[String], detail: String): Stop =
        fail(Failure.UpstreamChanged, s"$when: $role $detail", inner)
      def gateCode(r: PublicationRefused) = Some(r.reason.wire)
      val c = config
      val cand = {
        val e = c.candidate.head
        seams.gates.candidate(fs, hadoopDirOf(e), runIdOf(e).get, e.snapshot) match {
          case Left(r)  => Left(changed("CANDIDATE", gateCode(r), "is refused: " + r.detail))
          case Right(r) =>
            val was = gatePass.candidate.get
            if (
              r.published.completionSha256 != was.published.completionSha256 ||
              r.evidenceClass != was.evidenceClass
            ) Left(changed("CANDIDATE", None, "has another completion SHA-256 or evidence class"))
            else Right(())
        }
      }
      def ident = {
        val e = c.identifier.head
        seams.gates.identifier(fs, hadoopDirOf(e), runIdOf(e).get, e.snapshot) match {
          case Left(r)  => Left(changed("IDENTIFIER", gateCode(r), "is refused: " + r.detail))
          case Right(r) =>
            val was = gatePass.identifier.get
            if (
              r.evidence.published.completionSha256 != was.evidence.published.completionSha256 ||
              r.evidence.evidenceClass != was.evidence.evidenceClass
            ) Left(changed("IDENTIFIER", None, "has another completion SHA-256 or evidence class"))
            else Right(())
        }
      }
      def source(
          role: String,
          e: RunConfigEntry,
          was: UpstreamEvidence,
          open: (FileSystem, HadoopPath, RunId, String) => Either[
            PublicationRefused,
            UpstreamEvidence
          ]
      ) =
        open(fs, hadoopDirOf(e), runIdOf(e).get, e.snapshot) match {
          case Left(r)  => Left(changed(role, gateCode(r), "is refused: " + r.detail))
          case Right(r) =>
            if (
              r.runCompletionSha256 != was.runCompletionSha256 || r.evidenceClass != was.evidenceClass
            ) Left(changed(role, None, "has another completion SHA-256 or evidence class"))
            else Right(())
        }
      def decision: Step[Unit] = {
        val gate = boundPresent
        var same = true
        var accepted = false
        val visitor = new DecisionVisitor {
          override def completion(bytes: Array[Byte]): Boolean = {
            same = java.util.Arrays.equals(bytes, gate.completionContent)
            same
          }
          override def files(): Boolean = {
            accepted = true
            false
          }
        }
        val r = DecisionRunGate.openDecisionRunVisiting(
          Paths.get(decisionEntry.runDir),
          seams.decisionByteBound,
          seams.fileNameEncoding(),
          visitor
        )
        if (r.isEmpty && same && accepted) Right(())
        else
          Left(
            changed(
              "DECISION",
              Some(Failure.DecisionRunChanged),
              if (!same) "completion bytes differ from the gate pass's"
              else "completion or outcome no longer reads strictly: " + r.fold("")(_.toString)
            )
          )
      }
      for {
        _ <- cand
        _ <- ident
        _ <- source(
          "DBLP_EXTRACT",
          c.dblpExtract.head,
          gatePass.dblp.get,
          seams.gates.dblpExtract
        )
        _ <- source(
          "SOURCE_NORMALIZE",
          c.sourceNormalize.head,
          gatePass.source.get,
          seams.gates.sourceNormalize
        )
        _ <- if (decisionToo) decision else Right(())
      } yield ()
    }

    // ---- the completion value and the written outputs ------------------------------------------

    private def observed(run: SourceRunRead, labels: Set[String]): String =
      ResolutionRules.observedLabel(run, labels).orNull

    /** The five upstream entries this run records: each run's own values, as the gate pass read
      * them (completion SHA-256, evidence class and labels), its slot entry's RunId, snapshot and
      * runDir.
      */
    private def upstreams: Vector[RrcUpstream] = {
      val p = gatePass.pass
      val cand = p.candidate.get
      val ident = p.identifier.get
      val dblp = p.dblpExtract.get
      val oa = p.sourceNormalize.get
      val dc = boundPresent
      def entry(slot: Vector[RunConfigEntry]) = slot.head
      def rid(e: RunConfigEntry) = runIdOf(e).get
      Vector(
        RrcUpstream(
          ResolutionUpstreamRole.Candidate,
          rid(entry(config.candidate)),
          entry(config.candidate).snapshot,
          entry(config.candidate).runDir,
          cand.completionSha256,
          cand.evidenceClass,
          Vector(cand.blockingPolicyVersion, cand.featureSetVersion)
        ),
        RrcUpstream(
          ResolutionUpstreamRole.DblpExtract,
          rid(entry(config.dblpExtract)),
          entry(config.dblpExtract).snapshot,
          entry(config.dblpExtract).runDir,
          dblp.completionSha256,
          dblp.evidenceClass,
          Vector(observed(dblp, ResolutionRules.DblpLabels))
        ),
        RrcUpstream(
          ResolutionUpstreamRole.Decision,
          rid(decisionEntry),
          decisionEntry.snapshot,
          decisionEntry.runDir,
          dc.completionSha256,
          dc.completion.evidenceClass,
          Vector(dc.completion.decisionPolicyVersion)
        ),
        RrcUpstream(
          ResolutionUpstreamRole.Identifier,
          rid(entry(config.identifier)),
          entry(config.identifier).snapshot,
          entry(config.identifier).runDir,
          ident.completionSha256,
          ident.evidenceClass,
          Vector(cand.identifier.flatMap(_.policyVersion).orNull)
        ),
        RrcUpstream(
          ResolutionUpstreamRole.SourceNormalize,
          rid(entry(config.sourceNormalize)),
          entry(config.sourceNormalize).snapshot,
          entry(config.sourceNormalize).runDir,
          oa.completionSha256,
          oa.evidenceClass,
          Vector(observed(oa, ResolutionRules.OpenAlexLabels))
        )
      )
    }

    /** The written artifact files, as the job completion lists them, with each file's bytes. */
    private def writtenFiles(
        jc: JobCompletion
    ): Vector[(ResolutionArtifact, PublishedFile, Array[Byte])] = {
      val raw = PublicationIo.raw(fs)
      ResolutionArtifact.values.flatMap { a =>
        val dir = ResolutionRouting.directoryOf(a) + "/"
        jc.files
          .filter(_.path.startsWith(dir))
          .sortWith((x, y) => UnsignedUtf8.compare(x.path, y.path) < 0)
          .map { f =>
            val stream = raw.open(new HadoopPath(output, f.path))
            val bytes =
              try stream.readAllBytes()
              finally stream.close()
            (a, f, bytes)
          }
      }
    }

    private def decodeAll[A](
        files: Vector[(ResolutionArtifact, PublishedFile, Array[Byte])],
        artifact: ResolutionArtifact
    )(read: Array[Byte] => Either[Vector[ValidationError], A]): Vector[A] =
      files.filter(_._1 == artifact).flatMap { case (_, f, bytes) =>
        DecisionRunGate
          .splitLines(bytes)
          .map(l =>
            read(l).fold(
              _ =>
                throw new IntegrityStop(
                  ResolutionRouting.OutputNotDecoded,
                  f.path + " holds a line that does not decode"
                ),
              identity
            )
          )
      }

    private final class IntegrityStop(val reason: String, detail: String)
        extends RuntimeException(detail)

    private def lfCount(bytes: Array[Byte]): Long = bytes.count(_ == 0x0a).toLong

    private def afterJob(
        model: ResolutionModel,
        plan: Plan,
        jc: JobCompletion,
        jcBytes: Array[Byte]
    ): Step[(ResolutionRunCompletion, Array[Byte])] = {
      val files = writtenFiles(jc)
      val written =
        try
          Right(
            ResolutionWritten(
              decodeAll(files, ResolutionArtifact.Authorships)(
                ResolutionWire.decodeLine(AuthorshipRecord, _)
              ),
              decodeAll(files, ResolutionArtifact.Membership)(ResearcherMembership.readLine),
              decodeAll(files, ResolutionArtifact.DerivedDecisions)(MatchDecisionV2.readLine),
              decodeAll(files, ResolutionArtifact.Researchers)(
                ResolutionWire.decodeLine(CanonicalResearcher, _)
              ),
              decodeAll(files, ResolutionArtifact.ReviewItems)(ReviewQueueItem.readLine),
              decodeAll(files, ResolutionArtifact.Counts)(ResearcherCount.readLine),
              plan.refusals,
              None
            )
          )
        catch { case s: IntegrityStop => Left(fail(s.reason, "INTEGRITY " + s.getMessage)) }
      written.flatMap { w0 =>
        val ups = upstreams
        val artifacts = ResolutionArtifact.values.map { a =>
          val mine = files.filter(_._1 == a)
          RrcArtifact(
            a,
            a.schemaVersion,
            mine.map(x => lfCount(x._3)).sum,
            mine.map { case (_, f, _) =>
              RrcListedFile(
                Job + "/" + PublicationLayout.OutputDirName + "/" + f.path,
                f.bytes,
                f.sha256
              )
            }
          )
        }
        val value = CompletionValue(
          params.runId.value,
          snapshot,
          ResolutionOutputs.PolicyLabel,
          policySha256,
          evidenceClass.get,
          ResolutionOutputs.Producer,
          Some(seams.decisionByteBound),
          ups.map(u =>
            CompletionUpstream(
              u.role,
              u.runId.value,
              u.snapshot,
              u.completionSha256,
              u.evidenceClass,
              u.labels
            )
          ),
          artifacts.map(a => CompletionArtifact(a.artifact, a.schemaVersion, a.records))
        )
        val post = ResolutionInvariants.evaluate(model, w0.copy(completion = Some(value)))
        if (post.listing == Vector("X-15"))
          Left(
            fail(Failure.PolicyRefused, "X-15 holds")
              .copy(
                policyRefusals = Vector("X-15"),
                refusalCounts = post.findings.map(f => f.rule -> f.count),
                unrepresentable = post.findings.headOption.map(_.count)
              )
          )
        else if (post.refused)
          Left(
            fail(
              Failure.PolicyRefused,
              "X-10 holds: " + post.failedInvariants.mkString(", ")
            ).copy(
              policyRefusals = Vector("X-10"),
              refusalCounts = post.findings.map(f => f.rule -> f.count),
              failedInvariants = post.failedInvariants
            )
          )
        else {
          val listed =
            try Some(artifacts.flatMap(_.files).map(_.bytes).foldLeft(0L)(Math.addExact))
            catch { case _: ArithmeticException => None }
          if (!listed.exists(_ <= seams.readerBounds.listedBytes))
            Left(
              exceeded(
                Bound.ListedArtifacts,
                "the listed artifact bytes " + listed.fold("overflow")(_.toString) +
                  " pass " + seams.readerBounds.listedBytes
              )
            )
          else if (jcBytes.length.toLong > seams.readerBounds.jobCompletion)
            Left(
              exceeded(
                Bound.JobCompletion,
                s"$Job/output/job-completion.json holds ${jcBytes.length} bytes, above ${seams.readerBounds.jobCompletion}"
              )
            )
          else {
            val encoded: Either[String, (ResolutionRunCompletion, Array[Byte])] =
              ResolutionRunCompletion.create(
                params.runId,
                snapshot,
                ResolutionOutputs.PolicyLabel,
                policySha256,
                evidenceClass.get,
                ResolutionOutputs.Producer,
                Some(seams.decisionByteBound),
                Vector(DcJob(Job, DecisionRunGate.sha256Of(jcBytes))),
                ups,
                artifacts
              ) match {
                case Left(errors) =>
                  Left(errors.take(3).map(e => e.path + ": " + e.message).mkString("; "))
                case Right(rrc) =>
                  try Right((rrc, seams.encodeCompletion(rrc).getBytes(StandardCharsets.UTF_8)))
                  catch { case NonFatal(e) => Left(e.getClass.getName) }
              }
            encoded match {
              case Left(why) =>
                Left(
                  fail(
                    Failure.CompletionEncodeRefused,
                    "the completion encoder refused (operational, no X-ID; every invariant held): " + why
                  )
                )
              case Right((rrc, bytes)) =>
                if (bytes.length.toLong > seams.readerBounds.completion)
                  Left(
                    exceeded(
                      Bound.Completion,
                      s"the encoded completion holds ${bytes.length} bytes, above ${seams.readerBounds.completion}"
                    )
                  )
                else Right((rrc, bytes))
            }
          }
        }
      }
    }

    private def stagedPath: Path = runDir.resolve(StagedName)
    private def finalPath: Path = runDir.resolve(ResolutionRunCompletion.FileName)

    private def stage(bytes: Array[Byte]): Unit = {
      Files.write(stagedPath, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
      stagedSha256 = Some(DecisionRunGate.sha256Of(bytes))
      state = ResolutionCompletionState.StagedNotCommitted
    }

    private def commit(): Unit = {
      if (Files.exists(finalPath, LinkOption.NOFOLLOW_LINKS))
        throw new java.io.IOException("refusing to replace " + finalPath)
      Files.move(stagedPath, finalPath, StandardCopyOption.ATOMIC_MOVE)
      state = ResolutionCompletionState.Committed
    }

    private def inRunCheck(): Either[ResolutionRefused, ResolutionPublished] =
      ResolutionGate.openResolutionInRun(
        fs,
        runDir,
        params.runId,
        snapshot,
        stagedSha256.get,
        acceptance,
        seams.readerBounds,
        seams.walkReads,
        seams.fileNameEncoding()
      )

    private def pipeline(): Step[Unit] =
      for {
        _ <- Right(writeManifest())
        _ = seams.betweenPasses(runDir)
        copies <- copyPass()
        model <- computeStep(copies)
        plan = planOf(model)
        input <- writePlan(plan)
        report <- runJob()
        _ <- invariants(
          report,
          plan,
          (plan.lines.size + plan.refusals.size).toLong
        )
        _ = writeCounts(plan)
        jc = PublicationWriter.writeJobCompletion(
          fs,
          output,
          Job,
          params.runId,
          snapshot,
          Vector(input)
        )
        jcBytes = Files.readAllBytes(
          runDir
            .resolve(Job)
            .resolve(PublicationLayout.OutputDirName)
            .resolve(
              PublicationLayout.JobCompletionFile
            )
        )
        _ <- recheck("U2", decisionToo = false)
        done <- afterJob(model, plan, jc, jcBytes)
        _ <- recheck("U3", decisionToo = true)
        _ <- finalizeRun(done._2)
      } yield ()

    private def finalizeRun(bytes: Array[Byte]): Step[Unit] = {
      stage(bytes)
      watchdog.stop()
      val sampled = watchdog.sample()
      if (watchdog.breached) Left(workDirStop("before the commit"))
      else {
        val (text, length) = successOutcome(sampled)
        if (sampled + length > bounds.maxWorkDirBytes)
          Left(
            exceeded(
              Bound.WorkDir,
              s"the work directory holds $sampled bytes, and the outcome's $length bytes would pass maxWorkDirBytes ${bounds.maxWorkDirBytes}"
            )
          )
        else {
          commit()
          pendingOutcome = Some((text, sampled + length))
          seams.afterCommit(runDir)
          inRunCheck() match {
            case Left(r) =>
              Left(
                fail(
                  Failure.ResolutionCheckRefused,
                  "the in-run check refused the committed run: " + r.code.wire + ": " + r.detail,
                  Some(r.code.wire)
                )
              )
            case Right(_) =>
              watchdog.sample()
              if (watchdog.breached) Left(workDirStop("after the commit")) else Right(())
          }
        }
      }
    }

    // ---- outcomes -----------------------------------------------------------------------------

    private def kind(o: RunOutcome): ResolutionOutcomeKind =
      o match {
        case RunOutcome.Succeeded               => ResolutionOutcomeKind.Succeeded
        case RunOutcome.BoundExceeded           => ResolutionOutcomeKind.BoundExceeded
        case RunOutcome.TimedOut                => ResolutionOutcomeKind.TimedOut
        case RunOutcome.TimedOutKillUnconfirmed => ResolutionOutcomeKind.TimedOutKillUnconfirmed
        case _                                  => ResolutionOutcomeKind.Failed
      }

    private def killStatesWire: Vector[ResolutionKillState] =
      killStates.distinct.collect {
        case KillState.KillRequested    => ResolutionKillState.KillRequested
        case KillState.KillAcknowledged => ResolutionKillState.KillAcknowledged
        case KillState.KillUnconfirmed  => ResolutionKillState.KillUnconfirmed
      }

    private def jobsWire: Vector[ResolutionOutcomeJob] =
      reports.map(r =>
        ResolutionOutcomeJob(
          r.job,
          r.jobId,
          r.finalState,
          r.counters.filter(_._1.startsWith("ScholarChain"))
        )
      )

    private def outcomeOf(
        stop: Option[Stop],
        published: Boolean,
        peak: Long,
        ended: Instant
    ): Either[Vector[ValidationError], ResolutionRunOutcome] = {
      val o = stop.fold(RunOutcome.Succeeded)(_.outcome)
      ResolutionRunOutcome.create(
        params.runId,
        snapshot,
        evidenceClass.getOrElse(ResolutionRules.Synthetic),
        kind(o),
        kind(o).exitCode,
        outcomeDetail(stop.fold("")(_.detail)),
        stop.flatMap(_.reason),
        stop.flatMap(_.inner),
        stop.flatMap(_.bound),
        stop.fold(Vector.empty[String])(_.policyRefusals),
        stop.fold(Vector.empty[String])(_.failedInvariants),
        stop.flatMap(_.unrepresentable),
        killStatesWire,
        peak,
        bounds.maxWorkDirBytes,
        Math.max(0L, peak - bounds.maxWorkDirBytes),
        seams.decisionByteBound,
        policySha256,
        state,
        published,
        stagedSha256,
        manifestWritten,
        jobsWire,
        started.toString,
        ended.toString
      )
    }

    private def successOutcome(sampled: Long): (String, Long) = {
      val ended = Instant.now()
      var length = 0L
      var text = ""
      var stable = false
      var rounds = 0
      val saved = state
      state = ResolutionCompletionState.Committed
      try
        while (!stable && rounds < 16) {
          val peak = Math.max(watchdog.peakBytes, sampled + length)
          text = outcomeOf(None, published = true, peak, ended).fold(
            e => throw new IllegalStateException("the success outcome does not encode: " + e),
            ResolutionRunOutcome.write
          )
          val bytes = text.getBytes(StandardCharsets.UTF_8).length.toLong
          stable = bytes == length
          length = bytes
          rounds += 1
        }
      finally state = saved
      (text, length)
    }

    private def outcomePath: HadoopPath =
      new HadoopPath(hadoopRunDir, ResolutionRunOutcome.FileName)

    private def writeFailureOutcome(stop: Stop, published: Boolean): Option[String] =
      try
        outcomeOf(
          Some(stop),
          published,
          if (watchdog == null) 0L else watchdog.peakBytes,
          Instant.now()
        ) match {
          case Left(errors) =>
            Some("the outcome encoder refused: " + errors.take(2).map(_.message).mkString("; "))
          case Right(o) =>
            PublicationIo.writeAtomically(
              PublicationIo.raw(fs),
              outcomePath,
              ResolutionRunOutcome.write(o)
            )
            None
        }
      catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }

    private def result(
        stop: Option[Stop],
        published: Boolean,
        outcomeWritten: Boolean,
        directory: Boolean
    ): ResolutionRunResult =
      ResolutionRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        preResult.map(_.state.wire),
        stop.fold(Vector.empty[String])(_.policyRefusals),
        stop.fold(Vector.empty[(String, Long)])(_.refusalCounts),
        Option(gatePass).map(_.counts),
        stop.flatMap(_.reason),
        stop.flatMap(_.inner),
        stop.flatMap(_.bound),
        stop.fold(Vector.empty[String])(_.failedInvariants),
        stop.flatMap(_.unrepresentable),
        if (directory) Some(runDir) else None,
        evidenceClass,
        if (directory) Some(state.wire) else None,
        published,
        if (directory) stagedSha256 else None,
        outcomeWritten,
        killStates,
        reports
      )

    def execute(): ResolutionRunResult =
      beforeDirectory() match {
        case Left(stop) =>
          // The binding state is reported only when step 7 completed and step 8 ran.
          result(Some(stop), published = false, outcomeWritten = false, directory = false)
        case Right(()) => afterDirectory()
      }

    // No non-fatal exception leaves this method; every unsuccessful path goes through `settle`.
    private def afterDirectory(): ResolutionRunResult = {
      val decided: Option[Stop] =
        try {
          watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
          watchdog.start()
          try pipeline().left.toOption
          finally {
            quietly(watchdog.stop())
            quietly(watchdog.sample())
          }
        } catch {
          case NonFatal(e) =>
            Some(
              fail(
                Failure.RunProtocolFailed,
                "the run stopped on " + e.getClass.getName + Option(e.getMessage).fold("")(m =>
                  ": " + m
                )
              )
            )
        }
      if (watchdog == null)
        watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
      decided match {
        case Some(failure) => settle(failure)
        case None          => succeed()
      }
    }

    private def quietly(action: => Unit): Unit =
      try action
      catch { case NonFatal(_) => () }

    private def succeed(): ResolutionRunResult =
      pendingOutcome match {
        case None =>
          settle(fail(Failure.RunProtocolFailed, "a successful run has no rendered outcome"))
        case Some((text, accounted)) =>
          try {
            PublicationIo.writeAtomically(PublicationIo.raw(fs), outcomePath, text)
            watchdog.account(accounted)
            result(None, published = true, outcomeWritten = true, directory = true)
          } catch {
            case NonFatal(e) =>
              settle(
                fail(
                  Failure.RunProtocolFailed,
                  "run-outcome.json could not be written after the commit: " + e.getClass.getSimpleName
                )
              )
          }
      }

    private def settle(failure: Stop): ResolutionRunResult = {
      val (settled, published) =
        if (state == ResolutionCompletionState.Committed) withdraw(failure) else foreign(failure)
      val unwritten = writeFailureOutcome(settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + "; no outcome was written: " + cause)
      )
      result(Some(reported), published, unwritten.isEmpty, directory = true)
    }

    // F7: no commit of this run; a completion at the final name was written by something else.
    private def foreign(failure: Stop): (Stop, Boolean) = {
      val present =
        try Files.exists(finalPath, LinkOption.NOFOLLOW_LINKS)
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else
        stagedSha256 match {
          case None =>
            (
              failure.copy(detail =
                failure.detail + "; a resolution-run-completion.json that this run did not write " +
                  "is present, and the in-run check refuses it: nothing was staged, so there is no " +
                  "staged SHA-256 to meet"
              ),
              false
            )
          case Some(_) =>
            // A check that throws, at any step, gives no answer; it is recorded as published,
            // because publication is not excluded (RR section 7.6, "An in-run check that throws";
            // human order phase-5a/453 section 1, W-6; BC-I3-8). That is no validation: the detail
            // says that the check threw and validated nothing, never that it accepts (record 407
            // N-1). The outcome stays unsuccessful, so (g) and every public reader refuse the run.
            val answer: Either[Throwable, Boolean] =
              try Right(inRunCheck().isRight)
              catch { case NonFatal(e) => Left(e) }
            val accepts = answer.fold(_ => true, identity)
            val said = answer match {
              case Right(true)  => "accepts it"
              case Right(false) => "refuses it"
              case Left(e)      =>
                "threw " + e.getClass.getName + " and gave no answer, so it validated nothing; " +
                  "resolutionPublished is recorded true only because publication is not excluded"
            }
            (
              failure.copy(detail =
                failure.detail + "; a resolution-run-completion.json that this run did not commit " +
                  "is present, and the in-run check with the staged SHA-256 " + said
              ),
              accepts
            )
        }
    }

    // Withdraws this run's commit and verifies the withdrawal.
    private def withdraw(failure: Stop): (Stop, Boolean) = {
      val moved =
        try {
          Files.move(finalPath, runDir.resolve(RevokedName), StandardCopyOption.ATOMIC_MOVE)
          true
        } catch { case NonFatal(_) => false }
      val stillCommitted =
        try Files.exists(finalPath, LinkOption.NOFOLLOW_LINKS)
        catch { case NonFatal(_) => true }
      val refuses =
        try inRunCheck().isLeft
        catch { case NonFatal(_) => false }
      if (moved && !stillCommitted && refuses) {
        state = ResolutionCompletionState.Revoked
        (
          failure.copy(detail =
            failure.detail + "; publication was revoked: the completion was renamed to " +
              RevokedName + ", and the in-run check now refuses the run"
          ),
          false
        )
      } else {
        state = ResolutionCompletionState.RevocationFailed
        (
          failure.copy(detail =
            failure.detail + "; revocation failed: the completion is " +
              (if (stillCommitted) "still committed" else "not shown to be withdrawn")
          ),
          true
        )
      }
    }
  }
}
