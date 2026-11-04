package scholarchain.contracts

import org.scalatest.Assertions
import scholarchain.config._

// Shared inputs for the component, environment, dotted-key and name-rule contract specs (work order
// 3F-TEST-2). Every text is an inline string owned by this project, built from `example-*`
// placeholders; every environment is an injected Map. Nothing names a real AWS resource.
object ConfigFixtures extends Assertions {

  val V1 = "scholarchain-config-v1"

  val noEnv: Map[String, String] = Map.empty

  /** A complete configuration: every section, defaulted fields omitted. */
  val complete: String =
    """configVersion = "scholarchain-config-v1"
      |application {
      |  environment = "example-fixture-env"
      |  region = "zz-example-1"
      |}
      |storage {
      |  rawBucket = "example-fixture-raw"
      |  curatedBucket = "example-fixture-curated"
      |  graphBucket = "example-fixture-graph"
      |  ragBucket = "example-fixture-rag"
      |  dynamodb {
      |    researcherMetricsTable = "example-fixture-metrics"
      |    coauthorEdgeTable = "example-fixture-edges"
      |    evidenceTable = "example-fixture-evidence"
      |  }
      |}
      |neptune {
      |  endpoint = "neptune.example.invalid"
      |  port = 9301
      |}
      |s3Vectors {
      |  vectorBucket = "example-fixture-vectors"
      |  indexes {
      |    researchers = "example-fixture-idx-researchers"
      |    communities = "example-fixture-idx-communities"
      |    abstracts = "example-fixture-idx-abstracts"
      |    paths = "example-fixture-idx-paths"
      |    topicInstitutions = "example-fixture-idx-topics"
      |  }
      |}
      |service {
      |  publicBaseUrl = "https://api.example.invalid/fixture"
      |  bindPort = 9302
      |}
      |models {
      |  region = "zz-example-1"
      |  embeddingModelId = "example-fixture-embedding-model"
      |  synthesisModelId = "example-fixture-synthesis-model"
      |  verificationModelId = "example-fixture-verification-model"
      |}
      |matching {
      |  policyVersion = "example-fixture-policy-0"
      |  acceptThreshold = 0.77
      |  rejectThreshold = 0.23
      |  llmBandMin = 0.31
      |  llmBandMax = 0.69
      |  blockingMaxBlockSize = 13
      |  blockingMaxCandidatesPerMention = 9
      |  blockingMaxContextKeysPerMention = 7
      |}
      |retrieval {
      |  graphLimit = 14
      |  vectorLimit = 18
      |  contextTokenBudget = 2100
      |  fusionPolicyVersion = "example-fixture-fusion-0"
      |}
      |graph {
      |  windows = [
      |    { label = "example-window-b", startYear = 2011, endYear = 2015 }
      |    { label = "example-window-a", startYear = 2001, endYear = 2010 }
      |  ]
      |  representativeWorkCap = 4
      |}
      |bridge {
      |  measure = "example-fixture-bridge"
      |  parameters {
      |    example-b = 2
      |    example-a = 0.25
      |  }
      |}
      |""".stripMargin

  /** The smallest text a Hadoop component needs: the version, the application section, the two
    * buckets it reads and writes, and the three blocking bounds of the candidate run (19 D4).
    */
  val hadoopOnly: String =
    """configVersion = "scholarchain-config-v1"
      |application {
      |  environment = "example-fixture-env"
      |  region = "zz-example-1"
      |}
      |storage {
      |  rawBucket = "example-fixture-raw"
      |  curatedBucket = "example-fixture-curated"
      |}
      |matching {
      |  blockingMaxBlockSize = 13
      |  blockingMaxCandidatesPerMention = 9
      |  blockingMaxContextKeysPerMention = 7
      |}
      |""".stripMargin

