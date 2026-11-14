# ScholarChain final report

This is the project's final report. Only section 8 is written. It was written under work order 5A-DOC-D07 (record 769), for requirement R-X6 of [record 558](../docs/agent-runs/phase-05/phase-5a/558-official-phase5-requirements.md), and updated under work order 5A-DOC-D07-2 (record 789), which adds the delivered state of the human order 768 workstreams (§8.9), and then under work order 5A-DOC-D07-3 (record 793), which adds the R-B11 follow-up fixes (record 792), the batch 3 review (record 790) and the L2 run against the r8 jar (record 791), and then under work order 5A-DOC-D07-4 (record 797, reported in record 798), which replaces the pending R-B11 re-check statements with the verdict of record 795, and then under work order 5A-DOC-805 ([record 818](../docs/agent-runs/phase-05/phase-5a/818-docs-threat-model-and-status-order.txt)), which updates the R-B1, R-B3 and R-X3 status in §8.5 and links the threat model, and then under work order 5A-DOC-805-B ([record 847](../docs/agent-runs/phase-05/phase-5a/847-docs-rb1-rb3-refresh-order.txt)), which refreshes the R-B1 and R-B3 status in §8.5, and then under work order 5A-DOC-805-C ([record 855](../docs/agent-runs/phase-05/phase-5a/855-docs-final-refresh-order.txt)), which records the consult, code-review and final-check results in §8.5 and restates residual R2, and then under work order 5A-DOC-805-D ([record 862](../docs/agent-runs/phase-05/phase-5a/862-docs-threat-model-fix-order.txt)), which corrects two wordings and one test-count attribution in §8.5.

## Sections 1 to 7

Not yet written. This order sets no titles for them.

## 8. Entity-resolution method and evaluation

The full deliverable D07 is [docs/phase-05-entity-resolution-D07.md](../docs/phase-05-entity-resolution-D07.md). It holds the evidence table that maps every number to its source. This section summarizes it.

**Sources.** Every number below comes from the published held-out report ([md](../docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.md), SHA-256 `3268d029…69f`; [json](../docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json), `4a876824…bf4`) or from a cited record. All of them are aggregates.

**Measured and interpreted.** Unmarked statements are measured facts. Paragraphs headed **Interpretation** give this report's reading. Values marked *derived* are quotients of cited counts.

### 8.1 Method

- **Blocking and features.**
  - Blocking under [`blocking-key-v1`](../modules/entity-resolution/policy/blocking-key-v1.md) generates candidate pairs only, and a shared key is never evidence of identity.
  - [`candidate-features-v1`](../modules/entity-resolution/policy/candidate-features-v1.md) measures 18 WORK features and 22 MENTION features.
  - The evaluated labels have no venue, affiliation, citation-neighbourhood or source-reliability evidence (R-B3; §8.5).
- **Scoring policy.** [`match-scoring-v1`](../modules/entity-resolution/policy/match-scoring-v1.md) applies an evidence hierarchy:
  1. exact identifier: DOI for works, ORCID for author mentions;
  2. deterministic bibliographic rules;
  3. blocked probabilistic scoring on an integer evidence sum `W`;
  4. a bounded LLM band;
  5. a human review queue.

  There are four outcomes: ACCEPTED, REJECTED, UNRESOLVED and CONFLICT. A shared DOI must be corroborated by bibliographic evidence, or the pair is CONFLICT and is never merged.
- **Thresholds (`match-thresholds-v1`).**

  | Threshold | Rule on `W` | Equivalent score |
  |---|---|---|
  | Accept | `W ≥ 38` | 0.93 |
  | LLM band | `9 ≤ W ≤ 37` | |
  | Reject | `W ≤ −9` | 0.35 |
  | Supporting group, `G_S` | 10 | |

  Three guards route pairs to the band instead of accepting them. The weights and thresholds were set a priori, before any label was seen, and are not calibrated.
