package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent stable-ID vectors. contracts/id-vectors.independent.json is written by
// tests/contracts/tools/gen_id_vectors.py (python3 -I, hashlib only), which implements the hash
// framing from the domain-engineer's report and shares no code with modules/core. Each test below
// recomputes a vector through the PUBLIC API and compares the result with the Python value, so a
// disagreement means a formula in core differs from the documented framing.
class IndependentIdVectorSpec extends AnyFunSuite {

  private val resource = "contracts/id-vectors.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(resource))
  private lazy val vectors: Seq[ujson.Value] = doc("vectors").arr.toSeq

  private def str(v: ujson.Value, key: String): String = v(key).str
  private def optStr(v: ujson.Value, key: String): Option[String] =
    if (v(key).isNull) None else Some(v(key).str)
  private def optInt(v: ujson.Value, key: String): Option[Int] =
    if (v(key).isNull) None else Some(v(key).num.toInt)

  private def source(wire: String): SourceType = rightE(SourceType.parse(wire))

  private def vectorsOfKind(kind: String): Seq[ujson.Value] = vectors.filter(_("kind").str == kind)

  private val expectedKinds = Set(
    "researcher-anchor",
    "mention",
    "work-fallback",
    "coauthor-edge",
    "coauthor-edge-swapped",
    "coauthor-edge-selfpair",
    "source-evidence",
    "graph-edge",
    "chunk",
    "evidence",
    "evidence-bundle",
    "match-decision",
    "venue-name",
    "institution-name",
    "topic-name",
    "dataset-snapshot",
    "framing-probe"
  )

