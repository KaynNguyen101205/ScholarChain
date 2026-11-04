package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.ok
import OpenAlexEntityId.Kind

/** OpenAlex work, institution and topic ID grammar, and the provider-entity ID constructors. All
  * tokens are synthetic. Shared test source: it runs in core and core212.
  */
class OpenAlexEntityIdSpec extends AnyFunSuite {

  private val examples: Vector[(Kind, String)] =
    Vector(
      Kind.Work -> "W9000000001",
      Kind.Institution -> "I9000000001",
      Kind.Topic -> "T9000000001"
    )

  test("the bare and URL forms normalize to the bare token, for each kind") {
    examples.foreach { case (kind, bare) =>
      assertResult(Right(bare))(OpenAlexEntityId.normalize(kind, bare))
      assertResult(Right(bare))(OpenAlexEntityId.normalize(kind, "https://openalex.org/" + bare))
      assert(OpenAlexEntityId.isValid(kind, bare))
      assert(!OpenAlexEntityId.isValid(kind, "https://openalex.org/" + bare))
    }
    assertResult(Right("W0"))(OpenAlexEntityId.normalize(Kind.Work, "W0"))
  }

  test("every other spelling is rejected, never repaired") {
    val rejected = Vector(
      "",
      " ",
      "W",
      "W9000000001 ",
      " W9000000001",
      "w9000000001",
      "W9000000001x",
      "W-1",
      "9000000001",
      "http://openalex.org/W9000000001",
      "https://openalex.org/W9000000001/",
      "https://openalex.org/W9000000001?x=1",
      "https://openalex.org/W9000000001#f",
      "https://OPENALEX.org/W9000000001",
      "https://api.openalex.org/W9000000001",
      "openalex.org/W9000000001",
      "https://openalex.org/https://openalex.org/W9000000001",
      "https://openalex.org/",
      "openalex:W9000000001",
      "fixture-openalex:W9000000001",
      "https://openalex.org/works/W9000000001",
      "W９"
    )
    rejected.foreach(raw => assert(OpenAlexEntityId.normalize(Kind.Work, raw).isLeft, raw))
    assert(OpenAlexEntityId.normalize(Kind.Work, null).isLeft)
    assert(OpenAlexEntityId.normalize(null, "W1").isLeft)
  }

  test("a misplaced ID is named by its own kind") {
    assert(OpenAlexEntityId.normalize(Kind.Institution, "W1").errs.head.message.contains("work ID"))
    assert(OpenAlexEntityId.normalize(Kind.Topic, "I1").errs.head.message.contains("institution"))
    assert(OpenAlexEntityId.normalize(Kind.Work, "T1").errs.head.message.contains("topic ID"))
    assert(OpenAlexEntityId.normalize(Kind.Work, "A1").errs.head.message.contains("author ID"))
  }

  test("the 512-character token limit applies to the bare token") {
    val longest = "W" + "1" * 511
    assertResult(Right(longest))(OpenAlexEntityId.normalize(Kind.Work, longest))
    assertResult(Right(longest))(
      OpenAlexEntityId.normalize(Kind.Work, "https://openalex.org/" + longest)
    )
    assert(OpenAlexEntityId.normalize(Kind.Work, longest + "1").isLeft)
  }

  test("messages never repeat the input") {
    Vector("xyzzy", "https://openalex.org/Wxyzzy", "fixture-openalex:Wxyzzy").foreach { raw =>
      val messages = OpenAlexEntityId.normalize(Kind.Work, raw).errs.map(_.message)
      assert(!messages.exists(_.contains("xyzzy")), raw)
    }
  }

  test("StableIds builds openalex: IDs of the right type, from the bare or URL form") {
    assertResult("openalex:W9000000001")(
      ok(StableIds.openAlexWorkId("https://openalex.org/W9000000001")).value
    )
    assertResult("openalex:W9000000001")(ok(StableIds.openAlexWorkId("W9000000001")).value)
    assertResult("openalex:I9000000001")(
      ok(StableIds.openAlexInstitutionId("https://openalex.org/I9000000001")).value
    )
    assertResult("openalex:T9000000001")(ok(StableIds.openAlexTopicId("T9000000001")).value)
    // The work constructor agrees with the existing authoritative formula.
    assertResult(StableIds.workId(SourceType.OpenAlex, "W9000000001"))(
      StableIds.openAlexWorkId("W9000000001")
    )
  }

  test("the constructors reject what parse alone would accept") {
    // The existing grammars accept any token after `openalex:`; the constructors do not.
    assert(WorkId.parse("openalex:fixture-openalex:W9000000001").isRight)
    assert(StableIds.openAlexWorkId("fixture-openalex:W9000000001").isLeft)
    assert(InstitutionId.parse("openalex:https://openalex.org/I1").isRight)
    assert(StableIds.openAlexInstitutionId("openalex:I1").isLeft)
    assert(StableIds.openAlexInstitutionId("A5016346717").isLeft)
    assert(StableIds.openAlexTopicId("W1").isLeft)
    assert(StableIds.openAlexTopicId("https://openalex.org/subfields/1705").isLeft)
    assert(StableIds.openAlexWorkId(null).isLeft)
  }

  test("no constructor derives an entity ID from a name") {
    Vector("Synthetic University", "synthetic university", "Synthetic collaboration").foreach {
      name =>
        assert(StableIds.openAlexInstitutionId(name).isLeft, name)
        assert(StableIds.openAlexTopicId(name).isLeft, name)
    }
  }
}
