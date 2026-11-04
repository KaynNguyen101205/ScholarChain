package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CandidateTestSupport.*

// The candidate gates (12 §5.4, 14 A-5, 21 finding 3): PublicationGate.open refuses the seven job
// names as CANDIDATE_GATE_REQUIRED (one additive branch); CandidateGate.openCandidate is the one
// call a reader may make, exposes only the consumer outputs, applies the outcome rule, and refuses
// tampered, unfinished or foreign runs; the completion record is read strictly. SYNTHETIC.
class CandidateGateSpec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)

  private lazy val run = succeeded(runCandidate("gate", main, open))

  test(
    "open() refuses every candidate job with CANDIDATE_GATE_REQUIRED, even for a published run"
  ) {
    assert(openCandidate(run).isRight)
    CandidateJobNames.All.foreach { job =>
      val r = PublicationGate.open(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(outputDir(run, job)),
        job,
        run.runId,
        label
      )
      assertResult(Some(PublicationRefusal.CandidateGateRequired), job)(
        r.left.toOption.map(_.reason)
      )
      assertResult(Some("CANDIDATE_GATE_REQUIRED"), job)(r.left.toOption.map(_.reason.wire))
    }
  }

  test("openCandidate exposes the consumer outputs only, never the staged or internal ones") {
    val pub = openCandidate(run).fold(e => throw new AssertionError(e.toString), identity)
    assert(pub.paths(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates).nonEmpty)
    assert(pub.paths(CandidateJobNames.Level0, CandidateBlockOutputs.Blocks).nonEmpty)
    assert(pub.paths(CandidateJobNames.Level0, CandidateBlockOutputs.Coverage).nonEmpty)
    assert(pub.paths(CandidateJobNames.Join, CandidateJoinOutputs.CandidatesStaged).isEmpty)
    assert(pub.paths(CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects).isEmpty)
    assert(pub.paths(CandidateJobNames.Level0, CandidateBlockOutputs.BlockInput).isEmpty)
    assertResult(9)(CandidatePublished.Consumer.size)
  }

  test("openCandidate refuses another run ID, another snapshot, and a run of another protocol") {
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(run.runDir)
    val other = CandidateGate.openCandidate(fs, dir, new RunIdAllocator().allocate(), label)
    assertResult(Some(PublicationRefusal.WrongRunId))(other.left.toOption.map(_.reason))
    val snap = CandidateGate.openCandidate(fs, dir, run.runId, "another-label")
    assertResult(Some(PublicationRefusal.WrongSnapshot))(snap.left.toOption.map(_.reason))
    val identifier = CandidateGate.openCandidate(
      fs,
      PipelineTestSupport.hadoopPath(main.identifier.runDir),
      main.identifier.runId,
      IdentifierTestSupport.label
    )
    assertResult(Some(PublicationRefusal.MissingRunCompletion))(
      identifier.left.toOption.map(_.reason)
    )
    val asIdentifier = PublicationGate.openIdentifier(fs, dir, run.runId, label)
    assert(asIdentifier.isLeft, "no protocol's gate takes another's run")
  }

  test("openCandidate refuses a changed candidates file, and a missing outcome") {
    val r = succeeded(runCandidate("gate-tamper", main, open))
    val part = PipelineTestSupport
      .regularFiles(outputDir(r, CandidateJobNames.Cap).resolve("candidates"))
      .filter(_.getFileName.toString.startsWith("part-"))
      .head
    val bytes = Files.readAllBytes(part)
    bytes(10) = (bytes(10) ^ 1).toByte
    Files.write(part, bytes)
    val tampered = openCandidate(r)
    assertResult(Some(PublicationRefusal.WrongHash), tampered)(tampered.left.toOption.map(_.reason))
    val r2 = succeeded(runCandidate("gate-outcome", main, open))
    Files.move(
      r2.runDir.resolve(CandidatePipeline.RunOutcomeFile),
      r2.runDir.resolve("_outcome-moved-by-spec.json")
    )
    assert(openInRun(r2).isRight, "the in-run check needs no outcome")
    val noOutcome = openCandidate(r2)
    assertResult(Some(PublicationRefusal.OutcomeNotSucceeded))(
      noOutcome.left.toOption.map(_.reason)
    )
  }

  test("the completion record is read strictly: one wrong member refuses the whole record") {
    val text = new String(Files.readAllBytes(committed(run)), StandardCharsets.UTF_8)
    assert(CandidateRunCompletionCodec.parse(text).isDefined)
    val c = CandidateRunCompletionCodec.parse(text).get
    assertResult(Some(c))(CandidateRunCompletionCodec.parse(CandidateRunCompletionCodec.render(c)))
    Vector(
      text.replace("\"rejects\":0", "\"rejects\":1"),
      text.replace("\"identifierRejectedRecords\":0", "\"identifierRejectedRecords\":1"),
      text.replace("\"" + CandidateJobNames.Level1 + "\"", "\"" + CandidateJobNames.Level2 + "\""),
      text.replace(
        "\"blockingPolicyVersion\":\"blocking-key-v1\"",
        "\"blockingPolicyVersion\":\"blocking-key-v2\""
      ),
      text.replace("\"maxKeyBytes\":4096", "\"maxKeyBytes\":0"),
      text.replace("{\"schemaVersion\"", "{\"extra\":1,\"schemaVersion\"")
    ).foreach { bad =>
      assert(bad != text, "the mutation applies")
      assertResult(None, bad)(CandidateRunCompletionCodec.parse(bad))
    }
  }

  test("the outcome reader is strict about its field set and its success") {
    val t = outcomeText(run)
    assert(CandidateGate.readOutcome(t, run.runId, label).isRight)
    assert(
      CandidateGate
        .readOutcome(
          t.replace("\"candidatePublished\":true", "\"candidatePublished\":false"),
          run.runId,
          label
        )
        .isLeft
    )
    assert(
      CandidateGate
        .readOutcome(
          t.replace("\"outcome\":\"SUCCEEDED\"", "\"outcome\":\"FAILED\""),
          run.runId,
          label
        )
        .isLeft
    )
  }
}
