package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdentifierNamespace, RunIdAllocator, UnsignedUtf8, WorkRecord}

import IdentifierTestSupport.*

// J03 end to end on SYNTHETIC upstreams: its outputs and counters, the per-record reject, and the
// fail-closed integrity model (08 §4): every upstream defect FAILS the run with a typed reason and
// nothing published. The tampers are hash-consistent, so each upstream gate still accepts.
class IdentifierIndexJobSpec extends AnyFunSuite {

  private val o1 = orcid("000000021825009")

  private lazy val dblp = dblpRun(
    "index-dblp",
    dblpWork(
      "conf/i/1",
      Vector("Ann A" -> Some(o1), "Bob B" -> None),
      Vector("https://doi.org/10.5555/i1")
    ),
    dblpWork(
      "conf/i/2",
      Vector("Cy C" -> Some("0000-0002-1825-0098")),
      Vector("http://example.org/p")
    )
  )

  private lazy val openAlex = sourceRun(
    "index-openalex",
    openAlexWork(
      "W1",
      Some("10.5555/i1"),
      Vector(("Ann A", Some("A1"), Some(o1))),
      extra = ""","ids":{"mag":"1"}"""
    ),
    SourceTestSupport.authored(
      "W2",
      """{"author":{"id":"fixture-openalex:A9"},"raw_author_name":"N",""" +
        """"institutions":[{"id":"https://openalex.org/I5","display_name":"X"}]}"""
    )
  )

  private lazy val result = runIdentifier("index", Vector(upstream(dblp), upstream(openAlex)))

  test("J03 reads every gated line once and publishes each observation once") {
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    val works = PipelineTestSupport.lines(dblp, JobNames.Extract, "works").size.toLong
    val assertions = SourceTestSupport.lines(openAlex, "assertions").size.toLong
    assertResult(works + assertions)(index(result, IdentifierCounters.Input))
    assertResult(works)(index(result, IdentifierCounters.InputDblpWorks))
    assertResult(assertions)(index(result, IdentifierCounters.InputSourceAssertions))
    assertResult(observations(result).size.toLong)(
      index(result, IdentifierCounters.PublishedObservations)
    )
    assertResult(0L)(index(result, IdentifierCounters.IdenticalRepeat))
    assertResult(0L)(index(result, IdentifierCounters.Rejected))
  }

  test("ineligible values are counted by namespace, and DBLP-only tallies follow 10 N3") {
    assertResult(1L)(index(result, IdentifierCounters.notNormalized(IdentifierNamespace.Mag)))
    assertResult(1L)(index(result, IdentifierCounters.notNormalized(IdentifierNamespace.Orcid)))
    assertResult(1L)(
      index(result, IdentifierCounters.notNormalized(IdentifierNamespace.OpenAlexAuthor))
    )
    assertResult(1L)(
      index(result, IdentifierCounters.notIndexed(IdentifierNamespace.OpenAlexInstitution))
    )
    assertResult(1L)(index(result, IdentifierCounters.MissingKey))
    assertResult(2L)(index(result, IdentifierCounters.MentionsWithoutIdentifier))
    assertResult(1L)(index(result, IdentifierCounters.DblpLinksNotDoi))
  }

  test("each part file of observations is sorted by (namespace, value, observationId)") {
    val dir = outputDir(result, IdentifierJobNames.Index).resolve("observations")
    PipelineTestSupport
      .regularFiles(dir)
      .filter(_.getFileName.toString.startsWith("part-"))
      .foreach { part =>
        val keys = Files.readAllLines(part).toArray.toVector.map { l =>
          val o = scholarchain.domain.ExactIdentifierObservation.read(l.toString).toOption.get
          IdentifierKeys.key(
            'O',
            Vector(o.namespace.wire, o.normalizedValue, o.observationId.value)
          )
        }
        assertResult(UnsignedUtf8.sorted(keys))(keys)
      }
    val stats = lines(result, IdentifierJobNames.Index, IdentifierOutputs.Stats)
    assertResult(observations(result).map(o => (o.namespace, o.normalizedValue)).distinct.size)(
      stats.size
    )
  }

