# Record 846: entity-resolution-engineer consult (order 845): CONSULT-APPROVE on the unwired DRAFT core code

Stored by the orchestrator. The report is condensed here. The consult was read-only: no sbt run, no write, and no forbidden path opened.

The owner verified the hashes of both D5 specs and of all eight files in record 844, and confirmed that those eight files are the only untracked files under `modules/core`. It checked the code against the D5 text directly, not as a diff from D4.

## Findings

**A. EI-v2 normalizer.** It matches §1 and §2. In detail:

- The character refusal applies to the four new namespaces only. The v1 namespaces are delegated unchanged.
- Steps run in this order: character refusal, then grammar, then the 512-unit and `isToken` check on the normalized form.
- URL form and host selection: matching is ASCII case-insensitive. Path literals are case-sensitive, and reserved segments are matched case-insensitively.
- The arXiv, Semantic Scholar and repository-URL grammars match.
- K1 and FP1–FP7 match.
- Counter names match v1's `IdentifierCounters.notNormalized` rule.

**B. Router.** It matches §4:

- Step 1 is conditioned on v1 `normalize(doi, u)`.
- 1a, 1b and 1c match. Step 1c observes `doi` only from DBLP links and dedicated fields.
- The fall-through, steps 2–5, the three outcome partitions and the ten counter names all match.
- `viaDoiRoute` equals D5's definition of "origin namespace `doi`".

**C. CF3.** It matches the spec:

- the CODE kind;
- RNS and OWN, under PC-45 and PC-47;
- RF, under PC-37 and PC-44;
- CB;
- comparability, and the PC-46 rule applied before presence;
- PC-39 precedence;
- SC and K, where K3 goes through `BlockingText.name`;
- §7 validation;
- the 29- and 32-entry catalogs.

**D. Vectors** are tested at the level the spec states:

- **EI:** A1–A37, R1–R25, S1–S14, the core part of S15, G1–G39 in both contexts, and FP1–FP7.
- **CF3:** §9.1, §9.1a, T1–T16, M1–M7, Q1–Q6, C1–C7, RE1–RE4, the core parts of RE5 and RE6, and the §4.1 invariants.

**E. Rulings.** All eleven implementer assumptions are ACCEPTED:

- Record 832 items 1–6.
- Record 844 items 1–6.
- The S15, RE5/RE6 and R8/R10/R20–R22 scope notes.

Four of the acceptances carry conditions for adoption (record 832 items 4, 5 and 6, and record 844 item 3):

- the references flag must come from the bound slice label;
- J05s fills K6 and MENTION K5;
- `compute` accepts only the (blocking-key-v3, candidate-features-v3) pairing;
- J03 handles nulls before routing.

**F. Notes.** None of them blocks.

- **N1 (spec wording, owner's artifact):** EI §12 should state S15's test level, the same way D5 did for RE5–RE7. No code change.
- **N2 (optional test):** assert `viaDoiRoute` in R8's test.
- **N3 (optional):** a symmetry between `referenceSet` and `citerSets`.
- **N4 and N5 (adoption):** update the cited revision in the file headers, and carry the conditions in E into the adopting work orders.
- **N6 (optional wording):** EI §2.2 could say "URL (both contexts)".

No precision, recall or F1 figure applies. This is a consult on unwired DRAFT code, and no gold set or label was used.

**Next gate:** code-reviewer (order 849), then the final full `sbt check`. The orchestrator carries N1 and N4–N5 into the return as pre-acceptance and adoption items. They are not changed under order 805.
