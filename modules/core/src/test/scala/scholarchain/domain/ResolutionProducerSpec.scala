package scholarchain.domain

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** Producer behaviour of the Phase 5A resolution contracts, part 1 (records 301 and 302).
  *
  *   - Finding 2: every public producer returns a Left, and never throws, for a null argument, a
  *     `Some(null)` (boxed primitives included) and a null list element at any depth, so the
  *     encoder never meets a null. Each group starts from a control that is a Right and encodes.
  *   - Finding 5: list normalization is API behaviour, pinned here as documented: `derived` takes
  *     sets and normalizes them; every other producer normalizes nothing and refuses an unsorted or
  *     repeated list.
  *
  * Shared test source: core (Scala 3) and core212 (Scala 2.12).
  */
class ResolutionProducerSpec extends AnyFunSuite {

  // Erased casts: inside a generic method `null.asInstanceOf[A]` is not unboxed, so these hold a
  // real null even for A = Double, Long or Int.
  private def someNull[A]: Option[A] = Some(null.asInstanceOf[A])
  private def nullIn[A]: Vector[A] = Vector(null.asInstanceOf[A])

  private def refused[A](label: String)(result: => Either[Vector[ValidationError], A]): Unit = {
    val r =
      try result
      catch { case NonFatal(t) => fail(label + ": the producer threw " + t) }
    assert(r.isLeft, label + ": expected a Left, got " + r)
  }

  private def control[T](codec: WireCodec[T])(result: Either[Vector[ValidationError], T]): T = {
    val value = ok(result)
    assert(codec.write(value).nonEmpty)
    value
  }

  private def readGolden[T](codec: WireCodec[T], name: String): T =
    ok(ResolutionWire.decodeLine(codec, goldenBytes(name)))

  // ---- match-decision-v2 ---------------------------------------------------------------------------

  private lazy val mm = readGolden(MatchDecisionV2, "match-decision-v2-mention-mention")
  private lazy val mr = readGolden(MatchDecisionV2, "match-decision-v2-mention-researcher")

  private def pairWith(
      kind: DecisionSubjectKind = mm.subjectKind,
      left: String = mm.leftId,
      right: String = mm.rightId,
      outcome: MatchOutcome = mm.outcome,
      path: MatchPath = mm.matchPath.get,
      candidate: MatchCandidateId = mm.candidateId.get,
      policy: String = mm.decisionPolicyVersion,
      dblp: String = mm.dblpSnapshot,
      openalex: String = mm.openalexSnapshot,
      digest: String = mm.inputDigest,
      rules: Vector[String] = mm.rulesFired,
      scoring: DecisionScoring = mm.scoring,
      provenance: Provenance = mm.provenance
  ) =
    MatchDecisionV2.pair(
      kind,
      left,
      right,
      outcome,
      path,
      candidate,
      policy,
      dblp,
      openalex,
      digest,
      rules,
      scoring,
      provenance
    )

  test("pair producer: null, Some(null) and null elements are a Left, never an exception") {
    assertResult(mm)(control(MatchDecisionV2)(pairWith()))
    val s = mm.scoring
    refused("subjectKind")(pairWith(kind = null))
    refused("leftId")(pairWith(left = null))
    refused("rightId")(pairWith(right = null))
    refused("outcome")(pairWith(outcome = null))
    refused("matchPath")(pairWith(path = null))
    refused("candidateId")(pairWith(candidate = null))
    refused("decisionPolicyVersion")(pairWith(policy = null))
    refused("dblpSnapshot")(pairWith(dblp = null))
    refused("openalexSnapshot")(pairWith(openalex = null))
    refused("inputDigest")(pairWith(digest = null))
    refused("rulesFired")(pairWith(rules = null))
    refused("rulesFired[0]")(pairWith(rules = nullIn))
    refused("scoring")(pairWith(scoring = null))
    refused("reasonCodes")(pairWith(scoring = s.copy(reasonCodes = null)))
    refused("reasonCodes[0]")(pairWith(scoring = s.copy(reasonCodes = nullIn)))
    refused("features")(pairWith(scoring = s.copy(features = null)))
    refused("features[0]")(pairWith(scoring = s.copy(features = nullIn)))
    refused("score")(pairWith(scoring = s.copy(score = null)))
    refused("score Some(null)")(pairWith(scoring = s.copy(score = someNull[Double])))
    refused("thresholdSetVersion")(pairWith(scoring = s.copy(thresholdSetVersion = null)))
    refused("thresholdSetVersion Some(null)")(
      pairWith(scoring = s.copy(thresholdSetVersion = someNull))
    )
    refused("adjudicationRef")(pairWith(scoring = s.copy(adjudicationRef = null)))
    refused("adjudicationRef Some(null)")(pairWith(scoring = s.copy(adjudicationRef = someNull)))
    refused("exactGroupIds")(pairWith(scoring = s.copy(exactGroupIds = null)))
    refused("exactGroupIds[0]")(pairWith(scoring = s.copy(exactGroupIds = nullIn)))
    refused("exactConflictIds")(pairWith(scoring = s.copy(exactConflictIds = null)))
    refused("exactConflictIds[0]")(pairWith(scoring = s.copy(exactConflictIds = nullIn)))
    refused("provenance")(pairWith(provenance = null))
  }

