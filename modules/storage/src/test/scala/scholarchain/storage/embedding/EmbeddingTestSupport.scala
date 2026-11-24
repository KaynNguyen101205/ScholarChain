package scholarchain.storage.embedding

// Storage-test-only support: a deterministic fake provider and synthetic work units. Storage must
// not depend on rag, so this fake is independent of rag's fake embedder. Synthetic text only.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.Comparator

import scholarchain.domain.{
  IdHash,
  InstitutionId,
  Provenance,
  ResearcherId,
  RunId,
  SourceRef,
  SourceType,
  TimeWindow,
  TopicId,
  WorkId
}

object EmbeddingTestSupport {

  def right[A, B](e: Either[A, B]): B = e match {
    case Right(b) => b
    case Left(a)  => throw new AssertionError("expected Right, got Left(" + a + ")")
  }

  def runId(n: Int): RunId = right(RunId.parse("run-" + f"$n%032x"))

  def hex32(seed: String): String =
    IdHash.hex(IdHash.sha256(seed.getBytes(StandardCharsets.UTF_8))).take(32)

  def researcher(seed: String): ResearcherId = right(ResearcherId.parse("scr1:" + hex32(seed)))
  def work(seed: String): WorkId = right(WorkId.parse("scw1:" + hex32(seed)))
  def topic(seed: String): TopicId = right(TopicId.parse("sct1:" + hex32(seed)))
  def institution(seed: String): InstitutionId = right(InstitutionId.parse("sci1:" + hex32(seed)))

  val RenderPolicy = "render-v1"
  val ChunkPolicy = "chunk-v1"

  /** The rendering run's provenance. It is a different run from any ingestion run. */
  val renderRun: RunId = runId(0xabc)

  def provenance(recordId: String): Provenance = right(
    Provenance.create(
      "p8l1-synthetic-fixture",
      Vector(right(SourceRef.create(SourceType.ScholarchainDerived, "synthetic-v1", recordId))),
      None,
      renderRun,
      Some(RenderPolicy),
      None,
      None,
      None
    )
  )

  def fingerprint(
      modelId: String,
      dimension: Int = 8,
      metric: DistanceMetric = DistanceMetric.Cosine,
      modelVersion: String = "1"
  ): EmbeddingFingerprint =
    EmbeddingFingerprint(
      provider = "fake",
      modelId = modelId,
      modelVersion = modelVersion,
      dimension = dimension,
      distanceMetric = metric,
      normalization = "none",
      inputType = "document",
      dataType = VectorDataType.Float32,
      renderPolicyVersion = RenderPolicy,
      chunkPolicyVersion = ChunkPolicy
    )

  def unit(
      index: LogicalIndex,
      docId: String,
      text: String,
      ordinal: Int = 0,
      researchers: Vector[ResearcherId] = Vector.empty,
      topics: Vector[TopicId] = Vector.empty,
      communities: Vector[String] = Vector.empty
  ): EmbeddingWorkUnit =
    EmbeddingWorkUnit(
      logicalIndex = index,
      logicalDocumentId = docId,
      chunkOrdinal = ordinal,
      documentType = index.name.stripSuffix("-v1"),
      researcherIds = researchers,
      communityIds = communities,
      workIds = Vector.empty,
      timeWindow = Some(right(TimeWindow.create(2015, 2020))),
      topicIds = topics,
      institutionIds = Vector.empty,
      provenance = provenance(docId),
      sourcePointer = "synthetic-fixture:" + docId,
      renderPolicyVersion = RenderPolicy,
      chunkPolicyVersion = ChunkPolicy,
      text = text,
      contentRevision = ContentRevision.of(text)
    )

  import LogicalIndex._

  /** A storage-local mirror of the shape of fixture p8-l1-fixture-v1 (record 002 section 2): five
    * unique units, one per index, plus one exact duplicate of unit 1. The texts are synthetic and
    * are not rag's rendered texts.
    */
  def fixtureUnits: Vector[EmbeddingWorkUnit] = {
    val r1 = unit(
      ResearcherProfile,
      "researcher:R1",
      "Synthetic researcher R1 profile. Works on synthetic topic T1 with R2 and R3.",
      researchers = Vector(researcher("R1"))
    )
    Vector(
      r1,
      unit(
        CollaborationCommunity,
        "community:C1",
        "Synthetic community C1 of R1, R2 and R3.",
        communities = Vector("community-C1")
      ),
      unit(PaperAbstract, "work:W1", "Synthetic summary of work W1, not a real abstract."),
      unit(
        CollaborationPath,
        "path:R1-R2-R3",
        "Synthetic path R1 -> R2 -> R3.",
        researchers = Vector(researcher("R1"), researcher("R2"), researcher("R3"))
      ),
      unit(
        TopicInstitutionSummary,
        "topic-institution:T1-I1",
        "Synthetic topic T1 at synthetic institution I1.",
        topics = Vector(topic("T1"))
      ),
      r1
    )
  }

