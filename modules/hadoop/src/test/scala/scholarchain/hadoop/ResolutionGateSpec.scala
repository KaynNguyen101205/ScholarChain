package scholarchain.hadoop

import java.nio.file.{AccessDeniedException, Files, Path}
import java.nio.file.attribute.PosixFilePermissions

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DcJob,
  ResolutionCompletionState,
  ResolutionOutcomeKind,
  ResolutionOutcomeRefusal,
  ResolutionOutputs,
  ResolutionRunCompletion,
  RrcArtifact,
  RrcUpstream,
  RunId
}

import ResolutionRunFixture.*

// ResolutionGate.openResolution, openResolutionWith and openResolutionInRun in process (JOBS.md,
// "`ResolutionGate.openResolution`", "Bounded subprocess tests for the new gates" and F-17; work order
// 383, I2b). Regular files, symbolic links and directories only: no in-process test creates or opens
// a FIFO (ResolutionGateFifoSpec runs those in a child). The runs are SYNTHETIC trees written by
// ResolutionRunFixture with the core codecs, standing in for a run committed through the F-17 seam;
// their upstreams are a real SYNTHETIC chain opened by its own gates. Expectations are taken from
// JOBS.md's tables (independently stated codes), not from the implementation. SYNTHETIC.
class ResolutionGateSpec extends AnyFunSuite {

  private val base: Path = RunnerArguments.targetRoot.resolve("resolution-gate-spec-i2b")
  private val fs = PipelineTestSupport.localFileSystem
  private lazy val chain: Chain = ResolutionRunFixture.chain

  private def fresh(name: String): Path = {
    val dir = base.resolve(name)
    DecisionRunFixture.deleteTree(dir)
    Files.createDirectories(dir)
    dir.resolve("run")
  }

  private def written(name: String, files: Vector[(String, Array[Byte])] = defaultFiles): Written =
    write(fresh(name), chain.upstreams, files)

  private def synthetic(
      w: Written,
      bounds: ResolutionBounds = ResolutionBounds.Production,
      reads: ResolutionWalkReads = ResolutionWalkReads.Production
  ): Either[ResolutionRefused, ResolutionPublished] =
    ResolutionGate.openResolutionWith(
      fs,
      w.runDir,
      w.runId,
      w.snapshot,
      SyntheticPolicyAcceptance,
      bounds,
      reads,
      "UTF-8"
    )

  private def inRun(
      w: Written,
      staged: String = null,
      bounds: ResolutionBounds = ResolutionBounds.Production,
      reads: ResolutionWalkReads = ResolutionWalkReads.Production
  ): Either[ResolutionRefused, ResolutionPublished] =
    ResolutionGate.openResolutionInRun(
      fs,
      w.runDir,
      w.runId,
      w.snapshot,
      if (staged == null) w.completionSha256 else staged,
      SyntheticPolicyAcceptance,
      bounds,
      reads,
      "UTF-8"
    )

  private def refused(
      r: Either[ResolutionRefused, ResolutionPublished],
      code: ResolutionRefusal,
      detail: String = ""
  ): ResolutionRefused =
    r match {
      case Left(got) =>
        withClue(got.detail) {
          assertResult(code)(got.code)
          assert(got.detail.contains(detail), s"detail does not contain '$detail'")
        }
        got
      case Right(p) => fail(s"expected $code, accepted $p")
    }

  private def accepted(r: Either[ResolutionRefused, ResolutionPublished]): ResolutionPublished =
    r.fold(got => fail("expected accepted, got " + got), identity)

  private def recreate(
      w: Written,
      upstreams: Vector[RrcUpstream] = null,
      jobs: Vector[DcJob] = null,
      artifacts: Vector[RrcArtifact] = null,
      policySha256: String = null
  ): Written = {
    val c = w.completion
    rewriteCompletion(
      w,
      DecisionRunFixture.ok(
        ResolutionRunCompletion.create(
          c.runId,
          c.snapshot,
          c.policyVersion,
          if (policySha256 == null) c.policySha256 else policySha256,
          c.evidenceClass,
          c.producer,
          c.decisionGateByteBound,
          if (jobs == null) c.jobs else jobs,
          if (upstreams == null) c.upstreams else upstreams,
          if (artifacts == null) c.artifacts else artifacts
        )
      )
    )
  }

  private def upstreamsWith(w: Written, role: String)(edit: RrcUpstream => RrcUpstream) =
    w.completion.upstreams.map(u => if (u.role.wire == role) edit(u) else u)

  private def replaceWithDirectory(p: Path): Unit = {
    DecisionRunFixture.deleteTree(p); Files.createDirectory(p)
  }

  private def replaceWithLinkTo(p: Path, target: Path): Unit = {
    DecisionRunFixture.deleteTree(p)
    Files.createSymbolicLink(p, target)
  }

  private def moveAside(p: Path): Path = {
    val aside = p.resolveSibling(p.getFileName.toString + "-aside")
    Files.move(p, aside)
    aside
  }

  private def writeJobCompletion(w: Written, jc: JobCompletion): Written = {
    val bytes = utf8(JobCompletionCodec.render(jc))
    Files.write(w.jobCompletionPath, bytes)
    recreate(w, jobs = Vector(DcJob(Job, sha256(bytes)))).copy(jobCompletionBytes = bytes)
  }

  private def jobCompletionOf(w: Written): JobCompletion =
    JobCompletionCodec.parse(new String(w.jobCompletionBytes, "UTF-8")).get

  private val a0 = part(scholarchain.domain.ResolutionArtifact.Authorships, 0)
  private val a1 = part(scholarchain.domain.ResolutionArtifact.Authorships, 1)
  private val d0 = part(scholarchain.domain.ResolutionArtifact.DerivedDecisions, 0)

  // ---- the control and F-17 regression 5 ---------------------------------------------------------

