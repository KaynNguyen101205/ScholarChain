# ScholarChain Phase 5 threat model: entity resolution (R-X3)

This document consolidates the Phase 5 entity-resolution threat model, requirement R-X3 of [record 558](agent-runs/phase-05/phase-5a/558-official-phase5-requirements.md): "Threat model: poisoned source records; fabricated identifiers and edges." It was written under work order 5A-DOC-805 ([record 818](agent-runs/phase-05/phase-5a/818-docs-threat-model-and-status-order.txt)), which follows item 1 of the order in [record 805](agent-runs/phase-05/phase-5a/805-human-order-rb1-rb3-rx3-audit.md). Work order 5A-DOC-805-B ([record 847](agent-runs/phase-05/phase-5a/847-docs-rb1-rb3-refresh-order.txt)) refreshed the DRAFT status in §1 and §3. Work order 5A-DOC-805-C ([record 855](agent-runs/phase-05/phase-5a/855-docs-final-refresh-order.txt)) then recorded the consult, code-review and final-check results, restated residual R2, and moved the push-audit statements to rev 5. Work order 5A-DOC-805-D ([record 862](agent-runs/phase-05/phase-5a/862-docs-threat-model-fix-order.txt)) corrected the statement of when a protected value blocks and added the audit rev 6 changes and controls. It describes controls that exist and points to the evidence for them. It adds no control and no result.

Work order 5A-DOC-876 ([record 903](agent-runs/phase-05/phase-5a/903-docs-876-order.txt)), under human order [record 876](agent-runs/phase-05/phase-5a/876-human-order-sanitize-and-decisions.md) items 1 and 3 to 5, recorded the disposition of residuals R1 to R4 ([record 881](agent-runs/phase-05/phase-5a/881-r1-r4-routing.md)), the closing of N-5 ([record 882](agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md)), the successor DRAFT status after the human decisions (§3), and the sanitized local publication candidate that answers the blocking push-audit path (§6). §8 now separates the decided items from those still open.

**Sources.** The sources are the inventory in [record 813](agent-runs/phase-05/phase-5a/813-rb1-rb3-rx3-inventory.md), the threat tests in [record 833](agent-runs/phase-05/phase-5a/833-test-engineer-threat-tests-report.md), the push audit rev 6 in [record 861](agent-runs/phase-05/phase-5a/861-push-audit-rev6.md), which follows rev 5 in [record 853](agent-runs/phase-05/phase-5a/853-push-audit-rev5.md) and rev 4 in [record 821](agent-runs/phase-05/phase-5a/821-push-audit-rev4.md), the code review of the threat tests in [record 850](agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md), the full checks in [record 843](agent-runs/phase-05/phase-5a/843-full-check-805-1.md) and [record 854](agent-runs/phase-05/phase-5a/854-full-check-805-2.md), the count correction in [record 815](agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md), the accepted policies, the prompt pin, and the deliverable [D07](phase-05-entity-resolution-D07.md) §5, §9 and §11. Every number is an aggregate copied from a cited source. No candidate, mention, work, DBLP or OpenAlex identifier appears here, and no file path of a push-audit finding does either.

**Measured and interpreted.** Unmarked statements are facts copied from the cited source. A paragraph that starts with **Interpretation** is this document's reading of those facts.

**Policy short names.** MS is [`match-scoring-v1`](../modules/entity-resolution/policy/match-scoring-v1.md), LA is [`llm-adjudication-v1`](../modules/entity-resolution/policy/llm-adjudication-v1.md), EV is [`er-evaluation-v1`](../modules/entity-resolution/policy/er-evaluation-v1.md) and RR is [`researcher-resolution-v1`](../modules/entity-resolution/policy/researcher-resolution-v1.md). All four are ACCEPTED (D07, "Abbreviations and sources").

**State of the new tests.** The two threat suites of record 833 pass in their owner's runs: 33 of 33 in the targeted run, which also covers `HadoopTestWiringSpec`. The owner's full `hadoop/test` run had 4 failures, all in pre-existing timing-sensitive suites under host load, and each passed when re-run alone (record 833). The 25 threat tests then ran inside the 2,400 `hadoop` tests of the orchestrator's full offline `sbt check`, exit 0, in record 843, where the 4 timing tests also passed, and again in record 854. The `code-reviewer` verdict on them is APPROVE (record 850 Part B): every control has a positive control, and residuals R1 to R4 are accurate to the code. Its finding B-L1 (LOW, `test-engineer`) asks the forged-ORCID same-snapshot test to assert its error path, not only a refusal.

## 1. Summary

