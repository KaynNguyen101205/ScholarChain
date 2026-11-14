package scholarchain.services.common

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest

import scala.util.Try

/** One authenticated caller. */
final case class Principal(name: String, scopes: Set[String]) {
  def has(scope: String): Boolean = scopes.contains(scope)

  /** The local operator scope that bypasses ownership (R3). No default principal holds it. */
  def auditAll: Boolean = scopes.contains(Scopes.AuditAll)
}

object Scopes {
  val QuerySubmit = "query:submit"
  val QueryRead = "query:read"
  val EvidenceRead = "evidence:read"
  val AuditRead = "audit:read"
  val GraphRead = "graph:read"
  val AuditAll = "audit:all"
  val all: Set[String] = Set(QuerySubmit, QueryRead, EvidenceRead, AuditRead, GraphRead, AuditAll)
}

/** AD-1, a proposed local scheme pending the owner's decision (record 002 §7, record 017 §4). The
  * auth file holds SHA-256 digests of bearer tokens, never tokens. Digests are compared in constant
  * time against every principal, so the comparison count does not depend on the match.
  */
final class LocalTokenAuth private (entries: Vector[(Principal, Array[Byte])]) {
  private val TokenRe = "[A-Za-z0-9._~+/=-]{16,512}".r

  /** The principal for an Authorization header, or None (401). */
  def authenticate(authorization: Vector[String]): Option[Principal] =
    authorization match {
      case Vector(h) if h.startsWith("Bearer ") =>
        val token = h.substring(7)
        if (!TokenRe.matches(token)) None
        else {
          val digest = Hashes.sha256(token.getBytes(StandardCharsets.UTF_8))
          var found: Option[Principal] = None
          entries.foreach { case (p, d) =>
            if (MessageDigest.isEqual(digest, d) && found.isEmpty) found = Some(p)
          }
          found
        }
      case _ => None
    }

  def principalNames: Vector[String] = entries.map(_._1.name)
}

object LocalTokenAuth {
  private val NameRe = "[a-z0-9][a-z0-9-]{0,63}".r
  private val DigestRe = "[0-9a-f]{64}".r

  private def refuse(): Nothing =
    throw new StartupRefusal(
      "SCHOLARCHAIN_LOCAL_AUTH_FILE is not a valid p10-local-auth-v1 document"
    )

  def load(path: Path): LocalTokenAuth = {
    val text = Try(Files.readString(path, StandardCharsets.UTF_8)).getOrElse(refuse())
    fromJson(text).getOrElse(refuse())
  }

  def fromJson(text: String): Option[LocalTokenAuth] =
    for {
      v <- J.parse(text)
      if J.strAt(v, "schemaVersion").contains("p10-local-auth-v1")
      ps = J.arrAt(v, "principals")
      if ps.nonEmpty && ps.size <= 64
      entries = ps.flatMap { p =>
        for {
          name <- J.strAt(p, "principal").filter(NameRe.matches)
          digest <- J.strAt(p, "tokenSha256").filter(DigestRe.matches)
          scopes = J.arrAt(p, "scopes").flatMap(J.string)
          if scopes.forall(Scopes.all.contains)
        } yield Principal(name, scopes.toSet) -> hexBytes(digest)
      }
      if entries.size == ps.size && entries.map(_._1.name).distinct.size == entries.size
    } yield new LocalTokenAuth(entries)

  private def hexBytes(h: String): Array[Byte] =
    h.grouped(2).map(Integer.parseInt(_, 16).toByte).toArray

  /** An auth document for the given (principal, token digest, scopes). */
  def document(entries: Vector[(String, String, Vector[String])]): String =
    J.render(
      J.obj(
        "schemaVersion" -> J.str("p10-local-auth-v1"),
        "principals" -> J.arr(entries.map { case (n, d, s) =>
          J.obj("principal" -> J.str(n), "tokenSha256" -> J.str(d), "scopes" -> J.strs(s))
        })
      )
    )

  val defaultScopes: Vector[String] =
    Vector(
      Scopes.QuerySubmit,
      Scopes.QueryRead,
      Scopes.EvidenceRead,
      Scopes.AuditRead,
      Scopes.GraphRead
    )
}
