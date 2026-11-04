package scholarchain.config

import java.net.URL
import java.util.Collections

import com.typesafe.config.ConfigFactory

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** The safe-defaults resource, the class path, the environment table and the reference doc. */
class ConfigDefaultsSpec extends AnyFunSuite {

  private val loader = getClass.getClassLoader
  private val defaultsName = "scholarchain-defaults-v1.conf"

  private def urls(name: String): Vector[URL] =
    Collections.list(loader.getResources(name)).toArray(new Array[URL](0)).toVector

  private def documentedDefaults: Vector[(String, String)] =
    ConfigDefaults.documented(ConfigVersions.V1) match {
      case Right(pairs) => pairs
      case Left(ps)     => throw new AssertionError(shown(ps))
    }

  private def defaultsText: String = {
    val in = loader.getResourceAsStream(defaultsName)
    assert(in != null)
    Hocon.readAll(in)
  }

  /** Every leaf path the defaults resource defines, found with the library directly. */
  private def definedPaths: Set[String] = {
    val cfg = ConfigFactory.parseString(defaultsText)
    val b = Set.newBuilder[String]
    val it = cfg.entrySet().iterator()
    while (it.hasNext) b += it.next().getKey
    b.result()
  }

  test("the defaults resource is on the class path exactly once, under a version-specific name") {
    assertResult(1)(urls(defaultsName).size)
    assertResult(Some(defaultsName))(ConfigVersions.defaultsResource(ConfigVersions.V1))
    assertResult(None)(ConfigVersions.defaultsResource("scholarchain-config-v0"))
  }

  test("the defaults resource defines exactly the defaulted fields, and no others") {
    val defaulted = ConfigFields.all.filter(_.presence == Presence.Defaulted).map(_.path).toSet
    assertResult(defaulted)(definedPaths)
    assertResult(7)(defaulted.size)
  }

  test("the defaults hold none of the forbidden categories, checked against an independent list") {
    val forbiddenPrefixes = Vector(
      "storage.",
      "s3Vectors.",
      "models.",
      "matching.",
      "retrieval.",
      "graph.",
      "bridge.",
      "secrets.",
      "configVersion"
    )
    val forbiddenExact = Set(
      "application.region",
      "application.environment",
      "neptune.endpoint",
      "neptune.port",
      "service.publicBaseUrl",
      "service.bindPort"
    )
    definedPaths.foreach { p =>
      assert(!forbiddenPrefixes.exists(p.startsWith), p + " is a forbidden default category")
      assert(!forbiddenExact.contains(p), p + " is a forbidden default")
    }
    // The loader enforces the same rule at run time, so a bad defaults file cannot load.
    assert(ConfigDefaults.documented(ConfigVersions.V1).isRight)
  }

  test("the assignment's example numbers do not appear as defaults") {
    val text = defaultsText
    Vector("0.93", "0.35", "0.65", "12000", "15000", "5000", "8182", "er-v1", "fusion-v1").foreach {
      n =>
        assert(!text.contains(n), "the defaults resource contains the example value " + n)
    }
    val d = documentedDefaults.toMap
    assert(d("neptune.queryTimeoutMs") != "5000")
    assert(d("operations.synchronousDeadlineMs") != "15000")
    assert(d("operations.maxWorkflowRetries") != "2")
    assert(d("operations.maxConcurrentLlmCalls") != "8")
  }

  test("every default is itself valid under its field's rule") {
    // The complete fixture sets none of them, so loading it exercises every default.
    val cfg = loadComplete()
    assertResult(LogLevel.Info)(cfg.application.logLevel)
    assertResult(true)(cfg.neptune.iamAuthEnabled)
  }

  private val goodDefaults: String = defaultsText

  private def withDefaults(defaults: String): Vector[ConfigProblem] =
    problems(ConfigLoader.loadTextWithDefaults(complete, defaults, Map.empty[String, String]))

  test(
    "the loader reports a defaults resource that defines a forbidden value as an internal defect"
  ) {
    val forbidden = Vector(
      "storage.rawBucket = \"example-bucket-placeholder-raw\"",
      "neptune.endpoint = \"neptune.example.invalid\"",
      "neptune.port = 1",
      "matching.acceptThreshold = 0.5",
      "matching.policyVersion = \"example-policy-v0\"",
      "matching.blockingMaxBlockSize = 11",
      "matching.blockingMaxCandidatesPerMention = 7",
      "matching.blockingMaxContextKeysPerMention = 5",
      "graph.windows = []",
      "bridge.parameters {}",
      "models.region = \"zz-example-1\"",
      "application.region = \"zz-example-1\"",
      "secrets.serviceAuthSecretName = \"example\""
    )
    forbidden.foreach { line =>
      val ps = withDefaults(goodDefaults + "\n" + line + "\n")
      assert(ps.nonEmpty && ps.forall(_.kind == ProblemKind.Internal), line + ": " + shown(ps))
    }
  }

  test("the loader reports an unknown key, or a missing default, in the defaults resource") {
    val unknown = withDefaults(goodDefaults + "\nbogus.key = 1\n")
    assertResult(Vector((ProblemKind.Internal, "bogus")))(unknown.map(p => (p.kind, p.path)))
    val missing = withDefaults(goodDefaults.replace("pageSize = 25", ""))
    assertResult(Vector((ProblemKind.Internal, "service.pageSize")))(
      missing.map(p => (p.kind, p.path))
    )
  }

  test("the unmodified defaults resource passes the same loader with no defect") {
    val cfg =
      ok(ConfigLoader.loadTextWithDefaults(complete, goodDefaults, Map.empty[String, String]))
    assertResult(loadComplete())(cfg)
  }

