# Record 495: entity-resolution-engineer 5A-ER-C17 — consult on the reference's A17d alignment (record 491): CONFIRMED

Stored by the orchestrator. Order `494`. Check-only; no file written; no sbt.

**Summary:** (ao′) vector and STATED item follow §11 (ao′) and §2.2 GRP (its expected block equals X8's line for line); test-engineer's F-3 choice (store only the stated listing for (ao); producer selects no group) is consistent with T-9 "pins no exact set"; A.11 Test column: recommend leaving it descriptive (it records the test plan as written; correcting one cell would be inconsistent; a full sweep re-bases every pin) and saying so in the human acceptance record — a human decision before acceptance (record 493 O-2).

## Owner report (verbatim)

## ER consult 5A-ER-C17 on the reference's A17d alignment (record 491)

All three points check out against my A17d text. None of them needs a change before acceptance.

**Inputs observed:**
- policy cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627 (equals the order; still DRAFT)
- tool 4859f957…
- vectors 5b1e47cb…
- binding spec d85b6b17…

These match records 491 and 493.

### (1) The (ao′) vector and its STATED item follow §11 (ao′) :739 and §2.2 GRP :179. Confirmed.
- **Input.** In the vectors JSON, `a17-ao-prime-repeated-group-line` (object at :320415-321774) has only one patch: `appendCopy groups[0]` onto X8. Its two family-G lines at :321407-321427 are byte-identical: `eig1:92680be1…`, openalex-author, A1801, same subjects. That is exactly the (ao′) input, "the family-G group line of (`openalex-author`, `A<q>`) twice, byte for byte". X8 binds `A<q>` to A1801.
- **Expected outputs.** I diffed the line range of its `expected` block against X8's (:41328-42280 against :320417-321369): 0 differing lines. So it has `failedInvariants` [], X8's outputs, `anchorGroupId` `eig1:92680be1…` on d81's and o81's rows, researchers 1, accepted listing [] (not refused), and `expectedDraft` [X-9] in S4. This matches :739: "one group … `anchorGroupId` is that group's ID, as in X8 … T-1 to T-14 hold … exactly [X-9] while DRAFT, and once accepted … not refused".
- **Counting.** `group_counts` (tool :3236-3253) counts distinct group IDs per (namespace, value). All three call sites use it: the producer :2698, `recompute_all` :3369 and T-9 :3880. That is §2.2 GRP :179, "counts distinct group IDs, never lines".
- **The `grp_counts_lines` control.** It encodes the reading :179 rejects, under which (ao′) becomes [X-10].
- **The STATED item (tool :7966-7974).**
  - It quotes :739 word for word.
  - Its listing fields (refusals [], S4, draft [X-9]) are the (ao′) statement.
  - "As in X8" covers `group:o81`, `group:d81` and `researchers` "1". X8's §10 text gives `anchorGroupId` = the J04 group of (openalex-author, A<q>) for {d81, o81} (:651), and the X8 `ALL` row gives researchers 1 (:652). T-9 :486 requires every written member row to carry the same `anchorGroupId`, which gives `group:d81`.
- **Stale line references (not new).** Record 491 cites X8 as ":370-371", and so does the existing x8 STATED ref at tool :7116. X8 is now at policy :649-652. This is the already-recorded "stale STATED line references" risk, and it affects no value.

### (2) F-3: storing only [X-10] for (ao), with no failedInvariants and a producer that selects no group. Consistent with the policy.
- **What the text states.** §7.4 T-9 :486 says that with two or more groups no `anchorGroupId`, null included, is the recomputation. X-10's condition holds whatever a producer writes: through T-9 when a written row carries the ID, and otherwise through T-1, T-10, T-14 (and T-7). The text also says it "pins no exact set of failing invariants for that output".
  - §11 (ao) :739 repeats this: "with no exact failing set stated for that output".
  - §11 "Failed-invariant sets" :741 says that a named "T-9 fails" in (ao) names one invariant, not the set, and that only "exactly [`T-…`] failing" states a set.
  - So the only stated values are the listing ([X-9] DRAFT, [X-10] accepted, S4). Storing exactly `{refusals [X-10], refused, state S4}` (JSON :318615-318628) stores what is stated and nothing derived.
- **Producer.** `compute_core` deletes the key when there are two or more distinct IDs (:2696-2701), so the reference writes null and picks no winner. That is "selects no group and picks no winner" (:179, :486). Null is one of the outputs the text covers ("either group ID or null"). It is internal and is never stored or judged, so it creates no unstated value.
- **Early return in `derive()` (:4137-4144).**
  - It sits after X-15 and the encoder rules, which keeps the §11 precedence (X-10 only when no other rule holds).
  - It triggers only when the T-14 recomputation marks a MAPPED (minted) component with NO_GROUP. This matches "for a minted component" and leaves CONFLICT and UNRESOLVED components alone.
- **Binding spec :1037-1057.**
  - Only for `a17-ao-two-groups` (`NoStatedFailingSet` :1257), it asserts the listing [X-10].
  - It asserts T-9 fails when a written row carries the ID. Otherwise T-9 must not fail and {T-1, T-10, T-14} must be a subset of the failures.
  - Each of those is something the text names as failing, and the spec never requires an exact set, so it does not over-pin.
  - T-7 is not required, which matches its conditional wording ("when those mentions have no membership row").
- **Comparison with the alternative.** I agree with test-engineer's reason for rejecting "write no row". Any failing set derived from a producer output the text does not state would bring back F-3's problem.

### (3) The A.11 tests column (record 493 O-2). My recommendation is to leave it as descriptive and not correct it before acceptance.
- **The column is not normative.** Appendix A :782 defines **Test** as "the independent test … *to be added* names who adds it". It records the test assignment as the text was written, not current coverage. No rule, reader or listing reads it.
- **Correcting one cell would make the column inconsistent.** The same cell (:957) already says "to be added: A17 (ao)", and that vector existed before A17d. The phrase "to be added" occurs 76 times, and many of those entries are presumably just as stale. Changing only "A17d (ao′)" would leave the rest stale.
- **A full sweep costs too much for a descriptive column.** It changes the DRAFT bytes, which means:
  - a new DRAFT hash and a re-based accepted hash;
  - re-pinning about 793 vector leaves plus the hadoop `DraftSha256` and spark pins;
  - another `sbt check` and a re-review.
- **What I suggest instead.** The human-owned acceptance record (`acceptance-researcher-resolution-v1.md`) should say that the Test column records the test plan as written, and that current coverage is in test-engineer's reference, its vectors and records 491 and 493.
- **Decision deadline.** After acceptance the bytes are frozen, so any later correction would need a successor label. If the human wants the column accurate, the decision has to be made now, as one sweep in a separate DRAFT pass. If another DRAFT pass happens before acceptance for some other reason, fold the sweep into it.

---

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C17, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/494-er-consult-a17d-reference-order.txt. Check-only, same limits as order 478. Policy DRAFT cf75487f…e627. No build variant is touched. The semantics checked are implemented in shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12), and `contractTests` binds on `core` only (D11 unchanged).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN (all read-only, inside /home/namkhanh/ScholarChain, none in the background):
- `cat` and `wc -c` on orders 494 and 478 and records 488, 491 and 493.
- `sha256sum` on the policy, the tool, the vectors and the binding spec.
- `sed -n` on policy lines 179, 486, 649-652, 739, 741, 782 and 957.
- `git grep` on the policy, the tool and the binding spec.
- Vectors JSON, never opened whole:
  - `grep -n` for vector names (line numbers and short context only);
  - `awk` line-number maps over :319000-322500 and :40000-44036;
  - `sed -n` windows :321360-321430, :321700-321774, :318612-318635, :318975-319036 and :42280-42287;
  - one `diff` of the X8 and (ao′) expected line ranges, with only the count printed (0).
