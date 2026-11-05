package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, resource}
import scholarchain.domain.WireValue._

/** Phase 4G: the Crossref contract helpers `CrossrefDoi.recordId`, `StableIds.crossrefWorkId`,
  * `CrossrefAuthorName.derive` (`crossref-author-name-v1`) and `CrossrefSnapshot.problem`, plus the
  * mention and assertion IDs a Crossref record gives through the unchanged formulas.
  *
  * The vectors were written, before the Scala code, by the retained independent generator
  * `modules/core/tools/gen_crossref_vectors.py`, which shares no code with the implementation. They
  * are SYNTHETIC inputs only, so every rule checked from them is DEFENSIVE or a synthetic analogue.
  * Exact values of the acquired sample are checked in contractTests against `core`; the property
  * checks on the real sample, in both variants, are `CrossrefObservedSampleSpec`. Shared test
  * source for core and core212.
  */
class CrossrefContractSpec extends AnyFunSuite {

  // ---- reading the vector file ------------------------------------------------------------------

  private val root: WObject =
    Fixtures.parse(resource("domain/crossref-contract-vectors.synthetic.json")) match {
      case o: WObject => o
      case other      => throw new AssertionError("vector file is not an object: " + other)
    }

  private def get(o: WObject, key: String): WireValue =
    o.fields.find(_._1 == key).map(_._2).getOrElse(fail("no field " + key))

  private def str(v: WireValue): String = v match {
    case WString(s) => s; case other => fail("not a string: " + other)
  }

  private def optStr(v: WireValue): Option[String] = v match {
    case WNull      => None
    case WString(s) => Some(s)
    case other      => fail("not a string or null: " + other)
  }

  private def bool(v: WireValue): Boolean = v match {
    case WBool(b) => b; case other => fail("not a boolean: " + other)
  }

  private def objects(key: String): Vector[WObject] = get(root, key) match {
    case WArray(items) =>
      items.map {
        case o: WObject => o
        case other      => fail("not an object: " + other)
      }
    case other => fail("not an array: " + other)
  }

  private def fieldList(o: WObject): Vector[String] = get(o, "fields") match {
    case WArray(items) => items.map(str)
    case other         => fail("not an array: " + other)
  }

  private def label(o: WObject): String = str(get(o, "label"))

  private val TokenMessage =
    "must be a non-empty token with no whitespace or control characters, at most 512 characters"

  private def errorsOf[A](result: Either[Vector[ValidationError], A]): Vector[ValidationError] =
    result match {
      case Left(errors) => errors
      case Right(value) => fail("expected a Left, got " + value)
    }

  // ---- CrossrefDoi.recordId and crossrefWorkId --------------------------------------------------

  test("the vector file is synthetic and names the author-name version") {
    assertResult(WBool(true))(get(root, "synthetic"))
    assertResult(CrossrefAuthorName.Version)(str(get(root, "authorNameVersion")))
    assertResult("crossref-author-name-v1")(CrossrefAuthorName.Version)
  }

  test("recordId: every vector gives its Right value or a Left at $ from its stated step") {
    val vectors = objects("recordId")
    assert(vectors.size >= 30)
    vectors.foreach { v =>
      val name = label(v)
      val raw = optStr(get(v, "raw")).orNull
      val result =
        try CrossrefDoi.recordId(raw)
        catch { case e: Throwable => fail(name + " threw " + e.getClass.getSimpleName) }
      optStr(get(v, "recordId")) match {
        case Some(expected) =>
          assertResult(Right(expected), name)(result)
          assertResult(WNull, name)(get(v, "failsAt"))
        case None =>
          val errors = errorsOf(result)
          assertResult(Vector("$"), name)(errors.map(_.path).distinct)
          val messages = errors.map(_.message)
          str(get(v, "failsAt")) match {
            case "input"   => assertResult(Vector("must not be null"), name)(messages)
            case "token"   => assertResult(Vector(TokenMessage), name)(messages)
            case "lexical" => assert(messages.nonEmpty, name)
            case "wrapper" =>
              assertResult(Vector("must be a bare DOI, without a URL or doi: wrapper"), name)(
                messages
              )
            case "shape" =>
              assertResult(Vector("must have the DOI shape 10.<registrant>/<suffix>"), name)(
                messages
              )
            case "grown" =>
              assertResult(Vector("is longer than 512 characters after case mapping"), name)(
                messages
              )
            case other => fail(name + ": unknown step " + other)
          }
          if (raw != null && raw.length >= 8)
            messages.foreach(m =>
              assert(!m.contains(raw), name + ": the message repeats the input")
            )
      }
    }
  }

