# 4K plan review 01: code-reviewer, REQUEST_CHANGES (orchestrator's record of the read-only verdict)

**Reviewed:** `01-checkpoint-and-dataset-routes.md` and `02-plan-and-work-order.md`, against `00`. HEAD `27ec567`.

**Verdict:** REQUEST_CHANGES. 1 HIGH, flagged as a HUMAN-STOP; 5 MEDIUM; 5 LOW.

**Verified accurate:**
- the README lines :437, :443, :447, :451, :1131 and :3054;
- Course HQ item 1;
- 4G D10 = 29, D15 = 33 and C4 = 28;
- the 4I funnel: 57 → 14, split T1 2, T2 1, T3 11, T3-B 6;
- the manifest DEC-1 entry at :42-46 and the DEC-3 entry from :53;
- the Phase 3A lines;
- the 4J record citations;
- the reader lines :499, :553, :669, :673, :688, :690, :697-711 and :721.

**Confirmed sound:**
- the Scala boundary and the ownership of 4K-0;
- "every cohort iD is already in HEAD", which holds by construction;
- the records reconstruct no I6 material and state no 4I per-slot outcome;
- skipping row decode on a digest mismatch cannot change a refusal code or the stage order: stages 1-2 open no data, stage 3 reads only `FileDigest`, the for-comprehension short-circuits before stage 4, and `verified` still throws on a re-read.

| # | Severity | Finding | Fix (addressed in `04`) |
|---|---|---|---|
| 1 | HIGH, HUMAN-STOP | If K-3e includes the two 4I pilot iDs, which HEAD already names with their anchor DOIs (`next-slice-4i/03:86-90`), the anchor projection and per-tier counts would disclose the results that D-8 withheld for those iDs. With T1 = 2, one member is slot A | State the consequence. Offer exclusion (N = 12), private rows for those iDs, or an explicit human ruling on D-8's scope. Note that single-member tiers are per-iD by construction |
| 2 | MEDIUM | K-3c tracks raw iDs paired with ORCID-retrieved listing data. That reverses the 4I rule (`next-slice-4i/03:115`; D-5b) without saying so | Say so in K-3c, with a hashed-iD alternative |
| 3 | MEDIUM | Q1-Q6 are misstated as OPEN and "not in retained evidence". `phase-4i/03` and `06` hold the documented answers, which were read and not observed | Cite them. Narrow 4K-A and K-3f to the residuals |
| 4 | MEDIUM | The anchor projection cannot replay CONFLICT, cannot test the `self`-relationship rule, and may not be schema-conformant | Keep every group or summary with any external ID equal to an anchor DOI. Use distinct, versioned redaction tokens instead of dropping values. Review `lastModified` |
| 5 | MEDIUM | The `sourceClass` vocabulary is binary, but 4I settled four kinds | Reuse client, own iD, other iD, and absent or IMPLIED, with no values |
| 6 | MEDIUM | N-1: (a) the Spark reader does not enforce 64 MiB; (b) `bytes + 1` can overflow; (c) a path with no expected entry has no bound; (d) the same-size tamper case and the `read()`, `skip` and `mark` behaviour are missing; "decoded" is undefined | Correct and add the checks |
| 7 | LOW | The Semantic Scholar and OpenCitations comparison omits facts recorded in Phase 3A | Add them |
| 8 | LOW | K-3a does not name what N = 14 supersedes, and the "reuses scripts" claim is overstated | Name each superseded item and reword |
| 9 | LOW | Funnel precision: D10 is "at least one" DOI; "five samples" lists four; T3 drops "J1 work"; the coverage unit is unclear | Correct |
| 10 | LOW | The "strongest identity evidence" wording overclaims | Attribute it to the course and restate the scope |
| 11 | LOW | 4K-E does not state its Scala variant | State Scala 3 with `core` |

**Orchestrator disposition of the HUMAN-STOP.** The reviewer asks that the human rule before DEC-3 is put to them. The ruling is itself a sub-decision of the DEC-3 package (K-3e and K-3c). So `04` puts it to the human explicitly, inside the decision text:
- The **recommended default** excludes the pilot iDs and tracks hashed iDs. Neither touches D-8.
- **Including the pilot iDs** requires an explicit D-8 scope ruling.

The re-review will judge whether this resolves finding 1.
