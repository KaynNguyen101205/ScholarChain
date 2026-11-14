package scholarchain.services.common

import scholarchain.domain.WireValue

/** One readiness check (record 002 §11). */
final case class ReadyCheck(name: String, status: String, adapter: String)

/** Route helpers shared by the three units. */
object Guard {

  /** 401 for a missing, malformed or unknown token; 403 for a missing scope. */
  def authorize(
      req: HttpRequest,
      auth: LocalTokenAuth,
      scope: String
  ): Either[ApiError, Principal] =
    auth.authenticate(req.headerAll("Authorization")) match {
      case None                     => Left(ApiError.unauthenticated)
      case Some(p) if !p.has(scope) =>
        req.log.principal = Some(p.name)
        Left(ApiError.forbidden)
      case Some(p) =>
        req.log.principal = Some(p.name)
        Right(p)
    }

  private val SafeName = "[A-Za-z0-9_.-]{1,64}".r

  /** A route without query parameters: any query string is 400 UNKNOWN_PARAMETER. */
  def noQuery(req: HttpRequest): Either[ApiError, Unit] =
    req.rawQuery.filter(_.nonEmpty) match {
      case None    => Right(())
      case Some(_) =>
        val first = req.queryParams.flatMap(_.headOption.map(_._1)).filter(SafeName.matches)
        Left(ApiError.unknownParameter(first.getOrElse("(query string)")))
    }

  def respond(req: HttpRequest)(result: Either[ApiError, HttpResponse]): HttpResponse =
    result.fold(e => HttpResponse.error(e, req.ids), identity)
}

/** `/healthz`, `/readyz` and `/metrics` of one unit. They are unauthenticated, bound to loopback,
  * and expose no secret, token, path or configuration value.
  */
object OpsRoutes {
  def apply(
      unit: String,
      metrics: Metrics,
      checks: () => Vector[ReadyCheck],
      limits: Vector[String]
  ): Vector[Route] = Vector(
    Route(
      "GET",
      "/healthz",
      _ =>
        HttpResponse.json(
          200,
          J.obj(
            "status" -> J.str("UP"),
            "unit" -> J.str(unit),
            "schemaVersion" -> J.str("p10-health-v1"),
            "dataMode" -> J.str(Labels.DataMode),
            "fixture" -> J.str(Labels.Fixture)
          )
        )
    ),
    Route(
      "GET",
      "/readyz",
      _ => {
        val cs = checks()
        val ready = cs.forall(_.status == "UP")
        HttpResponse.json(if (ready) 200 else 503, readyBody(unit, cs, limits, ready))
      }
    ),
    Route(
      "GET",
      "/metrics",
      _ => HttpResponse.text(200, metrics.render(), "text/plain; version=0.0.4; charset=utf-8")
    )
  )

  def readyBody(
      unit: String,
      cs: Vector[ReadyCheck],
      limits: Vector[String],
      ready: Boolean
  ): WireValue =
    J.obj(
      "schemaVersion" -> J.str("p10-ready-v1"),
      "unit" -> J.str(unit),
      "status" -> J.str(if (ready) "READY" else "NOT_READY"),
      "mode" -> J.str("FIXTURE"),
      "realIntegrationReady" -> J.bool(false),
      "checks" -> J.arr(
        cs.map(c =>
          J.obj("name" -> J.str(c.name), "status" -> J.str(c.status), "adapter" -> J.str(c.adapter))
        )
      ),
      "limits" -> J.strs(limits),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture)
    )

  def breakerStatus(b: Breaker, up: => Boolean): String =
    if (b.isOpen) "OPEN" else if (up) "UP" else "DOWN"
}
