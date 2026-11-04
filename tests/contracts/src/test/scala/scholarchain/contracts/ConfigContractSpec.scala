package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.config._

// Contract tests of scholarchain.config.ConfigLoader through its public API. Every environment is an
// injected Map, and every configuration text is an inline string owned by this project, built from
// `example-*` placeholders. Nothing here names a real AWS resource, and no test sets a real
// environment variable.
class ConfigContractSpec extends AnyFunSuite {

  private val V1 = "scholarchain-config-v1"

  // A complete configuration of this project's own placeholders. Defaulted fields are omitted.
  private val complete: String =
    """configVersion = "scholarchain-config-v1"
      |application {
      |  environment = "example-contract-env"
      |  region = "zz-example-1"
      |}
      |storage {
      |  rawBucket = "example-contract-raw"
      |  curatedBucket = "example-contract-curated"
      |  graphBucket = "example-contract-graph"
      |  ragBucket = "example-contract-rag"
      |  dynamodb {
      |    researcherMetricsTable = "example-contract-metrics"
      |    coauthorEdgeTable = "example-contract-edges"
      |    evidenceTable = "example-contract-evidence"
      |  }
      |}
      |neptune {
      |  endpoint = "neptune.example.invalid"
      |  port = 9301
      |}
      |s3Vectors {
      |  vectorBucket = "example-contract-vectors"
      |  indexes {
      |    researchers = "example-contract-idx-researchers"
      |    communities = "example-contract-idx-communities"
      |    abstracts = "example-contract-idx-abstracts"
      |    paths = "example-contract-idx-paths"
      |    topicInstitutions = "example-contract-idx-topics"
      |  }
      |}
      |service {
      |  publicBaseUrl = "https://api.example.invalid/contract"
      |  bindPort = 9302
      |}
      |models {
      |  region = "zz-example-1"
      |  embeddingModelId = "example-contract-embedding-model"
      |  synthesisModelId = "example-contract-synthesis-model"
      |  verificationModelId = "example-contract-verification-model"
      |}
      |matching {
      |  policyVersion = "example-contract-policy-0"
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
      |  fusionPolicyVersion = "example-contract-fusion-0"
      |}
      |graph {
      |  windows = [
      |    { label = "example-window-b", startYear = 2011, endYear = 2015 }
      |    { label = "example-window-a", startYear = 2001, endYear = 2010 }
      |  ]
      |  representativeWorkCap = 4
      |}
      |bridge {
      |  measure = "example-contract-bridge"
      |  parameters {
      |    example-b = 2
      |    example-a = 0.25
      |  }
      |}
      |""".stripMargin

