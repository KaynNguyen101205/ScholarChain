# 4G-C6: final integrated check (orchestrator, observed; `gates/c6/`)

All commands ran from the repository root, inside one hash bracket, on the final tree.

| Command | Result |
|---|---|
| `offline-sbt.sh check` | **exit 0**, 0 `*** FAILED`. markTestRun: contractTests 733, core 1486, core212 1486, hadoop 1443, sparkAnalytics 5, and 0 for each of entityResolution, rag, services and storage. **All Passed** |
| `python3 -B -m unittest discover -s datasets/tests -v` | **exit 0**, "Ran 1191 tests … OK" |
| `python3 -B datasets/scripts/validate_manifest.py` | **exit 3**, "STRUCTURAL VALIDITY: PASS". The **whole output is byte-identical** to `gates/g0-start` (`cmp`). Readiness is unchanged and still BLOCKED. This is not a readiness pass |
| Hash bracket | 520 paths, **identical=yes**, snapshot `032f32cf22b57623ba5743ae9b9e21a0119328ff72def1d11547d9b72105f029`, the same as c4-2 and c5-2. Pin differences: the same 3 known lines |

**The consumed capture is preserved.** The sample hashes (part-01 `0835aa50…`, meta `1af57d81…`, provenance `0d931f36…`) and the capture script and transport (`28b848f1…`, `6feee7b0…`) are unchanged. The cache batch directory has not been touched.

**State:** HEAD `f529c2b`, 0 staged. 4G-A, 4G-B and 4G-C are all unstaged, as H-G5 directs.
