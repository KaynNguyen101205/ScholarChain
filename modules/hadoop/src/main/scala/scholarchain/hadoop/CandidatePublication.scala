package scholarchain.hadoop

import java.io.{BufferedReader, FileNotFoundException, IOException}
import java.nio.charset.{CharacterCodingException, StandardCharsets}

import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path}

import scholarchain.blocking.CandidateFeatures
import scholarchain.domain.{
  BlockDisposition,
  CandidateBlock,
  CandidateBlockLink,
  CandidateCoverage,
  CandidateDigest,
  CandidateOverflow,
  CandidateSides,
  Enc,
  IdHash,
  MatchCandidate,
  NoBlockOutcome,
  RunId,
  SourceType,
  WireJson,
  WireValue
}

// Publication of a candidate run (12 §5.4, 14 A-1, A-5, A-13, 21 finding 3). The protocol is the
// accepted 4B2/4C/4D one, with its own completion record, outcome schema and file names, so no
// gate takes another protocol's run. The gates are CandidateGate.openCandidate (public, in this
// new file because PublicationGate's private helpers stay untouched) and the private in-run check.

/** The physical names of a candidate run's completion and of J06b's side input. */
object CandidatePublicationLayout {
  val CompletionFile = "candidate-run-completion.json"
  val StagedFile: String = "_" + CompletionFile + ".tmp"
  val RevokedFile: String = "_" + CompletionFile + ".revoked"

  /** J06b's side input lies here, under its job directory and outside its output. */
  val SideInputDirName = "side-input"
  val OverflowSetFile = "overflow-set.jsonl"

  def overflowSet(runDir: Path): Path =
    new Path(
      new Path(new Path(runDir, CandidateJobNames.Cap), SideInputDirName),
      OverflowSetFile
    )

  /** The job-completion input path of the overflow set. */
  val OverflowSetInput: String =
    CandidateJobNames.Cap + "/" + SideInputDirName + "/" + OverflowSetFile
}

/** One upstream of a candidate run, as its completion names it. `jobCompletionSha256s` lists the
  * job completions its gate verified: J01 for DBLP, J02 for the source run, J03 then J04 for the
  * identifier run.
  */
final case class CandidateUpstreamRecord(
    role: CandidateRole,
    runId: String,
    snapshot: String,
    runDir: String,
    runCompletionSha256: String,
    jobCompletionSha256s: Vector[String],
    runOutcomeSha256: String,
    policyVersion: String,
    evidenceClass: String
)

/** The values a candidate run records in BOTH its manifest and its completion (19 D4 and the order
  * 22): the three configuration values, the two coverage-reducing run parameters, the form
  * parameter, the configuration provenance, the base commit, and the JVM facts that bind
  * `blocking-key-v1` to Unicode 13.0.
  */
final case class CandidateRecorded(
    blockingMaxBlockSize: Int,
    blockingMaxCandidatesPerMention: Int,
    blockingMaxContextKeysPerMention: Int,
    maxKeysPerSubject: Int,
    maxKeyBytes: Int,
    maxInlineBlockIds: Int,
    configVersion: String,
    configSha256: String,
    baseCommit: String,
    javaVersion: String,
    javaSpecificationVersion: String,
    unicodeVersion: String
)

object CandidateRecorded {
  val Fields: Vector[String] = Vector(
    "blockingMaxBlockSize",
    "blockingMaxCandidatesPerMention",
    "blockingMaxContextKeysPerMention",
    "maxKeysPerSubject",
    "maxKeyBytes",
    "maxInlineBlockIds",
    "configVersion",
    "configSha256",
    "baseCommit",
    "javaVersion",
    "javaSpecificationVersion",
    "unicodeVersion"
  )

  def toWire(r: CandidateRecorded): WireValue =
    Enc.obj(
      "blockingMaxBlockSize" -> Enc.int(r.blockingMaxBlockSize),
      "blockingMaxCandidatesPerMention" -> Enc.int(r.blockingMaxCandidatesPerMention),
      "blockingMaxContextKeysPerMention" -> Enc.int(r.blockingMaxContextKeysPerMention),
      "maxKeysPerSubject" -> Enc.int(r.maxKeysPerSubject),
      "maxKeyBytes" -> Enc.int(r.maxKeyBytes),
      "maxInlineBlockIds" -> Enc.int(r.maxInlineBlockIds),
      "configVersion" -> Enc.str(r.configVersion),
      "configSha256" -> Enc.str(r.configSha256),
      "baseCommit" -> Enc.str(r.baseCommit),
      "javaVersion" -> Enc.str(r.javaVersion),
      "javaSpecificationVersion" -> Enc.str(r.javaSpecificationVersion),
      "unicodeVersion" -> Enc.str(r.unicodeVersion)
    )

  private def positive(value: WireValue): Option[Int] =
    StrictJson.count(value).filter(v => v >= 1L && v <= Int.MaxValue).map(_.toInt)

  def fromWire(value: WireValue): Option[CandidateRecorded] =
    for {
      f <- StrictJson.exactly(value, Fields.toSet)
      blockSize <- positive(f("blockingMaxBlockSize"))
      candidates <- positive(f("blockingMaxCandidatesPerMention"))
      context <- positive(f("blockingMaxContextKeysPerMention"))
      keys <- positive(f("maxKeysPerSubject"))
      keyBytes <- positive(f("maxKeyBytes"))
      inline <- positive(f("maxInlineBlockIds"))
      configVersion <- StrictJson.string(f("configVersion"))
      configSha <- StrictJson.textHash(f("configSha256"))
      baseCommit <- StrictJson.string(f("baseCommit"))
      javaVersion <- StrictJson.string(f("javaVersion"))
      spec <- StrictJson.string(f("javaSpecificationVersion"))
      unicode <- StrictJson.string(f("unicodeVersion"))
    } yield CandidateRecorded(
      blockSize,
      candidates,
      context,
      keys,
      keyBytes,
      inline,
      configVersion,
      configSha,
      baseCommit,
      javaVersion,
      spec,
      unicode
    )
}

/** The content of a `candidate-run-completion.json`. */
final case class CandidateRunCompletion(
    runId: String,
    snapshot: String,
    jobs: Vector[(String, String)],
    upstreams: Vector[CandidateUpstreamRecord],
    recorded: CandidateRecorded,
    blockingPolicyVersion: String,
    featureSetVersion: String,
    blocks: Long,
    coverage: Long,
    candidates: Long,
    links: Long,
    overflow: Long,
    rejects: Long,
    identifierRejectedRecords: Long
)

/** What each upstream role of a candidate run is, and the job-completion inputs of every job. */
object CandidateUpstreams {

  /** The upstream policy labels a role accepts under a blocking label. The DBLP label a run records
    * is the one its driver observed in the pre-scan (4F `22` §4), never a constant. The OpenAlex
    * pin is per blocking label (BK2 section 10, PC-23): `blocking-key-v1` accepts
    * `openalex-slice-v1` only (4C-HE-1) and `blocking-key-v2` accepts `openalex-slice-v2` only.
    */
  def acceptedPolicies(role: CandidateRole, label: CandidateLabel): Set[String] =
    role match {
      case CandidateRole.DblpExtract     => DblpFieldAssembly.AcceptedPolicyVersions
      case CandidateRole.SourceNormalize => Set(label.openAlexPin)
      case CandidateRole.Identifier      => Set(IdentifierJobNames.PolicyVersion)
    }

