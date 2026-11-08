# Record 42: code-reviewer 5A-CR-1g on `researcher-resolution-v1` — APPROVE

Stored by the orchestrator. Reviewed: sha256 `b1199d4aa193a15abd95193f66522da0f2700bccd0f4023cebd31fbab758629d` (orchestrator-verified, record 41), 429 lines, limited to `41-researcher-resolution-r6.diff`.

**Verdict: APPROVE.** No blocking finding. Four NITs.

**Orchestrator disposition.** The approved text is pinned at `b1199d4a…629d`. It stays DRAFT: X-9 refuses any run until the human decides E5, E6.1, E6.2, E7 (a1/a2) and OC-1 to OC-5 and accepts the file. NIT-1 and NIT-2 join the pre-freeze text-fix batch with the three BK2 NITs of record 25; NIT-3 and NIT-4 go to domain-engineer's `review-queue-item-v1` encoding when that contract is ordered. Test-engineer must not derive C-7 expected values from the NIT-1 sentence before it is fixed.

## Confirmation summary

- Diff chaining: 3 hunks, net 0 lines (429→429), changes at :7, :98, :99, :233; post-image matches the live file, pre-image matches the scratchpad copy; tail :405-:429 identical; no change outside the hunks.
- Finding 1 (C-7 fact, :99) closed and correct, matching the C-7 definition at :90. Input A recomputed: K1 [(openalex-author,[K3]), (orcid,[K2])], K2 [(orcid,[K1])], K3 [(openalex-author,[K1])] (`openalex-author` < `orcid` at the second byte, 0x70 < 0x72); one byte form. Input B: K1 (openalex-author, {K2,K3,K4}), K4 {K1,K2,K3}, K2 = K3 = {K1,K4}; C-5 holds on K1, K4 without firing (:88); one byte form.
- NITs 1-4 of record 36 closed (:99 respectively, consistent with :84-85; :98 aligned; :233 consistent with :229 and :267; :7 lists R4 and R6).
- Owner additions correct: "respectively" on C-4/C-5 (:87-88, :52); fired-checks pinning (equal-length strings differing in the last ASCII digit, so UnsignedUtf8 = numeric order; consistent with :80, :286).
- Owner residuals ruled NIT: C-3 position is `Int` in author-mention-v1 (SourceRecords.scala:135), deterministic under domain-engineer's codec; empty vs absent fired-checks on `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS` is a `review-queue-item-v1` schema choice.

## NITs

1. **(recommended before acceptance)** :99 "One C-7 fact therefore never repeats a namespace or a digest" is false over the whole fact: with K1={d1,o1}, K2={d2,o2}, d1/d2 ORCID-X, o1/o2 A1 (E5-B + E6.1-A), K1 = [(openalex-author,[K2]), (orcid,[K2])], so K2 appears twice. The normative clause governs the bytes, but a reader or an independent fixture could dedup across entries. Fix: "never repeats a namespace, nor a digest within one entry". Owner: entity-resolution-engineer.
2. :99 input (B) does not state that K2 and K3 are in M0 (input A does). Owner: entity-resolution-engineer.
3. :99 C-3 position byte form; optional wording "positions as copied verbatim from the bound mention line (§7.5)". Owner: entity-resolution-engineer (wording); encoding domain-engineer.
4. :99, :109 empty vs absent fired-checks on `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS`. Owner: domain-engineer (`review-queue-item-v1`).

Commands: none (Read, Grep, Glob only). Files written: none.
