# ScholarChain Phase 5 deliverable D07: entity-resolution features, policy, thresholds, LLM adjudication schema, gold set, and evaluation

This document is deliverable D07, requirement R-X4 of [record 558](agent-runs/phase-05/phase-5a/558-official-phase5-requirements.md). It describes what exists and points to the evidence for it. It was written under work order 5A-DOC-D07 (record 769), which follows human order [record 768](agent-runs/phase-05/phase-5a/768-human-order-phase5-remaining.md) item 1. Work order 5A-DOC-D07-2 (record 789) updated it: it fixes review findings P3-1 to P3-3 of [record 780](agent-runs/phase-05/phase-5a/780-code-reviewer-batch1-report.md) and replaces each earlier "pending" item with the delivered state (§12). Work order 5A-DOC-D07-3 (record 793) then added the delivered order-786 fixes for R-B11 ([record 792](agent-runs/phase-05/phase-5a/792-hadoop-rb11-followup-report.md)), the batch 3 review ([record 790](agent-runs/phase-05/phase-5a/790-code-reviewer-batch3-report.md)) and the L2 run against the r8 jar ([record 791](agent-runs/phase-05/phase-5a/791-documentation-followup-and-p1-2-run.md)). Work order 5A-DOC-D07-4 (record 797, reported in [record 798](agent-runs/phase-05/phase-5a/798-documentation-final-touch-report.md)) then replaced the pending R-B11 re-check statements with the verdict of [record 795](agent-runs/phase-05/phase-5a/795-code-reviewer-rb11-recheck-report.md). Work order 5A-DOC-805 ([record 818](agent-runs/phase-05/phase-5a/818-docs-threat-model-and-status-order.txt)), under human order [record 805](agent-runs/phase-05/phase-5a/805-human-order-rb1-rb3-rx3-audit.md) items 1 and 2, then updated the R-B1 and R-B3 status (§1, §1.1) and the R-X3 passage (§9), linked the consolidated threat model [phase-05-threat-model.md](phase-05-threat-model.md), and corrected the stated number of protected values in §9, §11 and §14 ([record 815](agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md)). Work order 5A-DOC-805-B ([record 847](agent-runs/phase-05/phase-5a/847-docs-rb1-rb3-refresh-order.txt)) then refreshed the R-B1 and R-B3 status in §1 and §14 to the D5 specifications and the unwired DRAFT core code of records 832 and 844. Work order 5A-DOC-805-C ([record 855](agent-runs/phase-05/phase-5a/855-docs-final-refresh-order.txt)) then replaced the pending consult, code-review and final-check statements in §1, §9 and §14 with the results of [record 846](agent-runs/phase-05/phase-5a/846-er-consult-domain-draft-code-report.md), [record 850](agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) and [record 854](agent-runs/phase-05/phase-5a/854-full-check-805-2.md), and restated residual R2 in §9.

Work order 5A-DOC-876 ([record 903](agent-runs/phase-05/phase-5a/903-docs-876-order.txt)), under human order [record 876](agent-runs/phase-05/phase-5a/876-human-order-sanitize-and-decisions.md) items 1 and 3 to 5, then recorded the `decidedAt` decisions (§1, §12.3), the state of the successor DRAFT specifications and their unwired code after those decisions (§1), the routing of residuals R1 to R4 and the closing of N-5 (§9), and the provenance of the sanitized publication candidate (§13.1). The evaluated configuration, the freeze and the published report are unchanged.

**Sources.** The only sources are the published held-out report, the cited evidence records, the policy, prompt and freeze files listed below, and the label-free hash replays in §13. All numbers are aggregates. No candidate, mention, work, DBLP or OpenAlex identifier appears here, and no per-pair row does either. Each number traces to its source through the evidence table in §14.

**Measured and interpreted.** Unmarked statements of counts, rates, hashes and outcomes are measured facts copied from the cited source. A paragraph that starts with **Interpretation** gives this document's reading of those facts. A value marked *derived* is a quotient this document computed from cited counts.

## Abbreviations and sources

| Short name | File | SHA-256 (replayed, §13) | Status |
|---|---|---|---|
| Report (md) | [er-evaluation-report.md](phase-05-evaluation-2ccedbb5/er-evaluation-report.md) | `3268d029f2e2fecc9173599c883388733fe07dd36651232cef9ec46e29abe69f` | published, immutable held-out result |
| Report (json) | [er-evaluation-report.json](phase-05-evaluation-2ccedbb5/er-evaluation-report.json) | `4a876824c4f6553592fdfbd06f63e419c6d0cfdeebedf0453c9130f96076abf4` | published, immutable held-out result |
| Freeze | [er-evaluation-freeze-v1.json](../modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json) | `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad` | committed in `d672e2e` |
| MS | [match-scoring-v1.md](../modules/entity-resolution/policy/match-scoring-v1.md) (threshold set `match-thresholds-v1`) | `447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594` | ACCEPTED |
| LA | [llm-adjudication-v1.md](../modules/entity-resolution/policy/llm-adjudication-v1.md) | `a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662` | ACCEPTED |
| EV | [er-evaluation-v1.md](../modules/entity-resolution/policy/er-evaluation-v1.md) | `514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4` | ACCEPTED |
| RR | [researcher-resolution-v1.md](../modules/entity-resolution/policy/researcher-resolution-v1.md) | `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53` | ACCEPTED |
| CF | [candidate-features-v1.md](../modules/entity-resolution/policy/candidate-features-v1.md) | `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca` | FROZEN |
| BK | [blocking-key-v1.md](../modules/entity-resolution/policy/blocking-key-v1.md) | `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad` | FROZEN |

The report's Provenance section lists the same six policy hashes and statuses.

## 1. What exists, and what was not implemented

**Implemented and run on real sample data:**
- versioned blocking and features (BK, CF);
- a five-tier evidence hierarchy with four outcomes (MS §1);
- a-priori integer weights and the threshold set `match-thresholds-v1` (MS §3.3, §4.3, §6);
- a strict LLM adjudication contract with JSON schemas, a validator and a cache key (LA §2 to §4), run only through the deterministic offline stub (LA §5);
- researcher resolution (RR), with runs J10 (pair decisions) and J11 (researcher clusters) on both cohorts ([record 735](agent-runs/phase-05/phase-5a/735-hadoop-real-j10-j11-report.md));
- a frozen evaluator, with one held-out evaluation on 200 human-labeled pairs, published once ([record 766](agent-runs/phase-05/phase-5a/766-e1-evaluation-run-and-e8-record.md)).

**Not implemented, or implemented only in part.** Requirement status follows [record 767](agent-runs/phase-05/phase-5a/767-return-to-human-order-755.md), as updated by the records cited per item.
- **Live LLM adjudication: not implemented.** Only the offline stub runs, and it has zero real adjudication coverage. No live call is authorized (LA Status row and §6). The prompt pin lists an open blocker for any live authorization (§5 here).
- **Guard ablation and `G_S` ablation (R-E5): no number exists for the 200 evaluation pairs.** The published report says why: "they need the core scoring function (record 664), which this tool revision does not call". Local support now exists in the successor revision r8, exercised on synthetic inputs only (§12.2). A numeric supplement on the 200 pairs would be post-hoc and not held-out. It would need a new freeze manifest and a separate human authorization ([record 775](agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md) part C).
- **R-B11 export layout `match-decisions/policy=/run_id=`: implemented and run locally on both real J10 runs** ([record 781](agent-runs/phase-05/phase-5a/781-hadoop-rb11-export-report.md)). Review [record 785](agent-runs/phase-05/phase-5a/785-code-reviewer-rb11-report.md) is APPROVE. hadoop-engineer delivered fixes for its findings F1 to F4 under order 786 ([record 792](agent-runs/phase-05/phase-5a/792-hadoop-rb11-followup-report.md)): `hadoop/test` 2,375 passed, and the re-export is byte-identical to the first. The code-reviewer re-check of those fixes (order 794) is APPROVE ([record 795](agent-runs/phase-05/phase-5a/795-code-reviewer-rb11-recheck-report.md)), with two INFO findings, N1 and N2, and review F5 still open for Phase 7. **The S3 copy was not implemented.** It is storage-engineer's Phase 7 work and needs separate authorization (§12.1).
- **Per-decision `decidedAt` (R-B10): Partial, by decision.** The decision time of every `match-decision-v2` run, including the frozen evaluation, comes from the decision run's `run-outcome.json` (EV §2; report Limits). The additive successor `match-decision-v3` is a DRAFT specification with a codec in `modules/core`. Human order record 876 item 3 adopted the four recommendations O-1 to O-4: run-level time stays the reading for Phase 5; any v3 adoption needs a successor scoring label; the successor chronology check is required; and the published report stays scoped to v1. R-B10 is recorded as Partial. The decisions are recorded in spec §9 at revision D4, still DRAFT and **not adopted** (records 883, 888 and 890; §12.3).
- **Successor evaluator r8: implemented as a development revision, not frozen.** Its issued-manifest reader accepts and verifies the 17-member shape (condition C4, §10). It also carries the ablation wiring and the `HELD_OUT_RESULT_ALREADY_PUBLISHED` refusal (§12.2). Code review: APPROVE ([record 790](agent-runs/phase-05/phase-5a/790-code-reviewer-batch3-report.md)), with finding F3-1 as a precondition for any r8 freeze. The L2 black-box suite passed against the r8 jar (record 791). The frozen evaluator and the published result stay reproducible.
- **A-1 test gap ([record 760](agent-runs/phase-05/phase-5a/760-code-reviewer-e1pre-report.md)): closed** ([record 774](agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md); §12.4).
- **Identifier namespaces (R-B1): still partial in the evaluated configuration.** The evaluated labels have no arXiv, Semantic Scholar or repository-URL namespace (MS §1). Work under human order 805 item 1 ([record 813](agent-runs/phase-05/phase-5a/813-rb1-rb3-rx3-inventory.md) inventory) and human order record 876 item 4:
  - **DRAFT specification.** [`exact-identifier-v2`](../modules/entity-resolution/policy/exact-identifier-v2.md) adds the WORK namespaces `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`, and a DOI router ([record 816](agent-runs/phase-05/phase-5a/816-er-rb1-rb3-specs-report.md)). It is at revision D6, SHA-256 `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80`, with 147 synthetic vectors: 135 core vectors and the J03-level cross-check vectors XC1 to XC12 ([record 883](agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md)). D5 had 135 vectors, 123 of them core ([record 840](agent-runs/phase-05/phase-5a/840-er-specs-d5-report.md)).
  - **Approved by code review, not accepted.** Code review asked for changes in records [819](agent-runs/phase-05/phase-5a/819-code-reviewer-audit-rev3-and-specs-report.md), [824](agent-runs/phase-05/phase-5a/824-code-reviewer-specs-d2-report.md), [830](agent-runs/phase-05/phase-5a/830-code-reviewer-specs-d3-report.md) and [836](agent-runs/phase-05/phase-5a/836-code-reviewer-specs-d4-report.md), and approved D5 ([record 842](agent-runs/phase-05/phase-5a/842-code-reviewer-specs-d5-report.md)). The `code-reviewer` verdict on D6 is APPROVE: ready to put to the human for acceptance, as the first of the two files ([record 886](agent-runs/phase-05/phase-5a/886-code-reviewer-specs-d6-report.md); [record 890](agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md)). Acceptance is the human's, and it has not been given. Accepting a DRAFT is not production adoption, and the evaluated configuration is unchanged (record 883).
  - **Human decisions applied** (human order record 876 item 4; record 883; checked by `code-reviewer` in record 886):
    - OQ-EI-5: the specification's identifier annex, the restatement of CF1 §2.7 and the DOI-set differences are now part of `candidate-features-v3` (its §2.7 to §2.9 and five new WORK entries). EI §7 is now a table of pointers.
    - OQ-EI-1: an explicit source link between a preprint and its publication supports SAME, and similar title and authors alone remain UNCERTAIN. The automated identifier path abstains when it lacks that link (EI §5.1.2, EI-PC-12, R-EI-8). For that path, an explicit link must be self-asserted, typed as a version relation and name the other side. No field the specifications read qualifies, so `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` stays UNRESOLVED. The frozen gold-set answers are unchanged.
    - OQ-EI-2: Zenodo DOIs are routed to `repository-url` as drafted, and the duplicate `doi` observation is removed.
    - OQ-EI-3 and OQ-EI-4: bounded, read-only checks of the named official documentation ([record 878](agent-runs/phase-05/phase-5a/878-oq-ei-3-4-documentation-checks.md)). The GitLab reserved lists are replaced by the documented ones, 39 top-level group names and 21 project names. The GitHub and Bitbucket lists are marked as undocumented by the host, so a refusal on them only abstains. EI-PC-2 is recorded as supported. The OpenAlex documentation does not state that `primary_location` or `best_oa_location` is a member of `locations`, so EI-PC-10 now also reads both, de-duplicated by raw text against `locations`, with the counter `LOCATION_URL_DUPLICATE`.
  - **Unwired DRAFT code with synthetic tests** ([record 844](agent-runs/phase-05/phase-5a/844-domain-ei2-and-cf3-pc46-report.md); [record 891](agent-runs/phase-05/phase-5a/891-domain-d6-code-report.md)). The normalizers for the four new namespaces, the K1 rule additions FP6 and FP7 for `doi`, and the DOI router are additive DRAFT code in shared `modules/core` source for both build variants, `core` (Scala 3) and `core212` (Scala 2.12). The new namespaces are a separate DRAFT type. `IdentifierNamespace`, `ExactIdentifierRules`, the v1 normalization, J01 to J07 and the configuration are unchanged, and a test asserts that `IdentifierNamespace.fromWire` rejects the four new wire names. Record 844 implemented D4, with `SourceIdentifierNormalizationV2DraftSpec` (15 tests) and `IdentifierRouterV2DraftSpec` (14 tests) at that point. Record 891 brought the code and both test files to D6: the documented GitLab lists, the EI-PC-10 location reading and the EI-PC-12 abstention, with tests for the new vectors R26 to R32 and G40 to G44.
  - **Vectors that are not core tests.** XC1 to XC12 are J03-level vectors for `hadoop-engineer` at adoption (record 840). S15's expected statuses are now those of `candidate-features-v3` WORK entries 21 and 22, which repeat the case as IX8 (EI §11). R8, R10 and R20 to R22 are expressed as observation and counter collections (record 844). At adoption, J03 must also group location URLs by work (record 886, finding F4; owner `hadoop-engineer`).
  - **No real-data exercise.** No acquired record exercises any new namespace (record 828, R-EI-1). §1.1 lists the absent fields.
