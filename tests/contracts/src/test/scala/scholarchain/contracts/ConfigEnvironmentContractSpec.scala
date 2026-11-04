package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.config._

import ConfigFixtures._

// Independent contract regressions of the environment conventions of the authorized 3F follow-up:
// unset is absent, a blank relevant variable is an error, canonical and alias values must agree,
// precedence is env > file > defaults for each component, no message holds a supplied value; plus the
// integer -0 rule in configuration (F3) and the S3 Vectors name rules. Public API only, inline
// `example-*` text, injected maps only.
//
// 2.12 parity: contractTests is Scala 3 and cannot test core212; core's shared tests carry it.
class ConfigEnvironmentContractSpec extends AnyFunSuite {

  private val aliasPairs: Vector[(String, String)] = Vector(
    "SCHOLARCHAIN_RAW_BUCKET" -> "RAW_BUCKET",
    "SCHOLARCHAIN_CURATED_BUCKET" -> "CURATED_BUCKET",
    "SCHOLARCHAIN_GRAPH_BUCKET" -> "GRAPH_BUCKET",
    "SCHOLARCHAIN_RAG_BUCKET" -> "RAG_BUCKET",
    "SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "NEPTUNE_ENDPOINT",
    "SCHOLARCHAIN_VECTOR_BUCKET" -> "VECTOR_BUCKET",
    "SCHOLARCHAIN_EMBEDDING_MODEL_ID" -> "EMBEDDING_MODEL_ID",
    "SCHOLARCHAIN_SYNTHESIS_MODEL_ID" -> "SYNTHESIS_MODEL_ID",
    "SCHOLARCHAIN_VERIFICATION_MODEL_ID" -> "VERIFICATION_MODEL_ID"
  )

  // ---- unset is absent --------------------------------------------------------------------------------------

  test("unset means absent: a name missing from the map, or mapped to null, changes nothing") {
    val base = okOf(Component.Application, complete)
    assertResult(base)(okOf(Component.Application, complete, noEnv))
    val withNull = Map[String, String]("SCHOLARCHAIN_NEPTUNE_PORT" -> null, "RAW_BUCKET" -> null)
    assertResult(base)(okOf(Component.Application, complete, withNull))
    assertResult(base)(okOf(Component.Application, complete, Map("PATH" -> "/usr/bin")))
    allComponents.foreach(c => assertResult(okOf(c, complete))(okOf(c, complete, withNull)))
  }

  private def allComponents: Vector[Component[_]] = Component.values

  // ---- blank canonical, blank alias ------------------------------------------------------------------------

  test("a blank canonical variable of a relevant field is an Invalid problem naming the variable") {
    Seq("", " ", "\t\t", "  \n  ").foreach { blank =>
      val ps = problemsOf(Component.Hadoop, hadoopOnly, Map("SCHOLARCHAIN_RAW_BUCKET" -> blank))
      assertResult(1, ps.toString)(ps.size)
      assertResult(ProblemKind.Invalid)(ps.head.kind)
      assertResult("storage.rawBucket")(ps.head.path)
      assertResult(Vector("SCHOLARCHAIN_RAW_BUCKET"))(ps.head.envVars)
    }
    // also when the file and the default would have been fine, and for a defaulted field
    val ps = problemsOf(Component.Hadoop, hadoopOnly, Map("SCHOLARCHAIN_LOG_LEVEL" -> ""))
    assertResult(Vector("application.logLevel"))(ps.map(_.path))
    assertResult(ProblemKind.Invalid)(ps.head.kind)
  }

  test(
    "a blank alias is an Invalid problem naming the alias, whatever the canonical variable holds"
  ) {
    val alone = problemsOf(Component.Hadoop, hadoopOnly, Map("RAW_BUCKET" -> "  "))
    assertResult(Vector(ProblemKind.Invalid))(alone.map(_.kind))
    assertResult(Vector("RAW_BUCKET"))(alone.flatMap(_.envVars))
    // a valid canonical value does not excuse a blank alias
    val both = problemsOf(
      Component.Hadoop,
      hadoopOnly,
      Map("SCHOLARCHAIN_RAW_BUCKET" -> "example-env-raw", "RAW_BUCKET" -> "")
    )
    assert(both.exists(p => p.kind == ProblemKind.Invalid && p.envVars == Vector("RAW_BUCKET")))
    assert(!both.exists(_.kind == ProblemKind.Conflict), both.toString)
    // every alias pair behaves alike, through the component that interprets it
    aliasPairs.foreach { case (canonical, alias) =>
      val ps = problemsOf(Component.Application, complete, Map(alias -> ""))
      assert(
        ps.exists(p => p.kind == ProblemKind.Invalid && p.envVars.contains(alias)),
        s"$alias: $ps"
      )
      val pc = problemsOf(Component.Application, complete, Map(canonical -> " "))
      assert(
        pc.exists(p => p.kind == ProblemKind.Invalid && p.envVars.contains(canonical)),
        s"$canonical: $pc"
      )
    }
  }

