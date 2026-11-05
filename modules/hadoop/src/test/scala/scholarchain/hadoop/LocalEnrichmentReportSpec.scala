package scholarchain.hadoop

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.apache.hadoop.fs.{Path => HadoopPath}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, RunIdAllocator, SourceType, WireJson, WireValue}

// Phase 4H H4: LocalEnrichmentReport under policy `dblp-crossref-field-comparison-v1`. Behaviour
// only (phase-4h/05, the A-2 amendment): the policy rules, the refusals R-1 to R-8, set-union
// totals, profiles and the B partition on hand-built SYNTHETIC facts whose classes follow from the
// policy text; then the gated reader and the report over runs built here from tracked inputs. No
// H2 expected file, vector or generator is read, and no tracked-input count is asserted.
class LocalEnrichmentReportSpec extends AnyFunSuite {
  import EnrichmentPolicy.*

  // ---- synthetic facts --------------------------------------------------------------------------

  private val o1 = IdentifierTestSupport.orcid("000000021825009")
  private val o2 = IdentifierTestSupport.orcid("000000021111111")

  private def up(role: String, source: String, run: String = "run-src") =
    EnrichmentUpstream(
      role,
      source,
      run,
      "snap",
      "/runs/" + run,
      "sha256:a",
      "sha256:b",
      "sha256:c",
      "p",
      "e"
    )

  private val crossrefUp = up("SOURCE_NORMALIZE", Crossref)

  private def dblpWork(
      id: String,
      title: String = "graphs in practice.",
      year: Option[Int] = Some(2001),
      venue: Option[String] = None,
      recordType: Option[String] = Some("incollection"),
      mentions: Vector[String] = Vector()
  ) = EnrichmentWork(id, Some(title), year, venue, recordType, mentions.size, mentions)

  private def crossrefWork(
      id: String,
      title: String = "graphs in practice",
      year: Option[Int] = Some(2001),
      venue: Option[String] = Some("scv1:v"),
      recordType: Option[String] = Some("book-chapter"),
      mentions: Vector[String] = Vector()
  ) = EnrichmentWork(id, Some(title), year, venue, recordType, mentions.size, mentions)

  private def doiObs(source: String, subject: String, value: String) =
    EnrichmentObservation(Doi, value, Work, subject, source)

  private def orcidObs(source: String, mention: String, value: String) =
    EnrichmentObservation(Orcid, value, Mention, mention, source)

  private def group(id: String, ns: String, value: String, members: (String, String)*) =
    EnrichmentGroup(
      id,
      ns,
      value,
      if (ns == Doi) Work else Mention,
      false,
      members.toVector.map((s, m) => EnrichmentMember(s, m))
    )

  private def run(
      name: String,
      dblp: Vector[EnrichmentWork] = Vector(),
      crossref: Vector[EnrichmentWork] = Vector(),
      observations: Vector[EnrichmentObservation] = Vector(),
      groups: Vector[EnrichmentGroup] = Vector(),
      conflicts: Vector[EnrichmentConflict] = Vector(),
      source: EnrichmentUpstream = crossrefUp
  ) =
    EnrichmentRun(
      name,
      "run-" + name,
      name,
      "REAL_SAMPLE_DERIVED",
      "sha256:x",
      up("DBLP_EXTRACT", Dblp, "run-d-" + name),
      source,
      dblp,
      crossref,
      observations,
      groups,
      conflicts
    )

  private def prov(dois: String*): Vector[String] = dois.toVector.map(d => s"""{"doi":"$d"}""")

  private def measured(
      s2: EnrichmentRun,
      s1: EnrichmentRun = run("IR-S1"),
      p: Vector[String] = prov("10.5555/example.1")
  ): EnrichmentMeasurement =
    measure(s2, s1, p).fold(r => fail("refused: " + r), identity)

  private def refusedRules(
      s2: EnrichmentRun,
      s1: EnrichmentRun,
      p: Vector[String]
  ): Vector[String] =
    measure(s2, s1, p).fold(_.map(_.rule), m => fail("not refused: " + m))

  private def classesOf(m: EnrichmentMeasurement, w: String): Map[String, Vector[String]] =
    m.works.find(_.workId == w).getOrElse(fail("no J1 work " + w)).classes

  private def part(m: EnrichmentMeasurement, name: String): Vector[String] =
    m.partition.find(_._1 == name).get._2

  /** The worked example of policy §11 (synthetic): one DOI-joined pair in IR-S2. */
  private def example(extra: Vector[EnrichmentObservation] = Vector()) =
    run(
      "IR-S2",
      dblp = Vector(dblpWork("dblp:wA", mentions = Vector("mnt1:a", "mnt1:b", "mnt1:c"))),
      crossref = Vector(crossrefWork("crossref:cA")),
      observations = Vector(
        doiObs(Dblp, "dblp:wA", "10.5555/example.1"),
        doiObs(Crossref, "crossref:cA", "10.5555/example.1"),
        orcidObs(Dblp, "mnt1:a", o1)
      ) ++ extra,
      groups = Vector(
        group("eig1:g1", Doi, "10.5555/example.1", Dblp -> "dblp:wA", Crossref -> "crossref:cA")
      )
    )

  // ---- the title rule and the type table (§5.3, §5.5) --------------------------------------------

