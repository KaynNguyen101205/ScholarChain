# Record 007: decision proposals, revision 4 (successor to records 026 and 029)

Orchestrator proposals for human review. **Not decisions, not approvals, not owner adoption, not
authorization to implement.** Records 022, 026 and 029 under `phase-7a/` stay unchanged as archived.
This revision answers code-reviewer findings R4-1..R4-13 (record 006). It has NOT been reviewed; it needs a
code-reviewer pass before human review.

Supersession (R4-13): this record replaces record 026 D-1, D-3, D-4, D-5, D-6 and record 029 in full as the
current proposal text. Record 026 D-2 stays current, with the note under D-2 below. Record 029's node rule
("nodes: run-independent shared reference data") is **withdrawn**: R4-1 shows that 4 of 5 node classes carry
policy-, run-, window- or snapshot-dependent attributes (`LoadFiles.scala` node builders at HEAD `e0fb89f`).

## D-3. Re-run policy for Neptune and vectors (replaces 026 D-3 and 029)

- **Facts at HEAD** (record 006, orchestrator-checked):
  - Node rows carry policy, run, snapshot or window attributes: Researcher, Work, AuthorMention, TextChunk.
    Only DatasetSnapshot carries none of them (R4-1, R4-5).
  - `ge1` (AUTHORED, RESOLVES_TO, DERIVED_FROM, SUPPORTED_BY) hashes class, endpoints, policy and
    sourceEvidence, not window. So a new window or snapshot under the same policy repeats these IDs (R4-4).
  - Templates do not filter by run, apply `LIMIT` before the runtime gate, and `work-mentions` gates only on
    the mention's run (R4-2).
  - Today a second run over shared IDs is refused only incidentally, at its node files, after earlier files
    may have loaded (`failOnError` keeps data loaded up to the error) (R4-3).
- **Option A (recommended now): strict single-run ownership with an explicit pre-staging overlap guard.**
  - Every Neptune element and every vector belongs to exactly one load run, as today.
  - A run that has written data is resumed under the same run ID until it is PUBLISHED, never replaced.
  - New: before staging, refuse a load whose element IDs overlap the IDs of any other run already in the
    graph. The ID list is bounded and read through `GraphReadPort` or the run's manifests. The refusal
    must happen before any file is staged or loaded.
  - A second run over overlapping identities requires either human-approved destructive cleanup of the
    first run's elements, or a separate graph. A separate graph has a cost that needs approval.
  - Consequences:
    - One graph serves one run's version of every shared identity, so the double count of R4-3 cannot
      arise through shared nodes.
    - `work-mentions` keeps its node run (R4-2 does not arise).
    - D-2 applies unchanged.
  - Limit, stated plainly: Option A gives no multi-policy or multi-window history in one graph. A new
    policy, window or snapshot over the same researchers means cleanup or a new graph.
- **Option B (not recommended now; a larger cross-phase redesign): shared identity nodes plus run-owned
  facts.** Every element below is needed; none of them is optional.
  - (i) Node rows keep only attributes fixed by the node ID. `policyVersion`, `resolution`, `snapshot`,
    window years, `displayName`/`title` provenance and `producerRunId` move to run-owned relationships or
    run-owned observation nodes (R4-1, R4-5).
  - (ii) Every `ge1`-identified relationship gets a run- or window-bearing identity. This is a core
    `StableIds` change (domain-engineer, both `core` and `core212`), with spark-engineer and
    entity-resolution-engineer consulted (R4-4).
  - (iii) Every template takes a serving-run (or policy and window) parameter and filters inside the
    query before `LIMIT` (R4-2, R4-3). Engine support for these parameters is unverified (record 003).
  - (iv) TextChunk lineage goes through a run-owned relationship (R4-5).
  - Owners: storage-engineer, domain-engineer, spark-engineer, entity-resolution-engineer, and
    rag-engineer as the template consumer.
- **Vectors (both options)**, per R4-11:
  - A model change under one index is refused before any put. The code agrees (`VectorLoader.scala:135-161,
    234-244, 340-359`).
  - A new embedding model or re-embedded keys need a new physical index version, which is a configuration
    value from core `VectorIndexes`.
  - Gap to settle if this route is used: `VectorIndexKind.logicalName` is fixed at `-v1`
    (`VectorIndex.scala:50-56`), and nothing records which index version serves which run.
- **Unverified AWS dependencies** (both options; a separately approved AWS suite must test them):
  - Re-inserting an identical row is a no-op.
  - What RESUME does with the rows of a partly loaded, failed file.
- **Local acceptance**: not affected. Must be decided before a second real run is loaded.

## D-1. Supporting-work evidence lineage (replaces 026 D-1 and 029's D-1 amendment)

- **Facts at HEAD**:
  - Today's pointer names no run, and resolution requires an S3 run equal to the edge's producer run (N1).
  - An existing shape already pins bytes across runs and is verified at publication:
    `EvidenceRef(zone, relativeKey, contentChecksum)` (`RunPublication.scala:33-35, 180-192`) (R4-6).
  - `_PUBLISHED.json` holds `planHash` and `ledgerContentHash`. The publisher never compares `planHash`
    with the manifest the S3 stage wrote (`CrossStore.scala:74-87, 108-277`) (R4-7).
