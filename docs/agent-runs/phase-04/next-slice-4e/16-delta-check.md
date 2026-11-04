# 4E delta check of 14 and 15: code-reviewer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Read-only delta check of docs/agent-runs/phase-04/next-slice-4e/14-design-addendum-1.md (amends 12) and 15-implementation-work-order.md (not authorized). Build variants: shared `modules/core` as `core` (Scala 3) and `core212` (Scala 2.12); `modules/hadoop` is Scala 3 against `core`.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: none run
VALIDATION RESULTS: All eight 13 findings are fixed in substance. The checks behind that:
- 13-1 (A-1). The J06b keys `subject␀1␀candidateId␀0` and `…␀1␀blockId` partition with the left subject, so a candidate's links land in the same part right after it, in blockId order. That order matches the blockDigest input. Keep and withhold are decided at the candidate line, so state is O(1).
- 13-2 (A-2, 15). Step 0 comes before implementation, and the ER consult review (step 3) comes before code-reviewer (step 4), as the D1 refinement requires.
- 13-3 (A-3). ConfigLoaderSpec.scala:184-195 lists `matching.blockingMaxBlockSize` among its 13 bad values. A valid new field keeps that count, and keeps the blank-values set at :218-222.
- 13-4 (A-4). 7 + 7 + 6 + 2 + 1 = 23 NOBLOCK names, and 9 + 7 + 4 + 23 + 3 = 46. J06b is 19 + 1 = 20.
- 13-5 (A-5). Within one reduce task's sorted scopes, the level reducer can write each block's membership lines before its block record. For SINGLETON and EXPANDED it writes them at scope end from the buffer. For oversize it writes buffered members at the switch, streams later ones, and writes the record (count, digest, sourceCounts) after the last member. Membership lines go out in ascending subjectId order, so the per-part merge can check count and digest. No-block lines (null blockId) are told apart and skipped.
- 13-6 (A-6). 8,192 − (2,400 + 600 + 2,300) ≈ 2.9 KB, and at about 72 B per eig1/exc1 ID that is about 38–40 IDs.
- 13-7 (A-7). Matches ExactIdentifiers.scala:1165 and :1174.
- 13-8 (A-8). Matches ConfigComponents.scala:116-124 (`private[config] def make`).
- A-9 can be resolved now. JOBS.md:37 (J01) and :505 (J02) say each published work's mentions go to `mentions`.
15 meets the order's constraints:
- it is marked NOT authorized;
- G1 and G2 stay open;
- it forbids staging, commit, push and cleanup;
- it records nothing as approved;
- it has no external-review content.
Each step's owner matches the docs/agents.md paths.
ASSUMPTIONS: none beyond the cited lines
RISKS: See finding 1.
MANUAL ACTION REQUIRED: none from me
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator fixes finding 1 in 14 or 15. The LOW findings can go into the same edit. Then I do a short delta check, or the orchestrator accepts the edit if only finding 1 changes.

VERDICT: REQUEST_CHANGES

FINDINGS

1. MEDIUM. 15 "Standing constraints" (15:43); 12 §9 regression P1 (12:518).
Evidence: 15 lists the allowed edits to accepted artifacts as "the additive edits listed in `12` §4.11 and §6, and in `14` A-3". 12 has no §4.11. Its sections are §1–§9, and §4 has no subsections. That list existed only in 06 §4.11. 12:518 likewise says "outside the listed additive edits" with no list. The P1 byte-identity proof and the "do not change accepted behavior" constraint therefore have no defined exception set.
Fix: Put the exact list in 14 (or 15). It must cover:
- `PublicationGate.scala` (one branch and the `CANDIDATE_GATE_REQUIRED` case);
- the new JOBS.md section;
- the core files in 12 §6 and 14 A-3;
- the `HadoopTestWiringSpec` list entries.
Then cite that list from 15:43 and 12:518.

2. LOW. 15 "Build variants" (15:12).
Evidence: The section says step 2b targets `core` and `core212`. But 2b writes `tests/contracts/**`, which is `contractTests`: Scala 3, test-only, against `core` (CLAUDE.md module table). It also writes standard-library Python.
Fix: State that 2b targets `contractTests` (Scala 3 against `core`) plus the Python script, and that only 2a is shared `core`/`core212` source.

3. LOW. 12 §5.2 J06a projection (12:247), with 14 A-1.
Evidence: The projection does not count `links-staged`, the links shuffled through J06b, or the published `links`. Before submission their number is bounded by Σ_b |D_b|·|O_b|, which the driver already computes.
Fix: Add link lines times the link line size, times three copies, to the projection.

4. LOW. 14 A-5.
Evidence: At-rest resolution of candidate `blockIds` and `exactGroupIds` against `blocks` and J04 is replaced by "guaranteed by construction plus tests". This is a reasonable bounded-memory trade, but it is a residual risk that is not recorded anywhere.
Fix: Add it to 12 §7 and to the JOBS.md residual risks (RR style).

5. LOW. 12 §9 and 15 step 6.
Evidence: The A-1 link paths have no adversarial cases. Missing:
- a withheld pointer-form candidate whose links must not be published;
- a link-count or digest mismatch injected through a seam;
- an orphan link.
Fix: Add these cases to §9 and 15 step 6.

6. LOW. 14 A-4 wording.
Evidence: "TOO_MANY_KEYS for the 6 families other than R1C" treats R1C, a level of R1, as a family. The total is correct, because R1's L0 and L1 give one key each.
Fix: Reword to "every family except R1, whose multi-key level R1C is governed by CONTEXT_KEY_OVERFLOW".

7. LOW, informational. 14 A-9.
Evidence: JOBS.md:37 and :505 already state that J01 and J02 write each published work's mentions to `mentions`. As written, the J05s invariant on inline authors is close to a tautology.
Fix: Make the cross-check against the J01 and J02 `mentions` line counts an unconditional INTEGRITY check, with hadoop-engineer confirming it in code.

Relevant files:
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/14-design-addendum-1.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/15-implementation-work-order.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/12-proposed-design-r1.md
/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala
````
