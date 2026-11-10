package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FSDataInputStream, FileSystem, FilterFileSystem, Path as HadoopPath}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, RunId, SourceType}

import PipelineTestSupport.{copyTree, freshRoot, hadoopPath, localFileSystem}

// Human decision D9 (record phase-5a/358; JOBS.md "ID-1"; work order 383): strict UTF-8 at the 26
// call sites of the 19 rows of the ID-1 table. For each call site, a committed SYNTHETIC run that is
// valid except for one malformed sequence inside a JSON string member or line (a lone 0xFF; a
// truncated two-byte 0xC3 before the closing quote; the overlong 0xC0 0xAF; the encoded surrogate
// 0xED 0xA0 0x80) is refused with that read's table code, never READ_FAILED. A read that only a
// second read of the same file reaches (rows 8, 10 and 14, and row 18's `candidates` at :1105, whose
// file an earlier strict read of the same gate already decodes) is reached through a Hadoop
// FileSystem that serves the malformed bytes on that file's last open only, so the earlier read sees
// the valid file. For each digest read (rows 1, 3, 7, 8 and 10) the control: a file whose valid text
// holds U+FFFD (EF BF BD) with the writer's digest is accepted, and the same file with those three
// bytes replaced by 0xFF, which the lenient decoder turned into the same text and digest, is refused.
// The expected codes are JOBS.md's table, not the implementation's. SYNTHETIC.
class StrictUtf8GateSpec extends AnyFunSuite {

  private val fs: FileSystem = localFileSystem

  // ---- runs ---------------------------------------------------------------------------------------

  private lazy val dblp: PipelineResult = {
    val r = GraphExportTestSupport.dblpRun("strict-utf8-dblp")
    assert(r.outcome == RunOutcome.Succeeded, r.detail)
    r
  }

  private lazy val exportRun: GraphExportRunResult = {
    val r = GraphExportTestSupport.runExportOf("strict-utf8-export", dblp)
    assert(r.outcome == RunOutcome.Succeeded, r.detail)
    r
  }

  private lazy val chain = ResolutionRunFixture.chain

  private def upstream(role: String) = chain.upstreams.find(_.role.wire == role).get

  private def copy(from: Path, name: String): Path = {
    val to = freshRoot("strict-utf8-" + name).resolve("run")
    copyTree(from, to)
    to
  }

  private def reason[A](gate: Either[PublicationRefused, A]): PublicationRefused =
    gate.fold(identity, a => fail("expected a refusal, the gate accepted " + a))

  private def refusedWith[A](
      gate: Either[PublicationRefused, A],
      code: PublicationRefusal,
      clue: String
  ): PublicationRefused = {
    val r = reason(gate)
    withClue(clue + ": " + r) {
      assert(r.reason != PublicationRefusal.ReadFailed)
      assertResult(code)(r.reason)
    }
    r
  }

  private def accepted[A](gate: Either[PublicationRefused, A]): A =
    gate.fold(r => fail("expected accepted, got " + r), identity)

  // ---- byte surgery -------------------------------------------------------------------------------

  /** The four malformed forms of JOBS.md, each inserted right before the closing quote of a JSON
    * string, so the C3 form is a two-byte sequence cut short by the quote.
    */
  private val forms: Vector[(String, Array[Byte])] = Vector(
    "lone-ff" -> Array(0xff.toByte),
    "truncated-c3" -> Array(0xc3.toByte),
    "overlong-c0-af" -> Array(0xc0.toByte, 0xaf.toByte),
    "surrogate-ed-a0-80" -> Array(0xed.toByte, 0xa0.toByte, 0x80.toByte)
  )

  private def indexOf(bytes: Array[Byte], needle: Array[Byte]): Int =
    bytes.indexOfSlice(needle.toSeq)

  private def insertAt(bytes: Array[Byte], at: Int, inserted: Array[Byte]): Array[Byte] =
    bytes.take(at) ++ inserted ++ bytes.drop(at)

