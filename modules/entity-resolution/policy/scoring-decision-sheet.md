# Scoring-policy decision sheet (decisions recorded; each policy is accepted by its own Status row)

| Item | Value |
|---|---|
| Owner | `entity-resolution-engineer`, who prepared it and records the decisions. The human decides. |
| Status | **DECIDED.** The human selected SD-1 to SD-14 in human order record `609` §2 (stored 2026-11-11). Each item below quotes that decision verbatim and names where it is implemented. Each of the three policies that implement the decisions is **DRAFT** until the human accepts its exact bytes, and its own Status row shows which it is. |
| Authority | Work order 5A-ER-SCORE (`565`); human order `556` §3; human order record `609` §1 and §2. Revision R1: work order `572`, for review `571`. Revision R2: work order 5A-ER-SCORE-R2b (`610`, resuming `578`), for review `577`. Revision R3: work order 5A-ER-SCORE-R3 (`619`), for review `618` and `domain-engineer`'s reconciliation (record `619`). |
| Policies | `match-scoring-v1.md` (MS), `llm-adjudication-v1.md` (LA), `er-evaluation-v1.md` (EV), in this directory; each one's Status row states whether it is accepted. |
| Acceptance procedure (exact final bytes) | This sheet is a decision record, not a policy. It needs no acceptance edit, and no run, gate or freeze manifest binds its bytes. The policies are accepted in this order: (1) **LA first**, by an edit of LA's Status row alone, after which the orchestrator reproduces LA's SHA-256; (2) **MS second**, whose acceptance edit changes its Status row and replaces `PENDING-LA-ACCEPTANCE` in its "Inputs, pinned" row with LA's accepted SHA-256, after which the human accepts the resulting bytes and only MS's hash enters J10's accepted scoring set; (3) **EV third**, by an edit of its own Status row alone, after MS and before the freeze manifest is written. Whether an acceptance edit has been made is shown only by each policy's Status row. |

**The basis of every option.** No human label was read. None of the 200 reserved pairs, their cards or their return files was used. Every number is an a-priori choice with its written reason, and none has been measured. There is no empirical calibration of any kind (§Limits).

## SD-1. Combination method

**DECIDED (record `609` §2):** "SD-1: tiered rules plus the a-priori integer evidence sum, with G_S = 10 and the N1 named-agreement condition." Record `609` §1: "Fix review 577 N1: a supporting group must fire a named agreement row and meet G_S, rather than qualifying through incidental points alone."

**Implemented as (MS §1 to §5).**
- Tiers: exact ID, then deterministic bibliographic, then probabilistic, then LLM band.
- The probabilistic sum `W` adds integer weights in tenths of a bit, grouped as TITLE, YEAR and AUTHORS for WORK, and as NAME, WORK_CONTEXT and COAUTHOR for MENTION. `score` is a logistic display of `W`, never a probability.
- Guards: an accept needs two supporting groups (exactly as in (b)), no side conflict and, for MENTION, not a same-work pair at different positions (SD-11).

