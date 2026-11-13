package scholarchain.storage.embedding

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._

class VectorWriteValidationSpec extends AnyFunSuite {

  private val fp = fingerprint("fake-hash-a")
  private val ingestRun = runId(1).value

  private def record(u: EmbeddingWorkUnit, f: EmbeddingFingerprint = fp): StoredVector = {
    val key = right(u.vectorKey)
    StoredVector(
      key,
      u.logicalChunk,
      u.contentRevision,
      f.id,
      f.dimension,
      FakeProvider.vector(f, u.text, f.dimension),
      VectorMetadataSchema.forUnit(
        u,
        f,
        f.id,
        LocalTextPointer.forRevision(u.contentRevision),
        ingestRun
      ),
      u.provenance
    )
  }

  private def setup(
      dir: Path,
      f: EmbeddingFingerprint = fp
  ): (LocalGenerationStore, GenerationId) = {
    val store = new LocalGenerationStore(dir)
    val info = store.create(LogicalIndex.ResearcherProfile, f, ingestRun)
    (store, info.id)
  }

  private val u1 = unit(LogicalIndex.ResearcherProfile, "researcher:R1", "Synthetic R1.")
  private val u2 = unit(LogicalIndex.ResearcherProfile, "researcher:R2", "Synthetic R2.")

  private def rejected(e: Either[WriteRejection, WriteOutcome]): WriteRejection =
    e.left.getOrElse(fail("expected a rejection, got " + e))

