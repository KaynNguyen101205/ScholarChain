package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{AccessDeniedException, Files, LinkOption, Path, Paths}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{DcJob, DcListedFile, DecisionRunCompletion, UnsignedUtf8}

import DecisionChainFixture.*
import DecisionRunFixture.ok

// J10's in-run check `openDecisionRunInRun` (`DecisionInRunCheck.check`; JOBS.md, "J10's in-run
// check" and "The in-run check, as implemented"), code by code (work order 5A-HE-J10-3, review 711
// F1). Each case is a fresh copy of the Dc and the `MatchDecisionJob/output/` subtree of one
// committed SYNTHETIC J10 run (the only parts the check reads), changed for that case; where a case
// needs a consistent listing, the job completion and Dc are rewritten through their codecs so that
// the earlier steps pass and the code under test is the first failure. OUTPUT_WALK_FAILED uses the
// `reads` seam of the step (5) walk. Nothing is deleted except single files of a fresh copy.
class DecisionRunInRunSpec extends AnyFunSuite {

  private val Output = "MatchDecisionJob/output"
  private val JobCompletionPath = Output + "/job-completion.json"
  private val Decisions = Output + "/decisions"
  private val Completion = DecisionRunGate.CompletionName

  private lazy val committed: Path = {
    val r = DecisionPipeline.runWith(params(caseDir("inrun-control")), SyntheticScoringAcceptance)
    assert(r.outcome == RunOutcome.Succeeded, r.resultLine + " " + r.detail)
    r.runDir.get
  }

  private def exists(p: Path): Boolean = Files.exists(p, LinkOption.NOFOLLOW_LINKS)

  /** A fresh copy of the committed run's Dc and, when `withOutput`, its output subtree. */
  private def copyRun(name: String, withOutput: Boolean = true): Path = {
    val to = caseDir("inrun-" + name).resolve("run")
    Files.createDirectories(to)
    Files.copy(committed.resolve(Completion), to.resolve(Completion))
    if (withOutput) {
      val from = committed.resolve(Output)
      val walk = Files.walk(from)
      val all =
        try walk.iterator.asScala.toVector
        finally walk.close()
      all.foreach { p =>
        val target = to.resolve(Output).resolve(from.relativize(p).toString)
        if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(target)
        else Files.copy(p, target)
      }
    }
    to
  }

  private def dcOf(dir: Path): DecisionRunCompletion =
    ok(DecisionRunCompletion.readBytes(Files.readAllBytes(dir.resolve(Completion))))

  private def stagedOf(dir: Path): String =
    DecisionRunFixture.sha256(Files.readAllBytes(dir.resolve(Completion)))

  /** The first listed decision file of the committed run (run-relative path). */
  private lazy val firstPart: String = dcOf(committed).files.head.path

  private def check(
      dir: Path,
      runId: scholarchain.domain.RunId = Rid,
      snapshot: String = Snapshot,
      staged: Option[String] = None,
      candidates: Long = DecisionChainFixture.candidates.size.toLong,
      bound: Long = DecisionRunGate.ByteBound,
      encoding: String = "UTF-8",
      reads: ResolutionWalkReads = ResolutionWalkReads.Production
  ): Either[ResolutionRefused, Unit] =
    DecisionInRunCheck.check(
      dir,
      runId,
      snapshot,
      staged.getOrElse(stagedOf(dir)),
      candidates,
      bound,
      encoding,
      reads
    )

  private def refused(
      result: Either[ResolutionRefused, Unit],
      code: ResolutionRefusal,
      fragment: String
  ): Unit =
    result match {
      case Right(_) => fail("accepted; expected " + code.wire)
      case Left(r)  =>
        withClue(r.code.wire + ": " + r.detail) {
          assertResult(code)(r.code)
          assert(r.detail.contains(fragment))
        }
    }

