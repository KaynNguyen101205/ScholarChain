package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  IdentifierNamespace,
  RunIdAllocator,
  SourceIdentifierNormalization,
  SourceType,
  WorkRecord
}

// Phase 4H H3: IR-S2 and IR-S1, the two identifier runs over the tracked inputs (`04` §2, `07` F1).
// OBSERVED input: the S2 real sample, the S1 raw subset with its DTD, and the Crossref cohort
// part-01. Every expectation is derived inside the test from the upstream outputs the runs read
// (DOI and ORCID intersections), never from a recorded count. A DOI group or an ORCID group is
// identifier agreement only: no identity, no match (JOBS.md, separation rules S1 and S6).
class CrossrefIdentifierRunSpec extends AnyFunSuite {
  import EnrichmentTestSupport.*

  private def works(r: PipelineResult): Vector[WorkRecord] =
    PipelineTestSupport
      .lines(r, JobNames.Extract, ExtractOutputs.Works.directory)
      .map(l => WorkRecord.read(l).fold(e => throw new AssertionError(e.mkString), identity))

  private def crossrefWorks(r: SourceRunResult): Vector[WorkRecord] =
    SourceTestSupport
      .lines(r, SourceOutputs.Works.directory)
      .map(l => WorkRecord.read(l).fold(e => throw new AssertionError(e.mkString), identity))

  private def norm(ns: IdentifierNamespace, raw: String): Option[String] =
    SourceIdentifierNormalization.normalize(ns, raw)

  /** What the inputs say J04 must group, computed from the upstream outputs. */
  private final case class Expected(dois: Set[String], orcids: Set[String])

  private def expected(dblp: PipelineResult, cr: SourceRunResult): Expected = {
    val dblpDois = works(dblp).flatMap(_.doi).toSet
    val crossrefDois = crossrefWorks(cr).flatMap(_.doi).toSet
    val dblpOrcids = works(dblp)
      .flatMap(_.authors.flatMap(_.sourceAuthorIds))
      .flatMap(norm(IdentifierNamespace.Orcid, _))
      .toSet
    val crossrefOrcids = IdentifierTestSupport
      .assertionLines(cr)
      .filter(_.namespace == IdentifierNamespace.Orcid)
      .flatMap(_.normalizedValue)
      .toSet
    Expected(dblpDois intersect crossrefDois, dblpOrcids intersect crossrefOrcids)
  }

  private def checkRun(
      r: IdentifierRunResult,
      dblp: PipelineResult,
      dblpClass: String,
      cr: SourceRunResult,
      label: String
  ): Unit = {
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(Some(IdentifierEvidenceClass.RealSampleDerived), "H-3")(r.evidenceClass)
    assert(r.identifierPublished)
    val published = gateOf(r, label).fold(x => fail(x.toString), identity)
    val ups = published.completion.upstreams
    assertResult(
      Vector(
        ("DBLP_EXTRACT", "DBLP", "dblp-slice-v2", dblpClass, dblp.runId.value),
        ("SOURCE_NORMALIZE", "CROSSREF", "crossref-slice-v1", "REAL_API_SAMPLE", cr.runId.value)
      )
    )(ups.map(u => (u.role.wire, u.source.wire, u.policyVersion, u.evidenceClass, u.runId)))
    val manifest = new String(
      Files.readAllBytes(r.runDir.resolve(IdentifierPipeline.RunManifestFile)),
      StandardCharsets.UTF_8
    )
    assert(manifest.contains("\"source\":\"CROSSREF\""), manifest)
    assert(manifest.contains("\"policyVersion\":\"exact-identifier-v1\""), "H-1")

    // J03 reads every works line and every assertion line once.
    val worksLines = works(dblp).size.toLong
    val assertionLines = IdentifierTestSupport.assertionLines(cr).size.toLong
    assertResult(worksLines + assertionLines)(
      IdentifierTestSupport.index(r, IdentifierCounters.Input)
    )
    assertResult(assertionLines)(
      IdentifierTestSupport.index(r, IdentifierCounters.InputSourceAssertions)
    )
    val observations = IdentifierTestSupport.observations(r)
    assert(
      observations.forall(o =>
        Set(SourceType.Dblp, SourceType.Crossref)(o.provenance.sources.head.sourceType)
      )
    )
    assert(
      observations
        .filter(_.provenance.sources.head.sourceType == SourceType.Crossref)
        .forall(_.originPolicyVersion == "crossref-slice-v1")
    )

    // J04 groups are exactly the shared DOIs and the shared ORCIDs, each one DBLP and one Crossref
    // subject; no conflict, because no DOI repeats within either upstream.
    val e = expected(dblp, cr)
    val groups = IdentifierTestSupport.groups(r)
    def valuesOf(ns: IdentifierNamespace) =
      groups.filter(_.namespace == ns).map(_.normalizedValue).toSet
    assertResult(e.dois)(valuesOf(IdentifierNamespace.Doi))
    assertResult(e.orcids)(valuesOf(IdentifierNamespace.Orcid))
    groups.foreach { g =>
      assertResult(Set(SourceType.Dblp, SourceType.Crossref), g.groupId.value)(
        g.members.map(_.source.sourceType).toSet
      )
      assertResult(2L)(g.subjectCount)
    }
    assertResult(groups.size.toLong)(
      IdentifierTestSupport.join(r, IdentifierCounters.GroupsCrossSource)
    )
    assert(works(dblp).flatMap(_.doi).distinct.size == works(dblp).flatMap(_.doi).size)
    assert(crossrefWorks(cr).flatMap(_.doi).distinct.size == crossrefWorks(cr).size)
    assert(IdentifierTestSupport.conflicts(r).isEmpty)
  }