  test("the vector file is present once, synthetic, and covers every kind this spec knows") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assert(doc("synthetic").bool)
    assertResult(expectedKinds)(vectors.map(_("kind").str).toSet)
    assert(vectors.size >= 27, vectors.size)
  }

  test("every vector's id, sha256 and preimage text/hex agree with the file's own arithmetic") {
    vectors.foreach { v =>
      val pre = str(v, "preimage").getBytes(StandardCharsets.UTF_8)
      assertResult(str(v, "preimageHex"), str(v, "name"))(IdHash.hex(pre))
      assertResult(str(v, "sha256"), str(v, "name"))(IdHash.hex(IdHash.sha256(pre)))
      assert(str(v, "id").endsWith(":" + str(v, "sha256").take(32)), str(v, "name"))
    }
  }

  test("IdHash.preimage frames the tag, v1 and the fields exactly as the Python script does") {
    vectors.foreach { v =>
      val fields = v("fields").arr.map(_.str).toVector
      val ours = IdHash.preimage(str(v, "tag"), "v1", fields)
      assertResult(str(v, "preimageHex"), str(v, "name"))(IdHash.hex(ours))
      assertResult(str(v, "preimage"), str(v, "name"))(new String(ours, StandardCharsets.UTF_8))
      assertResult(str(v, "sha256").take(32), str(v, "name"))(IdHash.digest128(ours))
    }
  }

  test("researcher anchors: scr1:H(source, sourceAuthorId)") {
    val vs = vectorsOfKind("researcher-anchor")
    assertResult(2)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      val anchor = right(AnchorKey.create(source(str(i, "source")), str(i, "sourceAuthorId")))
      assertResult(str(v, "id"), str(v, "name"))(StableIds.researcherIdFromAnchor(anchor).value)
    }
  }

  test("mentions: mnt1:H(workId, position, rawName), including multibyte names and position 10") {
    val vs = vectorsOfKind("mention")
    assertResult(3)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      val work = right(WorkId.parse(str(i, "workId")))
      val id = right(StableIds.mentionId(work, i("position").num.toInt, str(i, "rawName")))
      assertResult(str(v, "id"), str(v, "name"))(id.value)
    }
  }

  test("work fallback: scw1:H(source, title, year or empty, count, authors in given order)") {
    val vs = vectorsOfKind("work-fallback")
    assertResult(3)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      val id = right(
        StableIds.workIdFallback(
          source(str(i, "source")),
          str(i, "normalizedTitle"),
          optInt(i, "year"),
          i("authors").arr.map(_.str).toVector
        )
      )
      assertResult(str(v, "id"), str(v, "name"))(id.value)
    }
  }

  test("work fallback: author order is part of the hash (sequence, not set)") {
    val sorted = vectors.find(_("name").str == "work-fallback-sorted-authors").get
    val unsorted = vectors.find(_("name").str == "work-fallback-unsorted-authors").get
    assert(str(sorted, "id") != str(unsorted, "id"))
  }

  test("work with an authoritative source ID is <namespace>:<id>, never hashed") {
    assertResult("dblp:conf/synthetic/Contract2023")(
      right(StableIds.workId(SourceType.Dblp, "conf/synthetic/Contract2023")).value
    )
    assertResult("openalex:W123456789")(
      right(StableIds.workId(SourceType.OpenAlex, "W123456789")).value
    )
    left(StableIds.workId(SourceType.Orcid, "x"))
    left(StableIds.workId(SourceType.UserQuery, "x"))
  }

  test("coauthor edges: ce1:H(a, b, start, end, policy) with a < b") {
    (vectorsOfKind("coauthor-edge")).foreach { v =>
      val i = v("inputs")
      val a = right(ResearcherId.parse(str(i, "a")))
      val b = right(ResearcherId.parse(str(i, "b")))
      val window = right(TimeWindow.create(i("windowStart").num.toInt, i("windowEnd").num.toInt))
      val id = right(StableIds.coauthorEdgeId(a, b, window, str(i, "policyVersion")))
      assertResult(str(v, "id"), str(v, "name"))(id.value)
    }
  }

  test("endpoint swap: the swapped pair has its own hash and is rejected as non-canonical") {
    val v = vectors.find(_("kind").str == "coauthor-edge-swapped").get
    val i = v("inputs")
    val a = right(ResearcherId.parse(str(i, "a")))
    val b = right(ResearcherId.parse(str(i, "b")))
    val window = right(TimeWindow.create(i("windowStart").num.toInt, i("windowEnd").num.toInt))
    val errors = left(StableIds.coauthorEdgeId(a, b, window, str(i, "policyVersion")))
    assert(messages(errors).contains("reversed"), messages(errors))
    val canonical = vectors.find(_("name").str == "coauthor-edge-orcid-scr").get
    assert(str(canonical, "id") != str(v, "id"))
    // the one repair is PairOrder.canonicalizeIds, which yields the canonical order
    val (x, y) = right(PairOrder.canonicalizeIds(a, b))
    val repaired = right(StableIds.coauthorEdgeId(x, y, window, str(i, "policyVersion")))
    assertResult(str(canonical, "id"))(repaired.value)
  }

  test("self pair: rejected by the ID function even though a hash exists for it") {
    val v = vectors.find(_("kind").str == "coauthor-edge-selfpair").get
    val i = v("inputs")
    val a = right(ResearcherId.parse(str(i, "a")))
    val window = right(TimeWindow.create(i("windowStart").num.toInt, i("windowEnd").num.toInt))
    val errors = left(StableIds.coauthorEdgeId(a, a, window, str(i, "policyVersion")))
    assert(messages(errors).contains("self-pair"), messages(errors))
    left(PairOrder.canonicalizeIds(a, a))
  }

  test(
    "source evidence: sev1:H(sorted distinct source record IDs), input order and repeats ignored"
  ) {
    val v = vectors.find(_("kind").str == "source-evidence").get
    val ids = v("inputs")("sourceRecordIds").arr.map(_.str).toVector
    assert(ids.distinct.size < ids.size, "the vector has a repeated ID")
    assertResult(str(v, "id"))(right(StableIds.sourceEvidenceDigest(ids)))
    assertResult(str(v, "id"))(right(StableIds.sourceEvidenceDigest(ids.reverse)))
    assertResult(str(v, "id"))(right(StableIds.sourceEvidenceDigest(ids.distinct.sorted)))
    left(StableIds.sourceEvidenceDigest(Vector.empty))
  }

  test("graph edges: ge1:H(class, from, to, policy, evidence)") {
    val vs = vectorsOfKind("graph-edge")
    assertResult(2)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      val cls = rightE(EdgeClass.parse(str(i, "edgeClass")))
      val id = right(
        StableIds.graphEdgeId(
          cls,
          str(i, "from"),
          str(i, "to"),
          str(i, "policyVersion"),
          str(i, "sourceEvidence")
        )
      )
      assertResult(str(v, "id"), str(v, "name"))(id.value)
      if (str(i, "sourceEvidenceRule") == "coauthor-edge-id")
        assert(str(i, "sourceEvidence").startsWith("ce1:"))
      else
        assertResult(str(i, "sourceEvidence"))(
          right(StableIds.sourceEvidenceDigest(i("sourceRecordIds").arr.map(_.str).toVector))
        )
    }
  }

  test("graph edge: an undirected edge given reversed endpoints is rejected") {
    val v = vectors.find(_("name").str == "graph-edge-coauthored-with").get
    val i = v("inputs")
    val errors = left(
      StableIds.graphEdgeId(
        EdgeClass.CoauthoredWith,
        str(i, "to"),
        str(i, "from"),
        str(i, "policyVersion"),
        str(i, "sourceEvidence")
      )
    )
    assert(messages(errors).contains("reversed"), messages(errors))
  }

  test(
    "chunks: chk1:H(entity, version, docType, ordinal or empty, textHash); absent differs from 0"
  ) {
    val vs = vectorsOfKind("chunk")
    assertResult(3)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      assertResult(str(i, "textHash"), str(v, "name"))(IdHash.textHash(str(i, "text")))
      val id = right(
        StableIds.chunkId(
          str(i, "entityId"),
          str(i, "sourceVersion"),
          str(i, "documentType"),
          optInt(i, "ordinal"),
          str(i, "textHash")
        )
      )
      assertResult(str(v, "id"), str(v, "name"))(id.value)
    }
    val absent = vectors.find(_("name").str == "chunk-ordinal-absent").get
    val zero = vectors.find(_("name").str == "chunk-ordinal-zero").get
    assert(str(absent, "id") != str(zero, "id"))
    assert(str(absent, "preimage").contains("0:,"))
    assert(str(zero, "preimage").contains("1:0,"))
  }

  test("evidence: ev1:H(type, subject, payload, run or empty, textHash or empty)") {
    val vs = vectorsOfKind("evidence")
    assertResult(2)(vs.size)
    vs.foreach { v =>
      val i = v("inputs")
      val run = optStr(i, "runId").map(r => right(RunId.parse(r)))
      val id = right(
        StableIds.evidenceId(
          rightE(EvidenceType.parse(str(i, "evidenceType"))),
          str(i, "subjectId"),
          str(i, "payloadRef"),
          run,
          optStr(i, "textHash")
        )
      )
      assertResult(str(v, "id"), str(v, "name"))(id.value)
    }
  }

  test(
    "evidence bundle: evb1:H(queryId, sorted distinct evidence IDs), order and repeats ignored"
  ) {
    val v = vectors.find(_("kind").str == "evidence-bundle").get
    val i = v("inputs")
    val query = right(QueryId.parse(str(i, "queryId")))
    val ids = i("evidenceIds").arr.map(x => right(EvidenceId.parse(x.str))).toVector
    assert(ids.distinct.size < ids.size)
    assertResult(str(v, "id"))(right(StableIds.evidenceBundleId(query, ids)).value)
    assertResult(str(v, "id"))(right(StableIds.evidenceBundleId(query, ids.reverse)).value)
    assertResult(str(v, "id"))(right(StableIds.evidenceBundleId(query, ids.distinct)).value)
  }

  test("match decisions: md1:H(source, target, policy, run)") {
    val v = vectors.find(_("kind").str == "match-decision").get
    val i = v("inputs")
    val id = right(
      StableIds.matchDecisionId(
        str(i, "sourceId"),
        str(i, "targetId"),
        str(i, "policyVersion"),
        right(RunId.parse(str(i, "runId")))
      )
    )
    assertResult(str(v, "id"))(id.value)
  }

  test("venue, institution, topic and dataset-snapshot hashes") {
    def named(kind: String, f: (SourceType, String) => String): Unit =
      vectorsOfKind(kind).foreach { v =>
        val i = v("inputs")
        assertResult(str(v, "id"), str(v, "name"))(
          f(source(str(i, "source")), str(i, "normalizedName"))
        )
      }
    named("venue-name", (s, n) => right(StableIds.venueIdFromName(s, n)).value)
    named("institution-name", (s, n) => right(StableIds.institutionIdFromName(s, n)).value)
    named("topic-name", (s, n) => right(StableIds.topicIdFromName(s, n)).value)
    val snap = vectorsOfKind("dataset-snapshot").head
    val i = snap("inputs")
    assertResult(str(snap, "id"))(
      right(StableIds.datasetSnapshotNodeId(source(str(i, "source")), str(i, "snapshot")))
    )
  }

  test("framing: moving a boundary between two fields changes the hash") {
    val p1 = vectors.find(_("name").str == "framing-probe-boundary-1").get
    val p2 = vectors.find(_("name").str == "framing-probe-boundary-2").get
    assert(str(p1, "id") != str(p2, "id"))
    // Both unframed concatenations are "DBLPab c"; only the length prefixes separate them.
    assertResult("DBLPab c")(p1("fields").arr.map(_.str).mkString)
    assertResult("DBLPab c")(p2("fields").arr.map(_.str).mkString)
  }

  test("ORCID MOD 11-2: computed valid iDs pass, every corrupted form fails") {
    val cases = doc("orcid").arr.toSeq
    assert(cases.size >= 12)
    assert(cases.exists(c => c("valid").bool && c("value").str.endsWith("X")), "an X check")
    assert(cases.exists(c => c("value").str == "0000-0002-1825-0097" && c("valid").bool))
    cases.foreach { c =>
      val value = c("value").str
      val clue = s"$value (${c("reason").str})"
      assertResult(c("valid").bool, clue)(Orcid.isValid(value))
      assertResult(c("valid").bool, clue)(ResearcherId.isValid("orcid:" + value))
      assertResult(c("valid").bool, clue)(
        StableIds.researcherIdFromOrcid(value).isRight
      )
      assertResult(c("valid").bool, clue)(ExternalId.orcid(value).isRight)
    }
  }

  test("ORCID: the check character is computed, not just matched by shape") {
    assertResult('7')(Orcid.checkCharacter("000000021825009"))
    assertResult('X')(Orcid.checkCharacter("00000000000000" + "1"))
    assertResult(Right("0000-0002-1825-0097"))(
      Orcid.fromUri("https://orcid.org/0000-0002-1825-0097").left.map(_ => "rejected")
    )
    assert(Orcid.fromUri("http://orcid.org/0000-0002-1825-0097").isLeft)
    assert(Orcid.fromUri("https://orcid.org/0000-0002-1825-0098").isLeft)
    assert(Orcid.fromUri("https://orcid.org/0000-0002-1825-0097/").isLeft)
  }

  test("UTF-8 byte order is the pair order, and it differs from UTF-16 order (U+FF5E vs U+1F600)") {
    val cases = doc("utf8Ordering").arr.toSeq
    assert(cases.exists(c => c("utf8Compare").num != c("utf16Compare").num), "a disagreeing pair")
    cases.foreach { c =>
      val a = c("a").str
      val b = c("b").str
      val expected = c("utf8Compare").num.toInt
      assertResult(expected, s"${a.codePoints().toArray.toSeq} vs ${b.codePoints().toArray.toSeq}")(
        java.lang.Integer.signum(UnsignedUtf8.compare(a, b))
      )
      assertResult(expected)(utf8Compare(a, b))
      // String.compareTo orders UTF-16 code units and must NOT be the rule
      assertResult(c("utf16Compare").num.toInt)(java.lang.Integer.signum(a.compareTo(b)))
    }
    assert(UnsignedUtf8.compare("～", "😀") < 0)
    assert("～".compareTo("😀") > 0)
    assertResult(Right(("～", "😀")))(
      PairOrder.canonicalize("😀", "～").left.map(_ => ())
    )
    assertResult(Right(("～", "😀")))(
      PairOrder.canonicalize("～", "😀").left.map(_ => ())
    )
    assert(PairOrder.isCanonical("～", "😀"))
    assert(!PairOrder.isCanonical("😀", "～"))
    assert(!PairOrder.isCanonical("a", "a"))
    assert(PairOrder.canonicalize("a", "a").isLeft)
    // an unpaired surrogate has no UTF-8 form, so no order exists for it
    assert(PairOrder.canonicalize("\ud800", "a").isLeft)
    assert(PairOrder.canonicalize("a", "\udc00").isLeft)
  }

  test("multibyte field framing: the length prefix counts UTF-8 bytes, not characters") {
    val fw = "～😀"
    assertResult("7:" + fw + ",")(new String(IdHash.field(fw), StandardCharsets.UTF_8))
    assertResult("0:,")(new String(IdHash.field(""), StandardCharsets.UTF_8))
    assertResult("2:é,")(new String(IdHash.field("é"), StandardCharsets.UTF_8))
    assertResult("3:€,")(new String(IdHash.field("€"), StandardCharsets.UTF_8))
    assertResult("4:😀,")(new String(IdHash.field("😀"), StandardCharsets.UTF_8))
  }

  test("run IDs: run-<32 hex> from 16 bytes, pure formatting, bad lengths rejected") {
    doc("runIds").arr.foreach { r =>
      val bytes = r("entropyHex").str.grouped(2).map(h => Integer.parseInt(h, 16).toByte).toArray
      assertResult(16)(bytes.length)
      assertResult(r("id").str)(right(RunId.format(bytes)).value)
      assertResult(r("id").str)(right(RunId.format(bytes.clone())).value)
      assertResult(r("id").str)(right(RunId.parse(r("id").str)).value)
    }
    left(RunId.format(new Array[Byte](15)))
    left(RunId.format(new Array[Byte](17)))
    left(RunId.format(null))
    left(RunId.parse("run-" + "A" * 32))
    left(RunId.parse("run-" + "0" * 31))
    left(RunId.parse("run-" + "0" * 33))
    left(RunId.parse("dblp-run-" + "0" * 32))
    left(RunId.parse("RUN-" + "0" * 32))
    left(RunId.parse(null))
  }

  test("run IDs: allocation draws entropy once per call, formatting never allocates") {
    var draws = 0
    val allocator = new RunIdAllocator(new EntropySource {
      def fill(bytes: Array[Byte]): Unit = {
        draws += 1
        java.util.Arrays.fill(bytes, draws.toByte)
      }
    })
    val first = allocator.allocate()
    assertResult(1)(draws)
    assertResult("run-" + "01" * 16)(first.value)
    val second = allocator.allocate()
    assertResult(2)(draws)
    assert(first != second)
    // pure formatting, a codec round trip and parse never touch the allocator
    right(RunId.format(Array.fill[Byte](16)(7)))
    right(RunId.parse(first.value))
    assertResult(2)(draws)
  }

  test("text hash: sha256:<64 lowercase hex> over the raw UTF-8 text, unframed") {
    doc("textHashes").arr.foreach { t =>
      assertResult(t("hash").str)(IdHash.textHash(t("text").str))
      assert(Text.isTextHash(t("hash").str))
    }
    assertResult("sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")(
      IdHash.textHash("")
    )
    assert(!Text.isTextHash("sha256:" + "A" * 64))
    assert(!Text.isTextHash("SHA256:" + "a" * 64))
    assert(!Text.isTextHash("sha256:" + "a" * 63))
  }
}
