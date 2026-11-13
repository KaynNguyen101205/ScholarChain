package scholarchain.storage.neptune

import scholarchain.domain.*
import scholarchain.storage.common.*

/** One node row of a load file. `properties` excludes the system columns. */
final case class NodeRow(id: String, label: String, properties: Map[String, PropertyValue])

/** One relationship row. Relationships are stored directed `start -> end`; for the undirected
  * COAUTHORED_WITH class `start < end` under unsigned UTF-8, and queries match it without
  * direction.
  */
final case class RelationshipRow(
    id: String,
    start: String,
    end: String,
    relType: String,
    properties: Map[String, PropertyValue]
)

/** What one file holds: the nodes of one label or the relationships of one type. */
enum FileKind {
  case Nodes(label: NodeClass)
  case Relationships(edgeClass: EdgeClass)

  def fileName: String = this match {
    case Nodes(l)         => "nodes-" + l.wire + ".csv"
    case Relationships(e) => "relationships-" + e.wire + ".csv"
  }
}

object FileKind {
  def fromFileName(name: String): Option[FileKind] =
    NodeClass.values
      .map(Nodes(_))
      .find(_.fileName == name)
      .orElse(EdgeClass.values.map(Relationships(_)).find(_.fileName == name))
}

/** One serialized load file: its name, kind and exact bytes. */
final case class LoadFile(kind: FileKind, content: ByteContent) {
  def fileName: String = kind.fileName
}

/** A load file parsed back from its bytes. */
enum ParsedFile {
  case NodeFile(label: NodeClass, columns: Vector[Column], rows: Vector[NodeRow])
  case RelationshipFile(
      edgeClass: EdgeClass,
      columns: Vector[Column],
      rows: Vector[RelationshipRow]
  )
}

/** Parses the serialized files. Layout rules (storage-local): a node file's header is `:ID,:LABEL`
  * then property columns in unsigned UTF-8 order; a relationship file's header is
  * `:ID,:START_ID,:END_ID,:TYPE` then property columns in that order; one label or type per file,
  * named as [[FileKind.fileName]]; no empty field; every row as wide as the header.
  */
object LoadFileParser {

  private val NodeSystem = Vector(Column.Id, Column.Label)
  private val RelSystem = Vector(Column.Id, Column.StartId, Column.EndId, Column.Type)

  private def header(
      fileName: String,
      cells: Vector[String]
  ): Either[Vector[String], Vector[Column]] = {
    val parsed = cells.map(Column.parse)
    val errors = parsed.collect { case Left(m) => fileName + " header: " + m }
    if (errors.nonEmpty) Left(errors)
    else {
      val columns = parsed.collect { case Right(c) => c }
      val names = columns.map(_.header)
      val propNames = columns.collect { case Column.Property(n, _) => n }
      val dup =
        if (propNames.distinct.size != propNames.size || names.distinct.size != names.size)
          Vector(fileName + " header: a column appears twice")
        else Vector.empty
      if (dup.nonEmpty) Left(dup) else Right(columns)
    }
  }

  private def layout(
      fileName: String,
      columns: Vector[Column],
      system: Vector[Column]
  ): Vector[String] = {
    val props = columns.drop(system.size)
    val names = props.collect { case Column.Property(n, _) => n }
    Vector(
      Option.when(columns.take(system.size) != system)(
        fileName + " header: must start with " + system.map(_.header).mkString(",")
      ),
      Option.when(names.size != props.size)(
        fileName + " header: system columns may appear only at the start"
      ),
      Option.when(names.size == props.size && !UnsignedUtf8.isStrictlyAscending(names))(
        fileName + " header: property columns must be in unsigned UTF-8 order"
      )
    ).flatten
  }

  private def properties(
      fileName: String,
      line: Int,
      columns: Vector[Column],
      fields: Vector[String],
      from: Int
  ): Either[Vector[String], Map[String, PropertyValue]] = {
    val pairs = columns.drop(from).zip(fields.drop(from)).map {
      case (Column.Property(name, t), text) =>
        PropertyValue
          .parse(t, text)
          .left
          .map(m => fileName + " line " + line + " " + name + ": " + m)
          .map(name -> _)
      case (other, _) => Left(fileName + " line " + line + ": unexpected column " + other.header)
    }
    val errors = pairs.collect { case Left(m) => m }
    if (errors.nonEmpty) Left(errors) else Right(pairs.collect { case Right(p) => p }.toMap)
  }

