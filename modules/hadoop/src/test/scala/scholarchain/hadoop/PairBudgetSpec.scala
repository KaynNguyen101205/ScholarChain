package scholarchain.hadoop

import org.apache.hadoop.io.Text
import org.scalatest.funsuite.AnyFunSuite

import PairBudget.Breach

// Pure tests of the pair budget, the partitioners and the group buffer.
class PairBudgetSpec extends AnyFunSuite {

  private val limit = Long.MaxValue

  test("n(n-1)/2 for small teams, including 0 and 1") {
    Vector(0L -> 0L, 1L -> 0L, 2L -> 1L, 3L -> 3L, 5L -> 10L, 100L -> 4950L).foreach {
      case (size, pairs) => assertResult(Some(pairs), size)(PairBudget.pairsOf(size))
    }
  }

  test("the largest team whose product fits is exact, and the next overflows") {
    // 3037000500 * 3037000499 = 9223372033963249500, which fits in a Long, and the next does not.
    assertResult(Some(4611686016981624750L))(PairBudget.pairsOf(3037000500L))
    assertResult(None)(PairBudget.pairsOf(3037000501L))
    assertResult(None)(PairBudget.pairsOf(Long.MaxValue))
  }

  test("a negative size is not a team") {
    assertResult(None)(PairBudget.pairsOf(-1L))
  }

  test("a sum includes zero-author and solo teams as 0") {
    assertResult(Right(11L))(PairBudget.total(Iterator(0L, 1L, 2L, 5L), limit))
    assertResult(Right(0L))(PairBudget.total(Iterator(0L, 0L, 1L, 1L), limit))
    assertResult(Right(0L))(PairBudget.total(Iterator.empty, limit))
  }

  test("a product overflow is a breach, never a wrapped value") {
    assertResult(Left(Breach.Overflow(3037000501L)))(
      PairBudget.total(Iterator(5L, 3037000501L, 5L), limit)
    )
  }

  test("a sum overflow is a breach, never a wrapped value") {
    val fits = 3037000500L
    val sizes = Iterator(fits, fits, fits)
    PairBudget.total(sizes, limit) match {
      case Left(Breach.Overflow(size)) => assertResult(fits)(size)
      case other                       => fail(other.toString)
    }
  }

  test("a sum at the limit passes, and one above it is a breach with its total") {
    assertResult(Right(10L))(PairBudget.total(Iterator(5L), 10L))
    assertResult(Left(Breach.AboveLimit(10L, 9L)))(PairBudget.total(Iterator(5L), 9L))
  }

  test("an accumulator keeps the largest team and the count, and stops adding after overflow") {
    val accumulator = new PairBudget.Accumulator
    Vector(2L, 7L, 3L).foreach(accumulator.add)
    assertResult(3L)(accumulator.teamCount)
    assertResult(7L)(accumulator.largestTeam)
    assertResult(Right(1L + 21L + 3L))(accumulator.result(limit))
    accumulator.add(Long.MaxValue)
    accumulator.add(2L)
    assertResult(4L)(accumulator.teamCount)
    assert(accumulator.result(limit).isLeft)
  }

  test("the stable partitioner is a fixed function of the key's bytes") {
    val partitioner = new StableKeyPartitioner
    // SHA-256("abc") starts ba7816bf 8f01cfea. As an unsigned Long, mod 7, that is the value below.
    val expected =
      java.lang.Long.remainderUnsigned(java.lang.Long.parseUnsignedLong("ba7816bf8f01cfea", 16), 7L)
    assertResult(expected.toInt)(partitioner.getPartition(new Text("abc"), new Text("x"), 7))
    assertResult(0)(partitioner.getPartition(new Text("anything"), new Text("x"), 1))
  }

  test("a value does not change a partition") {
    val partitioner = new StableKeyPartitioner
    assertResult(partitioner.getPartition(new Text("k"), new Text("a"), 16))(
      partitioner.getPartition(new Text("k"), new Text("b"), 16)
    )
  }

  test("the J08 partitioner uses the work ID alone, even when the work ID holds a bar") {
    val partitioner = new WorkIdPartitioner
    val plain = new StableKeyPartitioner
    val mentionA = "mnt1:" + "a" * 32
    val mentionB = "mnt1:" + "b" * 32
    Vector("dblp:a/1", "dblp:a|b|c").foreach { work =>
      val keys = Vector(s"$work|$mentionA|$mentionB", s"$work|$mentionB|$mentionA")
      val partitions = keys.map(k => partitioner.getPartition(new Text(k), new Text("v"), 64))
      assertResult(1, work)(partitions.distinct.size)
      assertResult(plain.getPartition(new Text(work), new Text("v"), 64), work)(partitions.head)
    }
  }

  test("a J08 key with no pair is an error, not a guess") {
    assertThrows[IllegalStateException](
      new WorkIdPartitioner().getPartition(new Text("no bars"), new Text("v"), 2)
    )
  }

  test("group values sort by unsigned UTF-8 bytes, not by UTF-16 code units") {
    val group = new SortedGroupValues(8)
    // U+FF5E sorts after U+1F600 in UTF-16 order, and before it in UTF-8 order.
    Vector("😀", "～", "a").foreach(v => assert(group.add(new Text(v))))
    assertResult(Vector("a", "～", "😀"))(group.sorted.map(_._1))
  }

  test("repeats count without buffering, and only distinct values reach the bound") {
    val group = new SortedGroupValues(2)
    (0 until 1000).foreach(_ => assert(group.add(new Text("same"))))
    assert(group.add(new Text("other")))
    assertResult(1001L)(group.totalValues)
    assertResult(2)(group.distinctValues)
    assertResult(Vector("other" -> 1L, "same" -> 1000L))(group.sorted)
    assert(!group.add(new Text("third")))
    assertResult(2)(group.distinctValues)
  }

  test("a value is copied, because Hadoop reuses its Text") {
    val group = new SortedGroupValues(4)
    val reused = new Text("first")
    group.add(reused)
    reused.set("x")
    assertResult(Vector("first" -> 1L))(group.sorted)
  }

  test("named outputs keep their directory, and give Hadoop letters and digits only") {
    assertResult("oversizeteams")(TeamOutputs.OversizeTeams.hadoopName)
    assertResult("oversize-teams")(TeamOutputs.OversizeTeams.directory)
    assertResult(Vector("works", "mentions", "venues", "conflicts", "rejects", "stats"))(
      ExtractOutputs.All.map(_.directory)
    )
  }
}
