package scholarchain.hadoop

import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// Repairs D2 and D3: no path that Hadoop would split, re-encode or substitute reaches it. Each run
// here is refused before it writes anything, so the bad directories never come to exist, and the
// JVM's working directory gains nothing.
class RunPathSafetySpec extends AnyFunSuite {

  private def entriesOf(directory: Path): Set[String] =
    scala.util.Using.resource(Files.list(directory))(
      _.iterator.asScala.map(_.getFileName.toString).toSet
    )

  private val workingDirectory = Paths.get("").toAbsolutePath

  private def assertUnsafe(result: PipelineResult, role: String, character: Char): Unit = {
    assertResult(RunOutcome.Refused, result.detail)(result.outcome)
    assertResult(2)(result.outcome.exitCode)
    result.refusal match {
      case Some(UnsafeRunPath(found, _, detail)) =>
        assertResult(role)(found)
        assert(detail.contains(f"U+${character.toInt}%04X"), detail)
      case other => fail(other.toString)
    }
    assertResult(Vector.empty)(result.jobs)
  }

  test("a comma in the run root is refused before any write, naming the character") {
    val before = entriesOf(workingDirectory)
    val base = freshRoot("comma")
    val input = writeInput(base, "input.xml", utf8(doc(inproceedings("a/1"))))
    val runRoot = base.resolve("run,root")
    val result = DblpPipeline.run(params(base, input).copy(runRoot = runRoot))
    assertUnsafe(result, "run directory", ',')
    assert(!Files.exists(runRoot), "nothing was created under the run root")
    assertResult(before)(entriesOf(workingDirectory))
  }

  test("a space in the run root is refused before any write, naming the character") {
    val before = entriesOf(workingDirectory)
    val base = freshRoot("space")
    val input = writeInput(base, "input.xml", utf8(doc(inproceedings("a/1"))))
    val runRoot = base.resolve("run root")
    val result = DblpPipeline.run(params(base, input).copy(runRoot = runRoot))
    assertUnsafe(result, "run directory", ' ')
    assert(!Files.exists(runRoot))
    assertResult(before)(entriesOf(workingDirectory))
  }

  test("an input or a declarations file with an unsafe character is refused before any write") {
    val base = freshRoot("unsafe-input")
    Vector("in put.xml" -> ' ', "in,put.xml" -> ',', "in$put.xml" -> '$').foreach {
      case (name, character) =>
        val input = writeInput(base, name, utf8(doc(inproceedings("a/1"))))
        val runRoot = base.resolve("runs-" + character.toInt)
        val result = DblpPipeline.run(params(base, input).copy(runRoot = runRoot))
        assertUnsafe(result, "input", character)
        assert(!Files.exists(runRoot), name)
    }
    val input = writeInput(base, "input.xml", utf8(doc(inproceedings("a/1"))))
    val declarations = writeInput(base, "decl arations.dtd", utf8("<!ENTITY a \"b\">"))
    val runRoot = base.resolve("runs-declarations")
    val result =
      DblpPipeline.run(
        params(base, input, declarations = Some(declarations)).copy(runRoot = runRoot)
      )
    assertUnsafe(result, "declarations file", ' ')
    assert(!Files.exists(runRoot))
  }

  test("each other unsafe character in a run root is refused too") {
    val base = freshRoot("unsafe-chars")
    val input = writeInput(base, "input.xml", utf8(doc(inproceedings("a/1"))))
    Vector('%', '$', ':', '{', '*', '?', '#', '\\', 'é', '\t').foreach { character =>
      val runRoot = base.resolve("run" + character + "root")
      val result = DblpPipeline.run(params(base, input).copy(runRoot = runRoot))
      assertUnsafe(result, "run directory", character)
      assert(!Files.exists(runRoot), character.toString)
    }
  }

  test("the rule itself: absolute, and only ASCII letters, digits and / . _ - =") {
    assertResult(None)(HadoopPathSafety.check("x", Paths.get("/a/b-c_d.e/snapshot=s/run=r")))
    assert(HadoopPathSafety.check("x", Paths.get("relative/path")).isDefined)
    HadoopPathSafety.check("x", Paths.get("/a/b c")) match {
      case Some(UnsafeRunPath("x", 4L, detail)) => assert(detail.contains("U+0020 ' '"), detail)
      case other                                => fail(other.toString)
    }
    HadoopPathSafety.check("x", Paths.get("/a/é")) match {
      case Some(UnsafeRunPath(_, 3L, detail)) => assert(detail.contains("U+00E9"), detail)
      case other                              => fail(other.toString)
    }
  }

  test("a safe run path still runs, and every scratch path lies under the run directory") {
    val base = freshRoot("safe")
    val input = writeInput(base, "input.xml", utf8(doc(inproceedings("a/1"))))
    val result = DblpPipeline.run(params(base, input))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    val conf = LocalJobConfig.forRun(result.runDir)
    Vector(
      "hadoop.tmp.dir",
      "mapreduce.cluster.local.dir",
      "mapreduce.jobtracker.staging.root.dir",
      "mapreduce.cluster.temp.dir"
    ).foreach { key =>
      val value = Paths.get(conf.get(key))
      assert(value.isAbsolute, key)
      assert(value.startsWith(result.runDir), key)
      assertResult(None, key)(HadoopPathSafety.check(key, value))
    }
  }
}
