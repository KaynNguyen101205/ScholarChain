package scholarchain.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.file.Path

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

// The run-specific candidate maxWorkDirBytes override of human order 543 (work order
// 5A-HE-B2-WORKDIR): the 256 MiB default is unchanged; the flag is validated (1 to 1 GiB, digits
// only, given at most once); it reaches maxWorkDirBytes and no other bound; it combines with
// --max-input-bytes, each validated on its own; the identifier runner does not take it; and on a
// real SYNTHETIC candidate run the driver's unchanged work-directory checks apply exactly the
// effective value, which the manifest and the outcome record. Runs under modules/hadoop/target
// only. The refusal exit code and the absence of any write are proved through the runners' real
// entry points in BoundOverrideEntryPointSpec.
class WorkDirBoundOverrideSpec extends AnyFunSuite {

  private val MiB = 1024L * 1024L
  private val Flag = WorkDirBoundOverride.Flag
  private val InputFlag = InputBoundOverride.Flag

  // ---- validation ---------------------------------------------------------------------------------

  test("the candidate default stays 256 MiB, and the ceiling is 1 GiB (1,073,741,824 bytes)") {
    assertResult(268435456L)(CandidateBounds.design.maxWorkDirBytes)
    assertResult(1073741824L)(WorkDirBoundOverride.CeilingBytes)
  }

  test("accepted values: 1, the default, the b2 measured floor, and the ceiling itself") {
    Vector(1L, 256L * MiB, 277186385L, 1024L * MiB).foreach { v =>
      assertResult(Right(v))(WorkDirBoundOverride.parse(v.toString))
      assertResult(Right(v))(WorkDirBoundOverride.validate(v))
    }
  }

  test("refused values: zero, negative, above the ceiling, and malformed, each with the usage") {
    def refusedWith(text: String, phrase: String): Unit = {
      val r = WorkDirBoundOverride.parse(text)
      assert(r.isLeft, s"'$text' must be refused")
      val message = r.left.toOption.get
      assert(message.contains(phrase), message)
      assert(message.contains(WorkDirBoundOverride.usage), message)
      assert(message.contains(Flag), message)
    }
    Vector("0", "00").foreach(refusedWith(_, "must be positive"))
    Vector("1073741825", "2147483648", "9223372036854775807", "99999999999999999999")
      .foreach(refusedWith(_, "above the ceiling 1073741824"))
    Vector(
      "-1",
      "-1073741824",
      "+5",
      "",
      "abc",
      "1GiB",
      "1G",
      "1e9",
      "1.5",
      "0x10",
      "1_000",
      " 5",
      "5 ",
      "１２"
    ).foreach(refusedWith(_, "not a plain decimal byte count"))
    assert(WorkDirBoundOverride.parse(null).isLeft)
    Vector(0L, -1L, Long.MinValue).foreach { v =>
      assert(WorkDirBoundOverride.validate(v).left.toOption.exists(_.contains("must be positive")))
    }
    Vector(1024L * MiB + 1, Long.MaxValue).foreach { v =>
      assert(WorkDirBoundOverride.validate(v).left.toOption.exists(_.contains("above the ceiling")))
    }
  }

  test("the flag is optional, single, and changes maxWorkDirBytes only") {
    assertResult(Right(None))(WorkDirBoundOverride.fromArguments(Array("--reducers", "2")))
    assertResult(Right(None))(WorkDirBoundOverride.fromArguments(Array(InputFlag, "5")))
    assertResult(Right(Some(5L)))(WorkDirBoundOverride.fromArguments(Array(Flag, "5")))
    val twice = WorkDirBoundOverride.fromArguments(Array(Flag, "5", Flag, "5"))
    assert(twice.left.toOption.exists(_.contains("more than once")), twice)
    assertResult(Vector.empty)(WorkDirBoundOverride.childArguments(None))
    assertResult(Vector(Flag, "7"))(WorkDirBoundOverride.childArguments(Some(7L)))
    assertResult(CandidateBounds.design)(
      WorkDirBoundOverride.candidate(CandidateBounds.design, None)
    )
    val changed =
      CandidateBounds.named(WorkDirBoundOverride.candidate(CandidateBounds.design, Some(9L)))
    val design = CandidateBounds.named(CandidateBounds.design)
    assertResult(Vector("maxWorkDirBytes"), "no other candidate bound moves")(
      changed.zip(design).collect { case ((n, a), (_, b)) if a != b => n }
    )
  }

