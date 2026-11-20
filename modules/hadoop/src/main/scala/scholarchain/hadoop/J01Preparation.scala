package scholarchain.hadoop

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.charset.StandardCharsets

import org.apache.hadoop.io.Text

import scholarchain.domain.{Enc, IdHash, RunId, UnsignedUtf8, WireJson, WireValue, WorkRecord}

// J01-ONLY preparation of nested, authored-work cutoffs of ONE source XML (work order
// P4-P3-J01-SYNTH-01). SYNTHETIC evidence only: any other evidence class is withheld before a
// byte is read. Nothing here changes J01, J07, J08 or DblpLocalMain, and the module's Hadoop jobs
// are not touched. The pieces below are pure and in-process, so a unit test is cheap.
//
// Contract, in order:
//
//  1. TRAVERSAL. The whole source is planned with the real `FramingPlanner` (so a source with no
//     closing root is refused as incomplete) and then read range by range with the real
//     `FramedRecordReader`. Each range gets its own `DblpRecordExtractor`, as a map task does, but
//     every extractor shares ONE `ExtractionContext` (one producer, snapshot and run ID), so the
//     provenance of a work does not depend on where its record lies. Ranges may be processed in
//     any order (`PrepSeams.rangeOrder`): an occurrence's ordinal is its rank by source byte
//     offset, never its arrival.
//  2. EQUALITY. The value of an accepted occurrence is exactly `WorkRecord.write(work)`, the value
//     the J01 mapper emits under the key `ExtractOutputs.workKey(work)`. The source frame's byte
//     offset, length and hash are a SIDECAR (`SourceOccurrence`), never part of that value.
//  3. RECONCILIATION. Each work key's values go through `SortedGroupValues`, the buffer the J01
//     reducer uses, with the J01 reducer's rule: one distinct value is published and byte-equal
//     repeats count DUPLICATE; several distinct values are a conflict, nothing is published for
//     the key, no winner is chosen, and the group counts CONFLICT. Rejected occurrences never
//     enter a work group, so a rejected frame can never represent a key.
//  4. MEMBERSHIP. Only after the traversal is complete (selection is a function of the complete
//     occurrence vector, so no early stop is possible) the authored-eligible works are the
//     published groups with at least one author. Zero-author (editor-only) works and conflicted
//     keys are never eligible. A cutoff N takes the first N eligible IDs in unsigned UTF-8 order.
//     A cutoff larger than the eligible set is a SHORTFALL: nothing is padded and completion is
//     withheld. The representative of a work is its earliest accepted occurrence.
//  5. PROJECTION. A cutoff's XML is the source prefix (every byte before the first record), the
//     representative frames in original source order each followed by one LF, then the source
//     suffix (from the root's end tag to the end). Comments or whitespace between the source's
//     records are not carried. Membership bytes are the sorted IDs, one LF after each.
//  6. REPLAY. Every projection is run through the same J01 steps (planning, reading, extraction,
//     reconciliation) under the same context, and must reproduce the exact membership, the same
//     frame hashes in order, and for every work the representative's exact work line.
//  7. COMPLETION. Only when every check holds, and no abort was injected or observed, a
//     [[PrepReceipt]] exists. It is separate from any J01 run completion. Otherwise the outcome is
//     [[PrepWithheld]] with a reason, and no projection or receipt is returned.
//
// Hadoop is not started. Which assertions need a real Hadoop run is recorded in the specs.

/** Versions and fixed labels of the preparation. */
object J01Preparation {

  /** The version of these rules, written to the receipt. */
  val Version = "j01-prep-v1"

  /** The receipt schema. */
  val CompletionSchema = "j01-prep-completion-v1"

  /** The membership rule: authored-eligible works, first N by unsigned UTF-8 ID. */
  val MembershipRule = "authored-eligible-unsigned-utf8-first-n-v1"

  /** The projection rule: prefix, representative frames in source order each plus LF, suffix. */
  val ProjectionRule = "representative-frames-source-order-lf-v1"

  private val CutoffName = "[a-z0-9][a-z0-9-]*".r

  private def sha(bytes: Array[Byte]): String = IdHash.hex(IdHash.sha256(bytes))

  private def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  /** Runs the preparation. It never throws for a problem with the input. */
  def prepare(request: PrepRequest, seams: PrepSeams = PrepSeams.production): PrepOutcome =
    run(request, seams) match {
      case Left(stopped)    => stopped
      case Right(completed) => completed
    }

  private def withheld(
      reason: PrepWithheldReason,
      detail: String,
      observed: PrepObserved = PrepObserved.none
  ): PrepWithheld = PrepWithheld(reason, detail, observed)

