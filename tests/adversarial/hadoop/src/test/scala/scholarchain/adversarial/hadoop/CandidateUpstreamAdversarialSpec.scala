package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// The candidate run's upstream binding (12 s5.1; JOBS.md "Inputs, gates and binding"):
//   - P4 (19): REFUSED IDENTIFIER_REJECTS_PRESENT, before any write, when the bound identifier
//     run's completion has rejectedRecords > 0;
//   - UPSTREAM_SET_INCONSISTENT: the identifier run's two recorded upstreams must equal the given
//     DBLP and source runs, field by field (normalized run directory included); an identifier run
//     with one upstream is refused;
//   - C-G14: an uncommitted or non-SUCCEEDED upstream is REFUSED before any job;
//   - C-G7: nothing is deleted or overwritten, upstream trees included;
//   - C-G16: an upstream withdrawn right after the commit revokes the run, or, with the revoked name
//     occupied, the run is REVOCATION_FAILED and still reported published.
// Copies and renames only; nothing is deleted. SYNTHETIC. Owner of any failure: hadoop-engineer.
class CandidateUpstreamAdversarialSpec extends AnyFunSuite {
  private val ids = IdentifierAdversarialSupport

  private def refusedBeforeAnyWrite(r: CRun, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(!Files.exists(r.runDir), "no run directory")
    assert(!Files.exists(r.params.runRoot), "no run root")
    assert(r.result.jobs.isEmpty)
  }

  private def go(
      label: String,
      ups: Vector[CandidateUpstreamRun],
      s: CandidateSeams = CandidateSeams.production
  ): CRun =
    runCommitted(label, ups, committedConfig("p2-cap2.conf"), p2Bounds, s)

  private def identifierRole(
      dir: Path,
      i: IdentifierAdversarialSupport.IRun
  ): CandidateUpstreamRun =
    CandidateUpstreamRun(CandidateRole.Identifier, dir, i.runId, i.params.snapshot)

  private def with3(d: CandidateUpstreamRun, s: CandidateUpstreamRun, i: CandidateUpstreamRun) =
    Vector(d, s, i)

  private def dblpRole(dir: Path) =
    CandidateUpstreamRun(CandidateRole.DblpExtract, dir, p2.dblp.runId, p2.dblp.snapshot)
  private def sourceRole(dir: Path) =
    CandidateUpstreamRun(CandidateRole.SourceNormalize, dir, p2.source.runId, p2.source.snapshot)

  test("P4: an identifier run with rejectedRecords > 0 is REFUSED IDENTIFIER_REJECTS_PRESENT") {
    // The ladder fixture's DBLP record conf/advlad/g1 carries a DOI and an ORCID iD: two
    // observations, one past maxObservationsPerRecord = 1, so J03 rejects it TOO_MANY_OBSERVATIONS.
    val i = ids.runIdentifier(
      "cand-up-p4-identifier",
      Vector(ids.up(ladder.dblp), ids.up(ladder.source)),
      ids.testBounds.copy(maxObservationsPerRecord = 1),
      ids.seams(),
      ids.freshRunId(),
      1L << 30,
      2,
      IdentifierLabel
    )
    assertResult(RunOutcome.Succeeded, i.describe)(i.outcome)
    val rejected =
      jsonFile(i.runDir.resolve(IdentifierPublicationLayout.CompletionFile))("rejectedRecords")
    assert(rejected.num > 0, "the fixture's identifier run rejects at least one record")
    val r = runCommitted(
      "cand-up-p4",
      Vector(ladder.runs(0), ladder.runs(1), identifierRole(i.runDir, i)),
      committedConfig("ladder-ctx100.conf"),
      testBounds
    )
    refusedBeforeAnyWrite(r, "IDENTIFIER_REJECTS_PRESENT")
  }

