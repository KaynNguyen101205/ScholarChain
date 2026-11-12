package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The outputs of policy `researcher-resolution-v1` (DRAFT) built from the recomputation
// (`ResolutionModel`), the rules decided after computation (X-15, then X-10 over T-1 to T-14), and
// the null boundary of human decision D10 for the frozen `authorship-v1` contract. Pure functions;
// the written outputs (OUT) are compared with an independent recomputation from the bound runs,
// never with themselves. Shared source for core and core212.

/** Every output of section 7.6, as the core producers build it. A Left is a record its producer or
  * encoder refuses.
  */
final case class ResolutionOutputSet(
    authorships: Vector[Either[Vector[ValidationError], AuthorshipRecord]],
    membership: Vector[Either[Vector[ValidationError], ResearcherMembership]],
    derivedDecisions: Vector[Either[Vector[ValidationError], MatchDecisionV2]],
    researchers: Vector[Either[Vector[ValidationError], CanonicalResearcher]],
    reviewItems: Vector[Either[Vector[ValidationError], ReviewQueueItem]],
    counts: Either[Vector[ValidationError], ResearcherCount]
)

/** A computed record that its encoder refused (JOBS.md `resolution-encode-refusal-v1`): the
  * artifact and the record's key. Each counts as a difference from the recomputation.
  */
final case class EncodeRefusal(artifact: ResolutionArtifact, key: String)

/** The members of the computed `resolution-run-completion-v1` value that T-14 checks. `files`,
  * `jobs` and each upstream's `runDir` are not recomputed by any invariant (section 2.2, "Closed").
  */
final case class CompletionValue(
    runId: String,
    snapshot: String,
    policyVersion: String,
    policySha256: String,
    evidenceClass: String,
    producer: String,
    decisionGateByteBound: Option[Long],
    upstreams: Vector[CompletionUpstream],
    artifacts: Vector[CompletionArtifact]
)

/** One upstream of a completion value, without `runDir`. */
final case class CompletionUpstream(
    role: ResolutionUpstreamRole,
    runId: String,
    snapshot: String,
    completionSha256: String,
    evidenceClass: String,
    labels: Vector[String]
)

/** One artifact of a completion value, without `files`. */
final case class CompletionArtifact(
    artifact: ResolutionArtifact,
    schemaVersion: String,
    records: Long
)

object CompletionValue {
  def of(c: ResolutionRunCompletion): CompletionValue =
    CompletionValue(
      c.runId.value,
      c.snapshot,
      c.policyVersion,
      c.policySha256,
      c.evidenceClass,
      c.producer,
      c.decisionGateByteBound,
      c.upstreams.map(u =>
        CompletionUpstream(
          u.role,
          u.runId.value,
          u.snapshot,
          u.completionSha256,
          u.evidenceClass,
          u.labels
        )
      ),
      c.artifacts.map(a => CompletionArtifact(a.artifact, a.schemaVersion, a.records))
    )
}

/** OUT: the written outputs, decoded, with the encode refusals, and the computed completion value
  * (None when the run could not compute one). The order of every collection is never read.
  */
final case class ResolutionWritten(
    authorships: Vector[AuthorshipRecord],
    membership: Vector[ResearcherMembership],
    derivedDecisions: Vector[MatchDecisionV2],
    researchers: Vector[CanonicalResearcher],
    reviewItems: Vector[ReviewQueueItem],
    counts: Vector[ResearcherCount],
    encodeRefusals: Vector[EncodeRefusal],
    completion: Option[CompletionValue]
)

/** The result of the rules decided after computation: X-15, or X-10 with the failed invariants
  * (ascending, `T-1` to `T-14`), or nothing.
  */
final case class PostComputationResult(
    findings: Vector[RuleFinding],
    failedInvariants: Vector[String]
) {
  def listing: Vector[String] = findings.map(_.rule)
  def refused: Boolean = findings.nonEmpty
}

/** Human decision D10: the frozen `authorship-v1` validator does not check null `workId` or
  * `mentionId`, nor `Some(null)` in its options, and unboxes a `Some(null)` confidence or year to 0.
  * Every new producer and gate boundary of this label checks those nulls here before it invokes the
  * frozen contract (its validator or its encoder), so a null confidence is never written as 0.
  */
object ResolutionBoundary {

  def authorshipNullProblems(a: AuthorshipRecord): Vector[ValidationError] =
    if (a == null) Vector(ValidationError("$", "must not be null"))
    else {
      val e = new Errors
      e.when(a.workId == null, "workId", "must not be null")
      e.when(a.mentionId == null, "mentionId", "must not be null")
      e.when(a.provenance == null, "provenance", "must not be null")
      ResolutionLex.noNullOption(e, "year", a.year)
      ResolutionLex.noNullOption(e, "researcherId", a.researcherId)
      ResolutionLex.noNullOption(e, "resolution", a.resolution)
      ResolutionLex.noNullOption(e, "confidence", a.confidence)
      e.result
    }

