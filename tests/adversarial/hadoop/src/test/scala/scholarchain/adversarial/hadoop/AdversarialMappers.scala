package scholarchain.adversarial.hadoop

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

import org.apache.hadoop.io.{IntWritable, LongWritable, Text}
import org.apache.hadoop.mapreduce.Mapper

import scholarchain.hadoop.spike.SpikeTokenMapper

// Mappers with the spike's job types, used to drive the spike's real job into failure. Hadoop
// creates them by reflection, so each is a public top-level class with a no-argument constructor.

class ThrowingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    throw new IllegalStateException("deliberate failure from an adversarial mapper")
}

// Right keys and right record counts, wrong values: every count is doubled.
class DoublingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    line.toString.split(" ").foreach { word =>
      context.write(new Text(word), new IntWritable(2))
    }
}

// Drops one word, so one key and one record disappear.
class DroppingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    line.toString.split(" ").filterNot(_ == "zeta").foreach { word =>
      context.write(new Text(word), new IntWritable(1))
    }
}

// Writes far more than the spike's output bound allows, with keys its partitioner accepts.
class FloodingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit =
    (0 until 1000).foreach { i =>
      context.write(new Text(s"k$offset$i"), new IntWritable(1))
    }
}

object HangingMapper {
  val started = new AtomicBoolean(false)
  val release = new CountDownLatch(1)
}

// Blocks until interrupted by a kill, or until the test releases it.
class HangingMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = {
    HangingMapper.started.set(true)
    HangingMapper.release.await()
  }
}

object StubbornMapper {
  val started = new AtomicBoolean(false)
  val interrupted = new AtomicInteger(0)
  val release = new CountDownLatch(1)
}

// Swallows interruption, so a kill cannot stop it. Only the test's release ends it, which keeps a
// thread from outliving the suite.
class StubbornMapper extends Mapper[LongWritable, Text, Text, IntWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = {
    StubbornMapper.started.set(true)
    var released = false
    while (!released)
      try {
        StubbornMapper.release.await()
        released = true
      } catch {
        case _: InterruptedException =>
          StubbornMapper.interrupted.incrementAndGet()
          ()
      }
  }
}

object RefusalProbeMapper {
  val setups = new AtomicInteger(0)
}

// The spike's correct mapper, plus a count of how many times a job actually started one.
class RefusalProbeMapper extends SpikeTokenMapper {
  override protected def setup(
      context: Mapper[LongWritable, Text, Text, IntWritable]#Context
  ): Unit = {
    RefusalProbeMapper.setups.incrementAndGet()
    super.setup(context)
  }
}
