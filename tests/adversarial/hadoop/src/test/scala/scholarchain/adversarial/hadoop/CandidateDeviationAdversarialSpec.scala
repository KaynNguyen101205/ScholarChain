package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// hadoop-engineer's stated deviations from 12, 14 and 19 (23, DEVIATIONS), each tested for the
// behavior it states:
//   3  every refusal is decided before the run directory exists, so a refused run has no
//      run-outcome.json (and no directory at all);
//   1  J06b's reducer writes the overflow records, inside J06b's job completion and hash chain; the
//      driver selects the set and writes the hash-checked side input;
//   5  J06a compares later fragments with the first fragment's sides by structural equality of the
//      parsed values, not by a streamed hash: a content difference is MEMBER_SUMMARY_MISMATCH, a
//      byte-only difference (reordered keys) is not;
//   11 maxPairsPerTask is not required to be <= maxPairsTotal; each binds on its own.
// SYNTHETIC. Owner of any failure: hadoop-engineer.
class CandidateDeviationAdversarialSpec extends AnyFunSuite {

  private def go(
      label: String,
      bounds: CandidateBounds = p2Bounds,
      s: CandidateSeams = CandidateSeams.production,
      config: String = "p2-cap2.conf"
  ): CRun =
    runCommitted(label, p2.runs, committedConfig(config), bounds, s)

  private def refusedWithNothing(r: CRun, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(!Files.exists(outcomePath(r)), "no run-outcome.json")
    assert(!Files.exists(r.runDir), "no run directory")
    assertResult(CandidatePipeline.NotStagedState)(r.result.candidateRunCompletion)
    assert(!r.result.candidatePublished)
  }

  // ---- deviation 3 ------------------------------------------------------------------------------

  test("dev 3: INVALID_PARAMETER (a zero run parameter) writes nothing") {
    refusedWithNothing(go("cand-dev-zero", p2Bounds.copy(maxPairsTotal = 0)), "INVALID_PARAMETER")
  }

  test("dev 3: UNSUPPORTED_JVM (specification version 21) writes nothing") {
    refusedWithNothing(
      go("cand-dev-jvm", s = seams(jvm = () => JvmFacts("21.0.1", "21"))),
      "UNSUPPORTED_JVM"
    )
  }

  test("dev 3: UPSTREAM_SET_INVALID (two DBLP roles, no source) writes nothing") {
    val ups = Vector(p2.runs(0), p2.runs(0).copy(runDir = p2.runs(1).runDir), p2.runs(2))
    refusedWithNothing(
      runCommitted("cand-dev-set", ups, committedConfig("p2-cap2.conf"), p2Bounds),
      "UPSTREAM_SET_INVALID"
    )
  }

  test("dev 3: the pre-scan limits (input bytes, records, line bytes) each write nothing") {
    refusedWithNothing(
      go("cand-dev-bytes", p2Bounds.copy(maxInputBytes = 1L)),
      "INPUT_LIMIT_EXCEEDED"
    )
    refusedWithNothing(
      go("cand-dev-records", p2Bounds.copy(maxInputRecords = 1L)),
      "RECORD_LIMIT_EXCEEDED"
    )
    refusedWithNothing(
      go("cand-dev-line", p2Bounds.copy(maxRecordBytes = 16L)),
      "UPSTREAM_LINE_TOO_LARGE"
    )
  }

  test("dev 3: RUN_DIR_OCCUPIED writes no outcome into the occupied directory") {
    val root = freshWorkDir("cand-dev-occupied")
    val config = writeConfig(root, configOf(1000, 2, 100))
    val p = params(root, p2.runs, config, p2Bounds)
    val dir = LocalRunSupervisor.runDirOf(p.runRoot, p.snapshot, p.runId.value)
    Files.createDirectories(dir)
    Files.write(dir.resolve("occupant.txt"), utf8("occupied"))
    val r = CRun(root, p, CandidatePipeline.run(p))
    assertResult(Some("RUN_DIR_OCCUPIED"), r.describe)(r.result.refusal)
    assertResult(Set("occupant.txt"))(entryNames(dir))
  }

  // ---- deviation 1 ------------------------------------------------------------------------------