  test("titleKey removes at most one final full stop, then trailing W, and nothing else") {
    assertResult("graphs in practice")(titleKey("graphs in practice."))
    assertResult("a.")(titleKey("a.."))
    assertResult("a.", "a full stop that is not last stays")(titleKey("a. "))
    assertResult("a")(titleKey("a ."))
    assertResult("a")(titleKey("a\u3000\u00a0\u2009."))
    assertResult("a  b", "internal whitespace is kept")(titleKey("a  b."))
    assertResult("A", "no case change")(titleKey("A."))
    assertResult("x\uD835\uDC00", "code points, not UTF-16 units")(titleKey("x\uD835\uDC00."))
    assertResult("x!")(titleKey("x!"))
    assertResult("")(titleKey("."))
    assertResult("")(titleKey(""))
    assertResult("a\u200b", "U+200B is not in W")(titleKey("a\u200b."))
  }

  test("title classes: exact, after the fold, otherwise conflicting") {
    assertResult(RepeatedExact)(titleClass("t.", "t."))
    assertResult(RepeatedAfterFold)(titleClass("graphs in practice.", "graphs in practice"))
    assertResult(RepeatedAfterFold)(titleClass("t", "t."))
    assertResult(Conflicting)(titleClass("graphs in practice.", "graphs in practice!"))
    assertResult(Conflicting)(titleClass("t.", "T"))
  }

  test("the recordType table holds all 30 cells; unlisted or differently cased values are NC") {
    val table = Map(
      "article" -> "R NC NC C C",
      "inproceedings" -> "NC R NC C C",
      "incollection" -> "NC NC R C C",
      "book" -> "C C NC R R",
      "proceedings" -> "C C NC NC NC",
      "phdthesis" -> "C C NC NC NC"
    )
    val columns =
      Vector("journal-article", "proceedings-article", "book-chapter", "book", "reference-book")
    val names = Map("R" -> Repeated, "C" -> Conflicting, "NC" -> NotComparable)
    for ((row, cells) <- table; (cell, col) <- cells.split(" ").toVector.zip(columns))
      assertResult(names(cell), s"$row/$col")(recordTypeClass(row, col))
    assertResult(NotComparable)(recordTypeClass("mastersthesis", "book"))
    assertResult(NotComparable)(recordTypeClass("article", "posted-content"))
    assertResult(NotComparable)(recordTypeClass("Article", "journal-article"))
    assertResult(NotComparable)(recordTypeClass("article", "journal-article "))
  }

  test("classify: presence alone decides when a side is absent; zero authors is absent") {
    val d = dblpWork("d", year = None, venue = None, recordType = None)
    val c = crossrefWork("c", year = None, venue = None, recordType = None)
    val none = classify(d, c, Set(), Set())
    assertResult(Vector(BothAbsent))(none("year"))
    assertResult(Vector(BothAbsent))(none("venue"))
    assertResult(Vector(BothAbsent))(none("recordType"))
    assertResult(Vector(BothAbsent))(none("authorCount"))
    assertResult(Vector(BothAbsent))(none("orcidSet"))
    val some = classify(
      dblpWork("d", year = Some(2001), venue = Some("v1"), mentions = Vector("m1", "m2")),
      crossrefWork("c", year = Some(2002), venue = Some("v2"), mentions = Vector("x1", "x2")),
      Set(o1),
      Set(o1, o2)
    )
    assertResult(Vector(Conflicting))(some("year"))
    assertResult(Vector(NotComparable), "venue is presence only")(some("venue"))
    assertResult(Vector(Repeated))(some("authorCount"))
    assertResult(Vector(Repeated, New))(some("orcidSet"))
    val dblpOnly = classify(
      dblpWork("d", mentions = Vector("m")),
      crossrefWork("c", year = None, venue = None),
      Set(o1),
      Set()
    )
    assertResult(Vector(DblpOnly))(dblpOnly("year"))
    assertResult(Vector(DblpOnly))(dblpOnly("authorCount"))
    assertResult(Vector(DblpOnly))(dblpOnly("orcidSet"))
    val newOnes = classify(
      dblpWork("d", year = None, recordType = None),
      crossrefWork("c", mentions = Vector("x")),
      Set(),
      Set(o2)
    )
    assertResult(Vector(New))(newOnes("year"))
    assertResult(Vector(New))(newOnes("venue"))
    assertResult(Vector(New))(newOnes("recordType"))
    assertResult(Vector(New))(newOnes("authorCount"))
    assertResult(Vector(New))(newOnes("orcidSet"))
    assertResult(Vector(Conflicting))(
      classify(
        dblpWork("d", mentions = Vector("m")),
        crossrefWork("c", mentions = Vector("x", "y")),
        Set(),
        Set()
      )("authorCount")
    )
  }

  test("the orcidSet has no CONFLICTING: two different ORCIDs are one NEW and one DBLP_ONLY") {
    assertResult(Vector(New, DblpOnly))(
      classify(dblpWork("d"), crossrefWork("c"), Set(o1), Set(o2))("orcidSet")
    )
  }

  test("profile buckets: CONFLICTING, then NEW, then REPEATED, then NONE") {
    def classes(pairs: (String, String)*) =
      FWithVenue.map(f => f -> Vector(NotComparable)).toMap ++ pairs.map((f, c) => f -> Vector(c))
    assertResult(Conflicting)(bucket(classes("year" -> Conflicting, "authorCount" -> New), FTotal))
    assertResult(New)(bucket(classes("orcidSet" -> New, "title" -> RepeatedExact), FTotal))
    assertResult(Repeated)(bucket(classes("title" -> RepeatedAfterFold), FTotal))
    assertResult("NONE", "venue is outside F_total")(bucket(classes("venue" -> New), FTotal))
    assertResult(New)(bucket(classes("venue" -> New), FWithVenue))
  }