  test("recordId: the named DEFENSIVE forms fail at the frozen step") {
    val byLabel = objects("recordId").map(v => label(v) -> v).toMap
    def step(name: String): Option[String] = optStr(get(byLabel(name), "failsAt"))
    Vector(
      "wrapper-https-doi-org",
      "wrapper-http-doi-org",
      "wrapper-https-dx-doi-org",
      "wrapper-http-dx-doi-org",
      "wrapper-doi-scheme",
      "wrapper-upper-case",
      "wrapper-mixed-case-scheme"
    ).foreach(n => assertResult(Some("wrapper"), n)(step(n)))
    Vector(
      "empty",
      "blank-space",
      "leading-space",
      "trailing-space",
      "internal-space",
      "trailing-tab",
      "trailing-nbsp",
      "control-character",
      "token-length-513"
    ).foreach(n => assertResult(Some("token"), n)(step(n)))
    assertResult(Some("grown"))(step("grows-past-512-on-lower-case"))
    assertResult(None)(step("token-length-512"))
    assertResult(512)(str(get(byLabel("token-length-512"), "raw")).length)
    assertResult(513)(str(get(byLabel("token-length-513"), "raw")).length)
    assertResult(512)(str(get(byLabel("grows-past-512-on-lower-case"), "raw")).length)
    // U+0130 lower-cases to i + U+0307 under Locale.ROOT, and the value stays a token.
    assertResult(Right("10.9999/i̇"))(CrossrefDoi.recordId("10.9999/İ"))
  }

  test("recordId: an unpaired surrogate is a Left at $, and no input throws") {
    Vector("10.9999/x\ud800", "10.9999/\udc00x", "\ud800").foreach { bad =>
      val result =
        try CrossrefDoi.recordId(bad)
        catch { case e: Throwable => fail("threw " + e.getClass.getSimpleName) }
      assertResult(Vector(ValidationError("$", "contains an unpaired surrogate")))(errorsOf(result))
    }
  }

