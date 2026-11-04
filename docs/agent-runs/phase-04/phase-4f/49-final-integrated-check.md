# 4F step 6: final integrated check (orchestrator, observed)

## Gate s6

Run in `modules/hadoop/target/4f/s6`, copied to `gates/s6/`. All three commands ran from the repository root inside one hash bracket.

| Command | Result |
|---|---|
| `offline-sbt.sh check` | **exit=0**, 0 `*** FAILED` lines. markTestRun: contractTests 709, core 1461, core212 1461, hadoop 1243, sparkAnalytics 5, and entityResolution, rag, services and storage at 0 each. **All Passed** |
| `python3 -B -m unittest discover -s datasets/tests -v` | **exit=0**, "Ran 1069 tests … OK", "inventory matches" |
| `python3 -B datasets/scripts/validate_manifest.py` | **exit=3**, "STRUCTURAL VALIDITY: PASS", "ASSIGNMENT FIELDS: 17 of 17 present per source", and no structural issue line. The ACQUISITION READINESS section is **byte-equal** (20,626 bytes) to the baseline `gates/d1a/validate-manifest.out.txt`. Every source is BLOCKED, as before |
| Hash bracket | pre 483 paths, post **identical=yes**, snapshot `3dd4fbbb534b281f084de7d34db777db75d723d04333fbc8bb48881be4edc56b`, the same as s4. Pin differences: the same 3 known lines |

**The validator gate**, as the human accepted it in `28`: **structural PASS; readiness BLOCKED (unchanged); not a readiness pass.** Neither the readiness flags nor the stale route-prerequisite text were changed.

## The 4F delta against HEAD `0bd448c`

Paths outside `docs/agent-runs/`:
- **86 paths** in all: 52 modified and 31 untracked, counted per porcelain entry, which is 86 paths with untracked directories expanded.
- The list is `raw-4f-delta-paths.txt` (`86b7dc2f…25e1`), and each path's SHA-256 is in `raw-4f-delta.sha256` (`1c41d3b0…22f4`).

| Area | Paths | Step |
|---|---|---|
| `datasets/**` | 25 | 1a/1b, including the 1b repair (`13`, `14`). Unchanged since `gates/s2-start/s2-start.pre.sha256`; the s6 hashes equal it. This corrects "unchanged since `11`": the manifest, LICENSES.md and manifest-schema.md changed in the 1b repair after `11` (`50` finding 4) |
| `modules/core/**` | 8 | 2c |
| `tests/contracts/**` | 3 | T2 |
| `modules/hadoop/**` | 31 | 3, 3-R1 |
| `tests/adversarial/**` | 19 | T1, 4 |

`git diff --stat` over the tracked files: 52 files changed, 1,585 insertions, 248 deletions. The index is empty: 0 staged paths.
