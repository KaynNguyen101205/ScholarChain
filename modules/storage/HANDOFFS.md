# Storage handoffs: Phase 6 inputs and the Phase 8 proposal (Phase 7A)

Owner: `storage-engineer`. Status: local preparation. Every "tested" entry below is a **LOCAL
FIXTURE RESULT** over the synthetic fixture and in-memory fakes. **AWS RESULTS: NOT RUN.** No real
Phase 6 output has been integrated, and nothing here is an accepted upstream interface.

Rows marked **PROPOSAL** are storage-side proposals. They stay proposals until the named producer
owner accepts them and the human records the acceptance. Storage did not edit any other phase's
checkout or any shared file to prepare them.

Every rerun command runs from the worktree root with JDK 17, one sbt process at a time:

```text
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly <suite>"
```

`<suite>` is written below as a fully qualified class name; `storage/test` runs all of them.

## Phase 6 input dependency matrix

Baseline for "published" core contracts: commit `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, files
under `modules/core/src/main/scala/scholarchain/domain/`. At that baseline Phase 6 has published no
graph, metric, community, path or semantic export and no export manifest.

| # | Dependency | Producer owner | Artifact path or contract name | Required revision or checksum | Consumer behavior tested now with fixtures | Rerun command (suite) | Remaining acceptance gate |
|---|---|---|---|---|---|---|---|
| P6-1 | Canonical researcher and work IDs and namespaces | `domain-engineer` (formulas); `spark-engineer` (node export) | Core `StableIds` (`orcid:`, `scr1:` researchers; `<namespace>:<record>` and `scw1:` works; `mnt1:` mentions; `dss1:`, `chk1:`) in `StableIds.scala`; Phase 6 node export: none | Core formulas: published at `234cc8cc`. Phase 6 node export: not yet published | Load files use core IDs as `:ID`; the validator rejects IDs outside each label's core grammar and `nodeId` different from `:ID` | `scholarchain.storage.neptune.LoadFilesSpec`, `scholarchain.storage.neptune.LoadValidationSpec` | `spark-engineer` publishes a node export with core IDs; the assignment gate "Neptune graph identifiers match Spark output identifiers" is checked on a real sample; `code-reviewer` |
| P6-2 | Authorship and unresolved-mention representation | `entity-resolution-engineer` (decisions; Phase 5 is OPEN); `domain-engineer` (records); `spark-engineer` (export) | Core `AuthorshipRecord` (`authorship-v1`) and `AuthorMention` (`author-mention-v1`); J09 `GraphExport` table `authorships` (consumed by Phase 6, not by storage) | `authorship-v1`, `author-mention-v1`: published at `234cc8cc`. Resolution policy: not accepted (Phase 5 OPEN). Phase 6 authorship export: not yet published | `RESOLVES_TO` only for `ACCEPTED`; an `UNRESOLVED`, `REJECTED` or `CONFLICT` mention is kept as an `AuthorMention` node with no researcher (`CONFLICT` and `REJECTED` loads tested); every authorship must carry the load's policy revision in `provenance.policyVersion`, or the load is refused; EntityLinkCache caches `UNRESOLVED` with a null researcher | `scholarchain.storage.neptune.LoadFilesSpec`, `scholarchain.storage.neptune.LoadValidationSpec`, `scholarchain.storage.neptune.LoadProvenanceSpec`, `scholarchain.storage.dynamodb.DynamoFixtureLoadSpec` | Human acceptance of Phase 5; `spark-engineer` export carrying the accepted policy revision |
| P6-3 | Coauthor edge identity, endpoints, weight and window | `spark-engineer` | Core `CoauthorEdge` (`coauthor-edge-v1`) and `StableIds.coauthorEdgeId` (`ce1`); export location: none (the assignment's recommended `edges/type=coauthored_with/run_id=.../` is not a published contract) | `coauthor-edge-v1`, `ce1`: published at `234cc8cc`. Phase 6 edge export: not yet published | `COAUTHORED_WITH` keyed by `ce1` with canonical order, window, weight, first and last year and evidence pointer; rejections for self-pairs, swapped order, duplicate IDs, out-of-window years, `first > last`, weight different from the supporting-work count | `scholarchain.storage.neptune.LoadValidationSpec`, `scholarchain.storage.neptune.NeptuneLoaderSpec`, `scholarchain.storage.common.GraphCountCheckSpec` | Phase 6 known-graph tests and export accepted; a real sample loads with zero validation rejections |
| P6-4 | Complete supporting-work evidence for each edge | `spark-engineer` (data); `domain-engineer` (shared contract) | **PROPOSAL** `storage-supporting-works-v1` (`SupportingWorks` in `scholarchain.storage.common`), reached through `CoauthorEdge.supportingWorksPointer` = `scholarchain-artifact://graph/coauthor-supporting-works/window=<start>-<end>` | Not yet published | The pointer resolves through a published S3 run to exactly `jointPublicationCount` works; Neptune, DynamoDB (ArtifactRegistry) and S3 Vectors (path vector `edgeIds`) all resolve back to the same works. CONTRACT POINT: the pointer names no run, so storage resolves it only in the published S3 run whose `runId` equals the edge's `provenance.runId`; an edge of another run is refused even when that run holds an equal-size set. This requires Phase 6 graph artifacts (edges and their supporting-work sets) to be published to S3 under the run that produced them | `scholarchain.storage.s3.S3RunReaderSpec`, `scholarchain.storage.neptune.NeptuneLoaderSpec`, `scholarchain.storage.replay.FourStoreReplaySpec` | `spark-engineer` and `domain-engineer` accept a shared supporting-work contract (both `core` and `core212`) and EITHER accept the run rule above OR put the producing run into the pointer contract; storage switches to it |
| P6-5 | Supplied graph counts | `spark-engineer` | **PROPOSAL** `storage-supplied-graph-counts-v1` (`SuppliedGraphCounts` in `scholarchain.storage.common`) | Not yet published | Storage never computes analytics; it checks supplied node, mention, unresolved, edge, isolated and per-edge weight counts against the records and against the serialized load files. DEFINITION: `unresolvedMentions` counts mentions whose resolution is `UNRESOLVED`, `REJECTED` or `CONFLICT` together (every evaluated outcome other than `ACCEPTED`; no per-outcome split), the same in `GraphCountCheck` and `LoadValidation` | `scholarchain.storage.common.GraphCountCheckSpec`, `scholarchain.storage.neptune.LoadValidationSpec`, `scholarchain.storage.neptune.LoadProvenanceSpec` | `spark-engineer` publishes counts with each export under this definition (or a per-outcome split storage then sums), or names an equivalent contract |
| P6-6 | Researcher metrics, communities and collaboration paths | `spark-engineer` | Core `ResearcherMetrics` (`researcher-metrics-v1`); community and path-evidence exports: none | `researcher-metrics-v1`: published at `234cc8cc`. Community and path exports: not yet published | Not consumed in Phase 7A: no ResearcherMetricCache table and no metric properties on nodes. `collaboration-path-v1` vectors use a fixture-only one-hop path document | `scholarchain.storage.vectors.VectorLoaderSpec` (path documents only) | Phase 6 publishes the exports; storage adds node properties or a justified cache with tests |
| P6-7 | Venue, institution and topic nodes; `PUBLISHED_IN`, `AFFILIATED_WITH`, `HAS_TOPIC` | `spark-engineer` (graph); `dataset-engineer` (sources) | Core `VenueId`, `InstitutionId`, `TopicId` formulas; no node or relationship export | Formulas: published at `234cc8cc`. Exports: not yet published | Status "pending upstream": no row is written and nothing is fabricated; a file of a pending class is rejected | `scholarchain.storage.neptune.LoadFilesSpec`, `scholarchain.storage.neptune.LoadValidationSpec` | Phase 6 publishes the records; storage adds files and validation rules |
| P6-8 | `DERIVED_FROM` and `SUPPORTED_BY` semantics; `DatasetSnapshot` and `TextChunk` nodes | `spark-engineer` (works, snapshots); `rag-engineer` (chunks) | **PROPOSAL** `Work -> DatasetSnapshot` and `TextChunk -> entity` for `DERIVED_FROM`; `TextChunk -> Work` for `SUPPORTED_BY`; IDs by core `graphEdgeId` | Not yet published | Status "fixture-only"; IDs checked against the core formula | `scholarchain.storage.neptune.LoadFilesSpec` | Producer owners accept or replace the endpoint semantics |
| P6-9 | Schema and policy revisions, partitions, encoding, checksums and manifests | `spark-engineer` (Phase 6 manifests); `domain-engineer` (J09 `GraphExportManifest` already published for Phase 4) | Phase 6 export manifest: none | Not yet published. Storage needs: run ID, snapshot, schema revision, policy revision, window, per-file checksum and record count, UTF-8 encoding | Storage's own manifests pin all of these (`storage-run-manifest-v1`, `storage-neptune-load-manifest-v1`); a checksum-mismatched or missing evidence object blocks publication | `scholarchain.storage.s3.S3RunPublisherSpec`, `scholarchain.storage.neptune.LoadFilesSpec` | `spark-engineer` publishes a manifest contract; storage validates exports against it before loading |
| P6-10 | Re-run policy for an already loaded graph | Human decision, with `spark-engineer` | Neptune elements carry the load run as `runId` and, where built from a core record, the producing run as `producerRunId`; loads never update an existing element (`updateSingleCardinalityProperties` FALSE) | Not decided | A second run over the same IDs is a detected conflict, never a silent update; the first run's values stay | `scholarchain.storage.neptune.NeptuneLoaderSpec` | Human decides between a rebuild per run (destructive cleanup needs approval), run-independent element properties, or an explicit update policy |

