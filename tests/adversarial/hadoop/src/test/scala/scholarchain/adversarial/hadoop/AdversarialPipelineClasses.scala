package scholarchain.adversarial.hadoop

import java.io.{PrintWriter, StringWriter}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardOpenOption}
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.{InputSplit, Job, Mapper, RecordReader, TaskAttemptContext}
import scholarchain.hadoop._

// Test-only Hadoop classes and driver seams for the independent 4B2 tests. Each is a stand-in a
// test installs through PipelineSeams; none is copied from the module's own test support.

object AdversarialKeys {
  val Diagnostics = "scholarchain.adversarial.diagnostics.dir"
  val Heartbeat = "scholarchain.adversarial.heartbeat"
  val FillDir = "scholarchain.adversarial.fill.dir"
  val FillBytes = "scholarchain.adversarial.fill.bytes"

  def appendLine(file: Path, line: String): Unit = {
    Files.createDirectories(file.getParent)
    Files.write(
      file,
      (line + "\n").getBytes(StandardCharsets.UTF_8),
      StandardOpenOption.CREATE,
      StandardOpenOption.APPEND
    )
  }
}

/** The production input format, unchanged, except that a task-side exception is written to a file
  * before it propagates. Local mode does not hand a task's exception to the client, so this is the
  * only way a test can say why a J01 task failed.
  */
class DiagnosingDblpInputFormat extends DblpRecordInputFormat {
  override def createRecordReader(
      split: InputSplit,
      context: TaskAttemptContext
  ): RecordReader[LongWritable, FramedRecord] = {
    val inner = super.createRecordReader(split, context)
    val conf = context.getConfiguration
    new RecordReader[LongWritable, FramedRecord] {
      private def guard[A](where: String)(body: => A): A =
        try body
        catch {
          case t: Throwable =>
            val trace = new StringWriter
            t.printStackTrace(new PrintWriter(trace))
            Option(conf.get(AdversarialKeys.Diagnostics)).foreach { dir =>
              AdversarialKeys.appendLine(
                Paths.get(dir).resolve("task-failure.txt"),
                where + ": " + trace
              )
            }
            throw t
        }
      def initialize(s: InputSplit, c: TaskAttemptContext): Unit =
        guard("initialize")(inner.initialize(s, c))
      def nextKeyValue(): Boolean = guard("nextKeyValue")(inner.nextKeyValue())
      def getCurrentKey: LongWritable = inner.getCurrentKey
      def getCurrentValue: FramedRecord = inner.getCurrentValue
      def getProgress: Float = inner.getProgress
      def close(): Unit = inner.close()
    }
  }
}

class AdvThrowingExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override def map(
      key: LongWritable,
      value: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = throw new IllegalStateException("adversarial mapper failure")
}

/** Ignores interrupts and keeps appending to a heartbeat file for up to 40 s. Only the end of its
  * JVM can stop it early.
  */
class AdvStubbornExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override def map(
      key: LongWritable,
      value: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = {
    val heartbeat = Paths.get(context.getConfiguration.get(AdversarialKeys.Heartbeat))
    val expiry = System.nanoTime + 40L * 1000000000L
    while (System.nanoTime < expiry) {
      AdversarialKeys.appendLine(heartbeat, System.nanoTime.toString)
      try Thread.sleep(100)
      catch { case _: InterruptedException => () }
    }
  }
}

/** Writes `FillBytes` into `FillDir` in 1 MiB steps, then waits up to 60 s, returning early on an
  * interrupt. The watchdog must see the bytes and request a kill.
  */
class AdvFillingExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  private var done = false
  override def map(
      key: LongWritable,
      value: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit =
    if (!done) {
      done = true
      val conf = context.getConfiguration
      val dir = Files.createDirectories(Paths.get(conf.get(AdversarialKeys.FillDir)))
      val total = conf.getLong(AdversarialKeys.FillBytes, 0L)
      val chunk = new Array[Byte](1024 * 1024)
      val file = dir.resolve("filler-" + System.nanoTime + ".bin")
      var written = 0L
      while (written < total) {
        Files.write(file, chunk, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        written += chunk.length
        Thread.sleep(20)
      }
      val expiry = System.nanoTime + 60L * 1000000000L
      try while (System.nanoTime < expiry) Thread.sleep(50)
      catch { case _: InterruptedException => () }
    }
}

/** A job that never runs and never completes, and ignores kill. */
final class NeverCompletingControl extends JobControl {
  @volatile var killCalls = 0
  def submit(): Unit = ()
  def isComplete: Boolean = false
  def succeeded: Boolean = false
  def kill(): Unit = killCalls += 1
  def jobId: String = "adversarial-never-completes"
  def finalState: String = "RUNNING"
  def counters: Map[String, Map[String, Long]] = Map.empty
}

/** A job that never runs, and reports complete as soon as a kill is requested. */
final class KillAcknowledgingControl extends JobControl {
  @volatile var killedAt: Long = 0L
  def submit(): Unit = ()
  def isComplete: Boolean = killedAt != 0L
  def succeeded: Boolean = false
  def kill(): Unit = if (killedAt == 0L) killedAt = System.nanoTime
  def jobId: String = "adversarial-acknowledges-kill"
  def finalState: String = if (killedAt != 0L) "KILLED" else "RUNNING"
  def counters: Map[String, Map[String, Long]] = Map.empty
}

/** A real job whose submission takes `submitMillis`, and which does not report complete until
  * `holdMillis` after its submission returned, unless a kill comes first. With a deadline that
  * starts after submission, it would succeed. With one that starts before, it times out.
  */
final class SlowSubmitControl(inner: JobControl, submitMillis: Long, holdMillis: Long)
    extends JobControl {
  @volatile var submitReturnedAt: Long = 0L
  @volatile var killedAt: Long = 0L
  def submit(): Unit = {
    Thread.sleep(submitMillis)
    inner.submit()
    submitReturnedAt = System.nanoTime
  }
  def isComplete: Boolean =
    killedAt != 0L ||
      (submitReturnedAt != 0L && System.nanoTime - submitReturnedAt >= holdMillis * 1000000L && inner.isComplete)
  def succeeded: Boolean = killedAt == 0L && inner.succeeded
  def kill(): Unit = {
    if (killedAt == 0L) killedAt = System.nanoTime
    try inner.kill()
    catch { case _: Exception => () }
  }
  def jobId: String = inner.jobId
  def finalState: String = inner.finalState
  def counters: Map[String, Map[String, Long]] = inner.counters
}

/** A submission that blocks until interrupted, which it records. */
final class BlockingSubmitControl extends JobControl {
  val interrupted = new AtomicLong(0L)
  private val never = new CountDownLatch(1)
  def submit(): Unit =
    try never.await()
    catch {
      case e: InterruptedException =>
        interrupted.incrementAndGet()
        throw e
    }
  def isComplete: Boolean = false
  def succeeded: Boolean = false
  def kill(): Unit = ()
  def jobId: String = "adversarial-blocked-submission"
  def finalState: String = "UNSUBMITTED"
  def counters: Map[String, Map[String, Long]] = Map.empty
}

/** A real job, with one counter of its report shifted by `delta`. */
final class CounterSkewControl(inner: JobControl, counter: CounterName, delta: Long)
    extends JobControl {
  def submit(): Unit = inner.submit()
  def isComplete: Boolean = inner.isComplete
  def succeeded: Boolean = inner.succeeded
  def kill(): Unit = inner.kill()
  def jobId: String = inner.jobId
  def finalState: String = inner.finalState
  def counters: Map[String, Map[String, Long]] = {
    val all = inner.counters
    val group = all.getOrElse(counter.group, Map.empty)
    all.updated(
      counter.group,
      group.updated(counter.name, group.getOrElse(counter.name, 0L) + delta)
    )
  }
}

/** A real job that succeeds physically and then reports failure. */
final class ReportsFailureControl(inner: JobControl) extends JobControl {
  def submit(): Unit = inner.submit()
  def isComplete: Boolean = inner.isComplete
  def succeeded: Boolean = false
  def kill(): Unit = inner.kill()
  def jobId: String = inner.jobId
  def finalState: String = "FAILED"
  def counters: Map[String, Map[String, Long]] = inner.counters
}

/** Seams for one job name: `control` wraps that job only, and `customize` edits that job only. */
object AdversarialSeams {
  def forJob(
      name: String,
      control: JobControl => JobControl = identity,
      customize: Job => Unit = _ => ()
  ): PipelineSeams = {
    PipelineSeams(
      job => {
        val real = new HadoopJobControl(job)
        if (job.getJobName == name) control(real) else real
      },
      (jobName, job) => if (jobName == name) customize(job)
    )
  }

  def diagnosing(dir: Path): PipelineSeams =
    forJob(
      JobNames.Extract,
      customize = { job =>
        job.setInputFormatClass(classOf[DiagnosingDblpInputFormat])
        job.getConfiguration.set(AdversarialKeys.Diagnostics, dir.toString)
      }
    )

  def setConf(job: Job, values: (String, String)*): Unit = {
    val conf: Configuration = job.getConfiguration
    values.foreach { case (k, v) => conf.set(k, v) }
  }
}