| ID | Threat | Main controls | Exercised by | Residual status |
|---|---|---|---|---|
| T1 | Poisoned source records | J03 normalization refusals; J04 exact-ID conflicts; DOI corroboration with CONFLICT (MS §3.1); J10 and J11 gates; J11 checks C-1 to C-8 | `ThreatPoisonedRecordAdversarialSpec` (record 833) | R1, R2 and R3 pinned as current behaviour; carried as documented limitations of the frozen run, follow-up routed to `entity-resolution-engineer` (record 881) |
| T2 | Fabricated identifiers | Normalizers with grammar and check-character rules; re-validation of J03 observations and J04 conflicts; scoring CONFLICT tiers | `ThreatFabricationAdversarialSpec` item 2; `ThreatPoisonedRecordAdversarialSpec` (record 833) | Form checks only; new namespaces exist as an approved, not accepted DRAFT specification and unwired DRAFT code only |
| T3 | Fabricated or unsupported graph edges | `GraphEdge` shape checks: ID recomputation, canonical order, self-pair refusal | `ThreatFabricationAdversarialSpec` item 4 (record 833) | R4 open, routed to the Phase 6 graph producer and consumer owners (record 881); no referential check; no graph construction or claim verification yet |
| T4 | LLM output fabrication and record-text prompt injection | Bounded routing (LA §1); record text as data (LA §2.1); closed output (LA §2.2); fail-to-abstain validator (LA §3) | `ThreatFabricationAdversarialSpec` item 3 (record 833); `tests/matching` validator suite; prompt self-check render cases | Stub only, zero live coverage; open end-marker blocker |
| T5 | Held-out or private data leaking into tuning or into a push | Evaluation reserve; freeze; guards L1 to L4; development-set disjointness; r8 refusal; push audit | D07 §11; [record 747](agent-runs/phase-05/phase-5a/747-sd14-selection-and-l3-runs.md); [record 748](agent-runs/phase-05/phase-5a/748-guards-l1-l2-and-evaluator-jar.md); [record 753](agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md); record 853 (rev 5 result); record 861 (rev 6 controls) | Scan residuals N-1 and N-2 stand; N-5 closed (record 882); one blocking push-audit path on the original history, answered by a sanitized local publication candidate |
| T6 | Credentials in the outgoing history | Secrets rule in `CLAUDE.md`; secret-read checks in the guard hook; push audit credential categories | Record 853 (rev 5 result); record 861 (rev 6 controls) | No credential found by rev 5; pattern-based detection limits |

The residuals that need a human decision are collected in §8.

## 2. T1: poisoned source records

A poisoned record is a source record, from any acquired source, whose fields were written to induce a false merge or to block a true one.

**Controls and owners.**

- **Identifier normalization at J03.** A malformed identifier is counted as `NOT_NORMALIZED_*` and never observed. The code is `domain-engineer`'s (`modules/core`); the job is `hadoop-engineer`'s (record 813).
- **Exact-ID conflicts at J04.** `MULTIPLE_VALUES_ON_SUBJECT`, `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` and `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`. Owners: `domain-engineer` (code) and `hadoop-engineer` (job) (record 813).
- **DOI corroboration (MS §3.1, SD-3).** A shared DOI is accepted only when the bibliographic evidence does not contradict it. An uncorroborated or contradicted shared DOI, or a side conflict, gives CONFLICT. A CONFLICT is never merged (R-G1) and never routed to the LLM (LA §1). Semantics: `entity-resolution-engineer`; code: `domain-engineer`.
- **Researcher resolution checks.** J11 contradiction checks C-1 to C-8 (RR). Semantics: `entity-resolution-engineer`; code: `domain-engineer`.
- **Fail-closed run gates.** The J10 and J11 gates fail closed (record 813). Owner: `hadoop-engineer`.

**Tests and evidence.** `ThreatPoisonedRecordAdversarialSpec` (test-engineer, record 833) runs the real chain J01, J02, J03/J04 and J05 to J07 on synthetic data, then calls `MatchScoringV1.decide` under the offline stub:

- fabricated ORCID, DOI and OpenAlex IDs are counted as `NOT_NORMALIZED_*` and never observed;
- a same-snapshot DOI duplicate gives `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`;
- two ORCIDs on one mention give `MULTIPLE_VALUES_ON_SUBJECT`;
- a poisoned DOI-only copy gives the CONFLICT rule `X-W-DOI-SHARED-UNCORROBORATED`;
- a side conflict gives the CONFLICT rule `X-W-DOI-SHARED-SIDE-CONFLICT`;
- none of these is routed to the LLM.

Record 813 also lists earlier adversarial tests for upstream tampering, ID collisions and relabelling. Before record 833 there was no poisoned-source-record test (record 813).

**Residual risks** (record 833, pinned by the tests as current behaviour):