  test("recordId: a Right equals the DOI assertion's normalized value, and is a fixed point") {
    (objects("recordId") ++ objects("workIdCollision")).foreach { v =>
      optStr(get(v, "recordId")).foreach { expected =>
        val raw = str(get(v, "raw"))
        assertResult(Some(expected), label(v))(
          SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, raw)
        )
        assertResult(Right(expected), label(v))(CrossrefDoi.recordId(expected))
        assertResult(bool(get(v, "rawDiffersFromRecordId")), label(v))(expected != raw)
      }
    }
  }

  test(
    "crossrefWorkId is crossref:<recordId> through the existing workId, and Left with recordId"
  ) {
    (objects("recordId") ++ objects("workIdCollision")).foreach { v =>
      val name = label(v)
      val raw = optStr(get(v, "raw")).orNull
      optStr(get(v, "workId")) match {
        case Some(expected) =>
          val id = ok(StableIds.crossrefWorkId(raw))
          assertResult(expected, name)(id.value)
          assertResult(ok(StableIds.workId(SourceType.Crossref, str(get(v, "recordId")))), name)(id)
          assertResult(id, name)(ok(WorkId.parse(expected)))
          assert(id.value.startsWith("crossref:"), name)
        case None =>
          assertResult(CrossrefDoi.recordId(raw).swap.toOption, name)(
            StableIds.crossrefWorkId(raw).swap.toOption
          )
      }
    }
  }

  test("crossrefWorkId: a case-only DOI pair collides on one work ID, which hadoop must handle") {
    val pair: Vector[WObject] = objects("workIdCollision")
    assertResult(2)(pair.size)
    val a = pair(0)
    val b = pair(1)
    val rawA = str(get(a, "raw"))
    val rawB = str(get(b, "raw"))
    assert(rawA != rawB)
    assertResult(rawA.toLowerCase(java.util.Locale.ROOT))(rawB.toLowerCase(java.util.Locale.ROOT))
    val idA = ok(StableIds.crossrefWorkId(rawA))
    assertResult(idA)(ok(StableIds.crossrefWorkId(rawB)))
    assertResult(str(get(a, "workId")))(idA.value)
    assertResult(str(get(b, "workId")))(idA.value)
  }

  // ---- CrossrefAuthorName -------------------------------------------------------------------------

  test("the basis is a closed set of four labels") {
    assertResult(Vector("GIVEN_FAMILY", "FAMILY_ONLY", "GIVEN_ONLY", "ORGANIZATION_NAME"))(
      CrossrefAuthorName.Basis.values.map(_.label)
    )
  }

  test("derive: every vector gives its raw name, folded name, basis and nameIgnored, or a Left") {
    val vectors = objects("authorName")
    assert(vectors.size >= 15)
    vectors.foreach { v =>
      val name = label(v)
      assertResult(CrossrefAuthorName.Version, name)(str(get(v, "version")))
      val result =
        try
          CrossrefAuthorName.derive(
            optStr(get(v, "given")),
            optStr(get(v, "family")),
            optStr(get(v, "name"))
          )
        catch { case e: Throwable => fail(name + " threw " + e.getClass.getSimpleName) }
      optStr(get(v, "rawName")) match {
        case Some(rawName) =>
          val n = ok(result)
          assertResult(rawName, name)(n.rawName)
          assertResult(str(get(v, "normalizedName")), name)(n.normalizedName)
          assertResult(str(get(v, "basis")), name)(n.basis.label)
          assertResult(bool(get(v, "nameIgnored")), name)(n.nameIgnored)
          assertResult(Right(n.normalizedName), name)(TextNormalization.folded(n.rawName))
        case None =>
          assertResult(
            Vector(ValidationError("$", "has no present given, family or name part")),
            name
          )(errorsOf(result))
      }
    }
  }

  test("derive: parts are kept exactly as returned, joined by one U+0020") {
    val n = ok(CrossrefAuthorName.derive(Some("  Ada "), Some("Example  Two"), None))
    assertResult("  Ada  Example  Two")(n.rawName)
    assertResult("ada example two")(n.normalizedName)
    val nfd = ok(CrossrefAuthorName.derive(Some("José"), Some("Example"), None))
    assertResult("José Example")(nfd.rawName)
    assertResult("josé example")(nfd.normalizedName)
    val family = ok(CrossrefAuthorName.derive(None, Some("Example Synthetic"), None))
    assertResult(("Example Synthetic", CrossrefAuthorName.Basis.FamilyOnly))(
      (family.rawName, family.basis)
    )
  }

  test("derive: Some(null), an unpaired surrogate or a null Option is a Left at each part") {
    def paths(result: Either[Vector[ValidationError], CrossrefAuthorName]): Vector[String] =
      errorsOf(result).map(_.path)
    assertResult(Vector("given"))(
      paths(CrossrefAuthorName.derive(Some(null), Some("Example"), None))
    )
    assertResult(Vector("family"))(
      paths(CrossrefAuthorName.derive(Some("Ada"), Some("x\ud800"), None))
    )
    assertResult(Vector("name"))(
      paths(CrossrefAuthorName.derive(Some("Ada"), Some("B"), Some(null)))
    )
    assertResult(Vector("given", "family", "name"))(
      paths(CrossrefAuthorName.derive(Some(null), Some("\udc00"), Some("\ud800")))
    )
    assertResult(Vector("given", "name"))(paths(CrossrefAuthorName.derive(null, Some("B"), null)))
    val messages = errorsOf(CrossrefAuthorName.derive(Some(null), Some("x\ud800"), None))
    assertResult(Vector("must not be null", "contains an unpaired surrogate"))(
      messages.map(_.message)
    )
  }

  test("derive: name is used only with no person part, and is otherwise ignored and flagged") {
    val org = ok(CrossrefAuthorName.derive(None, Some(""), Some("Synthetic Consortium")))
    assertResult(CrossrefAuthorName.Basis.OrganizationName)(org.basis)
    assert(!org.nameIgnored)
    val person = ok(CrossrefAuthorName.derive(Some("Ada"), None, Some("Synthetic Consortium")))
    assertResult(("Ada", CrossrefAuthorName.Basis.GivenOnly, true))(
      (person.rawName, person.basis, person.nameIgnored)
    )
  }

  // ---- mention and assertion IDs through the unchanged formulas ---------------------------------

  test("mention IDs: mnt1 of (crossrefWorkId, array index, derived rawName) matches every vector") {
    val vectors = objects("mentionIds")
    assert(vectors.size >= 5)
    vectors.foreach { v =>
      val name = label(v)
      assertResult("scholarchain.author-mention", name)(str(get(v, "tag")))
      assertResult("v1", name)(str(get(v, "schemaVersion")))
      val work = ok(StableIds.crossrefWorkId(str(get(v, "rawDoi"))))
      val derived = ok(
        CrossrefAuthorName.derive(
          optStr(get(v, "given")),
          optStr(get(v, "family")),
          optStr(get(v, "name"))
        )
      )
      assertResult(str(get(v, "basis")), name)(derived.basis.label)
      val fields = fieldList(v)
      assertResult(work.value, name)(fields(0))
      assertResult(derived.rawName, name)(fields(2))
      val position = fields(1).toInt
      assertResult(name, name)(work.value + "#" + position)
      val pre = IdHash.preimage("scholarchain.author-mention", "v1", fields)
      assertResult(str(get(v, "preimageHex")), name)(IdHash.hex(pre))
      assertResult(str(get(v, "sha256")), name)(IdHash.hex(IdHash.sha256(pre)))
      assertResult(str(get(v, "id")), name)(
        ok(StableIds.mentionId(work, position, derived.rawName)).value
      )
    }
  }

  test("mention IDs: one raw name at two positions gives two IDs; the position is the index") {
    val authors =
      objects("mentionIds").filter(v => fieldList(v)(0) == "crossref:10.9999/synthetic.authors")
    assertResult(Vector("0", "1", "2"))(authors.map(v => fieldList(v)(1)))
    assertResult(fieldList(authors(0))(2))(fieldList(authors(2))(2))
    assert(str(get(authors(0), "id")) != str(get(authors(2), "id")))
  }

  private def provenance(src: SourceRef): Provenance =
    ok(
      Provenance.create(
        "synthetic.fixture-producer",
        Vector(src),
        None,
        Samples.runId,
        Some(Samples.policy),
        None,
        None,
        None
      )
    )

  test(
    "assertion IDs: sia1 with source CROSSREF, the snapshot and the record ID matches every vector"
  ) {
    val vectors = objects("assertionIds")
    assert(vectors.size >= 5)
    vectors.foreach { v =>
      val name = label(v)
      val snapshot = str(get(v, "snapshot"))
      assertResult(None, name)(CrossrefSnapshot.problem(snapshot))
      assertResult("CROSSREF", name)(str(get(v, "sourceType")))
      val src = ok(SourceRef.create(SourceType.Crossref, snapshot, str(get(v, "recordId"))))
      val namespace = IdentifierNamespace.values
        .find(_.wire == str(get(v, "namespace")))
        .getOrElse(fail("no namespace"))
      val path = str(get(v, "sourcePath"))
      assertResult(
        Vector("CROSSREF", snapshot, src.recordId, path, namespace.wire),
        name
      )(fieldList(v))
      val pre = IdHash.preimage("scholarchain.source-identifier-assertion", "v1", fieldList(v))
      assertResult(str(get(v, "preimageHex")), name)(IdHash.hex(pre))
      assertResult(str(get(v, "id")), name)(
        ok(StableIds.sourceIdentifierAssertionId(src, path, namespace)).value
      )
      val raw = str(get(v, "rawValue"))
      assertResult(optStr(get(v, "normalizedValue")), name)(
        SourceIdentifierNormalization.normalize(namespace, raw)
      )
    }
  }

  test("assertion IDs: the DOI assertion is valid on the record's own crossref work") {
    objects("assertionIds").filter(v => str(get(v, "namespace")) == "doi").foreach { v =>
      val name = label(v)
      val raw = str(get(v, "rawValue"))
      val recordId = ok(CrossrefDoi.recordId(raw))
      assertResult(str(get(v, "recordId")), name)(recordId)
      val src = ok(SourceRef.create(SourceType.Crossref, str(get(v, "snapshot")), recordId))
      val work = ok(StableIds.crossrefWorkId(raw))
      val assertion = ok(
        SourceIdentifierAssertion.derive(
          SourceSubjectKind.Work,
          work.value,
          IdentifierNamespace.Doi,
          "DOI",
          raw,
          provenance(src)
        )
      )
      assertResult(raw, name)(assertion.rawValue)
      assertResult(Some(recordId), name)(assertion.normalizedValue)
      assertResult(str(get(v, "id")), name)(assertion.assertionId.value)
    }
  }

  // ---- CrossrefSnapshot ---------------------------------------------------------------------------

  test("snapshot: every vector is valid, a batch ID, malformed, or null as stated") {
    val vectors = objects("snapshot")
    assert(vectors.size >= 15)
    val malformed = "must be crossref-doi-cohort-YYYY-MM-DD, with ASCII digits"
    vectors.foreach { v =>
      val name = label(v)
      val value = optStr(get(v, "value")).orNull
      val expected = str(get(v, "outcome")) match {
        case "valid"     => None
        case "batch"     => Some("is a batch ID, not a snapshot label")
        case "malformed" => Some(malformed)
        case "null"      => Some("must not be null")
        case other       => fail(name + ": unknown outcome " + other)
      }
      assertResult(expected, name)(CrossrefSnapshot.problem(value))
      assertResult(expected.isEmpty, name)(CrossrefSnapshot.isValid(value))
    }
  }

  test("snapshot: the frozen 4G label is valid and its batch ID is refused as a batch ID") {
    assertResult(None)(CrossrefSnapshot.problem("crossref-doi-cohort-2026-11-04"))
    assertResult(Some("is a batch ID, not a snapshot label"))(
      CrossrefSnapshot.problem("crossref-doi-cohort-2026-11-04-b1")
    )
    assertResult("crossref-doi-cohort-")(CrossrefSnapshot.Prefix)
  }
}
