# Record 804: return to the human, order 768 (remaining Phase 5 local deliverables)

The order's limits held:
- the published report, freeze 2ccedbb5, the C4 worktree and the private run artifacts are unchanged (34 of 34, record 803);
- no return file was opened, and nothing ran on the 200 labels;
- there was no push, AWS, external LLM, acquisition or tuning.

The full `sbt check` passes (record 803). Commits C8 to C13 use exact allowlists.

## Acceptance table, keyed to record 767

| Item (record 767) | State now | Evidence |
|---|---|---|
| R-X4 D07 | **Done.** `docs/phase-05-entity-resolution-D07.md` | 777, 791, 796, 798, 802; review 780 Part 3, 800 APPROVE |
| R-X6 final report §8 | **Done** (§8 only; the other sections are not written) | same as above |
| R-B11 export layout | **Done locally.** `LocalDecisionExportRunner` writes `match-decisions/policy=match-scoring-v1/run_id=<run>/`. b2: 2,347 records (392/1,353/582/20). 4e: 24 records (19/0/4/1). Parts are byte-identical to Dc's, and the output is deterministic. S3 is not done. | 781, 792; reviews 785, 795 APPROVE |
| A-1 test gap | **Closed.** A mutation run shows the new test bites. | 774; review 780 Part 2 APPROVE |
| Issued-manifest reader (C4) | **Fixed in r8.** The reader accepts and verifies the 17-member shape and refuses the 14-member shape. The frozen evaluator is unchanged. | 775, 787; reviews 780, 790 APPROVE |
| R-B10 `decidedAt` | **Partial.** The successor `match-decision-v3` is specified (DRAFT D2 `8f32c6f8…`) and its codec implemented additively in core for both build variants. It is not adopted. | 776, 782, 787; review 790 APPROVE |
| R-E5 ablations | **Support done.** Root cause: the evaluator predated the core scorer. A core `evaluateUnderVariant` API now exists, the ablations are wired, a self-check runs before labels, and a label-free `decisionsOnly` count exists. Synthetic results only; **no number exists for the 200 pairs.** | 775, 782, 787; review 790 APPROVE |
| R-B6, R-B7, R-X1 live LLM | Open. Offline stub only. | — |
| R-B1, R-B3, R-X3 | Partial, unchanged. | 767 |
| A larger development set | Open. | — |

## Remaining gaps: dependency and owner

| Gap | Concrete dependency | Owner |
|---|---|---|
| S3 copy of the export | A separate human authorization. The `decision-export-completion-v1` contract has to move into core first (review 785 F5). | storage-engineer, Phase 7; domain-engineer for the contract |
| Adopting R-B10 v3 | Human decisions O-1 to O-4 on the D2 spec. Then a successor scoring label, a successor RR, a J10 time parameter, and a new Production configuration with its acceptances. | human; then ER, domain, hadoop |
| A numeric ablation supplement on the 200 pairs | A separate human authorization. The run is **post-hoc and not held-out** (proposed run below). | human; orchestrator; ER |
| r8 freeze completeness (review 790 F3-1) | Any r8 freeze must pin `Ablation.scala` and core `MatchScoringVariants.scala`. | orchestrator; ER |
| R-B1 identifier namespaces | New namespaces for arXiv, Semantic Scholar and repository URLs, with a policy. | domain, ER |
| R-B3 features | A successor feature label adding citation-neighborhood and source-reliability features, then a new evaluation. | ER, hadoop |
| R-X3 threat model | An adversarial test plan for poisoned and fabricated identifiers at the LLM boundary. | test-engineer, rag-engineer |
| Live adjudication | The minimum decision below. | human; rag, ER |
| Final report §1–7 and §9+ | The later phases. | documentation-engineer |
| Optional INFO items | Review 795 N1 (wording, hadoop); review 790 F3-2 to F3-4 (ER); review 790 F1-1 and F1-2 (domain). | as named |

## Minimum separate decisions

- **Live LLM adjudication.**
  - The human accepts a successor of `llm-adjudication-v1` that fixes the open U+2028/U+2029/U+0085 end-marker blocker (`prompt-pin.json` `liveBlockers`).
  - The human authorizes external calls, naming:
    - the model and its version;
    - a call and cost bound (`maxAdjudicationsPerFill`);
    - the data that may be sent (card fields, never labels).
  - A new Production configuration is accepted.
  - Any result on these 200 pairs is post-hoc and not held-out.
- **Additional data.**
  - The human authorizes a new bounded acquisition (dataset-engineer), giving its sources, size and licence.
  - That allows a new candidate run, a larger and fully disjoint development set, and fresh labels drawn independently of the decisions.
  - Fresh labels are the only route to a new held-out claim (EV §9 item 3).

## Proposed post-hoc ablation run (not authorized and not run)

1. Commit r8, adding the F3-1 pins.
2. Write a new freeze manifest F2 (schema `er-evaluation-freeze-v1`). It pins the r8 tool sources including `Ablation.scala`, and core `MatchScoringVariants.scala`, with the same policies, runs and packages as 2ccedbb5. Validate it with `check-freeze` against a detached worktree at that commit.
3. Write a new authorization that cites F2, with:
   - `heldOutResultFreezeSha256: "2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad"`;
   - `labelsSeenDuringTuning: false` (no policy changes);
   - a new private directory, `/home/namkhanh/scholarchain-er-private-posthoc-<F2-8hex>`;
   - a new report location, `/home/namkhanh/ScholarChain/docs/phase-05-evaluation-posthoc-<F2-8hex>`;
   - the same return paths and SHA-256s.
4. Run: `java -jar <r8 jar copy> evaluate --authorization <auth> --freeze <F2 copy> --repo-root <detached worktree at F2's commit> --report-dir <abs post-hoc location>`
5. The report is labeled "**not held-out (report under freeze manifest <F2>, published after the held-out result under freeze manifest 2ccedbb5…)**", under the POST-HOC sensitivity heading. It never replaces or averages with the held-out result (EV §9).

## Commits (local, exact allowlists, not pushed)

C8 to C13: see the commit records under `commit-c8-768/` to `commit-c13-768/`, with their SHAs in the final summary.
