package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths}

import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*

import org.apache.hadoop.fs.{FileSystem, Path as HadoopPath}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DcJob,
  MatchOutcome,
  ResolutionArtifact,
  ResolutionCompletionState,
  ResolutionOutputs,
  ResolutionRunCompletion,
  ResolutionRunOutcome,
  ResolutionUpstreamRole,
  RunConfigEntry,
  RunId
}

import DecisionRunFixture.ok

// J11's driver in process (work order 5A-HE-I3; JOBS.md, J11): runs committed through the F-17 seam
// (`ResolutionPipeline.runWith(…, SyntheticPolicyAcceptance)`) over the SYNTHETIC chain of
// `ResolutionChainFixture`, the F-17 regressions 2 (in process), 5 and 6, the D1 slot `runDir`
// regressions with the gate-pass seam, the driver obligations of records 380 and 391, the copy
// pass, F7, the pre-staging bounds, the in-run check through `ResolutionSeams.afterCommit`, step
// (p)(2) at gate level, H-1's per-role pre-open refusal (which replaces BC-6's pin), Q-3 for a
// decision outcome with a repeated job name at the gate pass (S2, and S1 with a second decision
// entry), the copy pass and U3, W-6's exception paths of F7, and the determinism classes C1 to C3.
class ResolutionPipelineSpec extends AnyFunSuite {
  import ResolutionChainFixture.*

  private def fs: FileSystem = PipelineTestSupport.localFileSystem

  private def synthetic(c: Case, seams: ResolutionSeams = ResolutionSeams()): ResolutionRunResult =
    ResolutionPipeline.runWith(c.params, SyntheticPolicyAcceptance, seams)

  private def outcomeOf(runDir: Path): ResolutionRunOutcome =
    ok(
      ResolutionRunOutcome.readBytes(
        Files.readAllBytes(runDir.resolve(ResolutionRunOutcome.FileName))
      )
    )

  private def completionBytes(runDir: Path): Array[Byte] =
    Files.readAllBytes(runDir.resolve(ResolutionRunCompletion.FileName))

  private def completionOf(runDir: Path): ResolutionRunCompletion =
    ok(ResolutionRunCompletion.readBytes(completionBytes(runDir)))

  private def gateSynthetic(runDir: Path, rid: RunId = ResolutionRunFixture.Rid) =
    ResolutionGate.openResolutionWith(fs, runDir, rid, Snapshot, SyntheticPolicyAcceptance)

  private def succeeded(r: ResolutionRunResult): ResolutionRunResult = {
    assert(r.outcome == RunOutcome.Succeeded, r.resultLine + " " + r.detail)
    r
  }

  private def noRunDirectory(c: Case): Unit =
    assert(!Files.exists(c.params.runRoot, LinkOption.NOFOLLOW_LINKS), "the run root exists")

  /** A failed run with a run directory: its state, publication and outcome. */
  private def failedWith(
      r: ResolutionRunResult,
      reason: String,
      state: ResolutionCompletionState,
      inner: Option[String] = None
  ): ResolutionRunOutcome = {
    withClue(r.resultLine + " " + r.detail) {
      assert(r.outcome != RunOutcome.Succeeded)
      assertResult(Some(reason))(r.failureReason)
      if (inner.isDefined) assertResult(inner)(r.innerReason)
      assertResult(Some(state.wire))(r.resolutionRunCompletion)
      assert(r.outcomeWritten)
    }
    val o = outcomeOf(r.runDir.get)
    assertResult(Some(reason))(o.failureReason)
    assertResult(state)(o.resolutionRunCompletion)
    assertResult(r.resolutionPublished)(o.resolutionPublished)
    o
  }

  // ---- the control, F-17 regression 5 and determinism (C1 to C3) ------------------------------

  private lazy val control: (Case, ResolutionRunResult) = {
    val c = prepare("control")
    (c, succeeded(synthetic(c)))
  }

  private def artifactFiles(runDir: Path): Map[String, Array[Byte]] = {
    completionOf(runDir).artifacts
      .flatMap(_.files)
      .map(f => f.path -> Files.readAllBytes(runDir.resolve(f.path)))
      .toMap
  }

  private def lineMultiset(runDir: Path): Map[(String, String), Int] =
    completionOf(runDir).artifacts
      .flatMap { a =>
        a.files.flatMap(f =>
          new String(Files.readAllBytes(runDir.resolve(f.path)), StandardCharsets.UTF_8)
            .split("\n")
            .toVector
            .filter(_.nonEmpty)
            .map(l => (a.artifact.wire, l))
        )
      }
      .groupBy(identity)
      .map { case (k, v) => k -> v.size }

  test("control: a run committed through the F-17 seam (F-17 regression 5, J11-committed)") {
    val (c, r) = control
    val runDir = r.runDir.get
    assertResult(Some("S4"))(r.bindingState)
    assertResult(Some(ResolutionCompletionState.Committed.wire))(r.resolutionRunCompletion)
    assert(r.resolutionPublished && r.outcomeWritten)
    val bytes = completionBytes(runDir)
    assertResult(r.resolutionRunCompletionSha256)(Some(DecisionRunFixture.sha256(bytes)))
    val o = outcomeOf(runDir)
    assertResult(ResolutionCompletionState.Committed)(o.resolutionRunCompletion)
    assertResult(Some(DecisionRunFixture.sha256(bytes)))(o.resolutionRunCompletionSha256)
    assertResult(Vector(ResolutionPipeline.Job))(o.jobs.map(_.job))
    // The test-only set accepts the run; the public reader refuses it (F-17 regression 5).
    assert(gateSynthetic(runDir).isRight, gateSynthetic(runDir))
    val public = ResolutionGate.openResolution(fs, runDir, ResolutionRunFixture.Rid, Snapshot)
    assertResult(Some(ResolutionRefusal.PolicyNotAccepted))(public.left.toOption.map(_.code))
    // The layout: the six artifact directories (those with records), the job completion, _SUCCESS
    // and sidecars, nothing else; the counts artifact has exactly one record.
    val output = runDir.resolve(ResolutionPipeline.Job).resolve("output")
    val top = Files.list(output).iterator().asScala.map(_.getFileName.toString).toSet
    assert(
      top.subsetOf(
        Set(
          "authorships",
          "counts",
          "derived-decisions",
          "membership",
          "researchers",
          "review-items",
          "job-completion.json",
          "_SUCCESS",
          "._SUCCESS.crc"
        )
      ),
      top
    )
    val rrc = completionOf(runDir)
    assertResult(1L)(rrc.artifacts.find(_.artifact == ResolutionArtifact.Counts).get.records)
    assertResult(SyntheticPolicyAcceptance.StandInSha256)(rrc.policySha256)
    assertResult(ResolutionOutputs.Producer)(rrc.producer)
    assertResult(ResolutionUpstreamRole.values)(rrc.upstreams.map(_.role))
    assertResult(c.decision.runDir.toAbsolutePath.toString)(
      rrc.upstreams.find(_.role == ResolutionUpstreamRole.Decision).get.runDir
    )
    // Pre-run counts: decision lines split at LF by the gate (obligation (d)).
    val pre = r.preRunCounts.get
    assertResult(candidates.size.toLong)(pre.decisionLines)
    assertResult(candidates.size.toLong)(pre.decisionRecords)
    assertResult(candidates.size.toLong)(pre.candidates)
  }

