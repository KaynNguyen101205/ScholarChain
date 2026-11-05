# 4G-C: repairs C3-R2 and C4-R2, the C5-3 re-runs and the C6-2 final check (orchestrator, observed)

Rulings and orders: `33`.

## C3-R2 (hadoop-engineer; `gates/c3-r2/`)

**Changed:**
- `CrossrefWorkAssembly.scala` (`fc392c8d…b038`):
  - **R-C6-2:** the ORCID control-character and surrogate check now runs before the blank check, so `"\t"` gives INVALID_TEXT.
  - **R-C6-1:** `authenticated-orcid` no longer goes through `checkText`. Any non-boolean value counts `AUTHENTICATED_ORCID_UNREADABLE`, and the field never rejects.
- `JOBS.md` (`07697ea6…ae1e`): :686 and :701 now agree that `authenticated-orcid` never rejects.
- `CrossrefTextRepairSpec.scala` (`f722b178…07dd`): the expectation at :132-135 is corrected, and the R-C6-2 test is added (U+0009, U+001F, `" \t "`, U+000A, U+000D, U+007F; a space-only value still counts FIELD_BLANK_ORCID).
- `SourceGateSpec.scala` (`cd4998e5…59b6`): the test title at :87 only.

**Gate c3r2-focused:** exit 0, **847** succeeded (846 + 1). The bracket is identical.

## C4-R2 (test-engineer; `gates/c4-3/`)

**Changed:** `CrossrefFieldAdversarialSpec.scala` only (`f62a0e4f…92b5`), going from 63 to 65 tests:
- **Finding 3:** the ORCID INVALID_TEXT and MALFORMED_FIELD assertions check the exact path `author[0].ORCID`.
- **R-C6-1:** the old combined test is split. The sequence cases are unchanged. The new test "R-C6-1 (corrected by ruling)" asserts that the line is accepted, UNREADABLE=1, and the bundle is byte-equal to the key-absent line. Its comment records that this is a correction of an expectation that came from the orchestrator relay error, **not a weakening**.
- **R-C6-2:** a new test covers `"\t"`, `"\u001f"`, `" \t "` and `"\u001f\u001f"`. Each gives INVALID_TEXT at `author[0].ORCID` with excerpt `""` and FIELD_BLANK_ORCID 0.

The C2 files are re-verified unchanged (`ffab569c…83c7`, `05b319e9…1d4a`).

**The Crossref adversarial specs now total 121 tests: 31 OBSERVED and 90 DEFENSIVE.**

**Gates:**

| Gate | Result |
|---|---|
| **c4-focused-3** | **exit 0**, 596 tests |
| **c4-check-3** | **exit 0**, 0 `*** FAILED`; contractTests 733, core 1486, core212 1486, hadoop 1446, sparkAnalytics 5, all Passed; the marker was written |

Both brackets are identical, snapshot `2af3c1ca…4910`.

## C5-3 on the repaired tree (`gates/c5-3/`)

The tool hashes are re-verified unchanged: candidate-demo `6da98ac0`, compare-crossref-expected `31621f1e`, compare-strict `16c61714`, crossref-runs `05c7fc25`, regression-runs `4ac722c4`, selftest `509ae67f`.

| Check | Result |
|---|---|
| `crossref-runs.sh c5-crossref-3` | crossref-r1, crossref-r2 and crossref-r1-again all exit 0 |
| `compare-crossref-expected.py` against `crossref-demo.expected.json` | **problems=0 at R=1 and R=2**, exit 0 |
| `--same` (crossref-r1 against crossref-r1-again) | problems=0: the output parts are byte-equal |
| `regression-runs.sh c5-after-3`, 8 runs | all exit 0 |
| `compare-strict.py` against `c0-baseline` | **problems=0**, 258 files, 48 bindings; no counters masked; openalex-r1 and openalex-r2 byte-identical |
| `candidate-demo.sh c5-demo-after-3`, 6 runs | all exit 0 |
| `compare-strict.py` against `c0-demo-baseline` | **problems=0**, 290 files, 144 bindings; no counters masked |

All three hash brackets are identical.

**Deviation in record layout only:** `gates/c5-3/` keeps the full run trees, 9.9 MB, where `c5-2` kept only logs and hashes. The guard blocked a recursive delete that would have trimmed the copy, and no cleanup is authorized. The evidence content is a superset.

## C6-2 final check (`gates/c6-2/`, from the repository root, inside one bracket)

| Command | Result |
|---|---|
| `offline-sbt.sh check` | **exit 0**, 0 `*** FAILED`; markTestRun: contractTests 733, core 1486, core212 1486, hadoop 1446, sparkAnalytics 5, and 0 each for entityResolution, rag, services and storage. **All Passed.** The marker is dated 2026-11-05 01:51:46 local time |
| `python3 -B -m unittest discover -s datasets/tests -v` | **exit 0**, "Ran 1191 tests … OK" |
| `python3 -B datasets/scripts/validate_manifest.py` | **exit 3**, "STRUCTURAL VALIDITY: PASS". The output and exit file are **byte-identical** to `gates/g0-start` (`cmp` 0 and 0). Readiness is unchanged and still BLOCKED. This is not a readiness pass |
| Hash bracket | 520 paths, **identical=yes**, snapshot `2af3c1ca48c7996102b92dceae1f6721b1638e8e99e9345557ff6a8908d14910`, the same as c4-3; 3 known pin differences |

**Preserved:**
- The sample prefixes: part-01 `0835aa50…`, meta `1af57d81…`, provenance `0d931f36…`.
- The capture script `28b848f1…` and the transport `6feee7b0…`.
- Spark: `git diff --quiet -- modules/spark` is clean, with 0 untracked files.

**State:** HEAD `f529c2b`, 0 staged.
