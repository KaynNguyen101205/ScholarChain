package scholarchain.spark.adversarial.g4

import java.nio.file.{Files, Path => JPath}

import org.apache.spark.sql.{DataFrame, Row}
import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.adversarial.spark.collab.{Te1, Te1Json}
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabGraphJob.{Done, Refused, Usage}
import scholarchain.spark.collab.CollabTestSupport.ok

import Te1Json._

/** TE-G4-1 (phase-06 integration-02, orchestrator record 05) items 1-3: independent tests of the
  * owner's G4 rule (record 00 section 2 and 3) as implemented by SP-G4-1 under the explicitly
  * selected policy `G4-RESOLVED-PAIRS-v0`.
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only. Public API only.
  *
  * Expectations are this file's own: hand-computed numbers in the test bodies, cross-checked by a
  * small oracle (`G4Oracle`) written from the owner rule alone: a pair is kept iff both mentions
  * are ACCEPTED to two different researchers; pairs with a non-ACCEPTED endpoint are excluded and
  * the work keeps its other pairs; canonical self-pairs are dropped; kept pairs of one work naming
  * one canonical pair count once; weight = distinct works. Status meanings follow policy
  * researcher-resolution-v1 section 6.3 (null resolution = UNCOVERED, not evaluated). The
  * implementer's report (record 03) was not read before these tests were written.
  *
  * SYNTHETIC FIXTURE EVIDENCE ONLY.
  */
class TeG4PolicySpec extends AnyFunSuite with LocalSparkSuite {
  import TeG4._

