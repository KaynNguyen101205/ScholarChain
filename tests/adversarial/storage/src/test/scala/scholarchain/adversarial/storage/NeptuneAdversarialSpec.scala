package scholarchain.adversarial.storage

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*

// Adversarial Neptune load-file, loader and query-template tests. Expectations come from
// modules/storage/STORAGE.md, section "Neptune Database" (load files, represented model,
// "Validation of the serialized files", loader replay table, query templates) and from record 003
// rows for the openCypher CSV format and the loader API. Owner of any production defect these
// expose: storage-engineer.
class NeptuneAdversarialSpec extends AnyFunSuite {

  private val policy = PolicyRevision
  private val run = runId("neptune")
  private val win = window(2020, 2022)
  private val (a, b) = ordered(researcher("neptune-a"), researcher("neptune-b"))
  private val c = researcher("neptune-c")
  private val w1 = work(1)
  private val w2 = work(2)
  private val w3 = work(3)
  private val Pointer = "scholarchain-artifact://graph/coauthor-supporting-works/window=2020-2022"

  private def s(v: String) = PropertyValue.string(v)
  private def i(v: Int) = PropertyValue.int(v)

  private def sev(ids: String*): String = ok(StableIds.sourceEvidenceDigest(ids.toVector))

  private def researcherRow(id: ResearcherId, name: String): NodeRow =
    NodeRow(
      id.value,
      "Researcher",
      Map(
        "displayName" -> s(name),
        "identityBasis" -> s("SOURCE_AUTHOR_KEY"),
        "nodeId" -> s(id.value),
        "policyVersion" -> s(policy),
        "runId" -> s(run.value),
        "sourceEvidence" -> s(sev("adv/author-" + id.value.takeRight(6)))
      )
    )

  private def workRow(w: WorkId, year: Int): NodeRow =
    NodeRow(
      w.value,
      "Work",
      Map(
        "nodeId" -> s(w.value),
        "runId" -> s(run.value),
        "source" -> s("DBLP"),
        "sourceRecordId" -> s(w.value.stripPrefix("dblp:")),
        "title" -> s("Title of " + w.value),
        "year" -> i(year)
      )
    )

  private def authoredRow(r: ResearcherId, w: WorkId): RelationshipRow = {
    val evidence = sev(w.value.stripPrefix("dblp:"))
    val id = ok(StableIds.graphEdgeId(EdgeClass.Authored, r.value, w.value, policy, evidence)).value
    RelationshipRow(
      id,
      r.value,
      w.value,
      "AUTHORED",
      Map(
        "edgeId" -> s(id),
        "policyVersion" -> s(policy),
        "runId" -> s(run.value),
        "sourceEvidence" -> s(evidence)
      )
    )
  }

  private def ceId(x: ResearcherId, y: ResearcherId, w: TimeWindow = win): String =
    ok(StableIds.coauthorEdgeId(x, y, w, policy)).value

  private val ceAB = ceId(a, b)

  private def coauthorRow(
      start: String,
      end: String,
      id: String,
      first: Int,
      last: Int,
      weight: Long,
      windowStart: Int = 2020,
      windowEnd: Int = 2022,
      withPointer: Boolean = true
  ): RelationshipRow = {
    val props = Map(
      "edgeId" -> s(id),
      "firstCollaborationYear" -> i(first),
      "jointPublicationCount" -> PropertyValue.long(weight),
      "lastCollaborationYear" -> i(last),
      "policyVersion" -> s(policy),
      "runId" -> s(run.value),
      "sourceEvidence" -> s(id),
      "supportingWorksPointer" -> s(Pointer),
      "windowEndYear" -> i(windowEnd),
      "windowStartYear" -> i(windowStart)
    )
    RelationshipRow(
      id,
      start,
      end,
      "COAUTHORED_WITH",
      if (withPointer) props else props - "supportingWorksPointer"
    )
  }

  private def counts(
      researchers: Long = 3,
      works: Long = 3,
      edges: Long = 1,
      isolated: Long = 1,
      weights: Vector[(String, Long)] = Vector(ceAB -> 2L)
  ): SuppliedGraphCounts =
    ok(
      SuppliedGraphCounts.create(
        researchers,
        works,
        0,
        0,
        edges,
        isolated,
        weights.map { case (id, w) => ok(CoauthorEdgeId.parse(id)) -> w }
      )
    )

