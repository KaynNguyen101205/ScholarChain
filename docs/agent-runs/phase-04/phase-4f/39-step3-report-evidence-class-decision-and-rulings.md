# 4F step 3: hadoop-engineer report (summary), the human's evidence-class decision, and orchestrator rulings

## Step 3 report (order `36`)

**Status: BLOCKED-ON** the closed list. The agent's full hand-back is summarized here.

**Implemented:**
- the J01 H2 type rules;
- the label constants: `dblp-slice-v2`, PolicyVersionV1 and AcceptedPolicyVersions (DblpFieldAssembly.scala:118-126);
- the observed-label prescan in both drivers, using one shared `DblpLabelCollector` (IdentifierPipeline.scala:189), in the decision order of `24` A-6;
- F7: `foreign` in `settle`, a defaulted `beforeFinalSample` seam, and 2 tests;
- F8 and the comment;
- the scoped JOBS.md edits.

DblpJobs.scala is not edited. Nothing outside `modules/hadoop/**` was written, and the T1 files were not read.

**Gates:**

| Gate | Result | Bracket |
|---|---|---|
| s3-focused | exit=1: 762 run, 761 succeeded, 1 failed (LocalRunSupervisorSpec) | identical=yes, `90283ab6…` |
| s3-check | exit=1. Per markTestRun: contractTests 709, core 1461, core212 1461, sparkAnalytics 5 passed; hadoop 1217 with 13 failed | identical=yes, same snapshot |

Of the 13 hadoop failures:
- 12 are in the step-4 adversarial list (`22` §7 row 4): DblpFieldRules 1, IdentifierDemo 1, DblpFraming 2, DblpTrackedInputs 3, IdentifierIntegrity 1, DblpGzip 2, IdentifierSynthetic 1, DblpRepeatability 1. DblpPublicationAdversarialSpec did not fail.
- 1 is a module spec outside the list: `LocalRunSupervisorSpec.scala:237` asserts `pair.budget=5`. Under v2 the budget is 7.

**Other results:**
- J01 counters: 59 of 64, pinned by DblpCounterBudgetSpec.
- No new reject reason (17).
- DblpTypeRulesSpec runs on the raw subset with no labelled pipeline run. The agent's own expectations (32 accepted, 8 rejected, 43 mentions, and the new counters) agree with the T1 summary in `35`.

**OQ-T1-2 answer:**
- UNMAPPED_CHILD_ELEMENT counts **direct children only**: DblpRecordParser.scala:181 (`depth == 2`) and :189 at HEAD; :206 and :218 now. Pinned by DblpTypeRulesSpec:331.
- Nested text is appended to the enclosing child.
- Nested attributes still count UNMAPPED_ATTRIBUTE.
- So T1's candidate value **18** is the one consistent with the documented existing behaviour. Its provenance is "post-hoc, not independent" (`35`).

**Stale JOBS.md lines** outside A-4/B-2 (original numbering), described as false after F7: :283, :643, :832 and :1068.

## The human's evidence-class decision (2026-11-04, verbatim)

> "Approve option 1: add REAL_RAW_EXTRACT for verbatim raw DBLP records, including the tracked subset and authorized derived re-cuts. Authorize the narrow closed-list extension described here: PipelineDriver, the necessary JOBS.md entries and focused tests. Preserve existing evidence-class meanings and historical evidence. Keep downstream identifier and candidate accepted evidence classes unchanged for 4F. Record that these raw-extract runs are not validated as downstream inputs in this slice. Include the change in the required gates and final code review, then continue the already-authorized 4F work. All existing resource bounds and stop-before-stage/commit/push constraints remain."

This was asked because the frozen design did not name an evidence class for J01 runs over verbatim dump records. The existing classes, REAL_RESERIALIZED and SYNTHETIC, are both false for those runs.

**Recorded limitation:** J01 runs of class REAL_RAW_EXTRACT are **not validated as downstream inputs in 4F**. The identifier and candidate gates keep accepting exactly the evidence classes they accept today.

## Orchestrator rulings (within human order 4: "Owner repairs within that scope are authorized")

- **R-3a. LocalRunSupervisorSpec.scala:237** is added to the step-3 closed list for that one value (5 to 7). It is a direct consequence of the frozen fixture behaviour (`24` A-5: pairBudget 5 to 7), of the same kind as the module specs already on the list. It is not a scope change.
- **R-3b. JOBS.md** :283, :643, :832 and :1068 (original numbering) are added to the `24` A-4 / `26` B-2 edit places. Each is limited to making the F7/F8 status text true. That is documentation consistency for work already authorized.
- **R-3c. REAL_RAW_EXTRACT**, under the human decision above:
  - The edit places:
    - PipelineDriver (EvidenceClass);
    - JOBS.md wherever the J01 evidence classes are listed (:42, :334, and any other line that enumerates them);
    - focused tests.
  - The downstream sets must stay unchanged. If a downstream gate derives its accepted classes from `EvidenceClass.values`, it must be pinned to the explicit existing set in its own file, which is on the closed list. A test must prove that an identifier run, and a candidate run, bound to a REAL_RAW_EXTRACT J01 run is refused.
  - Historical evidence and the existing class meanings are unchanged.
