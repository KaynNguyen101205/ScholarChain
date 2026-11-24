package scholarchain.rag.runtime

import scholarchain.domain.*

/** Why an answer abstained. Abstention answers bypass synthesis and verification (§8.5). */
enum AbstentionReason {
  case AMBIGUOUS_IDENTITY, MISSING_IDENTITY, NO_WINDOW_DATA, POPULATION_UNAVAILABLE,
    TOPIC_UNSUPPORTED,
    SYNTHESIS_SCHEMA_FAILURE,
    NO_CLAIM_SURVIVED
}

/** Renders accepted text from verified atoms only (§8.5) and assembles the core AnswerResponse.
  * Candidate free text is never rendered; it stays in the audit.
  */
final class AnswerRenderer(registry: Vector[FixtureResearcher]) {

  private def sharedName(r: FixtureResearcher): Boolean =
    registry.count(_.displayName == r.displayName) > 1

  /** Display name from in-bundle IDENTITY_MATCH evidence; the ID is appended when the name is
    * shared; the bare ID is used when the bundle has no identity item for it.
    */
  def name(id: String, ev: EvidenceSet): String =
    ev.identity(id) match {
      case Some(r) if sharedName(r) => r.displayName + " (" + r.id.value + ")"
      case Some(r)                  => r.displayName
      case None                     => id
    }

  private def names(ids: Vector[String], ev: EvidenceSet): String =
    ids.map(name(_, ev)).mkString(", ")

  private def win(a: ProposedAtom, plan: RuntimePlan): String = {
    val w = a.window.getOrElse(plan.window)
    s"window ${w.startYear}-${w.endYear}"
  }

