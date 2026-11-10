package scholarchain.domain

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._

/** Work order 5A-DE-I3c (record 391, finding 3): each non-decoding `resolution-run-outcome-v1`
  * vector is refused by the rule it was written for, not merely refused. A vector whose note names
  * a cross-member rule (`R1:` to `R10:`) is refused by that rule and by no other R rule; every
  * other non-decoding vector (lexical, structural or grammar) is refused by at least one rule that
  * is not an R rule (the two `policyRefusals` grammar vectors also break R6, which they cannot
  * avoid, and are refused on `policyRefusals` itself). So a vector cannot keep passing after the
  * rule it exercises is lost. Shared test source for core and core212.
  */
class ResolutionOutcomeRefusalSpec extends AnyFunSuite {

  private val RuleTag = "^(R[0-9]+):.*".r

  private def ruleTags(errors: Vector[ValidationError]): Set[String] =
    errors.map(_.message).collect { case RuleTag(tag) => tag }.toSet

  private def noteTag(note: String): Option[String] =
    note match {
      case RuleTag(tag) => Some(tag)
      case _            => None
    }

  private val refusedVectors = items(vectors("resolution-run-outcome-vectors"))
    .filterNot(v => bool(member(v, "decodes")))

  test("the outcome vectors hold non-decoding vectors for every rule R1 to R10") {
    val tags = refusedVectors.flatMap(v => noteTag(str(member(v, "note")))).toSet
    assertResult((1 to 10).map(i => "R" + i).toSet)(tags)
  }

  refusedVectors.foreach { v =>
    val name = str(member(v, "name"))
    val note = str(member(v, "note"))
    test("outcome " + name + " is refused by its own rule: " + note) {
      val result =
        try ResolutionRunOutcome.readBytes(unhex(str(member(v, "hex"))))
        catch { case NonFatal(t) => fail("the reader threw " + t) }
      result match {
        case Right(_)     => fail("decoded")
        case Left(errors) =>
          val all = errors.mkString("; ")
          noteTag(note) match {
            case Some(tag) =>
              assertResult(Set(tag), "refusing R rules: " + all)(ruleTags(errors))
            case None =>
              assert(
                errors.exists(e => RuleTag.findFirstIn(e.message).isEmpty),
                "refused only by R rules: " + all
              )
              if (name.startsWith("outcome-refusals-"))
                assert(
                  errors.exists(e =>
                    e.path == "policyRefusals" && RuleTag.findFirstIn(e.message).isEmpty
                  ),
                  all
                )
          }
      }
    }
  }

  test("R9 and R10 each refuse their vector with their own path") {
    def errorsOf(name: String): Vector[ValidationError] = {
      val v = refusedVectors.find(x => str(member(x, "name")) == name).get
      ResolutionRunOutcome.readBytes(unhex(str(member(v, "hex")))).left.toOption.get
    }
    assert(
      errorsOf("outcome-not-staged-published").exists(e =>
        e.path == "resolutionPublished" && e.message.startsWith("R9:")
      )
    )
    assert(
      errorsOf("outcome-jobs-same-name").exists(e =>
        e.path == "jobs" && e.message.startsWith("R10:")
      )
    )
  }
}
