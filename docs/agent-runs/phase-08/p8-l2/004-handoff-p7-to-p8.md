# Record 004: Phase 7 -> Phase 8 handoff (consumer-side inspection of accepted local 7A)

Author: orchestrator, 2026-11-13. **Read-only inspection.** Nothing was copied from or written to the
Phase 7 worktree. The objects were read through the shared Git object store (`git show
e0fb89f:<path>`, `git ls-tree`); the Phase 7 working tree was only listed with `git status --short`
and `git diff --stat`. This record is not an acceptance of any Phase 7 interface by Phase 8 and does
not decide D-1..D-6.

## 1. Exact revision

| Item | Value |
|---|---|
| Commit | `e0fb89f71a22ee55f487a171bea2d64b4f332aff` ("phase-07 storage-engineer: add local storage contracts and replay tests") |
| Parent | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (the same baseline as P8-L1) |
| Tree | `8cd39040a63989d5c503f72eeeb1ec0e9b936c6d` |
| Branch / worktree | `phase-07-storage-local` / `/home/namkhanh/ScholarChain-phase07-storage`; not merged, not pushed |
| Acceptance | `docs/agent-runs/phase-07/phase-7a/031-human-acceptance-local-phase-7a.md` at `e0fb89f`: LOCAL PHASE 7A only; it does **not** approve real Phase 6/8 integration, D-1..D-6, or the unreviewed amendments in record 029 |
| Later Phase 7 work (observed, not used) | At the start of this inspection Phase 7B was uncommitted in that worktree; during P8-L2 another session committed it as `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114` (child of `e0fb89f`). Its `HANDOFFS.md` (SHA-256 `2ec219b0...1bd6`) only adds 26 lines, "Phase 7B notes (order S1)", after the D13 section (N2 `producerRunId`, N3 Neptune recovery, N4 QuerySession TTL, pointer to `UPSTREAM-VALIDATION.md`); the P8 rows and the `vectors/`, `s3/` and `RunLedger.scala` files below are unchanged between the two commits (`git diff --stat` empty). Its acceptance was not verified by Phase 8. This handoff binds to `e0fb89f`, as ordered |

### Pinned files at `e0fb89f`

| SHA-256 | Git blob | Path |
|---|---|---|
| `db00cb0c21baedd2f49335def68252d111da75c22a3007130dc4c4e12284495f` | `d93768c024592aae60117a864081843feee9b533` | `modules/storage/HANDOFFS.md` |
| `15b793480cb7f43414024d2f3bcd915c87378e5724c6e2a9b758df853f871197` | `dbe209c410ce93215f324e12f0a7a75bb55296cb` | `modules/storage/STORAGE.md` |
| `a83229adb8b19d0939ff17c649b2dd50a1723ad73f7222ef42f39a5525bd7e42` | `b94e3cd3701e4cdf639affde233870f58a1c4d0b` | `modules/storage/src/main/scala/scholarchain/storage/vectors/VectorStore.scala` |
| `f3aa929f096a1b23dc287d0a5ce4dfe126e1833cfb4d18efb821ac3fb6ae66be` | `2608cb5fa27631df239ce4e30e063332914e7af8` | `.../storage/vectors/VectorIndex.scala` |
| `870aadfe45e057fb45e1cd852ee7aff1797a79630efb086014c79b776ec817dc` | `4c6a7f747cc5b68f1f631ed531d8d5bd9c8eae35` | `.../storage/vectors/VectorLoader.scala` |
| `b48b6b67f4251fb91a453804fd6798d14e6785fbc7599f5710f8240c5704b086` | `07d79a26ee131a983d2b9625279b0a0368ace722` | `.../storage/vectors/VectorMetadata.scala` |
| `4bef227f2b245e0deda19bbade792f774e9a7e753c95320e76180c02e50291c6` | `b7c07ca4f12a64c3f7daf5be5e2099c7b0ab3ec7` | `.../storage/vectors/VectorFilter.scala` |
| `accd0511c15eeb47a0e96e2fa34c5380186e879446ccb2178ce80a9e5d0c491b` | `f77e1f318ce874510b95c02eb1dc674fff1a32a1` | `.../storage/s3/ObjectStore.scala` |
| `936f37753de42c8ff714cbef283a2160ad403b87dc42e6f78ccba8f4f08acf49` | `c3042778b212edf3a3b7283bd265bbd40fef6012` | `.../storage/s3/ArtifactKeys.scala` |
| `ebb5d1098914945661b219ff89c9c953a0a411d9945b7cb994255ffc0e8785cd` | `218af25595b1a3ad217864c031ce5c383a0e1810` | `.../storage/dynamodb/RunLedger.scala` |
| `0fdfc34a7556bcce988f2c15ca6bdd76adcbe830e4b0ff334bd144de23be1779` | `4acdf9dd026303ecacf3aab835091122b6886e17` | `.../storage/common/Outcomes.scala` |
| `83624495829734c1cb96940ea983817277e5a2d4880e897764214d901f3bfa7f` | `181d6399e3b8ae38b31e8bf54db8f0ecbdec4403` | `build.sbt` |

