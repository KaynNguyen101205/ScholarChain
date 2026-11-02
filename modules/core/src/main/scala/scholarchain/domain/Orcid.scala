package scholarchain.domain

/** ORCID iD validation: format and the ISO 7064 MOD 11-2 check character.
  *
  * The algorithm below is the published ORCID checksum (the sum runs over the first 15 digits, with
  * `total = (total + digit) * 2`, then `result = (12 - total % 11) % 11`, where 10 is written `X`).
  * It was written from that published description. The description on the ORCID page "Structure of
  * the ORCID Identifier" (https://support.orcid.org/hc/en-us/articles/360006897674) was read by the
  * project's external reader (ChatGPT), not by this agent or by a human in this session, and there
  * is no local capture. This implementation was compared with that description and with an
  * independent test-side computation (a weighted sum with explicit powers of two and a search for
  * the check value, no shared code) over the published example iDs 0000-0002-1825-0097,
  * 0000-0001-5109-3700 and 0000-0002-1694-233X (check character X), and over exhaustive samples: no
  * mismatch was found.
  *
  * Checksum and syntax validity are NOT registry existence and NOT identity verification. A
  * well-formed iD with a correct check character says only that the text is a possible ORCID iD:
  * ORCID may never have issued it, and nothing here shows that the person named alongside it is the
  * holder. Syntax and checksum are necessary for a canonical `orcid:` researcher ID, not sufficient
  * to trust one.
  *
  * Only the bare form `dddd-dddd-dddd-dddc` is a canonical iD here. `fromUri` accepts the
  * `https://orcid.org/` URI form that OpenAlex supplies and returns the bare form.
  */
object Orcid {

  private val UriPrefix = "https://orcid.org/"

  /** The check character for the first 15 digits. */
  def checkCharacter(digits15: String): Char = {
    var total = 0
    var i = 0
    while (i < digits15.length) {
      total = (total + (digits15.charAt(i) - '0')) * 2
      i += 1
    }
    val result = (12 - (total % 11)) % 11
    if (result == 10) 'X' else ('0' + result).toChar
  }

  /** None when `value` is a bare ORCID iD with a correct check character, otherwise the reason. */
  def problem(value: String): Option[String] = {
    if (value == null) Some("must not be null")
    else if (value.length != 19) Some("must be 19 characters in the form 0000-0000-0000-000X")
    else {
      val shapeOk = (0 until 19).forall { i =>
        val c = value.charAt(i)
        if (i == 4 || i == 9 || i == 14) c == '-'
        else if (i == 18) (c >= '0' && c <= '9') || c == 'X'
        else c >= '0' && c <= '9'
      }
      if (!shapeOk)
        Some(
          "must be four groups of four digits separated by hyphens, ending in a digit or uppercase X"
        )
      else {
        val digits15 =
          value.substring(0, 4) + value.substring(5, 9) + value.substring(10, 14) + value.substring(
            15,
            18
          )
        val expected = checkCharacter(digits15)
        if (value.charAt(18) == expected) None
        else
          Some(
            "check character is " + value.charAt(18) + " but ISO 7064 MOD 11-2 gives " + expected
          )
      }
    }
  }

  def isValid(value: String): Boolean = value != null && problem(value).isEmpty

  /** The bare iD for a `https://orcid.org/<iD>` URI, or an error. Other URI forms are rejected. */
  def fromUri(uri: String): Either[Vector[ValidationError], String] =
    if (uri == null || !uri.startsWith(UriPrefix))
      Left(Vector(ValidationError("$", "an ORCID URI must start with " + UriPrefix)))
    else {
      val bare = uri.substring(UriPrefix.length)
      problem(bare) match {
        case None    => Right(bare)
        case Some(m) => Left(Vector(ValidationError("$", "ORCID iD " + m)))
      }
    }
}