- **Features (R-B3): still partial in the evaluated configuration.** The evaluated labels have no affiliation, venue, citation-neighbourhood or source-reliability evidence (MS §10 item 6; CF §5). The accepted and frozen `candidate-features-v2` has affiliation and venue entries, but `match-scoring-v1` refuses it with `UNSUPPORTED_FEATURE_SET` (record 813). Work under human order 805 item 1 and human order record 876 item 4:
  - **DRAFT specification.** [`candidate-features-v3`](../modules/entity-resolution/policy/candidate-features-v3.md) adds citation-neighbourhood entries and source-reliability entries: a nominal source class and a record-completeness checklist. Citation absence is never negative evidence, a direct citation may only block an ACCEPT, and source class never decides (record 816). Under OQ-EI-5 it also carries the identifier entries of `exact-identifier-v2`. It is at revision D7, SHA-256 `a0479ed84bf862b7e8e313c5c4b9eca435fdf60dedc43f6477b21b495db5f7b4`, with 62 synthetic vectors, IX1 to IX19 among them, and catalogs of 29 MENTION and 37 WORK entries ([record 888](agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md)). D5 had 43 vectors (record 840).
  - **Approved by code review, not accepted.** Code review asked for changes in records 819, 824, 830 and 836, as for `exact-identifier-v2`, approved D5 (record 842), and asked for a small D7 on D6 for LOW findings F1, F2 and F7 (record 886). The `code-reviewer` verdict on D7 is APPROVE: ready to put to the human for acceptance after `exact-identifier-v2`, and its acceptance record must cite the accepted SHA-256 of `exact-identifier-v2` (record 890). It is not accepted.
  - **Acceptance order.** `exact-identifier-v2` D6 `3c90056e…` first, then `candidate-features-v3` D7 `a0479ed8…` (record 890). Neither acceptance has been given.
  - **Caveats for acceptance.** PC-11 still has no recorded human confirmation, so accepting `candidate-features-v3` would inherit it unconfirmed (record 883, A6; record 890, F9). Disclosure G3 (record 890): under an accepted `candidate-features-v3`, a pair of the PL9 shape can never be ACCEPTED through `X-W-ARXIV-SHARED` until a later revision or successor cites `arxiv` groups. This is intended, and record 890 asks that it be accepted knowingly. Adoption, though not acceptance, needs `blocking-key-v3` (record 842).
  - **Unwired DRAFT code with synthetic tests** ([record 832](agent-runs/phase-05/phase-5a/832-domain-cf3-unwired-report.md); record 844; record 891). Revision D2 was implemented first as additive code in shared `modules/core` source for both build variants (record 832). Order 838 then added PC-46: the co-citation entries are NOT_APPLICABLE on a comparable cross-snapshot WORK pair. It also added the vectors T15, T16, M7, RE1 to RE4, the string rows of RE5, and RE6 (record 844). At that point the tests were `CandidateFeaturesV3DraftCatalogSpec` (22 tests) and `CandidateFeaturesV3DraftVectorsSpec` (27 tests, 21 before order 838). Record 891 then added the five WORK identifier entries (the WORK catalog grows from 32 to 37 entries), the identifier binding `IdentifierBindingV3Draft` for §2.7 to §2.9, PC-48 to PC-50, and `CandidateFeaturesV3DraftIdentifierSpec` (26 tests at record 891) for IX1 to IX19 and the renumbering. Nothing wires it: no supported-label table, binding, codec or candidate side accepts the v3 label, and a test asserts this. The member rows of RE5 and RE6, and RE7, are slice-level, not core tests (records 840, 844).
  - **No real-data exercise.** Citation entries are NOT_APPLICABLE for cross-source candidates, which covers every real candidate, and MISSING when a slice does not read the field (record 816). The acquired data holds none of the needed citation fields (§1.1).
- **Gates of the DRAFT core code for R-B1 and R-B3.**
  - **Order 805 code, owner's run** (record 844), after order 838: `core/test` 2,759 of 2,759 passed and `core212/test` 2,759 of 2,759 passed, 66 suites each; `core/scalafmtCheckAll` succeeded; 0 warnings; 18 of 18 freeze-pinned files matched the freeze manifest. The earlier owner's run for the CF3 D2 code alone gave 2,724 in each variant (record 832).
  - **Order 805 code, consult: CONSULT-APPROVE.** The `entity-resolution-engineer` consult of this code ([order 845](agent-runs/phase-05/phase-5a/845-er-consult-domain-draft-code-order.txt); [record 846](agent-runs/phase-05/phase-5a/846-er-consult-domain-draft-code-report.md)) found that the normalizers, the router and CF3 match the D5 text, and it accepted all eleven implementer assumptions, four of them with conditions for adoption. Its notes N1 to N6 block nothing; N1 and N4 to N5 are pre-acceptance and adoption items (record 846).
  - **Order 805 code, code review: APPROVE.** The `code-reviewer` verdict ([record 850](agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) Part A) is APPROVE, on the condition that the final full offline `sbt check` exits 0 with the order-838 files present. Record 854 meets that condition. Its INFO findings A-I1 (the file headers cite the D4 hashes) and A-I2 (the R8 test does not assert `viaDoiRoute`) are the consult's N4 and N2 (record 850).
  - **Order 805 code, final full `sbt check`.** [Record 854](agent-runs/phase-05/phase-5a/854-full-check-805-2.md) passed with exit 0 against the final order-805 source, including the order-838 files: `core` and `core212` 2,759 tests each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160, `sparkAnalytics` 181, and 0 in `rag`, `services` and `storage`. The earlier full check, [record 843](agent-runs/phase-05/phase-5a/843-full-check-805-1.md), also passed with exit 0, with 2,724 tests in each core variant, but did not cover the order-838 code. A full check started separately by the domain-engineer ended with 2 `hadoop` timing failures under host load and is not the gate of record (record 854).
  - **Order 876 update, owner's run** (record 891): `core/test` and `core212/test` 2,799 of 2,799 each, 67 suites; `core/scalafmtCheckAll` passed; 0 warnings; 18 of 18 freeze-pinned files matched.
  - **Order 876 update, consult and code review.** The `entity-resolution-engineer` consult is CONSULT-APPROVE ([record 893](agent-runs/phase-05/phase-5a/893-er-consult-d6-code-report.md)). The `code-reviewer` verdict asked for changes ([record 895](agent-runs/phase-05/phase-5a/895-code-reviewer-d6-code-report.md)): F1 (MEDIUM), two set constructors threw on an unpaired surrogate or a null value instead of refusing; F2 (LOW), malformed conflict scope values were accepted. The fixes are refusal-only: no valid input changes its value, status or result. The consult on the fixes is CONSULT-APPROVE ([record 898](agent-runs/phase-05/phase-5a/898-er-consult-895-fixes-report.md)), and the `code-reviewer` verdict on them is APPROVE, with five new tests ([record 899](agent-runs/phase-05/phase-5a/899-code-reviewer-895-fixes-report.md)).
  - **Order 876 update, final full `sbt check`.** [Record 900](agent-runs/phase-05/phase-5a/900-full-check-876-1.md) passed with exit 0, run alone, with the final order-876 core code present: `core` and `core212` 2,808 tests each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160, `sparkAnalytics` 181, and 0 in `rag`, `services` and `storage`. During the run the checkout was switched to the sanitized branch (§13.1); record 900 states that the two trees differ only in the sampling-policy file, whose working-tree content was the sanitized one throughout. The check does not cover the Python dataset suites (record 900).
  - **Nothing is wired.** No evaluated label, job or configuration changed, and real batches exercise none of this code (records 832, 844, 891, 899). The evaluated configuration is unchanged.

### 1.1 Fields absent from the acquired data

The table condenses §3 of [phase5-identifier-and-feature-field-presence.md](../datasets/schemas/phase5-identifier-and-feature-field-presence.md), written by dataset-engineer under order 810 ([record 827](agent-runs/phase-05/phase-5a/827-dataset-field-presence-report.md)). Its counts were measured on 2026-11-13 over ten pinned inputs (four DBLP, two OpenAlex, two Crossref, two ORCID), with no new acquisition. Every input is a bounded sample, so no count is a coverage figure.

| Field | Counts in the acquired inputs | Why absent |
|---|---|---|
| arXiv ID | 0 in every OpenAlex, Crossref and ORCID input and in three DBLP inputs; 4 of 70,027 records in the DBLP raw-shape extract | DBLP has no arXiv element. OpenAlex `ids` holds only the openalex, doi, mag, pmid and pmcid keys, and `locations` is forbidden by the manifest validator. Crossref `relation` was not requested |
| Semantic Scholar ID | 0 in every input | Not requested: Semantic Scholar is not a source in the manifest portfolio |
| Repository URL | DBLP publication records: 0 of 32 (raw subset), 3 of 60,027 (extract); DBLP dblp-real and export-100: 0; OpenAlex and Crossref: 0 | The DBLP matches are almost all Zenodo DOIs of data records. In dblp-real and export-100, `url` was dropped by the subset rule, which keeps key, author, title, year, journal, booktitle and ee only. OpenAlex `locations` and Crossref `link` are forbidden |
| Affiliation on DBLP publications | 0 | DBLP carries affiliation only on person (www) records |
| Citations and references | OpenAlex citation keys: 0. Crossref `reference` and `references-count`: 0. Crossref `is-referenced-by-count`: present in 1 of 1 and 28 of 28 works, but not stored (record 813). DBLP `cite`: 9 of 70,027 extract records, 0 elsewhere | OpenAlex `referenced_works` and `related_works`, and Crossref `reference`, are forbidden. OpenAlex `cited_by_count` and Crossref `references-count` were not requested. DBLP `cite` is rare and is dropped from the exports |
| Source-reliability signals | OpenAlex `is_retracted` and `is_paratext`: 0. Crossref `update-to`, `updated-by` and `relation`: 0 | Not requested. DBLP has no explicit field; `@publtype` and `@mdate` exist in raw records only. ORCID keeps assertion-source fields only |

Not measured: OpenAlex venue-year b1, which kept no work record; the ORCID raw bodies, which were deleted; and the full DBLP dump, which was not re-scanned (the schema document, §1).

## 2. Features and blocking

- **Blocking (BK).** Blocking only generates candidates. A shared key is never evidence of identity (BK header). It defines key families with strict ladders (BK §8). It emits no venue or affiliation key, and it does not handle name order, homonym suffixes, citation context, or arXiv and Semantic Scholar identifiers (BK §15, gap G-4E-1).
- **Features (CF).** There are 22 feature entries for MENTION pairs (CF §3) and 18 for WORK pairs (CF §4). A feature is "a measured fact about two records", not a score (CF header). Several items are not in the catalog: DBLP affiliation, cross-source venue, citation neighbourhood, arXiv and Semantic Scholar IDs, the DBLP-side OpenAlex author ID, and source reliability. DBLP ORCIDs are sparse, so `exactId.orcid*` is mostly `MISSING` (CF §5).
- **Labels evaluated.** The decision runs and the report use `candidate-features-v1` and `blocking-key-v1` (report Provenance; Freeze `featureSetVersion`, `blockingPolicyVersion`). The repository also holds `candidate-features-v2.md` and `blocking-key-v2.md`. They are not the labels evaluated here.

