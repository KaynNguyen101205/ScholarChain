package scholarchain.adversarial.hadoop

import scholarchain.hadoop.CandidateBounds

import CandidateAdversarialSupport._

// The SYNTHETIC fixtures of the candidate-run adversarial specs. Every name, title, DOI, ORCID iD
// and record key is invented. Expected values that the specs state by hand are derived in the
// comments from blocking-key-v1 (BK) and candidate-features-v1 (CF), and from 19 P1-P4.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH.
object CandidateAdversarialFixtures {

  // ---- P2: the per-mention cap ------------------------------------------------------------------
  //
  // Mention partners (BK s8, R1 L0 keys; RW adds blocks, never partners, after dedup):
  //   R1|lee|a  : DBLP dL1 (d1 "Ann Lee"), dL2 (d2 "Ann Lee");
  //               OpenAlex oL1 (W7100000001 "A. Lee"), oL2 (W7100000002 "Ann Lee"),
  //               oL3 (W7100000003 "Al Lee")
  //   R1|chu|b  : dChu (d1), oChu (W7100000001)
  //   others    : R1|day|c, R1|fox|e, R1|quill|z are singletons.
  // So dL1 and dL2 have 3 distinct partners, oL1..oL3 have 2, dChu and oChu 1 (19 P2: distinct
  // cross-source partners after deduplication across blocks). (dL1, oL1) and (dChu, oChu) also
  // share RW|doi|...|10.7777/p2x1, so each of them is one candidate citing 2 blocks.
  // Work pairs: only (d1, W7100000001), sharing W1, W2, W3 and WX (4 blocks). Works have no cap.
  // Subjects: 6 works and 10 mentions, 16 in all.
  val p2Dblp: Vector[W] = Vector(
    W(
      "conf/advp2/d1",
      "Alpha Systems.",
      Some(2020),
      Vector(a("Ann Lee"), a("Bo Chu")),
      Vector("10.7777/p2x1")
    ),
    W("conf/advp2/d2", "Beta Networks.", Some(2021), Vector(a("Ann Lee"), a("Cy Day"))),
    W("conf/advp2/d3", "Gamma Logic.", Some(2019), Vector(a("Zed Quill")))
  )

  val p2OpenAlex: Vector[W] = Vector(
    W(
      "W7100000001",
      "Alpha Systems",
      Some(2020),
      Vector(a("A. Lee"), a("Bo Chu")),
      Vector("10.7777/p2x1")
    ),
    W("W7100000002", "Delta Things", Some(2018), Vector(a("Ann Lee"), a("Ed Fox"))),
    W("W7100000003", "Epsilon Graphs", Some(2017), Vector(a("Al Lee")))
  )

  // ---- the oversize ladder (blockingMaxBlockSize 2) ----------------------------------------------
  //
  // R1|smith|j holds 7 mentions: OVERSIZE_REKEYED at L0. At L1, R1F|smith|john holds 4 (REKEYED),
  // R1F|smith|jane 2 (EXPANDED, a pair), R1F|smith|jo 1 (SINGLETON). At L2 the John of
  // W7200000004 has no coauthor: NO_FALLBACK_KEY; the Johns of g1 and W7200000001 have coauthor
  // families {kim, park} (2 keys, at a context cap of 2 or more; CONTEXT_KEY_OVERFLOW at 1); the
  // John of g3 has {wu} (exactly at a cap of 1). R1|park|a holds 3 Amys: REKEYED at L0 and L1; at
  // L2 R1C|park|amy|smith holds 3 (OVERSIZE_UNEXPANDED, terminal) and R1C|park|amy|kim 2
  // (EXPANDED). RX|orcid|<X> holds 3 Johns: OVERSIZE_UNEXPANDED (no ladder). W1|preface holds 6
  // works (REKEYED), W1Y|preface|2020 3 (REKEYED), W1YA|preface|2020|smith 3 (UNEXPANDED);
  // W3|smith|2020 3 (REKEYED) and W3T|smith|2020|preface 3 (UNEXPANDED at W3's last level 1).
  val ladderOrcid: String = IdentifierAdversarialSupport.orcid("000000031415926")

  val ladderDblp: Vector[W] = Vector(
    W(
      "conf/advlad/g1",
      "Preface",
      Some(2020),
      Vector(a("John Smith", ladderOrcid), a("Amy Park"), a("Bob Kim")),
      Vector("10.7777/lad1")
    ),
    W("conf/advlad/g2", "Preface", Some(2021), Vector(a("Jane Smith"), a("Amy Park"))),
    W("conf/advlad/g3", "Preface", Some(2020), Vector(a("John Smith", ladderOrcid), a("Cid Wu")))
  )

  val ladderOpenAlex: Vector[W] = Vector(
    W(
      "W7200000001",
      "Preface",
      Some(2020),
      Vector(a("John Smith", ladderOrcid), a("Amy Park"), a("Bob Kim")),
      Vector("10.7777/lad1")
    ),
    W("W7200000002", "Preface", Some(2021), Vector(a("Jane Smith"))),
    W("W7200000003", "Preface", Some(2019), Vector(a("Jo Smith"), a("Dee Ng"))),
    W("W7200000004", "Other Matter", Some(2018), Vector(a("John Smith")))
  )

  // ---- edges: no cross-source block, a within-source-only EXPANDED block, empty levels ---------
  //
  // W1|lonely title and W2|lonely title each hold the two DBLP works only: EXPANDED, no
  // block-input line, one within-source pair each (counted in the outcome's
  // withinSourcePairsNotEmitted, not in J06a's counter, which covers mixed blocks only). No key is
  // shared across sources, so J06a reads no line, J06b withholds nothing, levels 1 and 2 are empty
  // and every subject is NO_CROSS_SOURCE_PARTNER.
  val edgeDblp: Vector[W] = Vector(
    W("conf/advedge/e1", "Lonely Title", Some(2015), Vector(a("Kai Moe"))),
    W("conf/advedge/e2", "Lonely Title", Some(2016), Vector(a("Lu Moe")))
  )

  val edgeOpenAlex: Vector[W] = Vector(
    W("W7300000001", "Unrelated Words", Some(2010), Vector(a("Pat Roe")))
  )

  lazy val edge: Up = upstreams("cand-edge", edgeDblp, edgeOpenAlex)

  /** Shared upstreams, built once per test JVM. Their snapshot labels are fixed, so every ID in the
    * committed expectation files is reproduced by a fresh build.
    */
  lazy val p2: Up = upstreams("cand-p2", p2Dblp, p2OpenAlex)
  lazy val ladder: Up = upstreams("cand-ladder", ladderDblp, ladderOpenAlex)

  /** The P2 runs shared by the specs: committed configurations p2-cap1/2/3 (blockingMaxBlockSize
    * 1000, context cap 100), maxInlineBlockIds 1 so every multi-block pair takes the pointer form.
    * Built once per test JVM; no spec changes them.
    */
  val p2Bounds: CandidateBounds = testBounds.copy(maxInlineBlockIds = 1)
  private def p2Run(cap: Int): CRun =
    runCommitted("cand-p2-cap" + cap, p2.runs, committedConfig(s"p2-cap$cap.conf"), p2Bounds)
  lazy val p2Cap1: CRun = p2Run(1)
  lazy val p2Cap2: CRun = p2Run(2)
  lazy val p2Cap3: CRun = p2Run(3)
}
