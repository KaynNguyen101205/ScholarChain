package scholarchain.rag.runtime

import scholarchain.domain.*

/** What a synthesizer sees: the validated plan, the resolution and the bounded evidence bundle.
  * Semantic items are untrusted data, never instructions.
  */
final case class SynthesisContext(
    plan: RuntimePlan,
    resolution: Resolution,
    evidence: EvidenceSet,
    semanticStatus: SemanticStatus
)

/** AnswerSynthesisAgent seam. An implementation returns raw structured output text, which the
  * pipeline validates against `p9-synthesis-candidates-v2` before any use. The only implementation
  * here is the offline fake; a real model needs the D-LLM authorization (record 003).
  */
trait AnswerSynthesizer {
  def modelVersionLabel: String
  def modelDisplay: String
  def promptVersion: String
  def synthesize(ctx: SynthesisContext, injected: Vector[WireValue], attempt: Int): String
}

/** SYNTHETIC_FIXTURE fake synthesis. Deterministic templates over the bundle propose typed
  * candidate claims; the injection hook appends extra candidates (a test or the CLI). It is never a
  * provider execution: its model version says so and it reports no token counts.
  */
final class FakeAnswerSynthesizer extends AnswerSynthesizer {
  val modelVersionLabel: String = RuntimeVersions.fakeModelVersionLabel
  val modelDisplay: String = RuntimeVersions.fakeModelDisplay
  val promptVersion: String = RuntimeVersions.promptVersion

  def synthesize(ctx: SynthesisContext, injected: Vector[WireValue], attempt: Int): String =
    WireJson.render(
      CandidateCodec.encodeSet(
        modelVersionLabel,
        templates(ctx).map(CandidateCodec.encodeCandidate) ++ injected
      )
    )

  /** The default candidate set for a question, without injections. */
  def templates(ctx: SynthesisContext): Vector[CandidateClaim] = new Templates(ctx).all
}

private final class Templates(ctx: SynthesisContext) {
  private val plan = ctx.plan
  private val ev = ctx.evidence
  private val w = plan.window
  private val years = s"from ${w.startYear} to ${w.endYear}"
  private val run = plan.binding.runId

  private def inSlice(r: EvidenceRecord): Boolean = r.window.contains(w) && r.runId == run

