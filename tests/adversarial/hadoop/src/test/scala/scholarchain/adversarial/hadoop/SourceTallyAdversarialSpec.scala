package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import SourceAdversarialSupport._

// REPEATED_ASSOCIATION_TARGET, pinned to the reading ruled in 24-final-review-dispositions-1.md (M2)
// and stated in the J02 section of modules/hadoop/JOBS.md: a normalized target that repeats inside
// one array of one work counts n - 1, which equals a (kind, fromId, toId) repeat within one work.
// It does not count primary_topic against topics[k], the same institution under two authorships,
// a target whose ID does not normalize, or a repeat across works. Every repeat is still its own
// association at its own path. Each case is a separate real J02 run on synthetic input, read through
// openSource. Owner of any failure: hadoop-engineer.
class SourceTallyAdversarialSpec extends AnyFunSuite {

  private val Tally = "REPEATED_ASSOCIATION_TARGET"
  private val I1 = "https://openalex.org/I7700000001"
  private val I1Bare = "I7700000001"
  private val T1 = "https://openalex.org/T7700000001"
  private val T2 = "https://openalex.org/T7700000002"

  private def inst(id: String) = institution(id, "Synthetic Tally Institution")
  private def top(id: String) = topic(id, "Synthetic Tally Topic", Some("0.5"))

  private def withInstitutions(ids: String*): String =
    arr(authorship(extra = Seq("institutions" -> arr(ids.map(inst)*))))

  private final case class Case(run: SRun) {
    lazy val tallyLines: Vector[String] = published(run, SourceOutputs.FieldTallies)
    lazy val tallyMap: Map[String, Long] = tallies(tallyLines)
    lazy val associations: Vector[SourceAssociation] =
      published(run, SourceOutputs.Associations).map(l => SourceAssociation.read(l).toOption.get)
  }

  private def caseOf(label: String, lines: String*): Case = {
    val r = runLines("j02-tally-" + label, lines)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(lines.size.toLong, r.describe)(r.counter(SourceCounters.Accepted))
    Case(r)
  }

  /** The tally is written as exactly this line when nonzero, and is absent when zero (11 M4 a). */
  private def assertTally(c: Case, expected: Long): Unit = {
    val line = "{\"tally\":\"" + Tally + "\",\"count\":" + expected + "}"
    if (expected == 0L) {
      assertResult(None, c.tallyLines)(c.tallyMap.get(Tally))
      assert(!c.tallyLines.exists(_.contains(Tally)), c.tallyLines)
    } else {
      assertResult(Some(expected), c.tallyLines)(c.tallyMap.get(Tally))
      assertResult(1, c.tallyLines)(c.tallyLines.count(_ == line))
    }
  }

  private def paths(c: Case, kind: String): Vector[String] =
    c.associations.filter(_.kind.wire == kind).map(_.sourcePath).sorted

  test(
    "fires: one institution ID twice in one institutions array counts 1, both associations kept"
  ) {
    val c = caseOf(
      "inst-twice",
      work(7700000101L, fields = Seq("authorships" -> withInstitutions(I1, I1)))
    )
    assertTally(c, 1L)
    assertResult(Vector("authorships[0].institutions[0]", "authorships[0].institutions[1]"))(
      paths(c, "MENTION_INSTITUTION")
    )
    assertResult(Vector(Some(0), Some(1)))(c.associations.sortBy(_.sourcePath).map(_.sourceIndex))
    assertResult(1)(c.associations.map(_.toId).distinct.size)
    assertResult(2)(c.associations.map(_.associationId).distinct.size)
  }

  test("fires: one institution ID three times counts 2, with three associations") {
    val c = caseOf(
      "inst-thrice",
      work(7700000201L, fields = Seq("authorships" -> withInstitutions(I1, I1, I1)))
    )
    assertTally(c, 2L)
    assertResult(
      Vector(
        "authorships[0].institutions[0]",
        "authorships[0].institutions[1]",
        "authorships[0].institutions[2]"
      )
    )(paths(c, "MENTION_INSTITUTION"))
  }

