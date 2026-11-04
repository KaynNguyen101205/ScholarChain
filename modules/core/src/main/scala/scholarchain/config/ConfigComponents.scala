package scholarchain.config

// Component-scoped configuration. ONE versioned HOCON format (scholarchain-config-v1) serves every
// component. A component is loaded with `ConfigLoader.loadComponentText / File / Resource`, which
// interprets, requires and validates only the fields that component uses, and returns a typed
// configuration that carries only those fields. The full application loader (`loadText`,
// `loadFile`, `loadResource`) is the `Component.Application` case and keeps its contract.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** The resolved, validated values of the interpreted fields of one load, by schema path. */
private[config] final class Resolved(
    val version: String,
    values: Map[String, Any],
    val flat: Vector[(String, String)]
) {
  def apply[A](spec: FieldSpec[A]): A = values(spec.path).asInstanceOf[A]
}

/** What every component configuration offers: its version and its interpreted fields as
  * (configuration path, canonical text) pairs in schema order, for provenance. Only the fields of
  * that component are listed, and only non-secret values exist by construction. Two equal
  * configurations give equal lists.
  */
sealed abstract class ComponentConfig(val flatten: Vector[(String, String)]) {
  def configVersion: String
}

/** A component that is started with its own configuration.
  *
  * Rules of a component load, for the selected component only:
  *
  *   - Interpreted fields: the fields below `sections` are required (unless defaulted or optional),
  *     coerced strictly and validated. A documented safe default applies only to an interpreted
  *     field.
  *   - Known but not interpreted: a key of the schema that belongs only to OTHER components is
  *     neither required nor value-validated, and it is not unknown. It may be absent, blank or of
  *     any type. It still goes through the secret-shape and secret-key heuristics, because those
  *     scan the whole file.
  *   - Unknown: a key outside the whole schema is an unknown-key error for every component. A
  *     quoted literal dotted key is rejected wherever the loader interprets or walks the structure.
  *     The contents of an UNINTERPRETED open map (for example `bridge.parameters` or the
  *     `graph.windows` items for a component that does not interpret them) are not required to
  *     satisfy another component's value grammar.
  *   - Environment: only the variables of interpreted fields are read. A variable of another
  *     component is known and ignored, even when its value is empty. A `SCHOLARCHAIN_` name that is
  *     in no row of the whole table is still reported as unknown.
  *
  * Component to interpreted sections (a section name is a configuration path prefix, so
  * `storage.rawBucket` names one field). THESE SETS ARE A PROPOSAL of the domain owner: each owning
  * agent and the human confirm them before a component starts using its configuration.
  *
  * {{{
  * Component         Interpreted sections
  * Application       application, storage, neptune, s3Vectors, service, models, matching,
  *                   retrieval, graph, bridge, operations, secrets  (every section)
  * Hadoop            application, storage.rawBucket, storage.curatedBucket,
  *                   matching.blockingMaxBlockSize, matching.blockingMaxCandidatesPerMention,
  *                   matching.blockingMaxContextKeysPerMention
  * EntityResolution  application, storage.curatedBucket, matching
  * SparkAnalytics    application, storage.curatedBucket, storage.graphBucket, graph, bridge,
  *                   matching.policyVersion
  * Storage           application, storage, neptune, s3Vectors
  * Rag               application, storage, neptune, s3Vectors, models, retrieval, operations
  * Services          application, storage, neptune, s3Vectors, models, retrieval, operations,
  *                   service, secrets
  * }}}
  *
  * The same table is in `src/test/resources/config/README.md`, and a test fails when the two
  * differ. No component's typed configuration carries a value outside its sections: a Hadoop
  * configuration has no Neptune, model, retrieval, S3 Vectors, service or secret member.
  *
  * Environment conventions (all components): the canonical names are `SCHOLARCHAIN_*`. The nine
  * unprefixed names of the assignment are COMPATIBILITY FALLBACKS, used only when the canonical
  * name is unset. An unset variable is absent. A variable of an interpreted field that is set to an
  * empty or whitespace-only value is an error that names the variable and never a value. A
  * canonical name and an alias that carry different values are a conflict that names both.
  *
  * @tparam C
  *   the typed configuration this component receives
  */
