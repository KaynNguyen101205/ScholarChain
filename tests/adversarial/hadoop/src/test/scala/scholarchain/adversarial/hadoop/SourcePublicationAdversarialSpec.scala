package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path, StandardCopyOption}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// Incomplete publication, tampered completions, the open() guard and cross-protocol refusals for
// source runs (04 §5 as frozen by 08 §6 and L6; JOBS.md J02 "Source completion and the gate").
// Each tamper is undone by writing the original bytes back or moving a file back; nothing is
// deleted. Every input is synthetic. Owner of any failure: hadoop-engineer.
class SourcePublicationAdversarialSpec extends AnyFunSuite {

  // One accepted work and one blank line, so that `rejects` has exactly one line.
  private lazy val run = runBytes("j02-publication", utf8(work(7500000001L) + "\n\n"))
  private def completionPath = run.runDir.resolve("source-run-completion.json")
  private def jobCompletionPath = run.outputDir.resolve("job-completion.json")

  private def refusal: Option[String] = openSource(run).left.toOption.map(_.reason.wire)

  private def sha(bytes: Array[Byte]): String = "sha256:" + DblpAdversarialSupport.sha256Hex(bytes)

  /** Runs `body` with `file` replaced by `bytes`, then writes the original back. */
  private def withBytes[A](file: Path, bytes: Array[Byte])(body: => A): A = {
    val original = Files.readAllBytes(file)
    Files.write(file, bytes)
    try body
    finally Files.write(file, original)
  }

  private def withText[A](file: Path, f: String => String)(body: => A): A =
    withBytes(file, utf8(f(fileText(file))))(body)

  private def setField(text: String, name: String, value: ujson.Value): String = {
    val j = ujson.read(text)
    j.obj(name) = value
    ujson.write(j)
  }

  private def removeField(text: String, name: String): String = {
    val j = ujson.read(text)
    j.obj.remove(name)
    ujson.write(j)
  }