  test(
    "UPSTREAM_SET_INCONSISTENT: an identifier run bound to another DBLP run of the same records"
  ) {
    val other =
      ids.requireSucceeded(ids.dblpUpstream("cand-up-other-dblp", p2Dblp.map(dblpRecord), DblpSnap))
    val i = ids.runIdentifier(
      "cand-up-other-identifier",
      Vector(ids.up(other), ids.up(p2.source)),
      ids.testBounds,
      ids.seams(),
      ids.freshRunId(),
      1L << 30,
      2,
      IdentifierLabel
    )
    assertResult(RunOutcome.Succeeded, i.describe)(i.outcome)
    refusedBeforeAnyWrite(
      go("cand-up-other", with3(p2.runs(0), p2.runs(1), identifierRole(i.runDir, i))),
      "UPSTREAM_SET_INCONSISTENT"
    )
  }

  test("UPSTREAM_SET_INCONSISTENT: a byte-identical copy of the bound DBLP run at another path") {
    val copy = ids.copyRun(p2.dblp.runDir, "cand-up-dblp-copy")
    val r = go("cand-up-copy", with3(dblpRole(copy), p2.runs(1), p2.runs(2)))
    refusedBeforeAnyWrite(r, "UPSTREAM_SET_INCONSISTENT")
  }

  test("UPSTREAM_SET_INCONSISTENT: an identifier run with only the DBLP upstream") {
    val i = ids.runIdentifier(
      "cand-up-one-identifier",
      Vector(ids.up(p2.dblp)),
      ids.testBounds,
      ids.seams(),
      ids.freshRunId(),
      1L << 30,
      2,
      DblpSnap + "__only"
    )
    assertResult(RunOutcome.Succeeded, i.describe)(i.outcome)
    refusedBeforeAnyWrite(
      go("cand-up-one", with3(p2.runs(0), p2.runs(1), identifierRole(i.runDir, i))),
      "UPSTREAM_SET_INCONSISTENT"
    )
  }

  test("C-G14: an upstream with no run-outcome.json is REFUSED UPSTREAM_REFUSED before any job") {
    val d = ids.copyRun(p2.dblp.runDir, "cand-up-no-outcome-d", skip = Set("run-outcome.json"))
    refusedBeforeAnyWrite(
      go("cand-up-no-outcome-d", with3(dblpRole(d), p2.runs(1), p2.runs(2))),
      "UPSTREAM_REFUSED"
    )
    val s = ids.copyRun(p2.source.runDir, "cand-up-no-outcome-s", skip = Set("run-outcome.json"))
    refusedBeforeAnyWrite(
      go("cand-up-no-outcome-s", with3(p2.runs(0), sourceRole(s), p2.runs(2))),
      "UPSTREAM_REFUSED"
    )
    val i =
      ids.copyRun(p2.identifier.runDir, "cand-up-no-outcome-i", skip = Set("run-outcome.json"))
    refusedBeforeAnyWrite(
      go("cand-up-no-outcome-i", with3(p2.runs(0), p2.runs(1), identifierRole(i, p2.identifier))),
      "UPSTREAM_REFUSED"
    )
  }

  test("C-G14: an identifier run that FAILED (J04 reducer failure) is REFUSED before any job") {
    val i = ids.runIdentifier(
      "cand-up-failed-identifier",
      Vector(ids.up(p2.dblp), ids.up(p2.source)),
      ids.testBounds,
      ids.seams(customize =
        (job, j) =>
          if (job == IdentifierJobNames.Join) j.setReducerClass(classOf[AdvFailingJoinReducer])
      ),
      ids.freshRunId(),
      1L << 30,
      2,
      IdentifierLabel
    )
    assertResult(RunOutcome.Failed, i.describe)(i.outcome)
    refusedBeforeAnyWrite(
      go("cand-up-failed", with3(p2.runs(0), p2.runs(1), identifierRole(i.runDir, i))),
      "UPSTREAM_REFUSED"
    )
  }

