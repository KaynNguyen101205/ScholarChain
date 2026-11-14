package scholarchain.storage.replay

import scala.collection.mutable

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** One bound physical vector index and every document the run plans to put into it. */
final case class VectorPlanPart(spec: VectorIndexSpec, documents: Vector[VectorDocument])

/** One complete graph-and-vector plan of one load run (WO-7C-2).
  *
  * `loadRun` is the storage run that would write every element and vector of the plan. The graph
  * part, when present, must name the same run (`NeptuneLoadInput.runId`), and so must every vector
  * document (`VectorDocument.runId`). `vectors` holds one part per bound physical index.
  */
final case class PreWritePlan(
    loadRun: RunId,
    graph: Option[NeptuneLoadInput],
    vectors: Vector[VectorPlanPart]
)

/** Whether a graph element class belongs to one load run or is shared by every run. */
enum ElementOwnership(val wire: String) {

  /** The row carries `runId`; an existing element must belong to the plan's load run. */
  case RunOwned extends ElementOwnership("run-owned")

  /** Every property is a function of the ID (record 028, D-3); every run that emits it shares it.
    */
  case RunLess extends ElementOwnership("run-less")
}

/** The guard's explicit classification list (record 028, D-3 item 5). A label or type that is not
  * listed is unknown, and the guard refuses it, in the plan or in a stored element. The pending
  * classes (Venue, Institution, Topic, PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC) are deliberately
  * absent: a new class is added here, with tests, when it is first loaded.
  */
object GuardClassification {

  /** The property that names an element's or a vector's load run. */
  val OwnerProperty = "runId"

  val nodeLabels: Map[String, ElementOwnership] = Map(
    NodeClass.Researcher.wire -> ElementOwnership.RunOwned,
    NodeClass.Work.wire -> ElementOwnership.RunOwned,
    NodeClass.AuthorMention.wire -> ElementOwnership.RunOwned,
    NodeClass.TextChunk.wire -> ElementOwnership.RunOwned,
    NodeClass.DatasetSnapshot.wire -> ElementOwnership.RunLess
  )

  val relationshipTypes: Map[String, ElementOwnership] = Map(
    EdgeClass.Authored.wire -> ElementOwnership.RunOwned,
    EdgeClass.ResolvesTo.wire -> ElementOwnership.RunOwned,
    EdgeClass.CoauthoredWith.wire -> ElementOwnership.RunOwned,
    EdgeClass.DerivedFrom.wire -> ElementOwnership.RunOwned,
    EdgeClass.SupportedBy.wire -> ElementOwnership.RunOwned
  )

  def node(label: String): Option[ElementOwnership] = nodeLabels.get(label)
  def relationship(relType: String): Option[ElementOwnership] = relationshipTypes.get(relType)
}

/** Why the guard refused, or could not finish, one check. */
enum FindingKind(val wire: String) {

  /** A run-owned element or a vector exists with another run's `runId`. */
  case ForeignOwnership extends FindingKind("FOREIGN_OWNERSHIP")

  /** A run-owned element or a vector exists without a `runId`. */
  case MissingOwnership extends FindingKind("MISSING_OWNERSHIP")

  /** A `runId` exists but is not a string core run ID. */
  case MalformedOwnership extends FindingKind("MALFORMED_OWNERSHIP")

  /** A run-owned element of the plan's own run differs from the planned row (the `verify` rule). */
  case SameRunContentDiffers extends FindingKind("SAME_RUN_CONTENT_DIFFERS")

  /** A run-less node exists with another label or other properties than the planned row. */
  case RunLessContentDiffers extends FindingKind("RUN_LESS_CONTENT_DIFFERS")

  /** A stored node label or relationship type is not in [[GuardClassification]]. */
  case UnknownClassification extends FindingKind("UNKNOWN_CLASSIFICATION")

  /** An existing index has another definition than the plan's `VectorIndexSpec.definition`. */
  case IndexDefinitionIncompatible extends FindingKind("INDEX_DEFINITION_INCOMPATIBLE")

  /** The stored index binding differs from the one the plan would write. */
  case BindingConflict extends FindingKind("BINDING_CONFLICT")

  /** A stored vector names another embedding model or configuration revision. */
  case ModelRevisionMismatch extends FindingKind("MODEL_REVISION_MISMATCH")

  /** A vector of the plan's own run and model holds other content under the planned key. */
  case VectorConflict extends FindingKind("VECTOR_CONFLICT")

  /** The store returned a vector whose key the guard did not ask for. */
  case UnexpectedRecord extends FindingKind("UNEXPECTED_RECORD")

