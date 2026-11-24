package scholarchain.services

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.services.common.*
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.graph.GraphApi
import scholarchain.services.query.QueryApi

/** R4/S10 write-once records, the I-m commit guard, and startup refusals (record 002 §2, R7(c), R9,
  * §13).
  */
final class StoreAndStartupSpec extends AnyFunSuite with ServiceTestSupport {

  private val ctx = CallContext("0" * 31 + "1", "req-test")
  private val qid = "qry-" + "0123456789ABCDEFGHJKMNPQRS"
  private val ev = "ev1:" + "a" * 32

  test("R4/S10: a second write of the same key is a conflict and the original bytes remain") {
    val dir = freshDir("store-conflict")
    val store = localStore(dir)
    val a = "{\"principal\":\"local-client\",\"v\":\"original\"}".getBytes(StandardCharsets.UTF_8)
    val b = "{\"principal\":\"local-client\",\"v\":\"second\"}".getBytes(StandardCharsets.UTF_8)
    assert(store.put(qid, a, Vector(ev), new CommitGuard, ctx) == PutResult.Committed)
    assert(store.put(qid, b, Vector(ev), new CommitGuard, ctx) == PutResult.Conflict)
    assert(store.get(qid, ctx).map(_.toVector).contains(a.toVector))
    assert(store.queriesCiting(ev, ctx) == Vector(qid))
    // The temporary files are deleted on both paths.
    val leftovers = Files
      .list(store.queriesDir)
      .iterator()
      .asScala
      .map(_.getFileName.toString)
      .filter(_.startsWith(".tmp-"))
    assert(leftovers.isEmpty)
  }

  test(
    "F2: the store refuses a record without a valid owning principal (its index is per principal)"
  ) {
    val store = localStore(freshDir("store-owner"))
    val noOwner = "{\"v\":1}".getBytes(StandardCharsets.UTF_8)
    val badOwner = "{\"principal\":\"../x\"}".getBytes(StandardCharsets.UTF_8)
    assert(store.put(qid, noOwner, Vector(ev), new CommitGuard, ctx) == PutResult.Failed)
    assert(store.put(qid, badOwner, Vector(ev), new CommitGuard, ctx) == PutResult.Failed)
    assert(store.get(qid, ctx).isEmpty)
  }

  test("I-m: a writer whose guard lost to the store timeout never links its record") {
    val dir = freshDir("store-guard")
    val store = localStore(dir)
    val guard = new CommitGuard
    assert(guard.tryTimeOut())
    assert(
      store.put(
        qid,
        "{\"principal\":\"local-client\"}".getBytes(StandardCharsets.UTF_8),
        Vector(ev),
        guard,
        ctx
      ) == PutResult.Aborted
    )
    assert(store.get(qid, ctx).isEmpty)
    // The index entry written before the commit point is not counted without its record.
    assert(store.queriesCiting(ev, ctx).isEmpty)
    val g2 = new CommitGuard
    assert(g2.tryCommit())
    assert(!g2.tryTimeOut())
  }

  private def env(extra: (String, String)*): Map[String, String] =
    Map("SCHOLARCHAIN_SERVICE_MODE" -> "fixture") ++ extra

  private def refusal(f: => Any): String = intercept[StartupRefusal](f).getMessage

  test("startup refuses a non-fixture or unset mode") {
    val dir = freshDir("startup")
    assert(
      refusal(QueryConfig.from(Map("SCHOLARCHAIN_RECORD_DIR" -> dir.toString)))
        .contains("SCHOLARCHAIN_SERVICE_MODE")
    )
    assert(
      refusal(QueryConfig.from(env("SCHOLARCHAIN_SERVICE_MODE" -> "real")))
        .contains("SCHOLARCHAIN_SERVICE_MODE")
    )
    assert(
      refusal(GraphApi.startFromEnv(Map("SCHOLARCHAIN_SERVICE_MODE" -> "aws")))
        .contains("real adapters do not exist")
    )
  }

