package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scholarchain.domain.{
  DcCandidateEntry,
  DcRole,
  DcRoleEntry,
  DecisionScoring,
  DecisionSubjectKind,
  MatchCandidate,
  MatchDecisionV2,
  MatchOutcome,
  MatchPath,
  Provenance,
  ResearcherCount,
  ResolutionRunConfig,
  ResolutionUpstreamRole,
  ResolutionWire,
  RrcUpstream,
  RunConfigEntry,
  RunId,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  WireValue
}

import DecisionRunFixture.ok

// The SYNTHETIC input of J11's driver tests (work order 5A-HE-I3): the resolution gate's upstream
// chain (`ResolutionRunFixture.chain`: the candidate test fixtures' DBLP, OpenAlex, identifier and
// candidate runs) and a decision run BOUND to that candidate run (B-2 item 1 and items 2 to 5): its
// completion names the candidate run and the three upstream runs with the values their gates give,
// and it holds one canonical `match-decision-v2` record per published candidate, written with the
// core producer and encoder (never by J10, which does not exist), each citing its candidate with
// that candidate's ID, kind and pair. Every outcome and match path is a fixed test value chosen
// here: no scoring is applied, and nothing here is a match decision of any policy. The run
// configuration is written with the core `researcher-resolution-run-config-v1` encoder. Test
// classpath only.
object ResolutionChainFixture {

  val Root: Path = RunnerArguments.targetRoot.resolve("resolution-pipeline")
  val Snapshot: String = DecisionRunFixture.Snapshot
  val BaseCommit: String = "a" * 40

  /** The stand-in policy file, on disk (the Test resource `SyntheticPolicyAcceptance` names). */
  val StandIn: Path = DblpTestSupport.repositoryRoot.resolve(
    "modules/hadoop/src/test/resources/" + SyntheticPolicyAcceptance.StandInResource
  )

  /** A DRAFT policy file: the pinned Test resource holding the exact bytes of the final DRAFT
    * revision of `researcher-resolution-v1` (`DraftPolicyFixture`), never the live policy file,
    * which since work order 5A-HE-ACC is accepted.
    */
  val Draft: Path = DraftPolicyFixture.File

  /** The live policy file at its default place (accepted since work order 5A-HE-ACC). */
  val LivePolicy: Path =
    DblpTestSupport.repositoryRoot.resolve(
      "modules/entity-resolution/policy/researcher-resolution-v1.md"
    )

  private def hex32(n: Long): String = f"$n%032x"

  def chain: ResolutionRunFixture.Chain = ResolutionRunFixture.chain

  def upstream(role: ResolutionUpstreamRole): RrcUpstream =
    chain.upstreams.find(_.role == role).get

  /** The published candidates of the chain's candidate run, as its gate opens them. */
  lazy val candidates: Vector[MatchCandidate] = {
    val c = upstream(ResolutionUpstreamRole.Candidate)
    val published = CandidateGate
      .openCandidate(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(java.nio.file.Paths.get(c.runDir)),
        c.runId,
        c.snapshot
      )
      .fold(r => throw new AssertionError("the chain's candidate run is refused: " + r), identity)
    published
      .paths(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates)
      .flatMap { p =>
        val text = new String(
          Files.readAllBytes(java.nio.file.Paths.get(p.toUri)),
          StandardCharsets.UTF_8
        )
        text.split("\n").toVector.filter(_.nonEmpty)
      }
      .map(line => ok(MatchCandidate.read(line)))
  }

  /** One decision record per published candidate. `outcome` chooses each test outcome. */
  def decisionLines(
      run: RunId,
      outcome: MatchCandidate => MatchOutcome = _ => MatchOutcome.Accepted
  ): Vector[Array[Byte]] = {
    val dblp = upstream(ResolutionUpstreamRole.DblpExtract)
    val oa = upstream(ResolutionUpstreamRole.SourceNormalize)
    candidates.zipWithIndex.map { case (c, i) =>
      val kind =
        if (c.subjectKind == SourceSubjectKind.Mention) DecisionSubjectKind.MentionMention
        else DecisionSubjectKind.WorkWork
      val provenance = ok(
        Provenance.create(
          DecisionJobNames.Decision,
          Vector(ok(SourceRef.create(SourceType.Dblp, dblp.snapshot, "synthetic/decision-" + i))),
          None,
          run,
          Some(DecisionRunFixture.ScoringLabel),
          None,
          None,
          None
        )
      )
      val record = ok(
        MatchDecisionV2.pair(
          kind,
          c.leftId,
          c.rightId,
          outcome(c),
          MatchPath.Probabilistic,
          c.candidateId,
          DecisionRunFixture.ScoringLabel,
          dblp.snapshot,
          oa.snapshot,
          f"${0xe000L + i}%064x",
          Vector("synthetic-test-outcome"),
          DecisionScoring.empty,
          provenance
        )
      )
      ResolutionWire.encodeLine(MatchDecisionV2, record)
    }
  }

  /** The candidate entry of a bound decision run: the chain's candidate run, as its gate gives it.
    */
  def candidateEntry: DcCandidateEntry = {
    val c = upstream(ResolutionUpstreamRole.Candidate)
    DcCandidateEntry(
      c.runId,
      c.snapshot,
      c.runDir,
      c.labels(0),
      c.labels(1),
      c.evidenceClass,
      c.completionSha256
    )
  }

