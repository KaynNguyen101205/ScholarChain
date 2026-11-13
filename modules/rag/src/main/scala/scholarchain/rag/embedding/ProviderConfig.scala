package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// Loader, validator and selector for the credential-free provider configuration example
// embedding/provider-config.example.conf, documented in prompts/embedding/provider-config-v1.md.
// Nothing here opens a network connection, reads the environment or constructs a real provider:
// selecting `bedrock` or `voyage` is always refused in this slice, with the reasons listed.

import java.io.File
import java.net.URL
import java.nio.charset.StandardCharsets

import scala.jdk.CollectionConverters._

import com.typesafe.config.{
  Config,
  ConfigException,
  ConfigFactory,
  ConfigIncludeContext,
  ConfigIncluder,
  ConfigIncluderClasspath,
  ConfigIncluderFile,
  ConfigIncluderURL,
  ConfigObject,
  ConfigParseOptions,
  ConfigSyntax,
  ConfigUtil,
  ConfigValueType
}

import scholarchain.config.SecretHeuristics
import scholarchain.storage.embedding.{
  DistanceMetric,
  EmbeddingFingerprint,
  LogicalIndex,
  VectorDataType
}

/** One logical index of one provider entry. `fingerprint` is defined only for an executable fake
  * entry; a placeholder entry lists its placeholder fields.
  */
final case class ProviderIndexEntry(
    logicalIndex: LogicalIndex,
    values: Vector[(String, String)],
    fingerprint: Option[EmbeddingFingerprint],
    placeholderFields: Vector[String]
)

/** One provider entry of the example. */
final case class ProviderEntry(
    name: String,
    role: String,
    status: String,
    executable: Boolean,
    indexes: Vector[ProviderIndexEntry],
    placeholderPaths: Vector[String]
)

/** The validated example. */
final case class ProviderConfigSet(
    defaultProvider: String,
    executionEnabled: Boolean,
    quotaStatus: String,
    budgetCeilingUsd: Int,
    budgetNote: String,
    providers: Vector[ProviderEntry]
) {
  def provider(name: String): Option[ProviderEntry] = providers.find(_.name == name)
}

/** A successful selection: the fake provider, with one fingerprint per logical index. */
final case class FakeProviderSelection(
    configurationName: String,
    fingerprints: Vector[(LogicalIndex, EmbeddingFingerprint)]
)

/** A refused selection. No network access or provider construction happened. */
final case class ProviderRefusal(provider: String, reasons: Vector[String]) {
  def code: String = "provider-refused"
  override def toString: String = code + ": " + provider + ": " + reasons.mkString("; ")
}

object ProviderConfig {

  val SchemaVersion: String = "p8l1-provider-config-v1"
  val ResourcePath: String = "/embedding/provider-config.example.conf"
  val Fake: String = "fake"
  val Bedrock: String = "bedrock"
  val Voyage: String = "voyage"
  val KnownProviders: Vector[String] = Vector(Fake, Bedrock, Voyage)
  val BudgetCeilingUsd: Int = 25
  val QuotaStatuses: Vector[String] = Vector("UNVERIFIED", "VERIFIED")
  val PendingFingerprint: String = "PENDING-APPROVED-CONFIGURATION"

  private val IndexKeys = Vector(
    "modelId",
    "modelVersion",
    "dimension",
    "distanceMetric",
    "normalization",
    "inputType",
    "dataType",
    "fingerprintId"
  )

  private val ProviderKeys = Vector("role", "status", "executable", "indexes")
  private val OptionalProviderKeys = Vector(
    "algorithm",
    "configuration",
    "note",
    "region",
    "authentication",
    "fallbackFor",
    "fallbackReason",
    "apiKeySecretName",
    "endpoint"
  )

  /** True for a non-executable placeholder value. */
  def isPlaceholder(v: String): Boolean =
    v.startsWith("PLACEHOLDER") || v == PendingFingerprint

  /** The bundled example text. */
  def exampleText(): Either[String, String] =
    Option(getClass.getResourceAsStream(ResourcePath)) match {
      case None     => Left("provider configuration example " + ResourcePath + " is missing")
      case Some(in) =>
        try Right(new String(in.readAllBytes(), StandardCharsets.UTF_8))
        finally in.close()
    }

