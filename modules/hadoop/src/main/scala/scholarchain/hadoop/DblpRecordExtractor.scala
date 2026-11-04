package scholarchain.hadoop

import scholarchain.domain.{Limits, RunId, SourceType, Text, Venue, WorkRecord}

/** The run values a record's outcome depends on. None of them is a path, clock or host value. Build
  * one with [[ExtractionContext.create]].
  */
final class ExtractionContext private (
    val job: String,
    val snapshot: String,
    val runId: RunId,
    val offsetBasis: OffsetBasis,
    val encoding: DocumentEncoding,
    val entityTable: EntityTable,
    val limits: RecordLimits
)

object ExtractionContext {

  /** The name of the job these records belong to. */
  val ExtractJob = "DblpExtractJob"

  /** Left when `job` or `snapshot` is not a token. Checking here keeps a bad run parameter from
    * becoming one schema failure per record.
    */
  def create(
      job: String,
      snapshot: String,
      runId: RunId,
      offsetBasis: OffsetBasis,
      encoding: DocumentEncoding,
      entityTable: EntityTable,
      limits: RecordLimits
  ): Either[String, ExtractionContext] =
    if (job == null || !Text.isToken(job)) Left("job must be a token")
    else if (snapshot == null || !Text.isToken(snapshot)) Left("snapshot must be a token")
    else
      Right(
        new ExtractionContext(job, snapshot, runId, offsetBasis, encoding, entityTable, limits)
      )
}

/** The result of one framed record. Exactly one of these exists per record, which is what makes
  * `INPUT = ACCEPTED + REJECTED` hold.
  */
sealed trait RecordOutcome {
  def tally: CounterTally
}

final case class AcceptedRecord(work: WorkRecord, venue: Option[Venue], tally: CounterTally)
    extends RecordOutcome

final case class RejectedRecord(reject: RejectRecord, tally: CounterTally) extends RecordOutcome

/** Turns one framed record into an accepted work or a counted reject. Create one per task: it holds
  * the task's parser. Only this class counts rejects: the planner sees the same records and counts
  * none, so nothing is counted twice.
  *
  * The checks run in a fixed order, so a record that fails several gets a stable reason:
  *   1. `RECORD_TOO_LARGE`: the bytes are incomplete, so nothing else can run.
  *   1. `FORBIDDEN_DOCTYPE`, then `MALFORMED_XML`, from the scanner's marks. No parser sees these.
  *   1. `UNKNOWN_TOP_LEVEL_ELEMENT`, then `UNSUPPORTED_RECORD_TYPE`, from the tag alone.
  *   1. `UNRESOLVED_ENTITY` and `TOO_MANY_ENTITY_REFS`, from the rewrite pass.
  *   1. `MALFORMED_XML`, from the parser.
  *   1. The field rules of [[DblpFieldAssembly]], in table order.
  *
  * R1 is checked from the tag, so an unsupported record is counted as what it is even if its body
  * would fail. A reject is a pure function of the record and the context.
  */
final class DblpRecordExtractor(context: ExtractionContext) {
  private val parser = new DblpRecordParser
  private val rewriter =
    new EntityRewriter(
      context.entityTable,
      context.encoding,
      context.limits.maxEntityRefsPerRecord
    )
  private val assembly = AssemblyContext(context.job, context.snapshot, context.runId)

  private def excerptOf(record: FramedRecord): String = {
    val length = Math.min(record.retained.length, context.limits.maxRejectExcerptBytes)
    new String(record.retained, 0, length, context.encoding.charset)
  }

  private def boundedKey(key: Option[String]): Option[String] =
    key.filter(k => k.length <= Limits.MaxTokenLength && Text.isWellFormed(k))

  // Best effort: the record is already rejected, and an unreadable key is simply not known. The
  // rewritten bytes are preferred, because an entity in the key is valid only after the rewrite.
  private def keyHint(record: FramedRecord): Option[String] =
    parser.startTagKey(
      rewriter.rewrite(record.retained).getOrElse(record.retained),
      context.encoding
    )

