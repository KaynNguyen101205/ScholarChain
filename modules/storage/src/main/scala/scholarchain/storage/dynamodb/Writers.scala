package scholarchain.storage.dynamodb

import scholarchain.storage.common.*

/** Shared attribute names of every storage item. */
object CommonAttributes {

  /** The record schema of the item, for example `run-ledger-v1`. Readers reject other values. */
  val RecordType = "recordType"

  /** SHA-256 over the canonical JSON of the item's identity payload: the fields that define what
    * the item says. Timestamps, versions and TTL are not in it, so a replay compares equal.
    */
  val ContentHash = "contentHash"
}

/** Writes correctness-sensitive items create-only and decides replays by reading back.
  *
  *   - Put with `attribute_not_exists(pk)` applied: Created.
  *   - Condition failed and `refuseExisting` gives a reason for the stored item: Rejected, whatever
  *     its hash (for example an expired QuerySession that readers treat as absent).
  *   - Condition failed and the stored `contentHash` equals the new one: Unchanged (identical
  *     replay, or this load's own write after a lost acknowledgement).
  *   - Condition failed and the hash differs: Rejected. The stored item is never overwritten.
  *   - Invalid item or a permanent store failure: Rejected. Retryable failures past the bound:
  *     Failed.
  */
final class ConditionalItemWriter(port: ConditionalTablePort, table: String, retrier: Retrier) {

  def createOnly(item: Item, refuseExisting: Item => Option[String] = _ => None): ItemResult = {
    val problems = ItemLimits.problems(item) ++
      Option.when(item.string(CommonAttributes.ContentHash).forall(h => !ContentHash.isValid(h)))(
        "item needs a valid " + CommonAttributes.ContentHash
      )
    if (problems.nonEmpty)
      ItemResult(item.keyText, ItemOutcome.Rejected(problems.mkString("; ")), 0)
    else {
      val key = item.key.get
      val hash = item.string(CommonAttributes.ContentHash).get
      val run = retrier.run { _ =>
        port.putItem(table, item, Condition.AttributeNotExists(KeySchema.PartitionKey)).flatMap {
          case WriteAck.Applied         => Right(ItemOutcome.Created)
          case WriteAck.ConditionFailed =>
            port.getItem(table, key).flatMap {
              case None =>
                Left(
                  StoreFailure.transient("condition failed for " + key + " but no item is readable")
                )
              case Some(existing) if refuseExisting(existing).isDefined =>
                Right(ItemOutcome.Rejected(refuseExisting(existing).get))
              case Some(existing) if existing.string(CommonAttributes.ContentHash).contains(hash) =>
                Right(ItemOutcome.Unchanged)
              case Some(existing) =>
                Right(
                  ItemOutcome.Rejected(
                    "conflict: " + key + " already holds contentHash " +
                      existing
                        .string(CommonAttributes.ContentHash)
                        .getOrElse("<none>") + ", not " + hash
                  )
                )
            }
        }
      }
      ItemResult(key.toString, Writers.finalOutcome(run), run.attempts)
    }
  }

  /** A compare-and-set transition of one item.
    *
    * Each attempt reads the item, then: if `isDone` holds the item already shows the requested
    * change, so the result is Unchanged; if `refuse` returns a reason the result is Rejected;
    * otherwise the attempt updates with `condition` built from what it read. A false condition
    * means a concurrent change, so the next attempt reads again and decides afresh.
    */
  def compareAndSet(key: ItemKey)(
      isDone: Item => Boolean,
      refuse: Item => Option[String],
      condition: Item => Condition,
      set: Item => Map[String, AttrValue]
  ): ItemResult = {
    val run = retrier.run { _ =>
      port.getItem(table, key).flatMap {
        case None                             => Right(ItemOutcome.Rejected("no item at " + key))
        case Some(current) if isDone(current) => Right(ItemOutcome.Unchanged)
        case Some(current)                    =>
          refuse(current) match {
            case Some(reason) => Right(ItemOutcome.Rejected(reason))
            case None         =>
              port.updateItem(table, key, set(current), condition(current)).flatMap {
                case WriteAck.Applied         => Right(ItemOutcome.Created)
                case WriteAck.ConditionFailed =>
                  Left(StoreFailure.transient("concurrent change at " + key + "; reading again"))
              }
          }
      }
    }
    ItemResult(key.toString, Writers.finalOutcome(run), run.attempts)
  }
}

