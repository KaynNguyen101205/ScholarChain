# Record 447: entity-resolution-engineer 5A-ER-P2-ACC — proposed acceptance status-line change and classification of pending items (proposal only)

Stored by the orchestrator. Order `445`. Check-only; the policy file was not edited (observed still 7c7b8abd…); no sbt; nothing under the held-out gold directory read.

**Orchestrator verification (observed):** applying the owner's three exact substring replacements (each occurring once) to a scratch copy of the 7c7b8abd… bytes changes exactly lines 7 and 742 (953-element split, same line count) and gives SHA-256 **57f21226ff031c9940809a88a5d160f736bd307439a0e3219137a2b87ed197fc** — equal to the owner's in-memory value. Diff stored as `447-policy-acceptance-status-template.diff`. This is a **template hash only**: the placeholder `HUMAN_ACCEPTANCE_RECORD` must be replaced by the real acceptance record ID, and any pre-acceptance policy pass (A17) must land first; neither DRAFT hash nor this template hash goes into ACC.

**Key result:** acceptance of the current bytes is not truthful yet — the status sentence "Every option and open choice is decided" is already false at 7c7b8abd… because Q-3 (:541, :750) and #77's T-1/T-6/T-7 remain open. The owner classifies 12 items as A (must be settled in the policy text before acceptance; after acceptance any behavioural change needs a successor label): record 380 choices 2 and 4; 396 H-1 and H-2 (only if made label rules); 402 W-b only under option (ii); 407 W-5 (B-2 vs the pre-scan) and W-6 (BC-I3-8); 428 W-e2, W-e3 and the #77 recommendation; 441 F-2, F-3; 438 R-2's null-`mentionId` sub-case only if pinned; and Q-3. All others B (wording only), recommended batched into the same pre-acceptance pass because any byte change after acceptance needs a new acceptance record, ACC entry and re-pins. Further consequences: the Scala 2.12 reader's accepted set also needs the accepted SHA; every reference/vector/citation re-pins; DRAFT-state ([X-9]) vectors and the F-17 "DRAFT stays refused" regression must keep running against DRAFT bytes or a SHA not in ACC.

## Owner report (verbatim)

## Summary