**(b) What a supporting group is, exactly as enforced (MS §5.1).** A group supports an accept when it **fires at least one named agreement row and its sum is at least `G_S = 10`**. The named rows are: TITLE `TITLE_TOKENS_EQUAL`, `TITLE_TOKENS_EQUAL_SHORT`, `TITLE_J_GE_90`, `TITLE_J_GE_70`; YEAR `YEAR_DIST_0`; AUTHORS `FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_80`; NAME `NAME_FOLDED_EQUAL`, `FAMILY_AND_GIVEN_EQUAL`, `FAMILY_EQUAL_INITIALS_COMPATIBLE`; WORK_CONTEXT `SAME_WORK_DOI`, `SAME_WORK_TITLE`; COAUTHOR `COAUTHOR_GE_3`, `COAUTHOR_2`, `COAUTHOR_1`. Consequences:
- AUTHORS is the only group whose result the named-row condition changes. Review 577 N1's case (`FIRST_FAMILY_ABSENT`, `AUTHOR_J_GE_50`, `TEAM_SIZE_EQUAL`, sum +10) no longer supports, so its W = 50 WORK pair is UNRESOLVED through `P-SINGLE-GROUP-GUARD` (MS E13).
- `AUTHOR_J_GE_80` with `FIRST_FAMILY_DIFFERENT` and `TEAM_SIZE_EQUAL` (sum +10) still supports, as a genuine author agreement with a likely author-order difference (MS E14).
- The WORK accept set over the weight lattice went from 203 to 198 cells (5 removed, none added); the MENTION accept set is unchanged (MS §6 item 2).
- Not selected: `G_S = 15` with the named-row condition, and `G_S = 1` with no named-row condition (the 566 "positive group" reading of the guard). Both, and the R1 group-sum reading (`G_S = 10` with no named-row condition), are kept as ablations only (EV §6, variants (iii), (ii) and (i)). Every ablation changes the guard only: the weights stay frozen, including the R1 team-size rule (a count of 0 gives `TEAM_SIZE_UNKNOWN`), so variant (ii) is not the 566 scorer.

**Options considered.** (1) **Selected**: tiered rules plus an a-priori integer evidence sum. (2) Fellegi–Sunter with a-priori m and u tables: the same shape with more parameters. (3) Fellegi–Sunter with u, and optionally m, fitted by unsupervised EM over development pairs: weakly identified on one venue-year, and the supply is small (SD-12). (4) Rules only, with no score: no threshold to analyse, no band, very low coverage.

## SD-2. Threshold values

**DECIDED (record `609` §2):** "SD-2: accept W >= 38; reject W <= -9; LLM band 9 through 37; unresolved without LLM -8 through 8. Keep all specified corroboration and acceptance guards. Record that these thresholds and weights were chosen before evaluation and are not empirically calibrated."

**Implemented as (MS opening statement and §6).**

| Threshold | On `W` | On `score` (comparison only) |
|---|---|---|
| Accept | `W ≥ 38` | ≥ 0.93 |
| LLM band | 9 ≤ `W` ≤ 37 | 0.65 to 0.93 |
| Unresolved without LLM | −8 ≤ `W` ≤ 8 | 0.35 to 0.65 |
| Reject | `W ≤ −9` | < 0.35 |

Every corroboration guard of tier 1 and every acceptance guard of tier 3 is kept. MS and EV §7 state that **these thresholds and weights were chosen before evaluation and are not empirically calibrated**. Not selected: a stricter accept at 0.95 (`W ≥ 43`) or 0.97 (`W ≥ 51`), and no LLM band. Both accept values stay in the post-hoc sensitivity grid (EV §6), which is never used to choose.

## SD-3. Exact-ID auto-accept and conflict behaviour

**DECIDED (record `609` §2):** "SD-3: corroborated exact-ID acceptance and contradiction reading (i). Preserve explicit conflict/rejection reasons. Identifier disagreement must never be silently accepted."

**Implemented as (MS §3.1, §4.1).**
- A shared DOI (WORK) is ACCEPTED unless the title overlap is below 0.3 or `W ≤ −9`, in which case it is CONFLICT. A shared ORCID (MENTION) is ACCEPTED only with a positive name group and `W > −9`; an incompatible name makes it CONFLICT, and a name that cannot be compared makes it UNRESOLVED. A J04 side conflict on a shared identifier is always CONFLICT.
- Reading (i): disjoint identifiers with `W ≥ 9` are CONFLICT (`ID_DIFFERENT_EVIDENCE_SAME`), and with `W ≤ 8` they are REJECTED (`DOI_DISJOINT` or `ORCID_DISJOINT`).
- **Never silently accepted:** every identifier disagreement is decided by tier 1, as CONFLICT or REJECTED, with its rule ID and reason codes, and no tier ever accepts a pair with a J04 side conflict (MS §3.1, new paragraph).
- **Explicit side-conflict reason (revision R3, domain B1):** every decision record of a pair with a J04 side conflict carries `SIDE_ID_CONFLICT` exactly once, as the last code of part (2) of the reason-code order, whichever tier and rule decide it (MS §3.1 "Side-conflict code rule", §7; examples E15 and E16). Before R3 a side-conflict pair decided by `P-REJECT`, `P-SINGLE-GROUP-GUARD`, `P-LLM-BAND`, `P-UNRESOLVED-BAND` or a disjoint-identifier row carried no side-conflict code. Outcomes and the accept set are unchanged.
- Not selected: unconditional auto-accept; no auto-accept; the strict reading (ii).

