package scholarchain.hadoop

import java.nio.file.{Files, LinkOption, Path}
import java.time.Instant
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.mapreduce.{Job, Mapper}
import org.apache.hadoop.mapreduce.lib.input.MultipleInputs
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, BlockingText}
import scholarchain.config.{Component, ConfigLoader, HadoopConfig}
import scholarchain.domain.{
  BlockDisposition,
  CandidateContracts,
  Enc,
  IdHash,
  NoBlockOutcome,
  RunId,
  SourceSubjectKind,
  WireJson,
  WireValue
}

// The candidate-run driver (Phase 4E: J05i, J05s, J05-L0, J05-L1, J05-L2, J06a, J06b). It loads the
// Hadoop configuration once, on the client (D4), binds three committed upstream runs, runs the
// seven jobs with their driver invariants, and publishes them with the accepted protocol: stage,
// final sample, counted outcome bytes, atomic commit, in-run check, settle and withdrawal. It
// reuses the protocol's primitives unchanged and touches no other driver. Its contract is the 4E
// section of modules/hadoop/JOBS.md.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH.

/** One upstream run a candidate run reads: its role, run directory, RunId and snapshot. */
final case class CandidateUpstreamRun(
    role: CandidateRole,
    runDir: Path,
    runId: RunId,
    snapshot: String
)

/** Every run parameter of a candidate run (12 §6, 14 A-18). Each is explicit, recorded in the run
  * manifest, and must be positive. None is policy, and all are unevaluated for corpus or cloud use.
  * `maxKeysPerSubject` and `maxKeyBytes` can REDUCE COVERAGE (TOO_MANY_KEYS, KEY_TOO_LONG) instead
  * of stopping the run, so both are also recorded in the completion. The three `blocking*` values
  * are configuration (D4) and are NOT here: they have no default anywhere.
  */