  def loadExample(): Either[Vector[String], ProviderConfigSet] =
    exampleText().left.map(Vector(_)).flatMap(parse)

  /** Rejects every include form, so parsing never reads a file or fetches a URL. */
  private object RejectingIncluder
      extends ConfigIncluder
      with ConfigIncluderFile
      with ConfigIncluderURL
      with ConfigIncluderClasspath {
    private def refuse = throw new ConfigException.Generic("include directives are not allowed")
    override def withFallback(fallback: ConfigIncluder): ConfigIncluder = this
    override def include(context: ConfigIncludeContext, what: String): ConfigObject = refuse
    override def includeFile(context: ConfigIncludeContext, what: File): ConfigObject = refuse
    override def includeURL(context: ConfigIncludeContext, what: URL): ConfigObject = refuse
    override def includeResources(context: ConfigIncludeContext, what: String): ConfigObject =
      refuse
  }

  private def options: ConfigParseOptions =
    ConfigParseOptions
      .defaults()
      .setSyntax(ConfigSyntax.CONF)
      .setAllowMissing(false)
      .setIncluder(RejectingIncluder)
      .setOriginDescription("provider-config")

  /** Parses and validates configuration text. Substitutions and includes are refused. */
  def parse(text: String): Either[Vector[String], ProviderConfigSet] =
    (try Right(ConfigFactory.parseString(text, options))
    catch {
      case e: ConfigException =>
        val msg = String.valueOf(e.getMessage)
        if (msg.contains("include directives are not allowed"))
          Left(Vector("include directives are not allowed"))
        else Left(Vector("provider configuration is not valid HOCON"))
    }).flatMap { c =>
      if (!c.isResolved) Left(Vector("substitutions are not allowed"))
      else validate(c)
    }

  private def validate(root: Config): Either[Vector[String], ProviderConfigSet] = {
    val out = Vector.newBuilder[String]
    secretProblems(root).foreach(out += _)
    val rootKeys = root.root().keySet().asScala.toVector.sorted
    if (rootKeys != Vector("embedding")) out += "the root must hold only `embedding`"
    if (!root.hasPath("embedding")) Left(out.result() :+ "embedding is missing")
    else
      try {
        val e = root.getConfig("embedding")
        val keys = e.root().keySet().asScala.toVector.sorted
        val allowed = Vector(
          "schemaVersion",
          "label",
          "defaultProvider",
          "executionEnabled",
          "quotaStatus",
          "renderPolicyVersion",
          "chunkPolicyVersion",
          "budget",
          "providers"
        )
        keys.filterNot(allowed.contains).foreach(k => out += "embedding." + k + " is unknown")
        if (e.getString("schemaVersion") != SchemaVersion)
          out += "embedding.schemaVersion must be " + SchemaVersion
        e.getString("label")
        if (e.getString("renderPolicyVersion") != RenderV1.Version)
          out += "embedding.renderPolicyVersion must be " + RenderV1.Version
        if (e.getString("chunkPolicyVersion") != ChunkV1.Version)
          out += "embedding.chunkPolicyVersion must be " + ChunkV1.Version
        val default = e.getString("defaultProvider")
        if (default != Fake)
          out += "embedding.defaultProvider must be fake in local preparation, got " + default
        val executionEnabled = e.getBoolean("executionEnabled")
        val quota = e.getString("quotaStatus")
        if (!QuotaStatuses.contains(quota))
          out += "embedding.quotaStatus must be one of " + QuotaStatuses.mkString(", ")
        val budget = e.getConfig("budget")
        val ceiling = budget.getInt("combinedCeilingUsd")
        if (ceiling != BudgetCeilingUsd)
          out += "embedding.budget.combinedCeilingUsd must be " + BudgetCeilingUsd
        val note = budget.getString("note")
        if (!note.contains("authorization"))
          out += "embedding.budget.note must state that calls need separate authorization"
        budget.getString("scope")
        val providersObj = e.getObject("providers")
        val names = providersObj.keySet().asScala.toVector.sorted
        names
          .filterNot(KnownProviders.contains)
          .foreach(n => out += "provider " + n + " is unknown")
        if (!names.contains(Fake)) out += "provider fake is missing"
        val entries = KnownProviders.filter(names.contains).map { n =>
          provider(n, e.getConfig("providers").getConfig(ConfigUtil.quoteString(n)), out)
        }
        val problems = out.result()
        if (problems.nonEmpty) Left(problems)
        else Right(ProviderConfigSet(default, executionEnabled, quota, ceiling, note, entries))
      } catch {
        case x: ConfigException =>
          Left(out.result() :+ ("invalid configuration: " + pathOf(x)))
      }
  }

