package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F

/** Each rejection is produced by changing the SERIALIZED files and validating the bytes again. */
class LoadValidationSpec extends AnyFunSuite {

  private lazy val parsed: Vector[ParsedFile] =
    G.loadFiles.map(f => LoadFileParser.parse(f.fileName, f.content).toOption.get)

  private def rowsOf(c: EdgeClass): Vector[RelationshipRow] =
    parsed.collect { case f: ParsedFile.RelationshipFile if f.edgeClass == c => f.rows }.flatten

  private def nodesOf(c: NodeClass): Vector[NodeRow] =
    parsed.collect { case f: ParsedFile.NodeFile if f.label == c => f.rows }.flatten

  private def withRelationships(c: EdgeClass, rows: Vector[RelationshipRow]): Vector[LoadFile] =
    G.loadFiles.map(f =>
      if (f.kind == FileKind.Relationships(c)) LoadFileBuilder.relationshipFile(c, rows) else f
    )

  private def withNodes(c: NodeClass, rows: Vector[NodeRow]): Vector[LoadFile] =
    G.loadFiles.map(f => if (f.kind == FileKind.Nodes(c)) LoadFileBuilder.nodeFile(c, rows) else f)

  private def problems(
      files: Vector[LoadFile],
      counts: SuppliedGraphCounts = F.graphCounts,
      supporting: Map[String, Vector[String]] = G.supportingMap
  ): Vector[String] = LoadValidation.validate(files, F.window, counts, supporting)

  private def assertRejected(files: Vector[LoadFile], needle: String): Unit = {
    val ps = problems(files)
    assert(ps.exists(_.contains(needle)), "expected '" + needle + "' in:\n" + ps.mkString("\n"))
  }

  private lazy val edge: RelationshipRow = rowsOf(EdgeClass.CoauthoredWith).head

  private def withEdge(props: (String, PropertyValue)*): Vector[LoadFile] =
    withRelationships(
      EdgeClass.CoauthoredWith,
      Vector(edge.copy(properties = edge.properties ++ props.toMap))
    )

  test("a missing endpoint is rejected") {
    val ghost = "scr1:" + "0" * 32
    val r = rowsOf(EdgeClass.Authored).head
    assertRejected(
      withRelationships(
        EdgeClass.Authored,
        rowsOf(EdgeClass.Authored).tail :+ r.copy(start = ghost)
      ),
      "missing start node"
    )
  }

  test("a self-pair is rejected") {
    assertRejected(
      withRelationships(EdgeClass.CoauthoredWith, Vector(edge.copy(end = edge.start))),
      "self-pair"
    )
  }

  test("swapped COAUTHORED_WITH endpoint order is rejected") {
    assertRejected(
      withRelationships(
        EdgeClass.CoauthoredWith,
        Vector(edge.copy(start = edge.end, end = edge.start))
      ),
      "non-canonical endpoints"
    )
  }

  test("a duplicate relationship ID is rejected") {
    val rs = rowsOf(EdgeClass.Authored)
    assertRejected(
      withRelationships(EdgeClass.Authored, rs :+ rs.head),
      "duplicate relationship ID"
    )
    val n = nodesOf(NodeClass.Work)
    assertRejected(withNodes(NodeClass.Work, n :+ n.head), "duplicate node ID")
  }

  test("collaboration years outside the window are rejected") {
    assertRejected(
      withEdge("lastCollaborationYear" -> PropertyValue.int(2023)),
      "outside the window"
    )
  }

  test("first collaboration year after the last is rejected") {
    assertRejected(
      withEdge(
        "firstCollaborationYear" -> PropertyValue.int(2021),
        "lastCollaborationYear" -> PropertyValue.int(2020)
      ),
      "is after lastCollaborationYear"
    )
  }

