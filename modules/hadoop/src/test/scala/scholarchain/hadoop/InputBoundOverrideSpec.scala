package scholarchain.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

// The run-specific maxInputBytes override of human order 537 (work order 5A-HE-B2-BOUND), for the
// identifier run (J03/J04) and the candidate run (J05/J06): the 64 MiB defaults are unchanged, the
// flag is validated (1 to 128 MiB, digits only, given at most once), it reaches maxInputBytes and no
// other bound, the driver's input-limit refusal fires above the effective value and passes at it,
// and the effective value is recorded in the run manifest and the refusal detail. SYNTHETIC inputs,
// run under modules/hadoop/target only. That a refused flag writes nothing is proved through the
// runners' real entry points in BoundOverrideEntryPointSpec (record 540 F2), not here: parse alone
// never writes, so an assertion after it could not fail.
class InputBoundOverrideSpec extends AnyFunSuite {

  private val MiB = 1024L * 1024L
  private val Flag = InputBoundOverride.Flag

  // ---- validation ---------------------------------------------------------------------------------

  test("the defaults stay 64 MiB, and the ceiling is 128 MiB (134,217,728 bytes)") {
    assertResult(67108864L)(IdentifierBounds.design.maxInputBytes)
    assertResult(67108864L)(CandidateBounds.design.maxInputBytes)
    assertResult(134217728L)(InputBoundOverride.CeilingBytes)
  }

  test("accepted values: 1, the default, the b2 measure and the ceiling itself") {
    Vector(1L, 64L * MiB, 90265026L, 128L * MiB).foreach { v =>
      assertResult(Right(v))(InputBoundOverride.parse(v.toString))
      assertResult(Right(v))(InputBoundOverride.validate(v))
    }
  }

  test("refused values: zero, negative, above the ceiling, and malformed, each with the usage") {
    def refusedWith(text: String, phrase: String): Unit = {
      val r = InputBoundOverride.parse(text)
      assert(r.isLeft, s"'$text' must be refused")
      val message = r.left.toOption.get
      assert(message.contains(phrase), message)
      assert(message.contains(InputBoundOverride.usage), message)
    }
    Vector("0", "00").foreach(refusedWith(_, "must be positive"))
    Vector("134217729", "268435456", "9223372036854775807", "99999999999999999999")
      .foreach(refusedWith(_, "above the ceiling 134217728"))
    Vector(
      "-1",
      "-134217728",
      "+5",
      "",
      "abc",
      "64MiB",
      "128M",
      "1e6",
      "1.5",
      "0x10",
      "1_000",
      " 5",
      "5 ",
      "１２"
    ).foreach(refusedWith(_, "not a plain decimal byte count"))
    assert(InputBoundOverride.parse(null).isLeft)
    Vector(0L, -1L, Long.MinValue).foreach { v =>
      assert(InputBoundOverride.validate(v).left.toOption.exists(_.contains("must be positive")))
    }
    Vector(128L * MiB + 1, Long.MaxValue).foreach { v =>
      assert(InputBoundOverride.validate(v).left.toOption.exists(_.contains("above the ceiling")))
    }
  }

  test("the flag is optional, single, and changes maxInputBytes only") {
    assertResult(Right(None))(InputBoundOverride.fromArguments(Array("--reducers", "2")))
    assertResult(Right(Some(5L)))(InputBoundOverride.fromArguments(Array(Flag, "5")))
    val twice = InputBoundOverride.fromArguments(Array(Flag, "5", Flag, "5"))
    assert(twice.left.toOption.exists(_.contains("more than once")), twice)
    assertResult(Vector.empty)(InputBoundOverride.childArguments(None))
    assertResult(Vector(Flag, "7"))(InputBoundOverride.childArguments(Some(7L)))
    assertResult(IdentifierBounds.design)(
      InputBoundOverride.identifier(IdentifierBounds.design, None)
    )
    assertResult(CandidateBounds.design)(InputBoundOverride.candidate(CandidateBounds.design, None))
    assertResult(IdentifierBounds.design.copy(maxInputBytes = 9L))(
      InputBoundOverride.identifier(IdentifierBounds.design, Some(9L))
    )
    val changed =
      CandidateBounds.named(InputBoundOverride.candidate(CandidateBounds.design, Some(9L)))
    val design = CandidateBounds.named(CandidateBounds.design)
    assertResult(Vector("maxInputBytes"), "no other candidate bound moves")(
      changed.zip(design).collect { case ((n, a), (_, b)) if a != b => n }
    )
  }