## Phase 8 shared path and ingestion proposal

**PROPOSAL** throughout. Per record 002 D6, `rag-engineer` owns rendering templates, chunking and
embedding-model versioning; `storage-engineer` owns the embedding work queue, vector write batches,
text storage in ordinary S3 and unchanged-text skipping. Nothing here was read from or copied to the
Phase 8 worktree.

| # | Item | Producer owner | Artifact path or contract name | Required revision or checksum | Consumer behavior tested now with fixtures | Rerun command (suite) | Remaining acceptance gate |
|---|---|---|---|---|---|---|---|
| P8-1 | Text location | `rag-engineer` renders; `storage-engineer` stores | semantic-context zone `semantic-text/<documentType>/sha256=<hex>.txt`, create-only, written before its vector | Not yet published | Text first; a vector never points at missing text; `resolveText` fetches it and rejects a hash mismatch | `scholarchain.storage.vectors.VectorLoaderSpec` | `rag-engineer` accepts; the human resolves D13 |
| P8-2 | Text hash | `domain-engineer` (formula) | `textHash` = core `IdHash.textHash` (`sha256:` over UTF-8 text), equal to the text object's checksum | Formula published at `234cc8cc` | Metadata `textHash` must be a valid hash and match the stored text | `scholarchain.storage.vectors.VectorValidationSpec` | `rag-engineer` accepts the text normalization before hashing |
| P8-3 | Chunk identity | `rag-engineer` (document types, ordinals, chunking policy) | Core `StableIds.chunkId(entityId, sourceVersion, documentType, ordinal, textHash)` (`chk1`), kept in metadata as `chunkId` | Formula published at `234cc8cc`; document-type vocabulary and chunking policy: not yet published | The fixture profile's `chunkId` is carried unchanged into metadata and Neptune `TextChunk` | `scholarchain.storage.vectors.VectorValidationSpec`, `scholarchain.storage.neptune.LoadFilesSpec` | `rag-engineer` publishes the chunking policy |
| P8-4 | Logical document and vector key | `storage-engineer` proposes; `rag-engineer` accepts | `<documentType>\|<subject ID>[\|<subject ID>]\|<startYear>-<endYear>\|<ordinal>` (`VectorKeys`) | Not yet published | One key per logical document; a changed text under one key is a conflict; duplicate keys in one load are rejected | `scholarchain.storage.vectors.VectorValidationSpec`, `scholarchain.storage.vectors.VectorLoaderSpec` | `rag-engineer` accepts; the human resolves D13 |
| P8-5 | Index names | `domain-engineer` | Core `VectorIndexes` (five names) | Published at `234cc8cc` | The catalog maps the five core names; two logical indexes may not share a name | `scholarchain.storage.vectors.VectorValidationSpec` | None beyond review |
| P8-6 | Embedding model revision, configuration revision, dimension and distance per index | `rag-engineer` (model versioning); `domain-engineer` (shared configuration fields) | `IndexParameters` and the index binding `storage-vector-index-binding-v1` at semantic-context `vector-index-bindings/index=<name>/binding.json` | Not yet published; core has no dimension, distance or model fields | Binding pins model and configuration; a different pin under the same index name is rejected; a rebuild into `<index>-v2` loads beside the old index | `scholarchain.storage.vectors.VectorLoaderSpec` | `rag-engineer` names the model and configuration revision; `domain-engineer` extends the configuration contract (both variants) |
| P8-7 | Metadata and filter schema | `storage-engineer` proposes; `rag-engineer` accepts | `storage-vector-metadata-v1`: filterable `documentType`, `sourceDataset`, `windowStartYear`, `windowEndYear` and per-index references; non-filterable `chunkId`, `embeddingConfigRevision`, `embeddingModel`, `metadataSchema`, `runId`, `textHash`, `textS3Uri` | Not yet published | Record-003 limits enforced; missing, unexpected, ill-typed and oversized metadata rejected; supported filters accepted and malformed ones rejected | `scholarchain.storage.vectors.VectorValidationSpec`, `scholarchain.storage.vectors.VectorFilterSpec` | `rag-engineer` accepts the fields its retrieval needs; non-filterable keys cannot later become filterable (record 003), so this must be settled before any index is created. OPEN ITEM (R1 F3): whether `runId` becomes FILTERABLE, so a vector query can gate unpublished runs inside top K instead of after it (today `VectorLoader.publishedQuery` filters after top K and may return fewer than K matches); this must be decided before any index is created |
| P8-8 | Index mode of the vector bucket | Human, with `infra-engineer` | Declared `CLASSIC` or `ENHANCED` per index | Not decided: depends on the bucket's creation date (record 003) | `$startsWith` rejected unless declared ENHANCED; CLASSIC may return fewer than top K under a filter | `scholarchain.storage.vectors.VectorFilterSpec` | The bucket is created in reviewed Terraform and its mode is recorded |
| P8-9 | RunLedger fields | `storage-engineer` | `run-ledger-v1` (`modelRevision`, `promptRevision`, stage `S3_VECTORS`) and `run-ledger-stage-v1` | S1 local contract; per-stage failure and retry counts (assignment Phase 8): not yet added | Stage states drive cross-store publication and recovery | `scholarchain.storage.dynamodb.RunLedgerSpec`, `scholarchain.storage.replay.CrossStorePublisherSpec`, `scholarchain.storage.replay.FourStoreReplaySpec` | `storage-engineer` adds per-stage counts in a later order; `code-reviewer` |
| P8-10 | Replay, unchanged-text skipping and rebuild | `storage-engineer` | Read before write; identical record `Unchanged`; conflicting record or other model `Rejected`; model change means a new index version | Not yet published | Identical replay writes nothing; lost acknowledgement and partial batches recover by reading back | `scholarchain.storage.vectors.VectorLoaderSpec`, `scholarchain.storage.replay.FourStoreReplaySpec` | `rag-engineer` accepts; retiring an old index version needs human approval |
| P8-11 | Embedding work queue | `storage-engineer` | SQS or manifest-driven batch (assignment Phase 8) | Not yet designed | None in Phase 7A | none | A Phase 8 work order |
| P8-12 | Re-run policy for an already loaded vector index | Human decision, with `rag-engineer` | Vector metadata carries the load run as `runId`, and the stored record's content hash covers its metadata, so it includes `runId`; the stable logical key does not include the run; vectors are never overwritten | Not decided (matches P6-10 for Neptune) | A later run with identical text and embedding under the same key is a detected conflict (`Rejected`), never a silent overwrite; the first run's vector stays | `scholarchain.storage.vectors.VectorLoaderSpec` | Human decides between a new index version per run, run-independent metadata (then `runId` cannot gate results), or an explicit replace policy (a destructive action that needs approval) |