  /** A deterministic fake provider: value j of a text's vector is the big-endian int of SHA-256
    * bytes 0..3 over `fake|<modelId>|<modelVersion>|<j>|<text>`, scaled to [-1, 1]. No randomness,
    * no time, no hashCode.
    */
  final class FakeProvider(
      val fingerprint: EmbeddingFingerprint,
      val maxBatchSize: Int = 16,
      outputDimension: Option[Int] = None,
      transientFailuresFirst: Int = 0,
      permanentTexts: Set[String] = Set.empty,
      transientTexts: Set[String] = Set.empty,
      nanTexts: Set[String] = Set.empty,
      zeroTexts: Set[String] = Set.empty,
      interruptOnCall: Option[Int] = None,
      throwOnCall: Option[Int] = None,
      wrongCount: Boolean = false
  ) extends EmbeddingProvider {
    var calls: Int = 0
    var textsSent: Vector[String] = Vector.empty
    var batchSizes: Vector[Int] = Vector.empty

    def embed(texts: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]] = {
      calls += 1
      batchSizes = batchSizes :+ texts.size
      if (interruptOnCall.contains(calls)) throw new InterruptedException("simulated interruption")
      textsSent = textsSent ++ texts
      if (throwOnCall.contains(calls)) throw new IllegalStateException("simulated provider bug")
      if (calls <= transientFailuresFirst) Left(EmbeddingFailure.Transient("simulated throttling"))
      else if (texts.exists(permanentTexts.contains))
        Left(EmbeddingFailure.Permanent("simulated unsupported input"))
      else if (texts.exists(transientTexts.contains))
        Left(EmbeddingFailure.Transient("simulated timeout"))
      else if (wrongCount) Right(texts.drop(1).map(vectorOf))
      else
        Right(texts.map { t =>
          if (nanTexts.contains(t)) vectorOf(t).updated(0, Float.NaN)
          else if (zeroTexts.contains(t))
            Vector.fill(outputDimension.getOrElse(fingerprint.dimension))(0f)
          else vectorOf(t)
        })
    }

    def vectorOf(text: String): Vector[Float] =
      FakeProvider.vector(fingerprint, text, outputDimension.getOrElse(fingerprint.dimension))
  }

  object FakeProvider {
    def vector(fp: EmbeddingFingerprint, text: String, dimension: Int): Vector[Float] =
      Vector.tabulate(dimension) { j =>
        val d = IdHash.sha256(
          ("fake|" + fp.modelId + "|" + fp.modelVersion + "|" + j + "|" + text)
            .getBytes(StandardCharsets.UTF_8)
        )
        val i = ((d(0) & 0xff) << 24) | ((d(1) & 0xff) << 16) | ((d(2) & 0xff) << 8) | (d(3) & 0xff)
        (i.toDouble / Int.MaxValue.toDouble).toFloat
      }
  }

  def providers(fp: LogicalIndex => EmbeddingProvider): Map[LogicalIndex, EmbeddingProvider] =
    LogicalIndex.all.map(i => i -> fp(i)).toMap

  def allWith(fp: EmbeddingFingerprint): Map[LogicalIndex, EmbeddingProvider] =
    providers(_ => new FakeProvider(fp))

  def newStateDir(): Path = Files.createTempDirectory("p8l1-storage-test-")

  def deleteRecursively(dir: Path): Unit =
    if (Files.exists(dir)) {
      val stream = Files.walk(dir)
      try stream.sorted(Comparator.reverseOrder[Path]()).forEach(p => Files.delete(p))
      finally stream.close()
    }

  def withState[A](body: Path => A): A = {
    val dir = newStateDir()
    try body(dir)
    finally deleteRecursively(dir)
  }

  /** Every regular file under `dir` (relative path -> bytes), optionally filtered by prefix. */
  def snapshot(dir: Path, prefixes: Vector[String]): Map[String, Vector[Byte]] = {
    val stream = Files.walk(dir)
    try {
      val out = Map.newBuilder[String, Vector[Byte]]
      stream.forEach { p =>
        val rel = dir.relativize(p).toString.replace('\\', '/')
        if (Files.isRegularFile(p) && prefixes.exists(rel.startsWith) && !rel.endsWith(".tmp"))
          out += rel -> Files.readAllBytes(p).toVector
      }
      out.result()
    } finally stream.close()
  }

  def countFiles(dir: Path, suffix: String): Int =
    if (!Files.exists(dir)) 0
    else {
      val stream = Files.walk(dir)
      try stream.filter(p => Files.isRegularFile(p) && p.toString.endsWith(suffix)).count().toInt
      finally stream.close()
    }
}
