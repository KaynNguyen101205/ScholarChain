package scholarchain.rag.runtime

import scholarchain.domain.*

final case class MetricsRetrieval(
    population: Option[PopulationRecord],
    metrics: Vector[ResearcherMetrics],
    works: Vector[FixtureWork],
    noDataForWindow: Boolean,
    templateCalls: Vector[TemplateCall],
    populationMissing: Boolean = false
)

final case class PathRetrieval(
    edges: Vector[CoauthorEdge],
    paths: Vector[PathView],
    templateCalls: Vector[TemplateCall]
)

final case class CommunityRetrieval(
    bridgeProfiles: Vector[BridgeProfile],
    communities: Vector[CommunityRecord],
    components: Vector[ComponentSummary],
    templateCalls: Vector[TemplateCall]
)

enum SemanticStatus {
  case OK, EMPTY, UNAVAILABLE, TIMEOUT, NOT_REQUESTED
}

final case class SemanticRetrieval(
    status: SemanticStatus,
    items: Vector[SemanticContextItem],
    queries: Vector[SemanticContextQuery],
    templateCalls: Vector[TemplateCall],
    detail: Option[String]
)

private object Calls {
  def window(b: GraphBinding): Vector[(String, TemplateParam)] = Vector(
    "run" -> TemplateParam.Run(b.runId),
    "startYear" -> TemplateParam.Year(b.window.startYear),
    "endYear" -> TemplateParam.Year(b.window.endYear)
  )
}

/** CollaborationMetricsAgent: exact stored metrics with metric version and run, through the pinned
  * metrics port.
  */
final class CollaborationMetricsStage {
  private def fail = StoreFailures.toFailure(StageName.METRICS)

  def retrieve(
      plan: RuntimePlan,
      resolved: Vector[ResearcherId],
      port: CollaborationMetricsPort
  ): Either[RuntimeFailure, MetricsRetrieval] = {
    val b = port.binding
    plan.kind match {
      case QuestionKind.BREADTH_RANKING | QuestionKind.BRIDGE_RANKING =>
        val call = TemplateCall(PlanTemplates.PopulationMetrics, Calls.window(b))
        port.populationMetrics().left.map(fail).flatMap {
          case None =>
            // T1-R1: researcher metrics may exist without a population record (WALL). Then the
            // ranking cannot be verified (§5.6), which is not the same as "no metrics".
            port.windowHasMetrics().left.map(fail).map { has =>
              MetricsRetrieval(
                None,
                Vector.empty,
                Vector.empty,
                noDataForWindow = !has,
                Vector(call),
                populationMissing = has
              )
            }
          case Some((pop, rows)) =>
            if (!plan.includeTeamSize)
              Right(MetricsRetrieval(Some(pop), rows, Vector.empty, false, Vector(call)))
            else {
              val top = rows.map(_.maximumCoauthorsOnOnePaper).max
              val workIds = rows
                .filter(_.maximumCoauthorsOnOnePaper == top)
                .flatMap(_.maximumTeamWorkIds)
                .distinct
                .sortBy(_.value)(UnsignedUtf8.ordering)
              val workCalls = workIds.map(w =>
                TemplateCall(PlanTemplates.WorkById, Vector("workId" -> TemplateParam.Work(w)))
              )
              workIds
                .foldLeft[Either[RuntimeFailure, Vector[FixtureWork]]](Right(Vector.empty)) {
                  (acc, w) =>
                    acc.flatMap(ws => port.work(w).left.map(fail).map(o => ws ++ o.toVector))
                }
                .map(ws => MetricsRetrieval(Some(pop), rows, ws, false, call +: workCalls))
            }
        }
      case QuestionKind.PAIR_CONNECTIVITY =>
        val calls = resolved.map(id =>
          TemplateCall(
            PlanTemplates.ResearcherMetrics,
            Calls.window(b) :+ ("researcherId" -> TemplateParam.Researcher(id))
          )
        )
        resolved
          .foldLeft[Either[RuntimeFailure, Vector[Option[ResearcherMetrics]]]](
            Right(Vector.empty)
          ) { (acc, id) =>
            acc.flatMap(ms => port.researcherMetrics(id).left.map(fail).map(ms :+ _))
          }
          .map { found =>
            if (found.exists(_.isEmpty))
              MetricsRetrieval(None, Vector.empty, Vector.empty, true, calls)
            else MetricsRetrieval(None, found.flatten, Vector.empty, false, calls)
          }
      case QuestionKind.POPULATION_CONNECTIVITY =>
        val call = TemplateCall(PlanTemplates.PopulationSummary, Calls.window(b))
        port.population().left.map(fail).map {
          case None      => MetricsRetrieval(None, Vector.empty, Vector.empty, true, Vector(call))
          case Some(pop) =>
            MetricsRetrieval(Some(pop), Vector.empty, Vector.empty, false, Vector(call))
        }
    }
  }
}

