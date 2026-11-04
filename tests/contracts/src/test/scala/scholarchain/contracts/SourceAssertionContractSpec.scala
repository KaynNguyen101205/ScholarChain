package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent contract tests for source-identifier-assertion-v1 and source-association-v1 (Phase
// 4C, work order 4C-TEST-CONTRACTS-1). Build variant: contractTests, Scala 3, against `core` only.
//
// Expected values come from contracts/source-assertion-vectors.independent.json, written by
// tests/contracts/tools/gen_source_assertion_vectors.py (python3 -I, standard library only). That
// script implements the frozen design (phase-4c 08 section 1 and 03 sections 1 to 7) and shares no
// code with modules/core or with the domain-engineer's generator and goldens. Every test goes
// through the public core API. A failing test here marks a defect in core, owned by
// domain-engineer, and is left in place.
class SourceAssertionContractSpec extends AnyFunSuite {

  private val resource = "contracts/source-assertion-vectors.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(resource))

  private def section(name: String): Seq[ujson.Value] = doc(name).arr.toSeq

  /** Space-separated UTF-16 code units in hex, so unpaired surrogates survive the JSON file. */
  private def units(v: ujson.Value): String = {
    val text = v.str
    if (text.isEmpty) ""
    else {
      val sb = new java.lang.StringBuilder
      text.split(" ").foreach(h => sb.append(Integer.parseInt(h, 16).toChar))
      sb.toString
    }
  }

  private def optUnits(v: ujson.Value): Option[String] = if (v.isNull) None else Some(units(v))

  private def optInt(v: ujson.Value): Option[Int] = if (v.isNull) None else Some(v.num.toInt)

  private def name(v: ujson.Value): String = v("name").str

  private val constants = doc("constants")
  private val sourceType: SourceType = rightE(SourceType.parse(constants("sourceType").str))
  private val snapshot = constants("snapshot").str
  private val recordId = constants("recordId").str
  private val workId = constants("workId").str
  private val runId: RunId = right(RunId.parse(constants("runId").str))
  private val producer = constants("producer").str
  private val policy = constants("policy").str

  private val institution = "openalex:I7000000005"
  private val topic = "openalex:T7000000009"
  private val mention = "mnt1:" + "ab" * 16

  private def src(
      st: SourceType = sourceType,
      snap: String = snapshot,
      rec: String = recordId
  ): SourceRef = right(SourceRef.create(st, snap, rec))

  private def prov(
      sources: Vector[SourceRef] = Vector(src()),
      pointer: Option[String] = None,
      run: RunId = runId,
      prod: String = producer,
      pol: String = policy
  ): Provenance = right(Provenance.create(prod, sources, pointer, run, Some(pol), None, None, None))

  private def ns(wire: String): IdentifierNamespace = rightE(IdentifierNamespace.parse(wire))
  private def subj(wire: String): SourceSubjectKind = rightE(SourceSubjectKind.parse(wire))
  private def kind(wire: String): SourceAssociationKind = rightE(SourceAssociationKind.parse(wire))

  private def subjectIdFor(s: SourceSubjectKind): String =
    s match {
      case SourceSubjectKind.Work        => workId
      case SourceSubjectKind.Mention     => mention
      case SourceSubjectKind.Institution => institution
      case SourceSubjectKind.Topic       => topic
    }

  private lazy val records = section("records")
  private def recordsOf(codec: String): Seq[ujson.Value] = records.filter(_("codec").str == codec)
  private lazy val assertionRecords = recordsOf("SourceIdentifierAssertion")
  private lazy val associationRecords = recordsOf("SourceAssociation")
  private def recordText(n: String): String = records.find(name(_) == n).get("text").str

  private def readA(text: String) = SourceIdentifierAssertion.read(text)
  private def readS(text: String) = SourceAssociation.read(text)

  private def hasPath(errors: Vector[ValidationError], key: String): Boolean =
    errors.exists(e => e.path == key || e.path.endsWith("." + key) || e.path.startsWith(key))

  private def flipLastHex(id: String): String = {
    val last = id.last
    id.dropRight(1) + (if (last == '0') '1' else '0')
  }

  private val assertionKeys = Vector(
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
  private val associationKeys = Vector(
    "schemaVersion",
    "associationId",
    "kind",
    "fromId",
    "toId",
    "sourcePath",
    "sourceIndex",
    "score",
    "provenance"
  )

  // ---- the vector file ----------------------------------------------------------------------------

  test("the vector file is present once, synthetic, and holds every section at its size") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assert(doc("synthetic").bool)
    assertResult("4C-TEST-CONTRACTS-1")(doc("workOrder").str)
    val sizes = Map(
      "stableIds" -> 30,
      "normalization" -> 73,
      "openAlexEntity" -> 35,
      "rawValue" -> 31,
      "sourcePath" -> 45,
      "scoreText" -> 42,
      "subjectTable" -> 44,
      "records" -> 28
    )
    sizes.foreach { case (k, n) => assertResult(n, k)(section(k).size) }
    assertResult(20)(assertionRecords.size)
    assertResult(8)(associationRecords.size)
  }

  // ---- stable IDs ---------------------------------------------------------------------------------

  test("IdHash frames each sia1/sas1 preimage exactly as the independent script does") {
    section("stableIds").foreach { v =>
      val fields = Vector(
        v("sourceType").str,
        v("snapshot").str,
        v("recordId").str,
        v("sourcePath").str,
        v("label").str
      )
      val pre = IdHash.preimage(v("tag").str, "v1", fields)
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assert(v("id").str.endsWith(":" + IdHash.digest128(pre)), name(v))
    }
  }

  test("StableIds.sourceIdentifierAssertionId and sourceAssociationId equal every vector") {
    section("stableIds").foreach { v =>
      val ref =
        src(rightE(SourceType.parse(v("sourceType").str)), v("snapshot").str, v("recordId").str)
      val path = v("sourcePath").str
      val got = v("family").str match {
        case "assertion" =>
          right(StableIds.sourceIdentifierAssertionId(ref, path, ns(v("label").str)), name(v)).value
        case "association" =>
          right(StableIds.sourceAssociationId(ref, path, kind(v("label").str)), name(v)).value
      }
      assertResult(v("id").str, name(v))(got)
      assertResult(37, name(v))(got.length)
    }
  }

  test("every stable-ID vector is distinct: paths, snapshots, namespaces, kinds and framing") {
    val ids = section("stableIds").map(v => name(v) -> v("id").str).toMap
    def differ(a: String, b: String): Unit = assert(ids(a) != ids(b), s"$a vs $b")
    differ("assertion-path-doi", "assertion-path-ids-doi")
    differ("assertion-snapshot-a", "assertion-snapshot-b")
    differ("assertion-ror-under-authorship-0", "assertion-ror-under-authorship-1")
    differ("assertion-framing-ab-c", "assertion-framing-a-bc")
    differ("association-snapshot-a", "association-snapshot-b")
    differ("association-path-topics-1", "association-path-topics-10")
    assertResult(11)(ids.keys.count(_.startsWith("assertion-ns-")))
    assertResult(11)(ids.filter(_._1.startsWith("assertion-ns-")).values.toSet.size)
    assertResult(3)(ids.filter(_._1.startsWith("association-kind-")).values.toSet.size)
    assertResult(ids.size)(ids.values.toSet.size)
    assert(ids.filter(_._1.startsWith("assertion")).values.forall(_.startsWith("sia1:")))
    assert(ids.filter(_._1.startsWith("association")).values.forall(_.startsWith("sas1:")))
  }

  test("the ID ignores runId, producer and policyVersion; the records differ only in provenance") {
    val provs = Vector(
      prov(),
      prov(run = right(RunId.parse("run-" + "0" * 32))),
      prov(prod = "AnotherProducer"),
      prov(pol = "openalex-slice-v9")
    )
    val as = provs.map { p =>
      right(
        SourceIdentifierAssertion.derive(
          SourceSubjectKind.Work,
          workId,
          IdentifierNamespace.Mag,
          "ids.mag",
          "123",
          p
        )
      )
    }
    assertResult(1)(as.map(_.assertionId).distinct.size)
    assertResult(4)(as.map(SourceIdentifierAssertion.write).distinct.size)
    val ss = provs.map { p =>
      right(
        SourceAssociation.derive(
          SourceAssociationKind.WorkTopic,
          workId,
          topic,
          "topics[1]",
          Some("0.5"),
          p
        )
      )
    }
    assertResult(1)(ss.map(_.associationId).distinct.size)
    assertResult(4)(ss.map(SourceAssociation.write).distinct.size)
  }

  test("the ID ignores rawValue, subject and score, and changes with snapshot, record and path") {
    def aid(raw: String, path: String = "ids.mag", p: Provenance = prov()) =
      right(
        SourceIdentifierAssertion.derive(
          SourceSubjectKind.Work,
          right(StableIds.workId(SourceType.OpenAlex, p.sources.head.recordId)).value,
          IdentifierNamespace.Mag,
          path,
          raw,
          p
        )
      ).assertionId
    assertResult(aid("1"))(aid("2"))
    assert(aid("1") != aid("1", "ids.mag2"))
    assert(aid("1") != aid("1", p = prov(Vector(src(snap = "snap-other")))))
    assert(aid("1") != aid("1", p = prov(Vector(src(rec = "W7000000002")))))
    val m1 = right(
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Mention,
        mention,
        IdentifierNamespace.Orcid,
        "authorships[0].author.orcid",
        "0000-0002-1825-0097",
        prov()
      )
    )
    val m2 = right(
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Mention,
        "mnt1:" + "cd" * 16,
        IdentifierNamespace.Orcid,
        "authorships[0].author.orcid",
        "x-not-an-orcid",
        prov()
      )
    )
    assertResult(m1.assertionId)(m2.assertionId)
    def sid(score: Option[String]) =
      right(
        SourceAssociation.derive(
          SourceAssociationKind.WorkTopic,
          workId,
          topic,
          "topics[0]",
          score,
          prov()
        )
      ).associationId
    assertResult(sid(None))(sid(Some("1.0")))
    assertResult(sid(None))(sid(Some("0.25")))
  }

  // ---- full records -------------------------------------------------------------------------------

  test("every independent record reads, writes back byte for byte, and carries the expected ID") {
    assertionRecords.foreach { v =>
      val text = v("text").str
      val rec = right(readA(text), name(v))
      assertResult(text, name(v))(SourceIdentifierAssertion.write(rec))
      assertResult(v("id").str, name(v))(rec.assertionId.value)
      assertResult(v("normalizedValue").strOpt, name(v))(rec.normalizedValue)
      assertResult("source-identifier-assertion-v1")(rec.schemaVersion)
    }
    associationRecords.foreach { v =>
      val text = v("text").str
      val rec = right(readS(text), name(v))
      assertResult(text, name(v))(SourceAssociation.write(rec))
      assertResult(v("id").str, name(v))(rec.associationId.value)
      assertResult(optInt(v("sourceIndex")), name(v))(rec.sourceIndex)
      assertResult("source-association-v1")(rec.schemaVersion)
    }
  }

  test("derive rebuilds every independent record exactly from its producer inputs") {
    assertionRecords.foreach { v =>
      val r = right(readA(v("text").str), name(v))
      val d = right(
        SourceIdentifierAssertion.derive(
          r.subjectKind,
          r.subjectId,
          r.namespace,
          r.sourcePath,
          r.rawValue,
          r.provenance
        ),
        name(v)
      )
      assertResult(v("text").str, name(v))(SourceIdentifierAssertion.write(d))
    }
    associationRecords.foreach { v =>
      val r = right(readS(v("text").str), name(v))
      val d = right(
        SourceAssociation.derive(r.kind, r.fromId, r.toId, r.sourcePath, r.score, r.provenance),
        name(v)
      )
      assertResult(v("text").str, name(v))(SourceAssociation.write(d))
    }
  }

  // ---- ID recompute and tamper --------------------------------------------------------------------

  test("a tampered assertionId or associationId is rejected and the expected ID is named") {
    assertionRecords.foreach { v =>
      val id = v("id").str
      val errors = left(readA(replaceOnce(v("text").str, id, flipLastHex(id))), name(v))
      assert(hasPath(errors, "assertionId"), messages(errors))
      assert(messages(errors).contains(id), messages(errors))
    }
    associationRecords.foreach { v =>
      val id = v("id").str
      val errors = left(readS(replaceOnce(v("text").str, id, flipLastHex(id))), name(v))
      assert(hasPath(errors, "associationId"), messages(errors))
      assert(messages(errors).contains(id), messages(errors))
    }
  }

  test("changing any ID input without recomputing the ID is rejected") {
    val mag = recordText("a-work-mag")
    val cases = Vector(
      "path" -> replaceOnce(mag, "\"sourcePath\":\"ids.mag\"", "\"sourcePath\":\"ids.mag2\""),
      "namespace" -> replaceOnce(mag, "\"namespace\":\"mag\"", "\"namespace\":\"pmid\""),
      "snapshot" -> replaceOnce(mag, "\"snapshot\":\"" + snapshot + "\"", "\"snapshot\":\"snap-x\"")
    )
    cases.foreach { case (what, text) =>
      val errors = left(readA(text), what)
      assert(hasPath(errors, "assertionId"), what + ": " + messages(errors))
    }
    val recordChanged = replaceOnce(
      replaceOnce(mag, "\"recordId\":\"" + recordId + "\"", "\"recordId\":\"W7000000002\""),
      "\"subjectId\":\"" + workId + "\"",
      "\"subjectId\":\"openalex:W7000000002\""
    )
    assert(hasPath(left(readA(recordChanged)), "assertionId"))
    val topicText = recordText("s-work-topic-1-0")
    val sCases = Vector(
      "path" -> replaceOnce(
        topicText,
        "\"sourcePath\":\"topics[0]\"",
        "\"sourcePath\":\"topics[1]\""
      )
        .replace("\"sourceIndex\":0", "\"sourceIndex\":1"),
      "kind" -> replaceOnce(
        topicText,
        "\"kind\":\"WORK_TOPIC\"",
        "\"kind\":\"WORK_PRIMARY_TOPIC\""
      ),
      "snapshot" -> replaceOnce(
        topicText,
        "\"snapshot\":\"" + snapshot + "\"",
        "\"snapshot\":\"snap-x\""
      )
    )
    sCases.foreach { case (what, text) =>
      val errors = left(readS(text), what)
      assert(hasPath(errors, "associationId"), what + ": " + messages(errors))
    }
  }

  test("changing runId, producer, policyVersion, rawValue or score keeps the same valid ID") {
    val mag = recordText("a-work-mag")
    Vector(
      replaceOnce(mag, runId.value, "run-" + "1" * 32),
      replaceOnce(mag, "\"producer\":\"" + producer + "\"", "\"producer\":\"OtherJob\""),
      replaceOnce(mag, "\"policyVersion\":\"" + policy + "\"", "\"policyVersion\":\"p-v2\""),
      replaceOnce(mag, "\"rawValue\":\"2741809807\"", "\"rawValue\":\"999\"")
    ).foreach(t => right(readA(t), t))
    val topicText = recordText("s-work-topic-1-0")
    right(readS(replaceOnce(topicText, "\"score\":\"1.0\"", "\"score\":\"0.125\"")))
    right(readS(replaceOnce(topicText, "\"score\":\"1.0\"", "\"score\":null")))
  }

  test("an ID of the wrong prefix, case or length is rejected at decode") {
    val mag = recordText("a-work-mag")
    val id = right(readA(mag)).assertionId.value
    val hex = id.drop(5)
    Vector(
      "sas1:" + hex,
      "sia2:" + hex,
      "sia1:" + hex.toUpperCase,
      "sia1:" + hex.dropRight(1),
      "sia1:" + hex + "0",
      hex
    ).foreach(bad => left(readA(replaceOnce(mag, id, bad)), bad))
    val topicText = recordText("s-work-topic-1-0")
    val sid = right(readS(topicText)).associationId.value
    left(readS(replaceOnce(topicText, sid, "sia1:" + sid.drop(5))))
  }

  // ---- subject kind and namespace table -----------------------------------------------------------

  test("the namespace and subject enums have exactly the specified wire values") {
    assertResult(
      Vector(
        "doi",
        "openalex-work",
        "mag",
        "pmid",
        "pmcid",
        "openalex-ids-other",
        "openalex-author",
        "orcid",
        "openalex-institution",
        "ror",
        "openalex-topic"
      ).sorted
    )(IdentifierNamespace.values.map(_.wire).sorted)
    assertResult(Vector("INSTITUTION", "MENTION", "TOPIC", "WORK"))(
      SourceSubjectKind.values.map(_.wire).sorted
    )
    assertResult(Vector("MENTION_INSTITUTION", "WORK_PRIMARY_TOPIC", "WORK_TOPIC"))(
      SourceAssociationKind.values.map(_.wire).sorted
    )
    Vector("DOI", "Doi", "openalex", "ids-other", "researcher", "").foreach { bad =>
      assert(IdentifierNamespace.parse(bad).isLeft, bad)
    }
    Vector("RESEARCHER", "work", "VENUE").foreach(bad =>
      assert(SourceSubjectKind.parse(bad).isLeft)
    )
  }

  test("primarySubject, fallbackSubject and allows follow the specified table") {
    section("subjectTable").foreach { t =>
      val n = ns(t("namespace").str)
      val s = subj(t("subject").str)
      val clue = t("namespace").str + "/" + t("subject").str
      assertResult(t("primary").bool, clue)(IdentifierNamespace.primarySubject(n) == s)
      assertResult(t("fallback").bool, clue)(IdentifierNamespace.fallbackSubject(n).contains(s))
      assertResult(t("allowed").bool, clue)(IdentifierNamespace.allows(n, s))
    }
  }

  test(
    "derive accepts exactly the allowed subject and namespace pairs, for a non-normalizing raw"
  ) {
    section("subjectTable").foreach { t =>
      val n = ns(t("namespace").str)
      val s = subj(t("subject").str)
      val clue = t("namespace").str + "/" + t("subject").str
      val result =
        SourceIdentifierAssertion.derive(s, subjectIdFor(s), n, "x.y", "zz-raw-1", prov())
      if (t("allowed").bool) {
        val rec = right(result, clue)
        assertResult(None, clue)(rec.normalizedValue)
      } else {
        val errors = left(result, clue)
        assert(hasPath(errors, "subjectKind"), clue + ": " + messages(errors))
      }
    }
  }

  test("an institution or topic ID that normalizes may not use the fallback subject") {
    Vector(
      (SourceSubjectKind.Mention, IdentifierNamespace.OpenAlexInstitution, "I7000000005"),
      (
        SourceSubjectKind.Mention,
        IdentifierNamespace.OpenAlexInstitution,
        "https://openalex.org/I1"
      ),
      (SourceSubjectKind.Work, IdentifierNamespace.OpenAlexTopic, "T7000000009"),
      (SourceSubjectKind.Work, IdentifierNamespace.OpenAlexTopic, "https://openalex.org/T1")
    ).foreach { case (s, n, raw) =>
      val errors =
        left(SourceIdentifierAssertion.derive(s, subjectIdFor(s), n, "x", raw, prov()), raw)
      assert(hasPath(errors, "subjectKind"), raw + ": " + messages(errors))
    }
    // The primary subject takes the same values, and ROR on the fallback is always allowed.
    right(
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Institution,
        institution,
        IdentifierNamespace.OpenAlexInstitution,
        "x",
        "I7000000005",
        prov()
      )
    )
    right(
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Mention,
        mention,
        IdentifierNamespace.Ror,
        "x",
        "https://ror.org/05contract",
        prov()
      )
    )
  }

  test("openalex-ids-other is WORK only and is never normalized, whatever its raw text") {
    val raws = Vector(
      "Q42",
      "10.5555/abc",
      "https://openalex.org/W1",
      "W7000000001",
      "0000-0002-1825-0097",
      "https://orcid.org/0000-0002-1825-0097",
      "A5016346717"
    )
    raws.foreach { raw =>
      assertResult(None, raw)(
        SourceIdentifierNormalization.normalize(IdentifierNamespace.OpenAlexIdsOther, raw)
      )
      val rec = right(
        SourceIdentifierAssertion.derive(
          SourceSubjectKind.Work,
          workId,
          IdentifierNamespace.OpenAlexIdsOther,
          "ids.other",
          raw,
          prov()
        ),
        raw
      )
      assertResult(None, raw)(rec.normalizedValue)
      val forged = SourceIdentifierAssertion.create(
        rec.assertionId,
        rec.subjectKind,
        rec.subjectId,
        rec.namespace,
        rec.sourcePath,
        rec.rawValue,
        Some(raw.filterNot(_ == ' ')),
        rec.provenance
      )
      assert(hasPath(left(forged, raw), "normalizedValue"), raw)
    }
    Vector(SourceSubjectKind.Mention, SourceSubjectKind.Institution, SourceSubjectKind.Topic)
      .foreach { s =>
        val errors = left(
          SourceIdentifierAssertion.derive(
            s,
            subjectIdFor(s),
            IdentifierNamespace.OpenAlexIdsOther,
            "ids.other",
            "Q42",
            prov()
          ),
          s.wire
        )
        assert(hasPath(errors, "subjectKind"), messages(errors))
      }
    val text = recordText("a-work-ids-other")
    left(readA(replaceOnce(text, "\"subjectKind\":\"WORK\"", "\"subjectKind\":\"MENTION\"")))
    left(readA(replaceOnce(text, "\"normalizedValue\":null", "\"normalizedValue\":\"Q42\"")))
  }

  test("a WORK subject must be the asserting record's own work, and IDs are typed by kind") {
    val base = (s: SourceSubjectKind, id: String, n: IdentifierNamespace) =>
      SourceIdentifierAssertion.derive(s, id, n, "x", "zz-raw-1", prov())
    Vector(
      (SourceSubjectKind.Work, "openalex:W7000000002", IdentifierNamespace.Mag),
      (SourceSubjectKind.Work, "dblp:conf/x/Y", IdentifierNamespace.Mag),
      (SourceSubjectKind.Work, "openalex:A7000000001", IdentifierNamespace.Mag),
      (SourceSubjectKind.Work, "scw1:" + "0" * 32, IdentifierNamespace.Mag),
      (SourceSubjectKind.Work, mention, IdentifierNamespace.Mag),
      (SourceSubjectKind.Mention, workId, IdentifierNamespace.Orcid),
      (SourceSubjectKind.Mention, "orcid:0000-0002-1825-0097", IdentifierNamespace.Orcid),
      (SourceSubjectKind.Institution, "openalex:A1", IdentifierNamespace.Ror),
      (SourceSubjectKind.Institution, "openalex:T1", IdentifierNamespace.Ror),
      (SourceSubjectKind.Institution, "openalex:https://openalex.org/I1", IdentifierNamespace.Ror),
      (SourceSubjectKind.Institution, "orcid:0000-0002-1825-0097", IdentifierNamespace.Ror),
      (SourceSubjectKind.Topic, "openalex:I1", IdentifierNamespace.OpenAlexTopic),
      (SourceSubjectKind.Topic, "openalex:t1", IdentifierNamespace.OpenAlexTopic)
    ).foreach { case (s, id, n) =>
      val errors = left(base(s, id, n), id)
      assert(hasPath(errors, "subjectId"), id + ": " + messages(errors))
    }
  }

  // ---- association direction and score kinds ------------------------------------------------------

  test("association direction is fixed by kind; from and to IDs are typed and letter-checked") {
    def d(k: SourceAssociationKind, from: String, to: String, path: String = "x[0]") =
      SourceAssociation.derive(k, from, to, path, None, prov())
    right(d(SourceAssociationKind.MentionInstitution, mention, institution))
    right(d(SourceAssociationKind.WorkTopic, workId, topic))
    right(d(SourceAssociationKind.WorkPrimaryTopic, workId, topic, "primary_topic"))
    Vector(
      ("fromId", d(SourceAssociationKind.MentionInstitution, workId, institution)),
      ("toId", d(SourceAssociationKind.MentionInstitution, mention, topic)),
      ("toId", d(SourceAssociationKind.MentionInstitution, mention, "openalex:A1")),
      ("fromId", d(SourceAssociationKind.WorkTopic, mention, topic)),
      ("fromId", d(SourceAssociationKind.WorkTopic, "openalex:W7000000002", topic)),
      ("toId", d(SourceAssociationKind.WorkTopic, workId, institution)),
      ("toId", d(SourceAssociationKind.WorkPrimaryTopic, workId, "openalex:W7000000001")),
      ("toId", d(SourceAssociationKind.WorkTopic, workId, "openalex:https://openalex.org/T1"))
    ).foreach { case (key, result) =>
      val errors = left(result, key)
      assert(hasPath(errors, key), key + ": " + messages(errors))
    }
  }

  test("a MENTION_INSTITUTION score must be null; the topic kinds take an optional score") {
    val errors = left(
      SourceAssociation.derive(
        SourceAssociationKind.MentionInstitution,
        mention,
        institution,
        "authorships[0].institutions[0]",
        Some("1.0"),
        prov()
      )
    )
    assert(hasPath(errors, "score"), messages(errors))
    val text = recordText("s-mention-institution")
    assert(hasPath(left(readS(replaceOnce(text, "\"score\":null", "\"score\":\"1.0\""))), "score"))
  }

  // ---- normalization ------------------------------------------------------------------------------

  test("SourceIdentifierNormalization.normalize equals every independent vector") {
    section("normalization").foreach { v =>
      val got = SourceIdentifierNormalization.normalize(ns(v("namespace").str), units(v("raw")))
      assertResult(optUnits(v("expected")), name(v))(got)
    }
  }

  test("derive fills normalizedValue exactly as the vectors say, keeping rawValue byte-exact") {
    section("normalization").foreach { v =>
      val n = ns(v("namespace").str)
      val s = IdentifierNamespace.primarySubject(n)
      val raw = units(v("raw"))
      val rec = right(
        SourceIdentifierAssertion.derive(s, subjectIdFor(s), n, "p.q", raw, prov()),
        name(v)
      )
      assertResult(optUnits(v("expected")), name(v))(rec.normalizedValue)
      assertResult(raw, name(v))(rec.rawValue)
      val back =
        right(SourceIdentifierAssertion.read(SourceIdentifierAssertion.write(rec)), name(v))
      assertResult(raw, name(v))(back.rawValue)
    }
  }

  test("a producer can neither omit a normalized value nor invent or alter one") {
    section("normalization").foreach { v =>
      val n = ns(v("namespace").str)
      val s = IdentifierNamespace.primarySubject(n)
      val rec = right(
        SourceIdentifierAssertion.derive(s, subjectIdFor(s), n, "p.q", units(v("raw")), prov()),
        name(v)
      )
      val wrong = rec.normalizedValue match {
        case Some(x) => Vector(None, Some(x + "0"), Some(x.toUpperCase + "Z"))
        case None    => Vector(Some("zz-invented"))
      }
      wrong.foreach { w =>
        val errors = left(
          SourceIdentifierAssertion.create(
            rec.assertionId,
            rec.subjectKind,
            rec.subjectId,
            rec.namespace,
            rec.sourcePath,
            rec.rawValue,
            w,
            rec.provenance
          ),
          name(v) + " " + w
        )
        assert(hasPath(errors, "normalizedValue"), name(v) + ": " + messages(errors))
      }
    }
  }

  test("ORCID, DOI and author-ID edge cases named by the work order") {
    def norm(n: IdentifierNamespace, raw: String) = SourceIdentifierNormalization.normalize(n, raw)
    assertResult(Some("0000-0002-1825-0097"))(
      norm(IdentifierNamespace.Orcid, "https://orcid.org/0000-0002-1825-0097")
    )
    assertResult(None)(norm(IdentifierNamespace.Orcid, "0000-0002-1825-0098"))
    assertResult(None)(norm(IdentifierNamespace.Orcid, "https://orcid.org/0000-0002-1825-0098"))
    assertResult(None)(norm(IdentifierNamespace.Orcid, "0000-0002-1694-233x"))
    assertResult(Some("10.5555/x"))(norm(IdentifierNamespace.Doi, "doi:10.5555/X"))
    assertResult(None)(norm(IdentifierNamespace.Doi, "10.5555"))
    assertResult(None)(norm(IdentifierNamespace.Doi, "contract"))
    Vector("A9999999999", "A5317838346", "null", "deleted", "NULL", "W1", "fixture-openalex:A1")
      .foreach { raw =>
        assertResult(None, raw)(norm(IdentifierNamespace.OpenAlexAuthor, raw))
        assertResult(None, raw)(
          norm(IdentifierNamespace.OpenAlexAuthor, "https://openalex.org/" + raw)
        )
      }
    assertResult(Some("A1"))(norm(IdentifierNamespace.OpenAlexAuthor, "https://openalex.org/A1"))
    Vector(
      IdentifierNamespace.Mag,
      IdentifierNamespace.Pmid,
      IdentifierNamespace.Pmcid,
      IdentifierNamespace.Ror
    )
      .foreach(n => assertResult(None, n.wire)(norm(n, "12345")))
    IdentifierNamespace.values.foreach(n => assertResult(None, n.wire)(norm(n, null)))
  }

  // ---- OpenAlexEntityId ---------------------------------------------------------------------------

  private def entityKind(k: String): OpenAlexEntityId.Kind =
    k match {
      case "Work"        => OpenAlexEntityId.Kind.Work
      case "Institution" => OpenAlexEntityId.Kind.Institution
      case "Topic"       => OpenAlexEntityId.Kind.Topic
    }

  test("OpenAlexEntityId.normalize, isValid and the StableIds constructors follow every vector") {
    section("openAlexEntity").foreach { v =>
      val k = entityKind(v("kind").str)
      val raw = units(v("raw"))
      val expected = optUnits(v("bare"))
      val got = OpenAlexEntityId.normalize(k, raw)
      assertResult(expected, name(v))(got.toOption)
      val built: Either[Vector[ValidationError], String] = k match {
        case OpenAlexEntityId.Kind.Work        => StableIds.openAlexWorkId(raw).map(_.value)
        case OpenAlexEntityId.Kind.Institution => StableIds.openAlexInstitutionId(raw).map(_.value)
        case OpenAlexEntityId.Kind.Topic       => StableIds.openAlexTopicId(raw).map(_.value)
      }
      assertResult(expected.map("openalex:" + _), name(v))(built.toOption)
      expected.foreach(b => assert(OpenAlexEntityId.isValid(k, b), name(v)))
      if (expected.isEmpty && raw.length >= 8)
        got.swap.toOption.foreach(es => es.foreach(e => assert(!e.message.contains(raw), name(v))))
    }
  }

  test("OpenAlexEntityId: the bare form only is valid, and a wrong letter has its own message") {
    import OpenAlexEntityId.Kind
    assert(OpenAlexEntityId.isValid(Kind.Work, "W1"))
    assert(!OpenAlexEntityId.isValid(Kind.Work, "https://openalex.org/W1"))
    val generic = OpenAlexEntityId.problem(Kind.Work, "1").get
    Vector("I1", "T1", "A1").foreach { other =>
      val m = OpenAlexEntityId.problem(Kind.Work, other).get
      assert(m != generic, other)
    }
    assert(
      OpenAlexEntityId.problem(Kind.Institution, "W1").get != OpenAlexEntityId
        .problem(Kind.Institution, "1")
        .get
    )
    assert(
      OpenAlexEntityId.problem(Kind.Topic, "I1").get != OpenAlexEntityId
        .problem(Kind.Topic, "1")
        .get
    )
    assert(OpenAlexEntityId.normalize(Kind.Work, null).isLeft)
    assert(StableIds.openAlexWorkId("fixture-openalex:W9000000001").isLeft)
    assert(StableIds.openAlexInstitutionId("https://openalex.org/I1/").isLeft)
    assert(StableIds.openAlexTopicId("http://openalex.org/T1").isLeft)
  }

  // ---- rawValue limits ----------------------------------------------------------------------------

  test("rawValue: 512 versus 513 units, controls, surrogates and blanks, spaces kept exactly") {
    section("rawValue").foreach { v =>
      val raw = units(v("raw"))
      val result = SourceIdentifierAssertion.derive(
        SourceSubjectKind.Work,
        workId,
        IdentifierNamespace.Mag,
        "ids.mag",
        raw,
        prov()
      )
      if (v("valid").bool) {
        val rec = right(result, name(v))
        assertResult(raw, name(v))(rec.rawValue)
        val text = SourceIdentifierAssertion.write(rec)
        assertResult(raw, name(v))(right(readA(text), name(v)).rawValue)
      } else {
        val errors = left(result, name(v))
        assert(hasPath(errors, "rawValue"), name(v) + ": " + messages(errors))
      }
    }
  }

  test("rawValue limits also hold on decode, and a leading space survives the wire exactly") {
    val text = recordText("a-mention-orcid-leading-space")
    val rec = right(readA(text))
    assert(rec.rawValue.startsWith(" "))
    assertResult(None)(rec.normalizedValue)
    assert(text.contains("\"rawValue\":\" "))
    val mag = recordText("a-work-mag")
    Vector("\"\"", "\" \"", "\"\\t\"", "\"12\\n\"", "\"\\ud800\"", "\"" + "7" * 513 + "\"")
      .foreach { bad =>
        val errors = left(readA(replaceOnce(mag, "\"2741809807\"", bad)), bad)
        assert(hasPath(errors, "rawValue"), bad + ": " + messages(errors))
      }
    right(readA(replaceOnce(mag, "\"2741809807\"", "\"" + "7" * 512 + "\"")))
  }

  // ---- SourcePath grammar and sourceIndex ---------------------------------------------------------

  test("SourcePath.problem and lastIndex follow the grammar for every vector") {
    section("sourcePath").foreach { v =>
      val p = units(v("path"))
      assertResult(v("valid").bool, name(v))(SourcePath.problem(p).isEmpty)
      assertResult(v("valid").bool, name(v))(SourcePath.isValid(p))
      assertResult(optInt(v("lastIndex")), name(v))(SourcePath.lastIndex(p))
    }
    assert(SourcePath.problem(null).isDefined)
  }

  test("an invalid path is refused by both ID functions and by both derive factories") {
    section("sourcePath").filterNot(_("valid").bool).foreach { v =>
      val p = units(v("path"))
      assert(
        StableIds.sourceIdentifierAssertionId(src(), p, IdentifierNamespace.Mag).isLeft,
        name(v)
      )
      assert(
        StableIds.sourceAssociationId(src(), p, SourceAssociationKind.WorkTopic).isLeft,
        name(v)
      )
      val a = SourceIdentifierAssertion.derive(
        SourceSubjectKind.Work,
        workId,
        IdentifierNamespace.Mag,
        p,
        "1",
        prov()
      )
      assert(a.isLeft, name(v))
      val s =
        SourceAssociation.derive(SourceAssociationKind.WorkTopic, workId, topic, p, None, prov())
      assert(s.isLeft, name(v))
    }
  }

  test("derive sets sourceIndex to the index ending the path, for every valid path vector") {
    section("sourcePath").filter(_("valid").bool).foreach { v =>
      val p = units(v("path"))
      val rec = right(
        SourceAssociation.derive(SourceAssociationKind.WorkTopic, workId, topic, p, None, prov()),
        name(v)
      )
      assertResult(optInt(v("lastIndex")), name(v))(rec.sourceIndex)
    }
  }

  test("sourceIndex consistency: a decoded or created index that disagrees with the path fails") {
    val indexed = recordText("s-work-topic-1-0")
    val primary = recordText("s-work-primary-topic")
    Vector(
      replaceOnce(indexed, "\"sourceIndex\":0", "\"sourceIndex\":1"),
      replaceOnce(indexed, "\"sourceIndex\":0", "\"sourceIndex\":null"),
      replaceOnce(indexed, "\"sourceIndex\":0", "\"sourceIndex\":-1"),
      replaceOnce(primary, "\"sourceIndex\":null", "\"sourceIndex\":0")
    ).foreach { t =>
      val errors = left(readS(t), t)
      assert(hasPath(errors, "sourceIndex"), messages(errors))
    }
    Vector("\"0\"", "0.0", "1e0", "true", "2147483648").foreach { bad =>
      val errors =
        left(readS(replaceOnce(indexed, "\"sourceIndex\":0", "\"sourceIndex\":" + bad)), bad)
      assert(hasPath(errors, "sourceIndex"), bad + ": " + messages(errors))
    }
    val rec = right(readS(indexed))
    Vector(Some(1), Some(-1), None).foreach { wrong =>
      val errors = left(
        SourceAssociation.create(
          rec.associationId,
          rec.kind,
          rec.fromId,
          rec.toId,
          rec.sourcePath,
          wrong,
          rec.score,
          rec.provenance
        ),
        wrong.toString
      )
      assert(hasPath(errors, "sourceIndex"), messages(errors))
    }
    val big = right(readS(recordText("s-mention-institution-big-index")))
    assertResult(Some(999999999))(big.sourceIndex)
  }

  // ---- ScoreText ----------------------------------------------------------------------------------

  test("ScoreText.problem follows the JSON-number grammar for every vector") {
    section("scoreText").foreach { v =>
      val s = units(v("text"))
      assertResult(v("valid").bool, name(v) + " [" + s + "]")(ScoreText.problem(s).isEmpty)
      assertResult(v("valid").bool, name(v))(ScoreText.isValid(s))
    }
    assert(ScoreText.problem(null).isDefined)
  }

  test("every valid score round-trips byte for byte as a JSON string; an invalid one is refused") {
    section("scoreText").foreach { v =>
      val s = units(v("text"))
      val result = SourceAssociation.derive(
        SourceAssociationKind.WorkTopic,
        workId,
        topic,
        "topics[0]",
        Some(s),
        prov()
      )
      if (v("valid").bool) {
        val rec = right(result, name(v))
        val text = SourceAssociation.write(rec)
        assert(text.contains("\"score\":\"" + s + "\""), name(v))
        val back = right(readS(text), name(v))
        assertResult(Some(s), name(v))(back.score)
        assertResult(text, name(v))(SourceAssociation.write(back))
      } else {
        val errors = left(result, name(v))
        assert(hasPath(errors, "score"), name(v) + ": " + messages(errors))
      }
    }
  }

  test("a score written as a JSON number, or otherwise not as a string, is refused at decode") {
    val text = recordText("s-work-topic-1-0")
    Vector("1.0", "1", "true", "[\"1.0\"]", "\"+1\"", "\".5\"", "\"NaN\"").foreach { bad =>
      val errors = left(readS(replaceOnce(text, "\"score\":\"1.0\"", "\"score\":" + bad)), bad)
      assert(hasPath(errors, "score"), bad + ": " + messages(errors))
    }
    Vector("0.000699999975040555", "1E+2", "-0.0").foreach { s =>
      val n = records.find(r => r("text").str.contains("\"score\":\"" + s + "\"")).get
      val rec = right(readS(n("text").str))
      assertResult(Some(s))(rec.score)
    }
  }

  // ---- provenance ---------------------------------------------------------------------------------

  test("provenance must hold exactly one dataset SourceRef and no sourcesPointer") {
    def a(p: Provenance) =
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Mention,
        mention,
        IdentifierNamespace.Orcid,
        "x",
        "zz-raw-1",
        p
      )
    def s(p: Provenance) =
      SourceAssociation.derive(
        SourceAssociationKind.MentionInstitution,
        mention,
        institution,
        "x",
        None,
        p
      )
    Vector(
      prov(Vector(src(), src(snap = "snap-2"))),
      prov(pointer = Some("works-by-id:W1")),
      prov(Vector(src(st = SourceType.Orcid))),
      prov(Vector(src(st = SourceType.ScholarchainDerived))),
      prov(Vector(src(st = SourceType.UserQuery))),
      prov(Vector.empty, pointer = Some("works-by-id:W1"))
    ).foreach { p =>
      assert(a(p).isLeft, p.toString)
      assert(s(p).isLeft, p.toString)
    }
    right(a(prov(Vector(src(st = SourceType.Dblp, rec = "conf/x/Y")))))
  }

  // ---- strict decoding ----------------------------------------------------------------------------

  private def strictCases(text: String, keys: Vector[String]): Vector[(String, String)] = {
    val json = ujson.read(text)
    val missing = keys.map(k => ("missing " + k, removeKey(text, k)))
    val duplicate = keys.map { k =>
      val pair = ujson.write(ujson.Str(k)) + ":" + ujson.write(json(k)) + ","
      ("duplicate " + k, "{" + pair + text.substring(1))
    }
    val unknown = Vector(
      "verified",
      "confidence",
      "canonical",
      "match",
      "schemaversion",
      "SourcePath",
      "extra"
    ).map(k => ("unknown " + k, addKey(text, k, ujson.Null)))
    val nested = Vector(
      "unknown provenance key" -> replaceOnce(
        text,
        "\"textHash\":null}",
        "\"textHash\":null,\"verified\":true}"
      ),
      "unknown sourceRef key" -> replaceOnce(
        text,
        "\"recordId\":\"" + recordId + "\"}",
        "\"recordId\":\"" + recordId + "\",\"x\":1}"
      )
    )
    missing ++ duplicate ++ unknown ++ nested
  }

  test("strict decoding: every missing, duplicate and unknown key is refused, at any depth") {
    assertionRecords.foreach { v =>
      strictCases(v("text").str, assertionKeys).foreach { case (what, t) =>
        left(readA(t), name(v) + " " + what)
      }
    }
    associationRecords.foreach { v =>
      strictCases(v("text").str, associationKeys).foreach { case (what, t) =>
        left(readS(t), name(v) + " " + what)
      }
    }
  }

  test("strict decoding: a wrong, foreign, absent or non-string schemaVersion is refused") {
    val a = recordText("a-work-mag")
    val s = recordText("s-work-topic-1-0")
    val av = "\"schemaVersion\":\"source-identifier-assertion-v1\""
    val sv = "\"schemaVersion\":\"source-association-v1\""
    Vector(
      replaceOnce(a, av, "\"schemaVersion\":\"source-identifier-assertion-v2\""),
      replaceOnce(a, av, "\"schemaVersion\":\"source-association-v1\""),
      replaceOnce(a, av, "\"schemaVersion\":\"Source-Identifier-Assertion-v1\""),
      replaceOnce(a, av, "\"schemaVersion\":1"),
      replaceOnce(a, av, "\"schemaVersion\":null"),
      removeKey(a, "schemaVersion")
    ).foreach { t =>
      val errors = left(readA(t), t)
      assert(hasPath(errors, "schemaVersion"), messages(errors))
    }
    Vector(
      replaceOnce(s, sv, "\"schemaVersion\":\"source-association-v2\""),
      replaceOnce(s, sv, "\"schemaVersion\":\"source-identifier-assertion-v1\""),
      removeKey(s, "schemaVersion")
    ).foreach { t =>
      val errors = left(readS(t), t)
      assert(hasPath(errors, "schemaVersion"), messages(errors))
    }
    assert(hasPath(left(readS(a)), "schemaVersion"))
    assert(hasPath(left(readA(s)), "schemaVersion"))
    Vector("", "[]", "null", "\"x\"", a + " x").foreach(t => left(readA(t), t))
  }

  test("strict decoding: a null or wrongly typed required field is refused") {
    val a = recordText("a-work-mag")
    Vector("assertionId", "subjectKind", "subjectId", "namespace", "sourcePath", "rawValue")
      .foreach { k =>
        left(readA(addKey(a, k, ujson.Null)), k + " null")
        left(readA(addKey(a, k, ujson.Num(1))), k + " number")
      }
    left(readA(addKey(a, "provenance", ujson.Null)))
    left(readA(addKey(a, "normalizedValue", ujson.Num(1))))
    val s = recordText("s-work-topic-1-0")
    Vector("associationId", "kind", "fromId", "toId", "sourcePath").foreach { k =>
      left(readS(addKey(s, k, ujson.Null)), k + " null")
    }
    left(readS(addKey(s, "provenance", ujson.Null)))
  }

  // ---- vocabulary and registries ------------------------------------------------------------------

  test(
    "the wire field names are exactly the specified ones, in order, with no verification field"
  ) {
    assertionRecords.foreach(v => assertResult(assertionKeys, name(v))(topLevelKeys(v("text").str)))
    associationRecords.foreach(v =>
      assertResult(associationKeys, name(v))(topLevelKeys(v("text").str))
    )
    val forbidden =
      Vector("verif", "valid", "confirm", "match", "identity", "canonical", "confiden")
    def walk(value: ujson.Value): Unit =
      value match {
        case o: ujson.Obj =>
          o.value.foreach { case (k, inner) =>
            forbidden.foreach(f => assert(!k.toLowerCase.contains(f), k))
            walk(inner)
          }
        case arr: ujson.Arr => arr.value.foreach(walk)
        case _: ujson.Bool  => fail("a boolean value appears in a source assertion record")
        case _              => ()
      }
    records.foreach(v => walk(ujson.read(v("text").str)))
    val written =
      assertionRecords.map(v => SourceIdentifierAssertion.write(right(readA(v("text").str))))
    written.foreach(t => assertResult(assertionKeys)(topLevelKeys(t)))
  }

  test("DomainContracts still has exactly 20 records and excludes the two new schema versions") {
    val newVersions = Set("source-identifier-assertion-v1", "source-association-v1")
    assertResult(20)(DomainContracts.records.size)
    assertResult(20)(DomainContracts.schemaVersions.distinct.size)
    assert(DomainContracts.schemaVersions.toSet.intersect(newVersions).isEmpty)
    assert(!DomainContracts.records.map(_.typeName).exists(_.startsWith("Source")))
    assertResult(newVersions)(SourceAssertionContracts.schemaVersions.toSet)
    assertResult(2)(SourceAssertionContracts.records.size)
    assertResult("source-identifier-assertion-v1")(SourceIdentifierAssertion.schemaVersion)
    assertResult("source-association-v1")(SourceAssociation.schemaVersion)
    assertResult(Vector("source-identifier-assertion-v1"))(
      SourceIdentifierAssertion.supportedSchemaVersions
    )
    assertResult(Vector("source-association-v1"))(SourceAssociation.supportedSchemaVersions)
    assertResult("source-identifier-normalization-v1")(SourceIdentifierNormalization.Version)
  }

  test("the vector file itself is UTF-8 and ASCII-escaped, so no hidden code point is read") {
    val bytes = resourceText(resource).getBytes(StandardCharsets.UTF_8)
    assert(bytes.forall(b => b >= 0x0a && b < 0x7f), "non-ASCII byte in the vector file")
  }
}
