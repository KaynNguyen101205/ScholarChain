package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  LinkOption,
  Path,
  StandardCopyOption,
  StandardOpenOption
}

import scala.util.control.NonFatal

import scholarchain.domain.{
  Enc,
  MatchDecisionV2,
  MatchOutcome,
  MatchScoringLabel,
  PairQueueReason,
  PairReviewKind,
  PairReviewQueueItem,
  ResolutionWire,
  RunId,
  StrictUtf8,
  UnsignedUtf8,
  WireJson,
  WireValue
}

// Phase 5A, work order 5A-HE-J10 (JOBS.md, "The pair review-queue run"; policy `match-scoring-v1`,
// DRAFT, section 8). The queue run of `PairReviewQueueJob`: it reads one decision run only through
// `DecisionRunGate.openDecisionRun`, requires it to be bound for the asked-for RunId and snapshot
// and to name `match-scoring-v1`, and writes one `pair-review-queue-item-v1` line per CONFLICT or
// UNRESOLVED decision, built by the pure core function `PairReviewQueueItem.fromDecision` and
// encoded by the core encoder. It has its own RunId, distinct from the decision run's, and its own
// run directory: nothing is written into the decision run. It is driver-only (no MapReduce job):
// the input is one gate-read decision run, each channel already bounded by GB, and the map from a
// decision to its item is one pure call. It decides no identity and writes no score, path, rule,
// reason code or adjudication reference: those members are not in the contract.

/** The parameters of a queue run. */
final case class PairReviewQueueParams(
    decisionRunDir: Path,
    decisionRunId: RunId,
    decisionSnapshot: String,
    queueRunId: RunId,
    runRoot: Path,
    baseCommit: String
)

/** The typed result of a queue run. `counts` holds the closed queue counters, in catalog order.
  * Exactly one of `refusalCode` and `failureReason` is set on every outcome but SUCCEEDED, which
  * sets neither: `refusalCode` for every REFUSED; `failureReason` for every FAILED, that is an
  * INTEGRITY reason (work order 5A-HE-J10-2, A2), RUN_DIRECTORY_CREATE_FAILED (work order
  * 5A-HE-J10-3, F2) or QUEUE_WRITE_FAILED (work order 5A-HE-J10-4, review 719 finding 2).
  */
final case class PairReviewQueueResult(
    outcome: RunOutcome,
    detail: String,
    refusalCode: Option[String],
    failureReason: Option[String],
    runDir: Option[Path],
    counts: Vector[(String, Long)],
    completionSha256: Option[String]
) {
  def count(name: String): Long = counts.find(_._1 == name).fold(0L)(_._2)
  def resultLine: String =
    s"RESULT outcome=${outcome.wire} code=${refusalCode.orElse(failureReason).getOrElse("none")}"
}

object PairReviewQueuePipeline {

  val Job: String = MatchScoringLabel.QueueProducer
  val CompletionName: String = "pair-review-queue-run-completion.json"
  val CompletionSchema: String = "pair-review-queue-run-completion-v1"
  val ItemsPath: String = Job + "/output/items/part-00000"
  val StagedName: String = "_" + CompletionName + ".tmp"

  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val FileNameEncoding: String = DecisionRunGate.EncodingStop
    val DecisionRunNotBound = "DECISION_RUN_NOT_BOUND"
    val UnsupportedDecisionPolicy = "UNSUPPORTED_DECISION_POLICY"
    val DecisionRecordNotReadable = "DECISION_RECORD_NOT_READABLE"
    val ItemNotProduced = "QUEUE_ITEM_NOT_PRODUCED"
    val Occupied = "RUN_DIRECTORY_OCCUPIED"
    val PreconditionFailed = "PRECONDITION_FAILED"

    /** Dc's `evidenceClass` differs from the decision outcome's (work order 5A-HE-J10-2, A1). */
    val EvidenceClassMismatch = "DECISION_EVIDENCE_CLASS_MISMATCH"

