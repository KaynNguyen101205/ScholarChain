package scholarchain.domain

import ResolutionFixtures._

/** The count table and the two input documents of the golden files, built in Scala from the same
  * synthetic inputs as the independent generator. Shared test source for core and core212.
  */
object ResolutionCountSamples {

  private def textHash(label: String): String = IdHash.textHash(label)

  private def entries(tokens: Vector[String], values: Vector[String]): Vector[CountEntry] =
    tokens.zip(values).map { case (t, v) => CountEntry(t, v) }

  private def row(
      name: String,
      mentions: Int,
      seen: String,
      withCand: Int,
      mapped: Int,
      conflict: Int,
      cc: Int,
      uncovered: Int,
      uncoveredSplit: Vector[String],
      allRow: Boolean
  ): CountRow = {
    val na = CountText.NotApplicable
    def all(v: String): String = if (allRow) v else na
    val cells = Map(
      "mentions" -> mentions.toString,
      "mentionsSeen" -> seen,
      "mentionsWithPublishedCandidate" -> withCand.toString,
      "mentionsMapped" -> mapped.toString,
      "mentionsConflict" -> conflict.toString,
      "mentionsUnresolved" -> "0",
      "mentionsCoveredAllRejected" -> "0",
      "mentionsUncovered" -> uncovered.toString,
      "distinctResolvedResearchers" -> "1",
      "maxClusterSize" -> "2",
      "componentsMinted" -> all("1"),
      "componentsBlocked" -> all("1"),
      "componentsUnanchored" -> all("0"),
      "componentsWithInternalUnresolved" -> all("0"),
      "duplicateDecisionsCollapsed" -> all("0"),
      "duplicateDecisionsDisagreeing" -> all("0"),
      "componentsWithSingleAssertedOrcid" -> all("0"),
      "orcidsSplitAcrossResearchers" -> all("0"),
      "candidateCoverage" -> CountText.ratio(withCand.toLong, mentions.toLong),
      "resolutionCoverage" -> CountText.ratio(mapped.toLong, mentions.toLong),
      "unresolvedRate" -> CountText.ratio(conflict.toLong, withCand.toLong),
      "notMappedRate" -> CountText.ratio((mentions - mapped).toLong, mentions.toLong)
    )
    val fired = Set("COMPONENT_CONTRADICTION(C-1)", "COMPONENT_CONTRADICTION(C-3)", "C-1", "C-3")
    def breakdown(tokens: Vector[String]) =
      entries(tokens, tokens.map(t => if (fired(t)) cc.toString else "0"))
    CountRow(
      name,
      cells,
      breakdown(ResearcherCount.ConflictByReasonTokens),
      breakdown(ResearcherCount.ConflictByCheckTokens),
      entries(ResearcherCount.UnresolvedByReasonTokens, Vector("0", "0")),
      entries(ResearcherCount.UncoveredByReasonTokens, uncoveredSplit),
      Vector(HistogramEntry("2", "1"))
    )
  }

  def header: CountHeader = {
    def up(role: ResolutionUpstreamRole, run: RunId, labels: Vector[String]) =
      CountUpstream(role, run.value, textHash("completion " + run.value), "SYNTHETIC", labels)
    CountHeader(
      SnapDblp,
      SnapOa,
      Vector(
        up(
          ResolutionUpstreamRole.Candidate,
          runId("5a0c05"),
          Vector("blocking-key-v1", "candidate-features-v1")
        ),
        up(ResolutionUpstreamRole.DblpExtract, runId("5a0d01"), Vector("dblp-slice-v1")),
        up(ResolutionUpstreamRole.Decision, DecisionRun, Vector(DecisionPolicy)),
        up(
          ResolutionUpstreamRole.Identifier,
          runId("5a0d03"),
          Vector("synthetic-identifier-label-v0")
        ),
        up(ResolutionUpstreamRole.SourceNormalize, runId("5a0d02"), Vector("openalex-slice-v1"))
      ),
      Rid.value,
      ResolutionOutputs.PolicyLabel,
      textHash("synthetic policy bytes, not the policy file"),
      "SYNTHETIC",
      ResearcherCount.Options,
      "1024",
      entries(ResearcherCount.CounterTokens, Vector("0", "NOT_RECORDED", "3"))
    )
  }

  def rows: Vector[CountRow] = {
    val na3 = Vector("N/A", "N/A", "N/A")
    Vector(
      row("DBLP", 3, "N/A", 2, 1, 1, 1, 1, na3, allRow = false),
      row("OPENALEX", 3, "N/A", 3, 1, 2, 2, 0, na3, allRow = false),
      row("ALL", 6, "6", 5, 2, 3, 3, 1, Vector("1", "0", "0"), allRow = true)
    )
  }

  def sample: ResearcherCount =
    ok(ResearcherCount.create(header, rows, ok(ResolutionOutputs.countProvenance(Rid))))
}

