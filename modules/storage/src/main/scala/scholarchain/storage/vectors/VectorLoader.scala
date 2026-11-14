package scholarchain.storage.vectors

import scala.collection.mutable

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*

/** One semantic document to embed and store. Rendering, chunking and the embedding model belong to
  * rag-engineer; this storage-local shape is a Phase 8 proposal. `embedding` is the model output
  * for `text` (synthetic in tests).
  */
final case class VectorDocument(
    kind: VectorIndexKind,
    subjectIds: Vector[String],
    window: TimeWindow,
    ordinal: Int,
    chunkId: ChunkId,
    text: String,
    sourceDataset: SourceType,
    references: Map[String, MetaValue],
    runId: RunId,
    embedding: Vector[Double]
)

/** Stable logical document keys.
  *
  * `<documentType>|<subject ID>[|<subject ID>]|<startYear>-<endYear>|<ordinal>`, with the fixed
  * subject arity of the index (one researcher, community, work, or topic-or-institution; two path
  * endpoints). Subject IDs are core IDs or tokens without `|`, so the key is injective.
  *
  * Why a stable logical key and not the content-addressed core `chunkId`: one logical document maps
  * to one key, so a replay or a lost acknowledgement resolves by key; a changed text under the same
  * key surfaces as a conflict instead of leaving a stale near-duplicate that queries would return
  * beside the fresh one; and the core `chunkId` (which hashes the text) is kept in metadata, so the
  * vector still pins exactly which text it embeds. Because a put overwrites a key completely, every
  * write is decided by reading first.
  */
object VectorKeys {

  def key(doc: VectorDocument): Either[String, String] = {
    val k = doc.kind
    if (doc.subjectIds.size != k.subjectArity)
      Left(k.logicalName + " needs " + k.subjectArity + " subject IDs, got " + doc.subjectIds.size)
    else if (doc.subjectIds.exists(s => s == null || !Text.isToken(s) || s.contains("|")))
      Left("a subject ID must be a token without '|'")
    else if (doc.ordinal < 0) Left("ordinal must not be negative")
    else
      Right(
        (Vector(k.documentType) ++ doc.subjectIds ++ Vector(
          doc.window.startYear.toString + "-" + doc.window.endYear,
          doc.ordinal.toString
        )).mkString("|")
      )
  }

  /** The references a subject must equal, per index. */
  def subjectProblem(doc: VectorDocument): Option[String] = {
    def ref(name: String): Option[String] = doc.references.get(name).collect {
      case MetaValue.Str(s) => s
    }
    val expected: Vector[Option[String]] = doc.kind match {
      case VectorIndexKind.ResearcherProfile      => Vector(ref("researcherId"))
      case VectorIndexKind.CollaborationCommunity => Vector(ref("communityId"))
      case VectorIndexKind.PaperAbstract          => Vector(ref("workId"))
      case VectorIndexKind.CollaborationPath      =>
        Vector(ref("startResearcherId"), ref("endResearcherId"))
      case VectorIndexKind.TopicInstitutionSummary =>
        Vector(ref("topicId").orElse(ref("institutionId")))
    }
    Option.when(expected != doc.subjectIds.map(Some(_)))(
      "subject IDs must equal the index's subject references"
    )
  }
}

/** What one vector load did. `counts` counts vectors; `texts` are the create-only text objects. */
final case class VectorLoadReport(
    indexName: String,
    binding: ItemResult,
    index: ItemResult,
    texts: Vector[ItemResult],
    vectors: Vector[ItemResult]
) {
  def counts: WriteCounts = WriteCounts.of(vectors)
  def textCounts: WriteCounts = WriteCounts.of(texts)
}

