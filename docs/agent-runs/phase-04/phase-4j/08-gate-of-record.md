# 4J-0 gate of record and the S-1 stress run (orchestrator-run; observed)

**Authority:** `00` (D-J5), with the gate sequence of `next-slice-4j/08` B-1, as amended by `10` C-3 and `11` §2.

**Tree:** every run below used the pinned gate tree:
- `gates/tree.gate.sha256`: 451 files under `modules`, `tests`, `project` and `build.sbt`; SHA-256 `54e77cf1…1ae0`;
- `gates/delta.gate.sha256`: the 32 delta paths; SHA-256 `6bac48fb…a553`.

**Every run:**
- started with a G-1 pre-flight (`pgrep` found no other sbt or dataset suite);
- ran through `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`, on Java 17, in an empty network namespace, in coursier offline mode;
- was bracketed by `sha256sum -c gates/tree.gate.sha256`, which passed (exit 0, 451 of 451 OK) before and after.

## 1. R4, green on the hardened code

R4 runs inside every run below. Each `sbt check` printed `vanish` lines **only** from:
- R4, at `VanishingEntryWalkMechanismSpec.scala:71` and `:88`;
- the deliberate vanish in `VanishToleranceSpec.scala:178`.

**No `HADOOP-WALK-VANISHED` or other vanish line came from a real pipeline job.**

## 2. R1: 20 consecutive isolated passes (`gates/r1/`)

**The command:** a single sbt batch of 20 × `hadoop/testOnly scholarchain.adversarial.hadoop.DblpFinalizationBreachAdversarialSpec` (`r1/command.txt`).
- sbt batch mode stops at the first failing command.
- `SBT_TIMEOUT=3600` enforces the 60-minute bound.

**The result:**
- **Exit 0.** It ran from 09:30:02Z to 09:31:21Z.
- **20 of 20** suites reported `Tests: succeeded 2, failed 0`, with **0** `*** FAILED`.
- Each run showed the breach case at `outcome=BOUND_EXCEEDED exit=4` and the control case at `outcome=SUCCEEDED exit=0`.
- All 40 measure lines carry `fillError=None problem=None` and `vanishedAtSettle=0 vanishedAfterRun=0`.

## 3. Three consecutive `sbt check` runs, each alone

| Run | Start → end (UTC) | Exit | `*** FAILED` | `markTestRun` |
|---|---|---|---|---|
| `check-1` | 09:31:48 → 09:39:27 | **0** | 0 | contractTests 742, core 1486, core212 1486, **hadoop 1569**, sparkAnalytics 5, all Passed |
| `check-2` | 09:39:28 → 09:47:54 | **0** | 0 | the same |
| `check-3` | 09:47:54 → 09:54:35 | **0** | 0 | the same |

**The hadoop count.** It was 1542 at I6 and is now 1569. That is +28 new tests (`TolerantWalkSpec` 14, `VanishToleranceSpec` 12, R4 2), minus the 1 canceled.

**Canceled: 1 in every run.** The canceled test is `VanishToleranceSpec`, "an unreadable directory is rethrown, even under the vanishable root".
- It cancels because `offline-sbt.sh` keeps capabilities, so a mode-000 directory still opens (`04`; `gates/te3/capability-probe.out.txt`).
- **It is not live AccessDenied coverage.** Genuine I/O failures stay visible through:
  - the ENOTDIR and EISDIR tests;
  - the classifier test;
  - the direct visitor-callback test in `TolerantWalkSpec`.

**In every check,** the breach control showed `outcome=SUCCEEDED exit=0 … vanishedAtSettle=0 vanishedAfterRun=0`.

**The test marker.** `markTestRun` refreshed `.claude/.last-test-run` to `2026-11-06T09:54:34.538840299Z`, at `check-3`.

**The gate of record is met:**
- R4 is green;
- 20 consecutive isolated passes;
- 3 consecutive green `sbt check` runs, each alone.

No red run occurred, so no G-2 classification or re-attempt was needed.

## 4. S-1: one labelled stress run, **not a gate of record** (`gates/s1/`)

**Label:** "S-1: stress run, NOT a gate of record (D-J5; next-slice-4j 08 B-1, 11 L1)". It is the one approved exception to G-1, on the same pinned tree, after the gate-of-record runs.

**The setup:** `python3 -B -m unittest discover -s datasets/tests` was started, and 20 s later `sbt check` was started alongside it. The dataset suite's fixtures fail any attempt to touch the real `datasets/cache` (`datasets/tests/dblp_raw_fixtures.py:23`, `test_dblp_declarations.py:3`).

**The results:**
- **`sbt check`:** exit **0**, 0 `*** FAILED`. contractTests 742, core 1486, core212 1486, hadoop 1569, sparkAnalytics 5, all Passed. Canceled 1, the permission test. The control showed `SUCCEEDED`, with 0 vanished.
- **The dataset suite:** exit **0**, `Ran 1313 tests in 408.079s`, `OK`.
- **Timing:** 09:55:19Z → 10:02:35Z.
- **Afterwards:** the tree pins passed, `git status -- datasets` shows no change, and there is no stray `__pycache__` in tracked or untracked repository paths.

**The stress count:** one S-1 on one pinned tree. The approved limit is one per pinned tree, at most three in total.

## 5. Excluded files

The 626 excluded files are unchanged. `git status` untracked entries, outside `next-slice-4j/`, `phase-4j/` and the 4J-0 test files, equal `gates/pre/excluded-626.txt` exactly. The I6 raw log was not opened (D-J6).

## 6. Deviation by the orchestrator (recorded for the human)

**What happened.** After S-1, the orchestrator ran `find datasets -name __pycache__ -not -path 'datasets/cache*' -prune` to look for stray bytecode.
- The expression does **not** prune `datasets/cache`. So `find` descended through directory entries there, reading names and metadata only, no file contents.
- It printed nothing.

**Why it matters.** This is the same pattern that the orchestrator forbade the agents after hadoop-engineer's deviation (`02`). It falls under the order's "no dataset-cache access". `datasets/cache/orcid/` was already empty after I6.

**The check that replaced it:** `git status --porcelain --untracked-files=all -- datasets`, which reports 0 changes.

**No further filesystem walks under `datasets/` were made.**
