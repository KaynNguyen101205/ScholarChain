package scholarchain.hadoop

import java.io.IOException
import java.nio.charset.StandardCharsets

import org.apache.hadoop.fs.{FileSystem, Path}

import scholarchain.domain.{Enc, RunId, SourceType, WireJson, WireValue}

// Publication of an identifier run (J03 then J04). The protocol is the accepted 4B2 and 4C one, with
// its own completion record, outcome schema and file names, so no gate takes another protocol's
// run. The gates are PublicationGate.openIdentifier (public) and the private in-run check.

/** The physical names of an identifier run's completion. */
object IdentifierPublicationLayout {
  val CompletionFile = "identifier-run-completion.json"
  val StagedFile: String = "_" + CompletionFile + ".tmp"
  val RevokedFile: String = "_" + CompletionFile + ".revoked"
}

/** The evidence a gate gives for one committed upstream run: its published output, and the hashes
  * of the exact completion and outcome texts it read, with the outcome's evidence class.
  */
final case class UpstreamEvidence(
    output: PublishedOutput,
    runCompletionSha256: String,
    runOutcomeSha256: String,
    evidenceClass: String
)

/** One upstream of an identifier run, as its completion names it. `runDir` is the absolute local
  * path the run was read from, and the three hashes bind the exact texts the gate accepted.
  */
final case class UpstreamRecord(
    role: UpstreamRole,
    source: SourceType,
    runId: String,
    snapshot: String,
    runDir: String,
    runCompletionSha256: String,
    jobCompletionSha256: String,
    runOutcomeSha256: String,
    policyVersion: String,
    evidenceClass: String
)

/** The content of an `identifier-run-completion.json`. */
final case class IdentifierRunCompletion(
    runId: String,
    snapshot: String,
    jobs: Vector[(String, String)],
    upstreams: Vector[UpstreamRecord],
    inputRecords: Long,
    acceptedRecords: Long,
    rejectedRecords: Long,
    observations: Long,
    groups: Long,
    conflicts: Long,
    emittedPairs: Long
)

/** What each upstream role is: its job, its expected source, policy and evidence classes, and the
  * named outputs of it that an identifier run consumes.
  */
object UpstreamRoles {

  def job(role: UpstreamRole): String =
    role match {
      case UpstreamRole.DblpExtract     => JobNames.Extract
      case UpstreamRole.SourceNormalize => SourceJobNames.Normalize
      case UpstreamRole.OrcidClaims     => SourceJobNames.Normalize
    }

  /** The outputs J03 consumes (10 L2): J01 `works` (read) and `mentions` (counted), J02
    * `assertions` (read), and since 4K the ORCID J02 `claims` (read).
    */
  def consumed(role: UpstreamRole): Vector[NamedOutput] =
    role match {
      case UpstreamRole.DblpExtract     => Vector(ExtractOutputs.Works, ExtractOutputs.Mentions)
      case UpstreamRole.SourceNormalize => Vector(SourceOutputs.Assertions)
      case UpstreamRole.OrcidClaims     => Vector(SourceOutputs.Claims)
    }

  /** The outputs whose lines J03's mappers read. */
  def read(role: UpstreamRole): NamedOutput =
    role match {
      case UpstreamRole.DblpExtract     => ExtractOutputs.Works
      case UpstreamRole.SourceNormalize => SourceOutputs.Assertions
      case UpstreamRole.OrcidClaims     => SourceOutputs.Claims
    }

  def evidenceClasses(role: UpstreamRole): Set[String] =
    role match {
      // Pinned to the classes accepted before 4F. REAL_RAW_EXTRACT J01 runs are not validated as
      // identifier or candidate inputs in 4F, so they are refused here (phase-4f/39 R-3c).
      case UpstreamRole.DblpExtract =>
        Set(EvidenceClass.RealReserialized.wire, EvidenceClass.Synthetic.wire)
      case UpstreamRole.SourceNormalize | UpstreamRole.OrcidClaims =>
        Set(SourceEvidenceClass.RealApiSample.wire, SourceEvidenceClass.Synthetic.wire)
    }