  test("a Some(null) score is refused, not written as 0") {
    val errors = pairWith(scoring = mm.scoring.copy(score = someNull[Double])) match {
      case Left(e)  => e
      case Right(r) => fail("accepted and would write " + MatchDecisionV2.write(r))
    }
    assert(errors.exists(_.path == "score"), errors)
  }

  private def derivedWith(
      mentionId: MentionId = ok(MentionId.parse(mr.leftId)),
      researcher: ResearcherId = ok(ResearcherId.parse(mr.rightId)),
      component: String = ResolutionIds.componentDigest(Vector(mention("d1"), mention("o1"))),
      cited: Vector[MatchDecisionV2Id] = mr.citedDecisionIds.get,
      observations: Vector[ExactObservationId] = mr.anchorObservationIds.get,
      group: Option[ExactGroupId] = mr.anchorGroupId,
      dblp: String = SnapDblp,
      openalex: String = SnapOa,
      provenance: Provenance = mr.provenance
  ) =
    MatchDecisionV2.derived(
      mentionId,
      researcher,
      component,
      cited,
      observations,
      group,
      dblp,
      openalex,
      provenance
    )

  test("derived producer: null, Some(null) and null elements are a Left, never an exception") {
    assertResult(mr)(control(MatchDecisionV2)(derivedWith()))
    refused("mentionId")(derivedWith(mentionId = null))
    refused("researcherId")(derivedWith(researcher = null))
    refused("componentDigest")(derivedWith(component = null))
    refused("citedDecisionIds")(derivedWith(cited = null))
    refused("citedDecisionIds[0]")(derivedWith(cited = nullIn))
    refused("anchorObservationIds")(derivedWith(observations = null))
    refused("anchorObservationIds[0]")(derivedWith(observations = nullIn))
    refused("anchorGroupId")(derivedWith(group = null))
    refused("anchorGroupId Some(null)")(derivedWith(group = someNull))
    refused("dblpSnapshot")(derivedWith(dblp = null))
    refused("openalexSnapshot")(derivedWith(openalex = null))
    refused("provenance")(derivedWith(provenance = null))
  }

  // ---- researcher-membership-v1 --------------------------------------------------------------------

  private lazy val mapped = readGolden(ResearcherMembership, "researcher-membership-mapped")
  private lazy val conflict = readGolden(ResearcherMembership, "researcher-membership-conflict")

