# Record 23: code-reviewer confirmation re-review 5A-CR-1c on `researcher-resolution-v1`

Stored by the orchestrator. Reviewed file sha256 `898da67ab0979470d980730f4b4e9590ad42e95177d972a03a535bdac993201c` (orchestrator-verified, record 22), 410 lines (reviewer).

**Verdict: REQUEST_CHANGES.** **N1–N5 closed and correct.** One new LOW (Finding 1) and three INFO. All entity-resolution-engineer. Repair order `24`.

## Confirmation summary

- N1: "fires" = "blocks" (:26, :27, :80, :88, :104, :110, :146, :270). Rerun A1/A2 under E6.2-B: in M0, C-7 does not fire; E7-A → `scc1` at rung 3 with §4.5 reporting, class MAPPED; E7-B → UNRESOLVED(`UNANCHORED_COMPONENT`). Exactly one class either way.
- N2: rerun d1 valid ORCID X, o1 checksum-invalid: o1 yields no J03 observation; C-4 does not fire; E5-B names `orcid:` from X; excluded value only in `NOT_NORMALIZED_ORCID` (:52 states this).
- N3: fields at :271 defined (sorted under UnsignedUtf8; empty at rung 3; null when not MAPPED); CLAUDE.md provenance rule met (J03 observation IDs plus `acceptedDecisionIds`; policy version; run IDs via B-5); record 02 :89 quote exact; deviation stated. Citations verified at HEAD: JOBS.md :906, :915, :918, :923, :943, :965, :975, :1013; ExactIdentifiers.scala:122-124; IdentifierCounters.scala:182-183 (wireName :134-135 → `NOT_NORMALIZED_OPENALEX_AUTHOR`, also in phase-4f/gates/s4/a11/base.identifier-demo.expected.json:70).
- N4 closed (:262). N5 closed (:246).
- Recomputed: X1 :339; X8 :366-368 (ALL 3/2/2/0/0/0/1, 1 researcher, rate 0/2; per-source DBLP 1/1/1/0/0/0/0, OpenAlex 2/1/1/0/0/0/1; contrast CONFLICT 4, rate 4/4; E6.1-B + E7-A two `scc1`, diagnostic 1); combined table unchanged (6/11, variant 8/11). All correct.
- Scope: line shifts (+7) match additions only at the N1–N5 sites; human-gated items still options (:131-153, :401-406); DRAFT (:7); X-9 refuses (:394).

## Findings

**1. LOW. T-9 (:264) checks correctness, not completeness, of the anchor provenance.** :271 defines `anchorObservationIds` as every qualifying J03 observation and `anchorGroupId` non-null whenever a G group exists, but T-9 checks only that each listed ID qualifies, the list is non-empty, and a cited group is correct. Input A: X8 (:366) with `anchorGroupId` null although the G group exists — T-9 passes. Input B: E5-B, {d1, o1} both carrying ORCID-X, only d1's observation listed — T-9 passes. Membership rows are then not checked to be byte-reproducible. Fix: T-9 requires `anchorObservationIds` = the sorted, duplicate-free set of all qualifying observations; `anchorGroupId` non-null exactly when the bound J04 has a family-G group for that namespace and value; at rung 3, empty list and null group.

**2. INFO. §9 row 9 (:319) vs :271 and :202.** :271 says each ACCEPTED AuthorMention→Researcher decision carries "the same fields"; row 9 adds only `anchorObservationIds`, leaving `anchorGroupId` implicit in `exactGroupIds`. Fix: state the mapping or list `anchorGroupId`.

**3. INFO. `rulesFired` wire form and order not fixed (:271).** In v1 it is a `Vector[String]` validated only as tokens, unordered (GraphRecords.scala:607, :692; Validation.scala:141-143). Fix: name the tokens and their order.

**4. INFO. :246 calls the new column "Optional" without saying who decides emission.** Fix: make it fixed under E6.1-B, or a human confirmation item in §12 covered by X-9.

Commands: none (Read, Grep only). Files written: none.
