package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Phase 4E C7/D4 (docs/agent-runs/phase-04/next-slice-4e/19, D4): the new required field
  * `matching.blockingMaxContextKeysPerMention`, the three blocking fields that Component.Hadoop
  * interprets, and the deliberate change of the required fields under the unchanged schema
  * `scholarchain-config-v1`. The affected components (Application, EntityResolution, Hadoop) and
  * the unaffected ones (SparkAnalytics, Storage, Rag, Services) are each tested explicitly.
  *
  * Shared test source for the `core` and `core212` variants, with no syntax or API of only one.
  */
class ConfigBlockingSpec extends AnyFunSuite {

  private val path = "matching.blockingMaxContextKeysPerMention"
  private val variable = "SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"
  private val blockingPaths = Vector(
    "matching.blockingMaxBlockSize",
    "matching.blockingMaxCandidatesPerMention",
    "matching.blockingMaxContextKeysPerMention"
  )

  private val affected: Vector[Component[_]] =
    Vector(Component.Application, Component.EntityResolution, Component.Hadoop)
  private val unaffected: Vector[Component[_]] =
    Vector(Component.SparkAnalytics, Component.Storage, Component.Rag, Component.Services)

  private def loadAny(c: Component[_], text: String): Either[Vector[ConfigProblem], Any] =
    ConfigLoader.loadComponentText(c, text, "test-config", Map.empty[String, String])

  private def flatOf(config: Any): Vector[(String, String)] =
    config match {
      case c: ComponentConfig    => c.flatten
      case s: ScholarChainConfig => s.flatten
      case other                 => throw new AssertionError("not a configuration: " + other)
    }

  private val missingFixture = resourceText("config/missing-context-keys-v1.example.conf")
  private val badFixture = resourceText("config/bad-context-keys-v1.example.conf")

  test("the new field: path, type, range, variable, presence and the exact description") {
    val f = ConfigFields.all.find(_.path == path).get
    assertResult("integer 1..10000")(f.valueType)
    assertResult(Vector(variable))(f.envVars)
    assertResult(Presence.Required)(f.presence)
    assertResult(10000)(ConfigBounds.MaxContextKeysPerMention)
    assertResult(
      "Most coauthor-context blocking keys one author mention may produce. A mention above it " +
        "gets none of them, as an explicit, reported outcome."
    )(f.description)
    // Schema order: right after the two existing blocking fields, before retrieval.
    val paths = ConfigFields.all.map(_.path)
    assertResult(paths.indexOf("matching.blockingMaxCandidatesPerMention") + 1)(paths.indexOf(path))
    assertResult(47)(ConfigFields.all.size)
  }

  test("the reworded description of blockingMaxCandidatesPerMention implies no truncation") {
    val f = ConfigFields.all.find(_.path == "matching.blockingMaxCandidatesPerMention").get
    assertResult(
      "Most candidates one author mention may take part in. A mention above it is an explicit, " +
        "reported outcome; candidates are never dropped to fit."
    )(f.description)
  }

  test("no blocking field has a default in any layer, code included") {
    blockingPaths.foreach { p =>
      val f = ConfigFields.all.find(_.path == p).get
      assertResult(Presence.Required, p)(f.presence)
      assertResult(None, p)(f.absentValue)
    }
    val defaults = ConfigDefaults.documented(ConfigVersions.V1) match {
      case Right(pairs) => pairs.map(_._1).toSet
      case Left(ps)     => throw new AssertionError(shown(ps))
    }
    blockingPaths.foreach(p => assert(!defaults.contains(p), p))
  }

  test("the schema stays scholarchain-config-v1") {
    assertResult(Vector("scholarchain-config-v1"))(ConfigVersions.supported)
  }

  test("Hadoop interprets exactly the three blocking fields and no other matching field") {
    assertResult(blockingPaths)(Component.Hadoop.fieldPaths.filter(_.startsWith("matching.")))
    // A Hadoop file may hold any other matching value, valid or not: it is not interpreted.
    val text = resourceText("config/complete-v1.example.conf") +
      "\nmatching { acceptThreshold = \"zq-not-a-number\", policyVersion = \"\" }\n"
    assert(loadAny(Component.Hadoop, text).isRight)
    val h =
      ConfigLoader.loadComponentText(Component.Hadoop, complete, "t", Map.empty[String, String])
    assertResult(Right(BlockingBounds(11, 7, 5)))(h.map(_.blocking))
  }

  test("Hadoop requires every blocking field, and names the variable of each missing one") {
    val noMatching = "configVersion = \"scholarchain-config-v1\"\n" +
      "application { environment = \"example-env\", region = \"zz-example-1\" }\n" +
      "storage { rawBucket = \"example-bucket-placeholder-raw\", " +
      "curatedBucket = \"example-bucket-placeholder-curated\" }\n"
    val ps = loadAny(Component.Hadoop, noMatching).left.toOption.get
    assertResult(blockingPaths.toSet)(ps.map(_.path).toSet)
    assert(ps.forall(_.kind == ProblemKind.Missing))
    ps.foreach(p => assert(p.envVars.nonEmpty, p.path))
  }

  test("AFFECTED: Application, EntityResolution and Hadoop reject a v1 file without the field") {
    affected.foreach { c =>
      val ps = loadAny(c, missingFixture).left.toOption.getOrElse(fail(c.wire + " loaded it"))
      assertResult(Vector((ProblemKind.Missing, path)), c.wire)(ps.map(p => (p.kind, p.path)))
      assertResult(Vector(variable), c.wire)(ps.head.envVars)
    }
    // The full loader is the Application case.
    assertResult(Vector(path))(problems(load(missingFixture)).map(_.path))
  }

  test("UNAFFECTED: SparkAnalytics, Storage, Rag and Services still load the same v1 file") {
    unaffected.foreach { c =>
      val fromMissing = loadAny(c, missingFixture) match {
        case Right(cfg) => flatOf(cfg)
        case Left(ps)   => throw new AssertionError(c.wire + ": " + shown(ps))
      }
      val fromComplete = flatOf(loadAny(c, complete).toOption.get)
      assertResult(fromComplete, c.wire)(fromMissing)
      assert(!fromMissing.exists(_._1 == path), c.wire)
    }
  }

  test("the environment supplies the missing field for every affected component") {
    affected.foreach { c =>
      val r = ConfigLoader.loadComponentText(c, missingFixture, "t", Map(variable -> "13"))
      val flat = r match {
        case Right(cfg) => flatOf(cfg).toMap
        case Left(ps)   => throw new AssertionError(c.wire + ": " + shown(ps))
      }
      assertResult("13", c.wire)(flat(path))
    }
  }

  test("an out-of-range value is one invalid problem for the affected components only") {
    affected.foreach { c =>
      val ps = loadAny(c, badFixture).left.toOption.getOrElse(fail(c.wire + " loaded it"))
      assertResult(Vector((ProblemKind.Invalid, path)), c.wire)(ps.map(p => (p.kind, p.path)))
      assert(!shown(ps).contains("10001"), c.wire)
    }
    unaffected.foreach(c => assert(loadAny(c, badFixture).isRight, c.wire))
  }

  test("the range is 1 to 10000 in the file and from the environment") {
    Vector(("0", false), ("1", true), ("10000", true), ("10001", false), ("-1", false)).foreach {
      case (v, okay) =>
        assertResult(okay, "env " + v)(load(complete, Map(variable -> v)).isRight)
        assertResult(okay, "file " + v)(load(withLines(complete, path + " = " + v)).isRight)
    }
    assertResult(5)(loadComplete().matching.blockingMaxContextKeysPerMention)
  }
}
