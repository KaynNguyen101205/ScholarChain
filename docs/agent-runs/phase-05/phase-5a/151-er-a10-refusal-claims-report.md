# Record 151: entity-resolution-engineer 5A-ER-P2-A10 — refusal claims outside §11, RC-44 (record 149)

Stored by the orchestrator. Order `150`. **DRAFT. Not effective.**

**Orchestrator verification (observed):** pre-edit copy `25c06249…c37c` (equals the required hash); after `eace17d7ceb42ff292363d2def7f3c8ee4e867fc4585ec61b4b9ff5039493e00`, 565 lines; regenerated `diff -u` body equals the owner's; diff stored as `151-researcher-resolution-a10.diff`, sha256 `31ab03194e7c0ee8c335395cf0d7b99abd99a2fb02a5f4a99cb9e000c3e9c12b`, 141 lines, 13 hunks (old -4, -29, -76, -90, -150, -262, -314, -355, -387, -410, -431, -460, -520). "DRAFT. Not effective." once. `git status -- modules tests`: only the policy and the two unchanged test-engineer files, all untracked. No sbt; no gold or packet file read.

## Changes (owner's account; pre/post line numbers)

1. **§0 new bullet "Refusal citations outside §11" (:32):** outside §11, "is refused (X-n)", "raises X-n", "X-n holds", "X-n refuses" mean only that the input meets that rule's condition, so the run is refused; §11 alone decides the listing. States the qualifier once: X-9 always listed while DRAFT; X-1 holds → S1, only X-1, X-6, X-9 evaluated; X-3, X-4, X-5, X-7, X-8, X-11, X-12, X-13 evaluated in S4 only; X-10 only in S4 when no other rule holds (never while DRAFT). A listing is stated only as "exactly [...]".
2. **Finding 1:** :33/:34 and :434/:435 — exactly [X-9] unless the example states a refusal, which then gives both listings; :435 names X5's refused variants and X7 with the empty candidate slot.
3. **Finding 2:** :37/:38, :265/:266, :358/:359, heading :390/:391, :392/:393, :463/:464 general clause → "refused (§11 evaluation scope: X-2, or X-1 instead when X-1 holds, and X-9 as well while DRAFT)". "When X-1 holds" chosen over "two or more decision entries" because X-1 also holds with one entry and two versions (F1c).
4. **NIT 3:** :79/:80 "raises X-7, which §11 evaluates in S4 only"; :317/:318 X-10 qualified.
5. **NIT 4:** §10 preamble — (a, b) is the unordered pair; stored in PairOrder unless "stored as".
6. **NIT 5:** §0 Placeholders — each placeholder a valid value of its field (ORCID/OpenAlex normalize; suffix non-empty); distinct unless stated; the §2 checksum-invalid string is not a placeholder.
7. **RC-44 (O1; rule change for the human):** listed-path rule (:85/:86) gains "Fail closed": if regular-file status or file identity of any opened listed file cannot be determined through the opened handle (e.g. null file key), Dc does not read strictly; no path-lookup fallback. Mirrored in B-2 item 1 (:39/:40), DL(e) (:93/:94), §11 baseline item (2) (:523/:524, determinability now a baseline premise). RC-25 requirement (:83/:84): the codec/gate must state how it determines identity and regular-file status from the opened handle (which attribute read; which file systems and platforms provide a file key) and fail closed.
8. **O2 (codec requirement):** §3 "Decision lines" (:153/:154) — `match-decision-v2` must decode a pair record stored out of PairOrder and its encoder keep the stored order (X-11 reachable, not X-7); §9 #2 (:413/:414) points to it.
9. Status row records A10.

**Occurrence table (owner):** every X-n outside §11's rule and scope tables listed with changed/unchanged and why (changed: :33, :37 ×2, :79, :265, :317, :358, :390, :392, :434, :463; unchanged ones are read-set citations, binding conditions, already-qualified text, S4-only rule text covered by the §0 bullet, or verified full listings). Other "refus" wording citing no X-rule (:44, :58, :60) unchanged.

**Assumptions (owner):** §0 bullet, pair notation and placeholder wording are reading conventions; O2 a codec requirement; RC-44 applies to every opened listed file. **Risks (owner):** reviewer must confirm the §0 bullet changes no rule and covers the unchanged S4-only citations (D-1, D-2, D-5, D-6, B-4, §2, §6.3, §9); **RC-44 makes strict reading platform-dependent: where the JDK gives no handle-based file key, every decision run would be unbound until domain-engineer and hadoop-engineer state a mechanism**; O2 constrains the encoder; re-pin must target `eace17d7…`; RC-39, RC-43, RC-44 need human confirmation.

**Orchestrator note:** the implementability of the "through the opened handle" requirements (A6/A7 regular-file, A9 identity, now RC-44 fail-closed) is unverified; if no JDK mechanism exists, RC-44 would make every decision run unbound. The review (order `152`) must judge this before the human is asked to accept RC-44.

NEXT: code-reviewer confirmation of the 13 hunks and occurrence table, including RC-44 implementability (order `152`); then the test-engineer re-pin (order `120`).
