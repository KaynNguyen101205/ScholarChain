package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  LinkOption,
  Path,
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

import scholarchain.config.{Component, ConfigLoader}
import scholarchain.domain.{
  DcCandidateEntry,
  DcJob,
  DcListedFile,
  DcRole,
  DcRoleEntry,
  DecisionRunCompletion,
  DecisionSubjectKind,
  Enc,
  IdHash,
  MatchCandidate,
  MatchDecisionV2,
  MatchOutcome,
  MatchPath,
  ResolutionWire,
  RunId,
  UnsignedUtf8,
  WireJson,
  WireValue
}
import scholarchain.matching.{DecisionInputs, MatchScoringConfig, MatchScoringV1}

// Phase 5A, work order 5A-HE-J10 (JOBS.md, "J10 MatchDecisionJob, the decision run"; policy
// `match-scoring-v1`, accepted, sections 9 and 9.1 SD-13). The J10 driver: the steps before the
// run directory exists (parameters, paths, the JVM and file-name encoding guards, the `matching.*`
// configuration check, U1 through the candidate gate, the evidence-class guards, the accepted
// scoring set, the decision inputs, the pre-scan, occupancy and the leaf), then the manifest, the
// job, the counter invariants, U2, the job completion, U3, the Dc encoding, the pre-staging bounds,
// staging, the final sample, the commit, the in-run check and `settle`. No identity comes from this
// file: every decision is the one `MatchScoringV1.decide` (modules/core) returns for one published
// candidate, encoded by the core `match-decision-v2` encoder; a Left, a decode failure or an encoder
// refusal is INTEGRITY DECISION_NOT_PRODUCED, never a skipped candidate. The public `run` uses
// `ScoringAcceptance.Production`, which since work order 5A-HE-MS-ACC (human order phase-5a/728)
// holds exactly the accepted `match-scoring-v1` bytes: a REAL_SAMPLE_DERIVED run under those bytes
// passes the SD-13 guard and the policy check; SYNTHETIC input and every other policy byte content
// (each DRAFT revision included) are refused before the run directory exists.

/** An accepted scoring-policy set of J10 (JOBS.md, J10 "Buildable when"). A trait of its own, not
  * RR's `PolicyAcceptance`, so that no RR set can be passed where a scoring set is required and the
  * reverse. Main source defines this trait and `ScoringAcceptance.Production` only.
  */
trait ScoringPolicyAcceptance {

  /** The accepted SHA-256 values, each `sha256:` and 64 lowercase hex characters. */
  def acceptedSha256s: Set[String]

  final def accepts(policySha256: String): Boolean = acceptedSha256s.contains(policySha256)
}

object ScoringAcceptance {

  /** J10's accepted scoring set: exactly the SHA-256 of the `match-scoring-v1` bytes accepted by
    * the human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-match-scoring-v1.md`
    * (human order phase-5a/728; work order 5A-HE-MS-ACC, phase-5a/730). Until that order it was
    * empty. Only a work order that cites the human acceptance record of exactly the bytes it adds
    * may change it, and no DRAFT revision's SHA-256 is ever added. Nothing here reads a flag, an
    * environment variable, a system property or a configuration member.
    */
  object Production extends ScoringPolicyAcceptance {
    val acceptedSha256s: Set[String] = Set(
      // The accepted bytes of match-scoring-v1 (acceptance record above).
      "sha256:447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594"
    )
  }

