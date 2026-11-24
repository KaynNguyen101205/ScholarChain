package scholarchain.servicesit

import java.io.File
import java.net.{InetSocketAddress, Socket, URLClassLoader}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

import scala.util.Try

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scholarchain.services.common.{LocalTokenAuth, StartupRefusal}
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.graph.GraphApi
import scholarchain.services.query.QueryApi

/** Startup refusals (record 002 §2, R7(c), R9, §13) and log redaction (§3, §13). */
final class StartupAndLogsIT extends AnyFunSuite with Matchers {

  /** A temporary auth file holding SHA-256 digests only, in a private temp directory. */
  private def withAuth[A](f: (Path, String) => A): A = {
    val dir = Files.createTempDirectory(
      "p10it-auth-",
      PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    )
    val token = Tokens.fresh()
    val file = dir.resolve("auth.json")
    Files.writeString(
      file,
      LocalTokenAuth.document(
        Vector(("local-client", Tokens.sha256Hex(token), LocalTokenAuth.defaultScopes))
      )
    )
    try f(file, token)
    finally { Files.deleteIfExists(file); Files.deleteIfExists(dir) }
  }

  private def baseEnv(auth: Path, records: Path): Map[String, String] = Map(
    "SCHOLARCHAIN_SERVICE_MODE" -> "fixture",
    "SCHOLARCHAIN_BIND_HOST" -> "127.0.0.1",
    "SCHOLARCHAIN_QUERY_PORT" -> "0",
    "SCHOLARCHAIN_EVIDENCE_PORT" -> "0",
    "SCHOLARCHAIN_GRAPH_PORT" -> "0",
    "SCHOLARCHAIN_RECORD_DIR" -> records.toString,
    "SCHOLARCHAIN_LOCAL_AUTH_FILE" -> auth.toString
  )

  private val starters: Vector[(String, Map[String, String] => Any)] = Vector(
    "query-api" -> (e => QueryApi.startFromEnv(e)),
    "evidence-api" -> (e => EvidenceApi.startFromEnv(e)),
    "graph-api" -> (e => GraphApi.startFromEnv(e))
  )

  private def refusal(start: Map[String, String] => Any, env: Map[String, String]): String = {
    val r = Try(start(env))
    r.foreach {
      case u: scholarchain.services.common.RunningUnit => u.stop()
      case _                                           => ()
    }
    r.failed.toOption match {
      case Some(s: StartupRefusal) => s.getMessage
      case other                   => fail("expected a StartupRefusal, got " + r + " / " + other)
    }
  }

  test("[START-MODE][002 §2] every unit refuses a missing or non-fixture mode") {
    withAuth { (auth, _) =>
      val run = Paths0.newRunDir("start-mode")
      try {
        val env = baseEnv(auth, run.resolve("records"))
        for (
          (unit, start) <- starters;
          mode <- Vector(None, Some("real"), Some("FIXTURE"), Some(""), Some("fixture "))
        ) {
          val e = mode.fold(env - "SCHOLARCHAIN_SERVICE_MODE")(m =>
            env.updated("SCHOLARCHAIN_SERVICE_MODE", m)
          )
          val msg = refusal(start, e)
          withClue(unit + " " + mode + ": " + msg) {
            msg should include("SCHOLARCHAIN_SERVICE_MODE")
          }
        }
      } finally Paths0.deleteTree(run)
    }
  }

  test("[START-HOST][002 §2] every unit refuses a non-loopback bind host such as 0.0.0.0") {
    withAuth { (auth, _) =>
      val run = Paths0.newRunDir("start-host")
      try {
        val env = baseEnv(auth, run.resolve("records"))
        for (
          (unit, start) <- starters; host <- Vector("0.0.0.0", "::", "localhost", "10.0.0.1", "")
        ) {
          val msg = refusal(start, env.updated("SCHOLARCHAIN_BIND_HOST", host))
          withClue(unit + " " + host + ": " + msg) { msg should include("SCHOLARCHAIN_BIND_HOST") }
        }
      } finally Paths0.deleteTree(run)
    }
  }

  test(
    "[START-RECORDDIR][002 §2, R9] query and evidence refuse a record dir outside target/ or missing"
  ) {
    withAuth { (auth, _) =>
      val run = Paths0.newRunDir("start-dir")
      val outside = Files.createTempDirectory("p10it-records-")
      try {
        val env = baseEnv(auth, run.resolve("records"))
        val bad = Vector(
          outside.toString,
          run.resolve("does-not-exist").toString,
          "",
          Files.createFile(run.resolve("a-file")).toString
        )
        for ((unit, start) <- starters.take(2); dir <- bad) {
          val msg = refusal(start, env.updated("SCHOLARCHAIN_RECORD_DIR", dir))
          withClue(unit + " " + dir + ": " + msg) {
            msg should include("SCHOLARCHAIN_RECORD_DIR")
            if (dir.nonEmpty) msg should not include dir
          }
        }
        for ((unit, start) <- starters.take(2)) {
          val msg = refusal(start, env - "SCHOLARCHAIN_RECORD_DIR")
          withClue(unit) { msg should include("SCHOLARCHAIN_RECORD_DIR") }
        }
      } finally { Paths0.deleteTree(run); Paths0.deleteTree(outside) }
    }
  }

