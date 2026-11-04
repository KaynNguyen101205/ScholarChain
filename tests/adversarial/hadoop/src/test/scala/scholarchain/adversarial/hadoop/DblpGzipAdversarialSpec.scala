package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.WorkRecord
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 3, gzip, from addendum 1, on real jobs through DblpPipeline.run.
//
// Specification: design section 3 "Compressed input": `.gz` is one non-splittable split, offsets
// use DECOMPRESSED_STREAM, maxInputBytes applies to the compressed file and maxDecompressedBytes
// during the scan, any other codec is UNSUPPORTED_COMPRESSION, and a truncated stream is
// DOCUMENT_TRUNCATED. Report 03 item 8 (accepted): a corrupt stream is DOCUMENT_TRUNCATED and a
// `.gz` name on bytes that are not gzip is UNSUPPORTED_COMPRESSION. Amendment 2: uncertain content
// is never skipped silently. Addendum 1: trailing bytes after a complete document that pass
// unnoticed are a defect for hadoop-engineer.
//
// Each case prints one ADVERSARIAL-MEASURE line, so the report can state what was observed.
class DblpGzipAdversarialSpec extends AnyFunSuite {

  private val rec1 = inproceedings("gz/1", Seq("Gzip One", "Gzip Two"), "Gzip Work One")
  private val rec2 = inproceedings("gz/2", Seq("Gzip Three"), "Gzip Work Two")
  // Under dblp-slice-v2 `article` is accepted, so `www` is the rejected record type here.
  private val rejected =
    "<www key=\"gz/www\"><author>A</author><title>Not accepted</title></www>"
  private val text = documentText(Seq(rec1, rejected, rec2))
  private val plain = utf8(text)
  private val member = gzip(plain)

  private def works(run: Run): Vector[String] =
    published(run, JobNames.Extract, ExtractOutputs.Works).map { line =>
      WorkRecord.read(line).fold(e => fail(s"$e: $line"), _.sourceRecordId)
    }

  private def summary(run: Run): String = {
    val refusal = run.result.refusal.map {
      case FramingFailed(reason, offset, _) => s"FRAMING_FAILED/${reason.wire}@$offset"
      case other                            => s"${other.code}@${other.offset}"
    }
    val worksSeen = if (run.outcome == RunOutcome.Succeeded) works(run).size.toString else "-"
    s"outcome=${run.outcome.wire} exit=${run.outcome.exitCode} refusal=${refusal.getOrElse("none")} " +
      s"works=$worksSeen jobs=${run.result.jobs.size}"
  }

  private def gz(
      label: String,
      bytes: Array[Byte],
      name: String = "input.xml.gz",
      splitBytes: Long = 1L << 30,
      bounds: PipelineBounds = PipelineBounds.design
  ): Run = {
    // Directory names stay plain: a space in a run path is a separate finding, tested on its own.
    val directory = "gzip-" + label.replaceAll("[^A-Za-z0-9.]", "-")
    val run =
      runBytes(directory, bytes, fileName = name, splitBytes = splitBytes, bounds = bounds)
    measure(s"gzip case=$label bytes=${bytes.length} ${summary(run)}")
    run
  }

  private def framingReason(run: Run): Option[FramingReason] =
    run.result.refusal.collect { case FramingFailed(reason, _, _) => reason }

  test("a complete gzip member is one split with DECOMPRESSED_STREAM offsets") {
    val run = gz("control", member, splitBytes = 16L)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(Vector("gz/1", "gz/2"))(works(run).sorted)
    val m = manifest(run)
    assertResult(Some("DECOMPRESSED_STREAM"))(str(m, "offsetBasis"))
    assertResult(Some(1L))(num(m, "splits"))
    val rejects = published(run, JobNames.Extract, ExtractOutputs.Rejects)
      .map(l => RejectRecord.read(l).fold(e => fail(e.toString), identity))
    val expectedOffset =
      text.substring(0, text.indexOf(rejected)).getBytes(StandardCharsets.UTF_8).length
    assertResult(Vector((OffsetBasis.DecompressedStream, expectedOffset.toLong)))(
      rejects.map(r => (r.offsetBasis, r.offset))
    )
  }

