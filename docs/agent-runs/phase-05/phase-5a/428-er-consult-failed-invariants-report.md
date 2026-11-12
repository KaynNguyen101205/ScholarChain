# Record 428: entity-resolution-engineer 5A-ER-C11 — policy reading on record 426 FINDING-4 (failed-invariant sets)

Stored by the orchestrator. Order `427`. Check-only; no file written; no sbt; vectors JSON not opened; nothing under the held-out gold directory read or listed.

**Orchestrator verification (observed):** policy 7c7b8abd…, ResolutionInvariants 4dfedc4b…, reference tool f0797b1f… unchanged after the reading.

**Ruling (owner):** closed read sets (:239) and A.8 (no member list on `researcher-v1`) mean T-1..T-13 take researchers from membership rows only. #73 exactly [T-10] — core wrong (T-9 over-scoped); #83, #84, #109, #120 exactly [T-14] — reference wrong; #77 T-14 fails and T-9/T-10 hold (core wrong for those two), T-1/T-6/T-7 open (ER recommends the reading both sides already use: [T-1, T-6, T-7, T-14]; human to accept with the DRAFT). `failedInvariants` is diagnostic only (no reader rule; listing [X-10] agrees everywhere). Wording W-e1..W-e5 queued.

**Routing (orchestrator):** this is a demonstrated (diagnostic-only) defect in core → domain-engineer order 429 (T-9/T-10 scope; both variants), ER consult before code review; then test-engineer order for the reference fix and regeneration; #77's T-1/T-6/T-7 stay pinned as agreed-but-open; then code-reviewer re-review of core and reference together.

## Owner report (verbatim)

STATUS: COMPLETE

**Summary.** The policy settles five of the six cases outright and #77 in part.

| Case | Exact failing set | Wrong side |
|---|---|---|
| #73 | [T-10] | core (domain-engineer) |
| #83 | [T-14] | reference (test-engineer) |
| #84 | [T-14] | reference (test-engineer) |
| #109 | [T-14] | reference (test-engineer) |
| #120 | [T-14] | reference (test-engineer) |
| #77 | T-14 fails, T-9 and T-10 hold; T-1, T-6 and T-7 are open | core, for T-9 and T-10 |

`failedInvariants` is diagnostic only. No reader rule reads it, and no listing depends on it. The [X-10] listing agrees on both sides in every case.

OWNER: entity-resolution-engineer

WORK ORDER: 5A-ER-C11, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/427-er-consult-failed-invariants-order.txt. This was a check-only policy reading of record 426 FINDING-4.
- Policy: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md, sha256 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6 (DRAFT, matches the order).
- Core: ResolutionInvariants.scala 4dfedc4b…
- Reference: tool f0797b1f…

All three hashes were the same before and after the reading.

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN:
- Read-only `sed -n`, `grep`, `wc`, `ls`, `sha256sum` and `git status --porcelain`, all inside /home/namkhanh/ScholarChain, with no search of target directories.
- One `python3 -I -B -c` that read the policy file and printed the lines matching given phrases.
- No sbt, no background command, no redirection, no writes.
- I did not open the vectors JSON, and I read or listed nothing under the held-out gold directory.

TEST RESULTS: none run (check-only order).

VALIDATION RESULTS (policy line numbers):

**A. The text that decides most cases: closed read sets**
- OUT is defined at :182 and lists "`researcher-v1` rows" by name.
- The read-set table names `researcher-v1` rows only for T-14 (:217) and X-15 (:231).
- T-1 (:205), T-2 and T-6 (:206), T-7 (:210), T-8 (:211), T-9 (:212) and T-10 (:213) read membership rows and emitted decisions. They speak of "researchers' member counts" and "researchers' members", but they never name `researcher-v1` rows.
- :239 "Closed": "No rule reads … any member of the artifacts above that is not named for it". X-10 reads "What T-1 to T-14 read" (:226).
- A `researcher-v1` row has no member list (A.8, :898-910). The only place a researcher's members are recorded is the membership row's `researcherId` (A.4).
- So for T-1 to T-13, a researcher is a `researcherId` carried by membership rows, and its members are the rows that carry it. Core models exactly this (`writtenResearcherMembers`, ResolutionInvariants.scala:576-579). The reference instead iterates `out["researchers"]` in T-1, T-6, T-8 and T-9 (tool :3651-3654, :3708-3710, :3725-3728, :3733).
- Consequence: an input that changes only `researcher-v1` rows can fail only T-14.

