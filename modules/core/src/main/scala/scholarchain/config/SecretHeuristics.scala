package scholarchain.config

import java.util.regex.Pattern

// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Heuristics that stop a secret VALUE from entering configuration. Configuration holds secret
  * NAMES only. The checks are heuristics, not proof: a secret that matches none of them passes, and
  * the real control is that secret values come only from AWS Secrets Manager at run time.
  *
  * Key rule. A key whose normalized name (lower case, with `-`, `_` and `.` removed) contains one
  * of [[sensitiveKeyWords]] is rejected when it carries any non-blank value, unless its name ends
  * with `secretname` or `secretarn` (a name holder) or its full path is listed in [[exemptPaths]].
  *
  * Value rule. A string value is rejected when it has one of these shapes: a PEM block header, an
  * AWS access key id, an AWS secret access key (a standalone 40-character run of letters, digits,
  * `/`, `+` and `=` with at least one upper-case letter, one lower-case letter and one digit), a
  * URL with embedded user information, or a JSON web token.
  *
  * A message built from a result names the category and never the offending text.
  */
object SecretHeuristics {

  val sensitiveKeyWords: Vector[String] = Vector(
    "password",
    "passwd",
    "secretvalue",
    "secretkey",
    "secretaccesskey",
    "token",
    "credential",
    "apikey",
    "privatekey"
  )

  private val nameHolderSuffixes: Vector[String] = Vector("secretname", "secretarn")

  /** Full paths of schema fields that contain a sensitive word and hold no secret: the word `token`
    * here counts model tokens in a prompt budget.
    */
  val exemptPaths: Set[String] = Set("retrieval.contextTokenBudget")

  private def normalize(key: String): String =
    key.toLowerCase(java.util.Locale.ROOT).replace("-", "").replace("_", "").replace(".", "")

  /** True when the key at `fullPath` names a holder of a secret value. */
  def keyLooksSecret(fullPath: String, key: String): Boolean = {
    val n = normalize(key)
    sensitiveKeyWords.exists(n.contains) &&
    !nameHolderSuffixes.exists(n.endsWith) &&
    !exemptPaths.contains(fullPath)
  }

  private val accessKeyId =
    Pattern.compile(
      "(?<![A-Z0-9])(AKIA|ASIA|AGPA|AIDA|AROA|AIPA|ANPA|ANVA|ABIA|ACCA)[A-Z0-9]{16}(?![A-Z0-9])"
    )
  private val secretKeyRun =
    Pattern.compile("(?<![A-Za-z0-9/+=])[A-Za-z0-9/+=]{40}(?![A-Za-z0-9/+=])")
  private val urlUserInfo = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*://[^/?#\\s@]*@")
  private val jwt = Pattern.compile("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*")

  private def mixedCase(s: String): Boolean =
    s.exists(_.isUpper) && s.exists(_.isLower) && s.exists(_.isDigit)

  /** The category of secret the text looks like, if any. */
  def valueShape(text: String): Option[String] =
    if (text == null) None
    else if (text.contains("-----BEGIN ")) Some("a PEM block header")
    else if (accessKeyId.matcher(text).find()) Some("an AWS access key id")
    else if (hasSecretKeyRun(text)) Some("an AWS secret access key")
    else if (urlUserInfo.matcher(text).find()) Some("a URL with embedded credentials")
    else if (jwt.matcher(text).find()) Some("a JSON web token")
    else None

  private def hasSecretKeyRun(text: String): Boolean = {
    val m = secretKeyRun.matcher(text)
    var found = false
    while (!found && m.find()) found = mixedCase(m.group())
    found
  }
}
