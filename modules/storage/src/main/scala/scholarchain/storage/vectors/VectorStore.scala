package scholarchain.storage.vectors

import scala.collection.mutable

import scholarchain.domain.*
import scholarchain.storage.common.*

/** One vector as written and read: key, float32 data and metadata. */
final case class VectorRecord(key: String, data: Vector[Float], metadata: Map[String, MetaValue]) {

  /** SHA-256 over canonical JSON of the key, the IEEE-754 bits of every float as 8 hex digits, and
    * the metadata. Two records are identical exactly when their content hashes are equal.
    */
  lazy val contentHash: String =
    ContentHash.ofWire(
      Enc.obj(
        "key" -> Enc.str(key),
        "data" -> Enc.strings(data.map(f => f"${java.lang.Float.floatToIntBits(f)}%08x")),
        "metadata" -> MetadataSchema.toWire(metadata)
      )
    )
}

final case class QueryMatch(key: String, distance: Double, metadata: Map[String, MetaValue])

/** CreateIndex result: `Conflict` models the documented 409 for a duplicate index name. */
enum CreateIndexOutcome {
  case Created
  case Conflict
}

/** The S3 Vectors port: index abstractions and vector writes, reads and queries. */
trait VectorStorePort {
  def createIndex(
      bucket: String,
      definition: IndexDefinition
  ): Either[StoreFailure, CreateIndexOutcome]
  def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]]

  /** 1 to 500 vectors. An existing key is overwritten completely (record 003). */
  def putVectors(
      bucket: String,
      indexName: String,
      vectors: Vector[VectorRecord]
  ): Either[StoreFailure, Unit]

  /** Up to 100 keys; absent keys are omitted from the result. */
  def getVectors(
      bucket: String,
      indexName: String,
      keys: Vector[String]
  ): Either[StoreFailure, Vector[VectorRecord]]

  def queryVectors(
      bucket: String,
      indexName: String,
      query: Vector[Float],
      topK: Int,
      filter: Option[VectorFilter]
  ): Either[StoreFailure, Vector[QueryMatch]]
}

/** Shared record-003 checks of one vector against an index definition. */
object VectorChecks {

  def keyProblem(key: String): Option[String] = {
    val n = if (key == null) 0 else key.codePointCount(0, key.length)
    if (key == null || n < VectorLimits.MinKeyLength || n > VectorLimits.MaxKeyLength)
      Some(
        "key must be " + VectorLimits.MinKeyLength + " to " + VectorLimits.MaxKeyLength + " characters"
      )
    else if (!Text.isWellFormed(key)) Some("key must be well-formed UTF-8 text")
    else None
  }

  /** Converts to float32 (record 003: higher precision is converted) and checks finiteness, the
    * dimension, and the cosine all-zero rule after conversion.
    */
  def data(values: Vector[Double], d: IndexDefinition): Either[Vector[String], Vector[Float]] = {
    val floats = values.map(_.toFloat)
    val problems = Vector(
      Option.when(values.size != d.dimension)(
        "dimension " + values.size + " does not match the index dimension " + d.dimension
      ),
      Option.when(values.exists(v => v.isNaN || v.isInfinite))("NaN and Infinity are not allowed"),
      Option.when(
        values.forall(v => !v.isNaN && !v.isInfinite) && floats.exists(_.isInfinite)
      )("a value overflows float32"),
      Option.when(
        d.distanceMetric == DistanceMetric.Cosine && floats.nonEmpty && floats.forall(_ == 0.0f)
      )(
        "an all-zero vector is not allowed for cosine"
      )
    ).flatten
    if (problems.nonEmpty) Left(problems) else Right(floats)
  }

  def record(r: VectorRecord, d: IndexDefinition): Vector[String] =
    keyProblem(r.key).toVector ++
      data(r.data.map(_.toDouble), d).left.toOption.getOrElse(Vector.empty) ++
      MetadataSchema.limitProblems(r.metadata, d.nonFilterableMetadataKeys)

