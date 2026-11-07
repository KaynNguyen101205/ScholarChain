package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  ExportTable,
  GraphExportCanonical,
  IdHash,
  UnsignedUtf8,
  WireJson,
  WireValue
}

import GraphExportTestSupport.*

// J09 against the FROZEN independent oracle of 4J-B (`22`):
// tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json, read by its
// repository-relative path after its SHA-256 is checked against the pinned value. For each of the
// synthetic input, the seed fixture, S2 and S1, the DBLP pipeline and then J09 run with the pinned
// RunIds and snapshots of `22`, and this spec compares the counts, the per-table and per-partition
// row counts, the unmasked line multisets and their digests, the masked digests (table and
// partition), the predicted `content` text, and the seed C-7 assertion. The oracle is read-only:
// a disagreement fails here and is investigated, never edited away.
class GraphExportExpectedSpec extends AnyFunSuite {

  private val expectedPath =
    "tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json"
  private val expectedSha256 = "9a3ddcf66d6abe01e8986222c608a4a6144aebe4e7805a0d026642a69e6090d4"

  private val root = DblpTestSupport.repositoryRoot

  private lazy val expectedBytes = Files.readAllBytes(root.resolve(expectedPath))

  private lazy val expected: WireValue =
    WireJson
      .parse(new String(expectedBytes, StandardCharsets.UTF_8))
      .fold(e => throw new AssertionError(e.mkString), identity)

  // ---- reading the oracle -------------------------------------------------------------------

  private def field(v: WireValue, name: String): WireValue = v match {
    case WireValue.WObject(fields) =>
      fields.find(_._1 == name).map(_._2).getOrElse(throw new AssertionError("no field " + name))
    case _ => throw new AssertionError("not an object at " + name)
  }
  private def items(v: WireValue): Vector[WireValue] = v match {
    case WireValue.WArray(xs) => xs
    case _                    => throw new AssertionError("not an array")
  }
  private def string(v: WireValue): String = v match {
    case WireValue.WString(s) => s
    case _                    => throw new AssertionError("not a string")
  }
  private def long(v: WireValue): Long = v match {
    case WireValue.WNumber(n) => n.toLong
    case _                    => throw new AssertionError("not a number")
  }
  private def isNull(v: WireValue): Boolean = v == WireValue.WNull

  private def input(name: String): WireValue =
    items(field(expected, "inputs")).find(i => string(field(i, "name")) == name).get

