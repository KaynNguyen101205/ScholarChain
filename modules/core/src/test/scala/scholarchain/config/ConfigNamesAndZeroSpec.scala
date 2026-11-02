package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Two small rule sets of the configuration layer: integer `-0`, and the distinct S3 Vectors name
  * grammars. Shared test source for the `core` and `core212` variants.
  *
  * The S3 Vectors rules are as reported by the project's external reader (ChatGPT) from the AWS
  * pages; neither page was read here, so every expectation below is the reported rule and is
  * UNVERIFIED locally. No AWS request is made.
  */
class ConfigNamesAndZeroSpec extends AnyFunSuite {

  // ---- integer -0 ---------------------------------------------------------------------------------

  test("the exact text -0 is the integer 0 for a field whose range includes 0") {
    assertResult(Right(0))(Strict.int("-0", 0, 10))
    assertResult(Right(0))(Strict.int("0", 0, 10))
    // judged by value: a range that excludes 0 rejects it, like "0"
    assert(Strict.int("-0", 1, 10).isLeft)
    assert(Strict.int("0", 1, 10).isLeft)
  }

  test("every other signed, padded or fractional spelling of zero is still rejected") {
    Vector("+0", "-00", "00", "0.0", "-0.0", "0e0", "-0e0", "0x0", " -0", "-0 ", "- 0", "--0", "-")
      .foreach(bad => assert(Strict.int(bad, 0, 10).isLeft, bad))
    assert(Strict.int("-1", 0, 10).isLeft)
    assert(Strict.int(null, 0, 10).isLeft)
  }

