package scholarchain.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Loader behavior: version gate, all-errors-listed, blank values, strict coercion, unknown keys,
  * determinism, and isolation from the real environment.
  */
class ConfigLoaderSpec extends AnyFunSuite {

  private def fixture(name: String): String = resourceText("config/" + name)

  private val requiredPaths: Vector[String] =
    ConfigFields.all.filter(_.presence == Presence.Required).map(_.path)

  // ---- the complete placeholder file ------------------------------------------------------------

  test("the complete placeholder file loads with no environment, no AWS and no network") {
    val cfg = loadComplete()
    assertResult(ConfigVersions.V1)(cfg.configVersion)
    assertResult("example-policy-v0")(cfg.policyVersion)
    assertResult("example-fusion-v0")(cfg.fusionPolicyVersion)
    assertResult("example-bucket-placeholder-raw")(cfg.storage.rawBucket)
    assertResult("neptune.example.invalid")(cfg.neptune.endpoint)
    assertResult(0.8)(cfg.matching.acceptThreshold)
    assertResult(Some("scholarchain/example/service-auth-name-placeholder"))(
      cfg.secrets.serviceAuthSecretName
    )
    assertResult(
      Vector(BridgeParameter("example-parameter-a", 0.5), BridgeParameter("exampleParameterB", 3.0))
    )(
      cfg.bridge.parameters
    )
  }

  test("no AWS SDK is on the class path, so no test can reach AWS") {
    assertThrows[ClassNotFoundException](Class.forName("software.amazon.awssdk.regions.Region"))
    assertThrows[ClassNotFoundException](Class.forName("com.amazonaws.regions.Regions"))
  }

  test("every flattened path is a schema path and every schema path is flattened") {
    val cfg = loadComplete()
    assertResult(ConfigFields.all.map(_.path))(cfg.flatten.map(_._1))
    assertResult(47)(cfg.flatten.size)
  }

  test("the loader library is the pinned config 1.4.9 jar in both variants") {
    val location = classOf[com.typesafe.config.Config].getProtectionDomain.getCodeSource.getLocation
    assert(location.getPath.endsWith("config-1.4.9.jar"), location.getPath)
  }

  test("loadResource and loadFile give the same configuration as loadText") {
    val fromResource = ok(
      ConfigLoader.loadResource(
        getClass.getClassLoader,
        "config/complete-v1.example.conf",
        Map.empty[String, String]
      )
    )
    val tmp: Path = Files.createTempFile("scholarchain-config-test", ".conf")
    try {
      Files.write(tmp, complete.getBytes(StandardCharsets.UTF_8))
      val fromFile = ok(ConfigLoader.loadFile(tmp, Map.empty[String, String]))
      assertResult(loadComplete())(fromResource)
      assertResult(loadComplete())(fromFile)
    } finally Files.deleteIfExists(tmp)
  }

  test("a missing file and a missing resource are problems, not exceptions") {
    val missing = java.nio.file.Paths.get("definitely-not-here-scholarchain.conf")
    val ps = problems(ConfigLoader.loadFile(missing, Map.empty[String, String]))
    assertResult(Vector(ProblemKind.Syntax))(ps.map(_.kind))
    val rs = problems(
      ConfigLoader.loadResource(
        getClass.getClassLoader,
        "config/nope.conf",
        Map.empty[String, String]
      )
    )
    assertResult(Vector(ProblemKind.Syntax))(rs.map(_.kind))
  }

  // ---- version gate -----------------------------------------------------------------------------

  test("an unsupported version is the only problem, and no other field is interpreted") {
    val ps = problems(load(fixture("wrong-version.example.conf"), Map("SCHOLARCHAIN_BOGUS" -> "x")))
    assertResult(1)(ps.size)
    assertResult(ProblemKind.Version)(ps.head.kind)
    assertResult("configVersion")(ps.head.path)
    assert(ps.head.message.contains(ConfigVersions.V1))
    assert(!shown(ps).contains("not-a-number"))
    assert(!shown(ps).contains("scholarchain-config-v0"))
  }