  private def validate(request: PrepRequest): Either[PrepWithheld, Unit] = {
    val counts = request.cutoffs.map(_.count)
    val names = request.cutoffs.map(_.name)
    if (request.evidenceClass != EvidenceClass.Synthetic)
      Left(
        withheld(
          PrepWithheldReason.EvidenceClassNotApproved,
          "only SYNTHETIC evidence is approved for this preparation"
        )
      )
    else if (request.cutoffs.isEmpty)
      Left(withheld(PrepWithheldReason.InvalidRequest, "at least one cutoff is required"))
    else if (!names.forall(n => CutoffName.matches(n)) || names.distinct.size != names.size)
      Left(withheld(PrepWithheldReason.InvalidRequest, "cutoff names must be unique tokens"))
    else if (counts.exists(_ <= 0) || counts.zip(counts.drop(1)).exists { case (a, b) => a >= b })
      Left(
        withheld(
          PrepWithheldReason.InvalidRequest,
          "cutoff counts must be positive and strictly increasing (nested)"
        )
      )
    else if (request.splitBytes <= 0L)
      Left(withheld(PrepWithheldReason.InvalidRequest, "the split size must be positive"))
    else if (request.maxGroupValues <= 0)
      Left(withheld(PrepWithheldReason.InvalidRequest, "maxGroupValues must be positive"))
    else
      DblpInput.codecOf(request.sourceName) match {
        case Right(InputCodec.Plain) => Right(())
        case _                       =>
          Left(withheld(PrepWithheldReason.InvalidRequest, "only a plain, splittable XML source"))
      }
  }

  private def run(request: PrepRequest, seams: PrepSeams): Either[PrepWithheld, PrepCompleted] =
    for {
      _ <- validate(request)
      traversal <- J01Local.traverse(
        request.source,
        request.sourceName,
        request.snapshot,
        request.runId,
        request.framing,
        request.entities,
        request.records,
        request.splitBytes,
        seams
      )
      reconciled <- J01Reconciliation
        .reconcile(traversal.occurrences, request.maxGroupValues)
        .left
        .map(message =>
          withheld(
            PrepWithheldReason.ResourceBound,
            message,
            PrepObserved(traversal.occurrences.size, Some(traversal.plan.recordCount), None)
          )
        )
      result <- finish(request, traversal, reconciled)
    } yield result

  private def finish(
      request: PrepRequest,
      traversal: Traversal,
      reconciled: Reconciled
  ): Either[PrepWithheld, PrepCompleted] = {
    val occurrences = traversal.occurrences
    val groups = reconciled.groups
    val eligible: Vector[String] = UnsignedUtf8.sorted(groups.filter(_.eligible).map(_.workId))
    val observed =
      PrepObserved(occurrences.size, Some(traversal.plan.recordCount), Some(eligible.size))
    val counters = traversal.tally.merge(reconciled.tally)

    val shortfalls = request.cutoffs.filter(_.count > eligible.size)
    if (shortfalls.nonEmpty)
      Left(
        withheld(
          PrepWithheldReason.Shortfall,
          shortfalls
            .map(c => "cutoff " + c.name + " wants " + c.count + ", " + eligible.size + " eligible")
            .mkString("; "),
          observed
        )
      )
    else {
      val byOrdinal = occurrences.map(o => o.ordinal -> o).toMap
      val byId = groups.map(g => g.workId -> g).toMap
      val first = occurrences.head
      val suffixStart = lastIndexOf(
        request.source,
        utf8("</" + traversal.plan.header.rootKey)
      )
      val lastEnd = occurrences.map(o => o.offset + o.byteLength).max
      if (first.offset > Int.MaxValue.toLong || suffixStart < 0 || suffixStart < lastEnd)
        Left(withheld(PrepWithheldReason.CheckFailed, "the source wrapper is not found", observed))
      else {
        val prefixEnd = first.offset.toInt
        val suffix =
          java.util.Arrays.copyOfRange(request.source, suffixStart, request.source.length)
        val projections = request.cutoffs.map { cutoff =>
          J01Projection.project(
            request.source,
            prefixEnd,
            suffix,
            cutoff,
            eligible.take(cutoff.count),
            byId,
            byOrdinal
          )
        }
        val sourceChecks =
          J01Checks.source(traversal, reconciled, counters, eligible)
        val projectionChecks = projections.flatMap { projection =>
          J01Checks.projection(request, traversal, projection, byId, byOrdinal)
        }
        val checks = sourceChecks ++ projectionChecks
        val failed = checks.filterNot(_._2).map(_._1)
        if (failed.nonEmpty)
          Left(
            withheld(PrepWithheldReason.CheckFailed, "failed: " + failed.mkString(", "), observed)
          )
        else {
          val result = PrepResult(
            request.evidenceClass,
            request.snapshot,
            request.runId,
            request.source.length.toLong,
            sha(request.source),
            request.splitBytes,
            traversal.plan.ranges.map(_.start),
            traversal.plan.recordCount,
            traversal.plan.offsetBasis.wire,
            occurrences,
            groups,
            counters,
            eligible,
            projections,
            checks.map(_._1)
          )
          Right(PrepCompleted(result, J01Receipt.build(result)))
        }
      }
    }
  }

