package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{SourceType, Venue}

import CrossrefTestSupport.*
import PipelineTestSupport.{freshRoot, writeInput}

// Source dispatch of J02 (phase-4g/16 §6, 17 §4): the job key, the per-source assemblers, outputs,
// catalogs and policy label, the refusal of every other source, the gate matrix (T-R6), the
// mislabelled tracked inputs (T-R7) and the snapshot-label refusal (T-R8), plus the CROSSREF
// reducer rules (16 §4). Lines built here are SYNTHETIC (DEFENSIVE). T-R7 reads the two tracked
// samples, hash-checked where they are Crossref (OBSERVED).
class CrossrefDispatchSpec extends AnyFunSuite {

  private def manifest(r: SourceRunResult): String =
    new String(
      Files.readAllBytes(r.runDir.resolve(SourcePipeline.RunManifestFile)),
      StandardCharsets.UTF_8
    )

  private def noCommit(r: SourceRunResult): Unit = {
    assert(!r.sourcePublished, r.detail)
    assert(!Files.exists(r.runDir.resolve(SourcePublicationLayout.CompletionFile)))
    assert(!Files.exists(r.runDir.resolve(SourcePublicationLayout.StagedFile)))
  }

  private lazy val crossrefRun: SourceRunResult = succeeded(
    runBytes(
      "dispatch-crossref",
      SourceTestSupport.jsonl(line("10.5555/d1", """"container-title":["V"]"""), line("10.5555/d2"))
    )
  )

