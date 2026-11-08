package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.BlockingFamily
import scholarchain.domain.NoBlockOutcome

import CandidateTestSupport.*

// The counter budget (12 §5.5, 14 A-4, A-15): every job has the nine README counters, closed
// catalogs whose names come from code constants, and a MEASURED total of user counters per job
// of at most 64. The J05-Li no-block names are derived from the BK §11 outcome table: 23 names.
// Work order 5A-HE-1 (H4, BK2 section 8): the catalogs are label-scoped, and both labels are
// measured: under `blocking-key-v1` J05-Li stays 46 and J05s 16, under `blocking-key-v2` J05-Li is
// 54 and J05s 22.
class CandidateCounterBudgetSpec extends AnyFunSuite {

  private lazy val result = succeeded(
    runCandidate("budget", main, Blocking(3, 1, 100), testBounds.copy(maxInlineBlockIds = 1))
  )

  private lazy val resultV2 = succeeded(
    runCandidate(
      "budget-v2",
      v2Main,
      Blocking(3, 1, 100),
      testBounds.copy(maxInlineBlockIds = 1),
      blockingPolicyVersion = scholarchain.blocking.BlockingPolicy.VersionV2
    )
  )

  private def user(r: JobReport): Vector[(String, String)] =
    r.counters
      .filter { case (g, _) =>
        g == DblpCounters.IngestGroup || g == CandidateCounters.CandidateGroup
      }
      .toVector
      .flatMap { case (g, names) => names.keys.map(n => (g, n)) }

  test("each catalog has at most 64 names of at most 64 characters, with no repeat") {
    CandidateCounters.Catalogs.foreach { c =>
      assert(c.size <= 64, c.size)
      assert(c.forall(_.name.length <= 64))
      assertResult(c.size)(c.distinct.size)
      assert(CandidateCounters.Ingest.forall(c.contains), "the nine README counters")
    }
  }

  test("the 23 no-block names follow the BK §11 outcome table") {
    assertResult(23)(CandidateCounters.NoBlockNames.size)
    assertResult(7)(
      BlockingFamily.values.count(f => CandidateCounters.allowed(NoBlockOutcome.NoKey, f))
    )
    assertResult(6)(
      BlockingFamily.values.count(f => CandidateCounters.allowed(NoBlockOutcome.TooManyKeys, f))
    )
    assertResult(46, "9 + 7 KEYS + 23 NOBLOCK + 4 BLOCKS + 3")(CandidateCounters.LevelCatalog.size)
  }

  test("a broad run reports, per job, exactly its catalog: at most 64 measured user counters") {
    CandidateJobNames.All.foreach { job =>
      val measured = user(report(result, job))
      val catalog = CandidateCounters.catalog(job).map(c => (c.group, c.name))
      assert(measured.size <= 64, job + " " + measured.size)
      assertResult(catalog.toSet, job)(measured.toSet)
      info(s"$job: ${measured.size} user counters (budget 64)")
    }
  }

  test("a broad blocking-key-v2 run reports, per job, exactly its v2 catalog, at most 64") {
    CandidateJobNames.All.foreach { job =>
      val measured = user(report(resultV2, job))
      val catalog = CandidateCounters.catalog(job, CandidateLabel.V2).map(c => (c.group, c.name))
      assert(measured.size <= 64, job + " " + measured.size)
      assertResult(catalog.toSet, job)(measured.toSet)
      info(s"$job: ${measured.size} user counters under blocking-key-v2 (budget 64)")
    }
    assertResult(54)(user(report(resultV2, CandidateJobNames.Level0)).size)
    assertResult(46)(user(report(result, CandidateJobNames.Level0)).size)
    assertResult(22)(user(report(resultV2, CandidateJobNames.Subjects)).size)
    assertResult(16)(user(report(result, CandidateJobNames.Subjects)).size)
  }
}
