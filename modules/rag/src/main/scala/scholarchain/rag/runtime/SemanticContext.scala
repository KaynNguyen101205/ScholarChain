package scholarchain.rag.runtime

import scholarchain.domain.*

/** How a semantic query is constrained by a topic. User topic text never reaches a source: an
  * unresolved topic is passed as `Unresolved`, which matches nothing.
  */
enum TopicConstraint {
  case NoTopic
  case Unresolved
  case Resolved(topicIds: Vector[String])
}

final case class SemanticContextQuery(
    index: String,
    subjectIds: Vector[String],
    topic: TopicConstraint,
    limit: Int
)

/** One semantic context item, shaped per record 003 IR-P8-1: index, embedding model, embedding
  * configuration revision, run, text hash, source pointer, chunk ID, score and subject ID. `text`
  * is untrusted data, never instructions. `displayLabel` is a human label (SEM-n in the fixture).
  */
final case class SemanticContextItem(
    displayLabel: String,
    index: String,
    documentType: EvidenceType,
    embeddingModel: String,
    embeddingConfigRevision: String,
    runId: RunId,
    textHash: String,
    sourcePointer: String,
    chunkId: ChunkId,
    score: Double,
    subjectId: String,
    text: String
)

/** CONSUMER SEAM, not a public retrieval contract. Phase 9 reads semantic context only through this
  * port. The only implementation is the SYNTHETIC_FIXTURE fake below; there is no live adapter, not
  * even as a fallback. A Phase 8 adapter needs an accepted `semantic-context-v1` (record 003 D-P8,
  * IR-P8-1) and its own work order.
  */
trait SemanticContextSource {
  def query(q: SemanticContextQuery): Either[StoreError, Vector[SemanticContextItem]]
}

/** The SYNTHETIC_FIXTURE fake over the record 002 §3 corpus with its fixed scores.
  *
  * Deterministic hit selection:
  *   1. keep documents of the queried index;
  *   2. keep documents whose subject is one of the query's subject IDs;
  *   3. topic: NoTopic keeps all, Unresolved keeps none, Resolved keeps none (the fixture has no
  *      topic metadata), so an unsupported topic yields zero hits;
  *   4. order by score descending, then subject ID ascending (unsigned UTF-8), then label;
  *   5. keep at most `limit`.
  */
final class FixtureSemanticContextSource(
    fixture: RuntimeFixture,
    faults: FaultInjector,
    log: ReadLog
) extends SemanticContextSource {

  def item(d: SemanticDoc): SemanticContextItem = {
    val textHash = IdHash.textHash(d.text)
    val chunkId =
      StableIds.chunkId(d.subjectId, d.index, d.documentType.wire, Some(0), textHash) match {
        case Right(c) => c
        case Left(e)  => throw new FixtureFormatError("chunk " + d.label + ": " + e.mkString("; "))
      }
    SemanticContextItem(
      displayLabel = d.label,
      index = d.index,
      documentType = d.documentType,
      embeddingModel = fixture.embeddingModel,
      embeddingConfigRevision = fixture.embeddingConfigRevision,
      runId = fixture.semanticRunId,
      textHash = textHash,
      sourcePointer =
        "fixture://" + FixtureName + "/" + SyntheticFixtureLabel + "/semantic/" + d.index + "/" + d.label,
      chunkId = chunkId,
      score = d.score,
      subjectId = d.subjectId,
      text = d.text
    )
  }

  def query(q: SemanticContextQuery): Either[StoreError, Vector[SemanticContextItem]] =
    faults.mode(PortName.SEMANTIC_SOURCE) match {
      case Some(FaultMode.EMPTY) =>
        log.add(StoreRead(PortName.SEMANTIC_SOURCE, None, None, q.index, "forced-empty"))
        Right(Vector.empty)
      case _ =>
        faults.guard(PortName.SEMANTIC_SOURCE) {
          log.add(
            StoreRead(PortName.SEMANTIC_SOURCE, None, None, q.index, q.subjectIds.mkString(","))
          )
          val topicOk = q.topic match {
            case TopicConstraint.NoTopic => true
            case _                       => false
          }
          val hits =
            if (!topicOk) Vector.empty
            else
              fixture.semanticDocs
                .filter(d => d.index == q.index && q.subjectIds.contains(d.subjectId))
                .sortWith { (x, y) =>
                  if (x.score != y.score) x.score > y.score
                  else {
                    val c = UnsignedUtf8.compare(x.subjectId, y.subjectId)
                    if (c != 0) c < 0 else x.label < y.label
                  }
                }
                .take(math.max(0, q.limit))
                .map(item)
          Right(hits)
        }
    }
}
