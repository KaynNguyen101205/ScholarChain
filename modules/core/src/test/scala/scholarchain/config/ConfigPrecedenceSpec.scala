package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Precedence: environment overrides > the selected versioned file > documented safe defaults. */
class ConfigPrecedenceSpec extends AnyFunSuite {

  private val defaultedPaths: Vector[String] = Vector(
    "application.logLevel",
    "neptune.iamAuthEnabled",
    "neptune.queryTimeoutMs",
    "service.pageSize",
    "operations.synchronousDeadlineMs",
    "operations.maxWorkflowRetries",
    "operations.maxConcurrentLlmCalls"
  )

  /** HOCON text for the file layer, different from both the default and the environment sample. */
  private val fileSamples: Map[String, (String, String)] = Map(
    "application.logLevel" -> ("\"WARN\"", "WARN"),
    "neptune.iamAuthEnabled" -> ("false", "false"),
    "neptune.queryTimeoutMs" -> ("4321", "4321"),
    "service.pageSize" -> ("33", "33"),
    "operations.synchronousDeadlineMs" -> ("21000", "21000"),
    "operations.maxWorkflowRetries" -> ("2", "2"),
    "operations.maxConcurrentLlmCalls" -> ("5", "5")
  )

  private val documentedDefaults: Map[String, String] =
    ConfigDefaults.documented(ConfigVersions.V1) match {
      case Right(pairs) => pairs.toMap
      case Left(ps)     => throw new AssertionError(shown(ps))
    }

  test("layer 3 only: with the file silent, each defaulted field takes its documented default") {
    val cfg = flat(loadComplete())
    assertResult(defaultedPaths.toSet)(documentedDefaults.keySet)
    defaultedPaths.foreach(p => assertResult(documentedDefaults(p), p)(cfg(p)))
    assertResult("INFO")(cfg("application.logLevel"))
    assertResult("true")(cfg("neptune.iamAuthEnabled"))
    assertResult("10000")(cfg("neptune.queryTimeoutMs"))
    assertResult("25")(cfg("service.pageSize"))
    assertResult("20000")(cfg("operations.synchronousDeadlineMs"))
    assertResult("1")(cfg("operations.maxWorkflowRetries"))
    assertResult("4")(cfg("operations.maxConcurrentLlmCalls"))
  }

  test("layer 2 over layer 3: a value in the file replaces the default, one field at a time") {
    val base = flat(loadComplete())
    defaultedPaths.foreach { path =>
      val (hocon, expected) = fileSamples(path)
      val cfg = flat(ok(load(withLines(complete, path + " = " + hocon))))
      assertResult(expected, path)(cfg(path))
      assert(expected != documentedDefaults(path), path)
      (cfg.keySet - path).foreach(p => assertResult(base(p), p)(cfg(p)))
    }
  }

  test("layer 1 over layers 2 and 3: every row of the table overrides the file, one at a time") {
    val base = flat(loadComplete())
    EnvironmentTable.rows.foreach { row =>
      val sample = envSamples(row.path)
      assert(sample != base(row.path), row.envVar + " sample must differ from the fixture")
      val cfg = flat(loadComplete(Map(row.envVar -> sample)))
      assertResult(sample, row.envVar + " -> " + row.path)(cfg(row.path))
      (cfg.keySet - row.path).foreach(p =>
        assertResult(base(p), row.envVar + " leaked into " + p)(cfg(p))
      )
    }
  }

  test("layer 1 over layer 2 over layer 3 for each defaulted field: the three values stay apart") {
    defaultedPaths.foreach { path =>
      val row = EnvironmentTable.rows.find(_.path == path).get
      val (hocon, fileValue) = fileSamples(path)
      val envValue = envSamples(path)
      val fileOnly = withLines(complete, path + " = " + hocon)
      assertResult(documentedDefaults(path), path)(flat(ok(load(complete)))(path))
      assertResult(fileValue, path)(flat(ok(load(fileOnly)))(path))
      assertResult(envValue, path)(flat(ok(load(fileOnly, Map(row.envVar -> envValue))))(path))
      assertResult(envValue, path)(flat(ok(load(complete, Map(row.envVar -> envValue))))(path))
    }
  }