  /** The frozen validator's result, invoked only after the null boundary holds. */
  def validateAuthorship(a: AuthorshipRecord): Vector[ValidationError] = {
    val nulls = authorshipNullProblems(a)
    if (nulls.nonEmpty) nulls else AuthorshipRecord.validate(a)
  }

  /** The canonical line of an `authorship-v1` record, LF excluded, or Left. */
  def encodeAuthorship(a: AuthorshipRecord): Either[Vector[ValidationError], Array[Byte]] = {
    val problems = validateAuthorship(a)
    if (problems.nonEmpty) Left(problems) else Right(ResolutionWire.encodeLine(AuthorshipRecord, a))
  }
}

object ResolutionProducers {

  private def provenanceOf(
      m: MentionModel,
      runId: RunId
  ): Either[Vector[ValidationError], Provenance] =
    m.mention.provenance.sources match {
      case Vector(one) => ResolutionOutputs.mentionProvenance(one, runId)
      case _           =>
        Left(
          Vector(ValidationError("provenance.sources", "a mention line needs exactly one source"))
        )
    }

  private def resolutionOf(c: MentionClass): Option[MatchOutcome] =
    c match {
      case MentionClass.Mapped             => Some(MatchOutcome.Accepted)
      case MentionClass.Conflict           => Some(MatchOutcome.Conflict)
      case MentionClass.Unresolved         => Some(MatchOutcome.Unresolved)
      case MentionClass.CoveredAllRejected => Some(MatchOutcome.Rejected)
      case _                               => None
    }

  private def researcher(
      model: ResolutionModel,
      m: MentionModel
  ): Either[Vector[ValidationError], Option[ResearcherModel]] =
    model.researcherOf(m) match {
      case None    => Right(None)
      case Some(r) =>
        val problem = r.groupProblem.orElse(
          if (r.researcherId.isEmpty) Some("the anchor key cannot be built") else None
        )
        problem match {
          case Some(p) => Left(Vector(ValidationError("researcherId", p)))
          case None    => Right(Some(r))
        }
    }

  def authorship(
      model: ResolutionModel,
      m: MentionModel
  ): Either[Vector[ValidationError], AuthorshipRecord] =
    m.year match {
      case None =>
        Left(Vector(ValidationError("year", "no single works line carries the mention's workId")))
      case Some(year) =>
        researcher(model, m).flatMap { r =>
          m.mention.provenance.sources match {
            case Vector(source) =>
              ResolutionOutputs.authorship(
                m.mention.workId,
                m.mention.mentionId,
                m.mention.position,
                year,
                r.flatMap(_.researcherId),
                resolutionOf(m.mentionClass),
                source,
                model.context.runId
              )
            case _ => Left(Vector(ValidationError("provenance.sources", "exactly one source")))
          }
        }
    }

  def membership(
      model: ResolutionModel,
      m: MentionModel
  ): Either[Vector[ValidationError], ResearcherMembership] =
    for {
      r <- researcher(model, m)
      p <- provenanceOf(m, model.context.runId)
      row <- ResearcherMembership.create(
        m.mention.mentionId,
        m.mention.workId,
        m.origin,
        m.mention.position.toLong,
        m.mentionClass,
        m.reasons,
        r.flatMap(_.researcherId),
        m.componentDigest,
        m.acceptedDecisionIds,
        m.blockingChecks,
        r.map(_ => ResolutionOutputs.Rung2RulesFired),
        r.map(_.anchorObservationIds),
        r.flatMap(_.anchorGroupId),
        p
      )
    } yield row

  def derived(
      model: ResolutionModel,
      m: MentionModel
  ): Option[Either[Vector[ValidationError], MatchDecisionV2]] =
    if (m.mentionClass != MentionClass.Mapped) None
    else
      Some(for {
        r <- researcher(model, m)
        rr <- r.toRight(
          Vector(ValidationError("researcherId", "a MAPPED mention has a researcher"))
        )
        id <- rr.researcherId.toRight(Vector(ValidationError("researcherId", "anchor key")))
        p <- provenanceOf(m, model.context.runId)
        d <- MatchDecisionV2.derived(
          m.mention.mentionId,
          id,
          rr.componentDigest,
          rr.citedDecisionIds,
          rr.anchorObservationIds,
          rr.anchorGroupId,
          model.runs.dblp.snapshot,
          model.runs.openalex.snapshot,
          p
        )
      } yield d)

  def researcherRow(
      model: ResolutionModel,
      r: ResearcherModel
  ): Either[Vector[ValidationError], CanonicalResearcher] =
    ResolutionOutputs.researcherRow(
      r.displayName,
      r.nameVariants,
      r.anchorValue,
      model.context.runId
    )