  private lazy val openAlexRun: SourceRunResult = {
    val r = SourceTestSupport.runBytes(
      "dispatch-openalex",
      SourceTestSupport.jsonl(SourceTestSupport.work("W1"))
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  test("the job key scholarchain.source.type carries the source to every task") {
    assertResult("scholarchain.source.type")(SourceJobKeys.SourceTypeKey)
    var seen: Option[String] = None
    val seams = SourceSeams.production.copy(customize =
      (_: String, job: Job) => seen = Option(job.getConfiguration.get(SourceJobKeys.SourceTypeKey))
    )
    succeeded(runBytes("dispatch-key", SourceTestSupport.jsonl(line()), seams = seams))
    assertResult(Some("CROSSREF"))(seen)
  }

  test("DEFENSIVE: a missing or unknown source job key fails the run; nothing is published") {
    Vector[Job => Unit](
      job => job.getConfiguration.unset(SourceJobKeys.SourceTypeKey),
      job => job.getConfiguration.set(SourceJobKeys.SourceTypeKey, "OPENCITATIONS"),
      job => job.getConfiguration.set(SourceJobKeys.SourceTypeKey, "NOPE")
    ).zipWithIndex.foreach { case (change, i) =>
      val r = runBytes(
        s"dispatch-badkey-$i",
        SourceTestSupport.jsonl(line()),
        seams = SourceSeams.production.copy(customize = (_: String, job: Job) => change(job))
      )
      assertResult(RunOutcome.Failed, r.detail)(r.outcome)
      noCommit(r)
      assert(openAs(r, SourceType.Crossref).isLeft)
    }
  }

  test("each source picks its assembler, outputs, catalogs and policy label") {
    val c = crossrefRun
    assert(manifest(c).contains("\"policyVersion\":\"crossref-slice-v1\""), manifest(c))
    assert(manifest(c).contains("\"source\":\"CROSSREF\""))
    assert(Files.isDirectory(SourceTestSupport.outputDir(c).resolve("venues")))
    assertResult(1)(SourceTestSupport.lines(c, "venues").size)
    assert(userCounters(c).keys.forall(k => k._1 != SourceCounters.OpenAlexGroup))
    assertResult(Some(2L))(userCounters(c).get((CrossrefCounters.Group, "PUBLISHED_WORKS")))
    SourceTestSupport.lines(c, "works").foreach(l => assert(l.contains("\"crossref-slice-v1\""), l))
    val o = openAlexRun
    // 4C-HE-1: OPENALEX runs default to openalex-slice-v2; these works carry no
    // primary_location, so no venue line is written and no venues directory exists.
    assert(manifest(o).contains("\"policyVersion\":\"openalex-slice-v2\""))
    assert(!Files.exists(SourceTestSupport.outputDir(o).resolve("venues")))
    assert(userCounters(o).keys.forall(k => k._1 != CrossrefCounters.Group))
    assertResult(SourceOutputs.All)(
      SourceOutputs.of(SourceType.OpenAlex, OpenAlexWorkAssembly.PolicyVersionV1)
    )
    assertResult(SourceOutputs.All :+ SourceOutputs.Venues)(
      SourceOutputs.of(SourceType.OpenAlex, OpenAlexWorkAssembly.PolicyVersion)
    )
    assertResult(SourceOutputs.All :+ SourceOutputs.Venues)(
      SourceOutputs.of(SourceType.Crossref, CrossrefWorkAssembly.PolicyVersion)
    )
    // Re-targeted in 4K-J02-HE-1: ORCID is now read by J02 (phase-4k/17 Order A).
    assertResult(Vector(SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid))(
      SourceDispatch.Supported
    )
  }

  // Re-targeted in 4K-J02-HE-1: ORCID is now read by J02, so it leaves the refused set.
  test("every source other than OPENALEX, CROSSREF and ORCID is refused before any write") {
    val root = freshRoot("dispatch-unsupported")
    val input = writeInput(root, "in.jsonl", SourceTestSupport.jsonl(line()))
    val others = SourceType.values.filterNot(
      Set(SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)
    )
    assert(others.nonEmpty)
    others.foreach { source =>
      val r = SourcePipeline.run(params(root, input, label = "fixture-synthetic", source = source))
      assertResult(RunOutcome.Refused, source.wire)(r.outcome)
      assertResult(Some(SourceRefusal.UnsupportedSource), source.wire)(r.refusal.map(_.code))
      assert(!Files.exists(r.runDir), "nothing is written for " + source.wire)
    }
  }

  // ---- T-R6: the gate matrix ----------------------------------------------------------------------

  test("T-R6: openSource accepts CROSSREF as CROSSREF and refuses every other pairing") {
    val c = crossrefRun
    val o = openAlexRun
    assert(openAs(c, SourceType.Crossref).isRight)
    assertResult(Some(PublicationRefusal.WrongSource))(
      openAs(c, SourceType.OpenAlex).left.toOption.map(_.reason)
    )
    assertResult(Some(PublicationRefusal.WrongSource), "after the read")(
      openAs(o, SourceType.Crossref, DblpTestSupport.snapshot).left.toOption.map(_.reason)
    )
    assert(openAs(o, SourceType.OpenAlex, DblpTestSupport.snapshot).isRight)
    // A CROSSREF request does read: an empty directory is MISSING_RUN_COMPLETION.
    val empty = freshRoot("dispatch-empty-run")
    val absent = PublicationGate.openSource(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(empty),
      c.runId,
      snapshot,
      SourceType.Crossref
    )
    assertResult(Some(PublicationRefusal.MissingRunCompletion))(absent.left.toOption.map(_.reason))
    // OPENCITATIONS is refused with no read: the same empty directory gives WRONG_SOURCE.
    val opencitations = PublicationGate.openSource(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(empty),
      c.runId,
      snapshot,
      SourceType.OpenCitations
    )
    assertResult(Some(PublicationRefusal.WrongSource))(opencitations.left.toOption.map(_.reason))
    assertResult(Some(PublicationRefusal.WrongSource))(
      openAs(c, SourceType.OpenCitations).left.toOption.map(_.reason)
    )
  }

  // ---- T-R7: mislabelled tracked inputs -----------------------------------------------------------

  test("T-R7 OBSERVED: CROSSREF over the OpenAlex sample is 5 MISSING_ID rejects") {
    val path = DblpTestSupport.repositoryRoot.resolve(openAlexSamplePath)
    val r = succeeded(
      SourcePipeline.run(
        params(freshRoot("dispatch-tr7-a"), path, SourceEvidenceClass.RealApiSample)
      )
    )
    assertResult(5L)(SourceTestSupport.counter(r, CrossrefCounters.Input))
    assertResult(0L)(SourceTestSupport.counter(r, CrossrefCounters.Accepted))
    assertResult(5L)(
      SourceTestSupport.counter(r, CrossrefCounters.reject(SourceRejectReason.MissingId))
    )
    assertResult(5L)(SourceTestSupport.counter(r, CrossrefCounters.MissingKey))
    val rejects = SourceTestSupport.rejects(r)
    assertResult(Vector.fill(5)(SourceRejectReason.MissingId))(rejects.map(_.reason))
    assert(rejects.forall(x => x.excerpt.isEmpty && x.source == SourceType.Crossref))
    assert(SourceTestSupport.lines(r, "works").isEmpty)
  }

  test("T-R7 OBSERVED: OPENALEX over the Crossref part-01 is 28 MISSING_ID rejects") {
    val r = SourcePipeline.run(
      params(
        freshRoot("dispatch-tr7-b"),
        sample,
        SourceEvidenceClass.RealApiSample,
        label = DblpTestSupport.snapshot,
        source = SourceType.OpenAlex
      )
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(28L)(SourceTestSupport.counter(r, SourceCounters.Input))
    assertResult(28L)(
      SourceTestSupport.counter(r, SourceCounters.reject(SourceRejectReason.MissingId))
    )
    assertResult(28)(SourceTestSupport.rejects(r).count(_.reason == SourceRejectReason.MissingId))
    assert(SourceTestSupport.lines(r, "works").isEmpty)
  }

  // ---- T-R8: the snapshot label, never the batch ID -----------------------------------------------

  test("T-R8: a batch ID or a malformed CROSSREF label is REFUSED with no run directory") {
    val root = freshRoot("dispatch-tr8")
    val input = writeInput(root, "in.jsonl", SourceTestSupport.jsonl(line()))
    Vector(
      batchId,
      "crossref-doi-cohort-2026-11",
      "crossref-doi-cohort-2026-1l-04",
      "fixture-synthetic"
    )
      .foreach { label =>
        val r = SourcePipeline.run(params(root, input, label = label))
        assertResult(RunOutcome.Refused, label)(r.outcome)
        assertResult(2)(r.outcome.exitCode)
        assert(r.detail.contains("crossref-doi-cohort-YYYY-MM-DD"), r.detail)
        assert(!Files.exists(r.runDir), "nothing is written for " + label)
      }
    val ok = succeeded(SourcePipeline.run(params(root, input, label = snapshot)))
    assert(ok.runDir.toString.contains("snapshot=" + snapshot))
    // The OPENALEX label rule is unchanged: the batch ID is a safe label there.
    val openAlex = SourcePipeline.run(
      params(root, input, label = batchId, source = SourceType.OpenAlex)
    )
    assertResult(RunOutcome.Succeeded, openAlex.detail)(openAlex.outcome)
  }

  // ---- reducer rules (16 §4) ------------------------------------------------------------------------

  test("DEFENSIVE: collisions, duplicates and venue variants in the CROSSREF reducer") {
    val r = succeeded(
      runBytes(
        "dispatch-reducer",
        SourceTestSupport.jsonl(
          line("10.5555/dup", """"container-title":["Venue  X"]"""),
          line("10.5555/dup", """"container-title":["Venue  X"]"""),
          line("10.5555/case", """"container-title":["venue x"]"""),
          line("10.5555/CASE", """"container-title":["venue x"]""")
        )
      )
    )
    val c = userCounters(r)
    assertResult(Some(1L))(c.get(("ScholarChainIngest", "DUPLICATE")))
    assertResult(Some(1L))(c.get(("ScholarChainIngest", "CONFLICT")))
    assertResult(Some(2L))(c.get((CrossrefCounters.Group, "CONFLICT_BUNDLES")))
    assertResult(Some(1L))(c.get((CrossrefCounters.Group, "PUBLISHED_WORKS")))
    assertResult(Some(2L))(c.get((CrossrefCounters.Group, "PUBLISHED_VENUES")))
    assertResult(Some(1L))(c.get((CrossrefCounters.Group, "VENUE_VARIANT")))
    assertResult(Vector("crossref:10.5555/dup"))(
      SourceTestSupport.lines(r, "works").map(l => CrossrefTestSupport.field(l, "workId").get).map {
        case scholarchain.domain.WireValue.WString(s) => s
        case other                                    => other.toString
      }
    )
    assertResult(2)(SourceTestSupport.lines(r, "conflicts").size)
    val venues = SourceTestSupport.lines(r, "venues").map(l => Venue.read(l).toOption.get)
    assertResult(1)(venues.map(_.venueId).distinct.size)
    assertResult(Set("Venue  X", "venue x"))(venues.map(_.name).toSet)
    val stats = SourceTestSupport.lines(r, "stats")
    assertResult(1)(stats.count(_.startsWith("{\"kind\":\"venue\"")))
    assert(stats.exists(_.contains("\"values\":4,\"distinct\":2")), stats)
    assertResult(2)(stats.count(_.startsWith("{\"kind\":\"work\"")))
  }
}