  test("startup refuses a non-loopback bind host") {
    val dir = freshDir("startup")
    Vector("0.0.0.0", "192.168.1.10", "localhost").foreach { h =>
      val m = refusal(
        QueryConfig.from(
          env("SCHOLARCHAIN_BIND_HOST" -> h, "SCHOLARCHAIN_RECORD_DIR" -> dir.toString)
        )
      )
      assert(m.contains("SCHOLARCHAIN_BIND_HOST"), h)
    }
  }

  test("startup refuses a record directory outside target/ or missing, without echoing the path") {
    val outside = moduleDir.resolve("src")
    val m1 = refusal(QueryConfig.from(env("SCHOLARCHAIN_RECORD_DIR" -> outside.toString)))
    assert(
      m1.contains("SCHOLARCHAIN_RECORD_DIR") && m1.contains("target") && !m1.contains(
        outside.toString
      )
    )
    val missing = targetDir.resolve("p10-test-tmp").resolve("missing-" + IdGen.base32x26())
    val m2 = refusal(EvidenceApi.startFromEnv(env("SCHOLARCHAIN_RECORD_DIR" -> missing.toString)))
    assert(m2.contains("SCHOLARCHAIN_RECORD_DIR") && !m2.contains(missing.toString))
    assert(!Files.exists(missing))
  }

  test("startup refuses out-of-range values and R7(c) TTL and size ordering") {
    val dir = freshDir("startup")
    def q(extra: (String, String)*) =
      QueryConfig.from(env((("SCHOLARCHAIN_RECORD_DIR" -> dir.toString) +: extra)*))
    assert(
      refusal(q("SCHOLARCHAIN_SYNC_DEADLINE_MS" -> "999")).contains("SCHOLARCHAIN_SYNC_DEADLINE_MS")
    )
    assert(refusal(q("SCHOLARCHAIN_QUERY_PORT" -> "80")).contains("SCHOLARCHAIN_QUERY_PORT"))
    assert(
      refusal(q("SCHOLARCHAIN_RUNTIME_WORKERS" -> "nine")).contains("SCHOLARCHAIN_RUNTIME_WORKERS")
    )
    assert(
      refusal(
        q(
          "SCHOLARCHAIN_JOB_TTL_SECONDS" -> "3600",
          "SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS" -> "7200"
        )
      )
        .contains("SCHOLARCHAIN_JOB_TTL_SECONDS")
    )
    assert(
      refusal(
        q("SCHOLARCHAIN_JOB_MAX_ENTRIES" -> "10", "SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES" -> "20")
      )
        .contains("SCHOLARCHAIN_JOB_MAX_ENTRIES")
    )
    val ok = q()
    assert(ok.jobTtlSeconds == 86400L && ok.jobMaxEntries == 10000 && ok.common.port == 18081)
    assert(ok.syncDeadlineMs == 15000L && ok.workers == 2 && ok.maxRetries == 1)
  }

  test("startup refuses a missing or malformed auth file before binding") {
    val dir = freshDir("startup")
    assert(
      refusal(QueryApi.startFromEnv(env("SCHOLARCHAIN_RECORD_DIR" -> dir.toString)))
        .contains("SCHOLARCHAIN_LOCAL_AUTH_FILE")
    )
    val bad = dir.resolve("auth.json")
    Files.writeString(
      bad,
      "{\"schemaVersion\":\"p10-local-auth-v1\",\"principals\":[{\"principal\":\"x\",\"tokenSha256\":\"raw-token\",\"scopes\":[]}]}"
    )
    val m = refusal(
      QueryApi.startFromEnv(
        env(
          "SCHOLARCHAIN_RECORD_DIR" -> dir.toString,
          "SCHOLARCHAIN_LOCAL_AUTH_FILE" -> bad.toString
        )
      )
    )
    assert(m.contains("SCHOLARCHAIN_LOCAL_AUTH_FILE") && !m.contains("raw-token"))
  }
}