  test("control: the seam run is accepted under the test-only set, by the gate and in run") {
    val w = written("control")
    val p = accepted(synthetic(w))
    assertResult(w.completion)(p.completion)
    assertResult(w.completionSha256)(p.completionSha256)
    assertResult(Some(ResolutionCompletionState.Committed))(
      p.outcome.map(_.resolutionRunCompletion)
    )
    val q = accepted(inRun(w))
    assertResult(None)(q.outcome)
  }

  test(
    "F-17 regression 5: the public openResolution refuses a seam-committed run POLICY_NOT_ACCEPTED"
  ) {
    val w = written("f17-regression-5")
    assume(System.getProperty("sun.jnu.encoding") == "UTF-8", "the test JVM must use UTF-8 names")
    accepted(synthetic(w))
    refused(
      ResolutionGate.openResolution(fs, w.runDir, w.runId, w.snapshot),
      ResolutionRefusal.PolicyNotAccepted,
      SyntheticPolicyAcceptance.StandInSha256
    )
    // A completion naming a DRAFT policy's hash, read from the pinned DRAFT fixture (never the
    // live policy file, accepted since work order 5A-HE-ACC), is refused by both sets.
    val draft = ResolutionAcceptance.policySha256(DraftPolicyFixture.bytes)
    assertResult(DraftPolicyFixture.Sha256)(draft)
    val d = recreate(written("f17-regression-5-draft"), policySha256 = draft)
    refused(synthetic(d), ResolutionRefusal.PolicyNotAccepted)
    refused(
      ResolutionGate.openResolution(fs, d.runDir, d.runId, d.snapshot),
      ResolutionRefusal.PolicyNotAccepted
    )
  }

  test(
    "ACC through the public openResolution: a completion naming d537eacd… is not refused " +
      "POLICY_NOT_ACCEPTED; one naming the DRAFT hash is (record 583, 1b)"
  ) {
    // Work order 5A-HE-ACC-2: the public entry itself, so that the set it passes is the one under
    // test. Only the (b) refusal is asserted: whether the run is then accepted is not, because
    // whether Production should accept SYNTHETIC input is the open human decision SD-13.
    assume(System.getProperty("sun.jnu.encoding") == "UTF-8", "the test JVM must use UTF-8 names")
    val acceptedSha = DraftPolicyFixture.AcceptedSha256
    assertResult(
      ResolutionAcceptance.policySha256(
        Files.readAllBytes(
          DblpTestSupport.repositoryRoot.resolve(
            "modules/entity-resolution/policy/researcher-resolution-v1.md"
          )
        )
      )
    )(acceptedSha)
    val a = recreate(written("acc-public-accepted"), policySha256 = acceptedSha)
    assertResult(acceptedSha)(a.completion.policySha256)
    // The control: the test-only set never accepts the policy file's hash, so the same run is
    // refused at (b) through the seam; the public entry must not be.
    refused(synthetic(a), ResolutionRefusal.PolicyNotAccepted)
    val public = ResolutionGate.openResolution(fs, a.runDir, a.runId, a.snapshot)
    assert(
      !public.left.toOption.exists(_.code == ResolutionRefusal.PolicyNotAccepted),
      public.left.toOption.map(r => r.code.toString + ": " + r.detail)
    )
    // A completion naming the pinned DRAFT fixture's hash is still refused by the public entry.
    val d = recreate(written("acc-public-draft"), policySha256 = DraftPolicyFixture.Sha256)
    refused(
      ResolutionGate.openResolution(fs, d.runDir, d.runId, d.snapshot),
      ResolutionRefusal.PolicyNotAccepted,
      DraftPolicyFixture.Sha256
    )
  }

  test("the encoding guard stops before any read") {
    val missing = fresh("encoding")
    for (encoding <- Vector("ANSI_X3.4-1968", null))
      refused(
        ResolutionGate.openResolutionWith(
          fs,
          missing,
          Rid,
          Snapshot,
          SyntheticPolicyAcceptance,
          fileNameEncoding = encoding
        ),
        ResolutionRefusal.FileNameEncodingUnsupported
      )
  }

  // ---- (a) -------------------------------------------------------------------------------------

  test(
    "(a): the run directory absent, a regular file, a link to one; a link to the run is followed"
  ) {
    val absent = fresh("run-directory-absent")
    def open(p: Path) = ResolutionGate.openResolutionWith(
      fs,
      p,
      Rid,
      Snapshot,
      SyntheticPolicyAcceptance,
      fileNameEncoding = "UTF-8"
    )
    refused(open(absent), ResolutionRefusal.RunDirectoryNotOpened)
    Files.write(absent, Array[Byte](1))
    refused(open(absent), ResolutionRefusal.RunDirectoryNotOpened, "pre-read")
    val link = fresh("run-directory-link-to-regular")
    Files.createSymbolicLink(link, absent)
    refused(open(link), ResolutionRefusal.RunDirectoryNotOpened, "pre-read")
    val w = written("run-directory-target")
    val toRun = fresh("run-directory-link")
    Files.createSymbolicLink(toRun, w.runDir)
    accepted(
      ResolutionGate.openResolutionWith(
        fs,
        toRun,
        w.runId,
        w.snapshot,
        SyntheticPolicyAcceptance,
        fileNameEncoding = "UTF-8"
      )
    )
  }

  test(
    "(a): no completion is NOT_PUBLISHED; a link or a directory there is COMPLETION_NOT_REGULAR"
  ) {
    val w = written("completion-absent")
    Files.delete(w.completionPath)
    refused(synthetic(w), ResolutionRefusal.NotPublished)
    val l = written("completion-link")
    val elsewhere = l.runDir.resolveSibling("rrc-elsewhere.json")
    Files.write(elsewhere, l.completionBytes)
    replaceWithLinkTo(l.completionPath, elsewhere)
    refused(synthetic(l), ResolutionRefusal.CompletionNotRegular)
    val d = written("completion-directory")
    replaceWithDirectory(d.completionPath)
    refused(synthetic(d), ResolutionRefusal.CompletionNotRegular)
  }

