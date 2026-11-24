# Record 147: entity-resolution-engineer 5A-ER-P2-A9 — every example as changes to the §11 baseline (record 145)

Stored by the orchestrator. Order `146`. **DRAFT. Not effective. No rule changed (owner's statement; to be confirmed by review).**

**Orchestrator verification (observed):** pre-edit copy `0327c0b0…1007` (equals the required hash); after `25c062490380bab187abe493990c6f7aa090e01ca1dc9a19ad330d50a8dfc37c`, 564 lines; regenerated `diff -u` body equals the owner's; diff stored as `147-researcher-resolution-a9.diff`, sha256 `3d1a5088e189dd2d6929a23e4fb63534b4d76fe434742cea3fb757c38b8d90f6`, 152 lines, 13 hunks (old -4, -30, -57, -77, -193, -225, -240, -360, -430, -444, -470, -519, -527). "DRAFT. Not effective." once. `git status -- modules tests`: only the policy and the two unchanged test-engineer files, all untracked. No sbt; no gold or packet file read.

## Changes (owner's account)

1. **General example rule.** §11 baseline (:523) now fixes every unstated member of a named slot entry, run, completion, file, line or record (record 145 NIT 4). New §11 paragraph "Every example and failure input in this file (record 145)" (:525-534): (1) every example anywhere is a set of changes to the baseline; (2) closed content for output-stating examples (§2, §4.4, §7.4, §10): runs hold exactly the named mentions; each named work one works line with its named authors; unnamed work = one author at position 0; a J01/J02 left with no works line gets one zero-author work (taken as given); one MENTION–MENTION candidate per decided pair; records exactly the named ones; one J03 observation per stated value; J04 one family-G `openalex-author` group per value carried by ≥ 2 subjects (JOBS.md:943); `homonymSuffix` null unless stated; J06 counters SIDES_MENTION = mention lines, NO_CROSS_SOURCE_PARTNER = uncovered mentions, others 0; candidate sets taken as given; §11 inputs, the §2.1 example and the §5.2 consequence stay open (anything meeting the baseline); (3) while DRAFT every example's run is [X-9] and writes nothing; stated outputs are the accepted outputs; a stated refusal gives both listings; (4) "taken as given" marking. §0 gains an "Examples" bullet.
2. **NIT 3:** d″3's present-and-not-decoding sub-case marked "taken as given" (JOBS.md:1159 plus the SHA-256 chain); d″4-d″6 inherit; d″4, d″5 say "in both sub-cases".
3. **Observation 5 (RC-25 requirement, :83, :85):** same-file identity judged by file keys read through the opened handles (fileKey, or device and inode), not a prior `isSameFile` lookup. Requirement on domain-engineer and hadoop-engineer.
4. Status row records A9.

## Per-example results (owner; DRAFT / accepted; default [X-9] / not refused)

- §2 :61 "Normalized values only" (changed: works, sole record, other observations; A1 on o1 only) → C-4 and no other check fire; {d1, o1} minted `scr1:H(OPENALEX,A1)`, rung 2; `componentsWithSingleAssertedOrcid` 1.
- §2.1 :81 zero-works J02 (changed: listing added) → S2 [X-2, X-9] / [X-2].
- §5.2 E6.1-A consequence (changed: needs ≥ 2 such components in M0) → each such M0 component CONFLICT(C-7); one blocked by another check is CONFLICT under that check.
- §4.4 C-7 (A) (record 145 finding 1) → facts K1 [(openalex-author, [K2, K3])], K2 [K1, K3], K3 [K1, K2]; all six CONFLICT(C-7); ORCID-X in no fact.
- §4.4 C-7 (B) (finding 1; "none of C-1..C-4, C-6, C-8 fires on K4") → C-7 on K1, K2 only; K3 minted `scr1:H(OPENALEX,A2)`; K4's only fact (openalex-author, 2).
- §5.4 E5C-2 → marked non-normative (successor label only), premises stated; no listing under this label.
- §7.4 T-9 (A), base X8 (finding 2), (B), (C), (D) (rebased on X1, o11 no ID), (E) (rebased on X1) → each [X-9] / [X-10].
- §10: X1, X2, X5 main/contrast, X6, X8/contrast, X10, combined table unchanged; X3 variant (d31 ORCID-X clarified) both CONFLICT(C-4), (orcid, 2); X4 (added d43, o43 — work-v1 requires position = index, SourceRecords.scala:326 — with no candidate, no identifier; default for the without-third-decision branch) main 4 CONFLICT(C-3), d43/o43 UNCOVERED, without third decision both UNRESOLVED(UNANCHORED_COMPONENT); X5 refused variants given listings (UNR reversed [X-9, X-11] / [X-11]; shared md2 [X-9, X-12] / [X-12]); X7 (J02 had no works line; zero-author work taken as given; empty candidate slot S2 [X-2, X-9] / [X-2]); X9 (suffixed J01 marked taken as given) 3 CONFLICT(C-8), contrast 3 MAPPED.
- §11: all earlier listings unchanged; d″3-d″5 premises only.
- Not examples (unchanged): B-2 consequence list, :85 hard-link illustration, DL(e) path, D-4 "for example", §6.1 byte-form illustration, §8.2, §8.3.

**Assumptions (owner):** rule (2) is a reading convention for examples, not a rule; J01/J02 workIds never coincide (SourceRecords.scala:331-356); §8.2, §8.3 are scope statements. **Risks (owner):** reviewer to confirm rule (2) and the X4 additions change no rule; re-pin must target `25c06249…`; `fileKey` may be null on some file systems (open for domain-/hadoop-engineer with ER consult); **§8.2 "refused (X-2)" is false when two decision entries are presented (S1, [X-1, X-9]) — flagged, not edited (outside the enumerated sweep)**; RC-39 and RC-43 need human confirmation.

NEXT: code-reviewer confirmation of the 13 hunks and the per-example table, including §8.2/§8.3 (order `148`); then the test-engineer re-pin (order `120`).
