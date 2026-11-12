# Record 461: entity-resolution-engineer 5A-ER-P2-A17 — final DRAFT policy pass (human order 453 §1): COMPLETE

Stored by the orchestrator. Order `455`. Policy file only; DRAFT; ACC empty; acceptance edit not applied.

**Orchestrator verification (observed):** policy **b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87** (962 lines, 413,571 bytes; was 7c7b8abd… = commit f4771b29), status still "DRAFT. Not effective."; `git diff --stat` 1 file, +68/−58; diff stored as `461-researcher-resolution-a17.diff` (429 lines); snapshot in the session scratchpad. Acceptance edit re-based on the A17 bytes with the fixed proposed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`: applied by the orchestrator to a scratch copy, each OLD once, only lines 7 and 749 change, resulting accepted-byte SHA-256 **62dd0a20a5222c1fac69f37bb52b8dacbc8f7140057df6fac4fdb334ff9da0df** (equal to the owner's); diff stored as `461-policy-acceptance-a17.diff`. Not for ACC until the human approves those exact bytes; it changes again if any later pass touches the policy.

**Owner's items needing confirmation:** (1) (an) lists X-4 with X-3 (the literal "cites" leaves both duplicate candidates uncited); (2) H-1 applies to readers that re-open upstreams — the Scala 2.12 reader re-opens none (inside the accepted D8 difference). The orchestrator proceeds on these readings (both follow from the decisions as written) and reports them to the human.

**Routing:** domain-engineer (X-3/X-4 literal; T-1, T-6, T-9 per the new text; confirm (ao) and R10) → hadoop-engineer (J10 distinct job names; H-1 pre-open refusal all five roles; W-6 exception-path test; JOBS.md; plus NIT-3 order 458) → spark-engineer (verify the Scala 2.12 reader on a repeated job name) → test-engineer (re-derive (g″), (ai)-(ao); reference fixes; #77 to INDEPENDENT; re-pin; controls) → one combined code review. Each code change gets an ER consult.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-A17, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/455-er-a17-policy-pass-order.txt (human order 453 §1)

## Summary
I applied the A17 pass to /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md. Status stays DRAFT, ACC stays empty, and I did not apply the acceptance edit.
- Starting SHA-256: 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6. I checked it first, and it matches `git show f4771b29:` of the same path.
- **New DRAFT SHA-256: b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87.** 962 lines, 413,571 bytes, LF only, ends in a newline. Diff is 1 file, about 68 lines added and 58 removed.
- Every remaining use of "proposed" is historical narrative (lines 7, 27, 130, 354, 421, 521, 542, 596, 612, 749, 758).

## Normative changes (section: old meaning → new meaning)

**Q-3 (§7.6 "Outcome-codec requirements"; new failure input §11 (am); A.3 Test cell)**
- Old: whether the outcome read (o) refuses a J10 outcome with a repeated job name was "not decided by this file".
- New: in any outcome a rule or reader reads, two `jobs` elements with one `job` value (equal strings) make the outcome invalid. It is an outcome that cannot be read, never one judged by its outcome-rule states.
- **J10 (decision run):** J10's Hadoop-local outcome rule includes, as part of reading strictly, that no two `jobs` elements share a `job` value. Row (o) "the bytes fail the outcome rule" applies. In the gate pass, Dc is not strict and contributes nothing to X-1, so X-2 holds: S2, exactly [X-2, X-9] while DRAFT and [X-2] once accepted, or S1 when X-1 holds on other entries. In the copy pass and at U3 it is an operational stop.
- **J11 (resolution run):** it is the shared codec's R10. Both `ResolutionGate.openResolution` and the Scala 2.12 reader fail (g) as "cannot be read", never as "not succeeded".

**Record 380 choice 2 (§7.4 T-9; §11 (ao); A.11 GRP row)**
- Old: unstated.
- New: two or more family-G `openalex-author` groups for one anchor value select no group and no winner. No `anchorGroupId` value (null included) is the recomputation, so T-9 fails and X-10 holds. The input is taken as given (`JOBS.md:943`). (ao): [X-9] while DRAFT, [X-10] once accepted.

**Record 380 choice 4 (§11 X-3 row; (an) and (an′); A.1 `candidateId` row)**
- Old: unsettled. Core's reading went through T-5 to [X-10].
- New (literal reading): a record cites a candidate only when it is the unique published candidate of its kind and canonical pair. When two or more exist, a record on that pair cites none, whatever its `candidateId`, so X-3 holds before computation.
- Each such candidate is then cited by no record, so X-4 also holds.
- (an): exactly [X-3, X-4, X-9] while DRAFT and [X-3, X-4] once accepted.
- (an′), with no record on the pair: [X-4, X-9] while DRAFT and [X-4] once accepted.

**W-e2, W-e3, #77, F-2 (new §7.4 bullet "Researchers and written members"; T-1, T-6, T-7; §2.2 rows T-1, T-2/T-6, T-7, T-8 and the Closed paragraph; A.4 and A.8 rows)**
- For T-1 to T-13, a researcher is a `researcherId` carried by written membership rows.
- Its written members are the rows carrying it, rows outside B-3 included. `researcher-v1` rows are read only by T-14 and X-15.
- Every invariant that counts membership rows (T-3, T-6, T-8) counts rows with multiplicity.
- **T-1:**
  - It compares distinct member `mentionId` sets one-to-one with the minted components. It does not compare researcher IDs (those are T-9's).
  - A row outside B-3 has no recomputed class. It fails T-7 and T-14, and fails T-1 only through T-1's researcher clause.
  - T-1's read set now also names the table class columns and `mentions` (W-e1).
- **T-6:** the count of written rows carrying a non-null `researcherId` must equal `mentionsMapped`.
- **T-7:** exactly one-to-one with B-3, so a missing, duplicate or extra row each fail it. Its read set now names ML `mentionId`.
- **T-10, T-12 to T-14:** "the ID as T-9 recomputes it" is T-9's rule applied to the recomputed minted component, never to written members.
- **Pins:**
  - (aj) #77: exactly [T-1, T-6, T-7, T-14] failing; T-8, T-9 and T-10 hold.
  - (ak) duplicated in-B-3 row (F-2): exactly [T-6, T-7, T-14] failing.

**F-3 and W-e6 (T-9; §2.2 T-9 row; §11 (al); A.4 anchor-field row)**
- Old: T-9 read "membership rows and emitted decisions", with an undefined "member".
- New: T-9 reads only rows carrying a `researcherId` and decisions whose `leftId` is a written member. It recomputes rung, ID, Q and group from the written members' OBS and GRP (its read set is not widened).
- It checks that each such row's `researcherId` and each such decision's `rightId` equal the researcher (W-e6).
- A MAPPED mention's row written non-MAPPED is left to T-1, T-6, T-8, T-10 and T-14.
- (al), X1 with `d11`'s row written UNRESOLVED: exactly [T-1, T-6, T-8, T-10, T-14] failing.

**W-5 (B-2, last paragraph)**
- Old: "Nothing of an unbound run is read…".
- New: "No rule reads anything of an unbound run…". A new "Operational pre-scan" clause permits hadoop's pre-scan of gate-accepted runs before binding. Its results never enter evaluation of an unbound run and decide no listing. Its one possible effect is an operational stop, which can replace that run's X-2 or X-1 listing.

**W-6 / BC-I3-8 (§7.6 "Meaning of `resolutionPublished`")**
- Under STAGED_NOT_COMMITTED, an in-run check that throws at any step gives no answer, and `resolutionPublished` is recorded true because publication is not excluded.
- This is not a successful validation, and the detail must not call it an acceptance (record 407 N-1).
- The outcome stays unsuccessful, (g) refuses it, and every public reader refuses the run. No listing changes.

**H-1 (§7.6 `upstreams`, new paragraph "A recorded `runDir` in a reader's re-open"; A.9 upstreams row)**
- Old: open under the text; actual behaviour differed by role (BC-6).
- New: a reader that re-opens an upstream checks the recorded `runDir`'s path elements as B-2 does, before opening that upstream, alike for all five roles. A `.` or `..` segment is refused before any open and never normalized, resolved or opened. The refusal code is hadoop's in `JOBS.md`, and it is a reader result, not a §11 listing.
- Treatment of a `runDir` with no such segment belongs to the reader's owner (W-b).
- The no-dot property is the writer's guarantee only for completions J11 wrote.

**H-2 / W-a (new §7.6 paragraph "Upstream re-open")**
- It lists what `openResolution` compares per role (from record 396 BC-2), keeps that scope, and records the limitation: no reader checks the RRC's IDENTIFIER, DBLP_EXTRACT or SOURCE_NORMALIZE labels, the cross-upstream B-2 equalities, or T-14.

**402 W-b option (i) and 407 W-8 (§11 "Operational stops")**
- The list now names: a passed pre-scan bound (PRESCAN_LIMIT_EXCEEDED); a pre-scan length or SHA-256 difference (PRECONDITION_FAILED); U2/U3 upstream changes and the U3 Dc/outcome change (UPSTREAM_CHANGED); the repeated-`mentionId` computation-precondition stop; and other computation exceptions (RUN_PROTOCOL_FAILED).
- No listing changes.

**R-2 (new §11 paragraph "Failed-invariant sets")**
- It is recorded as a diagnostic residual. Core's `authorshipsSafe` in T-10 is wider than the text, the null-`mentionId` line is failed closed as an implementation choice, and the guard is unchanged.
- The same paragraph holds W-e4: `failedInvariants` is diagnostic only, and naming one invariant does not state the set.

**Wording items (no rule outcome changes)**
- 402 W-a: the `mnt1` collision assumption, in the X-13 row.
- 407 W-1: the computation reads decision lines only from the verified copy (Staged copy and listed-path rule).
- 407 W-2: internal files are unpublished (§0 "Refuse" and Staged copy).
- 407 W-3: the U2/U3 reads are stated in the listed-path rule.
- 407 W-4: the four gated upstreams, in Supported input and a new A.11 note.
- 407 W-7: "not recorded" vs "another form", in §7.1.
- 415 W-a to W-c: the list form of the source-row split (§7.3, :458 and :473).
- 421 W-d1 to W-d3: decoding mention lines in X-5, Per record, B-3, the X-5 read set and the X-7 sources note.
- 421 W-d4: new failure input (g″), [X-5, X-7, X-9] while DRAFT and [X-5, X-7] once accepted.
- 428 W-e5: new failure input (ai), #73, exactly [T-10] failing.
- §13 gold status: the human has reviewed 24 real pairs, the shortfall is 176, and they are held out and not used in this lane. The stale "no gold labels exist" wording is removed.
- "Proposed" is removed where core implements the contract or ID type (header, §0, §2, §2.1, §2.2, §4.4, §7 headings and table, §7.6, §9, Appendix A).
- §12 has a new A17 entry, and the Status pass list and :769 now read "A1 to A17". Historical entries are unchanged.

## Routing for code owners and test-engineer
- **domain-engineer (core and core212, shared source):**
  - X-3 and X-4 literal reading (`ResolutionRules.x3`/`x4`).
  - T-6 counts rows with multiplicity; today `writtenResearcherMembers` is a Set.
  - T-9 reads written members and their decisions instead of in-B-3 rows; expected values come from the written members' OBS and GRP, plus the `rightId` check.
  - T-1 compares member sets, not researcher IDs (today `writtenResearcherMembers == mintedIds` is keyed by ID), and runs its per-row class check only on rows in B-3 (today `b3.get(...).exists` fails T-1 on any row outside B-3).
  - Confirm that `groupProblem` gives a T-9 failure for (ao), and that R10 is in the codec.
- **hadoop-engineer:**
  - Add distinct `jobs[].job` to J10's outcome rule in `DecisionRunGate`, and settle "J10's outcome under D6 and D7" in `JOBS.md`.
  - The H-1 pre-open refusal for all five roles, with a regression, and the BC-6 documentation fix.
  - The W-6 exception-path test the human asked for, plus the N-1 detail wording.
  - Correct the stale `JOBS.md` line saying R9/R10 are "not yet in the codec".
- **spark-engineer:** verify the Scala 2.12 reader fails (g) as not readable on a repeated job name. H-1 does not apply, because that reader re-opens no upstream.
- **test-engineer:**
  - Re-derive (g″) and (ai) to (ao).
  - Reference fixes: T-9 picks a winner via the `gmap` dict, which (ao) forbids; T-9 has no `rightId` check; X-3/X-4 need the literal reading.
  - Move #77 from the agreed-open pin to INDEPENDENT.
  - Re-pin the policy SHA, fix the record 441 F-1 accounting, and run the negative controls.

## Items not fully settled or needing confirmation
1. **(an) also lists X-4.** Under the literal "cites", neither duplicate candidate is cited, so X-4 holds alongside X-3. Record 380 had shortened this to "[X-3]". Please confirm.
2. **H-1 and the Scala 2.12 reader.** I applied H-1 only to readers that re-open upstreams. The Scala 2.12 reader has no upstream step, so it can still read a completion whose recorded `runDir` has a dot segment. This falls inside the accepted D8 difference. Confirm, or extend H-1 to it.
3. **T-1 pins (literal text, matches the reference, needs a core change).** T-1 does not compare researcher IDs, and a row outside B-3 that carries no `researcherId` does not fail T-1.
4. **Consequence of keeping T-9's read set narrow.** Because T-9 recomputes from written members, writing `o11`'s row (the anchor carrier) as non-MAPPED in X1 makes T-9 fail (rung 4). This follows from the decision and is diagnostic only.
5. **W-6 covers `resolutionPublished` only.** J10's `decisionPublished` after an exception is hadoop's; (o) refuses that outcome either way.
6. **Pending wording.** The Status cell says the A16 implementation is checkpoint `f4771b29`. It does not claim that every A16 review closed; that is the orchestrator's evidence to confirm.

## Acceptance edit re-based on the A17 bytes (for the orchestrator; NOT applied)
Each OLD occurs exactly once. Applied in memory, only lines 7 and 749 change (963-element split, same count). The resulting accepted-byte SHA-256 is **62dd0a20a5222c1fac69f37bb52b8dacbc8f7140057df6fac4fdb334ff9da0df** (computed in memory only; not for ACC until the human approves those exact bytes).

1a (line 7)
OLD: `| Status | **DRAFT. Not effective.** Written under`
NEW: `| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). X-9's policy clause holds for a run unless the SHA-256 of the exact bytes it reads is in ACC, and no rule reads this row (§2.2, §11). Written under`

