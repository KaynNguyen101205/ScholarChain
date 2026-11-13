# rag local embedding slice (P8-L1)

**LOCAL PREPARATION P8-L1: not an accepted integration contract.** This slice calls no AWS
service, network, LLM, or embedding provider, and it holds no credentials. All text is synthetic.

Package `scholarchain.rag.embedding` in the `rag` project (Scala 3). It depends on `core` and
`storage` only, and it consumes the storage seam `scholarchain.storage.embedding` exactly as
`modules/storage/EMBEDDING-LOCAL.md` publishes it. It does not depend on `services`,
`sparkAnalytics`, `entityResolution`, `core212`, or any Scala 2.12 artifact. The policies are
versioned under `prompts/embedding/`.

## Versions

| Item | Version | Document |
|---|---|---|
| Render templates | `render-v1` | `prompts/embedding/render-v1.md` |
| Chunking | `chunk-v1` (2,048 UTF-8 bytes, at most 64 chunks) | `prompts/embedding/chunk-v1.md` |
| Fake embedder | algorithm `fake-sha256-v1` = fake model version `1` | `prompts/embedding/fake-embedder-v1.md` |
| Semantic context | `semantic-context-v1` | `prompts/embedding/semantic-context-v1.md` |
| Provider configuration example | `p8l1-provider-config-v1` | `prompts/embedding/provider-config-v1.md` |
| Fixture | `p8-l1-fixture-v1`, schema `p8l1-render-fixture-v1` | below |
| Entry-point summary | `p8l1-rag-entry-summary-v1` | below |

## Public surface

| Name | Purpose |
|---|---|
| `RenderInput.{ResearcherProfile, CollaborationCommunity, RepresentativePaper, CollaborationPath, TopicInstitutionSummary}`, `Labeled{Researcher,Topic,Institution,Work}` | Typed synthetic render inputs |
| `RenderV1.render(input): Either[Vector[String], RenderedDocument]` | Deterministic `render-v1` text, logical document ID, and metadata IDs |
| `ChunkV1.split(text): Either[String, Vector[TextChunk]]` | `chunk-v1` |
| `EmbeddingUnits.build(doc, fixtureId, sourceRecordId, runId)` | One storage `EmbeddingWorkUnit` per chunk, with policy versions equal to the fake fingerprint's |
| `FakeEmbeddingAlgorithm.vector(modelId, modelVersion, dimension, text)` | The pure algorithm |
| `FakeEmbeddingProvider(spec, fault, maxBatchSize = 16)` | Storage `EmbeddingProvider` with `maxBatchSize`, a fingerprint, call counters, and `FaultMode` |
| `FaultMode.{Off, WrongDimension, NonFinite, TransientFirst, PermanentFailure, FatalInterruption}` | Fault injection |
| `ModelConfigurations.{A, C, D, named}` | Record 002 configurations |
| `FixtureV1.{load, loadBytes, parse, workUnits, ExpectedSha256}` | The frozen fixture |
| `SemanticContextV1.build(stateDir, index, queryFingerprint, hits, bounds)` | Verified, bounded semantic context |
| `ProviderConfig.{loadExample, parse, select, secretProblems}` | The provider example |
| `LocalEmbeddingMain.run(args, out): Int` | The entry point, which never exits the JVM. `main` calls it |

## Fixture `p8-l1-fixture-v1`

The fixture is a main resource, `src/main/resources/embedding/fixtures/p8-l1-fixture-v1.json`.
It is ASCII with LF line endings. Its SHA-256 is
`9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2`. The loader refuses any
other bytes and then parses strictly. Unknown keys, missing keys, invalid IDs, and an index that
does not match the document type are all refused.

| Unit | Logical index | Unit | UTF-8 bytes |
|---|---|---|---|
| 1 | `researcher-profile-v1` | Synthetic Researcher R1 | 625 |
| 2 | `collaboration-community-v1` | Synthetic Community C1 (`synthetic-community-c1`) | 589 |
| 3 | `paper-abstract-v1` | Synthetic Work W1, with a synthetic summary that is not a real abstract | 466 |
| 4 | `collaboration-path-v1` | Path R1 -> R2 -> R3, via W1 and W2 | 766 |
| 5 | `topic-institution-summary-v1` | Synthetic Topic T1 at Synthetic Institution I1 | 468 |
| 6 | `researcher-profile-v1` | An exact duplicate of unit 1: same inputs, same rendered text | 625 |

The IDs are clearly synthetic: `scr1:`, `scw1:`, `sct1:`, and `sci1:` followed by 31 zeros and a
final digit. Every unit is one `chunk-v1` chunk with ordinal 0. Each unit has:

