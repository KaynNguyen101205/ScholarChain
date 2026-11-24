# Record 564: Phase 5 requirement inventory (order 560, read-only), stored by the orchestrator

Requirements: record 558. The agent was read-only and wrote nothing.

**Access disclosure (agent):** before the order file existed, it ran two `find` listings of file names only. The second walked `modules/hadoop` and `modules/spark` including `target/`; it stopped both. Nothing under the gold directory, `pool/`, any ZIP or any CSV was read or listed. After that it used `git grep` / `git ls-files` only.

## Status per requirement

D = DONE, P = PARTIAL, M = MISSING, H = HUMAN-GATED.

| Req | Status | Key evidence | Gap owner |
|---|---|---|---|
| R-B1 exact IDs | P | `ExactIdentifiers.scala:103-108` indexes DOI, OpenAlex work, ORCID and OpenAlex author. There is no arXiv, S2 or repository-URL namespace (`SourceAssertions.scala:54-65`); `arxivId` is stored only. | domain / ER / dataset |
| R-B2 normalization | P (mostly done for the features in use) | `TextNormalization.scala`, `BlockingText.scala` NFD and NameParts. DBLP title markup is flattened; Crossref titles are not decoded. | domain / hadoop |
| R-B3 features | P | `candidate-features-v1` (22 MENTION, 18 WORK features); v2 adds affiliation and venue. Citation neighborhood and source reliability are absent. The b2 evaluation base run uses **v1**. | ER |
| R-B4 versioned scoring and thresholds | **M** | Only config fields (`ConfigFields.scala:445-489`), with no values and no consumer. RR: "Not a scoring policy". | ER label → human → domain |
| R-B5 conflict detection | P | J04 conflicts; `exactId.conflicts*`, `orcidDisjoint`, `doiDisjoint` features; RR C-4/C-5. No pair-level CONFLICT rule. | ER / domain |
| R-B6 bounded LLM, strict JSON | **M** (policy text only) | RR E2-c always-abstain stub (text); X-14; `MatchPath.LlmAdjudicated`. `prompts/schemas` and `modules/rag` are empty. | ER / rag / domain |
| R-B7 adjudication cache | **M** | Only a nullable md2 `adjudicationRef`. | ER / domain or rag |
| R-B8 four outputs, review queue | P | `MatchOutcome` (4 values), md2 codec, `review-queue-item-v1` (resolution kinds only). No J10 producer; decisions exist only in test fixtures. | ER / hadoop |
| R-B9 evidence hierarchy | P | 4 `MatchPath` values; J10 counters in text. No ordering logic. | ER |
| R-B10 per-decision fields | P | md2 has 24 members. **No timestamp in md2** (md1 had `decidedAt`); confidence is only a nullable `score`. | ER + domain |
| R-B11 storage path and config | P | J10 layout differs from the README `match-decisions/policy=/run_id=`; thresholds have no values. | hadoop / ER |
| R-E1 ≥200 reviewed | H | 24 reviewed plus 176 under human review (records 550, 552). | human |
| R-E2 metrics per entity type | P (outside the repo) | `/home/namkhanh/phase5/evaluator.py` (WORK/MENTION; P/R/F1/coverage/unresolved/conflict; 3×4 confusion). Researcher-level evaluation is absent. | ER |
| R-E3 per match path | P (outside the repo) | The evaluator's labels differ from the core `MatchPath` wire tokens. | ER |
| R-E4 error analysis | **M** | — | ER |
| R-E5 threshold sensitivity | **M** | No scores exist. | ER (after R-B4) |
| R-E6 report | **M** | — | documentation-engineer |
| R-G1 conflicts never merge silently | P | Resolution side DONE (C-2/C-4/C-5); pair side waits for the scoring label. | ER |
| R-G2 LLM can abstain | P (text) | E2-c stub, X-14 code; no stub implementation. | ER / domain |
| R-G3 traceable examples | P | Package manifest and digests (550); provenance check (554); the evaluator input has only `candidate_id`. | ER |
| R-G4 gold human-reviewed | H | 550, 552, 556 | human |
| R-G5 P and R separate | P (outside the repo) | The evaluator reports them separately. | ER |
| R-G6 no label leakage | P (process only) | Records 552 and 556; no code or test guard. | test-engineer (and optionally a factory deny rule, which needs human ratification) |
| R-X1 schema validation of model output | **M** | — | rag / ER |
| R-X2 deterministic work in code | D | DOI and identifier normalization in core. | — |
| R-X3 poisoned or fabricated IDs | P | Fail-closed gates; no LLM-ID validator yet. | ER / test-engineer |
| R-X4–X6 deliverables, final report §8 | **M** | — | documentation-engineer |
| R-X7 integrity | P | Process controls; the policy is versioned. | — |

## (a)–(f) findings

- **(a)** No scoring policy, feature combination or threshold values exist. J10 requires an accepted scoring label first (`JOBS.md:1690, 2045`).
- **(b)** Outcomes are produced only by hand-built synthetic fixtures. J10's `DecisionPipeline` is "planned"; no J10 accepted set exists.
- **(c)** LLM: policy text only (E2-c, X-14, `adjudicationRef`, the provenance model and prompt versions).
- **(d)** `review-queue-item-v1` covers resolution contradictions only; there is no pair-level queue. Evaluation traceability is partial.
- **(e)** The evaluator lives outside the repository and uses synthetic fixtures only. Sensitivity, error analysis, report generation and the decision-run adapter are missing.
- **(f)** J11 runs through `LocalResolutionRunner` on the test classpath. J10 has no runner. Downstream checks are `ResolutionGate.openResolution`, the Spark `ResolutionReader` and `tests/contracts` `ResolutionReferenceBindingSpec`.

## Gaps by dependency (agent)

1. Propagate the RR acceptance and commit A17 (in progress: orders 559/561).
2. Scoring-policy decision (human), then the scoring label (ER). Calibration supply is 0 labeled real pairs.
3. Core scoring function in both variants (domain), after an ER consult.
4. J10 `DecisionPipeline`, its accepted scoring set and `LocalDecisionRunner` (hadoop); map to the README layout.
5. Offline LLM adjudication: routing and stub (ER), JSON schema and validator (rag), cache key and `adjudicationRef` (ER/domain). The live call stays separately authorized.
6. Pair-level review queue for UNRESOLVED and CONFLICT pairs (ER, then domain).
7. Evaluation tooling in the repository (ER): evaluator, path-label alignment, md2-run adapter with traceability, FP/FN extractor, threshold sweep, researcher-level evaluation, report generator, freeze manifest.
8. Leakage guard test (test-engineer).
9. Human gate: the 176 labels, then the frozen evaluation.
10. Documentation: Phase 5 report, D07, final report §8.

Harness note: the agent's output matched an instruction-shaped pattern because it mentions a possible deny rule in the Claude settings file. That item is only a suggestion; any such change is a constitutional change requiring human ratification, and none is made.
