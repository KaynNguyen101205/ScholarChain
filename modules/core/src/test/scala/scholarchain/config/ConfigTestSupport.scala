package scholarchain.config

import java.nio.charset.StandardCharsets

// Shared helpers for the configuration specs. Build compatibility: shared test source for the
// `core` (Scala 3) and `core212` (Scala 2.12) variants, with no syntax or API of only one of them.
object ConfigTestSupport {

  /** A value no message may ever repeat. */
  val badInput: String = "zq-bad-value-zq ???"

  def resourceText(name: String): String = {
    val in = getClass.getClassLoader.getResourceAsStream(name)
    assert(in != null, "missing test resource " + name)
    new String(Hocon.readAll(in).getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8)
  }

  lazy val complete: String = resourceText("config/complete-v1.example.conf")

  def load(
      text: String,
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): ConfigLoader.Result = ConfigLoader.loadText(text, "test-config", env)

  /** The configuration, or a failed test that lists every problem. */
  def ok(result: ConfigLoader.Result): ScholarChainConfig =
    result match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError("expected a config, got:\n" + ps.mkString("\n"))
    }

  def problems(result: ConfigLoader.Result): Vector[ConfigProblem] =
    result match {
      case Left(ps) => ps
      case Right(_) => throw new AssertionError("expected problems, got a config")
    }

  def flat(c: ScholarChainConfig): Map[String, String] = c.flatten.toMap

  /** The text with later lines that override earlier keys (HOCON: the last assignment wins). */
  def withLines(text: String, lines: String*): String = text + "\n" + lines.mkString("\n") + "\n"

  def loadComplete(
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): ScholarChainConfig = ok(load(complete, env))

  /** All text a problem list shows a person. */
  def shown(ps: Vector[ConfigProblem]): String = ps.map(_.toString).mkString("\n")

  def forPath(ps: Vector[ConfigProblem], path: String): Vector[ConfigProblem] =
    ps.filter(_.path == path)

  /** Environment samples in canonical text, one per schema path, each different from the fixture.
    */
  val envSamples: Map[String, String] = Map(
    "application.environment" -> "env-sample",
    "application.region" -> "yy-sample-2",
    "application.logLevel" -> "DEBUG",
    "storage.rawBucket" -> "env-bucket-raw",
    "storage.curatedBucket" -> "env-bucket-curated",
    "storage.graphBucket" -> "env-bucket-graph",
    "storage.ragBucket" -> "env-bucket-rag",
    "storage.dynamodb.researcherMetricsTable" -> "env-table-placeholder-metrics",
    "storage.dynamodb.coauthorEdgeTable" -> "env-table-placeholder-edges",
    "storage.dynamodb.evidenceTable" -> "env-table-placeholder-evidence",
    "neptune.endpoint" -> "env.example.invalid",
    "neptune.port" -> "9201",
    "neptune.iamAuthEnabled" -> "false",
    "neptune.queryTimeoutMs" -> "7000",
    "s3Vectors.vectorBucket" -> "env-vector-bucket",
    "s3Vectors.indexes.researchers" -> "env-index-researchers",
    "s3Vectors.indexes.communities" -> "env-index-communities",
    "s3Vectors.indexes.abstracts" -> "env-index-abstracts",
    "s3Vectors.indexes.paths" -> "env-index-paths",
    "s3Vectors.indexes.topicInstitutions" -> "env-index-topics",
    "service.publicBaseUrl" -> "https://env.example.invalid",
    "service.bindPort" -> "9202",
    "service.pageSize" -> "30",
    "models.region" -> "yy-sample-3",
    "models.embeddingModelId" -> "env-model-embedding",
    "models.synthesisModelId" -> "env-model-synthesis",
    "models.verificationModelId" -> "env-model-verification",
    "matching.policyVersion" -> "env-policy-v0",
    "matching.acceptThreshold" -> "0.9",
    "matching.rejectThreshold" -> "0.1",
    "matching.llmBandMin" -> "0.4",
    "matching.llmBandMax" -> "0.6",
    "matching.blockingMaxBlockSize" -> "21",
    "matching.blockingMaxCandidatesPerMention" -> "9",
    "matching.blockingMaxContextKeysPerMention" -> "13",
    "retrieval.graphLimit" -> "23",
    "retrieval.vectorLimit" -> "29",
    "retrieval.contextTokenBudget" -> "2900",
    "retrieval.fusionPolicyVersion" -> "env-fusion-v0",
    "graph.windows" -> "env-a=1990-1999,env-b=2000-2009",
    "graph.representativeWorkCap" -> "5",
    "bridge.measure" -> "env-measure",
    "bridge.parameters" -> "alpha=1.5,beta=2.0",
    "operations.synchronousDeadlineMs" -> "31000",
    "operations.maxWorkflowRetries" -> "3",
    "operations.maxConcurrentLlmCalls" -> "6",
    "secrets.serviceAuthSecretName" -> "env/auth-name-placeholder"
  )
}
