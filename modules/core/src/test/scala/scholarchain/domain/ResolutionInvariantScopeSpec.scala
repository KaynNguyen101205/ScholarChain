package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._

/** The read scope of T-1 and T-6 to T-10 under the A17 policy text (work order 5A-DE-A17; human
  * order 453 section 1; records 428, 433, 441 and 461). For T-1 to T-13 a researcher is a
  * `researcherId` carried by written membership rows, and its written members are the rows that
  * carry it, rows outside B-3 and repeated rows included (policy section 7.4, "Researchers and
  * written members"). T-1 compares the distinct member `mentionId` sets one-to-one with the minted
  * components, and checks classes on rows in B-3 only; T-6 and T-8 count rows with multiplicity;
  * T-7 is one-to-one with B-3; T-9 reads only the rows that carry a `researcherId` and the derived
  * decisions whose `leftId` is a written member, and recomputes from the written members' OBS and
  * GRP; T-10 reads the `researcherId` of membership rows and `authorship-v1` lines in B-3. Failure
  * inputs (ai), (aj), (ak) and (al) of section 11 are rebuilt on this world (d1 and o1 stand for
  * the policy's d11 and o11). Every expected set is derived by hand from the policy text for the
  * stated world. Shared test source for core and core212.
  */
class ResolutionInvariantScopeSpec extends AnyFunSuite {
  import ResolutionWorld._

  private def written(m: ResolutionModel): ResolutionWritten =
    ResolutionInvariants.writtenFromModel(m, Some(ResolutionProducers.expectedCompletion(m)))

  private def derivedFor(
      w: ResolutionWritten,
      mention: MentionId,
      template: MatchDecisionV2,
      anchorObservationIds: Vector[ExactObservationId],
      researcher: Option[ResearcherId] = None
  ): MatchDecisionV2 = {
    val digest = w.membership.find(_.mentionId.value == template.leftId).get.componentDigest.get
    ok(
      MatchDecisionV2.derived(
        mention,
        researcher.getOrElse(ok(ResearcherId.parse(template.rightId))),
        digest,
        template.citedDecisionIds.get,
        anchorObservationIds,
        template.anchorGroupId,
        template.dblpSnapshot,
        template.openalexSnapshot,
        template.provenance
      )
    )
  }

  test("baseline: the world's mapped and unmapped mentions, and nothing fails") {
    val m = Spec().model
    val w = written(m)
    assert(m.byMention(d1).mentionClass == MentionClass.Mapped)
    assert(m.byMention(d2).mentionClass == MentionClass.Unresolved)
    assert(w.derivedDecisions.map(_.leftId).toSet == Set(d1, o1))
    assert(ResolutionInvariants.failed(m, w).isEmpty)
  }

  test(
    "(ai) record 428 #73: an extra derived decision for a non-MAPPED mention fails exactly [T-10]"
  ) {
    val m = Spec().model
    val w = written(m)
    val template = w.derivedDecisions.find(_.leftId == d1).get
    val mention = w.membership.find(_.mentionId.value == d2).get.mentionId
    val extra = derivedFor(w, mention, template, template.anchorObservationIds.get)
    // It carries the researcher's own ID and anchor fields, so only its leftId is wrong.
    assert(extra.leftId == d2 && extra.rightId == template.rightId)
    assert(!m.researchers.flatMap(_.members).contains(d2))
    val r = ResolutionInvariants.evaluate(m, w.copy(derivedDecisions = w.derivedDecisions :+ extra))
    assert(r.failedInvariants == Vector("T-10"))
    assert(r.listing == Vector("X-10"))
  }

  /** Record 426 #77: a copy of d1's MAPPED membership row under a `mentionId` outside B-3. */
  private def withExtraMembershipOutsideB3(m: ResolutionModel): ResolutionWritten = {
    val w = written(m)
    val r0 = w.membership.find(_.mentionId.value == d1).get
    val outside = ok(MentionId.parse("mnt1:" + ("f" * 32)))
    assert(!m.byMention.contains(outside.value))
    val extra = ok(
      ResearcherMembership.create(
        outside,
        r0.workId,
        r0.source,
        r0.position,
        r0.mentionClass,
        r0.reasons,
        r0.researcherId,
        r0.componentDigest,
        r0.acceptedDecisionIds,
        r0.blockingChecks,
        r0.rulesFired,
        r0.anchorObservationIds,
        r0.anchorGroupId,
        r0.provenance
      )
    )
    w.copy(membership = w.membership :+ extra)
  }

