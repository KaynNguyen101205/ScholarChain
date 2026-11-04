package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

import CandidateTestSupport.*

// D4 configuration loading of the candidate run (19 D4, 12 §6): only this driver loads
// configuration, once, on the client, through ConfigLoader.loadComponentFile(Component.Hadoop,
// path, env) with an injected environment. Any load problem refuses the run before the run
// directory exists, and the report names paths and variable names only, never a value. No
// blocking field has a default anywhere. The JVM guard (BK §2, order 22) refuses before any write
// when java.specification.version is not 17. The tracked local profile fixture loads. SYNTHETIC.
class CandidateConfigSpec extends AnyFunSuite {

  private val secretLooking = "zzsecretlookingvaluezz"

  private def runWith(name: String, text: String, env: Map[String, String] = Map.empty) = {
    val root = PipelineTestSupport.freshRoot(name)
    val config = writeConfig(root, text)
    CandidatePipeline.run(
      params(root, main.runs, config, testBounds, new RunIdAllocator().allocate(), 1L << 30, 2, env)
    )
  }

  private def refusedConfig(r: CandidateRunResult): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.ConfigRefused), r.detail)(r.refusal)
    assert(!Files.exists(r.runDir), "refused before the run directory exists")
    assert(r.jobs.isEmpty)
  }

  private val paths = Vector(
    "matching.blockingMaxBlockSize" -> "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE",
    "matching.blockingMaxCandidatesPerMention" ->
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION",
    "matching.blockingMaxContextKeysPerMention" ->
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"
  )

  private def without(text: String, path: String): String = {
    val field = path.stripPrefix("matching.")
    text.linesIterator.filterNot(_.trim.startsWith(field + " ")).mkString("\n")
  }

  test("each blocking field absent refuses the run before any write, naming path and variable") {
    paths.foreach { case (path, variable) =>
      val r = runWith("cfg-absent", without(Blocking(1000, 1000, 100).text, path))
      refusedConfig(r)
      assert(r.detail.contains(path), r.detail)
      assert(r.detail.contains(variable), r.detail)
    }
  }

  test("each blocking field at 0 or past its range refuses the run before any write") {
    Vector(
      Blocking(0, 1000, 100),
      Blocking(1000001, 1000, 100),
      Blocking(1000, 0, 100),
      Blocking(1000, 100001, 100),
      Blocking(1000, 1000, 0),
      Blocking(1000, 1000, 10001)
    )
      .foreach(b => refusedConfig(runWith("cfg-range", b.text)))
  }

  test("a problem report names no value, even a secret-looking one") {
    val text = Blocking(1000, 1000, 100).text
      .replace("rawBucket = \"test-bucket-placeholder-raw\"", s"rawBucket = $secretLooking-1")
      .replace("blockingMaxBlockSize = 1000", "blockingMaxBlockSize = \"" + secretLooking + "\"")
    val r = runWith("cfg-secret", text)
    refusedConfig(r)
    assert(!r.detail.contains(secretLooking), r.detail)
    assert(r.detail.contains("matching.blockingMaxBlockSize"), r.detail)
  }

  test("a missing configuration file refuses before any write") {
    val root = PipelineTestSupport.freshRoot("cfg-missing")
    val r = CandidatePipeline.run(
      params(
        root,
        main.runs,
        root.resolve("no-such.conf"),
        testBounds,
        new RunIdAllocator().allocate(),
        1L << 30,
        2
      )
    )
    refusedConfig(r)
  }

  test("the injected environment, not the process environment, supplies a value") {
    val text = without(Blocking(1000, 1000, 100).text, "matching.blockingMaxContextKeysPerMention")
    val r = succeeded(
      runWith(
        "cfg-env",
        text,
        Map("SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION" -> "7")
      )
    )
    assertResult(Some(7))(r.recorded.map(_.blockingMaxContextKeysPerMention))
    refusedConfig(runWith("cfg-env-absent", text))
  }

  test("the JVM guard refuses before any write when java.specification.version is not 17") {
    val root = PipelineTestSupport.freshRoot("cfg-jvm")
    val config = writeConfig(root, Blocking(1000, 1000, 100).text)
    val seams = CandidateSeams.production.copy(jvm = () => JvmFacts("21.0.1", "21"))
    val r = CandidatePipeline.run(
      params(root, main.runs, config, testBounds, new RunIdAllocator().allocate(), 1L << 30, 2),
      seams
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UnsupportedJvm))(r.refusal)
    assert(!Files.exists(r.runDir))
    assertResult(Some("13.0"))(JvmFacts.unicodeOf("17"))
    assertResult(None)(JvmFacts.unicodeOf("21"))
    assertResult("17", "the test JVM is the pinned JDK 17")(JvmFacts.current.specificationVersion)
  }

  private val fixture: Path =
    DblpTestSupport.repositoryRoot.resolve(
      "modules/hadoop/src/test/resources/candidate/candidate-local-profile-v1.conf"
    )

  test("the tracked local profile fixture loads as Component.Hadoop and drives a run") {
    val loaded = scholarchain.config.ConfigLoader.loadComponentFile(
      scholarchain.config.Component.Hadoop,
      fixture,
      Map.empty[String, String]
    )
    val c = loaded.fold(ps => throw new AssertionError(ps.mkString("; ")), identity)
    assertResult((1000, 1000, 100))(
      (
        c.blocking.maxBlockSize,
        c.blocking.maxCandidatesPerMention,
        c.blocking.maxContextKeysPerMention
      )
    )
    assert(
      c.rawBucket.endsWith("placeholder-raw") && c.curatedBucket.endsWith("placeholder-curated")
    )
    val root = PipelineTestSupport.freshRoot("cfg-fixture")
    val r = succeeded(
      CandidatePipeline.run(
        params(root, main.runs, fixture, testBounds, new RunIdAllocator().allocate(), 1L << 30, 2)
      )
    )
    val sha = "sha256:" + scholarchain.domain.IdHash.hex(
      scholarchain.domain.IdHash.sha256(Files.readAllBytes(fixture))
    )
    assertResult(Some(sha))(r.recorded.map(_.configSha256))
  }

  test(
    "LocalCandidateRunner: --config and the upstreams are required; the process limit is 1,500 s"
  ) {
    val base = main.runs.flatMap { u =>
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
      label,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      RunnerArguments.targetRoot.resolve("h1-runner-args").toString
    )
    val noConfig = CandidateRunnerArguments.parse(base.toArray)
    assert(noConfig.left.toOption.exists(_.contains("--config")), noConfig)
    val parsed =
      CandidateRunnerArguments.parse((base ++ Vector("--config", fixture.toString)).toArray)
    val a = parsed.fold(m => throw new AssertionError(m), identity)
    assertResult(1500L)(a.processLimit.toSeconds)
    assertResult(Paths.get(fixture.toString).toAbsolutePath.normalize)(a.configPath)
    val noIdentifier = CandidateRunnerArguments.parse(
      (base.filterNot(_.startsWith("--identifier")) ++ Vector("--config", fixture.toString)).toArray
    )
    assert(noIdentifier.isLeft)
    assertResult(
      Map("SCHOLARCHAIN_X" -> "1"),
      "only SCHOLARCHAIN_* variables are injected"
    )(a.params(Map("SCHOLARCHAIN_X" -> "1", "HOME" -> "/h")).environment)
  }

  test("LocalCandidateRunner supervises a child run that succeeds, with the 1,500 s limit") {
    val runRoot = PipelineTestSupport.freshRoot("cfg-supervised")
    val args = main.runs.flatMap { u =>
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
      label,
      "--config",
      fixture.toString,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      runRoot.toString
    )
    val a =
      CandidateRunnerArguments.parse(args.toArray).fold(m => throw new AssertionError(m), identity)
    val run = LocalCandidateRunner.supervise(a)
    val stdout = new String(
      Files.readAllBytes(a.logDir.resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    assertResult(Some(0), stdout)(run.exitCode)
    assert(stdout.contains("outcome=SUCCEEDED"), stdout)
    assert(stdout.contains("candidate.run.completion=COMMITTED"), stdout)
  }
}
