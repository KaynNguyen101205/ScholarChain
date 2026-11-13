# Record 754: return to the human, order 728 (freeze complete; E1 fields outstanding; two test decisions)

Written by the orchestrator after resume plan record 743 steps 1 to 8. No label, return file or gold-directory file was read. Nothing was pushed, acquired, sent to AWS or sent to an external LLM.

## 1. Run results per cohort (record 735; Spark reader record 744)

| | b2 | 4e |
|---|---|---|
| J10 RunId | `run-5a72800000000000000000000000b2a0` | `run-5a728000000000000000000000004ea0` |
| Decisions | 2,347 | 24 |
| J10 outcomes ACCEPTED / REJECTED / UNRESOLVED / CONFLICT | 392 / 1,353 / 582 / 20 | 19 / 0 / 4 / 1 |
| J11 RunId | `run-5a72800000000000000000000000b2c0` | `run-5a728000000000000000000000004ec0` |
| **J11 researchers** | **113** | **12** |
| Mention-pair edges (ACCEPTED MENTION_MENTION) | 330 | 15 |
| Unresolved / conflicting MENTION_MENTION pair decisions | 579 / 12 | 4 / 0 |
| The same at mention level (J11 classes, record 744) | 605 / 102 | 14 / 0 |
| evidenceClass | REAL_SAMPLE_DERIVED | REAL_SAMPLE_DERIVED |

## 2. Commits (local; none pushed)

| | SHA | Content |
|---|---|---|
| C1 | `b72fb18c740606c88f1418c5ac3e791ac2f6757e` | implementation |
| C2 | `9f63bc916a2192724549db55ecd6e703b416d356` | acceptance of LA, MS and EV, and the pins |
| C3 | `c2ee0230c60f8bd6497934ecf9c06119c7eb3524` | SD-14 ownership |
| C4 | `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` | evidence records 609 to 744; the manifest's `code.commit` |
| **C5** | **`d672e2e45082cd3e7a8982d5b69b2bebf26c6369`** | the freeze manifest and records 743 and 745 to 752 (10 paths) |

## 3. Freeze

- **Freeze manifest SHA-256: `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`**
  - path `modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json`;
  - blob `f6b5e9d3…`, committed in C5.
- **Evaluator jar SHA-256: `72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`**
  - `entityResolution/assembly`, built from C4 with no source change (record 748).
- **check-freeze** prints `FREEZE_VALID 2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`, exit 0. It was run before and after the commit.
- **Development set:** WORK 13 and MENTION 90; all ten zero-intersection counts are 0; membership `463b2fbc…`.
  - The tool is reviewed: record 746 REQUEST_CHANGES, then record 751 APPROVE.
- **Guards:**
  - L1: 16/16 on C4 (record 748).
  - L2: 72/72 against the jar (record 748).
  - L3: PASS on the C4 tree, the staged freeze tree and C5, with prompts 0, policy 0 and fixtures 0. testResources (43 files) and other (887 files) are listed by path in record 747 for your decision.
  - L4: check-freeze.

## 4. E2 (record 753)

- Tracked trees `modules/core`, `modules/hadoop` and `modules/entity-resolution` are clean: **holds**.
- The freeze manifest is committed and identical to HEAD: **holds**.
- "The manifest's code commit is the checked-out HEAD" **cannot hold literally.** A commit cannot name its own SHA, and EV §8 requires the manifest to be committed after its code commit.
  - Observed: HEAD `d672e2e`, `code.commit` `32b660f` = `HEAD^`.
  - Between them, the only change under the three trees is the manifest itself.
- **Your choice at E1:**
  - **(a) Equivalence (recommended).** HEAD^ = code.commit, and no path under the three trees differs except the manifest.
  - **(b) Literal.** Run the evaluation from a detached checkout of `32b660f`, with `--freeze` naming a `git show` copy of the committed manifest.

## 5. Two test decisions from the final gate (record 753)

**`sbt check` on C5 passed** (exit 0; every project Passed; marker written), and `tests/matching` passed 68/68. In `tests/evaluation`, 2 of 108 failed. Neither test file is a frozen input, so neither failure changes the freeze SHA.

- **F-1.** L1 flags the committed manifest's 18 tool-source paths as WO-EVALPKG references.
  - EV §8 requires those paths, so L1 needs a rule for `modules/entity-resolution/evaluation/freeze/**`.
  - Recommendation: test-engineer adds it as "allowed with listing", like the policy documents.
  - It is a leakage-guard change after the freeze, so it needs your authorization.
- **F-2.** The L2 concurrent-lock test is intermittent: 2 of 4 runs failed.
  - The tool's refusal `PRIVATE_DIR_NAME_EXISTS_AT_CREATE` (no attempt reserved, no label read) matches EV R6, but the test does not accept that code.
  - Recommendation: test-engineer widens the accepted set. This is a test-only change.

If you authorize both, the orchestrator will:
- order test-engineer;
- rerun `tests/evaluation`;
- have code-reviewer review the change;
- commit `tests/**` only, as C6.

The freeze SHA stays `2ccedbb5…`. Under E2 reading (a), "nothing under the three trees differs except the manifest" still holds, because `tests/**` is outside them.

## 6. E1: fields only you can supply

The orchestrator will fill:
- `heldOutResultFreezeSha256: null` (no evaluation report has been published on these 200 pairs under any freeze manifest);
- `labelsSeenDuringTuning: false`;
- the freeze SHA-256 `2ccedbb5…2fad`;
- the E1 listing of the new private output directory, before the tool runs.

You supply:
1. **Return files, with absolute path and SHA-256 for each:**
   - set `b2`: your filled `return-template.csv` for the 176;
   - set `4e`: the finalized 24-pair file (`ScholarChain-24-human-reviewed.csv`). Under assumption A-2 it must have the header `candidate_id,label,id_conflict,evidence_note`; otherwise the validator refuses it.
2. **The gold-directory root.** The b2 packet was written under `/home/namkhanh/scholarchain-er-gold/packets/`. Confirm the root, or name the correct one.
3. **A new private output directory.** It must be absolute, absent or empty, and outside the repository and the gold root.
4. **The report location.** It must be absolute and must not exist yet. The same location applies to every authorization that cites this freeze manifest.
5. **Your E2 reading:** (a) or (b).
6. **Whether to apply the F-1 and F-2 test fixes** before the evaluation.

Records 753 and 754 are left uncommitted so that HEAD stays at C5 until you decide.
