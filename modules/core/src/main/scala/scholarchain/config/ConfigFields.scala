package scholarchain.config

import com.typesafe.config.{ConfigObject, ConfigValue, ConfigValueType}

import scholarchain.domain.Text

// The schema of scholarchain-config-v1 as data, in one place: every configuration path, its
// strict parser, its environment variable names and its presence rule. The loader, the
// environment table, the unknown-key check and the published reference are all derived from this
// one list, so none can drift from another.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** A value as one layer holds it: a scalar text, a list, or an object. */
private[config] sealed abstract class Raw

private[config] object Raw {
  final case class Scalar(text: String) extends Raw
  final case class Items(values: Vector[ConfigValue]) extends Raw
  final case class Fields(entries: Vector[(String, ConfigValue)]) extends Raw

  private def iterate[A](it: java.util.Iterator[A]): Vector[A] = {
    val b = Vector.newBuilder[A]
    while (it.hasNext) b += it.next()
    b.result()
  }

  /** A number as written in the file (`9101.0` stays `9101.0`), not as the library normalized it,
    * so that every field judges the same text whichever layer supplied it.
    */
  private def numberText(v: ConfigValue): String = v.atKey("n").getString("n")

  /** The scalar text of a value, when it is a string, number or boolean. */
  def scalarText(v: ConfigValue): Option[String] =
    v.valueType match {
      case ConfigValueType.STRING  => Some(v.unwrapped().asInstanceOf[String])
      case ConfigValueType.NUMBER  => Some(numberText(v))
      case ConfigValueType.BOOLEAN => Some(v.unwrapped().toString)
      case _                       => None
    }

  /** The sorted keys and values of an object. */
  def entriesOf(o: ConfigObject): Vector[(String, ConfigValue)] =
    iterate(o.keySet().iterator()).sorted.map(k => k -> o.get(k))

  /** The value as a layer sees it. `None` means absent: a missing key, an explicit null, or a blank
    * string. This is the lenient view used for the version gate, for structured sub-values and for
    * the defaults resource. For an interpreted field of the FILE layer a blank string is not absent
    * but an error, see [[ConfigFields.layerValue]].
    */
  def of(v: ConfigValue): Option[Raw] =
    if (v == null) None
    else
      v.valueType match {
        case ConfigValueType.NULL   => None
        case ConfigValueType.STRING =>
          val s = v.unwrapped().asInstanceOf[String]
          if (Text.isBlank(s)) None else Some(Scalar(s))
        case ConfigValueType.NUMBER  => Some(Scalar(numberText(v)))
        case ConfigValueType.BOOLEAN => Some(Scalar(v.unwrapped().toString))
        case ConfigValueType.LIST    =>
          val list = v.asInstanceOf[com.typesafe.config.ConfigList]
          Some(Items(iterate(list.iterator())))
        case ConfigValueType.OBJECT => Some(Fields(entriesOf(v.asInstanceOf[ConfigObject])))
      }
}

/** What one layer holds for one interpreted field. */
private[config] sealed abstract class LayerValue

private[config] object LayerValue {

  /** The key is missing, or is an explicit HOCON `null`. HOCON reads `null` as unset. */
  case object Absent extends LayerValue

  /** The key is an empty or whitespace-only string. For an interpreted field of the file this is an
    * error, never an absent value.
    */
  case object Blank extends LayerValue

  final case class Present(raw: Raw) extends LayerValue
}

/** Whether a field must be supplied. */
private[config] sealed abstract class Presence(val label: String)

private[config] object Presence {

  /** No default exists. Absent or blank in every layer stops startup. */
  case object Required extends Presence("required")

  /** A documented safe default exists in the defaults resource. */
  case object Defaulted extends Presence("default")

  /** Absence is a valid state. */
  case object Optional extends Presence("optional")
}

