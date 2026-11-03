# F6 exposing regressions: test-engineer report and orchestrator verification

Agent `a3eee10f1749eaeb1`, work order `02`, resumed after the 429 interruption recorded in `03`. Its evidence is copied byte for byte into `gates/f1/`, 4 files, and `raw/f1/`, 13 files. Each copy was `cmp`-verified against its source in `modules/hadoop/target/`.

## Report summary (subagent's words, condensed)

**Files.**
- New: `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/DblpPostCommitFailureAdversarialSpec.scala`, 425 lines.
- Modified: `AdversarialPipelineChild.scala`, which adds child modes `f6-gate-after-commit`, `f6-outcome-write`, `f6-revocation-blocked` and `f6-no-fault`; and `HadoopTestWiringSpec.scala`, which adds one entry.

**Injection.** A J08 `JobControl` wrapper acts on J08's first successful `succeeded` call. It records every J01, J07 and J08 output file with its SHA-256, then places the fault.

| Fault | Placed | Removed after return |
|---|---|---|
| Gate after commit | Moves J01 `job-completion.json` out of the run | Moved back |
| Outcome write | A non-empty directory at `run-outcome.json` | Moved aside |
| Revocation blocked | The gate fault, plus a non-empty directory at `_run-completion.json.revoked` | The manifest is moved back |
| Control | Nothing | — |

There is no sleep and no race. Each case runs in process, and in a child JVM through `LocalRunSupervisor`.

**Plan correction.** Plan `01` suggested moving a J01 *part file* aside. That did not bite: development run dev-01 reported SUCCEEDED. A measurement-only probe removed one file from a copy of a finished run and then called a fresh `openPairs`:

| File removed | Result |
|---|---|
| J01 `job-completion.json` | COMPLETION_MISMATCH |
| J07 `job-completion.json` | COMPLETION_MISMATCH |
| J08 `_SUCCESS` | MISSING_SUCCESS |
| J01 `_SUCCESS` | ACCEPTED |
| J07 `_SUCCESS` | ACCEPTED |

**Assumptions.**
- The process is not root.
- Nothing reads J01 output between J08's `succeeded` call and the commit.
- Case 3 pins three things:
  - `pairsPublished` must agree with a fresh `openPairs`;
  - REVOKED is not allowed while `run-completion.json` is in place;
  - when the commit remains, the detail or state must mention "revoc".

## Gate `f1-expose` (verified by the orchestrator)

| Item | Value |
|---|---|
| Command | `offline-sbt.sh "hadoop/testOnly scholarchain.adversarial.hadoop.DblpPostCommitFailureAdversarialSpec scholarchain.adversarial.hadoop.HadoopTestWiringSpec"` |
| Exit file | `exit=1` (intended: exposing) |
| Totals | succeeded 10, failed 3; HadoopTestWiringSpec 8 of 8 |
| Pre and post | `cmp` identical; diff 0 bytes; paths 195 |
| SHA-256 of the post snapshot | `108df477684f1ca883784150b5305252298f6985a848e0be2d6bbced5eb1bcda` |
| Pin against 4B1 | 2 differences, the expected pair |
| Against x3 | 3 lines differ: `AdversarialPipelineChild.scala` and `HadoopTestWiringSpec.scala` changed, `DblpPostCommitFailureAdversarialSpec.scala` added. No production file changed |
| Live tree after archiving | `sha256sum -c` on the post snapshot: all OK |
| Repository root and `/tmp/hadoop` | Byte-identical before and after (per the report; listings in `raw/f1/`) |

## Exposed failures (owner: hadoop-engineer)

| Case | Observed now |
|---|---|
| 1. Gate failure after the commit | In process: FAILED, exit 3, `pairsPublished` false. The state stays COMMITTED, with `run-completion.json` (520 bytes) in place. After the fault was removed, a fresh `openPairs` and `open` on J08 both returned **ACCEPTED**. The child exited 3 and its fresh check was ACCEPTED |
| 2. Outcome-write exception after the commit | `DblpPipeline.run` **threw** `IOException: refusing to replace .../run-outcome.json`. The commit stayed. After the blocker was moved aside, both fresh checks returned **ACCEPTED**. The child exited 1 without printing a result |
| 3. Revocation blocked | FAILED, exit 3, state COMMITTED, and the detail does not mention revocation. `pairsPublished` was false while a fresh `openPairs` **accepted**. The revocation failure was not reported |
| 4. Control | Passed: SUCCEEDED, exit 0, pairs accepted, child exit 0 |
| Probe | Passed (measurement only) |

In all four cases, all 28 output files recorded at injection were present after the fault was removed, with unchanged SHA-256 values.

## Development runs, superseded by the gate

| Run | Result |
|---|---|
| dev-01 | 9 passed, 3 failed. The part-file fault did not bite |
| dev-02 | 0 run: the name filter did not match |
| dev-03 | Probe, 1 passed |
| dev-04 | Format clean; 10 passed, 3 failed |
