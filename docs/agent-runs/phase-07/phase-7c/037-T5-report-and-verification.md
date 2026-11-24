# Record 037: T5 report (test-engineer, compatibility repair) and orchestrator verification

## 1. T5 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE.
- Only `GuardedRunAdversarialSpec.scala` changed. Its hash went from `0ead0024…` to
  `31aeccc81fd5b27a4052d9ba0f5eca002d302bde6a4e91df78282af48f636c94`.
- `CrossStoreAdversarialSpec.scala` is unchanged (`5c5f2be4…`).
- The agent did not open `GuardedRunSpec.scala` or record 036.

**Gate runs:**
- Run 1: the output went to `/dev/null` by mistake, so it is not evidence. The agent reran.
- Run 2: 5 E049 errors. The agent's helper `run` was ambiguous with `Suite.run`; it was renamed to
  `executeAlt`.
- Run 3: 52/52. A misleading trace label was fixed afterwards.
- Final run:
  - format and check: success;
  - focused (GuardedRunAdversarialSpec, CrossStoreAdversarialSpec, GuardedRunSpec): **52/52**;
  - `storage/test`: **557/557** in 44 suites.

**Adapted assertions (record 035 §1):**
- T3(i) and T3(ii): `a2.targets == Some(Unchanged)` was replaced by three checks: `a2.targets.isEmpty`,
  zero TARGETS writes, and `recordedTargets == a.resources`.
- Resume with a different target set: the expected `CoordSplit(5,0,1,0)` became `(5,0,0,0)`, and the
  test now also requires a TARGETS read.

**Six seeded states.** Each run is seeded with a raw `RunLedgerStore` using only allowed transitions,
with no TARGETS item. The caller supplies an alternative valid target set: graph `adv-graph-alt` plus
the profile index.

- Counts are A/B/C at method entry: A is coordination, B is stage data, C is the pointer.
- The A split is (ledger puts, ledger updates, TARGETS, locks).
- The 5 A writes in the refused, PUBLISHED and ABANDONED rows are the create-only ledger re-attempts.
  They end ConditionFailed and change no state.

| State | Counts A/B/C | A split | Outcome |
|---|---|---|---|
| PLANNED | 32/17/1 | targets=1 | Published. TARGETS is written before the first lock write. |
| LOADING | 5/0/0 | (5,0,0,0) | TargetsRefused("existing LOADING run has no recorded target set…") |
| FAILED | 5/0/0 | (5,0,0,0) | TargetsRefused("existing FAILED run has no recorded target set…") |
| VALIDATING | 5/0/0 | (5,0,0,0) | TargetsRefused |
| PUBLISHED | 5/0/1 | (5,0,0,0) | Published. One pointer Created, reported separately from lock writes, which are 0. The seeded legacy locks stay held, so no release is inferred from caller input. |
| ABANDONED | 5/0/0 | (5,0,0,0) | Abandoned. No pointer write, no lock touched. |

**Checks for the LOADING and FAILED refusals:**
- run state and stages unchanged;
- no TARGETS item exists afterwards;
- no LOCK call;
- zero dispatches, no guard run, no acquire, no Neptune job, no pointer.

**Controls for LOADING and FAILED:**
- With a matching TARGETS item seeded raw, the same state proceeds and publishes: 30/17/1 for LOADING
  and 31/17/1 for FAILED, with 0 TARGETS writes.
- A read-only `PreWriteGuard.check` on the alternative plan returns Passed. That plan would therefore
  have passed the guard if adopted.

**Risk the agent stated:** an unreadable TARGETS item on LOADING or FAILED was not seeded in T5. The
module suite covers it in "S7 an unreadable recorded TARGETS item refuses a LOADING run", record 036.

## 2. Orchestrator verification

**Hashes:** in `gates/T5/t5-files.sha256`. Every other WO-7C-3 path is byte-identical to the S7
snapshot.

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly` on `scholarchain.storage.replay.*`,
  `StorageDocGoldenSpec`, `GuardedRunAdversarialSpec` and `CrossStoreAdversarialSpec`.
- Result: exit 0. 97 run, 97 succeeded, 8 suites.
- See `gates/T5/testOnly.log`.