  /** Rewrites the job completion and Dc so that they list exactly `listing` (run-relative path to
    * its bytes, as now on disk), with `records` (by default the LF count of `listing`). The files
    * themselves are the caller's.
    */
  private def relist(
      dir: Path,
      listing: Vector[(String, Array[Byte])],
      records: Option[Long] = None,
      padJobCompletionTo: Option[Long] = None
  ): Unit = {
    val sorted = listing.sortWith((a, b) => UnsignedUtf8.compare(a._1, b._1) < 0)
    val jcPath = dir.resolve(JobCompletionPath)
    val jc = JobCompletionCodec
      .parse(new String(Files.readAllBytes(jcPath), StandardCharsets.UTF_8))
      .getOrElse(fail("the job completion does not parse"))
    val rendered = JobCompletionCodec.render(
      jc.copy(files = sorted.map { case (p, b) =>
        PublishedFile(
          p.stripPrefix(Output + "/"),
          b.length.toLong,
          DecisionRunFixture.sha256(b)
        )
      })
    )
    val text = padJobCompletionTo.fold(rendered)(n =>
      rendered + " " * (n - rendered.getBytes(StandardCharsets.UTF_8).length).toInt
    )
    val jcBytes = text.getBytes(StandardCharsets.UTF_8)
    Files.write(jcPath, jcBytes)
    val d = dcOf(dir)
    val dc = ok(
      DecisionRunCompletion.create(
        d.runId,
        d.snapshot,
        d.decisionPolicyVersion,
        d.evidenceClass,
        sorted.map { case (p, b) =>
          DcListedFile(p, b.length.toLong, DecisionRunFixture.sha256(b))
        },
        d.candidate,
        d.upstreams,
        records.getOrElse(sorted.map(_._2.count(_ == 0x0a).toLong).sum),
        d.producer,
        Vector(DcJob(DecisionJobNames.Decision, DecisionRunFixture.sha256(jcBytes)))
      )
    )
    Files.write(
      dir.resolve(Completion),
      DecisionRunCompletion.write(dc).getBytes(StandardCharsets.UTF_8)
    )
  }

  private def bytesOf(dir: Path, relative: String): Array[Byte] =
    Files.readAllBytes(dir.resolve(relative))

  // ---- the control ------------------------------------------------------------------------------

  test("a fresh copy of the committed run is accepted (the control of every case below)") {
    assertResult(Right(()))(check(copyRun("control")))
  }

  // ---- step (1): Dc -----------------------------------------------------------------------------

  test("step (1): encoding, run directory, missing, too large, staged hash, malformed") {
    refused(
      check(copyRun("s1-encoding"), encoding = "ANSI_X3.4-1968"),
      ResolutionRefusal.FileNameEncodingUnsupported,
      "not UTF-8"
    )
    val missingDir = caseDir("inrun-s1-no-run").resolve("run")
    refused(
      check(missingDir, staged = Some("sha256:" + "0" * 64)),
      ResolutionRefusal.RunDirectoryNotOpened,
      ""
    )
    val noDc = copyRun("s1-no-dc")
    val staged = stagedOf(noDc)
    Files.delete(noDc.resolve(Completion))
    refused(check(noDc, staged = Some(staged)), ResolutionRefusal.NotPublished, Completion)
    val large = copyRun("s1-too-large")
    refused(
      check(large, bound = Files.size(large.resolve(Completion)) - 1L),
      ResolutionRefusal.CompletionTooLarge,
      Completion
    )
    refused(
      check(copyRun("s1-staged"), staged = Some("sha256:" + "1" * 64)),
      ResolutionRefusal.StagedCompletionMismatch,
      "not the staged bytes'"
    )
    val malformed = copyRun("s1-malformed")
    Files.write(malformed.resolve(Completion), "{}".getBytes(StandardCharsets.UTF_8))
    refused(check(malformed), ResolutionRefusal.MalformedRunCompletion, "")
  }

  test("step (1): WRONG_RUN_ID and WRONG_SNAPSHOT") {
    val dir = copyRun("s1-wrong")
    refused(
      check(dir, runId = DecisionRunFixture.runId(0x5a0d1bL)),
      ResolutionRefusal.WrongRunId,
      Rid.value
    )
    refused(
      check(dir, snapshot = "another-snapshot"),
      ResolutionRefusal.WrongSnapshot,
      Snapshot
    )
  }

  // ---- step (2): jobs and the job completion ----------------------------------------------------