  test("record 426 #77: an extra membership row outside B-3 fails T-14, not T-9 or T-10") {
    val m = Spec().model
    val r = ResolutionInvariants.evaluate(m, withExtraMembershipOutsideB3(m))
    // Determined by the policy text (:486, :490; record 428 B2).
    assert(r.failedInvariants.contains("T-14"), r.failedInvariants)
    assert(!r.failedInvariants.contains("T-9"), r.failedInvariants)
    assert(!r.failedInvariants.contains("T-10"), r.failedInvariants)
    assert(r.listing == Vector("X-10"))
  }

  test(
    "(aj) record 428 #77: an extra membership row outside B-3 fails exactly [T-1, T-6, T-7, T-14]"
  ) {
    val m = Spec().model
    val r = ResolutionInvariants.evaluate(m, withExtraMembershipOutsideB3(m))
    // Determined by the A17 text (human order 453 section 1): T-1 (the written members are not the
    // members of one minted component), T-6 (three member rows against mentionsMapped 2), T-7 (a
    // row outside B-3) and T-14 (an extra row); T-8, T-9 and T-10 hold.
    assert(r.failedInvariants == Vector("T-1", "T-6", "T-7", "T-14"))
    assert(r.listing == Vector("X-10"))
  }

  private def rowWith(
      r0: ResearcherMembership,
      mentionId: MentionId = null,
      mentionClass: MentionClass = null,
      reasons: Vector[String] = null,
      unmapped: Boolean = false
  ): ResearcherMembership =
    ok(
      ResearcherMembership.create(
        Option(mentionId).getOrElse(r0.mentionId),
        r0.workId,
        r0.source,
        r0.position,
        Option(mentionClass).getOrElse(r0.mentionClass),
        Option(reasons).getOrElse(r0.reasons),
        if (unmapped) None else r0.researcherId,
        r0.componentDigest,
        r0.acceptedDecisionIds,
        r0.blockingChecks,
        if (unmapped) None else r0.rulesFired,
        if (unmapped) None else r0.anchorObservationIds,
        if (unmapped) None else r0.anchorGroupId,
        r0.provenance
      )
    )

  test("(ak) record 441 F-2: a duplicated in-B-3 membership row fails exactly [T-6, T-7, T-14]") {
    val m = Spec().model
    val w = written(m)
    val r0 = w.membership.find(_.mentionId.value == d1).get
    assert(r0.researcherId.isDefined)
    val r = ResolutionInvariants.evaluate(m, w.copy(membership = w.membership :+ r0))
    // T-6 (three member rows), T-7 (a mention with two rows), T-14 (a duplicate row); T-1 holds
    // (the distinct members are d1 and o1, and each row has its mention's class), T-8, T-9 and
    // T-10 hold.
    assert(r.failedInvariants == Vector("T-6", "T-7", "T-14"))
    assert(r.listing == Vector("X-10"))
  }

  /** As X1 with the MAPPED `mention`'s row written UNRESOLVED, `reasons` [DECISION_UNRESOLVED], and
    * `researcherId`, `rulesFired`, `anchorObservationIds` and `anchorGroupId` null.
    */
  private def withMappedRowUnresolved(m: ResolutionModel, mention: String): ResolutionWritten = {
    val w = written(m)
    val r0 = w.membership.find(_.mentionId.value == mention).get
    assert(r0.mentionClass == MentionClass.Mapped && r0.researcherId.isDefined)
    val row = rowWith(
      r0,
      mentionClass = MentionClass.Unresolved,
      reasons = Vector("DECISION_UNRESOLVED"),
      unmapped = true
    )
    w.copy(membership = w.membership.map(x => if (x eq r0) row else x))
  }

  test(
    "(al) record 441 F-3: d1's row written UNRESOLVED fails exactly [T-1, T-6, T-8, T-10, T-14]"
  ) {
    val m = Spec().model
    // o1 carries A1 and d1 carries no OpenAlex author ID, so o1 alone recomputes the researcher.
    assert(!baseObservations.exists(_.subjectId == d1))
    val r = ResolutionInvariants.evaluate(m, withMappedRowUnresolved(m, d1))
    // T-9 reads only o1's row and o1's derived decision (its read set is not widened); T-7 holds.
    assert(r.failedInvariants == Vector("T-1", "T-6", "T-8", "T-10", "T-14"))
    assert(r.listing == Vector("X-10"))
  }

