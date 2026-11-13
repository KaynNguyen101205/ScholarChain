package scholarchain.storage.neptune

import scholarchain.domain.*
import scholarchain.storage.common.*

/** The type of one query parameter. Each is checked by the core grammar or a range. */
enum ParamType(val wire: String) {
  case Researcher extends ParamType("ResearcherId")
  case Work extends ParamType("WorkId")
  case CoauthorEdge extends ParamType("CoauthorEdgeId")
  case Year extends ParamType("Year")
}

/** A value passed in the request's separate `parameters` JSON field (record 003). */
final case class ParamSpec(name: String, paramType: ParamType)

/** A bound rendered into the query text as an integer literal after a range check. Record 003 gives
  * no list of parameterizable elements, so a row limit and a path depth are not assumed to be
  * parameters; they are validated integers, never caller text.
  */
final case class BoundSpec(name: String, min: Int, max: Int)

/** A read-only, bounded, parameterized openCypher template. Labels, relationship types and property
  * keys are fixed text, never parameters (record 003). `{{name}}` marks a bound.
  */
final case class QueryTemplate(
    name: String,
    purpose: String,
    text: String,
    params: Vector[ParamSpec],
    bounds: Vector[BoundSpec],
    resultBound: String
)

/** A template bound to checked values: the query text and the `parameters` JSON. */
final case class BoundQuery(template: String, query: String, parameters: WireValue)

/** The runtime graph templates. Every one only reads (no MERGE, SET, CREATE, DELETE, REMOVE, LOAD,
  * CALL or FOREACH), so the runtime identity needs only `neptune-db:ReadDataViaQuery` (record 003:
  * MERGE needs Read and Write, SET needs Read, Write and Delete).
  *
  * Node and relationship IDs are matched through the `nodeId` and `edgeId` properties, which the
  * validator requires to equal `:ID`; whether `id(n)` returns the `:ID` value is not in record 003.
  * openCypher feature support on the target engine version (variable-length patterns, `all()`, list
  * comprehensions, OPTIONAL MATCH) is not in record 003 either: a future AWS profile suite must run
  * every template. Bounds are storage-local values, not service limits.
  *
  * RUN VISIBILITY: the graph holds every loaded run, published or not, because loaded elements are
  * visible before the cross-store publication pointer exists. No template filters by run. Every
  * template therefore RETURNS the `runId` of what each row derives from (`edgeRunIds` for a path),
  * and the runtime must drop any row whose run is not published (`PublishedRuns`).
  */
object QueryTemplates {

  val MaxRows = 100
  val MaxPathDepth = 3

  private val Limit = BoundSpec("limit", 1, MaxRows)

  val collaboratorsInWindow: QueryTemplate = QueryTemplate(
    "collaborators-in-window",
    "Direct collaborators of one researcher in one window, with edge evidence pointers",
    """MATCH (a:Researcher {nodeId: $researcherId})-[c:COAUTHORED_WITH]-(b:Researcher)
      |WHERE c.windowStartYear = $windowStartYear AND c.windowEndYear = $windowEndYear
      |RETURN b.nodeId AS collaboratorId, c.edgeId AS edgeId,
      |  c.jointPublicationCount AS jointPublicationCount,
      |  c.firstCollaborationYear AS firstCollaborationYear,
      |  c.lastCollaborationYear AS lastCollaborationYear,
      |  c.supportingWorksPointer AS supportingWorksPointer, c.runId AS runId
      |ORDER BY jointPublicationCount DESC, collaboratorId ASC
      |LIMIT {{limit}}""".stripMargin,
    Vector(
      ParamSpec("researcherId", ParamType.Researcher),
      ParamSpec("windowStartYear", ParamType.Year),
      ParamSpec("windowEndYear", ParamType.Year)
    ),
    Vector(Limit),
    "at most limit rows"
  )

  val coauthorEdgeEvidence: QueryTemplate = QueryTemplate(
    "coauthor-edge-evidence",
    "One coauthor edge by its core coauthorEdgeId, with its evidence pointer and provenance",
    """MATCH (a:Researcher)-[c:COAUTHORED_WITH {edgeId: $edgeId}]->(b:Researcher)
      |RETURN c.edgeId AS edgeId, a.nodeId AS researcherA, b.nodeId AS researcherB,
      |  c.windowStartYear AS windowStartYear, c.windowEndYear AS windowEndYear,
      |  c.jointPublicationCount AS jointPublicationCount,
      |  c.firstCollaborationYear AS firstCollaborationYear,
      |  c.lastCollaborationYear AS lastCollaborationYear,
      |  c.supportingWorksPointer AS supportingWorksPointer,
      |  c.policyVersion AS policyVersion, c.runId AS runId
      |LIMIT 1""".stripMargin,
    Vector(ParamSpec("edgeId", ParamType.CoauthorEdge)),
    Vector.empty,
    "at most 1 row"
  )

