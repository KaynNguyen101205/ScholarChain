package scholarchain.domain

// Phase 4G Crossref contract helpers (design phase-4g/16 section 1, as amended by 17 and 18).
//
// ADDITIVE. No record, schema version, ID formula or configuration key changes. These helpers turn
// the raw text of one Crossref works record into the values the existing contracts already accept:
// a source record ID (and so `crossref:<recordId>` through the existing authoritative work-ID
// form), the raw and folded name of one author mention, and a check of the snapshot label.
//
// Nothing here is an identity, a match or a verified value. A DOI-shaped record ID is lexical: it
// is not registry evidence. An author name is the provider's text, never a researcher identity.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. Sealed abstract classes and case objects, no Scala 3 `enum`, and no
// library API that exists in only one of them.

/** The source record ID of a Crossref works record: the normalized form of its own `DOI` value.
  *
  * Each step is tried in order, and every Left is at path `$`. No message repeats the input.
  *
  *   1. null, or an unpaired surrogate: Left.
  *   1. The raw value must be a `Text.isToken`: no whitespace or control character anywhere, at
  *      most 512 UTF-16 code units. Nothing is trimmed, so this is stricter than
  *      `TextNormalization.lexicalDoi`, which trims.
  *   1. `TextNormalization.lexicalDoi` must succeed and must report no wrapper: a URL or `doi:`
  *      form is a Left, never unwrapped. A DOI is the record's own key, so it is bare.
  *   1. `hasDoiShape` must hold.
  *   1. The result is `lexical.normalized` (NFC, then `toLowerCase(Locale.ROOT)`, then NFC). It
  *      must still be a token, so a case mapping that grows the value past 512 is a Left.
  *
  * Whenever the result is Right, it equals
  * `SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, raw)`, so the DOI assertion of
  * the record normalizes to the record's own ID.
  */
object CrossrefDoi {

  private def failure(message: String): Either[Vector[ValidationError], String] =
    Left(Vector(ValidationError("$", message)))

  def recordId(raw: String): Either[Vector[ValidationError], String] =
    if (raw == null) failure("must not be null")
    else if (!Text.isWellFormed(raw)) failure("contains an unpaired surrogate")
    else if (!Text.isToken(raw))
      failure(
        "must be a non-empty token with no whitespace or control characters, at most " +
          Limits.MaxTokenLength + " characters"
      )
    else
      TextNormalization.lexicalDoi(raw) match {
        case Left(errors)                                => Left(errors.map(_.copy(path = "$")))
        case Right(lexical) if lexical.wrapper.isDefined =>
          failure("must be a bare DOI, without a URL or doi: wrapper")
        case Right(lexical) if !lexical.hasDoiShape =>
          failure("must have the DOI shape 10.<registrant>/<suffix>")
        case Right(lexical) if !Text.isToken(lexical.normalized) =>
          failure("is longer than " + Limits.MaxTokenLength + " characters after case mapping")
        case Right(lexical) => Right(lexical.normalized)
      }
}

/** The raw and folded name of one Crossref author, version `crossref-author-name-v1`. Built only by
  * [[CrossrefAuthorName.derive]].
  *
  * @param rawName
  *   the provider's parts exactly as returned, joined as described in `derive`
  * @param normalizedName
  *   `TextNormalization.folded(rawName)`
  * @param basis
  *   which parts made `rawName`
  * @param nameIgnored
  *   true when the record had a present `name` together with a present person part; the `name` is
  *   then not used
  */
sealed abstract case class CrossrefAuthorName(
    rawName: String,
    normalizedName: String,
    basis: CrossrefAuthorName.Basis,
    nameIgnored: Boolean
)

object CrossrefAuthorName {

  /** The version label of [[derive]]. Any change in behavior needs a new label. */
  val Version: String = "crossref-author-name-v1"

  /** Which parts of a Crossref author made the raw name. Not a wire value of any record. */
  sealed abstract class Basis(val label: String) extends java.io.Serializable

  object Basis {
    case object GivenFamily extends Basis("GIVEN_FAMILY")
    case object FamilyOnly extends Basis("FAMILY_ONLY")
    case object GivenOnly extends Basis("GIVEN_ONLY")
    case object OrganizationName extends Basis("ORGANIZATION_NAME")

    val values: Vector[Basis] = Vector(GivenFamily, FamilyOnly, GivenOnly, OrganizationName)
  }