  private def lastIndexOf(bytes: Array[Byte], needle: Array[Byte]): Int = {
    var at = bytes.length - needle.length
    var found = -1
    while (found < 0 && at >= 0) {
      var i = 0
      while (i < needle.length && bytes(at + i) == needle(i)) i += 1
      if (i == needle.length) found = at
      at -= 1
    }
    found
  }
}

// ---- request, seams, outcome -------------------------------------------------------------------

/** One cutoff: `count` authored-eligible works, under a token `name`. */
final case class PrepCutoff(name: String, count: Int)

/** @param source
  *   the complete source bytes. Only a plain XML source is read: a `.gz` name is refused.
  * @param cutoffs
  *   nested: positive and strictly increasing counts, unique token names.
  * @param splitBytes
  *   the split size of the planning scan, as a J01 run parameter.
  * @param maxGroupValues
  *   the J01 reducer bound on distinct values of one work key.
  */
final case class PrepRequest(
    source: Array[Byte],
    sourceName: String,
    snapshot: String,
    runId: RunId,
    evidenceClass: EvidenceClass,
    cutoffs: Vector[PrepCutoff],
    splitBytes: Long,
    framing: FramingLimits = IngestBounds.framing,
    entities: EntityLimits = IngestBounds.entities,
    records: RecordLimits = IngestBounds.records,
    maxGroupValues: Int = PipelineBounds.design.maxGroupValues
)

/** What a seam may inject during the traversal. */
enum PrepAbort(val wire: String) {

  /** A resource limit or an external abort: the traversal did not finish. */
  case ResourceAbort extends PrepAbort("RESOURCE_ABORT")

  /** A kill was requested and no exit was confirmed. No completion may follow. */
  case KillUnconfirmed extends PrepAbort("KILL_UNCONFIRMED")
}

/** Test seams. `afterOccurrence` is called with the number of occurrences processed so far,
  * counted across ranges in processing order (so it equals the ordinal under the plan's order). A
  * `Some` stops the traversal. `rangeOrder` reorders the planned ranges before they are read.
  */
final case class PrepSeams(
    afterOccurrence: Int => Option[PrepAbort] = PrepSeams.never,
    rangeOrder: Vector[RecordRange] => Vector[RecordRange] = PrepSeams.planOrder
)

object PrepSeams {
  val never: Int => Option[PrepAbort] = _ => None
  val planOrder: Vector[RecordRange] => Vector[RecordRange] = identity
  val production: PrepSeams = PrepSeams()
}

/** Why completion is withheld. */
enum PrepWithheldReason(val wire: String) {
  case InvalidRequest extends PrepWithheldReason("INVALID_REQUEST")
  case EvidenceClassNotApproved extends PrepWithheldReason("EVIDENCE_CLASS_NOT_APPROVED")
  case FramingRefused extends PrepWithheldReason("FRAMING_REFUSED")

  /** The source ended inside a record or with its root open, or had no root. */
  case IncompleteTraversal extends PrepWithheldReason("INCOMPLETE_TRAVERSAL")
  case ResourceAbort extends PrepWithheldReason("RESOURCE_ABORT")
  case KillUnconfirmed extends PrepWithheldReason("KILL_UNCONFIRMED")
  case ResourceBound extends PrepWithheldReason("RESOURCE_BOUND")

  /** Fewer authored-eligible works than a cutoff asks for. Never padded. */
  case Shortfall extends PrepWithheldReason("SHORTFALL")
  case CheckFailed extends PrepWithheldReason("CHECK_FAILED")
}

/** Counts only, so a withheld outcome carries no projection that could be used by mistake. */
final case class PrepObserved(
    occurrencesRead: Int,
    plannedRecords: Option[Long],
    authoredEligible: Option[Int]
)

object PrepObserved {
  val none: PrepObserved = PrepObserved(0, None, None)
}

sealed trait PrepOutcome

/** Every check held. `receipt` is the separate preparation completion. */
final case class PrepCompleted(result: PrepResult, receipt: PrepReceipt) extends PrepOutcome

/** No completion exists. `detail` is a fixed description plus cutoff names and counts. */
final case class PrepWithheld(reason: PrepWithheldReason, detail: String, observed: PrepObserved)
    extends PrepOutcome

/** The serialized receipt, compact JSON in UTF-8, and its SHA-256 as 64 lowercase hex digits. */
final case class PrepReceipt(json: String, sha256: String)

// ---- occurrences and groups --------------------------------------------------------------------

/** What one framed record became. */
sealed trait OccurrenceOutcome {
  def tally: CounterTally
}