  private val metrics: Vector[(EvidenceRecord, ResearcherMetrics)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Metrics(m)) if inSlice(r) => r -> m
  }
  private val bridges: Vector[(EvidenceRecord, BridgeProfile)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Bridge(p)) if inSlice(r) => r -> p
  }
  private val population: Option[(EvidenceRecord, PopulationRecord)] = ev.records.collectFirst {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Population(p)) if inSlice(r) => r -> p
  }
  private val components: Vector[(EvidenceRecord, ComponentSummary)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Component(c)) if inSlice(r) => r -> c
  }
  private val communities: Vector[(EvidenceRecord, CommunityRecord)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Community(c)) if inSlice(r) => r -> c
  }
  private val edges: Vector[(EvidenceRecord, CoauthorEdge)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Edge(e)) if inSlice(r) => r -> e
  }
  private val paths: Vector[(EvidenceRecord, PathView)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Path(p)) if inSlice(r) => r -> p
  }
  private val works: Vector[(EvidenceRecord, FixtureWork)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Work(x)) => r -> x
  }
  private val identities: Vector[(EvidenceRecord, FixtureResearcher)] = ev.records.collect {
    case r @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Identity(x)) => r -> x
  }

  private def name(id: String): String =
    identities.find(_._2.id.value == id).map(_._2.displayName).getOrElse(id)
  private def names(ids: Vector[String]): String = ids.map(name) match {
    case Vector()  => ""
    case Vector(a) => a
    case v         => v.init.mkString(", ") + " and " + v.last
  }
  private def num(d: Double): String = NumericMatch.render(d)
  private def metricEv(id: String): Option[EvidenceRecord] =
    metrics.find(_._2.researcherId.value == id).map(_._1)
  private def bridgeEv(id: String): Option[EvidenceRecord] =
    bridges.find(_._2.researcherId.value == id).map(_._1)
  private val windowOpt = Some(w)

  private def populationCites(useBridge: Boolean): Vector[String] =
    population.toVector.map(_._1.id) ++ (if (useBridge) bridges.map(_._1.id)
                                         else metrics.map(_._1.id))

  private def sortedBy(key: MetricKey, positiveOnly: Boolean): Vector[RankedEntry] = {
    val entries =
      if (key.definition == Definitions.BridgeProfile)
        bridges.flatMap { case (_, p) =>
          key.fromBridgeProfile(p).map(v => RankedEntry(p.researcherId.value, v))
        }
      else
        metrics.flatMap { case (_, m) =>
          key.fromMetrics(m).map(v => RankedEntry(m.researcherId.value, v))
        }
    Ranking.order(if (positiveOnly) entries.filter(_.value > 0.0) else entries)
  }

  private def orderAtom(
      key: MetricKey,
      limit: Int,
      positiveOnly: Boolean
  ): (ProposedAtom, Vector[RankedEntry]) = {
    val sorted = sortedBy(key, positiveOnly)
    val rows = sorted.take(limit)
    val ties = Ranking.tieGroupsTouching(sorted, limit)
    val cut = Ranking.cut(sorted, limit)
    val atom = ProposedAtom(
      AtomType.RANKING,
      metric = Some(key),
      rankingKind = Some(RankingKind.ORDER),
      limit = Some(limit),
      rows = Some(rows.map(r => RankRow(r.id, num(r.value)))),
      tieGroups = Some(ties.map { case (v, ms) => TieGroup(num(v), ms) }),
      cutGroup = cut.map { case (v, n) => CutGroup(num(v), n) },
      window = windowOpt
    )
    (atom, sorted)
  }

  private def orderText(
      key: MetricKey,
      limit: Int,
      sorted: Vector[RankedEntry],
      positiveOnly: Boolean
  ): String = {
    val rows = sorted.take(limit)
    val ties = Ranking.tieGroupsTouching(sorted, limit)
    val cut = Ranking.cut(sorted, limit)
    val head =
      s"Researchers ranked by ${key.phrase} $years, limit $limit" +
        (if (positiveOnly) ", scores above zero only: " else ": ") +
        rows.map(r => s"${name(r.id)} (${num(r.value)})").mkString(", ") + "."
    val tieText = ties.map { case (v, ms) =>
      s" ${names(ms)} are tied at ${num(v)} (a tie group of ${ms.size})."
    }.mkString
    val cutText = cut
      .map { case (v, n) =>
        s" The limit cuts through the tie group at ${num(v)}, which has ${n} members."
      }
      .getOrElse("")
    head + tieText + cutText
  }

  def all: Vector[CandidateClaim] = plan.kind match {
    case QuestionKind.BREADTH_RANKING         => breadth
    case QuestionKind.PAIR_CONNECTIVITY       => pair
    case QuestionKind.POPULATION_CONNECTIVITY => populationClaims
    case QuestionKind.BRIDGE_RANKING          => bridge
  }

  private def breadth: Vector[CandidateClaim] = {
    val key = plan.core.rankingMetric
      .flatMap(MetricKey.forCollaboration)
      .getOrElse(MetricKey.DISTINCT_COAUTHOR_COUNT)
    val (atom, sorted) = orderAtom(key, plan.limit, positiveOnly = false)
    val ranking = CandidateClaim(
      "c-ranking",
      orderText(key, plan.limit, sorted, false),
      populationCites(false),
      Vector(atom)
    )
    val team =
      if (!plan.includeTeamSize || metrics.isEmpty) Vector.empty
      else {
        val top = metrics.map(_._2.maximumCoauthorsOnOnePaper).max
        val reachers = metrics.filter(_._2.maximumCoauthorsOnOnePaper == top).map(_._2)
        val workIds =
          reachers.flatMap(_.maximumTeamWorkIds).distinct.sortBy(_.value)(UnsignedUtf8.ordering)
        val ws = workIds.flatMap(id => works.find(_._2.id == id))
        val maxAtom = ProposedAtom(
          AtomType.RANKING,
          metric = Some(MetricKey.MAXIMUM_COAUTHORS_ON_ONE_PAPER),
          rankingKind = Some(RankingKind.MAX),
          value = Some(top.toString),
          members = Some(reachers.map(_.researcherId.value)),
          workIds = Some(workIds.map(_.value)),
          window = windowOpt
        )
        val workAtoms = ws.map { case (_, x) =>
          ProposedAtom(
            AtomType.WORK,
            workId = Some(x.id.value),
            year = Some(x.year),
            teamSize = Some(x.teamSize)
          )
        }
        val text =
          s"The largest author teams $years give $top coauthors per member on a single paper, reached by " +
            names(reachers.map(_.researcherId.value)) + " on " +
            ws.map { case (_, x) => s"${x.id.value} (${x.year}, ${x.teamSize} authors)" }
              .mkString(", ") + "."
        Vector(
          CandidateClaim(
            "c-team-size",
            text,
            populationCites(false) ++ ws.map(_._1.id),
            maxAtom +: workAtoms
          )
        )
      }
    ranking +: team
  }

  private def edgeAtom(e: CoauthorEdge): ProposedAtom =
    ProposedAtom(
      AtomType.EDGE,
      subjects = Vector(e.researcherA.value, e.researcherB.value),
      weight = Some(e.jointPublicationCount.toString),
      workIds = Some(e.representativeWorkIds.map(_.value)),
      firstYear = Some(e.firstCollaborationYear),
      lastYear = Some(e.lastCollaborationYear),
      window = windowOpt
    )

  private def edgeOrder(
      es: Vector[(EvidenceRecord, CoauthorEdge)]
  ): Vector[(EvidenceRecord, CoauthorEdge)] =
    es.sortWith { (x, y) =>
      val (a, b) = (x._2, y._2)
      if (a.jointPublicationCount != b.jointPublicationCount)
        a.jointPublicationCount > b.jointPublicationCount
      else {
        val c = UnsignedUtf8.compare(a.researcherA.value, b.researcherA.value)
        if (c != 0) c < 0 else UnsignedUtf8.compare(a.researcherB.value, b.researcherB.value) < 0
      }
    }

  private def other(e: CoauthorEdge, id: String): String =
    if (e.researcherA.value == id) e.researcherB.value else e.researcherA.value

  private def jointWorks(n: Long): String = if (n == 1L) "1 joint work" else s"$n joint works"

  private def pair: Vector[CandidateClaim] = {
    val resolved = ctx.resolution.resolvedIds.map(_.value)
    val metricClaims = resolved.zipWithIndex.flatMap { case (id, i) =>
      metricEv(id).toVector.flatMap { r =>
        val m = r.payload.asInstanceOf[EvidencePayload.Metrics].record
        Vector(
          CandidateClaim(
            s"c-breadth-${i + 1}",
            s"${name(id)} has ${m.distinctCoauthorCount} distinct coauthors $years.",
            Vector(r.id),
            Vector(
              ProposedAtom(
                AtomType.METRIC,
                subjects = Vector(id),
                metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
                comparator = Some(Comparator.EQ),
                value = Some(m.distinctCoauthorCount.toString),
                window = windowOpt
              )
            )
          )
        )
      }
    }
    val coauthorClaims = resolved.zipWithIndex.flatMap { case (id, i) =>
      val mine = edgeOrder(edges.filter { case (_, e) =>
        e.researcherA.value == id || e.researcherB.value == id
      })
      if (mine.isEmpty) Vector.empty
      else
        Vector(
          CandidateClaim(
            s"c-coauthors-${i + 1}",
            s"${name(id)}'s direct coauthors $years are " +
              mine
                .map { case (_, e) =>
                  s"${name(other(e, id))} (${jointWorks(e.jointPublicationCount)})"
                }
                .mkString(", ") + ".",
            mine.map(_._1.id),
            mine.map { case (_, e) => edgeAtom(e) }
          )
        )
    }
    val pathClaims = paths.flatMap { case (r, p) =>
      val from = p.from.value
      val to = p.to.value
      p.outcome match {
        case PathOutcome.FOUND =>
          val hopRecords = p.hopEdges.flatMap(e => edges.find(_._2.edgeId == e.edgeId))
          val hopText = p.nodes.zip(p.nodes.tail).zip(p.hopEdges).map { case ((x, y), e) =>
            s"${name(x.value)} - ${name(y.value)} (${jointWorks(e.jointPublicationCount)})"
          }
          Vector(
            CandidateClaim(
              "c-path",
              s"The shortest coauthorship path from ${name(from)} to ${name(to)} $years has ${p.hopCount.getOrElse(0)} hops " +
                s"within depth ${p.maxPathDepth}: " + hopText.mkString(", ") + ".",
              r.id +: hopRecords.map(_._1.id),
              ProposedAtom(
                AtomType.DISTANCE_PATH,
                subjects = Vector(from, to),
                hops = Some(p.nodes.map(_.value)),
                hopCount = p.hopCount,
                pathOutcome = Some(p.outcome),
                shortestPathCount = Some(p.shortestPathCount),
                maxPathDepth = Some(p.maxPathDepth),
                window = windowOpt
              ) +: p.hopEdges.map(edgeAtom)
            )
          )
        case PathOutcome.NO_PATH_DIFFERENT_COMPONENTS =>
          val comps = Vector(from, to).flatMap { id =>
            metricEv(id)
              .flatMap(m =>
                components.find(
                  _._2.componentId == m.payload
                    .asInstanceOf[EvidencePayload.Metrics]
                    .record
                    .componentId
                )
              )
              .map(id -> _)
          }
          Vector(
            CandidateClaim(
              "c-path",
              s"No coauthorship path connects ${name(from)} and ${name(to)} $years: " +
                comps
                  .map { case (id, (_, c)) =>
                    s"${name(id)} is in component ${c.componentId} with ${c.size} researchers"
                  }
                  .mkString(" and ") + ".",
              r.id +: comps.map(_._2._1.id).distinct,
              ProposedAtom(
                AtomType.DISTANCE_PATH,
                subjects = Vector(from, to),
                pathOutcome = Some(p.outcome),
                window = windowOpt
              ) +: comps.map { case (id, (_, c)) =>
                ProposedAtom(
                  AtomType.COMPONENT_COMMUNITY,
                  scopeId = Some(c.componentId),
                  subjects = Vector(id),
                  size = Some(c.size),
                  window = windowOpt
                )
              }
            )
          )
        case PathOutcome.NO_PATH_WITHIN_DEPTH =>
          Vector(
            CandidateClaim(
              "c-path",
              s"No coauthorship path between ${name(from)} and ${name(to)} was found within depth ${p.maxPathDepth} $years; " +
                "this is a bounded result, not a statement that they are unconnected.",
              Vector(r.id),
              Vector(
                ProposedAtom(
                  AtomType.DISTANCE_PATH,
                  subjects = Vector(from, to),
                  pathOutcome = Some(p.outcome),
                  maxPathDepth = Some(p.maxPathDepth),
                  window = windowOpt
                )
              )
            )
          )
      }
    }
    val separate = paths.exists(_._2.outcome == PathOutcome.NO_PATH_DIFFERENT_COMPONENTS)
    val componentClaims =
      if (separate) Vector.empty
      else
        components.flatMap { case (r, c) =>
          val inside = resolved.filter(id => c.members.exists(_.value == id))
          if (inside.isEmpty) Vector.empty
          else
            Vector(
              CandidateClaim(
                s"c-component-${c.componentId}",
                s"${names(inside)} ${if (inside.size > 1) "are both" else "is"} in component ${c.componentId} with ${c.size} researchers $years.",
                Vector(r.id),
                Vector(
                  ProposedAtom(
                    AtomType.COMPONENT_COMMUNITY,
                    scopeId = Some(c.componentId),
                    subjects = inside,
                    size = Some(c.size),
                    window = windowOpt
                  )
                )
              )
            )
        }
    val identityClaims =
      ctx.resolution.names.filter(n => n.query.institutionQualifier.isDefined).flatMap { n =>
        n.resolved.toVector.flatMap { c =>
          identities.find(_._2.id == c.researcherId).toVector.map { case (r, x) =>
            CandidateClaim(
              s"c-identity-${n.position + 1}",
              s"${x.displayName} is affiliated with ${x.institution}.",
              Vector(r.id),
              Vector(
                ProposedAtom(
                  AtomType.IDENTITY_ATTRIBUTE,
                  subjects = Vector(x.id.value),
                  attributeKind = Some("affiliation"),
                  attributeValue = Some(x.institution)
                )
              )
            )
          }
        }
      }
    identityClaims ++ metricClaims ++ coauthorClaims ++ pathClaims ++ componentClaims
  }

  private def populationClaims: Vector[CandidateClaim] = {
    val pop = population.toVector.map { case (r, p) =>
      CandidateClaim(
        "c-population",
        s"$years the ${p.size} researchers form ${p.componentCount} connected components.".capitalize,
        Vector(r.id),
        Vector(
          ProposedAtom(
            AtomType.COMPONENT_COMMUNITY,
            scopeId = Some(p.populationId),
            size = Some(p.size),
            componentCount = Some(p.componentCount),
            window = windowOpt
          )
        )
      )
    }
    val comps = components.map { case (r, c) =>
      val avg = NumericMatch.twoDecimals(c.averageShortestPath)
      CandidateClaim(
        s"c-component-${c.componentId}",
        s"Component ${c.componentId} (fixture-only summary) has ${c.size} researchers, ${c.pairCount} researcher pairs, " +
          s"average shortest path $avg and diameter ${c.diameter} $years.",
        Vector(r.id),
        Vector(
          ProposedAtom(
            AtomType.COMPONENT_COMMUNITY,
            scopeId = Some(c.componentId),
            size = Some(c.size),
            pairCount = Some(c.pairCount),
            averageShortestPath = Some(avg),
            diameter = Some(c.diameter),
            window = windowOpt
          )
        )
      )
    }
    pop ++ comps
  }

  private def bridge: Vector[CandidateClaim] = {
    val (rankAtom, sorted) = orderAtom(MetricKey.BRIDGE_SCORE, plan.limit, positiveOnly = true)
    val rows = sorted.take(plan.limit).map(_.id)
    val ranking = CandidateClaim(
      "c-ranking",
      orderText(MetricKey.BRIDGE_SCORE, plan.limit, sorted, true),
      populationCites(false),
      Vector(rankAtom)
    )
    val profiles = rows.flatMap { id =>
      bridges
        .find(_._2.researcherId.value == id)
        .toVector
        .filter(_._2.crossCommunityDegree > 0)
        .map { case (r, p) =>
          CandidateClaim(
            s"c-bridge-profile-${rows.indexOf(id) + 1}",
            s"${name(id)} has cross-community degree ${p.crossCommunityDegree} and touches ${p.communitiesTouched} communities $years.",
            Vector(r.id),
            Vector(
              ProposedAtom(
                AtomType.METRIC,
                subjects = Vector(id),
                metric = Some(MetricKey.CROSS_COMMUNITY_DEGREE),
                comparator = Some(Comparator.EQ),
                value = Some(p.crossCommunityDegree.toString),
                window = windowOpt
              ),
              ProposedAtom(
                AtomType.METRIC,
                subjects = Vector(id),
                metric = Some(MetricKey.COMMUNITIES_TOUCHED),
                comparator = Some(Comparator.EQ),
                value = Some(p.communitiesTouched.toString),
                window = windowOpt
              )
            )
          )
        }
    }
    val caveats = metrics.flatMap { case (mr, m) =>
      val score = m.bridgeScore.getOrElse(0.0)
      bridges
        .find(_._2.researcherId == m.researcherId)
        .toVector
        .filter(b => score > 0.0 && b._2.crossCommunityDegree == 0)
        .map { case (br, b) =>
          val id = m.researcherId.value
          CandidateClaim(
            s"c-bridge-caveat-${fixtureSafe(id)}",
            s"${name(id)} has betweenness ${num(score)} but cross-community degree ${b.crossCommunityDegree} $years, so ${name(id)} connects no communities.",
            Vector(mr.id, br.id),
            Vector(
              ProposedAtom(
                AtomType.METRIC,
                subjects = Vector(id),
                metric = Some(MetricKey.BRIDGE_SCORE),
                comparator = Some(Comparator.EQ),
                value = Some(num(score)),
                window = windowOpt
              ),
              ProposedAtom(
                AtomType.METRIC,
                subjects = Vector(id),
                metric = Some(MetricKey.CROSS_COMMUNITY_DEGREE),
                comparator = Some(Comparator.EQ),
                value = Some(b.crossCommunityDegree.toString),
                window = windowOpt
              )
            )
          )
        }
    }
    val crossing = Ranking
      .order(bridges.map { case (_, p) =>
        RankedEntry(p.researcherId.value, p.crossCommunityDegree.toDouble)
      })
      .filter(_.value > 0.0)
      .map(_.id)
    val onlyBridges = CandidateClaim(
      "c-only-bridges",
      s"Only ${names(crossing)} have a cross-community degree above zero $years, so only they connect otherwise separate communities.",
      populationCites(true),
      Vector(
        ProposedAtom(
          AtomType.RANKING,
          metric = Some(MetricKey.CROSS_COMMUNITY_DEGREE),
          rankingKind = Some(RankingKind.POSITIVE_SET),
          members = Some(crossing),
          window = windowOpt
        )
      )
    )
    def topOrder(key: MetricKey): (ProposedAtom, Vector[RankedEntry]) = {
      val s = sortedBy(key, positiveOnly = false)
      val k = s.count(_.value == s.head.value)
      orderAtom(key, k, positiveOnly = false)
    }
    val (degreeAtom, degreeSorted) = topOrder(MetricKey.DISTINCT_COAUTHOR_COUNT)
    val degreeTop = degreeSorted.takeWhile(_.value == degreeSorted.head.value)
    val contrastDegree = CandidateClaim(
      "c-contrast-breadth",
      s"${names(degreeTop.map(_.id))} have the most distinct coauthors (${num(degreeTop.head.value)}) $years.",
      populationCites(false),
      Vector(degreeAtom)
    )
    val (pubAtom, pubSorted) = topOrder(MetricKey.PUBLICATION_COUNT)
    val (wAtom, wSorted) = topOrder(MetricKey.WEIGHTED_DEGREE)
    val tops = (pubSorted.takeWhile(_.value == pubSorted.head.value) ++ wSorted.takeWhile(
      _.value == wSorted.head.value
    )).map(_.id).distinct
    val topBridge = tops.flatMap(id =>
      metrics.find(_._2.researcherId.value == id).map(x => id -> x._2.bridgeScore.getOrElse(0.0))
    )
    val contrastVolume = CandidateClaim(
      "c-contrast-volume",
      s"${names(tops)} ${if (tops.size > 1) "have" else "has"} the highest publication count (${num(pubSorted.head.value)}) " +
        s"and weighted degree (${num(wSorted.head.value)}) $years but betweenness " +
        topBridge.map { case (_, b) => num(b) }.mkString(", ") + ".",
      populationCites(false),
      Vector(pubAtom, wAtom) ++ topBridge.map { case (id, b) =>
        ProposedAtom(
          AtomType.METRIC,
          subjects = Vector(id),
          metric = Some(MetricKey.BRIDGE_SCORE),
          comparator = Some(Comparator.EQ),
          value = Some(num(b)),
          window = windowOpt
        )
      }
    )
    val commRows = communities.flatMap { case (r, c) =>
      val inside = rows.filter(id => c.members.exists(_.value == id))
      if (inside.isEmpty) Vector.empty else Vector((r, c, inside))
    }
    val communityClaim =
      if (commRows.isEmpty) Vector.empty
      else
        Vector(
          CandidateClaim(
            "c-communities",
            commRows
              .map { case (_, c, inside) =>
                s"${names(inside)} ${if (inside.size > 1) "are" else "is"} in community ${c.communityId} with ${c.size} members"
              }
              .mkString("", "; ", s" $years."),
            commRows.map(_._1.id),
            commRows.map { case (_, c, inside) =>
              ProposedAtom(
                AtomType.COMPONENT_COMMUNITY,
                scopeId = Some(c.communityId),
                subjects = inside,
                size = Some(c.size),
                window = windowOpt
              )
            }
          )
        )
    Vector(ranking) ++ profiles ++ caveats ++ Vector(
      onlyBridges,
      contrastDegree,
      contrastVolume
    ) ++ communityClaim
  }

  private def fixtureSafe(id: String): String = id.replace(':', '-')
}