  test("a blank variable of a field the component does not interpret is ignored") {
    val irrelevant = Map(
      "SCHOLARCHAIN_NEPTUNE_PORT" -> "",
      "SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "   ",
      "NEPTUNE_ENDPOINT" -> "",
      "SCHOLARCHAIN_EMBEDDING_MODEL_ID" -> " ",
      "EMBEDDING_MODEL_ID" -> "",
      "SCHOLARCHAIN_VECTOR_BUCKET" -> "",
      "SCHOLARCHAIN_SERVICE_BIND_PORT" -> "",
      "SCHOLARCHAIN_RETRIEVAL_GRAPH_LIMIT" -> "\t",
      "SCHOLARCHAIN_GRAPH_BUCKET" -> "",
      "SCHOLARCHAIN_MATCHING_ACCEPT_THRESHOLD" -> ""
    )
    val h = okOf(Component.Hadoop, hadoopOnly, irrelevant)
    assertResult("example-fixture-raw")(h.rawBucket)
    // the very same blank variables are errors for a component that interprets them
    val storage = problemsOf(Component.Storage, complete, irrelevant)
    assert(storage.exists(p => p.envVars.contains("SCHOLARCHAIN_NEPTUNE_PORT")), storage.toString)
    val application = problemsOf(Component.Application, complete, irrelevant)
    assert(application.exists(_.envVars.contains("SCHOLARCHAIN_SERVICE_BIND_PORT")))
    // Hadoop does not interpret graphBucket, spark-analytics does
    assert(
      problemsOf(Component.SparkAnalytics, complete, Map("SCHOLARCHAIN_GRAPH_BUCKET" -> ""))
        .exists(_.envVars.contains("SCHOLARCHAIN_GRAPH_BUCKET"))
    )
    okOf(Component.Hadoop, hadoopOnly, Map("SCHOLARCHAIN_GRAPH_BUCKET" -> ""))
  }

