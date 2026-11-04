package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardOpenOption}

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{RunId, RunIdAllocator}

import DblpTestSupport.*
import PipelineTestSupport.*

// Publication semantics. One real published run is copied for each test, then changed.
class PublicationGateSpec extends AnyFunSuite {

  private lazy val published: PipelineResult = {
    val root = freshRoot("gate-source")
    val result = DblpPipeline.run(params(root, repositoryRoot.resolve(fixture)))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    result
  }

  private def copy(label: String): Path = {
    val target = freshRoot("gate-" + label)
    Files.createDirectories(target.getParent)
    copyTree(published.runDir, target)
    target
  }

  private def outputOf(run: Path, job: String): Path =
    run.resolve(job).resolve(PublicationLayout.OutputDirName)

  private def open(
      run: Path,
      job: String = JobNames.Extract,
      runId: RunId = published.runId,
      label: String = snapshot
  ) =
    PublicationGate.open(
      localFileSystem,
      hadoopPath(outputOf(run, job)),
      job,
      runId,
      label
    )

  private def openPairs(run: Path, runId: RunId = published.runId, label: String = snapshot) =
    PublicationGate.openPairs(localFileSystem, hadoopPath(run), runId, label)

  private def assertRefused[A](
      result: Either[PublicationRefused, A],
      reason: PublicationRefusal
  ): Unit =
    result match {
      case Left(PublicationRefused(found, _)) => assertResult(reason)(found)
      case Right(value)                       => fail("the gate opened: " + value)
    }

  private def firstPart(run: Path, job: String = JobNames.Extract): Path =
    regularFiles(outputOf(run, job))
      .filter(_.getFileName.toString.startsWith("part-"))
      .minBy(_.toString)

  test("an untouched copy passes, for each job and for pairs") {
    val run = copy("clean")
    Vector(JobNames.Extract, JobNames.Team, JobNames.Pairs).foreach { job =>
      assert(open(run, job).isRight, job)
    }
    assert(openPairs(run).isRight)
  }

  test("a published output lists its files by named output") {
    val output = open(copy("listing")).toOption.get
    // dblp-slice-v2 accepts the fixture's two articles, so it has no rejects part.
    assertResult(0)(output.paths(ExtractOutputs.Rejects).size)
    assert(output.paths(ExtractOutputs.Works).forall(_.toString.contains("/works/part-r-")))
    assertResult(Vector.empty)(output.paths(ExtractOutputs.Conflicts))
  }

  test("refused: a missing _SUCCESS") {
    val run = copy("no-success")
    Files.delete(outputOf(run, JobNames.Extract).resolve(PublicationLayout.SuccessMarker))
    assertRefused(open(run), PublicationRefusal.MissingSuccess)
  }

  test("refused: a missing manifest") {
    val run = copy("no-manifest")
    Files.delete(outputOf(run, JobNames.Extract).resolve(PublicationLayout.JobCompletionFile))
    assertRefused(open(run), PublicationRefusal.MissingManifest)
  }

  test("refused: an unreadable manifest") {
    val run = copy("bad-manifest")
    Files.write(
      outputOf(run, JobNames.Extract).resolve(PublicationLayout.JobCompletionFile),
      utf8("{not json")
    )
    assertRefused(open(run), PublicationRefusal.MalformedManifest)
  }

  test("refused: a truncated part") {
    val run = copy("truncated")
    val part = firstPart(run)
    val bytes = Files.readAllBytes(part)
    Files.write(part, bytes.take(bytes.length - 1))
    assertRefused(open(run), PublicationRefusal.WrongSize)
  }

  test("refused: an extra part") {
    val run = copy("extra")
    val part = firstPart(run)
    Files.copy(part, part.resolveSibling("part-r-00099"))
    assertRefused(open(run), PublicationRefusal.UnlistedFile)
  }

  test("refused: an extra file of any name, because nothing unlisted is trusted") {
    val run = copy("extra-any")
    Files.write(outputOf(run, JobNames.Extract).resolve("notes.txt"), utf8("x"))
    assertRefused(open(run), PublicationRefusal.UnlistedFile)
  }

  test("refused: a wrong hash, with the size unchanged") {
    val run = copy("hash")
    val part = firstPart(run)
    val bytes = Files.readAllBytes(part)
    bytes(0) = (bytes(0) ^ 1).toByte
    Files.write(part, bytes)
    assertRefused(open(run), PublicationRefusal.WrongHash)
  }

  test("refused: a missing listed file") {
    val run = copy("missing-part")
    Files.delete(firstPart(run))
    assertRefused(open(run), PublicationRefusal.MissingFile)
  }

  test("refused: a wrong run ID") {
    assertRefused(
      open(copy("run-id"), runId = new RunIdAllocator().allocate()),
      PublicationRefusal.WrongRunId
    )
  }

