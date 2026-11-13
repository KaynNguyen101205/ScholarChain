package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, StandardCopyOption, StandardOpenOption}

/** The EV §4 results of one kind in one set. */
final case class KindResult(
    kind: Kind,
    headline: GroupMetrics,
    uncertainAsSame: GroupMetrics,
    uncertainAsDifferent: GroupMetrics,
    paths: Vector[PathGroup],
    idConflict: IdConflictTab,
    rg1AcceptedWithIdConflict: Long
)

/** Return-file facts that may be reported: counts and the SHA-256 only, never a row. */
final case class ReturnSummary(
    sha256: String,
    rows: Int,
    bomRemoved: Boolean,
    labelsTrimmed: Int,
    labelsFolded: Int,
    idConflictsTrimmed: Int,
    idConflictsFolded: Int,
    idConflictUnstated: Int,
    nonBlankNotes: Int
)

object ReturnSummary {
  def of(v: ValidatedReturn): ReturnSummary = ReturnSummary(
    v.sha256,
    v.rows.size,
    v.bomRemoved,
    v.labelsTrimmed,
    v.labelsFolded,
    v.idConflictsTrimmed,
    v.idConflictsFolded,
    v.idConflictUnstated,
    v.nonBlankNotes
  )
}

/** One set's results. Every `Left` text is count-only and may enter the tracked report; `refusals`
  * holds the card-level lines behind them, for the private refusal list only.
  */
final case class SetResult(
    set: String,
    returnSummary: ReturnSummary,
    decisionRunId: String,
    dcSha256: String,
    decisionTimes: Option[(String, String)],
    kinds: Vector[KindResult],
    cluster: Either[String, GroupMetrics],
    errors: Vector[ErrorSelection],
    grid: Vector[(Kind, Either[String, Vector[SensitivityCell]])],
    sweep: Vector[(Kind, Either[String, Vector[SensitivityCell]])],
    ablation: Vector[(Kind, Either[String, Vector[AblationCell]])],
    pairs: Vector[JoinedPair],
    refusals: Vector[String]
)

final case class EvaluationResult(
    mode: Mode,
    freezeSha256: String,
    freeze: FreezeManifest,
    sets: Vector[SetResult],
    pooled: Vector[(Kind, GroupMetrics)],
    privateOutputs: Vector[(String, String)],
    attempt: Option[Int] = None,
    attempts: Vector[AttemptLog.AttemptSummary] = Vector.empty,
    tornLines: Vector[Int] = Vector.empty,
    heldOut: Option[HeldOutStatus] = None
)

/** EV §11 E4 to E5: join, then §4, then §5, then §6. Every label-free check already ran in
  * `PreLabel`; what can fail here is label-side (the join) or a reconciliation of the tables.
  */
object Evaluation {

  def evaluateSet(p: PreparedSet, ret: ValidatedReturn): Either[Vector[Refusal], SetResult] =
    Join.join(p.set, ret, p.checked).left.map(Refusal.tag(Codes.JoinFailed, _)).flatMap { pairs =>
      val kindOf = p.checked.map(c => c.entry.candidateId -> c.entry.kind).toMap
      val kinds = Kind.ordered.map { k =>
        val ofKind = pairs.filter(_.kind == k)
        val rows = ofKind.map(x =>
          PathRow(Some(x.decision.path), x.decision.rulesFired, x.label, x.decision.outcome)
        )
        PathTables.build(rows).flatMap { case (whole, groups) =>
          // Review 605 finding 4: totals derived independently of the joined table.
          val labels = ret.rows
            .filter(r => kindOf.get(r.candidateId).contains(k))
            .groupBy(_.label)
            .map { case (l, v) => l -> v.size.toLong }
          val entriesOfKind = p.checked.filter(_.entry.kind == k)
          val outcomes = entriesOfKind
            .groupBy(c => p.run.byCandidate(c.entry.candidateId).outcome)
            .map { case (o, v) => o -> v.size.toLong }
          val bad =
            Metrics.reconcileMarginals(whole.table, labels, outcomes, entriesOfKind.size.toLong)
          if (bad.nonEmpty)
            Left(
              ("set " + p.set + ", " + k.token + ": the kind table does not reconcile with the " +
                "independent totals") +: bad
            )
          else
            Right(
              KindResult(
                k,
                whole,
                Metrics.of(whole.table.uncertainAs(Label.Same)),
                Metrics.of(whole.table.uncertainAs(Label.Different)),
                groups,
                IdConflictTab.of(ofKind),
                ofKind
                  .count(x =>
                    x.idConflict == IdConflict.Yes && x.decision.outcome == Outcome.Accepted
                  )
                  .toLong
              )
            )
        }
      }
      val kindProblems = kinds.collect { case Left(m) => m }.flatten
      if (kindProblems.nonEmpty) Left(Refusal.tag(Codes.ReconciliationFailed, kindProblems))
      else {
        val cluster: Either[NotComputed, GroupMetrics] = p.resolutions match {
          case None    => Left(NotComputed("no J11 resolution input for this set", Vector.empty))
          case Some(r) => ClusterLevel.table(pairs, r)
        }
        def sens[C](
            k: Kind,
            compute: Vector[JoinedPair] => Either[Vector[String], Vector[C]]
        ): Either[NotComputed, Vector[C]] =
          p.sensitivity.find(_._1 == k).flatMap(_._2) match {
            case Some(nc) => Left(nc)
            case None     =>
              compute(pairs.filter(_.kind == k)).left.map { lines =>
                NotComputed(
                  "the recomputation failed on " + lines.size + " " + k.token + " cells or " +
                    "pairs; the reasons by pair are in the private refusal list; the " +
                    "headline is unaffected",
                  lines.map(l => "set " + p.set + ", " + l)
                )
              }
          }
        val grids = Kind.ordered.map(k => k -> sens(k, Sensitivity.grid))
        val sweeps = Kind.ordered.map(k => k -> sens(k, Sensitivity.sweep))
        // EV §6 ablation through the core scorer (work order 783 item 3); its frozen-cell
        // self-check already ran label-free in PreLabel, with the grid's.
        val ablations = Kind.ordered.map(k => k -> sens(k, Ablation.cells))
        val refusals =
          (cluster.left.toSeq.flatMap(_.cardLines) ++
            (grids ++ sweeps).flatMap(_._2.left.toSeq.flatMap(_.cardLines)) ++
            ablations.flatMap(_._2.left.toSeq.flatMap(_.cardLines))).distinct.toVector
        Right(
          SetResult(
            p.set,
            ReturnSummary.of(ret),
            p.run.dc.runId.value,
            p.run.dcSha256,
            p.times,
            kinds.collect { case Right(k) => k },
            cluster.left.map(_.reason),
            Kind.ordered.map(k => ErrorAnalysis.select(p.set, k, pairs)),
            grids.map { case (k, e) => k -> e.left.map(_.reason) },
            sweeps.map { case (k, e) => k -> e.left.map(_.reason) },
            ablations.map { case (k, e) => k -> e.left.map(_.reason) },
            pairs,
            refusals
          )
        )
      }
    }

