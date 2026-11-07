package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path, StandardOpenOption}

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  AuthorshipRecord,
  GraphExportCanonical,
  MatchOutcome,
  ResearcherId,
  RunId
}
import scholarchain.domain.WireValue._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport.{inproceedings, measure}
import GraphExportAdversarialSupport._

// Criterion 9: the J09 adversarial table of phase-4j 14 B-2.3, as amended by 16 C-1 (the manifest
// tamper rows, here 19 S-6 with 20 E1), 16 C-3, C-4 (layer 3 gives L4_PAIRS_LINES, layer 4 gives
// L5_PAIRS_REDERIVED), C-6, C-7 (the seed case), C-9 and C-10, and the 17 section 2 I1 notes. Work
// order 4J-E-TE-1, item 3.
//
// Expected codes follow 19 S-1 (openGraphExport), S-7 and 14 B-8 with 16 C-3 (J09's order). Every
// construction is written here, independently of hadoop-engineer's module tests. Typed result fields
// are asserted, never detail text. Every refusal is checked with 19 S-8: the recursive listing under
// the runRoot parameter (paths, kinds, sizes, SHA-256) is unchanged, and the J09 run directory is
// absent except in the Occupied case. No construction changes a permission bit (26 section 5).
//
// The Spark column of the 16 C-1 rows is Scala 2.12 code that this Scala 3 tree cannot load; it is
// spark-engineer's GraphExportReaderSpec and is not re-run here.
//
// Owner of any production failure here: hadoop-engineer (J09, its gate) or domain-engineer (core).
class GraphCandidateExportAdversarialSpec extends AnyFunSuite {

  private val Snap = "adv-j09"

  // An honest SYNTHETIC upstream: teams of 3, 2, 1 and 0, so 4 works, 6 mentions and 4 pairs.
  private lazy val honest: DblpAdversarialSupport.Run =
    IdentifierAdversarialSupport.requireSucceeded(
      runDocument(
        "j09e-adv-up",
        Seq(
          inproceedings("adv/j09/team3", Seq("Adv Ann", "Adv Bob", "Adv Cy"), year = Some("2020")),
          inproceedings("adv/j09/team2", Seq("Adv Dee", "Adv Eve"), year = Some("2021")),
          inproceedings("adv/j09/solo", Seq("Adv Fay"), year = Some("2021")),
          inproceedings("adv/j09/none", Seq(), year = Some("2019"))
        ),
        Snap
      )
    )

  private lazy val honestExport: Export = requireSucceeded(runExportOf("j09e-adv-honest", honest))

  private def honestCopy(label: String): Path = copyRun(honest.runDir, label)

  // ---- the refusal harness with 19 S-8 -----------------------------------------------------------

  /** Runs J09 in a fresh root whose runRoot already holds an unrelated file, and asserts a REFUSED
    * result with `code`, `inner` and `identity`, no job, nothing staged or published, the runRoot
    * listing unchanged, the run directory absent (except Occupied) and the upstream unchanged.
    */
  private def refused(
      label: String,
      code: String,
      inner: Option[String] = None,
      identity: Option[String] = None,
      upstreamDir: => Path = honest.runDir,
      upstreamId: => RunId = honest.runId,
      snapshot: String = Snap,
      runRootOf: Path => Path = _.resolve("export-runs"),
      occupied: Boolean = false,
      prepare: Path => Unit = _ => ()
  ): GraphExportRunResult = {
    val root = freshWorkDir(label)
    val runRoot = runRootOf(root)
    Files.createDirectories(runRoot)
    writeText(runRoot.resolve("unrelated.txt"), "kept\n")
    val runId = DblpAdversarialSupport.freshRunId()
    val runDir = runRoot.resolve("snapshot=" + snapshot).resolve("run=" + runId.value)
    prepare(runDir)
    val up = upstreamDir
    val p = exportParams(root, up, upstreamId, snapshot, runId, runRoot = Some(runRoot))
    val before = listing(runRoot)
    val upstreamBefore = listing(up).map(_.filterNot(_.path.contains("hadoop-tmp")))
    val r = GraphExportPipeline.run(p)
    val describe = s"refusal=${r.refusal} inner=${r.innerReason} identity=${r.identity.map(_.wire)}"
    assertResult(RunOutcome.Refused, describe)(r.outcome)
    assertResult(Some(code), describe)(r.refusal)
    assertResult(inner, describe)(r.innerReason)
    assertResult(identity, describe)(r.identity.map(_.wire))
    assert(r.jobs.isEmpty, "a refusal runs no job")
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assertResult(before, "S-8: the runRoot listing is unchanged")(listing(runRoot))
    if (!occupied) assert(!Files.exists(runDir), "S-8: the J09 run directory is absent")
    assertResult(upstreamBefore, "the upstream is unchanged")(
      listing(up).map(_.filterNot(_.path.contains("hadoop-tmp")))
    )
    measure(
      s"4J-E adversarial case=$label expected=$code/${inner.orElse(identity).getOrElse("-")} observed=$describe"
    )
    r
  }

  private def upstreamRefused(label: String, inner: String)(edit: Path => Unit): Unit = {
    val copy = honestCopy(label)
    edit(copy)
    refused(label, "UPSTREAM_REFUSED", inner = Some(inner), upstreamDir = copy)
    ()
  }

  private def countMismatch(label: String, identity: String)(edit: Path => Unit): Unit = {
    val copy = honestCopy(label)
    edit(copy)
    refused(label, "UPSTREAM_COUNT_MISMATCH", identity = Some(identity), upstreamDir = copy)
    ()
  }

  private def pairsPart(runDir: Path): Path = listedParts(runDir, JobNames.Pairs, "pairs").head

  private def outcomeOf(runDir: Path): Path = runDir.resolve(DblpPipeline.RunOutcomeFile)

  private def jsonLines(lines: Vector[String]): Vector[ujson.Value] = lines.map(ujson.read(_))

  // ---- giant teams -------------------------------------------------------------------------------

  private lazy val typesUpstream: DblpAdversarialSupport.Run =
    IdentifierAdversarialSupport.requireSucceeded(
      DblpAdversarialSupport.runBytes(
        "j09e-types",
        Files.readAllBytes(
          repositoryRoot.resolve(
            "tests/adversarial/hadoop/src/test/resources/dblp-types/adversarial-types.synthetic.xml"
          )
        ),
        declarations = Some(
          repositoryRoot.resolve("datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd")
        ),
        snapshot = "adv-j09-types"
      )
    )

  /** The whole-team checks of the giant-team row: pairs = n(n-1)/2 per team and in total, every
    * team row whole, every count of the manifest equal to the lines.
    */
  private def wholeTeams(e: Export, n: Int): Unit = {
    val p = e.published
    val lines = gateLines(p)
    val teams = jsonLines(tableLines(lines, "teams"))
    val pairs = jsonLines(tableLines(lines, "pairs"))
    val authorships = jsonLines(tableLines(lines, "authorships"))
    val giant = teams.find(_("teamSize").num.toInt == n).getOrElse(fail(s"no team of $n"))
    val workId = giant("workId").str
    assertResult(n)(giant("mentionIds").arr.size)
    assertResult(n)(giant("mentionIds").arr.map(_.str).toSet.size)
    val giantPairs = pairs.filter(_("workId").str == workId)
    assertResult(n.toLong * (n - 1) / 2)(giantPairs.size.toLong)
    val ids = giant("mentionIds").arr.map(_.str).toSet
    assert(giantPairs.forall(x => ids(x("mentionIdA").str) && ids(x("mentionIdB").str)))
    assertResult(n)(authorships.count(_("workId").str == workId))
    val derived = teams.map(t => t("teamSize").num.toLong).map(s => s * (s - 1) / 2).sum
    assertResult(derived)(pairs.size.toLong)
    val c = p.manifest.content
    assertResult(pairs.size.toLong)(c.mentionPairEdgeCount)
    assertResult(teams.size.toLong)(c.workNodeCount)
    assertResult(authorships.size.toLong)(c.mentionNodeCount)
    measure(
      s"4J-E adversarial case=giant-team n=$n work=$workId teamPairs=${giantPairs.size} " +
        s"totalPairs=${pairs.size} derived=$derived observed=SUCCEEDED"
    )
  }

  test("giant team: the 101-author work of adversarial-types: SUCCEEDED, whole, untruncated") {
    val e = requireSucceeded(runExportOf("j09e-types-export", typesUpstream))
    wholeTeams(e, 101)
    // The frozen J08 value of dblp-types-adversarial.expected.json: EMITTED_PAIR 5058.
    assertResult(5058L)(e.published.manifest.content.mentionPairEdgeCount)
  }