**B. Per case**

1. **#73: an extra derived decision for a non-MAPPED mention. Determined: exactly [T-10]. Core is wrong (domain-engineer).**
   - T-10 (:486) names this case twice: (c) "an emitted decision's `leftId` is not a MAPPED mention (extra)", and (e) "a non-MAPPED mention has a `researcherId` in any output".
   - T-9 (:485) checks each researcher's rung, ID and anchor provenance, and only the decisions "of its members". The extra decision belongs to no member, and it carries R's correct ID and anchor fields. Nothing in T-9 fails.
   - Core's T-9 (:707-712) requires every emitted decision's `leftId` to have a recomputed researcher. That is T-10's (c) and (e), not T-9's.
   - The 426 lean is confirmed. T-14 holds because the input names no completion change (:710 item 1).

2. **#77: an extra membership row outside B-3 (x1: a copy of a MAPPED row with `mentionId` `mnt1:f…f`). Partly determined.**
   - T-14 fails: (:490) "a written membership row's `mentionId` is no mention of B-3 (extra)".
   - **T-9 and T-10 hold under every reading, so core is wrong (domain-engineer).**
     - T-9's anchor fields on the extra row equal R's.
     - Q (:485) is built from observations "whose subject is a member". No observation has subject `mnt1:f…f`, so Q and the rung are unchanged.
     - T-10's conditions (:486 (a) to (e)) all speak of mentions of B-3 or of emitted decisions. A row for no mention meets none of them.
     - Core fails T-9 because of `b3.get(row.mentionId).exists` (:689-706), and T-10 because of `expectedId` (:713-728) on a row outside B-3. Both are T-14's "extra" condition, not T-9 or T-10.
   - **T-1, T-6 and T-7 are open** (both sides list all three).
     - T-1 (:477, "The members of each researcher are exactly the members of one minted component") and T-6 (:482) depend on whether a row outside B-3 counts as a researcher's member. The T-8 read set "their `source` (run of origin, ML)" (:211) hints that members are ML mentions. Neither T-1 nor T-6 defines the term.
     - T-7 (:483), "Each mention has exactly one membership row", taken literally still holds when a row exists for a non-mention.
   - **Whose decision:** entity-resolution-engineer, through a policy wording pass, accepted with the DRAFT by the human.
   - **Recommendation:** adopt the reading both implementations already use:
     - members are the rows carrying the ID, outside B-3 included;
     - T-7 is one-to-one (no row for a non-mention);
     - so #77 = [T-1, T-6, T-7, T-14]. That needs no code change beyond core's T-9 and T-10 fix.
     - Support: A.4 assigns `mentionId` validation to T-7 (:841), and §7.5 says "One row per mention of B-3" (:494).

3. **#83: duplicate researcher rows. Determined: [T-14]. Reference is wrong (test-engineer).**
   - T-14 (:490): "two researcher rows one `researcherId` (duplicate)".
   - The membership rows are unchanged, so under A, T-1 and T-6 hold.

4. **#84: an extra researcher row with no recomputed researcher. Determined: [T-14]. Reference is wrong (test-engineer).**
   - T-14 (:490): "a written researcher row's `researcherId` is no recomputed researcher (extra)".
   - The reference's T-1, T-8 and T-9 read a `researcher-v1` row that their read sets (:205, :211, :212) do not name.
   - The 426 lean ("core incomplete") is not upheld. T-8's read set gives OUT researchers' members, and a `researcher-v1` row has none.

5. **#109 and #120: the computed researcher row is missing or cannot be built. Determined: [T-14]. Reference is wrong (test-engineer).**
   - (ah) (:734) states "T-14 fails".
   - X-10 (:687) and JOBS.md :1791 make an encode refusal a difference from the recomputation. Only T-14 reads `researcher-v1` rows.
   - The membership rows still carry R with {d11, o11} = the minted component, so T-1 and T-6 hold under A.
   - (ah) alone does not say "only". The exactness comes from A, not from (ah).

**C. Is `failedInvariants` part of any reader rule?** No, it is diagnostic only.
- It is a member of `resolution-run-outcome-v1`. Its member set belongs to hadoop-engineer (JOBS.md :1843, row 12).
- J11 writes it (JOBS.md :1791). The codec checks only its form and R6, "non-empty exactly when `policyRefusals` is `["X-10"]`" (ResolutionRunOutcome.scala:84-96).
- The readers accept only a succeeded outcome (:535 item (3)), and that has `failedInvariants` [] (R2).
- §11 listings are X-IDs only, and X-10 holds "whichever invariants fail" (:730).
- Its value is still fixed by §7.4 wherever §7.4 decides the case. So a wrong set is a diagnostic defect, not a listing defect.