  // The 39 required paths: 47 fields, minus 7 with a documented default, minus 1 optional name.
  // 19 D4 added matching.blockingMaxContextKeysPerMention, required with no default.
  private val requiredPaths: Vector[String] = Vector(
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

  private val noEnv: Map[String, String] = Map.empty

  private def load(text: String, env: Map[String, String] = noEnv) =
    ConfigLoader.loadText(text, "contract-test", env)

  private def ok(text: String, env: Map[String, String] = noEnv): ScholarChainConfig =
    load(text, env) match {
      case Right(c) => c
      case Left(ps) => fail("expected a configuration but got: " + ps.mkString(" | "))
    }

  private def problems(text: String, env: Map[String, String] = noEnv): Vector[ConfigProblem] =
    load(text, env) match {
      case Left(ps) => ps
      case Right(_) => fail("expected problems but the configuration loaded")
    }

  private def everything(ps: Vector[ConfigProblem]): String =
    ps.flatMap(p => Vector(p.toString, p.message, p.path) ++ p.envVars).mkString("\n")

  private def edit(from: String, to: String): String = {
    val i = complete.indexOf(from)
    assert(i >= 0, s"fragment not found: $from")
    assert(complete.indexOf(from, i + 1) < 0, s"fragment occurs twice: $from")
    complete.substring(0, i) + to + complete.substring(i + from.length)
  }

  // ---- baseline ----------------------------------------------------------------------------------------

  test("the project's own complete placeholder text loads with an empty injected environment") {
    val c = ok(complete)
    assertResult(V1)(c.configVersion)
    assertResult("example-contract-env")(c.application.environment)
    assertResult("example-contract-raw")(c.storage.rawBucket)
    assertResult(9301)(c.neptune.port)
    assertResult("example-contract-policy-0")(c.policyVersion)
    assertResult("example-contract-fusion-0")(c.fusionPolicyVersion)
    assertResult(0.77)(c.matching.acceptThreshold)
    assertResult(None)(c.secrets.serviceAuthSecretName)
    // windows are held in a deterministic order, whatever order the file lists them in
    assertResult(Vector("example-window-a", "example-window-b"))(c.windows.map(_.label))
    assertResult(Vector("example-a", "example-b"))(c.bridge.parameters.map(_.name))
  }

  test(
    "documented defaults apply to exactly the defaulted fields, and to no environment-specific one"
  ) {
    val c = ok(complete)
    assertResult("INFO")(c.application.logLevel.wire)
    assertResult(true)(c.neptune.iamAuthEnabled)
    assertResult(10000)(c.neptune.queryTimeoutMs)
    assertResult(25)(c.service.pageSize)
    assertResult(20000)(c.operations.synchronousDeadlineMs)
    assertResult(1)(c.operations.maxWorkflowRetries)
    assertResult(4)(c.operations.maxConcurrentLlmCalls)
    val flat = c.flatten.toMap
    assertResult(47)(flat.size)
    val defaulted = ConfigDefaults.documented(V1) match {
      case Right(pairs) => pairs.map(_._1).toSet
      case Left(ps)     => fail(ps.mkString(" | "))
    }
    assertResult(
      Set(
        "application.logLevel",
        "neptune.iamAuthEnabled",
        "neptune.queryTimeoutMs",
        "service.pageSize",
        "operations.synchronousDeadlineMs",
        "operations.maxWorkflowRetries",
        "operations.maxConcurrentLlmCalls"
      )
    )(defaulted)
    assert(requiredPaths.forall(p => !defaulted.contains(p)))
    assertResult(39)(requiredPaths.size)
    assertResult(47)(requiredPaths.size + defaulted.size + 1)
  }

  test("flatten is deterministic and equal configurations give equal lists") {
    assertResult(ok(complete).flatten)(ok(complete).flatten)
    assertResult(ok(complete))(ok(complete))
  }

  // ---- precedence: environment > file > defaults -----------------------------------------------------------------

  test("layer 3 only: a defaulted field absent from the file takes the documented default") {
    assertResult(25)(ok(complete).service.pageSize)
  }

  test("layer 2 over layer 3: the file overrides the default") {
    assertResult(60)(
      ok(edit("bindPort = 9302", "bindPort = 9302\n  pageSize = 60")).service.pageSize
    )
    assertResult("DEBUG")(
      ok(
        edit(
          "environment = \"example-contract-env\"",
          "environment = \"example-contract-env\"\n  logLevel = \"DEBUG\""
        )
      ).application.logLevel.wire
    )
  }

  test("layer 1 over layers 2 and 3: the environment overrides file and default, for each kind") {
    val withFilePage = edit("bindPort = 9302", "bindPort = 9302\n  pageSize = 60")
    assertResult(70)(
      ok(withFilePage, Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> "70")).service.pageSize
    )
    assertResult(70)(ok(complete, Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> "70")).service.pageSize)
    assertResult(9455)(ok(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9455")).neptune.port)
    assertResult("zz-other-2")(
      ok(complete, Map("SCHOLARCHAIN_AWS_REGION" -> "zz-other-2")).application.region
    )
    assertResult(0.8)(
      ok(complete, Map("SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD" -> "0.8")).matching.acceptThreshold
    )
    assertResult("ERROR")(
      ok(complete, Map("SCHOLARCHAIN_LOG_LEVEL" -> "ERROR")).application.logLevel.wire
    )
    assertResult(false)(
      ok(complete, Map("SCHOLARCHAIN_NEPTUNE_IAM_AUTH" -> "false")).neptune.iamAuthEnabled
    )
    assertResult(Vector("env-a", "env-b"))(
      ok(complete, Map("SCHOLARCHAIN_GRAPH_WINDOWS" -> "env-a=2000-2004,env-b=2005-2009")).windows
        .map(_.label)
    )
    assertResult(Vector("p"))(
      ok(complete, Map("SCHOLARCHAIN_BRIDGE_PARAMETERS" -> "p=1.5")).bridge.parameters.map(_.name)
    )
  }

  test("three layers apart for one field: default 10000, file 5000, environment 7000") {
    val fileValue = edit("port = 9301", "port = 9301\n  queryTimeoutMs = 5000")
    assertResult(10000)(ok(complete).neptune.queryTimeoutMs)
    assertResult(5000)(ok(fileValue).neptune.queryTimeoutMs)
    assertResult(7000)(
      ok(fileValue, Map("SCHOLARCHAIN_NEPTUNE_QUERY_TIMEOUT_MS" -> "7000")).neptune.queryTimeoutMs
    )
  }

  // Rule of the authorized 3F follow-up (human order section 2), which REVERSES the earlier "a blank
  // value is absent" rule: UNSET means absent, but an explicitly supplied empty or whitespace-only
  // value of a RELEVANT variable is an error of kind Invalid that names the variable and never a value.
  test("unset means absent, so the file value stands; a blank relevant variable is an error") {
    // unset: absent from the map, or an unrelated name present
    assertResult(9301)(ok(complete, noEnv).neptune.port)
    assertResult(9301)(ok(complete, Map("UNRELATED_EXAMPLE_NAME" -> "")).neptune.port)
    // set but blank: an error even though the file holds a valid port
    Seq("", "   ", "\t", " \n ").foreach { blank =>
      val ps = problems(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> blank))
      val hits =
        ps.filter(p =>
          p.kind == ProblemKind.Invalid && p.envVars.contains("SCHOLARCHAIN_NEPTUNE_PORT")
        )
      assertResult(1, s"blank ${blank.length} chars: $ps")(hits.size)
      assertResult("neptune.port")(hits.head.path)
      // it is the only problem: the file value is not blamed, and nothing else is reported
      assertResult(1, ps.toString)(ps.size)
      // the message states a rule; it does not hold a value
      assert(!hits.head.message.contains("9301"), hits.head.message)
    }
    // not silently replaced by the file value or a default: the load fails
    assert(load(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "")).isLeft)
    // a blank variable of a field that has a default is an error too, not the default
    assert(load(complete, Map("SCHOLARCHAIN_NEPTUNE_QUERY_TIMEOUT_MS" -> " ")).isLeft)
  }

  test(
    "the spec-name alias and the primary variable: equal values agree, different values conflict"
  ) {
    val c = ok(complete, Map("RAW_BUCKET" -> "example-alias-raw"))
    assertResult("example-alias-raw")(c.storage.rawBucket)
    val same = ok(
      complete,
      Map("RAW_BUCKET" -> "example-same-raw", "SCHOLARCHAIN_RAW_BUCKET" -> "example-same-raw")
    )
    assertResult("example-same-raw")(same.storage.rawBucket)
    val ps = problems(
      complete,
      Map("RAW_BUCKET" -> "example-one-raw", "SCHOLARCHAIN_RAW_BUCKET" -> "example-two-raw")
    )
    assert(
      ps.exists(p => p.kind == ProblemKind.Conflict && p.path == "storage.rawBucket"),
      ps.toString
    )
    assert(ps.exists(_.envVars.contains("RAW_BUCKET")))
    assert(
      !everything(ps).contains("example-one-raw") && !everything(ps).contains("example-two-raw")
    )
  }

  test(
    "only the injected map is consulted: a second call with a smaller map sees nothing of the first"
  ) {
    assertResult(9455)(ok(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9455")).neptune.port)
    assertResult(9301)(ok(complete).neptune.port)
    // a smaller map that holds a DIFFERENT valid value: only that value is seen, nothing of the first
    val third = ok(complete, Map("SCHOLARCHAIN_NEPTUNE_QUERY_TIMEOUT_MS" -> "7000"))
    assertResult(9301)(third.neptune.port)
    assertResult(7000)(third.neptune.queryTimeoutMs)
    // and a call after that one sees nothing of it
    assertResult(10000)(ok(complete).neptune.queryTimeoutMs)
    // the injected map is not modified
    val env = scala.collection.mutable.Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9455", "OTHER" -> "x")
    val before = env.toMap
    ConfigLoader.loadText(complete, "contract-test", env)
    assertResult(before)(env.toMap)
  }

  // ---- missing required values ---------------------------------------------------------------------------------------

  test("with only a version, every required value is reported at once, with its variable name") {
    val ps = problems("configVersion = \"scholarchain-config-v1\"\n")
    val missing = ps.filter(_.kind == ProblemKind.Missing)
    assertResult(requiredPaths.sorted)(missing.map(_.path).sorted)
    assertResult(ps.size)(missing.size)
    missing.foreach { p =>
      assert(p.envVars.nonEmpty, p.toString)
      assert(p.envVars.forall(v => v.matches("[A-Z0-9_]+")), p.toString)
      assert(p.envVars.head.startsWith("SCHOLARCHAIN_"), p.toString)
    }
    assert(missing.find(_.path == "neptune.port").get.envVars.contains("SCHOLARCHAIN_NEPTUNE_PORT"))
    assert(missing.find(_.path == "storage.rawBucket").get.envVars.contains("RAW_BUCKET"))
  }

  test("one removed key is the only problem, and the environment can restore it") {
    val without = edit("  port = 9301\n", "")
    val ps = problems(without)
    assertResult(Vector("neptune.port"))(ps.map(_.path))
    assertResult(ProblemKind.Missing)(ps.head.kind)
    assertResult(9100)(ok(without, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9100")).neptune.port)
    // an explicit blank STRING in the file is an error of kind Invalid (authorized 3F follow-up; it is
    // not "missing" and not silently absent), and the environment still overrides it
    val ps2 = problems(edit("port = 9301", "port = \"\""))
    assertResult(Vector("neptune.port"))(ps2.map(_.path))
    assertResult(ProblemKind.Invalid)(ps2.head.kind)
    assertResult(9100)(
      ok(
        edit("port = 9301", "port = \"\""),
        Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9100")
      ).neptune.port
    )
  }

  test("missing, invalid and unknown problems are all listed together, not first-error-only") {
    val text = edit("port = 9301", "port = \"not-a-number\"\n  unexpectedKey = 1")
      .replace("  environment = \"example-contract-env\"\n", "")
    val ps = problems(text, Map("SCHOLARCHAIN_UNKNOWN_THING" -> "x"))
    val kinds = ps.map(_.kind).toSet
    assert(kinds.contains(ProblemKind.Missing), ps.toString)
    assert(kinds.contains(ProblemKind.Invalid), ps.toString)
    assert(kinds.contains(ProblemKind.Unknown), ps.toString)
    assert(ps.exists(p => p.kind == ProblemKind.Missing && p.path == "application.environment"))
    assert(ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "neptune.port"))
    assert(ps.exists(p => p.kind == ProblemKind.Unknown && p.path == "neptune.unexpectedKey"))
    assert(
      ps.exists(p =>
        p.kind == ProblemKind.Unknown && p.envVars == Vector("SCHOLARCHAIN_UNKNOWN_THING")
      )
    )
  }

  // ---- version -------------------------------------------------------------------------------------------------------------

  test("an unsupported configVersion is the only problem reported, whatever else is wrong") {
    Seq(
      "scholarchain-config-v2",
      "scholarchain-config-v0",
      "SCHOLARCHAIN-CONFIG-V1",
      "scholarchain-config-v1 ",
      " scholarchain-config-v1",
      "v1",
      ""
    ).foreach { v =>
      val ps = problems("configVersion = \"" + v + "\"\nbroken { x = 1 }\n")
      assertResult(1, v + ": " + ps)(ps.size)
      assertResult(ProblemKind.Version)(ps.head.kind)
      assertResult("configVersion")(ps.head.path)
      // a blank version is reported as missing; every other bad value names the supported ones
      if (v.nonEmpty) assert(ps.head.message.contains(V1), ps.head.message)
    }
    val numeric = problems("configVersion = 1\n")
    assertResult(Vector(ProblemKind.Version))(numeric.map(_.kind))
    val missing = problems("application { environment = \"example-contract-env\" }\n")
    assertResult(Vector(ProblemKind.Version))(missing.map(_.kind))
    val listed = problems("configVersion = [\"scholarchain-config-v1\"]\n")
    assertResult(Vector(ProblemKind.Version))(listed.map(_.kind))
    // the environment cannot select a version
    val viaEnv =
      problems("application { environment = \"x\" }\n", Map("SCHOLARCHAIN_CONFIG_VERSION" -> V1))
    assert(viaEnv.exists(_.kind == ProblemKind.Version))
  }

  // ---- secrets ---------------------------------------------------------------------------------------------------------------

  // AWS's documented fake example credentials, and invented lookalikes, assembled at run time.
  private val fakeAccessKey = "AKIA" + "IOSFODNN7" + "EXAMPLE"
  private val fakeSecretRun = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY"
  private val fakeJwt = "eyJ" + "hbGciOiJIUzI1NiJ9" + ".eyJzdWIiOiJleGFtcGxl" + ".c2lnbmF0dXJl"
  private val fakeUserInfo = "hunter2" + "-contract-pw"
  private val fakePem = "-----" + "BEGIN PRIVATE KEY-----"

  test("a secret-shaped value in the file is reported without being echoed") {
    val shapes = Seq(fakeAccessKey, fakeSecretRun, fakeJwt, fakePem)
    shapes.foreach { s =>
      val ps = problems(edit("rawBucket = \"example-contract-raw\"", "rawBucket = \"" + s + "\""))
      assert(ps.exists(_.kind == ProblemKind.Secret), ps.toString)
      assert(!everything(ps).contains(s), s"echoed a secret: ${everything(ps)}")
    }
    val url = "https://user:" + fakeUserInfo + "@api.example.invalid/x"
    val ps = problems(
      edit(
        "publicBaseUrl = \"https://api.example.invalid/contract\"",
        "publicBaseUrl = \"" + url + "\""
      )
    )
    assert(ps.exists(_.kind == ProblemKind.Secret), ps.toString)
    assert(!everything(ps).contains(fakeUserInfo), everything(ps))
  }

  test("a secret-shaped value in the environment is reported without being echoed") {
    Seq(fakeAccessKey, fakeSecretRun, fakeJwt, fakePem).foreach { s =>
      val ps = problems(complete, Map("SCHOLARCHAIN_RAW_BUCKET" -> s))
      assert(
        ps.exists(p =>
          p.kind == ProblemKind.Secret && p.envVars.contains("SCHOLARCHAIN_RAW_BUCKET")
        ),
        ps.toString
      )
      assert(!everything(ps).contains(s), s"echoed a secret: ${everything(ps)}")
    }
    val ps = problems(complete, Map("SCHOLARCHAIN_UNRELATED_THING" -> fakeSecretRun))
    assert(!everything(ps).contains(fakeSecretRun), everything(ps))
  }

  test("a key named like a secret holder is reported without echoing its value") {
    val value = "plainlookingvalue-contract-unique-zq91"
    val ps = problems(
      edit(
        "measure = \"example-contract-bridge\"",
        "measure = \"example-contract-bridge\"\n  password = \"" + value + "\""
      )
    )
    assert(ps.exists(p => p.kind == ProblemKind.Secret), ps.toString)
    assert(!everything(ps).contains(value), everything(ps))
    val ps2 = problems(
      edit(
        "measure = \"example-contract-bridge\"",
        "measure = \"example-contract-bridge\"\n  apiKey = \"" + value + "\""
      )
    )
    assert(!everything(ps2).contains(value), everything(ps2))
  }

  test("an invalid value of any type is not echoed either") {
    val cases = Seq(
      ("port = 9301", "port = \"qzx-bad-port-value\"", "qzx-bad-port-value"),
      (
        "acceptThreshold = 0.77",
        "acceptThreshold = \"qzx-bad-threshold\"",
        "qzx-bad-threshold"
      ),
      (
        "rawBucket = \"example-contract-raw\"",
        "rawBucket = \"QZX Bad Bucket!\"",
        "QZX Bad Bucket!"
      ),
      (
        "endpoint = \"neptune.example.invalid\"",
        "endpoint = \"https://qzx-host.example.invalid:1/x\"",
        "qzx-host.example.invalid"
      )
    )
    cases.foreach { case (from, to, probe) =>
      val ps = problems(edit(from, to))
      assert(ps.nonEmpty)
      assert(!everything(ps).contains(probe), s"echoed $probe: ${everything(ps)}")
    }
    val env = problems(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "qzx-env-bad-port"))
    assert(!everything(env).contains("qzx-env-bad-port"), everything(env))
    assert(
      env.exists(p => p.path == "neptune.port" && p.envVars.contains("SCHOLARCHAIN_NEPTUNE_PORT"))
    )
  }

  test("a secret NAME is accepted, a secret VALUE shape in that slot is not") {
    val withName =
      complete + "secrets {\n  serviceAuthSecretName = \"example/contract/service-auth-name\"\n}\n"
    assertResult(Some("example/contract/service-auth-name"))(
      ok(withName).secrets.serviceAuthSecretName
    )
    val withValue = complete + "secrets {\n  serviceAuthSecretName = \"" + fakeSecretRun + "\"\n}\n"
    val ps = problems(withValue)
    assert(ps.exists(_.kind == ProblemKind.Secret), ps.toString)
    assert(!everything(ps).contains(fakeSecretRun))
  }

  // ---- unknown keys and environment names ------------------------------------------------------------------------------

  test("an unknown SCHOLARCHAIN_ variable is reported by name, an unrelated variable is ignored") {
    val ps = problems(complete, Map("SCHOLARCHAIN_NOT_A_SETTING" -> "x"))
    assertResult(1)(ps.size)
    assertResult(ProblemKind.Unknown)(ps.head.kind)
    assertResult(Vector("SCHOLARCHAIN_NOT_A_SETTING"))(ps.head.envVars)
    assertResult("$env")(ps.head.path)
    val typo = problems(complete, Map("SCHOLARCHAIN_NEPTUNE_PROT" -> "9"))
    assertResult(Vector("SCHOLARCHAIN_NEPTUNE_PROT"))(typo.flatMap(_.envVars))
    ok(
      complete,
      Map(
        "PATH" -> "/usr/bin",
        "HOME" -> "/home/example",
        "UNRELATED_VARIABLE" -> "x",
        "scholarchain_lower" -> "x"
      )
    )
    // several unknown names are all listed
    val two = problems(complete, Map("SCHOLARCHAIN_ONE" -> "1", "SCHOLARCHAIN_TWO" -> "2"))
    assertResult(Vector("SCHOLARCHAIN_ONE", "SCHOLARCHAIN_TWO"))(two.flatMap(_.envVars).sorted)
  }

  test("an unknown key in the file is rejected with its path, including a misspelled section") {
    val ps = problems(complete + "extraSection { a = 1 }\n")
    assert(
      ps.exists(p => p.kind == ProblemKind.Unknown && p.path.startsWith("extraSection")),
      ps.toString
    )
    val nested = problems(edit("port = 9301", "port = 9301\n  prot = 9"))
    assert(
      nested.exists(p => p.kind == ProblemKind.Unknown && p.path == "neptune.prot"),
      nested.toString
    )
  }

  test("include directives are rejected and no file is read through them") {
    val ps = problems("include \"/etc/hostname\"\n" + complete)
    assert(ps.exists(_.kind == ProblemKind.Syntax), ps.toString)
    assert(!everything(ps).contains("/etc/hostname"))
    val url = problems("include url(\"http://example.invalid/x.conf\")\n" + complete)
    assert(url.exists(_.kind == ProblemKind.Syntax), url.toString)
    val cp = problems("include classpath(\"scholarchain-defaults-v1.conf\")\n" + complete)
    assert(cp.exists(_.kind == ProblemKind.Syntax), cp.toString)
  }

  test("substitutions never read the real environment or system properties") {
    val text = complete.replace("environment = \"example-contract-env\"", "environment = ${?HOME}")
    val ps = problems(text)
    assert(
      ps.exists(p => p.path == "application.environment" && p.kind == ProblemKind.Missing),
      ps.toString
    )
    val hard = complete.replace("environment = \"example-contract-env\"", "environment = ${HOME}")
    val ps2 = problems(hard)
    assert(ps2.exists(_.kind == ProblemKind.Syntax), ps2.toString)
    assert(!everything(ps2).contains(sys.env.getOrElse("HOME", "\u0000none")), everything(ps2))
    val prop =
      complete.replace("environment = \"example-contract-env\"", "environment = ${?user.name}")
    assert(problems(prop).exists(p => p.path == "application.environment"))
  }

  test("malformed HOCON and null text are problems, never exceptions") {
    val ps = problems("configVersion = \"scholarchain-config-v1\"\nnot valid {{{\n")
    assertResult(Vector(ProblemKind.Syntax))(ps.map(_.kind))
    val nul = ConfigLoader.loadText(null, "contract-test", noEnv)
    assert(nul.isLeft)
    assert(ConfigLoader.loadText("", "contract-test", noEnv).isLeft)
    assert(ConfigLoader.loadText(complete, null, noEnv).isRight)
    assert(ConfigLoader.loadText(complete, "contract-test", null).isRight)
  }

  test("cross-field rules: reject above accept and an inverted band are rejected") {
    val ps = problems(edit("rejectThreshold = 0.23", "rejectThreshold = 0.9"))
    assert(
      ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "matching.rejectThreshold"),
      ps.toString
    )
    val band = problems(edit("llmBandMin = 0.31", "llmBandMin = 0.9"))
    assert(
      band.exists(p => p.kind == ProblemKind.Invalid && p.path == "matching.llmBandMin"),
      band.toString
    )
    val inverted =
      problems(edit("startYear = 2001, endYear = 2010", "startYear = 2010, endYear = 2001"))
    assert(inverted.exists(_.path.startsWith("graph.windows")), inverted.toString)
    Seq("NaN", "Infinity", "-0.1", "1.5").foreach { t =>
      val bad = problems(edit("acceptThreshold = 0.77", "acceptThreshold = " + t))
      assert(bad.exists(_.path == "matching.acceptThreshold"), t + ": " + bad)
    }
  }

  // ---- files and the real process environment ------------------------------------------------------------------------------

  private def withTempFile[A](content: String)(f: Path => A): A = {
    val dir = Files.createTempDirectory("scholarchain-contract-config")
    val file = dir.resolve("config.example.conf")
    try {
      Files.write(file, content.getBytes(StandardCharsets.UTF_8))
      f(file)
    } finally {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
    }
  }

  test("loadFile applies the same precedence, and a missing file is a problem, not an exception") {
    withTempFile(complete) { path =>
      val fromFile = ConfigLoader.loadFile(path, noEnv)
      assert(fromFile.isRight)
      assertResult(ok(complete).flatten)(fromFile.toOption.get.flatten)
      val overridden = ConfigLoader.loadFile(path, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9456"))
      assertResult(9456)(overridden.toOption.get.neptune.port)
    }
    val dir = Files.createTempDirectory("scholarchain-contract-config-missing")
    try {
      val missing = ConfigLoader.loadFile(dir.resolve("absent.conf"), noEnv)
      assert(missing.isLeft)
      assertResult(Vector(ProblemKind.Syntax))(missing.left.toOption.get.map(_.kind))
    } finally Files.deleteIfExists(dir)
  }

  test("loadResource reports a missing resource as a problem") {
    val missing =
      ConfigLoader.loadResource(getClass.getClassLoader, "contracts/no-such-config.conf", noEnv)
    assert(missing.isLeft)
  }

  test("the loader leaves the real process environment and system properties alone") {
    val envBefore = System.getenv().asScala.toMap
    def props =
      System.getProperties.stringPropertyNames.asScala.map(k => k -> System.getProperty(k)).toMap
    val propsBefore = props
    ok(complete)
    ok(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9455"))
    load(complete, Map("SCHOLARCHAIN_BAD" -> "1"))
    ConfigLoader.loadText("configVersion = \"scholarchain-config-v1\"", "contract-test", noEnv)
    assertResult(envBefore)(System.getenv().asScala.toMap)
    assertResult(propsBefore)(props)
  }

  test(
    "a real environment variable that has a table name is not read when the injected map lacks it"
  ) {
    val realNames = sys.env.keySet.intersect(EnvironmentTable.names)
    // The process normally has none; if it has one, the result must still ignore it.
    val c = ok(complete)
    realNames.foreach(n => assert(!c.flatten.exists(_._2 == sys.env(n)) || sys.env(n).isEmpty, n))
    assertResult(9301)(c.neptune.port)
    assertResult("example-contract-raw")(c.storage.rawBucket)
  }

  test("every environment row names a documented path and an upper-case variable") {
    val flat = ok(complete).flatten.map(_._1).toSet
    assert(EnvironmentTable.rows.nonEmpty)
    EnvironmentTable.rows.foreach { r =>
      assert(r.envVar.matches("[A-Z][A-Z0-9_]*"), r.envVar)
      assert(flat.contains(r.path), s"${r.envVar} -> ${r.path}")
    }
    assertResult(EnvironmentTable.rows.size)(EnvironmentTable.names.size)
    assert(EnvironmentTable.rows.count(_.envVar.startsWith("SCHOLARCHAIN_")) >= 47)
  }

  test(
    "the defaults resource is not named reference.conf or application.conf and is on the class path once"
  ) {
    assertResult(Some("scholarchain-defaults-v1.conf"))(ConfigVersions.defaultsResource(V1))
    assertResult(None)(ConfigVersions.defaultsResource("scholarchain-config-v2"))
    assertResult(Vector(V1))(ConfigVersions.supported)
    val locations = ContractSupport.resourceLocations("scholarchain-defaults-v1.conf")
    assertResult(1, locations)(locations.size)
    assert(
      ContractSupport.resourceLocations("reference.conf").forall(!_.contains("/modules/core/"))
    )
    assert(
      ContractSupport.resourceLocations("application.conf").forall(!_.contains("/modules/core/"))
    )
  }
}
