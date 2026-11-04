package scholarchain.hadoop

import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.utf8
import PipelineTestSupport.regularFiles
import IdentifierTestSupport.*

// The identifier run's finalization (04 §5), re-proved and not assumed from DBLP or J02: I-G1 (a
// success and its exact accounting), I-G2 (refusals before any job) and I-G5 (no commit means the
// gate refuses, and the staged completion stays). The fill happens in the beforeFinalSample seam,
// after the completion is staged and Hadoop's scratch is empty, so the arithmetic holds with no
// race. SYNTHETIC upstreams.
class IdentifierFinalizationSpec extends AnyFunSuite {

  private lazy val dblp = dblpRun(
    "fin-dblp",
    dblpWork("conf/f/1", Vector("A A" -> None), Vector("https://doi.org/10.5555/f1"))
  )

  private lazy val openAlex = sourceRun(
    "fin-openalex",
    openAlexWork("W1", Some("10.5555/f1"), Vector(("A A", Some("A1"), None)))
  )

  private def upstreams = Vector(upstream(dblp), upstream(openAlex))

  private def walk(root: Path): Long =
    Using.resource(Files.walk(root)) {
      _.iterator.asScala.filter(Files.isRegularFile(_)).map(Files.size(_)).sum
    }

  private def settled(runDir: Path): Long = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val until = System.nanoTime + 120L * 1000000000L
    var result = -1L
    while (result < 0L && System.nanoTime < until)
      if (regularFiles(scratch).isEmpty) {
        val first = walk(runDir)
        val second = walk(runDir)
        if (first == second && regularFiles(scratch).isEmpty) result = second
      }
    if (result < 0L) throw new IllegalStateException("the run directory did not settle")
    result
  }

  private val limit = 4L * 1024 * 1024

  private def filledRun(label: String, margin: Long): IdentifierRunResult = {
    val seams = IdentifierSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      val size = limit - margin - settled(runDir)
      Files.write(runDir.resolve("filler.bin"), new Array[Byte](size.toInt))
      ()
    })
    runIdentifier(label, upstreams, testBounds.copy(maxWorkDirBytes = limit), seams)
  }

  test("I-G1: a success commits, passes both gates, and accounts for every byte exactly") {
    val r = filledRun("ig1", 1024L * 1024)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(0)(r.outcome.exitCode)
    assert(r.identifierPublished)
    assertResult(IdentifierPipeline.CommittedState)(r.identifierRunCompletion)
    assert(Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openInRun(r).isRight)
    assert(openIdentifier(r).isRight)
    val total = walk(r.runDir)
    assert(total <= limit)
    assertResult(total, "the reported peak is the run directory's real final total")(
      r.peakWorkDirBytes
    )
    val outcome = outcomeText(r)
    assert(outcome.contains("\"peakWorkDirBytes\":" + total + ","), outcome)
    assert(outcome.contains("\"identifierRunCompletion\":\"COMMITTED\""), outcome)
    assert(outcome.contains("\"evidenceClass\":\"SYNTHETIC\""), outcome)
  }

  test("I-G5: a breach by the staged completion itself is seen by the final sample; no commit") {
    val r = filledRun("ig5-completion", -1L)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("before the commit"), r.detail)
    assertResult(IdentifierPipeline.StagedState)(r.identifierRunCompletion)
    assert(Files.exists(staged(r)) && !Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft && openInRun(r).isLeft)
    assert(!r.identifierPublished)
  }

  test("I-G5: a breach only the outcome file would cause is refused before the commit") {
    val r = filledRun("ig5-outcome", 64L)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("the outcome file's"), r.detail)
    assert(Files.exists(staged(r)) && !Files.exists(committed(r)))
    assert(outcomeText(r).contains("\"identifierRunCompletion\":\"STAGED_NOT_COMMITTED\""))
  }

  test("I-G2: every refusal ends with no job and no staged or final completion") {
    val cases = Vector(
      runIdentifier("ig2-bytes", upstreams, testBounds.copy(maxInputBytes = 1L)),
      runIdentifier("ig2-set", Vector.empty),
      runIdentifier(
        "ig2-gate",
        Vector(upstream(dblp).copy(runId = new scholarchain.domain.RunIdAllocator().allocate()))
      )
    )
    cases.foreach { r =>
      assertResult(RunOutcome.Refused, r.detail)(r.outcome)
      assert(r.jobs.isEmpty)
      assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
      assertResult(IdentifierPipeline.NotStagedState)(r.identifierRunCompletion)
    }
  }

  test("the commit refuses to replace a completion, and a revoke keeps the bytes aside") {
    val r = runIdentifier("commit-revoke", upstreams)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(r.runDir)
    val bytes = Files.readAllBytes(committed(r)).toVector
    Files.write(staged(r), utf8("{}"))
    assertThrows[java.io.IOException](IdentifierPublicationWriter.commit(fs, dir))
    assertResult(bytes)(Files.readAllBytes(committed(r)).toVector)
    assert(IdentifierPublicationWriter.revoke(fs, dir).isDefined)
    assertResult(bytes)(Files.readAllBytes(revoked(r)).toVector)
    assert(openIdentifier(r).isLeft)
    assertResult(None)(IdentifierPublicationWriter.revoke(fs, dir))
  }

  test("the manifest and completion bind each upstream: run, snapshot, hashes, policy, class") {
    val r = runIdentifier("binding", upstreams)
    val c = openIdentifier(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(Vector(UpstreamRole.DblpExtract, UpstreamRole.SourceNormalize))(
      c.upstreams.map(_.role)
    )
    // The DBLP label is the one the pre-scan observed in the upstream, here dblp-slice-v2.
    assertResult(Vector("dblp-slice-v2", "openalex-slice-v1"))(c.upstreams.map(_.policyVersion))
    val written = new String(Files.readAllBytes(r.runDir.resolve("run-manifest.json")), "UTF-8")
    assert(written.contains("\"policyVersion\":\"dblp-slice-v2\""), written)
    assertResult(Vector("SYNTHETIC", "SYNTHETIC"))(c.upstreams.map(_.evidenceClass))
    assertResult(Vector(dblp.runId.value, openAlex.runId.value))(c.upstreams.map(_.runId))
    assertResult(0L)(c.emittedPairs)
    val manifest = new String(Files.readAllBytes(r.runDir.resolve("run-manifest.json")), "UTF-8")
    assert(manifest.contains("\"schemaVersion\":\"identifier-run-manifest-v1\""))
    assert(manifest.contains("\"maxGroupObservations\":1024"))
    assert(manifest.contains("\"output\":\"mentions\""), "the counted J01 mentions are listed")
  }
}
