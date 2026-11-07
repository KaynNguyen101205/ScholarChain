package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// Uncommitted, tampered, changed and withdrawn upstreams (08 sections 2 and 5, 10 N7; 04 section 5
// I-G12 to I-G14 and I-G16 as amended; JOBS.md J03/J04 "Inputs and their gates" and "Completion,
// gates and guarantees"). An identifier run reads only committed, SUCCEEDED upstreams: anything else
// is REFUSED before a job, and an upstream that changes during the run is FAILED UPSTREAM_CHANGED with
// no commit. Tampers act on copies; a withdrawal is a rename. Every input is SYNTHETIC. Owner of any
// failure: hadoop-engineer.
class IdentifierUpstreamAdversarialSpec extends AnyFunSuite {

  private val records = Seq(
    dblpRecord("conf/adv/U1", Seq("Uma One" -> None), Seq("ee" -> "https://doi.org/10.5555/adv.u1"))
  )
  private val lines = Seq(
    SourceAdversarialSupport.work(
      7500000001L,
      fields = Seq("doi" -> SourceAdversarialSupport.s("https://doi.org/10.5555/adv.u1"))
    )
  )

  private lazy val dblp = requireSucceeded(dblpUpstream("j03-up-dblp", records))
  private lazy val source = requireSucceeded(sourceUpstream("j03-up-source", lines))

  private def dblpOf(dir: Path) = dblpRole(dir, dblp.runId)
  private def sourceOf(dir: Path) = sourceRole(dir, source.runId)

