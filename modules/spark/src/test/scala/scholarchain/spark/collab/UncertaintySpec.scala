package scholarchain.spark.collab

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.{letter, workName, ResearcherOf}
import scholarchain.spark.collab.KnownGraphExpected._

/** The separate unresolved-mention case w7 = 2021: A, U under the fixture rule FX-COMPLETE-WORK-1
  * (record 21, superseding FX-COMPLETE-WORK-0 of record 08 with identical w1-w7 results).
  * SYNTHETIC. The core w1-w6 expectations are a separate fixture; this spec asserts that adding w7
  * leaves every canonical graph result unchanged (every record 02 value still holds) and that w7
  * stays in the evidence tables.
  */
class UncertaintySpec extends AnyFunSuite with LocalSparkSuite with Record02Checks {

  private val withW7 = KnownGraph.Core :+ KnownGraph.W7
  private lazy val dir = freshDir("w7")

  private val uMention = KnownGraph.mentionId("w7", 1, "U")

  private lazy val w7: CollabResult = ok(
    CollabGraph.build(
      spark,
      KnownGraph.inputOf(spark, withW7),
      KnownGraph.mappingOf(withW7),
      KnownGraph.config(
        "run-00000000000000000000000000060620",
        dir.resolve("cp-w7").toString,
        extraQueries =
          Vector(PathQuery(ResearcherOf("A"), uMention), PathQuery(uMention, ResearcherOf("A")))
      )
    )
  )

  test("w7 run: every invariant passes, the run is SYNTHETIC") {
    assert(w7.invariantsPassed, w7.invariants.filterNot(_.passed).mkString("\n"))
    assertResult("SYNTHETIC")(w7.evidenceClass)
  }

  test("record 08: input, included and excluded work counts per window, with the reason") {
    W7WorkCounts.foreach { case (window, (in, inc, exc)) =>
      val Vector(s) = rowsIn(w7.table("window-summary"), window)
      withClue(window + ": ") {
        assertResult(in, "input")(long(s, "inputWorks"))
        assertResult(inc, "included")(long(s, "includedWorks"))
        assertResult(exc, "excluded")(long(s, "excludedWorks"))
        assertResult(in)(w7.count("window." + window + ".inputWorks"))
        assertResult(inc)(w7.count("window." + window + ".includedWorks"))
        assertResult(exc)(w7.count("window." + window + ".excludedWorks"))
      }
    }
    val excluded = rows(w7.table("work-inclusion").filter(col("status") === "EXCLUDED"))
    assertResult(Vector("w7"))(excluded.map(r => workName(r.getAs[String]("workId"))))
    val Vector(x) = excluded
    assertResult("INCOMPLETE_UNRESOLVED_MENTION")(x.getAs[String]("exclusionReason"))
    assertResult(1L)(long(x, "nonAcceptedMentionCount"))
    assertResult(1L)(long(x, "acceptedMentionCount"))
    assertResult(7L)(w7.count("works.valid"))
    assertResult(6L)(w7.count("works.included"))
    assertResult(1L)(w7.count("works.excluded"))
  }

  test("record 08: mention rows per work, rows on excluded works, unresolved mentions") {
    val perWork = rows(w7.table("mention-evidence"))
      .groupBy(r => workName(r.getAs[String]("workId")))
      .map { case (w, rs) => w -> rs.size.toLong }
    assertResult(W7MentionsPerWork)(perWork)
    assertResult(W7MentionsExcluded)(w7.count("mentions.onExcludedWorks"))
    assertResult(W7Unresolved)(w7.count("mentions.nonAccepted"))
    // Conservation holds on the computed values: valid = on included + on excluded.
    assertResult(w7.count("mentions.valid"))(
      w7.count("mentions.onIncludedWorks") + w7.count("mentions.onExcludedWorks")
    )
  }