  val collaborationPath: QueryTemplate = QueryTemplate(
    "collaboration-path",
    "Coauthor paths of bounded depth between two researchers inside one window",
    """MATCH p = (a:Researcher {nodeId: $fromResearcherId})-[:COAUTHORED_WITH*1..{{maxDepth}}]-(b:Researcher {nodeId: $toResearcherId})
      |WHERE all(r IN relationships(p) WHERE r.windowStartYear = $windowStartYear AND r.windowEndYear = $windowEndYear)
      |RETURN [n IN nodes(p) | n.nodeId] AS researcherIds,
      |  [r IN relationships(p) | r.edgeId] AS edgeIds,
      |  [r IN relationships(p) | r.runId] AS edgeRunIds, length(p) AS hops
      |ORDER BY hops ASC
      |LIMIT {{limit}}""".stripMargin,
    Vector(
      ParamSpec("fromResearcherId", ParamType.Researcher),
      ParamSpec("toResearcherId", ParamType.Researcher),
      ParamSpec("windowStartYear", ParamType.Year),
      ParamSpec("windowEndYear", ParamType.Year)
    ),
    Vector(BoundSpec("maxDepth", 1, MaxPathDepth), Limit),
    "at most limit paths of at most maxDepth hops"
  )

  val workMentions: QueryTemplate = QueryTemplate(
    "work-mentions",
    "Author mentions of one work, with the researcher only where a RESOLVES_TO exists",
    """MATCH (m:AuthorMention {workId: $workId})
      |OPTIONAL MATCH (m)-[:RESOLVES_TO]->(r:Researcher)
      |RETURN m.nodeId AS mentionId, m.position AS position, m.resolution AS resolution,
      |  r.nodeId AS researcherId, m.runId AS runId
      |ORDER BY position ASC
      |LIMIT {{limit}}""".stripMargin,
    Vector(ParamSpec("workId", ParamType.Work)),
    Vector(Limit),
    "at most limit rows"
  )

  val researcherWorks: QueryTemplate = QueryTemplate(
    "researcher-works",
    "Works a researcher AUTHORED in a year range",
    """MATCH (r:Researcher {nodeId: $researcherId})-[a:AUTHORED]->(w:Work)
      |WHERE w.year >= $fromYear AND w.year <= $toYear
      |RETURN w.nodeId AS workId, w.year AS year, w.title AS title, a.runId AS runId
      |ORDER BY year ASC, workId ASC
      |LIMIT {{limit}}""".stripMargin,
    Vector(
      ParamSpec("researcherId", ParamType.Researcher),
      ParamSpec("fromYear", ParamType.Year),
      ParamSpec("toYear", ParamType.Year)
    ),
    Vector(Limit),
    "at most limit rows"
  )

  val all: Vector[QueryTemplate] =
    Vector(
      collaboratorsInWindow,
      coauthorEdgeEvidence,
      collaborationPath,
      workMentions,
      researcherWorks
    )

  private val WriteClauses =
    Vector("MERGE", "SET", "CREATE", "DELETE", "DETACH", "REMOVE", "LOAD", "CALL", "FOREACH")

  /** Write clauses found in a template text, as whole words, ignoring case. */
  def writeClauses(text: String): Vector[String] = {
    val words = text.split("[^A-Za-z_]+").toVector.map(_.toUpperCase(java.util.Locale.ROOT))
    WriteClauses.filter(words.contains)
  }

  private val ParamRef = "\\$([A-Za-z][A-Za-z0-9]*)".r
  private val BoundRef = "\\{\\{([A-Za-z][A-Za-z0-9]*)\\}\\}".r

