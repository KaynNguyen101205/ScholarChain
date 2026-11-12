# Record 486: code-reviewer 5A-CR-65 — combined review of the A17 delta: REQUEST_CHANGES

Stored by the orchestrator. Order `485`. Read-only (Read, Grep, Glob); vectors JSON read only at named lines.

**Verdict: REQUEST_CHANGES.** Every record 453 §1 decision is implemented and tested consistently, except: **F-1 (MEDIUM)** — the policy does not state what two byte-identical J04 group lines for one anchor value mean; core collapses them by group ID (one group → researcher minted, run published once accepted) while the reference counts lines (two → no group, [X-10]); ER's record 467 assumption read them as one group. **F-2 (LOW, ordered by the human)** — a stale "Proposed contracts" remains in normative §9 (:600; :582 borderline). **F-3 (NIT)** — the reference producer still picks a winning group for (ao) and stores the derived failedInvariants (not compared). Production accepted sets empty; acceptance template changes only lines 7 and 749 but must be re-based after F-1/F-2.

**Routing (orchestrator):** F-1 reading and F-2 → entity-resolution-engineer A17d wording pass (order 487; ER owns the semantics — escalate if ER judges the reading a new human-level choice); then the side the text contradicts aligns with a regression (and F-3 → test-engineer); then a narrow re-review; hadoop/spark pin literals re-pinned once at the end against the final bytes.

## Reviewer report (verbatim)

VERDICT: REQUEST_CHANGES

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-65, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/485-code-reviewer-a17-combined-order.txt. Combined review of the A17 delta against base f4771b29. Build variants: core (Scala 3) and core212 (Scala 2.12) share core's source; hadoop builds on core; sparkAnalytics builds on core212 only; contractTests builds on core only, and the D11 2.12 binding gap is recorded. Read-only.

## Summary
The code implements nearly all of the record 453 §1 decisions correctly, and the new tests discriminate. Two things block acceptance. First, the policy does not say what two byte-identical J04 group lines mean, and core and the reference handle that input differently. Second, one stale "proposed" survives in normative §9 text, which the human ordered removed. Both fixes are small, but either one changes the policy bytes, so the accepted-byte hash 7e034a19… must be recomputed after them.

## Findings

**F-1. MEDIUM, blocking. Core and the reference disagree on byte-identical group lines. The policy leaves the case open.**
- **Code:**
  - Core collapses group lines by group ID:
    - `ResolutionModel.scala:452` builds `groupIds` with `sortedStable`, which de-duplicates by value (`:156-159`). So `groupProblem` (`:77-78`) does not fire.
    - `ResolutionInvariants.scala:729`: T-9 uses `.map(_.groupId.value).distinct`.
  - The reference counts lines:
    - `tests/contracts/tools/researcher_resolution_expected.py:3211-3217` (`group_counts`) counts lines, and `:3349` and `:3863` use that count.
    - Nothing else in the reference refuses a duplicate group line. Its only GRP check is `decodes` at `:2390-2392`.
- **Policy:**
  - GRP is defined as "its J04 `groups` lines" (`researcher-resolution-v1.md:179`).
  - The T-9 rule says "two or more family-`G` groups … for one anchor value" (`:486`).
  - (ao) is defined only "with another group ID" (`:739`).
  - For candidates, A17b states that byte-identical lines count as two (`:683`). No such sentence exists for GRP.
  - In record 467 (ASSUMPTIONS) the ER reads the duplicate as one group. The reference takes the opposite reading.
- **Failure input:** X8 with its family-G (`openalex-author`, `A<q>`) group line appended a second time, byte for byte.
  - Core: no `groupProblem`. The researcher is minted with that group, T-9 recomputes the group, and the listing is empty once accepted ([X-9] while DRAFT). Outputs would be published.
  - Reference: the count is 2, so `NO_GROUP_RECOMPUTATION` applies. T-9, T-10 and T-14 fail, giving [X-10].
  - I traced this by reading the code; I did not execute it. No vector covers this input.
- **Impact:** the run is either refused or published depending on the implementation, in exactly the area the human decided ("Do not select a winner"). After acceptance, changing this needs a successor label.
- **Owners:**
  1. entity-resolution-engineer states the reading in §2.2 GRP or §7.4 T-9 (wording, like the A17b candidate sentence).
  2. Then either test-engineer (reference count and a new vector) or domain-engineer (core, both variants), whichever side the text contradicts, aligns and adds a regression.

**F-2. LOW, blocking because the human ordered it. Stale "proposed" left in §9.**
- **Where:** `researcher-resolution-v1.md:600` reads "**Proposed contracts** (domain-engineer, shared source …): `match-decision-v2` …, `researcher-membership-v1` …", and goes on to say "Their Scala is not defined here".
- **What is wrong:**
  - Core implements these contracts. The A17 status cell says so ("implemented by `domain-engineer` … `f4771b29`").
  - Diff 461 changed the very next paragraph (`:271-272`, "proposed `MatchDecisionV2Id`") but left `:600` as unchanged context.
  - Record 461 claims every remaining "proposed" is historical, but its list (lines 7, 27, 130, 354, 421, 521, 542, 596, 612, 749, 758) omits 582 and 600. `:582`, the §9 table header "Proposed `match-decision-v2` field or rule", is borderline.
