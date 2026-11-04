package scholarchain.config

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Component-scoped configuration: typed loading per component, isolation from the values of other
  * components, the environment conventions, and the full application loader left unchanged.
  *
  * Shared test source for the `core` and `core212` variants, with no syntax or API of only one.
  */
class ConfigComponentSpec extends AnyFunSuite {

  private val versionLine = "configVersion = \"scholarchain-config-v1\"\n"
  private val appSection =
    "application { environment = \"example-env\", region = \"zz-example-1\" }\n"
  private val windowsList =
    "[ { label = \"example-window-a\", startYear = 2001, endYear = 2005 }, " +
      "{ label = \"example-window-b\", startYear = 2006, endYear = 2010 } ]"

  // Minimal files: exactly the values each component interprets, in fake placeholders.
  private val storageFull =
    """storage {
      |  rawBucket = "example-bucket-placeholder-raw"
      |  curatedBucket = "example-bucket-placeholder-curated"
      |  graphBucket = "example-bucket-placeholder-graph"
      |  ragBucket = "example-bucket-placeholder-rag"
      |  dynamodb {
      |    researcherMetricsTable = "example-table-placeholder-metrics"
      |    coauthorEdgeTable = "example-table-placeholder-edges"
      |    evidenceTable = "example-table-placeholder-evidence"
      |  }
      |}
      |""".stripMargin
  private val neptuneSection = "neptune { endpoint = \"neptune.example.invalid\", port = 9101 }\n"
  private val vectorsSection =
    """s3Vectors {
      |  vectorBucket = "example-vector-bucket-placeholder"
      |  indexes {
      |    researchers = "example-index-placeholder-researchers"
      |    communities = "example-index-placeholder-communities"
      |    abstracts = "example-index-placeholder-abstracts"
      |    paths = "example-index-placeholder-paths"
      |    topicInstitutions = "example-index-placeholder-topics"
      |  }
      |}
      |""".stripMargin
  private val modelsSection =
    """models {
      |  region = "zz-example-1"
      |  embeddingModelId = "example-embedding-model-placeholder"
      |  synthesisModelId = "example-synthesis-model-placeholder"
      |  verificationModelId = "example-verification-model-placeholder"
      |}
      |""".stripMargin
  private val retrievalSection =
    """retrieval {
      |  graphLimit = 13
      |  vectorLimit = 17
      |  contextTokenBudget = 1900
      |  fusionPolicyVersion = "example-fusion-v0"
      |}
      |""".stripMargin
  private val serviceSection =
    "service { publicBaseUrl = \"https://api.example.invalid/v0\", bindPort = 9102 }\n"
  private val matchingSection =
    """matching {
      |  policyVersion = "example-policy-v0"
      |  acceptThreshold = 0.8
      |  rejectThreshold = 0.2
      |  llmBandMin = 0.3
      |  llmBandMax = 0.7
      |  blockingMaxBlockSize = 11
      |  blockingMaxCandidatesPerMention = 7
      |  blockingMaxContextKeysPerMention = 5
      |}
      |""".stripMargin

  private val hadoopText =
    versionLine + appSection +
      "storage { rawBucket = \"example-bucket-placeholder-raw\", " +
      "curatedBucket = \"example-bucket-placeholder-curated\" }\n" +
      "matching { blockingMaxBlockSize = 11, blockingMaxCandidatesPerMention = 7, " +
      "blockingMaxContextKeysPerMention = 5 }\n"

  private val erText =
    versionLine + appSection +
      "storage { curatedBucket = \"example-bucket-placeholder-curated\" }\n" + matchingSection

  private val sparkText =
    versionLine + appSection +
      "storage { curatedBucket = \"example-bucket-placeholder-curated\", " +
      "graphBucket = \"example-bucket-placeholder-graph\" }\n" +
      "graph { windows = " + windowsList + ", representativeWorkCap = 3 }\n" +
      "bridge { measure = \"example-bridge-measure\", " +
      "parameters { example-parameter-a = 0.5, exampleParameterB = 3 } }\n" +
      "matching { policyVersion = \"example-policy-v0\" }\n"