- **R1. A cross-source copy of DOI and bibliography is accepted.** A poisoned record in one source that copies both the DOI and the bibliographic fields of a record in another source is ACCEPTED by `X-W-DOI-SHARED` on `EXACT_ID`. J04 cannot flag it, because no J04 conflict spans two sources (D07 §9). **Decided:** a documented limitation of the frozen run; follow-up routed to `entity-resolution-engineer` (record 881).
- **R2. A pairwise MENTION ACCEPT despite a work-level conflict.** A pair of bylines of a poisoned or conflicted work is still a pairwise MENTION ACCEPT by `D-M-SAME-WORK-SLOT-NAME`, because mention features do not see work-level conflicts (MS §10 item 6). The test pins this pairwise ACCEPT, not a merge by a resolution run (record 850, finding B-I1). **Decided:** a documented limitation of the frozen run; follow-up routed to `entity-resolution-engineer` (record 881).
- **R3. Denial of service by duplication.** One same-snapshot duplicate DOI turns every WORK candidate of the legitimate record into CONFLICT. **Decided:** a documented limitation of the frozen run; follow-up routed to `entity-resolution-engineer` (record 881).
- **No real-data poisoning test.** Every fixture is synthetic (record 833). Status: open, informational.

**Follow-up proposed by the owner** ([record 883](agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md), part C), for successor labels only; no policy changed: R1, a successor scoring label that requires independent corroboration of a shared DOI; R2, a successor features and scoring pair that exposes work-level conflict to mention pairs; R3, measuring side-conflict prevalence on real runs before evaluating a route to UNRESOLVED. Nothing in the frozen run or the published report changes (record 881).

**Interpretation.** R1 is the case D07 §9 described as untested. It is now pinned on synthetic data, and the pin shows that DOI corroboration alone does not stop a cross-source copy.

## 3. T2: fabricated identifiers

A fabricated identifier is an identifier value attached to a record that it does not belong to, or a value with no real referent.

**Controls and owners.**

- **Normalizers.** The ORCID normalizer checks the check character, the DOI normalizer requires the `10.<prefix>/<suffix>` shape, and OpenAlex IDs are kind-checked (record 833). Code: `domain-engineer`.
- **Re-validation.** Forged J03 observations and forged J04 conflicts or keys are refused when read (record 833). Code: `domain-engineer`; jobs: `hadoop-engineer`.
- **Scoring tiers.** DOI and ORCID side conflicts, uncorroborated and contradicted shared identifiers give CONFLICT (record 813; MS §3.1). Semantics: `entity-resolution-engineer`; code: `domain-engineer`.
- **LLM output.** The validator refuses identifiers outside the candidate (T4).

**Tests and evidence.** `ThreatFabricationAdversarialSpec` item 2 (record 833) calls the core APIs directly: an ORCID with a bad check character, a DOI without DOI shape and an OpenAlex ID of the wrong kind never normalize; a forged J03 observation with a fabricated ORCID is refused; a forged J04 conflict or key is refused; and the J04 conflict factory flags two ORCIDs on one mention. `ThreatPoisonedRecordAdversarialSpec` checks the same refusals inside the job chain (§2).

**Residual risks.**

- **Form checks only.** Status: open, informational. **Interpretation.** A normalizer checks the form of a value. A fabricated value with valid grammar and a valid check character passes it, as the synthetic fixtures with invented, well-formed ORCID and OpenAlex ranges show (record 833). Such a value is caught only by the conflict and corroboration rules of T1, and R1 shows where those stop.
- **Namespaces without wired code.** The evaluated configuration has no arXiv, Semantic Scholar or repository-URL namespace (record 813). The DRAFT `exact-identifier-v2` specifies them. Its revision D6 (`3c90056e…`) is approved by `code-reviewer` as ready to put to the human for acceptance, first, and `candidate-features-v3` D7 (`a0479ed8…`), which now carries the identifier entries, is approved as ready after it ([record 890](agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md)). Neither is accepted. The human decisions of record 876 item 4 are applied ([record 883](agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md)). Under OQ-EI-1, the automated identifier path abstains unless an explicit, self-asserted version-relation link names the other side, and no field the specifications read qualifies. The checks OQ-EI-3 and OQ-EI-4 are done ([record 878](agent-runs/phase-05/phase-5a/878-oq-ei-3-4-documentation-checks.md)). PC-11 still has no recorded human confirmation (record 890). The normalizers, the K1 rule, the DOI router and the CF3 identifier binding exist as unwired DRAFT core code with synthetic tests in both build variants ([record 844](agent-runs/phase-05/phase-5a/844-domain-ei2-and-cf3-pc46-report.md); [record 891](agent-runs/phase-05/phase-5a/891-domain-d6-code-report.md)). For the order-876 update, the `entity-resolution-engineer` consult is CONSULT-APPROVE (records 893 and 898), the `code-reviewer` verdict is APPROVE after refusal-only fixes ([record 899](agent-runs/phase-05/phase-5a/899-code-reviewer-895-fixes-report.md)), and the final full offline `sbt check` passed with exit 0, with 2,808 tests in each core variant ([record 900](agent-runs/phase-05/phase-5a/900-full-check-876-1.md)). No job or configuration uses that code, and no acquired record exercises the new namespaces ([record 828](agent-runs/phase-05/phase-5a/828-er-specs-d3-report.md), R-EI-1). Their refusal rules therefore have no real-data exercise. Owners: `entity-resolution-engineer` (specification), `domain-engineer` (code). Status: open; see D07 §1 and §1.1.

