package scholarchain.rag.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding.{
  DistanceMetric,
  EmbeddingFailure,
  EmbeddingIngestion,
  IngestionBounds,
  LogicalIndex,
  VectorDataType
}

import RagEmbeddingTestSupport._

/** fake-sha256-v1: golden vectors computed by an independent implementation of the documented
  * algorithm (a separate script), determinism across instances, the fingerprint, every fault mode,
  * and each fault driven through storage's ingestion.
  */
class FakeEmbedderSpec extends AnyFunSuite {

  private def doubles(v: Vector[Float]) = v.map(_.toDouble)

  // Golden values: float32 results written as the exact decimal of each float, from the
  // independent implementation. They pin the bytes across processes and machines.
  private val goldenSynthetic = Vector(0.11528373509645462, -7.594089402118698e-05,
    0.5737178921699524, -0.04828280955553055, -0.1843499094247818, 0.2635596990585327,
    -0.5775658488273621, -0.46711382269859314)

  private val goldenUnit1: Map[String, Vector[Double]] = Map(
    "fake-hash-a" -> Vector(0.5581849813461304, -0.1038791835308075, -0.22399720549583435,
      -0.010921038687229156, 0.3456842005252838, -0.3836992383003235, -0.5885146856307983,
      0.11946719884872437),
    "fake-hash-b" -> Vector(-0.4932349622249603, 0.45412465929985046, -0.3367825448513031,
      -0.250553160905838, -0.28627780079841614, -0.16870495676994324, 0.13426463305950165,
      -0.4958299994468689),
    "fake-hash-c" -> Vector(-0.4065471291542053, -0.3136703670024872, -0.34350770711898804,
      0.16048851609230042, -0.12546542286872864, -0.5175303816795349, 0.4793221056461334,
      0.2815089523792267)
  )

  private val goldenUnit1C16 = Vector(-0.21050453186035156, -0.3399577736854553, 0.2976973056793213,
    -0.3037899434566498, -0.1383379101753235, 0.04091065376996994, -0.25933346152305603,
    0.21770474314689636, -0.3533061742782593, 0.03948536515235901, -0.30584725737571716,
    -0.3172024190425873, 0.29477787017822266, 0.06444080919027328, -0.04294126108288765,
    -0.3321286737918854)

  private def unit1Text: String =
    fixtureUnits(runId(1)).find(_.unitNumber == 1).get.workUnit.text

  test("the algorithm reproduces the independently computed golden vectors exactly") {
    assert(
      doubles(FakeEmbeddingAlgorithm.vector("fake-hash-a", "1", 8, "synthetic golden text")) ==
        goldenSynthetic
    )
    goldenUnit1.foreach { case (model, expected) =>
      assert(doubles(FakeEmbeddingAlgorithm.vector(model, "1", 8, unit1Text)) == expected, model)
    }
    assert(
      doubles(FakeEmbeddingAlgorithm.vector("fake-hash-c", "1", 16, unit1Text)) == goldenUnit1C16
    )
  }

