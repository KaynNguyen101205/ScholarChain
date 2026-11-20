package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{UnsignedUtf8, WorkRecord}

import J01SynthSupport.*
import PipelineTestSupport.*

// The only J01 preparation spec that starts Hadoop. It runs the synthetic fixture and the
// preparation's projections through the real J01 job (local mode, through the driver) and compares
// the job's counters and published works with the fixture's literal expectations. That is the
// parity check of the in-process reconciliation (`J01Reconciliation`) against the real reducer, and
// the replay of a projection through real J01. Every expected value is a fixture literal.
class J01SynthHadoopSpec extends AnyFunSuite {

  private def runJob(label: String, bytes: Array[Byte], split: Long): PipelineResult = {
    val root = freshRoot(label)
    DblpPipeline.run(params(root, writeInput(root, "input.xml", bytes), splitBytes = split))
  }

  private def counter(result: PipelineResult, name: CounterName): Long =
    report(result, JobNames.Extract).counter(name)

  private def publishedIds(result: PipelineResult): Vector[String] =
    UnsignedUtf8.sorted(lines(result, JobNames.Extract, "works").map { line =>
      WorkRecord.read(line) match {
        case Right(work)  => work.workId.value
        case Left(errors) => throw new AssertionError(errors.mkString("; "))
      }
    })

  test("the real J01 job over the whole source, split before ordinal 7, matches the fixture") {
    val result = runJob("j01-synth-source", source, splitBoundary)
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assertResult(expectedCount("input_records"))(counter(result, DblpCounters.Input))
    assertResult(expectedCount("accepted_occurrences"))(counter(result, DblpCounters.Accepted))
    assertResult(expectedCount("rejected_occurrences"))(counter(result, DblpCounters.Rejected))
    assertResult(expectedCount("duplicate_work_occurrences"))(
      counter(result, DblpCounters.Duplicate)
    )
    assertResult(expectedCount("conflict_groups"))(counter(result, DblpCounters.Conflict))
    assertResult(expectedCount("published_works"))(counter(result, DblpCounters.PublishedWorks))
    assertResult(expectedCount("published_mentions"))(
      counter(result, DblpCounters.PublishedMentions)
    )
    assertResult(expectedIds("published_work_ids"))(publishedIds(result))
    assertResult(2)(lines(result, JobNames.Extract, "rejects").size)
    // The conflicted key writes both of its distinct values to `conflicts`, and nothing to `works`.
    assertResult(2)(lines(result, JobNames.Extract, "conflicts").size)
  }

  test("the in-process counters equal the real job's counters") {
    val real = runJob("j01-synth-parity", source, splitBoundary)
    val prepared = completed(J01Preparation.prepare(request())).result.counters
    List(
      DblpCounters.Input,
      DblpCounters.Accepted,
      DblpCounters.Rejected,
      DblpCounters.Duplicate,
      DblpCounters.Conflict,
      DblpCounters.PublishedWorks,
      DblpCounters.PublishedMentions
    ).foreach(name => assertResult(counter(real, name), name.name)(prepared(name)))
  }

  test("each projection replays through the real J01 job to its exact membership") {
    val projections = completed(J01Preparation.prepare(request())).result.cutoffs
    projections.foreach { projection =>
      val name = projection.cutoff.name
      val replay = runJob("j01-synth-replay-" + name, projection.xml, splitBoundary)
      assertResult(RunOutcome.Succeeded, replay.detail)(replay.outcome)
      assertResult(cut(name).ids, name)(publishedIds(replay))
      assertResult(cut(name).count.toLong, name)(counter(replay, DblpCounters.Input))
      assertResult(0L, name)(counter(replay, DblpCounters.Rejected))
      assertResult(0L, name)(counter(replay, DblpCounters.Conflict))
      assertResult(0L, name)(counter(replay, DblpCounters.Duplicate))
    }
  }

  test("the real driver also refuses the source with no closing root") {
    val result = runJob("j01-synth-incomplete", incomplete, splitBoundary)
    assertResult(RunOutcome.Refused, result.detail)(result.outcome)
  }
}
