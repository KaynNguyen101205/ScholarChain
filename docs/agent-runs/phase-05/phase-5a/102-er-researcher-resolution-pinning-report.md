# Record 102: entity-resolution-engineer pinning pass 5A-ER-P2-A2 on `researcher-resolution-v1` (records 99, 100)

Stored by the orchestrator. Order `101`. **DRAFT. Not effective.** Label unchanged.

**Orchestrator verification:** pre-edit copy `c05b556f…43d8`; after `9e8022b4e49b6c47efaf36a1276ffbcd04c394b76cfab188ab0eea00b8060f00`, 434 lines; the regenerated `diff -u` equals the owner's diff (`102-researcher-resolution-a2.diff`, sha256 `4778ca1dd137caefd05f9dfac9c684dbc4e90268706e5193cbdfe07880a5ad82`; 10 hunks, −11/+14).

## All changes (owner; new-file lines)

- **C1 :7** Status/Pending (record 99 NIT 5): records the A2 pass; Pending = test-engineer derivation (done for A1, redo), code-reviewer (APPROVE for A1, pending for A2), human acceptance.
- **C2 :37** B-4 (O-3): input-side P1 enforcement pointing to X-13; T-8 stays as a check on minted researchers.
- **C3 :55** (NIT 6): zero-length suffix cannot occur in valid input (SourceRecords.scala:180, Validation.scala:117-123). Wording.
- **C4 :64** D-4 (O-2/A-3): fixes how duplicate pairs are counted.
- **C5 :103** §4.4 input (B) (NIT 4): "o4 and o5 on distinct works (so C-3 cannot fire on K4)". Wording.
- **C6 :206** §6.3 (NIT 1): tag `scholarchain.researcher-mapping-input` fixed by this label.
- **C7 :238-239** §7.3 (O-2/A-5): CONFLICT and UNRESOLVED breakdowns in every row, every entry, zeros included, fixed order.
- **C8 :243** §7.3 (O-2/A-4): source-row histograms use each researcher's total member count.
- **C9 :317** §9 #2 (NIT 3): PairOrder required only for pair decisions; the emitted AuthorMention→Researcher order is also canonical (Utf8Order.scala:132-142). Wording.
- **C10 :356** §10 X4 (O-1): precondition stated (two researchers only when each component carries exactly one OpenAlex author ID and they differ; none → UNRESOLVED(UNANCHORED_COMPONENT); one shared → C-7 makes all four CONFLICT). Wording; matches record 100's `x4-contrast-*` vectors.
- **C11 :412** §11: new row **X-13**. **C12 :414** §11: new "Refusal listing" paragraph.
- O-4: no change.

## Behavioural changes for the human (a conforming implementation now behaves differently)

- **R1 — NEW RULE X-13 `SAME_SOURCE_PAIR` (human decision needed):** the run is refused when any MENTION–MENTION decision record, **of any outcome**, links two mentions of the same source (**DBLP–DBLP or OpenAlex–OpenAlex**, by each mention line's `source`), whether or not that pair's component would be minted. Previously such a pair was caught only via T-8 when minted (X-10); an unminted one (unanchored, blocked or non-ACCEPTED) passed silently. Owner's scope choices the human may narrow: every outcome (not only ACCEPTED); OpenAlex–OpenAlex as well as DBLP–DBLP; decision records only (a same-source candidate is still caught, since D-5 needs a decision for it, else X-4).
- **R2 (A-2) refusal listing:** every rule whose condition holds is named, distinct IDs in ascending order (X-1 … X-13); X-1 = two or more decision runs or policy versions, zero decision runs = X-2 alone; X-3 and X-4 not checked when no candidate or decision run is bound; X-10 checked and listed only when no other rule holds (a run refused by any other rule is not computed). Matches test-engineer's assumption.
- **R3 (A-3):** a D-4 pair adds 1 to `duplicateDecisionsDisagreeing` and 0 to `duplicateDecisionsCollapsed`, even with a byte-identical repeat; `duplicateDecisionsCollapsed` counts D-3 pairs only (records − 1 each). Matches.
- **R4 (A-4):** DBLP and OPENALEX rows' `clusterSizeHistogram` and `maxClusterSize` use each researcher's total member count. Matches.
- **R5 (A-5):** breakdowns in every row with every entry, zeros included: CONFLICT by reason (10 tokens sorted under UnsignedUtf8), CONFLICT by check (C-1..C-8), UNRESOLVED by reason (DECISION_UNRESOLVED, then UNANCHORED_COMPONENT). Contents match; the fixed order is new but matches the tool.
- **R6 (NIT 1):** the inputDigest tag is required, not proposed. The tool already uses it.

**Owner's checks:** test-engineer selftest on the new file: 616 checks, 614 passed, 2 failed, 0 findings — the two expected failures are the policy-hash pin and the reworded X4 quote; the tool does not yet know X-13 (so two vectors, `adv-p1-violation-minted` and `adv-p1-violation-unanchored`, now disagree undetected: both should refuse with ["X-13"]). No `.scala`/`.sbt` file references this policy; sbt not run.
**Assumptions:** same-source identified by the bound mention lines' `source` (B-3); X-13 checked only when both endpoints are B-3 mentions (unknown endpoint = X-5); label kept (joins record 99 H4).
**Risks:** test-engineer re-pin required (hash, X4 quote, X-13 in `pre_refusals`, any other same-source vector); §12 :415 still says only "after code-reviewer review" (left, as ordered); record 99 NIT 2 stays with domain-engineer.

**Workspace note (orchestrator):** tracked `datasets/**` files show as modified — dataset-engineer's authorized A2 preparation (order 94), still running. The post-commit replay script refuses a modified tracked tree, so those changes must be committed or set aside before the replay is run.

NEXT: test-engineer re-pin including X-13 (order `103`) and code-reviewer review of this pass (order `104`), in parallel; then the human decides R1 and confirms R2–R6 and H1–H6.
