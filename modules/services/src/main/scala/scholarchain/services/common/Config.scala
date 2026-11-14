package scholarchain.services.common

import java.nio.file.{Files, Path, Paths}

import scala.util.Try

/** A unit refuses to start. The message names the variable, never its value (record 002 §2). */
final class StartupRefusal(message: String) extends RuntimeException(message)

/** Reads `SCHOLARCHAIN_*` environment variables with the record 002 §2 rules. */
final class EnvReader(env: Map[String, String]) {
  private def refuse(msg: String): Nothing = throw new StartupRefusal(msg)

  def raw(name: String): Option[String] = env.get(name)

  def mode(): Unit = env.get("SCHOLARCHAIN_SERVICE_MODE") match {
    case Some(Labels.ServiceMode) => ()
    case _                        =>
      refuse(
        "SCHOLARCHAIN_SERVICE_MODE must be set to fixture: real adapters do not exist in P10-L1 " +
          "(IR-P10-1), so no other mode can start"
      )
  }

  def bindHost(): String = env.getOrElse("SCHOLARCHAIN_BIND_HOST", "127.0.0.1") match {
    case h @ ("127.0.0.1" | "::1") => h
    case _                         =>
      refuse("SCHOLARCHAIN_BIND_HOST must be a loopback literal (127.0.0.1 or ::1) in fixture mode")
  }

  def int(name: String, default: Int, lo: Int, hi: Int): Int = env.get(name) match {
    case None    => default
    case Some(v) =>
      Try(v.trim.toInt).toOption.filter(i => i >= lo && i <= hi).getOrElse {
        refuse(name + " must be an integer between " + lo + " and " + hi)
      }
  }

  def port(name: String, default: Int): Int = env.get(name) match {
    case None    => default
    case Some(v) =>
      Try(v.trim.toInt).toOption.filter(p => p == 0 || (p >= 1024 && p <= 65535)).getOrElse {
        refuse(name + " must be 0 or an integer between 1024 and 65535")
      }
  }

  /** An existing directory that lies under a directory named `target`. */
  def recordDir(): Path = {
    val name = "SCHOLARCHAIN_RECORD_DIR"
    val v = env.get(name).filter(_.nonEmpty).getOrElse(refuse(name + " is required"))
    val p = Try(Paths.get(v)).getOrElse(refuse(name + " is not a valid path"))
    if (!Files.isDirectory(p))
      refuse(name + " must name an existing directory (it does not exist or is not a directory)")
    val real = Try(p.toRealPath()).getOrElse(refuse(name + " cannot be resolved"))
    if (!RecordDirRule.underTarget(real))
      refuse(name + " must lie under a directory named target")
    real
  }

  def authFile(): Path = {
    val name = "SCHOLARCHAIN_LOCAL_AUTH_FILE"
    val v = env.get(name).filter(_.nonEmpty).getOrElse(refuse(name + " is required"))
    val p = Try(Paths.get(v)).getOrElse(refuse(name + " is not a valid path"))
    if (!Files.isRegularFile(p) || !Files.isReadable(p))
      refuse(name + " must name a readable file")
    p
  }
}

object RecordDirRule {
  def underTarget(real: Path): Boolean = {
    val parts = (0 until real.getNameCount).map(i => real.getName(i).toString)
    parts.dropRight(1).contains("target") || parts.lastOption.contains("target")
  }
}

/** Settings every unit has. */
final case class CommonConfig(
    unit: String,
    bindHost: String,
    port: Int,
    breakerThreshold: Int,
    breakerOpenMs: Long,
    maxResponseBytes: Int
)

object CommonConfig {
  def from(r: EnvReader, unit: String, portVar: String, defaultPort: Int): CommonConfig = {
    r.mode()
    CommonConfig(
      unit = unit,
      bindHost = r.bindHost(),
      port = r.port(portVar, defaultPort),
      breakerThreshold = r.int("SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD", 5, 1, 100),
      breakerOpenMs = r.int("SCHOLARCHAIN_BREAKER_OPEN_MS", 30000, 100, 600000).toLong,
      maxResponseBytes = r.int("SCHOLARCHAIN_MAX_RESPONSE_BYTES", 1048576, 1024, 16777216)
    )
  }
}