**D. Required changes, not applied**
- **domain-engineer (core, shared source for `core` and `core212`):**
  - Limit T-9's membership-row check to rows whose `mentionId` is in B-3, and its decision check to decisions whose `leftId` is a member of a recomputed researcher.
  - Limit T-10's membership-row `researcherId` check to rows in B-3.
  - Extras outside those scopes stay with T-10 (c)/(e) and T-14.
  - Effect: #73 → [T-10], #77 → [T-1, T-6, T-7, T-14] under the recommendation.
  - Not checked here: which invariant should cover a decision whose `rightId` names a researcher that no membership row carries.
- **test-engineer (reference):**
  - T-1, T-6, T-8 and T-9 must take researchers from membership rows only, not from `out["researchers"]`.
  - Effect: #83, #84, #109 and #120 → [T-14].
  - The comment at tool :3707 already says "the membership rows that carry its ID", but the code does otherwise.
  - List every other failure input whose set moves.

**E. Wording items (separate; for the next ER policy pass with W-a to W-d)**
- W-e1, :205/:206/:211/:212: state that for T-1 to T-13 a researcher is a `researcherId` carried by membership rows, and that `researcher-v1` rows are read by T-14 and X-15 only. Also add the table class columns and `mentions` to T-1's read set. T-1 reads them (:477), but :205 omits them.
- W-e2, :477/:482: define "member" of a researcher (the rows carrying the ID, outside B-3 included, or mentions of B-3 only).
- W-e3, :483 T-7: state whether a membership row whose `mentionId` is not in B-3 fails T-7 or only T-14.
- W-e4, §11 near :730: state that `failedInvariants` lists every T that fails as §7.4 states it, that no reader reads it, and that an input naming one invariant ("T-14 fails", (ah) :734; the "(T-10)" and "(T-14)" asides in (z) :732) names one failing invariant, not the set. This parallels §0 :32 for listings.
- W-e5: optionally state #73 as a failure input: exactly [T-10] failing, [X-10] once accepted.

ASSUMPTIONS:
- I take the six inputs as tool f0797b1f builds them (:8513-8540, :8605-8655): `extra_derived`, `extra_membership`, `dup_researcher`, `extra_researcher`, `drop_researcher` and `researcher_name_is_anchor`.
- I take the (reference, core) sets as record 426 pins them. I did not open the vectors JSON.
- For #120, I take it that core counts the unbuildable row as an encode refusal of RESEARCHERS. That is what the order's "computed researcher row missing" says.

RISKS:
- Low for #73, #83, #84, #109 and #120. These rest on the closed read sets (:239) and on A.8 having no members field. Until W-e1 lands, a reader of :206/:211 alone could still read "researchers" as `researcher-v1` rows.
- #77's T-1, T-6 and T-7 stay open. The binding spec should keep them pinned as agreed-but-open, not INDEPENDENT.
- The 7 stand-in (e) cases (#10, #11, #34, #86, #87, #91, #92: an unencodable table read as no table) raise the same kind of question, which invariants an encode refusal fails. This reading does not decide them.

MANUAL ACTION REQUIRED:
- Route a domain-engineer order for the core T-9 and T-10 scope fix, with an entity-resolution-engineer consult before code-reviewer (docs/agents.md refinements).
- Route a test-engineer order for the reference T-1/T-6/T-8/T-9 fix, a regeneration, `--check`, selftest and all controls. The FINDING-4 pins for #73, #83, #84, #109, #120 and #77's T-9/T-10 should become INDEPENDENT checks.
- The human decides whether to queue W-e1 to W-e5 and accepts the recommendation for #77.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: the domain-engineer and test-engineer corrections, then the code-reviewer re-review (order 428). The orchestrator observes `sbt check` and the reference selftest and controls.

Gold-set evaluation metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This was a check-only policy reading. No evaluation was run, and no thresholds changed.

Files read: the policy (:31-34, :45, :166-239, :475-500, :516, :535, :541, :617, :687, :707-716, :728-734, :795-852, :898-910); /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala (:1-200, :534-826); /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRunOutcome.scala (:60-110); /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md (:1785-1795, :1843, :1858); /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py (:3595-3780, :8480-8660); records 419, 421 and 426 in /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/.