# Record 014: R1 code-reviewer report (stored by the orchestrator)

Reviewer: code-reviewer (read-only; Read, Grep, Glob). Work order: record 013. Received 2026-11-13.
The reviewer did not see T1 results; the verdict does not cover `tests/adversarial/storage/**`.

**VERDICT: REQUEST_CHANGES**

Reviewer summary: key design correct with core `ce1`/`ge1`/`sev1`/`dss1`/`chk1`/`evb1`; fakes
faithful to record 003; cloud disabled by default; ownership clean. Three Medium findings block local
Phase 7A acceptance, all owned by storage-engineer, all fixable inside `modules/storage/**`, no core change.

## Blocking (Medium, storage-engineer)

**F1. Provenance mismatch undetected in a Neptune load.** `neptune/LoadFiles.scala:368-373, 410-411,
429, 466, 523` take `policyVersion`/`runId` from `input.policyRevision`/`input.runId` (and mint
`graphEdgeId` with it), while COAUTHORED_WITH (`LoadFiles.scala:563-564`) takes `e.policyVersion` and
`e.provenance.runId`; nothing compares them (none in `LoadValidation.scala` or `GraphCounts.scala`);
authorship `provenance.policyVersion` is ignored for AUTHORED/RESOLVES_TO but used by EntityLinkCache
(`dynamodb/RuntimeTables.scala:71`). Scenario: edge or authorships under `er-policy-v2` in a load whose
`policyRevision` is `er-policy-v1` validate and load; the manifest claims v1; IDs minted under the wrong
policy; mixed run IDs (`NeptuneLoaderSpec.scala:121-131` already builds a mixed-run load that would load
on an empty graph). Required: reject policy mismatch against every record; reject run mismatch or carry
producer run and load run as two explicit fields; feature test.

**F2. "Unresolved mentions" has two meanings.** `common/GraphCounts.scala:173-177` counts
`researcherId.isEmpty` (UNRESOLVED, REJECTED, CONFLICT); `neptune/LoadValidation.scala:258-262` counts
`resolution == "UNRESOLVED"`; both run on every load (`LoadFiles.scala:413`, `BulkLoad.scala:358`).
Core allows CONFLICT/REJECTED with no researcher (`SourceRecords.scala:593-596`). Scenario: one
UNRESOLVED + one CONFLICT → no supplied count satisfies both checks; real output with such mentions can
never load (fails closed). Required: define the count in `SuppliedGraphCounts`, `STORAGE.md`, HANDOFFS
P6-5 (possibly per outcome); make both checks agree; add a CONFLICT/REJECTED fixture or test.

**F3. Cross-store rule overstates consumer visibility.** `STORAGE.md:1450-1451, 1461-1462` claim
consumers see a run only through `_PUBLISHED.json` and partial success is "never visible", but
`neptune/QueryTemplates.scala:55-141` have no run filter (`collaborators-in-window` does not return
`runId`), `vectors/VectorLoader.scala:399-432` checks no pointer, and `runId` is non-filterable
(`vectors/VectorMetadata.scala:59-67`; record 003: cannot later become filterable). Scenario: replay B1
(`FourStoreReplaySpec.scala:487-502`) — queries return the unpublished run's edges and vectors.
Required: at minimum narrow the claim (pointer gates S3 readers and registration; Neptune and vector
data visible once loaded; runtime must gate by `runId` + pointer); preferably return `runId` from
templates and gate vector results by pointer; raise filterable `runId` under P8-7 before index creation.

## Non-blocking

- **F4 (Low, storage-engineer; P6-4 with spark-engineer, domain-engineer).** `s3/RunPublication.scala:348-388`
  `resolveSupportingWorks` does not tie the edge to the run; pointer has no run; `edge.provenance.runId`
  not compared with `run.manifest.runId`. A corrected R2 set of equal size can silently answer an R1 edge.
- **F5 (Low, storage-engineer).** Replay suite partly tautological: "outcome" expected = actual
  (`FourStoreReplaySpec.scala:73, 91`; 24 of 208 rows); hash and key-set expectations come from the code
  under test (`:149-164, 219-223, 298-313, 355-357`) — they prove idempotency, not correctness; report
  test depends on test order (`:569-584`); determinism check compares an object with its own copy
  (`:595`); `STORAGE.md:1476` should say content expectations come from the code.
- **F6 (Low, storage-engineer).** `neptune/BulkLoad.scala:349-350` manifest `rowCount` = LF count − 1;
  a quoted field with LF (allowed by `OpenCypherCsv.scala:21-25`) inflates counts. Use parsed rows.
- **F7 (Low, storage-engineer).** `BulkLoad.scala:32-35` `JobState` has no in-progress state; status read
  once (`:462-473`); a real async loader needs polling or resubmits RESUME jobs. State the port contract or poll.
- **F8 (Observation, human via HANDOFFS).** Vector `contentHash` includes `runId`
  (`VectorLoader.scala:177`, `VectorStore.scala:14-21`): a later run with identical text and embedding
  conflicts. Add a P8 row matching P6-10.
- **F9 (Observation, build-engineer, not a 7A blocker).** `storage` not in `requiredTestProjects`
  (`build.sbt:250`), so a storage suite finding zero tests would not fail `check`. B1 wiring matches its diff.
- **F10 (Observation).** `STORAGE.md:1316` text location `semantic-context/semantic-text/…` vs golden
  `zone-semantic-context/…` (caller zone prefix).
- **F11 (Observation).** `QuerySessionStore.create` after expiry, before TTL deletion → Unchanged, while
  `get` → None and `markAnswered` rejects (`RuntimeTables.scala:249-284`).
- **F12 (Observation).** EntityLinkCache identity excludes `runId`; documented; acceptable if intended.

## Verified acceptable (reviewer)

Ownership and scope (only `build.sbt` B1 diff and `modules/storage/**`; packages common, s3, dynamodb,
neptune, vectors, replay; `embedding` only in the negative test). Cloud disabled (no SDK, endpoint, ARN,
Region, credential or resource literal; only injectable `Clock.system`/`Sleeper.thread`). Core reuse
(no competing identity; COAUTHORED_WITH `ce1`; others `ge1` with `sev1`; `chunkId` in vector metadata).
DynamoDB PK/SK match STORAGE.md; policy in EntityLinkCache key. TTL only on QuerySession. Failure
handling (bounded retry, permanent not retried, lost ack resolved by readback, batch without per-item
conditions, 25 bound, duplicate rejection, UnprocessedItems driven under bound; S3 create-only 412 and
pointer last pinned by checksum; Neptune RESUME no-update; vectors read-before-write with model pin).
No numeric service limit outside record 003. HANDOFFS P6-1..P6-10, P8-1..P8-11 complete (P8-11 rerun
"none": nothing tested yet); D13 OPEN.

Reviewer contract: COMMANDS RUN none (no Bash). Did not recompute `storage-files.sha256`. NEXT GATE:
storage-engineer repair → `storage/test`, replay suite, `check` → T1 rerun → resubmission to code-reviewer.

## Orchestrator spot-check

F1 (`LoadFiles.scala:368-373` vs `:563-564`), F2 (`GraphCounts.scala:173-177` vs
`LoadValidation.scala:258-262`) and F3 (`STORAGE.md:1450-1451, 1461-1462`) were read and match the
reviewer's description.
