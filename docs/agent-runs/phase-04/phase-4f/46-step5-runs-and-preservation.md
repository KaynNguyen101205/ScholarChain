# 4F step 5: the k=2000 runs, the P3 and demo after-runs, the preservation comparisons, and comparator corrections (orchestrator, observed)

Every run is on the working tree after step 3 R1, and production code is final. Each bracket is identical=yes with snapshot `790accb92da1201320087cd5ec6344f0a46127a873dd5800ea28bc1463bed3d3`, the same as s3-2. Step 4 changes only `tests/**`.

## The k=2000 runs (`tools/k-runs.sh krun-2000`, `gates/krun-2000/`)

**Input:** the re-cut, SHA-256 `2b96c739…3c634ece`, which matches A-9. It was cut by dataset-engineer under order 4F-DATASET-RECUT-2; the order and report are recorded in `44a` (correction after `50` finding 1).

| Run | Exit | Outcome | Duration (wall) | Peak | Teams | Max team | Largest expansion | Pairs | maxGroupDistinctValues |
|---|---|---|---|---|---|---|---|---|---|
| k2000-r1 | 0 | SUCCEEDED | 13.46 s (14.34 s) | 76,669,539 B (73.1 MiB) | 12,027 | 37 | 666 | 32,287 | 2 |
| k2000-r2 | 0 | SUCCEEDED | 9.03 s (9.89 s) | 76,671,091 B (73.1 MiB) | 12,027 | 37 | 666 | 32,287 | 2 |

**`tools/k-run-report.py --expect-r1-r2`: 51 of 51 PASS, "k-run report PASSED"**, exit 0:
- **R=1 and R=2 output multisets are equal**, with the run ID masked. This is C3.
- Evidence class REAL_RAW_EXTRACT and policy `dblp-slice-v2` in both runs.
- **The count check against `18` is exact:**

  | Check | Value |
  |---|---|
  | INPUT and ACCEPTED | 12,027 (REJECTED absent) |
  | MENTIONS | 21,387 |
  | EMITTED_PAIR = stats sum | 32,287 |
  | Maximum team size | 37 |
  | oversize-teams | 0 |
  | EDITOR_ONLY_WORKS | 1,673 |
  | Authored works | 9,248 |
  | Per type, RECORD_TYPE_* and works by `recordType` | 2,000 each, mastersthesis 27 |

**Also reported:**
- Zero-author works 2,779, of which 1,673 are editor-only.
- Reject reasons: none.
- Venue groups:
  - 423 groups, maximum 2,001;
  - **2 groups have more than 1,024 records** (`18` predicted 2). Within them, maxGroupDistinctValues is 2, so `maxGroupValues` (1,024 **distinct** values) is not approached;
  - VENUE_NAME_VARIANT 5.
- Largest works line: 23,984 B.
- **New counters:**

  | Counter | Value |
  |---|---|
  | EDITOR_NAMES | 5,107 |
  | SCHOOL_ELEMENTS | 2,036 |
  | PUBLISHER_ELEMENTS | 4,208 |
  | SERIES_ELEMENTS | 3,116 |
  | CROSSREF_ELEMENTS | 3,469 |
  | REL_ELEMENTS | 0 |
  | VENUE_ELEMENT_NOT_SOURCE | 528 |

- **Other J01 counters:**

  | Counter | Value |
  |---|---|
  | UNMAPPED_CHILD_ELEMENT | 37,628 |
  | UNMAPPED_ATTRIBUTE | 18,410 |
  | AUTHOR_ORCID_ASSERTIONS | 4,630 |
  | DOI_POPULATED | 7,571 |
  | MULTI_DOI_WORK | 1,113 |
  | DOI_NOT_SHAPED | 3,343 |
  | LINK_VALUES_INSPECTED | 22,639 |

**Bounds:** every R4 bound held. Peak was 73.1 of 256 MiB, input 5.66 of 32 MiB, largest record within 1 MiB, pairs 32,287 of 1,000,000, and each job ran well under 180 s. There was no REFUSED, BOUND_EXCEEDED or INTEGRITY outcome, so **the stop rule did not fire**. The prediction was about 71.3 MiB and 18.3 s.

## The P3 and demo after-runs

| Run set | Directory | Result | Bracket |
|---|---|---|---|
| `tools/regression-runs.sh after` | `gates/p3-after/` | real-r1/r2, fixture-r1/r2, openalex-r1/r2 and identifier-r1/r2 all exit 0 | identical=yes |
| `tools/candidate-demo.sh demo-after` | `gates/p3-demo-after/` | dblp, source, identifier, candidate-a, candidate-a-r1 and candidate-b all exit 0 | identical=yes |

The repo-root and `/tmp/hadoop` listings are kept in the gate copies.

## Preservation comparisons (`gates/p3-compare/`)

**The P3 comparison** is `p3-compare-3`. **Exit 0, problems=0**, compared files=228, verified upstream bindings=48.
- real-r1/r2 and identifier-r1/r2 differ only in the label at the enumerated fields.
- openalex-r1/r2 are byte-identical.
- **fixture-r1/r2 pass the fixture rule** against test-engineer's independent `dblp-types-fixture.expected.json` (`f58f4fea…`). That covers:
  - the baseline lines, kept in order;
  - exactly the expected extra lines per named output, including the stats lines;
  - `rejects` gone;
  - every counter delta, including the record-count framework counters;
  - teams 4→6 and pairBudget 5→7;
  - the run-ID binding.