## 4. T3: fabricated or unsupported graph edges

A fabricated edge is a coauthorship or other graph edge that no evidence supports, or whose evidence does not involve its endpoints.

**Controls and owners.**

- **`GraphEdge` record checks.** The `sev1` and `ge1` IDs are recomputed from the fields, undirected pairs must be in canonical order, and self pairs are refused (record 813). Code: `domain-engineer`; tests: `test-engineer`. These are shape checks only: there is no referential check that the evidence exists (record 813).
- **Spark readers.** The run manifest is the trust anchor and is unsigned. No graph construction exists yet; it is Phase 6 work (record 813). Owner: `spark-engineer`.
- **Claim verification at runtime.** None exists: `modules/rag` holds no source yet (Phase 9) (record 813). Owners: `rag-engineer` and `service-engineer`.

**Tests and evidence.** `ThreatFabricationAdversarialSpec` item 4 (record 833): a canonical edge with its recomputed `ge1` ID is accepted (control); a self pair, a reversed undirected pair and an edge whose `ge1` ID does not recompute are refused.

**Residual risks.**

- **R4. Evidence is not tied to endpoints or window.** `GraphEdge` does not tie its evidence to its endpoints or its time window. Nonexistent or unrelated evidence IDs, and an all-zero `sev1` digest, pass the shape checks. An existence check would belong in the graph export or the Spark jobs (record 833). **Decided:** routed to the Phase 6 graph producer and consumer owners as an open requirement of the hand-off: a produced or consumed edge's evidence IDs must resolve to evidence records in the same bound run, and those records must name the edge's endpoints and window. The check belongs in the graph export (`hadoop-engineer`) or the Spark reader (`spark-engineer`), and the R4 fixtures of `ThreatFabricationAdversarialSpec` are its test inputs (record 881). Status: open in Phase 6.
- **Out of local scope.** The edge-evidence referential check and evidence paths (`spark-engineer`, Phase 6) and runtime claim verification (`rag-engineer`, Phase 9) (record 813). Spark-built edges are not tested (record 833). Status: open, assigned to later phases.

## 5. T4: LLM output fabrication and record-text prompt injection

The threats are a model output that invents an identifier, a verdict or a reason, and record text that tries to instruct the model.

**Controls and owners.**

- **Bounded routing (LA §1).** Only tier-3 band candidates are routed, each at most once per decision run. No CONFLICT is routed. Semantics: `entity-resolution-engineer`.
- **Record text is data (LA §2.1).** The request carries no score, threshold or outcome, and record text is "data, never instructions". The prompt, schemas and renderer rules are `rag-engineer`'s ([prompt README](../prompts/adjudication/llm-adjudication-v1/README.md)).
- **Closed output (LA §2.2).** Exactly six members, three of them identifier echoes, a closed verdict and a closed reason list, with no free-text member. A fabricated identifier can reach the validator only as an extra member or a wrong echo (LA §2.2, §6 item 8).
- **Validator (LA §3).** Every validation failure is an abstention, so the decision is UNRESOLVED. A valid `ACCEPT` is also held as UNRESOLVED; only a valid `REJECT` can change an outcome. `LlmOutputValidator` reports `MEMBER_SET`, `ID_ECHO_MISMATCH` and `REASONS` (record 813, record 833). Code: `domain-engineer`.
- **Prompt pin.** The live prompt is pinned by SHA-256 in [prompt-pin.json](../prompts/adjudication/llm-adjudication-v1/prompt-pin.json), and `liveUseAuthorized` is `false` (D07 §5). Owner: `rag-engineer`.

**Tests and evidence.**

- `ThreatFabricationAdversarialSpec` item 3 (record 833): the unmodified outputs validate (control); an extra identifier member gives `MEMBER_SET`; a changed echo (left, right, candidate, swap, case or whitespace) gives `ID_ECHO_MISMATCH`; an identifier placed in `reasons` gives `REASONS`.
- [`tests/matching/test_llm_adjudication_independent.py`](../tests/matching/test_llm_adjudication_independent.py): test-engineer's independent output-validation and abstention tests, written from LA §2.2, §2.4 and §3, run over the prompt examples and adversarial cross-check fixtures. It is SYNTHETIC/OFFLINE.
- The prompt self-check `prompts/adjudication/llm-adjudication-v1/tools/check_adjudication.py` grades every example, and its render cases document the end-marker gap below (prompt README).

**Residual risks.**

- **Stub only, zero live coverage.** Only the offline stub `llm-offline-stub-v1` runs, and it always abstains. These controls have never met a live model, so the attack surface is specified and unit-tested but not exercised on real outputs (LA §5; D07 §9). No live call is authorized, and order 805 authorizes none. **Needs a decision** only if live adjudication is pursued: a separate authorization.
- **Open live blocker `END-MARKER-UNICODE-LINE-SEPARATORS`.** RFC 8785 leaves U+0085, U+2028 and U+2029 unescaped, so a reader that breaks lines at those characters sees a forged end-marker line inside the record data (prompt pin `liveBlockers`, status OPEN). It blocks any future live authorization. Fix route: a successor policy label by `entity-resolution-engineer`, then a renderer and prompt change under a new prompt version by `rag-engineer` (prompt README). Status: open.
- **Not tested.** A live-model `ACCEPT` held as UNRESOLVED, because that path is package-private (record 833). Status: open, informational.