/** query-api settings (record 002 §2 with R7(c)). */
final case class QueryConfig(
    common: CommonConfig,
    recordDir: Path,
    syncDeadlineMs: Long,
    jobDeadlineMs: Long,
    workers: Int,
    maxPendingJobs: Int,
    maxRetries: Int,
    idempotencyTtlSeconds: Long,
    idempotencyMaxEntries: Int,
    jobTtlSeconds: Long,
    jobMaxEntries: Int,
    storeTimeoutMs: Long,
    maxRequestBytes: Int
)

object QueryConfig {
  def from(env: Map[String, String]): QueryConfig = {
    val r = new EnvReader(env)
    val common = CommonConfig.from(r, "query-api", "SCHOLARCHAIN_QUERY_PORT", 18081)
    val recordDir = r.recordDir()
    val idemTtl = r.int("SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS", 86400, 60, 604800)
    val idemMax = r.int("SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES", 10000, 1, 100000)
    val jobTtl = r.int("SCHOLARCHAIN_JOB_TTL_SECONDS", 86400, 60, 604800)
    val jobMax = r.int("SCHOLARCHAIN_JOB_MAX_ENTRIES", 10000, 1, 100000)
    if (jobTtl < idemTtl)
      throw new StartupRefusal(
        "SCHOLARCHAIN_JOB_TTL_SECONDS must be at least SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS"
      )
    if (jobMax < idemMax)
      throw new StartupRefusal(
        "SCHOLARCHAIN_JOB_MAX_ENTRIES must be at least SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES"
      )
    QueryConfig(
      common = common,
      recordDir = recordDir,
      syncDeadlineMs = r.int("SCHOLARCHAIN_SYNC_DEADLINE_MS", 15000, 1000, 60000).toLong,
      jobDeadlineMs = r.int("SCHOLARCHAIN_JOB_DEADLINE_MS", 60000, 1000, 300000).toLong,
      workers = r.int("SCHOLARCHAIN_RUNTIME_WORKERS", 2, 1, 8),
      maxPendingJobs = r.int("SCHOLARCHAIN_MAX_PENDING_JOBS", 32, 1, 1024),
      maxRetries = r.int("SCHOLARCHAIN_QUERY_MAX_RETRIES", 1, 0, 2),
      idempotencyTtlSeconds = idemTtl.toLong,
      idempotencyMaxEntries = idemMax,
      jobTtlSeconds = jobTtl.toLong,
      jobMaxEntries = jobMax,
      storeTimeoutMs = r.int("SCHOLARCHAIN_STORE_TIMEOUT_MS", 2000, 100, 30000).toLong,
      maxRequestBytes = r.int("SCHOLARCHAIN_MAX_REQUEST_BYTES", 16384, 1024, 1048576)
    )
  }
}

/** evidence-api settings. */
final case class EvidenceConfig(common: CommonConfig, recordDir: Path, storeTimeoutMs: Long)

object EvidenceConfig {
  def from(env: Map[String, String]): EvidenceConfig = {
    val r = new EnvReader(env)
    val common = CommonConfig.from(r, "evidence-api", "SCHOLARCHAIN_EVIDENCE_PORT", 18082)
    EvidenceConfig(
      common,
      r.recordDir(),
      r.int("SCHOLARCHAIN_STORE_TIMEOUT_MS", 2000, 100, 30000).toLong
    )
  }
}

/** graph-api settings. */
final case class GraphConfig(common: CommonConfig, graphTimeoutMs: Long)

object GraphConfig {
  def from(env: Map[String, String]): GraphConfig = {
    val r = new EnvReader(env)
    val common = CommonConfig.from(r, "graph-api", "SCHOLARCHAIN_GRAPH_PORT", 18083)
    GraphConfig(common, r.int("SCHOLARCHAIN_GRAPH_TIMEOUT_MS", 2000, 100, 30000).toLong)
  }
}
