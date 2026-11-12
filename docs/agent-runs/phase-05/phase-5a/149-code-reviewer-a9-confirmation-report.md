# Record 149: code-reviewer 5A-CR-17 — A9 confirmation (record 147): REQUEST_CHANGES (refusal claims outside §11)

Stored by the orchestrator. Order `148`. Read-only (Read); relied on the orchestrator's hashes (policy `25c06249…c37c`, diff `3d1a5088…90f6`); hunks match the policy text; 564 lines.

## Confirmed

1. Record 145 closed: finding 1 (:197, C-7 (A) and (B) premises), finding 2 (:364, [X-9] / [X-10]), NIT 3 (:540; JOBS.md:1159 holds), NIT 4 (:523), observation 5 (:83, :85; see O1).
2. The example rule and X4 additions change no rule: :83 a requirement; :85 who judges identity; :229 Consequence column only; :244 non-normative §5.4; :364 T-9 inputs only; :523-532 examples only; X4 premises (SourceRecords.scala:326). "Closed content" (:528) is scoped to the example's run and cannot bind real runs; JOBS.md:943 holds.
3. Spot-derived, each matching record 147: §2 :61; C-7 (A), (B); T-9 (A)-(E); X4; X7 (main and empty candidate slot); also §2.1, §5.2, X1, X2, X3 + variant, X5 main/contrast/X-11/X-12 variants, X6, X8 + contrast, X9 + contrast, X10, the combined table; §11 d″3-d″5 premises only; :532 holds.
4. §8.3 :404 is true (zero decision runs → S2, X-2).
5. No silent merge or loss in any hunk.

## Findings

1. **MINOR, blocking. §10 preamble :434** says "while DRAFT each of these runs is refused with exactly [X-9]" for every example, variant and contrast — false for X5's X-11 variant (:458, [X-9, X-11]), X5's X-12 variant ([X-9, X-12]) and X7's empty candidate slot (:463, [X-2, X-9]). :33 has the same unqualified claim. Only §11 rule 3 (:529) has the qualifier "with no other change that refuses it". Fix: add the qualifier at :434 and :33.
2. **MINOR, blocking. "refused (X-2)" for a run with no bound candidate run is false when ≥ 2 decision entries are presented** (S1: X-2 not evaluated, :516, :521; input: k=2000 J01 plus decision entries R1, R2 → [X-1, X-9] / [X-1]). Every false sentence of this class: §8.2 :392 and heading :390; §6.1 :265; §7.4 T-3 :358 (conclusion NOT_IN_CANDIDATE_SCOPE = 0 still holds); §10 X7 :463 general clause; B-1 :37 (B-2 :43 already says "Unless X-1 holds"). The run is still refused in every case; only the cited rule is wrong. Fix: "refused (X-2, or X-1 when two or more decision-slot entries are presented; §11 evaluation scope)", or point to §11.
3. NIT: §7.1 :317 "so X-10 refuses the run" ([X-9] while DRAFT; X-10 only when no other rule holds once accepted, :519, :544); §2.1 :79 "refused by X-7" (not in S3). Point both to §11.
4. NIT: X2 :442 "(o21, d22) ACC" — the §10 preamble should say pair notation is unordered unless "stored as" is stated.
5. NIT: :32 placeholders "deliberately not valid" conflicts with rule 2(c) :528 and §2 :61 ("a valid ORCID-X"); suggest "each placeholder stands for a valid value that normalizes; distinct placeholders are distinct values unless stated".

## Observations

- **O1:** the JDK may have no public API to read `fileKey` or regular-file status from an open `FileChannel` (reviewer's knowledge, unverified); the :83 requirement and the A6/A7 "regular file on the opened handle" requirement may need OS-specific code. No fail-closed rule when `fileKey` is null; suggest "identity not determinable → does not read strictly". Worst case of a silent path-lookup fallback: inflated `duplicateDecisionsCollapsed` only. Owners: domain-engineer, hadoop-engineer, ER consult.
- **O2:** X5's X-11 variant (:458) assumes `match-decision-v2` decodes a record stored out of PairOrder; if the codec rejected it, the listing would be [X-7, X-9] / [X-7]. The codec requirement should say X-11 must be reachable (§9 #2).

**Orchestrator disposition:** the same class again — refusal claims outside §11. A10 (order `150`) closes it for the whole file: every sentence outside §11 that names a refusal ID either states the full §11 qualifier or points to the §11 evaluation scope (grep every `X-` occurrence outside §11 and report each). Findings 1-2, NITs 3-5; O1 as a proposed fail-closed rule (null or undeterminable identity → not strict) listed as an RC for the human; O2 as a codec requirement.