  def renderAtom(
      a: ProposedAtom,
      outcome: AtomOutcome,
      ev: EvidenceSet,
      plan: RuntimePlan
  ): String =
    a.atomType match {
      case AtomType.METRIC =>
        val k = a.metric.get
        s"${name(a.subjects.head, ev)}: ${k.phrase} ${a.comparator.get.words} ${a.value.get}, ${win(a, plan)}."
      case AtomType.RANKING =>
        val k = a.metric.get
        a.rankingKind.get match {
          case RankingKind.ORDER =>
            val rows = a.rows.get
            val ties = a.tieGroups.getOrElse(Vector.empty)
            val rowText = rows.map { r =>
              val g = ties.find(_.members.contains(r.researcherId))
              s"${name(r.researcherId, ev)} ${r.value}" + g.fold(" (no tie)")(t =>
                s" (tie group of ${t.members.size})"
              )
            }
            val tieText =
              ties.map(t => s"{${names(t.members, ev)}} at ${t.value} (size ${t.members.size})")
            s"Ranking by ${k.phrase}, ${win(a, plan)}, limit ${a.limit.get}: " + rowText.mkString(
              ", "
            ) + "." +
              (if (tieText.isEmpty) " No tie group touches the listed rows."
               else " Tie groups: " + tieText.mkString("; ") + ".") +
              a.cutGroup.fold(" The limit does not cut through a tie group.")(c =>
                s" The limit cuts through the tie group at ${c.value} (size ${c.size}); its order past the cut is by researcher ID only."
              )
          case RankingKind.TIE_GROUP =>
            s"${name(a.subjects.head, ev)} is in a tie group of ${a.size.get} researchers at ${k.phrase} ${a.value.get}, ${win(a, plan)}."
          case RankingKind.MAX =>
            s"Largest author team, ${win(a, plan)}: ${k.phrase} ${a.value.get}, reached by ${names(a.members.get, ev)}" +
              a.workIds.fold("")(ws => " on " + ws.mkString(", ")) + "."
          case RankingKind.POSITIVE_SET =>
            s"Researchers with ${k.phrase} above zero, ${win(a, plan)}: ${names(a.members.get, ev)}; no other researcher in the population has one."
        }
      case AtomType.EDGE =>
        val Vector(x, y) = a.subjects
        s"${name(x, ev)} and ${name(y, ev)} are direct coauthors, ${win(a, plan)}" +
          a.weight.fold("")(w => s": $w joint work" + (if (w == "1") "" else "s")) +
          a.workIds.fold("")(ws => " (" + ws.mkString(", ") + ")") +
          a.firstYear.fold("")(f => s", first year $f") + a.lastYear.fold("")(l =>
            s", last year $l"
          ) + "."
      case AtomType.DISTANCE_PATH =>
        val Vector(x, y) = a.subjects
        val evidencePath = outcome.matchedEvidenceIds.headOption.flatMap(ev.byId.get).collect {
          case EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Path(p)) => p
        }
        evidencePath.map(_.outcome).orElse(a.pathOutcome) match {
          case Some(PathOutcome.NO_PATH_DIFFERENT_COMPONENTS) =>
            s"No coauthorship path exists between ${name(x, ev)} and ${name(y, ev)}, ${win(a, plan)}: they are in different components."
          case Some(PathOutcome.NO_PATH_WITHIN_DEPTH) =>
            s"No coauthorship path between ${name(x, ev)} and ${name(y, ev)} within depth ${a.maxPathDepth.orElse(evidencePath.map(_.maxPathDepth)).getOrElse(0)}, ${win(a, plan)}; this bounded result does not mean they are unconnected."
          case _ =>
            s"Shortest coauthorship path from ${name(x, ev)} to ${name(y, ev)}, ${win(a, plan)}" +
              a.maxPathDepth.fold("")(d => s", max depth $d") + ": " +
              a.hops.fold("")(h => h.map(name(_, ev)).mkString(" -> ") + ", ") +
              a.hopCount.fold("")(h => s"$h hops") +
              a.shortestPathCount.fold("")(n =>
                s", $n distinct shortest path" + (if (n == 1) "" else "s")
              ) + "."
        }
      case AtomType.COMPONENT_COMMUNITY =>
        val scope = a.scopeId.get
        val kind =
          outcome.matchedEvidenceIds.headOption.flatMap(ev.byId.get).map(_.definition) match {
            case Some(Definitions.Component) =>
              s"Component $scope (fixture-only component summary, ${Definitions.Component})"
            case Some(Definitions.Community) =>
              s"Community $scope (fixture-only, ${Definitions.Community})"
            case Some(Definitions.Population) =>
              s"Population of the window (fixture-only, ${Definitions.Population})"
            case _ => scope
          }
        val parts = Vector(
          if (a.subjects.nonEmpty) Some("includes " + names(a.subjects, ev)) else None,
          a.members.map(ms => "members " + names(ms, ev)),
          a.size.map(s => s"$s researchers"),
          a.componentCount.map(c => s"$c components"),
          a.communityCount.map(c => s"$c communities"),
          a.pairCount.map(p => s"$p researcher pairs"),
          a.averageShortestPath.map(x => s"average shortest path $x"),
          a.diameter.map(d => s"diameter $d")
        ).flatten
        s"$kind, ${win(a, plan)}: " + parts.mkString(", ") + "."
      case AtomType.WORK =>
        s"Work ${a.workId.get}" + a.year.fold("")(y => s", year $y") + a.teamSize.fold("")(t =>
          s", team size $t"
        ) + "."
      case AtomType.IDENTITY_ATTRIBUTE =>
        s"${name(a.subjects.head, ev)}: ${a.attributeKind.get} ${a.attributeValue.get}."
      case AtomType.DESCRIPTIVE =>
        val id = outcome.matchedEvidenceIds.headOption.getOrElse("")
        s"Untrusted semantic context ($id) about ${name(a.subjects.head, ev)}: \"${a.excerpt.get}\""
    }

  /** The unverified non-numeric atoms of a PARTIALLY_SUPPORTED claim, by 8.1 free of digits and
    * other researchers' names.
    */
  def unverifiedText(a: ProposedAtom): String = a.atomType match {
    case AtomType.IDENTITY_ATTRIBUTE => a.attributeKind.get + " " + a.attributeValue.get
    case AtomType.DESCRIPTIVE        => a.excerpt.get
    case _                           => a.atomType.toString
  }

  /** CR3-2, the general verifier-side twin of the A1 §1.5 assembly checks and core answer
    * validation. A claim the verifier would keep is rendered exactly as assembly renders it. The
    * claim is reported (Some(reason)) and is then removed instead of failing the answer when:
    *   - the rendered claim fails core `AnswerClaim` validation;
    *   - its text or uncertainty contains a `p9-injection-markers-v1` marker;
    *   - an uncertainty unit occurs in a quarantined item;
    *   - it cites a quarantined item;
    *   - a researcher row it would produce has a display name that is not valid core text or
    *     contains a marker.
    * Any exception while rendering is also a reason, so no single claim can make assembly fail.
    */
  def renderedProblem(
      v: ClaimVerdict,
      ev: EvidenceSet,
      plan: RuntimePlan,
      provenance: Provenance
  ): Option[String] =
    try {
      keptClaim(v, ev, plan, provenance) match {
        case Left(errors) =>
          Some("the rendered claim fails core validation: " + errors.mkString("; "))
        case Right(c) =>
          val quarantined = ev.semantic.filter(_.quarantined)
          val quarantinedTexts = quarantined.flatMap(_.item.text.map(InjectionMarkers.normalize))
          val rowNames = rowsOf(plan, v).flatMap(id => ev.identity(id).map(_.displayName))
          (c.text +: c.uncertainty.toVector)
            .flatMap(InjectionMarkers.matched)
            .headOption
            .map(m => "the rendered text contains the marker '" + m + "'")
            .orElse(
              c.uncertainty
                .find(u =>
                  InjectionMarkers.echoesQuarantined(u, quarantinedTexts) ||
                    InjectionMarkers.echoesQuarantined(
                      u.stripPrefix("not supported by evidence: "),
                      quarantinedTexts
                    )
                )
                .map(_ => "the rendered uncertainty occurs in a quarantined item")
            )
            .orElse(
              c.evidenceIds
                .find(id => quarantined.exists(_.id == id.value))
                .map(_ => "the rendered claim cites a quarantined item")
            )
            .orElse(
              rowNames
                .find(n =>
                  !Text.isWellFormed(n) || Text.isBlank(n) || InjectionMarkers.matched(n).nonEmpty
                )
                .map(_ => "a researcher row display name fails answer validation")
            )
      }
    } catch {
      case scala.util.control.NonFatal(e) => Some("rendering failed: " + StageRunner.describe(e))
    }

  /** Researcher IDs of the rows a kept claim would produce (its verified ORDER atom of the plan's
    * ranking metric), as `researcherRows` selects them.
    */
  private def rowsOf(plan: RuntimePlan, v: ClaimVerdict): Vector[String] =
    v.candidate.atoms
      .zip(v.atoms)
      .collectFirst {
        case (a, o)
            if o.status == AtomStatus.VERIFIED && a.atomType == AtomType.RANKING &&
              a.rankingKind.contains(RankingKind.ORDER) && plan.core.rankingMetric.isDefined &&
              a.metric.flatMap(_.collaboration) == plan.core.rankingMetric =>
          a.rows.toVector.flatten.map(_.researcherId)
      }
      .getOrElse(Vector.empty)

  def keptClaim(
      v: ClaimVerdict,
      ev: EvidenceSet,
      plan: RuntimePlan,
      provenance: Provenance
  ): Either[Vector[ValidationError], AnswerClaim] = {
    val pairs = v.candidate.atoms.zip(v.atoms)
    val text = pairs
      .collect { case (a, o) if o.status == AtomStatus.VERIFIED => renderAtom(a, o, ev, plan) }
      .mkString(" ")
    val unverified = pairs.collect {
      case (a, o) if o.status != AtomStatus.VERIFIED => unverifiedText(a)
    }
    val uncertainty =
      if (v.status == VerificationStatus.PartiallySupported)
        Some("not supported by evidence: " + unverified.mkString("; "))
      else None
    val ids =
      v.atoms.flatMap(_.matchedEvidenceIds).distinct.flatMap(id => EvidenceId.parse(id).toOption)
    AnswerClaim.create(
      v.candidate.candidateId,
      text,
      ids,
      v.status,
      uncertainty,
      Some(plan.window),
      provenance
    )
  }

  def header(plan: RuntimePlan): String = {
    val w = plan.window
    val src = plan.windowSource match {
      case WindowSource.DEFAULT  => "fixture default: the question named no window"
      case WindowSource.QUESTION => "stated in the question"
      case WindowSource.REQUEST  => "stated in the request"
    }
    s"[$SyntheticFixtureLabel $FixtureName] Window ${w.startYear}-${w.endYear} ($src); graph run ${plan.binding.runId.value}."
  }

  def semanticNotice(s: SemanticStatus): String = s match {
    case SemanticStatus.OK =>
      " Semantic context is untrusted descriptive data; it never establishes a number, an identity or a graph relationship."
    case SemanticStatus.EMPTY =>
      " Semantic context was empty for this question; the answer uses graph evidence only."
    case SemanticStatus.UNAVAILABLE =>
      " Semantic context was unavailable (dependency failure); the answer uses graph evidence only."
    case SemanticStatus.TIMEOUT =>
      " Semantic context was unavailable (stage timeout); the answer uses graph evidence only."
    case SemanticStatus.NOT_REQUESTED => ""
  }

  /** Abstention summaries are rendered from the resolver's output and in-bundle IDENTITY_MATCH and
    * GRAPH_EDGE evidence only. Every value is copied from that evidence.
    */
  def abstentionSummary(
      reason: AbstentionReason,
      plan: RuntimePlan,
      resolution: Option[Resolution],
      ev: EvidenceSet
  ): String = {
    val w = plan.window
    val body = reason match {
      case AbstentionReason.AMBIGUOUS_IDENTITY =>
        val cands = resolution.toVector.flatMap(_.ambiguous).flatMap(_.candidates)
        "Abstained: a requested name matches more than one researcher in the identity registry, so no identity is guessed and no path is computed. " +
          cands
            .flatMap { c =>
              ev.identity(c.researcherId.value).map { r =>
                val coauthors = ev.records
                  .collect {
                    case EvidenceRecord(_, _, _, _, _, rw, EvidencePayload.Edge(e))
                        if rw.contains(w) && (e.researcherA == r.id || e.researcherB == r.id) =>
                      if (e.researcherA == r.id) e.researcherB.value else e.researcherA.value
                  }
                  .distinct
                  .sorted(UnsignedUtf8.ordering)
                s"Candidate ${r.displayName}, source identifier ${r.id.value}: ${r.institution}, identity confidence ${r.confidence}, " +
                  s"direct coauthors in window ${w.startYear}-${w.endYear}: " + (if (
                                                                                   coauthors.isEmpty
                                                                                 ) "none"
                                                                                 else
                                                                                   names(
                                                                                     coauthors,
                                                                                     ev
                                                                                   )) + "."
              }
            }
            .mkString(" ")
      case AbstentionReason.MISSING_IDENTITY =>
        "Abstained: a requested name matches no researcher in the identity registry, so nothing is inferred about it."
      case AbstentionReason.NO_WINDOW_DATA =>
        s"Abstained: graph run ${plan.binding.runId.value} has no metric records for window ${w.startYear}-${w.endYear}; no other window is substituted."
      case AbstentionReason.POPULATION_UNAVAILABLE =>
        s"Abstained: population record missing for window ${w.startYear}-${w.endYear} in graph run ${plan.binding.runId.value}; " +
          "the ranking cannot be verified, and no other window is substituted."
      case AbstentionReason.TOPIC_UNSUPPORTED =>
        "Abstained: the topic filter cannot be applied from the available evidence. The fixture has no topic evidence for the requested topic, and semantic retrieval returned no hits; an unfiltered ranking is not presented as a topic ranking."
      case AbstentionReason.SYNTHESIS_SCHEMA_FAILURE =>
        "Abstained: the synthesis output failed schema validation on every attempt within the configured retry bound."
      case AbstentionReason.NO_CLAIM_SURVIVED =>
        "Abstained: no candidate claim survived verification."
    }
    s"[$SyntheticFixtureLabel $FixtureName] " + body
  }

  /** Researcher rows from the kept claim that holds the verified ORDER atom of the plan's ranking
    * metric. Ranks are competition ranks, so equal values share a rank.
    */
  def researcherRows(
      plan: RuntimePlan,
      kept: Vector[ClaimVerdict],
      ev: EvidenceSet
  ): Either[Vector[ValidationError], Vector[ResearcherAnswer]] = {
    val target = plan.core.rankingMetric
    val atom = kept.iterator
      .flatMap { v =>
        v.candidate.atoms.zip(v.atoms).collectFirst {
          case (a, o)
              if o.status == AtomStatus.VERIFIED && a.atomType == AtomType.RANKING && a.rankingKind
                .contains(RankingKind.ORDER) &&
                a.metric.flatMap(_.collaboration) == target && target.isDefined =>
            a
        }
      }
      .nextOption()
    atom match {
      case None    => Right(Vector.empty)
      case Some(a) =>
        val key = a.metric.get
        val rows = a.rows.get.flatMap { r =>
          ev.records.collectFirst {
            case rec @ EvidenceRecord(_, _, _, _, _, _, EvidencePayload.Metrics(m))
                if m.researcherId.value == r.researcherId && rec.window.contains(
                  plan.window
                ) && rec.runId == plan.binding.runId =>
              (m, rec)
          }
        }
        val entries = rows.map { case (m, _) =>
          RankedEntry(m.researcherId.value, key.fromMetrics(m).getOrElse(0.0))
        }
        val ranks = Ranking.competitionRanks(entries)
        rows
          .zip(ranks)
          .foldLeft[Either[Vector[ValidationError], Vector[ResearcherAnswer]]](
            Right(Vector.empty)
          ) { case (acc, ((m, rec), rank)) =>
            acc.flatMap { out =>
              val ids = (rec.item.evidenceId +: ev
                .byLabel("EV-I-" + ev.identity(m.researcherId.value).map(_.label).getOrElse(""))
                .toVector
                .map(_.item.evidenceId)).distinct
              ResearcherAnswer
                .create(
                  m.researcherId,
                  ev.identity(m.researcherId.value)
                    .map(_.displayName)
                    .getOrElse(m.researcherId.value),
                  rank,
                  target.get,
                  key.fromMetrics(m).getOrElse(0.0),
                  Some(plan.window),
                  ids
                )
                .map(out :+ _)
            }
          }
    }
  }
}
