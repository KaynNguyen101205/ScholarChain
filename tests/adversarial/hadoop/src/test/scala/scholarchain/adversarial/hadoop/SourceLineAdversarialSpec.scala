package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.SourceType
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// Line framing and line-level rejects of J02 (08 §3 reject precedence group 1, JOBS.md J02
// "Framing"), plus the run refusals for empty and unsupported input. Every line is synthetic.
// Owner of any failure: hadoop-engineer.
class SourceLineAdversarialSpec extends AnyFunSuite {

  private val RecordLimit = 2048

  private def padTo(n: Int, id: Long): Array[Byte] = {
    val base = work(id, fields = Seq("title" -> s("T")))
    val pad = n - utf8(base).length
    require(pad >= 0)
    utf8(work(id, fields = Seq("title" -> s("T" + ("p" * pad)))))
  }

  private val bom = Array(0xef, 0xbb, 0xbf).map(_.toByte)

  // (bytes, expected reason or None for accepted, label)
  private lazy val cases: Vector[(Array[Byte], Option[String], String)] = Vector(
    (utf8(work(7200000001L)), None, "valid"),
    (utf8("{\"id\":"), Some("MALFORMED_JSON"), "truncated"),
    (
      utf8(work(7200000002L, raw = Seq("title" -> s("again")))),
      Some("MALFORMED_JSON"),
      "duplicate key at top level"
    ),
    (
      utf8(
        work(
          7200000003L,
          fields = Seq(
            "authorships" -> arr(
              authorship(extra = Seq("raw_orcid" -> "null", "raw_orcid" -> "null"))
            )
          )
        )
      ),
      Some("MALFORMED_JSON"),
      "duplicate key nested"
    ),
    (
      utf8(work(7200000004L, fields = Seq("x" -> ("[" * 70 + "]" * 70)))),
      Some("JSON_TOO_DEEP"),
      "deep"
    ),
    (utf8("[" * 70), Some("JSON_TOO_DEEP"), "deep and malformed: depth wins"),
    (bom ++ utf8(work(7200000005L)), Some("INVALID_ENCODING"), "BOM"),
    (bom ++ utf8("{"), Some("INVALID_ENCODING"), "BOM and malformed: encoding wins"),
    (utf8(work(7200000006L) + "\r"), None, "CRLF"),
    (
      utf8(work(7200000007L, fields = Seq("title" -> "\"a\u0000b\""))),
      Some("MALFORMED_JSON"),
      "raw NUL"
    ),
    (
      utf8(work(7200000008L, fields = Seq("title" -> "\"a\tb\""))),
      Some("MALFORMED_JSON"),
      "raw tab"
    ),
    (
      utf8("{\"id\":\"https://openalex.org/W7200000009\",\"title\":\"a") ++
        Array(0xc3, 0x28).map(_.toByte) ++ utf8("\"}"),
      Some("INVALID_ENCODING"),
      "invalid UTF-8"
    ),
    (
      utf8("{\"id\":\"https://openalex.org/W7200000010\",\"title\":\"a") ++
        Array(0xc0, 0xaf).map(_.toByte) ++ utf8("\"}"),
      Some("INVALID_ENCODING"),
      "overlong UTF-8"
    ),
    (
      utf8("{\"id\":\"https://openalex.org/W7200000011\",\"title\":\"a") ++
        Array(0xed, 0xa0, 0x80).map(_.toByte) ++ utf8("\"}"),
      Some("INVALID_ENCODING"),
      "UTF-8 surrogate code point"
    ),
    (Array.emptyByteArray, Some("BLANK_LINE"), "empty line"),
    (utf8("  \t\r"), Some("BLANK_LINE"), "whitespace line"),
    (utf8("[1,2]"), Some("NOT_A_JSON_OBJECT"), "array"),
    (utf8("\"x\""), Some("NOT_A_JSON_OBJECT"), "string"),
    (utf8("null"), Some("NOT_A_JSON_OBJECT"), "null"),
    (utf8(work(7200000012L) + " x"), Some("MALFORMED_JSON"), "trailing content"),
    (padTo(RecordLimit, 7200000013L), None, "at maxRecordBytes"),
    (padTo(RecordLimit + 1, 7200000014L), Some("RECORD_TOO_LARGE"), "one past maxRecordBytes"),
    (bom ++ utf8("[" * 3000), Some("RECORD_TOO_LARGE"), "oversize wins over BOM and depth"),
    (
      utf8(work(7200000015L, fields = Seq("title" -> "\"\\ud800\""))),
      Some("INVALID_TEXT"),
      "escaped surrogate"
    ),
    (
      utf8(work(7200000016L, fields = Seq("title" -> s("line\u2028sep")))),
      None,
      "U+2028 is ordinary"
    )
  )