/** Loads semantic documents into one index.
  *
  *   1. Validate every document and build its record (key, float32 data, compact metadata). Invalid
  *      documents and every document of a key that appears twice are Rejected before any call.
  *   2. Read the index binding v2 (semantic-context
  *      `vector-index-bindings/v2/bucket=<bucket>/index=<name>/binding.json`, [[IndexBinding]]) and
  *      check it strictly against the spec. An absent, invalid or different binding Rejects the
  *      whole load: migrate by rebuilding into a new index version. The loader never writes a
  *      binding (WO-7C-4); bindings are published outside storage.
  *   3. Read the index (`getIndex`): it must already exist with the same definition. The loader
  *      never creates an index; a missing index Rejects the load, with no fallback to creation.
  *   4. Write each document's authoritative text create-only to ordinary S3 at a content-addressed
  *      key, BEFORE its vector, so a vector never points at missing text.
  *   5. Read before write (GetVectors, at most 100 keys per call): an identical stored record is
  *      Unchanged; a stored record of another embedding model or configuration is Rejected; any
  *      other difference is a conflict, Rejected. The stored vector is never overwritten.
  *   6. Put the rest in batches of at most 500 and within the request-size estimate. After an
  *      unknown outcome or a transient failure the next attempt reads the batch keys again: a
  *      record now stored identically is Unchanged (this load's own write), an absent one is put
  *      again.
  */
