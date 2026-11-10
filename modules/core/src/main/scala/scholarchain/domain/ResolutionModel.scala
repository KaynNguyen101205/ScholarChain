package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The section 3 to 7 computation of policy `researcher-resolution-v1` (DRAFT) as pure functions of
// the bound runs (record 281 R-1): effective decisions (D-3, D-4), components (4.2), contradiction
// checks (4.3), the S-4 rung, the mention classes and reasons (6.1), and every output of section
// 7.6 built through the core producers. The same functions are the recomputation that the
// invariants T-1 to T-14 compare written outputs against (`ResolutionInvariants`). Every collection
// is sorted under UnsignedUtf8 before it is used, so no result depends on input order. Shared
// source for core and core212.

/** One effective decision per (kind, leftId, rightId) as stored (section 3). `citedIds` holds every
  * record ID of its records, distinct and sorted; `disagreeing` is D-4 (outcome CONFLICT with
  * reason DUPLICATE_DISAGREES); `records` is the number of its records, byte-identical repeats
  * included.
  */
final case class EffectiveDecision(
    kind: DecisionSubjectKind,
    leftId: String,
    rightId: String,
    outcome: MatchOutcome,
    citedIds: Vector[MatchDecisionV2Id],
    disagreeing: Boolean,
    records: Int
)

/** The fate of a component of two or more members (sections 4.3 and S-4). */
sealed abstract class ComponentStatus(val wire: String) extends WireEnum

object ComponentStatus extends WireEnumCompanion[ComponentStatus]("ComponentStatus") {
  case object Minted extends ComponentStatus("MINTED")
  case object Blocked extends ComponentStatus("BLOCKED")
  case object Unanchored extends ComponentStatus("UNANCHORED")

  val values: Vector[ComponentStatus] = Vector(Minted, Blocked, Unanchored)
}

/** One component of two or more members. `members` sorted; `edgeDecisionIds` every record ID cited
  * by its edges, distinct and sorted; `fired` and `facts` in check order; `anchorValue` the one
  * normalized OpenAlex author ID of a minted component.
  */
final case class ComponentModel(
    members: Vector[String],
    digest: String,
    edgeDecisionIds: Vector[MatchDecisionV2Id],
    fired: Vector[ContradictionCheck],
    facts: Vector[ReviewFact],
    status: ComponentStatus,
    anchorValue: Option[String],
    internalUnresolved: Boolean,
    orcidValues: Vector[String]
)

/** One minted researcher (sections 5, 7.5, 7.6). `anchor` is `AnchorKey.create(OPENALEX, value)`,
  * whose Left is an X-15 cause; `researcherId` is defined exactly when it is Right.
  */
final case class ResearcherModel(
    anchorValue: String,
    anchor: Either[Vector[ValidationError], AnchorKey],
    members: Vector[String],
    componentDigest: String,
    citedDecisionIds: Vector[MatchDecisionV2Id],
    anchorObservationIds: Vector[ExactObservationId],
    anchorGroupIds: Vector[ExactGroupId],
    displayName: String,
    nameVariants: Vector[String]
) {
  def researcherId: Option[ResearcherId] =
    anchor.toOption.map(a => StableIds.researcherIdFromAnchor(a))

  /** `anchorGroupId`: the one J04 group of the anchor's namespace and value, if any. Two or more
    * groups for one value is input this label does not state; it is refused by `groupProblem`.
    */
  def anchorGroupId: Option[ExactGroupId] = anchorGroupIds.headOption

  def groupProblem: Option[String] =
    if (anchorGroupIds.size > 1)
      Some("two or more openalex-author groups carry the anchor value of " + componentDigest)
    else None
}

/** The class of one mention of B-3 and every per-mention value the outputs carry. `year` is the
  * year of the one decoding `works` line of the mention's run of origin with its `workId`, or None
  * when there is not exactly one such line (never chosen or guessed).
  */
final case class MentionModel(
    mention: AuthorMention,
    origin: SourceType,
    mentionClass: MentionClass,
    reasons: Vector[String],
    componentDigest: Option[String],
    acceptedDecisionIds: Vector[MatchDecisionV2Id],
    blockingChecks: Option[Vector[ContradictionCheck]],
    researcherIndex: Option[Int],
    hasCandidate: Boolean,
    year: Option[Option[Int]]
) {
  def mentionId: String = mention.mentionId.value
}

