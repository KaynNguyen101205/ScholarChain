# Record 635: code-reviewer 5A-CR-SCORE-5: APPROVE, MS R4 (order 630)

Stored by the orchestrator. The orchestrator confirmed the reviewed MS bytes: sha256 **2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585**. LA is unchanged at **8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50**.

**Review 627 findings 1–3: all CLOSED.**
- **Finding 1:** E7 (W 43, ACCEPTED, 0.9517), E8 (W 20, band then stub, UNRESOLVED), E9 (W −15, 0.2612), E10 (W 0, CONFLICT) and E16 (W −35, 0.0812, `SIDE_ID_CONFLICT` once) re-derive from their complete inputs. The `foldedEqual` = 1 counterfactuals hold.
- **Finding 2:** the Left precedence `CANDIDATE_LABEL_MISMATCH` → `UNSUPPORTED_FEATURE_SET` → `INVALID_FEATURE_LIST` is fixed and exhaustive, and consistent across §0, §0.1 and §9.
- **Finding 3:** the queue item is a function of the decision record plus the queue RunId; `reviewItemId` depends only on the decision; one item per decision per queue run.

**Acceptance mechanics:** `PENDING-LA-ACCEPTANCE` appears only at MS:9; the LA "written against" hash is 8cb4affa…; the R4 change log is consistent with the text. "Nothing else changed" rests on the change log, not on a byte diff.

**INFO (no change requested):**
- MS:456's explanatory sentence slightly overstates the NAME rows; the examples are correct.
- MS:321's reversed-pair or self-pair refusal is not one of the three named Lefts. It is unverified whether the candidate codec already enforces pair order.

**Status:** LA (8cb4affa…) and MS (2fd7c478…) are final DRAFT bytes for the acceptance package. EV is still under a text fix (order 631). DS needs no acceptance.