  /** The SHA-256 of a scoring policy file's exact bytes, `sha256:` and 64 lowercase hex. */
  def policySha256(policyBytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(IdHash.sha256(policyBytes))
}

/** The candidate run a decision run reads: its run directory, RunId and snapshot. */
final case class DecisionCandidateRun(runDir: Path, runId: RunId, snapshot: String)

/** The run bounds of J10 (JOBS.md, "J10 bounds (unevaluated)"). Each is explicit and recorded in
  * the manifest; none is policy, and all are unevaluated design values for bounded local testing.
  * GB (`DecisionRunGate.ByteBound`) is a constant of the gate, not a parameter.
  */
final case class DecisionRunBounds(
    maxInputBytes: Long,
    maxInputRecords: Long,
    maxRecordBytes: Long,
    maxDecisionLineBytes: Long,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object DecisionRunBounds {
  val design: DecisionRunBounds = DecisionRunBounds(
    maxInputBytes = 67108864L,
    maxInputRecords = 2000000L,
    maxRecordBytes = 8388608L,
    maxDecisionLineBytes = 65536L,
    maxWorkDirBytes = 268435456L,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )

  def named(b: DecisionRunBounds): Vector[(String, Long)] = Vector(
    "maxInputBytes" -> b.maxInputBytes,
    "maxInputRecords" -> b.maxInputRecords,
    "maxRecordBytes" -> b.maxRecordBytes,
    "maxDecisionLineBytes" -> b.maxDecisionLineBytes,
    "maxWorkDirBytes" -> b.maxWorkDirBytes,
    "deadlineMillis" -> b.deadline.toMillis,
    "killGraceMillis" -> b.killGrace.toMillis,
    "watchdogIntervalMillis" -> b.watchdogInterval.toMillis
  )
}

/** The parameters of a decision run (JOBS.md, J10 "Parameters"). `config` is the HOCON file whose
  * `matching.*` values J10 checks through the existing entity-resolution component (record 664,
  * orchestrator ruling); `environment` is the injected environment of that load (no real
  * environment is read). `logDir` is the runner's log directory, checked by the path step.
  */
final case class DecisionRunParams(
    candidate: DecisionCandidateRun,
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    scoringPolicyFile: Path,
    config: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: DecisionRunBounds,
    environment: Map[String, String] = Map.empty,
    logDir: Option[Path] = None
)

/** The typed result of a decision run. `decisionRunCompletion` is None for a run with no run
  * directory.
  */
final case class DecisionRunResult(
    outcome: RunOutcome,
    detail: String,
    refusalCode: Option[String],
    failureReason: Option[String],
    innerReason: Option[String],
    boundKind: Option[String],
    runDir: Option[Path],
    evidenceClass: Option[String],
    decisionRunCompletion: Option[String],
    decisionPublished: Boolean,
    decisionRunCompletionSha256: Option[String],
    outcomeWritten: Boolean,
    killStates: Vector[KillState],
    jobs: Vector[JobReport]
) {
  def exitCode: Int = outcome.exitCode

  /** The code the RESULT line prints: the refusal code, the failure reason, or none. */
  def code: String = refusalCode.orElse(failureReason).getOrElse("none")

  def resultLine: String = s"RESULT outcome=${outcome.wire} code=$code"

  /** A counter of the decision job, 0 when the job did not run. */
  def counter(name: CounterName): Long =
    jobs.find(_.job == DecisionJobNames.Decision).fold(0L)(_.counter(name))
}

/** The test seams of J10. Only `DecisionPipeline.runWith` takes them; the public `run` uses
  * `Production`, and no runner reaches another value. `candidateGate` is the U1, U2 and U3 call
  * (production: `CandidateGate.openCandidateOutcome`, unchanged).
  */
private[hadoop] final case class DecisionSeams(
    candidateGate: (
        FileSystem,
        HadoopPath,
        RunId,
        String
    ) => Either[PublicationRefused, CandidateGateResult] = (fs, dir, id, s) =>
      CandidateGate
        .openCandidateOutcome(fs, dir, id, s)
        .map { case (p, e, t) => CandidateGateResult(p, e, t) },
    afterJob: Path => Unit = _ => (),
    afterCommit: Path => Unit = _ => (),
    control: Job => JobControl = new HadoopJobControl(_),
    customize: Job => Unit = _ => (),
    encodeCompletion: DecisionRunCompletion => String = DecisionRunCompletion.write,
    byteBound: Long = DecisionRunGate.ByteBound,
    jvmSpecification: () => String = () => System.getProperty("java.specification.version"),
    fileNameEncoding: () => String = () => System.getProperty("sun.jnu.encoding")
)

private[hadoop] object DecisionSeams {
  val Production: DecisionSeams = DecisionSeams()
}

/** The keys of the decision job (values reach a task only through these). */
object DecisionJobKeys {
  private val Prefix = "scholarchain.decision."
  val MaxDecisionLineBytes: String = Prefix + "max.decision.line.bytes"
  val DblpSnapshot: String = Prefix + "dblp.snapshot"
  val OpenAlexSnapshot: String = Prefix + "openalex.snapshot"
  val BlockingPolicyVersion: String = Prefix + "blocking.policy.version"
  val FeatureSetVersion: String = Prefix + "feature.set.version"
  val DblpCompletionSha256: String = Prefix + "dblp.completion.sha256"
  val SourceCompletionSha256: String = Prefix + "source.completion.sha256"
}

/** The counters of `MatchDecisionJob` (JOBS.md, J10 "Counters"): the nine `ScholarChainIngest`
  * counters and the closed `ScholarChainDecision` catalog (12).
  */
object DecisionCounters {
  val Group = "ScholarChainDecision"

  private def decision(name: String) = CounterName(Group, name, "records")

  val InputCandidates: CounterName = decision("INPUT_CANDIDATES")

  def kind(k: DecisionSubjectKind): CounterName = decision("DECISIONS_" + k.wire)
  def outcome(o: MatchOutcome): CounterName = decision("OUTCOME_" + o.wire)
  def path(p: MatchPath): CounterName = decision("MATCH_PATH_" + p.wire)

  /** Band pairs the offline stub adjudicated (the only adjudicator `match-scoring-v1` authorizes).
    */
  val StubAdjudications: CounterName = decision("ADJUDICATIONS_OFFLINE_STUB")

  val Kinds: Vector[DecisionSubjectKind] =
    Vector(DecisionSubjectKind.MentionMention, DecisionSubjectKind.WorkWork)
  val Outcomes: Vector[MatchOutcome] =
    Vector(
      MatchOutcome.Accepted,
      MatchOutcome.Rejected,
      MatchOutcome.Unresolved,
      MatchOutcome.Conflict
    )
  val Paths: Vector[MatchPath] = Vector(
    MatchPath.ExactId,
    MatchPath.DeterministicBibliographic,
    MatchPath.Probabilistic,
    MatchPath.LlmAdjudicated
  )

  /** The closed catalog, in this order. */
  val Catalog: Vector[CounterName] =
    Vector(InputCandidates) ++ Kinds.map(kind) ++ Outcomes.map(outcome) ++ Paths.map(path) :+
      StubAdjudications

  val Ingest: Vector[CounterName] = ResolutionCounters.Ingest
}

/** The INTEGRITY reasons and the output of the decision job. */
object DecisionOutputs {
  val Decisions: NamedOutput = NamedOutput("decisions")

  /** The candidate line does not decode (record 664 finding 2, record 673 reading 2), the core
    * function returned a Left, or the core encoder refused: INTEGRITY, never a skipped candidate.
    */
  val DecisionNotProduced = "DECISION_NOT_PRODUCED"

  /** Two values for one candidate ID. */
  val DuplicateUpstreamRecord = "DUPLICATE_UPSTREAM_RECORD"

  /** The inner reason of a candidate line that does not decode as `match-candidate-v1`. */
  val UpstreamDecodeFailed = "UPSTREAM_DECODE_FAILED"

  val DecisionLineTooLarge = "MAX_DECISION_LINE_BYTES"

  val IntegrityReasons: Set[String] = Set(DecisionNotProduced, DuplicateUpstreamRecord)
}

/** One decided candidate: the encoded line and the record. */
final case class DecidedLine(line: Array[Byte], decision: MatchDecisionV2, stubAdjudicated: Boolean)

/** The pure step the reducer applies to one candidate line (exposed so that every outcome and path
  * is testable without a candidate run): strict decode as `match-candidate-v1`, then
  * `MatchScoringV1.decide` under the offline stub, then the core encoder. Left is (INTEGRITY
  * reason, inner reason, detail); the detail names codes and fields, never record text.
  */
object DecisionStep {

  def decideLine(
      line: Array[Byte],
      inputs: DecisionInputs,
      runId: RunId
  ): Either[(String, String, String), DecidedLine] =
    ResolutionWire.decodeLine(MatchCandidate, line) match {
      case Left(errors) =>
        Left(
          (
            DecisionOutputs.DecisionNotProduced,
            DecisionOutputs.UpstreamDecodeFailed,
            "the candidate line is not a strict match-candidate-v1 record: " +
              errors.take(2).map(e => e.path + ": " + e.message).mkString("; ")
          )
        )
      case Right(candidate) => decide(candidate, inputs, runId)
    }

  def decide(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      runId: RunId
  ): Either[(String, String, String), DecidedLine] =
    (try MatchScoringV1.decide(candidate, inputs, runId)
    catch {
      case NonFatal(e) =>
        Left(scholarchain.matching.MatchingRefusal.invalid(e.getClass.getName))
    }) match {
      case Left(refusal) =>
        Left(
          (
            DecisionOutputs.DecisionNotProduced,
            refusal.code,
            candidate.candidateId.value + ": " + refusal.detail
          )
        )
      case Right(result) =>
        (try Right(ResolutionWire.encodeLine(MatchDecisionV2, result.decision))
        catch { case NonFatal(e) => Left(e.getClass.getName) }) match {
          case Left(why) =>
            Left(
              (
                DecisionOutputs.DecisionNotProduced,
                "ENCODER_REFUSED",
                candidate.candidateId.value + ": " + why
              )
            )
          case Right(bytes) =>
            Right(DecidedLine(bytes, result.decision, result.adjudication.isDefined))
        }
    }
}

/** `DecisionCandidateMapper` (JOBS.md, J10 "Mapper"): `(candidateId, candidate line)`. A line that
  * does not decode as `match-candidate-v1` fails the task INTEGRITY DECISION_NOT_PRODUCED with the
  * inner reason UPSTREAM_DECODE_FAILED (record 664 finding 2): it is never dropped. No decision is
  * made here.
  */
class DecisionCandidateMapper extends Mapper[LongWritable, Text, Text, Text] {

  override def setup(context: Mapper[LongWritable, Text, Text, Text]#Context): Unit =
    (DecisionCounters.Ingest ++ DecisionCounters.Catalog).foreach(c =>
      context.getCounter(c.group, c.name).increment(0L)
    )

  override def map(
      key: LongWritable,
      value: Text,
      context: Mapper[LongWritable, Text, Text, Text]#Context
  ): Unit = {
    context.getCounter(DblpCounters.Input.group, DblpCounters.Input.name).increment(1L)
    val line = java.util.Arrays.copyOf(value.getBytes, value.getLength)
    ResolutionWire.decodeLine(MatchCandidate, line) match {
      case Left(_) =>
        throw TaskSignal.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          TaskSignal(
            DecisionOutputs.DecisionNotProduced,
            DecisionOutputs.UpstreamDecodeFailed + ": input offset " + key.get
          )
        )
      case Right(c) =>
        context.getCounter(DblpCounters.Accepted.group, DblpCounters.Accepted.name).increment(1L)
        context.write(new Text(c.candidateId.value), new Text(line))
    }
  }
}

/** `DecisionReducer` (JOBS.md, J10 "Reducer"): exactly one candidate per key (a second value is
  * INTEGRITY DUPLICATE_UPSTREAM_RECORD); `DecisionStep.decideLine` once; the one record it returns
  * written through the core encoder to `decisions/`. Job logic never invents, alters or chooses a
  * decision.
  */
class DecisionReducer extends Reducer[Text, Text, NullWritable, Text] {
  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxLine: Long = 0L
  private var inputs: DecisionInputs = null
  private var runId: RunId = null

  override def setup(context: Reducer[Text, Text, NullWritable, Text]#Context): Unit = {
    outputs = new MultipleOutputs(context)
    val conf = context.getConfiguration
    maxLine = conf.getLong(DecisionJobKeys.MaxDecisionLineBytes, 0L)
    runId = JobKeys.runId(conf)
    inputs = DecisionInputs
      .create(
        JobKeys.string(conf, DecisionJobKeys.DblpSnapshot),
        JobKeys.string(conf, DecisionJobKeys.OpenAlexSnapshot),
        JobKeys.string(conf, DecisionJobKeys.BlockingPolicyVersion),
        JobKeys.string(conf, DecisionJobKeys.FeatureSetVersion),
        JobKeys.string(conf, DecisionJobKeys.DblpCompletionSha256),
        JobKeys.string(conf, DecisionJobKeys.SourceCompletionSha256)
      )
      .fold(e => throw new IllegalStateException("decision inputs: " + e.mkString("; ")), identity)
    (DecisionCounters.Ingest ++ DecisionCounters.Catalog).foreach(c =>
      context.getCounter(c.group, c.name).increment(0L)
    )
  }

  override def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    def signal(kind: String, detail: String): RuntimeException =
      TaskSignal.raise(
        context.getConfiguration,
        context.getTaskAttemptID.toString,
        TaskSignal(kind, detail)
      )
    def count(c: CounterName): Unit = context.getCounter(c.group, c.name).increment(1L)
    val it = values.iterator()
    val first = it.next()
    // Hadoop reuses the value object, so the bytes are copied before the next call.
    val line = java.util.Arrays.copyOf(first.getBytes, first.getLength)
    if (it.hasNext)
      throw signal(
        DecisionOutputs.DuplicateUpstreamRecord,
        DecisionOutputs.DuplicateUpstreamRecord + ": " + key.toString
      )
    count(DecisionCounters.InputCandidates)
    DecisionStep.decideLine(line, inputs, runId) match {
      case Left((reason, inner, detail)) => throw signal(reason, inner + ": " + detail)
      case Right(d)                      =>
        if (d.line.length.toLong > maxLine)
          throw signal(
            DecisionOutputs.DecisionLineTooLarge,
            key.toString + ": " + d.line.length + " bytes"
          )
        d.decision.matchPath match {
          case None =>
            throw signal(DecisionOutputs.DecisionNotProduced, "NO_MATCH_PATH: " + key.toString)
          case Some(p) =>
            DecisionOutputs.Decisions.write(outputs, new Text(d.line))
            count(DblpCounters.EmittedPair)
            count(DecisionCounters.kind(d.decision.subjectKind))
            count(DecisionCounters.outcome(d.decision.outcome))
            count(DecisionCounters.path(p))
            if (d.stubAdjudicated) count(DecisionCounters.StubAdjudications)
        }
    }
  }

  override def cleanup(context: Reducer[Text, Text, NullWritable, Text]#Context): Unit =
    if (outputs != null) outputs.close()
}

/** The J10 driver (JOBS.md, J10). `run` is the public entry and uses `ScoringAcceptance.Production`
  * (the accepted `match-scoring-v1` bytes) and the production seams only; `runWith` is the
  * test-only acceptance seam (`private[hadoop]`, the F-17 pattern), which synthetic tests call with
  * the Test-classpath set.
  */
object DecisionPipeline {

  val Job: String = DecisionJobNames.Decision
  val JobNames: Vector[String] = DecisionJobNames.All

  val ManifestSchemaVersion: String = "decision-run-manifest-v1"
  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val CompletionName: String = DecisionRunCompletion.FileName
  val OutcomeName: String = DecisionRunOutcomeRule.FileName
  val StagedName: String = "_" + CompletionName + ".tmp"
  val RevokedName: String = "_" + CompletionName + ".revoked"
  val EmptyInputDir: String = "decision-input"

  val Synthetic: String = "SYNTHETIC"
  val RealSampleDerived: String = "REAL_SAMPLE_DERIVED"

  /** REFUSED codes (before the run directory exists). */
  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val UnsupportedJvm = "UNSUPPORTED_JVM"
    val FileNameEncoding: String = DecisionRunGate.EncodingStop
    val UpstreamRefused = "UPSTREAM_REFUSED"

    /** SD-13 (match-scoring-v1 section 9.1 item 1): SYNTHETIC input under the Production set. */
    val ProductionSyntheticInput = "PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT"

    /** The F-17 seam guard: non-SYNTHETIC input under a test-only set. */
    val SyntheticRealInput = "SYNTHETIC_ACCEPTANCE_REAL_INPUT"
    val ScoringPolicyNotAccepted = "SCORING_POLICY_NOT_ACCEPTED"
    val InputLimit = "INPUT_LIMIT_EXCEEDED"
    val RecordLimit = "RECORD_LIMIT_EXCEEDED"
    val LineTooLarge = "UPSTREAM_LINE_TOO_LARGE"
    val Occupied = "RUN_DIRECTORY_OCCUPIED"
    val PreconditionFailed = "PRECONDITION_FAILED"
  }

  /** `failureReason` tokens after the run directory exists. */
  object Failure {
    val DecisionNotProduced: String = DecisionOutputs.DecisionNotProduced
    val DuplicateUpstreamRecord: String = DecisionOutputs.DuplicateUpstreamRecord
    val JobFailed = "JOB_FAILED"
    val InvariantMismatch = "INVARIANT_MISMATCH"
    val UpstreamChanged = "UPSTREAM_CHANGED"
    val CompletionEncodeRefused = "COMPLETION_ENCODE_REFUSED"
    val DecisionCheckRefused = "DECISION_CHECK_REFUSED"
    val RunBound = "RUN_BOUND"
    val Deadline = "DEADLINE"
    val RunProtocolFailed = "RUN_PROTOCOL_FAILED"
    val RunDirectoryCreateFailed = "RUN_DIRECTORY_CREATE_FAILED"
  }

  /** `boundKind` tokens. */
  object Bound {
    val WorkDir = "MAX_WORK_DIR_BYTES"
    val DecisionLine: String = DecisionOutputs.DecisionLineTooLarge
    val DecisionFile = "MAX_DECISION_FILE_BYTES"
    val JobCompletion = "MAX_JOB_COMPLETION_BYTES"
    val Completion = "MAX_COMPLETION_BYTES"
  }

  /** Runs J10 under `ScoringAcceptance.Production`, the only accepted set a runner uses. */
  def run(params: DecisionRunParams): DecisionRunResult =
    new DecisionRun(params, ScoringAcceptance.Production, DecisionSeams.Production).execute()

  /** The test-only acceptance seam (the F-17 pattern): the same run under another accepted set and
    * test seams. Test-only; no runner reaches it.
    */
  private[hadoop] def runWith(
      params: DecisionRunParams,
      acceptance: ScoringPolicyAcceptance,
      seams: DecisionSeams = DecisionSeams.Production
  ): DecisionRunResult =
    new DecisionRun(params, acceptance, seams).execute()

  /** The evidence class J10 derives (JOBS.md, "Dc as J10 writes it"): SYNTHETIC when the candidate
    * run's accepted class is SYNTHETIC, otherwise REAL_SAMPLE_DERIVED.
    */
  def derivedClass(candidateClass: String): String =
    if (candidateClass == Synthetic) Synthetic else RealSampleDerived

  /** The two evidence-class guards, before the run directory exists. SD-13 (match-scoring-v1
    * section 9.1 item 1): under `ScoringAcceptance.Production`, a bound candidate run, or any
    * upstream it binds, that records SYNTHETIC is refused PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT.
    * The F-17 seam guard: under any other set, the derived class must be SYNTHETIC, or the run is
    * refused SYNTHETIC_ACCEPTANCE_REAL_INPUT. Production is recognized by identity, so no value of
    * a test-only set can claim it.
    */
  def evidenceGuard(
      acceptance: ScoringPolicyAcceptance,
      candidateClass: String,
      upstreamClasses: Vector[String]
  ): Option[(String, String)] =
    if (acceptance eq ScoringAcceptance.Production) {
      if ((candidateClass +: upstreamClasses).contains(Synthetic))
        Some(
          (
            Refusal.ProductionSyntheticInput,
            "a decision run under the Production accepted scoring set refuses SYNTHETIC input: " +
              "the candidate run records " + candidateClass + ", its upstreams record " +
              upstreamClasses.mkString(", ")
          )
        )
      else None
    } else if (derivedClass(candidateClass) != Synthetic)
      Some(
        (
          Refusal.SyntheticRealInput,
          "a run under a test-only accepted set must derive the evidence class SYNTHETIC; this " +
            "run derives " + derivedClass(candidateClass)
        )
      )
    else None

  private val PollInterval = 100.millis

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[String] = None,
      reason: Option[String] = None,
      inner: Option[String] = None,
      bound: Option[String] = None
  )

