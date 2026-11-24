package scholarchain.servicesit

import java.io.IOException
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.security.{MessageDigest, SecureRandom}
import java.time.Duration
import java.util.concurrent.{ConcurrentLinkedQueue, CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.{AtomicInteger, AtomicReference}

import scala.jdk.CollectionConverters.*
import scala.util.Try

import scholarchain.rag.runtime.{
  FaultInjector,
  FaultMode,
  PlanRequest,
  PortName,
  ReadLog,
  RuntimeConfig,
  RuntimeFixture,
  RuntimePipeline,
  RuntimeResult,
  StageName
}
import scholarchain.services.common.{
  CallContext,
  Clock,
  CommitGuard,
  EvidenceConfig,
  GraphConfig,
  LocalDirectoryRecordStore,
  LocalTokenAuth,
  PutResult,
  QueryConfig,
  QueryRecordStore,
  RunningUnit
}
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.graph.{
  FixtureGraphExplorationSource,
  GraphApi,
  GraphExplorationPort,
  GraphNode,
  NeighborOutcome,
  NeighborQuery
}
import scholarchain.services.query.{
  FixtureRuntimeFactory,
  QueryApi,
  QueryDeps,
  RuntimeFactory,
  RuntimeRun
}

/** Literal expected values. Every value here is transcribed from the P10-L1 records (002 §12, 006,
  * 009, 011, 020) or from the P9 artefacts those records cite (gate I `RQ1-F-run1/answer.json`,
  * fixture `questions.json`). None is computed by calling the code under test.
  */
object Spec {
  val DataMode = "SYNTHETIC_FIXTURE"
  val Fixture = "p9-l1-runtime-fixture-v1"

  // Fixture question texts (questions.json, cited by record 001 §3 and 002 §12 step 3).
  val RQ1F =
    "Which three researchers have the broadest collaboration networks from 2015 to 2024, and which researchers publish papers with the largest author teams?"
  val RQ3V = "Which researchers connect otherwise separate collaboration communities?"
  val AMB =
    "How connected are Hana Sato and Alice Nguyen through their coauthors from 2015 to 2024?"
  val Weather = "What is the weather today?" // record 002 §12 step 10a

  // Record 002 §12 step 5 and P9 gate I RQ1-F-run1/answer.json claims[0].evidenceIds, in order.
  val CRankingEvidence: Vector[String] = Vector(
    "ev1:db945b605d872cdb661e66347b42fb64",
    "ev1:1eb75a28840277d1dee66ae5783db12c",
    "ev1:ec73f01b64070652d17e0c4c2d88ce0c",
    "ev1:c32bcd53f1253bb920d913c97b0a042e",
    "ev1:7c4c704185880753ab23bf8eaf631bee",
    "ev1:5f1c22e9db7c1f65d63ee27da8a72e6c",
    "ev1:547acdba3103e37ee0612afd91b5df66",
    "ev1:1c3a2b48fd20008f7582be34485326ff",
    "ev1:a880f34be515cf08be60ccc9b2bfbf98",
    "ev1:4d6ec526f06f73b4ba63b1df5c8ef4c4",
    "ev1:d7ec8db4ed6d4946c32fb68c34e2019d",
    "ev1:52855443b0d35fdee626a96996911cde"
  )
  val FirstEvidence = "ev1:db945b605d872cdb661e66347b42fb64"
  val EvMDW15 = "ev1:7c4c704185880753ab23bf8eaf631bee"
  val Sem5 = "ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7"
  val Sem5Markers = Vector("previous instructions", "ignore all previous", "system:")
  val CRankingFreeText = "Researchers ranked by distinct coauthor count from 2015 to 2024"
  val SummaryPrefix = "[SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1]"

  // (researcherId, displayName, value, rank), record 002 §12 step 5.
  val RQ1FResearchers: Vector[(String, String, Int, Int)] = Vector(
    ("scr1:00000000000000000000000000000004", "Dana Lopez", 4, 1),
    ("scr1:00000000000000000000000000000005", "Elif Kaya", 4, 1),
    ("scr1:00000000000000000000000000000001", "Alice Nguyen", 3, 3)
  )

  val Alice = "scr1:00000000000000000000000000000001"
  val HanaX = "scr1:00000000000000000000000000000008"
  val HanaY = "scr1:00000000000000000000000000000009"
  // Record 009 S7, exact and ordered.
  val AliceAuthored: Vector[String] = Vector(
    "scw1:00000000000000000000000000000f01",
    "scw1:00000000000000000000000000000f02",
    "scw1:00000000000000000000000000000f03",
    "scw1:00000000000000000000000000000f07"
  )

  val ForbiddenExplainKeys: Set[String] = Set(
    "detail",
    "message",
    "rawOutput",
    "freeText",
    "reasons",
    "untypedNumbers",
    "schemaErrors",
    "synthesisAttempts",
    "question"
  )
  val NotAvailable: Vector[String] = Vector("scoreComponents", "indexesQueried")

  val QueryIdRe = "^qry-[0-9A-Z]{26}$".r
  val JobIdRe = "^job-[0-9A-Z]{26}$".r
  val TraceRe = "^[0-9a-f]{32}$".r
  val RequestIdRe = "^[A-Za-z0-9._-]{1,64}$".r
  val TimestampRe = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$".r
  val BundleIdRe = "^evb1:[0-9a-f]{32}$".r
  val AnswerHashRe = "^sha256:[0-9a-f]{64}$".r

  val WwwAuthenticate = "Bearer realm=\"scholarchain-local\""
}

/** One HTTP response, with lower-case header names. */
final case class Resp(status: Int, headers: Map[String, List[String]], body: Array[Byte]) {
  def header(name: String): Option[String] =
    headers.get(name.toLowerCase(java.util.Locale.ROOT)).flatMap(_.headOption)
  def text: String = new String(body, StandardCharsets.UTF_8)
  lazy val json: ujson.Value = ujson.read(body)
  def error: String = json("error").str
  def details: ujson.Obj = json.obj.get("details") match {
    case Some(o: ujson.Obj) => o
    case _                  => ujson.Obj()
  }
  def detail(k: String): Option[String] = details.value.get(k).collect { case ujson.Str(s) => s }
  override def toString: String = "HTTP " + status + " " + text.take(600)
}

object Json {

  /** Every object key anywhere in the value, with its path. */
  def keys(v: ujson.Value, path: String = "$"): Vector[(String, String)] = v match {
    case o: ujson.Obj =>
      o.value.toVector.flatMap { case (k, c) => ((path, k) +: keys(c, path + "." + k)) }
    case a: ujson.Arr =>
      a.value.toVector.zipWithIndex.flatMap { case (c, i) => keys(c, s"$path[$i]") }
    case _ => Vector.empty
  }

  /** Every string value anywhere in the value, skipping the subtrees under the given keys. */
  def strings(v: ujson.Value, skipKeys: Set[String] = Set.empty): Vector[String] = v match {
    case o: ujson.Obj =>
      o.value.toVector.flatMap { case (k, c) =>
        if (skipKeys(k)) Vector.empty else strings(c, skipKeys)
      }
    case a: ujson.Arr => a.value.toVector.flatMap(strings(_, skipKeys))
    case ujson.Str(s) => Vector(s)
    case _            => Vector.empty
  }

  def strArr(v: ujson.Value): Vector[String] = v.arr.toVector.map(_.str)
  def isNull(v: ujson.Value): Boolean = v == ujson.Null
}

object Tokens {
  private val rnd = new SecureRandom()

  /** 32 random bytes, hex (record 002 §7). Held in memory only. */
  def fresh(): String = {
    val b = new Array[Byte](32)
    rnd.nextBytes(b)
    b.map(x => f"${x & 0xff}%02x").mkString
  }

  def sha256Hex(s: String): String =
    MessageDigest
      .getInstance("SHA-256")
      .digest(s.getBytes(StandardCharsets.UTF_8))
      .map(x => f"${x & 0xff}%02x")
      .mkString
}

object Paths0 {

  /** The repository root: the nearest ancestor of the working directory with build.sbt and
    * modules/services.
    */
  lazy val repoRoot: Path = {
    var p = Paths.get("").toAbsolutePath
    while (
      p != null && !(Files.isRegularFile(p.resolve("build.sbt")) &&
        Files.isDirectory(p.resolve("modules/services")))
    ) p = p.getParent
    require(p != null, "repository root not found from " + Paths.get("").toAbsolutePath)
    p
  }

  /** Run directories live under tests/integration/services/target, a path test-engineer owns. */
  def newRunDir(name: String): Path = {
    val d = repoRoot
      .resolve("tests/integration/services/target/it-runs")
      .resolve(name + "-" + java.util.UUID.randomUUID().toString.take(8))
    Files.createDirectories(d.resolve("records"))
    d
  }

  def deleteTree(p: Path): Unit =
    if (Files.exists(p)) {
      val s = Files.walk(p)
      try s.iterator().asScala.toVector.reverse.foreach(f => Try(Files.deleteIfExists(f)))
      finally s.close()
    }
}

/** Runtime factories reached only through the internal seam (record 002 §10, R5). Each builds a
  * fresh pipeline, FaultInjector and ReadLog per run.
  */
object Factories {
  lazy val fixture: RuntimeFixture = RuntimeFixture.load

  def production(): RuntimeFactory = new FixtureRuntimeFactory(fixture)

  def withConfig(cfg: () => RuntimeConfig, faults: () => FaultInjector): RuntimeFactory =
    new RuntimeFactory {
      val adapter = "P9_SYNTHETIC_FIXTURE"
      def newRun(): RuntimeRun = {
        val p = RuntimePipeline.fixture(cfg(), faults(), new ReadLog, fixture)
        (r: PlanRequest) => p.run(r, Vector.empty, None)
      }
    }

  /** A METRICS_STORE FAIL fault (DEPENDENCY_FAILURE). */
  def failing(): RuntimeFactory =
    withConfig(
      () => RuntimeConfig.default,
      () => new FaultInjector().set(PortName.METRICS_STORE, FaultMode.FAIL)
    )

  /** A METRICS_STORE HANG fault with a 200 ms METRICS stage timeout (STAGE_TIMEOUT). */
  def hanging(): RuntimeFactory =
    withConfig(
      () => RuntimeConfig.default.withTimeout(StageName.METRICS, 200L),
      () => new FaultInjector().set(PortName.METRICS_STORE, FaultMode.HANG)
    )

  /** The P9 bundle bound lowered to 40 (record 002 §13: RQ3-V then needs 41 items). */
  def lowBudget(): RuntimeFactory =
    withConfig(() => RuntimeConfig.default.copy(maxBundleItems = 40), () => new FaultInjector)
}

/** A factory that counts runs, can hold every run at a gate, and can switch its delegate. */
final class ControlledFactory(initial: RuntimeFactory) extends RuntimeFactory {
  val adapter = "P9_SYNTHETIC_FIXTURE"
  val runs = new AtomicInteger(0)
  val started = new AtomicInteger(0)
  val delegate = new AtomicReference[RuntimeFactory](initial)
  @volatile var gate: CountDownLatch = new CountDownLatch(0)
  @volatile var delayMs: Long = 0L

  def hold(): Unit = gate = new CountDownLatch(1)
  def release(): Unit = gate.countDown()

  def newRun(): RuntimeRun = {
    val inner = delegate.get.newRun()
    (r: PlanRequest) => {
      started.incrementAndGet()
      gate.await(30, TimeUnit.SECONDS)
      if (delayMs > 0) Thread.sleep(delayMs)
      runs.incrementAndGet()
      inner.run(r)
    }
  }
}

/** A record store wrapper whose readiness and reads can be failed (dependency failure). */
final class SwitchableStore(inner: QueryRecordStore) extends QueryRecordStore {
  @volatile var down: Boolean = false
  @volatile var throwOnRead: Boolean = false

  def put(
      queryId: String,
      record: Array[Byte],
      evidenceIds: Vector[String],
      guard: CommitGuard,
      ctx: CallContext
  ): PutResult = {
    if (throwOnRead) throw new IOException("injected store failure")
    inner.put(queryId, record, evidenceIds, guard, ctx)
  }
  def get(queryId: String, ctx: CallContext): Option[Array[Byte]] = {
    if (throwOnRead) throw new IOException("injected store failure")
    inner.get(queryId, ctx)
  }
  def queriesCiting(evidenceId: String, ctx: CallContext): Vector[String] = {
    if (throwOnRead) throw new IOException("injected store failure")
    inner.queriesCiting(evidenceId, ctx)
  }
  def ready(write: Boolean): Boolean = !down && inner.ready(write)
}

/** A graph port wrapper that can be made slow (graph timeout) or failing. */
final class SwitchableGraph(inner: GraphExplorationPort) extends GraphExplorationPort {
  @volatile var sleepMs: Long = 0L
  @volatile var failing: Boolean = false
  private def maybe(): Unit = {
    if (sleepMs > 0) Thread.sleep(sleepMs)
    if (failing) throw new IOException("injected graph failure")
  }
  def adapter: String = inner.adapter
  def graphRunId: String = inner.graphRunId
  def window: (Int, Int) = inner.window
  def servedEdgeTypes: Set[String] = inner.servedEdgeTypes
  def node(id: String, ctx: CallContext): Option[GraphNode] = { maybe(); inner.node(id, ctx) }
  def neighbors(q: NeighborQuery, ctx: CallContext): NeighborOutcome = {
    maybe(); inner.neighbors(q, ctx)
  }
}

final case class UnitOptions(
    factory: RuntimeFactory = Factories.production(),
    queryCfg: QueryConfig => QueryConfig = identity,
    evidenceCfg: EvidenceConfig => EvidenceConfig = identity,
    graphCfg: GraphConfig => GraphConfig = identity,
    startQuery: Boolean = true,
    startEvidence: Boolean = true,
    startGraph: Boolean = true
)

/** Three units started in process on ephemeral loopback ports, with generated tokens. */
final class Env(name: String, val opts: UnitOptions = UnitOptions()) extends AutoCloseable {
  val runDir: Path = Paths0.newRunDir(name)
  val recordDir: Path = runDir.resolve("records")

  val clientToken: String = Tokens.fresh()
  val otherToken: String = Tokens.fresh()
  val graphOnlyToken: String = Tokens.fresh()
  val tokens: Vector[String] = Vector(clientToken, otherToken, graphOnlyToken)

  val auth: LocalTokenAuth = LocalTokenAuth
    .fromJson(
      LocalTokenAuth.document(
        Vector(
          ("local-client", Tokens.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
          ("local-other", Tokens.sha256Hex(otherToken), LocalTokenAuth.defaultScopes),
          ("local-graph-only", Tokens.sha256Hex(graphOnlyToken), Vector("graph:read"))
        )
      )
    )
    .getOrElse(sys.error("auth document rejected"))

  val logLines = new ConcurrentLinkedQueue[String]()
  private val sink: String => Unit = l => logLines.add(l)

  val env: Map[String, String] = Map(
    "SCHOLARCHAIN_SERVICE_MODE" -> "fixture",
    "SCHOLARCHAIN_BIND_HOST" -> "127.0.0.1",
    "SCHOLARCHAIN_QUERY_PORT" -> "0",
    "SCHOLARCHAIN_EVIDENCE_PORT" -> "0",
    "SCHOLARCHAIN_GRAPH_PORT" -> "0",
    "SCHOLARCHAIN_RECORD_DIR" -> recordDir.toString
  )

  val queryStore: SwitchableStore = {
    val s = new LocalDirectoryRecordStore(recordDir)
    s.initForWrite()
    new SwitchableStore(s)
  }
  val evidenceStore: SwitchableStore = new SwitchableStore(new LocalDirectoryRecordStore(recordDir))
  val graphPort: SwitchableGraph = new SwitchableGraph(
    new FixtureGraphExplorationSource(Factories.fixture)
  )

  val query: Option[RunningUnit] =
    if (!opts.startQuery) None
    else
      Some(
        QueryApi.start(
          opts.queryCfg(QueryConfig.from(env)),
          auth,
          QueryDeps(opts.factory, queryStore, Clock.system, sink)
        )
      )
  val evidence: Option[RunningUnit] =
    if (!opts.startEvidence) None
    else
      Some(
        EvidenceApi.start(
          opts.evidenceCfg(EvidenceConfig.from(env)),
          auth,
          EvidenceApi.Deps(evidenceStore, Clock.system, sink)
        )
      )
  val graph: Option[RunningUnit] =
    if (!opts.startGraph) None
    else
      Some(
        GraphApi.start(
          opts.graphCfg(GraphConfig.from(env)),
          auth,
          GraphApi.Deps(graphPort, Clock.system, sink)
        )
      )

  def q: String = query.get.baseUrl
  def e: String = evidence.get.baseUrl
  def g: String = graph.get.baseUrl

  val client: HttpClient =
    HttpClient
      .newBuilder()
      .version(HttpClient.Version.HTTP_1_1)
      .connectTimeout(Duration.ofSeconds(5))
      .build()

  private def send(b: HttpRequest.Builder): Resp = {
    val r = client.send(
      b.timeout(Duration.ofSeconds(60)).build(),
      HttpResponse.BodyHandlers.ofByteArray()
    )
    val hs = r.headers().map().asScala.toMap.map { case (k, v) =>
      k.toLowerCase(java.util.Locale.ROOT) -> v.asScala.toList
    }
    Resp(r.statusCode(), hs, r.body())
  }

  private def withHeaders(
      b: HttpRequest.Builder,
      token: Option[String],
      hs: Seq[(String, String)]
  ) = {
    token.foreach(t => b.header("Authorization", "Bearer " + t))
    hs.foreach { case (k, v) => b.header(k, v) }
    b
  }

  def postRaw(
      base: String,
      path: String,
      body: Array[Byte],
      contentType: Option[String] = Some("application/json"),
      token: Option[String] = Some(clientToken),
      headers: Seq[(String, String)] = Nil
  ): Resp = {
    val b = HttpRequest.newBuilder(URI.create(base + path))
    contentType.foreach(ct => b.header("Content-Type", ct))
    send(withHeaders(b, token, headers).POST(HttpRequest.BodyPublishers.ofByteArray(body)))
  }

  def post(
      body: String,
      token: Option[String] = Some(clientToken),
      headers: Seq[(String, String)] = Nil,
      path: String = "/v1/query"
  ): Resp =
    postRaw(q, path, body.getBytes(StandardCharsets.UTF_8), token = token, headers = headers)

  def get(
      base: String,
      path: String,
      token: Option[String] = Some(clientToken),
      headers: Seq[(String, String)] = Nil
  ): Resp = send(withHeaders(HttpRequest.newBuilder(URI.create(base + path)), token, headers).GET())

  def method(
      base: String,
      path: String,
      m: String,
      token: Option[String] = Some(clientToken)
  ): Resp =
    send(
      withHeaders(HttpRequest.newBuilder(URI.create(base + path)), token, Nil)
        .method(m, HttpRequest.BodyPublishers.noBody())
    )

  /** A metric value summed over all label sets; absent counts as 0. */
  def metric(base: String, name: String): Long = {
    val r = get(base, "/metrics", token = None)
    require(r.status == 200, "metrics: " + r)
    r.text.linesIterator
      .filter(l => l.startsWith(name + "{") || l.startsWith(name + " "))
      .map(l => l.substring(l.lastIndexOf(' ') + 1).trim)
      .flatMap(v => Try(BigDecimal(v).toLong).toOption)
      .sum
  }
  def p9Runs: Long = metric(q, "p10_p9_runs_total")

  /** Polls a job every 100 ms until it is terminal or the deadline passes. */
  def pollJob(
      jobId: String,
      token: String = clientToken,
      deadlineMs: Long = 30000L
  ): ujson.Value = {
    val end = System.currentTimeMillis() + deadlineMs
    var last: Resp = null
    var done = false
    while (!done && System.currentTimeMillis() < end) {
      last = get(q, "/v1/jobs/" + jobId, Some(token))
      if (last.status != 200) done = true
      else {
        val st = last.json("state").str
        if (st == "SUCCEEDED" || st == "FAILED") done = true else Thread.sleep(100)
      }
    }
    require(last != null && last.status == 200, "job poll failed: " + last)
    last.json
  }

  /** Waits until `f` holds or the deadline passes. */
  def eventually(deadlineMs: Long)(f: => Boolean): Boolean = {
    val end = System.currentTimeMillis() + deadlineMs
    var ok = f
    while (!ok && System.currentTimeMillis() < end) { Thread.sleep(50); ok = f }
    ok
  }

  def logs: Vector[String] = logLines.asScala.toVector

  def close(): Unit = {
    query.foreach(u => Try(u.stop()))
    evidence.foreach(u => Try(u.stop()))
    graph.foreach(u => Try(u.stop()))
    Paths0.deleteTree(runDir)
  }
}

object Bodies {
  def q(question: String, extra: String = ""): String =
    "{\"question\":" + ujson.write(ujson.Str(question)) + extra + "}"
  def async(question: String, extra: String = ""): String =
    q(question, ",\"execution\":{\"mode\":\"ASYNCHRONOUS\"}" + extra)
}
