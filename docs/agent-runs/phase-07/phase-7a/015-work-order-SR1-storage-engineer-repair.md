# Record 015: work order SR1 to storage-engineer (repair after R1 and T1)

Issued by the orchestrator under record 004 Step 6. Stored verbatim.

```text
WORK ORDER SR1 — Phase 7A, storage-engineer, repair

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage, branch phase-07-storage-local.
Build variant: `storage` (Scala 3) on `core` only. Compatibility requirement: no dependency on
core212, sparkAnalytics, entityResolution, or any Scala 2.12 artifact; no change to modules/core or
build.sbt. Write only modules/storage/**. Never edit tests/adversarial/storage/** (test-engineer).

READ: docs/agent-runs/phase-07/phase-7a/014-R1-review-report.md (full findings with file:line),
the T1 report record (016, when present), records 003, 009, 011. Findings are claims: confirm each
against the code before changing it; if you disagree, say so with evidence instead of changing code.

REQUIRED (block local Phase 7A acceptance):
- F1 provenance: a Neptune load must reject a policy mismatch between the load's policyRevision and
  every record it serializes (CoauthorEdge.policyVersion; authorship and researcher
  provenance.policyVersion). For runs, either reject a mismatch or carry producer run and load run as
  two explicit, documented properties. Feature tests for both.
- F2 unresolved count: one definition in SuppliedGraphCounts, GraphCountCheck, LoadValidation,
  STORAGE.md and HANDOFFS P6-5 (state whether REJECTED/CONFLICT count; a per-outcome split is fine).
  Add a fixture or test with a CONFLICT or REJECTED mention that both checks accept.
- F3 cross-store visibility: STORAGE.md must not claim partial success is invisible when Neptune
  queries and vector queries cannot enforce it. At minimum narrow the claim precisely. Preferably
  return runId from the query templates and gate vector query results by the publication pointer.
  Add a HANDOFFS P8-7 item: filterable runId must be decided before any index is created.
- T1 failure DynamoDbAdversarialSpec "re-creating an expired session does not report success for a
  session readers cannot see" (= R1 F11): create after expiry must not report success for an item
  get() treats as absent.
- T1 failure NeptuneAdversarialSpec "the load manifest row count equals the parsed data rows when a
  field holds a line break" (= R1 F6): manifest rowCount/nodeCount from parsed rows.

RECOMMENDED (do unless you document why not):
- F4: tie supporting-work resolution to the run (compare edge provenance run with manifest run, or
  put the run in the pointer contract); record the contract point in HANDOFFS P6-4.
- F5: remove expected==actual "outcome" rows or make them independent; label content-hash/key-set
  rows as idempotency (code-computed) evidence; remove test-order dependence and the self-comparison
  determinism check; correct STORAGE.md wording.
- F7: state the BulkLoad port contract on job status (terminal-only) or add bounded polling with
  the injectable clock.
- F8: add a HANDOFFS P8 row for the vector re-run policy (contentHash includes runId), matching P6-10.
- F10: correct STORAGE.md text-location example to match the golden (caller zone prefix).
- F12: no change required; keep documented.
- T1 risk: LoadValidation checks only that supportingWorksPointer is present, not that it resolves.
  Either validate resolution where the supporting-work set is available to the load, or state the
  limit explicitly in STORAGE.md.
- F9 is build-engineer's (requiredTestProjects); do not edit build.sbt.

Any golden or STORAGE.md change must keep StorageDocGoldenSpec byte-exact. Regenerate the replay
report; report its new hashes and row/mismatch counts.

STANDING LIMITS: local only; no AWS, credentials, network data. Do not touch /home/namkhanh/ScholarChain,
-phase06, -phase08-embedding, scholarchain-e2-c4-32b660f. No writes outside the project (including
scratch directories) or under docs/. No commit or push. A denied operation is never retried.

GATE (worktree root, JDK 17, one sbt process at a time here):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test     (includes test-engineer's suites)
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly scholarchain.storage.replay.FourStoreReplaySpec"
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
Outputs and exits under modules/storage/target/phase7a/gates/SR1/. Run `check` in the background and
wait. Report the T1 adversarial suites' pass/fail counts as they now stand; if any still fail, say
which and why.

REPORT: local report contract; per finding: fixed / not fixed with reason, files and tests changed;
per-suite counts; replay report hashes and counts; updated idempotency/load counts if changed.
```
