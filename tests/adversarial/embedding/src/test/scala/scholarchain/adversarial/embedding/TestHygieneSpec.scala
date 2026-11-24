package scholarchain.adversarial.embedding

import java.nio.file.{Files, Path, Paths}

import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters._

import org.scalatest.{Args, Reporter}
import org.scalatest.events.{Event, TestFailed, TestSucceeded}
import org.scalatest.funsuite.AnyFunSuite

// Work order P8-T2, items N2 and N3. Claims attacked, about this test tree's own harness: a child
// JVM that never exits cannot hang the build, because its output is drained apart from the
// timeout, and it is destroyed and reported on timeout; a child writing more than a pipe buffer
// completes; temporary state lives under the build's target directory and is deleted after each
// suite, also when a test fails, without touching directories the suite did not create.
class TestHygieneSpec extends AnyFunSuite with TempDirs {

  private def systemTempP8t1: Set[String] = {
    val tmp = Paths.get(System.getProperty("java.io.tmpdir"))
    val s = Files.list(tmp)
    try
      s.iterator()
        .asScala
        .map(_.getFileName.toString)
        .filter(_.startsWith("p8t1-"))
        .toSet
    finally s.close()
  }

  test(
    "claim: a child JVM that never exits is destroyed at the timeout and reported, not awaited"
  ) {
    val dir = tempDir("child-hang")
    val started = System.nanoTime()
    val e = intercept[AssertionError] {
      ChildProcess.runWithTimeout(15L, dir.toString, "1", "adv-model-a", "hang")
    }
    val seconds = (System.nanoTime() - started) / 1e9
    assert(seconds >= 15.0, s"returned after $seconds s, before the timeout")
    assert(seconds < 120.0, s"took $seconds s for a 15 s timeout")
    val msg = e.getMessage
    assert(msg.contains("did not finish in 15 s"), msg)
    assert(msg.contains("terminated: true"), msg)
    assert(msg.contains(ChildIngestMain.Hanging), "output read before the timeout:\n" + msg)
    val pid = """pid (\d+)""".r.findFirstMatchIn(msg).map(_.group(1).toLong)
    assert(pid.isDefined, msg)
    val handle = ProcessHandle.of(pid.get)
    assert(!handle.isPresent || !handle.get.isAlive, s"child pid ${pid.get} is still alive")
  }

  test("claim: a child writing 1 MiB, more than any pipe buffer, completes with all its output") {
    val dir = tempDir("child-flood")
    val n = 1 << 20
    val r = ChildProcess.runWithTimeout(120L, dir.toString, "1", "adv-model-a", "flood-" + n)
    assert(r.exit == 0, r.output.take(2000))
    assert(r.output.length == n)
    assert(r.output.endsWith("y" * (n % 100)))
  }

  private final class Observed extends Reporter {
    val events = ArrayBuffer.empty[Event]
    def apply(e: Event): Unit = synchronized(events += e)
  }

  test("claim: temp state is under target, and each suite root is deleted after a passing suite") {
    val tmpBefore = systemTempP8t1
    val mine = tempDir("survivor")
    Files.write(mine.resolve("keep.txt"), "kept".getBytes("UTF-8"))
    var seen: Vector[Path] = Vector.empty
    val inner = new AnyFunSuite with TempDirs {
      test("inner creates state") {
        val a = tempDir("inner-a")
        val b = tempDir("inner-b")
        Files.createDirectories(a.resolve("nested/deeper"))
        Files.write(a.resolve("nested/deeper/f.bin"), Array[Byte](1, 2, 3))
        Files.write(b.resolve("g.txt"), "synthetic".getBytes("UTF-8"))
        seen = Vector(a, b)
      }
    }
    val rep = new Observed
    val status = inner.run(None, Args(rep))
    assert(status.succeeds())
    assert(rep.events.exists(_.isInstanceOf[TestSucceeded]))
    assert(seen.size == 2)
    seen.foreach { p =>
      val abs = p.toAbsolutePath.normalize
      assert(abs.iterator().asScala.exists(_.toString == "target"), abs.toString)
      assert(abs.iterator().asScala.exists(_.toString == TempDirs.RootName), abs.toString)
      assert(!Files.exists(p), "not deleted: " + p)
      assert(!Files.exists(p.getParent), "suite root not deleted: " + p.getParent)
    }
    assert(Files.isDirectory(TempDirs.base), "the shared base must stay")
    assert(new String(Files.readAllBytes(mine.resolve("keep.txt")), "UTF-8") == "kept")
    assert(systemTempP8t1 == tmpBefore, "a p8t1- directory appeared in the system temp directory")
  }

  test("claim: a suite root is deleted after a failing or throwing suite too") {
    var seen: Vector[Path] = Vector.empty
    val inner = new AnyFunSuite with TempDirs {
      test("inner fails") {
        val a = tempDir("inner-fail")
        Files.write(a.resolve("f.txt"), "synthetic".getBytes("UTF-8"))
        seen :+= a
        fail("deliberate inner failure")
      }
      test("inner throws") {
        val a = tempDir("inner-throw")
        seen :+= a
        throw new IllegalStateException("deliberate inner exception")
      }
    }
    val rep = new Observed
    val status = inner.run(None, Args(rep))
    assert(!status.succeeds())
    assert(rep.events.count(_.isInstanceOf[TestFailed]) == 2, rep.events.toString)
    assert(seen.size == 2)
    seen.foreach { p =>
      assert(!Files.exists(p), "not deleted after a failure: " + p)
      assert(!Files.exists(p.getParent), "suite root not deleted after a failure: " + p.getParent)
    }
  }
}
