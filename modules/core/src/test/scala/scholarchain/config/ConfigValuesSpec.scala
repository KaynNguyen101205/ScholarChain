package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Graph windows and bridge parameters: the two structured settings. */
class ConfigValuesSpec extends AnyFunSuite {

  private def windowsFile(entries: String*): String =
    withLines(complete, "graph.windows = [" + entries.mkString("\n") + "]")

  private def window(label: String, start: Int, end: Int): String =
    "{ label = \"" + label + "\", startYear = " + start + ", endYear = " + end + " }"

  private def windowsEnv(text: String): Vector[ConfigProblem] =
    problems(load(complete, Map("SCHOLARCHAIN_GRAPH_WINDOWS" -> text)))

  // ---- windows ----------------------------------------------------------------------------------

  test("a window whose start year is after its end year is rejected, from the file") {
    val ps = problems(load(windowsFile(window("example-window-a", 2010, 2001))))
    assertResult(Vector((ProblemKind.Invalid, "graph.windows")))(ps.map(p => (p.kind, p.path)))
    assert(ps.head.message.contains("endYear must not be before startYear"))
  }

  test("a window whose start year is after its end year is rejected, from the environment") {
    val ps = windowsEnv("example-window-a=2010-2001")
    assertResult(Vector((ProblemKind.Invalid, "graph.windows")))(ps.map(p => (p.kind, p.path)))
    assertResult(Vector("SCHOLARCHAIN_GRAPH_WINDOWS"))(ps.head.envVars)
    assert(!shown(ps).contains("2010"))
  }

  test("a one-year window (start equals end) is valid") {
    val cfg = ok(load(windowsFile(window("example-window-a", 2005, 2005))))
    assertResult(Vector(GraphWindow("example-window-a", 2005, 2005)))(cfg.windows)
  }

  test("windows are stored in a deterministic order whatever order they are given") {
    val a = ok(load(windowsFile(window("w-b", 2006, 2010), window("w-a", 2001, 2005))))
    val b = ok(load(windowsFile(window("w-a", 2001, 2005), window("w-b", 2006, 2010))))
    assertResult(a)(b)
    assertResult(Vector("w-a", "w-b"))(a.windows.map(_.label))
    val tie = ok(load(windowsFile(window("w-z", 2001, 2005), window("w-a", 2001, 2005))))
    assertResult(Vector("w-a", "w-z"))(tie.windows.map(_.label))
    val ends = ok(load(windowsFile(window("w-a", 2001, 2009), window("w-b", 2001, 2003))))
    assertResult(Vector("w-b", "w-a"))(ends.windows.map(_.label))
  }

  test("window problems are specific: labels, years, shape, duplicates, count") {
    val cases = Vector(
      windowsFile(window("has space", 2001, 2005)),
      windowsFile(window("w-a", 999, 2005)),
      windowsFile(window("w-a", 2001, 10000)),
      windowsFile(window("w-a", 2001, 2005), window("w-a", 2006, 2010)),
      windowsFile("{ label = \"w-a\", startYear = 2001 }"),
      windowsFile("{ label = \"w-a\", startYear = 2001, endYear = 2005, extra = 1 }"),
      windowsFile("\"not-an-object\""),
      windowsFile("{ label = \"w-a\", startYear = 2001.5, endYear = 2005 }"),
      windowsFile("{ label = \"w-a\", startYear = \"2001x\", endYear = 2005 }"),
      windowsFile("{ label = \"\", startYear = 2001, endYear = 2005 }"),
      withLines(complete, "graph.windows = []"),
      withLines(complete, "graph.windows = { a = 1 }"),
      windowsFile((1 to 33).map(i => window("w-" + i, 2000 + i, 2000 + i)): _*)
    )
    cases.foreach { text =>
      val ps = problems(load(text))
      assert(ps.nonEmpty && ps.forall(_.path.startsWith("graph.windows")), shown(ps))
      assert(
        ps.forall(p => p.kind == ProblemKind.Invalid || p.kind == ProblemKind.Missing),
        shown(ps)
      )
    }
    assert(load(windowsFile((1 to 32).map(i => window("w-" + i, 2000 + i, 2000 + i)): _*)).isRight)
  }

  test("the environment form of windows is strict") {
    Vector(
      "a",
      "a=",
      "=2001-2005",
      "a=2001",
      "a=2001-",
      "a=01-05",
      "a=2001-2005,",
      ",a=2001-2005",
      "a=2001-2005,a=2006-2010",
      "a=2001-2005;b=2006-2010",
      "a=2001 - 2005",
      "a=0999-1005",
      "a=2001-10000",
      "has space=2001-2005"
    ).foreach { bad =>
      val ps = windowsEnv(bad)
      assert(
        ps.nonEmpty && ps.forall(p => p.kind == ProblemKind.Invalid && p.path == "graph.windows"),
        bad
      )
      assert(ps.forall(_.envVars == Vector("SCHOLARCHAIN_GRAPH_WINDOWS")), bad)
    }
    val cfg = loadComplete(Map("SCHOLARCHAIN_GRAPH_WINDOWS" -> "late=2006-2010,early=2001-2005"))
    assertResult(Vector(GraphWindow("early", 2001, 2005), GraphWindow("late", 2006, 2010)))(
      cfg.windows
    )
  }

