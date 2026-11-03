package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.nio.file.attribute.{BasicFileAttributeView, FileTime}
import java.time.Instant

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{AuthorMention, WorkRecord}
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 2, entities, on real jobs through DblpPipeline.run.
//
// Specification: design section 4 and amendment 3. The table holds only internal-subset
// declarations and an explicit local declarations file. Accepted: `<!ENTITY name "value">` with
// literal characters and numeric references only, at most maxEntityValueCodePoints code points.
// Refused, run level: external, parameter, a value holding `&name;` or `<`, a redefinition with a
// different value, a table bound. Report 03 item 11 (accepted): a character reference resolving to
// `<` or `&` is refused, and so is any declaration of a predefined name. Record level: a DOCTYPE
// inside a record is FORBIDDEN_DOCTYPE, an unknown name is UNRESOLVED_ENTITY, and more allowlisted
// references than maxEntityRefsPerRecord is TOO_MANY_ENTITY_REFS (report 03 items 3 and 12).
class DblpEntityAdversarialSpec extends AnyFunSuite {

  private def prolog(subset: String, external: String = ""): String =
    XmlDeclaration + "<!DOCTYPE dblp" + external + " [\n" + subset + "\n]>\n"

  private def works(run: Run): Map[String, WorkRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Works).map { line =>
      val w = WorkRecord.read(line).fold(e => fail(s"$e: $line"), identity)
      w.sourceRecordId -> w
    }.toMap

  private def rejectReasons(run: Run): Map[Option[String], RejectReason] =
    published(run, JobNames.Extract, ExtractOutputs.Rejects).map { line =>
      val r = RejectRecord.read(line).fold(e => fail(s"$e: $line"), identity)
      r.key -> r.reason
    }.toMap

  private def assertTableRefused(
      run: Run,
      reasons: Set[EntityRefusal],
      source: DeclarationSource
  ): Unit = {
    assertResult(RunOutcome.Refused, run.describe)(run.outcome)
    run.result.refusal match {
      case Some(EntityTableRefused(reason, src, _, _)) =>
        assert(reasons(reason), s"reason $reason not in $reasons")
        assertResult(source)(src)
      case other => fail(s"expected ENTITY_TABLE_REFUSED, got $other")
    }
    assertResult(Vector.empty)(run.result.jobs)
    assert(!Files.exists(run.outputDir(JobNames.Extract)))
  }

  private val plain = inproceedings("ent/plain", Seq("Plain Author"), "Plain Title")

  test(
    "allowlisted internal entities resolve in text and attributes; predefined and numeric pass"
  ) {
    val subset = "<!ENTITY uuml \"&#252;\">\n<!ENTITY advx \"X&#x59;Z\">"
    val record = "<inproceedings key=\"ent/&uuml;\"><author>M&uuml;ller</author>" +
      "<title>A &amp; B &#x263A; &advx;</title><year>2010</year></inproceedings>"
    val run = runBytes("ent-allow", utf8(documentText(Seq(record, plain), prolog(subset))))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    val byKey = works(run)
    assertResult(Set("ent/ü", "ent/plain"))(byKey.keySet)
    val work = byKey("ent/ü")
    assertResult("A & B ☺ XYZ")(work.title)
    assertResult(Vector("Müller"))(work.authors.map(_.rawName))
    assertResult(Some(2L))(num(manifest(run), "entityCount"))
  }

  test("each refused declaration refuses the run before any job") {
    val cases: Vector[(String, String, Set[EntityRefusal])] = Vector(
      (
        "external SYSTEM",
        "<!ENTITY ext SYSTEM \"file:///nonexistent/adv.txt\">",
        Set(EntityRefusal.ExternalEntity)
      ),
      (
        "external PUBLIC",
        "<!ENTITY ext PUBLIC \"-//ADV//X\" \"file:///nonexistent/adv.txt\">",
        Set(EntityRefusal.ExternalEntity)
      ),
      (
        "unparsed NDATA",
        "<!ENTITY ext SYSTEM \"file:///nonexistent/adv.gif\" NDATA gif>",
        Set(EntityRefusal.ExternalEntity)
      ),
      ("parameter entity", "<!ENTITY % pe \"x\">", Set(EntityRefusal.ParameterEntity)),
      (
        "parameter entity reference",
        "<!ENTITY % pe \"x\">\n%pe;",
        Set(EntityRefusal.ParameterEntity)
      ),
      (
        "nested reference",
        "<!ENTITY a \"x\">\n<!ENTITY b \"&a;\">",
        Set(EntityRefusal.NestedReference)
      ),
      (
        "expansion chain",
        "<!ENTITY lol \"lol\">\n<!ENTITY lol1 \"&lol;&lol;&lol;&lol;\">\n<!ENTITY lol2 \"&lol1;&lol1;\">",
        Set(EntityRefusal.NestedReference)
      ),
      ("markup in value", "<!ENTITY m \"<b>x</b>\">", Set(EntityRefusal.MarkupInValue)),
      (
        "reference resolving to <",
        "<!ENTITY m \"&#60;b>\">",
        Set(EntityRefusal.MarkupInValue, EntityRefusal.NestedReference)
      ),
      (
        "reference resolving to &",
        "<!ENTITY m \"&#38;a;\">",
        Set(EntityRefusal.MarkupInValue, EntityRefusal.NestedReference)
      ),
      ("redefinition", "<!ENTITY r \"x\">\n<!ENTITY r \"y\">", Set(EntityRefusal.Redefinition)),
      ("predefined name", "<!ENTITY amp \"&#38;#38;\">", EntityRefusal.values.toSet),
      ("percent in a value", "<!ENTITY p \"100%\">", EntityRefusal.values.toSet)
    )
    cases.foreach { case (name, subset, reasons) =>
      withClue(name + ": ") {
        val run = runBytes("ent-refused", utf8(documentText(Seq(plain), prolog(subset))))
        assertTableRefused(run, reasons, DeclarationSource.InternalSubset)
      }
    }
  }

