package scholarchain.domain

import java.nio.file.{Files, Path, Paths}
import java.security.MessageDigest

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite

import EitherSyntax._
import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** `match-decision-v3` (DRAFT specification match-decision-v3-decided-at.md, SHA-256
  * c9a6bac0...7a94c7a; work order 5A-DOM-R8, record 778, Part B): member order, round trip and
  * canonical bytes, every `decidedAt` refusal of section 2.3, the `md2` ID's independence of
  * `decidedAt`, the v2 projection and the lift, the reader rules of section 3 and the producers.
  *
  * Frozen wire examples: each v3 line below is derived from a frozen `match-decision-v2` golden
  * line by text alone (schemaVersion replaced, `"decidedAt"` inserted before `"provenance"`), and
  * its SHA-256 was computed independently of this code (Python standard library). Every case is
  * SYNTHETIC. Shared test source: core (Scala 3) and core212 (Scala 2.12).
  */
class MatchDecisionV3Spec extends AnyFunSuite {

  private val T = "2026-11-12T10:00:00Z"
  private val T2 = "2026-11-13T08:30:15Z"

  private val goldens = Vector(
    "match-decision-v2-work-work" ->
      "8f3bcb15c9503bcb94aa5af0c94a19cea70b4e6d9d410dfb719cb034167de752",
    "match-decision-v2-mention-mention" ->
      "2acdac8fcaa585589b8605c7ae83f8d1d8c1202dc37d49ec604fa337ffd93a0d",
    "match-decision-v2-mention-researcher" ->
      "0a6cdf1d3b7b8974e6b2aa7cfc173d9510123473d156170c767c88528feb83ae"
  )

