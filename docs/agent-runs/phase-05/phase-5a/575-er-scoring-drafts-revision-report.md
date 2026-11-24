# Record 575: entity-resolution-engineer 5A-ER-SCORE-R1: drafts revised for review 571 (order 572)

Stored by the orchestrator. Text only; all four files stay DRAFT.

**Orchestrator verification (observed):**

| File | sha256 |
|---|---|
| `match-scoring-v1.md` (MS) | 80029ab8c38b998c0fbf2141ed35c2b688d082c4a11a44ee05ec6bd404db54a9 |
| `llm-adjudication-v1.md` (LA) | fc8ef6fe37f45bc256993e3e6b70dc052da49c5af8a36ef342b977bf640af386 |
| `er-evaluation-v1.md` (EV) | 40156f2beb63847c83e11c2805f215a762788b559eb2c2d7caba343e15ba2f41 |
| `scoring-decision-sheet.md` (DS) | 238f0fa6ab2eeadabc5a4d4266606ebb126945871c8415bb9630dc3dac5dd1bc |

1,096 lines in total. researcher-resolution-v1 is unchanged at d537eacd….

## Dispositions (owner)

**MEDIUM, all fixed**
1. MS pins LA. The placeholder `PENDING-LA-ACCEPTANCE` is filled at MS acceptance: LA is accepted first, then the MS bytes with the pin filled. J10's accepted set holds the MS hash only.
2. The preimages use the exact `WORK_WORK` / `MENTION_MENTION` bytes, with framed prefixes and canonical decimals.
3. §0.1: any comparison with a non-PRESENT feature is false, and "is not = v" is its negation.
4. The guard is now a "supporting group" with a sum ≥ G_S = 10, and TEAM_SIZE_UNKNOWN gives 0 when either author count is 0. The rationale is restated as the exact enumerated accept set. Thresholds, W ranges and grid values are unchanged. New example E11 (the review's case) is now UNRESOLVED.
5. Disjointness is checked by the orchestrator-run selection tool: ten zero-intersection counts, a refusal on any non-zero count, a planted-overlap negative control in its review, and the counts bound in the freeze manifest.
6. LA `inputHash` field 5 = the Dc J01/J02 `completionSha256`, and J10 recomputes and checks the cache input.

**LOW**

7. The stub's code order is fixed: `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`.
8. Tier 2 requires `initialsCompatible` is not = 0.
9. New SD-11 (recommended: hold) with `P-SAME-WORK-POSITION-GUARD` (E12).
10. `score` is null on CONFLICT and UNRESOLVED; `POINTS=<W>` stays on every record.
11. The pair queue item drops the leaning fields and adds features plus a neutral closed `queueReason`.
12. A stub ref resolves by recomputation; no stub record is persisted.
13. EV §13 adds leakage guards L1–L4.
14. Return-CSV labels use ASCII-only folding; non-ASCII input is refused.
15. The 24-pair file is correctly cited, with assumption A-2 (wrong columns → refuse).
16. Private outputs go to a human-named directory outside the repository and outside the return-file directories.
17. The cluster mapping is five ordered rows, first match wins.
18. J11 runs on both sets; the manifest gains the development digest, the zero counts and the leakage results.
19. SD-8 states the re-identification risk; features stay in the private error file.
20. Recorded, not closed: SD-14 and EV §12 propose that the orchestrator author the selection tool and the L3 scan under `pool/`, review them and run them once. **Pending human confirmation.**
21. E2 and E6 inputs are fully stated.

**New decision-sheet items**
- **SD-12:** development supply (record 570). Recommended: all remaining pairs, up to 150 per kind.
- **SD-13:** SYNTHETIC input under Production (records 568, 573). Recommended: a symmetric REFUSED guard in J10/J11 before the run directory exists. Implementation by hadoop, with an ER consult.

**Owner risks:**
- Nothing is measured, and there are 0 calibration pairs.
- With the stub, every band pair is UNRESOLVED, so the unresolved rate is higher.
- G_S and the same-work guard reduce tier-3 coverage on purpose.
- Band-pair md2 IDs depend on the J01/J02 completion hashes.

**Next:** code-reviewer re-review (order 576).
