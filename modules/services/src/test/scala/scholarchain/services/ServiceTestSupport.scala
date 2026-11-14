package scholarchain.services

import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.{ConcurrentLinkedQueue, CountDownLatch, Semaphore, TimeUnit}
import java.util.concurrent.atomic.AtomicInteger

import scala.jdk.CollectionConverters.*

import scholarchain.domain.WireValue
import scholarchain.rag.runtime.{
  FaultInjector,
  FaultMode,
  PlanRequest,
  PortName,
  ReadLog,
  RuntimeConfig,
  RuntimeFixture,
  RuntimePipeline
}
import scholarchain.services.common.*
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.graph.{FixtureGraphExplorationSource, GraphApi, GraphExplorationPort}
import scholarchain.services.lifecycle.{HttpProbe, Probe}
import scholarchain.services.query.{
  FixtureRuntimeFactory,
  QueryApi,
  QueryDeps,
  RuntimeFactory,
  RuntimeRun
}

/** Counts P9 runs of an inner factory. */
final class CountingFactory(inner: RuntimeFactory) extends RuntimeFactory {
  val runs = new AtomicInteger(0)
  def adapter: String = inner.adapter
  def newRun(): RuntimeRun = {
    val r = inner.newRun()
    (req: PlanRequest) => {
      runs.incrementAndGet()
      r.run(req)
    }
  }
}

/** Holds every run at a gate until the test opens it. `entered` is released as each run starts. */
final class GatedFactory(inner: RuntimeFactory) extends RuntimeFactory {
  val runs = new AtomicInteger(0)
  val entered = new Semaphore(0)
  val gate = new CountDownLatch(1)
  def adapter: String = inner.adapter
  def newRun(): RuntimeRun = {
    val r = inner.newRun()
    (req: PlanRequest) => {
      runs.incrementAndGet()
      entered.release()
      gate.await(60, TimeUnit.SECONDS)
      r.run(req)
    }
  }
}

/** A test-only P9 pipeline with an adjusted configuration and fault set (record 002 §10: these
  * reach the service only through the internal factory parameter).
  */
final class ConfiguredFactory(
    config: RuntimeConfig,
    faults: () => FaultInjector,
    fixture: RuntimeFixture
) extends RuntimeFactory {
  val runs = new AtomicInteger(0)
  def adapter: String = "P9_SYNTHETIC_FIXTURE"
  def newRun(): RuntimeRun = {
    val pipeline = RuntimePipeline.fixture(config, faults(), new ReadLog, fixture)
    (req: PlanRequest) => {
      runs.incrementAndGet()
      pipeline.run(req, Vector.empty, None)
    }
  }
}

/** Log lines captured from a unit. */
final class LogCapture {
  val lines = new ConcurrentLinkedQueue[String]()
  val sink: String => Unit = l => lines.add(l)
  def all: Vector[String] = lines.asScala.toVector
  def events(name: String): Vector[String] = all.filter(_.contains("\"event\":\"" + name + "\""))
  def await(name: String, seconds: Int = 20): Boolean = {
    val end = System.nanoTime() + seconds * 1000000000L
    while (events(name).isEmpty && System.nanoTime() < end) Thread.sleep(10)
    events(name).nonEmpty
  }
}

/** A manual clock. `millis` (TTLs, breakers, timestamps) is fully manual; `nanos` (deadlines)
  * follows real time plus a manual offset, so `advance` moves both and fires deadlines at once.
  */
final class ManualClock(start: Long) extends Clock {
  @volatile private var now = start
  @volatile private var offsetNanos = 0L
  def millis(): Long = now
  def nanos(): Long = System.nanoTime() + offsetNanos
  def advance(ms: Long): Unit = {
    now += ms
    offsetNanos += ms * 1000000L
  }
}

/** A fault set the test can change between runs; each run still gets a fresh FaultInjector. */
final class ToggleFaults {
  @volatile var faults: Vector[(PortName, FaultMode)] = Vector.empty
  def fresh(): FaultInjector = {
    val f = new FaultInjector
    faults.foreach { case (p, m) => f.set(p, m) }
    f
  }
}

object TestData {
  val Rq1f: String =
    "Which three researchers have the broadest collaboration networks from 2015 to 2024, and which researchers publish papers with the largest author teams?"
  val Rq3v: String = "Which researchers connect otherwise separate collaboration communities?"
  def body(question: String, extra: (String, WireValue)*): String =
    J.render(J.objV(("question" -> J.str(question)) +: extra.toVector))
}

trait ServiceTestSupport {
  lazy val moduleDir: Path = {
    var p =
      Paths.get(classOf[ServiceTestSupport].getProtectionDomain.getCodeSource.getLocation.toURI)
    while (p != null && p.getFileName.toString != "target") p = p.getParent
    p.getParent
  }
  lazy val targetDir: Path = moduleDir.resolve("target")

  def freshDir(prefix: String): Path = {
    val d = targetDir.resolve("p10-test-tmp").resolve(prefix + "-" + IdGen.base32x26())
    Files.createDirectories(d)
    d
  }

  lazy val fixture: RuntimeFixture = RuntimeFixture.load

