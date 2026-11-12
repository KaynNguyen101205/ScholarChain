package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.ResolutionRunConfig

// F-17 regressions that are buildable before J11 exists (human order phase-5a/276 section 1; JOBS.md,
// "F-17: the test-only accepted-policy set", regression 1 and the order 318 items): the production
// accepted set is empty; the actual DRAFT policy file is refused [X-9] by the acceptance check; the
// stand-in's SHA-256 is never the DRAFT one; no flag, environment variable, system property,
// configuration member or production class reaches the test-only set; Production is the only main
// PolicyAcceptance and no main class or source holds the DRAFT digest (record 328 finding 3).
// Regressions 2, 3, 4 and 6 need the J11 driver or runner and are listed as pending in JOBS.md;
// regression 5 is in ResolutionGateSpec, as far as it is buildable without J11. SYNTHETIC.
class ResolutionAcceptanceSpec extends AnyFunSuite {

  /** The exact DRAFT hash of the current policy revision (A17d: the A17 revision, record 461, with
    * the A17b and A17c wording passes, records 470 and 475, and the A17d clarification and wording
    * pass, record 488, which change no clause this module implements, records 473, 493 and 495;
    * re-pinned by order 496 from `e59ddbe5…f45d`, the A17c bytes order 482 pinned in place of
    * `b70802e6…5d87`, the A17 bytes order 464 pinned in place of `7c7b8abd…eef6`, the A16 revision
    * with the A16b wording pass, which order 383 had pinned in place of the `aaf3c621…` revision
    * the human approved in order 276).
    */
  private val DraftSha256 =
    "sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"

  private val repository: Path = DblpTestSupport.repositoryRoot

  private val policyPath: Path =
    repository.resolve("modules/entity-resolution/policy/researcher-resolution-v1.md")

  private def policyBytes: Array[Byte] = Files.readAllBytes(policyPath)

  private def standInBytes: Array[Byte] = {
    val in = getClass.getClassLoader.getResourceAsStream(SyntheticPolicyAcceptance.StandInResource)
    assert(in != null, "the stand-in is on the Test classpath")
    try in.readAllBytes()
    finally in.close()
  }

  private def utf8(bytes: Array[Byte]): String = new String(bytes, StandardCharsets.UTF_8)

