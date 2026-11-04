package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.SourceType

import DblpTestSupport.{snapshot, utf8}
import IdentifierTestSupport.*

// The identifier gates (04 §5, 08 §5): I-G9 (no protocol takes another's run), I-G15 (the J03 to
// J04 chain and the line counts are bound), the strict completion schema, and the outcome rule of
// the public gate. Tampers work on copies of a SYNTHETIC identifier run.
class IdentifierGateSpec extends AnyFunSuite {

  private lazy val dblp = dblpRun(
    "gate-dblp",
    dblpWork("conf/g/1", Vector("A A" -> None), Vector("https://doi.org/10.5555/g1"))
  )

  private lazy val openAlex = sourceRun(
    "gate-openalex",
    openAlexWork("W1", Some("10.5555/g1"), Vector(("A A", Some("A1"), None)))
  )

  private lazy val run = runIdentifier("gate", Vector(upstream(dblp), upstream(openAlex)))

  private val fs = PipelineTestSupport.localFileSystem

  private def text(p: Path): String = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  private def copy(name: String): Path = copyRun(run.runDir, name)

  private def gate(dir: Path) =
    PublicationGate
      .openIdentifier(fs, PipelineTestSupport.hadoopPath(dir), run.runId, label)
      .left
      .map(_.reason)

  test("control: the run is accepted, from its own directory and from a copy") {
    assertResult(RunOutcome.Succeeded, run.detail)(run.outcome)
    assert(openIdentifier(run).isRight)
    assert(gate(copy("g-control")).isRight)
  }

  test("I-G9: no other protocol's gate accepts an identifier run, and it accepts none of theirs") {
    val dir = PipelineTestSupport.hadoopPath(run.runDir)
    assertResult(Left(PublicationRefusal.MissingRunCompletion))(
      PublicationGate.openPairs(fs, dir, run.runId, label).left.map(_.reason)
    )
    assertResult(Left(PublicationRefusal.MissingRunCompletion))(
      PublicationGate.openSource(fs, dir, run.runId, label, SourceType.OpenAlex).left.map(_.reason)
    )
    assertResult(Left(PublicationRefusal.MissingRunCompletion))(
      PublicationGate.openDblpExtract(fs, dir, run.runId, label).left.map(_.reason)
    )
    assertResult(Left(PublicationRefusal.MissingRunCompletion))(
      PublicationGate
        .openIdentifier(fs, PipelineTestSupport.hadoopPath(dblp.runDir), dblp.runId, snapshot)
        .left
        .map(_.reason)
    )
    assertResult(Left(PublicationRefusal.MissingRunCompletion))(
      PublicationGate
        .openIdentifier(
          fs,
          PipelineTestSupport.hadoopPath(openAlex.runDir),
          openAlex.runId,
          snapshot
        )
        .left
        .map(_.reason)
    )
    IdentifierJobNames.All.foreach { job =>
      assertResult(Left(PublicationRefusal.IdentifierGateRequired))(
        PublicationGate
          .open(fs, PipelineTestSupport.hadoopPath(outputDir(run, job)), job, run.runId, label)
          .left
          .map(_.reason)
      )
    }
  }