  /** Every problem of the template definition itself: write clauses, and parameters or bounds used
    * in the text but not declared, or declared but not used.
    */
  def definitionProblems(t: QueryTemplate): Vector[String] = {
    val usedParams = ParamRef.findAllMatchIn(t.text).map(_.group(1)).toSet
    val usedBounds = BoundRef.findAllMatchIn(t.text).map(_.group(1)).toSet
    val declaredParams = t.params.map(_.name).toSet
    val declaredBounds = t.bounds.map(_.name).toSet
    writeClauses(t.text).map(c => t.name + ": write clause " + c) ++
      (usedParams -- declaredParams).toVector.sorted.map(p =>
        t.name + ": undeclared parameter " + p
      ) ++
      (declaredParams -- usedParams).toVector.sorted.map(p => t.name + ": unused parameter " + p) ++
      (usedBounds -- declaredBounds).toVector.sorted.map(b => t.name + ": undeclared bound " + b) ++
      (declaredBounds -- usedBounds).toVector.sorted.map(b => t.name + ": unused bound " + b)
  }

  private def check(spec: ParamSpec, value: WireValue): Either[String, WireValue] =
    (spec.paramType, value) match {
      case (ParamType.Researcher, WireValue.WString(s)) =>
        ResearcherId
          .parse(s)
          .left
          .map(e => spec.name + ": " + e.map(_.message).mkString("; "))
          .map(_ => value)
      case (ParamType.Work, WireValue.WString(s)) =>
        WorkId
          .parse(s)
          .left
          .map(e => spec.name + ": " + e.map(_.message).mkString("; "))
          .map(_ => value)
      case (ParamType.CoauthorEdge, WireValue.WString(s)) =>
        CoauthorEdgeId
          .parse(s)
          .left
          .map(e => spec.name + ": " + e.map(_.message).mkString("; "))
          .map(_ => value)
      case (ParamType.Year, WireValue.WNumber(t)) =>
        t.toIntOption match {
          case Some(y) if y >= Limits.MinYear && y <= Limits.MaxYear && t == y.toString =>
            Right(value)
          case _ =>
            Left(
              spec.name + ": must be an integer year " + Limits.MinYear + " to " + Limits.MaxYear
            )
        }
      case (t, other) =>
        Left(spec.name + ": expected " + t.wire + ", got " + WireJson.describe(other))
    }

  private def year(params: Map[String, WireValue], name: String): Option[Int] =
    params.get(name).collect { case WireValue.WNumber(t) => t.toIntOption }.flatten

  /** Binds a template: rejects unknown, missing or ill-typed parameters, out-of-range bounds, and
    * inverted year ranges or a path from a researcher to itself.
    */
  def bind(
      t: QueryTemplate,
      params: Map[String, WireValue],
      bounds: Map[String, Int]
  ): Either[Vector[String], BoundQuery] = {
    val declared = t.params.map(_.name).toSet
    val declaredBounds = t.bounds.map(_.name).toSet
    val unknown = (params.keySet -- declared).toVector.sorted.map("unknown parameter " + _) ++
      (bounds.keySet -- declaredBounds).toVector.sorted.map("unknown bound " + _)
    val missing =
      t.params.filterNot(p => params.contains(p.name)).map("missing parameter " + _.name) ++
        t.bounds.filterNot(b => bounds.contains(b.name)).map("missing bound " + _.name)
    val typed = t.params.flatMap(p => params.get(p.name).map(v => check(p, v))).collect {
      case Left(m) => m
    }
    val ranges = t.bounds.flatMap { b =>
      bounds.get(b.name).collect {
        case v if v < b.min || v > b.max =>
          b.name + " must be " + b.min + " to " + b.max + ", got " + v
      }
    }
    val pairs = Vector(("windowStartYear", "windowEndYear"), ("fromYear", "toYear")).flatMap {
      case (lo, hi) =>
        for (a <- year(params, lo); b <- year(params, hi) if a > b) yield lo + " is after " + hi
    }
    val selfPath = Vector(
      Option.when(
        params.contains("fromResearcherId") && params.get("fromResearcherId") == params.get(
          "toResearcherId"
        )
      )("a path needs two different researchers")
    ).flatten
    val problems = unknown ++ missing ++ typed ++ ranges ++ pairs ++ selfPath
    if (problems.nonEmpty) Left(problems)
    else {
      val text = t.bounds.foldLeft(t.text)((acc, b) =>
        acc.replace("{{" + b.name + "}}", bounds(b.name).toString)
      )
      Right(
        BoundQuery(
          t.name,
          text,
          WireValue.WObject(t.params.map(p => p.name -> params(p.name)))
        )
      )
    }
  }
}
