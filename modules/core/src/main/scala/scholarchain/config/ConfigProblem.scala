package scholarchain.config

// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** The category of one configuration problem. */
sealed abstract class ProblemKind(val label: String)

object ProblemKind {

  /** The HOCON text could not be read, parsed or resolved. */
  case object Syntax extends ProblemKind("syntax")

  /** `configVersion` is missing or not on the allowlist. Reported alone. */
  case object Version extends ProblemKind("version")

  /** A required value is absent or blank in every layer. */
  case object Missing extends ProblemKind("missing")

  /** A value is present but fails its strict type or range rule. */
  case object Invalid extends ProblemKind("invalid")

  /** A key in the file, or a `SCHOLARCHAIN_*` environment variable, is not in the schema. */
  case object Unknown extends ProblemKind("unknown")

  /** Two environment variables for one setting carry different values. */
  case object Conflict extends ProblemKind("conflict")

  /** A key or value looks like a secret value. Configuration holds secret names only. */
  case object Secret extends ProblemKind("secret")

  /** The safe-defaults resource does not match the schema. A defect in core, not in the input. */
  case object Internal extends ProblemKind("internal")
}

/** One configuration problem. A message never contains the offending input value: it names the
  * configuration path and, where one applies, the environment variable, and states the rule.
  *
  * @param path
  *   the dotted configuration path, `$env` for a whole-environment problem, or `$` for the document
  * @param envVars
  *   the environment variables that could supply or did supply the value, primary name first
  */
final case class ConfigProblem(
    kind: ProblemKind,
    path: String,
    envVars: Vector[String],
    message: String
) {
  override def toString: String =
    kind.label + ": " + path +
      (if (envVars.isEmpty) "" else " (env " + envVars.mkString(" or ") + ")") + ": " + message
}

/** The configuration versions this build understands, and each version's safe-defaults resource. */
object ConfigVersions {

  val V1: String = "scholarchain-config-v1"

  /** The exact allowlist. A version not listed here is rejected before any other field is read. */
  val supported: Vector[String] = Vector(V1)

  /** The classpath resource that holds the documented safe defaults of each version. It is not
    * named `reference.conf` or `application.conf`, because assemblies concatenate those.
    */
  def defaultsResource(version: String): Option[String] =
    if (version == V1) Some("scholarchain-defaults-v1.conf") else None
}

/** Structural sanity bounds for bounded counts. They are properties of the contract, not tuned
  * operating values: they stop a typo such as an extra digit, nothing more. The operating value is
  * always configuration.
  */
object ConfigBounds {
  val MaxTimeoutMs: Int = 600000
  val MaxRetries: Int = 10
  val MaxConcurrentLlmCalls: Int = 64
  val MaxPageSize: Int = 1000
  val MaxRepresentativeWorks: Int = 1000
  val MaxRetrievalLimit: Int = 10000
  val MaxContextTokenBudget: Int = 1000000
  val MaxBlockSize: Int = 1000000
  val MaxCandidatesPerMention: Int = 100000
  val MaxContextKeysPerMention: Int = 10000
  val MaxWindows: Int = 32
  val MaxBridgeParameters: Int = 32
}
