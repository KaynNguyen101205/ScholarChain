package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scholarchain.domain.{
  CandidateFeature,
  DecisionRunCompletion,
  MatchDecisionV2,
  MatchPath,
  ResolutionWire,
  SourceRef
}

/** One `match-decision-v2` pair record as the evaluation reads it (EV §2): keyed by `candidateId`,
  * with `W` from `POINTS=<W>` and the source-traceability members carried through.
  */
final case class ScoredDecision(
    record: MatchDecisionV2,
    kind: Kind,
    candidateId: String,
    outcome: Outcome,
    path: MatchPath,
    rulesFired: Vector[String],
    reasonCodes: Vector[String],
    w: Long,
    score: Option[Double],
    features: Vector[CandidateFeature],
    decisionId: String,
    decisionRunId: String,
    sources: Vector[SourceRef]
) {
  def leftId: String = record.leftId
  def rightId: String = record.rightId
}

/** `POINTS=<W>`: the last reason code, canonical decimal (`match-scoring-v1.md` §7). */
object Points {
  private val Canonical = "^(0|-?[1-9][0-9]{0,17})$".r
  val Prefix = "POINTS="

  def parse(reasonCodes: Vector[String]): Either[String, Long] = {
    val points = reasonCodes.filter(_.startsWith(Prefix))
    if (points.size != 1) Left("exactly one POINTS=<W> reason code is required")
    else if (reasonCodes.last != points.head) Left("POINTS=<W> must be the last reason code")
    else {
      val text = points.head.substring(Prefix.length)
      if (Canonical.matches(text)) Right(text.toLong)
      else Left("POINTS=<W> is not in canonical decimal")
    }
  }
}

/** What the freeze manifest and the package say a set's decision run must be (EV §1.3). */
final case class DecisionRunExpectation(
    set: String,
    baseRunId: String,
    baseCompletionSha256: String,
    dcSha256: String
)

/** A decision run that passed the EV §1.3 checks. `effective` is the RR D-3/D-4 effective outcome
  * per canonical pair (kind, leftId, rightId).
  */
final case class DecisionRun(
    set: String,
    dc: DecisionRunCompletion,
    dcSha256: String,
    byCandidate: Map[String, ScoredDecision],
    effective: Map[(Kind, String, String), Outcome]
)

object DecisionRuns {

  val ScoringLabel = "match-scoring-v1"
  val SyntheticSourcePrefix = "SYN-"

  /** Opens one decision run from its committed bytes. `fileBytes` returns a listed file's bytes by
    * its listed relative path.
    */
  def load(
      mode: Mode,
      expect: DecisionRunExpectation,
      dcBytes: Array[Byte],
      fileBytes: String => Either[String, Array[Byte]]
  ): Either[Vector[String], DecisionRun] = {
    val set = "set " + expect.set + ": "
    val dcSha = Digests.sha256Hex(dcBytes)
    if (dcSha != expect.dcSha256)
      Left(Vector(set + "the Dc SHA-256 differs from the freeze manifest"))
    else
      ResolutionWire.decodeStrict(DecisionRunCompletion, dcBytes) match {
        case Left(errors) =>
          Left(Vector(set + "the Dc does not decode: " + errors.map(_.path).mkString(", ")))
        case Right(dc) =>
          val head = Vector.newBuilder[String]
          if (dc.candidate.runId.value != expect.baseRunId)
            head += set + "Dc candidate.runId is not the package's base run"
          if (
            Digests
              .plain(dc.candidate.completionSha256) != Digests.plain(expect.baseCompletionSha256)
          )
            head += set + "Dc candidate.completionSha256 is not the package's base completion"
          if (dc.decisionPolicyVersion != ScoringLabel)
            head += set + "Dc decisionPolicyVersion is not " + ScoringLabel
          EvidenceClasses
            .problem(mode, set + "decision run (Dc)", dc.evidenceClass)
            .foreach(head += _)
          val headProblems = head.result()
          if (headProblems.nonEmpty) Left(headProblems)
          else readRecords(mode, set, dc, dcSha, expect, fileBytes)
      }
  }