private[dynamodb] object Writers {
  def finalOutcome(run: RetryResult[ItemOutcome]): ItemOutcome =
    run.result match {
      case Right(o)                                                      => o
      case Left(f) if f.failureClass == FailureClass.PermanentValidation =>
        ItemOutcome.Rejected(f.toString)
      case Left(f) => ItemOutcome.Failed(f)
    }
}

/** The result of driving one batch to completion. */
final case class BatchResult(
    results: Vector[ItemResult],
    calls: Int,
    stopReason: Option[StopReason]
) {
  def counts: WriteCounts = WriteCounts.of(results)
}

/** Drives an unconditional batch put to completion: resends `UnprocessedItems` under the bounded
  * retry policy (its backoff applies between resends), and reports every item still unprocessed at
  * the bound as Failed. A batch that breaks a documented rule (more than 25 requests, two requests
  * for one item, an oversized item) is Rejected whole before any call.
  *
  * Because a batch put overwrites and carries no condition, an accepted item is counted Created
  * even when it replaced an identical item. Use it only for content-addressed items whose overwrite
  * with the same bytes is harmless; correctness-sensitive tables use [[ConditionalItemWriter]].
  */
final class BatchPutDriver(port: BatchWritePort, table: String, retrier: Retrier) {

  def put(items: Vector[Item]): BatchResult = {
    val keys = items.flatMap(_.key)
    val problems =
      Vector(
        Option.when(items.isEmpty)("a batch needs at least one request"),
        Option.when(items.size > ItemLimits.MaxBatchRequests)(
          "a batch holds at most " + ItemLimits.MaxBatchRequests + " requests, got " + items.size
        ),
        Option.when(keys.size != items.size)("every item needs pk and sk"),
        Option.when(keys.distinct.size != keys.size)("two requests in one batch name the same item")
      ).flatten ++ items.flatMap(ItemLimits.problems)
    if (problems.nonEmpty) {
      val reason = "batch rejected: " + problems.mkString("; ")
      BatchResult(items.map(i => ItemResult(i.keyText, ItemOutcome.Rejected(reason), 0)), 0, None)
    } else {
      var pending = items
      var accepted = Vector.empty[(Item, Int)]
      val run = retrier.run { attempt =>
        port.batchPut(table, pending).flatMap { ack =>
          val left = ack.unprocessed.flatMap(_.key).toSet
          accepted ++= pending.filterNot(i => left.contains(i.key.get)).map(i => (i, attempt))
          pending = pending.filter(i => left.contains(i.key.get))
          if (pending.isEmpty) Right(())
          else Left(StoreFailure.throttled(s"${pending.size} items unprocessed; resending"))
        }
      }
      val acceptedResults = accepted.map { case (i, attempt) =>
        ItemResult(i.keyText, ItemOutcome.Created, attempt)
      }
      val failedResults = run.result match {
        case Right(_) => Vector.empty
        case Left(f)  =>
          val outcome =
            if (f.failureClass == FailureClass.PermanentValidation) ItemOutcome.Rejected(f.toString)
            else ItemOutcome.Failed(f)
          pending.map(i => ItemResult(i.keyText, outcome, run.attempts))
      }
      val order = items.map(_.keyText).zipWithIndex.toMap
      BatchResult(
        (acceptedResults ++ failedResults).sortBy(r => order.getOrElse(r.key, Int.MaxValue)),
        run.attempts,
        run.stopReason
      )
    }
  }
}
