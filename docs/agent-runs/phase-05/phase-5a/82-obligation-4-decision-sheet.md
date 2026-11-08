# Record 82: Obligation 4 decision sheet (entity-resolution-engineer, work order 5A-ER-S2; human order 68)

Stored by the orchestrator. Order `70`. Read-only; the owner wrote no repository file. Source: `modules/entity-resolution/policy/researcher-resolution-v1.md`, sha256 `b1199d4aa193a15abd95193f66522da0f2700bccd0f4023cebd31fbab758629d` (owner hashed at start and end; orchestrator re-verified after: unchanged, status line "DRAFT. Not effective."). **Every recommendation is the ER engineer's recommendation, not a ruling, and none is evaluated: no decision run and no gold labels exist.**

Conventions: all examples SYNTHETIC; `ORCID-X`, `A51` etc. are placeholders, not valid identifiers. "ACC" = effective ACCEPTED decision. Each worked component is its own synthetic run; every member has a published candidate, so `mentions` = `withCandidate`, the three J06 uncovered counters are 0, and T-3, T-5 hold trivially. `mnt(x)` = the `mnt1` ID of mention x; "sorted" = under `UnsignedUtf8`. Unless varied, the other options stay at the recommended set **E5-A, E6.1-A, E6.2-A, E7-B**.

## 1. E5, E6.1, E6.2, E7 (with variant a1/a2)

### E5 — "May a source-asserted DBLP or OpenAlex ORCID anchor identity?" (§5.2, :132-138)

Options (Rule column verbatim):
- **E5-A** (narrowest; recommendation until I-3 relief is decided): "Asserted ORCIDs are never an anchor. They feed only C-4 (block) and the diagnostic column `componentsWithSingleAssertedOrcid`. Rung 1 is skipped"
- **E5-B**: "An asserted ORCID **names** a component that accepted decisions already formed (rung 1). It never forms or joins a component"
- **E5-C** (not executable under this label): "E5-B, plus a decision policy may emit an ACCEPTED AuthorMention→Researcher decision on a single asserted ORCID for a mention with no edge (EXACT_ID path), read as a minted singleton. Such a decision cites no published candidate, so D-2, D-5, X-2 and X-3 refuse it here, and T-2, T-3 and T-5 would fail. Choosing E5-C therefore authorizes a **successor label**, which must carry every rule of §5.4. Under this label X-9 refuses a configuration that names E5-C"

**Recommendation: E5-A**, until the human decides I-3 relief under `orcid-doi-listing-join-v1`. Consequences: `researcher-v1` cannot list the asserted ORCID in `externalIds`; the same ORCID in two minted researchers is reported by no column (contrast (i)).

**Component K5:** `d51` DBLP, work dW51, position 1, J03 `orcid` = `ORCID-X`; `o51` OPENALEX, work oW51, position 0, J03 `openalex-author` = `A51`, no ORCID. One MENTION candidate (d51, o51), ACC. No other subject carries `ORCID-X` or `A51` (no J04 family-G group). C-1/C-2 no (no REJ/CON); C-3 no (different works); C-4 no (1 ORCID); C-5 does not hold (1 ID); C-6 no (2 ≤ 1024); M0 = {K5}; C-7 no.