  /** The upstream policy labels a role accepts under `blocking-key-v1`, unchanged. */
  def acceptedPolicies(role: CandidateRole): Set[String] =
    acceptedPolicies(role, CandidateLabel.V1)

  /** The labels a role accepts under any supported blocking label: a completion record's upstream
    * is read against this first, then against its own blocking label's set.
    */
  def anyAcceptedPolicy(role: CandidateRole): Set[String] =
    CandidateLabel.supported.flatMap(l => acceptedPolicies(role, l)).toSet

  def evidenceClasses(role: CandidateRole): Set[String] =
    role match {
      case CandidateRole.Identifier => IdentifierEvidenceClass.values.map(_.wire).toSet
      case other => UpstreamRoles.evidenceClasses(CandidateRole.upstreamRole(other).get)
    }

  /** The consumed outputs of a role, per upstream job: read (works, observations, groups,
    * conflicts) and counted (mentions). Under `blocking-key-v2` J05s also reads the J01 and J02
    * `venues` and the J02 `associations` (BK2 section 4, H3); under `blocking-key-v1` nothing new.
    */
  def consumed(role: CandidateRole, label: CandidateLabel): Vector[(String, Vector[NamedOutput])] =
    role match {
      case CandidateRole.DblpExtract =>
        Vector(
          JobNames.Extract -> (Vector(ExtractOutputs.Works, ExtractOutputs.Mentions) ++
            (if (label.isV2) Vector(ExtractOutputs.Venues) else Vector.empty))
        )
      case CandidateRole.SourceNormalize =>
        Vector(
          SourceJobNames.Normalize -> (Vector(SourceOutputs.Works, SourceOutputs.Mentions) ++
            (if (label.isV2) Vector(SourceOutputs.Venues, SourceOutputs.Associations)
             else Vector.empty))
        )
      case CandidateRole.Identifier =>
        Vector(
          IdentifierJobNames.Index -> Vector(IdentifierOutputs.Observations),
          IdentifierJobNames.Join -> Vector(IdentifierOutputs.Groups, IdentifierOutputs.Conflicts)
        )
    }

  /** The consumed outputs of a role under `blocking-key-v1`, unchanged. */
  def consumed(role: CandidateRole): Vector[(String, Vector[NamedOutput])] =
    consumed(role, CandidateLabel.V1)

  /** The upstream outputs J05s reads only under `blocking-key-v2`, per role (H3). */
  def subjectsV2Inputs(role: CandidateRole): Vector[NamedOutput] =
    role match {
      case CandidateRole.DblpExtract     => Vector(ExtractOutputs.Venues)
      case CandidateRole.SourceNormalize => Vector(SourceOutputs.Venues, SourceOutputs.Associations)
      case CandidateRole.Identifier      => Vector.empty
    }

  /** The listed files of `outputs` in `output`, as job-completion inputs named
    * `<prefix>/<path below the output>`.
    */
  def digests(
      prefix: String,
      output: PublishedOutput,
      outputs: Vector[NamedOutput]
  ): Vector[InputDigest] = {
    val dirs = outputs.map(_.directory + "/")
    output.completion.files
      .filter(f => dirs.exists(d => f.path.startsWith(d)))
      .map(f => InputDigest(prefix + "/" + f.path, f.bytes, f.sha256))
  }

  def sorted(inputs: Vector[InputDigest]): Vector[InputDigest] =
    inputs.sortBy(_.path)(scholarchain.domain.UnsignedUtf8.ordering)

  /** One upstream's consumed files as `<ROLE>/<job>/<path>`. `outputs(job)` is the job's gated
    * output.
    */
  def upstreamInputs(
      role: CandidateRole,
      outputs: String => PublishedOutput,
      only: Option[NamedOutput] = None,
      label: CandidateLabel = CandidateLabel.V1
  ): Vector[InputDigest] =
    consumed(role, label).flatMap { case (job, named) =>
      val chosen = only.fold(named)(o => named.filter(_ == o))
      digests(role.wire + "/" + job, outputs(job), chosen)
    }

  /** The files a job of this run lists as its inputs, from the gated outputs. Under
    * `blocking-key-v2` J05s also lists the J01 and J02 `venues` and the J02 `associations` it reads
    * (H3); under `blocking-key-v1` every job's list is unchanged.
    */
  def jobInputs(
      job: String,
      upstream: CandidateRole => (String => PublishedOutput),
      own: String => PublishedOutput,
      overflowSet: => InputDigest,
      label: CandidateLabel = CandidateLabel.V1
  ): Vector[InputDigest] =
    sorted(job match {
      case CandidateJobNames.Attach =>
        upstreamInputs(CandidateRole.Identifier, upstream(CandidateRole.Identifier))
      case CandidateJobNames.Subjects =>
        val v2 =
          if (!label.isV2) Vector.empty[InputDigest]
          else
            Vector(CandidateRole.DblpExtract, CandidateRole.SourceNormalize).flatMap { role =>
              subjectsV2Inputs(role)
                .flatMap(o => upstreamInputs(role, upstream(role), Some(o), label))
            }
        v2 ++ upstreamInputs(
          CandidateRole.DblpExtract,
          upstream(CandidateRole.DblpExtract),
          Some(ExtractOutputs.Works)
        ) ++
          upstreamInputs(
            CandidateRole.SourceNormalize,
            upstream(CandidateRole.SourceNormalize),
            Some(SourceOutputs.Works)
          ) ++
          upstreamInputs(
            CandidateRole.Identifier,
            upstream(CandidateRole.Identifier),
            Some(IdentifierOutputs.Conflicts)
          ) ++
          digests(
            CandidateJobNames.Attach,
            own(CandidateJobNames.Attach),
            Vector(CandidateSubjectOutputs.Attachments)
          )
      case CandidateJobNames.Level0 =>
        digests(
          CandidateJobNames.Subjects,
          own(CandidateJobNames.Subjects),
          Vector(CandidateSubjectOutputs.Subjects)
        )
      case CandidateJobNames.Level1 | CandidateJobNames.Level2 =>
        val below = CandidateJobNames.Levels(CandidateJobNames.Levels.indexOf(job) - 1)
        digests(
          CandidateJobNames.Subjects,
          own(CandidateJobNames.Subjects),
          Vector(CandidateSubjectOutputs.Subjects)
        ) ++ digests(below, own(below), Vector(CandidateBlockOutputs.OversizeKeys))
      case CandidateJobNames.Join =>
        CandidateJobNames.Levels.flatMap(l =>
          digests(l, own(l), Vector(CandidateBlockOutputs.BlockInput))
        )
      case CandidateJobNames.Cap =>
        digests(
          CandidateJobNames.Join,
          own(CandidateJobNames.Join),
          Vector(CandidateJoinOutputs.CandidatesStaged, CandidateJoinOutputs.LinksStaged)
        ) ++ digests(
          CandidateJobNames.Subjects,
          own(CandidateJobNames.Subjects),
          Vector(CandidateSubjectOutputs.Subjects)
        ) :+ overflowSet
      case other => throw new IllegalArgumentException("not a candidate job: " + other)
    })

