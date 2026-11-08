# Record 28: code-reviewer confirmation re-review 5A-CR-1d on `researcher-resolution-v1`

Stored by the orchestrator. Reviewed file sha256 `9927b7305ae9447ccea46da3239682a3e7c28a607126d799a7cee0d16a1c8fa8` (orchestrator-verified, record 27), 410 lines.

**Verdict: REQUEST_CHANGES.** Record-23 items 1–4 closed and correct. One new LOW. Repair order `29`.

## Confirmation summary

- Item 1 (T-9 :264): group rule sound (JOBS.md:943 one G group per (namespace, value) with ≥2 distinct subjects; :946 DUPLICATE observations are distinct IDs, so their inclusion in Q is correct). Input A fails T-9 (group null though it exists); input B fails (Q has two IDs, list one); X-10 refuses (:395). Correct X1 (:339) passes under E6.1-A (Q = o11's observation, no G group) and E6.1-B + E7-A (rung 3, empty, null). Correct X8 (:366) passes (Q = o81 only; group exists via o81, o82).
- Item 2 (:319), item 3 (:271), item 4 (:246, :368) closed.
- `rulesFired` tokens valid: `Text.isToken` (Validation.scala:84-85, `MaxTokenLength` 512 at :31); `Errors.tokens` :141-143 element-wise; basis tokens match IdentityBasis wire names (WireEnums.scala:270-271), RESOLVED_CLUSTER a proposal under E7-A (:327). Status-line edit :7 not substantive.
- No other rule changed (checked by line-cite anchoring; no diff supplied). Options still options (:131-153); OC-1..OC-3 open (:401-406); DRAFT (:7); X-9 refuses (:394).

## Finding

**1. LOW. T-9 (:264), with S-4 (:121-125) and :271: no check that the ID and `rulesFired` come from the first applicable S-4 rung.** T-9 checks the ID recomputes from its anchor and rows agree, but not that the rung in `rulesFired` is the first rung applicable under the options in force, nor that the ID belongs to that rung, nor whether "the rung's" namespace comes from `rulesFired` or the ID prefix. Input: E5-B + E6.1-A, X1 with d11 also carrying ORCID-X; correct output is rung 1 `orcid:`; an output `scr1:H(OPENALEX, A<p>)` with [`S-4.2`, `SOURCE_AUTHOR_KEY`], [o11's observation], null group passes T-1..T-10, so X-10 does not refuse. Variants: under E6.1-A + E7-A a one-OpenAlex-ID component minted `scc1` with rung-3 tokens; an `scr1` ID with [`S-4.1`, `EXTERNAL_IDENTIFIER`] (forbidden by :271) — T-9 never checks tokens. Impact: IDs violating "first applicable rung wins", divergent across correct implementations, undermining T-9's byte-reproducibility claim. Fix: in T-9, recompute from the members' J03 values and the options in force which S-4 rung applies first; require `rulesFired` = exactly that rung's §7.5 pair and the ID = that rung's ID; read Q's namespace from that recomputed rung. Text-only edit inside :264. The ladder-level gap predates this repair.

Commands: none (Read, Grep, Glob only). Files written: none.