  test("giant team: n = 300 synthetic: SUCCEEDED with 44,850 pairs and the team row whole") {
    val authors = (1 to 300).map(i => f"Giant Author $i%03d")
    val up = IdentifierAdversarialSupport.requireSucceeded(
      runDocument(
        "j09e-giant300",
        Seq(inproceedings("adv/j09/giant300", authors, year = Some("2022"))),
        "adv-j09-giant"
      )
    )
    val e = requireSucceeded(runExportOf("j09e-giant300-export", up))
    wholeTeams(e, 300)
    assertResult(44850L)(e.published.manifest.content.mentionPairEdgeCount)
  }

  test(
    "giant team: a J09 bound breach is BOUND_EXCEEDED naming MAX_EXPORT_BYTES; nothing published"
  ) {
    val e = runExportOf(
      "j09e-types-bound",
      typesUpstream,
      bounds = testBounds.copy(maxExportBytes = 4096L)
    )
    assertResult(RunOutcome.BoundExceeded, e.describe)(e.outcome)
    assertResult(4)(e.outcome.exitCode)
    assertResult(Some("MAX_EXPORT_BYTES"))(e.result.boundKind.map(_.wire))
    assertResult(GraphExportPipeline.NotStagedState)(e.result.exportRunCompletion)
    assert(!e.result.exportPublished)
    assertResult(Some("NOT_PUBLISHED"))(reason(e.open()))
    val outcome = ujson.read(text(outcomeFile(e.runDir)))
    assertResult("BOUND_EXCEEDED")(outcome("outcome").str)
    assertResult("MAX_EXPORT_BYTES")(outcome("boundKind").str)
    measure(
      s"4J-E adversarial case=bound-breach expected=BOUND_EXCEEDED/MAX_EXPORT_BYTES observed=${e.describe}"
    )
  }

  // ---- Unicode names, missing years, the seed case -----------------------------------------------

  private lazy val expected: ujson.Value = ujson.read(
    text(
      repositoryRoot.resolve(
        "tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json"
      )
    )
  )

  private def expectedInput(name: String): ujson.Value =
    expected("inputs").arr.find(_("name").str == name).get

  private lazy val seedPinned: Pinned = pinned(Seed, alternate = false)

  test("Unicode names: the synthetic input: raw names byte for byte, mentionId as the tool's") {
    val p = syntheticPinned.j09.published
    val lines = gateLines(p)
    val works = tableLines(lines, "works")
    val worksById = jsonLines(works).map(w => w("workId").str -> w).toMap
    val authorshipIds = jsonLines(tableLines(lines, "authorships")).map(_("mentionId").str).toSet
    var checked = 0
    for (w <- expectedInput("SYNTHETIC")("mentionIdsPerWork").arr; m <- w("mentions").arr) {
      val row = worksById(w("workId").str)
      val author = row("authors").arr(m("position").num.toInt)
      val raw = m("rawName").str
      assertResult(raw)(author("rawName").str)
      if (!m("rawNameCodePoints").isNull)
        assertResult(m("rawNameCodePoints").arr.map(_.str).toVector)(
          raw.codePoints().toArray.toVector.map(cp => f"U+$cp%04X")
        )
      assertResult(m("mentionId").str)(author("mentionId").str)
      assert(authorshipIds(m("mentionId").str))
      // The raw name's UTF-8 bytes appear unchanged in the exported line (NFD stays NFD).
      val line = works.find(_.contains("\"workId\":\"" + w("workId").str + "\"")).get
      assert(line.contains("\"rawName\":\"" + raw + "\""), raw)
      checked += 1
    }
    assertResult(21)(checked)
    assert(works.exists(_.contains("Zoë")), "the NFD name is exported decomposed")
    assert(works.exists(_.contains("𝔄rnold")), "U+1D504 is exported as itself")
    measure(s"4J-E adversarial case=unicode-names mentionsChecked=$checked observed=SUCCEEDED")
  }

  private def nullYear(p: GraphExportPublished, workIds: Set[String]): Map[String, Int] = {
    val lines = gateLines(p)
    Tables.map { t =>
      val rows = tableLines(lines, t)
      val ofWorks = rows.filter(l => workIds.exists(id => l.contains("\"workId\":\"" + id + "\"")))
      val inNull = lines.getOrElse((t, "__HIVE_DEFAULT_PARTITION__"), Vector.empty)
      // Every row of those works is in the null partition with "year":null, and only they are.
      assertResult(ofWorks.sorted, t)(inNull.sorted)
      assert(inNull.forall(_.contains("\"year\":null")), t)
      t -> inNull.size
    }.toMap
  }

  test("missing year: w12, w01n, w00n and the seed's work 4: every row in the null partition") {
    val synthetic = nullYear(
      syntheticPinned.j09.published,
      Set(
        "dblp:graph-export/synthetic/w12",
        "dblp:graph-export/synthetic/w01n",
        "dblp:graph-export/synthetic/w00n"
      )
    )
    // 22: works 3, authorships 13, pairs 66; teams follow works.
    assertResult(Map("works" -> 3, "teams" -> 3, "authorships" -> 13, "pairs" -> 66))(synthetic)
    val seed = nullYear(seedPinned.j09.published, Set("dblp:fixture/synthetic/work-0004"))
    assertResult(Map("works" -> 1, "teams" -> 1, "authorships" -> 2, "pairs" -> 1))(seed)
    measure(
      s"4J-E adversarial case=missing-year synthetic=$synthetic seed=$seed observed=SUCCEEDED"
    )
  }

  test("16 C-7 seed: the same asserted ORCID on two works stays two mentions with no pair") {
    val run = seedPinned
    assertResult(Seed.exportRunId)(run.j09.runId)
    val p = run.j09.published
    val lines = gateLines(p)
    // The whole seed export equals the frozen predicted lines (22), partition by partition.
    val frozen = expectedInput("SEED")("tables").arr.toVector.flatMap { t =>
      t("partitions").arr.toVector.map(x =>
        (t("name").str, x("value").str) -> x("lines").arr.map(_.str).toVector
      )
    }.toMap
    assertResult(frozen.keySet)(lines.keySet)
    for (k <- frozen.keySet) assertResult(frozen(k).sorted, k)(lines(k).sorted)
    val c7 = expectedInput("SEED")("c7")
    val works = jsonLines(tableLines(lines, "works"))
    val alpha =
      works.flatMap(w => w("authors").arr.filter(_("rawName").str == "Fixture Author Alpha"))
    val token = "9999-9999-9999-0001"
    val carrying =
      works.flatMap(_("authors").arr).filter(_("sourceAuthorIds").arr.map(_.str).contains(token))
    val ids = carrying.map(_("mentionId").str)
    assertResult(c7("mentionsCarryingToken9999-9999-9999-0001").arr.map(_.str).toVector.sorted)(
      ids.sorted
    )
    assertResult(2)(ids.size)
    assertResult(2)(ids.toSet.size)
    for (m <- c7("mentions").arr) {
      val a = carrying.find(_("mentionId").str == m("mentionId").str).get
      assertResult(m("workId").str)(a("workId").str)
      assertResult(Vector(token))(a("sourceAuthorIds").arr.map(_.str).toVector)
      assertResult("Fixture Author Alpha")(a("rawName").str)
    }
    assert(alpha.size >= 2)
    val pairs = jsonLines(tableLines(lines, "pairs"))
    val between = pairs.count(x => Set(x("mentionIdA").str, x("mentionIdB").str) == ids.toSet)
    assertResult(0)(between)
    assertResult(c7("pairsBetweenThem").num.toInt)(between)
    // No pair crosses works, and no authorship row of those mentions carries a decision.
    val workOf = jsonLines(tableLines(lines, "authorships")).map(a => a("mentionId").str -> a).toMap
    assert(pairs.forall(x => workOf(x("mentionIdA").str)("workId").str == x("workId").str))
    assert(pairs.forall(x => workOf(x("mentionIdB").str)("workId").str == x("workId").str))
    for (id <- ids; k <- Vector("researcherId", "resolution", "confidence"))
      assert(workOf(id)(k).isNull, s"$id $k")
    measure(
      s"4J-E adversarial case=seed-c7 mentions=${ids.mkString(",")} pairsBetween=0 observed=SUCCEEDED"
    )
  }

  // ---- duplicates, layers 1 to 5 -----------------------------------------------------------------

  test(
    "duplicate layer 1: a line appended to the pairs file only: WRONG_SIZE; a byte flip: WRONG_HASH"
  ) {
    upstreamRefused("j09e-dup1-size", "WRONG_SIZE") { copy =>
      val part = pairsPart(copy)
      val first = strictLines(part).head
      Files.write(part, (first + "\n").getBytes("UTF-8"), StandardOpenOption.APPEND)
    }
    upstreamRefused("j09e-dup1-hash", "WRONG_HASH") { copy =>
      val part = pairsPart(copy)
      val bytes = Files.readAllBytes(part)
      val i = new String(bytes, "UTF-8").indexOf("mnt1:") + 5
      bytes(i) = (if (bytes(i) == 'a'.toByte) 'b' else 'a').toByte
      Files.write(part, bytes)
    }
  }

