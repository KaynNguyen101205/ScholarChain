package scholarchain.spark

import java.lang.reflect.Modifier
import java.nio.file.{Files, Path, Paths}

import scala.collection.JavaConverters._

import org.apache.spark.sql.SparkSession
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.spark.ResolutionReader.{ReaderBounds, RefusalCode}
import scholarchain.spark.ResolutionRunFixture._

/** F-17 regressions of the Scala 2.12 reader (human order phase-5a/276 section 1), and the
  * namespace-compatibility regressions of human order phase-5a/223 item 7.
  *
  * F-17: the production accepted set holds exactly the accepted SHA-256 of
  * `researcher-resolution-v1` (work order 5A-SE-ACC; human order phase-5a/556 section 2; acceptance
  * record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`; until then it
  * was empty); a DRAFT policy, read from the pinned DRAFT fixture (`DraftPolicyFixture`, never the
  * live policy file), is refused by check (b); the live policy file hashes to the accepted value;
  * the test-only set holds only the stand-in's hash; and no real configuration, main class, main
  * source or main resource reaches the test-only set.
  */
class ResolutionAcceptanceSpec extends AnyFunSuite with BeforeAndAfterAll {

  private var spark: SparkSession = _

  private lazy val base: Path = sparkTarget.resolve("resolution-acceptance-spec")

