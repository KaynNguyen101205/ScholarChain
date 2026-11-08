package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CrossrefAdversarialSupport._
import SourceAdversarialSupport._

// Run-level DEFENSIVE cases of the 4G-C4 adversarial matrix (phase-4g/16 §4-§7, 17 §4, §7, 18, and
// the rulings in 23): the public driver over synthetic spec-built Crossref lines (the inherited J02
// framing suite under CROSSREF, rejects with an empty excerpt, the not-requested sentinel, DOI
// collisions and venue groups, provenance), the gate matrix, mislabelled sources, the snapshot and
// source refusals, and the catalog sizes. The two mislabelled runs read tracked real files, but
// only to show that a wrong --source rejects every line; nothing here is a claim about the Crossref
// sample's content. Every test is named "DEFENSIVE: ...". Owner of any failure: hadoop-engineer.
class CrossrefRunAdversarialSpec extends AnyFunSuite {

  private val Sentinel = "SENTINEL-4GC4-run-not-requested-91c2"

  private def notRequested(n: Int): Seq[(String, String)] =
    Seq(
      "abstract" -> s("<jats:p>" + Sentinel + n + "</jats:p>"),
      "subject" -> arr(s(Sentinel)),
      "reference" -> arr(obj("unstructured" -> s(Sentinel))),
      "funder" -> arr(obj("name" -> s(Sentinel))),
      "license" -> arr(obj("URL" -> s(Sentinel))),
      "link" -> arr(obj("URL" -> s(Sentinel)))
    )

  // (line, expected reject reason or None for accepted, raw DOI key expected on the reject)
  private lazy val batch: Vector[(String, Option[String], Option[String])] = Vector(
    (cr("10.5555/run-a1"), None, None),
    (
      cr("10.5555/run-a2", fields = Seq("container-title" -> arr(s("Adv Run Venue")))),
      None,
      None
    ),
    (
      cr(
        "10.5555/RUN-A3",
        fields =
          Seq(authors(crAuthor(extra = Seq("ORCID" -> s("https://orcid.org/0000-0002-1825-0097")))))
      ),
      None,
      None
    ),
    (
      cr(
        "10.5555/run-a4",
        fields = Seq(
          authors(
            crAuthor(extra =
              Seq(
                "affiliation" -> arr(
                  obj(
                    "name" -> s("Lab"),
                    "id" -> arr(obj("id" -> s("https://ror.org/02mhbdp94"), "id-type" -> s("ROR")))
                  )
                )
              )
            )
          )
        ) ++ notRequested(4)
      ),
      None,
      None
    ),
    (
      cr("10.5555/run-a5", fields = Seq("issued" -> dateParts("[[2010]]")) ++ notRequested(5)),
      None,
      None
    ),
    (cr("x", drop = Set("DOI"), fields = notRequested(6)), Some("MISSING_ID"), None),
    (cr("doi:10.5555/run-r7"), Some("INVALID_ANCHOR"), Some("doi:10.5555/run-r7")),
    (
      cr("10.5555/run-r8", fields = Seq("title" -> "null")),
      Some("MALFORMED_FIELD"),
      Some("10.5555/run-r8")
    ),
    (
      cr("10.5555/run-r9", fields = Seq("title" -> "[\"a\\u0000\"]") ++ notRequested(9)),
      Some("INVALID_TEXT"),
      Some("10.5555/run-r9")
    ),
    (
      cr("10.5555/run-r10", fields = Seq("title" -> arr(s(" "))) ++ notRequested(10)),
      Some("MISSING_TITLE"),
      Some("10.5555/run-r10")
    ),
    (
      cr("10.5555/run-r11", fields = Seq("issued" -> dateParts("[[999]]"))),
      Some("INVALID_YEAR"),
      Some("10.5555/run-r11")
    ),
    (
      cr("10.5555/run-r12", fields = Seq(authors(crAuthor(Some(" "), Some(" "))))),
      Some("BLANK_AUTHOR"),
      Some("10.5555/run-r12")
    ),
    (
      "{\"DOI\":\"10.5555/run-r13\",\"abstract\":" + s(Sentinel) + ",\"title\":[",
      Some("MALFORMED_JSON"),
      None
    ),
    ("[" + s(Sentinel) + "]", Some("NOT_A_JSON_OBJECT"), None),
    ("", Some("BLANK_LINE"), None)
  )

