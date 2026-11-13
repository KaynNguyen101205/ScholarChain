package scholarchain.rag.runtime

import com.typesafe.config.{Config, ConfigFactory}

/** Every stage that runs under a configured timeout. ANSWER is assembly and is not timed out. */
enum StageName {
  case PLAN, RESOLUTION, METRICS, PATHS, COMMUNITIES, SEMANTIC, EVIDENCE, SYNTHESIS, VERIFICATION,
    ANSWER
}

/** Plan bounds (record 002 §9, §5.5, §6). Values outside them reject the plan before retrieval. */
final case class PlanBounds(
    limitMin: Int,
    limitMax: Int,
    limitDefault: Int,
    vectorLimitMin: Int,
    vectorLimitMax: Int,
    vectorLimitDefault: Int,
    maxPathDepthMin: Int,
    maxPathDepthMax: Int,
    maxPathDepthDefault: Int
)

/** Runtime configuration, version `p9-runtime-config-v2`. Loaded from the classpath resource
  * `runtime/p9-runtime-v2.conf`. Tests copy and adjust it (for example a short timeout on one
  * stage).
  */
final case class RuntimeConfig(
    configVersion: String,
    bounds: PlanBounds,
    maxBundleItems: Int,
    maxSynthesisRetries: Int,
    stageTimeoutsMs: Map[StageName, Long],
    stageThreads: Int,
    maxSynthesisOutputChars: Int = 262144,
    maxAtomListItems: Int = 64
) {
  def timeoutMs(stage: StageName): Long = stageTimeoutsMs.getOrElse(stage, 5000L)

  def withTimeout(stage: StageName, ms: Long): RuntimeConfig =
    copy(stageTimeoutsMs = stageTimeoutsMs.updated(stage, ms))
}

object RuntimeConfig {
  val resourceName: String = "runtime/p9-runtime-v2.conf"

  def fromConfig(root: Config): RuntimeConfig = {
    val c = root.getConfig("p9-runtime")
    val p = c.getConfig("plan")
    val t = c.getConfig("timeouts-ms")
    val timeouts = StageName.values.toVector.collect {
      case s if s != StageName.ANSWER =>
        s -> t.getLong(s.toString.toLowerCase(java.util.Locale.ROOT))
    }.toMap
    RuntimeConfig(
      configVersion = c.getString("config-version"),
      bounds = PlanBounds(
        limitMin = p.getInt("limit-min"),
        limitMax = p.getInt("limit-max"),
        limitDefault = p.getInt("limit-default"),
        vectorLimitMin = p.getInt("vector-limit-min"),
        vectorLimitMax = p.getInt("vector-limit-max"),
        vectorLimitDefault = p.getInt("vector-limit-default"),
        maxPathDepthMin = p.getInt("max-path-depth-min"),
        maxPathDepthMax = p.getInt("max-path-depth-max"),
        maxPathDepthDefault = p.getInt("max-path-depth-default")
      ),
      maxBundleItems = c.getInt("bundle.max-items"),
      maxSynthesisRetries = c.getInt("synthesis.max-retries"),
      stageTimeoutsMs = timeouts,
      stageThreads = c.getInt("stage-threads"),
      maxSynthesisOutputChars = c.getInt("synthesis.max-output-chars"),
      maxAtomListItems = c.getInt("synthesis.max-list-items")
    )
  }

  /** The configuration shipped with this slice. Reads only the named classpath resource. */
  lazy val default: RuntimeConfig =
    fromConfig(ConfigFactory.parseResources(getClass.getClassLoader, resourceName).resolve())
}