- **LLM adjudication schema.** [`llm-adjudication-v1`](../modules/entity-resolution/policy/llm-adjudication-v1.md) defines:
  - a strict request schema and output schema ([request](../prompts/schemas/llm-adjudication-request-v1.schema.json), [output](../prompts/schemas/llm-adjudication-output-v1.schema.json));
  - an output with six members (`ACCEPT`, `REJECT` or `ABSTAIN`, and no free text);
  - a validator under which any failure is an abstention;
  - a cache key over the input, the prompt, the model and the policy.

  Only the deterministic offline stub runs. It always abstains. **Live LLM adjudication was not implemented.** No live call is authorized, and the [prompt pin](../prompts/adjudication/llm-adjudication-v1/prompt-pin.json) records an open blocker on Unicode line separators.
- **Researcher resolution.** [`researcher-resolution-v1`](../modules/entity-resolution/policy/researcher-resolution-v1.md) groups accepted mention pairs into researchers (J11).
- **Gold set.** 200 human-labeled pairs (`SAME`, `DIFFERENT` or `UNCERTAIN`), all held as an evaluation reserve ([record 552](../docs/agent-runs/phase-05/phase-5a/552-package-role-decision-b2-01.md)):

  | Cohort | Role | Selection | WORK pairs | MENTION pairs |
  |---|---|---|---|---|
  | `b2` | primary | salted hash rank | 44 | 132 |
  | `4e` | secondary | DOI-selected | 5 | 19 |

  The project owner confirms that they personally labeled all 200 evaluation pairs before receiving assistance.

  The development set is 13 WORK and 90 MENTION pairs. It is unlabeled and record-disjoint from the 200.
- **Metrics** ([`er-evaluation-v1`](../modules/entity-resolution/policy/er-evaluation-v1.md)).
  - Reported for work resolution (WORK) and for researcher resolution (MENTION), separately.
  - MENTION is measured at the pair level (J10) and at the cluster level (J11).
  - UNCERTAIN rows are excluded from precision, recall and F1, and included in the rate denominators. Bounds are given with UNCERTAIN read as SAME and as DIFFERENT.
  - Every rate carries a Wilson 95% interval.

### 8.2 Results (held-out, one attempt, freeze `2ccedbb5`)

| Set / kind / level | n | Precision | Recall | F1 | Coverage | Unresolved | Conflict |
|---|---|---|---|---|---|---|---|
| **b2 WORK** | 44 | 100.00% (25/25) [86.68%, 100.00%] | 89.29% (25/28) [72.80%, 96.29%] | 94.34% | 90.91% [78.84%, 96.41%] | 4.55% [1.26%, 15.14%] | 4.55% [1.26%, 15.14%] |
| **b2 MENTION, pair** | 132 | 100.00% (8/8) [67.56%, 100.00%] | 28.57% (8/28) [15.25%, 47.06%] | 44.44% | 65.91% [57.48%, 73.44%] | 33.33% [25.86%, 41.75%] | 0.76% [0.13%, 4.17%] |
| **b2 MENTION, cluster** | 132 | 100.00% (8/8) [67.56%, 100.00%] | 28.57% (8/28) [15.25%, 47.06%] | 44.44% | 62.88% [54.38%, 70.65%] | 33.33% [25.86%, 41.75%] | 3.79% [1.63%, 8.56%] |
| 4e WORK | 5 | 100.00% (4/4) [51.01%, 100.00%] | 80.00% (4/5) [37.55%, 96.38%] | 88.89% | 80.00% [37.55%, 96.38%] | 0.00% [0.00%, 43.45%] | 20.00% [3.62%, 62.45%] |
| 4e MENTION, pair | 19 | 100.00% (15/15) [79.61%, 100.00%] | 78.95% (15/19) [56.67%, 91.49%] | 88.24% | 78.95% [56.67%, 91.49%] | 21.05% [8.51%, 43.33%] | 0.00% [0.00%, 16.82%] |
| 4e MENTION, cluster | 19 | 100.00% (12/12) [75.75%, 100.00%] | 63.16% (12/19) [41.04%, 80.85%] | 77.42% | 63.16% [41.04%, 80.85%] | 36.84% [19.15%, 58.96%] | 0.00% [0.00%, 16.82%] |
| Pooled WORK | 49 | 100.00% (29/29) | 87.88% (29/33) | 93.55% | 89.80% | 4.08% | 6.12% |
| Pooled MENTION | 151 | 100.00% (23/23) | 48.94% (23/47) | 65.71% | 67.55% | 31.79% | 0.66% |

