package scholarchain.hadoop.spike

import org.apache.hadoop.io.{IntWritable, LongWritable, Text}
import org.apache.hadoop.mapreduce.{Mapper, Partitioner, Reducer}

// Job classes of the LocalJobRunner spike. They are top-level with public no-argument constructors,
// because Hadoop creates them by reflection. See LocalJobSpike for what the spike does not prove.

object SpikeCounters {
  val Group = "scholarchain.hadoop.spike"

  // Incremented once per reduce task, in cleanup, so its value counts finished reduce tasks.
  val ReduceTasksFinished = "REDUCE_TASKS_FINISHED"
}

// Mapper contract.
// Input: (byte offset, line) from TextInputFormat. The offset is ignored.
// Output: (word, 1) for every token of the line split on one space, in line order. Nothing is
// filtered: an empty token, from an empty line or two adjacent spaces, is emitted and then fails in
// SpikeLetterPartitioner, so it can never disappear silently.
class SpikeTokenMapper extends Mapper[LongWritable, Text, Text, IntWritable] {

  private val word = new Text()
  private val one = new IntWritable(1)

  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    line.toString.split(" ", -1).foreach { token =>
      word.set(token)
      context.write(word, one)
    }
}

// Partitioner contract.
// Input: a map output key and the reducer count, which must be 2.
// Output: partition 0 for a first character a to m, partition 1 for n to z.
// Any other first character, an empty key, or another reducer count throws, which fails the task.
class SpikeLetterPartitioner extends Partitioner[Text, IntWritable] {

  override def getPartition(key: Text, value: IntWritable, numPartitions: Int): Int = {
    if (numPartitions != 2)
      throw new IllegalArgumentException(s"expected 2 partitions, got $numPartitions")
    val word = key.toString
    word.headOption match {
      case Some(letter) if letter >= 'a' && letter <= 'm' => 0
      case Some(letter) if letter >= 'n' && letter <= 'z' => 1
      case _ => throw new IllegalArgumentException(s"no partition for key '$word'")
    }
  }
}

// Reducer contract.
// Input: (word, counts), grouped and sorted by Text byte order within one partition.
// Output: (word, sum of counts), one record per word. An Int overflow throws.
// Cleanup adds 1 to SpikeCounters.ReduceTasksFinished, once per reduce task.
class SpikeSumReducer extends Reducer[Text, IntWritable, Text, IntWritable] {

  private val total = new IntWritable()

  override protected def reduce(
      word: Text,
      counts: java.lang.Iterable[IntWritable],
      context: Reducer[Text, IntWritable, Text, IntWritable]#Context
  ): Unit = {
    var sum = 0
    val values = counts.iterator()
    while (values.hasNext) sum = Math.addExact(sum, values.next().get)
    total.set(sum)
    context.write(word, total)
  }

  override protected def cleanup(
      context: Reducer[Text, IntWritable, Text, IntWritable]#Context
  ): Unit =
    context.getCounter(SpikeCounters.Group, SpikeCounters.ReduceTasksFinished).increment(1L)
}
