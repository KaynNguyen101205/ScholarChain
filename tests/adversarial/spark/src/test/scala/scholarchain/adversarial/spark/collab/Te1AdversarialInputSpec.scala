package scholarchain.adversarial.spark.collab

import org.apache.spark.sql.{Dataset, SparkSession}
import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{ok, rows}

/** A mapping whose provenance the test sets field by field. */
final case class Te1ClaimingMapping(mappingRows: Vector[MappingRow], provenance: MappingProvenance)
    extends MentionMapping {
  def rows(spark: SparkSession): Dataset[MappingRow] = {
    import spark.implicits._
    spark.createDataset(mappingRows)
  }
}

/** TE-1, PHASE-06-LOCAL-PREP-01: adversarial mapping and pair inputs. SYNTHETIC FIXTURE EVIDENCE.
  *
  * Fixture: d1 2020 (A, B, C); d2 2021 (B, C). One window 2020-2021. Expected graph by hand: A-B 1
  * (d1), A-C 1 (d1), B-C 2 (d1, d2).
  */
class Te1AdversarialInputSpec extends AnyFunSuite with LocalSparkSuite {
  import Te1._

  private val Works = Vector(work("d1", 2020, "A", "B", "C"), work("d2", 2021, "B", "C"))
  private val Windows = Vector(TimeWindowSpec(2020, 2021))

  private var runs = 0L
  private def cfg(): CollabConfig = {
    runs += 1
    config(
      runId(0x7e1c0100L + runs),
      freshDir("adv").resolve("cp").toString,
      Windows,
      Vector(q("A", "C"))
    )
  }

  private def build(mapping: MentionMapping, pairs: Vector[MentionPairIn] = pairRows(Works)) =
    CollabGraph.build(
      spark,
      input(spark, workRows(Works), mentionRows(Works), Some(pairs)),
      mapping,
      cfg()
    )

  private def code(e: Either[CollabRefusal, CollabResult]): String =
    e.fold(_.code, _ => "BUILT")

  private val Base = mappingRows(Works)
  private val AOnD1 = mid("d1", 0, "A")

  test("J08 cross-check: a dropped pair fails its invariant; a cross-work pair is rejected") {
    // Pairs of d1 in position order: (A,B), (A,C), (B,C). Drop (B,C). Add a pair claiming d1's A
    // with d2's B on work d1: d2's B mention is not on d1, so DANGLING_MENTION.
    // Cross-check by hand: mapped researcher pairs {d1 A-B, d1 A-C, d2 B-C}; pairs derived from
    // canonical authorships {d1 A-B, d1 A-C, d1 B-C, d2 B-C}; symmetric difference 1 row.
    val base = pairRows(Works)
    val dropped = mid("d1", 1, "B") -> mid("d1", 2, "C")
    val pairs = base.filterNot(p => (p.mentionIdA, p.mentionIdB) == dropped) :+
      MentionPairIn(wid("d1"), AOnD1, mid("d2", 0, "B"), Some(2020))
    assertResult(base.size - 1 + 1)(pairs.size)
    val r = ok(build(mapping(Base), pairs))
    val j08 = r.invariants.filter(_.name.startsWith("J08 pairs"))
    assertResult(1)(j08.size)
    assertResult((0L, 1L))((j08.head.expected, j08.head.actual))
    assert(!r.invariantsPassed)
    assertResult(1L)(r.count("rejected.DANGLING_MENTION"))
    // The graph itself is built from mentions, not pairs: unchanged.
    val e = rows(r.table("coauthor-edges")).map { x =>
      (x.getAs[String]("researcherA"), x.getAs[String]("researcherB")) -> lng(x, "weight")
    }.toMap
    assertResult(
      Map((rid("A"), rid("B")) -> 1L, (rid("A"), rid("C")) -> 1L, (rid("B"), rid("C")) -> 2L)
    )(e)
  }

  test("refusal: two ACCEPTED rows map one mention to two researchers (MAPPING_CONFLICT)") {
    val extra = Base :+ MappingRow(AOnD1, wid("d1"), "ACCEPTED", Some(rid("B")))
    assertResult("MAPPING_CONFLICT")(code(build(mapping(extra))))
  }