## 3. Policy: the evidence hierarchy and the scoring weights (MS)

| Tier | `matchPath` | Decides when | Outcomes |
|---|---|---|---|
| 1 | `EXACT_ID` | Both sides carry a DOI (WORK) or an ORCID (MENTION) | ACCEPTED, REJECTED, CONFLICT, UNRESOLVED (MENTION only) |
| 2 | `DETERMINISTIC_BIBLIOGRAPHIC` | A deterministic rule holds in full | ACCEPTED only |
| 3 | `PROBABILISTIC` | Tiers 1 and 2 did not decide | ACCEPTED, REJECTED, UNRESOLVED, or routing to tier 4 |
| 4 | `LLM_ADJUDICATED` | Tier 3 placed the pair in the LLM band | REJECTED, UNRESOLVED. Never ACCEPTED under this label (MS §5.4) |
| 5 | none (a queue) | Every CONFLICT and every UNRESOLVED decision | Not a decision |

Source: MS §1.

- **Corroboration (MS §3.1, SD-3).** A shared DOI is accepted only when the bibliographic evidence does not contradict it. When the evidence contradicts it, the pair is CONFLICT. Disjoint DOIs with strong bibliographic agreement are also CONFLICT. A CONFLICT is never merged (R-G1).
- **Evidence sum `W`.** `W` is the sum of integer weights in tenths of a bit. It never reads the kind's own authoritative identifier. Each weight is "a guess, written before any label was seen" (MS §2).
  - WORK: `W` = TITLE + YEAR + AUTHORS, in [−100, 80].
  - MENTION: `W` = NAME + WORK_CONTEXT + COAUTHOR, in [−35, 55].
  - The report's Provenance section lists every row weight.
- **Score.** `score` = round4(1 / (1 + 2^(−W/10))). It is not a probability (MS §10 item 2).

## 4. Thresholds (`match-thresholds-v1`)

| Name | On `W` | Equivalent `score` |
|---|---|---|
| Accept `T_A` | `W ≥ 38` | ≥ 0.93 |
| LLM band | `9 ≤ W ≤ 37` (`T_L = 9`) | 0.65 to < 0.93 |
| Unresolved, no LLM | `−8 ≤ W ≤ 8` | 0.35 to < 0.65 |
| Reject `T_R` | `W ≤ −9` | < 0.35 |

Source: MS §6. The Freeze records `T_A` 38, `T_L` 9, `T_R` −9 and `G_S` 10.

- A tier-3 ACCEPT also needs two supporting groups, each with a named agreement row and a group sum of at least `G_S = 10` (MS §6 item 2).
- Three guards route pairs to the band instead of accepting them: `P-SINGLE-GROUP-GUARD`, `P-SIDE-CONFLICT-GUARD` and `P-SAME-WORK-POSITION-GUARD` (Freeze `thresholds.guards`).
- The thresholds and the weights were chosen before evaluation and are not empirically calibrated (SD-2). The README example values are a configuration example, not an accuracy target (SD-6). Source: MS §6; report Provenance.

## 5. LLM adjudication schema (LA)

- **Routing (LA §1).** Only tier-3 band pairs are routed, and each at most once per decision run. No CONFLICT and no pair with `W ≤ 8` is routed.
- **Request.** The request follows [llm-adjudication-request-v1.schema.json](../prompts/schemas/llm-adjudication-request-v1.schema.json). It carries the candidate's sides and typed features, and no score, threshold or outcome. Record text is "data, never instructions" (LA §2.1).
- **Output.** The output follows [llm-adjudication-output-v1.schema.json](../prompts/schemas/llm-adjudication-output-v1.schema.json). It has exactly six members: `schemaVersion`, three identifier echoes, `verdict` (`ACCEPT`, `REJECT` or `ABSTAIN`) and `reasons`. There is no free-text member (LA §2.2).
- **Validation (LA §3).** Any of the validation failures turns into an abstention, so the decision is UNRESOLVED. A valid `ACCEPT` is held as UNRESOLVED. Only a valid `REJECT` can change an outcome.
- **Cache key (LA §4, R-B7).** The key hashes `inputHash`, `promptVersion`, `promptSha256`, `modelVersion` and `policyVersion`.
- **Offline stub (LA §5).** The stub is `llm-offline-stub-v1` with prompt label `llm-offline-stub-noprompt-v1`. It always returns `ABSTAIN` with `INSUFFICIENT_EVIDENCE` and is marked SYNTHETIC/OFFLINE.
- **Live prompt pin.** The live prompt `llm-adjudication-prompt-v3`, at `d83c7721…`, is pinned in [prompt-pin.json](../prompts/adjudication/llm-adjudication-v1/prompt-pin.json). The pin file's SHA-256 is `c40be5d3…` and equals the Freeze `promptPin.pinSha256`. The stub does not use this prompt (report Provenance), and `liveUseAuthorized` is `false`.
- **Open live blocker.** The pin file records `END-MARKER-UNICODE-LINE-SEPARATORS`, status OPEN, for U+0085, U+2028 and U+2029. A successor policy label must fix the rendering rule ([README](../prompts/adjudication/llm-adjudication-v1/README.md); record 767 "Open").
- **Schema bytes.** The current SHA-256 of the request schema is `a0a1e61e…`, and of the output schema `b6e6bf40…` ([record 736](agent-runs/phase-05/phase-5a/736-rag-la-accepted-pin-report.md); replayed in §13). LA adopted earlier bytes, `dc0ced5d…` and `9cd782d5…`, under a rule that later edits change only `$comment` and `description` text (LA §2.1 and §2.2; README "Files"). Record 736 states that the change to the current bytes updated the `$comment` hashes and the `description` wording, and that the identity fingerprints are unchanged. This document did not verify that rule byte for byte.

## 6. Gold set

| Set | Role | Pairs | Selection | Labels (SAME / DIFFERENT / UNCERTAIN) |
|---|---|---|---|---|
| `b2` | primary | 176: WORK 44, MENTION 132 | salted hash rank with kind quotas, from base run `run-5ab20000000000000000000000003d0a` | WORK 28 / 16 / 0; MENTION 28 / 62 / 42 |
| `4e` | secondary | 24: WORK 5, MENTION 19 | DOI-selected, from base run `run-4e000000000000000000000000000d0a` | WORK 5 / 0 / 0; MENTION 19 / 0 / 0 |

Sources: EV §1.1 (SD-7); the label totals are the row totals of the report's confusion tables.

The project owner confirms that they personally labeled all 200 evaluation pairs before receiving assistance.

- **Labels are human-reviewed (R-G4).** The return file has the columns `candidate_id`, `label`, `id_conflict` and `evidence_note` (EV §1.2). Notes are never parsed, and only their count is reported. The report counts 176 and 24 non-blank notes.
- **Evaluation reserve.** All 200 pairs are an evaluation reserve. Their labels may not be used for calibration, threshold tuning, prompt examples or development fixtures ([record 552](agent-runs/phase-05/phase-5a/552-package-role-decision-b2-01.md)). The b2 selection followed a record-level held-out exclusion that removed 317 pairs (record 552). So no labeled real pair existed for calibration (record 552; MS §10 item 1).
- **`id_conflict` scope.** Cards withhold ORCIDs, so `id_conflict` covers DOIs only. MENTION ORCID conflicts are not human-checked (EV §3).
- **Development set (unlabeled; EV §10).**
  - The set has 13 WORK and 90 MENTION pairs, 103 in total, selected record-disjoint from the 200. All ten intersection counts are 0 ([record 747](agent-runs/phase-05/phase-5a/747-sd14-selection-and-l3-runs.md); Freeze `development`).
  - The target was 150 + 150. The set stays unlabeled and cannot measure accuracy (EV §10).

## 7. Evaluation

### 7.1 Method (EV §3 and §4)

- Precision, recall and F1 count only SAME and DIFFERENT labels. UNCERTAIN rows are excluded from them and included in the coverage, unresolved-rate and conflict-rate denominators (SD-9).
- As bounds, never as the headline, P, R and F1 are recomputed with every UNCERTAIN read as SAME, and again with every UNCERTAIN read as DIFFERENT.
- Wilson 95% score intervals (z = 1.96) are given for P, R, coverage, the unresolved rate and the conflict rate. F1 has no interval. Printed values use HALF_UP rounding on the exact binary64 value.
- Work resolution is the WORK pairs. Researcher resolution is the MENTION pairs, measured at two levels:
  - pair level, from the J10 decisions;
  - cluster level, from the J11 outcome, read by EV §4.3 item 2.
- Results are reported per cohort and per match path. A pooled table is given for each kind and labeled as not a population estimate.

### 7.2 Headline results by cohort, kind and level

| Set / kind / level | n | P (Wilson 95%) | R (Wilson 95%) | F1 | Coverage (Wilson 95%) | Unresolved (Wilson 95%) | Conflict (Wilson 95%) |
|---|---|---|---|---|---|---|---|
| **b2 WORK, pair** | 44 | 100.00% 25/25 [86.68%, 100.00%] | 89.29% 25/28 [72.80%, 96.29%] | 94.34% | 90.91% 40/44 [78.84%, 96.41%] | 4.55% 2/44 [1.26%, 15.14%] | 4.55% 2/44 [1.26%, 15.14%] |
| **b2 MENTION, pair** | 132 | 100.00% 8/8 [67.56%, 100.00%] | 28.57% 8/28 [15.25%, 47.06%] | 44.44% | 65.91% 87/132 [57.48%, 73.44%] | 33.33% 44/132 [25.86%, 41.75%] | 0.76% 1/132 [0.13%, 4.17%] |
| **b2 MENTION, cluster (J11)** | 132 | 100.00% 8/8 [67.56%, 100.00%] | 28.57% 8/28 [15.25%, 47.06%] | 44.44% | 62.88% 83/132 [54.38%, 70.65%] | 33.33% 44/132 [25.86%, 41.75%] | 3.79% 5/132 [1.63%, 8.56%] |
| 4e WORK, pair | 5 | 100.00% 4/4 [51.01%, 100.00%] | 80.00% 4/5 [37.55%, 96.38%] | 88.89% | 80.00% 4/5 [37.55%, 96.38%] | 0.00% 0/5 [0.00%, 43.45%] | 20.00% 1/5 [3.62%, 62.45%] |
| 4e MENTION, pair | 19 | 100.00% 15/15 [79.61%, 100.00%] | 78.95% 15/19 [56.67%, 91.49%] | 88.24% | 78.95% 15/19 [56.67%, 91.49%] | 21.05% 4/19 [8.51%, 43.33%] | 0.00% 0/19 [0.00%, 16.82%] |
| 4e MENTION, cluster (J11) | 19 | 100.00% 12/12 [75.75%, 100.00%] | 63.16% 12/19 [41.04%, 80.85%] | 77.42% | 63.16% 12/19 [41.04%, 80.85%] | 36.84% 7/19 [19.15%, 58.96%] | 0.00% 0/19 [0.00%, 16.82%] |
| Pooled WORK (caveated) | 49 | 100.00% 29/29 [88.30%, 100.00%] | 87.88% 29/33 [72.67%, 95.18%] | 93.55% | 89.80% 44/49 [78.24%, 95.56%] | 4.08% 2/49 [1.13%, 13.71%] | 6.12% 3/49 [2.10%, 16.52%] |
| Pooled MENTION (caveated) | 151 | 100.00% 23/23 [85.69%, 100.00%] | 48.94% 23/47 [35.28%, 62.76%] | 65.71% | 67.55% 102/151 [59.73%, 74.50%] | 31.79% 48/151 [24.89%, 39.59%] | 0.66% 1/151 [0.12%, 3.66%] |

Source: the report, "Evaluation findings" (also [record 766](agent-runs/phase-05/phase-5a/766-e1-evaluation-run-and-e8-record.md), Results).

**Pooled caveat (report, verbatim).** "Pooled counts mix sets drawn by different selection rules, so this is not a population estimate. The headline is the primary set." The b2 cohort is the headline (SD-7).

### 7.3 UNCERTAIN treatment and bounds

| Table | UNCERTAIN rows | Read as SAME: P / R / F1 | Read as DIFFERENT: P / R / F1 |
|---|---|---|---|
| b2 WORK | 0 | 100.00% / 89.29% / 94.34% | 100.00% / 89.29% / 94.34% |
| b2 MENTION, pair | 42 | 100.00% / 27.14% / 42.70% | 42.11% / 28.57% / 34.04% |
| b2 MENTION, cluster | 42 | 100.00% / 24.29% / 39.08% | 47.06% / 28.57% / 35.56% |
| 4e WORK, 4e MENTION (pair and cluster) | 0 | equal to the headline | equal to the headline |
| Pooled MENTION | 42 | 100.00% / 38.20% / 55.28% | 67.65% / 48.94% / 56.79% |

