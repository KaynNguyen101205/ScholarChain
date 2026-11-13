package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// The model configurations A, C and D of record 002 section 2, fixed before implementation. Every
// one uses provider `fake`, dimension 8 and cosine distance, so equal dimension never makes two of
// them compatible: only equal fingerprint IDs do.

import scholarchain.storage.embedding.{EmbeddingFingerprint, LogicalIndex}

/** The model and fault of one logical index in a configuration. */
final case class IndexModel(spec: FakeModelSpec, fault: FaultMode)

/** A named model configuration: one fake model per logical index. */
final case class ModelConfiguration(name: String, models: Map[LogicalIndex, IndexModel]) {
  require(
    LogicalIndex.all.forall(models.contains),
    "configuration " + name + " must name all five indexes"
  )

  /** A fresh provider per index, so call counts start at 0. */
  def providers(): Map[LogicalIndex, FakeEmbeddingProvider] =
    LogicalIndex.all.map { i =>
      val m = models(i)
      i -> new FakeEmbeddingProvider(m.spec, m.fault)
    }.toMap

  def provider(index: LogicalIndex): FakeEmbeddingProvider = {
    val m = models(index)
    new FakeEmbeddingProvider(m.spec, m.fault)
  }

  def fingerprint(index: LogicalIndex): EmbeddingFingerprint =
    FakeEmbeddingProvider.fingerprintOf(models(index).spec)
}

object ModelConfigurations {

  val Dimension: Int = 8

  val FakeHashA: FakeModelSpec = FakeModelSpec("fake-hash-a", "1", Dimension)
  val FakeHashB: FakeModelSpec = FakeModelSpec("fake-hash-b", "1", Dimension)
  val FakeHashC: FakeModelSpec = FakeModelSpec("fake-hash-c", "1", Dimension)

  /** Run D's fault: 16 values for a declared dimension of 8. */
  val RunDFault: FaultMode = FaultMode.WrongDimension(16)

  private def uniform(f: LogicalIndex => IndexModel): Map[LogicalIndex, IndexModel] =
    LogicalIndex.all.map(i => i -> f(i)).toMap

  /** `A`: all five indexes on `fake` / `fake-hash-a` / `1`, dimension 8. */
  val A: ModelConfiguration =
    ModelConfiguration("A", uniform(_ => IndexModel(FakeHashA, FaultMode.Off)))

  /** `C`: `fake-hash-b` / `1` for the four indexes other than `topic-institution-summary-v1`, which
    * keeps A's model.
    */
  val C: ModelConfiguration = ModelConfiguration(
    "C",
    uniform {
      case LogicalIndex.TopicInstitutionSummary => IndexModel(FakeHashA, FaultMode.Off)
      case _                                    => IndexModel(FakeHashB, FaultMode.Off)
    }
  )

  /** `D`: `fake-hash-c` / `1` with the fault-injected 16-value output for `researcher-profile-v1`;
    * the other four as `C`.
    */
  val D: ModelConfiguration = ModelConfiguration(
    "D",
    uniform {
      case LogicalIndex.ResearcherProfile => IndexModel(FakeHashC, RunDFault)
      case other                          => C.models(other)
    }
  )

  val all: Vector[ModelConfiguration] = Vector(A, C, D)

  def named(name: String): Option[ModelConfiguration] = all.find(_.name == name)
}
