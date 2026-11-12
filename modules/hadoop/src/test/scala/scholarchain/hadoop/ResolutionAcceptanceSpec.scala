package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.ResolutionRunConfig

// F-17 regressions that are buildable before J11 exists (human order phase-5a/276 section 1; JOBS.md,
// "F-17: the test-only accepted-policy set", regression 1 and the order 318 items): the production
// accepted set holds exactly the accepted SHA-256 (work order 5A-HE-ACC; human acceptance record
// docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md); the pinned DRAFT
// fixture (`DraftPolicyFixture`, never the live policy file) is refused [X-9] by the acceptance
// check; the live policy file hashes to the accepted value and is accepted; the stand-in's SHA-256
// is never the DRAFT one; no flag, environment variable, system property, configuration member or
// production class reaches the test-only set; Production is the only main PolicyAcceptance and no
// main class or source holds a DRAFT digest (record 328 finding 3).
// Regressions 2, 3, 4 and 6 need the J11 driver or runner and are listed as pending in JOBS.md;
// regression 5 is in ResolutionGateSpec, as far as it is buildable without J11. SYNTHETIC.
class ResolutionAcceptanceSpec extends AnyFunSuite {

  /** The exact DRAFT hash of the final DRAFT policy revision (A17d: the A17 revision, record 461,
    * with the A17b and A17c wording passes, records 470 and 475, and the A17d clarification and
    * wording pass, record 488, which change no clause this module implements, records 473, 493 and
    * 495; re-pinned by order 496 from `e59ddbe5…f45d`, the A17c bytes order 482 pinned in place of
    * `b70802e6…5d87`, the A17 bytes order 464 pinned in place of `7c7b8abd…eef6`, the A16 revision
    * with the A16b wording pass, which order 383 had pinned in place of the `aaf3c621…` revision
    * the human approved in order 276). Since work order 5A-HE-ACC it means "a DRAFT": the pinned
    * fixture's hash, never the live policy file's.
    */
  private val DraftSha256 = DraftPolicyFixture.Sha256

  /** The accepted SHA-256 of the live policy (human acceptance record; work order 5A-HE-ACC). */
  private val AcceptedSha256 =
    "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"

  private val repository: Path = DblpTestSupport.repositoryRoot

  private val livePolicyPath: Path =
    repository.resolve("modules/entity-resolution/policy/researcher-resolution-v1.md")

  /** The live policy file's bytes (accepted since work order 5A-HE-ACC). */
  private def livePolicyBytes: Array[Byte] = Files.readAllBytes(livePolicyPath)

  /** The pinned DRAFT fixture's bytes: every DRAFT refusal regression reads these. */
  private def draftBytes: Array[Byte] = DraftPolicyFixture.bytes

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

  // ---- the pinned DRAFT fixture (work order 5A-HE-ACC) ----------------------------------------------

  test("the DRAFT fixture is pinned: its bytes hash to cf75487f…, on disk and on the classpath") {
    assertResult(DraftSha256)(ResolutionAcceptance.policySha256(draftBytes))
    assertResult(DraftSha256)(ResolutionAcceptance.policySha256(DraftPolicyFixture.classpathBytes))
    assertResult("sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627")(
      DraftSha256
    )
    assert(DraftPolicyFixture.AllDraftSha256s.contains(DraftSha256))
    // The fixture is a DRAFT and the live file is not the fixture.
    assert(utf8(draftBytes).contains("**DRAFT. Not effective.**"))
    assert(DraftSha256 != ResolutionAcceptance.policySha256(livePolicyBytes))
  }

  // ---- regression 1: the production accepted set ---------------------------------------------------

  test("regression 1 (a): Production accepts exactly the accepted d537eacd… and nothing else") {
    assertResult(Set(AcceptedSha256))(ResolutionAcceptance.Production.acceptedSha256s)
    assertResult(DraftPolicyFixture.AcceptedSha256)(AcceptedSha256)
    assert(ResolutionAcceptance.Production.accepts(AcceptedSha256))
    // The final DRAFT, every earlier DRAFT (the A16 bytes at HEAD 4aec975 included), the stand-in
    // and arbitrary or near-miss values are refused.
    assert(!ResolutionAcceptance.Production.accepts(DraftSha256))
    assert(!ResolutionAcceptance.Production.accepts(DraftPolicyFixture.A16Sha256))
    DraftPolicyFixture.AllDraftSha256s.foreach(d =>
      assert(!ResolutionAcceptance.Production.accepts(d), d)
    )
    assert(!ResolutionAcceptance.Production.accepts(SyntheticPolicyAcceptance.StandInSha256))
    val hex = AcceptedSha256.stripPrefix("sha256:")
    Vector(
      "sha256:" + "0" * 64,
      ResolutionAcceptance.policySha256("arbitrary".getBytes(StandardCharsets.UTF_8)),
      hex,
      "sha256:" + hex.toUpperCase(java.util.Locale.ROOT),
      "SHA256:" + hex,
      "sha256:" + hex.dropRight(1) + "0",
      AcceptedSha256 + " ",
      ""
    ).foreach(v => assert(!ResolutionAcceptance.Production.accepts(v), v))
    assert(
      ResolutionAcceptance.Production.acceptedSha256s.forall(
        _.matches("sha256:[0-9a-f]{64}")
      )
    )
  }

