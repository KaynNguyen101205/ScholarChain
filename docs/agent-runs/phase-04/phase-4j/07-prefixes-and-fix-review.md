# 4J-0 pre-gate fixes (TE-4, HE-3) and their focused review (APPROVE); stored by the orchestrator

## The fixes (each verified by the orchestrator: exit codes, counts, pins)

**4J-0-TE-4, test-engineer** (`gates/te4/`):
- **LOW-1:** `awaitScratchSettled` gained a default-no-op `onAttempt` hook. The `VanishToleranceSpec` settle test now deletes the pending target from the hook after attempt 1, with no sleeper thread.
  - Assertions: 57 → 60. The 3 additions are deterministic. Nothing was removed.
- **LOW-2:** the R4 header now names the real post-SUCCEEDED deletes (@361 and @374) and says R4 deletes a superset.
- **INFO-3:** R4's inner loop is now bounded by the time cap.
- **The focused run:** exit 0, 8 suites, `succeeded 73, failed 0, canceled 1`.
  - The canceled test is the **permission test** (`VanishToleranceSpec:127`). It is canceled because kept capabilities let a mode-000 directory open under `offline-sbt.sh`. **It is not live AccessDenied coverage** (`06` item 7).
  - R4: 573 and 583 vanishes, no throw.

**4J-0-HE-3, hadoop-engineer** (`gates/he3/`):
- **LOW-1:** `settledRun` gained the same hook. The `TolerantWalkSpec` settle test is deterministic, and a new test checks that the hook is skipped on an immediate settle and that its exceptions propagate.
- **INFO-6:** `liveDirectories` counts a directory that vanishes under the tolerance roots (`op=restat`) and rethrows everything else.
- **Assertions:** `TolerantWalkSpec` 82 → 97, `PipelineJobsSpec` 119 → 119. Nothing was removed.
- **The focused run:** exit 0, 10 suites, `succeeded 127, failed 0, canceled 0`.

## The final gate tree (pinned before the gate of record)

- **Paths:** the same 32 delta paths (`gates/delta-paths.gate.txt`, identical to `delta-paths.txt`).
- **Pins:**
  - `gates/delta.gate.sha256`, SHA-256 `6bac48fb…a553`;
  - `gates/tree.gate.sha256`, 451 files, SHA-256 `54e77cf1…1ae0`;
  - `gates/delta.gate.diff`.
- **Against the pre-gate pins,** exactly the 6 fixed files differ.

## The focused review (code-reviewer, work order 4J-0-REVIEW-FIXES): APPROVE

**Report contract:** STATUS: COMPLETE; FILES CREATED: none, FILES MODIFIED: none; no shell.

**Confirmed by the reviewer:**
- **LOW-1 is fixed.** `attempts == 2` and `seen == Vector(1 -> targets)` hold by construction. The only wall-clock dependence left is the loud 30 s safety bound. The hooks are default no-ops, called only between unsettled attempts, unwrapped (exceptions propagate), and they leave the settle semantics unchanged.
- **LOW-2 is accurate.**
- **INFO-3 is bounded,** and it cannot fail spuriously at the cap.
- **INFO-6 is correct.** The added strictness adds no practical risk of a false red gate.
- **Assertions are preserved.**
- **Scope:** only the 6 named files changed between the pre-gate and gate pins.

**Findings, all INFO; none blocks the gate:**

| # | Finding | Owner |
|---|---|---|
| F1 | The `tests/**` hook has no direct test that it is skipped and that its exceptions propagate. The module twin is tested | test-engineer, a later item |
| F2 | The deterministic hooks no longer reach the "vanish during an attempt forces a retry" path. The old version reached it only by chance and asserted nothing. Vanish counting is covered deterministically elsewhere | both, a later alignment item |
| F3 | Carried from `06` item 9: no vanish has been observed in a real job, and R4 adds load to the parallel suites | — |
