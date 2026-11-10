package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scholarchain.domain.{
  AuthorshipRecord,
  DcJob,
  IdHash,
  MentionId,
  Provenance,
  ResolutionArtifact,
  ResolutionCompletionState,
  ResolutionOutcomeJob,
  ResolutionOutcomeKind,
  ResolutionOutputs,
  ResolutionRunCompletion,
  ResolutionRunOutcome,
  ResolutionUpstreamRole,
  ResolutionWire,
  RrcArtifact,
  RrcListedFile,
  RrcUpstream,
  RunId,
  SourceRef,
  SourceType,
  UnsignedUtf8,
  WorkId
}

import DecisionRunFixture.ok

// SYNTHETIC resolution run directories for the resolution gate's tests (JOBS.md, "F-17" and
// "Bounded subprocess tests for the new gates"; work order 383, I2b). J11 does not exist yet, so
// this fixture stands in for a run committed through the F-17 seam: every artifact line is the core
// encoder's output (`ResolutionWire.encodeLine`) of a record built with the core `create` functions,
// followed by one LF; the job completion is `job-completion-v1` (`JobCompletionCodec.render`);
// `resolution-run-completion.json` and `run-outcome.json` are the core encoders' output of values
// built with `ResolutionRunCompletion.create` and `ResolutionRunOutcome.create`. The records are not
// mutually consistent (no reader recomputes an invariant), and nothing here is real data or a run
// of J11. The upstreams are a real SYNTHETIC chain: the candidate test fixtures' DBLP, OpenAlex,
// identifier and candidate runs, and a DecisionRunFixture decision run, each opened by its own gate
// so that the recorded values are the gates' (`chain`). Test classpath only.
object ResolutionRunFixture {

  val Job: String = ResolutionJobNames.Resolution
  val Output: String = Job + "/" + PublicationLayout.OutputDirName
  val Snapshot: String = DecisionRunFixture.Snapshot
  val Rid: RunId = DecisionRunFixture.runId(0x5a0e11L)
  val Evidence: String = "SYNTHETIC"
  val Gb: Long = DecisionRunGate.ByteBound

  def sha256(bytes: Array[Byte]): String = DecisionRunFixture.sha256(bytes)
  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  def dirOf(a: ResolutionArtifact): String =
    a match {
      case ResolutionArtifact.Authorships      => "authorships"
      case ResolutionArtifact.Counts           => "counts"
      case ResolutionArtifact.DerivedDecisions => "derived-decisions"
      case ResolutionArtifact.Membership       => "membership"
      case ResolutionArtifact.Researchers      => "researchers"
      case ResolutionArtifact.ReviewItems      => "review-items"
    }

  def part(a: ResolutionArtifact, n: Int = 0): String =
    Output + "/" + dirOf(a) + "/part-r-" + "%05d".format(n)

  private def hex32(n: Long): String = f"$n%032x"

  /** One canonical `authorship-v1` line, without its LF. */
  def authorshipLine(i: Int): Array[Byte] = {
    val provenance = ok(
      Provenance.create(
        Job,
        Vector(
          ok(SourceRef.create(SourceType.Dblp, DecisionRunFixture.DblpSnapshot, "synthetic/" + i))
        ),
        None,
        Rid,
        Some(ResolutionOutputs.PolicyLabel),
        None,
        None,
        None
      )
    )
    val record = ok(
      AuthorshipRecord.create(
        ok(WorkId.parse("scw1:" + hex32(0xa000L + i))),
        ok(MentionId.parse("mnt1:" + hex32(0xb000L + i))),
        i % 3,
        Some(2001),
        None,
        None,
        None,
        provenance
      )
    )
    ResolutionWire.encodeLine(AuthorshipRecord, record)
  }

  def withLf(lines: Array[Byte]*): Array[Byte] =
    lines.flatMap(l => l.toVector :+ 0x0a.toByte).toArray

