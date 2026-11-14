package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardCopyOption}

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Phase 11 slice P1, work order P11-P1-T1: requirement IDs P11-B01, P11-B02, P11-B03, P11-B04,
// P11-E06 and P11-F05 of record 002 (revision 1a), with expected values from record 003 sections 3.1
// and 5, derived by hand. MENTION LEVEL ONLY. Nothing here is a researcher, a coauthor edge or a
// graph metric: those have no producer at baseline 234cc8c (record 004), and no substitute is
// written here.
//
// Inputs are the two hand-written synthetic documents under resources/p11 (G1 and G3), run through
// the public drivers DblpPipeline.run (J01, J07, J08) and GraphExportPipeline.run (J09). Published
// output is read only after the public gates accept it.
//
// Independence. No expected value is computed by the function under test:
//   - pair orientation uses `utf8Less` below, written from the contract text: "unsigned
//     lexicographic comparison of UTF-8 bytes" (modules/core/.../domain/Utf8Order.scala:31-32), "A
//     canonical pair (a, b) satisfies a < b strictly under UnsignedUtf8" (Utf8Order.scala:108-109),
//     J08 emits "in PairOrder.canonicalizeIds order with positions following their mentions"
//     (modules/hadoop/JOBS.md:108), and the export `pairs` table holds `mentionIdA < mentionIdB`
//     (JOBS.md:1448). It calls java.util.Arrays.compareUnsigned, never UnsignedUtf8 or PairOrder;
//   - the per-work pair set is every position pair i < j, n(n-1)/2 of them (README:102, record 003
//     section 1), built here from the J01 mention IDs and positions;
//   - team sizes, row counts and partitions are the hand counts of record 003;
//   - JSON lines are read with ujson, not with the core codecs.
//
// Every checker below returns a list of problems. Each is run on the real published output (expect
// none) and on corrupted copies of it in a fresh temporary directory (expect a report). Copies are
// made under modules/hadoop/target/adversarial-hadoop; nothing published is changed or deleted.
class P11GraphFixtureAdversarialSpec extends AnyFunSuite {

  private val O = GraphExportIndependentOracle
  private val G = GraphExportAdversarialSupport

  // ---- the ordering rule, written from the contract text ---------------------------------------

  private def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  /** a < b strictly, by unsigned lexicographic comparison of UTF-8 bytes (Utf8Order.scala:31-32).
    */
  private def utf8Less(a: String, b: String): Boolean =
    java.util.Arrays.compareUnsigned(utf8(a), utf8(b)) < 0

  // ---- the hand-written fixtures (record 003) --------------------------------------------------

  /** Hive's null partition token, as JOBS.md:1385 and :1432 write it (not read from core). */
  private val NullLabel = "__HIVE_DEFAULT_PARTITION__"

  private final case class FixtureWork(workId: String, authors: Vector[String], year: Option[Int])

  private final case class Fixture(
      name: String,
      file: String,
      snapshot: String,
      works: Vector[FixtureWork],
      pairs: Int,
      rowsByPartition: Map[(String, String), Int]
  ) {
    def teamSizes: Map[String, Int] = works.map(w => w.workId -> w.authors.size).toMap
    def bytes: Array[Byte] = Files.readAllBytes(repositoryRoot.resolve(file))
  }

  // Record 003 section 3: p1 = (A, B, C), p2 = (A, B), p3 = (C, D), p4 = (E), all 2020.
  // Team sizes 3, 2, 2, 1; pairs 3 + 1 + 1 + 0 = 5; mentions 3 + 2 + 2 + 1 = 8.
  private val G1 = Fixture(
    "G1",
    "tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml",
    "p11-g1-synthetic",
    Vector(
      FixtureWork("dblp:p11/g1/p1", Vector("Ada Alpha", "Ben Beta", "Cy Gamma"), Some(2020)),
      FixtureWork("dblp:p11/g1/p2", Vector("Ada Alpha", "Ben Beta"), Some(2020)),
      FixtureWork("dblp:p11/g1/p3", Vector("Cy Gamma", "Dee Delta"), Some(2020)),
      FixtureWork("dblp:p11/g1/p4", Vector("Eve Epsilon"), Some(2020))
    ),
    pairs = 5,
    rowsByPartition = Map(
      ("works", "2020") -> 4,
      ("teams", "2020") -> 4,
      ("authorships", "2020") -> 8,
      ("pairs", "2020") -> 5
    )
  )

