# Record 019: R2 code-reviewer report (stored by the orchestrator)

Reviewer: code-reviewer (same instance as R1; read-only, no Bash). Work order: record 018.

**VERDICT: APPROVE** (local Phase 7A acceptance; LOCAL FIXTURE RESULTS only; AWS RESULTS: NOT RUN)

## R1 findings re-verified

| Finding | Status | Reviewer evidence |
|---|---|---|
| F1 provenance | RESOLVED | `LoadFiles.scala:390-416` `policyProblems` wired at `:457`; load run `runId` (`:376-381, 487, 540, 609`), `producerRunId` (`:383-384, 608`); `LoadValidation.scala:193-211` vs `LoadIdentity` (passed at `BulkLoad.scala:380`); `LoadProvenanceSpec.scala:98-216` |
| F2 unresolved | RESOLVED | `UnresolvedMentions` `GraphCounts.scala:49-59` used at `GraphCounts.scala:197`, `LoadValidation.scala:318`; non-core outcome rejected `:214-219`; tests `LoadProvenanceSpec.scala:229-264`; STORAGE.md 133, 862; HANDOFFS P6-2, P6-5 |
| F3 visibility | RESOLVED | templates return `runId`/`edgeRunIds` (`QueryTemplates.scala:48-147`); `PublishedRuns.isPublished` (`CrossStore.scala:96-106`); `VectorLoader.publishedQuery` fails closed (`:434-467`); STORAGE.md:1522-1541 per-reader table; HANDOFFS P8-7 |
| F4 run tie | RESOLVED | `RunPublication.scala:351-361`; HANDOFFS P6-4 (see N1) |
| F5 replay tautology | RESOLVED | `FourStoreReplaySpec.scala:79-120, 131-136, 75-77, 600, 636-637`; STORAGE.md:1555-1563; 188 rows, 0 mismatches |
| F6 rowCount | RESOLVED | `BulkLoad.scala:360-366`; `LoadProvenanceSpec.scala:316-353`; T1 `NeptuneAdversarialSpec:599` |
| F7 job status | RESOLVED by port contract | `BulkLoad.scala:52-61` (see N3) |
| F8 vector re-run | RESOLVED (documented) | HANDOFFS P8-12 |
| F9 requiredTestProjects | OPEN, build-engineer, non-blocking | `build.sbt:250` unchanged |
| F10 text location | RESOLVED | STORAGE.md:1375-1376 |
| F11 expired session | RESOLVED | `RuntimeTables.scala:255-268`, `Writers.scala:30-62`; STORAGE.md:377, 630-637; T1 `DynamoDbAdversarialSpec:503-514` passes |
| F12 EntityLinkCache run | UNCHANGED, accepted | STORAGE.md:1529 |

## New findings (none blocking local acceptance)

- **N1 (Medium, storage-engineer; settled by the P6-4 human decision).** F1 allows producer run ≠ load
  run (`LoadFiles.scala:333-341`; STORAGE.md:865-870), but F4 resolves edge evidence only in an S3 run
  equal to the producer run (`RunPublication.scala:356-361`), while the cross-store S3 stage publishes
  under the load run. A load like `LoadProvenanceSpec.scala:190-216` (run2 load, run1 edges) succeeds in
  Neptune, yet `resolveSupportingWorks(<S3 run R>, edge)` is refused. Not triggered by the fixture
  (P == R); real once Phase 6 is integrated. Fix: refuse COAUTHORED_WITH with producer run ≠ load run
  until P6-4 is decided, or document that evidence resolves in the producer's separately published run,
  outside this run's `_PUBLISHED.json` gate. Close before Phase 6 integration.
- **N2 (Low, storage-engineer; test-engineer follow-up).** `producerRunId` documented as carried but not
  required by the validator (`LoadValidation` `RequiredNodeProperties` `:36-71`; `CoauthorProperties`);
  the T1 baseline graph lacks it (`NeptuneAdversarialSpec.scala:35-115, 191-193`).
- **N3 (Low, storage-engineer).** The F7 contract does not cover a lost acknowledgement on `startLoad`;
  the loader resubmits RESUME without the first job's ID; against the real service the first job may still
  run. Document for the future AWS suite or look up active jobs first.
- **N4 (Low, observation).** `refuseExisting` checked before hash comparison (`Writers.scala:49-50`): a
  lost-ack retry after `expiresAt` reports the caller's own write Rejected; only when `ttlSeconds` is
  shorter than the retry backoff. Document as a caller constraint.
- **N5 (Observation; human decisions P8-7, P8-12).** `publishedQuery` filters after top K; vectors of an
  abandoned run stay forever, occupy top-K slots and block those keys for later runs.

## T1 suites (7 files, 114 tests, all passing after repair)

Strengths: expectations tied to STORAGE.md or record 003; independent inputs via core StableIds; manual
clock and recording sleeper; mutation tests require the reason to name the targeted element, with a
valid-baseline control; exhaustive cross-store crash sweep. Weaknesses (non-blocking, test-engineer):
(a) "a dangling evidence pointer is refused" (`NeptuneAdversarialSpec:329-339`) covers only a missing set
or pointer, not an unresolvable one (STORAGE.md:914-917 says validation does not check resolution); the
name overstates scope. (b) Metadata boundary tests (`VectorStoreAdversarialSpec:371-396`) pin storage's
byte-accounting assumption (STORAGE.md:1298-1300), i.e. test the fake. (c) The F11 test's expectation is
now stated in STORAGE.md:377. No test asserts behavior STORAGE.md contradicts; N2 is the only unstated one.

## Overclaim check

Fixture, real integration and AWS are separated throughout (HANDOFFS:3-5; STORAGE.md:5-8, 1563, 1604-1606);
F3 overclaim removed; proposals marked PROPOSAL; open human decisions listed (D13, P6-4, P6-10, P8-7,
P8-8, P8-12); no numeric service limit outside record 003.

## Reviewer contract

COMMANDS RUN none. TEST RESULTS not run by the reviewer (read `gates/SR1`: storage/test 339/339, replay
6/6, all exits 0). Did not recompute hashes; approval depends on the orchestrator's statement that the
T1 files are byte-identical to `gates/T1/t1-files.sha256`. BLOCKED-ON OWNER: none for local acceptance.
Follow-ups: storage-engineer N1-N4; build-engineer F9; test-engineer T1 (a) and N2. NEXT GATE: human
acceptance of the Phase 7A local preparation slice; no commit or push before it.

## Orchestrator verification after R2

From the worktree root: `sha256sum -c gates/SR1/storage-files.sha256` → 101/101 OK, and the hashed path
set equals the current `modules/storage/{STORAGE.md,HANDOFFS.md,src/**}` file set;
`sha256sum -c gates/T1/t1-files.sha256` → 7/7 OK. The reviewed bytes are the current bytes.