sealed abstract class Component[C] private[config] (
    val wire: String,
    val sections: Vector[String]
) {
  private[config] def build(r: Resolved): C

  /** The interpreted fields, in schema order. */
  private[config] val selected: Vector[FieldSpec[_]] =
    ConfigFields.all.filter(f => sections.exists(s => f.path == s || f.path.startsWith(s + ".")))

  /** The schema paths this component interprets, in schema order. */
  val fieldPaths: Vector[String] = selected.map(_.path)

  /** Every variable name, canonical first for each field, that this component reads. */
  def envVars: Vector[String] = {
    val paths = fieldPaths.toSet
    EnvironmentTable.rows.filter(r => paths.contains(r.path)).map(_.envVar)
  }

  /** True when `path` is, or lies below, a section this component interprets, or contains one. */
  private[config] def interpretsBelow(path: String): Boolean =
    fieldPaths.exists(p => p == path || p.startsWith(path + "."))

  override def toString: String = "Component." + wire
}

/** Hadoop ingestion: where raw snapshots are read and curated records are written, and the three
  * blocking bounds of the candidate run. Hadoop interprets no other `matching` field.
  */
sealed abstract case class HadoopConfig(
    configVersion: String,
    application: ApplicationConfig,
    rawBucket: String,
    curatedBucket: String,
    blocking: BlockingBounds
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat)

object HadoopConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      rawBucket: String,
      curatedBucket: String,
      blocking: BlockingBounds
  )(flat: Vector[(String, String)]): HadoopConfig =
    new HadoopConfig(configVersion, application, rawBucket, curatedBucket, blocking)(flat) {}
}

/** Entity resolution: the curated input location and the whole matching policy. */
sealed abstract case class EntityResolutionConfig(
    configVersion: String,
    application: ApplicationConfig,
    curatedBucket: String,
    matching: MatchingConfig
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat) {
  def policyVersion: String = matching.policyVersion
}

object EntityResolutionConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      curatedBucket: String,
      matching: MatchingConfig
  )(flat: Vector[(String, String)]): EntityResolutionConfig =
    new EntityResolutionConfig(configVersion, application, curatedBucket, matching)(flat) {}
}

/** Spark graph analytics (Scala 2.12 jobs read this through `core212`). */
sealed abstract case class SparkAnalyticsConfig(
    configVersion: String,
    application: ApplicationConfig,
    curatedBucket: String,
    graphBucket: String,
    graph: GraphConfig,
    bridge: BridgeConfig,
    matchingPolicyVersion: String
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat) {

  /** The entity-matching policy version that edges and metrics cite. */
  def policyVersion: String = matchingPolicyVersion

  def windows: Vector[GraphWindow] = graph.windows
}

object SparkAnalyticsConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      curatedBucket: String,
      graphBucket: String,
      graph: GraphConfig,
      bridge: BridgeConfig,
      matchingPolicyVersion: String
  )(flat: Vector[(String, String)]): SparkAnalyticsConfig =
    new SparkAnalyticsConfig(
      configVersion,
      application,
      curatedBucket,
      graphBucket,
      graph,
      bridge,
      matchingPolicyVersion
    )(flat) {}
}

/** Storage loaders and adapters: S3, DynamoDB, Neptune and S3 Vectors coordinates. */
sealed abstract case class StorageModuleConfig(
    configVersion: String,
    application: ApplicationConfig,
    storage: StorageConfig,
    neptune: NeptuneConfig,
    s3Vectors: S3VectorsConfig
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat)

object StorageModuleConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      storage: StorageConfig,
      neptune: NeptuneConfig,
      s3Vectors: S3VectorsConfig
  )(flat: Vector[(String, String)]): StorageModuleConfig =
    new StorageModuleConfig(configVersion, application, storage, neptune, s3Vectors)(flat) {}
}

/** Runtime retrieval and answer agents. */
sealed abstract case class RagConfig(
    configVersion: String,
    application: ApplicationConfig,
    storage: StorageConfig,
    neptune: NeptuneConfig,
    s3Vectors: S3VectorsConfig,
    models: ModelsConfig,
    retrieval: RetrievalConfig,
    operations: OperationsConfig
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat) {
  def fusionPolicyVersion: String = retrieval.fusionPolicyVersion
}

object RagConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      storage: StorageConfig,
      neptune: NeptuneConfig,
      s3Vectors: S3VectorsConfig,
      models: ModelsConfig,
      retrieval: RetrievalConfig,
      operations: OperationsConfig
  )(flat: Vector[(String, String)]): RagConfig =
    new RagConfig(
      configVersion,
      application,
      storage,
      neptune,
      s3Vectors,
      models,
      retrieval,
      operations
    )(flat) {}
}

/** The REST services: everything the runtime agents use, plus the service and secret names. */
sealed abstract case class ServicesConfig(
    configVersion: String,
    application: ApplicationConfig,
    storage: StorageConfig,
    neptune: NeptuneConfig,
    s3Vectors: S3VectorsConfig,
    service: ServiceConfig,
    models: ModelsConfig,
    retrieval: RetrievalConfig,
    operations: OperationsConfig,
    secrets: SecretsConfig
)(flat: Vector[(String, String)])
    extends ComponentConfig(flat) {
  def fusionPolicyVersion: String = retrieval.fusionPolicyVersion
}

object ServicesConfig {
  private[config] def make(
      configVersion: String,
      application: ApplicationConfig,
      storage: StorageConfig,
      neptune: NeptuneConfig,
      s3Vectors: S3VectorsConfig,
      service: ServiceConfig,
      models: ModelsConfig,
      retrieval: RetrievalConfig,
      operations: OperationsConfig,
      secrets: SecretsConfig
  )(flat: Vector[(String, String)]): ServicesConfig =
    new ServicesConfig(
      configVersion,
      application,
      storage,
      neptune,
      s3Vectors,
      service,
      models,
      retrieval,
      operations,
      secrets
    )(flat) {}
}

object Component {
  import ConfigFields._

  private def application(r: Resolved): ApplicationConfig =
    ApplicationConfig(r(environment), r(region), r(logLevel))

  private def storage(r: Resolved): StorageConfig =
    StorageConfig(
      r(rawBucket),
      r(curatedBucket),
      r(graphBucket),
      r(ragBucket),
      DynamoDbConfig(r(researcherMetricsTable), r(coauthorEdgeTable), r(evidenceTable))
    )

  private def neptune(r: Resolved): NeptuneConfig =
    NeptuneConfig(r(neptuneEndpoint), r(neptunePort), r(neptuneIamAuth), r(neptuneQueryTimeoutMs))

  private def s3Vectors(r: Resolved): S3VectorsConfig =
    S3VectorsConfig(
      r(vectorBucket),
      VectorIndexes(
        r(indexResearchers),
        r(indexCommunities),
        r(indexAbstracts),
        r(indexPaths),
        r(indexTopicInstitutions)
      )
    )

  private def service(r: Resolved): ServiceConfig =
    ServiceConfig(r(publicBaseUrl), r(bindPort), r(pageSize))

  private def models(r: Resolved): ModelsConfig =
    ModelsConfig(
      r(modelRegion),
      r(embeddingModelId),
      r(synthesisModelId),
      r(verificationModelId)
    )

  private def matching(r: Resolved): MatchingConfig =
    MatchingConfig(
      r(matchingPolicyVersion),
      r(acceptThreshold),
      r(rejectThreshold),
      r(llmBandMin),
      r(llmBandMax),
      r(blockingMaxBlockSize),
      r(blockingMaxCandidates),
      r(blockingMaxContextKeys)
    )

  private def blocking(r: Resolved): BlockingBounds =
    BlockingBounds(r(blockingMaxBlockSize), r(blockingMaxCandidates), r(blockingMaxContextKeys))

  private def retrieval(r: Resolved): RetrievalConfig =
    RetrievalConfig(r(graphLimit), r(vectorLimit), r(contextTokenBudget), r(fusionPolicyVersion))

  private def graph(r: Resolved): GraphConfig =
    GraphConfig(r(windows), r(representativeWorkCap))

  private def bridge(r: Resolved): BridgeConfig =
    BridgeConfig(r(bridgeMeasure), r(bridgeParameters))