  test("a window other than the load window is rejected, and the ID no longer matches") {
    val ps = problems(withEdge("windowEndYear" -> PropertyValue.int(2023)))
    assert(ps.exists(_.contains("differs from the load window")))
    assert(ps.exists(_.contains("does not match core coauthorEdgeId")))
  }

  test("a weight that differs from the supporting-work count is rejected") {
    assertRejected(
      withEdge("jointPublicationCount" -> PropertyValue.long(3)),
      "differs from 2 supporting works"
    )
  }

  test("weights are never accumulated: a doubled weight on replay input is rejected") {
    val ps = problems(withEdge("jointPublicationCount" -> PropertyValue.long(4)))
    assert(ps.exists(_.contains("supplied weight 2 differs from the loaded 4")))
  }

  test("an unknown supporting work is rejected") {
    val ghost = "dblp:synthetic/phase7a/work-404"
    val ps = problems(
      G.loadFiles,
      supporting = Map(F.edge.edgeId.value -> Vector(F.workId(F.work1).value, ghost))
    )
    assert(ps.exists(_.contains("is not a loaded Work node")), ps.mkString("\n"))
  }

  test("a supporting work that one endpoint did not author is rejected") {
    val work3 = F.workId(F.work3).value
    val ps = problems(
      G.loadFiles,
      supporting = Map(F.edge.edgeId.value -> Vector(F.workId(F.work1).value, work3))
    )
    assert(ps.exists(_.contains("is not AUTHORED by both endpoints")), ps.mkString("\n"))
    assert(
      ps.exists(_.contains("lastCollaborationYear differs from the latest supporting year 2022"))
    )
  }

  test("a missing supporting-work set or pointer is rejected") {
    assert(
      problems(G.loadFiles, supporting = Map.empty).exists(_.contains("no supporting-work set"))
    )
    val noPointer = withRelationships(
      EdgeClass.CoauthoredWith,
      Vector(edge.copy(properties = edge.properties - "supportingWorksPointer"))
    )
    assert(problems(noPointer).exists(_.contains("missing property supportingWorksPointer")))
  }

  test("supplied counts that differ from the files are rejected") {
    val counts =
      SuppliedGraphCounts.create(3L, 3L, 6L, 0L, 1L, 2L, Vector(F.edge.edgeId -> 2L)).toOption.get
    val ps = problems(G.loadFiles, counts = counts)
    assert(ps.exists(_.startsWith("unresolvedMentions: supplied 0")))
    assert(ps.exists(_.startsWith("isolatedResearchers: supplied 2")))
  }

  test("a RESOLVES_TO from an unresolved mention is rejected") {
    val u = F.unresolvedAuthorship.mentionId.value
    val target = F.researcherId(F.alpha).value
    val sev = StableIds.sourceEvidenceDigest(Vector(F.work2.recordId)).toOption.get
    val id = StableIds
      .graphEdgeId(EdgeClass.ResolvesTo, u, target, F.ResolutionPolicy, sev)
      .toOption
      .get
      .value
    val rogue = RelationshipRow(
      id,
      u,
      target,
      "RESOLVES_TO",
      rowsOf(EdgeClass.ResolvesTo).head.properties ++ Map(
        "edgeId" -> PropertyValue.string(id),
        "sourceEvidence" -> PropertyValue.string(sev)
      )
    )
    assertRejected(
      withRelationships(EdgeClass.ResolvesTo, rowsOf(EdgeClass.ResolvesTo) :+ rogue),
      "whose resolution is UNRESOLVED"
    )
  }

  test("a relationship ID that is not the core formula is rejected") {
    val r = rowsOf(EdgeClass.DerivedFrom).head
    val wrong = "ge1:" + "f" * 32
    assertRejected(
      withRelationships(
        EdgeClass.DerivedFrom,
        rowsOf(EdgeClass.DerivedFrom).tail :+ r.copy(
          id = wrong,
          properties = r.properties + ("edgeId" -> PropertyValue.string(wrong))
        )
      ),
      "does not match the core graphEdgeId formula"
    )
  }

