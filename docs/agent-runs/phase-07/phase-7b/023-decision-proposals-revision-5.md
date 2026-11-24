# Record 023: decision proposals, revision 5 (self-contained; replaces records 007 and 019)

Orchestrator proposals for human review. **Not decisions, not approvals, not owner adoption, not
authorization to implement.**
- This record is complete on its own. It replaces records 007 and 019 as the current proposal text; both
  are kept unchanged.
- History, also unchanged: Phase 7A records 022, 026 and 029; Phase 7B records 006, 017 and 022
  (code-reviewer findings R4-1..R4-13, R5-3..R5-4, R6-2..R6-5).
- No part of this record has to be read as a patch to another record.
- Cited lines are the final Phase 7B working tree.

## D-1. Supporting-work evidence lineage (finding N1; R4-6, R4-7, R4-8, R5-4, R6-3, R6-5)

**Facts:**
- `COAUTHORED_WITH` carries a pointer
  `scholarchain-artifact://graph/coauthor-supporting-works/window=<s>-<e>` that names no run.
  `resolveSupportingWorks` resolves it only in a published S3 run equal to the edge's producer run.
  - A load with producer run ≠ load run therefore loads into Neptune, but its evidence does not resolve
    (N1).
  - The fixture has P == R.
  - `ContentOracleAdversarialSpec.scala:451-452, 572, 733` deliberately load with P ≠ R and expect
    success, which is documented current behavior.
- `EvidenceRef(zone, relativeKey, contentChecksum)` already pins bytes across runs.
  - Defined at `RunManifest.scala:9`; built by `evidenceRefTo` at `RunPublication.scala:33-35`.
  - Publication checks existence and checksum (`RunPublication.scala:180-192`).
  - Resolution is `ArtifactKeys.ref(zones, zone, relativeKey)`, relative to a per-zone location.
  - Zone names are storage-local `LogicalZone` wire names (`LogicalNames.scala:6-13`).
  - Each location is a caller-supplied bucket plus prefix (`ZoneLocation`, `ZoneMap.fromCoreStorageConfig`).
  - Core `StorageConfig` has `rawBucket`, `curatedBucket`, `graphBucket` and `ragBucket`, with no prefixes
    and no reports or logs bucket (`ConfigModel.scala:36-42`).
- `_PUBLISHED.json` holds `planHash` and `ledgerContentHash`. The publisher never compares `planHash`
  with the manifest the S3 stage wrote (`CrossStore.scala:74-87, 108-277`).
- `StageLoader` exposes only `store` and `loadAndVerify()` (`CrossStore.scala:16-19`).