  def parse(fileName: String, content: ByteContent): Either[Vector[String], ParsedFile] =
    FileKind.fromFileName(fileName) match {
      case None       => Left(Vector(fileName + ": not a load file name of this contract"))
      case Some(kind) =>
        Csv.parseBytes(content).left.map(m => Vector(fileName + ": " + m)).flatMap { records =>
          if (records.size < 2) Left(Vector(fileName + ": a load file needs a header and a row"))
          else
            header(fileName, records.head).flatMap { columns =>
              val body = records.tail.zipWithIndex.map { case (r, i) => (r, i + 2) }
              val widths = body.collect {
                case (r, line) if r.size != columns.size =>
                  fileName + " line " + line + ": " + r.size + " fields, header has " + columns.size
              }
              val empties = body.flatMap { case (r, line) =>
                r.zipWithIndex.collect {
                  case (f, i) if f.isEmpty && r.size == columns.size =>
                    fileName + " line " + line + ": empty field in column " + columns(i).header
                }
              }
              if (widths.nonEmpty || empties.nonEmpty) Left(widths ++ empties)
              else
                kind match {
                  case FileKind.Nodes(label) =>
                    val problems = layout(fileName, columns, NodeSystem)
                    if (problems.nonEmpty) Left(problems)
                    else {
                      val rows = body.map { case (r, line) =>
                        properties(fileName, line, columns, r, 2).flatMap { props =>
                          if (r(1) != label.wire)
                            Left(
                              Vector(
                                fileName + " line " + line + ": label " + r(1) + " in a " +
                                  label.wire + " file"
                              )
                            )
                          else Right(NodeRow(r(0), r(1), props))
                        }
                      }
                      val errors = rows.collect { case Left(e) => e }.flatten
                      if (errors.nonEmpty) Left(errors)
                      else
                        Right(
                          ParsedFile.NodeFile(label, columns, rows.collect { case Right(x) => x })
                        )
                    }
                  case FileKind.Relationships(edgeClass) =>
                    val problems = layout(fileName, columns, RelSystem)
                    if (problems.nonEmpty) Left(problems)
                    else {
                      val rows = body.map { case (r, line) =>
                        properties(fileName, line, columns, r, 4).flatMap { props =>
                          if (r(3) != edgeClass.wire)
                            Left(
                              Vector(
                                fileName + " line " + line + ": type " + r(3) + " in a " +
                                  edgeClass.wire + " file"
                              )
                            )
                          else Right(RelationshipRow(r(0), r(1), r(2), r(3), props))
                        }
                      }
                      val errors = rows.collect { case Left(e) => e }.flatten
                      if (errors.nonEmpty) Left(errors)
                      else
                        Right(
                          ParsedFile.RelationshipFile(
                            edgeClass,
                            columns,
                            rows.collect { case Right(x) => x }
                          )
                        )
                    }
                }
            }
        }
    }
}

/** Where the data behind one edge class stands. */
enum ClassStatus(val wire: String) {

  /** The rows follow a published core contract, including its stable ID formula. */
  case PublishedContract extends ClassStatus("published contract")

  /** Rows are built from fixture records through core records and IDs, but the endpoint semantics
    * or the producer export are storage-local proposals that no upstream owner has accepted.
    */
  case FixtureOnly extends ClassStatus("fixture-only")

  /** No accepted upstream data exists; no row is written and nothing is fabricated. */
  case PendingUpstream extends ClassStatus("pending upstream")
}

/** The status and shape of one required edge class in this contract. */
final case class EdgeClassBinding(
    edgeClass: EdgeClass,
    status: ClassStatus,
    endpoints: String,
    relationshipId: String,
    builtFrom: String,
    owner: String
)

object EdgeClassBindings {

