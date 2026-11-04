package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.config._

import ConfigFixtures._

// Independent contract regressions of component-scoped configuration (work order 3F-TEST-2): quoted
// literal dotted keys (F1), and component isolation. Public API only: ConfigLoader.loadComponentText,
// Component, and the typed component configurations. Inline `example-*` text, injected maps only.
//
// 2.12 parity: this project (contractTests) is Scala 3 and cannot test core212; the shared tests of
// core carry that parity.
class ConfigComponentContractSpec extends AnyFunSuite {

  private val allComponents: Vector[Component[_]] = Component.values

  // ---- F1: quoted literal dotted keys ---------------------------------------------------------------------

  private def unknownProblems(ps: Vector[ConfigProblem]) = ps.filter(_.kind == ProblemKind.Unknown)

  test(
    "F1: a quoted literal key \"neptune.iamAuthEnabled\" is an actionable problem, not ignored"
  ) {
    val text = complete + "\n\"neptune.iamAuthEnabled\" = false\n"
    val ps = problemsOf(Component.Application, text)
    val hits = unknownProblems(ps).filter(p => (p.path + p.message).contains("iamAuthEnabled"))
    assert(hits.nonEmpty, ps.toString)
    // actionable: the message says the key is a literal dotted key and not a nested path
    assert(hits.exists(_.message.toLowerCase.contains("nested")), hits.toString)
    // it must not be treated as the nested override: the very same text without the quoted key loads,
    // and the problem is the key, not a value
    assert(ConfigLoader.loadText(complete, "contract-test", noEnv).isRight)
    // a value that would have changed the setting is not applied anywhere
    assert(ConfigLoader.loadText(text, "contract-test", noEnv).isLeft)
  }

  test("F1: a literal dotted key below a section (neptune { \"iam.authEnabled\" = false }) too") {
    val text = complete + "\nneptune { \"iam.authEnabled\" = false }\n"
    val ps = problemsOf(Component.Application, text)
    val hits = unknownProblems(ps).filter(p => (p.path + p.message).contains("iam.authEnabled"))
    assert(hits.nonEmpty, ps.toString)
    assert(hits.exists(_.message.toLowerCase.contains("nested")), hits.toString)
    // the other neptune values of the same section are still read normally
    assert(!ps.exists(p => p.path == "neptune.port"), ps.toString)
  }

  test("F1: a literal dotted key is rejected even when the nested spelling is also present") {
    val text =
      complete + "\nneptune { iamAuthEnabled = true }\n\"neptune.iamAuthEnabled\" = false\n"
    val ps = problemsOf(Component.Application, text)
    assert(unknownProblems(ps).exists(p => (p.path + p.message).contains("neptune.iamAuthEnabled")))
  }

  test("F1: any literal dotted key is rejected, a schema spelling or not, and never descended") {
    Seq(
      "\"neptune.port\" = 1",
      "\"storage.dynamodb.evidenceTable\" = \"example-x\"",
      "\"no.such.key\" = 1",
      "\"a.b\" { c = 1 }",
      "neptune { \"port.x\" = 1 }"
    ).foreach { fragment =>
      val ps = problemsOf(Component.Application, complete + "\n" + fragment + "\n")
      assert(unknownProblems(ps).exists(_.message.toLowerCase.contains("nested")), fragment + ps)
    }
  }

  test("F1: the rejection holds for every component, even inside another component's section") {
    allComponents.foreach { c =>
      val ps = problemsOf(c, complete + "\n\"neptune.iamAuthEnabled\" = false\n")
      assert(
        unknownProblems(ps).exists(p => (p.path + p.message).contains("iamAuthEnabled")),
        s"$c: $ps"
      )
    }
    // Hadoop does not interpret neptune, yet a literal dotted key inside it is not tolerated
    val inOther =
      problemsOf(Component.Hadoop, hadoopOnly + "\nneptune { \"iam.authEnabled\" = 1 }\n")
    assert(unknownProblems(inOther).exists(p => (p.path + p.message).contains("iam.authEnabled")))
  }