  private def operations(r: Resolved): OperationsConfig =
    OperationsConfig(
      r(synchronousDeadlineMs),
      r(maxWorkflowRetries),
      r(maxConcurrentLlmCalls)
    )

  private def secrets(r: Resolved): SecretsConfig = SecretsConfig(r(serviceAuthSecretName))

  /** The whole configuration: every section. This is the contract of `loadText`, `loadFile` and
    * `loadResource`.
    */
  case object Application
      extends Component[ScholarChainConfig](
        "application",
        Vector(
          "application",
          "storage",
          "neptune",
          "s3Vectors",
          "service",
          "models",
          "matching",
          "retrieval",
          "graph",
          "bridge",
          "operations",
          "secrets"
        )
      ) {
    private[config] def build(r: Resolved): ScholarChainConfig =
      ScholarChainConfig.make(
        r.version,
        application(r),
        storage(r),
        neptune(r),
        s3Vectors(r),
        service(r),
        models(r),
        matching(r),
        retrieval(r),
        graph(r),
        bridge(r),
        operations(r),
        secrets(r)
      )
  }

  case object Hadoop
      extends Component[HadoopConfig](
        "hadoop",
        Vector(
          "application",
          "storage.rawBucket",
          "storage.curatedBucket",
          "matching.blockingMaxBlockSize",
          "matching.blockingMaxCandidatesPerMention",
          "matching.blockingMaxContextKeysPerMention"
        )
      ) {
    private[config] def build(r: Resolved): HadoopConfig =
      HadoopConfig.make(r.version, application(r), r(rawBucket), r(curatedBucket), blocking(r))(
        r.flat
      )
  }

  case object EntityResolution
      extends Component[EntityResolutionConfig](
        "entity-resolution",
        Vector("application", "storage.curatedBucket", "matching")
      ) {
    private[config] def build(r: Resolved): EntityResolutionConfig =
      EntityResolutionConfig.make(r.version, application(r), r(curatedBucket), matching(r))(r.flat)
  }

  case object SparkAnalytics
      extends Component[SparkAnalyticsConfig](
        "spark-analytics",
        Vector(
          "application",
          "storage.curatedBucket",
          "storage.graphBucket",
          "graph",
          "bridge",
          "matching.policyVersion"
        )
      ) {
    private[config] def build(r: Resolved): SparkAnalyticsConfig =
      SparkAnalyticsConfig.make(
        r.version,
        application(r),
        r(curatedBucket),
        r(graphBucket),
        graph(r),
        bridge(r),
        r(matchingPolicyVersion)
      )(r.flat)
  }

  case object Storage
      extends Component[StorageModuleConfig](
        "storage",
        Vector("application", "storage", "neptune", "s3Vectors")
      ) {
    private[config] def build(r: Resolved): StorageModuleConfig =
      StorageModuleConfig.make(r.version, application(r), storage(r), neptune(r), s3Vectors(r))(
        r.flat
      )
  }

  case object Rag
      extends Component[RagConfig](
        "rag",
        Vector(
          "application",
          "storage",
          "neptune",
          "s3Vectors",
          "models",
          "retrieval",
          "operations"
        )
      ) {
    private[config] def build(r: Resolved): RagConfig =
      RagConfig.make(
        r.version,
        application(r),
        storage(r),
        neptune(r),
        s3Vectors(r),
        models(r),
        retrieval(r),
        operations(r)
      )(r.flat)
  }

  case object Services
      extends Component[ServicesConfig](
        "services",
        Vector(
          "application",
          "storage",
          "neptune",
          "s3Vectors",
          "models",
          "retrieval",
          "operations",
          "service",
          "secrets"
        )
      ) {
    private[config] def build(r: Resolved): ServicesConfig =
      ServicesConfig.make(
        r.version,
        application(r),
        storage(r),
        neptune(r),
        s3Vectors(r),
        service(r),
        models(r),
        retrieval(r),
        operations(r),
        secrets(r)
      )(r.flat)
  }

  /** Every component, in the order of the table above. */
  val values: Vector[Component[_]] =
    Vector[Component[_]](
      Application,
      Hadoop,
      EntityResolution,
      SparkAnalytics,
      Storage,
      Rag,
      Services
    )

  def fromWire(wire: String): Option[Component[_]] = values.find(_.wire == wire)
}
