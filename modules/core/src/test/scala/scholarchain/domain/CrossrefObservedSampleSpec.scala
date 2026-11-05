package scholarchain.domain

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.security.MessageDigest
import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.ok
import scholarchain.domain.WireValue._

/** Phase 4G: property checks of the Crossref helpers on the acquired, non-representative 28-record
  * sample, in both build variants (design phase-4g/17 section 6 and 18 section 5).
  *
  * The file is the repository sample, read from the repository root, which is found by walking up
  * from this class's code-source location to the first directory holding `build.sbt` (the method of
  * `DblpTestSupport.repositoryRoot`). That works for `core` under `modules/core` and for `core212`
  * under `.variants/core212`. Its SHA-256 is checked before any other assertion, and every test
  * reads the sample through that check. A missing root, a missing file or a different hash FAILS
  * the test; nothing here is skipped or cancelled.
  *
  * This is the core212 limit of real-data coverage: property-level only. Exact OBSERVED values (the
  * 28 DOIs, the 47 names and their mention IDs) are checked against `core` by contractTests, from
  * independent vectors. The mention-ID check here recomputes `mnt1` from the documented preimage in
  * the test itself, with its own framing and `MessageDigest`.
  */
class CrossrefObservedSampleSpec extends AnyFunSuite {
  import CrossrefObservedSampleSpec.{Author, Rec}

  private val SamplePath =
    "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl"

  private val SampleSha256 = "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"

  private def hex(bytes: Array[Byte]): String = bytes.map(b => "%02x".format(b & 0xff)).mkString

  private def sha256(bytes: Array[Byte]): String =
    hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  /** The repository root, from where this class was loaded. Fails when there is none. */
  private def repositoryRoot: Path = {
    val location = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    Iterator
      .iterate(location)(_.getParent)
      .takeWhile(_ != null)
      .find(directory => Files.isRegularFile(directory.resolve("build.sbt")))
      .getOrElse(fail("no build.sbt above the code-source location " + location))
  }

  /** The sample bytes, returned only after their SHA-256 equals the frozen value. */
  private def verifiedBytes: Array[Byte] = {
    val file = repositoryRoot.resolve(SamplePath)
    if (!Files.isRegularFile(file)) fail("the Crossref sample is missing: " + file)
    val bytes = Files.readAllBytes(file)
    assertResult(SampleSha256, "the SHA-256 of " + SamplePath)(sha256(bytes))
    bytes
  }

  private def part(o: WObject, key: String): Option[String] =
    o.fields.find(_._1 == key).map(_._2) match {
      case None                   => None
      case Some(WString(s))       => Some(s)
      case Some(WNull)            => Some(null)
      case Some(other: WireValue) => fail("line field " + key + " is not a string: " + other)
    }

  /** The 28 records, parsed after the hash check. */
  private def records: Vector[Rec] = {
    val text = new String(verifiedBytes, StandardCharsets.UTF_8)
    assert(text.endsWith("\n"), "the sample ends with a newline")
    text.stripSuffix("\n").split("\n", -1).toVector.zipWithIndex.map { case (lineText, index) =>
      val line = index + 1
      val obj = WireJson.parse(lineText) match {
        case Right(o: WObject) => o
        case other             => fail("line " + line + " is not a JSON object: " + other)
      }
      val doi = obj.fields.find(_._1 == "DOI").map(_._2) match {
        case Some(WString(s)) => s
        case other            => fail("line " + line + " has no string DOI: " + other)
      }
      val authors = obj.fields.find(_._1 == "author").map(_._2) match {
        case None                  => Vector.empty[Author]
        case Some(WArray(members)) =>
          members.zipWithIndex.map {
            case (a: WObject, position) => Author(line, position, a)
            case (other, position) => fail("line " + line + " author " + position + ": " + other)
          }
        case Some(other) => fail("line " + line + " author is not an array: " + other)
      }
      Rec(line, doi, authors)
    }
  }

  private def derived(a: Author): CrossrefAuthorName =
    ok(
      CrossrefAuthorName.derive(
        part(a.parts, "given"),
        part(a.parts, "family"),
        part(a.parts, "name")
      )
    )

