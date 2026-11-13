package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

/** The embedding port. rag implements it (fake, and later real providers behind separate
  * authorization); storage main code never implements it.
  *
  * Contract:
  *   - `fingerprint` is constant for the life of the provider and must validate.
  *   - `maxBatchSize` is at least 1. Storage never sends more texts than
  *     `min(maxBatchSize, IngestionBounds.maxBatchSize)` in one call.
  *   - `embed` returns exactly one vector per text, in the same order, or a classified failure. A
  *     transient failure is retried by storage up to `IngestionBounds.maxAttempts` attempts per
  *     unit. A permanent failure of a call with one text is that unit's and is never retried in the
  *     same run; a permanent failure of a call with more texts is not attributed to any of them,
  *     and each unit below its attempt limit is sent again alone (P8-L2, PB2).
  *   - An ordinary exception (`scala.util.control.NonFatal`) is recorded as a transient failure. A
  *     fatal throwable, including `InterruptedException`, is not caught: it ends the invocation and
  *     leaves the in-progress queue items for the resume path.
  *   - Storage validates every returned vector (dimension, finite values, non-zero for cosine)
  *     before any write; a dimension mismatch is a permanent failure after 1 attempt.
  */
trait EmbeddingProvider {
  def fingerprint: EmbeddingFingerprint
  def maxBatchSize: Int
  def embed(texts: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]]
}

/** A classified provider failure. */
sealed abstract class EmbeddingFailure {
  def reason: String
  def retryable: Boolean
}

object EmbeddingFailure {

  /** Retryable, for example throttling or a timeout. */
  final case class Transient(reason: String) extends EmbeddingFailure {
    def retryable: Boolean = true
  }

  /** Not retried, for example an invalid request or an unsupported input. */
  final case class Permanent(reason: String) extends EmbeddingFailure {
    def retryable: Boolean = false
  }
}

/** Explicit bounds of one ingestion run. All four are validated against fixed local ceilings.
  *
  *   - `maxUnitsPerRun`: a run with more input units is refused before any write.
  *   - `maxBatchSize`: the most texts sent in one provider call.
  *   - `maxTextBytes`: a unit whose text is longer in UTF-8 bytes is rejected (permanent).
  *   - `maxAttempts`: the retry limit, counting the first attempt, per unit and run.
  */
final case class IngestionBounds(
    maxUnitsPerRun: Int,
    maxBatchSize: Int,
    maxTextBytes: Int,
    maxAttempts: Int
) {
  def problems: Vector[String] = {
    import IngestionBounds._
    val out = Vector.newBuilder[String]
    def range(name: String, v: Int, max: Int): Unit =
      if (v < 1 || v > max) out += name + " must be in 1.." + max + ", got " + v
    range("maxUnitsPerRun", maxUnitsPerRun, CeilingUnitsPerRun)
    range("maxBatchSize", maxBatchSize, CeilingBatchSize)
    range("maxTextBytes", maxTextBytes, CeilingTextBytes)
    range("maxAttempts", maxAttempts, CeilingAttempts)
    out.result()
  }

  private[embedding] def toJson: ujson.Obj = ujson.Obj(
    "maxUnitsPerRun" -> maxUnitsPerRun,
    "maxBatchSize" -> maxBatchSize,
    "maxTextBytes" -> maxTextBytes,
    "maxAttempts" -> maxAttempts
  )
}

object IngestionBounds {

  /** Documented defaults: 10,000 units per run, 32 texts per provider call, 16,384 UTF-8 bytes per
    * text, 3 attempts per unit. They are local policy values, not provider or AWS limits.
    */
  val Default: IngestionBounds =
    IngestionBounds(
      maxUnitsPerRun = 10000,
      maxBatchSize = 32,
      maxTextBytes = 16384,
      maxAttempts = 3
    )

  val CeilingUnitsPerRun: Int = 100000
  val CeilingBatchSize: Int = 500
  val CeilingTextBytes: Int = 1048576
  val CeilingAttempts: Int = 10
}
