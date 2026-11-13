# Record 767: return to the human, order 755 (held-out evaluation complete)

- **Report:** `/home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5/` (`er-evaluation-report.md` `3268d029…`, `er-evaluation-report.json` `4a876824…`). It is the first published result, held-out, from one attempt that COMPLETED (record 766).
- **Evaluated rows:** b2 176 (WORK 44, MENTION 132) and 4e 24 (WORK 5, MENTION 19).
- **Metrics, the stub's contribution and the independent recomputation:** record 766.

## Deliverables of Phase 5 (record 558 IDs)

**Complete:**
- **R-B4** versioned scoring and thresholds: match-scoring-v1 and match-thresholds-v1, accepted.
- **R-B5** conflict detection: the CONFLICT outcome and its guards.
- **R-B8** four outcomes and a pair review queue: J10 and queue runs.
- **R-B9** evidence hierarchy, as match paths.
- **R-E1** 200 reviewed pairs.
- **R-E2** P, R, F1, confusion and coverage, plus unresolved and conflict rates, separately for WORK and for MENTION (pair and cluster level).
- **R-E3** by match path.
- **R-E4** error analysis "where available": no false positive exists; the false negatives are listed.
- **R-E6** the evaluation report.
- **R-G1 to R-G6:** R-G1 is surfaced as a check; R-G6 rests on L1 to L4, the freeze and the held-out label.
- **R-X2** deterministic work stays in code.

**Partial:**
- **R-E5** sensitivity: the grid and the T_L sweep are post-hoc; the guard and G_S ablations were not computed.
- **R-B6, R-B7, R-X1** LLM adjudication: the strict JSON schemas, the validator and the cache key exist, but only the offline stub runs (zero real adjudication coverage).
- **R-B10** per-decision fields: md2 has no `decidedAt`; the decision time comes from run-outcome.
- **R-B1** identifier namespaces: no arXiv, Semantic Scholar or repository-URL namespace.
- **R-B3** features: v1 in use; citation neighborhood and source reliability are absent.
- **R-X3** threat model.

**Open:**
- **R-B11** the `match-decisions/policy=/run_id=` export layout.
- **R-X4 to R-X6** D07 and final report §8 (documentation-engineer).
- A live LLM adjudication authorization, which would also need the U+2028 rendering successor label.
- Test hardening A-1 (record 760).
- The `IssuedPackageManifest.TopKeys` defect (ER condition C4; needs a new freeze manifest).
- A larger development set.
- Retention of the real-728 runs and the `/home/namkhanh/scholarchain-e2-c4-32b660f` worktree.

No push, AWS, external LLM or tuning.