- **Impact:** the human's batched instruction (remove stale "proposed" where implementation exists) is not complete, and the accepted bytes would freeze a false current-state claim.
- **Owner:** entity-resolution-engineer.

**F-3. NIT. The reference's producer still picks a winning group for (ao).**
- **Where:** `researcher_resolution_expected.py:2671-2677`. The producer dict keeps the last group line.
- **Effect:** the `a17-ao-two-groups` vector stores `failedInvariants` [T-9, T-10, T-14] derived from that choice (vectors JSON lines 318614-318620).
- **Mitigation:** the vector's description says these values are not a policy statement, and the binding compares only the listing.
- **Why it still matters:** an "independent expectations" file stores a value the text does not state, produced by a choice the human forbade.
- **Owner:** test-engineer. Either drop that field for (ao), or have the producer write no row, as core does.

## Record 453 §1, item by item (verified)

| Decision | Policy | Code |
|---|---|---|
| Q-3 | Narrowed to decision-run and resolution-run outcomes (`:542`, A17c) | Hadoop: `DecisionRunGate.scala` `repeatedJob`, inside strict read, row OUTCOME_RULE; tests for gate pass S2 and S1, copy pass, U3. Core: R10 tests. Hadoop J11 reader: confirmed through the core codec. Spark: new discriminating test against NOT_SUCCEEDED. Reference: `outcome_problem` plus R10 case. Consistent. |
| 380 choice 2 (no winner) | Holds | Core `recomputedAnchor` returns None for two or more groups, and the model-level clause was removed per record 467 option (i). That choice follows "do not silently expand T-9's read set". Open edge: F-1. |
| 380 choice 4 (literal) | Holds | Core `citedCandidate` / `x3` / `x4` and the reference `unique_candidate` agree. Tests: (an), (an′), byte-identical, WORK control. (an) also listing X-4 is still awaiting human confirmation (record 461 item 1). |
| W-e2 / W-e3, T-7 one-to-one | Holds | Core T-1 multiset of distinct member sets, T-6 counts rows, T-7 is one-to-one with B-3, T-8 counts with multiplicity; the reference matches. |
| #77 pinned to [T-1, T-6, T-7, T-14] | Holds | Pinned in core (aj); INDEPENDENT in the reference. |
| 441 F-2 | Holds | (ak) [T-6, T-7, T-14] in core and as reference failure input #125. |
| 441 F-3 | Holds | T-9 reads only rows carrying an ID plus written members' decisions. (al) and item 4 tests; W-e6 check. |
| W-5 | B-2 "Operational pre-scan" | No remaining "nothing of an unbound run is read" in the policy or JOBS.md. |
| W-6 / BC-I3-8 | Holds | Value stays true; detail is "validated nothing"; new exception-path test (throw at step (b) after (a)) plus the "accepts" branch. |
| H-1 | Holds | `hasDotElement` refuses before any open in `upstream(u)` for all five roles; four dotted forms plus a control; recording file system. |
| H-2 | Limitation recorded (`:546`) | No hardening added. |
| 402 W-b (i) | §11 operational stops named | — |
| R-2 | "Failed-invariant sets" paragraph keeps it visible | `authorshipsSafe` unchanged. |
| Gold status | `:776`: 24 real pairs, shortfall 176, held out | — |

- **Production accepted sets are empty:** hadoop `ResolutionAcceptance.scala:38` and spark `ResolutionAcceptance.scala:37`.
- **Acceptance template:** `475-policy-acceptance-a17c.diff` changes only line 7 (the status cell) and line 749 (the §12 opening paragraph). It must be re-based after F-1 and F-2.
- **Hadoop N1 strict venues decode (`CandidateSubjectJobs.scala:1096`):** this is a valid-input-preserving change authorized by 453 §3 (order 458), not by §1. Its regression and control are present.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read, Grep and Glob only (no shell). Scope: the stored diffs 461, 470, 475, 476, 481, 483 and 484, the acceptance diff 475, records 453, 461, 465, 467, 470, 471, 473, 475, 476, 480, 481, 483 and 484, and the current sources under modules/core, modules/hadoop, modules/spark, the policy and tests/contracts/tools. For the vectors JSON I read only line-count matches and lines 318614-318673.
TEST RESULTS: none run by me. I relied on the owners' and orchestrator's observed `sbt check` results in records 476, 483 and 484.
VALIDATION RESULTS: F-1 traced through core (model and T-9) and the reference by reading the code, not executed. F-2 checked against the current policy (`:600`) and diff 461 (`:269`).
ASSUMPTIONS: The working tree matches the stored diffs and hashes the orchestrator recorded.
RISKS:
- Still awaiting the human: record 461 items 1 (X-4 in (an)) and 2 (H-1 and the Scala 2.12 reader), and the record 473 H-ITEM.
- The hadoop `DraftSha256` literal is never compared with the policy file, so it can drift silently.
- (am) is bound only through the reference's transcribed J10 rule.
MANUAL ACTION REQUIRED: none from me. The orchestrator routes F-1 and F-2 to entity-resolution-engineer, F-1's alignment to test-engineer or domain-engineer, and F-3 to test-engineer, then re-bases the accepted-byte hash.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: an ER wording pass for F-1 and F-2, then the aligning owner's fix with a regression (and an ER consult), then the re-pins, then a re-review of that delta and a re-based acceptance hash for the human.