- **Pooled rows.** The pooled tables mix two selection rules, so they are not a population estimate. The headline is b2.
- **UNCERTAIN bounds, b2 MENTION pair** (42 of 132 rows UNCERTAIN). Read as SAME: P 100.00%, R 27.14%, F1 42.70%. Read as DIFFERENT: P 42.11%, R 28.57%, F1 34.04%. The other UNCERTAIN bounds are listed in D07 §7.3.
- **Errors.** There are 0 false positives in every set and kind. There are 28 false negatives in total.
- **R-G1 check.** 14 accepted b2 MENTION pairs carry `id_conflict = Y`, a flag that covers the parent works' DOIs only. All other sets and kinds have 0.
- **Threshold sensitivity (post-hoc, not used to select thresholds).**
  - In b2 WORK and in both 4e tables, every grid and sweep cell equals the frozen cell.
  - In b2 MENTION, precision is 100.00% in every cell. Recall falls to 21.43% at A = 51. Coverage runs from 61.36% to 65.91%. Cells with A = 26 have 16 INCOMPLETE pairs and cells with A = 32 have 12.
  - The guard and `G_S` ablations were not computed, and **no ablation number exists for the 200 pairs**. Local support now exists in a successor development revision, exercised on synthetic inputs only (§8.9).
  - No tuning was done.
- **Independent recomputation.** All 8 tables recompute EQUAL from the published JSON. An independent suite made 897 comparisons with 0 mismatches ([record 766](../docs/agent-runs/phase-05/phase-5a/766-e1-evaluation-run-and-e8-record.md)). Both were replayed for this report, with the same results.

### 8.3 Offline-stub abstentions

The stub routed 47 of the 50 unresolved pair decisions (*derived* 94.00%), and caused 25 of the 28 false negatives (*derived* 89.29%). The other 3 false negatives are EXACT_ID conflicts. By cohort:

| Set / kind | Stub-routed of unresolved | False negatives caused by the stub |
|---|---|---|
| b2 WORK | 1 of 2 | 1 of 3 |
| b2 MENTION | 42 of 44 | 20 of 20 |
| 4e WORK | 0 of 0 | 0 of 1 |
| 4e MENTION | 4 of 4 | 4 of 4 |

Across the whole real J10 runs, the stub band holds 530 of b2's 582 unresolved decisions and all 4 of 4e's 4 (record 766; [record 735](../docs/agent-runs/phase-05/phase-5a/735-hadoop-real-j10-j11-report.md)).

**Interpretation.** b2 MENTION recall is a lower bound set by an adjudicator that always abstains. It is not a measurement of adjudicated matching.

### 8.4 Scope and limits

- **Population.** The b2 estimates cover the **2,020** eligible pairs of base run B (WORK 136, MENTION 1,884). They are not estimates over all candidate pairs.
- **Blocked candidates only.** Recall is measured among blocked candidates only. Blocking recall and researcher-level precision over all minted researchers are not measured.
- **Calibration.** The scores are uncalibrated. The weights and thresholds are a-priori.
- **Sensitivity.** It is post-hoc, and the ablations are missing for the 200 pairs.
- **Development set.** 13 WORK and 90 MENTION pairs, unlabeled, against a target of 150 + 150.
- **Data.** The population is narrow: one OpenAlex venue-year sample and a 100-record DBLP export.

### 8.5 Threat-model limitations

