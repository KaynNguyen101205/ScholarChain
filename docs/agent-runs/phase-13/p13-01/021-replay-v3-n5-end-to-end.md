# Record 021 — Disposable-copy replay of candidate manifest v3: N-5 verified end to end with real sbt

- Date: 2026-11-14. Author: orchestrator.
- **Label: DISPOSABLE COPY — baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df` plus the uncommitted candidate overlay. This is not a committed clean checkout.**
- Candidate: `candidate-manifest-v3.sha256` (`fd6c8f7686f75d2a1ee0ba6b03c48c92b1038ba7653985994f92e43ca3e5c849`), 55 files.
- Runner: `p13-replay.sh` (`293a4108e44ef302f0fba54ee11e71303db336d380de8d7e849445016b80b893`), the same procedure as record 015 §1. **`SCHOLARCHAIN_EVIDENCE_ROOT` was exported for every step.**
- Transcript SHA-256: `038c3f0c36b644910362e783e4397e2277aa36a236efdeda0c87e8bd5957a138`. Summary: `f539fac8ef18a816f79ba9193f295f66176247e619f2f2cfa13c3802340b5473`. sbt log: `5117436b0b9d68866e9fc9698a8e26204aed4aca018417ee68b1c4738c9eb486`.

## 1. Steps (UTC)

| Step | Start → end | Exit | Observed |
|---|---|---|---|
| overlay-verify | 18:38:35 | 0 | 55 OK |
| status-after-overlay | 18:38:35 → 18:38:36 | 0 | Only untracked candidate paths |
| bash-n | 18:38:36 | 0 | All files OK |
| `check.sh --subset static` | 18:38:36 → 18:42:05 | 0 | SUBSET_PASS |
| `tests/scripts/run.sh --group safe` | 18:42:05 → 18:47:03 | 0 | `COUNTS expected=643 observed=643`, `TOTAL pass=643 fail=0` |
| `package.sh` | 18:47:03 → 18:50:25 | 3 (by design) | Jars hadoop `f59ea0a4…5045` and spark `f5578547…a3db`, byte-identical to baseline. `dirty: true` (the overlay). `SERVICE_IMAGE=PENDING(D-12)` |
| `plan.sh --dry-run` | 18:50:25 | 3 | `PENDING(D-14)` |
| `run-experiment.sh` validate | 18:50:25 | 0 | `MANIFEST_VALID` |
| P10 fixture smoke (actual P10 units, `632801a…`) | 18:50:25 → 18:50:30 | 0 | All steps OK |
| `archive-evidence.sh` | 18:50:30 → 18:50:37 | 3 (by design) | VERIFIED; `MISSING plan-summary` (D-14) |
| `archive-evidence.sh --verify` | 18:50:37 | 0 | VERIFIED |
| **`check.sh` (full)** | 18:50:37 → 19:19:45 | **3** | **`VERDICT=INCOMPLETE`, `FAILED=none`, `PENDING=shellcheck,secret-scan,terraform`.** sbt-check OK |
| status-final | 19:19:45 | 0 | Only untracked candidate paths |

## 2. N-5 end-to-end result

- The sbt log records `# environment: SCHOLARCHAIN_* removed for sbt (N-5): SCHOLARCHAIN_EVIDENCE_ROOT`.
- `markTestRun` counts:
  - contractTests 912
  - **core 1,737**
  - **core212 1,737**
  - entityResolution 0
  - hadoop 1,980
  - rag 0
  - services 0
  - sparkAnalytics 97
  - storage 0

  That is 6,463 tests, all Passed. `grep -c CANCELED` on the sbt log returns **0**.
- `markTestRun` wrote `.claude/.last-test-run` **in the replay copy**. The worktree's marker was not touched by this run.
- Compared with the v2 replay (record 015 §3): the hadoop `CONFIG_REFUSED` failure and the two cancelled `ConfigLoaderSpec` tests are gone, with the same variable exported.
- **N-5 is verified end to end on candidate v3.**
- BF-1 (record 005) did not recur in this run. It stays OPEN, because it is intermittent and no repair has been made.

## 3. Scope

- v3 is not the final candidate. WO-P13-I1R6 (record 020) has since changed `check.sh`, `package.sh`, `common.sh` and `tree_state.py`. That work wraps sbt in `sc_in_root` and keeps the scrub. WO-P13-T1R4 is adding tests.
- The final manifest (v4) needs its own replay before it can claim the same result.
- This replay ran in a disposable copy. It is not a clean replay from a committed checkout.