  test("duplicate layer 2: pairs and the J08 job completion rewritten: COMPLETION_MISMATCH") {
    upstreamRefused("j09e-dup2", "COMPLETION_MISMATCH") { copy =>
      val part = pairsPart(copy)
      val first = strictLines(part).head
      Files.write(part, (first + "\n").getBytes("UTF-8"), StandardOpenOption.APPEND)
      val out = copy.resolve(JobNames.Pairs).resolve("output")
      val jc = out.resolve(PublicationLayout.JobCompletionFile)
      val c = JobCompletionCodec.parse(text(jc)).get
      val files = c.files.map { f =>
        val b = Files.readAllBytes(out.resolve(f.path))
        PublishedFile(f.path, b.length.toLong, GraphExportIndependentOracle.sha256(b))
      }
      writeText(jc, JobCompletionCodec.render(c.copy(files = files)))
      // run-completion.json still names the old J08 completion digest.
    }
  }

  private def duplicateChain(copy: Path): Unit =
    IdentifierAdversarialSupport.tamper(copy, JobNames.Pairs, "pairs")(ls => ls :+ ls.head)

  test("duplicate layer 3: a consistent chain, outcome untouched: L4_PAIRS_LINES (16 C-4)") {
    countMismatch("j09e-dup3", "L4_PAIRS_LINES")(duplicateChain)
  }

  test("duplicate layer 4: layer 3 with every pair count raised: L5_PAIRS_REDERIVED (16 C-4)") {
    countMismatch("j09e-dup4", "L5_PAIRS_REDERIVED") { copy =>
      duplicateChain(copy)
      val rc = copy.resolve(PublicationLayout.RunCompletionFile)
      val c = RunCompletionCodec.parse(text(rc)).get
      assertResult(4L)(c.emittedPairs)
      writeText(rc, RunCompletionCodec.render(c.copy(pairBudget = 5L, emittedPairs = 5L)))
      editJson(outcomeOf(copy)) { o =>
        assertResult(4L)(counterOf(o, JobNames.Pairs, "ScholarChainIngest", "EMITTED_PAIR"))
        setAt(
          setCounter(o, JobNames.Pairs, "ScholarChainIngest", "EMITTED_PAIR", 5L),
          List("pairBudget"),
          number(5L)
        )
      }
    }
  }

  test("duplicate layer 5: the outcome's J08 DUPLICATE set to 1: UPSTREAM_DUPLICATE_PAIRS") {
    val copy = honestCopy("j09e-dup5")
    editJson(outcomeOf(copy))(o =>
      setCounter(o, JobNames.Pairs, "ScholarChainIngest", "DUPLICATE", 1L)
    )
    refused("j09e-dup5", "UPSTREAM_DUPLICATE_PAIRS", upstreamDir = copy)
  }

  test("tampered upstream counts: the outcome's J01 PUBLISHED_WORKS + 1: C4_TEAMS_WORKS (17 I1)") {
    countMismatch("j09e-c4", "C4_TEAMS_WORKS") { copy =>
      editJson(outcomeOf(copy)) { o =>
        val n = counterOf(o, JobNames.Extract, "ScholarChainDblp", "PUBLISHED_WORKS")
        assertResult(4L)(n)
        setCounter(o, JobNames.Extract, "ScholarChainDblp", "PUBLISHED_WORKS", n + 1L)
      }
    }
  }

  // ---- the export manifest: 16 C-1 rows as settled by 19 S-6 and 20 E1 -------------------------

  private def exportCopy(label: String): Path = copyRun(honestExport.runDir, label)

  private def gateOn(copy: Path): Option[String] =
    reason(openGraphExport(copy, honestExport.runId, Snap))

  private def raiseCounts(m: scholarchain.domain.WireValue): scholarchain.domain.WireValue = {
    val pairsTable = editTable(m, "pairs") { t =>
      val rows = longAt(t, List("rowCount"))
      val parts = getAt(t, List("partitions")) match {
        case WArray(items) =>
          WArray(
            items.updated(
              0,
              setAt(items(0), List("rowCount"), number(longAt(items(0), List("rowCount")) + 1L))
            )
          )
        case other => fail("no partitions: " + other)
      }
      setAt(setAt(t, List("rowCount"), number(rows + 1L)), List("partitions"), parts)
    }
    setAt(
      pairsTable,
      List("content", "mentionPairEdgeCount"),
      number(longAt(m, List("content", "mentionPairEdgeCount")) + 1L)
    )
  }

  private val OtherSha =
    GraphExportIndependentOracle.sha256("another valid value".getBytes("UTF-8"))

  test("S-6 row 1: a valid counts edit, the outcome untouched: EXPORT_MANIFEST_MISMATCH") {
    assertResult(None)(gateOn(exportCopy("j09e-s6-control")))
    val copy = exportCopy("j09e-s6-row1")
    rewriteManifest(copy, rebind = false)(raiseCounts)
    assertResult(Some("EXPORT_MANIFEST_MISMATCH"))(gateOn(copy))
  }

  test(
    "S-6 row 2: pairs rowCount, a pairs partition and mentionPairEdgeCount + 1, rebound: EXPORT_COUNT_MISMATCH"
  ) {
    val copy = exportCopy("j09e-s6-row2")
    rewriteManifest(copy, rebind = true)(raiseCounts)
    assertResult(Some("EXPORT_COUNT_MISMATCH"))(gateOn(copy))
  }

  test("S-6 row 3: one files[].sha256 set to another valid value, rebound: EXPORT_FILE_MISMATCH") {
    val copy = exportCopy("j09e-s6-row3")
    rewriteManifest(copy, rebind = true)(m =>
      editFiles(m)(fs => fs.updated(0, setAt(fs(0), List("sha256"), WString(OtherSha))))
    )
    assertResult(Some("EXPORT_FILE_MISMATCH"))(gateOn(copy))
  }

  test(
    "S-6 row 4: a non-empty table's maskedDigest set to another valid value, rebound: EXPORT_DIGEST_MISMATCH"
  ) {
    val copy = exportCopy("j09e-s6-row4")
    rewriteManifest(copy, rebind = true)(m =>
      editTable(m, "works")(t => setAt(t, List("maskedDigest"), WString(OtherSha)))
    )
    assertResult(Some("EXPORT_DIGEST_MISMATCH"))(gateOn(copy))
  }

  // ---- F-1 (4J-F-TE-1): G3 refuses a malformed manifest before G4 touches the outcome -----------
  //
  // The 4J-E test below rebinds the outcome, so a gate that ran G4 and G5 first would also end at
  // EXPORT_MANIFEST_MALFORMED: the code alone cannot tell the orders apart. Two kinds of evidence do:
  //   (a) with rebind = false the outcome names the OLD manifest SHA-256, so a gate that checked G5
  //       before G3 would return EXPORT_MANIFEST_MISMATCH, not EXPORT_MANIFEST_MALFORMED;
  //   (b) the gate is called through AccessRecordingFileSystem, and no call of any kind may name
  //       run-outcome.json when the result is EXPORT_MANIFEST_MALFORMED.
  // (c) Each assertion is shown to fail against `outcomeFirst`, a test-local evaluation in the wrong
  //     order, and the recorder is shown to see run-outcome.json when the gate does reach G4.

  private val OutcomeName = "run-outcome.json"

  private def breakValidator(m: scholarchain.domain.WireValue): scholarchain.domain.WireValue =
    editTable(m, "pairs")(t => setAt(t, List("rowCount"), number(longAt(t, List("rowCount")) + 1L)))

  /** F-1 (a): the refusal code. */
  private def requireMalformed(result: Option[String]): Unit =
    assertResult(Some("EXPORT_MANIFEST_MALFORMED"), "F-1 (a): the code")(result)

  /** F-1 (b): the manifest was read through the recorder, and no call named run-outcome.json. */
  private def requireOutcomeUntouched(copy: Path, log: Vector[Access]): Unit = {
    val manifest = recordedPath(manifestFile(copy))
    assert(
      log.exists(a => a.op == "open" && a.path == manifest),
      "F-1 (b): the recorder must see the manifest read: " + log
    )
    assertResult(Vector.empty[Access], "F-1 (b): run-outcome.json was accessed")(
      log.filter(_.name == OutcomeName)
    )
  }

  private def readAll(fs: org.apache.hadoop.fs.FileSystem, file: Path): Array[Byte] = {
    val stream = fs.open(DblpAdversarialSupport.hadoopPath(file))
    try stream.readAllBytes()
    finally stream.close()
  }

