# Record 433: entity-resolution-engineer 5A-ER-C12 — consult on domain order 429's T-9/T-10 scope change (record 430): COMPLETE

Stored by the orchestrator. Order `431`. Check-only; no file written; no sbt; nothing under the held-out gold directory read or listed; vectors JSON not opened.

**Orchestrator verification (observed):** ResolutionInvariants 9a6fe839…, ResolutionModel 65636e58… unchanged after the consult.

**Summary:** the change implements record 428 D exactly (no diff possible against the untracked prior version); the guard message matches record 402; the `rightId`-only question is decided by the text (T-9/T-10 or T-10 alone) and core matches. LOW: the core #77 test name and scaladoc present the open T-1/T-6/T-7 part as settled — split into a determined assertion and a separately named OPEN pin. New FINDING R-1 (diagnostic only, pre-existing): T-10's authorship-line check is not scoped to B-3 (an extra authorship line outside B-3 with a non-null `researcherId` fails T-10 in core; by the text only T-12 should). Wording W-e6 queued.

**Routing:** R-1 and the #77 test split → domain-engineer follow-up after test-engineer order 432 releases sbt; ER consult on R-1's code before the combined code review.

## Owner report (verbatim)

STATUS: COMPLETE

**Summary.**
1. **Does it implement 428 D exactly?** Yes, and nothing more that I can see. I could not diff the change, because the file is untracked and no copy of 4dfedc4b exists.
2. **Is the #77 pin labelled clearly enough?** Only partly. The in-body comment is clear, but the test name and the spec's scaladoc are not. This is a LOW, non-blocking fix.
3. **Does the text decide the `rightId` question?** Yes, and core matches it.
4. **Does the guard message match record 402?** Yes.

I found one new item outside 428 D's scope: T-10's authorship-line check is still unscoped (FINDING R-1 below).

OWNER: entity-resolution-engineer

WORK ORDER: 5A-ER-C12, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/431-er-consult-t9-t10-scope-order.txt. Check-only consult on domain order 429 (record 430). Build variants under review: `core` (Scala 3) and `core212` (Scala 2.12), one shared source. I judged semantics only. I did not compile or test either variant.

Hashes I observed, all matching the order:
- ResolutionInvariants.scala 9a6fe8398dae…
- ResolutionModel.scala 65636e580da7…
- ResolutionInvariantScopeSpec.scala ef59e1469780…
- Policy 7c7b8abdfece… (DRAFT, unchanged)

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN:
- Read-only `cat`, `sed -n`, `grep` (with target and .variants excluded), `awk`, `cut`, `ls`, `find` (target pruned), `sha256sum`, `wc` and `git status --porcelain`/`git diff --stat`, all inside /home/namkhanh/ScholarChain.
- Read tool on the spec and on ResolutionInvariants.scala:530-831.
- No sbt, no background command, no writes, no redirection. Nothing under the held-out gold directory was read or listed, and the vectors JSON was not opened.
- One earlier `sed` printed more than the display limit, so the harness saved its output to a file under ~/.claude/projects/…/tool-results. I wrote no file myself.

TEST RESULTS: none run (check-only).

VALIDATION RESULTS:

**(1) Does the change implement record 428 D exactly, and nothing more? Yes, with one stated limit.**
- **T-9 membership check.** It now reads `inB3`, the rows whose `mentionId` is in B-3 (ResolutionInvariants.scala:692-693, :696-711). This matches 428 D.
- **T-9 decision check.** It now reads only `written.derivedDecisions.filter(d => recomputedMembers.contains(d.leftId))` (:694, :712-718).
  - `recomputedMembers` is the members of `model.researchers`. That vector holds only `ComponentStatus.Minted` components (ResolutionModel.scala:444-466). A blocked or unanchored component is not in it.
  - So "member of a recomputed researcher" equals "MAPPED mention". The excluded decisions are exactly T-10 (c) "leftId is not a MAPPED mention (extra)" (policy :486).
  - The text supports this. A.2 :802 assigns `leftId` validation to "codec type; T-10" alone, and T-9 (:485) speaks only of decisions "of its members".