  test("windows may overlap: that is a policy choice left to the graph owner") {
    val cfg = ok(load(windowsFile(window("w-a", 2001, 2008), window("w-b", 2005, 2010))))
    assertResult(2)(cfg.windows.size)
  }

  // ---- bridge parameters --------------------------------------------------------------------------

  private def paramsFile(body: String): String =
    // A null first, because HOCON merges two objects assigned to the same key.
    withLines(complete, "bridge.parameters = null", "bridge.parameters = { " + body + " }")

  test("bridge parameters are finite numbers, ordered by name, and may be negative or empty") {
    val cfg = ok(load(paramsFile("zeta = -2.5, alpha = 1e-3, mid = 0")))
    assertResult(Vector("alpha", "mid", "zeta"))(cfg.bridge.parameters.map(_.name))
    assertResult(Vector(0.001, 0.0, -2.5))(cfg.bridge.parameters.map(_.value))
    assertResult(Vector.empty[BridgeParameter])(ok(load(paramsFile(""))).bridge.parameters)
  }

  test("bridge parameter problems: non-numeric, non-finite, negative zero, bad name") {
    val bad = Vector(
      "a = \"high\"",
      "a = true",
      "a = \"NaN\"",
      "a = \"Infinity\"",
      "a = 1e999",
      "a = \"-0.0\"",
      "a = [1]",
      "a = { b = 1 }",
      "\"has space\" = 1",
      "\"a.b\" = 1",
      "\"1a\" = 1",
      "\"\" = 1"
    )
    bad.foreach { body =>
      val ps = problems(load(paramsFile(body)))
      assert(ps.nonEmpty, body)
      assert(ps.forall(_.path.startsWith("bridge.parameters")), body + ": " + shown(ps))
    }
  }

  test("at most 32 bridge parameters") {
    val many = (1 to 33).map(i => "p" + i + " = " + i).mkString(", ")
    assertResult(Vector("bridge.parameters"))(problems(load(paramsFile(many))).map(_.path))
    assert(load(paramsFile((1 to 32).map(i => "p" + i + " = " + i).mkString(", "))).isRight)
  }

  test("the environment form of bridge parameters is strict and replaces the file's object") {
    val cfg = loadComplete(Map("SCHOLARCHAIN_BRIDGE_PARAMETERS" -> "b=2,a=-1.5"))
    assertResult(Vector(BridgeParameter("a", -1.5), BridgeParameter("b", 2.0)))(
      cfg.bridge.parameters
    )
    Vector(
      "a",
      "a=",
      "=1",
      "a=x",
      "a=1,a=2",
      "a=1;b=2",
      "a=NaN",
      "a=1e999",
      "a=-0",
      "a b=1",
      "a.b=1"
    ).foreach { bad =>
      val ps = problems(load(complete, Map("SCHOLARCHAIN_BRIDGE_PARAMETERS" -> bad)))
      assert(
        ps.nonEmpty && ps.forall(p =>
          p.kind == ProblemKind.Invalid && p.path == "bridge.parameters"
        ),
        bad
      )
      assert(ps.forall(_.envVars == Vector("SCHOLARCHAIN_BRIDGE_PARAMETERS")), bad)
    }
  }

  test("an unset bridge parameters key is missing: the measure's parameters are never defaulted") {
    val without = complete.replaceAll("(?s)parameters \\{.*?\\}\\n", "")
    assert(without != complete)
    val ps = problems(load(without))
    assertResult(Vector((ProblemKind.Missing, "bridge.parameters")))(ps.map(p => (p.kind, p.path)))
    assertResult(Vector("SCHOLARCHAIN_BRIDGE_PARAMETERS"))(ps.head.envVars)
  }

  test("the measure and the versions are labels, never defaulted") {
    Vector(
      ("SCHOLARCHAIN_BRIDGE_MEASURE", "bridge.measure"),
      ("SCHOLARCHAIN_MATCHING_POLICY_VERSION", "matching.policyVersion"),
      ("SCHOLARCHAIN_RETRIEVAL_FUSION_POLICY_VERSION", "retrieval.fusionPolicyVersion")
    ).foreach { case (variable, path) =>
      Vector("has space", "-leading", "with/slash", "", "x" * 129).foreach { bad =>
        if (bad.trim.nonEmpty) {
          val ps = problems(load(complete, Map(variable -> bad)))
          assertResult(Vector(path), bad)(ps.map(_.path))
        }
      }
    }
  }
}
