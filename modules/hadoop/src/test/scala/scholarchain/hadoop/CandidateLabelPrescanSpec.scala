package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.IdHash

// The candidate driver's DBLP label pre-scan (4F 22 §4 steps 1-6, 24 A-3, A-6, A-7, 26 B-2, B-4):
// the observed label is recorded and passed to J05s; a label or decode problem is REFUSED
// UPSTREAM_REFUSED with the INTEGRITY reason in the detail; zero works lines are REFUSED
// UPSTREAM_SET_INVALID; the second UPSTREAM_SET_INCONSISTENT check compares the identifier run's
// recorded labels with this run's observed one. Every refusal is before any write, so no run
// directory exists. SYNTHETIC upstreams.
//
// An identifier run refuses the same bad DBLP upstreams, so the failure cases bind a good
// identifier run to a DBLP copy that is changed afterwards, and then make the identifier run's
// texts consistent with it again (`rebind`), as a writer who knows the protocol could. This
// reaches the candidate pre-scan, which is what these tests are about.
class CandidateLabelPrescanSpec extends AnyFunSuite {
  import CandidateTestSupport.*
  import LabelPrescanSupport.*

  private val open = Blocking(1000, 1000, 100)

  private def write(path: Path, content: String): Unit = {
    Files.write(path, content.getBytes(StandardCharsets.UTF_8)); ()
  }

  private def refusedBeforeWrite(r: CandidateRunResult, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(code), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run creates no run directory: " + r.runDir)
  }

  /** Fresh upstreams whose DBLP run lies in its own copy, and the identifier run bound to it. */
  private def boundToCopy(name: String, before: Path => Unit = _ => ()): Upstreams = {
    val base = upstreams(name + "-base")
    val dir = IdentifierTestSupport.copyRun(base.dblp.runDir, name + "-dblp-copy")
    before(dir)
    val d = base.dblp.copy(runDir = dir)
    val i = IdentifierTestSupport.runIdentifier(
      name + "-identifier",
      Vector(IdentifierTestSupport.upstream(d), IdentifierTestSupport.upstream(base.source))
    )
    assertResult(RunOutcome.Succeeded, i.detail)(i.outcome)
    Upstreams(d, base.source, i)
  }

  /** Makes the identifier run's J03 job completion and run completion consistent with the DBLP
    * copy's current J01 texts.
    */
  private def rebind(identifier: Path, dblp: Path): Unit = {
    val j01Text = readText(
      dblp
        .resolve(JobNames.Extract)
        .resolve(PublicationLayout.OutputDirName)
        .resolve(PublicationLayout.JobCompletionFile)
    )
    val j01 = JobCompletionCodec.parse(j01Text).get
    val prefix = UpstreamRole.DblpExtract.wire + "/" + JobNames.Extract + "/"
    val dblpInputs = j01.files
      .filter(f =>
        f.path.startsWith(ExtractOutputs.Works.directory + "/") ||
          f.path.startsWith(ExtractOutputs.Mentions.directory + "/")
      )
      .map(f => InputDigest(prefix + f.path, f.bytes, f.sha256))
      .sortBy(_.path)
    val j03Path = identifier
      .resolve(IdentifierJobNames.Index)
      .resolve(PublicationLayout.OutputDirName)
      .resolve(PublicationLayout.JobCompletionFile)
    val j03 = JobCompletionCodec.parse(readText(j03Path)).get
    val j03Text = JobCompletionCodec.render(
      j03.copy(inputs = dblpInputs ++ j03.inputs.filterNot(_.path.startsWith(prefix)))
    )
    write(j03Path, j03Text)
    val completionPath = identifier.resolve(IdentifierPublicationLayout.CompletionFile)
    val c = IdentifierRunCompletionCodec.parse(readText(completionPath)).get
    val runCompletion = readText(dblp.resolve(PublicationLayout.RunCompletionFile))
    write(
      completionPath,
      IdentifierRunCompletionCodec.render(
        c.copy(
          jobs = c.jobs.map {
            case (IdentifierJobNames.Index, _) =>
              (IdentifierJobNames.Index, IdHash.textHash(j03Text))
            case other => other
          },
          upstreams = c.upstreams.map(u =>
            if (u.role != UpstreamRole.DblpExtract) u
            else
              u.copy(
                runCompletionSha256 = IdHash.textHash(runCompletion),
                jobCompletionSha256 = IdHash.textHash(j01Text)
              )
          )
        )
      )
    )
  }