  private def rejected(
      reason: RejectReason,
      record: FramedRecord,
      key: Option[String],
      tally: CounterTally
  ): RecordOutcome =
    RejectRecord.create(
      reason,
      context.job,
      SourceType.Dblp,
      context.snapshot,
      context.runId,
      context.offsetBasis,
      record.offset,
      record.byteLength,
      record.sha256,
      excerptOf(record),
      record.tag.filter(tag => tag.nonEmpty && !Text.isBlank(tag) && Text.isWellFormed(tag)),
      boundedKey(key)
    ) match {
      case Right(reject) => RejectedRecord(reject, DblpRecordExtractor.rejectTally(reason, tally))
      // Every field above is validated or derived by this class, so this is a defect, and a run
      // must not continue past a record it cannot account for.
      case Left(errors) =>
        throw new IllegalStateException("reject-v1 failed validation: " + errors.mkString("; "))
    }

  private def parsedRecord(record: FramedRecord, base: CounterTally): RecordOutcome =
    rewriter.rewrite(record.retained) match {
      case Left(RewriteRefusal.UnresolvedEntity) =>
        rejected(RejectReason.UnresolvedEntity, record, keyHint(record), base)
      case Left(RewriteRefusal.TooManyEntityRefs) =>
        rejected(RejectReason.TooManyEntityRefs, record, keyHint(record), base)
      case Right(bytes) =>
        parser.parse(bytes, context.encoding) match {
          case Left(ParseFailure.Doctype) =>
            rejected(RejectReason.ForbiddenDoctype, record, keyHint(record), base)
          case Left(ParseFailure.Malformed) =>
            rejected(RejectReason.MalformedXml, record, keyHint(record), base)
          case Right(parsed) => assembled(record, parsed, base)
        }
    }

  private def assembled(
      record: FramedRecord,
      parsed: ParsedRecord,
      base: CounterTally
  ): RecordOutcome = {
    val links = LinkInspection.of(parsed.links)
    val tally = base.merge(links.tally)
    DblpFieldAssembly.assemble(parsed, assembly, links) match {
      case Left(reason) => rejected(reason, record, parsed.key, tally)
      case Right(done)  =>
        AcceptedRecord(
          done.work,
          done.venue,
          tally.merge(done.tally).add(DblpCounters.Accepted)
        )
    }
  }

  /** The outcome of one record. It throws only on a defect in this code: every problem with the
    * input is a reject.
    */
  def extract(record: FramedRecord): RecordOutcome = {
    val base = CounterTally.empty.add(DblpCounters.Input)
    val tally = record.tag
      .filter(DblpRecordTypes.Listed.contains)
      .fold(base)(tag => base.add(DblpCounters.recordType(tag)))
    def reject(reason: RejectReason) = rejected(reason, record, keyHint(record), tally)
    if (record.oversize) reject(RejectReason.RecordTooLarge)
    else if (record.forbiddenDoctype) reject(RejectReason.ForbiddenDoctype)
    else if (record.frameMismatch) reject(RejectReason.MalformedXml)
    else
      record.tag match {
        case Some(tag) if DblpRecordTypes.Accepted.contains(tag)    => parsedRecord(record, tally)
        case Some(tag) if DblpRecordTypes.Unsupported.contains(tag) =>
          reject(RejectReason.UnsupportedRecordType)
        case _ => reject(RejectReason.UnknownTopLevelElement)
      }
  }
}

private object DblpRecordExtractor {
  def rejectTally(reason: RejectReason, tally: CounterTally): CounterTally = {
    val counted = tally.add(DblpCounters.Rejected).add(DblpCounters.reject(reason))
    reason match {
      case RejectReason.MissingKey    => counted.add(DblpCounters.MissingKey)
      case RejectReason.SchemaFailure => counted.add(DblpCounters.SchemaFailure)
      case _                          => counted
    }
  }
}
