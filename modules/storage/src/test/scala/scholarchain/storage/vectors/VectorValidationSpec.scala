package scholarchain.storage.vectors

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.config.VectorIndexes
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.s3.InMemoryObjectStore

/** Index definitions, the five-index catalog, and record validation against record-003 limits. */
class VectorValidationSpec extends AnyFunSuite {

  private val profile = G.spec(VectorIndexKind.ResearcherProfile)

  private def loader =
    new VectorLoader(
      new InMemoryVectorStore(IndexMode.Classic),
      new InMemoryObjectStore,
      TestSupport.zones,
      G.VectorBucket,
      TestSupport.timing().retrier
    )

  private def problems(spec: VectorIndexSpec, d: VectorDocument): String =
    loader.record(spec, d).left.toOption.getOrElse(Vector.empty).mkString("\n")

  test(
    "the catalog maps the five core index names, with dimension, distance, float32 and model pin"
  ) {
    val names = VectorIndexes(
      "researcher-profile-v1",
      "collaboration-community-v1",
      "paper-abstract-v1",
      "collaboration-path-v1",
      "topic-institution-summary-v1"
    )
    val params = VectorIndexKind.values.toVector.map { k =>
      k -> IndexParameters(
        8,
        if (k == VectorIndexKind.TopicInstitutionSummary) DistanceMetric.Euclidean
        else DistanceMetric.Cosine,
        G.pin,
        IndexMode.Classic
      )
    }.toMap
    val catalog =
      VectorIndexCatalog.fromCore(names, params).fold(e => fail(e.mkString("; ")), identity)
    assert(catalog.size == 5)
    assert(catalog.values.map(_.indexName).toSet == VectorIndexKind.values.map(_.logicalName).toSet)
    catalog.values.foreach { s =>
      assert(s.definition.dataType == "float32")
      assert(s.definition.nonFilterableMetadataKeys == MetadataSchema.NonFilterableKeys)
      assert(s.embedding == G.pin)
    }
    assert(VectorIndexCatalog.fromCore(names, params - VectorIndexKind.PaperAbstract).isLeft)
    assert(VectorIndexCatalog.fromCore(names.copy(paths = names.abstracts), params).isLeft)
  }

  test("index definitions follow the record-003 limits") {
    val d = profile.definition
    assert(IndexDefinition.problems(d).isEmpty)
    assert(IndexDefinition.problems(d.copy(dimension = 0)).nonEmpty)
    assert(IndexDefinition.problems(d.copy(dimension = 4097)).nonEmpty)
    assert(IndexDefinition.problems(d.copy(dimension = 4096)).isEmpty)
    assert(IndexDefinition.problems(d.copy(dataType = "float64")).nonEmpty)
    assert(IndexDefinition.problems(d.copy(indexName = "ab")).nonEmpty)
    assert(IndexDefinition.problems(d.copy(indexName = "a" * 64)).nonEmpty)
    assert(
      IndexDefinition
        .problems(d.copy(nonFilterableMetadataKeys = (1 to 11).map("k" + _).toVector))
        .nonEmpty
    )
    assert(IndexDefinition.problems(d.copy(nonFilterableMetadataKeys = Vector("k" * 64))).nonEmpty)
    assert(MetadataSchema.NonFilterableKeys.size <= VectorLimits.MaxNonFilterableKeys)
  }

  test("the five sample documents build valid records with compact metadata and no text") {
    val docs = Vector(
      VectorIndexKind.ResearcherProfile -> G.profileAlpha,
      VectorIndexKind.PaperAbstract -> G.abstract1,
      VectorIndexKind.CollaborationPath -> G.pathAlphaBeta,
      VectorIndexKind.CollaborationCommunity -> G.communityDoc,
      VectorIndexKind.TopicInstitutionSummary -> G.topicDoc
    )
    docs.foreach { case (k, d) =>
      val spec =
        G.spec(
          k,
          metric =
            if (k == VectorIndexKind.TopicInstitutionSummary) DistanceMetric.Euclidean
            else DistanceMetric.Cosine
        )
      val r =
        loader.record(spec, d).fold(e => fail(k.logicalName + ": " + e.mkString("; ")), identity)
      assert(r.data.size == 8)
      assert(!r.metadata.values.exists { case MetaValue.Str(s) => s == d.text; case _ => false })
      assert(r.metadata("textHash") == MetaValue.Str(IdHash.textHash(d.text)))
      assert(
        r.metadata("textS3Uri")
          .asInstanceOf[MetaValue.Str]
          .value
          .startsWith("s3://local-fixture-bucket/zone-semantic-context/semantic-text/")
      )
      assert(MetadataSchema.filterableBytes(r.metadata, MetadataSchema.NonFilterableKeys) <= 2048)
    }
  }