1b (line 7)
OLD: `Pending (human orders `276` §1, `358` and `453` §1): the implementation and reference updates for the A17 decisions (the A16 implementation is the DRAFT checkpoint commit `f4771b29`), one combined `code-reviewer` review of the affected delta, and human acceptance. Every option and open choice is decided (§5.2, §12); acceptance is the one human gate left. Every revision of this file before acceptance, R1 to R6 and A1 to A17, is DRAFT and produced no accepted run; after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label while it is DRAFT (§11 refusal X-9).`
NEW: `Human orders `358` and `453` kept this file DRAFT until the implementation and reference updates for the A16 and A17 decisions and `code-reviewer` review of the affected delta; human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md` accepts these bytes and names the evidence it relied on (human orders `276` §1, `358` and `453` §1). Every option and open choice is decided (§5.2, §12), and no human gate of this label is left. Every revision of this file before acceptance, R1 to R6 and A1 to A17, was DRAFT and produced no accepted run, and ACC names none of them (§2.2); after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label from bytes whose SHA-256 is not in ACC, which includes every DRAFT revision (§11 refusal X-9).`

2 (line 749, §12 opening paragraph; unchanged by A17)
OLD: `The one human gate left for this file is its acceptance (status DRAFT, X-9), after `code-reviewer` review of the combined A15 delta and the `test-engineer` reference refresh.`
NEW: `The one human gate of this file was its acceptance (X-9), recorded in human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`; no human gate of this label is left. Each pass entry below states its pending items and this file's DRAFT status as of that pass, and acceptance does not change it.`