  /** The default artifact files: AUTHORSHIPS in two files and DERIVED_DECISIONS in one; the other
    * four artifacts list no file (`records` 0, `files: []`).
    */
  def defaultFiles: Vector[(String, Array[Byte])] =
    Vector(
      part(ResolutionArtifact.Authorships, 0) -> withLf(authorshipLine(0), authorshipLine(1)),
      part(ResolutionArtifact.Authorships, 1) -> withLf(authorshipLine(2)),
      part(ResolutionArtifact.DerivedDecisions) -> withLf(DecisionRunFixture.decisionLine(5, Rid))
    )

  def lfCount(bytes: Array[Byte]): Long = bytes.count(_ == 0x0a).toLong

  def artifactsOf(files: Vector[(String, Array[Byte])]): Vector[RrcArtifact] =
    ResolutionArtifact.values.map { a =>
      val prefix = Output + "/" + dirOf(a) + "/"
      val mine = files
        .filter(_._1.startsWith(prefix))
        .sortWith((x, y) => UnsignedUtf8.compare(x._1, y._1) < 0)
      RrcArtifact(
        a,
        a.schemaVersion,
        mine.map(f => lfCount(f._2)).sum,
        mine.map(f => RrcListedFile(f._1, f._2.length.toLong, sha256(f._2)))
      )
    }

  /** The arguments of `ResolutionRunOutcome.create`, defaulting to a committed, published success.
    */
  final case class OutcomeArgs(
      runId: RunId = Rid,
      snapshot: String = Snapshot,
      evidenceClass: String = Evidence,
      outcome: ResolutionOutcomeKind = ResolutionOutcomeKind.Succeeded,
      exitCode: Long = 0L,
      detail: String = "",
      failureReason: Option[String] = None,
      innerReason: Option[String] = None,
      boundKind: Option[String] = None,
      policyRefusals: Vector[String] = Vector.empty,
      failedInvariants: Vector[String] = Vector.empty,
      unrepresentableResearchers: Option[Long] = None,
      peakWorkDirBytes: Long = 4096L,
      maxWorkDirBytes: Long = 536870912L,
      overshootBytes: Long = 0L,
      decisionGateByteBound: Long = Gb,
      policySha256: String = SyntheticPolicyAcceptance.StandInSha256,
      state: ResolutionCompletionState = ResolutionCompletionState.Committed,
      published: Boolean = true,
      completionSha256: Option[String] = None,
      jobs: Vector[ResolutionOutcomeJob] = Vector(
        ResolutionOutcomeJob(
          Job,
          "job_local_0001",
          "SUCCEEDED",
          Map("ScholarChainIngest" -> Map("INPUT" -> 3L))
        )
      )
  ) {
    def create: ResolutionRunOutcome =
      ok(
        ResolutionRunOutcome.create(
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
          Vector.empty,
          peakWorkDirBytes,
          maxWorkDirBytes,
          overshootBytes,
          decisionGateByteBound,
          policySha256,
          state,
          published,
          completionSha256,
          true,
          jobs,
          "2026-01-01T00:00:00Z",
          "2026-01-01T00:00:01Z"
        )
      )

    def bytes: Array[Byte] = utf8(ResolutionRunOutcome.write(create))
  }

  /** What `write` left. */
  final case class Written(
      runDir: Path,
      files: Vector[(String, Array[Byte])],
      completion: ResolutionRunCompletion,
      completionBytes: Array[Byte],
      jobCompletionBytes: Array[Byte]
  ) {
    def at(relative: String): Path = runDir.resolve(relative)
    def completionPath: Path = runDir.resolve(ResolutionRunCompletion.FileName)
    def outcomePath: Path = runDir.resolve(ResolutionRunOutcome.FileName)
    def output: Path = runDir.resolve(Output)
    def jobCompletionPath: Path = output.resolve(PublicationLayout.JobCompletionFile)
    def completionSha256: String = sha256(completionBytes)
    def runId: RunId = completion.runId
    def snapshot: String = completion.snapshot
  }