- **Proposed**:
  1. **Lineage entry.** The load run's S3 manifest gets a lineage section. Each entry is
     `{producerRunId, zone, relativeKey, contentChecksum}`, which reuses the `EvidenceRef` fields.
     - With a full `relativeKey`, storage's key layout does not have to become a core contract (R4-6).
     - spark-engineer (Scala 2.12, `core212` only) must emit the relative key and SHA-256 of each
       artifact it produces. Plain strings suffice, and no storage code dependency is needed.
     - Supporting-work resolution goes through the lineage entry and verifies the checksum.
  2. **Producer completeness.** Publication refuses a lineage entry whose producer run is not complete
     under the producer's own completion contract.
     - Phase 6 must define that contract, for example a producer manifest or completion marker. This is a
       Phase 6 contract dependency (spark-engineer, with domain-engineer if it goes in core).
     - Until then, storage can verify existence and checksum only, as `verify` does today.
  3. **Plan pinning (R4-7).** The S3 `StageLoader` exposes the checksum of the manifest it wrote, and
     `CrossStorePublisher` refuses publication when that checksum differs from the ledger `planHash`.
  4. **Stage run (R3-8, R4-8).** Each `StageLoader` exposes the run its plan names, and the publisher refuses
     any mismatch with the ledger run. Per stage:
     - S3: the manifest `runId`.
     - Neptune: `NeptuneLoadInput.runId`.
     - Vectors: a new check that every `VectorDocument.runId` equals the stage run.
     - DynamoDB: the stage's ledger run for run-scoped tables. Producer-attributed items (EntityLinkCache,
       EvidenceBundle) carry `producerRunId` under D-2.
  5. **Interim.** Until D-1 is decided, an optional fail-closed refusal of COAUTHORED_WITH where producer
     run ≠ load run. If adopted, test-engineer changes `ContentOracleAdversarialSpec.scala:451-452, 572, 733`
     (unchanged from 026).
- **Owners if adopted**:
  - storage-engineer: manifest lineage, resolver, `StageLoader`, publisher checks.
  - spark-engineer: emits keys and checksums.
  - domain-engineer: only if a lineage record is placed in core, both variants.
  - rag-engineer: cites the entries.

## D-2. Run fields (record 026 D-2 stays current)

Unchanged under D-3 Option A. Under Option B, nodes would carry no `loadRunId`, and D-2's rule ("`loadRunId`
everywhere both apply") would need rewording for nodes (R4-13).

## D-4. Serving-run filtering (replaces 026 D-4)

- **Facts at HEAD** (R4-10):
  - `PublishedRuns` answers only `isPublished(runId)`.
  - The run ledger cannot list runs.
  - No artifact records a serving run.
  - Vector keys carry no run or policy, so two runs over the same keys cannot coexist in one index version.
- **Proposed**:
  - Vectors: make `loadRunId` (D-2) FILTERABLE before any index exists. A non-filterable key can never
    become filterable (record 003).
  - Retrieval uses `$eq` on one **serving run**. A new, explicitly recorded serving pointer names that run,
    for example an ArtifactRegistry entry written by a human-approved promotion step (storage-engineer
    writes it; rag-engineer reads it).
  - `$in` over several published runs is deferred: no published-run listing exists, and record 003 does not
    say how many constraints one `$in` counts as or how long its array may be (unverified).
  - Keep the post-filter gate as defense in depth.
  - Under D-3 Option B, the Neptune templates take the same serving-run parameter.
- **Unverified**: that ENHANCED pre-filtering returns K matches for a run filter. Record 003 says only
  "pre-filtering".

## D-5. Vector bucket index mode (replaces 026 D-5)

- **Facts** (R4-9; record 003):
  - Indexes in buckets created on or after 2026-09-30 are ENHANCED. That follows from the bucket's creation
    date; it is not a setting.
  - Record 003 names no API parameter that sets or reports the mode.
  - The code accepts CLASSIC and ENHANCED as caller **declarations** (`VectorIndex.scala:36-44`).
  - Under CLASSIC it refuses only `$startsWith` and post-filters. The replay harness defaults to CLASSIC.
- **Proposed**:
  - infra-engineer creates the bucket in reviewed Terraform and records the intent and the creation date.
  - storage-engineer keeps CLASSIC as an accepted declaration, which is current behavior. This corrects
    026's "refusal path" wording.
  - ENHANCED is declared only after a separately approved AWS check shows pre-filtering behavior on that
    bucket.
  - Indexes are created by the storage loader (`VectorLoader.scala:201-225`), not by Terraform.

## D-6. Canonical S3 Vectors adapter (replaces 026 D-6)

- **Proposed**:
  - `scholarchain.storage.vectors` stays the single storage-owned implementation. Phase 8 storage work calls
    it and adds no second validator.
  - Publishing it under a contract name (for example `storage-vector-adapter-v1`) waits until two things
    are true:
    - D-2 and D-4 settle the metadata schema and filterability (R4-12);
    - rag-engineer accepts, as HANDOFFS P8-4 and P8-7 require (`HANDOFFS.md:50, 53`).
  - build-engineer owns the `build.sbt` side of merging the two branches (`HANDOFFS.md:68-69`).
  - The merge order (Phase 7 first, Phase 8 rebased) is unchanged and needs human approval.
- **Consumers**: rag-engineer (restored, per R4-12).

## Status of R3-7 and R3-8 (record 028)

- R3-7: still open. Record 029's fix is withdrawn (R4-1). It is settled by the human's choice under D-3
  (Option A or B).
- R3-8: addressed in proposal text by D-1 item 4 (with R4-8). Not implemented.
