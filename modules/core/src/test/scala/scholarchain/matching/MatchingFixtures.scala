package scholarchain.matching

import scholarchain.blocking.{BlockingPolicy, CandidateFeatures}
import scholarchain.domain._
import scholarchain.domain.WireValue._

/** SYNTHETIC builders for the match-scoring and adjudication tests (work order 5A-DE-MATCH). Shared
  * test source for core and core212.
  */
object MatchingFixtures {

  def ok[A](result: Either[Vector[ValidationError], A]): A = Fixtures.ok(result)

  def right[L, A](result: Either[L, A]): A =
    result match {
      case Right(a) => a
      case Left(l)  => throw new AssertionError("expected a Right, got " + l)
    }

  // ---- feature statuses --------------------------------------------------------------------------

  type F = (FeatureStatus, Option[Long])
  def p(v: Long): F = (FeatureStatus.Present, Some(v))
  val ml: F = (FeatureStatus.MissingLeft, None)
  val mr: F = (FeatureStatus.MissingRight, None)
  val mb: F = (FeatureStatus.MissingBoth, None)
  val na: F = (FeatureStatus.NotApplicable, None)

  /** Neutral values for every WORK entry of candidate-features-v1 (no DOI, no conflict, no title
    * token, no author, no year). A test overrides the features its case reads.
    */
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

  /** Neutral values for every MENTION entry of candidate-features-v1. */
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

  def featuresOf(
      catalog: Vector[scholarchain.blocking.FeatureSpec],
      values: Map[String, F]
  ): Vector[CandidateFeature] =
    catalog.map { spec =>
      val (s, v) = values(spec.name)
      ok(CandidateFeature.create(spec.name, s, v))
    }

  private def rebuild(base: MatchCandidate, features: Vector[CandidateFeature]): MatchCandidate =
    ok(
      MatchCandidate.create(
        base.candidateId,
        base.subjectKind,
        base.leftId,
        base.rightId,
        base.left,
        base.right,
        base.blockCount,
        base.blockDigest,
        base.blockIds,
        base.exactGroupIds,
        base.exactConflictIds,
        features,
        base.blockingPolicyVersion,
        base.featureSetVersion,
        base.provenance
      )
    )

  /** The catalog partner of one exact-ID flag: PRESENT v pairs with PRESENT 1 - v, and a MISSING_*
    * or other status pairs with the same status (candidate-features-v1 section 3 entries 6 and 7,
    * section 4 entries 9 and 10; record 685 finding 1).
    */
  def complement(f: F): F =
    f match {
      case (FeatureStatus.Present, Some(v)) => p(1L - v)
      case (s, _)                           => (s, None)
    }

  /** Catalog-consistent exact-ID flags: when an override sets exactly one flag of the pair, the
    * other gets its complement with the same status. When both are overridden they are kept as
    * given, so a test can build a pair the catalog does not allow on purpose.
    */
  def withFlagPair(overrides: Seq[(String, F)], a: String, b: String): Seq[(String, F)] = {
    val named = overrides.map(_._1).toSet
    if (named.contains(a) && !named.contains(b))
      overrides :+ (b -> complement(overrides.filter(_._1 == a).last._2))
    else if (named.contains(b) && !named.contains(a))
      overrides :+ (a -> complement(overrides.filter(_._1 == b).last._2))
    else overrides
  }

  /** A WORK candidate (CandidateSamples.workCandidate) carrying the given features. */
  def work(overrides: (String, F)*): MatchCandidate = {
    val unknown = overrides.map(_._1).filterNot(workDefaults.contains)
    require(unknown.isEmpty, "not WORK features: " + unknown)
    val paired = withFlagPair(overrides, "exactId.doiShared", "exactId.doiDisjoint")
    rebuild(
      CandidateSamples.workCandidate,
      featuresOf(CandidateFeatures.workCatalog, workDefaults ++ paired)
    )
  }

  /** A MENTION candidate (CandidateSamples.mentionCandidate) carrying the given features. */
  def mention(overrides: (String, F)*): MatchCandidate = {
    val unknown = overrides.map(_._1).filterNot(mentionDefaults.contains)
    require(unknown.isEmpty, "not MENTION features: " + unknown)
    val paired = withFlagPair(overrides, "exactId.orcidShared", "exactId.orcidDisjoint")
    rebuild(
      CandidateSamples.mentionCandidate,
      featuresOf(CandidateFeatures.mentionCatalog, mentionDefaults ++ paired)
    )
  }

  /** A candidate-features-v2 WORK candidate, for the label refusals. */
  def workV2: MatchCandidate = workV2With()

  /** A candidate-features-v2 WORK candidate carrying the given features (record 695 R1). The
    * exact-ID flags pair as in [[work]]; an override must name a v2 WORK entry with a status that
    * entry allows.
    */
  def workV2With(overrides: (String, F)*): MatchCandidate =
    v2Candidate(
      CandidateSamples.workCandidate,
      CandidateFeatures.workCatalogV2,
      workDefaults ++ Map(
        "venue.nameEqual" -> mb,
        "venue.nameTokenInter" -> mb,
        "venue.nameTokenUnion" -> mb
      ),
      withFlagPair(overrides, "exactId.doiShared", "exactId.doiDisjoint")
    )