/** @param workKey
  *   the J01 map key, `ExtractOutputs.workKey(work)`.
  * @param workLine
  *   exactly `WorkRecord.write(work)`: the J01 equality value.
  */
final case class OccurrenceAccepted(
    workKey: String,
    workId: String,
    workLine: String,
    authorCount: Int,
    tally: CounterTally
) extends OccurrenceOutcome {

  /** The equality value as bytes. */
  def wireBytes: Array[Byte] = workLine.getBytes(StandardCharsets.UTF_8)
}

final case class OccurrenceRejected(
    reason: RejectReason,
    rejectLine: String,
    sourceKey: Option[String],
    tally: CounterTally
) extends OccurrenceOutcome

/** One framed source record. `offset`, `byteLength` and `frameSha256` (`sha256:<hex>`, over every
  * byte of the frame) are the sidecar: they are never part of the equality value.
  *
  * @param ordinal
  *   1-based rank by source byte offset.
  * @param partition
  *   the index of the planned range that holds the record.
  */
final case class SourceOccurrence(
    ordinal: Int,
    partition: Int,
    offset: Long,
    byteLength: Long,
    frameSha256: String,
    outcome: OccurrenceOutcome
)

/** One work key after reconciliation.
  *
  * @param occurrences
  *   accepted occurrences only, ascending.
  * @param variants
  *   the occurrences by distinct value, in order of each value's first occurrence.
  * @param authorCount
  *   of the published work, None when conflicted.
  * @param representative
  *   the earliest occurrence of a published work, None when conflicted.
  * @param publishedLine
  *   the published work line, None when conflicted.
  */
final case class WorkGroup(
    workId: String,
    occurrences: Vector[Int],
    variants: Vector[Vector[Int]],
    duplicateOccurrences: Int,
    authorCount: Option[Int],
    representative: Option[Int],
    publishedLine: Option[String]
) {
  def published: Boolean = variants.size == 1
  def conflicted: Boolean = variants.size > 1

  /** Published with at least one author. Editor-only works and conflicted keys are not. */
  def eligible: Boolean = published && authorCount.exists(_ > 0)
}

final case class Reconciled(groups: Vector[WorkGroup], tally: CounterTally)

/** The J01 reducer's work rule, over in-memory occurrences. It reuses `SortedGroupValues`, so the
  * distinct-value decision is the reducer's. The parity of its counters with a real J01 run is
  * asserted in `J01SynthHadoopSpec`, the only test that starts Hadoop.
  */
object J01Reconciliation {

  def reconcile(
      occurrences: Vector[SourceOccurrence],
      maxGroupValues: Int
  ): Either[String, Reconciled] = {
    val accepted: Vector[(Int, OccurrenceAccepted)] = occurrences.flatMap(o =>
      o.outcome match {
        case a: OccurrenceAccepted => Some((o.ordinal, a))
        case _                     => None
      }
    )
    val grouped = accepted.groupBy(_._2.workKey)
    type Built = Either[String, (WorkGroup, CounterTally)]
    val built = UnsignedUtf8.sorted(grouped.keys.toVector).map[Built] { key =>
      val members = grouped(key).sortBy(_._1)
      val buffer = new SortedGroupValues(maxGroupValues)
      val within = members.forall { case (_, a) => buffer.add(new Text(a.workLine)) }
      if (!within) Left("key " + key + " has more than " + maxGroupValues + " distinct values")
      else {
        val lines = members.map(_._2.workLine).distinct
        val variants = lines.map(line => members.collect { case (o, a) if a.workLine == line => o })
        val repeats = buffer.totalValues - buffer.distinctValues.toLong
        if (lines.size != buffer.distinctValues)
          Left("the distinct values of " + key + " disagree with the reducer buffer")
        else if (lines.size == 1)
          WorkRecord.read(lines.head) match {
            case Left(errors) => Left("a work line of " + key + ": " + errors.mkString("; "))
            case Right(work)  =>
              Right(
                (
                  WorkGroup(
                    work.workId.value,
                    members.map(_._1),
                    variants,
                    repeats.toInt,
                    Some(work.authors.size),
                    Some(members.head._1),
                    Some(lines.head)
                  ),
                  CounterTally.empty
                    .add(DblpCounters.Duplicate, repeats)
                    .add(DblpCounters.PublishedWorks)
                    .add(DblpCounters.PublishedMentions, work.authors.size.toLong)
                )
              )
          }
        else
          Right(
            (
              WorkGroup(
                members.head._2.workId,
                members.map(_._1),
                variants,
                repeats.toInt,
                None,
                None,
                None
              ),
              CounterTally.empty.add(DblpCounters.Duplicate, repeats).add(DblpCounters.Conflict)
            )
          )
      }
    }
    built.collectFirst { case Left(message) => message } match {
      case Some(message) => Left(message)
      case None          =>
        val rights = built.collect { case Right(pair) => pair }
        Right(
          Reconciled(
            rights.map(_._1),
            rights.foldLeft(CounterTally.empty)((tally, pair) => tally.merge(pair._2))
          )
        )
    }
  }
}