  test("(a): malformed UTF-8 is MALFORMED_RUN_COMPLETION; another run or snapshot is refused") {
    val w = written("completion-utf8")
    val bytes = w.completionBytes.clone()
    bytes(new String(bytes, "UTF-8").indexOf(Snapshot)) = 0xff.toByte
    Files.write(w.completionPath, bytes)
    refused(synthetic(w), ResolutionRefusal.MalformedRunCompletion)
    val r = written("completion-wrong-run")
    refused(
      ResolutionGate.openResolutionWith(
        fs,
        r.runDir,
        DecisionRunFixture.runId(0x99L),
        Snapshot,
        SyntheticPolicyAcceptance,
        fileNameEncoding = "UTF-8"
      ),
      ResolutionRefusal.WrongRunId
    )
    refused(
      ResolutionGate.openResolutionWith(
        fs,
        r.runDir,
        Rid,
        "another-snapshot",
        SyntheticPolicyAcceptance,
        fileNameEncoding = "UTF-8"
      ),
      ResolutionRefusal.WrongSnapshot
    )
  }

  test("(a) bound: exactly the bound is read; one byte more is COMPLETION_TOO_LARGE") {
    val w = written("completion-bound")
    val n = w.completionBytes.length.toLong
    accepted(synthetic(w, ResolutionBounds.Production.copy(completion = n)))
    refused(
      synthetic(w, ResolutionBounds.Production.copy(completion = n - 1)),
      ResolutionRefusal.CompletionTooLarge
    )
  }

  test("(a) in run: other bytes are STAGED_COMPLETION_MISMATCH; oversize comes before it") {
    val w = written("completion-staged")
    // Another strict completion of the same run and snapshot, one listed SHA-256 changed.
    val changed = recreate(
      w,
      artifacts = w.completion.artifacts.map(a =>
        if (a.files.isEmpty) a
        else a.copy(files = a.files.map(f => f.copy(sha256 = "sha256:" + "0" * 64)))
      )
    )
    refused(inRun(changed, staged = w.completionSha256), ResolutionRefusal.StagedCompletionMismatch)
    val n = changed.completionBytes.length.toLong
    refused(
      inRun(
        changed,
        staged = w.completionSha256,
        bounds = ResolutionBounds.Production.copy(completion = n - 1)
      ),
      ResolutionRefusal.CompletionTooLarge
    )
    refused(
      inRun(
        changed,
        staged = w.completionSha256,
        bounds = ResolutionBounds.Production.copy(completion = n)
      ),
      ResolutionRefusal.StagedCompletionMismatch
    )
  }

  // ---- (g) and its place before (b) --------------------------------------------------------------

  private def withOutcome(name: String)(edit: OutcomeArgs => OutcomeArgs): Written = {
    val w = written(name)
    relist(w.runDir, chain.upstreams, w.files, outcome = edit)
  }

  test("(g): each outcome that fails the rule is OUTCOME_NOT_SUCCEEDED with the rule's token") {
    val cases = Vector(
      "revocation-failed" -> ((a: OutcomeArgs) =>
        a.copy(
          outcome = ResolutionOutcomeKind.Failed,
          exitCode = 3L,
          failureReason = Some("RESOLUTION_CHECK_REFUSED"),
          state = ResolutionCompletionState.RevocationFailed,
          published = true
        )
      ) -> ResolutionOutcomeRefusal.NotSucceeded,
      "not-succeeded" -> ((a: OutcomeArgs) =>
        a.copy(
          outcome = ResolutionOutcomeKind.Failed,
          exitCode = 3L,
          failureReason = Some("JOB_FAILED"),
          state = ResolutionCompletionState.NotStaged,
          published = false,
          completionSha256 = None
        )
      ) -> ResolutionOutcomeRefusal.NotSucceeded,
      "another-run" -> ((a: OutcomeArgs) => a.copy(runId = DecisionRunFixture.runId(0x77L))) ->
        ResolutionOutcomeRefusal.WrongRun,
      "another-snapshot" -> ((a: OutcomeArgs) => a.copy(snapshot = "another-snapshot")) ->
        ResolutionOutcomeRefusal.WrongSnapshot
    )
    for (((name, edit), rule) <- cases) {
      val r = refused(
        synthetic(withOutcome("outcome-" + name)(edit)),
        ResolutionRefusal.OutcomeNotSucceeded,
        rule.wire
      )
      assertResult(Some(rule))(r.outcomeRule)
    }
  }

  test(
    "(g): no outcome, malformed UTF-8, R9 and R10 records and a passed bound are OUTCOME_NOT_READABLE"
  ) {
    val missing = written("outcome-missing")
    Files.delete(missing.outcomePath)
    refused(synthetic(missing), ResolutionRefusal.OutcomeNotReadable)
    val utf = written("outcome-utf8")
    val bytes = Files.readAllBytes(utf.outcomePath)
    bytes(new String(bytes, "UTF-8").indexOf(Snapshot)) = 0xc0.toByte
    Files.write(utf.outcomePath, bytes)
    refused(synthetic(utf), ResolutionRefusal.OutcomeNotReadable)
    // R9: NOT_STAGED with resolutionPublished true (made from a decodable NOT_STAGED record).
    val r9 = withOutcome("outcome-r9")(a =>
      a.copy(
        outcome = ResolutionOutcomeKind.Failed,
        exitCode = 3L,
        failureReason = Some("JOB_FAILED"),
        state = ResolutionCompletionState.NotStaged,
        published = false,
        completionSha256 = None
      )
    )
    val text = new String(Files.readAllBytes(r9.outcomePath), "UTF-8")
    assert(text.contains("\"resolutionPublished\":false"))
    Files.write(
      r9.outcomePath,
      utf8(text.replace("\"resolutionPublished\":false", "\"resolutionPublished\":true"))
    )
    refused(synthetic(r9), ResolutionRefusal.OutcomeNotReadable, "R9")
    // R10: two jobs elements with one job name (a record the encoder refuses, made as text).
    val r10 = written("outcome-r10")
    val t10 = new String(Files.readAllBytes(r10.outcomePath), "UTF-8")
    val jobsAt = t10.indexOf("\"jobs\":[") + "\"jobs\":[".length
    val element = t10.substring(jobsAt, t10.indexOf("}}]", jobsAt) + 2)
    Files.write(
      r10.outcomePath,
      utf8(t10.substring(0, jobsAt) + element + "," + t10.substring(jobsAt))
    )
    refused(synthetic(r10), ResolutionRefusal.OutcomeNotReadable, "R10")
    val bound = written("outcome-bound")
    val n = Files.size(bound.outcomePath)
    accepted(synthetic(bound, ResolutionBounds.Production.copy(outcome = n)))
    refused(
      synthetic(bound, ResolutionBounds.Production.copy(outcome = n - 1)),
      ResolutionRefusal.OutcomeNotReadable
    )
  }

