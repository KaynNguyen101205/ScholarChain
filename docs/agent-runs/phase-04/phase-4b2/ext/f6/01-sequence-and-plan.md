# F6: current sequence and plan (orchestrator)

## Base

`main` at `fcdd3cfd...`. Staged 0. Unstaged: the two accepted 4B1 changes. `ext/gates/x3/x3-check.post.sha256` has SHA-256 `d58dab30...225e`, 194 paths, 194 of 194 OK. A fresh path-set snapshot equals it. Drift: none.

## Current sequence (read from source)

Citations are to `modules/hadoop/src/main/scala/scholarchain/hadoop/PipelineDriver.scala` (D) and `PublicationGate.scala` (G).

1. **Stage.** `finalizeRun` (D:818-) calls `PublicationWriter.stageRunCompletion` (G:377), which writes `_run-completion.json.tmp`. State becomes `STAGED_NOT_COMMITTED`.
2. **Final sample.** `watchdog.stop()`, then `watchdog.sample()`. A recorded breach is BOUND_EXCEEDED, with no commit.
3. **Outcome size.** `successOutcome` renders the success `run-outcome.json`. If the sample plus its bytes would pass the limit, the run is BOUND_EXCEEDED, with no commit.
4. **Commit.** `commitRunCompletion` (G:389) renames the staged file to `run-completion.json`. State becomes `COMMITTED`. **From here a concurrent `openPairs` can accept the pairs.**
5. **Post-commit verification.** `openPairs` re-reads the committed run. **A refusal returns `fail(...)`, which is FAILED, without revoking.** This is F6 path 1.
6. **Final sample in `execute`.** `execute` (D:1073-) stops the watchdog and takes a final sample. It revokes only when the watchdog has seen a breach, and only if no decision was already made. A FAILED decision from step 5 is not revoked.
7. **Outcome write.** On success, `PublicationIo.writeAtomically(run-outcome.json)` (G:129) runs with no `try`. An exception escapes `DblpPipeline.run` with the commit in place. This is F6 path 2. On failure, `writeFailureOutcome` uses the same writer, also unguarded.
8. **Revocation.** `revokeRunCompletion` (G:400) renames `run-completion.json` to `_run-completion.json.revoked` and keeps the bytes. It returns `None` when the target is missing, the revoked name already exists, or the rename fails. Its caller then keeps the state unchanged, so a failed revocation is reported only as "withdrawn to nothing", never as a distinct failure.

**Inherent window.** Between step 4 and any revocation, a concurrent reader may accept the pairs. A crash in that window leaves the commit in place. Later revocation cannot undo what a reader already read.

## Deterministic fault injection available without production changes

`PipelineSeams.control` lets a J08 `JobControl` wrapper act in `succeeded`, the driver's last call before its final job check. Nothing between that call and the commit reads J01's part files: J08 publication checks only J08.

- **Transient gate failure after the commit.** In `succeeded`, rename one J01 part file aside. The run stages and commits. The post-commit `openPairs` then refuses with `MISSING_FILE`. After the run, the test renames the file back, so the fault is removed, and calls a fresh `openPairs`.
- **Outcome-write exception after the commit.** In `succeeded`, create a non-empty directory at `run-outcome.json`. `writeAtomically` then throws "refusing to replace". The test removes the blocker after the run by renaming it aside, not by deletion, and calls a fresh `openPairs`.
- **Revocation failure.** Pre-create `_run-completion.json.revoked`, combined with the gate fault. `revokeRunCompletion` then returns `None` deterministically.

These are suggestions to test-engineer, not requirements on its design.

## Route

1. test-engineer: exposing regressions (`02`), retained failing.
2. hadoop-engineer: repair, module tests, documentation.
3. The final integrated check.
4. Orchestrator: two cited sample runs in fresh directories.
5. code-reviewer: read-only review.
6. Orchestrator: dispositions and archive.
