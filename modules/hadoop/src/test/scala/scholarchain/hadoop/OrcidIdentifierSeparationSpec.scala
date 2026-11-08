package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

// Phase 4K (work order 4K-J34-HE-1). SYNTHETIC. The separation rule of policy
// orcid-doi-listing-join-v1 O-S4 and the ER binding rule "only J03 INPUT and ACCEPTED change, each
// +1 per ORCID claim": the same DBLP and OpenAlex upstreams, with and without the ORCID upstream,
// under one RunId in two roots. Every C5 byte, every other C5 counter and J04 INPUT stay identical;
// a run without ORCID writes no ORCID output at all.
class OrcidIdentifierSeparationSpec extends AnyFunSuite {
  import OrcidIdentifierTestSupport.*

  private val run = new RunIdAllocator().allocate()
  private lazy val without = succeeded(identifier("sc4k-sep-without", withoutOrcid(), run = run))
  private lazy val withIt = succeeded(identifier("sc4k-sep-with", withOrcid(), run = run))

  private def counters(r: IdentifierRunResult, job: String): Map[(String, String), Long] =
    IdentifierTestSupport
      .report(r, job)
      .counters
      .toVector
      .flatMap { case (group, values) => values.toVector.map { case (n, v) => (group, n) -> v } }
      .filter { case ((group, _), _) =>
        group == IdentifierCounters.IdentifierGroup || group == DblpCounters.Input.group
      }
      .toMap

  private val orcidNames: Set[String] =
    (IdentifierCounters.IndexCatalog ++ IdentifierCounters.JoinCatalog)
      .map(_.name)
      .filter(n => n.contains("ORCID"))
      .toSet

  test("O-S4: every C5 part file is byte-identical with and without the ORCID upstream") {
    val a = c5PartFiles(without)
    val b = c5PartFiles(withIt)
    assert(a.nonEmpty)
    assertResult(a.map(_._1))(b.map(_._1))
    val same = a == b
    assert(same, "C5 observations, rejects, groups, conflicts and stats are unchanged")
  }

  test("only J03 INPUT and ACCEPTED change, each by the claims read; J04 INPUT is unchanged") {
    val claims = IdentifierTestSupport.index(withIt, IdentifierCounters.InputOrcidClaims)
    assertResult(10L)(claims)
    val j03a = counters(without, IdentifierJobNames.Index)
    val j03b = counters(withIt, IdentifierJobNames.Index).filter { case ((_, n), _) =>
      !orcidNames(n)
    }
    val moved = Set(IdentifierCounters.Input.name, IdentifierCounters.Accepted.name)
    assertResult(j03a.filter { case ((_, n), _) => !moved(n) })(j03b.filter { case ((_, n), _) =>
      !moved(n)
    })
    for (name <- moved)
      assertResult(j03a.collect { case ((_, `name`), v) => v }.sum + claims, name)(
        j03b.collect { case ((_, `name`), v) => v }.sum
      )
    val j04a = counters(without, IdentifierJobNames.Join)
    val j04b = counters(withIt, IdentifierJobNames.Join).filter { case ((_, n), _) =>
      !orcidNames(n)
    }
    assertResult(j04a)(j04b)
  }

  test("a run without ORCID writes no ORCID output and touches no ORCID counter") {
    assert(!outputExists(without, IdentifierJobNames.Index, IdentifierOutputs.OrcidDoiIndex))
    assert(!outputExists(without, IdentifierJobNames.Join, IdentifierOutputs.OrcidDoiListings))
    val touched = (counters(without, IdentifierJobNames.Index) ++
      counters(without, IdentifierJobNames.Join)).exists { case ((_, n), v) =>
      orcidNames(n) && v != 0L
    }
    assert(!touched, "no ORCID counter is non-zero")
    assert(outputExists(withIt, IdentifierJobNames.Index, IdentifierOutputs.OrcidDoiIndex))
    assert(outputExists(withIt, IdentifierJobNames.Join, IdentifierOutputs.OrcidDoiListings))
  }

  test("I-2: no holder iD reaches any C5 line, and no group or conflict names an ORCID source") {
    val holders = Vector(OrcidTestSupport.holder, OrcidTestSupport.otherHolder)
    val clean = c5PartFiles(withIt).forall { case (_, bytes) =>
      val text = new String(bytes.toArray, "UTF-8")
      holders.forall(h => !text.contains(h)) && !text.contains("\"ORCID\"")
    }
    assert(clean, "the C5 outputs carry no holder iD and no ORCID SourceRef")
  }
}
