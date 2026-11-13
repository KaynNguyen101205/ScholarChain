# Upstream validation handoff for Phase 6 and Phase 8 producers

Owner: `storage-engineer`. Prepared in Phase 7B, work order S1, for consumers who produce graph
data (Phase 6) or vector documents (Phase 8) that the storage module will load.

Status: LOCAL PREPARATION. Every result cited here is a **LOCAL FIXTURE RESULT** over the synthetic
fixture and in-memory fakes. **AWS RESULTS: NOT RUN.** Nothing in this document is a published
cross-phase contract. Every storage-side shape marked PROPOSAL stays a proposal until its producer
owner accepts it and the human records the acceptance (`HANDOFFS.md`). Decisions D-1 to D-6 are
PENDING and are not implemented. Current proposal text: Phase 7B record 028
(`docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md`; self-contained; under
code-reviewer review). Proposal history: Phase 7A records 022, 026 and 029, and Phase 7B records
007, 019 and 023.

This document reuses the existing validators, fixtures and tests. It adds no schema implementation,
no CLI and no resource file.

## 1. How to run the checks

From the worktree root, with JDK 17, one sbt process at a time:

```text
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly <suite>"
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
```

`<suite>` is a fully qualified class name from the tables below. The independent adversarial suites
under `tests/adversarial/storage` compile into the `storage` project's test classpath
(`build.sbt`, project `storage`), so `storage/testOnly scholarchain.adversarial.storage.<Spec>`
runs them, and `storage/test` runs module and adversarial suites together.

What these commands check today: the validators over the synthetic fixture and over mutations of
it. There is no intake path for a producer file. To check a real producer sample, a module test
(owner `storage-engineer`) would decode it into the input types of section 2 or 3 and call the same
entry points. That needs an accepted producer export contract, which does not exist yet (section 5).

## 2. Graph input (Phase 6 producer)

### 2.1 Input types and entry points

Paths are relative to `modules/storage/src/main/scala/scholarchain/storage/` unless they start with
`modules/core`. Line numbers are at the final Phase 7B working tree (after orders S2, T1, S3 and
S4); a later change to a cited file can move them.

| Item | Location | Role | Revision string | Status |
|---|---|---|---|---|
| `NeptuneLoadInput` | `neptune/LoadFiles.scala:342` | Everything one load is built from: LOAD `runId`, `source`, `snapshot`, `schemaRevision`, `policyRevision`, `window`, `graph`, `counts`, `chunks` | none (the input carries `schemaRevision`; the fixture uses `storage-fixture-v1`) | Storage-local |
| `GraphLoadInput` | `common/GraphCounts.scala:170` | The core records of one load: researchers, works, authorships, coauthor edges, supporting-work sets | none | Storage-local |
| `CanonicalResearcher` | `modules/core/src/main/scala/scholarchain/domain/SourceRecords.scala:429` | Researcher node | `researcher-v1` (`:445`) | Core, published at `234cc8cc` |
| `WorkRecord` | `modules/core/.../SourceRecords.scala:245` | Work node (a year is required by the builder) | `work-v1` (`:266`) | Core, published |
| `AuthorshipRecord`, `AuthorMention` | `modules/core/.../SourceRecords.scala:598`, `:132` | AuthorMention node, `AUTHORED`, `RESOLVES_TO` | `authorship-v1` (`:613`), `author-mention-v1` (`:148`) | Core, published; resolution policy not accepted (Phase 5 OPEN) |
| `CoauthorEdge` | `modules/core/src/main/scala/scholarchain/domain/GraphRecords.scala:18` | `COAUTHORED_WITH`, keyed by core `coauthorEdgeId` (`ce1`) | `coauthor-edge-v1` (`:38`) | Core, published |
| `Provenance` | `modules/core/.../SourceRecords.scala:22` | `provenance.runId` becomes `producerRunId`; `policyVersion` must equal the load's `policyRevision` | `provenance-v1` (`:37`) | Core, published |
| `SupportingWorks` | `common/GraphCounts.scala:9` | The complete supporting-work set of one edge | `storage-supporting-works-v1` (`:13`) | PROPOSAL (P6-4) |
| `SuppliedGraphCounts` | `common/GraphCounts.scala:65` | Producer-supplied counts that storage checks, never computes | `storage-supplied-graph-counts-v1` (`:77`) | PROPOSAL (P6-5) |
| `TextChunkInput` | `neptune/LoadFiles.scala:323` | TextChunk node input | none | PROPOSAL (P6-8, P8-3) |
| `GraphCountCheck.problems` | `common/GraphCounts.scala:184` | Counts and supporting-work sets against the records | | Entry point |
| `LoadFileBuilder.build` | `neptune/LoadFiles.scala:649` | Records to openCypher CSV files; refuses records the load cannot represent (policy mismatch, missing resolution, work without a year) | | Entry point |
| `LoadValidation.validate`, `validateParsed` | `neptune/LoadValidation.scala:73`, `:93` | Rules over the SERIALIZED files, parsed back; required properties at `:36-71` | | Entry point |
| `NeptuneGraphLoader.prepare`, `load` | `neptune/BulkLoad.scala:383`, `:453` | Build, validate, stage, load, read back; an invalid load stages nothing | | Entry point |
| `NeptuneLoadManifest` | `neptune/LoadManifest.scala:72` | Storage's own load manifest | `storage-neptune-load-manifest-v1` (`:114`) | Storage-local output |