  /** `inserted` placed before the closing quote of the first JSON string whose value is `value`. */
  private def inValue(bytes: Array[Byte], value: String, inserted: Array[Byte]): Array[Byte] = {
    val needle = ("\"" + value + "\"").getBytes(StandardCharsets.UTF_8)
    val at = indexOf(bytes, needle)
    assert(at >= 0, "no JSON string " + value)
    insertAt(bytes, at + needle.length - 1, inserted)
  }

  /** `inserted` placed at the start of the first string value of the first line (after `":"`). */
  private def inFirstLine(bytes: Array[Byte], inserted: Array[Byte]): Array[Byte] = {
    val at = indexOf(bytes, "\":\"".getBytes(StandardCharsets.UTF_8))
    assert(at >= 0 && bytes.take(at).count(_ == 0x0a) == 0, "no string value in the first line")
    insertAt(bytes, at + 3, inserted)
  }

  /** `inserted` placed at the start of the first `inputs` path of a job completion. */
  private def inFirstInput(bytes: Array[Byte], inserted: Array[Byte]): Array[Byte] = {
    val needle = "\"inputs\":[{\"path\":\"".getBytes(StandardCharsets.UTF_8)
    val at = indexOf(bytes, needle)
    assert(at >= 0, "no input path")
    insertAt(bytes, at + needle.length, inserted)
  }

  private val Replacement: Array[Byte] = Array(0xef.toByte, 0xbf.toByte, 0xbd.toByte)
  private val LoneFf: Array[Byte] = Array(0xff.toByte)

  /** For each malformed form: writes `make(original, form)` at `file`, runs `check`, then restores
    * the original bytes.
    */
  private def eachForm(
      file: Path
  )(make: (Array[Byte], Array[Byte]) => Array[Byte])(check: String => Unit): Unit = {
    val original = Files.readAllBytes(file)
    try
      forms.foreach { case (name, form) =>
        Files.write(file, make(original, form))
        check(name)
      }
    finally Files.write(file, original)
  }

  private def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  /** The lenient decoder's digest of `bytes`: `IdHash.textHash(new String(bytes, UTF_8))`. */
  private def lenientTextHash(bytes: Array[Byte]): String =
    IdHash.textHash(new String(bytes, StandardCharsets.UTF_8))

  // ---- a file system that serves other bytes on one open -----------------------------------------

  /** The raw local file system, except that the `switchAt`-th open of `target` opens `alternate`.
    * `opens` counts the opens of `target`; with `switchAt` 0 it only counts.
    */
  private final class SwitchingFs(target: Path, alternate: Path, switchAt: Int)
      extends FilterFileSystem(PublicationIo.raw(localFileSystem)) {
    setConf(new Configuration())
    var opens: Int = 0
    private val targetPath = target.toAbsolutePath.toString
    override def open(f: HadoopPath, bufferSize: Int): FSDataInputStream =
      if (f.toUri.getPath == targetPath) {
        opens += 1
        if (opens == switchAt) super.open(hadoopPath(alternate), bufferSize)
        else super.open(f, bufferSize)
      } else super.open(f, bufferSize)
  }

  /** Runs `gate` once with a counting file system to find how many times it opens `target`, then
    * once per malformed form with `target` served as `make(original, form)` on its last open only.
    */
  private def onLastOpen[A](target: Path, alternateDir: Path)(
      make: (Array[Byte], Array[Byte]) => Array[Byte]
  )(
      gate: FileSystem => Either[PublicationRefused, A]
  )(check: (String, Either[PublicationRefused, A]) => Unit): Unit = {
    val counting = new SwitchingFs(target, target, 0)
    accepted(gate(counting))
    val last = counting.opens
    assert(last >= 2, "the gate opens " + target.getFileName + " " + last + " time(s)")
    val original = Files.readAllBytes(target)
    forms.foreach { case (name, form) =>
      val alternate = alternateDir.resolve(name + "-" + target.getFileName)
      Files.write(alternate, make(original, form))
      check(name, gate(new SwitchingFs(target, alternate, last)))
    }
  }

  // ---- DBLP rows 1, 2, 3, 5, 6, 7, 10, 11 ---------------------------------------------------------

