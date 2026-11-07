package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// Independent versions of the source run's final-state guarantees G1, G3 to G8 and G10 (04 §5 as
// frozen by 08 §6; JOBS.md J02 "Final-state guarantee"). Every fault is placed at an exact
// protocol step through SourceSeams or a wrapped JobControl, never by timing, and no test sleeps.
// Every input is synthetic. Owner of any failure: hadoop-engineer.
class SourceWithdrawalAdversarialSpec extends AnyFunSuite {

  private val Final = "source-run-completion.json"
  private val Staged = "_source-run-completion.json.tmp"
  private val Revoked = "_source-run-completion.json.revoked"

  private def input: Array[Byte] = utf8(work(7600000001L) + "\n" + work(7600000002L) + "\n")

  private def runWith(
      label: String,
      seams: SourceSeams,
      bounds: SourceBounds = SourceBounds.design
  ): SRun =
    runBytes(label, input, bounds = bounds, seams = seams)

  private def seams(
      beforeFinalSample: Path => Unit = _ => (),
      afterCommit: Path => Unit = _ => (),
      control: org.apache.hadoop.mapreduce.Job => JobControl = new HadoopJobControl(_),
      customize: (String, org.apache.hadoop.mapreduce.Job) => Unit = (_, _) => ()
  ): SourceSeams = SourceSeams(control, customize, beforeFinalSample, afterCommit)

  private def gateRefuses(run: SRun): Boolean = openSource(run).isLeft

  private def outcomeFile(run: SRun): Map[String, scholarchain.domain.WireValue] =
    jsonObject(fileText(run.runDir.resolve("run-outcome.json")))

  private def writeBlocker(dir: Path): Unit = {
    Files.createDirectories(dir)
    Files.write(dir.resolve("blocker"), utf8("x"))
  }

  test("G1: SUCCEEDED means committed, gate passes, and the outcome text is counted") {
    val r = runWith("j02-g1", SourceSeams.production)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult("COMMITTED")(r.result.sourceRunCompletion)
    assertResult(true)(r.result.sourcePublished)
    assert(!gateRefuses(r))
    val o = outcomeFile(r)
    assertResult(Some("SUCCEEDED"))(str(o, "outcome"))
    assertResult(Some(true))(o.get("sourcePublished").collect {
      case scholarchain.domain.WireValue.WBool(b) => b
    })
    // The reported peak covers the run directory's real final total, outcome bytes included, and
    // the outcome file reports the same peak. (A peak is a maximum over the run; transient job
    // files make it larger than the final total, so equality is not the reading taken here.)
    // Each size is the one the walk read, so a file that the local runner deletes under the run's
    // hadoop-tmp during the walk is counted at this site and adds nothing (4J-0 G-3).
    val total = VanishTolerance
      .walkTolerant(r.runDir, VanishTolerance.vanishableRootOf(r.runDir))
      .regularFileSizes
      .map(_._2)
      .sum
    assert(r.result.peakWorkDirBytes >= total, s"peak ${r.result.peakWorkDirBytes} < total $total")
    assertResult(Some(r.result.peakWorkDirBytes))(num(o, "peakWorkDirBytes"))
    measure(s"j02 G1 peak ${r.result.peakWorkDirBytes} final total $total")
    assert(!Files.exists(r.runDir.resolve(Staged)) && !Files.exists(r.runDir.resolve(Revoked)))
  }

