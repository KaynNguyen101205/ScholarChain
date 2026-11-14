# Record 047: T7 test addition (test-engineer, R8-4) and orchestrator verification

## 1. T7 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE.
- Only `ProvisionedReleaseAdversarialSpec.scala` changed.
- Its hash went from `bddc7c4d…` to `ddce4b42a74cc93381a401ba7e067841a59ed8c115c042ce739421d4eabec8c1`.
- Every existing assertion was kept.

**What T7 added.**
- Both Case 1 loops gained the same breaks, so each loop now has 17:
  - **Final `getIndex` returns `Left`**, once for each of TRANSIENT, THROTTLED, UNKNOWN_OUTCOME and PERMANENT_VALIDATION. Injected as `FailBefore` on `vectors.getIndex`.
  - **Final index has a different definition:** an empty incarnation with dimension 16, while its binding stays correct for the plan.
- A new helper, `checkGuardBreak`, asserts:
  - the outcome is GuardStopped;
  - for a read failure: guard `ReadFailed`, every failure is READ_FAILURE on `index adv-guarded-profile-v1`, and there are no refusals;
  - otherwise: guard `Refused`, with every finding of the expected kind on that index;
  - in both cases, no `getVectors` call on the final index.

**Observed results.**

| Break | Loop | Outcome | Coordination split (ledger puts, ledger updates, TARGETS, locks) | B / P / C |
|---|---|---|---|---|
| `getIndex` Left (4 classes) | fresh | GuardStopped, ReadFailed, READ_FAILURE on the final index | (5,0,1,6) | 0/0/0 |
| Another definition | fresh | GuardStopped, Refused, INDEX_DEFINITION_INCOMPATIBLE, no `getVectors` | (5,0,1,6) | 0/0/0 |
| `getIndex` Left (4 classes) | FAILED resume | GuardStopped, ReadFailed | (5,0,0,3) | 0/0/0 |
| Another definition | FAILED resume | GuardStopped, Refused, two INDEX_DEFINITION_INCOMPATIBLE findings | (5,0,0,3) | 0/0/0 |

- **Fresh loop:** the ledger stays PLANNED, and the locks are held by this run's token.
- **FAILED resume:** the 3 lock writes are adoptions. There is no TARGETS write and no `verifyPresent`. The ledger stays FAILED.
- **Why two findings for "another definition":** the observed definition is compared both with the plan and with the binding, and each mismatch is reported.

**Gates.**
- scalafmtOnly and the format check: success.
- `ProvisionedReleaseAdversarialSpec`: 12/12.
- `storage/test`: **579/579** in 45 suites.
- The testOnly step reported 3,589 s of wall time. The agent attributes this to waiting for the build or compile, not to the tests; this was not investigated.

## 2. Orchestrator verification

- **Hashes:** recorded in `gates/T7/t7-files.sha256`. Every other path is byte-identical to `gates/S11/s11-files.sha256`.
- **Next steps:**
  1. R9 refresh review of the S11 and T7 changes.
  2. The final check.