  override def beforeAll(): Unit = {
    super.beforeAll()
    spark = SparkSession
      .builder()
      .appName("scholarchain-resolution-acceptance-spec")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .getOrCreate()
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally
      try deleteTree(base)
      finally super.afterAll()

  private def fresh(name: String): Path = {
    Files.createDirectories(base)
    Files.createTempDirectory(base, name + "-").resolve("run")
  }

  private def hex(sha: String): String = sha.stripPrefix("sha256:")

  /** The accepted SHA-256 of the live policy (human acceptance record; work order 5A-SE-ACC),
    * written out here independently of main.
    */
  private val AcceptedSha256: String =
    "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"

  /** The live policy file as it is at test time, read here and never written. Accepted since work
    * order 5A-SE-ACC, so no DRAFT refusal regression reads it.
    */
  private lazy val livePolicyFile: Path =
    repositoryRoot.resolve("modules/entity-resolution/policy/researcher-resolution-v1.md")

  private lazy val livePolicySha256: String = sha(Files.readAllBytes(livePolicyFile))

  private lazy val standInBytes: Array[Byte] = {
    val url = getClass.getResource("/" + SyntheticResolutionAcceptance.StandInResource)
    require(url != null, "the stand-in is not on the test classpath")
    Files.readAllBytes(Paths.get(url.toURI))
  }

  private def codeOf(result: Either[ResolutionReader.Refusal, _]): String =
    result match {
      case Left(r)  => r.code.wire
      case Right(_) => "READ"
    }

  // ---------------------------------------------------------------------------------------------
  // The sets.

  test(
    "5A-SE-ACC: the DRAFT fixture is pinned: its bytes hash to cf75487f…, on disk and classpath"
  ) {
    assertResult("sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627")(
      DraftPolicyFixture.PinnedSha256
    )
    assertResult(DraftPolicyFixture.PinnedSha256)(sha(DraftPolicyFixture.bytes))
    assertResult(DraftPolicyFixture.PinnedSha256)(
      sha(Files.readAllBytes(DraftPolicyFixture.sourceFile))
    )
    assertResult(DraftPolicyFixture.PinnedSha256)(DraftPolicyFixture.Sha256)
    // Every DRAFT refusal regression of this module names the fixture's hash.
    assertResult(DraftPolicyFixture.Sha256)(DraftSha256)
    assert(DraftPolicyFixture.AllDraftSha256s.contains(DraftSha256))
    // The fixture is a DRAFT and the live file is not the fixture.
    assert(new String(DraftPolicyFixture.bytes, "UTF-8").contains("**DRAFT. Not effective.**"))
    assert(DraftSha256 != livePolicySha256)
  }

  test("5A-SE-ACC (a): the production set accepts exactly d537eacd… and nothing else") {
    assertResult(Set(AcceptedSha256))(ResolutionAcceptance.Production.Accepted)
    assertResult(DraftPolicyFixture.AcceptedSha256)(AcceptedSha256)
    assert(ResolutionAcceptance.Production.accepts(AcceptedSha256))
    // The final DRAFT, the A16 bytes HEAD 4aec975 holds, every other pinned DRAFT and the stand-in.
    assert(!ResolutionAcceptance.Production.accepts(DraftSha256))
    assert(!ResolutionAcceptance.Production.accepts(DraftPolicyFixture.PinnedSha256))
    assert(!ResolutionAcceptance.Production.accepts(DraftPolicyFixture.A16Sha256))
    DraftPolicyFixture.AllDraftSha256s.foreach(d =>
      assert(!ResolutionAcceptance.Production.accepts(d), d)
    )
    assert(!ResolutionAcceptance.Production.accepts(SyntheticResolutionAcceptance.StandInSha256))
    // Arbitrary and near-miss values: the comparison is exact, in the reader's hash form only.
    val h = hex(AcceptedSha256)
    Vector(
      "sha256:" + "0" * 64,
      sha("arbitrary".getBytes("UTF-8")),
      h,
      "sha256:" + h.toUpperCase(java.util.Locale.ROOT),
      "SHA256:" + h,
      "sha-256:" + h,
      "sha256:" + h.dropRight(1) + "0",
      "sha256:" + h.dropRight(1),
      AcceptedSha256 + "0",
      AcceptedSha256 + " ",
      " " + AcceptedSha256,
      AcceptedSha256 + "\n",
      "sha256:d537eacd",
      "sha256:d537eacd…fe53",
      ""
    ).foreach(v => assert(!ResolutionAcceptance.Production.accepts(v), v))
    assert(!ResolutionAcceptance.Production.accepts(null))
    assert(ResolutionAcceptance.Production.Accepted.forall(_.matches("sha256:[0-9a-f]{64}")))
  }

  test("5A-SE-ACC (b): the live policy file hashes to d537eacd… and the production set takes it") {
    assert(Files.isRegularFile(livePolicyFile), livePolicyFile.toString)
    assertResult(AcceptedSha256)(livePolicySha256)
    assert(ResolutionAcceptance.Production.accepts(livePolicySha256))
    // The reader checks no status text: the hash alone decides.
    assert(
      !new String(Files.readAllBytes(livePolicyFile), "UTF-8").contains("**DRAFT. Not effective.**")
    )
  }

  test(
    "5A-SE-ACC (d): the test-only set holds exactly the stand-in's hash, which is no policy revision"
  ) {
    assertResult(Set(SyntheticResolutionAcceptance.StandInSha256))(
      SyntheticResolutionAcceptance.Accepted
    )
    assertResult(SyntheticResolutionAcceptance.StandInSha256)(sha(standInBytes))
    assert(
      !DraftPolicyFixture.AllDraftSha256s.contains(SyntheticResolutionAcceptance.StandInSha256)
    )
    assert(SyntheticResolutionAcceptance.StandInSha256 != AcceptedSha256)
    assert(SyntheticResolutionAcceptance.StandInSha256 != livePolicySha256)
    DraftPolicyFixture.AllDraftSha256s.foreach(d =>
      assert(!SyntheticResolutionAcceptance.accepts(d), d)
    )
    assert(!SyntheticResolutionAcceptance.accepts(AcceptedSha256))
    assert(!SyntheticResolutionAcceptance.accepts(livePolicySha256))
    // The production set and the test-only set share no value.
    assert(
      ResolutionAcceptance.Production.Accepted
        .intersect(SyntheticResolutionAcceptance.Accepted)
        .isEmpty
    )
    assert(new String(standInBytes, "UTF-8").startsWith("SYNTHETIC TEST STAND-IN"))
  }

  // ---------------------------------------------------------------------------------------------
  // Check (b) on runs.

  test("5A-SE-ACC: a run under the accepted hash is read through the public open") {
    val w = write(fresh("accepted"), policySha256 = AcceptedSha256)
    assertResult("READ")(codeOf(ResolutionReader.open(spark, w.runDir, Rid, Snapshot)))
    // Control: the same run is refused by the test-only set, which does not hold the accepted hash.
    assertResult(RefusalCode.PolicyNotAccepted.wire)(
      codeOf(
        ResolutionReader.openWith(
          spark,
          w.runDir,
          Rid,
          Snapshot,
          SyntheticResolutionAcceptance,
          ReaderBounds.Production
        )
      )
    )
  }

  test(
    "5A-SE-ACC (c): a run under a DRAFT hash (the pinned fixture's first) is refused by (b), " +
      "through open and through the seam"
  ) {
    (DraftSha256 +: DraftPolicyFixture.AllDraftSha256s).distinct.foreach { h =>
      val w = write(fresh("draft"), policySha256 = h)
      assertResult(RefusalCode.PolicyNotAccepted.wire, h)(
        codeOf(ResolutionReader.open(spark, w.runDir, Rid, Snapshot))
      )
      assertResult(RefusalCode.PolicyNotAccepted.wire, h)(
        codeOf(
          ResolutionReader.openWith(
            spark,
            w.runDir,
            Rid,
            Snapshot,
            SyntheticResolutionAcceptance,
            ReaderBounds.Production
          )
        )
      )
    }
  }

  test("F-17: a run under the stand-in is read only through the seam, never through open") {
    val w = write(fresh("stand-in"))
    assertResult(RefusalCode.PolicyNotAccepted.wire)(
      codeOf(ResolutionReader.open(spark, w.runDir, Rid, Snapshot))
    )
    assertResult("READ")(
      codeOf(
        ResolutionReader.openWith(
          spark,
          w.runDir,
          Rid,
          Snapshot,
          SyntheticResolutionAcceptance,
          ReaderBounds.Production
        )
      )
    )
  }

  test("F-17: a system property naming the stand-in's hash changes nothing (nothing is read)") {
    val keys = Vector(
      "scholarchain.acceptedPolicy",
      "scholarchain.resolution.acceptedPolicySha256",
      "accepted-policy",
      "policySha256"
    )
    val previous = keys.map(k => k -> Option(System.getProperty(k)))
    try {
      keys.foreach(k => System.setProperty(k, SyntheticResolutionAcceptance.StandInSha256))
      assertResult(Set(AcceptedSha256))(ResolutionAcceptance.Production.Accepted)
      assert(!ResolutionAcceptance.Production.accepts(SyntheticResolutionAcceptance.StandInSha256))
      val w = write(fresh("property"))
      assertResult(RefusalCode.PolicyNotAccepted.wire)(
        codeOf(ResolutionReader.open(spark, w.runDir, Rid, Snapshot))
      )
    } finally
      previous.foreach {
        case (k, Some(v)) => System.setProperty(k, v)
        case (k, None)    => System.clearProperty(k)
      }
  }

  test("F-17: the public open takes no acceptance and no bounds") {
    val opens = ResolutionReader.getClass.getMethods.toVector.filter(_.getName == "open")
    assertResult(1)(opens.size)
    assertResult(
      Vector(classOf[SparkSession], classOf[Path], classOf[RunId], classOf[String])
    )(opens.head.getParameterTypes.toVector)
  }

  // ---------------------------------------------------------------------------------------------
  // No real-run path reaches the test-only set.

  private def classesUnder(root: Path): Vector[String] = {
    val stream = Files.walk(root)
    try
      stream.iterator.asScala
        .filter(p => Files.isRegularFile(p) && p.toString.endsWith(".class"))
        .map(p => root.relativize(p).toString.stripSuffix(".class").replace('/', '.'))
        .toVector
    finally stream.close()
  }

  private def filesUnder(root: Path): Vector[Path] =
    if (!Files.isDirectory(root)) Vector.empty
    else {
      val stream = Files.walk(root)
      try stream.iterator.asScala.filter(p => Files.isRegularFile(p)).toVector
      finally stream.close()
    }

  private def locationOf(c: Class[_]): Path =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI)