object ResolutionDocumentSamples {

  private def textHash(label: String): String = IdHash.textHash(label)

  private def runDir(name: String) = "/synthetic/runs/" + name

  def completion: DecisionRunCompletion = {
    def role(r: DcRole, run: RunId, snap: String, policy: Option[String]) =
      DcRoleEntry(
        r,
        run,
        snap,
        runDir(r.wire.toLowerCase(java.util.Locale.ROOT)),
        policy,
        "SYNTHETIC",
        textHash("completion " + run.value)
      )
    ok(
      DecisionRunCompletion.create(
        DecisionRun,
        "synthetic-decision-snapshot-1",
        DecisionPolicy,
        "SYNTHETIC",
        Vector(
          DcListedFile(
            "MatchDecisionJob/output/decisions/part-r-00000",
            1234L,
            textHash("decision file 0")
          ),
          DcListedFile("MatchDecisionJob/output/decisions/part-r-00001", 0L, textHash(""))
        ),
        DcCandidateEntry(
          runId("5a0c05"),
          "synthetic-candidate-snapshot-1",
          runDir("candidate"),
          "blocking-key-v1",
          "candidate-features-v1",
          "SYNTHETIC",
          textHash("completion " + runId("5a0c05").value)
        ),
        Vector(
          role(DcRole.DblpExtract, runId("5a0d01"), SnapDblp, Some("dblp-slice-v1")),
          role(DcRole.Identifier, runId("5a0d03"), SnapDblp, None),
          role(DcRole.SourceNormalize, runId("5a0d02"), SnapOa, Some("openalex-slice-v1"))
        ),
        2L,
        DecisionRunCompletion.Producer,
        Vector(DcJob("MatchDecisionJob", textHash("job completion 0")))
      )
    )
  }

  def config: ResolutionRunConfig = {
    def entry(name: String, run: RunId, snap: String) =
      Vector(RunConfigEntry(runDir(name), run.value, snap))
    ok(
      ResolutionRunConfig.create(
        entry("decision", DecisionRun, "synthetic-decision-snapshot-1"),
        entry("candidate", runId("5a0c05"), "synthetic-candidate-snapshot-1"),
        entry("identifier", runId("5a0d03"), SnapDblp),
        entry("dblp", runId("5a0d01"), SnapDblp),
        entry("openalex", runId("5a0d02"), SnapOa),
        ResearcherCount.Options.map(o => WireValue.WString(o)),
        Some(WireValue.WNumber("1024")),
        Vector.empty
      )
    )
  }
}

/** The resolution run's completion and outcome goldens (part 2), built in Scala from the same
  * synthetic inputs as the independent generator. Shared test source for core and core212.
  */
object ResolutionRunSamples {

  private def textHash(label: String): String = IdHash.textHash(label)

  val Gb: Long = 67108864L
  val PolicySha: String = textHash("synthetic stand-in for a policy file, not a policy")
  val Snapshot: String = "synthetic-decision-snapshot-1"

  private val dirs: Map[ResolutionArtifact, String] = Map(
    ResolutionArtifact.Authorships -> "authorships",
    ResolutionArtifact.Counts -> "counts",
    ResolutionArtifact.DerivedDecisions -> "derived-decisions",
    ResolutionArtifact.Membership -> "membership",
    ResolutionArtifact.Researchers -> "researchers",
    ResolutionArtifact.ReviewItems -> "review-items"
  )

  private val sizes: Map[ResolutionArtifact, (Long, Long)] = Map(
    ResolutionArtifact.Authorships -> ((3L, 1500L)),
    ResolutionArtifact.Counts -> ((1L, 4000L)),
    ResolutionArtifact.DerivedDecisions -> ((1L, 900L)),
    ResolutionArtifact.Membership -> ((3L, 2100L)),
    ResolutionArtifact.Researchers -> ((1L, 600L)),
    ResolutionArtifact.ReviewItems -> ((0L, 0L))
  )

  def artifacts: Vector[RrcArtifact] =
    ResolutionArtifact.values.map { a =>
      val (records, bytes) = sizes(a)
      val files =
        if (records == 0L) Vector.empty[RrcListedFile]
        else
          Vector(
            RrcListedFile(
              "ResearcherResolutionJob/output/" + dirs(a) + "/part-r-00000",
              bytes,
              textHash("artifact file " + a.wire)
            )
          )
      RrcArtifact(a, a.schemaVersion, records, files)
    }

