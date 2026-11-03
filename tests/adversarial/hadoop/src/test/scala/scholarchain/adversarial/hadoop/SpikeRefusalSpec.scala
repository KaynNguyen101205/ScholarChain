package scholarchain.adversarial.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths}
import java.util.UUID

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop.spike.{LocalJobSpike, SpikeRefused}

import AdversarialHadoopSupport._

// Refusals of the spike. Every case also checks that no job started and nothing was written.
class SpikeRefusalSpec extends AnyFunSuite {

  private val stated = Vector("alpha beta alpha", "omega beta alpha", "zeta")
  private val deadline = LocalJobSpike.DefaultDeadline

  private def outsideName = s"adversarial-outside-${UUID.randomUUID}"

  private def refused(workDir: Path, lines: Seq[String] = stated): SpikeRefused = {
    val before = RefusalProbeMapper.setups.get
    val thrown = intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, lines, classOf[RefusalProbeMapper], deadline)
    }
    assertResult(before, "a refused run started a mapper")(RefusalProbeMapper.setups.get)
    thrown
  }

  private def absent(path: Path): Boolean = !Files.exists(path, LinkOption.NOFOLLOW_LINKS)

  private def withOutsideDirectory(body: Path => Unit): Unit = {
    val outside = Files.createTempDirectory("scholarchain-adversarial-")
    try {
      body(outside)
      assertResult(Set.empty)(entryNames(outside))
    } finally Files.deleteIfExists(outside)
    ()
  }

  // ---- existing output path -------------------------------------------------------------------

  test("an existing output directory is refused and left untouched") {
    val workDir = freshWorkDir("refusal-existing-output")
    val output = Files.createDirectories(LocalJobSpike.outputDir(workDir))
    val sentinel = output.resolve("sentinel")
    Files.write(sentinel, "keep me".getBytes(StandardCharsets.UTF_8))
    refused(workDir)
    assertResult("keep me")(fileText(sentinel))
    assertResult(Set("sentinel"))(entryNames(output))
    assertResult(Set("output"))(entryNames(workDir))
  }

  test("an existing empty output directory is refused") {
    val workDir = freshWorkDir("refusal-empty-output")
    Files.createDirectories(LocalJobSpike.outputDir(workDir))
    refused(workDir)
    assertResult(Set("output"))(entryNames(workDir))
  }

  test("a plain file at the output path is refused") {
    val workDir = Files.createDirectories(freshWorkDir("refusal-output-file"))
    Files.write(LocalJobSpike.outputDir(workDir), "keep me".getBytes(StandardCharsets.UTF_8))
    refused(workDir)
    assertResult("keep me")(fileText(LocalJobSpike.outputDir(workDir)))
  }

  test("a dangling symbolic link at the output path is refused") {
    val workDir = Files.createDirectories(freshWorkDir("refusal-output-link"))
    Files.createSymbolicLink(LocalJobSpike.outputDir(workDir), workDir.resolve("nowhere"))
    refused(workDir)
    assertResult(Set("output"))(entryNames(workDir))
  }

  test("runVerified and main refuse an existing output path too") {
    val workDir = freshWorkDir("refusal-output-entry-points")
    Files.createDirectories(LocalJobSpike.outputDir(workDir))
    val discard = new PrintStream(new ByteArrayOutputStream, true, StandardCharsets.UTF_8)
    intercept[SpikeRefused] {
      LocalJobSpike.runVerified(workDir, stated, classOf[RefusalProbeMapper], deadline, discard)
    }
    intercept[SpikeRefused](LocalJobSpike.main(Array(workDir.toString)))
    assertResult(Set("output"))(entryNames(workDir))
  }

  test("running twice on one work directory is refused the second time") {
    val workDir = freshWorkDir("refusal-second-run")
    assert(LocalJobSpike.run(workDir, stated, classOf[RefusalProbeMapper], deadline).succeeded)
    val partZero = LocalJobSpike.outputDir(workDir).resolve("part-r-00000")
    val first = fileText(partZero)
    val modified = Files.getLastModifiedTime(partZero)
    refused(workDir)
    assertResult(first)(fileText(partZero))
    assertResult(modified)(Files.getLastModifiedTime(partZero))
  }

  // ---- work directory outside the target ------------------------------------------------------

  test("a work directory in the system temporary directory is refused") {
    val outside = Paths.get(sys.props("java.io.tmpdir")).toAbsolutePath.resolve(outsideName)
    refused(outside)
    assert(absent(outside))
  }

  test("a sibling that only shares the target directory's name as a prefix is refused") {
    val outside = hadoopTarget.resolveSibling(s"target-$outsideName")
    refused(outside)
    refused(outside.resolve("work"))
    assert(absent(outside))
  }

  test("a path that leaves the target through .. is refused") {
    val name = outsideName
    val direct = hadoopTarget.resolve("..").resolve(name)
    val deeper =
      hadoopTarget.resolve("adversarial-hadoop").resolve("..").resolve("..").resolve(name)
    refused(direct)
    refused(deeper)
    assert(absent(hadoopTarget.resolveSibling(name)))
  }

  test("the target directory itself is refused") {
    refused(hadoopTarget)
    assert(Files.isDirectory(hadoopTarget))
    assert(!Files.exists(LocalJobSpike.outputDir(hadoopTarget)))
    assert(!Files.exists(hadoopTarget.resolve("input")))
  }

  test("a relative work directory is refused, even one that names the target") {
    refused(Paths.get(s"modules/hadoop/target/$outsideName"))
    refused(Paths.get(outsideName))
  }

  test("a symbolic link inside the target that leaves it is refused") {
    withOutsideDirectory { outside =>
      val link = freshWorkDir("refusal-link")
      Files.createSymbolicLink(link, outside)
      refused(link)
    }
  }

  test("a fresh path below a link that leaves the target is refused") {
    withOutsideDirectory { outside =>
      val link = freshWorkDir("refusal-link-parent")
      Files.createSymbolicLink(link, outside)
      refused(link.resolve("child"))
      refused(link.resolve("child").resolve("grandchild"))
    }
  }

  // Refusals are SpikeRefused, so a caller can tell a refused run from a broken one. This test
  // stays strict on that type. The next one states what holds whatever is thrown.
  test("a dangling symbolic link that points outside the target is refused") {
    withOutsideDirectory { outside =>
      val link = freshWorkDir("refusal-dangling-link")
      val destination = outside.resolve("not-there")
      Files.createSymbolicLink(link, destination)
      refused(link)
      assert(absent(destination))
    }
  }

  test("a dangling symbolic link fails closed: no mapper starts and nothing is written") {
    withOutsideDirectory { outside =>
      val link = freshWorkDir("refusal-dangling-closed")
      val destination = outside.resolve("not-there")
      Files.createSymbolicLink(link, destination)
      val before = RefusalProbeMapper.setups.get
      intercept[Exception] {
        LocalJobSpike.run(link, stated, classOf[RefusalProbeMapper], deadline)
      }
      assertResult(before)(RefusalProbeMapper.setups.get)
      assert(absent(destination))
    }
  }

  // ---- bounds and arguments -------------------------------------------------------------------

  test("a deadline that is not positive is refused") {
    val workDir = freshWorkDir("refusal-deadline")
    intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, stated, classOf[RefusalProbeMapper], Duration.Zero)
    }
    intercept[SpikeRefused] {
      LocalJobSpike.run(workDir, stated, classOf[RefusalProbeMapper], FiniteDuration(-1L, SECONDS))
    }
    assert(absent(workDir))
  }

  test("input above the bound is refused before anything is written") {
    val workDir = freshWorkDir("refusal-input-bound")
    refused(workDir, Vector("a" * 4096)) // 4097 bytes with its newline
    assert(absent(workDir))
  }

  test("main refuses a wrong argument count") {
    intercept[SpikeRefused](LocalJobSpike.main(Array.empty))
    intercept[SpikeRefused](LocalJobSpike.main(Array("one", "two")))
  }
}