  test("[START-CONFIG][002 §2, R7(c)] out-of-range values refuse startup naming the variable") {
    withAuth { (auth, _) =>
      val run = Paths0.newRunDir("start-cfg")
      try {
        val env = baseEnv(auth, run.resolve("records"))
        val cases = Vector(
          "SCHOLARCHAIN_QUERY_PORT" -> "80",
          "SCHOLARCHAIN_QUERY_PORT" -> "70000",
          "SCHOLARCHAIN_SYNC_DEADLINE_MS" -> "999",
          "SCHOLARCHAIN_RUNTIME_WORKERS" -> "9",
          "SCHOLARCHAIN_QUERY_MAX_RETRIES" -> "3",
          "SCHOLARCHAIN_MAX_REQUEST_BYTES" -> "abc"
        )
        cases.foreach { case (k, v) =>
          val msg = refusal(starters(0)._2, env.updated(k, v))
          withClue(k + "=" + v + ": " + msg) { msg should include(k) }
        }
        val ttl = refusal(
          starters(0)._2,
          env ++ Map(
            "SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS" -> "7200",
            "SCHOLARCHAIN_JOB_TTL_SECONDS" -> "3600"
          )
        )
        ttl should include("SCHOLARCHAIN_JOB_TTL_SECONDS")
        val auth2 = refusal(
          starters(2)._2,
          env.updated("SCHOLARCHAIN_LOCAL_AUTH_FILE", run.resolve("none").toString)
        )
        auth2 should include("SCHOLARCHAIN_LOCAL_AUTH_FILE")
      } finally Paths0.deleteTree(run)
    }
  }

  test(
    "[START-OK][002 §2] the same environment with valid values starts all three units on loopback"
  ) {
    withAuth { (auth, _) =>
      val run = Paths0.newRunDir("start-ok")
      try {
        val env = baseEnv(auth, run.resolve("records"))
        val units = starters.map(_._2(env).asInstanceOf[scholarchain.services.common.RunningUnit])
        try
          units.foreach { u =>
            u.host shouldBe "127.0.0.1"
            u.port should be > 0
          }
        finally units.foreach(_.stop())
      } finally Paths0.deleteTree(run)
    }
  }

  test(
    "[LOG-REDACT][002 §3, §13] in-process log lines carry no token, Authorization value or question text"
  ) {
    val env = new Env("logs")
    val unknownToken = Tokens.fresh()
    try {
      env.post(Bodies.q(Spec.RQ1F))
      env.post(Bodies.q(Spec.AMB), headers = Seq("Idempotency-Key" -> "it-logs-k"))
      env.post(Bodies.q(Spec.Weather))
      env.post(Bodies.q(Spec.RQ1F), token = Some(unknownToken))
      env.post(Bodies.q(Spec.RQ1F), token = Some(env.graphOnlyToken))
      env.post(Bodies.q(Spec.RQ1F, ",\"constraints\":{\"topics\":[\"secret topic text\"]}"))
      env.post("{\"question\": \"truncated body text")
      env.get(env.e, "/v1/evidence/" + Spec.FirstEvidence, Some(env.otherToken))
      env.get(env.g, "/v1/graph/nodes/" + Spec.Alice)
      val lines = env.logs
      lines should not be empty
      val all = lines.mkString("\n")
      (env.tokens :+ unknownToken).foreach(t => all should not include t)
      (env.tokens :+ unknownToken).foreach(t => all should not include Tokens.sha256Hex(t))
      all should not include "Bearer"
      all.toLowerCase should not include "authorization"
      Vector(Spec.RQ1F, Spec.AMB, Spec.Weather, "secret topic text", "truncated body text")
        .foreach { q =>
          all should not include q
        }
      all should not include "Hana Sato"
      all should not include env.recordDir.toString
      lines.foreach(l => withClue(l) { ujson.read(l).obj should not be empty })
      val posts = lines.map(ujson.read(_)).filter(j => j.obj.get("method").exists(_.str == "POST"))
      posts should not be empty
    } finally env.close()
  }

  // ---------- child JVMs: real stdout and real exit codes ----------