  /** The upstream evidence classes an identifier run accepts (4H, H-2, `06` A-1): for DBLP_EXTRACT
    * the pinned set plus REAL_RAW_EXTRACT, so a raw-subset J01 run is an identifier input; for
    * SOURCE_NORMALIZE the pinned set. Read only by the identifier codec and
    * `PublicationGate.openIdentifierUpstream`. [[evidenceClasses]] stays the candidate run's pin.
    */
  def identifierEvidenceClasses(role: UpstreamRole): Set[String] =
    role match {
      case UpstreamRole.DblpExtract =>
        Set(
          EvidenceClass.RealReserialized.wire,
          EvidenceClass.Synthetic.wire,
          EvidenceClass.RealRawExtract.wire
        )
      case UpstreamRole.SourceNormalize | UpstreamRole.OrcidClaims => evidenceClasses(role)
    }

  /** The J03 job-completion inputs that the consumed outputs of one upstream give: each listed file
    * as `<ROLE>/<job>/<path below the output>`, with its listed size and hash. The names hold no
    * physical path, so the identifier job completion does not depend on where an upstream lies.
    */
  def inputs(role: UpstreamRole, output: PublishedOutput): Vector[InputDigest] = {
    val prefixes = consumed(role).map(_.directory + "/")
    output.completion.files
      .filter(f => prefixes.exists(p => f.path.startsWith(p)))
      .map(f => InputDigest(role.wire + "/" + job(role) + "/" + f.path, f.bytes, f.sha256))
      .sortBy(_.path)
  }

  /** The J04 job-completion inputs that J03's published `observations` give, and since 4K its
    * `orcid-doi-index` files. A run with no ORCID_CLAIMS upstream publishes no `orcid-doi-index`
    * file, so its J04 inputs are unchanged.
    */
  def joinInputs(index: PublishedOutput): Vector[InputDigest] =
    index.completion.files
      .filter(f =>
        f.path.startsWith(IdentifierOutputs.Observations.directory + "/") ||
          f.path.startsWith(IdentifierOutputs.OrcidDoiIndex.directory + "/")
      )
      .map(f => InputDigest(IdentifierJobNames.Index + "/" + f.path, f.bytes, f.sha256))
      .sortBy(_.path)
}

/** `identifier-run-completion-v1`. Neither signed nor authenticated: structure, not trust. */
object IdentifierRunCompletionCodec {
  val SchemaVersion = "identifier-run-completion-v1"

