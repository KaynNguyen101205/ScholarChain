package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.{snapshot, utf8}
import IdentifierTestSupport.*

// The upstream gates an identifier run reads through (08 §2 L3, 04 §1): openDblpExtract and
// openSource plus the outcome rule, re-proved here on copies of real SYNTHETIC upstream runs, and
// I-G14: an upstream that did not commit, or whose outcome is not SUCCEEDED, is REFUSED before any
// job. Each tamper works on a copy; the shared upstream runs are never changed.
class IdentifierUpstreamGateSpec extends AnyFunSuite {

  private lazy val dblp = dblpRun(
    "ugate-dblp",
    dblpWork("conf/u/1", Vector("A A" -> None, "B B" -> None), Vector("https://doi.org/10.5555/u1"))
  )

  private lazy val openAlex = sourceRun(
    "ugate-openalex",
    openAlexWork("W1", Some("10.5555/u1"), Vector(("A A", Some("A1"), None)))
  )

  private val fs = PipelineTestSupport.localFileSystem

  private def dblpGate(dir: Path, label: String = snapshot) =
    PublicationGate.openDblpExtract(fs, PipelineTestSupport.hadoopPath(dir), dblp.runId, label)

  private def sourceGate(dir: Path) =
    PublicationGate.openUpstream(
      fs,
      UpstreamRole.SourceNormalize,
      PipelineTestSupport.hadoopPath(dir),
      openAlex.runId,
      snapshot
    )

  private def refusal[A](g: Either[PublicationRefused, A]): PublicationRefusal =
    g.fold(_.reason, a => throw new AssertionError("accepted: " + a))

  private def text(p: Path): String = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  test("a committed DBLP run opens: J01 output, the completion and outcome hashes, the class") {
    val e = PublicationGate
      .openDblpExtractEvidence(
        fs,
        PipelineTestSupport.hadoopPath(dblp.runDir),
        dblp.runId,
        snapshot
      )
      .fold(r => throw new AssertionError(r.toString), identity)
    assertResult(JobNames.Extract)(e.output.completion.job)
    assertResult(
      scholarchain.domain.IdHash.textHash(text(dblp.runDir.resolve("run-completion.json")))
    )(
      e.runCompletionSha256
    )
    assertResult(
      scholarchain.domain.IdHash.textHash(text(dblp.runDir.resolve("run-outcome.json")))
    )(
      e.runOutcomeSha256
    )
    assertResult("SYNTHETIC")(e.evidenceClass)
    assert(dblpGate(dblp.runDir).isRight)
  }

  test("no final run completion: MISSING_RUN_COMPLETION") {
    val copy = copyRun(dblp.runDir, "u-missing")
    Files.move(copy.resolve("run-completion.json"), copy.resolve("run-completion.json.aside"))
    assertResult(PublicationRefusal.MissingRunCompletion)(refusal(dblpGate(copy)))
  }

