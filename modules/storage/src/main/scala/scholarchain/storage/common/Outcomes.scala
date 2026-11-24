package scholarchain.storage.common

/** How a failed store call is classified. Only the class decides whether a retry is allowed.
  *
  *   - TRANSIENT: nothing is known to be persisted, and a retry may succeed (timeouts before the
  *     request was sent, 5xx-style service errors, a concurrent-delete 409 on a single put).
  *   - THROTTLED: the store asked the caller to slow down; retry after backoff.
  *   - UNKNOWN_OUTCOME: the request may or may not have been applied, for example a persisted write
  *     whose acknowledgement was lost. A retry is allowed only because every storage write is
  *     conditional or content-addressed and is decided by reading the stored state back; a plain
  *     overwrite is never retried blind.
  *   - PERMANENT_VALIDATION: the request itself is wrong (bad key, oversized item, unknown table,
  *     malformed batch). Retrying cannot help, so it is never retried.
  */
enum FailureClass(val wire: String, val retryable: Boolean) {
  case Transient extends FailureClass("TRANSIENT", true)
  case Throttled extends FailureClass("THROTTLED", true)
  case UnknownOutcome extends FailureClass("UNKNOWN_OUTCOME", true)
  case PermanentValidation extends FailureClass("PERMANENT_VALIDATION", false)
}

final case class StoreFailure(failureClass: FailureClass, message: String) {
  override def toString: String = failureClass.wire + ": " + message
}

object StoreFailure {
  def transient(message: String): StoreFailure = StoreFailure(FailureClass.Transient, message)
  def throttled(message: String): StoreFailure = StoreFailure(FailureClass.Throttled, message)
  def unknownOutcome(message: String): StoreFailure =
    StoreFailure(FailureClass.UnknownOutcome, message)
  def permanent(message: String): StoreFailure =
    StoreFailure(FailureClass.PermanentValidation, message)
}

/** The final outcome of one logical write.
  *
  *   - Created: this load wrote the item or object (for a compare-and-set transition: wrote the
  *     next version).
  *   - Unchanged: the backend already held identical content (or the requested state), so nothing
  *     was written. After a lost acknowledgement the retry finds this load's own write and reports
  *     Unchanged, so `created` is a lower bound of what this load first wrote.
  *   - Rejected: a permanent refusal, never retried: invalid input, a conflicting payload under the
  *     same immutable key, an invalid state transition, or a PERMANENT_VALIDATION store failure.
  *   - Failed: retryable failures continued until the attempt or elapsed-time bound stopped them.
  */
enum ItemOutcome {
  case Created
  case Unchanged
  case Rejected(reason: String)
  case Failed(failure: StoreFailure)

  def succeeded: Boolean = this match {
    case Created | Unchanged => true
    case _                   => false
  }
}

/** One logical write: its key, its outcome, and how many store attempts it took (0 when it was
  * rejected before any store call).
  */
final case class ItemResult(key: String, outcome: ItemOutcome, attempts: Int) {
  def retries: Int = math.max(0, attempts - 1)
}

/** Counts over a set of item results. `retried` counts extra attempts (attempts minus one, summed),
  * not items, so one item retried twice adds 2. The other four count items, and every item is in
  * exactly one of them.
  */
final case class WriteCounts(
    created: Int,
    unchanged: Int,
    rejected: Int,
    retried: Int,
    failed: Int
) {

  def +(other: WriteCounts): WriteCounts =
    WriteCounts(
      created + other.created,
      unchanged + other.unchanged,
      rejected + other.rejected,
      retried + other.retried,
      failed + other.failed
    )

  def items: Int = created + unchanged + rejected + failed

  override def toString: String =
    "created=" + created + " unchanged=" + unchanged + " rejected=" + rejected + " retried=" +
      retried + " failed=" + failed
}

object WriteCounts {

  val zero: WriteCounts = WriteCounts(0, 0, 0, 0, 0)

  def of(results: Iterable[ItemResult]): WriteCounts =
    results.foldLeft(zero) { (acc, r) =>
      val one = r.outcome match {
        case ItemOutcome.Created     => WriteCounts(1, 0, 0, 0, 0)
        case ItemOutcome.Unchanged   => WriteCounts(0, 1, 0, 0, 0)
        case ItemOutcome.Rejected(_) => WriteCounts(0, 0, 1, 0, 0)
        case ItemOutcome.Failed(_)   => WriteCounts(0, 0, 0, 0, 1)
      }
      acc + one + WriteCounts(0, 0, 0, r.retries, 0)
    }
}