  // Record 003 section 5: t1 = (A, B) 2014, t2 = (A, B) 2015, t3 = (A, C) 2020, t4 = (A, D) no
  // year. Every work has 2 mentions and 1 pair, so each of the four labels holds 1 work, 1 team, 2
  // authorships and 1 pair; the year-less work goes to the null partition.
  private val G3 = Fixture(
    "G3",
    "tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml",
    "p11-g3-synthetic",
    Vector(
      FixtureWork("dblp:p11/g3/t1", Vector("Ana Arc", "Bo Bay"), Some(2014)),
      FixtureWork("dblp:p11/g3/t2", Vector("Ana Arc", "Bo Bay"), Some(2015)),
      FixtureWork("dblp:p11/g3/t3", Vector("Ana Arc", "Cal Cove"), Some(2020)),
      FixtureWork("dblp:p11/g3/t4", Vector("Ana Arc", "Dia Dune"), None)
    ),
    pairs = 4,
    rowsByPartition = Vector("2014", "2015", "2020", NullLabel).flatMap { label =>
      Vector(
        ("works", label) -> 1,
        ("teams", label) -> 1,
        ("authorships", label) -> 2,
        ("pairs", label) -> 1
      )
    }.toMap
  )

  // ---- runs, made once per spec instance ---------------------------------------------------------

  private def runFixture(f: Fixture, label: String): Run =
    runBytes(
      label,
      f.bytes,
      fileName = f.file.substring(f.file.lastIndexOf('/') + 1),
      snapshot = f.snapshot
    )

  private lazy val g1Run: Run = runFixture(G1, "p11-g1-dblp")
  private lazy val g1Rerun: Run = runFixture(G1, "p11-g1-dblp-rerun")
  private lazy val g3Run: Run = runFixture(G3, "p11-g3-dblp")

  private lazy val g1Export: G.Export = G.requireSucceeded(G.runExportOf("p11-g1-export", g1Run))
  private lazy val g1Reexport: G.Export =
    G.requireSucceeded(G.runExportOf("p11-g1-export-rerun", g1Rerun))
  private lazy val g3Export: G.Export = G.requireSucceeded(G.runExportOf("p11-g3-export", g3Run))