  // ---- the candidate runner (J05/J06) ------------------------------------------------------------

  private def candidateArgs(root: Path, extra: String*): Array[String] = {
    val config =
      CandidateTestSupport.writeConfig(root, CandidateTestSupport.Blocking(1000, 1000, 100).text)
    (CandidateTestSupport.main.runs.flatMap { u =>
      val p = CandidateRunnerArguments.prefix(u.role)
      Vector(
        s"--$p-run-dir",
        u.runDir.toString,
        s"--$p-run-id",
        u.runId.value,
        s"--$p-snapshot",
        u.snapshot
      )
    } ++ Vector(
      "--snapshot",
      CandidateTestSupport.label,
      "--config",
      config.toString,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      root.resolve("candidate-runs").toString,
      "--run-id",
      new RunIdAllocator().allocate().value
    ) ++ extra).toArray
  }

  private def candidateParsed(name: String, extra: String*): CandidateRunnerArguments =
    CandidateRunnerArguments
      .parse(candidateArgs(PipelineTestSupport.freshRoot(name), extra*))
      .fold(m => fail(m), identity)

  private def candidateRefusal(extra: String*): String =
    CandidateRunnerArguments
      .parse(candidateArgs(PipelineTestSupport.freshRoot("wd-args-refused"), extra*))
      .fold(identity, a => fail("accepted: " + a))

  private def runCandidate(name: String, extra: String*): CandidateRunResult =
    CandidatePipeline.run(candidateParsed(name, extra*).params(Map.empty))

  private def recorded(name: String, json: String): Vector[Long] =
    s"\"$name\":(\\d+)".r.findAllMatchIn(json).map(_.group(1).toLong).toVector

  test("candidate runner: no flag keeps every design bound and an unchanged child command") {
    val a = candidateParsed("wd-args-default")
    assertResult(None)(a.maxWorkDirBytesOverride)
    assertResult(CandidateBounds.design.copy(killGrace = a.killGrace))(a.bounds)
    assertResult(268435456L)(a.params(Map.empty).bounds.maxWorkDirBytes)
    assert(!a.childArguments.contains(Flag), "a default child command is unchanged")
    assert(!a.childArguments.contains(InputFlag), "a default child command is unchanged")
  }

  test("candidate runner: the flag sets maxWorkDirBytes only, and the child gets the same value") {
    val a = candidateParsed("wd-args-ceiling", Flag, "1073741824")
    assertResult(Some(1073741824L))(a.maxWorkDirBytesOverride)
    assertResult(None)(a.maxInputBytesOverride)
    assertResult(
      CandidateBounds.design.copy(killGrace = a.killGrace, maxWorkDirBytes = 1073741824L)
    )(a.params(Map.empty).bounds)
    assertResult(64L * MiB)(a.bounds.maxInputBytes)
    assertResult(5000L)(a.bounds.maxPairsTotal)
    assertResult(5000L)(a.bounds.maxPairsPerTask)
    assertResult(64L * MiB)(a.bounds.maxBlockBytes)
    assertResult(CandidateBounds.design.deadline)(a.bounds.deadline)
    assertResult(10L)(a.bounds.killGrace.toSeconds)
    assert(a.childArguments.containsSlice(Vector(Flag, "1073741824")))
    assert(!a.childArguments.contains(InputFlag))
    assertResult(Right(a), "the child rebuilds exactly these arguments")(
      CandidateRunnerArguments.parse(a.childArguments.toArray)
    )
  }

  test("candidate runner: zero, negative, above-ceiling, malformed and repeated are refused") {
    Vector("0", "-1", "1073741825", "1GiB", "1e9", "", "x").foreach { bad =>
      val message = candidateRefusal(Flag, bad)
      assert(message.contains(Flag) && message.contains(WorkDirBoundOverride.usage), message)
    }
    val twice = candidateRefusal(Flag, "268435456", Flag, "268435456")
    assert(twice.contains(s"$Flag is given more than once"), twice)
  }

