package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._

/** Work order 5A-DE-I3c (record 391, finding 1): the resolution computation is near-linear in
  * decisions, mentions and researchers. The bucketing of MENTION_MENTION decisions by component and
  * the ORCID value index are checked against the quadratic formulas they replace, the large sorts
  * against UnsignedUtf8, and a SYNTHETIC world of 50,000 two-member components is computed within a
  * time budget. Finding 2: a repeated `mentionId` stops the computation. Shared test source for
  * core and core212.
  */
class ResolutionScaleSpec extends AnyFunSuite {
  import ResolutionWorld._

  // ---- the replaced formulas, kept here as the reference -----------------------------------------

  /** Record 391's `mmBetween`: `mm` filtered to the decisions with both endpoints in `members`. */
  private def mmBetween(
      mm: Vector[EffectiveDecision],
      members: Vector[String]
  ): Vector[EffectiveDecision] = {
    val set = members.toSet
    mm.filter(e => set.contains(e.leftId) && set.contains(e.rightId))
  }

  /** Record 391's ORCID split selection: values held by two or more researchers, with their
    * indexes.
    */
  private def splitsByScan(orcids: Vector[(Int, Vector[String])]): Vector[(String, Vector[Int])] =
    UnsignedUtf8
      .sorted(orcids.flatMap(_._2).distinct)
      .filter(v => orcids.count(_._2.contains(v)) >= 2)
      .map(v => v -> orcids.filter(_._2.contains(v)).map(_._1))

  /** A deterministic generator (a 64-bit LCG), so the worlds below never depend on a seed source.
    */
  private final class Lcg(private var s: Long) {
    def next(n: Int): Int = {
      s = s * 6364136223846793005L + 1442695040888963407L
      (((s >>> 33) & 0x7fffffffL) % n.toLong).toInt
    }
  }

  private def effective(l: String, r: String, outcome: MatchOutcome, i: Int): EffectiveDecision =
    EffectiveDecision(
      DecisionSubjectKind.MentionMention,
      l,
      r,
      outcome,
      Vector(ok(MatchDecisionV2Id.parse("md2:" + hex32("scale" + i)))),
      disagreeing = false,
      records = 1
    )

  test("bucketing by component equals the per-component filter, decision order kept") {
    val outcomes =
      Vector(
        MatchOutcome.Accepted,
        MatchOutcome.Rejected,
        MatchOutcome.Conflict,
        MatchOutcome.Unresolved
      )
    for (seed <- 1 to 25) {
      val g = new Lcg(seed.toLong)
      val ids = (0 until 60).map(i => "m" + "%03d".format(i)).toVector
      // Endpoints outside every component ("x...") and self-pairs are included on purpose.
      val pool = ids ++ Vector("x001", "x002")
      val mm = (0 until 150).toVector.map { i =>
        effective(pool(g.next(pool.size)), pool(g.next(pool.size)), outcomes(g.next(4)), i)
      }
      val edges = mm.filter(_.outcome == MatchOutcome.Accepted).map(e => (e.leftId, e.rightId))
      val multi = ResolutionModel.components(ids, edges).filter(_.size >= 2)
      val compOf = multi.zipWithIndex.flatMap { case (ms, i) => ms.map(_ -> i) }.toMap
      val buckets = ResolutionModel.innerDecisions(compOf, mm)
      multi.zipWithIndex.foreach { case (members, ci) =>
        assert(buckets.getOrElse(ci, Vector.empty) == mmBetween(mm, members), "seed " + seed)
      }
      assert(buckets.keySet.forall(k => k >= 0 && k < multi.size), "seed " + seed)
    }
  }

  test("the ORCID value index gives the same split values and researcher indexes as the scan") {
    for (seed <- 1 to 25) {
      val g = new Lcg(1000L + seed)
      val orcids = (0 until 80).toVector.map { i =>
        val vs = (0 until g.next(4)).map(_ => "0000-0002-0000-" + "%04d".format(g.next(40)))
        i -> UnsignedUtf8.sorted(vs.toVector.distinct)
      }
      val byValue = ResolutionModel.researchersByValue(orcids)
      val viaIndex =
        UnsignedUtf8.sorted(byValue.filter(_._2.size >= 2).keys.toVector).map(v => v -> byValue(v))
      assert(viaIndex == splitsByScan(orcids), "seed " + seed)
    }
  }