  test("regression 1 (b): the live policy file hashes to d537eacd… and Production accepts it") {
    val bytes = livePolicyBytes
    assertResult(AcceptedSha256)(ResolutionAcceptance.policySha256(bytes))
    assert(ResolutionAcceptance.Production.accepts(ResolutionAcceptance.policySha256(bytes)))
    assert(!ResolutionAcceptance.policyClauseHoldsFor(bytes, ResolutionAcceptance.Production))
    // The machine check reads no Status row: the hash alone decides.
    assert(!utf8(bytes).contains("**DRAFT. Not effective.**"))
  }

  // ---- the DRAFT fixture is refused [X-9] -----------------------------------------------------------

  test("the pinned DRAFT fixture holds X-9's policy clause under the production set") {
    val bytes = draftBytes
    val sha = ResolutionAcceptance.policySha256(bytes)
    assert(sha.matches("sha256:[0-9a-f]{64}"))
    assert(ResolutionAcceptance.policyClauseHoldsFor(bytes, ResolutionAcceptance.Production))
    assert(ResolutionAcceptance.policyClauseHolds(DraftSha256, ResolutionAcceptance.Production))
    // The machine check reads no Status row: the file says DRAFT, and the hash alone decides.
    assert(utf8(bytes).contains("**DRAFT. Not effective.**"))
  }

  test(
    "the DRAFT fixture and the live policy hold X-9 under the test-only set: it accepts only the " +
      "stand-in"
  ) {
    assert(
      ResolutionAcceptance.policyClauseHoldsFor(draftBytes, SyntheticPolicyAcceptance),
      "the test-only set must never accept a DRAFT"
    )
    assert(ResolutionAcceptance.policyClauseHolds(DraftSha256, SyntheticPolicyAcceptance))
    assert(
      ResolutionAcceptance.policyClauseHoldsFor(livePolicyBytes, SyntheticPolicyAcceptance),
      "the test-only set must never accept the policy file"
    )
    assert(ResolutionAcceptance.policyClauseHolds(AcceptedSha256, SyntheticPolicyAcceptance))
  }

  // ---- the stand-in and its hash ---------------------------------------------------------------------

  test("the test-only set holds exactly the stand-in's SHA-256, which is never the DRAFT hash") {
    val bytes = standInBytes
    assertResult(Set(SyntheticPolicyAcceptance.StandInSha256))(
      SyntheticPolicyAcceptance.acceptedSha256s
    )
    assertResult(SyntheticPolicyAcceptance.StandInSha256)(ResolutionAcceptance.policySha256(bytes))
    assert(SyntheticPolicyAcceptance.StandInSha256 != DraftSha256)
    assert(!DraftPolicyFixture.AllDraftSha256s.contains(SyntheticPolicyAcceptance.StandInSha256))
    assert(SyntheticPolicyAcceptance.StandInSha256 != AcceptedSha256)
    assert(
      SyntheticPolicyAcceptance.StandInSha256 != ResolutionAcceptance.policySha256(livePolicyBytes)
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

  test("no main class, main source or main resource holds a DRAFT policy's hex digest") {
    // Every DRAFT revision, lower and upper case (work order 5A-HE-ACC: the live policy's digest is
    // now ACC's, so it is no longer forbidden; the fixture's and every earlier DRAFT's are).
    val digests = DraftPolicyFixture.AllDraftSha256s
      .map(_.stripPrefix("sha256:"))
      .flatMap(h => Vector(h, h.toUpperCase(java.util.Locale.ROOT)))
      .distinct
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
    // The control: the scan finds the accepted digest, once, in ResolutionAcceptance.scala only.
    val acceptedHex = AcceptedSha256.stripPrefix("sha256:")
    val holding = sources.filter(f =>
      new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).contains(acceptedHex)
    )
    assertResult(Vector("ResolutionAcceptance.scala"))(holding.map(_.getFileName.toString))
    // The class-scan control (record 583, finding 3; work order 5A-HE-ACC-2): the same class scan
    // finds the accepted digest, in ResolutionAcceptance$Production$.class alone among main classes.
    val holdingClasses = classFiles
      .filter(f =>
        new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).contains(acceptedHex)
      )
      .map(_.getFileName.toString)
      .sorted
    assertResult(Vector("ResolutionAcceptance$Production$.class"))(holdingClasses)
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
      assertResult(Set(AcceptedSha256))(ResolutionAcceptance.Production.acceptedSha256s)
      assert(
        ResolutionAcceptance.policyClauseHoldsFor(standInBytes, ResolutionAcceptance.Production)
      )
      assert(ResolutionAcceptance.policyClauseHoldsFor(draftBytes, ResolutionAcceptance.Production))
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
