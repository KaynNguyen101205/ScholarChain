package scholarchain.config

import java.net.URI
import java.util.regex.Pattern

import scholarchain.domain.{Limits, Text}

// Strict, per-field coercion of configuration text. Every parser takes the value as text, whether
// it came from an environment variable or from a file, so both layers obey the same rule. A parser
// returns a message that states the rule and never contains the input.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Structural grammars for names. They check shape only: whether a bucket, table or model exists is
  * the concern of the adapter that uses it. Each is a deliberate subset of the AWS rule.
  */
object Grammar {
  private val BucketLabel = Pattern.compile("[a-z0-9]([a-z0-9-]*[a-z0-9])?")
  private val Ipv4Like = Pattern.compile("[0-9]+(\\.[0-9]+){3}")
  private val TableName = Pattern.compile("[A-Za-z0-9_.-]{3,255}")
  // S3 Vectors rules, as REPORTED by the project's external reader (ChatGPT) from the AWS pages
  // s3-vectors-buckets-naming.html and s3-vectors-indexes.html. Neither page was read by this
  // agent or by a human in this session, and no capture exists locally: the two rules are
  // UNVERIFIED locally. They are two distinct rules, and neither is inferred from an ARN regex.
  //   vector bucket: 3-63 characters, lowercase letters, digits and hyphens only, starting and
  //                  ending with a letter or digit (no dots)
  //   index:         3-63 characters, lowercase letters, digits, hyphens and dots, starting and
  //                  ending with a letter or digit
  // No further restriction (for example on consecutive dots or hyphens) is added, because none
  // is in the reported rules.
  private val VectorBucketName = Pattern.compile("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]")
  private val IndexName = Pattern.compile("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]")
  private val HostLabel = Pattern.compile("[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?")
  private val Region = Pattern.compile("[a-z]{2}(-[a-z0-9]+)+")
  private val ModelId = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:/@+=-]{0,255}")
  private val SecretName = Pattern.compile("[A-Za-z0-9/_+=.@-]{1,512}")
  private val SecretArn =
    Pattern.compile(
      "arn:aws[a-z-]*:secretsmanager:[a-z0-9-]+:[0-9]{12}:secret:[A-Za-z0-9/_+=.@-]{1,512}"
    )
  private val Identifier = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,63}")

  /** 3 to 63 characters, dot-separated labels of lowercase letters, digits and hyphens, each label
    * starting and ending with a letter or digit, and not shaped like an IPv4 address.
    */
  def isBucketName(s: String): Boolean =
    s.length >= 3 && s.length <= 63 && !Ipv4Like.matcher(s).matches() &&
      s.split("\\.", -1).forall(l => BucketLabel.matcher(l).matches())

  def isTableName(s: String): Boolean = TableName.matcher(s).matches()

  /** An S3 Vectors VECTOR BUCKET name: 3 to 63 lowercase letters, digits and hyphens, starting and
    * ending with a letter or digit. Dots are NOT allowed, unlike the generic S3 bucket rule of
    * [[isBucketName]], which is used for the four data buckets and is deliberately separate.
    *
    * The rule is as reported by the project's external reader (ChatGPT) from the AWS page
    * s3-vectors-buckets-naming.html. The page was not read here and has no local capture: the rule
    * is UNVERIFIED locally. Shape only; whether the bucket exists is an adapter concern.
    */
  def isVectorBucketName(s: String): Boolean = VectorBucketName.matcher(s).matches()

  /** An S3 Vectors INDEX name: 3 to 63 lowercase letters, digits, hyphens and dots, starting and
    * ending with a letter or digit. Dots ARE allowed here, unlike in a vector bucket name.
    *
    * The rule is as reported by the project's external reader (ChatGPT) from the AWS page
    * s3-vectors-indexes.html. The page was not read here and has no local capture: the rule is
    * UNVERIFIED locally. No restriction beyond the reported ones (for example on consecutive dots)
    * is added.
    */
  def isIndexName(s: String): Boolean = IndexName.matcher(s).matches()

  /** A bare host name: dot-separated labels of at most 63 letters, digits and hyphens. No scheme,
    * port, path or whitespace.
    */
  def isHostName(s: String): Boolean =
    s.length >= 1 && s.length <= 253 && s.split("\\.", -1).forall { l =>
      l.length <= 63 && HostLabel.matcher(l).matches()
    }

  /** Two lowercase letters, then one or more hyphen-separated lowercase alphanumeric parts. */
  def isRegion(s: String): Boolean = s.length <= 32 && Region.matcher(s).matches()

  def isModelId(s: String): Boolean = ModelId.matcher(s).matches()

  /** A Secrets Manager secret name or a Secrets Manager ARN. */
  def isSecretName(s: String): Boolean =
    SecretName.matcher(s).matches() || SecretArn.matcher(s).matches()

  /** A letter, then letters, digits, `_` and `-`: a bridge parameter name. */
  def isIdentifier(s: String): Boolean = Identifier.matcher(s).matches()
}