  // Record 08 as corrected by record 13 (erratum by the expected-value owner): 16 mention rows
  // over w1-w7 and 14 on included works, the sums of record 08's own per-work list.
  test("record 08 as corrected by record 13: totals 16 (all) and 14 (included works)") {
    assertResult(W7MentionsTotal)(w7.count("mentions.valid"))
    assertResult(W7MentionsIncluded)(w7.count("mentions.onIncludedWorks"))
    assertResult(W7MentionsPerWork.values.sum)(W7MentionsTotal)
  }

  test("B2: every output table carries graphRunId, mapping columns and evidenceClass, non-null") {
    assertResult(19)(w7.tables.size)
    assertResult(Vector.empty[String])(provenanceProblems(w7))
    assertResult(0L)(
      w7.table("semantic-summaries").filter(col("evidenceClass") =!= "SYNTHETIC").count()
    )
  }

  test(
    "R5: w7 keeps all its reasons with the affected mention IDs; the rule is FX-COMPLETE-WORK-1"
  ) {
    val Vector(x) =
      rows(w7.table("work-inclusion").filter(col("workId") === KnownGraph.workId("w7")))
    assertResult("INCOMPLETE_UNRESOLVED_MENTION")(x.getAs[String]("exclusionReason"))
    assertResult(Vector("INCOMPLETE_UNRESOLVED_MENTION"))(strings(x, "exclusionReasons"))
    assertResult(Vector(uMention))(strings(x, "unresolvedMentionIds"))
    Vector(
      "conflictMentionIds",
      "mappingRejectedMentionIds",
      "uncoveredMentionIds",
      "integrityRejectedMentionIds"
    )
      .foreach(c => assertResult(Vector.empty[String], c)(strings(x, c)))
    assertResult("FX-COMPLETE-WORK-1")(x.getAs[String]("incompleteWorkRule"))
    val Vector(s) = rowsIn(w7.table("window-summary"), "2021-2021")
    assertResult(1L)(long(s, "excludedUnresolved"))
    assertResult(0L)(long(s, "excludedIntegrityRejected"))
    val text =
      rowsIn(w7.table("semantic-summaries").filter(col("subjectKind") === "WINDOW"), "2021-2021")
        .map(_.getAs[String]("text"))
        .head
    Vector(
      "integrity-rejected mention 0",
      "unresolved mention 1",
      "conflict mention 0",
      "mapping-rejected mention 0",
      "uncovered mention 0",
      "no author mentions 0"
    )
      .foreach(t => assert(text.contains(t), t + " in " + text))
  }

  test("B2: summaries name the evidence class, the mapping and the fixture-only rule") {
    val s = w7.table("semantic-summaries")
    assertResult(0L)(
      s.filter(
        !col("text").contains("Evidence class SYNTHETIC") ||
          !col("text").contains("mapping FIXTURE spark-fixture-mapping-v0") ||
          !col("text").contains("fixture rule FX-COMPLETE-WORK-1")
      ).count()
    )
    // WINDOW rows cite the window's included works (w7 is excluded).
    val windows = rows(s.filter(col("subjectKind") === "WINDOW"))
      .map(r => r.getAs[String]("window") -> strings(r, "evidenceWorkIds").map(workName))
      .toMap
    assertResult(
      Map(
        "2020-2020" -> Vector("w1", "w2"),
        "2021-2021" -> Vector("w3", "w4", "w5", "w6"),
        "2020-2021" -> Vector("w1", "w2", "w3", "w4", "w5", "w6")
      )
    )(windows)
  }