  val all: Vector[EdgeClassBinding] = Vector(
    EdgeClassBinding(
      EdgeClass.Authored,
      ClassStatus.FixtureOnly,
      "Researcher -> Work",
      "core graphEdgeId(AUTHORED, researcherId, workId, policy, sev1(authorship source record IDs))",
      "core AuthorshipRecord with resolution ACCEPTED",
      "spark-engineer (Phase 6 graph export), entity-resolution-engineer (decisions)"
    ),
    EdgeClassBinding(
      EdgeClass.ResolvesTo,
      ClassStatus.FixtureOnly,
      "AuthorMention -> Researcher",
      "core graphEdgeId(RESOLVES_TO, mentionId, researcherId, policy, sev1(authorship source record IDs))",
      "core AuthorshipRecord with resolution ACCEPTED; an unresolved mention has no row",
      "entity-resolution-engineer"
    ),
    EdgeClassBinding(
      EdgeClass.CoauthoredWith,
      ClassStatus.PublishedContract,
      "Researcher -> Researcher, start < end (undirected logical relationship)",
      "core coauthorEdgeId (ce1: canonical endpoints, window, policy)",
      "core CoauthorEdge; supporting-work set through supportingWorksPointer (storage-supporting-works-v1, a storage-local proposal)",
      "spark-engineer"
    ),
    EdgeClassBinding(
      EdgeClass.PublishedIn,
      ClassStatus.PendingUpstream,
      "Work -> Venue",
      "core graphEdgeId when published",
      "nothing: no venue records are published and fixture works carry no venueId",
      "spark-engineer"
    ),
    EdgeClassBinding(
      EdgeClass.AffiliatedWith,
      ClassStatus.PendingUpstream,
      "Researcher -> Institution",
      "core graphEdgeId when published",
      "nothing: no affiliation records are published",
      "spark-engineer"
    ),
    EdgeClassBinding(
      EdgeClass.HasTopic,
      ClassStatus.PendingUpstream,
      "Work -> Topic",
      "core graphEdgeId when published",
      "nothing: no topic assignments are published",
      "spark-engineer"
    ),
    EdgeClassBinding(
      EdgeClass.DerivedFrom,
      ClassStatus.FixtureOnly,
      "Work -> DatasetSnapshot; TextChunk -> the entity it renders",
      "core graphEdgeId(DERIVED_FROM, from, to, policy, sev1(source record IDs))",
      "core WorkRecord source and snapshot; the semantic document's entity",
      "spark-engineer (works), rag-engineer (chunks)"
    ),
    EdgeClassBinding(
      EdgeClass.SupportedBy,
      ClassStatus.FixtureOnly,
      "TextChunk -> Work",
      "core graphEdgeId(SUPPORTED_BY, chunkId, workId, policy, sev1(work source record ID))",
      "the semantic document's supporting works",
      "rag-engineer"
    )
  )

  def of(edgeClass: EdgeClass): EdgeClassBinding = all.find(_.edgeClass == edgeClass).get

  /** Node classes this contract writes; Venue, Institution and Topic are pending upstream. */
  val loadedNodeClasses: Vector[NodeClass] = Vector(
    NodeClass.AuthorMention,
    NodeClass.DatasetSnapshot,
    NodeClass.Researcher,
    NodeClass.TextChunk,
    NodeClass.Work
  )

  /** Allowed endpoint labels per loaded edge class: (start labels, end labels). */
  val endpoints: Map[EdgeClass, (Set[NodeClass], Set[NodeClass])] = Map(
    EdgeClass.Authored -> (Set(NodeClass.Researcher), Set(NodeClass.Work)),
    EdgeClass.ResolvesTo -> (Set(NodeClass.AuthorMention), Set(NodeClass.Researcher)),
    EdgeClass.CoauthoredWith -> (Set(NodeClass.Researcher), Set(NodeClass.Researcher)),
    EdgeClass.DerivedFrom -> (
      Set(NodeClass.Work, NodeClass.TextChunk),
      Set(NodeClass.DatasetSnapshot, NodeClass.Researcher, NodeClass.Work)
    ),
    EdgeClass.SupportedBy -> (Set(NodeClass.TextChunk), Set(NodeClass.Work))
  )
}

/** A semantic text chunk to represent as a TextChunk node. The text itself stays in ordinary S3;
  * the node carries its pointer and hash. Storage-local input shape (a proposal for Phase 8).
  */
final case class TextChunkInput(
    chunkId: ChunkId,
    entityId: String,
    documentType: String,
    textHash: String,
    textPointer: String,
    supportingWorkIds: Vector[WorkId],
    sourceRecordIds: Vector[String]
)

/** Everything one Neptune load is built from.
  *
  * `runId` is the LOAD run: the storage run that stages, loads and publishes this graph, and the
  * run the cross-store publication pointer names. Every element carries it as `runId`. The run that
  * produced a record (`provenance.runId`, for example a Phase 5 or Phase 6 run) is carried
  * separately as `producerRunId` on every element built from one core record with provenance.
  * `policyRevision` is the resolution policy of the load: every researcher, authorship and coauthor
  * edge must have been produced under it, or the load is refused.
  */
