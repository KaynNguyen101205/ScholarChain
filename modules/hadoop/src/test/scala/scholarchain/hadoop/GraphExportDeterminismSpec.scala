package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ExportTable, GraphExportContent, UnsignedUtf8, WireJson, WireValue}

import GraphExportTestSupport.*

// Determinism of J09 (12 section 6.3), for the two variants this module performs. Variant (a),
// two upstream RunIds with one label compared after masking, is test-engineer's
// GraphExportMaskedDeterminismAdversarialSpec (4J-E), not this spec and not
// GraphExportExpectedSpec, which runs pinned RunIds only and compares them with the frozen oracle.
// Masked equality is not byte identity. Here: pinned RunIds throughout; SYNTHETIC seed fixture.
//   (b) reducers 1 and 2 for both the upstream and J09: the unmasked sorted line multisets of every
//       table and partition are equal, `content` is byte-equal, and `run` is compared for shape.
//   (c) the same run repeated with equal reducer counts: as (b), and every part file is
//       byte-identical, with an equal `files` list and job-completion hash.
// Fields not compared byte for byte, and why: `run.upstream.runOutcomeSha256` and
// `run.upstream.runManifestSha256` (the upstream outcome and manifest hold clock values and run
// paths), and in (b) `run.files` (the part-file split depends on the reducer count).
class GraphExportDeterminismSpec extends AnyFunSuite {

  private val upstreamId = runIdOf("run-0000000000000000000000004a0b0d01")
  private val exportId = runIdOf("run-0000000000000000000000004a0b0e01")

  private def pinned(name: String, reducers: Int): GraphExportPublished = {
    val up = dblpRun(name + "-up", run = upstreamId, reducers = reducers)
    val r = runExport(name, up.runDir, up.runId, run = exportId, reducers = reducers)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    published(r)
  }

  private def content(p: GraphExportPublished): String =
    WireJson.render(GraphExportContent.toWire(p.manifest.content))

  private def contentAsWritten(p: GraphExportPublished): String = {
    val tree = WireJson
      .parse(text(java.nio.file.Path.of(p.exportRoot.toUri).resolve("graph-export-manifest.json")))
      .toOption
      .get
    tree match {
      case WireValue.WObject(fields) => WireJson.render(fields.find(_._1 == "content").get._2)
      case _                         => ""
    }
  }

  private def multisets(p: GraphExportPublished): Map[(ExportTable, String), Vector[String]] =
    ExportTable.values.flatMap { t =>
      tableLines(p, t).map { case (label, lines) => (t, label) -> UnsignedUtf8.sorted(lines) }
    }.toMap

  private def shape(v: WireValue): WireValue = v match {
    case WireValue.WObject(fields) => WireValue.WObject(fields.map { case (k, x) => k -> shape(x) })
    case WireValue.WArray(items)   => WireValue.WArray(items.take(1).map(shape))
    case _                         => WireValue.WNull
  }

  private def runShape(p: GraphExportPublished): WireValue =
    shape(scholarchain.domain.GraphExportRun.toWire(p.manifest.run))

  private lazy val one = pinned("det-r1", 1)
  private lazy val two = pinned("det-r2", 2)
  private lazy val again = pinned("det-r2-again", 2)

  test("(b) reducers 1 and 2: equal line multisets per table and partition, byte-equal content") {
    assertResult(multisets(one))(multisets(two))
    assertResult(content(one))(content(two))
    assertResult(contentAsWritten(one))(contentAsWritten(two))
    assertResult(runShape(one))(runShape(two))
    assertResult(one.manifest.run.exportRunId.value)(two.manifest.run.exportRunId.value)
    assertResult(one.manifest.run.upstream.runId.value)(two.manifest.run.upstream.runId.value)
  }

  test(
    "(c) repeated with equal reducers: byte-identical part files, files list and job completion"
  ) {
    def parts(p: GraphExportPublished): Vector[(String, Vector[Byte])] =
      p.manifest.run.files.map(f =>
        f.path -> Files
          .readAllBytes(java.nio.file.Path.of(p.exportRoot.toUri).resolve(f.path))
          .toVector
      )
    assertResult(parts(two))(parts(again))
    assertResult(two.manifest.run.files)(again.manifest.run.files)
    assertResult(two.manifest.run.exportJobCompletionSha256)(
      again.manifest.run.exportJobCompletionSha256
    )
    assertResult(two.manifest.run.upstream.jobCompletionSha256s)(
      again.manifest.run.upstream.jobCompletionSha256s
    )
    assertResult(contentAsWritten(two))(contentAsWritten(again))
    assertResult(multisets(two))(multisets(again))
  }
}
