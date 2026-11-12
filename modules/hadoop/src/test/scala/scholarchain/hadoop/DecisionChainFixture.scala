package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.blocking.CandidateFeatures
import scholarchain.domain.{
  CandidateFeature,
  FeatureStatus,
  MatchCandidate,
  Provenance,
  ResolutionUpstreamRole,
  RunId,
  SourceSubjectKind,
  StableIds
}
import scholarchain.matching.DecisionInputs

import DecisionRunFixture.ok

// The SYNTHETIC input of J10's tests (work order 5A-HE-J10): the committed SYNTHETIC candidate run
// of `ResolutionRunFixture.chain` (the candidate test fixtures' DBLP, OpenAlex, identifier and
// candidate runs), the pinned DRAFT match-scoring-v1 bytes, and the local entity-resolution
// profile. Every case directory is fresh for the test JVM (a new name under
// modules/hadoop/target/decision-pipeline/), so nothing is deleted. Test classpath only.
object DecisionChainFixture {

  /** A fresh root for this test JVM: nothing below it existed before. */
  lazy val Root: Path = {
    val base = RunnerArguments.targetRoot.resolve("decision-pipeline")
    Files.createDirectories(base)
    Files.createTempDirectory(base, "jvm-")
  }

  val Snapshot: String = "synthetic-decision-snapshot-j10"
  val BaseCommit: String = "a" * 40

  val Rid: RunId = DecisionRunFixture.runId(0x5a0d1aL)

  /** The pinned DRAFT match-scoring-v1 bytes, on disk (the test-only set's one value). */
  val DraftPolicy: Path = DblpTestSupport.repositoryRoot.resolve(
    "modules/hadoop/src/test/resources/" + SyntheticScoringAcceptance.DraftResource
  )

  /** The live policy file at its default place: the accepted bytes since work order 5A-HE-MS-ACC
    * (acceptance record docs/agent-runs/phase-05/phase-5a/acceptance-match-scoring-v1.md). The
    * test-only set does not accept it, so SYNTHETIC chains use `DraftPolicy`.
    */
  val LivePolicy: Path =
    DblpTestSupport.repositoryRoot.resolve("modules/entity-resolution/policy/match-scoring-v1.md")

  /** The accepted SHA-256 of match-scoring-v1 (the human acceptance record, human order
    * phase-5a/728). Written out here, independently of main source.
    */
  val AcceptedSha256: String =
    "sha256:447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594"

  /** The local entity-resolution profile stating the values of match-scoring-v1. */
  val Config: Path = DblpTestSupport.repositoryRoot.resolve(
    "modules/hadoop/src/test/resources/decision/decision-local-profile-v1.conf"
  )

  def candidateRun: DecisionCandidateRun = {
    val c = ResolutionChainFixture.upstream(ResolutionUpstreamRole.Candidate)
    DecisionCandidateRun(Paths.get(c.runDir), c.runId, c.snapshot)
  }

  /** A fresh case directory below `Root`. */
  def caseDir(name: String): Path = {
    val dir = Root.resolve(name)
    Files.createDirectories(dir)
    dir
  }

  def params(
      dir: Path,
      reducers: Int = 2,
      splitBytes: Long = 1L << 20,
      policy: Path = DraftPolicy,
      config: Path = Config,
      runId: RunId = Rid
  ): DecisionRunParams =
    DecisionRunParams(
      candidateRun,
      Snapshot,
      runId,
      dir.resolve("runs"),
      policy,
      config,
      BaseCommit,
      "synthetic test tree; work order 5A-HE-J10",
      splitBytes,
      reducers,
      DecisionRunBounds.design.copy(deadline = 120.seconds)
    )

  /** The published candidates of the chain's candidate run. */
  def candidates: Vector[MatchCandidate] = ResolutionChainFixture.candidates

  /** The decision inputs the chain's candidate run gives (Dc's values, before Dc exists). */
  lazy val inputs: DecisionInputs = {
    val c = ResolutionChainFixture.upstream(ResolutionUpstreamRole.Candidate)
    val dblp = ResolutionChainFixture.upstream(ResolutionUpstreamRole.DblpExtract)
    val oa = ResolutionChainFixture.upstream(ResolutionUpstreamRole.SourceNormalize)
    ok(
      DecisionInputs.create(
        dblp.snapshot,
        oa.snapshot,
        c.labels(0),
        c.labels(1),
        dblp.completionSha256,
        oa.completionSha256
      )
    )
  }

  /** Writes `text` as a configuration file in `dir`. */
  def writeConfig(dir: Path, name: String, text: String): Path = {
    val p = dir.resolve(name)
    Files.write(p, text.getBytes(StandardCharsets.UTF_8))
    p
  }

  /** The local profile with one `matching` line replaced. */
  def configWith(dir: Path, name: String, from: String, to: String): Path = {
    val base = new String(Files.readAllBytes(Config), StandardCharsets.UTF_8)
    require(base.contains(from), from)
    writeConfig(dir, name, base.replace(from, to))
  }

  // ---- crafted candidates (feature lists of the match-scoring-v1 worked examples) -------------

  type F = (FeatureStatus, Option[Long])
  def p(v: Long): F = (FeatureStatus.Present, Some(v))
  val ml: F = (FeatureStatus.MissingLeft, None)
  val mr: F = (FeatureStatus.MissingRight, None)
  val mb: F = (FeatureStatus.MissingBoth, None)
  val na: F = (FeatureStatus.NotApplicable, None)