`...` = `modules/storage/src/main/scala/scholarchain/storage`. Re-verify offline from this worktree:

```bash
git show e0fb89f:modules/storage/HANDOFFS.md | sha256sum   # expect db00cb0c...495f
```

## 2. Interface symbols and schema published by 7A (Scala 3, project `storage`)

All are **local** contracts: in-memory fakes, no AWS client. Rerun commands are in `HANDOFFS.md`.

| Area | Symbols (package `scholarchain.storage.*`) | Schema / version labels |
|---|---|---|
| S3 Vectors port | `vectors.VectorStorePort` (`createIndex`, `getIndex`, `putVectors` 1..500, `getVectors` <= 100, `queryVectors`), `VectorRecord(key, data: Vector[Float], metadata: Map[String, MetaValue])` with `contentHash`, `QueryMatch`, `CreateIndexOutcome`, `VectorChecks`, `InMemoryVectorStore` | Port doc: "An existing key is overwritten completely (record 003)" |
| Index model | `vectors.VectorLimits`, `DistanceMetric` (`cosine`, `euclidean`), `IndexMode` (`CLASSIC`, `ENHANCED`), `VectorIndexKind` (5 kinds, logical names `researcher-profile-v1`, `collaboration-community-v1`, `paper-abstract-v1`, `collaboration-path-v1`, `topic-institution-summary-v1`), `IndexDefinition`, `EmbeddingPin(model, configRevision)`, `VectorIndexSpec`, `IndexParameters`, `VectorIndexCatalog.fromCore` | Limits: dimension 1..4096, metadata 40 KB, filterable 2 KB, 50 keys, 10 non-filterable keys, put 500, get 100, request 20 MiB, topK 10000 |
| Loader and keys | `vectors.VectorDocument`, `VectorKeys.key`, `VectorLoader` (`load`, `record`, `textRef`, `bindingRef`), `VectorLoadReport` | Key `<documentType>\|<subject ID>[\|<subject ID>]\|<startYear>-<endYear>\|<ordinal>` (stable, no revision); binding `storage-vector-index-binding-v1`; text zone `semantic-text/<documentType>/sha256=<hex>.txt` |
| Metadata | `vectors.MetadataSchema`, `MetaValue`, `MetaField`, `VectorFilter` | `storage-vector-metadata-v1`; filterable `documentType`, `sourceDataset`, `windowStartYear`, `windowEndYear` + per-index references; non-filterable `chunkId`, `embeddingConfigRevision`, `embeddingModel`, `metadataSchema`, `runId`, `textHash`, `textS3Uri` |
| Object store | `s3.ObjectStorePort` (`putIfAbsent`, `get`, `list`), `ObjectRef`, `InMemoryObjectStore`, `s3.ArtifactKeys`, `s3.RunManifest` | `storage-run-manifest-v1` |
| Run ledger | `dynamodb.RunLedgerStore`, `RunLedgerEntry(runId, snapshot, schemaRevision, policyRevision, modelRevision, promptRevision, window, planHash, requiredStores)`, `RunState`, `StageState`, `StoreKind` (`NEPTUNE`, `DYNAMODB`, `S3_VECTORS`) | `run-ledger-v1`, `run-ledger-stage-v1` |

