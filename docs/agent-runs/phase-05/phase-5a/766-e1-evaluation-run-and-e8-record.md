# Record 766: the held-out evaluation under freeze 2ccedbb5. Attempt 1 COMPLETED and published (E4 to E8; human order 755)

Written by the orchestrator. Per-pair data stays in the private output directory. This record holds aggregate counts and digests only. A plain substring check of all 716 protected values gives 0 matches in both published files.

## The run

- **Command, run from the detached C4 worktree:**
  `java -jar …/evaluator.jar evaluate --authorization …/authorization-e1-2ccedbb5-r2.json --freeze …/er-evaluation-freeze-v1.json --repo-root /home/namkhanh/scholarchain-e2-c4-32b660f --report-dir /home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5`
  - JDK 17;
  - jar copy `72ed5638…`;
  - authorization r2 `16d698d2…`;
  - freeze copy `2ccedbb5…`, the C5 blob `f6b5e9d3…`.
- **Preconditions, recorded at 2026-11-13T01:33:42Z** (`wo728-freeze/pre-run-c1-c3-e2.out.txt`):
  - ER condition C1: the membership and key-line digests recomputed from `b2-entries.json` equal `6f5902db…` and `0a29a47b…`.
  - ER condition C3: the private directory and the report location are absent, with 0 staging directories.
  - E2(b): HEAD `32b660f` (detached), clean trees, the freeze copy is the C5 blob, `check-freeze` gives FREEZE_VALID.
  - Reviews: records 760 and 765 APPROVE for the inputs, record 764 ACCEPT.
- **Console:** exit 0. Stdout is `er-evaluation-report.md 3268d029…`, `er-evaluation-report.json 4a876824…`, `attempt 1 COMPLETED`. Stderr is empty. Stored as `766-evaluate-console.txt`.
- **Attempt log:** `attempts.jsonl` SHA-256 `25df8896df21d2a3deb61d51df2d430d077efe2ffc041ab6ee97b22250480ca5`, copied as `766-attempts.jsonl`. It holds digests and codes only. Five events, in order:
  1. reserved, 01:34:08.396Z;
  2. opened b2 (observed `905f9bbf…` = authorized, match true);
  3. opened 4e (observed `50a64263…` = authorized, match true);
  4. end COMPLETED at E7, labelsRead true, no refusal code, no error code;
  5. published, 01:34:14.779Z.

  No torn lines. **One attempt only.** Only the frozen evaluator opened the two return files.
- **Published (the first published result, kept read-only).** Report location `docs/phase-05-evaluation-2ccedbb5/`:
  - `er-evaluation-report.md` `3268d029f2e2fecc9173599c883388733fe07dd36651232cef9ec46e29abe69f`;
  - `er-evaluation-report.json` `4a876824c4f6553592fdfbd06f63e419c6d0cfdeebedf0453c9130f96076abf4`.

  It is labeled HELD-OUT EVALUATION, with `heldOutResultFreezeSha256` null and `labelsSeenDuringTuning` false.
- **Private outputs:** `/home/namkhanh/scholarchain-er-private-e1-2ccedbb5/attempt-001/`, read-only:
  - `joined-pairs.jsonl` `c18db68f…`;
  - `errors.jsonl` `9e239c22…`;
  - `refusals.txt`, empty.
- **E8 listing:** the report location's parent `docs/` holds 0 `er-eval-staging-*` directories.

## ER condition C2 statements

- **b2 package entries.** b2 was presented in the evaluator's own form `er-evaluation-package-entries-v1`:
  - transcribed from the issued manifest `712016ba…`, which is the member `blind-package-b2-01/manifest.json` of ZIP `9c632e4d…`;
  - by orchestrator tool `1aba7d2b…`;
  - giving file `2787c76d…`.
- **(leftId, rightId).** The check was made outside the evaluator, before the run, against the freeze-pinned decision files: 176 of 176. The (SourceRef, provenance.sources) check also passed before the run, 176 of 176 and 24 of 24.
- **Base run.** The base-run fields of the own form come from the freeze manifest's b2 binding.
- **Root cause (review 760 B-1).** Order 606 item 5's member list for the issued reader omitted `toolSha256`, `membershipSha256` and `keyMembershipSha256`. Fixing the reader is a frozen-byte change and needs a new freeze manifest (ER condition C4). It was not made.

## Results (pair level unless stated; UNCERTAIN excluded from P/R/F1 and included in the rate denominators, EV §3)

| Set / kind | Rows | P | R | F1 | Coverage | Unresolved | Conflict |
|---|---|---|---|---|---|---|---|
| b2 WORK | 44 (SAME 28, DIFF 16, UNC 0) | 100.00% (25/25) | 89.29% (25/28) | 94.34% | 90.91% (40/44) | 4.55% (2/44) | 4.55% (2/44) |
| b2 MENTION | 132 (SAME 28, DIFF 62, UNC 42) | 100.00% (8/8) | 28.57% (8/28) | 44.44% | 65.91% (87/132) | 33.33% (44/132) | 0.76% (1/132) |
| b2 MENTION, cluster level (J11) | 132 | 100.00% (8/8) | 28.57% (8/28) | 44.44% | 62.88% (83/132) | 33.33% (44/132) | 3.79% (5/132) |
| 4e WORK | 5 (SAME 5) | 100.00% (4/4) | 80.00% (4/5) | 88.89% | 80.00% (4/5) | 0.00% (0/5) | 20.00% (1/5) |
| 4e MENTION | 19 (SAME 19) | 100.00% (15/15) | 78.95% (15/19) | 88.24% | 78.95% (15/19) | 21.05% (4/19) | 0.00% (0/19) |
| 4e MENTION, cluster level (J11) | 19 | 100.00% (12/12) | 63.16% (12/19) | 77.42% | 63.16% (12/19) | 36.84% (7/19) | 0.00% (0/19) |