// ---- the traversal -----------------------------------------------------------------------------

private[hadoop] final case class Traversal(
    plan: FramingPlan,
    occurrences: Vector[SourceOccurrence],
    tally: CounterTally,
    rangesRead: Int
)

/** The J01 map side, in process: real planning, real range readers, one extraction context. */
private[hadoop] object J01Local {

  private def stop(
      reason: PrepWithheldReason,
      detail: String,
      read: Int,
      planned: Option[Long]
  ): PrepWithheld = PrepWithheld(reason, detail, PrepObserved(read, planned, None))

  private def planningStop(refusal: RunRefusal): PrepWithheld =
    refusal match {
      case FramingFailed(FramingReason.DocumentTruncated | FramingReason.NoRoot, _, _) =>
        stop(
          PrepWithheldReason.IncompleteTraversal,
          "the source ended before its root closed: " + refusal.code,
          0,
          None
        )
      case _ => stop(PrepWithheldReason.FramingRefused, refusal.code, 0, None)
    }

  private def occurrenceOf(
      partition: Int,
      record: FramedRecord,
      outcome: RecordOutcome
  ): SourceOccurrence =
    SourceOccurrence(
      0,
      partition,
      record.offset,
      record.byteLength,
      record.sha256,
      outcome match {
        case AcceptedRecord(work, _, tally) =>
          OccurrenceAccepted(
            ExtractOutputs.workKey(work),
            work.workId.value,
            WorkRecord.write(work),
            work.authors.size,
            tally
          )
        case RejectedRecord(reject, tally) =>
          OccurrenceRejected(reject.reason, RejectRecord.write(reject), reject.key, tally)
      }
    )

  def traverse(
      source: Array[Byte],
      sourceName: String,
      snapshot: String,
      runId: RunId,
      framing: FramingLimits,
      entities: EntityLimits,
      records: RecordLimits,
      splitBytes: Long,
      seams: PrepSeams
  ): Either[PrepWithheld, Traversal] =
    for {
      input <- DblpInput
        .open(sourceName, new ByteArrayInputStream(source))
        .left
        .map(planningStop)
      plan <- FramingPlanner
        .plan(input, framing, entities, splitBytes, None)
        .left
        .map(planningStop)
      context <- ExtractionContext
        .create(
          JobNames.Extract,
          snapshot,
          runId,
          plan.offsetBasis,
          plan.header.encoding,
          plan.entityTable,
          records
        )
        .left
        .map(_ => stop(PrepWithheldReason.InvalidRequest, "the snapshot must be a token", 0, None))
      traversal <- readRanges(source, plan, context, framing, seams)
    } yield traversal

  private def readRanges(
      source: Array[Byte],
      plan: FramingPlan,
      context: ExtractionContext,
      framing: FramingLimits,
      seams: PrepSeams
  ): Either[PrepWithheld, Traversal] = {
    val planned = Some(plan.recordCount)
    val found = Vector.newBuilder[SourceOccurrence]
    var processed = 0
    var rangesRead = 0
    var failure: Option[PrepWithheld] = None
    val ranges = seams.rangeOrder(plan.ranges).iterator
    while (failure.isEmpty && ranges.hasNext) {
      val range = ranges.next()
      val partition = plan.ranges.indexOf(range)
      val extractor = new DblpRecordExtractor(context)
      val reader =
        new FramedRecordReader(
          new ByteArrayInputStream(source),
          0L,
          plan.header,
          range,
          framing,
          -1L
        )
      var more = true
      while (failure.isEmpty && more)
        reader.next() match {
          case Left(refusal) =>
            failure = Some(
              stop(PrepWithheldReason.FramingRefused, refusal.code, processed, planned)
            )
          case Right(None)         => more = false
          case Right(Some(record)) =>
            found += occurrenceOf(partition, record, extractor.extract(record))
            processed += 1
            seams.afterOccurrence(processed) match {
              case Some(PrepAbort.ResourceAbort) =>
                failure = Some(
                  stop(
                    PrepWithheldReason.ResourceAbort,
                    "aborted after " + processed + " occurrences",
                    processed,
                    planned
                  )
                )
              case Some(PrepAbort.KillUnconfirmed) =>
                failure = Some(
                  stop(
                    PrepWithheldReason.KillUnconfirmed,
                    "a kill was requested and no exit was confirmed",
                    processed,
                    planned
                  )
                )
              case None => ()
            }
        }
      if (failure.isEmpty) rangesRead += 1
    }
    failure match {
      case Some(stopped) => Left(stopped)
      case None          =>
        val ordered = found.result().sortBy(_.offset).zipWithIndex.map { case (o, i) =>
          o.copy(ordinal = i + 1)
        }
        val tally =
          ordered.foldLeft(CounterTally.empty)((all, o) => all.merge(o.outcome.tally))
        if (
          ordered.size.toLong != plan.recordCount ||
          tally(DblpCounters.Input) != plan.recordCount ||
          rangesRead != plan.ranges.size
        )
          Left(
            stop(
              PrepWithheldReason.IncompleteTraversal,
              "not every planned record was read",
              ordered.size,
              planned
            )
          )
        else Right(Traversal(plan, ordered, tally, rangesRead))
    }
  }
}

