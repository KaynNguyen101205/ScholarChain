package scholarchain.services.query

import scala.util.control.NonFatal

import scholarchain.rag.runtime.RuntimeFixture
import scholarchain.services.common.*

/** Collaborators of query-api. Tests replace the factory, store or clock here, never over HTTP. */
final case class QueryDeps(
    factory: RuntimeFactory,
    store: QueryRecordStore,
    clock: Clock,
    logSink: String => Unit,
    hooks: QueryHooks = QueryHooks.none
)

/** query-api: `POST /v1/query`, `GET /v1/jobs/{jobId}`, `GET /v1/jobs/{jobId}/result`. */
object QueryApi {
  val UnitName = "query-api"

  val limits: Vector[String] = Vector(
    "idempotency records are process-local: a restart forgets them and replicas do not share them (replacement: D-P7)",
    "jobs are process-local: a restart forgets them and replicas do not share them (replacement: D-P7)",
    "persisted query records survive a restart in the local record directory (LOCAL_DIRECTORY_PROVISIONAL)"
  )

  /** Builds and binds query-api from validated configuration. */
  def start(cfg: QueryConfig, auth: LocalTokenAuth, deps: QueryDeps): RunningUnit = {
    val log = new JsonLog(UnitName, deps.logSink)
    val metrics = new Metrics(UnitName)
    val storeBreaker =
      new Breaker("recordStore", cfg.common.breakerThreshold, cfg.common.breakerOpenMs, deps.clock)
    val runtimeBreaker =
      new Breaker("runtime", cfg.common.breakerThreshold, cfg.common.breakerOpenMs, deps.clock)
    val store =
      new GuardedRecordStore(deps.store, cfg.storeTimeoutMs, storeBreaker, metrics, UnitName)
    val idem =
      new IdempotencyStore(cfg.idempotencyTtlSeconds * 1000L, cfg.idempotencyMaxEntries, deps.clock)
    val service =
      new QueryService(
        cfg,
        deps.factory,
        store,
        runtimeBreaker,
        idem,
        metrics,
        log,
        deps.clock,
        deps.hooks
      )

    def checks(): Vector[ReadyCheck] = Vector(
      ReadyCheck("runtime", OpsRoutes.breakerStatus(runtimeBreaker, true), deps.factory.adapter),
      ReadyCheck(
        "recordStore",
        OpsRoutes.breakerStatus(storeBreaker, deps.store.ready(write = true)),
        "LOCAL_DIRECTORY_PROVISIONAL"
      )
    )

    val routes = Vector(
      Route("POST", "/v1/query", req => postQuery(req, cfg, auth, service)),
      Route(
        "GET",
        "/v1/jobs/{jobId}",
        req =>
          Guard.respond(req)(for {
            p <- Guard.authorize(req, auth, Scopes.QueryRead)
            _ <- Guard.noQuery(req)
            body <- service.jobStatus(p, req.params("jobId"))
          } yield HttpResponse.json(200, body))
      ),
      Route(
        "GET",
        "/v1/jobs/{jobId}/result",
        req =>
          Guard.respond(req)(for {
            p <- Guard.authorize(req, auth, Scopes.QueryRead)
            _ <- Guard.noQuery(req)
            bytes <- service.jobResult(p, req.params("jobId"))
          } yield HttpResponse(200, bytes))
      )
    ) ++ OpsRoutes(UnitName, metrics, () => checks(), limits)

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

  /** T1 steps 1 and 2, then the application service. */
  private def postQuery(
      req: HttpRequest,
      cfg: QueryConfig,
      auth: LocalTokenAuth,
      service: QueryService
  ): HttpResponse =
    Guard.respond(req)(for {
      principal <- Guard.authorize(req, auth, Scopes.QuerySubmit)
      _ <- Either.cond(
        QueryRequest.jsonMediaType(req.header("Content-Type")),
        (),
        ApiError.unsupportedMediaType
      )
      bytes <- req.readBody(cfg.maxRequestBytes)
      text <- J.decodeUtf8(bytes).toRight(ApiError.invalidRequest("$"))
      q <- QueryRequest.validate(text)
      _ <- Guard.noQuery(req)
      key <- req.headerAll("Idempotency-Key") match {
        case Vector()                                              => Right(None)
        case Vector(k) if QueryRequest.IdempotencyKeyRe.matches(k) => Right(Some(k))
        case _ => Left(ApiError.invalidId("INVALID_IDEMPOTENCY_KEY"))
      }
    } yield {
      req.log.questionLength = Some(q.question.length)
      req.log.questionSha256Prefix = Some(Hashes.sha256Hex(q.question).take(16))
      service.submit(principal, q, key, req.ids, req.receivedNanos)
    })

  /** Production wiring from the environment. Refuses before binding on any invalid setting. */
  def startFromEnv(env: Map[String, String]): RunningUnit = {
    val cfg = QueryConfig.from(env)
    val auth = LocalTokenAuth.load(new EnvReader(env).authFile())
    val fixture =
      try RuntimeFixture.load
      catch { case NonFatal(_) => throw new StartupRefusal("the P9 fixture failed to load") }
    val store = new LocalDirectoryRecordStore(cfg.recordDir)
    store.initForWrite()
    start(
      cfg,
      auth,
      QueryDeps(new FixtureRuntimeFactory(fixture), store, Clock.system, JsonLog.stdoutSink)
    )
  }
}

/** Entry point of the query-api unit (port 18081 by default). */
object QueryApiMain {
  def main(args: Array[String]): Unit = UnitMain.run(QueryApi.UnitName, QueryApi.startFromEnv)
}