  private def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => "%02x".format(b & 0xff)).mkString

  private def v2(name: String): MatchDecisionV2 = ok(MatchDecisionV2.readLine(goldenBytes(name)))

  /** The v3 text of a v2 golden line, by text alone. */
  private def v3Text(v2Text: String, decidedAt: String): String = {
    val header = "{\"schemaVersion\":\"match-decision-v2\""
    assert(v2Text.startsWith(header))
    val body = "{\"schemaVersion\":\"match-decision-v3\"" + v2Text.substring(header.length)
    val key = ",\"provenance\":"
    val i = body.indexOf(key)
    assert(i > 0 && body.indexOf(key, i + 1) < 0)
    body.substring(0, i) + ",\"decidedAt\":" + decidedAt + body.substring(i)
  }

  private def line(text: String): Array[Byte] = Utf8.encode(text)

  private def lifted(name: String, at: String = T): MatchDecisionV3 =
    ok(MatchDecisionV3.lift(v2(name), at))

  private def noThrow[A](label: String)(body: => A): A =
    try body
    catch { case NonFatal(t) => fail(label + ": threw " + t) }

  // ---- members ----------------------------------------------------------------------------------

  test("member order: 25 members, v2's 24 with decidedAt immediately before provenance") {
    val expected = Vector(
      "schemaVersion",
      "decisionId",
      "subjectKind",
      "leftId",
      "rightId",
      "outcome",
      "matchPath",
      "candidateId",
      "decisionPolicyVersion",
      "dblpSnapshot",
      "openalexSnapshot",
      "inputDigest",
      "rulesFired",
      "reasonCodes",
      "features",
      "score",
      "thresholdSetVersion",
      "adjudicationRef",
      "exactGroupIds",
      "exactConflictIds",
      "citedDecisionIds",
      "anchorObservationIds",
      "anchorGroupId",
      "decidedAt",
      "provenance"
    )
    assertResult(expected)(MatchDecisionV3.Members)
    assertResult(25)(MatchDecisionV3.Members.size)
    assertResult(MatchDecisionV2.Members)(MatchDecisionV3.Members.filterNot(_ == "decidedAt"))
    assertResult("match-decision-v3")(MatchDecisionV3.schemaVersion)
    goldens.foreach { case (name, _) =>
      val keys = MatchDecisionV3.toWire(lifted(name)) match {
        case WObject(fields) => fields.map(_._1)
        case other           => fail("not an object: " + other)
      }
      assertResult(expected, name)(keys)
    }
  }

  // ---- round trip and the frozen wire examples ------------------------------------------------------

  test("frozen wire examples: the v3 line of each v2 golden, byte for byte, and its SHA-256") {
    goldens.foreach { case (name, sha) =>
      val expectedText = v3Text(golden(name), "\"" + T + "\"")
      assertResult(sha, name)(sha256Hex(line(expectedText)))
      val r = lifted(name)
      assertResult(expectedText, name)(MatchDecisionV3.write(r))
      assertResult(sha, name)(sha256Hex(ResolutionWire.encodeLine(MatchDecisionV3, r)))
    }
  }

  test("round trip: readLine of the encoding gives the record back, in all three kinds") {
    goldens.foreach { case (name, _) =>
      val r = lifted(name)
      val bytes = ResolutionWire.encodeLine(MatchDecisionV3, r)
      assertResult(Right(r), name)(MatchDecisionV3.readLine(bytes))
      assertResult(Right(r), name)(MatchDecisionV3.read(MatchDecisionV3.write(r)))
      assertResult(T)(r.decidedAt)
      assertResult("match-decision-v3")(r.schemaVersion)
    }
  }

  test("a non-canonical v3 line is not a decision record: member order and whitespace") {
    val r = lifted("match-decision-v2-work-work")
    val text = MatchDecisionV3.write(r)
    val decided = ",\"decidedAt\":\"" + T + "\""
    // decidedAt after provenance (the last member).
    val moved = text.replace(decided, "").stripSuffix("}") + decided + "}"
    assert(moved != text)
    assertResult(Right(r))(MatchDecisionV3.read(moved))
    assert(MatchDecisionV3.readLine(line(moved)).isLeft)
    val spaced = text.replace(decided, ", \"decidedAt\": \"" + T + "\"")
    assert(MatchDecisionV3.readLine(line(spaced)).isLeft)
    assert(MatchDecisionV3.readLine(line(text + "\n")).isLeft)
  }

  // ---- decidedAt (section 2.3) --------------------------------------------------------------------

  private val accepted = Vector(
    "1970-01-01T00:00:00Z",
    "2026-11-12T10:00:00Z",
    "2024-02-29T23:59:59Z",
    "2000-02-29T00:00:00Z",
    "9999-12-31T23:59:59Z"
  )

  /** Every rejected form of section 2.3 and section 4, plus further shape cases. */
  private val refusedTexts = Vector(
    "fractional seconds" -> "2026-11-12T10:00:00.000Z",
    "fractional seconds, one digit" -> "2026-11-12T10:00:00.5Z",
    "offset +00:00" -> "2026-11-12T10:00:00+00:00",
    "offset +01:00" -> "2026-11-12T11:00:00+01:00",
    "lower-case t and z" -> "2026-11-12t10:00:00z",
    "lower-case t" -> "2026-11-12t10:00:00Z",
    "lower-case z" -> "2026-11-12T10:00:00z",
    "no Z" -> "2026-11-12T10:00:00",
    "leap second" -> "2016-12-31T23:59:60Z",
    "impossible date 02-30" -> "2026-02-30T10:00:00Z",
    "impossible date 02-29 in a common year" -> "2026-02-29T10:00:00Z",
    "month 13" -> "2026-13-01T00:00:00Z",
    "day 00" -> "2026-11-00T00:00:00Z",
    "hour 24" -> "2026-11-12T24:00:00Z",
    "minute 60" -> "2026-11-12T10:60:00Z",
    "pre-epoch" -> "1969-12-31T23:59:59Z",
    "year 0000" -> "0000-01-01T00:00:00Z",
    "no seconds" -> "2026-11-12T10:00Z",
    "space separator" -> "2026-11-12 10:00:00Z",
    "signed year" -> "+2026-11-12T10:00:00Z",
    "five-digit year" -> "12026-11-12T10:00:00Z",
    "leading space" -> " 2026-11-12T10:00:00Z",
    "trailing space" -> "2026-11-12T10:00:00Z ",
    "non-ASCII digits" -> "\uff12026-11-12T10:00:00Z",
    "empty" -> ""
  )

  test("DecidedAt accepts the conforming forms and returns their instants") {
    accepted.foreach { v =>
      assertResult(None, v)(DecidedAt.problem(v))
      assertResult(v)(DecidedAt.instant(v).get.toString)
      assertResult(20)(v.length)
    }
  }

  test("every rejected decidedAt form is refused by DecidedAt, the lift and the producers") {
    val d = v2("match-decision-v2-mention-mention")
    (refusedTexts :+ ("null" -> (null: String))).foreach { case (label, v) =>
      assert(noThrow(label)(DecidedAt.problem(v)).isDefined, label)
      assert(DecidedAt.instant(v).isEmpty, label)
      val errors = noThrow(label)(MatchDecisionV3.lift(d, v)) match {
        case Left(e)  => e
        case Right(r) => fail(label + ": accepted " + r)
      }
      assert(errors.exists(_.path == "decidedAt"), label + ": " + errors)
    }
  }

  test("a v3 line whose decidedAt does not conform is not a decision record") {
    val text = MatchDecisionV3.write(lifted("match-decision-v2-work-work"))
    val member = "\"decidedAt\":\"" + T + "\""
    assert(text.contains(member))
    val jsonForms = refusedTexts.map { case (label, v) => label -> ("\"" + v + "\"") } ++ Vector(
      "null" -> "null",
      "number" -> "1762941600",
      "boolean" -> "true",
      "array" -> ("[\"" + T + "\"]"),
      "object" -> ("{\"at\":\"" + T + "\"}"),
      "escaped newline" -> ("\"" + T + "\\n\"")
    )
    jsonForms.foreach { case (label, json) =>
      val bad = text.replace(member, "\"decidedAt\":" + json)
      assert(bad != text, label)
      val result = noThrow(label)(MatchDecisionV3.readLine(line(bad)))
      assert(result.isLeft, label + ": " + result)
      assert(result.errs.exists(_.path == "decidedAt"), label + ": " + result)
      assert(MatchDecisionLine.readLine(line(bad)).isLeft, label)
    }
    // Absent: a v3 line without decidedAt.
    val absent = text.replace("," + member, "")
    assert(absent != text)
    val result = MatchDecisionV3.readLine(line(absent))
    assert(result.isLeft && result.errs.exists(_.path == "decidedAt"), result)
    assert(MatchDecisionLine.readLine(line(absent)).isLeft)
  }

  // ---- decisionId -------------------------------------------------------------------------------

  test("decisionId is the md2 formula over the shared members and independent of decidedAt") {
    goldens.foreach { case (name, _) =>
      val a = lifted(name, T)
      val b = lifted(name, T2)
      val expected = ok(
        ResolutionIds.matchDecisionV2Id(
          a.subjectKind,
          a.leftId,
          a.rightId,
          a.dblpSnapshot,
          a.openalexSnapshot,
          a.decisionPolicyVersion,
          a.inputDigest
        )
      )
      assertResult(expected, name)(a.decisionId)
      assertResult(a.decisionId, name)(b.decisionId)
      assertResult(v2(name).decisionId, name)(a.decisionId)
      assert(a.decisionId.value.startsWith("md2:"))
      // Two declared times: the lines differ only in decidedAt, and the projections are equal.
      val ta = MatchDecisionV3.write(a)
      val tb = MatchDecisionV3.write(b)
      assert(ta != tb)
      assertResult(ta, name)(
        tb.replace("\"decidedAt\":\"" + T2 + "\"", "\"decidedAt\":\"" + T + "\"")
      )
      assertResult(MatchDecisionV2.write(MatchDecisionV3.toV2(a)))(
        MatchDecisionV2.write(MatchDecisionV3.toV2(b))
      )
    }
  }

  // ---- projection and lift (section 2.5) ------------------------------------------------------------

  test("projection and lift are inverses; the projection of a lifted golden is the golden line") {
    goldens.foreach { case (name, _) =>
      val d = v2(name)
      val r = ok(MatchDecisionV3.lift(d, T))
      assertResult(d, name)(MatchDecisionV3.toV2(r))
      assertResult(golden(name), name)(MatchDecisionV2.write(MatchDecisionV3.toV2(r)))
      assertResult(Right(r), name)(MatchDecisionV3.lift(MatchDecisionV3.toV2(r), r.decidedAt))
      assertResult("match-decision-v2")(MatchDecisionV3.toV2(r).schemaVersion)
      // The 23 shared accessors read the projection's members.
      assertResult(d.provenance)(r.provenance)
      assertResult(d.scoring)(r.scoring)
      assertResult(d.citedDecisionIds)(r.citedDecisionIds)
    }
  }

  test("the lift refuses a null record and never throws") {
    assert(noThrow("null record")(MatchDecisionV3.lift(null, T)).isLeft)
    assert(noThrow("null both")(MatchDecisionV3.lift(null, null)).isLeft)
  }

  // ---- reader rules (section 3) -------------------------------------------------------------------

  test("rule 1: MatchDecisionV2.readLine refuses every v3 line, unchanged") {
    goldens.foreach { case (name, _) =>
      val bytes = ResolutionWire.encodeLine(MatchDecisionV3, lifted(name))
      assert(MatchDecisionV2.readLine(bytes).isLeft, name)
      // Even relabelled as v2, the 25th member makes it a non-decision line.
      val relabelled = MatchDecisionV3
        .write(lifted(name))
        .replace("\"match-decision-v3\"", "\"match-decision-v2\"")
      assert(MatchDecisionV2.readLine(line(relabelled)).isLeft, name)
      assert(MatchDecisionLine.readLine(line(relabelled)).isLeft, name)
    }
  }

  test("rule 2: MatchDecisionV3.readLine refuses every v2 line, including the goldens") {
    goldens.foreach { case (name, _) =>
      assert(MatchDecisionV2.readLine(goldenBytes(name)).isRight, name)
      assert(MatchDecisionV3.readLine(goldenBytes(name)).isLeft, name)
      // Relabelled as v3 without decidedAt: refused, never given an invented time.
      val relabelled = golden(name).replace("\"match-decision-v2\"", "\"match-decision-v3\"")
      assert(MatchDecisionV3.readLine(line(relabelled)).isLeft, name)
    }
  }

  test("rule 3: the dispatching reader returns the version with the record, both versions") {
    goldens.foreach { case (name, _) =>
      val d = v2(name)
      val r = lifted(name)
      MatchDecisionLine.readLine(goldenBytes(name)) match {
        case Right(MatchDecisionLine.V2(x)) =>
          assertResult(d)(x)
          assertResult(MatchDecisionLine.V2(d))(MatchDecisionLine.V2(x))
        case other => fail(name + ": " + other)
      }
      val v2Line = ok(MatchDecisionLine.readLine(goldenBytes(name)))
      assertResult("match-decision-v2")(v2Line.schemaVersion)
      assertResult(d)(v2Line.projection)
      val v3Line = ok(MatchDecisionLine.readLine(ResolutionWire.encodeLine(MatchDecisionV3, r)))
      assertResult(MatchDecisionLine.V3(r))(v3Line)
      assertResult("match-decision-v3")(v3Line.schemaVersion)
      // Same decision across versions: equal projections, byte for byte, and one md2 ID.
      assertResult(v2Line.projection)(v3Line.projection)
      assertResult(v2Line.decisionId)(v3Line.decisionId)
    }
  }

  test("rule 3: an unknown, missing or non-string schemaVersion, or a non-line, is refused") {
    val text = MatchDecisionV3.write(lifted("match-decision-v2-work-work"))
    val cases = Vector(
      "match-decision-v1" -> text.replace("\"match-decision-v3\"", "\"match-decision-v1\""),
      "match-decision-v4" -> text.replace("\"match-decision-v3\"", "\"match-decision-v4\""),
      "missing" -> text.replace("\"schemaVersion\":\"match-decision-v3\",", ""),
      "number" -> text.replace("\"match-decision-v3\"", "3"),
      "null" -> text.replace("\"match-decision-v3\"", "null"),
      "array" -> "[]",
      "not JSON" -> "{",
      "empty" -> ""
    )
    cases.foreach { case (label, t) =>
      val result = noThrow(label)(MatchDecisionLine.readLine(line(t)))
      assert(result.isLeft, label + ": " + result)
    }
    assert(noThrow("null")(MatchDecisionLine.readLine(null)).isLeft)
    assert(MatchDecisionLine.readLine(line(text + "\n")).isLeft)
    val badUtf8 = line(text)
    badUtf8(3) = 0xff.toByte
    assert(MatchDecisionLine.readLine(badUtf8).isLeft)
    assertResult(Vector("match-decision-v2", "match-decision-v3"))(
      MatchDecisionLine.supportedSchemaVersions
    )
  }

  // ---- producers ----------------------------------------------------------------------------------

  private lazy val mm = v2("match-decision-v2-mention-mention")
  private lazy val mr = v2("match-decision-v2-mention-researcher")

  private def pairAt(decidedAt: String, left: String = mm.leftId) =
    MatchDecisionV3.pair(
      mm.subjectKind,
      left,
      mm.rightId,
      mm.outcome,
      mm.matchPath.get,
      mm.candidateId.get,
      mm.decisionPolicyVersion,
      mm.dblpSnapshot,
      mm.openalexSnapshot,
      mm.inputDigest,
      mm.rulesFired,
      mm.scoring,
      decidedAt,
      mm.provenance
    )

  private def derivedAt(decidedAt: String) =
    MatchDecisionV3.derived(
      ok(MentionId.parse(mr.leftId)),
      ok(ResearcherId.parse(mr.rightId)),
      ResolutionIds.componentDigest(Vector(mention("d1"), mention("o1"))),
      mr.citedDecisionIds.get,
      mr.anchorObservationIds.get,
      mr.anchorGroupId,
      SnapDblp,
      SnapOa,
      decidedAt,
      mr.provenance
    )

  test("producers: pair and derived are the v2 producers followed by the lift") {
    assertResult(Right(lifted("match-decision-v2-mention-mention")))(pairAt(T))
    assertResult(Right(lifted("match-decision-v2-mention-researcher")))(derivedAt(T))
  }

  test("producers refuse a non-conforming decidedAt and report v2 refusals with it, never throw") {
    refusedTexts.map(_._2).foreach { v =>
      assert(noThrow(v)(pairAt(v)).errs.exists(_.path == "decidedAt"), v)
      assert(noThrow(v)(derivedAt(v)).errs.exists(_.path == "decidedAt"), v)
    }
    assert(noThrow("null")(pairAt(null)).isLeft)
    assert(noThrow("null")(derivedAt(null)).isLeft)
    // A reversed pair (a v2 producer refusal) and a bad decidedAt are reported together.
    val both = pairAt("2026-11-12T10:00:00.000Z", left = mm.rightId).errs
    assert(both.exists(_.path == "rightId"), both)
    assert(both.exists(_.path == "decidedAt"), both)
  }

  // ---- freeze 2ccedbb5: the pinned scorer sources are unchanged ----------------------------------

  private val pinned = Vector(
    "matching/DecisionInputs.scala",
    "matching/FeatureView.scala",
    "matching/LlmOutputValidator.scala",
    "matching/MatchScore.scala",
    "matching/MatchScoringConfig.scala",
    "matching/MatchScoringDigest.scala",
    "matching/MatchScoringV1.scala",
    "matching/OfflineStubAdjudicator.scala",
    "domain/MatchDecisionV2.scala",
    "domain/LlmAdjudication.scala",
    "domain/DecisionRunCompletion.scala",
    "domain/PairReviewQueueItem.scala",
    "domain/MatchCandidates.scala",
    "domain/SourceRecords.scala",
    "domain/Values.scala",
    "domain/IdHash.scala",
    "domain/ResolutionIds.scala",
    "config/ConfigFields.scala"
  ).map("modules/core/src/main/scala/scholarchain/" + _)

  private def repositoryRoot: Path = {
    val location = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    Iterator
      .iterate(location)(_.getParent)
      .takeWhile(_ != null)
      .find(directory => Files.isRegularFile(directory.resolve("build.sbt")))
      .getOrElse(fail("no build.sbt above the code-source location " + location))
  }

  test("every scorer source pinned by freeze er-evaluation-freeze-v1 still hashes to its pin") {
    val root = repositoryRoot
    val manifest = root.resolve(
      "modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json"
    )
    val text = ok(StrictUtf8.decode(Files.readAllBytes(manifest)))
    def member(v: WireValue, key: String): WireValue =
      v match {
        case WObject(fs) => fs.find(_._1 == key).map(_._2).getOrElse(fail("no member " + key))
        case other       => fail("not an object: " + other)
      }
    def str(v: WireValue): String =
      v match {
        case WString(s) => s
        case other      => fail("not a string: " + other)
      }
    val sources = member(member(Fixtures.parse(text), "code"), "scorerSources") match {
      case WArray(items) => items.map(e => (str(member(e, "path")), str(member(e, "sha256"))))
      case other         => fail("not an array: " + other)
    }
    assertResult(pinned.toSet)(sources.map(_._1).toSet)
    assertResult(18)(sources.size)
    sources.foreach { case (path, sha) =>
      assertResult(sha, path)(sha256Hex(Files.readAllBytes(root.resolve(path))))
    }
  }
}
