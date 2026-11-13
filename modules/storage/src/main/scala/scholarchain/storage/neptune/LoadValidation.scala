package scholarchain.storage.neptune

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.ArtifactId

/** The run and policy a load claims. When given, every serialized `runId` must equal the load run
  * and every serialized `policyVersion` the load's policy revision.
  */
final case class LoadIdentity(runId: RunId, policyRevision: String)

/** Validates load files AFTER they were serialized, by parsing their bytes back. Every rule runs on
  * the parsed rows, so the check covers exactly what the loader would read.
  *
  * Rules: the files parse (headers, system columns, typed property columns, UTF-8, RFC 4180); each
  * label or type appears in one file; required properties are present; node IDs follow the core
  * grammar of their label and equal the `nodeId` property; relationship IDs equal `edgeId` and the
  * core formula; no duplicate node or relationship ID; endpoints exist with allowed labels; no
  * self-pair; COAUTHORED_WITH has canonical endpoint order, the load window, years with
  * `windowStart <= first <= last <= windowEnd`, a weight equal to its complete supporting-work set,
  * supporting works that are loaded Work nodes inside the window and AUTHORED by both endpoints,
  * and first and last years equal to the earliest and latest supporting years; a
  * `supportingWorksPointer` that parses as an artifact pointer; a mention `resolution` that is a
  * core outcome; an unresolved mention has no RESOLVES_TO; `runId` and `producerRunId` that parse
  * as core run IDs; with a [[LoadIdentity]], `runId` equal to the load run and `policyVersion`
  * equal to the load's policy revision on every element; and the supplied counts agree with the
  * rows, where `unresolvedMentions` counts the [[UnresolvedMentions]] outcomes (UNRESOLVED,
  * REJECTED and CONFLICT).
  *
  * Not checked here: that the pointer RESOLVES. The supporting-work set comes from the caller
  * (`supporting`); resolution through a published S3 run is checked by `S3RunReader` at evidence
  * time.
  */
object LoadValidation {

  val RequiredNodeProperties: Map[NodeClass, Vector[String]] = Map(
    NodeClass.Researcher -> Vector(
      "displayName",
      "identityBasis",
      "nodeId",
      "policyVersion",
      "runId"
    ),
    NodeClass.Work -> Vector("nodeId", "runId", "source", "sourceRecordId", "year"),
    NodeClass.AuthorMention -> Vector(
      "nodeId",
      "policyVersion",
      "position",
      "resolution",
      "runId",
      "workId"
    ),
    NodeClass.DatasetSnapshot -> Vector("nodeId", "snapshot", "source"),
    NodeClass.TextChunk -> Vector("documentType", "entityId", "nodeId", "textHash", "textPointer")
  )

  val CoauthorProperties: Vector[String] = Vector(
    "edgeId",
    "firstCollaborationYear",
    "jointPublicationCount",
    "lastCollaborationYear",
    "policyVersion",
    "runId",
    "sourceEvidence",
    "supportingWorksPointer",
    "windowEndYear",
    "windowStartYear"
  )

  val RequiredRelationshipProperties: Vector[String] =
    Vector("edgeId", "policyVersion", "runId", "sourceEvidence")

  def validate(
      files: Vector[LoadFile],
      window: TimeWindow,
      counts: SuppliedGraphCounts,
      supporting: Map[String, Vector[String]],
      loadIdentity: Option[LoadIdentity] = None
  ): Vector[String] = {
    val parsed = files.map(f => LoadFileParser.parse(f.fileName, f.content))
    val parseErrors = parsed.collect { case Left(e) => e }.flatten
    if (parseErrors.nonEmpty) parseErrors
    else
      validateParsed(
        parsed.collect { case Right(p) => p },
        window,
        counts,
        supporting,
        loadIdentity
      )
  }