  /** Writes a SYNTHETIC committed resolution run at `runDir` (which must not exist): the artifact
    * files, a regular checksum sidecar beside the first AUTHORSHIPS file, `_SUCCESS`, the job
    * completion, the completion and its succeeded outcome, and a run manifest (read by no reader).
    */
  def write(
      runDir: Path,
      upstreams: Vector[RrcUpstream],
      files: Vector[(String, Array[Byte])] = defaultFiles,
      policySha256: String = SyntheticPolicyAcceptance.StandInSha256,
      runId: RunId = Rid,
      snapshot: String = Snapshot
  ): Written = {
    Files.createDirectories(runDir.getParent)
    Files.createDirectory(runDir)
    Files.createDirectories(runDir.resolve(Job).resolve("signals"))
    Files.createDirectories(runDir.resolve(Output))
    files.foreach { case (relative, bytes) =>
      val p = runDir.resolve(relative)
      Files.createDirectories(p.getParent)
      Files.write(p, bytes)
    }
    if (files.exists(_._1 == part(ResolutionArtifact.Authorships, 0)))
      Files.write(runDir.resolve(Output + "/authorships/.part-r-00000.crc"), Array[Byte](1, 2, 3))
    Files.write(
      runDir.resolve(Output).resolve(PublicationLayout.SuccessMarker),
      Array.emptyByteArray
    )
    Files.write(runDir.resolve("run-manifest.json"), utf8("{\"synthetic\":\"read by no reader\"}"))
    relist(runDir, upstreams, files, policySha256, runId, snapshot)
  }

  /** (Re)writes the job completion, the completion and the outcome so that they list `files` as
    * they are, with their lengths and SHA-256 values. The artifact files themselves are not
    * touched.
    */
  def relist(
      runDir: Path,
      upstreams: Vector[RrcUpstream],
      files: Vector[(String, Array[Byte])],
      policySha256: String = SyntheticPolicyAcceptance.StandInSha256,
      runId: RunId = Rid,
      snapshot: String = Snapshot,
      outcome: OutcomeArgs => OutcomeArgs = identity
  ): Written = {
    val artifacts = artifactsOf(files)
    val jobCompletion = utf8(
      JobCompletionCodec.render(
        JobCompletion(
          Job,
          runId.value,
          snapshot,
          Vector.empty,
          artifacts
            .flatMap(_.files)
            .map(f => PublishedFile(f.path.stripPrefix(Output + "/"), f.bytes, f.sha256))
        )
      )
    )
    Files.write(runDir.resolve(Output).resolve(PublicationLayout.JobCompletionFile), jobCompletion)
    val completion = ok(
      ResolutionRunCompletion.create(
        runId,
        snapshot,
        ResolutionOutputs.PolicyLabel,
        policySha256,
        Evidence,
        ResolutionOutputs.Producer,
        Some(Gb),
        Vector(DcJob(Job, sha256(jobCompletion))),
        upstreams,
        artifacts
      )
    )
    val completionBytes = utf8(ResolutionRunCompletion.write(completion))
    Files.write(runDir.resolve(ResolutionRunCompletion.FileName), completionBytes)
    Files.write(
      runDir.resolve(ResolutionRunOutcome.FileName),
      outcome(
        OutcomeArgs(
          runId = runId,
          snapshot = snapshot,
          policySha256 = policySha256,
          completionSha256 = Some(sha256(completionBytes))
        )
      ).bytes
    )
    Written(runDir, files, completion, completionBytes, jobCompletion)
  }

  /** Writes the encoding of `completion` at the completion's name. */
  def rewriteCompletion(w: Written, completion: ResolutionRunCompletion): Written = {
    val bytes = utf8(ResolutionRunCompletion.write(completion))
    Files.write(w.completionPath, bytes)
    w.copy(completion = completion, completionBytes = bytes)
  }

  // ---- the SYNTHETIC upstream chain ------------------------------------------------------------

  /** The five recorded upstreams of a run, as each gate accepts it, and the decision run. */
  final case class Chain(upstreams: Vector[RrcUpstream], decision: DecisionRunFixture.Written)

  private def runIdOf(value: String): RunId = ok(RunId.parse(value))