final class VectorLoader(
    vectors: VectorStorePort,
    objects: ObjectStorePort,
    zones: ZoneMap,
    vectorBucket: String,
    retrier: Retrier
) {

  private val writer = new ImmutableObjectWriter(objects, retrier)

  val BindingSchema = "storage-vector-index-binding-v1"

  def textRelativeKey(doc: VectorDocument): String =
    "semantic-text/" + doc.kind.documentType + "/sha256=" + ContentHash.hexOf(
      IdHash.textHash(doc.text)
    ) +
      ".txt"

  def textRef(doc: VectorDocument): ObjectRef =
    ArtifactKeys.ref(zones, LogicalZone.SemanticContext, textRelativeKey(doc))

  def textUri(doc: VectorDocument): String = {
    val r = textRef(doc)
    "s3://" + r.bucket + "/" + r.key
  }

  /** The legacy v1 binding location and bytes (`storage-vector-index-binding-v1`). Since WO-7C-4
    * the loader neither writes nor accepts a v1 binding on the release path; these remain for the
    * standalone default mode of [[scholarchain.storage.replay.PreWriteGuard]] and for the v1 golden
    * example.
    */
  def bindingRef(spec: VectorIndexSpec): ObjectRef =
    ArtifactKeys.ref(
      zones,
      LogicalZone.SemanticContext,
      "vector-index-bindings/index=" + spec.indexName + "/binding.json"
    )

  def bindingBytes(spec: VectorIndexSpec): ByteContent = {
    val d = spec.definition
    ByteContent.utf8(
      CanonicalJson.pretty(
        Enc.obj(
          "schemaVersion" -> Enc.str(BindingSchema),
          "indexName" -> Enc.str(d.indexName),
          "logicalIndex" -> Enc.str(spec.kind.logicalName),
          "dataType" -> Enc.str(d.dataType),
          "dimension" -> Enc.int(d.dimension),
          "distanceMetric" -> Enc.str(d.distanceMetric.wire),
          "nonFilterableMetadataKeys" -> Enc.strings(d.nonFilterableMetadataKeys),
          "embeddingModel" -> Enc.str(spec.embedding.model),
          "embeddingConfigRevision" -> Enc.str(spec.embedding.configRevision),
          "metadataSchema" -> Enc.str(MetadataSchema.Version),
          "declaredMode" -> Enc.str(spec.mode.wire)
        )
      )
    )
  }

  /** The record of a document, or every reason it cannot be stored in this index. */
  def record(spec: VectorIndexSpec, doc: VectorDocument): Either[Vector[String], VectorRecord] = {
    val keyE = VectorKeys.key(doc)
    val dataE = VectorChecks.data(doc.embedding, spec.definition)
    val textHash = IdHash.textHash(doc.text)
    val metadata: Map[String, MetaValue] = doc.references ++ Map(
      "documentType" -> MetaValue.Str(doc.kind.documentType),
      "sourceDataset" -> MetaValue.Str(doc.sourceDataset.wire),
      "windowStartYear" -> MetaValue.num(doc.window.startYear.toLong),
      "windowEndYear" -> MetaValue.num(doc.window.endYear.toLong),
      "chunkId" -> MetaValue.Str(doc.chunkId.value),
      "embeddingModel" -> MetaValue.Str(spec.embedding.model),
      "embeddingConfigRevision" -> MetaValue.Str(spec.embedding.configRevision),
      "metadataSchema" -> MetaValue.Str(MetadataSchema.Version),
      "runId" -> MetaValue.Str(doc.runId.value),
      "textHash" -> MetaValue.Str(textHash),
      "textS3Uri" -> MetaValue.Str(textUri(doc))
    )
    val overlap = doc.references.keySet
      .intersect(MetadataSchema.CommonKeys.toSet)
      .toVector
      .sorted
      .map("reference " + _ + " is set by the loader")
    val problems =
      Vector(
        Option.when(doc.kind != spec.kind)(
          "a " + doc.kind.logicalName + " document cannot enter " + spec.indexName
        ),
        Option.when(doc.text == null || doc.text.isEmpty || !Text.isWellFormed(doc.text))(
          "text must be non-empty, well-formed text"
        )
      ).flatten ++ keyE.left.toOption.toVector ++ VectorKeys.subjectProblem(doc).toVector ++
        dataE.left.toOption.getOrElse(Vector.empty) ++ overlap ++
        MetadataSchema.problems(spec, metadata)
    if (problems.nonEmpty) Left(problems)
    else Right(VectorRecord(keyE.toOption.get, dataE.toOption.get, metadata))
  }

  private def outcomeOf(run: RetryResult[ItemOutcome]): ItemOutcome =
    run.result match {
      case Right(o)                                                      => o
      case Left(f) if f.failureClass == FailureClass.PermanentValidation =>
        ItemOutcome.Rejected(f.toString)
      case Left(f) => ItemOutcome.Failed(f)
    }

  /** Read-only: the physical index must already exist with exactly `spec.definition`. The loader
    * never creates an index (WO-7C-4); an absent index is Rejected, a read failure Failed.
    */
  def checkIndex(spec: VectorIndexSpec): ItemResult = {
    val run = retrier.run { _ =>
      vectors.getIndex(vectorBucket, spec.indexName).map {
        case Some(d) if d == spec.definition => ItemOutcome.Unchanged
        case Some(d)                         =>
          ItemOutcome.Rejected("index " + spec.indexName + " exists with another definition: " + d)
        case None =>
          ItemOutcome.Rejected(
            "index " + spec.indexName + " does not exist in bucket " + vectorBucket +
              "; the loader never creates an index (it is provisioned outside storage)"
          )
      }
    }
    ItemResult("index " + spec.indexName, outcomeOf(run), run.attempts)
  }

  /** Read-only: the binding v2 object of `spec` in this bucket must exist, parse strictly, and
    * agree with `spec` (and with `expected`, when given). The loader never writes a binding.
    */
  def checkBinding(spec: VectorIndexSpec, expected: Option[IndexBindingV2]): ItemResult = {
    val ref = IndexBinding.ref(zones, vectorBucket, spec.indexName)
    val rebuild = "; rebuild into a new index version"
    val run = retrier.run { _ =>
      objects.get(ref).map {
        case None =>
          ItemOutcome.Rejected(
            "no binding v2 at " + ref + "; bindings are published outside storage and the " +
              "loader never writes one"
          )
        case Some(o) =>
          IndexBinding.parse(o.content) match {
            case Left(ps) =>
              ItemOutcome.Rejected(
                "binding at " + ref + " is not a valid v2 binding: " + ps.mkString("; ")
              )
            case Right(b) =>
              val own = Vector(
                Option.when(b.bucket != vectorBucket)("bucket " + b.bucket),
                Option.when(b.indexName != spec.indexName)("indexName " + b.indexName),
                Option
                  .when(b.logicalIndex != spec.kind.logicalName)("logicalIndex " + b.logicalIndex),
                Option.when(b.definition != spec.definition)("definition " + b.definition),
                Option.when(b.metadataSchema != MetadataSchema.Version)(
                  "metadataSchema " + b.metadataSchema
                ),
                Option.when(b.embeddingModel != spec.embedding.model)(
                  "embeddingModel " + b.embeddingModel
                ),
                Option.when(b.embeddingConfigRevision != spec.embedding.configRevision)(
                  "embeddingConfigRevision " + b.embeddingConfigRevision
                ),
                Option.when(b.declaredMode != spec.mode)("declaredMode " + b.declaredMode.wire)
              ).flatten ++ expected.toVector.flatMap(IndexBinding.differences(b, _))
              if (own.isEmpty) ItemOutcome.Unchanged
              else
                ItemOutcome.Rejected(
                  "index " + spec.indexName + " is bound to another definition, model or " +
                    "configuration (" + own.mkString("; ") + ")" + rebuild
                )
          }
      }
    }
    ItemResult("binding " + ref, outcomeOf(run), run.attempts)
  }

  private def blocked(reason: ItemResult): ItemOutcome = reason.outcome match {
    case ItemOutcome.Failed(f) =>
      ItemOutcome.Failed(StoreFailure(f.failureClass, "blocked: " + f.message))
    case ItemOutcome.Rejected(r) => ItemOutcome.Rejected("blocked: " + r)
    case _                       => ItemOutcome.Rejected("blocked")
  }

  private def classify(stored: VectorRecord, wanted: VectorRecord): ItemOutcome =
    if (stored.contentHash == wanted.contentHash) ItemOutcome.Unchanged
    else if (
      stored.metadata.get("embeddingModel") != wanted.metadata.get("embeddingModel") ||
      stored.metadata
        .get("embeddingConfigRevision") != wanted.metadata.get("embeddingConfigRevision")
    )
      ItemOutcome.Rejected(
        "model revision mismatch at " + wanted.key + ": rebuild into a new index version"
      )
    else ItemOutcome.Rejected("conflict: " + wanted.key + " already holds different content")

  private def read(
      spec: VectorIndexSpec,
      keys: Vector[String]
  ): Either[StoreFailure, Map[String, VectorRecord]] =
    keys
      .grouped(VectorLimits.MaxGetVectors)
      .toVector
      .foldLeft[Either[StoreFailure, Map[String, VectorRecord]]](Right(Map.empty)) { (acc, group) =>
        acc.flatMap(m =>
          vectors
            .getVectors(vectorBucket, spec.indexName, group)
            .map(rs => m ++ rs.map(r => r.key -> r))
        )
      }

  private def batches(records: Vector[VectorRecord]): Vector[Vector[VectorRecord]] = {
    val out = Vector.newBuilder[Vector[VectorRecord]]
    var current = Vector.empty[VectorRecord]
    records.foreach { r =>
      val next = current :+ r
      if (
        current.nonEmpty && (next.size > VectorLimits.MaxPutVectors || VectorChecks.requestBytes(
          next
        ) > VectorLimits.MaxRequestBytes)
      ) {
        out += current
        current = Vector(r)
      } else current = next
    }
    if (current.nonEmpty) out += current
    out.result()
  }

  private def putBatch(spec: VectorIndexSpec, batch: Vector[VectorRecord]): Vector[ItemResult] = {
    val decided = mutable.LinkedHashMap.empty[String, ItemResult]
    var pending = batch
    val run = retrier.run { attempt =>
      val reread: Either[StoreFailure, Unit] =
        if (attempt == 1) Right(())
        else
          read(spec, pending.map(_.key)).map { stored =>
            pending.foreach { r =>
              stored
                .get(r.key)
                .foreach(s => decided(r.key) = ItemResult(r.key, classify(s, r), attempt))
            }
            pending = pending.filterNot(r => decided.contains(r.key))
          }
      reread.flatMap { _ =>
        if (pending.isEmpty) Right(())
        else
          vectors.putVectors(vectorBucket, spec.indexName, pending).map { _ =>
            pending.foreach(r => decided(r.key) = ItemResult(r.key, ItemOutcome.Created, attempt))
            pending = Vector.empty
          }
      }
    }
    val leftover = run.result match {
      case Right(_) => Vector.empty
      case Left(f)  =>
        val o =
          if (f.failureClass == FailureClass.PermanentValidation) ItemOutcome.Rejected(f.toString)
          else ItemOutcome.Failed(f)
        pending.map(r => ItemResult(r.key, o, run.attempts))
    }
    batch.flatMap(r => decided.get(r.key).orElse(leftover.find(_.key == r.key)))
  }

  /** Consume-only (WO-7C-4): it never writes a binding and never calls `createIndex`. The binding
    * and the index are checked by reads first; vectors are written only when both are present and
    * agree. When `expected` is given, the stored binding must equal it field for field.
    */
  def load(
      spec: VectorIndexSpec,
      docs: Vector[VectorDocument],
      expected: Option[IndexBindingV2] = None
  ): VectorLoadReport = {
    val specProblems = spec.problems
    val label = (d: VectorDocument) => VectorKeys.key(d).getOrElse(d.chunkId.value)
    if (specProblems.nonEmpty) {
      val r =
        ItemResult("index " + spec.indexName, ItemOutcome.Rejected(specProblems.mkString("; ")), 0)
      return VectorLoadReport(
        spec.indexName,
        r,
        r,
        Vector.empty,
        docs.map(d => ItemResult(label(d), blocked(r), 0))
      )
    }
    val built = docs.map(d => d -> record(spec, d))
    val keys = built.collect { case (_, Right(r)) => r.key }
    val dup = keys.groupBy(identity).collect { case (k, xs) if xs.size > 1 => k }.toSet
    val initial: Vector[Either[ItemResult, (VectorDocument, VectorRecord)]] = built.map {
      case (d, Left(problems)) =>
        Left(ItemResult(label(d), ItemOutcome.Rejected(problems.mkString("; ")), 0))
      case (d, Right(r)) if dup.contains(r.key) =>
        Left(
          ItemResult(r.key, ItemOutcome.Rejected("duplicate vector key in one load: " + r.key), 0)
        )
      case (d, Right(r)) => Right(d -> r)
    }
    val binding = checkBinding(spec, expected)
    if (!binding.outcome.succeeded)
      return VectorLoadReport(
        spec.indexName,
        binding,
        ItemResult("index " + spec.indexName, blocked(binding), 0),
        Vector.empty,
        initial.map(_.fold(identity, { case (_, r) => ItemResult(r.key, blocked(binding), 0) }))
      )
    val index = checkIndex(spec)
    if (!index.outcome.succeeded)
      return VectorLoadReport(
        spec.indexName,
        binding,
        index,
        Vector.empty,
        initial.map(_.fold(identity, { case (_, r) => ItemResult(r.key, blocked(index), 0) }))
      )
    val valid = initial.collect { case Right(x) => x }
    val texts = valid.map { case (d, _) => writer.write(textRef(d), ByteContent.utf8(d.text)) }
    val textOk = valid.zip(texts).collect { case ((_, r), t) if t.outcome.succeeded => r.key }.toSet
    val withText = valid.filter { case (_, r) => textOk.contains(r.key) }.map(_._2)
    val firstRead = retrier.run(_ => read(spec, withText.map(_.key)))
    val decided: Map[String, ItemResult] = firstRead.result match {
      case Left(f) =>
        val o =
          if (f.failureClass == FailureClass.PermanentValidation) ItemOutcome.Rejected(f.toString)
          else ItemOutcome.Failed(f)
        withText.map(r => r.key -> ItemResult(r.key, o, firstRead.attempts)).toMap
      case Right(stored) =>
        val existing = withText.flatMap(r =>
          stored.get(r.key).map(s => r.key -> ItemResult(r.key, classify(s, r), 1))
        )
        val toPut = withText.filterNot(r => stored.contains(r.key))
        (existing ++ batches(toPut).flatMap(b => putBatch(spec, b)).map(r => r.key -> r)).toMap
    }
    val textByKey = valid.zip(texts).map { case ((_, r), t) => r.key -> t }.toMap
    val results = initial.map {
      case Left(rejected) => rejected
      case Right((_, r))  =>
        decided.getOrElse(r.key, ItemResult(r.key, blocked(textByKey(r.key)), 0))
    }
    VectorLoadReport(spec.indexName, binding, index, texts, results)
  }

  /** A validated query: query vector checks, topK from 1 to 10,000 (record 003), and the filter
    * rules of [[VectorFilters]].
    */
  def query(
      spec: VectorIndexSpec,
      embedding: Vector[Double],
      topK: Int,
      filter: Option[WireValue]
  ): Either[Vector[String], Vector[QueryMatch]] = {
    val data = VectorChecks.data(embedding, spec.definition)
    val parsed = filter.map(VectorFilters.parse(_, spec)) match {
      case Some(Left(e))  => Left(e)
      case Some(Right(f)) => Right(Some(f))
      case None           => Right(None)
    }
    val k = Option.when(topK < 1 || topK > VectorLimits.MaxTopK)(
      "topK must be 1 to " + VectorLimits.MaxTopK
    )
    val problems = data.left.toOption.getOrElse(Vector.empty) ++ parsed.left.toOption.getOrElse(
      Vector.empty
    ) ++ k
    if (problems.nonEmpty) Left(problems)
    else
      retrier
        .run(_ =>
          vectors.queryVectors(
            vectorBucket,
            spec.indexName,
            data.toOption.get,
            topK,
            parsed.toOption.get
          )
        )
        .result
        .left
        .map(f => Vector("query failed: " + f))
  }

  /** [[query]] restricted to PUBLISHED runs: a match is kept only when its `runId` metadata names a
    * run that `runs` reports published. Vectors are visible in the index as soon as they are put,
    * before the cross-store publication pointer exists, and `runId` is non-filterable metadata
    * (P8-7), so the gate runs after the query: a call can return fewer than `topK` matches even
    * when more published vectors exist, and a caller that needs `topK` published matches widens
    * `topK`. A match without a `runId` that parses as a core run ID is dropped. A run that cannot
    * be checked fails the call; nothing unchecked is returned.
    */
  def publishedQuery(
      spec: VectorIndexSpec,
      embedding: Vector[Double],
      topK: Int,
      filter: Option[WireValue],
      runs: PublishedRuns
  ): Either[Vector[String], Vector[QueryMatch]] =
    query(spec, embedding, topK, filter).flatMap { matches =>
      def runOf(m: QueryMatch): Option[RunId] =
        m.metadata
          .get("runId")
          .collect { case MetaValue.Str(s) => s }
          .flatMap(RunId.parse(_).toOption)
      val distinct = matches.flatMap(runOf).distinct
      distinct
        .foldLeft[Either[Vector[String], Set[RunId]]](Right(Set.empty)) { (acc, run) =>
          acc.flatMap { published =>
            runs
              .isPublished(run)
              .left
              .map(m => Vector("publication check for " + run.value + " failed: " + m))
              .map(ok => if (ok) published + run else published)
          }
        }
        .map(published => matches.filter(m => runOf(m).exists(published.contains)))
    }

  /** Fetches the authoritative text a stored vector points to and checks its hash. */
  def resolveText(stored: VectorRecord): Either[String, String] = {
    val prefix = "s3://"
    for {
      uri <- stored.metadata
        .get("textS3Uri")
        .collect { case MetaValue.Str(s) => s }
        .toRight("no textS3Uri")
      hash <- stored.metadata
        .get("textHash")
        .collect { case MetaValue.Str(s) => s }
        .toRight("no textHash")
      rest <- Either.cond(
        uri.startsWith(prefix),
        uri.substring(prefix.length),
        "not an s3:// URI: " + uri
      )
      slash = rest.indexOf('/')
      _ <- Either.cond(slash > 0, (), "no key in " + uri)
      obj <- objects
        .get(ObjectRef(rest.substring(0, slash), rest.substring(slash + 1)))
        .left
        .map(_.toString)
      content <- obj.toRight("text object missing at " + uri)
      _ <- Either.cond(content.content.checksum == hash, (), "text hash mismatch at " + uri)
      text <- content.content.decodeUtf8
    } yield text
  }
}
