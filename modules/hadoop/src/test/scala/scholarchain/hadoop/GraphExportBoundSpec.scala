package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue

import GraphExportTestSupport.*

// The 64 MiB rule of 19 S-5 and 20 E1, on both sides. The gate (G6) sums only the listed
// `files[].bytes`, with `Math.addExact`, before any listed file is opened: exactly 67,108,864 is
// accepted, one byte more is EXPORT_LIMIT_EXCEEDED, and an overflow (1,024 x 2^53 = 2^63) takes the
// ArithmeticException path to the same code. J09 checks `maxExportBytes` after its line-count
// invariants and before the masked digest: above it the run ends BOUND_EXCEEDED, bound
// MAX_EXPORT_BYTES, with nothing staged; exactly at it the run succeeds; a `maxExportBytes` above
// the gate's bound is REFUSED INVALID_PARAMETER. SYNTHETIC seed-fixture runs.
class GraphExportBoundSpec extends AnyFunSuite {

  private val Bound = GraphExportLimits.MaxListedExportBytes
  private val TwoTo53 = 1L << 53

  private lazy val upstream = dblpRun("bound-up")
  private lazy val honest = {
    val r = runExportOf("bound-export", upstream)
    assert(r.outcome == RunOutcome.Succeeded, r.detail)
    r
  }

  test("the shared summation: equality accepted, above refused, overflow refused") {
    assertResult(67108864L)(Bound)
    assertResult(Some(Bound))(GraphExportLimits.listedBytes(Vector(Bound - 10L, 10L)))
    assert(GraphExportLimits.withinLimit(Vector(Bound - 10L, 10L), Bound))
    assert(!GraphExportLimits.withinLimit(Vector(Bound - 10L, 11L), Bound))
    // E1: 1,024 values of 2^53 sum to 2^63, above Long.MaxValue: the ArithmeticException path.
    assertResult(None)(GraphExportLimits.listedBytes(Vector.fill(1024)(TwoTo53)))
    assert(!GraphExportLimits.withinLimit(Vector.fill(1024)(TwoTo53), Bound))
    // Two values of 2^53 stay a plain above-bound case: the sum exists and is compared.
    assertResult(Some(2L * TwoTo53))(GraphExportLimits.listedBytes(Vector(TwoTo53, TwoTo53)))
    assert(!GraphExportLimits.withinLimit(Vector(TwoTo53, TwoTo53), Bound))
    assertResult(Some(0L))(GraphExportLimits.listedBytes(Vector.empty))
  }

  private def j(path: Any*): List[Any] = path.toList

  private def listedSum(d: Path): Long = manifestOf(d).run.files.map(_.bytes).sum

  /** One listed file's `bytes` set so the listed sum is `total`, the outcome rebound. */
  private def sumTo(d: Path, total: Long): Unit = {
    val m = manifestOf(d)
    val first = m.run.files.head.bytes
    editManifest(d, outcomeToo = true)(
      at(j("run", "files", 0, "bytes"), _ => num(first + (total - listedSum(d))))
    )
  }

  test("G6: exactly 67,108,864 listed bytes passes G6 (and fails at G8); 67,108,865 does not") {
    val equal = copyExport(honest, "g6-equal")
    sumTo(equal, Bound)
    assertResult(Bound)(listedSum(equal))
    assertResult(Some(PublicationRefusal.ExportFileMismatch))(reasonOf(open(equal, honest.runId)))
    val above = copyExport(honest, "g6-above")
    sumTo(above, Bound + 1L)
    assertResult(Some(PublicationRefusal.ExportLimitExceeded))(reasonOf(open(above, honest.runId)))
  }

