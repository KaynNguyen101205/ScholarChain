# Record 022: findings register and decision proposals (orchestrator)

Evidence assembly and proposals only. Nothing here is a human decision, a contract approval, or an
acceptance. Nothing here is implemented. Sources: record 019 (R2 report, archived wording), record
020, `modules/storage/HANDOFFS.md` (SHA-256 `db00cb0c…`), and the cited code at the record-019 snapshot.

## Part 1. Findings register

| ID | Severity | Paths (record 019 wording) | Disposition | Owner | Closure condition |
|---|---|---|---|---|---|
| N1 | Medium | `LoadFiles.scala:333-341`; STORAGE.md:865-870; `RunPublication.scala:356-361`; `LoadProvenanceSpec.scala:190-216`. "F1 allows producer run ≠ load run … but F4 resolves edge evidence only in an S3 run equal to the producer run, while the cross-store S3 stage publishes under the load run." Not triggered by the fixture (P == R). | Open; not blocking local acceptance; "close before Phase 6 integration". Settled by the P6-4 decision (Part 2, D-1). | storage-engineer | P6-4 decided; then either fail-closed refusal of COAUTHORED_WITH with producer run ≠ load run, or pinned evidence lineage implemented, with a test where P ≠ R resolves (or is refused) end to end through the cross-store flow. |
| N2 | Low | `LoadValidation` `RequiredNodeProperties` `:36-71`; `CoauthorProperties`; `NeptuneAdversarialSpec.scala:35-115, 191-193`. "`producerRunId` documented as carried but not required by the validator; the T1 baseline graph lacks it." | Open; not blocking. Decide together with D-2 (run fields). | storage-engineer (validator); test-engineer (baseline graph) | Either the validator requires `producerRunId` on elements built from core records and the T1 baseline adds it, or STORAGE.md states it is optional. |
| N3 | Low | `BulkLoad.scala` retry around `startLoad`. "The F7 contract does not cover a lost acknowledgement on `startLoad`; the loader resubmits RESUME without the first job's ID; against the real service the first job may still run." | Open; not blocking (fake runs synchronously). Proposal: port contract adds "look up active/most-recent job for this staging prefix before resubmitting"; until then STORAGE.md records it as a future-AWS-suite assumption. | storage-engineer | Port contract or documented assumption, plus a fake-level test of the lookup if implemented. |
| N4 | Low (observation) | `Writers.scala:49-50`. "`refuseExisting` checked before hash comparison: a lost-ack retry after `expiresAt` reports the caller's own write Rejected; only when `ttlSeconds` is shorter than the retry backoff." | Open; not blocking. Proposal: validate at construction that QuerySession `ttlSeconds` exceeds the retry policy's max elapsed time (configuration constraint), keeping F11 semantics. | storage-engineer | Construction-time check + test, or documented caller constraint. |
| N5 | Observation | `VectorLoader.publishedQuery` (post-top-K filter). "Vectors of an abandoned run stay forever, occupy top-K slots and block those keys for later runs." | Folded into P8-7 and P8-12 (Part 2, D-4, D-5). | human (P8-7, P8-12) | Decisions D-4 and D-5. |
| F9 | Non-blocking (R2: "OPEN, build-engineer") | `build.sbt:250` `lazy val requiredTestProjects = Seq(core, core212, hadoop, sparkAnalytics, contractTests)`. R1: "`storage` not in `requiredTestProjects`, so a storage suite finding zero tests would not fail `check`." | In progress: build-engineer order B2 (record 023). | build-engineer | `storage` in the list; `check` exit 0; code-reviewer R3 approves the delta. |
| T1-(a) | Weakness | `NeptuneAdversarialSpec:329-339`. "covers only a missing set or pointer, not an unresolvable one (STORAGE.md:914-917 says validation does not check resolution); the name overstates scope." | In progress: test-engineer T2 Part C (record 021): rename to actual scope. | test-engineer | Renamed test passes; R3 confirms. |
| T1-(b) | Weakness | `VectorStoreAdversarialSpec:371-396`. "pin storage's byte-accounting assumption (STORAGE.md:1298-1300), i.e. test the fake." | In progress: T2 Part C: make the assumption explicit. No behavior change. | test-engineer | Explicit naming/comment; R3 confirms. |
| H-1 | Outside Phase 7 | hadoop `IdentifierDeterminismSpec` C2 (record 009 §3). Failed once (S1 attempt 1), passed in isolation and in every later `check`. | Routed to hadoop-engineer; not counted for or against Phase 7. | hadoop-engineer | Owner diagnosis. |