  /** The identifier-run record of a DBLP or source upstream, built exactly as the identifier driver
    * builds it, for the field-by-field UPSTREAM_SET_INCONSISTENT check (12 §5.1). `policy` is the
    * label the caller holds for that upstream: observed by its own pre-scan, or recorded.
    */
  def identifierRecord(
      run: UpstreamRun,
      evidence: UpstreamEvidence,
      policy: String
  ): UpstreamRecord =
    UpstreamRecord(
      run.role,
      IdentifierObservations.expectedSource(run.role),
      run.runId.value,
      run.snapshot,
      run.runDir.toAbsolutePath.normalize.toString,
      evidence.runCompletionSha256,
      evidence.output.completionSha256,
      evidence.runOutcomeSha256,
      policy,
      evidence.evidenceClass
    )
}

/** `candidate-run-completion-v1`. Neither signed nor authenticated: structure, not trust. */
object CandidateRunCompletionCodec {
  val SchemaVersion = "candidate-run-completion-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "jobs",
    "upstreams",
    "recorded",
    "blockingPolicyVersion",
    "featureSetVersion",
    "blocks",
    "coverage",
    "candidates",
    "links",
    "overflow",
    "rejects",
    "identifierRejectedRecords"
  )

  val UpstreamFields: Set[String] = Set(
    "role",
    "runId",
    "snapshot",
    "runDir",
    "runCompletionSha256",
    "jobCompletionSha256s",
    "runOutcomeSha256",
    "policyVersion",
    "evidenceClass"
  )

  def upstreamTree(u: CandidateUpstreamRecord): WireValue =
    Enc.obj(
      "role" -> Enc.str(u.role.wire),
      "runId" -> Enc.str(u.runId),
      "snapshot" -> Enc.str(u.snapshot),
      "runDir" -> Enc.str(u.runDir),
      "runCompletionSha256" -> Enc.str(u.runCompletionSha256),
      "jobCompletionSha256s" -> Enc.strings(u.jobCompletionSha256s),
      "runOutcomeSha256" -> Enc.str(u.runOutcomeSha256),
      "policyVersion" -> Enc.str(u.policyVersion),
      "evidenceClass" -> Enc.str(u.evidenceClass)
    )

  def render(c: CandidateRunCompletion): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "runId" -> Enc.str(c.runId),
        "snapshot" -> Enc.str(c.snapshot),
        "jobs" -> Enc.array(c.jobs) { case (job, sha) =>
          Enc.obj("job" -> Enc.str(job), "completionSha256" -> Enc.str(sha))
        },
        "upstreams" -> Enc.array(c.upstreams)(upstreamTree),
        "recorded" -> CandidateRecorded.toWire(c.recorded),
        "blockingPolicyVersion" -> Enc.str(c.blockingPolicyVersion),
        "featureSetVersion" -> Enc.str(c.featureSetVersion),
        "blocks" -> Enc.long(c.blocks),
        "coverage" -> Enc.long(c.coverage),
        "candidates" -> Enc.long(c.candidates),
        "links" -> Enc.long(c.links),
        "overflow" -> Enc.long(c.overflow),
        "rejects" -> Enc.long(c.rejects),
        "identifierRejectedRecords" -> Enc.long(c.identifierRejectedRecords)
      )
    )

  private def job(member: WireValue): Option[(String, String)] =
    for {
      fields <- StrictJson.exactly(member, Set("job", "completionSha256"))
      name <- StrictJson.string(fields("job"))
      sha <- StrictJson.textHash(fields("completionSha256"))
    } yield (name, sha)

  private def upstream(member: WireValue): Option[CandidateUpstreamRecord] =
    for {
      fields <- StrictJson.exactly(member, UpstreamFields)
      role <- StrictJson.string(fields("role")).flatMap(CandidateRole.fromWire)
      runId <- StrictJson.string(fields("runId")) if RunId.parse(runId).isRight
      snapshot <- StrictJson.string(fields("snapshot")) if DblpPipeline.isSafeLabel(snapshot)
      runDir <- StrictJson.string(fields("runDir")) if runDir.startsWith("/")
      runCompletion <- StrictJson.textHash(fields("runCompletionSha256"))
      jobs <- StrictJson.array(fields("jobCompletionSha256s"))(StrictJson.textHash)
      if jobs.size == CandidateUpstreams.consumed(role).size
      runOutcome <- StrictJson.textHash(fields("runOutcomeSha256"))
      policy <- StrictJson.string(fields("policyVersion"))
      if CandidateUpstreams.anyAcceptedPolicy(role).contains(policy)
      evidence <- StrictJson.string(fields("evidenceClass"))
      if CandidateUpstreams.evidenceClasses(role)(evidence)
    } yield CandidateUpstreamRecord(
      role,
      runId,
      snapshot,
      runDir,
      runCompletion,
      jobs,
      runOutcome,
      policy,
      evidence
    )

  /** The strict reading. Every rule must hold, or the whole record is malformed:
    *   - exactly the fields of [[Fields]] and the schema version; `runId` a RunId, `snapshot` a
    *     safe label;
    *   - `jobs` exactly the seven candidate jobs in run order, each with a `sha256:` hash;
    *   - `upstreams` exactly the three roles, sorted by role, each with exactly [[UpstreamFields]],
    *     a policy its role accepts and one of its role's evidence classes;
    *   - `recorded` exactly the fields of [[CandidateRecorded]], the integers at least 1;
    *   - the two labels one allowed pair (`CandidateFeatures.isLabelPair`): (`blocking-key-v1`,
    *     `candidate-features-v1`) or (`blocking-key-v2`, `candidate-features-v2`), never a mixed
    *     pair, and every upstream's policy one its role accepts under that blocking label (the
    *     OpenAlex pin of BK2 section 10);
    *   - the counts digit-only non-negative Longs, with `rejects = 0` and
    *     `identifierRejectedRecords = 0` (P4).
    */
  def parse(text: String): Option[CandidateRunCompletion] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      runId <- StrictJson.string(fields("runId")) if RunId.parse(runId).isRight
      snapshot <- StrictJson.string(fields("snapshot")) if DblpPipeline.isSafeLabel(snapshot)
      jobs <- StrictJson.array(fields("jobs"))(job)
      if jobs.map(_._1) == CandidateJobNames.All
      upstreams <- StrictJson.array(fields("upstreams"))(upstream)
      if upstreams.map(_.role) == CandidateRole.values.toVector.sortBy(_.wire)
      recorded <- CandidateRecorded.fromWire(fields("recorded"))
      blocking <- StrictJson.string(fields("blockingPolicyVersion"))
      features <- StrictJson.string(fields("featureSetVersion"))
      if CandidateFeatures.isLabelPair(blocking, features)
      label <- CandidateLabel.parse(blocking)
      if upstreams.forall(u => CandidateUpstreams.acceptedPolicies(u.role, label)(u.policyVersion))
      blocks <- StrictJson.count(fields("blocks"))
      coverage <- StrictJson.count(fields("coverage"))
      candidates <- StrictJson.count(fields("candidates"))
      links <- StrictJson.count(fields("links"))
      overflow <- StrictJson.count(fields("overflow"))
      rejects <- StrictJson.count(fields("rejects")) if rejects == 0L
      identifierRejects <- StrictJson.count(fields("identifierRejectedRecords"))
      if identifierRejects == 0L
    } yield CandidateRunCompletion(
      runId,
      snapshot,
      jobs,
      upstreams,
      recorded,
      blocking,
      features,
      blocks,
      coverage,
      candidates,
      links,
      overflow,
      rejects,
      identifierRejects
    )
}