  private val storageText = versionLine + appSection + storageFull + neptuneSection + vectorsSection

  private val ragText = storageText + modelsSection + retrievalSection

  private val servicesText =
    ragText + serviceSection +
      "secrets { serviceAuthSecretName = \"scholarchain/example/service-auth-name-placeholder\" }\n"

  private val minimal: Map[String, String] = Map(
    "application" -> complete,
    "hadoop" -> hadoopText,
    "entity-resolution" -> erText,
    "spark-analytics" -> sparkText,
    "storage" -> storageText,
    "rag" -> ragText,
    "services" -> servicesText
  )

  private def loadAny(
      component: Component[_],
      text: String,
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): Either[Vector[ConfigProblem], Any] =
    ConfigLoader.loadComponentText(component, text, "test-config", env)

  private def flatOf(config: Any): Vector[(String, String)] =
    config match {
      case c: ComponentConfig    => c.flatten
      case s: ScholarChainConfig => s.flatten
      case other                 => throw new AssertionError("not a configuration: " + other)
    }

  private def okAny(
      component: Component[_],
      text: String,
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): Any =
    loadAny(component, text, env) match {
      case Right(c) => c
      case Left(ps) =>
        throw new AssertionError(component.wire + " expected a config, got:\n" + shown(ps))
    }

  private def problemsAny(
      component: Component[_],
      text: String,
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): Vector[ConfigProblem] =
    loadAny(component, text, env) match {
      case Left(ps) => ps
      case Right(_) => throw new AssertionError(component.wire + " expected problems, got a config")
    }

  private def flatMapOf(component: Component[_], text: String, env: Map[String, String]) =
    flatOf(okAny(component, text, env)).toMap

