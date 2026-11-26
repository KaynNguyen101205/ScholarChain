package scholarchain.hadoop

import scala.collection.mutable.ArrayBuffer

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.{
  Counters,
  InputSplit,
  OutputCommitter,
  RecordReader,
  RecordWriter,
  StatusReporter,
  TaskAttemptContext,
  TaskAttemptID,
  TaskType
}
import org.apache.hadoop.mapreduce.lib.map.WrappedMapper
import org.apache.hadoop.mapreduce.task.MapContextImpl
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  CoauthorPairCandidate,
  MentionId,
  PairOrder,
  Provenance,
  PublicationTeam,
  RunId,
  SourceRef,
  SourceType,
  WorkId
}

/** Drives the real J08 `CoauthorPairMapper` in process, over team lines of 0, 1, 2, 3, 5 and 8
  * authors. The mapper is run through a hand-built Hadoop map context, so no job, cluster or file
  * system is involved.
  *
  * Contract under test: every unordered pair of distinct mentions of a team is emitted exactly
  * once, as `(workId|mentionIdA|mentionIdB, pair line)` with A strictly before B in canonical
  * (`PairOrder`) order; teams of 0 and 1 emit nothing; the map key is a pure function of the pair;
  * and a team with a repeated mention ID cannot reach the mapper, because `PublicationTeam` rejects
  * it.
  */
class PairGenerationSpec extends AnyFunSuite {

  private val runId: RunId = RunId.parse("run-" + "0123456789abcdef" * 2).toOption.get

  private def provenance: Provenance =
    (for {
      source <- SourceRef.create(SourceType.Dblp, "snap1", "conf/x/1")
      prov <- Provenance.create(
        "J07",
        Vector(source),
        None,
        runId,
        Some("policy-v1"),
        None,
        None,
        None
      )
    } yield prov).toOption.get

  private def mention(i: Int): MentionId =
    MentionId.parse("mnt1:" + f"$i%032x").toOption.get

  private val work: WorkId = WorkId.parse("dblp:conf/x/1").toOption.get

  /** Mention IDs are listed in the given index order, so the author order is under test control. */
  private def teamLine(indexes: Vector[Int], year: Option[Int] = Some(2001)): String =
    PublicationTeam.write(
      PublicationTeam
        .create(work, year, indexes.map(mention), indexes.size, provenance)
        .toOption
        .get
    )

  private case class Output(keys: Vector[String], pairs: Vector[CoauthorPairCandidate])

  private def runMapper(lines: Vector[String], maxPairs: Long = 1000L): Output = {
    val conf = new Configuration(false)
    conf.set(JobKeys.MaxPairsPerTask, maxPairs.toString)
    val written = ArrayBuffer.empty[(String, String)]
    val counters = new Counters
    val reader = new RecordReader[LongWritable, Text] {
      private var next = -1
      override def initialize(split: InputSplit, context: TaskAttemptContext): Unit = ()
      override def nextKeyValue(): Boolean = { next += 1; next < lines.size }
      override def getCurrentKey: LongWritable = new LongWritable(next.toLong)
      override def getCurrentValue: Text = new Text(lines(next))
      override def getProgress: Float = 0f
      override def close(): Unit = ()
    }
    val writer = new RecordWriter[Text, Text] {
      override def write(k: Text, v: Text): Unit = written += (k.toString -> v.toString)
      override def close(context: TaskAttemptContext): Unit = ()
    }
    val reporter = new StatusReporter {
      override def getCounter(name: Enum[?]): org.apache.hadoop.mapreduce.Counter =
        counters.findCounter(name)
      override def getCounter(group: String, name: String): org.apache.hadoop.mapreduce.Counter =
        counters.findCounter(group, name)
      override def progress(): Unit = ()
      override def getProgress: Float = 0f
      override def setStatus(status: String): Unit = ()
    }
    val attempt = new TaskAttemptID("pairgen", 1, TaskType.MAP, 0, 0)
    val impl = new MapContextImpl[LongWritable, Text, Text, Text](
      conf,
      attempt,
      reader,
      writer,
      null: OutputCommitter,
      reporter,
      null: InputSplit
    )
    val mapper = new CoauthorPairMapper
    val context = new WrappedMapper[LongWritable, Text, Text, Text]().getMapContext(impl)
    mapper.run(context)
    Output(
      written.map(_._1).toVector,
      written.map(w => CoauthorPairCandidate.read(w._2).toOption.get).toVector
    )
  }

  private def endpoints(out: Output): Vector[(String, String)] =
    out.pairs.map(p => (p.mentionIdA.value, p.mentionIdB.value))

