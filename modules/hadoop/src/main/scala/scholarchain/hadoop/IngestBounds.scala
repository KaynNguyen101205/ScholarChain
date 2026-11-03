package scholarchain.hadoop

// The numeric bounds of DBLP ingestion. Every value here is a run parameter, recorded by the run
// manifest in a later order. `IngestBounds` holds the values of the frozen design for bounded local
// testing only: R4 authorized some of them and the rest are [ENG] values. All are unevaluated for
// corpus or cloud use. Tests set smaller values. Nothing below reads a default on its own.

/** Bounds on the framing scan.
  *
  * @param maxDecompressedBytes
  *   run limit. The most bytes one compressed stream may yield. It does not apply to plain input,
  *   where the driver applies `maxInputBytes` to the file.
  * @param maxRecordBytes
  *   record limit, and the capacity of the only buffer that holds record bytes.
  * @param maxResyncBytes
  *   run limit. A record's close tag must arrive within `maxRecordBytes + maxResyncBytes` bytes of
  *   its first byte, or the framing cannot be trusted.
  * @param maxPrologBytes
  *   run limit. The most bytes before the end of the root start tag.
  * @param maxXmlDepth
  *   run limit. The most open elements inside a record, counting the record element itself. A
  *   self-closing element is never open.
  */
final case class FramingLimits(
    maxDecompressedBytes: Long,
    maxRecordBytes: Int,
    maxResyncBytes: Long,
    maxPrologBytes: Int,
    maxXmlDepth: Int
) {
  require(maxDecompressedBytes > 0L, "maxDecompressedBytes must be positive")
  require(maxRecordBytes > 0, "maxRecordBytes must be positive")
  require(maxResyncBytes >= 0L, "maxResyncBytes must not be negative")
  require(maxPrologBytes > 0, "maxPrologBytes must be positive")
  require(maxXmlDepth > 0, "maxXmlDepth must be positive")

  /** The furthest a close tag may lie from the first byte of its record. */
  val maxRecordSpanBytes: Long = Math.addExact(maxRecordBytes.toLong, maxResyncBytes)
}

/** Bounds on the entity table. Each one is a run limit: exceeding it refuses the run.
  *
  * @param maxEntityTableBytes
  *   the design requires a size limit on the table's job-configuration form and names no value.
  *   This parameter is that limit, and it also bounds the raw declarations file.
  */
final case class EntityLimits(
    maxEntityCount: Int,
    maxEntityValueCodePoints: Int,
    maxEntityTableBytes: Int
) {
  require(maxEntityCount > 0, "maxEntityCount must be positive")
  require(maxEntityValueCodePoints > 0, "maxEntityValueCodePoints must be positive")
  require(maxEntityTableBytes > 0, "maxEntityTableBytes must be positive")
}

/** Bounds on one record. Each one ends the record with a counted reject, and the run continues.
  *
  * @param maxRejectExcerptBytes
  *   how many leading record bytes a reject keeps as its excerpt.
  */
final case class RecordLimits(maxEntityRefsPerRecord: Int, maxRejectExcerptBytes: Int) {
  require(maxEntityRefsPerRecord >= 0, "maxEntityRefsPerRecord must not be negative")
  require(maxRejectExcerptBytes >= 0, "maxRejectExcerptBytes must not be negative")
  require(
    maxRejectExcerptBytes <= RejectRecord.MaxExcerptChars,
    "maxRejectExcerptBytes must not exceed " + RejectRecord.MaxExcerptChars
  )
}

/** The frozen design's values, section 2, for bounded local testing only. */
object IngestBounds {
  private val MiB = 1024 * 1024

  val framing: FramingLimits = FramingLimits(
    maxDecompressedBytes = 64L * MiB,
    maxRecordBytes = 1 * MiB,
    maxResyncBytes = 4L * MiB,
    maxPrologBytes = 1 * MiB,
    maxXmlDepth = 32
  )

  val entities: EntityLimits = EntityLimits(
    maxEntityCount = 4096,
    maxEntityValueCodePoints = 16,
    // [ENG], added by work order 4B2-HADOOP-1. The design requires the limit and sets no value.
    maxEntityTableBytes = 1 * MiB
  )

  val records: RecordLimits = RecordLimits(
    maxEntityRefsPerRecord = 10000,
    // [ENG], added by work order 4B2-HADOOP-1. The design requires a bound and sets no value.
    maxRejectExcerptBytes = 256
  )
}