  private type Step[A] = Either[Stop, A]

  /** One published candidates file of the candidate run, as the pre-scan read it. */
  private final case class CandidateFile(
      path: HadoopPath,
      relative: String,
      bytes: Long,
      sha256: String
  )

  private final class PrescanStop(val stop: Stop) extends RuntimeException(stop.detail)

  private final class DecisionRun(
      params: DecisionRunParams,
      acceptance: ScoringPolicyAcceptance,
      seams: DecisionSeams
  ) {
    private val started = Instant.now()
    private var fs: FileSystem = null
    private var candidateResult: CandidateGateResult = null
    private var configSha256: String = null
    private var policySha256: String = null
    private var inputs: DecisionInputs = null
    private var evidenceClass: Option[String] = None
    private var candidateFiles: Vector[CandidateFile] = Vector.empty
    private var candidateLines: Long = 0L
    private var runDir: Path = null
    private var hadoopRunDir: HadoopPath = null
    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var manifestWritten = false
    private var state: String = DblpPipeline.NotStagedState
    private var stagedSha256: Option[String] = None
    private var pendingOutcome: Option[(String, Long)] = None

    private def bounds = params.bounds
    private def refuse(code: String, detail: String, inner: Option[String] = None): Stop =
      Stop(RunOutcome.Refused, detail, refusal = Some(code), inner = inner)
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

    private def hadoopDir(p: Path): HadoopPath = new HadoopPath(p.toAbsolutePath.normalize.toUri)

    // ---- before the run directory exists ------------------------------------------------------

    private def checkParameters(): Step[Unit] = {
      val p = params
      def positive(d: FiniteDuration) = d != null && d.toNanos > 0L
      if (p == null) Left(refuse(Refusal.InvalidParameter, "no parameters"))
      else if (p.runId == null) Left(refuse(Refusal.InvalidParameter, "the RunId is required"))
      else if (
        p.candidate == null || p.candidate.runDir == null || p.candidate.runId == null ||
        p.candidate.snapshot == null
      )
        Left(
          refuse(
            Refusal.InvalidParameter,
            "the candidate run directory, RunId and snapshot are required"
          )
        )
      else if (p.candidate.runId == p.runId)
        Left(refuse(Refusal.InvalidParameter, "the RunId must differ from the candidate run's"))
      else if (p.snapshot == null)
        Left(refuse(Refusal.InvalidParameter, "the snapshot is required"))
      else if (p.runRoot == null || p.scoringPolicyFile == null || p.config == null)
        Left(
          refuse(
            Refusal.InvalidParameter,
            "the run root, the scoring policy file and the configuration are required"
          )
        )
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
        p.bounds == null || p.bounds.maxInputBytes <= 0L || p.bounds.maxInputRecords <= 0L ||
        p.bounds.maxRecordBytes <= 0L || p.bounds.maxDecisionLineBytes <= 0L ||
        p.bounds.maxWorkDirBytes <= 0L || !positive(p.bounds.deadline) ||
        !positive(p.bounds.killGrace) || !positive(p.bounds.watchdogInterval)
      ) Left(refuse(Refusal.InvalidParameter, "every bound must be positive"))
      else if (p.environment == null || p.logDir == null)
        Left(refuse(Refusal.InvalidParameter, "the environment and logDir must not be null"))
      else Right(())
    }