  test("I-G15: a J03 part changed after J04 read it is refused") {
    val c = copy("g15")
    val part = PipelineTestSupport
      .regularFiles(c.resolve(IdentifierJobNames.Index).resolve("output").resolve("observations"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get
    Files.write(part, Files.readAllBytes(part) ++ utf8("x"))
    assertResult(Left(PublicationRefusal.WrongSize))(gate(c))
  }

  test("I-G15: J04 inputs that are not J03's observations are COMPLETION_MISMATCH") {
    val c = copy("g15-inputs")
    val manifest =
      c.resolve(IdentifierJobNames.Join).resolve("output").resolve("job-completion.json")
    val parsed = JobCompletionCodec.parse(text(manifest)).get
    val changed = JobCompletionCodec.render(parsed.copy(inputs = parsed.inputs.drop(1)))
    Files.write(manifest, utf8(changed))
    val completion = c.resolve(IdentifierPublicationLayout.CompletionFile)
    val ic = IdentifierRunCompletionCodec.parse(text(completion)).get
    Files.write(
      completion,
      utf8(
        IdentifierRunCompletionCodec.render(
          ic.copy(jobs = ic.jobs.map {
            case (IdentifierJobNames.Join, _) =>
              IdentifierJobNames.Join -> scholarchain.domain.IdHash.textHash(changed)
            case other => other
          })
        )
      )
    )
    assert(parsed.inputs.nonEmpty)
    assertResult(Left(PublicationRefusal.CompletionMismatch))(gate(c))
  }

  test("a completion whose counts differ from the output is COMPLETION_MISMATCH") {
    val c = copy("g-counts")
    val completion = c.resolve(IdentifierPublicationLayout.CompletionFile)
    val ic = IdentifierRunCompletionCodec.parse(text(completion)).get
    Files.write(
      completion,
      utf8(IdentifierRunCompletionCodec.render(ic.copy(observations = ic.observations + 1)))
    )
    assertResult(Left(PublicationRefusal.CompletionMismatch))(gate(c))
  }

  test("recorded upstream hashes that differ are UPSTREAM_MISMATCH") {
    val c = copy("g-upstream")
    val completion = c.resolve(IdentifierPublicationLayout.CompletionFile)
    val ic = IdentifierRunCompletionCodec.parse(text(completion)).get
    val zero = "sha256:" + "0" * 64
    Files.write(
      completion,
      utf8(
        IdentifierRunCompletionCodec.render(
          ic.copy(upstreams = ic.upstreams.map(_.copy(runOutcomeSha256 = zero)))
        )
      )
    )
    assertResult(Left(PublicationRefusal.UpstreamMismatch))(gate(c))
  }

  test("the completion is read strictly: one invalid member refuses the whole record") {
    val good = text(run.runDir.resolve(IdentifierPublicationLayout.CompletionFile))
    assert(IdentifierRunCompletionCodec.parse(good).isDefined)
    val ic = IdentifierRunCompletionCodec.parse(good).get
    val bad = Vector(
      good.replaceFirst("\\{", "{\"extra\":1,"),
      IdentifierRunCompletionCodec.render(ic.copy(jobs = ic.jobs.reverse)),
      IdentifierRunCompletionCodec.render(ic.copy(emittedPairs = 1L)),
      IdentifierRunCompletionCodec.render(ic.copy(upstreams = ic.upstreams.reverse)),
      IdentifierRunCompletionCodec.render(ic.copy(upstreams = Vector.empty)),
      IdentifierRunCompletionCodec.render(ic.copy(upstreams = ic.upstreams :+ ic.upstreams.head)),
      IdentifierRunCompletionCodec.render(
        ic.copy(upstreams = ic.upstreams.map(_.copy(policyVersion = "dblp-slice-v9")))
      ),
      IdentifierRunCompletionCodec.render(
        ic.copy(upstreams = ic.upstreams.map(_.copy(evidenceClass = "REAL")))
      ),
      IdentifierRunCompletionCodec.render(ic.copy(acceptedRecords = ic.acceptedRecords + 1)),
      IdentifierRunCompletionCodec.render(
        ic.copy(upstreams = ic.upstreams.map(_.copy(runDir = "relative/dir")))
      )
    )
    bad.foreach(t => assertResult(None, t)(IdentifierRunCompletionCodec.parse(t)))
    val c = copy("g-strict")
    Files.write(c.resolve(IdentifierPublicationLayout.CompletionFile), utf8(bad.head))
    assertResult(Left(PublicationRefusal.MalformedRunCompletion))(gate(c))
  }

  test("the public gate reads the identifier outcome strictly") {
    val missing = copy("g-outcome-missing")
    Files.move(missing.resolve("run-outcome.json"), missing.resolve("run-outcome.json.aside"))
    assertResult(Left(PublicationRefusal.OutcomeNotSucceeded))(gate(missing))
    val extra = copy("g-outcome-extra")
    val f = extra.resolve("run-outcome.json")
    Files.write(f, utf8(text(f).replaceFirst("\\{", "{\"extra\":1,")))
    assertResult(Left(PublicationRefusal.OutcomeNotSucceeded))(gate(extra))
    val failed = copy("g-outcome-failed")
    val g = failed.resolve("run-outcome.json")
    Files.write(
      g,
      utf8(text(g).replace("\"identifierPublished\":true", "\"identifierPublished\":false"))
    )
    assertResult(Left(PublicationRefusal.OutcomeNotSucceeded))(gate(failed))
    assertResult(Left(PublicationRefusal.WrongRunId))(
      PublicationGate
        .openIdentifier(fs, PipelineTestSupport.hadoopPath(run.runDir), dblp.runId, label)
        .left
        .map(_.reason)
    )
  }
}