  /** A deliberately WRONG-ORDER evaluation, used only to show that the F-1 assertions catch one. It
    * is not the gate. It opens run-outcome.json first (G4) and takes the SHA-256 it names, then
    * reads the manifest. When `g5BeforeG3`, it compares that SHA-256 with the manifest bytes (G5)
    * before decoding them (G3); otherwise it decodes first, so it returns the same code as the gate
    * while still having read the outcome first.
    */
  private def outcomeFirst(
      fs: org.apache.hadoop.fs.FileSystem,
      runDir: Path,
      g5BeforeG3: Boolean
  ): Option[String] = {
    val outcome = outcomeFile(runDir)
    val manifest = manifestFile(runDir)
    if (!fs.exists(DblpAdversarialSupport.hadoopPath(outcome))) Some("EXPORT_NOT_COMMITTED")
    else
      getAt(
        tree(new String(readAll(fs, outcome), "UTF-8")),
        List("exportManifestSha256")
      ) match {
        case WString(named) =>
          if (!fs.exists(DblpAdversarialSupport.hadoopPath(manifest))) Some("NOT_PUBLISHED")
          else {
            val bytes = readAll(fs, manifest)
            val sha = GraphExportIndependentOracle.sha256(bytes)
            val decodes =
              scholarchain.domain.GraphExportManifest.read(new String(bytes, "UTF-8")).isRight
            if (g5BeforeG3 && sha != named) Some("EXPORT_MANIFEST_MISMATCH")
            else if (!decodes) Some("EXPORT_MANIFEST_MALFORMED")
            else if (sha != named) Some("EXPORT_MANIFEST_MISMATCH")
            else None
          }
        case _ => Some("EXPORT_NOT_COMMITTED")
      }
  }

  private def wrongOrder(copy: Path, g5BeforeG3: Boolean): (Option[String], Vector[Access]) = {
    val fs = recordingFs()
    val r = outcomeFirst(fs, copy, g5BeforeG3)
    (r, fs.accesses)
  }

  private def failsWith(what: String)(body: => Unit): Unit = {
    intercept[org.scalatest.exceptions.TestFailedException](body)
    measure("4J-F F-1 wrong-order " + what + " rejected=true")
  }

  test(
    "an edit that breaks the validator is EXPORT_MANIFEST_MALFORMED, before the outcome is read"
  ) {
    val copy = exportCopy("j09e-malformed")
    rewriteManifest(copy, rebind = true, mustStayValid = false)(breakValidator)
    assertResult(Some("EXPORT_MANIFEST_MALFORMED"))(gateOn(copy))
    // 4J-F F-1 (b): the code alone does not show the order here (the outcome is rebound), so the
    // recorded calls must show it.
    val (r, log) = openGraphExportRecorded(copy, honestExport.runId, Snap)
    requireMalformed(reason(r))
    requireOutcomeUntouched(copy, log)
    // (c) A gate that read the outcome first returns the SAME code on this construction, in either
    // order of G3 and G5, so only (b) rejects it.
    for (g5First <- Seq(true, false)) {
      val (w, wlog) = wrongOrder(copy, g5First)
      requireMalformed(w)
      assert(wlog.exists(_.name == OutcomeName), "the stub read the outcome")
      failsWith(s"rebind=true g5BeforeG3=$g5First code=${w.get} check=(b)")(
        requireOutcomeUntouched(copy, wlog)
      )
    }
    measure(
      s"4J-F F-1 rebind=true gate=${reason(r).get} calls=${log.size} " +
        s"outcomeCalls=${log.count(_.name == OutcomeName)}"
    )
  }

  test(
    "F-1: malformed manifest, outcome NOT rebound: EXPORT_MANIFEST_MALFORMED, run-outcome.json never accessed"
  ) {
    val copy = exportCopy("j09e-malformed-unbound")
    val oldSha =
      GraphExportIndependentOracle.sha256(java.nio.file.Files.readAllBytes(manifestFile(copy)))
    val outcomeBefore = text(outcomeFile(copy))
    val after = rewriteManifest(copy, rebind = false, mustStayValid = false)(breakValidator)
    // The construction: the manifest no longer decodes, and the untouched outcome names the OLD
    // manifest SHA-256, so G5 would refuse it with EXPORT_MANIFEST_MISMATCH.
    assert(scholarchain.domain.GraphExportManifest.read(after).isLeft, "the manifest is malformed")
    val newSha = GraphExportIndependentOracle.sha256(GraphExportIndependentOracle.utf8(after))
    assert(oldSha != newSha)
    assertResult(outcomeBefore, "the outcome is untouched")(text(outcomeFile(copy)))
    assertResult(WString(oldSha))(getAt(tree(outcomeBefore), List("exportManifestSha256")))
    // (a) and (b) on the gate.
    assertResult(Some("EXPORT_MANIFEST_MALFORMED"))(gateOn(copy))
    val (r, log) = openGraphExportRecorded(copy, honestExport.runId, Snap)
    requireMalformed(reason(r))
    requireOutcomeUntouched(copy, log)
    // (c) The wrong order fails the test. G5 before G3: another code, and the outcome was read.
    val (w1, log1) = wrongOrder(copy, g5BeforeG3 = true)
    assertResult(Some("EXPORT_MANIFEST_MISMATCH"))(w1)
    failsWith("rebind=false g5BeforeG3=true code=EXPORT_MANIFEST_MISMATCH check=(a)")(
      requireMalformed(w1)
    )
    failsWith("rebind=false g5BeforeG3=true check=(b)")(requireOutcomeUntouched(copy, log1))
    // Outcome read first, G3 before G5: the same code, so only (b) rejects it.
    val (w2, log2) = wrongOrder(copy, g5BeforeG3 = false)
    requireMalformed(w2)
    failsWith("rebind=false g5BeforeG3=false code=EXPORT_MANIFEST_MALFORMED check=(b)")(
      requireOutcomeUntouched(copy, log2)
    )
    measure(
      s"4J-F F-1 rebind=false gate=${reason(r).get} calls=${log.size} " +
        s"outcomeCalls=${log.count(_.name == OutcomeName)} wrongOrderG5First=${w1.get} " +
        s"wrongOrderG3First=${w2.get} ops=${log.map(a => a.op + ":" + a.name).mkString("[", ",", "]")}"
    )
  }

  test("F-1 positive controls: the recorder sees run-outcome.json when the gate reaches G4") {
    // A valid manifest: the gate passes G3, reads the outcome (G4) after the manifest, and accepts.
    val honestCopyOfExport = exportCopy("j09e-recorder-honest")
    val (ok, okLog) = openGraphExportRecorded(honestCopyOfExport, honestExport.runId, Snap)
    assert(ok.isRight, ok)
    val outcomePath = recordedPath(outcomeFile(honestCopyOfExport))
    val manifestPath = recordedPath(manifestFile(honestCopyOfExport))
    assert(outcomePath.endsWith("/" + OutcomeName))
    assert(okLog.exists(a => a.op == "open" && a.path == outcomePath), okLog)
    val firstManifestRead = okLog.indexWhere(a => a.op == "open" && a.path == manifestPath)
    val firstOutcomeCall = okLog.indexWhere(_.name == OutcomeName)
    assert(firstManifestRead >= 0 && firstOutcomeCall > firstManifestRead, okLog)
    // So requireOutcomeUntouched rejects an honest pass, which did reach G4.
    failsWith("positive-control honest check=(b)")(
      requireOutcomeUntouched(honestCopyOfExport, okLog)
    )
    // The stub, on an honest export, is a working evaluation: it accepts.
    assertResult(None)(wrongOrder(honestCopyOfExport, g5BeforeG3 = true)._1)
    // A VALID edit, not rebound: G3 passes, G4 reads the outcome, G5 refuses.
    val unbound = exportCopy("j09e-recorder-g5")
    rewriteManifest(unbound, rebind = false)(raiseCounts)
    val (g5, g5Log) = openGraphExportRecorded(unbound, honestExport.runId, Snap)
    assertResult(Some("EXPORT_MANIFEST_MISMATCH"))(reason(g5))
    assert(g5Log.exists(a => a.op == "open" && a.path == recordedPath(outcomeFile(unbound))), g5Log)
    measure(
      s"4J-F F-1 positive-control honest=accepted honestOutcomeCalls=${okLog.count(_.name == OutcomeName)} " +
        s"manifestReadAt=$firstManifestRead firstOutcomeCallAt=$firstOutcomeCall " +
        s"validUnbound=${reason(g5).get} validUnboundOutcomeCalls=${g5Log.count(_.name == OutcomeName)}"
    )
  }

