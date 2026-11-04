package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}
import java.text.Normalizer
import java.util.Locale

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Work order 4F-TEST-4 item 3: the dblp-slice-v2 record types (phase-4f 22 sections 3 and 9, as
// amended by 24 and 26) through the public J01 -> J07 -> J08 driver, compared with test-engineer's
// own independent T1 expectation files (work order 4F-T1, SHA-256 recorded in phase-4f
// gates/t1-record before the step 3 change existed):
//
//   (a) the tracked raw subset with the tracked declarations, run as `--evidence-class
//       REAL_RAW_EXTRACT` (the human decision recorded in phase-4f 39), against
//       expected/dblp-types-raw.expected.json; and the code-point table of that file asserted
//       against the running JDK 17 (NFC and lower-casing, 20 T4);
//   (b) the synthetic adversarial document against expected/dblp-types-adversarial.expected.json,
//       and its code-point table;
//   (c) the one-case refusal document: REFUSED, exit 2, FRAMING_FAILED TOP_LEVEL_TEXT. The offset
//       and the detail are not asserted (OQ-T1-3).
//
// Compared, record by record: the decision and reason; every work field, ID and provenance; every
// mention; venues and their work counts; every reject's offset, length, hash and excerpt; every
// J01, J07 and J08 counter the file lists; team sizes, team members and authorships; and every
// coauthor pair. The files are read, never written. Owner of any failure: hadoop-engineer.
class DblpTypeCoverageAdversarialSpec extends AnyFunSuite {

  private val resources = repositoryRoot.resolve("tests/adversarial/hadoop/src/test/resources")
  private val rawPart =
    repositoryRoot.resolve("datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml")
  private val declarations =
    repositoryRoot.resolve("datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd")
  private val adversarialDocument =
    resources.resolve("dblp-types/adversarial-types.synthetic.xml")
  private val refusalDocument =
    resources.resolve("dblp-types/nested-same-tag.refusal.synthetic.xml")

  private def expectedFile(name: String): ujson.Value =
    ujson.read(fileText(resources.resolve("expected").resolve(name)))

  private lazy val rawExpected = expectedFile("dblp-types-raw.expected.json")
  private lazy val advExpected = expectedFile("dblp-types-adversarial.expected.json")

  private def fileBinding(info: ujson.Value, file: Path): Vector[String] = {
    val bytes = Files.readAllBytes(file)
    val want = (info("bytes").num.toLong, info("sha256").str)
    val got = (bytes.length.toLong, "sha256:" + sha256Hex(bytes))
    if (want == got) Vector.empty else Vector(s"$file: expected file names $want, file is $got")
  }

  // ---- runs -------------------------------------------------------------------------------------

  /** The raw subset through the runner's own argument parser, exactly as the CLI flags read. */
  private lazy val rawRun: Run = {
    val root = freshWorkDir("types-raw")
    val parsed = RunnerArguments.parse(
      Array(
        "--input",
        rawPart.toString,
        "--evidence-class",
        "REAL_RAW_EXTRACT",
        "--snapshot",
        "adv-dblp-raw-subset",
        "--base-commit",
        BaseCommit,
        "--tree-statement",
        TreeStatement,
        "--run-root",
        root.resolve("runs").toString,
        "--declarations",
        declarations.toString
      )
    )
    val args = parsed.fold(e => fail("the runner refused the arguments: " + e), identity)
    assertResult(EvidenceClass.RealRawExtract)(args.evidenceClass)
    runParams(root, args.params)
  }

  private lazy val advRun: Run = {
    val root = freshWorkDir("types-adversarial")
    runParams(
      root,
      paramsFor(
        root,
        adversarialDocument,
        declarations = Some(declarations),
        evidence = EvidenceClass.Synthetic
      )
    )
  }

  // ---- comparison -------------------------------------------------------------------------------

  private def lines(run: Run, job: String, output: NamedOutput): Vector[ujson.Value] =
    published(run, job, output).map(ujson.read(_))

  private def strs(v: ujson.Value): Vector[String] = v.arr.map(_.str).toVector

  private def optStr(v: ujson.Value): Option[String] = v match {
    case ujson.Null => None
    case s          => Some(s.str)
  }

  private def optNum(v: ujson.Value): Option[Long] = v match {
    case ujson.Null => None
    case n          => Some(n.num.toLong)
  }

  /** Every difference between a run and an expectation file, as readable lines. */
  private def differences(run: Run, x: ujson.Value): Vector[String] = {
    val out = Vector.newBuilder[String]
    def same(what: String, want: Any, got: Any): Unit =
      if (want != got) out += s"$what: want $want, got $got"

    val policy = x("policyVersion").str
    val records = x("records").arr.toVector
    val accepted = records.filter(_("decision").str == "ACCEPTED")
    val rejected = records.filter(_("decision").str == "REJECTED")
    same("record count", records.size, accepted.size + rejected.size)

    def provenance(what: String, p: ujson.Value, producer: String, key: Option[String]): Unit = {
      same(s"$what producer", producer, p("producer").str)
      same(s"$what runId", run.runId.value, p("runId").str)
      same(s"$what policyVersion", Some(policy), optStr(p("policyVersion")))
      key.foreach { k =>
        same(
          s"$what sources",
          Vector(("DBLP", run.snapshot, k)),
          p("sources").arr.toVector
            .map(s => (s("sourceType").str, s("snapshot").str, s("recordId").str))
        )
      }
    }

    // Works, field by field.
    val works = lines(run, JobNames.Extract, ExtractOutputs.Works)
    val workByKey = works.map(w => w("sourceRecordId").str -> w).toMap
    same("work count", accepted.size, works.size)
    same("accepted keys", accepted.map(_("key").str).toSet, workByKey.keySet)
    accepted.foreach { r =>
      val key = r("key").str
      workByKey.get(key).foreach { w =>
        same(s"$key workId", r("workId").str, w("workId").str)
        same(s"$key source", "DBLP", w("source").str)
        same(s"$key recordType", Some(r("recordType").str), optStr(w("recordType")))
        same(s"$key title", r("title").str, w("title").str)
        same(s"$key normalizedTitle", r("normalizedTitle").str, w("normalizedTitle").str)
        same(s"$key year", optNum(r("year")), optNum(w("year")))
        val venueId = r("venue") match {
          case ujson.Null => None
          case v          => Some(v("venueId").str)
        }
        same(s"$key venueId", venueId, optStr(w("venueId")))
        same(s"$key doi", optStr(r("doi")), optStr(w("doi")))
        same(s"$key arxivId", None, optStr(w("arxivId")))
        same(s"$key sourceUrls", strs(r("sourceUrls")), strs(w("sourceUrls")))
        val wantAuthors = r("authors").arr.toVector.map { a =>
          (
            a("position").num.toInt,
            a("rawName").str,
            a("normalizedName").str,
            strs(a("sourceAuthorIds")),
            a("mentionId").str
          )
        }
        val gotAuthors = w("authors").arr.toVector.map { a =>
          (
            a("position").num.toInt,
            a("rawName").str,
            a("normalizedName").str,
            strs(a("sourceAuthorIds")),
            a("mentionId").str
          )
        }
        same(s"$key authors", wantAuthors, gotAuthors)
        w("authors").arr.foreach { a =>
          same(s"$key author workId", r("workId").str, a("workId").str)
          same(s"$key author homonymSuffix", None, optStr(a("homonymSuffix")))
          provenance(s"$key author", a("provenance"), JobNames.Extract, Some(key))
        }
        provenance(s"$key work", w("provenance"), JobNames.Extract, Some(key))
      }
    }

    // Per-type accepted counts come from works.recordType (22 s3), not from counters.
    val perType = x("summary")("acceptedPerRecordType").obj.toVector.collect {
      case (t, n) if n.num > 0 => t -> n.num.toInt
    }.toMap
    same(
      "accepted per recordType",
      perType,
      works.groupBy(_("recordType").str).view.mapValues(_.size).toMap
    )
    same(
      "zero-author works",
      x("summary")("zeroAuthorWorks").num.toInt,
      works.count(_("authors").arr.isEmpty)
    )

    // Mentions: every embedded author, as its own line, once.
    val embedded = works.flatMap(_("authors").arr).map(a => a("mentionId").str -> a).toMap
    val mentions = lines(run, JobNames.Extract, ExtractOutputs.Mentions)
    same("mention count", embedded.size, mentions.size)
    same("mention IDs", embedded.keySet, mentions.map(_("mentionId").str).toSet)
    mentions.foreach { m =>
      embedded
        .get(m("mentionId").str)
        .foreach(e => same("mention line " + m("mentionId").str, e, m))
    }

    // Venues and the works per venue.
    val venues = lines(run, JobNames.Extract, ExtractOutputs.Venues)
    same(
      "venues",
      x("venues").arr.toVector
        .map(v =>
          (v("venueId").str, v("name").str, v("normalizedName").str, optStr(v("venueType")))
        )
        .toSet,
      venues
        .map(v =>
          (v("venueId").str, v("name").str, v("normalizedName").str, optStr(v("venueType")))
        )
        .toSet
    )
    same("venue lines", x("venues").arr.size, venues.size)
    same(
      // The file lists one entry per (venueId, name): a name variant is a second entry of the
      // same venueId, so the works of one venueId are the sum over its entries.
      "works per venue",
      x("venues").arr.toVector
        .groupBy(_("venueId").str)
        .view
        .mapValues(_.map(_("works").num.toInt).sum)
        .toMap,
      works.flatMap(w => optStr(w("venueId"))).groupBy(identity).view.mapValues(_.size).toMap
    )
    venues.foreach(v =>
      provenance("venue " + v("venueId").str, v("provenance"), JobNames.Extract, None)
    )

    // Rejects: reason, tag, key, offset basis, offset, length, hash and excerpt.
    val rejects = lines(run, JobNames.Extract, ExtractOutputs.Rejects)
    same("reject count", rejected.size, rejects.size)
    def reject(r: ujson.Value) =
      (
        r("reason").str,
        r("offsetBasis").str,
        r("offset").num.toLong,
        r("byteLength").num.toLong,
        r("sha256").str,
        r("excerpt").str
      )
    val wantRejects = rejected.map { r =>
      val j = r("reject")
      r("key").str -> (
        r("tag").str,
        (
          r("rejectReason").str,
          j("offsetBasis").str,
          j("offset").num.toLong,
          j("byteLength").num.toLong,
          j("sha256").str,
          j("excerpt").str
        )
      )
    }.toMap
    val gotRejects = rejects.map { r =>
      optStr(r("key")).getOrElse("<no key>") -> (optStr(r("tag")).getOrElse("<no tag>"), reject(r))
    }.toMap
    same("rejects", wantRejects, gotRejects)

    // J07: team sizes, members in position order, authorships, stats, oversize report.
    val byWorkId = accepted.map(r => r("workId").str -> r).toMap
    val teams = lines(run, JobNames.Team, TeamOutputs.Teams)
    same(
      "team sizes",
      x("J07")("teams").arr.toVector.map(t => t("workId").str -> t("teamSize").num.toInt).toMap,
      teams.map(t => t("workId").str -> t("teamSize").num.toInt).toMap
    )
    same("team count", x("J07")("teamCount").num.toInt, teams.size)
    teams.foreach { t =>
      byWorkId.get(t("workId").str).foreach { r =>
        val ids = r("authors").arr.toVector.sortBy(_("position").num).map(_("mentionId").str)
        same("team members " + t("workId").str, ids, strs(t("mentionIds")))
        same("team year " + t("workId").str, optNum(r("year")), optNum(t("year")))
        provenance("team " + t("workId").str, t("provenance"), JobNames.Team, Some(r("key").str))
      }
    }
    same(
      "team stats",
      teams.map(t => t("workId").str -> t("teamSize").num.toInt).toMap,
      lines(run, JobNames.Team, TeamOutputs.Stats)
        .map(s => s("workId").str -> s("teamSize").num.toInt)
        .toMap
    )
    same(
      "authorships",
      accepted
        .flatMap(r =>
          r("authors").arr.map(a => (r("workId").str, a("mentionId").str, a("position").num.toInt))
        )
        .toSet,
      lines(run, JobNames.Team, TeamOutputs.Authorships)
        .map(a => (a("workId").str, a("mentionId").str, a("position").num.toInt))
        .toSet
    )
    val oversize = x("summary").obj.get("oversizeTeams").map(strs).getOrElse(Vector.empty)
    same(
      "oversize-teams",
      oversize.sorted,
      lines(run, JobNames.Team, TeamOutputs.OversizeTeams).map(_("workId").str).sorted
    )

    // J08: every unordered pair of the expected authors of each work, in the canonical order of
    // JOBS.md J08 (`PairOrder.canonicalizeIds`: mention A before mention B by unsigned UTF-8 byte
    // order of the IDs, which are ASCII here), with each position following its mention.
    val wantPairs = accepted.flatMap { r =>
      val as = r("authors").arr.toVector.sortBy(_("position").num)
      val n = as.size
      for {
        i <- 0 until n
        j <- i + 1 until n
      } yield {
        val (a, b) =
          if (as(i)("mentionId").str < as(j)("mentionId").str) (as(i), as(j)) else (as(j), as(i))
        (
          r("workId").str,
          a("position").num.toInt,
          b("position").num.toInt,
          a("mentionId").str,
          b("mentionId").str,
          n,
          optNum(r("year"))
        )
      }
    }
    val pairLines = publishedPairLines(run).map(ujson.read(_))
    val gotPairs = pairLines.map { p =>
      (
        p("workId").str,
        p("positionA").num.toInt,
        p("positionB").num.toInt,
        p("mentionIdA").str,
        p("mentionIdB").str,
        p("teamSize").num.toInt,
        optNum(p("year"))
      )
    }
    same("pair count", x("J08")("pairCount").num.toInt, pairLines.size)
    same("per-record pairs", accepted.map(_("pairs").num.toInt).sum, pairLines.size)
    if (wantPairs.sorted != gotPairs.sorted) {
      val w = wantPairs.toSet
      val g = gotPairs.toSet
      out += s"pairs differ: ${(w -- g).size} missing, ${(g -- w).size} unexpected, e.g. " +
        s"${(w -- g).take(2)} / ${(g -- w).take(2)}"
    }
    pairLines.take(50).foreach { p =>
      val key = byWorkId.get(p("workId").str).map(_("key").str)
      provenance("pair " + p("workId").str, p("provenance"), JobNames.Pairs, key)
    }
    same(
      "largest pair expansion",
      x("J08")("largestPairExpansion").num.toLong,
      accepted.map(_("pairs").num.toLong).max
    )

    // Counters: every one the file lists, absent equals 0 (CounterTally skips 0).
    var compared = 0
    def counters(job: String, jobKey: String): Unit =
      x("counters")(jobKey).obj.foreach {
        case (group, names) if group.startsWith("ScholarChain") =>
          names.obj.foreach { case (name, entry) =>
            val want = entry match {
              case o: ujson.Obj => o("value")
              case n            => n
            }
            val got = run.report(job).flatMap(_.counters.get(group)).flatMap(_.get(name))
            want match {
              case ujson.Null => out += s"$jobKey/$group/$name: the expected file has no value"
              case n          =>
                compared += 1
                same(s"$jobKey/$group/$name", n.num.toLong, got.getOrElse(0L))
            }
          }
        case _ => ()
      }
    counters(JobNames.Extract, "J01")
    counters(JobNames.Team, "J07")
    counters(JobNames.Pairs, "J08")
    // J01 has 59 counters (22 s3), J07 six and J08 four: none of them may be skipped silently.
    same("counters compared", 69, compared)
    x("counters")("J01")("newCountersOf22s8").obj.foreach { case (name, v) =>
      same(
        s"J01 new counter $name",
        v.num.toLong,
        run.extract(CounterName("ScholarChainDblp", name, ""))
      )
    }

    // Outcome scalars, in the result and in run-outcome.json.
    val s = x("outcomeScalars")
    same(
      "team facts",
      Some(
        TeamFacts(
          s("teams").num.toLong,
          s("maxTeamSize").num.toLong,
          s("largestPairExpansion").num.toLong,
          Some(s("pairBudget").num.toLong)
        )
      ),
      run.result.teamFacts
    )
    same(
      "maxGroupDistinctValues",
      s("maxGroupDistinctValues").num.toLong,
      run.result.maxGroupDistinctValues
    )
    val o = outcomeFile(run)
    Vector("teams", "maxTeamSize", "largestPairExpansion", "pairBudget", "maxGroupDistinctValues")
      .foreach(k => same("run-outcome " + k, Some(s(k).num.toLong), num(o, k)))
    out.result()
  }

  /** The code-point table of an expectation file, against this JVM's Normalizer and toLowerCase. */
  private def codePointDifferences(x: ujson.Value): Vector[String] = {
    def cps(text: String): Vector[String] =
      text.codePoints.toArray.toVector.map(c => f"U+$c%04X")
    def fromCps(v: ujson.Value): String =
      strs(v).map(c => new String(Character.toChars(Integer.parseInt(c.drop(2), 16)))).mkString
    def nfc(t: String) = Normalizer.normalize(t, Normalizer.Form.NFC)
    def lower(t: String) = t.toLowerCase(Locale.ROOT)
    val table = x("codePointTable")
    val out = Vector.newBuilder[String]
    def same(what: String, want: Vector[String], got: Vector[String]): Unit =
      if (want != got) out += s"$what: want $want, got $got"
    table("codePoints").arr.foreach { e =>
      val c = fromCps(ujson.Arr(e("codePoint")))
      same(e("codePoint").str + " NFC", strs(e("nfcAlone")), cps(nfc(c)))
      same(e("codePoint").str + " toLowerCase(ROOT)", strs(e("toLowerCaseRoot")), cps(lower(c)))
    }
    table("strings").arr.foreach { e =>
      val input = e("input").str
      val label = e("input").str
      same(label + " input", strs(e("inputCodePoints")), cps(input))
      same(label + " NFC", strs(e("nfc")), cps(nfc(input)))
      same(label + " lower(NFC)", strs(e("toLowerCaseRootOfNfc")), cps(lower(nfc(input))))
      same(label + " NFC(lower(NFC))", strs(e("nfcOfThat")), cps(nfc(lower(nfc(input)))))
    }
    out.result()
  }

  private def assertJdk17(): Unit =
    assertResult("17", "20 T4: the code-point tables are asserted against JDK 17")(
      System.getProperty("java.specification.version")
    )

  // ---- (a) the tracked raw subset ---------------------------------------------------------------

  test(
    "(a) the expected raw file is bound to the tracked part and declarations it was computed from"
  ) {
    assertResult("dblp-slice-v2")(rawExpected("policyVersion").str)
    assertResult(Vector.empty)(
      fileBinding(rawExpected("inputs")("part"), rawPart) ++
        fileBinding(rawExpected("inputs")("declarations"), declarations)
    )
    assertResult(40)(rawExpected("records").arr.size)
  }

  test(
    "(a) raw subset, REAL_RAW_EXTRACT: SUCCEEDED, published, and the manifest records the class"
  ) {
    val r = rawRun
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(r.result.pairsPublished, r.describe)
    assertResult("COMMITTED")(r.result.runCompletion)
    val m = manifest(r)
    assertResult(Some("REAL_RAW_EXTRACT"))(str(m, "evidenceClass"))
    assertResult(Some("REAL_RAW_EXTRACT"))(str(outcomeFile(r), "evidenceClass"))
    assertResult(Some("dblp-slice-v2"))(str(m, "policyVersion"))
    assertResult(Some(rawExpected("inputs")("part")("sha256").str))(str(m, "inputSha256"))
    assertResult(Some(declarations.toString))(str(m, "declarationsPath"))
    measure(
      s"types-raw run=${r.runDir} works=${published(r, JobNames.Extract, ExtractOutputs.Works).size} " +
        s"pairs=${publishedPairLines(r).size}"
    )
  }

  test("(a) raw subset: every record, field, ID, counter, team size and pair equals the T1 file") {
    val r = rawRun
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    val found = differences(r, rawExpected)
    measure(s"types-raw differences=${found.size}")
    assertResult(Vector.empty)(found)
  }

  test("(a) raw subset: the code-point table holds on the running JDK 17 (NFC and lower-casing)") {
    assertJdk17()
    assertResult(Vector.empty)(codePointDifferences(rawExpected))
    assert(rawExpected("codePointTable")("codePoints").arr.nonEmpty)
  }

  // ---- (b) the synthetic adversarial document ----------------------------------------------------

  test("(b) the expected adversarial file is bound to the document and declarations") {
    assertResult("dblp-slice-v2")(advExpected("policyVersion").str)
    assertResult(Vector.empty)(
      fileBinding(advExpected("inputs")("document"), adversarialDocument) ++
        fileBinding(advExpected("inputs")("declarations"), declarations)
    )
    assertResult(22)(advExpected("records").arr.size)
  }

  test(
    "(b) adversarial document: every record, field, ID, counter, team and pair equals the T1 file"
  ) {
    val r = advRun
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(Some("SYNTHETIC"))(str(manifest(r), "evidenceClass"))
    val found = differences(r, advExpected)
    measure(s"types-adversarial run=${r.runDir} differences=${found.size}")
    assertResult(Vector.empty)(found)
  }

  test("(b) adversarial document: the code-point table holds on the running JDK 17") {
    assertJdk17()
    assertResult(Vector.empty)(codePointDifferences(advExpected))
    assert(advExpected("codePointTable")("strings").arr.nonEmpty)
  }

  // ---- (c) the refusal document -----------------------------------------------------------------

  test("(c) an article nested in an article is REFUSED, exit 2, FRAMING_FAILED TOP_LEVEL_TEXT") {
    val case0 = advExpected("refusalDocuments").arr.head
    assertResult(Vector.empty)(fileBinding(case0("document"), refusalDocument))
    val want = case0("expected")
    val root = freshWorkDir("types-refusal")
    val r = runParams(
      root,
      paramsFor(root, refusalDocument, declarations = Some(declarations))
    )
    assertResult(want("outcome").str, r.describe)(r.outcome.wire)
    assertResult(want("exitCode").num.toInt)(r.outcome.exitCode)
    r.result.refusal match {
      case Some(f @ FramingFailed(reason, _, _)) =>
        assertResult(want("refusalCode").str)(f.code)
        assertResult(want("reason").str)(reason.wire)
      case other => fail(s"expected FRAMING_FAILED, got $other; ${r.describe}")
    }
    assertResult(want("jobsRun").num.toInt)(r.result.jobs.size)
    assertResult(want("runCompletion").str)(r.result.runCompletion)
    assertResult(want("pairsPublished").bool)(r.result.pairsPublished)
    assert(publishedPairs(r).isLeft)
    // OQ-T1-3: the refusal offset and the detail text are not asserted.
    assertResult(Vector("refusalOffset", "detail"))(strs(case0("notAsserted")))
  }
}
