package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** Work order 5A-DE-A17 (human order 453 section 1; record 461): the core regressions for the A17
  * failure inputs of section 11 that are not membership-row inputs. Q-3, resolution run (R10): an
  * outcome with a repeated `jobs[].job` cannot be read (the shared codec's R10; the (am) input is
  * the decision run's, and J10's outcome rule is `hadoop-engineer`'s). (an) and (an′) record 380
  * choice 4: the literal reading of X-3 and X-4. (ao) record 380 choice 2: two family-G
  * `openalex-author` groups for one anchor value select no group, so T-9 fails for a written
  * researcher whose rows carry the ID; when no written row carries it, T-9 has no input (A17b,
  * record 467). Inputs (ai) to (al) are in `ResolutionInvariantScopeSpec`. Every expected listing
  * is derived by hand from the policy text. Shared test source for core and core212.
  */
class ResolutionA17Spec extends AnyFunSuite {
  import ResolutionWorld._

  private def listing(s: Spec): Vector[String] = ResolutionRules.evaluate(s.pass).listing

  private def written(m: ResolutionModel): ResolutionWritten =
    ResolutionInvariants.writtenFromModel(m, Some(ResolutionProducers.expectedCompletion(m)))

  // ---- Q-3, resolution run (R10) -------------------------------------------------------------------------

  private def withJobs(o: ResolutionRunOutcome, jobs: WireValue => Vector[WireValue]): Array[Byte] =
    Fixtures.parse(ResolutionRunOutcome.write(o)) match {
      case WObject(fields) =>
        Utf8.encode(WireJson.render(WObject(fields.map {
          case ("jobs", v) => "jobs" -> WArray(jobs(v))
          case other       => other
        })))
      case other => fail("not an object: " + other)
    }

  test(
    "Q-3, resolution run (R10): a SUCCEEDED, COMMITTED, published outcome with a repeated job " +
      "name cannot be read"
  ) {
    val o = ResolutionRunSamples.succeeded
    assert(ResolutionOutcomeRule.check(o, Rid, ResolutionRunSamples.Snapshot).isEmpty)
    val repeated = withJobs(o, v => items(v) ++ items(v))
    // R10 refuses it on decode, so no outcome-rule state is ever reached: "cannot be read", never
    // "not succeeded".
    ResolutionRunOutcome.readBytes(repeated) match {
      case Right(_)     => fail("an outcome with a repeated job name decoded")
      case Left(errors) =>
        assert(errors.exists(e => e.path == "jobs" && e.message.startsWith("R10:")), errors)
    }
    // The producer refuses it on encode too.
    val built = ResolutionRunSamples.succeededArgs
      .copy(jobs = Vector(ResolutionRunSamples.job(), ResolutionRunSamples.job()))
      .create
    assert(built.left.toOption.exists(_.exists(_.message.startsWith("R10:"))), built)
  }

  test("Q-3, resolution run (R10) control: two jobs elements with distinct job names decode") {
    val o = ResolutionRunSamples.succeeded
    val bytes = withJobs(
      o,
      v =>
        items(v) ++ items(v).map {
          case WObject(fs) =>
            WObject(fs.map {
              case ("job", _) => "job" -> WString("OtherResolutionJob")
              case f          => f
            })
          case x => x
        }
    )
    assert(
      ResolutionRunOutcome.readBytes(bytes).map(_.jobs.map(_.job)) == Right(
        Vector("ResearcherResolutionJob", "OtherResolutionJob")
      )
    )
  }

  // ---- (an) and (an′) record 380 choice 4 -------------------------------------------------------

  private val d1o1: MatchDecisionV2 = baseDecisions.head
  private val twin: PublishedCandidate = {
    val c = candidate(d1o1)
    c.copy(candidateId = candId("twin", c.leftId + c.rightId))
  }
  private val twoOnOnePair: Vector[PublishedCandidate] = baseDecisions.map(candidate) :+ twin

  test("(an): two candidates of one kind and pair, one record citing one ID: X-3 and X-4 hold") {
    assert(twin.candidateId != candidate(d1o1).candidateId)
    assert(d1o1.candidateId.contains(candidate(d1o1).candidateId))
    val s = Spec(candidates = Some(twoOnOnePair))
    val r = ResolutionRules.evaluate(s.pass)
    assert(r.state == BindingState.S4)
    // The record cites no candidate (neither is unique), and neither candidate is cited.
    assert(r.listing == Vector("X-3", "X-4"))
    assert(r.findings.map(f => f.rule -> f.count) == Vector("X-3" -> 1L, "X-4" -> 2L))
    assert(listing(s.copy(accepted = Set.empty)) == Vector("X-3", "X-4", "X-9"))
    // Whichever of the two IDs the record carries, the listing is the same.
    val citesTwin = baseDecisions.updated(
      0,
      decision(d1o1.leftId, d1o1.rightId, MatchOutcome.Accepted, cand = Some(twin.candidateId))
    )
    assert(listing(Spec(decisions = citesTwin, candidates = Some(twoOnOnePair))) == r.listing)
  }

  test("(an′): two candidates of one kind and pair and no record on that pair: X-4 only") {
    val s = Spec(decisions = baseDecisions.drop(1), candidates = Some(twoOnOnePair))
    val r = ResolutionRules.evaluate(s.pass)
    assert(r.state == BindingState.S4)
    assert(r.listing == Vector("X-4"))
    assert(r.findings.map(f => f.rule -> f.count) == Vector("X-4" -> 2L))
    assert(listing(s.copy(accepted = Set.empty)) == Vector("X-4", "X-9"))
  }

  test("(an): two byte-identical candidates of one kind and pair, one record: X-3 1, X-4 2") {
    val c = candidate(d1o1)
    // Both candidates are the same published line, so they share one candidate ID, and the record
    // cites that ID; two or more candidates are still not unique, so neither is cited.
    assert(d1o1.candidateId.contains(c.candidateId))
    val r = ResolutionRules.evaluate(
      Spec(candidates = Some(baseDecisions.map(candidate) :+ c)).pass
    )
    assert(r.state == BindingState.S4)
    assert(r.listing == Vector("X-3", "X-4"))
    assert(r.findings.map(f => f.rule -> f.count) == Vector("X-3" -> 1L, "X-4" -> 2L))
  }

  test("(an) control: the unique candidate of a pair is cited by its record, as before") {
    assert(listing(Spec(candidates = Some(baseDecisions.map(candidate)))).isEmpty)
    // A WORK candidate with the same endpoints is of another kind, so the MENTION one stays unique.
    val workTwin = twin.copy(subjectKind = SourceSubjectKind.Work)
    val r = ResolutionRules.evaluate(
      Spec(candidates = Some(baseDecisions.map(candidate) :+ workTwin)).pass
    )
    assert(r.findings.map(f => f.rule -> f.count) == Vector("X-4" -> 1L))
  }

  // ---- (ao) record 380 choice 2 -----------------------------------------------------------------

  private def group(tag: String): GroupRead =
    GroupRead(
      ok(ExactGroupId.parse("eig1:" + hex32("group " + tag))),
      IdentifierNamespace.OpenAlexAuthor,
      A1
    )

  // As X8: A1 carried by two subjects (d1 and o1), so J04 holds its one family-G group.
  private val bothCarry: Vector[ObservationRead] =
    baseObservations :+ obs(d1, IdentifierNamespace.OpenAlexAuthor, A1)

  private def x8(groups: Vector[GroupRead], accepted: Set[String] = Set(Policy)): Spec =
    Spec(observations = bothCarry, groups = groups, accepted = accepted)

  test("(ao) control, X8: one group for the anchor value is the researcher's anchorGroupId") {
    val s = x8(Vector(group("g")))
    assert(listing(s).isEmpty)
    val m = s.model
    assert(m.researchers.map(_.anchorGroupId) == Vector(Some(group("g").groupId)))
    val w = written(m)
    assert(w.membership.filter(_.researcherId.isDefined).forall(_.anchorGroupId.isDefined))
    assert(ResolutionInvariants.evaluate(m, w).listing.isEmpty)
  }

  test("(ao): two groups for one anchor value select no group: S4, no rule before computation") {
    val s = x8(Vector(group("g"), group("h")))
    val pre = ResolutionRules.evaluate(s.pass)
    // Both group lines decode, so X-7 does not hold; no rule decided before computation holds.
    assert(pre.state == BindingState.S4 && pre.listing.isEmpty)
    assert(ResolutionRules.evaluate(x8(s.groups, Set.empty).pass).listing == Vector("X-9"))
    val m = s.model
    assert(m.researchers.size == 1 && m.researchers.head.groupProblem.isDefined)
    // The producers refuse the researcher's member rows (no group is selected), so no written row
    // carries its ID: T-9 has no input for that component and does not fail (its read set is not
    // widened, A17b), while X-10 still holds through other invariants. No exact failing set is
    // pinned, because the policy states none for this output.
    val w = written(m)
    assert(w.membership.forall(_.researcherId.isEmpty))
    val post = ResolutionInvariants.evaluate(m, w)
    assert(post.listing == Vector("X-10"))
    assert(!post.failedInvariants.contains("T-9"), post.failedInvariants)
    assert(post.failedInvariants.contains("T-1"), post.failedInvariants)
  }

  test("(ao): T-9 fails whatever anchorGroupId is written: either group's ID or null") {
    val m = x8(Vector(group("g"), group("h"))).model
    val variants = Vector(
      "g" -> written(x8(Vector(group("g"))).model),
      "h" -> written(x8(Vector(group("h"))).model),
      "null" -> written(x8(Vector.empty).model)
    )
    variants.foreach { case (name, w) =>
      val rows = w.membership.filter(_.researcherId.isDefined)
      assert(rows.map(_.mentionId.value).toSet == Set(d1, o1), name)
      val post = ResolutionInvariants.evaluate(m, w)
      assert(post.listing == Vector("X-10"), name)
      assert(post.failedInvariants.contains("T-9"), name + ": " + post.failedInvariants)
    }
  }
}