- **Policy limits.** `match-scoring-v1` §10 states eight limits: no calibration data, a score that is not a probability, a small sample, recall among blocked candidates only, a narrow population, feature and identifier gaps, an LLM path without coverage, and development pairs that measure no accuracy.
- **R-X3 (poisoned records, fabricated identifiers and edges): partial.** Record 767 marks it partial, and no record cited here changes that. The consolidated threat model is [docs/phase-05-threat-model.md](../docs/phase-05-threat-model.md).
  - **Controls.** DOI corroboration with CONFLICT; J03 identifier refusals and J04 exact-ID conflicts; `GraphEdge` shape checks; and the closed LLM output, where a fabricated identifier can appear only as an extra member or a wrong echo, and every failure is an abstention.
  - **New tests.** Two synthetic suites, `ThreatPoisonedRecordAdversarialSpec` (10 tests) and `ThreatFabricationAdversarialSpec` (15 tests), pin these controls and pass in the owner's runs ([record 833](../docs/agent-runs/phase-05/phase-5a/833-test-engineer-threat-tests-report.md)). They ran inside the 2,400 `hadoop` tests of the full offline `sbt check` in [record 843](../docs/agent-runs/phase-05/phase-5a/843-full-check-805-1.md) and again in [record 854](../docs/agent-runs/phase-05/phase-5a/854-full-check-805-2.md), both exit 0. Code review: APPROVE ([record 850](../docs/agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) Part B), with residuals R1 to R4 accurate to the code.
  - **Residuals and their disposition.** R1: a cross-source copy of a DOI and its bibliography is ACCEPTED. R2: a pair of bylines of a poisoned or conflicted work is still a pairwise MENTION ACCEPT by `D-M-SAME-WORK-SLOT-NAME` despite the work-level conflict; the test pins the pairwise ACCEPT, not a merge by a resolution run (record 850). R3: one duplicate DOI turns the legitimate record's WORK candidates into CONFLICT. R4: edge evidence is not tied to its endpoints or window. Under human order record 876 item 5, R1 to R3 are documented limitations of the frozen run, with follow-up routed to `entity-resolution-engineer`, and R4 is routed to the Phase 6 graph producer and consumer owners as an evidence-existence requirement ([record 881](../docs/agent-runs/phase-05/phase-5a/881-r1-r4-routing.md)). The frozen run and the published report do not change.
- **R-B1 and R-B3 (identifier namespaces and features): still partial in the evaluated configuration.** The DRAFT successors [`exact-identifier-v2`](../modules/entity-resolution/policy/exact-identifier-v2.md) (arXiv, Semantic Scholar, repository URL) and [`candidate-features-v3`](../modules/entity-resolution/policy/candidate-features-v3.md) (citation neighbourhood, source reliability, and now the identifier entries) are approved by code review and ready for human acceptance, in that order. Neither is accepted, and accepting one would not adopt it in production.
  - `exact-identifier-v2` is at D6, SHA-256 `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80`, and `candidate-features-v3` at D7, SHA-256 `a0479ed84bf862b7e8e313c5c4b9eca435fdf60dedc43f6477b21b495db5f7b4`. The `code-reviewer` verdict is APPROVE on both ([record 886](../docs/agent-runs/phase-05/phase-5a/886-code-reviewer-specs-d6-report.md); [record 890](../docs/agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md)).
  - The human decisions of record 876 item 4 are applied ([record 883](../docs/agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md); [record 888](../docs/agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md)). OQ-EI-5: the identifier annex, its restatement and the DOI-set differences are folded into `candidate-features-v3`. OQ-EI-1: an explicit source link between a preprint and its publication supports SAME, similar title and authors alone remain UNCERTAIN, and the automated identifier path abstains without that link. OQ-EI-2: Zenodo DOIs are routed as drafted, and the duplicate `doi` observation is removed. OQ-EI-3 and OQ-EI-4: bounded, read-only checks of the named official documentation are applied ([record 878](../docs/agent-runs/phase-05/phase-5a/878-oq-ei-3-4-documentation-checks.md)).
  - Caveats for acceptance: PC-11, which `candidate-features-v3` inherits, still has no recorded human confirmation; and disclosure G3 in record 890 states that under an accepted `candidate-features-v3` a pair of one stated shape cannot be ACCEPTED through the shared-arXiv rule until a later revision cites `arxiv` groups, which is intended.
  - Unwired DRAFT code in `modules/core`, for both build variants, covers both specifications ([record 832](../docs/agent-runs/phase-05/phase-5a/832-domain-cf3-unwired-report.md); [record 844](../docs/agent-runs/phase-05/phase-5a/844-domain-ei2-and-cf3-pc46-report.md)). Under order 876 it was brought to the current revisions ([record 891](../docs/agent-runs/phase-05/phase-5a/891-domain-d6-code-report.md)). The `entity-resolution-engineer` consult is CONSULT-APPROVE ([record 893](../docs/agent-runs/phase-05/phase-5a/893-er-consult-d6-code-report.md); [record 898](../docs/agent-runs/phase-05/phase-5a/898-er-consult-895-fixes-report.md)). The `code-reviewer` verdict asked for refusal-only fixes ([record 895](../docs/agent-runs/phase-05/phase-5a/895-code-reviewer-d6-code-report.md)) and then gave APPROVE ([record 899](../docs/agent-runs/phase-05/phase-5a/899-code-reviewer-895-fixes-report.md)).
  - The final full offline `sbt check` for order 876 ([record 900](../docs/agent-runs/phase-05/phase-5a/900-full-check-876-1.md)) passed with exit 0 with this code present: `core` and `core212` 2,808 tests each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160 and `sparkAnalytics` 181. The order-805 check ([record 854](../docs/agent-runs/phase-05/phase-5a/854-full-check-805-2.md)) had 2,759 in each core variant.
  - Nothing is wired: no evaluated label, job or configuration changed. The evaluated configuration is unchanged.
  - Real batches exercise none of the new namespaces or features. D07 §1.1 lists the fields absent from the acquired data and why ([record 827](../docs/agent-runs/phase-05/phase-5a/827-dataset-field-presence-report.md)).
