# Record 450: code-reviewer 5A-CR-64 — narrow check of record 441 F-1/F-4 (record 448): APPROVE

Stored by the orchestrator. Order `449`. Read-only (Read, Grep, Glob inside tests/contracts and the record directory); vectors JSON not opened; no command run.

**Verdict: APPROVE** — F-1 and F-4 resolved. NIT-1 (test-engineer, batchable): the new selftest "listing audit modes" check is always true (counts printed, not pinned). Observation: an empty DRAFT listing can never be stated (fails closed; none exists).

## Reviewer report (verbatim)

VERDICT: APPROVE

I checked F-1 and F-4 from record 441 against record 448, and both are resolved. Nothing blocks approval. I found one NIT and one observation, neither a correctness defect.

STATUS: COMPLETE (review delivered)
OWNER: code-reviewer
WORK ORDER: 5A-CR-64, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/449-code-reviewer-accounting-order.txt
- Build variant: `contractTests` on `core` (Scala 3). The D11 gap (no Scala 2.12 binding) is still recorded and is unchanged.
- Inputs read: records 441 and 448, 448-reference-tool-te21.diff, the binding spec (:1163-1201, :1241-1382, :1507-1642, :1833-1865) and parts of the tool (greps, :5662-5681, :9528-9543).

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN:
- Read, Grep and Glob only, inside tests/contracts and the record directory. I did not run Bash, sbt or python.
- I did not open the vectors JSON at all.
- I did not recompute any hash. I relied on the orchestrator's observed hashes in record 448: spec 2751ffa7, tool 561fc812, vectors 669fdfbc unchanged.

TEST RESULTS: none run by me. The owner reports binding 1244/1244, selftest 3741/3741, `--check` matching, 25/25 controls DIFFER and `sbt check` exit 0. Record 448 says the orchestrator's own rerun is "appended below when observed", so those results are still owner-reported only.

VALIDATION RESULTS:

(1) F-1, #77 is Partial with the open-T-id gap: PASS.
- `OpenGap` (ResolutionReferenceBindingSpec.scala:1198-1201) builds "T-1, T-6, T-7 open under the policy (record 428 B.2)" from OpenUnderPolicy.
- `bindFailure` appends it to `gaps` (:1376-1381), so any OpenUnderPolicy input becomes Partial.
- ACCOUNTING pins #77 as the only OpenUnderPolicy input, with disposition `Partial(openGap.get)` (:1633-1641).

(2) Every disposition count and the 7 not-bindable labels are asserted, so drift fails: PASS.
- Vectors: `(vb, vp, vn) == (382, 157, 2)` (:1595), the full gap breakdown (:1582-1597) and NotBindableNames (:1564-1567).
- Failure inputs: `(fb, fp, fn) == (76, 42, 7)` (:1614), the breakdown: open 1, encoder 5, encoder + stand-in (e) 1, stand-in (e) 35, and the three not-bindable reasons 1/1/5 (:1600-1616).
- The exact label set #54, #111, #112, #113, #114, #116, #117 (:1617-1632).
- The three not-bindable reason strings match bindFailure's `nb` paths at :1251-1254, :1270/:1276-1278 with :1371, and :1332-1335.
- The owner's broken-copy run (1243/1 with an ACCOUNTING failure) agrees with this reading.

(3) The "failed invariants emptied" control still covers #77: PASS.
- The selection at :1838-1842 is: Bound, or a Partial whose disposition is exactly `Partial(OpenGap(...))`, with `!viaEncodeRefusal`.
- It asserts 76 + 1 = 77 inputs (:1843). Every Bound input is non-via by construction (:1380), so 77 is right.
- For #77, emptying `failedInvariants` gives `expFailed.filterNot(open) == []`. Core's set minus the open T-ids still holds T-14 (record 428: [T-14]), so the check labelled "failed invariants the policy determines …" (:1358-1362) fails. That label satisfies `startsWith("failed invariants")` (:1848), so #77 stays covered.

(4) F-4, selftest 3b tells the DRAFT and accepted listings apart: PASS.
- `qualified_listings` (diff :42-62) sorts each `exactly [...]` match by its qualifier.
- `listing_stated` (diff :64-70) compares a `draft` item, or a `refusals` item in a DRAFT-state vector, with the DRAFT listing. Every other item is compared with the accepted listing.
- `vector_mode` (diff :74-82, tool :9221) treats a vector as accepted only when `sha_form(POLICY_SHA256)` is in the expanded run's `acc`. That matches the draft_of / s2.2 ACC rule (tool :4044-4047). It also correctly treats the bare-hex and other-revision ACC vectors (tool :5668-5674) as DRAFT-state.

(5) An empty accepted listing passes only on a full statement: PASS.
- It needs `not acc` plus `empty_acc_re` (diff :38-40, :68-69).
- "not refused by X-13" and "no rule other than X-9 holds" are rejected.

(6) The 13 qualifier cases are real: PASS.
- I traced all 13 by hand through the new checker, and each gives its `expect` value.
- I also traced them through the old checker (diff :16-25). It is wrong on exactly 6: cases 1, 2, 5, 6, 10 and 11. Cases 1 and 5 are record 441's two examples. So the claim "the old checker would fail 6" holds.

(7) No expected value changed: PASS on the evidence.
- The tool diff is limited to `import re` and selftest section 3b (diff :3-154).
- `vector_mode` only reads `specs()` and `expand()`, and nothing in the diff touches generation.
- The vectors hash 669fdfbc is the orchestrator's observation, which I did not recompute.

FINDINGS:

NIT-1, the new "listing audit modes" check cannot fail. File: /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py:9264 (diff :98-100, :118-121). Owner: test-engineer.
- The loop increments exactly one `n_mode` key on every `n_full += 1`, and every key it can pick exists. So `sum(n_mode.values()) == n_full` is always true.
- Failure input: shift items between modes, for example a vector moving from accepted to DRAFT state. The figures 173 / 3 / 158 / 23 change, and the check still passes. They are printed, not pinned.
- Impact: record 448 counts this as one of the "new selftest checks", but it protects nothing.
- This is not part of F-1 or F-4 and does not block approval. The fix would be to pin the four counts. It can be batched.

OBSERVATION (not a defect; fails closed):
- `list_re` needs at least one X-id, so an empty DRAFT listing can never be stated. A future `draft` item, or a DRAFT-state `refusals` item, with `want == []` would fail selftest. It cannot pass silently. No such item exists now (0 failures).
- The qualifier reading is pattern-based, as the owner disclosed. For example, the lookahead only excludes "by", "other" and "for".

ASSUMPTIONS:
- The orchestrator's hashes in record 448 are accurate.
- The diff was made against the true 414d4e08 snapshot.
- My traces are code reading, not execution.

RISKS:
- #77's T-1, T-6 and T-7, and record 441 F-2 and F-3, are still waiting on the human's W-e2/W-e3 decision.
- The 136 stale STATED line refs remain. They are not written into the vectors.
- The orchestrator has not yet appended its own observation of the binding, selftest and control runs.

MANUAL ACTION REQUIRED:
- The orchestrator appends its observed binding, selftest, `--check` and 25-control runs to record 448.
- Optionally, route NIT-1 to test-engineer in a later batched order.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator's observed reruns for record 448, then the human decision on W-e2/W-e3.