  private def succeeded(r: Run): Run = {
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  // ---- reading, with ujson only ------------------------------------------------------------------

  private final case class Mention(workId: String, position: Int, mentionId: String, raw: String)

  private def mentionsOf(r: Run): Vector[Mention] =
    published(r, JobNames.Extract, ExtractOutputs.Mentions).map { l =>
      val j = ujson.read(l)
      Mention(j("workId").str, j("position").num.toInt, j("mentionId").str, j("rawName").str)
    }

  private final case class Pair(
      workId: String,
      a: String,
      b: String,
      positionA: Int,
      positionB: Int,
      teamSize: Int
  )

  private def localPath(p: org.apache.hadoop.fs.Path): Path = Paths.get(p.toUri)

  private def teamFiles(r: Run): Vector[Path] =
    publishedOutput(r, JobNames.Team)
      .fold(e => fail("teams not published: " + e), identity)
      .paths(TeamOutputs.Teams)
      .map(localPath)

  private def pairFiles(r: Run): Vector[Path] =
    publishedPairs(r)
      .fold(e => fail("pairs not published: " + e), identity)
      .paths(PairOutputs.Pairs)
      .map(localPath)

  // ---- the checkers --------------------------------------------------------------------------------

  /** The expected pairs of every work: each position pair i < j, oriented by `utf8Less` over the
    * two mention IDs, positions following their mentions, with the work's team size.
    */
  private def expectedPairs(mentions: Vector[Mention]): Vector[Pair] =
    mentions.groupBy(_.workId).toVector.flatMap { case (work, team) =>
      val byPosition = team.sortBy(_.position)
      val n = byPosition.size
      for {
        i <- 0 until n
        j <- (i + 1) until n
      } yield {
        val x = byPosition(i)
        val y = byPosition(j)
        if (utf8Less(x.mentionId, y.mentionId))
          Pair(work, x.mentionId, y.mentionId, x.position, y.position, n)
        else Pair(work, y.mentionId, x.mentionId, y.position, x.position, n)
      }
    }

  /** Problems of a set of `coauthor-pair-candidate-v1` lines against the J01 mentions. */
  private def pairProblems(lines: Vector[String], mentions: Vector[Mention], count: Int) = {
    val problems = Vector.newBuilder[String]
    val observed = lines.flatMap { l =>
      try {
        val j = ujson.read(l)
        Some(
          Pair(
            j("workId").str,
            j("mentionIdA").str,
            j("mentionIdB").str,
            j("positionA").num.toInt,
            j("positionB").num.toInt,
            j("teamSize").num.toInt
          )
        )
      } catch {
        case e: Exception => problems += ("unreadable pair line: " + e.getMessage); None
      }
    }
    observed.foreach { p =>
      if (!utf8Less(p.a, p.b))
        problems += s"pair not canonical under unsigned UTF-8: ${p.a} is not below ${p.b}"
    }
    if (lines.size != count) problems += s"pair line count ${lines.size}, expected $count"
    val expected = expectedPairs(mentions)
    if (expected.size != count) problems += s"derived pair count ${expected.size}, expected $count"
    val seen = observed.groupBy(identity).map { case (p, ps) => p -> ps.size }
    seen.foreach { case (p, n) => if (n > 1) problems += s"pair repeated $n times: $p" }
    expected.filterNot(seen.contains).foreach(p => problems += "expected pair absent: " + p)
    observed.distinct.filterNot(expected.contains).foreach(p => problems += "unexpected pair: " + p)
    problems.result()
  }

  /** Problems of a set of `publication-team-v1` lines against the hand team sizes and J01 mentions.
    */
  private def teamProblems(lines: Vector[String], mentions: Vector[Mention], f: Fixture) = {
    val problems = Vector.newBuilder[String]
    val byWork = mentions.groupBy(_.workId).map { case (w, ms) =>
      w -> ms.sortBy(_.position).map(_.mentionId)
    }
    val teams = lines.flatMap { l =>
      try {
        val j = ujson.read(l)
        Some((j("workId").str, j("teamSize").num.toInt, j("mentionIds").arr.map(_.str).toVector))
      } catch {
        case e: Exception => problems += ("unreadable team line: " + e.getMessage); None
      }
    }
    val sizes = f.teamSizes
    if (teams.map(_._1).sorted != sizes.keys.toVector.sorted)
      problems += s"team work IDs ${teams.map(_._1).sorted}, expected ${sizes.keys.toVector.sorted}"
    teams.foreach { case (w, size, ids) =>
      if (!sizes.get(w).contains(size)) problems += s"$w team size $size, expected ${sizes.get(w)}"
      if (ids.size != size) problems += s"$w lists ${ids.size} mentions for team size $size"
      if (!byWork.get(w).contains(ids)) problems += s"$w mention IDs are not J01's, in order"
    }
    val solo = teams.count(_._2 == 1)
    val zero = teams.count(_._2 == 0)
    val expectedSolo = sizes.values.count(_ == 1)
    val expectedZero = sizes.values.count(_ == 0)
    if (solo != expectedSolo) problems += s"solo teams $solo, expected $expectedSolo"
    if (zero != expectedZero) problems += s"zero-author teams $zero, expected $expectedZero"
    problems.result()
  }

  /** The JSON paths at which a RunId may occur in a published line, per output. Every record
    * carries `provenance: Provenance` (SourceRecords.scala:10) and Provenance has `runId`
    * (SourceRecords.scala:26); a WorkRecord also nests one AuthorMention, with its own provenance,
    * per author (SourceRecords.scala:257-259). These are the mask sites of JOBS.md:1534 ("5
    * `provenance.runId` paths") for the exported tables, plus `provenance.runId` for J01 mentions,
    * which J09 does not export (JOBS.md:1400). Array elements are written `[*]`.
    */
  private val RunIdPaths: Map[String, Set[String]] = Map(
    "works" -> Set("provenance.runId", "authors[*].provenance.runId"),
    "mentions" -> Set("provenance.runId"),
    "teams" -> Set("provenance.runId"),
    "authorships" -> Set("provenance.runId"),
    "pairs" -> Set("provenance.runId")
  )

  /** Every (path, string value) of a parsed line, keys included as values at `<path>{key}`. */
  private def stringsByPath(v: ujson.Value, at: String = ""): Vector[(String, String)] = v match {
    case o: ujson.Obj =>
      o.value.toVector.flatMap { case (k, x) =>
        val p = if (at.isEmpty) k else at + "." + k
        (p + "{key}", k) +: stringsByPath(x, p)
      }
    case a: ujson.Arr => a.value.toVector.flatMap(x => stringsByPath(x, at + "[*]"))
    case ujson.Str(s) => Vector(at -> s)
    case _            => Vector.empty
  }

  /** Lines that differ after masking each run's own RunId. The mask is text replacement, so the
    * compared bytes are the published bytes; it is scoped by a path check first: in every line the
    * RunId must occur only as the whole value at an allowed path of `output` (RunIdPaths), every
    * allowed path must hold exactly the RunId, and the number of text occurrences must equal the
    * number of allowed-path values, so no RunId elsewhere (another field, a key, inside another
    * value) is masked away.
    */
  private def maskedProblems(
      output: String,
      a: Vector[String],
      aRun: String,
      b: Vector[String],
      bRun: String
  ) = {
    val problems = Vector.newBuilder[String]
    val allowed = RunIdPaths(output)
    def occurrences(l: String, runId: String): Int =
      l.sliding(runId.length).count(_ == runId)
    def mask(lines: Vector[String], runId: String, side: String): Vector[String] =
      lines.map { l =>
        val byPath = stringsByPath(ujson.read(l))
        val holding = byPath.filter(_._2.contains(runId))
        holding.filterNot(h => allowed.contains(h._1)).foreach { case (p, _) =>
          problems += s"$side $output line holds its RunId outside the mask set, at $p"
        }
        val atAllowed = byPath.filter(h => allowed.contains(h._1))
        if (atAllowed.isEmpty) problems += s"$side $output line has no RunId path: $l"
        atAllowed.filter(_._2 != runId).foreach { case (p, v) =>
          problems += s"$side $output line holds $v, not its RunId, at $p"
        }
        if (occurrences(l, runId) != atAllowed.count(_._2 == runId))
          problems += s"$side $output line holds its RunId text outside the allowed values: $l"
        l.replace(runId, "MASKED-RUN-ID")
      }
    val ma = mask(a, aRun, "first").groupBy(identity).map { case (l, ls) => l -> ls.size }
    val mb = mask(b, bRun, "second").groupBy(identity).map { case (l, ls) => l -> ls.size }
    (ma.keySet ++ mb.keySet).foreach { l =>
      val (na, nb) = (ma.getOrElse(l, 0), mb.getOrElse(l, 0))
      if (na != nb) problems += s"masked line count $na against $nb: $l"
    }
    problems.result()
  }

  private val SchemaOf: Map[String, String] = Map(
    "works" -> "work-v1",
    "teams" -> "publication-team-v1",
    "authorships" -> "authorship-v1",
    "pairs" -> "coauthor-pair-candidate-v1"
  )

  /** The lines of every `<table>/year=<label>/part-r-*` file under an export root, read from the
    * directory itself (not the manifest), so a moved or edited copy is seen as it is.
    */
  private def exportDirLines(root: Path): Map[(String, String), Vector[String]] =
    SchemaOf.keys.toVector.flatMap { table =>
      val tableDir = root.resolve(table)
      if (!Files.isDirectory(tableDir)) Vector.empty
      else
        Files.list(tableDir).iterator.asScala.toVector.filter(Files.isDirectory(_)).flatMap { d =>
          val name = d.getFileName.toString
          if (!name.startsWith("year=")) Vector.empty
          else {
            val parts = Files
              .list(d)
              .iterator
              .asScala
              .toVector
              .filter(_.getFileName.toString.startsWith("part-r-"))
              .sortBy(_.getFileName.toString)
            Vector((table, name.stripPrefix("year=")) -> parts.flatMap(linesOf))
          }
        }
    }.toMap

  /** Problems of an export directory against the hand row counts per table and partition. */
  private def exportProblems(root: Path, mentions: Vector[Mention], f: Fixture) = {
    val problems = Vector.newBuilder[String]
    val byPartition = exportDirLines(root)
    val counts = byPartition.map { case (k, ls) => k -> ls.size }.filter(_._2 > 0)
    if (counts != f.rowsByPartition)
      problems += s"rows by (table, partition) $counts, expected ${f.rowsByPartition}"
    byPartition.foreach { case ((table, label), lines) =>
      lines.foreach { l =>
        val j = ujson.read(l)
        if (j("schemaVersion").str != SchemaOf(table))
          problems += s"$table holds a ${j("schemaVersion").str} line"
        val year = j("year")
        val rowLabel = if (year.isNull) NullLabel else year.num.toInt.toString
        if (rowLabel != label) problems += s"$table row of year $rowLabel under year=$label"
        if (table == "authorships")
          Vector("researcherId", "resolution", "confidence").foreach { k =>
            if (!j(k).isNull) problems += s"authorship $k is not null: $l"
          }
      }
    }
    def all(table: String): Vector[String] =
      byPartition.toVector.filter(_._1._1 == table).sortBy(_._1._2).flatMap(_._2)
    problems ++= pairProblems(all("pairs"), mentions, f.pairs)
    problems ++= teamProblems(all("teams"), mentions, f)
    problems.result()
  }

  // ---- copies and corruptions (on copies only) ----------------------------------------------------

  /** Copies files into a fresh directory under `sub`, byte for byte, and returns the copies. */
  private def copyFiles(files: Vector[Path], dir: Path, sub: String): Vector[Path] = {
    val target = Files.createDirectories(dir.resolve(sub))
    files.zipWithIndex.map { case (f, i) =>
      Files.copy(f, target.resolve(f"$i%02d-" + f.getFileName.toString))
    }
  }

  private def rewrite(file: Path, lines: Vector[String]): Unit = {
    Files.write(file, utf8(lines.map(_ + "\n").mkString))
    ()
  }

  /** The first copied file that holds a line. */
  private def firstNonEmpty(files: Vector[Path]): Path =
    files.find(f => linesOf(f).nonEmpty).getOrElse(fail("no copied file holds a line"))

  private def removeFirstLine(files: Vector[Path]): Unit = {
    val f = firstNonEmpty(files)
    rewrite(f, linesOf(f).drop(1))
  }

  private def reverseFirstPair(files: Vector[Path]): Unit = {
    val f = firstNonEmpty(files)
    val lines = linesOf(f)
    val j = ujson.read(lines.head)
    val (a, b) = (j("mentionIdA").str, j("mentionIdB").str)
    val (pa, pb) = (j("positionA"), j("positionB"))
    j("mentionIdA") = b
    j("mentionIdB") = a
    j("positionA") = pb
    j("positionB") = pa
    rewrite(f, ujson.write(j) +: lines.tail)
  }

  /** Raises the team size of the first team line of `workId` by one. */
  private def bumpTeamSize(files: Vector[Path], workId: String): Unit = {
    val f = files
      .find(f => linesOf(f).exists(l => ujson.read(l)("workId").str == workId))
      .getOrElse(fail("no copied team file holds " + workId))
    rewrite(
      f,
      linesOf(f).map { l =>
        val j = ujson.read(l)
        if (j("workId").str != workId) l
        else { j("teamSize") = j("teamSize").num + 1; ujson.write(j) }
      }
    )
  }

  /** Rewrites the first line of the first copied file that holds a line, through `edit`. */
  private def editFirstLine(files: Vector[Path])(edit: ujson.Value => Unit): Unit = {
    val f = firstNonEmpty(files)
    val lines = linesOf(f)
    val j = ujson.read(lines.head)
    edit(j)
    rewrite(f, ujson.write(j) +: lines.tail)
  }

  private def linesOfAll(files: Vector[Path]): Vector[String] = files.flatMap(linesOf)

  // ---- P11-B01 -----------------------------------------------------------------------------------

  test("P11-B01 G1 mention level: team sizes 3/2/2/1, 1 solo team, 5 pairs, no oversize report") {
    val r = succeeded(g1Run)
    val mentions = mentionsOf(r)
    // The run read the document as written: authors per work, in position order.
    assertResult(G1.works.map(w => w.workId -> w.authors).toMap)(
      mentions.groupBy(_.workId).map { case (w, ms) => w -> ms.sortBy(_.position).map(_.raw) }
    )
    assertResult(4L)(r.extract(DblpCounters.PublishedWorks))
    assertResult(8L)(r.extract(DblpCounters.Mentions))
    assertResult(8L)(r.extract(DblpCounters.PublishedMentions))
    assertResult(4L)(r.team(DblpCounters.Teams))
    assertResult(1L)(r.team(DblpCounters.TeamsSolo))
    assertResult(0L)(r.team(DblpCounters.TeamsZeroAuthor))
    assertResult(0L)(r.team(DblpCounters.OversizeAuthorTeam))
    assertResult(5L)(r.pairs(DblpCounters.EmittedPair))
    assertResult(0L)(r.pairs(DblpCounters.Duplicate))
    // The report threshold is the configured value, not a constant written here: the largest G1
    // team (3) must not exceed it for the report to be empty (JOBS.md:97, "above" the threshold).
    assert(3 <= PipelineBounds.design.teamReportThreshold)
    // teams 4, largest team 3, its expansion 3 x 2 / 2 = 3, budget 3 + 1 + 1 + 0 = 5.
    assertResult(Some(TeamFacts(4L, 3L, 3L, Some(5L))))(r.result.teamFacts)
    assertResult(Vector.empty)(published(r, JobNames.Team, TeamOutputs.OversizeTeams))
    assertResult(Vector.empty)(teamProblems(linesOfAll(teamFiles(r)), mentions, G1))
    assertResult(8)(published(r, JobNames.Team, TeamOutputs.Authorships).size)
    measure(s"p11-b01 runDir=${r.runDir} input-sha256=${sha256Hex(G1.bytes)}")
  }

  // ---- P11-B02 -----------------------------------------------------------------------------------

  test("P11-B02 every G1 pair is canonical under unsigned UTF-8 order and carries its positions") {
    val r = succeeded(g1Run)
    val mentions = mentionsOf(r)
    val lines = publishedPairLines(r)
    assertResult(Vector.empty)(pairProblems(lines, mentions, G1.pairs))
    assertResult(5)(lines.size)
    // Discrimination: how many expected pairs run against position order. When it is 0, a
    // position-order implementation would also pass, and the report says so.
    val againstPosition = expectedPairs(mentions).count(p => p.positionA > p.positionB)
    measure(
      s"p11-b02 pairs=${lines.size} pairsWhoseCanonicalOrderReversesPositionOrder=" +
        againstPosition
    )
  }

  // ---- negative controls for B01, B02 and E06 ----------------------------------------------------

  test("P11-B01/B02/E06 negative controls: each checker reports a corrupted copy of G1's output") {
    val r = succeeded(g1Run)
    val mentions = mentionsOf(r)
    val run = r.runId.value
    val realTeams = linesOfAll(teamFiles(r))
    val realPairs = linesOfAll(pairFiles(r))

    def copy(label: String): (Vector[Path], Vector[Path]) = {
      val dir = freshWorkDir("p11-g1-negative-" + label)
      (copyFiles(teamFiles(r), dir, "teams"), copyFiles(pairFiles(r), dir, "pairs"))
    }

    // Exact copies: every checker is quiet.
    val (t0, p0) = copy("exact")
    assertResult(Vector.empty)(teamProblems(linesOfAll(t0), mentions, G1))
    assertResult(Vector.empty)(pairProblems(linesOfAll(p0), mentions, G1.pairs))
    assertResult(Vector.empty)(maskedProblems("pairs", realPairs, run, linesOfAll(p0), run))
    assertResult(Vector.empty)(maskedProblems("teams", realTeams, run, linesOfAll(t0), run))

    // 1. One pair line removed.
    val (_, p1) = copy("pair-removed")
    removeFirstLine(p1)
    val removed = pairProblems(linesOfAll(p1), mentions, G1.pairs)
    assert(removed.exists(_.startsWith("pair line count 4")), removed)
    assert(removed.exists(_.startsWith("expected pair absent")), removed)
    assert(maskedProblems("pairs", realPairs, run, linesOfAll(p1), run).nonEmpty)

    // 2. One pair reversed (endpoints and positions swapped together).
    val (_, p2) = copy("pair-reversed")
    reverseFirstPair(p2)
    val reversed = pairProblems(linesOfAll(p2), mentions, G1.pairs)
    assert(reversed.exists(_.startsWith("pair not canonical")), reversed)
    assert(reversed.exists(_.startsWith("expected pair absent")), reversed)
    assert(maskedProblems("pairs", realPairs, run, linesOfAll(p2), run).nonEmpty)

    // 3. One team size changed (p1: 3 to 4).
    val (t3, _) = copy("team-size")
    bumpTeamSize(t3, "dblp:p11/g1/p1")
    val bumped = teamProblems(linesOfAll(t3), mentions, G1)
    assert(bumped.exists(_.startsWith("dblp:p11/g1/p1 team size 4")), bumped)
    assert(bumped.exists(_.startsWith("dblp:p11/g1/p1 lists 3 mentions")), bumped)
    assert(maskedProblems("teams", realTeams, run, linesOfAll(t3), run).nonEmpty)
    measure(s"p11-negative dblp removed=$removed reversed=$reversed teamSize=$bumped")
  }

  // ---- P11-B03 and P11-F05 -----------------------------------------------------------------------

  test(
    "P11-B03/F05 G1 through J09: mention level, matchDecisions NONE, 4/8/5/4 rows in year 2020"
  ) {
    val r = succeeded(g1Run)
    val e = g1Export
    val mentions = mentionsOf(r)
    val pub = e.published
    val root = Paths.get(pub.exportRoot.toUri)
    val manifest = ujson.read(G.text(root.resolve("graph-export-manifest.json")))
    val content = manifest("content")
    assertResult("MENTION")(content("level").str)
    assertResult("NONE")(content("matchDecisions").str)
    assertResult("DBLP")(content("source").str)
    assertResult(G1.snapshot)(content("snapshot").str)
    assertResult("SYNTHETIC")(content("evidenceClass").str)
    // JOBS.md:1446-1450: work nodes 4; mention nodes = authored edges = 3 + 2 + 2 + 1 = 8; pair
    // edges 5; isolated mentions = solo teams 1; zero-author works 0.
    assertResult(4L)(content("workNodeCount").num.toLong)
    assertResult(8L)(content("mentionNodeCount").num.toLong)
    assertResult(8L)(content("authoredEdgeCount").num.toLong)
    assertResult(5L)(content("mentionPairEdgeCount").num.toLong)
    assertResult(1L)(content("isolatedMentionCount").num.toLong)
    assertResult(0L)(content("zeroAuthorWorkCount").num.toLong)
    val tables = content("tables").arr.map(t => t("name").str -> t).toMap
    assertResult(Set("works", "teams", "authorships", "pairs"))(tables.keySet)
    Map("works" -> 4L, "teams" -> 4L, "authorships" -> 8L, "pairs" -> 5L).foreach { case (t, n) =>
      assertResult(n, t)(tables(t)("rowCount").num.toLong)
      assertResult(Vector("2020"), t)(tables(t)("partitions").arr.map(_("value").str).toVector)
    }
    // F05: the export names the one DBLP run it read.
    assertResult(r.runId.value)(manifest("run")("upstream")("runId").str)
    assertResult(e.runId.value)(manifest("run")("exportRunId").str)
    // The directory and the gate agree, and the directory meets the hand counts.
    val dir = exportDirLines(root)
    val gate = G.gateLines(pub)
    assertResult(gate.view.mapValues(_.sorted).toMap)(dir.view.mapValues(_.sorted).toMap)
    assertResult(Vector.empty)(exportProblems(root, mentions, G1))
    // Exported rows are the upstream rows, byte for byte (JOBS.md:1436, "Rejects | none").
    def rows(t: String) = G.tableLines(gate, t).sorted
    assertResult(published(r, JobNames.Extract, ExtractOutputs.Works).sorted)(rows("works"))
    assertResult(published(r, JobNames.Team, TeamOutputs.Teams).sorted)(rows("teams"))
    assertResult(published(r, JobNames.Team, TeamOutputs.Authorships).sorted)(rows("authorships"))
    assertResult(publishedPairLines(r).sorted)(rows("pairs"))
    measure(
      s"p11-b03 regenerated per-run mention-level J09 export (not committed): runDir=${e.runDir} " +
        s"manifestSha256=${pub.manifestSha256}"
    )
  }

  test("P11-B03 negative controls: the export checker reports corrupted copies of G1's export") {
    val r = succeeded(g1Run)
    val mentions = mentionsOf(r)
    val root = Paths.get(g1Export.published.exportRoot.toUri)
    def copy(label: String): Path =
      G.copyTree(root, freshWorkDir("p11-g1-export-negative-" + label).resolve("export"))
    def parts(c: Path, table: String): Vector[Path] =
      Files
        .list(c.resolve(table).resolve("year=2020"))
        .iterator
        .asScala
        .toVector
        .filter(_.getFileName.toString.startsWith("part-r-"))
        .sortBy(_.getFileName.toString)

    assertResult(Vector.empty)(exportProblems(copy("exact"), mentions, G1))

    val c1 = copy("pair-removed")
    removeFirstLine(parts(c1, "pairs"))
    val removed = exportProblems(c1, mentions, G1)
    assert(removed.exists(_.startsWith("rows by (table, partition)")), removed)
    assert(removed.exists(_.startsWith("expected pair absent")), removed)

    val c2 = copy("pair-reversed")
    reverseFirstPair(parts(c2, "pairs"))
    val reversed = exportProblems(c2, mentions, G1)
    assert(reversed.exists(_.startsWith("pair not canonical")), reversed)

    val c3 = copy("team-size")
    bumpTeamSize(parts(c3, "teams"), "dblp:p11/g1/p1")
    val bumped = exportProblems(c3, mentions, G1)
    assert(bumped.exists(_.startsWith("dblp:p11/g1/p1 team size 4")), bumped)

    // CR-1 F-4: the two checks that carry "mention level only".
    // (a) An authorship line that asserts an identity: researcherId set to a well-formed scr1 ID.
    val c4 = copy("authorship-researcher")
    editFirstLine(parts(c4, "authorships")) { j =>
      j("researcherId") = "scr1:0000000000000000000000000000a011"
    }
    val identified = exportProblems(c4, mentions, G1)
    assert(identified.exists(_.startsWith("authorship researcherId is not null")), identified)
    // (b) A pairs line that claims another table's schema.
    val c5 = copy("pairs-schema")
    editFirstLine(parts(c5, "pairs"))(j => j("schemaVersion") = "coauthor-edge-v1")
    val schema = exportProblems(c5, mentions, G1)
    assert(schema.contains("pairs holds a coauthor-edge-v1 line"), schema)
    measure(
      s"p11-negative export removed=$removed reversed=$reversed teamSize=$bumped " +
        s"researcherId=$identified schemaVersion=$schema"
    )
  }

  // ---- P11-B04 -----------------------------------------------------------------------------------

  test(
    "P11-B04 G3 partitions: 2014, 2015, 2020 and __HIVE_DEFAULT_PARTITION__ for the year-less work"
  ) {
    val r = succeeded(g3Run)
    val mentions = mentionsOf(r)
    assertResult(G3.works.map(w => w.workId -> w.authors).toMap)(
      mentions.groupBy(_.workId).map { case (w, ms) => w -> ms.sortBy(_.position).map(_.raw) }
    )
    val pub = g3Export.published
    val root = Paths.get(pub.exportRoot.toUri)
    val content = ujson.read(G.text(root.resolve("graph-export-manifest.json")))("content")
    // Labels sort by unsigned UTF-8: '2' (0x32) is below '_' (0x5F), so the null token is last.
    val labels = Vector("2014", "2015", "2020", NullLabel)
    content("tables").arr.foreach { t =>
      assertResult(labels, t("name").str)(t("partitions").arr.map(_("value").str).toVector)
    }
    assertResult(Vector.empty)(exportProblems(root, mentions, G3))
    // The year-less work, and only it, is in the null partition of every table.
    val dir = exportDirLines(root)
    Vector("works", "teams", "authorships", "pairs").foreach { t =>
      val rows = dir((t, NullLabel)).map(ujson.read(_))
      assert(rows.nonEmpty, t)
      rows.foreach { j =>
        assertResult("dblp:p11/g3/t4", t)(j("workId").str)
        assert(j("year").isNull, t)
      }
    }
    assert(Files.isDirectory(root.resolve("works").resolve("year=" + NullLabel)))
    measure(s"p11-b04 runDir=${g3Export.runDir} partitions=${dir.keySet.toVector.sorted}")
  }

  test("P11-B04 negative control: a null-year file moved under year=2015 is reported") {
    val r = succeeded(g3Run)
    val mentions = mentionsOf(r)
    val root = Paths.get(g3Export.published.exportRoot.toUri)
    val c = G.copyTree(root, freshWorkDir("p11-g3-export-negative").resolve("export"))
    val from = c.resolve("works").resolve("year=" + NullLabel)
    val part = Files
      .list(from)
      .iterator
      .asScala
      .toVector
      .find(_.getFileName.toString.startsWith("part-r-"))
      .getOrElse(fail("no null-partition part file"))
    Files.move(
      part,
      c.resolve("works").resolve("year=2015").resolve("part-r-99999"),
      StandardCopyOption.ATOMIC_MOVE
    )
    val problems = exportProblems(c, mentions, G3)
    assert(problems.exists(_.startsWith("rows by (table, partition)")), problems)
    assert(
      problems.exists(_.startsWith("works row of year " + NullLabel + " under year=2015")),
      problems
    )
    measure(s"p11-negative g3 moved=$problems")
  }

  // ---- P11-E06 -----------------------------------------------------------------------------------

  test("P11-E06 G1 rerun under new RunIds: equal after masking RunIds, different before") {
    val a = succeeded(g1Run)
    val b = succeeded(g1Rerun)
    assert(a.runId != b.runId)
    assertResult(a.snapshot)(b.snapshot)
    assertResult(a.params.reducers)(b.params.reducers)
    val outputs = Vector(
      (JobNames.Extract, ExtractOutputs.Works),
      (JobNames.Extract, ExtractOutputs.Mentions),
      (JobNames.Team, TeamOutputs.Teams),
      (JobNames.Team, TeamOutputs.Authorships)
    )
    def check(output: String, la: Vector[String], lb: Vector[String]): Unit = {
      assert(la.nonEmpty, output)
      assertResult(Vector.empty, output)(
        maskedProblems(output, la, a.runId.value, lb, b.runId.value)
      )
      assert(la.sorted != lb.sorted, s"$output: unmasked equal, so the mask was not exercised")
    }
    outputs.foreach { case (job, out) =>
      check(out.directory, published(a, job, out), published(b, job, out))
    }
    check("pairs", publishedPairLines(a), publishedPairLines(b))
    // J09, both runs through the gate: masked content per table, the manifest content member byte
    // for byte, and the masked digests. The masking is the test tree's own oracle.
    val ea = g1Export
    val eb = g1Reexport
    assert(ea.runId != eb.runId)
    val pa = ea.published
    val pb = eb.published
    val la = G.gateLines(pa)
    val lb = G.gateLines(pb)
    assertResult(la.keySet)(lb.keySet)
    G.Tables.foreach { t =>
      val ta = G.tableLines(la, t)
      val tb = G.tableLines(lb, t)
      assert(java.util.Arrays.equals(O.canonicalContent(t, ta), O.canonicalContent(t, tb)), t)
      assertResult(O.digest(t, ta), t)(O.digest(t, tb))
      assert(ta.sorted != tb.sorted, t + ": unmasked equal")
    }
    val ca = O.memberText(
      G.text(Paths.get(pa.exportRoot.toUri).resolve("graph-export-manifest.json")),
      "content"
    )
    val cb = O.memberText(
      G.text(Paths.get(pb.exportRoot.toUri).resolve("graph-export-manifest.json")),
      "content"
    )
    assert(java.util.Arrays.equals(utf8(ca), utf8(cb)), "manifest content differs")
    measure(
      s"p11-e06 upstream=${a.runId.value},${b.runId.value} export=${ea.runId.value}," +
        eb.runId.value
    )
  }

  test(
    "P11-E06 negative control: a RunId copied into a non-provenance mentions field is reported"
  ) {
    // CR-1 F-2: a regression that wrote each run's RunId into another field of the same J01
    // mention, in both runs, is hidden by text-only masking. The path-scoped checker reports it.
    val a = succeeded(g1Run)
    val b = succeeded(g1Rerun)
    val (ra, rb) = (a.runId.value, b.runId.value)
    def mentionFiles(r: Run): Vector[Path] =
      publishedOutput(r, JobNames.Extract)
        .fold(e => fail("mentions not published: " + e), identity)
        .paths(ExtractOutputs.Mentions)
        .map(localPath)
    val dir = freshWorkDir("p11-g1-e06-negative")
    val (xa, xb) =
      (copyFiles(mentionFiles(a), dir, "a-exact"), copyFiles(mentionFiles(b), dir, "b-exact"))
    assertResult(Vector.empty)(maskedProblems("mentions", linesOfAll(xa), ra, linesOfAll(xb), rb))

    val (ca, cb) =
      (copyFiles(mentionFiles(a), dir, "a-leak"), copyFiles(mentionFiles(b), dir, "b-leak"))
    val target = ujson.read(linesOf(firstNonEmpty(ca)).head)("mentionId").str
    def leak(files: Vector[Path], runId: String): Unit = {
      val f = files
        .find(f => linesOf(f).exists(l => ujson.read(l)("mentionId").str == target))
        .getOrElse(fail("no copied mentions file holds " + target))
      rewrite(
        f,
        linesOf(f).map { l =>
          val j = ujson.read(l)
          if (j("mentionId").str != target) l
          else { j("rawName") = runId; ujson.write(j) }
        }
      )
    }
    leak(ca, ra)
    leak(cb, rb)
    val (la, lb) = (linesOfAll(ca), linesOfAll(cb))
    // Text-only masking would see the two corrupted copies as equal.
    assertResult(la.map(_.replace(ra, "M")).sorted)(lb.map(_.replace(rb, "M")).sorted)
    val problems = maskedProblems("mentions", la, ra, lb, rb)
    assert(
      problems.contains("first mentions line holds its RunId outside the mask set, at rawName"),
      problems
    )
    assert(
      problems.contains("second mentions line holds its RunId outside the mask set, at rawName"),
      problems
    )
    measure(s"p11-negative e06 runIdOutsideMaskSet=$problems")
  }
}
