# Record 441: code-reviewer 5A-CR-62 — combined re-review of core T-9/T-10 scope (records 430, 436) and the repaired reference and binding (records 426, 434): APPROVE

Stored by the orchestrator. Order `439`. Read-only (Read, Grep, Glob); vectors grepped only; disclosed scope deviations (read the policy file; one Glob timed out, output unused); no gold, packet, label or return file read.

**Orchestrator verification (observed, after the review):** ResolutionInvariants 5ae68c67…, ResolutionModel 65636e58…, reference tool 414d4e08…, binding spec c4d897a1… unchanged.

**Verdict: APPROVE** — record 418 resolved; core implements records 428 D and 433 R-1 exactly in shared source. Findings: F-1 (LOW, test-engineer) #77 counted "fully bound" in ACCOUNTING although T-1/T-6/T-7 are excluded from its INDEPENDENT check — true count 76 fully bound + 1 partly bound (open T-ids); dispositions not asserted. F-2, F-3 (LOW, diagnostic only, untested, no vector exercises them) further core-vs-reference failed-invariant divergences in the open W-e2 "member" area → human decision packet with R-2. F-4 (LOW) selftest 3b enforces the §0 :32 audit loosely (DRAFT vs accepted; "not refused" substring) — owner had disclosed the DRAFT limit. NIT scaladoc wording.

