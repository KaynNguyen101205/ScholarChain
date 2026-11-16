# Record 16: resume after the workstation restart, and re-freeze (orchestrator)

LIVE reads, 2026-11-16.

## Checkpoint after the restart

| Item | Value |
|---|---|
| Branch | `phase-06-integration-local` |
| HEAD | `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4` |
| Index | empty |
| Active jobs | No sbt or java process; the only pgrep hit was the check itself |
| `integration-01/commit.txt` | `512d87f5…a1d4`, unchanged and untracked |
| Last record before the restart | 15, the SP-G4-3 order. The SP-G4-3 agent was stopped by the restart before handing back. |
| Worktree delta | 21 files = the 19 frozen in record 11 (still 19/19 OK) plus `GraphAlgorithms.scala` (modified) and `DeepIterationSpec.scala` (new) |

## SP-G4-3 state found on disk (`modules/spark/target/phase06-int/g4/`; copied to `logs/g4-iter/`)

| Log | Content | Exit and result |
|---|---|---|
| 30 | Regression test on the unfixed bytes | 1, expected failure |
| 31 | Same test, fixed | 0, 6/6 |
| 32 | Fix reverted (mutation) | 1, expected failure |
| 33, 34, 35 | Fixture runs: pre, post, post2 | 0 each |
| 36-1, 36-2, 36-3 | Row comparison | 36-3 printed the comparison |
| 37 | Gate | Tests 470/0/3, but format failed. Superseded. |
| 38 | Format | 0 |
| 39 | Gate | Interrupted by the restart. No result. Not counted. |
| **40** | `40-gate-3-teoNZT.log`, SHA-256 `d4b4696033bec8e6550afade24da4eeb62afb98d752d427b0b99ac426c820918` | **EXIT 0.** Boundary clean. 32 suites, 470 passed, 0 failed, 3 canceled (the historical guards). Format passed. Ran 2026-11-15 22:25–23:17. |

- **Gate 40 covers the current bytes:** no file under `modules/spark/src` or `tests/adversarial/spark/src` is newer than its start.
- **The repair report is incomplete:** `sp-g4-iteration-repair-report.md` still has placeholders (STATUS, GATE, hashes). It is routed back to spark-engineer to finish (record 17).

## Byte-identity: the exact owner decision needed

Record 15 item 4 required results that are "byte-for-byte the same as before on every existing fixture and on the S2 runs".

**Measured** (`logs/g4-iter/content-compare.txt`, `manifest-compare.txt`):
- **Rows:** identical rows in identical order, pre-fix against post-fix, for core 47/47, w7 48/48 and S2 46/46 part files. The same holds post against post2.
- **Manifest:** all algorithm and shuffle-evidence fields are identical.
- **Raw Parquet bytes:** they differ even between two runs of the SAME code (post against post2: 45 of 47 core files differ by a few swapped bytes). Raw byte identity was never a property of these runs, before or after the repair.

**Decision needed from the owner:** accept "identical output rows and row order, identical row counts, invariants, algorithm iteration counts and shuffle evidence" as satisfying record 15 item 4. This is in place of raw Parquet byte identity, which is not reproducible even without any code change.

**Use until decided:** none of the following relies on raw byte identity, because no pre-fix cohort output exists to compare against:
- the cohort graph runs;
- R4;
- the independent review.

Acceptance of the SP-G4-3 repair does rely on it, so it is held for this decision.

## Re-freeze

- **Pin file:** `16-g4-refrozen-files.sha256`, 21 files, SHA-256 `6218336e82b303504c209687dc6e7a3a8035f3da7636a8260b6db090ba210d8b`.
- **Diff against HEAD:** `16-g4-refrozen.diff`, SHA-256 `1da1a388391f995e46a68f5ec7378001c7a692126a7fc803aeb38ecd452e22bf`.
- **New compared with record 11:**
  - `GraphAlgorithms.scala`: `0739d8b50541eab9acccb7bb226811d2abe34729264949f4aea41c120c423fc5`. At HEAD it was `c71c0fbb…1f1c`.
  - `DeepIterationSpec.scala`: `eafc645ed6ce151158c0808c2697465057fc6cf9650d7d522fe0680b7cab50b4`.
- **Next:** CR-G4-3 (independent read-only review of the repair), then SP-G4-2 attempt 2 (B2 and 4e graph runs plus R4) on these 21 bytes.
