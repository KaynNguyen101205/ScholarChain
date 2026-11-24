package scholarchain.services.graph

import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.{
  ArrayBlockingQueue,
  Callable,
  ExecutionException,
  RejectedExecutionException,
  ThreadFactory,
  ThreadPoolExecutor,
  TimeUnit,
  TimeoutException
}
import java.util.concurrent.atomic.AtomicInteger

import scala.util.Try
import scala.util.control.NonFatal

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.rag.runtime.RuntimeFixture
import scholarchain.services.common.*

/** Cursor codec (R11): base64url without padding of `{"v": 1, "run", "fp", "after"}`. */
object GraphCursor {
  def fingerprint(
      nodeId: String,
      direction: String,
      depth: Int,
      edgeTypes: Vector[String],
      limit: Int
  ): String =
    Hashes
      .sha256Hex(
        Vector(nodeId, direction, depth.toString, edgeTypes.sorted.mkString(","), limit.toString)
          .mkString("\n")
      )
      .take(32)

  def encode(run: String, fp: String, after: NeighborKey): String =
    Base64.getUrlEncoder.withoutPadding.encodeToString(
      J.bytes(
        J.obj(
          "v" -> J.int(1),
          "run" -> J.str(run),
          "fp" -> J.str(fp),
          "after" -> J.arr(Vector(J.int(after.hop), J.str(after.edgeType), J.str(after.neighborId)))
        )
      )
    )

  def decode(cursor: String, run: String, fp: String): Option[NeighborKey] =
    if (!cursor.matches("[A-Za-z0-9_-]{1,2048}")) None
    else
      for {
        bytes <- Try(Base64.getUrlDecoder.decode(cursor)).toOption
        text <- J.decodeUtf8(bytes)
        v <- J.parse(text)
        if J.at(v, "v").contains(WNumber("1"))
        if J.strAt(v, "run").contains(run) && J.strAt(v, "fp").contains(fp)
        key <- J.at(v, "after") match {
          case Some(WArray(Vector(WNumber(h), WString(t), WString(n))))
              if h.matches("[0-9]{1,3}") =>
            Some(NeighborKey(h.toInt, t, n))
          case _ => None
        }
      } yield key
}

/** The graph application service: parameter rules (R11), the port call under its timeout and
  * breaker, and the bodies (record 002 §9).
  */
