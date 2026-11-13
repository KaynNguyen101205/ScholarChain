# Record 008: S1 storage-engineer report and orchestrator verification

Work order: record 004. Received 2026-11-13. Section 1 is the agent's report verbatim. Section 2 is the
orchestrator's own verification. Synthetic, local fixture results only; AWS NOT RUN.

## 1. Agent report (verbatim)

```text
STATUS: BLOCKED-ON. Parts A to D are done. `storage/test` exits 1, and the only cause is the 3 adversarial tests that order S1 predicted would break (Part A.4). Those tests belong to test-engineer.
OWNER: storage-engineer
WORK ORDER: S1, Phase 7B (record 004). Variant: `storage`, Scala 3, depends on `core` only. No core212 or build change.

FILES CREATED:
- /home/namkhanh/ScholarChain-phase07-storage/modules/storage/src/test/scala/scholarchain/storage/dynamodb/QuerySessionRetryWindowSpec.scala
- /home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md
- Gate evidence in /home/namkhanh/ScholarChain-phase07-storage/modules/storage/target/phase7b/gates/S1/: fmt.log/.exit, testOnly.log/.exit, storage-test.log/.exit, s1-files.sha256, gate-logs.sha256

FILES MODIFIED (all under /home/namkhanh/ScholarChain-phase07-storage/modules/storage/):
- src/main/scala/scholarchain/storage/dynamodb/RuntimeTables.scala
- src/test/scala/scholarchain/storage/neptune/NeptuneLoaderSpec.scala
- src/test/scala/scholarchain/storage/neptune/LoadValidationSpec.scala
- STORAGE.md
- HANDOFFS.md
Nothing outside modules/storage/** was touched. No git add, commit or stash.

COMMANDS RUN (worktree root, JDK 17, one sbt process at a time):
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt`: exit 0
- `sbt ... "storage/testOnly scholarchain.storage.dynamodb.QuerySessionRetryWindowSpec scholarchain.storage.dynamodb.RuntimeTablesSpec scholarchain.storage.neptune.NeptuneLoaderSpec scholarchain.storage.neptune.LoadValidationSpec scholarchain.storage.docs.StorageDocGoldenSpec"`: exit 0
- `sbt ... storage/test`: exit 1
- Before the gate, one development fmt and one focused testOnly run (both exit 0; logs in my scratchpad).
- `sbt check` was not run, as ordered.

TEST RESULTS:
- testOnly: 5 suites, 65 passed, 0 failed. Per suite: LoadValidationSpec 19 (18 old + 1 new), StorageDocGoldenSpec 5, QuerySessionRetryWindowSpec 9 (new), RuntimeTablesSpec 15, NeptuneLoaderSpec 17 (12 old + 5 new).
- storage/test: 36 suites, 359 passed, 3 failed. 362 total = the accepted 347 + 15 new.
- Failing tests, all in scholarchain.adversarial.storage.DynamoDbAdversarialSpec (owner test-engineer), all at `QuerySessionStore.<init>(RuntimeTables.scala:233)`:
  1. "a session is absent to readers from the second its expiresAt is reached" (~:480)
  2. "a session replay with other versions is a conflict" (~:495)
  3. "re-creating an expired session does not report success for a session readers cannot see" (~:508)
- Exception text (same for all three): `java.lang.IllegalArgumentException: requirement failed: ttlSeconds (60 s) must be at least 61 s for this retry policy: with maxAttempts 4 a retry may start up to maxElapsedMillis (60000 ms) after the first attempt, and expiresAt is rounded down to whole seconds (up to 999 ms), so ttlSeconds * 1000 must be >= maxElapsedMillis + 1000 ms, or a lost-acknowledgement retry could find its own session expired`
- Smallest fix for test-engineer: build those three Envs as `new Env(maxElapsed = 59000L)`. The minimum TTL for that is exactly 60 s, so every clock advance and assertion stays the same, and none of the three tests retries. The alternative is TTL 61 with every advance shifted by 1000 ms. I did not edit them and did not loosen the check.
- Other constructions I checked all pass: DynamoDbAdversarialSpec:387 and ContentOracleAdversarialSpec:256 and :330 (3600 s against 60 s), and RuntimeTablesSpec (3600 s against 10 s).

VALIDATION RESULTS:
- fmt reformatted only my files.
- StorageDocGoldenSpec passes, so the STORAGE.md goldens are unchanged. It scans only STORAGE.md, so UPSTREAM-VALIDATION.md has no golden marker blocks and no inline excerpts. It points to the golden files instead.
- sha256 of every created or modified file is in s1-files.sha256.