## Open coordination item: D13, S3 Vectors validation overlap

Status: **OPEN. Needs a human decision.**

Record 002, D13: the parallel Phase 8 worktree plans `storage-engineer` work in
`scholarchain.storage.embedding`, including a fake vector sink with dimension, finiteness, cosine
non-zero, metadata size and key or text collision validation. Phase 7A implements S3 Vectors ports,
validation, a fake and a loader in `scholarchain.storage.vectors`. Both branches are owned by
`storage-engineer`, so there is no ownership violation, but the two will duplicate vector-validation
logic and may conflict in `modules/storage` (and in `build.sbt`, owned by `build-engineer`) when they
merge. Phase 7A never used `scholarchain.storage.embedding` and did not read the Phase 8 worktree.

Decision needed before the branches merge: which branch owns the canonical S3 Vectors index
contract and validation (index definitions, limits, metadata schema, filters, key format and
read-before-write), and whether the other branch adapts to it or is reduced to callers of it.

## Phase 7B notes (order S1)

LOCAL FIXTURE RESULTS; AWS RESULTS: NOT RUN. None of these notes chooses a pending decision.

- Consumer-facing validation package for Phase 6 and Phase 8 producers: `UPSTREAM-VALIDATION.md`
  (input types, fixtures, malformed-input tests, commands, readiness per check).