  test(
    "(g) comes before (b): with the production set an unreadable outcome is not POLICY_NOT_ACCEPTED"
  ) {
    val w = written("outcome-before-policy")
    Files.delete(w.outcomePath)
    refused(
      ResolutionGate.openResolutionWith(
        fs,
        w.runDir,
        w.runId,
        w.snapshot,
        ResolutionAcceptance.Production,
        fileNameEncoding = "UTF-8"
      ),
      ResolutionRefusal.OutcomeNotReadable
    )
  }

  test("the in-run check does not read the outcome") {
    val w = written("in-run-no-outcome")
    Files.delete(w.outcomePath)
    accepted(inRun(w))
  }

  // ---- Upstreams ---------------------------------------------------------------------------------

  test("Upstreams: each recorded value differing from its gate's is UPSTREAM_MISMATCH") {
    val cases: Vector[(String, String, RrcUpstream => RrcUpstream)] = Vector(
      ("decision-sha", "DECISION", u => u.copy(completionSha256 = "sha256:" + "1" * 64)),
      ("decision-label", "DECISION", u => u.copy(labels = Vector("another-decision-policy-v0"))),
      ("candidate-evidence", "CANDIDATE", u => u.copy(evidenceClass = "REAL_SAMPLE_DERIVED")),
      (
        "candidate-label",
        "CANDIDATE",
        u => u.copy(labels = Vector(u.labels(0), "candidate-features-v9"))
      ),
      ("identifier-sha", "IDENTIFIER", u => u.copy(completionSha256 = "sha256:" + "2" * 64)),
      ("dblp-sha", "DBLP_EXTRACT", u => u.copy(completionSha256 = "sha256:" + "3" * 64)),
      ("source-evidence", "SOURCE_NORMALIZE", u => u.copy(evidenceClass = "REAL_SAMPLE_DERIVED"))
    )
    for ((name, role, edit) <- cases) {
      val w = written("upstream-" + name)
      refused(
        synthetic(recreate(w, upstreams = upstreamsWith(w, role)(edit))),
        ResolutionRefusal.UpstreamMismatch,
        role
      )
    }
  }

  test("Upstreams: an upstream its gate refuses is UPSTREAM_REFUSED") {
    val cases: Vector[(String, String, RrcUpstream => RrcUpstream)] = Vector(
      ("decision-absent", "DECISION", u => u.copy(runDir = u.runDir + "-absent")),
      ("decision-run-id", "DECISION", u => u.copy(runId = DecisionRunFixture.runId(0x55L))),
      ("candidate-absent", "CANDIDATE", u => u.copy(runDir = u.runDir + "-absent")),
      ("dblp-run-id", "DBLP_EXTRACT", u => u.copy(runId = DecisionRunFixture.runId(0x56L))),
      ("identifier-snapshot", "IDENTIFIER", u => u.copy(snapshot = "another-snapshot")),
      ("source-absent", "SOURCE_NORMALIZE", u => u.copy(runDir = u.runDir + "-absent"))
    )
    for ((name, role, edit) <- cases) {
      val w = written("upstream-" + name)
      refused(
        synthetic(recreate(w, upstreams = upstreamsWith(w, role)(edit))),
        ResolutionRefusal.UpstreamRefused,
        role
      )
    }
  }

  test("Upstreams: a decision run whose listed file changed is not bound, so UPSTREAM_REFUSED") {
    // A copy of the chain's decision run with one listed part changed, recorded with its own Dc.
    val dir = fresh("upstream-decision-changed").resolveSibling("decision")
    val d = DecisionRunFixture.write(dir)
    Files.write(
      d.at(DecisionRunFixture.partPath(1)),
      DecisionRunFixture.partBytes(Vector(DecisionRunFixture.decisionLine(9)))
    )
    val w = written("upstream-decision-changed-run")
    val edited = upstreamsWith(w, "DECISION")(u => u.copy(runDir = dir.toAbsolutePath.toString))
    refused(
      synthetic(recreate(w, upstreams = edited)),
      ResolutionRefusal.UpstreamRefused,
      "not bound"
    )
  }

  // ---- Jobs --------------------------------------------------------------------------------------

  test("Jobs: a jobs list other than ResolutionJobNames.All is COMPLETION_MISMATCH") {
    val w = written("jobs-list")
    refused(
      synthetic(recreate(w, jobs = Vector(DcJob("AnotherJob", sha256(w.jobCompletionBytes))))),
      ResolutionRefusal.CompletionMismatch,
      "jobs is"
    )
  }

  test("Jobs: absent, a link or a directory at job-completion.json") {
    val absent = written("jobs-absent")
    Files.delete(absent.jobCompletionPath)
    refused(synthetic(absent), ResolutionRefusal.JobCompletionMissing)
    val link = written("jobs-link")
    val elsewhere = link.runDir.resolveSibling("jc-elsewhere.json")
    Files.write(elsewhere, link.jobCompletionBytes)
    replaceWithLinkTo(link.jobCompletionPath, elsewhere)
    refused(synthetic(link), ResolutionRefusal.JobCompletionNotRegular)
    val dir = written("jobs-directory")
    replaceWithDirectory(dir.jobCompletionPath)
    refused(synthetic(dir), ResolutionRefusal.JobCompletionNotRegular)
  }