  def upstreams: Vector[RrcUpstream] = {
    def up(r: ResolutionUpstreamRole, run: RunId, snap: String, labels: Vector[String]) =
      RrcUpstream(
        r,
        run,
        snap,
        "/synthetic/runs/" + r.wire.toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
        textHash("completion " + run.value),
        "SYNTHETIC",
        labels
      )
    Vector(
      up(
        ResolutionUpstreamRole.Candidate,
        runId("5a0c05"),
        "synthetic-candidate-snapshot-1",
        Vector("blocking-key-v1", "candidate-features-v1")
      ),
      up(ResolutionUpstreamRole.DblpExtract, runId("5a0d01"), SnapDblp, Vector("dblp-slice-v1")),
      up(ResolutionUpstreamRole.Decision, DecisionRun, Snapshot, Vector(DecisionPolicy)),
      up(
        ResolutionUpstreamRole.Identifier,
        runId("5a0d03"),
        SnapDblp,
        Vector("exact-identifier-v1")
      ),
      up(
        ResolutionUpstreamRole.SourceNormalize,
        runId("5a0d02"),
        SnapOa,
        Vector("openalex-slice-v1")
      )
    )
  }

  def completion: ResolutionRunCompletion =
    ok(
      ResolutionRunCompletion.create(
        Rid,
        Snapshot,
        ResolutionOutputs.PolicyLabel,
        PolicySha,
        "SYNTHETIC",
        ResolutionOutputs.Producer,
        Some(Gb),
        Vector(DcJob("ResearcherResolutionJob", textHash("job completion resolution"))),
        upstreams,
        artifacts
      )
    )

  val Counters: Map[String, Map[String, Long]] = Map(
    "ScholarChainIngest" -> Map("ACCEPTED" -> 6L, "INPUT" -> 6L, "REJECTED" -> 0L),
    "ScholarChainResolution" -> Map("MINTED_RESEARCHERS" -> 1L)
  )

  def job(counters: Map[String, Map[String, Long]] = Counters): ResolutionOutcomeJob =
    ResolutionOutcomeJob(
      "ResearcherResolutionJob",
      "job_local000000001_0001",
      "SUCCEEDED",
      counters
    )

  /** Every member of the SUCCEEDED golden, as one value to copy with changes. */
  final case class OutcomeArgs(
      runId: RunId = Rid,
      snapshot: String = Snapshot,
      evidenceClass: String = "SYNTHETIC",
      outcome: ResolutionOutcomeKind = ResolutionOutcomeKind.Succeeded,
      exitCode: Long = 0L,
      detail: String = "",
      failureReason: Option[String] = None,
      innerReason: Option[String] = None,
      boundKind: Option[String] = None,
      policyRefusals: Vector[String] = Vector.empty,
      failedInvariants: Vector[String] = Vector.empty,
      unrepresentableResearchers: Option[Long] = None,
      killStates: Vector[ResolutionKillState] = Vector.empty,
      peakWorkDirBytes: Long = 4096L,
      maxWorkDirBytes: Long = 536870912L,
      overshootBytes: Long = 0L,
      decisionGateByteBound: Long = Gb,
      policySha256: String = PolicySha,
      resolutionRunCompletion: ResolutionCompletionState = ResolutionCompletionState.Committed,
      resolutionPublished: Boolean = true,
      resolutionRunCompletionSha256: Option[String] = Some(
        IdHash.textHash("synthetic resolution completion bytes")
      ),
      manifestWritten: Boolean = true,
      jobs: Vector[ResolutionOutcomeJob] = Vector(job()),
      startedAt: String = "2026-11-09T10:00:00Z",
      endedAt: String = "2026-11-09T10:00:01.500Z"
  ) {
    def create: Either[Vector[ValidationError], ResolutionRunOutcome] =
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
      )
  }

  val succeededArgs: OutcomeArgs = OutcomeArgs()

  val failedX10Args: OutcomeArgs = OutcomeArgs(
    outcome = ResolutionOutcomeKind.Failed,
    exitCode = 3L,
    detail = "T-3 and T-14 do not hold",
    failureReason = Some("POLICY_REFUSED"),
    policyRefusals = Vector("X-10"),
    failedInvariants = Vector("T-3", "T-14"),
    resolutionRunCompletion = ResolutionCompletionState.NotStaged,
    resolutionPublished = false,
    resolutionRunCompletionSha256 = None
  )

  val boundRevokedArgs: OutcomeArgs = OutcomeArgs(
    outcome = ResolutionOutcomeKind.BoundExceeded,
    exitCode = 4L,
    detail = "work directory passed maxWorkDirBytes at the last sample",
    failureReason = Some("RUN_BOUND"),
    boundKind = Some("MAX_WORK_DIR_BYTES"),
    peakWorkDirBytes = 536870913L,
    overshootBytes = 1L,
    resolutionRunCompletion = ResolutionCompletionState.Revoked,
    resolutionPublished = false,
    jobs = Vector(job(Map.empty))
  )

  def succeeded: ResolutionRunOutcome = ok(succeededArgs.create)
  def failedX10: ResolutionRunOutcome = ok(failedX10Args.create)
  def boundRevoked: ResolutionRunOutcome = ok(boundRevokedArgs.create)
}