## SD-4. LLM adjudication in the frozen evaluation

**DECIDED (record `609` §2):** "SD-4: use the offline abstaining stub for this freeze. Mark its routing volume and zero real adjudication coverage explicitly. No external LLM call is authorized."

**Implemented as.** Band pairs are routed to the stub, which abstains, so they are UNRESOLVED `LLM_ADJUDICATED` with the stub's three tier-4 codes (MS §5.3, §5.4; LA §5). Every report states the routing volume and "zero real adjudication coverage" (LA §1 item 6, §5; EV §4.4, §7). LA's Status row records that no external call is authorized. Not selected: no LLM path; a live LLM before the freeze (LA §6 lists what that would need).

## SD-5. Contract version changes

**DECIDED (record `609` §2):** "SD-5: use the three proposed additive contracts, the run-level timestamp, null scores on CONFLICT/UNRESOLVED, and the reviewed score/POINTS distinction. Preserve frozen md2/RR contracts."

**Implemented as.**

| Contract | Why | Where defined |
|---|---|---|
| `pair-review-queue-item-v1` (ID `prq1:`) | `review-queue-item-v1` is frozen with its two resolution kinds, and the requirement asks for a pair-level queue (R-B8) | MS §8, including its `provenance` (review 577 N4) |
| `llm-adjudication-output-v1` | the strict model-output schema (R-B6, R-X1); the core validator is used by J10, and the JSON Schema belongs to `rag-engineer` | LA §2.2, §2.4, §3 |
| `llm-adjudication-record-v1` | the cache entry (R-B7), now with `promptSha256` (rag F11) | LA §2.3, §5 |