  private lazy val mainClasses: Path = locationOf(classOf[PolicyAcceptance])
  private lazy val testClasses: Path = locationOf(SyntheticResolutionAcceptance.getClass)

  private def implementations(root: Path): Vector[String] = {
    val loader = getClass.getClassLoader
    val trait_ = classOf[PolicyAcceptance]
    classesUnder(root).flatMap { name =>
      val c = Class.forName(name, false, loader)
      if (c != trait_ && trait_.isAssignableFrom(c) && !Modifier.isAbstract(c.getModifiers))
        Vector(c.getName)
      else Vector.empty
    }
  }

  test(
    "F-17: the only main classes implementing PolicyAcceptance are the v1 and v2 production holders"
  ) {
    assert(mainClasses != testClasses)
    assertResult(
      Set(
        "scholarchain.spark.ResolutionAcceptance$Production$",
        "scholarchain.spark.ResolutionAcceptanceV2$ProductionV2$"
      )
    )(implementations(mainClasses).toSet)
    // The control: the same scan of the test classes finds the test-only set.
    assert(
      implementations(testClasses).contains("scholarchain.spark.SyntheticResolutionAcceptance$")
    )
  }

  test("F-17: PolicyAcceptance is no single-abstract-method type, so no lambda becomes one") {
    // Record 349 finding 2: a function literal would compile to no class file of its own and so
    // escape the scan above; with two abstract members it does not compile at all.
    val abstractMethods = classOf[PolicyAcceptance].getMethods.toVector
      .filter(m => Modifier.isAbstract(m.getModifiers))
      .map(_.getName)
      .sorted
    assertResult(Vector("accepts", "setName"))(abstractMethods)
    assertTypeError("val p: PolicyAcceptance = (s: String) => true")
    assertTypeError("val p: PolicyAcceptance = _ => true")
    // Control: the same literal does compile as a plain function.
    assertCompiles("val f: String => Boolean = (s: String) => true")
  }