  test("refused: a wrong snapshot and a wrong job") {
    val run = copy("snapshot")
    assertRefused(open(run, label = "other"), PublicationRefusal.WrongSnapshot)
    val moved = PublicationGate.open(
      localFileSystem,
      hadoopPath(outputOf(run, JobNames.Extract)),
      JobNames.Team,
      published.runId,
      snapshot
    )
    assertRefused(moved, PublicationRefusal.WrongJob)
  }

  test("refused: pairs with no run completion, though every job's own output is complete") {
    val run = copy("no-run-completion")
    Files.delete(run.resolve(PublicationLayout.RunCompletionFile))
    // J08's own files are complete, which only the package-private job check can see.
    assert(
      PublicationGate
        .openJob(
          localFileSystem,
          hadoopPath(outputOf(run, JobNames.Pairs)),
          JobNames.Pairs,
          published.runId,
          snapshot
        )
        .isRight
    )
    // No public entry point accepts those pairs: J08 published, run not finalized.
    assertRefused(open(run, JobNames.Pairs), PublicationRefusal.MissingRunCompletion)
    assertRefused(openPairs(run), PublicationRefusal.MissingRunCompletion)
  }

  test("refused: J08 output whose job completion is consistent but not the one the run named") {
    val run = copy("j08-rewritten")
    val output = outputOf(run, JobNames.Pairs)
    val part = firstPart(run, JobNames.Pairs)
    Files.write(part, utf8("x"), StandardOpenOption.APPEND)
    val fs = localFileSystem
    val manifest = output.resolve(PublicationLayout.JobCompletionFile)
    val old = JobCompletionCodec
      .parse(new String(Files.readAllBytes(manifest), StandardCharsets.UTF_8))
      .get
    Files.delete(manifest)
    PublicationWriter.writeJobCompletion(
      fs,
      hadoopPath(output),
      JobNames.Pairs,
      published.runId,
      snapshot,
      old.inputs
    )
    assert(
      PublicationGate
        .openJob(fs, hadoopPath(output), JobNames.Pairs, published.runId, snapshot)
        .isRight,
      "the rewritten J08 completion is consistent on its own"
    )
    assertRefused(open(run, JobNames.Pairs), PublicationRefusal.CompletionMismatch)
    assertRefused(openPairs(run), PublicationRefusal.CompletionMismatch)
  }

  test("refused: J08 output asked for outside a run directory's layout") {
    val run = copy("j08-moved")
    val moved = run.resolve("elsewhere").resolve(PublicationLayout.OutputDirName)
    Files.createDirectories(moved.getParent)
    Files.move(outputOf(run, JobNames.Pairs), moved)
    assertRefused(
      PublicationGate
        .open(localFileSystem, hadoopPath(moved), JobNames.Pairs, published.runId, snapshot),
      PublicationRefusal.NotInRunLayout
    )
  }

  test("refused: an unreadable run completion, a wrong run ID, and a wrong snapshot") {
    val run = copy("bad-run-completion")
    assertRefused(
      openPairs(run, runId = new RunIdAllocator().allocate()),
      PublicationRefusal.WrongRunId
    )
    assertRefused(openPairs(run, label = "other"), PublicationRefusal.WrongSnapshot)
    Files.write(run.resolve(PublicationLayout.RunCompletionFile), utf8("[]"))
    assertRefused(openPairs(run), PublicationRefusal.MalformedRunCompletion)
  }

  test("refused: a run completion that names different job manifests") {
    val run = copy("mismatch")
    val manifest = outputOf(run, JobNames.Team).resolve(PublicationLayout.JobCompletionFile)
    Files.write(manifest, utf8(" "), StandardOpenOption.APPEND)
    assertRefused(openPairs(run), PublicationRefusal.CompletionMismatch)
  }

  test("refused: a tampered pair part is refused by the pair gate too") {
    val run = copy("pair-part")
    val part = firstPart(run, JobNames.Pairs)
    Files.write(part, utf8("x"), StandardOpenOption.APPEND)
    assertRefused(openPairs(run), PublicationRefusal.WrongSize)
  }

  private def fiveAuthorInput(root: Path): Path =
    writeInput(
      root,
      "input.xml",
      utf8(
        doc(
          inproceedings(
            "a/1",
            (0 until 5).map(i => s"<author>A$i</author>").mkString + "<title>T</title>"
          )
        )
      )
    )

  private def pairParts(result: PipelineResult): Vector[Path] =
    regularFiles(result.runDir.resolve(JobNames.Pairs))
      .filter(_.toString.contains("pairs"))
      .filter(_.getFileName.toString.startsWith("part-"))