/** One configuration field. `parser` returns problems as (suffix, message) pairs, where the suffix
  * extends the path for a problem inside a list or object. `envVars` lists the primary variable
  * first, then spec-named aliases.
  */
private[config] final class FieldSpec[A](
    val path: String,
    val valueType: String,
    val envVars: Vector[String],
    val presence: Presence,
    val description: String,
    val parser: Raw => Either[Vector[(String, String)], A],
    val render: A => String,
    val extract: ScholarChainConfig => A,
    val absentValue: Option[A]
) {

  /** The canonical text of a resolved value of this field. */
  def renderValue(v: Any): String = render(v.asInstanceOf[A])
}

private[config] object ConfigFields {
  private type P[A] = Either[Vector[(String, String)], A]

  private def scalar[A](f: String => Either[String, A]): Raw => P[A] = {
    case Raw.Scalar(t) => f(t).left.map(m => Vector(("", m)))
    case _             => Left(Vector(("", "must be a single value, not a list or an object")))
  }

  private def ranged(lo: Int, hi: Int): Raw => P[Int] = scalar(s => Strict.int(s, lo, hi))

  private def plain(s: String): String = s
  private def intText(i: Int): String = Integer.toString(i)
  private def doubleText(d: Double): String = java.lang.Double.toString(d)

  private def required[A](
      path: String,
      valueType: String,
      envVars: Vector[String],
      description: String,
      parser: Raw => P[A],
      render: A => String,
      extract: ScholarChainConfig => A
  ): FieldSpec[A] =
    new FieldSpec[A](
      path,
      valueType,
      envVars,
      Presence.Required,
      description,
      parser,
      render,
      extract,
      None
    )

  private def defaulted[A](
      path: String,
      valueType: String,
      envVars: Vector[String],
      description: String,
      parser: Raw => P[A],
      render: A => String,
      extract: ScholarChainConfig => A
  ): FieldSpec[A] =
    new FieldSpec[A](
      path,
      valueType,
      envVars,
      Presence.Defaulted,
      description,
      parser,
      render,
      extract,
      None
    )

  private def text(f: String => Either[String, String]): Raw => P[String] = scalar(f)

  private def p(name: String): Vector[String] = Vector("SCHOLARCHAIN_" + name)
  private def pa(name: String, alias: String): Vector[String] =
    Vector("SCHOLARCHAIN_" + name, alias)

  // ---- application ----------------------------------------------------------------------------

  val environment: FieldSpec[String] = required(
    "application.environment",
    "label",
    p("ENVIRONMENT"),
    "Deployment label such as a development or production name. Letters, digits, '.', '_', '-'.",
    text(Strict.label),
    plain,
    _.application.environment
  )
  val region: FieldSpec[String] = required(
    "application.region",
    "region name",
    p("AWS_REGION"),
    "AWS Region of the storage and data services. Never defaulted: it is account-specific.",
    text(Strict.region),
    plain,
    _.application.region
  )
  val logLevel: FieldSpec[LogLevel] = defaulted(
    "application.logLevel",
    "ERROR|WARN|INFO|DEBUG|TRACE",
    p("LOG_LEVEL"),
    "Log level.",
    scalar(Strict.logLevel),
    (l: LogLevel) => l.wire,
    _.application.logLevel
  )

  // ---- storage --------------------------------------------------------------------------------

  val rawBucket: FieldSpec[String] = required(
    "storage.rawBucket",
    "bucket name",
    pa("RAW_BUCKET", "RAW_BUCKET"),
    "S3 bucket for raw source snapshots.",
    text(Strict.bucket),
    plain,
    _.storage.rawBucket
  )
  val curatedBucket: FieldSpec[String] = required(
    "storage.curatedBucket",
    "bucket name",
    pa("CURATED_BUCKET", "CURATED_BUCKET"),
    "S3 bucket for curated, validated records.",
    text(Strict.bucket),
    plain,
    _.storage.curatedBucket
  )
  val graphBucket: FieldSpec[String] = required(
    "storage.graphBucket",
    "bucket name",
    pa("GRAPH_BUCKET", "GRAPH_BUCKET"),
    "S3 bucket for graph outputs.",
    text(Strict.bucket),
    plain,
    _.storage.graphBucket
  )
  val ragBucket: FieldSpec[String] = required(
    "storage.ragBucket",
    "bucket name",
    pa("RAG_BUCKET", "RAG_BUCKET"),
    "S3 bucket for retrieval documents and evidence artifacts.",
    text(Strict.bucket),
    plain,
    _.storage.ragBucket
  )
  val researcherMetricsTable: FieldSpec[String] = required(
    "storage.dynamodb.researcherMetricsTable",
    "table name",
    p("DYNAMODB_RESEARCHER_METRICS_TABLE"),
    "DynamoDB table of researcher metrics.",
    text(Strict.table),
    plain,
    _.storage.dynamoDb.researcherMetricsTable
  )
  val coauthorEdgeTable: FieldSpec[String] = required(
    "storage.dynamodb.coauthorEdgeTable",
    "table name",
    p("DYNAMODB_COAUTHOR_EDGE_TABLE"),
    "DynamoDB table of coauthor edges.",
    text(Strict.table),
    plain,
    _.storage.dynamoDb.coauthorEdgeTable
  )
  val evidenceTable: FieldSpec[String] = required(
    "storage.dynamodb.evidenceTable",
    "table name",
    p("DYNAMODB_EVIDENCE_TABLE"),
    "DynamoDB table of evidence items.",
    text(Strict.table),
    plain,
    _.storage.dynamoDb.evidenceTable
  )

  // ---- Neptune --------------------------------------------------------------------------------

  val neptuneEndpoint: FieldSpec[String] = required(
    "neptune.endpoint",
    "host name",
    pa("NEPTUNE_ENDPOINT", "NEPTUNE_ENDPOINT"),
    "Neptune cluster endpoint as a bare host name, with no scheme, port or path.",
    text(Strict.host),
    plain,
    _.neptune.endpoint
  )
  val neptunePort: FieldSpec[Int] = required(
    "neptune.port",
    "integer 1..65535",
    p("NEPTUNE_PORT"),
    "Neptune port. Cluster-specific, so never defaulted.",
    ranged(1, 65535),
    intText,
    _.neptune.port
  )
  val neptuneIamAuth: FieldSpec[Boolean] = defaulted(
    "neptune.iamAuthEnabled",
    "true|false",
    p("NEPTUNE_IAM_AUTH"),
    "Whether requests are signed with IAM. The safe default is true: turning it off is explicit.",
    scalar(Strict.bool),
    (b: Boolean) => b.toString,
    _.neptune.iamAuthEnabled
  )
  val neptuneQueryTimeoutMs: FieldSpec[Int] = defaulted(
    "neptune.queryTimeoutMs",
    "integer 1.." + ConfigBounds.MaxTimeoutMs,
    p("NEPTUNE_QUERY_TIMEOUT_MS"),
    "Neptune query timeout in milliseconds.",
    ranged(1, ConfigBounds.MaxTimeoutMs),
    intText,
    _.neptune.queryTimeoutMs
  )

  // ---- S3 Vectors -----------------------------------------------------------------------------

  val vectorBucket: FieldSpec[String] = required(
    "s3Vectors.vectorBucket",
    "vector bucket name",
    pa("VECTOR_BUCKET", "VECTOR_BUCKET"),
    "S3 Vectors vector bucket name: 3-63 lowercase letters, digits and hyphens, no dots.",
    text(Strict.vectorBucket),
    plain,
    _.s3Vectors.vectorBucket
  )
  val indexResearchers: FieldSpec[String] = required(
    "s3Vectors.indexes.researchers",
    "index name",
    p("VECTOR_INDEX_RESEARCHERS"),
    "S3 Vectors index of researcher profiles.",
    text(Strict.index),
    plain,
    _.s3Vectors.indexes.researchers
  )
  val indexCommunities: FieldSpec[String] = required(
    "s3Vectors.indexes.communities",
    "index name",
    p("VECTOR_INDEX_COMMUNITIES"),
    "S3 Vectors index of collaboration communities.",
    text(Strict.index),
    plain,
    _.s3Vectors.indexes.communities
  )
  val indexAbstracts: FieldSpec[String] = required(
    "s3Vectors.indexes.abstracts",
    "index name",
    p("VECTOR_INDEX_ABSTRACTS"),
    "S3 Vectors index of paper abstracts.",
    text(Strict.index),
    plain,
    _.s3Vectors.indexes.abstracts
  )
  val indexPaths: FieldSpec[String] = required(
    "s3Vectors.indexes.paths",
    "index name",
    p("VECTOR_INDEX_PATHS"),
    "S3 Vectors index of collaboration paths.",
    text(Strict.index),
    plain,
    _.s3Vectors.indexes.paths
  )
  val indexTopicInstitutions: FieldSpec[String] = required(
    "s3Vectors.indexes.topicInstitutions",
    "index name",
    p("VECTOR_INDEX_TOPIC_INSTITUTIONS"),
    "S3 Vectors index of topic and institution summaries.",
    text(Strict.index),
    plain,
    _.s3Vectors.indexes.topicInstitutions
  )

  // ---- service --------------------------------------------------------------------------------

  val publicBaseUrl: FieldSpec[String] = required(
    "service.publicBaseUrl",
    "http(s) URL",
    p("SERVICE_PUBLIC_BASE_URL"),
    "Base URL clients use for the REST service. No user information, query or fragment.",
    text(Strict.baseUrl),
    plain,
    _.service.publicBaseUrl
  )
  val bindPort: FieldSpec[Int] = required(
    "service.bindPort",
    "integer 1..65535",
    p("SERVICE_BIND_PORT"),
    "Port the REST service binds.",
    ranged(1, 65535),
    intText,
    _.service.bindPort
  )
  val pageSize: FieldSpec[Int] = defaulted(
    "service.pageSize",
    "integer 1.." + ConfigBounds.MaxPageSize,
    p("SERVICE_PAGE_SIZE"),
    "Default page size of list responses.",
    ranged(1, ConfigBounds.MaxPageSize),
    intText,
    _.service.pageSize
  )

  // ---- models ---------------------------------------------------------------------------------

  val modelRegion: FieldSpec[String] = required(
    "models.region",
    "region name",
    p("MODEL_REGION"),
    "Region the model runtime is called in. It may differ from application.region.",
    text(Strict.region),
    plain,
    _.models.region
  )
  val embeddingModelId: FieldSpec[String] = required(
    "models.embeddingModelId",
    "model identifier",
    pa("EMBEDDING_MODEL_ID", "EMBEDDING_MODEL_ID"),
    "Embedding model identifier. An identifier only, never a credential.",
    text(Strict.modelId),
    plain,
    _.models.embeddingModelId
  )
  val synthesisModelId: FieldSpec[String] = required(
    "models.synthesisModelId",
    "model identifier",
    pa("SYNTHESIS_MODEL_ID", "SYNTHESIS_MODEL_ID"),
    "Answer-synthesis (generation) model identifier.",
    text(Strict.modelId),
    plain,
    _.models.synthesisModelId
  )
  val verificationModelId: FieldSpec[String] = required(
    "models.verificationModelId",
    "model identifier",
    pa("VERIFICATION_MODEL_ID", "VERIFICATION_MODEL_ID"),
    "Claim-verification model identifier.",
    text(Strict.modelId),
    plain,
    _.models.verificationModelId
  )

  // ---- matching policy ------------------------------------------------------------------------

  val matchingPolicyVersion: FieldSpec[String] = required(
    "matching.policyVersion",
    "label",
    p("MATCHING_POLICY_VERSION"),
    "Entity-matching policy version cited by decisions and edges. Never defaulted.",
    text(Strict.label),
    plain,
    _.matching.policyVersion
  )
  val acceptThreshold: FieldSpec[Double] = required(
    "matching.acceptThreshold",
    "decimal in [0,1]",
    p("MATCHING_ACCEPT_THRESHOLD"),
    "Score at or above which a match is accepted. Evaluated policy value.",
    scalar(Strict.unit),
    doubleText,
    _.matching.acceptThreshold
  )
  val rejectThreshold: FieldSpec[Double] = required(
    "matching.rejectThreshold",
    "decimal in [0,1]",
    p("MATCHING_REJECT_THRESHOLD"),
    "Score below which a match is rejected. Must not exceed acceptThreshold.",
    scalar(Strict.unit),
    doubleText,
    _.matching.rejectThreshold
  )
  val llmBandMin: FieldSpec[Double] = required(
    "matching.llmBandMin",
    "decimal in [0,1]",
    p("MATCHING_LLM_BAND_MIN"),
    "Lower edge of the score band sent to model review. Must not exceed llmBandMax.",
    scalar(Strict.unit),
    doubleText,
    _.matching.llmBandMin
  )
  val llmBandMax: FieldSpec[Double] = required(
    "matching.llmBandMax",
    "decimal in [0,1]",
    p("MATCHING_LLM_BAND_MAX"),
    "Upper edge of the score band sent to model review.",
    scalar(Strict.unit),
    doubleText,
    _.matching.llmBandMax
  )
  val blockingMaxBlockSize: FieldSpec[Int] = required(
    "matching.blockingMaxBlockSize",
    "integer 1.." + ConfigBounds.MaxBlockSize,
    p("MATCHING_BLOCKING_MAX_BLOCK_SIZE"),
    "Largest blocking group compared pairwise.",
    ranged(1, ConfigBounds.MaxBlockSize),
    intText,
    _.matching.blockingMaxBlockSize
  )
  val blockingMaxCandidates: FieldSpec[Int] = required(
    "matching.blockingMaxCandidatesPerMention",
    "integer 1.." + ConfigBounds.MaxCandidatesPerMention,
    p("MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION"),
    "Most candidates one author mention may take part in. A mention above it is an explicit, reported outcome; candidates are never dropped to fit.",
    ranged(1, ConfigBounds.MaxCandidatesPerMention),
    intText,
    _.matching.blockingMaxCandidatesPerMention
  )
  val blockingMaxContextKeys: FieldSpec[Int] = required(
    "matching.blockingMaxContextKeysPerMention",
    "integer 1.." + ConfigBounds.MaxContextKeysPerMention,
    p("MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"),
    "Most coauthor-context blocking keys one author mention may produce. A mention above it gets none of them, as an explicit, reported outcome.",
    ranged(1, ConfigBounds.MaxContextKeysPerMention),
    intText,
    _.matching.blockingMaxContextKeysPerMention
  )

  // ---- retrieval ------------------------------------------------------------------------------

  val graphLimit: FieldSpec[Int] = required(
    "retrieval.graphLimit",
    "integer 1.." + ConfigBounds.MaxRetrievalLimit,
    p("RETRIEVAL_GRAPH_LIMIT"),
    "Most graph results retrieved per query. Evaluated budget.",
    ranged(1, ConfigBounds.MaxRetrievalLimit),
    intText,
    _.retrieval.graphLimit
  )
  val vectorLimit: FieldSpec[Int] = required(
    "retrieval.vectorLimit",
    "integer 1.." + ConfigBounds.MaxRetrievalLimit,
    p("RETRIEVAL_VECTOR_LIMIT"),
    "Most vector results retrieved per query. Evaluated budget.",
    ranged(1, ConfigBounds.MaxRetrievalLimit),
    intText,
    _.retrieval.vectorLimit
  )
  val contextTokenBudget: FieldSpec[Int] = required(
    "retrieval.contextTokenBudget",
    "integer 1.." + ConfigBounds.MaxContextTokenBudget,
    p("RETRIEVAL_CONTEXT_TOKEN_BUDGET"),
    "Model-context budget, in model tokens, for assembled evidence. Evaluated budget.",
    ranged(1, ConfigBounds.MaxContextTokenBudget),
    intText,
    _.retrieval.contextTokenBudget
  )
  val fusionPolicyVersion: FieldSpec[String] = required(
    "retrieval.fusionPolicyVersion",
    "label",
    p("RETRIEVAL_FUSION_POLICY_VERSION"),
    "Retrieval-fusion policy version. Never defaulted.",
    text(Strict.label),
    plain,
    _.retrieval.fusionPolicyVersion
  )

  // ---- graph ----------------------------------------------------------------------------------

  private def windowsFromItems(items: Vector[ConfigValue]): P[Vector[GraphWindow]] = {
    val keys = Vector("label", "startYear", "endYear")
    val perItem: Vector[Either[Vector[String], GraphWindow]] = items.zipWithIndex.map {
      case (item, i) =>
        val at = "[" + i + "]"
        item match {
          case o: ConfigObject =>
            val entries = Raw.entriesOf(o).toMap
            val unknown = entries.keys.toVector.filterNot(keys.contains).sorted
            val missing =
              keys.filter(k => !entries.get(k).flatMap(Raw.scalarText).exists(!Text.isBlank(_)))
            if (unknown.nonEmpty)
              Left(Vector(at + " has an unknown key"))
            else if (missing.nonEmpty)
              Left(missing.map(k => at + "." + k + " is missing or blank"))
            else {
              def t(k: String): String = entries.get(k).flatMap(Raw.scalarText).getOrElse("")
              Strict.window(at, t("label"), t("startYear"), t("endYear")).left.map(Vector(_))
            }
          case _ => Left(Vector(at + " must be an object with label, startYear and endYear"))
        }
    }
    Strict
      .collect(perItem)
      .flatMap(Strict.windowSet)
      .left
      .map(_.map(m => ("", m)))
  }

  val windows: FieldSpec[Vector[GraphWindow]] = required[Vector[GraphWindow]](
    "graph.windows",
    "list of {label,startYear,endYear}, or text label=start-end,...",
    p("GRAPH_WINDOWS"),
    "Named inclusive year windows of the temporal graph, start <= end. In the environment, " +
      "label=startYear-endYear entries separated by commas.",
    {
      case Raw.Scalar(t) =>
        Strict.windowsText(t).flatMap(Strict.windowSet).left.map(_.map(m => ("", m)))
      case Raw.Items(vs) => windowsFromItems(vs)
      case Raw.Fields(_) => Left(Vector(("", "must be a list of windows, not an object")))
    },
    (ws: Vector[GraphWindow]) =>
      ws.map(w => w.label + "=" + w.startYear + "-" + w.endYear).mkString(","),
    _.graph.windows
  )
  val representativeWorkCap: FieldSpec[Int] = required(
    "graph.representativeWorkCap",
    "integer 1.." + ConfigBounds.MaxRepresentativeWorks,
    p("GRAPH_REPRESENTATIVE_WORK_CAP"),
    "Most representative works kept on one coauthor edge.",
    ranged(1, ConfigBounds.MaxRepresentativeWorks),
    intText,
    _.graph.representativeWorkCap
  )

  // ---- bridge ---------------------------------------------------------------------------------

  val bridgeMeasure: FieldSpec[String] = required(
    "bridge.measure",
    "label",
    p("BRIDGE_MEASURE"),
    "Name of the bridge measure recorded with researcher metrics. Never defaulted.",
    text(Strict.label),
    plain,
    _.bridge.measure
  )
  val bridgeParameters: FieldSpec[Vector[BridgeParameter]] = required[Vector[BridgeParameter]](
    "bridge.parameters",
    "object of name: number, or text name=number,...",
    p("BRIDGE_PARAMETERS"),
    "Numeric parameters of the bridge measure. An empty object `{}` is allowed in a file. In " +
      "the environment, name=number entries separated by commas.",
    {
      case Raw.Scalar(t) =>
        Strict.parametersText(t).flatMap(Strict.parameterSet).left.map(_.map(m => ("", m)))
      case Raw.Fields(entries) =>
        val perEntry: Vector[Either[Vector[String], BridgeParameter]] =
          entries.zipWithIndex.map { case ((name, value), i) =>
            Raw.scalarText(value) match {
              case Some(t) => Strict.parameter("[" + i + "]", name, t).left.map(Vector(_))
              case None    => Left(Vector("[" + i + "].value must be a number"))
            }
          }
        Strict.collect(perEntry).flatMap(Strict.parameterSet).left.map(_.map(m => ("", m)))
      case Raw.Items(_) => Left(Vector(("", "must be an object of numbers, not a list")))
    },
    (ps: Vector[BridgeParameter]) =>
      ps.map(q => q.name + "=" + java.lang.Double.toString(q.value)).mkString(","),
    _.bridge.parameters
  )

  // ---- operations -----------------------------------------------------------------------------

  val synchronousDeadlineMs: FieldSpec[Int] = defaulted(
    "operations.synchronousDeadlineMs",
    "integer 1.." + ConfigBounds.MaxTimeoutMs,
    p("OPERATIONS_SYNCHRONOUS_DEADLINE_MS"),
    "Deadline of a synchronous request, in milliseconds.",
    ranged(1, ConfigBounds.MaxTimeoutMs),
    intText,
    _.operations.synchronousDeadlineMs
  )
  val maxWorkflowRetries: FieldSpec[Int] = defaulted(
    "operations.maxWorkflowRetries",
    "integer 0.." + ConfigBounds.MaxRetries,
    p("OPERATIONS_MAX_WORKFLOW_RETRIES"),
    "Retries of a failed workflow step.",
    ranged(0, ConfigBounds.MaxRetries),
    intText,
    _.operations.maxWorkflowRetries
  )
  val maxConcurrentLlmCalls: FieldSpec[Int] = defaulted(
    "operations.maxConcurrentLlmCalls",
    "integer 1.." + ConfigBounds.MaxConcurrentLlmCalls,
    p("OPERATIONS_MAX_CONCURRENT_LLM_CALLS"),
    "Most model calls in flight at once.",
    ranged(1, ConfigBounds.MaxConcurrentLlmCalls),
    intText,
    _.operations.maxConcurrentLlmCalls
  )

  // ---- secrets (names only) -------------------------------------------------------------------

  val serviceAuthSecretName: FieldSpec[Option[String]] = new FieldSpec[Option[String]](
    "secrets.serviceAuthSecretName",
    "secret name or ARN",
    p("SERVICE_AUTH_SECRET_NAME"),
    Presence.Optional,
    "Name or ARN of the Secrets Manager secret that holds the service credential. The NAME only: " +
      "the value is fetched from Secrets Manager at run time and never enters configuration.",
    scalar(s => Strict.secretName(s).map(Some(_))),
    (o: Option[String]) => o.getOrElse(""),
    _.secrets.serviceAuthSecretName,
    Some(None)
  )

  /** Every field, in schema order. */
  val all: Vector[FieldSpec[_]] = Vector[FieldSpec[_]](
    environment,
    region,
    logLevel,
    rawBucket,
    curatedBucket,
    graphBucket,
    ragBucket,
    researcherMetricsTable,
    coauthorEdgeTable,
    evidenceTable,
    neptuneEndpoint,
    neptunePort,
    neptuneIamAuth,
    neptuneQueryTimeoutMs,
    vectorBucket,
    indexResearchers,
    indexCommunities,
    indexAbstracts,
    indexPaths,
    indexTopicInstitutions,
    publicBaseUrl,
    bindPort,
    pageSize,
    modelRegion,
    embeddingModelId,
    synthesisModelId,
    verificationModelId,
    matchingPolicyVersion,
    acceptThreshold,
    rejectThreshold,
    llmBandMin,
    llmBandMax,
    blockingMaxBlockSize,
    blockingMaxCandidates,
    blockingMaxContextKeys,
    graphLimit,
    vectorLimit,
    contextTokenBudget,
    fusionPolicyVersion,
    windows,
    representativeWorkCap,
    bridgeMeasure,
    bridgeParameters,
    synchronousDeadlineMs,
    maxWorkflowRetries,
    maxConcurrentLlmCalls,
    serviceAuthSecretName
  )

  def renderOf[A](f: FieldSpec[A], cfg: ScholarChainConfig): String = f.render(f.extract(cfg))

  /** Paths whose value is an object or list that the schema does not enumerate key by key. */
  val openObjectPaths: Set[String] = Set(bridgeParameters.path)

  /** Paths of fields that accept a list of objects. */
  val listPaths: Set[String] = Set(windows.path)

  /** The only top-level key that is not a field of [[all]]. */
  val versionKey: String = "configVersion"

  /** Every proper prefix of a field path: the objects that must exist as objects. */
  val intermediatePaths: Set[String] =
    all.flatMap { f =>
      val parts = f.path.split("\\.").toVector
      (1 until parts.size).map(n => parts.take(n).mkString("."))
    }.toSet

  val knownLeafPaths: Set[String] = all.map(_.path).toSet + versionKey

  /** What `root` holds at a schema path, found one segment at a time through the object structure
    * (never by matching a flattened dotted text against literal keys). A blank string is
    * [[LayerValue.Blank]], an explicit null or a missing key is [[LayerValue.Absent]].
    */
  def layerValue(root: ConfigObject, path: String): LayerValue =
    Hocon.lookup(root, path) match {
      case None                                           => LayerValue.Absent
      case Some(v) if v.valueType == ConfigValueType.NULL => LayerValue.Absent
      case Some(v) if v.valueType == ConfigValueType.STRING && Raw.of(v).isEmpty =>
        LayerValue.Blank
      case Some(v) =>
        Raw.of(v) match {
          case Some(raw) => LayerValue.Present(raw)
          case None      => LayerValue.Absent
        }
    }
}

/** One row of the environment table: a variable name and the configuration path it overrides. */
final case class EnvRow(envVar: String, path: String, isAlias: Boolean)

/** The explicit table that maps environment variable names to configuration paths. It is the only
  * way the environment reaches configuration. Every `SCHOLARCHAIN_`-prefixed name that is not a row
  * is reported as unknown; a name without that prefix is ignored. Rows with `isAlias` are the
  * unprefixed names the assignment's configuration section shows (for example `RAW_BUCKET`).
  */
object EnvironmentTable {
  val prefix: String = "SCHOLARCHAIN_"

  val rows: Vector[EnvRow] =
    ConfigFields.all.flatMap { f =>
      f.envVars.zipWithIndex.map { case (name, i) =>
        EnvRow(name, f.path, i > 0 || !name.startsWith(prefix))
      }
    }

  val names: Set[String] = rows.map(_.envVar).toSet
}

/** One line of the published configuration reference. */
final case class FieldDoc(
    path: String,
    valueType: String,
    presence: String,
    envVars: Vector[String],
    description: String
)

object ConfigReference {
  val fields: Vector[FieldDoc] =
    ConfigFields.all.map(f =>
      FieldDoc(f.path, f.valueType, f.presence.label, f.envVars, f.description)
    )
}