  test("the encode-once sort gives the UnsignedUtf8 order, for one key and for three") {
    // U+FF5E sorts before U+1F600 in UTF-8 and after it in UTF-16: String.compareTo would differ.
    val alphabet = Vector("a", "b", "Z", "0", "é", "～", "😀", "~")
    for (seed <- 1 to 25) {
      val g = new Lcg(2000L + seed)
      def word(): String = (0 until g.next(5)).map(_ => alphabet(g.next(alphabet.size))).mkString
      val words = (0 until 300).toVector.map(_ => word())
      assert(ResolutionModel.sortedByUtf8(words)(w => Vector(w)) == UnsignedUtf8.sorted(words))
      val triples = (0 until 300).toVector.map(_ => (word(), word(), word()))
      val tupleOrder =
        Ordering.Tuple3(UnsignedUtf8.ordering, UnsignedUtf8.ordering, UnsignedUtf8.ordering)
      assert(
        ResolutionModel.sortedByUtf8(triples)(t => Vector(t._1, t._2, t._3)) ==
          triples.sorted(tupleOrder),
        "seed " + seed
      )
    }
    assert(UnsignedUtf8.sorted(Vector("～", "😀")) == Vector("～", "😀"))
    assert(
      ResolutionModel.sortedByUtf8(Vector("😀", "～"))(w => Vector(w)) ==
        Vector("～", "😀")
    )
    assert(ResolutionModel.sortedByUtf8(Vector.empty[String])(w => Vector(w)).isEmpty)
    assert(ResolutionModel.sortedByUtf8(Vector("only"))(w => Vector(w)) == Vector("only"))
  }

  // ---- the scale world ---------------------------------------------------------------------------

  private def provenance(source: SourceType, snapshot: String, key: String, label: String) =
    ok(
      Provenance.create(
        "synthetic.upstream",
        Vector(ok(SourceRef.create(source, snapshot, key))),
        None,
        runId("5a0d01"),
        Some(label),
        None,
        None,
        None
      )
    )

  private val Name = "Pat Example"
  private val Folded = ok(TextNormalization.folded(Name))

  private def scaleMention(source: SourceType, key: String, prov: Provenance): AuthorMention = {
    val wid = ok(StableIds.workId(source, key))
    ok(
      AuthorMention.create(
        ok(StableIds.mentionId(wid, 0, Name)),
        wid,
        0,
        Name,
        Folded,
        None,
        Vector.empty,
        Vector.empty,
        prov
      )
    )
  }

  // Shared members keep the world small: the computation reads none of them.
  private val SharedCandidate = candId("scale", "world")
  private val SharedDigest = "0" * 64
  private val SharedRules = Vector("synthetic-rule")
  private val SharedDecisionProvenance = ExactSamples.exactProv(dblpSource())

  private def leanDecision(a: String, b: String, outcome: MatchOutcome): MatchDecisionV2 = {
    val (l, r) = ok(PairOrder.canonicalize(a, b))
    ok(
      MatchDecisionV2.pair(
        DecisionSubjectKind.MentionMention,
        l,
        r,
        outcome,
        MatchPath.Probabilistic,
        SharedCandidate,
        DecisionPolicy,
        SnapDblp,
        SnapOa,
        SharedDigest,
        SharedRules,
        DecisionScoring.empty,
        SharedDecisionProvenance
      )
    )
  }

  private def orcidValue(k: Int): String = "0000-0002-%04d-%04d".format(k / 10000, k % 10000)

  /** Pairs 2j, 2j + 1 below this index share one ORCID value: 500 split values. */
  private val SharedBelow = 1000

  /** N components {d_k, o_k} joined by one ACCEPTED record each; o_k carries its own OpenAlex
    * author value (so every component is minted); d_k carries an ORCID value, shared by the pairs
    * below `SharedBelow`; REJECTED records join d_k and o_(k+1) across components for k below
    * `SharedBelow` (they are inner to no component, so nothing is blocked).
    */
  private def scaleRuns(n: Int): (ResolutionRules.BoundRuns, Vector[String], Vector[String]) = {
    val provD = provenance(SourceType.Dblp, SnapDblp, "conf/syn/Scale", "dblp-slice-v1")
    val provO = provenance(SourceType.OpenAlex, SnapOa, "W7000000000", "openalex-slice-v1")
    val dms = (0 until n).toVector.map(k => scaleMention(SourceType.Dblp, "conf/syn/S" + k, provD))
    val oms = (0 until n).toVector.map(k =>
      scaleMention(SourceType.OpenAlex, "W7" + "%09d".format(k), provO)
    )
    val ds = dms.map(_.mentionId.value)
    val os = oms.map(_.mentionId.value)
    val accepted = (0 until n).toVector.map(k => leanDecision(ds(k), os(k), MatchOutcome.Accepted))
    val crossing =
      (0 until SharedBelow).toVector.map(k => leanDecision(ds(k), os(k + 1), MatchOutcome.Rejected))
    val records = accepted ++ crossing
    val observations = (0 until n).toVector.flatMap { k =>
      Vector(
        obs(os(k), IdentifierNamespace.OpenAlexAuthor, "A" + (8000000000L + k)),
        obs(ds(k), IdentifierNamespace.Orcid, orcidValue(if (k < SharedBelow) k / 2 else k))
      )
    }
    val base = ResolutionRules.boundRuns(Spec().pass).get
    val runs = base.copy(
      decisionLines = ClassifiedDecisionLines(records, 0L),
      candidate = base.candidate.copy(candidates = Vector.empty),
      identifier = base.identifier.copy(observations = DecodedLines(observations, 0L)),
      dblp = base.dblp.copy(
        mentions = DecodedLines(dms, 0L),
        works = DecodedLines(Vector.empty, 0L)
      ),
      openalex = base.openalex.copy(
        mentions = DecodedLines(oms, 0L),
        works = DecodedLines(Vector.empty, 0L)
      )
    )
    (runs, ds, os)
  }

