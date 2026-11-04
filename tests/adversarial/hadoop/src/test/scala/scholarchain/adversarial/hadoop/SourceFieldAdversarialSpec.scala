package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import SourceAdversarialSupport._

// The J02 field table and field-visit precedence (08 §3, 11 M5 note), identifier preservation with
// no winner, fixture namespaces at every anchor, duplicates and conflicts, and shared institutions
// and topics with variants. Every line is synthetic. Owner of any failure: hadoop-engineer.
class SourceFieldAdversarialSpec extends AnyFunSuite {

  private val fixtureInst =
    obj("id" -> s("fixture-openalex:I9"), "display_name" -> s("Fixture Inst"))
  private val fixtureTopic =
    obj("id" -> s("fixture-openalex:T9"), "display_name" -> s("Fixture Topic"))

  // (line, expected reject reason and fieldPath, or None for accepted, label)
  private lazy val cases: Vector[(String, Option[(String, Option[String])], String)] = Vector(
    (
      work(7400000001L, fields = Seq("id" -> s("\t"))),
      Some("MISSING_ID" -> Some("id")),
      "id tab is blank"
    ),
    (work(7400000002L, drop = Set("id")), Some("MISSING_ID" -> Some("id")), "id missing"),
    (work(7400000003L, fields = Seq("id" -> "null")), Some("MISSING_ID" -> Some("id")), "id null"),
    (
      work(7400000004L, fields = Seq("id" -> "7400000004")),
      Some("MALFORMED_FIELD" -> Some("id")),
      "id number"
    ),
    (
      work(7400000005L, fields = Seq("id" -> s("W7400000005\n"))),
      Some("INVALID_TEXT" -> Some("id")),
      "id control"
    ),
    (
      work(7400000006L, fields = Seq("id" -> s("fixture-openalex:W7400000006"))),
      Some("INVALID_ANCHOR" -> Some("id")),
      "id fixture"
    ),
    (
      work(7400000007L, fields = Seq("id" -> s("http://openalex.org/W7400000007"))),
      Some("INVALID_ANCHOR" -> Some("id")),
      "id http"
    ),
    (
      work(7400000008L, fields = Seq("id" -> s("https://openalex.org/W7400000008/"))),
      Some("INVALID_ANCHOR" -> Some("id")),
      "id slash"
    ),
    (
      work(7400000009L, fields = Seq("id" -> s("https://openalex.org/w7400000009"))),
      Some("INVALID_ANCHOR" -> Some("id")),
      "id lower w"
    ),
    (
      work(7400000010L, fields = Seq("id" -> s("https://openalex.org/A7400000010"))),
      Some("INVALID_ANCHOR" -> Some("id")),
      "id author letter"
    ),
    (work(7400000011L, fields = Seq("id" -> s("W7400000011"))), None, "id bare"),
    (
      work(7400000012L, fields = Seq("id" -> s("fixture-openalex:W1")), drop = Set("title")),
      Some("INVALID_ANCHOR" -> Some("id")),
      "anchor before title"
    ),
    (
      work(7400000013L, fields = Seq("ids" -> "[]")),
      Some("MALFORMED_FIELD" -> Some("ids")),
      "ids array"
    ),
    (
      work(7400000014L, fields = Seq("ids" -> obj("mag" -> "123")), drop = Set("title")),
      Some("MALFORMED_FIELD" -> Some("ids.mag")),
      "ids.mag number before title"
    ),
    (
      work(7400000015L, fields = Seq("ids" -> obj("bad key" -> s("x")))),
      Some("MALFORMED_FIELD" -> Some("ids")),
      "ids key outside grammar"
    ),
    (work(7400000016L, fields = Seq("ids" -> obj("mag" -> s("\t")))), None, "ids.mag blank tally"),
    (
      work(7400000017L, drop = Set("title")),
      Some("MISSING_TITLE" -> Some("title")),
      "title missing"
    ),
    (
      work(7400000018L, fields = Seq("title" -> s("  "))),
      Some("MISSING_TITLE" -> Some("title")),
      "title blank"
    ),
    (
      work(7400000019L, fields = Seq("title" -> "1")),
      Some("MALFORMED_FIELD" -> Some("title")),
      "title number"
    ),
    (
      work(7400000020L, fields = Seq("title" -> s("a\u0000b"))),
      Some("INVALID_TEXT" -> Some("title")),
      "title NUL escape"
    ),
    (
      work(7400000021L, fields = Seq("publication_year" -> "2005.0")),
      Some("INVALID_YEAR" -> Some("publication_year")),
      "year fraction"
    ),
    (
      work(7400000022L, fields = Seq("publication_year" -> "2.005e3")),
      Some("INVALID_YEAR" -> Some("publication_year")),
      "year exponent"
    ),
    (
      work(7400000023L, fields = Seq("publication_year" -> "-2005")),
      Some("INVALID_YEAR" -> Some("publication_year")),
      "year negative"
    ),
    (
      work(7400000024L, fields = Seq("publication_year" -> "20050")),
      Some("INVALID_YEAR" -> Some("publication_year")),
      "year five digits"
    ),
    (
      work(7400000025L, fields = Seq("publication_year" -> s("2005"))),
      Some("MALFORMED_FIELD" -> Some("publication_year")),
      "year string"
    ),
    (work(7400000026L, fields = Seq("publication_year" -> "2005")), None, "year valid"),
    (
      work(7400000027L, fields = Seq("doi" -> "10")),
      Some("MALFORMED_FIELD" -> Some("doi")),
      "doi number"
    ),
    (
      work(7400000028L, fields = Seq("authorships" -> s("x"))),
      Some("MALFORMED_FIELD" -> Some("authorships")),
      "authorships string"
    ),
    (
      work(7400000029L, fields = Seq("authorships" -> arr("null"))),
      Some("MALFORMED_FIELD" -> Some("authorships[0]")),
      "null authorship member"
    ),
    (
      work(7400000030L, fields = Seq("authorships" -> arr(authorship(), "null"))),
      Some("MALFORMED_FIELD" -> Some("authorships[1]")),
      "null second member"
    ),
    (work(7400000031L, fields = Seq("authorships" -> "[]")), None, "zero authors"),
    (
      work(
        7400000032L,
        fields =
          Seq("authorships" -> arr(obj("author" -> obj("id" -> s("https://openalex.org/A1")))))
      ),
      Some("BLANK_AUTHOR" -> None),
      "no usable name"
    ),
    (
      work(
        7400000033L,
        fields = Seq(
          "authorships" -> arr(
            obj("author" -> author(name = "Display Name"), "raw_author_name" -> s(" "))
          )
        )
      ),
      None,
      "raw name fallback"
    ),
    (
      work(
        7400000034L,
        fields = Seq(
          "authorships" -> arr(
            authorship(author = author(extra = Seq("orcid" -> s("0000-0002-1825-0097\n"))))
          )
        )
      ),
      Some("INVALID_TEXT" -> Some("authorships[0].author.orcid")),
      "orcid newline"
    ),
    (
      work(
        7400000035L,
        fields =
          Seq("authorships" -> arr(authorship(author = author(extra = Seq("orcid" -> s("\t"))))))
      ),
      None,
      "orcid tab is blank"
    ),
    (
      work(
        7400000036L,
        fields = Seq("authorships" -> arr(authorship(author = author(extra = Seq("orcid" -> "5")))))
      ),
      Some("MALFORMED_FIELD" -> Some("authorships[0].author.orcid")),
      "orcid number"
    ),
    (
      work(
        7400000037L,
        fields = Seq("topics" -> arr(topic("https://openalex.org/T1", "T", Some("0." + "1" * 70))))
      ),
      Some("MALFORMED_FIELD" -> Some("topics[0].score")),
      "score longer than 64"
    ),
    (
      work(
        7400000038L,
        fields =
          Seq("topics" -> arr(obj("id" -> s("https://openalex.org/T1"), "score" -> s("0.5"))))
      ),
      Some("MALFORMED_FIELD" -> Some("topics[0].score")),
      "score string"
    ),
    (work(7400000039L, fields = Seq("is_xpac" -> "true")), None, "xpac"),
    (work(7400000040L, fields = Seq("is_xpac" -> s("yes"))), None, "xpac unreadable"),
    (
      work(7400000041L, fields = Seq("abstract_inverted_index" -> obj("a" -> "[0]"))),
      None,
      "abstract"
    ),
    (
      work(7400000042L, fields = Seq("type" -> "1")),
      Some("MALFORMED_FIELD" -> Some("type")),
      "type number"
    )
  )

