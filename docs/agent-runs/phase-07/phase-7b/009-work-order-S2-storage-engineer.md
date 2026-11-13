# Record 009: work order S2 to storage-engineer (N3 B2 loader change; O-1 doc placement)

Issued by the orchestrator after record 008. Stored verbatim.

```text
WORK ORDER S2 — Phase 7B, storage-engineer

Same worktree, branch, variant and write limits as S1 (record 004): modules/storage/** only; `storage`
project, Scala 3, `core` only; no build or core change; D-1..D-6 not implemented. Read record 008 (your S1
report and the orchestrator's findings O-1, O-2) first.

PART A — N3 B2 is category A (record 008 O-2). Record 001 says: "Avoid duplicate resubmission where the
current contract permits checking an existing job." Implement your own B2 wording inside the EXISTING
port (startLoad, jobStatus; terminal-only JobState; no new port operation, no job-identity scheme):
  "When `startLoad` returned a job ID and `jobStatus(jobId)` fails retryably, NeptuneGraphLoader retries
  `jobStatus(jobId)` under the retry policy and resubmits RESUME only if that job is terminal Failed with
  a retryable failure or reported absent."
Requirements:
 - ONE retry budget for the whole job phase: do not nest a second Retrier inside the first (that would
   multiply maxAttempts and could exceed maxElapsedMillis). A suggested shape, which you may replace
   with a better one if you justify it: the single `retrier.run` operation keeps the job ID whose
   status is unknown; while one is held, an attempt re-reads `jobStatus(thatId)` instead of calling
   `startLoad`; a terminal retryable Failed or `None` clears it so the next attempt resubmits RESUME.
 - Keep unchanged: a lost `startLoad` acknowledgement (no job ID) still resubmits RESUME (B1 stays a
   proposal); a permanent failure or a PERMANENT_VALIDATION "unfinished at poll bound" stops with no
   resubmission; terminal retryable Failed resubmits RESUME.
 - Report semantics: `NeptuneLoadReport` says `retried` = job resubmissions and `jobAttempts` is
   reported. If status re-reads now count as retry attempts, make the report fields and their scaladoc
   say exactly what each counts. Do not silently change the meaning of an existing field: if a meaning
   changes, say so in STORAGE.md and in your report, and list every test that asserts on it.
 - Tests (module, NeptuneLoaderSpec): replace the S1 test that pinned the old behavior ("N3 current
   behavior: a failed status read of a known job ID resubmits RESUME (fake)") with tests showing: one
   transient status failure then Completed → exactly one startLoad, load Loaded; status failures until
   the budget ends → exactly one startLoad, load not Loaded, outcome Failed (retryable), reason names
   the job ID; status `None` → resubmission (unchanged); terminal retryable Failed → resubmission
   (unchanged). Update the S1 "None or retryable failure is resubmitted" test so it pins the new split.
   Check FourStoreReplaySpec and every other module and adversarial test that injects `neptune.status`
   faults (orchestrator grep found adversarial uses of `jobStatus` only at NeptuneAdversarialSpec:668,
   :699, which read status directly). If an ADVERSARIAL test (tests/**) now fails, do not edit it:
   report it with expected vs actual and owner test-engineer.
 - Docs: update STORAGE.md (N3 "CURRENT BEHAVIOR" paragraph and the F7 port-contract text) and HANDOFFS
   "Phase 7B notes" to the new behavior. Keep the AWS VERIFICATION REQUIREMENT paragraph. State that the
   fake's results are not evidence of Neptune behavior.

PART B — O-1: move `object QuerySessionStore` so the EvidenceBundleStore scaladoc again directly precedes
`final class EvidenceBundleStore`. No behavior change.

KNOWN RED: the three DynamoDbAdversarialSpec tests from S1 still fail until test-engineer's order T1.
Report storage/test with that expectation; any OTHER failure is yours to explain.

GATE (worktree root, JDK 17, one sbt process at a time), outputs and exits under
modules/storage/target/phase7b/gates/S2/:
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly scholarchain.storage.neptune.NeptuneLoaderSpec scholarchain.storage.replay.FourStoreReplaySpec scholarchain.storage.dynamodb.QuerySessionRetryWindowSpec scholarchain.storage.dynamodb.RuntimeTablesSpec scholarchain.storage.docs.StorageDocGoldenSpec scholarchain.adversarial.storage.NeptuneAdversarialSpec"
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
Do NOT run `check`. Write sha256 of every file you created or modified in S1 or S2 to
modules/storage/target/phase7b/gates/S2/s2-files.sha256.

STANDING LIMITS: as record 004 (local only; no AWS, credentials, network, other checkouts, git writes).

REPORT: docs/agents.md contract; the loader change with file:line; the new and changed tests; the
report-field semantics before and after; per-suite counts and exits from your logs; any failures with
owner; whether any doc statement about N3 changed category.
```