  test("record 08: w7's two mention rows stay in the evidence tables with their status") {
    val ev = rows(w7.table("mention-evidence").filter(col("workId") === KnownGraph.workId("w7")))
      .map(r => r.getAs[String]("mentionId") -> r)
      .toMap
    val a = ev(KnownGraph.mentionId("w7", 0, "A"))
    assertResult("ACCEPTED")(a.getAs[String]("resolution"))
    assertResult("A")(letter(a.getAs[String]("researcherId")))
    assertResult("EXCLUDED")(a.getAs[String]("workStatus"))
    val u = ev(uMention)
    assertResult("UNRESOLVED")(u.getAs[String]("resolution"))
    assert(u.isNullAt(u.fieldIndex("researcherId")))
    assertResult("INCOMPLETE_UNRESOLVED_MENTION")(u.getAs[String]("exclusionReason"))
    assertResult(Vector(uMention))(
      rows(w7.table("unresolved-mentions")).map(_.getAs[String]("mentionId"))
    )
    assertResult("spark-fixture-mapping-v0")(u.getAs[String]("mappingLabel"))
  }

  test("record 08: U is in no node, edge, metric, component, community or path output") {
    val canonical = Vector(
      "canonical-authorships" -> Vector("researcherId"),
      "coauthor-edges" -> Vector("researcherA", "researcherB"),
      "researcher-metrics" -> Vector("researcherId", "componentId", "communityId"),
      "components" -> Vector("researcherId", "componentId"),
      "communities" -> Vector("researcherId", "communityId", "rawLabel"),
      "bridge-metrics" -> Vector("researcherId", "communityId")
    )
    canonical.foreach { case (t, cols) =>
      cols.foreach(c =>
        assertResult(0L, t + "." + c)(w7.table(t).filter(col(c) === uMention).count())
      )
    }
    val paths = rowsIn(w7.table("paths"), "2021-2021")
    val withU = paths.filter(r =>
      r.getAs[String]("sourceId") == uMention || r.getAs[String]("targetId") == uMention
    )
    assertResult(2)(withU.size)
    withU.foreach { r =>
      assertResult("MISSING_RESEARCHER")(r.getAs[String]("status"))
      assertResult(Vector(uMention))(strings(r, "missingEndpoints"))
      assert(strings(r, "path").isEmpty)
    }
    assertResult(0L)(
      w7.table("path-hops").filter(col("fromId") === uMention || col("toId") === uMention).count()
    )
  }

  // Record 08: every canonical value of record 02 is identical with w7 added, in every window.
  // The same record 02 assertions as KnownGraphSpec run here on the w1-w7 run; only the work
  // counts come from record 08.
  protected def checked: CollabResult = w7
  protected def workCounts: Map[String, (Long, Long, Long)] = W7WorkCounts

  record02Tests("w1-w7")

  test("record 08: A's row is unchanged (combined P 2, C 2, T 3, M 2, W 3; 2021 M 1 on w4 only)") {
    val a = rows(w7.table("researcher-metrics").filter(col("researcherId") === ResearcherOf("A")))
      .map(r => r.getAs[String]("window") -> r)
      .toMap
    val metrics =
      Vector("works", "distinctCoauthors", "coauthorSlots", "maxCoauthors", "weightedDegree")
    assertResult(Vector(2L, 2L, 3L, 2L, 3L))(metrics.map(long(a("2020-2021"), _)))
    assertResult(Vector(1L, 1L, 1L, 1L, 1L))(metrics.map(long(a("2021-2021"), _)))
    assertResult(Vector("w4"))(strings(a("2021-2021"), "maxCoauthorWorkIds").map(workName))
  }

  test("record 08: temporal comparison is unchanged by w7") {
    val edges = rows(w7.table("edge-temporal")).map { r =>
      (letter(r.getAs[String]("researcherA")) + "-" + letter(r.getAs[String]("researcherB"))) ->
        r.getAs[String]("status")
    }.toMap
    assertResult(
      Map(
        "A-B" -> "CONTINUING",
        "D-E" -> "CONTINUING",
        "C-D" -> "NEW",
        "A-C" -> "ENDED",
        "B-C" -> "ENDED",
        "D-F" -> "ENDED",
        "E-F" -> "ENDED"
      )
    )(edges)
  }
}