// ---- projection --------------------------------------------------------------------------------

/** The sidecar of one projected frame: where it came from and where it now lies. */
final case class ProjectedFrame(
    workId: String,
    sourceOrdinal: Int,
    sourceOffset: Long,
    sourceLength: Long,
    sourceFrameSha256: String,
    projectedOffset: Long,
    projectedLength: Long
)

/** One cutoff's output. `ids` are in unsigned UTF-8 order. `frames` are in source order. */
final case class CutoffProjection(
    cutoff: PrepCutoff,
    ids: Vector[String],
    membership: Array[Byte],
    xml: Array[Byte],
    frames: Vector[ProjectedFrame]
) {
  def membershipSha256: String = IdHash.hex(IdHash.sha256(membership))
  def xmlSha256: String = IdHash.hex(IdHash.sha256(xml))
}

private[hadoop] object J01Projection {

  def membershipBytes(ids: Vector[String]): Array[Byte] =
    ids.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8)

  def project(
      source: Array[Byte],
      prefixEnd: Int,
      suffix: Array[Byte],
      cutoff: PrepCutoff,
      ids: Vector[String],
      groups: Map[String, WorkGroup],
      occurrences: Map[Int, SourceOccurrence]
  ): CutoffProjection = {
    val chosen = ids
      .map(id => occurrences(groups(id).representative.get))
      .sortBy(_.offset)
    val out = new ByteArrayOutputStream
    out.write(source, 0, prefixEnd)
    val frames = chosen.map { o =>
      val at = out.size.toLong
      out.write(source, o.offset.toInt, o.byteLength.toInt)
      out.write('\n')
      ProjectedFrame(
        o.outcome match {
          case a: OccurrenceAccepted => a.workId
          case _                     => ""
        },
        o.ordinal,
        o.offset,
        o.byteLength,
        o.frameSha256,
        at,
        o.byteLength
      )
    }
    out.write(suffix, 0, suffix.length)
    CutoffProjection(cutoff, ids, membershipBytes(ids), out.toByteArray, frames)
  }
}

// ---- checks ------------------------------------------------------------------------------------

