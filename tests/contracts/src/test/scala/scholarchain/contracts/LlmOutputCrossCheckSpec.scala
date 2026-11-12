package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.matching.{AdjudicationRequestEcho, LlmOutputValidator}
import ContractSupport._
import ReferenceJson._

// Build variant: contractTests, Scala 3, against `core` only (never core212).
//
// Work order 5A-TE-SCORE (record 668) item 2: the core validator (llm-adjudication-v1 section 3,
// DRAFT 8cb4affa...0c50) against test-engineer's shared cross-check fixtures (domain note N14).
// Staged in tests/matching/pending-contract and promoted here by work order 5A-TE-PROMOTE (708).
// The resource is a copy of tests/matching/fixtures/llm-output-crosscheck-v1.json, which
// tests/matching/tools/write_crosscheck_fixtures.py generates; the expected codes come from
// tests/matching/crosscheck_cases.py, written from the policy text. Work order 5A-TE-PROMOTE-2
// (record 716) F1: the resource bytes are pinned by their full SHA-256, so a stale or edited copy
// fails, and the case count and the uniqueness of the case IDs are asserted.
class LlmOutputCrossCheckSpec extends AnyFunSuite {

  private val Resource = "contracts/llm-output-crosscheck-v1.json"
  private val ResourceSha256 = "b5f8c7afb0edd85e169ba117c27f00ea6cb97da275c1a2c23d4b0b5c0121f719"

  private def obj(j: J): JObj =
    j match {
      case o: JObj => o
      case other   => throw new AssertionError("not an object: " + other)
    }

  private def text(j: J): String =
    j match {
      case JStr(s) => s
      case other   => throw new AssertionError("not a string: " + other)
    }

  private def bytes(hex: String): Array[Byte] =
    hex.grouped(2).map(b => Integer.parseInt(b, 16).toByte).toArray

  private lazy val cases: Vector[JObj] =
    obj(parse(pinnedResourceText(Resource, ResourceSha256)))("cases") match {
      case JArr(xs) => xs.map(obj)
      case other    => throw new AssertionError("not an array: " + other)
    }

  test("the resource is the pinned copy, with 150 cases and unique case IDs") {
    assertResult(ResourceSha256)(sha256Hex(resourceBytes(Resource)))
    val ids = cases.map(c => text(c("id")))
    assertResult(150)(ids.size)
    assertResult(ids.size, "case IDs must be unique")(ids.distinct.size)
  }

  test("every shared cross-check fixture gets the expected first-failing code") {
    assertResult(150)(cases.size)
    val problems = cases.flatMap { c =>
      val r = obj(c("request"))
      val kind = DecisionSubjectKind
        .fromWire(text(r("subjectKind")))
        .getOrElse(throw new AssertionError("kind"))
      val echo =
        AdjudicationRequestEcho(text(r("candidateId")), text(r("leftId")), text(r("rightId")), kind)
      val got = LlmOutputValidator.validate(bytes(text(c("rawHex"))), echo) match {
        case Right(result) => result.code.wire
        case Left(errors)  => "LEFT " + errors.mkString("; ")
      }
      if (got == text(c("expected"))) None
      else Some(text(c("id")) + ": expected " + text(c("expected")) + ", got " + got)
    }
    assertResult(Vector.empty[String])(problems)
  }
}