  test("dev 1: the overflow records are J06b output, listed and hashed in J06b's job completion") {
    val r = requireSucceeded(p2Cap1)
    val out = r.outputDir(CapJob)
    val jc = jsonFile(out.resolve(PublicationLayout.JobCompletionFile))
    val listed = jc("files").arr.map(f => f("path").str -> f("sha256").str).toMap
    val parts = partFiles(out.resolve("overflow"))
    assert(parts.nonEmpty)
    parts.foreach { p =>
      val rel = out.relativize(p).toString
      assertResult(Some(sha(Files.readAllBytes(p))), rel)(listed.get(rel))
    }
    assertResult(5L)(jsonFile(committed(r))("overflow").num.toLong)
    // The driver's side input, outside the output, is hashed in J06b's job completion text.
    val side = r.runDir
      .resolve(CapJob)
      .resolve(CandidatePublicationLayout.SideInputDirName)
      .resolve(CandidatePublicationLayout.OverflowSetFile)
    val sideSha = sha(Files.readAllBytes(side))
    assert(fileText(out.resolve(PublicationLayout.JobCompletionFile)).contains(sideSha))
    assertResult(5)(linesOf(side).size)
  }

  test("dev 1: each overflow record names its mention's own source, as its coverage lines do") {
    val r = p2Cap1
    val coverageSource = publishedCoverage(r)
      .filter(_("subjectKind").str == "MENTION")
      .map(c => c("subjectId").str -> c("provenance")("sources")(0))
      .toMap
    publishedOverflow(r).foreach { o =>
      assertResult(coverageSource(o("subjectId").str))(o("source"))
      assertResult(ujson.Arr(o("source")))(o("provenance")("sources"))
    }
  }

  // ---- deviation 5 ------------------------------------------------------------------------------

  private def onJoin(cls: Class[?], family: String): CandidateSeams =
    seams(customize =
      (j, job) =>
        if (j == JoinJob) {
          replaceMapper(job, classOf[PairMapper], cls)
          job.getConfiguration.set("adv.family", family)
        }
    )

  test("dev 5: fragments of one pair whose sides differ in content are MEMBER_SUMMARY_MISMATCH") {
    // (dL1, oL1) is formed by R1|lee|a and by RW|doi|lee|a|10.7777/p2x1; its RW fragments carry
    // sides whose year is one less.
    val r = go("cand-dev-fragment", s = onJoin(classOf[AdvSideAlteringPairMapper], "RW"))
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some("MEMBER_SUMMARY_MISMATCH"), r.describe)(r.result.failureReason)
    assert(!r.result.candidatePublished && openCandidate(r).isLeft)
  }

  test("dev 5: a byte-only difference (reordered side keys) never changes a published candidate") {
    // 23 deviation 5 says "structural equality of the parsed values" and does not say whether an
    // object's key order is part of the parsed value. Either reading is safe if the run fails
    // closed or publishes exactly the unmodified run's candidates; anything else is a defect. The
    // branch taken is recorded as a measurement.
    val r = go(
      "cand-dev-reorder",
      s = onJoin(classOf[AdvSideReorderingPairMapper], "RW"),
      config = "p2-cap3.conf"
    )
    def view(x: CRun) =
      publishedCandidates(x)
        .map(c => ujson.write(ujson.Obj.from(c.obj.filter(_._1 != "provenance"))))
        .sorted
    if (r.outcome == RunOutcome.Succeeded) assertResult(view(p2Cap3))(view(r))
    else {
      assertResult(Some("MEMBER_SUMMARY_MISMATCH"), r.describe)(r.result.failureReason)
      assert(!r.result.candidatePublished && openCandidate(r).isLeft)
    }
    measure("candidate dev 5 reordered side keys: " + r.outcome.wire + " " + r.result.failureReason)
  }

  // ---- deviation 11 -----------------------------------------------------------------------------

  test("dev 11: maxPairsPerTask above maxPairsTotal is accepted, and the run succeeds") {
    val r =
      go("cand-dev-pertask-above", p2Bounds.copy(maxPairsTotal = 13L, maxPairsPerTask = 10000L))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
  }

  test("dev 11: maxPairsTotal binds before J06a: 12 of the 13 pairs is BOUND_EXCEEDED") {
    // Sum over block-input blocks of |D|*|O|: R1|lee|a 6, R1|chu|b 1, the two RW doi blocks 2,
    // W1, W2, W3 and WX 4: 13 (also the expectation's pairArithmetic.pairsTotal).
    val r = go("cand-dev-total", p2Bounds.copy(maxPairsTotal = 12L))
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult(Some("MAX_PAIRS_TOTAL"))(r.result.boundKind)
    assert(!r.result.jobs.exists(_.job == JoinJob), r.result.jobs.map(_.job))
    assert(!Files.exists(committed(r)))
  }

  test("dev 11: maxPairsPerTask binds on its own inside J06a, below maxPairsTotal") {
    val r = go("cand-dev-pertask", p2Bounds.copy(maxPairsPerTask = 1L))
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult(Some("MAX_PAIRS_PER_TASK"))(r.result.boundKind)
    assert(!r.result.candidatePublished && !Files.exists(committed(r)))
  }
}