  // Observed, not assumed: when a J08 task fails, Hadoop's committer aborts the job and removes its
  // _temporary tree, so no partial part file remains here. Nothing in this module deleted it. The
  // test asserts only what must hold either way: nothing is published.
  test("a J08 task failure leaves nothing that the gate accepts") {
    val root = freshRoot("gate-task-failed")
    val seams = PipelineSeams.production.copy(customize =
      (name, job) =>
        if (name == JobNames.Pairs) {
          job.setNumReduceTasks(1)
          job.setReducerClass(classOf[FailingAfterWritePairReducer])
        }
    )
    val result = DblpPipeline.run(params(root, fiveAuthorInput(root)), seams)
    assertResult(RunOutcome.Failed, result.detail)(result.outcome)
    assert(!result.pairsPublished)
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
    assertRefused(
      PublicationGate.openPairs(localFileSystem, hadoopPath(result.runDir), result.runId, snapshot),
      PublicationRefusal.MissingRunCompletion
    )
    // The public gate applies the run-level rule to J08 output first.
    assertRefused(
      PublicationGate.open(
        localFileSystem,
        hadoopPath(outputDir(result, JobNames.Pairs)),
        JobNames.Pairs,
        result.runId,
        snapshot
      ),
      PublicationRefusal.MissingRunCompletion
    )
    // And the job's own rules refuse it too, for their own reason.
    assertRefused(
      PublicationGate.openJob(
        localFileSystem,
        hadoopPath(outputDir(result, JobNames.Pairs)),
        JobNames.Pairs,
        result.runId,
        snapshot
      ),
      PublicationRefusal.MissingSuccess
    )
  }

  // J08 really succeeds and leaves complete part files and _SUCCESS. The run then fails at the
  // driver's own check, because the control reports one pair fewer than the budget. That is a
  // failed run with physical pair files, and none of them may be accepted.
  test("a failed run keeps its physical pair files, and the gate refuses them") {
    val root = freshRoot("gate-failed")
    val seams = PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def counters: Map[String, Map[String, Long]] = {
            val real = super.counters
            if (job.getJobName != JobNames.Pairs) real
            else {
              val group = real.getOrElse(DblpCounters.IngestGroup, Map.empty)
              val emitted = group.getOrElse(DblpCounters.EmittedPair.name, 0L)
              real.updated(
                DblpCounters.IngestGroup,
                group.updated(DblpCounters.EmittedPair.name, emitted - 1L)
              )
            }
          }
        }
    )
    val result = DblpPipeline.run(params(root, fiveAuthorInput(root)), seams)
    assertResult(RunOutcome.Failed, result.detail)(result.outcome)
    assert(result.detail.contains("EMITTED_PAIR"), result.detail)
    assert(!result.pairsPublished)
    val parts = pairParts(result)
    assert(parts.nonEmpty, "this failed run holds physical pair files")
    val pairLines = parts.map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8))
    assertResult(10)(pairLines.mkString.linesIterator.size)
    assert(Files.exists(outputDir(result, JobNames.Pairs).resolve(PublicationLayout.SuccessMarker)))
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
    assertRefused(
      PublicationGate.openPairs(localFileSystem, hadoopPath(result.runDir), result.runId, snapshot),
      PublicationRefusal.MissingRunCompletion
    )
    // The public gate applies the run-level rule to J08 output first.
    assertRefused(
      PublicationGate.open(
        localFileSystem,
        hadoopPath(outputDir(result, JobNames.Pairs)),
        JobNames.Pairs,
        result.runId,
        snapshot
      ),
      PublicationRefusal.MissingRunCompletion
    )
    // And the job's own rules refuse it too, for their own reason.
    assertRefused(
      PublicationGate.openJob(
        localFileSystem,
        hadoopPath(outputDir(result, JobNames.Pairs)),
        JobNames.Pairs,
        result.runId,
        snapshot
      ),
      PublicationRefusal.MissingManifest
    )
    assert(parts.forall(Files.exists(_)), "nothing was deleted")
  }

  test("a completion file cannot replace an earlier one") {
    val run = copy("no-replace")
    val fs = localFileSystem
    assertThrows[java.io.IOException](
      PublicationWriter.finalizeRun(
        fs,
        hadoopPath(run),
        published.runId,
        snapshot,
        Vector.empty,
        0L,
        0L
      )
    )
  }

  test("a job completion renders and reads back") {
    val completion = JobCompletion(
      "job",
      published.runId.value,
      "snap",
      Vector(InputDigest("in", 3L, "sha256:" + "a" * 64)),
      Vector(PublishedFile("works/part-r-00000", 7L, "sha256:" + "b" * 64))
    )
    assertResult(Some(completion))(JobCompletionCodec.parse(JobCompletionCodec.render(completion)))
    assertResult(None)(JobCompletionCodec.parse("{}"))
    assertResult(None)(JobCompletionCodec.parse("""{"schemaVersion":"other"}"""))
  }
}
