# Record 96: entity-resolution-engineer amendment 5A-ER-P2-A1 of `researcher-resolution-v1` (human order 90)

Stored by the orchestrator. Order `92`. **Status: DRAFT. Not effective. No real researcher count is claimed.** Untracked file (excluded from commit 62fb992f).

**Orchestrator verification:** pre-edit copy sha256 `b1199d4a…629d` (= the reviewed version); after `c05b556ffc46a85c3b3c075a2fcefd53ce36604a488a9fdb7d1aceec17a143d8`, 431 lines. The orchestrator regenerated `diff -u` and it equals the owner's diff body (`96-researcher-resolution-a1.diff`, sha256 `02da4c42d97330b35257ea6e789589c5eafe0e0caeafe8fb7f03fb6313a86db0`; 16 hunks, +114/−112). Tracked tree unchanged.

## Changes (owner's report, summarised; before → after lines)

- **Header :6-8:** contracts list drops `researcher-v2`, adds `review-queue-item-v1`; E1-a stated (ownership refinement to factory-engineer, record 95); pending: only code-reviewer and human acceptance; authority adds records 82, 90, baseline 62fb992f. Core statement :13: a researcher needs exactly one unshared OpenAlex author ID.
- **§0 :24-28:** "Decided options" E5-A, E6.1-A, E6.2-A, E7-B; "CONFIRMED POLICY CHOICE"; Fires/M0 lose E6.2-B wording, M0 excludes C-8; new term `NOT_RECORDED`.
- **§2:** J01 read fields add `homonymSuffix` (DBLP only, for C-8); J03 counters read "where recorded, else NOT_RECORDED"; new "Homonym suffixes" paragraph (empty = null or zero-length; exact UTF-8 bytes; never derived from a name; C-8 cannot fire on current J01 output, `DblpFieldAssembly.scala:100-101`, rule R2); anchor basis OpenAlex only.
- **§4.3:** C-4 reworded for E5-A; C-5 always fires (E6.2-A); C-6 = 1024 (CONFIRMED); C-7 only `openalex-author` in force; **new C-8 `DIFFERENT_HOMONYM_SUFFIXES`, abstain only** (empty suffix never compared; OpenAlex members never read).
- **§4.4:** C-8 fact (`homonymSuffix`, count of distinct non-empty values; no value copied); only review kind `COMPONENT_BLOCKED`; check IDs C-1..C-8; **record 42 NIT-1 applied** ("never repeats a namespace, nor a digest within one entry"); a C-7 fact has exactly one entry under this label; failure inputs (A), (B) rewritten; **NIT-2 applied** (input (B) states M0 membership: K1–K3 in, K4 blocked by C-5).
- **§4.5:** E6.2-B merge machinery replaced by "Provider-profile merges are never minted" (F3 resolved by E6.2-A).
- **§5.1:** S-1: no member mention ID enters a researcher ID; S-3, S-6 drop `scc1`; S-4 rungs 1 and 3 marked inactive (numbers kept for stable `rulesFired` tokens); S-5 CONFIRMED.
- **§5.2:** one table of rules in force (E5-A, E6.1-A, E6.2-A, E7-B); under E7-B this label needs no `researcher-v2`, no `scc1` prefix, no widened `ResearcherId`, no `scc1:` in `NonMentionIdPrefixes`; short "Considered and not adopted" note (E5-B, E5-C successor-only, E6.1-B, E6.2-B, E7-A a1/a2).
- **§5.3:** scc1 formula and a1/a2 byte forms **removed** (owner's choice); three-sentence not-in-force history note pointing to record 82. **§5.4** retitled "if E5-C is ever authorized" (successor label would also activate rung 1); E5C-1..5 unchanged.
- **§6.1:** rung 4 = "no OpenAlex author ID"; `<n>` 1–8. **§6.3 OC-5 pinned:** endpoints mention then researcher (not PairOrder); version `researcher-resolution-v1`; `inputDigest` = full SHA-256 (64 lowercase hex, no prefix) of `IdHash.preimage("scholarchain.researcher-mapping-input", "v1", fields)` with fields: `componentDigest`; count then sorted cited accepted decision IDs; the two `rulesFired` tokens; count then sorted anchor observation IDs; `anchorGroupId` or zero-length when null; `researcherId` (closes cross-run D-6).
- **§7.1:** options fixed; `maxClusterMembers` 1024; **OC-4:** `PARTNERS_WITH_WITHHELD` in the header with its actual meaning (subjects of both kinds, below the cap, every class, that lost ≥ 1 candidate; JOBS.md:1248); **F1:** `NOT_RECORDED` exactly 12 ASCII bytes, distinct from `0` and `N/A`; header-only counters → written and the run proceeds; counters an invariant reads (`SIDES_MENTION` for T-4, J06 per-reason counters for T-3) → the invariant fails and X-10 refuses.
- **§7.3:** by-check C-1..C-8; removed `mappedWithWithheldPartners`, the two merge columns and `openAlexAuthorIdsSplitAcrossResearchers`; `distinctResolvedResearchers` all `SOURCE_AUTHOR_KEY`; `componentsWithSingleAssertedOrcid` always emitted; **F2 `orcidsSplitAcrossResearchers`** (distinct normalized ORCIDs carried by members of ≥ 2 minted researchers; ALL row only; always emitted; 0 with < 2 researchers; feeds nothing; no T-invariant); `NOT_RECORDED` in value byte forms.
- **§7.4:** T-7 drops E6.2-B clauses; T-9 recomputes rung 2 or rung 4 only, failure inputs (B)–(E) rewritten.
- **§7.5:** recomputability exceptions name the two ORCID diagnostics (need J03); `openAlexAuthorIdsMerged` removed; `blockingChecks` C-1..C-8; `rulesFired` one valid value; provenance fields enter `inputDigest`; E4-a stated.
- **§8.3:** adds `PARTNERS_WITH_WITHHELD` 0, and that identifier run `…0d03` records neither `NOT_NORMALIZED_ORCID` nor `NOT_NORMALIZED_OPENALEX_AUTHOR` (a table would write `NOT_RECORDED` for both); rechecked in tracked run-outcome files; no count stated.
- **§9:** `researcher-v2`, `scc1` grammar and prefix removed; `md2` prefix change remains. **§10:** X1, X3, X8 contrast reworded; **new X9 (C-8), X10 (ORCID split)**. **§11 X-9:** refuses only: DRAFT; any option other than E5-A, E6.1-A, E6.2-A, E7-B (incl. E5-C); `maxClusterMembers` ≠ 1024. **§12:** "Decisions recorded and remaining gate" (OC-1..5, E1-a, E2-c — the offline stub always abstains so never forms an edge; E2-a future behind its own gate —, E4-a, F1–F3).

## Synthetic count examples under the decided options (owner; SYNTHETIC)

| Ex | Setup | Result | Researchers |
|---|---|---|---|
| (a) | d1, o1 (`A1`), (d1,o1) ACC | 2 MAPPED, `scr1:H(OPENALEX, A1)`, S-4.2/SOURCE_AUTHOR_KEY, obs [o1's], group null; T-1 2+0+0+0+0 = 2; rate 0/2 | 1 |
| (b) | d2, o2 both `ORCID-B`, no OpenAlex ID, ACC | 2 UNRESOLVED [`UNANCHORED_COMPONENT`]; `componentsUnanchored` 1; `componentsWithSingleAssertedOrcid` 1; rate 2/2 | 0 |
| (c) | d3; o3 `A3`; o4 `A4`; (d3,o3), (d3,o4) ACC | 3 CONFLICT [C-5]; 1 review item (`openalex-author`, 2); rate 3/3 | 0 |
| (d) | K-D {d5, o5 `A5`}, K-E {d6, o6 `A5`}, ACC | both in M0, C-7 fires on both: 4 CONFLICT [C-7]; 2 review items each citing the other's digest; rate 4/4 | 0 |
| (e) | d7 suffix `S1`, d8 suffix `S2`, o7 `A7`; (d7,o7), (d8,o7) ACC | 3 CONFLICT [C-8]; fact (`homonymSuffix`, 2). Contrast: d8 suffix empty → 1 researcher | 0 |
| (f) | K-G {d9 `ORCID-X`, o9 `A9`}, K-H {d10 `ORCID-X`, o10 `A10`} | 4 MAPPED; `orcidsSplitAcrossResearchers` 1; `componentsWithSingleAssertedOrcid` 2 | 2 |

**(g) Combined run:** (a)–(f) plus d11 (uncovered, NO_CROSS_SOURCE_PARTNER), (d12,o12) rejected, (d13,o13) unresolved: 23 mentions (12 DBLP, 11 OpenAlex), 12 candidates, 12 effective decisions (10 ACC, 1 REJ, 1 UNRESOLVED). Header: E5-A, E6.1-A, E6.2-A, E7-B, 1024; `NOT_NORMALIZED_ORCID` NOT_RECORDED, `NOT_NORMALIZED_OPENALEX_AUTHOR` 0, `PARTNERS_WITH_WITHHELD` 0.

| Row | mentions | withCand | MAPPED | CONFLICT | UNRESOLVED | COV_ALL_REJ | UNCOVERED | researchers | candCov | resCov | unresolvedRate | notMappedRate |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| DBLP | 12 | 11 | 3 | 5 | 2 | 1 | 1 | 3 | 11/12 | 3/12 | 7/11 | 9/12 |
| OPENALEX | 11 | 11 | 3 | 5 | 2 | 1 | 0 | 3 | 11/11 | 3/11 | 7/11 | 8/11 |
| ALL | 23 | 22 | 6 | 10 | 4 | 2 | 1 | 3 | 22/23 | 6/23 | 14/22 | 17/23 |

ALL row: CONFLICT by check C-5 3, C-7 4, C-8 3 (sum 10); UNRESOLVED by reason `UNANCHORED_COMPONENT` 2, `DECISION_UNRESOLVED` 2; components minted 3, blocked 4, unanchored 1 (= 8 components of ≥ 2); `componentsWithSingleAssertedOrcid` 3; `orcidsSplitAcrossResearchers` 1; histogram {2: 3}; review items 4. Invariants T-1..T-10 shown by the owner (T-1 DBLP 12, OPENALEX 11, ALL 23; T-2 11, 11, 22; T-3 1 = 1+0+0; T-4 23 = 12+11 = `SIDES_MENTION`; T-5 12 = 12; T-6 6; T-7, T-8, T-9 rung 2 for `A1`, `A9`, `A10`, group null; T-10 6 MAPPED each in exactly 1 ACC decision). **Distinct researchers = componentsMinted = 8 − 4 blocked − 1 unanchored = 3**; the researcher column does not add across rows (3 + 3 ≠ 3).

## Behavioural questions for the human (owner)

1. **C-8 is dormant:** DBLP J01 rule R2 always writes `homonymSuffix` None (`DblpFieldAssembly.scala:100-101`); homonym digits stay in `rawName`. Populate it under an upstream label, or accept a dormant C-8?
2. Should a wrong value in either ORCID diagnostic refuse the run (a new T-11 under X-10)?
3. Should `orcidsSplitAcrossResearchers` > 0 raise a review item?
4. **F1 scope:** `NOT_RECORDED` refuses the run for counters an invariant reads (T-3, T-4), passes for header-only counters. Confirm.
5. E2-c defence in depth: should the resolution run refuse an ACCEPTED `LLM_ADJUDICATED` decision?
6. OC-5 details for domain-engineer: snapshot fields of an emitted `md2`; tag `scholarchain.researcher-mapping-input`; unprefixed hex `inputDigest`.
7. **Label kept** as `researcher-resolution-v1` although the change rule (:11) requires a new label for rule changes (the file was never accepted; repairs R1–R6 did the same). Confirm.
8. Under E5-A a researcher's asserted ORCID appears only in the run tree, not on `researcher-v1` rows. Acceptable?
9. OC-1: added "a changed value needs a new label" for a re-justified 1024. Confirm.

**Risks (owner):** C-8 cannot fire on current data; `NOT_RECORDED` will appear in any candidate-a table; test fixtures derived from the pre-amendment text (C-7 failure inputs, T-9 cases) are stale.

NEXT: code-reviewer review (order `97`) and independent test-engineer derivation (order `98`), in parallel; then human acceptance. **Obligation 4 stays open.**
