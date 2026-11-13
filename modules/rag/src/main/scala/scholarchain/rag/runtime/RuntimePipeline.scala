package scholarchain.rag.runtime

import java.time.Instant

import scala.util.boundary
import scala.util.boundary.break
import scala.util.control.NonFatal

import scholarchain.domain.*

/** Everything one run produced, stage by stage. `answer` is None exactly when `failure` is set. */
final case class RuntimeResult(
    request: PlanRequest,
    questionId: Option[String],
    injectionCases: Vector[String],
    plan: Option[RuntimePlan],
    planError: Option[PlanError],
    resolution: Option[Resolution],
    metrics: Option[MetricsRetrieval],
    paths: Option[PathRetrieval],
    communities: Option[CommunityRetrieval],
    semantic: Option[SemanticRetrieval],
    evidence: Option[EvidenceSet],
    injectionPremises: Vector[InjectionPremise],
    synthesisAttempts: Vector[SynthesisAttempt],
    candidates: Vector[CandidateClaim],
    verdicts: Vector[ClaimVerdict],
    answer: Option[AnswerResponse],
    abstentionReason: Option[AbstentionReason],
    failure: Option[RuntimeFailure],
    audit: QueryAuditRecord
)

/** The one orchestrator that composes the stages: plan -> resolve -> metrics -> paths ->
  * communities -> semantic -> evidence -> synthesis -> verification -> answer -> audit. Every stage
  * runs under its configured timeout.
  */