  private def membershipWith(
      base: ResearcherMembership,
      mention: MentionId = null,
      work: WorkId = null,
      source: SourceType = null,
      position: Long = -1L,
      mentionClass: MentionClass = null,
      reasons: Vector[String] = null,
      researcherId: Option[ResearcherId] = null,
      componentDigest: Option[String] = null,
      accepted: Vector[MatchDecisionV2Id] = null,
      blockingChecks: Option[Vector[ContradictionCheck]] = null,
      rulesFired: Option[Vector[String]] = null,
      observations: Option[Vector[ExactObservationId]] = null,
      group: Option[ExactGroupId] = null,
      provenance: Provenance = null,
      nulls: Set[String] = Set.empty
  ) = {
    // A parameter left at its default takes the base record's value, unless its name is in
    // `nulls`, which passes the null itself.
    def pick[A](name: String, arg: A, fromBase: A): A =
      if (nulls(name)) null.asInstanceOf[A] else if (arg == null) fromBase else arg
    ResearcherMembership.create(
      pick("mentionId", mention, base.mentionId),
      pick("workId", work, base.workId),
      pick("source", source, base.source),
      if (position < 0L) base.position else position,
      pick("class", mentionClass, base.mentionClass),
      pick("reasons", reasons, base.reasons),
      pick("researcherId", researcherId, base.researcherId),
      pick("componentDigest", componentDigest, base.componentDigest),
      pick("acceptedDecisionIds", accepted, base.acceptedDecisionIds),
      pick("blockingChecks", blockingChecks, base.blockingChecks),
      pick("rulesFired", rulesFired, base.rulesFired),
      pick("anchorObservationIds", observations, base.anchorObservationIds),
      pick("anchorGroupId", group, base.anchorGroupId),
      pick("provenance", provenance, base.provenance)
    )
  }

  test("membership producer: null, Some(null) and null elements are a Left, never an exception") {
    assertResult(mapped)(control(ResearcherMembership)(membershipWith(mapped)))
    assertResult(conflict)(control(ResearcherMembership)(membershipWith(conflict)))
    ResearcherMembership.Members
      .filterNot(m => m == "schemaVersion" || m == "position")
      .foreach { m =>
        refused("mapped " + m + " null")(membershipWith(mapped, nulls = Set(m)))
        refused("conflict " + m + " null")(membershipWith(conflict, nulls = Set(m)))
      }
    refused("reasons[0]")(membershipWith(conflict, reasons = nullIn))
    refused("researcherId Some(null)")(membershipWith(mapped, researcherId = someNull))
    refused("componentDigest Some(null)")(membershipWith(mapped, componentDigest = someNull))
    refused("acceptedDecisionIds[0]")(membershipWith(mapped, accepted = nullIn))
    refused("blockingChecks Some(null)")(membershipWith(conflict, blockingChecks = someNull))
    refused("blockingChecks[0]")(membershipWith(conflict, blockingChecks = Some(nullIn)))
    refused("rulesFired Some(null)")(membershipWith(mapped, rulesFired = someNull))
    refused("rulesFired[0]")(membershipWith(mapped, rulesFired = Some(nullIn)))
    refused("anchorObservationIds Some(null)")(membershipWith(mapped, observations = someNull))
    refused("anchorObservationIds[0]")(membershipWith(mapped, observations = Some(nullIn)))
    refused("anchorGroupId Some(null)")(membershipWith(mapped, group = someNull))
  }

  test("membership producer normalizes nothing: unsorted or repeated lists are a Left") {
    val reasons = conflict.reasons
    assert(reasons.size == 2)
    refused("reasons reversed")(membershipWith(conflict, reasons = reasons.reverse))
    refused("reasons repeated")(membershipWith(conflict, reasons = reasons :+ reasons.last))
    val checks = conflict.blockingChecks.get
    refused("blockingChecks reversed")(
      membershipWith(conflict, blockingChecks = Some(checks.reverse))
    )
    val accepted = mapped.acceptedDecisionIds
    refused("acceptedDecisionIds repeated")(membershipWith(mapped, accepted = accepted ++ accepted))
    val obs = mapped.anchorObservationIds.get
    refused("anchorObservationIds reversed")(
      membershipWith(mapped, observations = Some(obs.reverse))
    )
  }

  // ---- review-queue-item-v1 ------------------------------------------------------------------------

  private lazy val blocked = readGolden(ReviewQueueItem, "review-queue-item-component-blocked")
  private lazy val split = readGolden(ReviewQueueItem, "review-queue-item-orcid-split")

  private def blockedWith(
      members: Vector[MentionId] = blocked.memberMentionIds.get,
      accepted: Vector[MatchDecisionV2Id] = blocked.acceptedDecisionIds.get,
      checks: Vector[ContradictionCheck] = blocked.firedChecks.get,
      facts: Vector[ReviewFact] = blocked.facts.get,
      provenance: Provenance = blocked.provenance
  ) = ReviewQueueItem.componentBlocked(members, accepted, checks, facts, provenance)