  /** Built once per test JVM: the candidate test fixtures' upstreams and one committed candidate
    * run over them, and a decision run written by `DecisionRunFixture`. The recorded values are
    * those the gates give (the candidate's completion SHA-256 and outcome class from
    * `openCandidateEvidence`; the DBLP, OpenAlex and identifier values from the candidate run's
    * completion, which its own gate checked against each upstream).
    */
  lazy val chain: Chain = {
    val up = CandidateTestSupport.main
    val candidate = CandidateTestSupport.succeeded(
      CandidateTestSupport.runCandidate(
        "resolution-gate-chain-candidate",
        up,
        CandidateTestSupport.Blocking(3, 1, 100),
        // Pointer form (maxInlineBlockIds 1), as CandidateDeterminismSpec, so that every job of
        // the candidate run writes something: StrictUtf8GateSpec corrupts its links and overflow.
        CandidateTestSupport.testBounds.copy(maxInlineBlockIds = 1)
      )
    )
    val (published, evidence) = CandidateGate
      .openCandidateEvidence(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(candidate.runDir),
        candidate.runId,
        CandidateTestSupport.label
      )
      .fold(r => throw new AssertionError("the chain's candidate run is refused: " + r), identity)
    val cc = published.completion
    def role(r: CandidateRole): CandidateUpstreamRecord =
      cc.upstreams.find(_.role == r).getOrElse(throw new AssertionError("no " + r + " upstream"))
    def fromCc(target: ResolutionUpstreamRole, r: CandidateRole): RrcUpstream = {
      val u = role(r)
      RrcUpstream(
        target,
        runIdOf(u.runId),
        u.snapshot,
        u.runDir,
        u.runCompletionSha256,
        u.evidenceClass,
        Vector(u.policyVersion)
      )
    }
    val decisionDir =
      RunnerArguments.targetRoot.resolve("resolution-gate-chain").resolve("decision")
    DecisionRunFixture.deleteTree(decisionDir.getParent)
    val decision = DecisionRunFixture.write(decisionDir.resolve("run"))
    val upstreams = Vector(
      RrcUpstream(
        ResolutionUpstreamRole.Candidate,
        candidate.runId,
        CandidateTestSupport.label,
        candidate.runDir.toAbsolutePath.toString,
        published.completionSha256,
        evidence,
        Vector(cc.blockingPolicyVersion, cc.featureSetVersion)
      ),
      fromCc(ResolutionUpstreamRole.DblpExtract, CandidateRole.DblpExtract),
      RrcUpstream(
        ResolutionUpstreamRole.Decision,
        decision.runId,
        decision.snapshot,
        decision.runDir.toAbsolutePath.toString,
        sha256(decision.completionBytes),
        decision.completion.evidenceClass,
        Vector(decision.completion.decisionPolicyVersion)
      ),
      fromCc(ResolutionUpstreamRole.Identifier, CandidateRole.Identifier),
      fromCc(ResolutionUpstreamRole.SourceNormalize, CandidateRole.SourceNormalize)
    ).sortWith((x, y) => UnsignedUtf8.compare(x.role.wire, y.role.wire) < 0)
    Chain(upstreams, decision)
  }

  /** Upstreams that are well-formed for the codec and name nothing on disk, for the checks that
    * precede the upstream step.
    */
  def fakeUpstreams: Vector[RrcUpstream] =
    ResolutionUpstreamRole.values.map { r =>
      RrcUpstream(
        r,
        DecisionRunFixture.runId(0x5a0f00L + r.wire.length),
        "synthetic-" + r.wire.toLowerCase.replace('_', '-'),
        "/synthetic/runs/" + r.wire.toLowerCase,
        "sha256:" + "e" * 64,
        Evidence,
        r.labelMembers.map(_ => "synthetic-label-v1")
      )
    }

  /** The stand-in's SHA-256 is also the default `policySha256`; this is a second hash that no set
    * accepts.
    */
  val UnacceptedSha256: String = "sha256:" + IdHash.hex(IdHash.sha256(utf8("unaccepted")))
}