  test("the sample is found from the code-source walk and its SHA-256 is the frozen value") {
    assertResult(SampleSha256)(sha256(verifiedBytes))
  }

  test("the sample holds 28 records with 47 authors in 16 of them") {
    val all = records
    assertResult(28)(all.size)
    assertResult(28)(all.map(_.doi).distinct.size)
    assertResult(47)(all.map(_.authors.size).sum)
    assertResult(16)(all.count(_.authors.nonEmpty))
  }

  test("recordId(raw) == raw for all 28 DOIs") {
    records.foreach(r => assertResult(Right(r.doi), "line " + r.line)(CrossrefDoi.recordId(r.doi)))
  }

  test("crossrefWorkId is Right for all 28, crossref:<raw>, and the DOI normalizes to it") {
    records.foreach { r =>
      val id = ok(StableIds.crossrefWorkId(r.doi))
      assertResult("crossref:" + r.doi, "line " + r.line)(id.value)
      assertResult(Some(r.doi), "line " + r.line)(
        SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, r.doi)
      )
    }
  }

  test("the basis counts are 41 GIVEN_FAMILY and 6 FAMILY_ONLY, with no name ignored") {
    val authors = records.flatMap(_.authors)
    val names = authors.map(a => (a, derived(a)))
    val byBasis = names.groupBy(_._2.basis).map { case (b, xs) => (b.label, xs.size) }
    assertResult(Map("GIVEN_FAMILY" -> 41, "FAMILY_ONLY" -> 6))(byBasis)
    assert(names.forall(!_._2.nameIgnored))
    assertResult(Vector((22, 0), (22, 1), (22, 2), (22, 3), (22, 4), (26, 0)))(
      names
        .filter(_._2.basis == CrossrefAuthorName.Basis.FamilyOnly)
        .map(n => (n._1.line, n._1.position))
    )
  }

  test("raw names are the parts exactly as returned, and the non-ASCII ones are NFC") {
    val names = records.flatMap(_.authors).map(a => (a, derived(a)))
    names.foreach { case (a, n) =>
      val expected = n.basis match {
        case CrossrefAuthorName.Basis.GivenFamily =>
          part(a.parts, "given").get + " " + part(a.parts, "family").get
        case _ => part(a.parts, "family").get
      }
      assertResult(expected, "line " + a.line + " author " + a.position)(n.rawName)
      assertResult(Right(n.normalizedName))(TextNormalization.folded(n.rawName))
    }
    val nonAscii = names.filter(_._2.rawName.exists(_.toInt > 0x7f))
    assertResult(Vector((9, 0), (27, 1), (27, 3), (27, 21)))(
      nonAscii.map(n => (n._1.line, n._1.position))
    )
    nonAscii.foreach(n => assert(Normalizer.isNormalized(n._2.rawName, Normalizer.Form.NFC)))
  }

  private def framed(value: String, out: ByteArrayOutputStream): Unit = {
    val body = value.getBytes(StandardCharsets.UTF_8)
    out.write((body.length.toString + ":").getBytes(StandardCharsets.UTF_8))
    out.write(body)
    out.write(','.toInt)
  }

  test("each mention ID equals mnt1 recomputed in the test from the documented preimage") {
    val authors = records.flatMap(r => r.authors.map(a => (r, a)))
    assertResult(47)(authors.size)
    val ids = authors.map { case (r, a) =>
      val work = ok(StableIds.crossrefWorkId(r.doi))
      val rawName = derived(a).rawName
      val out = new ByteArrayOutputStream
      Vector("scholarchain.author-mention", "v1", work.value, a.position.toString, rawName)
        .foreach(framed(_, out))
      val expected = "mnt1:" + sha256(out.toByteArray).take(32)
      val id = ok(StableIds.mentionId(work, a.position, rawName)).value
      assertResult(expected, "line " + r.line + " author " + a.position)(id)
      id
    }
    assertResult(47)(ids.distinct.size)
  }
}

private object CrossrefObservedSampleSpec {
  final case class Author(line: Int, position: Int, parts: WObject)
  final case class Rec(line: Int, doi: String, authors: Vector[Author])
}