  test("teams of 0 and 1 give no pairs") {
    Vector(0, 1).foreach { n =>
      val out = runMapper(Vector(teamLine((0 until n).toVector)))
      assertResult(0, n)(out.pairs.size)
      assertResult(0, n)(out.keys.size)
    }
  }

  test("teams of 2, 3, 5 and 8 give n(n-1)/2 pairs, each unordered pair once, none a self-pair") {
    Vector(2 -> 1, 3 -> 3, 5 -> 10, 8 -> 28).foreach { case (n, expected) =>
      val indexes = (0 until n).toVector
      val out = runMapper(Vector(teamLine(indexes)))
      val ends = endpoints(out)
      assertResult(expected, n)(out.pairs.size)
      assertResult(n * (n - 1) / 2, n)(out.pairs.size)
      assertResult(expected, n)(ends.distinct.size)
      ends.foreach { case (a, b) =>
        assert(a != b, s"self pair $a")
        assert(PairOrder.isCanonical(a, b), s"not canonical: $a $b")
      }
      val expectedSet =
        indexes.map(mention(_).value).combinations(2).map(c => (c(0), c(1))).toSet
      assertResult(expectedSet, n)(ends.toSet)
      out.pairs.foreach { p =>
        assertResult(n)(p.teamSize)
        assertResult(work)(p.workId)
        assertResult(Some(2001))(p.year)
        assertResult(JobNames.Pairs)(p.provenance.producer)
      }
    }
  }

  test("the map key is workId|mentionIdA|mentionIdB of the emitted pair") {
    val out = runMapper(Vector(teamLine(Vector(0, 1, 2))))
    assertResult(out.pairs.map(PairOutputs.key))(out.keys)
    out.keys.foreach(k => assert(k.startsWith(work.value + "|"), k))
  }

  test("positions follow the mentions even when author order differs from ID order") {
    // Author order 2, 0, 1: positions 0, 1, 2 hold mentions 2, 0, 1.
    val order = Vector(2, 0, 1)
    val out = runMapper(Vector(teamLine(order)))
    val position = order.zipWithIndex.map { case (i, pos) => mention(i) -> pos }.toMap
    assertResult(3)(out.pairs.size)
    out.pairs.foreach { p =>
      assertResult(position(p.mentionIdA))(p.positionA)
      assertResult(position(p.mentionIdB))(p.positionB)
      assert(p.mentionIdA.value < p.mentionIdB.value)
    }
    // Mentions 0 and 2 are reported with the lower ID first, so their positions descend.
    val reversed = out.pairs.find(p => p.mentionIdA == mention(0) && p.mentionIdB == mention(2))
    assertResult(Some((1, 0)))(reversed.map(p => (p.positionA, p.positionB)))
  }

  test("the pair set and the keys do not depend on author order") {
    val ascending = runMapper(Vector(teamLine(Vector(0, 1, 2, 3, 4))))
    val shuffled = runMapper(Vector(teamLine(Vector(3, 0, 4, 2, 1))))
    assertResult(ascending.keys.toSet)(shuffled.keys.toSet)
    assertResult(endpoints(ascending).toSet)(endpoints(shuffled).toSet)
  }

  test("the same input gives identical output, in the same order, on every run") {
    val input = Vector(teamLine(Vector(4, 2, 0, 3, 1)), teamLine(Vector(7, 5)))
    val first = runMapper(input)
    val second = runMapper(input)
    assertResult(first.keys)(second.keys)
    assertResult(first.pairs)(second.pairs)
  }

  test("a repeated mention in a team is rejected by the team record, never reaching pairs") {
    val repeated =
      PublicationTeam.create(work, Some(2001), Vector(mention(1), mention(1)), 2, provenance)
    assert(repeated.isLeft)
  }

  test("a team whose size disagrees with its mentions is rejected") {
    assert(
      PublicationTeam
        .create(work, Some(2001), Vector(mention(1), mention(2)), 3, provenance)
        .isLeft
    )
  }

  test("a repeated identical team line emits its pairs again; the reducer is what dedups them") {
    val line = teamLine(Vector(0, 1, 2))
    val out = runMapper(Vector(line, line))
    assertResult(6)(out.keys.size)
    assertResult(3)(out.keys.distinct.size)
  }

  test("the per-task pair bound fails the job rather than dropping a pair") {
    // 5 authors need 10 pairs: a bound of 10 passes, a bound of 9 fails.
    assertResult(10)(runMapper(Vector(teamLine((0 until 5).toVector)), maxPairs = 10L).pairs.size)
    intercept[Throwable](runMapper(Vector(teamLine((0 until 5).toVector)), maxPairs = 9L))
  }
}
