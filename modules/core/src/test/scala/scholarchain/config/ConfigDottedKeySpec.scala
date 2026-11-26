package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** A quoted key that contains a dot is a literal key, not a nested path. HOCON itself reads an
  * unquoted `a.b = 1` as the nested object `a { b = 1 }`. The loader walks the parsed objects one
  * segment at a time, so it can tell the two apart; it never flattens both into one dotted text.
  *
  * Rule, decided and documented: a literal dotted key is rejected in every case where the loader
  * interprets or walks the structure (the contents of an uninterpreted open map are not walked),
  * including when its text equals a schema leaf path, because no schema key is a literal dotted key
  * and silently ignoring it would drop an operator's override.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class ConfigDottedKeySpec extends AnyFunSuite {

  private def unknowns(ps: Vector[ConfigProblem]): Vector[ConfigProblem] =
    ps.filter(_.kind == ProblemKind.Unknown)

  test("a quoted dotted top-level key that spells a schema path is an actionable problem") {
    val ps = problems(load(withLines(complete, "\"neptune.iamAuthEnabled\" = false")))
    assertResult(Vector((ProblemKind.Unknown, "\"neptune.iamAuthEnabled\"")))(
      ps.map(p => (p.kind, p.path))
    )
    val m = ps.head.message
    assert(m.contains("literal dotted key"), m)
    assert(m.contains("not a nested path"), m)
    assert(m.contains("nested"), m)
    // The default is not silently replaced: the override was dropped, so the load fails instead.
    assert(load(withLines(complete, "neptune.iamAuthEnabled = false")).isRight)
  }

  test("a quoted dotted key inside a section is a problem naming the section and the key") {
    val ps = problems(load(withLines(complete, "neptune { \"iam.authEnabled\" = false }")))
    assertResult(Vector((ProblemKind.Unknown, "neptune.\"iam.authEnabled\"")))(
      ps.map(p => (p.kind, p.path))
    )
    assert(ps.head.message.contains("literal dotted key"))
  }

  test("the nested spellings still load and take effect") {
    val sectioned = ok(load(withLines(complete, "neptune { iamAuthEnabled = false }")))
    assertResult(false)(sectioned.neptune.iamAuthEnabled)
    val unquotedDotted = ok(load(withLines(complete, "neptune.iamAuthEnabled = false")))
    assertResult(false)(unquotedDotted.neptune.iamAuthEnabled)
    // Quotes around a segment that has no dot do not make a literal dotted key.
    val quotedSegments = ok(load(withLines(complete, "\"neptune\".\"iamAuthEnabled\" = false")))
    assertResult(false)(quotedSegments.neptune.iamAuthEnabled)
    val quotedSection = ok(load(withLines(complete, "\"neptune\" { \"iamAuthEnabled\" = false }")))
    assertResult(false)(quotedSection.neptune.iamAuthEnabled)
    assertResult(sectioned)(unquotedDotted)
  }

  test("a literal dotted key is rejected in all cases: every schema path, at the top level") {
    ConfigFields.all.foreach { f =>
      val ps = problems(load(withLines(complete, "\"" + f.path + "\" = \"zq-value-zq\"")))
      assertResult(Vector((ProblemKind.Unknown, "\"" + f.path + "\"")), f.path)(
        ps.map(p => (p.kind, p.path))
      )
      assert(!shown(ps).contains("zq-value-zq"), f.path)
    }
  }

  test("a literal dotted key does not satisfy a required field: the load lists both problems") {
    val text = complete.replace("  port = 9101\n", "") + "\n\"neptune.port\" = 9101\n"
    val ps = problems(load(text))
    assertResult(
      Set((ProblemKind.Unknown, "\"neptune.port\""), (ProblemKind.Missing, "neptune.port"))
    )(ps.map(p => (p.kind, p.path)).toSet)
  }

  test("a literal dotted key at any depth, or one that is no schema path, is rejected") {
    val ps = problems(
      load(
        withLines(
          complete,
          "\"a.b\" = 1",
          "\"extra.key.deeper\" = 1",
          "storage { \"dynamodb.evidenceTable\" = \"x-table\" }",
          "storage.dynamodb { \"x.y\" = 1 }",
          "\".leading\" = 1",
          "\"trailing.\" = 1"
        )
      )
    )
    assert(ps.forall(_.kind == ProblemKind.Unknown), shown(ps))
    assertResult(
      Set(
        "\"a.b\"",
        "\"extra.key.deeper\"",
        "storage.\"dynamodb.evidenceTable\"",
        "storage.dynamodb.\"x.y\"",
        "\".leading\"",
        "\"trailing.\""
      )
    )(ps.map(_.path).toSet)
  }

  test("a literal dotted key whose value looks like a secret is reported without the value") {
    val fakeKeyId = "AKIAIOSFODNN7EXAMPLE"
    val ps = problems(load(withLines(complete, "\"neptune.endpoint\" = \"" + fakeKeyId + "\"")))
    assert(ps.exists(_.kind == ProblemKind.Unknown))
    assert(ps.exists(_.kind == ProblemKind.Secret))
    assert(!shown(ps).contains(fakeKeyId))
  }

  test("a literal dotted key is rejected for every component, even inside another's section") {
    Component.values.foreach { c =>
      val ps = ConfigLoader.loadComponentText(
        c,
        withLines(complete, "neptune { \"iam.authEnabled\" = false }"),
        "t",
        Map.empty[String, String]
      ) match {
        case Left(found) => found
        case Right(_)    => throw new AssertionError(c.wire + " accepted a literal dotted key")
      }
      assertResult(Vector((ProblemKind.Unknown, "neptune.\"iam.authEnabled\"")), c.wire)(
        ps.map(p => (p.kind, p.path))
      )
    }
  }

  test("a dotted key that is not quoted is nested, so an unknown one is reported by its path") {
    val ps = problems(load(withLines(complete, "storage.bogus = 1")))
    assertResult(Vector((ProblemKind.Unknown, "storage.bogus")))(ps.map(p => (p.kind, p.path)))
    assert(!ps.head.message.contains("literal"))
  }

  test("a key with a dot inside bridge.parameters is a bad parameter name, not a schema key") {
    val ps = problems(load(withLines(complete, "bridge.parameters { \"a.b\" = 1 }")))
    assertResult(Vector(ProblemKind.Invalid))(ps.map(_.kind))
    assertResult("bridge.parameters")(ps.head.path)
    assertResult(0)(unknowns(ps).size)
  }
}