  test(
    "Jobs: segment precedence: a link to the real directory or a regular file at <job> or output"
  ) {
    for (segment <- Vector(Job, Output)) {
      val tag = segment.replace('/', '-')
      val l = written("jobs-segment-link-" + tag)
      val aside = moveAside(l.at(segment))
      Files.createSymbolicLink(l.at(segment), aside)
      refused(synthetic(l), ResolutionRefusal.JobCompletionNotRegular)
      val r = written("jobs-segment-regular-" + tag)
      moveAside(r.at(segment))
      Files.write(r.at(segment), Array[Byte](1))
      refused(synthetic(r), ResolutionRefusal.JobCompletionNotRegular)
    }
    val missing = written("jobs-output-missing")
    moveAside(missing.output)
    refused(synthetic(missing), ResolutionRefusal.JobCompletionMissing)
  }

  test(
    "Jobs: malformed UTF-8, another SHA-256, job, RunId or snapshot, or other files are COMPLETION_MISMATCH"
  ) {
    val utf = written("jobs-utf8")
    val bytes = utf.jobCompletionBytes.clone()
    bytes(new String(bytes, "UTF-8").indexOf(Snapshot)) = 0xff.toByte
    Files.write(utf.jobCompletionPath, bytes)
    refused(
      synthetic(recreate(utf, jobs = Vector(DcJob(Job, sha256(bytes))))),
      ResolutionRefusal.CompletionMismatch,
      "strict"
    )
    val sha = written("jobs-sha")
    Files.write(sha.jobCompletionPath, sha.jobCompletionBytes ++ utf8(" "))
    refused(synthetic(sha), ResolutionRefusal.CompletionMismatch, "the completion lists")
    def edited(name: String)(edit: JobCompletion => JobCompletion): Unit = {
      val w = written("jobs-" + name)
      refused(
        synthetic(writeJobCompletion(w, edit(jobCompletionOf(w)))),
        ResolutionRefusal.CompletionMismatch
      )
    }
    edited("another-job")(_.copy(job = "AnotherJob"))
    edited("another-run")(_.copy(runId = DecisionRunFixture.runId(0x66L).value))
    edited("another-snapshot")(_.copy(snapshot = "another-snapshot"))
    edited("one-more")(jc =>
      jc.copy(files =
        jc.files :+ PublishedFile("authorships/part-r-00009", 1L, "sha256:" + "4" * 64)
      )
    )
    edited("one-fewer")(jc => jc.copy(files = jc.files.dropRight(1)))
    edited("other-length")(jc => jc.copy(files = jc.files.map(f => f.copy(bytes = f.bytes + 1))))
  }

  test("Jobs bound: exactly the bound is read; one byte more is JOB_COMPLETION_TOO_LARGE") {
    val w = written("jobs-bound")
    val n = w.jobCompletionBytes.length.toLong
    accepted(synthetic(w, ResolutionBounds.Production.copy(jobCompletion = n)))
    refused(
      synthetic(w, ResolutionBounds.Production.copy(jobCompletion = n - 1)),
      ResolutionRefusal.JobCompletionTooLarge
    )
  }

  // ---- (c) and (d) -------------------------------------------------------------------------------

  test("(c): the listed-bytes bound is checked before any file; exactly the sum is accepted") {
    val w = written("listed-bound")
    val sum = w.files.map(_._2.length.toLong).sum
    accepted(synthetic(w, ResolutionBounds.Production.copy(listedBytes = sum)))
    refused(
      synthetic(w, ResolutionBounds.Production.copy(listedBytes = sum - 1)),
      ResolutionRefusal.ResolutionLimitExceeded
    )
  }

  test("(c): removed or linked parts and segments, directories and regular files in their place") {
    val removed = written("c-removed")
    Files.delete(removed.at(a1))
    refused(synthetic(removed), ResolutionRefusal.MissingFile, a1)
    val link = written("c-link")
    val elsewhere = link.runDir.resolveSibling("part-elsewhere")
    Files.copy(link.at(a1), elsewhere)
    replaceWithLinkTo(link.at(a1), elsewhere)
    refused(synthetic(link), ResolutionRefusal.MissingFile, a1)
    val segmentLink = written("c-segment-link")
    val dir = segmentLink.at(a0).getParent
    val aside = moveAside(dir)
    Files.createSymbolicLink(dir, aside)
    refused(synthetic(segmentLink), ResolutionRefusal.MissingFile)
    val directory = written("c-directory")
    replaceWithDirectory(directory.at(d0))
    refused(synthetic(directory), ResolutionRefusal.FileNotRegular, d0)
    val segmentRegular = written("c-segment-regular")
    val dd = segmentRegular.at(d0).getParent
    moveAside(dd)
    Files.write(dd, Array[Byte](1))
    refused(synthetic(segmentRegular), ResolutionRefusal.FileNotRegular)
  }

  test(
    "(c): one byte appended is WRONG_SIZE; one byte changed is WRONG_HASH; the lesser path decides"
  ) {
    val size = written("c-size")
    Files.write(size.at(a1), Files.readAllBytes(size.at(a1)) ++ Array[Byte](0x0a))
    refused(synthetic(size), ResolutionRefusal.WrongSize, a1)
    def changed(p: Path): Unit = {
      val b = Files.readAllBytes(p)
      b(5) = (b(5) ^ 1).toByte
      Files.write(p, b)
    }
    val hash = written("c-hash")
    changed(hash.at(a1))
    refused(synthetic(hash), ResolutionRefusal.WrongHash, a1)
    // a0 < a1 under UnsignedUtf8.
    val order1 = written("c-order-1")
    changed(order1.at(a0))
    Files.delete(order1.at(a1))
    refused(synthetic(order1), ResolutionRefusal.WrongHash, a0)
    val order2 = written("c-order-2")
    Files.delete(order2.at(a0))
    changed(order2.at(a1))
    refused(synthetic(order2), ResolutionRefusal.MissingFile, a0)
  }