  test(
    "a valid vector is written once; an identical rewrite is AlreadyPresent and changes nothing"
  ) {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      assert(store.writeVector(gid, fp, r) == Right(WriteOutcome.Written))
      val path = store.vectorPath(gid, r.vectorKey)
      val before = Files.readAllBytes(path).toVector
      assert(store.writeVector(gid, fp, r) == Right(WriteOutcome.AlreadyPresent))
      assert(Files.readAllBytes(path).toVector == before)
      assert(store.readVector(gid, r.vectorKey).contains(r))
    }
  }

  test(
    "an existing key with a different chunk or text is a recorded collision, never an overwrite"
  ) {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r1 = record(u1)
      assert(store.writeVector(gid, fp, r1) == Right(WriteOutcome.Written))
      val path = store.vectorPath(gid, r1.vectorKey)
      val before = Files.readAllBytes(path).toVector
      val other = record(u2).copy(vectorKey = r1.vectorKey)
      val rej = rejected(store.writeVector(gid, fp, other))
      assert(rej.code == "key-collision")
      assert(Files.readAllBytes(path).toVector == before)
      val sameChunkOtherText = record(
        unit(LogicalIndex.ResearcherProfile, "researcher:R1", "Synthetic R1, revised.")
      ).copy(vectorKey = r1.vectorKey)
      assert(rejected(store.writeVector(gid, fp, sameChunkOtherText)).code == "key-collision")
      assert(Files.readAllBytes(path).toVector == before)
    }
  }

  test("a wrong dimension is rejected before any write") {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      val wide = r.copy(values = FakeProvider.vector(fp, u1.text, 16), dimension = 16)
      assert(rejected(store.writeVector(gid, fp, wide)) == WriteRejection.DimensionMismatch(8, 16))
      val short = r.copy(values = r.values.take(7))
      assert(rejected(store.writeVector(gid, fp, short)) == WriteRejection.DimensionMismatch(8, 7))
      assert(!Files.exists(store.vectorPath(gid, r.vectorKey)))
    }
  }

  test("NaN and both infinities are rejected") {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      for (bad <- Vector(Float.NaN, Float.PositiveInfinity, Float.NegativeInfinity)) {
        val rej = rejected(store.writeVector(gid, fp, r.copy(values = r.values.updated(3, bad))))
        assert(rej == WriteRejection.NonFiniteValue(3))
      }
      assert(!Files.exists(store.vectorPath(gid, r.vectorKey)))
    }
  }

  test("an all-zero vector is rejected for cosine and accepted for euclidean") {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1).copy(values = Vector.fill(8)(0f))
      assert(rejected(store.writeVector(gid, fp, r)).code == "zero-vector-cosine")
      val euclid = fingerprint("fake-hash-a", metric = DistanceMetric.Euclidean)
      val (store2, gid2) = setup(dir, euclid)
      val e = record(u1, euclid).copy(values = Vector.fill(8)(0f))
      assert(store2.writeVector(gid2, euclid, e) == Right(WriteOutcome.Written))
    }
  }

  test(
    "malformed metadata is rejected: missing, unknown, wrongly typed, empty list, inconsistent"
  ) {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      val m = r.metadata.values
      def withMeta(values: Map[String, MetadataValue]) = r.copy(metadata = VectorMetadata(values))
      val cases = Vector(
        m - "contentRevision",
        m + ("freeText" -> MetadataValue.Str("x")),
        m + ("chunkOrdinal" -> MetadataValue.Str("0")),
        m + ("topicIds" -> MetadataValue.StrList(Vector.empty)),
        m + ("textPointer" -> MetadataValue.Str("s3://bucket/key")),
        m - "endYear",
        m + ("logicalDocumentId" -> MetadataValue.Str("researcher:R9"))
      )
      cases.foreach { values =>
        assert(rejected(store.writeVector(gid, fp, withMeta(values))).code == "metadata-invalid")
      }
      assert(!Files.exists(store.vectorPath(gid, r.vectorKey)))
    }
  }

  test("oversize metadata is rejected: long text, filterable over 2 KB, more than 50 keys") {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      val m = r.metadata.values
      def withMeta(values: Map[String, MetadataValue]) = r.copy(metadata = VectorMetadata(values))
      val longText = m + ("sourcePointer" -> MetadataValue.Str("x" * 600))
      assert(rejected(store.writeVector(gid, fp, withMeta(longText))).code == "metadata-oversize")
      val manyIds = (1 to 70).map(i => researcher("R" + i).value).toVector
      val filterable = m + ("researcherIds" -> MetadataValue.StrList(manyIds))
      val (total, filterableBytes) = VectorMetadataSchema.sizes(VectorMetadata(filterable))
      assert(filterableBytes > 2048 && total < 40960)
      assert(rejected(store.writeVector(gid, fp, withMeta(filterable))).code == "metadata-oversize")
      val manyKeys = m ++ (1 to 40).map(i => ("extra" + i) -> MetadataValue.Str("v"))
      assert(manyKeys.size > 50)
      assert(rejected(store.writeVector(gid, fp, withMeta(manyKeys))).code == "metadata-oversize")
    }
  }

  test("keys outside 1..1024 and a record of another fingerprint are rejected") {
    withState { dir =>
      val (store, gid) = setup(dir)
      val r = record(u1)
      assert(rejected(store.writeVector(gid, fp, r.copy(vectorKey = ""))).code == "key-invalid")
      assert(
        rejected(store.writeVector(gid, fp, r.copy(vectorKey = "k" * 1025))).code == "key-invalid"
      )
      val b = fingerprint("fake-hash-b")
      assert(rejected(store.writeVector(gid, fp, record(u1, b))).code == "fingerprint-mismatch")
      assert(rejected(store.writeVector(gid, b, record(u1, b))).code == "fingerprint-mismatch")
    }
  }

  test("the metadata schema and reference limits are compact and labeled as reference data") {
    assert(VectorMetadataSchema.nonFilterableKeys.size <= 10)
    assert(VectorMetadataSchema.fields.size <= 50)
    val limits = S3VectorsReferenceLimits
    assert(limits.Label.contains("REFERENCE DATA") && limits.Label.contains("not a contract"))
    assert(limits.MaxTotalMetadataBytes == 40960 && limits.MaxFilterableMetadataBytes == 2048)
    assert(limits.MaxMetadataKeysPerVector == 50 && limits.MaxNonFilterableKeysPerIndex == 10)
    assert(limits.MaxKeyLength == 1024 && limits.MaxDimension == 4096)
    val meta = record(u1).metadata
    assert(VectorMetadataSchema.validate(meta).isEmpty)
    // The text itself is never metadata: only a local pointer and the revision.
    assert(!meta.values.values.exists(_ == MetadataValue.Str(u1.text)))
    assert(meta.str("textPointer").exists(_.startsWith("local://")))
  }
}