/** Stage, commit and withdraw of a candidate run's completion. Nothing here deletes or overwrites.
  */
object CandidatePublicationWriter {

  def staged(runDir: Path): Path = new Path(runDir, CandidatePublicationLayout.StagedFile)
  def committed(runDir: Path): Path = new Path(runDir, CandidatePublicationLayout.CompletionFile)
  def revoked(runDir: Path): Path = new Path(runDir, CandidatePublicationLayout.RevokedFile)

  /** Writes the completion under its staged name, which nothing reads. Refuses to replace one. */
  def stage(fs: FileSystem, runDir: Path, completion: CandidateRunCompletion): Path = {
    val raw = PublicationIo.raw(fs)
    val target = staged(runDir)
    val stream = raw.create(target, false)
    try
      stream.write(CandidateRunCompletionCodec.render(completion).getBytes(StandardCharsets.UTF_8))
    finally stream.close()
    target
  }

  /** The commit point: the rename of the staged completion to its final name. It refuses when the
    * final name exists. The existence check and the rename are two steps (RR2).
    */
  def commit(fs: FileSystem, runDir: Path): Unit = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    if (raw.exists(target)) throw new IOException("refusing to replace " + target)
    if (!raw.rename(staged(runDir), target)) throw new IOException("could not commit " + target)
  }

  /** Withdraws a commit by renaming it aside, keeping its bytes. An existing revoked name is never
    * replaced.
    */
  def revoke(fs: FileSystem, runDir: Path): Option[Path] = {
    val raw = PublicationIo.raw(fs)
    val target = committed(runDir)
    val aside = revoked(runDir)
    if (raw.exists(target) && !raw.exists(aside) && raw.rename(target, aside)) Some(aside)
    else None
  }
}

/** The published outputs of a candidate run that passed its gate. Only the consumer outputs are
  * reachable: `blocks` and `coverage` of J05-L0 to L2, and `candidates`, `links` and `overflow` of
  * J06b. The internal outputs (attachments, subjects, block-input, oversize-keys, the staged
  * candidates and links, fanout, stats), where withheld candidates remain, are never exposed.
  */
final class CandidatePublished private[hadoop] (
    private[hadoop] val jobs: Map[String, PublishedOutput],
    val completion: CandidateRunCompletion,
    val completionSha256: String
) {

  /** The files of one consumer output of one job, sorted; empty for any other (job, output). */
  def paths(job: String, output: NamedOutput): Vector[Path] =
    if (!CandidatePublished.Consumer.contains((job, output))) Vector.empty
    else jobs(job).paths(output).sortBy(_.getName)

  /** Any output of a job, internal ones included: for the driver's in-run merges only. */
  private[hadoop] def internalPaths(job: String, output: NamedOutput): Vector[Path] =
    jobs(job).paths(output).sortBy(_.getName)
}

object CandidatePublished {

  /** The consumer outputs: (job, named output). */
  val Consumer: Set[(String, NamedOutput)] =
    CandidateJobNames.Levels
      .flatMap(l => Vector(l -> CandidateBlockOutputs.Blocks, l -> CandidateBlockOutputs.Coverage))
      .toSet ++ Set(
      CandidateJobNames.Cap -> CandidateJoinOutputs.Candidates,
      CandidateJobNames.Cap -> CandidateJoinOutputs.Links,
      CandidateJobNames.Cap -> CandidateJoinOutputs.Overflow
    )
}

/** The identifier upstream as its gate accepted it, with the hash of the outcome text read after.
  */
final case class IdentifierEvidence(
    published: IdentifierPublished,
    runOutcomeSha256: String,
    evidenceClass: String
) {
  def jobCompletionSha256s: Vector[String] =
    Vector(published.index.completionSha256, published.join.completionSha256)

  def output(job: String): PublishedOutput =
    if (job == IdentifierJobNames.Index) published.index else published.join
}

/** The candidate gates. `openCandidate` is the one call a downstream reader of a candidate run may
  * make. `PublicationGate.open` refuses the seven candidate job names as CANDIDATE_GATE_REQUIRED.
  */
object CandidateGate {
  type Gate[A] = Either[PublicationRefused, A]

