package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 8, the repeatability classes of the draft (phase-4b1/25, step 4), on real jobs:
//
//   Nothing changed, same RunId, new directory : byte-identical part files
//   Split size                                 : equal line multiset
//   Reducer count 1, 2, 4                      : equal line multiset
//   RunId                                      : equal after masking only the run ID fields
//
// Amendment 7: deterministic value order inside reducers, and record outputs hold no path. One
// more class is added: the same document gzipped, whose record lines must equal the plain run's
// except for the offset basis, which design section 3 says differs.
class DblpRepeatabilityAdversarialSpec extends AnyFunSuite {

  private val records = Vector(
    inproceedings(
      "rep/1",
      Seq("Rep A", "Rep B", "Rep C", "Rep D"),
      "Repeat One",
      booktitle = Some("RepConf")
    ),
    inproceedings("rep/2", Seq("Rep B", "Rep E"), "Repeat Two", booktitle = Some("repconf")),
    inproceedings(
      "rep/3",
      Seq("Rep F"),
      "Repeat Three",
      links = Seq(ee("https://doi.org/10.1/REP3"))
    ),
    inproceedings("rep/4", Nil, "Repeat Four"),
    inproceedings("rep/dup", Seq("Rep G", "Rep H"), "Duplicate"),
    inproceedings("rep/dup", Seq("Rep G", "Rep H"), "Duplicate"),
    inproceedings("rep/conflict", Seq("Rep I"), "Conflict A"),
    inproceedings("rep/conflict", Seq("Rep I"), "Conflict B"),
    // Under dblp-slice-v2 `article` is accepted, so `www` is the rejected record type here.
    "<www key=\"rep/www\"><author>Rep J</author><title>Rejected</title></www>",
    "<inproceedings key=\"rep/bad\"><title>a & b</title></inproceedings>",
    inproceedings("rep/5", Seq("Rep K", "Rep L", "Rep M"), "Repeat Five " + ("w" * 200)),
    inproceedings("rep/6", Seq("Rep N", "Rep O"), "Repeat Six")
  )
  private val bytes = utf8(documentText(records))

  private val outputs: Vector[(String, NamedOutput)] =
    ExtractOutputs.All.map(JobNames.Extract -> _) ++ TeamOutputs.All.map(JobNames.Team -> _) ++
      PairOutputs.All.map(JobNames.Pairs -> _)

  private def multisets(r: Run): Map[String, Vector[String]] =
    outputs.map { case (job, out) =>
      s"$job/${out.directory}" -> published(r, job, out).sorted
    }.toMap

  /** Every part file of every job, relative to the run directory, with its bytes. */
  private def partFiles(r: Run): Map[String, Vector[Byte]] =
    regularFiles(r.runDir)
      .filter(_.getFileName.toString.startsWith("part-"))
      .map(f => r.runDir.relativize(f).toString -> Files.readAllBytes(f).toVector)
      .toMap

  private val runId = freshRunId()
  private def at(label: String, splitBytes: Long = 1L << 30, reducers: Int = 2) = {
    val r = runBytes(label, bytes, splitBytes = splitBytes, reducers = reducers, runId = runId)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  private lazy val reference = at("rep-reference")

  test("the reference run has every output class non-empty, so equality below is not vacuous") {
    val m = multisets(reference)
    assert(
      m.forall(_._2.nonEmpty) || m.filter(_._2.isEmpty).keySet == Set(
        s"${JobNames.Team}/oversize-teams"
      ),
      m.map(e => e._1 -> e._2.size)
    )
    assertResult(2)(m(s"${JobNames.Extract}/conflicts").size)
    assertResult(2)(m(s"${JobNames.Extract}/rejects").size)
    // Pairs by hand: 6 + 1 + 0 + 0 + 1 + 3 + 1. The conflicted work is in no team.
    assertResult(12)(m(s"${JobNames.Pairs}/pairs").size)
  }

  test("same RunId, new directory: byte-identical part files") {
    val again = at("rep-again")
    val a = partFiles(reference)
    assert(a.nonEmpty)
    assertResult(a.keySet)(partFiles(again).keySet)
    assertResult(a)(partFiles(again))
  }

  test("split size: equal line multisets on every output") {
    Vector(1L, 64L, 300L).foreach { size =>
      val r = at(s"rep-split-$size", splitBytes = size)
      assert(num(manifest(r), "splits").get >= 2L)
      assertResult(multisets(reference), s"split size $size")(multisets(r))
    }
  }

  test("reducer count 1 and 4 against 2: equal line multisets on every output") {
    Vector(1, 4).foreach { n =>
      assertResult(multisets(reference), s"$n reducers")(
        multisets(at(s"rep-reducers-$n", reducers = n))
      )
    }
  }

  test("a new RunId: equal after masking only the run ID") {
    val fresh = freshRunId()
    val r = runBytes("rep-runid", bytes, runId = fresh)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val raw = multisets(r)
    // Control: the run ID really is in the lines, so the mask has work to do.
    assert(raw.values.flatten.exists(_.contains(fresh.value)))
    assert(!raw.values.flatten.exists(_.contains(runId.value)))
    val masked = raw.view.mapValues(_.map(_.replace(fresh.value, runId.value)).sorted).toMap
    assertResult(multisets(reference))(masked)
  }

  test("the same document gzipped: equal record lines, rejects differing only in offset basis") {
    val r = runBytes("rep-gzip", gzip(bytes), fileName = "input.xml.gz", runId = runId)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val plain = multisets(reference)
    val packed = multisets(r)
    val rejects = s"${JobNames.Extract}/rejects"
    assertResult(plain - rejects)(packed - rejects)
    assertResult(plain(rejects).map(_.replace("\"FILE_BYTE\"", "\"DECOMPRESSED_STREAM\"")).sorted)(
      packed(rejects)
    )
  }
}