  val Fields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "jobs",
    "upstreams",
    "inputRecords",
    "acceptedRecords",
    "rejectedRecords",
    "observations",
    "groups",
    "conflicts",
    "emittedPairs"
  )

  val UpstreamFields: Set[String] = Set(
    "role",
    "source",
    "runId",
    "snapshot",
    "runDir",
    "runCompletionSha256",
    "jobCompletionSha256",
    "runOutcomeSha256",
    "policyVersion",
    "evidenceClass"
  )

  def render(c: IdentifierRunCompletion): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "runId" -> Enc.str(c.runId),
        "snapshot" -> Enc.str(c.snapshot),
        "jobs" -> Enc.array(c.jobs) { case (job, sha) =>
          Enc.obj("job" -> Enc.str(job), "completionSha256" -> Enc.str(sha))
        },
        "upstreams" -> Enc.array(c.upstreams)(u =>
          Enc.obj(
            "role" -> Enc.str(u.role.wire),
            "source" -> Enc.str(u.source.wire),
            "runId" -> Enc.str(u.runId),
            "snapshot" -> Enc.str(u.snapshot),
            "runDir" -> Enc.str(u.runDir),
            "runCompletionSha256" -> Enc.str(u.runCompletionSha256),
            "jobCompletionSha256" -> Enc.str(u.jobCompletionSha256),
            "runOutcomeSha256" -> Enc.str(u.runOutcomeSha256),
            "policyVersion" -> Enc.str(u.policyVersion),
            "evidenceClass" -> Enc.str(u.evidenceClass)
          )
        ),
        "inputRecords" -> Enc.long(c.inputRecords),
        "acceptedRecords" -> Enc.long(c.acceptedRecords),
        "rejectedRecords" -> Enc.long(c.rejectedRecords),
        "observations" -> Enc.long(c.observations),
        "groups" -> Enc.long(c.groups),
        "conflicts" -> Enc.long(c.conflicts),
        "emittedPairs" -> Enc.long(c.emittedPairs)
      )
    )

  private def job(member: WireValue): Option[(String, String)] =
    for {
      fields <- StrictJson.exactly(member, Set("job", "completionSha256"))
      name <- StrictJson.string(fields("job"))
      sha <- StrictJson.textHash(fields("completionSha256"))
    } yield (name, sha)

  private def upstream(member: WireValue): Option[UpstreamRecord] =
    for {
      fields <- StrictJson.exactly(member, UpstreamFields)
      role <- StrictJson.string(fields("role")).flatMap(UpstreamRole.fromWire)
      source <- StrictJson.string(fields("source")).flatMap(SourceType.fromWire)
      if IdentifierObservations.acceptedSources(role).contains(source)
      runId <- StrictJson.string(fields("runId")) if RunId.parse(runId).isRight
      snapshot <- StrictJson.string(fields("snapshot")) if DblpPipeline.isSafeLabel(snapshot)
      runDir <- StrictJson.string(fields("runDir")) if runDir.startsWith("/")
      runCompletion <- StrictJson.textHash(fields("runCompletionSha256"))
      jobCompletion <- StrictJson.textHash(fields("jobCompletionSha256"))
      runOutcome <- StrictJson.textHash(fields("runOutcomeSha256"))
      policy <- StrictJson.string(fields("policyVersion"))
      if IdentifierObservations.policiesFor(role, source).contains(policy)
      evidence <- StrictJson.string(fields("evidenceClass"))
      if UpstreamRoles.identifierEvidenceClasses(role)(evidence)
    } yield UpstreamRecord(
      role,
      source,
      runId,
      snapshot,
      runDir,
      runCompletion,
      jobCompletion,
      runOutcome,
      policy,
      evidence
    )

  /** The strict reading. Every rule must hold, or the whole record is malformed:
    *   - an object with exactly the fields of [[Fields]], and the schema version;
    *   - `runId` a RunId and `snapshot` a safe label;
    *   - `jobs` exactly J03 then J04, each with a `sha256:` hash;
    *   - `upstreams` one to three members (4K, record 21 R-1a: at most one per role, the role
    *     ORCID_CLAIMS included), sorted by role and with distinct roles, each with exactly
    *     [[UpstreamFields]], a source its role accepts (`IdentifierObservations.acceptedSources`),
    *     a policy paired with that source (`IdentifierObservations.policiesFor`), and one of its
    *     role's identifier evidence classes (`UpstreamRoles.identifierEvidenceClasses`);
    *   - the counts digit-only non-negative Longs, `inputRecords = acceptedRecords +
    *     rejectedRecords` in exact arithmetic, and `emittedPairs = 0`.
    */
  def parse(text: String): Option[IdentifierRunCompletion] =
    for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      runId <- StrictJson.string(fields("runId")) if RunId.parse(runId).isRight
      snapshot <- StrictJson.string(fields("snapshot")) if DblpPipeline.isSafeLabel(snapshot)
      jobs <- StrictJson.array(fields("jobs"))(job)
      if jobs.map(_._1) == IdentifierJobNames.All
      upstreams <- StrictJson.array(fields("upstreams"))(upstream)
      if upstreams.nonEmpty && upstreams.size <= UpstreamRole.values.length
      if upstreams.map(_.role).distinct.size == upstreams.size
      if upstreams.map(_.role.wire) == upstreams.map(_.role.wire).sorted
      input <- StrictJson.count(fields("inputRecords"))
      accepted <- StrictJson.count(fields("acceptedRecords"))
      rejected <- StrictJson.count(fields("rejectedRecords"))
      sum <- scala.util.Try(Math.addExact(accepted, rejected)).toOption if sum == input
      observations <- StrictJson.count(fields("observations"))
      groups <- StrictJson.count(fields("groups"))
      conflicts <- StrictJson.count(fields("conflicts"))
      pairs <- StrictJson.count(fields("emittedPairs")) if pairs == 0L
    } yield IdentifierRunCompletion(
      runId,
      snapshot,
      jobs,
      upstreams,
      input,
      accepted,
      rejected,
      observations,
      groups,
      conflicts,
      pairs
    )
}