### 2.2 Valid synthetic example

| Artifact | Path under `modules/storage/src/test/resources/` | Checked by |
|---|---|---|
| Fixture records (JSON Lines through core codecs) | `phase7a/fixture/researchers.jsonl`, `works.jsonl`, `authorships.jsonl`, `coauthor-edges.jsonl`, `supporting-works.jsonl`, `graph-counts.json`, `fixture.json` | `scholarchain.storage.fixture.SyntheticFixtureSpec` "every fixture file equals the builder output byte for byte" (`:17`) and "the stored fixture decodes through the core codecs into the builder's records" (`:22`) |
| Load files (golden, CRLF) | `phase7a/golden/neptune/nodes-*.csv` (5), `relationships-*.csv` (5) | `scholarchain.storage.neptune.LoadFilesSpec` "every load file and the load manifest equal their golden bytes" (`:36`) |
| Load manifest (golden) | `phase7a/golden/neptune/load-manifest.json` | same test |

Expected acceptance: `GraphCountCheck.problems` is empty (`GraphCountCheckSpec:32`);
`LoadValidation.validate` returns an empty vector (`LoadFilesSpec:180`, "the serialized fixture
validates"); `NeptuneGraphLoader.load` ends `Loaded` with file counts created 10, unchanged 0,
rejected 0, retried 0, failed 0, and 14 nodes and 17 relationships in the fake
(`NeptuneLoaderSpec:35`). An independent hand-built baseline graph is also valid
(`scholarchain.adversarial.storage.NeptuneAdversarialSpec:191`). The headers of every golden file
are reproduced, byte-checked, in `STORAGE.md` ("Load files of the fixture").

### 2.3 Malformed-input cases

Expected outcome, unless stated: `LoadValidation.validate` returns at least one problem containing
the quoted text; through the loader the report is `NotLoaded(problems)` and every file is
`Rejected("invalid load")` (`neptune/BulkLoad.scala:455-467`), and nothing is staged and no job
starts (`NeptuneLoaderSpec:150`, "an invalid load stages nothing"). Builder refusals (`B`) fail
before any file is built: the loader report is `NotLoaded(problems)` with an empty file list, and
nothing is staged (`LoadProvenanceSpec:38-45`).

Readiness: **READY NOW** means the check is implemented over published core contracts and would
apply unchanged to records decoded from a producer sample. **NEEDS ACCEPTED PHASE 6 CONTRACT** means
it depends on a storage-local proposal or pending decision that may change it.

| Case | Rejected by (module test; adversarial test) | Reason text | Readiness |
|---|---|---|---|
| Missing endpoint node | `LoadValidationSpec:49` "a missing endpoint is rejected"; `NeptuneAdversarialSpec:346` | `missing start node` | READY NOW |
| Self-pair | `LoadValidationSpec:61`; `NeptuneAdversarialSpec:197` | `self-pair` | READY NOW |
| Swapped `COAUTHORED_WITH` endpoints | `LoadValidationSpec:68`; `NeptuneAdversarialSpec:210` | `non-canonical endpoints` | READY NOW |
| Duplicate relationship or node ID | `LoadValidationSpec:78`; `NeptuneAdversarialSpec:230`, `:376` | `duplicate relationship ID`, `duplicate node ID` | READY NOW |
| Collaboration years outside the window | `LoadValidationSpec:88`; `NeptuneAdversarialSpec:254` | `outside the window` | READY NOW |
| First year after last | `LoadValidationSpec:95`; `NeptuneAdversarialSpec:276` | `is after lastCollaborationYear` | READY NOW |
| Window other than the load window | `LoadValidationSpec:105`; `NeptuneAdversarialSpec:240` | `differs from the load window`, `does not match core coauthorEdgeId` | READY NOW |
| `COAUTHORED_WITH` ID not the core `coauthorEdgeId` | `NeptuneAdversarialSpec:217` | see test | READY NOW |
| Other relationship ID not the core `graphEdgeId` | `LoadValidationSpec:188` | `does not match the core graphEdgeId formula` | READY NOW for the formula; endpoint semantics of `AUTHORED`, `RESOLVES_TO`, `DERIVED_FROM`, `SUPPORTED_BY` are fixture-only: NEEDS ACCEPTED PHASE 6 CONTRACT (P6-8) |
| Wrong endpoint labels, node ID outside its label's grammar | `LoadValidationSpec:203`; `NeptuneAdversarialSpec:389` | see test | READY NOW |
| `RESOLVES_TO` from an unresolved mention | `LoadValidationSpec:163` | `whose resolution is UNRESOLVED` | READY NOW (rule); accepted resolution policy pending Phase 5 |
| Mention `resolution` not a core outcome | `LoadProvenanceSpec:266` | see test | READY NOW |
| Byte-level CSV defects (unused type, empty field, non-canonical Int, LF instead of CRLF, header order, label mismatch, width) | `LoadValidationSpec:226`; `NeptuneAdversarialSpec:431`, `:454`, `:460`, `:488`, `:501` | `not used by this contract`, `empty field`, `not a canonical Int`, `CRLF`, `must start with`, `label Topic in a Work file`, `1 fields, header has` | READY NOW (storage's own serialization) |
| File of a pending class (Venue, Institution, Topic) | `LoadValidationSpec:248`; `NeptuneAdversarialSpec:509` | `pending upstream` | READY NOW; adding these classes NEEDS ACCEPTED PHASE 6 CONTRACT (P6-7) |
| `runId` or `producerRunId` that is not a core run ID; `runId` or `policyVersion` other than the load identity | `LoadProvenanceSpec:150` | `is not a core run ID`, `differs from the load run`, `differs from the load's policyRevision` | READY NOW |
| Record produced under another policy, or under none (B) | `LoadProvenanceSpec:98`, `:105`, `:114`, `:129` | `differs from the load's policyRevision`, `provenance states no policyVersion` | READY NOW (rule); the accepted policy revision is pending Phase 5 |
| Authorship with no resolution (B) | `LoadFilesSpec:184` | see test | READY NOW |
| Weight different from the supporting-work set | `LoadValidationSpec:111`, `:118`; `NeptuneAdversarialSpec:290`; `GraphCountCheckSpec:45` | `differs from 2 supporting works`, `supplied weight 2 differs from the loaded 4`; `supplied weight 3` | NEEDS ACCEPTED PHASE 6 CONTRACT (P6-4; D-1 PENDING) |
| Unknown supporting work, or one not `AUTHORED` by both endpoints | `LoadValidationSpec:123`, `:132`; `NeptuneAdversarialSpec:302`; `GraphCountCheckSpec:52`, `:65` | `is not a loaded Work node`, `is not AUTHORED by both endpoints`; `is not in the load`, `does not list both endpoints` | NEEDS ACCEPTED PHASE 6 CONTRACT (P6-4) |
| First or last year different from the supporting works | `LoadValidationSpec:132`; `NeptuneAdversarialSpec:283` | `lastCollaborationYear differs from the latest supporting year 2022` | NEEDS ACCEPTED PHASE 6 CONTRACT (P6-4) |
| Missing supporting-work set or pointer; pointer not an artifact pointer | `LoadValidationSpec:144`; `NeptuneAdversarialSpec:329`; `LoadProvenanceSpec:290`; `GraphCountCheckSpec:52` | `no supporting-work set`, `missing property supportingWorksPointer` | NEEDS ACCEPTED PHASE 6 CONTRACT (P6-4; D-1 PENDING) |
| Supplied counts that differ from the records or files | `LoadValidationSpec:155`; `NeptuneAdversarialSpec:364`; `GraphCountCheckSpec:37`, `:72`; `LoadProvenanceSpec:256` | the count's name first, for example `unresolvedMentions: supplied 0`, `isolatedResearchers: supplied 2`, `researcherNodes` | NEEDS ACCEPTED PHASE 6 CONTRACT (P6-5) |
| Element without `producerRunId` | ACCEPTED today: `LoadValidationSpec:260` "N2 current behavior"; the baseline graph (`NeptuneAdversarialSpec:162`, built by the row builders at `:35-115`) has none | none (passes) | Whether it becomes required is PENDING D-2 |

"see test" means the test asserts on the outcome or on text built from fixture values; read the
cited test for the exact expected string.

## 3. Vector input (Phase 8 producer)

### 3.1 Input types and entry points

| Item | Location | Role | Revision string | Status |
|---|---|---|---|---|
| `VectorDocument` | `vectors/VectorLoader.scala:13` | One document: index kind, subject IDs, window, ordinal, core `chunkId`, text, source dataset, references, run, embedding | none | PROPOSAL (P8-1 to P8-4) |
| `VectorIndexes` (core) | `modules/core/src/main/scala/scholarchain/config/ConfigModel.scala:52-59` | Five configurable index NAME SLOTS: `researchers`, `communities`, `abstracts`, `paths`, `topicInstitutions`. The physical index names are configuration values, mapped to the five kinds by `VectorIndexCatalog.fromCore` (`vectors/VectorIndex.scala:157-170`) | none | Core, published (P8-5) |
| `VectorIndexKind` | `vectors/VectorIndex.scala:49`; labels at `:50-56` | Five storage-local logical labels, written into the index binding as `logicalIndex` (`vectors/VectorLoader.scala:149`) | `researcher-profile-v1`, `collaboration-community-v1`, `paper-abstract-v1`, `collaboration-path-v1`, `topic-institution-summary-v1` (storage-local labels, not physical index names) | PROPOSAL, storage-local; not a published contract (see Phase 7B record 006, R4-11) |
| `VectorIndexSpec`, `IndexDefinition`, `EmbeddingPin` | `vectors/VectorIndex.scala:129`, `:60`, `:116` | Index binding: dimension, distance, model and configuration pin | `storage-vector-index-binding-v1` (`vectors/VectorLoader.scala:119`) | PROPOSAL (P8-6) |
| `MetadataSchema` | `vectors/VectorMetadata.scala:55`; `problems` at `:153` | Metadata fields, filterability and record-003 limits | `storage-vector-metadata-v1` (`:57`) | PROPOSAL (P8-7) |
| `VectorKeys.key` | `vectors/VectorLoader.scala:39`, `:41` | Stable logical document key | none | PROPOSAL (P8-4) |
| `VectorChecks` | `vectors/VectorStore.scala:64` | Key length, data values, request size | | Entry point |
| `VectorLoader.record`, `load` | `vectors/VectorLoader.scala:164`, `:314` | Document to record with all checks; text first, then vectors, read before write | | Entry point |
| `VectorFilters` | `vectors/VectorFilter.scala:32` | Query filter parsing | | Entry point |

### 3.2 Valid synthetic example

| Artifact | Path under `modules/storage/src/test/resources/` | Checked by |
|---|---|---|
| Fixture document and vectors | `phase7a/fixture/semantic-documents.jsonl`, `vectors.json` | `SyntheticFixtureSpec:110`, `:125` |
| Index binding and one stored record (golden) | `phase7a/golden/vectors/index-binding.researcher-profile-v1.json`, `vector-record.researcher-profile-v1.json` | `scholarchain.storage.vectors.VectorLoaderSpec` "golden examples" (`:33`) |

Expected acceptance: the five sample documents build valid records (`VectorValidationSpec:80`); a
clean load writes text, then vectors, and an identical repeat is `Unchanged` (`VectorLoaderSpec:54`).

### 3.3 Malformed-input cases

Expected outcome: the document's `ItemResult` is `Rejected` with a reason containing the quoted text
(valid documents in the same load still land, `VectorLoaderSpec:180`); an index-level refusal
rejects the whole load. Readiness: **READY NOW** when the check implements a record-003 limit that
does not depend on a Phase 8 decision; **NEEDS ACCEPTED PHASE 8 CONTRACT** otherwise. Every row is
also subject to PENDING D-6 (which branch owns the canonical vector adapter contract).

| Case | Rejected by (module test; adversarial test) | Reason text | Readiness |
|---|---|---|---|
| NaN, Infinity, float32 overflow | `VectorValidationSpec:122`; `VectorStoreAdversarialSpec:237` | `NaN and Infinity`, `overflows float32` | READY NOW |
| All-zero vector under cosine | `VectorValidationSpec:122`, `VectorLoaderSpec:180`; `VectorStoreAdversarialSpec:260` | `all-zero vector` | READY NOW |
| Key empty or over 1,024 characters | `VectorValidationSpec:146`; `VectorStoreAdversarialSpec:454` | see test | READY NOW |
| Oversized metadata (filterable over 2 KB, total over 40 KB, more than 50 keys) | `VectorValidationSpec:187`; `VectorStoreAdversarialSpec:338`, `:371` | `filterable metadata is`, `metadata has 60 keys`, `bytes; at most 40960` | READY NOW for the limits; byte accounting is a storage assumption (STORAGE.md) |
| Malformed or unsupported filter; `$startsWith` on a CLASSIC index | `VectorFilterSpec:47`, `:37`; `VectorStoreAdversarialSpec:483`, `:504`, `:513`, `:541` | `must be an object`, `declared CLASSIC` | READY NOW for syntax; index mode PENDING D-5 (P8-8) |
| Dimension different from the index | `VectorValidationSpec:122`; `VectorStoreAdversarialSpec:217` | `does not match the index dimension 8` | Check READY NOW; the expected dimension NEEDS ACCEPTED PHASE 8 CONTRACT (P8-6) |
| Missing, unexpected, ill-typed or loader-owned metadata | `VectorValidationSpec:153`; `VectorStoreAdversarialSpec:280`, `:405` | `missing metadata researcherId`, `unexpected metadata workId`, `topicId must be string`, `reference runId is set by the loader` | NEEDS ACCEPTED PHASE 8 CONTRACT (P8-7; D-4 PENDING) |
| Duplicate key in one load | `VectorLoaderSpec:159`; `VectorStoreAdversarialSpec:108` | `duplicate vector key` | NEEDS ACCEPTED PHASE 8 CONTRACT (P8-4) |
| Another embedding model or configuration for an index | `VectorLoaderSpec:116`, `VectorValidationSpec:204`; `VectorStoreAdversarialSpec:170`, `:197` | `rebuild into a new index version`, `embeddingModel differs` | NEEDS ACCEPTED PHASE 8 CONTRACT (P8-6) |
| Same key, different content in a later load | `VectorLoaderSpec:105`; `VectorStoreAdversarialSpec:140` | `conflict:` | NEEDS ACCEPTED PHASE 8 CONTRACT (P8-10) |
| Same key, identical content, later run | `VectorLoaderSpec:91` (all `Rejected` today; the first run's vectors stay) | see test | PENDING D-3 (P8-12) |

## 4. Upstream fields still missing or unsettled

| Item | Where recorded | State |
|---|---|---|
| Phase 6 node, edge, supporting-work, count and manifest exports | `HANDOFFS.md` P6-1 to P6-9 | Not yet published |
| Supporting-work evidence contract and pinned lineage (producer run differs from load run, finding N1) | P6-4; D-1 | PENDING |
| Supplied graph counts and the unresolved definition | P6-5 | PROPOSAL |
| Run fields (`loadRunId`, `producerRunId`; whether `producerRunId` is required, finding N2) | D-2 | PENDING |
| Re-run policy for graph and vectors | P6-10, P8-12; D-3 | PENDING |
| Venue, institution, topic classes and their edges | P6-7 | Not yet published |
| `DERIVED_FROM`, `SUPPORTED_BY`, `DatasetSnapshot`, `TextChunk` semantics | P6-8 | PROPOSAL |
| Text location, chunk identity, vector key | P8-1, P8-3, P8-4 | PROPOSAL |
| Model, configuration revision, dimension, distance per index | P8-6 | Not yet published |
| Metadata schema and a filterable run field | P8-7; D-4 | PENDING |
| Vector bucket index mode | P8-8; D-5 | PENDING |
| Canonical vector adapter contract | D13; D-6 | PENDING |

## 5. Required producer owner and revision

| Input | Producer owner (per `HANDOFFS.md`) | Required revision |
|---|---|---|
| Graph export (nodes, edges, supporting works, counts, manifest) | `spark-engineer`; decisions `entity-resolution-engineer`; shared contracts `domain-engineer` | An accepted, committed producer revision; none exists yet. Phase 6 local preparation by `spark-engineer` exists only as uncommitted local work at base `234cc8c` in another checkout and is not accepted for integration. |
| Vector documents (rendering, chunking, model, configuration) | `rag-engineer`; shared configuration fields `domain-engineer`; work queue and batching `storage-engineer` | An accepted, committed producer revision, accepted for this purpose; none is established here. Orchestrator fact, observed read-only from this repository's shared refs (Phase 7B record 027 §2): branch `phase-08-embedding-local` has commit `33ca7b01736c2ced48a98b265d21efca7d48d4d9` ("feat(embedding): add verified local embedding preparation", 2026-11-13). It is not merged into this branch, and Phase 7B did not read or build that checkout. Whether it constitutes an accepted producer contract revision for storage input is not established here. |
| Core record contracts | `domain-engineer` | Published at `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (`HANDOFFS.md`) |