  test("an invalid (not blank) value of an irrelevant variable is ignored too, and not echoed") {
    val sentinel = "qzx-irrelevant-sentinel-41"
    val h = okOf(Component.Hadoop, hadoopOnly, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> sentinel))
    assertResult("example-fixture-curated")(h.curatedBucket)
    val bad = problemsOf(Component.Storage, complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> sentinel))
    assert(!everything(bad).contains(sentinel), everything(bad))
  }

  // ---- canonical versus alias -----------------------------------------------------------------------------------

  test(
    "canonical and alias with different values conflict, naming both variables, without values"
  ) {
    aliasPairs.foreach { case (canonical, alias) =>
      val one = "qzx-conflict-one-" + alias.toLowerCase.replace('_', '-')
      val two = "qzx-conflict-two-" + alias.toLowerCase.replace('_', '-')
      val ps = problemsOf(Component.Application, complete, Map(canonical -> one, alias -> two))
      val conflicts = ps.filter(_.kind == ProblemKind.Conflict)
      assertResult(1, s"$canonical/$alias: $ps")(conflicts.size)
      assert(conflicts.head.envVars.contains(canonical), conflicts.head.toString)
      assert(conflicts.head.envVars.contains(alias), conflicts.head.toString)
      assert(!everything(ps).contains(one) && !everything(ps).contains(two), everything(ps))
    }
  }

  test("canonical and alias with the same value are not a conflict, and the value is used") {
    val c = okOf(
      Component.Hadoop,
      hadoopOnly,
      Map("SCHOLARCHAIN_RAW_BUCKET" -> "example-same-raw", "RAW_BUCKET" -> "example-same-raw")
    )
    assertResult("example-same-raw")(c.rawBucket)
    val s = okOf(
      Component.Rag,
      complete,
      Map(
        "SCHOLARCHAIN_EMBEDDING_MODEL_ID" -> "example-same-model",
        "EMBEDDING_MODEL_ID" -> "example-same-model"
      )
    )
    assertResult("example-same-model")(s.models.embeddingModelId)
  }

  test("a conflict of another component's variables is ignored") {
    okOf(
      Component.Hadoop,
      hadoopOnly,
      Map(
        "SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "one.example.invalid",
        "NEPTUNE_ENDPOINT" -> "two.example.invalid"
      )
    )
    val ps = problemsOf(
      Component.Storage,
      complete,
      Map(
        "SCHOLARCHAIN_NEPTUNE_ENDPOINT" -> "one.example.invalid",
        "NEPTUNE_ENDPOINT" -> "two.example.invalid"
      )
    )
    assert(ps.exists(_.kind == ProblemKind.Conflict), ps.toString)
  }

  test("an alias is a fallback when its canonical variable is unset, and beats the file") {
    val c = okOf(Component.Hadoop, hadoopOnly, Map("RAW_BUCKET" -> "example-alias-raw"))
    assertResult("example-alias-raw")(c.rawBucket)
    val c2 = okOf(Component.Hadoop, hadoopOnly, Map("CURATED_BUCKET" -> "example-alias-curated"))
    assertResult("example-alias-curated")(c2.curatedBucket)
    // an alias with a null canonical: the canonical is unset
    val c3 = okOf(
      Component.Hadoop,
      hadoopOnly,
      Map[String, String]("SCHOLARCHAIN_RAW_BUCKET" -> null, "RAW_BUCKET" -> "example-alias-raw-2")
    )
    assertResult("example-alias-raw-2")(c3.rawBucket)
    // an unprefixed name that is not an alias row is ignored
    okOf(
      Component.Hadoop,
      hadoopOnly,
      Map("NEPTUNE_PORT" -> "9", "LOG_LEVEL" -> "x", "REGION" -> "x")
    )
  }

  // ---- precedence per component -----------------------------------------------------------------------------------

  test("env > file > defaults for each component, on a defaulted field it interprets") {
    // application.logLevel is interpreted by every component; default INFO
    allComponents.foreach { c =>
      val withFile = edit(
        complete,
        "environment = \"example-fixture-env\"",
        "environment = \"example-fixture-env\"\n  logLevel = \"WARN\""
      )
      assertResult("INFO", c.toString)(levelOf(c, complete, noEnv))
      assertResult("WARN", c.toString)(levelOf(c, withFile, noEnv))
      assertResult("ERROR", c.toString)(
        levelOf(c, withFile, Map("SCHOLARCHAIN_LOG_LEVEL" -> "ERROR"))
      )
    }
  }

  private def levelOf(c: Component[_], text: String, env: Map[String, String]): String =
    c match {
      case Component.Application => okOf(Component.Application, text, env).application.logLevel.wire
      case Component.Hadoop      => okOf(Component.Hadoop, text, env).application.logLevel.wire
      case Component.EntityResolution =>
        okOf(Component.EntityResolution, text, env).application.logLevel.wire
      case Component.SparkAnalytics =>
        okOf(Component.SparkAnalytics, text, env).application.logLevel.wire
      case Component.Storage  => okOf(Component.Storage, text, env).application.logLevel.wire
      case Component.Rag      => okOf(Component.Rag, text, env).application.logLevel.wire
      case Component.Services => okOf(Component.Services, text, env).application.logLevel.wire
    }

  test("env > file > defaults, a required field: Hadoop and Rag") {
    assertResult("example-fixture-raw")(okOf(Component.Hadoop, hadoopOnly).rawBucket)
    assertResult("example-env-raw")(
      okOf(
        Component.Hadoop,
        hadoopOnly,
        Map("SCHOLARCHAIN_RAW_BUCKET" -> "example-env-raw")
      ).rawBucket
    )
    assertResult(9301)(okOf(Component.Rag, complete).neptune.port)
    assertResult(9500)(
      okOf(Component.Rag, complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9500")).neptune.port
    )
    // three layers apart: default 4, file 6, env 8 (a defaulted field of rag, services and application)
    val withFile = complete + "\noperations { maxConcurrentLlmCalls = 6 }\n"
    Seq[Component[_]](Component.Rag, Component.Services, Component.Application).foreach { c =>
      assertResult(4, c.toString)(llmCalls(c, complete, noEnv))
      assertResult(6, c.toString)(llmCalls(c, withFile, noEnv))
      assertResult(8, c.toString)(
        llmCalls(c, withFile, Map("SCHOLARCHAIN_OPERATIONS_MAX_CONCURRENT_LLM_CALLS" -> "8"))
      )
    }
  }

  private def llmCalls(c: Component[_], text: String, env: Map[String, String]): Int =
    c match {
      case Component.Rag      => okOf(Component.Rag, text, env).operations.maxConcurrentLlmCalls
      case Component.Services =>
        okOf(Component.Services, text, env).operations.maxConcurrentLlmCalls
      case Component.Application =>
        okOf(Component.Application, text, env).operations.maxConcurrentLlmCalls
      case other => fail("not a component with operations: " + other)
    }

  test("an env value for another component's field does not leak into a component's result") {
    val h = okOf(Component.Hadoop, hadoopOnly, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "9500"))
    assert(!h.flatten.exists(_._1 == "neptune.port"))
    assert(!h.flatten.exists(_._2 == "9500"))
    // a defaulted field of another component is not carried either
    assert(!okOf(Component.Hadoop, hadoopOnly).flatten.exists(_._1.startsWith("service.")))
  }

  test("an unknown SCHOLARCHAIN_ name is reported for every component, by name only") {
    allComponents.foreach { c =>
      val text = if (c.wire == "hadoop") hadoopOnly else complete
      val ps =
        problemsOf(c, text, Map("SCHOLARCHAIN_NOT_A_SETTING_EXAMPLE" -> "qzx-unknown-value-7"))
      assert(
        ps.exists(p =>
          p.kind == ProblemKind.Unknown && p.envVars == Vector("SCHOLARCHAIN_NOT_A_SETTING_EXAMPLE")
        ),
        s"$c: $ps"
      )
      assert(!everything(ps).contains("qzx-unknown-value-7"), everything(ps))
    }
  }

  // ---- messages never hold a supplied value --------------------------------------------------------------------------

  test(
    "no message of any problem contains a supplied value (sentinels, env and file, every component)"
  ) {
    val s1 = "qzx-sentinel-AAA-11"
    val s2 = "qzx-sentinel-BBB-22"
    val s3 = "QZX Sentinel CCC 33!"
    allComponents.foreach { c =>
      val text = if (c.wire == "hadoop") hadoopOnly else complete
      // invalid values through the environment
      val envBad = problemsOf(
        c,
        text,
        Map(
          "SCHOLARCHAIN_CURATED_BUCKET" -> s3,
          "SCHOLARCHAIN_LOG_LEVEL" -> s1,
          "SCHOLARCHAIN_UNKNOWN_X" -> s2
        )
      )
      Seq(s1, s2, s3).foreach(s => assert(!everything(envBad).contains(s), s"$c leaked $s"))
      assert(envBad.size >= 3, envBad.toString)
      // a conflict
      val conflict =
        problemsOf(c, text, Map("SCHOLARCHAIN_CURATED_BUCKET" -> s1, "CURATED_BUCKET" -> s2))
      Seq(s1, s2).foreach(s => assert(!everything(conflict).contains(s), s"$c leaked $s"))
      // an invalid value in the file
      val fileBad = problemsOf(
        c,
        edit(text, "curatedBucket = \"example-fixture-curated\"", "curatedBucket = \"" + s3 + "\"")
      )
      assert(!everything(fileBad).contains(s3), s"$c leaked from the file")
      assert(fileBad.exists(_.path == "storage.curatedBucket"), fileBad.toString)
    }
  }

  // ---- F3: integer -0 in configuration --------------------------------------------------------------------------------

  // maxWorkflowRetries is an integer field whose range starts at 0, so -0 is judged as a number
  private val retriesPath = "operations.maxWorkflowRetries"
  private def retries(text: String, env: Map[String, String] = noEnv): Int =
    okOf(Component.Rag, text, env).operations.maxWorkflowRetries

  test("F3: integer -0 from the environment is accepted as 0 and canonical 0") {
    assertResult(0)(retries(complete, Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "-0")))
    val negative = okOf(
      Component.Rag,
      complete,
      Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "-0")
    )
    assertEquals(negative.flatten.toMap.get(retriesPath), Some("0"))
    // equal to the plain 0, whatever the spelling
    val plain = okOf(
      Component.Rag,
      complete,
      Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "0")
    )
    assertResult(plain)(negative)
    assertResult(plain.flatten)(negative.flatten)
  }

  test("F3: integer -0 from the file is accepted as 0 and canonical 0") {
    val text = complete + "\noperations { maxWorkflowRetries = -0 }\n"
    val c = okOf(Component.Rag, text)
    assertResult(0)(c.operations.maxWorkflowRetries)
    assertEquals(c.flatten.toMap.get(retriesPath), Some("0"))
    assertResult(
      okOf(Component.Rag, complete + "\noperations { maxWorkflowRetries = 0 }\n").flatten
    )(c.flatten)
    // the whole-application loader agrees
    assertResult(0)(okOf(Component.Application, text).operations.maxWorkflowRetries)
  }

  test("F3: only exactly -0 is new: +0, 00, -00, 0.0, -0.0, 0e0 and a padded -0 stay rejected") {
    Seq("+0", "00", "-00", "0.0", "-0.0", "0e0", "-0e0", "0E0", " -0", "-0 ", "- 0", "--0")
      .foreach { t =>
        val ps = problemsOf(
          Component.Rag,
          complete,
          Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> t)
        )
        assert(
          ps.exists(p => p.kind == ProblemKind.Invalid && p.path == retriesPath),
          s"'$t' was accepted or misreported: $ps"
        )
      }
    // an ordinary negative number is still out of range, and -0 gets no bypass of the range check
    assert(
      ConfigLoader
        .loadText(
          complete,
          "contract-test",
          Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "-1")
        )
        .isLeft
    )
  }

  test(
    "F3: -0 is judged as 0: a field whose range starts at 1 rejects it, with an Invalid problem"
  ) {
    val ps = problemsOf(Component.Storage, complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "-0"))
    assertEquals(ps.map(p => (p.kind, p.path)), Vector((ProblemKind.Invalid, "neptune.port")))
    val fromFile = problemsOf(Component.Storage, edit(complete, "port = 9301", "port = -0"))
    assertEquals(fromFile.map(p => (p.kind, p.path)), Vector((ProblemKind.Invalid, "neptune.port")))
  }

  test("F3: -0.0 for a double field is still rejected, and a decimal rejects -0 too") {
    Seq("-0.0", "-0", "-0e0").foreach { t =>
      val ps = problemsOf(
        Component.EntityResolution,
        complete,
        Map("SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD" -> t)
      )
      assert(
        ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "matching.rejectThreshold"),
        s"'$t': $ps"
      )
    }
    val inFile = problemsOf(
      Component.EntityResolution,
      edit(complete, "rejectThreshold = 0.23", "rejectThreshold = -0.0")
    )
    assert(inFile.exists(_.path == "matching.rejectThreshold"), inFile.toString)
    // a plain 0 and 0.0 are accepted
    assertResult(0.0)(
      okOf(
        Component.EntityResolution,
        complete,
        Map("SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD" -> "0")
      ).matching.rejectThreshold
    )
    assertResult(0.0)(
      okOf(
        Component.EntityResolution,
        complete,
        Map("SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD" -> "0.0")
      ).matching.rejectThreshold
    )
  }

  private def assertEquals[A](actual: A, expected: A): Unit = assertResult(expected)(actual)

  // ---- S3 Vectors names (ChatGPT-reported AWS rules, not verified locally) -------------------------------------------------------------

  // The two rules below come from the human order, which attributes them to ChatGPT's external
  // reading of the AWS pages s3-vectors-buckets-naming.html and s3-vectors-indexes.html. They are
  // "ChatGPT-reported AWS rules, not verified locally": no page was read by this test engineer, and no
  // AWS request is made. Vector bucket: 3-63 chars, lowercase letters, digits and hyphens, starting
  // and ending alphanumeric, no dots. Index: the same with dots allowed.

  private def withVectorBucket(name: String): String =
    edit(complete, "vectorBucket = \"example-fixture-vectors\"", "vectorBucket = \"" + name + "\"")

  private def vectorBucketOk(name: String): Boolean =
    ConfigLoader.loadComponentText(Component.Storage, withVectorBucket(name), "c", noEnv).isRight

  private def withIndex(name: String): String =
    edit(
      complete,
      "researchers = \"example-fixture-idx-researchers\"",
      "researchers = \"" + name + "\""
    )

  private def indexOk(name: String): Boolean =
    ConfigLoader.loadComponentText(Component.Storage, withIndex(name), "c", noEnv).isRight

  test("S3 Vectors (ChatGPT-reported AWS rules, not verified locally): vector bucket boundaries") {
    assert(!vectorBucketOk("ab"), "2 characters")
    assert(vectorBucketOk("abc"), "3 characters")
    assert(vectorBucketOk("a" * 63), "63 characters")
    assert(!vectorBucketOk("a" * 64), "64 characters")
    assert(vectorBucketOk("a-b"))
    assert(vectorBucketOk("123"))
    assert(vectorBucketOk("a" + "-" * 61 + "b"), "interior hyphens only")
    assert(vectorBucketOk("example-contract-vectors-0"))
  }

  test(
    "S3 Vectors (ChatGPT-reported AWS rules, not verified locally): vector bucket rejects dots etc."
  ) {
    Seq(
      "example.vector.bucket",
      "abc.def",
      "a.b",
      "-abc",
      "abc-",
      "Abc",
      "abC",
      "ab_c",
      "ab c",
      "ab/c",
      "abcé"
    ).foreach(n => assert(!vectorBucketOk(n), n))
    // the error names the field and never the value
    val ps = problemsOf(Component.Storage, withVectorBucket("qzx.dotted.sentinel"))
    assert(
      ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "s3Vectors.vectorBucket"),
      ps.toString
    )
    assert(!everything(ps).contains("qzx.dotted.sentinel"), everything(ps))
    // the same rule through the environment, and through the alias
    assert(
      problemsOf(Component.Storage, complete, Map("SCHOLARCHAIN_VECTOR_BUCKET" -> "has.dot"))
        .exists(_.path == "s3Vectors.vectorBucket")
    )
    assert(
      problemsOf(Component.Storage, complete, Map("VECTOR_BUCKET" -> "has.dot"))
        .exists(_.path == "s3Vectors.vectorBucket")
    )
  }

  test("S3 Vectors (ChatGPT-reported AWS rules, not verified locally): index name accepts dots") {
    assert(!indexOk("ab"), "2 characters")
    assert(indexOk("abc"), "3 characters")
    assert(indexOk("a" * 63), "63 characters")
    assert(!indexOk("a" * 64), "64 characters")
    assert(indexOk("a.b"))
    assert(indexOk("example.index.v1"))
    assert(indexOk("a.b-c.d1"))
    assert(indexOk("1.2"))
    Seq(".ab", "ab.", "-ab", "ab-", "Ab", "ab_c", "ab c", "a/b").foreach(n =>
      assert(!indexOk(n), n)
    )
    val ps = problemsOf(Component.Storage, withIndex("QZX.Bad.Index!"))
    assert(
      ps.exists(p => p.kind == ProblemKind.Invalid && p.path == "s3Vectors.indexes.researchers")
    )
    assert(!everything(ps).contains("QZX.Bad.Index!"), everything(ps))
  }

  test(
    "S3 Vectors (ChatGPT-reported AWS rules, not verified locally): all five indexes take dots"
  ) {
    val paths = Seq(
      "researchers",
      "communities",
      "abstracts",
      "paths",
      "topicInstitutions"
    )
    paths.foreach { name =>
      val from = complete.linesIterator.find(_.trim.startsWith(name + " = ")).get.trim
      val c = okOf(
        Component.Storage,
        edit(complete, from, name + " = \"ex.dotted." + name.toLowerCase + "\"")
      )
      assert(c.flatten.exists(_._2 == "ex.dotted." + name.toLowerCase), name)
    }
  }

  test(
    "S3 Vectors: the four data buckets keep the generic rule, and a dotted data bucket still loads"
  ) {
    // existing behavior, verified by running it before asserting: a dotted data bucket name loads
    val dotted =
      edit(complete, "rawBucket = \"example-fixture-raw\"", "rawBucket = \"example.fixture.raw\"")
    assertResult("example.fixture.raw")(okOf(Component.Storage, dotted).storage.rawBucket)
    assertResult("example.fixture.raw")(okOf(Component.Hadoop, dotted).rawBucket)
    // the same dotted name is NOT accepted for a vector bucket
    assert(!vectorBucketOk("example.fixture.raw"))
    // the generic rule still bounds the data buckets: 3..63, no upper case, not an IPv4 shape
    Seq("ab", "a" * 64, "Example-Raw", "192.168.1.1", "-abc", "ab-").foreach { n =>
      val text = edit(complete, "rawBucket = \"example-fixture-raw\"", "rawBucket = \"" + n + "\"")
      assert(load(text).isLeft, n)
    }
    Seq("abc", "a" * 63).foreach { n =>
      val text = edit(complete, "rawBucket = \"example-fixture-raw\"", "rawBucket = \"" + n + "\"")
      assert(load(text).isRight, n)
    }
  }

  private def load(text: String) = ConfigLoader.loadText(text, "contract-test", noEnv)

  test("component text loads through a file as well, using the same names") {
    val dir = Files.createTempDirectory("scholarchain-contract-env")
    val file = dir.resolve("hadoop.example.conf")
    try {
      Files.write(file, hadoopOnly.getBytes(StandardCharsets.UTF_8))
      val ps = ConfigLoader.loadComponentFile(
        Component.Hadoop,
        file,
        Map("SCHOLARCHAIN_RAW_BUCKET" -> " ")
      )
      assertResult(Vector(ProblemKind.Invalid))(ps.left.toOption.get.map(_.kind))
    } finally {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
    }
  }

  // ---- 19 D4: matching.blockingMaxContextKeysPerMention through the environment ----------------

  private val contextVar = "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"
  private val contextPath = "matching.blockingMaxContextKeysPerMention"

  private def contextKeys(c: Component[_], text: String, env: Map[String, String]): Int =
    c match {
      case Component.Application =>
        okOf(Component.Application, text, env).matching.blockingMaxContextKeysPerMention
      case Component.EntityResolution =>
        okOf(Component.EntityResolution, text, env).matching.blockingMaxContextKeysPerMention
      case Component.Hadoop => okOf(Component.Hadoop, text, env).blocking.maxContextKeysPerMention
      case other            => fail("not a component that interprets the field: " + other)
    }

  test("D4: the new variable is env > file for Application, EntityResolution and Hadoop") {
    Seq[Component[_]](Component.Application, Component.EntityResolution, Component.Hadoop)
      .foreach { c =>
        val text = if (c.wire == "hadoop") hadoopOnly else complete
        assertResult(7, c.toString)(contextKeys(c, text, noEnv))
        assertResult(9999, c.toString)(contextKeys(c, text, Map(contextVar -> "9999")))
        // the file may leave it out when the environment supplies it
        val without = edit(text, "  blockingMaxContextKeysPerMention = 7\n", "")
        assertResult(3, c.toString)(contextKeys(c, without, Map(contextVar -> "3")))
      }
  }

  test("D4: a blank or invalid new variable is an Invalid problem naming it, never echoing it") {
    Seq[Component[_]](Component.Application, Component.EntityResolution, Component.Hadoop)
      .foreach { c =>
        val text = if (c.wire == "hadoop") hadoopOnly else complete
        Seq("", "  ", "0", "10001", "qzx-context-sentinel-41", "2.5").foreach { v =>
          val ps = problemsOf(c, text, Map(contextVar -> v))
          assert(
            ps.exists(p =>
              p.kind == ProblemKind.Invalid && p.path == contextPath && p.envVars.contains(
                contextVar
              )
            ),
            s"$c '$v': $ps"
          )
          if (v.startsWith("qzx")) assert(!everything(ps).contains(v), everything(ps))
        }
      }
  }

  test("D4: SparkAnalytics, Storage, Rag and Services ignore the new variable, valid or not") {
    Seq[Component[_]](
      Component.SparkAnalytics,
      Component.Storage,
      Component.Rag,
      Component.Services
    ).foreach { c =>
      Seq("", "0", "qzx-context-sentinel-42").foreach { v =>
        ConfigLoader.loadComponentText(c, complete, "contract-test", Map(contextVar -> v)) match {
          case Right(cfg) =>
            val flat = cfg.asInstanceOf[ComponentConfig].flatten
            assert(!flat.exists(_._1 == contextPath), s"$c")
          case Left(ps) => fail(s"$c '$v' should be ignored: $ps")
        }
      }
    }
  }
}