  private lazy val lineBytes = cases.map(c => utf8(c._1))
  private lazy val starts = offsets(lineBytes)
  private lazy val run = runBytes("j02-fields", joinBytes(lineBytes))
  private lazy val rejects =
    published(run, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)

  test("every line gets the expected outcome, reason and fieldPath, by precedence") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    val got = rejects.map(r => r.offset -> (r.reason.wire -> r.fieldPath)).toMap
    val wrong = cases.zip(starts).flatMap { case ((_, want, label), at) =>
      val g = got.get(at)
      val ok = (want, g) match {
        case (None, None)                     => true
        case (Some((reason, None)), Some(gg)) => gg._1 == reason
        case (Some(w), Some(gg))              => w == gg
        case _                                => false
      }
      if (ok) None else Some(s"$label: expected $want got $g")
    }
    assertResult(Vector.empty)(wrong)
    assertResult(cases.count(_._2.isEmpty).toLong)(run.counter(SourceCounters.Accepted))
  }

  test("MISSING_KEY counts exactly the lines rejected as MISSING_ID") {
    val missing = cases.count(_._2.exists(_._1 == "MISSING_ID")).toLong
    assertResult(missing)(run.counter(SourceCounters.MissingKey))
    assertResult(missing)(run.counter(SourceCounters.reject(SourceRejectReason.MissingId)))
  }

  test("a reject's key is the raw id string when the line parsed and the id is well formed") {
    val i = cases.indexWhere(_._3 == "id fixture")
    assertResult(Some("fixture-openalex:W7400000006"))(rejects.find(_.offset == starts(i)).get.key)
    val j = cases.indexWhere(_._3 == "id missing")
    assertResult(None)(rejects.find(_.offset == starts(j)).get.key)
  }

  test("the raw-name fallback takes author.display_name; tallies record the field states") {
    val mentions =
      published(run, SourceOutputs.Mentions).map(l => AuthorMention.read(l).toOption.get)
    assert(
      mentions.exists(m => m.workId.value == "openalex:W7400000033" && m.rawName == "Display Name")
    )
    val t = tallies(published(run, SourceOutputs.FieldTallies))
    assert(t.getOrElse("RAW_NAME_FALLBACK", 0L) >= 1L, t)
    assert(t.getOrElse("ZERO_AUTHOR_WORK", 0L) >= 1L, t)
    assert(t.getOrElse("XPAC_WORK", 0L) >= 1L, t)
    assert(t.getOrElse("XPAC_FLAG_UNREADABLE", 0L) >= 1L, t)
    assert(t.getOrElse("ABSTRACT_NOT_PROCESSED", 0L) >= 1L, t)
    assert(t.getOrElse("FIELD_BLANK_IDS_MAG", 0L) >= 1L, t)
    assert(t.getOrElse("FIELD_BLANK_AUTHOR_ORCID", 0L) >= 1L, t)
    // No line here lacks authorships, so that tally stays absent.
    assert(t.getOrElse("FIELD_MISSING_AUTHORSHIPS", 0L) == 0L, t)
    assert(t.keys.forall(FieldTally.isKnown), t)
  }

  test("an accepted XPAC work is kept, and no blank ID becomes an assertion") {
    val works = published(run, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    assert(works.exists(_.sourceRecordId == "W7400000039"))
    val as = published(run, SourceOutputs.Assertions).map(l =>
      SourceIdentifierAssertion.read(l).toOption.get
    )
    assert(!as.exists(a => a.rawValue.trim.isEmpty), "a blank ID was asserted")
    assert(!as.exists(_.sourcePath == "ids.mag"), "the blank ids.mag was asserted")
  }

  // ---- identifier preservation, fixture anchors, conflicting assertions ----------------------------

  private lazy val ids = runLines(
    "j02-identifiers",
    Seq(
      work(
        7400000101L,
        fields = Seq(
          "ids" -> obj(
            "openalex" -> s("fixture-openalex:W9"),
            "doi" -> s("https://doi.org/10.5555/Second"),
            "mag" -> s("123"),
            "wikidata" -> s("Q42")
          ),
          "doi" -> s("10.5555/First"),
          "authorships" -> arr(
            authorship(
              author = author(
                id = Some("fixture-openalex:A9"),
                extra = Seq(
                  "orcid" -> s("https://orcid.org/0000-0002-1825-0097"),
                  "observed_orcids" -> arr(
                    s("https://orcid.org/0000-0002-1694-233X"),
                    "null",
                    s("0000-0002-1825-0098")
                  )
                )
              ),
              extra = Seq(
                "raw_orcid" -> s(" 0000-0002-1825-0097"),
                "institutions" -> arr(
                  fixtureInst,
                  institution(
                    "https://openalex.org/I7400000101",
                    "Real Inst",
                    Some("https://ror.org/05adv")
                  )
                )
              )
            )
          ),
          "primary_topic" -> fixtureTopic,
          "topics" -> arr(
            fixtureTopic,
            topic("https://openalex.org/T7400000101", "Real Topic", Some("1.0"))
          )
        )
      )
    )
  )

  private def assertions(run: SRun) =
    published(run, SourceOutputs.Assertions).map(l =>
      SourceIdentifierAssertion.read(l).toOption.get
    )

  test("every provider identifier is kept with its exact raw text and source path") {
    assertResult(RunOutcome.Succeeded, ids.describe)(ids.outcome)
    val got = assertions(ids)
      .map(a => a.sourcePath -> (a.namespace.wire, a.rawValue, a.normalizedValue))
      .toMap
    val want = Map(
      "id" -> ("openalex-work", "https://openalex.org/W7400000101", Some("W7400000101")),
      "ids.openalex" -> ("openalex-work", "fixture-openalex:W9", None),
      "ids.doi" -> ("doi", "https://doi.org/10.5555/Second", Some("10.5555/second")),
      "ids.mag" -> ("mag", "123", None),
      "ids.wikidata" -> ("openalex-ids-other", "Q42", None),
      "doi" -> ("doi", "10.5555/First", Some("10.5555/first")),
      "authorships[0].author.id" -> ("openalex-author", "fixture-openalex:A9", None),
      "authorships[0].author.orcid" -> (
        "orcid",
        "https://orcid.org/0000-0002-1825-0097",
        Some("0000-0002-1825-0097")
      ),
      "authorships[0].author.observed_orcids[0]" -> (
        "orcid",
        "https://orcid.org/0000-0002-1694-233X",
        Some("0000-0002-1694-233X")
      ),
      "authorships[0].author.observed_orcids[2]" -> ("orcid", "0000-0002-1825-0098", None),
      "authorships[0].raw_orcid" -> ("orcid", " 0000-0002-1825-0097", None),
      "authorships[0].institutions[0].id" -> ("openalex-institution", "fixture-openalex:I9", None),
      "authorships[0].institutions[1].id" -> (
        "openalex-institution",
        "https://openalex.org/I7400000101",
        Some("I7400000101")
      ),
      "authorships[0].institutions[1].ror" -> ("ror", "https://ror.org/05adv", None),
      "primary_topic.id" -> ("openalex-topic", "fixture-openalex:T9", None),
      "topics[0].id" -> ("openalex-topic", "fixture-openalex:T9", None),
      "topics[1].id" -> ("openalex-topic", "https://openalex.org/T7400000101", Some("T7400000101"))
    )
    assertResult(want)(got)
  }

  test("unnormalized entity IDs fall back to MENTION or WORK and make no entity or association") {
    val as = assertions(ids).map(a => a.sourcePath -> a).toMap
    assertResult("MENTION")(as("authorships[0].institutions[0].id").subjectKind.wire)
    assertResult("INSTITUTION")(as("authorships[0].institutions[1].id").subjectKind.wire)
    assertResult("openalex:I7400000101")(as("authorships[0].institutions[1].ror").subjectId)
    assertResult("WORK")(as("topics[0].id").subjectKind.wire)
    assertResult("WORK")(as("primary_topic.id").subjectKind.wire)
    assertResult("TOPIC")(as("topics[1].id").subjectKind.wire)
    val ss =
      published(ids, SourceOutputs.Associations).map(l => SourceAssociation.read(l).toOption.get)
    assertResult(Set("authorships[0].institutions[1]" -> None, "topics[1]" -> Some("1.0")))(
      ss.map(a => a.sourcePath -> a.score).toSet
    )
    val all = Vector(
      SourceOutputs.Associations,
      SourceOutputs.Institutions,
      SourceOutputs.Topics,
      SourceOutputs.Works,
      SourceOutputs.Mentions
    )
      .flatMap(o => published(ids, o))
    assert(
      !all.exists(_.contains("fixture-openalex:I9")) && !all.exists(
        _.contains("\"openalex:fixture")
      ),
      all
    )
    val t = tallies(published(ids, SourceOutputs.FieldTallies))
    assertResult(Some(1L))(t.get("INSTITUTION_ID_NOT_NORMALIZED"))
    assertResult(Some(2L))(t.get("TOPIC_ID_NOT_NORMALIZED"))
    assertResult(Some(1L))(t.get("IDS_OPENALEX_DIFFERS"))
    assertResult(Some(1L))(t.get("NULL_MEMBER_OBSERVED_ORCIDS"))
    assertResult(Some(1L))(t.get("MULTI_ORCID_CANDIDATE"))
  }

  test("conflicting DOIs and ORCIDs are all kept, and no winner is chosen") {
    val w = WorkRecord.read(published(ids, SourceOutputs.Works).head).toOption.get
    assertResult(None)(w.doi)
    assertResult(1L)(ids.counter(SourceCounters.MultiDoiWork))
    val m = AuthorMention.read(published(ids, SourceOutputs.Mentions).head).toOption.get
    assertResult(Vector.empty)(m.sourceAuthorIds)
    assertResult(4)(assertions(ids).count(_.namespace.wire == "orcid"))
  }

  // ---- duplicates, conflicts, shared entities --------------------------------------------------

  private def instAuthorship(id: String, name: String) =
    arr(authorship(extra = Seq("institutions" -> arr(institution(id, name)))))

  private lazy val dup = runLines(
    "j02-duplicates",
    Seq(
      work(7400000201L),
      work(7400000201L),
      work(7400000202L, fields = Seq("title" -> s("One"))),
      work(7400000202L, fields = Seq("title" -> s("Two"))),
      work(7400000202L, fields = Seq("title" -> s("Two"))),
      work(7400000203L, fields = Seq("id" -> s("W7400000203"))),
      work(7400000203L),
      work(7400000204L, fields = Seq("unselected" -> s("a"))),
      work(7400000204L, fields = Seq("unselected" -> s("b"))),
      work(
        7400000205L,
        fields =
          Seq("authorships" -> instAuthorship("https://openalex.org/I7400000200", "Shared Inst"))
      ),
      work(
        7400000206L,
        fields =
          Seq("authorships" -> instAuthorship("https://openalex.org/I7400000200", "Shared Inst"))
      ),
      work(
        7400000207L,
        fields = Seq("authorships" -> instAuthorship("https://openalex.org/I7400000201", "Name A"))
      ),
      work(7400000208L, fields = Seq("authorships" -> instAuthorship("I7400000201", "Name B"))),
      work(
        7400000209L,
        fields = Seq("topics" -> arr(topic("https://openalex.org/T7400000200", "Topic A")))
      ),
      work(
        7400000210L,
        fields = Seq("topics" -> arr(topic("https://openalex.org/T7400000200", "Topic B")))
      ),
      work(
        7400000202L,
        fields = Seq(
          "title" -> s("Three"),
          "authorships" -> instAuthorship("https://openalex.org/I7400000299", "Only In Conflict")
        )
      )
    )
  )

  test("byte-identical lines publish once and count DUPLICATE; differing lines are a conflict") {
    assertResult(RunOutcome.Succeeded, dup.describe)(dup.outcome)
    val works =
      published(dup, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get.sourceRecordId)
    assertResult(1)(works.count(_ == "W7400000201"))
    assertResult(0)(works.count(_ == "W7400000202"))
    assertResult(0)(works.count(_ == "W7400000203"))
    assertResult(1)(works.count(_ == "W7400000204"))
    // W..201: 1 repeat; W..202: one repeat of "Two"; W..204: lines differing only in an unselected field.
    assertResult(3L)(dup.counter(SourceCounters.Duplicate))
    assertResult(2L)(dup.counter(SourceCounters.Conflict))
    assertResult(5L)(dup.counter(SourceCounters.ConflictBundles))
    assertResult(5L)(published(dup, SourceOutputs.Conflicts).size.toLong)
    val accepted = dup.counter(SourceCounters.Accepted)
    assertResult(accepted)(
      dup.counter(SourceCounters.PublishedWorks) + dup.counter(SourceCounters.ConflictBundles) +
        dup.counter(SourceCounters.Duplicate)
    )
  }

  test("nothing of a conflicted work is published: no mention, assertion or association") {
    Vector(SourceOutputs.Mentions, SourceOutputs.Assertions, SourceOutputs.Associations).foreach {
      o =>
        val lines = published(dup, o)
        assert(!lines.exists(_.contains("W7400000202")), o)
        assert(!lines.exists(_.contains("W7400000203")), o)
    }
    published(dup, SourceOutputs.Conflicts).foreach { l =>
      assert(SourceBundle.read(l).isRight, l)
    }
  }

  test("shared entities collapse; variants are all published with a VARIANT count and no winner") {
    val inst = published(dup, SourceOutputs.Institutions).map(l => Institution.read(l).toOption.get)
    assertResult(1)(inst.count(_.institutionId.value == "openalex:I7400000200"))
    assertResult(Set("Name A", "Name B"))(
      inst.filter(_.institutionId.value == "openalex:I7400000201").map(_.name).toSet
    )
    assertResult(1L)(dup.counter(SourceCounters.InstitutionVariant))
    val tops = published(dup, SourceOutputs.Topics).map(l => Topic.read(l).toOption.get)
    assertResult(Set("Topic A", "Topic B"))(
      tops.filter(_.topicId.value == "openalex:T7400000200").map(_.name).toSet
    )
    assertResult(1L)(dup.counter(SourceCounters.TopicVariant))
    // RR6: an institution seen only in a conflicted work is published, pointing into conflicts.
    assert(inst.exists(_.institutionId.value == "openalex:I7400000299"))
  }

  // ---- scores and entity names -------------------------------------------------------------------

  private lazy val scores = runLines(
    "j02-scores",
    Seq(
      work(
        7400000301L,
        fields = Seq(
          "topics" -> arr(
            topic("https://openalex.org/T7400000301", "Exp Upper", Some("1E+2")),
            topic("https://openalex.org/T7400000302", "Exp Lower", Some("1e-05")),
            topic("https://openalex.org/T7400000303", "Neg Zero", Some("-0.0")),
            topic("https://openalex.org/T7400000304", "Long", Some("0.000699999975040555")),
            obj("id" -> s("https://openalex.org/T7400000305"), "score" -> "null"),
            obj(
              "id" -> s("https://openalex.org/T7400000306"),
              "display_name" -> s(" "),
              "score" -> "0.5"
            ),
            "null"
          ),
          "primary_topic" -> topic("https://openalex.org/T7400000301", "Exp Upper", Some("100")),
          "authorships" -> arr(
            authorship(extra =
              Seq("institutions" -> arr(obj("id" -> s("https://openalex.org/I7400000301")), "null"))
            )
          )
        )
      )
    )
  )

  test("score text is the exact JSON number text, as a string; a null score is null") {
    assertResult(RunOutcome.Succeeded, scores.describe)(scores.outcome)
    val ss =
      published(scores, SourceOutputs.Associations).map(l => SourceAssociation.read(l).toOption.get)
    val byPath = ss.map(a => a.sourcePath -> (a.score, a.sourceIndex)).toMap
    assertResult(Some("1E+2") -> Some(0))(byPath("topics[0]"))
    assertResult(Some("1e-05") -> Some(1))(byPath("topics[1]"))
    assertResult(Some("-0.0") -> Some(2))(byPath("topics[2]"))
    assertResult(Some("0.000699999975040555") -> Some(3))(byPath("topics[3]"))
    assertResult(None -> Some(4))(byPath("topics[4]"))
    assertResult(Some("0.5") -> Some(5))(byPath("topics[5]"))
    assertResult(Some("100") -> None)(byPath("primary_topic"))
    assert(!byPath.contains("topics[6]"), "a null topics member was used")
    assert(published(scores, SourceOutputs.Associations).exists(_.contains("\"score\":\"1E+2\"")))
  }

  test("a topic or institution without a usable name keeps its association but has no record") {
    val tops = published(scores, SourceOutputs.Topics)
      .map(l => Topic.read(l).toOption.get.topicId.value)
      .toSet
    assert(!tops.contains("openalex:T7400000305") && !tops.contains("openalex:T7400000306"), tops)
    assert(tops.contains("openalex:T7400000301"), tops)
    val inst = published(scores, SourceOutputs.Institutions)
    assertResult(Vector.empty)(inst)
    val ss =
      published(scores, SourceOutputs.Associations).map(l => SourceAssociation.read(l).toOption.get)
    assert(ss.exists(a => a.kind.wire == "MENTION_INSTITUTION" && a.toId == "openalex:I7400000301"))
    val t = tallies(published(scores, SourceOutputs.FieldTallies))
    assertResult(Some(1L))(t.get("NULL_MEMBER_TOPICS"))
    assertResult(Some(1L))(t.get("NULL_MEMBER_INSTITUTIONS"))
    assertResult(Some(1L))(t.get("FIELD_NULL_TOPIC_SCORE"))
  }
}