  def reviewItems(
      model: ResolutionModel
  ): Vector[Either[Vector[ValidationError], ReviewQueueItem]] = {
    val runId = model.context.runId
    val blocked = model.components.filter(_.status == ComponentStatus.Blocked).map { c =>
      for {
        id <- ResolutionIds.reviewItemIdComponentBlocked(c.digest)
        p <- ResolutionOutputs.reviewItemProvenance(id, runId)
        item <- ReviewQueueItem.componentBlocked(
          c.members.map(x => model.byMention(x).mention.mentionId),
          c.edgeDecisionIds,
          c.fired,
          c.facts,
          p
        )
      } yield item
    }
    val splits = model.orcidSplits.map { s =>
      val ids = s.researcherIndexes.map(i => model.researchers(i).researcherId)
      if (ids.exists(_.isEmpty)) Left(Vector(ValidationError("researcherIds", "anchor key")))
      else {
        val sorted = {
          val byValue = ids.flatten.map(i => i.value -> i).toMap
          UnsignedUtf8.sorted(byValue.keys.toVector).map(byValue)
        }
        for {
          id <- ResolutionIds.reviewItemIdOrcidSplit(sorted)
          p <- ResolutionOutputs.reviewItemProvenance(id, runId)
          item <- ReviewQueueItem.orcidSplit(sorted, s.observationIds, p)
        } yield item
      }
    }
    blocked ++ splits
  }

  private def labelOrNull(o: Option[String]): String = o.orNull

  /** The header upstreams of section 7.1, in role order, with each run's own values. */
  def countUpstreams(model: ResolutionModel): Vector[CountUpstream] = {
    val runs = model.runs
    val c = runs.candidate
    Vector(
      CountUpstream(
        ResolutionUpstreamRole.Candidate,
        c.runId,
        c.completionSha256,
        c.evidenceClass,
        Vector(c.blockingPolicyVersion, c.featureSetVersion)
      ),
      CountUpstream(
        ResolutionUpstreamRole.DblpExtract,
        runs.dblp.runId,
        runs.dblp.completionSha256,
        runs.dblp.evidenceClass,
        Vector(labelOrNull(ResolutionRules.observedLabel(runs.dblp, ResolutionRules.DblpLabels)))
      ),
      CountUpstream(
        ResolutionUpstreamRole.Decision,
        runs.decisionCompletion.runId.value,
        runs.decisionCompletionSha256,
        runs.decisionCompletion.evidenceClass,
        Vector(runs.decisionCompletion.decisionPolicyVersion)
      ),
      CountUpstream(
        ResolutionUpstreamRole.Identifier,
        runs.identifier.runId,
        runs.identifier.completionSha256,
        runs.identifier.evidenceClass,
        Vector(labelOrNull(c.identifier.flatMap(_.policyVersion)))
      ),
      CountUpstream(
        ResolutionUpstreamRole.SourceNormalize,
        runs.openalex.runId,
        runs.openalex.completionSha256,
        runs.openalex.evidenceClass,
        Vector(
          labelOrNull(ResolutionRules.observedLabel(runs.openalex, ResolutionRules.OpenAlexLabels))
        )
      )
    )
  }

  private val NA = CountText.NotApplicable

  private def n(x: Long): String = x.toString

