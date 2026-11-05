package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

// Phase 4H repair 4H-H4-R1 (entity-resolution A-8 review, finding 4): edge cases of policy
// `dblp-crossref-field-comparison-v1` on hand-built SYNTHETIC facts, each class following from the
// policy text alone: J5 (e) with several values (FC-3), a J5 DOI that is not run-scoped (FC-3),
// R-8 on observations and ORCID records, the invariant checks behind the FAILED status, J5 (c)
// negatives with FC-4, and the R-1 extension. No H2 file is read.
class EnrichmentPolicyEdgeSpec extends AnyFunSuite {
  import EnrichmentPolicy.*

  private val o1 = IdentifierTestSupport.orcid("000000021825009")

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

  private def work(id: String, mentions: Vector[String] = Vector()) =
    EnrichmentWork(id, Some("t."), Some(2001), None, Some("article"), mentions.size, mentions)

  private def doiObs(source: String, subject: String, value: String, kind: String = Work) =
    EnrichmentObservation(Doi, value, kind, subject, source)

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
      conflicts: Vector[EnrichmentConflict] = Vector()
  ) =
    EnrichmentRun(
      name,
      "run-" + name,
      name,
      "REAL_SAMPLE_DERIVED",
      "sha256:x",
      up("DBLP_EXTRACT", Dblp, "run-d-" + name),
      up("SOURCE_NORMALIZE", Crossref),
      dblp,
      crossref,
      observations,
      groups,
      conflicts
    )

  private def prov(dois: String*): Vector[String] = dois.toVector.map(d => s"""{"doi":"$d"}""")

  private def measured(s2: EnrichmentRun, s1: EnrichmentRun, p: Vector[String]) =
    measure(s2, s1, p).fold(r => fail("refused: " + r), identity)

  private def rules(s2: EnrichmentRun, s1: EnrichmentRun, p: Vector[String]): Vector[String] =
    measure(s2, s1, p).fold(_.map(_.rule), m => fail("not refused: " + m))

  private def part(m: EnrichmentMeasurement, name: String): Vector[String] =
    m.partition.find(_._1 == name).get._2

  /** A DOI-joined pair in one run: the observations and the group. */
  private def pair(w: String, c: String, doi: String, gid: String) =
    (
      Vector(doiObs(Dblp, w, doi), doiObs(Crossref, c, doi)),
      group(gid, Doi, doi, Dblp -> w, Crossref -> c)
    )

  // ---- (a) J5 (e) with no normalizedValue and several normalizedValues (FC-3) ------------------

  test("(a) J5 (e): a MULTIPLE_VALUES_ON_SUBJECT doi conflict names every one of its values") {
    val s2 = run(
      "IR-S2",
      dblp = Vector(work("dblp:w")),
      observations = Vector(
        doiObs(Dblp, "dblp:w", "10.1/v1"),
        doiObs(Dblp, "dblp:w", "10.1/v2"),
        doiObs(Dblp, "dblp:w", "10.1/v3")
      ),
      conflicts = Vector(
        EnrichmentConflict(
          "exc1:m",
          "MULTIPLE_VALUES_ON_SUBJECT",
          Doi,
          Dblp,
          false,
          Vector("dblp:w"),
          None,
          Vector("10.1/v1", "10.1/v2", "10.1/v3")
        )
      )
    )
    val m = measured(s2, run("IR-S1"), prov("10.1/v1"))
    assertResult(
      Vector("10.1/v1" -> Vector("e"), "10.1/v2" -> Vector("e"), "10.1/v3" -> Vector("e")),
      "no Crossref-bearing group, so (c) does not hold; (e) names every value"
    )(m.j5Dois)
    assertResult(Vector(("IR-S2", "exc1:m", "MULTIPLE_VALUES_ON_SUBJECT")))(m.j5Conflicts)
    assertResult(Vector("dblp:w"))(part(m, J5Excluded))
    assert(m.works.isEmpty)
    assertResult(Vector())(invariants(m))
  }

  // ---- (b) a J5 DOI is not run-scoped (FC-3) ---------------------------------------------------

  test("(b) a J5 DOI named in IR-S2 excludes a B work of IR-S1 that holds the same DOI") {
    val s2 = run(
      "IR-S2",
      dblp = Vector(work("dblp:a1"), work("dblp:a2")),
      crossref = Vector(work("crossref:c")),
      observations = Vector(
        doiObs(Dblp, "dblp:a1", "10.1/shared"),
        doiObs(Dblp, "dblp:a2", "10.1/shared"),
        doiObs(Crossref, "crossref:c", "10.1/shared")
      ),
      groups = Vector(
        group(
          "eig1:s2",
          Doi,
          "10.1/shared",
          Dblp -> "dblp:a1",
          Dblp -> "dblp:a2",
          Crossref -> "crossref:c"
        )
      )
    )
    // In IR-S1 the work would be J1 on its own: one DBLP and one Crossref subject. Its Crossref
    // subject differs from IR-S2's, so (d) does not hold and only (a) in IR-S2 names the DOI.
    val (o, g) = pair("dblp:x", "crossref:c2", "10.1/shared", "eig1:s1")
    val s1 = run("IR-S1", Vector(work("dblp:x")), Vector(work("crossref:c2")), o, Vector(g))
    val alone = measured(run("IR-S2"), s1, prov("10.1/shared"))
    assertResult(Vector("dblp:x"), "the control: alone, it is J1")(part(alone, J1))
    val m = measured(s2, s1, prov("10.1/shared"))
    assertResult(Vector("10.1/shared" -> Vector("a")))(m.j5Dois)
    assertResult(Vector("dblp:a1", "dblp:a2", "dblp:x"))(part(m, J5Excluded))
    assert(m.works.isEmpty)
    assertResult(Vector())(invariants(m))
  }

  // ---- (c) R-8 ---------------------------------------------------------------------------------

  test("(c) R-8: a doi observation off a WORK refuses") {
    val (o, g) = pair("dblp:w", "crossref:c", "10.1/r8", "eig1:r8")
    val s2 = run(
      "IR-S2",
      Vector(work("dblp:w", Vector("mnt1:m"))),
      Vector(work("crossref:c")),
      o :+ doiObs(Dblp, "mnt1:m", "10.1/r8b", Mention),
      Vector(g)
    )
    assertResult(Vector("R-8"))(rules(s2, run("IR-S1"), prov("10.1/r8")))
  }

  test("(c) R-8: an orcid observation or orcid group member of another source type refuses") {
    val (o, g) = pair("dblp:w", "crossref:c", "10.1/r8", "eig1:r8")
    def base(extraObs: Vector[EnrichmentObservation], extraGroups: Vector[EnrichmentGroup]) =
      run(
        "IR-S2",
        Vector(work("dblp:w", Vector("mnt1:m"))),
        Vector(work("crossref:c")),
        o ++ extraObs,
        g +: extraGroups
      )
    val obs =
      base(Vector(EnrichmentObservation(Orcid, o1, Mention, "mnt1:m", "OPENALEX")), Vector())
    assertResult(Vector("R-8"), "not R-5: the mapping is decided for DBLP and CROSSREF only")(
      rules(obs, run("IR-S1"), prov("10.1/r8"))
    )
    val member = base(
      Vector(EnrichmentObservation(Orcid, o1, Mention, "mnt1:m", Dblp)),
      Vector(group("eig1:o", Orcid, o1, Dblp -> "mnt1:m", "OPENALEX" -> "mnt1:oa"))
    )
    assertResult(Vector("R-8"))(rules(member, run("IR-S1"), prov("10.1/r8")))
  }

  // ---- (d) the invariants behind FAILED --------------------------------------------------------

  private def result(w: String, classes: Map[String, Vector[String]]) =
    EnrichmentWorkResult(
      w,
      "IR-S2",
      "run-IR-S2",
      "eig1:g",
      "crossref:c",
      classes,
      work(w),
      work("crossref:c"),
      Vector(),
      Vector()
    )

  private val good: Map[String, Vector[String]] = Map(
    "year" -> Vector(Repeated),
    "title" -> Vector(RepeatedExact),
    "venue" -> Vector(BothAbsent),
    "recordType" -> Vector(Repeated),
    "authorCount" -> Vector(BothAbsent),
    "orcidSet" -> Vector(BothAbsent)
  )

  private def measurement(
      works: Vector[EnrichmentWorkResult],
      b: Vector[String] = Vector("dblp:w"),
      q: Vector[String] = Vector("dblp:w"),
      j1: Vector[String] = Vector("dblp:w")
  ) =
    EnrichmentMeasurement(
      b,
      b.map(_ -> "IR-S2").toMap,
      q,
      Vector(
        J5Excluded -> Vector(),
        NotQueried -> Vector(),
        QueriedNoCrossrefGroup -> Vector(),
        J1 -> j1
      ),
      Vector(),
      Vector(),
      works,
      Vector(),
      Vector()
    )

  test("(d) each §7.5 invariant is detected, and a consistent measurement passes all of them") {
    assertResult(Vector())(invariants(measurement(Vector(result("dblp:w", good)))))
    val cases: Vector[(String, EnrichmentMeasurement)] = Vector(
      "the partition does not sum to |B|" ->
        measurement(Vector(result("dblp:w", good)), b = Vector("dblp:w", "dblp:extra")),
      "J1 ⊆ Q ⊆ B does not hold" -> measurement(Vector(result("dblp:w", good)), q = Vector()),
      "the J1 part is not the classified works" ->
        measurement(
          Vector(result("dblp:w", good)),
          j1 = Vector("dblp:w", "dblp:y"),
          b = Vector("dblp:w", "dblp:y"),
          q = Vector("dblp:w", "dblp:y")
        ),
      "year has a work with not one class" ->
        measurement(Vector(result("dblp:w", good.updated("year", Vector(Repeated, New))))),
      "title holds an unsplit REPEATED" ->
        measurement(Vector(result("dblp:w", good.updated("title", Vector(Repeated))))),
      "venue holds REPEATED or CONFLICTING" ->
        measurement(Vector(result("dblp:w", good.updated("venue", Vector(Repeated))))),
      "orcidSet holds CONFLICTING or NOT_COMPARABLE" ->
        measurement(Vector(result("dblp:w", good.updated("orcidSet", Vector(Conflicting)))))
    )
    cases.foreach { case (name, m) =>
      assert(invariants(m).contains(name), s"$name: ${invariants(m)}")
    }
  }

  test("(d) FAILED is exit 1, distinct from REFUSED and INPUT_REFUSED (exit 2) and MEASURED (0)") {
    assertResult(1)(LocalEnrichmentReport.exitCode(LocalEnrichmentReport.Failed))
    assertResult(2)(LocalEnrichmentReport.exitCode(LocalEnrichmentReport.Refused))
    assertResult(2)(LocalEnrichmentReport.exitCode(LocalEnrichmentReport.InputRefused))
    assertResult(0)(LocalEnrichmentReport.exitCode(LocalEnrichmentReport.Measured))
  }

  // ---- (e) J5 (c) negatives and FC-4 -----------------------------------------------------------

  test("(e) |DK| ≥ 2 with no Crossref-bearing group is not J5 (c); one queried DOI puts it in Q") {
    val s2 = run(
      "IR-S2",
      dblp = Vector(work("dblp:multi"), work("dblp:none")),
      observations = Vector(
        doiObs(Dblp, "dblp:multi", "10.1/m1"),
        doiObs(Dblp, "dblp:multi", "10.1/m2"),
        doiObs(Dblp, "dblp:none", "10.1/n1"),
        doiObs(Dblp, "dblp:none", "10.1/n2")
      )
    )
    val m = measured(s2, run("IR-S1"), prov("10.1/m2"))
    assertResult(Vector())(m.j5Dois)
    assertResult(Vector())(part(m, J5Excluded))
    assertResult(Vector("dblp:multi"), "FC-4: one of several DOIs queried")(m.q)
    assertResult(Vector("dblp:multi"))(part(m, QueriedNoCrossrefGroup))
    assertResult(Vector("dblp:none"), "no DOI queried")(part(m, NotQueried))
    assertResult(Vector())(invariants(m))
  }

  test("(e) |DK| ≥ 2 whose Crossref-bearing group is in the other run is not J5 (c)") {
    // (c) looks at w's own run only; the other run's group neither excludes nor joins w.
    val s2 = run(
      "IR-S2",
      dblp = Vector(work("dblp:multi")),
      observations =
        Vector(doiObs(Dblp, "dblp:multi", "10.1/k1"), doiObs(Dblp, "dblp:multi", "10.1/k2"))
    )
    val (o, g) = pair("dblp:other", "crossref:c", "10.1/k9", "eig1:k9")
    val s1 = run("IR-S1", Vector(work("dblp:other")), Vector(work("crossref:c")), o, Vector(g))
    val m = measured(s2, s1, prov("10.1/k1", "10.1/k9"))
    assertResult(Vector())(part(m, J5Excluded))
    assertResult(Vector("dblp:multi"))(part(m, QueriedNoCrossrefGroup))
    assertResult(Vector("dblp:other"))(part(m, J1))
  }

  // ---- (f) the R-1 extension -------------------------------------------------------------------

  test(
    "(f) R-1: a workId that is a DBLP doi subject in both runs refuses, even off the works lines"
  ) {
    // dblp:w is a J01 works line of IR-S2 only, so FC-1's literal reading does not hold, but it is
    // the subject of a DBLP doi observation in both runs: the narrower reading, listed under R-1.
    val (o2, g2) = pair("dblp:w", "crossref:c", "10.1/f", "eig1:f2")
    val s2 = run("IR-S2", Vector(work("dblp:w")), Vector(work("crossref:c")), o2, Vector(g2))
    val s1 = run("IR-S1", observations = Vector(doiObs(Dblp, "dblp:w", "10.1/f")))
    val refused = measure(s2, s1, prov("10.1/f")).left.getOrElse(fail("not refused"))
    assertResult(Vector("R-1"))(refused.map(_.rule))
    assertResult(Vector("dblp:w"))(refused.head.details)
  }
}