  private def hadoop(
      text: String = hadoopText,
      env: scala.collection.Map[String, String] = Map.empty[String, String]
  ): HadoopConfig =
    ConfigLoader.loadComponentText(Component.Hadoop, text, "test-config", env) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }

  private val definedDefaults: Set[String] = Set(
    "application.logLevel",
    "neptune.iamAuthEnabled",
    "neptune.queryTimeoutMs",
    "service.pageSize",
    "operations.synchronousDeadlineMs",
    "operations.maxWorkflowRetries",
    "operations.maxConcurrentLlmCalls"
  )

  private val fileSamples: Map[String, (String, String)] = Map(
    "application.logLevel" -> ("\"WARN\"", "WARN"),
    "neptune.iamAuthEnabled" -> ("false", "false"),
    "neptune.queryTimeoutMs" -> ("4321", "4321"),
    "service.pageSize" -> ("33", "33"),
    "operations.synchronousDeadlineMs" -> ("21000", "21000"),
    "operations.maxWorkflowRetries" -> ("2", "2"),
    "operations.maxConcurrentLlmCalls" -> ("5", "5")
  )

  // ---- the component table ------------------------------------------------------------------------

  test("the component table: wire names, sections and interpreted paths are exactly as written") {
    assertResult(
      Vector(
        "application",
        "hadoop",
        "entity-resolution",
        "spark-analytics",
        "storage",
        "rag",
        "services"
      )
    )(Component.values.map(_.wire))
    assertResult(
      Vector(
        "application",
        "storage.rawBucket",
        "storage.curatedBucket",
        "matching.blockingMaxBlockSize",
        "matching.blockingMaxCandidatesPerMention",
        "matching.blockingMaxContextKeysPerMention"
      )
    )(
      Component.Hadoop.sections
    )
    assertResult(
      Vector(
        "application.environment",
        "application.region",
        "application.logLevel",
        "storage.rawBucket",
        "storage.curatedBucket",
        "matching.blockingMaxBlockSize",
        "matching.blockingMaxCandidatesPerMention",
        "matching.blockingMaxContextKeysPerMention"
      )
    )(Component.Hadoop.fieldPaths)
    assertResult(47)(Component.Application.fieldPaths.size)
    assertResult(ConfigFields.all.map(_.path))(Component.Application.fieldPaths)
    Component.values.foreach { c =>
      assertResult(Some(c))(Component.fromWire(c.wire))
      assert(c.fieldPaths.nonEmpty, c.wire)
      // Every section matches at least one field, so no section name can be a typo.
      c.sections.foreach(s =>
        assert(
          ConfigFields.all.exists(f => f.path == s || f.path.startsWith(s + ".")),
          c.wire + ": " + s
        )
      )
      // Every environment variable of a component belongs to one of its fields.
      c.envVars.foreach(v =>
        assert(EnvironmentTable.rows.exists(r => r.envVar == v && c.fieldPaths.contains(r.path)))
      )
    }
    assertResult(None)(Component.fromWire("neptune"))
  }

  test("the README table of components equals the code") {
    val readme = resourceText("config/README.md")
    val lines = readme.split("\n").toVector
    Component.values.foreach { c =>
      val rows = lines.filter(_.startsWith("| " + c.wire + " |"))
      assertResult(1, c.wire)(rows.size)
      val cells = rows.head.split("\\|").map(_.trim)
      val documented = cells(2).split(",").map(_.trim.stripPrefix("`").stripSuffix("`")).toVector
      assertResult(c.sections, c.wire)(documented)
    }
  }

  // ---- loading each component ---------------------------------------------------------------------

  test("each component loads from a file that holds only its own values, with no environment") {
    Component.values.foreach { c =>
      val cfg = okAny(c, minimal(c.wire))
      assertResult(c.fieldPaths, c.wire)(flatOf(cfg).map(_._1))
    }
  }

  test("each component also loads from the complete file and reads the same values from it") {
    Component.values.foreach { c =>
      val fromMinimal = flatOf(okAny(c, minimal(c.wire))).toMap
      val fromComplete = flatOf(okAny(c, complete)).toMap
      assertResult(fromMinimal, c.wire)(fromComplete)
    }
  }

  test("a component's values equal the full loader's values for the same paths") {
    val full = flat(loadComplete())
    Component.values.foreach { c =>
      val sub = flatOf(okAny(c, complete)).toMap
      sub.foreach { case (p, v) => assertResult(full(p), c.wire + " " + p)(v) }
      assertResult(c.fieldPaths.toSet, c.wire)(sub.keySet)
    }
  }

  test("typed values: the Hadoop, entity-resolution and Spark configurations") {
    val h = hadoop()
    assertResult(ConfigVersions.V1)(h.configVersion)
    assertResult("example-env")(h.application.environment)
    assertResult(LogLevel.Info)(h.application.logLevel)
    assertResult("example-bucket-placeholder-raw")(h.rawBucket)
    assertResult("example-bucket-placeholder-curated")(h.curatedBucket)
    assertResult(BlockingBounds(11, 7, 5))(h.blocking)
    val er = ConfigLoader.loadComponentText(
      Component.EntityResolution,
      erText,
      "t",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult("example-policy-v0")(er.policyVersion)
    assertResult(0.8)(er.matching.acceptThreshold)
    assertResult(5)(er.matching.blockingMaxContextKeysPerMention)
    assertResult("example-bucket-placeholder-curated")(er.curatedBucket)
    val spark = ConfigLoader.loadComponentText(
      Component.SparkAnalytics,
      sparkText,
      "t",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult(
      Vector(
        GraphWindow("example-window-a", 2001, 2005),
        GraphWindow("example-window-b", 2006, 2010)
      )
    )(spark.windows)
    assertResult("example-policy-v0")(spark.policyVersion)
    assertResult(
      Vector(BridgeParameter("example-parameter-a", 0.5), BridgeParameter("exampleParameterB", 3.0))
    )(spark.bridge.parameters)
    assertResult(3)(spark.graph.representativeWorkCap)
  }

  test("typed values: the storage, Rag and Services configurations") {
    val s = ConfigLoader.loadComponentText(
      Component.Storage,
      storageText,
      "t",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult(9101)(s.neptune.port)
    assertResult(true)(s.neptune.iamAuthEnabled)
    assertResult("example-vector-bucket-placeholder")(s.s3Vectors.vectorBucket)
    assertResult("example-table-placeholder-evidence")(s.storage.dynamoDb.evidenceTable)
    val rag = ConfigLoader.loadComponentText(
      Component.Rag,
      ragText,
      "t",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult("example-fusion-v0")(rag.fusionPolicyVersion)
    assertResult(4)(rag.operations.maxConcurrentLlmCalls)
    val services = ConfigLoader.loadComponentText(
      Component.Services,
      servicesText,
      "t",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult(9102)(services.service.bindPort)
    assertResult(25)(services.service.pageSize)
    assertResult(Some("scholarchain/example/service-auth-name-placeholder"))(
      services.secrets.serviceAuthSecretName
    )
    assertResult(rag.retrieval)(services.retrieval)
  }

  test("a component loads from a file and from a class-path resource as it does from text") {
    val tmp = Files.createTempFile("scholarchain-component-test", ".conf")
    try {
      Files.write(tmp, hadoopText.getBytes(StandardCharsets.UTF_8))
      val fromFile = ConfigLoader.loadComponentFile(
        Component.Hadoop,
        tmp,
        Map.empty[String, String]
      ) match {
        case Right(c) => c
        case Left(ps) => throw new AssertionError(shown(ps))
      }
      assertResult(hadoop())(fromFile)
    } finally Files.deleteIfExists(tmp)
    val fromResource = ConfigLoader.loadComponentResource(
      Component.Hadoop,
      getClass.getClassLoader,
      "config/complete-v1.example.conf",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult(hadoop())(fromResource)
    val missing = ConfigLoader.loadComponentResource(
      Component.Hadoop,
      getClass.getClassLoader,
      "config/nope.conf",
      Map.empty[String, String]
    )
    assertResult(Vector(ProblemKind.Syntax))(missing.left.toOption.get.map(_.kind))
    assertResult(Vector(ProblemKind.Syntax))(
      ConfigLoader
        .loadComponentText(Component.Hadoop, null, "t", Map.empty[String, String])
        .left
        .toOption
        .get
        .map(_.kind)
    )
  }

  test("the version gate holds for every component, and nothing else is read after it fails") {
    Component.values.foreach { c =>
      val ps = problemsAny(c, resourceText("config/wrong-version.example.conf"))
      assertResult(Vector((ProblemKind.Version, "configVersion")), c.wire)(
        ps.map(p => (p.kind, p.path))
      )
    }
  }

  // ---- isolation ------------------------------------------------------------------------------------

  test("a Hadoop load needs no Neptune, model, retrieval, S3 Vectors, service or secret value") {
    // The file holds none of them, and the full loader refuses the same file.
    val ps = problems(load(hadoopText))
    assert(ps.forall(_.kind == ProblemKind.Missing))
    assert(ps.exists(_.path == "neptune.endpoint"))
    assert(hadoop().rawBucket.nonEmpty)
    // No variable of another component is needed either: the environment can be empty.
    assert(hadoop(hadoopText, Map.empty[String, String]).curatedBucket.nonEmpty)
  }

  test("a Hadoop configuration cannot carry the other components' values") {
    val members = classOf[HadoopConfig].getDeclaredMethods.map(_.getName).toSet
    Vector("neptune", "models", "retrieval", "s3Vectors", "service", "secrets", "matching")
      .foreach { m =>
        assert(!members.contains(m), "HadoopConfig has a member " + m)
      }
    val h = hadoop()
    assertDoesNotCompile("h.neptune")
    assertDoesNotCompile("h.models")
    assertDoesNotCompile("h.retrieval")
    assertDoesNotCompile("h.s3Vectors")
    assertDoesNotCompile("h.service")
    val paths = h.flatten.map(_._1)
    Vector("neptune.", "models.", "retrieval.", "s3Vectors.", "service.", "secrets.").foreach { p =>
      assert(!paths.exists(_.startsWith(p)), p)
    }
  }

  test("a Hadoop environment alone can supply everything: the file holds only the version") {
    val env = Map(
      "SCHOLARCHAIN_ENVIRONMENT" -> "env-sample",
      "SCHOLARCHAIN_AWS_REGION" -> "yy-sample-2",
      "SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw",
      "CURATED_BUCKET" -> "env-bucket-curated",
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE" -> "21",
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION" -> "9",
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION" -> "13"
    )
    val h = hadoop(versionLine, env)
    assertResult("env-sample")(h.application.environment)
    assertResult("env-bucket-raw")(h.rawBucket)
    assertResult("env-bucket-curated")(h.curatedBucket)
    assertResult(BlockingBounds(21, 9, 13))(h.blocking)
  }

  test("a Hadoop load ignores the shape of other components' keys, but not their secrets") {
    val noisy = hadoopText +
      "neptune { port = \"zq-not-a-port\", endpoint = \"\" }\n" +
      "models { embeddingModelId = [1, 2] }\n" +
      "s3Vectors = \"flat\"\n" +
      "retrieval { graphLimit = -1 }\n"
    assert(hadoop(noisy).rawBucket.nonEmpty)
    assert(load(noisy).isLeft)
    val leaking = hadoopText + "neptune { endpoint = \"AKIAIOSFODNN7EXAMPLE\" }\n"
    val ps = problemsAny(Component.Hadoop, leaking)
    assertResult(Vector((ProblemKind.Secret, "neptune.endpoint")))(ps.map(p => (p.kind, p.path)))
    assert(!shown(ps).contains("AKIAIOSFODNN7EXAMPLE"))
  }

  test("Rag and Services list exactly the values they still lack, and no other component's") {
    val application = Vector("application.environment", "application.region")
    val storage = Vector(
      "storage.rawBucket",
      "storage.curatedBucket",
      "storage.graphBucket",
      "storage.ragBucket",
      "storage.dynamodb.researcherMetricsTable",
      "storage.dynamodb.coauthorEdgeTable",
      "storage.dynamodb.evidenceTable"
    )
    val neptune = Vector("neptune.endpoint", "neptune.port")
    val vectors = Vector(
      "s3Vectors.vectorBucket",
      "s3Vectors.indexes.researchers",
      "s3Vectors.indexes.communities",
      "s3Vectors.indexes.abstracts",
      "s3Vectors.indexes.paths",
      "s3Vectors.indexes.topicInstitutions"
    )
    val models = Vector(
      "models.region",
      "models.embeddingModelId",
      "models.synthesisModelId",
      "models.verificationModelId"
    )
    val retrieval = Vector(
      "retrieval.graphLimit",
      "retrieval.vectorLimit",
      "retrieval.contextTokenBudget",
      "retrieval.fusionPolicyVersion"
    )
    val service = Vector("service.publicBaseUrl", "service.bindPort")
    val ragExpected = application ++ storage ++ neptune ++ vectors ++ models ++ retrieval
    val servicesExpected = ragExpected ++ service
    val ragMissing = problemsAny(Component.Rag, versionLine)
    assert(ragMissing.forall(_.kind == ProblemKind.Missing))
    assertResult(ragExpected.toSet)(ragMissing.map(_.path).toSet)
    assertResult(ragExpected.size)(ragMissing.size)
    val servicesMissing = problemsAny(Component.Services, versionLine)
    assertResult(servicesExpected.toSet)(servicesMissing.map(_.path).toSet)
    assertResult(servicesExpected.size)(servicesMissing.size)
    // Every report names the variable(s) that would supply the value.
    servicesMissing.foreach(p => assert(p.envVars.nonEmpty, p.path))
    // A file that lacks only the service values fails for Services and succeeds for Rag.
    assert(loadAny(Component.Rag, ragText).isRight)
    val onlyService = problemsAny(Component.Services, ragText)
    assertResult(service.toSet)(onlyService.map(_.path).toSet)
    // The other components' required paths are not listed.
    val other = Vector("matching.", "graph.", "bridge.")
    assert(!servicesMissing.exists(p => other.exists(p.path.startsWith)))
  }

  test("each component lists exactly its own missing values, and only those") {
    Component.values.foreach { c =>
      val ps = problemsAny(c, versionLine)
      val required = c.selected.filter(_.presence == Presence.Required).map(_.path)
      assertResult(required.toSet, c.wire)(ps.map(_.path).toSet)
      assert(ps.forall(_.kind == ProblemKind.Missing), c.wire)
    }
  }

  // ---- defaults apply only where the component uses the field -------------------------------------------

  test("the seven defaults apply only to a component that interprets the field") {
    assertResult(definedDefaults)(
      ConfigFields.all.filter(_.presence == Presence.Defaulted).map(_.path).toSet
    )
    Component.values.foreach { c =>
      val cfg = flatMapOf(c, minimal(c.wire), Map.empty[String, String])
      assertResult(definedDefaults.intersect(c.fieldPaths.toSet), c.wire)(
        cfg.keySet.intersect(definedDefaults)
      )
    }
    val h = hadoop().flatten.toMap
    assertResult("INFO")(h("application.logLevel"))
    assert(!h.contains("neptune.iamAuthEnabled"))
  }

  // ---- precedence, per component ---------------------------------------------------------------------------

  test("environment over file over defaults holds for every field of every component") {
    Component.values.foreach { c =>
      val base = flatMapOf(c, minimal(c.wire), Map.empty[String, String])
      // layer 1 over layer 2: every row of the component's table overrides the file
      EnvironmentTable.rows.filter(r => c.fieldPaths.contains(r.path)).foreach { row =>
        val sample = envSamples(row.path)
        val cfg = flatMapOf(c, minimal(c.wire), Map(row.envVar -> sample))
        assertResult(sample, c.wire + " " + row.envVar)(cfg(row.path))
        (cfg.keySet - row.path).foreach(p =>
          assertResult(base(p), c.wire + " " + row.envVar + " leaked into " + p)(cfg(p))
        )
      }
      // layer 2 over layer 3 and layer 1 over both, for each defaulted field the component uses
      c.fieldPaths.filter(definedDefaults.contains).foreach { path =>
        val row = EnvironmentTable.rows.find(_.path == path).get
        val (hocon, fileValue) = fileSamples(path)
        val withFile = minimal(c.wire) + "\n" + path + " = " + hocon + "\n"
        assertResult(fileValue, c.wire + " " + path)(
          flatMapOf(c, withFile, Map.empty[String, String])(path)
        )
        assertResult(envSamples(path), c.wire + " " + path)(
          flatMapOf(c, withFile, Map(row.envVar -> envSamples(path)))(path)
        )
        assertResult(envSamples(path), c.wire + " " + path)(
          flatMapOf(c, minimal(c.wire), Map(row.envVar -> envSamples(path)))(path)
        )
        assert(base(path) != fileValue && base(path) != envSamples(path), path)
      }
    }
  }

  test("the environment wins over an invalid file value, for a component that interprets it") {
    val badFile = hadoopText.replace(
      "rawBucket = \"example-bucket-placeholder-raw\"",
      "rawBucket = \"Bad Bucket\""
    )
    assert(loadAny(Component.Hadoop, badFile).isLeft)
    assertResult("env-bucket-raw")(
      hadoop(badFile, Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw")).rawBucket
    )
  }

  // ---- blank values --------------------------------------------------------------------------------------------

  test("a blank value of any relevant variable is an error naming it, for every component") {
    Component.values.foreach { c =>
      c.envVars.foreach { name =>
        Vector("", "   ").foreach { blank =>
          val ps = problemsAny(c, minimal(c.wire), Map(name -> blank))
          assertResult(1, c.wire + " " + name)(ps.size)
          assertResult(ProblemKind.Invalid)(ps.head.kind)
          assertResult(Vector(name))(ps.head.envVars)
          assert(ps.head.message.contains("empty or whitespace-only"))
        }
      }
    }
  }

  test("a blank alias or a blank canonical name is an error even if the other one has a value") {
    val canonicalBlank = problemsAny(
      Component.Hadoop,
      hadoopText,
      Map("SCHOLARCHAIN_RAW_BUCKET" -> "", "RAW_BUCKET" -> "env-bucket-raw")
    )
    assertResult(Vector(Vector("SCHOLARCHAIN_RAW_BUCKET")))(canonicalBlank.map(_.envVars))
    val aliasBlank = problemsAny(
      Component.Hadoop,
      hadoopText,
      Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw", "RAW_BUCKET" -> " ")
    )
    assertResult(Vector(Vector("RAW_BUCKET")))(aliasBlank.map(_.envVars))
  }

  test("a blank value of a variable the component does not use is ignored, for every component") {
    Component.values.foreach { c =>
      val unused = EnvironmentTable.names -- c.envVars
      val base = flatMapOf(c, minimal(c.wire), Map.empty[String, String])
      unused.foreach { name =>
        assertResult(base, c.wire + " " + name)(
          flatMapOf(c, minimal(c.wire), Map(name -> ""))
        )
        assertResult(base, c.wire + " " + name)(
          flatMapOf(c, minimal(c.wire), Map(name -> "  \t"))
        )
      }
    }
    // The same variable is an error for a component that does use it.
    assert(
      problemsAny(
        Component.Storage,
        storageText,
        Map("SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "")
      ).nonEmpty
    )
    assert(
      loadAny(Component.Hadoop, hadoopText, Map("SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "")).isRight
    )
  }

  test("unset and blank differ: unset falls through to the file, blank stops the load") {
    assertResult("example-bucket-placeholder-raw")(hadoop().rawBucket)
    assertResult("example-bucket-placeholder-raw")(
      hadoop(hadoopText, Map[String, String]("SCHOLARCHAIN_RAW_BUCKET" -> null)).rawBucket
    )
    assert(loadAny(Component.Hadoop, hadoopText, Map("SCHOLARCHAIN_RAW_BUCKET" -> "")).isLeft)
  }

  test("a blank string in the file is an error for an interpreted field and ignored otherwise") {
    val blankRaw =
      hadoopText.replace("rawBucket = \"example-bucket-placeholder-raw\"", "rawBucket = \"\"")
    val ps = problemsAny(Component.Hadoop, blankRaw)
    assertResult(Vector((ProblemKind.Invalid, "storage.rawBucket")))(ps.map(p => (p.kind, p.path)))
    // null is HOCON's unset, so a required field with null is plain missing.
    val nullRaw =
      hadoopText.replace("rawBucket = \"example-bucket-placeholder-raw\"", "rawBucket = null")
    assertResult(Vector((ProblemKind.Missing, "storage.rawBucket")))(
      problemsAny(Component.Hadoop, nullRaw).map(p => (p.kind, p.path))
    )
    // A blank string for a field of another component is not interpreted.
    val otherBlank =
      hadoopText + "neptune { endpoint = \"\" }\nmodels { embeddingModelId = \"  \" }\n"
    assert(loadAny(Component.Hadoop, otherBlank).isRight)
    assert(loadAny(Component.Rag, otherBlank).isLeft)
  }

  test("an unset variable of a defaulted field leaves the file or the default in force") {
    val h = hadoop(hadoopText, Map("SCHOLARCHAIN_LOG_LEVEL" -> "DEBUG"))
    assertResult(LogLevel.Debug)(h.application.logLevel)
    assertResult(LogLevel.Info)(hadoop().application.logLevel)
    assert(loadAny(Component.Hadoop, hadoopText, Map("SCHOLARCHAIN_LOG_LEVEL" -> " ")).isLeft)
  }

  // ---- canonical names, aliases, conflicts ------------------------------------------------------------------

  test("the canonical name wins as the documented name, and the alias is a fallback") {
    assertResult("env-bucket-raw")(
      hadoop(hadoopText, Map("RAW_BUCKET" -> "env-bucket-raw")).rawBucket
    )
    assertResult("env-bucket-raw")(
      hadoop(hadoopText, Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw")).rawBucket
    )
    assertResult("env-bucket-raw")(
      hadoop(
        hadoopText,
        Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw", "RAW_BUCKET" -> "env-bucket-raw")
      ).rawBucket
    )
    // Every alias is an unprefixed spelling of a SCHOLARCHAIN_ name.
    EnvironmentTable.rows.filter(_.isAlias).foreach { a =>
      assert(EnvironmentTable.rows.exists(r => !r.isAlias && r.path == a.path), a.envVar)
    }
  }

  test("a canonical name and an alias with different values conflict, naming both, no value") {
    val ps = problemsAny(
      Component.Hadoop,
      hadoopText,
      Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-one", "RAW_BUCKET" -> "env-bucket-two")
    )
    assertResult(Vector((ProblemKind.Conflict, "storage.rawBucket")))(ps.map(p => (p.kind, p.path)))
    assertResult(Vector("SCHOLARCHAIN_RAW_BUCKET", "RAW_BUCKET"))(ps.head.envVars)
    assert(!shown(ps).contains("env-bucket-one") && !shown(ps).contains("env-bucket-two"))
  }

  test("a conflict between variables the component does not use is not reported") {
    val env = Map(
      "SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "one.example.invalid",
      "NEPTUNE_ENDPOINT" -> "two.example.invalid"
    )
    assert(loadAny(Component.Hadoop, hadoopText, env).isRight)
    val ps = problemsAny(Component.Storage, storageText, env)
    assertResult(Vector((ProblemKind.Conflict, "neptune.endpoint")))(ps.map(p => (p.kind, p.path)))
  }

  // ---- unknown keys, per component ----------------------------------------------------------------------------------

  test("an unknown SCHOLARCHAIN_ name is reported for every component, a known one is not") {
    Component.values.foreach { c =>
      val ps =
        problemsAny(c, minimal(c.wire), Map("SCHOLARCHAIN_NOT_A_SETTING" -> "unique-sentinel-2"))
      assertResult(Vector((ProblemKind.Unknown, "$env")), c.wire)(ps.map(p => (p.kind, p.path)))
      assertResult(Vector("SCHOLARCHAIN_NOT_A_SETTING"))(ps.head.envVars)
      assert(!shown(ps).contains("unique-sentinel-2"))
    }
    // A variable of another component is known, and its value is not looked at.
    val other = Map(
      "SCHOLARCHAIN_NEPTUNE_PORT" -> "zq-not-a-port",
      "SCHOLARCHAIN_EMBEDDING_MODEL_ID" -> "AKIAIOSFODNN7EXAMPLE",
      "VECTOR_BUCKET" -> "Not A Bucket"
    )
    assertResult(hadoop())(hadoop(hadoopText, other))
  }

  test("a key outside the whole schema is unknown for every component, at any depth") {
    Component.values.foreach { c =>
      val ps = problemsAny(
        c,
        minimal(c.wire) + "extra.key = 1\napplication.bogus = 1\nneptune.deep.er = true\n"
      )
      assertResult(Set(ProblemKind.Unknown), c.wire)(ps.map(_.kind).toSet)
      assertResult(Set("extra", "application.bogus", "neptune.deep"), c.wire)(
        ps.map(_.path).toSet
      )
    }
  }

  test("a key that belongs to another component is known, so it is not an unknown key") {
    val withOthers = hadoopText + "neptune { port = 9101 }\nmatching { acceptThreshold = 0.8 }\n"
    assert(loadAny(Component.Hadoop, withOthers).isRight)
    // A typo of a key of another component is still outside the schema.
    val typo = hadoopText + "neptune { prot = 9101 }\n"
    assertResult(Vector((ProblemKind.Unknown, "neptune.prot")))(
      problemsAny(Component.Hadoop, typo).map(p => (p.kind, p.path))
    )
  }

  test("secret heuristics scan the whole file for every component") {
    Component.values.foreach { c =>
      val ps = problemsAny(
        c,
        minimal(
          c.wire
        ) + "bridge { parameters { apiToken = 1 } }\n" + "neptune { password = \"x\" }\n"
      )
      assert(ps.exists(_.kind == ProblemKind.Secret), c.wire + ": " + shown(ps))
    }
  }

  // ---- the full loader is unchanged -----------------------------------------------------------------------------------

  test("the full loader and Component.Application give the same result on a complete profile") {
    val viaLoader = ok(load(complete))
    val viaComponent = ConfigLoader.loadComponentText(
      Component.Application,
      complete,
      "test-config",
      Map.empty[String, String]
    ) match {
      case Right(c) => c
      case Left(ps) => throw new AssertionError(shown(ps))
    }
    assertResult(viaLoader)(viaComponent)
    assertResult(47)(viaLoader.flatten.size)
    // The environment overrides apply to the full loader as before.
    assertResult(9201)(loadComplete(Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9201")).neptune.port)
  }
}