  test("G6 before G7: an unlisted name and an above-bound listed sum give EXPORT_LIMIT_EXCEEDED") {
    val unlisted = copyExport(honest, "g6-g7-unlisted")
    Files.write(exportRoot(unlisted).resolve("extra.txt"), "x".getBytes("UTF-8"))
    assertResult(Some(PublicationRefusal.UnlistedFile))(reasonOf(open(unlisted, honest.runId)))
    val both = copyExport(honest, "g6-g7-both")
    Files.write(exportRoot(both).resolve("extra.txt"), "x".getBytes("UTF-8"))
    sumTo(both, Bound + 1L)
    assertResult(Some(PublicationRefusal.ExportLimitExceeded))(reasonOf(open(both, honest.runId)))
  }

  /** Adds `count` valid extra file entries of `bytes` each under the first works partition. */
  private def extraFiles(d: Path, count: Int, bytes: Long): Unit = {
    val m = manifestOf(d)
    val works = m.run.files.find(_.table == scholarchain.domain.ExportTable.Works).get
    val dir = works.path.substring(0, works.path.lastIndexOf('/'))
    val extra = (0 until count).map { i =>
      WireValue.WObject(
        Vector(
          "table" -> str("works"),
          "path" -> str(f"$dir/part-r-${10000 + i}%05d"),
          "bytes" -> num(bytes),
          "sha256" -> str("sha256:" + "c" * 64)
        )
      )
    }
    editManifest(d, outcomeToo = true)(
      at(
        j("run", "files"),
        {
          case WireValue.WArray(items) => WireValue.WArray(items ++ extra)
          case other                   => other
        }
      )
    )
  }

  test("G6 through a valid synthetic manifest: 1,024 x 2^53 overflows; 2 x 2^53 is above") {
    val overflow = copyExport(honest, "g6-overflow")
    extraFiles(overflow, 1024, TwoTo53)
    assertResult(Some(PublicationRefusal.ExportLimitExceeded))(
      reasonOf(open(overflow, honest.runId))
    )
    assertResult(None)(GraphExportLimits.listedBytes(manifestOf(overflow).run.files.map(_.bytes)))
    val above = copyExport(honest, "g6-two")
    extraFiles(above, 2, TwoTo53)
    assertResult(Some(PublicationRefusal.ExportLimitExceeded))(reasonOf(open(above, honest.runId)))
    assert(GraphExportLimits.listedBytes(manifestOf(above).run.files.map(_.bytes)).isDefined)
  }

  test(
    "J09: maxExportBytes equal to the export's bytes succeeds; one byte less is BOUND_EXCEEDED"
  ) {
    val exact = honest.exportBytes.get
    assertResult(published(honest).manifest.run.files.map(_.bytes).sum)(exact)
    val equal = runExportOf("j09-equal", upstream, bounds = testBounds.copy(maxExportBytes = exact))
    assertResult(RunOutcome.Succeeded, equal.detail)(equal.outcome)
    val below =
      runExportOf("j09-below", upstream, bounds = testBounds.copy(maxExportBytes = exact - 1L))
    assertResult(RunOutcome.BoundExceeded, below.detail)(below.outcome)
    assertResult(4)(below.outcome.exitCode)
    assertResult(Some(GraphExportBoundKind.MaxExportBytes))(below.boundKind)
    assertResult(GraphExportPipeline.NotStagedState)(below.exportRunCompletion)
    assert(!below.exportPublished)
    assert(!Files.exists(stagedPath(below.runDir)) && !Files.exists(manifestPath(below.runDir)))
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(below)))
    val outcome = text(outcomePath(below.runDir))
    assert(outcome.contains("\"outcome\":\"BOUND_EXCEEDED\""), outcome)
    assert(outcome.contains("\"boundKind\":\"MAX_EXPORT_BYTES\""), outcome)
  }

  test("J09: maxExportBytes above the gate's bound is REFUSED INVALID_PARAMETER, nothing written") {
    val root = PipelineTestSupport.freshRoot("j09-param")
    val r = GraphExportPipeline.run(
      params(
        root,
        upstream.runDir,
        upstream.runId,
        bounds = testBounds.copy(maxExportBytes = Bound + 1L)
      )
    )
    assertResult(Some("INVALID_PARAMETER"))(r.refusal)
    assert(!Files.exists(root.resolve("export-runs")))
  }
}