Source: the report, "Bounds, not headlines" lines.

**Interpretation.** In b2 MENTION, 42 of 132 rows are UNCERTAIN. Under the DIFFERENT reading, precision falls to 42.11%. The 100.00% MENTION precision headline therefore depends on excluding UNCERTAIN rows, and the bound rows above show how far that dependence reaches.

### 7.4 By match path (b2; routing volume of the stub)

| b2 kind | EXACT_ID n | DETERMINISTIC_BIBLIOGRAPHIC n | PROBABILISTIC n | LLM_ADJUDICATED (stub) n |
|---|---|---|---|---|
| WORK (44) | 20 | 20 | 3 | 1 |
| MENTION (132) | 25 | 3 | 62 | 42 |

Source: the report's per-path tables. The `(unassigned)` group is 0 in every table.

In the 4e cohort, the path counts are as follows:
- WORK: EXACT_ID 5, all others 0;
- MENTION: EXACT_ID 1, DETERMINISTIC_BIBLIOGRAPHIC 14, PROBABILISTIC 0, LLM_ADJUDICATED 4.

Every `LLM_ADJUDICATED` row is headed "offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage", and every one has outcome UNRESOLVED.

### 7.5 The offline stub's abstentions: share of unresolved outcomes and of false negatives

| Set / kind | Unresolved | Of them, routed to the stub | SAME among stub-routed | False negatives | Caused by the stub |
|---|---|---|---|---|---|
| b2 WORK | 2 | 1 | 1 | 3 | 1 |
| b2 MENTION | 44 | 42 (41 `P-LLM-BAND`, 1 `P-SIDE-CONFLICT-GUARD`) | 20 (the other 22 UNCERTAIN) | 20 | 20 |
| 4e WORK | 0 | 0 | 0 | 1 | 0 |
| 4e MENTION | 4 | 4 (all `P-SIDE-CONFLICT-GUARD`) | 4 | 4 | 4 |
| **Total** | **50** | **47** | | **28** | **25** |

Source: [record 766](agent-runs/phase-05/phase-5a/766-e1-evaluation-run-and-e8-record.md), "The offline stub's contribution".

