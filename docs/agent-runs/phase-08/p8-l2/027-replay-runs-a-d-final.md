# Record 027: Runs A-D replay on the final P8-L2 code (post-S12), and successor expectation

Executed by the orchestrator, 2026-11-13 20:39:48Z-20:40:50Z, on the post-S12 code. This is the code
pinned by record 028's manifest. Fresh state in `target/p8l2-runs/state-l2-final`. The runner is
`runs/run-abcd.sh`. Output is in `runs/abcd-l2-final/`, with hashes in `runs/abcd-l2-final.SHA256SUMS`
(29 entries; SHA-256 `8ec0caa4eb61999d390162c74f81bff53bd33098fcc428ec6247d6b71dc14526`).

The intermediate replay `runs/abcd-l2-s11/` was run on post-S11, pre-S12 code. It is superseded and
kept as history only.

## Counts and exits

These match the frozen values exactly:

| Run | Already current | Embedding calls | Vectors written | Rejected | Generations created | Selection changed | `metadataUpdated` | Exit |
|---|---|---|---|---|---|---|---|---|
| A | 0 | 5 | 5 | 0 | 5 | 5 | 0 | 0 |
| B | 5 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| C | 1 | 4 | 4 | 0 | 4 | 4 | 0 | 0 |
| D | 4 | 1 | 0 | 1 | 1 | 0 | 0 | 2 |

In all four runs, inputs, unique units and duplicates are 6, 5 and 1.

Queries:
- After C: config A is refused (exit 3) and config C is answered (exit 0).
- After D: config C is answered (exit 0) and config D is refused (exit 3).

## Original frozen expectation versus successor expectation

The original expectation in records 001 and 002/051 is preserved unchanged. It said that state is
byte-identical to record 051, excluding event logs.

- **Observed:** the file counts are equal (33, 41, 61 and 70). Every non-event file is byte-identical
  to record 051 except `runs/<rid>/report.json` for runs A, B, C and D. **Original byte identity is
  therefore not met for those four files, and it is not claimed.**
- **Successor expectation (record 016 section 6):** each report gains the additive count
  `"metadataUpdated":0`, once per counts object. Removing exactly those additions must reproduce the
  record 051 hashes.
- **Observed for the successor expectation:** each report contains `,"metadataUpdated":0}` exactly
  6 times. Replacing those 6 occurrences with `}` gives `53eb0351...`, `b75fea08...`, `e4fe14d1...`
  and `96e6dda4...` for A, B, C and D. These equal record 051's report hashes. **Met.**
- Every non-event file after run D is byte-identical to the first P8-L2 replay (record 008). The
  carried-metadata repair and the provenance-version rule change nothing on the fixture path. The
  fixture has no carried chunk with divergent metadata.