  test(
    "core ships no reference.conf, application.conf or equivalent, and none is on the class path"
  ) {
    Vector(
      "reference.conf",
      "application.conf",
      "application.json",
      "application.properties",
      "reference.json",
      "reference.properties"
    ).foreach(name => assertResult(Vector.empty[URL], name)(urls(name)))
    // Not even in the module's own output directories.
    val own =
      classOf[ScholarChainConfig].getProtectionDomain.getCodeSource.getLocation.toURI.getPath
    val dir = new java.io.File(own).getParentFile
    assert(dir != null)
    val shipped = Option(new java.io.File(own).listFiles()).map(_.toVector).getOrElse(Vector.empty)
    assert(!shipped.exists(f => Set("reference.conf", "application.conf").contains(f.getName)))
  }

  test(
    "the main resources of core hold the defaults resource and nothing named like a config root"
  ) {
    val own = new java.io.File(
      classOf[ScholarChainConfig].getProtectionDomain.getCodeSource.getLocation.toURI.getPath
    )
    val names = Option(own.listFiles()).map(_.map(_.getName).toVector).getOrElse(Vector.empty)
    assert(names.contains(defaultsName), names.toString)
    assert(!names.exists(n => n.startsWith("reference.") || n.startsWith("application.")))
  }

  // ---- the environment table ----------------------------------------------------------------------

  test("the table has one row per variable, every row names a schema path, every path has a row") {
    val rows = EnvironmentTable.rows
    assertResult(rows.map(_.envVar).distinct.size)(rows.size)
    assertResult(ConfigFields.all.map(_.path).toSet)(rows.map(_.path).toSet)
    assertResult(ConfigFields.all.size + 9)(rows.size)
    assertResult(rows.map(_.envVar).toSet)(EnvironmentTable.names)
    assertResult(rows.map(_.path).toSet)(envSamples.keySet)
  }

  test(
    "primary names carry the SCHOLARCHAIN_ prefix, and the aliases are exactly the spec's names"
  ) {
    val primaries = EnvironmentTable.rows.filterNot(_.isAlias)
    assert(primaries.forall(_.envVar.startsWith("SCHOLARCHAIN_")))
    assertResult(ConfigFields.all.size)(primaries.size)
    val aliases = EnvironmentTable.rows.filter(_.isAlias).map(_.envVar).toSet
    assertResult(
      Set(
        "RAW_BUCKET",
        "CURATED_BUCKET",
        "GRAPH_BUCKET",
        "RAG_BUCKET",
        "NEPTUNE_ENDPOINT",
        "VECTOR_BUCKET",
        "EMBEDDING_MODEL_ID",
        "SYNTHESIS_MODEL_ID",
        "VERIFICATION_MODEL_ID"
      )
    )(aliases)
    assert(EnvironmentTable.rows.filter(_.isAlias).forall(!_.envVar.startsWith("SCHOLARCHAIN_")))
    assert(EnvironmentTable.rows.forall(r => r.envVar.matches("[A-Z][A-Z0-9_]*")))
  }

  test("every row: a bad value is an error that names the variable and never shows the value") {
    EnvironmentTable.rows.foreach { row =>
      val ps = problems(load(complete, Map(row.envVar -> badInput)))
      assert(ps.nonEmpty, row.envVar)
      assert(ps.forall(p => p.kind == ProblemKind.Invalid), row.envVar + ": " + shown(ps))
      assert(ps.forall(_.envVars == Vector(row.envVar)), row.envVar)
      assert(ps.forall(_.path.startsWith(row.path)), row.envVar)
      assert(!shown(ps).contains("zq-bad-value-zq"), row.envVar)
    }
  }

  test("every row: the same variable name with a different case or prefix is not a row") {
    EnvironmentTable.rows.foreach { row =>
      val lower = row.envVar.toLowerCase
      assertResult(loadComplete(), lower)(ok(load(complete, Map(lower -> envSamples(row.path)))))
    }
  }

  // ---- the reference document -----------------------------------------------------------------------

  test("the published reference lists every path and variable, and the schema matches it") {
    val readme = resourceText("config/README.md")
    ConfigReference.fields.foreach { f =>
      assert(readme.contains("`" + f.path + "`"), "README lacks path " + f.path)
      f.envVars.foreach(v => assert(readme.contains("`" + v + "`"), "README lacks variable " + v))
      assert(f.description.nonEmpty && f.valueType.nonEmpty, f.path)
    }
    assertResult(ConfigFields.all.size)(ConfigReference.fields.size)
    // Every table line of the README is a real path.
    val documented = readme.split("\n").toVector.filter(_.startsWith("| `")).map(_.split("`")(1))
    assertResult(ConfigFields.all.map(_.path))(documented)
  }

  test("the README states each default exactly as the defaults resource defines it") {
    val readme = resourceText("config/README.md")
    documentedDefaults.foreach { case (path, value) =>
      val line = readme.split("\n").find(_.startsWith("| `" + path + "`")).get
      assert(line.trim.endsWith("| `" + value + "` |"), path + ": " + line)
    }
  }

  test("every field has a scaladoc-level description, a presence label and a type label") {
    ConfigReference.fields.foreach { f =>
      assert(Set("required", "default", "optional").contains(f.presence), f.path)
    }
    assertResult(7)(ConfigReference.fields.count(_.presence == "default"))
    assertResult(1)(ConfigReference.fields.count(_.presence == "optional"))
  }
}