  /** The name of one author from its `given`, `family` and `name` values. The first parameter is
    * written `` `given` `` because `given` is a Scala 3 keyword; positional calls are unaffected.
    *
    * A part is present when it is `Some(s)`, `s` is well formed, and `TextNormalization.canonical`
    * of `s` is Right, so not blank. `None` and a blank part are absent. `Some(null)`, an unpaired
    * surrogate, or a null Option is a Left at that part's path (`given`, `family` or `name`); every
    * such part is reported.
    *
    * | Present parts        | `rawName`               | `basis`             |
    * |:---------------------|:------------------------|:--------------------|
    * | given and family     | given + U+0020 + family | `GIVEN_FAMILY`      |
    * | family, no given     | family                  | `FAMILY_ONLY`       |
    * | given, no family     | given                   | `GIVEN_ONLY`        |
    * | name, no person part | name                    | `ORGANIZATION_NAME` |
    * | none                 | a Left at `$`           |                     |
    *
    * Parts are used exactly as returned: no trimming, NFC, reordering or splitting. `nameIgnored`
    * is true when `name` is present together with a person part. `normalizedName` is
    * `TextNormalization.folded(rawName)`. Messages never repeat the input.
    */
  def derive(
      `given`: Option[String],
      family: Option[String],
      name: Option[String]
  ): Either[Vector[ValidationError], CrossrefAuthorName] = {
    val e = new Errors
    val givenText = part(e, "given", `given`)
    val familyText = part(e, "family", family)
    val nameText = part(e, "name", name)
    if (e.result.nonEmpty) Left(e.result)
    else {
      val person = givenText.isDefined || familyText.isDefined
      val chosen: Option[(String, Basis)] = (givenText, familyText, nameText) match {
        case (Some(g), Some(f), _) => Some((g + " " + f, Basis.GivenFamily))
        case (None, Some(f), _)    => Some((f, Basis.FamilyOnly))
        case (Some(g), None, _)    => Some((g, Basis.GivenOnly))
        case (None, None, Some(n)) => Some((n, Basis.OrganizationName))
        case (None, None, None)    => None
      }
      chosen match {
        case None =>
          Left(Vector(ValidationError("$", "has no present given, family or name part")))
        case Some((rawName, basis)) =>
          TextNormalization.folded(rawName).map { normalized =>
            new CrossrefAuthorName(rawName, normalized, basis, person && nameText.isDefined) {}
          }
      }
    }
  }

  // The part's text when it is present, None when it is absent; an error is added to `e`.
  private def part(e: Errors, path: String, value: Option[String]): Option[String] =
    if (value == null) { e.add(path, "must not be null"); None }
    else
      value match {
        case None                             => None
        case Some(null)                       => e.add(path, "must not be null"); None
        case Some(s) if !Text.isWellFormed(s) =>
          e.add(path, "contains an unpaired surrogate"); None
        case Some(s) if TextNormalization.canonical(s).isLeft => None
        case Some(s)                                          => Some(s)
      }
}

/** The snapshot label of a Crossref DOI-cohort capture, as it appears in `SourceRef.snapshot`.
  *
  * Valid only for `crossref-doi-cohort-` followed by `[0-9]{4}-[0-9]{2}-[0-9]{2}` in ASCII digits,
  * and nothing else. The check is lexical: it does not test that the date exists. A valid label
  * followed by `-b` and ASCII digits is a capture batch ID, which names one batch of files, not the
  * snapshot; it is refused with its own message. The snapshot enters the `sia1` preimage only, not
  * a WorkId or a MentionId. Messages never repeat the input.
  */
object CrossrefSnapshot {

  /** The fixed start of every Crossref DOI-cohort snapshot label. */
  val Prefix: String = "crossref-doi-cohort-"

  private val DateLength = "YYYY-MM-DD".length
  private val LabelLength = Prefix.length + DateLength
  private val BatchMarker = "-b"

  private def isAsciiDigit(c: Char): Boolean = c >= '0' && c <= '9'

  private def isLabel(s: String): Boolean =
    s.length == LabelLength && s.startsWith(Prefix) && {
      val d = s.substring(Prefix.length)
      (0 until DateLength).forall { i =>
        if (i == 4 || i == 7) d.charAt(i) == '-' else isAsciiDigit(d.charAt(i))
      }
    }

  private def isBatchId(s: String): Boolean =
    s.length > LabelLength + BatchMarker.length && isLabel(s.substring(0, LabelLength)) && {
      val rest = s.substring(LabelLength)
      rest.startsWith(BatchMarker) && rest.substring(BatchMarker.length).forall(isAsciiDigit)
    }

  /** None when `label` is a Crossref DOI-cohort snapshot label, otherwise the reason. */
  def problem(label: String): Option[String] =
    if (label == null) Some("must not be null")
    else if (isLabel(label)) None
    else if (isBatchId(label)) Some("is a batch ID, not a snapshot label")
    else Some("must be " + Prefix + "YYYY-MM-DD, with ASCII digits")

  def isValid(label: String): Boolean = problem(label).isEmpty
}