/** The checks that gate completion. Each is a named boolean, and all must hold. */
private[hadoop] object J01Checks {

  private def sha(bytes: Array[Byte]): String = IdHash.hex(IdHash.sha256(bytes))

  def source(
      traversal: Traversal,
      reconciled: Reconciled,
      counters: CounterTally,
      eligible: Vector[String]
  ): Vector[(String, Boolean)] = {
    val groups = reconciled.groups
    val acceptedOccurrences =
      traversal.occurrences.count(_.outcome.isInstanceOf[OccurrenceAccepted])
    val rejectedOccurrences = traversal.occurrences.size - acceptedOccurrences
    val published = groups.filter(_.published)
    val conflictVariants = groups.filter(_.conflicted).map(_.variants.size.toLong).sum
    Vector(
      "traversal-complete" -> (traversal.occurrences.size.toLong == traversal.plan.recordCount &&
        traversal.rangesRead == traversal.plan.ranges.size),
      "ordinals-contiguous-by-offset" -> (traversal.occurrences.map(_.ordinal) ==
        (1 to traversal.occurrences.size).toVector &&
        traversal.occurrences.map(_.offset) == traversal.occurrences.map(_.offset).sorted),
      "input-equals-accepted-plus-rejected" ->
        (counters(DblpCounters.Input) ==
          counters(DblpCounters.Accepted) + counters(DblpCounters.Rejected)),
      "occurrence-counts-match-counters" ->
        (counters(DblpCounters.Accepted) == acceptedOccurrences.toLong &&
          counters(DblpCounters.Rejected) == rejectedOccurrences.toLong),
      "accepted-equals-published-plus-conflict-variants-plus-duplicates" ->
        (counters(DblpCounters.Accepted) == counters(DblpCounters.PublishedWorks) +
          conflictVariants + counters(DblpCounters.Duplicate)),
      "group-occurrences-equal-accepted" ->
        (groups.map(_.occurrences.size.toLong).sum == counters(DblpCounters.Accepted)),
      "published-works-equal-published-groups" ->
        (published.size.toLong == counters(DblpCounters.PublishedWorks)),
      "published-mentions-equal-published-authors" ->
        (published.flatMap(_.authorCount).map(_.toLong).sum ==
          counters(DblpCounters.PublishedMentions)),
      "conflict-counter-equals-conflicted-groups" ->
        (groups.count(_.conflicted).toLong == counters(DblpCounters.Conflict)),
      "eligible-ids-unique-sorted-published-authored" ->
        (eligible.distinct.size == eligible.size && UnsignedUtf8.isStrictlyAscending(eligible) &&
          eligible.toSet == groups.filter(_.eligible).map(_.workId).toSet),
      "representatives-are-earliest-accepted-occurrence" ->
        groups.forall(g => g.representative == g.occurrences.headOption.filter(_ => g.published))
    )
  }

  def projection(
      request: PrepRequest,
      traversal: Traversal,
      projection: CutoffProjection,
      groups: Map[String, WorkGroup],
      occurrences: Map[Int, SourceOccurrence]
  ): Vector[(String, Boolean)] = {
    val name = projection.cutoff.name
    val replay = J01Local
      .traverse(
        projection.xml,
        request.sourceName,
        request.snapshot,
        request.runId,
        request.framing,
        request.entities,
        request.records,
        request.splitBytes,
        PrepSeams.production
      )
      .toOption
    val reconciled = replay.flatMap(r =>
      J01Reconciliation.reconcile(r.occurrences, request.maxGroupValues).toOption
    )
    val replayIds: Option[Vector[String]] =
      reconciled.map(r => UnsignedUtf8.sorted(r.groups.filter(_.published).map(_.workId)))
    val replayCounters = replay.zip(reconciled).map { case (t, r) => t.tally.merge(r.tally) }
    val replayLines: Option[Map[String, String]] = reconciled.map(r =>
      r.groups.flatMap(g => g.publishedLine.map(line => g.workId -> line)).toMap
    )
    Vector(
      s"$name:selection-size" -> (projection.ids.size == projection.cutoff.count),
      s"$name:frames-hash-to-recorded-sha" ->
        projection.frames.forall(f =>
          "sha256:" + sha(
            java.util.Arrays.copyOfRange(
              request.source,
              f.sourceOffset.toInt,
              (f.sourceOffset + f.sourceLength).toInt
            )
          ) == f.sourceFrameSha256
        ),
      s"$name:frames-in-source-order" ->
        (projection.frames.map(_.sourceOffset) == projection.frames.map(_.sourceOffset).sorted),
      s"$name:replay-traversal-complete" -> replay.isDefined,
      s"$name:replay-membership-exact" -> (replayIds.contains(projection.ids) &&
        replayIds
          .map(J01Projection.membershipBytes)
          .exists(java.util.Arrays.equals(_, projection.membership))),
      s"$name:replay-frames-same-order-and-hash" ->
        replay.exists(
          _.occurrences.map(_.frameSha256) == projection.frames.map(_.sourceFrameSha256)
        ),
      s"$name:replay-offsets-match-sidecar" ->
        replay.exists(
          _.occurrences.map(_.offset) == projection.frames.map(_.projectedOffset)
        ),
      s"$name:replay-no-reject-no-conflict-no-duplicate" ->
        replayCounters.exists(c =>
          c(DblpCounters.Rejected) == 0L && c(DblpCounters.Conflict) == 0L &&
            c(DblpCounters.Duplicate) == 0L &&
            c(DblpCounters.Input) == projection.cutoff.count.toLong
        ),
      s"$name:replay-work-lines-equal-source-representatives" ->
        replayLines.exists(lines =>
          projection.ids.forall(id => lines.get(id) == groups(id).publishedLine)
        ),
      s"$name:representatives-are-source-frames" ->
        projection.frames.forall(f =>
          occurrences.get(f.sourceOrdinal).exists(o =>
            o.offset == f.sourceOffset &&
              groups.get(f.workId).exists(_.representative.contains(o.ordinal))
          )
        )
    )
  }
}

// ---- result and receipt ------------------------------------------------------------------------

/** What a completed preparation holds. The occurrences, groups and counters are the source's,
  * before any cutoff.
  */
final case class PrepResult(
    evidenceClass: EvidenceClass,
    snapshot: String,
    runId: RunId,
    sourceBytes: Long,
    sourceSha256: String,
    splitBytes: Long,
    rangeStarts: Vector[Long],
    plannedRecords: Long,
    offsetBasis: String,
    occurrences: Vector[SourceOccurrence],
    groups: Vector[WorkGroup],
    counters: CounterTally,
    eligibleIds: Vector[String],
    cutoffs: Vector[CutoffProjection],
    checks: Vector[String]
)