- **Timestamp (R-B10):** the decision run's `startedAt` and `endedAt` in `decision-run-outcome-v1`, reached through `provenance.runId` (MS §7.2). No `decidedAt` member.
- **Confidence (R-B10):** `score` on ACCEPTED and REJECTED records only, null on CONFLICT and UNRESOLVED (RR §9 #5), never presented as a probability; the integer `W` on every record as `POINTS=<W>`, as evidence (MS §5.2).
- **Frozen contracts:** `match-decision-v2` and every RR contract are unchanged (MS §7). The LA pin and the acceptance order are in the header of MS and LA.

## SD-6. How the official thresholds example relates

**DECIDED (record `609` §2):** "SD-6: use the numerical example thresholds under the repository's match-scoring-v1 configuration label. Do not describe the example as a mandatory course accuracy target."

**Implemented as.** The README example (accept 0.93, reject 0.35, LLM band 0.65 to 0.93; record `558` R-B11) gives the boundaries of `match-thresholds-v1`, under the label `match-scoring-v1`, not the example's label; `matching.policyVersion` must be `match-scoring-v1` (MS §6). MS §6 and EV §7 state that the example is a configuration example, **not a mandatory accuracy target**. The README's "must be justified and evaluated" is met by the written a-priori reasons (SD-2) and by the frozen held-out evaluation with its post-hoc sensitivity grid (EV §6).

## SD-7. Use of the two evaluation sets

**DECIDED (record `609` §2):** "SD-7: b2 is the primary evaluation cohort, 4e secondary, with a clearly caveated pooled result and separate WORK/MENTION precision and recall."

**Implemented as (EV §1.1, §4.5).** `b2` (176) is the headline; `4e` (24) is secondary and DOI-selected; the pooled table is labeled as mixing two selection rules; precision and recall are always separate for WORK and MENTION, with Wilson intervals.

## SD-8. What the tracked error analysis publishes

**DECIDED (record `609` §2):** "SD-8: keep detailed error features and candidate identities in private evaluation outputs. Use the recommended aggregate/ordinal tracked reporting and state its re-identification limitation."

**Implemented as (EV §5).** The private error file holds `candidateId`, card number, reason codes, `W`, `score` and features, in the private output directory the human names. Each tracked entry is an ordinal with kind, `matchPath`, outcome, `rulesFired` and a one-line diagnosis, plus the private file's SHA-256. The report states the re-identification limitation: anyone who holds the base candidate run can narrow an entry to the candidates that took the same rule path, and when that set is small, can learn that pair's label class. Not selected: publishing features; publishing candidate IDs with error classes.

## SD-9. UNCERTAIN labels

**DECIDED (record `609` §2):** "SD-9: exclude human UNCERTAIN from precision/recall/F1, include it in coverage/rate denominators, and report the proposed bounds."

**Implemented as (EV §3).** The bounds (all UNCERTAIN read as SAME, then as DIFFERENT) are reported for every kind table, the pooled tables and the cluster-level table (record `607` O3), never as the headline.

## SD-10. Development set

**DECIDED (record `609` §2):** "SD-10: development is record-disjoint from the 200 evaluation selections."

**Implemented as (EV §10).** Exclusions (a) to (d), including record-level disjointness on DBLP keys and OpenAlex work IDs, checked on the actual lists by the selection tool (SD-14). Development pairs are unlabeled and serve diagnostics only. Calibration labels, if ever wanted, would need a newly drawn disjoint package under a separate order, and would make the frozen weights a tuned policy for any later claim.

## SD-11. Same work, different slot, same name

**DECIDED (record `609` §2):** "SD-11: hold same-work, different-position, same-name ambiguity for review/stub abstention."

**Implemented as (MS §5.1, E12).** `P-SAME-WORK-POSITION-GUARD` sends such a pair to the band, where the stub abstains, so it is UNRESOLVED and enters the review queue. It is never accepted by tier 3 and never rejected. Reasons: prefer abstaining to over-merging; one wrong cross-slot accept can block a whole component under RR C-3; the common same-slot case is unaffected. Cost: a true author-order difference between the sources goes to review. Not selected: accept and rely on RR C-3; reject.

## SD-12. Development supply (record `570`)

**DECIDED (record `609` §2):** "SD-12: use all eligible disjoint development pairs, up to 150 per kind. Report the actual supply and its statistical limits."

**Implemented as (EV §10).** The measured supply is **WORK 13 and MENTION 90** (short of 150 + 150 by WORK 137 and MENTION 60). Statistical limits, stated in every development report: a Wilson 95% interval for a proportion is up to about 48 percentage points wide with 13 pairs and about 20 points wide with 90; a class seen in 0 of 13 can still hold up to 22.8%, and 0 of 90 up to 4.1%. The WORK numbers are anecdotal, the MENTION numbers locate only large effects, and none measures accuracy. Not selected: relaxing exclusion (c) to pair level; new data (it would need a separate acquisition authorization); synthetic fixtures only.

## SD-13. J10 and J11 under Production and SYNTHETIC-derived input (records `568`, `573`, `583`, `591`)

**DECIDED (record `609` §2):** "SD-13: adopt the symmetric Production guard for SYNTHETIC input in J10/J11. Keep synthetic execution available through the test-only acceptance mechanism. Route the job-level change through Hadoop, ER consult and code review; preserve frozen RR semantics."

**Implemented as (MS §9.1).** Under a Production accepted set, J10 refuses when the evidence class it derives from its bound inputs is `SYNTHETIC`, and J11 refuses when the class it derives at step 8a is `SYNTHETIC`; each stop is REFUSED before the run directory exists. Synthetic chains run under the test-only acceptance mechanism (RR F-17). MS §9.1 item 4 states why no RR listing changes: the guard acts before any run exists, in the acceptance-set choice that RR leaves to `hadoop-engineer`, and every run that still exists gets exactly what RR's listings gave before. `hadoop-engineer` implements it, with an ER consult review before `code-reviewer`. Not selected: consumers check `evidenceClass` only; refusal at the publication boundary only.

## SD-14. Who authors and runs the development-selection tool and the L3 scan

**DECIDED (record `609` §2):** "SD-14: approve the proposed orchestrator ownership for the development-selection tool and L3 scan under excluded pool/. Factory-engineer records this narrow ownership decision. Code-reviewer reviews the tools, including planted-overlap negative controls. Reports contain counts/digests only. No label file is read."

**Implemented as (EV §10, §12, §13).** The orchestrator authors and runs the development-selection tool and the L3 content scan under `docs/agent-runs/phase-05/phase-5a/pool/`, which is excluded from commits; `code-reviewer` reviews them, with the two negative controls of EV §10 item 6 (review 577 N3); reports carry counts and digests only; no label file is read. `factory-engineer` records the decision.

**Open, for the human and `factory-engineer` (review 577 N6).** EV §10 also names the orchestrator, with a reviewed tool, as the owner of the development diagnostics, which give ER counts and distributions only. That extends SD-14 beyond its two named tools, so it is recorded with SD-14 or decided separately. Until then that ownership is not settled.

## Limits on empirical calibration (applies to every item)

1. **There are zero labeled calibration pairs.** All 200 are reserved for evaluation.
2. Weights and thresholds were chosen before evaluation and are not empirically calibrated, and `score` is not a probability.
3. The held-out sets are small: about 49 WORK and 151 MENTION pairs in total. Wilson intervals will be wide, especially for WORK.
4. Recall is measured among blocked candidates only. Blocking recall is unknown.
5. The population is one DAC venue-year OpenAlex sample with a 100-record DBLP export.
6. v1 has no affiliation, venue, citation or source-reliability evidence, and no arXiv, Semantic Scholar or repository-URL identifier.
7. DBLP ORCIDs are sparse.
8. Cards withhold ORCIDs, so the human's `id_conflict` flag covers DOIs only.
9. The LLM path has zero real adjudication coverage under the stub; only its routing volume is measured.
10. Unlabeled development pairs cannot measure accuracy, and only WORK 13 and MENTION 90 exist (record `570`; SD-12).

## Owners of the later steps (record `609` §3)

| Step | Owner |
|---|---|
| The core scoring function `MatchScoring`, `inputDigest`, the three additive contracts, the strict LLM output validator (LA §3, including check 10), the deterministic stub and its recomputed record, the cache key and `adjudicationRef`, as one shared source set for `core` (Scala 3) and `core212` (Scala 2.12) | `domain-engineer`, then an ER consult review before `code-reviewer` |
| J10 `DecisionPipeline` and `LocalDecisionRunner`, the accepted-set mechanism, the four decision outputs, the pair review-queue run, counters, the configuration equality check, the README layout mapping, and the SD-13 guard of MS §9.1 | `hadoop-engineer` (the S3 layout later belongs to `storage-engineer`), with an ER consult review of §9.1 |
| Schema and prompt alignment with LA (§2.1, §2.4, §3 check 10, the `promptSha256` key field), and a live client only under a separate authorization | `rag-engineer` |
| Evaluation tooling: return-file validator, join, metrics, researcher levels, error extraction, sensitivity grid, JSON counts, freeze manifest; the development-selection specification | `entity-resolution-engineer` |
| The development-selection tool and the L3 scan (SD-14, approved); the development diagnostics (pending recording, above); the evaluation steps that read a return file | orchestrator, under a human order |
| Independent expected decisions, boundary cases, output validation, cache identity, abstention and adversarial cases, cross-variant tests, L1, and the L2 black-box CLI test | `test-engineer` |
| Review of every change | `code-reviewer` |
| The Phase 5 report and final report §8 | `documentation-engineer` |
| Accepting LA's bytes, then MS's bytes with the LA pin filled, then EV's; authorizing the evaluation | human |

## Change log

### R3: work order 5A-ER-SCORE-R3 (record `619`), for review `618` and `domain-engineer`'s reconciliation (record `619`)

Written against the R2 bytes `a0c87d7a…07bd`. No decision changed.

| Item | Edit in this sheet |
|---|---|
| `618` finding 2 (LOW) | Title, Status, Policies and Acceptance-procedure rows: no statement that becomes false once a policy is accepted; each policy's Status row is the only indicator |
| `618` finding 3 (LOW) | Acceptance procedure: EV third, after MS |
| `618` finding 4 (LOW) | SD-1 (b): the ablation variants described as in EV §6 (guard only, frozen weights, R1 team-size rule) |
| Domain B1 | SD-3: the side-conflict code rule of MS §3.1 |

### R2: work order 5A-ER-SCORE-R2b (record `610`, resuming `578`), human order record `609` §1 and §2

Written against the R1 bytes `238f0fa6…`. Every item changed from a recommendation to a recorded decision, with the human's words quoted from record `609` §2 and a pointer to its implementation.

| Item | Edit in this sheet |
|---|---|
| Status and header | "Nothing here is decided" replaced by DECIDED with the source; new "Acceptance procedure" row (LA first, MS second with the LA pin, EV last; this sheet needs none) |
| SD-1 | Decision quoted with `609` §1's N1 sentence; SD-1 (b) describes exactly what is enforced: a named agreement row **and** `G_S` = 10, the named rows per group, the changed AUTHORS case (E13), the stated consequence (E14), and the accept-set change (203 to 198 WORK lattice cells) |
| SD-2 to SD-14 | Each decision quoted and its implementation located; options kept in brief with "Selected" or "Not selected" |
| SD-12 | The measured supply and its Wilson-interval limits |
| SD-13 | The guard as written in MS §9.1, and why no RR listing changes |
| SD-14 | Approved, for `factory-engineer` to record; the development-diagnostics extension (review 577 N6) listed as open |
| Owners table | Aligned with record `609` §3 |

### R1: work order 5A-ER-SCORE-R1 (record `572`), for review `571` (REQUEST_CHANGES on the 566 bytes `65ff102e…`)

The sheet stayed DRAFT, and nothing in it was decided.

| Finding or input | Edit in this sheet |
|---|---|
| 1 (MEDIUM) LA pin | SD-5: the pin and the acceptance order; owners table: the two acceptances in order |
| 4 (MEDIUM) guard vs rationale | SD-1 option 1 and new SD-1 (b), with options `G_S` = 10 (recommended), 15, or 1 with a text-only correction; SD-2 rationale restated |
| 9 (LOW, advisory) | New SD-11 with options and a recommendation |
| 10 (LOW) | SD-5 "Confidence": score is null on CONFLICT and UNRESOLVED |
| 11 (LOW) | SD-5: what the pair queue item carries |
| 13 (LOW) | Owners table: L1 and L2 to `test-engineer`, L3 under SD-14 |
| 19 (LOW) SD-8 overstated | SD-8 rewritten: the re-identification route stated; options, with features kept private as the recommendation |
| 20 (LOW) ownership gap | New SD-14: the orchestrator's proposed arrangement, marked pending human confirmation; owners table |
| Record 570 (development supply) | New SD-12; SD-10 and Limits item 10 updated |
| Record 568 (SYNTHETIC under Production) | New SD-13 with options and a recommendation; owners table |
| Others | No edit here |