  private def listedSum(copy: Path): Long =
    GraphExportLimits
      .listedBytes(
        scholarchain.domain.GraphExportManifest
          .read(text(manifestFile(copy)))
          .toOption
          .get
          .run
          .files
          .map(_.bytes)
      )
      .getOrElse(-1L)

  /** Sets one file's listed bytes so the listed sum is `total`. */
  private def sumTo(total: Long)(m: scholarchain.domain.WireValue): scholarchain.domain.WireValue =
    editFiles(m) { fs =>
      val others = fs.drop(1).map(f => longAt(f, List("bytes"))).sum
      fs.updated(0, setAt(fs(0), List("bytes"), number(total - others)))
    }

  test("19 S-6 / 20 E1: a listed sum of 67,108,865 is EXPORT_LIMIT_EXCEEDED") {
    val copy = exportCopy("j09e-limit-above")
    rewriteManifest(copy, rebind = true)(sumTo(67108865L))
    assertResult(67108865L)(listedSum(copy))
    assertResult(Some("EXPORT_LIMIT_EXCEEDED"))(gateOn(copy))
  }

  test("19 S-6 / 20 E1: exactly 67,108,864 passes G6 and fails at G8: EXPORT_FILE_MISMATCH") {
    val copy = exportCopy("j09e-limit-equal")
    rewriteManifest(copy, rebind = true)(sumTo(67108864L))
    assertResult(67108864L)(listedSum(copy))
    assertResult(Some("EXPORT_FILE_MISMATCH"))(gateOn(copy))
  }

  private val TwoTo53: Long = 1L << 53

  test(
    "20 E1: 1,024 x 2^53 overflows the gate's sum: EXPORT_LIMIT_EXCEEDED by the exception path"
  ) {
    // The summation step on its own: the addExact path, not the comparison.
    assertResult(None)(GraphExportLimits.listedBytes(Vector.fill(1024)(TwoTo53)))
    intercept[ArithmeticException](Vector.fill(1024)(TwoTo53).foldLeft(0L)(Math.addExact))
    assert(
      !GraphExportLimits.withinLimit(
        Vector.fill(1024)(TwoTo53),
        GraphExportLimits.MaxListedExportBytes
      )
    )
    // Through a valid manifest: every listed file at 2^53, plus works files up to 1,024 entries.
    val copy = exportCopy("j09e-limit-overflow")
    rewriteManifest(copy, rebind = true) { m =>
      editFiles(m) { fs =>
        val raised = fs.map(f => setAt(f, List("bytes"), number(TwoTo53)))
        val template = raised.find(f => getAt(f, List("table")) == WString("works")).get
        val dir = getAt(template, List("path")) match {
          case WString(p) => p.substring(0, p.lastIndexOf('/') + 1)
          case other      => fail("no path: " + other)
        }
        val used = raised.map(f => getAt(f, List("path"))).toSet
        val extra = Iterator
          .from(0)
          .map(i => WString(dir + f"part-r-$i%05d"))
          .filterNot(used)
          .take(1024 - raised.size)
          .map(p => setAt(template, List("path"), p))
          .toVector
        raised ++ extra
      }
    }
    val files =
      scholarchain.domain.GraphExportManifest.read(text(manifestFile(copy))).toOption.get.run.files
    assertResult(1024)(files.size)
    assert(files.forall(_.bytes == TwoTo53))
    assertResult(None)(GraphExportLimits.listedBytes(files.map(_.bytes)))
    assertResult(Some("EXPORT_LIMIT_EXCEEDED"))(gateOn(copy))
  }

  test("20 E1: two files at 2^53 are a plain above-bound case: EXPORT_LIMIT_EXCEEDED") {
    val copy = exportCopy("j09e-limit-two")
    rewriteManifest(copy, rebind = true)(m =>
      editFiles(m)(fs =>
        fs.take(2).map(f => setAt(f, List("bytes"), number(TwoTo53))) ++ fs.drop(2)
      )
    )
    val sum = listedSum(copy)
    assert(sum > 2 * TwoTo53 - 1L, "the sum is defined: no overflow")
    assertResult(Some("EXPORT_LIMIT_EXCEEDED"))(gateOn(copy))
  }

  // ---- mixed snapshots and evidence classes ------------------------------------------------------

  test("mixed snapshots (a): J09's snapshot is not the upstream's: WRONG_SNAPSHOT (16 C-10 (e))") {
    val copy = honestCopy("j09e-snap-a")
    refused(
      "j09e-snap-a",
      "UPSTREAM_REFUSED",
      Some("WRONG_SNAPSHOT"),
      upstreamDir = copy,
      snapshot = "adv-j09-other"
    )
  }

  test("mixed snapshots (b): J07's job completion names another snapshot, chain consistent") {
    upstreamRefused("j09e-snap-b", "WRONG_SNAPSHOT") { copy =>
      val jc =
        copy.resolve(JobNames.Team).resolve("output").resolve(PublicationLayout.JobCompletionFile)
      val c = JobCompletionCodec.parse(text(jc)).get
      writeText(jc, JobCompletionCodec.render(c.copy(snapshot = "adv-j09-other")))
      rebindJob(copy, JobNames.Team)
    }
  }

  test(
    "mixed snapshots (c): a pairs row's source snapshot or runId rewritten: UPSTREAM_SOURCE_MISMATCH"
  ) {
    val snap = honestCopy("j09e-snap-c")
    IdentifierAdversarialSupport.tamper(snap, JobNames.Pairs, "pairs") { ls =>
      assert(ls.head.contains("\"snapshot\":\"" + Snap + "\""))
      ls.updated(
        0,
        ls.head.replace("\"snapshot\":\"" + Snap + "\"", "\"snapshot\":\"adv-j09-other\"")
      )
    }
    refused("j09e-snap-c", "UPSTREAM_SOURCE_MISMATCH", upstreamDir = snap)
    val run = honestCopy("j09e-run-c")
    val other = DblpAdversarialSupport.freshRunId().value
    IdentifierAdversarialSupport.tamper(run, JobNames.Pairs, "pairs") { ls =>
      ls.updated(0, ls.head.replace(honest.runId.value, other))
    }
    refused("j09e-run-c", "UPSTREAM_SOURCE_MISMATCH", upstreamDir = run)
  }

  test("mixed evidence classes: REAL_API_SAMPLE, unknown or absent: OUTCOME_NOT_SUCCEEDED") {
    for (
      (label, edit) <- Vector[
        (String, scholarchain.domain.WireValue => scholarchain.domain.WireValue)
      ](
        "j09e-class-api" -> (o => setAt(o, List("evidenceClass"), WString("REAL_API_SAMPLE"))),
        "j09e-class-unknown" -> (o => setAt(o, List("evidenceClass"), WString("NOT_A_CLASS"))),
        "j09e-class-absent" -> (o => withoutField(o, "evidenceClass"))
      )
    )
      upstreamRefused(label, "OUTCOME_NOT_SUCCEEDED")(copy => editJson(outcomeOf(copy))(edit))
  }

  test(
    "mixed evidence classes: the run manifest's class is not the outcome's: EVIDENCE_CLASS_MISMATCH"
  ) {
    upstreamRefused("j09e-class-manifest", "EVIDENCE_CLASS_MISMATCH") { copy =>
      editJson(copy.resolve(DblpPipeline.RunManifestFile))(m =>
        setAt(m, List("evidenceClass"), WString("REAL_RESERIALIZED"))
      )
    }
  }

  test(
    "16 C-3 combined fault: a missing J08 part file and class REAL_API_SAMPLE: OUTCOME_NOT_SUCCEEDED"
  ) {
    upstreamRefused("j09e-combined", "OUTCOME_NOT_SUCCEEDED") { copy =>
      val part = pairsPart(copy)
      Files.move(part, copy.getParent.resolve("aside-" + part.getFileName))
      editJson(outcomeOf(copy))(o => setAt(o, List("evidenceClass"), WString("REAL_API_SAMPLE")))
    }
  }

  // ---- paths, nesting, occupancy -----------------------------------------------------------------

  test("unsafe path: a J09 root with a space, a comma or u-umlaut: UNSAFE_RUN_PATH") {
    for (
      (label, dir) <- Vector(
        "j09e-unsafe-space" -> "with space",
        "j09e-unsafe-comma" -> "a,b",
        "j09e-unsafe-umlaut" -> "münchen"
      )
    )
      refused(label, "UNSAFE_RUN_PATH", runRootOf = _.resolve(dir).resolve("runs"))
  }