## Part 2. Decision proposals (for human review; none approved)

### D-1. P6-4 supporting-work evidence and N1: pinned evidence lineage

- **Current** (HANDOFFS P6-4; `RunPublication.scala:345-365`): pointer
  `scholarchain-artifact://graph/coauthor-supporting-works/window=<start>-<end>` names no run;
  `resolveSupportingWorks` resolves only in the published S3 run whose `runId` equals
  `edge.provenance.runId`. The cross-store S3 stage publishes under the load run. Producer ≠ load run
  therefore loads into Neptune but cannot resolve evidence (N1).
- **Proposed**: an evidence reference that pins lineage instead of relying on run equality:
  `{producerRunId, artifactId, contentChecksum}` (pointer form, e.g.
  `…/coauthor-supporting-works/window=<s>-<e>?run=<producerRunId>&sha256=<hex>`, or a structured core
  record). The load run's S3 manifest lists every producer artifact it depends on with that triple
  (a lineage section), so the load run's `_PUBLISHED.json` gate pins exactly which producer bytes the
  run used. `resolveSupportingWorks` resolves through the lineage entry and verifies the checksum.
  Until decided: fail closed (refuse COAUTHORED_WITH whose producer run ≠ load run), which is
  N1's option 1.
- **Rationale**: evidence stays reproducible across re-loads; no copy of producer data is needed;
  a corrected Phase 6 rerun cannot silently answer an older edge (closes F4's concern without the
  P == R restriction).
- **Producer/consumer impact**: domain-engineer publishes the reference shape in core (both `core`
  and `core212`); spark-engineer emits it with each edge and publishes artifacts with checksums;
  storage consumes it; rag-engineer evidence bundles cite it.
- **Edits/tests**: core contract + tests (domain-engineer, both variants); storage manifest lineage
  section, resolver, goldens, STORAGE.md, HANDOFFS P6-4/P6-9; test with P ≠ R that resolves and one
  with a tampered checksum that is refused; test-engineer adversarial cases.
- **Local acceptance**: not affected (fixture P == R; N1 non-blocking). Blocks real Phase 6 integration.

### D-2. Run fields: separate `producerRunId` from `loadRunId` in every store

- **Current**: Neptune elements carry `runId` (= load run) and `producerRunId` (`LoadFiles.scala:330-345`);
  vector metadata carries only `runId` (= load run, `VectorLoader.scala:177`); S3 manifests and
  DynamoDB items name the storage run (`RUN#<run>`). The name `runId` means "load run" in storage but
  "producing run" in core `Provenance.runId`.
- **Proposed**: one vocabulary in all four stores: `loadRunId` (the storage run that wrote and gates
  the data) and `producerRunId` (core `provenance.runId` of the source record), both explicit;
  `producerRunId` required wherever a core record is the source (closes N2).
- **Rationale**: removes the core/storage meaning clash; makes lineage queryable; prerequisite for D-1
  and D-3.
- **Impact**: storage-only rename plus vector metadata and DynamoDB attribute additions; rag-engineer
  reads `loadRunId` for gating. No core change.
- **Edits/tests**: storage sources, all goldens, STORAGE.md, HANDOFFS; T1 baseline graph (test-engineer).
- **Local acceptance**: not required. Cheapest before any real data or index exists.

### D-3. P6-10 and P8-12 re-run policy: run-independent content identity with first-load attribution

- **Current** (HANDOFFS P6-10, P8-12): elements and vectors carry the load run, and conflict comparison
  includes it (vector `contentHash` covers metadata incl. `runId`, `VectorStore.scala:10-21`; Neptune
  loads never update, `updateSingleCardinalityProperties` FALSE). Any second run over the same IDs is
  `Rejected` even with identical content.
