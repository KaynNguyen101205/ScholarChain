package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, RunIdAllocator, SourceType}

import DblpTestSupport.{doc, inproceedings, snapshot, utf8}
import PipelineTestSupport.{copyTree, freshRoot, hadoopPath, localFileSystem, runDocument}
import SourceTestSupport.*

// PublicationGate.openSource (04 §5, 08 §6): every refusal, the names it never reads, the open()
// guard, and the cross-protocol checks (G9). Each tamper works on a copy of one published run.
class SourceGateSpec extends AnyFunSuite {

  private lazy val published: SourceRunResult = {
    val r = runBytes("gate-base", jsonl(work("W1"), work("W2"), "[1]"))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  private def copy(label: String): Path = {
    val target = freshRoot("gate-" + label).resolve("run")
    copyTree(published.runDir, target)
    target
  }

  private def gate(
      runDir: Path,
      source: SourceType = SourceType.OpenAlex,
      run: scholarchain.domain.RunId = null,
      label: String = snapshot
  ) =
    PublicationGate.openSource(
      localFileSystem,
      hadoopPath(runDir),
      if (run == null) published.runId else run,
      label,
      source
    )

  private def refusal(
      runDir: Path,
      source: SourceType = SourceType.OpenAlex,
      run: scholarchain.domain.RunId = null,
      label: String = snapshot
  ): PublicationRefusal =
    gate(runDir, source, run, label) match {
      case Left(refused) => refused.reason
      case Right(_)      => fail("the gate accepted the run")
    }

  private def completion(runDir: Path): Path =
    runDir.resolve(SourcePublicationLayout.CompletionFile)

  private def jobOutput(runDir: Path): Path =
    runDir.resolve(SourceJobNames.Normalize).resolve(PublicationLayout.OutputDirName)

  private def rewrite(path: Path)(change: String => String): Unit = {
    val text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)
    val changed = change(text)
    assert(changed != text, "the tamper changed nothing")
    Files.write(path, changed.getBytes(StandardCharsets.UTF_8))
  }

  private def parsedCompletion(runDir: Path): SourceRunCompletion =
    SourceRunCompletionCodec
      .parse(new String(Files.readAllBytes(completion(runDir)), StandardCharsets.UTF_8))
      .get

  private def writeCompletion(runDir: Path, value: SourceRunCompletion): Unit =
    Files.write(
      completion(runDir),
      SourceRunCompletionCodec.render(value).getBytes(StandardCharsets.UTF_8)
    )

  test("an untouched copy passes, and lists its files by named output") {
    val dir = copy("untouched")
    val output = gate(dir).toOption.get
    assertResult(SourceJobNames.Normalize)(output.completion.job)
    assert(output.paths(SourceOutputs.Works).nonEmpty)
    assert(output.paths(SourceOutputs.Rejects).nonEmpty)
  }

  test("refused: a source other than OPENALEX or CROSSREF, before any read") {
    assertResult(PublicationRefusal.WrongSource)(
      refusal(copy("opencitations"), SourceType.OpenCitations)
    )
    assertResult(PublicationRefusal.WrongSource)(
      refusal(freshRoot("no-such-run"), SourceType.OpenCitations)
    )
  }

  test("refused: no completion at the final name; staged and revoked names are never read") {
    val staged = copy("staged")
    Files.move(completion(staged), staged.resolve(SourcePublicationLayout.StagedFile))
    assertResult(PublicationRefusal.MissingRunCompletion)(refusal(staged))
    val revoked = copy("revoked")
    Files.move(completion(revoked), revoked.resolve(SourcePublicationLayout.RevokedFile))
    assertResult(PublicationRefusal.MissingRunCompletion)(refusal(revoked))
  }