    private def checkPaths(): Step[Unit] = {
      val named = Vector(
        "run root" -> params.runRoot,
        "scoring policy file" -> params.scoringPolicyFile,
        "configuration" -> params.config,
        "candidate run directory" -> params.candidate.runDir
      ) ++ params.logDir.map("log directory" -> _).toVector
      named.collectFirst { case (n, p) if !ResolutionPipeline.isSafeRunPath(p) => n } match {
        case Some(n) =>
          Left(
            refuse(
              Refusal.UnsafeRunPath,
              s"the $n must be absolute, with ASCII letters, digits and / . _ - = only"
            )
          )
        case None =>
          if (!DblpPipeline.isSafeLabel(params.snapshot))
            Left(refuse(Refusal.UnsafeRunPath, "the snapshot is not a safe path label"))
          else if (!DblpPipeline.isSafeLabel(params.candidate.snapshot))
            Left(refuse(Refusal.UnsafeRunPath, "the candidate snapshot is not a safe path label"))
          else Right(())
      }
    }

    private def checkJvm(): Step[Unit] = {
      val spec = seams.jvmSpecification()
      if (spec == "17") Right(())
      else
        Left(refuse(Refusal.UnsupportedJvm, "java.specification.version is " + spec + ", not 17"))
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

    private def fileSha(path: Path): Option[String] =
      try Some(DecisionRunGate.sha256Of(Files.readAllBytes(path)))
      catch { case NonFatal(_) => None }

    // The configuration check of match-scoring-v1 section 6 (record 664, orchestrator ruling): the
    // `matching.*` values are read through the existing entity-resolution component and may only
    // STATE the label's values. A problem names configuration paths and required values only.
    private def checkConfiguration(): Step[Unit] = {
      val path = params.config
      fileSha(path) match {
        case None =>
          Left(refuse(Refusal.InvalidParameter, "the configuration file cannot be read"))
        case Some(before) =>
          ConfigLoader.loadComponentFile(
            Component.EntityResolution,
            path,
            params.environment
          ) match {
            case Left(problems) =>
              Left(
                refuse(
                  Refusal.InvalidParameter,
                  "the entity-resolution configuration was refused: " +
                    problems.take(5).map(_.toString).mkString("; ")
                )
              )
            case Right(loaded) =>
              if (!fileSha(path).contains(before))
                Left(
                  refuse(Refusal.InvalidParameter, "the configuration changed while it was loaded")
                )
              else {
                val problems = MatchScoringConfig.statedConfigurationProblems(loaded.matching)
                if (problems.nonEmpty)
                  Left(
                    refuse(
                      Refusal.InvalidParameter,
                      "the configuration does not state the values of " +
                        MatchScoringV1.PolicyVersion + ": " +
                        problems.map(e => e.path + " " + e.message).mkString("; ")
                    )
                  )
                else {
                  configSha256 = before
                  Right(())
                }
              }
          }
      }
    }

    // U1: the candidate run, only through the candidate gate.
    private def openCandidate(): Step[Unit] = {
      val c = params.candidate
      seams.candidateGate(fs, hadoopDir(c.runDir), c.runId, c.snapshot) match {
        case Left(r) =>
          Left(
            refuse(
              Refusal.UpstreamRefused,
              "the candidate run is refused by its gate: " + r.detail,
              Some(r.reason.wire)
            )
          )
        case Right(r) =>
          candidateResult = r
          Right(())
      }
    }

    private def guardStep(): Step[Unit] = {
      val cc = candidateResult.published.completion
      evidenceGuard(
        acceptance,
        candidateResult.evidenceClass,
        cc.upstreams.map(_.evidenceClass)
      ) match {
        case Some((code, detail)) => Left(refuse(code, detail))
        case None                 =>
          evidenceClass = Some(derivedClass(candidateResult.evidenceClass))
          Right(())
      }
    }

    private def policyStep(): Step[Unit] = {
      val read =
        try Right(Files.readAllBytes(params.scoringPolicyFile))
        catch { case NonFatal(e) => Left(e) }
      read match {
        case Left(e) =>
          Left(
            refuse(
              Refusal.ScoringPolicyNotAccepted,
              "the scoring policy file cannot be read: " + e.getClass.getSimpleName
            )
          )
        case Right(bytes) =>
          val sha = ScoringAcceptance.policySha256(bytes)
          if (!acceptance.accepts(sha))
            Left(
              refuse(
                Refusal.ScoringPolicyNotAccepted,
                "the scoring policy file hashes to " + sha + ", which the accepted scoring set " +
                  "does not hold"
              )
            )
          else {
            policySha256 = sha
            Right(())
          }
      }
    }

    private def upstreamOf(role: CandidateRole): Option[CandidateUpstreamRecord] =
      candidateResult.published.completion.upstreams.find(_.role == role)

    private def inputsStep(): Step[Unit] = {
      val cc = candidateResult.published.completion
      (upstreamOf(CandidateRole.DblpExtract), upstreamOf(CandidateRole.SourceNormalize)) match {
        case (Some(d), Some(s)) =>
          DecisionInputs.create(
            d.snapshot,
            s.snapshot,
            cc.blockingPolicyVersion,
            cc.featureSetVersion,
            d.runCompletionSha256,
            s.runCompletionSha256
          ) match {
            case Left(errors) =>
              Left(
                refuse(
                  Refusal.PreconditionFailed,
                  "the decision inputs of the candidate run are not valid: " +
                    errors.take(3).map(e => e.path + ": " + e.message).mkString("; ")
                )
              )
            case Right(i) =>
              inputs = i
              Right(())
          }
        case _ =>
          Left(
            refuse(
              Refusal.PreconditionFailed,
              "the candidate completion has no DBLP_EXTRACT or SOURCE_NORMALIZE upstream"
            )
          )
      }
    }

    // The pre-scan of the published candidates: the input bounds, before the run directory.
    private def prescanStep(): Step[Unit] = {
      val raw = PublicationIo.raw(fs)
      val root = params.candidate.runDir.toAbsolutePath.normalize.toUri.getPath.stripSuffix("/")
      val paths =
        candidateResult.published.paths(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates)
      try {
        var total = 0L
        var lines = 0L
        val files = paths.map { p =>
          val length = raw.getFileStatus(p).getLen
          total += length
          if (total > bounds.maxInputBytes)
            throw new PrescanStop(
              refuse(
                Refusal.InputLimit,
                s"the published candidates hold more than maxInputBytes ${bounds.maxInputBytes} bytes"
              )
            )
          val stream = raw.open(p)
          val bytes =
            try stream.readNBytes(Math.min(length + 1L, Int.MaxValue - 8L).toInt)
            finally stream.close()
          var start = 0
          var i = 0
          while (i <= bytes.length) {
            if (i == bytes.length || bytes(i) == 0x0a) {
              if (i < bytes.length || start < bytes.length) {
                lines += 1L
                if ((i - start).toLong > bounds.maxRecordBytes)
                  throw new PrescanStop(
                    refuse(
                      Refusal.LineTooLarge,
                      s"a candidate line of ${i - start} bytes passes maxRecordBytes ${bounds.maxRecordBytes}"
                    )
                  )
                if (lines > bounds.maxInputRecords)
                  throw new PrescanStop(
                    refuse(
                      Refusal.RecordLimit,
                      s"the published candidates hold more than maxInputRecords ${bounds.maxInputRecords} lines"
                    )
                  )
              }
              start = i + 1
            }
            i += 1
          }
          val relative = p.toUri.getPath.stripPrefix(root + "/")
          CandidateFile(p, relative, bytes.length.toLong, DecisionRunGate.sha256Of(bytes))
        }
        candidateFiles = files
        candidateLines = lines
        Right(())
      } catch { case s: PrescanStop => Left(s.stop) }
    }

    private def directoryStep(): Step[Unit] = {
      runDir = params.runRoot
        .resolve("snapshot=" + params.snapshot)
        .resolve("run=" + params.runId.value)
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

    private def beforeDirectory(): Step[Unit] =
      try
        for {
          _ <- checkParameters()
          _ <- checkPaths()
          _ <- checkJvm()
          _ <- checkEncoding()
          _ <- checkConfiguration()
          _ = fs = FileSystem.get(
            new java.net.URI("file:///"),
            LocalJobConfig.forRun(params.runRoot)
          )
          _ <- openCandidate()
          _ <- guardStep()
          _ <- policyStep()
          _ <- inputsStep()
          _ <- prescanStep()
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
          "snapshot" -> Enc.str(params.snapshot),
          "evidenceClass" -> Enc.optional(evidenceClass)(Enc.str),
          "decisionPolicyVersion" -> Enc.str(MatchScoringV1.PolicyVersion),
          "thresholdSetVersion" -> Enc.str(MatchScoringV1.ThresholdSetVersion),
          "scoringPolicyFile" -> Enc.str(params.scoringPolicyFile.toString),
          "scoringPolicySha256" -> Enc.str(policySha256),
          "configuration" -> Enc.obj(
            "path" -> Enc.str(params.config.toString),
            "sha256" -> Enc.str(configSha256)
          ),
          "candidate" -> Enc.obj(
            "runDir" -> Enc.str(params.candidate.runDir.toAbsolutePath.normalize.toString),
            "runId" -> Enc.str(params.candidate.runId.value),
            "snapshot" -> Enc.str(params.candidate.snapshot),
            "completionSha256" -> Enc.str(candidateResult.published.completionSha256),
            "evidenceClass" -> Enc.str(candidateResult.evidenceClass),
            "files" -> Enc.array(candidateFiles)(f =>
              Enc.obj(
                "path" -> Enc.str(f.relative),
                "bytes" -> Enc.long(f.bytes),
                "sha256" -> Enc.str(f.sha256)
              )
            ),
            "lines" -> Enc.long(candidateLines)
          ),
          "parameters" -> Enc.obj(
            (DecisionRunBounds.named(bounds).map { case (k, v) => k -> Enc.long(v) } ++ Vector(
              "splitBytes" -> Enc.long(params.splitBytes),
              "reducers" -> Enc.int(params.reducers),
              "decisionGateByteBound" -> Enc.long(seams.byteBound)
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

    private def signalsDir: HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, Job), PublicationLayout.SignalsDirName)

    private def output: HadoopPath = PublicationLayout.outputOf(hadoopRunDir, Job)

    private def outputDir: Path = runDir.resolve(Job).resolve(PublicationLayout.OutputDirName)

    private def inputPaths: Vector[HadoopPath] =
      if (candidateFiles.nonEmpty) candidateFiles.map(_.path)
      else {
        // A candidate run with no published candidate file: the job reads one empty file of its
        // own, so that it still runs and writes its completion. It is listed nowhere.
        val dir = runDir.resolve(EmptyInputDir)
        Files.createDirectories(dir)
        val empty = dir.resolve("empty")
        if (!Files.exists(empty, LinkOption.NOFOLLOW_LINKS)) Files.createFile(empty)
        Vector(new HadoopPath(empty.toUri))
      }

    private def newJob(): org.apache.hadoop.mapreduce.Job = {
      val j = org.apache.hadoop.mapreduce.Job.getInstance(LocalJobConfig.forRun(runDir), Job)
      LocalJobConfig.applyCommon(j, params.reducers)
      j.setJarByClass(classOf[DecisionCandidateMapper])
      j.setInputFormatClass(classOf[TextInputFormat])
      inputPaths.foreach(p => FileInputFormat.addInputPath(j, p))
      j.setMapperClass(classOf[DecisionCandidateMapper])
      j.setReducerClass(classOf[DecisionReducer])
      LocalJobConfig.addNamedOutputs(j, Vector(DecisionOutputs.Decisions))
      FileOutputFormat.setOutputPath(j, output)
      val conf = j.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir.toString)
      conf.setLong("mapreduce.input.fileinputformat.split.maxsize", params.splitBytes)
      conf.setLong(DecisionJobKeys.MaxDecisionLineBytes, bounds.maxDecisionLineBytes)
      conf.set(DecisionJobKeys.DblpSnapshot, inputs.dblpSnapshot)
      conf.set(DecisionJobKeys.OpenAlexSnapshot, inputs.openalexSnapshot)
      conf.set(DecisionJobKeys.BlockingPolicyVersion, inputs.blockingPolicyVersion)
      conf.set(DecisionJobKeys.FeatureSetVersion, inputs.featureSetVersion)
      conf.set(DecisionJobKeys.DblpCompletionSha256, inputs.dblpExtractCompletionSha256)
      conf.set(DecisionJobKeys.SourceCompletionSha256, inputs.sourceNormalizeCompletionSha256)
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

    /** The inner cause of a task signal's detail: its text before the first colon. */
    private def innerOf(detail: String): Option[String] = {
      val i = detail.indexOf(':')
      if (i > 0) Some(detail.substring(0, i)) else None
    }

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
        val thread = new Thread(task, "scholarchain-decision-submit")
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
              case Some(s) if DecisionOutputs.IntegrityReasons.contains(s.kind) =>
                fail(s.kind, "INTEGRITY " + s.kind + ": " + s.detail, innerOf(s.detail))
              case Some(s) if s.kind == DecisionOutputs.DecisionLineTooLarge =>
                exceeded(Bound.DecisionLine, s.detail)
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

    /** The driver invariants (JOBS.md, J10 "Driver invariants"). */
    private def invariants(report: JobReport): Step[Unit] = {
      def c(n: CounterName) = report.counter(n)
      val cc = candidateResult.published.completion.candidates
      val n = c(DecisionCounters.InputCandidates)
      val checks = Vector(
        ("INPUT = candidate lines", candidateLines, c(DblpCounters.Input)),
        ("ACCEPTED = INPUT", c(DblpCounters.Input), c(DblpCounters.Accepted)),
        ("INPUT_CANDIDATES = Cc candidates", cc, n),
        ("INPUT_CANDIDATES = candidate lines", candidateLines, n),
        ("EMITTED_PAIR = INPUT_CANDIDATES", n, c(DblpCounters.EmittedPair)),
        (
          "Σ DECISIONS_* = INPUT_CANDIDATES",
          n,
          DecisionCounters.Kinds.map(k => c(DecisionCounters.kind(k))).sum
        ),
        (
          "Σ OUTCOME_* = INPUT_CANDIDATES",
          n,
          DecisionCounters.Outcomes.map(o => c(DecisionCounters.outcome(o))).sum
        ),
        (
          "Σ MATCH_PATH_* = INPUT_CANDIDATES",
          n,
          DecisionCounters.Paths.map(p => c(DecisionCounters.path(p))).sum
        ),
        (
          "ADJUDICATIONS_OFFLINE_STUB = MATCH_PATH_LLM_ADJUDICATED",
          c(DecisionCounters.path(MatchPath.LlmAdjudicated)),
          c(DecisionCounters.StubAdjudications)
        ),
        ("REJECTED = 0", 0L, c(DblpCounters.Rejected)),
        ("SCHEMA_FAILURE = 0", 0L, c(DblpCounters.SchemaFailure))
      )
      checks.find(x => x._2 != x._3) match {
        case Some((name, expected, actual)) =>
          Left(fail(Failure.InvariantMismatch, s"$name: expected $expected, found $actual"))
        case None => Right(())
      }
    }

    // ---- U2 and U3 ----------------------------------------------------------------------------

    private def recheck(when: String): Step[Unit] = {
      val c = params.candidate
      seams.candidateGate(fs, hadoopDir(c.runDir), c.runId, c.snapshot) match {
        case Left(r) =>
          Left(
            fail(
              Failure.UpstreamChanged,
              s"$when: the candidate run is refused: " + r.detail,
              Some(r.reason.wire)
            )
          )
        case Right(r) =>
          if (
            r.published.completionSha256 != candidateResult.published.completionSha256 ||
            r.evidenceClass != candidateResult.evidenceClass
          )
            Left(
              fail(
                Failure.UpstreamChanged,
                s"$when: the candidate run has another completion SHA-256 or evidence class"
              )
            )
          else Right(())
      }
    }

    // ---- the job completion, Dc and the pre-staging bounds -------------------------------------

    private def decisionFiles(jc: JobCompletion): Step[Vector[DcListedFile]] = {
      val prefix = Job + "/" + PublicationLayout.OutputDirName + "/"
      val outside =
        jc.files.filterNot(_.path.startsWith(DecisionOutputs.Decisions.directory + "/"))
      if (outside.nonEmpty)
        Left(
          fail(
            Failure.InvariantMismatch,
            "the job wrote files outside decisions/: " + outside.map(_.path).mkString(", ")
          )
        )
      else
        Right(
          jc.files
            .map(f => DcListedFile(prefix + f.path, f.bytes, f.sha256))
            .sortBy(_.path)(UnsignedUtf8.ordering)
        )
    }

    private def lfCount(file: DcListedFile): Long =
      Files.readAllBytes(runDir.resolve(file.path)).count(_ == 0x0a).toLong

    private def dcRole(u: CandidateUpstreamRecord): Option[DcRoleEntry] = {
      val role = u.role match {
        case CandidateRole.DblpExtract     => DcRole.DblpExtract
        case CandidateRole.Identifier      => DcRole.Identifier
        case CandidateRole.SourceNormalize => DcRole.SourceNormalize
      }
      RunId
        .parse(u.runId)
        .toOption
        .map(id =>
          DcRoleEntry(
            role,
            id,
            u.snapshot,
            u.runDir,
            if (role.hasPolicyVersion) Some(u.policyVersion) else None,
            u.evidenceClass,
            u.runCompletionSha256
          )
        )
    }

    private def encodeDc(
        files: Vector[DcListedFile],
        records: Long,
        jcBytes: Array[Byte]
    ): Step[(DecisionRunCompletion, Array[Byte])] = {
      val cc = candidateResult.published.completion
      val ups = cc.upstreams.map(dcRole)
      val candidateRunId = RunId.parse(cc.runId).toOption
      if (ups.exists(_.isEmpty) || candidateRunId.isEmpty)
        Left(
          fail(
            Failure.CompletionEncodeRefused,
            "the candidate completion names a RunId that does not parse"
          )
        )
      else {
        val roles = ups.flatten.sortBy(r => DcRole.values.indexOf(r.role))
        DecisionRunCompletion.create(
          params.runId,
          params.snapshot,
          MatchScoringV1.PolicyVersion,
          evidenceClass.get,
          files,
          DcCandidateEntry(
            candidateRunId.get,
            cc.snapshot,
            params.candidate.runDir.toAbsolutePath.normalize.toString,
            cc.blockingPolicyVersion,
            cc.featureSetVersion,
            candidateResult.evidenceClass,
            candidateResult.published.completionSha256
          ),
          roles,
          records,
          DecisionRunCompletion.Producer,
          Vector(DcJob(Job, DecisionRunGate.sha256Of(jcBytes)))
        ) match {
          case Left(errors) =>
            Left(
              fail(
                Failure.CompletionEncodeRefused,
                "the completion encoder refused: " +
                  errors.take(3).map(e => e.path + ": " + e.message).mkString("; ")
              )
            )
          case Right(dc) =>
            (try Right(seams.encodeCompletion(dc).getBytes(StandardCharsets.UTF_8))
            catch { case NonFatal(e) => Left(e.getClass.getName) }) match {
              case Left(why) =>
                Left(
                  fail(Failure.CompletionEncodeRefused, "the completion encoder refused: " + why)
                )
              case Right(bytes) => Right((dc, bytes))
            }
        }
      }
    }

    /** The three pre-staging size bounds, in this order, each accepting exactly its bound. */
    private def preStagingBounds(
        files: Vector[DcListedFile],
        jcBytes: Array[Byte],
        dcBytes: Array[Byte]
    ): Step[Unit] =
      files.find(_.bytes > seams.byteBound) match {
        case Some(f) =>
          Left(
            exceeded(
              Bound.DecisionFile,
              f.path + " holds " + f.bytes + " bytes, above " + seams.byteBound
            )
          )
        case None =>
          if (jcBytes.length.toLong > seams.byteBound)
            Left(
              exceeded(
                Bound.JobCompletion,
                Job + "/output/job-completion.json holds " + jcBytes.length + " bytes, above " +
                  seams.byteBound
              )
            )
          else if (dcBytes.length.toLong > seams.byteBound)
            Left(
              exceeded(
                Bound.Completion,
                "the encoded completion holds " + dcBytes.length + " bytes, above " +
                  seams.byteBound
              )
            )
          else Right(())
      }

    private def stagedPath: Path = runDir.resolve(StagedName)
    private def finalPath: Path = runDir.resolve(CompletionName)

    private def stage(bytes: Array[Byte]): Unit = {
      Files.write(stagedPath, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
      stagedSha256 = Some(DecisionRunGate.sha256Of(bytes))
      state = DblpPipeline.StagedState
    }

    private def commit(): Unit = {
      if (Files.exists(finalPath, LinkOption.NOFOLLOW_LINKS))
        throw new java.io.IOException("refusing to replace " + finalPath)
      Files.move(stagedPath, finalPath, StandardCopyOption.ATOMIC_MOVE)
      state = DblpPipeline.CommittedState
    }

    private def inRunCheck(): Either[ResolutionRefused, Unit] =
      DecisionRunGate.openDecisionRunInRun(
        runDir,
        params.runId,
        params.snapshot,
        stagedSha256.get,
        candidateResult.published.completion.candidates,
        seams.byteBound,
        seams.fileNameEncoding()
      )

    private def recordsCheck(files: Vector[DcListedFile], report: JobReport): Step[Long] = {
      val records = files.map(lfCount).sum
      val n = report.counter(DecisionCounters.InputCandidates)
      if (records == n) Right(records)
      else
        Left(
          fail(
            Failure.InvariantMismatch,
            s"decision lines = INPUT_CANDIDATES: expected $n, found $records"
          )
        )
    }

    private def pipeline(): Step[Unit] =
      for {
        _ <- Right(writeManifest())
        report <- runJob()
        _ <- invariants(report)
        _ = seams.afterJob(runDir)
        _ <- recheck("U2")
        jc = PublicationWriter.writeJobCompletion(
          fs,
          output,
          Job,
          params.runId,
          params.snapshot,
          candidateFiles.map(f => InputDigest(f.relative, f.bytes, f.sha256))
        )
        jcBytes = Files.readAllBytes(outputDir.resolve(PublicationLayout.JobCompletionFile))
        files <- decisionFiles(jc)
        records <- recordsCheck(files, report)
        _ <- recheck("U3")
        encoded <- encodeDc(files, records, jcBytes)
        _ <- preStagingBounds(files, jcBytes, encoded._2)
        _ <- finalizeRun(encoded._2)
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
                  Failure.DecisionCheckRefused,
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

    private def reportTree(report: JobReport): WireValue =
      Enc.obj(
        "job" -> Enc.str(report.job),
        "jobId" -> Enc.str(report.jobId),
        "finalState" -> Enc.str(report.finalState),
        "counters" -> Enc.sortedMap(report.counters.filter(_._1.startsWith("ScholarChain")))(
          group => Enc.sortedMap(group)(Enc.long)
        )
      )

    /** `decision-run-outcome-v1`: exactly the 23 members, in `DecisionRunOutcomeRule.Members`
      * order.
      */
    private def outcomeTree(
        stop: Option[Stop],
        published: Boolean,
        peak: Long,
        ended: Instant
    ): WireValue = {
      val o = stop.fold(RunOutcome.Succeeded)(_.outcome)
      Enc.obj(
        "schemaVersion" -> Enc.str(DecisionRunOutcomeRule.SchemaVersion),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "evidenceClass" -> Enc.optional(evidenceClass)(Enc.str),
        "outcome" -> Enc.str(o.wire),
        "exitCode" -> Enc.int(o.exitCode),
        "detail" -> Enc.str(ResolutionPipeline.outcomeDetail(stop.fold("")(_.detail))),
        "failureReason" -> Enc.optional(stop.flatMap(_.reason))(Enc.str),
        "innerReason" -> Enc.optional(stop.flatMap(_.inner))(Enc.str),
        "boundKind" -> Enc.optional(stop.flatMap(_.bound))(Enc.str),
        "killStates" -> Enc.array(killStates.distinct)(s => Enc.str(s.wire)),
        "peakWorkDirBytes" -> Enc.long(peak),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "overshootBytes" -> Enc.long(Math.max(0L, peak - bounds.maxWorkDirBytes)),
        "decisionPolicyVersion" -> Enc.str(MatchScoringV1.PolicyVersion),
        "decisionPublished" -> Enc.bool(published),
        "decisionRunCompletion" -> Enc.str(state),
        "decisionRunCompletionSha256" -> Enc.optional(stagedSha256)(Enc.str),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "upstream" -> Enc.obj(
          "runId" -> Enc.str(params.candidate.runId.value),
          "snapshot" -> Enc.str(params.candidate.snapshot)
        ),
        "jobs" -> Enc.array(reports)(reportTree),
        "startedAt" -> Enc.str(started.toString),
        "endedAt" -> Enc.str(ended.toString)
      )
    }

    private def successOutcome(sampled: Long): (String, Long) = {
      val ended = Instant.now()
      var length = 0L
      var text = ""
      var stable = false
      var rounds = 0
      val saved = state
      state = DblpPipeline.CommittedState
      try
        while (!stable && rounds < 16) {
          val peak = Math.max(watchdog.peakBytes, sampled + length)
          text = WireJson.render(outcomeTree(None, published = true, peak, ended)) + "\n"
          val bytes = text.getBytes(StandardCharsets.UTF_8).length.toLong
          stable = bytes == length
          length = bytes
          rounds += 1
        }
      finally state = saved
      (text, length)
    }

    private def outcomePath: HadoopPath = new HadoopPath(hadoopRunDir, OutcomeName)

    private def writeFailureOutcome(stop: Stop, published: Boolean): Option[String] =
      try {
        val text = WireJson.render(
          outcomeTree(
            Some(stop),
            published,
            if (watchdog == null) 0L else watchdog.peakBytes,
            Instant.now()
          )
        ) + "\n"
        PublicationIo.writeAtomically(PublicationIo.raw(fs), outcomePath, text)
        None
      } catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }

    private def result(
        stop: Option[Stop],
        published: Boolean,
        outcomeWritten: Boolean,
        directory: Boolean
    ): DecisionRunResult =
      DecisionRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        stop.flatMap(_.reason),
        stop.flatMap(_.inner),
        stop.flatMap(_.bound),
        if (directory) Some(runDir) else None,
        evidenceClass,
        if (directory) Some(state) else None,
        published,
        if (directory) stagedSha256 else None,
        outcomeWritten,
        killStates,
        reports
      )

    def execute(): DecisionRunResult =
      beforeDirectory() match {
        case Left(stop) =>
          // RUN_DIRECTORY_CREATE_FAILED is FAILED with no outcome: no run directory exists.
          result(Some(stop), published = false, outcomeWritten = false, directory = false)
        case Right(()) => afterDirectory()
      }

    // No non-fatal exception leaves this method; every unsuccessful path goes through `settle`.
    private def afterDirectory(): DecisionRunResult = {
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

    private def succeed(): DecisionRunResult =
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
                  "run-outcome.json could not be written after the commit: " +
                    e.getClass.getSimpleName
                )
              )
          }
      }

    private def settle(failure: Stop): DecisionRunResult = {
      val (settled, published) =
        if (state == DblpPipeline.CommittedState) withdraw(failure) else foreign(failure)
      val unwritten = writeFailureOutcome(settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + "; no outcome was written: " + cause)
      )
      result(Some(reported), published, unwritten.isEmpty, directory = true)
    }