  test("a run completion that names other jobs, or a changed J07 completion: COMPLETION_MISMATCH") {
    val copy = copyRun(dblp.runDir, "u-jobs")
    val path = copy.resolve("run-completion.json")
    val c = RunCompletionCodec.parse(text(path)).get
    Files.write(
      path,
      utf8(RunCompletionCodec.render(c.copy(jobs = c.jobs.filterNot(_._1 == JobNames.Team))))
    )
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(dblpGate(copy)))
    val other = copyRun(dblp.runDir, "u-team")
    val team = other.resolve(JobNames.Team).resolve("output").resolve("job-completion.json")
    Files.write(team, utf8(text(team) + " "))
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(dblpGate(other)))
  }

  test("another snapshot: WRONG_SNAPSHOT") {
    assertResult(PublicationRefusal.WrongSnapshot)(refusal(dblpGate(dblp.runDir, "other-label")))
  }

  test("an outcome that is missing, not SUCCEEDED, or not strict: OUTCOME_NOT_SUCCEEDED") {
    val missing = copyRun(dblp.runDir, "u-outcome-missing")
    Files.move(missing.resolve("run-outcome.json"), missing.resolve("run-outcome.json.aside"))
    assertResult(PublicationRefusal.OutcomeNotSucceeded)(refusal(dblpGate(missing)))
    val failed = copyRun(dblp.runDir, "u-outcome-failed")
    val f = failed.resolve("run-outcome.json")
    Files.write(f, utf8(text(f).replace("\"outcome\":\"SUCCEEDED\"", "\"outcome\":\"FAILED\"")))
    assertResult(PublicationRefusal.OutcomeNotSucceeded)(refusal(dblpGate(failed)))
    val revocationFailed = copyRun(dblp.runDir, "u-outcome-revocation")
    val rf = revocationFailed.resolve("run-outcome.json")
    Files.write(
      rf,
      utf8(
        text(rf)
          .replace("\"runCompletion\":\"COMMITTED\"", "\"runCompletion\":\"REVOCATION_FAILED\"")
      )
    )
    assertResult(PublicationRefusal.OutcomeNotSucceeded)(refusal(dblpGate(revocationFailed)))
    val extra = copyRun(dblp.runDir, "u-outcome-extra")
    val x = extra.resolve("run-outcome.json")
    Files.write(x, utf8(text(x).replaceFirst("\\{", "{\"extra\":1,")))
    assertResult(PublicationRefusal.OutcomeNotSucceeded)(refusal(dblpGate(extra)))
  }

  test("L3: openDblpExtract does not re-verify the pair files, which openPairs does") {
    val copy = copyRun(dblp.runDir, "u-pairs")
    val part = PipelineTestSupport
      .regularFiles(copy.resolve(JobNames.Pairs).resolve("output").resolve("pairs"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get
    Files.write(part, Files.readAllBytes(part) ++ utf8("x"))
    assert(
      PublicationGate
        .openPairs(fs, PipelineTestSupport.hadoopPath(copy), dblp.runId, snapshot)
        .isLeft
    )
    assert(dblpGate(copy).isRight)
  }

  test("I-G14: a DBLP run that never committed is refused, though open() still reads its J01") {
    val failed = PipelineTestSupport.runDocument(
      "u-uncommitted",
      DblpTestSupport.doc(dblpWork("conf/u/9", Vector("A A" -> None, "B B" -> None), Vector())),
      PipelineTestSupport.testBounds.copy(maxPairsTotal = 0L)
    )
    assertResult(RunOutcome.BoundExceeded, failed.detail)(failed.outcome)
    assertResult(PublicationRefusal.MissingRunCompletion)(
      refusal(
        PublicationGate.openDblpExtract(
          fs,
          PipelineTestSupport.hadoopPath(failed.runDir),
          failed.runId,
          snapshot
        )
      )
    )
    // The retained exposure (05 RR, new): open() reads an uncommitted J01, because J07 needs it.
    assert(
      PublicationGate
        .open(
          fs,
          PipelineTestSupport.hadoopPath(PipelineTestSupport.outputDir(failed, JobNames.Extract)),
          JobNames.Extract,
          failed.runId,
          snapshot
        )
        .isRight
    )
    val r = runIdentifier("u-uncommitted-run", Vector(upstream(failed), upstream(openAlex)))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamRefused))(r.refusal)
    assert(r.detail.contains("MISSING_RUN_COMPLETION"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
  }

  test("I-G14: an upstream whose outcome is not SUCCEEDED is REFUSED, with no job") {
    val copy = copyRun(dblp.runDir, "u-g14")
    val f = copy.resolve("run-outcome.json")
    Files.write(f, utf8(text(f).replace("\"pairsPublished\":true", "\"pairsPublished\":false")))
    val r =
      runIdentifier("u-g14-run", Vector(upstream(dblp).copy(runDir = copy), upstream(openAlex)))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assert(r.detail.contains("OUTCOME_NOT_SUCCEEDED"), r.detail)
    assert(r.jobs.isEmpty)
  }

  test(
    "a source run passes openSource, and the outcome rule refuses it without a SUCCEEDED outcome"
  ) {
    assert(sourceGate(openAlex.runDir).isRight)
    val copy = copyRun(openAlex.runDir, "u-source")
    Files.move(copy.resolve("run-outcome.json"), copy.resolve("run-outcome.json.aside"))
    assert(
      PublicationGate
        .openSource(
          fs,
          PipelineTestSupport.hadoopPath(copy),
          openAlex.runId,
          snapshot,
          scholarchain.domain.SourceType.OpenAlex
        )
        .isRight
    )
    assertResult(PublicationRefusal.OutcomeNotSucceeded)(refusal(sourceGate(copy)))
    val r =
      runIdentifier("u-source-run", Vector(upstream(dblp), upstream(openAlex).copy(runDir = copy)))
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamRefused))(r.refusal)
  }
}
