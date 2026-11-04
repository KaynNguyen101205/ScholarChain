package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// The J01 counter budget under dblp-slice-v2 (22 §3, 21 Q12): a closed catalog of 59 names from
// code constants, within the budget of 64 user counters per job, and a measured run whose J01 user
// counters all come from that catalog. The input is SYNTHETIC.
class DblpCounterBudgetSpec extends AnyFunSuite {

  private val catalog = DblpCounters.ExtractCatalog

  test("the J01 catalog is 59 distinct names of at most 64 characters, within 64") {
    assertResult(59)(catalog.size)
    assert(catalog.size <= 64)
    assertResult(catalog.size)(catalog.distinct.size)
    assert(catalog.forall(_.name.length <= 64))
  }

  test("the 59 are 7 ingest, 17 REJECT_, 10 RECORD_TYPE_, 9 others, 5 DOI, 3 LINK and 8 new") {
    val ingest = catalog.filter(_.group == DblpCounters.IngestGroup)
    val dblp = catalog.filter(_.group == DblpCounters.DblpGroup)
    assertResult(7)(ingest.size)
    assertResult(17)(dblp.count(_.name.startsWith("REJECT_")))
    assertResult(10)(dblp.count(_.name.startsWith("RECORD_TYPE_")))
    assertResult(5)(dblp.count(c => DblpCounters.DoiOutcomes.contains(c)))
    assertResult(3)(dblp.count(_.name.startsWith("LINK_VALUES_")))
    assertResult(8)(DblpCounters.TypeRuleCounters.size)
    assert(DblpCounters.TypeRuleCounters.forall(catalog.contains))
    assert(DblpCounters.TypeRuleCounters.forall(DblpCounters.Fixed.contains))
    assertResult(
      Vector(
        "EDITOR_NAMES",
        "EDITOR_ONLY_WORKS",
        "SCHOOL_ELEMENTS",
        "PUBLISHER_ELEMENTS",
        "SERIES_ELEMENTS",
        "CROSSREF_ELEMENTS",
        "REL_ELEMENTS",
        "VENUE_ELEMENT_NOT_SOURCE"
      )
    )(DblpCounters.TypeRuleCounters.map(_.name))
    assertResult(9)(catalog.size - 7 - 17 - 10 - 5 - 3 - 8)
  }

  test("a broad run reports at most 64 J01 user counters, all from the catalog") {
    val records = Vector(
      record(
        "article",
        "b/1",
        """<author orcid="0000-0002-1825-0097">A</author><title>T1</title><journal>J</journal>""" +
          "<booktitle>B</booktitle><ee>https://doi.org/10.5555/b1</ee><ee>https://x.org/1</ee>"
      ),
      record("article", "b/1", "<title>T1</title>"),
      record(
        "proceedings",
        "b/2",
        """<editor>E</editor><title>T2</title><booktitle>B</booktitle><publisher>P</publisher>""" +
          """<series href="s">S</series><year>2001</year>"""
      ),
      record("phdthesis", "b/3", "<author>C</author><title>T3</title><school>S</school>"),
      record("incollection", "b/4", "<author>D</author><title>T4</title><crossref>b/2</crossref>"),
      record("book", "b/5", "<title>T5</title><rel>r</rel><booktitle>X</booktitle>"),
      record("mastersthesis", "b/6", "<title>T6</title>text<ee>https://x.org/6</ee>"),
      inproceedings("b/7", "<title>T7</title><booktitle>B</booktitle><booktitle>B2</booktitle>"),
      record("www", "b/8", "<title>T8</title>"),
      "<mystery/>"
    )
    val result = PipelineTestSupport.runDocument("dblp-budget", doc(records.mkString("\n")))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    val report = PipelineTestSupport.report(result, JobNames.Extract)
    val user = report.counters
      .filter { case (g, _) => g == DblpCounters.IngestGroup || g == DblpCounters.DblpGroup }
      .toVector
      .flatMap { case (g, names) => names.keys.map(n => (g, n)) }
    assert(user.size <= 64, user)
    val known = catalog.map(c => (c.group, c.name)).toSet
    assertResult(Vector.empty)(user.filterNot(known))
    val touched = DblpCounters.TypeRuleCounters.map(c => (c.group, c.name)).filter(user.contains)
    assertResult(DblpCounters.TypeRuleCounters.map(c => (c.group, c.name)))(touched)
    val total = report.counters.values.map(_.size).sum
    info(s"J01: ${user.size} user counters, $total counters in all")
    assert(total <= 120, total)
  }
}
