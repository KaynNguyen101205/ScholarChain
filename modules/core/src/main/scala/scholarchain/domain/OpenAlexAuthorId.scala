package scholarchain.domain

import java.util.Locale

// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Author-specific rules for the source author ID of an OpenAlex anchor. They concern AUTHOR IDs
  * only: OpenAlex WORK IDs (`W...`) are handled by `StableIds.workId` and are not touched here.
  *
  * What the sources say. The only OpenAlex author ID in `datasets/schemas/openalex.md` is the bare
  * token `A5016346717`, and that file says external IDs stay strings because this one exceeds 32
  * bits. The project's external reader (ChatGPT) read https://help.openalex.org/data/authors/ and
  * https://help.openalex.org/data/authors/disambiguation/ and reported that author IDs are
  * algorithmic candidates, not truth; neither page was read by this agent or by a human in this
  * session, and no capture exists locally. Everything below that is not that one example and that
  * statement is a PROPOSAL, marked here.
  *
  * Rules (the anchor keeps `AnchorKey(OPENALEX, authorId)` as a SOURCE ANCHOR, never an identity):
  *
  *   - Bare form, from `datasets/schemas/openalex.md`: the letter `A` followed by one or more ASCII
  *     digits. There is NO fixed numeric length: none is stated by any source, and a length rule
  *     would be invented. Only the general 512-character token limit applies.
  *   - URL form, PROPOSAL: exactly `https://openalex.org/` followed by the bare form (the form
  *     OpenAlex shows for its entity IDs is not stated in the supplied sources). `AnchorKey.create`
  *     normalizes it to the bare token, so one author has one anchor. `http`, a trailing slash,
  *     query, fragment, other hosts and other path text are rejected. The wire form is the bare
  *     token only: a URL spelling in a decoded record is rejected, not normalized, so a round trip
  *     is byte-stable.
  *   - Case, PROPOSAL: the letter is an upper-case `A`; a lower-case `a` is rejected, not folded.
  *   - A WORK ID (`W...`) is not an author ID and is rejected with its own message.
  *   - Unresolved or non-person anchors, PROPOSAL: an empty or whitespace-only value, and the
  *     textual markers `null` and `deleted` in any letter case (also behind the URL prefix), mean
  *     the source did not resolve the byline name to a person profile. They produce a Left with an
  *     explicit "unresolved or non-person" problem and never a validated anchor, so no researcher
  *     ID can be derived from them.
  *   - Documented special numeric IDs: OpenAlex documents `A9999999999` (the NULL author) and
  *     `A5317838346` (deleted authors) as special author IDs. SOURCE ATTRIBUTION: this comes from
  *     https://help.openalex.org/data/authors/disambiguation/ as read by ChatGPT in an external
  *     advisory session; it was NOT read by Claude or by a human, and no local capture exists. Both
  *     are rejected like the textual markers, in every input form (bare, URL, stored or decoded
  *     anchor), so no `scr1:` researcher ID is minted from them. Only OpenAlex AUTHOR anchors are
  *     affected: a generic `ExternalId("openalex", ...)` or a work ID may still carry these tokens
  *     for provenance.
  *
  * Syntax alone proves nothing about identity. A well-formed OpenAlex author ID yields only an
  * `scr1:` anchor-derived researcher ID, never an `openalex:` canonical ID (`ResearcherId` rejects
  * that scheme), and a `CanonicalResearcher` still needs consistent identity basis and anchor.
  */
object OpenAlexAuthorId {

  /** The only URL prefix accepted. PROPOSAL, see the object documentation. */
  val UrlPrefix: String = "https://openalex.org/"

  /** Textual markers of an unresolved or non-person author, compared case-insensitively. PROPOSAL.
    * Extending the list is a contract change for every producer.
    */
  val unresolvedMarkers: Vector[String] = Vector("null", "deleted")

  /** True for a blank value or a marker of [[unresolvedMarkers]] in any letter case. */
  def isUnresolved(raw: String): Boolean =
    raw != null && (Text.isBlank(raw) ||
      unresolvedMarkers.contains(raw.trim.toLowerCase(Locale.ROOT)))

  /** The OpenAlex NULL author. Source attribution in the object documentation. */
  val NullAuthorId: String = "A9999999999"

  /** The OpenAlex placeholder for deleted authors. Source attribution in the object documentation.
    */
  val DeletedAuthorsId: String = "A5317838346"

  /** The documented special author IDs, which are never a person anchor. */
  val sentinelIds: Vector[String] = Vector(NullAuthorId, DeletedAuthorsId)

  private val UnresolvedMessage =
    "is an unresolved or non-person OpenAlex author anchor (empty, null or deleted, or a documented OpenAlex special author ID); it is not " +
      "a validated researcher, so no anchor or researcher ID is derived from it"

  /** True for `A` followed by one or more ASCII digits, with no other character. */
  private def isBareShape(s: String): Boolean =
    s.length >= 2 && s.charAt(0) == 'A' && (1 until s.length).forall { i =>
      val c = s.charAt(i)
      c >= '0' && c <= '9'
    }

  private def isWorkShape(s: String): Boolean =
    s.length >= 2 && s.charAt(0) == 'W' && (1 until s.length).forall { i =>
      val c = s.charAt(i)
      c >= '0' && c <= '9'
    }

  /** None when `value` is an acceptable stored anchor token: the bare form `A<digits>` and nothing
    * else. A URL spelling is a problem here (it must be normalized before it is stored), as is
    * every unresolved marker.
    */
  def problem(value: String): Option[String] =
    if (value == null) Some("must not be null")
    else if (isUnresolved(value)) Some(UnresolvedMessage)
    else if (value.length > Limits.MaxTokenLength)
      Some("must be at most " + Limits.MaxTokenLength + " characters")
    else if (sentinelIds.contains(value)) Some(UnresolvedMessage)
    else if (isBareShape(value)) None
    else if (value.startsWith(UrlPrefix))
      Some(
        "must be the bare author token A<digits>, not the URL form; normalize it with " +
          "AnchorKey.create before it is stored or written"
      )
    else if (isWorkShape(value))
      Some("looks like an OpenAlex work ID; an author anchor needs an author ID, A<digits>")
    else
      Some("must be an OpenAlex author ID: the letter A and ASCII digits, such as A5016346717")

  /** The bare token for a raw author ID: the bare form unchanged, or the URL form with its prefix
    * removed. Anything else, including every unresolved or non-person marker (also behind the
    * prefix), is a Left. The result always satisfies `problem(...) == None`.
    */
  def normalize(raw: String): Either[Vector[ValidationError], String] = {
    val bare =
      if (raw != null && raw.startsWith(UrlPrefix)) raw.substring(UrlPrefix.length) else raw
    problem(bare) match {
      case None    => Right(bare)
      case Some(m) =>
        // The URL form with a bad token reports the token problem, never the raw text.
        Left(Vector(ValidationError("sourceAuthorId", m)))
    }
  }
}