  private def splitWith(
      researchers: Vector[ResearcherId] = split.researcherIds.get,
      observations: Vector[ExactObservationId] = split.orcidObservationIds.get,
      provenance: Provenance = split.provenance
  ) = ReviewQueueItem.orcidSplit(researchers, observations, provenance)

  test("review item producers: null, Some(null) and null elements are a Left, never an exception") {
    assertResult(blocked)(control(ReviewQueueItem)(blockedWith()))
    assertResult(split)(control(ReviewQueueItem)(splitWith()))
    refused("memberMentionIds")(blockedWith(members = null))
    refused("memberMentionIds[0]")(blockedWith(members = nullIn))
    refused("acceptedDecisionIds")(blockedWith(accepted = null))
    refused("acceptedDecisionIds[0]")(blockedWith(accepted = nullIn))
    refused("firedChecks")(blockedWith(checks = null))
    refused("firedChecks[0]")(blockedWith(checks = nullIn))
    refused("facts")(blockedWith(facts = null))
    refused("facts[0]")(blockedWith(facts = nullIn))
    refused("provenance")(blockedWith(provenance = null))
    refused("researcherIds")(splitWith(researchers = null))
    refused("researcherIds[0]")(splitWith(researchers = nullIn))
    refused("orcidObservationIds")(splitWith(observations = null))
    refused("orcidObservationIds[0]")(splitWith(observations = nullIn))
    refused("split provenance")(splitWith(provenance = null))
    assert(ReviewQueueItem.componentBlockedId(null).isLeft)
    assert(ReviewQueueItem.componentBlockedId(nullIn).isLeft)
  }

  test("review facts: a null at any depth of a fact is a Left, never an exception") {
    import ReviewFact._
    val work = ok(WorkId.parse("openalex:W9000000101"))
    val decisions = blocked.acceptedDecisionIds.get
    val digests = Vector("0" * 64, "1" * 64)
    def item(fact: ReviewFact, check: ContradictionCheck) =
      blockedWith(checks = Vector(check), facts = Vector(fact))
    // One control per fact shape: each is a Right and encodes.
    Vector[(ReviewFact, ContradictionCheck)](
      (Decisions(ContradictionCheck.C1, decisions), ContradictionCheck.C1),
      (SharedWorks(Vector(SharedWork(work, Vector(0L, 2L)))), ContradictionCheck.C3),
      (DistinctValues(ContradictionCheck.C4, "orcid", 2L), ContradictionCheck.C4),
      (Oversize(1025L, 1024L), ContradictionCheck.C6),
      (AnchorShared(Vector(AnchorShare("openalex-author", digests))), ContradictionCheck.C7),
      (Suffixes("homonymSuffix", 2L), ContradictionCheck.C8)
    ).foreach { case (f, c) => control(ReviewQueueItem)(item(f, c)) }
    val hostile = Vector[(String, ReviewFact, ContradictionCheck)](
      ("Decisions.check", Decisions(null, decisions), ContradictionCheck.C1),
      ("Decisions.decisionIds", Decisions(ContradictionCheck.C1, null), ContradictionCheck.C1),
      ("Decisions.decisionIds[0]", Decisions(ContradictionCheck.C1, nullIn), ContradictionCheck.C1),
      ("SharedWorks.works", SharedWorks(null), ContradictionCheck.C3),
      ("SharedWorks.works[0]", SharedWorks(nullIn), ContradictionCheck.C3),
      (
        "SharedWork.workId",
        SharedWorks(Vector(SharedWork(null, Vector(0L)))),
        ContradictionCheck.C3
      ),
      ("SharedWork.positions", SharedWorks(Vector(SharedWork(work, null))), ContradictionCheck.C3),
      (
        "SharedWork.positions[0]",
        SharedWorks(Vector(SharedWork(work, nullIn[Long]))),
        ContradictionCheck.C3
      ),
      ("DistinctValues.check", DistinctValues(null, "orcid", 2L), ContradictionCheck.C4),
      (
        "DistinctValues.namespace",
        DistinctValues(ContradictionCheck.C4, null, 2L),
        ContradictionCheck.C4
      ),
      ("AnchorShared.entries", AnchorShared(null), ContradictionCheck.C7),
      ("AnchorShared.entries[0]", AnchorShared(nullIn), ContradictionCheck.C7),
      (
        "AnchorShare.namespace",
        AnchorShared(Vector(AnchorShare(null, digests))),
        ContradictionCheck.C7
      ),
      (
        "AnchorShare.componentDigests",
        AnchorShared(Vector(AnchorShare("openalex-author", null))),
        ContradictionCheck.C7
      ),
      (
        "AnchorShare.componentDigests[0]",
        AnchorShared(Vector(AnchorShare("openalex-author", nullIn))),
        ContradictionCheck.C7
      ),
      ("Suffixes.field", Suffixes(null, 2L), ContradictionCheck.C8)
    )
    hostile.foreach { case (label, f, c) => refused(label)(item(f, c)) }
  }

