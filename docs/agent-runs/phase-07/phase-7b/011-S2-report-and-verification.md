# Record 011: S2 storage-engineer report and orchestrator verification

Work order: record 009. Received 2026-11-13. Section 1 is the agent's report verbatim. Section 2 is the
orchestrator's verification. Local fake results only; AWS NOT RUN.

## 1. Agent report (verbatim)

```text
STATUS: COMPLETE for S2 Parts A and B. `storage/test` exits 1, but the only failures are the three already-known DynamoDbAdversarialSpec failures from S1 (owner test-engineer, order T1). There are no other failures.
OWNER: storage-engineer
WORK ORDER: S2, Phase 7B (record 009). Build variant: `storage`, Scala 3, depends on `core` only. No build or core change. D-1 to D-6 are not implemented.

FILES CREATED (S2): none besides the gate evidence in /home/namkhanh/ScholarChain-phase07-storage/modules/storage/target/phase7b/gates/S2/: fmt.log/.exit, testOnly.log/.exit, storage-test.log/.exit, s2-files.sha256, gate-logs.sha256.

FILES MODIFIED (S2), all under /home/namkhanh/ScholarChain-phase07-storage/modules/storage/:
- src/main/scala/scholarchain/storage/neptune/BulkLoad.scala
- src/main/scala/scholarchain/storage/dynamodb/RuntimeTables.scala (O-1 move only)
- src/test/scala/scholarchain/storage/neptune/NeptuneLoaderSpec.scala
- STORAGE.md
- HANDOFFS.md

s2-files.sha256 covers every file created or modified in S1 or S2: RuntimeTables.scala, BulkLoad.scala, QuerySessionRetryWindowSpec.scala, NeptuneLoaderSpec.scala, LoadValidationSpec.scala, STORAGE.md, HANDOFFS.md, UPSTREAM-VALIDATION.md. Nothing outside modules/storage/** was written. No git writes.

COMMANDS RUN (worktree root, JDK 17, one sbt process at a time):
- fmt: exit 0. It reformatted only my files.
- `storage/testOnly NeptuneLoaderSpec FourStoreReplaySpec QuerySessionRetryWindowSpec RuntimeTablesSpec StorageDocGoldenSpec NeptuneAdversarialSpec` (fully qualified names, exactly as in the order): exit 0.
- `storage/test`: exit 1, from the known-red tests only.
- One development testOnly run of NeptuneLoaderSpec and FourStoreReplaySpec: exit 0, 25 passed (log in my scratchpad).
- I did not run `check`.

TEST RESULTS:
- testOnly: 6 suites, 90 passed, 0 failed.
  - NeptuneLoaderSpec 19 (the 17 from S1, minus the 2 old N3 tests, plus 4 new)
  - NeptuneAdversarialSpec 36
  - RuntimeTablesSpec 15
  - QuerySessionRetryWindowSpec 9
  - FourStoreReplaySpec 6
  - StorageDocGoldenSpec 5
  - These counts are the `test(` counts in the source files, and they sum to the logged 90.
- storage/test: 36 suites, 361 passed, 3 failed (364 total = 362 after S1 + 2 net new).
  - The 3 failures are the DynamoDbAdversarialSpec tests "a session is absent to readers from the second its expiresAt is reached", "a session replay with other versions is a conflict", and "re-creating an expired session does not report success for a session readers cannot see".
  - All three fail with the same exception as in S1: `ttlSeconds (60 s) must be at least 61 s …`. I grep-counted it 3 out of 3 in the log.
  - Owner: test-engineer (order T1).

VALIDATION RESULTS:
- No adversarial test changed outcome. NeptuneAdversarialSpec:668 and :699 call `jobStatus` directly, and both still pass.
- No module or adversarial test other than NeptuneLoaderSpec injects `neptune.status`. I grepped modules/storage/src and tests/adversarial/storage.
- FourStoreReplaySpec is unchanged and passes. Its Neptune fault is a lost `startLoad` acknowledgement, so it still gives 0/10/0/1/0.
- StorageDocGoldenSpec passes.

=== PART A: N3 B2, loader change (category A, done) ===
Change in BulkLoad.scala:
- :507-543: a single `retrier.run` drives the job phase. It holds one `held: Option[String]` job ID.
  - If an ID is held, the attempt re-reads `jobStatus(id)` and counts it as a status re-read.
  - If no ID is held, the attempt calls `startLoad` and counts it as a submission.
  - A retryable `jobStatus` failure (:521) keeps the ID. The failure is rewrapped with its class unchanged and the message "status of job <id> unknown: …".
  - A permanent status failure, `None`, or a terminal status releases the ID.
  - `None` and a terminal `Failed` with a retryable failure lead to RESUME being resubmitted on the next attempt.
- There is no nested Retrier, so attempt count and elapsed time stay within the single policy.
- Unchanged:
  - A lost `startLoad` acknowledgement (no job ID) still resubmits RESUME. B1 stays a proposal.
  - A permanent failure, or PERMANENT_VALIDATION "unfinished at the poll bound", stops the load without resubmitting.
  - A terminal retryable `Failed` resubmits.
- No port operation, JobState or job-identity scheme was added.
- Scaladoc updated at :52-61 (port contract reason) and in the loader's step 3.
- The port contract requirement itself is not widened: an unfinished job must still be reported as PERMANENT_VALIDATION, never as `None` or a retryable failure. The reason is that when the budget runs out the load ends Failed (retryable), and a later load call would resubmit.

Report-field semantics:
- Before: `jobAttempts` = Retrier attempts, which always equalled `startLoad` calls. `counts.retried` = attempts − 1, documented as "job resubmissions".
- After:
  - `jobAttempts` = `startLoad` calls. Its meaning is unchanged, but it is now defined explicitly.
  - `counts.retried` = max(0, submissions − 1), i.e. job resubmissions. The meaning is unchanged.
  - NEW field `statusRereads: Int` (BulkLoad.scala:310) = attempts that re-read a held job ID.
  - `jobAttempts + statusRereads` = Retrier attempts ≤ maxAttempts.
- In every scenario that existed before S2, the old values are identical. The scaladoc (:296-303) and STORAGE.md:1163-1169 both say this.
- Tests that assert these fields, all in NeptuneLoaderSpec:
  - jobAttempts: :89 (lost ack, now also statusRereads == 0), :201 test (now also jobAttempts 2, statusRereads 0, retried 1), :224 (permanent failure), :264 (poll bound, now also statusRereads 0), :280, :297, :308, :324.
  - counts.retried / WriteCounts: :90, :103, :113, and the new tests.
  - The FourStoreReplaySpec report counts are unchanged.
- The case class gained a positional field. Its only constructor calls are the three in BulkLoad.scala, and each was updated. No test constructs it or pattern-matches on it.

Tests in NeptuneLoaderSpec:
- REMOVED: "N3 current behavior: a failed status read of a known job ID resubmits RESUME (fake)". It pinned the old behavior.
- REPLACED: "N3 current behavior: a job reported as None or with a retryable failure is resubmitted" became ":280 N3: a job reported absent (None) is resubmitted; a retryable status failure is re-read". It pins the new split:
  - `None` → 4 starts, 0/0/0/3/10.
  - Retryable failure → 1 start, statusCalls stub-job-1 ×4, statusRereads 3, 0/0/0/0/10.
- NEW:
  - ":297 one transient status failure, then Completed": 1 job, jobAttempts 1, statusRereads 1, 10/0/0/0/0, Loaded.
  - ":308 status failures until the budget ends": 1 job, statusRereads 3, 0/0/0/0/10, every file Failed with a retryable failure whose message contains "status of job fake-load-job-1", and the NotLoaded reason names the job.
  - ":324 a status failure, then a terminal retryable Failed job, releases the ID and resubmits": 2 jobs, jobAttempts 2, statusRereads 1, 10/0/0/1/0, Loaded.
- Terminal retryable Failed → resubmission stays covered by :96 and :201 (unchanged behavior).

Docs:
- STORAGE.md:
  - New case-table row at :1158.
  - Counts paragraph at :1163-1169.
  - Port-contract paragraph at :1176-1183.
  - "CURRENT BEHAVIOR (changed in Phase 7B, order S2)" at :1191-1202.
  - The AWS VERIFICATION REQUIREMENT paragraph is kept, and it now names the cases it applies to.
  - The statement that fake results are not evidence of Neptune behavior is kept.
- HANDOFFS "Phase 7B notes": the N3 bullet is updated.
- UPSTREAM-VALIDATION.md has no N3 content, so it is unchanged.

Category changes in the N3 documentation:
- Re-reading a known job ID after a status-read failure moved from "proposal / B-or-A" in S1 to implemented (A).
- B1 is unchanged: a lookup after a lost `startLoad` acknowledgement remains a port-contract proposal.
- C is unchanged: Neptune's behavior with a concurrent RESUME is AWS-only and NOT RUN. Its scope is now stated as resubmission cases (1) and (2), plus a later load call after case (3) ends Failed.
- Idempotency evidence from the fake: after a transient status failure, one job loads all 31 elements with no second submission.

=== PART B: O-1 (done, no behavior change) ===
In RuntimeTables.scala, `object QuerySessionStore` now sits at :336-374, after `QuerySessionStore`'s class. The "// ---- EvidenceBundle" header and its scaladoc (:376-381) now come directly before `final class EvidenceBundleStore` (:382). This is a pure move of text: RuntimeTablesSpec and QuerySessionRetryWindowSpec pass unchanged.

ASSUMPTIONS:
- A retryable `jobStatus` failure leaves the job's state unknown but means the job ID is valid, so re-reading it is safe within the existing contract.
- The fake runs each job synchronously, so "budget ends" leaves data loaded even though the report says Failed. A fresh RESUME would skip those files.

RISKS:
- Against real Neptune, a load that ends Failed after the status budget runs out, followed by a later load call, can still resubmit while the first job runs. This is the AWS item C.
- `storage/test` and `check` stay red until test-engineer's order T1.

MANUAL ACTION REQUIRED: none from me. The orchestrator routes T1, then runs `check` once.
BLOCKED-ON OWNER: test-engineer, only for the 3 known DynamoDbAdversarialSpec tests (S1 collateral).
BLOCKED-ON EVIDENCE: modules/storage/target/phase7b/gates/S2/storage-test.log (FAILED lines); storage-test.exit = 1.
NEXT GATE: T1 → `storage/test` → `sbt check` (orchestrator) → code-reviewer review of the S1 and S2 delta.
```

## 2. Orchestrator verification

| Check | Observed |
|---|---|
| Gate exits | `fmt.exit` 0, `testOnly.exit` 0, `storage-test.exit` 1 |
| `testOnly.log` | `Total number of tests run: 90`; `succeeded 90, failed 0` |
| `storage-test.log` | `Total number of tests run: 364`; `succeeded 361, failed 3`; the three `*** FAILED ***` lines are the same three `DynamoDbAdversarialSpec` tests as in S1 |
| `sha256sum -c s2-files.sha256` | 8/8 OK |
| `git status` | changes only under `modules/storage/**` plus this record directory; nothing staged |
| `BulkLoad.scala` diff | One `retrier.run`. A held job ID is re-read on a retryable `jobStatus` failure and released on a permanent failure, on `None`, or on a terminal status. `submissions` and `rereads` are counted separately, and `retried = max(0, submissions − 1)`. A new positional field, `statusRereads`, is added to `NeptuneLoadReport`, and its three constructor calls are updated. Matches the report. |

N3 classification after S2:
- A (implemented): no duplicate resubmission while a known job ID can still be checked.
- B: the B1 lookup after a lost `startLoad` acknowledgement.
- C (AWS-only, NOT RUN): Neptune's behavior with a RESUME submitted while an earlier job for the same
  source runs.
