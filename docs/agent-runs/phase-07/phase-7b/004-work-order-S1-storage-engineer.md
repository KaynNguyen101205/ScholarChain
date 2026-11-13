# Record 004: work order S1 to storage-engineer (N4, N3, N2, upstream handoff)

Issued by the orchestrator for record 001, work items 1, 3 (N2, N3) and 5. Stored verbatim.
Snapshot at issue: HEAD `e0fb89f7`, clean tree (record 002).

```text
WORK ORDER S1 — Phase 7B, storage-engineer

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage, branch phase-07-storage-local,
HEAD e0fb89f (accepted Phase 7A). Build variant: `storage` project, Scala 3, depends on `core` only.
No Scala 2.12 / core212 involvement; no build change. Write ONLY modules/storage/** (sources, module
tests, module test resources, STORAGE.md, HANDOFFS.md, and the one new doc named in Part D).
Never edit tests/** (test-engineer), build.sbt/project/* (build-engineer), modules/core/** (domain-engineer),
docs/** (orchestrator records), or any constitutional file.

Read first: CLAUDE.md, docs/agents.md, your role file; docs/agent-runs/phase-07/phase-7a/ records 022
(Part 1 findings N2, N3, N4), 026, 028, 031; phase-7b records 001-003; modules/storage/STORAGE.md and
HANDOFFS.md. D-1..D-6 are PENDING human decisions: do not implement any of them, in whole or in part,
and do not write text implying one was chosen.

PART A — N4 (record 022): "`Writers.scala:49-50`. `refuseExisting` checked before hash comparison: a
lost-ack retry after `expiresAt` reports the caller's own write Rejected; only when `ttlSeconds` is
shorter than the retry backoff." Proposal: "validate at construction that QuerySession `ttlSeconds`
exceeds the retry policy's max elapsed time (configuration constraint), keeping F11 semantics."
Closure: "Construction-time check + test, or documented caller constraint."

 1. Inspect the actual configuration: `QuerySessionStore` (RuntimeTables.scala ~217-275), `RetryPolicy`
    and `Retrier` (common/Retry.scala), `ConditionalItemWriter.createOnly` (Writers.scala). Note units:
    ttlSeconds (seconds), expiresAt = floorDiv(nowMillis,1000)+ttlSeconds, expiry = expiresAt <=
    floorDiv(now,1000); RetryPolicy in milliseconds; createdAt/expiresAt are computed once, before the
    retry loop starts.
 2. Implement a construction-time check in QuerySessionStore using the CURRENT RetryPolicy fields (do not
    add new RetryPolicy fields or a new shared contract). It must account explicitly for:
    - the retry deadline maxElapsedMillis (the Retrier checks `elapsed + delay > maxElapsedMillis`
      before sleeping, so the last attempt can START up to maxElapsedMillis after the first);
    - floor-to-second rounding of expiresAt (up to 999 ms lost);
    - the attempt bound: with maxAttempts == 1 there is no retry, so no self-write re-read can occur;
    - the backoff schedule: decide, and state why, whether sum(backoffBefore(2..maxAttempts)) may be
      used as a tighter bound. Orchestrator analysis for you to verify or refute: it is NOT a sound
      wall-clock bound, because operation durations add to elapsed time and the policy has no
      per-attempt timeout; only the deadline bounds attempt start times. The duration of the final
      attempt's own put+get is bounded by nothing in the current policy — state that residual
      precisely as an adapter-wiring requirement (per-call timeout) in STORAGE.md, not as solved.
    Keep `require`-style construction failure consistent with the existing `ttlSeconds > 0` check
    unless you find a concrete reason not to; the message must name both values and units.
    Do NOT change the QuerySession TTL policy (who sets ttlSeconds, expiry semantics, create-over-expired
    = Rejected, get treats expired as absent) or the retention (no TTL) of EvidenceBundle, RunLedger,
    ArtifactRegistry, EntityLinkCache.
 3. Module tests (RuntimeTablesSpec or a new module spec) with ManualClock/RecordingSleeper timing:
    exact valid and invalid boundaries (the smallest accepted and largest refused ttlSeconds for a
    given policy), maxAttempts == 1, and an end-to-end case showing that under an ACCEPTED configuration
    a lost acknowledgement retried at the latest permitted attempt start resolves as Unchanged, not
    Rejected (use the existing fault injection; advance the injected clock, never sleep).
 4. Expected collateral (orchestrator observation, record 002): tests/adversarial DynamoDbAdversarialSpec
    lines ~480, ~495, ~508 build a store with ttlSeconds 60 on the adversarial default timing
    (maxElapsedMillis 60000). If your check refuses that configuration, DO NOT edit those tests and do
    not loosen your check to accommodate them. Report each failing adversarial test name, the exception
    text, and the minimal configuration change test-engineer would need (BLOCKED-ON test-engineer for
    those tests only). Likewise check RuntimeTablesSpec and ContentOracleAdversarialSpec constructions.

PART B — N3 (record 022): "`BulkLoad.scala` retry around `startLoad`. The F7 contract does not cover a
lost acknowledgement on `startLoad`; the loader resubmits RESUME without the first job's ID; against
the real service the first job may still run." Closure: "Port contract or documented assumption, plus a
fake-level test of the lookup if implemented."
 1. Inspect NeptuneLoaderPort, JobState, InMemoryNeptune, NeptuneGraphLoader.load, and existing coverage in
    NeptuneLoaderSpec and FourStoreReplaySpec. List which job outcomes are ALREADY tested.
 2. Within the EXISTING port (startLoad, jobStatus; terminal-only JobState): add only missing module tests
    for recovery from (a) a succeeded job, (b) a transient failed job (RESUME resubmission skips files
    already loaded; no file is double-applied), (c) a permanent failed job (no resubmission), (d) the
    port contract's "unfinished at the adapter's poll bound" case: a test-local stub port whose jobStatus
    returns the PERMANENT_VALIDATION failure naming the job ID must stop the loader with exactly one
    startLoad call (no duplicate resubmission). "Running" is not representable by the current port by
    design; do not add an in-progress JobState.
 3. Do NOT add a port operation to list or find jobs and do NOT add any job-identity scheme. The lost-ack
    lookup is a port-contract change; write it in your report as a proposal (exact wording) for the
    orchestrator, and make STORAGE.md/HANDOFFS state the current behavior and the AWS verification
    requirement (what a separately approved AWS suite must show about a resubmitted RESUME while the
    first job runs). A fake's result is not evidence of Neptune behavior; say so where relevant.
 4. Classify N3 sub-parts: A (local, done here), B (needs port-contract decision), C (AWS-only).

PART C — N2 (record 022): "`LoadValidation` `RequiredNodeProperties` `:36-71`; `CoauthorProperties`;
`NeptuneAdversarialSpec.scala:35-115, 191-193`. `producerRunId` documented as carried but not required by
the validator; the T1 baseline graph lacks it." Disposition: "Decide together with D-2 (run fields)."
Closure: "Either the validator requires `producerRunId` on elements built from core records and the T1
baseline adds it, or STORAGE.md states it is optional."
 1. Inspect the validator, the builder, and STORAGE.md wording. Requiring producerRunId is part of
    pending D-2 ("`producerRunId` required wherever a core record is the source (closes N2)"), so do NOT
    make it required. Category A is limited to making STORAGE.md state the CURRENT behavior exactly (which
    element classes the builder always emits it on; that the validator does not require it today; that
    whether it becomes required is pending decision D-2), plus a module test pinning the builder's
    emission if one does not already exist. Report N2's remaining part as B (D-2).

PART D — Upstream validation handoff (record 001, work item 5). Write ONE consumer-facing document,
modules/storage/UPSTREAM-VALIDATION.md, for Phase 6 (graph producer) and Phase 8 (vector producer)
consumers. Reuse existing input types, validators, fixtures and tests; do not create a second schema
implementation or a CLI. Contents:
 - exact current input/schema references: Scala types and file:line (e.g. NeptuneLoadInput and the core
   records it takes, LoadValidation entry points, vector load input/metadata/validation types), schema
   revision strings, golden files;
 - a valid synthetic example: point to the existing synthetic fixture(s) and golden outputs; inline a
   short excerpt only if it is copied from a golden (StorageDocGoldenSpec governs STORAGE.md goldens;
   check whether it also scans other .md files before embedding marker blocks);
 - malformed-input examples: name the EXISTING module and adversarial tests that reject each malformed
   case (file:line, test name), with the expected outcome (Rejected / NotLoaded and reason text);
 - precise commands that exist today, e.g.
   sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly <suite>";
 - expected acceptance or rejection per case;
 - upstream fields still missing or unsettled (cite HANDOFFS P6-x / P8-x rows and D-1..D-6 as PENDING);
 - required producer owner and revision: per HANDOFFS owner; revision = "an accepted, committed producer
   revision; none exists yet". Orchestrator facts you may cite: Phase 6 local prep (spark-engineer) and
   Phase 8 P8-L1 local slice exist only as uncommitted local work at base 234cc8c in other checkouts and
   are not accepted for integration. Do not read or touch those checkouts.
 - a READY NOW / NEEDS ACCEPTED PHASE 6/8 CONTRACT column for every check.
 Label nothing as a published cross-phase contract; proposals are proposals.
 If you add any example resource file, a module test must run it through the existing validator and
 assert the stated outcome.

STANDING LIMITS: local only. No AWS calls, credentials, network data, or paid providers (the aws-docs
MCP server is disabled; do not try to enable it). Do not touch /home/namkhanh/ScholarChain or any other
checkout. No git add/commit/stash/reset. One sbt process at a time in this worktree. A denied operation
is never retried through another tool; report it.

GATE (worktree root, JDK 17), outputs and exit codes under modules/storage/target/phase7b/gates/S1/:
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly <each suite you changed or added>"
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
Do NOT run `check`; the orchestrator runs it once after all Phase 7B changes stabilize.
Write sha256 of every file you created or modified to modules/storage/target/phase7b/gates/S1/s1-files.sha256.

REPORT: the docs/agents.md report contract plus: per-part classification (A/B/C) with file:line evidence;
the exact N4 inequality you implemented with a worked example; boundary values tested; N3 coverage table
(outcome, test name, new or existing); N2 doc change; exact proposed wording for any B item; per-suite
test counts and exit codes from your logs; any adversarial test failures with owner.
```
