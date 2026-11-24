package scholarchain.adversarial.embedding

// Independent test-engineer helpers for work order P8-T1 (LOCAL PREPARATION P8-L1).
//
// Written from modules/storage/EMBEDDING-LOCAL.md, modules/rag/EMBEDDING-RAG-LOCAL.md,
// prompts/embedding/** and record 002 only. Nothing here is copied from a module-local test
// helper. State lives in fresh temporary directories (see `TempDirs`), every text is synthetic,
// and nothing calls AWS, a network, or a model.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters._

import scholarchain.domain.{Provenance, ResearcherId, RunId, SourceRef, SourceType}
import scholarchain.storage.embedding._

object Emb {

  val Render: String = "render-v1"
  val Chunk: String = "chunk-v1"

  val FixedClock: EventClock = EventClock.fixed(Instant.parse("2026-01-01T00:00:00Z"))

  // ---- hashing, independent of the implementation -------------------------------------------

  def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  /** `sha256:<hex>` of the exact UTF-8 bytes, computed here without the storage code. */
  def revisionOf(text: String): String = "sha256:" + sha256Hex(utf8(text))

  // ---- identifiers --------------------------------------------------------------------------

  def runId(n: Int): RunId =
    RunId.parse(f"run-$n%032x").fold(e => throw new IllegalStateException(e.toString), identity)

  def researcher(n: Int): ResearcherId =
    ResearcherId
      .parse(f"scr1:$n%032x")
      .fold(e => throw new IllegalStateException(e.toString), identity)

  def documentTypeOf(index: LogicalIndex): String = index match {
    case LogicalIndex.ResearcherProfile       => "researcher-profile"
    case LogicalIndex.CollaborationCommunity  => "collaboration-community"
    case LogicalIndex.PaperAbstract           => "representative-paper"
    case LogicalIndex.CollaborationPath       => "collaboration-path"
    case LogicalIndex.TopicInstitutionSummary => "topic-institution-summary"
  }

  // ---- fingerprints -------------------------------------------------------------------------

  def fp(
      modelId: String = "adv-model-a",
      dimension: Int = 8,
      provider: String = "adv",
      modelVersion: String = "1",
      metric: DistanceMetric = DistanceMetric.Cosine,
      normalization: String = "l2-unit",
      inputType: String = "document",
      render: String = Render,
      chunk: String = Chunk
  ): EmbeddingFingerprint =
    EmbeddingFingerprint(
      provider,
      modelId,
      modelVersion,
      dimension,
      metric,
      normalization,
      inputType,
      VectorDataType.Float32,
      render,
      chunk
    )

  // ---- work units ---------------------------------------------------------------------------

  def unit(
      index: LogicalIndex,
      docId: String,
      text: String,
      run: RunId,
      ordinal: Int = 0,
      documentType: Option[String] = None,
      researchers: Vector[ResearcherId] = Vector.empty,
      sourcePointer: Option[String] = None,
      revision: Option[String] = None
  ): EmbeddingWorkUnit = {
    val rev = revision.getOrElse(revisionOf(text))
    val source = SourceRef
      .create(SourceType.ScholarchainDerived, "p8t1-synthetic", docId + "-" + ordinal)
      .fold(e => throw new IllegalStateException(e.toString), identity)
    val provenance = Provenance
      .create("p8t1-adversarial", Vector(source), None, run, Some(Render), None, None, Some(rev))
      .fold(e => throw new IllegalStateException(e.toString), identity)
    EmbeddingWorkUnit(
      logicalIndex = index,
      logicalDocumentId = docId,
      chunkOrdinal = ordinal,
      documentType = documentType.getOrElse(documentTypeOf(index)),
      researcherIds = researchers,
      communityIds = Vector.empty,
      workIds = Vector.empty,
      timeWindow = None,
      topicIds = Vector.empty,
      institutionIds = Vector.empty,
      provenance = provenance,
      sourcePointer = sourcePointer.getOrElse("local-adv:" + docId),
      renderPolicyVersion = Render,
      chunkPolicyVersion = Chunk,
      text = text,
      contentRevision = rev
    )
  }