  test(
    "(d): records other than the LF count, or bytes after the last LF, are COMPLETION_MISMATCH"
  ) {
    val w = written("d-records")
    refused(
      synthetic(
        recreate(
          w,
          artifacts = w.completion.artifacts.map(a =>
            if (a.files.isEmpty) a else a.copy(records = a.records + 1)
          )
        )
      ),
      ResolutionRefusal.CompletionMismatch,
      "records"
    )
    val files = defaultFiles.map { case (p, b) => if (p == a1) p -> b.dropRight(1) else p -> b }
    val u = written("d-unterminated", files)
    refused(synthetic(u), ResolutionRefusal.CompletionMismatch, "after the last LF")
  }

  // ---- (e) ---------------------------------------------------------------------------------------

  private def reversedReads: ResolutionWalkReads =
    ResolutionWalkReads.Production.copy(enumerate =
      (h, d) => ResolutionWalkReads.Production.enumerate(h, d).toVector.sorted.reverse.iterator
    )

  /** Production reads with the attribute reads of `failAttributes`, the opens of `failOpens` and
    * the enumerations (after their first entry) of `failEnumerations` throwing
    * `AccessDeniedException`; every enumeration is put in an order by `order`. Paths are relative
    * to the run directory. `enumerated` records each directory enumerated.
    */
  private final class Injected(
      failAttributes: Set[String] = Set.empty,
      failOpens: Set[String] = Set.empty,
      failEnumerations: Set[String] = Set.empty,
      order: Vector[String] => Vector[String] = identity,
      onEnumerate: String => Unit = _ => ()
  ) {
    val enumerated = scala.collection.mutable.ArrayBuffer.empty[String]
    private val p = ResolutionWalkReads.Production
    val reads: ResolutionWalkReads = ResolutionWalkReads(
      (h, d) => {
        enumerated += d
        onEnumerate(d)
        val names = order(p.enumerate(h, d).toVector)
        if (failEnumerations(d))
          names.iterator.take(1) ++ new Iterator[String] {
            def hasNext = true
            def next(): String = throw new AccessDeniedException(d)
          }
        else names.iterator
      },
      (h, d, n) =>
        if (failAttributes(d + "/" + n)) throw new AccessDeniedException(d + "/" + n)
        else p.attributes(h, d, n),
      (h, d, n) =>
        if (failOpens(d + "/" + n)) throw new AccessDeniedException(d + "/" + n)
        else p.openDirectory(h, d, n)
    )
  }

  private val orders: Vector[Vector[String] => Vector[String]] = Vector(
    _.sorted,
    _.sorted.reverse,
    v => v.sorted.drop(1) ++ v.sorted.take(1),
    v => v.sorted.reverse.drop(1) ++ v.sorted.reverse.take(1)
  )

  test(
    "(e): an unlisted file is UNLISTED_FILE; a regular sidecar is accepted; .extra.crc is not one"
  ) {
    val w = written("e-unlisted")
    Files.write(w.at(Output + "/authorships/zz-extra"), Array[Byte](1))
    refused(synthetic(w), ResolutionRefusal.UnlistedFile, "zz-extra")
    val crc = written("e-extra-crc")
    Files.write(crc.at(Output + "/authorships/.extra.crc"), Array[Byte](1))
    refused(synthetic(crc), ResolutionRefusal.UnlistedFile, ".extra.crc")
    refused(inRun(crc), ResolutionRefusal.UnlistedFile, ".extra.crc")
  }

  test("(e) D8: a sidecar name holding a link or a directory is UNLISTED_ENTRY, never opened") {
    val link = written("e-sidecar-link")
    replaceWithLinkTo(
      link.at(Output + "/authorships/.part-r-00000.crc"),
      link.runDir.resolveSibling("no-such-target")
    )
    refused(synthetic(link), ResolutionRefusal.UnlistedEntry, ".part-r-00000.crc")
    val dir = written("e-sidecar-directory")
    replaceWithDirectory(dir.at(Output + "/derived-decisions/.part-r-00000.crc"))
    refused(synthetic(dir), ResolutionRefusal.UnlistedEntry, "derived-decisions/.part-r-00000.crc")
  }

  test(
    "(e) required regression: two failed sidecar reads and a lesser unlisted file give READ_FAILED at the lesser failed path, in every order"
  ) {
    val w = written("e-failed-reads")
    Files.write(w.at(Output + "/derived-decisions/.part-r-00000.crc"), Array[Byte](1))
    Files.write(w.at(Output + "/authorships/.a"), Array[Byte](1))
    val failing = Set(
      Output + "/authorships/.part-r-00000.crc",
      Output + "/derived-decisions/.part-r-00000.crc"
    )
    for (order <- orders) {
      val r = refused(
        synthetic(w, reads = new Injected(failAttributes = failing, order = order).reads),
        ResolutionRefusal.ReadFailed
      )
      assert(r.detail.startsWith(Output + "/authorships/.part-r-00000.crc:"), r.detail)
    }
    // Without the failures the violation decides.
    refused(synthetic(w), ResolutionRefusal.UnlistedFile, "authorships/.a")
    // An enumeration that throws is a failed read at its directory.
    val e = refused(
      synthetic(
        w,
        reads = new Injected(failEnumerations = Set(Output + "/derived-decisions")).reads
      ),
      ResolutionRefusal.ReadFailed
    )
    assert(e.detail.startsWith(Output + "/derived-decisions:"), e.detail)
  }