  test("F-17: no main class other than ResolutionReader names openWith (bytecode)") {
    // The method's name is in the constant pool of every class that calls it. In main bytecode
    // only ResolutionReader$ (the method, and its call from open) and ResolutionReader (the static
    // forwarder) may hold it.
    def holders(root: Path): Vector[String] =
      filesUnder(root)
        .filter(_.toString.endsWith(".class"))
        .filter(p => new String(Files.readAllBytes(p), "ISO-8859-1").contains("openWith"))
        .map(p => root.relativize(p).toString)
        .sorted
    val main = holders(mainClasses)
    assert(main.contains("scholarchain/spark/ResolutionReader$.class"), main)
    assert(
      main.toSet.subsetOf(
        Set(
          "scholarchain/spark/ResolutionReader$.class",
          "scholarchain/spark/ResolutionReader.class"
        )
      ),
      main
    )
    // Control: the test classes that call the seam are found.
    assert(
      holders(testClasses).exists(_.startsWith("scholarchain/spark/ResolutionReaderSpec")),
      holders(testClasses)
    )
  }

  test(
    "F-17: no main class, source or resource names the test-only set, the stand-in or a DRAFT hash"
  ) {
    // Work order 5A-SE-ACC: the live policy's digest is now ACC's, so it is no longer forbidden;
    // the pinned fixture's and every other DRAFT revision's digests are, in lower and upper case.
    val moduleMain = moduleRoot.resolve("src/main")
    val drafts = (DraftSha256 +: DraftPolicyFixture.AllDraftSha256s).distinct
      .map(hex)
      .flatMap(d => Vector(d, d.toUpperCase(java.util.Locale.ROOT)))
    val needles: Vector[String] = Vector(
      "SyntheticResolutionAcceptance",
      "synthetic-policy-stand-in",
      "draft-cf75487f",
      hex(SyntheticResolutionAcceptance.StandInSha256),
      hex(SyntheticResolutionAcceptance.StandInSha256).toUpperCase
    ) ++ drafts
    val scanned = filesUnder(mainClasses) ++ filesUnder(moduleMain)
    assert(scanned.exists(_.toString.endsWith("ResolutionReader.scala")), "main source not found")
    assert(scanned.exists(_.toString.endsWith("ResolutionReader$.class")), "main classes not found")
    scanned.foreach { p =>
      val text = new String(Files.readAllBytes(p), "ISO-8859-1")
      needles.foreach(n => assert(!text.contains(n), p + " holds " + n))
    }
    // The control: the same scan finds the accepted digest, in ResolutionAcceptance.scala alone
    // among main sources and in ResolutionAcceptance$Production$ alone among main classes.
    val acceptedHex = hex(AcceptedSha256)
    val holding = scanned
      .filter(p => new String(Files.readAllBytes(p), "ISO-8859-1").contains(acceptedHex))
      .map(_.getFileName.toString)
      .sorted
    assertResult(Vector("ResolutionAcceptance$Production$.class", "ResolutionAcceptance.scala"))(
      holding
    )
  }

  test("F-17: no configuration file of this module holds the stand-in's digest") {
    val configs =
      (filesUnder(moduleRoot.resolve("src/main")) ++ filesUnder(moduleRoot.resolve("src/test")))
        .filter { p =>
          val n = p.getFileName.toString
          Vector(".conf", ".json", ".properties", ".yaml", ".yml").exists(n.endsWith)
        }
    configs.foreach { p =>
      val text = new String(Files.readAllBytes(p), "ISO-8859-1")
      assert(!text.contains(hex(SyntheticResolutionAcceptance.StandInSha256)), p.toString)
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Namespace compatibility (human order phase-5a/223 item 7; record 236 S-1).

  test("the frozen graph-export prefix list is unchanged and gains no md2: or rqi1:") {
    assertResult(Vector("orcid:", "scr1:", "md1:", "ce1:", "ge1:"))(
      GraphExportReader.NonMentionIdPrefixes
    )
  }

  test("a graph-export work row with an md2: or rqi1: venueId stays valid and mention level") {
    val root = GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2)
    val bytes = Files.readAllBytes(root.resolve("works/year=1973/part-r-00000"))
    val first = new String(bytes, "UTF-8").split("\n")(0)
    val venue = "\"venueId\":\"scv1:483d0a83eae2a4694c985cc2d433302a\""
    assert(first.contains(venue))
    Vector("md2:0065a767fad5e4d53297d3adfab3129d", "rqi1:7a733ad7c5584ad6307b996fd2e51e6e")
      .foreach { id =>
        val row = first.replace(venue, "\"venueId\":\"" + id + "\"")
        GraphExportReader.decodeLine(ExportTable.Works, "1973", row) match {
          case GraphExportReader.WorkRow(_, w) =>
            assertResult(Some(id))(w.venueId.map(_.value))
            assert(GraphExportReader.workIsMentionLevel(w))
          case other => fail(id + ": " + other)
        }
      }
  }
}
