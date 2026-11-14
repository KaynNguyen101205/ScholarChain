# Record 039: WO-7C-3 final gate on the repaired snapshot, acceptance, and commit preparation

- Records 033-038 are preserved unchanged.
- The decision recorded here is the human's conditional authorization in record 035 §1. It carries
  the WO-7C-3 terms of record 034 §1.
- The orchestrator records that the conditions are met.

## 1. Conditions for acceptance (record 035 §1)

**Every compatibility case holds.**
- Code: R7 verified each state rule at `GuardedRun.scala:530-636` (record 038).
- Tests: the six seeded states pass in both suites (records 036 and 037).

| Seeded state with no TARGETS item | Outcome | Writes (coordination / stage data / pointer) |
|---|---|---|
| LOADING | TargetsRefused before any TARGETS write, lock call, guard, dispatch, transition or pointer write | Module 3/0/0. Adversarial 5/0/0, coordination split (5,0,0,0). |
| FAILED | Same as LOADING | Same as LOADING |
| VALIDATING | Refused | — |
| PUBLISHED | Pointer completion only. No lock write, no release inferred from caller input. | Pointer attempts counted separately. |
| ABANDONED | No pointer write, no lock write | — |
| PLANNED | Initializes the TARGETS item create-only, then proceeds | — |

- The LOADING and FAILED refusals hold even with an alternative target set that a control shows
  would pass the guard.
- Positive coverage is retained: a fresh run, and a resume with matching targets.

**The reviewer approves.** R7 returned APPROVE (record 038). Its two Low findings are carried forward
(§4).

**The final gate passes on the repaired snapshot.**
- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, **exit 0**.
- Completed 2026-11-14 03:06:19, in 561 s.
- Log: `gates/check-7c3r/check.log`; exit file: `gates/check-7c3r/check.exit`.
- `markTestRun` results:
  - contractTests 912
  - core 1737
  - core212 1737
  - hadoop 1980
  - sparkAnalytics 97
  - storage 557
  - entityResolution, rag, services: 0 each
- Every project passed, and the log has no `[error]` line.
- **Total: 7,020 tests.**
- The earlier gate of 7,006 tests (record 032) belongs to the pre-repair snapshot and is superseded.
- The `.claude/.last-test-run` marker was refreshed by `markTestRun`.

## 2. Final reviewed and tested hashes

The pre-check freeze `gates/check-7c3r/pre-check.sha256` is a copy of `gates/T5/t5-files.sha256`.
`sha256sum -c` passed before and after the check.

| File | SHA-256 |
|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala` | `98502b68d8a7e4bd4ada65dc528fadde1fe77da5e06745853f8511739a29c075` |
| `modules/storage/src/main/scala/scholarchain/storage/replay/CrossStore.scala` | `f31d1b95838c13892cebad0eb07c299ea95cc15af3c0330f2ed475f010ff81cb` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala` | `da293adbc0b5b045602de61639f8fff135739dc91d5460b6db571ebdbd6cde54` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/StageHarness.scala` | `a167c6d13673da6f2b4946f74dc810b632dd48fa7d8f131edc1e0e2e2b406992` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/CrossStorePublisherSpec.scala` | `c4fdfe3199ad20a8f31389df11c84aa686423ab0215624023e051c1b77ad6b77` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/FourStoreReplaySpec.scala` | `516260f358758fea3a98e9f5b4677046ab9eae9f11ae3511c84897a7bb747b38` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/PublishedRunGateSpec.scala` | `8bf53dcb67333330d1bb9bbcb73ef98d1615dfd9783c81dbb4d3930784bd8b6d` |
| `modules/storage/STORAGE.md` | `591e8f9e1e81020ac590cb37a55043a5e3decc2abd3dc8170d8b470a12bbb3cd` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/GuardedRunAdversarialSpec.scala` | `31aeccc81fd5b27a4052d9ba0f5eca002d302bde6a4e91df78282af48f636c94` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/CrossStoreAdversarialSpec.scala` | `5c5f2be48adcaa240cc9fad033e4fbdd81a04158dccdd2ffa5f56b1cf7102627` |

## 3. Acceptance as recorded (terms from records 034 §1 and 035 §1)

**Scope.**
- Acceptance covers `GuardedRunCoordinator.execute` over fake ports, at the hashes in §2.
- `CrossStorePublisher.publish` is `private[storage]`.
- The direct single-stage APIs remain callable and are not guarded.

**Accepted.**
- The create-only `RUN#<runId>/TARGETS` coordination item for guarded runs, with these state rules:
  - PLANNED may initialize it; an existing item must match exactly.
  - LOADING and FAILED read it and refuse it if absent, unreadable or mismatched.
  - VALIDATING refuses it if absent.
  - PUBLISHED and ABANDONED never release based on caller input.
- Reference-bound stage ports.
- Rejection of plans that have neither a graph target nor a vector target at this entry point.

**Caller responsibility.** The caller must bind each graph-target ID to the intended physical graph.
Storage neither derives that ID nor verifies it.

**Operating rules kept.**
- One live invocation per run.
- A unique token per invocation.

**Terminal replay.**
- A pointer write attempt is not a content change. A matching pointer is Unchanged.
- A conflicting or unresolved pointer remains a reported publication failure (NotPublished), even
  when terminal lock cleanup proceeds.

**D-5 status.**
- Lifecycle ownership is approved at design level.
- WO-7C-3 does **not** establish either of these:
  - that the release loader requires a pre-provisioned physical index;
  - that `ensureIndex` no longer creates an index. `VectorLoader` still creates indexes.
- That implementation, and the D13 read isolation, remain separate.

## 4. Carried forward (open)

- **R5-1 (Low, documentation):** `PreWriteGuard.scala:157-158` still says orchestration is "NOT wired".
- **R7-1 (Low):** a run with no TARGETS item that still holds locks keeps them through `execute`.
  - This applies, for example, to an ABANDONED legacy run.
  - Those locks block other runs on the same targets.
  - Freeing them is outside `execute` and is not authorized.
  - STORAGE.md does not yet state this.
- **R7-2 (Low):** the module test at `GuardedRunSpec.scala:545-547` comments an ordering that it does
  not assert. The adversarial suite asserts that ordering (`:1387-1389`).
- **Unchanged from earlier records:**
  - L1-L4;
  - the guard validation-drift risk;
  - fixture limits;
  - R3-3 and R4-1;
  - lost acknowledgements on lock writes inside `execute` are not swept;
  - an unreadable TARGETS item is covered only for LOADING, in the module suite.
- **Evidence scope:** all evidence comes from local fakes. AWS was not run.
- **Process findings:** PD-7C-1 to PD-7C-4 are open. PD-7B-1 to PD-7B-4 are tracked separately.

## 5. Pre-staging verification

- Branch `phase-07-storage-local`, HEAD `aae84ab8ee287823b47f199c5adfccd0c8598e26`.
- The index was empty.
- The ten files in §2 match the frozen hashes. **The passing gate (§1) is reused.**

**Commit inventory.**
- The inventory is derived from the actual WO-7C-3 changes:
  - the ten files in §2;
  - records 025-039;
  - the WO-7C-3 gate files under `gates/S5`, `T4`, `S6`, `check-7c3`, `S7`, `T5` and `check-7c3r`.
- It is listed at `gates/commit-7c3/inventory.sha256`, written with Write.
- The inventory file's own hash is computed separately.