- N2, `producerRunId` (P6-1 to P6-3, P6-10): the builder emits it on `Researcher`, `Work`,
  `AuthorMention`, `AUTHORED`, `RESOLVES_TO` and `COAUTHORED_WITH` from core `provenance.runId`; the
  validator does not require it today (`scholarchain.storage.neptune.LoadValidationSpec`, "N2
  current behavior"). Whether it becomes required is pending decision D-2.
- N3, Neptune job recovery: after a lost `startLoad` acknowledgement, a `None` status, or a terminal
  retryable `Failed` job, the loader submits a new RESUME job; the port cannot look up an existing
  job. Since order S2, a retryable failure reading the status of a job ID that `startLoad` returned
  re-reads that job within the one retry budget instead of submitting another
  (`scholarchain.storage.neptune.NeptuneLoaderSpec`, "N3" tests). AWS VERIFICATION REQUIREMENT
  (NOT RUN): a separately approved AWS suite must show what Neptune does with a RESUME job submitted
  for the same source while an earlier job still runs (refused, queued or concurrent; any file
  loaded twice; final graph and loaded-file record equal to a single job). A fake's result is not
  evidence of Neptune's behavior. A lookup after a lost `startLoad` acknowledgement is a
  port-contract proposal, not implemented.
- N4, QuerySession TTL (runtime wiring by `service-engineer` and `rag-engineer`, through this
  adapter): `QuerySessionStore` refuses a `ttlSeconds` below
  `ceil((maxElapsedMillis + 1000) / 1000)` when the retry policy allows a retry. The wiring must
  also bound each DynamoDB call with a per-call timeout inside the remaining margin (`STORAGE.md`,
  QuerySession).

## Owner-specific requests prepared, not executed

- `domain-engineer` (both `core` and `core212`): add the five DynamoDB logical tables and the reports
  and logs zones to the shared configuration (record 002, D1, D2); add per-index dimension,
  distance, embedding model and configuration revision to `VectorIndexes` or a sibling contract;
  publish a shared supporting-work-set contract with `spark-engineer` (P6-4).
- `spark-engineer` (Phase 6): rows P6-1 to P6-10.
- `rag-engineer` (Phase 8): rows P8-1 to P8-7 and P8-10.
- `infra-engineer`: the loader and runtime Neptune identities described in `STORAGE.md`, and the
  vector bucket and its index mode (P8-8), in reviewed Terraform.