  test(
    "G3: a gate refusal after the commit is FAILED and REVOKED; the revoked bytes are the committed ones"
  ) {
    var committed: Array[Byte] = Array.emptyByteArray
    val r = runWith(
      "j02-g3-gate",
      seams(afterCommit = dir => {
        committed = Files.readAllBytes(dir.resolve(Final))
        val part = regularFiles(dir.resolve(Job).resolve("output").resolve("works"))
          .find(_.getFileName.toString.startsWith("part-"))
          .get
        Files.move(
          part,
          Files.createDirectories(dir.getParent.getParent.resolve("aside")).resolve("part")
        )
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(!Files.exists(r.runDir.resolve(Final)))
    assert(
      java.util.Arrays.equals(committed, Files.readAllBytes(r.runDir.resolve(Revoked))),
      "G7: bytes changed"
    )
    assert(gateRefuses(r))
    assertResult(Some("FAILED"))(str(outcomeFile(r), "outcome"))
  }

  test("G3: an exception thrown after the commit is FAILED and REVOKED") {
    val r = runWith(
      "j02-g3-throw",
      seams(afterCommit = _ => throw new RuntimeException("adv after commit"))
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(gateRefuses(r))
  }

  test("G3: an outcome file that cannot be written after the commit is FAILED and REVOKED") {
    val r = runWith(
      "j02-g3-outcome",
      seams(afterCommit = dir => writeBlocker(dir.resolve("run-outcome.json")))
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(gateRefuses(r))
    assert(r.result.detail.contains("run-outcome.json"), r.describe)
  }

  test("G3: a work-directory breach after the commit is BOUND_EXCEEDED and REVOKED") {
    val limit = 24L * 1024 * 1024
    val r = runWith(
      "j02-g3-breach",
      seams(afterCommit =
        dir => Files.write(dir.resolve("adv-filler.bin"), new Array[Byte]((limit + 1).toInt))
      ),
      SourceBounds.design.copy(maxWorkDirBytes = limit)
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult("REVOKED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(gateRefuses(r))
  }

  test(
    "G4: when revocation is impossible the result is REVOCATION_FAILED, published, exit 3, and true"
  ) {
    val r = runWith(
      "j02-g4",
      seams(afterCommit = dir => {
        writeBlocker(dir.resolve(Revoked))
        throw new RuntimeException("adv after commit")
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(3)(r.outcome.exitCode)
    assertResult("REVOCATION_FAILED")(r.result.sourceRunCompletion)
    assertResult(true)(r.result.sourcePublished)
    assert(Files.exists(r.runDir.resolve(Final)))
    // Truthful: the gate still accepts the committed run.
    assert(!gateRefuses(r), openSource(r))
    assert(r.result.detail.contains("revocation failed"), r.describe)
  }

  test(
    "G5 and G7: a breach before the commit keeps the staged file, commits nothing, and the gate refuses"
  ) {
    val limit = 24L * 1024 * 1024
    var stagedBytes: Array[Byte] = Array.emptyByteArray
    val r = runWith(
      "j02-g5",
      seams(beforeFinalSample = dir => {
        stagedBytes = Files.readAllBytes(dir.resolve(Staged))
        Files.write(dir.resolve("adv-filler.bin"), new Array[Byte]((limit + 1).toInt))
      }),
      SourceBounds.design.copy(maxWorkDirBytes = limit)
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult("STAGED_NOT_COMMITTED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(!Files.exists(r.runDir.resolve(Final)))
    assert(java.util.Arrays.equals(stagedBytes, Files.readAllBytes(r.runDir.resolve(Staged))))
    assertResult(Some("MISSING_RUN_COMPLETION"))(openSource(r).left.toOption.map(_.reason.wire))
  }

  test(
    "G6: a valid foreign completion at the final name is reported with the gate's answer, accepted"
  ) {
    var foreign: Array[Byte] = Array.emptyByteArray
    val r = runWith(
      "j02-g6-valid",
      seams(beforeFinalSample = dir => {
        foreign = Files.readAllBytes(dir.resolve(Staged))
        Files.write(dir.resolve(Final), foreign)
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult("STAGED_NOT_COMMITTED")(r.result.sourceRunCompletion)
    assertResult(true)(r.result.sourcePublished)
    assert(r.result.detail.contains("did not commit"), r.describe)
    assert(!gateRefuses(r))
    assert(
      java.util.Arrays.equals(foreign, Files.readAllBytes(r.runDir.resolve(Final))),
      "G7: foreign file replaced"
    )
  }

  test("G6: an invalid foreign completion at the final name is reported, and the gate refuses") {
    val r = runWith(
      "j02-g6-invalid",
      seams(beforeFinalSample = dir => Files.write(dir.resolve(Final), utf8("{}")))
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult(false)(r.result.sourcePublished)
    assert(r.result.detail.contains("did not commit"), r.describe)
    assertResult(Some("MALFORMED_RUN_COMPLETION"))(openSource(r).left.toOption.map(_.reason.wire))
    assertResult("{}")(fileText(r.runDir.resolve(Final)))
  }

  test("G8: a throwing JobControl method never escapes run; the run is FAILED and not committed") {
    Vector("succeeded", "counters", "jobId", "finalState").foreach { method =>
      val r = runWith(
        "j02-g8-" + method,
        seams(control = job => new AdvThrowingControl(new HadoopJobControl(job), method))
      )
      assertResult(RunOutcome.Failed, method + " " + r.describe)(r.outcome)
      assertResult(false, method)(r.result.sourcePublished)
      assert(r.result.sourceRunCompletion != "COMMITTED", method)
      assert(!Files.exists(r.runDir.resolve(Final)), method)
      assert(gateRefuses(r), method)
    }
  }

  test("G10: partial physical files of a failed J02 task are refused by every gate") {
    val bytes = utf8(work(7600000101L) + "\n" + "{\"fail\":true}\n")
    val r = runBytes(
      "j02-g10",
      bytes,
      seams = seams(customize = (_, job) => job.setMapperClass(classOf[AdvLateFailingSourceMapper]))
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("NOT_STAGED")(r.result.sourceRunCompletion)
    assertResult(false)(r.result.sourcePublished)
    assert(!Files.exists(r.runDir.resolve(Final)) && !Files.exists(r.runDir.resolve(Staged)))
    assert(!Files.exists(r.outputDir.resolve("_SUCCESS")))
    assertResult(Some("MISSING_RUN_COMPLETION"))(openSource(r).left.toOption.map(_.reason.wire))
    val viaOpen = PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(r.runDir), Job),
      Job,
      r.runId,
      r.snapshot
    )
    assertResult(Some("SOURCE_GATE_REQUIRED"))(viaOpen.left.toOption.map(_.reason.wire))
    val f = AdvFailing.check(r)
    measure("j02 G10 physical files after task failure: " + f)
  }

  test("G2: a refused run writes no staged or final completion") {
    val r = runBytes("j02-g2", Array.emptyByteArray)
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult("NOT_STAGED")(r.result.sourceRunCompletion)
    assert(!Files.exists(r.runDir.resolve(Final)) && !Files.exists(r.runDir.resolve(Staged)))
    val failing = runBytes(
      "j02-g10-early",
      input,
      seams = seams(customize = (_, job) => job.setMapperClass(classOf[AdvFailingSourceMapper]))
    )
    assertResult(RunOutcome.Failed, failing.describe)(failing.outcome)
    assert(gateRefuses(failing))
  }
}

private object AdvFailing {
  def check(r: SourceAdversarialSupport.SRun): Int =
    SourceAdversarialSupport.regularFiles(r.outputDir).size
}
