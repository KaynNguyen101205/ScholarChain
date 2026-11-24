package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.InMemoryObjectStore

/** SR1 repairs of the Neptune load: one policy per load (R1 F1), the load run and the producer run
  * as two properties (R1 F1), one definition of an unresolved mention (R1 F2), manifest row counts
  * from parsed rows (R1 F6, T1), and a supportingWorksPointer that must be an artifact pointer.
  */
class LoadProvenanceSpec extends AnyFunSuite {

  private def ok[A](e: Either[?, A]): A = e.fold(err => fail(err.toString), identity)

  private val OtherPolicy = "synthetic-resolution-policy-v2"

  private val run2: RunId =
    ok(RunId.format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-2")).take(RunId.ByteLength)))

  private def backend() = {
    val objects = new InMemoryObjectStore
    val graph = new InMemoryNeptune(objects)
    (
      objects,
      graph,
      new NeptuneGraphLoader(objects, TestSupport.zones, graph, graph, TestSupport.timing().retrier)
    )
  }

  private def buildProblems(input: NeptuneLoadInput): Vector[String] =
    LoadFileBuilder.build(input).left.getOrElse(Vector.empty)

  private def assertRefused(input: NeptuneLoadInput, needle: String): Unit = {
    val ps = buildProblems(input)
    assert(ps.exists(_.contains(needle)), "expected '" + needle + "' in:\n" + ps.mkString("\n"))
    val (objects, graph, loader) = backend()
    val r = loader.load(input)
    assert(!r.loaded)
    assert(objects.putCallCount == 0 && graph.jobHistory.isEmpty, "an invalid load stages nothing")
  }

  private def withGraph(g: GraphLoadInput, counts: SuppliedGraphCounts = F.graphCounts) =
    G.neptuneInput().copy(graph = g, counts = counts)

  private def authorship(a: AuthorshipRecord, outcome: Option[MatchOutcome], p: Provenance) =
    ok(
      AuthorshipRecord.create(
        a.workId,
        a.mentionId,
        a.position,
        a.year,
        if (outcome.contains(MatchOutcome.Accepted)) a.researcherId else None,
        outcome,
        if (outcome.contains(MatchOutcome.Accepted)) a.confidence else None,
        p
      )
    )

  private def edgeUnder(policy: String, provenance: Provenance): CoauthorEdge = {
    val e = F.edge
    ok(
      CoauthorEdge.create(
        ok(StableIds.coauthorEdgeId(e.researcherA, e.researcherB, F.window, policy)),
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        e.jointPublicationCount,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        e.supportingWorksPointer,
        None,
        policy,
        provenance
      )
    )
  }

  private def withEdge(e: CoauthorEdge): NeptuneLoadInput =
    withGraph(
      F.graphInput.copy(
        edges = Vector(e),
        supportingWorks = Vector(SupportingWorks(e.edgeId, F.supportingWorks.workIds))
      ),
      ok(SuppliedGraphCounts.create(3L, 3L, 6L, 1L, 1L, 1L, Vector(e.edgeId -> 2L)))
    )

  private def edgeSources = Vector(F.work1.recordId, F.work2.recordId)

  // ---- F1: policy ------------------------------------------------------------------------------

  test("a coauthor edge produced under another policy is refused, and the load stages nothing") {
    assertRefused(
      withEdge(edgeUnder(OtherPolicy, F.provenanceWith(edgeSources, policy = Some(OtherPolicy)))),
      "policy " + OtherPolicy + " differs from the load's policyRevision " + F.ResolutionPolicy
    )
  }

  test("an edge whose provenance policy differs from its own policyVersion is refused") {
    assertRefused(
      withEdge(
        edgeUnder(F.ResolutionPolicy, F.provenanceWith(edgeSources, policy = Some(OtherPolicy)))
      ),
      "provenance policy " + OtherPolicy + " differs from its policyVersion"
    )
  }

  test("an authorship produced under another policy, or under no stated policy, is refused") {
    val a = F.authorships.head
    val other =
      authorship(a, a.resolution, F.provenanceWith(Vector("x"), policy = Some(OtherPolicy)))
    assertRefused(
      withGraph(F.graphInput.copy(authorships = other +: F.authorships.tail)),
      "authorship " + a.mentionId.value + ": policy " + OtherPolicy
    )
    val none = authorship(a, a.resolution, F.provenanceWith(Vector("x"), policy = None))
    assertRefused(
      withGraph(F.graphInput.copy(authorships = none +: F.authorships.tail)),
      "provenance states no policyVersion"
    )
  }

  test("a researcher produced under another policy is refused") {
    val r = F.researchers.head
    val other = ok(
      CanonicalResearcher.create(
        r.researcherId,
        r.displayName,
        r.nameVariants,
        r.externalIds,
        r.identityBasis,
        r.anchorKey,
        r.identityConfidence,
        r.supersededIds,
        F.provenanceWith(Vector("x"), policy = Some(OtherPolicy))
      )
    )
    assertRefused(
      withGraph(F.graphInput.copy(researchers = other +: F.researchers.tail)),
      "researcher " + r.researcherId.value + ": policy " + OtherPolicy
    )
  }

  test("serialized policyVersion or runId that differ from the load identity are rejected") {
    val identity = Some(LoadIdentity(F.runId, F.ResolutionPolicy))
    val clean =
      LoadValidation.validate(G.loadFiles, F.window, F.graphCounts, G.supportingMap, identity)
    assert(clean.isEmpty, clean)
    val other =
      LoadValidation.validate(
        G.loadFiles,
        F.window,
        F.graphCounts,
        G.supportingMap,
        Some(LoadIdentity(run2, OtherPolicy))
      )
    assert(other.exists(_.contains("differs from the load run " + run2.value)))
    assert(other.exists(_.contains("differs from the load's policyRevision " + OtherPolicy)))
    val parsed = G.loadFiles.map(f => ok(LoadFileParser.parse(f.fileName, f.content)))
    val edge = parsed
      .collect {
        case f: ParsedFile.RelationshipFile if f.edgeClass == EdgeClass.CoauthoredWith => f.rows
      }
      .flatten
      .head
    val forged = G.loadFiles.map(f =>
      if (f.kind == FileKind.Relationships(EdgeClass.CoauthoredWith))
        LoadFileBuilder.relationshipFile(
          EdgeClass.CoauthoredWith,
          Vector(
            edge.copy(properties =
              edge.properties + ("producerRunId" -> PropertyValue.string("forged"))
            )
          )
        )
      else f
    )
    val ps = LoadValidation.validate(forged, F.window, F.graphCounts, G.supportingMap)
    assert(ps.exists(_.contains("producerRunId forged is not a core run ID")), ps)
  }

  // ---- F1: load run and producer run -----------------------------------------------------------

  test("every element carries the load run as runId and its record's run as producerRunId") {
    val input = G.neptuneInput(run2)
    val (_, graph, loader) = backend()
    val r = loader.load(input)
    assert(r.loaded, r.state)
    val elements =
      graph.allNodes.map(n => (n.label, n.properties)) ++
        graph.allRelationships.map(x => (x.relType, x.properties))
    elements.foreach { case (cls, props) =>
      props.get("runId").foreach(v => assert(v.text == run2.value, cls))
      props.get("producerRunId").foreach(v => assert(v.text == F.runId.value, cls))
    }
    val withProducer = elements.filter(_._2.contains("producerRunId")).map(_._1).distinct.toSet
    assert(
      withProducer == Set(
        "Researcher",
        "Work",
        "AuthorMention",
        "AUTHORED",
        "RESOLVES_TO",
        "COAUTHORED_WITH"
      )
    )
    val edge = graph.allRelationships.find(_.relType == "COAUTHORED_WITH").get
    assert(edge.properties("runId").text == run2.value)
    assert(edge.properties("producerRunId").text == F.edge.provenance.runId.value)
    assert(r.manifest.get.runId == run2)
  }

  // ---- F2: one definition of an unresolved mention ---------------------------------------------

  private def unresolvedAs(outcome: MatchOutcome): GraphLoadInput = {
    val u = F.unresolvedAuthorship
    val changed = authorship(u, Some(outcome), u.provenance)
    F.graphInput.copy(authorships =
      F.authorships.map(a => if (a.mentionId == u.mentionId) changed else a)
    )
  }

  test(
    "a CONFLICT or REJECTED mention counts as unresolved in both checks, and the load is valid"
  ) {
    Vector(MatchOutcome.Conflict, MatchOutcome.Rejected, MatchOutcome.Unresolved).foreach {
      outcome =>
        val g = unresolvedAs(outcome)
        assert(GraphCountCheck.problems(F.graphCounts, g).isEmpty, outcome)
        val input = withGraph(g)
        val files = ok(LoadFileBuilder.build(input))
        val problems = LoadValidation.validate(
          files,
          F.window,
          F.graphCounts,
          G.supportingMap,
          Some(LoadIdentity(F.runId, F.ResolutionPolicy))
        )
        assert(problems.isEmpty, outcome.wire + ": " + problems.mkString("; "))
        val (_, graph, loader) = backend()
        assert(loader.load(input).loaded, outcome)
        val mentionId = F.unresolvedAuthorship.mentionId.value
        assert(
          graph.allNodes.find(_.id == mentionId).get.properties("resolution").text == outcome.wire
        )
        assert(!graph.allRelationships.exists(r => r.start == mentionId || r.end == mentionId))
    }
  }

  test("a supplied unresolved count that leaves out CONFLICT is reported by both checks") {
    val g = unresolvedAs(MatchOutcome.Conflict)
    val zero = ok(SuppliedGraphCounts.create(3L, 3L, 6L, 0L, 1L, 1L, Vector(F.edge.edgeId -> 2L)))
    assert(GraphCountCheck.problems(zero, g).exists(_.startsWith("unresolvedMentions")))
    val files = ok(LoadFileBuilder.build(withGraph(g)))
    val ps = LoadValidation.validate(files, F.window, zero, G.supportingMap)
    assert(ps.exists(_.startsWith("unresolvedMentions")), ps)
    assert(UnresolvedMentions.Wires == Set("UNRESOLVED", "REJECTED", "CONFLICT"))
  }

  test("a mention resolution that is not a core match outcome is rejected") {
    val parsed = G.loadFiles.map(f => ok(LoadFileParser.parse(f.fileName, f.content)))
    val mentions = parsed.collect {
      case f: ParsedFile.NodeFile if f.label == NodeClass.AuthorMention => f.rows
    }.flatten
    val u = F.unresolvedAuthorship.mentionId.value
    val forged = G.loadFiles.map(f =>
      if (f.kind == FileKind.Nodes(NodeClass.AuthorMention))
        LoadFileBuilder.nodeFile(
          NodeClass.AuthorMention,
          mentions.map(m =>
            if (m.id == u)
              m.copy(properties = m.properties + ("resolution" -> PropertyValue.string("MAYBE")))
            else m
          )
        )
      else f
    )
    val ps = LoadValidation.validate(forged, F.window, F.graphCounts, G.supportingMap)
    assert(ps.exists(_.contains("resolution MAYBE is not a core match outcome")), ps)
  }

  // ---- supportingWorksPointer syntax -----------------------------------------------------------

  test("a supportingWorksPointer that is not an artifact pointer is rejected") {
    val e = F.edge
    val bad = ok(
      CoauthorEdge.create(
        e.edgeId,
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        e.jointPublicationCount,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        Some("s3-bucket-path/somewhere"),
        None,
        e.policyVersion,
        e.provenance
      )
    )
    val files = ok(LoadFileBuilder.build(withGraph(F.graphInput.copy(edges = Vector(bad)))))
    val ps = LoadValidation.validate(files, F.window, F.graphCounts, G.supportingMap)
    assert(ps.exists(_.contains("supportingWorksPointer is not an artifact pointer")), ps)
  }

  // ---- F6: manifest row counts from parsed rows ------------------------------------------------

  test("manifest row counts come from parsed rows when a quoted title holds line breaks") {
    val w = F.works.head
    val title = "Synthetic title\r\nwith a CRLF\nand an LF"
    val changed = ok(
      WorkRecord.create(
        w.workId,
        w.source,
        w.sourceRecordId,
        title,
        w.normalizedTitle,
        w.year,
        w.venueId,
        w.doi,
        w.arxivId,
        w.recordType,
        w.sourceUrls,
        w.authors,
        w.abstractTextRef,
        w.provenance
      )
    )
    val input = withGraph(F.graphInput.copy(works = changed +: F.works.tail))
    val (_, graph, loader) = backend()
    val (files, manifest) = ok(loader.prepare(input))
    val work = files.find(_.fileName == "nodes-Work.csv").get
    assert(work.content.decodeUtf8.toOption.get.count(_ == '\n') > 4, "the field holds line breaks")
    files.foreach { f =>
      val rows = ok(LoadFileParser.parse(f.fileName, f.content)) match {
        case ParsedFile.NodeFile(_, _, rs)         => rs.size.toLong
        case ParsedFile.RelationshipFile(_, _, rs) => rs.size.toLong
      }
      assert(manifest.files.find(_.fileName == f.fileName).get.rowCount == rows, f.fileName)
    }
    assert(manifest.files.find(_.fileName == "nodes-Work.csv").get.rowCount == 3L)
    val r = loader.load(input)
    assert(r.loaded, r.state)
    assert(graph.allNodes.find(_.id == w.workId.value).get.properties("title").text == title)
  }
}