## 6. T5: held-out or private data leaking into tuning or into a push

The threats are evaluation labels or other held-out data reaching thresholds, weights, prompts or fixtures, and private or held-out data leaving the machine in a push.

**Controls and owners.**

- **Evaluation reserve and a-priori settings.** All evaluation pairs are a reserve that may not be used for calibration, threshold tuning, prompt examples or development fixtures ([record 552](agent-runs/phase-05/phase-5a/552-package-role-decision-b2-01.md)). The weights and thresholds were written before evaluation (MS §6). Owner: `entity-resolution-engineer`.
- **Freeze and guards L1 to L4** (D07 §11). The freeze manifest `2ccedbb5…` pins policies, thresholds, sources and run bindings. L1 checks that no input path can read the answers, L2 checks the order of events, L3 scans tracked text for reserved entries, and L4 checks frozen bytes. L1 and L2 tests are under `tests/evaluation` (`test-engineer`); the evaluator is `entity-resolution-engineer`'s.
- **L3 content scan and development selection.** The orchestrator authors and runs them under SD-14, `code-reviewer` reviews them, and their outputs stay in a `pool/` directory kept out of commits (`docs/agents.md`, path refinements). The development set is record-disjoint from the evaluation set: all ten intersection counts are 0 (record 747).
- **Successor evaluator refusal.** Revision r8 refuses an evaluate authorization for the already-published sets with `HELD_OUT_RESULT_ALREADY_PUBLISHED`, before any answer file is opened (D07 §12.2). Owner: `entity-resolution-engineer`.
- **Pre-push audit** (record 821, record 853, [record 861](agent-runs/phase-05/phase-5a/861-push-audit-rev6.md)). The orchestrator authored it under SD-14. It scans every object a push of HEAD would send, and every commit message, for private paths, answer-file content, individual answers and notes, protected values and misleading final counts. Any of the 916 protected values in blob content blocks, unless a line disposition for that path and that exact line SHA-256 clears it (record 821, A6). A protected value in a commit message blocks and cannot be cleared, because a disposition is keyed to a path (record 821, A6; record 862). Two lines with protected values are cleared this way because both are already on `origin/main` (`234cc8c`): each line there hashes to its disposition's line SHA-256 (record 853, A-9 evidence; record 861, F-5 transcript). So of the 3 paths with raw PROTECTED_VALUE hits in the rev 5 result, 1 blocks (record 853). From rev 5, a protected value or an internal-identifier shape in a path name, either a blob path or a name added by an outgoing commit, also blocks, is never clearable, and is listed only as a withheld path with its SHA-256 (record 853).
- **Audit revision.** Rev 4 answered findings A1 to A7 of [record 819](agent-runs/phase-05/phase-5a/819-code-reviewer-audit-rev3-and-specs-report.md). Rev 5 answered findings A-1 to A-8 of [record 852](agent-runs/phase-05/phase-5a/852-code-reviewer-805-audit-docs-report.md) Part A and corrected two counts stated in record 821 (record 853). Changes to rev 5 were requested in [record 857](agent-runs/phase-05/phase-5a/857-code-reviewer-audit-rev5-report.md), and rev 6, the current tool, answers its findings F-1 to F-7 (record 861):
  - **Value test (F-1).** A value is flagged if either of two readings passes the letter, digit, placeholder and path tests: the full deny-list reading, or its rev 4 allow-list prefix. Text after `&` can therefore no longer exempt a secret.
  - **NON_TEXT blobs (F-3).** Every NON_TEXT blob is scanned. Text with a byte-order mark is decoded. A gzip, bz2, xz or zlib stream is decompressed up to 64 MiB, and its raw bytes are scanned as well. Anything else is scanned raw. A blob disposition clears NON_TEXT only and never waives a content check.
  - **Assignment forms (F-7).** Escaped-quote JSON names, `:=` and typed declarations (`name: Type = value`) are matched, and a number after a word hyphen is read.
  - **Dispositions (F-4, F-6).** Six disposition reasons are corrected. The 63 line dispositions are 51 CREDENTIAL, 10 REVIEW_COUNT_FINAL and 2 PROTECTED_VALUE lines.

  The re-check of rev 6 is ordered in [record 863](agent-runs/phase-05/phase-5a/863-code-reviewer-audit-rev6-order.txt). This document cites no verdict on rev 6, and no rev 6 audit result: the audit on the final HEAD is not yet available.

**Tests and evidence.**