  private def pathOf(e: ConfigException): String = e match {
    case _: ConfigException.Missing   => "a required path (missing)"
    case _: ConfigException.WrongType => "a field of the wrong type"
    case _                            => "an unreadable field"
  }

  private def provider(
      name: String,
      c: Config,
      out: scala.collection.mutable.Builder[String, Vector[String]]
  ): ProviderEntry = {
    val keys = c.root().keySet().asScala.toVector.sorted
    ProviderKeys.filterNot(keys.contains).foreach(k => out += name + "." + k + " is missing")
    keys
      .filterNot(k => ProviderKeys.contains(k) || OptionalProviderKeys.contains(k))
      .foreach(k => out += name + "." + k + " is unknown")
    val executable = c.getBoolean("executable")
    val indexesObj = c.getObject("indexes")
    val indexNames = indexesObj.keySet().asScala.toVector.sorted
    if (indexNames != LogicalIndex.all.map(_.name).sorted)
      out += name + ".indexes must name exactly the five logical indexes"
    val indexes = LogicalIndex.all.filter(i => indexNames.contains(i.name)).map { i =>
      val ic = c.getConfig("indexes").getConfig(ConfigUtil.quoteString(i.name))
      val ikeys = ic.root().keySet().asScala.toVector.sorted
      if (ikeys != IndexKeys.sorted)
        out += name + ".indexes." + i.name + " must hold exactly " + IndexKeys.mkString(", ")
      val values = IndexKeys.filter(ikeys.contains).map { k =>
        k -> (ic.getValue(k).valueType() match {
          case ConfigValueType.STRING => ic.getString(k)
          case ConfigValueType.NUMBER => ic.getNumber(k).toString
          case _                      => ""
        })
      }
      val placeholders = values.collect { case (k, v) if isPlaceholder(v) => k }
      val fingerprint =
        if (name == Fake) fakeFingerprint(i, ic, out)
        else {
          if (placeholders.size != IndexKeys.size)
            out += name + ".indexes." + i.name + " must be all placeholders in this example"
          None
        }
      ProviderIndexEntry(i, values, fingerprint, placeholders)
    }
    val topPlaceholders = keys
      .filter(k => c.getValue(k).valueType() == ConfigValueType.STRING)
      .filter(k => isPlaceholder(c.getString(k)))
      .map(k => name + "." + k)
    val placeholderPaths = topPlaceholders ++ indexes.flatMap(ix =>
      ix.placeholderFields.map(f => name + ".indexes." + ix.logicalIndex.name + "." + f)
    )
    if (name == Fake) {
      if (!executable) out += "fake.executable must be true"
      if (placeholderPaths.nonEmpty) out += "fake must not hold placeholders"
    } else if (executable)
      out += name + ".executable must be false while it holds placeholders or lacks approval"
    ProviderEntry(
      name,
      c.getString("role"),
      c.getString("status"),
      executable,
      indexes,
      placeholderPaths
    )
  }