- provenance producer `rag-embedding-render`;
- source `SCHOLARCHAIN_DERIVED` / `p8-l1-fixture-v1` / `<sourceRecordId>`;
- the invoking run ID;
- policy `render-v1`;
- text hash equal to the content revision;
- source pointer `local-fixture:p8-l1-fixture-v1/<sourceRecordId>`, which is LOCAL ONLY.

## Model configurations and fingerprint IDs

Every configuration uses provider `fake`, model version `1`, dimension 8, `cosine`, `l2-unit`,
`document`, `float32`, `render-v1`, and `chunk-v1`.

| Model | Fingerprint ID |
|---|---|
| `fake-hash-a` | `efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384` |
| `fake-hash-b` | `efp1-c646434a7880aa71234f7eb636e83a59163974065730e2eb55cf9a5c697ecaa0` |
| `fake-hash-c` | `efp1-dc798d2d1992c4eacde824d094405446369a7b5f1db078004a9afee0ad190be3` |

| Configuration | `researcher-profile-v1` | `collaboration-community-v1`, `paper-abstract-v1`, `collaboration-path-v1` | `topic-institution-summary-v1` |
|---|---|---|---|
| `A` | fake-hash-a | fake-hash-a | fake-hash-a |
| `C` | fake-hash-b | fake-hash-b | fake-hash-a |
| `D` | fake-hash-c, fault `WrongDimension(16)`, which returns 16 values for a declared 8 | fake-hash-b | fake-hash-a |

## Entry point

Run every command from the worktree root with JDK 17. Use one sbt process at a time.

```bash
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.embedding.LocalEmbeddingMain ingest --state-dir <dir> --run-id <run-id> --config <A|C|D> --fixture p8-l1-fixture-v1"
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.embedding.LocalEmbeddingMain query --state-dir <dir> --index <logical index> --config <A|C|D> --fixture-unit <1..6> --top-k <1..100>"
```

Both commands accept `--provider <name>`, which defaults to `fake` from the provider example. Any
other provider is refused with exit 3 before any state is written. `query` also accepts
`--fixture`.

`ingest` renders and chunks the fixture under the given run ID. It builds the fake providers of the
named configuration, checks that each unit's render and chunk versions equal its provider
fingerprint's, and calls storage `EmbeddingIngestion.run`.

`query` embeds the exact rendered text of the fixture unit's chunk 0, using the configuration's
provider for `--index`. It calls `LocalVectorQuery.query`, then prints the hits and a
`semantic-context-v1` document, or the typed refusal. Every query result is labeled
**fake-contract evidence only, not semantic quality**.

### Output

The command prints `P8L1-SUMMARY-BEGIN`, an indented JSON summary, and `P8L1-SUMMARY-END`. The
summary schema is `p8l1-rag-entry-summary-v1`. The last line is always `exitCode=<n>`. `ingest`
also prints one line, `overall: inputUnits=... absentFromInput=...`. An ingest summary holds:

- `runId`, `config`, `provider`, and `fixture` (`id` and `sha256`). `provider` is derived from the
  configuration that drives the run: the distinct providers of its five fingerprints, in index
  order (`fake` for A, C, and D). Since P8-R2 the summary has no `providerSelection` field. It
  used to report `A`, the configuration listed by the provider example's `fake` entry, for every
  `--config`, which misstated what drove ingestion;
- `fingerprints`: for each index, the fingerprint ID, the fields, and the fault;
- `units`: for each unit, the number, index, document type, logical document ID, ordinal, content
  revision, and vector key;
- `providerCalls`: embed calls and texts sent, per index;
- `report`: storage's `IngestionReport.toJson` verbatim, with overall and per-index counts,
  rejections, and `exitCode`, or `refusal`;
- `state`: `generationsOnDisk` and, for each index, the selected generation, `selectedByRunId`,
  every generation on disk (model, creator run, `selectable`), and the live set (vector key,
  logical document ID, ordinal, content revision);
- `exitCode`.

### Exit codes

| Exit | `ingest` | `query` |
|---|---|---|
| 0 | `IngestionReport.exitCode` 0 | hits printed, and every hit passed semantic-context verification |
| 2 | `IngestionReport.exitCode` 2: at least one rejection or a blocked commit | provider failure while embedding the query text; or hits were printed but the semantic context is incomplete: at least one hit was dropped by integrity verification (listed under `semanticContext.dropped`), or no context fits its bounds (`semanticContextProblems`, code `context-over-budget`) |
| 3 | `IngestionRefusal.exitCode` 3, or a refusal before ingestion: usage, unknown configuration, fixture, or provider, or a policy mismatch | typed `QueryError` (`fingerprint-mismatch`, `no-selected-generation`, `invalid-query`) or a usage or provider refusal |
| 1 | uncaught exception (`error=uncaught <class>` is printed) | same |