  /** A read returned `Left`. It is never treated as absence or as a pass. */
  case ReadFailure extends FindingKind("READ_FAILURE")
}

final case class GuardFinding(kind: FindingKind, subject: String, detail: String) {
  override def toString: String = kind.wire + " " + subject + ": " + detail
}

/** The read calls one guard run made, per port operation. `vectorKeys` sums the keys of every
  * `getVectors` call.
  */
final case class GuardReads(
    nodes: Int,
    relationships: Int,
    indexes: Int,
    bindings: Int,
    vectorGets: Int,
    vectorKeys: Int
) {
  def calls: Int = nodes + relationships + indexes + bindings + vectorGets
}

object GuardReads {
  val zero: GuardReads = GuardReads(0, 0, 0, 0, 0, 0)
}

/** The result of one guard run. Only `Passed` releases the plan to its first write step. */
enum PreWriteOutcome {

  /** The plan failed existing build or validation, or a guard plan rule. No read was made. */
  case InvalidPlan(problems: Vector[String])

  /** Every check passed. */
  case Passed(reads: GuardReads)

  /** Every read succeeded, and at least one check refused the plan. */
  case Refused(findings: Vector[GuardFinding], reads: GuardReads)

  /** At least one read failed, so the check is incomplete. Refusals found by the other reads are
    * reported beside the failures.
    */
  case ReadFailed(failures: Vector[GuardFinding], refusals: Vector[GuardFinding], reads: GuardReads)

  def passed: Boolean = this match {
    case Passed(_) => true
    case _         => false
  }
}

/** The local pre-write collision guard (WO-7C-2; record 028 D-3 Option A item 4; R8-1).
  *
  * A standalone, READ-ONLY check of one complete graph-and-vector plan, made before the run's first
  * write. It calls only `GraphReadPort.node` and `.relationship`, `VectorStorePort.getIndex` and
  * `.getVectors`, and `ObjectStorePort.get` (the index binding). It never calls a mutator, and it
  * does not retry: every `Left` is a read failure. Production orchestration (calling it from the
  * cross-store publisher before staging) is NOT wired; it is a separate work order. Loads stay
  * serialized: the guard is check-then-act and is sound only while one run loads a graph and index
  * set at a time.
  *
  * Order: validate the whole plan (no read on failure), then read every planned node, then every
  * planned relationship, then, per vector part in plan order, `getIndex`, the binding object, and
  * the planned keys in `getVectors` batches of at most [[VectorLimits.MaxGetVectors]]. The guard
  * COLLECTS every reason: it does not stop at the first refusal or read failure, so the outcome
  * lists everything found. Reads that cannot be meaningful are skipped: `getVectors` for an absent
  * index, an index whose definition is incompatible, or an index whose `getIndex` failed.
  */