final case class CandidateBounds(
    maxInputBytes: Long,
    maxInputRecords: Long,
    maxRecordBytes: Long,
    maxGroupBytes: Long,
    maxKeysPerSubject: Int,
    maxKeyBytes: Int,
    maxSummaryBytes: Long,
    maxBlockBytes: Long,
    maxOversizeKeys: Long,
    maxSideInputBytes: Long,
    maxOverflowSubjects: Long,
    maxInlineBlockIds: Int,
    maxCandidateLineBytes: Long,
    maxLinkLineBytes: Long,
    maxPairsTotal: Long,
    maxPairsPerTask: Long,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object CandidateBounds {
  private val KiB = 1024L
  private val MiB = 1024L * 1024L

  /** The design values of 12 §6 with 14 A-18 (maxLinkLineBytes 1,024 B), for bounded local testing
    * only. They are engineering proposals, not evaluated values.
    */
  val design: CandidateBounds = CandidateBounds(
    maxInputBytes = 64L * MiB,
    maxInputRecords = 2000000L,
    maxRecordBytes = 8L * MiB,
    maxGroupBytes = 64L * MiB,
    maxKeysPerSubject = 64,
    maxKeyBytes = 4096,
    maxSummaryBytes = 256L * KiB,
    maxBlockBytes = 64L * MiB,
    maxOversizeKeys = 10000L,
    maxSideInputBytes = 64L * MiB,
    maxOverflowSubjects = 10000L,
    maxInlineBlockIds = 32,
    maxCandidateLineBytes = 8192L,
    maxLinkLineBytes = 1024L,
    maxPairsTotal = 5000L,
    maxPairsPerTask = 5000L,
    maxWorkDirBytes = 256L * MiB,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )

  /** The per-fragment overhead the J06a projection adds for the key and the fragment's own fields.
    * An engineering constant, generous for two subject IDs, a block ID, a family and a level.
    */
  val FragmentOverheadBytes: Long = 256L

  /** Each parameter by name, for the manifest and the positivity check. */
  def named(b: CandidateBounds): Vector[(String, Long)] = Vector(
    "maxInputBytes" -> b.maxInputBytes,
    "maxInputRecords" -> b.maxInputRecords,
    "maxRecordBytes" -> b.maxRecordBytes,
    "maxGroupBytes" -> b.maxGroupBytes,
    "maxKeysPerSubject" -> b.maxKeysPerSubject.toLong,
    "maxKeyBytes" -> b.maxKeyBytes.toLong,
    "maxSummaryBytes" -> b.maxSummaryBytes,
    "maxBlockBytes" -> b.maxBlockBytes,
    "maxOversizeKeys" -> b.maxOversizeKeys,
    "maxSideInputBytes" -> b.maxSideInputBytes,
    "maxOverflowSubjects" -> b.maxOverflowSubjects,
    "maxInlineBlockIds" -> b.maxInlineBlockIds.toLong,
    "maxCandidateLineBytes" -> b.maxCandidateLineBytes,
    "maxLinkLineBytes" -> b.maxLinkLineBytes,
    "maxPairsTotal" -> b.maxPairsTotal,
    "maxPairsPerTask" -> b.maxPairsPerTask,
    "maxWorkDirBytes" -> b.maxWorkDirBytes,
    "deadlineMillis" -> b.deadline.toMillis,
    "killGraceMillis" -> b.killGrace.toMillis,
    "watchdogIntervalMillis" -> b.watchdogInterval.toMillis
  )
}

/** One candidate run's parameters. `configPath` is the Hadoop configuration file the driver loads
  * once, with `environment` injected (D4): nothing reads the process environment. `snapshot` labels
  * only the run directory; every record keeps its upstream snapshot. `blockingPolicyVersion` is the
  * run's blocking label (work order 5A-HE-1, H1): `blocking-key-v1` by default, so every committed
  * reproduction command keeps its meaning, or `blocking-key-v2`; any other value is REFUSED
  * INVALID_PARAMETER before any write. The feature label, the side codec and the OpenAlex pin
  * follow from it ([[CandidateLabel]]), and it is recorded in the manifest, the outcome and
  * `candidate-run-completion-v1`.
  */
final case class CandidateRunParams(
    upstreams: Vector[CandidateUpstreamRun],
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    configPath: Path,
    environment: Map[String, String],
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: CandidateBounds,
    blockingPolicyVersion: String = BlockingPolicy.Version
)

/** The JVM facts `blocking-key-v1` depends on (BK §2: Unicode 13.0, the data of JDK 17). */
final case class JvmFacts(javaVersion: String, specificationVersion: String)

object JvmFacts {
  def current: JvmFacts =
    JvmFacts(System.getProperty("java.version"), System.getProperty("java.specification.version"))

  /** The Unicode version a JVM specification version implies, for the one version this label
    * admits. A guard, not policy: a later JVM needs a new label or an entity-resolution consult.
    */
  def unicodeOf(specificationVersion: String): Option[String] =
    if (specificationVersion == "17") Some(BlockingText.UnicodeVersion) else None
}

/** The candidate driver's seams. Production uses [[CandidateSeams.production]], where every hook
  * does nothing and `jvm` reads the running JVM.
  *
  * @param afterJob
  *   after a job succeeded and its invariants held, before the upstreams are checked again.
  * @param beforeStage
  *   after J06b was published, before the last upstream check and the staging.
  * @param beforeFinalSample
  *   after the completion is staged, before the final sample.
  * @param afterCommit
  *   right after the commit, before the in-run check.
  */
final case class CandidateSeams(
    control: Job => JobControl,
    customize: (String, Job) => Unit,
    afterJob: (String, Path) => Unit,
    beforeStage: Path => Unit,
    beforeFinalSample: Path => Unit,
    afterCommit: Path => Unit,
    jvm: () => JvmFacts
)

object CandidateSeams {
  val production: CandidateSeams = CandidateSeams(
    new HadoopJobControl(_),
    (_, _) => (),
    (_, _) => (),
    _ => (),
    _ => (),
    _ => (),
    () => JvmFacts.current
  )
}

/** The P2 coverage report of a run (19 P2): overflow, withheld candidates and links, and the
  * partners left without a candidate, by reason and kind. Withheld candidates are not negative
  * match decisions: they say nothing about whether two records refer to one entity.
  */
final case class CandidateCoverageReport(
    stagedCandidates: Long,
    keptCandidates: Long,
    withheldPairs: Long,
    stagedLinks: Long,
    publishedLinks: Long,
    withheldLinks: Long,
    overflowSubjects: Long,
    partnersWithWithheldCandidates: Long,
    subjects: Long,
    subjectsWithCandidate: Long,
    recordsWithoutCandidate: Vector[(String, String, Long)]
)

/** The result of a candidate run.
  *
  * @param refusal
  *   the refusal code of a REFUSED run.
  * @param failureReason
  *   the INTEGRITY reason of a FAILED run, or UPSTREAM_CHANGED.
  * @param boundKind
  *   the bound of a BOUND_EXCEEDED run, when a typed one was hit.
  * @param candidatePublished
  *   true while a `candidate-run-completion.json` of this run is committed and was not shown to be
  *   withdrawn.
  */
final case class CandidateRunResult(
    outcome: RunOutcome,
    detail: String,
    refusal: Option[String],
    failureReason: Option[String],
    boundKind: Option[String],
    runId: RunId,
    runDir: Path,
    evidenceClass: Option[IdentifierEvidenceClass],
    killStates: Vector[KillState],
    jobs: Vector[JobReport],
    recorded: Option[CandidateRecorded],
    largestBlockPerLevel: Vector[Long],
    maxCandidateLineBytes: Long,
    maxStagedLinkLineBytes: Long,
    withinSourcePairsNotEmitted: Long,
    coverage: Option[CandidateCoverageReport],
    peakWorkDirBytes: Long,
    workDirOvershootBytes: Long,
    candidatePublished: Boolean,
    candidateRunCompletion: String
)

/** The driver invariants of 12 §5.5 as amended by 14 A-1, A-4 and A-16, as named checks of counters
  * and facts. A failing check is FAILED INVARIANT_MISMATCH. Each list is a pure function, so a spec
  * can show every check holding on a run and failing on a changed value.
  */
object CandidateInvariants {

  final case class Check(name: String, expected: Long, actual: Long) {
    def holds: Boolean = expected == actual
  }

  type Counters = CounterName => Long

  private val C = CandidateCounters

  def attach(c: Counters, f: Map[String, Long]): Vector[Check] = Vector(
    Check("J05i ACCEPTED = identifier observations", f("identifier.observations"), c(C.Accepted)),
    Check("J05i INPUT_OBSERVATIONS = ACCEPTED", c(C.Accepted), c(C.InputObservations)),
    Check("J05i INPUT_GROUPS = identifier groups", f("identifier.groups"), c(C.InputGroups)),
    Check(
      "J05i INPUT_CONFLICTS_K + INPUT_CONFLICTS_M + SKIPPED_CONFLICTS_S = identifier conflicts",
      f("identifier.conflicts"),
      c(C.InputConflictsK) + c(C.InputConflictsM) + c(C.SkippedConflictsS)
    ),
    Check(
      "J05i INPUT = observations + groups + conflicts",
      c(C.InputObservations) + c(C.InputGroups) + f("identifier.conflicts"),
      c(C.Input)
    ),
    Check("J05i attachments lines = ACCEPTED", c(C.Accepted), f("attachments.lines")),
    Check("J05i SCHEMA_FAILURE = 0", 0L, c(C.SchemaFailure)),
    Check("J05i EMITTED_PAIR = 0", 0L, c(C.EmittedPair))
  )

  def subjects(
      c: Counters,
      f: Map[String, Long],
      label: CandidateLabel = CandidateLabel.V1
  ): Vector[Check] = Vector(
    Check("J05s INPUT_ATTACHED = J05i ACCEPTED", f("attach.accepted"), c(C.InputAttached)),
    Check(
      "J05s INPUT_CONFLICTS_S = J05i SKIPPED_CONFLICTS_S",
      f("attach.skippedS"),
      c(C.InputConflictsS)
    ),
    Check("J05s INPUT_DBLP_WORKS = J01 works lines", f("dblp.works"), c(C.InputDblpWorks)),
    Check("J05s INPUT_SOURCE_WORKS = J02 works lines", f("source.works"), c(C.InputSourceWorks)),
    Check(
      "J05s SIDES_WORK = the work lines",
      f("dblp.works") + f("source.works"),
      c(C.SidesWork)
    ),
    Check("J05s ACCEPTED = SIDES_WORK", c(C.SidesWork), c(C.Accepted)),
    Check(
      "J05s SIDES_MENTION = J01 mentions lines + J02 mentions lines (A-16)",
      f("dblp.mentions") + f("source.mentions"),
      c(C.SidesMention)
    ),
    Check(
      "J05s subjects lines = SIDES_WORK + SIDES_MENTION",
      c(C.SidesWork) + c(C.SidesMention),
      f("subjects.lines")
    ),
    if (!label.isV2)
      Check(
        "J05s INPUT = works + attached + identifier conflicts",
        f("dblp.works") + f("source.works") + f("attach.accepted") + f("identifier.conflicts"),
        c(C.Input)
      )
    else
      Check(
        "J05s INPUT = works + attached + identifier conflicts + associations",
        f("dblp.works") + f("source.works") + f("attach.accepted") + f("identifier.conflicts") +
          f("source.associations"),
        c(C.Input)
      ),
    Check("J05s SCHEMA_FAILURE = 0", 0L, c(C.SchemaFailure)),
    Check("J05s EMITTED_PAIR = 0", 0L, c(C.EmittedPair))
  ) ++ (if (!label.isV2) Vector.empty
        else
          Vector(
            Check(
              "J05s INPUT_ASSOCIATIONS = J02 associations lines (blocking-key-v2)",
              f("source.associations"),
              c(C.InputAssociations)
            ),
            Check(
              "J05s INPUT_ASSOCIATIONS = SKIPPED_ASSOCIATIONS + INPUT_MENTION_INSTITUTIONS",
              c(C.InputAssociations),
              c(C.SkippedAssociations) + c(C.InputMentionInstitutions)
            )
          ))

  private def noBlocks(c: Counters, label: CandidateLabel): Long =
    C.noBlockNames(label).map(c).sum

  /** The J05-Li checks of a label. Every sum iterates the label's own family list (BK2 section 8):
    * under `blocking-key-v1` the checks, names and values are those of Phase 4E.
    */
  def level(
      level: Int,
      c: Counters,
      f: Map[String, Long],
      label: CandidateLabel = CandidateLabel.V1
  ): Vector[Check] = {
    val keys = label.families.map(fam => c(C.keys(fam))).sum
    val dispositions = BlockDisposition.values.map(d => c(C.blocks(d))).sum
    val p = s"J05-L$level "
    val base = Vector(
      Check(p + "SUBJECTS_IN = SIDES_WORK + SIDES_MENTION", f("sides"), c(C.SubjectsIn)),
      Check(p + "Σ KEYS = Σ block members", f("level.members"), keys),
      Check(
        p + "coverage lines = memberships + no-block lines",
        keys + noBlocks(c, label),
        f("level.coverage")
      ),
      Check(p + "blocks lines = Σ BLOCKS_<DISPOSITION>", dispositions, f("level.blocks")),
      Check(p + "stats lines = blocks lines", f("level.blocks"), f("level.stats")),
      Check(
        p + "OVERSIZE_BLOCK = oversize-keys lines",
        c(C.OversizeBlock),
        f("level.oversizeKeys")
      ),
      Check(
        p + "OVERSIZE_BLOCK = the oversize blocks",
        c(C.blocks(BlockDisposition.OversizeRekeyed)) + c(
          C.blocks(BlockDisposition.OversizeUnexpanded)
        ),
        c(C.OversizeBlock)
      ),
      Check(
        p + "MISSING_KEY = Σ NOBLOCK_NO_KEY",
        label.families.map(fam => c(C.noBlock(NoBlockOutcome.NoKey, fam))).sum,
        c(C.MissingKey)
      ),
      if (!label.isV2)
        Check(
          p + "no TOO_MANY_KEYS at W1, W2 or W3 (21 finding 4)",
          0L,
          Vector(BlockingFamily.W1, BlockingFamily.W2, BlockingFamily.W3)
            .map(fam => c(C.noBlock(NoBlockOutcome.TooManyKeys, fam)))
            .sum
        )
      else
        Check(
          p + "no TOO_MANY_KEYS at W1, W2, W3 or WV (21 finding 4, BK2 section 5.5)",
          0L,
          Vector(BlockingFamily.W1, BlockingFamily.W2, BlockingFamily.W3, BlockingFamily.WV)
            .map(fam => c(C.noBlock(NoBlockOutcome.TooManyKeys, fam)))
            .sum
        ),
      Check(p + "SCHEMA_FAILURE = 0", 0L, c(C.SchemaFailure)),
      Check(p + "EMITTED_PAIR = 0", 0L, c(C.EmittedPair))
    )
    if (level == 0)
      base ++ Vector(
        Check(
          p + "PARENTS_WITH_KEYS + Σ NOBLOCK = Σ sides × families of their kind",
          f("sides.work") * label.familiesOf(SourceSubjectKind.Work).size +
            f("sides.mention") * label.familiesOf(SourceSubjectKind.Mention).size,
          c(C.ParentsWithKeys) + noBlocks(c, label)
        ),
        Check(p + "PARENT_MEMBERSHIPS_IN = 0", 0L, c(C.ParentMembershipsIn))
      )
    else
      base ++ Vector(
        Check(
          p + "PARENT_MEMBERSHIPS_IN = members of OVERSIZE_REKEYED blocks at level " + (level - 1),
          f("below.rekeyedMembers"),
          c(C.ParentMembershipsIn)
        ),
        Check(
          p + "PARENT_MEMBERSHIPS_IN = PARENTS_WITH_KEYS + Σ NOBLOCK",
          c(C.ParentMembershipsIn),
          c(C.ParentsWithKeys) + noBlocks(c, label)
        ),
        Check(
          p + "no NO_KEY above level 0",
          0L,
          label.families.map(fam => c(C.noBlock(NoBlockOutcome.NoKey, fam))).sum
        )
      )
  }

  def join(c: Counters, f: Map[String, Long]): Vector[Check] = {
    val excluded = C.Excluded.map(c).sum
    Vector(
      Check("J06a INPUT = block-input lines", f("blockInput.lines"), c(C.Input)),
      Check(
        "J06a PAIR_FRAGMENTS = 2 × (Σ |D_b|·|O_b| − EXCLUDED)",
        2L * (f("pairs.total") - excluded),
        c(C.PairFragments)
      ),
      Check(
        "J06a EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS / 2",
        c(C.PairFragments) / 2L,
        c(C.EmittedPair) + c(C.Duplicate)
      ),
      Check("J06a staged lines = EMITTED_PAIR", c(C.EmittedPair), f("staged.lines")),
      Check(
        "J06a CANDIDATES_MENTION + CANDIDATES_WORK = EMITTED_PAIR",
        c(C.EmittedPair),
        c(C.CandidatesMention) + c(C.CandidatesWork)
      ),
      Check("J06a Σ fanout = 2 × EMITTED_PAIR", 2L * c(C.EmittedPair), f("fanout.sum")),
      Check("J06a fanout lines = FANOUT_SUBJECTS", c(C.FanoutSubjects), f("fanout.lines")),
      Check("J06a links-staged lines = STAGED_LINKS", c(C.StagedLinks), f("linksStaged.lines")),
      Check(
        "J06a WITHIN_SOURCE_PAIRS_NOT_EMITTED = Σ within-source pairs of block-input blocks",
        f("withinSource.mixed"),
        c(C.WithinSourcePairsNotEmitted)
      ),
      Check("J06a SCHEMA_FAILURE = 0", 0L, c(C.SchemaFailure))
    )
  }

  def cap(c: Counters, f: Map[String, Long]): Vector[Check] = Vector(
    Check(
      "J06b KEPT + WITHHELD_PAIR = J06a EMITTED_PAIR",
      f("join.emitted"),
      c(C.Kept) + c(C.WithheldPair)
    ),
    Check("J06b KEPT = candidates lines", c(C.Kept), f("candidates.lines")),
    Check("J06b EMITTED_PAIR = KEPT", c(C.Kept), c(C.EmittedPair)),
    Check("J06b PUBLISHED_LINKS = links lines", c(C.PublishedLinks), f("links.lines")),
    Check(
      "J06b links lines + WITHHELD_LINK = links-staged lines (A-1)",
      f("join.stagedLinks"),
      f("links.lines") + c(C.WithheldLink)
    ),
    Check(
      "J06b CANDIDATE_OVERFLOW = the overflow set",
      f("overflowSet.size"),
      c(C.CandidateOverflow)
    ),
    Check("J06b CANDIDATE_OVERFLOW = overflow lines", c(C.CandidateOverflow), f("overflow.lines")),
    Check("J06b SUBJECTS_IN = every side", f("sides"), c(C.CapSubjectsIn)),
    Check(
      "J06b SUBJECTS_WITH_CANDIDATE + Σ RECORDS_WITHOUT_CANDIDATE = every side",
      f("sides"),
      c(C.SubjectsWithCandidate) + C.WithoutCandidate.map(c).sum
    ),
    Check(
      "J06b INPUT = staged candidates + staged links + sides",
      f("join.emitted") + f("join.stagedLinks") + f("sides"),
      c(C.Input)
    ),
    Check("J06b SCHEMA_FAILURE = 0", 0L, c(C.SchemaFailure))
  )

  def firstFailure(checks: Vector[Check]): Option[Check] = checks.find(!_.holds)
}

/** Runs the candidate run over three committed upstreams, in local mode. See the 4E section of
  * `modules/hadoop/JOBS.md`.
  *
  * Order: refuse what must not start (parameters, the JVM guard, the upstream set, unsafe paths,
  * the configuration load, an occupied directory, then every upstream through its gate with P4, the
  * binding check and the pre-scan) before any write; then create the run directory, write the
  * manifest, and run each job, check its invariants, publish it and open the upstreams again; then
  * stage, take the final sample, commit, and read the run back through the in-run check. Every
  * unsuccessful path after the run directory exists ends in `settle`. Nothing here deletes
  * anything.
  */
object CandidatePipeline {

  val OutcomeSchemaVersion = "candidate-run-outcome-v1"
  val ManifestSchemaVersion = "candidate-run-manifest-v1"

  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val RunOutcomeFile: String = DblpPipeline.RunOutcomeFile
  val JvmTmpDirName: String = DblpPipeline.JvmTmpDirName

  val NotStagedState: String = DblpPipeline.NotStagedState
  val StagedState: String = DblpPipeline.StagedState
  val CommittedState: String = DblpPipeline.CommittedState
  val RevokedState: String = DblpPipeline.RevokedState
  val RevocationFailedState: String = DblpPipeline.RevocationFailedState

  /** The feature label an outcome records: the run label's pair, or None, written as null, when no
    * label was bound because the run was refused for an unsupported one. A run never records a
    * feature label it did not bind (consult 5A-ER-C4 NIT 5).
    */
  private[hadoop] def recordedFeatureLabel(label: CandidateLabel): Option[String] =
    Option(label).map(_.features)

  /** Refusal codes of a candidate run. Each is decided before any write. */
  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsupportedJvm = "UNSUPPORTED_JVM"
    val UpstreamSetInvalid = "UPSTREAM_SET_INVALID"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val ConfigRefused = "CONFIG_REFUSED"
    val ConfigChanged = "CONFIG_CHANGED"
    val RunDirOccupied = "RUN_DIR_OCCUPIED"
    val UpstreamRefused = "UPSTREAM_REFUSED"
    val UpstreamSetInconsistent = "UPSTREAM_SET_INCONSISTENT"
    val IdentifierRejectsPresent = "IDENTIFIER_REJECTS_PRESENT"
    val InputLimitExceeded = "INPUT_LIMIT_EXCEEDED"
    val RecordLimitExceeded = "RECORD_LIMIT_EXCEEDED"
    val UpstreamLineTooLarge = "UPSTREAM_LINE_TOO_LARGE"
  }

  /** The failure reason of an upstream that changed or was withdrawn during the run. */
  val UpstreamChanged = "UPSTREAM_CHANGED"

  private val PollInterval = 100.millis

  def run(
      params: CandidateRunParams,
      seams: CandidateSeams = CandidateSeams.production
  ): CandidateRunResult =
    new CandidateRun(params, seams).execute()

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[String] = None,
      reason: Option[String] = None,
      bound: Option[String] = None
  )

  private type Step[A] = Either[Stop, A]

  /** One consumed upstream file, as the pre-scan measured it. */
  private final case class Scanned(
      role: CandidateRole,
      job: String,
      output: NamedOutput,
      path: HadoopPath,
      bytes: Long,
      sha256: String,
      lines: Long,
      maxLineBytes: Long
  )

  /** The three upstreams, as their gates accepted them. */
  private final case class Bound(
      dblp: (CandidateUpstreamRun, UpstreamEvidence),
      source: (CandidateUpstreamRun, UpstreamEvidence),
      identifier: (CandidateUpstreamRun, IdentifierEvidence)
  ) {
    def outputs(role: CandidateRole): String => PublishedOutput =
      role match {
        case CandidateRole.DblpExtract     => _ => dblp._2.output
        case CandidateRole.SourceNormalize => _ => source._2.output
        case CandidateRole.Identifier      => job => identifier._2.output(job)
      }

    /** The upstream records, each with the policy label `policies` holds for its role: the DBLP
      * label the pre-scan observed, and the one label of the other two roles.
      */
    def records(policies: CandidateRole => String): Vector[CandidateUpstreamRecord] = Vector(
      record(
        policies,
        dblp._1,
        dblp._2.runCompletionSha256,
        Vector(dblp._2.output.completionSha256),
        dblp._2.runOutcomeSha256,
        dblp._2.evidenceClass
      ),
      record(
        policies,
        identifier._1,
        identifier._2.published.completionSha256,
        identifier._2.jobCompletionSha256s,
        identifier._2.runOutcomeSha256,
        identifier._2.evidenceClass
      ),
      record(
        policies,
        source._1,
        source._2.runCompletionSha256,
        Vector(source._2.output.completionSha256),
        source._2.runOutcomeSha256,
        source._2.evidenceClass
      )
    )

    private def record(
        policies: CandidateRole => String,
        u: CandidateUpstreamRun,
        run: String,
        jobs: Vector[String],
        outcome: String,
        evidence: String
    ) =
      CandidateUpstreamRecord(
        u.role,
        u.runId.value,
        u.snapshot,
        u.runDir.toAbsolutePath.normalize.toString,
        run,
        jobs,
        outcome,
        policies(u.role),
        evidence
      )
  }

  /** Per-level facts merged from `stats`. */
  private final case class LevelStats(
      blocks: Long,
      members: Long,
      rekeyedMembers: Long,
      largest: Long,
      pairs: Long,
      withinSourceMixed: Long,
      withinSourceAll: Long,
      fragmentBytes: Long,
      blockInputs: Long
  )

  private final class CandidateRun(params: CandidateRunParams, seams: CandidateSeams) {
    private val bounds = params.bounds
    private val runDir: Path = params.runRoot
      .resolve("snapshot=" + params.snapshot)
      .resolve("run=" + params.runId.value)
      .toAbsolutePath
      .normalize
    private val hadoopRunDir = new HadoopPath(runDir.toUri)
    private val started = Instant.now()
    private val upstreams: Vector[CandidateUpstreamRun] = {
      val all = Option(params.upstreams).getOrElse(Vector.empty)
      if (all.exists(u => u == null || u.role == null)) all else all.sortBy(_.role.wire)
    }

    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var bound: Bound = null
    private var scanned = Vector.empty[Scanned]
    private var observedDblpPolicy: Option[String] = None

    // The run's blocking label (H1), set by `checkParameters` before anything else reads it.
    private var label: CandidateLabel = null

    // The policy label of each role: the DBLP label the pre-scan observed (4F `22` §4).
    private def policyOf(role: CandidateRole): String =
      role match {
        case CandidateRole.DblpExtract =>
          observedDblpPolicy.getOrElse(
            throw new IllegalStateException("no DBLP label was observed")
          )
        // The OpenAlex pin is per blocking label (BK2 section 10, PC-23): blocking-key-v1 stays on
        // openalex-slice-v1 (4C-HE-1) and blocking-key-v2 accepts openalex-slice-v2 only. An
        // identifier run that recorded another label is REFUSED UPSTREAM_SET_INCONSISTENT at
        // binding, before any write.
        case CandidateRole.SourceNormalize => label.openAlexPin
        case CandidateRole.Identifier      => IdentifierJobNames.PolicyVersion
      }
    private var evidenceClass: Option[IdentifierEvidenceClass] = None
    private var config: HadoopConfig = null
    private var configSha256: String = null
    private var jvm: JvmFacts = null
    private var recorded: Option[CandidateRecorded] = None
    private var levelStats = Vector.empty[LevelStats]
    private var maxCandidateLine = 0L
    private var maxStagedLink = 0L
    private var coverageReport: Option[CandidateCoverageReport] = None
    private var manifestWritten = false
    private var stagedCompletion: Option[HadoopPath] = None
    private var completionState = NotStagedState
    private var pendingOutcome: Option[(String, Long)] = None

    private def noteKill(state: KillState): Unit = killStates = killStates :+ state
    private def fail(detail: String): Stop = Stop(RunOutcome.Failed, detail)
    private def refuse(code: String, detail: String): Stop =
      Stop(RunOutcome.Refused, detail, Some(code))
    private def integrity(reason: CandidateIntegrityReason, detail: String): Stop =
      Stop(RunOutcome.Failed, reason.wire + ": " + detail, reason = Some(reason.wire))
    private def exceeded(kind: CandidateBoundKind, detail: String): Stop =
      Stop(RunOutcome.BoundExceeded, kind.wire + ": " + detail, bound = Some(kind.wire))

    // ---- refusals before any write ------------------------------------------------------------

    private def checkParameters(): Step[Unit] = {
      val bad = CandidateBounds.named(bounds).collectFirst { case (n, v) if v <= 0L => n }
      label = CandidateLabel.parse(params.blockingPolicyVersion).orNull
      if (label == null)
        Left(
          refuse(
            Refusal.InvalidParameter,
            "the blocking label must be one of " + BlockingPolicy.supported.mkString(", ")
          )
        )
      else if (!DblpPipeline.isSafeLabel(params.snapshot))
        Left(
          refuse(
            Refusal.InvalidParameter,
            "the snapshot label must be a token that is safe in a path"
          )
        )
      else if (params.baseCommit == null || params.baseCommit.isBlank)
        Left(refuse(Refusal.InvalidParameter, "the base commit is required"))
      else if (params.treeStatement == null || params.treeStatement.isBlank)
        Left(refuse(Refusal.InvalidParameter, "the tree statement is required"))
      else if (params.splitBytes <= 0L)
        Left(refuse(Refusal.InvalidParameter, "the split size must be positive"))
      else if (params.reducers <= 0)
        Left(refuse(Refusal.InvalidParameter, "the reducer count must be positive"))
      else if (bad.isDefined) Left(refuse(Refusal.InvalidParameter, bad.get + " must be positive"))
      else if (params.configPath == null || params.environment == null)
        Left(
          refuse(
            Refusal.ConfigRefused,
            "a configuration file and an injected environment are required"
          )
        )
      else Right(())
    }

    private def checkJvm(): Step[Unit] = {
      jvm = seams.jvm()
      JvmFacts.unicodeOf(jvm.specificationVersion) match {
        case Some(_) => Right(())
        case None    =>
          Left(
            refuse(
              Refusal.UnsupportedJvm,
              label.blocking + " is defined by Unicode 13.0, the data of JDK 17; this JVM is " +
                "java.specification.version " + jvm.specificationVersion + ". A later JVM needs a new label " +
                "or an entity-resolution consult"
            )
          )
      }
    }

    private def checkUpstreamSet(): Step[Unit] = {
      val invalid = (detail: String) => Left(refuse(Refusal.UpstreamSetInvalid, detail))
      if (upstreams.exists(u => u == null || u.role == null || u.runDir == null))
        invalid("an upstream needs a role and a run directory")
      else if (upstreams.map(_.role).toSet != CandidateRole.values.toSet || upstreams.size != 3)
        invalid("a candidate run reads exactly one DBLP, one source and one identifier run")
      else if (upstreams.exists(u => u.runId == null || !DblpPipeline.isSafeLabel(u.snapshot)))
        invalid("an upstream needs a RunId and a safe snapshot label")
      else {
        val dirs = upstreams.map(_.runDir.toAbsolutePath.normalize)
        if (dirs.exists(d => d.startsWith(runDir) || runDir.startsWith(d)))
          invalid("an upstream run directory and this run's directory must not contain each other")
        else if (dirs.distinct.size != dirs.size) invalid("two upstreams name one run directory")
        else Right(())
      }
    }

    private def checkHadoopPaths(): Step[Unit] =
      (Vector("run directory" -> runDir) ++ upstreams.map(u =>
        (u.role.wire + " run directory") -> u.runDir.toAbsolutePath.normalize
      )).collectFirst(Function.unlift { case (role, path) => HadoopPathSafety.check(role, path) })
        .fold[Step[Unit]](Right(()))(unsafe => Left(refuse(Refusal.UnsafeRunPath, unsafe.detail)))

    private def fileSha(path: Path): Option[String] =
      try Some("sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(path))))
      catch { case NonFatal(_) => None }

    // D4: one load, on the client, with the injected environment. A problem names paths and
    // variable names only: ConfigProblem never carries a value.
    private def loadConfig(): Step[Unit] = {
      val path = params.configPath.toAbsolutePath.normalize
      fileSha(path) match {
        case None =>
          Left(refuse(Refusal.ConfigRefused, "the configuration file " + path + " cannot be read"))
        case Some(before) =>
          ConfigLoader.loadComponentFile(Component.Hadoop, path, params.environment) match {
            case Left(problems) =>
              Left(
                refuse(
                  Refusal.ConfigRefused,
                  "the Hadoop configuration " + path + " was refused: " + problems
                    .map(_.toString)
                    .mkString("; ")
                )
              )
            case Right(loaded) =>
              if (!fileSha(path).contains(before))
                Left(
                  refuse(
                    Refusal.ConfigChanged,
                    "the configuration file " + path + " changed while it was loaded"
                  )
                )
              else {
                config = loaded
                configSha256 = before
                recorded = Some(
                  CandidateRecorded(
                    loaded.blocking.maxBlockSize,
                    loaded.blocking.maxCandidatesPerMention,
                    loaded.blocking.maxContextKeysPerMention,
                    bounds.maxKeysPerSubject,
                    bounds.maxKeyBytes,
                    bounds.maxInlineBlockIds,
                    loaded.configVersion,
                    before,
                    params.baseCommit,
                    jvm.javaVersion,
                    jvm.specificationVersion,
                    JvmFacts.unicodeOf(jvm.specificationVersion).get
                  )
                )
                Right(())
              }
          }
      }
    }

    private def occupied(): Boolean =
      Files.exists(runDir, LinkOption.NOFOLLOW_LINKS) &&
        Using.resource(Files.list(runDir)) {
          _.iterator.asScala.exists(_.getFileName.toString != JvmTmpDirName)
        }

    // ---- upstreams ------------------------------------------------------------------------------

    private def upstreamOf(role: CandidateRole): CandidateUpstreamRun =
      upstreams.find(_.role == role).get

    private def dirOf(u: CandidateUpstreamRun): HadoopPath = new HadoopPath(
      u.runDir.toAbsolutePath.normalize.toUri
    )

    private def openPlain(
        fs: FileSystem,
        u: CandidateUpstreamRun
    ): Either[PublicationRefused, UpstreamEvidence] =
      PublicationGate.openUpstream(
        fs,
        CandidateRole.upstreamRole(u.role).get,
        dirOf(u),
        u.runId,
        u.snapshot
      )

    private def openIdentifier(
        fs: FileSystem,
        u: CandidateUpstreamRun
    ): Either[PublicationRefused, IdentifierEvidence] =
      CandidateGate.openIdentifierEvidence(fs, dirOf(u), u.runId, u.snapshot)

    private def asUpstreamRun(u: CandidateUpstreamRun): UpstreamRun =
      UpstreamRun(CandidateRole.upstreamRole(u.role).get, u.runDir, u.runId, u.snapshot)

    // U1, before any write, in the order of 4F `22` §4: (1) every upstream through its gate; (2)
    // P4; (3) the binding check on every field except the policy; (4) bind; (5) the pre-scan,
    // with the DBLP label; (6) the binding check again, with the observed label. A label problem
    // in (5) is REFUSED UPSTREAM_REFUSED with the INTEGRITY reason in the detail (`24` A-3).
    private def bindUpstreams(fs: FileSystem): Step[Unit] = {
      val dblpRun = upstreamOf(CandidateRole.DblpExtract)
      val sourceRun = upstreamOf(CandidateRole.SourceNormalize)
      val identifierRun = upstreamOf(CandidateRole.Identifier)
      def refused(u: CandidateUpstreamRun)(r: PublicationRefused): Stop =
        refuse(
          Refusal.UpstreamRefused,
          s"${u.role.wire}: the upstream gate refused the run: ${r.reason.wire} ${r.detail}"
        )
      for {
        d <- openPlain(fs, dblpRun).left.map(refused(dblpRun))
        s <- openPlain(fs, sourceRun).left.map(refused(sourceRun))
        i <- openIdentifier(fs, identifierRun).left.map(refused(identifierRun))
        _ <-
          if (i.published.completion.rejectedRecords > 0L)
            Left(
              refuse(
                Refusal.IdentifierRejectsPresent,
                "the identifier run's completion has rejectedRecords " + i.published.completion.rejectedRecords +
                  " > 0 (P4): its rejected records emitted no observation"
              )
            )
          else Right(())
        _ <- {
          def unlabelled(records: Vector[UpstreamRecord]) = records.map(_.copy(policyVersion = ""))
          val expected = Vector(
            CandidateUpstreams.identifierRecord(asUpstreamRun(dblpRun), d, ""),
            CandidateUpstreams.identifierRecord(asUpstreamRun(sourceRun), s, "")
          )
          if (unlabelled(i.published.completion.upstreams) == expected) Right(())
          else
            Left(
              refuse(
                Refusal.UpstreamSetInconsistent,
                "the identifier run's recorded upstreams are not exactly the given DBLP and source runs, " +
                  "field by field"
              )
            )
        }
        _ = {
          bound = Bound((dblpRun, d), (sourceRun, s), (identifierRun, i))
          evidenceClass = Some(
            if (
              Vector(d.evidenceClass, s.evidenceClass, i.evidenceClass)
                .contains(EvidenceClass.Synthetic.wire)
            ) IdentifierEvidenceClass.Synthetic
            else IdentifierEvidenceClass.RealSampleDerived
          )
        }
        _ <- prescan(fs)
        _ <- {
          val expected = Vector(
            CandidateUpstreams.identifierRecord(
              asUpstreamRun(dblpRun),
              d,
              policyOf(CandidateRole.DblpExtract)
            ),
            CandidateUpstreams.identifierRecord(
              asUpstreamRun(sourceRun),
              s,
              policyOf(CandidateRole.SourceNormalize)
            )
          )
          if (i.published.completion.upstreams == expected) Right(())
          else
            Left(
              refuse(
                Refusal.UpstreamSetInconsistent,
                "the identifier run's recorded DBLP and source policy labels are not the labels " +
                  "this run observed: recorded " + i.published.completion.upstreams
                    .map(_.policyVersion)
                    .mkString(", ") + "; observed " + expected.map(_.policyVersion).mkString(", ")
              )
            )
        }
      } yield ()
    }

    private def prescan(fs: FileSystem): Step[Unit] = {
      val labels = new DblpLabelCollector
      val total = CandidateRole.values.toVector
        .flatMap(r => CandidateUpstreams.upstreamInputs(r, bound.outputs(r), None, label))
        .map(_.bytes)
        .sum
      if (total > bounds.maxInputBytes)
        Left(
          refuse(
            Refusal.InputLimitExceeded,
            s"the consumed upstream files hold $total bytes, above maxInputBytes ${bounds.maxInputBytes}"
          )
        )
      else {
        val raw = PublicationIo.raw(fs)
        scanned = CandidateRole.values.toVector.sortBy(_.wire).flatMap { role =>
          CandidateUpstreams.consumed(role, label).flatMap { case (job, named) =>
            val output = bound.outputs(role)(job)
            named.flatMap { o =>
              output.completion.files.filter(_.path.startsWith(o.directory + "/")).map { file =>
                val path = new HadoopPath(output.root, file.path)
                val visit =
                  if (role == CandidateRole.DblpExtract) labels.visitor(o, file.path) else None
                val (bytes, sha, lines, longest) =
                  IdentifierPipeline.scanLines(raw, path, bounds.maxRecordBytes, visit)
                if (bytes != file.bytes || sha != file.sha256)
                  throw new UpstreamChangedDuringScan(role.wire + " " + file.path)
                Scanned(role, job, o, path, bytes, sha, lines, longest)
              }
            }
          }
        }
        val records = scanned
          .filterNot(s => s.output == ExtractOutputs.Mentions || s.output == SourceOutputs.Mentions)
          .map(_.lines)
          .sum
        val longest = if (scanned.isEmpty) 0L else scanned.map(_.maxLineBytes).max
        if (records > bounds.maxInputRecords)
          Left(
            refuse(
              Refusal.RecordLimitExceeded,
              s"the upstream files hold $records records, above maxInputRecords ${bounds.maxInputRecords}"
            )
          )
        else if (longest > bounds.maxRecordBytes)
          Left(
            refuse(
              Refusal.UpstreamLineTooLarge,
              s"an upstream line holds $longest bytes, above maxRecordBytes ${bounds.maxRecordBytes}"
            )
          )
        else {
          val dblp = CandidateRole.DblpExtract.wire
          labels.decide(linesOf(CandidateRole.DblpExtract, ExtractOutputs.Works)) match {
            case DblpLabelDecision.NoWorks =>
              Left(
                refuse(
                  Refusal.UpstreamSetInvalid,
                  s"$dblp: the upstream has no works line, so no DBLP label can be observed"
                )
              )
            case DblpLabelDecision.Integrity(reason, detail) =>
              Left(
                refuse(
                  Refusal.UpstreamRefused,
                  s"$dblp: the pre-scan found ${IntegrityFailure.Kind} ${reason.wire}: $detail"
                )
              )
            case DblpLabelDecision.Observed(label) =>
              observedDblpPolicy = Some(label)
              Right(())
          }
        }
      }
    }

    private def linesOf(role: CandidateRole, output: NamedOutput): Long =
      scanned.filter(s => s.role == role && s.output == output).map(_.lines).sum

    // U2 and later: each upstream through its gate again, with the same texts as at U1.
    private def recheckUpstreams(fs: FileSystem, when: String): Step[Unit] = {
      def changed(role: CandidateRole, how: String): Stop =
        Stop(
          RunOutcome.Failed,
          s"$UpstreamChanged: ${role.wire} $how $when",
          reason = Some(UpstreamChanged)
        )
      def plain(pair: (CandidateUpstreamRun, UpstreamEvidence)): Step[Unit] =
        openPlain(fs, pair._1) match {
          case Left(r) =>
            Left(changed(pair._1.role, "was refused by its gate (" + r.reason.wire + ")"))
          case Right(e) =>
            val same = e.runCompletionSha256 == pair._2.runCompletionSha256 &&
              e.output.completionSha256 == pair._2.output.completionSha256 &&
              e.runOutcomeSha256 == pair._2.runOutcomeSha256 && e.evidenceClass == pair._2.evidenceClass
            if (same) Right(()) else Left(changed(pair._1.role, "differs from what the run read"))
        }
      for {
        _ <- plain(bound.dblp)
        _ <- plain(bound.source)
        _ <- openIdentifier(fs, bound.identifier._1) match {
          case Left(r) =>
            Left(
              changed(CandidateRole.Identifier, "was refused by its gate (" + r.reason.wire + ")")
            )
          case Right(e) =>
            val was = bound.identifier._2
            val same = e.published.completionSha256 == was.published.completionSha256 &&
              e.jobCompletionSha256s == was.jobCompletionSha256s && e.runOutcomeSha256 == was.runOutcomeSha256 &&
              e.evidenceClass == was.evidenceClass
            if (same) Right(())
            else Left(changed(CandidateRole.Identifier, "differs from what the run read"))
        }
      } yield ()
    }

    // ---- jobs -----------------------------------------------------------------------------------

    private def bounded[A](what: String, deadlineNanos: Long, onTimeout: () => Option[Stop])(
        body: => A
    ): Step[A] = {
      val task = new FutureTask[A](() => body)
      val thread = new Thread(task, "scholarchain-candidate-bounded-" + what)
      thread.setDaemon(true)
      thread.start()
      try Right(task.get(Math.max(0L, deadlineNanos - System.nanoTime), TimeUnit.NANOSECONDS))
      catch {
        case _: TimeoutException =>
          onTimeout() match {
            case Some(stop) => Left(stop)
            case None       =>
              thread.interrupt()
              noteKill(KillState.KillUnconfirmed)
              Left(
                Stop(
                  RunOutcome.TimedOutKillUnconfirmed,
                  what + " passed the deadline, and it cannot be shown to have stopped"
                )
              )
          }
        case e: ExecutionException =>
          Left(fail(what + " failed: " + e.getCause.getClass.getSimpleName))
      }
    }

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

    private def timedOut(): RunOutcome =
      if (killStates.lastOption.contains(KillState.KillAcknowledged)) RunOutcome.TimedOut
      else RunOutcome.TimedOutKillUnconfirmed

    private def awaitJob(control: JobControl, job: String, deadlineNanos: Long): Step[Unit] = {
      var result: Option[Step[Unit]] = None
      while (result.isEmpty) {
        if (control.isComplete) result = Some(Right(()))
        else if (watchdog.breached) {
          requestKill(control)
          result = Some(
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$job: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          )
        } else if (System.nanoTime - deadlineNanos >= 0L) {
          requestKill(control)
          result = Some(Left(Stop(timedOut(), s"$job passed its deadline ${bounds.deadline}")))
        } else Thread.sleep(PollInterval.toMillis)
      }
      result.get
    }

    private def signalsDir(job: String): HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, job), PublicationLayout.SignalsDirName)

    // INTEGRITY takes precedence over a bound signal.
    private def failedJob(hadoopJob: Job, job: String, state: String): Stop =
      CandidateFailureClassifier.classify(
        TaskSignal.read(hadoopJob.getConfiguration, signalsDir(job))
      ) match {
        case CandidateFailureClassifier.Integrity(reason, signal) =>
          Stop(RunOutcome.Failed, signal.kind + " " + signal.detail, reason = Some(reason.wire))
        case CandidateFailureClassifier.Bound(signal) =>
          Stop(
            RunOutcome.BoundExceeded,
            signal.kind + ": " + signal.detail,
            bound = Some(signal.kind)
          )
        case CandidateFailureClassifier.Other(signal) => fail(signal.kind + ": " + signal.detail)
        case CandidateFailureClassifier.NoSignal      => fail(s"$job ended in state $state")
      }

    private def runJob(job: String, hadoopJob: Job, deadlineNanos: Long): Step[JobReport] = {
      val control = seams.control(hadoopJob)
      val guard = new SubmissionGuard
      val submitted = bounded(
        "submission of " + job,
        deadlineNanos,
        () =>
          if (guard.abandon()) None
          else {
            requestKill(control)
            Some(Stop(timedOut(), s"submission of $job returned at its deadline, and was killed"))
          }
      ) {
        control.submit()
        if (!guard.submitted()) control.kill()
      }
      val finished = submitted.flatMap(_ => awaitJob(control, job, deadlineNanos))
      val report = JobReport(job, control.jobId, control.finalState, control.counters)
      if (guard.wasSubmitted) reports = reports :+ report
      finished.flatMap { _ =>
        if (!control.succeeded) Left(failedJob(hadoopJob, job, report.finalState))
        else {
          watchdog.sample()
          if (watchdog.breached)
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$job: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          else Right(report)
        }
      }
    }

    private def newJob(job: String): Job = {
      val hadoopJob = Job.getInstance(LocalJobConfig.forRun(runDir), job)
      LocalJobConfig.applyCommon(hadoopJob, params.reducers)
      hadoopJob.setPartitionerClass(classOf[CandidateScopePartitioner])
      FileOutputFormat.setOutputPath(hadoopJob, PublicationLayout.outputOf(hadoopRunDir, job))
      val conf = hadoopJob.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir(job).toString)
      conf.setLong("mapreduce.input.fileinputformat.split.maxsize", params.splitBytes)
      // D4: the three configuration values, run-scoped.
      conf.setInt(CandidateJobKeys.MaxBlockSize, config.blocking.maxBlockSize)
      conf.setInt(CandidateJobKeys.MaxCandidatesPerMention, config.blocking.maxCandidatesPerMention)
      conf.setInt(
        CandidateJobKeys.MaxContextKeysPerMention,
        config.blocking.maxContextKeysPerMention
      )
      conf.setInt(CandidateJobKeys.MaxKeysPerSubject, bounds.maxKeysPerSubject)
      conf.setInt(CandidateJobKeys.MaxKeyBytes, bounds.maxKeyBytes)
      conf.setLong(CandidateJobKeys.MaxGroupBytes, bounds.maxGroupBytes)
      conf.setLong(CandidateJobKeys.MaxSummaryBytes, bounds.maxSummaryBytes)
      conf.setLong(CandidateJobKeys.MaxBlockBytes, bounds.maxBlockBytes)
      conf.setInt(CandidateJobKeys.MaxInlineBlockIds, bounds.maxInlineBlockIds)
      conf.setLong(CandidateJobKeys.MaxCandidateLineBytes, bounds.maxCandidateLineBytes)
      conf.setLong(CandidateJobKeys.MaxLinkLineBytes, bounds.maxLinkLineBytes)
      conf.setLong(CandidateJobKeys.MaxPairsPerTask, bounds.maxPairsPerTask)
      conf.setInt(CandidateJobKeys.SideInputCount, 0)
      conf.set(CandidateJobKeys.BlockingPolicyVersion, label.blocking)
      upstreams.foreach { u =>
        conf.set(CandidateJobKeys.runIdKey(u.role), u.runId.value)
        conf.set(CandidateJobKeys.snapshotKey(u.role), u.snapshot)
        conf.set(CandidateJobKeys.policyKey(u.role), policyOf(u.role))
      }
      hadoopJob
    }

    private def addInputs(
        hadoopJob: Job,
        inputs: Vector[(HadoopPath, Class[? <: Mapper[?, ?, ?, ?]])]
    ): Unit =
      if (inputs.isEmpty) {
        hadoopJob.setInputFormatClass(classOf[PublishedLinesInputFormat])
        hadoopJob.setMapperClass(classOf[AttachObservationMapper])
      } else
        inputs.foreach { case (path, mapper) =>
          MultipleInputs.addInputPath(hadoopJob, path, classOf[PublishedLinesInputFormat], mapper)
        }

    private def scannedPaths(role: CandidateRole, output: NamedOutput): Vector[HadoopPath] =
      scanned.filter(s => s.role == role && s.output == output).map(_.path)

    private def attachJob(): Job = {
      val j = newJob(CandidateJobNames.Attach)
      addInputs(
        j,
        scannedPaths(CandidateRole.Identifier, IdentifierOutputs.Observations)
          .map(_ -> classOf[AttachObservationMapper]) ++
          scannedPaths(CandidateRole.Identifier, IdentifierOutputs.Groups)
            .map(_ -> classOf[AttachGroupMapper]) ++
          scannedPaths(CandidateRole.Identifier, IdentifierOutputs.Conflicts).map(
            _ -> classOf[AttachConflictMapper]
          )
      )
      j.setReducerClass(classOf[AttachReducer])
      LocalJobConfig.addNamedOutputs(j, CandidateSubjectOutputs.Attach)
      j
    }

    private def subjectsJob(attach: PublishedOutput): Job = {
      val j = newJob(CandidateJobNames.Subjects)
      addInputs(
        j,
        scannedPaths(CandidateRole.DblpExtract, ExtractOutputs.Works)
          .map(_ -> classOf[DblpWorkSubjectMapper]) ++
          scannedPaths(CandidateRole.SourceNormalize, SourceOutputs.Works)
            .map(_ -> classOf[SourceWorkSubjectMapper]) ++
          attach
            .paths(CandidateSubjectOutputs.Attachments)
            .map(_ -> classOf[AttachmentSubjectMapper]) ++
          scannedPaths(CandidateRole.Identifier, IdentifierOutputs.Conflicts).map(
            _ -> classOf[ConflictSubjectMapper]
          ) ++
          (if (!label.isV2) Vector.empty
           else
             scannedPaths(CandidateRole.SourceNormalize, SourceOutputs.Associations)
               .map(_ -> classOf[AssociationSubjectMapper]))
      )
      j.setReducerClass(classOf[SubjectReducer])
      if (label.isV2)
        CandidateJobKeys.setVenueInputs(
          j.getConfiguration,
          venueInputs.map(s => (s.role, s.path.toString, s.sha256))
        )
      LocalJobConfig.addNamedOutputs(j, CandidateSubjectOutputs.Summary)
      j
    }

    // `blocking-key-v2` only (H3): the J01 and J02 `venues` files, as J05s's side inputs.
    private def venueInputs: Vector[Scanned] =
      scanned.filter(s =>
        (s.role == CandidateRole.DblpExtract && s.output == ExtractOutputs.Venues) ||
          (s.role == CandidateRole.SourceNormalize && s.output == SourceOutputs.Venues)
      )

    // Before J05s under `blocking-key-v2`: every reducer holds the venue names of both upstreams,
    // so their files are bounded by maxSideInputBytes (BOUND_EXCEEDED MAX_SIDE_INPUT_BYTES).
    private def venueBounds(): Step[Unit] = {
      val bytes = venueInputs.map(_.bytes).sum
      if (bytes > bounds.maxSideInputBytes)
        Left(
          exceeded(
            CandidateBoundKind.SideInputBytes,
            s"the venue files J05s holds have $bytes bytes, above maxSideInputBytes ${bounds.maxSideInputBytes}"
          )
        )
      else Right(())
    }

    private def levelJob(
        level: Int,
        subjects: PublishedOutput,
        below: Option[PublishedOutput]
    ): Job = {
      val j = newJob(CandidateJobNames.level(level))
      addInputs(
        j,
        subjects.paths(CandidateSubjectOutputs.Subjects).map(_ -> classOf[BlockKeyMapper])
      )
      j.setReducerClass(classOf[BlockKeyReducer])
      val conf = j.getConfiguration
      conf.setInt(CandidateJobKeys.Level, level)
      below.foreach { out =>
        val files = out.completion.files
          .filter(_.path.startsWith(CandidateBlockOutputs.OversizeKeys.directory + "/"))
          .map(f => (new HadoopPath(out.root, f.path).toString, f.sha256))
        CandidateJobKeys.setSideInputs(conf, files)
      }
      LocalJobConfig.addNamedOutputs(j, CandidateBlockOutputs.All)
      j
    }

    private def joinJob(levels: Vector[PublishedOutput]): Job = {
      val j = newJob(CandidateJobNames.Join)
      addInputs(
        j,
        levels.flatMap(_.paths(CandidateBlockOutputs.BlockInput)).map(_ -> classOf[PairMapper])
      )
      j.setReducerClass(classOf[PairReducer])
      LocalJobConfig.addNamedOutputs(j, CandidateJoinOutputs.Join)
      j
    }

    private def capJob(
        join: PublishedOutput,
        subjects: PublishedOutput,
        overflow: InputDigest
    ): Job = {
      val j = newJob(CandidateJobNames.Cap)
      addInputs(
        j,
        join.paths(CandidateJoinOutputs.CandidatesStaged).map(_ -> classOf[CapCandidateMapper]) ++
          join.paths(CandidateJoinOutputs.LinksStaged).map(_ -> classOf[CapLinkMapper]) ++
          subjects.paths(CandidateSubjectOutputs.Subjects).map(_ -> classOf[CapSubjectMapper])
      )
      j.setReducerClass(classOf[CapReducer])
      CandidateJobKeys.setSideInputs(
        j.getConfiguration,
        Vector((CandidatePublicationLayout.overflowSet(hadoopRunDir).toString, overflow.sha256))
      )
      LocalJobConfig.addNamedOutputs(j, CandidateJoinOutputs.Cap)
      j
    }

    // ---- output facts, read before a job is published ------------------------------------------

    private def outputFiles(fs: FileSystem, job: String, named: NamedOutput): Vector[HadoopPath] = {
      val root = new HadoopPath(PublicationLayout.outputOf(hadoopRunDir, job), named.directory)
      val raw = PublicationIo.raw(fs)
      if (!raw.exists(root)) Vector.empty
      else
        PublicationIo
          .filesBelow(raw, root)
          .filter(_.startsWith("part-"))
          .map(n => new HadoopPath(root, n))
    }

    private def lines(fs: FileSystem, job: String, named: NamedOutput): Long =
      outputFiles(fs, job, named)
        .map(p => SourcePublicationIo.sha256AndLines(PublicationIo.raw(fs), p)._2)
        .sum

    private def eachLine(fs: FileSystem, job: String, named: NamedOutput)(
        handle: String => Unit
    ): Unit =
      outputFiles(fs, job, named).foreach(p =>
        PublicationIo.forEachLine(PublicationIo.raw(fs), p)(handle)
      )

    private def numberField(fields: Map[String, WireValue], name: String): Long =
      fields.get(name).collect { case WireValue.WNumber(v) => v.toLong }.getOrElse(0L)

    private def objectOf(line: String): Map[String, WireValue] =
      WireJson
        .parse(line)
        .toOption
        .collect { case WireValue.WObject(f) => f.toMap }
        .getOrElse(Map.empty)

    private def readLevelStats(fs: FileSystem, job: String): LevelStats = {
      var s = LevelStats(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L)
      eachLine(fs, job, CandidateBlockOutputs.Stats) { line =>
        val f = objectOf(line)
        val members = numberField(f, "memberCount")
        val dblp = numberField(f, "dblp")
        val openAlex = numberField(f, "openAlex")
        val mixed = f.get("blockInput").contains(WireValue.WBool(true))
        val rekeyed =
          f.get("disposition").contains(WireValue.WString(BlockDisposition.OversizeRekeyed.wire))
        s = s.copy(
          blocks = s.blocks + 1L,
          members = Math.addExact(s.members, members),
          rekeyedMembers = s.rekeyedMembers + (if (rekeyed) members else 0L),
          largest = Math.max(s.largest, members),
          pairs = Math.addExact(s.pairs, numberField(f, "pairs")),
          withinSourceMixed =
            s.withinSourceMixed + (if (mixed) numberField(f, "withinSourcePairs") else 0L),
          withinSourceAll = Math.addExact(s.withinSourceAll, numberField(f, "withinSourcePairs")),
          fragmentBytes =
            if (!mixed) s.fragmentBytes
            else
              Math.addExact(
                s.fragmentBytes,
                Math.addExact(
                  Math.addExact(
                    Math.multiplyExact(openAlex, numberField(f, "dblpBytes")),
                    Math.multiplyExact(dblp, numberField(f, "openAlexBytes"))
                  ),
                  Math.multiplyExact(
                    Math.multiplyExact(dblp, openAlex),
                    CandidateBounds.FragmentOverheadBytes
                  )
                )
              ),
          blockInputs = s.blockInputs + (if (mixed) 1L else 0L)
        )
      }
      s
    }

    private def checked(checks: Vector[CandidateInvariants.Check]): Step[Unit] =
      CandidateInvariants.firstFailure(checks) match {
        case None    => Right(())
        case Some(c) =>
          Left(
            integrity(
              CandidateIntegrityReason.InvariantMismatch,
              s"${c.name}: expected ${c.expected}, found ${c.actual}"
            )
          )
      }

    private def publish(
        fs: FileSystem,
        job: String,
        published: Map[String, PublishedOutput],
        overflow: => InputDigest
    ): Step[PublishedOutput] = {
      val output = PublicationLayout.outputOf(hadoopRunDir, job)
      val inputs = CandidateUpstreams.jobInputs(job, bound.outputs, published, overflow, label)
      PublicationWriter.writeJobCompletion(fs, output, job, params.runId, params.snapshot, inputs)
      PublicationGate
        .openJob(fs, output, job, params.runId, params.snapshot)
        .left
        .map(refused => fail(s"$job did not pass the gate: ${refused.reason.wire}"))
    }

    private def timed[A](body: Long => Step[A]): Step[A] = body(
      System.nanoTime + bounds.deadline.toNanos
    )

    /** Runs one job: build, customize, submit under its deadline, check its invariants, the
      * `afterJob` seam, the upstreams again, then publish it.
      */
    private def stage(
        fs: FileSystem,
        job: String,
        build: => Job,
        published: Map[String, PublishedOutput],
        invariants: JobReport => Step[Unit],
        overflow: => InputDigest = null
    ): Step[(PublishedOutput, JobReport)] =
      timed { deadline =>
        val hadoopJob = build
        seams.customize(job, hadoopJob)
        try
          for {
            report <- runJob(job, hadoopJob, deadline)
            _ <- invariants(report)
            _ = seams.afterJob(job, runDir)
            _ <- recheckUpstreams(fs, "after " + job)
            out <- publish(fs, job, published, overflow)
          } yield (out, report)
        finally hadoopJob.close()
      }

    private def identifierFacts: Map[String, Long] = {
      val c = bound.identifier._2.published.completion
      Map(
        "identifier.observations" -> c.observations,
        "identifier.groups" -> c.groups,
        "identifier.conflicts" -> c.conflicts
      )
    }

    private def counters(report: JobReport): CandidateInvariants.Counters = report.counter

    private def runAttach(fs: FileSystem): Step[(PublishedOutput, JobReport)] =
      stage(
        fs,
        CandidateJobNames.Attach,
        attachJob(),
        Map.empty,
        r =>
          checked(
            CandidateInvariants.attach(
              counters(r),
              identifierFacts + ("attachments.lines" -> lines(
                fs,
                CandidateJobNames.Attach,
                CandidateSubjectOutputs.Attachments
              ))
            )
          )
      )

    private def checkBindingStream(fs: FileSystem): Step[Unit] = {
      var problem: Option[String] = None
      outputFiles(fs, CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects).foreach { p =>
        val stream = new CandidateBinding.StreamCheck
        PublicationIo.forEachLine(PublicationIo.raw(fs), p) { line =>
          if (problem.isEmpty)
            scholarchain.domain.CandidateSides.read(line) match {
              case Left(errors) =>
                problem = Some("a side does not decode: " + CandidateTask.first(errors))
              case Right(side) =>
                problem = CandidateTask
                  .labelProblem(side, label)
                  .map("a side " + _)
                  .orElse(stream.add(side))
            }
        }
        if (problem.isEmpty) problem = stream.finish()
      }
      problem.fold[Step[Unit]](Right(()))(p =>
        Left(integrity(CandidateIntegrityReason.SideBindingMismatch, p))
      )
    }

    private def sideFacts(subjects: JobReport): Map[String, Long] = {
      val c = subjects.counter
      Map(
        "sides" -> (c(CandidateCounters.SidesWork) + c(CandidateCounters.SidesMention)),
        "sides.work" -> c(CandidateCounters.SidesWork),
        "sides.mention" -> c(CandidateCounters.SidesMention)
      )
    }

    private def runSubjects(
        fs: FileSystem,
        attach: (PublishedOutput, JobReport)
    ): Step[(PublishedOutput, JobReport)] =
      venueBounds().flatMap(_ => stageSubjects(fs, attach))

    private def stageSubjects(
        fs: FileSystem,
        attach: (PublishedOutput, JobReport)
    ): Step[(PublishedOutput, JobReport)] =
      stage(
        fs,
        CandidateJobNames.Subjects,
        subjectsJob(attach._1),
        Map(CandidateJobNames.Attach -> attach._1),
        r =>
          for {
            _ <- checked(
              CandidateInvariants.subjects(
                counters(r),
                identifierFacts ++ Map(
                  "source.associations" -> linesOf(
                    CandidateRole.SourceNormalize,
                    SourceOutputs.Associations
                  ),
                  "attach.accepted" -> attach._2.counter(CandidateCounters.Accepted),
                  "attach.skippedS" -> attach._2.counter(CandidateCounters.SkippedConflictsS),
                  "dblp.works" -> linesOf(CandidateRole.DblpExtract, ExtractOutputs.Works),
                  "source.works" -> linesOf(CandidateRole.SourceNormalize, SourceOutputs.Works),
                  "dblp.mentions" -> linesOf(CandidateRole.DblpExtract, ExtractOutputs.Mentions),
                  "source.mentions" -> linesOf(
                    CandidateRole.SourceNormalize,
                    SourceOutputs.Mentions
                  ),
                  "subjects.lines" -> lines(
                    fs,
                    CandidateJobNames.Subjects,
                    CandidateSubjectOutputs.Subjects
                  )
                ),
                label
              )
            )
            _ <- checkBindingStream(fs)
          } yield ()
      )

    // Before L(i+1) or J06a: the previous level's oversize keys and side-input bytes.
    private def sideInputBounds(level: Int, out: PublishedOutput, fs: FileSystem): Step[Unit] = {
      val files = out.completion.files.filter(
        _.path.startsWith(CandidateBlockOutputs.OversizeKeys.directory + "/")
      )
      val keys = files
        .map(f =>
          SourcePublicationIo
            .sha256AndLines(PublicationIo.raw(fs), new HadoopPath(out.root, f.path))
            ._2
        )
        .sum
      val bytes = files.map(_.bytes).sum
      if (keys > bounds.maxOversizeKeys)
        Left(
          exceeded(
            CandidateBoundKind.OversizeKeys,
            s"level $level has $keys oversize keys, above maxOversizeKeys ${bounds.maxOversizeKeys}"
          )
        )
      else if (bytes > bounds.maxSideInputBytes)
        Left(
          exceeded(
            CandidateBoundKind.SideInputBytes,
            s"level $level's oversize keys hold $bytes bytes, above maxSideInputBytes ${bounds.maxSideInputBytes}"
          )
        )
      else Right(())
    }

    private def runLevel(
        fs: FileSystem,
        level: Int,
        subjects: (PublishedOutput, JobReport),
        below: Option[PublishedOutput],
        published: Map[String, PublishedOutput]
    ): Step[(PublishedOutput, JobReport)] = {
      val job = CandidateJobNames.level(level)
      for {
        result <- stage(
          fs,
          job,
          levelJob(level, subjects._1, below),
          published,
          r => {
            val stats = readLevelStats(fs, job)
            levelStats = levelStats :+ stats
            checked(
              CandidateInvariants.level(
                level,
                counters(r),
                sideFacts(subjects._2) ++ Map(
                  "level.members" -> stats.members,
                  "level.coverage" -> lines(fs, job, CandidateBlockOutputs.Coverage),
                  "level.blocks" -> lines(fs, job, CandidateBlockOutputs.Blocks),
                  "level.stats" -> stats.blocks,
                  "level.oversizeKeys" -> lines(fs, job, CandidateBlockOutputs.OversizeKeys),
                  "below.rekeyedMembers" -> (if (level == 0) 0L
                                             else levelStats(level - 1).rekeyedMembers)
                ),
                label
              )
            )
          }
        )
        _ <- sideInputBounds(level, result._1, fs)
      } yield result
    }

    // Before J06a: the exact pair total and the byte projection (12 §5.2 item 4, 14 A-12).
    private def projection(): Step[Unit] =
      try {
        val pairs = levelStats.map(_.pairs).foldLeft(0L)(Math.addExact)
        val fragments =
          Math.multiplyExact(2L, levelStats.map(_.fragmentBytes).foldLeft(0L)(Math.addExact))
        val perPair = Math.multiplyExact(4L, bounds.maxCandidateLineBytes)
        val links = Math.multiplyExact(Math.multiplyExact(pairs, bounds.maxLinkLineBytes), 3L)
        val projected =
          Math.addExact(Math.addExact(fragments, Math.multiplyExact(pairs, perPair)), links)
        val remaining = bounds.maxWorkDirBytes - watchdog.sample()
        if (pairs > bounds.maxPairsTotal)
          Left(
            exceeded(
              CandidateBoundKind.PairsTotal,
              s"the EXPANDED cross-source blocks hold $pairs pairs, above maxPairsTotal ${bounds.maxPairsTotal}"
            )
          )
        else if (projected > remaining)
          Left(
            exceeded(
              CandidateBoundKind.Projection,
              s"J06a and J06b are projected to write $projected bytes, and $remaining remain under maxWorkDirBytes"
            )
          )
        else Right(())
      } catch {
        case _: ArithmeticException =>
          Left(
            exceeded(
              CandidateBoundKind.PairsTotal,
              "the pair count or its projection overflows a Long"
            )
          )
      }

    private def runJoin(
        fs: FileSystem,
        levels: Vector[PublishedOutput],
        published: Map[String, PublishedOutput]
    ): Step[(PublishedOutput, JobReport)] =
      for {
        _ <- projection()
        result <- stage(
          fs,
          CandidateJobNames.Join,
          joinJob(levels),
          published,
          r => {
            var fanoutSum = 0L
            eachLine(fs, CandidateJobNames.Join, CandidateJoinOutputs.Fanout) { line =>
              fanoutSum += FanoutCodec.parse(line).map(_.partners).getOrElse(-1L)
            }
            eachLine(fs, CandidateJobNames.Join, CandidateJoinOutputs.Stats) { line =>
              val f = objectOf(line)
              maxCandidateLine = Math.max(maxCandidateLine, numberField(f, "lineBytes"))
              maxStagedLink = Math.max(maxStagedLink, numberField(f, "maxStagedLinkLineBytes"))
            }
            checked(
              CandidateInvariants.join(
                counters(r),
                Map(
                  "blockInput.lines" -> levelStats.map(_.blockInputs).sum,
                  "pairs.total" -> levelStats.map(_.pairs).sum,
                  "staged.lines" -> lines(
                    fs,
                    CandidateJobNames.Join,
                    CandidateJoinOutputs.CandidatesStaged
                  ),
                  "fanout.sum" -> fanoutSum,
                  "fanout.lines" -> lines(fs, CandidateJobNames.Join, CandidateJoinOutputs.Fanout),
                  "linksStaged.lines" -> lines(
                    fs,
                    CandidateJobNames.Join,
                    CandidateJoinOutputs.LinksStaged
                  ),
                  "withinSource.mixed" -> levelStats.map(_.withinSourceMixed).sum
                )
              )
            )
          }
        )
      } yield result

    // Before J06b: the overflow set from J06a's fanout, as a hash-checked side input (12 §5.2).
    private def overflowSet(fs: FileSystem, join: PublishedOutput): Step[(InputDigest, Long)] = {
      val cap = config.blocking.maxCandidatesPerMention
      val over = Vector.newBuilder[(String, Long)]
      var n = 0L
      var stop: Option[Stop] = None
      join.paths(CandidateJoinOutputs.Fanout).foreach { p =>
        PublicationIo.forEachLine(PublicationIo.raw(fs), p) { line =>
          FanoutCodec.parse(line) match {
            case Some(f) if f.kind == SourceSubjectKind.Mention && f.partners > cap =>
              n += 1L
              if (n <= bounds.maxOverflowSubjects) over += ((f.subjectId, f.partners))
            case Some(_) => ()
            case None    =>
              stop = Some(
                integrity(CandidateIntegrityReason.SchemaFailure, "a fanout line does not read")
              )
          }
        }
      }
      stop.map(Left(_)).getOrElse {
        if (n > bounds.maxOverflowSubjects)
          Left(
            exceeded(
              CandidateBoundKind.OverflowSubjects,
              s"$n mentions are above the cap, above maxOverflowSubjects ${bounds.maxOverflowSubjects}"
            )
          )
        else {
          val text = over
            .result()
            .sortBy(_._1)(scholarchain.domain.UnsignedUtf8.ordering)
            .map { case (id, partners) =>
              OverflowSubjectCodec.render(id, partners) + "\n"
            }
            .mkString
          val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
          if (bytes.length.toLong > bounds.maxSideInputBytes)
            Left(
              exceeded(
                CandidateBoundKind.SideInputBytes,
                s"the overflow set holds ${bytes.length} bytes, above maxSideInputBytes ${bounds.maxSideInputBytes}"
              )
            )
          else {
            val target = CandidatePublicationLayout.overflowSet(hadoopRunDir)
            val raw = PublicationIo.raw(fs)
            raw.mkdirs(target.getParent)
            val stream = raw.create(target, false)
            try stream.write(bytes)
            finally stream.close()
            Right(
              (
                InputDigest(
                  CandidatePublicationLayout.OverflowSetInput,
                  bytes.length.toLong,
                  "sha256:" + IdHash.hex(IdHash.sha256(bytes))
                ),
                n
              )
            )
          }
        }
      }
    }

    private def runCap(
        fs: FileSystem,
        join: (PublishedOutput, JobReport),
        subjects: (PublishedOutput, JobReport),
        published: Map[String, PublishedOutput]
    ): Step[(PublishedOutput, JobReport)] =
      for {
        set <- overflowSet(fs, join._1)
        result <- stage(
          fs,
          CandidateJobNames.Cap,
          capJob(join._1, subjects._1, set._1),
          published,
          r =>
            checked(
              CandidateInvariants.cap(
                counters(r),
                sideFacts(subjects._2) ++ Map(
                  "join.emitted" -> join._2.counter(CandidateCounters.EmittedPair),
                  "join.stagedLinks" -> join._2.counter(CandidateCounters.StagedLinks),
                  "candidates.lines" -> lines(
                    fs,
                    CandidateJobNames.Cap,
                    CandidateJoinOutputs.Candidates
                  ),
                  "links.lines" -> lines(fs, CandidateJobNames.Cap, CandidateJoinOutputs.Links),
                  "overflow.lines" -> lines(
                    fs,
                    CandidateJobNames.Cap,
                    CandidateJoinOutputs.Overflow
                  ),
                  "overflowSet.size" -> set._2
                )
              )
            ),
          set._1
        )
      } yield {
        val c = result._2.counter
        coverageReport = Some(
          CandidateCoverageReport(
            join._2.counter(CandidateCounters.EmittedPair),
            c(CandidateCounters.Kept),
            c(CandidateCounters.WithheldPair),
            join._2.counter(CandidateCounters.StagedLinks),
            c(CandidateCounters.PublishedLinks),
            c(CandidateCounters.WithheldLink),
            c(CandidateCounters.CandidateOverflow),
            c(CandidateCounters.PartnersWithWithheld),
            c(CandidateCounters.CapSubjectsIn),
            c(CandidateCounters.SubjectsWithCandidate),
            for {
              reason <- CandidateCounters.WithoutCandidateReasons
              kind <- CandidateCounters.CandidateKinds
            } yield (reason, kind.wire, c(CandidateCounters.withoutCandidate(reason, kind)))
          )
        )
        result
      }

    // ---- finalization: the accepted protocol, re-proved for this run --------------------------

    private def finalizeRun(fs: FileSystem, published: Map[String, PublishedOutput]): Step[Unit] = {
      def total(named: NamedOutput, jobs: Vector[String]): Long =
        jobs.map(j => lines(fs, j, named)).sum
      val completion = CandidateRunCompletion(
        params.runId.value,
        params.snapshot,
        CandidateJobNames.All.map(j => j -> published(j).completionSha256),
        bound.records(policyOf),
        recorded.get,
        label.blocking,
        label.features,
        total(CandidateBlockOutputs.Blocks, CandidateJobNames.Levels),
        total(CandidateBlockOutputs.Coverage, CandidateJobNames.Levels),
        lines(fs, CandidateJobNames.Cap, CandidateJoinOutputs.Candidates),
        lines(fs, CandidateJobNames.Cap, CandidateJoinOutputs.Links),
        lines(fs, CandidateJobNames.Cap, CandidateJoinOutputs.Overflow),
        0L,
        bound.identifier._2.published.completion.rejectedRecords
      )
      val staged = CandidatePublicationWriter.stage(fs, hadoopRunDir, completion)
      stagedCompletion = Some(staged)
      completionState = StagedState
      seams.beforeFinalSample(runDir)
      watchdog.stop()
      val sampled = watchdog.sample()
      if (watchdog.breached)
        Left(
          Stop(
            RunOutcome.BoundExceeded,
            s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} before the commit, at " +
              s"${watchdog.peakBytes} bytes; the candidate run completion was not committed and stays staged at $staged"
          )
        )
      else {
        val (text, length) = successOutcome(sampled)
        if (sampled + length > bounds.maxWorkDirBytes)
          Left(
            Stop(
              RunOutcome.BoundExceeded,
              s"the work directory holds $sampled bytes, and the outcome file's $length bytes would pass " +
                s"maxWorkDirBytes ${bounds.maxWorkDirBytes}; the candidate run completion was not committed and " +
                s"stays staged at $staged"
            )
          )
        else {
          CandidatePublicationWriter.commit(fs, hadoopRunDir)
          completionState = CommittedState
          pendingOutcome = Some((text, sampled + length))
          seams.afterCommit(runDir)
          CandidateGate
            .openCandidateInRun(fs, hadoopRunDir, params.runId, params.snapshot)
            .left
            .map(refused =>
              fail(
                "the finished run did not pass the candidate check: " + refused.reason.wire + " " + refused.detail
              )
            )
            .map(_ => ())
        }
      }
    }

    private def successOutcome(sampled: Long): (String, Long) = {
      val ended = Instant.now()
      var length = 0L
      var text = ""
      var stable = false
      var rounds = 0
      while (!stable && rounds < 16) {
        val peak = Math.max(watchdog.peakBytes, sampled + length)
        text = WireJson.render(outcomeTree(None, true, CommittedState, peak, ended)) + "\n"
        val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length.toLong
        stable = bytes == length
        length = bytes
        rounds += 1
      }
      (text, length)
    }

    private def pipeline(fs: FileSystem): Step[Unit] =
      for {
        attach <- runAttach(fs)
        subjects <- runSubjects(fs, attach)
        base = Map(CandidateJobNames.Attach -> attach._1, CandidateJobNames.Subjects -> subjects._1)
        l0 <- runLevel(fs, 0, subjects, None, base)
        l1 <- runLevel(fs, 1, subjects, Some(l0._1), base + (CandidateJobNames.Level0 -> l0._1))
        withL1 = base ++ Map(CandidateJobNames.Level0 -> l0._1, CandidateJobNames.Level1 -> l1._1)
        l2 <- runLevel(fs, 2, subjects, Some(l1._1), withL1)
        withLevels = withL1 + (CandidateJobNames.Level2 -> l2._1)
        join <- runJoin(fs, Vector(l0._1, l1._1, l2._1), withLevels)
        withJoin = withLevels + (CandidateJobNames.Join -> join._1)
        cap <- runCap(fs, join, subjects, withJoin)
        all = withJoin + (CandidateJobNames.Cap -> cap._1)
        _ = seams.beforeStage(runDir)
        _ <- recheckUpstreams(fs, "before the commit")
        _ <- finalizeRun(fs, all)
      } yield ()

    // ---- manifests ------------------------------------------------------------------------------

    private def parameters: WireValue =
      Enc.obj(
        (CandidateBounds.named(bounds).map { case (n, v) => n -> Enc.long(v) } ++ Vector(
          "splitBytes" -> Enc.long(params.splitBytes),
          "reducers" -> Enc.int(params.reducers),
          "fragmentOverheadBytes" -> Enc.long(CandidateBounds.FragmentOverheadBytes)
        ))*
      )

    private def upstreamTree(u: CandidateUpstreamRecord): WireValue = {
      val base = CandidateRunCompletionCodec.upstreamTree(u) match {
        case WireValue.WObject(fields) => fields
        case _                         => Vector.empty
      }
      WireValue.WObject(
        base :+ ("files" -> Enc.array(scanned.filter(_.role == u.role))(s =>
          Enc.obj(
            "job" -> Enc.str(s.job),
            "output" -> Enc.str(s.output.directory),
            "path" -> Enc.str(s.path.toUri.getPath),
            "bytes" -> Enc.long(s.bytes),
            "sha256" -> Enc.str(s.sha256),
            "lines" -> Enc.long(s.lines),
            "maxLineBytes" -> Enc.long(s.maxLineBytes)
          )
        ))
      )
    }

    private def writeManifest(fs: FileSystem): Unit = {
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, RunManifestFile),
        WireJson.render(
          Enc.obj(
            "schemaVersion" -> Enc.str(ManifestSchemaVersion),
            "runId" -> Enc.str(params.runId.value),
            "snapshot" -> Enc.str(params.snapshot),
            "evidenceClass" -> Enc.optional(evidenceClass.map(_.wire))(Enc.str),
            "upstreams" -> Enc.array(bound.records(policyOf))(upstreamTree),
            "recorded" -> CandidateRecorded.toWire(recorded.get),
            "configuration" -> Enc.obj(
              "path" -> Enc.str(params.configPath.toAbsolutePath.normalize.toString),
              "sha256" -> Enc.str(configSha256),
              "configVersion" -> Enc.str(config.configVersion),
              "component" -> Enc.str(Component.Hadoop.wire)
            ),
            "parameters" -> parameters,
            "blockingPolicyVersion" -> Enc.str(label.blocking),
            "featureSetVersion" -> Enc.str(label.features),
            "policyBindings" -> Enc.obj(
              "blocking" -> Enc.array(label.blockingBinding) { case (k, v) =>
                Enc.obj(k -> Enc.str(v))
              },
              "features" -> Enc.array(label.featureBinding) { case (k, v) =>
                Enc.obj(k -> Enc.str(v))
              }
            ),
            "recordSchemas" -> Enc.array(CandidateContracts.schemaVersions)(Enc.str),
            "internalSchemas" -> Enc.array(
              label.internalSideSchemas ++ Vector(
                IdentifierAttachmentCodec.SchemaVersion,
                OversizeKeyCodec.SchemaVersion,
                BlockInputCodec.SchemaVersion,
                StagedLinkCodec.SchemaVersion,
                FanoutCodec.SchemaVersion,
                OverflowSubjectCodec.SchemaVersion
              )
            )(Enc.str),
            "baseCommit" -> Enc.str(params.baseCommit),
            "treeStatement" -> Enc.str(params.treeStatement),
            "startedAt" -> Enc.str(started.toString)
          )
        ) + "\n"
      )
      manifestWritten = true
    }

    private def reportTree(report: JobReport): WireValue =
      Enc.obj(
        "job" -> Enc.str(report.job),
        "jobId" -> Enc.str(report.jobId),
        "finalState" -> Enc.str(report.finalState),
        "counters" -> Enc.sortedMap(report.counters)(group => Enc.sortedMap(group)(Enc.long))
      )

    private def coverageTree(r: CandidateCoverageReport): WireValue =
      Enc.obj(
        "stagedCandidates" -> Enc.long(r.stagedCandidates),
        "keptCandidates" -> Enc.long(r.keptCandidates),
        "withheldPairs" -> Enc.long(r.withheldPairs),
        "stagedLinks" -> Enc.long(r.stagedLinks),
        "publishedLinks" -> Enc.long(r.publishedLinks),
        "withheldLinks" -> Enc.long(r.withheldLinks),
        "overflowSubjects" -> Enc.long(r.overflowSubjects),
        "partnersWithWithheldCandidates" -> Enc.long(r.partnersWithWithheldCandidates),
        "subjects" -> Enc.long(r.subjects),
        "subjectsWithCandidate" -> Enc.long(r.subjectsWithCandidate),
        "recordsWithoutCandidate" -> Enc.array(r.recordsWithoutCandidate) {
          case (reason, kind, n) =>
            Enc.obj(
              "reason" -> Enc.str(reason),
              "subjectKind" -> Enc.str(kind),
              "subjects" -> Enc.long(n)
            )
        }
      )

    private def outcomeTree(
        stop: Option[Stop],
        published: Boolean,
        completion: String,
        peak: Long,
        ended: Instant
    ): WireValue =
      Enc.obj(
        "schemaVersion" -> Enc.str(OutcomeSchemaVersion),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "evidenceClass" -> Enc.optional(evidenceClass.map(_.wire))(Enc.str),
        "outcome" -> Enc.str(stop.fold(RunOutcome.Succeeded)(_.outcome).wire),
        "exitCode" -> Enc.int(stop.fold(RunOutcome.Succeeded)(_.outcome).exitCode),
        "detail" -> Enc.str(stop.fold("")(_.detail)),
        "refusalCode" -> Enc.optional(stop.flatMap(_.refusal))(Enc.str),
        "failureReason" -> Enc.optional(stop.flatMap(_.reason))(Enc.str),
        "boundKind" -> Enc.optional(stop.flatMap(_.bound))(Enc.str),
        "killStates" -> Enc.array(killStates)(state => Enc.str(state.wire)),
        "peakWorkDirBytes" -> Enc.long(peak),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "overshootBytes" -> Enc.long(Math.max(0L, peak - bounds.maxWorkDirBytes)),
        "blockingPolicyVersion" -> Enc.str(
          Option(label).fold(params.blockingPolicyVersion)(_.blocking)
        ),
        "featureSetVersion" -> Enc.optional(CandidatePipeline.recordedFeatureLabel(label))(Enc.str),
        "recorded" -> Enc.optional(recorded)(CandidateRecorded.toWire),
        "largestBlockPerLevel" -> Enc.array(levelStats)(s => Enc.long(s.largest)),
        "maxCandidateLineBytes" -> Enc.long(maxCandidateLine),
        "maxStagedLinkLineBytes" -> Enc.long(maxStagedLink),
        "withinSourcePairsNotEmitted" -> Enc.long(levelStats.map(_.withinSourceAll).sum),
        "coverageReport" -> Enc.optional(coverageReport)(coverageTree),
        "candidatePublished" -> Enc.bool(published),
        "candidateRunCompletion" -> Enc.str(completion),
        "stagedCandidateRunCompletion" -> Enc.optional(stagedCompletion.map(_.toString))(Enc.str),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "upstreams" -> Enc.array(upstreams)(u =>
          Enc.obj(
            "role" -> Enc.str(u.role.wire),
            "runId" -> Enc.str(u.runId.value),
            "snapshot" -> Enc.str(u.snapshot)
          )
        ),
        "jobs" -> Enc.array(reports)(reportTree),
        "startedAt" -> Enc.str(started.toString),
        "endedAt" -> Enc.str(ended.toString)
      )

    private def writeFailureOutcome(
        fs: FileSystem,
        stop: Stop,
        published: Boolean
    ): Option[String] =
      try {
        PublicationIo.writeAtomically(
          PublicationIo.raw(fs),
          new HadoopPath(hadoopRunDir, RunOutcomeFile),
          WireJson.render(
            outcomeTree(Some(stop), published, completionState, watchdog.peakBytes, Instant.now())
          ) + "\n"
        )
        None
      } catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }

    private def result(stop: Option[Stop], published: Boolean): CandidateRunResult =
      CandidateRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        stop.flatMap(_.reason),
        stop.flatMap(_.bound),
        params.runId,
        runDir,
        evidenceClass,
        killStates,
        reports,
        recorded,
        levelStats.map(_.largest),
        maxCandidateLine,
        maxStagedLink,
        levelStats.map(_.withinSourceAll).sum,
        coverageReport,
        if (watchdog == null) 0L else watchdog.peakBytes,
        if (watchdog == null) 0L else watchdog.overshootBytes,
        published,
        completionState
      )

    private def prepared(fs: FileSystem): Step[Unit] =
      try {
        writeManifest(fs)
        pipeline(fs)
      } catch {
        case changed: UpstreamChangedDuringScan =>
          Left(
            Stop(
              RunOutcome.Failed,
              s"$UpstreamChanged: an upstream file changed after its gate read it: " + changed.getMessage,
              reason = Some(UpstreamChanged)
            )
          )
        case NonFatal(e) => Left(fail("the run stopped on " + e.getClass.getSimpleName))
      }

    // Every refusal is decided here, before the run directory exists, so a refused run writes
    // nothing at all.
    private def beforeAnyWrite(): Step[FileSystem] =
      for {
        _ <- checkParameters()
        _ <- checkJvm()
        _ <- checkUpstreamSet()
        _ <- checkHadoopPaths()
        _ <- loadConfig()
        _ <-
          if (occupied())
            Left(refuse(Refusal.RunDirOccupied, "the run directory already holds output"))
          else Right(())
        fs = FileSystem.get(new java.net.URI("file:///"), LocalJobConfig.forRun(runDir))
        _ <-
          try bindUpstreams(fs)
          catch {
            case changed: UpstreamChangedDuringScan =>
              Left(
                refuse(
                  Refusal.UpstreamRefused,
                  "an upstream file changed while it was pre-scanned: " + changed.getMessage
                )
              )
            case NonFatal(e) =>
              Left(
                refuse(
                  Refusal.UpstreamRefused,
                  "the upstreams could not be read: " + e.getClass.getSimpleName
                )
              )
          }
      } yield fs

    def execute(): CandidateRunResult =
      (try beforeAnyWrite()
      catch {
        case NonFatal(e) =>
          Left(
            refuse(Refusal.InvalidParameter, "the run could not start: " + e.getClass.getSimpleName)
          )
      }) match {
        case Left(stop) => result(Some(stop), published = false)
        case Right(fs)  => executeGuarded(fs)
      }

    private def quietly(action: => Unit): Unit =
      try action
      catch { case NonFatal(_) => () }

    // No non-fatal exception leaves this method. Every unsuccessful path goes through `settle`.
    private def executeGuarded(fs: FileSystem): CandidateRunResult = {
      val decided: Option[Stop] =
        try {
          Files.createDirectories(runDir)
          watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
          watchdog.start()
          try prepared(fs).left.toOption
          finally {
            quietly(watchdog.stop())
            quietly(watchdog.sample())
          }
        } catch { case NonFatal(e) => Some(fail("the run stopped on " + e.getClass.getSimpleName)) }
      val stop = decided.orElse {
        if (watchdog == null || !watchdog.breached) None
        else
          Some(
            Stop(
              RunOutcome.BoundExceeded,
              s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} after the commit, at ${watchdog.peakBytes} bytes"
            )
          )
      }
      if (watchdog == null)
        watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
      stop match {
        case Some(failure) => settle(fs, failure)
        case None          => succeed(fs)
      }
    }

    private def succeed(fs: FileSystem): CandidateRunResult =
      pendingOutcome match {
        case None                    => settle(fs, fail("a successful run has no rendered outcome"))
        case Some((text, accounted)) =>
          try {
            PublicationIo.writeAtomically(
              PublicationIo.raw(fs),
              new HadoopPath(hadoopRunDir, RunOutcomeFile),
              text
            )
            watchdog.account(accounted)
            result(None, published = true)
          } catch {
            case NonFatal(e) =>
              settle(
                fs,
                fail(
                  s"run-outcome.json could not be written after the commit: ${e.getClass.getSimpleName}"
                )
              )
          }
      }

    private def settle(fs: FileSystem, failure: Stop): CandidateRunResult = {
      val (settled, published) =
        if (completionState == CommittedState) withdraw(fs, failure) else foreign(fs, failure)
      val unwritten = writeFailureOutcome(fs, settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + s"; run-outcome.json could not be written: $cause")
      )
      result(Some(reported), published)
    }

    private def gateAccepts(fs: FileSystem): Boolean =
      try CandidateGate.openCandidateInRun(fs, hadoopRunDir, params.runId, params.snapshot).isRight
      catch { case NonFatal(_) => true }

    // No commit of this run happened; a completion at the final name was written by something else.
    private def foreign(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = CandidatePublicationWriter.committed(hadoopRunDir)
      val present =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else {
        val accepts = gateAccepts(fs)
        (
          failure.copy(detail =
            failure.detail + "; a candidate-run-completion.json that this run did not commit is present, and the " +
              "candidate check " + (if (accepts) "accepts" else "refuses") + " it"
          ),
          accepts
        )
      }
    }

    // Withdraws this run's commit and verifies the withdrawal.
    private def withdraw(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = CandidatePublicationWriter.committed(hadoopRunDir)
      val revoked =
        try CandidatePublicationWriter.revoke(fs, hadoopRunDir)
        catch { case NonFatal(_) => None }
      val stillCommitted =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      val refuses =
        try CandidateGate.openCandidateInRun(fs, hadoopRunDir, params.runId, params.snapshot).isLeft
        catch { case NonFatal(_) => false }
      (revoked, stillCommitted, refuses) match {
        case (Some(aside), false, true) =>
          completionState = RevokedState
          (
            failure.copy(detail =
              failure.detail + s"; publication was revoked: candidate-run-completion.json was renamed to $aside, " +
                "and the candidate check now refuses the run"
            ),
            false
          )
        case _ =>
          completionState = RevocationFailedState
          (
            failure.copy(detail =
              failure.detail + "; revocation failed: candidate-run-completion.json is " +
                (if (stillCommitted) "still committed" else "not shown to be withdrawn") +
                ", so the candidate check may accept this failed run"
            ),
            true
          )
      }
    }
  }

  private final class UpstreamChangedDuringScan(detail: String) extends RuntimeException(detail)
}
