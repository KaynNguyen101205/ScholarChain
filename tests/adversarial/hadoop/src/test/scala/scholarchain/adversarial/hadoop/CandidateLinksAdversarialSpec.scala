package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// 14 A-1 and A-14: J06b publishes a candidate's links only with the candidate; every pointer-form
// candidate has exactly blockCount links whose digest equals blockDigest; a link with no
// pointer-form candidate before it (an absent candidateId, or an inline-form candidate) is
// INTEGRITY LINK_MISMATCH (JOBS.md J06b). Each fault is placed through the customize seam by
// replacing J06b's link mapper; nothing sleeps. 14 A-6 and A-12/A-18: a candidate line above
// maxCandidateLineBytes, or a staged link line above maxLinkLineBytes, is BOUND_EXCEEDED, never a
// shortened line; a line exactly at the limit passes.
//
// Fixture: P2 with a cap of 3 (nothing withheld) and maxInlineBlockIds 1, so the (dL1, oL1),
// (dChu, oChu) and work pairs take the pointer form with 2, 2 and 4 links. SYNTHETIC.
// Owner of any failure: hadoop-engineer.
class CandidateLinksAdversarialSpec extends AnyFunSuite {

  private def withLinkMapper(to: Class[?], extra: Job => Unit = _ => ()): CandidateSeams =
    seams(customize =
      (name, job) =>
        if (name == CapJob) {
          replaceMapper(job, classOf[CapLinkMapper], to)
          extra(job)
        }
    )

  private def faulted(label: String, s: CandidateSeams): CRun =
    runCommitted(label, p2.runs, committedConfig("p2-cap3.conf"), p2Bounds, s)

