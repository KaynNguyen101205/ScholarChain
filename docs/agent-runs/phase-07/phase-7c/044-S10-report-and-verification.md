# Record 044: S10 module-test repair (storage-engineer) and orchestrator verification

## 1. S10 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE.
- Only `GuardedRunSpec.scala` changed, and only the loop body of the test "missing, mismatched or
  ambiguous declarations are rejected with no store call".
- No production change. Nothing under `tests/**` was touched.

**Cause: a test-fixture baseline, not a production defect.**
- Since S9, a provisioned `World` calls `Provisioning.provision` for each of the four fixture indexes
  on the raw backends when it is constructed.
- Each call makes one binding `putIfAbsent` and no table write. That is 4 object puts before
  `execute` runs.
- `execute` itself made no store call. The evidence:
  - the spy log, which records at method entry on every port the coordinator holds, was empty;
  - `WriteTally(0,0,0)`.

**Repair.**
- Before each `exec`, the test now asserts the baseline: table writes = 0 and object puts = 4. This
  passes for all 12 cases.
- After `exec`, it asserts the raw counters are unchanged.
- All the original assertions are kept.

**Results.**
- `GuardedRunSpec`: 27/27. This is the first execution of all S9 module tests.
- `storage/test`: 579/579 in 45 suites.
- `GuardedRunSpec.scala` hash: `c104e69ba6535019392bc8c91160d2ee179851e62547cfbb00b972b21c71335d`.

## 2. Orchestrator verification

- **Hashes.** Recorded in `gates/S10/s10-files.sha256`. Every path except `GuardedRunSpec.scala` is
  byte-identical to `gates/T6/t6-files.sha256`.
- **Orchestrator rerun.**
  - Commands: `storage/scalafmtCheckAll`, `storage/Test/scalafmtCheckAll`, `storage/test`.
  - Result: exit 0. 579 run, 579 succeeded, 45 suites.
  - Log: `gates/S10/storage-test.log`.
- **Next step.** The snapshot is submitted to R8 for review.