  test("refusal: a mapping row for a mention that is in no export (MAPPING_ROW_MISMATCH)") {
    val ghost = MappingRow(mid("ghost", 0, "Z"), wid("ghost"), "ACCEPTED", Some(rid("Z")))
    assertResult("MAPPING_ROW_MISMATCH")(code(build(mapping(Base :+ ghost))))
  }

  test("refusal: a real mention mapped under the wrong work ID (MAPPING_ROW_MISMATCH)") {
    val moved = Base.map(m => if (m.mentionId == AOnD1) m.copy(workId = wid("d2")) else m)
    assertResult("MAPPING_ROW_MISMATCH")(code(build(mapping(moved))))
  }

  test(
    "refusal: a resolution outside the vocabulary ('accepted' in lower case) (MAPPING_ROW_INVALID)"
  ) {
    val lower = Base.map(m => if (m.mentionId == AOnD1) m.copy(resolution = "accepted") else m)
    assertResult("MAPPING_ROW_INVALID")(code(build(mapping(lower))))
  }

  private def fixtureProvenance(policyVersion: String, sha: Option[String]): MappingProvenance =
    MappingProvenance(
      kind = MentionMapping.KindFixture,
      label = MentionMapping.FixtureLabel,
      policyVersion = policyVersion,
      policySha256 = sha,
      evidenceClass = "SYNTHETIC",
      mappingRunId = MappingRun,
      boundUpstreamRunId = Upstream,
      boundSnapshot = Snapshot
    )

  test("refusal before any Spark job: production label, non-SYNTHETIC class, wrong snapshot") {
    val sc = spark.sparkContext
    val recorder = new Te1JobRecorder
    sc.addSparkListener(recorder)
    val outcomes =
      try {
        val o = Vector(
          "label" -> code(build(mapping(Base).copy(label = "researcher-resolution-v1"))),
          "REAL" -> code(build(mapping(Base).copy(evidenceClass = "REAL_SAMPLE"))),
          "lower" -> code(build(mapping(Base).copy(evidenceClass = "synthetic"))),
          "snapshot" -> code(build(mapping(Base).copy(boundSnapshot = "te1-other-snapshot"))),
          // SP-2: right fixture label, but a policyVersion that is neither the fixture label nor
          // the production label (a near-miss version bump), then the right policyVersion with a
          // policy SHA-256 attached (a fixture carries none).
          "version" -> code(
            build(Te1ClaimingMapping(Base, fixtureProvenance("spark-fixture-mapping-v1", None)))
          ),
          "sha" -> code(
            build(
              Te1ClaimingMapping(
                Base,
                fixtureProvenance(MentionMapping.FixtureLabel, Some("sha256:" + "0" * 64))
              )
            )
          ),
          // SP-3 (record 22, gate G4): REAL input with a well-formed RESOLUTION mapping would run
          // under the fixture rule FX-COMPLETE-WORK-1; without the explicit authorization the
          // build refuses. The mapping is a test stub; only the gate is exercised.
          "real" -> code(
            CollabGraph.build(
              spark,
              input(spark, workRows(Works), mentionRows(Works), Some(pairRows(Works)))
                .copy(provenance = provenance.copy(evidenceClass = "REAL_RESERIALIZED")),
              Te1ClaimingMapping(
                Base,
                MappingProvenance(
                  kind = MentionMapping.KindResolution,
                  label = MentionMapping.ProductionPolicyLabel,
                  policyVersion = MentionMapping.ProductionPolicyLabel,
                  policySha256 = Some(MentionMapping.ProductionPolicySha256),
                  evidenceClass = "REAL_SAMPLE",
                  mappingRunId = MappingRun,
                  boundUpstreamRunId = Upstream,
                  boundSnapshot = Snapshot
                )
              ),
              cfg()
            )
          )
        )
        sc.setJobGroup("te1.control", "control", interruptOnCancel = false)
        try sc.parallelize(1 to 2, 1).count()
        finally sc.clearJobGroup()
        val deadline = System.nanoTime() + 60L * 1000L * 1000L * 1000L
        while (!recorder.all.exists(_.group == "te1.control") && System.nanoTime() < deadline)
          Thread.sleep(20L)
        o
      } finally sc.removeSparkListener(recorder)
    assertResult(
      Vector(
        "label" -> "MAPPING_LABEL_INVALID",
        "REAL" -> "MAPPING_LABEL_INVALID",
        "lower" -> "MAPPING_LABEL_INVALID",
        "snapshot" -> "MAPPING_NOT_BOUND",
        "version" -> "MAPPING_LABEL_INVALID",
        "sha" -> "MAPPING_LABEL_INVALID",
        "real" -> "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"
      )
    )(outcomes)
    val jobs = recorder.all.filterNot(_.group == "te1.control")
    assert(jobs.isEmpty, "jobs before the refusal: " + jobs.map(_.callSite).mkString("\n"))
  }