  test("record 461 item 4: the anchor carrier's row written UNRESOLVED also fails T-9 (rung 4)") {
    val m = Spec().model
    val r = ResolutionInvariants.evaluate(m, withMappedRowUnresolved(m, o1))
    // The researcher's only written member is d1, which carries no OpenAlex author ID, so T-9
    // recomputes rung 4 from the written members: no researcher may exist.
    assert(r.failedInvariants == Vector("T-1", "T-6", "T-8", "T-9", "T-10", "T-14"))
    assert(r.listing == Vector("X-10"))
  }

  test("T-1 control: a row outside B-3 with no researcherId fails exactly [T-7, T-14], not T-1") {
    val m = Spec().model
    val w = written(m)
    val r0 = w.membership.find(_.mentionId.value == d2).get
    assert(r0.mentionClass == MentionClass.Unresolved && r0.researcherId.isEmpty)
    val outside = ok(MentionId.parse("mnt1:" + ("e" * 32)))
    assert(!m.byMention.contains(outside.value))
    val r = ResolutionInvariants.evaluate(
      m,
      w.copy(membership = w.membership :+ rowWith(r0, mentionId = outside))
    )
    // A row outside B-3 has no recomputed class; it fails T-1 only through the researcher clause,
    // which it cannot meet without a researcherId (policy section 7.4 T-1).
    assert(r.failedInvariants == Vector("T-7", "T-14"))
    assert(r.listing == Vector("X-10"))
  }

  test("T-7: a missing row and a duplicate unmapped row each fail T-7 (and T-14 only)") {
    val m = Spec().model
    val w = written(m)
    val r2 = w.membership.find(_.mentionId.value == d2).get
    val missing =
      ResolutionInvariants.failed(m, w.copy(membership = w.membership.filterNot(_ eq r2)))
    assert(missing == Vector("T-7", "T-14"), missing)
    val dup = ResolutionInvariants.failed(m, w.copy(membership = w.membership :+ r2))
    assert(dup == Vector("T-7", "T-14"), dup)
  }