  test("a missing version is the only problem") {
    val ps = problems(load(fixture("missing-version.example.conf")))
    assertResult(Vector((ProblemKind.Version, "configVersion")))(ps.map(p => (p.kind, p.path)))
  }

  test("a blank, null, numeric, near-miss or differently cased version is rejected") {
    val rest = complete.replace("configVersion = \"scholarchain-config-v1\"", "")
    val bad = Vector(
      "configVersion = \"\"",
      "configVersion = \"   \"",
      "configVersion = null",
      "configVersion = 1",
      "configVersion = true",
      "configVersion = [\"scholarchain-config-v1\"]",
      "configVersion = \"scholarchain-config-v1 \"",
      "configVersion = \"SCHOLARCHAIN-CONFIG-V1\"",
      "configVersion = \"scholarchain-config-v2\"",
      "configVersion = \"scholarchain-config-v10\""
    )
    bad.foreach { line =>
      val ps = problems(load(line + "\n" + rest))
      assertResult(Vector(ProblemKind.Version), line)(ps.map(_.kind))
    }
    assert(load("configVersion = \"scholarchain-config-v1\"\n" + rest).isRight)
  }

  test("the version cannot be set from the environment") {
    val ps = problems(
      load(
        fixture("wrong-version.example.conf"),
        Map("SCHOLARCHAIN_CONFIG_VERSION" -> ConfigVersions.V1)
      )
    )
    assertResult(Vector(ProblemKind.Version))(ps.map(_.kind))
  }

  // ---- all errors listed ------------------------------------------------------------------------

  test("a file with two values lists every other required path with its variable, and no value") {
    val ps = problems(load(fixture("missing-keys-v1.example.conf")))
    assert(ps.forall(_.kind == ProblemKind.Missing))
    val expected = requiredPaths.filterNot(Set("application.environment", "storage.rawBucket"))
    assertResult(expected.toSet)(ps.map(_.path).toSet)
    assertResult(expected.size)(ps.size)
    ps.foreach { p =>
      val spec = ConfigFields.all.find(_.path == p.path).get
      assertResult(spec.envVars, p.path)(p.envVars)
      assert(p.envVars.nonEmpty)
    }
    assert(!shown(ps).contains("example-env"))
    assert(!shown(ps).contains("example-bucket-placeholder-raw"))
  }

  test("an empty document lists every required path, including those with an alias variable") {
    val ps = problems(load("configVersion = \"scholarchain-config-v1\""))
    assertResult(requiredPaths.toSet)(ps.map(_.path).toSet)
    val raw = ps.find(_.path == "storage.rawBucket").get
    assertResult(Vector("SCHOLARCHAIN_RAW_BUCKET", "RAW_BUCKET"))(raw.envVars)
    // Defaulted and optional paths are never reported as missing.
    assert(!ps.exists(_.path == "service.pageSize"))
    assert(!ps.exists(_.path == "secrets.serviceAuthSecretName"))
  }

