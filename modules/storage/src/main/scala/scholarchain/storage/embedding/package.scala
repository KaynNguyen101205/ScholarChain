/** LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
  * vector/object/RunLedger ports are NOT YET PUBLISHED.
  *
  * Package `scholarchain.storage.embedding` holds the local, file-backed embedding ingestion path
  * of work order P8-S1: work units and compatibility fingerprints, the `EmbeddingProvider` port
  * (implemented by rag, never by storage main code), a bounded durable manifest queue, a local
  * document store addressed by `local://` pointers, a fake per-generation vector index with
  * validation before write, generation selection by atomic pointer swap, a brute-force query check
  * and a local JSON Lines event log. Nothing here calls AWS, a network or a model, and nothing here
  * is the Phase 7 S3, S3 Vectors or RunLedger contract. The full description is in
  * `modules/storage/EMBEDDING-LOCAL.md`.
  */
package scholarchain.storage.embedding

/** The label every persisted artifact of this package carries. */
object LocalPreparation {

  val Statement: String =
    "LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7 " +
      "vector/object/RunLedger ports are NOT YET PUBLISHED"

  /** The `label` field written into every JSON file this package persists. */
  val FileLabel: String = "LOCAL-ONLY P8-L1 local preparation; not an AWS or Phase 7 artifact"
}