  // ---- the identifier runner (J03/J04) -----------------------------------------------------------

  private val o1 = IdentifierTestSupport.orcid("000000021825009")

  private lazy val dblp = IdentifierTestSupport.dblpRun(
    "ib-dblp",
    IdentifierTestSupport
      .dblpWork("conf/ib/1", Vector("Ann A" -> Some(o1)), Vector("https://doi.org/10.5555/ib1")),
    IdentifierTestSupport
      .dblpWork("conf/ib/2", Vector("Bob B" -> None), Vector("http://example.org/ib2"))
  )

  private lazy val openAlex = IdentifierTestSupport.sourceRun(
    "ib-openalex",
    IdentifierTestSupport.openAlexWork(
      "W1",
      Some("10.5555/ib1"),
      Vector(("Ann A", Some("A1"), Some(o1)))
    )
  )

  private def identifierArgs(root: Path, extra: String*): Array[String] =
    (Vector(IdentifierTestSupport.upstream(dblp), IdentifierTestSupport.upstream(openAlex))
      .flatMap { u =>
        val p = IdentifierRunnerArguments.prefix(u.role)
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
      IdentifierTestSupport.label,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      root.resolve("identifier-runs").toString,
      "--run-id",
      new RunIdAllocator().allocate().value
    ) ++ extra).toArray

  private def identifierParsed(name: String, extra: String*): IdentifierRunnerArguments =
    IdentifierRunnerArguments
      .parse(identifierArgs(PipelineTestSupport.freshRoot(name), extra*))
      .fold(m => fail(m), identity)

  private def runIdentifier(name: String, extra: String*): IdentifierRunResult =
    IdentifierPipeline.run(identifierParsed(name, extra*).params)

  private val Held = "the consumed upstream files hold (\\d+) bytes, above maxInputBytes (\\d+)".r

  /** The listed bytes of the consumed upstream files, read from a refusal at maxInputBytes 1. */
  private def consumedBytes(detail: String): Long =
    Held.findFirstMatchIn(detail).map(_.group(1).toLong).getOrElse(fail("no total in: " + detail))

  private def recordedMaxInputBytes(manifest: String): Vector[Long] =
    "\"maxInputBytes\":(\\d+)".r.findAllMatchIn(manifest).map(_.group(1).toLong).toVector

  private def text(path: Path): String =
    new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  test("identifier runner: no flag keeps every design bound and an unchanged child command") {
    val a = identifierParsed("ib-args-default")
    assertResult(None)(a.maxInputBytesOverride)
    assertResult(IdentifierBounds.design.copy(killGrace = a.killGrace))(a.bounds)
    assertResult(67108864L)(a.params.bounds.maxInputBytes)
    assert(!a.childArguments.contains(Flag), "a default child command is unchanged")
  }

  test("identifier runner: the flag sets maxInputBytes only, and the child gets the same value") {
    val a = identifierParsed("ib-args-ceiling", Flag, "134217728")
    assertResult(Some(134217728L))(a.maxInputBytesOverride)
    assertResult(
      IdentifierBounds.design.copy(killGrace = a.killGrace, maxInputBytes = 134217728L)
    )(a.params.bounds)
    assert(a.childArguments.containsSlice(Vector(Flag, "134217728")))
    assertResult(Right(a))(IdentifierRunnerArguments.parse(a.childArguments.toArray))
    val other = identifierParsed(
      "ib-args-other",
      "--max-input-records",
      "1",
      "--max-work-dir-bytes",
      "1",
      "--deadline-seconds",
      "1"
    )
    assertResult(IdentifierBounds.design.copy(killGrace = other.killGrace), "no other bound moves")(
      other.bounds
    )
  }

