package scholarchain.hadoop

import java.nio.file.Path

import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingPolicy, CandidateFeatures}
import scholarchain.domain.{
  CandidateSide,
  CandidateSideIdentifier,
  ExactConflictId,
  Provenance,
  RunId,
  SourceRef,
  SourceType,
  ValidationError,
  WorkRecord
}

import CandidateTestSupport.*

/** SYNTHETIC fault: binds every DBLP mention side to an OpenAlex SourceRef. Core accepts such a
  * side (a mention ID cannot be bound to its source without the work, 17 risk), so only the
  * producer's binding check can stop it.
  */
class MisboundSubjectReducer extends SubjectReducer {
  override protected def mentionSide(
      work: WorkRecord,
      position: Int,
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    super.mentionSide(work, position, identifiers, conflictIds, runId).flatMap { side =>
      if (side.source.sourceType != SourceType.Dblp) Right(side)
      else
        for {
          other <- SourceRef.create(SourceType.OpenAlex, side.source.snapshot, "W999")
          prov <- Provenance.create(
            CandidateJobNames.Subjects,
            Vector(other),
            None,
            runId,
            Some(BlockingPolicy.Version),
            None,
            None,
            None
          )
          bad <- CandidateSide.create(
            side.subjectKind,
            side.subjectId,
            side.normalizedName,
            side.position,
            side.normalizedTitle,
            side.year,
            side.authorNames,
            side.identifiers,
            side.conflictIds,
            BlockingPolicy.Version,
            CandidateFeatures.Version,
            prov
          )
        } yield bad
    }
}

/** SYNTHETIC fault: drops the DBLP work conf/x/3, so J05s writes one side fewer than the works it
  * was given.
  */
class DroppingDblpWorkSubjectMapper extends DblpWorkSubjectMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit =
    if (!line.toString.contains("conf/x/3")) super.map(offset, line, context)
}

// Seam specs for 21 finding 3 and the in-run checks: a mention bound to the wrong source is
// INTEGRITY SIDE_BINDING_MISMATCH; a decoded pointer-form candidate with blockCount 1 is INTEGRITY
// CANDIDATE_FORM_MISMATCH in J06b, or a gate refusal of the in-run check and of openCandidate; a
// tampered side input is SIDE_INPUT_CHANGED; a driver invariant that does not hold is FAILED
// INVARIANT_MISMATCH. Faults are placed by the customize seam, with no sleep. SYNTHETIC.
class CandidateSeamSpec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)

  private def failedWith(r: CandidateRunResult, reason: CandidateIntegrityReason): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason.wire), r.detail)(r.failureReason)
    assert(!r.candidatePublished)
  }

  private def onJob(name: String)(f: Job => Unit): CandidateSeams =
    CandidateSeams.production.copy(customize = (job: String, j: Job) => if (job == name) f(j))

  test("a mention side bound to another source is FAILED SIDE_BINDING_MISMATCH") {
    val seams =
      onJob(CandidateJobNames.Subjects)(_.setReducerClass(classOf[MisboundSubjectReducer]))
    val r = runCandidate("seam-binding", main, open, seams = seams)
    failedWith(r, CandidateIntegrityReason.SideBindingMismatch)
    assertResult(CandidatePipeline.NotStagedState)(r.candidateRunCompletion)
  }

  test("the binding stream check refuses a mention that follows a work of another source") {
    val sides = lines(
      succeeded(runCandidate("seam-stream", main, open)),
      CandidateJobNames.Subjects,
      CandidateSubjectOutputs.Subjects
    ).map(l => CandidateSide.read(l).toOption.get)
    val ok = new CandidateBinding.StreamCheck
    // Each part is a stream; the concatenation of parts is also a valid stream.
    assert(sides.flatMap(ok.add).isEmpty && ok.finish().isEmpty)
    val work = sides.find(_.subjectKind == scholarchain.domain.SourceSubjectKind.Work).get
    val mention = sides
      .find(s =>
        s.subjectKind == scholarchain.domain.SourceSubjectKind.Mention &&
          s.source != work.source
      )
      .get
    val bad = new CandidateBinding.StreamCheck
    assert(bad.add(work).isEmpty)
    assert(bad.add(mention).isDefined, "a mention of another record after this work is refused")
  }

  test("a pointer-form candidate with blockCount 1 is FAILED CANDIDATE_FORM_MISMATCH in J06b") {
    val seams = onJob(CandidateJobNames.Join)(
      _.getConfiguration.setInt(CandidateJobKeys.MaxInlineBlockIds, 0)
    )
    val r = runCandidate("seam-form-j06b", main, open, seams = seams)
    failedWith(r, CandidateIntegrityReason.CandidateFormMismatch)
    assert(r.detail.contains("blockCount 1") || r.detail.contains("blockIds"), r.detail)
  }

  test("a pointer-form candidate with blockCount 1 is refused by the in-run check and the gate") {
    val seams = CandidateSeams.production.copy(customize =
      (job: String, j: Job) =>
        if (job == CandidateJobNames.Join || job == CandidateJobNames.Cap)
          j.getConfiguration.setInt(CandidateJobKeys.MaxInlineBlockIds, 0)
    )
    val r = runCandidate("seam-form-gate", main, open, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("did not pass the candidate check"), r.detail)
    assert(r.detail.contains("form rule") || r.detail.contains("blockIds"), r.detail)
    assertResult(CandidatePipeline.RevokedState)(r.candidateRunCompletion)
    assert(openCandidate(r).isLeft)
  }

  test("a side input that differs from its listed hash is FAILED SIDE_INPUT_CHANGED") {
    val seams = onJob(CandidateJobNames.Level1)(
      _.getConfiguration.set(CandidateJobKeys.sideInputSha256(0), "sha256:" + "0" * 64)
    )
    val r = runCandidate("seam-side-input", main, Blocking(2, 1000, 100), seams = seams)
    failedWith(r, CandidateIntegrityReason.SideInputChanged)
  }

  test("a driver invariant that does not hold is FAILED INVARIANT_MISMATCH before the next job") {
    val key = "mapreduce.input.multipleinputs.dir.mappers"
    val seams = onJob(CandidateJobNames.Subjects) { j =>
      val conf = j.getConfiguration
      conf.set(
        key,
        conf
          .get(key)
          .replace(
            classOf[DblpWorkSubjectMapper].getName,
            classOf[DroppingDblpWorkSubjectMapper].getName
          )
      )
    }
    val r = runCandidate("seam-invariant", main, open, seams = seams)
    failedWith(r, CandidateIntegrityReason.InvariantMismatch)
    assert(r.detail.contains("J05s INPUT_DBLP_WORKS"), r.detail)
    assertResult(Vector(CandidateJobNames.Attach, CandidateJobNames.Subjects))(r.jobs.map(_.job))
  }

  test("INTEGRITY takes precedence over a bound signal of the same job") {
    val signals = Vector(
      TaskSignal(CandidateBoundKind.BlockBytes.wire, "x"),
      CandidateIntegrityReason.signal(CandidateIntegrityReason.SubjectIdCollision, "y")
    )
    CandidateFailureClassifier.classify(signals) match {
      case CandidateFailureClassifier.Integrity(reason, _) =>
        assertResult(CandidateIntegrityReason.SubjectIdCollision)(reason)
      case other => fail("expected INTEGRITY, got " + other)
    }
  }
}