  /** One row of the table (sections 7.2, 7.3). `source` None is the `ALL` row. */
  def countRow(model: ResolutionModel, source: Option[SourceType]): CountRow = {
    val all = source.isEmpty
    val ms = model.mentions.filter(m => source.forall(_ == m.origin))
    def count(c: MentionClass): Long = ms.count(_.mentionClass == c).toLong
    val mentions = ms.size.toLong
    val withCandidate = ms.count(_.hasCandidate).toLong
    val mapped = count(MentionClass.Mapped)
    val conflict = count(MentionClass.Conflict)
    val unresolved = count(MentionClass.Unresolved)
    val car = count(MentionClass.CoveredAllRejected)
    val uncovered = count(MentionClass.Uncovered)
    val conflicts = ms.filter(_.mentionClass == MentionClass.Conflict)
    val unresolvedMs = ms.filter(_.mentionClass == MentionClass.Unresolved)
    val researchers = model.researchers.filter(r =>
      source.forall(s => r.members.exists(x => model.byMention(x).origin == s))
    )
    val sizes = researchers.map(_.members.size.toLong)
    val co = model.runs.candidate
    val ocomps = model.components
    def allOnly(v: => String): String = if (all) v else NA
    val cells: Map[String, String] = Map(
      "mentions" -> n(mentions),
      "mentionsSeen" -> allOnly(RecordedCounter.headerText(co.sidesMention)),
      "mentionsWithPublishedCandidate" -> n(withCandidate),
      "mentionsMapped" -> n(mapped),
      "mentionsConflict" -> n(conflict),
      "mentionsUnresolved" -> n(unresolved),
      "mentionsCoveredAllRejected" -> n(car),
      "mentionsUncovered" -> n(uncovered),
      "distinctResolvedResearchers" -> n(researchers.size.toLong),
      "maxClusterSize" -> (if (sizes.isEmpty) NA else n(sizes.max)),
      "componentsMinted" -> allOnly(n(ocomps.count(_.status == ComponentStatus.Minted).toLong)),
      "componentsBlocked" -> allOnly(n(ocomps.count(_.status == ComponentStatus.Blocked).toLong)),
      "componentsUnanchored" -> allOnly(
        n(ocomps.count(_.status == ComponentStatus.Unanchored).toLong)
      ),
      "componentsWithInternalUnresolved" -> allOnly(n(ocomps.count(_.internalUnresolved).toLong)),
      "duplicateDecisionsCollapsed" -> allOnly(n(model.duplicatesCollapsed)),
      "duplicateDecisionsDisagreeing" -> allOnly(n(model.duplicatesDisagreeing)),
      "componentsWithSingleAssertedOrcid" -> allOnly(n(model.componentsWithSingleAssertedOrcid)),
      "orcidsSplitAcrossResearchers" -> allOnly(n(model.orcidSplits.size.toLong)),
      "candidateCoverage" -> CountText.ratio(withCandidate, mentions),
      "resolutionCoverage" -> CountText.ratio(mapped, mentions),
      "unresolvedRate" -> CountText.ratio(unresolved + conflict, withCandidate),
      "notMappedRate" -> CountText.ratio(mentions - mapped, mentions)
    )
    val uncoveredSplit =
      if (!all) ResearcherCount.UncoveredByReasonTokens.map(t => CountEntry(t, NA))
      else
        Vector(
          co.withoutCandidateNoCrossSourcePartner,
          co.withoutCandidateOverCap,
          co.withoutCandidateAllPartnersWithheld
        ).zip(ResearcherCount.UncoveredByReasonTokens).map { case (c, t) =>
          CountEntry(t, RecordedCounter.headerText(c))
        }
    val histogram = sizes.groupBy(identity).toVector.sortBy(_._1).map { case (size, v) =>
      HistogramEntry(n(size), n(v.size.toLong))
    }
    CountRow(
      if (all) "ALL" else if (source.contains(SourceType.Dblp)) "DBLP" else "OPENALEX",
      cells,
      ResearcherCount.ConflictByReasonTokens.map(t =>
        CountEntry(t, n(conflicts.count(_.reasons.contains(t)).toLong))
      ),
      ContradictionCheck.values.map(c =>
        CountEntry(c.wire, n(ms.count(_.blockingChecks.exists(_.contains(c))).toLong))
      ),
      ResearcherCount.UnresolvedByReasonTokens.map(t =>
        CountEntry(t, n(unresolvedMs.count(_.reasons.contains(t)).toLong))
      ),
      uncoveredSplit,
      histogram
    )
  }

  def counts(model: ResolutionModel): Either[Vector[ValidationError], ResearcherCount] = {
    val runs = model.runs
    val header = CountHeader(
      runs.dblp.snapshot,
      runs.openalex.snapshot,
      countUpstreams(model),
      model.context.runId.value,
      ResolutionOutputs.PolicyLabel,
      model.context.policySha256,
      model.evidenceClass,
      ResearcherCount.Options,
      ResolutionRules.MaxClusterMembersToken,
      Vector(
        CountEntry(
          "NOT_NORMALIZED_ORCID",
          RecordedCounter.headerText(runs.identifier.notNormalizedOrcid)
        ),
        CountEntry(
          "NOT_NORMALIZED_OPENALEX_AUTHOR",
          RecordedCounter.headerText(runs.identifier.notNormalizedOpenAlexAuthor)
        ),
        CountEntry(
          "PARTNERS_WITH_WITHHELD",
          RecordedCounter.headerText(runs.candidate.partnersWithWithheld)
        )
      )
    )
    val rows =
      Vector(Some(SourceType.Dblp), Some(SourceType.OpenAlex), None).map(s => countRow(model, s))
    ResolutionOutputs
      .countProvenance(model.context.runId)
      .flatMap(p => ResearcherCount.create(header, rows, p))
  }

  /** Every output of section 7.6, built from the model. */
  def outputs(model: ResolutionModel): ResolutionOutputSet =
    ResolutionOutputSet(
      model.mentions.map(m => authorship(model, m)),
      model.mentions.map(m => membership(model, m)),
      model.mentions.flatMap(m => derived(model, m).toVector),
      model.researchers.map(r => researcherRow(model, r)),
      reviewItems(model),
      counts(model)
    )