  test("the baseline run is published and holds one reject") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(None)(refusal)
    assertResult(1)(published(run, SourceOutputs.Rejects).size)
  }

  test("incomplete publication: a missing _SUCCESS, a missing or an extra part file are refused") {
    val aside = Files.createDirectories(run.root.resolve("aside"))
    val success = run.outputDir.resolve("_SUCCESS")
    Files.move(success, aside.resolve("_SUCCESS"))
    try assertResult(Some("MISSING_SUCCESS"))(refusal)
    finally Files.move(aside.resolve("_SUCCESS"), success)
    assertResult(None)(refusal)

    val part = regularFiles(run.outputDir.resolve("works"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get
    Files.move(part, aside.resolve("moved-part"))
    try assertResult(Some("MISSING_FILE"))(refusal)
    finally Files.move(aside.resolve("moved-part"), part)
    assertResult(None)(refusal)

    val extra = run.outputDir.resolve("works").resolve("part-r-99999")
    Files.write(extra, utf8("{}\n"))
    try assertResult(Some("UNLISTED_FILE"))(refusal)
    finally Files.move(extra, aside.resolve("extra-part"))
    assertResult(None)(refusal)
  }

  test("a staged-only or a revoked completion is never read: MISSING_RUN_COMPLETION") {
    Vector("_source-run-completion.json.tmp", "_source-run-completion.json.revoked").foreach {
      name =>
        val moved = run.runDir.resolve(name)
        Files.move(completionPath, moved)
        try assertResult(Some("MISSING_RUN_COMPLETION"), name)(refusal)
        finally Files.move(moved, completionPath)
    }
    assertResult(None)(refusal)
  }

  test("source-run-completion tampered field by field is refused with the right reason") {
    val original = fileText(completionPath)
    val c = ujson.read(original)
    val input = c("inputRecords").num.toLong
    val cases: Vector[(String, String, String)] = Vector(
      ("runId", setField(original, "runId", ujson.Str("run-" + "0" * 32)), "WRONG_RUN_ID"),
      ("runId empty", setField(original, "runId", ujson.Str("")), "MALFORMED_RUN_COMPLETION"),
      ("snapshot", setField(original, "snapshot", ujson.Str("other-snapshot")), "WRONG_SNAPSHOT"),
      ("source other", setField(original, "source", ujson.Str("DBLP")), "WRONG_SOURCE"),
      (
        "source unknown",
        setField(original, "source", ujson.Str("NOPE")),
        "MALFORMED_RUN_COMPLETION"
      ),
      ("job", setField(original, "job", ujson.Str("DblpExtractJob")), "WRONG_JOB"),
      (
        "sha other",
        setField(original, "completionSha256", ujson.Str("sha256:" + "a" * 64)),
        "COMPLETION_MISMATCH"
      ),
      (
        "sha upper",
        setField(original, "completionSha256", ujson.Str(c("completionSha256").str.toUpperCase)),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "sha short",
        setField(original, "completionSha256", ujson.Str(c("completionSha256").str.dropRight(1))),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "schemaVersion",
        setField(original, "schemaVersion", ujson.Str("source-run-completion-v2")),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "dblp schema",
        setField(original, "schemaVersion", ujson.Str("run-completion-v1")),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "input sum",
        setField(original, "inputRecords", ujson.Num((input + 1).toDouble)),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "negative",
        setField(original, "acceptedRecords", ujson.Num(-1)),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "string count",
        setField(original, "acceptedRecords", ujson.Str("1")),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "fraction",
        original.replace("\"acceptedRecords\":1", "\"acceptedRecords\":1.0"),
        "MALFORMED_RUN_COMPLETION"
      ),
      (
        "exponent",
        original.replace("\"acceptedRecords\":1", "\"acceptedRecords\":1e0"),
        "MALFORMED_RUN_COMPLETION"
      ),
      ("missing field", removeField(original, "rejectedRecords"), "MALFORMED_RUN_COMPLETION"),
      ("extra field", setField(original, "verified", ujson.True), "MALFORMED_RUN_COMPLETION"),
      (
        "duplicate key",
        original.dropRight(1) + ",\"job\":\"SourceNormalizeJob\"}",
        "MALFORMED_RUN_COMPLETION"
      ),
      ("trailing content", original + " x", "MALFORMED_RUN_COMPLETION"),
      ("not an object", "[]", "MALFORMED_RUN_COMPLETION"),
      ("empty", "", "MALFORMED_RUN_COMPLETION"),
      (
        "rejected and input both +1",
        setField(
          setField(original, "rejectedRecords", ujson.Num(2)),
          "inputRecords",
          ujson.Num((input + 1).toDouble)
        ),
        "COMPLETION_MISMATCH"
      )
    )
    assert(original.contains("\"acceptedRecords\":1"), original)
    val wrong = cases.flatMap { case (label, text, want) =>
      val got = withBytes(completionPath, utf8(text))(refusal)
      if (got.contains(want)) None else Some(s"$label: expected $want got $got")
    }
    assertResult(Vector.empty)(wrong)
    assertResult(None)(refusal)
  }

  test("RR3, a documented limit: a consistent tamper of inputRecords and acceptedRecords passes") {
    val original = fileText(completionPath)
    val c = ujson.read(original)
    val tampered = setField(
      setField(original, "inputRecords", ujson.Num(c("inputRecords").num + 5)),
      "acceptedRecords",
      ujson.Num(c("acceptedRecords").num + 5)
    )
    assertResult(None)(withBytes(completionPath, utf8(tampered))(refusal))
  }

  test("job-completion tampered field by field is refused; output bytes stay bound") {
    val original = fileText(jobCompletionPath)
    val j = ujson.read(original)
    def file(k: Int, field: String, v: ujson.Value): String = {
      val t = ujson.read(original)
      t("files").arr(k).obj(field) = v
      ujson.write(t)
    }
    val firstSha = j("files").arr(0)("sha256").str
    val cases: Vector[(String, String, String)] = Vector(
      ("job", setField(original, "job", ujson.Str("DblpExtractJob")), "WRONG_JOB"),
      ("runId", setField(original, "runId", ujson.Str("run-" + "0" * 32)), "WRONG_RUN_ID"),
      ("snapshot", setField(original, "snapshot", ujson.Str("other")), "WRONG_SNAPSHOT"),
      ("file sha", file(0, "sha256", ujson.Str("sha256:" + "b" * 64)), "WRONG_HASH"),
      ("file bytes", file(0, "bytes", ujson.Num(j("files").arr(0)("bytes").num + 1)), "WRONG_SIZE"),
      ("file path", file(0, "path", ujson.Str("works/part-r-77777")), "MISSING_FILE"),
      ("file path escape", file(0, "path", ujson.Str("../x")), "MALFORMED_MANIFEST"),
      (
        "unlisted",
        { val t = ujson.read(original); t("files").arr.remove(0); ujson.write(t) },
        "UNLISTED_FILE"
      ),
      (
        "schemaVersion",
        setField(original, "schemaVersion", ujson.Str("job-completion-v2")),
        "MALFORMED_MANIFEST"
      ),
      ("extra field", setField(original, "x", ujson.Null), "MALFORMED_MANIFEST"),
      (
        "input path only", {
          val t = ujson.read(original); t("inputs").arr(0).obj("path") = ujson.Str("/elsewhere");
          ujson.write(t)
        },
        "COMPLETION_MISMATCH"
      )
    )
    assert(firstSha.startsWith("sha256:"))
    val wrong = cases.flatMap { case (label, text, want) =>
      val got = withBytes(jobCompletionPath, utf8(text))(refusal)
      if (got.contains(want)) None else Some(s"$label: expected $want got $got")
    }
    assertResult(Vector.empty)(wrong)
    assertResult(None)(refusal)
  }

  test(
    "rule 6: a job completion naming two inputs is refused even with a matching completion hash"
  ) {
    val jOriginal = fileText(jobCompletionPath)
    val t = ujson.read(jOriginal)
    t("inputs").arr.append(t("inputs").arr(0))
    val two = ujson.write(t)
    val cOriginal = fileText(completionPath)
    val c2 = setField(cOriginal, "completionSha256", ujson.Str(sha(utf8(two))))
    val got = withBytes(jobCompletionPath, utf8(two))(withBytes(completionPath, utf8(c2))(refusal))
    assertResult(Some("COMPLETION_MISMATCH"))(got)
  }

  test("rule 7: rejects lines counted from hashed bytes must equal rejectedRecords") {
    val rejectFile = regularFiles(run.outputDir.resolve("rejects"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get
    val rel = run.outputDir.relativize(rejectFile).toString
    val rOriginal = Files.readAllBytes(rejectFile)
    val extended = rOriginal ++ rOriginal
    val jOriginal = fileText(jobCompletionPath)
    val t = ujson.read(jOriginal)
    t("files").arr.find(_("path").str == rel).foreach { f =>
      f.obj("bytes") = ujson.Num(extended.length.toDouble)
      f.obj("sha256") = ujson.Str(sha(extended))
    }
    val jNew = ujson.write(t)
    val cNew = setField(fileText(completionPath), "completionSha256", ujson.Str(sha(utf8(jNew))))
    val got = withBytes(rejectFile, extended)(
      withBytes(jobCompletionPath, utf8(jNew))(withBytes(completionPath, utf8(cNew))(refusal))
    )
    assertResult(Some("COMPLETION_MISMATCH"))(got)
    assertResult(None)(refusal)
  }

  test("open() refuses SourceNormalizeJob with SOURCE_GATE_REQUIRED, even for a published run") {
    val got = PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(run.runDir), Job),
      Job,
      run.runId,
      run.snapshot
    )
    assertResult(Some("SOURCE_GATE_REQUIRED"))(got.left.toOption.map(_.reason.wire))
  }

  test("openSource refuses a wrong source with no read, a wrong run ID and a wrong snapshot") {
    def gate(id: RunId, snap: String, src: SourceType) =
      PublicationGate
        .openSource(localFs, hadoopPath(run.runDir), id, snap, src)
        .left
        .toOption
        .map(_.reason.wire)
    assertResult(Some("WRONG_SOURCE"))(gate(run.runId, run.snapshot, SourceType.Dblp))
    // Re-targeted in 4G-C4 (phase-4g/16 §7): CROSSREF is now read, so OPENCITATIONS stands in.
    assertResult(Some("WRONG_SOURCE"))(gate(run.runId, run.snapshot, SourceType.OpenCitations))
    assertResult(Some("WRONG_RUN_ID"))(gate(freshRunId(), run.snapshot, SourceType.OpenAlex))
    assertResult(Some("WRONG_SNAPSHOT"))(gate(run.runId, "other-snapshot", SourceType.OpenAlex))
    // WRONG_SOURCE is decided before any read: a directory that does not exist gives the same.
    assertResult(Some("WRONG_SOURCE"))(
      PublicationGate
        .openSource(
          localFs,
          hadoopPath(run.root.resolve("nowhere")),
          run.runId,
          run.snapshot,
          SourceType.Dblp
        )
        .left
        .toOption
        .map(_.reason.wire)
    )
    assertResult(Some("WRONG_SOURCE"))(nowhere(SourceType.OpenCitations))
  }

  private def nowhere(src: SourceType): Option[String] =
    PublicationGate
      .openSource(localFs, hadoopPath(run.root.resolve("nowhere")), run.runId, run.snapshot, src)
      .left
      .toOption
      .map(_.reason.wire)

  test("openSource refuses CROSSREF on an OPENALEX run as WRONG_SOURCE, after the read") {
    val got = PublicationGate
      .openSource(localFs, hadoopPath(run.runDir), run.runId, run.snapshot, SourceType.Crossref)
      .left
      .toOption
      .map(_.reason.wire)
    assertResult(Some("WRONG_SOURCE"))(got)
    // CROSSREF is a source the gate reads, so with no directory the refusal is not WRONG_SOURCE.
    val missing = nowhere(SourceType.Crossref)
    assert(missing.isDefined, "a missing directory was opened")
    assert(missing != Some("WRONG_SOURCE"), "CROSSREF was refused before any read")
    assertResult(None)(refusal)
  }

  // Re-targeted in 4K (4K-J02-TE-2, phase-4k/17 Order A): the gate now reads ORCID, so ORCID joins
  // the read set beside OPENALEX and CROSSREF. Every other source keeps both assertions below.
  test("openSource refuses ORCID on an OPENALEX run as WRONG_SOURCE, after the read") {
    val got = PublicationGate
      .openSource(localFs, hadoopPath(run.runDir), run.runId, run.snapshot, SourceType.Orcid)
      .left
      .toOption
      .map(_.reason.wire)
    assertResult(Some("WRONG_SOURCE"))(got)
    // ORCID is a source the gate reads, so with no directory the refusal is not WRONG_SOURCE.
    val missing = nowhere(SourceType.Orcid)
    assert(missing.isDefined, "a missing directory was opened")
    assert(missing != Some("WRONG_SOURCE"), "ORCID was refused before any read")
    assertResult(None)(refusal)
  }

  test("openSource refuses every source but OPENALEX, CROSSREF and ORCID with no read") {
    val readable = Set[SourceType](SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)
    val others = SourceType.values.filterNot(readable)
    assertResult(SourceType.values.size - 3)(others.size)
    assert(others.contains(SourceType.OpenCitations), "OPENCITATIONS must stay refused")
    others.foreach { t =>
      val got = PublicationGate
        .openSource(localFs, hadoopPath(run.runDir), run.runId, run.snapshot, t)
        .left
        .toOption
        .map(_.reason.wire)
      assertResult(Some("WRONG_SOURCE"), t.wire)(got)
      assertResult(Some("WRONG_SOURCE"), t.wire + " with no directory")(nowhere(t))
    }
  }

  test("cross-protocol: openPairs refuses a source run and openSource refuses a DBLP run") {
    val pairs = PublicationGate.openPairs(localFs, hadoopPath(run.runDir), run.runId, run.snapshot)
    assertResult(Some("MISSING_RUN_COMPLETION"))(pairs.left.toOption.map(_.reason.wire))
    val dblp = DblpAdversarialSupport.runBytes(
      "j02-cross-dblp",
      DblpAdversarialSupport.document(DblpAdversarialSupport.inproceedings("conf/adv/Cross1"))
    )
    assertResult(RunOutcome.Succeeded, dblp.describe)(dblp.outcome)
    assert(DblpAdversarialSupport.publishedPairs(dblp).isRight)
    val source = PublicationGate.openSource(
      localFs,
      hadoopPath(dblp.runDir),
      dblp.runId,
      dblp.snapshot,
      SourceType.OpenAlex
    )
    assertResult(Some("MISSING_RUN_COMPLETION"))(source.left.toOption.map(_.reason.wire))
    // A DBLP run-completion.json copied into the source run does not satisfy openPairs either.
    val copied = run.runDir.resolve("run-completion.json")
    Files.copy(
      dblp.runDir.resolve("run-completion.json"),
      copied,
      StandardCopyOption.COPY_ATTRIBUTES
    )
    try {
      val again =
        PublicationGate.openPairs(localFs, hadoopPath(run.runDir), run.runId, run.snapshot)
      assert(again.isLeft, again)
      assertResult(None)(refusal)
    } finally Files.move(copied, run.root.resolve("aside-run-completion.json"))
  }
}