  private lazy val classpath: Option[String] = {
    val urls = Iterator
      .iterate(getClass.getClassLoader)(_.getParent)
      .takeWhile(_ != null)
      .collect { case u: URLClassLoader => u.getURLs.toVector }
      .flatten
      .toVector
    val entries = (urls.flatMap(u => Try(new File(u.toURI).getPath).toOption) ++
      sys.props.getOrElse("java.class.path", "").split(File.pathSeparator).toVector)
      .filter(_.nonEmpty)
      .distinct
    val cp = entries.mkString(File.pathSeparator)
    val probe = entries.exists { e =>
      val f = new File(e)
      (f.isDirectory && new File(f, "scholarchain/services/query/QueryApiMain.class").exists) ||
      (f.isFile && Try {
        val z = new java.util.zip.ZipFile(f)
        try z.getEntry("scholarchain/services/query/QueryApiMain.class") != null
        finally z.close()
      }.getOrElse(false))
    }
    if (probe) Some(cp) else None
  }

  private val javaBin = "/usr/lib/jvm/java-17-openjdk-amd64/bin/java"

  private def spawn(main: String, env: Map[String, String], out: Path, err: Path): Process = {
    val pb = new ProcessBuilder(javaBin, "-cp", classpath.get, main)
    pb.environment().clear()
    pb.environment().put("PATH", "/usr/bin:/bin")
    env.foreach { case (k, v) => pb.environment().put(k, v) }
    pb.redirectOutput(out.toFile).redirectError(err.toFile).start()
  }

  test(
    "[START-HOST][LOG-REDACT][002 §2, §3] child JVMs: 0.0.0.0 exits nonzero before binding; stdout is redacted"
  ) {
    assume(new File(javaBin).canExecute, "JDK 17 java binary not present")
    assume(
      classpath.isDefined,
      "the services runtime classpath is not visible from this test class loader"
    )
    withAuth { (auth, token) =>
      val run = Paths0.newRunDir("child")
      val env = baseEnv(auth, run.resolve("records"))
      // refusal
      val o1 = run.resolve("refuse.out"); val e1 = run.resolve("refuse.err")
      val p1 = spawn(
        "scholarchain.services.query.QueryApiMain",
        env.updated("SCHOLARCHAIN_BIND_HOST", "0.0.0.0"),
        o1,
        e1
      )
      try {
        p1.waitFor(60, TimeUnit.SECONDS) shouldBe true
        p1.exitValue() should not be 0
        val err = Files.readString(e1)
        err should include("SCHOLARCHAIN_BIND_HOST")
        Files.readString(o1) should not include "\"bound\""
      } finally p1.destroyForcibly()

      // a running unit, driven over HTTP, then stopped by this test only
      val o2 = run.resolve("unit.out"); val e2 = run.resolve("unit.err")
      val p2 = spawn("scholarchain.services.query.QueryApiMain", env, o2, e2)
      try {
        val start = System.currentTimeMillis()
        var port = -1
        while (port < 0 && System.currentTimeMillis() - start < 90000 && p2.isAlive) {
          Thread.sleep(200)
          Files.readString(o2).linesIterator.flatMap(l => Try(ujson.read(l)).toOption).foreach {
            j =>
              if (j.obj.get("event").exists(_.str == "bound"))
                port = j("address").str.split(":").last.toInt
          }
        }
        withClue(Files.readString(e2)) { port should be > 0 }
        val http = java.net.http.HttpClient.newHttpClient()
        def post(body: String, auth: Option[String]): Int = {
          val b = java.net.http.HttpRequest
            .newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/v1/query"))
            .header("Content-Type", "application/json")
          auth.foreach(a => b.header("Authorization", a))
          http
            .send(
              b.POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(),
              java.net.http.HttpResponse.BodyHandlers.discarding()
            )
            .statusCode()
        }
        post(Bodies.q(Spec.RQ1F), Some("Bearer " + token)) shouldBe 200
        post(Bodies.q(Spec.Weather), Some("Bearer " + token)) shouldBe 422
        val wrong = Tokens.fresh()
        post(Bodies.q(Spec.AMB), Some("Bearer " + wrong)) shouldBe 401
        post(Bodies.q(Spec.AMB), Some("Basic " + wrong)) shouldBe 401
        p2.destroy()
        p2.waitFor(30, TimeUnit.SECONDS) shouldBe true
        // the port is free again
        Try {
          val s = new Socket();
          try s.connect(new InetSocketAddress("127.0.0.1", port), 500)
          finally s.close()
        }.isFailure shouldBe true
        val captured = Files.readString(o2) + "\n" + Files.readString(e2)
        captured should include("\"bound\"")
        Vector(
          token,
          wrong,
          Tokens.sha256Hex(token),
          "Bearer",
          "Basic ",
          Spec.RQ1F,
          Spec.Weather,
          Spec.AMB,
          auth.toString
        )
          .foreach(s => withClue(s.take(10)) { captured should not include s })
      } finally { p2.destroyForcibly(); Paths0.deleteTree(run) }
    }
  }
}