**Proposed:**
1. **Lineage entry.**
   - The load run's S3 manifest gets a lineage section. Each entry is `{producerRunId, zone, relativeKey,
     contentChecksum}`, which reuses the `EvidenceRef` fields.
   - A full `relativeKey` means core does not need storage's `artifact/schema=/run=/file` key layout.
2. **Resolution and integrity.** Supporting-work resolution goes through the lineage entry: storage reads
   the referenced object and refuses it when its SHA-256 differs from `contentChecksum`.
3. **Shared location contract (still required, R5-4/R6-5).** A producer limited to `core212`
   (spark-engineer) must place objects where storage will resolve them. That needs a shared, versioned
   location contract. Two forms are possible, and the human picks one:
   - (i) **Core location contract (recommended).** domain-engineer publishes, in both `core` and
     `core212`:
     - the zone wire names;
     - the zone-to-bucket mapping: raw → `rawBucket`, curated → `curatedBucket`, graph → `graphBucket`,
       semantic-context → `ragBucket`;
     - a per-zone prefix carried in configuration (new `StorageConfig` fields, or a fixed rule such as
       "empty prefix");
     - the rule that a key is `prefix/relativeKey`.

     Storage builds its `ZoneMap` from the same values, so producer and loader cannot disagree.
   - (ii) **Bucket-qualified reference.** The lineage entry carries `{producerRunId, bucket, key,
     contentChecksum}`. Storage needs a resolver for absolute references and a bucket allowlist from
     configuration. This widens storage's read surface and needs an allowlist decision.
4. **Producer completeness.**
   - Publication refuses a lineage entry whose producer run is not complete under the producer's own
     completion contract (for example, a producer manifest or completion marker).
   - Phase 6 must define that contract: spark-engineer, with domain-engineer if it goes in core.
   - Until then, storage can verify only existence and checksum.
5. **Plan pinning (R4-7).** The S3 `StageLoader` exposes the checksum of the manifest it wrote.
   `CrossStorePublisher` refuses publication when that checksum differs from the ledger `planHash`.
6. **Stage run (R3-8, R4-8).** Each `StageLoader` exposes the run its plan names, and the publisher refuses
   a mismatch with the ledger run:
   - S3: the manifest `runId`.
   - Neptune: `NeptuneLoadInput.runId`.
   - Vectors: a new check that every `VectorDocument.runId` equals the stage run.
   - DynamoDB: the ledger run for run-scoped tables. Producer-attributed items (EntityLinkCache,
     EvidenceBundle) carry `producerRunId` under D-2.
7. **Interim, optional.** Until D-1 is decided, refuse fail-closed any COAUTHORED_WITH whose producer
   run ≠ load run. If adopted, test-engineer changes the three ContentOracle cases above.

**Owners if adopted:**
- domain-engineer: location contract (i), both variants.
- spark-engineer: emits keys, checksums and a completion contract.
- storage-engineer: manifest lineage, resolver, `StageLoader`, publisher checks.
- rag-engineer: cites the entries.

**Local acceptance:** not affected. Required before real Phase 6 integration.

## D-2. Run fields: one explicit vocabulary (unchanged from Phase 7A record 026 D-2)

**Current.** In storage, `runId` means three different things:
- Load run: Neptune elements (alongside a separate `producerRunId`) and vector metadata.
- Storage run: RunLedger, ArtifactRegistry, S3 run keys and manifests.
- Producing run: EntityLinkCache and EvidenceBundle.

Core `Provenance.runId` means the producing run. Today `producerRunId` is optional for the Neptune
validator (finding N2; STORAGE.md as updated in Phase 7B).

**Proposed:**
- `loadRunId` (the storage run that wrote and gates the data) and `producerRunId` (core
  `provenance.runId`), as explicit, separate fields everywhere both apply. No bare `runId`.
- `producerRunId` is required wherever a core record is the source. This closes N2.
- Run-less identity nodes (D-3) carry neither field.

**Impact:**
- storage only.
- rag-engineer reads `loadRunId` for gating.
- test-engineer updates the baseline graph and ContentOracle expectations.

## D-3. Re-run policy for Neptune and vectors (R4-1..R4-5, R5-3, R6-2, R6-4)

**Facts:**
- Every loaded node class except DatasetSnapshot carries `runId` and policy-, snapshot- or window-dependent
  properties:
  - Researcher, Work, AuthorMention: `runId`, `policyVersion` or `snapshot`, plus `resolution` on
    AuthorMention.
  - TextChunk: `runId` and the load window.
- DatasetSnapshot's ID is `datasetSnapshotNodeId(source, snapshot)` (`StableIds.scala:222-231`). Its row
  is `nodeId`, `snapshot` and `source` (`LoadFiles.scala:521-531`), every value a function of the ID.
  Every run over the same snapshot emits the same row.
- Every relationship carries `runId`.
  - `ce1` hashes the window and policy.
  - `ge1` (AUTHORED, RESOLVES_TO, DERIVED_FROM, SUPPORTED_BY) hashes class, endpoints, policy and
    sourceEvidence, but not the window.
- Templates do not filter by run and apply `LIMIT` before the runtime gate. `work-mentions` gates only on
  the mention's run. No template traverses DatasetSnapshot or DERIVED_FROM.
- Today a second run over shared IDs is refused only incidentally, at its node files. Files loaded before
  the error stay loaded (`failOnError`).

**Option A (recommended now): strict single-run ownership of run-owned elements, with an explicit
pre-staging guard.**
1. **Run-owned elements** are every Neptune element whose row carries `runId`, and every vector. Each
   belongs to exactly one load run, as today.
2. **Run-less identity nodes** are nodes whose ID determines every property of their row. Today
   DatasetSnapshot is the only one. Every run that emits one shares it, as today.
3. **Resume, never replace.** A run that has written any data is resumed under the same run ID until
   PUBLISHED. It is never replaced by a new run.
4. **Pre-staging guard (new).** Before staging any file:
   - For each run-owned element ID in the new plan, look it up by ID through `GraphReadPort`. The plan
     bounds the number of lookups.
   - If the element exists with a `runId` other than the plan's run, refuse the load.
   - The graph lookup is authoritative. Earlier runs' manifests and staged files are diagnostics only:
     staged does not mean loaded, and listing is capped at 1,000 keys with no continuation
     (`ObjectStore.scala:34-41`).
   - For each run-less identity node in the plan, look it up by ID. If it exists with different
     properties, refuse the load.
5. **Classification of new classes.** A new node class must be declared run-owned (it carries `runId`)
   or run-less (every property is a function of its ID). The guard's classification list is part of
   the implementation, with tests for both kinds.
6. **Cleanup.** A second run over overlapping run-owned identities requires either human-approved
   destructive cleanup of the first run's elements, or a separate graph, whose cost needs approval.

**Consequences:**
- One graph holds one run's version of every run-owned identity. The double counting described in R4-3
  cannot arise.
- `work-mentions` keeps its node run (R4-2).
- Runs over disjoint researchers and works of the same snapshot are allowed: they share only the
  DatasetSnapshot node, whose row is identical.
- Limit: there is no multi-policy, multi-window or multi-snapshot history in one graph for run-owned
  elements. A new policy, window or snapshot over the same researchers, works or mentions means cleanup or
  a new graph.

**Option B (not recommended now): shared identity nodes plus run-owned facts.** This is a cross-phase
redesign. All of the following are required:
- (i) Node rows keep only ID-fixed attributes. Policy-, run-, window- and snapshot-dependent attributes
  move to run-owned relationships or observation nodes.
- (ii) Every `ge1`-identified relationship gets a window- or run-bearing identity. This is a core
  `StableIds` change (domain-engineer, both variants), with spark-engineer and entity-resolution-engineer
  consulted.
- (iii) Every template takes a serving-run or policy-and-window parameter and filters before `LIMIT`.
  Engine support for that is unverified.
- (iv) TextChunk lineage moves to a run-owned relationship.

Owners: storage-engineer, domain-engineer, spark-engineer, entity-resolution-engineer, and rag-engineer as
consumer.

**Vectors (both options):**
- A model change under one index is refused before any put (`VectorLoader.scala:135-161, 234-244,
  340-359`).
- A new model, or re-embedding existing keys, needs a new physical index version from configuration.
- Open gaps:
  - `VectorIndexKind.logicalName` is fixed at `-v1` (`VectorIndex.scala:50-56`).
  - Nothing records which index version serves which run.

**Unverified AWS dependencies (separately approved AWS suite):**
- Re-inserting an identical row is a no-op. Run-less node sharing and RESUME both rely on this.
- What RESUME does with the rows of a partly loaded, failed file.

**Local acceptance:** not affected. Must be decided before a second real run is loaded.

## D-4. Serving-run filtering for vectors (R4-10)

**Facts:**
- `PublishedRuns` answers only `isPublished(runId)`.
- The ledger cannot list runs.
- No artifact records a serving run.
- Vector keys carry no run or policy.

**Proposed:**
- Make `loadRunId` (D-2) FILTERABLE before any index exists. A non-filterable key can never become
  filterable (Phase 7A record 003).
- Retrieval uses `$eq` on one serving run. A new, explicitly recorded serving pointer names that run:
  storage-engineer writes it in a human-approved promotion step, and rag-engineer reads it.
- Defer `$in` over published runs. No list of published runs exists, and constraint counting and array
  length are unverified.
- Keep the post-filter gate.
- Under D-3 Option B, the Neptune templates take the same parameter.

**Unverified:** that ENHANCED pre-filtering returns K matches for a run filter.

## D-5. Vector bucket index mode (R4-9)

**Facts:**
- Buckets created on or after 2026-09-30 have ENHANCED indexes. That follows from the creation date; it
  is not a setting.
- Phase 7A record 003 names no API that sets or reports the mode.
- The code accepts CLASSIC and ENHANCED as caller declarations. Under CLASSIC it refuses only
  `$startsWith` and post-filters.

**Proposed:**
- infra-engineer creates the bucket in reviewed Terraform and records the intent and the creation date.
- storage-engineer keeps CLASSIC as an accepted declaration.
- ENHANCED is declared only after a separately approved AWS check.
- Indexes are created by the storage loader (`VectorLoader.scala:201-225`), not by Terraform.

## D-6. Canonical S3 Vectors adapter (R4-12)

**Proposed:**
- `scholarchain.storage.vectors` stays the single storage-owned implementation. Phase 8 storage work calls
  it and adds no second validator.
- Publishing it under a contract name waits until two things are true:
  - D-2 and D-4 settle the metadata schema and filterability;
  - rag-engineer accepts, as HANDOFFS P8-4 and P8-7 require.
- build-engineer owns the `build.sbt` side of the merge.
- The merge order (Phase 7 first, then Phase 8 rebased) needs human approval.
- Consumer: rag-engineer.

## Status of review findings carried by this record

- R3-7: open. Settled by the D-3 choice.
- R3-8: proposed in D-1 item 6.
- R4-1..R4-13, R5-3, R5-4 and R6-2..R6-5: addressed in the text above.
- None is implemented.