    // F7 for J10 (JOBS.md, J10 "After the run directory exists"; D6): no commit of this run, and a
    // decision-run-completion.json that this run did not write is present. With nothing staged the
    // answer is always refused; with a staged file the in-run check with the staged SHA-256 decides.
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
                failure.detail + "; a decision-run-completion.json that this run did not write " +
                  "is present, and the in-run check refuses it: nothing was staged, so there is " +
                  "no staged SHA-256 to meet"
              ),
              false
            )
          case Some(_) =>
            val answer: Either[Throwable, Boolean] =
              try Right(inRunCheck().isRight)
              catch { case NonFatal(e) => Left(e) }
            val accepts = answer.fold(_ => true, identity)
            val said = answer match {
              case Right(true)  => "accepts it"
              case Right(false) => "refuses it"
              case Left(e)      =>
                "threw " + e.getClass.getName + " and gave no answer, so it validated nothing; " +
                  "decisionPublished is recorded true only because publication is not excluded"
            }
            (
              failure.copy(detail =
                failure.detail + "; a decision-run-completion.json that this run did not commit " +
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
        state = DblpPipeline.RevokedState
        (
          failure.copy(detail =
            failure.detail + "; publication was revoked: the completion was renamed to " +
              RevokedName + ", and the in-run check now refuses the run"
          ),
          false
        )
      } else {
        state = DblpPipeline.RevocationFailedState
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