  val clientToken: String = Hashes.hex(IdGen.randomBytes(32))
  val otherToken: String = Hashes.hex(IdGen.randomBytes(32))
  lazy val auth: LocalTokenAuth = LocalTokenAuth
    .fromJson(
      LocalTokenAuth.document(
        Vector(
          ("local-client", Hashes.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
          ("local-other", Hashes.sha256Hex(otherToken), LocalTokenAuth.defaultScopes)
        )
      )
    )
    .get

  def common(unit: String): CommonConfig = CommonConfig(unit, "127.0.0.1", 0, 5, 30000L, 1048576)

  def queryConfig(dir: Path): QueryConfig = QueryConfig(
    common = common("query-api"),
    recordDir = dir,
    syncDeadlineMs = 15000L,
    jobDeadlineMs = 60000L,
    workers = 2,
    maxPendingJobs = 32,
    maxRetries = 1,
    idempotencyTtlSeconds = 86400L,
    idempotencyMaxEntries = 10000,
    jobTtlSeconds = 86400L,
    jobMaxEntries = 10000,
    storeTimeoutMs = 2000L,
    maxRequestBytes = 16384
  )

  def localStore(dir: Path): LocalDirectoryRecordStore = {
    val s = new LocalDirectoryRecordStore(dir)
    s.initForWrite()
    s
  }

  def startQuery(
      cfg: QueryConfig,
      factory: RuntimeFactory = null,
      store: QueryRecordStore = null,
      clock: Clock = Clock.system,
      logs: LogCapture = new LogCapture
  ): RunningUnit =
    QueryApi.start(
      cfg,
      auth,
      QueryDeps(
        Option(factory).getOrElse(new FixtureRuntimeFactory(fixture)),
        Option(store).getOrElse(localStore(cfg.recordDir)),
        clock,
        logs.sink
      )
    )

  def startEvidence(
      dir: Path,
      logs: LogCapture = new LogCapture,
      store: QueryRecordStore = null,
      timeoutMs: Long = 2000L
  ): RunningUnit =
    EvidenceApi.start(
      EvidenceConfig(common("evidence-api"), dir, timeoutMs),
      auth,
      EvidenceApi.Deps(
        Option(store).getOrElse(new LocalDirectoryRecordStore(dir)),
        Clock.system,
        logs.sink
      )
    )

  def startGraph(
      port: GraphExplorationPort = null,
      timeoutMs: Long = 2000L,
      logs: LogCapture = new LogCapture
  ): RunningUnit =
    GraphApi.start(
      GraphConfig(common("graph-api"), timeoutMs),
      auth,
      GraphApi.Deps(
        Option(port).getOrElse(new FixtureGraphExplorationSource(fixture)),
        Clock.system,
        logs.sink
      )
    )

  def withUnit[A](u: RunningUnit)(f: RunningUnit => A): A =
    try f(u)
    finally u.stop()

  def bearer(token: String): (String, String) = "Authorization" -> ("Bearer " + token)
  val jsonCt: (String, String) = "Content-Type" -> "application/json"

  def post(u: RunningUnit, body: String, headers: (String, String)*): Probe =
    HttpProbe.send("POST", u.baseUrl + "/v1/query", jsonCt +: headers, Some(body))

  /** A raw-byte POST (for invalid UTF-8 and exact-size bodies). */
  def postBytes(u: RunningUnit, bytes: Array[Byte], headers: (String, String)*): Probe = {
    val b = java.net.http.HttpRequest
      .newBuilder(java.net.URI.create(u.baseUrl + "/v1/query"))
      .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(bytes))
    headers.foreach { case (k, v) => b.header(k, v) }
    val r = java.net.http.HttpClient
      .newHttpClient()
      .send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
    Probe(
      r.statusCode(),
      r.headers().map().asScala.toMap.map { case (k, v) => k.toLowerCase -> v.asScala.toVector },
      r.body()
    )
  }

  def get(u: RunningUnit, path: String, headers: (String, String)*): Probe =
    HttpProbe.send("GET", u.baseUrl + path, headers, None)

  /** The §3 echo rule: a valid X-Request-Id is echoed; the body IDs equal the header IDs. */
  def idsEchoed(p: Probe, requestId: Option[String], traceId: Option[String]): Boolean = {
    val rid = p.header("X-Request-Id")
    val tid = p.header("X-Trace-Id")
    requestId.forall(rid.contains) && traceId.forall(tid.contains) &&
    tid.exists(_.matches("[0-9a-f]{32}")) && rid.exists(_.matches("[A-Za-z0-9._-]{1,64}")) &&
    (p.json.flatMap(J.strAt(_, "error")).isEmpty ||
      (p.str("requestId") == rid && p.str("traceId") == tid))
  }

  def awaitTrue(cond: => Boolean, seconds: Int = 20): Boolean = {
    val end = System.nanoTime() + seconds * 1000000000L
    while (!cond && System.nanoTime() < end) Thread.sleep(20)
    cond
  }

  def metric(u: RunningUnit, line: String): Long =
    get(u, "/metrics").body.linesIterator
      .find(_.startsWith(line + " "))
      .map(_.split(' ').last.toLong)
      .getOrElse(0L)
}