- **T-10 membership `researcherId` check.** It now reads `inB3` only (:731). This matches 428 D.
- **Parts left unchanged, correctly:**
  - T-10's `sameSet` over derived decisions (:725-730) still catches (a) to (d) extras.
  - T-14's membership `sameSet` (:772-777) still catches the #77 extra.
  - T-9's `groupProblem` conjunct and in-B-3 rows are unchanged.
  - A B-3 row of a non-MAPPED mention that carries an ID still fails T-9 and T-10, as before.
- **Comment at :688-691.** It is accurate.
- **"Nothing more".**
  - I could not diff against 4dfedc4b, because the file is untracked and no stored copy exists (as in record 402).
  - The new code is confined to the two locals and the three filtered reads. That matches record 428's description of the old lines (:689-728).
  - Record 430 reports the binding run as "INDEPENDENT failure-input checks 194, mismatching 0" and "vector checks 3152, mismatching 0". Only #73 moved in the FINDING-4 pin. I take those figures from record 430 and did not observe them myself.
- **The spec's expected sets.**
  - #73 analog: exactly [T-10], listing [X-10]. This is determined by policy :486 (c)/(e), as in 428 B1.
  - #77 analog: T-9 and T-10 do not fail, and T-14 does. This is determined by :490 and 428 B2.
  - The two in-scope controls (:96-141) show that T-9 and T-10 still fire.
  - I traced the #77 set by hand:
    - T-1 fails twice over: through :597-601, and because `writtenResearcherMembers` ≠ `mintedIds`.
    - T-6 fails because the member sum is one too many.
    - T-7 fails on `keySet` ≠ B-3.
    - T-8 holds, because `ms.size >= 2` and both origins are still present.
    - The result is [T-1, T-6, T-7, T-14], which is the recommended reading.

**(2) Is the #77 pin [T-1, T-6, T-7, T-14] labelled clearly enough? Only partly. LOW, non-blocking.**
- Clear: the in-body comment at spec :91 says "T-1, T-6 and T-7 follow the reading record 428 recommends (open until the human accepts it)". Record 430 also states it.
- Not clear:
  - The test name (:64-66), which is what sbt output and failure reports show, presents T-1, T-6 and T-7 as settled: "fails T-14 (with T-1, T-6, T-7), not T-9 or T-10".
  - The scaladoc (:10-11) says "The expected sets are derived by hand from the policy text". That is not true for those three.
  - The single equality at :92 mixes the determined part with the open part. If the human picks the other reading, the whole test fails with nothing to show which part was policy-decided.
- Recommended fix for domain-engineer, in a later order and in both variants:
  - Split the test into a determined assertion: `failedInvariants` contains T-14 and contains neither T-9 nor T-10.
  - Add a separately named pin, for example "… [T-1, T-6, T-7, T-14] under the record 428 recommended reading (OPEN, pending human acceptance; W-e2/W-e3)".
  - Qualify the scaladoc to match.
- The binding spec (test-engineer, order 432) should keep the same split: INDEPENDENT for T-9, T-10 and T-14, and agreed-but-open for T-1, T-6 and T-7.

**(3) Which invariant covers a decision whose `rightId` names a researcher that no membership row carries? The text decides it, and core matches.**
- **When `leftId` is a MAPPED mention (a recomputed member):** T-9 and T-10 fail.
  - T-10 (d) applies (:486 "`rightId` the researcher ID as T-9 recomputes it"; "(d) an emitted decision differs from its recomputation in any member").
  - T-9 applies as well. Its read set names the emitted decisions' `researcherId` (:212), and A.2 :804 assigns `rightId` validation to "codec type; T-9, T-10".
- **When `leftId` is not MAPPED:** T-10 alone fails, through (c) extra and (e). T-9 holds, because the decision belongs to no member (:485).
- **Effect of no membership row carrying that ID: none.**
  - By the closed read sets (:239) and 428 A, T-1 to T-13 take researchers only from membership rows. So an ID found only in a decision's `rightId` is no researcher for T-1, T-6, T-7 or T-8.
  - T-14 reads no decisions (:217, :490).
