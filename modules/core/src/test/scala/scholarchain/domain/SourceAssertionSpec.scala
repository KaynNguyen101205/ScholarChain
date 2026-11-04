package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures._
import Samples._
import scholarchain.domain.WireValue._

/** source-identifier-assertion-v1 (C2 and C4): golden bytes, strict decoding, the stable ID, the
  * normalization table, and the rules that keep every value a provider assertion. Every value is
  * synthetic. Shared test source: it runs in core and core212.
  */
class SourceAssertionSpec extends AnyFunSuite {

  private val codec = SourceIdentifierAssertion

  private val fields = Vector(
    "schemaVersion",
    "assertionId",
    "subjectKind",
    "subjectId",
    "namespace",
    "sourcePath",
    "rawValue",
    "normalizedValue",
    "provenance"
  )

  private val goldens: Vector[(String, SourceIdentifierAssertion)] = Vector(
    "source-identifier-assertion" -> orcidAssertion,
    "source-identifier-assertion-unnormalized" -> magAssertion
  )

  private val nul: String = String.valueOf(0.toChar)
  private val highSurrogate: String = String.valueOf(0xd800.toChar)

  private def derive(
      kind: SourceSubjectKind,
      subject: String,
      ns: IdentifierNamespace,
      path: String,
      raw: String,
      prov: Provenance = oaProv
  ) = codec.derive(kind, subject, ns, path, raw, prov)

  private def subjectFor(kind: SourceSubjectKind): String =
    kind match {
      case SourceSubjectKind.Work        => oaWorkId.value
      case SourceSubjectKind.Mention     => oaMention.value
      case SourceSubjectKind.Institution => oaInstitutionId.value
      case SourceSubjectKind.Topic       => oaTopicId.value
    }

  // ---- golden bytes and strict decoding ----------------------------------------------------------

  goldens.foreach { case (file, sample) =>
    test(file + ": the golden text equals the written sample, byte for byte") {
      assertResult(goldenText(file))(codec.write(sample))
    }

    test(file + ": the golden text decodes to the sample, and write is stable") {
      assertResult(Right(sample))(codec.read(goldenText(file)))
      assertResult(goldenText(file))(codec.write(ok(codec.read(goldenText(file)))))
    }

    test(file + ": the wire field names and their order are frozen") {
      assertResult(fields)(goldenObject(file).fields.map(_._1))
      assert(goldenText(file).startsWith("{\"schemaVersion\":\"source-identifier-assertion-v1\""))
    }

    test(file + ": an unknown key is rejected by name") {
      val result = codec.decode(adding(goldenObject(file), "verified", WBool(true)))
      assert(result.errs.exists(e => e.path == "verified" && e.message == "unknown key"))
    }

    fields.filterNot(_ == "schemaVersion").foreach { key =>
      test(file + ": a missing '" + key + "' is rejected") {
        val result = codec.decode(without(goldenObject(file), key))
        assert(result.errs.exists(e => e.path == key && e.message.contains("missing")), key)
      }
    }

    test(file + ": the schema version is checked first and exactly") {
      Vector("source-identifier-assertion-v2", "source-association-v1", "work-v1", "").foreach {
        v =>
          val doc =
            adding(replacing(goldenObject(file), "schemaVersion", WString(v)), "x", WNull)
          val errors = codec.decode(doc).errs
          assertResult(1)(errors.size)
          assertResult("schemaVersion")(errors.head.path)
      }
      assert(codec.decode(without(goldenObject(file), "schemaVersion")).isLeft)
      assertResult(Vector("source-identifier-assertion-v1"))(codec.supportedSchemaVersions)
    }
  }

  test("a repeated key, a non-object and truncated text are failures, never exceptions") {
    val text = goldenText("source-identifier-assertion")
    assert(
      codec.read(text.replace("{\"schemaVersion\"", "{\"rawValue\":\"x\",\"schemaVersion\"")).isLeft
    )
    assert(codec.read("[]").isLeft)
    assert(codec.read("null").isLeft)
    (0 until text.length).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
  }