  /** The completion members T-14 recomputes (section 7.4), for the model's artifacts. */
  def expectedCompletion(model: ResolutionModel): CompletionValue = {
    val runs = model.runs
    val entry = model.context.config.decision.headOption
    val ups = countUpstreams(model)
    val upstreams = ups.map { u =>
      val snapshot = u.role match {
        case ResolutionUpstreamRole.Candidate   => runs.candidate.snapshot
        case ResolutionUpstreamRole.DblpExtract => runs.dblp.snapshot
        case ResolutionUpstreamRole.Decision    => runs.decisionCompletion.snapshot
        case ResolutionUpstreamRole.Identifier  => runs.identifier.snapshot
        case _                                  => runs.openalex.snapshot
      }
      CompletionUpstream(u.role, u.runId, snapshot, u.completionSha256, u.evidenceClass, u.labels)
    }
    val mapped = model.mentions.count(_.mentionClass == MentionClass.Mapped).toLong
    val items =
      model.components.count(_.status == ComponentStatus.Blocked).toLong + model.orcidSplits.size
    val records: Map[ResolutionArtifact, Long] = Map(
      ResolutionArtifact.Authorships -> model.mentions.size.toLong,
      ResolutionArtifact.Counts -> 1L,
      ResolutionArtifact.DerivedDecisions -> mapped,
      ResolutionArtifact.Membership -> model.mentions.size.toLong,
      ResolutionArtifact.Researchers -> model.researchers.size.toLong,
      ResolutionArtifact.ReviewItems -> items
    )
    CompletionValue(
      model.context.runId.value,
      entry.map(_.snapshot).orNull,
      ResolutionOutputs.PolicyLabel,
      model.context.policySha256,
      model.evidenceClass,
      ResolutionOutputs.Producer,
      model.context.decisionGateByteBound,
      upstreams,
      ResolutionArtifact.values.map(a => CompletionArtifact(a, a.schemaVersion, records(a)))
    )
  }
}

object ResolutionInvariants {

  val InvariantIds: Vector[String] = (1 to 14).map(i => "T-" + i).toVector

  // ---- X-15 -------------------------------------------------------------------------------------

  /** X-15 on the `researcher-v1` rows as T-14 recomputes them; the count is the number of minted
    * researchers whose row cannot be built.
    */
  def x15(model: ResolutionModel): Option[RuleFinding] = {
    val n = model.researchers.count(r => ResolutionProducers.researcherRow(model, r).isLeft)
    if (n == 0) None else Some(RuleFinding("X-15", n.toLong))
  }

  // ---- Comparison helpers -----------------------------------------------------------------------

  private def keyed[A](values: Vector[A])(key: A => String): (Map[String, A], Boolean) = {
    val grouped = values.groupBy(key)
    (grouped.map { case (k, v) => k -> v.head }, grouped.exists(_._2.size > 1))
  }

  /** Written equals expected as a set keyed by `key`, compared by encoded text: no missing, extra,
    * duplicate or differing record, and every expected record buildable.
    */
  private def sameSet[A](
      written: Vector[A],
      expected: Vector[Either[Vector[ValidationError], A]],
      key: A => String,
      text: A => String
  ): Boolean =
    if (expected.exists(_.isLeft)) false
    else {
      val exp = expected.collect { case Right(a) => a }
      val (w, wDup) = keyed(written)(key)
      val (e, eDup) = keyed(exp)(key)
      !wDup && !eDup && w.keySet == e.keySet && e.forall { case (k, a) => text(w(k)) == text(a) }
    }

  private def cell(c: ResearcherCount, row: String, col: String): Option[Long] =
    c.rows.find(_.row == row).flatMap(_.cells.get(col)).flatMap(ResolutionLex.countText)

  private def refused(written: ResolutionWritten, a: ResolutionArtifact): Boolean =
    written.encodeRefusals.exists(_.artifact == a)

  // ---- T-1 to T-14 ------------------------------------------------------------------------------