  test("a repeated declaration with the same value is not a redefinition") {
    val subset = "<!ENTITY same \"S\">\n<!ENTITY same \"S\">"
    val record =
      "<inproceedings key=\"ent/same\"><author>A</author><title>&same;</title></inproceedings>"
    val run = runBytes("ent-same", utf8(documentText(Seq(record), prolog(subset))))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult("S")(works(run)("ent/same").title)
  }

  test("table bounds: maxEntityCount and maxEntityValueCodePoints, counted in code points") {
    val limits =
      PipelineBounds.design.copy(entities = IngestBounds.entities.copy(maxEntityCount = 2))
    val two = "<!ENTITY e1 \"1\">\n<!ENTITY e2 \"2\">"
    val ok = runBytes("ent-count-ok", utf8(documentText(Seq(plain), prolog(two))), bounds = limits)
    assertResult(RunOutcome.Succeeded, ok.describe)(ok.outcome)
    val three = two + "\n<!ENTITY e3 \"3\">"
    assertTableRefused(
      runBytes("ent-count", utf8(documentText(Seq(plain), prolog(three))), bounds = limits),
      Set(EntityRefusal.TooManyEntities),
      DeclarationSource.InternalSubset
    )

    // 16 supplementary code points are 32 UTF-16 units. The bound is in code points.
    val bold = "𝐀"
    val sixteen = s"<!ENTITY wide \"${bold * 16}\">"
    val record =
      "<inproceedings key=\"ent/wide\"><author>A</author><title>&wide;</title></inproceedings>"
    val wide = runBytes("ent-wide", utf8(documentText(Seq(record), prolog(sixteen))))
    assertResult(RunOutcome.Succeeded, wide.describe)(wide.outcome)
    assertResult(bold * 16)(works(wide)("ent/wide").title)
    val seventeen = s"<!ENTITY wide \"${bold * 17}\">"
    assertTableRefused(
      runBytes("ent-too-wide", utf8(documentText(Seq(record), prolog(seventeen)))),
      Set(EntityRefusal.ValueTooLong),
      DeclarationSource.InternalSubset
    )
  }

  // An external file that would resolve `canary` if anything read it. Its access time is set far
  // in the past, so any read on a relatime or strictatime mount moves it.
  private def canaryDtd(root: Path): Path = {
    val file = Files.createDirectories(root.resolve("canary")).resolve("canary.dtd")
    Files.write(file, utf8("<!ENTITY canary \"RESOLVED\">\n"))
    Files
      .getFileAttributeView(file, classOf[BasicFileAttributeView])
      .setTimes(
        FileTime.from(Instant.now()),
        FileTime.from(Instant.parse("2000-01-01T00:00:00Z")),
        null
      )
    file
  }

  private def accessTime(file: Path): FileTime =
    Files.readAttributes(file, classOf[java.nio.file.attribute.BasicFileAttributes]).lastAccessTime

  test("an external DTD named by the DOCTYPE is recorded and never opened") {
    val probe = freshWorkDir("ent-canary")
    val canary = canaryDtd(probe)
    val before = accessTime(canary)
    val uri = canary.toUri.toString
    val records = Seq(
      "<inproceedings key=\"ent/canary\"><author>A</author><title>T &canary;</title></inproceedings>",
      plain
    )
    val withSystem = XmlDeclaration + "<!DOCTYPE dblp SYSTEM \"" + uri + "\">\n"
    val withPublic =
      XmlDeclaration + "<!DOCTYPE dblp PUBLIC \"-//ADV//DTD canary//EN\" \"" + uri + "\">\n"
    val runs = Vector(withSystem, withPublic).map(p =>
      runBytes("ent-doctype", utf8(documentText(records, p)))
    )
    runs.foreach { run =>
      assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
      // Had the DTD been read, `canary` would resolve and the record would be accepted.
      assertResult(Map(Some("ent/canary") -> RejectReason.UnresolvedEntity))(rejectReasons(run))
      assertResult(Set("ent/plain"))(works(run).keySet)
      assertResult(Some(uri))(str(manifest(run), "doctypeSystemId"))
    }
    assertResult(Some("-//ADV//DTD canary//EN"))(str(manifest(runs(1)), "doctypePublicId"))
    val after = accessTime(canary)
    // Control: a read by this test moves the access time on this mount, so the check above has teeth.
    Files.readAllBytes(canary)
    val control = accessTime(canary)
    measure(s"entity-canary atime before=$before afterRuns=$after afterControlRead=$control")
    assume(
      control != before,
      "this mount does not record access times; only the entity proof stands"
    )
    assertResult(before, "the canary DTD was read by a run")(after)
  }