    /** A decision line's `provenance.runId` differs from the bound decision run's RunId (work order
      * 5A-HE-J10-4, review 719 finding 1). Hadoop-local: a J10 run writes its own RunId on every
      * line, so only an input a valid J10 run cannot produce meets it.
      */
    val DecisionRunIdMismatch = "DECISION_RUN_ID_MISMATCH"
  }

  object Failure {

    /** A write into the created run directory failed (JOBS.md, "The pair review-queue run": the
      * partial state it leaves). FAILED, `failureReason` and the head of `detail` name it (work
      * order 5A-HE-J10-4, review 719 finding 2).
      */
    val WriteFailed = "QUEUE_WRITE_FAILED"

    /** The run directory could not be created (an IOException other than
      * FileAlreadyExistsException), as in J10 and J11: FAILED, `failureReason`, no run directory.
      */
    val RunDirectoryCreateFailed = "RUN_DIRECTORY_CREATE_FAILED"
  }

  /** The INTEGRITY reasons of a queue run (work order 5A-HE-J10-2, A2): FAILED, exit 3, with no run
    * directory, because every item is computed before it exists.
    */
  object Integrity {

    /** Two decision lines of the bound decision run carry one `decisionId`. */
    val DuplicateDecisionId = "DUPLICATE_DECISION_ID"

    /** Two produced items carry one `reviewItemId`. */
    val DuplicateReviewItemId = "DUPLICATE_REVIEW_ITEM_ID"

    val Reasons: Vector[String] = Vector(DuplicateDecisionId, DuplicateReviewItemId)
  }

  /** The closed queue counters, in this order. */
  object Counters {
    val DecisionsRead = "DECISIONS_READ"
    val DecisionsNotQueued = "DECISIONS_NOT_QUEUED"
    val ItemsPairConflict = "ITEMS_PAIR_CONFLICT"
    val ItemsPairUnresolved = "ITEMS_PAIR_UNRESOLVED"
    val ReasonIdentifierConflict = "REASON_IDENTIFIER_CONFLICT"
    val ReasonIdentifierNameNotComparable = "REASON_IDENTIFIER_NAME_NOT_COMPARABLE"
    val ReasonEvidenceInsufficient = "REASON_EVIDENCE_INSUFFICIENT"
    val Catalog: Vector[String] = Vector(
      DecisionsRead,
      DecisionsNotQueued,
      ItemsPairConflict,
      ItemsPairUnresolved,
      ReasonIdentifierConflict,
      ReasonIdentifierNameNotComparable,
      ReasonEvidenceInsufficient
    )
  }

  def run(params: PairReviewQueueParams): PairReviewQueueResult =
    runWith(params, System.getProperty("sun.jnu.encoding"))

  /** The test seam of the queue run: `fileNameEncoding`, and `afterDirectory` (work order
    * 5A-HE-J10-3, F2), called with the run directory just after it was created and before any write
    * into it (a no-op outside tests). `run` uses the production values only.
    */
  private[hadoop] def runWith(
      params: PairReviewQueueParams,
      fileNameEncoding: String,
      afterDirectory: Path => Unit = _ => ()
  ): PairReviewQueueResult = {
    def refused(code: String, detail: String) =
      PairReviewQueueResult(RunOutcome.Refused, detail, Some(code), None, None, Vector.empty, None)
    try
      prepare(params, fileNameEncoding) match {
        case Left(Stop(false, code, detail))  => refused(code, detail)
        case Left(Stop(true, reason, detail)) =>
          PairReviewQueueResult(
            RunOutcome.Failed,
            "INTEGRITY " + reason + ": " + detail,
            None,
            Some(reason),
            None,
            Vector.empty,
            None
          )
        case Right((items, counts, d)) => write(params, items, counts, d, afterDirectory)
      }
    catch {
      case NonFatal(e) =>
        refused(Refusal.PreconditionFailed, "the queue run stopped on " + e.getClass.getName)
    }
  }

  /** What the queue run binds of its decision run, recorded in its completion. `evidenceClass` is
    * Dc's, which `prepare` requires to equal the decision outcome's (A1).
    */
  private final case class Bound(evidenceClass: String, completionSha256: String)

  /** A stop before the run directory exists: REFUSED with `code`, or, when `integrity`, FAILED with
    * the INTEGRITY reason `code`.
    */
  private final case class Stop(integrity: Boolean, code: String, detail: String)

  private def refusal(code: String, detail: String): Stop = Stop(false, code, detail)

  private def prepare(
      p: PairReviewQueueParams,
      encoding: String
  ): Either[Stop, (Vector[(String, Array[Byte])], Vector[(String, Long)], Bound)] =
    if (
      p == null || p.decisionRunDir == null || p.decisionRunId == null ||
      p.decisionSnapshot == null || p.queueRunId == null || p.runRoot == null ||
      p.baseCommit == null || !p.baseCommit.matches("[0-9a-f]{40}")
    )
      Left(
        refusal(Refusal.InvalidParameter, "every parameter is required; the base commit is 40 hex")
      )
    else if (p.queueRunId == p.decisionRunId)
      Left(refusal(Refusal.InvalidParameter, "the queue RunId must differ from the decision run's"))
    else if (
      !ResolutionPipeline.isSafeRunPath(p.runRoot) ||
      !ResolutionPipeline.isSafeRunPath(p.decisionRunDir) ||
      !DblpPipeline.isSafeLabel(p.decisionSnapshot)
    )
      Left(
        refusal(Refusal.UnsafeRunPath, "the paths must be absolute and safe, the snapshot a label")
      )
    else if (encoding != DecisionRunGate.RequiredEncoding)
      Left(refusal(Refusal.FileNameEncoding, "sun.jnu.encoding is " + encoding + ", not UTF-8"))
    else {
      val read =
        DecisionRunGate.openDecisionRunWith(p.decisionRunDir, DecisionRunGate.ByteBound, encoding)
      read match {
        case present: DecisionRunRead.Present
            if DecisionRunGate.binds(read, p.decisionRunId, p.decisionSnapshot) =>
          if (present.completion.decisionPolicyVersion != MatchScoringLabel.PolicyVersion)
            Left(
              refusal(
                Refusal.UnsupportedDecisionPolicy,
                "the decision run names " + present.completion.decisionPolicyVersion + ", not " +
                  MatchScoringLabel.PolicyVersion
              )
            )
          else if (present.completion.evidenceClass != present.outcomeEvidenceClass)
            Left(
              refusal(
                Refusal.EvidenceClassMismatch,
                "Dc's evidence class is " + present.completion.evidenceClass +
                  ", the decision outcome's " + present.outcomeEvidenceClass
              )
            )
          else items(p, present)
        case other =>
          Left(
            refusal(
              Refusal.DecisionRunNotBound,
              "the decision run is not bound for the asked-for RunId and snapshot: " + other
            )
          )
      }
    }

  /** Every decision line, in the gate's read order: strict decode; its `provenance.runId` must be
    * the bound decision run's RunId (REFUSED DECISION_RUN_ID_MISMATCH, work order 5A-HE-J10-4); for
    * a CONFLICT or UNRESOLVED decision, the core item, whose `reviewItemId` must not repeat
    * (INTEGRITY DUPLICATE_REVIEW_ITEM_ID); then, for every decision, its `decisionId` must not
    * repeat (INTEGRITY DUPLICATE_DECISION_ID). Since core derives `reviewItemId` from `decisionId`
    * alone, a repeated queued decision is reported by the first check and a repeated decision that
    * is not queued by the second (A2). The first failure stops the run; nothing is skipped.
    */
  private def items(
      p: PairReviewQueueParams,
      present: DecisionRunRead.Present
  ): Either[Stop, (Vector[(String, Array[Byte])], Vector[(String, Long)], Bound)] = {
    val counts = scala.collection.mutable.LinkedHashMap(Counters.Catalog.map(_ -> 0L)*)
    def add(n: String): Unit = counts.update(n, counts(n) + 1L)
    val out = Vector.newBuilder[(String, Array[Byte])]
    val decisionIds = scala.collection.mutable.HashSet.empty[String]
    val reviewItemIds = scala.collection.mutable.HashSet.empty[String]
    def decisionOnce(d: MatchDecisionV2, at: String): Option[Stop] =
      if (decisionIds.add(d.decisionId.value)) None
      else Some(Stop(true, Integrity.DuplicateDecisionId, d.decisionId.value + " again at " + at))
    val failure = present.files.iterator
      .collect { case f: DecisionListedRead.Present => f }
      .flatMap(f => f.lines.iterator.zipWithIndex.map { case (l, i) => (f.listed.path, i + 1, l) })
      .map { case (path, number, line) =>
        add(Counters.DecisionsRead)
        val at = path + " line " + number
        ResolutionWire.decodeLine(MatchDecisionV2, line) match {
          case Left(_) =>
            Some(refusal(Refusal.DecisionRecordNotReadable, at))
          // `binds` held, so the bound decision run's RunId is `p.decisionRunId`, the one the
          // completion records and `openQueue` requires every item to name.
          case Right(d) if d.provenance.runId != p.decisionRunId =>
            Some(
              refusal(
                Refusal.DecisionRunIdMismatch,
                at + " names " + d.provenance.runId.value + ", the bound decision run is " +
                  p.decisionRunId.value
              )
            )
          case Right(d) =>
            if (d.outcome != MatchOutcome.Conflict && d.outcome != MatchOutcome.Unresolved) {
              add(Counters.DecisionsNotQueued)
              decisionOnce(d, at)
            } else
              PairReviewQueueItem.fromDecision(d, p.queueRunId) match {
                case Left(errors) =>
                  Some(
                    refusal(
                      Refusal.ItemNotProduced,
                      d.decisionId.value + ": " +
                        errors.take(2).map(e => e.path + ": " + e.message).mkString("; ")
                    )
                  )
                case Right(item) if !reviewItemIds.add(item.reviewItemId.value) =>
                  Some(
                    Stop(
                      true,
                      Integrity.DuplicateReviewItemId,
                      item.reviewItemId.value + " (decision " + d.decisionId.value + ") again at " +
                        at
                    )
                  )
                case Right(item) =>
                  add(
                    if (item.kind == PairReviewKind.PairConflict) Counters.ItemsPairConflict
                    else Counters.ItemsPairUnresolved
                  )
                  add(item.queueReason match {
                    case PairQueueReason.IdentifierConflict => Counters.ReasonIdentifierConflict
                    case PairQueueReason.IdentifierNameNotComparable =>
                      Counters.ReasonIdentifierNameNotComparable
                    case _ => Counters.ReasonEvidenceInsufficient
                  })
                  out += ((
                    item.reviewItemId.value,
                    ResolutionWire.encodeLine(PairReviewQueueItem, item)
                  ))
                  decisionOnce(d, at)
              }
        }
      }
      .collectFirst { case Some(f) => f }
    failure match {
      case Some(f) => Left(f)
      case None    =>
        val sorted = out.result().sortWith((a, b) => UnsignedUtf8.compare(a._1, b._1) < 0)
        Right(
          (
            sorted,
            counts.toVector,
            Bound(present.completion.evidenceClass, present.completionSha256)
          )
        )
    }
  }

  private def write(
      p: PairReviewQueueParams,
      items: Vector[(String, Array[Byte])],
      counts: Vector[(String, Long)],
      bound: Bound,
      afterDirectory: Path => Unit
  ): PairReviewQueueResult = {
    val runDir = p.runRoot
      .resolve("snapshot=" + p.decisionSnapshot)
      .resolve("run=" + p.queueRunId.value)
    def refused(code: String, detail: String) =
      PairReviewQueueResult(RunOutcome.Refused, detail, Some(code), None, None, counts, None)
    if (Files.exists(runDir, LinkOption.NOFOLLOW_LINKS))
      refused(Refusal.Occupied, "the run directory already exists")
    else {
      val created =
        try {
          Files.createDirectories(runDir.getParent)
          Files.createDirectory(runDir)
          None
        } catch {
          case _: FileAlreadyExistsException =>
            Some(refused(Refusal.Occupied, "the run directory already exists"))
          // Any other failure of this step is FAILED RUN_DIRECTORY_CREATE_FAILED, as in J10 and
          // J11 (work order 5A-HE-J10-3, F2): no run directory exists to report.
          case NonFatal(e) =>
            Some(
              PairReviewQueueResult(
                RunOutcome.Failed,
                Failure.RunDirectoryCreateFailed + ": the run directory could not be created: " +
                  e.getClass.getSimpleName,
                None,
                Some(Failure.RunDirectoryCreateFailed),
                None,
                counts,
                None
              )
            )
        }
      created.getOrElse {
        try {
          afterDirectory(runDir)
          val content = items.flatMap { case (_, l) => l.toVector :+ 0x0a.toByte }.toArray
          val target = runDir.resolve(ItemsPath)
          Files.createDirectories(target.getParent)
          Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
          val text = WireJson.render(
            Enc.obj(
              "schemaVersion" -> Enc.str(CompletionSchema),
              "runId" -> Enc.str(p.queueRunId.value),
              "snapshot" -> Enc.str(p.decisionSnapshot),
              "producer" -> Enc.str(Job),
              "policyVersion" -> Enc.str(MatchScoringLabel.PolicyVersion),
              "evidenceClass" -> Enc.str(bound.evidenceClass),
              "decisionRun" -> Enc.obj(
                "runId" -> Enc.str(p.decisionRunId.value),
                "snapshot" -> Enc.str(p.decisionSnapshot),
                "runDir" -> Enc.str(p.decisionRunDir.toString),
                "completionSha256" -> Enc.str(bound.completionSha256)
              ),
              "files" -> Enc.array(Vector(content))(c =>
                Enc.obj(
                  "path" -> Enc.str(ItemsPath),
                  "bytes" -> Enc.long(c.length.toLong),
                  "sha256" -> Enc.str(DecisionRunGate.sha256Of(c))
                )
              ),
              "records" -> Enc.long(items.size.toLong),
              "counts" -> Enc.obj(counts.map { case (k, v) => k -> Enc.long(v) }*),
              "baseCommit" -> Enc.str(p.baseCommit)
            )
          ) + "\n"
          val bytes = text.getBytes(StandardCharsets.UTF_8)
          val staged = runDir.resolve(StagedName)
          Files.write(staged, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
          Files.move(staged, runDir.resolve(CompletionName), StandardCopyOption.ATOMIC_MOVE)
          PairReviewQueueResult(
            RunOutcome.Succeeded,
            "",
            None,
            None,
            Some(runDir),
            counts,
            Some(DecisionRunGate.sha256Of(bytes))
          )
        } catch {
          case NonFatal(e) =>
            PairReviewQueueResult(
              RunOutcome.Failed,
              Failure.WriteFailed + ": " + e.getClass.getSimpleName,
              None,
              Some(Failure.WriteFailed),
              Some(runDir),
              counts,
              None
            )
        }
      }
    }
  }

  /** The members of `pair-review-queue-run-completion-v1`, in the writer's order. */
  val CompletionMembers: Vector[String] = Vector(
    "schemaVersion",
    "runId",
    "snapshot",
    "producer",
    "policyVersion",
    "evidenceClass",
    "decisionRun",
    "files",
    "records",
    "counts",
    "baseCommit"
  )

  /** The members of the completion's `decisionRun`, in the writer's order. */
  val DecisionRunMembers: Vector[String] = Vector("runId", "snapshot", "runDir", "completionSha256")

  /** The evidence classes a queue completion may record (Dc's, J10's two). */
  val EvidenceClasses: Set[String] =
    Set(DecisionPipeline.Synthetic, DecisionPipeline.RealSampleDerived)

  /** The object `value` when its members are exactly `names`, in that order. */
  private def ordered(value: WireValue, names: Vector[String]): Option[Map[String, WireValue]] =
    value match {
      case WireValue.WObject(fields) if fields.map(_._1) == names => Some(fields.toMap)
      case _                                                      => None
    }

  private def check(ok: Boolean, why: => String): Either[String, Unit] =
    if (ok) Right(()) else Left(why)

  private def safeRunDir(s: String): Boolean =
    try ResolutionPipeline.isSafeRunPath(java.nio.file.Paths.get(s))
    catch { case NonFatal(_) => false }

  /** Opens a committed queue run (JOBS.md, "The pair review-queue run", Reader; strict since work
    * order 5A-HE-J10-3, F3), Left with the first failure, in this order: (1) the completion is
    * strict UTF-8 and strict JSON with exactly `CompletionMembers`, in order; (2) its schema, queue
    * RunId, snapshot, producer, `policyVersion` and evidence class; (3) `decisionRun`, exactly
    * `DecisionRunMembers` in order, with a RunId other than the queue run's, the snapshot, a safe
    * absolute `runDir` and a text-hash `completionSha256`; (4) `files` (one items file), `records`,
    * `counts` (exactly the catalog, in order, each a count) and a 40-hex `baseCommit`; (5) the
    * items file's listed bytes and SHA-256, its final LF, every line by
    * `PairReviewQueueItem.readLine`, and `records`; (6) every item names this queue run and the
    * completion's decision run; (7) `counts` agree with the items. This is the queue run's own
    * reader, not an RR gate; it does not re-open the decision run.
    */
  def openQueue(
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Either[String, Vector[PairReviewQueueItem]] =
    try {
      val completion = Files.readAllBytes(runDir.resolve(CompletionName))
      def str(f: Map[String, WireValue], n: String) =
        f.get(n).collect { case WireValue.WString(v) => v }
      for {
        tree <- StrictUtf8
          .decode(completion)
          .toOption
          .flatMap(t => WireJson.parse(t).toOption)
          .toRight("the completion is not strict JSON")
        f <- ordered(tree, CompletionMembers).toRight(
          "the completion's members are not exactly " + CompletionMembers.mkString(", ") +
            ", in this order"
        )
        _ <- check(
          str(f, "schemaVersion").contains(CompletionSchema),
          "the completion's schema differs"
        )
        _ <- check(str(f, "runId").contains(runId.value), "another RunId")
        _ <- check(str(f, "snapshot").contains(snapshot), "another snapshot")
        _ <- check(str(f, "producer").contains(Job), "another producer")
        _ <- check(
          str(f, "policyVersion").contains(MatchScoringLabel.PolicyVersion),
          "another policyVersion"
        )
        _ <- check(
          str(f, "evidenceClass").exists(EvidenceClasses.contains),
          "the evidenceClass is not SYNTHETIC or REAL_SAMPLE_DERIVED"
        )
        d <- ordered(f("decisionRun"), DecisionRunMembers).toRight(
          "the decisionRun members are not exactly " + DecisionRunMembers.mkString(", ") +
            ", in this order"
        )
        decisionRunId <- str(d, "runId")
          .flatMap(s => RunId.parse(s).toOption)
          .filter(_ != runId)
          .toRight("decisionRun.runId is not a RunId other than the queue run's")
        _ <- check(str(d, "snapshot").contains(snapshot), "decisionRun.snapshot differs")
        _ <- check(
          str(d, "runDir").exists(safeRunDir),
          "decisionRun.runDir is not an absolute path under the run-path rule"
        )
        _ <- check(
          d.get("completionSha256").flatMap(StrictJson.textHash).isDefined,
          "decisionRun.completionSha256 is not a SHA-256"
        )
        entry <- Some(f("files"))
          .collect { case WireValue.WArray(Vector(one)) => one }
          .flatMap(StrictJson.exactly(_, Set("path", "bytes", "sha256")))
          .toRight("the completion lists no single items file")
        _ <- check(
          entry.get("path").flatMap(StrictJson.string).contains(ItemsPath),
          "the listed path is not " + ItemsPath
        )
        records <- StrictJson.count(f("records")).toRight("records is not a count")
        counts <- ordered(f("counts"), Counters.Catalog)
          .flatMap { c =>
            val read = Counters.Catalog.map(n => StrictJson.count(c(n)))
            if (read.forall(_.isDefined)) Some(Counters.Catalog.zip(read.flatten).toMap) else None
          }
          .toRight(
            "the counts members are not exactly the seven queue counters, in catalog order, " +
              "each a count"
          )
        _ <- check(
          str(f, "baseCommit").exists(_.matches("[0-9a-f]{40}")),
          "the baseCommit is not 40 lowercase hex characters"
        )
        items <- itemsOf(runDir, entry, records)
        _ <- check(items.forall(_.provenance.runId == runId), "an item names another queue run")
        _ <- check(
          items.forall(_.decisionRunId == decisionRunId),
          "an item names another decision run than the completion's decisionRun"
        )
        _ <- countsAgree(counts, items, records)
      } yield items
    } catch { case NonFatal(e) => Left("a read failed: " + e.getClass.getSimpleName) }

  /** Step (5) of `openQueue`: the one items file against its listing, and `records`. */
  private def itemsOf(
      runDir: Path,
      entry: Map[String, WireValue],
      records: Long
  ): Either[String, Vector[PairReviewQueueItem]] = {
    val bytes = entry.get("bytes").flatMap(StrictJson.count)
    val sha = entry.get("sha256").flatMap(StrictJson.textHash)
    val content = Files.readAllBytes(runDir.resolve(ItemsPath))
    if (!bytes.contains(content.length.toLong)) Left("the items file has another size")
    else if (!sha.contains(DecisionRunGate.sha256Of(content)))
      Left("the items file has another SHA-256")
    else if (content.nonEmpty && content.last != 0x0a) Left("bytes after the last LF")
    else {
      val decoded = DecisionRunGate.splitLines(content).map(PairReviewQueueItem.readLine)
      if (decoded.exists(_.isLeft)) Left("an item line does not decode")
      else if (records != decoded.size.toLong) Left("records differs")
      else Right(decoded.collect { case Right(i) => i })
    }
  }

  /** Step (7) of `openQueue`: the counts the writer recorded, recomputed from the items (the
    * writer's own mapping from kind and reason to counter).
    */
  private def countsAgree(
      counts: Map[String, Long],
      items: Vector[PairReviewQueueItem],
      records: Long
  ): Either[String, Unit] = {
    def counted(p: PairReviewQueueItem => Boolean): Long = items.count(p).toLong
    val expected = Vector(
      Counters.ItemsPairConflict -> counted(_.kind == PairReviewKind.PairConflict),
      Counters.ItemsPairUnresolved -> counted(_.kind == PairReviewKind.PairUnresolved),
      Counters.ReasonIdentifierConflict -> counted(
        _.queueReason == PairQueueReason.IdentifierConflict
      ),
      Counters.ReasonIdentifierNameNotComparable -> counted(
        _.queueReason == PairQueueReason.IdentifierNameNotComparable
      ),
      Counters.ReasonEvidenceInsufficient -> counted(
        _.queueReason == PairQueueReason.EvidenceInsufficient
      ),
      Counters.DecisionsRead -> (counts(Counters.DecisionsNotQueued) + records)
    )
    expected.find { case (n, v) => counts(n) != v } match {
      case Some((n, v)) =>
        Left(
          "the counts differ from the items: " + n + " is " + counts(n) + ", the items give " + v
        )
      case None => Right(())
    }
  }
}
