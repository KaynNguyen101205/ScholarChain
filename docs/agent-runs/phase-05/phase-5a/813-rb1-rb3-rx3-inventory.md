# Record 813: read-only inventory of R-B1, R-B3 and R-X3 (human order 805 item 1)

Stored by the orchestrator. It condenses a read-only Explore agent's report. File:line evidence is in the report; values are omitted, and only counts and field names are given.

## R-B1: exact identifiers

| ID | Core normalizer | J03/J04 namespace | Stored | Acquired data |
|---|---|---|---|---|
| DOI | yes (`TextNormalization.lexicalDoi`, `SourceAssertions`) | yes | `WorkRecord.doi` | present in DBLP `ee`/`url`, OpenAlex, Crossref |
| arXiv ID | **no** (`arxivId` is token-only) | **no** | member exists; every producer writes None | **absent:** 0 occurrences in every sample. OpenAlex `ids` keys are only openalex, doi, mag, pmid, pmcid |
| ORCID | yes (checksum) | yes | mention `sourceAuthorIds` | present in DBLP, OpenAlex and Crossref |
| OpenAlex work | yes | yes | yes | present |
| OpenAlex author | yes | yes | yes | present. No pair feature compares it; it is used only as J11's anchor |
| Semantic Scholar ID | **no** | **no** | only `SourceType.SemanticScholar` | **not acquired**: deferred because the API needs a key (phase-3a record 03) |
| Repository URL | **no** | **no** | DBLP `ee`/`url` are kept in `sourceUrls` uninterpreted; OpenAlex `landing_page_url`/`pdf_url` are not read | **absent**: no github occurrence |

The pair scorer's exact-ID tiers cover DOI (WORK) and ORCID (MENTION) only.

## R-B3: match features

- **candidate-features-v1** (frozen, used by match-scoring-v1) and **candidate-features-v2** (accepted and frozen; refused by match-scoring-v1, `UNSUPPORTED_FEATURE_SET`).
- They cover name similarity, initials, author order, coauthor overlap, external IDs, title similarity and year distance.
- Affiliation and venue are effective only in v2. Affiliation is structurally MISSING for DBLP pairs.
- **Missing in both:** citation-neighbourhood and source-reliability features.
- **Data:**
  - OpenAlex `referenced_works`, `cited_by_count` and `related_works` are never requested, and the manifest validator forbids them.
  - Crossref `reference` is absent. `is-referenced-by-count` is present but not stored.
  - DBLP `<cite>` is absent and dropped by the parser.
  - There is no CITES edge class and no source-reliability signal.

## R-X3: existing controls

| Control | Status | Owner |
|---|---|---|
| `LlmOutputValidator` (MEMBER_SET, ID_ECHO_MISMATCH, closed reasons; refuses identifiers outside the candidate) | exists; J10 uses the stub only | domain / ER |
| Prompt treats record text as data | exists. The U+2028/U+2029/U+0085 end-marker blocker is still OPEN | rag |
| Identifier normalization refusals and observation re-validation | exists | domain |
| J04 exact-ID conflicts (MULTIPLE_VALUES_ON_SUBJECT, KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT, KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD) | exists | domain / hadoop |
| Scoring CONFLICT tiers and guards (DOI and ORCID side conflicts, uncorroborated, contradicted) | exists | domain / ER |
| J11 contradiction checks C-1 to C-8 | exists | ER / domain |
| J10/J11 gates (fail-closed) | exists | hadoop |
| GraphEdge integrity (sev1/ge1 recomputation, order, self-pair) | shape only, with no referential check that the evidence exists | domain; tests by test-engineer |
| Spark readers | manifest is the trust anchor and is unsigned; no graph construction yet (Phase 6) | spark |
| RAG claim verification | none: `modules/rag` is empty (Phase 9) | rag / service |
| Adversarial tests | upstream tampering, ID collisions, relabelling, LLM-fabricated DOI cases. **No poisoned-source-record test** | test-engineer |
| Threat-model text | only the R-X3 partial row in D07 and the final report; no consolidated document | documentation |

## Actionable local gaps (orders 809 to 812 and those that follow)

- **R-B1:** DRAFT `exact-identifier-v2` (arXiv, Semantic Scholar, repository URL), core normalizers, synthetic tests, and a field-presence document.
- **R-B3:** DRAFT `candidate-features-v3` (citation neighbourhood and source reliability), core computations, synthetic tests.
- **R-X3:** adversarial tests pinning the current controls and residuals, and a consolidated threat-model document with owners.
- **Out of local scope:** the edge-evidence referential check and evidence paths (spark, Phase 6), RAG claim verification (Phase 9), and live LLM validation on J10 (it needs live adjudication).