- Masked framework counters on the fixture runs: MAP_OUTPUT_BYTES, MAP_OUTPUT_MATERIALIZED_BYTES, REDUCE_SHUFFLE_BYTES, SPILLED_RECORDS and FileInputFormatCounter BYTES_READ.

**The demo comparison** is `demo-compare-2`. **Exit 0, problems=0**, compared files=287, verified upstream bindings=144.
- dblp, identifier, candidate-a, candidate-a-r1 and candidate-b differ only in the label.
- source is byte-identical.

**The `--allowed-new-counters` list** is `gates/p3-compare/allowed-new-counters.txt`, with the 8 names from `22` §8. None of them appeared in a P3 run.

## Comparator corrections found by the real after-runs (orchestrator; `tools/compare-regression-runs-v2.py`, now `4d771bf0…`)

The earlier attempts are kept, and each problem was diagnosed before any change was made:
- `p3-compare-1`: 6 problems, before any correction.
- `p3-compare-2`: 0 problems, after corrections 1 and 2.
- `demo-compare-1`: 6 problems, which led to correction 3.
- `p3-compare-3` and `demo-compare-2`: 0 problems, after all three corrections. These are the records of reference.

The corrections:

1. **Compressed intermediate counters.**
   - **Symptom:** MAP_OUTPUT_MATERIALIZED_BYTES and REDUCE_SHUFFLE_BYTES differed by 2 to 20 bytes in the label-only runs.
   - **Cause:** intermediate map output is compressed (DefaultCodec, JobSupport.scala:126), so the compressed size shifts when the label digit changes. The uncompressed MAP_OUTPUT_BYTES was identical, for example 28,329 → 28,329 for real-r1 J01.
   - **Fix:** these two counters are masked for label-normalized runs only. MAP_OUTPUT_BYTES and every record count are still compared exactly. Byte-identical runs mask nothing extra, and the masked list is printed.
2. **The identifier manifest's `upstreams[].files[].sha256`.**
   - **Symptom:** these are hashes of the DBLP parts, which carry the label. They were neither verified nor masked.
   - **Fix:** they are now **verified per tree** against the file they name (rule A) and masked across trees only when verified in both. This adds verification; it masks nothing that is not verified.
3. **List-held hashes.**
   - **Symptom:** the candidate `upstreams[].jobCompletionSha256s[k]` values were verified per tree (144 bindings), but `env_mask` masked hashes only under dict keys, never inside lists.
   - **Context:** this latent bug was never exercised before, because 4E's demo had no upstream change.
   - **Fix:** a list element is masked when its path was verified in both trees.

**Self-tests after the corrections:**
- `selftest-compare-v2.py` (`b94d65c0…`): its rehash now also recomputes the upstream `files[]` hashes, and it gains T7, T7b and T8. It was run twice, as `-6` and `-7`: **11 of 11 AS EXPECTED, "selftest PASSED"**.
  - T0-T6b are identical to the accepted `-4` apart from the new "masked" line.
  - T4 now finds 10 problems instead of 8. The 2 additions are the new upstream-files binding.
  - T7: a changed MAP_OUTPUT_BYTES is detected.
  - T7b: a changed MAP_OUTPUT_MATERIALIZED_BYTES gives 0 problems.
  - T8: a wrong upstream files hash is detected.
- `selftest-compare-v2-fixture.py` (`deddf197…`): `-2` and `-3` are **12 of 12, PASSED**.
- **Negative check for correction 3** (`gates/p3-compare/negtest-listmask.out.txt`): a copy of demo-after with one `jobCompletionSha256s[1]` corrupted gives "binding broken", exit 1.

**Condition 4 is kept.** The label is still normalized only at the enumerated fields, with no global replacement. None of the three corrections touches label handling.

## Tool hashes at this point

```text
4d771bf0efeebc0b788d2293cdcda155163aceba5a5d0b7243676c921bc9b930  tools/compare-regression-runs-v2.py
b94d65c0ffc1705f6abdda3af133501106dd7d23efc0b9c1227a5b5a3b6d2d96  tools/selftest-compare-v2.py
deddf197188d55441337c037b705d6c1e040756a0cb597a9e7fb7183926fe410  tools/selftest-compare-v2-fixture.py
4844e6c46d1f0fc91a5c8cf013e0359cd14196df2480f9e29c60425d012efd86  tools/k-runs.sh
1831ba20f313c33377bcb9e9eb2c85f257672ac2d4abbe88ffe42329a597f649  tools/k-run-report.py
2fdc5f0aabb6a609a168033b7f24a6d8f20b98cc90b7322fd86ac00ea515f759  tools/regression-runs.sh (unchanged)
4463521b6b7aac4fcea47e42ebc6c1cdd1fa228a4928c58841e66346f1eeb6c5  tools/candidate-demo.sh (unchanged)
65f60ab455d912e91c8b410a29aab6996cd46c21fe73d0e7023aea4a3a3a8cf8  tools/gate-hash.sh (unchanged)
```

## Remaining in step 5

- The G1 assessment, after step 4's DblpTypeCoverageAdversarialSpec runs on the raw subset.
- The manifest-validator gate: exit 3, structural PASS, readiness byte-equal to the baseline.
- The archive.