  private def failedIntegrity(r: CRun, reason: String): Unit = {
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some(reason), r.describe)(r.result.failureReason)
    assert(!r.result.candidatePublished)
    assert(!Files.exists(committed(r)), "no completion is committed")
    assert(openCandidate(r).isLeft)
  }

  test("control: the unfaulted run has 3 pointer-form candidates and 8 published links") {
    val r = requireSucceeded(p2Cap3)
    val pointer = publishedCandidates(r).filter(_("blockIds").arr.isEmpty)
    assertResult(3)(pointer.size)
    assertResult(8L)(pointer.map(_("blockCount").num.toLong).sum)
    assertResult(8)(publishedLinks(r).size)
    // Each pointer-form candidate's links recompute its blockDigest (README 4E framing, here).
    pointer.foreach { c =>
      val ids = publishedLinks(r)
        .filter(_("candidateId").str == c("candidateId").str)
        .map(_("blockId").str)
        .sorted
      assertResult(c("blockCount").num.toLong)(ids.size.toLong)
      val pre = (Vector(CandidateDigest.CandidateBlocksTag, "v1") ++ ids).map { s =>
        val b = s.getBytes(StandardCharsets.UTF_8); s"${b.length}:$s,"
      }.mkString
      assertResult(c("blockDigest").str)(sha(pre.getBytes(StandardCharsets.UTF_8)))
    }
  }

  test("A-14: a link count below blockCount (one link dropped) is FAILED LINK_MISMATCH") {
    failedIntegrity(
      faulted("cand-link-drop", withLinkMapper(classOf[AdvDroppingLinkMapper])),
      "LINK_MISMATCH"
    )
  }

  test("A-14: a link count above blockCount (every link sent twice) is FAILED, typed INTEGRITY") {
    val r = faulted("cand-link-dup", withLinkMapper(classOf[AdvDuplicatingLinkMapper]))
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assert(
      r.result.failureReason.exists(w => CandidateIntegrityReason.values.exists(_.wire == w)),
      r.describe
    )
    assert(!r.result.candidatePublished && openCandidate(r).isLeft)
  }

  test(
    "A-14: a link digest that is not blockDigest (each blockId replaced) is FAILED LINK_MISMATCH"
  ) {
    failedIntegrity(
      faulted("cand-link-digest", withLinkMapper(classOf[AdvRekeyedLinkMapper])),
      "LINK_MISMATCH"
    )
  }

  test("A-14: an orphan link whose candidateId names no candidate is FAILED LINK_MISMATCH") {
    failedIntegrity(
      faulted("cand-link-orphan", withLinkMapper(classOf[AdvOrphanLinkMapper])),
      "LINK_MISMATCH"
    )
  }

  test("A-14: an orphan link that names an inline-form candidate is FAILED LINK_MISMATCH") {
    // From the unfaulted run: a pointer-form candidate and an inline-form candidate with the same
    // left subject, so the renamed links still reach that subject's reducer scope.
    val staged = stagedCandidates(p2Cap3)
    val targets = staged.filter(_("blockIds").arr.isEmpty).flatMap { p =>
      staged
        .find(c => c("blockIds").arr.nonEmpty && c("leftId").str == p("leftId").str)
        .map(c => p("leftId").str -> c("candidateId").str)
    }
    assert(targets.nonEmpty, "the fixture has a left subject with both forms")
    val r = faulted(
      "cand-link-inline",
      withLinkMapper(
        classOf[AdvInlineTargetLinkMapper],
        job =>
          targets.foreach { case (left, id) =>
            job.getConfiguration.set("adv.inline.target." + left, id)
          }
      )
    )
    failedIntegrity(r, "LINK_MISMATCH")
  }

  // ---- 14 A-6 and A-12/A-18 ------------------------------------------------------------------

  private def longest(lines: Vector[String]): Long =
    lines.map(_.getBytes(StandardCharsets.UTF_8).length.toLong).max

  test("A-6: a candidate line exactly at maxCandidateLineBytes passes; one byte less fails") {
    val l = longest(physical(p2Cap3, JoinJob, CandidateJoinOutputs.CandidatesStaged.directory))
    measure(s"candidate longest staged candidate line $l bytes (without its LF)")
    assertResult(l, "the outcome reports the longest candidate line")(
      p2Cap3.result.maxCandidateLineBytes
    )
    val at = runCommitted(
      "cand-line-at",
      p2.runs,
      committedConfig("p2-cap3.conf"),
      p2Bounds.copy(maxCandidateLineBytes = l)
    )
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val below = runCommitted(
      "cand-line-below",
      p2.runs,
      committedConfig("p2-cap3.conf"),
      p2Bounds.copy(maxCandidateLineBytes = l - 1)
    )
    assertResult(RunOutcome.BoundExceeded, below.describe)(below.outcome)
    assertResult(Some("CANDIDATE_LINE_TOO_LARGE"))(below.result.boundKind)
    assert(!below.result.candidatePublished && !Files.exists(committed(below)))
    // Never a shortened line: nothing of the failed J06a is published or staged for J06b.
    assert(!below.result.jobs.exists(_.job == CapJob))
  }

  test("A-12/A-18: a staged link line exactly at maxLinkLineBytes passes; one byte less fails") {
    val l = longest(physical(p2Cap3, JoinJob, CandidateJoinOutputs.LinksStaged.directory))
    measure(s"candidate longest staged link line $l bytes (without its LF)")
    val at = runCommitted(
      "cand-link-line-at",
      p2.runs,
      committedConfig("p2-cap3.conf"),
      p2Bounds.copy(maxLinkLineBytes = l)
    )
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val below = runCommitted(
      "cand-link-line-below",
      p2.runs,
      committedConfig("p2-cap3.conf"),
      p2Bounds.copy(maxLinkLineBytes = l - 1)
    )
    assertResult(RunOutcome.BoundExceeded, below.describe)(below.outcome)
    assertResult(Some("LINK_LINE_TOO_LARGE"))(below.result.boundKind)
    assert(!below.result.candidatePublished && !Files.exists(committed(below)))
  }
}