  /** Every failed invariant, ascending (`T-1` to `T-14`). */
  def failed(model: ResolutionModel, written: ResolutionWritten): Vector[String] = {
    val expected = ResolutionProducers.outputs(model)
    val runs = model.runs
    val count: Option[ResearcherCount] = written.counts match {
      case Vector(one) => Some(one)
      case _           => None
    }
    val rowsByMention = written.membership.groupBy(_.mentionId.value)
    val b3 = model.byMention
    val minted = model.researchers
    // Researchers and written members (section 7.4; human order 453 section 1, W-e2 and W-e3): for
    // T-1 to T-13 a researcher is a `researcherId` that written membership rows carry, and its
    // written members are the rows that carry it, rows outside B-3 and repeated rows included.
    val memberRows: Vector[ResearcherMembership] =
      written.membership.filter(_.researcherId.isDefined)
    val writtenResearchers: Map[String, Vector[ResearcherMembership]] =
      memberRows.groupBy(_.researcherId.get.value)
    // A researcher's distinct member `mentionId` values (T-1 and T-7 compare these).
    val writtenMemberSets: Map[String, Set[String]] =
      writtenResearchers.map { case (k, rows) => k -> rows.map(_.mentionId.value).toSet }
    def multiset(sets: Iterable[Set[String]]): Map[Set[String], Int] =
      sets.groupBy(identity).map { case (k, v) => k -> v.size }
    val classes = Vector(
      "mentionsMapped",
      "mentionsConflict",
      "mentionsUnresolved",
      "mentionsCoveredAllRejected",
      "mentionsUncovered"
    )
    def rowSum(c: ResearcherCount, row: String, cols: Vector[String]): Option[Long] = {
      val vs = cols.map(col => cell(c, row, col))
      if (vs.exists(_.isEmpty)) None else Some(vs.flatten.sum)
    }

    val t1 = count.exists { c =>
      ResearcherCount.RowNames.forall(r =>
        rowSum(c, r, classes).exists(s => cell(c, r, "mentions").contains(s))
      )
    } && written.membership.forall { row =>
      // The per-row class check runs only on rows in B-3: a row outside B-3 has no recomputed
      // class, `reasons` or `blockingChecks` (it fails T-7 and T-14, and T-1 only through the
      // researcher clause below, when it carries a `researcherId`).
      b3.get(row.mentionId.value).forall { m =>
        row.mentionClass == m.mentionClass && row.reasons == m.reasons &&
        row.blockingChecks == m.blockingChecks
      }
    } &&
      // One-to-one: the written members of each researcher are, as distinct `mentionId` values,
      // the members of one minted component, and each minted component is the member set of
      // exactly one researcher. Researcher IDs are not compared here (they are T-9's).
      multiset(writtenMemberSets.values) == multiset(minted.map(_.members.toSet))

    val t2 = count.exists { c =>
      ResearcherCount.RowNames.forall(r =>
        rowSum(c, r, classes.dropRight(1)).exists(s =>
          cell(c, r, "mentionsWithPublishedCandidate").contains(s)
        )
      )
    }

    val co = runs.candidate
    val counters = Vector(
      co.withoutCandidateNoCrossSourcePartner,
      co.withoutCandidateOverCap,
      co.withoutCandidateAllPartnersWithheld
    ).map(RecordedCounter.number)
    val t3 = count.exists { c =>
      counters.forall(_.isDefined) && {
        val uncoveredRows =
          written.membership.count(_.mentionClass == MentionClass.Uncovered).toLong
        val split = c.rows.find(_.row == "ALL").map(_.uncoveredByReason).getOrElse(Vector.empty)
        uncoveredRows == counters.flatten.sum &&
        cell(c, "ALL", "mentionsUncovered").contains(uncoveredRows) &&
        split.map(_.token) == ResearcherCount.UncoveredByReasonTokens &&
        split.map(_.value) == counters.flatten.map(_.toString)
      }
    }

    val decodedMentions =
      (runs.dblp.mentions.decoded.size + runs.openalex.mentions.decoded.size).toLong
    val t4 = count.exists(c =>
      RecordedCounter.number(co.sidesMention).contains(decodedMentions) &&
        cell(c, "ALL", "mentions").contains(decodedMentions)
    )

    val effMention = model.effective.count(_.kind == DecisionSubjectKind.MentionMention)
    val pcMention = co.candidates.count(_.subjectKind == SourceSubjectKind.Mention)
    val t5 = effMention == pcMention && model.effective.size == co.candidates.size

    // T-6: the written rows that carry a non-null `researcherId`, counted with multiplicity.
    val t6 = count.exists(c => cell(c, "ALL", "mentionsMapped").contains(memberRows.size.toLong))

    // Observations indexed by subject once, so each researcher reads only its members' own.
    val observationsBySubject: Map[String, Vector[ObservationRead]] =
      runs.identifier.observations.decoded
        .filter(_.subjectKind == SourceSubjectKind.Mention)
        .groupBy(_.subjectId)
    def distinctValues(ns: IdentifierNamespace, members: Set[String]): Int =
      members.toVector
        .flatMap(m => observationsBySubject.getOrElse(m, Vector.empty))
        .filter(_.namespace == ns)
        .map(_.normalizedValue)
        .distinct
        .size
    // T-7: exactly one-to-one with B-3 (a missing, a duplicate and an extra row each fail); no
    // mention in two researchers; no researcher's written members carry two ORCIDs or two OpenAlex
    // author IDs.
    val t7 = rowsByMention.forall(_._2.size == 1) && rowsByMention.keySet == b3.keySet &&
      writtenMemberSets.values.toVector.flatten.size ==
      writtenMemberSets.values.toVector.flatten.toSet.size &&
      writtenMemberSets.values.forall(ms =>
        distinctValues(IdentifierNamespace.Orcid, ms) <= 1 && distinctValues(
          IdentifierNamespace.OpenAlexAuthor,
          ms
        ) <= 1
      )

    // T-8: members counted as rows, with multiplicity; a written member outside B-3 has no run of
    // origin.
    val t8 = writtenResearchers.values.forall { rows =>
      val origins = rows.flatMap(x => b3.get(x.mentionId.value).map(_.origin))
      rows.size >= 2 && origins.contains(SourceType.Dblp) && origins.contains(SourceType.OpenAlex)
    }

    def anchorOf(
        m: MentionModel
    ): Option[(String, Vector[String], Vector[String], Option[String])] =
      model
        .researcherOf(m)
        .flatMap(r =>
          r.researcherId.map(id =>
            (
              id.value,
              ResolutionOutputs.Rung2RulesFired,
              r.anchorObservationIds.map(_.value),
              r.anchorGroupId.map(_.value)
            )
          )
        )
    // T-9 scope (human order 453 section 1; record 441 F-3): T-9 reads only the membership rows
    // that carry a `researcherId` and the emitted decisions whose `leftId` is a written member of a
    // researcher. Rung, ID, Q and group are recomputed from the written members' OBS and GRP. A row
    // of a MAPPED mention written non-MAPPED, and a decision whose `leftId` is no written member,
    // are no input of T-9 (they are judged by T-1, T-6, T-8, T-10 and T-14). Its read set is not
    // widened (A17b, record 467): a minted component whose ID no written row carries, such as one
    // with two or more groups for its anchor value, is no input of T-9 either.
    val oaGroupsByValue: Map[String, Vector[GroupRead]] = runs.identifier.groups.decoded
      .filter(_.namespace == IdentifierNamespace.OpenAlexAuthor)
      .groupBy(_.normalizedValue)
    // The recomputed (ID, rulesFired, anchorObservationIds, anchorGroupId) of a researcher from its
    // distinct written member `mentionId` values, or None when no researcher may exist (rung 4,
    // an anchor key that cannot be built, or two or more groups for the anchor value, record 380
    // choice 2: no group is selected, so no value of `anchorGroupId`, null included, recomputes).
    def recomputedAnchor(
        members: Set[String]
    ): Option[(String, Vector[String], Vector[String], Option[String])] = {
      val oa = members.toVector
        .flatMap(x => observationsBySubject.getOrElse(x, Vector.empty))
        .filter(_.namespace == IdentifierNamespace.OpenAlexAuthor)
      oa.map(_.normalizedValue).distinct match {
        case Vector(value) =>
          val q = UnsignedUtf8.sorted(
            oa.filter(_.normalizedValue == value).map(_.observationId.value).distinct
          )
          val groups = oaGroupsByValue.getOrElse(value, Vector.empty).map(_.groupId.value).distinct
          val group: Option[Option[String]] = groups match {
            case Vector()    => Some(None)
            case Vector(one) => Some(Some(one))
            case _           => None
          }
          for {
            g <- group
            key <- AnchorKey.create(SourceType.OpenAlex, value).toOption
          } yield (
            StableIds.researcherIdFromAnchor(key).value,
            ResolutionOutputs.Rung2RulesFired,
            q,
            g
          )
        case _ => None
      }
    }
    val decisionsByLeft: Map[String, Vector[MatchDecisionV2]] =
      written.derivedDecisions.groupBy(_.leftId)
    val t9 =
      writtenResearchers.forall { case (researcher, rows) =>
        val members = writtenMemberSets(researcher)
        recomputedAnchor(members).exists { case (id, rules, obs, group) =>
          researcher == id &&
          rows.forall(row =>
            row.rulesFired.contains(rules) &&
              row.anchorObservationIds.exists(_.map(_.value) == obs) &&
              row.anchorGroupId.map(_.value) == group
          ) &&
          members.toVector.flatMap(x => decisionsByLeft.getOrElse(x, Vector.empty)).forall { d =>
            d.rightId == id && d.rulesFired == rules &&
            d.anchorObservationIds.exists(_.map(_.value) == obs) &&
            d.anchorGroupId.map(_.value) == group
          }
        }
      }

    // T-10 reads the `researcherId` of membership rows in B-3 only (record 428 D); a row outside B-3
    // is a T-14 extra, and any other derived decision is a T-10 (c)/(e) extra, caught by T-10's set
    // comparison.
    val inB3: Vector[ResearcherMembership] =
      written.membership.filter(row => b3.contains(row.mentionId.value))

    def expectedId(id: String): Option[String] =
      b3.get(id).flatMap(anchorOf).map(_._1)
    val authorshipsSafe =
      written.authorships.forall(a => ResolutionBoundary.authorshipNullProblems(a).isEmpty)
    val t10 = !refused(written, ResolutionArtifact.DerivedDecisions) &&
      sameSet[MatchDecisionV2](
        written.derivedDecisions,
        expected.derivedDecisions,
        _.leftId,
        MatchDecisionV2.write
      ) &&
      inB3.forall(r => r.researcherId.map(_.value) == expectedId(r.mentionId.value)) &&
      authorshipsSafe &&
      // T-10 (a)-(e) speak of mentions of B-3 only (record 433 R-1): an authorship line whose
      // `mentionId` is outside B-3 is a T-12 (c) extra ("and no other line", section 6.3).
      written.authorships.forall(a =>
        !b3.contains(a.mentionId.value) ||
          a.researcherId.map(_.value) == expectedId(a.mentionId.value)
      )

    val t11 = count.exists(c =>
      cell(c, "ALL", "componentsWithSingleAssertedOrcid").contains(
        model.componentsWithSingleAssertedOrcid
      ) &&
        cell(c, "ALL", "orcidsSplitAcrossResearchers").contains(model.orcidSplits.size.toLong)
    )

    val t12 = !refused(written, ResolutionArtifact.Authorships) && authorshipsSafe &&
      sameSet[AuthorshipRecord](
        written.authorships,
        expected.authorships,
        _.mentionId.value,
        AuthorshipRecord.write
      )

    val t13 = !refused(written, ResolutionArtifact.ReviewItems) &&
      sameSet[ReviewQueueItem](
        written.reviewItems,
        expected.reviewItems,
        _.reviewItemId.value,
        ReviewQueueItem.write
      )

    val completionOk = written.completion.exists { got =>
      val exp = ResolutionProducers.expectedCompletion(model)
      got.runId == exp.runId && got.snapshot == exp.snapshot && got.policyVersion == exp.policyVersion &&
      got.policySha256 == exp.policySha256 && got.evidenceClass == exp.evidenceClass &&
      got.producer == exp.producer && got.decisionGateByteBound == exp.decisionGateByteBound &&
      got.upstreams == exp.upstreams &&
      got.artifacts.map(a => (a.artifact.wire, a.schemaVersion, a.records)) ==
        exp.artifacts.map(a => (a.artifact.wire, a.schemaVersion, a.records))
    }
    val t14 = !refused(written, ResolutionArtifact.Membership) &&
      !refused(written, ResolutionArtifact.Researchers) && !refused(
        written,
        ResolutionArtifact.Counts
      ) &&
      sameSet[ResearcherMembership](
        written.membership,
        expected.membership,
        _.mentionId.value,
        ResearcherMembership.write
      ) &&
      sameSet[CanonicalResearcher](
        written.researchers,
        expected.researchers,
        _.researcherId.value,
        CanonicalResearcher.write
      ) &&
      sameSet[ResearcherCount](
        written.counts,
        Vector(expected.counts),
        _ => "COUNTS",
        ResearcherCount.write
      ) &&
      completionOk

    Vector(t1, t2, t3, t4, t5, t6, t7, t8, t9, t10, t11, t12, t13, t14).zip(InvariantIds).collect {
      case (false, id) => id
    }
  }