  test("review item producers normalize nothing: unsorted or repeated lists are a Left") {
    val members = blocked.memberMentionIds.get
    refused("memberMentionIds reversed")(blockedWith(members = members.reverse))
    refused("memberMentionIds repeated")(blockedWith(members = members :+ members.head))
    val accepted = blocked.acceptedDecisionIds.get
    refused("acceptedDecisionIds reversed")(blockedWith(accepted = accepted.reverse))
    val checks = blocked.firedChecks.get
    refused("firedChecks reversed")(
      blockedWith(checks = checks.reverse, facts = blocked.facts.get.reverse)
    )
    val researchers = split.researcherIds.get
    refused("researcherIds reversed")(splitWith(researchers = researchers.reverse))
    refused("researcherIds repeated")(splitWith(researchers = researchers :+ researchers.head))
    val observations = split.orcidObservationIds.get
    refused("orcidObservationIds reversed")(splitWith(observations = observations.reverse))
  }

  test("the derived producer is the one that normalizes: OC-5 takes its lists as sets") {
    val cited = mr.citedDecisionIds.get
    val observations = mr.anchorObservationIds.get
    assertResult(mr)(ok(derivedWith(cited = cited ++ cited, observations = observations.reverse)))
    val pairRules = Vector("b", "a", "b")
    assertResult(pairRules, "pair keeps rulesFired as given")(
      ok(pairWith(rules = pairRules)).rulesFired.toVector
    )
    val groups = mm.scoring.exactGroupIds
    refused("pair exactGroupIds repeated")(
      pairWith(scoring = mm.scoring.copy(exactGroupIds = groups ++ groups))
    )
  }

  // ---- researcher-count-v1 -------------------------------------------------------------------------

