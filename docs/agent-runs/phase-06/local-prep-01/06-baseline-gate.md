# PHASE-06-LOCAL-PREP-01 — baseline gate in the worktree (orchestrator, LIVE)

Purpose: establish whether the untouched baseline `234cc8c` passes the repository definition of done before any Phase 6 change is made.

## Run 1: full check, **FAILED**

- Command: `cd ~/ScholarChain-phase06 && sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`
- Result: sbt exit **1**. Wall time 43m32s; sbt total 2340 s. Log: `baseline-check.out.txt` (SHA-256 `da1fa877c861c17580fe4c3fa1e646c75166c61a13c8f5caf7e386592463e909`).
- `markTestRun` failed with "hadoop: tests finished with result Failed", so **no marker was written**.

Per-project results from `markTestRun`:

| Project | Tests | Result |
|---|---|---|
| contractTests | 912 | Passed |
| core | 1737 | Passed |
| core212 | 1737 | Passed |
| hadoop | 1980 | **Failed** |
| sparkAnalytics | 97 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

The two hadoop failures:

1. `SourceBoundsSpec` › "the per-job deadline: TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED, with kill states". It saw `Vector(KillUnconfirmed) did not contain KillRequested` (SourceBoundsSpec.scala:142).
2. `IdentifierDeterminismSpec` › "C2: any split size gives byte-identical part files". The expected and actual part bytes differed for `ExactIdentifierIndexJob/observations/part-r-00000`.

Host conditions: 16 CPUs. Load average was 39.70 / 51.04 / 55.93 just after the run. Parallel sessions hold the Phase 7 and Phase 8 worktrees on the same host. The run used 83 min of sys time.

## Run 2: targeted rerun, PASSED

- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/testOnly scholarchain.*SourceBoundsSpec scholarchain.*IdentifierDeterminismSpec"`
- Result: exit 0, 20 succeeded, 0 failed. Both failing tests passed. Log: `rerun-2specs.out.txt` (SHA-256 `31a7804d139c029c3a4c7d300892a9516655f2cebab9f981c0ffbfc92ebbba7b`).

## Classification

The two tests are **intermittent under heavy host load**: they failed once and passed once on identical code. The cause is not diagnosed. Failure 2 is a determinism assertion, so it should not be dismissed as timing only.

- Owner: `hadoop-engineer` (`modules/hadoop/**`), with `test-engineer` if the spec is adversarial.
- This order made no change to either.
- A full baseline `sbt check` has **not** passed in this worktree. Phase 6 gates must account for this baseline state. For example, rerun `check` on a quiet host, or record these two tests as a pre-existing intermittent defect.
