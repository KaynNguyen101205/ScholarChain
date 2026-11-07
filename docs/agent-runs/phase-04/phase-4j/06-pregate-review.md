# 4J-0 pre-gate review (code-reviewer, work order 4J-0-REVIEW-PREGATE): APPROVE; stored by the orchestrator

**Target:** the pinned 32-path delta (`gates/delta-paths.txt`, `gates/delta.pregate.diff`), at HEAD `c356db2`.

**Reviewer's report contract:**
- STATUS: COMPLETE.
- FILES CREATED: none, FILES MODIFIED: none.
- COMMANDS RUN: none (no shell; Read, Grep and Glob only).
- **It could not recompute the pins or run git.** Its scope check rests on the pinned diff and the path list.
- **Forbidden material:** it did not open the I6 raw log, `datasets/cache` or `~/.claude`. One oversized Grep result was auto-saved by the tool under `~/.claude/projects/.../tool-results/`. The reviewer did not read it.

## Confirmed by the reviewer

- **Assertion preservation:**
  - In the modules, the only statements removed are four `IllegalStateException("the run directory did not settle")` throws. They are consolidated into one shared throw (`PipelineTestSupport.scala:399-402`) with the same class, prefix, 120 s bound and `ScratchEmpty` criterion. The agreement check is stricter: entry for entry.
  - In `tests/**`, only the breach `:176` message changed. Its condition is unchanged.
  - Assertions whose subject is now tolerant cannot turn a real defect into a pass. Only post-SUCCEEDED cleanup targets under `hadoop-tmp` can vanish, and any vanish elsewhere throws.
- **The tolerance rule:**
  - only `NoSuchFileException` (bare, or wrapped) under the run's `hadoop-tmp`, or under a named `/tmp/hadoop`;
  - output, inputs and completions are never tolerated;
  - `AccessDeniedException`, ENOTDIR, EISDIR and plain `IOException` are rethrown;
  - every tolerance is counted.
- **The settle criteria:** `ScratchEmpty` is kept at every fill-time settle. `CleanupDone` is used only where no settle existed before, and it is sound against the `02` bytecode facts. Both are bounded at 120 s and fail loudly.
- **Coverage:** no bare walk, list or single-override `walkFileTree` remains over a live run directory, by the reviewer's own grep of both trees.
- **R4:**
  - it uses the same cleanup receiver;
  - it deletes only its own trees;
  - it is bounded;
  - green does not depend on the race;
  - its statements about the pre-fix result and I6 match `01`.
- **The permission deviation** (`04`) is acceptable. The ENOTDIR and EISDIR tests and the direct visitor test keep genuine I/O failures visible.
- **Scope:** only `modules/hadoop/src/test/**` and `tests/adversarial/hadoop/**`. No production code, `core`, `core212`, `spark`, build or `datasets/` reference.

## Findings and the orchestrator's disposition

| # | Severity | Finding | Disposition |
|---|---|---|---|
| 1 | LOW | Timing-dependent "it waited" assertions: `TolerantWalkSpec.scala:255-264` (500 ms) and `VanishToleranceSpec.scala:215-224` (300 ms) assert `attempts > 1`. A stall could make the gate red with nothing wrong | **Fix before the gate.** No gate-of-record run has started, so this uses no attempt under `10` C-3 or `11` I6. Owners: test-engineer (4J-0-TE-4) and hadoop-engineer (4J-0-HE-3), run one after the other. Make both deterministic with no wall-clock dependence |
| 2 | LOW | The R4 header says the cleanup "deletes the job's staging and local trees". The real post-SUCCEEDED deletes are the staging `<jobid>` directory and `<jobid>.xml` with its `.crc`. R4 deletes a superset | **Fix the wording** (TE-4). **`01` is qualified here:** R4's deleter uses the same *receiver and delete method* as the real cleanup, and deletes a *superset* of its targets. The mechanism shown (a concurrent `fullyDelete` under a bare `Files.walk`) holds for the staging delete (@361) |
| 3 | INFO | R4's inner walk loop has no time bound | Fix (TE-4) |
| 4 | INFO | The two helper families diverge on edge cases: inclusive or strict roots, copies, tolerant or strict reads after a settle. No defect is masked | Recorded as a later alignment item |
| 5 | INFO | The two sentinel checks have different scopes. Not a weakening | No change |
| 6 | INFO | `PipelineJobsSpec.scala:414-421` drops a directory that vanishes between the walk and `Files.isDirectory`, without counting it. This can only cause a false failure | Fix: count it (HE-3) |
| 7 | INFO | Gate records must say that "canceled 1" is the permission test (`VanishToleranceSpec:116`), canceled by kept capabilities under `offline-sbt.sh`, and **is not live AccessDenied coverage** | Applied in the gate records |
| 8 | INFO | The `tests/**` anonymous visitor has no direct test of a non-vanish `postVisitDirectory` error. It shares `tolerate` with the tested path. The module family tests both callbacks | Recorded residual (`04`) |
| 9 | INFO | Residual load risk: no real-job vanish has been observed yet; R4 adds load to the parallel, unforked suites; the fill-time `ScratchEmpty` settle keeps HEAD's exposure to leftover attempt files and would time out loudly at 120 s, as HEAD does | Recorded for the human |