  test("count producer: null and null elements at any depth are a Left, never an exception") {
    val h = ResolutionCountSamples.header
    val rows = ResolutionCountSamples.rows
    val p = ok(ResolutionOutputs.countProvenance(Rid))
    control(ResearcherCount)(ResearcherCount.create(h, rows, p))
    def withHeader(x: CountHeader) = ResearcherCount.create(x, rows, p)
    def withRow(f: CountRow => CountRow) =
      ResearcherCount.create(h, rows.init :+ f(rows.last), p)
    val up = h.upstreams.head
    def withUp(u: CountUpstream) = withHeader(h.copy(upstreams = u +: h.upstreams.tail))
    refused("header")(ResearcherCount.create(null, rows, p))
    refused("rows")(ResearcherCount.create(h, null, p))
    refused("rows[0]")(ResearcherCount.create(h, nullIn, p))
    refused("provenance")(ResearcherCount.create(h, rows, null))
    refused("dblpSnapshot")(withHeader(h.copy(dblpSnapshot = null)))
    refused("openalexSnapshot")(withHeader(h.copy(openalexSnapshot = null)))
    refused("upstreams")(withHeader(h.copy(upstreams = null)))
    refused("upstreams[0]")(withHeader(h.copy(upstreams = nullIn)))
    refused("upstream role")(withUp(up.copy(role = null)))
    refused("upstream runId")(withUp(up.copy(runId = null)))
    refused("upstream completionSha256")(withUp(up.copy(completionSha256 = null)))
    refused("upstream evidenceClass")(withUp(up.copy(evidenceClass = null)))
    refused("upstream labels")(withUp(up.copy(labels = null)))
    refused("upstream labels[0]")(withUp(up.copy(labels = up.labels.map(_ => null: String))))
    refused("resolution runId")(withHeader(h.copy(resolutionRunId = null)))
    refused("resolution policyVersion")(withHeader(h.copy(resolutionPolicyVersion = null)))
    refused("resolution policySha256")(withHeader(h.copy(policySha256 = null)))
    refused("resolution evidenceClass")(withHeader(h.copy(resolutionEvidenceClass = null)))
    refused("options")(withHeader(h.copy(options = null)))
    refused("options[0]")(withHeader(h.copy(options = null +: h.options.tail)))
    refused("maxClusterMembers")(withHeader(h.copy(maxClusterMembers = null)))
    refused("counters")(withHeader(h.copy(counters = null)))
    refused("counters[0]")(withHeader(h.copy(counters = null +: h.counters.tail)))
    refused("counter token")(
      withHeader(h.copy(counters = CountEntry(null, "0") +: h.counters.tail))
    )
    val c0 = h.counters.head
    refused("counter value")(
      withHeader(h.copy(counters = c0.copy(value = null) +: h.counters.tail))
    )
    refused("row name")(withRow(_.copy(row = null)))
    refused("row cells")(withRow(_.copy(cells = null)))
    refused("row cell value")(withRow(r => r.copy(cells = r.cells.updated("mentions", null))))
    refused("row breakdown")(withRow(_.copy(conflictByReason = null)))
    refused("row breakdown[0]")(
      withRow(r => r.copy(conflictByCheck = null +: r.conflictByCheck.tail))
    )
    refused("row breakdown value")(
      withRow(r => r.copy(unresolvedByReason = r.unresolvedByReason.map(e => e.copy(value = null))))
    )
    refused("row breakdown token")(
      withRow(r => r.copy(uncoveredByReason = r.uncoveredByReason.map(e => e.copy(token = null))))
    )
    refused("row histogram")(withRow(_.copy(histogram = null)))
    refused("row histogram[0]")(withRow(_.copy(histogram = nullIn)))
    refused("histogram memberCount")(withRow(_.copy(histogram = Vector(HistogramEntry(null, "1")))))
    refused("histogram researchers")(withRow(_.copy(histogram = Vector(HistogramEntry("2", null)))))
  }

  // ---- decision-run-completion-v1 ------------------------------------------------------------------