/** One `ORCID_SPLIT_ACROSS_RESEARCHERS` item's inputs: researcher indexes and observation IDs. */
final case class OrcidSplitModel(
    value: String,
    researcherIndexes: Vector[Int],
    observationIds: Vector[ExactObservationId]
)

/** Run-level inputs that are not lines of a bound run: RID, P's SHA-256, the decision-slot entry's
  * snapshot and run directories (CFG), and GB.
  */
final case class ResolutionRunContext(
    runId: RunId,
    policySha256: String,
    config: ResolutionRunConfig,
    decisionGateByteBound: Option[Long]
)

/** The complete recomputation of one run (sections 3 to 7). */
final case class ResolutionModel(
    runs: ResolutionRules.BoundRuns,
    context: ResolutionRunContext,
    effective: Vector[EffectiveDecision],
    components: Vector[ComponentModel],
    researchers: Vector[ResearcherModel],
    mentions: Vector[MentionModel],
    orcidSplits: Vector[OrcidSplitModel],
    duplicatesCollapsed: Long,
    duplicatesDisagreeing: Long
) {
  lazy val byMention: Map[String, MentionModel] = mentions.map(m => m.mentionId -> m).toMap

  def researcherOf(m: MentionModel): Option[ResearcherModel] = m.researcherIndex.map(researchers)

  def componentsWithSingleAssertedOrcid: Long =
    components.count(c => c.status != ComponentStatus.Blocked && c.orcidValues.size == 1).toLong

  /** The resolution run's own evidence class (section 7.1): SYNTHETIC when any of the five own
    * classes is SYNTHETIC, otherwise REAL_SAMPLE_DERIVED.
    */
  def evidenceClass: String =
    if (ResolutionRules.ownClasses(runs).contains(ResolutionRules.Synthetic))
      ResolutionRules.Synthetic
    else "REAL_SAMPLE_DERIVED"
}

object ResolutionModel {

  private val Ns = IdentifierNamespace

  private def sortedIds(ids: Vector[MatchDecisionV2Id]): Vector[MatchDecisionV2Id] = {
    val byValue = ids.map(i => i.value -> i).toMap
    UnsignedUtf8.sorted(byValue.keys.toVector).map(byValue)
  }

  private def sortedStable[A <: StableIdValue](ids: Vector[A]): Vector[A] = {
    val byValue = ids.map(i => i.value -> i).toMap
    UnsignedUtf8.sorted(byValue.keys.toVector).map(byValue)
  }

  private def compareBytes(x: Array[Byte], y: Array[Byte]): Int = {
    val n = math.min(x.length, y.length)
    var i = 0
    var result = 0
    while (result == 0 && i < n) {
      result = (x(i) & 0xff) - (y(i) & 0xff)
      i += 1
    }
    if (result != 0) result else x.length - y.length
  }

  /** `values` sorted by `key` under UnsignedUtf8, compared component by component (the order of
    * `Ordering.Tuple3(UnsignedUtf8.ordering, ...)` for three components). Each key is encoded once
    * rather than at every comparison; the order is the same, because UnsignedUtf8 is the unsigned
    * byte order of exactly these encodings. Fewer than two values are returned unchanged, as a
    * comparison sort would. Used for the large sorts of the computation (record 391).
    */
  private[domain] def sortedByUtf8[A](values: Vector[A])(key: A => Vector[String]): Vector[A] =
    if (values.size < 2) values
    else {
      val ord = new Ordering[(Vector[Array[Byte]], A)] {
        def compare(p: (Vector[Array[Byte]], A), q: (Vector[Array[Byte]], A)): Int = {
          val n = math.min(p._1.size, q._1.size)
          var i = 0
          var result = 0
          while (result == 0 && i < n) {
            result = compareBytes(p._1(i), q._1(i))
            i += 1
          }
          if (result != 0) result else p._1.size - q._1.size
        }
      }
      values.map(v => (key(v).map(Utf8.encode), v)).sorted(ord).map(_._2)
    }