- **Core's behaviour matches:**
  - :712-717 checks `d.rightId == id` for members only.
  - :725-730 compares every derived decision's encoded text, keyed by `leftId`.
  - T-1, T-6, T-7 and T-8 read `writtenResearcherMembers`, which is built from membership rows only (:577-580).
  - So the result is [T-9, T-10] or [T-10], as the text requires.
- **Two gaps, not defects:**
  - The core scope spec has no `rightId`-only regression. Its control at :127 changes anchor observations, not `rightId`.
  - T-9's last sentence (:485) lists only `rulesFired`, `anchorObservationIds` and `anchorGroupId` for decisions. The `rightId` check follows from :212 and :804, not from that sentence. I propose wording item W-e6: in :485, add the researcher ID (`rightId`) to what every ACCEPTED decision of a member must carry.

**(4) Does the guard message match record 402? Yes.**
- ResolutionModel.scala:296-300 reads "… decoded mention line(s) repeat a mentionId (a shared slot, which X-7 refuses, or an ID collision; the run must not compute)". That is record 402 :29's suggested wording.
- "X-7 holds" no longer appears.
- The scaladoc (:285-291) says "barring a `digest128` collision", which matches 402's residual gap.
- The substring "repeat a mentionId" is kept, and both checkers still match it: ResolutionScaleSpec.scala:303 and hadoop ResolutionPipelineSpec.scala:536.

**FINDING R-1 (new, outside 428 D, diagnostic only, not caused by this change).**
- T-10's authorship conjunct (ResolutionInvariants.scala:733) still checks every written `authorship-v1` line through `expectedId`, including lines whose `mentionId` is not in B-3.
- An extra authorship line outside B-3 that carries a non-null `researcherId` therefore fails T-10 in core.
- By the same reasoning as 428 B2, T-10 (a) to (e) speak only of mentions of B-3 and emitted decisions, so only T-12 should fail (§6.3 "and no other line").
- The reference scopes T-10 to B-3 mentions for authorship lines too (tool :3763-3772, which iterates over `mids`).
- The reference case "(o) T-12 (c) extra" (`extra_full`, tool :8380-8381) copies `authorship[0]`. Record 430 reports zero mismatches, which suggests that copy carries a null `researcherId`, or that the case does not reach the difference. I did not verify which.
- Recommendation: a domain-engineer follow-up to scope :733 to lines in B-3, with a core regression in both variants. Or the orchestrator can batch it with the 432 re-review.

ASSUMPTIONS:
- The old code is as record 428 describes it, since I could not diff.
- The binding figures are as record 430 reports them.
- X-15 runs before T-evaluation, so members of a researcher with no ID are not reachable here (ResolutionInvariants.scala:800-807).

RISKS:
- Until the #77 test is split, the human's choice on W-e2 and W-e3 could surface as an unexplained test failure.
- R-1 leaves one more diagnostic-only divergence between core and the reference.
- Before W-e6 lands, a reader of :485 alone could miss the `rightId` part of T-9.

MANUAL ACTION REQUIRED:
- The human accepts or rejects the record 428 recommendation for #77 (W-e2, W-e3).
- Queue W-e6 with W-e1 to W-e5 for the next ER wording pass.
- Route R-1 and the relabel of the #77 test to domain-engineer.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: test-engineer order 432 (reference fix and pin conversion, with a fully green `sbt check`), then a code-reviewer re-review of core and the reference together. Nothing in this consult blocks that review.

Gold-set evaluation metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This was a check-only consult on diagnostic invariant scope, with no evaluation run and no change to thresholds, scoring or match decisions.

Files read:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionModel.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionInvariantScopeSpec.scala
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py (:3755-3780, :8228-8275, :8376-8384)
- Records 402, 403, 427, 428, 429 and 430 in /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/