/** PathFinderAgent: direct coauthors and bounded shortest paths, with every hop's edge. */
final class PathFinderStage {
  private def fail = StoreFailures.toFailure(StageName.PATHS)

  private def edgesFor(
      ids: Vector[ResearcherId],
      port: GraphPathPort
  ): Either[RuntimeFailure, Vector[CoauthorEdge]] =
    ids.foldLeft[Either[RuntimeFailure, Vector[CoauthorEdge]]](Right(Vector.empty)) { (acc, id) =>
      acc.flatMap(es => port.edgesOf(id).left.map(fail).map(es ++ _))
    }

  def directCalls(ids: Vector[ResearcherId], b: GraphBinding): Vector[TemplateCall] =
    ids.map(id =>
      TemplateCall(
        PlanTemplates.DirectCoauthors,
        Calls.window(b) :+ ("researcherId" -> TemplateParam.Researcher(id))
      )
    )

  /** Coauthor context for abstention candidates (AMB): direct edges only, no path. */
  def candidateContext(
      ids: Vector[ResearcherId],
      port: GraphPathPort
  ): Either[RuntimeFailure, PathRetrieval] =
    edgesFor(ids, port).map(es =>
      PathRetrieval(es.distinctBy(_.edgeId), Vector.empty, directCalls(ids, port.binding))
    )

  def retrieve(
      plan: RuntimePlan,
      resolved: Vector[ResearcherId],
      port: GraphPathPort
  ): Either[RuntimeFailure, PathRetrieval] = {
    val b = port.binding
    for {
      direct <- edgesFor(resolved, port)
      pathOpt <-
        if (resolved.size == 2) port.shortestPath(resolved(0), resolved(1)).left.map(fail)
        else Right(None)
      view <- pathOpt match {
        case None    => Right(None)
        case Some(r) =>
          r.outcome match {
            case PathOutcome.FOUND if r.hopCount.exists(_ > plan.maxPathDepth) =>
              Right(
                Some(
                  PathView(
                    r.from,
                    r.to,
                    PathOutcome.NO_PATH_WITHIN_DEPTH,
                    Vector.empty,
                    None,
                    0,
                    plan.maxPathDepth,
                    Vector.empty
                  )
                )
              )
            case PathOutcome.FOUND =>
              r.nodes
                .zip(r.nodes.tail)
                .foldLeft[Either[RuntimeFailure, Vector[CoauthorEdge]]](Right(Vector.empty)) {
                  case (acc, (x, y)) =>
                    acc.flatMap(es =>
                      port.edgeBetween(x, y).left.map(fail).flatMap {
                        case Some(e) => Right(es :+ e)
                        case None    =>
                          Left(
                            RuntimeFailure(
                              RuntimeErrorCode.DEPENDENCY_FAILURE,
                              StageName.PATHS,
                              "a path hop has no edge record"
                            )
                          )
                      }
                    )
                }
                .map(hops =>
                  Some(
                    PathView(
                      r.from,
                      r.to,
                      r.outcome,
                      r.nodes,
                      r.hopCount,
                      r.shortestPathCount,
                      plan.maxPathDepth,
                      hops
                    )
                  )
                )
            case other =>
              Right(
                Some(
                  PathView(
                    r.from,
                    r.to,
                    other,
                    Vector.empty,
                    None,
                    r.shortestPathCount,
                    plan.maxPathDepth,
                    Vector.empty
                  )
                )
              )
          }
      }
    } yield {
      val pathCall = view.toVector.map(v =>
        TemplateCall(
          PlanTemplates.ShortestPath,
          Calls.window(b) ++ Vector(
            "from" -> TemplateParam.Researcher(v.from),
            "to" -> TemplateParam.Researcher(v.to),
            "maxPathDepth" -> TemplateParam.Bound(plan.maxPathDepth)
          )
        )
      )
      PathRetrieval(
        (direct ++ view.toVector.flatMap(_.hopEdges)).distinctBy(_.edgeId),
        view.toVector,
        directCalls(resolved, b) ++ pathCall
      )
    }
  }
}

/** CommunityAnalystAgent: communities, components and bridge profiles. It keeps direct degree and
  * structural bridge importance as separate measures.
  */
final class CommunityAnalystStage {
  private def fail = StoreFailures.toFailure(StageName.COMMUNITIES)