  /** Storage-local request-size estimate (ASSUMPTION): key bytes, 4 bytes per float and metadata
    * bytes, summed over the request.
    */
  def requestBytes(rs: Vector[VectorRecord]): Long =
    rs.map(r => Bytes.utf8(r.key) + 4L * r.data.size + MetadataSchema.totalBytes(r.metadata)).sum
}

/** A deterministic in-memory fake of one vector bucket service, with retained state and fault
  * injection.
  *
  * Modelled, from record 003: CreateIndex parameters and the 409 for a duplicate name; 1 to 500
  * vectors per put and up to 100 keys per get; dimension, NaN, Infinity and the cosine all-zero
  * rule; metadata key count and byte limits (under the stated byte accounting); complete overwrite
  * of an existing key; topK up to 10,000; CLASSIC indexes filter after choosing top K, so they may
  * return fewer than K, while ENHANCED indexes filter first; `$startsWith` only on ENHANCED.
  *
  * ASSUMPTIONS: a request with any invalid vector is rejected whole; two vectors with one key in a
  * request are rejected; reads see earlier writes; the request-size estimate of [[VectorChecks]].
  * Not modelled: throughput limits, KMS, pagination tokens, deletes, and the service's own distance
  * arithmetic beyond plain cosine and euclidean distance.
  */
