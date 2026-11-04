package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// Determinism of J03 and J04 (JOBS.md J03/J04 "Determinism", classes C1, C2, C3, C5 and C6 of 04
// section 8): the same upstreams and RunId give byte-identical part files and completions; any split
// size gives byte-identical part files; reducer counts 1, 2 and 4 give the same line multisets; the
// upstreams in either order give byte-identical output; upstreams laid out with another reducer
// count give the same lines. Every run here uses one fixed identifier RunId, in its own fresh run
// root. Inputs: the synthetic upstreams of IdentifierSyntheticAdversarialSpec. Owner of any failure:
// hadoop-engineer.
class IdentifierDeterminismAdversarialSpec extends AnyFunSuite {
  import IdentifierSyntheticAdversarialSpec.{dblpRecords, oaLines}

  private val fixedRun: RunId = freshRunId()
  private val dblpRunId: RunId = freshRunId()

  private lazy val dblp = requireSucceeded(
    IdentifierAdversarialSupport.dblpUpstream("j03-det-dblp", dblpRecords)
  )
  private lazy val source = requireSucceeded(sourceUpstream("j03-det-source", oaLines))

  private def go(
      label: String,
      ups: Vector[UpstreamRun] = Vector(up(dblp), up(source)),
      split: Long = 1L << 30,
      reducers: Int = 2
  ): IRun = {
    val r = runIdentifier(label, ups, runId = fixedRun, splitBytes = split, reducers = reducers)
    assertResult(RunOutcome.Succeeded, label + " " + r.describe)(r.outcome)
    r
  }

  private lazy val base = go("j03-det-base")

  private def parts(r: IRun): Map[String, String] = maskedParts(r)

  private def completionText(r: IRun, job: String): String =
    fileText(r.outputDir(job).resolve(PublicationLayout.JobCompletionFile))

  test("C1: the same upstreams and RunId give byte-identical parts and completions") {
    val again = go("j03-det-again")
    assertResult(parts(base))(parts(again))
    IdentifierJobNames.All.foreach(j =>
      assertResult(completionText(base, j), j)(completionText(again, j))
    )
    assertResult(fileText(committed(base)))(fileText(committed(again)))
  }

  test("C2: a tiny split size gives byte-identical part files") {
    val small = go("j03-det-split", split = 64L)
    assertResult(parts(base))(parts(small))
  }

  test("C3: reducer counts 1, 2 and 4 give the same multiset of lines in every output") {
    val one = go("j03-det-r1", reducers = 1)
    val four = go("j03-det-r4", reducers = 4)
    assertResult(masked(base))(masked(one))
    assertResult(masked(base))(masked(four))
    assert(masked(base)(Join + "/groups").nonEmpty)
  }

  test("C5: the upstreams given in either order give byte-identical output") {
    val reversed = go("j03-det-order", ups = Vector(up(source), up(dblp)))
    assertResult(parts(base))(parts(reversed))
    assertResult(fileText(committed(base)))(fileText(committed(reversed)))
  }

  test("C6: a DBLP upstream laid out by another reducer count gives the same J03 and J04 lines") {
    val a = requireSucceeded(
      DblpAdversarialSupport.runBytes(
        "j03-det-dblp-r1",
        DblpAdversarialSupport.document(dblpRecords*),
        reducers = 1,
        runId = dblpRunId,
        snapshot = DblpSnap
      )
    )
    val b = requireSucceeded(
      DblpAdversarialSupport.runBytes(
        "j03-det-dblp-r3",
        DblpAdversarialSupport.document(dblpRecords*),
        reducers = 3,
        runId = dblpRunId,
        snapshot = DblpSnap
      )
    )
    val ra = go("j03-det-c6a", ups = Vector(up(a), up(source)))
    val rb = go("j03-det-c6b", ups = Vector(up(b), up(source)))
    assertResult(masked(ra))(masked(rb))
  }

  test("no record output holds a path, a host name or a clock value") {
    val text = masked(base).values.flatten.mkString("\n")
    assert(!text.contains(repositoryRoot.toString), "a path")
    assert(!text.contains(java.net.InetAddress.getLocalHost.getHostName + "\""), "a host")
    assert(!"20[0-9]{2}-[0-9]{2}-[0-9]{2}T".r.findFirstIn(text).isDefined, "a timestamp")
    Files.exists(base.runDir)
  }
}
