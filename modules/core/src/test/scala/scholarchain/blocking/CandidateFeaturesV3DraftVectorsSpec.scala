package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders.dblp
import SideBuildersV3._

/** DRAFT `candidate-features-v3` (spec D4, SHA-256 b22f4e7f...cbfa; work order 5A-DOM-CF3, record
  * 826, and its D4 delta, work order 5A-DOM-EI2, record 838), checked by hand against the policy
  * text: the synthetic snapshots of sections 9.1 and 9.1a, the WORK vectors T1 to T14 (9.2), the
  * MENTION vectors M1 to M6 (9.5), the real-data statuses (9.4), the cross-snapshot vectors T15,
  * T16 and M7 and the reference-element vectors RE1 to RE6 (9.6), and the invariants of section 4.1
  * in their D4 form. Every vector here is under an `exact-identifier-v1` binding (spec D6, section
  * 9; record 885), so the five identifier entries are NOT_APPLICABLE and every D5 value is
  * unchanged; the D6 vectors IX1 to IX19 are in CandidateFeaturesV3DraftIdentifierSpec. Every value
  * is synthetic. The code under test is unwired: no run, configuration or codec reaches it.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateFeaturesV3DraftVectorsSpec extends AnyFunSuite {
  import Fixtures.ok

  private val Snap1 = "synthetic-snapshot-cf3-9-1"
  private val Snap1a = "synthetic-snapshot-cf3-9-1a"

  private val srcA = oa("W9000001", Snap1)
  private val srcB = oa("W9000002", Snap1)
  private val srcC = oa("W9000003", Snap1)
  private val srcD = oa("W9000004", Snap1)
  private val srcE = oa("W9000005", Snap1)
  private val srcF = oa("W9000006", Snap1)

  // Section 9.1: referenced_works as returned.
  private val snap91 = snapshot(
    Vector(
      srcA -> Some(Vector("W9100011", "W9100012", "W9100013", "W9100014")),
      srcB -> Some(Vector("W9100012", "W9100013", "W9100015")),
      srcC -> Some(Vector("https://openalex.org/W9000001", "W9100011")),
      srcD -> Some(Vector("W9000001", "W9000002")),
      srcE -> Some(Vector[String]()),
      srcF -> Some(Vector("W9000002", "W9000003", "fixture-openalex:W1"))
    ),
    reads = true
  )
  private val Vector(a, b, c, d, e, f) = snap91.map(w => workX(w))

  private val srcG = oa("W9000007", Snap1a)
  private val srcH = oa("W9000008", Snap1a)
  private val srcJ = oa("W9000009", Snap1a)

  // Section 9.1a: a separate snapshot with self-citations.
  private val snap91a = snapshot(
    Vector(
      srcG -> Some(Vector("W9000007", "W9100016")),
      srcH -> Some(Vector("W9000007", "W9100016")),
      srcJ -> Some(Vector("W9000009"))
    ),
    reads = true
  )
  private val Vector(g, h, j) = snap91a.map(w => workX(w))

  // Section 9.6: a second synthetic OpenAlex snapshot S2 whose slice reads referenced_works. In S2,
  // W9000002 has RF = {W9100012, W9100013, W9100015} and CB = {W9000004}, and W9000005 has
  // referenced_works []. W9000004 is the one S2 work that cites W9000002.
  private val Snap2 = "synthetic-snapshot-cf3-9-6-s2"

  private val snap2 = snapshot(
    Vector(
      oa("W9000002", Snap2) -> Some(Vector("W9100012", "W9100013", "W9100015")),
      oa("W9000004", Snap2) -> Some(Vector("W9000002")),
      oa("W9000005", Snap2) -> Some(Vector[String]())
    ),
    reads = true
  )
  private val Vector(b2, d2, e2) = snap2.map(w => workX(w))

  private def ows(ws: String*): Option[Vector[ReferenceElement]] = Some(ws.toVector.map(ow))

  private def row(l: SideExtrasV3, r: SideExtrasV3): Vector[Cell] =
    cells(features(l, r), workCitationColumns)

  // ---- 9.1 and 9.1a --------------------------------------------------------------------------------

  test("9.1: RF and CB of the six works; E's empty list is absent, F's fixture value dropped") {
    assertResult(
      Vector(
        ows("W9100011", "W9100012", "W9100013", "W9100014"),
        ows("W9100012", "W9100013", "W9100015"),
        ows("W9000001", "W9100011"),
        ows("W9000001", "W9000002"),
        None,
        ows("W9000002", "W9000003")
      )
    )(snap91.map(_.rf))
    assertResult(
      Vector(
        ows("W9000003", "W9000004"),
        ows("W9000004", "W9000006"),
        ows("W9000006"),
        ows(),
        ows(),
        ows()
      )
    )(snap91.map(_.cb))
  }

  test("9.1a (D2): self-citations dropped from RF; a work is never its own citer") {
    assertResult(Vector(ows("W9100016"), ows("W9000007", "W9100016"), None))(snap91a.map(_.rf))
    assertResult(Vector(ows("W9000008"), ows(), ows()))(snap91a.map(_.cb))
    // the D1 values, which kept self-citations, are not produced
    assert(snap91a.head.rf != ows("W9000007", "W9100016"))
    assert(snap91a.head.cb != ows("W9000007", "W9000008"))
    assert(snap91a(2).cb != ows("W9000009"))
  }

  test("9.1: every CB is rebuilt from the RF column alone") {
    snap91.foreach { w =>
      val own = ow(w.source.recordId)
      val expected =
        snap91.filter(c => c.rf.exists(_.contains(own))).map(c => ow(c.source.recordId))
      assertResult(Some(expected))(w.cb)
    }
  }

  // ---- 9.2: WORK pairs -----------------------------------------------------------------------------

  test("T1 to T5: OpenAlex pairs of the 9.1 snapshot") {
    assertResult(Vector(P(4), P(3), P(2), P(5), P(1), P(3), P(0)))(row(a, b))
    assertResult(Vector(P(4), P(2), P(1), P(5), P(0), P(3), P(1)))(row(a, c))
    assertResult(Vector(P(4), MR, MR, MR, P(0), P(2), MR))(row(a, e))
    assertResult(Vector(P(2), P(2), P(1), P(3), P(0), P(0), P(0)))(row(d, f))
    assertResult(Vector(P(3), P(2), P(0), P(5), P(0), P(2), P(1)))(row(b, d))
  }

  test("T6 and T9: not comparable across source types, whatever data exist") {
    val smith = dblp("conf/syn/Smith20")
    val t6Absent = workX(smith, None, None)
    val t6Present = workX(smith, Some(Vector(dk("conf/syn/X19"))), Some(Vector()))
    val crossrefSrc = crossref("10.9999/syn.0001", "synthetic-snapshot-cf3-crossref")
    val t9Present = workX(crossrefSrc, Some(Vector(doi("10.9999/syn.0009"))), Some(Vector()))
    val allNa = Vector.fill(7)(NA)
    assertResult(allNa)(row(t6Absent, a))
    assertResult(allNa)(row(t6Present, a))
    assertResult(allNa)(row(t6Present, e))
    assertResult(allNa)(row(workX(crossrefSrc, None, None), a))
    assertResult(allNa)(row(t9Present, a))
  }

  private val notRead = Vector(ML, MR, MB, MB, MB, MB, MB)

  test("T7: two OpenAlex works under a slice that does not read references") {
    val s = "synthetic-snapshot-cf3-t7"
    val works = snapshot(
      Vector(
        oa("W9000001", s) -> Some(Vector("W9100011")),
        oa("W9000002", s) -> Some(Vector("W9100011"))
      ),
      reads = false
    )
    assert(works.forall(w => w.rf.isEmpty && w.cb.isEmpty))
    val Vector(l, r) = works.map(w => workX(w))
    assertResult(notRead)(row(l, r))
  }

  test("T8: two Crossref works under a slice that does not request reference") {
    val s = "synthetic-snapshot-cf3-t8"
    val works = snapshot(
      Vector(
        crossref("10.9999/syn.0001", s) -> None,
        crossref("10.9999/syn.0002", s) -> Some(Vector("10.9999/syn.0003"))
      ),
      reads = false
    )
    val Vector(l, r) = works.map(w => workX(w))
    assertResult(notRead)(row(l, r))
  }

  test("T10: two DBLP works under a slice that does not read <cite>") {
    val s = "synthetic-snapshot-cf3-t10"
    val works = snapshot(
      Vector(
        dblpIn("conf/syn/A20", s) -> Some(Vector("conf/syn/X19")),
        dblpIn("conf/syn/B21", s) -> None
      ),
      reads = false
    )
    val Vector(l, r) = works.map(w => workX(w))
    assertResult(notRead)(row(l, r))
  }

  private val t11 = {
    val s = "synthetic-snapshot-cf3-t11"
    snapshot(
      Vector(
        dblpIn("conf/syn/A20", s) -> Some(Vector("conf/syn/X19", "...", "journals/syn/Y18")),
        dblpIn("conf/syn/B21", s) -> Some(Vector("conf/syn/A20", "journals/syn/Y18"))
      ),
      reads = true
    )
  }

  test("T11: two DBLP works under a slice that reads <cite>; the placeholder ... is dropped") {
    assertResult(
      Vector(
        Some(Vector(dk("conf/syn/X19"), dk("journals/syn/Y18"))),
        Some(Vector(dk("conf/syn/A20"), dk("journals/syn/Y18")))
      )
    )(t11.map(_.rf))
    assertResult(Vector(Some(Vector(dk("conf/syn/B21"))), Some(Vector())))(t11.map(_.cb))
    val Vector(l, r) = t11.map(w => workX(w))
    assertResult(Vector(P(2), P(2), P(1), P(3), P(0), P(1), P(1)))(row(l, r))
  }

  test("T12 to T14 (D2): pairs of the 9.1a snapshot") {
    assertResult(Vector(P(1), P(2), P(1), P(2), P(0), P(1), P(1)))(row(g, h))
    assertResult(Vector(P(1), MR, MR, MR, P(0), P(1), MR))(row(g, j))
    assertResult(Vector(P(2), MR, MR, MR, P(0), P(0), MR))(row(h, j))
  }

  test("PC-39: MISSING precedes PRESENT for directCite even when the other side shows a citation") {
    // T3 note: A does not cite E, but E's RF is absent, so the status is MISSING_RIGHT, not 0
    assertResult(MR)(cells(features(a, e), Vector("citation.directCite")).head)
    // H cites G and J is absent: G x J is still MISSING_RIGHT (T13), never PRESENT 1
    assertResult(MR)(cells(features(g, j), Vector("citation.directCite")).head)
    // with both RFs present, D citing A is PRESENT 1
    assertResult(P(1))(cells(features(a, d), Vector("citation.directCite")).head)
  }

  test("pair rules: PairOrder, one subject kind") {
    assert(CandidateFeaturesV3Draft.newFeatures(b, a).isLeft)
    assert(CandidateFeaturesV3Draft.newFeatures(a, a).isLeft)
    assert(CandidateFeaturesV3Draft.newFeatures(a, null).isLeft)
    val m = mentionX(srcB, 0, "ana lopez", snap91(1).rf)
    val pair = if (UnsignedUtf8.compare(a.subjectId, m.subjectId) < 0) (a, m) else (m, a)
    assert(CandidateFeaturesV3Draft.newFeatures(pair._1, pair._2).isLeft)
  }

  // ---- 4.1: invariants -----------------------------------------------------------------------------

  private def canonicalPairs(sides: Vector[SideExtrasV3]): Vector[(SideExtrasV3, SideExtrasV3)] =
    for {
      x <- sides
      y <- sides
      if UnsignedUtf8.compare(x.subjectId, y.subjectId) < 0
    } yield (x, y)

  private def workInvariants(l: SideExtrasV3, r: SideExtrasV3): Unit = {
    val fs = features(l, r)
    def st(n: String): String = fs(n).status.wire
    def v(n: String): Long = fs(n).value.get
    val clue = l.subjectId + " x " + r.subjectId
    withClue(clue) {
      assertResult(st("citation.refInter"))(st("citation.refUnion"))
      assertResult(st("citation.coCitedByInter"))(st("citation.coCitedByUnion"))
      assertResult(Set("PRESENT", "MISSING_RIGHT").contains(st("citation.refInter")))(
        st("citation.refCountLeft") == "PRESENT"
      )
      assertResult(Set("PRESENT", "MISSING_LEFT").contains(st("citation.refInter")))(
        st("citation.refCountRight") == "PRESENT"
      )
      // (D4) not comparable: all seven NOT_APPLICABLE. Comparable: none of the five reference and
      // direct-citation entries is, and the two co-citation entries are exactly when the
      // snapshots differ.
      val coCitation = Vector("citation.coCitedByInter", "citation.coCitedByUnion")
      val referenceEntries = workCitationColumns.filterNot(coCitation.contains)
      assertResult(5)(referenceEntries.size)
      if (l.namespace != r.namespace)
        assert(workCitationColumns.forall(x => st(x) == "NOT_APPLICABLE"))
      else {
        assert(referenceEntries.forall(x => st(x) != "NOT_APPLICABLE"))
        coCitation.foreach { x =>
          assertResult(l.source.snapshot != r.source.snapshot)(st(x) == "NOT_APPLICABLE")
        }
      }
      if (st("citation.refInter") == "PRESENT") {
        val inter = v("citation.refInter")
        val union = v("citation.refUnion")
        val cl = v("citation.refCountLeft")
        val cr = v("citation.refCountRight")
        assert(inter <= math.min(cl, cr))
        assertResult(inter + union)(cl + cr)
        assert(union >= 1L)
      }
      if (st("citation.coCitedByInter") == "PRESENT")
        assert(v("citation.coCitedByInter") <= v("citation.coCitedByUnion"))
      assertResult(st("citation.refInter") == "PRESENT")(st("citation.directCite") == "PRESENT")
      Vector(l, r).foreach { s =>
        assert(!s.references.exists(_.contains(s.own)))
        assert(!s.citers.exists(_.contains(s.own)))
      }
      // never imputed: a value exactly when PRESENT
      fs.values.foreach(x => assertResult(x.status == FeatureStatus.Present)(x.value.isDefined))
    }
  }

  test("4.1: WORK invariants over every pair of each snapshot and every cross-source pair") {
    val t7 = snapshot(
      Vector(
        oa("W9000001", "synthetic-snapshot-cf3-t7") -> None,
        oa("W9000002", "synthetic-snapshot-cf3-t7") -> None
      ),
      reads = false
    ).map(w => workX(w))
    val t11Sides = t11.map(w => workX(w))
    val crossrefSides = snapshot(
      Vector(
        crossref("10.9999/syn.0001", "synthetic-snapshot-cf3-cr") -> Some(
          Vector("10.9999/syn.0002", "https://doi.org/10.9999/SYN.0003")
        ),
        crossref("10.9999/syn.0002", "synthetic-snapshot-cf3-cr") -> Some(
          Vector("10.9999/syn.0003", "10.9999/syn.0001")
        ),
        crossref("10.9999/syn.0004", "synthetic-snapshot-cf3-cr") -> Some(Vector())
      ),
      reads = true
    ).map(w => workX(w))
    val groups =
      Vector(
        Vector(a, b, c, d, e, f),
        Vector(g, h, j),
        t7,
        t11Sides,
        crossrefSides,
        Vector(b2, d2, e2)
      )
    val withinPairs = groups.flatMap(canonicalPairs)
    val crossPairs =
      canonicalPairs(Vector(a, b, c, d, e, f) ++ t11Sides ++ crossrefSides)
        .filter { case (x, y) => x.sourceType != y.sourceType }
    // (D4) comparable pairs across snapshots: OpenAlex works of S1, 9.1a, T7 and S2 with each other
    val openAlex = Vector(a, b, c, d, e, f, g, h, j, b2, d2, e2) ++ t7
    val crossSnapshotPairs =
      canonicalPairs(openAlex).filter { case (x, y) => x.source.snapshot != y.source.snapshot }
    assertResult(15 + 3 + 1 + 1 + 3 + 3)(withinPairs.size)
    assertResult(6 * 2 + 6 * 3 + 2 * 3)(crossPairs.size)
    // snapshots S1 {1..6}, 9.1a {7, 8, 9}, S2 {2, 4, 5} and T7 {1, 2} (W900000x): every pair
    // across two snapshots whose subject IDs differ
    assertResult(18 + (18 - 3) + (12 - 2) + 9 + 6 + (6 - 1))(crossSnapshotPairs.size)
    (withinPairs ++ crossPairs ++ crossSnapshotPairs).foreach { case (l, r) =>
      workInvariants(l, r)
    }
    crossPairs.foreach { case (l, r) =>
      assertResult(Vector.fill(7)(NA))(row(l, r))
    }
    crossSnapshotPairs.foreach { case (l, r) =>
      assertResult(Vector(NA, NA))(
        cells(features(l, r), Vector("citation.coCitedByInter", "citation.coCitedByUnion"))
      )
    }
  }

  // ---- 9.5: MENTION pairs --------------------------------------------------------------------------

  private def mentionPair(
      l: SnapWork,
      lp: Int,
      r: SnapWork,
      rp: Int
  ): (SideExtrasV3, SideExtrasV3) = {
    val (ln, rn) = listedNames(l.source, lp, r.source, rp)
    (mentionX(l.source, lp, ln, l.rf), mentionX(r.source, rp, rn, r.rf))
  }

  private def mentionRow(p: (SideExtrasV3, SideExtrasV3)): Vector[Cell] = {
    val fs = features(p._1, p._2)
    cells(fs, mentionCitationColumns) ++ cells(fs, Vector("source.classLeft", "source.classRight"))
  }

  private val Vector(wa, wb, wc, wd, we, _) = snap91
  private val Vector(wg, _, _) = snap91a

  test("M1 to M6: MENTION citation entries and source classes, left mention as listed") {
    assertResult(Vector(P(1), P(1), P(5), P(3), P(3)))(mentionRow(mentionPair(wa, 0, wc, 0)))
    assertResult(Vector(MR, MR, MR, P(3), P(3)))(mentionRow(mentionPair(wa, 0, we, 0)))
    val dblpWork = SnapWork(dblp("conf/syn/M3"), None, None)
    assertResult(Vector(NA, NA, NA, P(1), P(3)))(mentionRow(mentionPair(dblpWork, 0, wa, 0)))
    assertResult(Vector(P(0), P(4), P(4), P(3), P(3)))(mentionRow(mentionPair(wa, 0, wa, 1)))
    assertResult(Vector(P(1), P(0), P(5), P(3), P(3)))(mentionRow(mentionPair(wb, 0, wd, 0)))
    assertResult(Vector(P(0), P(1), P(1), P(3), P(3)))(mentionRow(mentionPair(wg, 0, wg, 1)))
  }

  test("M2 mirrored: the mention on E on the left gives MISSING_LEFT") {
    assertResult(Vector(ML, ML, ML, P(3), P(3)))(mentionRow(mentionPair(we, 0, wa, 0)))
  }

  test("MENTION pairs carry no co-citation entry and refuse a CB (PC-41)") {
    val (l, r) = mentionPair(wa, 0, wb, 0)
    val names = ok(CandidateFeaturesV3Draft.newFeatures(l, r)).map(_.name)
    assert(!names.exists(_.contains("coCitedBy")))
    assert(
      SideExtrasV3
        .create(
          SourceSubjectKind.Mention,
          l.subjectId,
          l.source,
          l.references,
          Some(Vector()),
          l.completeness,
          V1,
          None
        )
        .isLeft
    )
  }

  private def mirror(c: Cell): Cell =
    c._1 match {
      case "MISSING_LEFT"  => MR
      case "MISSING_RIGHT" => ML
      case _               => c
    }

  test("4.1: MENTION citation entries equal the WORK entries of (wL, wR); one work gives |RF(w)|") {
    val works = Vector(snap91, snap91a)
    var checked = 0
    works.foreach { group =>
      for {
        x <- group
        y <- group
      } {
        val (ml, mr) = mentionPair(x, 0, y, 1)
        val m = cells(features(ml, mr), mentionCitationColumns)
        if (x.source == y.source) {
          x.rf match {
            case Some(rf) => assertResult(Vector(P(0), P(rf.size.toLong), P(rf.size.toLong)))(m)
            case None     => assertResult(Vector(MB, MB, MB))(m)
          }
        } else {
          val (wx, wy) = (workX(x), workX(y))
          val forward = UnsignedUtf8.compare(wx.subjectId, wy.subjectId) < 0
          val w =
            if (forward)
              cells(
                features(wx, wy),
                Vector("citation.directCite", "citation.refInter", "citation.refUnion")
              )
            else
              cells(
                features(wy, wx),
                Vector("citation.directCite", "citation.refInter", "citation.refUnion")
              )
                .map(mirror)
          assertResult(w)(m)
        }
        checked += 1
      }
    }
    assertResult(36 + 9)(checked)
  }

  // ---- 9.6 (D4): reference elements and pairs across snapshots ------------------------------------

  private val coCitation = Vector("citation.coCitedByInter", "citation.coCitedByUnion")

  test("9.6: the S2 snapshot of T15, T16 and M7") {
    assertResult(Vector(ows("W9100012", "W9100013", "W9100015"), ows("W9000002"), None))(
      snap2.map(_.rf)
    )
    assertResult(Vector(ows("W9000004"), ows(), ows()))(snap2.map(_.cb))
  }

  test("T15, T16 (D4, PC-46): co-citation is NOT_APPLICABLE across snapshots; references stay") {
    assertResult(Vector(P(4), P(3), P(2), P(5), NA, NA, P(0)))(row(a, b2)) // T15
    assertResult(Vector(P(4), MR, MR, MR, NA, NA, MR))(row(a, e2)) // T16
    // NOT_APPLICABLE although both CB sets are present; within S1 the same subjects give PRESENT
    assert(Vector(a, b2, e2).forall(_.citers.isDefined))
    assertResult(Vector(P(1), P(3)))(cells(features(a, b), coCitation)) // T1
    assertResult(Vector(P(0), P(2)))(cells(features(a, e), coCitation)) // T3
    // the reference entries do not depend on the snapshots
    val references = workCitationColumns.filterNot(coCitation.contains)
    assertResult(cells(features(a, b), references))(cells(features(a, b2), references))
    assertResult(cells(features(a, e), references))(cells(features(a, e2), references))
  }

  test("PC-46: the snapshot test runs before the presence rules, and on WORK pairs only") {
    // CB absent on both sides and snapshots differ: NOT_APPLICABLE, not MISSING_BOTH
    val s1 = workX(srcA, snap91.head.rf, None)
    val s2 = workX(oa("W9000002", Snap2), snap2.head.rf, None)
    assertResult(Vector(NA, NA))(cells(features(s1, s2), coCitation))
    // the same pair within one snapshot is MISSING_BOTH
    val s1b = workX(srcB, snap91(1).rf, None)
    assertResult(Vector(MB, MB))(cells(features(s1, s1b), coCitation))
  }

  test("M7 (D4): a MENTION pair across snapshots carries no co-citation entry and is unchanged") {
    val p = mentionPair(wa, 0, snap2.head, 0)
    assert(p._1.source.snapshot != p._2.source.snapshot)
    assertResult(Vector(P(0), P(2), P(5), P(3), P(3)))(mentionRow(p))
    assert(!ok(CandidateFeaturesV3Draft.newFeatures(p._1, p._2)).exists(_.name.contains("coCited")))
    // the same values as the mentions on A and B of one snapshot (both RF sets are equal)
    assertResult(mentionRow(mentionPair(wa, 0, wb, 0)))(mentionRow(p))
  }

  test("RE1 to RE4 (D4, PC-45): the DBLP <cite> element rule; nothing is trimmed") {
    import ReferenceNamespace.{DblpKey, normalize}
    assertResult(Some("conf/syn/X19"))(normalize(DblpKey, "conf/syn/X19")) // RE1
    assertResult(None)(normalize(DblpKey, "...")) // RE2
    assertResult(None)(normalize(DblpKey, " conf/syn/X19")) // RE3
    assertResult(None)(normalize(DblpKey, "")) // RE4
    assertResult(None)(normalize(DblpKey, "conf/syn/X19 "))
    val src = dblpIn("conf/syn/Z22", "synthetic-snapshot-cf3-re")
    def rf(raw: String*) =
      ok(CandidateFeaturesV3Draft.referenceSet(src, true, Some(raw.toVector)))
    assertResult(Some(Vector(dk("conf/syn/X19"))))(rf("conf/syn/X19", "...", " conf/syn/X19", ""))
    assertResult(None)(rf("...", " conf/syn/X19", ""))
  }

  test("RE5, RE6 (D4, PC-47): Crossref reference elements from the selected DOI strings") {
    // The core takes the DOI strings that the slice selects from the reference members. RE5's
    // string rows are r1 "10.9999/SYN.0101", r4 "10.9999/syn.0101" and r6 "not a doi". Its member
    // rows r2 (no DOI), r3 (null DOI) and r5 (numeric DOI), and RE6's [r2, r3], select no string:
    // that member-level selection is slice-level (review 836, L1) and is not a core test.
    val s = "synthetic-snapshot-cf3-re5"
    val works = snapshot(
      Vector(
        crossref("10.9999/syn.0100", s) -> Some(
          Vector("10.9999/SYN.0101", "10.9999/syn.0101", "not a doi")
        ),
        crossref("10.9999/syn.0102", s) -> Some(Vector[String]())
      ),
      reads = true
    )
    assertResult(Vector(Some(Vector(doi("10.9999/syn.0101"))), None))(works.map(_.rf))
    val Vector(re5, re6) = works.map(w => workX(w))
    // comparable (both Crossref) and in one snapshot: RE5's refCount is PRESENT 1, RE6's is
    // MISSING
    assertResult(Vector(P(1), MR, MR, MR, P(0), P(0), MR))(row(re5, re6))
  }

  // ---- 9.4: real-data statuses ---------------------------------------------------------------------

  test("9.4: a DBLP x OpenAlex pair has every citation entry NOT_APPLICABLE, classes 1 and 3") {
    val l = workX(dblp("conf/syn/P1"), None, None)
    val r = workX(oa("W9000001", "synthetic-snapshot-2"), None, None)
    val fs = features(l, r)
    assertResult(Vector.fill(7)(NA))(cells(fs, workCitationColumns))
    assertResult(Vector(P(1), P(3)))(cells(fs, Vector("source.classLeft", "source.classRight")))
    assert(
      Vector("record.completenessLeft", "record.completenessRight").forall(n =>
        fs(n).status == FeatureStatus.Present
      )
    )
  }

  // ---- full catalog through the v2 sides -----------------------------------------------------------

  test("compute: 37 WORK entries; the 21 v2 entries are exactly candidate-features-v2's") {
    val title = "a synthetic study of citation graphs"
    val sideA =
      SideBuildersV2.work2(srcA, title, Some(2021), Vector("maria lopez"), Some("syn conf"))
    val sideB = SideBuildersV2.work2(srcB, title, None, Vector("maria lopez", "plato"), None)
    val kA = ok(CompletenessChecklist.fromSide(sideA, true, true))
    val kB = ok(CompletenessChecklist.fromSide(sideB, false, false))
    val xa = workX(wa.source, wa.rf, wa.cb, kA)
    val xb = workX(wb.source, wb.rf, wb.cb, kB)
    val all = ok(CandidateFeaturesV3Draft.compute(sideA, sideB, xa, xb))
    assertResult(37)(all.size)
    assertResult(CandidateFeaturesV3Draft.workCatalog.map(_.name))(all.map(_.name))
    assertResult(Vector())(CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Work, all))
    val v2 = ok(CandidateFeatures.compute(sideA, sideB))
    val v2Names = v2.map(_.name).toSet
    assertResult(v2)(all.filter(x => v2Names.contains(x.name)))
    assertResult(ok(CandidateFeaturesV3Draft.newFeatures(xa, xb)))(
      all.filterNot(x => v2Names.contains(x.name))
    )
    val fs = all.map(x => x.name -> x).toMap
    // K(A) = year, team, families, VN, type = 5; K(B) = team and families (plato has one) = 2
    assertResult(Vector(P(5), P(2)))(
      cells(fs, Vector("record.completenessLeft", "record.completenessRight"))
    )
  }

  test("compute: 29 MENTION entries; the 22 v2 entries are exactly candidate-features-v2's") {
    val title = "a synthetic study of citation graphs"
    val authors = Vector("maria lopez", "ana chen")
    val m0 = SideBuildersV2.mention2(srcA, title, Some(2021), authors, 0)
    val m1 = SideBuildersV2.mention2(srcC, title, Some(2022), authors, 1)
    val (l, r) = SideBuildersV2.ordered(m0, m1)
    def extras(s: CandidateSide): SideExtrasV3 = {
      val rf = if (s.source == srcA) wa.rf else wc.rf
      val k = ok(CompletenessChecklist.fromSide(s, false, true))
      ok(SideExtrasV3.create(s.subjectKind, s.subjectId, s.source, rf, None, k, V1, None))
    }
    val all = ok(CandidateFeaturesV3Draft.compute(l, r, extras(l), extras(r)))
    assertResult(29)(all.size)
    assertResult(CandidateFeaturesV3Draft.mentionCatalog.map(_.name))(all.map(_.name))
    val v2 = ok(CandidateFeatures.compute(l, r))
    val v2Names = v2.map(_.name).toSet
    assertResult(v2)(all.filter(x => v2Names.contains(x.name)))
    val fs = all.map(x => x.name -> x).toMap
    assertResult(Vector(P(1), P(1), P(5)))(cells(fs, mentionCitationColumns))
  }

  test("compute refuses v1 sides, mismatched extras and a checklist the side does not give") {
    val title = "a synthetic study of citation graphs"
    val sideA =
      SideBuildersV2.work2(srcA, title, Some(2021), Vector("maria lopez"), Some("syn conf"))
    val sideB = SideBuildersV2.work2(srcB, title, Some(2021), Vector("maria lopez"), None)
    val kA = ok(CompletenessChecklist.fromSide(sideA, true, true))
    val kB = ok(CompletenessChecklist.fromSide(sideB, false, true))
    val xa = workX(wa.source, wa.rf, wa.cb, kA)
    val xb = workX(wb.source, wb.rf, wb.cb, kB)
    assert(CandidateFeaturesV3Draft.compute(sideA, sideB, xa, xb).isRight)
    val v1A = SideBuildersV2.asV1(sideA)
    val v1B = SideBuildersV2.asV1(sideB)
    assert(CandidateFeaturesV3Draft.compute(v1A, v1B, xa, xb).isLeft)
    // extras of another work
    assert(
      CandidateFeaturesV3Draft.compute(sideA, sideB, xa, workX(wc.source, wc.rf, wc.cb, kB)).isLeft
    )
    // K1 disagrees with the side's year
    val wrongK = CompletenessChecklist.of(None, Vector("maria lopez"), false, true, true)
    assert(
      CandidateFeaturesV3Draft
        .compute(sideA, sideB, workX(wa.source, wa.rf, wa.cb, wrongK), xb)
        .isLeft
    )
    // K5 on a WORK side must be the side's VN
    assert(CompletenessChecklist.fromSide(sideA, false, true).isLeft)
    assert(CompletenessChecklist.fromSide(v1A, false, true).isLeft)
  }
}