  test("identifier runner: zero, negative, above-ceiling, malformed and repeated are refused") {
    val root = PipelineTestSupport.freshRoot("ib-args-refused")
    Vector("0", "-1", "134217729", "64MiB", "1e6", "", "x").foreach { bad =>
      val r = IdentifierRunnerArguments.parse(identifierArgs(root, Flag, bad))
      assert(r.left.toOption.exists(_.contains(Flag)), s"$bad: $r")
    }
    val twice = IdentifierRunnerArguments.parse(identifierArgs(root, Flag, "5", Flag, "6"))
    assert(twice.left.toOption.exists(_.contains("more than once")), twice)
  }

  test("identifier runner: the child prints the effective value and whether it was overridden") {
    def printed(a: IdentifierRunnerArguments): String = {
      val bytes = new ByteArrayOutputStream()
      LocalIdentifierChild.printInputBound(a, new PrintStream(bytes, true, "UTF-8"))
      bytes.toString("UTF-8")
    }
    assertResult("max.input.bytes=67108864\nmax.input.bytes.override=false\n")(
      printed(identifierParsed("ib-print-default"))
    )
    assertResult("max.input.bytes=134217728\nmax.input.bytes.override=true\n")(
      printed(identifierParsed("ib-print-ceiling", Flag, "134217728"))
    )
  }

  test("identifier run: REFUSED above the effective bound, SUCCEEDED at it, recorded either way") {
    val measure = runIdentifier("ib-measure", Flag, "1")
    assertResult(Some(IdentifierPipeline.Refusal.InputLimitExceeded), measure.detail)(
      measure.refusal
    )
    val total = consumedBytes(measure.detail)
    assert(total > 1L && total < 64L * MiB, total)

    val below = runIdentifier("ib-below", Flag, (total - 1).toString)
    assertResult(RunOutcome.Refused, below.detail)(below.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.InputLimitExceeded))(below.refusal)
    assert(below.jobs.isEmpty, "no job ran")
    assert(
      below.detail.endsWith(s"hold $total bytes, above maxInputBytes ${total - 1}"),
      below.detail
    )
    val refusedOutcome = IdentifierTestSupport.outcomeText(below)
    assert(refusedOutcome.contains(s"above maxInputBytes ${total - 1}"), refusedOutcome)
    assert(refusedOutcome.contains("\"manifestWritten\":false"), refusedOutcome)
    assert(!Files.exists(below.runDir.resolve(IdentifierPipeline.RunManifestFile)))

