# Record 743: resume plan after the SD-14 restart (human order 728)

Written by the orchestrator before the session restart that the SD-14 ratification requires (record 742). A new session reads this file first, then record 728 (the governing order) and records 726 to 742.

## Done before the restart (verify, do not redo)

| Step | Evidence |
|---|---|
| C1 implementation commit | `b72fb18c740606c88f1418c5ac3e791ac2f6757e` (140 paths; `commit-c1-728/`) |
| LA, MS and EV accepted; acceptance records | a7f31b03… / 447f264a… / 514c0e01…; `acceptance-*-v1.md`; record 729 |
| Pins: J10 Production = {447f264a}; prompts; tests | records 736, 737, 738; review 740 APPROVE |
| C2 acceptance commit | `9f63bc916a2192724549db55ecd6e703b416d356` (19 paths; `commit-c2-728/`) |
| SD-14 617a applied | docs/agents.md 3b04942a…; record 742 |
| C3 ownership commit | `c2ee0230c60f8bd6497934ecf9c06119c7eb3524` |
| Real J10 → queue → J11, both cohorts | record 735 (order 733); outputs under `modules/hadoop/target/5a/real-728/` |
| Spark 2.12 reader on the J11 runs | record 744 (both ACCEPTED; counts equal to record 735; no graph build exists, which is Phase 6 scope) |
| C4 evidence commit (records 609–744, excluding `pool/`) | `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` (156 paths) |

Run identifiers for freeze item 5, all under `modules/hadoop/target/5a/real-728/`:

| Cohort | J10 RunId | Dc | run-outcome | J11 RunId | J11 completion |
|---|---|---|---|---|---|
| b2 | `run-5a72800000000000000000000000b2a0` | 40dffd58… | 44e52753… | `run-5a72800000000000000000000000b2c0` | b59349f3… |
| 4e | `run-5a728000000000000000000000004ea0` | 3083354e… | 0159c215… | `run-5a728000000000000000000000004ec0` | 3a1c6fee… |

The decision-file SHA-256s are listed in record 735. The full hashes are in the files themselves; recompute them with sha256sum at freeze time.

**Last full gate:** `check` passed through the network-isolated wrapper on the C2 code bytes (record 738, `modules/hadoop/target/wo730/check.out.txt`). C3 and C4 changed only docs. Step 8 reruns the gate after the freeze commit.

## Remaining steps after the restart (authorized by record 728; no further proposal)

1. **Check the start state.**
   - `git log --oneline -6`;
   - `git status --porcelain` for modules/core, modules/hadoop and modules/entity-resolution (must be clean);
   - `sha256sum docs/agents.md` = 3b04942a….
2. **SD-14 development selection (EV §10).** The orchestrator authors the tool under `docs/agent-runs/phase-05/phase-5a/pool/`, which is never staged.
   - The tool reads only the membership and manifest files and base run B. It never reads labels or return files.
   - It applies exclusions (a) to (d) and the N rule (up to 150 per kind, expected WORK 13 and MENTION 90; record 570).
   - It computes the ten zero-intersection counts and refuses on any non-zero count.
   - It writes the membership, its digest and the selection report into pool/.
   - Negative controls 6a and 6b run on synthetic input only.
   - code-reviewer reviews the tool and the controls (read-only, given counts and the tool source only).
3. **SD-14 L3 content scan (EV §13).** The orchestrator's scan of the tracked tree at the freeze commit, for every candidate, mention and work ID, DBLP key and OpenAlex work ID of the 24 and the 176.
   - It reports counts by path class only.
   - A hit in prompts/**, policy/** or the fixtures refuses the freeze.
   - code-reviewer reviews it.
4. **The remaining guards (EV §13).**
   - L1: the source test in tests/evaluation, `test_l1_leakage_guard.py`.
   - L2: the black-box CLI suite against the jar to be frozen.
   - Record both runs.
5. **Evaluator jar.**
   - Rebuild `entityResolution/assembly` from the committed tree, with no source change. Use the offline wrapper:
     `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch entityResolution/assembly`
   - Record its sha256.
   - Run `check-freeze` once the manifest exists.
6. **Freeze manifest (EV §8).** `er-evaluation-freeze-v1` JSON under `modules/entity-resolution/evaluation/freeze/`.
   - Owner: entity-resolution-engineer, given counts, digests and hashes only.
   - Items 1 to 10: policies and acceptance records; thresholds; stub adjudicator; code commit with clean trees and the scorer and tool source hashes; runs for b2 and 4e from record 735; package ZIP and membership digests; development set; leakage guard; grid; time.
   - No identifier of any record enters it.
   - Commit it (C5) with an exact allowlist.
   - Then run `java -jar <jar> check-freeze --freeze <abs> --repo-root /home/namkhanh/ScholarChain`. It must print `FREEZE_VALID <sha>`.
7. **E2 checks (EV §11 E2).**
   - The freeze manifest's code commit equals the checked-out HEAD.
   - The tracked trees named in §8 item 4 are clean.
   - The freeze manifest is committed.
   - Record the observed output.
8. **Run the full gate.** `check` through the network-isolated wrapper on the final tree.
9. **Return to the human:**
   - the run results per cohort (record 735 counts);
   - the commit SHAs C1 to C5;
   - the freeze SHA-256;
   - the jar sha256 and the `check-freeze` output;
   - the E2 output;
   - only the E1 fields the human must still supply:
     - the return-file absolute paths and SHA-256s (24 in 4e, 176 in b2);
     - the gold-directory root;
     - a new private output directory;
     - the report location.

     The orchestrator fills `heldOutResultFreezeSha256: null` and `labelsSeenDuringTuning: false`, cites the freeze SHA-256, and records the E1 listing.

## Standing limits (record 728)

- No push, new acquisition, AWS or external LLM.
- Do not read the return CSVs or the gold directory.
- Keep gold and private outputs out of Git. `pool/` is never staged.
- Pause only for a material blocker or the final E1 authorization.
