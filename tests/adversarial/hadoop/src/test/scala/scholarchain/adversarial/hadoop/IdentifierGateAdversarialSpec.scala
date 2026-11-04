package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// The identifier run's own publication: I-G1, I-G3 to I-G6, I-G9, I-G10, I-G15 and I-G17 (04 section 5
// as amended by 08 section 5 H3 and 10 N7; JOBS.md J03/J04 "Completion, gates and guarantees").
// The public openIdentifier must refuse a REVOCATION_FAILED run and a run stopped by a fatal error
// after its commit; no other protocol's gate takes an identifier run, and openIdentifier takes no
// other protocol's run. Faults are placed through IdentifierSeams, never by timing. Every input is
// SYNTHETIC. Owner of any failure: hadoop-engineer.
class IdentifierGateAdversarialSpec extends AnyFunSuite {
  import IdentifierSyntheticAdversarialSpec.{dblpRecords, oaLines}

  private lazy val dblp = requireSucceeded(dblpUpstream("j03-gate-dblp", dblpRecords))
  private lazy val source = requireSucceeded(sourceUpstream("j03-gate-source", oaLines))
  private def ups = Vector(up(dblp), up(source))
  private lazy val ok = runIdentifier("j03-gate-ok", ups)

  private def fs = DblpAdversarialSupport.localFs
  private def hp(p: Path) = DblpAdversarialSupport.hadoopPath(p)

  private def blockRevoked(dir: Path): Unit = {
    Files.createDirectories(
      dir.resolve(IdentifierPublicationLayout.RevokedFile).resolve("blocker")
    );
    ()
  }

  test("I-G1: SUCCEEDED means committed, gated, and the completion counts equal the outputs") {
    assertResult(RunOutcome.Succeeded, ok.describe)(ok.outcome)
    val o = outcomeFields(ok)
    assertResult(Some("SUCCEEDED"))(DblpAdversarialSupport.str(o, "outcome"))
    assertResult(Some("COMMITTED"))(DblpAdversarialSupport.str(o, "identifierRunCompletion"))
    assertResult(Some(WireValue.WBool(true)))(o.get("identifierPublished"))
    val c = DblpAdversarialSupport.jsonFile(committed(ok))
    assertResult(Some(published(ok, Index, IdentifierOutputs.Observations).size.toLong))(
      DblpAdversarialSupport.num(c, "observations")
    )
    assertResult(Some(published(ok, Join, IdentifierOutputs.Groups).size.toLong))(
      DblpAdversarialSupport.num(c, "groups")
    )
    assertResult(Some(published(ok, Join, IdentifierOutputs.Conflicts).size.toLong))(
      DblpAdversarialSupport.num(c, "conflicts")
    )
    assertResult(Some(0L))(DblpAdversarialSupport.num(c, "emittedPairs"))
    assert(!Files.exists(staged(ok)) && !Files.exists(revoked(ok)))
  }

  test("I-G9: no other gate takes an identifier run, and open() refuses both job names") {
    assert(PublicationGate.openPairs(fs, hp(ok.runDir), ok.runId, Label).isLeft)
    assert(
      PublicationGate.openSource(fs, hp(ok.runDir), ok.runId, Label, SourceType.OpenAlex).isLeft
    )
    assert(PublicationGate.openDblpExtract(fs, hp(ok.runDir), ok.runId, Label).isLeft)
    IdentifierJobNames.All.foreach { job =>
      val r = PublicationGate.open(
        fs,
        PublicationLayout.outputOf(hp(ok.runDir), job),
        job,
        ok.runId,
        Label
      )
      assertResult(Some("IDENTIFIER_GATE_REQUIRED"), job)(r.left.toOption.map(_.reason.wire))
    }
  }

  test("I-G9: openIdentifier takes no DBLP or source run, and no other RunId or snapshot") {
    assert(PublicationGate.openIdentifier(fs, hp(dblp.runDir), dblp.runId, dblp.snapshot).isLeft)
    assert(
      PublicationGate.openIdentifier(fs, hp(source.runDir), source.runId, source.snapshot).isLeft
    )
    assert(openIdentifier(ok, snapshot = "adv-other-label").isLeft)
    assert(openIdentifier(ok, runId = Some(freshRunId())).isLeft)
    assert(openIdentifier(ok).isRight)
  }

