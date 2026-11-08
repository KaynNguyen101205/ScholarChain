package scholarchain.hadoop

import java.nio.file.Files

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CandidateTestSupport.*

// The repeatability classes of the candidate run (12 §5.6), on SYNTHETIC upstreams, with the
// oversize ladder in play (blockingMaxBlockSize 3: R1|smith|a is re-keyed at L1), a cap that
// overflows (1) and the pointer
// form (maxInlineBlockIds 1), so every job writes something:
//   C1 the same upstreams and RunId give byte-identical part files, job completions and
//      completion;
//   C2 any split size gives byte-identical part files;
//   C3 reducer counts 1, 2 and 4 give the same multiset of lines in every output;
//   C4 another RunId gives the same output once the RunId is masked;
//   C5 the upstreams given in any order give byte-identical output;
//   C6 upstream runs laid out by other reducer counts give the same lines;
//   C7 the order in which a side input is listed does not matter.
// No record output holds a path, clock or host value.
class CandidateDeterminismSpec extends AnyFunSuite {

  private val blocking = Blocking(3, 1, 100)
  private val bounds = testBounds.copy(maxInlineBlockIds = 1)
  private val runId = new RunIdAllocator().allocate()

  private def run(
      name: String,
      up: Upstreams = main,
      id: scholarchain.domain.RunId = runId,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      seams: CandidateSeams = CandidateSeams.production,
      order: Vector[CandidateUpstreamRun] => Vector[CandidateUpstreamRun] = identity
  ): CandidateRunResult =
    succeeded(runCandidate(name, up, blocking, bounds, seams, id, splitBytes, reducers, order))

  private lazy val base = run("det-base")

  private def jobCompletions(r: CandidateRunResult): Vector[String] =
    CandidateJobNames.All.map(j =>
      text(outputDir(r, j).resolve(PublicationLayout.JobCompletionFile))
    )

  private def masked(r: CandidateRunResult): Map[String, Vector[String]] =
    multisets(r).map { case (k, v) => k -> v.map(_.replace(r.runId.value, "RUN")).sorted }

  test("the base run exercises every job and the ladder, the cap and the pointer form") {
    assert(lines(base, CandidateJobNames.Level1, CandidateBlockOutputs.Blocks).nonEmpty)
    assert(overflow(base).nonEmpty)
    assert(links(base).nonEmpty || staged(base).exists(_.isPointerForm))
  }

  test("C1: the same upstreams and RunId give byte-identical parts and completions") {
    val again = run("det-c1")
    assertResult(partFiles(base))(partFiles(again))
    assertResult(jobCompletions(base))(jobCompletions(again))
    assertResult(text(committed(base)))(text(committed(again)))
  }

  test("C2: any split size gives byte-identical part files") {
    assertResult(partFiles(base))(partFiles(run("det-c2", splitBytes = 512L)))
  }

  test("C3: reducer counts 1, 2 and 4 give the same multiset of lines in every output") {
    Vector(1, 4).foreach(n =>
      assertResult(multisets(base), n)(multisets(run("det-c3-" + n, reducers = n)))
    )
  }

  test("C4: another RunId gives the same output once the RunId is masked") {
    val other = run("det-c4", id = new RunIdAllocator().allocate())
    assertResult(masked(base))(masked(other))
  }

  test("C5: the upstreams given in any order give byte-identical output") {
    assertResult(partFiles(base))(partFiles(run("det-c5", order = _.reverse)))
  }

  test("C6: upstream runs laid out by other reducer counts give the same lines") {
    val d = {
      val root = PipelineTestSupport.freshRoot("det-c6-dblp")
      val input = PipelineTestSupport.writeInput(
        root,
        "in.xml",
        DblpTestSupport.utf8(DblpTestSupport.doc(dblpWorks.mkString("\n")))
      )
      DblpPipeline.run(PipelineTestSupport.params(root, input, run = main.dblp.runId, reducers = 1))
    }
    assertResult(RunOutcome.Succeeded, d.detail)(d.outcome)
    val s = SourceTestSupport.runBytes(
      "det-c6-openalex",
      SourceTestSupport.jsonl(openAlexWorks*),
      reducers = 1,
      run = main.source.runId,
      // The candidate run accepts only openalex-slice-v1 (4C-HE-1), as the shared fixture uses.
      openAlexPolicy = OpenAlexWorkAssembly.CandidatePolicyVersion
    )
    assertResult(RunOutcome.Succeeded, s.detail)(s.outcome)
    val i = IdentifierTestSupport.runIdentifier(
      "det-c6-identifier",
      Vector(IdentifierTestSupport.upstream(d), IdentifierTestSupport.upstream(s)),
      run = main.identifier.runId,
      reducers = 4
    )
    assertResult(RunOutcome.Succeeded, i.detail)(i.outcome)
    assertResult(multisets(base))(multisets(run("det-c6", up = Upstreams(d, s, i))))
  }

  test("C7: the order in which a side input is listed does not matter") {
    val reversed = CandidateSeams.production.copy(customize =
      (job: String, j: Job) =>
        if (job == CandidateJobNames.Level1 || job == CandidateJobNames.Level2) {
          val conf = j.getConfiguration
          val files = CandidateJobKeys.sideInputs(conf)
          CandidateJobKeys.setSideInputs(conf, files.reverse)
        }
    )
    val r = run("det-c7", reducers = 4, seams = reversed)
    val plain = run("det-c7-plain", reducers = 4)
    assertResult(partFiles(plain))(partFiles(r))
  }

  test("no record output holds a path, or a clock value") {
    val all = multisets(base).values.flatten.mkString("\n")
    assert(!all.contains(base.runDir.toString))
    assert(!all.contains("modules/hadoop/target"))
    assert(!all.contains("startedAt") && !all.contains("endedAt"))
    assert(Files.exists(committed(base)))
  }
}