  /** D-3 and D-4 over the decision records, keyed by (kind, leftId, rightId) as stored. */
  def effectiveDecisions(records: Vector[MatchDecisionV2]): Vector[EffectiveDecision] = {
    val grouped = records.groupBy(r => (r.subjectKind.wire, r.leftId, r.rightId))
    val keys = sortedByUtf8(grouped.keys.toVector)(k => Vector(k._1, k._2, k._3))
    keys.map { k =>
      val rs = grouped(k)
      val outcomes = rs.map(_.outcome).distinct
      val byId = rs.map(r => r.decisionId.value -> r.decisionId).toMap
      val cited = UnsignedUtf8.sorted(byId.keys.toVector).map(byId)
      val disagree = outcomes.size > 1
      EffectiveDecision(
        rs.head.subjectKind,
        k._2,
        k._3,
        if (disagree) MatchOutcome.Conflict else outcomes.head,
        cited,
        disagree,
        rs.size
      )
    }
  }

  /** Connected components of the edge graph over `nodes` (section 4.2), each sorted, ordered by
    * their first member under UnsignedUtf8. Singletons included.
    */
  def components(nodes: Vector[String], edges: Vector[(String, String)]): Vector[Vector[String]] = {
    val parent = scala.collection.mutable.HashMap.empty[String, String]
    nodes.foreach(n => parent.update(n, n))
    def find(x: String): String = {
      var r = x
      while (parent(r) != r) r = parent(r)
      var c = x
      while (parent(c) != r) { val n = parent(c); parent.update(c, r); c = n }
      r
    }
    edges.foreach { case (a, b) =>
      if (parent.contains(a) && parent.contains(b)) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) {
          if (UnsignedUtf8.compare(ra, rb) < 0) parent.update(rb, ra) else parent.update(ra, rb)
        }
      }
    }
    val groups = nodes.distinct.groupBy(find).values.toVector.map(UnsignedUtf8.sorted)
    sortedByUtf8(groups)(g => Vector(g.head))
  }

  /** S-5: the rawName held by the most members, ties to the smallest under UnsignedUtf8; the other
    * distinct rawNames sorted. Names are compared as exact strings.
    */
  def displayNames(rawNames: Vector[String]): (String, Vector[String]) = {
    val counts = rawNames.groupBy(identity).map { case (k, v) => k -> v.size }
    val best = counts.values.max
    val display = UnsignedUtf8.sorted(counts.filter(_._2 == best).keys.toVector).head
    (display, UnsignedUtf8.sorted(counts.keys.toVector.filterNot(_ == display)))
  }

  /** The decisions of `mm` with both endpoints in one component, bucketed by that component's index
    * (`compOf` maps each member of a component of two or more members to its index), in one pass
    * over `mm`. Each bucket keeps the order of `mm`: it is exactly `mm` filtered to the decisions
    * whose two endpoints are members of that component. A decision with an endpoint in no such
    * component, or with its endpoints in two different components, is in no bucket.
    */
  private[domain] def innerDecisions(
      compOf: Map[String, Int],
      mm: Vector[EffectiveDecision]
  ): Map[Int, Vector[EffectiveDecision]] =
    mm.flatMap { e =>
      (compOf.get(e.leftId), compOf.get(e.rightId)) match {
        case (Some(a), Some(b)) if a == b => Vector(a -> e)
        case _                            => Vector.empty
      }
    }.groupBy(_._1)
      .map { case (k, v) => k -> v.map(_._2) }

  /** For each ORCID value, the indexes of the researchers whose members carry it, ascending, built
    * in one pass over `researcherOrcids` (each researcher's values distinct).
    */
  private[domain] def researchersByValue(
      researcherOrcids: Vector[(Int, Vector[String])]
  ): Map[String, Vector[Int]] =
    researcherOrcids
      .flatMap { case (i, vs) => vs.map(v => v -> i) }
      .groupBy(_._1)
      .map { case (v, pairs) => v -> pairs.map(_._2) }

  /** The complete computation over the bound runs (S4, no rule before computation holding).
    *
    * Throws `IllegalStateException` when two decoded mention lines carry one `mentionId`: under the
    * precondition that cannot happen (barring a `digest128` collision, one `mentionId` is one
    * (workId, position), a shared slot that X-7 refuses before computation), and a result would
    * otherwise depend on line order. It is an operational stop of the driver, like
    * `ResolutionRules.s4Findings`, never a listed rule.
    */
  def compute(runs: ResolutionRules.BoundRuns, context: ResolutionRunContext): ResolutionModel = {
    val withOrigin = ResolutionRules.origins(runs)
    val byId: Map[String, (AuthorMention, SourceType)] =
      withOrigin.map(p => p._1.mentionId.value -> p).toMap
    if (byId.size != withOrigin.size)
      throw new IllegalStateException(
        "computation precondition violated: " + (withOrigin.size - byId.size) +
          " decoded mention line(s) repeat a mentionId (a shared slot, which X-7 refuses, or an" +
          " ID collision; the run must not compute)"
      )
    val nodes = sortedByUtf8(byId.keys.toVector)(k => Vector(k))
    val effective = effectiveDecisions(runs.records)
    val mm = effective.filter(_.kind == DecisionSubjectKind.MentionMention)
    val edges = mm.filter(e =>
      e.outcome == MatchOutcome.Accepted && byId.contains(e.leftId) && byId.contains(e.rightId)
    )
    val comps = components(nodes, edges.map(e => (e.leftId, e.rightId)))
    // Components of two or more members, in component order; `compOf` maps each member to its
    // component's index here, which is also its index in `componentModels` below.
    val multi = comps.filter(_.size >= 2)
    val compOf: Map[String, Int] =
      multi.zipWithIndex.flatMap { case (members, i) => members.map(_ -> i) }.toMap
    val innerByComp: Map[Int, Vector[EffectiveDecision]] = innerDecisions(compOf, mm)
    def innerOf(ci: Int): Vector[EffectiveDecision] = innerByComp.getOrElse(ci, Vector.empty)

    // Normalized J03 values per mention, per namespace, and the observations carrying them.
    val observations = runs.identifier.observations.decoded.filter(o =>
      o.subjectKind == SourceSubjectKind.Mention &&
        (o.namespace == Ns.Orcid || o.namespace == Ns.OpenAlexAuthor)
    )
    val obsBySubject: Map[String, Vector[ObservationRead]] =
      observations.groupBy(_.subjectId)
    def carried(ns: IdentifierNamespace, members: Vector[String]): Vector[ObservationRead] =
      members.distinct
        .flatMap(m => obsBySubject.getOrElse(m, Vector.empty))
        .filter(_.namespace == ns)
    def values(ns: IdentifierNamespace, members: Vector[String]): Vector[String] =
      UnsignedUtf8.sorted(carried(ns, members).map(_.normalizedValue).distinct)

    // Checks C-1 to C-6 and C-8 per component of two or more members.
    final case class Pre(
        members: Vector[String],
        digest: String,
        edgeIds: Vector[MatchDecisionV2Id],
        fired: Vector[(ContradictionCheck, ReviewFact)],
        oaValues: Vector[String],
        orcidValues: Vector[String],
        internalUnresolved: Boolean
    )
    val pre = multi.zipWithIndex.map { case (members, ci) =>
      val inner = innerOf(ci)
      val digest = ResolutionIds.componentDigest(members.map(byId).map(_._1.mentionId))
      val edgeIds = sortedIds(inner.filter(_.outcome == MatchOutcome.Accepted).flatMap(_.citedIds))
      val rejected = sortedIds(inner.filter(_.outcome == MatchOutcome.Rejected).flatMap(_.citedIds))
      val conflict = sortedIds(inner.filter(_.outcome == MatchOutcome.Conflict).flatMap(_.citedIds))
      val ms = members.map(byId).map(_._1)
      val shared = ms.groupBy(_.workId.value).filter(_._2.size >= 2)
      val sharedWorks = UnsignedUtf8.sorted(shared.keys.toVector).flatMap { w =>
        val positions = shared(w).map(_.position.toLong).distinct.sorted
        if (positions.size >= 2) Some(ReviewFact.SharedWork(shared(w).head.workId, positions))
        else None
      }
      val orcid = values(Ns.Orcid, members)
      val oa = values(Ns.OpenAlexAuthor, members)
      val suffixes = members
        .map(byId)
        .filter(_._2 == SourceType.Dblp)
        .flatMap(_._1.homonymSuffix)
        .filter(_.nonEmpty)
        .distinct
      val fired = Vector(
        if (rejected.nonEmpty)
          Some(ContradictionCheck.C1 -> ReviewFact.Decisions(ContradictionCheck.C1, rejected))
        else None,
        if (conflict.nonEmpty)
          Some(ContradictionCheck.C2 -> ReviewFact.Decisions(ContradictionCheck.C2, conflict))
        else None,
        if (sharedWorks.nonEmpty) Some(ContradictionCheck.C3 -> ReviewFact.SharedWorks(sharedWorks))
        else None,
        if (orcid.size >= 2)
          Some(
            ContradictionCheck.C4 -> ReviewFact
              .DistinctValues(ContradictionCheck.C4, Ns.Orcid.wire, orcid.size.toLong)
          )
        else None,
        if (oa.size >= 2)
          Some(
            ContradictionCheck.C5 ->
              ReviewFact
                .DistinctValues(ContradictionCheck.C5, Ns.OpenAlexAuthor.wire, oa.size.toLong)
          )
        else None,
        if (members.size.toLong > ResolutionRules.MaxClusterMembers)
          Some(
            ContradictionCheck.C6 -> ReviewFact
              .Oversize(members.size.toLong, ResolutionRules.MaxClusterMembers)
          )
        else None,
        if (suffixes.size >= 2)
          Some(ContradictionCheck.C8 -> ReviewFact.Suffixes("homonymSuffix", suffixes.size.toLong))
        else None
      ).flatten
      val unresolved = inner.exists(_.outcome == MatchOutcome.Unresolved)
      Pre(members, digest, edgeIds, fired, oa, orcid, unresolved)
    }

    // C-7 over M0, then the rung.
    val m0 = pre.filter(_.fired.isEmpty)
    val m0ByValue: Map[String, Vector[String]] =
      m0.flatMap(c => c.oaValues.map(_ -> c.digest)).groupBy(_._1).map { case (k, v) =>
        k -> v.map(_._2)
      }
    val componentModels = pre.map { p =>
      val c7: Option[(ContradictionCheck, ReviewFact)] =
        if (p.fired.nonEmpty) None
        else {
          val others = p.oaValues
            .flatMap(v => m0ByValue.getOrElse(v, Vector.empty))
            .filter(_ != p.digest)
          if (others.isEmpty) None
          else
            Some(
              ContradictionCheck.C7 -> ReviewFact.AnchorShared(
                Vector(
                  ReviewFact.AnchorShare(
                    Ns.OpenAlexAuthor.wire,
                    UnsignedUtf8.sorted(others.distinct)
                  )
                )
              )
            )
        }
      val all = (p.fired ++ c7.toVector).sortBy(f => ContradictionCheck.values.indexOf(f._1))
      val status =
        if (all.nonEmpty) ComponentStatus.Blocked
        else if (p.oaValues.size == 1) ComponentStatus.Minted
        else ComponentStatus.Unanchored
      ComponentModel(
        p.members,
        p.digest,
        p.edgeIds,
        all.map(_._1),
        all.map(_._2),
        status,
        if (status == ComponentStatus.Minted) p.oaValues.headOption else None,
        p.internalUnresolved,
        p.orcidValues
      )
    }

    val groupsByValue = runs.identifier.groups.decoded
      .filter(_.namespace == Ns.OpenAlexAuthor)
      .groupBy(_.normalizedValue)
    val minted = componentModels.filter(_.status == ComponentStatus.Minted)
    val researchers = minted.map { c =>
      val value = c.anchorValue.get
      val obsIds = sortedStable(
        carried(Ns.OpenAlexAuthor, c.members)
          .filter(_.normalizedValue == value)
          .map(_.observationId)
      )
      val groupIds = sortedStable(groupsByValue.getOrElse(value, Vector.empty).map(_.groupId))
      val (display, variants) = displayNames(c.members.map(byId).map(_._1.rawName))
      ResearcherModel(
        value,
        AnchorKey.create(SourceType.OpenAlex, value),
        c.members,
        c.digest,
        c.edgeDecisionIds,
        obsIds,
        groupIds,
        display,
        variants
      )
    }

    // Mention classes (section 6.1). `compOf` (above) indexes `componentModels` too.
    val researcherOfComp: Map[Int, Int] = componentModels.zipWithIndex
      .filter(_._1.status == ComponentStatus.Minted)
      .map(_._2)
      .zipWithIndex
      .toMap
    val incident: Map[String, Vector[EffectiveDecision]] =
      mm.flatMap(e => Vector(e.leftId -> e, e.rightId -> e))
        .groupBy(_._1)
        .map { case (k, v) => k -> v.map(_._2) }
    val withCandidate: Set[String] = runs.candidate.candidates
      .filter(_.subjectKind == SourceSubjectKind.Mention)
      .flatMap(c => Vector(c.leftId, c.rightId))
      .toSet
    def worksOf(run: SourceRunRead): Map[String, Vector[WorkRecord]] =
      run.works.decoded.groupBy(_.workId.value)
    val dblpWorks = worksOf(runs.dblp)
    val openalexWorks = worksOf(runs.openalex)

    val mentionModels = nodes.map { id =>
      val (m, origin) = byId(id)
      val works = (if (origin == SourceType.Dblp) dblpWorks else openalexWorks)
        .getOrElse(m.workId.value, Vector.empty)
      val year = if (works.size == 1) Some(works.head.year) else None
      val has = withCandidate.contains(id)
      val inc = incident.getOrElse(id, Vector.empty)
      val accepted =
        sortedIds(inc.filter(e => e.outcome == MatchOutcome.Accepted).flatMap(_.citedIds))
      compOf.get(id) match {
        case Some(ci) =>
          val c = componentModels(ci)
          c.status match {
            case ComponentStatus.Minted =>
              MentionModel(
                m,
                origin,
                MentionClass.Mapped,
                Vector.empty,
                Some(c.digest),
                accepted,
                None,
                researcherOfComp.get(ci),
                has,
                year
              )
            case ComponentStatus.Blocked =>
              val reasons =
                UnsignedUtf8.sorted(c.fired.map(f => "COMPONENT_CONTRADICTION(" + f.wire + ")"))
              MentionModel(
                m,
                origin,
                MentionClass.Conflict,
                reasons,
                Some(c.digest),
                accepted,
                Some(c.fired),
                None,
                has,
                year
              )
            case _ =>
              MentionModel(
                m,
                origin,
                MentionClass.Unresolved,
                Vector("UNANCHORED_COMPONENT"),
                Some(c.digest),
                accepted,
                None,
                None,
                has,
                year
              )
          }
        case None =>
          val conflicts = inc.filter(_.outcome == MatchOutcome.Conflict)
          if (conflicts.nonEmpty) {
            val reasons = Vector(
              if (conflicts.exists(_.disagreeing)) Some("DUPLICATE_DISAGREES") else None,
              if (conflicts.exists(!_.disagreeing)) Some("PAIR_CONFLICT") else None
            ).flatten
            MentionModel(
              m,
              origin,
              MentionClass.Conflict,
              UnsignedUtf8.sorted(reasons),
              None,
              Vector.empty,
              None,
              None,
              has,
              year
            )
          } else if (inc.exists(_.outcome == MatchOutcome.Unresolved))
            MentionModel(
              m,
              origin,
              MentionClass.Unresolved,
              Vector("DECISION_UNRESOLVED"),
              None,
              Vector.empty,
              None,
              None,
              has,
              year
            )
          else if (has)
            MentionModel(
              m,
              origin,
              MentionClass.CoveredAllRejected,
              Vector.empty,
              None,
              Vector.empty,
              None,
              None,
              has,
              year
            )
          else
            MentionModel(
              m,
              origin,
              MentionClass.Uncovered,
              Vector(ResolutionOutputs.UncoveredMarker),
              None,
              Vector.empty,
              None,
              None,
              has,
              year
            )
      }
    }

    // ORCID values split across two or more minted researchers (section 7.3, 4.4).
    val researcherOrcids: Vector[(Int, Vector[String])] =
      researchers.zipWithIndex.map { case (r, i) => i -> values(Ns.Orcid, r.members) }
    val byOrcid: Map[String, Vector[Int]] = researchersByValue(researcherOrcids)
    val splitValues = UnsignedUtf8.sorted(byOrcid.filter(_._2.size >= 2).keys.toVector)
    val orcidSplits = splitValues.map { v =>
      val idx = byOrcid(v)
      val ids = sortedStable(
        carried(Ns.Orcid, idx.flatMap(i => researchers(i).members))
          .filter(_.normalizedValue == v)
          .map(_.observationId)
      )
      OrcidSplitModel(v, idx, ids)
    }

    val collapsed = effective.filterNot(_.disagreeing).map(e => (e.records - 1).toLong).sum
    val disagreeing = effective.count(_.disagreeing).toLong
    ResolutionModel(
      runs,
      context,
      effective,
      componentModels,
      researchers,
      mentionModels,
      orcidSplits,
      collapsed,
      disagreeing
    )
  }
}
