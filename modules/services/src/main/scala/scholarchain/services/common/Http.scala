package scholarchain.services.common

import java.io.InputStream
import java.net.{InetAddress, InetSocketAddress}
import java.nio.charset.StandardCharsets
import java.util.concurrent.{
  ArrayBlockingQueue,
  CountDownLatch,
  ThreadFactory,
  ThreadPoolExecutor,
  TimeUnit
}
import java.util.concurrent.atomic.AtomicInteger

import scala.jdk.CollectionConverters.*
import scala.util.control.NonFatal

import com.sun.net.httpserver.{HttpExchange, HttpServer}

import scholarchain.domain.WireValue

/** Per-request fields a handler may add to the request log line. Only safe values are set here. */
final class LogFields {
  @volatile var principal: Option[String] = None
  @volatile var questionLength: Option[Int] = None
  @volatile var questionSha256Prefix: Option[String] = None
}

/** One parsed HTTP request. The body is read only on demand and only up to a bound. */
final class HttpRequest(
    val method: String,
    val path: String,
    val rawQuery: Option[String],
    headers: Map[String, Vector[String]],
    body: InputStream,
    val ids: RequestIds,
    val receivedNanos: Long,
    val params: Map[String, String]
) {
  val log: LogFields = new LogFields

  def headerAll(name: String): Vector[String] =
    headers.getOrElse(name.toLowerCase(java.util.Locale.ROOT), Vector.empty)
  def header(name: String): Option[String] = headerAll(name).headOption

  def callContext: CallContext = CallContext(ids.traceId, ids.requestId)

  /** Reads at most `limit + 1` bytes; more than `limit` is 413. */
  def readBody(limit: Int): Either[ApiError, Array[Byte]] = {
    val declared = header("Content-Length").flatMap(_.trim.toLongOption)
    if (declared.exists(_ > limit)) Left(ApiError.payloadTooLarge)
    else {
      val bytes = body.readNBytes(limit + 1)
      if (bytes.length > limit) Left(ApiError.payloadTooLarge) else Right(bytes)
    }
  }

  /** Query parameters as (name, value) pairs, percent-decoded. None when the string is malformed.
    */
  def queryParams: Option[Vector[(String, String)]] = rawQuery match {
    case None | Some("") => Some(Vector.empty)
    case Some(q)         =>
      val decoded = q.split("&", -1).toVector.map { kv =>
        val i = kv.indexOf('=')
        val (k, v) = if (i < 0) (kv, "") else (kv.substring(0, i), kv.substring(i + 1))
        (Http.decode(k), Http.decode(v))
      }
      if (decoded.exists { case (k, v) => k.forall(_.isEmpty) || v.isEmpty }) None
      else Some(decoded.map { case (k, v) => k.get -> v.get })
  }
}

/** One response. `errorCode` is for the log line and metrics only. */
final case class HttpResponse(
    status: Int,
    body: Array[Byte],
    headers: Vector[(String, String)] = Vector.empty,
    errorCode: Option[String] = None,
    contentType: String = "application/json; charset=utf-8"
)

object HttpResponse {
  def json(
      status: Int,
      v: WireValue,
      headers: Vector[(String, String)] = Vector.empty
  ): HttpResponse =
    HttpResponse(status, J.bytes(v), headers)

  def error(e: ApiError, ids: RequestIds): HttpResponse =
    HttpResponse(e.status, J.bytes(e.body(ids)), e.headers, Some(e.code))

  def text(status: Int, s: String, contentType: String): HttpResponse =
    HttpResponse(status, s.getBytes(StandardCharsets.UTF_8), contentType = contentType)
}

