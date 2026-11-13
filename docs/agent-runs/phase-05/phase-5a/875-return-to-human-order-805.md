# Record 875: return to human order 805

All commits are local and none was pushed: C14 `4b98559` through C19 `12139b5`, then C20, which holds records 873–875. Each commit was made from an exact allowlist, and the staged set equalled the list every time. Only one full gate ran at a time.

## Acceptance

| Item | Result | Evidence |
|---|---|---|
| 1. R-B1 (namespaces) and R-B3 (features) | **Locally closed as far as the order allows. Still Partial for the evaluated configuration.** Two DRAFT successor specs were written: `exact-identifier-v2` (arXiv, Semantic Scholar, repository URL and a DOI router; 135 vectors) and `candidate-features-v3` (citation neighbourhood and source reliability; 43 vectors). Both reached D5 after five review rounds, ending in APPROVE: "ready to put to the human". Both are implemented as unwired core code in both build variants, with the spec vectors as synthetic tests. The fields absent from the acquired data are documented with counts and a reason for each. | records 816–846; 827 (field presence); 832/844 (code); 846 (ER consult APPROVE); 842 and 850 (APPROVE) |
| 1. R-X3 (threats) | **Threat model completed. 25 new adversarial tests pass. Four residuals are pinned (R1–R4).** | `docs/phase-05-threat-model.md`; records 833, 839/858/865, 850 B APPROVE, 867 APPROVE |
| 1. Gate | Full offline `sbt check` exit 0: core and core212 2,759 tests each, hadoop 2,400, contractTests 2,218, entityResolution 160, sparkAnalytics 181. Dataset suite: 1,743 OK. | records 854, 827 |
| 2. Attribution | The owner's sentence is in D07 and final-report §8.1. The 176 b2 / 24 4e counts are kept. The published report, the freeze, the C4 worktree and the private artifacts are unchanged (34 of 34 items preserved). D07's protected-value count now reads 916; it previously said 716. | records 806/807, 815, 874 |
| 3. `decidedAt` and live adjudication | See decisions 2 and 3 below. | DRAFT `match-decision-v3-decided-at.md` §6–§8 |
| 4. Pre-push audit | The audit is fail-closed. It went through revisions 4 to 8, each with code review, and rev 8 is APPROVE. On `12139b5` it returns **BLOCK_PUSH, with a single blocking path** (decision 1). It found no return data, no per-pair labels or notes, and no credentials. The final-document count rows it flagged are accurate. 69 line dispositions are listed by reason, category only. | records 821, 853, 861, 868, 871, 873, 874 |

## Decisions that still require you

**1. The held-out references in local commit `c31f9bc`.** This must be settled before any push. The DRAFT file `datasets/sampling-policy/openalex-venue-year-v1.json` names 5 held-out works in its exclusion entries. The file is not on `origin/main`, so a push would publish them for the first time, and a later edit cannot remove them from that commit. The options:

- **(a) Recommended.** Authorize a local history rewrite before the push. dataset-engineer would replace the 5 entries with SHA-256 digests. After that, every commit from `c31f9bc` onward is re-hashed and re-audited.
- (b) Never push `c31f9bc` or anything after it.
- (c) Accept publishing them. The held-out result is already final.

**2. Adopting `decidedAt` (O-1 to O-4).**

| Item | Choice | Recommendation | Compatibility impact |
|---|---|---|---|
| O-1 | Adopt `match-decision-v3`, or keep SD-5's run-level decision time for Phase 5 | **Keep SD-5 for Phase 5.** Adopt v3 only together with the next successor scoring label. | None now. R-B10 stays Partial (run-level time only). |
| O-2 | If adopting: a successor scoring label, or ruling that `match-scoring-v1` may write v3 | **Successor label.** The alternative contradicts MS §7/§7.2. | Every decision under the successor gets a new `inputDigest` and a new `md2` ID. It needs a successor RR, a J10 time parameter, a new Production configuration and its acceptances. Frozen runs and the published report are untouched. |
| O-3 | Should the RR successor check that a derived record's `decidedAt` is not earlier than its cited decisions? | **Yes.** | The check is deterministic and refuses only, and it affects the successor RR alone. |
| O-4 | If equality under the label-free bridge holds, may the published report describe the successor's decisions? | **No.** A successor's decisions need their own evaluation under a new freeze. | None. The published report keeps describing `match-scoring-v1` only. |

**3. Live LLM adjudication.** The deliverable does not strictly need it: R-B6, R-B9 and R-G2 are met by the schema, the abstention rules and the stub. Without it, though, R-E3's "LLM-adjudicated" path has no measured accuracy. If you want that number, here is a separate, bounded proposal:

- **Prerequisite:** a successor prompt pin that fixes the U+0085, U+2028 and U+2029 end-marker blocker.
- **Model:** `claude-opus-5-5` (input $4, output $20 per million tokens). `claude-sonnet-5-5` and `claude-haiku-5-5` are cheaper options, if you prefer one.
- **Allowed fields:** the LA card fields only, meaning titles, years, venues, author names with positions, and DOIs. No labels, no notes, no ORCIDs, no gold data.
- **Pairs:** the 47 band pairs among the 200, run post-hoc. This requires a new freeze manifest and your authorization under EV §11. The result would be reported as post-hoc, never as held-out.
- **Bounds:** at most 300 calls, each capped at 6,000 input and 500 output tokens. The worst case is about $10.20, so I propose a hard stop at $15. Results are cached by input hash (R-B7).

**4. DRAFT spec acceptance.** This is only needed if you want R-B1 and R-B3 to move beyond Partial.

- Decide OQ-EI-5 first, then the EI spec, then CF3.
- Decide OQ-EI-1: is a preprint the same WORK as its published version? The owner recommends treating them as distinct and abstaining.
- Decide OQ-EI-2: route Zenodo DOIs to the repository-URL namespace? The owner recommends yes.
- Confirm PC-11, which CF3 inherits.
- Decide whether to authorize the two verification tasks, which need the hosts' documentation: OQ-EI-3 (entity-resolution-engineer) and OQ-EI-4 (dataset-engineer).

**5. Threat residuals R1–R4.** Accept each one or route it to its owner:

- **R1:** a poisoned record that copies a DOI and the bibliography is ACCEPTED. Owner: entity-resolution-engineer.
- **R2:** a mention pair is ACCEPTED even when its work pair is in conflict. Owner: entity-resolution-engineer.
- **R3:** one same-snapshot DOI duplicate turns every pair of the genuine record into CONFLICT. Owner: entity-resolution-engineer.
- **R4:** `GraphEdge` evidence is not checked for existence. Owner: spark-engineer or hadoop-engineer.

Also still open: N-5, a `.gitignore` entry for `pool/` (build-engineer). The audit's residual false negatives (record 874) are listed for your information only.
