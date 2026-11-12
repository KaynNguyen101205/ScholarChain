# Record 438: entity-resolution-engineer 5A-ER-C13 — consult on domain order 435 (record 436): COMPLETE

Stored by the orchestrator. Order `437`. Check-only; no file written; no sbt; nothing under the held-out gold directory read or listed.

**Orchestrator verification (observed):** ResolutionInvariants 5ae68c67…, ResolutionInvariantScopeSpec 5e43da02… unchanged after the consult.

**Summary:** R-1 change matches record 433; the three new expected sets confirmed by the text ([T-12]; [T-10, T-12]; [T-9, T-10]); the #77 split labelled correctly. FINDING R-2 (LOW, diagnostic only, reachable only from hand-built in-memory records — core producers refuse null shapes; listing [X-10] unchanged): `authorshipsSafe` inside T-10 is wider than T-10's read set (a `Some(null)` confidence fails [T-10, T-12] where the text gives [T-12]).

**Disposition (orchestrator):** R-2 is NOT routed now. Human order 358 asks to avoid further hardening outside a demonstrated defect and to escalate only substantive items; R-2 affects only a diagnostic list on inputs no producer can emit. It is recorded for the human with the queued wording items. Next: combined code-reviewer re-review (order 439).

## Owner report (verbatim)

STATUS: COMPLETE

**Summary.** All three expected sets are confirmed by the policy text: (1) exactly [T-12], (2) exactly [T-10, T-12], (3) exactly [T-9, T-10]. The #77 split is now labelled correctly. The R-1 code change matches record 433. One answer is no: keeping `authorshipsSafe` over every line inside T-10 does not strictly match the text. It is wider than T-10's read set in two ways. This is LOW, diagnostic only, does not change the listing, and does not block code review.

OWNER: entity-resolution-engineer

WORK ORDER: 5A-ER-C13, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/437-er-consult-r1-order.txt. This was a check-only consult on domain order 435 (record 436).
- Build variants under review: `core` (Scala 3) and `core212` (Scala 2.12), which share one source set. I judged semantics only and did not compile or test either variant.
- Hashes I observed match the order:
  - ResolutionInvariants.scala 5ae68c67bd316bd9…
  - ResolutionInvariantScopeSpec.scala 5e43da02d56a03f5…
  - policy 7c7b8abdfecef00c… (DRAFT, unchanged)

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN:
- Read-only commands, all inside /home/namkhanh/ScholarChain, with no target directory searched: `cat`, `sed -n`, `awk`, `grep`, `ls`, `sha256sum`, `git status --porcelain`, and one `python3 -I -B -c` that read the policy file and printed the lines defining B-3.
- I used the Read tool on ResolutionInvariants.scala:530-829 and on the whole spec.
- I ran no sbt and no background command, used no redirection and wrote nothing. Nothing under the held-out gold directory was read or listed, and the vectors JSON was not opened.

TEST RESULTS: none run (check-only). Every finding below comes from reading the policy and the code.

VALIDATION RESULTS:

**The R-1 code change matches record 433.**
- ResolutionInvariants.scala:735-738 now checks an authorship line's `researcherId` only when `b3.contains(a.mentionId.value)`.
- The comment at :733-734 is accurate.
- T-10's other parts are unchanged: the derived-decision `sameSet` (:725-730), the `inB3` membership check (:731) and `authorshipsSafe` (:732). T-12 (:747-753) is also unchanged.