  test("C1 and C2: another run root and split size give byte-identical artifacts and completion") {
    val (c, r) = control
    val other = c.params.copy(runRoot = c.dir.resolve("runs-split"), splitBytes = 256L)
    val r2 = succeeded(ResolutionPipeline.runWith(other, SyntheticPolicyAcceptance))
    val a = artifactFiles(r.runDir.get)
    val b = artifactFiles(r2.runDir.get)
    assertResult(a.keySet)(b.keySet)
    a.foreach { case (k, v) => assert(java.util.Arrays.equals(v, b(k)), k) }
    assert(java.util.Arrays.equals(completionBytes(r.runDir.get), completionBytes(r2.runDir.get)))
  }

  test("C3: reducer counts 1 and 4 give the same multiset of lines in every artifact") {
    val (c, r) = control
    val expected = lineMultiset(r.runDir.get)
    Vector(1, 4).foreach { n =>
      val p = c.params.copy(runRoot = c.dir.resolve("runs-r" + n), reducers = n)
      val rn = succeeded(ResolutionPipeline.runWith(p, SyntheticPolicyAcceptance))
      assertResult(expected, "reducers " + n)(lineMultiset(rn.runDir.get))
    }
  }

  // ---- F-17 regressions 2 (in process) and 6 --------------------------------------------------

  test("F-17 regression 2 (in process): the public run with the DRAFT policy is REFUSED with X-9") {
    // The pinned DRAFT fixture, never the live policy file (accepted since work order 5A-HE-ACC).
    val c = prepare("f17-2-draft", policyFile = Draft)
    assertResult(DraftPolicyFixture.Sha256)(
      ResolutionAcceptance.policySha256(Files.readAllBytes(c.params.policyFile))
    )
    val r = ResolutionPipeline.run(c.params)
    assertResult(RunOutcome.Refused)(r.outcome)
    assertResult(Some(ResolutionPipeline.Refusal.PolicyRefused))(r.refusalCode)
    assert(r.policyRefusals.contains("X-9"), r.resultLine)
    assertResult(Some("S4"))(r.bindingState)
    noRunDirectory(c)
    // The stand-in with the public run: also X-9, because only the test-only set accepts it.
    val s = ResolutionPipeline.run(c.params.copy(policyFile = StandIn))
    assertResult(Vector("X-9"))(s.policyRefusals)
    noRunDirectory(c)
  }

