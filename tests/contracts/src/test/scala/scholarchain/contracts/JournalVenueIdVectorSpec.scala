package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent contract vectors for the journal-venue stable ID (Phase 4F, work order 4F-T2).
// Build variant: contractTests, Scala 3, against `core` only. Scala 2.12 (core212) is not tested
// here, because contractTests does not depend on core212.
//
// Expected values come from contracts/journal-venue-vectors.independent.json, written by
// tests/contracts/tools/gen_journal_venue_vectors.py (python3 -I -B, standard library only). That
// script implements the frozen specification D1 quoted in the work order and shares no code with
// modules/core. Every test goes through the public core API. A failing test here marks a defect in
// core, owned by domain-engineer, and is left in place.
class JournalVenueIdVectorSpec extends AnyFunSuite {

  private val resource = "contracts/journal-venue-vectors.independent.json"
  private val idResource = "contracts/id-vectors.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(resource))
  private lazy val vectors: Vector[ujson.Value] = doc("vectors").arr.toVector
  private lazy val lefts: Vector[ujson.Value] = doc("lefts").arr.toVector

  private val journalTag = "scholarchain.venue-journal"
  private val booktitleTag = "scholarchain.venue"

  private def name(v: ujson.Value): String = v("name").str
  private def wire(v: ujson.Value): String = v("inputs")("source").str
  private def input(v: ujson.Value): String = v("inputs")("normalizedName").str
  private def source(w: String): SourceType = rightE(SourceType.parse(w))
  private def byName(n: String): ujson.Value =
    vectors.find(name(_) == n).getOrElse(fail(s"missing vector $n"))
  private def byPurpose(p: String): Vector[ujson.Value] = vectors.filter(_("purpose").str == p)

  /** Space-separated UTF-16 code units in hex; a JSON null is a null argument. */
  private def units(v: ujson.Value): String =
    if (v.isNull) null
    else if (v.str.isEmpty) ""
    else {
      val sb = new java.lang.StringBuilder
      v.str.split(" ").foreach(h => sb.append(Integer.parseInt(h, 16).toChar))
      sb.toString
    }

  private def journal(w: String, n: String): Either[Vector[ValidationError], VenueId] =
    StableIds.venueIdFromJournalName(source(w), n)

  private def journalId(v: ujson.Value): String =
    right(journal(wire(v), input(v)), name(v)).value