## 3. Consumer comparison with the P8 local seam (`scholarchain.storage.embedding`, P8-L1/L2)

| Topic | Phase 7A (`e0fb89f`) | Phase 8 local seam | Consequence |
|---|---|---|---|
| Vector key | Stable logical key, no revision; a changed text under one key is a conflict | Core `chk1` over logical document, index, `documentType`, ordinal and content revision; a revision gets a new key and the old one is retired | Incompatible key policies. Settled only by D-6 (D13) |
| Metadata schema | `storage-vector-metadata-v1` (singular references, `windowStartYear/EndYear`, 7 non-filterable keys) | `p8l1-vector-metadata-v1` (ID lists, `startYear/endYear`, 9 non-filterable keys) | Two vocabularies; must converge before any index is created (non-filterable keys cannot change later) |
| Overwrite | Port overwrites; loader decides by read-before-write and never overwrites (P8-12: "vectors are never overwritten") | Write-once vector files; P8-L2 PB1 records metadata-only updates without rewriting the vector (local sidecar) | A real PB1 needs either an overwrite (PutVectors with the same data) or a new key; conflicts with P8-12/D-3 until decided |
| Run field | `runId` non-filterable; D-4 proposes filterable `loadRunId` | `runId` non-filterable | D-4 pending |
| Ledger | `run-ledger-v1` with stage `S3_VECTORS` | LOCAL-ONLY event log, "RunLedger-compatible" only | Not wired; P8-9 per-stage counts not yet added |
| Text store | `semantic-text/<documentType>/sha256=<hex>.txt` via `ObjectStorePort.putIfAbsent` | `local://` document store with hash verification | Shape compatible (content-addressed, create-only); zone name not adopted |

## 4. Unresolved producer decisions (all PENDING; none implemented by Phase 8)

| ID | Decision | Producer / decider | Blocks |
|---|---|---|---|
| D-6 (D13) | Which branch owns the canonical S3 Vectors adapter contract (key format, metadata schema, validation, read-before-write); proposed: Phase 7A becomes canonical, Phase 8 delegates and is rebased onto it | Human, `storage-engineer` | Any merge of either branch; any real vector write |
| D-3 / P8-12 | Re-run policy for a loaded vector index (single-run ownership vs run-independent identity vs explicit replace) | Human, with `rag-engineer` | A second real run; the real form of PB1 |
| D-4 / P8-7 | Filterable run field (`loadRunId`) | Human, `storage-engineer`, `rag-engineer` | Index creation |
| D-5 / P8-8 | Vector bucket index mode (ENHANCED proposed) | Human, `infra-engineer` | Index creation (Phase 12) |
| D-2 | One run-field vocabulary across stores | Human, `storage-engineer` | D-1, D-3 |
| D-1 / P6-4, N1 | Supporting-work evidence lineage | `spark-engineer`, `domain-engineer`, human | Not a Phase 8 dependency directly |
| P8-1..P8-4, P8-6, P8-7, P8-10 | Text location, text normalization, chunking policy, logical key, model/config revision, metadata fields, replay | `rag-engineer` acceptance + human (D13) | Real integration |
| P8-9 | Per-stage failure/retry counts in RunLedger | `storage-engineer` (later order) | Phase 8 RunLedger requirement |
| P8-11 | Embedding work queue (SQS or manifest batch) | `storage-engineer` | Phase 7A has none; P8-L1 implements a local manifest queue |
| Core config | Per-index dimension, distance, model, config revision in a shared contract (both `core` and `core212`) | `domain-engineer` | Replacing storage-local `IndexParameters` |

Record 029 (decision amendment 3) at `e0fb89f` is explicitly unreviewed and is not relied on here.