- L1: 16 tests OK, 0 violations; L2: 72 tests OK (record 748). L3: PASS on the C4 tree and on the freeze tree (record 747, record 753). L4: `FREEZE_VALID` (record 753). See D07 §11.
- Push-audit controls rev 5: exit 0, `allControlsHold: true`, with 125 positive path checks, including the withheld-name cases, and 15 negatives (record 853).
- Push-audit controls rev 6 (`audit-controls-10`): exit 0, `allControlsHold: true`, with 137 positive path checks and 15 negatives. The clean history gives CLEAR (exit 0), and the planted history gives BLOCK_PUSH (exit 4) with exact paths and dispositions. The malformed-dispositions, guard and `__main__` wrapper cases each exit 3. The new controls add a `\r` escape, the two F-1 inputs, the three F-7 forms, and UTF-32LE, gzip and Latin-1 blobs with planted labels; the Latin-1 blob under a blob disposition still blocks on its content (record 861).
- Push-audit rev 5 result on HEAD `37eb4e5` against `origin/main` `234cc8c`, by category, over 24 commits, 1,415 blobs, 1,236 added names and 916 protected values (record 853):

  | Check | Result |
  |---|---|
  | Private paths and answer-file content | none |
  | Per-pair answers or notes | none |
  | Credentials | none; see T6 |
  | Misleading final counts | none; the hits are accurate published figures, cleared by line dispositions |
  | Protected values | one blocking path |
  | Overall | BLOCK_PUSH (exit 4) |

  Commit messages have no findings, and no path name holds a protected value. The one blocking path is the same as in the previous revision, and the audit found no labels, notes, return data or credentials. Historical progress records are listed as informational and kept separate from final claims.

  This rev 5 result was the latest audit result when order 862 updated this section. Rev 6 has controls results only (record 861).

- **Later audit, on the original history.** Rev 6 and rev 7 drew REQUEST_CHANGES from `code-reviewer` (records 864 and 870), and rev 8 is APPROVE ([record 873](agent-runs/phase-05/phase-5a/873-code-reviewer-audit-rev8-report.md)). The rev 8 audit on the original HEAD `12139b5` gave BLOCK_PUSH (exit 4) with the same single blocking path, and no private return data, per-pair answers or notes, or credentials ([record 874](agent-runs/phase-05/phase-5a/874-final-audit-and-preservation.md)). Its residual false negatives are listed in record 874.

**Count correction.** Records 751, 753, 766 and 808 stated that the protected-value substring checks covered 716 values. They covered 916 values, because each loop ran over all five protected types. Only the stated number was wrong ([record 815](agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md)).

**Residual risks.**

- **The blocking push-audit path.** One path, new in an unpushed local commit of the original history, carries protected values. Pushing that commit would publish, for the first time, which works are in the held-out set. Only a history rewrite can remove the blob, and no push is authorized under order 805 (record 821). Rev 5 and rev 8 leave it uncleared for the human (records 853 and 874). **Decided** (human order record 876 item 1, option (a)): a sanitized local publication branch was built from the same base, and the original local history is kept privately. Its history differs from the original only in that one file, the venue-year sampling-policy file, where the five held-out references are replaced by keyed digests whose key stays outside Git, and the substitution is attested ([record 896](agent-runs/phase-05/phase-5a/896-dataset-redaction-report.md); [record 901](agent-runs/phase-05/phase-5a/901-dataset-consumer-update-report.md)). Original commit IDs cited by the evidence are reproducible from the sanitized branch with the tool and commit map described in the [sanitization README](agent-runs/phase-05/phase-5a/sanitization/README.md), which also lists the limitations; D07 §13.1 gives the replay. No record cited here gives an audit result on the sanitized candidate, and none records a push. Status: candidate built locally; its audit is the next step.
- **Re-derivable membership: the redaction does not conceal it.** The keyed redaction removes the explicit plaintext list of the excluded pairs from the outgoing history, but pool-01 membership stays recoverable without the key ([record 909](agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md), finding 2; [record 907](agent-runs/phase-05/phase-5a/907-code-reviewer-876-report.md), C-1 and D-1). The ten values are already public on the base without the pool-01 label. The derivation rule stated in the sanitized policy and in tracked records, applied to the two tracked samples, re-derives the five pairs. The published original SHA-256 `1c010d5c…`, pinned in acceptance records whose bytes must not change, and the published original blob ID `c1939444…` each confirm a reconstruction of the original file, after trying at most 5! = 120 pair orders. Hiding either value or the derivation text would not hide the pinned SHA-256 (record 909). Status: open. Whether to publish on that basis is a human decision, and record 909 names it as the decision that blocks publication. **Needs a decision.**
- **Push-audit limits** (record 815, record 821). Note text copied without a nearby protected value cannot be matched without opening the answer files. Number words are not parsed. Tags and other refs need their own run. The audit must be rerun on the final HEAD of whatever history is pushed, and new final-document lines, including this document's, need dispositions or corrections. Status: procedure steps, no decision.
- **L3 scan residuals** (D07 §9). N-1 and N-2 stand, and both fail closed or list rather than refuse. N-3 was addressed empirically: a plain substring check of the 916 protected values found 0 matches in every checked file, and a stronger guard in the tool remains a suggestion. N-4 is closed.
- **N-5: closed.** [Record 751](agent-runs/phase-05/phase-5a/751-code-reviewer-sd14-rereview-report.md) found that `pool/` was not in `.gitignore`. Under human order record 876 item 5, `build-engineer` added the anchored rule `/docs/agent-runs/phase-05/phase-5a/pool/`, placed before the final `!docs/**/*.md` un-ignore, and checked that paths inside `pool/` are ignored and neighbouring paths are not ([record 882](agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md)). Order 903 replayed `git check-ignore -v --no-index` on a path inside `pool/`, which names that rule. Status: closed.
- **L3 path-class counts.** At the freeze tree: prompts 0, policy 0, fixtures 0, test resources 43, other 887 ([record 753](agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md)). The matches outside the prohibited classes were accepted at [record 757](agent-runs/phase-05/phase-5a/757-e1-authorization-and-listing.md). Status: accepted.
- **Influence on a person.** L3 "cannot prove that a label never influenced a choice made in someone's head" (EV §13). Status: inherent limit.

