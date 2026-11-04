package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CandidateTestSupport.*

// Upstream binding and refusals of the candidate run (12 §5.1, 19 P4): UPSTREAM_SET_INCONSISTENT,
// IDENTIFIER_REJECTS_PRESENT, UPSTREAM_REFUSED and UPSTREAM_SET_INVALID are decided before any
// write, so a refused run leaves no run directory; an upstream withdrawn during the run is FAILED
// UPSTREAM_CHANGED with no commit (C-G12); an upstream withdrawn after a success makes the public
// gate refuse for good (C-G13). SYNTHETIC upstreams; every destructive case has its own fixture.
class CandidateUpstreamSpec extends AnyFunSuite {
  import IdentifierTestSupport.{dblpRun, runIdentifier, upstream}

  private val open = Blocking(1000, 1000, 100)

  private def refused(r: CandidateRunResult, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(code), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run writes nothing: " + r.runDir)
  }

  private def withIdentifier(i: IdentifierRunResult): Upstreams = main.copy(identifier = i)

  test("UPSTREAM_SET_INCONSISTENT: the identifier run is bound to another DBLP run") {
    val other = dblpRun("ups-other-dblp", dblpWorks*)
    val i = runIdentifier("ups-other-identifier", Vector(upstream(other), upstream(main.source)))
    assertResult(RunOutcome.Succeeded, i.detail)(i.outcome)
    refused(
      runCandidate("ups-inconsistent", withIdentifier(i), open),
      CandidatePipeline.Refusal.UpstreamSetInconsistent
    )
  }

  test("UPSTREAM_SET_INCONSISTENT: an identifier run with one upstream is refused") {
    val i = runIdentifier("ups-one-identifier", Vector(upstream(main.dblp)))
    assertResult(RunOutcome.Succeeded, i.detail)(i.outcome)
    refused(
      runCandidate("ups-one", withIdentifier(i), open),
      CandidatePipeline.Refusal.UpstreamSetInconsistent
    )
  }

  test("IDENTIFIER_REJECTS_PRESENT (P4): an identifier run with rejectedRecords > 0") {
    val i = runIdentifier(
      "ups-p4-identifier",
      Vector(upstream(main.dblp), upstream(main.source)),
      IdentifierTestSupport.testBounds.copy(maxObservationsPerRecord = 1)
    )
    assertResult(RunOutcome.Succeeded, i.detail)(i.outcome)
    assert(
      IdentifierTestSupport.rejects(i).nonEmpty,
      "the fixture has a TOO_MANY_OBSERVATIONS reject"
    )
    val r = runCandidate("ups-p4", withIdentifier(i), open)
    refused(r, CandidatePipeline.Refusal.IdentifierRejectsPresent)
    assert(r.detail.contains("rejectedRecords"), r.detail)
  }

  test("UPSTREAM_REFUSED: an upstream its gate refuses, before any write") {
    val wrong =
      main.copy(identifier = main.identifier.copy(runId = new RunIdAllocator().allocate()))
    refused(runCandidate("ups-refused", wrong, open), CandidatePipeline.Refusal.UpstreamRefused)
  }

  test("UPSTREAM_SET_INVALID: a missing or repeated role, before any write") {
    val root = PipelineTestSupport.freshRoot("ups-invalid")
    val config = writeConfig(root, open.text)
    val missing = CandidatePipeline.run(
      params(
        root,
        main.runs.filterNot(_.role == CandidateRole.Identifier),
        config,
        testBounds,
        new RunIdAllocator().allocate(),
        1L << 30,
        2
      )
    )
    refused(missing, CandidatePipeline.Refusal.UpstreamSetInvalid)
    val repeated = CandidatePipeline.run(
      params(
        root,
        main.runs :+ main.runs.head,
        config,
        testBounds,
        new RunIdAllocator().allocate(),
        1L << 30,
        2
      )
    )
    refused(repeated, CandidatePipeline.Refusal.UpstreamSetInvalid)
  }

  private def withdraw(runDir: Path): Path = {
    val completion = runDir.resolve(PublicationLayout.RunCompletionFile)
    val aside = runDir.resolve("_withdrawn-by-spec.json")
    Files.move(completion, aside)
    aside
  }

  test("C-G12: an upstream withdrawn during the run is FAILED UPSTREAM_CHANGED, with no commit") {
    val up = upstreams("ups-changed")
    val seams = CandidateSeams.production.copy(afterJob =
      (job: String, _: Path) =>
        if (job == CandidateJobNames.Level0) { withdraw(up.dblp.runDir); () }
    )
    val r = runCandidate("ups-changed-run", up, open, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.UpstreamChanged))(r.failureReason)
    assertResult(CandidatePipeline.NotStagedState)(r.candidateRunCompletion)
    assert(!Files.exists(committed(r)))
    assert(openCandidate(r).isLeft)
    assert(
      r.jobs.map(_.job) == Vector(
        CandidateJobNames.Attach,
        CandidateJobNames.Subjects,
        CandidateJobNames.Level0
      ),
      "no job runs after the change is seen"
    )
  }

  test("C-G13: an upstream withdrawn after a success makes the public gate refuse for good") {
    val up = upstreams("ups-after")
    val r = succeeded(runCandidate("ups-after-run", up, open))
    assert(openCandidate(r).isRight)
    Files.move(
      up.source.runDir.resolve(SourcePublicationLayout.CompletionFile),
      up.source.runDir.resolve("_withdrawn-by-spec.json")
    )
    val after = openCandidate(r)
    assertResult(Some(PublicationRefusal.UpstreamRefused), after)(after.left.toOption.map(_.reason))
    assert(after.left.toOption.exists(_.detail.startsWith("SOURCE_NORMALIZE")), after)
  }

  test("C-G13: the identifier upstream withdrawn after a success is refused too") {
    val up = upstreams("ups-after-identifier")
    val r = succeeded(runCandidate("ups-after-identifier-run", up, open))
    Files.move(
      up.identifier.runDir.resolve(IdentifierPublicationLayout.CompletionFile),
      up.identifier.runDir.resolve("_withdrawn-by-spec.json")
    )
    val after = openCandidate(r)
    assertResult(Some(PublicationRefusal.UpstreamRefused), after)(after.left.toOption.map(_.reason))
    assert(after.left.toOption.exists(_.detail.startsWith("IDENTIFIER")), after)
  }

  test("the manifest and the completion bind each upstream: run, snapshot, hashes, policy, class") {
    val r = succeeded(runCandidate("ups-binding", main, open))
    val c = openCandidate(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(
      Vector(CandidateRole.DblpExtract, CandidateRole.Identifier, CandidateRole.SourceNormalize)
    )(c.upstreams.map(_.role))
    assertResult(Vector("dblp-slice-v2", "exact-identifier-v1", "openalex-slice-v1"))(
      c.upstreams.map(_.policyVersion)
    )
    assertResult(Vector(1, 2, 1))(c.upstreams.map(_.jobCompletionSha256s.size))
    assertResult(
      Vector(main.dblp.runId.value, main.identifier.runId.value, main.source.runId.value)
    )(c.upstreams.map(_.runId))
    assertResult(0L)(c.identifierRejectedRecords)
    val manifest = manifestText(r)
    assert(manifest.contains("\"schemaVersion\":\"candidate-run-manifest-v1\""))
    assert(
      manifest.contains("\"output\":\"mentions\""),
      "the counted J01 and J02 mentions are listed"
    )
  }
}