  def roleEntries: Vector[DcRoleEntry] =
    Vector(
      ResolutionUpstreamRole.DblpExtract -> DcRole.DblpExtract,
      ResolutionUpstreamRole.Identifier -> DcRole.Identifier,
      ResolutionUpstreamRole.SourceNormalize -> DcRole.SourceNormalize
    ).map { case (r, d) =>
      val u = upstream(r)
      DcRoleEntry(
        d,
        u.runId,
        u.snapshot,
        u.runDir,
        if (d == DcRole.Identifier) None else Some(u.labels.head),
        u.evidenceClass,
        u.completionSha256
      )
    }

  /** Writes a decision run bound to the chain's candidate run at `runDir` (which must not exist).
    * `parts` splits the decision lines into that many parts (at least one line each when possible).
    */
  def writeDecision(
      runDir: Path,
      parts: Int = 2,
      lines: Vector[Array[Byte]] = decisionLines(DecisionRunFixture.DecisionRunId)
  ): DecisionRunFixture.Written = {
    val size = math.max(1, (lines.size + parts - 1) / parts)
    val grouped = lines.grouped(size).toVector.map(DecisionRunFixture.partBytes)
    val padded = grouped ++ Vector.fill(math.max(0, parts - grouped.size))(Array.emptyByteArray)
    DecisionRunFixture.write(
      runDir,
      padded,
      candidate = candidateEntry,
      upstreamRoles = roleEntries
    )
  }

  def entryOf(u: RrcUpstream): RunConfigEntry = RunConfigEntry(u.runDir, u.runId.value, u.snapshot)

  def decisionEntry(d: DecisionRunFixture.Written): RunConfigEntry =
    RunConfigEntry(d.runDir.toAbsolutePath.toString, d.runId.value, d.snapshot)

  /** The configuration slots of the chain with `decision` in the decision slot. */
  final case class Slots(
      decision: Vector[RunConfigEntry],
      candidate: Vector[RunConfigEntry] = Vector(
        entryOf(upstream(ResolutionUpstreamRole.Candidate))
      ),
      identifier: Vector[RunConfigEntry] = Vector(
        entryOf(upstream(ResolutionUpstreamRole.Identifier))
      ),
      dblpExtract: Vector[RunConfigEntry] = Vector(
        entryOf(upstream(ResolutionUpstreamRole.DblpExtract))
      ),
      sourceNormalize: Vector[RunConfigEntry] = Vector(
        entryOf(upstream(ResolutionUpstreamRole.SourceNormalize))
      ),
      identityOptions: Vector[WireValue] = ResearcherCount.Options.map(WireValue.WString(_)),
      maxClusterMembers: Option[WireValue] = Some(WireValue.WNumber("1024")),
      otherInputs: Vector[WireValue] = Vector.empty
  ) {
    def config: ResolutionRunConfig =
      ok(
        ResolutionRunConfig.create(
          decision,
          candidate,
          identifier,
          dblpExtract,
          sourceNormalize,
          identityOptions,
          maxClusterMembers,
          otherInputs
        )
      )

    def write(path: Path): Path = {
      Files.createDirectories(path.getParent)
      Files.write(path, ResolutionRunConfig.write(config).getBytes(StandardCharsets.UTF_8))
      path
    }
  }

  /** A fresh case directory below `Root` (deleted first). */
  def caseDir(name: String): Path = {
    val dir = Root.resolve(name)
    DecisionRunFixture.deleteTree(dir)
    Files.createDirectories(dir)
    dir
  }

  /** The parameters of a run in `dir`: its configuration at `dir/config.json`, the run root
    * `dir/runs`, and the given policy file.
    */
  def params(
      dir: Path,
      config: Path,
      runId: RunId = ResolutionRunFixture.Rid,
      policyFile: Path = StandIn,
      reducers: Int = 2,
      splitBytes: Long = 1L << 20,
      bounds: ResolutionRunBounds = ResolutionRunBounds.design.copy(deadline =
        scala.concurrent.duration.FiniteDuration(120, "s")
      )
  ): ResolutionRunParams =
    ResolutionRunParams(
      config,
      policyFile,
      runId,
      dir.resolve("runs"),
      BaseCommit,
      "synthetic test tree; work order 5A-HE-I3",
      splitBytes,
      reducers,
      bounds
    )

  /** A ready case: a bound decision run at `dir/decision/run` and the configuration naming it. */
  final case class Case(
      dir: Path,
      decision: DecisionRunFixture.Written,
      config: Path,
      params: ResolutionRunParams
  ) {
    def runDir: Path =
      params.runRoot.resolve("snapshot=" + decision.snapshot).resolve("run=" + params.runId.value)
  }

  def prepare(
      name: String,
      parts: Int = 2,
      lines: RunId => Vector[Array[Byte]] = decisionLines(_),
      slots: RunConfigEntry => Slots = d => Slots(Vector(d)),
      policyFile: Path = StandIn,
      reducers: Int = 2
  ): Case = {
    val dir = caseDir(name)
    val decision = writeDecision(
      dir.resolve("decision").resolve("run"),
      parts,
      lines(DecisionRunFixture.DecisionRunId)
    )
    val config = slots(decisionEntry(decision)).write(dir.resolve("config.json"))
    Case(dir, decision, config, params(dir, config, policyFile = policyFile, reducers = reducers))
  }
}
