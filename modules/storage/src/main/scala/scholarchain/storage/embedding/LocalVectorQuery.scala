package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.file.Path

/** One query result. For cosine, `score` is the cosine similarity (higher is closer); for
  * euclidean, it is the distance (lower is closer). Ties break by vector key. `metadata` is the
  * live entry's effective metadata: the referenced metadata record's after a metadata-only update
  * (PB1), the vector file's own otherwise.
  */
final case class QueryHit(
    rank: Int,
    vectorKey: String,
    score: Double,
    chunk: LogicalChunk,
    contentRevision: String,
    textPointer: String,
    metadata: VectorMetadata
)

sealed abstract class QueryError(val code: String) {
  def detail: String
  override def toString: String = code + ": " + detail
}

object QueryError {
  final case class NoSelectedGeneration(detail: String) extends QueryError("no-selected-generation")

  /** The query vector's fingerprint is not the selected generation's, even if dimensions match. */
  final case class FingerprintMismatch(selected: String, query: String)
      extends QueryError("fingerprint-mismatch") {
    def detail: String =
      "query fingerprint " + query + " differs from the selected generation's " + selected
  }
  final case class InvalidQuery(detail: String) extends QueryError("invalid-query")
}

/** Brute-force top-k over the live set of an index's selected generation. Fake-contract evidence
  * only: it says nothing about production semantic quality.
  */
object LocalVectorQuery {

  /** Largest accepted `topK`. */
  val MaxTopK: Int = 100

  def query(
      stateDir: Path,
      index: LogicalIndex,
      queryVector: Vector[Float],
      queryFingerprint: EmbeddingFingerprint,
      topK: Int
  ): Either[QueryError, Vector[QueryHit]] = {
    val store = new LocalGenerationStore(stateDir)
    if (queryFingerprint == null || queryFingerprint.problems.nonEmpty)
      Left(QueryError.InvalidQuery("query fingerprint is invalid"))
    else if (topK < 1 || topK > MaxTopK)
      Left(QueryError.InvalidQuery("topK must be in 1.." + MaxTopK + ", got " + topK))
    else
      store.selected(index) match {
        case None    => Left(QueryError.NoSelectedGeneration(index.name + " has no selection"))
        case Some(s) =>
          val gid = s.generationId
          if (gid.fingerprintId != queryFingerprint.id)
            Left(QueryError.FingerprintMismatch(gid.fingerprintId, queryFingerprint.id))
          else {
            val fp = queryFingerprint
            if (queryVector == null || queryVector.size != fp.dimension)
              Left(
                QueryError.InvalidQuery(
                  "query vector dimension " + Option(queryVector).map(_.size).getOrElse(0) +
                    " differs from " + fp.dimension
                )
              )
            else if (queryVector.exists(f => f.isNaN || f.isInfinite))
              Left(QueryError.InvalidQuery("query vector has a NaN or infinite value"))
            else if (fp.distanceMetric == DistanceMetric.Cosine && queryVector.forall(_ == 0.0f))
              Left(QueryError.InvalidQuery("an all-zero query vector has no cosine direction"))
            else {
              // Each live entry is read as served: with its effective metadata (PB1).
              val scored = store.live(gid).entries.flatMap { e =>
                store.readLive(gid, e).map { v =>
                  val s = fp.distanceMetric match {
                    case DistanceMetric.Cosine    => cosine(queryVector, v.values)
                    case DistanceMetric.Euclidean => euclidean(queryVector, v.values)
                  }
                  (v, s)
                }
              }
              val ordered = fp.distanceMetric match {
                case DistanceMetric.Cosine    => scored.sortBy { case (v, s) => (-s, v.vectorKey) }
                case DistanceMetric.Euclidean => scored.sortBy { case (v, s) => (s, v.vectorKey) }
              }
              Right(ordered.take(topK).zipWithIndex.map { case ((v, s), i) =>
                QueryHit(
                  i + 1,
                  v.vectorKey,
                  s,
                  v.chunk,
                  v.contentRevision,
                  v.metadata.str("textPointer").getOrElse(""),
                  v.metadata
                )
              })
            }
          }
      }
  }

  private def cosine(a: Vector[Float], b: Vector[Float]): Double = {
    var dot, na, nb = 0.0
    var i = 0
    while (i < a.size) {
      dot += a(i).toDouble * b(i)
      na += a(i).toDouble * a(i)
      nb += b(i).toDouble * b(i)
      i += 1
    }
    dot / (math.sqrt(na) * math.sqrt(nb))
  }

  private def euclidean(a: Vector[Float], b: Vector[Float]): Double = {
    var sum = 0.0
    var i = 0
    while (i < a.size) {
      val d = a(i).toDouble - b(i)
      sum += d * d
      i += 1
    }
    math.sqrt(sum)
  }
}
