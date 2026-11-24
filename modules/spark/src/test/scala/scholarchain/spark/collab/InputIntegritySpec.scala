package scholarchain.spark.collab

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.{letter, mentionId, workId, workName, ResearcherOf}

/** Record 00 section 4 cases on one hand-built SYNTHETIC input, plus the fail-closed mapping
  * refusals. Expected values are hand calculations in the comments, not outputs of the code.
  *
  * Input (work: year: mentions):
  *   - x1: 2020: A, B, A_alias (A_alias -> A); the work row and A's mention row are duplicated
  *   - x2: 2021: B, A (repeated A-B collaboration on a distinct work, reversed order)
  *   - x3: 2019: A, C, E; E's row says 2020: YEAR_MISMATCH, so x3 is EXCLUDED
  *     (INCOMPLETE_INTEGRITY_REJECTED_MENTION, record 15 B1: the team {A, C} is not the complete
  *     team)
  *   - x4: 2022: A, C (just outside 2019-2021)
  *   - x5: null: A, D (in no window)
  *   - x6: 99999: G (INVALID_YEAR; G's mention then DANGLING_WORK)
  *   - x7: 2020 and 2021: F (two rows: CONFLICTING_WORK_ROWS; F then DANGLING_WORK)
  *   - x8: 2020: F whose row says 2021 (YEAR_MISMATCH): every mention rejected, so x8 is EXCLUDED
  *     (INCOMPLETE_INTEGRITY_REJECTED_MENTION), never INCLUDED with 0 mentions
  *   - x9: 2020: no mention row at all: EXCLUDED (NO_AUTHOR_MENTIONS)
  *   - H on a work that does not exist (DANGLING_WORK)
  * Pairs: J08-style pairs of x1-x5, plus (B, A) reversed duplicate on x1, a self pair (A, A) on x1,
  * and (A, H) on x1 (DANGLING_MENTION).
  *
  * Hand calculation (SP-2, after B1):
  *   - works: 11 rows, 10 distinct; rejected x6 (1) + x7 (2) = 3; valid 7 = x1 x2 x3 x4 x5 x8 x9;
  *     included 4 = x1 x2 x4 x5; excluded 3 = x3, x8 (INCOMPLETE_INTEGRITY_REJECTED_MENTION), x9
  *     (NO_AUTHOR_MENTIONS).
  *   - mentions: 17 rows, 16 distinct; rejected 5 = E@x3 and F@x8 (YEAR_MISMATCH), G@x6, F@x7 and H
  *     (DANGLING_WORK); valid 11; on included works 3 + 2 + 2 + 2 = 9; on excluded works 2 (A and C
  *     on x3).
  *   - canonical authorships 8: x1 A (2 mentions), x1 B, x2 A, x2 B, x4 A, x4 C, x5 A, x5 D.
  *   - rejected records 10: works 3, mentions 5, pairs 2 (SELF_PAIR, DANGLING_MENTION).
  *   - 2019-2021: input x1 x2 x3 x8 x9 = 5, included 2, excluded 3; nodes A, B; edge A-B (2, 2020,
  *     2021, x1 x2); A: P 2, C 1, T 2, M 1 on x1 and x2 (tie), team 2, W 2. A-C on x3 is gone.
  *   - 2020-2020: input x1 x8 x9 = 3, included 1, excluded 2; A-B (1, x1).
  *   - 2021-2021: A-B (1, x2). 2022-2022: A-C (1, x4). 2018-2018: empty.
  */
class InputIntegritySpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("integrity")

  private val Up = KnownGraph.UpstreamRunId

  private def w(name: String, year: Option[Int]) =
    WorkIn(workId(name), year, "DBLP", "synthetic/phase06/" + name, Up, KnownGraph.UpstreamPolicy)

  private def m(work: String, pos: Int, raw: String, year: Option[Int]) =
    MentionIn(workId(work), mentionId(work, pos, raw), pos, year, "synthetic/phase06/" + work, Up)

  private val works = Vector(
    w("x1", Some(2020)),
    w("x1", Some(2020)),
    w("x2", Some(2021)),
    w("x3", Some(2019)),
    w("x4", Some(2022)),
    w("x5", None),
    w("x6", Some(99999)),
    w("x7", Some(2020)),
    w("x7", Some(2021)),
    w("x8", Some(2020)),
    w("x9", Some(2020))
  )

  private val mentions = Vector(
    m("x1", 0, "A", Some(2020)),
    m("x1", 0, "A", Some(2020)),
    m("x1", 1, "B", Some(2020)),
    m("x1", 2, "A_alias", Some(2020)),
    m("x2", 0, "B", Some(2021)),
    m("x2", 1, "A", Some(2021)),
    m("x3", 0, "A", Some(2019)),
    m("x3", 1, "C", Some(2019)),
    m("x3", 2, "E", Some(2020)),
    m("x4", 0, "A", Some(2022)),
    m("x4", 1, "C", Some(2022)),
    m("x5", 0, "A", None),
    m("x5", 1, "D", None),
    m("x6", 0, "G", Some(99999)),
    m("x7", 0, "F", Some(2020)),
    m("x8", 0, "F", Some(2021)),
    m("xmissing", 0, "H", Some(2020))
  )

  private def p(work: String, a: (Int, String), b: (Int, String), year: Option[Int]) =
    MentionPairIn(workId(work), mentionId(work, a._1, a._2), mentionId(work, b._1, b._2), year)

  private val pairs = Vector(
    p("x1", (0, "A"), (1, "B"), Some(2020)),
    p("x1", (1, "B"), (0, "A"), Some(2020)),
    p("x1", (0, "A"), (2, "A_alias"), Some(2020)),
    p("x1", (1, "B"), (2, "A_alias"), Some(2020)),
    p("x1", (0, "A"), (0, "A"), Some(2020)),
    MentionPairIn(workId("x1"), mentionId("x1", 0, "A"), mentionId("xmissing", 0, "H"), Some(2020)),
    p("x2", (0, "B"), (1, "A"), Some(2021)),
    p("x3", (0, "A"), (1, "C"), Some(2019)),
    p("x4", (0, "A"), (1, "C"), Some(2022)),
    p("x5", (0, "A"), (1, "D"), None)
  )

  private def acceptedRow(work: String, pos: Int, raw: String) =
    MappingRow(
      mentionId(work, pos, raw),
      workId(work),
      "ACCEPTED",
      Some(ResearcherOf(KnownGraph.mappedLetter(raw).get))
    )

  private val mappingRows = Vector(
    acceptedRow("x1", 0, "A"),
    acceptedRow("x1", 0, "A"),
    acceptedRow("x1", 1, "B"),
    acceptedRow("x1", 2, "A_alias"),
    acceptedRow("x2", 0, "B"),
    acceptedRow("x2", 1, "A"),
    acceptedRow("x3", 0, "A"),
    acceptedRow("x3", 1, "C"),
    acceptedRow("x3", 2, "E"),
    acceptedRow("x4", 0, "A"),
    acceptedRow("x4", 1, "C"),
    acceptedRow("x5", 0, "A"),
    acceptedRow("x5", 1, "D")
  )

  private val windows = Vector(
    TimeWindowSpec(2019, 2021),
    TimeWindowSpec(2020, 2020),
    TimeWindowSpec(2021, 2021),
    TimeWindowSpec(2022, 2022),
    TimeWindowSpec(2018, 2018)
  )

  private def config(runId: String, cp: String) =
    KnownGraph
      .config(runId, cp)
      .copy(
        windows = windows,
        pathQueries = Vector(PathQuery(ResearcherOf("B"), ResearcherOf("C"))),
        suppliedPartition = None,
        comparisons = Vector.empty
      )

  private lazy val result: CollabResult = ok(
    CollabGraph.build(
      spark,
      KnownGraph.input(spark, works, mentions, Some(pairs)),
      KnownGraph.mapping(mappingRows),
      config("run-00000000000000000000000000060630", dir.resolve("cp").toString)
    )
  )

  test("every invariant passes on the messy input") {
    assert(result.invariantsPassed, result.invariants.filterNot(_.passed).mkString("\n"))
  }

  test(
    "duplicate input rows collapse; integrity violations are rejected records, not dropped silently"
  ) {
    assertResult(11L)(result.count("input.workRows"))
    assertResult(10L)(result.count("input.workRowsDistinct"))
    assertResult(7L)(result.count("works.valid"))
    assertResult(3L)(result.count("works.rejected"))
    assertResult(17L)(result.count("input.mentionRows"))
    assertResult(16L)(result.count("input.mentionRowsDistinct"))
    assertResult(11L)(result.count("mentions.valid"))
    assertResult(5L)(result.count("mentions.rejected"))
    assertResult(10L)(result.count("input.pairRows"))
    assertResult(9L)(result.count("input.pairRowsDistinctNormalized"))
    assertResult(13L)(result.count("mapping.rows"))
    assertResult(12L)(result.count("mapping.rowsDistinct"))
    val byReason = Map(
      "INVALID_YEAR" -> 1L,
      "CONFLICTING_WORK_ROWS" -> 2L,
      "DANGLING_WORK" -> 3L,
      "YEAR_MISMATCH" -> 2L,
      "SELF_PAIR" -> 1L,
      "DANGLING_MENTION" -> 1L
    )
    CollabModel.RejectReasons.foreach { r =>
      assertResult(byReason.getOrElse(r, 0L), r)(result.count("rejected." + r))
    }
    assertResult(10L)(result.count("rejected.total"))
    val rej = rows(result.table("rejected-records")).map(r =>
      (
        r.getAs[String]("recordKind"),
        r.getAs[String]("reason"),
        workName(r.getAs[String]("workId"))
      )
    )
    assert(rej.contains(("WORK", "INVALID_YEAR", "x6")))
    assert(rej.contains(("MENTION", "DANGLING_WORK", "xmissing")))
    assert(rej.contains(("MENTION", "YEAR_MISMATCH", "x3")))
    assert(rej.contains(("MENTION", "YEAR_MISMATCH", "x8")))
    assertResult(2)(rej.count(_ == (("WORK", "CONFLICTING_WORK_ROWS", "x7"))))
  }

  test("B1: a work with a rejected mention row, or with no mention, is excluded entirely") {
    val wi =
      rows(result.table("work-inclusion")).map(r => workName(r.getAs[String]("workId")) -> r).toMap
    assertResult(Set("x1", "x2", "x3", "x4", "x5", "x8", "x9"))(wi.keySet)
    def st(w: String) =
      (wi(w).getAs[String]("status"), Option(wi(w).getAs[String]("exclusionReason")))
    Vector("x1", "x2", "x4", "x5").foreach(w => assertResult(("INCLUDED", None), w)(st(w)))
    assertResult(("EXCLUDED", Some("INCOMPLETE_INTEGRITY_REJECTED_MENTION")))(st("x3"))
    assertResult(("EXCLUDED", Some("INCOMPLETE_INTEGRITY_REJECTED_MENTION")))(st("x8"))
    assertResult(("EXCLUDED", Some("NO_AUTHOR_MENTIONS")))(st("x9"))
    // R3 read literally (record 26): x8 has a mention row (rejected), so NO_AUTHOR_MENTIONS does
    // not apply to it; x9 has no mention row at all.
    assertResult(Vector("INCOMPLETE_INTEGRITY_REJECTED_MENTION"))(
      strings(wi("x8"), "exclusionReasons")
    )
    assertResult(Vector(mentionId("x8", 0, "F")))(strings(wi("x8"), "integrityRejectedMentionIds"))
    assertResult(Vector("NO_AUTHOR_MENTIONS"))(strings(wi("x9"), "exclusionReasons"))
    assertResult((2L, 1L))(
      (long(wi("x3"), "mentionCount"), long(wi("x3"), "integrityRejectedMentionCount"))
    )
    assertResult((0L, 1L))(
      (long(wi("x8"), "mentionCount"), long(wi("x8"), "integrityRejectedMentionCount"))
    )
    assertResult((0L, 0L))(
      (long(wi("x9"), "mentionCount"), long(wi("x9"), "integrityRejectedMentionCount"))
    )
    assertResult(4L)(result.count("works.included"))
    assertResult(3L)(result.count("works.excluded"))
    assertResult(2L)(result.count("works.excluded.INCOMPLETE_INTEGRITY_REJECTED_MENTION"))
    assertResult(0L)(result.count("works.excluded.INCOMPLETE_UNRESOLVED_MENTION"))
    assertResult(1L)(result.count("works.excluded.NO_AUTHOR_MENTIONS"))
    assertResult(9L)(result.count("mentions.onIncludedWorks"))
    assertResult(2L)(result.count("mentions.onExcludedWorks"))
    // x3's valid mentions stay in the evidence table, marked with the work's exclusion.
    val x3 = rows(result.table("mention-evidence").filter(col("workId") === workId("x3")))
    assertResult(Set("A", "C"))(x3.map(r => letter(r.getAs[String]("researcherId"))).toSet)
    x3.foreach { r =>
      assertResult("EXCLUDED")(r.getAs[String]("workStatus"))
      assertResult("INCOMPLETE_INTEGRITY_REJECTED_MENTION")(r.getAs[String]("exclusionReason"))
    }
    // No canonical authorship, edge or metric comes from an excluded work.
    assertResult(0L)(
      result
        .table("canonical-authorships")
        .filter(col("canonicalWorkId").isin(workId("x3"), workId("x8"), workId("x9")))
        .count()
    )
  }

  test("multiple mentions of one researcher on one work collapse to one canonical authorship") {
    val x1 =
      rows(result.table("canonical-authorships").filter(col("canonicalWorkId") === workId("x1")))
        .map(r => letter(r.getAs[String]("researcherId")) -> long(r, "mentionCount"))
        .toMap
    assertResult(Map("A" -> 2L, "B" -> 1L))(x1)
    assertResult(8L)(result.count("canonicalAuthorships"))
  }

  test("repeated collaboration across distinct works, reversed order, and window boundaries") {
    def edges(window: String) =
      rowsIn(result.table("coauthor-edges"), window).map { r =>
        (
          letter(r.getAs[String]("researcherA")),
          letter(r.getAs[String]("researcherB")),
          long(r, "weight"),
          r.getAs[Int]("firstYear"),
          r.getAs[Int]("lastYear"),
          strings(r, "supportingWorkIds").map(workName)
        )
      }.toSet
    // 2019-2021: x1 (2020) and x2 (2021); x3 (2019) is excluded (B1), x4 (2022) and x5 (null)
    // are outside.
    assertResult(Set(("A", "B", 2L, 2020, 2021, Vector("x1", "x2"))))(edges("2019-2021"))
    assertResult(Set(("A", "B", 1L, 2020, 2020, Vector("x1"))))(edges("2020-2020"))
    assertResult(Set(("A", "B", 1L, 2021, 2021, Vector("x2"))))(edges("2021-2021"))
    assertResult(Set(("A", "C", 1L, 2022, 2022, Vector("x4"))))(edges("2022-2022"))
    assertResult(Set.empty)(edges("2018-2018"))
    val Vector(empty) = rowsIn(result.table("window-summary"), "2018-2018")
    assertResult(Vector(0L, 0L, 0L))(Vector("nodes", "edges", "inputWorks").map(long(empty, _)))
    val counts = Vector("inputWorks", "includedWorks", "excludedWorks", "nodes", "edges")
    def summary(w: String) =
      rowsIn(result.table("window-summary"), w).map(r => counts.map(long(r, _)))
    assertResult(Vector(Vector(5L, 2L, 3L, 2L, 1L)))(summary("2019-2021"))
    assertResult(Vector(Vector(3L, 1L, 2L, 2L, 1L)))(summary("2020-2020"))
    assertResult(Vector(Vector(1L, 1L, 0L, 2L, 1L)))(summary("2021-2021"))
    assertResult(Vector(Vector(1L, 1L, 0L, 2L, 1L)))(summary("2022-2022"))
  }

  test("every work tied for M is listed: A in 2019-2021 has M = 1 on x1 and x2 (x3 excluded)") {
    val a = rowsIn(
      result.table("researcher-metrics").filter(col("researcherId") === ResearcherOf("A")),
      "2019-2021"
    )
    val Vector(r) = a
    // P 2, C 1, T 2, M 1, team 2, W 2 (x3 no longer contributes).
    assertResult(Vector(2L, 1L, 2L, 1L, 2L, 2L))(
      Vector(
        "works",
        "distinctCoauthors",
        "coauthorSlots",
        "maxCoauthors",
        "maxTeamSize",
        "weightedDegree"
      ).map(long(r, _))
    )
    assertResult(Vector("x1", "x2"))(strings(r, "maxCoauthorWorkIds").map(workName))
  }

  test("null-year works are in no window and are counted; D (only on x5) is not a node") {
    assertResult(1L)(result.count("works.nullYear"))
    assertResult(0L)(
      result.table("researcher-metrics").filter(col("researcherId") === ResearcherOf("D")).count()
    )
    val x5 = rows(result.table("work-inclusion").filter(col("workId") === workId("x5")))
    assertResult(Vector("INCLUDED"))(x5.map(_.getAs[String]("status")))
  }

  test("duplicate source works are NOT merged: identity-v0 keeps x3 and x4 (same team) apart") {
    assertResult(0L)(
      result.table("work-inclusion").filter(col("canonicalWorkId") =!= col("workId")).count()
    )
    // x3 and x4 have the same team {A, C}; they stay two canonical works (x3 then excluded by B1).
    assertResult(2L)(
      result.table("work-inclusion").filter(col("workId").isin(workId("x3"), workId("x4"))).count()
    )
    val Vector(c) = rowsIn(
      result.table("researcher-metrics").filter(col("researcherId") === ResearcherOf("C")),
      "2022-2022"
    )
    assertResult(1L)(long(c, "works"))
    info(
      "GAP: no published work-link contract supports merging duplicate source works; v0 is identity"
    )
  }

  // ---- one exclusion reason per non-ACCEPTED mapping class (record 15 addendum, item 2) -------
  // Hand calculation, window 2020-2020: y1 (A, B; B mapped REJECTED), y2 (C, D; D CONFLICT),
  // y3 (E, F; F UNCOVERED) are excluded with their class's reason; y4 (A, C) is the only included
  // work, so the window has nodes A and C and the single edge A-C (1, y4).
  private lazy val classes: CollabResult = {
    val ws = Vector(
      KnownGraph.Work("y1", Some(2020), Vector("A", "B")),
      KnownGraph.Work("y2", Some(2020), Vector("C", "D")),
      KnownGraph.Work("y3", Some(2020), Vector("E", "F")),
      KnownGraph.Work("y4", Some(2020), Vector("A", "C")),
      // y5: B UNRESOLVED, C CONFLICT, and D's mention row claims 2021 (YEAR_MISMATCH, integrity).
      KnownGraph.Work("y5", Some(2020), Vector("A", "B", "C", "D")),
      // y6: B's mention appears in two conflicting rows (positions 1 and 5): both are rejected
      // (CONFLICTING_MENTION_ROWS) and count once.
      KnownGraph.Work("y6", Some(2020), Vector("A", "B")),
      // y7: A and C are valid and ACCEPTED, plus one extra row whose mentionId is null
      // (INVALID_MENTION_ID). R1 must still fire: the team {A, C} is not the complete team.
      KnownGraph.Work("y7", Some(2020), Vector("A", "C"))
    )
    val other = Map(
      ("y1", 1) -> "REJECTED",
      ("y2", 1) -> "CONFLICT",
      ("y3", 1) -> "UNCOVERED",
      ("y5", 1) -> "UNRESOLVED",
      ("y5", 2) -> "CONFLICT"
    )
    val mapRows = KnownGraph.mappingRows(ws).map { r =>
      val key = ws
        .flatMap(w =>
          w.mentions.indices.collect {
            case i if mentionId(w.name, i, w.mentions(i)) == r.mentionId => (w.name, i)
          }
        )
        .head
      other.get(key).fold(r)(cls => r.copy(resolution = cls, researcherId = None))
    }
    ok(
      CollabGraph.build(
        spark,
        KnownGraph.input(
          spark,
          KnownGraph.workRows(ws),
          KnownGraph
            .mentionRows(ws)
            .map(r =>
              if (r.mentionId == mentionId("y5", 3, "D")) r.copy(year = Some(2021)) else r
            ) ++
            KnownGraph
              .mentionRows(ws)
              .filter(_.mentionId == mentionId("y6", 1, "B"))
              .map(_.copy(position = 5)) :+
            MentionIn(
              workId("y7"),
              null,
              2,
              Some(2020),
              "synthetic/phase06/y7",
              KnownGraph.UpstreamRunId
            ),
          Some(KnownGraph.pairRows(ws))
        ),
        KnownGraph.mapping(mapRows),
        KnownGraph
          .config("run-00000000000000000000000000060632", dir.resolve("cp-classes").toString)
          .copy(
            windows = Vector(TimeWindowSpec(2020, 2020)),
            pathQueries = Vector(PathQuery(ResearcherOf("A"), ResearcherOf("C"))),
            suppliedPartition = None,
            comparisons = Vector.empty
          )
      )
    )
  }

  test("exclusion reasons distinguish REJECTED, CONFLICT and UNCOVERED mapping classes") {
    assert(classes.invariantsPassed, classes.invariants.filterNot(_.passed).mkString("\n"))
    val wi = rows(classes.table("work-inclusion"))
      .map(r => workName(r.getAs[String]("workId")) -> r)
      .toMap
    assertResult(Some("INCOMPLETE_MAPPING_REJECTED_MENTION"))(
      Option(wi("y1").getAs[String]("exclusionReason"))
    )
    assertResult(Some("INCOMPLETE_CONFLICT_MENTION"))(
      Option(wi("y2").getAs[String]("exclusionReason"))
    )
    assertResult(Some("INCOMPLETE_UNCOVERED_MENTION"))(
      Option(wi("y3").getAs[String]("exclusionReason"))
    )
    assertResult("INCLUDED")(wi("y4").getAs[String]("status"))
    assertResult(Vector(1L, 0L, 0L, 0L))(
      Vector(
        "mappingRejectedMentionCount",
        "conflictMentionCount",
        "uncoveredMentionCount",
        "unresolvedMentionCount"
      )
        .map(long(wi("y1"), _))
    )
    assertResult(1L)(long(wi("y2"), "conflictMentionCount"))
    assertResult(1L)(long(wi("y3"), "uncoveredMentionCount"))
    val edges = rows(classes.table("coauthor-edges")).map(r =>
      (letter(r.getAs[String]("researcherA")), letter(r.getAs[String]("researcherB")))
    )
    assertResult(Vector(("A", "C")))(edges)
    assertResult(1L)(classes.count("works.excluded.INCOMPLETE_MAPPING_REJECTED_MENTION"))
    assertResult(1L)(classes.count("works.excluded.INCOMPLETE_CONFLICT_MENTION"))
    assertResult(1L)(classes.count("works.excluded.INCOMPLETE_UNCOVERED_MENTION"))
  }

  test("R4/R5: a work with several reasons keeps all of them, primary by precedence, with IDs") {
    // y5: integrity (D), unresolved (B) and conflict (C) all apply; integrity is primary (R4).
    val Vector(y5) = rows(classes.table("work-inclusion").filter(col("workId") === workId("y5")))
    assertResult("EXCLUDED")(y5.getAs[String]("status"))
    assertResult("INCOMPLETE_INTEGRITY_REJECTED_MENTION")(y5.getAs[String]("exclusionReason"))
    assertResult(
      Vector(
        "INCOMPLETE_INTEGRITY_REJECTED_MENTION",
        "INCOMPLETE_UNRESOLVED_MENTION",
        "INCOMPLETE_CONFLICT_MENTION"
      )
    )(strings(y5, "exclusionReasons"))
    assertResult(Vector(mentionId("y5", 3, "D")))(strings(y5, "integrityRejectedMentionIds"))
    assertResult(Vector(mentionId("y5", 1, "B")))(strings(y5, "unresolvedMentionIds"))
    assertResult(Vector(mentionId("y5", 2, "C")))(strings(y5, "conflictMentionIds"))
    assertResult(Vector.empty[String])(strings(y5, "mappingRejectedMentionIds"))
    assertResult(Vector(1L, 1L, 1L))(
      Vector("integrityRejectedMentionCount", "unresolvedMentionCount", "conflictMentionCount")
        .map(long(y5, _))
    )
    // Primary-reason counts and every-reason counts (R5) are both reported.
    // y5, y6 and y7 have integrity as their primary reason.
    assertResult(3L)(classes.count("works.excluded.INCOMPLETE_INTEGRITY_REJECTED_MENTION"))
    assertResult(1L)(classes.count("works.withReason.INCOMPLETE_UNRESOLVED_MENTION"))
    assertResult(2L)(classes.count("works.withReason.INCOMPLETE_CONFLICT_MENTION"))
    // y5's valid mentions stay in evidence with every reason; D's row is a rejected record.
    val ev = rows(classes.table("mention-evidence").filter(col("workId") === workId("y5")))
    assertResult(3)(ev.size)
    ev.foreach(r => assertResult(3)(strings(r, "exclusionReasons").size))
    assertResult(1L)(
      classes
        .table("rejected-records")
        .filter(col("recordKey") === mentionId("y5", 3, "D") && col("reason") === "YEAR_MISMATCH")
        .count()
    )
    // The excluded work changes no edge: 2020 still has only A-C (y4).
    assertResult(1L)(classes.table("coauthor-edges").count())
  }

  test("N1: two rejected rows of one mention give one mention ID and a count of 1") {
    val Vector(y6) = rows(classes.table("work-inclusion").filter(col("workId") === workId("y6")))
    assertResult(Vector("INCOMPLETE_INTEGRITY_REJECTED_MENTION"))(strings(y6, "exclusionReasons"))
    assertResult(Vector(mentionId("y6", 1, "B")))(strings(y6, "integrityRejectedMentionIds"))
    assertResult(1L)(long(y6, "integrityRejectedMentionCount"))
    // Both rows stay rejected records.
    assertResult(2L)(
      classes
        .table("rejected-records")
        .filter(
          col("recordKey") === mentionId("y6", 1, "B") && col(
            "reason"
          ) === "CONFLICTING_MENTION_ROWS"
        )
        .count()
    )
  }

  test("B2: a rejected row with a null mentionId still excludes its work (R1 on rows)") {
    assert(classes.invariantsPassed, classes.invariants.filterNot(_.passed).mkString("\n"))
    val Vector(y7) = rows(classes.table("work-inclusion").filter(col("workId") === workId("y7")))
    assertResult("EXCLUDED")(y7.getAs[String]("status"))
    assertResult(Vector("INCOMPLETE_INTEGRITY_REJECTED_MENTION"))(strings(y7, "exclusionReasons"))
    // Rows decide R1; the distinct non-null IDs report; the null-ID row is counted.
    assertResult(1L)(long(y7, "integrityRejectedRowCount"))
    assertResult(1L)(long(y7, "integrityRejectedNullIdRowCount"))
    assertResult(0L)(long(y7, "integrityRejectedMentionCount"))
    assertResult(Vector.empty[String])(strings(y7, "integrityRejectedMentionIds"))
    assertResult(2L)(long(y7, "mentionCount"))
    // The rejected record is present, with its work and no mention ID.
    assertResult(1L)(
      classes
        .table("rejected-records")
        .filter(
          col("recordKind") === "MENTION" && col("workId") === workId("y7") &&
            col("recordKey").isNull && col("reason") === "INVALID_MENTION_ID"
        )
        .count()
    )
    // y7 contributes no canonical authorship, so no edge or node comes from it.
    assertResult(0L)(
      classes.table("canonical-authorships").filter(col("canonicalWorkId") === workId("y7")).count()
    )
  }

  // ---- fail-closed mapping refusals ----------------------------------------------------------------

  private def refusal(mapping: MentionMapping, cfg: CollabConfig = null): String =
    CollabGraph.build(
      spark,
      KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7),
      mapping,
      if (cfg == null)
        KnownGraph.config("run-00000000000000000000000000060631", dir.resolve("cp-r").toString)
      else cfg
    ) match {
      case Left(r)  => r.code
      case Right(_) => "ACCEPTED"
    }

  private val full = KnownGraph.mappingRows(KnownGraph.Core :+ KnownGraph.W7)

  test("refusal: MAPPING_NOT_BOUND when the mapping is bound to another upstream run") {
    assertResult("MAPPING_NOT_BOUND")(
      refusal(
        KnownGraph.mapping(full).copy(boundUpstreamRunId = "run-0000000000000000000000000006ffff")
      )
    )
  }

  test(
    "refusal: a FIXTURE mapping may not carry researcher-resolution-v1 or a non-SYNTHETIC class"
  ) {
    assertResult("MAPPING_LABEL_INVALID")(
      refusal(KnownGraph.mapping(full).copy(label = "researcher-resolution-v1"))
    )
    assertResult("MAPPING_LABEL_INVALID")(
      refusal(KnownGraph.mapping(full).copy(evidenceClass = "REAL_RESERIALIZED"))
    )
  }

  test("refusal: MAPPING_COVERAGE_MISMATCH when a valid mention (U) has no mapping row") {
    assertResult("MAPPING_COVERAGE_MISMATCH")(
      refusal(KnownGraph.mapping(full.filterNot(_.resolution == "UNRESOLVED")))
    )
  }

  test("refusal: MAPPING_ROW_MISMATCH for a mapping row naming an unknown (mentionId, workId)") {
    val stray =
      MappingRow(mentionId("w9", 0, "Z"), workId("w9"), "ACCEPTED", Some(ResearcherOf("A")))
    assertResult("MAPPING_ROW_MISMATCH")(refusal(KnownGraph.mapping(full :+ stray)))
  }

  test("refusal: MAPPING_CONFLICT for two different decisions on one mention") {
    val other = full.head.copy(researcherId = Some(ResearcherOf("G")))
    assertResult("MAPPING_CONFLICT")(refusal(KnownGraph.mapping(full :+ other)))
  }

  test(
    "refusal: MAPPING_ROW_INVALID for ACCEPTED without a researcher or a researcher on UNRESOLVED"
  ) {
    assertResult("MAPPING_ROW_INVALID")(
      refusal(KnownGraph.mapping(full.updated(0, full.head.copy(researcherId = None))))
    )
    val u = full.indexWhere(_.resolution == "UNRESOLVED")
    assertResult("MAPPING_ROW_INVALID")(
      refusal(
        KnownGraph.mapping(full.updated(u, full(u).copy(researcherId = Some(ResearcherOf("A")))))
      )
    )
    assertResult("MAPPING_ROW_INVALID")(
      refusal(KnownGraph.mapping(full.updated(0, full.head.copy(researcherId = Some("A")))))
    )
  }

  test("refusal: INVALID_CONFIG for a bad window, run ID or limit") {
    val base =
      KnownGraph.config("run-00000000000000000000000000060632", dir.resolve("cp-c").toString)
    val m = KnownGraph.mapping(full)
    assertResult("INVALID_CONFIG")(
      refusal(m, base.copy(windows = Vector(TimeWindowSpec(2021, 2020))))
    )
    assertResult("INVALID_CONFIG")(refusal(m, base.copy(graphRunId = "run-x")))
    assertResult("INVALID_CONFIG")(refusal(m, base.copy(lpa = LpaParams(0L, 0))))
  }
}