  test("from the environment, -0 reads as 0 and is canonical 0 in the flat view") {
    val cfg = loadComplete(Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "-0"))
    assertResult(0)(cfg.operations.maxWorkflowRetries)
    assertResult("0")(flat(cfg)("operations.maxWorkflowRetries"))
    assertResult(flat(loadComplete(Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> "0"))))(
      flat(cfg)
    )
  }

  test("in the file, -0 reads as 0 and is canonical 0 in the flat view") {
    val cfg = ok(load(withLines(complete, "operations.maxWorkflowRetries = -0")))
    assertResult(0)(cfg.operations.maxWorkflowRetries)
    assertResult("0")(flat(cfg)("operations.maxWorkflowRetries"))
  }

  test("a field whose range excludes 0 still rejects -0, without echoing the value") {
    val ps = problems(load(complete, Map("SCHOLARCHAIN_NEPTUNE_PORT" -> "-0")))
    assertResult(Vector((ProblemKind.Invalid, "neptune.port")))(ps.map(p => (p.kind, p.path)))
    val file = problems(load(withLines(complete, "neptune.port = -0")))
    assertResult(Vector((ProblemKind.Invalid, "neptune.port")))(file.map(p => (p.kind, p.path)))
  }

  test("other zero spellings stay rejected for an integer field, from env and file") {
    Vector("+0", "-00", "00", "0.0", "-0.0", "0e0").foreach { bad =>
      val ps = problems(
        load(complete, Map("SCHOLARCHAIN_OPERATIONS_MAX_WORKFLOW_RETRIES" -> bad))
      )
      assertResult(Vector("operations.maxWorkflowRetries"), bad)(ps.map(_.path))
    }
    Vector("0.0", "-0.0").foreach { bad =>
      assert(load(withLines(complete, "operations.maxWorkflowRetries = " + bad)).isLeft, bad)
    }
  }

  test("a decimal field keeps rejecting negative zero, in both spellings") {
    Vector("-0", "-0.0").foreach { bad =>
      val ps = problems(load(complete, Map("SCHOLARCHAIN_MATCHING_REJECT_THRESHOLD" -> bad)))
      assertResult(Vector("matching.rejectThreshold"), bad)(ps.map(_.path))
      assert(ps.head.message.contains("negative zero"), bad)
    }
    assert(Strict.decimal("-0.0").left.exists(_.contains("negative zero")))
    assert(Strict.decimal("0.0").isRight)
  }

  // ---- S3 Vectors bucket and index names --------------------------------------------------------------

  private def repeat(c: Char, n: Int): String = new String(Array.fill(n)(c))

  test("a vector bucket name: 3 to 63 lowercase letters, digits and hyphens, no dots") {
    val good = Vector(
      "abc",
      "a-b",
      "a--b",
      "000",
      "a1b",
      repeat('a', 63),
      "a" + repeat('-', 61) + "b"
    )
    good.foreach(n => assert(Grammar.isVectorBucketName(n), n))
    val bad = Vector(
      "",
      "a",
      "ab",
      repeat('a', 64),
      "-ab",
      "ab-",
      "-abc-",
      ".ab",
      "ab.",
      "a.b",
      "ab.cd",
      "a..b",
      "ABC",
      "abC",
      "a_b",
      "a b",
      "abc\n",
      "abé",
      "abａ"
    )
    bad.foreach(n => assert(!Grammar.isVectorBucketName(n), n))
  }

  test("an index name: 3 to 63 lowercase letters, digits, hyphens and dots") {
    val good = Vector(
      "abc",
      "a-b",
      "a.b",
      "a1.b2",
      "1.2.3",
      repeat('a', 63),
      "a" + repeat('.', 61) + "b",
      // Not forbidden by the reported rules, so not rejected here: no extra restriction is invented.
      "a..b",
      "a.-b",
      "a-.b"
    )
    good.foreach(n => assert(Grammar.isIndexName(n), n))
    val bad = Vector(
      "",
      "a",
      "ab",
      repeat('a', 64),
      "-ab",
      "ab-",
      ".ab",
      "ab.",
      "ABC",
      "abC",
      "a_b",
      "a b",
      "abc\n",
      "abé"
    )
    bad.foreach(n => assert(!Grammar.isIndexName(n), n))
  }

  test("the two rules differ exactly on the dot, and the data-bucket rule is unchanged") {
    assert(Grammar.isIndexName("a.b"))
    assert(!Grammar.isVectorBucketName("a.b"))
    // The generic S3 bucket rule still allows dots (used for the four data buckets).
    assert(Grammar.isBucketName("my.data.bucket"))
    assert(!Grammar.isBucketName("my..bucket"))
    assert(!Grammar.isBucketName("192.168.0.1"))
  }

  test(
    "the loader applies the vector bucket rule to the vector bucket and the index rule to indexes"
  ) {
    val dotted = problems(load(complete, Map("SCHOLARCHAIN_VECTOR_BUCKET" -> "my.vector.bucket")))
    assertResult(Vector((ProblemKind.Invalid, "s3Vectors.vectorBucket")))(
      dotted.map(p => (p.kind, p.path))
    )
    assert(dotted.head.message.contains("no dots"))
    assert(!shown(dotted).contains("my.vector.bucket"))
    // The alias is judged by the same rule.
    assert(load(complete, Map("VECTOR_BUCKET" -> "my.vector.bucket")).isLeft)
    assertResult("my-vector-bucket")(
      loadComplete(Map("SCHOLARCHAIN_VECTOR_BUCKET" -> "my-vector-bucket")).s3Vectors.vectorBucket
    )
    val index = loadComplete(Map("SCHOLARCHAIN_VECTOR_INDEX_PATHS" -> "paths.v1.index"))
    assertResult("paths.v1.index")(index.s3Vectors.indexes.paths)
    assert(load(withLines(complete, "s3Vectors.indexes.paths = \"paths..v1\"")).isRight)
    assert(load(withLines(complete, "s3Vectors.indexes.paths = \"p\"")).isLeft)
    assert(load(withLines(complete, "s3Vectors.vectorBucket = \"a.b-c\"")).isLeft)
    // A data bucket may still contain dots.
    assertResult("my.data.bucket")(
      loadComplete(Map("SCHOLARCHAIN_RAW_BUCKET" -> "my.data.bucket")).storage.rawBucket
    )
  }

  test("a null or ill-formed vector bucket or index text is a Left, never an exception") {
    assert(Strict.vectorBucket(null).isLeft)
    assert(Strict.index(null).isLeft)
    assert(Strict.vectorBucket("ab\ud800").isLeft)
    assert(Strict.index("ab\ud800").isLeft)
  }
}
