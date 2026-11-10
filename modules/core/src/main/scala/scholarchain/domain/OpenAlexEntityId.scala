package scholarchain.domain

// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Grammar of OpenAlex WORK, INSTITUTION and TOPIC IDs. Author IDs are not handled here: they keep
  * the stricter rules of [[OpenAlexAuthorId]] (unresolved markers and documented sentinels).
  *
  * Evidence. The tracked real API sample `datasets/samples/api-pilot/openalex/` (five
  * select-limited works, captured 2026-11-02) shows these IDs as
  * `https://openalex.org/W4293024177`, `https://openalex.org/I47720641` and
  * `https://openalex.org/T11181`. Nothing else about the grammar is documented locally, so:
  *
  *   - Bare form: the kind's upper-case letter (`W`, `I`, `T`) followed by one or more ASCII
  *     digits. There is no fixed numeric length; only the general 512-character token limit
  *     applies.
  *   - URL form: exactly `https://openalex.org/` followed by the bare form. [[normalize]] turns it
  *     into the bare form. `http`, a trailing slash, a query, a fragment, another host, the
  *     `openalex:` prefix, a fixture namespace such as `fixture-openalex:` and a lower-case letter
  *     are all rejected, never repaired.
  *
  * A well-formed ID says only that the provider wrote an ID of this shape. It is not evidence that
  * the entity exists, and it is never a researcher identity. Messages never repeat the input.
  */
object OpenAlexEntityId {

  /** The only URL prefix accepted, as observed in the tracked API sample. */
  val UrlPrefix: String = "https://openalex.org/"

  /** The entity kinds this object covers. Not a wire value. */
  sealed abstract class Kind(val letter: Char, val label: String) extends java.io.Serializable

  object Kind {
    case object Work extends Kind('W', "work")
    case object Institution extends Kind('I', "institution")
    case object Topic extends Kind('T', "topic")

    val values: Vector[Kind] = Vector(Work, Institution, Topic)
  }

  private def isShape(letter: Char, s: String): Boolean =
    s.length >= 2 && s.charAt(0) == letter && (1 until s.length).forall { i =>
      val c = s.charAt(i)
      c >= '0' && c <= '9'
    }

  // Other OpenAlex letters, used only to give a precise message for a misplaced ID.
  private val otherLetters: Vector[(Char, String)] =
    Kind.values.map(k => (k.letter, k.label)) :+ (('A', "author"))

  /** None when `value` is the bare form for `kind`. A URL spelling is a problem here: normalize it
    * first.
    */
  def problem(kind: Kind, value: String): Option[String] =
    if (kind == null) Some("kind must not be null")
    else if (value == null) Some("must not be null")
    else if (value.length > Limits.MaxTokenLength)
      Some("must be at most " + Limits.MaxTokenLength + " characters")
    else if (isShape(kind.letter, value)) None
    else if (value.startsWith(UrlPrefix))
      Some("must be the bare " + kind.label + " token, not the URL form; normalize it first")
    else
      otherLetters.find { case (letter, _) =>
        letter != kind.letter && isShape(letter, value)
      } match {
        case Some((_, label)) =>
          Some(
            "looks like an OpenAlex " + label + " ID; an OpenAlex " + kind.label +
              " ID is the letter " + kind.letter + " and ASCII digits"
          )
        case None =>
          Some(
            "must be an OpenAlex " + kind.label + " ID: the letter " + kind.letter +
              " and ASCII digits, bare or after " + UrlPrefix
          )
      }

  /** The bare token for a raw ID: the bare form unchanged, or the URL form with its prefix removed.
    * Anything else is a Left. A Right always satisfies `problem(kind, _) == None`.
    */
  def normalize(kind: Kind, raw: String): Either[Vector[ValidationError], String] = {
    val bare =
      if (raw != null && raw.startsWith(UrlPrefix)) raw.substring(UrlPrefix.length) else raw
    problem(kind, bare) match {
      case None    => Right(bare)
      case Some(m) => Left(Vector(ValidationError("$", m)))
    }
  }

  def isValid(kind: Kind, value: String): Boolean = problem(kind, value).isEmpty
}