  /** The 39 required paths of the whole schema, hard-coded here from the project's own contract
    * tests and the schema table (47 fields, 7 defaulted, 1 optional). 19 D4 added
    * `matching.blockingMaxContextKeysPerMention`, required with no default.
    */
  val requiredPaths: Vector[String] = Vector(
    "application.environment",
    "application.region",
    "storage.rawBucket",
    "storage.curatedBucket",
    "storage.graphBucket",
    "storage.ragBucket",
    "storage.dynamodb.researcherMetricsTable",
    "storage.dynamodb.coauthorEdgeTable",
    "storage.dynamodb.evidenceTable",
    "neptune.endpoint",
    "neptune.port",
    "s3Vectors.vectorBucket",
    "s3Vectors.indexes.researchers",
    "s3Vectors.indexes.communities",
    "s3Vectors.indexes.abstracts",
    "s3Vectors.indexes.paths",
    "s3Vectors.indexes.topicInstitutions",
    "service.publicBaseUrl",
    "service.bindPort",
    "models.region",
    "models.embeddingModelId",
    "models.synthesisModelId",
    "models.verificationModelId",
    "matching.policyVersion",
    "matching.acceptThreshold",
    "matching.rejectThreshold",
    "matching.llmBandMin",
    "matching.llmBandMax",
    "matching.blockingMaxBlockSize",
    "matching.blockingMaxCandidatesPerMention",
    "matching.blockingMaxContextKeysPerMention",
    "retrieval.graphLimit",
    "retrieval.vectorLimit",
    "retrieval.contextTokenBudget",
    "retrieval.fusionPolicyVersion",
    "graph.windows",
    "graph.representativeWorkCap",
    "bridge.measure",
    "bridge.parameters"
  )

  /** The documented component table (README of the project's configuration reference, and the
    * domain-engineer's report), hard-coded here: wire name to interpreted sections. A section name
    * is a path prefix.
    */
  val componentSections: Vector[(String, Vector[String])] = Vector(
    "application" -> Vector(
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
    ),
    "hadoop" -> Vector(
      "application",
      "storage.rawBucket",
      "storage.curatedBucket",
      "matching.blockingMaxBlockSize",
      "matching.blockingMaxCandidatesPerMention",
      "matching.blockingMaxContextKeysPerMention"
    ),
    "entity-resolution" -> Vector("application", "storage.curatedBucket", "matching"),
    "spark-analytics" -> Vector(
      "application",
      "storage.curatedBucket",
      "storage.graphBucket",
      "graph",
      "bridge",
      "matching.policyVersion"
    ),
    "storage" -> Vector("application", "storage", "neptune", "s3Vectors"),
    "rag" -> Vector(
      "application",
      "storage",
      "neptune",
      "s3Vectors",
      "models",
      "retrieval",
      "operations"
    ),
    "services" -> Vector(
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
  )

  def interpretedBy(wire: String, path: String): Boolean =
    componentSections
      .find(_._1 == wire)
      .get
      ._2
      .exists(s => path == s || path.startsWith(s + "."))

  /** Replaces the one occurrence of `from` in `text`; fails unless there is exactly one. */
  def edit(text: String, from: String, to: String): String = {
    val i = text.indexOf(from)
    assert(i >= 0, s"fragment not found: $from")
    assert(text.indexOf(from, i + 1) < 0, s"fragment occurs twice: $from")
    text.substring(0, i) + to + text.substring(i + from.length)
  }

  def everything(ps: Vector[ConfigProblem]): String =
    ps.flatMap(p => Vector(p.toString, p.message, p.path) ++ p.envVars).mkString("\n")

  def okOf[C](
      component: Component[C],
      text: String,
      env: Map[String, String] = noEnv
  ): C =
    ConfigLoader.loadComponentText(component, text, "contract-test", env) match {
      case Right(c) => c
      case Left(ps) => fail(s"expected $component to load but got: " + ps.mkString(" | "))
    }

  def problemsOf[C](
      component: Component[C],
      text: String,
      env: Map[String, String] = noEnv
  ): Vector[ConfigProblem] =
    ConfigLoader.loadComponentText(component, text, "contract-test", env) match {
      case Left(ps) => ps
      case Right(_) => fail(s"expected $component to fail but it loaded")
    }
}