/** A route: method plus a path template such as `/v1/jobs/{jobId}/result`. */
final case class Route(method: String, template: String, handler: HttpRequest => HttpResponse) {
  val segments: Vector[String] = template.split("/", -1).toVector

  def matchPath(parts: Vector[String]): Option[Map[String, String]] =
    if (parts.size != segments.size) None
    else {
      val pairs = segments.zip(parts)
      if (pairs.forall { case (t, p) => (t.startsWith("{") && p.nonEmpty) || t == p })
        Some(pairs.collect {
          case (t, p) if t.startsWith("{") => t.substring(1, t.length - 1) -> p
        }.toMap)
      else None
    }
}

object Http {

  /** Strict percent-decoding (no '+' to space). None on a malformed escape or invalid UTF-8. */
  def decode(s: String): Option[String] = {
    val out = new java.io.ByteArrayOutputStream
    var i = 0
    var ok = true
    while (ok && i < s.length) {
      val c = s.charAt(i)
      if (c == '%') {
        val h = if (i + 3 <= s.length) s.substring(i + 1, i + 3) else ""
        if (h.matches("[0-9A-Fa-f]{2}")) {
          out.write(Integer.parseInt(h, 16))
          i += 3
        } else ok = false
      } else {
        out.write(s.substring(i, i + 1).getBytes(StandardCharsets.UTF_8))
        i += 1
      }
    }
    if (!ok) None else J.decodeUtf8(out.toByteArray)
  }
}

/** A running unit: its bound port and a stop hook. */
final class RunningUnit(val unit: String, val host: String, val port: Int, stopHook: () => Unit) {
  private val stopped = new CountDownLatch(1)
  def baseUrl: String =
    if (host.contains(":")) s"http://[$host]:$port" else s"http://$host:$port"
  def stop(): Unit = synchronized {
    if (stopped.getCount > 0) {
      stopHook()
      stopped.countDown()
    }
  }
  def awaitStop(): Unit = stopped.await()
}

/** The HTTP server of one unit: routing (404/405), request and trace IDs, the response bound, the
  * request log line and request metrics. Handlers only parse, authorize, call one application
  * service and map the result.
  */