/** Receipt schema `j01-prep-completion-v1`. One compact JSON object, no clock, host or path, so it
  * is a pure function of the source bytes and the request. Fields, in order:
  *
  * `schema`, `preparationVersion`, `membershipRule`, `projectionRule`, `status` (`COMPLETE`),
  * `evidenceClass`, `snapshot`, `runId`, `producerJob`, `policyVersion`; `source` (`bytes`,
  * `sha256`, `offsetBasis`); `traversal` (`complete`, `splitBytes`, `rangeStarts`,
  * `plannedRecords`, `readRecords`); `counters` (INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT,
  * PUBLISHED_WORKS, PUBLISHED_MENTIONS); `groups` (`workGroups`, `distinctVariants`,
  * `duplicateOccurrences`, `conflictGroups`, `publishedWorks`, `authoredEligible`,
  * `zeroAuthorPublished`); `cutoffs`, one per cutoff (`name`, `count`, `ids`, `membershipSha256`,
  * `xmlSha256`, `xmlBytes`, and `frames` with `workId`, `sourceOrdinal`, `sourceOffset`,
  * `sourceLength`, `sourceFrameSha256`, `projectedOffset`, `projectedLength`); `checks`, the names
  * of every check that passed.
  */
private[hadoop] object J01Receipt {

  def build(result: PrepResult): PrepReceipt = {
    val c = result.counters
    def counter(name: CounterName): (String, WireValue) = name.name -> Enc.long(c(name))
    val groups = result.groups
    val json = WireJson.render(
      Enc.obj(
        "schema" -> Enc.str(J01Preparation.CompletionSchema),
        "preparationVersion" -> Enc.str(J01Preparation.Version),
        "membershipRule" -> Enc.str(J01Preparation.MembershipRule),
        "projectionRule" -> Enc.str(J01Preparation.ProjectionRule),
        "status" -> Enc.str("COMPLETE"),
        "evidenceClass" -> Enc.str(result.evidenceClass.wire),
        "snapshot" -> Enc.str(result.snapshot),
        "runId" -> Enc.str(result.runId.value),
        "producerJob" -> Enc.str(JobNames.Extract),
        "policyVersion" -> Enc.str(DblpFieldAssembly.PolicyVersion),
        "source" -> Enc.obj(
          "bytes" -> Enc.long(result.sourceBytes),
          "sha256" -> Enc.str(result.sourceSha256),
          "offsetBasis" -> Enc.str(result.offsetBasis)
        ),
        "traversal" -> Enc.obj(
          "complete" -> Enc.bool(true),
          "splitBytes" -> Enc.long(result.splitBytes),
          "rangeStarts" -> Enc.array(result.rangeStarts)(Enc.long),
          "plannedRecords" -> Enc.long(result.plannedRecords),
          "readRecords" -> Enc.long(result.occurrences.size.toLong)
        ),
        "counters" -> Enc.obj(
          counter(DblpCounters.Input),
          counter(DblpCounters.Accepted),
          counter(DblpCounters.Rejected),
          counter(DblpCounters.Duplicate),
          counter(DblpCounters.Conflict),
          counter(DblpCounters.PublishedWorks),
          counter(DblpCounters.PublishedMentions)
        ),
        "groups" -> Enc.obj(
          "workGroups" -> Enc.int(groups.size),
          "distinctVariants" -> Enc.int(groups.map(_.variants.size).sum),
          "duplicateOccurrences" -> Enc.int(groups.map(_.duplicateOccurrences).sum),
          "conflictGroups" -> Enc.int(groups.count(_.conflicted)),
          "publishedWorks" -> Enc.int(groups.count(_.published)),
          "authoredEligible" -> Enc.int(result.eligibleIds.size),
          "zeroAuthorPublished" -> Enc.int(groups.count(g => g.published && !g.eligible))
        ),
        "cutoffs" -> Enc.array(result.cutoffs) { p =>
          Enc.obj(
            "name" -> Enc.str(p.cutoff.name),
            "count" -> Enc.int(p.cutoff.count),
            "ids" -> Enc.strings(p.ids),
            "membershipSha256" -> Enc.str(p.membershipSha256),
            "xmlSha256" -> Enc.str(p.xmlSha256),
            "xmlBytes" -> Enc.int(p.xml.length),
            "frames" -> Enc.array(p.frames) { f =>
              Enc.obj(
                "workId" -> Enc.str(f.workId),
                "sourceOrdinal" -> Enc.int(f.sourceOrdinal),
                "sourceOffset" -> Enc.long(f.sourceOffset),
                "sourceLength" -> Enc.long(f.sourceLength),
                "sourceFrameSha256" -> Enc.str(f.sourceFrameSha256),
                "projectedOffset" -> Enc.long(f.projectedOffset),
                "projectedLength" -> Enc.long(f.projectedLength)
              )
            }
          )
        },
        "checks" -> Enc.strings(result.checks)
      )
    )
    PrepReceipt(
      json,
      IdHash.hex(IdHash.sha256(json.getBytes(StandardCharsets.UTF_8)))
    )
  }
}