  // ---- the worked example (§11) and J5 (§4.2) -----------------------------------------------------

  test("§11 worked example: J1, the classes, and both profiles") {
    val m = measured(example())
    assertResult(Vector("dblp:wA"))(part(m, J1))
    val cls = classesOf(m, "dblp:wA")
    assertResult(Vector(RepeatedAfterFold))(cls("title"))
    assertResult(Vector(New))(cls("venue"))
    assertResult(Vector(Repeated))(cls("recordType"))
    assertResult(Vector(Repeated))(cls("year"))
    assertResult(Vector(DblpOnly))(cls("authorCount"))
    assertResult(Vector(DblpOnly))(cls("orcidSet"))
    assertResult(Vector("dblp:wA"))(profile(m, FTotal).find(_._1 == Repeated).get._2)
    assertResult(Vector("dblp:wA"))(profile(m, FWithVenue).find(_._1 == New).get._2)
    assertResult(Vector(), "venue is excluded from the J2 total")(union(m, FTotal, New))
    assertResult(Vector("dblp:wA"))(union(m, FWithVenue, New))
    assertResult(Vector())(invariants(m))
    val w = m.works.head
    assertResult(("IR-S2", "run-IR-S2", "eig1:g1", "crossref:cA"))(
      (w.run, w.identifierRunId, w.groupId, w.crossrefWorkId)
    )
  }

  test("§11: a second DOI with a Crossref-bearing group makes both values J5 (c), with no class") {
    val m = measured(example(Vector(doiObs(Dblp, "dblp:wA", "10.5555/example.2"))))
    assertResult(Vector("dblp:wA"))(part(m, J5Excluded))
    assertResult(Vector("10.5555/example.1" -> Vector("c"), "10.5555/example.2" -> Vector("c")))(
      m.j5Dois
    )
    assert(m.works.isEmpty)
    assertResult(Vector())(invariants(m))
  }

  private def pair(w: String, c: String, doi: String, gid: String) =
    (
      Vector(doiObs(Dblp, w, doi), doiObs(Crossref, c, doi)),
      group(gid, Doi, doi, Dblp -> w, Crossref -> c)
    )

  test("J5 (a) and (b): two DBLP or two Crossref subjects in one DOI group exclude every work") {
    val a = run(
      "IR-S2",
      dblp = Vector(dblpWork("dblp:w1"), dblpWork("dblp:w2"), dblpWork("dblp:w3")),
      crossref = Vector(
        crossrefWork("crossref:c1"),
        crossrefWork("crossref:c2"),
        crossrefWork("crossref:c3")
      ),
      observations = Vector(
        doiObs(Dblp, "dblp:w1", "10.1/a"),
        doiObs(Dblp, "dblp:w2", "10.1/a"),
        doiObs(Crossref, "crossref:c1", "10.1/a"),
        doiObs(Dblp, "dblp:w3", "10.1/b"),
        doiObs(Crossref, "crossref:c2", "10.1/b"),
        doiObs(Crossref, "crossref:c3", "10.1/b")
      ),
      groups = Vector(
        group(
          "eig1:a",
          Doi,
          "10.1/a",
          Dblp -> "dblp:w1",
          Dblp -> "dblp:w2",
          Crossref -> "crossref:c1"
        ),
        group(
          "eig1:b",
          Doi,
          "10.1/b",
          Dblp -> "dblp:w3",
          Crossref -> "crossref:c2",
          Crossref -> "crossref:c3"
        )
      )
    )
    val m = measured(a, p = prov("10.1/a", "10.1/b"))
    assertResult(Vector("dblp:w1", "dblp:w2", "dblp:w3"))(part(m, J5Excluded))
    assertResult(Vector("10.1/a" -> Vector("a"), "10.1/b" -> Vector("b")))(m.j5Dois)
    assert(part(m, J1).isEmpty)
  }

  test("J5 (d): one Crossref work grouped with DBLP works in both runs excludes both") {
    val (o2, g2) = pair("dblp:s2", "crossref:c", "10.1/d", "eig1:s2")
    val (o1, g1) = pair("dblp:s1", "crossref:c", "10.1/d", "eig1:s1")
    val s2 =
      run("IR-S2", Vector(dblpWork("dblp:s2")), Vector(crossrefWork("crossref:c")), o2, Vector(g2))
    val s1 =
      run("IR-S1", Vector(dblpWork("dblp:s1")), Vector(crossrefWork("crossref:c")), o1, Vector(g1))
    val m = measured(s2, s1, prov("10.1/d"))
    assertResult(Vector("dblp:s1", "dblp:s2"))(part(m, J5Excluded))
    assertResult(Vector("10.1/d" -> Vector("d")))(m.j5Dois)
  }

