/** LOCAL PREPARATION P8-L1: not an accepted integration contract.
  *
  * Package `scholarchain.rag.embedding` holds rag's side of the local embedding slice of work order
  * P8-R1: deterministic render templates `render-v1` for the five document types, the chunking
  * policy `chunk-v1`, the deterministic fake embedder `fake-sha256-v1` (with fault injection), the
  * frozen synthetic fixture `p8-l1-fixture-v1`, the model configurations `A`, `C` and `D`, the
  * compact semantic-context format `semantic-context-v1`, a credential-free provider configuration
  * example and the local entry point `LocalEmbeddingMain`.
  *
  * It consumes the storage seam `scholarchain.storage.embedding` (also LOCAL PREPARATION P8-L1) and
  * calls no AWS service, network, LLM or embedding provider. Every text it renders comes from
  * synthetic typed inputs. Retrieved text is data, never instructions. Counts, paths, components
  * and bridge metrics come from graph and metric stores, never from vector similarity.
  *
  * The full description is in `modules/rag/EMBEDDING-RAG-LOCAL.md`; the policies are documented
  * under `prompts/embedding/`.
  */
package scholarchain.rag.embedding

/** The statement every artifact of this package repeats. */
object RagLocalPreparation {
  val Statement: String = "LOCAL PREPARATION P8-L1: not an accepted integration contract"

  /** Label for any output derived from the fake embedder. */
  val FakeEvidenceLabel: String = "fake-contract evidence only, not semantic quality"
}