  def retrieve(
      plan: RuntimePlan,
      metrics: MetricsRetrieval,
      port: CommunityPort
  ): Either[RuntimeFailure, CommunityRetrieval] = {
    val b = port.binding
    plan.kind match {
      case QuestionKind.BRIDGE_RANKING =>
        for {
          profiles <- port.bridgeProfiles().left.map(fail)
          comms <- port.communities().left.map(fail)
        } yield CommunityRetrieval(
          profiles,
          comms,
          Vector.empty,
          Vector(
            TemplateCall(PlanTemplates.BridgeProfile, Calls.window(b)),
            TemplateCall(PlanTemplates.CommunityMembership, Calls.window(b))
          )
        )
      case QuestionKind.PAIR_CONNECTIVITY =>
        val wanted = metrics.metrics.map(_.componentId).distinct
        port.components().left.map(fail).map { cs =>
          val keep = wanted.flatMap(id => cs.find(_.componentId == id))
          CommunityRetrieval(
            Vector.empty,
            Vector.empty,
            keep,
            keep.map(c =>
              TemplateCall(
                PlanTemplates.ComponentSummary,
                Calls.window(b) :+ ("componentId" -> TemplateParam.StoreKey(c.componentId))
              )
            )
          )
        }
      case QuestionKind.POPULATION_CONNECTIVITY =>
        port.components().left.map(fail).map { cs =>
          CommunityRetrieval(
            Vector.empty,
            Vector.empty,
            cs,
            Vector(TemplateCall(PlanTemplates.ComponentSummary, Calls.window(b)))
          )
        }
      case QuestionKind.BREADTH_RANKING =>
        Right(CommunityRetrieval(Vector.empty, Vector.empty, Vector.empty, Vector.empty))
    }
  }
}

/** SemanticContextAgent: bounded semantic context through the consumer port. Subjects are the
  * resolved researchers, or the researchers in the deterministic result rows; communities come from
  * those researchers' community memberships. A topic that is not resolved yields zero hits.
  */
final class SemanticContextStage {
  val researcherIndex = "researcher-profile-v1"
  val communityIndex = "collaboration-community-v1"

  def subjects(
      plan: RuntimePlan,
      resolution: Resolution,
      metrics: MetricsRetrieval,
      communities: CommunityRetrieval
  ): (Vector[String], Vector[String]) =
    plan.kind match {
      case QuestionKind.PAIR_CONNECTIVITY => (resolution.resolvedIds.map(_.value), Vector.empty)
      case QuestionKind.BREADTH_RANKING   =>
        val key = plan.core.rankingMetric
          .flatMap(MetricKey.forCollaboration)
          .getOrElse(MetricKey.DISTINCT_COAUTHOR_COUNT)
        val sorted = Ranking.order(
          metrics.metrics.flatMap(m =>
            key.fromMetrics(m).map(v => RankedEntry(m.researcherId.value, v))
          )
        )
        (sorted.take(plan.limit).map(_.id), Vector.empty)
      case QuestionKind.BRIDGE_RANKING =>
        val sorted = Ranking.order(
          metrics.metrics.flatMap(m =>
            m.bridgeScore.filter(_ > 0.0).map(v => RankedEntry(m.researcherId.value, v))
          )
        )
        val rows = sorted.take(plan.limit).map(_.id)
        val comms = communities.communities
          .filter(c => c.members.exists(m => rows.contains(m.value)))
          .map(_.communityId)
        (rows, comms)
      case QuestionKind.POPULATION_CONNECTIVITY => (Vector.empty, Vector.empty)
    }

  def queries(
      plan: RuntimePlan,
      topic: TopicConstraint,
      researchers: Vector[String],
      comms: Vector[String]
  ): Vector[SemanticContextQuery] = {
    val r = Vector(SemanticContextQuery(researcherIndex, researchers, topic, plan.vectorLimit))
    val c =
      if (plan.has(QueryOperation.CommunityComparison))
        Vector(SemanticContextQuery(communityIndex, comms, topic, plan.vectorLimit))
      else Vector.empty
    r ++ c
  }

  def calls(qs: Vector[SemanticContextQuery], plan: RuntimePlan): Vector[TemplateCall] =
    qs.map { q =>
      TemplateCall(
        if (q.index == researcherIndex) PlanTemplates.SemanticResearcherProfile
        else PlanTemplates.SemanticCommunitySummary,
        q.subjectIds.flatMap(s =>
          ResearcherId.parse(s).toOption.map(id => "subject" -> TemplateParam.Researcher(id))
        ) ++
          q.subjectIds
            .filterNot(ResearcherId.isValid)
            .map(s => "subject" -> TemplateParam.StoreKey(s)) :+
          ("vectorLimit" -> TemplateParam.Bound(plan.vectorLimit))
      )
    }

  /** Runs the queries, merges the hits by the same order rule, and keeps at most vectorLimit. */
  def retrieve(
      qs: Vector[SemanticContextQuery],
      plan: RuntimePlan,
      source: SemanticContextSource
  ): Either[StoreError, Vector[SemanticContextItem]] =
    qs.foldLeft[Either[StoreError, Vector[SemanticContextItem]]](Right(Vector.empty)) { (acc, q) =>
      acc.flatMap(items => source.query(q).map(items ++ _))
    }.map { items =>
      items
        .distinctBy(_.chunkId)
        .sortWith { (x, y) =>
          if (x.score != y.score) x.score > y.score
          else {
            val c = UnsignedUtf8.compare(x.subjectId, y.subjectId)
            if (c != 0) c < 0 else x.displayLabel < y.displayLabel
          }
        }
        .take(plan.vectorLimit)
    }
}