=== PART A, N4: classification A (done), plus a residual that is classified C ===
Evidence: `RuntimeTables.scala:223-235` (constructor), `:342-381` (`object QuerySessionStore`: `minimumTtlSeconds`, `ttlProblem`), STORAGE.md:638-680.

Inequality implemented (applies when maxAttempts >= 2; minimum is 1 when maxAttempts == 1):
`1000 * ttlSeconds >= maxElapsedMillis + 1000`, so `minimumTtlSeconds = m/1000 + 1 + (m % 1000 != 0 ? 1 : 0)`, which is ceil((m+1000)/1000) without overflow.

Derivation:
- `t0` is read once before the retry loop, and `expiresAt = floorDiv(t0,1000) + ttl`.
- A session counts as expired from `1000*expiresAt`, which can be as early as `t0 - 999 + 1000*ttl`.
- The Retrier starts no attempt later than `t0 + maxElapsedMillis`, because it checks `elapsed + delay > maxElapsedMillis` before each sleep.
- A self-write re-read can only happen in attempt 2 or later.
- The condition is therefore `t0 + maxElapsed < t0 - 999 + 1000*ttl`.

Backoff sum: I confirm the orchestrator's analysis. The sum of backoffBefore(2..n) only says when the last attempt starts at the earliest. It is not an upper bound, because operation time adds to elapsed time and there is no per-attempt timeout. Only the deadline bounds attempt start times, so I did not use it.

Worked example, policy (4, 60000, 100, 1000):
- The minimum is 61 s.
- At 60 s with t0 = …999 ms, expiry is at t0+59001 ms, which is before the latest start at t0+60000, so 60 s is refused.
- At 61 s, expiry is at t0+60001.
- For maxElapsedMillis 60001 the minimum is 62 s.

The check uses `require`, like the existing `ttlSeconds > 0` check, and the message names both values with their units. The TTL policy and the retention of the other four tables are unchanged.

Boundary values tested (QuerySessionRetryWindowSpec):
- 60000 ms: 61 accepted, 60 refused.
- 60001 ms: 62 accepted, 61 refused.
- 59999 ms gives 61; 10000 ms gives 11; (2, 0) gives 1; Long.MaxValue gives no overflow.
- maxAttempts 1 and `noRetry` accept a TTL of 1. With maxAttempts 1, a lost ack ends Failed(UNKNOWN_OUTCOME) and the session is never re-read.
- An exhaustive pass over all 1000 ms offsets: the minimum TTL keeps the session visible at t0+maxElapsed at every offset, and minimum−1 fails at offset 999.
- End to end, ManualClock only:
  - TTL 61, start time ending in 999 ms, the first put persists, takes 59900 ms and loses its ack. The retry starts at exactly t0+60000 and resolves Unchanged (sleeps [100], 2 attempts, 1 item stored).
  - If the first put takes 59901 ms, no retry happens and the result is Failed.

Residual (classified C, stated as an adapter-wiring requirement in STORAGE.md:673-680, not solved): the margin is `1000*ttl - 1000 - maxElapsed` ms, which is 0 at the minimum TTL. It must cover three things, none bounded by RetryPolicy:
- (a) the gap between `t0` and the first attempt;
- (b) oversleep by the production Sleeper;
- (c) how long the final attempt's putItem and getItem take.

The wiring therefore needs per-call timeouts, and the store and its Retrier must share one clock (the Retrier does not expose its clock, so the constructor cannot check this). A test pins the residual: a final put that takes 1 ms past a 0 ms margin ends Rejected "has expired". `markAnswered` is not affected, because isDone is checked before expiry.

=== PART B, N3 ===
Coverage table (NeptuneLoaderSpec unless noted):