  /** A synthetic five-index corpus plus one exact duplicate (six inputs, five unique). */
  def corpus(run: RunId): Vector[EmbeddingWorkUnit] = {
    val base = Vector(
      unit(
        LogicalIndex.ResearcherProfile,
        "adv-researcher-1",
        "Synthetic adversarial researcher one. Invented text for test P8-T1.",
        run
      ),
      unit(
        LogicalIndex.CollaborationCommunity,
        "adv-community-1",
        "Synthetic adversarial community one, with café and naïve non-ASCII words.",
        run
      ),
      unit(
        LogicalIndex.PaperAbstract,
        "adv-work-1",
        "Synthetic adversarial work one. Not a real abstract.\nSecond line.",
        run
      ),
      unit(
        LogicalIndex.CollaborationPath,
        "adv-path-1",
        "Synthetic adversarial path R1 -> R2 -> R3.",
        run
      ),
      unit(
        LogicalIndex.TopicInstitutionSummary,
        "adv-topic-1",
        "Synthetic adversarial topic T1 at institution I1.",
        run
      )
    )
    base :+ base.head
  }

  /** `n` units in one index, with distinct synthetic texts. */
  def manyUnits(
      index: LogicalIndex,
      n: Int,
      run: RunId,
      tag: String = "doc"
  ): Vector[EmbeddingWorkUnit] =
    (1 to n).toVector.map { i =>
      unit(index, s"adv-$tag-$i", s"Synthetic adversarial $tag number $i for test P8-T1.", run)
    }

  // ---- deterministic test vectors (an independent algorithm, not the rag fake) --------------

  def vec(modelId: String, dimension: Int, text: String): Vector[Float] = {
    val raw = (0 until dimension).toVector.map { j =>
      val h = MessageDigest
        .getInstance("SHA-256")
        .digest(utf8(modelId + "\u0000" + dimension + "\u0000" + j + "\u0000" + text))
      val i = ((h(0) & 0xff) << 24) | ((h(1) & 0xff) << 16) | ((h(2) & 0xff) << 8) | (h(3) & 0xff)
      i.toDouble / 2147483648.0
    }
    val fixed = if (raw.forall(_ == 0.0)) raw.updated(0, 1.0) else raw
    val n = math.sqrt(fixed.map(x => x * x).sum)
    fixed.map(x => (x / n).toFloat)
  }

  /** `fake-sha256-v1`, written here from prompts/embedding/fake-embedder-v1.md alone (P8-T2, N4).
    * Each field is framed `<utf8ByteLength>:<utf8 bytes>,`; the preimage is the tag, the scheme
    * version, then `m, v, d, j, t`. No production hashing code is called.
    */
  def fakeSha256V1(
      modelId: String,
      modelVersion: String,
      dimension: Int,
      text: String
  ): Vector[Float] = {
    def framed(s: String): Array[Byte] = {
      val b = utf8(s)
      utf8(b.length.toString + ":") ++ b ++ utf8(",")
    }
    val raw = (0 until dimension).toVector.map { j =>
      val fields = Vector(
        "scholarchain.p8l1.fake-embedder",
        "v1",
        modelId,
        modelVersion,
        dimension.toString,
        j.toString,
        text
      )
      val h = MessageDigest.getInstance("SHA-256").digest(fields.flatMap(f => framed(f)).toArray)
      val signed = java.nio.ByteBuffer.wrap(h, 0, 4).getInt // big-endian
      signed.toDouble / 2147483648.0
    }
    val fixed = if (raw.forall(_ == 0.0)) raw.updated(0, 1.0) else raw
    val n = math.sqrt(fixed.map(x => x * x).sum)
    fixed.map(x => (x / n).toFloat)
  }

  // ---- scripted provider --------------------------------------------------------------------

  type Behavior = (Int, Vector[String]) => Either[EmbeddingFailure, Vector[Vector[Float]]]