  /** EV §4.5: recomputed from pooled counts, never averaged. */
  def pooled(sets: Vector[SetResult]): Vector[(Kind, GroupMetrics)] =
    Kind.ordered.map { k =>
      val t = sets
        .flatMap(_.kinds.filter(_.kind == k))
        .map(_.headline.table)
        .foldLeft(Confusion.empty)(_ + _)
      k -> Metrics.of(t)
    }
}

/** The private outputs of EV §5: the error file, the joined per-pair table and the per-card refusal
  * list, written only into the attempt's own `attempt-NNN` directory in the private output
  * directory, after the path checks of EV §5 have passed and the attempt number is reserved.
  */
object PrivateOutputs {

  val ErrorFile = "errors.jsonl"
  val JoinedFile = "joined-pairs.jsonl"
  val RefusalFile = "refusals.txt"

  def errorLines(sets: Vector[SetResult]): String =
    sets.flatMap(_.errors.flatMap(_.entries)).map(ErrorAnalysis.privateLine(_) + "\n").mkString

  /** The per-card refusal list (EV §5): one line per card-level reason, card numbers included. */
  def refusalLines(lines: Vector[String]): String = lines.map(_ + "\n").mkString

  def joinedLines(sets: Vector[SetResult]): String =
    sets
      .flatMap(_.pairs)
      .map { p =>
        val d = p.decision
        ujson.write(
          ujson.Obj(
            "set" -> p.set,
            "card" -> p.card,
            "candidateId" -> p.candidateId,
            "kind" -> p.kind.token,
            "label" -> p.label.token,
            "idConflict" -> p.idConflict.token,
            "outcome" -> d.outcome.token,
            "effectiveOutcome" -> p.effectiveOutcome.token,
            "matchPath" -> d.path.wire,
            "rulesFired" -> ujson.Arr.from(d.rulesFired.map(ujson.Str(_))),
            "reasonCodes" -> ujson.Arr.from(d.reasonCodes.map(ujson.Str(_))),
            "W" -> d.w.toDouble,
            "score" -> d.score.fold[ujson.Value](ujson.Null)(ujson.Num(_)),
            "decisionId" -> d.decisionId,
            "decisionRunId" -> d.decisionRunId,
            "sources" -> ujson.Arr.from(
              d.sources.map(s => ujson.read(scholarchain.domain.SourceRef.write(s)))
            )
          )
        ) + "\n"
      }
      .mkString

  /** Writes new files only, each atomically (`AtomicFiles`). Returns (file name, SHA-256) for every
    * file written, in order; `written` receives each one as soon as it exists, so a caller can
    * track outputs written before a throw (work order 643 item 3).
    */
  def write(
      dir: Path,
      files: Vector[(String, String)],
      faults: AttemptFaults = AttemptFaults.None,
      written: ((String, String)) => Unit = _ => ()
  ): Vector[(String, String)] = {
    if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(dir)
    files.map { case (name, text) =>
      val sha = AtomicFiles.write(dir, name, text.getBytes(StandardCharsets.UTF_8), faults)
      written(name -> sha)
      name -> sha
    }
  }
}

/** Atomic file creation (work order 643 item 3): the bytes go to a fresh temporary file in the same
  * directory, which is then renamed onto the name in one atomic move. A partial write leaves only
  * the temporary file, which is removed by name; the name itself is never partial. The name must
  * not exist (the callers write into directories that they created and hold).
  */
object AtomicFiles {
  def write(dir: Path, name: String, bytes: Array[Byte], faults: AttemptFaults): String = {
    val target = dir.resolve(name)
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
      throw new java.nio.file.FileAlreadyExistsException(name)
    val tmp = Files.createTempFile(dir, ".tmp-", ".part")
    try {
      faults.beforeWrite(name)
      Files.write(tmp, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
      Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE)
    } catch {
      case t: Throwable =>
        scala.util.Try(Files.deleteIfExists(tmp))
        throw t
    }
    Digests.sha256Hex(bytes)
  }
}