  test("Dc producer: null, Some(null) and null elements are a Left, never an exception") {
    val d = ResolutionDocumentSamples.completion
    control(DecisionRunCompletion)(
      DecisionRunCompletion.create(
        d.runId,
        d.snapshot,
        d.decisionPolicyVersion,
        d.evidenceClass,
        d.files,
        d.candidate,
        d.upstreams,
        d.records,
        d.producer,
        d.jobs
      )
    )
    def dcWith(
        runId: RunId = d.runId,
        snapshot: String = d.snapshot,
        policy: String = d.decisionPolicyVersion,
        evidence: String = d.evidenceClass,
        files: Vector[DcListedFile] = d.files,
        candidate: DcCandidateEntry = d.candidate,
        upstreams: Vector[DcRoleEntry] = d.upstreams,
        producer: String = d.producer,
        jobs: Vector[DcJob] = d.jobs
    ) =
      DecisionRunCompletion.create(
        runId,
        snapshot,
        policy,
        evidence,
        files,
        candidate,
        upstreams,
        d.records,
        producer,
        jobs
      )
    val f = d.files.head
    val c = d.candidate
    val u = d.upstreams.head
    val identifier = d.upstreams(1)
    def withUp(x: DcRoleEntry) = dcWith(upstreams = x +: d.upstreams.tail)
    def withIdentifier(x: DcRoleEntry) = dcWith(upstreams = d.upstreams.updated(1, x))
    refused("runId")(dcWith(runId = null))
    refused("snapshot")(dcWith(snapshot = null))
    refused("decisionPolicyVersion")(dcWith(policy = null))
    refused("evidenceClass")(dcWith(evidence = null))
    refused("files")(dcWith(files = null))
    refused("files[0]")(dcWith(files = nullIn))
    refused("file path")(dcWith(files = Vector(f.copy(path = null))))
    refused("file sha256")(dcWith(files = Vector(f.copy(sha256 = null))))
    refused("candidate")(dcWith(candidate = null))
    refused("candidate runId")(dcWith(candidate = c.copy(runId = null)))
    refused("candidate snapshot")(dcWith(candidate = c.copy(snapshot = null)))
    refused("candidate runDir")(dcWith(candidate = c.copy(runDir = null)))
    refused("candidate blocking")(dcWith(candidate = c.copy(blockingPolicyVersion = null)))
    refused("candidate features")(dcWith(candidate = c.copy(featureSetVersion = null)))
    refused("candidate evidence")(dcWith(candidate = c.copy(evidenceClass = null)))
    refused("candidate sha")(dcWith(candidate = c.copy(completionSha256 = null)))
    refused("upstreams")(dcWith(upstreams = null))
    refused("upstreams[0]")(dcWith(upstreams = null +: d.upstreams.tail))
    refused("upstream role")(withUp(u.copy(role = null)))
    refused("upstream runId")(withUp(u.copy(runId = null)))
    refused("upstream snapshot")(withUp(u.copy(snapshot = null)))
    refused("upstream runDir")(withUp(u.copy(runDir = null)))
    refused("upstream policyVersion")(withUp(u.copy(policyVersion = null)))
    refused("upstream policyVersion Some(null)")(withUp(u.copy(policyVersion = someNull)))
    refused("IDENTIFIER policyVersion Some(null)")(
      withIdentifier(identifier.copy(policyVersion = someNull))
    )
    refused("upstream evidenceClass")(withUp(u.copy(evidenceClass = null)))
    refused("upstream completionSha256")(withUp(u.copy(completionSha256 = null)))
    refused("producer")(dcWith(producer = null))
    refused("jobs")(dcWith(jobs = null))
    refused("jobs[0]")(dcWith(jobs = nullIn))
    refused("job name")(dcWith(jobs = Vector(DcJob(null, IdHash.textHash("j")))))
    refused("job sha")(dcWith(jobs = Vector(DcJob("J", null))))
  }

  // ---- researcher-resolution-run-config-v1 ---------------------------------------------------------

  test("CFG producer: nulls and unwritable kept JSON are a Left; decoding is unchanged (B-1)") {
    val g = ResolutionDocumentSamples.config
    def cfgWith(
        decision: Vector[RunConfigEntry] = g.decision,
        options: Vector[WireValue] = g.identityOptions,
        max: Option[WireValue] = g.maxClusterMembers,
        others: Vector[WireValue] = g.otherInputs
    ) =
      ResolutionRunConfig.create(
        decision,
        g.candidate,
        g.identifier,
        g.dblpExtract,
        g.sourceNormalize,
        options,
        max,
        others
      )
    assertResult(g)(control(ResolutionRunConfig)(cfgWith()))
    val e = g.decision.head
    refused("slot")(cfgWith(decision = null))
    refused("slot[0]")(cfgWith(decision = nullIn))
    refused("runDir")(cfgWith(decision = Vector(e.copy(runDir = null))))
    refused("runId")(cfgWith(decision = Vector(e.copy(runId = null))))
    refused("snapshot")(cfgWith(decision = Vector(e.copy(snapshot = null))))
    refused("identityOptions")(cfgWith(options = null))
    refused("maxClusterMembers")(cfgWith(max = null))
    refused("maxClusterMembers Some(null)")(cfgWith(max = someNull))
    refused("otherInputs")(cfgWith(others = null))
    val hostile = Vector[(String, WireValue)](
      "null element" -> null,
      "WString(null)" -> WString(null),
      "WNumber(null)" -> WNumber(null),
      "WArray(null)" -> WArray(null),
      "WObject(null)" -> WObject(null),
      "a null member" -> WObject(Vector(null)),
      "a null key" -> WObject(Vector((null, WNull))),
      "a nested null" -> WArray(Vector(WObject(Vector("k" -> WArray(Vector(WString(null))))))),
      "a repeated key" -> WObject(Vector("k" -> WNull, "k" -> WBool(true))),
      "leading zero" -> WNumber("01"),
      "two numbers" -> WNumber("1 2"),
      "a plus sign" -> WNumber("+1"),
      "NaN" -> WNumber("NaN"),
      "empty number" -> WNumber(""),
      "a lone surrogate" -> WString("\ud800")
    )
    hostile.foreach { case (label, v) =>
      refused("identityOptions " + label)(cfgWith(options = Vector(v)))
      refused("otherInputs " + label)(cfgWith(others = Vector(v)))
      if (v != null) refused("maxClusterMembers " + label)(cfgWith(max = Some(v)))
    }
    // Every hand-built tree that is strict JSON is still kept, and reads back unchanged.
    val kept = Vector[WireValue](
      WNumber("-1.5e+3"),
      WNumber("0"),
      WNumber("1024.0"),
      WNull,
      WBool(false),
      WObject(
        Vector("a" -> WArray(Vector(WNumber("1"), WString("x"))), "b" -> WObject(Vector.empty))
      )
    )
    val built = control(ResolutionRunConfig)(cfgWith(options = kept, others = kept))
    assertResult(built)(ok(ResolutionRunConfig.read(ResolutionRunConfig.write(built))))
  }