  private final case class Graph(
      nodes: Vector[NodeRow],
      rels: Vector[RelationshipRow],
      counts: SuppliedGraphCounts,
      supporting: Map[String, Vector[String]]
  )

  private val baseNodes =
    Vector(
      researcherRow(a, "Adv Alpha"),
      researcherRow(b, "Adv Beta"),
      researcherRow(c, "Adv Gamma"),
      workRow(w1, 2020),
      workRow(w2, 2021),
      workRow(w3, 2022)
    )
  private val baseAuthored =
    Vector(
      authoredRow(a, w1),
      authoredRow(b, w1),
      authoredRow(a, w2),
      authoredRow(b, w2),
      authoredRow(c, w3)
    )
  private val baseCoauthor = coauthorRow(a.value, b.value, ceAB, 2020, 2021, 2)

  private val baseline = Graph(
    baseNodes,
    baseAuthored :+ baseCoauthor,
    counts(),
    Map(ceAB -> Vector(w1.value, w2.value))
  )

  private def withCoauthor(row: RelationshipRow): Vector[RelationshipRow] = baseAuthored :+ row

  private def files(g: Graph): Vector[LoadFile] = {
    val nodeFiles = g.nodes.groupBy(_.label).toVector.sortBy(_._1).map { case (label, rows) =>
      LoadFileBuilder.nodeFile(NodeClass.values.find(_.wire == label).get, rows)
    }
    val relFiles = g.rels.groupBy(_.relType).toVector.sortBy(_._1).map { case (t, rows) =>
      LoadFileBuilder.relationshipFile(EdgeClass.values.find(_.wire == t).get, rows)
    }
    nodeFiles ++ relFiles
  }

  private def problems(g: Graph): Vector[String] =
    LoadValidation.validate(files(g), win, g.counts, g.supporting)

  /** The mutation is refused, and every reason names the element the mutation targets. */
  private def refusedFor(g: Graph, target: String): Unit = {
    val ps = problems(g)
    assert(ps.nonEmpty, "expected a refusal naming " + target)
    assert(ps.forall(_.contains(target)), ps)
  }

  test("the hand-built baseline graph is valid, so every refusal below is the mutation's") {
    assert(problems(baseline) == Vector.empty)
  }

  // ---- COAUTHORED_WITH rules ----------------------------------------------------------------------

  test("a self-pair is refused") {
    val id = "ce1:" + hex32("adv-self-pair")
    refusedFor(
      Graph(
        baseNodes,
        withCoauthor(coauthorRow(a.value, a.value, id, 2020, 2021, 2)),
        counts(isolated = 2, weights = Vector(id -> 2L)),
        Map(id -> Vector(w1.value, w2.value))
      ),
      id
    )
  }

  test("swapped (non-canonical) endpoint order is refused") {
    refusedFor(
      baseline.copy(rels = withCoauthor(coauthorRow(b.value, a.value, ceAB, 2020, 2021, 2))),
      ceAB
    )
  }

  test("a COAUTHORED_WITH ID that is not the core coauthorEdgeId is refused") {
    val forged = "ce1:" + hex32("adv-forged")
    refusedFor(
      Graph(
        baseNodes,
        withCoauthor(coauthorRow(a.value, b.value, forged, 2020, 2021, 2)),
        counts(weights = Vector(forged -> 2L)),
        Map(forged -> Vector(w1.value, w2.value))
      ),
      forged
    )
  }

  test("a duplicate relationship ID is refused, within one class and across classes") {
    refusedFor(
      baseline.copy(rels = baseline.rels :+ baseCoauthor, counts = counts(edges = 2)),
      ceAB
    )
    val authoredId = baseAuthored.head.id
    val reused = baseAuthored.head.copy(end = w3.value)
    refusedFor(baseline.copy(rels = baseline.rels :+ reused), authoredId)
  }