  test("an unknown enum value on the wire is a decode failure") {
    val doc = goldenObject("source-identifier-assertion")
    assert(codec.decode(replacing(doc, "namespace", WString("ORCID"))).isLeft)
    assert(codec.decode(replacing(doc, "namespace", WString("openalex"))).isLeft)
    assert(codec.decode(replacing(doc, "subjectKind", WString("RESEARCHER"))).isLeft)
    assert(SourceSubjectKind.parse("RESEARCHER").isLeft)
  }

  // ---- the stable ID ----------------------------------------------------------------------------

  test("the assertion ID is recomputed, and a tampered ID is rejected with the expected value") {
    val doc = goldenObject("source-identifier-assertion")
    val tampered = replacing(doc, "assertionId", WString("sia1:" + "0" * 32))
    val errors = codec.decode(tampered).errs
    assertResult(Vector("assertionId"))(errors.map(_.path))
    assert(errors.head.message.contains(orcidAssertion.assertionId.value))
    assert(codec.decode(replacing(doc, "assertionId", WString("sas1:" + "0" * 32))).isLeft)
  }

  test(
    "location identity: two paths or two snapshots give two IDs; run, producer and policy do not"
  ) {
    val otherPath = ok(
      derive(
        SourceSubjectKind.Mention,
        oaMention.value,
        IdentifierNamespace.Orcid,
        "authorships[0].author.orcid",
        "https://orcid.org/" + adaOrcid
      )
    )
    assert(otherPath.assertionId != orcidAssertion.assertionId)
    assertResult(orcidAssertion.normalizedValue)(otherPath.normalizedValue)

    val snapshot2 = ok(SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-2", "W9000000001"))
    val other = ok(
      derive(
        SourceSubjectKind.Work,
        oaWorkId.value,
        IdentifierNamespace.Mag,
        "ids.mag",
        "9000000001",
        provenance(sources = Vector(snapshot2))
      )
    )
    assert(other.assertionId != magAssertion.assertionId)

    val rerun = ok(
      Provenance.create(
        "another-producer",
        Vector(oaSource),
        None,
        ok(RunId.format(Fixtures.bytes("ffeeddccbbaa99887766554433221100"))),
        Some("another-policy-v9"),
        None,
        None,
        None
      )
    )
    val again =
      ok(
        derive(
          SourceSubjectKind.Work,
          oaWorkId.value,
          IdentifierNamespace.Mag,
          "ids.mag",
          "9000000001",
          rerun
        )
      )
    assertResult(magAssertion.assertionId)(again.assertionId)
    assert(codec.write(again) != codec.write(magAssertion))
  }

  test("the same location with a different value keeps the ID: a visible conflict, no winner") {
    val a =
      ok(derive(SourceSubjectKind.Work, oaWorkId.value, IdentifierNamespace.Mag, "ids.mag", "1"))
    val b =
      ok(derive(SourceSubjectKind.Work, oaWorkId.value, IdentifierNamespace.Mag, "ids.mag", "2"))
    assertResult(a.assertionId)(b.assertionId)
    assert(a != b)
  }

  // ---- normalization ------------------------------------------------------------------------------

  test("the normalization table, one row per namespace") {
    import IdentifierNamespace._
    val n = SourceIdentifierNormalization.normalize _
    assertResult(Some("10.1145/abc.1"))(n(Doi, "https://doi.org/10.1145/ABC.1"))
    assertResult(Some("10.1145/abc.1"))(n(Doi, "10.1145/abc.1"))
    assertResult(None)(n(Doi, "https://example.invalid/landing-page"))
    assertResult(None)(n(Doi, "10.1145"))
    assertResult(Some(adaOrcid))(n(IdentifierNamespace.Orcid, "https://orcid.org/" + adaOrcid))
    assertResult(Some(adaOrcid))(n(IdentifierNamespace.Orcid, adaOrcid))
    assertResult(None)(n(IdentifierNamespace.Orcid, "0000-0002-1825-0098"))
    assertResult(None)(n(IdentifierNamespace.Orcid, "http://orcid.org/" + adaOrcid))
    assertResult(None)(n(IdentifierNamespace.Orcid, " " + adaOrcid))
    assertResult(None)(
      n(IdentifierNamespace.Orcid, "https://fixture.invalid/orcid/9999-9999-9999-0001")
    )
    assertResult(None)(n(IdentifierNamespace.Orcid, "0000-0000-0000-001x"))
    assertResult(Some("0000-0000-0000-001X"))(n(IdentifierNamespace.Orcid, "0000-0000-0000-001X"))
    assertResult(Some("A9000000001"))(n(OpenAlexAuthor, "https://openalex.org/A9000000001"))
    assertResult(None)(n(OpenAlexAuthor, "https://openalex.org/A9999999999"))
    assertResult(None)(n(OpenAlexAuthor, "null"))
    assertResult(None)(n(OpenAlexAuthor, "fixture-openalex:A9000000001"))
    assertResult(None)(n(OpenAlexAuthor, "W9000000001"))
    assertResult(Some("W9000000001"))(n(OpenAlexWork, "https://openalex.org/W9000000001"))
    assertResult(None)(n(OpenAlexWork, "fixture-openalex:W9000000001"))
    assertResult(Some("I9000000001"))(n(OpenAlexInstitution, "I9000000001"))
    assertResult(None)(n(OpenAlexInstitution, "T9000000001"))
    assertResult(Some("T9000000001"))(n(OpenAlexTopic, "https://openalex.org/T9000000001"))
    Vector(Mag, Pmid, Pmcid, Ror, OpenAlexIdsOther).foreach { ns =>
      assertResult(None, ns)(n(ns, "https://ror.org/00000000"))
      assertResult(None, ns)(n(ns, "9000000001"))
    }
    IdentifierNamespace.values.foreach(ns => assertResult(None)(n(ns, null)))
    assertResult(None)(n(null, "x"))
    assertResult("source-identifier-normalization-v1")(SourceIdentifierNormalization.Version)
  }

  test("normalizedValue must equal the recomputed value, null included") {
    val mag = goldenObject("source-identifier-assertion-unnormalized")
    val invented = codec.decode(replacing(mag, "normalizedValue", WString("9000000001"))).errs
    assertResult(Vector("normalizedValue"))(invented.map(_.path))
    val orcid = goldenObject("source-identifier-assertion")
    val dropped = codec.decode(replacing(orcid, "normalizedValue", WNull)).errs
    assertResult(Vector("normalizedValue"))(dropped.map(_.path))
    val other = codec.decode(replacing(orcid, "normalizedValue", WString("0000-0001-5109-3700")))
    assertResult(Vector("normalizedValue"))(other.errs.map(_.path))
  }

  test("a value that does not normalize is still asserted, with normalizedValue null") {
    val bad = ok(
      derive(
        SourceSubjectKind.Mention,
        oaMention.value,
        IdentifierNamespace.Orcid,
        "authorships[0].raw_orcid",
        "0000-0002-1825-0098"
      )
    )
    assertResult(None)(bad.normalizedValue)
    assertResult("0000-0002-1825-0098")(bad.rawValue)
    val sentinel = ok(
      derive(
        SourceSubjectKind.Mention,
        oaMention.value,
        IdentifierNamespace.OpenAlexAuthor,
        "authorships[0].author.id",
        "https://openalex.org/A9999999999"
      )
    )
    assertResult(None)(sentinel.normalizedValue)
  }

  // ---- rawValue ----------------------------------------------------------------------------------

  private def raw(value: String) =
    derive(
      SourceSubjectKind.Work,
      oaWorkId.value,
      IdentifierNamespace.OpenAlexIdsOther,
      "ids.other",
      value
    )

  test("rawValue is kept exactly: spaces and decomposed text are not trimmed or normalized") {
    Vector(" 9000000001", "9000000001 ", "é", " x", "x y").foreach { value =>
      val a = ok(raw(value))
      assertResult(value)(a.rawValue)
      assertResult(value)(ok(codec.read(codec.write(a))).rawValue)
    }
    assertResult(Right("x" * 512))(raw("x" * 512).map(_.rawValue))
  }

  test("rawValue rejects blank, over-long, control and unpaired-surrogate text") {
    Vector("", " ", "\t", "\n").foreach { value =>
      assert(
        raw(value).errs.exists(e => e.path == "rawValue" && e.message.contains("blank")),
        value
      )
    }
    assert(raw("x" * 513).errs.exists(e => e.path == "rawValue" && e.message.contains("512")))
    Vector(adaOrcid + "\n", "a" + nul + "b", "a\tb", "x\u0085").foreach { value =>
      assert(raw(value).errs.exists(e => e.path == "rawValue" && e.message.contains("control")))
    }
    assert(raw("a" + highSurrogate).errs.exists(_.message.contains("surrogate")))
    assert(raw(null).isLeft)
  }

  // ---- sourcePath ---------------------------------------------------------------------------------

  test("sourcePath accepts the grammar") {
    Vector(
      "id",
      "ids.mag",
      "ids.some_other-key",
      "authorships[0].author.observed_orcids[2]",
      "authorships[999999999].institutions[10].ror",
      "_x",
      "a[0][1]",
      "K" * 64
    ).foreach(p => assert(SourcePath.problem(p).isEmpty, p))
    val longest = ("k" * 63 + ".") * 7 + "k" * 64
    assertResult(512)(longest.length)
    assert(SourcePath.isValid(longest))
    assert(!SourcePath.isValid(longest + "k"))
  }

  test("sourcePath rejects everything else, and never repeats the input") {
    Vector(
      "",
      ".a",
      "a.",
      "a..b",
      "a[0",
      "a[]",
      "a[01]",
      "a[-1]",
      "a[1000000000]",
      "[0]",
      "a.[0]",
      "0a",
      "-a",
      "a b",
      "a/b",
      "authorships.0",
      "aé",
      "K" * 65,
      "a." * 256 + "a"
    ).foreach { p =>
      val problem = SourcePath.problem(p)
      assert(problem.isDefined, p)
      if (p.length > 2) assert(!problem.get.contains(p), p)
    }
    assert(SourcePath.problem(null).isDefined)
    assert(raw("x").isRight)
    assert(
      derive(SourceSubjectKind.Work, oaWorkId.value, IdentifierNamespace.Mag, "ids..mag", "1").errs
        .exists(_.path == "sourcePath")
    )
  }

  test("lastIndex reads the final array index only") {
    assertResult(Some(2))(SourcePath.lastIndex("topics[2]"))
    assertResult(Some(0))(SourcePath.lastIndex("authorships[1].institutions[0]"))
    assertResult(Some(7))(SourcePath.lastIndex("a[3][7]"))
    assertResult(None)(SourcePath.lastIndex("primary_topic"))
    assertResult(None)(SourcePath.lastIndex("topics[2].id"))
    assertResult(None)(SourcePath.lastIndex("topics[02]"))
    assertResult(None)(SourcePath.lastIndex(null))
  }

  // ---- subjects ----------------------------------------------------------------------------------

  test("the namespace and subject table is closed, with fallbacks only where stated") {
    import IdentifierNamespace._
    val Work = SourceSubjectKind.Work
    val Mention = SourceSubjectKind.Mention
    val InstitutionKind = SourceSubjectKind.Institution
    val TopicKind = SourceSubjectKind.Topic
    val expected: Map[IdentifierNamespace, Set[SourceSubjectKind]] = Map(
      Doi -> Set(Work),
      OpenAlexWork -> Set(Work),
      Mag -> Set(Work),
      Pmid -> Set(Work),
      Pmcid -> Set(Work),
      OpenAlexIdsOther -> Set(Work),
      OpenAlexAuthor -> Set(Mention),
      IdentifierNamespace.Orcid -> Set(Mention),
      OpenAlexInstitution -> Set(InstitutionKind, Mention),
      Ror -> Set(InstitutionKind, Mention),
      OpenAlexTopic -> Set(TopicKind, Work)
    )
    assertResult(IdentifierNamespace.values.toSet)(expected.keySet)
    for (ns <- IdentifierNamespace.values; kind <- SourceSubjectKind.values) {
      val allowed = expected(ns).contains(kind)
      assertResult(allowed, ns.wire + " on " + kind.wire)(IdentifierNamespace.allows(ns, kind))
      // A raw value that normalizes in no namespace, so only the table decides.
      val result = derive(kind, subjectFor(kind), ns, "ids.x", "not-normalizable")
      assertResult(allowed, ns.wire + " on " + kind.wire + ": " + result)(result.isRight)
    }
  }

  test("a fallback subject is only for an entity ID that does not normalize") {
    val institutionFallback = derive(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.OpenAlexInstitution,
      "authorships[0].institutions[0].id",
      "https://openalex.org/I9000000001"
    )
    assert(institutionFallback.errs.exists(_.path == "subjectKind"))
    assert(
      derive(
        SourceSubjectKind.Mention,
        oaMention.value,
        IdentifierNamespace.OpenAlexInstitution,
        "authorships[0].institutions[0].id",
        "https://openalex.org/I-not-an-id"
      ).isRight
    )
    assert(
      derive(
        SourceSubjectKind.Work,
        oaWorkId.value,
        IdentifierNamespace.OpenAlexTopic,
        "topics[0].id",
        "T9000000001"
      ).errs.exists(_.path == "subjectKind")
    )
    assert(
      derive(
        SourceSubjectKind.Mention,
        oaMention.value,
        IdentifierNamespace.Ror,
        "authorships[0].institutions[0].ror",
        "https://ror.org/00000000"
      ).isRight
    )
  }

  test("a WORK subject is the asserting record's own work, in the OpenAlex grammar") {
    val otherWork = derive(
      SourceSubjectKind.Work,
      "openalex:W9000000002",
      IdentifierNamespace.Mag,
      "ids.mag",
      "1"
    )
    assert(otherWork.errs.exists(e => e.path == "subjectId" && e.message.contains(oaWorkId.value)))
    val fixtureSource =
      ok(
        SourceRef.create(
          SourceType.OpenAlex,
          "synthetic-snapshot-1",
          "fixture-openalex:W9000000001"
        )
      )
    val fixture = derive(
      SourceSubjectKind.Work,
      "openalex:fixture-openalex:W9000000001",
      IdentifierNamespace.Mag,
      "ids.mag",
      "1",
      provenance(sources = Vector(fixtureSource))
    )
    assert(fixture.errs.exists(_.path == "subjectId"))
  }

  test("subject IDs are typed by kind and use the OpenAlex letter of that kind") {
    def subject(kind: SourceSubjectKind, id: String, ns: IdentifierNamespace) =
      derive(kind, id, ns, "ids.x", "not-normalizable")
    import IdentifierNamespace._
    assert(
      subject(SourceSubjectKind.Institution, "openalex:A9000000001", Ror).errs.exists(e =>
        e.path == "subjectId" && e.message.contains("author ID")
      )
    )
    assert(subject(SourceSubjectKind.Institution, "openalex:https://openalex.org/I1", Ror).isLeft)
    assert(subject(SourceSubjectKind.Topic, "openalex:W9000000001", OpenAlexTopic).isLeft)
    assert(subject(SourceSubjectKind.Institution, "ror:synthetic-institution-1", Ror).isRight)
    assert(subject(SourceSubjectKind.Mention, oaWorkId.value, IdentifierNamespace.Orcid).isLeft)
    assert(
      subject(SourceSubjectKind.Mention, "orcid:" + adaOrcid, IdentifierNamespace.Orcid).isLeft
    )
    assert(subject(SourceSubjectKind.Mention, r2.value, IdentifierNamespace.Orcid).isLeft)
    assert(subject(SourceSubjectKind.Mention, null, IdentifierNamespace.Orcid).isLeft)
  }

  // ---- provenance --------------------------------------------------------------------------------

  test("provenance names exactly one dataset source record, with no pointer") {
    def withProv(p: Provenance) =
      derive(SourceSubjectKind.Work, oaWorkId.value, IdentifierNamespace.Mag, "ids.mag", "1", p)
    val second = ok(SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-1", "W9000000002"))
    assert(withProv(provenance(sources = Vector(oaSource, second))).isLeft)
    assert(withProv(provenance(sources = Vector(), pointer = Some("pointer:x"))).isLeft)
    assert(withProv(provenance(sources = Vector(oaSource), pointer = Some("pointer:x"))).isLeft)
    Vector(SourceType.Orcid, SourceType.ScholarchainDerived, SourceType.UserQuery).foreach { t =>
      val src = ok(SourceRef.create(t, "synthetic-snapshot-1", "W9000000001"))
      assert(withProv(provenance(sources = Vector(src))).isLeft, t.wire)
    }
    assert(withProv(null).isLeft)
    // Decoding applies the same rule.
    val doc = goldenObject("source-identifier-assertion-unnormalized")
    val pointer = replacing(
      field(doc, "provenance").asInstanceOf[WObject],
      "sourcesPointer",
      WString("pointer:x")
    )
    assert(
      codec
        .decode(replacing(doc, "provenance", pointer))
        .errs
        .exists(_.path.startsWith("provenance"))
    )
  }

  test("a null argument is a Left, never an exception") {
    assert(
      codec.derive(null, oaWorkId.value, IdentifierNamespace.Mag, "ids.mag", "1", oaProv).isLeft
    )
    assert(
      codec.derive(SourceSubjectKind.Work, oaWorkId.value, null, "ids.mag", "1", oaProv).isLeft
    )
    assert(
      codec
        .derive(SourceSubjectKind.Work, oaWorkId.value, IdentifierNamespace.Mag, null, "1", oaProv)
        .isLeft
    )
    assert(
      codec
        .create(null, null, null, null, null, null, null, null)
        .isLeft
    )
    assert(
      StableIds.sourceIdentifierAssertionId(null, "ids.mag", IdentifierNamespace.Mag).isLeft
    )
  }

  // ---- provider assertion only -------------------------------------------------------------------

  test("no wire field or enum value suggests verification, identity, a match or a confidence") {
    val words =
      Vector("verif", "valid", "confirm", "match", "canonical", "identity", "confiden", "trust")
    val names =
      fields ++ IdentifierNamespace.values.map(_.wire) ++ SourceSubjectKind.values.map(_.wire)
    names.foreach { n =>
      words.foreach(w => assert(!n.toLowerCase.contains(w), n))
    }
    assert(!SourceSubjectKind.values.map(_.wire).contains("RESEARCHER"))
  }

  test("an asserted ORCID iD never becomes a researcher ID or an anchor here") {
    // The record holds strings and typed assertion IDs only; nothing in it is a ResearcherId.
    assert(!codec.write(orcidAssertion).contains("\"orcid:"))
    assert(!codec.write(orcidAssertion).contains("scr1:"))
  }

  test("the separate registry lists the two new records; DomainContracts is unchanged") {
    assertResult(Vector("source-identifier-assertion-v1", "source-association-v1"))(
      SourceAssertionContracts.schemaVersions
    )
    assertResult(20)(DomainContracts.records.size)
    assert(!DomainContracts.schemaVersions.exists(_.startsWith("source-")))
  }
}