- **Stub coverage.** The stub gives zero adjudication coverage, so these LLM controls have never met a live model.
- **L3 content scan residuals.** The path-class counts at the freeze tree are:

  | prompts | policy | fixtures | testResources | other |
  |---|---|---|---|---|
  | 0 | 0 | 0 | 43 | 887 |

  The human accepted the historical source-record and documentation-only matches outside the prohibited classes. Review confirmed no label-bearing, tuning or prohibited-fixture use ([record 757](../docs/agent-runs/phase-05/phase-5a/757-e1-authorization-and-listing.md); [record 760](../docs/agent-runs/phase-05/phase-5a/760-code-reviewer-e1pre-report.md)). L3 cannot rule out influence on a person's choices.

  Residual N-5 is closed: the `pool/` directory of the orchestrator's selection and scan tools is now ignored by an anchored `.gitignore` rule ([record 882](../docs/agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md)).

### 8.6 The b2 manifest conversion and its verification

- **Finding B-1.** The issued b2 manifest had 3 top-level members (`toolSha256`, `membershipSha256`, `keyMembershipSha256`) outside the frozen reader's accepted set, so the evaluator would have refused before reading labels.
  - Root cause: the reader's member list in order 606 item 5 omitted them.
  - The first authorization was not used.
- **Remedy.** b2 was transcribed into the evaluator's own form (`2787c76d…`) from the issued manifest (`712016ba…`) by a reviewed tool (`1aba7d2b…`). The evaluator, freeze and decisions were unchanged.
- **Verification.**
  - membership and key-line digests equal to the pins;
  - K recomputed for all 176;
  - (leftId, rightId) equal to the decisions, **176 of 176**;
  - provenance sources equal, **176 of 176** (b2) and **24 of 24** (4e).
- **Rulings.**
  - The ER consult ruled ACCEPT with conditions C1 to C4. C1 to C3 are met. C4 keeps the own form for this freeze only, and puts the reader fix under a new freeze manifest. The successor revision r8 now has that fix: its reader accepts and verifies the 17-member shape and refuses the old 14-member shape ([record 775](../docs/agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md)). No freeze manifest pins r8.
  - code-reviewer: APPROVE.
  - Sources: [record 761](../docs/agent-runs/phase-05/phase-5a/761-b1-remedy-b2-ownform-and-authorization-r2.md), [record 764](../docs/agent-runs/phase-05/phase-5a/764-er-consult-b2-ownform-ruling.md), [record 765](../docs/agent-runs/phase-05/phase-5a/765-code-reviewer-b1fix-recheck-report.md).

### 8.7 Freeze and leakage controls