  test(
    "(e) BC-S2-1: a directory (c) reached that can no longer be walked stops (e) with the walk's code"
  ) {
    val w = written("e-bc-s2-1")
    val target = w.at(Output + "/derived-decisions")
    val moved = new Injected(
      failAttributes = Set(Output + "/authorships/.part-r-00000.crc"),
      onEnumerate = d =>
        if (d == Output + "/authorships" && Files.exists(target))
          Files.move(target, target.resolveSibling("moved"))
    )
    refused(synthetic(w, reads = moved.reads), ResolutionRefusal.MissingFile, "derived-decisions")
  }

  // ---- (p), in-run only ----------------------------------------------------------------------------

  private def pCase(name: String)(change: Written => Unit): Written = {
    val w = written("p-" + name)
    change(w)
    w
  }

  test(
    "(p): _SUCCESS deleted, a link or a directory there; the public reader accepts them (BD-3)"
  ) {
    val deleted = pCase("success-deleted")(w => Files.delete(w.output.resolve("_SUCCESS")))
    refused(inRun(deleted), ResolutionRefusal.SuccessMarkerMissing)
    accepted(synthetic(deleted))
    val link = pCase("success-link")(w =>
      replaceWithLinkTo(w.output.resolve("_SUCCESS"), w.runDir.resolveSibling("no-such-target"))
    )
    refused(inRun(link), ResolutionRefusal.SuccessMarkerNotRegular)
    val dir = pCase("success-directory")(w => replaceWithDirectory(w.output.resolve("_SUCCESS")))
    refused(inRun(dir), ResolutionRefusal.SuccessMarkerNotRegular)
  }

  test(
    "(p): unlisted files and entries where no listed file is; the public reader accepts them (BD-3)"
  ) {
    val cases: Vector[(String, Written => Unit, ResolutionRefusal, String)] = Vector(
      (
        "rejects",
        w => {
          Files.createDirectories(w.output.resolve("rejects"));
          Files.write(w.output.resolve("rejects/part-r-00000"), Array[Byte](1))
        },
        ResolutionRefusal.UnlistedFile,
        "rejects/part-r-00000"
      ),
      (
        "review-items",
        w => {
          Files.createDirectories(w.output.resolve("review-items"));
          Files.write(w.output.resolve("review-items/part-r-00000"), Array[Byte](1))
        },
        ResolutionRefusal.UnlistedFile,
        "review-items/part-r-00000"
      ),
      (
        "stats",
        w => Files.write(w.output.resolve("stats"), Array[Byte](1)),
        ResolutionRefusal.UnlistedFile,
        "/stats"
      ),
      (
        "deep",
        w => {
          Files.createDirectories(w.output.resolve("d1/d2"));
          Files.write(w.output.resolve("d1/d2/f"), Array[Byte](1))
        },
        ResolutionRefusal.UnlistedFile,
        "d1/d2/f"
      ),
      (
        "extra-link",
        w =>
          Files.createSymbolicLink(
            w.output.resolve("extra-link"),
            w.runDir.resolveSibling("no-such-target")
          ),
        ResolutionRefusal.UnlistedEntry,
        "extra-link"
      ),
      (
        "crc-link",
        w =>
          Files.createSymbolicLink(
            w.output.resolve(".x.crc"),
            w.runDir.resolveSibling("no-such-target")
          ),
        ResolutionRefusal.UnlistedEntry,
        ".x.crc"
      )
    )
    for ((name, change, code, detail) <- cases) {
      val w = pCase(name)(change)
      refused(inRun(w), code, detail)
      accepted(synthetic(w))
    }
  }

  test("(p): an empty directory and a top-level .extra.crc are accepted") {
    val w = pCase("accepted")(w => {
      Files.createDirectories(w.output.resolve("empty"))
      Files.write(w.output.resolve(".extra.crc"), Array[Byte](1))
    })
    accepted(inRun(w))
  }

  test("(p): 17 levels below output/ is OUTPUT_WALK_LIMIT_EXCEEDED; 16 levels are walked") {
    def levels(n: Int): String = (1 to n).map("l" + _).mkString("/")
    val deep = pCase("depth-17")(w => Files.createDirectories(w.output.resolve(levels(17))))
    refused(inRun(deep), ResolutionRefusal.OutputWalkLimitExceeded, levels(17))
    val ok16 = pCase("depth-16")(w => Files.createDirectories(w.output.resolve(levels(16))))
    accepted(inRun(ok16))
    val file16 = pCase("depth-16-file")(w => {
      Files.createDirectories(w.output.resolve(levels(16)))
      Files.write(w.output.resolve(levels(16) + "/f"), Array[Byte](1))
    })
    refused(inRun(file16), ResolutionRefusal.UnlistedFile, levels(16) + "/f")
  }

  test("(p): the least violation path decides, whatever the stream order") {
    val w = pCase("least-violation")(w => {
      for (d <- Vector("zz", "aa")) {
        Files.createDirectories(w.output.resolve(d))
        Files.write(w.output.resolve(d + "/x"), Array[Byte](1))
      }
    })
    for (order <- orders) {
      val r =
        refused(inRun(w, reads = new Injected(order = order).reads), ResolutionRefusal.UnlistedFile)
      assert(r.detail.startsWith(Output + "/aa/x:"), r.detail)
    }
  }

  private def mmZz(w: Written): Unit =
    for (d <- Vector("mm", "zz")) Files.createDirectories(w.output.resolve(d))