  test("unsafe path: an upstream with a space, a comma or u-umlaut: UNSAFE_RUN_PATH") {
    for (
      (label, dir) <- Vector(
        "j09e-unsafe-up-space" -> "with space",
        "j09e-unsafe-up-comma" -> "a,b",
        "j09e-unsafe-up-umlaut" -> "münchen"
      )
    ) {
      val at = copyTree(honest.runDir, freshWorkDir(label).resolve(dir).resolve("run"))
      refused(label, "UNSAFE_RUN_PATH", upstreamDir = at)
    }
  }

  test(
    "nested: the J09 run directory inside the upstream, and the upstream inside it: UPSTREAM_SET_INVALID"
  ) {
    val host = honestCopy("j09e-nest-in")
    refused(
      "j09e-nest-in",
      "UPSTREAM_SET_INVALID",
      upstreamDir = host,
      runRootOf = _ => host.resolve("j09-runs")
    )
    // The reverse: the upstream copied inside the J09 run directory, which therefore exists. Step 3
    // decides before the occupancy check of step 4.
    var inner: Path = null
    refused(
      "j09e-nest-out",
      "UPSTREAM_SET_INVALID",
      upstreamDir = inner,
      occupied = true,
      prepare = dir => { inner = copyTree(honest.runDir, dir.resolve("upstream")); () }
    )
  }

  test(
    "occupied: the J09 run directory exists, empty or not: RUN_DIRECTORY_OCCUPIED, nothing changed"
  ) {
    refused(
      "j09e-occ-empty",
      "RUN_DIRECTORY_OCCUPIED",
      occupied = true,
      prepare = d => { Files.createDirectories(d); () }
    )
    refused(
      "j09e-occ-full",
      "RUN_DIRECTORY_OCCUPIED",
      occupied = true,
      prepare = d => {
        Files.createDirectories(d.resolve("jvm-tmp")); writeText(d.resolve("note"), "x")
      }
    )
  }

  // ---- incomplete, revoked and foreign upstreams -------------------------------------------------

  test("incomplete upstream: J08 failed: MISSING_RUN_COMPLETION") {
    val failing = DblpAdversarialSupport.runBytes(
      "j09e-j08-failed",
      DblpAdversarialSupport.document(
        inproceedings("adv/j09/f", Seq("F One", "F Two"), year = Some("2020"))
      ),
      snapshot = Snap,
      seams = PipelineSeams(
        new HadoopJobControl(_),
        (job: String, j: Job) =>
          if (job == JobNames.Pairs) j.setMapperClass(classOf[ThrowingMapper])
      )
    )
    assert(failing.outcome != RunOutcome.Succeeded, failing.describe)
    assert(failing.report(JobNames.Pairs).exists(_.finalState != "SUCCEEDED"), failing.describe)
    refused(
      "j09e-j08-failed",
      "UPSTREAM_REFUSED",
      Some("MISSING_RUN_COMPLETION"),
      upstreamDir = failing.runDir,
      upstreamId = failing.runId
    )
  }

  test("incomplete upstream: staged but not committed: MISSING_RUN_COMPLETION") {
    upstreamRefused("j09e-staged", "MISSING_RUN_COMPLETION") { copy =>
      rename(
        copy.resolve(PublicationLayout.RunCompletionFile),
        "_" + PublicationLayout.RunCompletionFile + ".tmp"
      )
      ()
    }
  }

  test("incomplete upstream: a listed J08 file missing: MISSING_FILE") {
    upstreamRefused("j09e-missing", "MISSING_FILE") { copy =>
      val part = pairsPart(copy)
      Files.move(part, copy.getParent.resolve("aside-" + part.getFileName))
      ()
    }
  }

  test("revoked upstream: MISSING_RUN_COMPLETION; REVOCATION_FAILED: OUTCOME_NOT_SUCCEEDED") {
    upstreamRefused("j09e-revoked", "MISSING_RUN_COMPLETION") { copy =>
      rename(
        copy.resolve(PublicationLayout.RunCompletionFile),
        "_" + PublicationLayout.RunCompletionFile + ".revoked"
      )
      ()
    }
    upstreamRefused("j09e-revocation-failed", "OUTCOME_NOT_SUCCEEDED") { copy =>
      editJson(outcomeOf(copy)) { o =>
        setAt(
          setAt(setAt(o, List("outcome"), WString("FAILED")), List("exitCode"), number(3L)),
          List("runCompletion"),
          WString("REVOCATION_FAILED")
        )
      }
    }
    upstreamRefused("j09e-revocation-failed-only", "OUTCOME_NOT_SUCCEEDED") { copy =>
      editJson(outcomeOf(copy))(o => setAt(o, List("runCompletion"), WString("REVOCATION_FAILED")))
    }
  }

  private def changedDuring(label: String, seams: Path => GraphExportSeams, inner: String): Unit = {
    val copy = honestCopy(label)
    val e = runExport(label, copy, honest.runId, Snap, seams = seams(copy))
    assertResult(RunOutcome.Failed, e.describe)(e.outcome)
    assertResult(Some("UPSTREAM_CHANGED"), e.describe)(e.result.failureReason.map(_.wire))
    assertResult(Some(inner), e.describe)(e.result.innerReason)
    assertResult(GraphExportPipeline.NotStagedState)(e.result.exportRunCompletion)
    assert(!e.result.exportPublished)
    assertResult(Some("NOT_PUBLISHED"))(reason(e.open()))
    assert(Files.exists(outcomeFile(e.runDir)), "a FAILED run writes its outcome")
    assertResult("FAILED")(ujson.read(text(outcomeFile(e.runDir)))("outcome").str)
    measure(
      s"4J-E adversarial case=$label expected=FAILED/UPSTREAM_CHANGED/$inner observed=${e.describe}"
    )
  }

  test(
    "revoked upstream during J09: at U2 (afterJob) and U3 (beforeStage): FAILED UPSTREAM_CHANGED"
  ) {
    changedDuring(
      "j09e-u2-revoked",
      copy =>
        GraphExportSeams.production.copy(afterJob = (_: Path) => {
          rename(
            copy.resolve(PublicationLayout.RunCompletionFile),
            "_" + PublicationLayout.RunCompletionFile + ".revoked"
          )
          ()
        }),
      "MISSING_RUN_COMPLETION"
    )
    changedDuring(
      "j09e-u3-flipped",
      copy =>
        GraphExportSeams.production.copy(beforeStage = (_: Path) => {
          val part = pairsPart(copy)
          val bytes = Files.readAllBytes(part)
          val i = new String(bytes, "UTF-8").indexOf("mnt1:") + 5
          bytes(i) = (if (bytes(i) == 'a'.toByte) 'b' else 'a').toByte
          Files.write(part, bytes)
          ()
        }),
      "WRONG_HASH"
    )
  }

  test("foreign upstream: a completion naming another run, or another RunId: WRONG_RUN_ID") {
    upstreamRefused("j09e-foreign-completion", "WRONG_RUN_ID") { copy =>
      val rc = copy.resolve(PublicationLayout.RunCompletionFile)
      val c = RunCompletionCodec.parse(text(rc)).get
      writeText(
        rc,
        RunCompletionCodec.render(c.copy(runId = DblpAdversarialSupport.freshRunId().value))
      )
    }
    refused(
      "j09e-foreign-id",
      "UPSTREAM_REFUSED",
      Some("WRONG_RUN_ID"),
      upstreamDir = honestCopy("j09e-foreign-id"),
      upstreamId = DblpAdversarialSupport.freshRunId()
    )
  }

  test(
    "foreign upstream: a non-DBLP run directory holding only a run-manifest.json: MISSING_RUN_COMPLETION"
  ) {
    val dir = Files.createDirectories(freshWorkDir("j09e-non-dblp").resolve("run"))
    Files.copy(
      honest.runDir.resolve(DblpPipeline.RunManifestFile),
      dir.resolve(DblpPipeline.RunManifestFile)
    )
    refused("j09e-non-dblp", "UPSTREAM_REFUSED", Some("MISSING_RUN_COMPLETION"), upstreamDir = dir)
  }

  // ---- consumers before publication (16 C-6) and after a withdrawal ------------------------------

  test("consumer before publication: NOT_PUBLISHED at afterJob, beforeStage, beforeFinalSample") {
    val runId = DblpAdversarialSupport.freshRunId()
    var seen = Vector.empty[(String, Option[String])]
    def probe(at: String): Path => Unit =
      dir => seen = seen :+ (at -> reason(openGraphExport(dir, runId, Snap)))
    val e = runExport(
      "j09e-consumer",
      honest.runDir,
      honest.runId,
      Snap,
      runId,
      seams = GraphExportSeams.production.copy(
        afterJob = probe("afterJob"),
        beforeStage = probe("beforeStage"),
        beforeFinalSample = probe("beforeFinalSample"),
        afterCommit = probe("afterCommit")
      )
    )
    assertResult(RunOutcome.Succeeded, e.describe)(e.outcome)
    assertResult(
      Vector(
        "afterJob" -> Some("NOT_PUBLISHED"),
        "beforeStage" -> Some("NOT_PUBLISHED"),
        "beforeFinalSample" -> Some("NOT_PUBLISHED"),
        "afterCommit" -> Some("EXPORT_NOT_COMMITTED")
      )
    )(seen)
    assert(e.open().isRight)
    measure(s"4J-E adversarial case=consumer-before-publication observed=$seen")
  }

