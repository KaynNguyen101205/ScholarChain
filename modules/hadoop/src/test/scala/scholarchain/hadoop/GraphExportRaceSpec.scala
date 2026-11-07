package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FSDataInputStream, FileSystem, FilterFileSystem, Path => HadoopPath}
import org.scalatest.funsuite.AnyFunSuite

import GraphExportTestSupport.*

/** A test-only file system over the raw local one that changes one file between two reads of one
  * gate call, deterministically: from its `goneFromExists`-th `exists` call on, the file is absent;
  * from its `replaceFromOpen`-th `open` on, the file reads as the bytes of `replacement`. It is a
  * `FilterFileSystem`, not a `LocalFileSystem`, so `PublicationIo.raw` passes it through unchanged.
  * It counts the calls on the file, so an honest pass first measures where the last read falls.
  */
final class RereadFileSystem(raw: FileSystem, target: Path) extends FilterFileSystem(raw) {
  private val name = target.toAbsolutePath.normalize.toString
  var existsCalls = 0
  var opens = 0
  var goneFromExists: Int = Int.MaxValue
  var replaceFromOpen: Int = Int.MaxValue
  var replacement: Path = null

  private def isTarget(f: HadoopPath): Boolean = f.toUri.getPath == name

  override def exists(f: HadoopPath): Boolean =
    if (!isTarget(f)) super.exists(f)
    else {
      existsCalls += 1
      if (existsCalls >= goneFromExists) false else super.exists(f)
    }

  override def open(f: HadoopPath, bufferSize: Int): FSDataInputStream =
    if (!isTarget(f)) super.open(f, bufferSize)
    else {
      opens += 1
      if (opens >= replaceFromOpen)
        super.open(PipelineTestSupport.hadoopPath(replacement), bufferSize)
      else super.open(f, bufferSize)
    }

  override def open(f: HadoopPath): FSDataInputStream = open(f, 4096)
}

// LOW-2: UPSTREAM_CHANGED_DURING_GATE at each reachable re-read site of J09's opener
// `PublicationGate.openDblpRunForExport` (19 S-7): the run completion re-read (absent, or other
// bytes), the J07 and J08 completion hashes against the run completion's digests after `openJob`,
// and the run outcome re-read (absent, or other bytes). Each change falls between two reads of one
// gate call, placed by [[RereadFileSystem]] at the last read an honest pass measured: no sleep and
// no race. The strict re-parse of the re-read run completion is defensive and unreachable without a
// SHA-256 collision, so no case targets it. The pre-scan's REFUSED UPSTREAM_CHANGED is in
// GraphExportRefusalSpec, through the `beforePrescan` seam. SYNTHETIC seed-fixture upstream, read
// only; replacement bytes lie in fresh roots.
class GraphExportRaceSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("race-up")

  private def raw: FileSystem = FileSystem.getLocal(new Configuration()).getRaw

  private def gate(fs: FileSystem) =
    PublicationGate.openDblpRunForExport(
      fs,
      PipelineTestSupport.hadoopPath(upstream.runDir),
      upstream.runId,
      label
    )

  /** An honest gate call through the counting file system: it must pass. */
  private def measured(target: Path): RereadFileSystem = {
    val fs = new RereadFileSystem(raw, target)
    val honest = gate(fs)
    assert(honest.isRight, honest)
    fs
  }

  private def refusedChanged(fs: RereadFileSystem): PublicationRefused = {
    val r = gate(fs)
    assertResult(Some(PublicationRefusal.UpstreamChangedDuringGate), r)(reasonOf(r))
    r.left.toOption.get
  }

  /** The file absent from its last `exists` call of an honest pass on. */
  private def goneOnReread(target: Path): PublicationRefused = {
    val honest = measured(target)
    assert(honest.existsCalls >= 2, "a first read and a re-read: " + honest.existsCalls)
    val fs = new RereadFileSystem(raw, target)
    fs.goneFromExists = honest.existsCalls
    refusedChanged(fs)
  }

  /** The file read as `bytes` from its last `open` of an honest pass on. */
  private def replacedOnReread(
      name: String,
      target: Path,
      bytes: Array[Byte]
  ): PublicationRefused = {
    val honest = measured(target)
    assert(honest.opens >= 2, "a first read and a re-read: " + honest.opens)
    val side = PipelineTestSupport.freshRoot(name).resolve("replacement")
    Files.createDirectories(side.getParent)
    Files.write(side, bytes)
    val fs = new RereadFileSystem(raw, target)
    fs.replaceFromOpen = honest.opens
    fs.replacement = side
    refusedChanged(fs)
  }

  private def completionOf(job: String): Path =
    upstream.runDir.resolve(job).resolve("output").resolve(PublicationLayout.JobCompletionFile)

  test("an honest pass through the test file system is accepted, so each case changes one read") {
    assert(gate(new RereadFileSystem(raw, upstream.runDir.resolve("absent"))).isRight)
  }

  test("run-completion.json re-read: gone, or other bytes, is UPSTREAM_CHANGED_DURING_GATE") {
    val target = upstream.runDir.resolve(PublicationLayout.RunCompletionFile)
    val gone = goneOnReread(target)
    assert(gone.detail.startsWith(PublicationLayout.RunCompletionFile + " is gone"), gone.detail)
    val other =
      replacedOnReread("race-rc-bytes", target, Files.readAllBytes(target) ++ " ".getBytes("UTF-8"))
    assert(
      other.detail.startsWith(PublicationLayout.RunCompletionFile + " differs on re-read"),
      other.detail
    )
  }

  test(
    "J07 and J08: a job completion that changes before openJob is UPSTREAM_CHANGED_DURING_GATE"
  ) {
    Vector(JobNames.Team -> "J07", JobNames.Pairs -> "J08").foreach { case (job, short) =>
      val target = completionOf(job)
      // Another valid completion: openJob's own rules pass on it, only its hash differs.
      val parsed = JobCompletionCodec.parse(text(target)).get
      assert(parsed.inputs.nonEmpty, job)
      val changed = JobCompletionCodec.render(parsed.copy(inputs = Vector.empty))
      val r = replacedOnReread("race-" + short, target, changed.getBytes("UTF-8"))
      assertResult(short, job)(r.detail)
    }
  }

  test("run-outcome.json re-read: gone, or other bytes, is UPSTREAM_CHANGED_DURING_GATE") {
    val target = upstream.runDir.resolve(DblpPipeline.RunOutcomeFile)
    val gone = goneOnReread(target)
    assert(gone.detail.startsWith(DblpPipeline.RunOutcomeFile + " is gone"), gone.detail)
    val other =
      replacedOnReread(
        "race-out-bytes",
        target,
        Files.readAllBytes(target) ++ " ".getBytes("UTF-8")
      )
    assert(
      other.detail.startsWith(DblpPipeline.RunOutcomeFile + " differs on re-read"),
      other.detail
    )
  }
}
