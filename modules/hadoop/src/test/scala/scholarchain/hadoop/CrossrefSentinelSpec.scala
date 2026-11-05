package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CrossrefTestSupport.*

// Two run-level guarantees of the CROSSREF rules (phase-4g/16 §6), on SYNTHETIC lines (DEFENSIVE):
//   - Sentinel: text inside a not-requested key (subject, reference, funder, license, abstract,
//     link) appears in no byte of the run directory, rejects included, because a Crossref reject's
//     excerpt is always "" (17 §7) and those keys are never decoded.
//   - Invariance: flipping `authenticated-orcid` between true, false and absent changes no record
//     byte; only the field tallies change.
class CrossrefSentinelSpec extends AnyFunSuite {

  private val sentinel = "SENTINEL-4G-C3-9d1f"

  test("DEFENSIVE: a not-requested sentinel appears in no output byte, rejects included") {
    val s = sentinel
    val lines = Vector(
      line(
        "10.5555/n1",
        s""""subject":["$s"],"reference":[{"key":"$s"}],"funder":[{"name":"$s"}],""" +
          s""""license":[{"URL":"$s"}],"abstract":"<jats:p>$s</jats:p>","link":[{"URL":"$s"}]"""
      ),
      // Rejected lines: the sentinel would sit inside a classic excerpt.
      s"""{"abstract":"$s","DOI":"10.5555/n2","title":[]}""",
      s"""{"abstract":"$s","title":["no DOI"]}""",
      s"""{"abstract":"$s","DOI":"10.5555/n3","title":["T"],"issued":{"date-parts":[["x"]]}}""",
      s"""{"\\u0061bstract":"$s","DOI":"10.5555/n4","title":["T"],"author":[{}]}"""
    )
    val r = succeeded(runBytes("sentinel", SourceTestSupport.jsonl(lines*)))
    assertResult(1L)(SourceTestSupport.counter(r, CrossrefCounters.Accepted))
    assertResult(4L)(SourceTestSupport.counter(r, CrossrefCounters.Rejected))
    val rejects = SourceTestSupport.rejects(r)
    assertResult(4)(rejects.size)
    assert(rejects.forall(_.excerpt.isEmpty))
    val all = allRunText(r)
    assert(all.nonEmpty)
    assert(!all.contains(s), "the sentinel leaked into the run directory")
    val t = SourceTestSupport.tallies(r)
    assertResult(Some(4L))(t.get(CrossrefFieldTally.RejectExcerptSuppressed))
    Vector(
      CrossrefFieldTally.SubjectNotProcessed,
      CrossrefFieldTally.ReferenceNotProcessed,
      CrossrefFieldTally.FunderNotProcessed,
      CrossrefFieldTally.LicenseNotProcessed,
      CrossrefFieldTally.LinkNotProcessed
    ).foreach(n => assertResult(Some(1L), n)(t.get(n)))
  }

  test("DEFENSIVE: authenticated-orcid true, false or absent changes no record byte") {
    val run = new RunIdAllocator().allocate()
    def lineWith(flag: Option[String]): String = {
      val auth = flag.map(v => s""","authenticated-orcid":$v""").getOrElse("")
      authored(
        "10.5555/inv",
        s"""{"given":"Ann","family":"Lee","ORCID":"https://orcid.org/0000-0002-1825-0097"$auth}"""
      )
    }
    val results = Vector(Some("true"), Some("false"), None).map { flag =>
      flag -> succeeded(
        runBytes(
          "invariance-" + flag.getOrElse("absent"),
          SourceTestSupport.jsonl(lineWith(flag)),
          run = run
        )
      )
    }
    val records = results.map { case (_, r) =>
      multisets(r) - SourceOutputs.FieldTallies.directory
    }
    assertResult(1)(records.distinct.size)
    assert(records.head("works").nonEmpty && records.head("assertions").size == 2)
    val tallies = results.map { case (flag, r) => flag -> SourceTestSupport.tallies(r) }.toMap
    assertResult(Some(1L))(tallies(Some("true")).get(CrossrefFieldTally.AuthenticatedOrcidTrue))
    assertResult(Some(1L))(tallies(Some("false")).get(CrossrefFieldTally.AuthenticatedOrcidFalse))
    assertResult(Some(1L))(tallies(None).get("FIELD_MISSING_AUTHENTICATED_ORCID"))
    val stripped = tallies.values.map(
      _.filterNot { case (k, _) => k.contains("AUTHENTICATED_ORCID") }
    )
    assertResult(1)(stripped.toVector.distinct.size)
  }
}