  test("a post-commit failure is withdrawn: REVOKED, and the gate then refuses NOT_PUBLISHED") {
    val e = runExportOf(
      "j09e-withdrawn",
      honest,
      seams = GraphExportSeams.production.copy(afterCommit = (dir: Path) => {
        writeText(
          dir.resolve("GraphCandidateExportJob").resolve("output").resolve("stray.txt"),
          "stray\n"
        )
      })
    )
    assertResult(RunOutcome.Failed, e.describe)(e.outcome)
    assertResult(Some("EXPORT_CHECK_REFUSED"))(e.result.failureReason.map(_.wire))
    assertResult(Some("UNLISTED_FILE"))(e.result.innerReason)
    assertResult(GraphExportPipeline.RevokedState)(e.result.exportRunCompletion)
    assert(!e.result.exportPublished)
    assertResult(Some("NOT_PUBLISHED"))(reason(e.open()))
    assert(Files.exists(e.exportRoot.resolve(GraphExportLayout.RevokedManifestFile)))
    measure(
      s"4J-E adversarial case=post-commit-withdrawal expected=REVOKED/NOT_PUBLISHED observed=${e.describe}"
    )
  }

  // ---- controls ----------------------------------------------------------------------------------

  private def empty(p: GraphExportPublished, table: String): Unit = {
    val t = p.manifest.content.table(exportTable(table))
    assertResult((0L, 0, GraphExportCanonical.EmptyContentDigest), table)(
      (t.rowCount, t.partitions.size, t.maskedDigest)
    )
    assertResult(GraphExportCanonical.EmptyContentDigest)(
      GraphExportIndependentOracle.digest(table, Vector.empty)
    )
    assert(p.manifest.run.files.forall(_.table.wire != table))
  }

  test(
    "controls: zero pairs: SUCCEEDED, an empty pairs table, the empty digest, absent counters as 0"
  ) {
    val up = IdentifierAdversarialSupport.requireSucceeded(
      runDocument(
        "j09e-zero-pairs",
        Seq(
          inproceedings("adv/j09/z1", Seq("Zed Solo"), year = Some("2020")),
          inproceedings("adv/j09/z2", Seq(), year = None)
        ),
        "adv-j09-zero"
      )
    )
    val outcome = tree(text(outcomeOf(up.runDir)))
    val e = requireSucceeded(runExportOf("j09e-zero-pairs-export", up))
    val p = e.published
    empty(p, "pairs")
    assertResult((2L, 1L, 0L))(
      (
        p.manifest.content.workNodeCount,
        p.manifest.content.mentionNodeCount,
        p.manifest.content.mentionPairEdgeCount
      )
    )
    measure(
      s"4J-E adversarial case=control-zero-pairs EMITTED_PAIR=${counterOf(outcome, JobNames.Pairs, "ScholarChainIngest", "EMITTED_PAIR")} " +
        s"EMITTED_PAIRpresent=${getAt(outcome, List("jobs")).toString.contains("EMITTED_PAIR")} " +
        s"observed=SUCCEEDED pairsDigest=${GraphExportCanonical.EmptyContentDigest}"
    )
  }

  test("controls: zero works (every record rejected): SUCCEEDED, four empty tables, no files") {
    val up = IdentifierAdversarialSupport.requireSucceeded(
      runDocument(
        "j09e-zero-works",
        Seq(
          "<inproceedings key=\"adv/j09/untitled\"><author>No Title</author><year>2020</year></inproceedings>"
        ),
        "adv-j09-none"
      )
    )
    assertResult(0L)(up.extract(DblpCounters.PublishedWorks))
    val e = requireSucceeded(runExportOf("j09e-zero-works-export", up))
    val p = e.published
    for (t <- Tables) empty(p, t)
    assert(p.manifest.run.files.isEmpty)
    for (t <- Tables) assert(!Files.exists(e.exportRoot.resolve(t)), t)
    measure("4J-E adversarial case=control-zero-works observed=SUCCEEDED tables=empty files=0")
  }

  // ---- 17 section 2 I1: the Spark grep backstop additions ----------------------------------------

  test("17 I1: runJob and takeAsList do not appear in modules/spark/src/main") {
    val main = repositoryRoot.resolve("modules/spark/src/main")
    val sources = VanishTolerance
      .walkTolerant(main, VanishTolerance.vanishableRootOf(main))
      .files
      .filter(_.toString.endsWith(".scala"))
    assert(sources.nonEmpty)
    val pattern = "\\.(runJob|takeAsList)\\b".r
    val hits = sources.flatMap(f =>
      text(f).linesIterator.zipWithIndex.collect {
        case (l, i) if pattern.findFirstIn(l).isDefined => s"$f:${i + 1}"
      }
    )
    assertResult(Vector.empty[String])(hits)
  }

  // ---- 4J-F2 LOW-1 (work order 4J-F2-TE-1): the J09 reducer's mention-level guard ----------------
  //
  // GraphExportJob.scala:315-316 fails a work whose authorship row carries a researcherId, a
  // resolution or a confidence (12 section 5, reducer row; 12 section 3.3; criterion 4). Every
  // honest upstream row is null in all three fields, so no earlier test reached that branch.
  //
  // Construction. One authorship row of the honest upstream (dblp:adv/j09/team3, position 1) is
  // rebuilt through AuthorshipRecord.create, so it is a VALID authorship-v1 record in canonical
  // encoding, and IdentifierAdversarialSupport.tamper re-chains the J07 job completion and the run
  // completion. Its position, mention ID and year stay the team's, so every earlier
  // GraphExportWorkScope check passes and only the guard can fire. The DBLP gates are called
  // directly as well, and must accept the copy.
  //
  // The codec (SourceRecords.scala:647-658) allows a resolution alone when it is not ACCEPTED, a
  // resolution with a confidence, and ACCEPTED with a researcherId. It forbids a researcherId
  // without ACCEPTED (:653-657) and a confidence without a resolution (:658), so a row with only
  // one of those two fields is not authorship-v1 and cannot reach the reducer: the last test shows
  // the prescan refusing it first, UPSTREAM_DECODE_FAILED.
  //
  // Unlike the rest of this spec, these cases also assert detail text, as order 35 item 2 requires:
  // EXPORT_ROW_MISMATCH is the code of every GraphExportWorkScope check, so only the detail names
  // this guard.
  //
  // Owner of a failure here: hadoop-engineer (the J09 reducer and driver).

  private val MentionLevelDetail = "an authorship carries a researcherId, resolution or confidence"
  private val TargetWorkId = "dblp:adv/j09/team3"
  private val TargetPosition = 1

  private def researcher(value: String): ResearcherId =
    ResearcherId.parse(value).fold(e => fail(e.mkString), identity)

  private val Scr1 = researcher("scr1:" + "0" * 31 + "1")
  private val OrcidResearcher = researcher("orcid:0000-0002-1825-0097")

  private def authorshipsOf(lines: Vector[String]): Vector[AuthorshipRecord] =
    lines.map(l => AuthorshipRecord.read(l).fold(e => fail(e.mkString), identity))

  private def targetIndex(rows: Vector[AuthorshipRecord]): Int = {
    val i = rows.indexWhere(a => a.workId.value == TargetWorkId && a.position == TargetPosition)
    assert(i >= 0, "the target authorship exists")
    i
  }

  /** A re-chained copy of the honest upstream whose target authorship is rebuilt with the given
    * fields through `AuthorshipRecord.create`. Returns the copy and the rewritten line.
    */
  private def withAuthorship(
      label: String,
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      confidence: Option[Double]
  ): (Path, String) = {
    val copy = honestCopy(label)
    var rewritten: Option[String] = None
    IdentifierAdversarialSupport.tamper(copy, JobNames.Team, TeamOutputs.Authorships.directory) {
      lines =>
        val rows = authorshipsOf(lines)
        assertResult(6)(rows.size)
        assert(
          rows.forall(a => a.researcherId.isEmpty && a.resolution.isEmpty && a.confidence.isEmpty),
          "every honest row is null in all three fields"
        )
        val i = targetIndex(rows)
        val a = rows(i)
        val rebuilt = AuthorshipRecord
          .create(
            a.workId,
            a.mentionId,
            a.position,
            a.year,
            researcherId,
            resolution,
            confidence,
            a.provenance
          )
          .fold(e => fail("not a valid authorship-v1: " + e.mkString), identity)
        val line = AuthorshipRecord.write(rebuilt)
        // The canonical round trip the J09 prescan and mapper require.
        assertResult(Right(rebuilt))(AuthorshipRecord.read(line))
        assertResult((researcherId, resolution, confidence))(
          (rebuilt.researcherId, rebuilt.resolution, rebuilt.confidence)
        )
        rewritten = Some(line)
        lines.updated(i, line)
    }
    (copy, rewritten.get)
  }