FILES CREATED: none
FILES MODIFIED: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md
COMMANDS RUN:
- `sha256sum`, `wc`, `sed -n`, `awk`, `grep`, `od`, `tail`, `ls`, `git show`/`git status`/`git diff --stat`/`git diff --word-diff`/`git log` inside /home/namkhanh/ScholarChain only. Searches were limited to `modules/*/src`, `modules/hadoop/JOBS.md`, the reference tool and the phase-5a records; no target directories.
- `python3 -I` scripts that read the policy and printed to stdout, including the in-memory acceptance hash.
- Read and Edit tools on the order, records 380, 396, 402, 407, 415, 421, 428, 433, 438, 441, 447 and 453, and the policy.
- No sbt, no background command, no search from / or /home, and nothing under the held-out gold directory.
- Disclosed deviation: several `python3 -I - <<'EOF'` calls fed their script through a heredoc (stdin redirection). They wrote no file.
TEST RESULTS: none run; the order forbids sbt.
VALIDATION RESULTS:
- Start hash matched the order. Final DRAFT is b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87, with no CR bytes and a trailing LF.
- Each acceptance OLD occurs once, and the in-memory result changes only lines 7 and 749.
- Precision, recall, F1, coverage and unresolved rate: N/A. No decision run exists, the 24 held-out reviewed pairs are not used in this lane, and no threshold changed.
ASSUMPTIONS:
- Record 447's acceptance structure still holds, with only the ID and "A1 to A17" adjusted.
- Commit f4771b29 is the A16 implementation checkpoint (its message says so).
- `SourceRecords.scala:186` and `StableIds.scala:79-95` are the `mnt1` citations, as record 402 gives them.
RISKS:
- Core and the reference diverge from the new text until they change: X-3/X-4, T-1, T-6 and T-9 in core; T-9 groups and `rightId` in the reference.
- The F-17 "DRAFT stays refused" regression and the DRAFT-state vectors must keep running against DRAFT bytes after acceptance.
MANUAL ACTION REQUIRED:
- The human confirms unsettled items 1 and 2.
- The human approves the exact accepted bytes (hash above) before any ACC work order.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: domain-engineer, hadoop-engineer and spark-engineer implementation orders, each with an ER consult. Then the test-engineer re-derivation and re-pin, then one combined code-reviewer review, then human acceptance.