  test(
    "(p) injected failed reads: OUTPUT_WALK_FAILED at the least failed-read path, in every order"
  ) {
    val trees = written("p-injected")
    mmZz(trees)
    Files.createDirectories(trees.output.resolve("aa"))
    Files.write(trees.output.resolve("aa/x"), Array[Byte](1))
    Files.write(trees.output.resolve("zz/y"), Array[Byte](1))
    Files.write(trees.output.resolve("zz/z"), Array[Byte](1))
    def at(r: ResolutionRefused, path: String): Unit =
      assert(r.detail.startsWith(Output + "/" + path + ":"), r.detail)
    for (order <- orders) {
      at(
        refused(
          inRun(trees, reads = new Injected(failOpens = Set(Output + "/mm"), order = order).reads),
          ResolutionRefusal.OutputWalkFailed
        ),
        "mm"
      )
      at(
        refused(
          inRun(
            trees,
            reads =
              new Injected(failOpens = Set(Output + "/mm", Output + "/zz"), order = order).reads
          ),
          ResolutionRefusal.OutputWalkFailed
        ),
        "mm"
      )
      at(
        refused(
          inRun(trees, reads = new Injected(failOpens = Set(Output + "/zz"), order = order).reads),
          ResolutionRefusal.OutputWalkFailed
        ),
        "zz"
      )
      val attr = new Injected(failAttributes = Set(Output + "/aa"), order = order)
      at(refused(inRun(trees, reads = attr.reads), ResolutionRefusal.OutputWalkFailed), "aa")
      assert(!attr.enumerated.contains(Output + "/aa"), "aa must not be walked")
      at(
        refused(
          inRun(
            trees,
            reads = new Injected(failEnumerations = Set(Output + "/zz"), order = order).reads
          ),
          ResolutionRefusal.OutputWalkFailed
        ),
        "zz"
      )
    }
    // The same trees with no read failing: the public reader accepts them (no walk; BD-3).
    accepted(synthetic(trees))
  }

  test(
    "(p) real permissions (N-b): mode-000 directories, cancelled where mode 000 does not block"
  ) {
    val probeDir = base.resolve("p-permission-probe")
    DecisionRunFixture.deleteTree(probeDir)
    Files.createDirectories(probeDir)
    val probe = probeDir.resolve("probe")
    Files.createDirectory(probe)
    Files.setPosixFilePermissions(probe, PosixFilePermissions.fromString("---------"))
    val blocks =
      try { Files.newDirectoryStream(probe).close(); false }
      catch { case _: AccessDeniedException => true }
      finally Files.setPosixFilePermissions(probe, PosixFilePermissions.fromString("rwx------"))
    DecisionRunFixture.deleteTree(probeDir)
    assume(
      blocks,
      "mode 000 does not block uid " + new com.sun.security.auth.module.UnixSystem().getUid + "; covered by the injected cases"
    )
    val closed = PosixFilePermissions.fromString("---------")
    val open = PosixFilePermissions.fromString("rwx------")
    def withClosed(w: Written, dirs: Vector[String])(body: => Unit): Unit = {
      dirs.foreach(d => Files.setPosixFilePermissions(w.output.resolve(d), closed))
      try body
      finally dirs.foreach(d => Files.setPosixFilePermissions(w.output.resolve(d), open))
    }
    val one = written("p-mode-000-one")
    mmZz(one)
    withClosed(one, Vector("mm")) {
      assert(
        refused(inRun(one), ResolutionRefusal.OutputWalkFailed).detail.startsWith(Output + "/mm:")
      )
    }
    val two = written("p-mode-000-two")
    mmZz(two)
    withClosed(two, Vector("mm", "zz")) {
      assert(
        refused(inRun(two), ResolutionRefusal.OutputWalkFailed).detail.startsWith(Output + "/mm:")
      )
    }
    val three = written("p-mode-000-three")
    mmZz(three)
    Files.createDirectories(three.output.resolve("aa"))
    Files.write(three.output.resolve("aa/x"), Array[Byte](1))
    withClosed(three, Vector("zz")) {
      assert(
        refused(inRun(three), ResolutionRefusal.OutputWalkFailed).detail.startsWith(Output + "/zz:")
      )
    }
  }

  test("(e) before (p): an added authorships/.extra.crc is UNLISTED_FILE in both checks") {
    val w = written("e-before-p")
    Files.write(w.at(Output + "/authorships/.extra.crc"), Array[Byte](1))
    Files.delete(w.output.resolve("_SUCCESS"))
    refused(inRun(w), ResolutionRefusal.UnlistedFile, ".extra.crc")
    refused(synthetic(w), ResolutionRefusal.UnlistedFile, ".extra.crc")
  }

  // ---- (f) ---------------------------------------------------------------------------------------

  test("(f): a line that is not canonical, or not strict UTF-8, is RECORD_DECODE_FAILED") {
    def relisted(name: String, bytes: Array[Byte]): Written = {
      val files = defaultFiles.map { case (p, b) => if (p == a1) p -> bytes else p -> b }
      val w = written(name, files)
      w
    }
    val spaced = utf8("{ " + new String(authorshipLine(2), "UTF-8").drop(1) + "\n")
    refused(
      synthetic(relisted("f-not-canonical", spaced)),
      ResolutionRefusal.RecordDecodeFailed,
      a1 + ", line 1"
    )
    val malformed = withLf(authorshipLine(2)).clone()
    malformed(new String(malformed, "UTF-8").indexOf("synthetic/")) = 0xff.toByte
    refused(synthetic(relisted("f-malformed", malformed)), ResolutionRefusal.RecordDecodeFailed, a1)
    // A line longer than the line bound never decodes; the longest line at exactly the bound does.
    val w = written("f-line-bound")
    val longest = w.files.flatMap(f => DecisionRunGate.splitLines(f._2)).map(_.length).max
    accepted(synthetic(w, ResolutionBounds.Production.copy(maxLineBytes = longest)))
    refused(
      synthetic(w, ResolutionBounds.Production.copy(maxLineBytes = longest - 1)),
      ResolutionRefusal.RecordDecodeFailed
    )
  }

  test("each in-run check of the Jobs step and (c) gives the same code as the gate") {
    val jc = written("in-run-jobs")
    Files.delete(jc.jobCompletionPath)
    refused(inRun(jc), ResolutionRefusal.JobCompletionMissing)
    val c = written("in-run-c")
    Files.delete(c.at(a0))
    refused(inRun(c), ResolutionRefusal.MissingFile, a0)
  }
}