  test("ACC through the public run: the live accepted policy file lists no X-9 (record 583, 1a)") {
    // Work order 5A-HE-ACC-2: `ResolutionPipeline.run` itself, so that the set it passes is the
    // one under test. The live policy file hashes to the accepted d537eacd… (human acceptance
    // record), so X-9's policy clause does not hold. SD-13 (human order 609 section 2; work order
    // 5A-HE-J10): the SYNTHETIC chain is then refused at step 8a with
    // PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT, before any run directory exists, instead of
    // committing as it did before (records 568 and 588).
    val c = prepare("acc-public-live", policyFile = LivePolicy)
    assertResult(DraftPolicyFixture.AcceptedSha256)(
      ResolutionAcceptance.policySha256(Files.readAllBytes(c.params.policyFile))
    )
    val r = ResolutionPipeline.run(c.params)
    assert(!r.policyRefusals.contains("X-9"), r.resultLine + " " + r.detail)
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(ResolutionPipeline.Refusal.ProductionSyntheticInput))(r.refusalCode)
    assertResult(Vector.empty)(r.policyRefusals)
    assertResult(Some("S4"))(r.bindingState)
    assertResult(Some("SYNTHETIC"))(r.evidenceClass)
    assert(!r.resolutionPublished && !r.outcomeWritten)
    noRunDirectory(c)
    // The control: the same case with the pinned DRAFT fixture lists X-9 through the same entry.
    val d = ResolutionPipeline.run(
      c.params.copy(policyFile = Draft, runRoot = c.dir.resolve("runs-draft"))
    )
    assert(d.policyRefusals.contains("X-9"), d.resultLine)
  }

  /** The production gates, with every evidence class rewritten to REAL_SAMPLE_DERIVED, consistently
    * across the five runs and every recorded copy (F-17 regression 6).
    */
  private object RealClassGates extends ResolutionGateCalls {
    private val Real = "REAL_SAMPLE_DERIVED"
    private val P = ResolutionGateCalls.Production
    def decision(runDir: Path, bound: Long, enc: String): DecisionRunRead =
      P.decision(runDir, bound, enc) match {
        case p: DecisionRunRead.Present =>
          val d = p.completion
          val dc = ok(
            scholarchain.domain.DecisionRunCompletion.create(
              d.runId,
              d.snapshot,
              d.decisionPolicyVersion,
              Real,
              d.files,
              d.candidate.copy(evidenceClass = Real),
              d.upstreams.map(_.copy(evidenceClass = Real)),
              d.records,
              d.producer,
              d.jobs
            )
          )
          new DecisionRunRead.Present(p.completionContent, dc, Real, p.files)
        case other => other
      }
    def candidate(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
      P.candidate(fs, dir, id, s).map { r =>
        val cc = r.published.completion
        CandidateGateResult(
          new CandidatePublished(
            r.published.jobs,
            cc.copy(upstreams = cc.upstreams.map(_.copy(evidenceClass = Real))),
            r.published.completionSha256
          ),
          Real,
          r.outcomeText
        )
      }
    def identifier(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
      P.identifier(fs, dir, id, s)
        .map(r => r.copy(evidence = r.evidence.copy(evidenceClass = Real)))
    def dblpExtract(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
      P.dblpExtract(fs, dir, id, s).map(_.copy(evidenceClass = Real))
    def sourceNormalize(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
      P.sourceNormalize(fs, dir, id, s).map(_.copy(evidenceClass = Real))
  }

  test("F-17 regression 6: a seam run whose derived class is not SYNTHETIC is refused at step 8a") {
    val c = prepare("f17-6-real")
    val r = synthetic(c, ResolutionSeams(gates = RealClassGates))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(ResolutionPipeline.Refusal.SyntheticRealInput))(r.refusalCode)
    assertResult(Vector.empty)(r.policyRefusals)
    assertResult(Some("REAL_SAMPLE_DERIVED"))(r.evidenceClass)
    noRunDirectory(c)
    // The same input under the production set is refused by the rules (X-9), never at 8a.
    val p = ResolutionPipeline.runWith(
      c.params,
      ResolutionAcceptance.Production,
      ResolutionSeams(gates = RealClassGates)
    )
    assertResult(Vector("X-9"))(p.policyRefusals)
  }

  test(
    "SD-13 control: REAL-derived input under Production and the accepted policy passes step 8a"
  ) {
    // Work order 5A-HE-J10. The run is stopped right after its directory exists (betweenPasses
    // throws), so that no REAL-labelled run is committed from SYNTHETIC bytes; reaching the run
    // directory shows that neither step 8a guard refused it.
    val c = prepare("sd13-real-production", policyFile = LivePolicy)
    val r = ResolutionPipeline.runWith(
      c.params,
      ResolutionAcceptance.Production,
      ResolutionSeams(
        gates = RealClassGates,
        betweenPasses = _ => throw new IllegalStateException("stop after the run directory")
      )
    )
    assertResult(None, r.detail)(r.refusalCode)
    assertResult(Vector.empty)(r.policyRefusals)
    assertResult(Some("REAL_SAMPLE_DERIVED"))(r.evidenceClass)
    assert(r.runDir.exists(d => Files.isDirectory(d)), r.detail)
    assertResult(Some(ResolutionCompletionState.NotStaged.wire))(r.resolutionRunCompletion)
    assert(!r.resolutionPublished)
  }

  // ---- D1: the slot runDir form, with the gate-pass seam ----------------------------------------

  /** Records every gate call with its arguments, then calls `inner`. */
  private final class RecordingGates(inner: ResolutionGateCalls = ResolutionGateCalls.Production)
      extends ResolutionGateCalls {
    val calls: ArrayBuffer[(String, String, String, String)] = ArrayBuffer.empty
    def decision(runDir: Path, bound: Long, enc: String): DecisionRunRead = {
      calls += (("DECISION", runDir.toString, "", ""))
      inner.decision(runDir, bound, enc)
    }
    // `Path.toUri` of an existing directory ends with `/`; the recorded form drops it.
    private def note(gate: String, dir: HadoopPath, id: RunId, s: String): Unit =
      calls += ((gate, dir.toUri.getPath.stripSuffix("/"), id.value, s))
    def candidate(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) = {
      note("CANDIDATE", dir, id, s); inner.candidate(fs, dir, id, s)
    }
    def identifier(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) = {
      note("IDENTIFIER", dir, id, s); inner.identifier(fs, dir, id, s)
    }
    def dblpExtract(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) = {
      note("DBLP_EXTRACT", dir, id, s); inner.dblpExtract(fs, dir, id, s)
    }
    def sourceNormalize(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) = {
      note("SOURCE_NORMALIZE", dir, id, s); inner.sourceNormalize(fs, dir, id, s)
    }
    def gates: Vector[String] = calls.map(_._1).toVector
  }

  private lazy val d1Case: Case = prepare("d1")

  private def d1Run(slots: Slots, name: String): (ResolutionRunResult, RecordingGates) = {
    val config = slots.write(d1Case.dir.resolve("config-" + name + ".json"))
    val gates = new RecordingGates
    val r = ResolutionPipeline.runWith(
      d1Case.params.copy(config = config),
      ResolutionAcceptance.Production,
      ResolutionSeams(gates = gates)
    )
    (r, gates)
  }

  private def unsafe(r: ResolutionRunResult, gates: RecordingGates, clue: String): Unit =
    withClue(clue + ": " + r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Refused)(r.outcome)
      assertResult(Some(ResolutionPipeline.Refusal.UnsafeRunPath))(r.refusalCode)
      assertResult(None)(r.bindingState)
      assert(r.policyRefusals.isEmpty && r.refusalCounts.isEmpty)
      assertResult(None)(r.preRunCounts)
      assertResult(Vector.empty)(gates.gates)
      noRunDirectory(d1Case)
    }

  test(
    "D1: a relative, '.', '..' or NUL slot runDir in any slot is UNSAFE_RUN_PATH; no gate is called"
  ) {
    val base = Slots(Vector(decisionEntry(d1Case.decision)))
    def withSlot(slot: String, e: RunConfigEntry => RunConfigEntry): Slots =
      slot match {
        case "decision"        => base.copy(decision = base.decision.map(e))
        case "candidate"       => base.copy(candidate = base.candidate.map(e))
        case "identifier"      => base.copy(identifier = base.identifier.map(e))
        case "dblpExtract"     => base.copy(dblpExtract = base.dblpExtract.map(e))
        case "sourceNormalize" => base.copy(sourceNormalize = base.sourceNormalize.map(e))
      }
    val forms: Vector[(String, String => String)] = Vector(
      "relative" -> (d => d.stripPrefix("/")),
      "dot" -> (d => Paths.get(d).getParent.toString + "/./" + Paths.get(d).getFileName),
      "dotdot" -> (d => Paths.get(d).getParent.toString + "/x/../" + Paths.get(d).getFileName),
      "nul" -> (d => d + "\u0000")
    )
    for {
      slot <- ResolutionRunConfigSlots
      (form, change) <- forms
    } {
      val (r, gates) =
        d1Run(withSlot(slot, e => e.copy(runDir = change(e.runDir))), slot + "-" + form)
      unsafe(r, gates, slot + " " + form)
    }
  }

  private val ResolutionRunConfigSlots =
    Vector("decision", "candidate", "identifier", "dblpExtract", "sourceNormalize")

  test("D1: two decision entries, one relative, give UNSAFE_RUN_PATH, never [X-1, X-9]") {
    val d = decisionEntry(d1Case.decision)
    val (r, gates) = d1Run(Slots(Vector(d, d.copy(runDir = d.runDir.stripPrefix("/")))), "two")
    unsafe(r, gates, "two entries")
  }

  test(
    "D1: a relative runDir naming an existing decision run from the working directory is UNSAFE"
  ) {
    val cwd = Paths.get("").toAbsolutePath
    val relative = cwd.relativize(d1Case.decision.runDir.toAbsolutePath).toString
    assert(Files.isDirectory(Paths.get(relative)), "the relative path resolves to the decision run")
    val d = decisionEntry(d1Case.decision).copy(runDir = relative)
    val (r, gates) = d1Run(Slots(Vector(d)), "cwd-relative")
    unsafe(r, gates, "cwd relative")
  }

  test(
    "D1 control and obligation (a): an absolute runDir reaches step 7; every gate gets its entry"
  ) {
    val base = Slots(Vector(decisionEntry(d1Case.decision)))
    val (r, gates) = d1Run(base, "control")
    assertResult(Vector("X-9"), r.detail)(r.policyRefusals)
    assertResult(
      Vector("DECISION", "CANDIDATE", "IDENTIFIER", "DBLP_EXTRACT", "SOURCE_NORMALIZE")
    )(gates.gates)
    val byGate = gates.calls.map(c => c._1 -> c).toMap
    assertResult(base.decision.head.runDir)(byGate("DECISION")._2)
    Vector(
      "CANDIDATE" -> base.candidate.head,
      "IDENTIFIER" -> base.identifier.head,
      "DBLP_EXTRACT" -> base.dblpExtract.head,
      "SOURCE_NORMALIZE" -> base.sourceNormalize.head
    ).foreach { case (g, e) =>
      assertResult((g, e.runDir, e.runId, e.snapshot), g)(byGate(g))
    }
  }

  test("obligation (a): no gate is called after an unbound run") {
    val d = decisionEntry(d1Case.decision)
    // The decision entry names another RunId: the decision run is unbound, so no other gate runs.
    val other = DecisionRunFixture.runId(0x77L).value
    val (r1, g1) = d1Run(Slots(Vector(d.copy(runId = other))), "decision-unbound")
    assertResult(Vector("DECISION"))(g1.gates)
    assertResult(Some("S2"))(r1.bindingState)
    // The candidate entry names another snapshot: its gate refuses, so no upstream gate runs.
    val base = Slots(Vector(d))
    val (r2, g2) = d1Run(
      base.copy(candidate = base.candidate.map(_.copy(snapshot = "another-snapshot"))),
      "candidate-unbound"
    )
    assertResult(Vector("DECISION", "CANDIDATE"))(g2.gates)
    assertResult(Some("S2"))(r2.bindingState)
    // A candidate result that names another run than the entry's is not used for the entry.
    val misnamed = new RecordingGates(new ResolutionGateCalls {
      private val P = ResolutionGateCalls.Production
      def decision(p: Path, b: Long, e: String) = P.decision(p, b, e)
      def candidate(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
        P.candidate(fs, dir, id, s).map { r =>
          val cc = r.published.completion
          r.copy(published =
            new CandidatePublished(
              r.published.jobs,
              cc.copy(runId = other),
              r.published.completionSha256
            )
          )
        }
      def identifier(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
        P.identifier(fs, dir, id, s)
      def dblpExtract(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
        P.dblpExtract(fs, dir, id, s)
      def sourceNormalize(fs: FileSystem, dir: HadoopPath, id: RunId, s: String) =
        P.sourceNormalize(fs, dir, id, s)
    })
    val r3 = ResolutionPipeline.runWith(
      d1Case.params,
      ResolutionAcceptance.Production,
      ResolutionSeams(gates = misnamed)
    )
    assertResult(Vector("DECISION", "CANDIDATE"))(misnamed.gates)
    assertResult(Some("S2"))(r3.bindingState)
  }

  // ---- driver obligations (b) and (c) ------------------------------------------------------------

  test("obligation (b): the computation is never called while a rule before computation holds") {
    var computed = 0
    val counting = ResolutionSeams(computation = (runs, ctx) => {
      computed += 1
      scholarchain.domain.ResolutionModel.compute(runs, ctx)
    })
    // X-4: one published candidate cited by no record (its line removed from the decision run).
    val c = prepare("obligation-b", lines = id => decisionLines(id).drop(1))
    val r = synthetic(c, counting)
    assertResult(Vector("X-4"), r.detail)(r.policyRefusals)
    assertResult(0)(computed)
    noRunDirectory(c)
    // Under the production set (X-9) on the control's input: not called either.
    val p = ResolutionPipeline.runWith(
      control._1.params.copy(runRoot = c.dir.resolve("x9")),
      ResolutionAcceptance.Production,
      counting
    )
    assertResult(Vector("X-9"))(p.policyRefusals)
    assertResult(0)(computed)
  }

  test("obligation (c): the S4 throw is an operational stop before the run directory") {
    val c = prepare("obligation-c-s4")
    val r = synthetic(
      c,
      ResolutionSeams(rules =
        _ => throw new IllegalStateException("binding state S4 without bound runs")
      )
    )
    assertResult(Some(ResolutionPipeline.Refusal.PreconditionFailed), r.detail)(r.refusalCode)
    assert(r.detail.contains("IllegalStateException"), r.detail)
    assert(r.policyRefusals.isEmpty)
    noRunDirectory(c)
  }

  test(
    "obligation (c): a computation throw is FAILED RUN_PROTOCOL_FAILED, operational, NOT_STAGED"
  ) {
    val c = prepare("obligation-c-compute")
    val r = synthetic(
      c,
      ResolutionSeams(computation =
        (_, _) =>
          throw new IllegalStateException("computation precondition violated: repeat a mentionId")
      )
    )
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.RunProtocolFailed,
      ResolutionCompletionState.NotStaged
    )
    assert(o.policyRefusals.isEmpty && !o.resolutionPublished)
    assert(!Files.exists(c.runDir.resolve(ResolutionRunCompletion.FileName)))
  }

  // Record 409 finding 5. A run cannot bring a repeated mentionId to the computation without
  // bypassing X-7: a repeated mentionId is a shared (workId, position), which X-7 lists before
  // computation. So the production `computation` value is called directly, on this chain's own
  // bound runs (captured from a committed run through delegating seams) with one DBLP mention line
  // repeated; the test above shows how the driver maps the throw.
  test(
    "obligation (c): the production computation seam throws on bound runs repeating a mentionId"
  ) {
    val c = prepare("obligation-c-repeat")
    var pass: Option[scholarchain.domain.ResolutionGatePass] = None
    var context: Option[scholarchain.domain.ResolutionRunContext] = None
    succeeded(
      synthetic(
        c,
        ResolutionSeams(
          rules = p => {
            pass = Some(p)
            scholarchain.domain.ResolutionRules.evaluate(p)
          },
          computation = (runs, ctx) => {
            context = Some(ctx)
            scholarchain.domain.ResolutionModel.compute(runs, ctx)
          }
        )
      )
    )
    val p = pass.get
    val dblp = p.dblpExtract.get
    assert(dblp.mentions.decoded.nonEmpty)
    val repeated = p.copy(dblpExtract =
      Some(
        dblp.copy(mentions =
          scholarchain.domain.DecodedLines(dblp.mentions.decoded :+ dblp.mentions.decoded.head, 0L)
        )
      )
    )
    // The run itself would stop at X-7 before computation (not bypassed here).
    val rules = scholarchain.domain.ResolutionRules.evaluate(repeated)
    assertResult(Vector("X-7"))(rules.listing)
    val runs = scholarchain.domain.ResolutionRules.boundRuns(repeated).get
    val e = intercept[IllegalStateException](
      ResolutionSeams.Production.computation(runs, context.get)
    )
    assert(e.getMessage.contains("repeat a mentionId"), e.getMessage)
    // Without the repeat, the same production value computes.
    val again = ResolutionSeams.Production.computation(
      scholarchain.domain.ResolutionRules.boundRuns(p).get,
      context.get
    )
    assertResult(dblp.mentions.decoded.size + p.sourceNormalize.get.mentions.decoded.size)(
      again.mentions.size
    )
  }

  test("obligation (c): a completion-encoder refusal with every invariant holding is operational") {
    val c = prepare("obligation-c-encoder")
    val r = synthetic(
      c,
      ResolutionSeams(encodeCompletion = _ => throw new IllegalArgumentException("refused"))
    )
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.CompletionEncodeRefused,
      ResolutionCompletionState.NotStaged
    )
    assert(o.policyRefusals.isEmpty && o.failedInvariants.isEmpty && !o.resolutionPublished)
    assertResult(None)(o.resolutionRunCompletionSha256)
  }

  // ---- the copy pass (in process) ---------------------------------------------------------------

  private def copyFails(name: String, token: String, parts: Int = 2)(change: Case => Unit): Case = {
    val c = prepare("copy-" + name, parts = parts)
    val r = synthetic(c, ResolutionSeams(betweenPasses = _ => change(c)))
    val o = failedWith(r, token, ResolutionCompletionState.NotStaged)
    assertResult(RunOutcome.Failed)(r.outcome)
    assertResult(3)(r.exitCode)
    assert(
      o.policyRefusals.isEmpty && !o.resolutionPublished && o.resolutionRunCompletionSha256.isEmpty
    )
    assert(!Files.exists(c.runDir.resolve(ResolutionPipeline.ResolutionInputDir)), "no job input")
    c
  }

  private def partOf(c: Case, k: Int): Path = c.decision.runDir.resolve(c.decision.paths(k))

  test("copy pass: changed completion bytes give COPY_PASS_COMPLETION_CHANGED") {
    copyFails("completion-changed", ResolutionPipeline.Failure.CopyPassCompletionChanged) { c =>
      val dc = c.decision.completion
      DecisionRunFixture.rewriteCompletion(
        c.decision,
        ok(
          scholarchain.domain.DecisionRunCompletion.create(
            dc.runId,
            dc.snapshot,
            dc.decisionPolicyVersion,
            dc.evidenceClass,
            dc.files.reverse,
            dc.candidate,
            dc.upstreams,
            dc.records,
            dc.producer,
            dc.jobs :+ DcJob("AnotherJob", "sha256:" + "0" * 64)
          )
        )
      )
    }
  }

  test("copy pass: a changed listed file gives COPY_SHA_MISMATCH") {
    copyFails("file-changed", ResolutionPipeline.Failure.CopyShaMismatch) { c =>
      Files.write(partOf(c, 0), "changed\n".getBytes(StandardCharsets.UTF_8))
    }
  }

  test("copy pass: an unwritable copy gives COPY_NOT_WRITTEN (a regular file at decision-input)") {
    copyFails("not-written", ResolutionPipeline.Failure.CopyNotWritten) { c =>
      Files.write(c.runDir.resolve(ResolutionPipeline.DecisionInputDir), Array[Byte](1))
    }
  }

  test("copy pass: a decision run directory moved away gives COPY_PASS_RUN_DIRECTORY") {
    copyFails("moved", ResolutionPipeline.Failure.CopyPassRunDirectory) { c =>
      Files.move(c.decision.runDir, c.decision.runDir.resolveSibling("moved-away"))
    }
  }

  test(
    "copy pass order: A changed and B removed give COPY_SHA_MISMATCH; A removed, B changed give FILE_NOT_PRESENT"
  ) {
    copyFails("order-a-changed", ResolutionPipeline.Failure.CopyShaMismatch) { c =>
      val a = partOf(c, 0)
      val bytes = Files.readAllBytes(a)
      bytes(0) = (bytes(0) ^ 0x01).toByte
      Files.write(a, bytes)
      Files.delete(partOf(c, 1))
    }
    copyFails("order-a-removed", ResolutionPipeline.Failure.CopyPassFileNotPresent) { c =>
      Files.delete(partOf(c, 0))
      Files.write(partOf(c, 1), "changed\n".getBytes(StandardCharsets.UTF_8))
    }
  }

  // ---- Q-3 (human order 453 section 1; RR section 7.6, (am)): a decision outcome with a repeated
  // job name cannot be read, so (o) sorts it "the bytes fail the outcome rule" ------------------

  test("Q-3 gate pass: Dc is not strict, so the decision run is unbound: S2, [X-2] or [X-2, X-9]") {
    val c = prepare("q3-gate-pass")
    DecisionRunFixture.rewriteOutcomeJobs(c.decision, DecisionRunFixture.repeatedJobs)
    // Under the test-only acceptance: exactly [X-2], state S2, no run directory.
    val accepted = synthetic(c)
    assertResult(RunOutcome.Refused, accepted.resultLine)(accepted.outcome)
    assertResult(Some(ResolutionPipeline.Refusal.PolicyRefused))(accepted.refusalCode)
    assertResult(Some("S2"))(accepted.bindingState)
    assertResult(Vector("X-2"))(accepted.policyRefusals)
    noRunDirectory(c)
    // The public run with the DRAFT policy: exactly [X-2, X-9].
    val draft = ResolutionPipeline.run(c.params.copy(policyFile = Draft))
    assertResult(Some("S2"))(draft.bindingState)
    assertResult(Vector("X-2", "X-9"))(draft.policyRefusals)
    noRunDirectory(c)
    // The control: distinct job names bind as before (S4 under the test-only acceptance).
    DecisionRunFixture.rewriteOutcomeJobs(
      c.decision,
      Vector(
        DecisionRunFixture.jobReport("MatchDecisionJob", "job_local_0001"),
        DecisionRunFixture.jobReport("AnotherJob", "job_local_0002")
      )
    )
    assertResult(Some("S4"))(succeeded(synthetic(c)).bindingState)
  }

  test("Q-3 copy pass: the same outcome is COPY_PASS_OUTCOME_NOT_ACCEPTED, operational") {
    val c = copyFails("q3-outcome", ResolutionPipeline.Failure.CopyPassOutcomeNotAccepted) { c =>
      DecisionRunFixture.rewriteOutcomeJobs(c.decision, DecisionRunFixture.repeatedJobs)
    }
    val o = outcomeOf(c.runDir)
    assert(o.detail.contains("OUTCOME_RULE"), o.detail)
  }

  test("Q-3 at U3: the same outcome is UPSTREAM_CHANGED with DECISION_RUN_CHANGED, operational") {
    val c = prepare("q3-u3")
    // After the copy pass and before U3 (U2 does not read the decision run).
    val r = synthetic(
      c,
      ResolutionSeams(customize =
        _ => DecisionRunFixture.rewriteOutcomeJobs(c.decision, DecisionRunFixture.repeatedJobs)
      )
    )
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.UpstreamChanged,
      ResolutionCompletionState.NotStaged,
      Some(ResolutionPipeline.Failure.DecisionRunChanged)
    )
    assertResult(3)(r.exitCode)
    assert(o.policyRefusals.isEmpty && !o.resolutionPublished, o.detail)
    assert(o.detail.contains("no longer reads strictly"), o.detail)
  }

  test("Q-3 gate pass with a second decision entry: X-1 holds, so S1, [X-1] or [X-1, X-9]") {
    // RR section 7.6 Q-3, "or S1 when X-1 holds on the other decision-slot entries" (record 473):
    // the repeated-name entry is not strict, and the second entry, a bound decision run, reads
    // strictly; two decision-slot entries make X-1 hold, so S1 is decided before X-2.
    val c = prepare("q3-s1")
    DecisionRunFixture.rewriteOutcomeJobs(c.decision, DecisionRunFixture.repeatedJobs)
    val other = writeDecision(c.dir.resolve("decision-other").resolve("run"))
    Slots(Vector(decisionEntry(c.decision), decisionEntry(other))).write(c.config)
    def s1(r: ResolutionRunResult, listing: Vector[String], outcomes: Vector[String]): Unit =
      withClue(r.resultLine + " " + r.detail) {
        assertResult(RunOutcome.Refused)(r.outcome)
        assertResult(Some(ResolutionPipeline.Refusal.PolicyRefused))(r.refusalCode)
        assertResult(Some("S1"))(r.bindingState)
        assertResult(listing)(r.policyRefusals)
        assertResult(Some(2L))(r.refusalCounts.collectFirst { case ("X-1", n) => n })
        val pre = r.preRunCounts.get
        assertResult(2L)(pre.decisionEntries)
        assertResult(outcomes.map("PRESENT" -> _))(pre.entryClassifications)
        noRunDirectory(c)
      }
    val repeated = Vector("NOT_STRICT:OUTCOME_RULE", "ACCEPTED")
    // Under the test-only acceptance: exactly [X-1], state S1, no run directory.
    s1(synthetic(c), Vector("X-1"), repeated)
    // The public run with the DRAFT policy: exactly [X-1, X-9].
    s1(ResolutionPipeline.run(c.params.copy(policyFile = Draft)), Vector("X-1", "X-9"), repeated)
    // The control: with distinct job names both entries read strictly, and the listing is the same.
    DecisionRunFixture.rewriteOutcomeJobs(
      c.decision,
      Vector(
        DecisionRunFixture.jobReport("MatchDecisionJob", "job_local_0001"),
        DecisionRunFixture.jobReport("AnotherJob", "job_local_0002")
      )
    )
    s1(synthetic(c), Vector("X-1"), Vector("ACCEPTED", "ACCEPTED"))
  }

  // ---- F7 ------------------------------------------------------------------------------------------

  /** A strict RRC of this run's RunId and snapshot, written with the core codec at the final name.
    */
  private def writeForeignCompletion(c: Case): Array[Byte] = {
    val rrc = ok(
      ResolutionRunCompletion.create(
        c.params.runId,
        Snapshot,
        ResolutionOutputs.PolicyLabel,
        SyntheticPolicyAcceptance.StandInSha256,
        "SYNTHETIC",
        ResolutionOutputs.Producer,
        Some(DecisionRunGate.ByteBound),
        Vector(DcJob(ResolutionPipeline.Job, "sha256:" + "1" * 64)),
        ResolutionRunFixture.fakeUpstreams,
        ResolutionRunFixture.artifactsOf(Vector.empty)
      )
    )
    val bytes = ResolutionRunCompletion.write(rrc).getBytes(StandardCharsets.UTF_8)
    Files.write(c.runDir.resolve(ResolutionRunCompletion.FileName), bytes)
    bytes
  }

  test("F7: a run stopped before staging reports a foreign completion as present and refused") {
    val c = copyFails("f7", ResolutionPipeline.Failure.CopyShaMismatch) { c =>
      Files.write(partOf(c, 0), "changed\n".getBytes(StandardCharsets.UTF_8))
      writeForeignCompletion(c)
      ()
    }
    val o = outcomeOf(c.runDir)
    assert(o.detail.contains("is present, and the in-run check refuses it"), o.detail)
    assert(!o.resolutionPublished && o.resolutionRunCompletionSha256.isEmpty)
    val read = gateSynthetic(c.runDir)
    assertResult(Some(ResolutionRefusal.OutcomeNotSucceeded))(read.left.toOption.map(_.code))
  }

  /** STAGED_NOT_COMMITTED (record 409 finding 1, record 407 N-1, BC-I3-8): `betweenPasses` places a
    * foreign RRC at the final name, so the run stages and its commit refuses to replace that file
    * (RUN_PROTOCOL_FAILED); F7 then runs the in-run check with the staged SHA-256. With `throwing`,
    * the file-name-encoding seam throws once the staged file exists. After staging, F7's in-run
    * check is its only caller (the commit throws before the committed run's check), so exactly that
    * check throws.
    */
  private def stagedNotCommitted(
      name: String,
      throwing: Boolean
  ): (Case, ResolutionRunResult, ResolutionRunOutcome, Array[Byte]) = {
    val c = prepare("f7-staged-" + name)
    val staged = c.runDir.resolve(ResolutionPipeline.StagedName)
    val encoding: () => String = () =>
      if (throwing && Files.exists(staged, LinkOption.NOFOLLOW_LINKS))
        throw new IllegalStateException("simulated: the in-run check gave no answer")
      else System.getProperty("sun.jnu.encoding")
    var foreign = Array.emptyByteArray
    val r = synthetic(
      c,
      ResolutionSeams(
        betweenPasses = _ => foreign = writeForeignCompletion(c),
        fileNameEncoding = encoding
      )
    )
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.RunProtocolFailed,
      ResolutionCompletionState.StagedNotCommitted
    )
    assertResult(3)(r.exitCode)
    assert(o.detail.contains("refusing to replace"), o.detail)
    assert(o.policyRefusals.isEmpty)
    // The staged bytes stay staged; the foreign file is untouched.
    val stagedBytes = Files.readAllBytes(staged)
    assertResult(Some(DecisionRunFixture.sha256(stagedBytes)))(o.resolutionRunCompletionSha256)
    assert(foreign.nonEmpty && java.util.Arrays.equals(foreign, completionBytes(c.runDir)))
    // Once settled, no reader accepts the run: the outcome is not SUCCEEDED (g).
    assertResult(Some(ResolutionRefusal.OutcomeNotSucceeded))(
      gateSynthetic(c.runDir).left.toOption.map(_.code)
    )
    (c, r, o, foreign)
  }

  test("F7 STAGED_NOT_COMMITTED: the check refuses a foreign completion, published false") {
    val (_, _, o, _) = stagedNotCommitted("refused", throwing = false)
    assert(
      o.detail.endsWith("is present, and the in-run check with the staged SHA-256 refuses it"),
      o.detail
    )
    assert(!o.resolutionPublished)
  }

  test(
    "F7 STAGED_NOT_COMMITTED: a throwing check is said to have thrown, recorded published true"
  ) {
    val (_, r, o, _) = stagedNotCommitted("threw", throwing = true)
    assert(
      o.detail.contains(
        "is present, and the in-run check with the staged SHA-256 threw " +
          "java.lang.IllegalStateException and gave no answer"
      ),
      o.detail
    )
    assert(!o.detail.contains("accepts"), o.detail)
    assert(o.detail.contains("so it validated nothing"), o.detail)
    // W-6 (RR section 7.6, "An in-run check that throws"): publication is not excluded, so
    // recorded true; that is no validation, and the outcome stays unsuccessful (refused at (g)).
    assert(o.resolutionPublished && r.resolutionPublished)
  }

  /** STAGED_NOT_COMMITTED with the staged bytes themselves at the final name. A run of this chain
    * committed under another run root with the same RunId has byte-identical completion bytes (C1),
    * and `betweenPasses` copies them to this run's final name, so this run stages the same bytes,
    * its commit refuses to replace the file, and F7's in-run check with the staged SHA-256 passes
    * (a) and goes on into the gate's later steps.
    */
  private def stagedIdentical(
      name: String,
      acceptance: Case => PolicyAcceptance
  ): (Case, ResolutionRunResult, ResolutionRunOutcome) = {
    val c = prepare("f7-identical-" + name)
    val first = succeeded(
      ResolutionPipeline.runWith(
        c.params.copy(runRoot = c.dir.resolve("runs-first")),
        SyntheticPolicyAcceptance
      )
    )
    val bytes = completionBytes(first.runDir.get)
    val r = ResolutionPipeline.runWith(
      c.params,
      acceptance(c),
      ResolutionSeams(betweenPasses =
        d => Files.write(d.resolve(ResolutionRunCompletion.FileName), bytes)
      )
    )
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.RunProtocolFailed,
      ResolutionCompletionState.StagedNotCommitted
    )
    assert(o.detail.contains("refusing to replace"), o.detail)
    // The premise: the staged bytes are the bytes at the final name.
    val staged = Files.readAllBytes(c.runDir.resolve(ResolutionPipeline.StagedName))
    assert(java.util.Arrays.equals(staged, bytes), "the staged bytes equal the final file's")
    assertResult(Some(DecisionRunFixture.sha256(bytes)))(o.resolutionRunCompletionSha256)
    // Once settled, no reader accepts the run: the outcome is not SUCCEEDED (g).
    assertResult(Some(ResolutionRefusal.OutcomeNotSucceeded))(
      gateSynthetic(c.runDir).left.toOption.map(_.code)
    )
    (c, r, o)
  }

  test("F7 STAGED_NOT_COMMITTED: the staged bytes at the final name are accepted, published true") {
    val (_, r, o) = stagedIdentical("accepted", _ => SyntheticPolicyAcceptance)
    assert(
      o.detail.endsWith("is present, and the in-run check with the staged SHA-256 accepts it"),
      o.detail
    )
    assert(o.resolutionPublished && r.resolutionPublished)
  }

  test(
    "F7 STAGED_NOT_COMMITTED (W-6): a throw inside the in-run check, after its (a) reads, is recorded true"
  ) {
    // The acceptance the run was started under throws once the staged file exists. After staging,
    // its only caller is the in-run check's step (b), which F7's check reaches only after (a) has
    // read the final name and found the staged SHA-256: the throw is inside the gate, not before it.
    val (_, r, o) = stagedIdentical(
      "threw-inside",
      c =>
        new PolicyAcceptance {
          private val staged = c.runDir.resolve(ResolutionPipeline.StagedName)
          def acceptedSha256s: Set[String] =
            if (Files.exists(staged, LinkOption.NOFOLLOW_LINKS))
              throw new UnsupportedOperationException("simulated: a throw inside the in-run check")
            else SyntheticPolicyAcceptance.acceptedSha256s
        }
    )
    assert(
      o.detail.contains(
        "is present, and the in-run check with the staged SHA-256 threw " +
          "java.lang.UnsupportedOperationException and gave no answer, so it validated nothing; " +
          "resolutionPublished is recorded true only because publication is not excluded"
      ),
      o.detail
    )
    assert(!o.detail.contains("accepts"), o.detail)
    assert(o.resolutionPublished && r.resolutionPublished)
    assertResult(RunOutcome.Failed)(r.outcome)
  }

  // ---- the pre-staging bounds (with the test-only reader-bound override) -----------------------

  test("pre-staging bounds: listed bytes, job completion and completion, exact and one byte over") {
    val c = prepare("bounds")
    val base = succeeded(synthetic(c))
    val runDir = base.runDir.get
    val rrc = completionOf(runDir)
    val listed = rrc.artifacts.flatMap(_.files).map(_.bytes).sum
    val job =
      Files.size(runDir.resolve(ResolutionPipeline.Job).resolve("output/job-completion.json"))
    val completion = completionBytes(runDir).length.toLong
    val exact = ResolutionBounds.Production.copy(
      listedBytes = listed,
      jobCompletion = job,
      completion = completion
    )
    def run(name: String, b: ResolutionBounds) =
      ResolutionPipeline.runWith(
        c.params.copy(runRoot = c.dir.resolve("runs-" + name)),
        SyntheticPolicyAcceptance,
        ResolutionSeams(readerBounds = b)
      )
    val ok0 = succeeded(run("exact", exact))
    assert(
      ResolutionGate
        .openResolutionWith(
          fs,
          ok0.runDir.get,
          ResolutionRunFixture.Rid,
          Snapshot,
          SyntheticPolicyAcceptance,
          exact
        )
        .isRight
    )
    Vector(
      ("listed", exact.copy(listedBytes = listed - 1), ResolutionPipeline.Bound.ListedArtifacts),
      ("job", exact.copy(jobCompletion = job - 1), ResolutionPipeline.Bound.JobCompletion),
      ("completion", exact.copy(completion = completion - 1), ResolutionPipeline.Bound.Completion)
    ).foreach { case (name, b, kind) =>
      val r = run(name, b)
      assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
      assertResult(Some(kind))(r.boundKind)
      val o =
        failedWith(r, ResolutionPipeline.Failure.RunBound, ResolutionCompletionState.NotStaged)
      assertResult(Some(kind))(o.boundKind)
      assert(o.policyRefusals.isEmpty && !o.resolutionPublished)
      assert(!Files.exists(r.runDir.get.resolve(ResolutionPipeline.StagedName)), "nothing staged")
    }
  }

  // ---- the in-run check through ResolutionSeams.afterCommit ----------------------------------------

  private def afterCommitRefused(name: String, inner: ResolutionRefusal)(
      change: Path => Unit
  ): Unit = {
    val c = prepare("after-commit-" + name)
    val r = synthetic(c, ResolutionSeams(afterCommit = change))
    val o = failedWith(
      r,
      ResolutionPipeline.Failure.ResolutionCheckRefused,
      ResolutionCompletionState.Revoked,
      Some(inner.wire)
    )
    assertResult(Some(inner.wire))(o.innerReason)
    assert(!o.resolutionPublished)
    assert(
      !Files.exists(c.runDir.resolve(ResolutionRunCompletion.FileName), LinkOption.NOFOLLOW_LINKS)
    )
    assert(Files.exists(c.runDir.resolve(ResolutionPipeline.RevokedName)))
    assertResult(Some(ResolutionRefusal.NotPublished))(
      gateSynthetic(c.runDir).left.toOption.map(_.code)
    )
  }

  private def output(runDir: Path): Path = runDir.resolve(ResolutionPipeline.Job).resolve("output")

  test(
    "afterCommit: another strict completion with one listed SHA-256 changed is STAGED_COMPLETION_MISMATCH"
  ) {
    afterCommitRefused("staged-sha", ResolutionRefusal.StagedCompletionMismatch) { runDir =>
      val rrc = completionOf(runDir)
      val changed = rrc.artifacts.map(a =>
        if (a.files.isEmpty || a.artifact != ResolutionArtifact.Authorships) a
        else a.copy(files = a.files.updated(0, a.files(0).copy(sha256 = "sha256:" + "0" * 64)))
      )
      val other = ok(
        ResolutionRunCompletion.create(
          rrc.runId,
          rrc.snapshot,
          rrc.policyVersion,
          rrc.policySha256,
          rrc.evidenceClass,
          rrc.producer,
          rrc.decisionGateByteBound,
          rrc.jobs,
          rrc.upstreams,
          changed
        )
      )
      Files.write(
        runDir.resolve(ResolutionRunCompletion.FileName),
        ResolutionRunCompletion.write(other).getBytes(StandardCharsets.UTF_8)
      )
    }
  }

  test("afterCommit: a changed job completion is COMPLETION_MISMATCH") {
    afterCommitRefused("job-completion", ResolutionRefusal.CompletionMismatch) { runDir =>
      val p = output(runDir).resolve("job-completion.json")
      Files.write(p, (new String(Files.readAllBytes(p), StandardCharsets.UTF_8) + " ").getBytes)
    }
  }

  test("afterCommit: a removed artifact file is MISSING_FILE") {
    afterCommitRefused("missing", ResolutionRefusal.MissingFile) { runDir =>
      Files.delete(output(runDir).resolve("membership/part-r-00000"))
    }
  }

  test("afterCommit: a link to the real directory at output is JOB_COMPLETION_NOT_REGULAR") {
    afterCommitRefused("output-link", ResolutionRefusal.JobCompletionNotRegular) { runDir =>
      val real = output(runDir).resolveSibling("output-real")
      Files.move(output(runDir), real)
      Files.createSymbolicLink(output(runDir), real)
    }
  }

  test(
    "afterCommit (p): _SUCCESS deleted is SUCCESS_MARKER_MISSING; an added rejects file UNLISTED_FILE"
  ) {
    afterCommitRefused("success", ResolutionRefusal.SuccessMarkerMissing) { runDir =>
      Files.delete(output(runDir).resolve("_SUCCESS"))
    }
    afterCommitRefused("rejects", ResolutionRefusal.UnlistedFile) { runDir =>
      Files.createDirectories(output(runDir).resolve("rejects"))
      Files.write(output(runDir).resolve("rejects/part-r-00000"), Array[Byte](0x7b, 0x7d, 0x0a))
    }
  }

  // ---- step (p)(2): an earlier internal job, at gate level -----------------------------------------

  /** A copy of the control run with an earlier internal job `EarlierInternalJob` whose job
    * completion lists one file, `x/part-r-00000`; the completion lists both jobs. Returns the run
    * directory and the staged SHA-256 of its completion.
    */
  private def withEarlierJob(name: String): (Path, String) = {
    val dir = caseDir("p2-" + name).resolve("run")
    PipelineTestSupport.copyTree(control._2.runDir.get, dir)
    val earlier = "EarlierInternalJob"
    val out = dir.resolve(earlier).resolve("output")
    Files.createDirectories(out.resolve("x"))
    val bytes = "{\"synthetic\":1}\n".getBytes(StandardCharsets.UTF_8)
    Files.write(out.resolve("x/part-r-00000"), bytes)
    Files.write(out.resolve("_SUCCESS"), Array.emptyByteArray)
    val jc = JobCompletionCodec
      .render(
        JobCompletion(
          earlier,
          ResolutionRunFixture.Rid.value,
          Snapshot,
          Vector.empty,
          Vector(
            PublishedFile("x/part-r-00000", bytes.length.toLong, DecisionRunFixture.sha256(bytes))
          )
        )
      )
      .getBytes(StandardCharsets.UTF_8)
    Files.write(out.resolve("job-completion.json"), jc)
    val rrc = completionOf(dir)
    val two = ok(
      ResolutionRunCompletion.create(
        rrc.runId,
        rrc.snapshot,
        rrc.policyVersion,
        rrc.policySha256,
        rrc.evidenceClass,
        rrc.producer,
        rrc.decisionGateByteBound,
        DcJob(earlier, DecisionRunFixture.sha256(jc)) +: rrc.jobs,
        rrc.upstreams,
        rrc.artifacts
      )
    )
    val rrcBytes = ResolutionRunCompletion.write(two).getBytes(StandardCharsets.UTF_8)
    Files.write(dir.resolve(ResolutionRunCompletion.FileName), rrcBytes)
    (dir, DecisionRunFixture.sha256(rrcBytes))
  }

  private val twoJobs = Vector("EarlierInternalJob", ResolutionPipeline.Job)

  private def inRunTwoJobs(dir: Path, staged: String) =
    ResolutionGate.openResolutionInRun(
      fs,
      dir,
      ResolutionRunFixture.Rid,
      Snapshot,
      staged,
      SyntheticPolicyAcceptance,
      jobNames = twoJobs
    )

  test("(p)(2): an earlier internal job's listed file is checked by the in-run check only") {
    val (dir, staged) = withEarlierJob("control")
    assert(inRunTwoJobs(dir, staged).isRight, inRunTwoJobs(dir, staged))
    val file = "EarlierInternalJob/output/x/part-r-00000"
    def code(name: String)(change: Path => Unit): Option[ResolutionRefusal] = {
      val (d, s) = withEarlierJob(name)
      change(d.resolve(file))
      inRunTwoJobs(d, s).left.toOption.map(_.code)
    }
    assertResult(Some(ResolutionRefusal.MissingFile))(code("removed")(Files.delete(_)))
    assertResult(Some(ResolutionRefusal.MissingFile))(code("link") { p =>
      val t = p.resolveSibling("target")
      Files.move(p, t)
      Files.createSymbolicLink(p, t)
    })
    assertResult(Some(ResolutionRefusal.FileNotRegular))(code("directory") { p =>
      Files.delete(p)
      Files.createDirectory(p)
    })
    assertResult(Some(ResolutionRefusal.WrongSize))(code("length") { p =>
      Files.write(p, "{\"synthetic\":12}\n".getBytes(StandardCharsets.UTF_8))
    })
    assertResult(Some(ResolutionRefusal.WrongHash))(code("hash") { p =>
      Files.write(p, "{\"synthetic\":2}\n".getBytes(StandardCharsets.UTF_8))
    })
    // The public reader never reads it: with the default job list it refuses the two-job list.
    val (d, _) = withEarlierJob("public")
    assertResult(Some(ResolutionRefusal.CompletionMismatch))(
      gateSynthetic(d).left.toOption.map(_.code)
    )
  }

  // ---- H-1 (human order 453 section 1; RR section 7.6, "A recorded runDir in a reader's re-open";
  // replaces record 396's BC-6 pin): a recorded upstream runDir with a `.` or `..` element is refused
  // UPSTREAM_REFUSED before any open of that upstream, alike for all five roles.

  /** The raw local file system, recording the path of every open, status read, existence check and
    * listing that reaches it (the upstream gates' Hadoop reads).
    */
  private final class RecordingFs
      extends org.apache.hadoop.fs.FilterFileSystem(
        PublicationIo.raw(PipelineTestSupport.localFileSystem)
      ) {
    setConf(new org.apache.hadoop.conf.Configuration())
    val seen: ArrayBuffer[String] = ArrayBuffer.empty
    private def note(f: HadoopPath): Unit = seen += f.toUri.getPath
    override def open(f: HadoopPath, bufferSize: Int): org.apache.hadoop.fs.FSDataInputStream = {
      note(f)
      super.open(f, bufferSize)
    }
    override def getFileStatus(f: HadoopPath): org.apache.hadoop.fs.FileStatus = {
      note(f)
      super.getFileStatus(f)
    }
    override def exists(f: HadoopPath): Boolean = {
      note(f)
      super.exists(f)
    }
    override def listStatus(f: HadoopPath): Array[org.apache.hadoop.fs.FileStatus] = {
      note(f)
      super.listStatus(f)
    }
  }

  /** A copy of the control run whose recorded `role` entry names `runDir`, everything else as J11
    * wrote it, encoded with the core codec (which pins only the leading `/`, so it keeps dots).
    */
  private def withRecordedRunDir(dir: Path, role: ResolutionUpstreamRole, runDir: String): Unit = {
    val rrc = completionOf(dir)
    val ups = rrc.upstreams.map(u => if (u.role == role) u.copy(runDir = runDir) else u)
    val edited = ok(
      ResolutionRunCompletion.create(
        rrc.runId,
        rrc.snapshot,
        rrc.policyVersion,
        rrc.policySha256,
        rrc.evidenceClass,
        rrc.producer,
        rrc.decisionGateByteBound,
        rrc.jobs,
        ups,
        rrc.artifacts
      )
    )
    Files.write(
      dir.resolve(ResolutionRunCompletion.FileName),
      ResolutionRunCompletion.write(edited).getBytes(StandardCharsets.UTF_8)
    )
  }

  test(
    "H-1: a recorded runDir with a . or .. element is UPSTREAM_REFUSED before any open, for every role"
  ) {
    ResolutionUpstreamRole.values.foreach { role =>
      withClue(role.wire) {
        val base = caseDir("h1-" + role.wire.toLowerCase)
        val dir = base.resolve("run")
        PipelineTestSupport.copyTree(control._2.runDir.get, dir)
        // A byte-identical copy of the recorded upstream run, below a parent used by nothing else,
        // and a directory `x` beside it, so that every dotted form below names the copy once
        // resolved or normalized (before H-1, each was opened and accepted for every role).
        val recorded = Paths.get(completionOf(dir).upstreams.find(_.role == role).get.runDir)
        val parent = base.resolve("sentinel-parent")
        PipelineTestSupport.copyTree(recorded, parent.resolve("sentinel"))
        Files.createDirectories(parent.resolve("x"))
        val hadoopGated = role != ResolutionUpstreamRole.Decision
        // The control: the copy, recorded without a dot element, is opened and accepted.
        withRecordedRunDir(dir, role, parent.resolve("sentinel").toString)
        val seenControl = new RecordingFs
        val undotted = ResolutionGate.openResolutionWith(
          seenControl,
          dir,
          ResolutionRunFixture.Rid,
          Snapshot,
          SyntheticPolicyAcceptance
        )
        assert(undotted.isRight, undotted)
        if (hadoopGated)
          assert(
            seenControl.seen.exists(_.startsWith(parent.toString)),
            "the recorder sees the gate"
          )
        Vector(
          parent.toString + "/x/../sentinel",
          parent.toString + "/sentinel/.",
          parent.toString + "/./sentinel",
          parent.toString + "/x/../sentinel/."
        ).foreach { dotted =>
          withClue(dotted) {
            withRecordedRunDir(dir, role, dotted)
            val recording = new RecordingFs
            val read = ResolutionGate.openResolutionWith(
              recording,
              dir,
              ResolutionRunFixture.Rid,
              Snapshot,
              SyntheticPolicyAcceptance
            )
            assertResult(Some(ResolutionRefusal.UpstreamRefused))(read.left.toOption.map(_.code))
            val detail = read.left.toOption.get.detail
            assert(detail.startsWith(role.wire + ": "), detail)
            assert(detail.contains("has a . or .. element, so this upstream is not opened"), detail)
            // No read of the copy: nothing below its parent reached the file system.
            assert(!recording.seen.exists(_.startsWith(parent.toString)), recording.seen)
          }
        }
      }
    }
  }

  test("H-1: the element rule is B-2's: names that only contain dots are not dot elements") {
    val p = Paths.get("/r/..x/x../.../.x/run")
    assert(!ResolutionGate.hasDotElement(p))
    assert(ResolutionPipeline.slotRunDirProblem(p.toString).isEmpty)
    Vector("/r/./run", "/r/../run", "/r/run/.", "/r/run/..").foreach { s =>
      assert(ResolutionGate.hasDotElement(Paths.get(s)), s)
      assertResult(Some("has a . or .. element"), s)(ResolutionPipeline.slotRunDirProblem(s))
    }
  }
}