  test("an external entity declaration is refused and its target is never read") {
    val probe = freshWorkDir("ent-canary-entity")
    val canary = canaryDtd(probe)
    val before = accessTime(canary)
    val subset = "<!ENTITY canary SYSTEM \"" + canary.toUri + "\">"
    val run = runBytes("ent-ext", utf8(documentText(Seq(plain), prolog(subset))))
    assertTableRefused(run, Set(EntityRefusal.ExternalEntity), DeclarationSource.InternalSubset)
    val after = accessTime(canary)
    Files.readAllBytes(canary)
    assume(accessTime(canary) != before, "this mount does not record access times")
    assertResult(before)(after)
  }

  test("an explicit local declarations file is read; an external declaration in it is refused") {
    val dir = Files.createDirectories(freshWorkDir("ent-decl"))
    val good = dir.resolve("adv.SYNTHETIC_TEST_ONLY.ent")
    Files.write(good, utf8("<!ENTITY advd \"D&#x45;\">\n"))
    val record =
      "<inproceedings key=\"ent/decl\"><author>A</author><title>&advd;</title></inproceedings>"
    val run = runBytes("ent-decl-ok", utf8(documentText(Seq(record))), declarations = Some(good))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult("DE")(works(run)("ent/decl").title)

    val bad = dir.resolve("adv-external.SYNTHETIC_TEST_ONLY.ent")
    Files.write(bad, utf8("<!ENTITY advd SYSTEM \"file:///nonexistent/adv.txt\">\n"))
    assertTableRefused(
      runBytes("ent-decl-bad", utf8(documentText(Seq(record))), declarations = Some(bad)),
      Set(EntityRefusal.ExternalEntity),
      DeclarationSource.DeclarationsFile
    )
  }

  test(
    "record level: DOCTYPE, unresolved names and the reference bound are rejects; the run continues"
  ) {
    val subset = "<!ENTITY ea \"a\">\n<!ENTITY eb \"b\">"
    val bounds =
      PipelineBounds.design.copy(records = IngestBounds.records.copy(maxEntityRefsPerRecord = 3))
    def rec(key: String, inner: String) =
      s"<inproceedings key=\"$key\"><author>Ref Author</author>$inner</inproceedings>"
    val records = Seq(
      plain,
      rec("ent/r/doctype", "<!DOCTYPE inproceedings [<!ENTITY y \"z\">]><title>t</title>"),
      rec("ent/r/unknown", "<title>t &nosuch;</title>"),
      "<inproceedings key=\"ent/r/unknown-attr\" note=\"&nosuch;\"><author>A</author><title>t</title></inproceedings>",
      // Inside a comment, a PI or CDATA a reference is not rewritten and not counted.
      rec("ent/r/comment", "<!-- &nosuch; &ea;&ea;&ea;&ea; --><?adv &nosuch; ?><title>c</title>"),
      rec("ent/r/cdata", "<title><![CDATA[&nosuch;&ea;&ea;&ea;&ea;]]></title>"),
      // Exactly three allowlisted references, plus predefined and numeric ones that do not count.
      rec("ent/r/three", "<title>&ea;&eb;&ea; &amp;&lt;&gt;&quot;&apos; &#65;&#x42;</title>"),
      rec("ent/r/four", "<title>&ea;&eb;&ea;&eb;</title>")
    )
    val run = runBytes("ent-record", utf8(documentText(records, prolog(subset))), bounds = bounds)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(8L)(run.extract(DblpCounters.Input))
    assertResult(4L)(run.extract(DblpCounters.Accepted))
    assertResult(4L)(run.extract(DblpCounters.Rejected))
    assertResult(1L)(run.extract(DblpCounters.reject(RejectReason.ForbiddenDoctype)))
    assertResult(2L)(run.extract(DblpCounters.reject(RejectReason.UnresolvedEntity)))
    assertResult(1L)(run.extract(DblpCounters.reject(RejectReason.TooManyEntityRefs)))
    val reasons = rejectReasons(run).values.toVector
    assertResult(
      Vector(RejectReason.ForbiddenDoctype, RejectReason.TooManyEntityRefs) ++
        Vector.fill(2)(RejectReason.UnresolvedEntity)
    )(reasons.sortBy(_.wire))
    val byKey = works(run)
    assertResult(Set("ent/plain", "ent/r/comment", "ent/r/cdata", "ent/r/three"))(byKey.keySet)
    assertResult("c")(byKey("ent/r/comment").title)
    assertResult("&nosuch;&ea;&ea;&ea;&ea;")(byKey("ent/r/cdata").title)
    assertResult("aba &<>\"' AB")(byKey("ent/r/three").title)
  }
}