  test("trailing bytes after a complete gzip member do not pass unnoticed") {
    val trailers = Vector(
      "one byte" -> Array[Byte]('G'.toByte),
      "eight bytes" -> Array.fill[Byte](8)('G'.toByte),
      "64 ASCII bytes" -> Array.fill[Byte](64)('G'.toByte),
      "512 zero bytes" -> Array.fill[Byte](512)(0.toByte),
      "gzip magic then junk" -> (Array[Byte](0x1f.toByte, 0x8b.toByte) ++ Array.fill[Byte](30)(
        'J'.toByte
      ))
    )
    val observed = trailers.map { case (name, trailer) =>
      name -> gz("trailing " + name, member ++ trailer)
    }
    val silent = observed.collect {
      case (name, run) if run.outcome == RunOutcome.Succeeded => name
    }
    assertResult(Vector.empty, "trailing bytes accepted silently, a defect for hadoop-engineer")(
      silent
    )
    observed.foreach { case (name, run) => assertResult(RunOutcome.Refused, name)(run.outcome) }
  }

  test("a second gzip member holding content after the root is not skipped") {
    val run = gz("member after root", member ++ gzip(utf8(inproceedings("gz/extra") + "\n")))
    assertResult(RunOutcome.Refused, "a member after the document was skipped: " + summary(run))(
      run.outcome
    )
    assertResult(Some(FramingReason.ContentAfterRoot), summary(run))(framingReason(run))
  }

  test("concatenated members are read as one stream or refused, never cut short silently") {
    val cut = text.indexOf("Gzip Work One")
    val parts = Vector(plain.take(cut), plain.drop(cut))
    val split = gz("two members", gzip(parts(0)) ++ gzip(parts(1)))
    val whitespace = gz("whitespace member", member ++ gzip(utf8("\n \n")))
    val empty = gz("empty member", member ++ gzip(Array.emptyByteArray))
    Vector(split, whitespace, empty).foreach { run =>
      if (run.outcome == RunOutcome.Succeeded)
        assertResult(Vector("gz/1", "gz/2"))(works(run).sorted)
      else assertResult(RunOutcome.Refused, summary(run))(run.outcome)
    }
  }

  test("a truncated or corrupt gzip stream is DOCUMENT_TRUNCATED") {
    val n = member.length
    def flip(at: Int): Array[Byte] = member.updated(at, (member(at) ^ 0x5a).toByte)
    val cases = Vector(
      "trailer removed" -> member.take(n - 8),
      "last byte removed" -> member.take(n - 1),
      "cut in half" -> member.take(n / 2),
      "header only" -> member.take(10),
      "crc corrupted" -> flip(n - 8),
      "isize corrupted" -> flip(n - 1)
    )
    cases.foreach { case (name, bytes) =>
      val run = gz(name, bytes)
      withClue(name + ": " + summary(run)) {
        assertResult(RunOutcome.Refused)(run.outcome)
        assertResult(Some(FramingReason.DocumentTruncated))(framingReason(run))
        assertResult(Vector.empty)(run.result.jobs)
      }
    }
  }

  test("a .gz name on plain bytes, and any other codec suffix, is UNSUPPORTED_COMPRESSION") {
    val named = Vector(
      "input.xml.gz",
      "input.xml.bz2",
      "input.xml.deflate",
      "input.xml.lz4",
      "input.xml.snappy",
      "input.xml.zst"
    )
    named.foreach { name =>
      val run = gz("plain named " + name, plain, name = name)
      withClue(name + ": " + summary(run)) {
        assertResult(RunOutcome.Refused)(run.outcome)
        assertResult(Some("UNSUPPORTED_COMPRESSION"))(run.result.refusal.map(_.code))
        assertResult(Vector.empty)(run.result.jobs)
      }
    }
  }

