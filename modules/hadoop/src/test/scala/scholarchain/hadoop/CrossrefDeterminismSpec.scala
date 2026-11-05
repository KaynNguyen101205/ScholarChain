package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CrossrefTestSupport.*

// The repeatability classes of a CROSSREF J02 run (JOBS.md J02 Determinism, phase-4g/16 §9 "Crossref
// runs"), on the tracked part-01 file (OBSERVED input):
//   - C1: the same input and RunId give byte-identical part files and completions;
//   - C2: any split size gives byte-identical part files;
//   - C3: reducer counts 1, 2 and 4 give the same multiset of lines in every output (R=1, R=2);
//   - C4: another RunId gives the same output once the RunId is masked as `<RUN_ID>`.
class CrossrefDeterminismSpec extends AnyFunSuite {

  private val fixed = new RunIdAllocator().allocate()

  private lazy val base: SourceRunResult = succeeded(runSample("det-base", run = fixed))

  private def text(p: Path): Vector[Byte] = Files.readAllBytes(p).toVector

  private def completions(r: SourceRunResult): (Vector[Byte], Vector[Byte]) =
    (
      text(SourceTestSupport.outputDir(r).resolve(PublicationLayout.JobCompletionFile)),
      text(r.runDir.resolve(SourcePublicationLayout.CompletionFile))
    )

  test("C1 OBSERVED input: the same input and RunId give byte-identical files") {
    val again = succeeded(runSample("det-again", run = fixed))
    assertResult(SourceTestSupport.partFiles(base))(SourceTestSupport.partFiles(again))
    assertResult(completions(base))(completions(again))
  }

  test("C2 OBSERVED input: split sizes give byte-identical part files") {
    Vector(4096L, 1024L).foreach { split =>
      val r = succeeded(runSample("det-split-" + split, run = fixed, splitBytes = split))
      assert(
        SourceTestSupport.report(r).counters.nonEmpty,
        "the run has a job report"
      )
      assertResult(SourceTestSupport.partFiles(base), split)(SourceTestSupport.partFiles(r))
    }
  }

  test("C3 OBSERVED input: R=1, R=2 and R=4 give the same multisets in every output") {
    val expected = multisets(base)
    Vector(1, 4).foreach { reducers =>
      val r = succeeded(runSample("det-r" + reducers, run = fixed, reducers = reducers))
      assertResult(expected, "reducers " + reducers)(multisets(r))
      assertResult(userCounters(base))(userCounters(r))
    }
  }

  test("C4 OBSERVED input: another RunId gives the same output with the RunId masked") {
    val other = succeeded(runSample("det-other"))
    assert(other.runId != base.runId)
    assertResult(masked(base))(masked(other))
    assertResult(SourceTestSupport.tallies(base))(SourceTestSupport.tallies(other))
  }
}