  test(
    "J5 (e): a doi conflict on a B work or a Crossref work excludes; an orcid conflict does not"
  ) {
    val (oa, ga) = pair("dblp:w1", "crossref:c1", "10.1/e1", "eig1:e1")
    val (ob, gb) = pair("dblp:w2", "crossref:c2", "10.1/e2", "eig1:e2")
    val (oc, gc) = pair("dblp:w3", "crossref:c3", "10.1/e3", "eig1:e3")
    def conflict(id: String, ns: String, st: String, subjects: Vector[String], value: String) =
      EnrichmentConflict(
        id,
        "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
        ns,
        st,
        false,
        subjects,
        Some(value),
        Vector()
      )
    val s2 = run(
      "IR-S2",
      Vector(
        dblpWork("dblp:w1"),
        dblpWork("dblp:w2"),
        dblpWork("dblp:w3", mentions = Vector("m3"))
      ),
      Vector(crossrefWork("crossref:c1"), crossrefWork("crossref:c2"), crossrefWork("crossref:c3")),
      oa ++ ob ++ oc :+ orcidObs(Dblp, "m3", o1),
      Vector(ga, gb, gc),
      Vector(
        conflict("exc1:d", Doi, Dblp, Vector("dblp:w1"), "10.1/e1"),
        conflict("exc1:c", Doi, Crossref, Vector("crossref:c2"), "10.1/e2"),
        EnrichmentConflict(
          "exc1:o",
          "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD",
          Orcid,
          Dblp,
          false,
          Vector("m3"),
          Some(o1),
          Vector()
        )
      )
    )
    val m = measured(s2, p = prov("10.1/e1", "10.1/e2", "10.1/e3"))
    assertResult(Vector("dblp:w1", "dblp:w2"))(part(m, J5Excluded))
    assertResult(Vector("dblp:w3"), "an ORCID conflict never excludes")(part(m, J1))
    assertResult(
      Vector(
        ("IR-S2", "exc1:c", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"),
        ("IR-S2", "exc1:d", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT")
      )
    )(
      m.j5Conflicts
    )
    assertResult(Vector(("IR-S2", "exc1:o", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD")))(
      m.orcidConflicts
    )
    assertResult(Vector(DblpOnly), "the ORCID value is taken as it is")(
      classesOf(m, "dblp:w3")("orcidSet")
    )
  }

  test(
    "the partition: not queried (FC-7 included), queried with no Crossref group, J1; sums to |B|"
  ) {
    val (oj, gj) = pair("dblp:j1", "crossref:j1", "10.1/j1", "eig1:j1")
    val (of, gf) = pair("dblp:fc7", "crossref:fc7", "10.1/fc7", "eig1:fc7")
    val s2 = run(
      "IR-S2",
      Vector(dblpWork("dblp:j1"), dblpWork("dblp:fc7"), dblpWork("dblp:nq"), dblpWork("dblp:qn")),
      Vector(crossrefWork("crossref:j1"), crossrefWork("crossref:fc7")),
      oj ++ of ++ Vector(doiObs(Dblp, "dblp:nq", "10.1/nq"), doiObs(Dblp, "dblp:qn", "10.1/qn")),
      Vector(gj, gf)
    )
    val m = measured(s2, p = prov("10.1/j1", "10.1/qn", "10.1/qn", "10.1/never-observed"))
    assertResult(Vector())(part(m, J5Excluded))
    assertResult(Vector("dblp:fc7", "dblp:nq"))(part(m, NotQueried))
    assertResult(Vector("dblp:qn"))(part(m, QueriedNoCrossrefGroup))
    assertResult(Vector("dblp:j1"))(part(m, J1))
    assertResult(Vector("dblp:j1", "dblp:qn"))(m.q)
    assertResult(m.b.size)(m.partition.map(_._2.size).sum)
    assertResult(Vector())(invariants(m))
  }

  test(
    "totals are set unions over F_total, never sums; the classes of each scalar field sum to J1"
  ) {
    val works = Vector("dblp:a", "dblp:b", "dblp:c")
    val obs = works.flatMap(w =>
      Vector(
        doiObs(Dblp, w, "10.1/" + w.drop(5)),
        doiObs(Crossref, "crossref:" + w.drop(5), "10.1/" + w.drop(5))
      )
    ) :+ orcidObs(Crossref, "x-b", o2)
    val s2 = run(
      "IR-S2",
      Vector(
        dblpWork("dblp:a", year = None),
        dblpWork("dblp:b"),
        dblpWork("dblp:c", year = None, mentions = Vector())
      ),
      Vector(
        crossrefWork("crossref:a"),
        crossrefWork("crossref:b", mentions = Vector("x-b")),
        crossrefWork("crossref:c", year = Some(2001), mentions = Vector("x-c"))
      ),
      obs,
      works.map(w =>
        group(
          "eig1:" + w.drop(5),
          Doi,
          "10.1/" + w.drop(5),
          Dblp -> w,
          Crossref -> ("crossref:" + w.drop(5))
        )
      )
    )
    val m = measured(s2, p = prov("10.1/a", "10.1/b", "10.1/c"))
    val perField = FTotal.map(f => withClass(m, f, New).size).sum
    assertResult(Vector("dblp:a", "dblp:b", "dblp:c"))(union(m, FTotal, New))
    assert(
      perField == 5,
      "year a and c, authorCount b and c, orcidSet b: five memberships, three works"
    )
    for (f <- ScalarFields)
      assertResult(3, f)(Classes.map(cls => withClass(m, f, cls).size).sum)
    assertResult(Vector())(invariants(m))
  }

  // ---- refusals R-1 to R-8 (§3) -------------------------------------------------------------------

  test("R-1: a DBLP workId in both runs refuses the whole measurement") {
    val s1 = run("IR-S1", dblp = Vector(dblpWork("dblp:wA")))
    assertResult(Vector("R-1"))(refusedRules(example(), s1, prov("10.5555/example.1")))
  }

  test("R-2: two runs binding different Crossref runs refuse") {
    val s1 = run("IR-S1", source = up("SOURCE_NORMALIZE", Crossref, "run-other"))
    assertResult(Vector("R-2"))(refusedRules(example(), s1, prov("10.5555/example.1")))
  }

  test("R-3: an oversize group or conflict refuses, in any namespace") {
    val big =
      example().copy(groups = example().groups :+ group("eig1:o", Orcid, o1).copy(oversize = true))
    assertResult(Vector("R-3"))(refusedRules(big, run("IR-S1"), prov("10.5555/example.1")))
    val c = EnrichmentConflict(
      "exc1:x",
      "MULTIPLE_VALUES_ON_SUBJECT",
      Doi,
      Dblp,
      true,
      Vector(),
      None,
      Vector()
    )
    assertResult(Vector("R-3"))(
      refusedRules(example().copy(conflicts = Vector(c)), run("IR-S1"), prov("10.5555/example.1"))
    )
  }

  test("R-4: a provenance line that is not an object with a normalized string doi refuses") {
    Vector(
      "not json",
      "[]",
      """{"outcome":"RECORD_KEPT"}""",
      """{"doi":10}""",
      """{"doi":null}""",
      """{"doi":"10.5555/ABC"}""",
      """{"doi":"https://doi.org/10.5555/abc"}""",
      """{"doi":"not a doi"}"""
    ).foreach { bad =>
      val rules = refusedRules(example(), run("IR-S1"), prov("10.5555/example.1") :+ bad)
      assertResult(Vector("R-4"), bad)(rules)
    }
    assert(provenanceDoi("""{"doi":"10.5555/abc","outcome":"NO_MATCH"}""") == Right("10.5555/abc"))
  }

  test(
    "R-5: an orcid observation off a MENTION, or on a mention in no work or two works, refuses"
  ) {
    val offMention = example(Vector(EnrichmentObservation(Orcid, o2, Work, "dblp:wA", Dblp)))
    assertResult(Vector("R-5"))(refusedRules(offMention, run("IR-S1"), prov("10.5555/example.1")))
    val nowhere = example(Vector(orcidObs(Crossref, "mnt1:nowhere", o2)))
    assertResult(Vector("R-5"))(refusedRules(nowhere, run("IR-S1"), prov("10.5555/example.1")))
    val twice =
      example().copy(dblpWorks =
        example().dblpWorks :+ dblpWork("dblp:other", mentions = Vector("mnt1:a"))
      )
    assertResult(Vector("R-5"))(refusedRules(twice, run("IR-S1"), prov("10.5555/example.1")))
  }

  test("R-6: a J1 work that is not exactly one works line on either side refuses") {
    val twoLines = example().copy(dblpWorks = example().dblpWorks :+ dblpWork("dblp:wA"))
    assertResult(Vector("R-6"))(refusedRules(twoLines, run("IR-S1"), prov("10.5555/example.1")))
    val noLine = example().copy(crossrefWorks = Vector())
    assertResult(Vector("R-6"))(refusedRules(noLine, run("IR-S1"), prov("10.5555/example.1")))
  }

  test("R-7: a missing normalizedTitle on a J1 work refuses, never excludes (FC-11)") {
    val missing =
      example().copy(crossrefWorks =
        Vector(crossrefWork("crossref:cA").copy(normalizedTitle = None))
      )
    assertResult(Vector("R-7"))(refusedRules(missing, run("IR-S1"), prov("10.5555/example.1")))
  }

  test("R-8: another source type, or a doi record off a WORK, refuses") {
    val obs = example(Vector(doiObs("OPENALEX", "openalex:W1", "10.5555/example.1")))
    assertResult(Vector("R-8"))(refusedRules(obs, run("IR-S1"), prov("10.5555/example.1")))
    val member = example().copy(groups =
      Vector(
        group("eig1:g1", Doi, "10.5555/example.1", Dblp -> "dblp:wA", "OPENALEX" -> "openalex:W1")
      )
    )
    assertResult(Vector("R-8"))(refusedRules(member, run("IR-S1"), prov("10.5555/example.1")))
    val kind = example().copy(groups =
      Vector(
        group("eig1:g1", Doi, "10.5555/example.1", Dblp -> "dblp:wA").copy(subjectKind = Mention)
      )
    )
    assertResult(Vector("R-8"))(refusedRules(kind, run("IR-S1"), prov("10.5555/example.1")))
    val conflict = example().copy(conflicts =
      Vector(
        EnrichmentConflict("exc1:x", "K", Orcid, "OPENALEX", false, Vector("m"), None, Vector())
      )
    )
    assertResult(Vector("R-8"))(refusedRules(conflict, run("IR-S1"), prov("10.5555/example.1")))
  }

  test("every rule that holds is named, and a refusal never produces figures") {
    val s1 = run(
      "IR-S1",
      dblp = Vector(dblpWork("dblp:wA")),
      source = up("SOURCE_NORMALIZE", Crossref, "run-other")
    )
    assertResult(Vector("R-1", "R-2", "R-4"))(refusedRules(example(), s1, Vector("{}")))
    val r = LocalEnrichmentReport.fromFacts(syntheticRequest, example(), s1, Vector("{}"))
    assertResult(LocalEnrichmentReport.Refused)(r.status)
    assertResult(2)(LocalEnrichmentReport.exitCode(r.status))
    assert(!r.text.contains("\"measurement\""))
    assert(r.text.contains("\"rule\":\"R-1\""))
  }

  // ---- the rendered report (§7.4, §9) -------------------------------------------------------------

  private lazy val syntheticRequest = {
    val nowhere = PipelineTestSupport.freshRoot("4h-synthetic-request")
    LocalEnrichmentReport.Request(
      nowhere.resolve("s2"),
      DblpTestSupport.runId,
      nowhere.resolve("s1"),
      DblpTestSupport.runId,
      nowhere.resolve("out"),
      nowhere.resolve("provenance"),
      EnrichmentInputs.ProvenanceSha256,
      nowhere.resolve("policy"),
      PolicySha256
    )
  }

  test("the report holds IDs, classes, scalars and hashes: no title text and no ORCID") {
    val withOrcids = example(Vector(orcidObs(Crossref, "mnt1:x", o2))).copy(
      crossrefWorks = Vector(crossrefWork("crossref:cA", mentions = Vector("mnt1:x"))),
      groups =
        example().groups :+ group("eig1:o", Orcid, o1, Dblp -> "mnt1:a", Crossref -> "mnt1:x")
    )
    val r = LocalEnrichmentReport.fromFacts(
      syntheticRequest,
      withOrcids,
      run("IR-S1"),
      prov("10.5555/example.1")
    )
    assertResult(LocalEnrichmentReport.Measured, r.text)(r.status)
    assertResult(0)(LocalEnrichmentReport.exitCode(r.status))
    assert(!r.text.contains(o1) && !r.text.contains(o2), "no ORCID value")
    assert(!r.text.contains("graphs in practice"), "no title text")
    assert(r.text.contains(sha256Hex("graphs in practice")), "the titleKey hash")
    assert(r.text.contains(sha256Hex(o1)) && r.text.contains(sha256Hex(o2)))
    assert(r.text.contains("provider-asserted agreement only"))
    assert(r.text.contains("\"eig1:o\""), "the ORCID group, by groupId")
    assert(r.text.contains(PolicySha256) && r.text.contains(Label))
    assert(r.text.contains("by construction; not a match rate or linkage yield"))
    Vector("same author", "matched", "md1:", "score", "threshold", "confidence").foreach(w =>
      assert(!r.text.contains(w), w)
    )
    assert(WireJson.parse(r.text.trim).isRight)
  }

  test("a failed invariant is a defect: status FAILED, exit 1, no figures") {
    val broken = EnrichmentMeasurement(
      Vector("dblp:x"),
      Map("dblp:x" -> "IR-S2"),
      Vector(),
      Vector(J1 -> Vector()),
      Vector(),
      Vector(),
      Vector(),
      Vector(),
      Vector()
    )
    assert(invariants(broken).nonEmpty)
    assertResult(1)(LocalEnrichmentReport.exitCode(LocalEnrichmentReport.Failed))
  }

  // ---- the gated reader and the report over tracked-input runs ------------------------------------

  private def json(text: String): WireValue =
    WireJson.parse(text.trim).fold(e => fail(e.toString), identity)

  private def at(v: WireValue, path: String*): WireValue =
    path.foldLeft(v) {
      case (WireValue.WObject(fs), key) => fs.toMap.getOrElse(key, fail("no " + key))
      case (other, key)                 => fail(s"$key in a non-object")
    }

  private def strings(v: WireValue): Vector[String] =
    v match {
      case WireValue.WArray(items) => items.collect { case WireValue.WString(s) => s }
      case _                       => fail("not an array")
    }

  private def int(v: WireValue): Int =
    v match {
      case WireValue.WNumber(n) => n.toInt
      case _                    => fail("not a number")
    }

  private def report(name: String, irS2: IdentifierRunResult, irS1: IdentifierRunResult) = {
    val out = PipelineTestSupport.freshRoot(name)
    LocalEnrichmentReport
      .write(PipelineTestSupport.localFileSystem, EnrichmentTestSupport.request(irS2, irS1, out))
      .fold(m => fail(m), identity)
  }

  test("OBSERVED: the report over IR-S2 and IR-S1 is MEASURED, and its figures hold together") {
    val t = EnrichmentTestSupport.tracked
    val r = report("4h-report", t.irS2, t.irS1)
    assertResult(LocalEnrichmentReport.Measured, r.text)(r.status)
    val m = at(json(r.text), "measurement")
    val b = int(at(m, "B"))
    // B is every DBLP work with a DBLP doi observation, in either run (§4.1).
    val observed = Vector(t.irS2, t.irS1)
      .flatMap(IdentifierTestSupport.observations)
      .filter(o =>
        o.namespace.wire == Doi && o.provenance.sources.head.sourceType == SourceType.Dblp
      )
      .map(_.subjectId)
      .toSet
    assertResult(observed.size)(b)
    val parts = Parts.map(p => strings(at(m, "partition", p, "workIds")))
    assertResult(observed)(parts.flatten.toSet)
    assertResult(b)(parts.map(_.size).sum)
    val j1 = strings(at(m, "J1", "workIds")).toSet
    assert(j1.nonEmpty)
    assertResult(int(at(m, "Q")))(int(at(m, "J1", "denominator")))
    // Each J1 work's partner is the Crossref work of its own DOI (S1: DOI equality only).
    val dblpDoi = (EnrichmentTestSupport.tracked.s2 +: Vector(t.s1))
      .flatMap(r => PipelineTestSupport.lines(r, JobNames.Extract, ExtractOutputs.Works.directory))
      .map(l => scholarchain.domain.WorkRecord.read(l).toOption.get)
      .map(w => w.workId.value -> w.doi)
      .toMap
    val works = at(m, "works") match {
      case WireValue.WArray(items) => items
      case _                       => fail("works")
    }
    assertResult(j1.size)(works.size)
    works.foreach { w =>
      val id = at(w, "workId") match { case WireValue.WString(s) => s; case _ => fail("id") }
      val partner = at(w, "evidence", "crossrefWorkId") match {
        case WireValue.WString(s) => s; case _ => fail("c")
      }
      assertResult("crossref:" + dblpDoi(id).get, id)(partner)
    }
    // Every scalar field's classes sum to J1; title's two splits sum to its REPEATED.
    for (f <- ScalarFields)
      assertResult(j1.size, f)(Classes.map(c => int(at(m, "fields", f, "classCounts", c))).sum)
    assertResult(int(at(m, "fields", "title", "classCounts", Repeated)))(
      int(at(m, "fields", "title", "classCounts", RepeatedExact)) +
        int(at(m, "fields", "title", "classCounts", RepeatedAfterFold))
    )
    for (p <- Vector("profile", "profileWithVenuePresence"))
      assertResult(j1.size, p)(Buckets.map(bk => int(at(m, p, bk, "count"))).sum)
    // The content rule: no ORCID-shaped text and no title text of any compared work.
    assert(
      """\d{4}-\d{4}-\d{4}-\d{3}[\dX]""".r.findFirstIn(r.text).isEmpty,
      "no ORCID in the report"
    )
    val titles = Vector(t.s2, t.s1)
      .flatMap(r => PipelineTestSupport.lines(r, JobNames.Extract, ExtractOutputs.Works.directory))
      .map(l => scholarchain.domain.WorkRecord.read(l).toOption.get.normalizedTitle) ++
      SourceTestSupport
        .lines(t.crossref, SourceOutputs.Works.directory)
        .map(l => scholarchain.domain.WorkRecord.read(l).toOption.get.normalizedTitle)
    titles.filter(_.length >= 12).foreach(title => assert(!r.text.contains(title), "title text"))
  }

  test("OBSERVED: the report is deterministic, and equal under other RunIds once they are masked") {
    val t = EnrichmentTestSupport.tracked
    val first = report("4h-report-a", t.irS2, t.irS1)
    val again = report("4h-report-b", t.irS2, t.irS1)
    assertResult(first.text)(again.text)
    val s2 = EnrichmentTestSupport.requireSucceeded(
      EnrichmentTestSupport.identifier(
        "4h-report-s2-r1",
        Vector(
          EnrichmentTestSupport.dblpUpstream(t.s2, EnrichmentInputs.S2DblpLabel),
          EnrichmentTestSupport.crossrefUpstream(t.crossref)
        ),
        EnrichmentInputs.S2Label,
        reducers = 1
      )
    )
    val s1 = EnrichmentTestSupport.requireSucceeded(
      EnrichmentTestSupport.identifier(
        "4h-report-s1-r1",
        Vector(
          EnrichmentTestSupport.dblpUpstream(t.s1, EnrichmentInputs.S1DblpLabel),
          EnrichmentTestSupport.crossrefUpstream(t.crossref)
        ),
        EnrichmentInputs.S1Label,
        reducers = 1
      )
    )
    val other = report("4h-report-c", s2, s1)
    def masked(text: String, a: IdentifierRunResult, b: IdentifierRunResult) =
      text.replace(a.runId.value, "<ID_RUN_S2>").replace(b.runId.value, "<ID_RUN_S1>")
    // The completion hashes name the run directory and RunId, so only the measurement is compared.
    def measurementOf(text: String) = WireJson.render(at(json(text), "measurement"))
    assertResult(masked(measurementOf(first.text), t.irS2, t.irS1))(
      masked(measurementOf(other.text), s2, s1)
    )
  }

  test("R-2 OBSERVED: IR-S1 bound to another Crossref run refuses with a report and exit 2") {
    val t = EnrichmentTestSupport.tracked
    val cr2 = EnrichmentTestSupport.crossref("4h-report-cr2")
    val s1 = EnrichmentTestSupport.requireSucceeded(
      EnrichmentTestSupport.identifier(
        "4h-report-s1-cr2",
        Vector(
          EnrichmentTestSupport.dblpUpstream(t.s1, EnrichmentInputs.S1DblpLabel),
          EnrichmentTestSupport.crossrefUpstream(cr2)
        ),
        EnrichmentInputs.S1Label
      )
    )
    val r = report("4h-report-r2", t.irS2, s1)
    assertResult(LocalEnrichmentReport.Refused)(r.status)
    assert(r.text.contains("\"rule\":\"R-2\"") && !r.text.contains("\"measurement\""))
  }

  test("R-1 OBSERVED: the S2 sample under the S1 label shares every workId, and refuses") {
    val t = EnrichmentTestSupport.tracked
    val twin = EnrichmentTestSupport.s1Dblp(
      "4h-report-twin",
      input = PipelineTestSupport.realSample,
      evidence = EvidenceClass.RealReserialized
    )
    val s1 = EnrichmentTestSupport.requireSucceeded(
      EnrichmentTestSupport.identifier(
        "4h-report-s1-twin",
        Vector(
          EnrichmentTestSupport.dblpUpstream(twin, EnrichmentInputs.S1DblpLabel),
          EnrichmentTestSupport.crossrefUpstream(t.crossref)
        ),
        EnrichmentInputs.S1Label
      )
    )
    val r = report("4h-report-r1", t.irS2, s1)
    assertResult(LocalEnrichmentReport.Refused)(r.status)
    assert(r.text.contains("\"rule\":\"R-1\""))
  }

  test("a run the gate refuses, or one without a Crossref source, is an INPUT_REFUSED report") {
    val t = EnrichmentTestSupport.tracked
    val out = PipelineTestSupport.freshRoot("4h-report-wrong-id")
    val wrong = EnrichmentTestSupport
      .request(t.irS2, t.irS1, out)
      .copy(s1RunId = new RunIdAllocator().allocate())
    val r = LocalEnrichmentReport.write(PipelineTestSupport.localFileSystem, wrong).toOption.get
    assertResult(LocalEnrichmentReport.InputRefused)(r.status)
    assert(r.text.contains("IR-S1: the identifier gate refused the run"))
    assertResult(2)(LocalEnrichmentReport.exitCode(r.status))
    val dblpOnly = EnrichmentTestSupport.requireSucceeded(
      EnrichmentTestSupport.identifier(
        "4h-report-dblp-only",
        Vector(EnrichmentTestSupport.dblpUpstream(t.s2, EnrichmentInputs.S2DblpLabel)),
        EnrichmentInputs.S2Label
      )
    )
    val r2 = report("4h-report-dblp-only-out", dblpOnly, t.irS1)
    assertResult(LocalEnrichmentReport.InputRefused)(r2.status)
    assert(r2.text.contains("not a CROSSREF run"))
    val changedPolicy = EnrichmentTestSupport
      .request(t.irS2, t.irS1, PipelineTestSupport.freshRoot("4h-policy"))
      .copy(policySha256 = "0" * 64)
    assertResult(LocalEnrichmentReport.InputRefused)(
      LocalEnrichmentReport.decide(PipelineTestSupport.localFileSystem, changedPolicy).status
    )
  }

  test("an existing report is never replaced") {
    val t = EnrichmentTestSupport.tracked
    val out = PipelineTestSupport.freshRoot("4h-report-twice")
    val req = EnrichmentTestSupport.request(t.irS2, t.irS1, out)
    assert(LocalEnrichmentReport.write(PipelineTestSupport.localFileSystem, req).isRight)
    val before = Files.readAllBytes(out.resolve(LocalEnrichmentReport.ReportFile)).toVector
    assert(LocalEnrichmentReport.write(PipelineTestSupport.localFileSystem, req).isLeft)
    assertResult(before)(Files.readAllBytes(out.resolve(LocalEnrichmentReport.ReportFile)).toVector)
  }

  test("a parsed file is re-hashed: bytes that differ from the listing are refused") {
    val t = EnrichmentTestSupport.tracked
    val published = EnrichmentTestSupport.gateOf(t.irS2, EnrichmentInputs.S2Label).toOption.get
    val index = published.index
    assert(
      EnrichmentInputs
        .verifiedLines(PipelineTestSupport.localFileSystem, index, IdentifierOutputs.Observations)
        .isRight
    )
    val lied = new PublishedOutput(
      index.root,
      index.completion
        .copy(files = index.completion.files.map(f => f.copy(sha256 = "sha256:" + "0" * 64))),
      index.completionSha256
    )
    assert(
      EnrichmentInputs
        .verifiedLines(PipelineTestSupport.localFileSystem, lied, IdentifierOutputs.Observations)
        .left
        .exists(_.contains("differs from its listing"))
    )
  }

  test("the command line: required arguments, an out-dir under target, then exit 0 with a report") {
    val t = EnrichmentTestSupport.tracked
    val bytes = new ByteArrayOutputStream
    val print = new PrintStream(bytes, true, "UTF-8")
    assertResult(2)(LocalEnrichmentReport.run(Array("--s2-run-dir", "x"), print))
    val outside = Array(
      "--s2-run-dir",
      t.irS2.runDir.toString,
      "--s2-run-id",
      t.irS2.runId.value,
      "--s1-run-dir",
      t.irS1.runDir.toString,
      "--s1-run-id",
      t.irS1.runId.value,
      "--out-dir",
      "/tmp/not-under-target"
    )
    assert(LocalEnrichmentReport.parse(outside).left.exists(_.contains("must lie under")))
    assert(LocalEnrichmentReport.parse(outside ++ Array("--extra", "1")).isLeft)
    val out = PipelineTestSupport.freshRoot("4h-report-cli")
    val args = outside.updated(outside.length - 1, out.toString)
    assertResult(0)(LocalEnrichmentReport.run(args, print))
    val text = new String(
      Files.readAllBytes(out.resolve(LocalEnrichmentReport.ReportFile)),
      StandardCharsets.UTF_8
    )
    assert(text.contains("\"status\":\"MEASURED\""))
    assert(new String(bytes.toByteArray, StandardCharsets.UTF_8).contains("status=MEASURED"))
  }
}