final case class NeptuneLoadInput(
    runId: RunId,
    source: SourceType,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    window: TimeWindow,
    graph: GraphLoadInput,
    counts: SuppliedGraphCounts,
    chunks: Vector[TextChunkInput]
)

/** Builds the openCypher CSV files of one load from core records. It projects records into rows and
  * never derives an edge, weight or metric that the input does not state.
  */
object LoadFileBuilder {

  private def edgeId(
      edgeClass: EdgeClass,
      from: String,
      to: String,
      policy: String,
      sources: Vector[String]
  ): Either[Vector[String], String] =
    StableIds
      .sourceEvidenceDigest(sources)
      .flatMap(sev => StableIds.graphEdgeId(edgeClass, from, to, policy, sev))
      .left
      .map(_.map(_.toString))
      .map(_.value)

  private def sev(sources: Vector[String]): String =
    StableIds.sourceEvidenceDigest(sources).toOption.get

  private def common(runId: RunId, policy: String, sources: Vector[String]) =
    Map(
      "policyVersion" -> PropertyValue.string(policy),
      "runId" -> PropertyValue.string(runId.value),
      "sourceEvidence" -> PropertyValue.string(sev(sources))
    )

  private def producer(p: Provenance): Map[String, PropertyValue] =
    Map("producerRunId" -> PropertyValue.string(p.runId.value))

  /** Every reason a record's policy differs from the load's policy revision. The load writes
    * `policyVersion` = `policyRevision` on each element and mints relationship IDs with it, so a
    * record produced under another policy (or under no stated policy) cannot be represented.
    */
  def policyProblems(input: NeptuneLoadInput): Vector[String] = {
    val policy = input.policyRevision
    val g = input.graph
    def check(what: String, stated: Option[String]): Option[String] = stated match {
      case Some(p) if p == policy => None
      case Some(p)                =>
        Some(what + ": policy " + p + " differs from the load's policyRevision " + policy)
      case None =>
        Some(what + ": provenance states no policyVersion; the load's policyRevision is " + policy)
    }
    g.researchers.flatMap(r =>
      check("researcher " + r.researcherId.value, r.provenance.policyVersion)
    ) ++
      g.authorships.flatMap(a =>
        check("authorship " + a.mentionId.value, a.provenance.policyVersion)
      ) ++
      g.edges.flatMap { e =>
        check("edge " + e.edgeId.value, Some(e.policyVersion)).toVector ++
          e.provenance.policyVersion
            .filter(_ != e.policyVersion)
            .map(p =>
              "edge " + e.edgeId.value + ": provenance policy " + p + " differs from its policyVersion " +
                e.policyVersion
            )
            .toVector
      }
  }

  private def sorted[A](rows: Vector[A])(id: A => String): Vector[A] =
    rows.sortBy(id)(UnsignedUtf8.ordering)

  private def render(columns: Vector[Column], rows: Vector[Vector[String]]): ByteContent =
    ByteContent.utf8(Csv.render(columns.map(_.header) +: rows))

  private def propertyColumns(rows: Vector[Map[String, PropertyValue]]): Vector[Column] =
    UnsignedUtf8
      .sorted(rows.flatMap(_.keys).distinct)
      .map(n => Column.Property(n, rows.flatMap(_.get(n)).head.propertyType))

  def nodeFile(label: NodeClass, rows: Vector[NodeRow]): LoadFile = {
    val props = propertyColumns(rows.map(_.properties))
    val columns = Vector(Column.Id, Column.Label) ++ props
    val body = sorted(rows)(_.id).map { r =>
      Vector(r.id, r.label) ++ props.collect { case Column.Property(n, _) => r.properties(n).text }
    }
    LoadFile(FileKind.Nodes(label), render(columns, body))
  }

  def relationshipFile(edgeClass: EdgeClass, rows: Vector[RelationshipRow]): LoadFile = {
    val props = propertyColumns(rows.map(_.properties))
    val columns = Vector(Column.Id, Column.StartId, Column.EndId, Column.Type) ++ props
    val body = sorted(rows)(_.id).map { r =>
      Vector(r.id, r.start, r.end, r.relType) ++
        props.collect { case Column.Property(n, _) => r.properties(n).text }
    }
    LoadFile(FileKind.Relationships(edgeClass), render(columns, body))
  }