- **Evaluated rows:** b2 176 (44 WORK, 132 MENTION) and 4e 24 (5 WORK, 19 MENTION), 200 in total. Both return files had 176 and 24 rows.
- **Wilson 95% intervals:** they are in the report. b2 WORK P [86.68%, 100%] and R [72.80%, 96.29%]; b2 MENTION P [67.56%, 100%] and R [15.25%, 47.06%].
- **UNCERTAIN bounds, b2 MENTION:** as SAME, P 100.00%, R 27.14%, F1 42.70%; as DIFFERENT, P 42.11%, R 28.57%, F1 34.04%.
- **Pooled (labeled not a population estimate):** WORK P 100.00%, R 87.88%; MENTION P 100.00%, R 48.94%.
- **Errors:**
  - False positives: 0 in every set and kind.
  - False negatives: b2 WORK 3 (2 conflict on EXACT_ID, 1 stub-unresolved); b2 MENTION 20 (all stub-unresolved); 4e WORK 1 (conflict); 4e MENTION 4 (all stub-unresolved).
  - R-G1: 14 b2 MENTION pairs were accepted with `id_conflict = Y`. On MENTION cards, `id_conflict` covers the parent works' DOIs only.

## The offline stub's contribution to unresolved outcomes (path LLM_ADJUDICATED, outcome UNRESOLVED, `L-STUB-ABSTAIN`)

| Set / kind | Unresolved | Of them, stub-routed | SAME among stub-routed | Recall misses caused by the stub |
|---|---|---|---|---|
| b2 WORK | 2 | 1 (`P-LLM-BAND`) | 1 | 1 of 3 |
| b2 MENTION | 44 | 42 (41 `P-LLM-BAND`, 1 `P-SIDE-CONFLICT-GUARD`) | 20 (the other 22 UNCERTAIN) | 20 of 20 |
| 4e WORK | 0 | 0 | 0 | 0 of 1 |
| 4e MENTION | 4 | 4 (all `P-SIDE-CONFLICT-GUARD`) | 4 | 4 of 4 |

- The stub accounts for 47 of the 50 unresolved pair decisions.
- It accounts for 25 of the 28 false negatives. The other 3 are EXACT_ID conflicts.
- Every non-stub unresolved outcome is `P-UNRESOLVED-BAND` on the probabilistic path: 1 b2 WORK pair (DIFFERENT) and 2 b2 MENTION pairs (UNCERTAIN).
- Over the whole J10 runs (record 735), the stub band holds 530 of b2's 582 and 4 of 4e's 4 unresolved decisions.
- The MENTION recall is therefore a lower bound set by the abstaining stub, not a measurement of adjudicated matching. The report states this ("zero real adjudication coverage").

## Independent recomputation from aggregate counts

1. **Orchestrator** (`766-recompute_e1.py`, `24b6efce…`; output `766-recompute-output.txt`).
   - It reads only the published JSON's confusion cells. It recomputes P, R, F1, coverage and the unresolved and conflict rates by EV §4.1, the Wilson bounds by the pinned binary64 steps, and the HALF_UP printed values.
   - It checks the row, column and n marginals, and the row counts 176 and 24.
   - **All 8 tables are EQUAL** (6 set/kind/cluster tables and 2 pooled).
   - F1 note (INFO): the tool's F1 value is the quotient 2TP/(2TP+FP+FN), which equals `num/den` exactly. EV writes 2PR/(P+R), which is the same rational, but in binary64 it differs by at most 1 ulp in 4 of the 6 tables. Every printed F1 is identical.
2. **test-engineer's independent suite** (`tests/evaluation/test_synthetic_metrics_independent.py`, with `ER_EVAL_SYNTHETIC_OUTPUT` set to the published `.md`).
   - Over the printed text: **897 comparisons, 0 mismatches, 0 rounding ties**, and its baseline test passes.
   - Its 13 RecomputationBites mutation tests error, because they mutate strings of the synthetic fixture that a real report does not contain. They do not apply to a real report.

## Limits carried into the report (human order 755)

- **L3 path-class counts at the freeze tree:** prompts 0, policy 0, fixtures 0, testResources 43, other 887.
  - The human accepted the historical source-record IDs and documentation-only matches outside the prohibited classes.
  - Review 760 Part C confirmed no label-bearing, tuning or prohibited-fixture use.
  - `OpenAlexEntityId.scala` is not a pinned scorer source. Its comment is of Phase 4C origin and was last touched by `f4771b2` (correction C-1 to record 747).
- **The report's own stated limits:**
  - the scores are uncalibrated and the weights and thresholds a-priori;
  - recall is measured only among blocked candidates;
  - the offline stub has zero adjudication coverage;
  - the b2 estimates cover the 2,020 eligible pairs only;
  - researcher-level precision over all minted researchers and blocking recall are not measured;
  - the guard and G_S ablations were not computed by this tool revision.
- **Sensitivity is post-hoc** and was not used to select thresholds. No tuning was done on these results. The report's "Tuning proposals" section reads "None".