  test("wrong endpoint labels and node ID grammar are rejected") {
    val r = rowsOf(EdgeClass.Authored).head
    val reversed = r.copy(start = r.end, end = r.start)
    val ps =
      problems(withRelationships(EdgeClass.Authored, rowsOf(EdgeClass.Authored).tail :+ reversed))
    assert(ps.exists(_.contains("start label Work not allowed")))
    val w = nodesOf(NodeClass.Work).head
    val badId = w.copy(
      id = "not-a-work-id",
      properties = w.properties + ("nodeId" -> PropertyValue.string("not-a-work-id"))
    )
    assert(
      problems(withNodes(NodeClass.Work, nodesOf(NodeClass.Work).tail :+ badId))
        .exists(_.contains("not a Work ID"))
    )
  }

  private def textEdit(fileName: String)(f: String => String): Vector[LoadFile] =
    G.loadFiles.map { lf =>
      if (lf.fileName != fileName) lf
      else lf.copy(content = ByteContent.utf8(f(lf.content.decodeUtf8.toOption.get)))
    }

  test("byte-level defects in the serialized files are rejected") {
    assertRejected(
      textEdit("nodes-Work.csv")(_.replace("year:Int", "year:Float")),
      "not used by this contract"
    )
    assertRejected(textEdit("nodes-Work.csv")(_.replace(",2020\r\n", ",\r\n")), "empty field")
    assertRejected(
      textEdit("nodes-Work.csv")(_.replace(",2020\r\n", ",02020\r\n")),
      "not a canonical Int"
    )
    assertRejected(textEdit("nodes-Work.csv")(_.replace("\r\n", "\n")), "CRLF")
    assertRejected(
      textEdit("nodes-Work.csv")(_.replace(":ID,:LABEL", ":LABEL,:ID")),
      "must start with"
    )
    assertRejected(
      textEdit("nodes-Work.csv")(_.replace(",Work,", ",Topic,")),
      "label Topic in a Work file"
    )
    assertRejected(textEdit("nodes-Work.csv")(t => t + "extra\r\n"), "1 fields, header has")
  }

  test("a file of a pending class is refused") {
    val venue = LoadFile(
      FileKind.Nodes(NodeClass.Venue),
      ByteContent.utf8(
        ":ID,:LABEL,nodeId:String\r\nscv1:" + "a" * 32 + ",Venue,scv1:" + "a" * 32 + "\r\n"
      )
    )
    assertRejected(G.loadFiles :+ venue, "pending upstream")
  }

  // ---- N2: producerRunId is carried by the builder but not required by the validator ----------

  test(
    "N2 current behavior: files without producerRunId pass validation (requirement pending D-2)"
  ) {
    val stripped = parsed.map {
      case f: ParsedFile.NodeFile =>
        LoadFileBuilder.nodeFile(
          f.label,
          f.rows.map(r => r.copy(properties = r.properties - "producerRunId"))
        )
      case f: ParsedFile.RelationshipFile =>
        LoadFileBuilder.relationshipFile(
          f.edgeClass,
          f.rows.map(r => r.copy(properties = r.properties - "producerRunId"))
        )
    }
    assert(G.loadFiles.exists(_.content.decodeUtf8.toOption.get.contains("producerRunId")))
    assert(!stripped.exists(_.content.decodeUtf8.toOption.get.contains("producerRunId")))
    assert(
      LoadValidation.validate(
        stripped,
        F.window,
        F.graphCounts,
        G.supportingMap,
        Some(LoadIdentity(F.runId, F.ResolutionPolicy))
      ) == Vector.empty
    )
    Vector(
      LoadValidation.CoauthorProperties,
      LoadValidation.RequiredRelationshipProperties
    ).foreach(ps => assert(!ps.contains("producerRunId")))
    assert(LoadValidation.RequiredNodeProperties.values.forall(!_.contains("producerRunId")))
  }
}