| Outcome | Test | New or existing |
|---|---|---|
| Succeeded job | "a clean load…" (:35); "an identical repeat…" (:49) | existing |
| Succeeded job with lost startLoad ack, RESUME skips all files | "a lost acknowledgement of a persisted load…" (:84); FourStoreReplaySpec lost-ack column | existing |
| Interrupted job then recovery | :61 | existing |
| Transient failed job, resubmission loads only the rest | :96 | existing |
| Transient failed job, no file double-applied (loaded sets disjoint, union = 10 files, skipped = first job's loaded set, inserted 6+… = 31, identical 0) | "N3 transient job failure: the RESUME resubmission applies no file twice" (:201) | NEW |
| Permanent failed job, no resubmission (jobAttempts 1, jobHistory 1, counts 6/0/4/0/0) | "N3 permanent job failure…" (:223) | NEW (the conflict test at :117 did not assert this) |
| Unfinished at poll bound: stub jobStatus returns PERMANENT_VALIDATION naming the job | "N3 job unfinished at the adapter's poll bound…" (:263): starts == 1, statusCalls [stub-job-1], 0/0/10/0/0, 11 staged, graph empty | NEW |
| None status or retryable status failure causes resubmission | "N3 current behavior: … None or … retryable failure is resubmitted" (:279): 4 starts, 0/0/0/3/10 | NEW, pins why the contract forbids both |
| Failed status read of a KNOWN job ID resubmits RESUME | "N3 current behavior: a failed status read of a known job ID resubmits RESUME (fake)" (:293): 2 jobs, 0/10/0/1/0 | NEW, pins current behavior |

No port operation, no in-progress JobState and no job-identity scheme were added. Docs: STORAGE.md:1177-1194 and HANDOFFS "Phase 7B notes" state the current behavior, the AWS verification requirement, and that a fake's result is not evidence.

Classification:
- A (done): the tests above and the docs.
- B (needs a port-contract decision): looking up an existing job after a lost startLoad ack.
- B-or-A candidate, new observation: when the job ID is known and jobStatus fails retryably, the loader resubmits instead of re-reading that ID. Fixing this changes only the loader, inside the existing port. I did not implement it because S1 limited Part B to tests and docs.
- C (AWS only): what Neptune does with a resubmitted RESUME while the first job runs.

Proposed wording, B1 (port contract, NOT implemented): "NeptuneLoaderPort gains `latestJob(source: ObjectRef): Either[StoreFailure, Option[LoadJobStatus]]`, returning the most recent job the service holds for exactly this source prefix, in a terminal state, under the same polling rule as `jobStatus` (unfinished at the adapter's poll bound = PERMANENT_VALIDATION naming the job ID). After a lost `startLoad` acknowledgement, NeptuneGraphLoader calls it before resubmitting and resubmits RESUME only when it returns None or a terminal Failed with a retryable failure. Job identity remains the service's job ID; storage adds no job-identity scheme. Adoption requires documentation and the AWS suite to show that the service can list load jobs and attribute each to its source; record 003 does not document such an operation."

Proposed wording, B2 (loader only, existing port): "When `startLoad` returned a job ID and `jobStatus(jobId)` fails retryably, NeptuneGraphLoader retries `jobStatus(jobId)` under the retry policy and resubmits RESUME only if that job is terminal Failed with a retryable failure or reported absent."

AWS requirement (C), quoted from STORAGE.md: "a separately approved, bounded AWS suite must show what Neptune does when a RESUME job is submitted for the same source while an earlier job for that source is still running: whether it is refused, queued or run concurrently; whether any file is loaded twice or concurrently; and whether the final graph and the loader's record of loaded files equal those of a single job."

=== PART C, N2 ===
- A (done): STORAGE.md:922-928 now says `producerRunId` is OPTIONAL for the validator today. The builder always emits it on Researcher, Work, AuthorMention, AUTHORED, RESOLVES_TO and COAUTHORED_WITH. It is in none of `RequiredNodeProperties`, `CoauthorProperties` or `RequiredRelationshipProperties`. When present it must parse as a core run ID. Whether it becomes required is pending D-2. The validation list at :968 notes that a missing value is accepted.
- The builder's emission was already pinned by LoadProvenanceSpec:190, so I added no duplicate test. New test LoadValidationSpec:260 "N2 current behavior: files without producerRunId pass validation (requirement pending D-2)" strips it from every file, confirms validation returns empty with a LoadIdentity, and checks that none of the three required lists contains it.
- B (remaining): decision D-2. Wording already in record 026: "`producerRunId` required wherever a core record is the source (closes N2)". If D-2 is adopted, test-engineer must add it to the T1 baseline graph (NeptuneAdversarialSpec:35-115, which has no producerRunId).

=== PART D ===
/home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md contains:
- input types and entry points with file:line and revision strings (graph §2.1, vectors §3.1);
- the valid synthetic fixture and goldens, with the tests that check them and the expected acceptance;
- malformed cases: 21 graph and 11 vector rows, each with module and adversarial test file:line, the reason text taken from the test assertions, the expected outcome, and a READY NOW / NEEDS ACCEPTED PHASE 6/8 CONTRACT column;
- the exact sbt commands that exist today;
- missing upstream fields, citing P6-x and P8-x rows and D-1..D-6 as PENDING;
- producer owner and revision: "an accepted, committed producer revision; none exists yet", with the orchestrator's facts about the uncommitted Phase 6 and P8-L1 work. I did not read those checkouts.

It adds no resource file, schema code or CLI, and calls nothing a published contract. It says plainly that no intake path exists for a producer file: a real sample needs an accepted export contract and a module test.

Idempotency evidence and load counts:
- QuerySession lost ack under an accepted TTL ends Unchanged, with 1 stored item.
- Neptune clean load 10/0/0/0/0 with 31 elements. A RESUME after a transient failure applies no file twice (inserted total 31, identical 0). Lost ack or status failure gives 0/10/0/1/0.

ASSUMPTIONS:
- The latest attempt start of t0+maxElapsed assumes the Sleeper sleeps exactly the requested delay and that the store and Retrier share one clock. Both are stated as wiring requirements.
- The line numbers cited are from the formatted S1 tree.

RISKS:
- `storage/test` and `check` stay red until test-engineer updates the three adversarial tests.
- Production TTL safety still depends on per-call timeouts, which no adapter has yet.
- The N3 resubmission behavior has not been verified against AWS.

MANUAL ACTION REQUIRED: the orchestrator must route the three DynamoDbAdversarialSpec tests to test-engineer, and decide on the N3 B1/B2 proposals and on D-2.
BLOCKED-ON OWNER: test-engineer (the 3 DynamoDbAdversarialSpec tests only).
BLOCKED-ON EVIDENCE: modules/storage/target/phase7b/gates/S1/storage-test.log lines 124-153; storage-test.exit = 1.
NEXT GATE: test-engineer updates the adversarial tests, then `storage/test` is rerun, then the orchestrator runs `sbt check` once, then code-reviewer reviews (R1, record 005).
```

## 2. Orchestrator verification

| Check | Observed |
|---|---|
| Gate exits | `fmt.exit` 0, `testOnly.exit` 0, `storage-test.exit` 1 |
| `testOnly.log` | `Total number of tests run: 65`; `Tests: succeeded 65, failed 0` |
| `storage-test.log` | `Total number of tests run: 362`; `Tests: succeeded 359, failed 3`; the three `*** FAILED ***` lines are exactly the three named `DynamoDbAdversarialSpec` tests |
| `sha256sum -c s1-files.sha256` | 7/7 OK |
| `git status` | changes only under `modules/storage/**` plus this record directory; no staged paths |
| N4 arithmetic | `1000·ttl ≥ m + 1000` is equivalent to the strict `t0 + m < t0 − 999 + 1000·ttl`; `m/1000 + 1 + [m mod 1000 ≠ 0]` = `ceil((m+1000)/1000)` for `m ≥ 0`. Correct. |
| `DynamoDbAdversarialSpec` `Env` | has a `maxElapsed` parameter (`:17`), so S1's suggested test fix `new Env(maxElapsed = 59000L)` is expressible |

Gate evidence SHA-256 (in `modules/storage/target/phase7b/gates/S1/`, copied into `gates/S1/` of this
directory at packaging): `storage-test.log` `c2f406b6…`, `testOnly.log` `3ef986ab…`, `fmt.log` `9f04b7fc…`,
`s1-files.sha256` `a639167b…`.

Orchestrator findings on S1:
- **O-1 (Low, storage-engineer).** In `RuntimeTables.scala`, the new `object QuerySessionStore` is inserted
  between `EvidenceBundleStore`'s scaladoc (`… the audit record of what an answer cited. */`) and
  `final class EvidenceBundleStore`. That scaladoc now attaches to the wrong definition. Routed to S2.
- **O-2 (N3 "B2" classification).** S1 classified B2 as "B-or-A". The work order (record 001, item 3)
  says: "Avoid duplicate resubmission where the current contract permits checking an existing job."
  When `startLoad` returned a job ID, the existing port already permits `jobStatus(jobId)`.
  B2 is therefore category A: a loader-only change inside the existing port, with no new job identity.
  Routed to S2 (record 009). B1 (lookup after a lost `startLoad` acknowledgement) remains B, and the
  concurrent-RESUME behavior remains C.