  test("F1: the value of a literal dotted key is not echoed, even when it looks like a secret") {
    val marker = "qzx-literal-key-sentinel-93"
    val ps = problemsOf(
      Component.Application,
      complete + "\n\"neptune.iamAuthEnabled\" = \"" + marker + "\"\n"
    )
    assert(!everything(ps).contains(marker), everything(ps))
    val key = "AKIA" + "IOSFODNN7" + "EXAMPLE"
    val ps2 = problemsOf(
      Component.Application,
      complete + "\n\"neptune.iamAuthEnabled\" = \"" + key + "\"\n"
    )
    assert(!everything(ps2).contains(key), everything(ps2))
    assert(ps2.exists(_.kind == ProblemKind.Secret), ps2.toString)
  }

  test("F1: the legitimate nested forms load and take effect") {
    // nested object
    val nested = okOf(Component.Application, complete + "\nneptune { iamAuthEnabled = false }\n")
    assertResult(false)(nested.neptune.iamAuthEnabled)
    assertResult(9301)(nested.neptune.port)
    // unquoted dotted key: HOCON itself reads it as nested
    val unquoted = okOf(Component.Application, complete + "\nneptune.iamAuthEnabled = false\n")
    assertResult(false)(unquoted.neptune.iamAuthEnabled)
    // an unquoted dotted key two levels deep
    val deep = okOf(
      Component.Application,
      complete + "\nstorage.dynamodb.evidenceTable = \"example-fixture-evidence-2\"\n"
    )
    assertResult("example-fixture-evidence-2")(deep.storage.dynamoDb.evidenceTable)
    // the default stands when nothing is written
    assertResult(true)(okOf(Component.Application, complete).neptune.iamAuthEnabled)
    // the environment still overrides a nested file value
    val overridden = okOf(
      Component.Application,
      complete + "\nneptune { iamAuthEnabled = false }\n",
      Map("SCHOLARCHAIN_NEPTUNE_IAM_AUTH" -> "true")
    )
    assertResult(true)(overridden.neptune.iamAuthEnabled)
  }

  // ---- component isolation: Hadoop ------------------------------------------------------------------------------

  test("component table: the project's documented sets are what the code interprets") {
    assertResult(componentSections.map(_._1))(
      allComponents.map(_.wire)
    )
    allComponents.foreach { c =>
      val wire = c.wire
      val expected = requiredPathsAndDefaults.filter(interpretedBy(wire, _))
      assertResult(expected.sorted, wire)(c.fieldPaths.sorted)
    }
  }

  // The 47 schema paths: the 39 required ones, the 7 defaulted, and the one optional (19 D4).
  private val requiredPathsAndDefaults: Vector[String] =
    requiredPaths ++ Vector(
      "application.logLevel",
      "neptune.iamAuthEnabled",
      "neptune.queryTimeoutMs",
      "service.pageSize",
      "operations.synchronousDeadlineMs",
      "operations.maxWorkflowRetries",
      "operations.maxConcurrentLlmCalls",
      "secrets.serviceAuthSecretName"
    )