- **Freeze manifest.** [`er-evaluation-freeze-v1`](../modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json) (`2ccedbb5…`) was committed in `d672e2e`, the child of code commit `32b660f`.
- **The four leakage guards:**

  | Guard | Checks | Result | Source |
  |---|---|---|---|
  | L1 | no label input path | 16 tests OK, 0 violations. The later A-1 test gap is closed ([record 774](../docs/agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md): L1 file 34 tests OK) | [record 748](../docs/agent-runs/phase-05/phase-5a/748-guards-l1-l2-and-evaluator-jar.md) |
  | L2 | order of events | 72 black-box tests OK | record 748 |
  | L3 | no reserved pair in tracked text | PASS | [record 747](../docs/agent-runs/phase-05/phase-5a/747-sd14-selection-and-l3-runs.md), [record 753](../docs/agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md) |
  | L4 | frozen bytes | `FREEZE_VALID` | record 753 |

- **E2 reading (b).** The evaluation ran in a detached worktree at `32b660f`, with clean trees and a byte-identical freeze copy.
- **Held-out labeling.** `heldOutResultFreezeSha256` is null and `labelsSeenDuringTuning` is false. There was one attempt, COMPLETED and published. Only the frozen evaluator opened the return files.

### 8.8 Reproducibility

- **Pinned inputs.**
  - Freeze `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`.
  - Code commit `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9`.
  - Evaluator jar `72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`, built offline by `entityResolution/assembly` at `32b660f`.
- **Recorded evaluation command** (record 766):

  `java -jar <jar 72ed5638…> evaluate --authorization <r2 16d698d2…> --freeze <freeze copy 2ccedbb5…> --repo-root <detached 32b660f worktree> --report-dir /home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5`

  It is not replayable as a held-out run, because it reads the labels and the report location now exists.
- **The frozen evaluation stays reproducible.** The frozen jar copy re-hashes to `72ed5638…`, and the freeze, the accepted policies and the published report are unchanged. Reproduction uses the detached C4 worktree of `32b660f`, the jar copy and freeze `2ccedbb5…` (records 775 and 787; D07 §12.2). The six policy files and the published report re-hash to their recorded values (D07 §13).
- **Label-free replays, with matching results** (listed in D07 §13):
  - the report and freeze hashes;
  - `python3 -I -B docs/agent-runs/phase-05/phase-5a/766-recompute_e1.py docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json`;
  - the independent metrics suite over the published `.md`.
- **Publication provenance.** The publication candidate is a sanitized local branch, `publication/phase5-sanitized` at `07c494e`. Its history differs from the original local history only in the venue-year sampling-policy file, where five held-out references are replaced by keyed digests and the substitution is attested ([record 896](../docs/agent-runs/phase-05/phase-5a/896-dataset-redaction-report.md); [record 901](../docs/agent-runs/phase-05/phase-5a/901-dataset-consumer-update-report.md)). The original commit IDs cited above and in the evidence, such as the freeze's C4 pin `32b660f` and the freeze commit `d672e2e`, are reproducible from the sanitized branch with the tool and commit map in [docs/agent-runs/phase-05/phase-5a/sanitization/](../docs/agent-runs/phase-05/phase-5a/sanitization/README.md). Its README lists the limitations, and D07 §13.1 gives the replay. The original history and the C4 worktree are kept locally. Open item for the human: the keyed redaction removes the explicit pool-01 list but does not conceal pool-01 membership, because the values are already public without the label, the tracked derivation rule and samples re-derive the pairs, and the published original SHA-256 or blob ID confirms a reconstruction, so whether to publish on that basis is undecided ([record 909](../docs/agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md), finding 2; D07 §13.1).

### 8.9 Work delivered under human order 768

This work is outside the frozen evaluation and changes none of the results above. Details and evidence are in D07 §12.

