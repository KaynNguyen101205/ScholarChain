# Record 145: code-reviewer 5A-CR-16 — A8 confirmation (record 141): REQUEST_CHANGES (examples outside §11)

Stored by the orchestrator. Order `142`. Read-only (Read, Grep); relied on the orchestrator's hashes (policy `0327c0b0…1007`, diff `f302504b…7ee1`); hunks match policy :7, :82, :133, :499, :518, :522-534; 554 lines.

## Confirmed

1. Record 137 finding 1 closed: d″1 S4 [X-7, X-9] / [X-7]; d″2 S2 [X-2, X-9] (same if `openCandidate` refuses); d″3 S4 [X-3, X-7, X-9]; d″4 [X-7, X-9]; d″5 [X-3, X-5, X-7, X-9]; d″6 [X-7, X-9] (policy :530).
2. Record 137 finding 2 closed by RC-43 (:499, :133, :518, :534); (g) S4 [X-5, X-7, X-9] / [X-5, X-7]; (g′) S4 [X-5, X-9] / [X-5]; citations SourceRecords.scala:12-13, :331-356, JOBS.md:1159 hold; :532 holds.
3. Observation 3 recorded at :82, consistent with :84.
4. §11 baseline (:522) covers every evaluated rule's §2.2 inputs; records 105 (A)-(C), 115 (E), (E′), 121 F1a-F3′, 129 (a)-(c), 133 (d), (d′), (e), (f) each re-derived to exactly one listing.
5. No silent merge or loss in the 5 hunks.

## Findings

1. **MINOR, blocking. §4.4 :196 C-7 (A), (B).** Neither states that no other M0 component carries `A1`/`A2`; (B) does not fix K4 members' ORCIDs. Inputs: (A) + K5 = {d5, o5} with o5 carrying A1 → K1's C-7 fact also lists K5's digest; (B) + an M0 component whose OpenAlex member carries A2 → C-7 fires on K3 ("K3 is minted" false); (B) with d4 ORCID-X, o4 ORCID-Y → C-4 fires on K4. Fix: no mention outside K1-K3 / K1-K4 carries A1 or A2, and none of C-1..C-4, C-6, C-8 fires on K4 (or: the listed components are all components with ≥ 2 members).
2. **MINOR, blocking. §7.4 :363 "In every case X-10 refuses the run."** While DRAFT X-10 is never evaluated (:518, :520) → [X-9]; once accepted X-10 only when no other rule holds, and the T-9 examples do not fix the rest of the run (e.g. two J01 entries → [X-2]). Fix: "with every other input as the §11 baseline, exactly [X-9] while DRAFT and [X-10] once accepted".
3. NIT: d″3, d″4, d″5 "present and not decoding" sub-case cannot arise through the gates (JOBS.md:1159) but is not marked "taken as given" (d″1, d″2, d″6, (g) are). Listing unchanged.
4. NIT: :522 first sentence fixes only what an input "does not name"; a named but partly described record (its `decisionPolicyVersion`, canonical form) is fixed only by "stated as changes". Tighten: "and every member of a named line that the input does not state is as in the baseline".
5. OBSERVATION: the `isSameFile` identity check (:84) is a lookup before the open; a hard-link swap between check and open reads a file twice (inflates `duplicateDecisionsCollapsed` only). Extend the "on the opened handle" requirement to identity (compare opened handles' file keys).
6. OBSERVATION (not in force): §5.4 :243 E5C-2 leaves premises open; a successor label must state them.
7. OBSERVATION: examples outside the swept set not checked for this class: §2 consequence example (:60), §10 X1-X10, T-9 base X8.

**Orchestrator disposition:** this is the same unstated-premise class reached through examples outside §11. A9 (order `146`) closes it for every example in the file at once: one global rule that every example anywhere in the policy is a change to the §11 baseline (including unstated members of named lines), then a sweep of every example in the file (§2, §4.4, §5.4, §7.4, §10, §11) for claims that the baseline does not make exact, plus NITs 3-4 and observation 5.