  /** Neutral WORK values (no DOI, no conflict, no title token, no author, no year). */
  val workDefaults: Map[String, F] = Map(
    "authors.countLeft" -> p(0),
    "authors.countRight" -> p(0),
    "authors.firstFamilyEqual" -> mb,
    "authors.keyInter" -> p(0),
    "authors.keyUnion" -> p(0),
    "authors.positionalFamilyEqualCount" -> p(0),
    "exactId.conflictsLeft" -> p(0),
    "exactId.conflictsRight" -> p(0),
    "exactId.doiDisjoint" -> mb,
    "exactId.doiShared" -> mb,
    "title.foldedEqual" -> p(0),
    "title.tokenCountLeft" -> p(0),
    "title.tokenCountRight" -> p(0),
    "title.tokenInter" -> p(0),
    "title.tokenUnion" -> p(0),
    "title.tokensEqual" -> p(0),
    "venue.equal" -> na,
    "year.distance" -> mb
  )

  /** Neutral MENTION values. */
  val mentionDefaults: Map[String, F] = Map(
    "affiliation.institutionInter" -> na,
    "coauthor.keyInter" -> mb,
    "coauthor.keyUnion" -> mb,
    "exactId.conflictsLeft" -> p(0),
    "exactId.conflictsRight" -> p(0),
    "exactId.orcidDisjoint" -> mb,
    "exactId.orcidShared" -> mb,
    "name.familyEditDistance" -> na,
    "name.familyEqual" -> mb,
    "name.firstGivenEqual" -> na,
    "name.foldedEqual" -> p(0),
    "name.initialsCompatible" -> mb,
    "name.tokenInter" -> p(0),
    "name.tokenUnion" -> p(0),
    "position.left" -> p(0),
    "position.right" -> p(0),
    "teamSize.left" -> p(1),
    "teamSize.right" -> p(1),
    "work.exactIdShared" -> mb,
    "work.titleTokenInter" -> p(0),
    "work.titleTokenUnion" -> p(0),
    "work.yearDistance" -> mb
  )

  private def base(kind: SourceSubjectKind): MatchCandidate =
    candidates
      .find(_.subjectKind == kind)
      .getOrElse(throw new AssertionError("the chain publishes no " + kind + " candidate"))

  private def rebuild(b: MatchCandidate, features: Vector[CandidateFeature]): MatchCandidate =
    ok(
      MatchCandidate.create(
        b.candidateId,
        b.subjectKind,
        b.leftId,
        b.rightId,
        b.left,
        b.right,
        b.blockCount,
        b.blockDigest,
        b.blockIds,
        b.exactGroupIds,
        b.exactConflictIds,
        features,
        b.blockingPolicyVersion,
        b.featureSetVersion,
        b.provenance
      )
    )

  private def features(
      catalog: Vector[scholarchain.blocking.FeatureSpec],
      values: Map[String, F]
  ): Vector[CandidateFeature] =
    catalog.map { spec =>
      val (s, v) = values(spec.name)
      ok(CandidateFeature.create(spec.name, s, v))
    }

  /** A chain WORK candidate carrying the given features (others neutral). */
  def work(overrides: (String, F)*): MatchCandidate = {
    require(overrides.forall(o => workDefaults.contains(o._1)), overrides)
    rebuild(
      base(SourceSubjectKind.Work),
      features(CandidateFeatures.workCatalog, workDefaults ++ overrides)
    )
  }

  /** A chain MENTION candidate carrying the given features (others neutral). */
  def mention(overrides: (String, F)*): MatchCandidate = {
    require(overrides.forall(o => mentionDefaults.contains(o._1)), overrides)
    rebuild(
      base(SourceSubjectKind.Mention),
      features(CandidateFeatures.mentionCatalog, mentionDefaults ++ overrides)
    )
  }

  /** The chain MENTION candidate of `mention(overrides*)`, moved to the SYNTHETIC endpoints `mnt1:`
    * (0xa000 + n) and (0xb000 + n), so that its candidate ID, recomputed by core's
    * `StableIds.matchCandidateId`, differs for each `n` (work order 5A-HE-J10-2, R2). Sources,
    * labels, blocks and features are the chain candidate's; a MENTION ID is not bound to its source
    * record, so the core validator accepts the move. A pointer-form provenance names the new ID.
    */
  def mentionAt(n: Int, overrides: (String, F)*): MatchCandidate = {
    require(n >= 0 && n < 0x1000, n)
    val b = mention(overrides*)
    val leftId = f"mnt1:${0xa000L + n}%032x"
    val rightId = f"mnt1:${0xb000L + n}%032x"
    val id = ok(
      StableIds.matchCandidateId(
        b.subjectKind,
        leftId,
        rightId,
        b.left,
        b.right,
        b.blockingPolicyVersion,
        b.featureSetVersion
      )
    )
    val bp = b.provenance
    val provenance =
      if (bp.sourcesPointer.isEmpty) bp
      else
        ok(
          Provenance.create(
            bp.producer,
            bp.sources,
            Some(MatchCandidate.PointerPrefix + id.value),
            bp.runId,
            bp.policyVersion,
            bp.modelVersion,
            bp.promptVersion,
            bp.textHash
          )
        )
    ok(
      MatchCandidate.create(
        id,
        b.subjectKind,
        leftId,
        rightId,
        b.left,
        b.right,
        b.blockCount,
        b.blockDigest,
        b.blockIds,
        b.exactGroupIds,
        b.exactConflictIds,
        b.features,
        b.blockingPolicyVersion,
        b.featureSetVersion,
        provenance
      )
    )
  }
}