| Options | d51 | o51 | ID (rung, basis) | Researchers |
|---|---|---|---|---|
| E5-A, E6.1-A | MAPPED | MAPPED | `scr1:H(OPENALEX, A51)` (rung 2, SOURCE_AUTHOR_KEY); `anchorObservationIds` = [o51's `openalex-author` obs]; group null | 1 |
| E5-A, E6.1-B, E7-A/a1 | MAPPED | MAPPED | `scc1:H(scholarchain.resolved-cluster, v1, [researcher-resolution-v1, 2, sorted(mnt(d51), mnt(o51))])` (rung 3, RESOLVED_CLUSTER) | 1 |
| E5-A, E6.1-B, E7-B | UNRESOLVED [`UNANCHORED_COMPONENT`] | same | none (rung 4) | 0 |
| E5-B (any E6.1, any E7) | MAPPED | MAPPED | `orcid:ORCID-X` (rung 1, EXTERNAL_IDENTIFIER); `anchorObservationIds` = [d51's `orcid` obs]; group null | 1 |
| E5-C | refused by X-9: no class, ID or table; count undefined, not 0 | | | — |
| E5-C, successor label only | MAPPED | MAPPED | K5 has an edge, so E5C-3 applies: `orcid:ORCID-X` | 1 |

Under E5-A `componentsWithSingleAssertedOrcid` = 1; under E5-B omitted. `ALL` arithmetic — minted: T-1 2+0+0+0+0 = 2; T-2 2 = 2+0+0+0; T-6 2 = 2; `unresolvedRate` 0/2; `resolutionCoverage` 2/2; DBLP row researchers 1, OPENALEX row 1, `ALL` 1 (the researcher column does not add). Unminted: T-1 0+0+2+0+0 = 2; `unresolvedRate` 2/2.

Contrasts (E5's count effects are cross-component):
- (i) Add K5b = {d52 (dW52, pos 0, `ORCID-X`), o52 (oW52, pos 0, `A52`)}, (d52, o52) ACC. **E5-A, E6.1-A:** no ORCID in force and A51 ≠ A52, so C-7 does not fire — two `scr1` researchers both carry `ORCID-X` and **no column reports it**; proposal: an E5-A diagnostic `orcidsSplitAcrossResearchers`, mirroring `openAlexAuthorIdsSplitAcrossResearchers` (needs a draft amendment and re-review). **E5-B:** ORCID in force, C-7 fires on both: 4 CONFLICT [`COMPONENT_CONTRADICTION(C-7)`], 2 review items, 0 researchers, `unresolvedRate` 4/4.
- (ii) Successor label only (E5-C): edgeless `d53` (dW53) carrying `ORCID-X` with an ACCEPTED E5-C decision: under E5C-2 {d53} enters M0, C-7 fires on K5 and {d53}: 3 CONFLICT, 0 researchers. If d53 carried `ORCID-Y`: 2 researchers (K5 plus singleton `orcid:ORCID-Y`).

### E6.1 — Precedence (§5.2, :140-145)

- **A** (recommendation, matches current code): "ORCID (if E5 permits), then OpenAlex author anchor (rung 2)"
- **B**: "ORCID only; an OpenAlex author ID never anchors"

**Recommendation: A** (abstains via C-7 rather than splitting silently; its C-7 cost on candidate-a is 0, §4).

**Component K6:** `d61` DBLP, dW61, pos 0, no identifiers; `d62` DBLP, dW62, pos 2, no identifiers; `o61` OPENALEX, oW61, pos 1, `A61`. Candidates (d61, o61), (d62, o61), both ACC (P1 allows no (d61, d62) pair). C-3 no (three works); C-4 no; C-5 does not hold; C-6 no; M0 = {K6}; C-7 no; same under any E5.

| Options | d61, d62, o61 | ID | Researchers |
|---|---|---|---|
| E6.1-A | all MAPPED | `scr1:H(OPENALEX, A61)` (rung 2); obs [o61's]; group null | 1 |
| E6.1-B, E7-A/a1 | all MAPPED | `scc1:H(tag, v1, [researcher-resolution-v1, 3, sorted(mnt(d61), mnt(d62), mnt(o61))])` (rung 3) | 1 (`openAlexAuthorIdsSplitAcrossResearchers` 0) |
| E6.1-B, E7-B | all UNRESOLVED [`UNANCHORED_COMPONENT`] | none | 0 (`componentsUnanchored` 1) |

Minted: DBLP MAPPED 2 / researchers 1; OPENALEX MAPPED 1 / researchers 1; `ALL` MAPPED 3 / researchers 1; T-6 3 = 3; histogram {3: 1}; T-8 holds; rate 0/3. Unminted: rate 3/3.
Contrast (the X8 cost): add K6b = {d63 (dW63), o62 (oW62, `A61`)}, (d63, o62) ACC. E6.1-A: C-7 fires on both: 5 CONFLICT, 2 review items (each fact (`openalex-author`, [the other component's digest])), 0 researchers, rate 5/5. E6.1-B + E7-A: 2 `scc1` researchers, MAPPED 5, split diagnostic 1. E6.1-B + E7-B: 5 UNRESOLVED, 0 researchers.

### E6.2 — Two OpenAlex author IDs in one component (§5.2, :146-147)

- **A** (recommendation): "CONFLICT (C-5 active)"
- **B**: "C-5 never fires (§0); its condition is evaluated, and every minted merge for which it holds is recorded only through §4.5 (counted column `componentsMergingOpenAlexAuthorIds`, membership marker `openAlexAuthorIdsMerged`, and a review item)"

**Recommendation: A** (meets "exact ID conflicts do not silently merge" by abstaining; whether a reported merge under B meets the gate is left to the human).

**Component K7:** `d71` DBLP, dW71, pos 0, no identifiers; `o71` OPENALEX, oW71, pos 0, `A71`; `o72` OPENALEX, oW72, pos 3, `A72`. Candidates (d71, o71), (d71, o72), both ACC. C-3, C-4, C-6 no; the C-5 condition holds (2 distinct values).

| Options | d71, o71, o72 | ID | Researchers |
|---|---|---|---|
| E6.2-A (any E5, E6.1, E7) | all CONFLICT [`COMPONENT_CONTRADICTION(C-5)`], `blockingChecks` [C-5] | none; 1 `COMPONENT_BLOCKED` item, fact (`openalex-author`, 2) | 0 (`componentsBlocked` 1; by-check C-5 = 3) |
| E6.2-B, E7-A/a1 | all MAPPED | rung 2 n/a (not exactly one ID); rung 3 `scc1:H(tag, v1, [researcher-resolution-v1, 3, sorted(mnt(d71), mnt(o71), mnt(o72))])` | 1; `openAlexAuthorIdsMerged` = 2 on 3 rows; `componentsMergingOpenAlexAuthorIds` 1; `mentionsInComponentsMergingOpenAlexAuthorIds` DBLP 1, OPENALEX 2, ALL 3; 1 `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS` item |
| E6.2-B, E7-B | all UNRESOLVED [`UNANCHORED_COMPONENT`] | none; no review item; merge columns 0 | 0 |

Rates: 3/3 (A), 0/3 (B + E7-A), 3/3 (B + E7-B). T-7 under B + E7-A: 3 non-null marker rows = mentions column 3. Variant: if d71 carried `ORCID-X` under E5-B, E6.2-B gives rung 1 `orcid:ORCID-X`, still reported through §4.5; E6.2-A still CONFLICT.
**For the human:** with E5-A, E6.1-A and E7-B, E6.2-B can never mint a component with two OpenAlex author IDs — it only turns CONFLICT into UNRESOLVED and removes the review item, and then `UNANCHORED_COMPONENT` hides that two provider IDs were the cause. E6.2-B raises the count only together with E7-A or E5-B.

### E7 — Anchorless `scc1` IDs and `researcher-v2` (§5.2, :149-154; variant §5.3, :163)

- **E7-A**: "Rung 3 is active (§5.3)"
- **E7-B**: "Rung 3 is inactive"
- Variant (only under E7-A): "*a1* (*recommendation*) uses the fields above, so an identical membership found by a revised scoring policy keeps its ID; *a2* also includes the decision-policy version, so the ID changes on every scoring revision even when membership is identical."

**Recommendation: E7-B if E6.1-A is chosen** (keeps `researcher-v1`; avoids widening the `ResearcherId` grammar in both variants, the `scc1` reserved prefix, cross-owner `NonMentionIdPrefixes` sequencing and run-scoped IDs; cost visible in `componentsUnanchored`, ≤ 3 components on candidate-a, §4). **If E6.1-B is chosen, E7-A with a1** (with E5-A nothing would otherwise be minted). Within E7-A, **a1**, as the draft.

**Component K8:** `d81` DBLP, dW81, pos 0; `d82` DBLP, dW82, pos 1; `o81` OPENALEX, oW81, pos 0; no member has `orcid` or `openalex-author` observations. Candidates (d81, o81), (d82, o81), both ACC. Bound decision-policy version `er-scoring-v1`. Rungs 1, 2 n/a under any option. m1 < m2 < m3 the sorted `mnt1` IDs.

| Options | Classes | ID | Researchers |
|---|---|---|---|
| E7-A/a1 | all MAPPED | `scc1:H(scholarchain.resolved-cluster, v1, [researcher-resolution-v1, 3, m1, m2, m3])` (rung 3); obs []; group null | 1 |
| E7-A/a2 | all MAPPED | `scc1:H(..., [researcher-resolution-v1, er-scoring-v1, 3, m1, m2, m3])` (differs from a1) | 1 |
| E7-B | all UNRESOLVED [`UNANCHORED_COMPONENT`] | none | 0 (`componentsUnanchored` 1; rate 3/3) |

ID stability: rerun under `er-scoring-v2` with the same two ACC pairs → `md2` IDs change; a1 `scc1` identical, a2 new; count 1 both. If d83 joins (membership 4), both give a new ID (count field 4); no supersession (S-6).

**Distinct resolved researchers under the recommended set (E5-A, E6.1-A, E6.2-A, E7-B): K5 1, K6 1, K7 0, K8 0.**

## 2. OC-1 to OC-5 (§12, :419-423)

| Item | Text (excerpt) | Proposed choice | Consequence | Choice by | Implementation |
|---|---|---|---|---|---|
| OC-1 | "`maxClusterMembers`. Proposed initial value 1,024 … re-justified from the first real decision run's cluster-size histogram, and it is never tuned against gold labels." | Confirm 1,024 | C-6 fires only above 1,024; on candidate-a every possible component has 2 members, so non-binding; value in the table header; re-justify after the first decision run | human confirms the ER proposal | E1 executor reads it; domain-engineer if it becomes a configuration key; test-engineer vectors |
| OC-2 | "displayName rule as proposed in S-5. Presentation only …" | Confirm S-5 (most-held rawName, ties to smallest under `UnsignedUtf8`, verbatim) | Only `displayName`, `nameVariants` change; no class, ID or count; rawNames not copied into tracked files by default (§7.5) | human confirms | E1 executor; field in the researcher contract (domain-engineer) |
| OC-3 | "DBLP homonym suffixes … a new check C-8 (abstain only); a suffix never becomes an anchor (S-1)." | Add C-8, abstain only: fires when two DBLP members carry different non-empty `homonymSuffix` (never compared with empty); `homonymSuffix` exists at `SourceRecords.scala:138` | Draft amendment before acceptance (§2 read fields, §4.3 row, reason `<n>` 1–8, review fact, by-check breakdown), then code-reviewer; components linking two differently suffixed DBLP mentions become CONFLICT, so researchers can only fall; no candidate-a effect. If declined, such merges remain possible and nothing reports them | human, with ER consult | ER text; E1 executor check; test-engineer vectors |
| OC-4 | "`mappedWithWithheldPartners` … not derivable … Options (a) (b) (c)" | (b): remove the column; copy `PARTNERS_WITH_WITHHELD` verbatim into the header under that counter name with its real meaning | Table loses one column, gains one header value; no invariant change; X-9 stops refusing on OC-4; candidate-a records `PARTNERS_WITH_WITHHELD` 0, `withheldPairs` 0. (a) needs a new hadoop output and domain contract under a later label | human | ER text; domain-engineer contract field; E1 executor copies |
| OC-5 | "the `md2` ID inputs of an emitted AuthorMention→Researcher decision … (i) version (ii) `inputDigest` (iii) endpoint order" | (i) `researcher-resolution-v1` (scoring version stays inside the cited `md2` IDs); (ii) `inputDigest` = pinned digest over `componentDigest`, sorted cited accepted decision IDs, `rulesFired`, `anchorObservationIds`, `anchorGroupId` (or null), `researcherId` (equal IDs ⇒ equal content; closes cross-run D-6); (iii) left = mention, right = researcher | Emitted decision IDs reproducible across identical reruns and change whenever cited evidence changes; needs `md2` in `IdGrammar.ReservedPrefixes` (both variants) and `md2:` in Spark `NonMentionIdPrefixes` regardless of E7 | human, with domain-engineer | domain-engineer (shared `modules/core`, core Scala 3 and core212 Scala 2.12); spark-engineer reader prefix list (orchestrator sequences); test-engineer vectors |

## 3. E1, E2, E4 — repository ownership decisions (record 04 §E, :189-192)

Context: `entityResolution` depends on `core` only (`build.sbt:172-174`); the gates the policy requires (`CandidateGate.openCandidate`, `CandidatePublication.scala:1262`; `PublicationGate.openIdentifier`, `PublicationGate.scala:1217`) are local to `hadoop`.

**E1 — where the decision run and the resolution run execute.**
- **E1-a** (record 04 proposal; **recommendation**): scoring and clustering functions in `modules/core` (domain-engineer, shared source for both variants); jobs in `modules/hadoop` (hadoop-engineer); ER owns policy and evaluator. Paths already owned, so no path diff is strictly needed; **but** the matrix lists "match decision schemas" under ER while `modules/core/**` serialization contracts are domain-engineer's, and the consult-review refinement (agents.md line 49) covers only blocking-key and candidate-feature code — **a factory-engineer constitutional diff is needed** to settle that overlap and extend the ER consult review to scoring/resolution code and the six proposed contracts.
- **E1-b**: ER runs everything in `modules/entity-resolution` (no path diff), but cannot call the hadoop-local gates: they would move to `core` (domain + hadoop, v1 pins preserved), or ER reimplements gate semantics, or the draft §2 is amended; ER would also produce the headline number of its own policy.
- **E1-c**: spark-engineer (Scala 2.12, `core212`), no path diff; the Phase 6 owner would produce its own input, and the matrix places identity work with ER.

**E2 — who owns the LLM adjudication call path.**
- **E2-a**: rag-engineer (`prompts/**`, client in `modules/rag`) emits adjudication records under a domain contract; the decision run binds them by hash. No path diff; a factory-engineer refinement ("ER owns adjudication policy and schema, rag owns prompt and client") recommended, not required.
- **E2-b**: ER including prompts — **constitutional diff required** (`prompts/**` is rag's, agents.md line 44).
- **E2-c**: defer; offline stub that always ABSTAINs (record 04 §D); no prompt, call or cost; stub schema and cache key by ER and domain-engineer; no diff now.
- **Recommendation: E2-c now, E2-a as the target before any live call** (a live call needs a human cost and secret gate). E2 does not block the first count table (stub or exact-ID-only scorer adds no LLM edges).

**E4 — who produces the machine-readable researcher-count output, and where it lives.**
- **E4-a** (**recommendation**): the E1 executor emits `researcher-count-v1` and `researcher-membership-v1` in the run tree, listed in `resolution-run-completion-v1` (matches §7.1, §7.5); the tracked hash citation goes under `docs/agent-runs/**` (human-owned, orchestrator-assembled); the prose report is documentation-engineer's; no diff. test-engineer independently recomputes T-1..T-10 under `tests/**`.
- **E4-b**: an ER tool computes the table separately (ER paths, no diff), but the draft would need amending (table hash belongs in the resolution completion) and independence is weaker.
- **E4-c**: a tracked machine table at a new path such as `reports/researcher-counts/**` — no owner, **constitutional diff required**.
- **E4-d**: experiment-engineer under `experiments/**` / `reports/experiments/**` (owned, no diff), but the count becomes an experiment output while J09 v2 needs it inside the bound resolution run (record 04 C.2).

E3 (gold-label location) was decided by the human as U2 (labels outside the repository, human sole writer); no constitutional change.

## 4. Path to a traceable count table, and what current inputs can produce

**Chain:** (1) human decisions: E5, E6.1, E6.2, E7 + variant; OC-1, OC-2 confirmations; OC-3..OC-5 decisions (X-9 refuses until made); E1, E4; E2 only for a live LLM path. (2) factory-engineer constitutional diff where E1 or E4 requires one. (3) ER amends the draft (options in force; C-8 and the ORCID-split diagnostic if chosen; OC-4 and OC-5 text; an unrecorded-counter rule, F1), then ER consult, code-reviewer, human acceptance (status leaves DRAFT, lifting X-9). (4) ER writes the decision (scoring) policy `er-scoring-v1` (exact-ID only, no thresholds; does not exist yet); code-reviewer; human acceptance. (5) domain-engineer, shared `modules/core` for core (Scala 3) and core212 (Scala 2.12): `match-decision-v2` and the `md2` prefix; `researcher-membership-v1`, `researcher-count-v1`, `resolution-run-completion-v1`, `review-queue-item-v1`; under E7-A also `researcher-v2`, widened `ResearcherId`, `scc1` prefix; spark-engineer updates `NonMentionIdPrefixes` in the same window; test-engineer vectors. (6) the E1 executor builds the decision-run and resolution-run jobs (candidates only via `CandidateGate.openCandidate`, J03 only via `openIdentifier`). (7) a decision run over candidate-a, then a resolution run; T-1..T-10 must pass or X-10 refuses; outputs: table, membership file, review items, completion with hashes. (8) test-engineer independent recomputation, code-reviewer, human acceptance, tracked citation of the table and membership hashes under E4.

**Current local inputs (owner's scratchpad aggregation over tracked candidate-a `run-4e…0d0a`, `blocking-key-v1`/`candidate-features-v1`, REAL_SAMPLE_DERIVED, and its bound identifier run `run-4e…0d03`, `rejectedRecords` 0; aggregates only):**
- Mention units: `SIDES_MENTION` 44 (25 DBLP, 19 OpenAlex); `NO_CROSS_SOURCE_PARTNER_MENTION` 6; `OVER_CAP` and `ALL_PARTNERS_WITHHELD` 0. The 19 MENTION candidates are 19 disjoint pairs (38 mentions, one DBLP + one OpenAlex each), so all 19 OpenAlex mentions are covered and the 6 UNCOVERED are all DBLP.
- Structure: every possible component has exactly 2 members; C-1, C-2, C-3, C-6 cannot fire and C-5 cannot hold, so **E6.2, OC-1 and OC-3 change no candidate-a count**.
- C-7 via OpenAlex: 16 OpenAlex mentions carry exactly one `openalex-author` value each, each carried by a single subject (J04 key stats `observations: 1`), so C-7 cannot fire through `openalex-author` and every rung-2 `anchorGroupId` would be null.
- C-4: 4 pairs have an endpoint carrying ≥ 2 distinct normalized ORCIDs (C-4 fires under every E5 if accepted); 3 other pairs have no OpenAlex author value on either side; union 7.
- **Upper bounds (assuming every candidate pair ACCEPTED — no decision run exists; an upper bound is not a count):** recommended set E5-A, E6.1-A, E7-B: **≤ 12 researchers** (19 − 4 − 3), all SOURCE_AUTHOR_KEY, `resolutionCoverage` ≤ 24/44. E5-A, E6.1-A, E7-A: ≤ 15 (12 `scr1` + 3 `scc1`). E5-A, E6.1-B, E7-A: ≤ 15, all `scc1`. E5-A, E6.1-B, E7-B: 0. Any set with E5-B: ≤ 15 (tighter bound not computed).
- **Deliberately not computed:** cross-side ORCID agreement per pair (further C-4 cases, ORCID C-7, the E5-B bound) — it would reveal to a labeler the ORCID agreement rate of the pool from which the ORCID-withheld packet-01 cards are drawn. The orchestrator can compute it after the card review closes.

**k=2000:** outside any candidate scope (DBLP-only, REAL_RAW_EXTRACT; the candidate run refuses it; P1 forbids DBLP–DBLP pairs); a resolution run is refused under X-2; the §8.2 scope statement (21,387 mentions, 0 researchers) is not a result. E5-A and E5-B change nothing for k=2000 (both need a bound candidate and decision run). E5-C only authorizes a successor label, which also needs the record 04 E9 changes (X-2 admitting a decision run bound to an identifier run alone; the REAL_RAW_EXTRACT refusal reversed or a non-candidate path); even then E5C-2 makes two edgeless slots sharing one ORCID both CONFLICT(C-7), so without a DBLP–DBLP pair-scope label only ORCID values carried by exactly one slot can be MAPPED. The 4,630 `AUTHOR_ORCID_ASSERTIONS` is an upper bound on mapped slots, not a researcher count.

## Findings for the human

- **F1.** The bound identifier run records only `NOT_NORMALIZED_MAG` 4 and `NOT_NORMALIZED_ROR` 20; `NOT_NORMALIZED_ORCID` and `NOT_NORMALIZED_OPENALEX_AUTHOR` are absent, and §7.1 requires them "copied as recorded". Needs a byte rule for a never-recorded counter (proposal: an explicit `NOT_RECORDED` value, not an assumed 0), or hadoop-engineer registers them with zero values in a new J03 run (changes the identifier binding and therefore the candidate run; the v1 pins must be weighed).
- **F2.** Under E5-A, an ORCID split across researchers is invisible in the outputs (E5 contrast (i)).
- **F3.** Under E6.2-B with E7-B, `UNANCHORED_COMPONENT` hides that two provider IDs were the cause.

**Owner's report contract (summary):** STATUS COMPLETE; files created none in the repository (scratchpad helpers `s/agg.py`, `agg2.py`, `bound.py`, `pairs.py`, `overlap.py`); commands: sha256sum ×2, git status/log/ls-files/grep, grep/sed on records 04, 60, 68, agents.md, JOBS.md, build.sbt, python3 -I -B aggregation over the tracked candidate-a run outcome and candidates and J03 observations/stats (one stats read echoed a few public OpenAlex author IDs into the owner's tool output; none appear in this sheet); no sbt. Metrics: precision, recall, F1 N/A (no decisions, no labels); candidate coverage 38/44, resolution coverage N/A, unresolved rate N/A. Assumptions: candidate-a (…0d0a) and its identifier upstream (…0d03) are the bindable inputs (the v2 pilot is not, being DRAFT-era and uncommitted); `er-scoring-v1` is the planned decision-policy name. **Obligation 4 stays open.**