  private def locationOf(c: Class[?]): Path =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI)

  private def filesBelow(dir: Path): Vector[Path] = {
    val walk = Files.walk(dir)
    try walk.iterator.asScala.filter(p => Files.isRegularFile(p)).toVector
    finally walk.close()
  }

  /** Every class compiled below `dir` that implements `PolicyAcceptance`, the trait excluded. Each
    * class file is loaded by name without initializing it, so anonymous and nested classes count; a
    * class that cannot be loaded fails the test rather than being skipped.
    */
  private def acceptanceImplementations(dir: Path): Set[Class[?]] = {
    val loader = getClass.getClassLoader
    filesBelow(dir)
      .filter(_.getFileName.toString.endsWith(".class"))
      .map(f =>
        dir.relativize(f).toString.stripSuffix(".class").replace(java.io.File.separatorChar, '.')
      )
      .filterNot(n => n.endsWith("module-info") || n.endsWith("package-info"))
      .map { name =>
        try Class.forName(name, false, loader)
        catch { case e: LinkageError => fail(s"$name cannot be loaded: $e") }
      }
      .filter(c => c != classOf[PolicyAcceptance] && classOf[PolicyAcceptance].isAssignableFrom(c))
      .toSet
  }

  // ---- regression 1: the production accepted set ---------------------------------------------------

  test("regression 1: ResolutionAcceptance.Production is empty and holds no DRAFT hash") {
    assert(ResolutionAcceptance.Production.acceptedSha256s.isEmpty)
    assert(!ResolutionAcceptance.Production.accepts(DraftSha256))
    assert(!ResolutionAcceptance.Production.accepts(ResolutionAcceptance.policySha256(policyBytes)))
    assert(!ResolutionAcceptance.Production.accepts(SyntheticPolicyAcceptance.StandInSha256))
  }

  // ---- the DRAFT policy file is refused [X-9] --------------------------------------------------------

  test("the actual DRAFT policy file holds X-9's policy clause under the production set") {
    val bytes = policyBytes
    val sha = ResolutionAcceptance.policySha256(bytes)
    assert(sha.matches("sha256:[0-9a-f]{64}"))
    assert(ResolutionAcceptance.policyClauseHoldsFor(bytes, ResolutionAcceptance.Production))
    assert(ResolutionAcceptance.policyClauseHolds(DraftSha256, ResolutionAcceptance.Production))
    // The machine check reads no Status row: the file says DRAFT, and the hash alone decides.
    assert(utf8(bytes).contains("**DRAFT. Not effective.**"))
  }

  test(
    "the DRAFT policy file holds X-9 under the test-only set too: it accepts only the stand-in"
  ) {
    assert(
      ResolutionAcceptance.policyClauseHoldsFor(policyBytes, SyntheticPolicyAcceptance),
      "the test-only set must never accept the policy file"
    )
    assert(ResolutionAcceptance.policyClauseHolds(DraftSha256, SyntheticPolicyAcceptance))
  }

  // ---- the stand-in and its hash ---------------------------------------------------------------------

  test("the test-only set holds exactly the stand-in's SHA-256, which is never the DRAFT hash") {
    val bytes = standInBytes
    assertResult(Set(SyntheticPolicyAcceptance.StandInSha256))(
      SyntheticPolicyAcceptance.acceptedSha256s
    )
    assertResult(SyntheticPolicyAcceptance.StandInSha256)(ResolutionAcceptance.policySha256(bytes))
    assert(SyntheticPolicyAcceptance.StandInSha256 != DraftSha256)
    assert(
      SyntheticPolicyAcceptance.StandInSha256 != ResolutionAcceptance.policySha256(policyBytes)
    )
    val text = utf8(bytes)
    assert(text.startsWith("SYNTHETIC TEST STAND-IN. THIS FILE IS NOT A POLICY."))
    assert(!text.contains("researcher-resolution-v1.md"))
    assert(!ResolutionAcceptance.policyClauseHoldsFor(bytes, SyntheticPolicyAcceptance))
    assert(ResolutionAcceptance.policyClauseHoldsFor(bytes, ResolutionAcceptance.Production))
  }

  // ---- no real-run path reaches the test-only set ----------------------------------------------------

  test("no production class references the test-only set, its stand-in or the stand-in's hash") {
    val mainClasses = locationOf(classOf[PolicyAcceptance])
    val testClasses = locationOf(SyntheticPolicyAcceptance.getClass)
    assert(mainClasses != testClasses, "main and test classes are separate output directories")
    assert(Files.isDirectory(mainClasses), mainClasses)
    val classFiles = filesBelow(mainClasses).filter(_.toString.endsWith(".class"))
    assert(classFiles.exists(_.getFileName.toString.startsWith("ResolutionAcceptance")))
    val hex = SyntheticPolicyAcceptance.StandInSha256.stripPrefix("sha256:")
    val forbidden = Vector("SyntheticPolicyAcceptance", "synthetic-policy-stand-in", hex)
    classFiles.foreach { f =>
      val text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1)
      forbidden.foreach(s => assert(!text.contains(s), s"$f holds $s"))
    }
    assert(
      !Files.exists(mainClasses.resolve(SyntheticPolicyAcceptance.StandInResource)),
      "the stand-in is not a main resource"
    )
  }

  // ---- record 328 finding 3: main source holds no other acceptance value (JOBS.md, "The seam") -------

  test("ResolutionAcceptance.Production is the only PolicyAcceptance implemented in main source") {
    val mainClasses = locationOf(classOf[PolicyAcceptance])
    val testClasses = locationOf(SyntheticPolicyAcceptance.getClass)
    assert(mainClasses != testClasses, "main and test classes are separate output directories")
    assertResult(Set[Class[?]](ResolutionAcceptance.Production.getClass))(
      acceptanceImplementations(mainClasses)
    )
    // The control: the same scan finds the test-only set among the test classes.
    assert(
      acceptanceImplementations(testClasses).contains(SyntheticPolicyAcceptance.getClass),
      "the scan finds an implementation where one exists"
    )
  }

  test("no main class, main source or main resource holds the DRAFT policy's hex digest") {
    val draftHex = DraftSha256.stripPrefix("sha256:")
    val policyHex = ResolutionAcceptance.policySha256(policyBytes).stripPrefix("sha256:")
    val digests = Vector(draftHex, draftHex.toUpperCase(java.util.Locale.ROOT), policyHex).distinct
    val mainClasses = locationOf(classOf[PolicyAcceptance])
    val classFiles = filesBelow(mainClasses).filter(_.toString.endsWith(".class"))
    assert(classFiles.exists(_.getFileName.toString.startsWith("ResolutionAcceptance")))
    classFiles.foreach { f =>
      val text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1)
      digests.foreach(d => assert(!text.contains(d), s"$f holds $d"))
    }
    val sources = filesBelow(repository.resolve("modules/hadoop/src/main"))
    assert(sources.exists(_.getFileName.toString == "ResolutionAcceptance.scala"))
    sources.foreach { f =>
      val text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1)
      digests.foreach(d => assert(!text.contains(d), s"$f holds $d"))
    }
  }

  test("no main source or main resource names the test-only set, the stand-in or its hash") {
    val main = repository.resolve("modules/hadoop/src/main")
    val hex = SyntheticPolicyAcceptance.StandInSha256.stripPrefix("sha256:")
    val sources = filesBelow(main)
    assert(sources.exists(_.getFileName.toString == "ResolutionAcceptance.scala"))
    sources.foreach { f =>
      val text = utf8(Files.readAllBytes(f))
      Vector("SyntheticPolicyAcceptance", "synthetic-policy-stand-in", hex).foreach(s =>
        assert(!text.contains(s), s"$f names $s")
      )
    }
  }

  test("the accepted set reads no flag, environment variable, system property or configuration") {
    val source = utf8(
      Files.readAllBytes(
        repository.resolve(
          "modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionAcceptance.scala"
        )
      )
    )
    Vector(
      "getenv",
      "sys.env",
      "getProperty",
      "sys.props",
      "System.getProperties",
      "ConfigFactory",
      "ConfigLoader",
      "Configuration",
      "Files.",
      "args"
    ).foreach(s => assert(!source.contains(s), s"ResolutionAcceptance.scala uses $s"))
    // A system property naming an acceptance changes nothing.
    val names = Vector(
      "scholarchain.resolution.acceptedPolicy",
      "scholarchain.acceptedPolicySha256",
      "accepted-policy",
      "synthetic-acceptance",
      "policy-sha256"
    )
    try {
      names.foreach(n => System.setProperty(n, SyntheticPolicyAcceptance.StandInSha256))
      assert(ResolutionAcceptance.Production.acceptedSha256s.isEmpty)
      assert(
        ResolutionAcceptance.policyClauseHoldsFor(standInBytes, ResolutionAcceptance.Production)
      )
    } finally names.foreach(System.clearProperty)
  }

  test("no run configuration can carry an acceptance: an added member makes CFG unreadable") {
    val base =
      "{\"schemaVersion\":\"researcher-resolution-run-config-v1\",\"decision\":[],\"candidate\":[]," +
        "\"identifier\":[],\"dblpExtract\":[],\"sourceNormalize\":[]," +
        "\"identityOptions\":[\"E5-A\",\"E6.1-A\",\"E6.2-A\",\"E7-B\"],\"maxClusterMembers\":1024," +
        "\"otherInputs\":[]}"
    assert(ResolutionRunConfig.readBytes(base.getBytes(StandardCharsets.UTF_8)).isRight)
    Vector("acceptedPolicySha256", "testAcceptance", "syntheticAcceptance").foreach { m =>
      val added = base.stripSuffix("}") + ",\"" + m + "\":\"" +
        SyntheticPolicyAcceptance.StandInSha256 + "\"}"
      assert(ResolutionRunConfig.readBytes(added.getBytes(StandardCharsets.UTF_8)).isLeft, m)
    }
  }

  test("no configuration file of this module holds the stand-in's hash or names the set") {
    val hex = SyntheticPolicyAcceptance.StandInSha256.stripPrefix("sha256:")
    val configs = Vector("modules/hadoop/src/test/resources", "modules/hadoop/src/main")
      .map(repository.resolve)
      .filter(Files.isDirectory(_))
      .flatMap(filesBelow)
      .filter { p =>
        val n = p.getFileName.toString
        n.endsWith(".conf") || n.endsWith(".json") || n.endsWith(".properties") ||
        n.endsWith(".yaml") || n.endsWith(".yml")
      }
    assert(configs.exists(_.getFileName.toString == "candidate-local-profile-v1.conf"))
    configs.foreach { f =>
      val text = utf8(Files.readAllBytes(f))
      assert(!text.contains(hex) && !text.contains("SyntheticPolicyAcceptance"), f)
    }
  }

  // ---- PublicationGate.open ------------------------------------------------------------------------

  test("PublicationGate.open refuses every J11 job name: RESOLUTION_GATE_REQUIRED") {
    assertResult(Vector("ResearcherResolutionJob"))(ResolutionJobNames.All)
    val runDir = RunnerArguments.targetRoot.resolve("resolution-acceptance-spec/run")
    ResolutionJobNames.All.foreach { job =>
      val r = PublicationGate.open(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(runDir.resolve(job).resolve("output")),
        job,
        DecisionRunFixture.DecisionRunId,
        DecisionRunFixture.Snapshot
      )
      assertResult(Some(PublicationRefusal.ResolutionGateRequired), job)(
        r.left.toOption.map(_.reason)
      )
      assertResult(Some("RESOLUTION_GATE_REQUIRED"), job)(r.left.toOption.map(_.reason.wire))
    }
  }
}