  private def fakeFingerprint(
      index: LogicalIndex,
      ic: Config,
      out: scala.collection.mutable.Builder[String, Vector[String]]
  ): Option[EmbeddingFingerprint] = {
    val where = "fake.indexes." + index.name
    val metric = DistanceMetric.fromWire(ic.getString("distanceMetric"))
    val dataType = VectorDataType.fromWire(ic.getString("dataType"))
    if (metric.isEmpty) out += where + ".distanceMetric is unknown"
    if (dataType.isEmpty) out += where + ".dataType is unknown"
    val spec =
      FakeModelSpec(ic.getString("modelId"), ic.getString("modelVersion"), ic.getInt("dimension"))
    if (!FakeModelSpec.AlgorithmByModelVersion.contains(spec.modelVersion))
      out += where + ".modelVersion is not a fake model version"
    if (ic.getString("normalization") != FakeEmbeddingProvider.Normalization)
      out += where + ".normalization must be " + FakeEmbeddingProvider.Normalization
    if (ic.getString("inputType") != FakeEmbeddingProvider.InputType)
      out += where + ".inputType must be " + FakeEmbeddingProvider.InputType
    for (m <- metric; d <- dataType) yield {
      val fp = EmbeddingFingerprint(
        "fake",
        spec.modelId,
        spec.modelVersion,
        spec.dimension,
        m,
        ic.getString("normalization"),
        ic.getString("inputType"),
        d,
        RenderV1.Version,
        ChunkV1.Version
      )
      if (fp.problems.nonEmpty) {
        out += where + " is not a valid fingerprint: " + fp.problems.mkString("; ")
        fp
      } else {
        if (fp.id != ic.getString("fingerprintId"))
          out += where + ".fingerprintId differs from the computed " + fp.id
        if (fp != ModelConfigurations.A.fingerprint(index))
          out += where + " must equal configuration A's fingerprint"
        fp
      }
    }
  }

  /** Every key that looks like a secret holder and every value shaped like a secret. A secret-name
    * holder must hold a placeholder in the example. Messages never echo a value.
    */
  def secretProblems(root: Config): Vector[String] =
    root
      .entrySet()
      .asScala
      .toVector
      .map(e => e.getKey -> e.getValue)
      .sortBy(_._1)
      .flatMap { case (path, value) =>
        val segments = ConfigUtil.splitPath(path).asScala.toVector
        val key = segments.last
        val text = value.valueType() match {
          case ConfigValueType.STRING => Some(value.unwrapped().asInstanceOf[String])
          case _                      => None
        }
        val keyProblem =
          if (SecretHeuristics.keyLooksSecret(path, key) && text.exists(_.trim.nonEmpty))
            Some(path + " looks like a secret value holder; only secret names are allowed")
          else None
        val nameProblem = {
          val n = key.toLowerCase(java.util.Locale.ROOT)
          if ((n.endsWith("secretname") || n.endsWith("secretarn")) && !text.exists(isPlaceholder))
            Some(path + " must hold a PLACEHOLDER secret name in this example")
          else None
        }
        val shape = text.flatMap(SecretHeuristics.valueShape).map(s => path + " looks like " + s)
        keyProblem.toVector ++ nameProblem.toVector ++ shape.toVector
      }

  /** Selects a provider. `None` selects the configured default (`fake`). Selecting `bedrock` or
    * `voyage` is refused in this slice with every applicable reason; no adapter is constructed and
    * nothing is contacted.
    */
  def select(
      set: ProviderConfigSet,
      requested: Option[String]
  ): Either[ProviderRefusal, FakeProviderSelection] = {
    val name = requested.getOrElse(set.defaultProvider)
    set.provider(name) match {
      case None                      => Left(ProviderRefusal(name, Vector("unknown provider")))
      case Some(p) if p.name == Fake =>
        Right(
          FakeProviderSelection(
            "A",
            p.indexes.flatMap(ix => ix.fingerprint.map(ix.logicalIndex -> _))
          )
        )
      case Some(p) =>
        val reasons = Vector.newBuilder[String]
        if (!set.executionEnabled)
          reasons += "real execution is disabled (executionEnabled = false)"
        if (!p.executable) reasons += p.name + " is not executable (status " + p.status + ")"
        if (p.placeholderPaths.nonEmpty)
          reasons += p.name + " holds " + p.placeholderPaths.size +
            " non-executable placeholder values pending an approved configuration"
        if (set.quotaStatus != "VERIFIED") reasons += "quota status is " + set.quotaStatus
        reasons += "no real provider adapter exists in local preparation P8-L1"
        reasons += "any provider call needs separate authorization (combined budget USD " +
          set.budgetCeilingUsd + " is a ceiling, not an authorization)"
        Left(ProviderRefusal(p.name, reasons.result()))
    }
  }
}