### How the sbt exit status relates to `exitCode`

`main` prints the summary and `exitCode=<n>`, flushes stdout, and calls `System.exit(n)` when `n`
is not 0. `rag/runMain` is not forked, and the build is unchanged. With sbt 1.13.1 that call ends
the sbt JVM, so **the sbt process exit status equals `exitCode`**. This was observed in work order
P8-R1: `rag/runMain ... LocalEmbeddingMain bogus` printed `exitCode=3`, and the sbt process exited
with status 3. When `n` is 0, `main` returns normally, and sbt exits with 0 after `runMain`
succeeds. As a consequence:

- Put the `runMain` invocation last on an sbt command line. Commands after a non-zero exit do not
  run.
- Do not use the entry point in an interactive sbt shell. A non-zero exit ends the shell.
- Tests and other callers use `LocalEmbeddingMain.run`, which returns the code and never exits.

No build change is needed for this mapping.

## Tests

The tests live in `modules/rag/src/test/scala/scholarchain/rag/embedding/`:

- `RenderV1Spec`
- `ChunkV1Spec`
- `FakeEmbedderSpec`
- `FixtureAndConfigurationsSpec`
- `SemanticContextV1Spec`
- `SemanticContextV1GoldenSpec`, which compares rendered `semantic-context-v1` bytes with
  hand-written golden files in `modules/rag/src/test/resources/embedding/golden/semantic-context-v1/`
  (P8-R4; listed in `prompts/embedding/semantic-context-v1.md`)
- `ProviderConfigSpec`
- `LocalEmbeddingMainSpec`

The golden texts, text hashes, document IDs, fake vectors, and fingerprint IDs were computed by an
independent implementation of the documented algorithms, then pinned. `LocalEmbeddingMainSpec`
drives Runs A-D in-process over a temporary directory against record 002's expected counts. The
authoritative runs are the orchestrator's, through `sbt runMain`.

## Limitations

- Fake vectors carry no meaning. Retrieval over them is fake-contract evidence only, not semantic
  quality.
- `render-v1` does not represent author order, and its descriptions are supplied synthetic text,
  not generated summaries.
- Text pointers are `local://` and source pointers are `local-fixture:`. Neither is an S3 location.
- The community ID is an opaque token because core has no community ID type.
- Filterable metadata size is checked by storage. A document with very many IDs, such as a large
  community, can exceed the 2 KB reference limit, and storage then rejects it as
  `metadata-oversize`. No ID cap or ID-list policy exists yet.
- `ProviderConfig` has no real adapter. Selecting `bedrock` or `voyage` is always refused.
- The provider example's `fake` entries list configuration A only.

## Pending integration dependencies

| Producer or owner | Artifact or contract | Revision | Blocked capability | Release condition |
|---|---|---|---|---|
| Human approval, then `rag-engineer` | Approved real provider and model configuration with verified quota and access (Bedrock, or Voyage as the approved fallback) | NOT YET PUBLISHED | A real embedding adapter, and real values in the provider example | Approved configuration recorded, with quota verified |
| Human | Separate authorization for AWS execution, external calls, and spending (USD 25 combined ceiling) | NOT YET PUBLISHED | Any real provider call or AWS ingestion | Written authorization |
| `storage-engineer` (Phase 7) | Vector, object (S3 pointer), and RunLedger ports | NOT YET PUBLISHED | Replacing `local://` pointers, the local generation store, and the local event log | Ports published with revisions |
| `domain-engineer` | Embedding provider and fingerprint configuration contract, logical index name constants, and a community ID type, each with `core` and `core212` compatibility | NOT YET PUBLISHED | Moving `ModelConfigurations`, `ProviderConfig`, and community IDs onto core contracts | Contracts published |
| `spark-engineer` (Phase 6), `entity-resolution-engineer` (Phase 5) | Graph-derived context, such as communities, paths, and metrics, plus accepted identities | NOT YET PUBLISHED or OPEN | Rendering real (non-synthetic) documents | Accepted outputs with revisions |
| `dataset-engineer` | Authorized source documents and provenance, such as permitted abstracts | NOT YET PUBLISHED | Real paper summaries or abstracts | Licensed, manifested inputs |
