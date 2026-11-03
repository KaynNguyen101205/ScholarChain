# State and hash reconciliation

Observed by the orchestrator on 2026-11-02, read-only. No test or sbt command ran for this handoff.

## Repository state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d`, as expected |
| Local `origin/main` | The same commit. Not fetched, so this says nothing about the remote |
| Staged | 0 |
| Unstaged | 2: `build.sbt`, `modules/core/src/test/resources/domain/README.md` |
| Untracked outside evidence | 18: 17 implementation or test files, plus the stray `.pyc` |
| Stash | 0 |
| Evidence tree before this handoff | 76 files, all untracked |

## Inventories

| Inventory | Created | Paths | Covers | Does not cover |
|---|---|---|---|---|
| `raw/integrated/03-changed-files.sha256` | 17:16:19 | 18 | The authored delta after repair R2, before F1 | The later F1 and N1 test changes |
| `raw/integrated/07-changed-files-final.sha256` | 17:38:21 | 19 | The authored delta after F1, before N1 | The N1 spec change |
| `raw/integrated/08-changed-files-final-2.sha256` | 17:47:35 | 19 | The authored delta after N1, the last source state | Evidence, handoff notes, compiled output, the stray `.pyc`, unchanged context, `/tmp` |

All three exclude `docs/agent-runs/phase-04/**` and `__pycache__`. Earlier inventories are history and stay unchanged.

## Comparison with the current bytes

- `sha256sum -c` on `08`: 19 of 19 OK.
- The live changed-path set, built from `git diff` and untracked files, excluding evidence and `__pycache__`, equals the path set of `08`.
- Drift: none.

## Association with the final successful integrated gate

The final successful integrated gate is the `check` in `raw/review-repair-2/gate3-check.out.txt`, exit 0, completed at 17:46:37.

**No snapshot was taken before that gate.** `08` was created 58 seconds after it finished. So `08` is a post-gate inventory. The link to the gate is:

| Fact | Time |
|---|---|
| Newest source mtime in `08`, `SpikeScratchContainmentSpec.scala` | 17:45:06.79 |
| Gate 2 focused test log finished | 17:45:44 |
| First check step completed in the gate 3 log | 17:46:06 |
| Gate 3 finished, marker written | 17:46:37.43 |
| `08` created | 17:47:35.16 |

No file in `08` has an mtime after gate 3 began, and the live bytes equal `08` now. This is strong but indirect: it rests on file times, not on a hash recorded by the gate. The check log itself contains no source hash. The same association was reported by the reviewer, which did not recompute hashes.

## Evidence integrity

Each archived log was compared with its original under `modules/hadoop/target/`: 36 files across 5 sets, 0 differences. `cp` reset the archived copies' mtimes, so the times above come from the originals and from the log text.

`10` and `12` were edited by the orchestrator, as recorded in `22`. `19` to `22` are newer than `08` and are not implementation files.

## Corrections to the orchestrator's 4B1 final report

1. **Spike provenance.** The report listed the 13-of-13 run under what the spike proved, without saying that the run predates the final source. `job_local243265165_0001` ran at 16:46:47. `LocalJobSpike.scala` was changed afterwards, by a comment edit and by repair R2 at 17:13:04, and `main` was not rerun. The final `check` does run the real job through the tests. The specific job ID and counter listing come from an earlier source state.
2. **Cleanup advice.** The report suggested two recursive deletions. That advice is withdrawn. Use `03-cleanup-proposal.md`.