  test("vectors are identical across provider instances and batches") {
    val a = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA)
    val b = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, maxBatchSize = 1)
    val texts = Vector("one", "two", unit1Text)
    val va = right(a.embed(texts))
    assert(right(b.embed(texts)) == va)
    assert(texts.map(t => right(b.embed(Vector(t))).head) == va)
    assert(doubles(va(2)) == goldenUnit1("fake-hash-a"))
  }

  test("every vector is finite, non-zero and of unit L2 norm") {
    val texts = (0 until 300).map(i => "synthetic text " + i).toVector :+ "" :+ "é😀"
    Vector(1, 2, 8, 16, 64).foreach { d =>
      texts.foreach { t =>
        val v = FakeEmbeddingAlgorithm.vector("fake-hash-a", "1", d, t)
        assert(v.size == d)
        assert(v.forall(f => !f.isNaN && !f.isInfinite))
        assert(!v.forall(_ == 0.0f))
        val norm = math.sqrt(v.map(f => f.toDouble * f).sum)
        assert(math.abs(norm - 1.0) < 1e-6, "norm " + norm)
      }
    }
  }

  test("model ID, model version input and dimension all change the vector") {
    val a = FakeEmbeddingAlgorithm.vector("fake-hash-a", "1", 8, "x")
    assert(FakeEmbeddingAlgorithm.vector("fake-hash-b", "1", 8, "x") != a)
    assert(FakeEmbeddingAlgorithm.vector("fake-hash-a", "2", 8, "x") != a)
    assert(FakeEmbeddingAlgorithm.vector("fake-hash-a", "1", 9, "x").take(8) != a)
    assert(FakeEmbeddingAlgorithm.vector("fake-hash-a", "1", 8, "y") != a)
  }

  test("the fingerprint declares provider, model, dimension, normalization and input type") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashB)
    val fp = p.fingerprint
    assert(fp.provider == "fake")
    assert(fp.modelId == "fake-hash-b")
    assert(fp.modelVersion == "1")
    assert(fp.dimension == 8)
    assert(fp.distanceMetric == DistanceMetric.Cosine)
    assert(fp.normalization == "l2-unit")
    assert(fp.inputType == "document")
    assert(fp.dataType == VectorDataType.Float32)
    assert(fp.renderPolicyVersion == RenderV1.Version)
    assert(fp.chunkPolicyVersion == ChunkV1.Version)
    assert(fp.problems.isEmpty)
    assert(p.maxBatchSize == 16)
  }

  test("an undefined fake model version is refused at construction") {
    intercept[IllegalArgumentException](
      new FakeEmbeddingProvider(FakeModelSpec("fake-hash-a", "2", 8))
    )
    intercept[IllegalArgumentException](
      new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, maxBatchSize = 0)
    )
  }

  test("fault: wrong dimension returns 16 honest values for a declared 8") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashC, ModelConfigurations.RunDFault)
    assert(p.fingerprint.dimension == 8)
    val v = right(p.embed(Vector(unit1Text))).head
    assert(v.size == 16)
    assert(doubles(v) == goldenUnit1C16)
  }

  test("fault: non-finite places NaN at the position") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.NonFinite(3))
    val vs = right(p.embed(Vector("a", "b")))
    vs.foreach(v => assert(v(3).isNaN && v.count(_.isNaN) == 1))
  }

  test("fault: transient failures for the first N calls, then success") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.TransientFirst(2))
    assert(left(p.embed(Vector("a"))).isInstanceOf[EmbeddingFailure.Transient])
    assert(left(p.embed(Vector("a"))).retryable)
    assert(right(p.embed(Vector("a"))).size == 1)
    assert(p.callCount == 3)
  }

  test("fault: permanent failure on every call") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.PermanentFailure)
    (1 to 3).foreach(_ => assert(!left(p.embed(Vector("a"))).retryable))
  }

  test("fault: fatal interruption throws InterruptedException on the named call only") {
    val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.FatalInterruption(2))
    assert(right(p.embed(Vector("a"))).size == 1)
    intercept[InterruptedException](p.embed(Vector("a")))
    assert(right(p.embed(Vector("a"))).size == 1)
    assert(p.callCount == 3)
  }

  // ---- faults through storage's ingestion ------------------------------------------------------

  private val researcherOnly =
    fixtureUnits(runId(0x51))
      .map(_.workUnit)
      .filter(_.logicalIndex == LogicalIndex.ResearcherProfile)

  private def ingest(dir: java.nio.file.Path, run: Int, p: FakeEmbeddingProvider) = {
    val units = fixtureUnits(runId(run))
      .map(_.workUnit)
      .filter(_.logicalIndex == LogicalIndex.ResearcherProfile)
    new EmbeddingIngestion(dir).run(runId(run), units, Map(LogicalIndex.ResearcherProfile -> p))
  }

  test("through storage: transient failures within the retry limit end in success") {
    withState { dir =>
      val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.TransientFirst(2))
      val report = right(ingest(dir, 0x51, p))
      assert(report.exitCode == 0)
      assert(report.overall.embeddingCalls == 3)
      assert(report.overall.vectorsWritten == 1)
      assert(researcherOnly.size == 2)
    }
  }

  test("through storage: transient failures past the retry limit are a transient rejection") {
    withState { dir =>
      val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.TransientFirst(5))
      val report = right(ingest(dir, 0x52, p))
      assert(report.exitCode == 2)
      assert(report.overall.vectorsWritten == 0)
      assert(
        report.rejections.map(r => (r.code, r.permanent, r.attempts)) ==
          Vector(("provider-transient", false, IngestionBounds.Default.maxAttempts))
      )
    }
  }

  test(
    "through storage: permanent failure, NaN and wrong dimension are permanent after 1 attempt"
  ) {
    val cases = Vector(
      FaultMode.PermanentFailure -> "provider-permanent",
      FaultMode.NonFinite(0) -> "non-finite-value",
      FaultMode.WrongDimension(16) -> "dimension-mismatch"
    )
    cases.zipWithIndex.foreach { case ((fault, code), k) =>
      withState { dir =>
        val p = new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, fault)
        val report = right(ingest(dir, 0x60 + k, p))
        assert(report.exitCode == 2, fault)
        assert(report.overall.vectorsWritten == 0)
        assert(
          report.rejections.map(r => (r.code, r.permanent, r.attempts)) == Vector((code, true, 1))
        )
        assert(report.index(LogicalIndex.ResearcherProfile).selectedAfter.isEmpty)
      }
    }
  }

  test("through storage: a fatal interruption ends the invocation and the run resumes") {
    withState { dir =>
      val faulty =
        new FakeEmbeddingProvider(ModelConfigurations.FakeHashA, FaultMode.FatalInterruption(1))
      intercept[InterruptedException](ingest(dir, 0x70, faulty))
      val resumed =
        right(ingest(dir, 0x70, new FakeEmbeddingProvider(ModelConfigurations.FakeHashA)))
      assert(resumed.exitCode == 0)
      assert(resumed.overall.vectorsWritten == 1)
      assert(resumed.index(LogicalIndex.ResearcherProfile).selectedAfter.nonEmpty)
    }
  }
}