  /** The rules decided after computation (section 11): X-15 first, evaluated only when no rule
    * before computation holds; then X-10, only when X-15 does not hold.
    */
  def evaluate(model: ResolutionModel, written: ResolutionWritten): PostComputationResult =
    x15(model) match {
      case Some(f) => PostComputationResult(Vector(f), Vector.empty)
      case None    =>
        val ts = failed(model, written)
        if (ts.isEmpty) PostComputationResult(Vector.empty, Vector.empty)
        else PostComputationResult(Vector(RuleFinding("X-10", ts.size.toLong)), ts)
    }

  /** OUT as the core producers would write it for `model`, with `completion`: what a correct run
    * writes. Every invariant holds on it unless an expected record cannot be built.
    */
  def writtenFromModel(
      model: ResolutionModel,
      completion: Option[CompletionValue]
  ): ResolutionWritten = {
    val o = ResolutionProducers.outputs(model)
    def ok[A](v: Vector[Either[Vector[ValidationError], A]]): Vector[A] = v.collect {
      case Right(a) => a
    }
    ResolutionWritten(
      ok(o.authorships),
      ok(o.membership),
      ok(o.derivedDecisions),
      ok(o.researchers),
      ok(o.reviewItems),
      o.counts.toOption.toVector,
      Vector.empty,
      completion
    )
  }
}