  private lazy val lineBytes = cases.map(_._1)
  private lazy val starts = offsets(lineBytes)
  // The final line has no LF; it is a valid work.
  private lazy val lastLine = utf8(work(7200000099L))
  private lazy val inputBytes = joinBytes(lineBytes) ++ lastLine
  private lazy val run = runBytes(
    "j02-lines",
    inputBytes,
    bounds = withLines(_.copy(maxRecordBytes = RecordLimit))
  )
  private lazy val rejects =
    published(run, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)

  test("the batch run succeeds and every line has exactly one outcome") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    val n = cases.size + 1L
    assertResult(n)(run.counter(SourceCounters.Input))
    val rejected = cases.count(_._2.isDefined).toLong
    assertResult(rejected)(run.counter(SourceCounters.Rejected))
    assertResult(n - rejected)(run.counter(SourceCounters.Accepted))
    assertResult(rejected)(rejects.size.toLong)
  }

  test("each line gets the reason of the first failing line-level rule, at its offset") {
    val byOffset = rejects.map(r => r.offset -> r.reason.wire).toMap
    val wrong = cases.zip(starts).flatMap { case ((_, want, label), at) =>
      val got = byOffset.get(at)
      if (got != want) Some(s"$label at $at: expected $want got $got") else None
    }
    assertResult(Vector.empty)(wrong)
  }

  test("an over-length line is framed in full: byteLength and sha256 cover every byte") {
    val idx = cases.indexWhere(_._3 == "one past maxRecordBytes")
    val r = rejects.find(_.offset == starts(idx)).get
    assertResult((RecordLimit + 1).toLong)(r.byteLength)
    assertResult("sha256:" + DblpAdversarialSupport.sha256Hex(cases(idx)._1))(r.sha256)
    val big = cases.indexWhere(_._3 == "oversize wins over BOM and depth")
    assertResult(3003L)(rejects.find(_.offset == starts(big)).get.byteLength)
  }

  test("a CR before the LF is in the line's length and hash; reject records name the run") {
    rejects.foreach { r =>
      assertResult(Job)(r.job)
      assertResult(SourceType.OpenAlex)(r.source)
      assertResult(run.snapshot)(r.snapshot)
      assertResult(run.runId)(r.runId)
      assertResult("FILE_BYTE")(r.offsetBasis.wire)
      val i = starts.indexOf(r.offset)
      assertResult(cases(i)._1.length.toLong, cases(i)._3)(r.byteLength)
      assertResult("sha256:" + DblpAdversarialSupport.sha256Hex(cases(i)._1), cases(i)._3)(r.sha256)
    }
    val crlf = published(run, SourceOutputs.Works).map(l =>
      scholarchain.domain.WorkRecord.read(l).toOption.get
    )
    assert(crlf.exists(_.sourceRecordId == "W7200000006"))
    assert(crlf.exists(w => w.title == "line\u2028sep"))
  }

  test("a final line without LF is a record and counts NO_FINAL_NEWLINE once") {
    assertResult(1L)(run.counter(SourceCounters.NoFinalNewline))
    val works = published(run, SourceOutputs.Works)
    assert(works.exists(_.contains("\"sourceRecordId\":\"W7200000099\"")))
  }

  test("the completion's rejectedRecords equals the rejects lines, and INPUT the plan") {
    val c = jsonObject(fileText(run.runDir.resolve("source-run-completion.json")))
    assertResult(Some(rejects.size.toLong))(num(c, "rejectedRecords"))
    assertResult(Some(run.counter(SourceCounters.Input)))(num(c, "inputRecords"))
    val m = jsonObject(fileText(run.runDir.resolve("run-manifest.json")))
    assertResult(Some(run.counter(SourceCounters.Input)))(num(m, "framedRecords"))
  }

  test("a reject excerpt is bounded by maxRejectExcerptBytes") {
    val long = utf8("{\"a\":" + ("x" * 500))
    val r = runBytes("j02-excerpt", long, bounds = withRecords(_.copy(maxRejectExcerptBytes = 16)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val rej = published(r, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)
    assertResult(1)(rej.size)
    assert(utf8(rej.head.excerpt).length <= 16, rej.head.excerpt)
    assert("{\"a\":xxxxxxxxxxx".startsWith(rej.head.excerpt), rej.head.excerpt)
  }

  test("an empty input is REFUSED as EMPTY_INPUT before any job, with no completion") {
    val r = runBytes("j02-empty", Array.emptyByteArray)
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some("EMPTY_INPUT"))(r.result.refusal.map(_.code))
    assertResult(Vector.empty)(r.result.jobs)
    assertResult(false)(r.result.sourcePublished)
    assert(!Files.exists(r.runDir.resolve("source-run-completion.json")))
    assert(!Files.exists(r.runDir.resolve("_source-run-completion.json.tmp")))
    assert(openSource(r).isLeft)
  }

  test("a .gz input that yields 0 bytes is REFUSED as EMPTY_INPUT") {
    val r = runBytes(
      "j02-empty-gz",
      DblpAdversarialSupport.gzip(Array.emptyByteArray),
      fileName = "input.jsonl.gz"
    )
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some("EMPTY_INPUT"))(r.result.refusal.map(_.code))
  }

  test("an input of one LF is one empty line, a BLANK_LINE reject; a trailing LF adds none") {
    val r = runBytes("j02-one-lf", utf8("\n"))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(1L)(r.counter(SourceCounters.Input))
    assertResult(1L)(r.counter(SourceCounters.reject(SourceRejectReason.BlankLine)))
    val two = runBytes("j02-two-lines", utf8(work(7200000101L) + "\n" + work(7200000102L) + "\n"))
    assertResult(2L)(two.counter(SourceCounters.Input))
    assertResult(0L)(two.counter(SourceCounters.NoFinalNewline))
  }

  test("a missing input and an unsupported source are REFUSED, and nothing is written") {
    val root = freshWorkDir("j02-missing")
    val missing = SourcePipeline.run(paramsFor(root, root.resolve("absent.jsonl")))
    assertResult(RunOutcome.Refused)(missing.outcome)
    // Re-targeted in 4G-C4 (phase-4g/16 §7): CROSSREF is now read, so OPENCITATIONS stands in.
    val (root2, input) = stage("j02-opencitations", utf8(work(7200000103L) + "\n"))
    val unsupported =
      SourcePipeline.run(paramsFor(root2, input, source = SourceType.OpenCitations))
    assertResult(RunOutcome.Refused)(unsupported.outcome)
    assertResult(Some("UNSUPPORTED_SOURCE"))(unsupported.refusal.map(_.code))
    assert(!Files.exists(unsupported.runDir), "an unsupported source wrote its run directory")
    assertResult(Vector.empty)(unsupported.jobs)
  }

  // Re-targeted in 4K (4K-J02-TE-2, phase-4k/17 Order A): ORCID is now read by J02, so it joins
  // the supported set, as CROSSREF did in 4G-C4. Every other source keeps every assertion below.
  test(
    "every source but OPENALEX, CROSSREF and ORCID is REFUSED as UNSUPPORTED_SOURCE, writing nothing"
  ) {
    val supported = Set[SourceType](SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)
    val others = SourceType.values.filterNot(supported)
    assertResult(SourceType.values.size - 3)(others.size)
    assert(others.contains(SourceType.OpenCitations), "OPENCITATIONS must stay refused")
    others.foreach { t =>
      val (root, input) =
        stage("j02-unsupported-" + t.wire.toLowerCase, utf8(work(7200000104L) + "\n"))
      val r = SourcePipeline.run(paramsFor(root, input, source = t))
      assertResult(RunOutcome.Refused, t.wire)(r.outcome)
      assertResult(Some("UNSUPPORTED_SOURCE"), t.wire)(r.refusal.map(_.code))
      assert(!Files.exists(r.runDir), t.wire + " wrote its run directory")
      assertResult(Vector.empty, t.wire)(r.jobs)
      assertResult(false, t.wire)(r.sourcePublished)
    }
  }

  test("ORCID is dispatched, not refused: an OpenAlex-shaped line is one counted ORCID reject") {
    val (root, input) = stage("j02-orcid-dispatched", utf8(work(7200000105L) + "\n"))
    val r = SourcePipeline.run(paramsFor(root, input, source = SourceType.Orcid))
    assert(r.refusal.isEmpty, "ORCID was refused before the run")
    assertResult(RunOutcome.Succeeded)(r.outcome)
    assert(Files.exists(r.runDir), "an ORCID run wrote no run directory")
    val report = r.jobs.find(_.job == Job)
    assert(report.isDefined, "ORCID ran no J02 job")
    val count = (name: CounterName) => report.map(_.counter(name)).getOrElse(0L)
    assertResult(1L)(count(OrcidCounters.Input))
    assertResult(0L)(count(OrcidCounters.Accepted))
    assertResult(1L)(count(OrcidCounters.Rejected))
    assertResult(0L)(count(OrcidCounters.Claims))
    assertResult(true)(r.sourcePublished)
  }

  test("every split size frames each line exactly once and publishes the same bytes") {
    val bytes = joinBytes((1 to 4).map(i => utf8(work(7200000200L + i))))
    def worksOf(split: Long) = {
      val r = runBytes("j02-split-" + split, bytes, splitBytes = split)
      assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
      assertResult(4L)(r.counter(SourceCounters.Input))
      published(r, SourceOutputs.Works).map(_.replaceAll("run-[0-9a-f]{32}", "run-X")).sorted
    }
    val whole = worksOf(1L << 30)
    assertResult(whole)(worksOf(1L))
    assertResult(whole)(worksOf(97L))
  }
}