**Read sets that decide all three cases (§2.2, closed at :239).**
- Only T-10 (:213, `researcherId` only) and T-12 (:215, every member) read `authorship-v1` lines.
- Only T-9 (:212, `researcherId`, which is a decision's `rightId`) and T-10 (:213) read emitted decisions. A.2 :804 gives `rightId` as "T-9, T-10".
- B-3 is the mention universe, "exactly the `mentions` lines of the bound J01 and J02 runs" (:45). Classes exist only for "every mention of B-3" (:374). So a `mentionId` outside B-3 is no mention and has no class.
- None of the three inputs changes the completion value. By the baseline rule (:707, :711 item 1), the completion `records` are as in the baseline, so T-14 holds. This is the same reasoning as record 428 B1 for #73.

**(1) An extra authorship line outside B-3 with a non-null `researcherId` fails exactly [T-12]. Confirmed.**
- T-12 (c) applies (:488): "a written line's `mentionId` is not the `mentionId` of a mention of B-3 (extra)". §6.3 (:411) also says "and no other line".
- T-10 holds:
  - Its clauses (:486) speak of "non-MAPPED mention", "MAPPED mention" and emitted decisions. A line for no mention of B-3 meets none of them (:45, :374), as in record 428 B2 for #77.
  - d1's own line is unchanged, so (e) still holds for d1.
- No other invariant reads authorship lines.
- The spec world (:203-218) is a copy of d1's well-formed ACCEPTED line under `mnt1:`+32×f, with `authorshipsSafe` true. That matches the input.

**(2) A B-3 authorship line with a wrong `researcherId` fails exactly [T-10, T-12]. Confirmed.**
- T-10 (e) applies (:486): "a MAPPED mention's … `authorship-v1` line does not carry its recomputed researcher ID".
- T-12 (d) applies (:488): the line "differs … in … `researcherId`".
- T-9's read set (:212) does not include authorship lines. The foreign `scr1:` ID appears on no membership row, and under record 428 A that affects nothing else.

**(3) A member's derived decision with only a wrong `rightId` fails exactly [T-9, T-10]. Confirmed.**
- T-10 (d) applies (:486): "`rightId` the researcher ID as T-9 recomputes it". The `decisionId` and `inputDigest` that `derivedFor` recomputes also differ, which is still (d).
- T-9 applies through :212 and :804. As record 433 noted, :485's last sentence does not list the ID; that is wording item W-e6.
- Nothing else reads the derived decision's ID:
  - A membership row's `acceptedDecisionIds` cites DR edge records (:496, A.4 :848), so T-14 holds.
  - T-13 reads review items, not emitted decisions.
- The spec comment at :179-180 is accurate.

**Is the #77 split labelled correctly? Yes.**
- The determined test (:95-103) is named "fails T-14, not T-9 or T-10" and asserts only contains-T-14, not-T-9, not-T-10 and [X-10]. It cites :486, :490 and record 428 B2. This is exactly the determined part of record 428 B2.
- The OPEN pin (:105-114) uses the name the order asked for and has a comment explaining what changes if the human chooses the other reading.
- The scaladoc (:11-13) now limits "derived by hand" to tests not marked OPEN.
- NIT: the scaladoc's :9-10 "T-10 reads the `researcherId` of … `authorship-v1` lines in B-3" is not the whole story, because `authorshipsSafe` still reads every member of every line (see the next finding).

**Does keeping `authorshipsSafe` over every line inside T-10 match the text? No, not strictly. FINDING R-2 (LOW, diagnostic only).**
- `authorshipsSafe` (:722-723) is the D10 null-shape boundary (`authorshipNullProblems`, :116-128). It covers `workId`, `mentionId`, `provenance`, `year`, `researcherId`, `resolution` and `confidence` on every line.
- In T-10 it is wider than the text in two ways:
  - **Members.** T-10 reads only authorship `researcherId` (:213), and the read sets are closed (:239). A.3 gives `workId`/`mentionId`/`position`, `year`, `resolution`, `confidence` and `provenance` to T-12 only (:873-874, :876-878), and `researcherId` to "T-10, T-12" (:875).
  - **Lines.** For a line outside B-3, this is the same reasoning as R-1.
- What the text requires for a record its encoder refuses (:514) is only that it "fails at least one of T-9 to T-14", with "the result … decided by the invariants". T-12 already fails, because `authorshipsSafe` is one of its conjuncts. The text never requires T-10 to fail.
- Concrete effect, traced by hand and not run: ResolutionComputationSpec D10 (:545-576), a `Some(null)` confidence on d1's line, fails [T-10, T-12] in core. By the text it should fail [T-12]. That test asserts only `contains("T-12")`, so nothing pins the divergence.
- A line with a null `mentionId` cannot be placed inside or outside B-3, and the text does not decide that case. Failing it closed in T-10 is a defensible implementation choice, but it should be labelled as one.
- Reachability: only in-memory records built by hand reach this. The core producers refuse null shapes (ResolutionProducerSpec :608-612). The listing [X-10] is unchanged in every case.
- Recommendation for a later domain-engineer order, in both variants:
  - Narrow T-10's guard to "`mentionId` null (documented fail-closed choice), or a line in B-3 whose `researcherId` has a null shape". That narrowed guard still prevents the NullPointerException at :736-737.
  - Pin D10 to exactly [T-12].
  - Alternatively, keep the current behaviour and record it as an OPEN pin.
- I did not check what the reference tool does for null shapes.

ASSUMPTIONS:
- The JUnit and contractTests figures are as record 436 reports them. I did not observe them myself.
- ResolutionFixtures' `Spec()` baseline is as the spec's baseline test asserts: d1 MAPPED, d2 UNRESOLVED, and nothing fails.

RISKS:
- R-2 leaves one more diagnostic-only gap between core's `failedInvariants` and the text, for null-shape authorship inputs.
- Until W-e6 lands, the T-9 part of case (3) rests on :212 and :804 rather than on :485's prose.

MANUAL ACTION REQUIRED:
- The human decision on W-e2/W-e3 (the #77 OPEN pin) is still pending.
- The orchestrator decides whether to route R-2 to domain-engineer now or batch it after the combined review. It does not block order 438.
- W-e6 stays queued for the next ER wording pass.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: the combined code-reviewer re-review (order 438) of core (records 430 and 436) together with the reference and binding (records 426 and 434). Nothing in this consult blocks it.

Gold-set evaluation metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This was a check-only consult on diagnostic invariant scope. No evaluation was run, and no threshold, scoring or match decision changed.

Files read:
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/437-er-consult-r1-order.txt, 431-…, 427-…, 428-…, 433-…, 435-…, 436-…, and 374-/391- (grep only)
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionInvariantScopeSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionComputationSpec.scala (:545-576)
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md (:45, :204-217, :239, :374, :411, :485-490, :496, :514, :707-711, :801-815, :846-848, :873-878)