  test("step (2): JOB_COMPLETION_MISSING, at the file and at the MatchDecisionJob segment") {
    val file = copyRun("s2-missing-file")
    Files.delete(file.resolve(JobCompletionPath))
    refused(check(file), ResolutionRefusal.JobCompletionMissing, "job-completion.json")
    refused(
      check(copyRun("s2-missing-segment", withOutput = false)),
      ResolutionRefusal.JobCompletionMissing,
      "MatchDecisionJob: no file of that name"
    )
  }

  test("step (2): JOB_COMPLETION_NOT_REGULAR: a directory, a link, a regular file at output") {
    val directory = copyRun("s2-directory")
    Files.delete(directory.resolve(JobCompletionPath))
    Files.createDirectory(directory.resolve(JobCompletionPath))
    refused(check(directory), ResolutionRefusal.JobCompletionNotRegular, "job-completion.json")
    val link = copyRun("s2-link")
    val target = link.resolve(Output).resolve("job-completion.copy")
    Files.move(link.resolve(JobCompletionPath), target)
    Files.createSymbolicLink(link.resolve(JobCompletionPath), Paths.get("job-completion.copy"))
    refused(check(link), ResolutionRefusal.JobCompletionNotRegular, "symbolic link")
    val segment = copyRun("s2-output-file", withOutput = false)
    Files.createDirectories(segment.resolve("MatchDecisionJob"))
    Files.write(segment.resolve(Output), Array[Byte](0x0a))
    refused(
      check(segment),
      ResolutionRefusal.JobCompletionNotRegular,
      "MatchDecisionJob/output: a regular file"
    )
  }

  test("step (2): JOB_COMPLETION_TOO_LARGE: Dc within the bound, the job completion above it") {
    val dir = copyRun("s2-too-large")
    val listing = dcOf(dir).files.map(f => f.path -> bytesOf(dir, f.path))
    val dcBytes = Files.size(dir.resolve(Completion))
    relist(dir, listing, padJobCompletionTo = Some(dcBytes + 1L))
    assertResult(dcBytes)(Files.size(dir.resolve(Completion)))
    refused(
      check(dir, bound = dcBytes),
      ResolutionRefusal.JobCompletionTooLarge,
      "passed the bound of " + dcBytes
    )
  }

