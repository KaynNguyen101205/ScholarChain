package scholarchain.services.common

import java.nio.charset.StandardCharsets
import java.security.{MessageDigest, SecureRandom}
import java.time.{Instant, ZoneOffset}
import java.time.format.DateTimeFormatter

/** Labels every fixture-mode body carries (record 002 top, R14). */
object Labels {
  val DataMode: String = "SYNTHETIC_FIXTURE"
  val Fixture: String = "p9-l1-runtime-fixture-v1"
  val ServiceMode: String = "fixture"
}

/** Hashing helpers. */
object Hashes {
  def sha256(bytes: Array[Byte]): Array[Byte] = MessageDigest.getInstance("SHA-256").digest(bytes)
  def sha256Hex(bytes: Array[Byte]): String = hex(sha256(bytes))
  def sha256Hex(text: String): String = sha256Hex(text.getBytes(StandardCharsets.UTF_8))
  def hex(bytes: Array[Byte]): String = {
    val sb = new StringBuilder(bytes.length * 2)
    bytes.foreach(b => sb.append(f"${b & 0xff}%02x"))
    sb.toString
  }
}

/** Service-generated identifiers. Query and job IDs are a prefix plus 26 Crockford base32
  * characters drawn from 128 random bits (record 002 §5.4).
  */
object IdGen {
  private val random = new SecureRandom()
  private val Crockford = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

  def randomBytes(n: Int): Array[Byte] = {
    val b = new Array[Byte](n)
    random.nextBytes(b)
    b
  }

  /** 26 base32 characters (130 bits, the top two always zero) from 16 random bytes. */
  def base32x26(): String = {
    var v = BigInt(1, randomBytes(16))
    val chars = new Array[Char](26)
    var i = 25
    while (i >= 0) {
      chars(i) = Crockford.charAt((v & 31).toInt)
      v = v >> 5
      i -= 1
    }
    new String(chars)
  }

  def queryId(): String = "qry-" + base32x26()
  def jobId(): String = "job-" + base32x26()
  def requestId(): String = "req-" + base32x26()
  def traceId(): String = {
    var t = Hashes.hex(randomBytes(16))
    while (t == "0" * 32) t = Hashes.hex(randomBytes(16))
    t
  }

  val QueryIdPattern: String = "qry-[0-9A-Z]{26}"
  val JobIdPattern: String = "job-[0-9A-Z]{26}"
}

/** Request and trace IDs of one HTTP exchange (record 002 §3). */
final case class RequestIds(requestId: String, traceId: String)

object RequestIds {
  private val RequestIdRe = "[A-Za-z0-9._-]{1,64}".r
  private val TraceRe = "[0-9a-f]{32}".r
  private val TraceparentRe = "00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})".r

  def requestIdFrom(header: Option[String]): String = header match {
    case Some(v @ RequestIdRe()) => v
    case _                       => IdGen.requestId()
  }

  /** W3C `traceparent` (version 00, non-zero trace and parent IDs) first, then `X-Trace-Id`. */
  def traceIdFrom(traceparent: Option[String], xTraceId: Option[String]): String = {
    val fromParent = traceparent.collect {
      case TraceparentRe(t, p, _) if t != "0" * 32 && p != "0" * 16 => t
    }
    fromParent
      .orElse(xTraceId.collect { case v @ TraceRe() if v != "0" * 32 => v })
      .getOrElse(IdGen.traceId())
  }
}

/** UTC ISO-8601 timestamps with millisecond precision. */
object Times {
  private val Format =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
  def iso(millis: Long): String = Format.format(Instant.ofEpochMilli(millis))
}

/** Injectable time source. `millis` drives TTLs and breakers; `nanos` drives deadlines. */
trait Clock {
  def millis(): Long
  def nanos(): Long
}

object Clock {
  val system: Clock = new Clock {
    def millis(): Long = System.currentTimeMillis()
    def nanos(): Long = System.nanoTime()
  }
}

/** Trace and request IDs passed to every store and graph port call (record 002 §3). */
final case class CallContext(traceId: String, requestId: String)
