# 4J-0, the hadoop-engineer module-local hardening (4J-0-HE-2); stored by the orchestrator, key results verified

**Report contract:**
- STATUS: COMPLETE;
- FILES MODIFIED: 10 under `modules/hadoop/src/test/**`;
- FILES CREATED: `TolerantWalkSpec.scala` (SHA-256 `e83957f3…2688`).

**Evidence:** `gates/he2/`, copied from `modules/hadoop/target/4j0/he2/`.

## Verified by the orchestrator

**The focused run:**
- **Command:** `offline-sbt.sh "hadoop/testOnly <21 suites>"`.
- **Exit:** 0.
- **Counts:** `Suites: completed 21, aborted 0`; `Tests: succeeded 233, failed 0, canceled 0`. No `*** FAILED` line.
- **The suites run:** every spec that calls `copyTree`, `copyRun`, `regularFiles`, `settledRun`, `walkTolerant` or `allRunText`, including all 8 changed specs.
- **Vanishes:** no `HADOOP-WALK-VANISHED` line came from a pipeline-backed spec.

**The pins:**
- `he2/after.sha256`: 11 of 11 OK.
- test-engineer's `te3/tree.after.sha256`: 21 of 21 OK. The two orders did not touch each other's files.

**Scope:** no change under `modules/hadoop/src/main`, `modules/core`, `modules/spark`, `project`, `build.sbt` or `.claude`.

## What changed (from the agent's report)

**H1, in `PipelineTestSupport`:**
- **The tolerance rule.** Only a `NoSuchFileException`, bare or wrapped, is counted, and only for a path strictly below a `hadoop-tmp` at, below or above the walked root, or strictly below `/tmp/hadoop` when the root is there. Everything else is rethrown.
- **The helpers:** `walkTolerant` and `scanTolerant`, a tolerant `regularFiles`, a tolerant `copyTree`, and `settledRun(runDir, settle, 120 s)`.
- **Reporting:** a `HADOOP-WALK-VANISHED op=… site=… count=…` line.

**The settle criterion, chosen per site:**
- **`ScratchEmpty`, "no regular file under scratch",** is kept **only** at E1, the four finalization specs' fill-time settle. That is the only place HEAD already required it, and their byte arithmetic depends on it.
- **`CleanupDone`, test-engineer's criterion,** is used at E2, E5 and E6, which had no settle before. The argument is in `04`, and it rests on the `02` bytecode facts.

**The per-site changes:**

| Site | Change |
|---|---|
| E1 | the settle |
| E2 | post-run totals |
| E3 | diagnostics |
| E4 | `directories` |
| E5 | snapshots in `PipelineBoundsSpec`, `IdentifierPostCommitWithdrawalSpec` and `CrossrefDownstreamRefusalSpec.digest` |
| E6 | `allRunText` |
| `copyTree` | its 23 call sites |

The output-rooted helpers are covered by the tolerant `regularFiles`, which still rethrows a vanish there.

**`TolerantWalkSpec`, 12 tests.** They cover:
- static-tree equivalence with `Files.walk`;
- the classifier;
- a missing root;
- a real mid-walk deletion: counted under scratch, rethrown under output;
- ENOTDIR rethrown with no permissions needed;
- direct visitor callbacks, which rethrow `AccessDeniedException` and plain `IOException`;
- the `pendingCleanup` classification;
- settling at once, settling after a wait (deleted with `LocalFileSystem.delete(dir, true)`), and "did not settle" at a 1 s bound;
- `copyTree` identity and tolerance.

**Assertions** (`gates/he2/assertions.txt`):
- Every HEAD assertion statement is present and text-identical: 0 removed, 0 changed.
- **One consolidation, for review:** the four finalization specs each lost one `throw new IllegalStateException("the run directory did not settle")` failure path. They are replaced by one shared throw in `settledRun`, with the same class, the same message prefix and the same 120 s bound.

**Risks stated by the agent:**
- the tolerance rule matches any `hadoop-tmp`, including copies;
- `TolerantWalkSpec` test 4 relies on glibc `readdir` buffering;
- test 9 is timing-based, with a 500 ms delay and a 30 s bound;
- the entry-for-entry settle agreement is stricter than HEAD's equal-sum check;
- `copyTree` may leave an empty directory if a source directory vanishes;
- no vanish was observed in a real job in this run.

## The combined 4J-0 delta (pinned before the gate)

- **Paths:** 32, in `gates/delta-paths.txt`. 28 tracked files are modified (18 under `tests/**` and 10 under `modules/hadoop/src/test/**`), and 4 are new (3 under `tests/**` and `TolerantWalkSpec`).
- **Pins:**
  - `gates/delta.pregate.sha256` (per file);
  - `gates/delta.pregate.diff` (the tracked diff);
  - `gates/tree.pregate.sha256` (every non-ignored file under `modules`, `tests`, `project` and `build.sbt`).
- **Next:** the pre-gate code-reviewer review of this delta. Then the gate-of-record runs on this tree, if it is approved unchanged (`08` B-1, `10` C-3).