object Strict {
  private val Digits = Pattern.compile("(0|[1-9][0-9]{0,17})")
  private val Decimal = Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
  private val YearRange = Pattern.compile("([0-9]{4})-([0-9]{4})")

  type Parsed[A] = Either[String, A]

  def text(s: String)(ok: String => Boolean, rule: String): Parsed[String] =
    if (s == null) Left("must not be null")
    else if (!Text.isWellFormed(s)) Left("contains an unpaired surrogate")
    else if (ok(s)) Right(s)
    else Left(rule)

  def label(s: String): Parsed[String] =
    text(s)(Text.isVersionLabel, "must be a label of ASCII letters, digits, '.', '_' and '-'")

  def bucket(s: String): Parsed[String] =
    text(s)(
      Grammar.isBucketName,
      "must be a bucket name of 3 to 63 lowercase letters, digits, '-' and '.'"
    )

  def table(s: String): Parsed[String] =
    text(s)(Grammar.isTableName, "must be a table name of 3 to 255 letters, digits, '_', '.', '-'")

  def vectorBucket(s: String): Parsed[String] =
    text(s)(
      Grammar.isVectorBucketName,
      "must be a vector bucket name of 3 to 63 lowercase letters, digits and '-', starting and " +
        "ending with a letter or digit (no dots)"
    )

  def index(s: String): Parsed[String] =
    text(s)(
      Grammar.isIndexName,
      "must be an index name of 3 to 63 lowercase letters, digits, '-' and '.', starting and " +
        "ending with a letter or digit"
    )

  def host(s: String): Parsed[String] =
    text(s)(Grammar.isHostName, "must be a bare host name with no scheme, port or path")

  def region(s: String): Parsed[String] =
    text(s)(Grammar.isRegion, "must be a Region name such as two letters then '-' separated parts")

  def modelId(s: String): Parsed[String] =
    text(s)(Grammar.isModelId, "must be a model identifier of letters, digits and . _ : / @ + = -")

  def secretName(s: String): Parsed[String] =
    text(s)(Grammar.isSecretName, "must be a Secrets Manager secret name or ARN, never a value")

  def logLevel(s: String): Parsed[LogLevel] =
    if (s == null) Left("must not be null")
    else
      LogLevel.fromWire(s) match {
        case Some(l) => Right(l)
        case None    => Left("must be one of " + LogLevel.all.map(_.wire).mkString(", "))
      }

  /** Exactly `true` or `false`, in lower case. Not `yes`, `on`, `1` or any other spelling. */
  def bool(s: String): Parsed[Boolean] =
    if (s == "true") Right(true)
    else if (s == "false") Right(false)
    else Left("must be exactly true or false")

  /** Plain digits with no sign, no spaces and no leading zero, within lo..hi.
    *
    * The one exception is the exact text `-0`, which is accepted as the number 0 (and then checked
    * against lo..hi like any other 0). The rule is value-based, as it is in the wire codec: an
    * integer has no negative zero, so `-0` and `0` are the same number and the value is what is
    * judged. Every other signed or padded spelling (`+0`, `-00`, `00`, `-5`, `0.0`, `-0.0`, `1e0`)
    * is still rejected. Environment text and file numbers are judged by this one rule. A decimal
    * field is different: `-0` and `-0.0` stay rejected there, see [[decimal]].
    */
  def int(s: String, lo: Int, hi: Int): Parsed[Int] = {
    val rule = "must be a whole number from " + lo + " to " + hi + ", as plain digits"
    if (s == null) Left(rule)
    else if (s == "-0") (if (0 < lo || 0 > hi) Left(rule) else Right(0))
    else if (!Digits.matcher(s).matches()) Left(rule)
    else {
      val n = java.lang.Long.parseLong(s)
      if (n < lo || n > hi) Left(rule) else Right(n.toInt)
    }
  }

  /** A plain decimal number with optional exponent, finite, and not negative zero. */
  def decimal(s: String): Parsed[Double] = {
    val rule = "must be a finite decimal number such as 0.5"
    if (s == null || s.length > 64 || !Decimal.matcher(s).matches()) Left(rule)
    else {
      val d = java.lang.Double.parseDouble(s)
      if (d.isNaN || d.isInfinite) Left(rule)
      else if (d == 0.0 && 1.0 / d < 0.0) Left("must not be negative zero")
      else Right(d)
    }
  }

  /** A finite decimal in [0, 1]. */
  def unit(s: String): Parsed[Double] =
    decimal(s) match {
      case Right(d) if d < 0.0 || d > 1.0 => Left("must be a finite decimal number in [0, 1]")
      case other                          => other
    }