/** Stage, commit and withdraw of an identifier run's completion. Nothing here deletes or
  * overwrites.
  */
object IdentifierPublicationWriter {

  def staged(runDir: Path): Path = new Path(runDir, IdentifierPublicationLayout.StagedFile)
  def committed(runDir: Path): Path = new Path(runDir, IdentifierPublicationLayout.CompletionFile)
  def revoked(runDir: Path): Path = new Path(runDir, IdentifierPublicationLayout.RevokedFile)

  /** Writes the completion under its staged name, which nothing reads. Refuses to replace one. */
  def stage(fs: FileSystem, runDir: Path, completion: IdentifierRunCompletion): Path = {
    val raw = PublicationIo.raw(fs)
    val target = staged(runDir)
    val stream = raw.create(target, false)
    try
      stream.write(
        IdentifierRunCompletionCodec.render(completion).getBytes(StandardCharsets.UTF_8)
      )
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

/** The strict readings of the three `run-outcome.json` schemas a gate may require (08 §2 L3, §5
  * H3). Each requires the exact field set its driver writes, its schema version, the run ID and
  * snapshot, `outcome = SUCCEEDED`, `exitCode = 0`, a COMMITTED completion state and a true
  * published flag. The result is the outcome's evidence class.
  */
object RunOutcomeReader {

  val DblpFields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "refusalCode",
    "refusalOffset",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "teams",
    "maxTeamSize",
    "largestPairExpansion",
    "pairBudget",
    "maxGroupDistinctValues",
    "pairsPublished",
    "runCompletion",
    "stagedRunCompletion",
    "manifestWritten",
    "jobs",
    "startedAt",
    "endedAt"
  )

  val SourceFields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "source",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "refusalCode",
    "refusalOffset",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "maxGroupDistinctValues",
    "sourcePublished",
    "sourceRunCompletion",
    "stagedSourceRunCompletion",
    "manifestWritten",
    "jobs",
    "startedAt",
    "endedAt"
  )

  val IdentifierFields: Set[String] = Set(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "refusalCode",
    "failureReason",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "maxKeyObservations",
    "maxGroupSubjects",
    "identifierPublished",
    "identifierRunCompletion",
    "stagedIdentifierRunCompletion",
    "manifestWritten",
    "upstreams",
    "jobs",
    "startedAt",
    "endedAt"
  )

  private def str(fields: Map[String, WireValue], name: String): Option[String] =
    fields.get(name).collect { case WireValue.WString(v) => v }

  // Every wire value a run of any protocol can write. Only these are echoed in a detail; any other
  // text stays out of it.
  private val knownEvidence: Set[String] =
    (EvidenceClass.values.map(_.wire) ++ SourceEvidenceClass.values.map(_.wire) ++
      IdentifierEvidenceClass.values.map(_.wire)).toSet

  // The upstream's class is outside the set this downstream reader accepts. For DBLP that includes
  // REAL_RAW_EXTRACT, which its run does write but which 4F does not validate as an input.
  private def evidenceProblem(found: Option[String]): String =
    found match {
      case Some(e) if knownEvidence(e) =>
        s"its evidence class $e is not accepted as a downstream input"
      case Some(_) => "its evidence class is unknown, so it is not accepted as a downstream input"
      case None    => "it has no evidence class"
    }