  def validateParsed(
      files: Vector[ParsedFile],
      window: TimeWindow,
      counts: SuppliedGraphCounts,
      supporting: Map[String, Vector[String]],
      loadIdentity: Option[LoadIdentity] = None
  ): Vector[String] = {
    val out = Vector.newBuilder[String]
    val nodeFiles = files.collect { case f: ParsedFile.NodeFile => f }
    val relFiles = files.collect { case f: ParsedFile.RelationshipFile => f }
    val labels = nodeFiles.map(_.label)
    val types = relFiles.map(_.edgeClass)
    if (labels.distinct.size != labels.size) out += "a node label appears in more than one file"
    if (types.distinct.size != types.size)
      out += "a relationship type appears in more than one file"

    // ---- nodes ---------------------------------------------------------------------------------
    nodeFiles.foreach { f =>
      if (!EdgeClassBindings.loadedNodeClasses.contains(f.label))
        out += f.label.wire + ": node class is pending upstream and is not loaded"
      val present = f.columns.collect { case Column.Property(n, _) => n }.toSet
      RequiredNodeProperties
        .getOrElse(f.label, Vector.empty)
        .filterNot(present.contains)
        .foreach(p => out += "nodes-" + f.label.wire + ": missing property " + p)
    }
    val nodes = nodeFiles.flatMap(_.rows)
    val nodeIds = nodes.map(_.id)
    nodeIds
      .groupBy(identity)
      .collect { case (id, xs) if xs.size > 1 => id }
      .toVector
      .sorted
      .foreach(id => out += id + ": duplicate node ID")
    nodes.foreach { n =>
      NodeClass.values.find(_.wire == n.label).foreach { c =>
        IdGrammar
          .nodeIdProblem(c, n.id)
          .foreach(m => out += n.id + ": not a " + c.wire + " ID: " + m)
      }
      if (!n.properties.get("nodeId").map(_.text).contains(n.id))
        out += n.id + ": nodeId property must equal :ID"
    }
    val labelOf: Map[String, String] = nodes.map(n => n.id -> n.label).toMap
    val nodeById: Map[String, NodeRow] = nodes.map(n => n.id -> n).toMap

    // ---- relationships -------------------------------------------------------------------------
    relFiles.foreach { f =>
      if (!EdgeClassBindings.endpoints.contains(f.edgeClass))
        out += f.edgeClass.wire + ": edge class is pending upstream and is not loaded"
      val present = f.columns.collect { case Column.Property(n, _) => n }.toSet
      val required =
        if (f.edgeClass == EdgeClass.CoauthoredWith) CoauthorProperties
        else RequiredRelationshipProperties
      required
        .filterNot(present.contains)
        .foreach(p => out += "relationships-" + f.edgeClass.wire + ": missing property " + p)
    }
    val rels = relFiles.flatMap(f => f.rows.map(r => (f.edgeClass, r)))
    rels
      .map(_._2.id)
      .groupBy(identity)
      .collect { case (id, xs) if xs.size > 1 => id }
      .toVector
      .sorted
      .foreach(id => out += id + ": duplicate relationship ID")

    def prop(r: RelationshipRow, name: String): Option[String] = r.properties.get(name).map(_.text)
    def num(r: RelationshipRow, name: String): Option[Long] =
      r.properties.get(name).flatMap(PropertyValue.asLong)

    rels.foreach { case (edgeClass, r) =>
      if (!prop(r, "edgeId").contains(r.id)) out += r.id + ": edgeId property must equal :ID"
      if (r.start == r.end) out += r.id + ": self-pair " + r.start
      val (starts, ends) =
        EdgeClassBindings.endpoints.getOrElse(
          edgeClass,
          (Set.empty[NodeClass], Set.empty[NodeClass])
        )
      labelOf.get(r.start) match {
        case None    => out += r.id + ": missing start node " + r.start
        case Some(l) =>
          if (!starts.exists(_.wire == l)) out += r.id + ": start label " + l + " not allowed"
      }
      labelOf.get(r.end) match {
        case None    => out += r.id + ": missing end node " + r.end
        case Some(l) =>
          if (!ends.exists(_.wire == l)) out += r.id + ": end label " + l + " not allowed"
      }
      if (edgeClass != EdgeClass.CoauthoredWith) {
        val expected = for {
          policy <- prop(r, "policyVersion")
          sev <- prop(r, "sourceEvidence")
          id <- StableIds.graphEdgeId(edgeClass, r.start, r.end, policy, sev).toOption
        } yield id.value
        if (!expected.contains(r.id))
          out += r.id + ": relationship ID does not match the core graphEdgeId formula"
      }
    }

    // ---- provenance: load run, producer run and policy --------------------------------------------
    val elements: Vector[(String, Map[String, PropertyValue])] =
      nodes.map(n => n.id -> n.properties) ++ rels.map { case (_, r) => r.id -> r.properties }
    elements.foreach { case (id, props) =>
      Vector("runId", "producerRunId").foreach { name =>
        props.get(name).map(_.text).foreach { v =>
          if (RunId.parse(v).isLeft) out += id + ": " + name + " " + v + " is not a core run ID"
        }
      }
      loadIdentity.foreach { expected =>
        props.get("runId").map(_.text).filter(_ != expected.runId.value).foreach { v =>
          out += id + ": runId " + v + " differs from the load run " + expected.runId.value
        }
        props.get("policyVersion").map(_.text).filter(_ != expected.policyRevision).foreach { v =>
          out += id + ": policyVersion " + v + " differs from the load's policyRevision " +
            expected.policyRevision
        }
      }
    }

    // ---- mention resolutions and unresolved mentions ---------------------------------------------
    nodes.filter(_.label == NodeClass.AuthorMention.wire).foreach { n =>
      n.properties.get("resolution").map(_.text).foreach { v =>
        if (!MatchOutcome.values.exists(_.wire == v))
          out += n.id + ": resolution " + v + " is not a core match outcome"
      }
    }
    rels.collect { case (EdgeClass.ResolvesTo, r) => r }.foreach { r =>
      nodeById.get(r.start).flatMap(_.properties.get("resolution")).map(_.text) match {
        case Some("ACCEPTED") => ()
        case other            =>
          out += r.id + ": RESOLVES_TO from mention " + r.start + " whose resolution is " +
            other.getOrElse("<none>")
      }
    }

    // ---- COAUTHORED_WITH -----------------------------------------------------------------------
    val authored: Set[(String, String)] =
      rels.collect { case (EdgeClass.Authored, r) => (r.start, r.end) }.toSet
    val workYear: Map[String, Long] = nodes
      .filter(_.label == NodeClass.Work.wire)
      .flatMap(n => n.properties.get("year").flatMap(PropertyValue.asLong).map(n.id -> _))
      .toMap
    val coauthor = rels.collect { case (EdgeClass.CoauthoredWith, r) => r }
    coauthor.foreach { r =>
      val id = r.id
      PairOrder.problem(r.start, r.end).foreach(m => out += id + ": non-canonical endpoints: " + m)
      if (!prop(r, "sourceEvidence").contains(id))
        out += id + ": sourceEvidence must equal the coauthor edge ID"
      val start = num(r, "windowStartYear")
      val end = num(r, "windowEndYear")
      val first = num(r, "firstCollaborationYear")
      val last = num(r, "lastCollaborationYear")
      val weight = num(r, "jointPublicationCount")
      if (!start.contains(window.startYear.toLong) || !end.contains(window.endYear.toLong))
        out += id + ": window " + start.getOrElse("?") + "-" + end.getOrElse("?") +
          " differs from the load window " + window.startYear + "-" + window.endYear
      for (s <- start; e <- end; f <- first; l <- last) {
        if (f > l)
          out += id + ": firstCollaborationYear " + f + " is after lastCollaborationYear " + l
        if (f < s || f > e || l < s || l > e) out += id + ": collaboration years outside the window"
      }
      val expectedId = for {
        a <- ResearcherId.parse(r.start).toOption
        b <- ResearcherId.parse(r.end).toOption
        s <- start
        e <- end
        w <- TimeWindow.create(s.toInt, e.toInt).toOption
        policy <- prop(r, "policyVersion")
        ce <- StableIds.coauthorEdgeId(a, b, w, policy).toOption
      } yield ce.value
      if (PairOrder.problem(r.start, r.end).isEmpty && !expectedId.contains(id))
        out += id + ": relationship ID does not match core coauthorEdgeId"
      prop(r, "supportingWorksPointer") match {
        case None | Some("") => out += id + ": no supportingWorksPointer"
        case Some(p)         =>
          ArtifactId.fromPointer(p).left.foreach { e =>
            out += id + ": supportingWorksPointer is not an artifact pointer: " + e.mkString("; ")
          }
      }
      supporting.get(id) match {
        case None        => out += id + ": no supporting-work set"
        case Some(works) =>
          if (!weight.contains(works.size.toLong))
            out += id + ": jointPublicationCount " + weight.getOrElse("?") + " differs from " +
              works.size + " supporting works"
          if (works.distinct.size != works.size) out += id + ": duplicate supporting work"
          val years = works.flatMap { w =>
            workYear.get(w) match {
              case None =>
                out += id + ": supporting work " + w + " is not a loaded Work node"
                None
              case some =>
                if (!authored.contains((r.start, w)) || !authored.contains((r.end, w)))
                  out += id + ": supporting work " + w + " is not AUTHORED by both endpoints"
                some
            }
          }
          if (years.nonEmpty) {
            if (years.exists(y => y < window.startYear || y > window.endYear))
              out += id + ": a supporting work lies outside the window"
            if (!first.contains(years.min))
              out += id + ": firstCollaborationYear differs from the earliest supporting year " +
                years.min
            if (!last.contains(years.max))
              out += id + ": lastCollaborationYear differs from the latest supporting year " +
                years.max
          }
      }
    }

    // ---- supplied counts -----------------------------------------------------------------------
    def same(name: String, supplied: Long, actual: Long): Unit =
      if (supplied != actual) out += name + ": supplied " + supplied + ", load files hold " + actual
    val researcherIds = nodes.filter(_.label == NodeClass.Researcher.wire).map(_.id)
    val endpointIds = coauthor.flatMap(r => Vector(r.start, r.end)).toSet
    val mentionRows = nodes.filter(_.label == NodeClass.AuthorMention.wire)
    same("researcherNodes", counts.researcherNodes, researcherIds.size.toLong)
    same("workNodes", counts.workNodes, workYear.size.toLong)
    same("mentionNodes", counts.mentionNodes, mentionRows.size.toLong)
    same(
      "unresolvedMentions",
      counts.unresolvedMentions,
      mentionRows
        .count(
          _.properties.get("resolution").exists(v => UnresolvedMentions.isUnresolvedWire(v.text))
        )
        .toLong
    )
    same("coauthorEdges", counts.coauthorEdges, coauthor.size.toLong)
    same(
      "isolatedResearchers",
      counts.isolatedResearchers,
      researcherIds.count(r => !endpointIds.contains(r)).toLong
    )
    val weights = coauthor.map(r => r.id -> num(r, "jointPublicationCount")).toMap
    counts.edgeWeights.foreach { case (edgeId, w) =>
      weights.get(edgeId.value) match {
        case None     => out += edgeId.value + ": supplied weight for an edge that is not loaded"
        case Some(lw) =>
          if (!lw.contains(w))
            out += edgeId.value + ": supplied weight " + w + " differs from the loaded " +
              lw.getOrElse("?")
      }
    }
    out.result()
  }
}
