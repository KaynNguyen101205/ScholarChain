# Record 015 — Disposable-copy replay of candidate manifest v2 (orchestrator)

- Date: 2026-11-14.
- **Label: DISPOSABLE COPY — baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df` plus the uncommitted candidate overlay. This is not a committed clean checkout.**

## 1. Procedure

| Item | Value |
|---|---|
| Runner | `scratchpad/bin/p13-replay.sh`, SHA-256 `293a4108e44ef302f0fba54ee11e71303db336d380de8d7e849445016b80b893`. It calls `scratchpad/bin/p10-fixture-smoke.sh` (record 007 §3) |
| Copy | `git clone --no-hardlinks --no-checkout /home/namkhanh/ScholarChain-phase13 <scratch>/replay-v2/replay`, then a checkout of `234cc8c…` (detached). Status before the overlay: 0 entries. Untracked records and gate logs are **not** in the copy. |
| Overlay | The 45 files of `candidate-manifest-v2.sha256` (`48a97b0d1581f1f8deba96a0899118d90754337ee8f3cfc412c58c7b2a657117`), copied with `cp -p`, then checked with `sha256sum -c` (exit 0) |
| Environment | `SCHOLARCHAIN_EVIDENCE_ROOT=<scratch>/replay-v2/evidence` was exported for every step, as the scripts' `--help` documents. This turned out to matter (§3). |
| Transcript | `<scratch>/replay-v2/replay-transcript.txt`, SHA-256 `3f931a1988a091fefa6a6c38d97bc3fca94c86e9ecb496d4044947993176d774`. Summary SHA-256 `740adb639ea7ad91709814147cfee4a3804e95c66be69386adc48a65c49e0c48` |

## 2. Results

| Step | Start → end (UTC) | Exit | Observed |
|---|---|---|---|
| overlay-verify | 16:55:12 | 0 | 45 OK |
| status-after-overlay | 16:55:12 | 0 | only untracked `scripts/**` and `tests/scripts/**` |
| bash-n | 16:55:12 | 0 | all OK |
| `check.sh --subset static` | 16:55:12 → 16:58:18 | 0 | SUBSET_PASS |
| `tests/scripts/run.sh --group safe` | 16:58:18 → 17:05:37 | 0 | `COUNTS expected=575 observed=575`, `TOTAL pass=575 fail=0` |
| `package.sh` | 17:05:37 → 17:08:55 | 3 (by design) | Jars recorded. `SERVICE_IMAGE=PENDING(D-12)`. `dirty: true` (overlay). Jar SHA-256 hadoop `f59ea0a40760c8e0f694695415ad50ee2f80a20e7f6be5a7bc2363dab81e5045` and spark `f557854743dc1152e0a8425b59281870c4306f0353608ab7c15c1aeff716a3db`, **byte-identical to the baseline and to the worktree builds** |
| `plan.sh --dry-run` | 17:08:55 | 3 | `PENDING(D-14)`: no Terraform configuration |
| `run-experiment.sh` validate | 17:08:55 | 0 | `MANIFEST_VALID` |
| P10 fixture smoke (actual P10 units, `632801a…`) | 17:08:55 → 17:08:58 | 0 | all steps OK |
| `archive-evidence.sh` | 17:08:58 → 17:09:02 | 3 (by design) | VERIFIED. `MISSING plan-summary` (D-14) |
| `archive-evidence.sh --verify` | 17:09:02 | 0 | VERIFIED |
| **`check.sh` (full)** | 17:09:02 → 17:35:23 | **1** | **`VERDICT=FAIL`**, `FAILED=sbt-check`, `PENDING=shellcheck,secret-scan,terraform` |
| status-final | 17:35:23 | 0 | only the untracked candidate files. `.claude/.last-test-run` was not written, because markTestRun failed. |

## 3. The sbt-check failure: diagnosed candidate defect N-5

- **Failing test** (hadoop): "LocalCandidateRunner supervises a child run that succeeds, with the 1,500 s limit". It expected `Some(0)` and got `Some(2)`, `refusal=CONFIG_REFUSED`, with the detail `unknown: $env (env SCHOLARCHAIN_EVIDENCE_ROOT): is not a documented SCHOLARCHAIN_ variable; see EnvironmentTable.rows`.
- **Silent cancellation:**
  - core and core212 each ran **1,736** tests, against 1,737 in the worktree run.
  - A name diff shows that the single difference is "the real process environment and system properties are never consulted": `!!! CANCELED !!!`.
  - The cause is `assume(!sys.env.keys.exists(_.startsWith("SCHOLARCHAIN_")))` at `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala:589-591`.
  - `markTestRun` still reported core and core212 as Passed.
- **Cause:** the scripts document `SCHOLARCHAIN_EVIDENCE_ROOT` and `SCHOLARCHAIN_JAVA_HOME` as their own variables. `check.sh` and `package.sh` pass them on to sbt. The core configuration loader refuses undocumented `SCHOLARCHAIN_*` variables, and the core test cancels itself when any are present.
  - In the worktree run (record 011 §3) no such variable was set: exit 0, 6,463 tests.
  - The `package.sh` replay step passed because `packageJobs` runs no tests.
- **This is not BF-1** (record 005). BF-1 is a different test with exit `None`.
- **Owner:** `infra-engineer`. Added to WO-P13-I1R5 as **N-5**: every sbt child process gets no `SCHOLARCHAIN_*` variable. Core's `EnvironmentTable` (domain-engineer) is not changed.
- **Test-coverage note for test-engineer:** a case that runs `check.sh` and `package.sh` with `SCHOLARCHAIN_EVIDENCE_ROOT` set should assert, through a stub sbt, that the child sees no `SCHOLARCHAIN_` name.

## 4. Status

- The v2 replay is **not** an acceptance replay. The final candidate (v3) needs a fresh replay with `SCHOLARCHAIN_EVIDENCE_ROOT` still exported, which exercises N-5.
- Clean-checkout replay from a committed state: **not performed** (nothing is committed).