    val at = runIdentifier("ib-at", Flag, total.toString)
    assertResult(RunOutcome.Succeeded, at.detail)(at.outcome)
    assert(at.identifierPublished)
    assertResult(Vector(total))(
      recordedMaxInputBytes(text(at.runDir.resolve(IdentifierPipeline.RunManifestFile)))
    )
  }

  test("identifier run: the manifest records 64 MiB by default and 128 MiB at the ceiling") {
    val default = runIdentifier("ib-default")
    assertResult(RunOutcome.Succeeded, default.detail)(default.outcome)
    assertResult(Vector(67108864L))(
      recordedMaxInputBytes(text(default.runDir.resolve(IdentifierPipeline.RunManifestFile)))
    )
    val ceiling = runIdentifier("ib-ceiling", Flag, "134217728")
    assertResult(RunOutcome.Succeeded, ceiling.detail)(ceiling.outcome)
    assertResult(Vector(134217728L))(
      recordedMaxInputBytes(text(ceiling.runDir.resolve(IdentifierPipeline.RunManifestFile)))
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

  private def runCandidate(name: String, extra: String*): CandidateRunResult =
    CandidatePipeline.run(candidateParsed(name, extra*).params(Map.empty))

  test("candidate runner: no flag keeps every design bound and an unchanged child command") {
    val a = candidateParsed("cb-args-default")
    assertResult(None)(a.maxInputBytesOverride)
    assertResult(CandidateBounds.design.copy(killGrace = a.killGrace))(a.bounds)
    assertResult(67108864L)(a.params(Map.empty).bounds.maxInputBytes)
    assert(!a.childArguments.contains(Flag), "a default child command is unchanged")
  }

  test("candidate runner: the flag sets maxInputBytes only; pairs, blocks, work dir stay put") {
    val a = candidateParsed("cb-args-ceiling", Flag, "134217728")
    assertResult(Some(134217728L))(a.maxInputBytesOverride)
    assertResult(CandidateBounds.design.copy(killGrace = a.killGrace, maxInputBytes = 134217728L))(
      a.params(Map.empty).bounds
    )
    assertResult(5000L)(a.bounds.maxPairsTotal)
    assertResult(5000L)(a.bounds.maxPairsPerTask)
    assertResult(64L * MiB)(a.bounds.maxBlockBytes)
    assertResult(256L * MiB)(a.bounds.maxWorkDirBytes)
    assert(a.childArguments.containsSlice(Vector(Flag, "134217728")))
    assertResult(Right(a))(CandidateRunnerArguments.parse(a.childArguments.toArray))
    // --max-work-dir-bytes is a real flag since human order 543 (WorkDirBoundOverrideSpec); the
    // names below are not, and change nothing.
    val other = candidateParsed(
      "cb-args-other",
      "--max-pairs-total",
      "999999",
      "--max-block-bytes",
      "1",
      "--deadline-seconds",
      "1"
    )
    assertResult(CandidateBounds.design.copy(killGrace = other.killGrace), "no other bound moves")(
      other.bounds
    )
  }

  test("candidate runner: zero, negative, above-ceiling, malformed and repeated are refused") {
    val root = PipelineTestSupport.freshRoot("cb-args-refused")
    Vector("0", "-1", "134217729", "64MiB", "1e6", "", "x").foreach { bad =>
      val r = CandidateRunnerArguments.parse(candidateArgs(root, Flag, bad))
      assert(r.left.toOption.exists(_.contains(Flag)), s"$bad: $r")
    }
    val twice = CandidateRunnerArguments.parse(candidateArgs(root, Flag, "5", Flag, "6"))
    assert(twice.left.toOption.exists(_.contains("more than once")), twice)
  }

  test("candidate runner: the child prints the effective value and whether it was overridden") {
    def printed(a: CandidateRunnerArguments): String = {
      val bytes = new ByteArrayOutputStream()
      LocalCandidateChild.printInputBound(a, new PrintStream(bytes, true, "UTF-8"))
      bytes.toString("UTF-8")
    }
    assertResult("max.input.bytes=67108864\nmax.input.bytes.override=false\n")(
      printed(candidateParsed("cb-print-default"))
    )
    assertResult("max.input.bytes=90265026\nmax.input.bytes.override=true\n")(
      printed(candidateParsed("cb-print-override", Flag, "90265026"))
    )
  }

  test("candidate run: REFUSED above the effective bound, SUCCEEDED at it, recorded either way") {
    val measure = runCandidate("cb-measure", Flag, "1")
    assertResult(Some(CandidatePipeline.Refusal.InputLimitExceeded), measure.detail)(
      measure.refusal
    )
    val total = consumedBytes(measure.detail)
    assert(total > 1L && total < 64L * MiB, total)

    val below = runCandidate("cb-below", Flag, (total - 1).toString)
    assertResult(RunOutcome.Refused, below.detail)(below.outcome)
    assertResult(Some(CandidatePipeline.Refusal.InputLimitExceeded))(below.refusal)
    assert(below.jobs.isEmpty, "no job ran")
    assert(
      below.detail.endsWith(s"hold $total bytes, above maxInputBytes ${total - 1}"),
      below.detail
    )
    assert(!Files.exists(below.runDir), "a candidate refusal writes no run directory (C-G2)")

    val at = runCandidate("cb-at", Flag, total.toString)
    assertResult(RunOutcome.Succeeded, at.detail)(at.outcome)
    assert(at.candidatePublished)
    assertResult(Vector(total))(recordedMaxInputBytes(CandidateTestSupport.manifestText(at)))
  }

  test("candidate run: the manifest records 64 MiB by default") {
    val default = runCandidate("cb-default")
    assertResult(RunOutcome.Succeeded, default.detail)(default.outcome)
    assertResult(Vector(67108864L))(
      recordedMaxInputBytes(CandidateTestSupport.manifestText(default))
    )
  }
}