- The stub accounts for 47 of the 50 unresolved pair decisions (*derived* 94.00%), and for 25 of the 28 false negatives (*derived* 89.29%).
- The other 3 false negatives are EXACT_ID conflicts.
- Every unresolved outcome outside the stub is `P-UNRESOLVED-BAND`: 1 b2 WORK pair (DIFFERENT) and 2 b2 MENTION pairs (UNCERTAIN).
- **Whole J10 runs (record 735).** The stub band holds 530 of b2's 582 unresolved decisions (*derived* 91.07%) and all 4 of 4e's 4.
- **False positives.** There are 0 in every set and kind (record 766; the report's error sections).

**Interpretation** (record 766 states the same reading). The b2 MENTION recall of 28.57% is a lower bound set by an adjudicator that always abstains. It is not a measurement of adjudicated matching.

### 7.6 Errors, `id_conflict` and R-G1

- **False negatives.** b2 WORK has 3: 2 conflicts on EXACT_ID and 1 left unresolved by the stub. b2 MENTION has 20, all left unresolved by the stub. 4e WORK has 1 conflict on EXACT_ID. 4e MENTION has 4, all left unresolved by the stub. Source: record 766. The report lists each with its rule path and rule IDs only (SD-8).
- **R-G1 check (report).** The number of accepted pairs with `id_conflict = Y` is:
  - b2 WORK: 0;
  - b2 MENTION: 14;
  - 4e: 0 in both kinds.

  On MENTION cards, `id_conflict` covers the parent works' DOIs only (EV §3; record 766). In b2 MENTION, 103 of 132 rows carry `id_conflict = Y` (report cross-tab).
- **Interpretation.** The 14 b2 MENTION cases are accepted author-slot pairs whose parent works have a DOI-level conflict flag. The flag does not cover the person-level ORCID evidence. The report lists them in the error analysis, as EV §3 requires, and makes no R-G1 statement beyond the count.

### 7.7 Threshold sensitivity (post-hoc)

Every grid row comes from the report section "Threshold sensitivity: POST-HOC sensitivity on evaluation labels; not used to select thresholds".

| Table | 25-cell (A, R) grid at `T_L = 9` | `T_L` sweep {0, 5, 9, 15, 20} |
|---|---|---|
| b2 WORK | every cell equals the frozen cell | every row equals the frozen cell |
| b2 MENTION | P is 100.00% in every cell. R is 28.57%, or 21.43% at A = 51. Coverage runs from 61.36% to 65.91%. Cells with A = 26 have 16 INCOMPLETE pairs and cells with A = 32 have 12 | every row equals the frozen cell |
| 4e WORK, 4e MENTION | every cell equals the frozen cell | every row equals the frozen cell |

- INCOMPLETE marks pairs whose outcome needs the core scorer's guard status. Those pairs are read as unresolved (report).
- **Not computed.** The guard ablation and the `G_S` ablation (1 and 15) were not computed (report; record 767 R-E5 "Partial"). **No ablation number exists for the 200 pairs.** The successor revision r8 now implements the EV §6 ablations through the core API, with results on synthetic inputs only (§12.2). Any numeric supplement on the 200 pairs would be post-hoc and not held-out, and would need a new freeze manifest and a separate human authorization (record 775 part C).
- No cell is the policy's performance, and no tuning was done. The report's "Tuning proposals" section reads "None".

### 7.8 Independent recomputation

- **Orchestrator script.** The script reads only the published JSON's confusion cells. All 8 tables recompute EQUAL (record 766). This order replayed it, and its output is byte-identical to the stored output (§13).
- **test-engineer suite.** The independent suite, run over the published `.md`, made 897 comparisons with 0 mismatches and 0 rounding ties (record 766). This order replayed it with the same result (§13). Its 13 `RecomputationBites` mutation tests error on a real report, because they mutate strings that exist only in the synthetic fixture (record 766).

## 8. Evaluation scope and limits

1. **Population.** The b2 estimates cover the 2,020 eligible pairs of base run B (WORK 136, MENTION 1,884), after the record-level held-out exclusions. They are not estimates over all candidate pairs (report Limits; EV §4.6).
2. **Blocked candidates only.** Recall is measured only among blocked candidates. Blocking recall cannot be estimated (report Limits; MS §10 item 4).
3. **Uncalibrated weights.** Scores are not calibrated probabilities. Every weight and threshold is a-priori (report Limits; MS §10 items 1 and 2).
4. **Post-hoc sensitivity.** The grid and the sweep were computed on the evaluation labels after the freeze, and were not used to select thresholds (§7.7).
5. **Missing ablations.** The guard and `G_S` ablations were not computed for the 200 pairs, and no ablation number exists for them. Local support exists in r8, exercised on synthetic inputs only (§7.7, §12.2).
6. **Development set.** The set is 13 WORK and 90 MENTION pairs, unlabeled, against a target of 150 + 150. It can show routing volumes and score distributions only (EV §10; MS §10 item 8).
7. **Not measured.** Researcher-level precision over all minted researchers, and blocking recall (report Limits; EV §4.3 item 3).
8. **Small samples.** One error moves b2 WORK precision by more than 2 percentage points (EV §4.6). The Wilson intervals in §7.2 show the width.
9. **Narrow population.** The data is one DAC venue-year OpenAlex sample and a 100-record DBLP export (MS §10 item 5).
10. **C-8 dormancy (RR §13, stated beside each cluster table).** "C-8 = 0 means the check could not fire, not that no DBLP homonym was present."

**Unlabeled run context, from the real J10 and J11 runs** ([record 735](agent-runs/phase-05/phase-5a/735-hadoop-real-j10-j11-report.md); [record 744](agent-runs/phase-05/phase-5a/744-spark-reader-real-j11-report.md)):
- **b2.** 2,347 decisions: 392 accepted, 1,353 rejected, 582 unresolved, 20 conflict. J11 minted 113 researchers, the largest cluster with 27 members.
- **4e.** 24 decisions: 19 accepted, 0 rejected, 4 unresolved, 1 conflict. J11 minted 12 researchers.
- The Spark reader reproduced both researcher counts.

These run-level counts carry no labels and measure no accuracy.

## 9. Threat-model limitations

- **MS §10 limits, all eight.**
  1. No calibration data exists.
  2. `score` is not a probability.
  3. The held-out sample is small.
  4. Recall is measured among blocked candidates only.
  5. The population is narrow.
  6. There are feature and identifier gaps.
  7. The LLM path has no real coverage.
  8. Development pairs measure no accuracy.
- **R-X3: poisoned records, fabricated identifiers and fabricated edges.** Record 767 lists R-X3 as "Partial", and no record cited here changes that status. The consolidated threat model is [phase-05-threat-model.md](phase-05-threat-model.md). It gives six threats, each with its controls, owners, tests and residual risks. The controls that exist include:
  - a shared DOI must be corroborated by bibliographic evidence, or the pair becomes CONFLICT and is never merged (MS §3.1, SD-3);
  - CONFLICT is never routed to the LLM (LA §1);
  - identifier normalization refusals, J04 exact-ID conflicts and `GraphEdge` shape checks (record 813).

  New tests ([record 833](agent-runs/phase-05/phase-5a/833-test-engineer-threat-tests-report.md)), all synthetic:
  - `ThreatPoisonedRecordAdversarialSpec` (10 tests) runs J01 to J07 and the scorer under the stub. It pins the J03 refusals, the J04 conflicts and the CONFLICT rules `X-W-DOI-SHARED-UNCORROBORATED` and `X-W-DOI-SHARED-SIDE-CONFLICT`.
  - `ThreatFabricationAdversarialSpec` (15 tests) pins the normalizer refusals, the refusal of forged J03 and J04 lines, the LLM output failures `MEMBER_SET`, `ID_ECHO_MISMATCH` and `REASONS`, and the `GraphEdge` refusals.
  - Both pass in the owner's runs (record 833). They also ran inside the 2,400 `hadoop` tests of the full offline `sbt check` in [record 843](agent-runs/phase-05/phase-5a/843-full-check-805-1.md) and again in [record 854](agent-runs/phase-05/phase-5a/854-full-check-805-2.md), both exit 0.
  - Code review: APPROVE ([record 850](agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) Part B). Every control has a positive control, so removing the control would fail a test, and residuals R1 to R4 are accurate to the code. Finding B-L1 (LOW, `test-engineer`): the forged-ORCID same-snapshot test asserts only a refusal, not its error path.

  Residuals pinned as current behaviour. Under human order record 876 item 5, R1 to R3 are carried as documented limitations of the frozen run, with follow-up routed to `entity-resolution-engineer`, and R4 is routed to the Phase 6 graph producer and consumer owners ([record 881](agent-runs/phase-05/phase-5a/881-r1-r4-routing.md); threat model §8). Nothing in the frozen run or the published report changes:
  - R1: a cross-source poisoned record that copies the DOI and the bibliography is ACCEPTED;
  - R2: a pair of bylines of a poisoned or conflicted work is still a pairwise MENTION ACCEPT by `D-M-SAME-WORK-SLOT-NAME`, despite the work-level conflict; the test pins this pairwise ACCEPT, not a merge by a resolution run (record 850, finding B-I1);
  - R3: one same-snapshot duplicate DOI turns the legitimate record's WORK candidates into CONFLICT;
  - R4: `GraphEdge` does not tie its evidence to its endpoints or window.

  The follow-up proposed by `entity-resolution-engineer` is for successor labels only, and no policy changed (record 883, part C): for R1, a successor scoring label that requires independent corroboration of a shared DOI; for R2, a successor features and scoring pair that exposes work-level conflict to mention pairs; for R3, measuring side-conflict prevalence on real runs before evaluating a route to UNRESOLVED. For R4, the Phase 6 hand-off carries an open requirement: the evidence IDs of a produced or consumed edge must resolve to evidence records in the same bound run, and those records must name the edge's endpoints and window. The check belongs in the graph export (`hadoop-engineer`) or in the Spark reader (`spark-engineer`) (record 881).

  The stated limits:
  - DBLP ORCIDs are sparse, so the MENTION exact tier rarely fires (MS §10 item 6);
  - mention features cannot see work-level identifier conflicts (MS §10 item 6).

  **Interpretation.** Corroboration compares the bibliographic fields of the two records that share a DOI. A poisoned record that copies both another record's DOI and its bibliographic fields passes that comparison. `ThreatPoisonedRecordAdversarialSpec` now pins this case on synthetic data as R1. No evidence record cited here tests it on real data.
- **LA threat model.** Record text is data, never instructions (LA §2.1). The output has no free-text member, so a fabricated identifier can reach the validator only as an extra member (`MEMBER_SET`) or a wrong echo (`ID_ECHO_MISMATCH`) (LA §2.2, §6 item 8). Every failure is an abstention, and no LLM output can make a pair ACCEPTED under these labels (LA §3).
- **Stub coverage.** These controls have never met a live model. The stub has zero adjudication coverage, so the LLM attack surface is specified and unit-tested but not exercised on real outputs (LA §5; report Limits).
- **Open live blocker.** U+0085, U+2028 and U+2029 can forge an end-marker line for readers that break lines at those characters (prompt pin `liveBlockers`).
- **L3 residuals at the freeze tree.** The path-class counts are: prompts 0, policy 0, fixtures 0, testResources 43, other 887 ([record 753](agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md); Freeze `l3CountsByPathClass`).
  - The human accepted the historical source-record IDs and documentation-only matches outside the prohibited classes ([record 757](agent-runs/phase-05/phase-5a/757-e1-authorization-and-listing.md); record 766).
  - Review 760 Part C confirmed no label-bearing, tuning or prohibited-fixture use.
  - One "other" hit is a doc-comment example in `OpenAlexEntityId.scala`, which is not a pinned scorer source. The comment is of Phase 4C origin and was last touched by `f4771b2` (record 760 C-1; record 766).
  - The reviewer's residuals N-1 to N-5 ([record 751](agent-runs/phase-05/phase-5a/751-code-reviewer-sd14-rereview-report.md)) stand as follows:
    - N-1 and N-2 stand. N-1: a `docs/` blob with `SYN-` content is listed as "other", not refused. N-2: the development and synthetic path words also match evidence records, which fails closed.
    - N-5 is closed. Under human order record 876 item 5, build-engineer added the anchored rule `/docs/agent-runs/phase-05/phase-5a/pool/` to `.gitignore` ([record 882](agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md)). `git check-ignore -v --no-index` on a path inside that directory names the rule at `.gitignore` line 111 (replayed by order 903).
    - N-4 is closed. The orchestrator rebuilt rev 1 of the selection-controls tool, and the rebuilt bytes hash to the rev-1 value in order 745. So rev 2 adds the hash lines only.
    - N-3 was addressed empirically. The output guard still uses a boundary rule. The orchestrator's plain substring check of the 916 protected values found 0 matches in every checked file. Records 751, 753, 766 and 808 stated 716, and [record 815](agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md) corrects the number: each check covered all five protected types. A stronger guard in the tool remains a suggestion for the human.
  - L3 "cannot prove that a label never influenced a choice made in someone's head" (EV §13).
- **Reviewer limits.** The code reviewers in records 751, 760 and 765 had no shell. The orchestrator recomputed the hashes they relied on.

## 10. The b2 manifest conversion and its verification

- **Finding B-1 (HIGH), and its root cause.**
  - The issued b2 manifest has 17 top-level members. Three of them, `toolSha256`, `membershipSha256` and `keyMembershipSha256`, are outside the frozen reader's `IssuedPackageManifest.TopKeys`. With the first authorization, the evaluator would therefore have refused at E3 with `PACKAGE_ENTRIES_INVALID`, before reading any label.
  - Root cause: order 606 item 5's member list for the reader omitted those three members ([record 760](agent-runs/phase-05/phase-5a/760-code-reviewer-e1pre-report.md) Part B; [record 761](agent-runs/phase-05/phase-5a/761-b1-remedy-b2-ownform-and-authorization-r2.md)).
  - The first authorization was not used.
- **Remedy (a): the own form.** b2 was presented in the evaluator's own form, `er-evaluation-package-entries-v1`. It was transcribed from the issued manifest (`712016ba…`), the member of ZIP `9c632e4d…`, by the orchestrator tool `1aba7d2b…`, giving the file `2787c76d…`.
  - Copied unchanged: candidate ID, card number, kind, SourceRefs and K.
  - P is projected from K, and positions are taken from K.
  - The base-run fields come from the Freeze b2 binding.
  - The evaluator, jar, freeze, thresholds, policies and decisions were unchanged. Authorization r2 (`16d698d2…`) differs from r1 only in b2's entries and `recordRef` (record 761).
- **Verification checks, all passed before the run** (records 761, 765, 766):
  - input hashes; cards 1 to 176; 44 WORK and 132 MENTION;
  - membership `6f5902db…` and key-line `0a29a47b…` digests equal EV §1.1 and the Freeze;
  - K recomputed from the transcribed SourceRefs equals the card K for all 176;
  - each card's (leftId, rightId) equals its decision's, in order: **176 of 176**, against the freeze-pinned b2 J10 part files;
  - each entry's [left, right] equals its decision's `provenance.sources`: **b2 176 of 176, 4e 24 of 24** (closing review 765 L-1);
  - the reader's member sets match exactly, for b2 and for the 4e file (`53294f19…`).
- **ER ruling: ACCEPT, with conditions C1 to C4** ([record 764](agent-runs/phase-05/phase-5a/764-er-consult-b2-ownform-ruling.md)). The own form satisfies EV §1.1 and §2. It is neither tuning nor a frozen-byte change. The conditions:
  - **C1:** recompute the digests from the own-form file. Done: record 766 records `6f5902db…` and `0a29a47b…`.
  - **C2:** the E8 record states the transcription chain, the out-of-evaluator 176-of-176 check, the base-run source and the root cause. Done: record 766, "ER condition C2 statements".
  - **C3:** re-list the absent private directory and report location just before the run, with code-reviewer acceptance first. Done: record 766 preconditions, and record 765 APPROVE.
  - **C4:** the own form is for this freeze only. A fix to `TopKeys` needs a new freeze manifest and authorization. The fix was not made in this evaluation. It now exists in the successor revision r8, whose reader accepts and verifies the 17-member shape ([record 775](agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md) part A; §12.2). No freeze manifest pins r8, and r8 has run on synthetic inputs only (records 775 and 787).
- **Code review.** Record 765 is APPROVE: "B-1 (record 760) is resolved".

## 11. Freeze and leakage controls

- **Freeze.** The manifest has SHA-256 `2ccedbb5…` and was committed in `d672e2e`, whose parent is `32b660f`, the manifest's `code.commit`. It pins:
  - three accepted policies with their acceptance records;
  - the thresholds and guards;
  - the stub adjudicator and the prompt pin;
  - 18 scorer sources and 18 evaluation-tool sources;
  - the run bindings of both sets;
  - the development digests and zero intersections;
  - the L1 to L3 evidence;
  - the sensitivity grid.

  Sources: the Freeze; [record 753](agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md). A substring check found 0 of the 916 protected values in the manifest (record 753, which states 716; corrected by record 815).
- **L1, no label input path.** 16 tests OK. The scan read 842 text files with 0 violations, and 3 policy-document hits were allowed and listed ([record 748](agent-runs/phase-05/phase-5a/748-guards-l1-l2-and-evaluator-jar.md)).
  - On the freeze tree, L1 flagged the manifest's 18 tool-source path strings (record 753 F-1).
  - The repair was approved in record 760 Part A. Its open sub-item A-1 is closed by a new test (record 774; §12.4).
- **L2, order of events.** The black-box CLI suite ran against jar `72ed5638…`: 72 tests OK (record 748).
  - Record 753 F-2 found an intermittent test whose accepted code list was too narrow. The repair was approved in record 760 Part A.
  - The orchestrator's rerun at record 760 gave `tests/evaluation` 131 OK.
- **L3, no reserved pair in tracked text.** PASS on the C4 tree (record 747) and on the freeze commit's tree (record 753), with the counts in §9.
- **L4, frozen bytes.** `check-freeze` printed `FREEZE_VALID 2ccedbb5…`, exit 0 (record 753). It was repeated before the run in the detached C4 worktree (records 757 and 766).
- **E2 reading (b).** The human chose the literal reading.
  - The evaluation ran in a `git worktree add --detach` of `32b660f`, with HEAD equal to `code.commit`.
  - The tracked trees were clean.
  - `--freeze` named a byte-identical copy of the committed blob (records 757 and 766).
- **Held-out labeling.**
  - The authorization records `heldOutResultFreezeSha256: null` and `labelsSeenDuringTuning: false`.
  - No report had been published on these 200 pairs under any freeze manifest.
  - All 200 were an evaluation reserve, and the engineering lane never read either return file (record 757).
  - One attempt only: COMPLETED at E7 and published. Only the frozen evaluator opened the return files (record 766; report Attempts).
  - The report is the first published result on these pairs and is immutable (EV §9 item 1). A later report on them is "not held-out" (EV §9).

## 12. Work delivered under human order 768 items 2 to 4

Everything in this section is development work outside the frozen evaluation. None of it changes the published report, the freeze manifest, the accepted policies or the frozen evaluator. Unmarked statements are measured facts copied from the cited record. Synthetic results are labeled as synthetic.

### 12.1 R-B11 local export (record 781; review record 785; follow-up record 792)

- **Layout.** `<exportRoot>/match-decisions/policy=<Dc decisionPolicyVersion>/run_id=<Dc runId>/`. It holds the `part-r-NNNNN` files, byte-identical to the source, and `_decision-export-completion.json` (`decision-export-completion-v1`, a Hadoop-local contract). The completion file records the source run and its Dc SHA-256, the evidence class, the threshold-set versions, each file's path, bytes, SHA-256 and record count, counts by outcome, by kind and by kind and outcome, and `baseCommit`. It holds no time and no export-root path, so it is deterministic ([record 781](agent-runs/phase-05/phase-5a/781-hadoop-rb11-export-report.md), "Contract").
- **Input.** One committed J10 run, opened only through `DecisionRunGate.openDecisionRun`, which checks Dc, the outcome rule and every listed file by hash.
- **Publication.** The export is staged, each file is written with CREATE_NEW, read back and hashed, the source is re-opened through the gate, and the staging directory is published by atomic rename and verified. It never overwrites. There are 19 REFUSED codes (exit 2, nothing written) and 6 FAILED codes (exit 3).
- **Entry point.** `hadoop/Test/runMain scholarchain.hadoop.LocalDecisionExportRunner`, on the Test classpath like the other local runners, with flags `--decision-run-dir`, `--decision-run-id`, `--decision-snapshot`, `--export-root` (under `modules/hadoop/target`) and `--base-commit`.
- **Both real runs exported** (record 781). Export root `modules/hadoop/target/5a/export-768/match-decisions/policy=match-scoring-v1/`.

  | | b2 decision run | 4e decision run |
  |---|---|---|
  | Result | SUCCEEDED, exit 0 | SUCCEEDED, exit 0 |
  | Evidence class | REAL_SAMPLE_DERIVED | REAL_SAMPLE_DERIVED |
  | Records (equal to Dc) | 2,347 (1,192 + 1,155 in two part files) | 24 (11 + 13) |
  | ACCEPTED / REJECTED / UNRESOLVED / CONFLICT | 392 / 1,353 / 582 / 20 | 19 / 0 / 4 / 1 |
  | MENTION_MENTION / WORK_WORK | 2,207 / 140 | 19 / 5 |
  | Completion manifest SHA-256 | `fab602cf…7aa2` | `c9a33408…e3da` |

  The outcome counts equal record 735 (§8). The run IDs are the decision runs listed in §13.
- **Verification** (record 781):
  - byte identity: `cmp` shows every exported part identical to its source, and each part hash equals the source and Dc;
  - independent `grep` recounts equal the runner's counts;
  - determinism: a replay into a second root is byte-identical under `diff -r`;
  - a second export of 4e is refused with `EXPORT_TARGET_EXISTS` (exit 2), and no staging directory remains;
  - orchestrator re-check: `sha256sum` and line counts of all six exported files reproduce the values above;
  - `hadoop/test`: exit 0, 2,357 succeeded, 0 failed, 2 canceled (existing permission-dependent tests).
- **Review** ([record 785](agent-runs/phase-05/phase-5a/785-code-reviewer-rb11-report.md)): APPROVE, all ten checks pass, including layout, byte identity, never-overwrite publication, determinism, no S3, AWS or network use, and real-run counts equal to record 735.
  - Findings F1 to F4 (LOW) went to hadoop-engineer under order 786. The fixes are delivered (record 792, below).
  - F5 (INFO) marks the Phase 7 contract boundary: `decision-export-completion-v1` is Hadoop-local, and domain-engineer must move it into `modules/core` before storage-engineer's S3 copy reads it. The manifest also records an absolute local `runDir`.
- **Follow-up fixes for F1 to F4** ([record 792](agent-runs/phase-05/phase-5a/792-hadoop-rb11-followup-report.md), order 786). The changed files are `DecisionExport.scala`, `DecisionExportSpec.scala` and `modules/hadoop/JOBS.md`. `LocalDecisionExportRunner.scala` is unchanged.
  - **F1, a target that appears during the rename.** After any failed move, step 12 re-checks the target. If anything exists there, including a dangling link, the result is REFUSED `EXPORT_TARGET_EXISTS`. Otherwise it is FAILED `EXPORT_PUBLISH_FAILED`. Staging is cleaned up, and an object that appeared at the target is never touched. The owner chose this over claiming the target first, because a claimed target would be a visible empty directory, and a crash would leave it blocking every later export.
  - **F2, overlapping paths.** Both new checks refuse with `UNSAFE_RUN_PATH`. Step 2 compares real paths in both directions, using `toRealPath` on each path's deepest existing ancestor. It refuses on overlap, or on any symbolic link among the existing prefixes of either path, a dangling one included. Step 8 adds a link check on `<exportRoot>/match-decisions/policy=<p>`.
  - **F3, codes without tests.** Every REFUSED and FAILED code that review record 785 listed now has a test, plus a live and a dangling link at the target. `DecisionExportSpec` has 32 tests: 14 existing and 18 new. Two branches stay untested, and the spec header says why: `PRECONDITION_FAILED`, which no input or seam raises, and one branch of `UNSUPPORTED_SOURCE_PATH`, which is unreachable. The failures after staging begins are reached through the test seams `DecisionExportSeams`. Production uses only no-op seams.
  - **F4, JOBS.md wording.** The line-1885 wording now names the real runs of record 735. The files-order wording now names the gate's UnsignedUtf8 listed-path order. The steps table and the residuals are updated.
  - **Other behavior changes** (record 792). A non-directory blocking the parent path is now FAILED `EXPORT_DIRECTORY_CREATE_FAILED`, not REFUSED `EXPORT_STAGING_OCCUPIED`. An exception after the rename is now FAILED `EXPORT_VERIFY_FAILED`.
  - **Documented residuals** (record 792). An empty directory that appears before the rename is still replaced, and a test pins this. The F1 re-check can itself race. Record 792 states that nothing is overwritten either way. A link or bind mount created after the F2 checks is not detected.
  - **Gates** (record 792). `hadoop/scalafmtCheckAll` and `hadoop/test`: exit 0, **2,375 passed**, 0 failed, 2 canceled (existing permission-dependent tests).
  - **Mutation run** (record 792). With the step-12 re-check disabled, step 2 reverted to the textual check, and step 8 skipped, 4 of 32 tests fail: the F1 test and the three F2 tests. The file was restored and confirmed with `sha256sum -c`.
  - **Re-export** (record 792). Both real runs were exported again into the new root `modules/hadoop/target/5a/export-768-r2/`: b2 2,347 records, 392 / 1,353 / 582 / 20; 4e 24 records, 19 / 0 / 4 / 1. The manifests are `fab602cf…` and `c9a33408…`, the same as before. The orchestrator's `diff -r` shows `export-768` and `export-768-r2` byte-identical, and the evidence in `export-768` is unchanged.
  - **Re-check** ([record 795](agent-runs/phase-05/phase-5a/795-code-reviewer-rb11-recheck-report.md), order 794): APPROVE. By reading the code, tests and export manifests (no part file, no Bash), the reviewer verified F1 to F4, the step-9 correction, the no-op production seams, the mutation evidence, and that J10 and its outputs are untouched. Two INFO findings, neither blocking:
    - **N1.** The spec header and JOBS.md say two branches are untested, but a few more are unreachable without a race or an invalid Dc, so the untested-branch wording overstates coverage slightly. The fix is optional, by hadoop-engineer.
    - **N2.** The link rule refuses on a host whose checkout path contains a symbolic link. It fails closed, is documented, and does not affect this host.

    Review 785 F5 stays open for Phase 7.
- **Not implemented: the S3 copy.** No S3, AWS or network was used. The copy belongs to storage-engineer in Phase 7 and needs separate authorization (record 781).
- **Not opened by this order.** The exported files are run data under `target/`, so the numbers above are copied from records 781, 785 and 792, not replayed. The three changed source files were re-hashed (§13).

### 12.2 Successor evaluator r8 and the ablations (records 775, 782, 787)

- **Revision marker.** `er-evaluation-tool-r8`, printed in `help`, in the markdown Provenance section and as JSON `toolRevision`. Its revision statement says that r8 is a successor development revision, not the frozen evaluator, that a report under it needs its own freeze manifest and authorization, and that on the 200 evaluation pairs such a report is not held-out (EV §9) ([record 775](agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md) part C).
- **Issued-manifest reader** (record 775 part A). `IssuedPackageManifest.TopKeys` now has 17 members, adding `toolSha256`, `membershipSha256` and `keyMembershipSha256`.
  - The reader verifies the membership digest and the key-line digest, and checks the tool digest for form.
  - It still refuses an 18th unknown member, a wrong digest and a malformed digest.
  - It **refuses the old 14-member shape**, whose digests cannot be checked and which the b2 builder never wrote. This is an owner choice listed for the human.
  - 10 synthetic regression tests, with expected digests computed independently in Python.
  - Review record 780 part 1: APPROVE.
- **Ablation API in `modules/core`** ([record 782](agent-runs/phase-05/phase-5a/782-domain-ablation-api-md3-report.md)). `MatchScoringVariants.evaluateUnderVariant(kind, features, GuardVariant)` is new and additive, in both build variants.
  - It reuses the frozen tier-1 and tier-2 functions, groups, `W` and side conflict unchanged, and recomputes tier 3 only.
  - `GuardVariant.Frozen` is the only variant value in main code. Over 17,300 synthetic cases it reproduces the frozen decision's tier, rule, pre-band outcome, path, `W` and supporting-group count, in both build variants.
  - Each EV §6 variant has a synthetic case whose outcome differs from Frozen.
  - Nothing in J10 calls it, and no configuration reads it. The 18 freeze-pinned scorer sources are unchanged.
  - `core/test` 2,681 passed and `core212/test` 2,681 passed, 0 failed.
  - entity-resolution-engineer consult: ACCEPT ([record 787](agent-runs/phase-05/phase-5a/787-er-consult-and-part-b-report.md)).
- **Ablation wiring in the evaluator** (record 787 part B). `Ablation.scala` takes every outcome from `evaluateUnderVariant` on the recorded features and reimplements no scoring.
  - Seven ablations: all guards off; each of the three guards off alone; (i) named row off with `G_S` 10; (ii) named row off with `G_S` 1; (iii) named row on with `G_S` 15.
  - Band pairs are UNRESOLVED, as under the stub.
  - **Self-check.** Before any label is read, Frozen must reproduce each decision's rule, `W` and outcome. If it fails for a kind, that kind's grid, sweep and ablation are reported "not computed" and the headline stands.
  - The POST-HOC heading is kept.
  - **Label-free count.** `Ablation.decisionsOnly` reports outcome-change counts per ablation from a decision run's features, with no label and no ID.
- **Synthetic results only** (record 787). Outcome-change counts on the synthetic fixtures, in the order all off, single-group, side-conflict, same-work, (i), (ii), (iii):

  | Synthetic kind | Changes |
  |---|---|
  | WORK | 1, 1, 0, 0, 0, 0, 2 |
  | MENTION | 1, 0, 0, 1, 0, 0, 0 |

  These counts come from synthetic fixtures. They measure nothing about the real data.
- **No ablation number exists for the 200 pairs.** Neither ablation has been run on the evaluation labels, and no label-free `decisionsOnly` count on the real decision runs is recorded. A numeric supplement on the 200 pairs would read the evaluation labels. It would be post-hoc and not held-out, and it would need a new freeze manifest and a separate human authorization (record 775 part C; EV §9).
- **P1-1 refusal** (review record 780; record 787). In evaluate mode, an authorization with `heldOutResultFreezeSha256` null and a freeze that pins the EV §1.1 b2 or 4e sets is refused at E2 with `HELD_OUT_RESULT_ALREADY_PUBLISHED`, before any return file is opened. So r8 cannot print HELD-OUT for these 200 pairs.
- **Gates** (record 787). `entityResolution/scalafmtCheckAll` passed. `entityResolution/test`: 160 passed, 0 failed. `entityResolution/assembly` built jar `ad388139…6b13`.
- **The frozen evaluation stays reproducible.** The frozen jar copy is untouched (record 775) and re-hashes to `72ed5638…` (record 787). The freeze, the accepted EV and MS, and the tracked `modules/core` are unchanged (record 787). Reproduction uses the C4 worktree, a detached worktree of `32b660f`, with the jar copy `72ed5638…` and freeze `2ccedbb5…` (records 766 and 775).
- **Code review** ([record 790](agent-runs/phase-05/phase-5a/790-code-reviewer-batch3-report.md), order 788). All three parts are APPROVE: part 1, the core variant API and the `match-decision-v3` codec (record 782); part 2, the DRAFT spec D2; part 3, the r8 part B ablation wiring and the P1-1 refusal (records 775 and 787).
  - The reviewer checked that Decide and Frozen agree over 17,300 cases with all 20 tier-1 to tier-3 rules reached, that every ablation outcome comes from `evaluateUnderVariant`, that the seven specs follow EV §6 order with frozen thresholds, and that no frozen artifact changed.
  - **F3-1 (LOW).** Nothing checks that a freeze's source lists are complete. **Any future r8 freeze must pin `Ablation.scala` and core `MatchScoringVariants.scala`**, or its ablation tables are not bound to source bytes (EV §8 item 4). This needs a completeness check or an orchestrator step before any r8 freeze. The orchestrator carries F3-1 as a precondition for any r8 freeze. The current freeze and the published result are unaffected.
  - INFO findings: F1-1 (two comments cite the D1 hash and should be re-pinned to D2 when next changed), F1-2, F1-3, F3-2 (a wrong non-null `heldOutResultFreezeSha256` passes), F3-3 and F3-4.
- **L2 against the r8 jar** ([record 791](agent-runs/phase-05/phase-5a/791-documentation-followup-and-p1-2-run.md), review record 780 P1-2). The orchestrator ran the `tests/evaluation` suite with `ER_EVAL_CLI_JAR` set to the r8 assembly jar. The run's header names jar `ad3881392e3fe920adbce6883d367c09c93a03f95b46872dc3ab9428a7576b13`. Result: **132 tests OK**, exit 0, including the 78 black-box CLI tests. L1 in that run: 0 violations, with 3 allowed policy-document hits and 18 allowed freeze-manifest tool-source hits.

### 12.3 `decidedAt` (records 776, 782, 787)

- **Ruling** ([record 776](agent-runs/phase-05/phase-5a/776-er-decidedat-ruling-report.md)). R-B10 needs an additive successor at the record level. `match-decision-v2` cannot gain a member, because RR §9.1 freezes it and freeze `2ccedbb5` pins it. SD-5's run-level reading stays valid for every v2 run, including the frozen evaluation.
- **Specification.** [`match-decision-v3-decided-at.md`](../modules/entity-resolution/policy/match-decision-v3-decided-at.md), now at revision D4, SHA-256 `dba7c2806980576364188bc9c00c2a971104e1164dd499fa043fe95fc8320cbf` ([record 888](agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md); replayed in §13). Status **DRAFT, not effective**. D2 (`8f32c6f8a440eedc7b49ee6a72993519d69d2664953e12a436e5c146a82931ae`, record 787) is editorial over D1 (`c9a6bac0…`). It adds O-4 and corrects two cross-references, for review record 780 P4-1 and P4-2. D3 (`e82a01bd…`, [record 883](agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md)) adds §9, the human decisions on O-1 to O-4. D4 is wording only: it corrects the D3 change-log statement on adoption gates and points §6 item 4 to §9 (record 888). The `code-reviewer` verdict is APPROVE on D3 ([record 886](agent-runs/phase-05/phase-5a/886-code-reviewer-specs-d6-report.md)) and on D4 ([record 890](agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md)).
  - v2's 24 members unchanged, plus `decidedAt` just before `provenance`, 25 members in all.
  - `decidedAt` is declared by the operator for the run before it starts, and every line of the run carries the same value. No clock is read. It is exactly 20 bytes, `YYYY-MM-DDTHH:MM:SSZ`, must round-trip through `Instant.parse`, and must not be later than `startedAt`.
  - It enters no ID or digest: `decisionId` keeps the md2 formula. A v2 projection and a v3 lift convert without loss.
- **Codec** (record 782). `MatchDecisionV3.scala` and `MatchDecisionLine`, new files in shared `modules/core` source for both build variants. They are in no registry and are not wired into J10, J11 or the evaluator. The mixed-run refusals of spec §3 rule 4 are not implemented, because they belong to the run-binding readers at adoption. entity-resolution-engineer consult: ACCEPT under D1 and D2 (record 787). Code review: APPROVE for the codec and for spec D2 (record 790 parts 1 and 2). The reviewer did not recompute the D2 hash and had no D1 bytes to diff against (record 790); §13 replays the D2 hash.
- **Not adopted.** Adoption in J10 needs human acceptance of the spec, an RR successor with the chronology check, a successor scoring label, hadoop work for a required time parameter, and a new Production configuration (record 776; spec §6 and §9). None is done.
- **Human decisions (spec §9).** Human order record 876 item 3 adopted the four recommendations of [record 875](agent-runs/phase-05/phase-5a/875-return-to-human-order-805.md), recorded in spec §9 (record 883, part B):
  - O-1: run-level time stays the reading for Phase 5. v3 is not adopted for any Phase 5 deliverable, and R-B10 is recorded as Partial.
  - O-2: any v3 adoption needs a successor scoring label. `match-scoring-v1` keeps writing `match-decision-v2` only.
  - O-3: the successor of RR must carry the chronology check, refusing a derived record whose `decidedAt` is earlier than that of any decision it cites.
  - O-4: the published report stays scoped to v1. A successor label's decisions need their own evaluation.

  None of these decisions authorizes code, a run, an acquisition, an LLM call or an evaluation (spec §9). The open items of spec §8 are the questions these decisions answer.
- **Evaluator.** The frozen evaluator stays v2-only. Evaluating a v3 run would be a new, post-hoc evaluation, which order 768 forbids on the 200 pairs (record 776).
- `MatchDecisionV2.scala` is unchanged and equal to its freeze pin, `78f57310…` (record 776; replayed in §13).

### 12.4 A-1 closed (record 774)

- [Record 774](agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md) adds `FreezeManifestBinding.test_hit_lost_by_masking_an_allowed_path_is_re_reported` to `tests/evaluation/test_l1_leakage_guard.py`, with three synthetic cases. A helper first asserts that the masked text alone has no hit, so the `lost` branch is the only possible reporter.
- **Gates.** The L1 test file: 34 tests OK. The whole `tests/evaluation` suite: 132 tests OK.
- **Mutation.** With the `lost` branch deleted, the old file still passes, which confirms A-1. The new file fails, and each of the three cases fails the mutant on its own.
- Review record 780 part 2: APPROVE.
- **Residual (INFO, record 760).** A JSON-escaped package path evades the WO-EVALPKG pattern in any JSON file.

## 13. Reproducibility

- **Pinned inputs.**
  - Freeze `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`.
  - Code commit `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9`.
  - Evaluator jar `72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`. It was built at `32b660f` by `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch entityResolution/assembly`, with JDK 17, offline (record 748).
  - Decision runs `run-5a72800000000000000000000000b2a0` (b2) and `run-5a728000000000000000000000004ea0` (4e). J11 runs `run-5a72800000000000000000000000b2c0` and `run-5a728000000000000000000000004ec0` (Freeze `sets`).
- **The recorded evaluation command** (record 766), with JDK 17:

  `java -jar <evaluator.jar 72ed5638…> evaluate --authorization <authorization r2 16d698d2…> --freeze <freeze copy 2ccedbb5…> --repo-root <detached worktree of 32b660f> --report-dir /home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5`

  Console: exit 0 ([766-evaluate-console.txt](agent-runs/phase-05/phase-5a/766-evaluate-console.txt)).

  **Not replayed by this order.** The command reads the evaluation labels. EV §11 E3 refuses once anything exists at the report location, and EV §9 allows no later report under the same freeze manifest.
- **The recorded freeze check** (record 753):

  `java -jar <jar> check-freeze --freeze <abs manifest> --repo-root <repo>`

  Output: `FREEZE_VALID 2ccedbb5…`.

  **Not replayed by this order.** It hashes frozen run data under `target/`, which this order may not open.
- **The recorded gate at the freeze commit.** `sbt check` exited 0, and markTestRun passed for every project (record 753).

**Commands replayed**, label-free, from `/home/namkhanh/ScholarChain`. Order 769 replayed the first eight rows. Order 789 replayed every row again, on 2026-11-13 (UTC). Order 793 replayed every row once more, on 2026-11-13 (UTC), with the results shown.

Order 903 replayed every row again, on 2026-11-13 (UTC), with HEAD at the sanitized branch tip `07c494e` and the uncommitted order-876 changes in the working tree. Every result equals the one shown, except the `match-decision-v3-decided-at.md` row, where the file is now at D4. The rows that name `d672e2e` and `32b660f` resolve here because the original local history is kept; a reader with the sanitized branch alone uses the commit map of §13.1.

| Command | Observed result |
|---|---|
| `sha256sum docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.md docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json` | `3268d029…69f` and `4a876824…bf4`, equal to records 766 and 767 |
| `sha256sum modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json` | `2ccedbb5…2fad` |
| `git show d672e2e:modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json \| sha256sum` | `2ccedbb5…2fad` |
| `git cat-file -p d672e2e` | parent `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` |
| `sha256sum` of the six policy files | equal to the table at the top and to the report Provenance |
| `sha256sum prompts/adjudication/llm-adjudication-v1/prompt.md prompts/adjudication/llm-adjudication-v1/prompt-pin.json` | `d83c7721…` and `c40be5d3…`, equal to the Freeze |
| `python3 -I -B docs/agent-runs/phase-05/phase-5a/766-recompute_e1.py docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json` | exit 0, "ALL EQUAL". Byte-identical to [766-recompute-output.txt](agent-runs/phase-05/phase-5a/766-recompute-output.txt) |
| `ER_EVAL_SYNTHETIC_OUTPUT=<abs path of the published .md> python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -p test_synthetic_metrics_independent.py` | `comparisons 897; mismatches 0; rounding ties 0`. 13 errors, all in `RecomputationBites`, as record 766 states |
| `sha256sum prompts/schemas/llm-adjudication-request-v1.schema.json prompts/schemas/llm-adjudication-output-v1.schema.json` | `a0a1e61e…54a4` and `b6e6bf40…3d00`, equal to record 736 |
| `sha256sum modules/entity-resolution/policy/match-decision-v3-decided-at.md` | Orders 769 to 793: `8f32c6f8…31ae`, equal to record 787 (D2). Order 903: `dba7c280…0cbf`, equal to record 888 (D4) |
| `sha256sum modules/core/src/main/scala/scholarchain/domain/MatchDecisionV2.scala` | `78f57310…c849`, equal to record 776 and the freeze pin |
| `sha256sum` of `MatchScoringVariants.scala`, `MatchDecisionV3.scala`, `MatchScoringVariantsSpec.scala`, `MatchDecisionV3Spec.scala` under `modules/core/src` | `4724848d…73c4`, `fd76a831…457e`, `a4222b0c…924d`, `9c722ae8…29ec`, equal to record 782 |
| `sha256sum` of `Ablation.scala` and `Order783Spec.scala` under `modules/entity-resolution/src` | `807bdec6…83e5` and `e0a5701a…db8b`, equal to record 787 |
| `sha256sum tests/evaluation/test_l1_leakage_guard.py` | `47b98334…9b83`, equal to record 774 |
| `sha256sum` of `LocalDecisionExportRunner.scala` under `modules/hadoop/src/test` | `c285950a…7da4`, equal to record 781 |
| `sha256sum` of `DecisionExport.scala`, `DecisionExportSpec.scala` and `modules/hadoop/JOBS.md` | `c0f30872…56ca`, `d19e41b3…56bf`, `30b12434…1892`, equal to record 792 (order 786). Record 781 had `f0cfebb0…`, `336d1a97…`, `8af04475…` |
| `grep -c 'test(' modules/hadoop/src/test/scala/scholarchain/hadoop/DecisionExportSpec.scala` | `32`, equal to the test count in record 792 |
| `git diff --quiet HEAD -- docs/phase-05-evaluation-2ccedbb5 modules/entity-resolution/evaluation/freeze` | exit 0: the published report and the freeze manifest are unchanged |

Not replayed: the jars (`72ed5638…` is in a private inputs directory and `ad388139…` is build output), the exported files under `target/` (including `export-768-r2`), the raw L2 output under `target/`, the sbt gates, the mutation run and the L2 run itself. These orders may not open those paths or run sbt. The values come from records 748, 775, 781, 782, 787, 791 and 792.

### 13.1 Publication provenance: the sanitized local branch

Human order record 876 item 1 asked for a sanitized publication branch built from the same base, with the original local history kept privately. Nothing in this section states or implies that a push or a publication took place; this order records none.

- **What differs.** The publication candidate is the local branch `publication/phase5-sanitized`, tip `07c494e1ddca884ed3bda0e6e3519d1d912d2e53`. Its history differs from the original only in the venue-year sampling-policy file, `datasets/sampling-policy/openalex-venue-year-v1.json`. In that file the five held-out references, ten JSON string values, are replaced by keyed digests whose key is kept outside Git. The substitution is attested by `datasets/sampling-policy/openalex-venue-year-v1.redaction.json` ([record 896](agent-runs/phase-05/phase-5a/896-dataset-redaction-report.md); [record 901](agent-runs/phase-05/phase-5a/901-dataset-consumer-update-report.md); [sanitization README](agent-runs/phase-05/phase-5a/sanitization/README.md)). Every other tree entry, and every commit header and message, is byte-identical to the original. Commit IDs change only because of the substituted blob and the parents that follow from it (README).
- **Sanitized policy bytes.** SHA-256 `a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf`; the original was `1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8`, git blob `c19394440c72addb3c5e390d676bd9f7e2821534` (record 896; README).
- **Consumers.** The dataset validator and the capture gate accept the attested redaction as an INFO note, and any other policy-hash mismatch stays an error (record 901). These consumer changes are in the working tree under order 876, not in the branch history.
- **Original commit IDs.** The evidence cites original commit IDs, for example the freeze's C4 pin `32b660f` and the freeze commit `d672e2e`. They are reproducible from the sanitized branch alone with the tool and the commit map in [docs/agent-runs/phase-05/phase-5a/sanitization/](agent-runs/phase-05/phase-5a/sanitization/README.md). The tool puts the original blob ID back at the policy path, rebuilds each original commit object from the sanitized one, and compares the commit and tree IDs with the map (README, check 1).

  | Role | Original | Sanitized |
  |---|---|---|
  | C4, the freeze's `code.commit` | `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` | `2c7ae27700fe134c870d4f35d8459c1163e5b41c` |
  | C5, the freeze commit | `d672e2e45082cd3e7a8982d5b69b2bebf26c6369`, tree `4a797420…` | `0f2dfbbfab90c8e7048ed859608a3fbdbc4e5a57`, tree `1ac44202…` |
  | C7, the published held-out report | `6b192f91823380091b80ccedae7764df4816d1ce` | `1bd0fda74028b8b3b1973de66de5ccc4929ffab5` |
  | Original tip of `main` | `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` | `07c494e1ddca884ed3bda0e6e3519d1d912d2e53` |

  Source: [`commit-map.tsv`](agent-runs/phase-05/phase-5a/sanitization/commit-map.tsv), one row per rewritten commit.

**Commands replayed by orders 903 and 910**, from `/home/namkhanh/ScholarChain`, on 2026-11-13 (UTC). Order 910 replayed every row; the verify row uses the fixed base `234cc8ccafaa29a6a35791bcc91c0465b687d8df`:

| Command | Observed result |
|---|---|
| `python3 -I -B docs/agent-runs/phase-05/phase-5a/sanitization/history_substitution.py verify 234cc8ccafaa29a6a35791bcc91c0465b687d8df 07c494e datasets/sampling-policy/openalex-venue-year-v1.json c19394440c72addb3c5e390d676bd9f7e2821534 docs/agent-runs/phase-05/phase-5a/sanitization/commit-map.tsv` | `31 of 31 original commits reproduced from the sanitized branch: PASS`, exit 0 |
| `git show 0f2dfbb:modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json \| sha256sum` | `2ccedbb5…2fad`, the freeze manifest |
| `git cat-file -p 0f2dfbb` | tree `1ac44202…`, parent `2c7ae27700fe134c870d4f35d8459c1163e5b41c`, the sanitized C4 |
| `sha256sum datasets/sampling-policy/openalex-venue-year-v1.json datasets/sampling-policy/openalex-venue-year-v1.redaction.json` | `a2e0a470…6fcf` and `0a26917c…cb94`, equal to records 896 and 901 |

The base must be the fixed commit `234cc8c…`, which was `origin/main` when the branch was built, not the moving ref `origin/main`: once the sanitized branch is published, `origin/main` would resolve to the sanitized tip and the check would see no commits ([sanitization README](agent-runs/phase-05/phase-5a/sanitization/README.md), check 1). The verify command writes no ref, but it does write tree objects: `git mktree --missing` stores the rebuilt original trees in the local object store, and because those trees reference the absent original policy blob, `git fsck` may report a missing blob for them. The rebuilt commit objects are hashed without being written (tool source, [`history_substitution.py`](agent-runs/phase-05/phase-5a/sanitization/history_substitution.py)).

**Limitations** (README, "Limitations"):

1. The original policy bytes are pinned as `1c010d5c…` by forty records, the issued acquisition orders, the dataset manifest and the b1 and b2 batch records. On the sanitized branch a reader can verify the attestation, the sanitized hash and the reproduced original trees. The private input rebuilds the original bytes deterministically, but it is not the only route: the original bytes can also be reconstructed without the key, as the next paragraph states ([record 909](agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md), finding 2; README, limitation 1).
2. The L3 counts recorded at the freeze tree were taken over the original bytes. A rescan of the sanitized image differs in exactly the ten redacted values, so the recorded counts reproduce only on the private original commit or with the private input.
3. An intermediate commit checked out on its own runs the validator and policy-pin tests of its time, which compare the policy file with `1c010d5c…` and report a mismatch. The executed validator and capture script are byte-identical to the originals.
4. The C4 worktree, the private evaluation directory and the evaluator inputs stay local and unchanged. They reproduce the published result from the original bytes.

**Open item, not decided here: the redaction does not conceal pool-01 membership.** The keyed redaction removes the explicit plaintext list of the excluded pairs from the outgoing history, but it does not make their pool-01 membership unrecoverable ([record 909](agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md), finding 2; [record 907](agent-runs/phase-05/phase-5a/907-code-reviewer-876-report.md), C-1 and D-1):

- the ten values are already public on the base `234cc8c` (`origin/main`), in tracked files that do not label them as pool-01;
- the derivation rule, stated by the sanitized policy's `pairs_derived_from` and by tracked records, applied to the two tracked samples, re-derives the five pairs with no key;
- the published original SHA-256 `1c010d5c…`, pinned in acceptance records whose bytes must not change, and the published original blob ID `c1939444…` each confirm a reconstruction of the original file, after trying at most 5! = 120 pair orders.

Whether to publish on that basis is an open human decision, and record 909 names it as the decision that blocks publication. Records 896 and 901 first raised the item.

## 14. Evidence table

| Number or fact | Value | Source |
|---|---|---|
| Evaluated pairs | b2 176 (WORK 44, MENTION 132); 4e 24 (WORK 5, MENTION 19); 200 in total | report; record 766 |
| b2 WORK P, R, F1 | 25/25, 25/28, 94.34% | report b2 / WORK |
| b2 MENTION pair P, R, F1 | 8/8, 8/28, 44.44% | report b2 / MENTION |
| b2 MENTION cluster coverage, conflict | 83/132, 5/132 | report b2 / MENTION cluster |
| 4e WORK, MENTION, cluster | as in §7.2 | report 4e sections |
| Pooled WORK and MENTION | 29/29, 29/33; 23/23, 23/47 | report Pooled |
| Wilson bounds | as in §7.2 | report metric tables |
| UNCERTAIN bounds | as in §7.3 | report "Bounds, not headlines" |
| Path counts | as in §7.4 | report per-path tables |
| Stub-routed unresolved | 47 of 50 | record 766 |
| Stub-caused false negatives | 25 of 28 | record 766 |
| Stub band in whole J10 runs | b2 530 of 582; 4e 4 of 4 | record 766, from record 735 |
| False positives | 0 everywhere | record 766; report errors |
| R-G1 accepted with `id_conflict = Y` | b2 MENTION 14; others 0 | report; record 766 |
| `id_conflict = Y` rows in b2 MENTION | 103 of 132 | report cross-tab |
| Grid and sweep observations | as in §7.7 | report Threshold sensitivity |
| Eligible population | 2,020 (WORK 136, MENTION 1,884) | report Limits; EV §4.6 |
| Held-out exclusion | 317 pairs removed | record 552 |
| Development set | 13 WORK, 90 MENTION, 103 IDs; 10 intersections all 0 | record 747; Freeze |
| L3 counts | 0 / 0 / 0 / 43 / 887 | records 747, 753, 766; Freeze |
| Protected values checked | 916 | records 751, 753, 766 and 808, which state 716; corrected by record 815 |
| L1 | 16 tests OK; 842 files; 0 violations; 3 listed policy hits | record 748 |
| L2 | 72 tests OK | record 748 |
| `tests/evaluation` rerun | 131 OK | record 760 |
| B-1 | 17 members, 3 outside `TopKeys` | records 760, 761 |
| Conversion checks | (leftId, rightId) 176/176; provenance sources 176/176 and 24/24 | records 761, 765, 766 |
| Real J10 outcomes | b2 392/1,353/582/20; 4e 19/0/4/1 | record 735 |
| Researchers minted | b2 113; 4e 12 | records 735, 744 |
| Thresholds | `T_A` 38, `T_L` 9, `T_R` −9, `G_S` 10 | MS §6; Freeze |
| Feature catalog sizes | MENTION 22, WORK 18 | CF §3, §4 |
| Development target | 150 + 150 | EV §10 |
| Independent recomputation | 8 tables EQUAL; 897 comparisons, 0 mismatches | record 766; replayed in §13 |
| Hashes | as in the source table and §13 | replayed in §13 |
| Schema hashes | request `a0a1e61e…`, output `b6e6bf40…` | record 736; replayed in §13 |
| L3 residuals N-1 to N-5 | N-1, N-2 stand; N-5 closed by the `pool/` ignore rule; N-4 closed; N-3 addressed empirically (0 of 916) | record 751; count corrected by record 815; N-5 closed by record 882 |
| R-B11 export: records | b2 2,347 (1,192 + 1,155); 4e 24 (11 + 13) | record 781 |
| R-B11 export: outcomes | b2 392/1,353/582/20; 4e 19/0/4/1 (equal to record 735) | records 781, 785 |
| R-B11 export: kinds | b2 MENTION_MENTION 2,207, WORK_WORK 140; 4e 19, 5 | record 781 |
| R-B11 export: manifests | `fab602cf…7aa2`; `c9a33408…e3da` | record 781 |
| R-B11 export codes | 19 REFUSED (exit 2); 6 FAILED (exit 3) | records 781, 785 |
| `hadoop/test` at record 781 | 2,357 succeeded, 0 failed, 2 canceled | record 781 |
| Review of R-B11 | APPROVE; F1 to F4 LOW (fixed under order 786); F5 INFO (Phase 7) | records 785, 792 |
| F1 outcomes after a failed move | REFUSED `EXPORT_TARGET_EXISTS` if anything is at the target; else FAILED `EXPORT_PUBLISH_FAILED` | record 792 |
| F2 refusal code | `UNSAFE_RUN_PATH` (real-path overlap either way; any symbolic link in the existing prefixes) | record 792 |
| `DecisionExportSpec` tests | 32 (14 existing, 18 new); 2 branches untested with stated reasons | record 792; replayed count in §13 |
| `hadoop/test` at record 792 | 2,375 passed, 0 failed, 2 canceled | record 792 |
| Mutation run (F1, F2) | 4 of 32 tests fail | record 792 |
| R-B11 re-export `export-768-r2` | b2 2,347, 392/1,353/582/20; 4e 24, 19/0/4/1; manifests unchanged; `diff -r` byte-identical to `export-768` | record 792 |
| Order-786 file hashes | `c0f30872…56ca`, `d19e41b3…56bf`, JOBS.md `30b12434…1892` | record 792; replayed in §13 |
| R-B11 re-check (order 794) | APPROVE; F1 to F4, the step-9 correction, the seams and the mutation evidence verified; J10 and its outputs untouched | record 795 |
| R-B11 re-check findings | INFO N1 (untested-branch wording overstates coverage slightly); INFO N2 (symlinked host paths refused, fails closed); review 785 F5 open for Phase 7 | record 795 |
| Batch 3 review (core API, md3 codec, D2 spec, r8 part B) | APPROVE, all three parts | record 790 |
| Review finding F3-1 | LOW: any future r8 freeze must pin `Ablation.scala` and `MatchScoringVariants.scala` | record 790 |
| Frozen-variant check by the reviewer | Decide and Frozen agree over 17,300 cases; all 20 tier-1 to tier-3 rules reached | record 790 |
| L2 against the r8 jar `ad388139…6b13` | 132 tests OK, exit 0; 78 black-box CLI tests; L1 0 violations (3 policy + 18 tool-source allowed hits) | record 791 |
| r8 reader | 17 members accepted and verified; 14-member shape refused; 10 synthetic tests | record 775 |
| Frozen-variant invariant | 17,300 synthetic cases, both build variants | record 782 |
| `core/test`, `core212/test` | 2,681 passed each, 0 failed | record 782 |
| Ablations wired | 7 (all off; three single guards; (i), (ii), (iii)) | record 787; EV §6 |
| Synthetic change counts | WORK 1, 1, 0, 0, 0, 0, 2; MENTION 1, 0, 0, 1, 0, 0, 0 | record 787 |
| Ablation numbers on the 200 pairs | none exist | records 766, 775, 787 |
| `entityResolution/test` (r8) | 160 passed, 0 failed | record 787 |
| r8 jar; frozen jar | `ad388139…6b13`; `72ed5638…` re-hashed | record 787 |
| `match-decision-v3` spec | D4 `dba7c280…0cbf`, DRAFT, not adopted (D2 was `8f32c6f8…31ae`); 25 members; `decidedAt` 20 bytes; code review APPROVE on D3 and D4 | records 776, 787, 883, 886, 888, 890; spec; replayed in §13 |
| `decidedAt` decisions O-1 to O-4 | adopted: run-level time for Phase 5; a successor scoring label for any v3 adoption; the successor chronology check required; the published report scoped to v1; R-B10 Partial | record 876 item 3; spec §9; record 883 |
| A-1 test | 3 cases; L1 file 34 OK; `tests/evaluation` 132 OK | record 774 |
| *Derived* shares | 94.00% (47/50); 89.29% (25/28); 91.07% (530/582) | this document, from record 766 counts |
| Threat tests | `ThreatPoisonedRecordAdversarialSpec` 10, `ThreatFabricationAdversarialSpec` 15, all synthetic; pass in the owner's runs and inside `hadoop` (2,400) in the full checks of records 843 and 854; code review APPROVE (record 850 Part B) | records 833, 843, 850, 854 |
| Threat residuals | R1 to R4, pinned as current behaviour and accurate to the code; R2 is a pairwise MENTION ACCEPT; R1 to R3 documented limitations of the frozen run, follow-up `entity-resolution-engineer`; R4 routed to the Phase 6 graph producer and consumer owners | records 833, 850, 881; threat model §8 |
| `exact-identifier-v2` | DRAFT D6 `3c90056e…`, not accepted; 147 vectors (135 core, XC1 to XC12); code review APPROVE on D6, ready for human acceptance, first; OQ-EI-3 and OQ-EI-4 checks done | records 816, 878, 883, 886, 890 |
| `candidate-features-v3` | DRAFT D7 `a0479ed8…`, not accepted; 62 vectors (IX1 to IX19 included); catalogs 29 MENTION, 37 WORK; code review APPROVE on D7, ready for human acceptance after `exact-identifier-v2`; inherits PC-11 unconfirmed; disclosure G3 | records 816, 886, 888, 890 |
| Unwired DRAFT core code | Order 805: EI-v2 normalizers, K1 rule and router, 15 + 14 synthetic tests; CF3 with PC-46, 22 + 27 synthetic tests; owner's run 2,759 per variant; consult CONSULT-APPROVE; code review APPROVE. Order 876: brought to EI D6 and CF3 D6 and D7, with `IdentifierBindingV3Draft` and `CandidateFeaturesV3DraftIdentifierSpec` (26 tests at record 891); owner's run 2,799 per variant; consult CONSULT-APPROVE; code review REQUEST_CHANGES, then APPROVE on refusal-only fixes (5 new tests) | records 832, 844, 846, 850, 891, 893, 895, 898, 899 |
| Final full `sbt check` (order 876) | exit 0; `core` and `core212` 2,808 each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160, `sparkAnalytics` 181; covers the final order-876 core code; not the Python dataset suites | record 900 |
| Final full `sbt check` (order 805) | exit 0; `core` and `core212` 2,759 each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160, `sparkAnalytics` 181; covers the order-838 code | record 854 |
| Earlier full `sbt check` | exit 0; `core` and `core212` 2,724 each; does not cover the order-838 code | record 843 |
| OQ-EI-1, OQ-EI-2, OQ-EI-5 | decided and applied: preprint link rule with abstention; Zenodo routed, duplicate `doi` removed; annex folded into CF3 | record 876 item 4; records 883, 886 |
| PC-11 | no recorded human confirmation | records 883, 890 |
| Sanitized publication candidate | local branch tip `07c494e`; differs only in the venue-year sampling-policy file (five held-out references replaced by keyed digests, attested); 31 of 31 original commits reproduced; no push recorded | records 896, 901; sanitization README; replayed in §13.1 |
| `pool/` ignore rule | `/docs/agent-runs/phase-05/phase-5a/pool/` in `.gitignore` | record 882; replayed in §9 |
| Absent fields | as in §1.1 | record 827; datasets schema document §3 |