  test("IR-S2 OBSERVED: S2 J01 with the Crossref J02 run is SUCCEEDED, with DOI agreement only") {
    val t = tracked
    checkRun(t.irS2, t.s2, "REAL_RESERIALIZED", t.crossref, EnrichmentInputs.S2Label)
    assert(expected(t.s2, t.crossref).dois.nonEmpty)
  }

  test("IR-S1 OBSERVED: the raw-subset J01 run with the Crossref J02 run is SUCCEEDED (H-2)") {
    val t = tracked
    checkRun(t.irS1, t.s1, "REAL_RAW_EXTRACT", t.crossref, EnrichmentInputs.S1Label)
    assert(expected(t.s1, t.crossref).orcids.nonEmpty, "IR-S1 carries ORCID agreement")
  }

  test("the two DBLP samples share no workId, and both runs name the same Crossref run") {
    val t = tracked
    assert((works(t.s2).map(_.workId).toSet intersect works(t.s1).map(_.workId).toSet).isEmpty)
    val s2 = gateOf(t.irS2, EnrichmentInputs.S2Label).toOption.get.completion.upstreams(1)
    val s1 = gateOf(t.irS1, EnrichmentInputs.S1Label).toOption.get.completion.upstreams(1)
    assertResult(s2)(s1)
  }

  // ---- determinism (C1, C3, C4 of the J03/J04 section) -----------------------------------------

  test("C1: IR-S2 again with the same upstreams and RunId gives byte-identical output") {
    val t = tracked
    val up = Vector(
      dblpUpstream(t.s2, EnrichmentInputs.S2DblpLabel),
      crossrefUpstream(t.crossref)
    )
    val again = requireSucceeded(identifier("4h-c1", up, EnrichmentInputs.S2Label, t.irS2.runId))
    assertResult(IdentifierTestSupport.partFiles(t.irS2))(IdentifierTestSupport.partFiles(again))
    def text(r: IdentifierRunResult, f: String) =
      new String(Files.readAllBytes(r.runDir.resolve(f)), StandardCharsets.UTF_8)
    val c1 = text(t.irS2, IdentifierPublicationLayout.CompletionFile)
    assertResult(c1.replace(t.irS2.runDir.toString, ""))(
      text(again, IdentifierPublicationLayout.CompletionFile).replace(again.runDir.toString, "")
    )
  }

  test("C3 and C4: IR-S1 at one reducer and under another RunId gives the same masked lines") {
    val t = tracked
    val up = Vector(
      dblpUpstream(t.s1, EnrichmentInputs.S1DblpLabel),
      crossrefUpstream(t.crossref)
    )
    val other = new RunIdAllocator().allocate()
    val r1 =
      requireSucceeded(identifier("4h-c3", up, EnrichmentInputs.S1Label, other, reducers = 1))
    def masked(r: IdentifierRunResult) =
      IdentifierTestSupport.multisets(r).map { case (k, v) =>
        k -> v.map(_.replace(r.runId.value, "<ID_RUN>")).sorted
      }
    assertResult(masked(t.irS1))(masked(r1))
  }
}
