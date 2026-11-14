package scholarchain.services.graph

import scala.collection.mutable

import scholarchain.domain.{CoauthorEdge, IdGrammar, WireValue}
import scholarchain.rag.runtime.{GraphBinding, RuntimeFixture}
import scholarchain.services.common.{CallContext, J}

/** One graph node (record 002 §9). */
final case class GraphNode(
    nodeId: String,
    nodeType: String,
    properties: Vector[(String, WireValue)]
)

/** One neighbour at its smallest hop. `coauthor` is set for COAUTHORED_WITH items. */
final case class NeighborItem(
    hop: Int,
    edgeType: String,
    neighborId: String,
    nodeType: String,
    viaNodeId: String,
    coauthor: Option[CoauthorEdge]
) {
  def key: NeighborKey = NeighborKey(hop, edgeType, neighborId)
}

/** The deterministic sort key: hop, then edge type, then neighbour ID (ASCII). */
final case class NeighborKey(hop: Int, edgeType: String, neighborId: String) {
  def after(other: NeighborKey): Boolean =
    if (hop != other.hop) hop > other.hop
    else if (edgeType != other.edgeType) edgeType > other.edgeType
    else neighborId > other.neighborId
}

object NeighborKey {
  val ordering: Ordering[NeighborKey] = Ordering.by(k => (k.hop, k.edgeType, k.neighborId))
}

final case class NeighborQuery(
    nodeId: String,
    direction: String,
    depth: Int,
    edgeTypes: Vector[String],
    limit: Int,
    after: Option[NeighborKey]
)

enum NeighborOutcome {
  case Page(items: Vector[NeighborItem], hasMore: Boolean)
  case NodeNotFound
  case BoundExceeded
}

/** Provisional graph read port (record 002 §1). Replaced by the Phase 7 Neptune read port and the
  * Phase 6 graph exports (D-P6, D-P7). The bounded neighbourhood expansion lives here, not in a
  * route. Every call receives the trace and request IDs.
  */
trait GraphExplorationPort {
  def adapter: String
  def graphRunId: String
  def window: (Int, Int)
  def servedEdgeTypes: Set[String]
  def node(id: String, ctx: CallContext): Option[GraphNode]
  def neighbors(q: NeighborQuery, ctx: CallContext): NeighborOutcome
}

object GraphEdgeTypes {
  val Coauthored = "COAUTHORED_WITH"
  val Authored = "AUTHORED"
  val allowlist: Vector[String] =
    Vector(Coauthored, Authored, "HAS_TOPIC", "AFFILIATED_WITH", "PUBLISHED_IN")

  def isNodeId(id: String): Boolean =
    IdGrammar.isHashed("scr1", id) || IdGrammar.isHashed("scw1", id)
}

/** `FixtureGraphExplorationSource`: the P9 SYNTHETIC_FIXTURE graph from `RuntimeFixture.load`,
  * pinned to the bound run and the default window. COAUTHORED_WITH is undirected; AUTHORED runs
  * from researcher to work and holds only works whose year lies inside the bound window (R12).
  */
final class FixtureGraphExplorationSource(fixture: RuntimeFixture, maxVisited: Int = 10000)
    extends GraphExplorationPort {
  import GraphEdgeTypes.*

  val adapter: String = "FIXTURE_GRAPH_PROVISIONAL"
  private val binding = GraphBinding(fixture.boundRun, fixture.defaultWindow)
  val graphRunId: String = binding.runId.value
  val window: (Int, Int) = (binding.window.startYear, binding.window.endYear)
  val servedEdgeTypes: Set[String] = Set(Coauthored, Authored)

  private val researchers = fixture.researchers.map(r => r.id.value -> r).toMap
  private val works = fixture.works.map(w => w.id.value -> w).toMap
  private def inWindow(year: Int): Boolean = year >= window._1 && year <= window._2

  private val coauthors: Map[String, Vector[(String, CoauthorEdge)]] =
    fixture.edges
      .getOrElse(binding, Vector.empty)
      .flatMap(e =>
        Vector(
          e.researcherA.value -> (e.researcherB.value -> e),
          e.researcherB.value -> (e.researcherA.value -> e)
        )
      )
      .groupMap(_._1)(_._2)

  private val authoredWorks: Map[String, Vector[String]] =
    fixture.works
      .filter(w => inWindow(w.year))
      .flatMap(w => w.authorIds.map(a => a.value -> w.id.value))
      .groupMap(_._1)(_._2)

  private val workAuthors: Map[String, Vector[String]] =
    fixture.works
      .filter(w => inWindow(w.year))
      .map(w => w.id.value -> w.authorIds.map(_.value))
      .toMap

  private def nodeType(id: String): String = if (id.startsWith("scw1:")) "WORK" else "RESEARCHER"

  def node(id: String, ctx: CallContext): Option[GraphNode] =
    researchers
      .get(id)
      .map(r =>
        GraphNode(
          id,
          "RESEARCHER",
          Vector(
            "displayName" -> J.str(r.displayName),
            "institution" -> J.str(r.institution),
            "identityConfidence" -> scholarchain.domain.Enc.dbl(r.confidence)
          )
        )
      )
      .orElse(
        works
          .get(id)
          .map(w =>
            GraphNode(
              id,
              "WORK",
              Vector(
                "title" -> J.str(w.title),
                "year" -> J.int(w.year),
                "teamSize" -> J.int(w.teamSize)
              )
            )
          )
      )

  /** (edge type, neighbour, edge) pairs leaving `id` under the requested direction and types. */
  private def adjacent(
      id: String,
      q: NeighborQuery
  ): Vector[(String, String, Option[CoauthorEdge])] = {
    val co =
      if (q.edgeTypes.contains(Coauthored))
        coauthors.getOrElse(id, Vector.empty).map { case (n, e) => (Coauthored, n, Some(e)) }
      else Vector.empty
    val auth =
      if (q.edgeTypes.contains(Authored)) {
        val out =
          if (q.direction != "in") authoredWorks.getOrElse(id, Vector.empty) else Vector.empty
        val in = if (q.direction != "out") workAuthors.getOrElse(id, Vector.empty) else Vector.empty
        (out ++ in).map(n => (Authored, n, None))
      } else Vector.empty
    co ++ auth
  }

  def neighbors(q: NeighborQuery, ctx: CallContext): NeighborOutcome =
    if (node(q.nodeId, ctx).isEmpty) NeighborOutcome.NodeNotFound
    else {
      val visited = mutable.HashSet(q.nodeId)
      val found = Vector.newBuilder[NeighborItem]
      var frontier = Vector(q.nodeId)
      var hop = 1
      var exceeded = false
      while (hop <= q.depth && frontier.nonEmpty && !exceeded) {
        val candidates = frontier.flatMap(via =>
          adjacent(via, q).collect {
            case (t, n, e) if !visited.contains(n) => NeighborItem(hop, t, n, nodeType(n), via, e)
          }
        )
        val chosen = candidates
          .groupBy(_.neighborId)
          .values
          .map(_.minBy(i => (i.edgeType, i.viaNodeId)))
          .toVector
        if (visited.size + chosen.size > maxVisited) exceeded = true
        else {
          chosen.foreach(i => visited += i.neighborId)
          found ++= chosen
          frontier = chosen.map(_.neighborId).sorted
          hop += 1
        }
      }
      if (exceeded) NeighborOutcome.BoundExceeded
      else {
        val all = found.result().sortBy(_.key)(NeighborKey.ordering)
        val rest = q.after.fold(all)(a => all.filter(_.key.after(a)))
        NeighborOutcome.Page(rest.take(q.limit), rest.size > q.limit)
      }
    }
}