  test("a record above maxObservationsPerRecord is rejected and counted, and the run succeeds") {
    val r = runIdentifier(
      "index-reject",
      Vector(upstream(dblp), upstream(openAlex)),
      testBounds.copy(maxObservationsPerRecord = 1)
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val all = rejects(r)
    assertResult(Vector("conf/i/1"))(all.map(_.recordId))
    assertResult(1L)(index(r, IdentifierCounters.Rejected))
    assertResult(1L)(index(r, IdentifierCounters.RejectTooManyObservations))
    assert(!observations(r).exists(_.source.recordId == "conf/i/1"))
    assert(openIdentifier(r).map(_.completion.rejectedRecords) == Right(1L))
  }

  // ---- fail-closed integrity, through real jobs ---------------------------------------------

  private def assertFailedClosed(r: IdentifierRunResult, reason: IntegrityReason): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason.wire), r.detail)(r.failureReason)
    assert(r.detail.startsWith("INTEGRITY " + reason.wire), r.detail)
    assertResult(IdentifierPipeline.NotStagedState)(r.identifierRunCompletion)
    assert(!r.identifierPublished)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openIdentifier(r).isLeft)
    assert(outcomeText(r).contains("\"failureReason\":\"" + reason.wire + "\""))
  }

  private def tamperedSource(name: String)(edit: Vector[String] => Vector[String]): UpstreamRun = {
    val copy = copyRun(openAlex.runDir, name)
    tamperAssertions(copy)(edit)
    val run = upstream(openAlex).copy(runDir = copy)
    assert(
      PublicationGate
        .openUpstream(
          PipelineTestSupport.localFileSystem,
          UpstreamRole.SourceNormalize,
          PipelineTestSupport.hadoopPath(copy),
          run.runId,
          run.snapshot
        )
        .isRight,
      "the tamper is hash-consistent, so the upstream gate still accepts"
    )
    run
  }

  private def doiLine(ls: Vector[String]): String =
    ls.find(_.contains("\"namespace\":\"doi\"")).get

  test("a hash-consistent normalizedValue drift is FAILED UPSTREAM_DECODE_FAILED") {
    val run = tamperedSource("drift")(ls =>
      ls.map(l =>
        if (l == doiLine(ls))
          l.replace("\"normalizedValue\":\"10.5555/i1\"", "\"normalizedValue\":\"10.5555/x\"")
        else l
      )
    )
    assertFailedClosed(
      runIdentifier("drift-run", Vector(upstream(dblp), run)),
      IntegrityReason.UpstreamDecodeFailed
    )
  }

  test("an assertion under another policy is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val run = tamperedSource("policy")(ls =>
      ls.map(l =>
        if (l == doiLine(ls)) l.replace("\"openalex-slice-v2\"", "\"openalex-slice-v9\"") else l
      )
    )
    assertFailedClosed(
      runIdentifier("policy-run", Vector(upstream(dblp), run)),
      IntegrityReason.UnsupportedUpstreamPolicy
    )
  }

  test("an assertion naming another run is FAILED UPSTREAM_SOURCE_MISMATCH") {
    val other = new RunIdAllocator().allocate().value
    val run = tamperedSource("mismatch")(ls =>
      ls.map(l =>
        if (l == doiLine(ls))
          l.replace("\"runId\":\"" + openAlex.runId.value + "\"", "\"runId\":\"" + other + "\"")
        else l
      )
    )
    assertFailedClosed(
      runIdentifier("mismatch-run", Vector(upstream(dblp), run)),
      IntegrityReason.UpstreamSourceMismatch
    )
  }

  test("one location carried by two different records is FAILED OBSERVATION_ID_COLLISION") {
    val run = tamperedSource("collision")(ls =>
      ls :+ doiLine(ls)
        .replace("\"rawValue\":\"https://doi.org/10.5555/i1\"", "\"rawValue\":\"10.5555/I1\"")
    )
    assertFailedClosed(
      runIdentifier("collision-run", Vector(upstream(dblp), run)),
      IntegrityReason.ObservationIdCollision
    )
  }

  test(
    "one location with two different normalized values is FAILED OBSERVATION_ID_COLLISION in J03"
  ) {
    // The two records share an eio1 and differ in value, so they never meet under one `O` key;
    // the `C` family, keyed by the observation ID alone, must catch them before J03 is published.
    val run = tamperedSource("collision-values")(ls =>
      ls :+ doiLine(ls)
        .replace("\"rawValue\":\"https://doi.org/10.5555/i1\"", "\"rawValue\":\"10.5555/other\"")
        .replace("\"normalizedValue\":\"10.5555/i1\"", "\"normalizedValue\":\"10.5555/other\"")
    )
    val r = runIdentifier("collision-values-run", Vector(upstream(dblp), run))
    assertFailedClosed(r, IntegrityReason.ObservationIdCollision)
    assert(
      !Files.exists(outputDir(r, IdentifierJobNames.Index).resolve("job-completion.json")),
      "J03 is not published"
    )
    assert(!Files.exists(outputDir(r, IdentifierJobNames.Join)), "J04 did not run")
    assertResult(Vector(IdentifierJobNames.Index))(r.jobs.map(_.job))
  }

  test("the collision family changes no output or user counter on non-colliding input") {
    val again = runIdentifier("no-collision", Vector(upstream(dblp), upstream(openAlex)))
    assertResult(RunOutcome.Succeeded, again.detail)(again.outcome)
    assertResult(multisets(result))(
      multisets(again).map { case (k, v) =>
        k -> v.map(_.replace(again.runId.value, result.runId.value)).sorted
      }
    )
    val user = (r: IdentifierRunResult) =>
      r.jobs.map(j =>
        j.job -> j.counters.filter { case (g, _) =>
          g == DblpCounters.IngestGroup || g == IdentifierCounters.IdentifierGroup
        }
      )
    assertResult(user(result))(user(again))
  }

  test("a DBLP work whose doi is not its only DOI key is FAILED DBLP_DOI_INCONSISTENT") {
    val copy = copyRun(dblp.runDir, "doi")
    tamperWorks(copy)(w => if (w.sourceRecordId == "conf/i/2") withDoi(w, "10.5555/i2") else w)
    assertFailedClosed(
      runIdentifier("doi-run", Vector(upstream(dblp).copy(runDir = copy), upstream(openAlex))),
      IntegrityReason.DblpDoiInconsistent
    )
  }

  private def withDoi(w: WorkRecord, doi: String): WorkRecord =
    WorkRecord
      .create(
        w.workId,
        w.source,
        w.sourceRecordId,
        w.title,
        w.normalizedTitle,
        w.year,
        w.venueId,
        Some(doi),
        w.arxivId,
        w.recordType,
        w.sourceUrls,
        w.authors,
        w.abstractTextRef,
        w.provenance
      )
      .fold(e => throw new AssertionError(e.mkString), identity)
}
