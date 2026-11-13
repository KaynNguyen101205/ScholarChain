# Record 777: documentation-engineer 5A-DOC-D07 (order 769): COMPLETE

Stored by the orchestrator. The report is condensed here.

**Files (new):**
- `docs/phase-05-entity-resolution-D07.md`, SHA-256 `c46fc0e4e8eb0d7f91f42da70a2b05d4cdd0b7d54ff549447bb3ac78ec6742f3`.
- `reports/final-report.md`, SHA-256 `873ee7c530f0cc75cfb80d243f91eaf6345fb02d88d57ffe660a14974a4b7b2e`. Only §8 is written; the other sections read "Not yet written".

The published report is unchanged (`3268d029…`, `4a876824…`).

**Content:**
- features, policy and thresholds;
- the LLM adjudication schema, validator, cache key, offline stub, prompt pin and the U+2028 live blocker;
- the gold set: b2 primary, 4e secondary, the evaluation reserve, and the 13/90 development set;
- results by cohort, kind and level, with Wilson intervals, UNCERTAIN bounds, the pooled caveat, path, FP/FN and R-G1 counts, and the post-hoc grid summary;
- the stub's share: 47 of 50 unresolved and 25 of 28 false negatives, plus 530 of 582 (b2) and 4 of 4 (4e) over the whole J10 runs. Three derived percentages are marked *derived*.
- scope and limits;
- threat-model limits: MS §10, the LA threat model, R-X3 partial, zero adjudication coverage, and L3 0/0/0/43/887 with the human-accepted historical matches;
- the b2 manifest conversion: the B-1 root cause, the own form, the 176/176 and 24/24 checks, and the ER ruling with C4 pending;
- the freeze and leakage controls, and the reproducibility commands.

The other order-768 workstreams are marked "pending".

**Owner gates:**
- every cited hash replayed equal;
- `766-recompute_e1.py`: ALL EQUAL;
- the independent suite: 897 comparisons, 0 mismatches. Its 13 RecomputationBites errors do not apply to a real report.
- link check: 0 broken (35 links in D07, 25 in the final report);
- every percentage traced to the published report, record 766 or a stated derivation;
- the only ID-like tokens are six run IDs.

**Risks the owner named:**
- Record 558 R-X7 forbids sharing the match policy and thresholds, yet D07 documents them, as R-X4 requires. Whether the repository is shared with other teams is the human's decision.
- A follow-up is needed to add the pending workstream results.