  // ---- builders of the frozen authorship-v1 and researcher-v1 outputs ------------------------------

  test("output builders: null and Some(null) are a Left, never an exception") {
    val w = ok(WorkId.parse("dblp:conf/synthetic/Resolve2024"))
    val m = mention("d1")
    def authorshipWith(
        work: WorkId = w,
        mentionId: MentionId = m,
        year: Option[Int] = Some(2024),
        researcher: Option[ResearcherId] = Some(Researcher),
        resolution: Option[MatchOutcome] = Some(MatchOutcome.Accepted),
        source: SourceRef = dblpSource(),
        run: RunId = Rid
    ) = ResolutionOutputs.authorship(work, mentionId, 0, year, researcher, resolution, source, run)
    control(AuthorshipRecord)(authorshipWith())
    refused("workId")(authorshipWith(work = null))
    refused("mentionId")(authorshipWith(mentionId = null))
    refused("year")(authorshipWith(year = null))
    refused("year Some(null)")(authorshipWith(year = someNull[Int]))
    refused("researcherId")(authorshipWith(researcher = null))
    refused("researcherId Some(null)")(authorshipWith(researcher = someNull))
    refused("resolution")(authorshipWith(resolution = null))
    refused("resolution Some(null)")(authorshipWith(researcher = None, resolution = someNull))
    refused("source")(authorshipWith(source = null))
    refused("runId")(authorshipWith(run = null))
    control(CanonicalResearcher)(ResolutionOutputs.researcherRow("Ada", Vector("A."), Author, Rid))
    refused("displayName")(ResolutionOutputs.researcherRow(null, Vector("A."), Author, Rid))
    refused("nameVariants")(ResolutionOutputs.researcherRow("Ada", null, Author, Rid))
    refused("nameVariants[0]")(ResolutionOutputs.researcherRow("Ada", nullIn, Author, Rid))
    refused("anchor")(ResolutionOutputs.researcherRow("Ada", Vector("A."), null, Rid))
    refused("run")(ResolutionOutputs.researcherRow("Ada", Vector("A."), Author, null))
    refused("mentionProvenance source")(ResolutionOutputs.mentionProvenance(null, Rid))
    refused("mentionProvenance run")(ResolutionOutputs.mentionProvenance(dblpSource(), null))
    refused("researcherProvenance")(ResolutionOutputs.researcherProvenance(null, Rid))
    refused("researcherProvenance run")(ResolutionOutputs.researcherProvenance(Researcher, null))
    refused("reviewItemProvenance")(ResolutionOutputs.reviewItemProvenance(null, Rid))
    refused("countProvenance")(ResolutionOutputs.countProvenance(null))
  }
}