final class GraphService(
    port: GraphExplorationPort,
    timeoutMs: Long,
    breaker: Breaker,
    metrics: Metrics
) {
  private val counter = new AtomicInteger(0)
  private val pool = new ThreadPoolExecutor(
    4,
    4,
    60L,
    TimeUnit.SECONDS,
    new ArrayBlockingQueue[Runnable](64),
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, "graph-api-source-" + counter.incrementAndGet())
        t.setDaemon(true)
        t
      }
    }
  )

  def shutdown(): Unit = pool.shutdown()

  private def call[A](body: => A): Either[ApiError, A] =
    breaker.acquire() match {
      case Some(wait) => Left(ApiError.dependencyUnavailable(Breaker.retryAfterSeconds(wait)))
      case None       =>
        try {
          val f = pool.submit(new Callable[A] { def call(): A = body })
          try {
            val a = f.get(timeoutMs, TimeUnit.MILLISECONDS)
            breaker.success()
            Right(a)
          } catch {
            case _: TimeoutException =>
              breaker.failure()
              metrics.inc("p10_timeouts_total", "kind" -> "graph")
              Left(ApiError.graphTimeout)
            case _: ExecutionException =>
              breaker.failure()
              Left(ApiError.dependencyUnavailable(1))
          }
        } catch {
          case _: RejectedExecutionException =>
            breaker.neutral()
            Left(ApiError.dependencyUnavailable(1))
        }
    }

  private def window: WireValue =
    J.obj("startYear" -> J.int(port.window._1), "endYear" -> J.int(port.window._2))

  def node(nodeId: String, ctx: CallContext): Either[ApiError, WireValue] =
    if (!GraphEdgeTypes.isNodeId(nodeId)) Left(ApiError.invalidId("INVALID_NODE_ID"))
    else
      call(port.node(nodeId, ctx)).flatMap {
        case None    => Left(ApiError.notFound("NODE_NOT_FOUND"))
        case Some(n) =>
          Right(
            J.obj(
              "schemaVersion" -> J.str("p10-graph-node-v1"),
              "nodeId" -> J.str(n.nodeId),
              "nodeType" -> J.str(n.nodeType),
              "properties" -> J.objV(n.properties),
              "graphRunId" -> J.str(port.graphRunId),
              "window" -> window,
              "dataMode" -> J.str(Labels.DataMode),
              "fixture" -> J.str(Labels.Fixture)
            )
          )
      }

  private val Allowed = Set("direction", "depth", "limit", "edgeTypes", "cursor")
  private val SafeName = "[A-Za-z0-9_.-]{1,64}".r

  private def intParam(
      name: String,
      raw: Option[String],
      default: Int,
      lo: Int,
      hi: Int
  ): Either[ApiError, Int] =
    raw match {
      case None => Right(default)
      // F5 / R11: an integer token (optional sign, then digits) out of range is 422 whatever its
      // magnitude; only a value that is not an integer token is 400. The digit count is bounded by
      // the request line, and BigInt avoids any overflow.
      case Some(v) if v.matches("[+-]?[0-9]+") =>
        val i = BigInt(v)
        if (i < lo || i > hi) Left(ApiError.boundViolation(name)) else Right(i.toInt)
      case Some(_) => Left(ApiError.invalidParameter(name))
    }

  def neighbors(
      nodeId: String,
      params: Option[Vector[(String, String)]],
      ctx: CallContext
  ): Either[ApiError, WireValue] =
    for {
      _ <- Either.cond(GraphEdgeTypes.isNodeId(nodeId), (), ApiError.invalidId("INVALID_NODE_ID"))
      ps <- params.toRight(ApiError.invalidParameter("(query string)"))
      _ <- ps.find(p => !Allowed.contains(p._1)) match {
        case Some((n, _)) =>
          Left(ApiError.unknownParameter(if (SafeName.matches(n)) n else "(unprintable name)"))
        case None => Right(())
      }
      _ <- ps.groupBy(_._1).find(_._2.size > 1) match {
        case Some((n, _)) => Left(ApiError.invalidParameter(n))
        case None         => Right(())
      }
      m = ps.toMap
      direction <- m.get("direction") match {
        case None                              => Right("both")
        case Some(d @ ("in" | "out" | "both")) => Right(d)
        case Some(_)                           => Left(ApiError.invalidParameter("direction"))
      }
      depth <- intParam("depth", m.get("depth"), 1, 1, 3)
      limit <- intParam("limit", m.get("limit"), 50, 1, 200)
      edgeTypes <- m.get("edgeTypes") match {
        case None    => Right(Vector(GraphEdgeTypes.Coauthored))
        case Some(v) =>
          val names = v.split(",", -1).toVector
          if (names.exists(n => !GraphEdgeTypes.allowlist.contains(n)))
            Left(ApiError.invalidParameter("edgeTypes"))
          else if (names.exists(n => !port.servedEdgeTypes.contains(n)))
            Left(ApiError.unsupportedEdgeType)
          else Right(names.distinct.sorted)
      }
      fp = GraphCursor.fingerprint(nodeId, direction, depth, edgeTypes, limit)
      after <- m.get("cursor") match {
        case None    => Right(None)
        case Some(c) =>
          GraphCursor.decode(c, port.graphRunId, fp).map(Some(_)).toRight(ApiError.invalidCursor)
      }
      outcome <- call(
        port.neighbors(NeighborQuery(nodeId, direction, depth, edgeTypes, limit, after), ctx)
      )
      page <- outcome match {
        case NeighborOutcome.NodeNotFound   => Left(ApiError.notFound("NODE_NOT_FOUND"))
        case NeighborOutcome.BoundExceeded  => Left(ApiError.boundViolation("depth"))
        case p @ NeighborOutcome.Page(_, _) => Right(p)
      }
    } yield {
      val items = page.items.map { i =>
        J.objV(
          Vector(
            "neighborId" -> J.str(i.neighborId),
            "nodeType" -> J.str(i.nodeType),
            "edgeType" -> J.str(i.edgeType),
            "hop" -> J.int(i.hop),
            "viaNodeId" -> J.str(i.viaNodeId)
          ) ++ i.coauthor.toVector.flatMap(e =>
            Vector(
              "jointPublicationCount" -> J.long(e.jointPublicationCount),
              "firstCollaborationYear" -> J.int(e.firstCollaborationYear),
              "lastCollaborationYear" -> J.int(e.lastCollaborationYear),
              "representativeWorkIds" -> J.strs(e.representativeWorkIds.map(_.value))
            )
          )
        )
      }
      val next =
        if (page.hasMore)
          page.items.lastOption.map(i => GraphCursor.encode(port.graphRunId, fp, i.key))
        else None
      J.obj(
        "schemaVersion" -> J.str("p10-graph-neighbors-v1"),
        "nodeId" -> J.str(nodeId),
        "direction" -> J.str(direction),
        "depth" -> J.int(depth),
        "limit" -> J.int(limit),
        "edgeTypes" -> J.strs(edgeTypes),
        "items" -> J.arr(items),
        "nextCursor" -> J.optStr(next),
        "graphRunId" -> J.str(port.graphRunId),
        "window" -> window,
        "dataMode" -> J.str(Labels.DataMode),
        "fixture" -> J.str(Labels.Fixture)
      )
    }
}