  test("a window other than the load window is refused") {
    val other = window(2019, 2022)
    val id = ceId(a, b, other)
    refusedFor(
      Graph(
        baseNodes,
        withCoauthor(coauthorRow(a.value, b.value, id, 2020, 2021, 2, windowStart = 2019)),
        counts(weights = Vector(id -> 2L)),
        Map(id -> Vector(w1.value, w2.value))
      ),
      id
    )
  }

  test("collaboration years outside the window are refused") {
    refusedFor(
      baseline.copy(rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2019, 2021, 2))),
      ceAB
    )
    refusedFor(
      baseline.copy(rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2023, 2))),
      ceAB
    )
    val w0 = work(0)
    refusedFor(
      Graph(
        baseNodes :+ workRow(w0, 2019),
        withCoauthor(coauthorRow(a.value, b.value, ceAB, 2019, 2020, 2)) ++
          Vector(authoredRow(a, w0), authoredRow(b, w0)),
        counts(works = 4),
        Map(ceAB -> Vector(w0.value, w1.value))
      ),
      ceAB
    )
  }

  test("first collaboration year after the last is refused") {
    refusedFor(
      baseline.copy(rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2021, 2020, 2))),
      ceAB
    )
  }

  test("first and last years that differ from the supporting works are refused") {
    refusedFor(
      baseline.copy(rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2022, 2))),
      ceAB
    )
  }

  test("a weight that differs from the supporting-work count is refused even when counts agree") {
    Vector(1L, 3L).foreach { weight =>
      refusedFor(
        baseline.copy(
          rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2021, weight)),
          counts = counts(weights = Vector(ceAB -> weight))
        ),
        ceAB
      )
    }
  }

  test("an unknown supporting work, or one not AUTHORED by both endpoints, is refused") {
    refusedFor(
      baseline.copy(
        rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2021, 3)),
        counts = counts(weights = Vector(ceAB -> 3L)),
        supporting = Map(ceAB -> Vector(w1.value, w2.value, work(9).value))
      ),
      ceAB
    )
    refusedFor(
      baseline.copy(
        rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2022, 3)),
        counts = counts(weights = Vector(ceAB -> 3L)),
        supporting = Map(ceAB -> Vector(w1.value, w2.value, w3.value))
      ),
      ceAB
    )
    refusedFor(
      baseline.copy(
        rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2021, 3)),
        counts = counts(weights = Vector(ceAB -> 3L)),
        supporting = Map(ceAB -> Vector(w1.value, w2.value, w2.value))
      ),
      ceAB
    )
  }

  test("a coauthor edge with no supplied supporting-work set, or with no pointer, is refused") {
    // Scope (record 019, R2 weakness a): this covers a MISSING supporting-work set in the load input
    // and a MISSING supportingWorksPointer property. It does not cover a present, well-formed pointer
    // that fails to resolve: STORAGE.md "Validation of the serialized files" (Limit) states that
    // LoadValidation checks the pointer is present and well formed, NOT that it resolves; resolution
    // is S3RunReader.resolveSupportingWorks at evidence time (module S3RunReaderSpec covers it).
    // No supporting-work set behind the edge's pointer.
    refusedFor(baseline.copy(supporting = Map.empty), ceAB)
    // No pointer at all.
    val ps = problems(
      baseline.copy(rels =
        withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2021, 2, withPointer = false))
      )
    )
    assert(ps.exists(_.contains("supportingWorksPointer")), ps)
  }

  test("a relationship with a missing endpoint node is refused") {
    val missingWork = authoredRow(a, work(9))
    refusedFor(baseline.copy(rels = baseline.rels :+ missingWork), missingWork.id)

    val d = researcher("neptune-missing-d")
    val (x, y) = ordered(a, d)
    val id = ceId(x, y)
    val ps = problems(
      Graph(
        baseNodes,
        baseline.rels :+ coauthorRow(x.value, y.value, id, 2020, 2021, 2),
        counts(edges = 2, isolated = 1, weights = Vector(ceAB -> 2L, id -> 2L).sortBy(_._1)),
        baseline.supporting + (id -> Vector(w1.value, w2.value))
      )
    )
    assert(ps.exists(p => p.contains(id) && p.contains(d.value)), ps)
  }

  test("supplied counts that differ from the rows are refused") {
    Vector(
      counts(researchers = 4),
      counts(works = 2),
      counts(edges = 0),
      counts(isolated = 0),
      counts(weights = Vector(ceAB -> 3L))
    ).foreach { wrong =>
      assert(problems(baseline.copy(counts = wrong)).nonEmpty, wrong)
    }
  }

  test("duplicate node IDs and nodeId properties that differ from :ID are refused") {
    refusedFor(
      baseline.copy(
        nodes = baseNodes :+ researcherRow(c, "Adv Gamma"),
        counts = counts(researchers = 4, isolated = 2)
      ),
      c.value
    )
    val wrongNodeId = researcherRow(c, "Adv Gamma")
    val forged = wrongNodeId.copy(properties = wrongNodeId.properties + ("nodeId" -> s(a.value)))
    refusedFor(baseline.copy(nodes = baseNodes.filterNot(_.id == c.value) :+ forged), c.value)
  }

  test("node IDs outside their label's core grammar are refused") {
    val bad = workRow(w3, 2022).copy(id = "not-a-work-id")
    val badRow = bad.copy(properties = bad.properties + ("nodeId" -> s("not-a-work-id")))
    val ps = problems(baseline.copy(nodes = baseNodes :+ badRow, counts = counts(works = 4)))
    assert(ps.exists(_.contains("not-a-work-id")), ps)
  }

  // ---- malformed CSV ------------------------------------------------------------------------------

  private val researcherFile = files(baseline).find(_.fileName == "nodes-Researcher.csv").get
  private val researcherText = researcherFile.content.decodeUtf8.toOption.get
  private val header = researcherText.substring(0, researcherText.indexOf("\r\n"))
  private val firstRow = {
    val rest = researcherText.substring(header.length + 2)
    rest.substring(0, rest.indexOf("\r\n"))
  }
  private val firstFields = firstRow.split(",", -1).toVector

  private def replaced(name: String, bytes: Array[Byte]): Vector[LoadFile] =
    files(baseline).map(f => if (f.fileName == name) LoadFile(f.kind, ByteContent(bytes)) else f)

  private def malformedRefused(text: String, label: String): Unit = {
    val bytes = text.getBytes(StandardCharsets.UTF_8)
    assert(LoadFileParser.parse("nodes-Researcher.csv", ByteContent(bytes)).isLeft, label)
    val ps = LoadValidation.validate(
      replaced("nodes-Researcher.csv", bytes),
      win,
      baseline.counts,
      baseline.supporting
    )
    assert(ps.nonEmpty, label)
  }

  private def body(rows: String*): String = rows.map(_ + "\r\n").mkString

  test(
    "the unmodified researcher file parses, so each malformed variant below is refused for its defect"
  ) {
    assert(LoadFileParser.parse("nodes-Researcher.csv", researcherFile.content).isRight)
    assert(firstFields.size == header.split(",", -1).length)
  }

  test("malformed CSV quoting and record endings are refused") {
    val rows = researcherText.split("\r\n", -1).toVector.filter(_.nonEmpty)
    val cases = Vector(
      "unterminated quote" -> body(header, "\"" + firstRow),
      "quote inside unquoted field" -> body(
        header,
        firstFields.updated(2, "Adv\"Alpha").mkString(",")
      ),
      "text after closing quote" -> body(header, firstFields.updated(2, "\"Adv\"x").mkString(",")),
      "bare LF ending" -> (rows.mkString("\n") + "\n"),
      "bare CR ending" -> (rows.mkString("\r") + "\r"),
      "no final CRLF" -> researcherText.stripSuffix("\r\n"),
      "byte-order mark" -> ("﻿" + researcherText),
      "trailing comma" -> body(header, firstRow + ","),
      "row narrower than header" -> body(header, firstFields.dropRight(1).mkString(",")),
      "row wider than header" -> body(header, firstRow + ",extra"),
      "empty field" -> body(header, firstFields.updated(2, "").mkString(",")),
      "header only" -> body(header),
      "empty file" -> ""
    )
    cases.foreach { case (label, text) => malformedRefused(text, label) }
  }

  test("invalid UTF-8 is refused") {
    val bytes =
      researcherText.getBytes(StandardCharsets.UTF_8) ++ Array[Byte](0xff.toByte, '\r', '\n')
    assert(LoadFileParser.parse("nodes-Researcher.csv", ByteContent(bytes)).isLeft)
  }

  test("malformed headers are refused") {
    val cols = header.split(",", -1).toVector
    val props = cols.drop(2)
    def withHeader(h: Vector[String]) = body(h.mkString(","), firstRow)
    val cases = Vector(
      "no :LABEL" -> body(
        (cols.head +: props).mkString(","),
        (firstFields.head +: firstFields.drop(2)).mkString(",")
      ),
      "system column after properties" -> body(
        (props.head +: cols.head +: cols(1) +: props.tail).mkString(","),
        (firstFields(2) +: firstFields.head +: firstFields(1) +: firstFields.drop(3)).mkString(",")
      ),
      "property columns out of order" -> body(
        (cols.take(2) ++ props.reverse).mkString(","),
        (firstFields.take(2) ++ firstFields.drop(2).reverse).mkString(",")
      ),
      "duplicate column" -> withHeader(cols.updated(3, cols(2))),
      "unused property type" -> withHeader(cols.updated(2, cols(2).replace(":String", ":Double"))),
      "unknown type" -> withHeader(cols.updated(2, cols(2).replace(":String", ":Text"))),
      "untyped property" -> withHeader(cols.updated(2, cols(2).takeWhile(_ != ':'))),
      "unknown system column" -> withHeader(cols.updated(1, ":IGNORE")),
      "ID space" -> withHeader(cols.updated(0, ":ID(people)")),
      "relationship system column in a node file" -> withHeader(cols.updated(1, ":TYPE"))
    )
    cases.foreach { case (label, text) => malformedRefused(text, label) }
  }

  test("a row label that differs from its file, and non-canonical integers, are refused") {
    malformedRefused(body(header, firstFields.updated(1, "Work").mkString(",")), "label mismatch")

    val workFile = files(baseline).find(_.fileName == "nodes-Work.csv").get
    val text = workFile.content.decodeUtf8.toOption.get
    Vector("2020" -> "02020", "2020" -> "+2020", "2020" -> "2020.0", "2020" -> "99999999999")
      .foreach { case (from, to) =>
        val bad = text.replace("," + from + "\r\n", "," + to + "\r\n")
        assert(bad != text)
        assert(LoadFileParser.parse("nodes-Work.csv", ByteContent.utf8(bad)).isLeft, to)
      }
  }

  test("relationship headers out of system order are refused") {
    val rel = files(baseline).find(_.fileName == "relationships-AUTHORED.csv").get
    val text = rel.content.decodeUtf8.toOption.get
    val swapped = text.replaceFirst(":START_ID,:END_ID", ":END_ID,:START_ID")
    assert(swapped != text)
    assert(LoadFileParser.parse("relationships-AUTHORED.csv", ByteContent.utf8(swapped)).isLeft)
  }

  test("file names outside the contract, pending classes and split classes are refused") {
    assert(LoadFileParser.parse("nodes-Person.csv", researcherFile.content).isLeft)
    assert(LoadFileParser.parse("nodes-Researcher.txt", researcherFile.content).isLeft)

    val venueId = "scv1:" + hex32("adv-venue")
    val venue = LoadFileBuilder.nodeFile(
      NodeClass.Venue,
      Vector(NodeRow(venueId, "Venue", Map("nodeId" -> s(venueId), "runId" -> s(run.value))))
    )
    val withVenue =
      LoadValidation.validate(files(baseline) :+ venue, win, baseline.counts, baseline.supporting)
    assert(withVenue.nonEmpty)

    val split = files(baseline) :+ LoadFileBuilder.nodeFile(
      NodeClass.Researcher,
      Vector(researcherRow(researcher("neptune-split"), "Adv Split"))
    )
    val ps = LoadValidation.validate(
      split,
      win,
      counts(researchers = 4, isolated = 2),
      baseline.supporting
    )
    assert(ps.nonEmpty)
  }

  test("fields holding commas, quotes, CR and LF round-trip through the writer exactly") {
    val awkward = "Doe, \"Jane\"\r\nJr.\nline\r"
    val g = baseline.copy(nodes =
      baseNodes.map(n => if (n.id == c.value) researcherRow(c, awkward) else n)
    )
    assert(problems(g) == Vector.empty)
    val f = files(g).find(_.fileName == "nodes-Researcher.csv").get
    val parsed = LoadFileParser.parse(f.fileName, f.content)
    val rows = parsed match {
      case Right(ParsedFile.NodeFile(_, _, rs)) => rs
      case other                                => fail("not a node file: " + other)
    }
    assert(rows.size == 3)
    assert(rows.find(_.id == c.value).get.properties("displayName").text == awkward)
  }

  // ---- the loader over core records ---------------------------------------------------------------

  private def loadInput(title: String): NeptuneLoadInput = {
    val provenance = ok(
      Provenance.create(
        "adv-producer",
        Vector(ok(SourceRef.create(SourceType.Dblp, Snapshot, "adv/work-1"))),
        None,
        run,
        Some(policy),
        None,
        None,
        None
      )
    )
    val record = ok(
      WorkRecord.create(
        w1,
        SourceType.Dblp,
        "adv/work-1",
        title,
        "adversarial title",
        Some(2021),
        None,
        None,
        None,
        None,
        Vector.empty,
        Vector.empty,
        None,
        provenance
      )
    )
    NeptuneLoadInput(
      run,
      SourceType.Dblp,
      Snapshot,
      SchemaRevision,
      policy,
      win,
      GraphLoadInput(Vector.empty, Vector(record), Vector.empty, Vector.empty, Vector.empty),
      ok(SuppliedGraphCounts.create(0, 1, 0, 0, 0, 0, Vector.empty)),
      Vector.empty
    )
  }

  private final class LoaderEnv {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    def loader(): NeptuneGraphLoader =
      new NeptuneGraphLoader(objects, zones, neptune, neptune, timing().retrier)
  }

  test("the load manifest row count equals the parsed data rows when a field holds a line break") {
    // STORAGE.md "Load manifest": the manifest pins every file by checksum, byte length and row
    // count. A core WorkRecord title may hold a line break (core requires only non-blank,
    // well-formed text), and the CSV writer quotes it, so the file still has one data row.
    val input = loadInput("Line one\r\nLine two\nLine three")
    val (loadFiles, manifest) = ok(new LoaderEnv().loader().prepare(input))
    loadFiles.foreach { f =>
      val rows = LoadFileParser.parse(f.fileName, f.content) match {
        case Right(ParsedFile.NodeFile(_, _, rs))         => rs.size.toLong
        case Right(ParsedFile.RelationshipFile(_, _, rs)) => rs.size.toLong
        case Left(e)                                      => fail(e.mkString("; "))
      }
      val pinned = manifest.files.find(_.fileName == f.fileName).get.rowCount
      assert(pinned == rows, f.fileName + ": manifest rowCount " + pinned + ", parsed rows " + rows)
    }
  }

  test("a loaded title with a line break reads back equal to its row") {
    val env = new LoaderEnv()
    val report = env.loader().load(loadInput("Line one\r\nLine two"))
    assert(report.loaded, report.state)
    assert(
      env.neptune.allNodes.find(_.id == w1.value).map(_.properties("title").text) ==
        Some("Line one\r\nLine two")
    )
  }

  test("different bytes under the same run's staging keys are Rejected and no job starts") {
    val env = new LoaderEnv()
    assert(env.loader().load(loadInput("Original title")).loaded)
    val jobs = env.neptune.jobHistory.size
    val nodesBefore = env.neptune.allNodes
    val report = env.loader().load(loadInput("Changed title"))
    assert(!report.loaded)
    assert(report.staged.exists(r => isRejected(r.outcome)), report.staged)
    assert(report.jobs.isEmpty)
    assert(env.neptune.jobHistory.size == jobs)
    assert(env.neptune.allNodes == nodesBefore)
  }

  test("an identical replay loads nothing new and keeps one element per ID") {
    val env = new LoaderEnv()
    val first = env.loader().load(loadInput("Replay title"))
    assert(first.loaded)
    val nodes = env.neptune.allNodes
    val rels = env.neptune.allRelationships
    val replay = env.loader().load(loadInput("Replay title"))
    assert(replay.loaded)
    assert(replay.counts.created == 0, replay.counts)
    assert(replay.counts.unchanged == first.counts.created, replay.counts)
    assert(env.neptune.allNodes == nodes)
    assert(env.neptune.allRelationships == rels)
  }

  // ---- the fake loader: no update of an existing ID ------------------------------------------------

  private def stage(objects: InMemoryObjectStore, prefix: String, g: Graph): ObjectRef = {
    files(g).foreach { f =>
      assert(objects.putIfAbsent(ObjectRef(Bucket, prefix + "/" + f.fileName), f.content).isRight)
    }
    ObjectRef(Bucket, prefix)
  }

  private def completed(n: InMemoryNeptune, job: Either[StoreFailure, String]): Boolean =
    job.flatMap(n.jobStatus).toOption.flatten.exists(_.state == JobState.Completed)

  test("conflicting content under an existing ID fails the job and never updates the element") {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    val params = LoaderParameters.Default
    assert(completed(neptune, neptune.startLoad(stage(objects, "adv-load/one", baseline), params)))
    val before = neptune.allNodes.find(_.id == a.value).get

    val changed = baseline.copy(nodes =
      baseNodes.map(n => if (n.id == a.value) researcherRow(a, "Renamed Alpha") else n)
    )
    val job = neptune.startLoad(stage(objects, "adv-load/two", changed), params)
    assert(!completed(neptune, job))
    assert(neptune.allNodes.find(_.id == a.value).get == before)

    val edge = neptune.allRelationships.find(_.id == ceAB).get
    val heavier =
      baseline.copy(rels = withCoauthor(coauthorRow(a.value, b.value, ceAB, 2020, 2021, 5)))
    val job2 = neptune.startLoad(stage(objects, "adv-load/three", heavier), params)
    assert(!completed(neptune, job2))
    assert(neptune.allRelationships.find(_.id == ceAB).get == edge)
    assert(neptune.allRelationships.count(_.relType == "COAUTHORED_WITH") == 1)
  }

  test("RESUME over an already loaded prefix skips every file") {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    val source = stage(objects, "adv-load/resume", baseline)
    assert(completed(neptune, neptune.startLoad(source, LoaderParameters.Default)))
    val again = neptune.startLoad(source, LoaderParameters.Default)
    val status = again.flatMap(neptune.jobStatus).toOption.flatten.get
    assert(status.state == JobState.Completed)
    assert(status.files.nonEmpty)
    assert(status.files.forall(_._2 == FileLoadResult.SkippedAlreadyLoaded), status.files)
  }

  test("unmodelled loader options are refused rather than imitated") {
    val objects = new InMemoryObjectStore()
    val neptune = new InMemoryNeptune(objects)
    val source = stage(objects, "adv-load/options", baseline)
    val d = LoaderParameters.Default
    Vector(
      d.copy(mode = LoadMode.Auto),
      d.copy(failOnError = false),
      d.copy(updateSingleCardinalityProperties = true),
      d.copy(userProvidedEdgeIds = false),
      d.copy(format = "csv")
    ).foreach { p =>
      assert(
        neptune.startLoad(source, p).left.map(_.failureClass) ==
          Left(FailureClass.PermanentValidation),
        p
      )
    }
    assert(neptune.allNodes.isEmpty)
  }

  // ---- query templates ------------------------------------------------------------------------------

  private def str(v: String): WireValue = WireValue.WString(v)
  private def num(v: String): WireValue = WireValue.WNumber(v)

  private val collaboratorParams = Map(
    "researcherId" -> str(a.value),
    "windowStartYear" -> num("2020"),
    "windowEndYear" -> num("2022")
  )
  private val pathParams = Map(
    "fromResearcherId" -> str(a.value),
    "toResearcherId" -> str(b.value),
    "windowStartYear" -> num("2020"),
    "windowEndYear" -> num("2022")
  )

  test("every template is read-only and well declared") {
    assert(QueryTemplates.all.size == 5)
    QueryTemplates.all.foreach { t =>
      assert(QueryTemplates.writeClauses(t.text).isEmpty, t.name)
      assert(QueryTemplates.definitionProblems(t).isEmpty, t.name)
    }
  }

  test("binding rejects unknown parameters and unknown bounds") {
    val t = QueryTemplates.collaboratorsInWindow
    assert(QueryTemplates.bind(t, collaboratorParams, Map("limit" -> 10)).isRight)
    assert(
      QueryTemplates
        .bind(t, collaboratorParams + ("label" -> str("Researcher")), Map("limit" -> 10))
        .isLeft
    )
    assert(QueryTemplates.bind(t, collaboratorParams, Map("limit" -> 10, "maxDepth" -> 2)).isLeft)
    assert(
      QueryTemplates
        .bind(QueryTemplates.coauthorEdgeEvidence, Map("edgeId" -> str(ceAB)), Map("limit" -> 1))
        .isLeft
    )
  }

  test("binding rejects limit and depth outside their bounds") {
    val t = QueryTemplates.collaborationPath
    Vector(1, 2, 3).foreach(d =>
      assert(QueryTemplates.bind(t, pathParams, Map("maxDepth" -> d, "limit" -> 10)).isRight, d)
    )
    Vector(0, 4, -1, Int.MaxValue).foreach(d =>
      assert(QueryTemplates.bind(t, pathParams, Map("maxDepth" -> d, "limit" -> 10)).isLeft, d)
    )
    Vector(1, 100).foreach(l =>
      assert(QueryTemplates.bind(t, pathParams, Map("maxDepth" -> 2, "limit" -> l)).isRight, l)
    )
    Vector(0, 101, -5).foreach(l =>
      assert(QueryTemplates.bind(t, pathParams, Map("maxDepth" -> 2, "limit" -> l)).isLeft, l)
    )
    assert(QueryTemplates.bind(t, pathParams, Map("limit" -> 10)).isLeft)
  }

  test("binding rejects missing, ill-typed and out-of-grammar parameters") {
    val t = QueryTemplates.collaboratorsInWindow
    val limit = Map("limit" -> 10)
    Vector(
      collaboratorParams - "researcherId",
      collaboratorParams + ("researcherId" -> num("1")),
      collaboratorParams + ("researcherId" -> str("scr1:XYZ")),
      collaboratorParams + ("researcherId" -> str(a.value + "'}) DETACH DELETE n //")),
      collaboratorParams + ("windowStartYear" -> str("2020")),
      collaboratorParams + ("windowStartYear" -> num("2020.0")),
      collaboratorParams + ("windowStartYear" -> num("999")),
      collaboratorParams + ("windowEndYear" -> num("10000")),
      collaboratorParams + ("windowStartYear" -> num("2023")),
      collaboratorParams + ("researcherId" -> WireValue.WNull)
    ).foreach(p => assert(QueryTemplates.bind(t, p, limit).isLeft, p))

    val works = QueryTemplates.researcherWorks
    assert(
      QueryTemplates
        .bind(
          works,
          Map("researcherId" -> str(a.value), "fromYear" -> num("2022"), "toYear" -> num("2020")),
          limit
        )
        .isLeft
    )
    val path = QueryTemplates.collaborationPath
    assert(
      QueryTemplates
        .bind(
          path,
          pathParams + ("toResearcherId" -> str(a.value)),
          Map("maxDepth" -> 2, "limit" -> 5)
        )
        .isLeft
    )
  }

  test("caller values travel only in the parameters field, never in the query text") {
    val bound = ok(
      QueryTemplates.bind(
        QueryTemplates.collaboratorsInWindow,
        collaboratorParams,
        Map("limit" -> 7)
      )
    )
    assert(!bound.query.contains(a.value))
    assert(bound.query.contains("LIMIT 7"))
    assert(bound.parameters match {
      case WireValue.WObject(fields) => fields.toMap.get("researcherId").contains(str(a.value))
      case _                         => false
    })
  }
}
