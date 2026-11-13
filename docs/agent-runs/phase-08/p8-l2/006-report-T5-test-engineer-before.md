# Record 006: report P8-T5 (test-engineer), "before" run, with orchestrator verification

Report received 2026-11-13 from `test-engineer` (STATUS: COMPLETE). Condensed by the orchestrator;
numbers and names are copied from the report and re-checked where marked **verified**.

## Files

| File | SHA-256 (verified) |
|---|---|
| created `tests/adversarial/embedding/.../P8l2Support.scala` | `0a3ff951061b9df77a6fea8d4d1c7b938a954dafb052f46e607b76275c8e448b` |
| created `.../Pb1MetadataUpdateSpec.scala` | `11557d6a81a4cf7e771c357686de53123243930254bfc769e98d6dd7049e26b8` |
| created `.../Pb2FailureIsolationSpec.scala` | `a10ae9d6e79dec73baf04e9538a935334661e5dd9b533fa43f024ab250785b55` |
| created `.../SwitchPrecheckSpec.scala` | `14b015b68ca1c9a55651024493b42e654414404011cac09fae8b85c6f5341d82` |
| modified `.../RetryBoundsSpec.scala` | before `40603f11...5aa5756`, after `0a72297a0d0be772e0a5b940b44ca4501dc1ddb0497f87c95e1b046568ca443b` (+40/-6) |
| log `gates/T5-before/adversarial.log` (copied from `target/p8l2-gates/T5-before/`) | `fcec605f2a1205f4897ae1231edd41f02641ad0affe14949ed87124d66d7145d` |

`git status` after the run (verified): only the four new suites, `RetryBoundsSpec.scala` and this
record directory changed; no production file.

## Before run (`rag/testOnly scholarchain.adversarial.embedding.*`, JDK 17, exit 1)

**Verified** from the log: `Total number of tests run: 201`; `Tests: succeeded 178, failed 23`.
20 suites, 0 aborted. Failures by suite: Pb1MetadataUpdateSpec 10/14, Pb2FailureIsolationSpec 5/8,
SwitchPrecheckSpec 7/10, RetryBoundsSpec 1/11 (the updated claim). All 167 unchanged pre-existing
tests passed. 11 new tests pass on L1 (some only because L1 writes nothing in that case: PB1 step 3
and "vector file never rewritten"; others are regression guards: PB2 step 4, budget and transient,
switch step 1, step 5, no over-blocking).

Representative first failure lines (from the report): PB1 step 2 "overall.alreadyCurrent: expected
Some(1), got Some(2)"; PB1 query "expected ...-pointer-new, got ...-pointer-old"; PB2 step 1
"provider calls: expected 4, got 1"; PB2 step 3 "provider calls: expected 0, got 1"; switch step 2
"provider calls: expected 0, got 1"; switch step 2 queue "expected Vector(), got Vector(adv-p8l2-sw-r3,
adv-p8l2-sw-r1)"; switch step 3 "an fpB generation directory exists".

## Changed existing assertions (RetryBoundsSpec only)

"a permanent failure has exactly 1 attempt" became "a permanent failure of a 2-unit batch is isolated
per unit (3 calls, 4 texts, 2 attempts each)": `attempts == 1` -> `== 2`; `p.sent.size == 2` -> `== 4`;
added `p.calls == 3`, `batchSizes == Vector(2,1,1)`, `embeddingCalls == 4`, queue attempts 2. Kept:
not successful, 2 permanent `provider-permanent` rejections, all `FAILED_PERMANENT`, 0 vectors. New
test: a single-unit permanent failure has exactly 1 attempt.

## Risks raised and orchestrator action

1. `Provenance.runId` ambiguity: the fixture sets it to the ingestion run ID. **Action:** clarification
   added to record 003 item 1 before P8-S9 started (exclude both run ID fields; Runs B/D must stay
   already current). Covered by `FixtureRunsSpec` and the Runs A-D replay.
2. Event names `metadata-updated` and `switch-blocked-before-embedding` come from the work orders, not
   record 001 section 4. Accepted as work-order requirements.
3. The "no queue item and no document" switch test reads record 001 section 3.3 strictly; that reading
   is the intended one.
4. `readVector` (raw file) is not checked against effective metadata; effective metadata is checked
   through queries.
5. PB2 interrupt/resume test checks `attempts <= maxAttempts`, not exact attempts per unit.
