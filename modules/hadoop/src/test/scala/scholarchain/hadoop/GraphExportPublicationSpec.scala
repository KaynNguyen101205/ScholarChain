package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.apache.hadoop.io.{NullWritable, Text}
import org.apache.hadoop.mapreduce.Reducer

import org.scalatest.funsuite.AnyFunSuite

import GraphExportTestSupport.*
import PipelineTestSupport.{settledRun, Settle}

// Writes real export lines, then fails, so a failed J09 run holds physical part files.
class FailingAfterWriteExportReducer extends GraphExportReducer {
  private var calls = 0

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    super.reduce(key, values, context)
    calls += 1
    if (calls >= 3) throw new IllegalStateException("export reducer failure on purpose")
  }

  // Nothing is flushed or checked, as when a task dies: the part files stay partial.
  override protected def cleanup(
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = ()
}

// J09 publication (12 section 6.2): the commit is the single rename of the staged manifest, and the
// J09 analogs of I-G1 to I-G10, I-G12, I-G14, I-G15 and I-G17 are re-proved with seams and no sleep
// (14 B-9). Consumers before the commit see NOT_PUBLISHED at afterJob, beforeStage and
// beforeFinalSample, and EXPORT_NOT_COMMITTED at afterCommit (19 S-1). I-G11 and the U3-to-commit
// window stay documented only. SYNTHETIC seed-fixture upstreams.
class GraphExportPublicationSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("pub-up")

  private def gateNow(runDir: Path, runId: scholarchain.domain.RunId) = reasonOf(
    open(runDir, runId)
  )

  test("E-G1: a success commits by the rename and accounts for every byte exactly") {
    val limit = 4L * 1024 * 1024
    val seams = GraphExportSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      val size =
        limit - 1024L * 1024L - settledRun(runDir, Settle.ScratchEmpty).walk.regularFileBytes
      Files.write(runDir.resolve("filler.bin"), new Array[Byte](size.toInt))
      ()
    })
    val r = runExportOf("eg1", upstream, seams, testBounds.copy(maxWorkDirBytes = limit))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(GraphExportPipeline.CommittedState)(r.exportRunCompletion)
    assert(r.exportPublished)
    assert(Files.exists(manifestPath(r.runDir)) && !Files.exists(stagedPath(r.runDir)))
    assertResult(Some(sha(manifestPath(r.runDir))))(r.exportManifestSha256)
    val total = settledRun(r.runDir).walk.regularFileBytes
    assert(total <= limit)
    assertResult(total, "the reported peak is the run directory's real final total")(
      r.peakWorkDirBytes
    )
    val outcome = text(outcomePath(r.runDir))
    assert(outcome.contains("\"exportRunCompletion\":\"COMMITTED\""), outcome)
    assert(outcome.contains("\"exportManifestSha256\":\"" + r.exportManifestSha256.get + "\""))
    assert(open(r).isRight)
  }

  test("E-G5: a breach seen by the final sample commits nothing; the staged manifest stays") {
    val limit = 4L * 1024 * 1024
    val seams = GraphExportSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      Files.write(runDir.resolve("filler.bin"), new Array[Byte](limit.toInt))
      ()
    })
    val r = runExportOf("eg5", upstream, seams, testBounds.copy(maxWorkDirBytes = limit))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assertResult(Some(GraphExportBoundKind.MaxWorkDirBytes))(r.boundKind)
    assertResult(GraphExportPipeline.StagedState)(r.exportRunCompletion)
    assert(Files.exists(stagedPath(r.runDir)) && !Files.exists(manifestPath(r.runDir)))
    assertResult(Some(PublicationRefusal.NotPublished))(gateNow(r.runDir, r.runId))
    assert(!r.exportPublished)
  }

  test("consumers before the commit: NOT_PUBLISHED at afterJob, beforeStage, beforeFinalSample") {
    var seen = Vector.empty[(String, Option[PublicationRefusal])]
    val run = allocate()
    def probe(at: String) = (dir: Path) => { seen = seen :+ (at -> gateNow(dir, run)) }
    val seams = GraphExportSeams.production.copy(
      afterJob = probe("afterJob"),
      beforeStage = probe("beforeStage"),
      beforeFinalSample = probe("beforeFinalSample"),
      afterCommit = probe("afterCommit")
    )
    val r = runExport("seams", upstream.runDir, upstream.runId, run = run, seams = seams)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(
      Vector(
        "afterJob" -> Some(PublicationRefusal.NotPublished),
        "beforeStage" -> Some(PublicationRefusal.NotPublished),
        "beforeFinalSample" -> Some(PublicationRefusal.NotPublished),
        // After the rename and before the outcome exists: the outcome rule refuses (I-G17 analog).
        "afterCommit" -> Some(PublicationRefusal.ExportNotCommitted)
      )
    )(seen)
    assert(open(r).isRight, "after the outcome is written the export is published")
  }

  test("E-G3: a post-commit in-run check failure is withdrawn: REVOKED; both consumers refuse") {
    val seams = GraphExportSeams.production.copy(afterCommit = (dir: Path) => {
      val part = exportRoot(dir).resolve(manifestOf(dir).run.files.head.path)
      val bytes = Files.readAllBytes(part)
      bytes(bytes.length - 3) = (bytes(bytes.length - 3) ^ 0x01).toByte
      Files.write(part, bytes)
      ()
    })
    val r = runExportOf("eg3", upstream, seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(GraphExportFailure.ExportCheckRefused))(r.failureReason)
    assertResult(Some(PublicationRefusal.ExportFileMismatch.wire))(r.innerReason)
    assertResult(GraphExportPipeline.RevokedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assert(!Files.exists(manifestPath(r.runDir)) && Files.exists(revokedPath(r.runDir)))
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
    assert(text(outcomePath(r.runDir)).contains("\"exportRunCompletion\":\"REVOKED\""))
  }

  test("E-G4 and E-G17: a revocation that cannot happen is REVOCATION_FAILED and still refused") {
    // The revoked name is occupied, so the rename aside is refused: G2 then refuses.
    val occupied = GraphExportSeams.production.copy(afterCommit = (dir: Path) => {
      Files.write(revokedPath(dir), "occupied".getBytes("UTF-8"))
      val part = exportRoot(dir).resolve(manifestOf(dir).run.files.head.path)
      Files.write(part, Files.readAllBytes(part) ++ "\n".getBytes("UTF-8"))
      ()
    })
    val a = runExportOf("eg4-occupied", upstream, occupied)
    assertResult(GraphExportPipeline.RevocationFailedState)(a.exportRunCompletion)
    assert(a.exportPublished, "a manifest that may still be read is reported as published")
    assertResult(Some(PublicationRefusal.AmbiguousCompletion))(reasonOf(open(a)))
    assertResult(RunOutcome.Failed, a.detail)(a.outcome)
    assertResult(Some(GraphExportFailure.ExportCheckRefused))(a.failureReason)
    assertResult(Some(PublicationRefusal.AmbiguousCompletion.wire))(a.innerReason)
    assert(Files.exists(manifestPath(a.runDir)), "the commit is still in place")
    assert(text(outcomePath(a.runDir)).contains("\"exportRunCompletion\":\"REVOCATION_FAILED\""))
    // With the planted occupant moved out of the export root, G1 to G3 pass and G4 refuses the
    // REVOCATION_FAILED run on its outcome (19 S-1 reachability). A read-only export root cannot
    // stand in for this: the offline wrapper keeps capabilities, so the rename would succeed.
    Files.move(revokedPath(a.runDir), a.runDir.resolve("planted-occupant"))
    assertResult(Some(PublicationRefusal.ExportNotCommitted))(reasonOf(open(a)))
  }

  test("E-G6: a final manifest this run did not commit is reported, and refused") {
    val seams = GraphExportSeams.production.copy(beforeFinalSample = (dir: Path) => {
      copyFile(stagedPath(dir), manifestPath(dir))
    })
    val r = runExportOf("eg6", upstream, seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(GraphExportPipeline.StagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assert(r.detail.contains("did not commit"), r.detail)
    assertResult(Some(PublicationRefusal.AmbiguousCompletion))(reasonOf(open(r)))
  }

  test("E-G7: nothing is deleted or overwritten; the upstream tree is unchanged") {
    val copy = copyUpstream(upstream, "eg7")
    val before = listing(copy)
    val r = runExport("eg7", copy, upstream.runId)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(before)(listing(copy))
  }

  test("E-G8: no non-fatal exception escapes; a throwing seam is FAILED with an outcome") {
    val seams = GraphExportSeams.production.copy(beforeStage = (_: Path) => {
      throw new IllegalStateException("seam failure on purpose")
    })
    val r = runExportOf("eg8", upstream, seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(Files.exists(outcomePath(r.runDir)))
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }

  test("E-G10: a failed job's partial files are refused") {
    val seams = GraphExportSeams.production.copy(customize =
      _.setReducerClass(classOf[FailingAfterWriteExportReducer])
    )
    val r = runExportOf("eg10", upstream, seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }

  test("E-G12: an upstream changed or withdrawn during the run is FAILED UPSTREAM_CHANGED") {
    // Changed at U2, consistently: the J08 completion now differs from what U1 read.
    val changed = copyUpstream(upstream, "eg12-u2")
    val u2 = runExport(
      "eg12-u2",
      changed,
      upstream.runId,
      seams = GraphExportSeams.production.copy(afterJob = (_: Path) => {
        editLines(changed, JobNames.Pairs, PairOutputs.Pairs)(ls => ls :+ ls.head)
        rechain(changed)
      })
    )
    assertResult(RunOutcome.Failed, u2.detail)(u2.outcome)
    assertResult(Some(GraphExportFailure.UpstreamChanged))(u2.failureReason)
    assertResult(GraphExportPipeline.NotStagedState)(u2.exportRunCompletion)
    // Revoked at U3: the gate refuses, and its reason is recorded.
    val revoked = copyUpstream(upstream, "eg12-u3")
    val u3 = runExport(
      "eg12-u3",
      revoked,
      upstream.runId,
      seams = GraphExportSeams.production.copy(beforeStage = (_: Path) => {
        moveAside(revoked.resolve("run-completion.json"))
      })
    )
    assertResult(Some(GraphExportFailure.UpstreamChanged))(u3.failureReason)
    assertResult(Some(PublicationRefusal.MissingRunCompletion.wire))(u3.innerReason)
    assertResult(GraphExportPipeline.NotStagedState)(u3.exportRunCompletion)
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(u3)))
  }

  test("the commit refuses to replace a manifest, and a revoke keeps the bytes aside") {
    val r = runExportOf("commit-revoke", upstream)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(r.runDir)
    val bytes = Files.readAllBytes(manifestPath(r.runDir)).toVector
    Files.write(stagedPath(r.runDir), "{}".getBytes("UTF-8"))
    assertThrows[java.io.IOException](GraphExportPublicationWriter.commit(fs, dir))
    assertResult(bytes)(Files.readAllBytes(manifestPath(r.runDir)).toVector)
    Files.move(stagedPath(r.runDir), r.runDir.resolve("staged-aside"))
    assert(GraphExportPublicationWriter.revoke(fs, dir).isDefined)
    assertResult(bytes)(Files.readAllBytes(revokedPath(r.runDir)).toVector)
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
    assertResult(None)(GraphExportPublicationWriter.revoke(fs, dir))
  }

  test(
    "the run manifest and outcome bind the upstream; the export root holds no stats or rejects"
  ) {
    val r = runExportOf("binding", upstream)
    val m = published(r).manifest
    assertResult(upstream.runId.value)(m.run.upstream.runId.value)
    assertResult(sha(upstream.runDir.resolve("run-completion.json")))(
      m.run.upstream.runCompletionSha256
    )
    assertResult(sha(upstream.runDir.resolve("run-outcome.json")))(m.run.upstream.runOutcomeSha256)
    assertResult(sha(upstream.runDir.resolve("run-manifest.json")))(
      m.run.upstream.runManifestSha256
    )
    assertResult(
      sha(exportRoot(r).resolve("job-completion.json"))
    )(m.run.exportJobCompletionSha256)
    assertResult(PipelineTestSupport.baseCommit)(m.run.producingCommit)
    val names = Files.list(exportRoot(r)).toArray.map(_.toString.split('/').last).toSet
    assert(!names.exists(n => n == "stats" || n == "rejects" || n == "conflicts"), names)
    val manifest = text(r.runDir.resolve("run-manifest.json"))
    assert(manifest.contains("\"schemaVersion\":\"graph-export-run-manifest-v1\""), manifest)
    assert(manifest.contains("\"maxExportBytes\":67108864"), manifest)
  }
}