  test("fires: the URL and the bare spelling of one institution normalize to one target") {
    val c = caseOf(
      "inst-spellings",
      work(7700000301L, fields = Seq("authorships" -> withInstitutions(I1, I1Bare)))
    )
    assertTally(c, 1L)
    assertResult(Vector("openalex:I7700000001", "openalex:I7700000001"))(c.associations.map(_.toId))
  }

  test("fires: one topic ID twice in topics counts 1, both WORK_TOPIC associations kept") {
    val c =
      caseOf("topic-twice", work(7700000401L, fields = Seq("topics" -> arr(top(T1), top(T1)))))
    assertTally(c, 1L)
    assertResult(Vector("topics[0]", "topics[1]"))(paths(c, "WORK_TOPIC"))
    assertResult(Vector(Some(0), Some(1)))(c.associations.sortBy(_.sourcePath).map(_.sourceIndex))
  }

  test("fires: topics T1, T2, T1, T2, T1 count 3 (n - 1 per target)") {
    val c = caseOf(
      "topic-mixed",
      work(7700000501L, fields = Seq("topics" -> arr(top(T1), top(T2), top(T1), top(T2), top(T1))))
    )
    assertTally(c, 3L)
    assertResult(5)(paths(c, "WORK_TOPIC").size)
  }

  test("does not fire: primary_topic equal to topics[0]; both associations kept") {
    val c = caseOf(
      "primary-vs-topics",
      work(7700000601L, fields = Seq("primary_topic" -> top(T1), "topics" -> arr(top(T1), top(T2))))
    )
    assertTally(c, 0L)
    assertResult(Vector("primary_topic"))(paths(c, "WORK_PRIMARY_TOPIC"))
    assertResult(Vector("topics[0]", "topics[1]"))(paths(c, "WORK_TOPIC"))
    assertResult(2)(c.associations.count(_.toId == "openalex:T7700000001"))
  }

  test("does not fire: the same institution under two different authorships") {
    val c = caseOf(
      "inst-two-authorships",
      work(
        7700000701L,
        fields = Seq(
          "authorships" -> arr(
            authorship(name = "Tally Author One", extra = Seq("institutions" -> arr(inst(I1)))),
            authorship(name = "Tally Author Two", extra = Seq("institutions" -> arr(inst(I1))))
          )
        )
      )
    )
    assertTally(c, 0L)
    assertResult(Vector("authorships[0].institutions[0]", "authorships[1].institutions[0]"))(
      paths(c, "MENTION_INSTITUTION")
    )
    assertResult(2)(c.associations.map(_.fromId).distinct.size)
  }

  test("does not fire: a repeated institution or topic whose ID does not normalize") {
    val c = caseOf(
      "unnormalized",
      work(
        7700000801L,
        fields = Seq(
          "authorships" -> withInstitutions("fixture-openalex:I9", "fixture-openalex:I9"),
          "topics" -> arr(top("fixture-openalex:T9"), top("fixture-openalex:T9"))
        )
      )
    )
    assertTally(c, 0L)
    assertResult(Vector.empty)(c.associations)
    assertResult(Some(2L))(c.tallyMap.get("INSTITUTION_ID_NOT_NORMALIZED"))
    assertResult(Some(2L))(c.tallyMap.get("TOPIC_ID_NOT_NORMALIZED"))
  }

  test("does not fire across works: two works each repeating once count 2, not 3") {
    val c = caseOf(
      "across-works",
      work(7700000901L, fields = Seq("authorships" -> withInstitutions(I1, I1))),
      work(7700000902L, fields = Seq("authorships" -> withInstitutions(I1, I1)))
    )
    assertTally(c, 2L)
    assertResult(4)(paths(c, "MENTION_INSTITUTION").size)
  }
}