final class PreWriteGuard(
    graph: GraphReadPort,
    vectors: VectorStorePort,
    objects: ObjectStorePort,
    zones: ZoneMap,
    vectorBucket: String
) {

  // Used only for its pure record, binding-key and binding-bytes builders; no call reaches a port.
  private val naming =
    new VectorLoader(
      vectors,
      objects,
      zones,
      vectorBucket,
      new Retrier(RetryPolicy.noRetry, Clock.system, Sleeper.thread)
    )

  private final case class GraphRows(nodes: Vector[NodeRow], relationships: Vector[RelationshipRow])
  private final case class VectorPart(spec: VectorIndexSpec, records: Vector[VectorRecord])

  private def graphRows(
      loadRun: RunId,
      input: NeptuneLoadInput
  ): Either[Vector[String], GraphRows] = {
    val supporting =
      input.graph.supportingWorks.map(s => s.edgeId.value -> s.workIds.map(_.value)).toMap
    val runProblem = Option
      .when(input.runId != loadRun)(
        "graph: input run " + input.runId.value + " is not the load run " + loadRun.value
      )
      .toVector
    // The same build and validation as NeptuneGraphLoader.prepare, then the parsed rows that the
    // loader would load and that its verify step compares.
    val built: Either[Vector[String], GraphRows] = LoadFileBuilder
      .build(input)
      .flatMap { files =>
        val problems = LoadValidation.validate(
          files,
          input.window,
          input.counts,
          supporting,
          Some(LoadIdentity(input.runId, input.policyRevision))
        )
        if (problems.nonEmpty) Left(problems)
        else {
          val parsed = files.map(f => LoadFileParser.parse(f.fileName, f.content))
          val errors = parsed.collect { case Left(e) => e }.flatten
          if (errors.nonEmpty) Left(errors)
          else {
            val ps = parsed.collect { case Right(p) => p }
            Right(
              GraphRows(
                ps.collect { case ParsedFile.NodeFile(_, _, rows) => rows }.flatten,
                ps.collect { case ParsedFile.RelationshipFile(_, _, rows) => rows }.flatten
              )
            )
          }
        }
      }
      .left
      .map(_.map("graph: " + _))
    built match {
      case Left(problems) => Left(runProblem ++ problems)
      case Right(rows)    =>
        val problems = runProblem ++
          PreWriteGuard.plannedRowProblems(loadRun, rows.nodes, rows.relationships)
        if (problems.nonEmpty) Left(problems) else Right(rows)
    }
  }

  private def vectorParts(
      loadRun: RunId,
      parts: Vector[VectorPlanPart]
  ): Either[Vector[String], Vector[VectorPart]] = {
    val names = parts.map(_.spec.indexName)
    val dupNames = names
      .groupBy(identity)
      .collect { case (n, xs) if xs.size > 1 => n }
      .toVector
      .sorted
      .map("vectors: index " + _ + " is bound by more than one plan part")
    val built = parts.map { part =>
      val spec = part.spec
      val label = "vectors " + spec.indexName + ": "
      val specProblems = spec.problems.map(label + _)
      if (specProblems.nonEmpty) Left(specProblems)
      else {
        val records = part.documents.zipWithIndex.map { (doc, i) =>
          val run = Option
            .when(doc.runId != loadRun)(
              label + "document " + i + " names run " + doc.runId.value + ", not the load run " +
                loadRun.value
            )
            .toVector
          naming.record(spec, doc) match {
            case Left(problems) => Left(run ++ problems.map(label + "document " + i + ": " + _))
            case Right(r)       => if (run.nonEmpty) Left(run) else Right(r)
          }
        }
        val keys = records.collect { case Right(r) => r.key }
        val dup = keys
          .groupBy(identity)
          .collect { case (k, xs) if xs.size > 1 => k }
          .toVector
          .sorted
          .map(label + "duplicate vector key in one plan: " + _)
        val problems = records.collect { case Left(p) => p }.flatten ++ dup
        if (problems.nonEmpty) Left(problems)
        else Right(VectorPart(spec, records.collect { case Right(r) => r }))
      }
    }
    val problems = dupNames ++ built.collect { case Left(p) => p }.flatten
    if (problems.nonEmpty) Left(problems) else Right(built.collect { case Right(p) => p })
  }

  /** Checks the whole plan. See the class comment for the order and the reads made. */
  def check(plan: PreWritePlan): PreWriteOutcome = {
    val g = plan.graph match {
      case None        => Right(None)
      case Some(input) => graphRows(plan.loadRun, input).map(Some(_))
    }
    val v = vectorParts(plan.loadRun, plan.vectors)
    val problems =
      g.left.toOption.getOrElse(Vector.empty) ++ v.left.toOption.getOrElse(Vector.empty)
    if (problems.nonEmpty) PreWriteOutcome.InvalidPlan(problems)
    else read(plan.loadRun, g.toOption.get, v.toOption.get)
  }

  private def read(
      loadRun: RunId,
      rows: Option[GraphRows],
      parts: Vector[VectorPart]
  ): PreWriteOutcome = {
    val failures = Vector.newBuilder[GuardFinding]
    val refusals = Vector.newBuilder[GuardFinding]
    var nodes, rels, indexes, bindings, gets, keys = 0

    rows.foreach { r =>
      r.nodes.foreach { row =>
        nodes += 1
        val subject = "node " + row.id
        graph.node(row.id) match {
          case Left(f)     => failures += GuardFinding(FindingKind.ReadFailure, subject, f.toString)
          case Right(None) => ()
          case Right(Some(s)) => refusals ++= PreWriteGuard.checkNode(loadRun, row, s)
        }
      }
      r.relationships.foreach { row =>
        rels += 1
        val subject = "relationship " + row.id
        graph.relationship(row.id) match {
          case Left(f)     => failures += GuardFinding(FindingKind.ReadFailure, subject, f.toString)
          case Right(None) => ()
          case Right(Some(s)) => refusals ++= PreWriteGuard.checkRelationship(loadRun, row, s)
        }
      }
    }

    parts.foreach { part =>
      val spec = part.spec
      val name = spec.indexName
      indexes += 1
      // R8-1: getIndex first. Right(None) is an absent index; every Left is a read failure.
      val readKeys = vectors.getIndex(vectorBucket, name) match {
        case Left(f) =>
          failures += GuardFinding(FindingKind.ReadFailure, "index " + name, "getIndex: " + f)
          false
        case Right(None)                            => false
        case Right(Some(d)) if d == spec.definition => true
        case Right(Some(d))                         =>
          refusals += GuardFinding(
            FindingKind.IndexDefinitionIncompatible,
            "index " + name,
            "exists with another definition: " + d
          )
          false
      }
      // The binding pins model, configuration, metadata schema and declared mode, which the index
      // definition does not; the loader writes it create-only, so another one would refuse the load.
      bindings += 1
      val bindingRef = naming.bindingRef(spec)
      objects.get(bindingRef) match {
        case Left(f) =>
          failures += GuardFinding(FindingKind.ReadFailure, "binding " + name, "get: " + f)
        case Right(None)    => ()
        case Right(Some(o)) =>
          if (o.content.checksum != naming.bindingBytes(spec).checksum)
            refusals += GuardFinding(
              FindingKind.BindingConflict,
              "binding " + name,
              bindingRef.toString + " holds " + o.content.checksum + "; the plan pins another " +
                "definition, model or configuration"
            )
      }
      if (readKeys) {
        val wanted = part.records.map(r => r.key -> r).toMap
        part.records.grouped(VectorLimits.MaxGetVectors).zipWithIndex.foreach { (group, batch) =>
          gets += 1
          keys += group.size
          vectors.getVectors(vectorBucket, name, group.map(_.key)) match {
            case Left(f) =>
              failures += GuardFinding(
                FindingKind.ReadFailure,
                "index " + name + " batch " + batch,
                "getVectors: " + f
              )
            case Right(stored) =>
              val asked = group.map(_.key).toSet
              stored.foreach { s =>
                wanted.get(s.key).filter(_ => asked.contains(s.key)) match {
                  case None =>
                    refusals += GuardFinding(
                      FindingKind.UnexpectedRecord,
                      "vector " + name + " " + s.key,
                      "returned for batch " + batch + " without being asked for"
                    )
                  case Some(w) => refusals ++= PreWriteGuard.checkVector(loadRun, name, s, w)
                }
              }
          }
        }
      }
    }

    val reads = GuardReads(nodes, rels, indexes, bindings, gets, keys)
    val fs = failures.result()
    val rs = refusals.result()
    if (fs.nonEmpty) PreWriteOutcome.ReadFailed(fs, rs, reads)
    else if (rs.nonEmpty) PreWriteOutcome.Refused(rs, reads)
    else PreWriteOutcome.Passed(reads)
  }
}