  // The last line has no LF; it is a valid work.
  private lazy val lastLine = cr("10.5555/run-last")
  private lazy val batchBytes: Array[Byte] =
    utf8(batch.map(_._1 + "\n").mkString + lastLine)
  private lazy val batchStarts: Vector[Long] = offsets(batch.map(c => utf8(c._1)))
  private lazy val run: SRun = runCrossref("j02-crossref-batch", batchBytes)
  private lazy val rejects: Vector[SourceRejectRecord] =
    crPublished(run, SourceOutputs.Rejects).map(l =>
      SourceRejectRecord.read(l).fold(e => fail(e.toString), identity)
    )

  test("DEFENSIVE: a mixed CROSSREF batch succeeds and every line has exactly one outcome") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    val n = batch.size + 1L
    val rejected = batch.count(_._2.isDefined).toLong
    assertResult(n)(run.counter(CrossrefCounters.Input))
    assertResult(rejected)(run.counter(CrossrefCounters.Rejected))
    assertResult(n - rejected)(run.counter(CrossrefCounters.Accepted))
    assertResult(rejected)(rejects.size.toLong)
    assertResult(1L)(run.counter(CrossrefCounters.NoFinalNewline))
    assertResult(1L)(run.counter(CrossrefCounters.MissingKey))
  }

  test("DEFENSIVE: each reject has its reason at its offset, the label, the run and the DOI key") {
    val byOffset = rejects.map(r => r.offset -> r).toMap
    val wrong = batch.zip(batchStarts).flatMap { case ((line, want, key), at) =>
      val got = byOffset.get(at)
      val problems = Vector(
        if (got.map(_.reason.wire) != want)
          Some(s"$at: expected $want got ${got.map(_.reason.wire)}")
        else None,
        got.filter(_.key != key).map(r => s"$at: key ${r.key}, expected $key")
      ).flatten
      problems
    }
    assertResult(Vector.empty)(wrong)
    rejects.foreach { r =>
      assertResult(Job)(r.job)
      assertResult(SourceType.Crossref)(r.source)
      assertResult(CrSnapshot)(r.snapshot)
      assertResult(run.runId)(r.runId)
      assertResult("FILE_BYTE")(r.offsetBasis.wire)
      val i = batchStarts.indexOf(r.offset)
      val bytes = utf8(batch(i)._1)
      assertResult(bytes.length.toLong)(r.byteLength)
      assertResult("sha256:" + sha(bytes))(r.sha256)
    }
  }

  test("DEFENSIVE: every Crossref reject has excerpt \"\" and counts REJECT_EXCERPT_SUPPRESSED") {
    assert(rejects.nonEmpty)
    rejects.foreach(r => assertResult("", r.reason.wire)(r.excerpt))
    val t = tallies(crPublished(run, SourceOutputs.FieldTallies))
    assertResult(Some(rejects.size.toLong))(t.get("REJECT_EXCERPT_SUPPRESSED"))
  }

  test("DEFENSIVE: the not-requested sentinel is in no byte of the run, rejects included") {
    val files = regularFiles(run.runDir)
    assert(files.exists(_.toString.contains("rejects")))
    // A file deleted under the run's hadoop-tmp between the walk and its read is counted and left
    // out (4J-0 G-3): its bytes are no longer in the run. Every other read failure is rethrown.
    val vanishable = VanishTolerance.vanishableRootOf(run.runDir)
    val hits = files.filter(f =>
      VanishTolerance
        .readTolerant(f, vanishable)
        .exists(bytes => new String(bytes, StandardCharsets.ISO_8859_1).contains(Sentinel))
    )
    assertResult(Vector.empty)(hits)
    val t = tallies(crPublished(run, SourceOutputs.FieldTallies))
    Seq("ABSTRACT", "SUBJECT", "REFERENCE", "FUNDER", "LICENSE", "LINK").foreach { k =>
      assert(t.get(k + "_NOT_PROCESSED").exists(_ >= 2L), s"$k: $t")
    }
  }

  test("DEFENSIVE: counters are the 42-name catalog only, and a 0 counter is absent (23 OQ-C2-4)") {
    val have = userCounters(run)
    val groups = have.keys.map(_._1).toSet
    assertResult(Set("ScholarChainIngest", "ScholarChainCrossref"))(groups)
    have.foreach { case ((g, n), v) =>
      if (g == "ScholarChainIngest") assert(IngestCounters.contains(n), n)
      else assert(CrossrefGroupCounters.contains(n), n)
      assert(v != 0L, s"$g/$n is present with value 0")
    }
    val c = (n: String) => have.getOrElse(("ScholarChainCrossref", n), 0L)
    val accepted = have(("ScholarChainIngest", "ACCEPTED"))
    assertResult(accepted)(c("YEAR_POPULATED") + c("YEAR_ABSENT"))
    assertResult(accepted)(c("VENUE_POPULATED") + c("VENUE_ABSENT"))
    assertResult(accepted)(c("ASSERTIONS_DOI"))
    assertResult(have(("ScholarChainIngest", "REJECTED")))(
      RejectReasons.map(r => c("REJECT_" + r)).sum
    )
    assertResult(1L)(c("ASSERTIONS_ORCID"))
    assertResult(1L)(c("ASSERTIONS_ROR"))
  }

  test("DEFENSIVE: field tallies are catalog names with positive counts") {
    val lines = crPublished(run, SourceOutputs.FieldTallies)
    val t = tallies(lines)
    assertResult(lines.size)(t.size)
    t.foreach { case (k, v) =>
      assert(TallyNames.contains(k), k)
      assert(v > 0L, k)
    }
  }

  test(
    "DEFENSIVE: provenance on every record: DOI, run ID, crossref-slice-v1, label, no batch ID"
  ) {
    val works = crPublished(run, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    assertResult(6)(works.size)
    val byWork = works.map(w => w.workId -> w.sourceRecordId).toMap
    def check(p: Provenance, rid: String): Unit = {
      assertResult(Job)(p.producer)
      assertResult(run.runId)(p.runId)
      assertResult(Some(Policy))(p.policyVersion)
      assertResult(Vector(SourceRef.create(SourceType.Crossref, CrSnapshot, rid).toOption.get))(
        p.sources
      )
    }
    works.foreach { w =>
      assertResult(Some(w.sourceRecordId))(w.doi)
      assertResult("crossref:" + w.sourceRecordId)(w.workId.value)
      check(w.provenance, w.sourceRecordId)
    }
    assert(works.exists(_.sourceRecordId == "10.5555/run-a3"))
    val mentions =
      crPublished(run, SourceOutputs.Mentions).map(l => AuthorMention.read(l).toOption.get)
    mentions.foreach(m => check(m.provenance, byWork(m.workId)))
    val byMention = mentions.map(m => m.mentionId.value -> byWork(m.workId)).toMap
    crPublished(run, SourceOutputs.Assertions)
      .map(l => SourceIdentifierAssertion.read(l).toOption.get)
      .foreach { a =>
        val rid =
          if (a.subjectKind == SourceSubjectKind.Work)
            byWork(WorkId.parse(a.subjectId).toOption.get)
          else byMention(a.subjectId)
        check(a.provenance, rid)
      }
    val venues = crPublished(run, SourceOutputs.Venues).map(l => Venue.read(l).toOption.get)
    assertResult(Vector("Adv Run Venue"))(venues.map(_.name))
    venues.foreach { v =>
      assertResult(Vector.empty)(v.provenance.sources)
      assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
      assertResult(Some(Policy))(v.provenance.policyVersion)
      assertResult(run.runId)(v.provenance.runId)
    }
    val m = jsonObject(fileText(run.runDir.resolve("run-manifest.json")))
    assertResult(Some(Policy))(str(m, "policyVersion"))
    assertResult(Some(CrSnapshot))(str(m, "snapshot"))
    assert(!outputText(run).contains(BatchId))
  }

  test("DEFENSIVE: the CROSSREF outputs are the OPENALEX set plus venues; three stay empty") {
    val dirs = entryNames(run.outputDir).filter(n => Files.isDirectory(run.outputDir.resolve(n)))
    val allowed = SourceOutputs.All.map(_.directory).toSet + "venues"
    assertResult(Set.empty)(dirs -- allowed)
    Seq(SourceOutputs.Associations, SourceOutputs.Institutions, SourceOutputs.Topics).foreach { o =>
      assertResult(Vector.empty, o.directory)(crPublished(run, o))
    }
  }

  // ---- the gate matrix (16 §6 T-R6, re-target set of §7) -----------------------------------------

  private lazy val openAlexRun: SRun =
    runLines("j02-crossref-gate-openalex", Seq(work(7400000001L), work(7400000002L)))

  test("DEFENSIVE: gate matrix: a CROSSREF run opens as CROSSREF only") {
    assert(openAs(run, SourceType.Crossref).isRight, openAs(run, SourceType.Crossref))
    assertResult(Some("WRONG_SOURCE"))(refusalOf(openAs(run, SourceType.OpenAlex)))
    val wrongRun = PublicationGate.openSource(
      localFs,
      hadoopPath(run.runDir),
      freshRunId(),
      CrSnapshot,
      SourceType.Crossref
    )
    assertResult(Some("WRONG_RUN_ID"))(refusalOf(wrongRun))
    val wrongLabel = PublicationGate.openSource(
      localFs,
      hadoopPath(run.runDir),
      run.runId,
      "crossref-doi-cohort-2026-11-05",
      SourceType.Crossref
    )
    assertResult(Some("WRONG_SNAPSHOT"))(refusalOf(wrongLabel))
  }

  test(
    "DEFENSIVE: gate matrix: an OPENALEX run opened as CROSSREF is WRONG_SOURCE after the read"
  ) {
    assertResult(RunOutcome.Succeeded, openAlexRun.describe)(openAlexRun.outcome)
    assert(openAs(openAlexRun, SourceType.OpenAlex).isRight)
    assertResult(Some("WRONG_SOURCE"))(refusalOf(openAs(openAlexRun, SourceType.Crossref)))
    val nowhere = PublicationGate.openSource(
      localFs,
      hadoopPath(openAlexRun.root.resolve("nowhere")),
      openAlexRun.runId,
      openAlexRun.snapshot,
      SourceType.Crossref
    )
    assert(nowhere.isLeft)
    assert(refusalOf(nowhere) != Some("WRONG_SOURCE"), "CROSSREF was refused before any read")
  }

  // Re-targeted in 4K (4K-J02-TE-2, phase-4k/17 Order A): the gate now reads ORCID, so ORCID leaves
  // the "other" set. A CROSSREF run opened as ORCID is WRONG_SOURCE only after the read (rule 3).
  test("DEFENSIVE: gate matrix: a CROSSREF run opened as ORCID is WRONG_SOURCE after the read") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(Some("WRONG_SOURCE"))(refusalOf(openAs(run, SourceType.Orcid)))
    val nowhere = PublicationGate.openSource(
      localFs,
      hadoopPath(run.root.resolve("nowhere")),
      run.runId,
      CrSnapshot,
      SourceType.Orcid
    )
    assert(nowhere.isLeft)
    assert(refusalOf(nowhere) != Some("WRONG_SOURCE"), "ORCID was refused before any read")
  }

  test("DEFENSIVE: gate matrix: every other source is WRONG_SOURCE with no read") {
    val readable = Set[SourceType](SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)
    val others = SourceType.values.filterNot(readable)
    assertResult(SourceType.values.size - 3)(others.size)
    assert(others.contains(SourceType.OpenCitations))
    others.foreach { t =>
      assertResult(Some("WRONG_SOURCE"), t.wire)(refusalOf(openAs(run, t)))
      val nowhere = PublicationGate.openSource(
        localFs,
        hadoopPath(run.root.resolve("nowhere")),
        run.runId,
        CrSnapshot,
        t
      )
      assertResult(Some("WRONG_SOURCE"), t.wire + " (no directory)")(refusalOf(nowhere))
    }
  }

  // ---- collisions and venue groups (16 §4) --------------------------------------------------------

  private lazy val collisionLines: Vector[String] = Vector(
    cr(
      "10.5555/ADV-COLL",
      fields = Seq("container-title" -> arr(s("Adv Coll Venue")), authors(crAuthor()))
    ),
    cr(
      "10.5555/adv-coll",
      fields = Seq("container-title" -> arr(s("Adv Coll Venue")), authors(crAuthor()))
    ),
    cr("10.5555/adv-dup", fields = Seq("container-title" -> arr(s("Adv Dup Venue")))),
    cr("10.5555/adv-dup", fields = Seq("container-title" -> arr(s("Adv Dup Venue")))),
    cr("10.5555/adv-vv1", fields = Seq("container-title" -> arr(s("Adv Variant")))),
    cr("10.5555/adv-vv2", fields = Seq("container-title" -> arr(s("ADV  variant"))))
  )
  private lazy val collisions: SRun = runCrossrefLines("j02-crossref-collisions", collisionLines)

  test("DEFENSIVE: a case-only DOI collision publishes nothing of that work and counts CONFLICT") {
    assertResult(RunOutcome.Succeeded, collisions.describe)(collisions.outcome)
    val conflicts = crPublished(collisions, SourceOutputs.Conflicts)
    assertResult(2)(conflicts.size)
    conflicts.foreach(c => assert(c.contains("crossref:10.5555/adv-coll"), c))
    val works = crPublished(collisions, SourceOutputs.Works)
    assert(!works.exists(_.contains("crossref:10.5555/adv-coll")))
    assert(
      !crPublished(collisions, SourceOutputs.Mentions).exists(
        _.contains("crossref:10.5555/adv-coll")
      )
    )
    assert(
      !crPublished(collisions, SourceOutputs.Assertions).exists(
        _.contains("crossref:10.5555/adv-coll")
      )
    )
    assertResult(1L)(collisions.counter(CrossrefCounters.Conflict))
    assertResult(2L)(collisions.counter(CrossrefCounters.ConflictBundles))
    val stat = crPublished(collisions, SourceOutputs.Stats)
      .map(jsonObject)
      .find(f => str(f, "key").contains("W|crossref:10.5555/adv-coll"))
      .get
    assertResult(Some(WireValue.WBool(true)))(stat.get("conflict"))
  }

  test("DEFENSIVE: byte-equal bundles publish one work and count DUPLICATE once; venues none") {
    val works =
      crPublished(collisions, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    assertResult(1)(works.count(_.sourceRecordId == "10.5555/adv-dup"))
    assertResult(Set("10.5555/adv-dup", "10.5555/adv-vv1", "10.5555/adv-vv2"))(
      works.map(_.sourceRecordId).toSet
    )
    assertResult(1L)(collisions.counter(CrossrefCounters.Duplicate))
    assertResult(3L)(collisions.counter(CrossrefCounters.PublishedWorks))
  }

  test("DEFENSIVE: one venue ID with two distinct lines publishes both and counts VENUE_VARIANT") {
    val venues = crPublished(collisions, SourceOutputs.Venues).map(l => Venue.read(l).toOption.get)
    val variant = venues.filter(_.normalizedName == "adv variant")
    assertResult(Set("Adv Variant", "ADV  variant"))(variant.map(_.name).toSet)
    assertResult(1)(variant.map(_.venueId).distinct.size)
    assertResult(1)(venues.count(_.name == "Adv Dup Venue"))
    assertResult(1L)(collisions.counter(CrossrefCounters.VenueVariant))
    assertResult(venues.size.toLong)(collisions.counter(CrossrefCounters.PublishedVenues))
    val stats = crPublished(collisions, SourceOutputs.Stats).map(jsonObject)
    val v = stats.find(f => str(f, "key").contains("V|" + variant.head.venueId.value)).get
    assertResult(Some("venue"))(str(v, "kind"))
    assertResult(Some(2L))(num(v, "values"))
    assertResult(Some(2L))(num(v, "distinct"))
    val dup = venues.find(_.name == "Adv Dup Venue").get
    val d = stats.find(f => str(f, "key").contains("V|" + dup.venueId.value)).get
    assertResult(Some(2L))(num(d, "values"))
    assertResult(Some(1L))(num(d, "distinct"))
  }

  // Ruling R-C4-3 (phase-4g/29): the venue of a DOI collision is published; its works-by-venueId
  // pointer resolves only to the colliding work's conflicts lines, and no work line names it.
  test("DEFENSIVE: R-C4-3: a collision's venue is published; its pointer reaches only conflicts") {
    assertResult(RunOutcome.Succeeded, collisions.describe)(collisions.outcome)
    val venues = crPublished(collisions, SourceOutputs.Venues).map(l => Venue.read(l).toOption.get)
    val coll = venues.filter(_.name == "Adv Coll Venue")
    assertResult(1, "the collision's venue is published once")(coll.size)
    val id = coll.head.venueId
    assertResult(Some("works-by-venueId:" + id.value))(coll.head.provenance.sourcesPointer)
    assertResult(Vector.empty)(coll.head.provenance.sources)
    val works =
      crPublished(collisions, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    assertResult(Vector.empty, "no work line names the collision's venue")(
      works.filter(_.venueId.contains(id))
    )
    val conflicts = crPublished(collisions, SourceOutputs.Conflicts)
    val naming = conflicts.filter(l => SourceBundle.read(l).toOption.get.work.venueId.contains(id))
    assertResult(2, "both colliding bundles name the venue")(naming.size)
    naming.foreach(l => assert(l.contains("crossref:10.5555/adv-coll"), l))
    assertResult(conflicts.size)(naming.size)
  }

  // ---- the inherited J02 framing suite under CROSSREF ---------------------------------------------

  private val RecordLimit = 2048

  private def padTo(n: Int, doi: String): Array[Byte] = {
    val base = cr(doi, fields = Seq("title" -> arr(s("T"))))
    val pad = n - utf8(base).length
    require(pad >= 0)
    utf8(cr(doi, fields = Seq("title" -> arr(s("T" + ("p" * pad))))))
  }

  private val bom = Array(0xef, 0xbb, 0xbf).map(_.toByte)

  private lazy val framing: Vector[(Array[Byte], Option[String], String)] = Vector(
    (utf8(cr("10.5555/f-01")), None, "valid"),
    (utf8("{\"DOI\":"), Some("MALFORMED_JSON"), "truncated"),
    (
      utf8(cr("10.5555/f-02", raw = Seq("title" -> arr(s("again"))))),
      Some("MALFORMED_JSON"),
      "duplicate key"
    ),
    (
      utf8(cr("10.5555/f-03", fields = Seq("x" -> ("[" * 70 + "]" * 70)))),
      Some("JSON_TOO_DEEP"),
      "deep"
    ),
    (utf8("[" * 70), Some("JSON_TOO_DEEP"), "deep and malformed: depth wins"),
    (bom ++ utf8(cr("10.5555/f-04")), Some("INVALID_ENCODING"), "BOM"),
    (bom ++ utf8("{"), Some("INVALID_ENCODING"), "BOM and malformed: encoding wins"),
    (utf8(cr("10.5555/f-05") + "\r"), None, "CRLF"),
    (
      utf8(cr("10.5555/f-06", fields = Seq("title" -> "[\"a\u0000b\"]"))),
      Some("MALFORMED_JSON"),
      "raw NUL"
    ),
    (
      utf8(cr("10.5555/f-07", fields = Seq("title" -> "[\"a\tb\"]"))),
      Some("MALFORMED_JSON"),
      "raw tab"
    ),
    (
      utf8("{\"DOI\":\"10.5555/f-08\",\"title\":[\"a") ++ Array(0xc3, 0x28).map(_.toByte) ++ utf8(
        "\"]}"
      ),
      Some("INVALID_ENCODING"),
      "invalid UTF-8"
    ),
    (
      utf8("{\"DOI\":\"10.5555/f-09\",\"title\":[\"a") ++ Array(0xc0, 0xaf).map(_.toByte) ++ utf8(
        "\"]}"
      ),
      Some("INVALID_ENCODING"),
      "overlong UTF-8"
    ),
    (
      utf8("{\"DOI\":\"10.5555/f-10\",\"title\":[\"a") ++ Array(0xed, 0xa0, 0x80).map(_.toByte) ++
        utf8("\"]}"),
      Some("INVALID_ENCODING"),
      "UTF-8 surrogate code point"
    ),
    (Array.emptyByteArray, Some("BLANK_LINE"), "empty line"),
    (utf8("  \t\r"), Some("BLANK_LINE"), "whitespace line"),
    (utf8("[1,2]"), Some("NOT_A_JSON_OBJECT"), "array"),
    (utf8("\"x\""), Some("NOT_A_JSON_OBJECT"), "string"),
    (utf8("null"), Some("NOT_A_JSON_OBJECT"), "null"),
    (utf8(cr("10.5555/f-11") + " x"), Some("MALFORMED_JSON"), "trailing content"),
    (padTo(RecordLimit, "10.5555/f-12"), None, "at maxRecordBytes"),
    (padTo(RecordLimit + 1, "10.5555/f-13"), Some("RECORD_TOO_LARGE"), "one past maxRecordBytes"),
    (bom ++ utf8("[" * 3000), Some("RECORD_TOO_LARGE"), "oversize wins over BOM and depth"),
    (
      utf8(cr("10.5555/f-14", fields = Seq("title" -> "[\"\\ud800\"]"))),
      Some("INVALID_TEXT"),
      "escaped surrogate"
    ),
    (
      utf8(cr("10.5555/f-15", fields = Seq("title" -> arr(s("line\u2028sep"))))),
      None,
      "U+2028 is ordinary"
    )
  )
  private lazy val framingStarts = offsets(framing.map(_._1))
  private lazy val framingRun = runCrossref(
    "j02-crossref-framing",
    joinBytes(framing.map(_._1)) ++ utf8(cr("10.5555/f-99")),
    bounds = withLines(_.copy(maxRecordBytes = RecordLimit))
  )
  private lazy val framingRejects =
    crPublished(framingRun, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)

  test("DEFENSIVE: framing under CROSSREF: each line gets the first failing line-level reason") {
    assertResult(RunOutcome.Succeeded, framingRun.describe)(framingRun.outcome)
    assertResult(framing.size + 1L)(framingRun.counter(CrossrefCounters.Input))
    val byOffset = framingRejects.map(r => r.offset -> r.reason.wire).toMap
    val wrong = framing.zip(framingStarts).flatMap { case ((_, want, label), at) =>
      val got = byOffset.get(at)
      if (got != want) Some(s"$label at $at: expected $want got $got") else None
    }
    assertResult(Vector.empty)(wrong)
    assertResult(1L)(framingRun.counter(CrossrefCounters.NoFinalNewline))
  }

  test(
    "DEFENSIVE: framing under CROSSREF: byteLength and sha256 cover every byte; excerpt is \"\""
  ) {
    framingRejects.foreach { r =>
      val i = framingStarts.indexOf(r.offset)
      val (bytes, _, label) = framing(i)
      assertResult(bytes.length.toLong, label)(r.byteLength)
      assertResult("sha256:" + sha(bytes), label)(r.sha256)
      assertResult("", label)(r.excerpt)
      assertResult(SourceType.Crossref, label)(r.source)
    }
    val big = framing.indexWhere(_._3 == "oversize wins over BOM and depth")
    assertResult(3003L)(framingRejects.find(_.offset == framingStarts(big)).get.byteLength)
    val works =
      crPublished(framingRun, SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    assert(works.exists(_.sourceRecordId == "10.5555/f-05"), "the CRLF line")
    assert(works.exists(_.title == "line\u2028sep"))
    assert(works.exists(_.sourceRecordId == "10.5555/f-99"), "the final line without LF")
  }

  test("DEFENSIVE: every split size frames each Crossref line once and publishes the same bytes") {
    val bytes = joinBytes((1 to 4).map(i => utf8(cr("10.5555/split-" + i))))
    def worksOf(split: Long) = {
      val r = runCrossref("j02-crossref-split-" + split, bytes, splitBytes = split)
      assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
      assertResult(4L)(r.counter(CrossrefCounters.Input))
      crPublished(r, SourceOutputs.Works).map(_.replace(r.runId.value, "<RUN_ID>")).sorted
    }
    val whole = worksOf(1L << 30)
    assertResult(4)(whole.size)
    assertResult(whole)(worksOf(1L))
    assertResult(whole)(worksOf(97L))
  }

  // ---- mislabelled sources (16 §6 T-R7) ------------------------------------------------------------

  test(
    "DEFENSIVE: CROSSREF over the OpenAlex sample rejects all 5 lines as MISSING_ID, no excerpt"
  ) {
    val bytes = Files.readAllBytes(repositoryRoot.resolve(OpenAlexSamplePath))
    val r =
      runCrossref("j02-crossref-mislabel", bytes, evidence = SourceEvidenceClass.RealApiSample)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val rej =
      crPublished(r, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)
    assertResult(5)(rej.size)
    rej.foreach { x =>
      assertResult("MISSING_ID")(x.reason.wire)
      assertResult("")(x.excerpt)
      assertResult(None)(x.key)
    }
    assertResult(Vector.empty)(crPublished(r, SourceOutputs.Works))
    assertResult(5L)(r.counter(CrossrefCounters.MissingKey))
  }

  test("DEFENSIVE: OPENALEX over the Crossref sample rejects all 28 lines as MISSING_ID") {
    val (root, input) = stage("j02-openalex-mislabel", Files.readAllBytes(sample))
    val r = runParams(
      root,
      paramsFor(root, input, evidence = SourceEvidenceClass.RealApiSample)
    )
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val rej = published(r, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)
    assertResult(28)(rej.size)
    rej.foreach(x => assertResult("MISSING_ID")(x.reason.wire))
    assertResult(Vector.empty)(published(r, SourceOutputs.Works))
    assert(rej.forall(_.source == SourceType.OpenAlex))
  }

  // ---- refusals (16 §6, 17 §4 T-R8) ------------------------------------------------------------------

  private def refusedBeforeWrite(
      label: String,
      snapshot: String,
      source: SourceType
  ): SourceRunResult = {
    val (root, input) = stage(label, utf8(cr("10.5555/refused") + "\n"))
    val r = SourcePipeline.run(paramsFor(root, input, snapshot = snapshot, source = source))
    assertResult(RunOutcome.Refused, s"$label: ${r.detail}")(r.outcome)
    assert(!Files.exists(r.runDir), s"$label wrote its run directory")
    assertResult(Vector.empty, label)(r.jobs)
    assertResult(false, label)(r.sourcePublished)
    r
  }

  test("DEFENSIVE: CROSSREF with the batch ID or a malformed label is REFUSED before any write") {
    val labels = Vector(
      BatchId,
      "crossref-doi-cohort-2026-11-04-b12",
      "crossref-doi-cohort-2026-11-4",
      "crossref-doi-cohort-20261104",
      "crossref-doi-cohort-2026-11-04x",
      "Crossref-doi-cohort-2026-11-04",
      "adv-openalex-synthetic"
    )
    labels.foreach(l => refusedBeforeWrite("j02-crossref-label", l, SourceType.Crossref))
  }

  // Re-targeted in 4K (4K-J02-TE-2, phase-4k/17 Order A): ORCID is now read by J02, so it joins the
  // supported set. Every other source is still REFUSED before any write, with every assertion of
  // refusedBeforeWrite.
  test(
    "DEFENSIVE: every source but OPENALEX, CROSSREF and ORCID is REFUSED as UNSUPPORTED_SOURCE"
  ) {
    val supported = Set[SourceType](SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)
    val others = SourceType.values.filterNot(supported)
    assertResult(SourceType.values.size - 3)(others.size)
    assert(others.contains(SourceType.OpenCitations))
    others.foreach { t =>
      val r = refusedBeforeWrite("j02-unsupported-" + t.wire.toLowerCase, CrSnapshot, t)
      assertResult(Some("UNSUPPORTED_SOURCE"), t.wire)(r.refusal.map(_.code))
    }
  }

  test("DEFENSIVE: ORCID under the Crossref snapshot label is dispatched, not refused") {
    val (root, input) = stage("j02-orcid-crossref-label", utf8(cr("10.5555/orcid-dispatch") + "\n"))
    val r =
      SourcePipeline.run(paramsFor(root, input, snapshot = CrSnapshot, source = SourceType.Orcid))
    assert(r.refusal.isEmpty, "ORCID was refused before the run")
    assertResult(RunOutcome.Succeeded)(r.outcome)
    val report = r.jobs.find(_.job == Job)
    assert(report.isDefined, "ORCID ran no J02 job")
    assertResult(1L)(report.map(_.counter(OrcidCounters.Rejected)).getOrElse(0L))
    assertResult(0L)(report.map(_.counter(OrcidCounters.Claims)).getOrElse(0L))
  }

  // ---- catalogs (16 §5, 23 OQ-C2-1) ---------------------------------------------------------------------

  test("DEFENSIVE: the counter catalog is exactly the 42 names of 16 §5, in two groups") {
    val cat = CrossrefCounters.Catalog
    assertResult(42)(cat.size)
    assert(cat.size <= 64)
    assertResult(cat.size)(cat.distinct.size)
    assertResult(
      IngestCounters.map("ScholarChainIngest" -> _).toSet ++
        CrossrefGroupCounters.map("ScholarChainCrossref" -> _).toSet
    )(
      cat.map(c => c.group -> c.name).toSet
    )
    assert(cat.forall(_.name.length <= 64))
    assertResult(RejectReasons)(SourceRejectReason.values.map(_.wire))
  }

  test(
    "DEFENSIVE: the tally catalog is exactly the 106 names of 16 §5, each at most 64 characters"
  ) {
    assertResult(106)(TallyNames.size)
    assertResult(106)(TallyNames.distinct.size)
    assertResult(TallyNames.toSet)(CrossrefFieldTally.Catalog.toSet)
    assertResult(106)(CrossrefFieldTally.Catalog.size)
    assert(CrossrefFieldTally.Catalog.size <= 128)
    assert(CrossrefFieldTally.Catalog.forall(_.length <= 64))
    TallyNames.foreach(n => assert(CrossrefFieldTally.isKnown(n), n))
    assert(!CrossrefFieldTally.isKnown("FIELD_MISSING_NAME"))
  }

  test("DEFENSIVE: the C2 expected file lists the same 42 counters and 106 tallies") {
    val e = ujson.read(
      Files.readAllBytes(
        repositoryRoot.resolve(
          "tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json"
        )
      )
    )
    val counters = e("counters").obj.toVector.flatMap { case (g, cs) => cs.obj.keys.map(g -> _) }
    assertResult(CrossrefCounters.Catalog.map(c => c.group -> c.name).toSet)(counters.toSet)
    assertResult(TallyNames.toSet)(e("tallies").obj.keySet.toSet)
  }
}
