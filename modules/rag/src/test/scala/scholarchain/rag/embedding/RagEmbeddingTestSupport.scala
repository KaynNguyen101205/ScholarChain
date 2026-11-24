package scholarchain.rag.embedding

// rag-test-only support. Synthetic data only.

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.Comparator

import scholarchain.domain.{InstitutionId, ResearcherId, RunId, TimeWindow, TopicId, WorkId}

object RagEmbeddingTestSupport {

  def right[A, B](e: Either[A, B]): B = e match {
    case Right(b) => b
    case Left(a)  => throw new AssertionError("expected Right, got Left(" + a + ")")
  }

  def left[A, B](e: Either[A, B]): A = e match {
    case Left(a)  => a
    case Right(b) => throw new AssertionError("expected Left, got Right(" + b + ")")
  }

  def runId(n: Int): RunId = right(RunId.parse("run-" + f"$n%032x"))

  private def hex(n: Int): String = f"$n%032x"

  def researcher(n: Int): LabeledResearcher =
    LabeledResearcher(right(ResearcherId.parse("scr1:" + hex(n))), "Synthetic Researcher R" + n)
  def topic(n: Int): LabeledTopic =
    LabeledTopic(right(TopicId.parse("sct1:" + hex(n))), "Synthetic Topic T" + n)
  def institution(n: Int): LabeledInstitution =
    LabeledInstitution(right(InstitutionId.parse("sci1:" + hex(n))), "Synthetic Institution I" + n)
  def work(n: Int): LabeledWork =
    LabeledWork(right(WorkId.parse("scw1:" + hex(n))), "Synthetic Work W" + n)

  val window: Option[TimeWindow] = Some(right(TimeWindow.create(2015, 2020)))

  def fixture: LoadedFixture = right(FixtureV1.load())

  def fixtureUnits(run: RunId): Vector[FixtureWorkUnit] = right(FixtureV1.workUnits(fixture, run))

  def newStateDir(): Path = Files.createTempDirectory("p8l1-rag-test-")

  def deleteRecursively(dir: Path): Unit =
    if (Files.exists(dir)) {
      val stream = Files.walk(dir)
      try stream.sorted(Comparator.reverseOrder[Path]()).forEach(p => Files.delete(p))
      finally stream.close()
    }

  def withState[A](body: Path => A): A = {
    val dir = newStateDir()
    try body(dir)
    finally deleteRecursively(dir)
  }

  /** Runs the entry point in-process and returns (exit code, full output). */
  def runMain(args: String*): (Int, String) = {
    val bytes = new ByteArrayOutputStream()
    val out = new PrintStream(bytes, true, "UTF-8")
    val code = LocalEmbeddingMain.run(args.toVector, out)
    out.flush()
    (code, new String(bytes.toByteArray, StandardCharsets.UTF_8))
  }

  /** The JSON summary between the markers. */
  def summary(output: String): ujson.Value = {
    val begin = output.indexOf(LocalEmbeddingMain.BeginMarker)
    val end = output.indexOf(LocalEmbeddingMain.EndMarker)
    assert(begin >= 0 && end > begin, "no summary in output:\n" + output)
    ujson.read(output.substring(begin + LocalEmbeddingMain.BeginMarker.length, end))
  }

  def floatsLiteral(v: Vector[Float]): String = v.map(f => f.toString + "f").mkString(", ")
}