final class ServiceHttpServer(
    common: CommonConfig,
    routes: Vector[Route],
    metrics: Metrics,
    log: JsonLog
) {
  private val counter = new AtomicInteger(0)
  private val executor = new ThreadPoolExecutor(
    32,
    32,
    60L,
    TimeUnit.SECONDS,
    new ArrayBlockingQueue[Runnable](256),
    new ThreadFactory {
      def newThread(r: Runnable): Thread = {
        val t = new Thread(r, common.unit + "-http-" + counter.incrementAndGet())
        t.setDaemon(true)
        t
      }
    }
  )
  private var server: HttpServer = null

  def start(): Int = {
    server = HttpServer.create(
      new InetSocketAddress(InetAddress.getByName(common.bindHost), common.port),
      128
    )
    server.setExecutor(executor)
    server.createContext("/", (ex: HttpExchange) => handle(ex))
    server.start()
    val port = server.getAddress.getPort
    log.event(
      "bound",
      "address" -> J.str(common.bindHost + ":" + port),
      "dataMode" -> J.str(Labels.DataMode),
      "fixture" -> J.str(Labels.Fixture)
    )
    port
  }

  def stop(): Unit = {
    if (server != null) server.stop(0)
    executor.shutdown()
  }

  private def handle(ex: HttpExchange): Unit = {
    val started = System.nanoTime()
    val headers = ex.getRequestHeaders.asScala.toMap.map { case (k, v) =>
      k.toLowerCase(java.util.Locale.ROOT) -> v.asScala.toVector
    }
    def h(n: String) = headers.get(n.toLowerCase(java.util.Locale.ROOT)).flatMap(_.headOption)
    val ids = RequestIds(
      RequestIds.requestIdFrom(h("X-Request-Id")),
      RequestIds.traceIdFrom(h("traceparent"), h("X-Trace-Id"))
    )
    val uri = ex.getRequestURI
    val path = Option(uri.getRawPath).getOrElse("/")
    val parts = path.split("/", -1).toVector
    val method = ex.getRequestMethod
    val matched = routes.flatMap(r => r.matchPath(parts).map(r -> _))
    var routeLabel = "unmatched"
    var req: HttpRequest = null
    val response: HttpResponse =
      try {
        if (matched.isEmpty) HttpResponse.error(ApiError.routeNotFound, ids)
        else
          matched.find(_._1.method == method) match {
            case None =>
              routeLabel = matched.head._1.template
              HttpResponse.error(
                ApiError.methodNotAllowed(matched.map(_._1.method).distinct.sorted),
                ids
              )
            case Some((route, params)) =>
              routeLabel = route.template
              req = new HttpRequest(
                method,
                path,
                Option(uri.getRawQuery),
                headers,
                ex.getRequestBody,
                ids,
                started,
                params
              )
              route.handler(req)
          }
      } catch {
        case NonFatal(e) =>
          log.event(
            "handler_exception",
            "route" -> J.str(routeLabel),
            "exceptionClass" -> J.str(e.getClass.getName),
            "traceId" -> J.str(ids.traceId),
            "requestId" -> J.str(ids.requestId)
          )
          HttpResponse.error(ApiError.internal, ids)
      }
    val bounded =
      if (response.body.length > common.maxResponseBytes) {
        log.event(
          "response_over_bound",
          "route" -> J.str(routeLabel),
          "traceId" -> J.str(ids.traceId),
          "requestId" -> J.str(ids.requestId)
        )
        HttpResponse.error(ApiError.internal, ids)
      } else response
    try {
      val out = ex.getResponseHeaders
      out.set("Content-Type", bounded.contentType)
      out.set("X-Request-Id", ids.requestId)
      out.set("X-Trace-Id", ids.traceId)
      out.set("Cache-Control", "no-store")
      out.set("X-Content-Type-Options", "nosniff")
      bounded.headers.foreach { case (k, v) => out.set(k, v) }
      val len = if (bounded.body.isEmpty) -1L else bounded.body.length.toLong
      ex.sendResponseHeaders(bounded.status, len)
      if (bounded.body.nonEmpty) ex.getResponseBody.write(bounded.body)
    } catch { case NonFatal(_) => () }
    finally ex.close()
    val latencyMs = (System.nanoTime() - started) / 1000000L
    metrics.inc(
      "p10_http_requests_total",
      "route" -> routeLabel,
      "method" -> method,
      "status" -> bounded.status.toString
    )
    metrics.observeLatency(latencyMs)
    val lf = Option(req).map(_.log)
    log.event(
      "request",
      Vector(
        Some("route" -> J.str(routeLabel)),
        Some("method" -> J.str(method)),
        Some("status" -> J.int(bounded.status)),
        Some("error" -> J.optStr(bounded.errorCode)),
        Some("latencyMs" -> J.long(latencyMs)),
        Some("traceId" -> J.str(ids.traceId)),
        Some("requestId" -> J.str(ids.requestId)),
        Some("principal" -> J.optStr(lf.flatMap(_.principal))),
        lf.flatMap(_.questionLength).map(n => "questionLength" -> J.int(n)),
        lf.flatMap(_.questionSha256Prefix).map(p => "questionSha256Prefix" -> J.str(p))
      ).flatten*
    )
  }
}

/** Shared entry-point behaviour of the three mains. */
object UnitMain {
  def run(unit: String, start: Map[String, String] => RunningUnit): Unit = {
    val u =
      try start(sys.env)
      catch {
        case r: StartupRefusal =>
          System.err.println(unit + " refused to start: " + r.getMessage)
          System.exit(2)
          null
        case _: java.net.BindException =>
          System.err.println(unit + " refused to start: the configured port is not available")
          System.exit(2)
          null
        case NonFatal(e) =>
          System.err.println(unit + " failed to start: " + e.getClass.getName)
          System.exit(3)
          null
      }
    Runtime.getRuntime.addShutdownHook(new Thread(() => u.stop()))
    u.awaitStop()
  }
}