  test("T-1: researcher IDs are not compared by T-1; the member sets are, one-to-one") {
    val m = Spec().model
    val w = written(m)
    val other = StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.OpenAlex, A2)))
    // Every member row of the one researcher relabelled with another ID: the member set {d1, o1}
    // is still exactly the minted component, so T-1 holds; T-9 (the ID does not recompute), T-10
    // and T-14 fail.
    val relabelled = w.membership.map { x =>
      if (x.researcherId.isEmpty) x
      else
        ok(
          ResearcherMembership.create(
            x.mentionId,
            x.workId,
            x.source,
            x.position,
            x.mentionClass,
            x.reasons,
            Some(other),
            x.componentDigest,
            x.acceptedDecisionIds,
            x.blockingChecks,
            x.rulesFired,
            x.anchorObservationIds,
            x.anchorGroupId,
            x.provenance
          )
        )
    }
    val failed = ResolutionInvariants.failed(m, w.copy(membership = relabelled))
    assert(!failed.contains("T-1"), failed)
    assert(failed.contains("T-9") && failed.contains("T-10") && failed.contains("T-14"), failed)
  }

  test("in scope, T-9 and T-10 still fail: a wrong researcherId on a B-3 row") {
    val m = Spec().model
    val w = written(m)
    val r0 = w.membership.find(_.mentionId.value == d1).get
    val other = StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.OpenAlex, A2)))
    assert(!r0.researcherId.contains(other))
    val wrong = ok(
      ResearcherMembership.create(
        r0.mentionId,
        r0.workId,
        r0.source,
        r0.position,
        r0.mentionClass,
        r0.reasons,
        Some(other),
        r0.componentDigest,
        r0.acceptedDecisionIds,
        r0.blockingChecks,
        r0.rulesFired,
        r0.anchorObservationIds,
        r0.anchorGroupId,
        r0.provenance
      )
    )
    val failed = ResolutionInvariants.failed(
      m,
      w.copy(membership = w.membership.map(x => if (x eq r0) wrong else x))
    )
    assert(failed.contains("T-9") && failed.contains("T-10"), failed)
  }

  test("in scope, T-9 still fails: a member's derived decision with wrong anchor observations") {
    val m = Spec().model
    val w = written(m)
    val template = w.derivedDecisions.find(_.leftId == d1).get
    assert(template.anchorObservationIds.get.nonEmpty)
    val mention = w.membership.find(_.mentionId.value == d1).get.mentionId
    val stranger = ok(ExactObservationId.parse("eio1:" + ("f" * 32)))
    assert(!template.anchorObservationIds.get.contains(stranger))
    val wrong = derivedFor(w, mention, template, Vector(stranger))
    val failed = ResolutionInvariants.failed(
      m,
      w.copy(derivedDecisions = w.derivedDecisions.map(x => if (x eq template) wrong else x))
    )
    assert(failed.contains("T-9") && failed.contains("T-10"), failed)
  }

  test("in scope, T-9 and T-10 fail: a member's derived decision with a wrong rightId only") {
    val m = Spec().model
    val w = written(m)
    val template = w.derivedDecisions.find(_.leftId == d1).get
    val mention = w.membership.find(_.mentionId.value == d1).get.mentionId
    val other = StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.OpenAlex, A2)))
    assert(other.value != template.rightId)
    val wrong = derivedFor(w, mention, template, template.anchorObservationIds.get, Some(other))
    // Only rightId differs from the written decision; every anchor field is the researcher's own.
    assert(wrong.rightId == other.value && wrong.leftId == template.leftId)
    assert(wrong.anchorObservationIds == template.anchorObservationIds)
    assert(wrong.anchorGroupId == template.anchorGroupId && wrong.rulesFired == template.rulesFired)
    val r = ResolutionInvariants.evaluate(
      m,
      w.copy(derivedDecisions = w.derivedDecisions.map(x => if (x eq template) wrong else x))
    )
    // Policy :486 (d) and A.2 :804 (record 433 (3)): T-9 and T-10, and no other invariant reads
    // a decision's rightId.
    assert(r.failedInvariants == Vector("T-9", "T-10"))
    assert(r.listing == Vector("X-10"))
  }

  private def authorshipWith(
      a: AuthorshipRecord,
      mention: MentionId,
      researcher: Option[ResearcherId]
  ): AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        a.workId,
        mention,
        a.position,
        a.year,
        researcher,
        a.resolution,
        a.confidence,
        a.provenance
      )
    )

  test(
    "record 433 R-1: an extra authorship line outside B-3 with a researcherId fails exactly [T-12]"
  ) {
    val m = Spec().model
    val w = written(m)
    val a0 = w.authorships.find(_.mentionId.value == d1).get
    assert(a0.researcherId.isDefined && a0.resolution.contains(MatchOutcome.Accepted))
    val outside = ok(MentionId.parse("mnt1:" + ("f" * 32)))
    assert(!m.byMention.contains(outside.value))
    val extra = authorshipWith(a0, outside, a0.researcherId)
    assert(extra.researcherId.isDefined)
    val r = ResolutionInvariants.evaluate(m, w.copy(authorships = w.authorships :+ extra))
    // T-12 (c) extra ("and no other line", section 6.3); T-10 (a)-(e) speak of B-3 only (:486).
    assert(r.failedInvariants == Vector("T-12"))
    assert(r.listing == Vector("X-10"))
  }

  test(
    "record 433 R-1 control, in scope: a B-3 authorship line with a wrong researcherId fails T-10"
  ) {
    val m = Spec().model
    val w = written(m)
    val a0 = w.authorships.find(_.mentionId.value == d1).get
    val other = StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.OpenAlex, A2)))
    assert(!a0.researcherId.contains(other))
    val wrong = authorshipWith(a0, a0.mentionId, Some(other))
    val r = ResolutionInvariants.evaluate(
      m,
      w.copy(authorships = w.authorships.map(x => if (x eq a0) wrong else x))
    )
    // T-10 (e) and T-12 (d) (:486, :488).
    assert(r.failedInvariants == Vector("T-10", "T-12"))
    assert(r.listing == Vector("X-10"))
  }
}