  private def read(
      text: String,
      schemaVersion: String,
      names: Set[String],
      runId: RunId,
      snapshot: String,
      completionField: String,
      publishedField: String,
      evidence: Set[String],
      extra: Map[String, WireValue] => Option[String]
  ): Either[String, String] = {
    val fields = WireJson.parse(text).toOption.flatMap(StrictJson.exactly(_, names))
    fields match {
      case None    => Left("not a strict " + schemaVersion + " record")
      case Some(f) =>
        val problem =
          if (!str(f, "schemaVersion").contains(schemaVersion)) Some("its schema version differs")
          else if (!str(f, "runId").contains(runId.value)) Some("it names another run")
          else if (!str(f, "snapshot").contains(snapshot)) Some("it names another snapshot")
          else if (!str(f, "outcome").contains(RunOutcome.Succeeded.wire))
            Some("its outcome is not SUCCEEDED")
          else if (!f.get("exitCode").contains(WireValue.WNumber("0")))
            Some("its exit code is not 0")
          else if (!str(f, completionField).contains(DblpPipeline.CommittedState))
            Some(s"its $completionField is not COMMITTED")
          else if (!f.get(publishedField).contains(WireValue.WBool(true)))
            Some(s"its $publishedField is not true")
          else if (!str(f, "evidenceClass").exists(evidence))
            Some(evidenceProblem(str(f, "evidenceClass")))
          else extra(f)
        problem.fold[Either[String, String]](Right(str(f, "evidenceClass").get))(p =>
          Left("the run outcome is refused: " + p)
        )
    }
  }

  def dblp(text: String, runId: RunId, snapshot: String): Either[String, String] =
    read(
      text,
      "run-outcome-v1",
      DblpFields,
      runId,
      snapshot,
      "runCompletion",
      "pairsPublished",
      UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract),
      _ => None
    )

  /** [[dblp]] with the evidence class checked against `accepted` (4H, `06` A-1). Called only by
    * `PublicationGate.openDblpExtractEvidenceAccepting`, whose callers are `openIdentifierUpstream`
    * and (Phase 4J) J09's opener `openDblpRunForExport`, each with its own explicit set; [[dblp]]
    * keeps the pinned set.
    */
  def dblpAccepting(
      text: String,
      runId: RunId,
      snapshot: String,
      accepted: Set[String]
  ): Either[String, String] =
    read(
      text,
      "run-outcome-v1",
      DblpFields,
      runId,
      snapshot,
      "runCompletion",
      "pairsPublished",
      accepted,
      _ => None
    )

  /** The source outcome rule. `source` is the source the reader expects, OPENALEX by default; the
    * identifier run passes its bound source (4H).
    */
  def source(
      text: String,
      runId: RunId,
      snapshot: String,
      source: SourceType = SourceType.OpenAlex
  ): Either[String, String] =
    read(
      text,
      "source-run-outcome-v1",
      SourceFields,
      runId,
      snapshot,
      "sourceRunCompletion",
      "sourcePublished",
      UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize),
      f =>
        if (source != null && str(f, "source").contains(source.wire)) None
        else Some("its source is not " + Option(source).map(_.wire).getOrElse("null"))
    )

  def identifier(text: String, runId: RunId, snapshot: String): Either[String, String] =
    read(
      text,
      IdentifierPipeline.OutcomeSchemaVersion,
      IdentifierFields,
      runId,
      snapshot,
      "identifierRunCompletion",
      "identifierPublished",
      IdentifierEvidenceClass.values.map(_.wire).toSet,
      _ => None
    )
}

/** The published outputs of an identifier run that passed its gate. */
final case class IdentifierPublished(
    index: PublishedOutput,
    join: PublishedOutput,
    completion: IdentifierRunCompletion,
    completionSha256: String
)