final class RuntimePipeline(
    val config: RuntimeConfig,
    val fixture: RuntimeFixture,
    graphStores: GraphStoreFactory,
    registry: IdentityRegistryPort,
    semanticSource: SemanticContextSource,
    synthesizer: AnswerSynthesizer,
    val faults: FaultInjector,
    clock: () => Instant = () => Instant.now()
) {
  val planner = new QueryPlanner(config, fixture)
  val resolver = new ResearcherResolver(registry)
  val metricsStage = new CollaborationMetricsStage
  val pathStage = new PathFinderStage
  val communityStage = new CommunityAnalystStage
  val semanticStage = new SemanticContextStage
  val builder = new EvidenceBuilder(config, fixture)
  val verifier = new ClaimVerifier(fixture.researchers)
  val renderer = new AnswerRenderer(fixture.researchers)

  private final class State(
      val request: PlanRequest,
      val questionId: Option[String],
      val injections: Vector[CandidateInjection]
  ) {
    var plan: Option[RuntimePlan] = None
    var planError: Option[PlanError] = None
    var resolution: Option[Resolution] = None
    var metrics: Option[MetricsRetrieval] = None
    var paths: Option[PathRetrieval] = None
    var communities: Option[CommunityRetrieval] = None
    var semantic: Option[SemanticRetrieval] = None
    var evidence: Option[EvidenceSet] = None
    var premises: Vector[InjectionPremise] = Vector.empty
    var attempts: Vector[SynthesisAttempt] = Vector.empty
    var candidates: Vector[CandidateClaim] = Vector.empty
    var verdicts: Vector[ClaimVerdict] = Vector.empty
    var answer: Option[AnswerResponse] = None
    var abstention: Option[AbstentionReason] = None
    var failure: Option[RuntimeFailure] = None
    var stage: StageName = StageName.PLAN
  }

  /** Runs one question. `injections` are added to the synthesis output (the §8.6 hook). */
  def run(
      request: PlanRequest,
      injections: Vector[CandidateInjection] = Vector.empty,
      questionId: Option[String] = None
  ): RuntimeResult = {
    val started = clock()
    val runner = new StageRunner(config, faults)
    val st = new State(request, questionId, injections)
    try {
      boundary {
        try {
          def stop(f: RuntimeFailure): Nothing = { st.failure = Some(f); break() }
          def skipRest(from: Seq[StageName], why: String): Unit =
            from.foreach(s => runner.skip(s, why))

          // PLAN
          st.stage = StageName.PLAN
          val plan = runner.run(StageName.PLAN)(Right(planner.plan(request))) match {
            case Right(Right(p)) => p
            case Right(Left(pe)) =>
              st.planError = Some(pe)
              stop(
                RuntimeFailure(
                  RuntimeErrorCode.PLAN_REJECTED,
                  StageName.PLAN,
                  pe.code.toString + " " + pe.field + ": " + pe.message,
                  Some(pe)
                )
              )
            case Left(f) => stop(f)
          }
          st.plan = Some(plan)

          // RESOLUTION
          st.stage = StageName.RESOLUTION
          val resolution = runner.run(StageName.RESOLUTION)(
            resolver.resolve(plan).left.map(StoreFailures.toFailure(StageName.RESOLUTION))
          ) match {
            case Right(r) => r
            case Left(f)  => stop(f)
          }
          st.resolution = Some(resolution)
          val ports = graphStores.bind(plan.binding)

          // Runs inside the EVIDENCE stage body, so it returns an Either and never breaks.
          def identities(
              ids: Vector[ResearcherId]
          ): Either[RuntimeFailure, Vector[FixtureResearcher]] =
            ids.distinct.foldLeft[Either[RuntimeFailure, Vector[FixtureResearcher]]](
              Right(Vector.empty)
            ) { (acc, id) =>
              acc.flatMap(found =>
                registry
                  .byId(id)
                  .left
                  .map(StoreFailures.toFailure(StageName.EVIDENCE))
                  .map(found ++ _)
              )
            }

          def buildEvidence(
              identityIds: Vector[ResearcherId],
              det: Vector[EvidenceRecord],
              sem: Vector[EvidenceRecord]
          ): EvidenceSet =
            runner.run(StageName.EVIDENCE)(
              identities(identityIds).flatMap(rs =>
                builder.build(
                  plan,
                  resolution,
                  det ++ rs.map(builder.catalogue.identity(fixture.boundRun, _)),
                  sem
                )
              )
            ) match {
              case Right(e) => e
              case Left(f)  => stop(f)
            }

          def abstain(reason: AbstentionReason, ev: EvidenceSet): Nothing = {
            st.stage = StageName.ANSWER
            st.evidence = Some(ev)
            st.abstention = Some(reason)
            val summary = renderer.abstentionSummary(reason, plan, Some(resolution), ev)
            st.answer =
              Some(assemble(plan, ev, summary, Vector.empty, Vector.empty, abstained = true))
            break()
          }

          val cat = builder.catalogue

          // Abstention before retrieval: a missing or ambiguous identity is never guessed.
          if (resolution.missing.nonEmpty) {
            skipRest(
              Seq(StageName.METRICS, StageName.PATHS, StageName.COMMUNITIES, StageName.SEMANTIC),
              "abstained: missing identity"
            )
            val ev = buildEvidence(Vector.empty, Vector.empty, Vector.empty)
            skipRest(
              Seq(StageName.SYNTHESIS, StageName.VERIFICATION),
              "abstained: missing identity"
            )
            abstain(AbstentionReason.MISSING_IDENTITY, ev)
          }
          if (resolution.ambiguous.nonEmpty) {
            runner.skip(StageName.METRICS, "abstained: ambiguous identity")
            val candidateIds = resolution.ambiguous.flatMap(_.candidates.map(_.researcherId))
            val ctxPaths = runner.run(StageName.PATHS)(
              pathStage.candidateContext(candidateIds, ports.paths)
            ) match {
              case Right(p) => p
              case Left(f)  => stop(f)
            }
            st.paths = Some(ctxPaths)
            skipRest(
              Seq(StageName.COMMUNITIES, StageName.SEMANTIC),
              "abstained: ambiguous identity"
            )
            val ids =
              candidateIds ++ ctxPaths.edges.flatMap(e => Vector(e.researcherA, e.researcherB))
            val ev = buildEvidence(
              (candidateIds ++ ids.sortBy(_.value)(UnsignedUtf8.ordering)).distinct,
              ctxPaths.edges.map(cat.edge(plan.binding, _)),
              Vector.empty
            )
            skipRest(
              Seq(StageName.SYNTHESIS, StageName.VERIFICATION),
              "abstained: ambiguous identity"
            )
            abstain(AbstentionReason.AMBIGUOUS_IDENTITY, ev)
          }
          if (resolution.topic.decision == TopicDecision.UNRESOLVED) {
            skipRest(
              Seq(StageName.METRICS, StageName.PATHS, StageName.COMMUNITIES),
              "abstained: topic filter cannot be applied"
            )
            val qs =
              semanticStage.queries(plan, resolution.topic.constraint, Vector.empty, Vector.empty)
            val sem = runner.run(StageName.SEMANTIC)(
              semanticStage
                .retrieve(qs, plan, semanticSource)
                .left
                .map(StoreFailures.toFailure(StageName.SEMANTIC))
            )
            st.semantic = Some(semanticResult(sem, qs, plan, runner))
            val ev =
              buildEvidence(Vector.empty, Vector.empty, st.semantic.get.items.map(cat.semantic))
            skipRest(
              Seq(StageName.SYNTHESIS, StageName.VERIFICATION),
              "abstained: topic filter cannot be applied"
            )
            abstain(AbstentionReason.TOPIC_UNSUPPORTED, ev)
          }

          // METRICS
          st.stage = StageName.METRICS
          val resolved = resolution.resolvedIds
          val metrics = runner.run(StageName.METRICS)(
            metricsStage.retrieve(plan, resolved, ports.metrics)
          ) match {
            case Right(m) => m
            case Left(f)  => stop(f)
          }
          st.metrics = Some(metrics)
          if (metrics.populationMissing) {
            skipRest(
              Seq(StageName.PATHS, StageName.COMMUNITIES, StageName.SEMANTIC),
              "abstained: population record missing for the window"
            )
            val ev = buildEvidence(Vector.empty, Vector.empty, Vector.empty)
            skipRest(
              Seq(StageName.SYNTHESIS, StageName.VERIFICATION),
              "abstained: population record missing for the window"
            )
            abstain(AbstentionReason.POPULATION_UNAVAILABLE, ev)
          }
          if (metrics.noDataForWindow) {
            skipRest(
              Seq(StageName.PATHS, StageName.COMMUNITIES, StageName.SEMANTIC),
              "abstained: no metric records for the window"
            )
            val ev = buildEvidence(Vector.empty, Vector.empty, Vector.empty)
            skipRest(
              Seq(StageName.SYNTHESIS, StageName.VERIFICATION),
              "abstained: no metric records for the window"
            )
            abstain(AbstentionReason.NO_WINDOW_DATA, ev)
          }

          // PATHS
          st.stage = StageName.PATHS
          val paths =
            if (plan.kind == QuestionKind.PAIR_CONNECTIVITY)
              runner.run(StageName.PATHS)(pathStage.retrieve(plan, resolved, ports.paths)) match {
                case Right(p) => p
                case Left(f)  => stop(f)
              }
            else {
              runner.skip(StageName.PATHS, "not requested by the plan");
              PathRetrieval(Vector.empty, Vector.empty, Vector.empty)
            }
          st.paths = Some(paths)

          // COMMUNITIES
          st.stage = StageName.COMMUNITIES
          val communities =
            if (plan.kind == QuestionKind.BREADTH_RANKING) {
              runner.skip(StageName.COMMUNITIES, "not requested by the plan")
              CommunityRetrieval(Vector.empty, Vector.empty, Vector.empty, Vector.empty)
            } else
              runner.run(StageName.COMMUNITIES)(
                communityStage.retrieve(plan, metrics, ports.communities)
              ) match {
                case Right(c) => c
                case Left(f)  => stop(f)
              }
          st.communities = Some(communities)

          // SEMANTIC: a failure, timeout or empty result continues from graph evidence only.
          st.stage = StageName.SEMANTIC
          val semantic =
            if (!plan.has(QueryOperation.SemanticExplanation)) {
              runner.skip(StageName.SEMANTIC, "not requested by the plan")
              SemanticRetrieval(
                SemanticStatus.NOT_REQUESTED,
                Vector.empty,
                Vector.empty,
                Vector.empty,
                None
              )
            } else {
              val (rs, cs) = semanticStage.subjects(plan, resolution, metrics, communities)
              val qs = semanticStage.queries(plan, resolution.topic.constraint, rs, cs)
              val sem = runner.run(StageName.SEMANTIC)(
                semanticStage
                  .retrieve(qs, plan, semanticSource)
                  .left
                  .map(StoreFailures.toFailure(StageName.SEMANTIC))
              )
              semanticResult(sem, qs, plan, runner)
            }
          st.semantic = Some(semantic)

          // EVIDENCE
          st.stage = StageName.EVIDENCE
          val b = plan.binding
          val idsForNames: Vector[ResearcherId] = plan.kind match {
            case QuestionKind.BREADTH_RANKING | QuestionKind.BRIDGE_RANKING =>
              metrics.population.toVector.flatMap(_.members)
            case QuestionKind.PAIR_CONNECTIVITY =>
              resolved ++ paths.edges.flatMap(e =>
                Vector(e.researcherA, e.researcherB)
              ) ++ paths.paths.flatMap(_.nodes)
            case QuestionKind.POPULATION_CONNECTIVITY => Vector.empty
          }
          val ev = buildEvidence(
            idsForNames.distinct.sortBy(_.value)(UnsignedUtf8.ordering),
            metrics.population.toVector.map(cat.population(b, _)) ++
              metrics.metrics.map(cat.metrics(b, _)) ++
              communities.bridgeProfiles.map(cat.bridge(b, _)) ++
              communities.communities.map(cat.community(b, _)) ++
              communities.components.map(cat.component(b, _)) ++
              paths.edges.map(cat.edge(b, _)) ++
              paths.paths.map(cat.path(b, _)) ++
              metrics.works.map(cat.work(b.runId, _)),
            semantic.items.map(cat.semantic)
          )
          st.evidence = Some(ev)

          // SYNTHESIS: bounded retries of malformed structured output.
          st.stage = StageName.SYNTHESIS
          val ictx = new InjectionContext(fixture, cat, ev, plan)
          val premises = injections.map { inj =>
            InjectionPremise(
              inj.caseId,
              questionId,
              inj.requiredPresent.filterNot(ictx.present),
              inj.requiredAbsent.filter(ictx.present)
            )
          }
          st.premises = premises
          val injected = injections.zip(premises).collect { case (inj, p) if p.satisfied => inj }
          val injectedIds = injected.map(i => i.candidateId -> i.caseId).toMap
          val ctx = SynthesisContext(plan, resolution, ev, semantic.status)
          val parsed = runner.run(StageName.SYNTHESIS)(Right {
            // Built inside the stage, so an exception becomes a typed INTERNAL_ERROR (CR1-12).
            val injectedJson = injected.map(_.build(ictx))
            var result: Option[CandidateSet] = None
            var attempt = 0
            val out = Vector.newBuilder[SynthesisAttempt]
            while (result.isEmpty && attempt <= config.maxSynthesisRetries) {
              val raw = synthesizer.synthesize(ctx, injectedJson, attempt)
              CandidateCodec
                .parse(raw, config.maxSynthesisOutputChars, config.maxAtomListItems) match {
                case Right(set) =>
                  out += SynthesisAttempt(attempt, schemaValid = true, Vector.empty, raw)
                  result = Some(set)
                case Left(errors) =>
                  out += SynthesisAttempt(attempt, schemaValid = false, errors.map(_.toString), raw)
              }
              attempt += 1
            }
            (result, out.result())
          }) match {
            case Right(r) => r
            case Left(f)  => stop(f)
          }
          st.attempts = parsed._2
          val candidates = parsed._1 match {
            case None =>
              runner.skip(StageName.VERIFICATION, "abstained: schema-invalid synthesis output")
              abstain(AbstentionReason.SYNTHESIS_SCHEMA_FAILURE, ev)
            case Some(set) =>
              set.candidates.map(c =>
                injectedIds.get(c.candidateId) match {
                  case Some(caseId) =>
                    c.copy(origin = CandidateOrigin.INJECTED, injectionCase = Some(caseId))
                  case None => c
                }
              )
          }
          st.candidates = candidates

          // VERIFICATION
          st.stage = StageName.VERIFICATION
          val verdicts = runner.run(StageName.VERIFICATION)(Right {
            // CR3-2: a claim the verifier keeps is pre-rendered and checked with the assembly
            // checks; a failure removes that claim, so assembly's fail-closed checks stay
            // defence in depth that no single claim can reach.
            val guardProvenance = RuntimeFixture.provenance(
              "claim-verification-guard",
              FixtureName + "/" + plan.queryId.value,
              plan.binding.runId,
              RuntimeVersions.verifierVersion
            )
            candidates.map(verifier.verify(_, ev, plan)).map { v =>
              if (v.disposition != Disposition.KEPT) v
              else
                renderer.renderedProblem(v, ev, plan, guardProvenance) match {
                  case None    => v
                  case Some(p) =>
                    v.copy(
                      status = VerificationStatus.Unsupported,
                      disposition = Disposition.REMOVED,
                      reasons =
                        v.reasons :+ ("rendered-text check (A1 1.5 / core validation twin): " + p)
                    )
                }
            }
          }) match {
            case Right(v) => v
            case Left(f)  => stop(f)
          }
          st.verdicts = verdicts
          val kept = verdicts.filter(_.disposition == Disposition.KEPT)
          if (kept.isEmpty) abstain(AbstentionReason.NO_CLAIM_SURVIVED, ev)

          // ANSWER: rendered from kept claims only.
          st.stage = StageName.ANSWER
          val claimProv =
            provenance("claim-verification", plan, Some(RuntimeVersions.verifierVersion))
          val claims = kept.map(v =>
            renderer.keptClaim(v, ev, plan, claimProv) match {
              case Right(c) => c
              case Left(e)  =>
                stop(
                  RuntimeFailure(
                    RuntimeErrorCode.INTERNAL_ERROR,
                    StageName.ANSWER,
                    e.mkString("; ")
                  )
                )
            }
          )
          val rows = renderer.researcherRows(plan, kept, ev) match {
            case Right(r) => r
            case Left(e)  =>
              stop(
                RuntimeFailure(RuntimeErrorCode.INTERNAL_ERROR, StageName.ANSWER, e.mkString("; "))
              )
          }
          val summary =
            renderer.header(plan) + " " + claims.map(_.text).mkString(" ") + renderer
              .semanticNotice(
                semantic.status
              )
          st.answer = Some(assemble(plan, ev, summary, rows, claims, abstained = false))
        } catch {
          // CR1-12: any non-fatal exception on the orchestrator thread becomes a typed
          // INTERNAL_ERROR at the stage it happened in, and the audit is still written.
          case b: boundary.Break[?] => throw b // control flow of `stop` and `abstain`, not an error
          case NonFatal(e)          =>
            st.answer = None
            st.failure = Some(
              RuntimeFailure(RuntimeErrorCode.INTERNAL_ERROR, st.stage, StageRunner.describe(e))
            )
        }
      }
    } finally runner.close()
    finish(st, runner.recorded, started)
  }

  private def semanticResult(
      sem: Either[RuntimeFailure, Vector[SemanticContextItem]],
      qs: Vector[SemanticContextQuery],
      plan: RuntimePlan,
      runner: StageRunner
  ): SemanticRetrieval = {
    val calls = semanticStage.calls(qs, plan)
    sem match {
      case Right(items) if items.isEmpty =>
        SemanticRetrieval(SemanticStatus.EMPTY, Vector.empty, qs, calls, Some("zero hits"))
      case Right(items) => SemanticRetrieval(SemanticStatus.OK, items, qs, calls, None)
      case Left(f)      =>
        val status =
          if (f.code == RuntimeErrorCode.STAGE_TIMEOUT) SemanticStatus.TIMEOUT
          else SemanticStatus.UNAVAILABLE
        runner.degrade(StageName.SEMANTIC, f.code.toString + ": continued from graph evidence only")
        SemanticRetrieval(status, Vector.empty, qs, calls, Some(f.code.toString + ": " + f.detail))
    }
  }

  private def provenance(stage: String, plan: RuntimePlan, policy: Option[String]): Provenance =
    (for {
      src <- SourceRef.create(SourceType.UserQuery, FixtureName, plan.queryId.value)
      p <- Provenance.create(
        FixtureName + "." + SyntheticFixtureLabel + "." + stage,
        Vector(src),
        None,
        plan.binding.runId,
        policy,
        Some(synthesizer.modelVersionLabel),
        Some(synthesizer.promptVersion),
        None
      )
    } yield p).fold(e => throw new IllegalStateException(e.mkString("; ")), identity)

  private def assemble(
      plan: RuntimePlan,
      ev: EvidenceSet,
      summary: String,
      rows: Vector[ResearcherAnswer],
      claims: Vector[AnswerClaim],
      abstained: Boolean
  ): AnswerResponse = {
    // A1 §1.5, fail closed: no marker anywhere in the answer, no uncertainty text taken from a
    // quarantined item, and no kept claim citing a quarantined item.
    val visible = Vector(summary) ++ claims.flatMap(c => c.text +: c.uncertainty.toVector) ++
      rows.map(_.displayName)
    val quarantined = ev.semantic.filter(_.quarantined)
    val quarantinedTexts = quarantined.flatMap(_.item.text.map(InjectionMarkers.normalize))
    if (visible.exists(t => InjectionMarkers.matched(t).nonEmpty))
      throw new IllegalStateException("A1 1.5: an injection marker would reach the answer")
    // Defence in depth: the same units the verifier already checked (A1 1.3 (ii), CR2-3).
    if (
      claims.flatMap(_.uncertainty).exists { u =>
        InjectionMarkers.echoesQuarantined(u, quarantinedTexts) ||
        InjectionMarkers.echoesQuarantined(
          u.stripPrefix("not supported by evidence: "),
          quarantinedTexts
        )
      }
    )
      throw new IllegalStateException("A1 1.5: an uncertainty text occurs in a quarantined item")
    if (claims.exists(_.evidenceIds.exists(id => quarantined.exists(_.id == id.value))))
      throw new IllegalStateException("A1 1.5: a kept claim cites a quarantined item as support")
    val hash = StableIds.answerHash(plan.queryId, summary, abstained, claims)
    AnswerResponse
      .create(
        plan.queryId,
        ev.bundle.bundleId,
        summary,
        rows,
        claims,
        abstained,
        hash,
        provenance("answer-assembly", plan, Some(RuntimeVersions.verifierVersion))
      )
      .fold(e => throw new IllegalStateException("answer: " + e.mkString("; ")), identity)
  }

  private def finish(st: State, stages: Vector[StageRecord], started: Instant): RuntimeResult = {
    val ev = st.evidence
    val calls =
      st.metrics.toVector.flatMap(_.templateCalls) ++ st.paths.toVector.flatMap(_.templateCalls) ++
        st.communities.toVector.flatMap(_.templateCalls) ++ st.semantic.toVector.flatMap(
          _.templateCalls
        )
    val audit = QueryAuditRecord(
      queryId = st.request.queryId,
      questionId = st.questionId,
      plan = st.plan,
      planError = st.planError,
      resolution = st.resolution,
      graphRunId = st.plan.map(_.binding.runId.value).getOrElse(fixture.boundRun.value),
      window = st.plan.map(_.window),
      windowSource = st.plan.map(_.windowSource),
      deterministicEvidence = ev.toVector.flatMap(_.deterministic.map(r => r.label -> r.id)),
      semanticEvidence = ev.toVector.flatMap(_.semantic.map(r => r.label -> r.id)),
      quarantinedEvidence = ev.toVector.flatMap(
        _.semantic.filter(_.quarantined).map(r => (r.label, r.id, r.quarantineMarkers))
      ),
      metricDefinitionLabels = ev.toVector.flatMap(_.records.map(_.definition)).distinct,
      templateCalls = calls,
      semanticStatus = st.semantic.map(_.status).getOrElse(SemanticStatus.NOT_REQUESTED),
      modelVersionLabel = synthesizer.modelVersionLabel,
      modelDisplay = synthesizer.modelDisplay,
      promptVersion = synthesizer.promptVersion,
      stages = stages,
      synthesisAttempts = st.attempts,
      retries = math.max(0, st.attempts.size - 1),
      candidates = st.verdicts.map(CandidateAudit.of),
      injectionPremises = st.premises,
      abstained = st.answer.map(_.abstained),
      abstentionReason = st.abstention,
      bundleId = ev.map(_.bundle.bundleId.value),
      answerHash = st.answer.map(_.answerHash),
      error = st.failure,
      faults = faults.snapshot,
      configVersion = config.configVersion,
      startedAt = started.toString,
      finishedAt = clock().toString
    )
    RuntimeResult(
      st.request,
      st.questionId,
      st.injections.map(_.caseId),
      st.plan,
      st.planError,
      st.resolution,
      st.metrics,
      st.paths,
      st.communities,
      st.semantic,
      st.evidence,
      st.premises,
      st.attempts,
      st.candidates,
      st.verdicts,
      st.answer,
      st.abstention,
      st.failure,
      audit
    )
  }
}

object RuntimePipeline {

  /** The SYNTHETIC_FIXTURE pipeline: fixture stores, fake semantic source, fake synthesizer. */
  def fixture(
      config: RuntimeConfig = RuntimeConfig.default,
      faults: FaultInjector = new FaultInjector,
      log: ReadLog = new ReadLog,
      fixture: RuntimeFixture = RuntimeFixture.load
  ): RuntimePipeline =
    new RuntimePipeline(
      config,
      fixture,
      new FixtureGraphStores(fixture, faults, log),
      new FixtureIdentityRegistry(fixture, faults, log),
      new FixtureSemanticContextSource(fixture, faults, log),
      new FakeAnswerSynthesizer,
      faults
    )

  /** Plans and runs a record 002 §7 question by its ID. */
  def requestFor(fixture: RuntimeFixture, questionId: String): Option[PlanRequest] =
    fixture.question(questionId).map(q => PlanRequest(q.queryId, q.text))
}
