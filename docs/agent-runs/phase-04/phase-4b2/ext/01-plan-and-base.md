# EXT repair plan and base verification (orchestrator)

## Base, verified before any edit

`main` at `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d`. Staged 0. Unstaged: the two accepted 4B1 changes. `gates/t2/t2-check.post.sha256` has SHA-256 `3162ccef223c04ee2ee67201a5276e8ab3df1c7adaa4cbf8ff53363cc8c50f80`, and 190 of 190 hashes are OK. A fresh path-set snapshot equals it. Drift: none.

## Findings confirmed in source

**EXT-1** (`modules/hadoop/src/main/scala/scholarchain/hadoop/PipelineDriver.scala`):
- `runJob`, lines 535-546: the last watchdog check comes after the job succeeds.
- `publish` (551-) writes `job-completion.json` after that check.
- `finalizeRun` (801-821) writes `run-completion.json` by atomic rename, then verifies through `openPairs`.
- `execute`, lines 992-999: `watchdog.sample()` runs in `finally`, but `published = stop.isEmpty` ignores `watchdog.breached`. `writeOutcome` then writes `run-outcome.json`.

So bytes written after J08's last check are never judged, and an observed breach can coexist with SUCCEEDED and a committed run completion.

**EXT-2** (`modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala`):
- `JobCompletionCodec.entries`, lines 186-195: `items.collect { case WireValue.WObject(entry) => ... }` drops any non-object member silently.
- `jobDigests`, lines 401-408: the same pattern for run-completion `jobs`, and `getOrElse("")` for missing members.

## Route

1. **test-engineer** writes the exposing regressions first, in `tests/adversarial/hadoop/**`, and retains failing results under a hash-bracketed focused run.
2. **hadoop-engineer** repairs EXT-1, EXT-2 and the stale JOBS.md read-count statement, in `modules/hadoop/**`, and runs the integrated check.
3. **Orchestrator** runs the two cited sample runs in fresh directories after the source is stable.
4. **code-reviewer** reviews read-only.
5. **Orchestrator** refreshes the archive.

No core, build, ledger or constitution change. F5 is carried unless a repair must touch those tests.

## Deterministic EXT-1 trigger

The available public seam allows a deterministic trigger without a sleep. In `runJob`, the driver calls `control.succeeded` immediately before `watchdog.sample()`. A test `JobControl` wrapper, applied to J08 only, can measure the run directory inside `succeeded` and write a filler file. The filler brings the total to exactly `maxWorkDirBytes - k`, where `k` is smaller than the metadata that finalization will write. The final job check then sees no breach, and finalization's own writes cross the limit.

This is a recommendation to test-engineer, not a requirement on its design.