  test("I-G17: the public gate refuses a REVOCATION_FAILED identifier run") {
    val r = runIdentifier(
      "j03-gate-revfail",
      ups,
      seams = seams(afterCommit = dir => {
        blockRevoked(dir)
        throw new RuntimeException("adversarial after commit")
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOCATION_FAILED")(r.result.identifierRunCompletion)
    assert(r.result.identifierPublished)
    assert(Files.exists(committed(r)))
    assertResult(Some("OUTCOME_NOT_SUCCEEDED"), openIdentifier(r))(refusal(r))
  }

  test(
    "I-G17: a fatal error after the commit leaves no outcome, the public gate refuses, the JVM lives"
  ) {
    val root = freshWorkDir("j03-gate-fatal")
    val params = identifierParams(root, ups)
    intercept[AdvSimulatedFatalError] {
      IdentifierPipeline.run(params, seams(afterCommit = _ => throw new AdvSimulatedFatalError))
    }
    val r = IRun(
      root,
      params,
      IdentifierRunResult(
        RunOutcome.Failed,
        "fatal",
        None,
        None,
        params.runId,
        LocalRunSupervisor.runDirOf(params.runRoot, params.snapshot, params.runId.value),
        None,
        Vector(),
        Vector(),
        0L,
        0L,
        0L,
        0L,
        true,
        "COMMITTED"
      )
    )
    assert(Files.exists(committed(r)), "the commit did not happen")
    assert(!Files.exists(outcomePath(r)))
    assertResult(Some("OUTCOME_NOT_SUCCEEDED"), openIdentifier(r))(refusal(r))
    // The JVM is still usable: a later run in this JVM succeeds.
    val after = runIdentifier("j03-gate-after-fatal", ups)
    assertResult(RunOutcome.Succeeded, after.describe)(after.outcome)
  }

  test(
    "I-G3: a gate refusal after the commit is FAILED and REVOKED, with the committed bytes kept"
  ) {
    var bytes = Array.emptyByteArray
    val r = runIdentifier(
      "j03-gate-ig3",
      ups,
      seams = seams(afterCommit = dir => {
        bytes = Files.readAllBytes(dir.resolve(IdentifierPublicationLayout.CompletionFile))
        val part = partFiles(dir.resolve(Join).resolve("output").resolve("groups")).head
        Files.move(
          part,
          Files.createDirectories(dir.getParent.getParent.resolve("aside")).resolve("part")
        )
        ()
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED")(r.result.identifierRunCompletion)
    assert(!r.result.identifierPublished)
    assert(!Files.exists(committed(r)))
    assert(
      java.util.Arrays.equals(bytes, Files.readAllBytes(revoked(r))),
      "I-G7: the bytes changed"
    )
    assert(openIdentifier(r).isLeft)
  }

  test("I-G3: an exception, and an unwritable outcome, after the commit are FAILED and REVOKED") {
    val thrown = runIdentifier(
      "j03-gate-ig3-throw",
      ups,
      seams = seams(afterCommit = _ => throw new RuntimeException("adv"))
    )
    val blocked = runIdentifier(
      "j03-gate-ig3-outcome",
      ups,
      seams = seams(afterCommit = dir => {
        Files.createDirectories(dir.resolve(IdentifierPipeline.RunOutcomeFile).resolve("blocker"));
        ()
      })
    )
    Vector(thrown, blocked).foreach { r =>
      assertResult(RunOutcome.Failed, r.describe)(r.outcome)
      assertResult("REVOKED", r.describe)(r.result.identifierRunCompletion)
      assert(!r.result.identifierPublished)
      assert(openIdentifier(r).isLeft)
    }
  }

  test("I-G4: a revocation that cannot happen is REVOCATION_FAILED and reported published") {
    val r = runIdentifier(
      "j03-gate-ig4",
      ups,
      seams = seams(afterCommit = dir => {
        blockRevoked(dir)
        val part = partFiles(dir.resolve(Index).resolve("output").resolve("observations")).head
        Files.write(part, utf8("x"), StandardOpenOption.APPEND)
        ()
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(3)(r.outcome.exitCode)
    assertResult("REVOCATION_FAILED")(r.result.identifierRunCompletion)
    assert(r.result.identifierPublished)
    assert(openIdentifier(r).isLeft)
  }

  test("I-G6: a foreign final completion placed before the commit is not overwritten") {
    val foreign = "{\"foreign\":true}"
    val r = runIdentifier(
      "j03-gate-ig6",
      ups,
      seams = seams(beforeFinalSample = dir => {
        Files.write(dir.resolve(IdentifierPublicationLayout.CompletionFile), utf8(foreign)); ()
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult(foreign)(fileText(committed(r)))
    assert(openIdentifier(r).isLeft)
  }

  test("I-G10: a J03 task failure is FAILED with no completion; nothing can be read") {
    val r = runIdentifier(
      "j03-gate-ig10-index",
      ups,
      seams = seams(customize =
        (job, j) => if (job == Index) j.setReducerClass(classOf[AdvFailingIndexReducer])
      )
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(!Files.exists(r.outputDir(Index).resolve(PublicationLayout.JobCompletionFile)))
    assert(openIdentifier(r).isLeft)
  }

  test("I-G10: J03 published and J04 failed is FAILED; J03 alone is never readable") {
    val r = runIdentifier(
      "j03-gate-ig10-join",
      ups,
      seams = seams(customize =
        (job, j) => if (job == Join) j.setReducerClass(classOf[AdvFailingJoinReducer])
      )
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openIdentifier(r).isLeft)
    val open = PublicationGate.open(
      fs,
      PublicationLayout.outputOf(hp(r.runDir), Index),
      Index,
      r.runId,
      Label
    )
    assertResult(Some("IDENTIFIER_GATE_REQUIRED"))(open.left.toOption.map(_.reason.wire))
  }

  test("I-G15: a J03 part changed after a success makes the public gate refuse") {
    val r = runIdentifier("j03-gate-ig15", ups)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(openIdentifier(r).isRight)
    val part = partFiles(r.outputDir(Index).resolve("observations")).head
    Files.write(part, utf8("x"), StandardOpenOption.APPEND)
    assert(openIdentifier(r).isLeft)
  }
}