  /** An `http` or `https` URL with a host, no user information, no query and no fragment. */
  def baseUrl(s: String): Parsed[String] = {
    val rule =
      "must be an http or https URL with a host, and no user information, query or fragment"
    if (s == null || s.length > 2048 || Text.hasWhitespaceOrControl(s)) Left(rule)
    else
      try {
        val u = new URI(s)
        val scheme = u.getScheme
        val schemeOk = scheme != null && (scheme == "http" || scheme == "https")
        if (
          schemeOk && u.getHost != null && u.getRawUserInfo == null && u.getRawQuery == null &&
          u.getRawFragment == null
        ) Right(s)
        else Left(rule)
      } catch {
        case _: java.net.URISyntaxException => Left(rule)
      }
  }

  /** `label=start-end` entries separated by commas, for example `example-a=2001-2005`. */
  def windowsText(s: String): Either[Vector[String], Vector[GraphWindow]] =
    if (s == null) Left(Vector("must not be null"))
    else {
      val parts = s.split(",", -1).toVector
      val results = parts.zipWithIndex.map { case (part, i) =>
        val sep = part.indexOf('=')
        if (sep <= 0) Left("[" + i + "] must have the form label=startYear-endYear")
        else {
          val m = YearRange.matcher(part.substring(sep + 1))
          if (!m.matches()) Left("[" + i + "] must have the form label=startYear-endYear")
          else
            window(
              "[" + i + "]",
              part.substring(0, sep),
              m.group(1),
              m.group(2)
            )
        }
      }
      collect(results.map(_.left.map(Vector(_))))
    }

  /** One window from its three texts, with every rule applied. */
  def window(
      at: String,
      labelText: String,
      startText: String,
      endText: String
  ): Either[String, GraphWindow] = {
    val problems = Vector.newBuilder[String]
    label(labelText).left.foreach(m => problems += at + ".label " + m)
    val start = int(startText, Limits.MinYear, Limits.MaxYear)
    val end = int(endText, Limits.MinYear, Limits.MaxYear)
    start.left.foreach(m => problems += at + ".startYear " + m)
    end.left.foreach(m => problems += at + ".endYear " + m)
    (start, end) match {
      case (Right(a), Right(b)) if a > b =>
        problems += at + " endYear must not be before startYear"
      case _ => ()
    }
    val found = problems.result()
    (start, end) match {
      case (Right(a), Right(b)) if found.isEmpty => Right(GraphWindow(labelText, a, b))
      case _                                     => Left(found.mkString("; "))
    }
  }

  /** The set rules: 1 to [[ConfigBounds.MaxWindows]] windows with distinct labels, in the
    * deterministic order (startYear, endYear, label).
    */
  def windowSet(ws: Vector[GraphWindow]): Either[Vector[String], Vector[GraphWindow]] =
    if (ws.isEmpty) Left(Vector("must hold at least one window"))
    else if (ws.size > ConfigBounds.MaxWindows)
      Left(Vector("must hold at most " + ConfigBounds.MaxWindows + " windows"))
    else if (ws.map(_.label).distinct.size != ws.size)
      Left(Vector("window labels must be distinct"))
    else Right(ws.sortBy(w => (w.startYear, w.endYear, w.label)))

  /** The set rules: at most [[ConfigBounds.MaxBridgeParameters]] parameters with distinct names,
    * ordered by name. An empty set is allowed.
    */
  def parameterSet(ps: Vector[BridgeParameter]): Either[Vector[String], Vector[BridgeParameter]] =
    if (ps.size > ConfigBounds.MaxBridgeParameters)
      Left(Vector("must hold at most " + ConfigBounds.MaxBridgeParameters + " parameters"))
    else if (ps.map(_.name).distinct.size != ps.size)
      Left(Vector("parameter names must be distinct"))
    else Right(ps.sortBy(_.name))

  /** `name=value` entries separated by commas, for example `example-parameter=0.5`. */
  def parametersText(s: String): Either[Vector[String], Vector[BridgeParameter]] =
    if (s == null) Left(Vector("must not be null"))
    else {
      val results = s.split(",", -1).toVector.zipWithIndex.map { case (part, i) =>
        val sep = part.indexOf('=')
        if (sep <= 0) Left("[" + i + "] must have the form name=number")
        else parameter("[" + i + "]", part.substring(0, sep), part.substring(sep + 1))
      }
      collect(results.map(_.left.map(Vector(_))))
    }

  def parameter(at: String, name: String, valueText: String): Either[String, BridgeParameter] = {
    val nameOk = name != null && Grammar.isIdentifier(name)
    val value = decimal(valueText)
    if (!nameOk) Left(at + ".name must be a letter then letters, digits, '_' or '-', at most 64")
    else
      value match {
        case Left(m)  => Left(at + ".value " + m)
        case Right(d) => Right(BridgeParameter(name, d))
      }
  }

  /** All the lefts, or all the rights. */
  def collect[A](results: Vector[Either[Vector[String], A]]): Either[Vector[String], Vector[A]] = {
    val lefts = results.flatMap {
      case Left(m) => m
      case _       => Vector.empty[String]
    }
    if (lefts.nonEmpty) Left(lefts)
    else
      Right(results.flatMap {
        case Right(a) => Vector(a)
        case _        => Vector.empty[A]
      })
  }
}
