# EXT repair: dispositions and refreshed handoff (orchestrator)

**No human acceptance of 4B2 exists.** Nothing was staged or committed. Phase 4 is not complete. G1 and G2 stay open. J02 to J06 and J09 were not started. Earlier reports, including APPROVE `../18`, are unchanged; review `09` is appended.

## Finding dispositions

| ID | Source | Severity | Disposition | Evidence |
|---|---|---|---|---|
| EXT-1 | External review | Defect | **Closed.** The commit point is the atomic rename of `_run-completion.json.tmp` to `run-completion.json`. Before it: a final joined sample, sticky breach refusal, and the exact outcome bytes counted. After it: a breach revokes by rename. Failed output is kept | `03` (exposed), `05`, `07`, `09` |
| EXT-2 | External review | Defect | **Closed.** Strict member validation for `inputs`, `files` and `jobs`; one invalid member refuses the manifest; valid empty arrays kept | `03` (exposed), `05`, `09` |
| JOBS.md read count | Handoff `../handoff/01` section 5 | Doc | **Closed.** Four reads, with deadline coverage | `05`, `09` decision 4 |
| Settle-order flake | `05` risk | Test reliability | **Closed** by test-engineer (`06`, `07`) | `07`, `09` decision 3 |
| F1 to F4 | Review `../12` | Previously closed | **No regression**, files hash-identical | `09` decision 6 |
| F5 | Review `../18` | Low | **Carried**, unchanged; the order allowed touching it only if a repair required it | `09` decision 6 |
| F6 | Review `09` | Low, non-blocking | **Carried, not repaired.** This order authorized EXT-1 and EXT-2 only. After a commit, a FAILED decision from the post-commit gate check, or an exception while writing the success outcome, leaves `run-completion.json` committed. A later `openPairs` could then accept the pairs if the cause was transient. Owner: hadoop-engineer. Needs a human decision | `09` |

## Results

**Exposing evidence, before the repair (`gates/x1`, `raw/x1`):** focused run `exit=1`, pre and post identical (`f72f0870...57aa`). 11 passed, 4 failed: EXT-1 reported SUCCEEDED with 1,016 bytes of overshoot, and EXT-2 accepted 13 + 13 + 8 invalid manifests.

**Repair gates:**
- `x2-check`: `exit=1`, a flaky new module test. Recorded and superseded.
- `x2-check-2`: `exit=0`, hadoop 561.

**Final integrated check `x3-check` (`gates/x3`, `raw/x3`):**
- `exit=0`; pre and post identical; snapshot `d58dab303cef123f78d5055959c26bb86230a4a6e0d227b9bf9fd5004143225e`; 194 paths.
- contractTests 541, core 1052, core212 1052, hadoop 561, sparkAnalytics 5; 0 FAILED, warn or error lines.

**EXT-1 measurements in x3:**

| | Breach case | Control |
|---|---|---|
| At the last job check | 4,194,240 | 3,145,728 |
| Final sample, before commit | 4,195,320 | 3,146,808 |
| Outcome | BOUND_EXCEEDED, exit 4 | SUCCEEDED, exit 0 |
| Pairs | Not published; run completion staged, not committed | Published; peak 3,150,984 = final total |

**Cited sample runs (`gates/final-runs-3`, `raw/final-runs-3`):** fresh directories, inside an empty network namespace, after the last source change. Pre and post snapshots equal x3's.

| | Real | Fixture |
|---|---|---|
| Outcome | SUCCEEDED, exit 0 | SUCCEEDED, exit 0 |
| Works, DOI | 10, 5 | 4, 0 |
| Mentions, teams | 25, 10 | 8, 4 |
| Pairs = budget | 38 | 5 |
| Rejects, conflicts | 0, 0 | 2, 0 |
| `runCompletion` | COMMITTED | COMMITTED |
| Listed files verified | 18 of 18 | 16 of 16 |

**Source change against the human-reviewed 4B2 package (t2):**
- 9 paths: `PipelineDriver.scala`, `PublicationGate.scala`, `JOBS.md`, `HadoopTestWiringSpec.scala`, and 4 new test files.
- No core, build, ledger, hook or marker change.
- The 4B1 pin still differs only in the two known files.

## Residues, unchanged

`/tmp/hadoop` (139 entries), the six repository-root trees (109 directories), the stray `.pyc`, `~/.java/.userPrefs`. Nothing was deleted.

## Remaining limitations

- Everything in `../19-acceptance-package.md` section 8.
- F5 and F6.
- The `execute` revoke path is verified by reading and by a unit test of the rename, not end to end.
- A failed run's `run-outcome.json` and writes by outside processes are not covered by the size limit, as JOBS.md states.