  test("measured only: gzip bytes under a plain name, and other suffixes") {
    val plainName = gz("gzip bytes named input.xml", member, name = "input.xml")
    assert(plainName.outcome != RunOutcome.Succeeded, summary(plainName))
    gz("plain named input.xml.xz", plain, name = "input.xml.xz")
    gz("gzip named input.xml.GZ", member, name = "input.xml.GZ")
  }

  test("maxInputBytes applies to the compressed file, maxDecompressedBytes to the stream") {
    val padded = utf8(documentText(Seq(rec1, "<!-- " + ("z" * 20000) + " -->", rec2)))
    val compressed = gzip(padded)
    assert(compressed.length < padded.length / 10)
    def bounds(input: Long, decompressed: Long) =
      PipelineBounds.design.copy(
        maxInputBytes = input,
        framing = IngestBounds.framing.copy(maxDecompressedBytes = decompressed)
      )
    val n = compressed.length.toLong
    val d = padded.length.toLong
    val design = PipelineBounds.design
    // Every case runs before any assertion, so one failure does not hide another measurement.
    val cases = Vector(
      ("padded, design bounds", design.maxInputBytes, design.framing.maxDecompressedBytes),
      ("input bound equal, design stream bound", n, design.framing.maxDecompressedBytes),
      ("design input bound, stream bound equal", design.maxInputBytes, d),
      ("design input bound, stream bound plus one", design.maxInputBytes, d + 1),
      ("input bound equal, stream bound equal", n, d)
    ).map { case (name, input, stream) =>
      name -> gz(name, compressed, bounds = bounds(input, stream))
    }
    val overInput = gz("input bound minus one", compressed, bounds = bounds(n - 1, d))
    val overStream = gz("stream bound minus one", compressed, bounds = bounds(n, d - 1))
    // The decompressed stream is far above maxInputBytes, and that is allowed.
    cases.foreach { case (name, run) =>
      assertResult(RunOutcome.Succeeded, name + ": " + summary(run))(run.outcome)
    }
    assertResult(RunOutcome.Refused, summary(overInput))(overInput.outcome)
    assertResult(Vector.empty)(overInput.result.jobs)
    assertResult(RunOutcome.Refused, summary(overStream))(overStream.outcome)
    assertResult(Some(FramingReason.DecompressedLimitExceeded))(framingReason(overStream))
  }

  // The first run of this spec used run paths with spaces, and these cases failed in the J01 task.
  // This keeps the reader-side evidence: with plain paths, no J01 task throws for these inputs.
  test("measured only: the J01 reader's own exceptions for the gzip edge cases") {
    val padded = utf8(documentText(Seq(rec1, "<!-- " + ("z" * 20000) + " -->", rec2)))
    val cases = Vector(
      "trailing one byte" -> (member ++ Array[Byte]('G'.toByte), "input.xml.gz"),
      "two members" -> (gzip(plain.take(100)) ++ gzip(plain.drop(100)), "input.xml.gz"),
      "empty member" -> (member ++ gzip(Array.emptyByteArray), "input.xml.gz"),
      "padded single member" -> (gzip(padded), "input.xml.gz"),
      "gzip named .GZ" -> (member, "input.xml.GZ")
    )
    cases.foreach { case (name, (bytes, fileName)) =>
      val (root, input) = stage("gzip-diagnose", fileName, bytes)
      val diagnostics = root.resolve("diagnostics")
      val run = runParams(root, paramsFor(root, input), AdversarialSeams.diagnosing(diagnostics))
      val failure = diagnostics.resolve("task-failure.txt")
      val first =
        if (java.nio.file.Files.exists(failure))
          linesOf(failure).filter(_.trim.nonEmpty).take(3).mkString(" | ")
        else "no task-side exception recorded"
      measure(s"gzip-diagnose case=$name ${summary(run)} task=$first")
    }
  }
}
