package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}
import java.util.Comparator

import scholarchain.domain.{
  DcCandidateEntry,
  DcJob,
  DcListedFile,
  DcRole,
  DcRoleEntry,
  DecisionRunCompletion,
  DecisionScoring,
  DecisionSubjectKind,
  Enc,
  IdHash,
  MatchCandidateId,
  MatchDecisionV2,
  MatchOutcome,
  MatchPath,
  MentionId,
  Provenance,
  ResolutionWire,
  RunId,
  SourceRef,
  SourceType,
  ValidationError,
  WireJson,
  WireValue
}

// A SYNTHETIC decision-run tree for the decision-run gate's tests (JOBS.md, "F-17" and "Bounded
// subprocess tests for the new gates"). It is written with the core codecs, never by J10, which does
// not exist: each decision line is a canonical `match-decision-v2` record from the core producer and
// encoder, Dc is the `decision-run-completion-v1` encoder's output, and the job completion is
// `job-completion-v1`. The outcome is J10's Hadoop-local `decision-run-outcome-v1`, built as a tree
// with every member. Test classpath only. Every value is SYNTHETIC; nothing here is a real run.
object DecisionRunFixture {

  val Snapshot: String = "synthetic-decision-snapshot-1"
  val ScoringLabel: String = "synthetic-decision-policy-v0"
  val DblpSnapshot: String = "synthetic-dblp-snapshot-1"
  val OpenAlexSnapshot: String = "synthetic-openalex-snapshot-1"
  val Evidence: String = "SYNTHETIC"

  def ok[A](r: Either[Vector[ValidationError], A]): A =
    r.fold(e => throw new AssertionError("fixture value refused: " + e.mkString("; ")), identity)

  private def hex32(n: Long): String = f"$n%032x"

  def runId(tag: Long): RunId = ok(RunId.parse("run-" + hex32(tag)))

  val DecisionRunId: RunId = runId(0x5a0d10L)

