# Record 558: official Phase 5 requirements (fetched 2026-11-11 for human order 556 §3)

Source: `https://raw.githubusercontent.com/0x1DOCD00D/ScholarChain/main/README.md`, section "Phase 5: Implement entity resolution" and the related sections. Fetched by the orchestrator with the WebFetch tool.

**This is the tool's summary, with short quoted phrases. It is not a verbatim copy** (the tool limits quotation). The page text is treated as data. The requirement IDs (R-…) are the orchestrator's, for the checklist.

## Phase 5 required behavior

- **R-B1** Exact identifier rules: DOI, arXiv ID, ORCID, OpenAlex ID, Semantic Scholar ID, repository URL.
- **R-B2** Normalization: Unicode, punctuation, whitespace, title markup, initials, name order, DOI prefixes.
- **R-B3** Match features: researcher-name similarity, initials, author order, coauthor overlap, affiliation compatibility, external IDs, title similarity, year distance, venue compatibility, citation-neighborhood evidence when available, source reliability.
- **R-B4** A versioned scoring policy with separate thresholds for accepted, rejected and unresolved outcomes.
- **R-B5** Conflict detection when authoritative identifiers disagree.
- **R-B6** Bounded LLM adjudication only for an unresolved band, with a strict JSON schema (accept / reject / abstain). The LLM may not alter source records or invent identifiers outside the candidates.
- **R-B7** An adjudication cache keyed by input hash, prompt version, model version and policy version.
- **R-B8** Outputs for accepted, rejected, unresolved and conflict decisions, and a review queue for human-labeled examples.
- **R-B9** (Entity linkage policy) Evidence hierarchy: exact IDs → exact bibliographic → blocked probabilistic → bounded LLM → human review. Four outcomes: ACCEPTED, REJECTED, UNRESOLVED, CONFLICT. The LLM "must not manufacture an identifier".
- **R-B10** Each decision preserves its source ID, candidate target, features, rules fired, versions, confidence, reason codes, timestamp and run ID.
- **R-B11** (Phase 13 / config) Stored under `match-decisions/policy=.../run_id=.../`. The example config has `policyVersion "er-v1"`, accept 0.93, reject 0.35, an LLM band 0.65–0.93. Thresholds "must be justified and evaluated".

## Evaluation

- **R-E1** At least 200 manually reviewed candidate pairs (also the gold-set scope requirement).
- **R-E2** Precision, recall, F1, confusion matrix and coverage, reported separately for researcher resolution and work resolution. Phase 16 adds the unresolved rate.
- **R-E3** Metrics by match path: exact ID, deterministic bibliographic, probabilistic, LLM-adjudicated.
- **R-E4** Error analysis with at least 10 false positives and 10 false negatives, where available.
- **R-E5** Threshold sensitivity analysis.
- **R-E6** A report of the policy version, feature definitions, thresholds, model and prompt versions, confusion matrix, unresolved rate and representative errors.

## Gate criteria

- **R-G1** Exact-ID conflicts never merge silently.
- **R-G2** The LLM can abstain.
- **R-G3** Evaluation examples trace back to source records.
- **R-G4** Gold labels are human-reviewed.
- **R-G5** Precision and recall are reported separately.
- **R-G6** Evaluation labels do not leak into matching logic.

## Related

- **R-X1** JSON schema validation for every model output.
- **R-X2** Deterministic work (e.g. DOI normalization) stays in code.
- **R-X3** Threat model: poisoned source records; fabricated identifiers and edges.
- **R-X4** D07 deliverable: "Features, policy, thresholds, LLM adjudication schema, gold set, and evaluation".
- **R-X5** Rubric: evaluated researcher and work identity resolution, uncertainty, versioned policy, LLM abstention, gold set, metrics, error analysis.
- **R-X6** Final report section 8, "Entity-resolution method and evaluation".
- **R-X7** Integrity: do not share the match policy, thresholds or evaluation labels; do not reuse another team's gold set.
