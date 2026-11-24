# Record 026: fixture Runs A-D and query checks on the final code (expected versus observed)

Executed by the orchestrator on 2026-11-13 13:36:46Z-13:37:41Z, after the final integrated check
(record 027, marker 07:35:20 CST) and with no source change since. Category: **synthetic fixture
evidence only**. Real-data local results: NOT RUN. Real AWS integrated results: NOT RUN.

- Tree: branch `phase-08-embedding-local`, HEAD `234cc8c` plus the uncommitted P8-L1 changes
  (P8-B1, S1, S2, S3, R1, R2, T1, T2). Not committed.
- Fixture `p8-l1-fixture-v1` SHA-256 `9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2`.
- Fresh state directory `target/p8l1-runs/state-final`; same runner as record 011
  (`runs/abcd-final/run-abcd.sh`); one `sbt` process per step; load average 2.27 at start.
- Evidence: `runs/abcd-final/` (`<step>.cmd.txt`, `.out.txt`, `.exit`, `run-<X>.summary.json`,
  `state-after-run-<X>.sha256.txt`, `timeline.txt`); hashes in `runs/abcd-final.SHA256SUMS`
  (25 entries).

## Counts: expected (record 002, frozen) versus observed (final code)

| Count | A exp/obs | B exp/obs | C exp/obs | D exp/obs |
|---|---|---|---|---|
| input units | 6 / 6 | 6 / 6 | 6 / 6 | 6 / 6 |
| unique units | 5 / 5 | 5 / 5 | 5 / 5 | 5 / 5 |
| duplicate inputs | 1 / 1 | 1 / 1 | 1 / 1 | 1 / 1 |
| already current | 0 / 0 | 5 / 5 | 1 / 1 | 4 / 4 |
| embedding calls (units sent) | 5 / 5 | 0 / 0 | 4 / 4 | 1 / 1 |
| vectors written | 5 / 5 | 0 / 0 | 4 / 4 | 0 / 0 |
| rejected | 0 / 0 | 0 / 0 | 0 / 0 | 1 / 1 |
| generations created | 5 / 5 | 0 / 0 | 4 / 4 | 1 / 1 |
| selected generation changed | 5 / 5 | 0 / 0 | 4 / 4 | 0 / 0 |
| process exit | 0 / 0 | 0 / 0 | 0 / 0 | non-zero / 2 |

Supplementary counts (`reusedVectors`, `revisionsRetired`, `absentFromInput`): 0 in every run.
`provider` in every summary: `fake`. Run D rejection: `researcher-profile-v1`,
`chk1:9ba6c95d1d05343487b7d0603f550b04`, `dimension-mismatch`, `expected dimension 8, got 16`,
`permanent`, attempts 1.

## Invariants

| Invariant | Observed | Result |
|---|---|---|
| Run B leaves Run A state byte-identical; zero calls, zero writes | No Run A file changed; only B's event log and run directory added | holds |
| Keys and text hashes identical in every run | Identical (index, key, revision) triples in A-D; identical to the pre-repair run of record 011 | holds |
| Run C: topic index keeps Run A generation; four changed indexes swap; Run A generations kept; 9 generations | Only the four `selected.json` files changed; topic selected `efp1-17dabe15...`; `generation.json` count 9 | holds |
| Run D: researcher-profile stays on Run C generation; failed generation retained, not selectable; 10 generations | No pre-D file changed; fake-hash-c `selectable=false`; count 10 | holds |
| Query after C with A refused | exit 3, `fingerprint-mismatch` | holds |
| Query after C with C: unit 1 top-1 | exit 0, `chk1:9ba6c95d1d05343487b7d0603f550b04`, semantic context `dropped: []` | holds |
| Query after D with C / with D | exit 0 unit 1 top-1 / exit 3 `fingerprint-mismatch` | holds |

State files: 34, 42, 62, 71 after A, B, C, D (same as record 011).

## Conclusion

The final code reproduces every frozen expectation and invariant. This is fake-contract evidence for
the local seam: not semantic quality, not real data, not AWS.