  test("refusal: a FIXTURE mapping that claims the production policy version and policy hash") {
    // A fixture adapter with a fixture label but policyVersion researcher-resolution-v1 and the
    // accepted policy SHA-256 would stamp mappingPolicyVersion = researcher-resolution-v1 on every
    // canonical output row of a SYNTHETIC run. MentionMapping states that a FIXTURE mapping "may
    // never carry the production label researcher-resolution-v1"; the policy version is the label
    // that reaches the outputs, so this must be refused like the label itself.
    val claiming = Te1ClaimingMapping(
      Base,
      fixtureProvenance(
        MentionMapping.ProductionPolicyLabel,
        Some(MentionMapping.ProductionPolicySha256)
      )
    )
    val outcome = build(claiming)
    outcome.foreach { r =>
      val stamped = r
        .table("coauthor-edges")
        .filter(col("mappingPolicyVersion") === MentionMapping.ProductionPolicyLabel)
        .count()
      info(
        "BUILT: evidence class " + r.evidenceClass + "; " + stamped +
          " coauthor-edges row(s) carry mappingPolicyVersion researcher-resolution-v1 with mappingKind FIXTURE"
      )
    }
    assertResult("MAPPING_LABEL_INVALID")(code(outcome))
  }

  test(
    "FX-COMPLETE-WORK-1: integrity exclusion, precedence, every reason with its mention IDs (R1-R6)"
  ) {
    // One window 2008, no J08 pairs. Hand derivation per work (reason = first that applies in the
    // order integrity, UNRESOLVED, CONFLICT, REJECTED, UNCOVERED, no mentions):
    //   y1 (Y1, Y2, Y3@2009): Y3's row says 2009 on a 2008 work -> YEAR_MISMATCH (integrity).
    //       Excluded INCOMPLETE_INTEGRITY_REJECTED_MENTION; NOT a truncated team {Y1, Y2}, so no
    //       Y1-Y2 edge and Y1, Y2 are not nodes. Counts (u, c, r, unc, int) = (0, 0, 0, 0, 1).
    //   y2 (Y4, ?Y5, Y6@2009): integrity and UNRESOLVED; integrity wins. (1, 0, 0, 0, 1).
    //   y3 (Y7, Y8): complete -> INCLUDED; the only edge Y7-Y8, weight 1. (0, 0, 0, 0, 0).
    //   y4 (Y9, !Y10, ?Y11): UNRESOLVED beats REJECTED -> INCOMPLETE_UNRESOLVED_MENTION. (1, 0, 1, 0, 0).
    //   y5 (Y12, %Y13, !Y14): CONFLICT beats REJECTED -> INCOMPLETE_CONFLICT_MENTION. (0, 1, 1, 0, 0).
    //   y6 (Y15, ^Y16): UNCOVERED -> INCOMPLETE_UNCOVERED_MENTION. (0, 0, 0, 1, 0).
    //   y7 (no mention row): NO_AUTHOR_MENTIONS. (0, 0, 0, 0, 0).
    //   y8 (Z1): a valid single-author work (R6) -> INCLUDED; Z1 is an isolated node: P 1, C 0,
    //       T 0, W 0, coreness 0, a singleton component.
    // R5 (record 21): every applicable reason is kept in precedence order, each with the IDs of
    // its affected mentions (position p of work w is mid(w, p, raw)):
    //   y1 [INTEGRITY]                   integrity ids [y1#2 Y3@2009]
    //   y2 [INTEGRITY, UNRESOLVED]       integrity [y2#2 Y6@2009]; unresolved [y2#1 ?Y5]
    //   y3 [] (included)                 y8 [] (included)
    //   y4 [UNRESOLVED, MAPPING_REJECTED] unresolved [y4#2 ?Y11]; mapping-rejected [y4#1 !Y10]
    //   y5 [CONFLICT, MAPPING_REJECTED]  conflict [y5#1 %Y13]; mapping-rejected [y5#2 !Y14]
    //   y6 [UNCOVERED]                   uncovered [y6#1 ^Y16]
    //   y7 [NO_AUTHOR_MENTIONS]          no IDs
    //   y9 (Y20@2009): its ONLY mention row is integrity-rejected (YEAR_MISMATCH). R3 read
    //       literally (record 26): the work HAS a mention row, so it is not NO_AUTHOR_MENTIONS.
    //       Reasons exactly [INTEGRITY]; integrity IDs [y9#0 Y20@2009]; counts (0, 0, 0, 0, 1).
    // Window 2008: 9 input works, 2 included, 7 excluded; nodes {Y7, Y8, Z1}; 1 edge.
    // Rejected records: 3 mention rows YEAR_MISMATCH (Y3, Y6, Y20).
    val ws = Vector(
      work("y1", 2008, "Y1", "Y2", "Y3@2009"),
      work("y2", 2008, "Y4", "?Y5", "Y6@2009"),
      work("y3", 2008, "Y7", "Y8"),
      work("y4", 2008, "Y9", "!Y10", "?Y11"),
      work("y5", 2008, "Y12", "%Y13", "!Y14"),
      work("y6", 2008, "Y15", "^Y16"),
      Work("y7", Some(2008), Vector.empty),
      work("y8", 2008, "Z1"),
      work("y9", 2008, "Y20@2009")
    )
    val r = ok(
      CollabGraph.build(
        spark,
        input(spark, workRows(ws), mentionRows(ws), None),
        mapping(mappingRows(ws)),
        config(
          runId(0x7e1c0200L),
          freshDir("precedence").resolve("cp").toString,
          Vector(TimeWindowSpec(2008, 2008)),
          Vector(q("Y1", "Y2"), q("Y7", "Y8"))
        )
      )
    )
    val failed = r.invariants.filterNot(_.passed)
    assert(failed.isEmpty, failed.mkString("\n"))
    val inc = rows(r.table("work-inclusion")).map(x => x.getAs[String]("workId") -> x).toMap
    val expected = Map(
      "y1" -> (("EXCLUDED", "INCOMPLETE_INTEGRITY_REJECTED_MENTION", (0L, 0L, 0L, 0L, 1L))),
      "y2" -> (("EXCLUDED", "INCOMPLETE_INTEGRITY_REJECTED_MENTION", (1L, 0L, 0L, 0L, 1L))),
      "y3" -> (("INCLUDED", null, (0L, 0L, 0L, 0L, 0L))),
      "y4" -> (("EXCLUDED", "INCOMPLETE_UNRESOLVED_MENTION", (1L, 0L, 1L, 0L, 0L))),
      "y5" -> (("EXCLUDED", "INCOMPLETE_CONFLICT_MENTION", (0L, 1L, 1L, 0L, 0L))),
      "y6" -> (("EXCLUDED", "INCOMPLETE_UNCOVERED_MENTION", (0L, 0L, 0L, 1L, 0L))),
      "y7" -> (("EXCLUDED", "NO_AUTHOR_MENTIONS", (0L, 0L, 0L, 0L, 0L))),
      "y8" -> (("INCLUDED", null, (0L, 0L, 0L, 0L, 0L))),
      "y9" -> (("EXCLUDED", "INCOMPLETE_INTEGRITY_REJECTED_MENTION", (0L, 0L, 0L, 0L, 1L)))
    )
    assertResult(expected.keySet.map(wid))(inc.keySet)
    expected.foreach { case (w, (status, reason, counts)) =>
      val x = inc(wid(w))
      assertResult(status, w)(x.getAs[String]("status"))
      assertResult(reason, w)(x.getAs[String]("exclusionReason"))
      assertResult(counts, w)(
        (
          lng(x, "unresolvedMentionCount"),
          lng(x, "conflictMentionCount"),
          lng(x, "mappingRejectedMentionCount"),
          lng(x, "uncoveredMentionCount"),
          lng(x, "integrityRejectedMentionCount")
        )
      )
    }
    // R5: all reasons, in precedence order, with the per-reason mention IDs.
    val I = "INCOMPLETE_INTEGRITY_REJECTED_MENTION"
    val U = "INCOMPLETE_UNRESOLVED_MENTION"
    val C = "INCOMPLETE_CONFLICT_MENTION"
    val R = "INCOMPLETE_MAPPING_REJECTED_MENTION"
    val X = "INCOMPLETE_UNCOVERED_MENTION"
    val reasons = Map(
      "y1" -> Vector(I),
      "y2" -> Vector(I, U),
      "y3" -> Vector.empty[String],
      "y4" -> Vector(U, R),
      "y5" -> Vector(C, R),
      "y6" -> Vector(X),
      "y7" -> Vector("NO_AUTHOR_MENTIONS"),
      "y8" -> Vector.empty[String],
      "y9" -> Vector(I)
    )
    reasons.foreach { case (w, rs) =>
      assertResult(rs, w)(strs(inc(wid(w)), "exclusionReasons"))
    }
    // (integrity, unresolved, conflict, mapping-rejected, uncovered) ID lists per work.
    val e0 = Vector.empty[String]
    val ids = Map(
      "y1" -> ((Vector(mid("y1", 2, "Y3@2009")), e0, e0, e0, e0)),
      "y2" -> ((Vector(mid("y2", 2, "Y6@2009")), Vector(mid("y2", 1, "?Y5")), e0, e0, e0)),
      "y3" -> ((e0, e0, e0, e0, e0)),
      "y4" -> ((e0, Vector(mid("y4", 2, "?Y11")), e0, Vector(mid("y4", 1, "!Y10")), e0)),
      "y5" -> ((e0, e0, Vector(mid("y5", 1, "%Y13")), Vector(mid("y5", 2, "!Y14")), e0)),
      "y6" -> ((e0, e0, e0, e0, Vector(mid("y6", 1, "^Y16")))),
      "y7" -> ((e0, e0, e0, e0, e0)),
      "y8" -> ((e0, e0, e0, e0, e0)),
      "y9" -> ((Vector(mid("y9", 0, "Y20@2009")), e0, e0, e0, e0))
    )
    ids.foreach { case (w, expectedIds) =>
      val x = inc(wid(w))
      assertResult(expectedIds, w)(
        (
          strs(x, "integrityRejectedMentionIds"),
          strs(x, "unresolvedMentionIds"),
          strs(x, "conflictMentionIds"),
          strs(x, "mappingRejectedMentionIds"),
          strs(x, "uncoveredMentionIds")
        )
      )
    }
    assertResult(3L)(r.count("rejected.YEAR_MISMATCH"))
    // Not a truncated team: nothing of y1 or y2 reaches the canonical tables.
    assertResult(Set(wid("y3"), wid("y8")))(
      rows(r.table("canonical-authorships")).map(_.getAs[String]("canonicalWorkId")).toSet
    )
    val nodes = rows(r.table("researcher-metrics")).map(_.getAs[String]("researcherId")).toSet
    assertResult(Set(rid("Y7"), rid("Y8"), rid("Z1")))(nodes)
    // R6: Z1 stays an isolated node.
    val Vector(z1) = rows(r.table("researcher-metrics").filter(col("researcherId") === rid("Z1")))
    assertResult((1L, 0L, 0L, 0L, 0L))(
      (
        lng(z1, "works"),
        lng(z1, "distinctCoauthors"),
        lng(z1, "coauthorSlots"),
        lng(z1, "weightedDegree"),
        lng(z1, "coreness")
      )
    )
    val e = rows(r.table("coauthor-edges"))
      .map(x => (x.getAs[String]("researcherA"), x.getAs[String]("researcherB"), lng(x, "weight")))
    assertResult(Vector((rid("Y7"), rid("Y8"), 1L)))(e)
    val Vector(s) = rows(r.table("window-summary"))
    assertResult((9L, 2L, 7L))(
      (lng(s, "inputWorks"), lng(s, "includedWorks"), lng(s, "excludedWorks"))
    )
    val Vector(p) = rows(r.table("paths").filter(col("sourceId") === rid("Y1")))
    assertResult("MISSING_RESEARCHER")(p.getAs[String]("status"))
  }
}