  test("both flags: both apply, each to its own bound, and each is validated on its own") {
    val both = candidateParsed("wd-args-both", InputFlag, "110100480", Flag, "1073741824")
    assertResult(
      CandidateBounds.design
        .copy(killGrace = both.killGrace, maxInputBytes = 110100480L, maxWorkDirBytes = 1073741824L)
    )(both.bounds)
    val changed = CandidateBounds.named(both.bounds)
    val design = CandidateBounds.named(CandidateBounds.design)
    assertResult(Vector("maxInputBytes", "maxWorkDirBytes"), "no third bound moves")(
      changed.zip(design).collect { case ((n, a), (_, b)) if a != b => n }
    )
    assert(both.childArguments.containsSlice(Vector(InputFlag, "110100480")))
    assert(both.childArguments.containsSlice(Vector(Flag, "1073741824")))
    assertResult(Right(both))(CandidateRunnerArguments.parse(both.childArguments.toArray))
    // The order of the two flags does not matter.
    val swapped = candidateParsed("wd-args-swapped", Flag, "1073741824", InputFlag, "110100480")
    assertResult(both.bounds)(swapped.bounds)

    // A valid value of one flag does not rescue an invalid value of the other.
    val badWorkDir = candidateRefusal(InputFlag, "110100480", Flag, "1073741825")
    assert(badWorkDir.contains(WorkDirBoundOverride.usage), badWorkDir)
    val badInput = candidateRefusal(InputFlag, "134217729", Flag, "1073741824")
    assert(badInput.contains(InputBoundOverride.usage), badInput)
    val repeatedWorkDir =
      candidateRefusal(InputFlag, "110100480", Flag, "1073741824", Flag, "1073741824")
    assert(repeatedWorkDir.contains(s"$Flag is given more than once"), repeatedWorkDir)
    val repeatedInput =
      candidateRefusal(InputFlag, "110100480", Flag, "1073741824", InputFlag, "110100480")
    assert(repeatedInput.contains(s"$InputFlag is given more than once"), repeatedInput)
    // The work-directory ceiling is not an input ceiling, and the reverse.
    val inputAtWorkDirCeiling = candidateRefusal(InputFlag, "1073741824")
    assert(inputAtWorkDirCeiling.contains(InputBoundOverride.usage), inputAtWorkDirCeiling)
  }

  test("the identifier runner does not take --max-work-dir-bytes: its bounds stay at design") {
    val dblp = IdentifierTestSupport.dblpRun(
      "wd-id-dblp",
      IdentifierTestSupport
        .dblpWork("conf/wd/1", Vector("Ann A" -> None), Vector("http://example.org/wd1"))
    )
    val u = IdentifierTestSupport.upstream(dblp)
    val p = IdentifierRunnerArguments.prefix(u.role)
    val args = Vector(
      s"--$p-run-dir",
      u.runDir.toString,
      s"--$p-run-id",
      u.runId.value,
      s"--$p-snapshot",
      u.snapshot,
      "--snapshot",
      IdentifierTestSupport.label,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      PipelineTestSupport.freshRoot("wd-id").resolve("identifier-runs").toString,
      Flag,
      "1"
    )
    val a = IdentifierRunnerArguments.parse(args.toArray).fold(m => fail(m), identity)
    assertResult(IdentifierBounds.design.copy(killGrace = a.killGrace))(a.bounds)
    assert(!a.childArguments.contains(Flag), "the identifier child never receives the flag")
  }

  test(
    "the child prints the effective value and whether it was overridden, after the input lines"
  ) {
    def printed(a: CandidateRunnerArguments): String = {
      val bytes = new ByteArrayOutputStream()
      val out = new PrintStream(bytes, true, "UTF-8")
      LocalCandidateChild.printInputBound(a, out)
      LocalCandidateChild.printWorkDirBound(a, out)
      bytes.toString("UTF-8")
    }
    assertResult(
      "max.input.bytes=67108864\nmax.input.bytes.override=false\n" +
        "max.work.dir.bytes=268435456\nmax.work.dir.bytes.override=false\n"
    )(printed(candidateParsed("wd-print-default")))
    assertResult(
      "max.input.bytes=67108864\nmax.input.bytes.override=false\n" +
        "max.work.dir.bytes=1073741824\nmax.work.dir.bytes.override=true\n"
    )(printed(candidateParsed("wd-print-override", Flag, "1073741824")))
    assertResult(
      "max.input.bytes=110100480\nmax.input.bytes.override=true\n" +
        "max.work.dir.bytes=1073741824\nmax.work.dir.bytes.override=true\n"
    )(printed(candidateParsed("wd-print-both", InputFlag, "110100480", Flag, "1073741824")))
  }