  /** Bound upstreams whose DBLP copy is then changed by `after`, with the identifier rebound. */
  private def changedAfterBinding(name: String)(after: Path => Unit): Upstreams = {
    val up = boundToCopy(name)
    after(up.dblp.runDir)
    rebind(up.identifier.runDir, up.dblp.runDir)
    assert(openCandidateGateAccepts(up), "the rebound identifier run passes its gate")
    up
  }

  private def openCandidateGateAccepts(up: Upstreams): Boolean =
    CandidateGate
      .openIdentifierEvidence(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(up.identifier.runDir),
        up.identifier.runId,
        IdentifierTestSupport.label
      )
      .isRight

  test("a consistent dblp-slice-v1 upstream is accepted and recorded as observed v1") {
    val up = boundToCopy("clp-v1", dir => relabelAll(dir, "dblp-slice-v1"))
    val r = succeeded(runCandidate("clp-v1-run", up, open))
    val c = openCandidate(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(Vector("dblp-slice-v1", "exact-identifier-v1", "openalex-slice-v1"))(
      c.upstreams.map(_.policyVersion)
    )
    assert(manifestText(r).contains("\"policyVersion\":\"dblp-slice-v1\""), manifestText(r))
  }

  test("a consistent dblp-slice-v2 upstream is accepted and recorded as observed v2") {
    val r = succeeded(runCandidate("clp-v2-run", main, open))
    val c = openCandidate(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult("dblp-slice-v2")(c.upstreams.head.policyVersion)
    assert(manifestText(r).contains("\"policyVersion\":\"dblp-slice-v2\""), manifestText(r))
  }

  test("a v2 work with v1 mention lines is REFUSED UPSTREAM_REFUSED, INTEGRITY in the detail") {
    val up = changedAfterBinding("clp-mixed")(dir => relabelMentions(dir, "dblp-slice-v1"))
    val r = runCandidate("clp-mixed-run", up, open)
    refusedBeforeWrite(r, CandidatePipeline.Refusal.UpstreamRefused)
    assert(r.detail.contains("INTEGRITY UNSUPPORTED_UPSTREAM_POLICY"), r.detail)
    assert(r.detail.contains("more than one DBLP label"), r.detail)
  }

  test("a label outside the accepted set is REFUSED UPSTREAM_REFUSED, naming the file") {
    val up = changedAfterBinding("clp-v9")(dir => relabelAll(dir, "dblp-slice-v9"))
    val r = runCandidate("clp-v9-run", up, open)
    refusedBeforeWrite(r, CandidatePipeline.Refusal.UpstreamRefused)
    assert(r.detail.contains("INTEGRITY UNSUPPORTED_UPSTREAM_POLICY"), r.detail)
    assert(r.detail.contains("works/part-"), r.detail)
  }

  test("B-4: an undecodable mentions line is REFUSED UPSTREAM_REFUSED (UPSTREAM_DECODE_FAILED)") {
    val up = changedAfterBinding("clp-bad-mention")(breakFirstMention)
    val r = runCandidate("clp-bad-mention-run", up, open)
    refusedBeforeWrite(r, CandidatePipeline.Refusal.UpstreamRefused)
    assert(r.detail.contains("INTEGRITY UPSTREAM_DECODE_FAILED"), r.detail)
    assert(r.detail.contains("mentions/part-"), r.detail)
  }

  test("A-7: zero DBLP works lines are REFUSED UPSTREAM_SET_INVALID, writing nothing") {
    val up = changedAfterBinding("clp-empty")(emptyWorks)
    val r = runCandidate("clp-empty-run", up, open)
    refusedBeforeWrite(r, CandidatePipeline.Refusal.UpstreamSetInvalid)
    assert(r.detail.contains("no works line"), r.detail)
  }

  test("the second UPSTREAM_SET_INCONSISTENT check: a recorded label is not the observed one") {
    val up = boundToCopy("clp-second")
    val path = up.identifier.runDir.resolve(IdentifierPublicationLayout.CompletionFile)
    val original = readText(path)
    val edited =
      original.replace("\"policyVersion\":\"dblp-slice-v2\"", "\"policyVersion\":\"dblp-slice-v1\"")
    assert(edited != original)
    write(path, edited)
    assert(openCandidateGateAccepts(up), "v1 is an accepted label, so the identifier gate passes")
    val r = runCandidate("clp-second-run", up, open)
    refusedBeforeWrite(r, CandidatePipeline.Refusal.UpstreamSetInconsistent)
    assert(r.detail.contains("observed dblp-slice-v2"), r.detail)
  }
}
