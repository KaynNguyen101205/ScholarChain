package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{RunId, RunIdAllocator}

import DblpTestSupport.{gzip, runId}
import PipelineTestSupport.{freshRoot, writeInput}
import SourceTestSupport.*

// The repeatability classes of J02 (04 §8): C1 the same input and RunId, C2 any split size,
// C3 any reducer count, C4 another RunId with masking, and C5 plain against .gz. All SYNTHETIC.
class SourceDeterminismSpec extends AnyFunSuite {

  private val inputLines: Vector[String] = Vector(
    authored(
      "W1",
      """{"raw_author_name":"Ann","author":{"id":"A1","orcid":"0000-0002-1825-0097"},"institutions":[{"id":"I1","display_name":"U"}]}""",
      ""","topics":[{"id":"T1","display_name":"X","score":0.5}],"x":1"""
    ),
    authored(
      "W1",
      """{"raw_author_name":"Ann","author":{"id":"A1","orcid":"0000-0002-1825-0097"},"institutions":[{"id":"I1","display_name":"U"}]}""",
      ""","topics":[{"id":"T1","display_name":"X","score":0.5}],"x":1"""
    ),
    work("W2", """"title":"A""""),
    work("W2", """"title":"B""""),
    authored("W3", """{"raw_author_name":"Cy","institutions":[{"id":"I1","display_name":"U2"}]}"""),
    "not json",
    """{"title":"T"}""",
    work("W4", """"title":"T","publication_year":2001,"doi":"10.1/x"""")
  )

  private val bytes: Array[Byte] = jsonl(inputLines*)

  private lazy val plainInput: Path = writeInput(freshRoot("det-input"), "input.jsonl", bytes)
  private lazy val gzInput: Path =
    writeInput(freshRoot("det-input-gz"), "input.jsonl.gz", gzip(bytes))

  private def run(
      label: String,
      input: Path = plainInput,
      split: Long = 1L << 30,
      reducers: Int = 2,
      id: RunId = runId
  ): SourceRunResult = {
    val r = SourcePipeline.run(
      params(freshRoot(label), input, run = id, splitBytes = split, reducers = reducers)
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  private def file(r: SourceRunResult, relative: String): Vector[Byte] =
    Files.readAllBytes(r.runDir.resolve(relative)).toVector

  private val jobCompletion =
    SourceJobNames.Normalize + "/output/" + PublicationLayout.JobCompletionFile

  test("C1: the same input and RunId give byte-identical outputs and completions") {
    val a = run("c1-a")
    val b = run("c1-b")
    assertResult(partFiles(a))(partFiles(b))
    assertResult(file(a, jobCompletion))(file(b, jobCompletion))
    assertResult(file(a, SourcePublicationLayout.CompletionFile))(
      file(b, SourcePublicationLayout.CompletionFile)
    )
  }

  test("C2: every split size gives byte-identical part files") {
    val whole = run("c2-whole")
    Vector(1L, 7L, 64L, 300L).foreach { split =>
      val r = run(s"c2-$split", split = split)
      assertResult(partFiles(whole), s"split $split")(partFiles(r))
    }
  }

  test("C3: reducer counts 1, 2 and 4 give the same multiset of lines in every output") {
    val one = run("c3-1", reducers = 1)
    Vector(2, 4).foreach { n =>
      assertResult(multisets(one), s"reducers $n")(multisets(run(s"c3-$n", reducers = n)))
    }
  }

  test("C4: another RunId gives the same outputs once the RunId is masked") {
    val other = new RunIdAllocator().allocate()
    val a = run("c4-a")
    val b = run("c4-b", id = other)
    def masked(r: SourceRunResult, id: RunId): Vector[(String, String)] =
      partFiles(r).map { case (p, bs) =>
        p -> new String(bs.toArray, StandardCharsets.UTF_8).replace(id.value, "RUN")
      }
    assertResult(masked(a, runId))(masked(b, other))
  }

  test("C5: plain and .gz input give the same lines, except the rejects' offset basis") {
    val plain = run("c5-plain")
    val gz = run("c5-gz", input = gzInput)
    val normalized = multisets(gz).map { case (k, v) =>
      k -> v.map(_.replace("\"DECOMPRESSED_STREAM\"", "\"FILE_BYTE\"")).sorted
    }
    assertResult(multisets(plain))(normalized)
    assert(lines(gz, "rejects").forall(_.contains("\"offsetBasis\":\"DECOMPRESSED_STREAM\"")))
  }

  test("the field-tallies totals do not depend on the split size or the reducer count") {
    val whole = tallies(run("tallies-whole"))
    assertResult(whole)(tallies(run("tallies-split", split = 1L, reducers = 4)))
  }
}