  private lazy val base: JPath = freshDir("policy")
  private var counter = 0
  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }
  private def graphRun(n: Int): String = Te1.runId(0x64900000L + n.toLong)

  private def cfg(
      policy: Option[String],
      windows: Vector[TimeWindowSpec],
      authorize: Boolean = false
  ) =
    config(graphRun(counter + 1), next("cp").toString, windows, policy, authorize)

  private def rowsOf(df: DataFrame): Vector[Row] = df.collect().toVector
  private def s(r: Row, f: String): String = r.getAs[String](f)
  private def l(r: Row, f: String): Long = Te1.lng(r, f)
  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "RIGHT")
  private def rid(x: String): String = Te1.rid(x)

  // ================================================================================================
  // An independent oracle of the owner rule over TE-1 works.

  final case class G4Oracle(works: Vector[Te1.Work], excluded: Set[String]) {
    def accepted(raw: String): Boolean = Te1.resolutionOf(raw) == "ACCEPTED"
    def researcher(raw: String): String = rid(Te1.researcherOf(raw).get)
    def valid(w: Te1.Work): Vector[(String, Int)] =
      w.mentions.zipWithIndex.filter { case (raw, _) => Te1.mentionYear(w, raw) == w.year }

    final case class Cand(
        work: Te1.Work,
        a: String,
        b: String,
        status: String,
        pair: Option[(String, String)]
    )

    val candidates: Vector[Cand] = for {
      w <- works
      v = valid(w)
      i <- v.indices.toVector
      j <- (i + 1) until v.size
    } yield {
      val (ri, pi) = v(i)
      val (rj, pj) = v(j)
      val mi = Te1.mid(w.name, pi, ri)
      val mj = Te1.mid(w.name, pj, rj)
      val (a, b) = if (mi < mj) (mi, mj) else (mj, mi)
      val status =
        if (excluded(w.name)) PairOnExcluded
        else if (!accepted(ri) || !accepted(rj)) PairUnresolved
        else if (researcher(ri) == researcher(rj)) PairSelf
        else PairKept
      val pair =
        if (status == PairKept) {
          val (x, y) = (researcher(ri), researcher(rj))
          Some(if (x < y) (x, y) else (y, x))
        } else None
      Cand(w, a, b, status, pair)
    }

    def kept: Vector[Cand] = candidates.filter(_.status == PairKept)
    def contributions: Vector[(Te1.Work, (String, String))] =
      kept.map(c => (c.work, c.pair.get)).distinct

    def in(w: Te1.Work, win: TimeWindowSpec): Boolean =
      w.year.exists(y => y >= win.startYear && y <= win.endYear)

    def included(w: Te1.Work): Boolean = !excluded(w.name)

    /** (a, b) -> (weight, supporting work IDs sorted, first, last). */
    def edges(win: TimeWindowSpec): Map[(String, String), (Long, Vector[String], Int, Int)] =
      contributions
        .filter(c => in(c._1, win))
        .groupBy(_._2)
        .map { case (p, cs) =>
          val ws = cs.map(_._1).distinct
          p -> (
            ws.size.toLong,
            ws.map(w => Te1.wid(w.name)).sorted,
            ws.flatMap(_.year).min,
            ws.flatMap(_.year).max
          )
        }

    def evidenceRows(win: TimeWindowSpec): Int = kept.count(c => in(c.work, win))

    def team(w: Te1.Work): Set[String] =
      valid(w).collect { case (raw, _) if accepted(raw) => researcher(raw) }.toSet

    def hasNonAccepted(w: Te1.Work): Boolean = valid(w).exists { case (raw, _) => !accepted(raw) }

    /** researcher -> (P, T, M, resolvedSubsetWorks) over INCLUDED works of the window. */
    def metrics(win: TimeWindowSpec): Map[String, (Long, Long, Long, Long)] = {
      val ws = works.filter(w => included(w) && in(w, win))
      ws.flatMap(team)
        .distinct
        .map { r =>
          val mine = ws.filter(w => team(w).contains(r))
          val slots = mine.map(w => team(w).size.toLong - 1L)
          r -> (mine.size.toLong, slots.sum, slots.max, mine.count(hasNonAccepted).toLong)
        }
        .toMap
    }
  }

  // ================================================================================================
  // (1) The owner's required fixture: one publication with A, B (ACCEPTED, different researchers)
  // and U (unresolved).

  private val Owner: Vector[Te1.Work] = Vector(Te1.work("g4/abu", 2020, "A", "B", "?U"))
  private val OwnerWin = Vector(TimeWindowSpec(2020, 2020))
  private val OwnerWid = Te1.wid("g4/abu")
  private val MA = Te1.mid("g4/abu", 0, "A")
  private val MB = Te1.mid("g4/abu", 1, "B")
  private val MU = Te1.mid("g4/abu", 2, "?U")

  private lazy val owner: CollabResult =
    ok(
      CollabGraph.build(
        spark,
        inputOf(spark, Owner),
        fixtureMapping(Owner),
        cfg(Some(G4), OwnerWin)
      )
    )

  test("O-01 owner fixture: A-B kept, supported by the work; A-U and B-U excluded") {
    val r = owner
    assertResult(G4)(r.policy)
    val edges = rowsOf(r.table("coauthor-edges"))
    assertResult(1)(edges.size)
    val e = edges.head
    assertResult((rid("A"), rid("B")))((s(e, "researcherA"), s(e, "researcherB")))
    assertResult(1L)(l(e, "weight"))
    assertResult(Vector(OwnerWid))(Te1.strs(e, "supportingWorkIds"))
    assertResult((2020L, 2020L))((l(e, "firstYear"), l(e, "lastYear")))
    assertResult(edgeId("A", "B", OwnerWin.head))(s(e, "edgeId"))

    def key(a: String, b: String) = Set(a, b)
    val cands = rowsOf(r.table(CandidateTable))
      .map(x => key(s(x, "mentionIdA"), s(x, "mentionIdB")) -> s(x, "pairStatus"))
      .toMap
    assertResult(
      Map(key(MA, MB) -> PairKept, key(MA, MU) -> PairUnresolved, key(MB, MU) -> PairUnresolved)
    )(cands)

    // The kept pair is the evidence of the edge: the work and its J08 mention pair.
    val ev = rowsOf(r.table(EvidenceTable))
    assertResult(1)(ev.size)
    assertResult(OwnerWid)(s(ev.head, "workId"))
    assertResult(key(MA, MB))(key(s(ev.head, "mentionIdA"), s(ev.head, "mentionIdB")))
    assert(s(ev.head, "mentionIdA") < s(ev.head, "mentionIdB"))
    assertResult(s(e, "edgeId"))(s(ev.head, "edgeId"))
    assertResult(true)(ev.head.getAs[Boolean]("j08PairPresent"))
    assertResult(1L)(l(ev.head, "workMentionPairCount"))
    assertResult(G4)(s(ev.head, "incompleteWorkPolicy"))
    // U is never a node.
    val nodes = rowsOf(r.table("researcher-metrics")).map(x => s(x, "researcherId")).toSet
    assertResult(Set(rid("A"), rid("B")))(nodes)
  }

  test(
    "O-02 owner fixture: exactly one incomplete work and two unresolved-endpoint pair exclusions"
  ) {
    val r = owner
    val expected = Map(
      "g4.mentionPairs.candidates" -> 3L,
      "g4.mentionPairs." + PairKept -> 1L,
      "g4.mentionPairs." + PairUnresolved -> 2L,
      "g4.mentionPairs." + PairSelf -> 0L,
      "g4.mentionPairs." + PairOnExcluded -> 0L,
      "g4.mentionPairs." + PairUnresolved + ".endpointStatus.UNRESOLVED" -> 2L,
      "g4.mentionPairs." + PairUnresolved + ".endpointStatus.CONFLICT" -> 0L,
      "g4.mentionPairs." + PairUnresolved + ".endpointStatus.REJECTED" -> 0L,
      "g4.mentionPairs." + PairUnresolved + ".endpointStatus.UNCOVERED" -> 0L,
      "g4.works.incomplete" -> 1L,
      "g4.works.complete" -> 0L,
      "g4.workContributions" -> 1L,
      "g4.workContributions.consolidatedDuplicateMentionPairs" -> 0L,
      "g4.edgeEvidence.rows" -> 1L,
      "works.included" -> 1L,
      "works.excluded" -> 0L
    )
    expected.foreach { case (k, v) => assertResult(v, k)(r.count(k)) }
    val wi = rowsOf(r.table("work-inclusion"))
    assertResult(1)(wi.size)
    val w = wi.head
    assertResult("INCLUDED")(s(w, "status"))
    assertResult(ResolvedSubset)(s(w, "resolutionCoverage"))
    assertResult(null)(s(w, "exclusionReason"))
    assertResult(Vector(MU))(Te1.strs(w, "unresolvedMentionIds"))
    assertResult((3L, 2L, 1L))(
      (l(w, "mentionCount"), l(w, "acceptedMentionCount"), l(w, "nonAcceptedMentionCount"))
    )
    assertResult(G4)(s(w, "incompleteWorkRule"))
    // The unresolved mention stays as evidence.
    val un = rowsOf(r.table("unresolved-mentions"))
    assertResult(Vector((MU, "UNRESOLVED")))(un.map(x => (s(x, "mentionId"), s(x, "resolution"))))
    val me = rowsOf(r.table("mention-evidence").filter(col("mentionId") === MU))
    assertResult(Vector("INCLUDED"))(me.map(x => s(x, "workStatus")))
    // Resolved-subset team: two ACCEPTED researchers, never the three-author team.
    rowsOf(r.table("researcher-metrics")).foreach { m =>
      assertResult(2L, s(m, "researcherId"))(l(m, "maxTeamSize"))
      assertResult(1L)(l(m, "coauthorSlots"))
      assertResult(ResolvedSubset)(s(m, "teamSizeBasis"))
      assertResult(1L)(l(m, "resolvedSubsetWorks"))
    }
    val ws = rowsOf(r.table("window-summary"))
    assertResult(Vector((1L, 1L, 0L, 1L)))(
      ws.map(x =>
        (
          l(x, "includedWorks"),
          l(x, "includedResolvedSubsetWorks"),
          l(x, "excludedWorks"),
          l(x, "edges")
        )
      )
    )
  }

  test(
    "O-03 owner fixture under FX-COMPLETE-WORK-1 (historical, unchanged): the work is excluded, no edge"
  ) {
    val r = ok(
      CollabGraph.build(spark, inputOf(spark, Owner), fixtureMapping(Owner), cfg(None, OwnerWin))
    )
    assertResult(FX)(r.policy)
    assert(!r.isG4)
    assertResult(0L)(r.table("coauthor-edges").count())
    val w = rowsOf(r.table("work-inclusion")).head
    assertResult("EXCLUDED")(s(w, "status"))
    assertResult(ExUnresolved)(s(w, "exclusionReason"))
    assertResult(FX)(s(w, "incompleteWorkRule"))
    assert(!r.table("work-inclusion").columns.contains("resolutionCoverage"))
    assert(!r.tables.exists(t => t.name == EvidenceTable || t.name == CandidateTable))
    r.release()
  }

  // ================================================================================================
  // (2) Every status, self-pairs, consolidation, integrity, FX unchanged.

  /** Mixed fixture (work: year: mentions):
    *   - w1: 2020: A, B, ?U1 (UNRESOLVED)
    *   - w2: 2020: A, A~al, B (canonical self-pair A-A~al; (A,B) and (A~al,B) consolidate)
    *   - w3: 2021: A, B, %C1 (CONFLICT)
    *   - w4: 2021: C, D, !R1 (mapping REJECTED)
    *   - w5: 2021: B, C, ^N1 (UNCOVERED)
    *   - w6: 2021: ?X1, %X2 (no ACCEPTED mention)
    *   - w7: 2021: D, E@2020 (integrity-rejected mention row, YEAR_MISMATCH)
    *   - w8: 2021: E, F (its J08 pair row has year 2019: integrity-rejected pair, YEAR_MISMATCH)
    *   - w9: 2021: G (single author)
    *   - w10: 2021: no author mention
    *   - w11: 2020: A, A~x, B, B~y (4 kept pairs -> 1 contribution; 2 self-pairs)
    */
  private val Mixed: Vector[Te1.Work] = Vector(
    Te1.work("mx/w1", 2020, "A", "B", "?U1"),
    Te1.work("mx/w2", 2020, "A", "A~al", "B"),
    Te1.work("mx/w3", 2021, "A", "B", "%C1"),
    Te1.work("mx/w4", 2021, "C", "D", "!R1"),
    Te1.work("mx/w5", 2021, "B", "C", "^N1"),
    Te1.work("mx/w6", 2021, "?X1", "%X2"),
    Te1.work("mx/w7", 2021, "D", "E@2020"),
    Te1.work("mx/w8", 2021, "E", "F"),
    Te1.work("mx/w9", 2021, "G"),
    Te1.work("mx/w10", 2021),
    Te1.work("mx/w11", 2020, "A", "A~x", "B", "B~y")
  )
  private def wid(n: String) = Te1.wid("mx/" + n)
  private val W8 = wid("w8")
  private def mixedPairs(p: Vector[MentionPairIn]): Option[Vector[MentionPairIn]] =
    Some(p.map(x => if (x.workId == W8) x.copy(year = Some(2019)) else x))

  private val MixedOracle = G4Oracle(Mixed, Set("mx/w7", "mx/w8", "mx/w10"))

  private lazy val mixed: CollabResult =
    ok(
      CollabGraph.build(
        spark,
        inputOf(spark, Mixed, pairs = mixedPairs),
        fixtureMapping(Mixed),
        cfg(Some(G4), Windows3)
      )
    )

  test("M-00 the G4 build of the mixed fixture passes every invariant") {
    val failed = mixed.invariants.filterNot(_.passed)
    assert(failed.isEmpty, failed.mkString("\n"))
  }

  test(
    "M-01 every mention-pair candidate has the owner-rule status; hand counts agree with the oracle"
  ) {
    val got = rowsOf(mixed.table(CandidateTable))
      .map(x => (s(x, "workId"), s(x, "mentionIdA"), s(x, "mentionIdB")) -> s(x, "pairStatus"))
      .toMap
    val want = MixedOracle.candidates
      .map(c => (Te1.wid(c.work.name), c.a, c.b) -> c.status)
      .toMap
    assertResult(want)(got)
    // Hand-computed (see the fixture comment): 23 candidates = 10 kept + 9 unresolved + 3 self + 1.
    val byStatus = want.values.groupBy(identity).map { case (k, v) => k -> v.size.toLong }
    assertResult(Map(PairKept -> 10L, PairUnresolved -> 9L, PairSelf -> 3L, PairOnExcluded -> 1L))(
      byStatus
    )
    val counts = Map(
      "g4.mentionPairs.candidates" -> 23L,
      "g4.mentionPairs." + PairKept -> 10L,
      "g4.mentionPairs." + PairUnresolved -> 9L,
      "g4.mentionPairs." + PairSelf -> 3L,
      "g4.mentionPairs." + PairOnExcluded -> 1L,
      "g4.workContributions" -> 6L,
      "g4.workContributions.consolidatedDuplicateMentionPairs" -> 4L,
      "g4.workContributions.withConsolidation" -> 2L,
      "g4.works.complete" -> 3L,
      "g4.works.incomplete" -> 5L,
      "g4.edgeEvidence.rows" -> 20L,
      "works.included" -> 8L,
      "works.excluded" -> 3L
    )
    counts.foreach { case (k, v) => assertResult(v, k)(mixed.count(k)) }
    assertResult(MixedOracle.contributions.size.toLong)(mixed.count("g4.workContributions"))
  }

  test(
    "M-02 each non-ACCEPTED status excludes only the pairs it touches; counted per endpoint status"
  ) {
    // UNRESOLVED: w1 (2) + w6 (1); CONFLICT: w3 (2) + w6 (1); REJECTED: w4 (2); UNCOVERED: w5 (2).
    Map("UNRESOLVED" -> 3L, "CONFLICT" -> 3L, "REJECTED" -> 2L, "UNCOVERED" -> 2L).foreach {
      case (st, n) =>
        assertResult(n, st)(
          mixed.count("g4.mentionPairs." + PairUnresolved + ".endpointStatus." + st)
        )
    }
    // Each of w1, w3, w4, w5 keeps its one fully ACCEPTED pair and stays INCLUDED.
    val kept = rowsOf(mixed.table(CandidateTable).filter(col("pairStatus") === PairKept))
      .map(x => s(x, "workId") -> (s(x, "canonicalResearcherA"), s(x, "canonicalResearcherB")))
    Vector("w1" -> ("A", "B"), "w3" -> ("A", "B"), "w4" -> ("C", "D"), "w5" -> ("B", "C")).foreach {
      case (w, (a, b)) =>
        assertResult(Vector((rid(a), rid(b))), w)(kept.filter(_._1 == wid(w)).map(_._2))
    }
    val wi = rowsOf(mixed.table("work-inclusion")).map(x => s(x, "workId") -> x).toMap
    Vector("w1", "w3", "w4", "w5", "w6").foreach { w =>
      assertResult("INCLUDED", w)(s(wi(wid(w)), "status"))
      assertResult(ResolvedSubset, w)(s(wi(wid(w)), "resolutionCoverage"))
      assertResult(Vector.empty[String], w)(Te1.strs(wi(wid(w)), "exclusionReasons"))
    }
    // Per-class mention IDs are kept on the work row (UNCOVERED is the null J11 resolution).
    assertResult(Vector(Te1.mid("mx/w5", 2, "^N1")))(Te1.strs(wi(wid("w5")), "uncoveredMentionIds"))
    assertResult(Vector(Te1.mid("mx/w4", 2, "!R1")))(
      Te1.strs(wi(wid("w4")), "mappingRejectedMentionIds")
    )
    assertResult(Vector(Te1.mid("mx/w3", 2, "%C1")))(Te1.strs(wi(wid("w3")), "conflictMentionIds"))
    assertResult((1L, 1L))(
      (l(wi(wid("w6")), "unresolvedMentionCount"), l(wi(wid("w6")), "conflictMentionCount"))
    )
    // A work with no ACCEPTED mention is INCLUDED but contributes no node.
    val nodes2021 = rowsOf(mixed.table("researcher-metrics").filter(col("window") === "2021-2021"))
      .map(x => s(x, "researcherId"))
      .toSet
    assertResult(Set("A", "B", "C", "D", "G").map(rid))(nodes2021)
  }

  test(
    "M-03 malformed data still excludes its whole work; integrity is distinct from identity status"
  ) {
    val wi = rowsOf(mixed.table("work-inclusion")).map(x => s(x, "workId") -> x).toMap
    assertResult(("EXCLUDED", ExIntegrityMention, Vector(ExIntegrityMention, ExIntegrityPair)))(
      (
        s(wi(wid("w7")), "status"),
        s(wi(wid("w7")), "exclusionReason"),
        Te1.strs(wi(wid("w7")), "exclusionReasons")
      )
    )
    assertResult(("EXCLUDED", ExIntegrityPair, Vector(ExIntegrityPair)))(
      (
        s(wi(wid("w8")), "status"),
        s(wi(wid("w8")), "exclusionReason"),
        Te1.strs(wi(wid("w8")), "exclusionReasons")
      )
    )
    assertResult(1L)(l(wi(wid("w8")), "integrityRejectedPairRowCount"))
    // w8's two mentions are both ACCEPTED: its coverage is COMPLETE, yet it is excluded.
    assertResult(Complete)(s(wi(wid("w8")), "resolutionCoverage"))
    assertResult(("EXCLUDED", ExNoMentions, NoMentions))(
      (
        s(wi(wid("w10")), "status"),
        s(wi(wid("w10")), "exclusionReason"),
        s(wi(wid("w10")), "resolutionCoverage")
      )
    )
    // The E-F candidate of w8 is reported, never kept; its J08 pair was rejected, not repaired.
    val c8 = rowsOf(mixed.table(CandidateTable).filter(col("workId") === W8))
    assertResult(Vector((PairOnExcluded, false)))(
      c8.map(x => (s(x, "pairStatus"), x.getAs[Boolean]("j08PairPresent")))
    )
    val rej = rowsOf(mixed.table("rejected-records")).map(x =>
      (s(x, "recordKind"), s(x, "workId"), s(x, "reason"))
    )
    assert(rej.contains(("PAIR", W8, "YEAR_MISMATCH")), rej)
    assert(rej.contains(("MENTION", wid("w7"), "YEAR_MISMATCH")), rej)
    // E and F are no nodes: neither has an INCLUDED work.
    val allNodes = rowsOf(mixed.table("researcher-metrics")).map(x => s(x, "researcherId")).toSet
    assert(!allNodes.contains(rid("E")) && !allNodes.contains(rid("F")), allNodes)
    // Identity status never excludes a work under G4.
    Vector(ExUnresolved, ExConflict, ExMappingRejected, ExUncovered).foreach { reason =>
      assertResult(0L, reason)(
        mixed.table("work-inclusion").filter(col("exclusionReason") === reason).count()
      )
    }
  }

  test(
    "M-04 canonical self-pairs are dropped and within-work duplicates consolidate (weight = distinct works)"
  ) {
    val cand = rowsOf(mixed.table(CandidateTable))
    val self = cand.filter(x => s(x, "pairStatus") == PairSelf).map(x => s(x, "workId")).sorted
    assertResult(Vector(wid("w11"), wid("w11"), wid("w2")).sorted)(self)
    cand.filter(x => s(x, "pairStatus") == PairSelf).foreach { x =>
      assertResult(s(x, "researcherIdA"))(s(x, "researcherIdB"))
      assert(x.isNullAt(x.fieldIndex("canonicalResearcherA")))
    }
    val edges = rowsOf(mixed.table("coauthor-edges"))
    assert(
      edges.forall(e => s(e, "researcherA") < s(e, "researcherB")),
      "no self or unordered edge"
    )
    val ab2020 = edges
      .filter(e => s(e, "window") == "2020-2020")
      .map(e =>
        (s(e, "researcherA"), s(e, "researcherB"), l(e, "weight"), Te1.strs(e, "supportingWorkIds"))
      )
    assertResult(Vector((rid("A"), rid("B"), 3L, Vector(wid("w1"), wid("w11"), wid("w2")).sorted)))(
      ab2020
    )
    // Evidence keeps every contributing kept mention pair, with the consolidated count.
    val ev = rowsOf(mixed.table(EvidenceTable).filter(col("window") === "2020-2020"))
    val perWork = ev.groupBy(x => s(x, "workId")).map { case (w, xs) =>
      w -> (xs.size, xs.map(x => l(x, "workMentionPairCount")).distinct)
    }
    assertResult(
      Map(wid("w1") -> (1, Vector(1L)), wid("w2") -> (2, Vector(2L)), wid("w11") -> (4, Vector(4L)))
    )(perWork)
  }

  test(
    "M-05 edges per window equal the oracle (weight, supporting works, first/last year, ce1 ID)"
  ) {
    Windows3.foreach { win =>
      val got = rowsOf(mixed.table("coauthor-edges").filter(col("window") === win.id)).map { e =>
        (s(e, "researcherA"), s(e, "researcherB")) -> (
          l(e, "weight"),
          Te1.strs(e, "supportingWorkIds").sorted,
          l(e, "firstYear").toInt,
          l(e, "lastYear").toInt
        )
      }.toMap
      assertResult(MixedOracle.edges(win), win.id)(got)
      rowsOf(mixed.table("coauthor-edges").filter(col("window") === win.id)).foreach { e =>
        val (a, b) = (s(e, "researcherA"), s(e, "researcherB"))
        val name = (x: String) => Vector("A", "B", "C", "D", "G").find(rid(_) == x).get
        assertResult(edgeId(name(a), name(b), win))(s(e, "edgeId"))
      }
      val evRows = mixed.table(EvidenceTable).filter(col("window") === win.id).count()
      assertResult(MixedOracle.evidenceRows(win).toLong, win.id)(evRows)
    }
    assertResult(7L)(mixed.table("coauthor-edges").count())
  }

  test("M-06 J11 researcher IDs pass through unchanged; no identity is recomputed") {
    val mapped = Te1.mappingRows(Mixed).flatMap(_.researcherId).toSet
    val ca = rowsOf(mixed.table("canonical-authorships")).map(x => s(x, "researcherId")).toSet
    assertResult(Set("A", "B", "C", "D", "G").map(rid))(ca)
    assert(ca.subsetOf(mapped))
    // Every evidence row's recorded researcher IDs are exactly the mapping's for its mentions.
    val byMention = Te1.mappingRows(Mixed).map(m => m.mentionId -> m.researcherId.orNull).toMap
    rowsOf(mixed.table(EvidenceTable)).foreach { x =>
      assertResult(byMention(s(x, "mentionIdA")))(s(x, "researcherIdA"))
      assertResult(byMention(s(x, "mentionIdB")))(s(x, "researcherIdB"))
      assertResult(("ACCEPTED", "ACCEPTED"))((s(x, "resolutionA"), s(x, "resolutionB")))
    }
  }

  // ---- malformed ACCEPTED mappings: refused, never repaired --------------------------------------

  private def ownerWith(
      rows: Vector[MappingRow] => Vector[MappingRow]
  ): Either[CollabRefusal, CollabResult] =
    CollabGraph.build(
      spark,
      inputOf(spark, Owner),
      Te1.mapping(rows(Te1.mappingRows(Owner))),
      cfg(Some(G4), OwnerWin)
    )

  test("M-07 malformed or conflicting mapping rows still refuse the G4 run") {
    def at(i: Int)(f: MappingRow => MappingRow)(rs: Vector[MappingRow]) = rs.updated(i, f(rs(i)))
    val cases: Vector[(String, Vector[MappingRow] => Vector[MappingRow], String)] = Vector(
      ("ACCEPTED without researcher", at(0)(_.copy(researcherId = None)), "MAPPING_ROW_INVALID"),
      (
        "ACCEPTED with a malformed researcher",
        at(1)(_.copy(researcherId = Some("not-a-researcher"))),
        "MAPPING_ROW_INVALID"
      ),
      (
        "UNRESOLVED with a researcher",
        at(2)(_.copy(researcherId = Some(rid("U")))),
        "MAPPING_ROW_INVALID"
      ),
      ("lower-case accepted", at(0)(_.copy(resolution = "accepted")), "MAPPING_ROW_INVALID"),
      ("null resolution row", at(2)(_.copy(resolution = null)), "MAPPING_ROW_INVALID"),
      (
        "two rows for one mention",
        rs => rs :+ rs(0).copy(researcherId = Some(rid("Q"))),
        "MAPPING_CONFLICT"
      ),
      (
        "ACCEPTED row on another work",
        at(0)(_.copy(workId = Te1.wid("g4/other"))),
        "MAPPING_ROW_MISMATCH"
      ),
      ("a mention without mapping", rs => rs.take(2), "MAPPING_COVERAGE_MISMATCH")
    )
    cases.foreach { case (name, f, want) => assertResult(want, name)(code(ownerWith(f))) }
  }

  // ---- selection: explicit only, never by the fixture authorization flag ------------------------

  test(
    "M-08 policy selection: unknown names and G4 with the fixture authorization are INVALID_CONFIG"
  ) {
    val in = inputOf(spark, Owner)
    val m = fixtureMapping(Owner)
    Vector(
      "g4-resolved-pairs-v0",
      "G4-RESOLVED-PAIRS-V0",
      "G4-RESOLVED-PAIRS-v1",
      "G4-RESOLVED-PAIRS",
      "",
      " " + G4,
      G4 + " ",
      "FX-COMPLETE-WORK-0",
      "G4"
    )
      .foreach(p =>
        assertResult(InvalidConfig, "[" + p + "]")(
          code(CollabGraph.build(spark, in, m, cfg(Some(p), OwnerWin)))
        )
      )
    assertResult(InvalidConfig)(
      code(CollabGraph.build(spark, in, m, cfg(Some(G4), OwnerWin, authorize = true)))
    )
    // G4 needs the J08 pairs table.
    assertResult(PairsRequired)(
      code(
        CollabGraph.build(
          spark,
          inputOf(spark, Owner, pairs = _ => None),
          m,
          cfg(Some(G4), OwnerWin)
        )
      )
    )
  }

  // ---- a J11 run (RESOLUTION mapping) for the no-silent-default and CLI checks --------------------

  private lazy val ownerJ11 = writeJ11(next("j11-owner"), Owner)

  test(
    "M-09 no silent default: a RESOLUTION mapping without an explicit G4 selection is still refused"
  ) {
    val in = inputOf(spark, Owner)
    val src = openJ11(spark, ownerJ11, in)
    try {
      assertResult("RESOLUTION")(src.provenance.kind)
      assertResult(FixtureRuleRefusal, "none")(
        code(CollabGraph.build(spark, in, src, cfg(None, OwnerWin)))
      )
      assertResult(FixtureRuleRefusal, "explicit FX")(
        code(CollabGraph.build(spark, in, src, cfg(Some(FX), OwnerWin)))
      )
      assertResult(InvalidConfig, "G4 + flag")(
        code(CollabGraph.build(spark, in, src, cfg(Some(G4), OwnerWin, authorize = true)))
      )
      // Real input class with a RESOLUTION mapping: same refusal without the selection.
      val real = in.copy(provenance = in.provenance.copy(evidenceClass = "REAL_SAMPLE_DERIVED"))
      assertResult(FixtureRuleRefusal, "real input")(
        code(CollabGraph.build(spark, real, src, cfg(None, OwnerWin)))
      )
      // The flag alone never selects G4: it is the historical rule's narrow authorization.
      val narrow = ok(CollabGraph.build(spark, in, src, cfg(None, OwnerWin, authorize = true)))
      try {
        assertResult(FX)(narrow.policy)
        assert(!narrow.isG4)
        assert(!narrow.tables.exists(_.name == EvidenceTable))
        assertResult(0L)(narrow.table("coauthor-edges").count())
      } finally narrow.release()
    } finally src.release()
  }

  /** CLI path: the production resolver opens the J11 run; the input is the synthetic owner work. */
  private object OwnerSource extends CollabGraphJob.InputSource {
    def open(
        spark: org.apache.spark.sql.SparkSession,
        args: Map[String, String]
    ): Either[CollabRefusal, CollabInput] = Right(inputOf(spark, Owner))
  }

  private def cli(extra: String*): CollabGraphJob.Outcome = {
    val argv = Vector(
      "--mapping-kind",
      "resolution",
      "--resolution-run",
      ownerJ11.runDir.toString,
      "--resolution-run-id",
      J11Run,
      "--resolution-snapshot",
      J11Snap,
      "--windows",
      "2020-2020",
      "--graph-run-id",
      graphRun(900 + counter),
      "--checkpoint-dir",
      next("cli-cp").toString,
      "--out",
      next("cli-out").toString
    ) ++ extra
    CollabGraphJob.run(
      spark,
      argv.toArray,
      OwnerSource,
      CollabGraphJob.ProductionResolver,
      Vector.empty
    )
  }

  test(
    "M-10 CLI: no flag refuses (exit 3); G4 with the authorization flag or a bad name is a usage error"
  ) {
    cli() match {
      case Refused(r) => assertResult(FixtureRuleRefusal)(r.code)
      case other      => fail("expected the fixture-rule refusal, got " + other)
    }
    assertResult(3)(cli().exitCode)
    Vector(
      Vector("--incomplete-work-policy", G4, "--authorize-fixture-rule-on-real-input"),
      Vector("--authorize-fixture-rule-on-real-input", "--incomplete-work-policy", G4),
      Vector("--incomplete-work-policy", "g4"),
      Vector("--incomplete-work-policy")
    ).foreach { extra =>
      val o = cli(extra: _*)
      assert(o.isInstanceOf[Usage], extra + ": " + o)
      assertResult(2, extra)(o.exitCode)
    }
  }

  test(
    "M-11 CLI: --incomplete-work-policy G4 builds the owner fixture from the J11 run (v3-g4, COMPLETE)"
  ) {
    cli("--incomplete-work-policy", G4) match {
      case Done(w) =>
        assertResult("COMPLETE")(w.status)
        val dir = java.nio.file.Paths.get(w.runDir.toUri)
        val m = manifestOf(dir)
        assertResult(V3G4)((m / "schemaVersion").str)
        assertResult(G4)((m / BlockKey / "policy").str)
        val c = m / BlockKey / "counts"
        assertResult((3L, 1L, 2L, 1L))(
          (
            (c / "mentionPairCandidates").long,
            (c / "pairsKept").long,
            (c / "pairsExcludedUnresolvedEndpoint").long,
            (c / "worksIncomplete").long
          )
        )
        val frames = ok(CollabOutputs.readVerified(spark, CollabTestSupport.hadoopPath(dir)))
        val e = frames("coauthor-edges").collect().toVector
        assertResult(Vector((rid("A"), rid("B"), 1L)))(
          e.map(x => (s(x, "researcherA"), s(x, "researcherB"), l(x, "weight")))
        )
        assertResult("RESOLUTION")((m / "inputs" / "mapping" / "kind").str)
      case other => fail("expected Done, got " + other)
    }
  }

  test(
    "M-12 G4 never silently keeps an INCLUDED work's pair that the J08 table lacks (invariants fail)"
  ) {
    val two = Vector(Te1.work("g4/j08", 2020, "A", "B", "C"))
    val drop = (p: Vector[MentionPairIn]) => Some(p.take(2))
    val r = ok(
      CollabGraph.build(
        spark,
        inputOf(spark, two, pairs = drop),
        fixtureMapping(two),
        cfg(Some(G4), OwnerWin)
      )
    )
    try {
      assert(!r.invariantsPassed, "a candidate without its J08 pair must fail an invariant")
      val w = ok(
        CollabOutputs.write(spark, r, CollabTestSupport.hadoopPath(next("j08-out")), Vector.empty)
      )
      assert(w.status != "COMPLETE", w.status)
      assertResult("VERIFY_STATUS_NOT_COMPLETE")(code(CollabOutputs.readVerified(spark, w.runDir)))
    } finally r.release()
  }

  // ---- FX-COMPLETE-WORK-1 unchanged --------------------------------------------------------------

  /** The mixed fixture without w8 (an integrity-rejected J08 pair fails FX's own cross-check). */
  private val FxWorks: Vector[Te1.Work] = Mixed.filterNot(_.name == "mx/w8")

  private def fxBuild(policy: Option[String]): CollabResult =
    ok(
      CollabGraph.build(
        spark,
        inputOf(spark, FxWorks),
        fixtureMapping(FxWorks),
        config(graphRun(777), next("fx-cp").toString, Windows3, policy)
      )
    )

  test(
    "M-13 FX-COMPLETE-WORK-1: default and explicit selection give identical outputs and its original rule"
  ) {
    val d = fxBuild(None)
    val x = fxBuild(Some(FX))
    try {
      assertResult(FX)(d.policy)
      assertResult(FX)(x.policy)
      assert(d.invariantsPassed && x.invariantsPassed)
      assertResult(d.tables.map(_.name))(x.tables.map(_.name))
      assert(!d.tables.exists(t => t.name == EvidenceTable || t.name == CandidateTable))
      d.tables.foreach { t =>
        val (a, b) = Te1.sameMultiset(t.frame, x.table(t.name))
        assertResult((0L, 0L), t.name)((a, b))
      }
      assert(!d.table("work-inclusion").columns.contains("resolutionCoverage"))
      assert(!d.table("researcher-metrics").columns.contains("teamSizeBasis"))
      assert(!d.table("window-summary").columns.contains("includedResolvedSubsetWorks"))
      // The historical rule: any non-ACCEPTED mention excludes the whole work, by class.
      val wi = rowsOf(d.table("work-inclusion"))
        .map(r => s(r, "workId") -> Te1.strs(r, "exclusionReasons"))
        .toMap
      assertResult(
        Map(
          wid("w1") -> Vector(ExUnresolved),
          wid("w2") -> Vector.empty,
          wid("w3") -> Vector(ExConflict),
          wid("w4") -> Vector(ExMappingRejected),
          wid("w5") -> Vector(ExUncovered),
          wid("w6") -> Vector(ExUnresolved, ExConflict),
          wid("w7") -> Vector(ExIntegrityMention),
          wid("w9") -> Vector.empty,
          wid("w10") -> Vector(ExNoMentions),
          wid("w11") -> Vector.empty
        )
      )(wi)
      val edges = rowsOf(d.table("coauthor-edges")).map(e =>
        (s(e, "window"), s(e, "researcherA"), s(e, "researcherB"), l(e, "weight"))
      )
      assertResult(
        Set(("2020-2020", rid("A"), rid("B"), 2L), ("2020-2021", rid("A"), rid("B"), 2L))
      )(edges.toSet)
      // Under FX the team size is the complete canonical team (no resolved-subset label).
      rowsOf(d.table("work-inclusion")).foreach(r => assertResult(FX)(s(r, "incompleteWorkRule")))
    } finally { d.release(); x.release() }
  }

  // ================================================================================================
  // (3) Metrics: labelled resolved-subset measures; coverage retained; count families apart.

  test("X-01 researcher team-size metrics are RESOLVED_SUBSET measures and equal the oracle") {
    Windows3.foreach { win =>
      val want = MixedOracle.metrics(win)
      val got = rowsOf(mixed.table("researcher-metrics").filter(col("window") === win.id)).map {
        m =>
          assertResult(ResolvedSubset)(s(m, "teamSizeBasis"))
          assertResult(l(m, "maxCoauthors") + 1L)(l(m, "maxTeamSize"))
          assertResult(l(m, "coauthorSlots").toDouble / l(m, "works").toDouble)(
            m.getAs[Double]("avgCoauthorsPerWork")
          )
          assertResult(l(m, "coauthorSlots"))(l(m, "weightedDegree"))
          s(m, "researcherId") -> (
            l(m, "works"),
            l(m, "coauthorSlots"),
            l(m, "maxCoauthors"),
            l(m, "resolvedSubsetWorks")
          )
      }.toMap
      assertResult(want, win.id)(got)
    }
    // Hand values: in 2020-2021, B has 5 works, 5 resolved coauthor slots and 3 resolved-subset works.
    val b = rowsOf(
      mixed
        .table("researcher-metrics")
        .filter(col("window") === "2020-2021" && col("researcherId") === rid("B"))
    ).head
    assertResult((5L, 5L, 3L, 2L))(
      (l(b, "works"), l(b, "coauthorSlots"), l(b, "resolvedSubsetWorks"), l(b, "maxTeamSize"))
    )
  }

  test("X-02 summaries never call a resolved-subset team a complete author team") {
    val rs =
      rowsOf(mixed.table("semantic-summaries").filter(col("subjectKind") === "RESEARCHER_WINDOW"))
    assert(rs.nonEmpty)
    rs.foreach { r =>
      val t = s(r, "text")
      assert(t.contains("resolved-subset"), t)
      assert(t.contains("not a complete author-team size"), t)
    }
    val ws = rowsOf(mixed.table("semantic-summaries").filter(col("subjectKind") === "WINDOW"))
    ws.foreach(r => assert(s(r, "text").contains("RESOLVED_SUBSET"), s(r, "text")))
  }

  test(
    "X-03 coverage per window: resolved-subset works, exclusions by cause, unresolved evidence kept"
  ) {
    val ws = rowsOf(mixed.table("window-summary")).map(r => s(r, "window") -> r).toMap
    def row(w: String) = {
      val r = ws(w)
      Vector(
        "inputWorks",
        "includedWorks",
        "excludedWorks",
        "includedResolvedSubsetWorks",
        "excludedIntegrityRejected",
        "excludedIntegrityRejectedPair",
        "excludedNoAuthorMentions",
        "excludedUnresolved",
        "excludedConflict",
        "excludedMappingRejected",
        "excludedUncovered",
        "nodes",
        "edges",
        "totalWeight"
      ).map(c => l(r, c))
    }
    assertResult(Vector(3L, 3L, 0L, 1L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 1L, 3L))(row("2020-2020"))
    assertResult(Vector(8L, 5L, 3L, 4L, 1L, 2L, 1L, 0L, 0L, 0L, 0L, 5L, 3L, 3L))(row("2021-2021"))
    assertResult(Vector(11L, 8L, 3L, 5L, 1L, 2L, 1L, 0L, 0L, 0L, 0L, 5L, 3L, 6L))(row("2020-2021"))
    // Unresolved-mention evidence: every valid non-ACCEPTED mention, with its status, is kept.
    val un = rowsOf(mixed.table("unresolved-mentions"))
      .map(r => (s(r, "mentionId"), s(r, "resolution")))
      .toSet
    assertResult(
      Set(
        (Te1.mid("mx/w1", 2, "?U1"), "UNRESOLVED"),
        (Te1.mid("mx/w3", 2, "%C1"), "CONFLICT"),
        (Te1.mid("mx/w4", 2, "!R1"), "REJECTED"),
        (Te1.mid("mx/w5", 2, "^N1"), "UNCOVERED"),
        (Te1.mid("mx/w6", 0, "?X1"), "UNRESOLVED"),
        (Te1.mid("mx/w6", 1, "%X2"), "CONFLICT")
      )
    )(un)
    Map("UNRESOLVED" -> 2L, "CONFLICT" -> 2L, "REJECTED" -> 1L, "UNCOVERED" -> 1L).foreach {
      case (k, v) =>
        assertResult(v, k)(mixed.count("g4.mentions.onIncludedWorks." + k))
    }
    assertResult(16L)(mixed.count("g4.mentions.acceptedOnIncludedWorks"))
  }

  test(
    "X-04 count families stay apart: mention-pair candidates, work contributions, edges, works"
  ) {
    val dir = write(spark, mixed, next("mixed-out"))
    val m = manifestOf(dir)
    val c = (m / BlockKey / "counts").fields.map { case (k, v) => k -> new Nav(v).long }.toMap
    assertResult(
      Map(
        "mentionPairCandidates" -> 23L,
        "pairsOnExcludedWorks" -> 1L,
        "pairsExcludedUnresolvedEndpoint" -> 9L,
        "pairsExcludedCanonicalSelfPair" -> 3L,
        "pairsKept" -> 10L,
        "workContributions" -> 6L,
        "consolidatedDuplicateMentionPairs" -> 4L,
        "worksComplete" -> 3L,
        "worksIncomplete" -> 5L,
        "edgeEvidenceRows" -> 20L,
        "pairsExcludedUnresolvedEndpointWithEndpointStatusUNRESOLVED" -> 3L,
        "pairsExcludedUnresolvedEndpointWithEndpointStatusCONFLICT" -> 3L,
        "pairsExcludedUnresolvedEndpointWithEndpointStatusREJECTED" -> 2L,
        "pairsExcludedUnresolvedEndpointWithEndpointStatusUNCOVERED" -> 2L
      )
    )(c)
    // Canonical edges are counted per window elsewhere and never equal a mention-pair family here.
    val edgesPerWindow =
      rowsOf(mixed.table("window-summary")).map(r => s(r, "window") -> l(r, "edges")).toMap
    assertResult(Map("2020-2020" -> 1L, "2021-2021" -> 3L, "2020-2021" -> 3L))(edgesPerWindow)
    // Total weight of the all-years window = contributions in it (6), not kept mention pairs (10).
    assertResult(6L)(
      rowsOf(mixed.table("window-summary").filter(col("window") === "2020-2021"))
        .map(r => l(r, "totalWeight"))
        .head
    )
    // The metric rules are recorded as resolved-subset measures.
    val inclusion = (m / BlockKey / "metricInclusion").strings.mkString(" ")
    assert(
      inclusion.contains("RESOLVED-SUBSET") || inclusion.contains("RESOLVED_SUBSET"),
      inclusion
    )
    assert(inclusion.contains("NEVER complete canonical author-team sizes"), inclusion)
    val lim = (m / "integration" / "limitations").strings.mkString(" ")
    assert(lim.contains("RESOLVED-SUBSET"), lim)
    val handled = (m / BlockKey / "statusHandling").items.map(x => (x / "status").str).toSet
    assert(
      Set("ACCEPTED", "UNRESOLVED", "CONFLICT", "REJECTED", "UNCOVERED").subsetOf(handled),
      handled
    )
  }
}