| Item | Delivered state | Not done or open | Sources |
|---|---|---|---|
| R-B11 export layout | Implemented locally. The entry point `LocalDecisionExportRunner` exported both real J10 runs to `match-decisions/policy=match-scoring-v1/run_id=<run>/`: b2 2,347 records and 4e 24, with outcomes equal to record 735 (b2 392/1,353/582/20; 4e 19/0/4/1). Every part is byte-identical to its source, and a replay is byte-identical, so the export is deterministic. Review: APPROVE. Fixes for review findings F1 to F4 are delivered (order 786): after a failed move the target is re-checked (REFUSED `EXPORT_TARGET_EXISTS` if anything is there, else FAILED `EXPORT_PUBLISH_FAILED`); real-path overlap and symbolic links are refused with `UNSAFE_RUN_PATH`; every listed REFUSED and FAILED code has a test (`DecisionExportSpec` 32 tests); the JOBS.md wording is corrected. `hadoop/test`: 2,375 passed, 0 failed. A re-export into a new root is byte-identical to the first (`diff -r`). The code-reviewer re-check of the fixes (order 794): APPROVE. | Re-check INFO findings, neither blocking: N1, the untested-branch wording overstates coverage slightly (a few more branches are unreachable without a race or an invalid Dc); N2, a host whose checkout path contains a symbolic link is refused, which fails closed. Documented residuals: an empty directory that appears before the rename is still replaced; the re-check can race; a link or bind mount created after the checks is not detected. **The S3 copy was not implemented**: it is storage-engineer's Phase 7 work under separate authorization. Before then, the Hadoop-local completion contract must move into `modules/core` (review F5). | [record 781](../docs/agent-runs/phase-05/phase-5a/781-hadoop-rb11-export-report.md), [record 785](../docs/agent-runs/phase-05/phase-5a/785-code-reviewer-rb11-report.md), [record 792](../docs/agent-runs/phase-05/phase-5a/792-hadoop-rb11-followup-report.md), [record 795](../docs/agent-runs/phase-05/phase-5a/795-code-reviewer-rb11-recheck-report.md) |
| Successor evaluator r8 | A development revision marked `er-evaluation-tool-r8`. Its reader accepts and verifies the 17-member issued manifest and refuses the 14-member shape. The EV §6 guard and `G_S` ablations are implemented through a new core API, with a Frozen self-check and a label-free decisions-only count. An evaluate authorization that records no earlier held-out result (`heldOutResultFreezeSha256` null) for the b2 or 4e sets is refused with `HELD_OUT_RESULT_ALREADY_PUBLISHED` before any return file is opened. `entityResolution/test`: 160 passed, 0 failed. Code review: APPROVE. The L2 suite against the r8 jar `ad388139…6b13`: 132 tests OK. | Results exist on synthetic inputs only. **No ablation number exists for the 200 pairs.** A numeric supplement would read the evaluation labels, so it would be post-hoc and not held-out, under a new freeze manifest and a separate human authorization. Review finding F3-1 (LOW): nothing checks that a freeze's source lists are complete, so any future r8 freeze must pin `Ablation.scala` and `MatchScoringVariants.scala`. | [record 775](../docs/agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md), [record 782](../docs/agent-runs/phase-05/phase-5a/782-domain-ablation-api-md3-report.md), [record 787](../docs/agent-runs/phase-05/phase-5a/787-er-consult-and-part-b-report.md), [record 790](../docs/agent-runs/phase-05/phase-5a/790-code-reviewer-batch3-report.md), [record 791](../docs/agent-runs/phase-05/phase-5a/791-documentation-followup-and-p1-2-run.md) |
| `decidedAt` (R-B10) | DRAFT contract `match-decision-v3`, now spec D4 (SHA-256 `dba7c280…0cbf`; D2 was `8f32c6f8…31ae`): v2's 24 members plus a declared per-run `decidedAt`, outside every ID and digest. Its codec is implemented additively in `modules/core` for both build variants and passed the ER consult. Code review: APPROVE for the codec and spec D2, and for D3 and D4. Human order record 876 item 3 adopted O-1 to O-4: run-level time for Phase 5; a successor scoring label for any v3 adoption; the successor chronology check required; the published report scoped to v1. | **Not adopted**: no run writes it, and J10, J11 and the evaluator are unchanged. R-B10 is recorded as Partial, with the run-level time reading. | [record 776](../docs/agent-runs/phase-05/phase-5a/776-er-decidedat-ruling-report.md), record 782, record 787, record 790, [record 883](../docs/agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md), [record 888](../docs/agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md), [record 890](../docs/agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md), [spec](../modules/entity-resolution/policy/match-decision-v3-decided-at.md) §9 |
| A-1 test gap | Closed by a new L1 test with three cases. A mutant that drops the reporting branch fails it. `tests/evaluation`: 132 tests OK. | None. | [record 774](../docs/agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md) |

## Sections after 8

Not yet written.