- **Proposed**: conflict comparison excludes run attribution. Each element or vector keeps an immutable
  `firstLoadRunId` (set at creation, never rewritten); per-run membership is recorded in RunLedger,
  ArtifactRegistry and S3 manifests. Identical content in a later run → `Unchanged`. Different content
  under the same identity stays a conflict and requires a new identity (new policy/window → new `ce1`,
  or a new vector index version) or a human-approved destructive rebuild. Neptune needs a bounded
  read-before-stage of existing IDs so load files repeat the stored `firstLoadRunId` (record 003:
  changed values on existing IDs are errors by default).
- **Rationale**: true cross-run idempotency without destructive cleanup or silent overwrite; gating on
  `firstLoadRunId` still hides elements first created by an unpublished run (keeps the F3 guarantee).
- **Impact**: storage-only; spark and rag unaffected except acceptance.
- **Edits/tests**: vector content hash, Neptune staging read-before-write, replay suite run-2 scenarios
  (identical → Unchanged, changed → Rejected), STORAGE.md, HANDOFFS.
- **Local acceptance**: not affected; needed before a second real run is loaded.
- **Alternatives in HANDOFFS**: rebuild per run (destructive, approval each time); explicit replace
  policy (destructive). Not recommended under the USD 25 ceiling and approval burden.

### D-4. P8-7 filterable `runId` (and N5)

- **Current** (HANDOFFS P8-7; `VectorMetadata.scala:59-67`): `runId` non-filterable;
  `publishedQuery` filters after top K and may return fewer than K; unpublished vectors occupy slots.
- **Proposed**: make the run attribution (`firstLoadRunId` under D-3, otherwise `runId`) FILTERABLE and
  query with `{"<run field>": {"$in": [published runs]}}` (record 003: `$in`, non-empty array of
  primitives; ≤ 100 filter constraints per query on ENHANCED). Keep the post-filter as defense in depth.
- **Rationale**: record 003 — a non-filterable key can never become filterable, so this must be fixed
  before any index exists; pre-filtering on ENHANCED returns K published matches.
- **Impact**: consumes a little of the 2 KB filterable budget (exact bytes per the storage accounting
  assumption); rag-engineer retrieval uses the filter.
- **Edits/tests**: metadata schema, non-filterable list, index-binding golden, filter tests, STORAGE.md.
- **Local acceptance**: not affected; must precede index creation (Phase 8/12).

### D-5. P8-8 vector bucket index mode

- **Current** (HANDOFFS P8-8): mode declared by the caller; tests use CLASSIC; `$startsWith` rejected
  unless ENHANCED.
- **Proposed**: create the vector bucket new, so it is ENHANCED (record 003: buckets created on or after
  2026-09-30 get ENHANCED indexes); declare ENHANCED in storage configuration; record the mode in
  reviewed Terraform (infra-engineer); keep CLASSIC handling as a refusal path.
- **Rationale**: pre-filtering makes D-4 effective; no reliance on an older bucket.
- **Impact**: infra-engineer Terraform; storage default declaration and tests.
- **Local acceptance**: not affected; Phase 12 infrastructure gate.

### D-6. D13 canonical S3 Vectors adapter contract

- **Current** (HANDOFFS "Open coordination item: D13"): Phase 7A implements ports, validation, fake and
  loader in `scholarchain.storage.vectors`; the Phase 8 branch plans overlapping validation in
  `scholarchain.storage.embedding`. Both are storage-engineer's; merge conflict and duplication risk.
- **Proposed**: Phase 7A's `scholarchain.storage.vectors` becomes the one canonical contract, published
  under a name (for example `storage-vector-adapter-v1`: index binding, key format, metadata schema and
  filterability, record-003 limits, filters, read-before-write, `publishedQuery` gate). Phase 8's
  storage work (embedding work queue, batching, unchanged-text skipping) calls it and adds no second
  validator. Merge Phase 7A first; Phase 8 rebases onto it.
- **Rationale**: the Phase 7A contract is reviewed (R2 APPROVE) and covered by 114 independent tests;
  one validator avoids divergence.
- **Impact**: Phase 8 branch drops or delegates its fake-sink validation; rag-engineer consumes the
  named contract. Requires coordination with the Phase 8 session; Phase 7 does not edit that checkout.
- **Local acceptance**: not affected; must be settled before either branch merges.
