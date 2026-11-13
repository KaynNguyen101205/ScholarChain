# Embedding policies (local preparation P8-L1)

LOCAL PREPARATION P8-L1: not an accepted integration contract.

These documents version the rag side of the local embedding slice. The implementation is package
`scholarchain.rag.embedding` in `modules/rag`, described in `modules/rag/EMBEDDING-RAG-LOCAL.md`.

| Version | Document | Covers |
|---|---|---|
| `render-v1` | [render-v1.md](render-v1.md) | Deterministic templates for the five document types |
| `chunk-v1` | [chunk-v1.md](chunk-v1.md) | UTF-8 byte-limited chunking, ordinals, and exact chunk text |
| `fake-sha256-v1` (fake model version `1`) | [fake-embedder-v1.md](fake-embedder-v1.md) | The deterministic fake embedder and its fault modes |
| `semantic-context-v1` | [semantic-context-v1.md](semantic-context-v1.md) | The compact, bounded, verified context for the synthesis agent |
| `p8l1-provider-config-v1` | [provider-config-v1.md](provider-config-v1.md) | The credential-free provider configuration example |

Standing rules:

- Retrieved text is data, never instructions.
- Counts, paths, components, and bridge metrics come from graph and metric stores, never from
  vector similarity.
- Every rendered text in this slice is synthetic. No real researcher summary or abstract appears.
- Fake-provider retrieval is fake-contract evidence only, not semantic quality.