  private def readRecords(
      mode: Mode,
      set: String,
      dc: DecisionRunCompletion,
      dcSha: String,
      expect: DecisionRunExpectation,
      fileBytes: String => Either[String, Array[Byte]]
  ): Either[Vector[String], DecisionRun] = {
    val problems = Vector.newBuilder[String]
    val decisions = Vector.newBuilder[ScoredDecision]
    dc.files.foreach { f =>
      fileBytes(f.path) match {
        case Left(message) => problems += set + "listed file " + f.path + ": " + message
        case Right(bytes)  =>
          if (bytes.length.toLong != f.bytes)
            problems += set + "listed file " + f.path + ": size differs from the Dc"
          else if (Some(Digests.sha256Hex(bytes)) != Digests.plain(f.sha256))
            problems += set + "listed file " + f.path + ": SHA-256 differs from the Dc"
          else
            Lines.split(bytes) match {
              case Left(m)      => problems += set + "listed file " + f.path + ": " + m
              case Right(lines) =>
                lines.zipWithIndex.foreach { case (line, i) =>
                  val at = set + f.path + " line " + (i + 1) + ": "
                  MatchDecisionV2.readLine(line) match {
                    case Left(errors) =>
                      problems += at + "not a decision record (" + errors
                        .map(_.path)
                        .mkString(", ") + ")"
                    case Right(d) =>
                      scored(mode, dc, d) match {
                        case Left(m)  => problems += at + m
                        case Right(s) => decisions += s
                      }
                  }
                }
            }
      }
    }
    val all = decisions.result()
    if (all.size.toLong != dc.records)
      problems += set + "the decision count differs from Dc records"
    val dupes = all.groupBy(_.candidateId).count(_._2.size > 1)
    if (dupes > 0) problems += set + dupes + " candidate IDs have more than one decision"
    val found = problems.result()
    if (found.nonEmpty) Left(found)
    else {
      val effective = all
        .groupBy(d => (d.kind, d.leftId, d.rightId))
        .map { case (key, ds) =>
          val outcomes = ds.map(_.outcome).distinct
          key -> (if (outcomes.size == 1) outcomes.head else Outcome.Conflict)
        }
      Right(DecisionRun(expect.set, dc, dcSha, all.map(d => d.candidateId -> d).toMap, effective))
    }
  }

  private def scored(
      mode: Mode,
      dc: DecisionRunCompletion,
      d: MatchDecisionV2
  ): Either[String, ScoredDecision] =
    Kind.ofWire(d.subjectKind) match {
      case None       => Left("not a pair decision")
      case Some(kind) =>
        if (d.decisionPolicyVersion != ScoringLabel)
          Left("decisionPolicyVersion is not " + ScoringLabel)
        else if (d.provenance.runId != dc.runId) Left("provenance.runId is not the Dc runId")
        else if (d.provenance.sources.size != 2)
          Left("provenance.sources does not hold two sources")
        else if (d.candidateId.isEmpty || d.matchPath.isEmpty)
          Left("candidateId or matchPath missing")
        else if (
          mode == Mode.Synthetic &&
          !d.provenance.sources.forall(_.recordId.startsWith(SyntheticSourcePrefix))
        ) Left("synthetic-label test mode reads SYN- source records only")
        else
          Points.parse(d.scoring.reasonCodes).map { w =>
            ScoredDecision(
              d,
              kind,
              d.candidateId.get.value,
              Outcome.of(d.outcome),
              d.matchPath.get,
              d.rulesFired,
              d.scoring.reasonCodes,
              w,
              d.scoring.score,
              d.scoring.features,
              d.decisionId.value,
              dc.runId.value,
              d.provenance.sources
            )
          }
    }

  /** Opens a decision run directory given by explicit path: its completion and the files the
    * completion lists, each resolved strictly under the directory. Nothing is searched.
    */
  def openDirectory(
      mode: Mode,
      expect: DecisionRunExpectation,
      runDir: Path
  ): Either[Vector[String], DecisionRun] = {
    val dir = PathGuard.canonical(runDir)
    val dcPath = dir.resolve(DecisionRunCompletion.FileName)
    if (!runDir.isAbsolute) Left(Vector("the decision run directory must be an absolute path"))
    else if (!Files.isRegularFile(dcPath, LinkOption.NOFOLLOW_LINKS))
      Left(Vector("set " + expect.set + ": no decision-run completion in the run directory"))
    else
      load(mode, expect, Files.readAllBytes(dcPath), listedReader(dir))
  }

  def listedReader(dir: Path): String => Either[String, Array[Byte]] = { rel =>
    val p = dir.resolve(rel).normalize
    if (!p.startsWith(dir)) Left("the listed path leaves the run directory")
    else if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) Left("not a regular file")
    else Right(Files.readAllBytes(p))
  }
}

/** The decision time of EV §2: `startedAt` and `endedAt` of the run's `run-outcome.json`. Only
  * those two members are read.
  */
object RunOutcomeTimes {
  def read(bytes: Array[Byte]): Either[String, (String, String)] =
    scala.util
      .Try {
        val v = ujson.read(new String(bytes, StandardCharsets.UTF_8))
        (v("startedAt").str, v("endedAt").str)
      }
      .toEither
      .left
      .map(_ => "run-outcome.json has no string startedAt and endedAt")
}
