# Record 19: code-reviewer confirmation re-review 5A-CR-1b on repaired `researcher-resolution-v1`

Stored by the orchestrator. Reviewed file: 403 lines (reviewer); orchestrator `sha256sum` after the review: `9381261843768632685cf29215e8297ce9fb138552580c44f217c62804b9ed22`, match.

**Verdict: REQUEST_CHANGES.** **F1–F13 all closed.** Three new LOW findings (N1–N3) and two INFO notes (N4, N5), all entity-resolution-engineer. The file is DRAFT and X-9 refuses to run it, so nothing can mint today. Repair order `20`.

## Confirmation summary

- F1 closed: E5-C "not executable under this label" (:134), X-9 refuses (:387); d1/d2 ORCID X rerun: both singletons, neither minted, no merge; under successor rules both in M0, C-7 fires, both CONFLICT; E5C-3, E5C-4 consistent (:165-171).
- F2 closed: C-7 over M0 only, order-independent (:77, :87); o1/o2/A9 rerun: o2 UNCOVERED, T-3 equals counter (1), T-2 and X-10 hold (= X8).
- F3 closed: A1/A2 under E6.2-B with E7-A minted scc1 with §4.5 marker, columns and review item (:99-107, :240), T-7 binds; gate tension stated (:143). Under E6.2-B with E7-B: UNRESOLVED, no merge.
- F4–F13 closed at the cited lines (F13: report.txt :44 TEAMS_SOLO 4469, :45 TEAMS_ZERO_AUTHOR 2779 confirmed).
- Arithmetic recomputed by hand: combined example DBLP 6/5 1/2/1/1/1 rate 3/5; OpenAlex 6/6 1/2/1/2/0 rate 3/6; ALL 12/11 2/4/2/3/1, 1 researcher, rate 6/11; variant 8/11. X8: ALL 3/2, MAPPED 2, UNCOVERED 1, 1 researcher, rate 0/2; contrast CONFLICT 4, rate 4/4. All match.
- Every E5 × E6.1 × E6.2 × E7 combination checked: partition complete and exclusive; two ORCIDs always blocked (C-4); two OpenAlex author IDs blocked (E6.2-A) or reported (E6.2-B); cross-M0 shared values blocked by C-7. **No silent exact-ID merge.**
- J03/openIdentifier read path consistent with record 02 :80, :89-90, :172 and JOBS.md :1013, :1143, :918, :945-946, :1155, :1107.
- Human-gated items remain options; header DRAFT; X-9 refuses while DRAFT, any OC open, any undecided option, or E5-C.

## Findings

**N1. LOW. "Fires" contradicts C-5 under E6.2-B.** :26, :77 define M0 as components "for which none of C-1 to C-6 fires" and say every check that fires is recorded and blocks minting; :85 says under E6.2-B C-5 "does not block, but it is still evaluated and recorded"; :101 says such a component is in M0 and may be minted. If "recorded" is read as "fires", the A1/A2 component leaves M0, is not minted, and falls outside every §6.1 class. Fix: define "fires" as blocking; under E6.2-B C-5 "holds" without firing and is recorded only through §4.5, or define M0 over blocking checks.

**N2. LOW. J03 completeness from rejectedRecords = 0 overstated.** :49 says no asserted value can be missing from J03. J03 indexes a value only when `isEligible` (normalization succeeds; ExactIdentifiers.scala:122-124; JOBS.md:915, :918); non-normalizing values are counted `NOT_NORMALIZED_<NS>`, not rejected; the only reject is TOO_MANY_OBSERVATIONS (JOBS.md:905, :965, :983). Input: d1 valid ORCID X, o1 checksum-invalid ORCID string, (d1,o1) ACC → C-4 does not fire, under E5-B named orcid:X. Arguably intended, but the sentence is false. Fix: state that C-4, C-5, C-7 compare normalized J03 values only and non-normalizing values are excluded and counted at run level; optionally surface `NOT_NORMALIZED_ORCID` and `NOT_NORMALIZED_OPENALEX_AUTHOR` in the table header.

**N3. LOW. Anchor naming has no per-researcher provenance.** :51 claims an anchor use is item 1(a)'s "versioned ER exact-identifier rule", which record 02 :89 requires to be recorded with `rulesFired` and the cited group ID; §6.3 (:199) cites only accepted pair decision IDs; §7.5 (:265) has no rung/rule field and no J03 observation; a single-subject key yields no J04 group (JOBS.md:943), so a group ID may not exist. Input: X1 under E6.1-A minted scr1:H(OPENALEX, A<p>) with no record naming o11's J03 observation or the rung; T-9 (:259) checkable only by re-deriving the whole identifier run, against the CLAUDE.md provenance rule. Fix: require the mapping decision, or the membership or researcher-v2 row, to carry `rulesFired` (rung and basis) and the sorted J03 observation IDs carrying the anchor value, citing group IDs where they exist; state the deviation from record 02's "cited group ID".

**N4. INFO.** `mentionsInComponentsMergingOpenAlexAuthorIds` (:240) has no invariant; add to T-7 a binding to the count of membership rows with `openAlexAuthorIdsMerged`.

**N5. INFO.** Under E6.1-B two minted researchers can carry the same OpenAlex author ID (a split, not a merge); an optional diagnostic column would show the provider-split cost, as `componentsWithSingleAssertedOrcid` does for ORCID.

Commands: none (Read, Grep only). Files written: none. Citations re-checked at HEAD: JOBS.md :1013, :1143, :1107, :1155, :918, :943, :945-946, :905, :983; ExactIdentifiers.scala:122-124; record 02 :62-75, :80, :89-90, :172; report.txt :11, :44, :45.