  test("problems of every kind are reported together, not one at a time") {
    val ps = problems(
      load(
        withLines(complete, "neptune.port = \"0.5x\"", "extra.key = 1", "storage.rawBucket = null"),
        Map("SCHOLARCHAIN_BOGUS" -> "x", "SCHOLARCHAIN_BRIDGE_MEASURE" -> badInput)
      )
    )
    val kinds = ps.map(_.kind).toSet
    assertResult(Set(ProblemKind.Invalid, ProblemKind.Unknown, ProblemKind.Missing))(kinds)
    assert(ps.exists(p => p.kind == ProblemKind.Unknown && p.path == "extra"))
    assert(
      ps.exists(p => p.kind == ProblemKind.Unknown && p.envVars == Vector("SCHOLARCHAIN_BOGUS"))
    )
    assert(ps.exists(p => p.kind == ProblemKind.Missing && p.path == "storage.rawBucket"))
    assert(ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "neptune.port"))
    assert(
      ps.exists(p =>
        p.kind == ProblemKind.Invalid && p.envVars == Vector("SCHOLARCHAIN_BRIDGE_MEASURE")
      )
    )
  }

  test("the bad-types fixture reports exactly its thirteen bad values and echoes none") {
    val ps = problems(load(fixture("bad-types-v1.example.conf")))
    assert(ps.forall(_.kind == ProblemKind.Invalid), shown(ps))
    assertResult(
      Set(
        "neptune.port",
        "service.bindPort",
        "matching.acceptThreshold",
        "matching.rejectThreshold",
        "matching.llmBandMin",
        "matching.llmBandMax",
        "matching.blockingMaxBlockSize",
        "retrieval.graphLimit",
        "graph.representativeWorkCap",
        "storage.rawBucket",
        "neptune.endpoint",
        "service.publicBaseUrl",
        "bridge.parameters"
      )
    )(ps.map(_.path).toSet)
    assertResult(13)(ps.size)
    Vector("0.5x", "Not A Bucket", "ftp://", "high", "70000", "10001", "1e999").foreach { v =>
      assert(!shown(ps).contains(v), "a message repeats " + v)
    }
  }

  test("a problem list is never accompanied by a partial configuration") {
    assert(load(fixture("bad-types-v1.example.conf")).isLeft)
    assert(load(fixture("blank-values-v1.example.conf")).isLeft)
  }

  // ---- blank values: unset is absent, an explicit blank is an error -----------------------------

  test("in the file a blank string is an error, a null is unset, for each interpreted field") {
    val ps = problems(load(fixture("blank-values-v1.example.conf")))
    // empty, whitespace and tab strings are errors; the explicit null is plain missing.
    assertResult(
      Set(
        (ProblemKind.Invalid, "storage.rawBucket"),
        (ProblemKind.Invalid, "storage.curatedBucket"),
        (ProblemKind.Invalid, "application.region"),
        (ProblemKind.Invalid, "matching.policyVersion"),
        (ProblemKind.Missing, "neptune.endpoint")
      )
    )(ps.map(p => (p.kind, p.path)).toSet)
    assertResult(5)(ps.size)
    ps.filter(_.kind == ProblemKind.Invalid).foreach { p =>
      assert(p.message.contains("empty or whitespace-only string in the file"), p.toString)
    }
  }

  test("a blank file value is an error for a defaulted and for an optional field too") {
    val a = problems(load(withLines(complete, "service.pageSize = \"\"")))
    assertResult(Vector((ProblemKind.Invalid, "service.pageSize")))(a.map(p => (p.kind, p.path)))
    val b = problems(load(withLines(complete, "secrets.serviceAuthSecretName = \"  \"")))
    assertResult(Vector((ProblemKind.Invalid, "secrets.serviceAuthSecretName")))(
      b.map(p => (p.kind, p.path))
    )
    // null is HOCON's unset: the default applies, and the optional field stays absent.
    assert(load(withLines(complete, "service.pageSize = null")).isRight)
  }

  test("a blank environment value is an error naming the variable, even with a blank file value") {
    val ps = problems(
      load(withLines(complete, "storage.rawBucket = \"\""), Map("SCHOLARCHAIN_RAW_BUCKET" -> "  "))
    )
    assertResult(Vector((ProblemKind.Invalid, "storage.rawBucket")))(ps.map(p => (p.kind, p.path)))
    assertResult(Vector("SCHOLARCHAIN_RAW_BUCKET"))(ps.head.envVars)
  }

  test("a null environment value is unset, not blank") {
    val env = Map[String, String]("SCHOLARCHAIN_RAW_BUCKET" -> null)
    assertResult(loadComplete())(ok(load(complete, env)))
  }

  // ---- strict coercion --------------------------------------------------------------------------

  private def envProblems(variable: String, value: String): Vector[ConfigProblem] =
    problems(load(complete, Map(variable -> value)))

  test("integer fields reject sign, space, leading zero, decimal point, hex, text and overflow") {
    Vector(
      "0.5x",
      "+5",
      "-5",
      " 5",
      "5 ",
      "05",
      "5.0",
      "0x10",
      "1e3",
      "five",
      "99999999999999999999"
    ).foreach { bad =>
      val ps = envProblems("SCHOLARCHAIN_NEPTUNE_PORT", bad)
      assertResult(Vector((ProblemKind.Invalid, "neptune.port")), bad)(
        ps.map(p => (p.kind, p.path))
      )
      assertResult(Vector("SCHOLARCHAIN_NEPTUNE_PORT"))(ps.head.envVars)
      assert(!shown(ps).contains(bad) || bad.trim.isEmpty, "the message must not echo the value")
    }
  }

  test("boolean fields accept exactly true and false") {
    Vector("yes", "no", "on", "off", "TRUE", "False", "1", "0", "t").foreach { bad =>
      val ps = envProblems("SCHOLARCHAIN_NEPTUNE_IAM_AUTH", bad)
      assertResult(Vector("neptune.iamAuthEnabled"), bad)(ps.map(_.path))
    }
    assertResult(true)(
      loadComplete(Map("SCHOLARCHAIN_NEPTUNE_IAM_AUTH" -> "true")).neptune.iamAuthEnabled
    )
    assertResult(false)(
      loadComplete(Map("SCHOLARCHAIN_NEPTUNE_IAM_AUTH" -> "false")).neptune.iamAuthEnabled
    )
  }

  test("decimal fields reject non-finite, malformed, negative-zero and out-of-range input") {
    val malformed = Vector(
      "0.5x",
      "NaN",
      "nan",
      "Infinity",
      "-Infinity",
      "1e999",
      ".5",
      "5.",
      "1,5",
      "0x1",
      "-0",
      "-0.0",
      "1.5",
      "-0.1",
      "2",
      "1.0000001"
    )
    malformed.foreach { bad =>
      val ps = envProblems("SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD", bad)
      assertResult(Vector("matching.acceptThreshold"), bad)(ps.map(_.path))
      // Short inputs such as ".5" are substrings of the rule text itself, so only longer ones are
      // meaningful here.
      if (bad.length > 3)
        assert(!shown(ps).contains(bad), "the message must not echo the value: " + bad)
    }
    Vector("0", "0.0", "1", "1.0", "0.5", "1e-1", "0.25").foreach { good =>
      // The reject threshold is lowered too, so only the form of the accept value is under test.
      val env = Map(
        "SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD" -> good,
        "SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD" -> "0"
      )
      assert(load(complete, env).isRight, good)
    }
  }

  test("non-finite and out-of-range thresholds in the FILE are rejected too") {
    Vector(
      "\"NaN\"",
      "\"Infinity\"",
      "1e999",
      "-0.5",
      "1.5",
      "\"0.5x\"",
      "true",
      "[0.5]",
      "{ a = 1 }"
    ).foreach { bad =>
      val ps = problems(load(withLines(complete, "matching.acceptThreshold = " + bad)))
      assertResult(Vector("matching.acceptThreshold"), bad)(ps.map(_.path))
    }
  }

  test("thresholds are ordered: rejectThreshold <= acceptThreshold and llmBandMin <= llmBandMax") {
    val reversed = problems(
      load(withLines(complete, "matching.rejectThreshold = 0.9", "matching.acceptThreshold = 0.5"))
    )
    assertResult(Vector("matching.rejectThreshold"))(reversed.map(_.path))
    val band =
      problems(load(withLines(complete, "matching.llmBandMin = 0.8", "matching.llmBandMax = 0.4")))
    assertResult(Vector("matching.llmBandMin"))(band.map(_.path))
    assert(
      load(
        withLines(complete, "matching.rejectThreshold = 0.5", "matching.acceptThreshold = 0.5")
      ).isRight
    )
  }

  test("a threshold may be 0 or 1 exactly") {
    val cfg =
      ok(load(withLines(complete, "matching.rejectThreshold = 0", "matching.acceptThreshold = 1")))
    assertResult(0.0)(cfg.matching.rejectThreshold)
    assertResult(1.0)(cfg.matching.acceptThreshold)
  }

  private val bounds: Vector[(String, String, Int, Int)] = Vector(
    ("SCHOLARCHAIN_NEPTUNE_PORT", "neptune.port", 1, 65535),
    ("SCHOLARCHAIN_SERVICE_BIND_PORT", "service.bindPort", 1, 65535),
    ("SCHOLARCHAIN_NEPTUNE_QUERY_TIMEOUT_MS", "neptune.queryTimeoutMs", 1, 600000),
    ("SCHOLARCHAIN_SERVICE_PAGE_SIZE", "service.pageSize", 1, 1000),
    ("SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE", "matching.blockingMaxBlockSize", 1, 1000000),
    (
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION",
      "matching.blockingMaxCandidatesPerMention",
      1,
      100000
    ),
    (
      "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION",
      "matching.blockingMaxContextKeysPerMention",
      1,
      10000
    ),
    ("SCHOLARCHAIN_RETRIEVAL_GRAPH_LIMIT", "retrieval.graphLimit", 1, 10000),
    ("SCHOLARCHAIN_RETRIEVAL_VECTOR_LIMIT", "retrieval.vectorLimit", 1, 10000),
    ("SCHOLARCHAIN_RETRIEVAL_CONTEXT_TOKEN_BUDGET", "retrieval.contextTokenBudget", 1, 1000000),
    ("SCHOLARCHAIN_GRAPH_REPRESENTATIVE_WORK_CAP", "graph.representativeWorkCap", 1, 1000),
    (
      "SCHOLARCHAIN_OPERATIONS_SYNCHRONOUS_DEADLINE_MS",
      "operations.synchronousDeadlineMs",
      1,
      600000
    ),
    ("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES", "operations.maxWorkflowRetries", 0, 10),
    ("SCHOLARCHAIN_OPERATIONS_MAX_CONCURRENT_LLM_CALLS", "operations.maxConcurrentLlmCalls", 1, 64)
  )

  test("bounded counts accept the bounds and reject one beyond them, from the environment") {
    bounds.foreach { case (variable, path, lo, hi) =>
      assertResult(lo.toString, path)(flat(loadComplete(Map(variable -> lo.toString)))(path))
      assertResult(hi.toString, path)(flat(loadComplete(Map(variable -> hi.toString)))(path))
      assertResult(Vector(path), path + " above")(
        envProblems(variable, (hi.toLong + 1).toString).map(_.path)
      )
      assertResult(Vector(path), path + " below")(
        envProblems(variable, (lo - 1).toString).map(_.path)
      )
    }
  }

  test("bounded counts are range checked in the file as well") {
    bounds.foreach { case (_, path, lo, hi) =>
      assertResult((hi + 1).toString) {
        val ps = problems(load(withLines(complete, path + " = " + (hi + 1))))
        assertResult(Vector(path), path)(ps.map(_.path))
        (hi + 1).toString
      }
      assert(load(withLines(complete, path + " = " + hi)).isRight, path)
      assert(load(withLines(complete, path + " = " + lo)).isRight, path)
    }
  }

  test("a number written as a decimal or in quotes is judged by the same text rule") {
    assert(load(withLines(complete, "neptune.port = 9101.0")).isLeft)
    assert(load(withLines(complete, "neptune.port = \"9101\"")).isRight)
    assert(load(withLines(complete, "neptune.iamAuthEnabled = \"true\"")).isRight)
    assert(load(withLines(complete, "neptune.iamAuthEnabled = yes")).isLeft)
  }

  test("name grammars reject whitespace, scheme, case and other shapes") {
    val cases = Vector(
      ("SCHOLARCHAIN_RAW_BUCKET", "Upper-Case"),
      ("SCHOLARCHAIN_RAW_BUCKET", "ab"),
      ("SCHOLARCHAIN_RAW_BUCKET", "192.168.0.1"),
      ("SCHOLARCHAIN_RAW_BUCKET", "has space"),
      ("SCHOLARCHAIN_RAW_BUCKET", "double..dot"),
      ("SCHOLARCHAIN_DYNAMODB_EVIDENCE_TABLE", "no"),
      ("SCHOLARCHAIN_DYNAMODB_EVIDENCE_TABLE", "has space"),
      ("SCHOLARCHAIN_VECTOR_INDEX_PATHS", "Upper"),
      ("SCHOLARCHAIN_NEPTUNE_ENDPOINT", "https://host.example.invalid"),
      ("SCHOLARCHAIN_NEPTUNE_ENDPOINT", "host.example.invalid:8182"),
      ("SCHOLARCHAIN_NEPTUNE_ENDPOINT", "host.example.invalid/path"),
      ("SCHOLARCHAIN_AWS_REGION", "US-EAST-1"),
      ("SCHOLARCHAIN_AWS_REGION", "x"),
      ("SCHOLARCHAIN_SERVICE_PUBLIC_BASE_URL", "ftp://host.example.invalid"),
      ("SCHOLARCHAIN_SERVICE_PUBLIC_BASE_URL", "https://host.example.invalid?q=1"),
      ("SCHOLARCHAIN_SERVICE_PUBLIC_BASE_URL", "https://host.example.invalid#f"),
      ("SCHOLARCHAIN_SERVICE_PUBLIC_BASE_URL", "no scheme.example.invalid"),
      ("SCHOLARCHAIN_EMBEDDING_MODEL_ID", "has space"),
      ("SCHOLARCHAIN_MATCHING_POLICY_VERSION", "has space"),
      ("SCHOLARCHAIN_LOG_LEVEL", "info"),
      ("SCHOLARCHAIN_LOG_LEVEL", "VERBOSE"),
      ("SCHOLARCHAIN_SERVICE_AUTH_SECRET_NAME", "has space")
    )
    cases.foreach { case (variable, bad) =>
      val ps = envProblems(variable, bad)
      assertResult(Vector(ProblemKind.Invalid), variable + "=" + bad)(ps.map(_.kind))
      assertResult(Vector(variable))(ps.head.envVars)
      assert(!shown(ps).contains(bad), variable)
    }
  }

  test("a list or object where a single value belongs is rejected") {
    assert(load(withLines(complete, "neptune.port = [9101]")).isLeft)
    assert(load(withLines(complete, "neptune.endpoint = { host = a }")).isLeft)
    assert(load(withLines(complete, "storage = \"flat\"")).isLeft)
  }

  // ---- unknown keys -----------------------------------------------------------------------------

  test("unknown SCHOLARCHAIN_ variables are reported, naming the variable and never the value") {
    val ps = problems(
      load(
        complete,
        Map(
          "SCHOLARCHAIN_NOT_A_SETTING" -> "unique-sentinel-1",
          "SCHOLARCHAIN_" -> "x",
          "SCHOLARCHAIN_RAW_BUCKETS" -> "y"
        )
      )
    )
    assertResult(Set(ProblemKind.Unknown))(ps.map(_.kind).toSet)
    assertResult(
      Set("SCHOLARCHAIN_NOT_A_SETTING", "SCHOLARCHAIN_", "SCHOLARCHAIN_RAW_BUCKETS")
    )(ps.flatMap(_.envVars).toSet)
    assert(!shown(ps).contains("unique-sentinel-1"))
  }

  test("unrelated environment variables are ignored, even when they look like credentials") {
    val env = Map(
      "PATH" -> "/usr/bin",
      "HOME" -> "/home/example",
      "AWS_ACCESS_KEY_ID" -> "AKIAIOSFODNN7EXAMPLE",
      "AWS_SECRET_ACCESS_KEY" -> "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
      "AWS_REGION" -> "us-east-1",
      "scholarchain_lower_case" -> "x",
      "XSCHOLARCHAIN_RAW_BUCKET" -> "x",
      "RAW_BUCKETS" -> "x"
    )
    assertResult(loadComplete())(ok(load(complete, env)))
  }

  test("unknown keys in the file are reported by path, at any depth") {
    val ps = problems(
      load(
        withLines(
          complete,
          "extra.key = 1",
          "storage.bogus = \"x\"",
          "neptune.deep.er = true",
          "topLevel = 1"
        )
      )
    )
    assertResult(Set(ProblemKind.Unknown))(ps.map(_.kind).toSet)
    assertResult(Set("extra", "storage.bogus", "neptune.deep", "topLevel"))(ps.map(_.path).toSet)
  }

  // ---- syntax, includes, substitution -------------------------------------------------------------

  test("a syntax error is a Syntax problem with no echo of the text") {
    val ps =
      problems(load("configVersion = \"scholarchain-config-v1\"\n{{{ sentinel-garbage-123 ]]]"))
    assertResult(Vector(ProblemKind.Syntax))(ps.map(_.kind))
    assert(!shown(ps).contains("sentinel-garbage-123"))
  }

  test("every form of include is rejected without reading a file or a URL") {
    val includes = Vector(
      "include \"other.conf\"",
      "include file(\"/definitely/not/here.conf\")",
      "include url(\"http://example.invalid/x.conf\")",
      "include classpath(\"scholarchain-defaults-v1.conf\")",
      "include required(file(\"/definitely/not/here.conf\"))"
    )
    includes.foreach { inc =>
      val ps = problems(load(inc + "\n" + complete))
      assertResult(Vector(ProblemKind.Syntax), inc)(ps.map(_.kind))
      assert(ps.head.message.contains("include"), inc)
    }
  }

  test("a substitution never resolves against the process environment") {
    // PATH is set in every process that can run this test.
    assert(sys.env.contains("PATH"))
    val ps = problems(load(withLines(complete, "application.environment = ${PATH}")))
    assertResult(Vector(ProblemKind.Syntax))(ps.map(_.kind))
    assert(ps.head.message.contains("unresolved substitution"))
    assert(!shown(ps).contains(sys.env("PATH")))
  }

  test("a substitution of the form the assignment shows is not an environment channel") {
    val ps = problems(
      load(
        withLines(complete, "storage.rawBucket = ${RAW_BUCKET}"),
        Map("RAW_BUCKET" -> "env-bucket-raw")
      )
    )
    assertResult(Vector(ProblemKind.Syntax))(ps.map(_.kind))
  }

  test("a substitution within the same file resolves, and an optional absent one is ignored") {
    val cfg = ok(
      load(
        withLines(
          complete,
          "storage.curatedBucket = ${storage.rawBucket}",
          "service.pageSize = ${?nothing.here}"
        )
      )
    )
    assertResult(cfg.storage.rawBucket)(cfg.storage.curatedBucket)
    assertResult(25)(cfg.service.pageSize)
  }

  // ---- isolation from the real environment -------------------------------------------------------

  test("the real process environment and system properties are never consulted") {
    assume(
      !sys.env.keys.exists(_.startsWith("SCHOLARCHAIN_")),
      "this proof needs a process with no SCHOLARCHAIN_ variable"
    )
    // With an empty injected map nothing comes from the environment, whatever the process has.
    val ps = problems(load("configVersion = \"scholarchain-config-v1\"", Map.empty[String, String]))
    assertResult(requiredPaths.toSet)(ps.map(_.path).toSet)
    // A system property that names a config path has no effect either.
    val key = "neptune.port"
    val before = System.getProperty(key)
    System.setProperty(key, "4242")
    try assertResult("9101")(flat(loadComplete())("neptune.port"))
    finally if (before == null) System.clearProperty(key) else System.setProperty(key, before)
    // The injected map is the only environment: the same map gives the same result every time.
    assertResult(loadComplete(Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9201")))(
      loadComplete(Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9201"))
    )
  }

  test(
    "the loader's classes name no API that reads the environment, properties or reference files"
  ) {
    val dir = new java.io.File(
      classOf[ScholarChainConfig].getProtectionDomain.getCodeSource.getLocation.toURI.getPath,
      "scholarchain/config"
    )
    val classes = dir.listFiles().toVector.filter(_.getName.endsWith(".class"))
    assert(classes.size > 10, "expected the config classes in " + dir)
    val forbidden = Vector(
      "getenv",
      "getProperty",
      "getProperties",
      "systemEnvironment",
      "systemEnvironmentOverrides",
      "systemProperties",
      "defaultReference",
      "defaultReferenceUnresolved",
      "defaultApplication",
      "defaultOverrides",
      "parseResourcesAnySyntax",
      "parseResources"
    )
    classes.foreach { f =>
      val text = new String(Files.readAllBytes(f.toPath), StandardCharsets.ISO_8859_1)
      forbidden.foreach(name => assert(!text.contains(name), f.getName + " references " + name))
    }
  }

  test("the loader does not modify the map it is given, and later changes do not alter a result") {
    val env = scala.collection.mutable.LinkedHashMap(
      "SCHOLARCHAIN_NEPTUNE_PORT" -> "9201",
      "PATH" -> "/usr/bin",
      "SCHOLARCHAIN_BOGUS" -> "x"
    )
    val before = env.toVector
    val result = load(complete, env)
    assertResult(before)(env.toVector)
    assert(result.isLeft)
    env.remove("SCHOLARCHAIN_BOGUS")
    val good = ok(load(complete, env))
    assertResult(Vector(("SCHOLARCHAIN_NEPTUNE_PORT", "9201"), ("PATH", "/usr/bin")))(env.toVector)
    env("SCHOLARCHAIN_NEPTUNE_PORT") = "1"
    assertResult(9201)(good.neptune.port)
  }

  // ---- determinism ------------------------------------------------------------------------------

  test("the same inputs give equal configurations and equal flat views") {
    val env = Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9201", "SCHOLARCHAIN_LOG_LEVEL" -> "DEBUG")
    val a = loadComplete(env)
    val b = loadComplete(env)
    assertResult(a)(b)
    assertResult(a.hashCode)(b.hashCode)
    assertResult(a.flatten)(b.flatten)
  }

  test("environment map order does not change the result or the problem list") {
    val pairs = Vector("SCHOLARCHAIN_A" -> "1", "SCHOLARCHAIN_B" -> "2", "SCHOLARCHAIN_C" -> "3")
    val forward = problems(load(complete, scala.collection.mutable.LinkedHashMap(pairs: _*)))
    val backward =
      problems(load(complete, scala.collection.mutable.LinkedHashMap(pairs.reverse: _*)))
    assertResult(forward)(backward)
  }

  test("file key order and window order do not change the configuration") {
    val reordered = complete.replace(
      "{ label = \"example-window-a\", startYear = 2001, endYear = 2005 }\n    { label = \"example-window-b\", startYear = 2006, endYear = 2010 }",
      "{ label = \"example-window-b\", endYear = 2010, startYear = 2006 }\n    { label = \"example-window-a\", endYear = 2005, startYear = 2001 }"
    )
    assert(reordered != complete)
    assertResult(loadComplete())(ok(load(reordered)))
  }

  test("downstream provenance fields come from the loaded configuration") {
    val cfg = loadComplete(Map("SCHOLARCHAIN_MATCHING_POLICY_VERSION" -> "env-policy-v0"))
    assertResult("scholarchain-config-v1")(cfg.configVersion)
    assertResult("env-policy-v0")(cfg.policyVersion)
    assertResult(cfg.graph.windows)(cfg.windows)
    assertResult(
      Vector(
        GraphWindow("example-window-a", 2001, 2005),
        GraphWindow("example-window-b", 2006, 2010)
      )
    )(
      cfg.windows
    )
  }
}