  /** Components in the scale world. The core tests run inside the sbt JVM, both variants at once
    * and beside every other suite, so the world is sized to stay small in that shared heap (about
    * 120 MB live with its model).
    */
  private val ScaleComponents = 50000

  /** The budget is CPU time of the computing thread, not wall-clock time: inside a full `sbt check`
    * every suite shares the JVM and its heap, and wall-clock time there was observed at 25 times
    * the time alone (record of order 392), whatever the world's size. Thread CPU time does not
    * count waiting for a contended processor. About 5 s alone; the replaced formulas take about 5 x
    * 10^9 closure steps on this world (2.5 x 10^9 each for the per-component filter and the
    * per-value ORCID count): minutes of CPU, far above the budget. Wall-clock time is the fallback
    * only on a JVM that does not measure thread CPU time.
    */
  private val ComputeBudgetMillis = 30000L

  test("50,000 two-member components compute within the CPU-time budget, every one minted") {
    val n = ScaleComponents
    val (runs, ds, os) = scaleRuns(n)
    val context = Spec().context
    val threads = java.lang.management.ManagementFactory.getThreadMXBean
    val cpu = threads.isCurrentThreadCpuTimeSupported && threads.isThreadCpuTimeEnabled
    def clock(): Long = if (cpu) threads.getCurrentThreadCpuTime else System.nanoTime()
    val wallStarted = System.nanoTime()
    val started = clock()
    val m = ResolutionModel.compute(runs, context)
    val millis = (clock() - started) / 1000000L
    val wallMillis = (System.nanoTime() - wallStarted) / 1000000L
    info(
      "compute over " + n + " components: " + millis + " ms " +
        (if (cpu) "thread CPU" else "wall clock (no thread CPU time)") + ", " + wallMillis +
        " ms wall clock"
    )
    assert(millis < ComputeBudgetMillis, "compute took " + millis + " ms")

    assert(m.components.size == n && m.components.forall(_.status == ComponentStatus.Minted))
    assert(m.components.forall(c => c.members.size == 2 && c.fired.isEmpty))
    assert(m.researchers.size == n && m.mentions.size == 2 * n)
    assert(m.mentions.forall(_.mentionClass == MentionClass.Mapped))
    assert(m.componentsWithSingleAssertedOrcid == n.toLong)
    // Each component's edge IDs are exactly its own ACCEPTED record (no crossing record is inner).
    assert(m.components.forall(_.edgeDecisionIds.size == 1))
    assert(m.effective.size == n + SharedBelow)

    assert(m.orcidSplits.size == SharedBelow / 2)
    assert(m.orcidSplits.map(_.value) == UnsignedUtf8.sorted(m.orcidSplits.map(_.value)))
    m.orcidSplits.foreach { s =>
      val j = (0 until SharedBelow / 2).find(i => orcidValue(i) == s.value).get
      assert(s.researcherIndexes.size == 2 && s.researcherIndexes == s.researcherIndexes.sorted)
      val members = s.researcherIndexes.flatMap(i => m.researchers(i).members).toSet
      assert(members == Set(ds(2 * j), os(2 * j), ds(2 * j + 1), os(2 * j + 1)))
      assert(s.observationIds.size == 2)
    }
  }

  // ---- finding 2: the precondition guard ---------------------------------------------------------

  test("a repeated mentionId (X-7 listed) stops the computation instead of keeping one line") {
    val s = Spec()
    val pass = s.pass
    val dblp = pass.dblpExtract.get
    val repeated = pass.copy(dblpExtract =
      Some(
        dblp.copy(mentions = DecodedLines(dblp.mentions.decoded :+ dblp.mentions.decoded.head, 0L))
      )
    )
    val r = ResolutionRules.evaluate(repeated)
    assert(r.state == BindingState.S4 && r.listing == Vector("X-7"))
    val runs = ResolutionRules.boundRuns(repeated).get
    val e = intercept[IllegalStateException](ResolutionModel.compute(runs, s.context))
    assert(e.getMessage.contains("repeat a mentionId"))
    // Without the repeat the same runs compute.
    assert(
      ResolutionModel.compute(ResolutionRules.boundRuns(pass).get, s.context).mentions.size == 7
    )
  }
}