- `sed -n` windows on tool lines :2688-2712, 3230-3260, 3365-3390, 3875-3905, 4090-4150, 6170-6200, 7110-7122 and 7940-7990, and on spec lines :1030-1060.
- No sbt, no writes, nothing in target directories, nothing in the held-out gold directory.
TEST RESULTS: none run (the order forbids sbt). For the run outputs I rely on record 491's owner-observed `sbt check` exit 0. Precision, recall, F1, coverage and unresolved rate: N/A. No decision run, no threshold change and no gold-set evaluation are in scope for this consult.
VALIDATION RESULTS:
- All four input hashes equal the recorded values.
- (ao′) expected equals X8 expected, with 0 differing lines.
- The (ao′) group lines are byte-identical.
- The (ao) stored expected has only refusals, refused and state.
- Points (1) and (2) are confirmed. For (3) I recommend leaving the column as descriptive.
ASSUMPTIONS:
- Reference behaviour was traced by reading code, not run.
- Record 493 says `--control` flips `DEFAULT_RULES`, so `recompute_all` follows the `grp_counts_lines` control. I took that from record 493 and did not re-trace it.
RISKS:
- The F-1 reading itself (record 488) still needs the human's acceptance and may be overruled. If it is, (ao′) and `group_counts` must be reverted together.
- Stale STATED line references (x8 ":370-371", now :649-652) remain. They are descriptive only.
- The hadoop and spark pin literals are still stale against cf75487f….
- D11: no Scala 2.12 binding. O-1 (no (ao′) regression inside core, so core212 is uncovered) stays optional for domain-engineer.
MANUAL ACTION REQUIRED: the human decides on O-2 before acceptance. I recommend leaving the column and adding the note in the acceptance record. The F-1 reading and accepted-byte SHA-256 d537eacd…fe53 also go to the human.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
1. hadoop-engineer and spark-engineer re-pin to cf75487f…, with `sbt check`.
2. The human decides O-2 and the F-1 reading.
3. Human acceptance of the d537eacd… bytes.