  // ---- real SYNTHETIC candidate runs -------------------------------------------------------------

  test(
    "candidate run: the default records 256 MiB; below the peak BOUND_EXCEEDED, at/above it SUCCEEDED"
  ) {
    // The default: SUCCEEDED, and the manifest and outcome record 268,435,456.
    val default = runCandidate("wd-default")
    assertResult(RunOutcome.Succeeded, default.detail)(default.outcome)
    assert(default.candidatePublished)
    assertResult(Vector(268435456L))(
      recorded("maxWorkDirBytes", CandidateTestSupport.manifestText(default))
    )
    assertResult(Vector(268435456L))(
      recorded("maxWorkDirBytes", CandidateTestSupport.outcomeText(default))
    )
    val peak = default.peakWorkDirBytes
    assert(peak > 64L * 1024L && peak < 256L * MiB, peak)

    // A bound below the measured peak: the run stops BOUND_EXCEEDED, nothing is published, and the
    // detail, the manifest and the outcome carry the effective value. A tenth of the peak lies
    // below what the first job alone leaves behind, so a watchdog check (whose detail names the
    // bound) stops the run before the J06 projection could.
    val below = peak / 10
    val stopped = runCandidate("wd-below", Flag, below.toString)
    assertResult(RunOutcome.BoundExceeded, stopped.detail)(stopped.outcome)
    assertResult(4)(stopped.outcome.exitCode)
    assert(!stopped.candidatePublished)
    assert(
      stopped.detail.contains(s"the work directory passed maxWorkDirBytes $below"),
      stopped.detail
    )
    assertResult(Vector(below))(
      recorded("maxWorkDirBytes", CandidateTestSupport.manifestText(stopped))
    )
    val stoppedOutcome = CandidateTestSupport.outcomeText(stopped)
    assertResult(Vector(below))(recorded("maxWorkDirBytes", stoppedOutcome))
    assert(stopped.peakWorkDirBytes > below, stopped.peakWorkDirBytes)
    assertResult(Vector(stopped.peakWorkDirBytes - below))(
      recorded("overshootBytes", stoppedOutcome)
    )

    // A bound above the measured peak, and the 1 GiB ceiling: both succeed and record the
    // effective value. Neither is the default. The peak is a polled sample that includes Hadoop's
    // transient files, so it varies from run to run (827,930 to 861,105 bytes in three runs of this
    // fixture); a bound of exactly the first run's peak could refuse a second run by chance, so the
    // bound has half the peak again as margin.
    Vector(peak + peak / 2, WorkDirBoundOverride.CeilingBytes).foreach { at =>
      val ok = runCandidate(s"wd-at-$at", Flag, at.toString)
      assertResult(RunOutcome.Succeeded, ok.detail)(ok.outcome)
      assert(ok.candidatePublished)
      assert(ok.peakWorkDirBytes <= at, ok.peakWorkDirBytes)
      assertResult(Vector(at))(recorded("maxWorkDirBytes", CandidateTestSupport.manifestText(ok)))
      assertResult(Vector(at))(recorded("maxWorkDirBytes", CandidateTestSupport.outcomeText(ok)))
      assertResult(Vector(0L))(recorded("overshootBytes", CandidateTestSupport.outcomeText(ok)))
      assertResult(
        CandidateTestSupport.candidates(default).map(_.candidateId.toString).sorted,
        "the bound changes no published candidate"
      )(CandidateTestSupport.candidates(ok).map(_.candidateId.toString).sorted)
    }
  }

  test("candidate run: both flags apply in one real run, and the manifest records both") {
    val r = runCandidate("wd-both-run", InputFlag, "110100480", Flag, "1073741824")
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val manifest = CandidateTestSupport.manifestText(r)
    assertResult(Vector(110100480L))(recorded("maxInputBytes", manifest))
    assertResult(Vector(1073741824L))(recorded("maxWorkDirBytes", manifest))
    assertResult(Vector(5000L))(recorded("maxPairsTotal", manifest))
    assertResult(Vector(5000L))(recorded("maxPairsPerTask", manifest))
    assertResult(Vector(64L * MiB))(recorded("maxBlockBytes", manifest))
    assertResult(Vector(180000L))(recorded("deadlineMillis", manifest))
    assertResult(Vector(10000L))(recorded("killGraceMillis", manifest))
  }
}