  /** A candidate-features-v2 MENTION candidate carrying the given features (record 695 R1). */
  def mentionV2With(overrides: (String, F)*): MatchCandidate =
    v2Candidate(
      CandidateSamples.mentionCandidate,
      CandidateFeatures.mentionCatalogV2,
      mentionDefaults,
      withFlagPair(overrides, "exactId.orcidShared", "exactId.orcidDisjoint")
    )

  /** A (blocking-key-v2, candidate-features-v2) candidate on the sides of `base`. A default whose
    * status the v2 entry does not allow becomes the entry's first allowed status.
    */
  private def v2Candidate(
      base: MatchCandidate,
      catalog: Vector[scholarchain.blocking.FeatureSpec],
      defaults: Map[String, F],
      overrides: Seq[(String, F)]
  ): MatchCandidate = {
    val chosenByTest = overrides.toMap
    val unknown = chosenByTest.keySet.filterNot(n => catalog.exists(_.name == n))
    require(unknown.isEmpty, "not " + base.subjectKind.wire + " v2 features: " + unknown)
    val id = ok(
      StableIds.matchCandidateId(
        base.subjectKind,
        base.leftId,
        base.rightId,
        base.left,
        base.right,
        BlockingPolicy.VersionV2,
        CandidateFeatures.VersionV2
      )
    )
    val values = catalog.map { spec =>
      val chosen = chosenByTest.getOrElse(spec.name, defaults(spec.name))
      require(
        !chosenByTest.contains(spec.name) || spec.allowed.contains(chosen._1),
        spec.name + " does not allow " + chosen._1.wire
      )
      if (spec.allowed.contains(chosen._1)) spec.name -> chosen
      else
        spec.name -> (
          spec.allowed.head,
          if (spec.allowed.head == FeatureStatus.Present) Some(0L) else None
        )
    }.toMap
    val prov = ok(
      Provenance.create(
        base.provenance.producer,
        base.provenance.sources,
        base.provenance.sourcesPointer.map(_ => MatchCandidate.PointerPrefix + id.value),
        base.provenance.runId,
        Some(BlockingPolicy.VersionV2),
        None,
        None,
        None
      )
    )
    ok(
      MatchCandidate.create(
        id,
        base.subjectKind,
        base.leftId,
        base.rightId,
        base.left,
        base.right,
        base.blockCount,
        base.blockDigest,
        base.blockIds,
        base.exactGroupIds,
        base.exactConflictIds,
        featuresOf(catalog, values),
        BlockingPolicy.VersionV2,
        CandidateFeatures.VersionV2,
        prov
      )
    )
  }

  // ---- decision-run inputs ---------------------------------------------------------------------------

  val DblpSha: String = "sha256:" + ("ab" * 32)
  val SourceSha: String = "sha256:" + ("cd" * 32)

  val inputs: DecisionInputs = ok(
    DecisionInputs.create(
      "synthetic-dblp-snapshot-1",
      "synthetic-openalex-snapshot-1",
      BlockingPolicy.Version,
      CandidateFeatures.Version,
      DblpSha,
      SourceSha
    )
  )

  def inputsWith(
      blocking: String = BlockingPolicy.Version,
      features: String = CandidateFeatures.Version,
      dblpSha: String = DblpSha,
      sourceSha: String = SourceSha
  ): DecisionInputs =
    ok(
      DecisionInputs.create(
        "synthetic-dblp-snapshot-1",
        "synthetic-openalex-snapshot-1",
        blocking,
        features,
        dblpSha,
        sourceSha
      )
    )

  def runId(tag: String): RunId = ok(RunId.parse("run-" + ("0" * (32 - tag.length)) + tag))

  val DecisionRun: RunId = runId("5a0d10")
  val OtherDecisionRun: RunId = runId("5a0d11")
  val QueueRun: RunId = runId("5a0e20")

  def decide(c: MatchCandidate): MatchScoringResult =
    right(MatchScoringV1.decide(c, inputs, DecisionRun))

  // ---- frozen vectors ---------------------------------------------------------------------------

  lazy val vectors: WireValue =
    Fixtures.parse(Fixtures.resource("matching/match-scoring-vectors.synthetic.json"))

  def member(v: WireValue, key: String): WireValue =
    v match {
      case WObject(fs) =>
        fs.find(_._1 == key).map(_._2).getOrElse(throw new AssertionError("no member " + key))
      case other => throw new AssertionError("not an object: " + other)
    }

  def items(v: WireValue): Vector[WireValue] =
    v match {
      case WArray(xs) => xs
      case other      => throw new AssertionError("not an array: " + other)
    }

  def str(v: WireValue): String =
    v match {
      case WString(s) => s
      case other      => throw new AssertionError("not a string: " + other)
    }

  def optStr(v: WireValue): Option[String] =
    v match {
      case WNull      => None
      case WString(s) => Some(s)
      case other      => throw new AssertionError("not a string or null: " + other)
    }

  def long(v: WireValue): Long =
    v match {
      case WNumber(t) => t.toLong
      case other      => throw new AssertionError("not a number: " + other)
    }

  def vectorFeatures(key: String): Vector[CandidateFeature] =
    items(member(member(vectors, "inputs"), key)).map { f =>
      val parts = items(f)
      val status = FeatureStatus.fromWire(str(parts(1))).get
      val value = parts(2) match {
        case WNull => None
        case v     => Some(long(v))
      }
      ok(CandidateFeature.create(str(parts(0)), status, value))
    }

  def hex(bytes: Array[Byte]): String = IdHash.hex(bytes)
}