  test("the vector key is the stable logical document key; chunkId stays in metadata") {
    val r = loader.record(profile, G.profileAlpha).toOption.get
    assert(r.key == "researcher-profile|" + F.researcherId(F.alpha).value + "|2020-2022|0")
    assert(r.metadata("chunkId") == MetaValue.Str(F.chunkId.value))
    val path =
      loader.record(G.spec(VectorIndexKind.CollaborationPath), G.pathAlphaBeta).toOption.get
    assert(
      path.key == "collaboration-path|" + F.edge.researcherA.value + "|" + F.edge.researcherB.value + "|2020-2022|0"
    )
  }

  test("wrong dimension, NaN, Infinity, float32 overflow and cosine zero vectors are rejected") {
    val d = G.profileAlpha
    assert(
      problems(profile, d.copy(embedding = d.embedding.take(7)))
        .contains("does not match the index dimension 8")
    )
    assert(
      problems(profile, d.copy(embedding = d.embedding.updated(0, Double.NaN)))
        .contains("NaN and Infinity")
    )
    assert(
      problems(profile, d.copy(embedding = d.embedding.updated(0, Double.PositiveInfinity)))
        .contains("NaN and Infinity")
    )
    assert(
      problems(profile, d.copy(embedding = d.embedding.updated(0, 1e300)))
        .contains("overflows float32")
    )
    assert(problems(profile, d.copy(embedding = Vector.fill(8)(0.0))).contains("all-zero vector"))
    assert(problems(profile, d.copy(embedding = Vector.fill(8)(1e-50))).contains("all-zero vector"))
    val euclid = G.spec(VectorIndexKind.ResearcherProfile, metric = DistanceMetric.Euclidean)
    assert(problems(euclid, d.copy(embedding = Vector.fill(8)(0.0))).isEmpty)
  }

  test("key length is bounded at 1,024 characters") {
    assert(VectorChecks.keyProblem("k" * 1024).isEmpty)
    assert(VectorChecks.keyProblem("k" * 1025).nonEmpty)
    assert(VectorChecks.keyProblem("").nonEmpty)
    assert(VectorChecks.keyProblem("😀" * 1024).isEmpty)
  }

  test("missing, unexpected, ill-typed and loader-owned metadata are rejected") {
    val d = G.profileAlpha
    assert(
      problems(profile, d.copy(references = Map.empty)).contains("missing metadata researcherId")
    )
    assert(
      problems(profile, d.copy(references = d.references + ("workId" -> MetaValue.Str("dblp:x"))))
        .contains("unexpected metadata workId")
    )
    assert(
      problems(profile, d.copy(references = d.references + ("topicId" -> MetaValue.num(3))))
        .contains("topicId must be string")
    )
    assert(
      problems(profile, d.copy(references = d.references + ("runId" -> MetaValue.Str("run-x"))))
        .contains("reference runId is set by the loader")
    )
    assert(
      problems(profile, d.copy(references = d.references + ("topicId" -> MetaValue.Str(""))))
        .contains("non-empty")
    )
    assert(
      problems(profile, d.copy(subjectIds = Vector(F.researcherId(F.beta).value)))
        .contains("subject IDs must equal")
    )
    assert(problems(profile, d.copy(kind = VectorIndexKind.PaperAbstract)).contains("cannot enter"))
    assert(problems(profile, d.copy(text = "")).contains("text must be non-empty"))
    val topicNoRef = G.topicDoc.copy(references = Map.empty)
    assert(
      problems(G.spec(VectorIndexKind.TopicInstitutionSummary), topicNoRef)
        .contains("topicId or institutionId")
    )
  }

  test(
    "oversized metadata is rejected: filterable over 2 KB, total over 40 KB, more than 50 keys"
  ) {
    val d = G.abstract1
    val spec = G.spec(VectorIndexKind.PaperAbstract)
    val bigVenue = d.copy(references = d.references + ("venueId" -> MetaValue.Str("v" * 2100)))
    assert(problems(spec, bigVenue).contains("filterable metadata is"))
    val big = (1 to 60).map(i => "k" + i -> MetaValue.Str("x" * 800)).toMap
    val lim = MetadataSchema.limitProblems(big, MetadataSchema.NonFilterableKeys).mkString("\n")
    assert(lim.contains("metadata has 60 keys"))
    assert(lim.contains("bytes; at most 40960"))
    val nonFilterableHeavy = Map("textS3Uri" -> MetaValue.Str("x" * 3000))
    assert(
      MetadataSchema.limitProblems(nonFilterableHeavy, MetadataSchema.NonFilterableKeys).isEmpty
    )
  }

  test("a document of another embedding pin cannot be built for the index") {
    val other = G.spec(
      VectorIndexKind.ResearcherProfile,
      embedding = EmbeddingPin("other-model", "other-config-v2")
    )
    val r = loader.record(other, G.profileAlpha).toOption.get
    assert(
      MetadataSchema.problems(profile, r.metadata).exists(_.contains("embeddingModel differs"))
    )
  }
}
