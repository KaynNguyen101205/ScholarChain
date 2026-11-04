# 4F: the s2c-check-2 gate and the comparator fixture rule (orchestrator, observed)

## s2c-check-2: the full `sbt check` on the tree after 2c, T2 and T1

Copied to `gates/s2c-check-2/`. This answers `37` finding 1.

| Check | Result |
|---|---|
| Command | `offline-sbt.sh check` |
| `exit` | **0** |
| markTestRun | contractTests 709, core 1461, core212 1461, hadoop 1175, sparkAnalytics 5, and 0 for each of entityResolution, rag, services and storage. All Passed |
| Hash bracket | 476 paths, **identical=yes**, snapshot `6ab782a8b7eb0a39d2ff2b1a5295fac39f5a71e515b23ddd6f051678d641f028` |
| Pin differences | the same 3 known lines |

The first run, `gates/s2c-check/`, is kept. Its bracket was identical=NO because of the 6 concurrent T1 additions, and it is superseded by this run.

## The comparator fixture rule (`22` §7 row 5)

**Tool:** `tools/compare-regression-runs-v2.py`, SHA-256 `8ebe57426bdcf705c4bd146955ceadea312a42373baed39e21c907ad7e39fae6`. Before this step it was `53b22a75…`.

**What changed:**
- A new `--fixture-runs` / `--fixture-expected` mode that implements `24` A-5 rules 1-8, as amended by `26` B-1 and B-3, and `27`.
- The ruling on OQ-T1-1 in `35`, tightened: only MAP_OUTPUT_BYTES, MAP_OUTPUT_MATERIALIZED_BYTES, REDUCE_SHUFFLE_BYTES, SPILLED_RECORDS and FileInputFormatCounter BYTES_READ are masked, and the masked list is printed. Every other framework counter must be equal, or must match the record counts in the expected file.
- The per-line check of rule B was moved into `check_pair`, and JSON comparison into `compare_docs`. The logic of both is unchanged.
- The docstring documents the rule.

**Regression proof for the existing paths:** `selftest-compare-v2.py`, unchanged (`888be93d…`), was re-run against the 4E baseline in `modules/hadoop/target/4f/selftest-compare-v2-5`:
- T0-T6b all AS EXPECTED, "selftest PASSED", exit 0;
- each case's output is **byte-identical** to the accepted run `-4`;
- the outputs are copied to `gates/selftest-compare-v2/selftest-compare-v2-5/`.

**Fixture self-test:** the new `tools/selftest-compare-v2-fixture.py` (`deddf197…`).
- It runs on `modules/hadoop/target/4f/baseline` (fixture-r1 and fixture-r2, with their `.crc` files) and test-engineer's `dblp-types-fixture.expected.json` (`f58f4fea…`), in `modules/hadoop/target/4f/selftest-fixture-1`.
- Result: **12 of 12 AS EXPECTED, "fixture selftest PASSED", exit 0**. The outputs are in `gates/selftest-compare-v2-fixture/`.

Each case's problem lines were read to confirm it was caught for the intended reason:

| Case | Mutation | Problems | Caught by |
|---|---|---|---|
| F0 | simulated after tree | 0 | — |
| F1 | changed baseline works line | 2 | baseline line unmatched, plus 1 unexpected extra |
| F2 | missing baseline mentions line | 1 | baseline line unmatched |
| F3 | two baseline works lines swapped | 2 | out of order, plus 1 unexpected |
| F4 | stray extra works line | 1 | 1 unexpected in the multiset |
| F5 | missing expected J07 stats line | 1 | 1 expected but absent |
| F6 | MENTIONS one too high | 1 | counter 8→13, expected 8→12 |
| F7 | works part changed, listing not updated | 9 | hash binding, `.crc`, size and content |
| F8 | fixture-r1 runId altered in the expected file | 2 | REFUSED: no entry for that runId, and an entry that matches no tree |
| F9 | one more entry in the expected file | 1 | REFUSED: an entry that matches no tree |
| F10 | venues part removed | 4 | a non-enumerated output disappeared |
| F11 | rejects output kept | 1 | a disappearing output is still present |

**Limit.** F0 places the extra lines in `part-r-00000`, so different placement across reducers is not simulated. The rule matches a multiset across parts by construction, and placement is exercised by the real fixture-r2 after-run.