final class InMemoryVectorStore(val mode: IndexMode, val faults: FaultInjector = new FaultInjector)
    extends VectorStorePort {

  private final class IndexState(val definition: IndexDefinition) {
    val vectors = mutable.TreeMap.empty[String, VectorRecord](UnsignedUtf8.ordering)
  }

  private val indexes = mutable.Map.empty[(String, String), IndexState]
  private var putCalls = 0

  private def fault(op: String, key: String): Either[StoreFailure, Option[Fault]] =
    faults.before(op, key, isWrite = false) match {
      case Some(Fault.Crash)         => throw new SimulatedCrash("simulated crash before " + op)
      case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected failure before " + op))
      case other                     => Right(other)
    }

  private def index(bucket: String, name: String): Either[StoreFailure, IndexState] =
    indexes.get((bucket, name)).toRight(StoreFailure.permanent("index " + name + " not found"))

  def createIndex(
      bucket: String,
      definition: IndexDefinition
  ): Either[StoreFailure, CreateIndexOutcome] = synchronized {
    fault("vectors.index", definition.indexName).flatMap { f =>
      val problems = IndexDefinition.problems(definition)
      if (problems.nonEmpty) Left(StoreFailure.permanent(problems.mkString("; ")))
      else {
        val result =
          if (indexes.contains((bucket, definition.indexName))) CreateIndexOutcome.Conflict
          else {
            indexes((bucket, definition.indexName)) = new IndexState(definition)
            CreateIndexOutcome.Created
          }
        if (f.contains(Fault.LoseAcknowledgement))
          Left(StoreFailure.unknownOutcome("acknowledgement lost for create index"))
        else Right(result)
      }
    }
  }

  def getIndex(bucket: String, indexName: String): Either[StoreFailure, Option[IndexDefinition]] =
    synchronized {
      fault("vectors.getIndex", indexName).map(_ =>
        indexes.get((bucket, indexName)).map(_.definition)
      )
    }

  def putVectors(
      bucket: String,
      indexName: String,
      vectors: Vector[VectorRecord]
  ): Either[StoreFailure, Unit] = synchronized {
    putCalls += 1
    fault("vectors.put", indexName).flatMap { f =>
      index(bucket, indexName).flatMap { idx =>
        val d = idx.definition
        val keys = vectors.map(_.key)
        val problems = Vector(
          Option.when(vectors.isEmpty || vectors.size > VectorLimits.MaxPutVectors)(
            "a put holds 1 to " + VectorLimits.MaxPutVectors + " vectors, got " + vectors.size
          ),
          Option.when(keys.distinct.size != keys.size)("two vectors in one request share a key"),
          Option.when(VectorChecks.requestBytes(vectors) > VectorLimits.MaxRequestBytes)(
            "request larger than " + VectorLimits.MaxRequestBytes + " bytes"
          )
        ).flatten ++ vectors.flatMap(r => VectorChecks.record(r, d).map(r.key + ": " + _))
        if (problems.nonEmpty)
          Left(StoreFailure.permanent("ValidationException: " + problems.mkString("; ")))
        else {
          vectors.foreach { r =>
            faults.before("vectors.row", r.key, isWrite = true) match {
              case Some(Fault.Crash) =>
                throw new SimulatedCrash("simulated crash inside put at " + r.key)
              case _ =>
                idx.vectors(r.key) = r
                faults.recordPersist()
            }
          }
          if (f.contains(Fault.LoseAcknowledgement))
            Left(StoreFailure.unknownOutcome("acknowledgement lost for put to " + indexName))
          else Right(())
        }
      }
    }
  }

  def getVectors(
      bucket: String,
      indexName: String,
      keys: Vector[String]
  ): Either[StoreFailure, Vector[VectorRecord]] = synchronized {
    fault("vectors.get", indexName).flatMap { _ =>
      if (keys.isEmpty || keys.size > VectorLimits.MaxGetVectors)
        Left(StoreFailure.permanent("a get holds 1 to " + VectorLimits.MaxGetVectors + " keys"))
      else index(bucket, indexName).map(idx => keys.flatMap(idx.vectors.get))
    }
  }

  private def distance(metric: DistanceMetric, a: Vector[Float], b: Vector[Float]): Double =
    metric match {
      case DistanceMetric.Euclidean =>
        math.sqrt(a.zip(b).map { case (x, y) => (x.toDouble - y) * (x.toDouble - y) }.sum)
      case DistanceMetric.Cosine =>
        val dot = a.zip(b).map { case (x, y) => x.toDouble * y }.sum
        val na = math.sqrt(a.map(x => x.toDouble * x).sum)
        val nb = math.sqrt(b.map(x => x.toDouble * x).sum)
        1.0 - dot / (na * nb)
    }

  def queryVectors(
      bucket: String,
      indexName: String,
      query: Vector[Float],
      topK: Int,
      filter: Option[VectorFilter]
  ): Either[StoreFailure, Vector[QueryMatch]] = synchronized {
    fault("vectors.query", indexName).flatMap { _ =>
      index(bucket, indexName).flatMap { idx =>
        val d = idx.definition
        val startsWith = filter.exists(usesStartsWith)
        val problems = Vector(
          Option.when(topK < 1 || topK > VectorLimits.MaxTopK)(
            "topK must be 1 to " + VectorLimits.MaxTopK
          ),
          Option.when(startsWith && mode != IndexMode.Enhanced)(
            "$startsWith needs an ENHANCED index"
          )
        ).flatten ++ VectorChecks
          .data(query.map(_.toDouble), d)
          .left
          .toOption
          .getOrElse(Vector.empty)
        if (problems.nonEmpty)
          Left(StoreFailure.permanent("ValidationException: " + problems.mkString("; ")))
        else {
          val ranked = idx.vectors.values.toVector
            .map(r => QueryMatch(r.key, distance(d.distanceMetric, query, r.data), r.metadata))
            .sortBy(m => (m.distance, m.key))
          def keep(m: QueryMatch) = filter.forall(VectorFilters.matches(_, m.metadata))
          Right(mode match {
            case IndexMode.Enhanced => ranked.filter(keep).take(topK)
            case IndexMode.Classic  => ranked.take(topK).filter(keep)
          })
        }
      }
    }
  }

  private def usesStartsWith(f: VectorFilter): Boolean = f match {
    case VectorFilter.And(fs)                      => fs.exists(usesStartsWith)
    case VectorFilter.Or(fs)                       => fs.exists(usesStartsWith)
    case VectorFilter.Compare(_, "$startsWith", _) => true
    case _                                         => false
  }

  // ---- inspection for tests ----------------------------------------------------------------

  def vectorsOf(bucket: String, indexName: String): Vector[VectorRecord] = synchronized {
    indexes.get((bucket, indexName)).map(_.vectors.values.toVector).getOrElse(Vector.empty)
  }

  def indexNames(bucket: String): Vector[String] = synchronized {
    indexes.keys.filter(_._1 == bucket).map(_._2).toVector.sorted
  }

  def putCallCount: Int = synchronized(putCalls)
}