## 7. T6: credentials in the outgoing history

**Controls and owners.**

- **Secrets rule.** Secrets come only from AWS Secrets Manager or approved local placeholders such as `.env.example`, and secret values never enter source, logs, prompts, plans or reports (`CLAUDE.md`, owned by `factory-engineer`).
- **Guard hook.** `.claude/hooks/guard-dangerous.sh` checks secret reads on raw and canonical paths for Read, Grep, Glob and Write, and on Bash text. Its limits are listed in `docs/agents.md` ("Enforcement mechanisms and limits"). Owner: `factory-engineer`.
- **Push audit.** The credential categories cover credential assignments in several syntaxes, known token shapes and private-key headers (CREDENTIAL), credential file names such as `.env*`, Terraform state and variable files, key stores and SSH keys (CREDENTIAL_FILE), and any blob that is not strict UTF-8 (NON_TEXT) (record 821). Rev 5 widens them: a secret name is any name ending in password, passwd, pwd, secret, key or token, including camelCase and concatenated names; the value class is a deny-list again; tokens directly after a `\n`, `\r` or `\t` escape are matched; five more credential file names are listed; and UTF-16 or UTF-32 text with a byte-order mark is decoded and scanned (record 853). Rev 6, the current tool, flags a value if either its full deny-list reading or its rev 4 allow-list prefix passes the value tests, so text after `&` cannot exempt a secret; it matches escaped-quote JSON names, `:=` and typed declarations; and it scans every NON_TEXT blob, decoded, decompressed or raw (record 861). Owner: the orchestrator, under SD-14.

**Tests and evidence.** The rev 4 controls plant every credential sub-detector and its negatives, for example a placeholder, a Secrets Manager ARN and the AWS documentation example secret (record 821). The rev 5 controls add the EC, DSA, ENCRYPTED and plain private-key headers and the `gho`, `ghu`, `ghs`, `ghr`, `github_pat`, plain `sk-` and `xoxp` token shapes (record 853). On HEAD `37eb4e5`, rev 5 CREDENTIAL had raw hits on 16 paths. The orchestrator triaged the 40 hit lines that are new in rev 5 as false positives (synthetic digests and condition names in test vectors, test variables, test expressions and a formula in prompt text) and cleared each by a line disposition. CREDENTIAL_FILE, NON_TEXT and the commit messages had none, and no credential was found (record 853). The rev 6 controls add a `\r` escape, the two F-1 inputs and the three F-7 assignment forms, and hold with 137 positive path checks and 15 negatives (record 861). No rev 6 audit result is available yet.

**Residual risks.**

- **Pattern detection.** **Interpretation.** The audit finds credentials by name, shape and file-name patterns. A credential in a form no pattern covers would not be found. Environment variables are not covered by the guard's secret checks (`docs/agents.md`). Status: open, informational.
- **Dispositions are judgments.** Each disposition is an orchestrator judgment keyed to one path and one line SHA-256, and it clears only the categories it names; it carries no line number, and path categories cannot be cleared (record 852 Part A; record 853). Rev 6 holds 63 line dispositions, 51 of them CREDENTIAL, with six reasons corrected (record 861). Status: informational.
- **Rerun.** The latest audit result cited here is rev 8 on the original HEAD `12139b5` (record 874), and it holds for that HEAD only. The sanitized candidate needs its own run (§6). Status: procedure step.

## 8. Decisions

**Decided under human order record 876.**