  test("the vector file is present once, synthetic, and covers every required case") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assert(doc("synthetic").bool)
    assertResult(journalTag)(doc("journalTag").str)
    assertResult(booktitleTag)(doc("booktitleTag").str)
    assertResult(
      Set(
        "plain",
        "source-differs",
        "collision-probe",
        "multibyte",
        "framing",
        "case",
        "as-given"
      )
    )(vectors.map(_("purpose").str).toSet)
    assertResult(8)(vectors.size)
    assertResult(22)(lefts.size)
    assertResult(Set("DBLP", "OPENALEX"))(lefts.map(_("source").str).toSet)
  }

  test("each vector's preimage, sha256 and id agree with IdHash framing and the scv1 prefix") {
    vectors.foreach { v =>
      val n = input(v)
      assertResult(v("normalizedNameUtf8Hex").str, name(v))(
        IdHash.hex(n.getBytes(StandardCharsets.UTF_8))
      )
      assertResult(Vector(wire(v), n), name(v))(v("fields").arr.map(_.str).toVector)
      val pre = IdHash.preimage(journalTag, "v1", Vector(wire(v), n))
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assertResult(v("sha256").str, name(v))(IdHash.hex(IdHash.sha256(pre)))
      assertResult(v("id").str, name(v))("scv1:" + v("sha256").str.take(32))
      assert(v("id").str.matches("scv1:[0-9a-f]{32}"), name(v))
    }
  }

  test("venueIdFromJournalName reproduces every independent vector") {
    vectors.foreach(v => assertResult(v("id").str, name(v))(journalId(v)))
  }

  test("plain name: the documented preimage text, byte for byte") {
    val v = byName("journal-plain-dblp")
    val expected = "26:scholarchain.venue-journal,2:v1,4:DBLP,27:journal of contract studies,"
    assertResult(IdHash.hex(expected.getBytes(StandardCharsets.UTF_8)))(v("preimageHex").str)
    assertResult(v("id").str)(journalId(v))
  }

  test("collision probe: the venue-name inputs give a journal ID unlike the booktitle ID") {
    val probe = byName("journal-collision-probe-booktitle-inputs")
    val booktitle = ujson
      .read(resourceText(idResource))("vectors")
      .arr
      .find(_("name").str == "venue-name")
      .getOrElse(fail("venue-name vector missing from " + idResource))
    assertResult(booktitleTag)(booktitle("tag").str)
    assertResult(booktitle("inputs"))(probe("inputs"))
    assertResult(booktitle("id").str)(doc("booktitleReference")("id").str)
    val journalValue = journalId(probe)
    assertResult(probe("id").str)(journalValue)
    assert(journalValue != booktitle("id").str, journalValue)
    // the booktitle function is unchanged on the same inputs
    val booktitleValue =
      right(StableIds.venueIdFromName(source(wire(probe)), input(probe))).value
    assertResult(booktitle("id").str)(booktitleValue)
  }

  test("domain separation: no journal vector equals the booktitle ID of the same inputs") {
    vectors.foreach { v =>
      val booktitle = right(StableIds.venueIdFromName(source(wire(v)), input(v)), name(v)).value
      assert(journalId(v) != booktitle, name(v))
    }
  }

  test("source wires: DBLP and OPENALEX literals, and the source is part of the hash") {
    assertResult(SourceType.Dblp)(source("DBLP"))
    assertResult(SourceType.OpenAlex)(source("OPENALEX"))
    val dblp = byName("journal-plain-dblp")
    val openalex = byName("journal-plain-openalex")
    assertResult(input(dblp))(input(openalex))
    assertResult(dblp("id").str)(
      right(StableIds.venueIdFromJournalName(SourceType.Dblp, input(dblp))).value
    )
    assertResult(openalex("id").str)(
      right(StableIds.venueIdFromJournalName(SourceType.OpenAlex, input(openalex))).value
    )
    assert(journalId(dblp) != journalId(openalex))
  }

  test("case is not folded") {
    val lower = byName("journal-plain-dblp")
    val mixed = byName("journal-case-not-folded")
    assertResult(input(lower))(input(mixed).toLowerCase(java.util.Locale.ROOT))
    assertResult(mixed("id").str)(journalId(mixed))
    assert(journalId(lower) != journalId(mixed))
  }

  test("input is hashed as given: surrounding spaces are not trimmed away") {
    val plain = byName("journal-plain-dblp")
    val padded = byName("journal-padding-hashed-as-given")
    assertResult(input(plain))(input(padded).trim)
    assertResult(padded("id").str)(journalId(padded))
    assert(journalId(plain) != journalId(padded))
  }

  test("multibyte name: the length prefix counts UTF-8 bytes, not UTF-16 units") {
    val v = byName("journal-multibyte-openalex")
    val n = input(v)
    val utf8 = n.getBytes(StandardCharsets.UTF_8).length
    assert(utf8 != n.length, n)
    assert(n.codePointCount(0, n.length) != n.length, "needs a supplementary code point")
    val pre = new String(
      IdHash.preimage(journalTag, "v1", Vector(wire(v), n)),
      StandardCharsets.UTF_8
    )
    assert(pre.endsWith(s"$utf8:$n,"), pre)
    assertResult(v("id").str)(journalId(v))
  }

  test("framing: ':' and ',' inside the name are length-framed, never parsed") {
    val probes = byPurpose("framing")
    assertResult(2)(probes.size)
    probes.foreach(v => assertResult(v("id").str, name(v))(journalId(v)))
    assert(input(probes(0)).contains(":") && input(probes(0)).contains(","))
    assert(journalId(probes(0)) != journalId(probes(1)))
    // the second name spells a fake field sequence; it must not alias the plain DBLP name "x"
    val x = right(StableIds.venueIdFromJournalName(SourceType.Dblp, "x")).value
    assert(journalId(probes(1)) != x)
  }

  test("all journal vectors are pairwise distinct and the function is deterministic") {
    val ids = vectors.map(journalId)
    assertResult(ids.size)(ids.distinct.size)
    assertResult(ids)(vectors.map(journalId))
  }

  test("null, unpaired surrogates, empty and whitespace-only names give a Left at normalizedName") {
    val problems = lefts.flatMap { c =>
      val label = c("name").str
      val text = units(c("units"))
      val result =
        try Right(journal(c("source").str, text))
        catch { case e: Throwable => Left(s"$label threw ${e.getClass.getSimpleName}") }
      result match {
        case Left(thrown)                      => Some(thrown)
        case Right(Right(id))                  => Some(s"$label gave Right($id)")
        case Right(Left(errs)) if errs.isEmpty => Some(s"$label gave an empty Left")
        case Right(Left(errs)) if errs.forall(_.path == c("path").str) => None
        case Right(Left(errs)) => Some(s"$label paths ${errs.map(_.path).mkString(",")}")
      }
    }
    assertResult(Vector.empty[String])(problems)
  }
}