  /** The strict field set of `candidate-run-outcome-v1`, as the driver writes it. */
  val OutcomeFields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "refusalCode",
    "failureReason",
    "boundKind",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "blockingPolicyVersion",
    "featureSetVersion",
    "recorded",
    "largestBlockPerLevel",
    "maxCandidateLineBytes",
    "maxStagedLinkLineBytes",
    "withinSourcePairsNotEmitted",
    "coverageReport",
    "candidatePublished",
    "candidateRunCompletion",
    "stagedCandidateRunCompletion",
    "manifestWritten",
    "upstreams",
    "jobs",
    "startedAt",
    "endedAt"
  )

  private def refuse[A](reason: PublicationRefusal, detail: String): Gate[A] =
    Left(PublicationRefused(reason, detail))

  private def check(ok: Boolean, reason: PublicationRefusal, detail: => String): Gate[Unit] =
    if (ok) Right(()) else refuse(reason, detail)

  private def guarded[A](body: => Gate[A]): Gate[A] =
    try body
    catch {
      case e: FileNotFoundException =>
        refuse(PublicationRefusal.ReadFailed, "a file vanished: " + e.getClass.getSimpleName)
      case e: IOException =>
        refuse(PublicationRefusal.ReadFailed, "a read failed: " + e.getClass.getSimpleName)
    }

  /** The identifier upstream through `openIdentifier`, with its outcome hash and evidence class. */
  private[hadoop] def openIdentifierEvidence(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[IdentifierEvidence] =
    openIdentifierOutcome(fileSystem, runDir, runId, snapshot).map(_._1)

  /** [[openIdentifierEvidence]], every rule the same and in the same order, with the outcome text
    * it accepted (J11's gate pass reads the identifier run's J03 counters from it; JOBS.md, J11 "As
    * implemented (I3)").
    */
  private[hadoop] def openIdentifierOutcome(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[(IdentifierEvidence, String)] =
    PublicationGate.openIdentifier(fileSystem, runDir, runId, snapshot).flatMap { published =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        // D9 (JOBS.md "ID-1", row 14): strict UTF-8; malformed bytes are OUTCOME_NOT_SUCCEEDED.
        PublicationIo.readStrictText(
          fs,
          new Path(runDir, IdentifierPipeline.RunOutcomeFile)
        ) match {
          case None =>
            refuse(
              PublicationRefusal.OutcomeNotSucceeded,
              "the identifier run's run-outcome.json is not strict UTF-8"
            )
          case Some(text) =>
            RunOutcomeReader.identifier(text, runId, snapshot) match {
              case Left(problem)   => refuse(PublicationRefusal.OutcomeNotSucceeded, problem)
              case Right(evidence) =>
                Right((IdentifierEvidence(published, IdHash.textHash(text), evidence), text))
            }
        }
      }
    }

  /** The LF count of one named output, from bytes whose hash equals the listed one. */
  private def lineCount(fs: FileSystem, output: PublishedOutput, named: NamedOutput): Gate[Long] = {
    val counted = output.completion.files
      .filter(_.path.startsWith(named.directory + "/"))
      .map { file =>
        val (sha, lines) = SourcePublicationIo.sha256AndLines(fs, new Path(output.root, file.path))
        (sha == file.sha256, lines)
      }
    check(counted.forall(_._1), PublicationRefusal.WrongHash, named.directory + " changed")
      .map(_ => counted.map(_._2).sum)
  }

  /** Lines of a published part, one at a time, decoded strictly (D9, JOBS.md "ID-1", rows 16, 17
    * and 19, its only callers). A malformed or unmappable sequence is a `MergeFailure`, which every
    * caller turns into COMPLETION_MISMATCH, never READ_FAILED and never replaced text.
    */
  private def forEachLine(fs: FileSystem, path: Path)(handle: String => Unit): Unit = {
    val reader = PublicationIo.strictLineReader(fs, path)
    try {
      var line = strictLine(reader, path)
      while (line != null) {
        handle(line)
        line = strictLine(reader, path)
      }
    } finally reader.close()
  }

  /** One `readLine` of a strict reader; malformed input is a `MergeFailure` naming the part. */
  private def strictLine(reader: BufferedReader, path: Path): String =
    try reader.readLine()
    catch {
      case _: CharacterCodingException =>
        fail(path.getParent.getName + "/" + path.getName + " is not strict UTF-8")
    }

  /** The rules both gates apply:
    *   1. `candidate-run-completion.json` exists at its final name and reads strictly;
    *   1. it names this run and snapshot, and its `jobs` are exactly the seven, in order;
    *   1. every rule of `openJob` holds for each job, and each digest is the hash of the same text;
    *   1. each job's inputs are exactly the files its predecessors list (the chain), J06b's side
    *      input included with the hash of the file at its name;
    *   1. each upstream, opened again through its own gate with the recorded directory, run and
    *      snapshot, is accepted (UPSTREAM_REFUSED) with the recorded hashes and evidence class
    *      (UPSTREAM_MISMATCH); the identifier run's completion has `rejectedRecords = 0` and names
    *      exactly the recorded DBLP and source runs;
    *   1. the LF counts of `blocks`, `coverage`, `candidates`, `links` and `overflow`, from bytes
    *      whose hash equals the listed one, equal the completion's counts;
    *   1. every published candidate decodes and meets `MatchCandidate.formProblems` with the run's
    *      recorded `maxInlineBlockIds` (21 finding 3).
    */
  private def baseRules(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[CandidatePublished] = guarded {
    val fs = PublicationIo.raw(fileSystem)
    val completion = CandidatePublicationWriter.committed(runDir)
    for {
      _ <- check(fs.exists(completion), PublicationRefusal.MissingRunCompletion, runId.value)
      // D9 (JOBS.md "ID-1", row 13): strict UTF-8; malformed bytes are MALFORMED_RUN_COMPLETION.
      text <- PublicationIo
        .readStrictText(fs, completion)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "candidate-run-completion.json is not strict UTF-8"
          )
        )
      parsed <- CandidateRunCompletionCodec
        .parse(text)
        .toRight(
          PublicationRefused(
            PublicationRefusal.MalformedRunCompletion,
            "not a valid candidate-run-completion-v1 record"
          )
        )
      _ <- check(parsed.runId == runId.value, PublicationRefusal.WrongRunId, parsed.runId)
      _ <- check(parsed.snapshot == snapshot, PublicationRefusal.WrongSnapshot, parsed.snapshot)
      digests = parsed.jobs.toMap
      jobs <- CandidateJobNames.All.foldLeft[Gate[Map[String, PublishedOutput]]](Right(Map.empty)) {
        (earlier, job) =>
          earlier.flatMap { done =>
            PublicationGate
              .openJob(fs, PublicationLayout.outputOf(runDir, job), job, runId, snapshot)
              .flatMap { output =>
                check(
                  digests.get(job).contains(output.completionSha256),
                  PublicationRefusal.CompletionMismatch,
                  job
                ).map(_ => done.updated(job, output))
              }
          }
      }
      upstreamOutputs <- reopenUpstreams(fs, parsed)
      overflowSet = {
        val p = CandidatePublicationLayout.overflowSet(runDir)
        if (!fs.exists(p)) InputDigest(CandidatePublicationLayout.OverflowSetInput, -1L, "missing")
        else {
          val (bytes, sha) = PublicationIo.sha256(fs, p)
          InputDigest(CandidatePublicationLayout.OverflowSetInput, bytes, sha)
        }
      }
      _ <- CandidateJobNames.All.foldLeft[Gate[Unit]](Right(())) { (earlier, job) =>
        earlier.flatMap { _ =>
          val expected = CandidateUpstreams.jobInputs(
            job,
            upstreamOutputs,
            jobs,
            overflowSet,
            CandidateLabel.parse(parsed.blockingPolicyVersion).get
          )
          check(
            jobs(job).completion.inputs == expected,
            if (job == CandidateJobNames.Attach || job == CandidateJobNames.Subjects)
              PublicationRefusal.UpstreamMismatch
            else PublicationRefusal.CompletionMismatch,
            job + "'s inputs are not the files its predecessors list"
          )
        }
      }
      blocks <- sum(
        CandidateJobNames.Levels.map(l => lineCount(fs, jobs(l), CandidateBlockOutputs.Blocks))
      )
      coverage <- sum(
        CandidateJobNames.Levels.map(l => lineCount(fs, jobs(l), CandidateBlockOutputs.Coverage))
      )
      candidates <- lineCount(fs, jobs(CandidateJobNames.Cap), CandidateJoinOutputs.Candidates)
      links <- lineCount(fs, jobs(CandidateJobNames.Cap), CandidateJoinOutputs.Links)
      overflow <- lineCount(fs, jobs(CandidateJobNames.Cap), CandidateJoinOutputs.Overflow)
      _ <- check(
        blocks == parsed.blocks && coverage == parsed.coverage &&
          candidates == parsed.candidates && links == parsed.links && overflow == parsed.overflow,
        PublicationRefusal.CompletionMismatch,
        "the output line counts differ from the completion"
      )
      published = new CandidatePublished(jobs, parsed, IdHash.textHash(text))
      _ <- formRule(fs, published)
    } yield published
  }

  private def sum(counts: Vector[Gate[Long]]): Gate[Long] =
    counts.foldLeft[Gate[Long]](Right(0L))((a, b) => a.flatMap(x => b.map(_ + x)))

  // Rule 5: every upstream through its own gate again, with the recorded texts.
  private def reopenUpstreams(
      fs: FileSystem,
      parsed: CandidateRunCompletion
  ): Gate[CandidateRole => (String => PublishedOutput)] = {
    def record(role: CandidateRole) = parsed.upstreams.find(_.role == role).get
    def dir(u: CandidateUpstreamRecord) = new Path(java.nio.file.Paths.get(u.runDir).toUri)
    def runOf(u: CandidateUpstreamRecord) = RunId.parse(u.runId).toOption.get
    def refused(u: CandidateUpstreamRecord)(r: PublicationRefused) =
      PublicationRefused(
        PublicationRefusal.UpstreamRefused,
        u.role.wire + ": " + r.reason.wire + " " + r.detail
      )
    val dblp = record(CandidateRole.DblpExtract)
    val source = record(CandidateRole.SourceNormalize)
    val identifier = record(CandidateRole.Identifier)
    def matches(
        u: CandidateUpstreamRecord,
        run: String,
        jobs: Vector[String],
        outcome: String,
        evidence: String
    ) =
      check(
        u.runCompletionSha256 == run && u.jobCompletionSha256s == jobs &&
          u.runOutcomeSha256 == outcome && u.evidenceClass == evidence,
        PublicationRefusal.UpstreamMismatch,
        u.role.wire + ": the upstream texts differ from the recorded hashes"
      )
    for {
      d <- PublicationGate
        .openUpstream(fs, UpstreamRole.DblpExtract, dir(dblp), runOf(dblp), dblp.snapshot)
        .left
        .map(refused(dblp))
      _ <- matches(
        dblp,
        d.runCompletionSha256,
        Vector(d.output.completionSha256),
        d.runOutcomeSha256,
        d.evidenceClass
      )
      s <- PublicationGate
        .openUpstream(fs, UpstreamRole.SourceNormalize, dir(source), runOf(source), source.snapshot)
        .left
        .map(refused(source))
      _ <- matches(
        source,
        s.runCompletionSha256,
        Vector(s.output.completionSha256),
        s.runOutcomeSha256,
        s.evidenceClass
      )
      i <- openIdentifierEvidence(fs, dir(identifier), runOf(identifier), identifier.snapshot).left
        .map(refused(identifier))
      _ <- matches(
        identifier,
        i.published.completionSha256,
        i.jobCompletionSha256s,
        i.runOutcomeSha256,
        i.evidenceClass
      )
      _ <- check(
        i.published.completion.rejectedRecords == 0L,
        PublicationRefusal.UpstreamMismatch,
        "IDENTIFIER: the identifier run has rejected records (P4)"
      )
      _ <- check(
        i.published.completion.upstreams == Vector(
          CandidateUpstreams.identifierRecord(
            UpstreamRun(
              UpstreamRole.DblpExtract,
              java.nio.file.Paths.get(dblp.runDir),
              runOf(dblp),
              dblp.snapshot
            ),
            d,
            dblp.policyVersion
          ),
          CandidateUpstreams.identifierRecord(
            UpstreamRun(
              UpstreamRole.SourceNormalize,
              java.nio.file.Paths.get(source.runDir),
              runOf(source),
              source.snapshot
            ),
            s,
            source.policyVersion
          )
        ),
        PublicationRefusal.UpstreamMismatch,
        "IDENTIFIER: the identifier run is not bound to the recorded DBLP and source runs"
      )
    } yield {
      case CandidateRole.DblpExtract     => (_: String) => d.output
      case CandidateRole.SourceNormalize => (_: String) => s.output
      case CandidateRole.Identifier      => (job: String) => i.output(job)
    }
  }

  // Rule 7, and the in-run J06b merge reuses it per part.
  private def formRule(fs: FileSystem, published: CandidatePublished): Gate[Unit] = {
    val maxInline = published.completion.recorded.maxInlineBlockIds
    var problem: Option[String] = None
    published.paths(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates).foreach { path =>
      if (problem.isEmpty)
        // D9 (row 16): a part that is not strict UTF-8 is COMPLETION_MISMATCH, as a line that does
        // not decode is.
        try
          forEachLine(fs, path) { line =>
            if (problem.isEmpty)
              MatchCandidate.read(line) match {
                case Left(errors) =>
                  problem = Some("a candidate does not decode: " + CandidateTask.first(errors))
                case Right(c) =>
                  val form = MatchCandidate.formProblems(c, maxInline)
                  if (form.nonEmpty)
                    problem = Some(
                      "candidate " + c.candidateId.value + " breaks the form rule: " + CandidateTask
                        .first(form)
                    )
              }
          }
        catch { case m: MergeFailure => problem = Some(m.getMessage) }
    }
    problem.fold[Gate[Unit]](Right(()))(p => refuse(PublicationRefusal.CompletionMismatch, p))
  }

  /** A reader of one part file's lines, one at a time, decoded strictly (D9, JOBS.md "ID-1", row
    * 18): a malformed or unmappable sequence is a `MergeFailure` (COMPLETION_MISMATCH through
    * `merged`), never replaced text. A failure of the first read closes the reader first.
    */
  private final class Lines(fs: FileSystem, path: Option[Path]) {
    private val reader: BufferedReader =
      path.map(p => PublicationIo.strictLineReader(fs, p)).orNull
    private var pending: String =
      if (reader == null) null
      else
        try strictLine(reader, path.get)
        catch {
          case e: Throwable =>
            reader.close()
            throw e
        }

    def hasNext: Boolean = pending != null
    def next(): String = {
      val out = pending
      pending = strictLine(reader, path.get)
      out
    }
    def close(): Unit = if (reader != null) reader.close()
  }

  /** Opens one `Lines` per path, in order. When one fails to construct (its first read throws, for
    * example a malformed first line), every reader already opened is closed before the failure
    * propagates (record phase-5a/397 finding 1), so no stream is left open.
    */
  private def openLines(fs: FileSystem, paths: Vector[Option[Path]]): Vector[Lines] = {
    val opened = Vector.newBuilder[Lines]
    var done = Vector.empty[Lines]
    try {
      paths.foreach { p =>
        opened += new Lines(fs, p)
        done = opened.result()
      }
      done
    } catch {
      case e: Throwable =>
        done.foreach(l =>
          try l.close()
          catch { case NonFatal(_) => () }
        )
        throw e
    }
  }

  private def parts(output: PublishedOutput, named: NamedOutput): Map[String, Path] =
    output.paths(named).map(p => p.getName -> p).toMap

  /** A failure found by a streaming merge. */
  private final class MergeFailure(message: String) extends RuntimeException(message)

  private def fail(message: String): Nothing = throw new MergeFailure(message)

  private def merged(body: => Unit): Gate[Unit] =
    try { body; Right(()) }
    catch { case m: MergeFailure => refuse(PublicationRefusal.CompletionMismatch, m.getMessage) }

  /** Fails unless a record carries the completion's labels (5A-HE-2): its blocking label, and its
    * feature label when the record has one.
    */
  private def requireLabels(
      what: => String,
      blocking: String,
      features: Option[String],
      completion: CandidateRunCompletion
  ): Unit =
    if (
      blocking != completion.blockingPolicyVersion ||
      features.exists(_ != completion.featureSetVersion)
    )
      fail(
        what + " carries the labels (" + (blocking +: features.toVector).mkString(", ") +
          "), and the run is (" + completion.blockingPolicyVersion + ", " +
          completion.featureSetVersion + ")"
      )

  /** The A-5 level merge of one part: every block's membership lines precede it in `coverage`,
    * their count equals `memberCount` and their streamed digest equals `memberDigest`; the
    * `block-input` lines are exactly that part's EXPANDED mixed-source blocks, in order, with the
    * block's members; what follows the last block in `coverage` is no-block lines only. O(1) state
    * per part beyond one block. Every block and coverage line carries the completion's blocking
    * label; every `block-input` line names a family of the run's label, and each of its sides
    * carries the run's label pair (5A-HE-2).
    */
  private def mergeLevel(
      fs: FileSystem,
      output: PublishedOutput,
      level: Int,
      completion: CandidateRunCompletion,
      label: CandidateLabel
  ): Unit = {
    val blocks = parts(output, CandidateBlockOutputs.Blocks)
    val coverage = parts(output, CandidateBlockOutputs.Coverage)
    val input = parts(output, CandidateBlockOutputs.BlockInput)
    (blocks.keySet ++ coverage.keySet ++ input.keySet).toVector.sorted.foreach { part =>
      val Vector(b, c, i) =
        openLines(fs, Vector(blocks.get(part), coverage.get(part), input.get(part)))
      try {
        while (b.hasNext) {
          val block = CandidateBlock
            .read(b.next())
            .fold(e => fail("a block does not decode: " + CandidateTask.first(e)), identity)
          requireLabels(
            "block " + block.blockId.value,
            block.blockingPolicyVersion,
            None,
            completion
          )
          if (block.level != level) fail("a block of level " + block.level + " in level " + level)
          val digest = CandidateDigest.blockMembersBuilder()
          var n = 0L
          while (n < block.memberCount) {
            if (!c.hasNext)
              fail("block " + block.blockId.value + " has fewer coverage lines than members")
            val line = CandidateCoverage
              .read(c.next())
              .fold(
                e => fail("a coverage line does not decode: " + CandidateTask.first(e)),
                identity
              )
            requireLabels(
              "a coverage line of " + line.subjectId,
              line.blockingPolicyVersion,
              None,
              completion
            )
            if (!line.blockId.contains(block.blockId) || line.outcome != block.disposition)
              fail("a coverage line before block " + block.blockId.value + " is not its membership")
            if (!block.oversize) {
              val m = block.members(n.toInt)
              if (m.subjectId != line.subjectId || m.source != line.source)
                fail(
                  "block " + block.blockId.value + " lists other members than its coverage lines"
                )
            }
            digest.add(line.subjectId).fold(e => fail(CandidateTask.first(e)), identity)
            n += 1L
          }
          if (digest.result != block.memberDigest)
            fail(
              "block " + block.blockId.value + " has another member digest than its coverage lines"
            )
          val counts = block.sourceCounts.map(sc => sc.sourceType -> sc.count).toMap
          val mixed = block.disposition == BlockDisposition.Expanded &&
            counts.getOrElse(SourceType.Dblp, 0L) > 0L && counts.getOrElse(
              SourceType.OpenAlex,
              0L
            ) > 0L
          if (mixed) {
            if (!i.hasNext) fail("block " + block.blockId.value + " has no block-input line")
            val in = BlockInputCodec.parse(i.next()).getOrElse(fail("a block-input line"))
            if (!label.has(in.family))
              fail(
                "the block-input line of " + in.blockId + " names " + in.family.wire +
                  ", which is not a family of " + label.blocking
              )
            val ids = (in.dblp ++ in.openAlex).map { v =>
              val side = CandidateSides.decode(v).fold(e => fail(CandidateTask.first(e)), identity)
              CandidateTask
                .labelProblem(side, label)
                .foreach(p => fail("a block-input side of " + in.blockId + " " + p))
              side.subjectId
            }
            if (
              in.blockId != block.blockId.value || ids.sorted(
                scholarchain.domain.UnsignedUtf8.ordering
              ) != block.members.map(_.subjectId)
            )
              fail("the block-input of " + block.blockId.value + " differs from the block")
          }
        }
        while (c.hasNext) {
          val line = CandidateCoverage
            .read(c.next())
            .fold(e => fail("a coverage line does not decode: " + CandidateTask.first(e)), identity)
          requireLabels(
            "a coverage line of " + line.subjectId,
            line.blockingPolicyVersion,
            None,
            completion
          )
          if (!line.outcome.isInstanceOf[NoBlockOutcome] || line.level != level)
            fail("a membership line follows the last block of its part")
        }
        if (i.hasNext) fail("a block-input line names no EXPANDED mixed-source block")
      } finally { b.close(); c.close(); i.close() }
    }
  }

  /** The A-1 J06b merge of one part: every link names the pointer-form candidate before it, every
    * pointer-form candidate has exactly `blockCount` links, and their digest equals `blockDigest`;
    * an inline candidate has no link. Overflow records decode. Every candidate and overflow record
    * carries the completion's label pair (5A-HE-2), and every link the completion's blocking label
    * in its `provenance.policyVersion` (5A-HE-3).
    */
  private def mergeCap(
      fs: FileSystem,
      output: PublishedOutput,
      maxInline: Int,
      completion: CandidateRunCompletion
  ): Unit = {
    val candidates = parts(output, CandidateJoinOutputs.Candidates)
    val links = parts(output, CandidateJoinOutputs.Links)
    (candidates.keySet ++ links.keySet).toVector.sorted.foreach { part =>
      val Vector(c, l) = openLines(fs, Vector(candidates.get(part), links.get(part)))
      try {
        while (c.hasNext) {
          val candidate =
            MatchCandidate.read(c.next()).fold(e => fail(CandidateTask.first(e)), identity)
          requireLabels(
            "candidate " + candidate.candidateId.value,
            candidate.blockingPolicyVersion,
            Some(candidate.featureSetVersion),
            completion
          )
          val form = MatchCandidate.formProblems(candidate, maxInline)
          if (form.nonEmpty)
            fail("candidate " + candidate.candidateId.value + ": " + CandidateTask.first(form))
          if (candidate.isPointerForm) {
            val digest = CandidateDigest.candidateBlocksBuilder()
            var n = 0L
            while (n < candidate.blockCount) {
              if (!l.hasNext)
                fail("candidate " + candidate.candidateId.value + " has too few links")
              val link =
                CandidateBlockLink.read(l.next()).fold(e => fail(CandidateTask.first(e)), identity)
              // A link's blocking label is its provenance.policyVersion, which core requires and
              // checks against its family (5A-HE-3).
              requireLabels(
                "a link of " + link.candidateId.value + " to " + link.blockId.value,
                link.provenance.policyVersion.mkString,
                None,
                completion
              )
              if (link.candidateId != candidate.candidateId)
                fail("a link of another candidate follows " + candidate.candidateId.value)
              digest.add(link.blockId.value).fold(e => fail(CandidateTask.first(e)), identity)
              n += 1L
            }
            if (digest.result != candidate.blockDigest)
              fail("the links of " + candidate.candidateId.value + " differ from its block digest")
          }
        }
        if (l.hasNext) fail("a link names no pointer-form candidate before it")
      } finally { c.close(); l.close() }
    }
    output.paths(CandidateJoinOutputs.Overflow).foreach { p =>
      forEachLine(fs, p) { line =>
        val o = CandidateOverflow.read(line).fold(e => fail(CandidateTask.first(e)), identity)
        requireLabels(
          "the overflow record of " + o.subjectId,
          o.blockingPolicyVersion,
          Some(o.featureSetVersion),
          completion
        )
      }
    }
  }

  /** The J05s binding stream (17 risk): each part's mention sides follow their work side, with its
    * source and work context.
    */
  private def mergeSubjects(
      fs: FileSystem,
      output: PublishedOutput,
      label: CandidateLabel
  ): Unit =
    output.paths(CandidateSubjectOutputs.Subjects).foreach { p =>
      val stream = new CandidateBinding.StreamCheck
      forEachLine(fs, p) { line =>
        val side = CandidateSides.read(line).fold(e => fail(CandidateTask.first(e)), identity)
        CandidateTask.labelProblem(side, label).foreach(problem => fail("side " + problem))
        stream.add(side).foreach(problem => fail("SIDE_BINDING_MISMATCH: " + problem))
      }
      stream.finish().foreach(problem => fail("SIDE_BINDING_MISMATCH: " + problem))
    }

  /** The in-run candidate check, used only by the driver after its commit, before the outcome
    * exists: every rule of [[baseRules]], plus the streaming merges of 14 A-5 and A-1 and the J05s
    * binding stream, each with O(1) state per part. Every labelled record the merges read is held
    * to the completion's labels: sides, candidates and overflow records to the pair; blocks,
    * coverage lines and links (by `provenance.policyVersion`) to the blocking label (5A-HE-2,
    * 5A-HE-3). A `block-input` line has no label field of its own; its family and its sides are
    * checked.
    */
  private[hadoop] def openCandidateInRun(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[CandidatePublished] =
    baseRules(fileSystem, runDir, runId, snapshot).flatMap { published =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        val completion = published.completion
        // The strict completion parse admits only a supported label pair, so this parse succeeds.
        val label = CandidateLabel.parse(completion.blockingPolicyVersion).get
        for {
          _ <- merged(mergeSubjects(fs, published.jobs(CandidateJobNames.Subjects), label))
          _ <- CandidateJobNames.Levels.zipWithIndex.foldLeft[Gate[Unit]](Right(())) {
            case (earlier, (job, level)) =>
              earlier.flatMap(_ =>
                merged(mergeLevel(fs, published.jobs(job), level, completion, label))
              )
          }
          _ <- merged(
            mergeCap(
              fs,
              published.jobs(CandidateJobNames.Cap),
              completion.recorded.maxInlineBlockIds,
              completion
            )
          )
        } yield published
      }
    }

  /** Reads `run-outcome.json` strictly as `candidate-run-outcome-v1` for this run and snapshot,
    * SUCCEEDED, exit 0, `candidateRunCompletion = COMMITTED` and `candidatePublished = true`.
    */
  def readOutcome(text: String, runId: RunId, snapshot: String): Either[String, String] = {
    val fields = WireJson.parse(text).toOption.flatMap(StrictJson.exactly(_, OutcomeFields))
    def str(f: Map[String, WireValue], n: String) =
      f.get(n).collect { case WireValue.WString(v) => v }
    fields match {
      case None    => Left("not a strict " + CandidatePipeline.OutcomeSchemaVersion + " record")
      case Some(f) =>
        val problem =
          if (!str(f, "schemaVersion").contains(CandidatePipeline.OutcomeSchemaVersion))
            Some("its schema version differs")
          else if (!str(f, "runId").contains(runId.value)) Some("it names another run")
          else if (!str(f, "snapshot").contains(snapshot)) Some("it names another snapshot")
          else if (!str(f, "outcome").contains(RunOutcome.Succeeded.wire))
            Some("its outcome is not SUCCEEDED")
          else if (!f.get("exitCode").contains(WireValue.WNumber("0")))
            Some("its exit code is not 0")
          else if (!str(f, "candidateRunCompletion").contains(DblpPipeline.CommittedState))
            Some("its candidateRunCompletion is not COMMITTED")
          else if (!f.get("candidatePublished").contains(WireValue.WBool(true)))
            Some("its candidatePublished is not true")
          else if (
            !str(f, "evidenceClass").exists(e => IdentifierEvidenceClass.values.exists(_.wire == e))
          )
            Some("its evidence class is not one this run writes")
          else None
        problem.fold[Either[String, String]](Right(str(f, "evidenceClass").get))(p =>
          Left("the run outcome is refused: " + p)
        )
    }
  }

  /** Opens a candidate run's published outputs: `blocks` and `coverage` of J05-L0 to L2, and
    * `candidates`, `links` and `overflow` of J06b. This is the one call a downstream reader of a
    * candidate run may make. It applies every rule of [[baseRules]] (hashes, LF counts, the chain,
    * every upstream reopened, the form rule), and also requires `run-outcome.json` to read strictly
    * as `candidate-run-outcome-v1` for this run and snapshot, SUCCEEDED, COMMITTED and published.
    * It does not repeat the streaming merges (14 A-5): it binds the published bytes to the content
    * the in-run check verified. An upstream withdrawn, changed or deleted after the commit makes it
    * refuse for good (fail closed). Internal staged outputs are never exposed.
    */
  def openCandidate(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[CandidatePublished] =
    openCandidateEvidence(fileSystem, runDir, runId, snapshot).map(_._1)

  /** [[openCandidate]], every rule the same and in the same order, with the evidence class of the
    * outcome it accepted. Phase 5A (I2b): the resolution gate's upstream step compares a resolution
    * run's recorded CANDIDATE `evidenceClass` with it (JOBS.md, `openResolution`, "Upstreams").
    */
  private[hadoop] def openCandidateEvidence(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[(CandidatePublished, String)] =
    openCandidateOutcome(fileSystem, runDir, runId, snapshot).map(r => (r._1, r._2))

  /** [[openCandidateEvidence]], every rule the same and in the same order, with the outcome text it
    * accepted (J11's gate pass reads CO's counters from it; JOBS.md, J11 "As implemented (I3)").
    */
  private[hadoop] def openCandidateOutcome(
      fileSystem: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Gate[(CandidatePublished, String, String)] =
    baseRules(fileSystem, runDir, runId, snapshot).flatMap { published =>
      guarded {
        val fs = PublicationIo.raw(fileSystem)
        val file = new Path(runDir, DblpPipeline.RunOutcomeFile)
        if (!fs.exists(file))
          refuse(PublicationRefusal.OutcomeNotSucceeded, "run-outcome.json is missing")
        else
          // D9 (JOBS.md "ID-1", row 15): strict UTF-8; malformed bytes are OUTCOME_NOT_SUCCEEDED.
          PublicationIo.readStrictText(fs, file) match {
            case None =>
              refuse(PublicationRefusal.OutcomeNotSucceeded, "run-outcome.json is not strict UTF-8")
            case Some(text) =>
              readOutcome(text, runId, snapshot) match {
                case Right(evidence) => Right((published, evidence, text))
                case Left(problem)   => refuse(PublicationRefusal.OutcomeNotSucceeded, problem)
              }
          }
      }
    }
}
