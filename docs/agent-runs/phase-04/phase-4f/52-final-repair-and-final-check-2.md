# 4F step 6: the final-review repair (R-6a, R-6b, R-6c), final check 2, and the reruns on the final tree (orchestrator, observed)

## Repair (order `51`, plus ruling R-6c; hadoop-engineer)

**R-6a:**
- The shared upstream-outcome reader (IdentifierPublication.scala, `evidenceProblem`) now gives:
  - "its evidence class REAL_RAW_EXTRACT is not accepted as a downstream input", in general "its evidence class `<wire>` …", for a known wire value;
  - "its evidence class is unknown, so it is not accepted as a downstream input" for any other text, which is never echoed into the detail;
  - "it has no evidence class" when the field is absent.
- Previously the detail read "its evidence class is not one this run writes".
- The refusal code OUTCOME_NOT_SUCCEEDED and the behaviour are unchanged.
- CandidatePublication.scala:1095 is unchanged, as ruled.
- DblpRawExtractEvidenceSpec asserts the new text in both refusal tests.
- No `tests/**` file pinned the old text (grep, no match).
- JOBS.md:678 (openDblpExtract) now states the evidence-class rule.

**R-6b, R-6c:** the present-tense statements in JOBS.md are made true with the smallest change:
- :362, :649, :667, :831 and :857 (R-6b);
- **R-6c**, an orchestrator ruling of the same kind as R-6b, made after the agent reported two more stale lines:
  - :682, where the DBLP driver is now described as "changed in 4F only for F7 and the evidence class";
  - :894, where "load no configuration" is kept and the driver-change statement is made accurate.

**Gate s6r-focused** (`gates/s6r/`): exit 0, 768 of 768, bracket identical.

**Files changed by the repair:**

| File | SHA-256 |
|---|---|
| IdentifierPublication.scala | `7afb5d72…a5f` |
| DblpRawExtractEvidenceSpec.scala | `78e050ff…3be` |
| JOBS.md | `301c6324…061f` (after R-6c) |

## Final check 2: s6-2 (`gates/s6-2/`, on the final tree)

| Command | Result |
|---|---|
| `offline-sbt.sh check` | **exit=0**, 0 `*** FAILED`. contractTests 709, core 1461, core212 1461, hadoop 1243, sparkAnalytics 5, and 0 for each of the other four projects. All Passed |
| Dataset suite | **exit=0**, "Ran 1069 tests … OK", "inventory matches" |
| `validate_manifest.py` | **exit=3**, "STRUCTURAL VALIDITY: PASS", and the readiness section is **byte-equal** to `gates/d1a`. **Structural PASS; readiness BLOCKED (unchanged); not a readiness pass** |
| Hash bracket | 483 paths, **identical=yes**, final snapshot `4ac1b8f37e37851f2be3e96dd8d5dc8e55114c81e5d2cc1c81460a12f41ce666` |

s6-2 refreshed `.claude/.last-test-run`.

## Reruns on the final tree

Snapshot `4ac1b8f3…` for every run:
- **P3:** `tools/regression-runs.sh after-2`. All 8 runs exit 0, bracket identical. `p3-compare-4`: **exit 0, problems=0**, 228 files, 48 bindings, with the fixture rule against the independent expected file.
- **Demo:** `tools/candidate-demo.sh demo-after-2`. All 6 runs exit 0, bracket identical. `demo-compare-3`: **exit 0, problems=0**, 287 files, 144 bindings.
- **k=2000:** `tools/k-runs.sh krun-2000-final`. Both runs exit 0. The report gives 51 of 51 PASS, "k-run report PASSED". **Every output line of both runs is identical to the first k=2000 runs** (`46`): 128,799 lines per run.

The output copies, without `.crc` files, are in `raw/after-2/` and `raw/demo-after-2/`. The gate copies are in `gates/p3-after-2/`, `gates/p3-demo-after-2/` and `gates/krun-2000-final/`.

## The delta, final

- **86 paths:** `raw-4f-delta-paths.txt` (`86b7dc2f…25e1`, unchanged).
- **Hashes:** `raw-4f-delta.sha256` (`8f67cf8a34df68df438e40dd35f540bf2b424ab133103e9532d5fcbdf0767d43`).
- **The s6 versions** are kept as `raw-4f-delta-paths.s6.txt` and `raw-4f-delta.s6.sha256`. They differ from the final versions only in the 3 repair files.

## Diffs for the line-level re-review (`gates/final-review-diffs/`)

Produced with `git diff --no-ext-diff --no-textconv --no-color`:

| File | Content |
|---|---|
| `jobs-md.diff` | JOBS.md |
| `hadoop-main.diff` | all `modules/hadoop/src/main` changes |
| `hadoop-module-specs.diff` | the 12 modified module specs |
| `adversarial.diff` | the 11 modified adversarial files |
| `all-tracked.diff` | every tracked change against `0bd448c` |

The new files can be read directly.
