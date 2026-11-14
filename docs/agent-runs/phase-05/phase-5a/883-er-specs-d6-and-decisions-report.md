# Record 883: entity-resolution-engineer 5A-ER-876 (order 879), COMPLETE: DRAFTs at D6 and decidedAt decisions recorded

Stored by the orchestrator in condensed form. The orchestrator verified the three hashes and line counts itself. The owner ran no code, no sbt and no network access, and made no commit. All 12 accepted or frozen policy hashes are unchanged, and the freeze `2ccedbb5` was not touched.

| File | Hash before | Hash after (SHA-256) | Lines |
|---|---|---|---|
| `exact-identifier-v2.md` | D5 `25651139…` | D6 `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80` | 637 |
| `candidate-features-v3.md` | D5 `533b52d9…` | D6 `a7a0835fe4a1cbd012aa6eea518d0d2e770dcf7cb87926fdd1975ffccbea2bdd`, written against EI D6 | 740 |
| `match-decision-v3-decided-at.md` | D2 `8f32c6f8…` | D3 `e82a01bdfe58d3c802d131e808d3404771be80031663126768cf98a671c49982`, still DRAFT | 168 |

## Order 879 items

### A1: OQ-EI-5

The owner chose to fold the identifier annex into CF3 first.

- **New WORK entries.** CF3 adds five: `arxivDisjoint` (14), `arxivShared` (15), `repositoryShared` (20), `s2CorpusShared` (21) and `s2PaperShared` (22). Entries 14–32 of D5 were renumbered, and every move is listed. No definition changed.
- **New sections.**
  - §2.7: bound identifier label.
  - §2.8: value sets and the two DX differences. Routed prefixes are excluded. Location DOIs, including `primary_location` and `best_oa_location`, are counted but not observed.
  - §2.9: a full restatement of CF1 §2.7 over the new namespaces.
- **EI §7** is now a table of pointers.
- **Rename.** The sets SP and SC become S2P and S2C, because SC collided with the source class.

### A2: OQ-EI-1

The decision is quoted in EI §5.1.2.

- **Automated identifier path (EI-PC-12).** An explicit source link must be self-asserted, typed as a version relation, and must name the other side.
- **No field the specs read qualifies.** Crossref `relation` would qualify, but it is not requested.
- **Result.** `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` stays UNRESOLVED. R-EI-8 makes `X-W-ARXIV-SHARED` abstain when a pair may be a preprint and its DOI-less publication.
- **Human-review rule.** It is stated from the gold-labelling guide. The frozen labels are unchanged.

### A3: OQ-EI-2

The "keep both" text is deleted. FP7, R4 and R5 stand.

### A4: OQ-EI-3 and OQ-EI-4 (record 878)

- **GitLab.** The top-level list is replaced with the documented one, and the documented project names are added as a last-segment refusal.
- **GitHub and Bitbucket.** Their lists are marked as undocumented by the host. A refusal on them means abstention.
- **EI-PC-2** is recorded as supported.
- **EI-PC-10** now also reads `primary_location` and `best_oa_location`, de-duplicated by raw text against `locations`, with the new counter `LOCATION_URL_DUPLICATE`.
- Both verification tasks are closed in §12.2.

### A5: acceptance versus adoption

Both files have a row stating that accepting a DRAFT is not production adoption, and that the evaluated configuration is unchanged.

### A6: PC-11

PC-11 is not decided. Its text is in `candidate-features-v1.md` §11, line 311: "**PC-11** (kept by the policy owner under repair order 4E-ER-POLICY-2, F4; **for human confirmation**) …".

Worked example: the title `on the the road` gives `title.tokenCount` = 3 under PC-11 (distinct tokens) and 4 under list length.

**No human decision on PC-11 is recorded anywhere.**

### B: decidedAt

`match-decision-v3-decided-at.md` §9, "Human decisions (record 876)", records O-1 to O-4 as decided:

- R-B10 stays Partial, with run-level time for Phase 5.
- Any v3 adoption needs a successor scoring label.
- The successor RR must carry the chronology check.
- The published report stays scoped to v1.

### C: R1–R3 follow-up

These are documented limitations of the frozen run, and no policy changed. Proposed follow-ups, owned by entity-resolution-engineer:

| Residual | Proposed follow-up |
|---|---|
| R1 | A successor scoring label that requires independent corroboration of a shared DOI. This needs acquisition and an evaluation. |
| R2 | A successor features and scoring pair that exposes work-level conflict and decision state to mention pairs. |
| R3 | Measure side-conflict prevalence on real runs. Then evaluate routing those cases to UNRESOLVED with review items. |

## Vector counts and reversal check

- **EI:** 147 vectors, of which 135 are core (A 37, R 32, S 15, G 44, FP 7) and 12 are XC. New: R26–R32 and G40–G44.
- **CF3:** 60 vectors (T 16, Q 6, C 7, M 7, RE 7, IX 17). New: IX1–IX17.
- **Reversal check against D5:** 144 of 145 EI rows are byte-identical. In the remaining row, FP7, only the reason cell changed. Every CF3 vector row is byte-identical.

## Judgement calls the owner flagged for review

1. EI-PC-12's strict definition of an explicit link.
2. The R-EI-8 addition.
3. PC-49/PC-50: the binding of CF3's identifier label.
4. The new GitLab project-name refusal.
5. The old-style arXiv archive list is still the owner's list.

## Next steps

- code-reviewer reviews EI D6, then CF3 D6, then the decidedAt DRAFT D3 (order 884).
- domain-engineer then updates the unwired code (order 885).
- Acceptance is the human's decision, EI first.
