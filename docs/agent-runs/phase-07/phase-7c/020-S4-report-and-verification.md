# Record 020: S4 repair report (storage-engineer, R3-1 and R3-2) and orchestrator verification

## 1. S4 report (condensed by the orchestrator, not verbatim)

STATUS: COMPLETE. Received 2026-11-13.
- All edits used Edit only. No denial occurred.
- `PreWriteGuard.scala` is unchanged, and no edit was made under `tests/**`.

**R3-1: STORAGE.md, in the "Pre-write collision guard" section only.** A new paragraph says:
- The guard checks only what the plan names.
- The caller must pass every write the run will make: the whole `NeptuneLoadInput`, and every bound
  index with all of its documents.
- `graph = None` is the caller's declaration that the run writes no graph, and no graph element is
  then read.
- An empty plan returns Passed after zero reads.
- The production-orchestration work order must build the plan from the complete set of stage inputs.

**R3-2: `PreWriteGuardSpec.scala`, two new tests and a `RefusingLoader` stub.**
- **"R3-2 the guard returns InvalidPlan exactly when NeptuneGraphLoader.prepare is Left"**
  - Inputs: 2 valid inputs, and 6 invalid ones, each with a different cause:
    - a different policy revision;
    - a wrong researcher count;
    - a wrong isolated-researcher count;
    - a window that excludes the supporting works;
    - a chunk whose supporting work is not loaded;
    - a chunk whose derived-from node is not loaded.
  - Assertions:
    - For every invalid input, the guard returns exactly `InvalidPlan(problems.map("graph: " + _))`.
    - `prepare` makes zero port calls.
    - The guard makes zero reads and zero writes.
- **"R3-2 the guard refuses a stored record exactly when VectorLoader.load would not accept it"**
  - Inputs: 7 cases over a freshly seeded fake: absent, identical, other model, other configuration
    revision, same model with different content, foreign run, and missing runId.
  - Assertion: `guard.passed == (the loader outcome is Created or Unchanged)`.
  - Observed: absent and identical are accepted by both. The other 5 are refused by the guard and
    Rejected by the loader.

**Gates:**
- `scalafmtOnly`, and `storage/scalafmtCheckAll` with `storage/Test/scalafmtCheckAll`: exit 0.
- `PreWriteGuardSpec`: 27/27.
- `PreWriteGuardAdversarialSpec`: 31/31.
- `storage/test`: 515/515 in 42 suites.

**Risks the agent stated:**
- The equivalence tests catch drift only for the causes they exercise.
- R3-3 is carried forward.

## 2. Orchestrator verification

**Working tree:** the scope is unchanged, with only the four delta paths plus the evidence directory.
`STORAGE.md`: 95 lines added, 0 deleted, compared with HEAD.

**Hashes**, in `gates/S4/s4-files.sha256`:

| File | Hash | Compared with R3 |
|---|---|---|
| `PreWriteGuard.scala` | `0b382d0e…6da5` | Unchanged |
| `PreWriteGuardSpec.scala` | `2dcf5f6f…ad1e` | Changed (was `b0c0e8ba…84bc`) |
| `STORAGE.md` | `1465f4e3…038e` | Changed (was `aaf0fcef…203b`) |
| `PreWriteGuardAdversarialSpec.scala` | `a39f2940…ce75` | Unchanged |

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly` on both guard suites.
- Exit 0. 58 run, 58 succeeded (27 + 31). See `gates/S4/testOnly.log`.

**Next:** two reviewed files changed, so the review is refreshed as R4 on the new hashes.