/** graph-api: `GET /v1/graph/nodes/{nodeId}`, `GET /v1/graph/nodes/{nodeId}/neighbors`. */
object GraphApi {
  val UnitName = "graph-api"

  final case class Deps(port: GraphExplorationPort, clock: Clock, logSink: String => Unit)

  def start(cfg: GraphConfig, auth: LocalTokenAuth, deps: Deps): RunningUnit = {
    val log = new JsonLog(UnitName, deps.logSink)
    val metrics = new Metrics(UnitName)
    val breaker =
      new Breaker("graphSource", cfg.common.breakerThreshold, cfg.common.breakerOpenMs, deps.clock)
    metrics.gauge("p10_breaker_state", "breaker" -> "graphSource")(() => breaker.gaugeValue)
    val service = new GraphService(deps.port, cfg.graphTimeoutMs, breaker, metrics)
    def checks() = Vector(
      ReadyCheck("graphSource", OpsRoutes.breakerStatus(breaker, true), deps.port.adapter)
    )
    val routes = Vector(
      Route(
        "GET",
        "/v1/graph/nodes/{nodeId}",
        req =>
          Guard.respond(req)(for {
            _ <- Guard.authorize(req, auth, Scopes.GraphRead)
            _ <- Guard.noQuery(req)
            body <- service.node(req.params("nodeId"), req.callContext)
          } yield HttpResponse.json(200, body))
      ),
      Route(
        "GET",
        "/v1/graph/nodes/{nodeId}/neighbors",
        req =>
          Guard.respond(req)(for {
            _ <- Guard.authorize(req, auth, Scopes.GraphRead)
            body <- service.neighbors(req.params("nodeId"), req.queryParams, req.callContext)
          } yield HttpResponse.json(200, body))
      )
    ) ++ OpsRoutes(
      UnitName,
      metrics,
      () => checks(),
      Vector(
        "serves the SYNTHETIC_FIXTURE graph pinned to its bound run and default window (FIXTURE_GRAPH_PROVISIONAL)"
      )
    )
    val server = new ServiceHttpServer(cfg.common, routes, metrics, log)
    val port = server.start()
    new RunningUnit(
      UnitName,
      cfg.common.bindHost,
      port,
      () => {
        server.stop()
        service.shutdown()
      }
    )
  }

  def startFromEnv(env: Map[String, String]): RunningUnit = {
    val cfg = GraphConfig.from(env)
    val auth = LocalTokenAuth.load(new EnvReader(env).authFile())
    val fixture =
      try RuntimeFixture.load
      catch { case NonFatal(_) => throw new StartupRefusal("the P9 fixture failed to load") }
    start(
      cfg,
      auth,
      Deps(new FixtureGraphExplorationSource(fixture), Clock.system, JsonLog.stdoutSink)
    )
  }
}

/** Entry point of the graph-api unit (port 18083 by default). */
object GraphApiMain {
  def main(args: Array[String]): Unit = UnitMain.run(GraphApi.UnitName, GraphApi.startFromEnv)
}