  test("refused: a malformed completion, a wrong run, snapshot, source or job") {
    val malformed = copy("malformed")
    rewrite(completion(malformed))(_.replace("\"inputRecords\":3", "\"inputRecords\":4"))
    assertResult(PublicationRefusal.MalformedRunCompletion)(refusal(malformed))
    val dir = copy("names")
    assertResult(PublicationRefusal.WrongRunId)(refusal(dir, run = new RunIdAllocator().allocate()))
    assertResult(PublicationRefusal.WrongSnapshot)(refusal(dir, label = "other-label"))
    val source = copy("source")
    writeCompletion(source, parsedCompletion(source).copy(source = "CROSSREF"))
    assertResult(PublicationRefusal.WrongSource)(refusal(source))
    val job = copy("job")
    writeCompletion(job, parsedCompletion(job).copy(job = JobNames.Extract))
    assertResult(PublicationRefusal.WrongJob)(refusal(job))
  }

  test("refused: every rule of openJob still applies to J02 output") {
    val success = copy("success")
    Files.delete(jobOutput(success).resolve(PublicationLayout.SuccessMarker))
    assertResult(PublicationRefusal.MissingSuccess)(refusal(success))
    val extra = copy("extra")
    Files.write(jobOutput(extra).resolve("works").resolve("part-r-99999"), utf8("x\n"))
    assertResult(PublicationRefusal.UnlistedFile)(refusal(extra))
    val hash = copy("hash")
    val part = PipelineTestSupport
      .regularFiles(jobOutput(hash).resolve("works"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get
    val bytes = Files.readAllBytes(part)
    bytes(0) = (bytes(0) ^ 1).toByte
    Files.write(part, bytes)
    assertResult(PublicationRefusal.WrongHash)(refusal(hash))
    val manifest = copy("manifest")
    rewrite(jobOutput(manifest).resolve(PublicationLayout.JobCompletionFile))(
      _.replace("job-completion-v1", "job-completion-v2")
    )
    assertResult(PublicationRefusal.MalformedManifest)(refusal(manifest))
  }

  test("refused: a completion that names another job completion") {
    val dir = copy("mismatch")
    writeCompletion(dir, parsedCompletion(dir).copy(completionSha256 = "sha256:" + "0" * 64))
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(dir))
  }

  test("refused: a consistent tamper of the record counts is caught by the rejects line count") {
    val dir = copy("counts")
    val c = parsedCompletion(dir)
    writeCompletion(
      dir,
      c.copy(inputRecords = c.inputRecords + 1, rejectedRecords = c.rejectedRecords + 1)
    )
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(dir))
  }

  test("refused: a job completion that names more than one input, with a matching hash") {
    val dir = copy("inputs")
    val manifestPath = jobOutput(dir).resolve(PublicationLayout.JobCompletionFile)
    val parsed = JobCompletionCodec
      .parse(new String(Files.readAllBytes(manifestPath), StandardCharsets.UTF_8))
      .get
    val doubled =
      parsed.copy(inputs = parsed.inputs ++ parsed.inputs.map(i => i.copy(path = i.path + ".2")))
    val text = JobCompletionCodec.render(doubled)
    Files.write(manifestPath, text.getBytes(StandardCharsets.UTF_8))
    writeCompletion(dir, parsedCompletion(dir).copy(completionSha256 = IdHash.textHash(text)))
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(dir))
  }

  test("open() refuses J02 output: a source run is read only through openSource") {
    val refused = PublicationGate.open(
      localFileSystem,
      hadoopPath(jobOutput(published.runDir)),
      SourceJobNames.Normalize,
      published.runId,
      snapshot
    )
    assertResult(Some(PublicationRefusal.SourceGateRequired))(refused.left.toOption.map(_.reason))
  }

  test("G9: openPairs refuses a source run, and openSource refuses a DBLP run") {
    assertResult(Some(PublicationRefusal.MissingRunCompletion))(
      PublicationGate
        .openPairs(localFileSystem, hadoopPath(published.runDir), published.runId, snapshot)
        .left
        .toOption
        .map(_.reason)
    )
    val dblp =
      runDocument("gate-dblp", doc(inproceedings("g/1", "<author>A</author><title>T</title>")))
    assertResult(RunOutcome.Succeeded, dblp.detail)(dblp.outcome)
    assertResult(PublicationRefusal.MissingRunCompletion)(refusal(dblp.runDir, run = dblp.runId))
  }
}
