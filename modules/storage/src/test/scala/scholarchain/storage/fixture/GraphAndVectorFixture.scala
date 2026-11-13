package scholarchain.storage.fixture

import scholarchain.domain.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.neptune.*
import scholarchain.storage.vectors.*

/** Neptune and S3 Vectors inputs built from the S1 synthetic fixture. SYNTHETIC: texts say so, and
  * vectors are derived from hashes; they prove storage behavior only.
  */
object GraphAndVectorFixture {

  private def ok[A](what: String)(e: Either[Vector[ValidationError], A]): A =
    e.fold(errors => sys.error(what + ": " + errors.mkString("; ")), identity)

  // ---- Neptune ---------------------------------------------------------------------------------

  /** The profile chunk as a TextChunk node: supported by works 1 and 2, as the semantic-documents
    * artifact's source references state.
    */
  lazy val profileChunk: TextChunkInput =
    TextChunkInput(
      F.chunkId,
      F.researcherId(F.alpha).value,
      F.DocumentType,
      F.documentTextHash,
      F.semanticDocumentsArtifact.pointer,
      Vector(F.workId(F.work1), F.workId(F.work2)),
      Vector(F.work1.recordId, F.work2.recordId)
    )

  def neptuneInput(runId: RunId = F.runId): NeptuneLoadInput =
    NeptuneLoadInput(
      runId,
      SourceType.Dblp,
      F.Snapshot,
      F.SchemaRevision,
      F.ResolutionPolicy,
      F.window,
      F.graphInput,
      F.graphCounts,
      Vector(profileChunk)
    )

  lazy val loadFiles: Vector[LoadFile] =
    LoadFileBuilder.build(neptuneInput()).fold(e => sys.error(e.mkString("; ")), identity)

  lazy val supportingMap: Map[String, Vector[String]] =
    Map(F.edge.edgeId.value -> F.supportingWorks.workIds.map(_.value))

  val NodeCount = 14
  val RelationshipCount = 17
  val FileCount = 10

  // ---- S3 Vectors --------------------------------------------------------------------------------

  val EmbeddingModel = "synthetic-embedding-model-v1"
  val EmbeddingConfig = "synthetic-embedding-config-v1"
  val pin: EmbeddingPin = EmbeddingPin(EmbeddingModel, EmbeddingConfig)

  def spec(
      kind: VectorIndexKind,
      mode: IndexMode = IndexMode.Classic,
      metric: DistanceMetric = DistanceMetric.Cosine,
      dimension: Int = F.VectorDimension,
      embedding: EmbeddingPin = pin
  ): VectorIndexSpec =
    VectorIndexSpec(
      kind,
      IndexDefinition(
        kind.logicalName,
        VectorLimits.DataType,
        dimension,
        metric,
        MetadataSchema.NonFilterableKeys
      ),
      embedding,
      mode
    )

  val VectorBucket = "local-vector-bucket"

  private def chunk(entity: String, documentType: String, text: String): ChunkId =
    ok("chunk")(StableIds.chunkId(entity, F.Snapshot, documentType, None, IdHash.textHash(text)))

  private def doc(
      kind: VectorIndexKind,
      subjects: Vector[String],
      entity: String,
      text: String,
      refs: Map[String, MetaValue]
  ): VectorDocument = {
    val c =
      if (kind == VectorIndexKind.ResearcherProfile && text == F.documentText) F.chunkId
      else chunk(entity, kind.documentType, text)
    VectorDocument(
      kind,
      subjects,
      F.window,
      0,
      c,
      text,
      SourceType.Dblp,
      refs,
      F.runId,
      F.syntheticVector(c.value)
    )
  }

  private val alphaId = F.researcherId(F.alpha).value
  private val betaId = F.researcherId(F.beta).value

  val betaProfileText: String =
    "Synthetic researcher profile for storage tests only. It describes no real person: Synthetic " +
      "Author Beta coauthored two synthetic works with Synthetic Author Alpha in 2020 and 2021."

  lazy val profileAlpha: VectorDocument =
    doc(
      VectorIndexKind.ResearcherProfile,
      Vector(alphaId),
      alphaId,
      F.documentText,
      Map("researcherId" -> MetaValue.Str(alphaId))
    )

  lazy val profileBeta: VectorDocument =
    doc(
      VectorIndexKind.ResearcherProfile,
      Vector(betaId),
      betaId,
      betaProfileText,
      Map("researcherId" -> MetaValue.Str(betaId))
    )

  private def abstractOf(w: F.WorkSpec): VectorDocument = {
    val id = F.workId(w).value
    doc(
      VectorIndexKind.PaperAbstract,
      Vector(id),
      id,
      "Synthetic summary of " + w.title + " (" + w.year + ") for storage tests only.",
      Map("workId" -> MetaValue.Str(id), "year" -> MetaValue.num(w.year.toLong))
    )
  }

  lazy val abstract1: VectorDocument = abstractOf(F.work1)
  lazy val abstract2: VectorDocument = abstractOf(F.work2)

  lazy val pathAlphaBeta: VectorDocument =
    doc(
      VectorIndexKind.CollaborationPath,
      Vector(F.edge.researcherA.value, F.edge.researcherB.value),
      F.edge.edgeId.value,
      "Synthetic collaboration path for storage tests only: one hop through coauthor edge " +
        F.edge.edgeId.value + ".",
      Map(
        "startResearcherId" -> MetaValue.Str(F.edge.researcherA.value),
        "endResearcherId" -> MetaValue.Str(F.edge.researcherB.value),
        "pathLength" -> MetaValue.num(1L),
        "edgeIds" -> MetaValue.StrList(Vector(F.edge.edgeId.value))
      )
    )

  /** The replay load: five documents in three indexes, in load order. */
  lazy val replayLoads: Vector[(VectorIndexSpec, Vector[VectorDocument])] = Vector(
    spec(VectorIndexKind.ResearcherProfile) -> Vector(profileAlpha, profileBeta),
    spec(VectorIndexKind.PaperAbstract) -> Vector(abstract1, abstract2),
    spec(VectorIndexKind.CollaborationPath) -> Vector(pathAlphaBeta)
  )

  /** Synthetic, test-only community and topic references for the two indexes the replay does not
    * load. They are not graph data and are never loaded into Neptune.
    */
  val syntheticCommunityId = "synthetic-community-c1"
  lazy val syntheticTopicId: String =
    ok("topic")(StableIds.topicIdFromName(SourceType.Dblp, "synthetic test-only topic")).value

  lazy val communityDoc: VectorDocument =
    doc(
      VectorIndexKind.CollaborationCommunity,
      Vector(syntheticCommunityId),
      alphaId,
      "Synthetic community description for storage tests only.",
      Map("communityId" -> MetaValue.Str(syntheticCommunityId))
    )

  lazy val topicDoc: VectorDocument =
    doc(
      VectorIndexKind.TopicInstitutionSummary,
      Vector(syntheticTopicId),
      syntheticTopicId,
      "Synthetic topic summary for storage tests only.",
      Map("topicId" -> MetaValue.Str(syntheticTopicId))
    )
}
