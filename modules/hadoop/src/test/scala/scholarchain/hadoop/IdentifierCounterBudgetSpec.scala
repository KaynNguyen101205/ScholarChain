package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import IdentifierTestSupport.*

// The counter budget (08 §3 M5, 10 N5): at most 64 user counters per job, closed catalogs whose
// names come from code constants, and a measured total, framework counters included, under 120.
class IdentifierCounterBudgetSpec extends AnyFunSuite {

  private val o1 = orcid("000000021825009")

  private lazy val result = runIdentifier(
    "budget",
    Vector(
      upstream(
        dblpRun(
          "budget-dblp",
          dblpWork(
            "conf/c/1",
            Vector("A A" -> Some(o1), "B B" -> Some(o1)),
            Vector("https://doi.org/10.5555/c")
          ),
          dblpWork(
            "conf/c/2",
            Vector("C C" -> Some("0000-0002-1825-0098")),
            Vector("https://doi.org/10.5555/c", "http://x.org/y")
          ),
          dblpWork(
            "conf/c/3",
            Vector("D D" -> None),
            Vector("https://doi.org/10.5555/c2", "https://doi.org/10.5555/c3")
          )
        )
      ),
      upstream(
        sourceRun(
          "budget-openalex",
          openAlexWork(
            "W1",
            Some("10.5555/c"),
            Vector(("A A", Some("A1"), Some(o1))),
            extra = ""","ids":{"mag":"1","doi":"https://doi.org/10.5555/c"}"""
          ),
          SourceTestSupport.authored(
            "W2",
            """{"author":{"id":"fixture-openalex:A9"},"raw_author_name":"N",""" +
              """"institutions":[{"id":"https://openalex.org/I5","ror":"https://ror.org/1"}]}"""
          )
        )
      )
    ),
    testBounds.copy(maxGroupObservations = 2)
  )

  test("each catalog is within 64 names of at most 64 characters, with no repeat") {
    Vector(IdentifierCounters.IndexCatalog, IdentifierCounters.JoinCatalog).foreach { c =>
      assert(c.size <= 64, c.size)
      assert(c.forall(_.name.length <= 64))
      assertResult(c.size)(c.distinct.size)
    }
  }

  test("a broad run reports at most 64 user counters per job, all from its catalog") {
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    Vector(
      IdentifierJobNames.Index -> IdentifierCounters.IndexCatalog,
      IdentifierJobNames.Join -> IdentifierCounters.JoinCatalog
    ).foreach { case (job, catalog) =>
      val r = report(result, job)
      val user = r.counters
        .filter { case (g, _) =>
          g == DblpCounters.IngestGroup || g == IdentifierCounters.IdentifierGroup
        }
        .toVector
        .flatMap { case (g, names) => names.keys.map(n => (g, n)) }
      assert(user.size <= 64, user)
      val known = catalog.map(c => (c.group, c.name)).toSet
      assertResult(Vector.empty, job)(user.filterNot(known))
      val total = r.counters.values.map(_.size).sum
      info(s"$job: ${user.size} user counters, $total counters in all")
      assert(total <= 120, total)
    }
  }

  // Phase 4K (work order 4K-J34-HE-1). SYNTHETIC: an identifier run with an ORCID_CLAIMS upstream
  // stays within the same budgets, and every counter it reports is in its job's catalog.
  test("a run with an ORCID upstream reports at most 64 user counters per job, from its catalog") {
    val orcid = OrcidIdentifierTestSupport.succeeded(
      OrcidIdentifierTestSupport.identifier("budget-orcid", OrcidIdentifierTestSupport.withOrcid())
    )
    Vector(
      IdentifierJobNames.Index -> IdentifierCounters.IndexCatalog,
      IdentifierJobNames.Join -> IdentifierCounters.JoinCatalog
    ).foreach { case (job, catalog) =>
      val r = report(orcid, job)
      val user = r.counters
        .filter { case (g, _) =>
          g == DblpCounters.IngestGroup || g == IdentifierCounters.IdentifierGroup
        }
        .toVector
        .flatMap { case (g, names) => names.keys.map(n => (g, n)) }
      assert(user.size <= 64, user)
      val known = catalog.map(c => (c.group, c.name)).toSet
      assertResult(Vector.empty, job)(user.filterNot(known))
      val total = r.counters.values.map(_.size).sum
      info(
        s"$job with ORCID: ${user.size} user counters, $total counters in all; catalog ${catalog.size}"
      )
      assert(total <= 120, total)
    }
  }
}
