package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, resource}
import scholarchain.domain.WireValue._

/** Phase 4F: the journal venue ID, `StableIds.venueIdFromJournalName`. The vectors were written by
  * the retained independent generator `modules/core/tools/gen_venue_journal_vectors.py`, which
  * shares no code with the Scala implementation. Shared test source for core and core212.
  */
class VenueJournalIdSpec extends AnyFunSuite {

  private case class Vec(
      name: String,
      tag: String,
      version: String,
      fields: Vector[String],
      preimage: String,
      preimageHex: String,
      sha256: String,
      id: String,
      booktitleId: String
  )

  private def str(v: WireValue): String = v match {
    case WString(s) => s; case other => fail("not a string: " + other)
  }

  private val vectors: Vector[Vec] = {
    val root = Fixtures
      .parse(resource("domain/venue-journal-id-vectors.synthetic.json"))
      .asInstanceOf[WObject]
    assertResult(WBool(true))(Fixtures.field(root, "synthetic"))
    Fixtures.field(root, "vectors").asInstanceOf[WArray].items.map { item =>
      val o = item.asInstanceOf[WObject]
      def f(k: String) = Fixtures.field(o, k)
      Vec(
        str(f("name")),
        str(f("tag")),
        str(f("schemaVersion")),
        f("fields").asInstanceOf[WArray].items.map(str),
        str(f("preimage")),
        str(f("preimageHex")),
        str(f("sha256")),
        str(f("id")),
        str(f("booktitleId"))
      )
    }
  }

  private def vector(name: String): Vec =
    vectors.find(_.name == name).getOrElse(fail("no vector " + name))

  private def source(wire: String): SourceType =
    SourceType.values.find(_.wire == wire).getOrElse(fail("no source type " + wire))

  private def journal(v: Vec): Either[Vector[ValidationError], VenueId] =
    StableIds.venueIdFromJournalName(source(v.fields(0)), v.fields(1))

  private val Hashed = "scv1:[0-9a-f]{32}"

  test("the file holds the three named vectors, each under the journal tag and scheme v1") {
    assertResult(
      Vector("venue-journal-name", "venue-journal-shared-folded-name", "venue-journal-multibyte")
    )(vectors.map(_.name))
    vectors.foreach { v =>
      assertResult("scholarchain.venue-journal", v.name)(v.tag)
      assertResult("v1", v.name)(v.version)
      assertResult(2, v.name)(v.fields.size)
    }
  }

  test("every vector matches the IdHash framing, the SHA-256 and the function result") {
    vectors.foreach { v =>
      val pre = IdHash.preimage(v.tag, v.version, v.fields)
      assertResult(v.preimageHex, v.name)(IdHash.hex(pre))
      assertResult(v.preimage, v.name)(new String(pre, "UTF-8"))
      assertResult(v.sha256, v.name)(IdHash.hex(IdHash.sha256(pre)))
      assertResult(v.id, v.name)("scv1:" + v.sha256.take(32))
      assertResult(v.id, v.name)(ok(journal(v)).value)
    }
  }

  test("the worked example: the frozen wire preimage and ID of a journal venue") {
    val v = vector("venue-journal-name")
    assertResult(
      "26:scholarchain.venue-journal,2:v1,4:DBLP,29:journal of synthetic examples,"
    )(v.preimage)
    assertResult("scv1:eb99fb34a937fbf8cc7669815d3ccf45")(v.id)
    assertResult(v.id)(
      ok(StableIds.venueIdFromJournalName(SourceType.Dblp, "journal of synthetic examples")).value
    )
  }

  test("the multibyte vector counts UTF-8 bytes in its field length") {
    val v = vector("venue-journal-multibyte")
    assertResult("revue de synthèse")(v.fields(1))
    assertResult(17)(v.fields(1).length)
    assert(v.preimage.endsWith(",18:revue de synthèse,"))
  }

  test(
    "booktitleId is venueIdFromName of the same fields, and the booktitle formula is unchanged"
  ) {
    vectors.foreach { v =>
      assertResult(v.booktitleId, v.name)(
        ok(StableIds.venueIdFromName(source(v.fields(0)), v.fields(1))).value
      )
    }
    // The id-vectors `venue-name` entry, whose inputs the first journal vector reuses.
    assertResult("scv1:e44070efb082d4f3a20e88da3f49ce46")(vector("venue-journal-name").booktitleId)
  }

  test("a journal and a booktitle with one source and name get two different venue IDs") {
    vectors.foreach { v =>
      val journalId = ok(journal(v))
      val booktitleId = ok(StableIds.venueIdFromName(source(v.fields(0)), v.fields(1)))
      assert(journalId != booktitleId, v.name)
      assert(journalId.value.matches(Hashed), v.name)
      assert(booktitleId.value.matches(Hashed), v.name)
      assertResult(journalId, v.name)(ok(VenueId.parse(journalId.value)))
      assertResult(booktitleId, v.name)(ok(VenueId.parse(booktitleId.value)))
    }
  }

  test("the source is an input: DBLP and OPENALEX give different IDs") {
    vectors.foreach { v =>
      val dblp = ok(StableIds.venueIdFromJournalName(SourceType.Dblp, v.fields(1)))
      val openAlex = ok(StableIds.venueIdFromJournalName(SourceType.OpenAlex, v.fields(1)))
      assert(dblp != openAlex, v.name)
      assert(openAlex.value.matches(Hashed), v.name)
    }
  }

  test("the function does not fold: letter case is part of the input") {
    val upper = ok(StableIds.venueIdFromJournalName(SourceType.Dblp, "Journal X"))
    val lower = ok(StableIds.venueIdFromJournalName(SourceType.Dblp, "journal x"))
    assert(upper != lower)
    // The vector names are already in the folded form the caller is required to pass.
    vectors.foreach(v =>
      assertResult(Right(v.fields(1)), v.name)(TextNormalization.folded(v.fields(1)))
    )
  }

  test("the ID is deterministic: two calls give the same ID") {
    vectors.foreach { v =>
      assertResult(ok(journal(v)), v.name)(ok(journal(v)))
    }
  }

  test("null, an unpaired surrogate, an empty and a blank name are a Left at normalizedName") {
    Vector[String](null, "bad\ud800", "\udc00", "", "  ").foreach { bad =>
      val result =
        try StableIds.venueIdFromJournalName(SourceType.Dblp, bad)
        catch { case e: Throwable => fail("threw " + e.getClass.getSimpleName) }
      result match {
        case Left(errors) => assertResult(Vector("normalizedName"))(errors.map(_.path).distinct)
        case Right(id)    => fail("accepted a bad name as " + id)
      }
    }
  }
}