  private def refused(r: IRun, code: String = "UPSTREAM_REFUSED"): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(!Files.exists(r.outputDir(Index)), "a job ran")
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openIdentifier(r).isLeft)
  }

  private def appendRaw(file: Path): Unit = {
    Files.write(file, utf8("x"), StandardOpenOption.APPEND); ()
  }

  private def worksPart(runDir: Path): Path =
    partFiles(runDir.resolve(JobNames.Extract).resolve("output").resolve("works")).head

  test("control: committed SUCCEEDED upstreams are read") {
    val r = runIdentifier("j03-up-control", Vector(up(dblp), up(source)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(r.result.evidenceClass)
  }

  test("I-G14: a DBLP run whose J01 verified but whose J08 failed is REFUSED") {
    val failing = dblpUpstream(
      "j03-up-j08",
      records,
      seams = PipelineSeams(
        new HadoopJobControl(_),
        (job, j) => if (job == JobNames.Pairs) j.setMapperClass(classOf[ThrowingMapper])
      )
    )
    assert(failing.outcome != RunOutcome.Succeeded, failing.describe)
    assert(
      DblpAdversarialSupport.publishedOutput(failing, JobNames.Extract).isRight,
      "J01 not verified"
    )
    refused(runIdentifier("j03-up-j08-id", Vector(up(failing))))
  }

  test("I-G14: a REVOCATION_FAILED source run is REFUSED, although openSource still accepts it") {
    val rf = sourceUpstream(
      "j03-up-revfail",
      lines,
      seams = SourceSeams(
        new HadoopJobControl(_),
        (_, _) => (),
        _ => (),
        dir => {
          val blocker = dir.resolve(SourcePublicationLayout.RevokedFile)
          Files.createDirectories(blocker)
          Files.write(blocker.resolve("blocker"), utf8("x"))
          throw new RuntimeException("adversarial after commit")
        }
      )
    )
    assertResult("REVOCATION_FAILED", rf.describe)(rf.result.sourceRunCompletion)
    assert(SourceAdversarialSupport.openSource(rf).isRight)
    refused(runIdentifier("j03-up-revfail-id", Vector(up(rf))))
  }

  test("I-G14: an upstream with no run-outcome.json is REFUSED") {
    val d = copyRun(dblp.runDir, "no-outcome-d", skip = Set("run-outcome.json"))
    refused(runIdentifier("j03-up-no-outcome-d", Vector(dblpOf(d))))
    val s = copyRun(source.runDir, "no-outcome-s", skip = Set("run-outcome.json"))
    refused(runIdentifier("j03-up-no-outcome-s", Vector(sourceOf(s))))
  }

  test("a tampered DBLP run completion is REFUSED") {
    val d = copyRun(dblp.runDir, "tamper-rc")
    val f = d.resolve(PublicationLayout.RunCompletionFile)
    val text = fileText(f)
    val i = text.indexOf("sha256:") + 7
    Files.write(
      f,
      utf8(text.substring(0, i) + (if (text(i) == '0') '1' else '0') + text.substring(i + 1))
    )
    refused(runIdentifier("j03-up-tamper-rc", Vector(dblpOf(d))))
  }

  test("a tampered outcome (SUCCEEDED rewritten as FAILED) is REFUSED, for either role") {
    val d = copyRun(dblp.runDir, "tamper-out-d")
    val fd = d.resolve("run-outcome.json")
    Files.write(
      fd,
      utf8(fileText(fd).replace("\"outcome\":\"SUCCEEDED\"", "\"outcome\":\"FAILED\""))
    )
    refused(runIdentifier("j03-up-tamper-out-d", Vector(dblpOf(d))))
    val s = copyRun(source.runDir, "tamper-out-s")
    val fs = s.resolve("run-outcome.json")
    Files.write(
      fs,
      utf8(fileText(fs).replace("\"outcome\":\"SUCCEEDED\"", "\"outcome\":\"FAILED\""))
    )
    refused(runIdentifier("j03-up-tamper-out-s", Vector(sourceOf(s))))
  }

  test("a J01 part changed without its completion is REFUSED") {
    val d = copyRun(dblp.runDir, "tamper-part")
    appendRaw(worksPart(d))
    refused(runIdentifier("j03-up-tamper-part", Vector(dblpOf(d))))
  }

  test("an upstream given under the wrong role, RunId or snapshot is REFUSED") {
    refused(runIdentifier("j03-up-role", Vector(dblpRole(source.runDir, source.runId))))
    refused(runIdentifier("j03-up-runid", Vector(dblpRole(dblp.runDir, source.runId))))
    refused(runIdentifier("j03-up-snap", Vector(dblpRole(dblp.runDir, dblp.runId, "adv-other"))))
  }

  test("an invalid upstream set is REFUSED UPSTREAM_SET_INVALID") {
    refused(runIdentifier("j03-up-empty", Vector()), "UPSTREAM_SET_INVALID")
    refused(runIdentifier("j03-up-twice", Vector(up(dblp), up(dblp))), "UPSTREAM_SET_INVALID")
  }

  test("I-G12: an upstream changed after J03 is FAILED UPSTREAM_CHANGED, with no commit") {
    val d = copyRun(dblp.runDir, "changed-index")
    val r = runIdentifier(
      "j03-up-changed-index",
      Vector(dblpOf(d)),
      seams = seams(afterIndex = _ => appendRaw(worksPart(d)))
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some("UPSTREAM_CHANGED"), r.describe)(r.result.failureReason)
    assert(!Files.exists(committed(r)))
    assert(!r.result.identifierPublished)
    assert(openIdentifier(r).isLeft)
  }

  test("I-G12: an upstream withdrawn before staging is FAILED UPSTREAM_CHANGED, with no commit") {
    val s = copyRun(source.runDir, "changed-stage")
    val r = runIdentifier(
      "j03-up-changed-stage",
      Vector(sourceOf(s)),
      seams = seams(beforeStage = _ => {
        Files.move(
          s.resolve(SourcePublicationLayout.CompletionFile),
          s.resolve(SourcePublicationLayout.RevokedFile)
        )
        ()
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some("UPSTREAM_CHANGED"), r.describe)(r.result.failureReason)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openIdentifier(r).isLeft)
  }

  test(
    "I-G13: an upstream withdrawn after a success makes the public gate refuse UPSTREAM_REFUSED"
  ) {
    val d = copyRun(dblp.runDir, "withdrawn-after")
    val r = runIdentifier("j03-up-withdrawn-after", Vector(dblpOf(d)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(openIdentifier(r).isRight)
    // The run's own post-completion cleanup must be over before the first snapshot (4J-0 G-3).
    VanishTolerance.awaitScratchSettled(r.runDir)
    val before = treeDigest(r.runDir)
    Files.move(
      d.resolve(PublicationLayout.RunCompletionFile),
      d.resolve("_run-completion.json.revoked")
    )
    assertResult(Some("UPSTREAM_REFUSED"))(refusal(r))
    assertResult(before)(treeDigest(r.runDir))
  }

  test("I-G16: an upstream withdrawn right after the commit revokes the identifier run") {
    val d = copyRun(dblp.runDir, "withdrawn-commit")
    val r = runIdentifier(
      "j03-up-withdrawn-commit",
      Vector(dblpOf(d)),
      seams = seams(afterCommit = _ => {
        Files.move(
          d.resolve(PublicationLayout.RunCompletionFile),
          d.resolve("_run-completion.json.revoked")
        )
        ()
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult("REVOKED", r.describe)(r.result.identifierRunCompletion)
    assert(!r.result.identifierPublished)
    assert(!Files.exists(committed(r)) && Files.exists(revoked(r)))
    assert(openIdentifier(r).isLeft)
  }

  test("I-G16: with the revoked name occupied the result is REVOCATION_FAILED, still published") {
    val d = copyRun(dblp.runDir, "withdrawn-commit-rf")
    val r = runIdentifier(
      "j03-up-withdrawn-commit-rf",
      Vector(dblpOf(d)),
      seams = seams(afterCommit = dir => {
        Files.createDirectories(
          dir.resolve(IdentifierPublicationLayout.RevokedFile).resolve("blocker")
        )
        Files.move(
          d.resolve(PublicationLayout.RunCompletionFile),
          d.resolve("_run-completion.json.revoked")
        )
        ()
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult("REVOCATION_FAILED", r.describe)(r.result.identifierRunCompletion)
    assert(r.result.identifierPublished)
    assert(Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft)
  }
}
