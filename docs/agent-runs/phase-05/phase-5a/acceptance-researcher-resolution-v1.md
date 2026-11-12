# Human acceptance record: `researcher-resolution-v1`

Fixed acceptance-record path from record 501 §2. Assembled by the orchestrator from human order 556 §2 (record 556, verbatim there). Human-owned evidence.

## Accepted bytes

- **Policy:** `modules/entity-resolution/policy/researcher-resolution-v1.md`.
- **Accepted SHA-256:** **`d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`**.
- **Exact bytes:** the final DRAFT `cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627` with exactly two lines changed: the status cell (line 7) and §12's opening sentence (line 749). This is the template `488-policy-acceptance-a17d.diff`.
- **Orchestrator reproduction before acceptance (2026-11-11):**
  - The template's two "before" lines equal the current DRAFT lines 7 and 749 byte for byte.
  - Replacing only those two lines gives SHA-256 d537eacd…, equal to the accepted value.
  - The new status line cites this record's path.

## Human decisions (order 556 §2)

Record 501 §2 readings, confirmed:
1. The duplicate-candidate case lists X-4 alongside X-3.
2. H-1 applies to readers reopening upstream runs.
3. T-9 keeps its closed read set in example (ao), while the other required invariants refuse the run.
4. Byte-identical group lines count as one distinct group.
5. The repeated-job-name rule covers decision-run and resolution-run outcomes.

**Appendix A "Test" column:** it stays as the historical, descriptive test plan. Actual completion evidence comes from the test and review records, not from the "to be added" cells.

## Evidence the acceptance relies on

- Record 501's implementation, independent binding, negative controls and review evidence.
- Base implementation commit `f4771b29d61f7a14d4fd60b98971f00265a47e19`.
- The A17 delta listed in record 499 (`499-a17-implementation-provenance.paths.txt`).
- Reviews 486 → 493 APPROVE; ER consults 467, 473, 480 and 495; reference binding and negative controls in records 484 and 491.

## Consequences (routing per order 556 §2)

- **entity-resolution-engineer:** applies the status edit. The resulting file must hash d537eacd….
- **hadoop-engineer (`ResolutionAcceptance.Production`) and spark-engineer (Scala 2.12 reader's accepted set):** add exactly d537eacd… to ACC.
- **test-engineer:** re-pins the reference.
- **Every owner:** DRAFT and unaccepted-hash refusal regressions keep working against a pinned DRAFT fixture (cf75487f… bytes), not against the live policy file.
- **Scope:** acceptance of `researcher-resolution-v1` does not accept any scoring policy. The label makes no pairwise decision (§0 "Use"). A real decision run still needs the separate scoring-policy decision.