  test("step (2): COMPLETION_MISMATCH: a job completion whose SHA-256 Dc does not list") {
    val dir = copyRun("s2-hash")
    // A strict job completion with one more input: other bytes, so another SHA-256.
    val path = dir.resolve(JobCompletionPath)
    val jc = JobCompletionCodec
      .parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8))
      .getOrElse(fail("the job completion does not parse"))
    val more = jc.copy(inputs =
      jc.inputs :+ InputDigest("extra", 0L, DecisionRunFixture.sha256(Array.emptyByteArray))
    )
    Files.write(path, JobCompletionCodec.render(more).getBytes(StandardCharsets.UTF_8))
    refused(check(dir), ResolutionRefusal.CompletionMismatch, "the completion lists")
  }

  // ---- step (3): every listed file --------------------------------------------------------------

  test("step (3): MISSING_FILE: no file, a link at the file, no decisions segment") {
    val none = copyRun("s3-missing")
    Files.delete(none.resolve(firstPart))
    refused(check(none), ResolutionRefusal.MissingFile, firstPart)
    val link = copyRun("s3-link")
    Files.move(link.resolve(firstPart), link.resolve(Output).resolve("moved-part"))
    Files.createSymbolicLink(link.resolve(firstPart), Paths.get("../moved-part"))
    refused(check(link), ResolutionRefusal.MissingFile, "symbolic link")
    val segment = copyRun("s3-no-segment")
    Files.move(segment.resolve(Decisions), segment.resolve(Output).resolve("moved-decisions"))
    refused(check(segment), ResolutionRefusal.MissingFile, Decisions + ": no file of that name")
  }

  test("step (3): FILE_NOT_REGULAR: a directory at the file, a file at the decisions segment") {
    val directory = copyRun("s3-directory")
    Files.delete(directory.resolve(firstPart))
    Files.createDirectory(directory.resolve(firstPart))
    refused(check(directory), ResolutionRefusal.FileNotRegular, firstPart)
    val segment = copyRun("s3-segment-file")
    Files.move(segment.resolve(Decisions), segment.resolve(Output).resolve("moved-decisions"))
    Files.write(segment.resolve(Decisions), Array[Byte](0x0a))
    refused(check(segment), ResolutionRefusal.FileNotRegular, Decisions + ": a regular file")
  }

  test("step (3): FILE_NOT_REGULAR: a duplicate fileKey, reported at the later listed file") {
    val dir = copyRun("s3-file-key")
    val linked = Decisions + "/part-r-99998"
    Files.createLink(dir.resolve(linked), dir.resolve(firstPart))
    val listing = dcOf(dir).files.map(f => f.path -> bytesOf(dir, f.path)) :+
      (linked -> bytesOf(dir, firstPart))
    relist(dir, listing)
    refused(
      check(dir),
      ResolutionRefusal.FileNotRegular,
      linked + ": the file has the fileKey of the earlier listed file " + firstPart
    )
  }

  test("step (3): WRONG_HASH (the listed length, other bytes) and WRONG_SIZE") {
    val hash = copyRun("s3-hash")
    val bytes = bytesOf(hash, firstPart)
    bytes(0) = (bytes(0) ^ 0x01).toByte
    Files.write(hash.resolve(firstPart), bytes)
    refused(check(hash), ResolutionRefusal.WrongHash, firstPart)
    val size = copyRun("s3-size")
    Files.write(size.resolve(firstPart), bytesOf(size, firstPart) ++ Array[Byte](0x0a))
    refused(check(size), ResolutionRefusal.WrongSize, firstPart + ": read ")
    // A listed file above the read bound (Dc and the job completion within it) is WRONG_SIZE.
    val bounded = copyRun("s3-bound")
    val limit = Math.max(
      Files.size(bounded.resolve(Completion)),
      Files.size(bounded.resolve(JobCompletionPath))
    )
    assert(dcOf(bounded).files.exists(_.bytes > limit))
    refused(check(bounded, bound = limit), ResolutionRefusal.WrongSize, "passed the bound")
  }

  // ---- step (4): records, decoding and the line count -------------------------------------------

  test("step (4): bytes after the last LF, and records other than the LF count") {
    val tail = copyRun("s4-tail")
    val unterminated = bytesOf(tail, firstPart).dropRight(1)
    Files.write(tail.resolve(firstPart), unterminated)
    relist(
      tail,
      Vector(firstPart -> unterminated) ++ dcOf(tail).files
        .drop(1)
        .map(f => f.path -> bytesOf(tail, f.path))
    )
    refused(
      check(tail),
      ResolutionRefusal.CompletionMismatch,
      "bytes after the last LF in " + firstPart
    )
    val records = copyRun("s4-records")
    val listing = dcOf(records).files.map(f => f.path -> bytesOf(records, f.path))
    val lfs = listing.map(_._2.count(_ == 0x0a).toLong).sum
    relist(records, listing, records = Some(lfs + 1L))
    refused(
      check(records),
      ResolutionRefusal.CompletionMismatch,
      s"$lfs LF(s), records ${lfs + 1L}"
    )
  }

  test("step (4): RECORD_DECODE_FAILED at the first line that is not match-decision-v2") {
    val dir = copyRun("s4-decode")
    val original = bytesOf(dir, firstPart)
    val lines = original.count(_ == 0x0a)
    val changed = original ++ "not a decision\n".getBytes(StandardCharsets.UTF_8)
    Files.write(dir.resolve(firstPart), changed)
    relist(
      dir,
      Vector(firstPart -> changed) ++ dcOf(dir).files
        .drop(1)
        .map(f => f.path -> bytesOf(dir, f.path))
    )
    refused(
      check(dir, candidates = DecisionChainFixture.candidates.size.toLong + 1L),
      ResolutionRefusal.RecordDecodeFailed,
      firstPart + " line " + (lines + 1)
    )
  }

  test("step (4): the line count against Cc candidates") {
    refused(
      check(copyRun("s4-candidates"), candidates = DecisionChainFixture.candidates.size + 1L),
      ResolutionRefusal.CompletionMismatch,
      "the candidate run publishes " + (DecisionChainFixture.candidates.size + 1)
    )
  }

  // ---- step (5): the publication rule on MatchDecisionJob/output/ -------------------------------

  test("step (5): a missing _SUCCESS, and a _SUCCESS that is not a regular file") {
    val missing = copyRun("s5-no-success")
    Files.delete(missing.resolve(Output).resolve("_SUCCESS"))
    refused(check(missing), ResolutionRefusal.SuccessMarkerMissing, "_SUCCESS")
    val directory = copyRun("s5-success-directory")
    Files.delete(directory.resolve(Output).resolve("_SUCCESS"))
    Files.createDirectory(directory.resolve(Output).resolve("_SUCCESS"))
    refused(check(directory), ResolutionRefusal.SuccessMarkerNotRegular, "_SUCCESS")
  }

  test("step (5): UNLISTED_FILE and UNLISTED_ENTRY") {
    val file = copyRun("s5-unlisted-file")
    Files.write(file.resolve(Decisions).resolve("part-r-99999"), Array.emptyByteArray)
    refused(check(file), ResolutionRefusal.UnlistedFile, Decisions + "/part-r-99999")
    val entry = copyRun("s5-unlisted-entry")
    Files.createSymbolicLink(entry.resolve(Output).resolve("stray-link"), Paths.get("decisions"))
    refused(check(entry), ResolutionRefusal.UnlistedEntry, Output + "/stray-link")
  }

  test("step (5): OUTPUT_WALK_LIMIT_EXCEEDED: a directory more than 16 levels below the output") {
    val dir = copyRun("s5-depth")
    val deep = (1 to ResolutionGate.MaxWalkDepth + 1).foldLeft(dir.resolve(Output))((p, i) =>
      p.resolve("d" + i)
    )
    Files.createDirectories(deep)
    refused(
      check(dir),
      ResolutionRefusal.OutputWalkLimitExceeded,
      "more than " + ResolutionGate.MaxWalkDepth + " levels"
    )
  }

  /** Production reads, with the attribute read of the listed file `firstPart` throwing. */
  private def failingAttributes(failIn: String): ResolutionWalkReads = {
    val p = ResolutionWalkReads.Production
    val name = firstPart.substring(firstPart.lastIndexOf('/') + 1)
    p.copy(attributes =
      (h, d, n) =>
        if (d == failIn && n == name) throw new AccessDeniedException(d + "/" + n)
        else p.attributes(h, d, n)
    )
  }

  test("step (5): OUTPUT_WALK_FAILED, which precedes a violation at a lesser path") {
    refused(
      check(copyRun("s5-walk-failed"), reads = failingAttributes(Decisions)),
      ResolutionRefusal.OutputWalkFailed,
      firstPart + ": the attribute read failed"
    )
    // An unlisted file at a lesser path than the failed read does not decide: the failure does.
    val both = copyRun("s5-walk-failed-and-unlisted")
    Files.write(both.resolve(Output).resolve("AAA-unlisted"), Array.emptyByteArray)
    assert(UnsignedUtf8.compare(Output + "/AAA-unlisted", firstPart) < 0)
    refused(
      check(both, reads = failingAttributes(Decisions)),
      ResolutionRefusal.OutputWalkFailed,
      "the attribute read failed"
    )
    // The production reads over the same copy report the unlisted file.
    refused(check(both), ResolutionRefusal.UnlistedFile, Output + "/AAA-unlisted")
  }

  test("the driver's entry point is the same check: openDecisionRunInRun accepts the control") {
    val dir = copyRun("entry")
    assertResult(Right(()))(
      DecisionRunGate.openDecisionRunInRun(
        dir,
        Rid,
        Snapshot,
        stagedOf(dir),
        DecisionChainFixture.candidates.size.toLong,
        DecisionRunGate.ByteBound,
        "UTF-8"
      )
    )
    assert(!exists(dir.resolve(DecisionPipeline.OutcomeName)))
  }
}
