package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import IdentifierTestSupport.*

// The repeatability classes of J03 and J04 (04 §8), on SYNTHETIC upstreams:
//   C1 the same upstreams and RunId give byte-identical part files and completions;
//   C2 any split size gives byte-identical part files;
//   C3 reducer counts 1, 2 and 4 give the same multiset of lines in every output;
//   C4 another RunId gives the same output once the RunId is masked;
//   C5 the upstreams given in either order give byte-identical output;
//   C6 upstream runs laid out by other reducer counts give the same lines.
class IdentifierDeterminismSpec extends AnyFunSuite {

  private val o1 = orcid("000000021825009")

  private val works = Vector(
    dblpWork(
      "conf/d/1",
      Vector("A A" -> Some(o1), "B B" -> None),
      Vector("https://doi.org/10.5555/d1")
    ),
    dblpWork("conf/d/2", Vector("C C" -> None), Vector("https://doi.org/10.5555/d1")),
    dblpWork(
      "conf/d/3",
      Vector("D D" -> Some(o1)),
      Vector("https://doi.org/10.5555/d3a", "https://doi.org/10.5555/d3b")
    ),
    dblpWork("conf/d/4", Vector("E E" -> None), Vector("http://example.org/4"))
  )

  private val dblpRunId = new RunIdAllocator().allocate()

  private def dblpWith(reducers: Int) = {
    val root = PipelineTestSupport.freshRoot("det-dblp-" + reducers)
    val input = PipelineTestSupport.writeInput(
      root,
      "in.xml",
      DblpTestSupport.utf8(DblpTestSupport.doc(works.mkString("\n")))
    )
    val r = DblpPipeline.run(
      PipelineTestSupport.params(root, input, run = dblpRunId, reducers = reducers)
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  private lazy val dblp = dblpWith(2)

  private lazy val openAlex = sourceRun(
    "det-openalex",
    openAlexWork(
      "W1",
      Some("10.5555/d1"),
      Vector(("A A", Some("A1"), Some(o1))),
      extra = ""","ids":{"doi":"https://doi.org/10.5555/d1"}"""
    ),
    openAlexWork("W2", Some("10.5555/d2"), Vector(("Z Z", Some("A1"), None)))
  )

  private def ups = Vector(upstream(dblp), upstream(openAlex))

  private val run = new RunIdAllocator().allocate()

  private lazy val base = runIdentifier("det-base", ups, run = run)

  private def completions(r: IdentifierRunResult): Vector[Vector[Byte]] =
    IdentifierJobNames.All.map(j =>
      Files.readAllBytes(outputDir(r, j).resolve(PublicationLayout.JobCompletionFile)).toVector
    ) :+ Files.readAllBytes(committed(r)).toVector

  test("control: the base run succeeds with groups and conflicts") {
    assertResult(RunOutcome.Succeeded, base.detail)(base.outcome)
    assert(groups(base).nonEmpty && conflicts(base).nonEmpty)
  }

  test("C1: the same upstreams and RunId give byte-identical part files and completions") {
    val again = runIdentifier("det-c1", ups, run = run)
    assertResult(partFiles(base))(partFiles(again))
    assertResult(completions(base))(completions(again))
  }

  test("C2: any split size gives byte-identical part files") {
    Vector(64L, 512L).foreach { split =>
      assertResult(partFiles(base), split)(
        partFiles(runIdentifier("det-c2-" + split, ups, run = run, splitBytes = split))
      )
    }
  }

  test("C3: reducer counts 1, 2 and 4 give the same multiset of lines in every output") {
    Vector(1, 4).foreach { n =>
      assertResult(multisets(base), n)(
        multisets(runIdentifier("det-c3-" + n, ups, run = run, reducers = n))
      )
    }
  }

  test("C4: another RunId gives the same output once the RunId is masked") {
    val other = runIdentifier("det-c4", ups)
    def masked(r: IdentifierRunResult) =
      multisets(r).map { case (k, v) => k -> v.map(_.replace(r.runId.value, "RUN")).sorted }
    assertResult(masked(base))(masked(other))
  }

  test("C5: the upstreams given in either order give byte-identical output and completions") {
    val reversed = runIdentifier("det-c5", ups.reverse, run = run)
    assertResult(partFiles(base))(partFiles(reversed))
    assertResult(completions(base))(completions(reversed))
  }

  test("C6: an upstream laid out by another reducer count gives the same lines") {
    Vector(1, 4).foreach { n =>
      val other = dblpWith(n)
      val r = runIdentifier("det-c6-" + n, Vector(upstream(other), upstream(openAlex)), run = run)
      assertResult(multisets(base), n)(multisets(r))
    }
  }
}