  private def jobCompletion(runDir: Path, job: String): Path =
    runDir
      .resolve(job)
      .resolve(PublicationLayout.OutputDirName)
      .resolve(PublicationLayout.JobCompletionFile)

  private def setDigest(runDir: Path, job: String, digest: String): Unit =
    GraphExportTestSupport.editRunCompletion(runDir)(c =>
      c.copy(jobs = c.jobs.map { case (j, d) => if (j == job) (j, digest) else (j, d) })
    )

  private def openDblp(dir: Path) =
    PublicationGate.openDblpExtract(fs, hadoopPath(dir), dblp.runId, GraphExportTestSupport.label)
  private def openAccepting(dir: Path) =
    PublicationGate.openDblpExtractEvidenceAccepting(
      fs,
      hadoopPath(dir),
      dblp.runId,
      GraphExportTestSupport.label,
      GraphExportUpstream.EvidenceClasses
    )
  private def openPairs(dir: Path) =
    PublicationGate.openPairs(fs, hadoopPath(dir), dblp.runId, GraphExportTestSupport.label)
  private def snapshot: String = GraphExportTestSupport.label

  test("row 1, :666 openJob: a malformed J01 job completion is MALFORMED_MANIFEST") {
    val dir = copy(dblp.runDir, "row-1")
    accepted(
      PublicationGate.open(
        fs,
        PublicationLayout.outputOf(hadoopPath(dir), JobNames.Extract),
        JobNames.Extract,
        dblp.runId,
        snapshot
      )
    )
    eachForm(jobCompletion(dir, JobNames.Extract))(inValue(_, snapshot, _)) { form =>
      val r = refusedWith(
        PublicationGate.open(
          fs,
          PublicationLayout.outputOf(hadoopPath(dir), JobNames.Extract),
          JobNames.Extract,
          dblp.runId,
          snapshot
        ),
        PublicationRefusal.MalformedManifest,
        form
      )
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  test(
    "rows 1 and 3, digest control: U+FFFD with the writer's digest is accepted, 0xFF in its place is refused"
  ) {
    val dir = copy(dblp.runDir, "row-1-3-digest")
    val file = jobCompletion(dir, JobNames.Extract)
    val withReplacement = inFirstInput(Files.readAllBytes(file), Replacement)
    Files.write(file, withReplacement)
    setDigest(dir, JobNames.Extract, sha(withReplacement))
    accepted(openDblp(dir)) // row 1: openJob's digest equals the run completion's
    accepted(openPairs(dir)) // row 3: the digest of J01 equals the run completion's
    val withFf = inFirstInput(
      Files.readAllBytes(jobCompletion(copy(dblp.runDir, "row-1-3-ff-source"), JobNames.Extract)),
      LoneFf
    )
    assertResult(sha(withReplacement), "the lenient decoder gives the same text and digest")(
      lenientTextHash(withFf)
    )
    Files.write(file, withFf)
    refusedWith(openDblp(dir), PublicationRefusal.MalformedManifest, "row 1")
    refusedWith(openPairs(dir), PublicationRefusal.CompletionMismatch, "row 3")
  }

  test("row 2, :696 openPairs: a malformed run completion is MALFORMED_RUN_COMPLETION") {
    val dir = copy(dblp.runDir, "row-2")
    accepted(openPairs(dir))
    eachForm(dir.resolve(PublicationLayout.RunCompletionFile))(inValue(_, snapshot, _)) { form =>
      assert(
        refusedWith(openPairs(dir), PublicationRefusal.MalformedRunCompletion, form).detail
          .contains("not strict UTF-8")
      )
    }
  }

  test("row 3, :727 openPairs: a malformed J01 job completion is COMPLETION_MISMATCH") {
    val dir = copy(dblp.runDir, "row-3")
    eachForm(jobCompletion(dir, JobNames.Extract))(inValue(_, snapshot, _)) { form =>
      refusedWith(openPairs(dir), PublicationRefusal.CompletionMismatch, form)
    }
  }

  test("row 5, :825 outcomeRule: a malformed DBLP or source outcome is OUTCOME_NOT_SUCCEEDED") {
    val dir = copy(dblp.runDir, "row-5")
    eachForm(dir.resolve(DblpPipeline.RunOutcomeFile))(inValue(_, snapshot, _)) { form =>
      val r = refusedWith(openDblp(dir), PublicationRefusal.OutcomeNotSucceeded, form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
    val s = upstream("SOURCE_NORMALIZE")
    val sdir = copy(java.nio.file.Paths.get(s.runDir), "row-5-source")
    eachForm(sdir.resolve(DblpPipeline.RunOutcomeFile))(inValue(_, s.snapshot, _)) { form =>
      refusedWith(
        PublicationGate.openSourceEvidence(fs, hadoopPath(sdir), s.runId, s.snapshot),
        PublicationRefusal.OutcomeNotSucceeded,
        form
      )
    }
  }

  test("row 6, :859 and :980: a malformed run completion is MALFORMED_RUN_COMPLETION") {
    val dir = copy(dblp.runDir, "row-6")
    accepted(openDblp(dir))
    accepted(openAccepting(dir))
    eachForm(dir.resolve(PublicationLayout.RunCompletionFile))(inValue(_, snapshot, _)) { form =>
      assert(
        refusedWith(openDblp(dir), PublicationRefusal.MalformedRunCompletion, ":859 " + form).detail
          .contains("not strict UTF-8")
      )
      assert(
        refusedWith(
          openAccepting(dir),
          PublicationRefusal.MalformedRunCompletion,
          ":980 " + form
        ).detail.contains("not strict UTF-8")
      )
    }
  }

  test("row 7, :882 and :1003: a malformed J07 job completion is COMPLETION_MISMATCH") {
    val dir = copy(dblp.runDir, "row-7")
    eachForm(jobCompletion(dir, JobNames.Team))(inValue(_, snapshot, _)) { form =>
      refusedWith(openDblp(dir), PublicationRefusal.CompletionMismatch, ":882 " + form)
      refusedWith(openAccepting(dir), PublicationRefusal.CompletionMismatch, ":1003 " + form)
    }
  }

  test(
    "row 7, digest control: U+FFFD in J07 with the writer's digest is accepted, 0xFF is refused"
  ) {
    val dir = copy(dblp.runDir, "row-7-digest")
    val file = jobCompletion(dir, JobNames.Team)
    val original = Files.readAllBytes(file)
    val withReplacement = inFirstInput(original, Replacement)
    Files.write(file, withReplacement)
    setDigest(dir, JobNames.Team, sha(withReplacement))
    accepted(openDblp(dir))
    accepted(openAccepting(dir))
    val withFf = inFirstInput(original, LoneFf)
    assertResult(sha(withReplacement))(lenientTextHash(withFf))
    Files.write(file, withFf)
    refusedWith(openDblp(dir), PublicationRefusal.CompletionMismatch, ":882")
    refusedWith(openAccepting(dir), PublicationRefusal.CompletionMismatch, ":1003")
  }

  private def forExport(dir: Path, gateFs: FileSystem = fs) =
    PublicationGate.openDblpRunForExport(gateFs, hadoopPath(dir), dblp.runId, snapshot)

  test(
    "row 10, :1282 reread: a run completion malformed on its re-read is UPSTREAM_CHANGED_DURING_GATE"
  ) {
    val dir = copy(dblp.runDir, "row-10")
    onLastOpen(dir.resolve(PublicationLayout.RunCompletionFile), dir.getParent)(
      inValue(_, snapshot, _)
    )(forExport(dir, _)) { (form, result) =>
      val r = refusedWith(result, PublicationRefusal.UpstreamChangedDuringGate, form)
      assert(r.detail.contains("not strict UTF-8 on re-read"), r.detail)
    }
  }

  test(
    "row 10, digest control: an outcome with U+FFFD re-read as 0xFF is refused; read as U+FFFD it is accepted"
  ) {
    val dir = copy(dblp.runDir, "row-10-digest")
    val outcome = dir.resolve(DblpPipeline.RunOutcomeFile)
    val original = Files.readAllBytes(outcome)
    val withReplacement = inValueStart(original, "detail", Replacement)
    Files.write(outcome, withReplacement)
    accepted(forExport(dir))
    val withFf = inValueStart(original, "detail", LoneFf)
    assertResult(lenientTextHash(withReplacement))(lenientTextHash(withFf))
    val counting = new SwitchingFs(outcome, outcome, 0)
    accepted(forExport(dir, counting))
    val alternate = dir.getParent.resolve("outcome-ff.json")
    Files.write(alternate, withFf)
    val r = refusedWith(
      forExport(dir, new SwitchingFs(outcome, alternate, counting.opens)),
      PublicationRefusal.UpstreamChangedDuringGate,
      "outcome"
    )
    assert(r.detail.contains("not strict UTF-8 on re-read"), r.detail)
  }

  /** `inserted` placed at the start of the value of the JSON string member `member`. */
  private def inValueStart(
      bytes: Array[Byte],
      member: String,
      inserted: Array[Byte]
  ): Array[Byte] = {
    val needle = ("\"" + member + "\":\"").getBytes(StandardCharsets.UTF_8)
    val at = indexOf(bytes, needle)
    assert(at >= 0, "no string member " + member)
    insertAt(bytes, at + needle.length, inserted)
  }

  test("row 11, :1398: a malformed run manifest is RUN_MANIFEST_MISMATCH") {
    val dir = copy(dblp.runDir, "row-11")
    accepted(forExport(dir))
    eachForm(dir.resolve(DblpPipeline.RunManifestFile))(inValue(_, snapshot, _)) { form =>
      assert(
        refusedWith(forExport(dir), PublicationRefusal.RunManifestMismatch, form).detail
          .contains("not strict UTF-8")
      )
    }
  }

  test("row 12, :1512 exportOutcome: a malformed J09 outcome is EXPORT_NOT_COMMITTED") {
    val dir = copy(exportRun.runDir, "row-12")
    accepted(GraphExportTestSupport.open(dir, exportRun.runId))
    eachForm(dir.resolve(GraphExportPipeline.RunOutcomeFile))(inValue(_, snapshot, _)) { form =>
      assert(
        refusedWith(
          GraphExportTestSupport.open(dir, exportRun.runId),
          PublicationRefusal.ExportNotCommitted,
          form
        ).detail.contains("not strict UTF-8")
      )
    }
  }

  // ---- source rows 4 and 8 -------------------------------------------------------------------------

  test("row 4, :770 openSource: a malformed source completion is MALFORMED_RUN_COMPLETION") {
    val s = upstream("SOURCE_NORMALIZE")
    val dir = copy(java.nio.file.Paths.get(s.runDir), "row-4")
    accepted(
      PublicationGate.openSource(fs, hadoopPath(dir), s.runId, s.snapshot, SourceType.OpenAlex)
    )
    eachForm(dir.resolve(SourcePublicationLayout.CompletionFile))(inValue(_, s.snapshot, _)) {
      form =>
        assert(
          refusedWith(
            PublicationGate.openSource(
              fs,
              hadoopPath(dir),
              s.runId,
              s.snapshot,
              SourceType.OpenAlex
            ),
            PublicationRefusal.MalformedRunCompletion,
            form
          ).detail.contains("not strict UTF-8")
        )
    }
  }

  test(
    "row 8, :927 and :1044: a source completion malformed on its second read is COMPLETION_MISMATCH"
  ) {
    val s = upstream("SOURCE_NORMALIZE")
    val dir = copy(java.nio.file.Paths.get(s.runDir), "row-8")
    val file = dir.resolve(SourcePublicationLayout.CompletionFile)
    onLastOpen(file, dir.getParent)(inValue(_, s.snapshot, _))(f =>
      PublicationGate.openSourceEvidence(f, hadoopPath(dir), s.runId, s.snapshot)
    ) { (form, result) =>
      val r = refusedWith(result, PublicationRefusal.CompletionMismatch, ":927 " + form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
    onLastOpen(file, dir.getParent)(inValue(_, s.snapshot, _))(f =>
      PublicationGate
        .openSourceEvidenceOf(f, hadoopPath(dir), s.runId, s.snapshot, SourceType.OpenAlex)
    ) { (form, result) =>
      val r = refusedWith(result, PublicationRefusal.CompletionMismatch, ":1044 " + form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  // ---- identifier rows 9 and 14 --------------------------------------------------------------------

  test("row 9, :1139: a malformed identifier completion is MALFORMED_RUN_COMPLETION") {
    val i = upstream("IDENTIFIER")
    val dir = copy(java.nio.file.Paths.get(i.runDir), "row-9")
    accepted(PublicationGate.openIdentifier(fs, hadoopPath(dir), i.runId, i.snapshot))
    eachForm(dir.resolve(IdentifierPublicationLayout.CompletionFile))(inValue(_, i.snapshot, _)) {
      form =>
        assert(
          refusedWith(
            PublicationGate.openIdentifier(fs, hadoopPath(dir), i.runId, i.snapshot),
            PublicationRefusal.MalformedRunCompletion,
            form
          ).detail.contains("not strict UTF-8")
        )
    }
  }

  test(
    "row 14, :681 openIdentifierEvidence: an outcome malformed on its second read is OUTCOME_NOT_SUCCEEDED"
  ) {
    val i = upstream("IDENTIFIER")
    val dir = copy(java.nio.file.Paths.get(i.runDir), "row-14")
    onLastOpen(dir.resolve(IdentifierPipeline.RunOutcomeFile), dir.getParent)(
      inValue(_, i.snapshot, _)
    )(f => CandidateGate.openIdentifierEvidence(f, hadoopPath(dir), i.runId, i.snapshot)) {
      (form, result) =>
        val r = refusedWith(result, PublicationRefusal.OutcomeNotSucceeded, form)
        assert(r.detail.contains("identifier run's run-outcome.json is not strict UTF-8"), r.detail)
    }
  }

  // ---- candidate rows 13 and 15 to 19 --------------------------------------------------------------

  private def candidate = upstream("CANDIDATE")
  private def openCandidate(dir: Path, f: FileSystem = fs) =
    CandidateGate.openCandidate(f, hadoopPath(dir), candidate.runId, candidate.snapshot)
  private def openInRun(dir: Path, f: FileSystem = fs) =
    CandidateGate.openCandidateInRun(f, hadoopPath(dir), candidate.runId, candidate.snapshot)
  private def candidateCopy(name: String): Path =
    copy(java.nio.file.Paths.get(candidate.runDir), name)

  test("row 13, :730 baseRules: a malformed candidate completion is MALFORMED_RUN_COMPLETION") {
    val dir = candidateCopy("row-13")
    accepted(openCandidate(dir))
    eachForm(dir.resolve(CandidatePublicationLayout.CompletionFile))(
      inValue(_, candidate.snapshot, _)
    ) { form =>
      assert(
        refusedWith(openCandidate(dir), PublicationRefusal.MalformedRunCompletion, form).detail
          .contains("not strict UTF-8")
      )
      refusedWith(openInRun(dir), PublicationRefusal.MalformedRunCompletion, form)
    }
  }

  test("row 15, :1275 openCandidate: a malformed candidate outcome is OUTCOME_NOT_SUCCEEDED") {
    val dir = candidateCopy("row-15")
    eachForm(dir.resolve(CandidatePipeline.RunOutcomeFile))(inValue(_, candidate.snapshot, _)) {
      form =>
        val r = refusedWith(openCandidate(dir), PublicationRefusal.OutcomeNotSucceeded, form)
        assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  /** The first non-empty part of `output` of `job`, relative to the run directory. */
  private def firstPart(dir: Path, job: String, output: NamedOutput): String = {
    val jc = JobCompletionCodec
      .parse(new String(Files.readAllBytes(jobCompletion(dir, job)), StandardCharsets.UTF_8))
      .get
    val files = jc.files
      .filter(f => f.path.startsWith(output.directory + "/") && f.bytes > 0)
      .map(_.path)
      .sorted
    assert(files.nonEmpty, s"$job ${output.directory} has no non-empty part in this SYNTHETIC run")
    job + "/" + PublicationLayout.OutputDirName + "/" + files.head
  }

  /** Writes `bytes` at `relative` and makes every job completion that lists it (as a file or as an
    * input) and the candidate completion's `jobs` digests consistent again, as a writer who knows
    * the protocol could. The outcome is not touched (it binds no hash).
    */
  private def rechain(dir: Path, relative: String, bytes: Array[Byte]): Unit = {
    val file = dir.resolve(relative)
    val old = Files.readAllBytes(file)
    Files.write(file, bytes)
    val ccPath = dir.resolve(CandidatePublicationLayout.CompletionFile)
    val cc = CandidateRunCompletionCodec
      .parse(new String(Files.readAllBytes(ccPath), StandardCharsets.UTF_8))
      .get
    val digests = cc.jobs.map { case (job, digest) =>
      val jcPath = jobCompletion(dir, job)
      val jc =
        JobCompletionCodec.parse(new String(Files.readAllBytes(jcPath), StandardCharsets.UTF_8)).get
      val prefix = job + "/" + PublicationLayout.OutputDirName + "/"
      val edited = jc.copy(
        files = jc.files.map(f =>
          if (prefix + f.path == relative) f.copy(bytes = bytes.length.toLong, sha256 = sha(bytes))
          else f
        ),
        inputs = jc.inputs.map(i =>
          if (i.sha256 == sha(old) && i.bytes == old.length.toLong)
            i.copy(bytes = bytes.length.toLong, sha256 = sha(bytes))
          else i
        )
      )
      if (edited == jc) (job, digest)
      else {
        val text = JobCompletionCodec.render(edited)
        Files.write(jcPath, text.getBytes(StandardCharsets.UTF_8))
        (job, IdHash.textHash(text))
      }
    }
    Files.write(
      ccPath,
      CandidateRunCompletionCodec.render(cc.copy(jobs = digests)).getBytes(StandardCharsets.UTF_8)
    )
  }

  /** For each form, a fresh copy whose `output` part of `job` holds the form in its first line,
    * made consistent by `rechain`.
    */
  private def eachRechained(name: String, job: String, output: NamedOutput)(
      check: (String, Path) => Unit
  ): Unit = {
    val probe = candidateCopy(name + "-control")
    val relative = firstPart(probe, job, output)
    val original = Files.readAllBytes(probe.resolve(relative))
    // The control: the same rechaining with the bytes unchanged is accepted by both gates.
    rechain(probe, relative, original)
    accepted(openCandidate(probe))
    accepted(openInRun(probe))
    forms.foreach { case (form, inserted) =>
      val dir = candidateCopy(name + "-" + form)
      rechain(dir, relative, inFirstLine(original, inserted))
      check(form, dir)
    }
  }

  test(
    "row 16, :911 formRule: a malformed J06b candidates line is COMPLETION_MISMATCH (both gates)"
  ) {
    eachRechained("row-16", CandidateJobNames.Cap, CandidateJoinOutputs.Candidates) { (form, dir) =>
      val r = refusedWith(openCandidate(dir), PublicationRefusal.CompletionMismatch, form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
      refusedWith(openInRun(dir), PublicationRefusal.CompletionMismatch, form)
    }
  }

  test(
    "row 17, :1171 mergeSubjects: a malformed J05s subjects line is COMPLETION_MISMATCH (in run)"
  ) {
    eachRechained("row-17", CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects) {
      (form, dir) =>
        val r = refusedWith(openInRun(dir), PublicationRefusal.CompletionMismatch, form)
        assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  test(
    "row 18, :995-:997 mergeLevel: a malformed blocks, coverage or block-input line is COMPLETION_MISMATCH"
  ) {
    for (
      output <- Vector(
        CandidateBlockOutputs.Blocks,
        CandidateBlockOutputs.Coverage,
        CandidateBlockOutputs.BlockInput
      )
    )
      eachRechained("row-18-" + output.directory, CandidateJobNames.Levels.head, output) {
        (form, dir) =>
          val r = refusedWith(
            openInRun(dir),
            PublicationRefusal.CompletionMismatch,
            output.directory + " " + form
          )
          assert(r.detail.contains("not strict UTF-8"), r.detail)
      }
  }

  test("row 18, :1106 mergeCap: a malformed J06b links line is COMPLETION_MISMATCH") {
    eachRechained("row-18-links", CandidateJobNames.Cap, CandidateJoinOutputs.Links) {
      (form, dir) =>
        val r = refusedWith(openInRun(dir), PublicationRefusal.CompletionMismatch, form)
        assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  test(
    "row 18, :1105 mergeCap: a candidates part malformed on its last read is COMPLETION_MISMATCH"
  ) {
    val dir = candidateCopy("row-18-candidates")
    val file = dir.resolve(firstPart(dir, CandidateJobNames.Cap, CandidateJoinOutputs.Candidates))
    onLastOpen(file, dir.getParent)(inFirstLine)(f => openInRun(dir, f)) { (form, result) =>
      val r = refusedWith(result, PublicationRefusal.CompletionMismatch, form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  test("row 19, :1149 mergeCap: a malformed J06b overflow line is COMPLETION_MISMATCH (in run)") {
    eachRechained("row-19", CandidateJobNames.Cap, CandidateJoinOutputs.Overflow) { (form, dir) =>
      val r = refusedWith(openInRun(dir), PublicationRefusal.CompletionMismatch, form)
      assert(r.detail.contains("not strict UTF-8"), r.detail)
    }
  }

  // ---- record phase-5a/397 finding 1: no reader left open when a later one fails ------------------

  /** The raw local file system, recording every stream it opens and whether it was closed. */
  private final class TrackingFs extends FilterFileSystem(PublicationIo.raw(localFileSystem)) {
    setConf(new Configuration())
    val opened = scala.collection.mutable.ArrayBuffer.empty[(String, Array[Boolean])]
    override def open(f: HadoopPath, bufferSize: Int): FSDataInputStream = {
      val closed = Array(false)
      opened += ((f.toUri.getPath, closed))
      new FSDataInputStream(super.open(f, bufferSize)) {
        override def close(): Unit = {
          closed(0) = true
          super.close()
        }
      }
    }
    def leaked: Vector[String] = opened.collect { case (p, c) if !c(0) => p }.toVector
  }

  /** A run whose `output` part of `job` holds 0xFF in its first line, made consistent; the in-run
    * check refuses it with COMPLETION_MISMATCH and closes every stream it opened, the earlier
    * reader of the same part included.
    */
  private def closesEarlier(
      name: String,
      job: String,
      output: NamedOutput,
      earlier: NamedOutput
  ) = {
    val dir = candidateCopy(name)
    val relative = firstPart(dir, job, output)
    rechain(dir, relative, inFirstLine(Files.readAllBytes(dir.resolve(relative)), LoneFf))
    val tracking = new TrackingFs
    refusedWith(openInRun(dir, tracking), PublicationRefusal.CompletionMismatch, name)
    val earlierPart = relative.replace("/" + output.directory + "/", "/" + earlier.directory + "/")
    assert(
      tracking.opened.exists(_._1.endsWith(earlierPart)),
      "the earlier reader " + earlierPart + " was not opened: " + tracking.opened.map(_._1)
    )
    assertResult(Vector.empty, "streams left open")(tracking.leaked)
  }

  test(
    "record 397 finding 1: mergeLevel closes the blocks reader when coverage's first line fails"
  ) {
    closesEarlier(
      "leak-coverage",
      CandidateJobNames.Levels.head,
      CandidateBlockOutputs.Coverage,
      CandidateBlockOutputs.Blocks
    )
  }

  test("record 397 finding 1: mergeCap closes the candidates reader when links' first line fails") {
    closesEarlier(
      "leak-links",
      CandidateJobNames.Cap,
      CandidateJoinOutputs.Links,
      CandidateJoinOutputs.Candidates
    )
  }
}
