package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ExportTable, GraphExportCanonical, WireValue}

import GraphExportTestSupport.*

// The closed count identities of 16 C-4, typed, in their listed order (17 L1): step 7 (C1 to C6,
// counters, completion and outcome only) and step 10 (L1 to L7, from the pre-scan). Each case
// breaks exactly the identity it names, on a copy of a SYNTHETIC seed-fixture run made consistent
// again as a writer who knows the protocol could (`rechain`), and asserts REFUSED
// UPSTREAM_COUNT_MISMATCH with that identity and nothing written. Duplicate layer 3 reports
// L4_PAIRS_LINES and layer 4 L5_PAIRS_REDERIVED. Absent counters read as 0 (14 B-3).
class GraphExportCountIdentitySpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("ident-up")

  private def identity(name: String, expected: CountIdentity)(edit: Path => Unit): Unit = {
    val copy = copyUpstream(upstream, name)
    edit(copy)
    val r = runExport(name, copy, upstream.runId)
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some("UPSTREAM_COUNT_MISMATCH"), r.detail)(r.refusal)
    assertResult(Some(expected), r.detail)(r.identity)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir))
  }

  private def outcomeCount(d: Path, job: String, name: CounterName): Long =
    upstreamCounter(d, job, name)

  // ---- step 7 -------------------------------------------------------------------------------

  test("C1_BUDGET_EMITTED: completion pairBudget is not emittedPairs") {
    identity("c1", CountIdentity.C1BudgetEmitted)(d =>
      editRunCompletion(d)(c => c.copy(pairBudget = c.pairBudget + 1L))
    )
  }

  test("C2_OUTCOME_BUDGET: the outcome's top-level pairBudget is null, or another count") {
    identity("c2-null", CountIdentity.C2OutcomeBudget)(d =>
      editOutcome(d)(setField("pairBudget", WireValue.WNull))
    )
    identity("c2-other", CountIdentity.C2OutcomeBudget)(d =>
      editOutcome(d)(setField("pairBudget", num(1000L)))
    )
  }

  test("C3_EMITTED_PAIR: J08 EMITTED_PAIR is not the completion's emittedPairs") {
    identity("c3", CountIdentity.C3EmittedPair)(d =>
      editOutcome(d)(
        setCounter(
          JobNames.Pairs,
          DblpCounters.EmittedPair,
          outcomeCount(d, JobNames.Pairs, DblpCounters.EmittedPair) + 1L
        )
      )
    )
  }

  test("C4_TEAMS_WORKS: tampered upstream counts, J01 PUBLISHED_WORKS + 1 (17 I1)") {
    identity("c4", CountIdentity.C4TeamsWorks)(d =>
      editOutcome(d)(
        setCounter(
          JobNames.Extract,
          DblpCounters.PublishedWorks,
          outcomeCount(d, JobNames.Extract, DblpCounters.PublishedWorks) + 1L
        )
      )
    )
  }

  test("C5_OUTCOME_TEAMS: the outcome's top-level teams is null; null is never read as 0") {
    identity("c5", CountIdentity.C5OutcomeTeams)(d =>
      editOutcome(d)(setField("teams", WireValue.WNull))
    )
  }

  test("C6_SOLO_ZERO: TEAMS_SOLO + TEAMS_ZERO_AUTHOR above TEAMS") {
    identity("c6", CountIdentity.C6SoloZero)(d =>
      editOutcome(d)(setCounter(JobNames.Team, DblpCounters.TeamsSolo, 100L))
    )
  }

  // ---- step 10 ------------------------------------------------------------------------------

  test("L1_WORKS: a works line dropped, chain restored") {
    identity("l1", CountIdentity.L1Works) { d =>
      editLines(d, JobNames.Extract, ExtractOutputs.Works)(_.drop(1))
      rechain(d)
    }
  }

  test("L2_TEAMS: a teams line dropped, chain restored") {
    identity("l2", CountIdentity.L2Teams) { d =>
      editLines(d, JobNames.Team, TeamOutputs.Teams)(_.drop(1))
      rechain(d)
    }
  }

  test("L3_AUTHORSHIPS: an authorships line dropped, chain restored") {
    identity("l3", CountIdentity.L3Authorships) { d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships)(_.drop(1))
      rechain(d)
    }
  }

  test(
    "duplicate layer 3: a pairs line repeated, chain restored, outcome untouched: L4_PAIRS_LINES"
  ) {
    identity("layer3", CountIdentity.L4PairsLines) { d =>
      editLines(d, JobNames.Pairs, PairOutputs.Pairs)(ls => ls :+ ls.head)
      rechain(d)
    }
  }

  test("duplicate layer 4: layer 3 with every count raised consistently: L5_PAIRS_REDERIVED") {
    identity("layer4", CountIdentity.L5PairsRederived) { d =>
      editLines(d, JobNames.Pairs, PairOutputs.Pairs)(ls => ls :+ ls.head)
      rechain(d)
      editRunCompletion(d)(c =>
        c.copy(pairBudget = c.pairBudget + 1L, emittedPairs = c.emittedPairs + 1L)
      )
      val emitted = outcomeCount(d, JobNames.Pairs, DblpCounters.EmittedPair)
      editOutcome(d)(setCounter(JobNames.Pairs, DblpCounters.EmittedPair, emitted + 1L))
      editOutcome(d)(setField("pairBudget", num(emitted + 1L)))
    }
  }

  test("L6_SOLO and L7_ZERO: counters that disagree with the teams rows") {
    identity("l6", CountIdentity.L6Solo)(d =>
      editOutcome(d)(setCounter(JobNames.Team, DblpCounters.TeamsSolo, 0L))
    )
    identity("l7", CountIdentity.L7Zero)(d =>
      editOutcome(d)(setCounter(JobNames.Team, DblpCounters.TeamsZeroAuthor, 1L))
    )
  }

  // ---- 14 B-3: absent counters read as 0 ----------------------------------------------------

  test("an honest run with an absent TEAMS_ZERO_AUTHOR counter succeeds, reading it as 0") {
    val counters = text(upstream.runDir.resolve(DblpPipeline.RunOutcomeFile))
    assert(!counters.contains("TEAMS_ZERO_AUTHOR"), "the seed run has no zero-author work")
    val r = runExportOf("absent-zero", upstream)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(0L)(published(r).manifest.content.zeroAuthorWorkCount)
  }

  test("controls: zero pairs, and zero works, succeed with empty tables and the empty digest") {
    val solo = documentRun(
      "zero-pairs",
      DblpTestSupport.doc(
        DblpTestSupport.inproceedings(
          "conf/z/1",
          "<author>A Solo</author><title>T</title><year>2001</year>"
        ) +
          "\n" + DblpTestSupport.inproceedings("conf/z/2", "<title>U</title>")
      )
    )
    val pairs = runExportOf("zero-pairs-export", solo)
    assertResult(RunOutcome.Succeeded, pairs.detail)(pairs.outcome)
    val pt = published(pairs).manifest.content.table(ExportTable.Pairs)
    assertResult((0L, Vector.empty, GraphExportCanonical.EmptyContentDigest))(
      (pt.rowCount, pt.partitions, pt.maskedDigest)
    )
    val none = documentRun("zero-works", DblpTestSupport.doc(""))
    val works = runExportOf("zero-works-export", none)
    assertResult(RunOutcome.Succeeded, works.detail)(works.outcome)
    val m = published(works).manifest
    assert(m.content.tables.forall(t => t.rowCount == 0L && t.partitions.isEmpty))
    assert(m.content.tables.forall(_.maskedDigest == GraphExportCanonical.EmptyContentDigest))
    assert(m.run.files.isEmpty)
    // 17 section 2 / 21: an honest J09 leaves no empty table directory.
    assert(!Files.exists(exportRoot(works).resolve("works")))
  }
}