  test("C-G14: a source run REVOCATION_FAILED is REFUSED, although openSource still accepts it") {
    val lines = p2OpenAlex.map(openAlexLine)
    val rf = ids.sourceUpstream(
      "cand-up-revfail-source",
      lines,
      SourceSnap,
      SourceSeams(
        new HadoopJobControl(_),
        (_, _) => (),
        _ => (),
        dir => {
          Files.createDirectories(
            dir.resolve(SourcePublicationLayout.RevokedFile).resolve("blocker")
          )
          throw new RuntimeException("adversarial after commit")
        }
      ),
      // Pinned to openalex-slice-v1 (4C-TE-2), as the other candidate upstreams, so the refusal
      // tested is the revocation state, not the label.
      openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
    )
    assertResult("REVOCATION_FAILED", rf.describe)(rf.result.sourceRunCompletion)
    assert(SourceAdversarialSupport.openSource(rf).isRight)
    val sRole =
      CandidateUpstreamRun(CandidateRole.SourceNormalize, rf.runDir, rf.runId, rf.snapshot)
    refusedBeforeAnyWrite(
      go("cand-up-revfail", with3(p2.runs(0), sRole, p2.runs(2))),
      "UPSTREAM_REFUSED"
    )
  }

  test("C-G7: a full run changes no byte of any of its three upstream trees") {
    // Each upstream's own post-completion cleanup must be over before the first snapshot (4J-0).
    p2.runs.foreach(u => VanishTolerance.awaitScratchSettled(u.runDir))
    val before = p2.runs.map(u => DblpAdversarialSupport.treeDigest(u.runDir))
    val r = go("cand-up-cg7", p2.runs)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(before)(p2.runs.map(u => DblpAdversarialSupport.treeDigest(u.runDir)))
  }

  private def withdrawIdentifier(copy: Path): Unit = {
    Files.move(
      copy.resolve(IdentifierPublicationLayout.CompletionFile),
      copy.resolve(IdentifierPublicationLayout.RevokedFile)
    )
    ()
  }

  test(
    "C-G16: the identifier upstream withdrawn right after the commit revokes the candidate run"
  ) {
    val copy = ids.copyRun(p2.identifier.runDir, "cand-up-cg16")
    val ups = with3(p2.runs(0), p2.runs(1), identifierRole(copy, p2.identifier))
    var committedBytes = Array.emptyByteArray
    val r = go(
      "cand-up-cg16-run",
      ups,
      seams(afterCommit = dir => {
        committedBytes = Files.readAllBytes(dir.resolve(CandidatePublicationLayout.CompletionFile))
        withdrawIdentifier(copy)
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED", r.describe)(r.result.candidateRunCompletion)
    assert(!r.result.candidatePublished)
    assert(!Files.exists(committed(r)) && Files.exists(revoked(r)))
    assert(
      java.util.Arrays.equals(committedBytes, Files.readAllBytes(revoked(r))),
      "C-G7: bytes kept"
    )
    assert(openCandidate(r).isLeft)
  }

  test(
    "C-G16: with the revoked name occupied the run is REVOCATION_FAILED and reported published"
  ) {
    val copy = ids.copyRun(p2.identifier.runDir, "cand-up-cg16-rf")
    val ups = with3(p2.runs(0), p2.runs(1), identifierRole(copy, p2.identifier))
    val r = go(
      "cand-up-cg16-rf-run",
      ups,
      seams(afterCommit = dir => {
        Files.createDirectories(
          dir.resolve(CandidatePublicationLayout.RevokedFile).resolve("blocker")
        )
        withdrawIdentifier(copy)
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOCATION_FAILED", r.describe)(r.result.candidateRunCompletion)
    assert(r.result.candidatePublished, "a commit that could not be withdrawn is reported")
    assert(Files.exists(committed(r)))
    assert(openCandidate(r).isLeft, "C-G17: the public gate refuses it")
  }
}