  /** The DBLP gates accept the re-chained copy: the pairs gate (run completion and its job
    * completions) and the J07 output that holds the authorships.
    */
  private def upstreamAccepted(copy: Path): Unit = {
    val fs = DblpAdversarialSupport.localFs
    val pairs =
      PublicationGate.openPairs(fs, DblpAdversarialSupport.hadoopPath(copy), honest.runId, Snap)
    assert(pairs.isRight, pairs)
    val teamOutput = copy.resolve(JobNames.Team).resolve(PublicationLayout.OutputDirName)
    val team = PublicationGate.open(
      fs,
      DblpAdversarialSupport.hadoopPath(teamOutput),
      JobNames.Team,
      honest.runId,
      Snap
    )
    assert(team.isRight, team)
  }

  private def upstreamListing(copy: Path) =
    listing(copy).map(_.filterNot(_.path.contains("hadoop-tmp")))

  /** Runs J09 over a copy whose target row sets the given fields, and asserts FAILED
    * EXPORT_ROW_MISMATCH from the reducer guard, with the upstream checks passed and nothing
    * published.
    */
  private def mentionLevelFailed(
      label: String,
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      confidence: Option[Double]
  ): Unit = {
    val (copy, line) = withAuthorship(label, researcherId, resolution, confidence)
    upstreamAccepted(copy)
    val upstreamBefore = upstreamListing(copy)
    val e = runExport(label + "-export", copy, honest.runId, Snap)
    val r = e.result
    // The upstream checks passed: not REFUSED, no inner or count-identity reason, the run directory
    // and its run manifest exist (written after U1, the identities and the prescan), and the one
    // J09 job was submitted and did not succeed.
    assertResult(RunOutcome.Failed, e.describe)(e.outcome)
    assertResult(None, e.describe)(r.refusal)
    assertResult(None, e.describe)(r.innerReason)
    assertResult(None, e.describe)(r.identity)
    assert(Files.isRegularFile(e.runDir.resolve(GraphExportPipeline.RunManifestFile)), e.describe)
    assertResult(Vector(GraphExportJobNames.Export), e.describe)(r.jobs.map(_.job))
    assert(r.jobs.head.finalState != "SUCCEEDED", e.describe)
    // The reducer guard, not a decode or source check of the prescan or the mapper.
    assertResult(Some("EXPORT_ROW_MISMATCH"), e.describe)(r.failureReason.map(_.wire))
    val detail = "work " + TargetWorkId + ": " + MentionLevelDetail
    assert(r.detail.contains(detail), e.describe)
    // Nothing staged, committed or published.
    assertResult(GraphExportPipeline.NotStagedState, e.describe)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assertResult(None)(r.exportManifestSha256)
    assert(!Files.exists(manifestFile(e.runDir)), "no graph-export-manifest.json")
    assertResult(Some("NOT_PUBLISHED"))(reason(e.open()))
    val outcome = ujson.read(text(outcomeFile(e.runDir)))
    assertResult("FAILED")(outcome("outcome").str)
    assertResult("EXPORT_ROW_MISMATCH")(outcome("failureReason").str)
    assert(outcome("detail").str.contains(detail), outcome("detail").str)
    assertResult(upstreamBefore, "the upstream is unchanged")(upstreamListing(copy))
    val counters = r.jobs.head.counters.getOrElse(GraphExportCounters.ExportGroup, Map.empty)
    measure(
      s"4J-F2 LOW-1 case=$label researcherId=${researcherId.map(_.value)} " +
        s"resolution=${resolution.map(_.wire)} confidence=$confidence line=$line " +
        s"jobState=${r.jobs.head.finalState} exportCounters=$counters observed=${e.describe}"
    )
  }

  test("4J-F2 LOW-1 (A): resolution UNRESOLVED alone: FAILED EXPORT_ROW_MISMATCH at the reducer") {
    mentionLevelFailed("j09f2-ml-unresolved", None, Some(MatchOutcome.Unresolved), None)
  }

  test("4J-F2 LOW-1 (A): resolution REJECTED or CONFLICT alone: FAILED EXPORT_ROW_MISMATCH") {
    mentionLevelFailed("j09f2-ml-rejected", None, Some(MatchOutcome.Rejected), None)
    mentionLevelFailed("j09f2-ml-conflict", None, Some(MatchOutcome.Conflict), None)
  }

  test("4J-F2 LOW-1 (B): resolution with confidence 0.0: FAILED EXPORT_ROW_MISMATCH") {
    mentionLevelFailed("j09f2-ml-confidence", None, Some(MatchOutcome.Unresolved), Some(0.0))
  }

  test("4J-F2 LOW-1 (C): ACCEPTED with a scr1 researcherId: FAILED EXPORT_ROW_MISMATCH") {
    mentionLevelFailed("j09f2-ml-accepted", Some(Scr1), Some(MatchOutcome.Accepted), None)
  }

  test("4J-F2 LOW-1 (C): ACCEPTED, an ORCID researcherId and confidence 1.0: FAILED") {
    mentionLevelFailed(
      "j09f2-ml-accepted-all",
      Some(OrcidResearcher),
      Some(MatchOutcome.Accepted),
      Some(1.0)
    )
  }

  test("4J-F2 LOW-1 control: the same rewrite and re-chain with all three fields null: SUCCEEDED") {
    val (copy, line) = withAuthorship("j09f2-ml-control", None, None, None)
    upstreamAccepted(copy)
    val e = requireSucceeded(runExport("j09f2-ml-control-export", copy, honest.runId, Snap))
    val p = e.published
    val authorships = tableLines(gateLines(p), "authorships")
    assertResult(6)(authorships.size)
    assert(authorships.contains(line), "the rewritten row is exported as written")
    assert(
      authorshipsOf(authorships).forall(a =>
        a.researcherId.isEmpty && a.resolution.isEmpty && a.confidence.isEmpty
      )
    )
    val honestCompletion = honest.runDir
      .resolve(JobNames.Team)
      .resolve(PublicationLayout.OutputDirName)
      .resolve(PublicationLayout.JobCompletionFile)
    val copyCompletion = copy
      .resolve(JobNames.Team)
      .resolve(PublicationLayout.OutputDirName)
      .resolve(PublicationLayout.JobCompletionFile)
    measure(
      s"4J-F2 LOW-1 case=control line=$line observed=${e.describe} " +
        s"j07CompletionRewritten=${text(honestCompletion) != text(copyCompletion)}"
    )
  }

  test(
    "4J-F2 LOW-1 reachability: researcherId alone or confidence alone is not authorship-v1: UPSTREAM_DECODE_FAILED"
  ) {
    val a =
      authorshipsOf(listedParts(honest.runDir, JobNames.Team, "authorships").flatMap(strictLines))
    val t = a(targetIndex(a))
    def create(r: Option[ResearcherId], s: Option[MatchOutcome], c: Option[Double]) =
      AuthorshipRecord.create(t.workId, t.mentionId, t.position, t.year, r, s, c, t.provenance)
    // SourceRecords.scala:653-657: a researcherId needs ACCEPTED; :658: a confidence needs a resolution.
    assert(create(Some(Scr1), None, None).isLeft)
    assert(create(Some(Scr1), Some(MatchOutcome.Unresolved), None).isLeft)
    assert(create(None, None, Some(0.5)).isLeft)
    // ACCEPTED needs a researcherId (:648-652).
    assert(create(None, Some(MatchOutcome.Accepted), None).isLeft)
    // Hand-written lines with only one of those fields are refused before any job.
    for (
      (label, from, to) <- Vector(
        (
          "j09f2-ml-researcher-only",
          "\"researcherId\":null",
          "\"researcherId\":\"" + Scr1.value + "\""
        ),
        ("j09f2-ml-confidence-only", "\"confidence\":null", "\"confidence\":0.5")
      )
    ) {
      val copy = honestCopy(label)
      IdentifierAdversarialSupport.tamper(copy, JobNames.Team, TeamOutputs.Authorships.directory) {
        lines =>
          val i = targetIndex(authorshipsOf(lines))
          assert(lines(i).contains(from), lines(i))
          lines.updated(i, lines(i).replace(from, to))
      }
      refused(label, "UPSTREAM_DECODE_FAILED", upstreamDir = copy)
    }
  }
}