  test("an UNSET variable is absent: the file value stands, whatever the variable") {
    val base = flat(loadComplete())
    EnvironmentTable.rows.foreach { row =>
      assertResult(base, row.envVar)(flat(loadComplete(Map.empty[String, String])))
      // A null value in the injected map is unset too, not blank.
      assertResult(base, row.envVar)(flat(loadComplete(Map[String, String](row.envVar -> null))))
    }
  }

  test(
    "an explicitly blank variable is an ERROR naming the variable, never a value or a fallback"
  ) {
    // This reverses the earlier rule that a blank variable is the same as an absent one.
    EnvironmentTable.rows.foreach { row =>
      Vector("", "  \t ").foreach { blank =>
        val ps = problems(load(complete, Map(row.envVar -> blank)))
        assertResult(Vector((ProblemKind.Invalid, row.path)), row.envVar)(
          ps.map(p => (p.kind, p.path))
        )
        assertResult(Vector(row.envVar))(ps.head.envVars)
        assert(ps.head.message.contains("empty or whitespace-only"))
        assert(shown(ps).contains(row.envVar))
      }
    }
  }

  test("a blank variable is an error even when the file and the defaults hold a valid value") {
    val ps = problems(load(complete, Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> "")))
    assertResult(Vector((ProblemKind.Invalid, "service.pageSize")))(ps.map(p => (p.kind, p.path)))
    val fileAlso = problems(
      load(
        withLines(complete, "service.pageSize = 33"),
        Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> " ")
      )
    )
    assertResult(Vector((ProblemKind.Invalid, "service.pageSize")))(
      fileAlso.map(p => (p.kind, p.path))
    )
  }

  test("a primary variable and its alias with the same value are accepted") {
    val both = Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw", "RAW_BUCKET" -> "env-bucket-raw")
    assertResult("env-bucket-raw")(flat(loadComplete(both))("storage.rawBucket"))
  }

  test("an alias alone works, and a primary variable alone works") {
    assertResult("env-bucket-raw")(
      flat(loadComplete(Map("RAW_BUCKET" -> "env-bucket-raw")))("storage.rawBucket")
    )
    assertResult("env-bucket-raw")(
      flat(loadComplete(Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw")))("storage.rawBucket")
    )
  }

  test("a primary variable and its alias with different values conflict, naming both variables") {
    val ps = problems(
      load(
        complete,
        Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-one", "RAW_BUCKET" -> "env-bucket-two")
      )
    )
    assertResult(1)(ps.size)
    assertResult(ProblemKind.Conflict)(ps.head.kind)
    assertResult(Vector("SCHOLARCHAIN_RAW_BUCKET", "RAW_BUCKET"))(ps.head.envVars)
    assert(!shown(ps).contains("env-bucket-one") && !shown(ps).contains("env-bucket-two"))
  }

  test("the environment wins over the file even when the file value is invalid") {
    val badFile = withLines(complete, "neptune.port = \"0.5x\"")
    assert(load(badFile).isLeft)
    assertResult("9201")(
      flat(ok(load(badFile, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9201"))))("neptune.port")
    )
  }

  test("a blank alias is an error even when the canonical variable carries a value") {
    val ps = problems(
      load(complete, Map("SCHOLARCHAIN_RAW_BUCKET" -> "env-bucket-raw", "RAW_BUCKET" -> ""))
    )
    assertResult(Vector((ProblemKind.Invalid, "storage.rawBucket")))(ps.map(p => (p.kind, p.path)))
    assertResult(Vector("RAW_BUCKET"))(ps.head.envVars)
  }

  test("a null in the file falls through to the default, and an optional field stays absent") {
    val cfg = ok(
      load(withLines(complete, "service.pageSize = null", "secrets.serviceAuthSecretName = null"))
    )
    assertResult(25)(cfg.service.pageSize)
    assertResult(None)(cfg.secrets.serviceAuthSecretName)
  }

  test("a safe default is range checked like any other value") {
    // The default itself is valid: an override just below the bound is accepted, above is not.
    assert(load(complete, Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> "1000")).isRight)
    assert(load(complete, Map("SCHOLARCHAIN_SERVICE_PAGE_SIZE" -> "1001")).isLeft)
  }
}
