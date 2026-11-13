# Record 026: decision proposals, revision 2 (supersedes record 022 Part 2)

Orchestrator proposals for human review. Not decisions, not approvals, not implemented. Record 022 is
kept unchanged with its original status; its Part 1 (findings register) stays current except where
record 027 updates F9. This revision corrects record 022 Part 2 for code-reviewer findings R3-1 to R3-5
(record 025), each verified by the orchestrator against the code.

## D-1. P6-4 supporting-work evidence and N1: pinned evidence lineage

- **Current** (HANDOFFS P6-4; `RunPublication.scala:345-365`): pointer
  `scholarchain-artifact://graph/coauthor-supporting-works/window=<start>-<end>` names no run;
  `resolveSupportingWorks` resolves only in a published S3 run whose `runId` equals `edge.provenance.runId`.
  *(Corrected, R3-2.)* Which run the S3 stage publishes under is a test-harness convention
  (`StageHarness`: plan run = ledger run); `CrossStorePublisher` does not check that a stage's plan run
  equals the ledger run. A load with producer run ≠ load run succeeds in Neptune but its evidence
  resolves only where an S3 run equal to the producer run is published (N1).
- **Proposed**: an evidence reference pinning lineage — `{producerRunId, artifactId, contentChecksum}`
  (pointer form or structured core record; a pointer with `?`/`&` needs a new storage parser because
  `PathRules` rejects them; length fits core's 512 limit per R3). The load run's S3 manifest lists every
  producer artifact it uses with that triple, so `_PUBLISHED.json` pins the exact producer bytes;
  resolution goes through the lineage entry and verifies the checksum. Add a `CrossStorePublisher` check
  that every stage plan names the ledger run (closes R3-2's gap). Interim, until decided: optional
  fail-closed refusal of COAUTHORED_WITH with producer run ≠ load run.
- **Rationale**: reproducible evidence across re-loads; no copying of producer data; a corrected
  producer rerun cannot silently answer an older edge.
- **Impact**: domain-engineer (core contract, both `core` and `core212`); spark-engineer emits references and
  checksums; storage consumes; rag-engineer cites in evidence bundles.
- **Edits/tests**: core contract + tests (both variants); storage manifest lineage, resolver and parser,
  publisher plan-run check, goldens, STORAGE.md, HANDOFFS P6-4/P6-9; tests for P ≠ R resolving and a
  tampered checksum refused. *(Added, R3-3.)* If the interim fail-closed rule is adopted, test-engineer
  must change `ContentOracleAdversarialSpec.scala:451-452, 572, 733`, which today deliberately loads with
  load run ≠ producer run and expects success (documented current behavior, STORAGE.md:865-870).
- **Local acceptance**: not affected. Required before real Phase 6 integration.

## D-2. Run fields: one explicit vocabulary in every store

- **Current** *(corrected, R3-1)*: storage's `runId` already means three things.
  - Load run: Neptune elements (`runId`, with `producerRunId` separately, `LoadFiles.scala:330-345`) and
    vector metadata (`VectorLoader.scala:177`).
  - Storage run: RunLedger (`RunLedger.scala:173, 198`), ArtifactRegistry (`RuntimeTables.scala:483`),
    S3 run keys and manifests.
  - Producing run: EntityLinkCache (`RuntimeTables.scala:81, 116`, the authorship's `provenance.runId`)
    and EvidenceBundle (`:356`, the bundle's `provenance.runId`).
  - Core `Provenance.runId` means the producing run.
- **Proposed**: `loadRunId` (storage run that wrote and gates the data) and `producerRunId` (core
  `provenance.runId`) as explicit, separate fields everywhere both apply; never a bare `runId` in storage
  items or properties; `producerRunId` required wherever a core record is the source (closes N2).
- **Rationale**: removes ambiguity that already exists across tables; prerequisite for D-1 and D-3.
- **Impact**: storage only (no core change); rag-engineer reads `loadRunId` for gating.
- **Edits/tests**: storage sources, all goldens, STORAGE.md, HANDOFFS; test-engineer T1 baseline graph
  and ContentOracle expectations.
- **Local acceptance**: not required; cheapest before real data or an index exists.

## D-3. P6-10 and P8-12 re-run policy (revised, R3-5)

Record 022's `firstLoadRunId` proposal is **withdrawn as the recommendation**: an element first written by
an abandoned run and later reloaded identically by a published run would stay hidden forever under a
first-load gate.

- **Current** (HANDOFFS P6-10, P8-12): elements and vectors carry the load run; conflict comparison
  includes it; any second run over the same IDs is `Rejected`; the ledger already supports recovering
  the same run (`FAILED → LOADING`).
- **Proposed (recommended): strict single-run ownership with resume-not-replace.** Keep today's rule that
  every element or vector belongs to exactly one load run. Add the operational rule: a run that has written
  any data is resumed (same run ID) until PUBLISHED, never replaced by a new run; replacing it requires
  human-approved cleanup of that run's elements (a destructive action). A new run over the same identities
  happens only with new identities (new policy or window → new `ce1`; new vector index version).
- **Rationale**: run gating stays exact (one owner run per element), which keeps D-4 correct; no hidden or
  silently overwritten content; matches the existing ledger recovery path.
- **Alternative (not recommended now)**: run-independent identity with per-run membership gating
  (membership recorded in RunLedger/ArtifactRegistry/manifests and checked after retrieval). Correct for
  shared content but cannot use a run pre-filter (conflicts with D-4) and needs a membership store per run.
- **Unverified dependency**: both options, and Neptune RESUME of a partly loaded file, assume re-inserting
  an identical row is a no-op. That is a fake assumption (STORAGE.md), not a record-003 fact; record 003
  says only that a new value on an existing ID is an error. A future, separately approved AWS suite must
  confirm it.
- **Impact**: storage documentation and a ledger guard (refuse a new run whose plan overlaps identities of
  an unpublished, non-abandoned run, or require explicit human-approved cleanup); spark and rag unaffected.
- **Local acceptance**: not affected; needed before a second real run.

## D-4. P8-7 filterable run field (and N5)

- **Current** (HANDOFFS P8-7; `VectorMetadata.scala:59-67`): `runId` non-filterable; `publishedQuery`
  filters after top K and may return fewer than K; unpublished vectors occupy slots.
- **Proposed**: make `loadRunId` (D-2) FILTERABLE. With D-3's single-owner rule each vector has exactly one
  load run, so a pre-filter is exact. Prefer `$eq` on a single pinned serving run where retrieval pins one
  run; use `$in` over published runs only if multiple runs must be searched. Keep the post-filter gate as
  defense in depth.
- **Record-003 basis**: a non-filterable key can never become filterable, so decide before index
  creation; `$in` takes a non-empty array of primitives; ≤ 100 filter constraints per query on ENHANCED.
  *(Added, R3-5.)* How many constraints one `$in` counts as, and any limit on its array length, are not in
  record 003; unverified until a separately approved AWS suite.
- **Impact**: small filterable-budget cost; rag-engineer retrieval uses the filter.
- **Edits/tests**: metadata schema, non-filterable list, index-binding golden, filter tests, STORAGE.md.
- **Local acceptance**: not affected; must precede index creation.

## D-5. P8-8 vector bucket index mode (unchanged from record 022)

Create the vector bucket new so it is ENHANCED (record 003: buckets created on or after 2026-09-30);
declare ENHANCED in storage configuration; record the mode in reviewed Terraform (infra-engineer); keep
CLASSIC as a refusal path. Makes D-4 pre-filtering effective. Not a local-acceptance item; Phase 12 gate.

## D-6. D13 canonical S3 Vectors adapter contract

- **Current**: unchanged from record 022 (HANDOFFS "Open coordination item: D13").
- **Proposed**: Phase 7A's `scholarchain.storage.vectors` becomes the single canonical contract, published
  under a name (e.g. `storage-vector-adapter-v1`: index binding, key format, metadata schema and
  filterability, record-003 limits, filters, read-before-write, `publishedQuery` gate); Phase 8's storage
  work (work queue, batching, unchanged-text skipping) calls it and adds no second validator; merge Phase 7A
  first and rebase Phase 8 onto it.
- **Rationale** *(corrected, R3-4)*: reviewed (R2 APPROVE); vector-adapter coverage is the module suites
  `VectorValidationSpec` (9), `VectorFilterSpec` (5), `VectorLoaderSpec` (13) plus independent
  `VectorStoreAdversarialSpec` (23) and one ContentOracle vector test; the full adversarial set is 122 tests.
- **Impact**: Phase 8 branch drops or delegates its fake-sink validation; coordination with the Phase 8
  session; Phase 7 does not edit that checkout.
- **Local acceptance**: not affected; settle before either branch merges.