  /** The rows of every loaded class, or every reason the input cannot be represented. */
  def rows(
      input: NeptuneLoadInput
  ): Either[Vector[String], (Vector[NodeRow], Vector[RelationshipRow])] = {
    val g = input.graph
    val policy = input.policyRevision
    val run = input.runId
    val problems = Vector.newBuilder[String]
    GraphCountCheck.problems(input.counts, g).foreach(problems += "supplied counts: " + _)
    problems ++= policyProblems(input)
    g.works
      .filter(_.year.isEmpty)
      .foreach(w => problems += w.workId.value + ": a work needs a year")
    val snapshotId = StableIds.datasetSnapshotNodeId(input.source, input.snapshot) match {
      case Right(id) => id
      case Left(e)   =>
        problems ++= e.map("snapshot: " + _)
        ""
    }
    def recordIds(p: Provenance): Vector[String] = p.sources.map(_.recordId)

    val researchers = g.researchers.map { r =>
      NodeRow(
        r.researcherId.value,
        NodeClass.Researcher.wire,
        common(run, policy, recordIds(r.provenance)) ++ producer(r.provenance) ++ Map(
          "displayName" -> PropertyValue.string(r.displayName),
          "identityBasis" -> PropertyValue.string(r.identityBasis.wire),
          "nodeId" -> PropertyValue.string(r.researcherId.value),
          "snapshot" -> PropertyValue.string(input.snapshot)
        )
      )
    }
    val works = g.works.filter(_.year.isDefined).map { w =>
      NodeRow(
        w.workId.value,
        NodeClass.Work.wire,
        producer(w.provenance) ++ Map(
          "nodeId" -> PropertyValue.string(w.workId.value),
          "runId" -> PropertyValue.string(run.value),
          "snapshot" -> PropertyValue.string(input.snapshot),
          "source" -> PropertyValue.string(w.source.wire),
          "sourceRecordId" -> PropertyValue.string(w.sourceRecordId),
          "title" -> PropertyValue.string(w.title),
          "year" -> PropertyValue.int(w.year.get)
        )
      )
    }
    val mentionsById = g.works.flatMap(_.authors).map(m => m.mentionId -> m).toMap
    val mentions = g.authorships.flatMap { a =>
      mentionsById.get(a.mentionId) match {
        case None =>
          problems += a.mentionId.value + ": authorship names a mention that no work lists"
          None
        case Some(_) if a.resolution.isEmpty =>
          problems += a.mentionId.value + ": a loaded authorship needs a resolution"
          None
        case Some(m) =>
          Some(
            NodeRow(
              a.mentionId.value,
              NodeClass.AuthorMention.wire,
              common(run, policy, recordIds(a.provenance)) ++ producer(a.provenance) ++ Map(
                "nodeId" -> PropertyValue.string(a.mentionId.value),
                "position" -> PropertyValue.int(a.position),
                "rawName" -> PropertyValue.string(m.rawName),
                "resolution" -> PropertyValue.string(a.resolution.map(_.wire).getOrElse("")),
                "workId" -> PropertyValue.string(a.workId.value)
              )
            )
          )
      }
    }
    val snapshots = Vector(
      NodeRow(
        snapshotId,
        NodeClass.DatasetSnapshot.wire,
        Map(
          "nodeId" -> PropertyValue.string(snapshotId),
          "snapshot" -> PropertyValue.string(input.snapshot),
          "source" -> PropertyValue.string(input.source.wire)
        )
      )
    )
    val chunks = input.chunks.map { c =>
      NodeRow(
        c.chunkId.value,
        NodeClass.TextChunk.wire,
        Map(
          "documentType" -> PropertyValue.string(c.documentType),
          "entityId" -> PropertyValue.string(c.entityId),
          "nodeId" -> PropertyValue.string(c.chunkId.value),
          "runId" -> PropertyValue.string(run.value),
          "textHash" -> PropertyValue.string(c.textHash),
          "textPointer" -> PropertyValue.string(c.textPointer),
          "windowEndYear" -> PropertyValue.int(input.window.endYear),
          "windowStartYear" -> PropertyValue.int(input.window.startYear)
        )
      )
    }

    def rel(
        edgeClass: EdgeClass,
        from: String,
        to: String,
        sources: Vector[String],
        extra: Map[String, PropertyValue]
    ): Option[RelationshipRow] =
      edgeId(edgeClass, from, to, policy, sources) match {
        case Left(e) =>
          problems ++= e.map(edgeClass.wire + " " + from + " -> " + to + ": " + _)
          None
        case Right(id) =>
          Some(
            RelationshipRow(
              id,
              from,
              to,
              edgeClass.wire,
              common(run, policy, sources) ++ extra + ("edgeId" -> PropertyValue.string(id))
            )
          )
      }

    val accepted = g.authorships.filter(_.researcherId.isDefined)
    val authored = accepted.flatMap { a =>
      rel(
        EdgeClass.Authored,
        a.researcherId.get.value,
        a.workId.value,
        recordIds(a.provenance),
        Map(
          "mentionId" -> PropertyValue.string(a.mentionId.value),
          "position" -> PropertyValue.int(a.position)
        ) ++ producer(a.provenance)
      )
    }
    val resolves = accepted.flatMap { a =>
      rel(
        EdgeClass.ResolvesTo,
        a.mentionId.value,
        a.researcherId.get.value,
        recordIds(a.provenance),
        Map("workId" -> PropertyValue.string(a.workId.value)) ++ producer(a.provenance)
      )
    }
    val coauthored = g.edges.map { e =>
      if (e.supportingWorksPointer.isEmpty)
        problems += e.edgeId.value + ": a loaded edge needs a supportingWorksPointer"
      RelationshipRow(
        e.edgeId.value,
        e.researcherA.value,
        e.researcherB.value,
        EdgeClass.CoauthoredWith.wire,
        Map(
          "edgeId" -> PropertyValue.string(e.edgeId.value),
          "firstCollaborationYear" -> PropertyValue.int(e.firstCollaborationYear),
          "jointPublicationCount" -> PropertyValue.long(e.jointPublicationCount),
          "lastCollaborationYear" -> PropertyValue.int(e.lastCollaborationYear),
          "policyVersion" -> PropertyValue.string(e.policyVersion),
          "producerRunId" -> PropertyValue.string(e.provenance.runId.value),
          "runId" -> PropertyValue.string(run.value),
          "sourceEvidence" -> PropertyValue.string(e.edgeId.value),
          "supportingWorksPointer" -> PropertyValue.string(e.supportingWorksPointer.getOrElse("")),
          "windowEndYear" -> PropertyValue.int(e.windowEndYear),
          "windowStartYear" -> PropertyValue.int(e.windowStartYear)
        )
      )
    }
    val workSources = g.works.map(w => w.workId -> recordIds(w.provenance)).toMap
    val derivedWorks = g.works.flatMap { w =>
      rel(EdgeClass.DerivedFrom, w.workId.value, snapshotId, recordIds(w.provenance), Map.empty)
    }
    val derivedChunks = input.chunks.flatMap { c =>
      rel(EdgeClass.DerivedFrom, c.chunkId.value, c.entityId, c.sourceRecordIds, Map.empty)
    }
    val supported = input.chunks.flatMap { c =>
      c.supportingWorkIds.flatMap { w =>
        workSources.get(w) match {
          case None =>
            problems += c.chunkId.value + ": supporting work " + w.value + " is not in the load"
            None
          case Some(sources) =>
            rel(EdgeClass.SupportedBy, c.chunkId.value, w.value, sources, Map.empty)
        }
      }
    }
    val errors = problems.result()
    if (errors.nonEmpty) Left(errors)
    else
      Right(
        (
          researchers ++ works ++ mentions ++ snapshots ++ chunks,
          authored ++ resolves ++ coauthored ++ derivedWorks ++ derivedChunks ++ supported
        )
      )
  }

  /** The load files in load order: node files, then relationship files, each by name. A class with
    * no rows has no file.
    */
  def build(input: NeptuneLoadInput): Either[Vector[String], Vector[LoadFile]] =
    rows(input).map { case (nodes, rels) =>
      val nodeFiles = EdgeClassBindings.loadedNodeClasses.flatMap { label =>
        val rs = nodes.filter(_.label == label.wire)
        Option.when(rs.nonEmpty)(nodeFile(label, rs))
      }
      val relFiles = EdgeClass.values
        .filter(EdgeClassBindings.endpoints.contains)
        .flatMap { c =>
          val rs = rels.filter(_.relType == c.wire)
          Option.when(rs.nonEmpty)(relationshipFile(c, rs))
        }
      (nodeFiles ++ relFiles).sortBy(_.fileName)(UnsignedUtf8.ordering)
    }
}