The acceptance edit changes 2 lines: line 7 (the Status cell, in 2 places) and line 742 (the last sentence of §12's opening paragraph). The Status text of the accepted bytes cannot be truthfully committed yet. It keeps the sentence "Every option and open choice is decided (§5.2, §12)", and that sentence is already false at 7c7b8abd:
- Q-3 is still open at policy :541 and :750 (whether the outcome read (o) refuses a J10 outcome with a repeated job name).
- The #77 T-1/T-6/T-7 reading is still OPEN.

Those A-class items (§3 below) have to be closed in a final DRAFT pass first. The status edit then goes on top of that pass's bytes. I wrote no file and did not touch the policy.

## 1. The status-line change

**How the new text is built.** Each new line is the old line with exact substring replacements. Every old substring below occurs exactly once in the file. I applied them in memory to the bytes at 7c7b8abd… (LF only, ends in a newline). Only lines 7 and 742 differ, and the line count is the same. The in-memory SHA-256 of the result, offered only as a cross-check for your scratch copy, is `57f21226ff031c9940809a88a5d160f736bd307439a0e3219137a2b87ed197fc`.

That value is not the accepted hash. The placeholder `HUMAN_ACCEPTANCE_RECORD` has to be replaced with the real record ID, and any A17 pass has to land, before the final SHA is computed. If an A17 pass lands, "A1 to A16" in the replacement 1b text becomes "A1 to A17", and that pass updates :762 itself.

**Replacement 1a (line 7, start of the cell)**
OLD: `| Status | **DRAFT. Not effective.** Written under`
NEW: `| Status | **ACCEPTED.** Accepted by human acceptance record `HUMAN_ACCEPTANCE_RECORD`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). X-9's policy clause holds for a run unless the SHA-256 of the exact bytes it reads is in ACC, and no rule reads this row (§2.2, §11). Written under`

**Replacement 1b (line 7, end of the cell, before ` |`)**
OLD: `Pending (human orders `276` §1 and `358`): the implementation and reference updates for the A16 decisions, `code-reviewer` review of the A16 delta, and human acceptance. Every option and open choice is decided (§5.2, §12); acceptance is the one human gate left. Every revision of this file before acceptance, R1 to R6 and A1 to A16, is DRAFT and produced no accepted run; after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label while it is DRAFT (§11 refusal X-9).`
NEW: `Human order `358` kept this file DRAFT until the implementation and reference updates for the A16 decisions and `code-reviewer` review of the A16 delta; human acceptance record `HUMAN_ACCEPTANCE_RECORD` accepts these bytes and names the evidence it relied on (human orders `276` §1 and `358`). Every option and open choice is decided (§5.2, §12), and no human gate of this label is left. Every revision of this file before acceptance, R1 to R6 and A1 to A16, was DRAFT and produced no accepted run, and ACC names none of them (§2.2); after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label from bytes whose SHA-256 is not in ACC, which includes every DRAFT revision (§11 refusal X-9).`

Everything in line 7 between "Written under" and "Human order `276` §1 decided record 237 F-17 (§12). " is unchanged.

**Full OLD line 7.** This is line 7 of the file at 7c7b8abd…, 9308 characters. It is the text printed in my tool output and is reproduced exactly by `sed -n 7p` on that file. I am not repeating the 9 kB here, so that a transcription error cannot creep in. The deterministic build above is the authoritative definition of the new line.

**Full NEW line 7** = 1a's NEW text, then the unchanged middle (from " work order 5A-ER-P2 (`docs/agent-runs/phase-05/phase-5a/07-er-researcher-resolution-order.txt`); repaired under …" through "… Human order `276` §1 decided record 237 F-17 (§12). "), then 1b's NEW text, then " |".

**Line 742 (§12 opening paragraph), required.** At acceptance its last sentence becomes false.
OLD sentence: `The one human gate left for this file is its acceptance (status DRAFT, X-9), after `code-reviewer` review of the combined A15 delta and the `test-engineer` reference refresh.`
NEW sentence: `The one human gate of this file was its acceptance (X-9), recorded in human acceptance record `HUMAN_ACCEPTANCE_RECORD`; no human gate of this label is left. Each pass entry below states its pending items and this file's DRAFT status as of that pass, and acceptance does not change it.`

The rest of line 742 is unchanged (full old text: `sed -n 742p`, 2356 characters). The added second sentence follows the precedent at :744 ("record the state before order `276` and are unchanged"). It covers the as-of-pass "Pending: … then human acceptance" and "this file stays DRAFT" statements at :745, :748, :749 and :750, so those lines are not edited.

**Lines checked and left unchanged.** Every other mention of DRAFT is conditional ("while DRAFT … / once accepted"), so it stays true after acceptance: :32, :34, :38, :84, :171, :313, :382, :437, :479, :485, :609, :615, :639, :644, :686, :705, :707, :713, :718–734, :744, :762. Three optional items are not required by the accepted bytes, and the human can choose whether to include them:
- the §12 heading "Decisions recorded and remaining gate" (:740);
- the "proposal"/"proposed" contract wording (about 15 places, for example :6, :19, :54, :427, :492, :508–512, :520). `match-decision-v2` freezes at acceptance (§9.1), so calling it "proposed" at :19 and :54 becomes dated;
- §13 :767, "no gold labels exist", which already conflicts with the 24 held-out labels in order 358 whatever happens at acceptance.

## 2. How ACC and X-9 relate
- **ACC (§2.2 :171)** is the accepted set of policy SHA-256 values, pinned in `modules/hadoop` main source. Only a work order that cites the human acceptance record of exactly the bytes it adds can change it. It is empty while DRAFT, and no acceptance names DRAFT bytes (:747). The accepted bytes differ from every DRAFT revision at least in the Status row. So the acceptance record, and the ACC work order that cites it, must name SHA(accepted bytes) and never 7c7b8abd… or any final-DRAFT hash.
- **The same set is needed in a second place.** It also goes into the Scala 2.12 reader's accepted set (§7.6, :744 and :747; owned by `spark-engineer`).
- **Re-pins.** Every reference, vector and tracked citation of the policy SHA must be re-pinned to the accepted bytes (`test-engineer`). Record 749 adds that the acceptance record must also cite the `modules/core` commit (record 265 finding 11).
- **No circularity.** The file cannot contain its own hash, so the Status row cites only the acceptance record's ID. That ID must be fixed before hashing, and the record then cites the resulting SHA.
- **X-9's policy clause (:225, :686)** compares SHA-256(P), where P is the exact bytes the run reads (recorded in the header and the completion), with ACC. It is a machine check, and no rule reads the Status row (:170, record 237 F-15). So the Status wording has no runtime effect. Only ACC membership matters.
- **Consequences of exact-byte matching.** Any byte difference, such as CRLF, a trailing newline or a later edit, puts X-9 back in force. Because DRAFT hashes never enter ACC, the DRAFT bytes stay refused after acceptance.
- **X-9's other clause** (the four options and `maxClusterMembers` `1024`) is unaffected.

## 3. Classification of pending items
A = must be settled in the text before acceptance, because after acceptance any behavioural change needs a successor label (:762). B = wording only.

- **380 choice 2** (two `openalex-author` groups for one anchor value give X-10): **A**. The text does not fix this outcome (gate-unreachable). Pinning it later adds a rule.
- **380 choice 4** (two candidates per (kind, pair)): **A**. The text does not settle it, and the listings differ ([X-3] literal reading vs [X-10] in core). If the human picks the literal reading, core must change.
- **396 W-a** (what the reopen compares; reader limitation): **B**. It records behaviour the text already permits (BC-2).
- **396 W-b** (reader's treatment of `runDir` belongs to the reader's owner): **B**. §7.6 already leaves the reopen to hadoop.
- **396 W-c** (no distinct-file rule for RRC listed files): **B**. Follows from the text (BC-5).
- **396 H-1** (refuse a dot-segment recorded `runDir` for all roles): **A** if it is to be a label rule binding both readers. Otherwise it is an owner implementation choice that the text already allows, and no policy text is needed.
- **396 H-2** (readers check the upstream labels): **A** only if it is adopted as a label rule. Otherwise it is optional hadoop hardening outside the policy.
- **402 W-a** (`mnt1` collision assumption): **B**. The X-13 text already relies on it.
- **402 W-b**: **B** under option (i), naming the stop (listing unchanged, recommended). **A** if the human wants option (ii), an X-7 clause, because that changes collision-input listings.
- **407 W-1** (staged-copy phrasing): **B**. The implementation is stricter, and no outcome changes.
- **407 W-2** (internal files are unpublished): **B**. Consistent with §7.6's limitation.
- **407 W-3** (further reads that only stop operationally): **B**. Binding never changes.
- **407 W-4** ("Supported input" for the four gated upstreams): **B**. B-2 item 3 already decides it (record 407 BC-I3-3).
- **407 W-5** (B-2 "Nothing of an unbound run is read" vs the pre-scan, O-1): **A**. Current text forbids a read the driver makes, and the outcome can move from an X-2 listing to an operational stop. Either amend B-2, or have hadoop pre-scan after binding, before the text freezes.
- **407 W-6 = BC-I3-8** (`resolutionPublished` after an exception in F7): **A**. It defines an outcome member, and the code is at variance with literal §7.6. D7 delegated it to ER and hadoop.
- **407 W-7** (F1 "absent at any level"): **B**. Both readings give one result.
- **407 W-8** (name the operational stops): **B**. No listing changes.
- **415 W-a, W-b, W-c**: **B**. :473 and :864 already determine the list form.
- **421 W-d1, W-d2, W-d3**: **B**. :738 already determines X-5.
- **421 W-d4** (failure input g″): **B**. It states a listing the text already determines. `test-engineer` must add it.
- **428 W-e1**: **B**. Closed read sets already decide "researcher". But T-1's read set (:205) omits the table values that :477 reads, a self-contradiction in a closed rule, so I recommend batching it before acceptance.
- **428 W-e2** (define "member"): **A**. Open, and it decides #77's T-1/T-6 and 441 F-2.
- **428 W-e3** (a T-7 row outside B-3): **A**. Open, and it decides #77's T-7.
- **428 W-e4** (`failedInvariants` reading rule): **B**. Diagnostic and reader-free.
- **428 W-e5** (#73 as a failure input): **B**. :486 already determines it.
- **428 #77 recommendation** ([T-1, T-6, T-7, T-14]): **A**. Same as W-e2/W-e3. If left unpinned, it stays open under v1 for good.
- **433 W-e6** (`rightId` in :485): **B**. :212 and :804 already determine it.
- **438 R-2** (`authorshipsSafe` in T-10): mostly a domain fix with no policy text needed, because the text gives [T-12]. The null-`mentionId` sub-case is **A** only if the human wants it pinned under v1.
- **441 F-2** (T-6 on a duplicated row): **A**. Part of W-e2.
- **441 F-3** (T-9 on a MAPPED mention written as non-MAPPED): **A**. Records 428 A and 428 D conflict, and :485 and :850 do not decide it.
- **Additional, found in the policy and record 364: Q-3 = 380 H-3** (outcome read (o) and a repeated J10 job name; :541 and :750 say "not decided by this file"): **A**. Binding would otherwise depend on JOBS.md, and the Status sentence "every open choice is decided" is false until this is closed.

**A note on B after acceptance.** The policy names no procedure for a wording-only revision after acceptance. Any byte change needs a new acceptance record, an ACC entry and every re-pin, and the text does not decide whether the earlier SHA stays in ACC. That is why I recommend batching the B items into the pre-acceptance pass.

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-ACC, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/445-er-acceptance-status-line-order.txt
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum`, `wc`, `ls`, `grep`, `sed -n` inside /home/namkhanh/ScholarChain only.
- `python3 -I` scripts that read the policy and records 364/366 and printed to stdout. One of them built the replacement in memory and hashed it; nothing was written.
- Read tool on the order, the policy (:1-60) and records 358, 380, 396, 402, 407, 415, 421, 428, 433, 437, 438 and 441.
- No sbt, no background command, no search from / or /home, no gold read.
TEST RESULTS: none run. The order is check-only and forbids sbt.
VALIDATION RESULTS:
- The policy SHA-256 is 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6 (matches the order). It has no CR bytes and ends in a newline.
- Each OLD substring occurs exactly once. The in-memory result differs only at lines 7 and 742.
- The in-memory cross-check SHA is 57f21226ff031c9940809a88a5d160f736bd307439a0e3219137a2b87ed197fc (placeholders unreplaced; not for ACC).
- Precision, recall, F1, coverage and unresolved rate: N/A. No decision run and no gold evaluation exist (§13), and no threshold changed.
ASSUMPTIONS:
- The final accepted bytes are a final DRAFT plus only these two edits.
- The acceptance record's ID is fixed before hashing.
- §12's pass entries are read as of each pass, following the :744 precedent.
RISKS:
- The Status sentence "every open choice is decided" is false until the A items, including Q-3 and #77, are closed.
- The F-17 regression that "the normal run of this DRAFT file stays refused" (:744) and the DRAFT-state ([X-9]) vectors will break or need re-basing once the on-disk file is accepted. They must run against DRAFT bytes or a SHA not in ACC.
- 380 choice 4 with the literal reading requires a core change.
- W-5 and W-6 put the current code at variance with the text until they are settled.
MANUAL ACTION REQUIRED:
- The human decides each A item, including the 396 H-1/H-2 scope and the 402 W-b option.
- The human chooses whether the B items, and the optional :740/"proposed"/§13 edits, are batched before acceptance.
- At acceptance, the human supplies the HUMAN_ACCEPTANCE_RECORD ID.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: human decisions on the A items. Then an ER policy pass (A17) under a work order, `code-reviewer` review, consults and re-pins. Then the orchestrator applies this status edit to a scratch copy and computes the SHA. Then the human acceptance record, followed by the hadoop and spark ACC work orders and the `test-engineer` re-pin.