**Orchestrator annotation (F-1):** records 426 and 434 state failure-input accounting 77 fully / 41 partly / 7 not bindable; per this review the accurate figure is **76 fully bound, 42 partly bound (one of them #77, with T-1/T-6/T-7 open under the policy), 7 not bindable**. F-1 and F-4 → test-engineer follow-up order 442 after spark order 440 releases sbt. F-2/F-3 → human packet (not routed; no further core or reference change in this area before the human decides W-e2/W-e3).

## Reviewer report (verbatim)

VERDICT: APPROVE

None of the four findings below blocks approval, and none is a correctness or data-loss defect. Core implements record 428 D and record 433 R-1 exactly, in shared source, with no change to any public signature. Every record 418 finding is resolved or honestly recorded. The INDEPENDENT, SELF-CONSISTENCY and REFERENCE-CONSISTENCY groups are kept separate in the code. The negative controls discriminate.

Two points need action before the human return:
- **F-1 (accounting):** #77 is counted among the 77 "fully bound" failure inputs even though three of its T-ids are excluded from its INDEPENDENT check. So check (3) "nowhere counted INDEPENDENT" holds for the checks but not for the ACCOUNTING disposition.
- **F-2 and F-3 (latent disagreements):** core and the reference disagree on two failed-invariant sets that no vector tests. Both sit in the open W-e2 area, or in a tension between record 428 A and 428 D. They are diagnostic only, and the [X-10] listing agrees on both sides.

STATUS: COMPLETE (review delivered)
OWNER: code-reviewer
WORK ORDER: 5A-CR-62, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/439-code-reviewer-core-and-reference-order.txt
- Build variants: core (Scala 3) and core212 (Scala 2.12) share core's source. contractTests binds on core only (D11 2.12 gap still recorded).
- Inputs read: records 418, 426, 428, 430, 433, 434, 436, 438, the 434 diff and 434-orchestrator-controls-observed.txt.

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN: Read, Grep and Glob only. I did not run Bash or sbt.
- I grepped the vectors JSON by pattern only and never read it whole.
- I read no gold, packet, label or return file.
- Two disclosed deviations from the search scope:
  1. I read and grepped the policy /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md. I read :28-35, :477-486 and :485-486, and grepped `rulesFired|anchorObservationIds`. That file is outside modules/core and tests/contracts, and I needed it to judge checks (5) and F-2/F-3.
  2. One Glob rooted at /home/namkhanh/ScholarChain with pattern `modules/core/src/*/scala*/**/ResolutionInvariant*` timed out after 60 s with no output used. Its root may have walked target directories.

TEST RESULTS: none run by me. I relied on observed evidence:
- Record 434: binding 1244/1244; `--check` matches; 25/25 controls DIFFER with exit 1; selftest 3727/3727. I verified the control list and the exit lines in 434-orchestrator-controls-observed.txt.
- Record 436: core and core212 each 728/728; binding 1244/1244.
- Hashes are as the order states. I did not recompute them.

VALIDATION RESULTS, by check:

(1) Record 418 findings: PASS. Each is resolved as records 426 and 434 state, or recorded.
- **M-1:** gate-classified vectors are Partial. GateLog appears at spec :120-124, entryRead logs every departure from the plain path at :234-285, and finish() adds GateGap at :922. The D3 vector is no longer an unperturbed control (:1592-1601).
- **M-2:** the 125 failure inputs are bound by bindFailure (:1233-1371) and asserted at :1557.
- **M-3:** the homonymSuffix exclusion is gone, and NotBindableNames holds only the two oversize vectors (:411), asserted at :1553-1556.
- **L-1:** the STATED X-7 items are now `listed:` items.
- **L-2:** "S4 has bound runs" and "invariants on own OUT" are SELF (:1008, :1034). The CFG-DRAFT and outputs⇔completes checks are REFERENCE-CONSISTENCY (:943, :1092).
- **L-3:** ordered columns and upstreams/artifacts are compared in order (:817-856), with a reversal control at :1661 and :1690.
- **L-4:** the FINDING pins are removed. The controls are observed by the orchestrator, and the file-perturbation run is stored in record 426.
- **L-5:** R7 is cited as hadoop's rule, and selftest checks that only the two cases break R7 (tool :10196-10209).
- **NIT:** fixed (`DC_TOP = [`, tool :1881).

(2) Core implements record 428 D and 433 R-1 exactly: PASS.
- **T-9** reads `inB3` rows (:692-711) and decisions whose leftId is in `recomputedMembers` (:694, :712).
- **T-10** reads `inB3` researcherIds (:731). The authorship conjunct skips lines outside B-3 (:735-738). `authorshipsSafe &&` comes before it, so a null mentionId short-circuits and no NPE is possible.
- T-10's `sameSet`, T-12 and T-14 are unchanged.
- `failed` and `evaluate` keep their signatures.
- The code is in shared src/main/scala. The only version-specific source in core is the test-only VariantMarker.
- The ResolutionModel guard message matches record 402 (ResolutionModel.scala:286, :296-300).
- The scope spec's nine tests match records 433 and 438. The #77 split is labelled OPEN (spec :95-114).
- I could not diff against the untracked prior versions. I accept "no other behaviour change" from the code reading together with records 433 and 438.

(3) Group separation: PASS in the checks, but see F-1 for the accounting.
- #77's INDEPENDENT check compares only the T-ids outside OpenUnderPolicy (:1342-1356).
- The AGREED-OPEN test pins T-1, T-6 and T-7 on both sides and is not named INDEPENDENT (:1459-1473).
- The RECORD 428 test compares the reference with the ruling, not core with itself (:1475-1487).

(4) Accounting: arithmetic consistent, not pinned.
- 382+157+2 = 541; 114+36+6+1 = 157; 77+41+7 = 125; 35+5+1 = 41.
- The 7 not-bindable reasons match bindFailure's three nb paths (:1240-1247, :1266-1272, :1319-1327).
- Only the totals and the two not-bindable vector names are asserted. The Bound/Partial split and the failure-input not-bindable set are info lines.
- Records 434 and 436 show the orchestrator observed the pass count, not those lines. See F-1.

(5) STATED audit: PASS on counts and basis, with a weak checker (F-4).
- LISTING_BASIS has 69 keys (diff :161-229).
- LISTING_CONVERTED has 65 keys: 14 with empty lists (12 dropped and 2 re-cited) and 51 converted.
- LISTING_RECITED adds 4 entries, so 314 + 4 = 318.
- `_audit_listings` requires each key to match exactly one entry.
- The basis texts quoted are "exactly [...]" statements, per §0 :32. Treating "no rule holds" or "not refused" as the empty accepted listing rests on :34 and :718.

(6) Negative controls discriminate: PASS.
- 25/25 reference controls DIFFER, as observed. DEFAULT_RULES is not written into the vectors, so DIFFERS reflects changed expectations (tool :10265-10290).
- The in-spec controls cover listings, bytes, cells, order, completion, records, state/DRAFT/CFG, the outcome flags, and the emptied failed-invariant sets of every Bound non-(e) input, #77 included.
- No control perturbs the AGREED-OPEN pin itself. Its logic is a plain equality on both sides.

Record 438 R-2: I agree with not routing it now. It is reachable only from hand-built null-shape records, and the listing is unchanged. ResolutionComputationSpec D10 asserts only contains("T-12"), so nothing pins the divergence. Keep it recorded for the human.

FINDINGS:

**F-1 — Low. #77 is counted "fully bound" in ACCOUNTING although T-1, T-6 and T-7 are excluded from its INDEPENDENT check.** Owner: test-engineer. Interim: orchestrator annotation of the stored evidence.
- Where: ResolutionReferenceBindingSpec.scala:1366-1370. The gaps come only from `encoderRefuses` and `via` and ignore OpenUnderPolicy. The figure "77 fully bound" appears in records 426 and 434.
- Failure input: failure input "(z) T-14 extra: a membership row for a mentionId outside B-3" (base x1) gets disposition Bound.
- Impact: the human-facing count says 77 failure inputs are fully, independently bound. The true count is 76 plus one partly bound with gap "T-1, T-6, T-7 open under the policy (record 428 B.2)". That contradicts check (3)'s "nowhere counted INDEPENDENT" at the accounting level.
- Fix: make OpenUnderPolicy entries Partial with that gap. In the same order, assert the dispositions and the failure-input not-bindable labels, so that drift fails instead of printing.

**F-2 — Low, diagnostic only, untested. Core and the reference disagree on T-6 for a duplicated in-B-3 membership row.** Owner: entity-resolution-engineer, as part of W-e2; then test-engineer adds the failure input.
- Failure input: x1 with a second, byte-equal copy of d1's MAPPED membership row.
- Core gives [T-7, T-14]: `writtenResearcherMembers` is a Map to Set, so T-6 sums distinct mentions (ResolutionInvariants.scala:577-580, :641-645).
- The reference gives [T-6, T-7, T-14]: T-6 sums the row lists from `members_by_rid` (tool :3630-3635, :3730). T-1 holds there, because `usort` dedupes (:237-239, :3674).
- Policy :482, "Sum over researchers of member counts", leaves "member" undefined. Record 428's recommendation, "members are the rows carrying the ID", favours the reference.
- No failure input covers this. I grepped the vectors' descriptions for "duplicate" and "membership row": none duplicates a membership row.
- Impact: the human's W-e2 decision would settle #77 but leave this case silently divergent.

**F-3 — Low, diagnostic only, untested. Record 428 A and 428 D give different T-9 sets for a MAPPED mention whose row is written as a codec-valid non-MAPPED row.** Owner: entity-resolution-engineer to rule; then domain-engineer or test-engineer.
- Failure input: x1 with d1's membership row written as UNRESOLVED, with researcherId, rulesFired and the anchor fields null. The codec accepts this (ResolutionRecords.scala:312-332).
- Core (428 D, B-3 rows) gives [T-1, T-6, T-8, T-9, T-10, T-14]. The `inB3` row has `got` None while `anchorOf(d1)` is Some (:696-711).
- The reference (428 A, members are rows carrying the ID) gives [T-1, T-6, T-8, T-10, T-14]. Its T-9 visits only rows in `out_by` and decisions whose leftId is a written member (tool :3754-3775).
- Policy :485 says "every member row of one researcher", and A.4 :850 says "null outside MAPPED … codec; T-9". Neither decides it.
- No failure input changes a class (descriptions grepped).
- Impact: a second diagnostic divergence in the same area as #77.

**F-4 — Low. Selftest section 3b enforces the §0 :32 audit only loosely.** Owner: test-engineer. Can be batched.
- Where: tool diff :409-418, `listing_stated`.
- It does not tell the DRAFT list from the accepted list. For example, `("refusals", ["X-2", "X-9"])` against "S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted" passes 3b.
- For an empty listing it accepts any "not refused" substring. For example, "is not refused by X-13" passes.
- Impact: section 4's derivation check still catches a wrong value, so no expectation is at risk. But "3b enforces the audit" overstates what it checks.
- The owner disclosed the DRAFT/accepted limit in record 434, along with the stale ref line numbers. That counts as recorded.

NIT: the scope spec scaladoc :9-10 still says T-10 reads only `researcherId` "in B-3". `authorshipsSafe` reads every line (record 438 NIT). It is still open and harmless.

ASSUMPTIONS:
- The orchestrator's observations and hashes in records 434 and 436 are accurate.
- The traces in F-2 and F-3 are from reading the code, not from running it.
- The x1 world matches the scope-spec world: d1 is DBLP, o1 is OpenAlex, A1 comes from o1's observation.

RISKS:
- D11 (no 2.12 binding), the transcribed gate model and stand-in (e) remain. Stand-in (e) covers 36 inputs, compared on the listing only.
- #77's T-1, T-6 and T-7, and F-2/F-3, depend on the human's W-e2/W-e3 decision.
- The accounting figures are owner-observed only.

MANUAL ACTION REQUIRED:
- The orchestrator annotates the stored evidence: failure inputs are 76 fully bound plus #77 partly bound (open T-ids), per F-1.
- Add F-2 and F-3 to the W-e2/W-e3 human decision packet, with R-2.
- Route F-1 (with the disposition assertions) and F-4 to test-engineer in a later order. Route F-2 and F-3 to entity-resolution-engineer before any further core or reference change in this area.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the human decision on W-e2/W-e3 (now also covering F-2 and F-3), then the follow-up test-engineer order for F-1 and F-4.