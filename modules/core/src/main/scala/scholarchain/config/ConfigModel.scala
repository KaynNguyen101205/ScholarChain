package scholarchain.config

// Typed, immutable configuration. A value of ScholarChainConfig exists only after the loader has
// resolved every layer, coerced every field strictly and validated every rule, so it is never
// partial. Nothing in it is a secret value: the only secret-related field is a secret NAME.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** Log level names, as the exact upper-case wire strings. */
sealed abstract class LogLevel(val wire: String)

object LogLevel {
  case object Error extends LogLevel("ERROR")
  case object Warn extends LogLevel("WARN")
  case object Info extends LogLevel("INFO")
  case object Debug extends LogLevel("DEBUG")
  case object Trace extends LogLevel("TRACE")

  val all: Vector[LogLevel] = Vector(Error, Warn, Info, Debug, Trace)

  def fromWire(s: String): Option[LogLevel] = all.find(_.wire == s)
}

/** Deployment identity. `region` is the AWS Region of the storage and data services. */
final case class ApplicationConfig(environment: String, region: String, logLevel: LogLevel)

/** DynamoDB table names. */
final case class DynamoDbConfig(
    researcherMetricsTable: String,
    coauthorEdgeTable: String,
    evidenceTable: String
)

/** S3 bucket names and DynamoDB table names. Names only: no client, no existence check. */
final case class StorageConfig(
    rawBucket: String,
    curatedBucket: String,
    graphBucket: String,
    ragBucket: String,
    dynamoDb: DynamoDbConfig
)

/** Neptune cluster coordinates. `endpoint` is a bare host name, with no scheme or port. */
final case class NeptuneConfig(
    endpoint: String,
    port: Int,
    iamAuthEnabled: Boolean,
    queryTimeoutMs: Int
)

/** The five S3 Vectors index names. */
final case class VectorIndexes(
    researchers: String,
    communities: String,
    abstracts: String,
    paths: String,
    topicInstitutions: String
)

final case class S3VectorsConfig(vectorBucket: String, indexes: VectorIndexes)

/** The REST service: the URL clients use, the port it binds, and the default page size. */
final case class ServiceConfig(publicBaseUrl: String, bindPort: Int, pageSize: Int)

/** Model identifiers and the Region the model runtime is called in. Identifiers only. */
final case class ModelsConfig(
    region: String,
    embeddingModelId: String,
    synthesisModelId: String,
    verificationModelId: String
)

/** The entity-matching policy. Every number here is an evaluated policy value that the matching
  * owner chooses: core validates ranges and ordering and supplies no value.
  */
final case class MatchingConfig(
    policyVersion: String,
    acceptThreshold: Double,
    rejectThreshold: Double,
    llmBandMin: Double,
    llmBandMax: Double,
    blockingMaxBlockSize: Int,
    blockingMaxCandidatesPerMention: Int,
    blockingMaxContextKeysPerMention: Int
)

/** The three blocking bounds of `blocking-key-v1` that come from configuration:
  * `matching.blockingMaxBlockSize`, `matching.blockingMaxCandidatesPerMention` and
  * `matching.blockingMaxContextKeysPerMention`. Each is required and has no default in any layer.
  */
final case class BlockingBounds(
    maxBlockSize: Int,
    maxCandidatesPerMention: Int,
    maxContextKeysPerMention: Int
)

final case class RetrievalConfig(
    graphLimit: Int,
    vectorLimit: Int,
    contextTokenBudget: Int,
    fusionPolicyVersion: String
)

/** One named inclusive range of calendar years of the temporal graph. */
final case class GraphWindow(label: String, startYear: Int, endYear: Int)

/** The graph windows, ordered by (startYear, endYear, label), and the bound on the representative
  * works kept on a coauthor edge.
  */
final case class GraphConfig(windows: Vector[GraphWindow], representativeWorkCap: Int)

final case class BridgeParameter(name: String, value: Double)

/** The bridge measure name and its numeric parameters, ordered by name. */
final case class BridgeConfig(measure: String, parameters: Vector[BridgeParameter])

final case class OperationsConfig(
    synchronousDeadlineMs: Int,
    maxWorkflowRetries: Int,
    maxConcurrentLlmCalls: Int
)

/** Secret NAMES only (a Secrets Manager name or ARN). A secret value never enters configuration. */
final case class SecretsConfig(serviceAuthSecretName: Option[String])

/** The whole configuration. Built only by [[ConfigLoader]]: there is no public factory, so every
  * instance has passed the full validation.
  *
  * Downstream records cite `configVersion`, `policyVersion`, `fusionPolicyVersion` and `windows`.
  * This type invents no run ID: a run ID is allocated once by the run, not by configuration.
  */
sealed abstract case class ScholarChainConfig(
    configVersion: String,
    application: ApplicationConfig,
    storage: StorageConfig,
    neptune: NeptuneConfig,
    s3Vectors: S3VectorsConfig,
    service: ServiceConfig,
    models: ModelsConfig,
    matching: MatchingConfig,
    retrieval: RetrievalConfig,
    graph: GraphConfig,
    bridge: BridgeConfig,
    operations: OperationsConfig,
    secrets: SecretsConfig
) {

  /** The entity-matching policy version a decision or edge cites. */
  def policyVersion: String = matching.policyVersion

  def fusionPolicyVersion: String = retrieval.fusionPolicyVersion

  /** The graph windows in their deterministic order. */
  def windows: Vector[GraphWindow] = graph.windows

  /** Every field as (configuration path, canonical text), in schema order. Equal configurations
    * give equal lists. Only non-secret values exist here by construction.
    */
  def flatten: Vector[(String, String)] =
    ConfigFields.all.map(f => f.path -> ConfigFields.renderOf(f, this))
}

object ScholarChainConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      storage: StorageConfig,
      neptune: NeptuneConfig,
      s3Vectors: S3VectorsConfig,
      service: ServiceConfig,
      models: ModelsConfig,
      matching: MatchingConfig,
      retrieval: RetrievalConfig,
      graph: GraphConfig,
      bridge: BridgeConfig,
      operations: OperationsConfig,
      secrets: SecretsConfig
  ): ScholarChainConfig =
    new ScholarChainConfig(
      configVersion,
      application,
      storage,
      neptune,
      s3Vectors,
      service,
      models,
      matching,
      retrieval,
      graph,
      bridge,
      operations,
      secrets
    ) {}
}
