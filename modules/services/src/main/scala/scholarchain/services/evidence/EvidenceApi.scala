package scholarchain.services.evidence

import scholarchain.domain.{EvidenceId, QueryId, WireValue}
import scholarchain.services.common.*

/** The evidence application service: ownership (R3), bundle membership (R10) and the views. */
final class EvidenceService(store: GuardedRecordStore, val maxScan: Int = EvidenceService.MaxScan) {

  private def visible(p: Principal, record: WireValue): Boolean =
    p.auditAll || J.strAt(record, "principal").contains(p.name)

  private def read(queryId: String, ctx: CallContext): Either[ApiError, Option[WireValue]] =
    store.get(queryId, ctx) match {
      case StoreOutcome.Ok(None)        => Right(None)
      case StoreOutcome.Ok(Some(bytes)) =>
        J.decodeUtf8(bytes).flatMap(J.parse).map(Some(_)).toRight(ApiError.internal)
      case other => Left(store.errorFor(other))
    }

  def evidence(p: Principal, evidenceId: String, ctx: CallContext): Either[ApiError, WireValue] =
    if (!EvidenceId.isValid(evidenceId)) Left(ApiError.invalidId("INVALID_EVIDENCE_ID"))
    else
      // F2: the caller's own entries are listed before the scan cap applies (`audit:all` lists
      // every principal's). The record's principal is still checked on every read.
      (if (p.auditAll) store.citing(evidenceId, ctx)
       else store.citingOwnedBy(evidenceId, p.name, ctx)) match {
        case StoreOutcome.Ok(queryIds) =>
          val it = queryIds.take(maxScan).iterator
          var own = Vector.empty[(String, WireValue)]
          var failure: Option[ApiError] = None
          while (it.hasNext && failure.isEmpty && own.size < EvidenceItemView.MaxListedQueries) {
            val q = it.next()
            read(q, ctx) match {
              case Left(e)                         => failure = Some(e)
              case Right(Some(r)) if visible(p, r) => own = own :+ (q -> r)
              case Right(_)                        => ()
            }
          }
          failure match {
            case Some(e) => Left(e)
            case None    =>
              own.headOption.flatMap { case (_, r) =>
                EvidenceItemView.entry(r, evidenceId)
              } match {
                case None    => Left(ApiError.notFound("EVIDENCE_NOT_FOUND"))
                case Some(e) => Right(EvidenceItemView.build(e, own.map(_._1)))
              }
          }
        case other => Left(store.errorFor(other))
      }

  def explain(p: Principal, queryId: String, ctx: CallContext): Either[ApiError, WireValue] =
    if (!QueryId.isValid(queryId)) Left(ApiError.invalidId("INVALID_QUERY_ID"))
    else
      read(queryId, ctx).flatMap {
        case Some(r) if visible(p, r) => Right(ExplainView.build(r))
        case _                        => Left(ApiError.notFound("QUERY_NOT_FOUND"))
      }
}

object EvidenceService {

  /** At most this many query records are read per evidence request (provisional-store limit). */
  val MaxScan = 1000
}

/** evidence-api: `GET /v1/evidence/{evidenceId}`, `GET /v1/explain/{queryId}`. */
object EvidenceApi {
  val UnitName = "evidence-api"

  final case class Deps(
      store: QueryRecordStore,
      clock: Clock,
      logSink: String => Unit,
      maxScan: Int = EvidenceService.MaxScan
  )

  def start(cfg: EvidenceConfig, auth: LocalTokenAuth, deps: Deps): RunningUnit = {
    val log = new JsonLog(UnitName, deps.logSink)
    val metrics = new Metrics(UnitName)
    val breaker =
      new Breaker("recordStore", cfg.common.breakerThreshold, cfg.common.breakerOpenMs, deps.clock)
    val store = new GuardedRecordStore(deps.store, cfg.storeTimeoutMs, breaker, metrics, UnitName)
    val service = new EvidenceService(store, deps.maxScan)
    metrics.gauge("p10_breaker_state", "breaker" -> "recordStore")(() => breaker.gaugeValue)
    def checks() = Vector(
      ReadyCheck(
        "recordStore",
        OpsRoutes.breakerStatus(breaker, deps.store.ready(write = false)),
        "LOCAL_DIRECTORY_PROVISIONAL"
      )
    )
    val routes = Vector(
      Route(
        "GET",
        "/v1/evidence/{evidenceId}",
        req =>
          Guard.respond(req)(for {
            p <- Guard.authorize(req, auth, Scopes.EvidenceRead)
            _ <- Guard.noQuery(req)
            body <- service.evidence(p, req.params("evidenceId"), req.callContext)
          } yield HttpResponse.json(200, body))
      ),
      Route(
        "GET",
        "/v1/explain/{queryId}",
        req =>
          Guard.respond(req)(for {
            p <- Guard.authorize(req, auth, Scopes.AuditRead)
            _ <- Guard.noQuery(req)
            body <- service.explain(p, req.params("queryId"), req.callContext)
          } yield HttpResponse.json(200, body))
      )
    ) ++ OpsRoutes(
      UnitName,
      metrics,
      () => checks(),
      Vector(
        "reads persisted query records from the local record directory (LOCAL_DIRECTORY_PROVISIONAL)"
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
        store.shutdown()
      }
    )
  }

  /** R9: a missing record directory refuses startup before binding, naming the variable. */
  def startFromEnv(env: Map[String, String]): RunningUnit = {
    val cfg = EvidenceConfig.from(env)
    val auth = LocalTokenAuth.load(new EnvReader(env).authFile())
    start(
      cfg,
      auth,
      Deps(new LocalDirectoryRecordStore(cfg.recordDir), Clock.system, JsonLog.stdoutSink)
    )
  }
}

/** Entry point of the evidence-api unit (port 18082 by default). */
object EvidenceApiMain {
  def main(args: Array[String]): Unit = UnitMain.run(EvidenceApi.UnitName, EvidenceApi.startFromEnv)
}