| Item | Section | Decision | Owner of the follow-up |
|---|---|---|---|
| R1, cross-source copy of DOI and bibliography accepted | §2 | documented limitation of the frozen run | `entity-resolution-engineer` |
| R2, pairwise MENTION ACCEPT despite a work-level conflict | §2 | documented limitation of the frozen run | `entity-resolution-engineer` |
| R3, duplication turns legitimate WORK candidates into CONFLICT | §2 | documented limitation of the frozen run | `entity-resolution-engineer` |
| R4, edge evidence not tied to endpoints or window | §4 | routed to the Phase 6 hand-off as an evidence-existence requirement | `hadoop-engineer` (graph export) or `spark-engineer` (reader) |
| Blocking push-audit path | §6 | option (a): a sanitized local publication branch, original history kept privately | orchestrator; the audit of the candidate is the next step |
| N-5, `pool/` not in `.gitignore` | §6 | rule added; closed | `build-engineer`, done |
| Live adjudication | §5 | live calls declined for order 876 | none for that order |

Sources: record 876 items 1, 3 and 5; record 881 for R1 to R4; records 896 and 901 for the sanitized branch; record 882 for N-5. None of these decisions changes the frozen run or the published report.

**Still open for the human.**

| Item | Section | Choice |
|---|---|---|
| Re-derivable membership of the excluded pairs; the redaction does not conceal it | §6 | decide whether to publish on that basis (records 896, 901 and 909) |
| Live adjudication in a later order | §5 | stay offline, or a separate authorization after the end-marker fix (`entity-resolution-engineer`, then `rag-engineer`) |

These need no decision: the stub's zero coverage as long as no live call is wanted, N-1, N-2, N-3, N-4, the accepted L3 path-class counts, the EV §13 limit, the push-audit limits and its rerun, and the credential-detection limits.

## 9. Evidence index

| Evidence | What it holds |
|---|---|
| [record 813](agent-runs/phase-05/phase-5a/813-rb1-rb3-rx3-inventory.md) | Inventory of existing controls and gaps |
| [record 833](agent-runs/phase-05/phase-5a/833-test-engineer-threat-tests-report.md) | The two threat suites, pinned results, residuals R1 to R4 |
| [`ThreatPoisonedRecordAdversarialSpec.scala`](../tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/ThreatPoisonedRecordAdversarialSpec.scala) | 10 tests (record 833) |
| [`ThreatFabricationAdversarialSpec.scala`](../tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/ThreatFabricationAdversarialSpec.scala) | 15 tests (record 833) |
| [record 876](agent-runs/phase-05/phase-5a/876-human-order-sanitize-and-decisions.md) | Human order: sanitized branch, `decidedAt`, successor drafts, R1 to R4, `pool/` rule |
| [record 881](agent-runs/phase-05/phase-5a/881-r1-r4-routing.md) | Routing of R1 to R4 |
| [record 882](agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md) | `pool/` ignore rule; N-5 closed |
| [record 874](agent-runs/phase-05/phase-5a/874-final-audit-and-preservation.md) | Push audit rev 8 result on the original HEAD, by category |
| [record 896](agent-runs/phase-05/phase-5a/896-dataset-redaction-report.md), [record 901](agent-runs/phase-05/phase-5a/901-dataset-consumer-update-report.md) | Keyed-digest redaction of the policy file, attestation, consumers; re-derivable membership |
| [sanitization README](agent-runs/phase-05/phase-5a/sanitization/README.md) | How a reader of the sanitized branch reproduces original commit IDs; limitations |
| [record 907](agent-runs/phase-05/phase-5a/907-code-reviewer-876-report.md), [record 909](agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md) | Findings on the sanitized candidate; the redaction does not conceal pool-01 membership (finding 2 of record 909) |
| [record 900](agent-runs/phase-05/phase-5a/900-full-check-876-1.md) | Full offline `sbt check` for order 876: exit 0 |
| [record 861](agent-runs/phase-05/phase-5a/861-push-audit-rev6.md) | Push audit rev 6: changes answering record 857, controls, disposition counts; no audit result yet |
| [record 857](agent-runs/phase-05/phase-5a/857-code-reviewer-audit-rev5-report.md) | Findings F-1 to F-7 on rev 5 |
| [record 853](agent-runs/phase-05/phase-5a/853-push-audit-rev5.md) | Push audit rev 5: changes, controls, result by category, count corrections to record 821 |
| [record 821](agent-runs/phase-05/phase-5a/821-push-audit-rev4.md) | Push audit rev 4: design, controls, result by category |
| [record 850](agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) | Code review of the unwired DRAFT code (Part A) and the threat tests (Part B): APPROVE |
| [record 854](agent-runs/phase-05/phase-5a/854-full-check-805-2.md) | Final full offline `sbt check`: exit 0 |
| [record 815](agent-runs/phase-05/phase-5a/815-push-audit-rev3-and-count-correction.md) | Correction of the protected-value count; audit limits |
| [D07](phase-05-entity-resolution-D07.md) | §5 LLM schema; §9 limits and scan residuals; §11 freeze and guards |
| [prompt-pin.json](../prompts/adjudication/llm-adjudication-v1/prompt-pin.json) | Live blocker `END-MARKER-UNICODE-LINE-SEPARATORS` |
