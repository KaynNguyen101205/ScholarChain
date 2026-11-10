package scholarchain.domain

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** Record 320's deep-nesting item. A deeply nested CLOSED array or object (well-formed JSON) in any
  * input of the resolution codecs gives a value, never an exception such as StackOverflowError. The
  * parser is iterative, so such text parses; before work order 5A-DE-I2 the run configuration's
  * recursive check of a kept value (`identityOptions`, `maxClusterMembers`, `otherInputs`) then
  * overflowed the stack, which `Validated.build` and `decode` do not catch, so `readBytes` threw.
  * It now refuses a kept value nested more than `ResolutionRunConfig.MaxKeptValueDepth` levels with
  * an iterative check before any recursive walk (fail closed: the configuration cannot be read).
  * Every other codec keeps no raw JSON and already refused such input as a wrong type.
  *
  * Shared test source: core and core212.
  */
class ResolutionNestingSpec extends AnyFunSuite {

  private val Depth = 100000
  private val Max = ResolutionRunConfig.MaxKeptValueDepth

  private def deepArray(n: Int): String = ("[" * n) + ("]" * n)

  private def deepObject(n: Int): String = ("{\"a\":" * (n - 1)) + "{}" + ("}" * (n - 1))

  /** A golden document with `member` replaced by (or, when absent, added as) the raw JSON text. */
  private def withRaw(name: String, member: String, raw: String): String = {
    val marker = "__DEEP_VALUE__"
    val doc = goldenObject(name)
    val changed =
      if (doc.fields.exists(_._1 == member)) Fixtures.replacing(doc, member, WString(marker))
      else Fixtures.adding(doc, member, WString(marker))
    val text = WireJson.render(changed)
    assert(text.indexOf("\"" + marker + "\"") >= 0)
    text.replace("\"" + marker + "\"", raw)
  }

  private def noThrow[T](label: String)(read: => Either[Vector[ValidationError], T]) =
    try read
    catch {
      case e: StackOverflowError => fail(label + ": StackOverflowError instead of a value")
      case NonFatal(e)           => fail(label + ": threw " + e)
    }

  private val codecs: Vector[(String, WireCodec[_])] = Vector(
    "match-decision-v2-mention-mention" -> MatchDecisionV2,
    "match-decision-v2-mention-researcher" -> MatchDecisionV2,
    "researcher-membership-mapped" -> ResearcherMembership,
    "review-queue-item-component-blocked" -> ReviewQueueItem,
    "researcher-count" -> ResearcherCount,
    "authorship-resolution-mapped" -> AuthorshipRecord,
    "researcher-resolution-row" -> CanonicalResearcher,
    "decision-run-completion" -> DecisionRunCompletion,
    "researcher-resolution-run-config" -> ResolutionRunConfig,
    "resolution-run-completion" -> ResolutionRunCompletion,
    "resolution-run-outcome-succeeded" -> ResolutionRunOutcome
  )

  test("the parser is iterative: a closed array and object of depth 100000 parse to a value") {
    assert(noThrow("array")(WireJson.parse(deepArray(Depth))).isRight)
    assert(noThrow("object")(WireJson.parse(deepObject(Depth))).isRight)
  }

  codecs.foreach { case (name, codec) =>
    test(name + ": a deep closed array or object at every member, or added, is a Left") {
      val members = goldenObject(name).fields.map(_._1).filterNot(_ == "schemaVersion") :+ "added"
      members.foreach { m =>
        Vector(deepArray(Depth), deepObject(Depth)).foreach { raw =>
          val bytes = Utf8.encode(withRaw(name, m, raw))
          val label = name + "." + m
          assert(noThrow(label)(ResolutionWire.decodeStrict(codec, bytes)).isLeft, label)
          assert(noThrow(label)(ResolutionWire.decodeLine(codec, bytes)).isLeft, label)
        }
      }
    }
  }

  private val config = "researcher-resolution-run-config"

  private def configWith(
      member: String,
      value: String
  ): Either[Vector[ValidationError], ResolutionRunConfig] =
    noThrow(member)(ResolutionRunConfig.readBytes(Utf8.encode(withRaw(config, member, value))))

  test("run config: a kept value of exactly the depth bound is kept and written back") {
    assertResult(64)(Max)
    Vector(deepArray(Max), deepObject(Max)).foreach { raw =>
      Vector(
        "identityOptions" -> ("[" + raw + "]"),
        "otherInputs" -> ("[" + raw + "]"),
        "maxClusterMembers" -> raw
      ).foreach { case (m, v) =>
        val decoded = configWith(m, v)
        assert(decoded.isRight, m + ": " + decoded)
        decoded.foreach { cfg =>
          val again = ResolutionRunConfig.write(cfg)
          assertResult(Right(cfg))(ResolutionRunConfig.read(again))
          assertResult(cfg.hashCode)(ok(ResolutionRunConfig.read(again)).hashCode)
        }
      }
    }
  }

  test("run config: one level more, or depth 100000, cannot be read (a Left, fail closed)") {
    Vector(Max + 1, Depth).foreach { n =>
      Vector(deepArray(n), deepObject(n)).foreach { raw =>
        Vector(
          "identityOptions" -> ("[" + raw + "]"),
          "otherInputs" -> ("[\"x\"," + raw + "]"),
          "maxClusterMembers" -> raw
        ).foreach { case (m, v) =>
          val errors = configWith(m, v).left.getOrElse(fail(m + " at depth " + n + " was read"))
          assert(
            errors.exists(_.message == "is nested more than " + Max + " levels"),
            m + ": " + errors
          )
        }
      }
    }
  }

  test("run config producer: a hand-built deep tree is a Left, never a throw") {
    var tree: WireValue = WString("E5-A")
    (1 until Depth).foreach(_ => tree = WArray(Vector(tree)))
    var obj: WireValue = WNull
    (1 until Depth).foreach(_ => obj = WObject(Vector("a" -> obj)))
    val c = ResolutionDocumentSamples.config
    def build(options: Vector[WireValue], max: Option[WireValue], others: Vector[WireValue]) =
      noThrow("create")(
        ResolutionRunConfig.create(
          c.decision,
          c.candidate,
          c.identifier,
          c.dblpExtract,
          c.sourceNormalize,
          options,
          max,
          others
        )
      )
    assert(build(Vector(tree), c.maxClusterMembers, c.otherInputs).isLeft)
    assert(build(c.identityOptions, Some(obj), c.otherInputs).isLeft)
    assert(build(c.identityOptions, c.maxClusterMembers, Vector(WString("x"), tree)).isLeft)
  }
}