  def sha256(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  /** One canonical `match-decision-v2` line (no LF) for the i-th synthetic candidate. */
  def decisionLine(i: Int, run: RunId = DecisionRunId): Array[Byte] = {
    val left = ok(MentionId.parse("mnt1:" + hex32(2L * i + 0x100)))
    val right = ok(MentionId.parse("mnt1:" + hex32(2L * i + 0x101)))
    val provenance = ok(
      Provenance.create(
        DecisionJobNames.Decision,
        Vector(ok(SourceRef.create(SourceType.Dblp, DblpSnapshot, "synthetic/decision-" + i))),
        None,
        run,
        Some(ScoringLabel),
        None,
        None,
        None
      )
    )
    val record = ok(
      MatchDecisionV2.pair(
        DecisionSubjectKind.MentionMention,
        left.value,
        right.value,
        MatchOutcome.Accepted,
        MatchPath.Probabilistic,
        ok(MatchCandidateId.parse("mc1:" + hex32(0xc000L + i))),
        ScoringLabel,
        DblpSnapshot,
        OpenAlexSnapshot,
        f"${0xd000L + i}%064x",
        Vector("synthetic-rule"),
        DecisionScoring.empty,
        provenance
      )
    )
    ResolutionWire.encodeLine(MatchDecisionV2, record)
  }

  /** The listed path of the k-th decision part, relative to the run directory. */
  def partPath(k: Int): String = f"MatchDecisionJob/output/decisions/part-r-$k%05d"

  /** The bytes of a part: its lines, each followed by one LF. */
  def partBytes(lines: Vector[Array[Byte]]): Array[Byte] =
    lines.flatMap(l => l.toVector :+ 0x0a.toByte).toArray

  /** The default parts: two parts of two and one decision lines. */
  def defaultParts: Vector[Array[Byte]] =
    Vector(
      partBytes(Vector(decisionLine(0), decisionLine(1))),
      partBytes(Vector(decisionLine(2)))
    )

  /** What was written. `paths` are the listed paths, in part order. */
  final case class Written(
      runDir: Path,
      runId: RunId,
      snapshot: String,
      completion: DecisionRunCompletion,
      completionBytes: Array[Byte],
      paths: Vector[String]
  ) {
    def at(relative: String): Path = runDir.resolve(relative)
    def completionPath: Path = runDir.resolve(DecisionRunGate.CompletionName)
    def outcomePath: Path = runDir.resolve(DecisionRunGate.OutcomeName)
  }

  def candidateEntry: DcCandidateEntry =
    DcCandidateEntry(
      runId(0x5a0c00L),
      "synthetic-candidate-snapshot-1",
      "/synthetic/runs/candidate/run=" + runId(0x5a0c00L).value,
      "blocking-key-v2",
      "candidate-features-v2",
      Evidence,
      "sha256:" + "c" * 64
    )

  def roles: Vector[DcRoleEntry] =
    Vector(
      DcRoleEntry(
        DcRole.DblpExtract,
        runId(0x5a0b01L),
        DblpSnapshot,
        "/synthetic/runs/dblp/run=" + runId(0x5a0b01L).value,
        Some("dblp-slice-v1"),
        Evidence,
        "sha256:" + "1" * 64
      ),
      DcRoleEntry(
        DcRole.Identifier,
        runId(0x5a0b03L),
        "synthetic-identifier-snapshot-1",
        "/synthetic/runs/identifier/run=" + runId(0x5a0b03L).value,
        None,
        Evidence,
        "sha256:" + "3" * 64
      ),
      DcRoleEntry(
        DcRole.SourceNormalize,
        runId(0x5a0b02L),
        OpenAlexSnapshot,
        "/synthetic/runs/openalex/run=" + runId(0x5a0b02L).value,
        Some("openalex-slice-v1"),
        Evidence,
        "sha256:" + "2" * 64
      )
    )

  /** The 23 members of `decision-run-outcome-v1` for a committed, published success of `run`. */
  def outcomeTree(run: RunId, snapshot: String, dcSha256: String): Vector[(String, WireValue)] =
    Vector(
      "schemaVersion" -> Enc.str(DecisionRunOutcomeRule.SchemaVersion),
      "runId" -> Enc.str(run.value),
      "snapshot" -> Enc.str(snapshot),
      "evidenceClass" -> Enc.str(Evidence),
      "outcome" -> Enc.str("SUCCEEDED"),
      "exitCode" -> Enc.int(0),
      "detail" -> Enc.str(""),
      "failureReason" -> WireValue.WNull,
      "innerReason" -> WireValue.WNull,
      "boundKind" -> WireValue.WNull,
      "killStates" -> WireValue.WArray(Vector.empty),
      "peakWorkDirBytes" -> Enc.long(4096L),
      "maxWorkDirBytes" -> Enc.long(268435456L),
      "overshootBytes" -> Enc.long(0L),
      "decisionPolicyVersion" -> Enc.str(ScoringLabel),
      "decisionPublished" -> Enc.bool(true),
      "decisionRunCompletion" -> Enc.str("COMMITTED"),
      "decisionRunCompletionSha256" -> Enc.str(dcSha256),
      "manifestWritten" -> Enc.bool(true),
      "upstream" -> Enc.obj(
        "runId" -> Enc.str(candidateEntry.runId.value),
        "snapshot" -> Enc.str(candidateEntry.snapshot)
      ),
      "jobs" -> WireValue.WArray(Vector.empty),
      "startedAt" -> Enc.str("2026-01-01T00:00:00Z"),
      "endedAt" -> Enc.str("2026-01-01T00:00:01Z")
    )

  def render(fields: Vector[(String, WireValue)]): Array[Byte] =
    utf8(WireJson.render(WireValue.WObject(fields)))

  /** Writes a SYNTHETIC decision run below `runDir`, which must not exist yet: the parts, the job
    * completion, `_SUCCESS`, Dc and the outcome. `listedOrder` permutes Dc's `files` member order.
    */
  def write(
      runDir: Path,
      parts: Vector[Array[Byte]] = defaultParts,
      run: RunId = DecisionRunId,
      snapshot: String = Snapshot,
      reverseListing: Boolean = false,
      candidate: DcCandidateEntry = candidateEntry,
      upstreamRoles: Vector[DcRoleEntry] = roles
  ): Written = {
    Files.createDirectories(runDir.getParent)
    Files.createDirectory(runDir)
    val output = runDir.resolve("MatchDecisionJob/output")
    Files.createDirectories(output.resolve("decisions"))
    Files.createDirectories(runDir.resolve("MatchDecisionJob/signals"))
    val paths = parts.indices.toVector.map(partPath)
    parts.zip(paths).foreach { case (bytes, p) => Files.write(runDir.resolve(p), bytes) }
    val listed = parts.zip(paths).map { case (bytes, p) =>
      DcListedFile(p, bytes.length.toLong, sha256(bytes))
    }
    val jobCompletion = JobCompletionCodec.render(
      JobCompletion(
        DecisionJobNames.Decision,
        run.value,
        snapshot,
        Vector.empty,
        listed.map(f =>
          PublishedFile(f.path.stripPrefix("MatchDecisionJob/output/"), f.bytes, f.sha256)
        )
      )
    )
    val jobBytes = utf8(jobCompletion)
    Files.write(output.resolve(PublicationLayout.JobCompletionFile), jobBytes)
    Files.write(output.resolve(PublicationLayout.SuccessMarker), Array.emptyByteArray)
    val records = parts.map(p => p.count(_ == 0x0a).toLong).sum
    val dc = ok(
      DecisionRunCompletion.create(
        run,
        snapshot,
        ScoringLabel,
        Evidence,
        if (reverseListing) listed.reverse else listed,
        candidate,
        upstreamRoles,
        records,
        DecisionRunCompletion.Producer,
        Vector(DcJob(DecisionJobNames.Decision, sha256(jobBytes)))
      )
    )
    val dcBytes = utf8(DecisionRunCompletion.write(dc))
    Files.write(runDir.resolve(DecisionRunGate.CompletionName), dcBytes)
    Files.write(
      runDir.resolve(DecisionRunGate.OutcomeName),
      render(outcomeTree(run, snapshot, sha256(dcBytes)))
    )
    Written(runDir, run, snapshot, dc, dcBytes, paths)
  }

  /** Replaces Dc with the encoding of `dc` and rewrites the outcome to name its SHA-256. */
  def rewriteCompletion(w: Written, dc: DecisionRunCompletion): Written = {
    val bytes = utf8(DecisionRunCompletion.write(dc))
    Files.write(w.completionPath, bytes)
    Files.write(w.outcomePath, render(outcomeTree(dc.runId, dc.snapshot, sha256(bytes))))
    w.copy(completion = dc, completionBytes = bytes)
  }

  /** One J01-style job report, an element of `decision-run-outcome-v1` `jobs` (Q-3 tests). */
  def jobReport(job: String, jobId: String): WireValue =
    Enc.obj(
      "job" -> Enc.str(job),
      "jobId" -> Enc.str(jobId),
      "finalState" -> Enc.str("SUCCEEDED"),
      "counters" -> Enc.obj()
    )

  /** Rewrites the outcome of `w` as the committed success with `jobs` as given (Q-3 tests). */
  def rewriteOutcomeJobs(w: Written, jobs: Vector[WireValue]): Unit =
    Files.write(
      w.outcomePath,
      render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)).map { case (k, v) =>
        if (k == "jobs") k -> WireValue.WArray(jobs) else k -> v
      })
    )

  /** Two job reports with one `job` value (Q-3: the outcome cannot be read). */
  def repeatedJobs: Vector[WireValue] =
    Vector(
      jobReport(DecisionJobNames.Decision, "job_local_0001"),
      jobReport(DecisionJobNames.Decision, "job_local_0002")
    )

  /** Deletes `dir` and everything below it without following links or opening any file. */
  def deleteTree(dir: Path): Unit =
    if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
      val walk = Files.walk(dir)
      try
        walk
          .sorted(Comparator.reverseOrder[Path]())
          .forEach(p => Files.delete(p))
      finally walk.close()
    }
}