object PreWriteGuard {

  private def ownership(
      properties: Map[String, PropertyValue],
      loadRun: RunId
  ): Option[(FindingKind, String)] =
    properties.get(GuardClassification.OwnerProperty) match {
      case None => Some(FindingKind.MissingOwnership -> "no runId")
      case Some(v) if v.propertyType != PropertyType.StringType =>
        Some(FindingKind.MalformedOwnership -> ("runId is " + v))
      case Some(v) =>
        RunId.parse(v.text) match {
          case Left(_) =>
            Some(FindingKind.MalformedOwnership -> ("runId " + v.text + " is not a run ID"))
          case Right(r) if r != loadRun =>
            Some(FindingKind.ForeignOwnership -> ("owned by run " + r.value))
          case Right(_) => None
        }
    }

  /** Every way the PLANNED rows break the classification list: an unknown label or type, a
    * run-owned row without the load run as its string `runId`, or a run-less row that carries a
    * `runId`.
    */
  def plannedRowProblems(
      loadRun: RunId,
      nodes: Vector[NodeRow],
      relationships: Vector[RelationshipRow]
  ): Vector[String] = {
    def rowProblem(
        what: String,
        cls: String,
        o: Option[ElementOwnership],
        props: Map[String, PropertyValue]
    ): Option[String] =
      o match {
        case None => Some(what + " has the unclassified label or type " + cls)
        case Some(ElementOwnership.RunLess) =>
          Option.when(props.contains(GuardClassification.OwnerProperty))(
            what + " is run-less (" + cls + ") but carries runId"
          )
        case Some(ElementOwnership.RunOwned) =>
          ownership(props, loadRun).map { case (_, d) =>
            what + " is run-owned (" + cls + ") but its runId is not the load run: " + d
          }
      }
    nodes.flatMap(n =>
      rowProblem("graph: node " + n.id, n.label, GuardClassification.node(n.label), n.properties)
    ) ++ relationships.flatMap(r =>
      rowProblem(
        "graph: relationship " + r.id,
        r.relType,
        GuardClassification.relationship(r.relType),
        r.properties
      )
    )
  }