  private def digestOf(sortedLines: Vector[String]): String =
    "sha256:" + IdHash.hex(
      IdHash.sha256(sortedLines.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8))
    )

  private def fileSha(relative: String): String =
    "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(root.resolve(relative))))

  // ---- one input ------------------------------------------------------------------------------

  private final case class Ran(upstream: PipelineResult, j09: GraphExportRunResult)

  private def run(name: String): Ran = {
    val in = input(name)
    val path = string(field(field(in, "input"), "path"))
    assertResult(string(field(field(in, "input"), "sha256")), "the tracked input")(fileSha(path))
    val declarations = field(in, "declarations")
    val declarationsPath =
      if (isNull(declarations)) None
      else {
        val d = string(field(declarations, "path"))
        assertResult(string(field(declarations, "sha256")))(fileSha(d))
        Some(root.resolve(d))
      }
    val snapshot = string(field(in, "snapshot"))
    val pins = field(in, "pinnedRunIds")
    val evidence = EvidenceClass.fromWire(string(field(in, "evidenceClass"))).get
    val up = dblpRun(
      "expected-" + name.toLowerCase,
      input = root.resolve(path),
      evidence = evidence,
      snapshot = snapshot,
      run = runIdOf(string(field(pins, "upstreamRunId"))),
      declarations = declarationsPath
    )
    val e = runExport(
      "expected-" + name.toLowerCase + "-export",
      up.runDir,
      up.runId,
      snapshot = snapshot,
      run = runIdOf(string(field(pins, "exportRunId")))
    )
    assertResult(RunOutcome.Succeeded, e.detail)(e.outcome)
    Ran(up, e)
  }

  private def compare(name: String): GraphExportPublished = {
    val in = input(name)
    val ran = run(name)
    val snapshot = string(field(in, "snapshot"))
    val p = published(ran.j09, snapshot)
    val c = p.manifest.content
    val counts = field(in, "counts")
    assertResult(
      Vector(
        "workNodeCount",
        "mentionNodeCount",
        "authoredEdgeCount",
        "mentionPairEdgeCount",
        "isolatedMentionCount",
        "zeroAuthorWorkCount"
      ).map(k => k -> long(field(counts, k)))
    )(
      Vector(
        "workNodeCount" -> c.workNodeCount,
        "mentionNodeCount" -> c.mentionNodeCount,
        "authoredEdgeCount" -> c.authoredEdgeCount,
        "mentionPairEdgeCount" -> c.mentionPairEdgeCount,
        "isolatedMentionCount" -> c.isolatedMentionCount,
        "zeroAuthorWorkCount" -> c.zeroAuthorWorkCount
      )
    )
    assertResult(string(field(in, "upstreamPolicyVersion")))(c.upstreamPolicyVersion)
    assertResult(string(field(in, "exportPolicyVersion")))(c.exportPolicyVersion)
    assertResult(string(field(in, "evidenceClass")))(c.evidenceClass.wire)
    items(field(in, "tables")).foreach { t =>
      val table = ExportTable.fromWire(string(field(t, "name"))).get
      val listed = c.table(table)
      assertResult(long(field(t, "rowCount")), table.wire)(listed.rowCount)
      assertResult(string(field(t, "maskedDigest")), table.wire + " masked")(listed.maskedDigest)
      val exported = tableLines(p, table)
      val all = UnsignedUtf8.sorted(exported.values.flatten.toVector)
      assertResult(string(field(t, "unmaskedDigest")), table.wire + " unmasked")(digestOf(all))
      val partitions = items(field(t, "partitions"))
      assertResult(partitions.map(x => string(field(x, "value")) -> long(field(x, "rowCount"))))(
        listed.partitions.map(x => x.value -> x.rowCount)
      )
      assertResult(partitions.map(x => string(field(x, "value"))).toSet)(exported.keySet)
      partitions.foreach { part =>
        val label = string(field(part, "value"))
        val lines = UnsignedUtf8.sorted(exported(label))
        val predicted = UnsignedUtf8.sorted(items(field(part, "lines")).map(string))
        assertResult(predicted, table.wire + "/" + label + " lines")(lines)
        assertResult(string(field(part, "unmaskedDigest")))(digestOf(lines))
        assertResult(Right(string(field(part, "maskedDigest"))), table.wire + "/" + label)(
          GraphExportCanonical.digest(table, lines)
        )
      }
    }
    // The predicted run-invariant content, byte for byte, as the manifest was written.
    val written = WireJson
      .parse(text(Path.of(p.exportRoot.toUri).resolve("graph-export-manifest.json")))
      .toOption
      .get
    val contentText = WireJson.render(field(written, "content"))
    val predicted = field(in, "manifestContent")
    assertResult(string(field(predicted, "text")))(contentText)
    assertResult(string(field(predicted, "sha256")))(
      "sha256:" + IdHash.hex(IdHash.sha256(contentText.getBytes(StandardCharsets.UTF_8)))
    )
    // Row provenance is the upstream's (OD-2): no row names J09's RunId.
    ExportTable.values.foreach(t =>
      assert(!allLines(p, t).exists(_.contains(ran.j09.runId.value)), t.wire)
    )
    p
  }

  test("the frozen oracle is the pinned file") {
    assertResult("sha256:" + expectedSha256)(
      "sha256:" + IdHash.hex(IdHash.sha256(expectedBytes))
    )
  }

  test("SYNTHETIC graph-export.synthetic.xml against the oracle") {
    compare("SYNTHETIC")
  }

  test("S2 dblp-real-sample.xml (REAL_RESERIALIZED) against the oracle") {
    compare("S2")
  }

  test("S1 dblp-raw-subset-v1.part-01.xml (REAL_RAW_EXTRACT, declarations) against the oracle") {
    compare("S1")
  }

  test("SEED dblp-seed-works.synthetic.xml against the oracle, with the C-7 assertion") {
    val p = compare("SEED")
    val c7 = field(input("SEED"), "c7")
    val mentions = items(field(c7, "mentions"))
    val ids = mentions.map(m => string(field(m, "mentionId")))
    assert(ids.distinct.size == 2, "two distinct mention nodes")
    val worksLines = allLines(p, ExportTable.Works)
    mentions.foreach { m =>
      val work = worksLines
        .map(l => GraphExportRow.decode(ExportTable.Works, l).toOption.get)
        .collectFirst {
          case GraphExportRow.Work(w) if w.workId.value == string(field(m, "workId")) => w
        }
        .get
      val author = work.authors(long(field(m, "position")).toInt)
      assertResult(string(field(m, "mentionId")))(author.mentionId.value)
      assertResult(items(field(m, "sourceAuthorIds")).map(string))(author.sourceAuthorIds)
    }
    val authorships = allLines(p, ExportTable.Authorships)
      .map(l => GraphExportRow.decode(ExportTable.Authorships, l).toOption.get)
      .collect { case GraphExportRow.Authorship(a) if ids.contains(a.mentionId.value) => a }
    assertResult(2)(authorships.size)
    assert(
      authorships.forall(a =>
        a.researcherId.isEmpty && a.resolution.isEmpty && a.confidence.isEmpty
      )
    )
    val between = allLines(p, ExportTable.Pairs)
      .map(l => GraphExportRow.decode(ExportTable.Pairs, l).toOption.get)
      .collect {
        case GraphExportRow.Pair(x) if Set(x.mentionIdA.value, x.mentionIdB.value) == ids.toSet =>
          x
      }
    assertResult(long(field(c7, "pairsBetweenThem")))(between.size.toLong)
  }
}
