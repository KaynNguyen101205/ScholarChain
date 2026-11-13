package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.InMemoryObjectStore

/** The serialized openCypher load files of the fixture: golden bytes, parse-back, row counts, the
  * edge-class status table, and the represented model.
  */
class LoadFilesSpec extends AnyFunSuite {

  private def parsed: Vector[ParsedFile] =
    G.loadFiles.map(f =>
      LoadFileParser.parse(f.fileName, f.content).fold(e => fail(e.mkString("; ")), identity)
    )

  private def nodes = parsed.collect { case f: ParsedFile.NodeFile => f.rows }.flatten
  private def rels = parsed.collect { case f: ParsedFile.RelationshipFile => f.rows }.flatten

  private def loader = {
    val store = new InMemoryObjectStore
    new NeptuneGraphLoader(
      store,
      TestSupport.zones,
      new InMemoryNeptune(store),
      new InMemoryNeptune(store),
      TestSupport.timing().retrier
    )
  }

  test("every load file and the load manifest equal their golden bytes") {
    val manifest = loader.prepare(G.neptuneInput()).fold(e => fail(e.mkString("; ")), _._2)
    val mismatches =
      G.loadFiles.flatMap(f =>
        TestSupport.goldenMismatch(
          "phase7a/golden/neptune/" + f.fileName,
          f.content.decodeUtf8.toOption.get
        )
      ) ++ TestSupport.goldenMismatch(
        "phase7a/golden/neptune/load-manifest.json",
        manifest.bytes.decodeUtf8.toOption.get
      )
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test("ten files, node files before relationship files, CRLF records, UTF-8") {
    assert(G.loadFiles.size == G.FileCount)
    assert(
      G.loadFiles.map(_.fileName) == Vector(
        "nodes-AuthorMention.csv",
        "nodes-DatasetSnapshot.csv",
        "nodes-Researcher.csv",
        "nodes-TextChunk.csv",
        "nodes-Work.csv",
        "relationships-AUTHORED.csv",
        "relationships-COAUTHORED_WITH.csv",
        "relationships-DERIVED_FROM.csv",
        "relationships-RESOLVES_TO.csv",
        "relationships-SUPPORTED_BY.csv"
      )
    )
    G.loadFiles.foreach { f =>
      val text = f.content.decodeUtf8.toOption.get
      assert(text.endsWith("\r\n"))
      assert(!text.replace("\r\n", "").contains("\n"))
    }
  }

  test("the serialized files parse back with the expected headers and row counts") {
    assert(nodes.size == G.NodeCount)
    assert(rels.size == G.RelationshipCount)
    val byLabel = nodes.groupBy(_.label).view.mapValues(_.size).toMap
    assert(
      byLabel == Map(
        "AuthorMention" -> 6,
        "DatasetSnapshot" -> 1,
        "Researcher" -> 3,
        "TextChunk" -> 1,
        "Work" -> 3
      )
    )
    val byType = rels.groupBy(_.relType).view.mapValues(_.size).toMap
    assert(
      byType == Map(
        "AUTHORED" -> 5,
        "COAUTHORED_WITH" -> 1,
        "DERIVED_FROM" -> 4,
        "RESOLVES_TO" -> 5,
        "SUPPORTED_BY" -> 2
      )
    )
    val coauthorFile = parsed.collect {
      case f: ParsedFile.RelationshipFile if f.edgeClass == EdgeClass.CoauthoredWith => f
    }.head
    assert(
      coauthorFile.columns.map(_.header) == Vector(
        ":ID",
        ":START_ID",
        ":END_ID",
        ":TYPE",
        "edgeId:String",
        "firstCollaborationYear:Int",
        "jointPublicationCount:Long",
        "lastCollaborationYear:Int",
        "policyVersion:String",
        "producerRunId:String",
        "runId:String",
        "sourceEvidence:String",
        "supportingWorksPointer:String",
        "windowEndYear:Int",
        "windowStartYear:Int"
      )
    )
  }

  test(
    "COAUTHORED_WITH is keyed by the core coauthorEdgeId with canonical endpoints and evidence"
  ) {
    val c = rels.filter(_.relType == "COAUTHORED_WITH")
    assert(c.size == 1)
    val r = c.head
    assert(r.id == F.edge.edgeId.value)
    assert(r.start == F.edge.researcherA.value && r.end == F.edge.researcherB.value)
    assert(PairOrder.isCanonical(r.start, r.end))
    def p(n: String) = r.properties(n).text
    assert(p("jointPublicationCount") == "2")
    assert(p("firstCollaborationYear") == "2020" && p("lastCollaborationYear") == "2021")
    assert(p("windowStartYear") == "2020" && p("windowEndYear") == "2022")
    assert(p("supportingWorksPointer") == F.supportingWorksArtifact.pointer)
    assert(p("sourceEvidence") == F.edge.edgeId.value)
  }

  test("the unresolved mention is a node with its evidence and no RESOLVES_TO") {
    val u = F.unresolvedAuthorship.mentionId.value
    val mention = nodes.find(_.id == u).get
    assert(mention.label == "AuthorMention")
    assert(mention.properties("resolution").text == "UNRESOLVED")
    assert(mention.properties("rawName").text == F.unresolvedRawName)
    assert(mention.properties("workId").text == F.workId(F.work2).value)
    assert(!rels.exists(r => r.start == u || r.end == u))
    assert(rels.count(_.relType == "RESOLVES_TO") == 5)
  }

  test("every non-coauthor relationship ID is the core graphEdgeId of its endpoints") {
    rels.filterNot(_.relType == "COAUTHORED_WITH").foreach { r =>
      val c = EdgeClass.values.find(_.wire == r.relType).get
      val expected = StableIds.graphEdgeId(
        c,
        r.start,
        r.end,
        r.properties("policyVersion").text,
        r.properties("sourceEvidence").text
      )
      assert(expected.map(_.value) == Right(r.id))
    }
    nodes.foreach(n => assert(n.properties("nodeId").text == n.id))
  }

  test("the edge-class status table covers all eight classes, and pending classes have no rows") {
    val bindings = EdgeClassBindings.all
    assert(bindings.map(_.edgeClass).toSet == EdgeClass.values.toSet)
    assert(bindings.size == 8)
    val status = bindings.map(b => b.edgeClass.wire -> b.status).toMap
    assert(status("COAUTHORED_WITH") == ClassStatus.PublishedContract)
    Vector("PUBLISHED_IN", "AFFILIATED_WITH", "HAS_TOPIC").foreach { c =>
      assert(status(c) == ClassStatus.PendingUpstream)
      assert(!rels.exists(_.relType == c))
    }
    Vector("AUTHORED", "RESOLVES_TO", "DERIVED_FROM", "SUPPORTED_BY").foreach(c =>
      assert(status(c) == ClassStatus.FixtureOnly)
    )
    assert(!nodes.exists(n => Set("Venue", "Institution", "Topic").contains(n.label)))
  }

  test("the serialized fixture validates") {
    assert(LoadValidation.validate(G.loadFiles, F.window, F.graphCounts, G.supportingMap).isEmpty)
  }

  test("records the input cannot represent are refused before any file is built") {
    val noResolution = F.authorships.head
    val bad = AuthorshipRecord
      .create(
        noResolution.workId,
        noResolution.mentionId,
        noResolution.position,
        noResolution.year,
        None,
        None,
        None,
        noResolution.provenance
      )
      .toOption
      .get
    val input = G.neptuneInput()
    val changed = input.copy(graph = input.graph.copy(authorships = bad +: F.authorships.tail))
    assert(LoadFileBuilder.build(changed).isLeft)
  }
}