  test(
    "Hadoop loads from the version, the application section, two buckets and the three blocking bounds"
  ) {
    val h = okOf(Component.Hadoop, hadoopOnly, noEnv)
    assertResult(BlockingBounds(13, 9, 7))(h.blocking)
    assertResult(V1)(h.configVersion)
    assertResult("example-fixture-raw")(h.rawBucket)
    assertResult("example-fixture-curated")(h.curatedBucket)
    assertResult("example-fixture-env")(h.application.environment)
    assertResult("zz-example-1")(h.application.region)
    assertResult("INFO")(h.application.logLevel.wire)
    // the typed configuration lists exactly the Hadoop fields, in schema order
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
    )(h.flatten.map(_._1))
    // and the whole file would not load for the application: the other sections are required there
    assert(ConfigLoader.loadText(hadoopOnly, "contract-test", noEnv).isLeft)
  }

  test("Hadoop with only a version reports exactly its seven missing values, none of another's") {
    val ps = problemsOf(Component.Hadoop, "configVersion = \"scholarchain-config-v1\"\n")
    assertResult(
      Vector(
        "application.environment",
        "application.region",
        "matching.blockingMaxBlockSize",
        "matching.blockingMaxCandidatesPerMention",
        "matching.blockingMaxContextKeysPerMention",
        "storage.curatedBucket",
        "storage.rawBucket"
      )
    )(ps.map(_.path).sorted)
    assert(ps.forall(_.kind == ProblemKind.Missing), ps.toString)
    assert(ps.forall(_.envVars.nonEmpty), ps.toString)
    assert(!everything(ps).contains("NEPTUNE"), everything(ps))
    assert(!everything(ps).contains("MODEL"), everything(ps))
  }

  test("Hadoop can be fed entirely through the environment") {
    val h = okOf(
      Component.Hadoop,
      "configVersion = \"scholarchain-config-v1\"\n",
      Map(
        "SCHOLARCHAIN_ENVIRONMENT" -> "example-env-only",
        "SCHOLARCHAIN_AWS_REGION" -> "zz-example-2",
        "SCHOLARCHAIN_RAW_BUCKET" -> "example-env-raw",
        "SCHOLARCHAIN_CURATED_BUCKET" -> "example-env-curated",
        "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE" -> "21",
        "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION" -> "22",
        "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION" -> "23"
      )
    )
    assertResult(BlockingBounds(21, 22, 23))(h.blocking)
    assertResult("example-env-raw")(h.rawBucket)
    assertResult("example-env-curated")(h.curatedBucket)
    assertResult("zz-example-2")(h.application.region)
  }

  test("the same Hadoop-only text fails for Rag, Services and Storage, each listing its own gaps") {
    val provided =
      Set(
        "application.environment",
        "application.region",
        "storage.rawBucket",
        "storage.curatedBucket",
        "matching.blockingMaxBlockSize",
        "matching.blockingMaxCandidatesPerMention",
        "matching.blockingMaxContextKeysPerMention"
      )
    Seq[Component[_]](Component.Rag, Component.Services, Component.Storage).foreach { c =>
      val wire = c.wire
      val ps = problemsOf(c, hadoopOnly)
      val expected = requiredPaths.filter(p => interpretedBy(wire, p) && !provided.contains(p))
      assert(expected.nonEmpty, wire)
      assertResult(expected.sorted, s"$wire: $ps")(ps.map(_.path).sorted)
      assert(ps.forall(_.kind == ProblemKind.Missing), ps.toString)
      // exactly its own: nothing outside its sections, and nothing that Hadoop supplied
      assert(ps.forall(p => interpretedBy(wire, p.path)), ps.toString)
      assert(ps.forall(p => !provided.contains(p.path)), ps.toString)
    }
    // spot checks that make the distinction concrete
    val storage = problemsOf(Component.Storage, hadoopOnly).map(_.path).toSet
    assert(storage.contains("neptune.port") && storage.contains("s3Vectors.vectorBucket"))
    assert(!storage.exists(_.startsWith("models.")) && !storage.exists(_.startsWith("service.")))
    val rag = problemsOf(Component.Rag, hadoopOnly).map(_.path).toSet
    assert(rag.contains("models.embeddingModelId") && rag.contains("retrieval.graphLimit"))
    assert(!rag.exists(_.startsWith("service.")))
    val services = problemsOf(Component.Services, hadoopOnly).map(_.path).toSet
    assert(services.contains("service.bindPort") && services.contains("models.region"))
    // none of them names a value only another component uses
    Seq("matching.", "graph.", "bridge.").foreach { prefix =>
      assert(!storage.exists(_.startsWith(prefix)), prefix)
      assert(!rag.exists(_.startsWith(prefix)), prefix)
      assert(!services.exists(_.startsWith(prefix)), prefix)
    }
  }

  test(
    "every component loads from the one complete profile, and a profile may hold every section"
  ) {
    assert(ConfigLoader.loadText(complete, "contract-test", noEnv).isRight)
    allComponents.foreach(c => okOf(c, complete))
    val rag = okOf(Component.Rag, complete)
    assertResult("example-fixture-fusion-0")(rag.fusionPolicyVersion)
    assertResult("example-fixture-embedding-model")(rag.models.embeddingModelId)
    val spark = okOf(Component.SparkAnalytics, complete)
    assertResult("example-fixture-policy-0")(spark.policyVersion)
    assertResult(Vector("example-window-a", "example-window-b"))(spark.windows.map(_.label))
    val er = okOf(Component.EntityResolution, complete)
    assertResult(0.77)(er.matching.acceptThreshold)
    val services = okOf(Component.Services, complete)
    assertResult(9302)(services.service.bindPort)
    assertResult(None)(services.secrets.serviceAuthSecretName)
  }

  test("each typed configuration carries exactly its component's fields") {
    allComponents.foreach { c =>
      val wire = c.wire
      val flat = c match {
        case Component.Application      => okOf(Component.Application, complete).flatten
        case Component.Hadoop           => okOf(Component.Hadoop, complete).flatten
        case Component.EntityResolution => okOf(Component.EntityResolution, complete).flatten
        case Component.SparkAnalytics   => okOf(Component.SparkAnalytics, complete).flatten
        case Component.Storage          => okOf(Component.Storage, complete).flatten
        case Component.Rag              => okOf(Component.Rag, complete).flatten
        case Component.Services         => okOf(Component.Services, complete).flatten
        case _                          => fail("an undocumented component: " + c)
      }
      assertResult(c.fieldPaths.toSet, wire)(flat.map(_._1).toSet)
      assert(flat.forall(p => interpretedBy(wire, p._1)), wire)
    }
  }

  test("HadoopConfig exposes no Neptune, model, retrieval, S3 Vectors, service or secret member") {
    // the paired positive checks keep the negative ones honest: they fail only for the missing member
    assertCompiles("(null: HadoopConfig).rawBucket")
    assertCompiles("(null: HadoopConfig).curatedBucket")
    assertCompiles("(null: HadoopConfig).application")
    assertCompiles("(null: HadoopConfig).blocking.maxContextKeysPerMention")
    assertDoesNotCompile("(null: HadoopConfig).neptune")
    assertDoesNotCompile("(null: HadoopConfig).models")
    assertDoesNotCompile("(null: HadoopConfig).retrieval")
    assertDoesNotCompile("(null: HadoopConfig).s3Vectors")
    assertDoesNotCompile("(null: HadoopConfig).service")
    assertDoesNotCompile("(null: HadoopConfig).secrets")
    assertDoesNotCompile("(null: HadoopConfig).operations")
    assertDoesNotCompile("(null: HadoopConfig).storage")
    assertDoesNotCompile("(null: HadoopConfig).graphBucket")
    assertDoesNotCompile("(null: HadoopConfig).matching")
    assertDoesNotCompile("(null: HadoopConfig).fusionPolicyVersion")
    // the same through reflection on the public methods, in case a member is added another way
    val names = classOf[HadoopConfig].getMethods.map(_.getName).toSet
    Seq(
      "neptune",
      "models",
      "retrieval",
      "s3Vectors",
      "service",
      "secrets",
      "operations",
      "storage",
      "graphBucket",
      "ragBucket",
      "matching",
      "graph",
      "bridge"
    ).foreach(n => assert(!names.contains(n), s"HadoopConfig has a member named $n"))
    assert(names.contains("rawBucket") && names.contains("curatedBucket"))
    assert(names.contains("blocking"))
  }

  // ---- unknown keys and other components' keys --------------------------------------------------------------------

  test("unknown keys are still rejected for every component, at the top and inside a section") {
    allComponents.foreach { c =>
      val top = problemsOf(c, complete + "\nextraSection { a = 1 }\n")
      assert(unknownProblems(top).exists(_.path.startsWith("extraSection")), s"$c: $top")
      val nested = problemsOf(c, edit(complete, "port = 9301", "port = 9301\n  prot = 9"))
      assert(unknownProblems(nested).exists(_.path == "neptune.prot"), s"$c: $nested")
      val inOwn = problemsOf(c, edit(complete, "rawBucket = ", "rawBucketTypo = 1\n  rawBucket = "))
      assert(unknownProblems(inOwn).exists(_.path == "storage.rawBucketTypo"), s"$c: $inOwn")
    }
  }

  test("other components' keys are known and ignored for Hadoop: absent, blank or of any type") {
    // blank, wrong type, and out of range values in sections Hadoop does not interpret
    val other = hadoopOnly +
      """neptune { port = "not-a-port-example", endpoint = "" }
        |models { embeddingModelId = 12 }
        |retrieval { graphLimit = [1, 2] }
        |s3Vectors { vectorBucket = "Not.A.Vector.Bucket" }
        |service { bindPort = false }
        |matching { acceptThreshold = "high" }
        |graph { windows = "none" }
        |""".stripMargin
    val h = okOf(Component.Hadoop, other)
    assertResult("example-fixture-raw")(h.rawBucket)
    // the same text is rejected where those sections are interpreted
    val storage = problemsOf(Component.Storage, other).map(_.path).toSet
    assert(storage.contains("neptune.port"), storage.toString)
    val application = problemsOf(Component.Application, other).map(_.path).toSet
    assert(application.contains("service.bindPort"), application.toString)
    // an object in another component's section may also be a non-object: it is known, not judged
    okOf(Component.Hadoop, hadoopOnly + "neptune = 5\nmodels = \"x\"\n")
  }

  test(
    "the one file may contain Hadoop-irrelevant keys, but a key outside the schema never passes"
  ) {
    val withOther = hadoopOnly + "neptune { port = 9301 }\nneptune { notAKey = 1 }\n"
    val ps = problemsOf(Component.Hadoop, withOther)
    assertResult(Vector("neptune.notAKey"))(unknownProblems(ps).map(_.path))
  }

  test("a secret-shaped value in another component's section is still reported, without echo") {
    val key = "AKIA" + "IOSFODNN7" + "EXAMPLE"
    val text = hadoopOnly + "neptune { endpoint = \"" + key + "\" }\n"
    val ps = problemsOf(Component.Hadoop, text)
    assert(ps.exists(_.kind == ProblemKind.Secret), ps.toString)
    assert(!everything(ps).contains(key), everything(ps))
    // a secret-NAMED key in another section is reported without echoing its value either
    val value = "plainlookingvalue-component-unique-q7"
    val ps2 = problemsOf(Component.Hadoop, hadoopOnly + "models { password = \"" + value + "\" }\n")
    assert(ps2.exists(_.kind == ProblemKind.Secret), ps2.toString)
    assert(!everything(ps2).contains(value), everything(ps2))
  }

  test("component loaders also take a file and a resource, with the same result as text") {
    import java.nio.charset.StandardCharsets
    import java.nio.file.Files
    val dir = Files.createTempDirectory("scholarchain-contract-component")
    val file = dir.resolve("hadoop.example.conf")
    try {
      Files.write(file, hadoopOnly.getBytes(StandardCharsets.UTF_8))
      val fromFile = ConfigLoader.loadComponentFile(Component.Hadoop, file, noEnv)
      assertResult(okOf(Component.Hadoop, hadoopOnly))(fromFile.toOption.get)
      val fromResource = ConfigLoader.loadComponentResource(
        Component.Hadoop,
        getClass.getClassLoader,
        "contracts/no-such-hadoop-config.conf",
        noEnv
      )
      assert(fromResource.isLeft)
      assertResult(Vector(ProblemKind.Syntax))(fromResource.left.toOption.get.map(_.kind))
      val missing =
        ConfigLoader.loadComponentFile(Component.Hadoop, dir.resolve("absent.conf"), noEnv)
      assertResult(Vector(ProblemKind.Syntax))(missing.left.toOption.get.map(_.kind))
      assert(ConfigLoader.loadComponentText(Component.Hadoop, null, "x", noEnv).isLeft)
    } finally {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
    }
  }

  test("a version problem is still reported alone for a component load") {
    val ps =
      problemsOf(Component.Hadoop, "configVersion = \"scholarchain-config-v2\"\nbroken { x = 1 }\n")
    assertResult(Vector(ProblemKind.Version))(ps.map(_.kind))
  }

  // ---- 19 D4: the three blocking bounds (work order 4E-TEST-CONTRACTS-B) ----------------------------

  private val contextKeysPath = "matching.blockingMaxContextKeysPerMention"
  private val contextKeysVar = "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"

  /** (path, file key, canonical variable, upper bound) of the three D4 blocking fields. */
  private val blockingFields: Vector[(String, String, String, Int)] = Vector(
    (
      "matching.blockingMaxBlockSize",
      "blockingMaxBlockSize",
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE",
      1000000
    ),
    (
      "matching.blockingMaxCandidatesPerMention",
      "blockingMaxCandidatesPerMention",
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION",
      100000
    ),
    (contextKeysPath, "blockingMaxContextKeysPerMention", contextKeysVar, 10000)
  )

  private val fileValues = Map(
    "blockingMaxBlockSize" -> "13",
    "blockingMaxCandidatesPerMention" -> "9",
    "blockingMaxContextKeysPerMention" -> "7"
  )

  /** `text` with the one line `  <key> = <value>` of the matching section removed. */
  private def without(text: String, key: String): String =
    edit(text, "  " + key + " = " + fileValues(key) + "\n", "")

  private def withValue(text: String, key: String, value: String): String =
    edit(text, "  " + key + " = " + fileValues(key) + "\n", "  " + key + " = " + value + "\n")

  private val affected: Vector[Component[_]] =
    Vector(Component.Application, Component.EntityResolution, Component.Hadoop)
  private val unaffected: Vector[Component[_]] =
    Vector(Component.SparkAnalytics, Component.Storage, Component.Rag, Component.Services)

  test("D4: a v1 file without the new field is rejected by Application, EntityResolution, Hadoop") {
    val v1Without = without(complete, "blockingMaxContextKeysPerMention")
    assert(v1Without.startsWith("configVersion = \"scholarchain-config-v1\""))
    affected.foreach { c =>
      val ps = problemsOf(c, v1Without)
      assertResult(Vector(contextKeysPath), s"$c: $ps")(ps.map(_.path))
      assertResult(Vector(ProblemKind.Missing), s"$c")(ps.map(_.kind))
      assert(ps.head.envVars.contains(contextKeysVar), ps.toString)
    }
    assert(ConfigLoader.loadText(v1Without, "contract-test", noEnv).isLeft)
    // and the Hadoop-only text without it too
    val hadoopWithout = without(hadoopOnly, "blockingMaxContextKeysPerMention")
    assertResult(Vector(contextKeysPath))(problemsOf(Component.Hadoop, hadoopWithout).map(_.path))
  }

  test("D4: the same v1 file still loads for SparkAnalytics, Storage, Rag and Services") {
    val v1Without = without(complete, "blockingMaxContextKeysPerMention")
    unaffected.foreach { c =>
      assertResult(okOf(c, complete), s"$c")(okOf(c, v1Without))
      assert(!c.fieldPaths.contains(contextKeysPath), s"$c")
    }
  }

  test("D4: Component.Hadoop interprets exactly the six D4 paths and no other matching field") {
    val sections = componentSections.find(_._1 == "hadoop").get._2
    assertResult(
      Vector(
        "application",
        "storage.rawBucket",
        "storage.curatedBucket",
        "matching.blockingMaxBlockSize",
        "matching.blockingMaxCandidatesPerMention",
        "matching.blockingMaxContextKeysPerMention"
      )
    )(sections)
    assertResult(blockingFields.map(_._1).sorted)(
      Component.Hadoop.fieldPaths.filter(_.startsWith("matching.")).sorted
    )
    assertResult(
      Vector("application.environment", "application.region", "application.logLevel"),
      "application fields"
    )(Component.Hadoop.fieldPaths.filter(_.startsWith("application.")))
    // every other matching field is ignored by Hadoop, in the file and in the environment
    val otherMatching = hadoopOnly +
      """matching {
        |  policyVersion = 12
        |  acceptThreshold = "high"
        |  rejectThreshold = -4
        |  llmBandMin = []
        |  llmBandMax = {}
        |}
        |""".stripMargin
    assertResult(BlockingBounds(13, 9, 7))(okOf(Component.Hadoop, otherMatching).blocking)
    val env = Map(
      "SCHOLARCHAIN_MATCHING_POLICY_VERSION" -> "",
      "SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD" -> "not-a-number"
    )
    assertResult(BlockingBounds(13, 9, 7))(okOf(Component.Hadoop, hadoopOnly, env).blocking)
    // EntityResolution interprets the whole matching section, so the same text fails there
    assert(
      problemsOf(
        Component.EntityResolution,
        complete + otherMatching.drop(hadoopOnly.length)
      ).nonEmpty
    )
  }

  test("D4: each blocking field absent is Missing for every affected component, with no default") {
    blockingFields.foreach { case (path, key, envVar, _) =>
      affected.foreach { c =>
        val ps = problemsOf(c, without(complete, key))
        assertResult(Vector(path), s"$c $path")(ps.map(_.path))
        assertResult(Vector(ProblemKind.Missing), s"$c $path")(ps.map(_.kind))
        assert(ps.head.envVars.contains(envVar), ps.toString)
      }
      // the environment can supply it, and that is the only other layer
      val h = okOf(Component.Hadoop, without(hadoopOnly, key), Map(envVar -> "5"))
      assert(h.flatten.contains(path -> "5"), h.flatten.toString)
      // no documented default exists for it
      val documented = ConfigDefaults.documented(V1) match {
        case Right(pairs) => pairs.map(_._1).toSet
        case Left(ps)     => fail(ps.mkString(" | "))
      }
      assert(!documented.contains(path), path)
    }
  }

  test("D4: each blocking field at 0, at 1, at the end of its range and one past it") {
    blockingFields.foreach { case (path, key, envVar, max) =>
      Vector(
        "0" -> false,
        "-1" -> false,
        "1" -> true,
        max.toString -> true,
        (max + 1).toString -> false
      )
        .foreach { case (value, loads) =>
          affected.foreach { c =>
            val text = withValue(complete, key, value)
            ConfigLoader.loadComponentText(c, text, "contract-test", noEnv) match {
              case Right(_) => assert(loads, s"$c $path=$value loaded")
              case Left(ps) =>
                assert(!loads, s"$c $path=$value: $ps")
                assertResult(Vector(path), s"$c $path=$value")(ps.map(_.path))
                assertResult(Vector(ProblemKind.Invalid), s"$c $path=$value")(ps.map(_.kind))
            }
          }
          // the same through the environment, over a valid file value
          ConfigLoader.loadComponentText(
            Component.Hadoop,
            hadoopOnly,
            "contract-test",
            Map(envVar -> value)
          ) match {
            case Right(h) =>
              assert(loads, s"env $path=$value loaded")
              assert(h.flatten.contains(path -> value), h.flatten.toString)
            case Left(ps) =>
              assert(!loads, s"env $path=$value: $ps")
              assertResult(Vector(path))(ps.map(_.path))
          }
        }
      val top = okOf(Component.Hadoop, withValue(hadoopOnly, key, max.toString))
      assert(top.flatten.contains(path -> max.toString))
    }
  }

  test("D4: the new field is typed through MatchingConfig and BlockingBounds, each its own value") {
    val app = okOf(Component.Application, complete)
    assertResult(7)(app.matching.blockingMaxContextKeysPerMention)
    assertResult(13)(app.matching.blockingMaxBlockSize)
    assertResult(9)(app.matching.blockingMaxCandidatesPerMention)
    val er = okOf(Component.EntityResolution, complete)
    assertResult(7)(er.matching.blockingMaxContextKeysPerMention)
    val h = okOf(Component.Hadoop, complete)
    assertResult(BlockingBounds(13, 9, 7))(h.blocking)
    assertResult(h.blocking)(okOf(Component.Hadoop, hadoopOnly).blocking)
  }
}