  /** The check of one existing node against its planned row. */
  def checkNode(loadRun: RunId, row: NodeRow, stored: StoredNode): Vector[GuardFinding] = {
    val subject = "node " + row.id
    val same = stored.label == row.label && stored.properties == row.properties
    (GuardClassification.node(stored.label), GuardClassification.node(row.label)) match {
      case (None, _) | (_, None) =>
        Vector(
          GuardFinding(
            FindingKind.UnknownClassification,
            subject,
            "stored label " + stored.label + ", planned label " + row.label
          )
        )
      case (_, Some(ElementOwnership.RunLess)) =>
        if (same) Vector.empty
        else
          Vector(
            GuardFinding(
              FindingKind.RunLessContentDiffers,
              subject,
              "exists with another label or other properties than the planned " + row.label
            )
          )
      case (_, Some(ElementOwnership.RunOwned)) =>
        ownership(stored.properties, loadRun) match {
          case Some((kind, detail)) => Vector(GuardFinding(kind, subject, detail))
          case None                 =>
            if (same) Vector.empty
            else
              Vector(
                GuardFinding(
                  FindingKind.SameRunContentDiffers,
                  subject,
                  "differs from its load row"
                )
              )
        }
    }
  }

  /** The check of one existing relationship against its planned row. */
  def checkRelationship(
      loadRun: RunId,
      row: RelationshipRow,
      stored: StoredRelationship
  ): Vector[GuardFinding] = {
    val subject = "relationship " + row.id
    val same = stored.relType == row.relType && stored.start == row.start &&
      stored.end == row.end && stored.properties == row.properties
    (
      GuardClassification.relationship(stored.relType),
      GuardClassification.relationship(row.relType)
    ) match {
      case (None, _) | (_, None) =>
        Vector(
          GuardFinding(
            FindingKind.UnknownClassification,
            subject,
            "stored type " + stored.relType + ", planned type " + row.relType
          )
        )
      case (_, Some(ElementOwnership.RunLess)) =>
        if (same) Vector.empty
        else
          Vector(
            GuardFinding(
              FindingKind.RunLessContentDiffers,
              subject,
              "exists with another type, endpoints or properties"
            )
          )
      case (_, Some(ElementOwnership.RunOwned)) =>
        ownership(stored.properties, loadRun) match {
          case Some((kind, detail)) => Vector(GuardFinding(kind, subject, detail))
          case None                 =>
            if (same) Vector.empty
            else
              Vector(
                GuardFinding(
                  FindingKind.SameRunContentDiffers,
                  subject,
                  "differs from its load row"
                )
              )
        }
    }
  }

  /** The check of one stored vector against the planned record under the same key: ownership from
    * metadata `runId`, the model-change rejection (embedding model or configuration revision, as
    * `VectorLoader.classify`), and, for the plan's own run and model, content identity.
    */
  def checkVector(
      loadRun: RunId,
      indexName: String,
      stored: VectorRecord,
      wanted: VectorRecord
  ): Vector[GuardFinding] = {
    val subject = "vector " + indexName + " " + wanted.key
    val owner: Option[GuardFinding] =
      stored.metadata.get(GuardClassification.OwnerProperty) match {
        case None => Some(GuardFinding(FindingKind.MissingOwnership, subject, "no runId metadata"))
        case Some(MetaValue.Str(s)) =>
          RunId.parse(s) match {
            case Left(_) =>
              Some(
                GuardFinding(
                  FindingKind.MalformedOwnership,
                  subject,
                  "runId " + s + " is not a run ID"
                )
              )
            case Right(r) if r != loadRun =>
              Some(GuardFinding(FindingKind.ForeignOwnership, subject, "owned by run " + r.value))
            case Right(_) => None
          }
        case Some(other) =>
          Some(
            GuardFinding(FindingKind.MalformedOwnership, subject, "runId is " + other.metaType.wire)
          )
      }
    val model = Option.when(
      stored.metadata.get("embeddingModel") != wanted.metadata.get("embeddingModel") ||
        stored.metadata.get("embeddingConfigRevision") !=
        wanted.metadata.get("embeddingConfigRevision")
    )(
      GuardFinding(
        FindingKind.ModelRevisionMismatch,
        subject,
        "model revision mismatch: rebuild into a new index version"
      )
    )
    val conflict = Option.when(
      owner.isEmpty && model.isEmpty && stored.contentHash != wanted.contentHash
    )(GuardFinding(FindingKind.VectorConflict, subject, "already holds different content"))
    owner.toVector ++ model.toVector ++ conflict.toVector
  }
}