  final class ScriptedProvider(val fingerprint: EmbeddingFingerprint, val maxBatchSize: Int)(
      behavior: ScriptedProvider => Behavior
  ) extends EmbeddingProvider {
    private val counter = new AtomicInteger(0)
    private val sentBuf = ArrayBuffer.empty[String]
    private val batchBuf = ArrayBuffer.empty[Int]
    private lazy val b = behavior(this)

    def calls: Int = counter.get
    def sent: Vector[String] = synchronized(sentBuf.toVector)
    def batchSizes: Vector[Int] = synchronized(batchBuf.toVector)

    def honest(texts: Vector[String]): Vector[Vector[Float]] =
      texts.map(t => vec(fingerprint.modelId, fingerprint.dimension, t))

    def embed(texts: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]] = {
      val c = counter.incrementAndGet()
      synchronized {
        sentBuf ++= texts
        batchBuf += texts.size
      }
      b(c, texts)
    }
  }

  def honest(fingerprint: EmbeddingFingerprint, maxBatchSize: Int = 64): ScriptedProvider =
    new ScriptedProvider(fingerprint, maxBatchSize)(p => (_, t) => Right(p.honest(t)))

  def scripted(fingerprint: EmbeddingFingerprint, maxBatchSize: Int = 64)(
      f: (ScriptedProvider, Int, Vector[String]) => Either[EmbeddingFailure, Vector[Vector[Float]]]
  ): ScriptedProvider =
    new ScriptedProvider(fingerprint, maxBatchSize)(p => (c, t) => f(p, c, t))

  def all(p: EmbeddingProvider): Map[LogicalIndex, EmbeddingProvider] =
    LogicalIndex.all.map(i => i -> p).toMap

  def ingestion(
      dir: Path,
      bounds: IngestionBounds = IngestionBounds.Default,
      clock: EventClock = FixedClock
  ): EmbeddingIngestion = new EmbeddingIngestion(dir, bounds, clock)

  def ok(r: Either[IngestionRefusal, IngestionReport]): IngestionReport =
    r.fold(f => throw new AssertionError("unexpected refusal " + f), identity)

  // ---- temporary state ----------------------------------------------------------------------
  //
  // Temporary directories come from the `TempDirs` suite trait, which creates them under the
  // build's target directory and deletes them after each suite (work order P8-T2, N3).

  def files(dir: Path): Vector[Path] =
    if (!Files.exists(dir)) Vector.empty
    else {
      val s = Files.walk(dir)
      try s.iterator().asScala.filter(p => Files.isRegularFile(p)).toVector.sortBy(_.toString)
      finally s.close()
    }

  def rel(dir: Path, p: Path): String = dir.relativize(p).toString.replace('\\', '/')

  /** Relative path to content digest. Event lines lose their `recordedAt` when `dropTime` is set,
    * which is the only time field the storage document names.
    */
  def snapshot(dir: Path, dropTime: Boolean = false, under: String = ""): Map[String, String] =
    files(dir.resolve(under)).map { p =>
      val r = rel(dir, p)
      val bytes = Files.readAllBytes(p)
      val content =
        if (dropTime && r.startsWith("events/") && r.endsWith(".jsonl")) {
          val lines =
            new String(bytes, StandardCharsets.UTF_8).split("\n").toVector.filter(_.nonEmpty)
          sha256Hex(
            utf8(
              lines
                .map { l =>
                  val o = ujson.read(l).obj
                  o.remove("recordedAt")
                  ujson.write(o)
                }
                .mkString("\n")
            )
          )
        } else sha256Hex(bytes)
      r -> content
    }.toMap

  def diff(a: Map[String, String], b: Map[String, String]): Vector[String] =
    (a.keySet ++ b.keySet).toVector.sorted.flatMap { k =>
      (a.get(k), b.get(k)) match {
        case (Some(x), Some(y)) if x == y => None
        case (x, y) => Some(k + ": " + x.map(_.take(12)) + " vs " + y.map(_.take(12)))
      }
    }

  def generationDir(dir: Path, gid: GenerationId): Path =
    dir
      .resolve("indexes")
      .resolve(gid.logicalIndex.name)
      .resolve("generations")
      .resolve(gid.fingerprintId)

  def gid(index: LogicalIndex, f: EmbeddingFingerprint): GenerationId = GenerationId(index, f.id)

  def key(u: EmbeddingWorkUnit): String =
    u.vectorKey.fold(p => throw new IllegalStateException(p.toString), identity)

  def documentFile(dir: Path, revision: String): Path =
    dir.resolve("documents").resolve("sha256").resolve(revision.stripPrefix("sha256:") + ".txt")

  def queueItems(dir: Path, run: RunId, index: LogicalIndex): Vector[QueueItem] =
    new ManifestQueue(dir, run.value).items(index)

  def allVectorFiles(dir: Path): Vector[Path] =
    files(dir.resolve("indexes")).filter(p => rel(dir, p).contains("/vectors/"))
}
