package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// The deterministic fake embedder, algorithm `fake-sha256-v1`, documented in
// prompts/embedding/fake-embedder-v1.md. It is derived only from SHA-256: no hashCode, no Random and
// no clock. It is a contract fake: its vectors carry no semantic meaning.

import java.util.concurrent.atomic.AtomicInteger

import scholarchain.domain.IdHash
import scholarchain.storage.embedding.{
  DistanceMetric,
  EmbeddingFailure,
  EmbeddingFingerprint,
  EmbeddingProvider,
  VectorDataType
}

/** The pure algorithm `fake-sha256-v1`.
  *
  * For text `t`, model ID `m`, model version `v`, dimension `d` and each position `j` in `0 until
  * d`:
  *
  *   1. `h_j = SHA-256(IdHash.preimage(Tag, "v1", Vector(m, v, d, j, t)))`, with `d` and `j` in
  *      decimal and every field framed as `<utf8ByteLength>:<utf8 bytes>,`.
  *   1. `r_j` = the first 4 bytes of `h_j` as a big-endian signed 32-bit integer, divided by 2^31^,
  *      so `r_j` is in [-1, 1).
  *   1. If every `r_j` is 0, `r_0` becomes 1, so the vector is never all-zero.
  *   1. `n = sqrt(sum of r_j * r_j)`, in double precision; the value at `j` is `(r_j / n).toFloat`.
  *
  * Every operation is exactly specified by IEEE 754 and the JVM, so the bytes are identical across
  * instances, processes and machines. Every value is finite and the vector has unit L2 norm up to
  * float rounding.
  */
object FakeEmbeddingAlgorithm {
  val Version: String = "fake-sha256-v1"
  val Tag: String = "scholarchain.p8l1.fake-embedder"
  val SchemeVersion: String = "v1"

  def vector(modelId: String, modelVersion: String, dimension: Int, text: String): Vector[Float] = {
    require(dimension >= 1, "dimension must be at least 1")
    val raw = Array.tabulate(dimension) { j =>
      val h = IdHash.sha256(
        IdHash.preimage(
          Tag,
          SchemeVersion,
          Vector(modelId, modelVersion, dimension.toString, j.toString, text)
        )
      )
      val i = ((h(0) & 0xff) << 24) | ((h(1) & 0xff) << 16) | ((h(2) & 0xff) << 8) | (h(3) & 0xff)
      i.toDouble / 2147483648.0
    }
    if (raw.forall(_ == 0.0)) raw(0) = 1.0
    var sum = 0.0
    raw.foreach(r => sum += r * r)
    val norm = math.sqrt(sum)
    raw.toVector.map(r => (r / norm).toFloat)
  }
}

/** One fake model: provider `fake`, a model ID, a model version and a declared dimension. */
final case class FakeModelSpec(modelId: String, modelVersion: String, dimension: Int)

object FakeModelSpec {

  /** The fake model versions and the algorithm each one means. Changing the algorithm needs a new
    * model version, so the fingerprint changes with it.
    */
  val AlgorithmByModelVersion: Map[String, String] = Map("1" -> FakeEmbeddingAlgorithm.Version)
}

/** A fault injected into a fake provider, for tests and Run D. */
sealed abstract class FaultMode(val wire: String)

object FaultMode {

  /** No fault. */
  case object Off extends FaultMode("none")

  /** Every vector has `outputDimension` values instead of the declared dimension. The values are
    * the algorithm's honest output at that dimension.
    */
  final case class WrongDimension(outputDimension: Int) extends FaultMode("wrong-dimension") {
    require(outputDimension >= 1, "outputDimension must be at least 1")
  }

  /** Every vector has NaN at `position` (taken modulo the dimension). */
  final case class NonFinite(position: Int) extends FaultMode("non-finite") {
    require(position >= 0, "position must not be negative")
  }

  /** The first `calls` calls fail with a transient failure; later calls succeed. */
  final case class TransientFirst(calls: Int) extends FaultMode("transient-first") {
    require(calls >= 0, "calls must not be negative")
  }

  /** Every call fails with a permanent failure. */
  case object PermanentFailure extends FaultMode("permanent")

  /** Call number `onCall` (1-based) throws `InterruptedException`, a fatal throwable that storage
    * does not catch; the other calls succeed. Used for interruption and resume tests.
    */
  final case class FatalInterruption(onCall: Int) extends FaultMode("fatal-interruption") {
    require(onCall >= 1, "onCall must be at least 1")
  }
}

/** The fake `EmbeddingProvider`. Thread safe. Its fingerprint declares provider `fake`, the model,
  * the declared dimension, cosine distance, `l2-unit` normalization, input type `document`, float32
  * data, `render-v1` and `chunk-v1`. Queries use the same fingerprint and the same algorithm.
  */
final class FakeEmbeddingProvider(
    val spec: FakeModelSpec,
    val fault: FaultMode = FaultMode.Off,
    val maxBatchSize: Int = FakeEmbeddingProvider.DefaultMaxBatchSize
) extends EmbeddingProvider {
  require(spec != null && fault != null, "spec and fault must not be null")
  require(
    FakeModelSpec.AlgorithmByModelVersion.contains(spec.modelVersion),
    "unknown fake model version " + spec.modelVersion
  )
  require(maxBatchSize >= 1, "maxBatchSize must be at least 1")

  val fingerprint: EmbeddingFingerprint = FakeEmbeddingProvider.fingerprintOf(spec)
  require(fingerprint.problems.isEmpty, "invalid fingerprint: " + fingerprint.problems)

  private val calls = new AtomicInteger(0)
  private val texts = new AtomicInteger(0)

  /** Calls made to `embed`, including failed ones. */
  def callCount: Int = calls.get

  /** Texts received by `embed`, including those of failed calls. */
  def textCount: Int = texts.get

  def embed(input: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]] = {
    val call = calls.incrementAndGet()
    texts.addAndGet(input.size)
    fault match {
      case FaultMode.FatalInterruption(n) if n == call =>
        throw new InterruptedException("fake fault: fatal interruption on call " + call)
      case FaultMode.TransientFirst(n) if call <= n =>
        Left(EmbeddingFailure.Transient("fake fault: injected transient failure on call " + call))
      case FaultMode.PermanentFailure =>
        Left(EmbeddingFailure.Permanent("fake fault: injected permanent failure"))
      case FaultMode.WrongDimension(d) =>
        Right(input.map(t => FakeEmbeddingAlgorithm.vector(spec.modelId, spec.modelVersion, d, t)))
      case FaultMode.NonFinite(p) =>
        Right(input.map(t => vectorOf(t).updated(p % spec.dimension, Float.NaN)))
      case _ => Right(input.map(vectorOf))
    }
  }

  /** The fault-free vector of `text` under this provider's model. */
  def vectorOf(text: String): Vector[Float] =
    FakeEmbeddingAlgorithm.vector(spec.modelId, spec.modelVersion, spec.dimension, text)
}

object FakeEmbeddingProvider {
  val Provider: String = "fake"
  val Normalization: String = "l2-unit"
  val InputType: String = "document"
  val DefaultMaxBatchSize: Int = 16

  def fingerprintOf(spec: FakeModelSpec): EmbeddingFingerprint =
    EmbeddingFingerprint(
      provider = Provider,
      modelId = spec.modelId,
      modelVersion = spec.modelVersion,
      dimension = spec.dimension,
      distanceMetric = DistanceMetric.Cosine,
      normalization = Normalization,
      inputType = InputType,
      dataType = VectorDataType.Float32,
      renderPolicyVersion = RenderV1.Version,
      chunkPolicyVersion = ChunkV1.Version
    )
}
