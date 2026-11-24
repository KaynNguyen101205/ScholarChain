package scholarchain.spark.adversarial.g4

import java.nio.file.{Path => JPath}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.adversarial.spark.collab.{Te1, Te1Json}
import scholarchain.domain.WireValue
import scholarchain.domain.WireValue._
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok}

import Te1Json._

/** TE-G4-1 (phase-06 integration-02, orchestrator record 05) item 5: manifest revision
  * `collab-graph-run-manifest-v3-g4` is written only for a G4 run; v0, v1 and v2 still verify under
  * their unchanged rules; a tampered G4 block is refused by `CollabOutputs.readVerified`; the
  * writer refuses a G4 result without its policy record.
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only. Public API only. Revision names,
  * keys and refusal codes are written out here. SYNTHETIC FIXTURE EVIDENCE ONLY. The implementer's
  * report (record 03) was not read before these tests were written.
  */
class TeG4ManifestSpec extends AnyFunSuite with LocalSparkSuite {
  import TeG4._

  private val Works: Vector[Te1.Work] = Vector(
    Te1.work("mf/w1", 2020, "A", "B", "?U1"),
    Te1.work("mf/w2", 2020, "C", "D")
  )
  private val Win = Vector(TimeWindowSpec(2020, 2020))

  private lazy val base: JPath = freshDir("manifest")
  private var counter = 0
  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }
  private def cfg(policy: Option[String], authorize: Boolean = false) =
    config(Te1.runId(0x64f00000L + counter.toLong), next("cp").toString, Win, policy, authorize)

  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "RIGHT")
  private def verified(dir: JPath): String = code(
    CollabOutputs.readVerified(spark, hadoopPath(dir))
  )

  private def publish(r: CollabResult): JPath =
    try write(spark, r, next("out"))
    finally r.release()

  private lazy val input = inputOf(spark, Works)
  private lazy val j11 = writeJ11(next("j11"), Works)

  /** G4 with the projected J11 mapping (v3-g4 carrying the v2 projection block). */
  private lazy val g4Projected: JPath = {
    val s = openJ11(spark, j11, input)
    try publish(ok(CollabGraph.build(spark, input, s, cfg(Some(G4)))))
    finally s.release()
  }

  /** G4 with the fixture mapping (v3-g4 without a projection block). */
  private lazy val g4Fixture: JPath =
    publish(ok(CollabGraph.build(spark, input, fixtureMapping(Works), cfg(Some(G4)))))

  /** FX, fixture mapping: v1. */
  private lazy val fxV1: JPath =
    publish(ok(CollabGraph.build(spark, input, fixtureMapping(Works), cfg(None))))

  /** FX narrow real-input test, projected J11 mapping, explicit authorization: v2. */
  private lazy val fxV2: JPath = {
    val s = openJ11(spark, j11, input)
    try publish(ok(CollabGraph.build(spark, input, s, cfg(None, authorize = true))))
    finally s.release()
  }

  private def copy(dir: JPath, name: String): JPath = copyTree(dir, next(name).resolve("run"))

  private def tamper(dir: JPath, name: String)(f: WireValue => WireValue): JPath = {
    val c = copy(dir, name)
    rewriteManifest(c)(f)
    c
  }

  private def set(path: String*)(v: WireValue)(m: WireValue): WireValue =
    edit(m, path.toList, Some(v))
  private def drop(path: String*)(m: WireValue): WireValue = edit(m, path.toList, None)

  test(
    "F-01 v3-g4 is written for G4 only, with the policy block, lineage and counts; it verifies"
  ) {
    Vector(g4Projected -> true, g4Fixture -> false).foreach { case (dir, projected) =>
      val m = manifestOf(dir)
      assertResult(V3G4)((m / "schemaVersion").str)
      assertResult("RIGHT")(verified(dir))
      val b = m / BlockKey
      assertResult(G4)((b / "policy").str)
      assertResult(G4)((m / "scope" / "incompleteWorkRule").str)
      assertResult(false)((b / "workScope" / "workLinkV1Applied").bool)
      assertResult(false)((b / "workScope" / "crossSourceWorkDeduplication").bool)
      assert((b / "workScope" / "limitation").str.contains("G3"), "the G3 limitation is recorded")
      assert((b / "policyStatus").str.contains("NOT a shared contract"), (b / "policyStatus").str)
      assertResult(EvidenceTable)((b / "evidence" / "table").str)
      assertResult(EvidenceVersion)((b / "evidence" / "version").str)
      val lin = b / "evidence" / "lineage"
      assertResult((m / "graphRunId").str)((lin / "graphRunId").str)
      assertResult(ExportRun)((lin / "exportRunId").str)
      assertResult(DblpRun)((lin / "dblpExtractRunId").str)
      assertResult(projected, "projection block")(m / "inputs" / "mapping" has "projection")
      if (projected) {
        assertResult(J11Run)((lin / "resolutionRunId").str)
        assertResult(J11Snap)((lin / "resolutionSnapshot").str)
        assertResult(ProjectionRule)((lin / "projectionRule").str)
      } else assertResult(WNull)(lin / "resolutionSnapshot")
      val c = (b / "counts").fields.map { case (k, v) => k -> new Nav(v).long }.toMap
      assertResult((4L, 2L, 2L, 1L, 1L))(
        (
          c("mentionPairCandidates"),
          c("pairsKept"),
          c("pairsExcludedUnresolvedEndpoint"),
          c("worksIncomplete"),
          c("worksComplete")
        )
      )
      assert((b / "reconciliation").items.forall(x => (x / "passed").bool))
      val tables = (m / "outputs").items.map(x => (x / "table").str).toSet
      assert(tables.contains(EvidenceTable) && tables.contains(CandidateTable), tables)
    }
  }

  test("F-02 FX runs keep their revisions (v1, v2) with no policy block and still verify") {
    Vector(fxV1 -> V1, fxV2 -> V2).foreach { case (dir, rev) =>
      val m = manifestOf(dir)
      assertResult(rev)((m / "schemaVersion").str)
      assert(!(m has BlockKey), rev)
      assertResult(FX)((m / "scope" / "incompleteWorkRule").str)
      val tables = (m / "outputs").items.map(x => (x / "table").str).toSet
      assert(!tables.contains(EvidenceTable) && !tables.contains(CandidateTable), tables)
      assertResult("RIGHT", rev)(verified(dir))
    }
    // A v1 manifest relabelled v0 is still read under the original v0 rules.
    val v0 = tamper(fxV1, "v0")(set("schemaVersion")(WString(V0)))
    assertResult("RIGHT")(verified(v0))
  }

  test("F-03 the policy block is refused under any revision other than v3-g4") {
    val block = manifestOf(g4Fixture) / BlockKey
    Vector(
      "v3-g4 relabelled v2" -> tamper(g4Projected, "as-v2")(set("schemaVersion")(WString(V2))),
      "v3-g4 relabelled v1" -> tamper(g4Fixture, "as-v1")(set("schemaVersion")(WString(V1))),
      "v3-g4 relabelled v0" -> tamper(g4Fixture, "as-v0")(set("schemaVersion")(WString(V0))),
      "bare v3" -> tamper(g4Fixture, "as-v3")(
        set("schemaVersion")(WString("collab-graph-run-manifest-v3"))
      ),
      "no schemaVersion" -> tamper(g4Fixture, "no-rev")(drop("schemaVersion")),
      "v1 given a block" -> tamper(fxV1, "v1-block")(set(BlockKey)(block)),
      "v2 given a block" -> tamper(fxV2, "v2-block")(set(BlockKey)(block))
    ).foreach { case (name, dir) => assertResult(Malformed, name)(verified(dir)) }
  }

  test("F-04 a tampered v3-g4 block is refused by readVerified") {
    def n(x: Long): WireValue = WNumber(x.toString)
    val m0 = manifestOf(g4Projected)
    val kept = (m0 / BlockKey / "counts" / "pairsKept").long
    val cases: Vector[(String, WireValue => WireValue)] = Vector(
      "block removed" -> drop(BlockKey),
      "policy FX" -> set(BlockKey, "policy")(WString(FX)),
      "policy unknown" -> set(BlockKey, "policy")(WString("G4-RESOLVED-PAIRS-v1")),
      "scope rule FX" -> set("scope", "incompleteWorkRule")(WString(FX)),
      "work-link claimed" -> set(BlockKey, "workScope", "workLinkV1Applied")(WBool(true)),
      "cross-source dedup claimed" -> set(BlockKey, "workScope", "crossSourceWorkDeduplication")(
        WBool(true)
      ),
      "counts do not reconcile" -> set(BlockKey, "counts", "pairsKept")(n(kept + 1L)),
      "a count missing" -> drop(BlockKey, "counts", "workContributions"),
      "a count negative" -> set(BlockKey, "counts", "pairsKept")(WNumber("-1")),
      "a count is text" -> set(BlockKey, "counts", "pairsKept")(WString("1")),
      "reconciliation failed" -> set(BlockKey, "reconciliation")(
        WArray(Vector(WObject(Vector("check" -> WString("x"), "passed" -> WBool(false)))))
      ),
      "reconciliation empty" -> set(BlockKey, "reconciliation")(WArray(Vector.empty)),
      "evidence table renamed" -> set(BlockKey, "evidence", "table")(WString("edge-evidence-x")),
      "evidence version" -> set(BlockKey, "evidence", "version")(WString("edge-evidence-v1")),
      "lineage graph run" -> set(BlockKey, "evidence", "lineage", "graphRunId")(
        WString(Te1.runId(0x1L))
      ),
      "lineage export run" -> set(BlockKey, "evidence", "lineage", "exportRunId")(WString(J11Run)),
      "lineage export sha" -> set(BlockKey, "evidence", "lineage", "exportManifestSha256")(WNull),
      "lineage DBLP run" -> set(BlockKey, "evidence", "lineage", "dblpExtractRunId")(
        WString(ExportRun)
      ),
      "lineage DBLP snapshot" -> set(BlockKey, "evidence", "lineage", "dblpExtractSnapshot")(
        WString(J11Snap)
      ),
      "lineage J11 run" -> set(BlockKey, "evidence", "lineage", "resolutionRunId")(
        WString(DblpRun)
      ),
      "lineage policy" -> set(BlockKey, "evidence", "lineage", "resolutionPolicySha256")(WNull),
      "lineage projection rule" -> set(BlockKey, "evidence", "lineage", "projectionRule")(WNull),
      "lineage missing" -> drop(BlockKey, "evidence", "lineage")
    )
    cases.foreach { case (name, f) =>
      assertResult(Malformed, name)(verified(tamper(g4Projected, "t")(f)))
    }
  }

  test("F-05 the writer refuses a G4 result without its policy record (POLICY_RECORD_INVALID)") {
    val r = ok(CollabGraph.build(spark, input, fixtureMapping(Works), cfg(Some(G4))))
    try {
      def variant(lineage: Option[EvidenceLineage], tables: Vector[OutputTable] = r.tables) =
        new CollabResult(
          r.config,
          r.input,
          r.mapping,
          r.evidenceClass,
          tables,
          r.counts,
          r.invariants,
          r.algorithms,
          r.shuffleEvidence,
          r.inputPartitions,
          Vector.empty,
          r.policy,
          lineage
        )
      def written(x: CollabResult): String =
        code(CollabOutputs.write(spark, x, hadoopPath(next("refused")), Vector.empty))
      assertResult(PolicyRecordInvalid, "no lineage")(written(variant(None)))
      assertResult(PolicyRecordInvalid, "lineage of another graph run")(
        written(variant(r.lineage.map(_.copy(graphRunId = Te1.runId(0x2L)))))
      )
      assertResult(PolicyRecordInvalid, "no edge-evidence table")(
        written(variant(r.lineage, r.tables.filterNot(_.name == EvidenceTable)))
      )
      assertResult(PolicyRecordInvalid, "no candidate table")(
        written(variant(r.lineage, r.tables.filterNot(_.name == CandidateTable)))
      )
    } finally r.release()
  }
}
