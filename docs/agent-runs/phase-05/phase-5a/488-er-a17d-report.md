# Record 488: entity-resolution-engineer 5A-ER-P2-A17d — record 486 F-1 (byte-identical group lines) and F-2 (stale "proposed"): COMPLETE

Stored by the orchestrator. Order `487`. Policy file only; DRAFT; acceptance edit not applied.

**Orchestrator verification (observed):** policy **cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627** (was e59ddbe5…); diff against the stored A17c snapshot `488-researcher-resolution-a17d.diff` (10 changed-line entries; lines 179, 486, 582, 596, 600, 739, 759, 957). Acceptance edit (record 461 OLD/NEW, fixed record ID) applied to a scratch copy: only lines 7 and 749 change; accepted-byte SHA-256 **d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53** (equal to the owner's; replaces 7e034a19…); diff `488-policy-acceptance-a17d.diff`.

**F-1 reading (ER; not escalated — judged settled by the text and record 453 §1):** a group is identified by its group ID (`eig1`, hashed from namespace, value and members); byte-identical GRP lines are one group; "two or more groups" means two or more distinct group IDs; candidates remain counted as lines (X-3). New §11 (ao′): X8 with its group line repeated byte for byte → one group, T-1..T-14 hold, [X-9] while DRAFT, not refused once accepted. Contradicts the reference (`group_counts` counts lines); agrees with core. Reported to the human as a reading they may overrule before acceptance. F-2: §9 :600 and :582/:596 reworded; remaining "propos…" uses are historical.

## Owner report (verbatim)

## A17d: F-1 and F-2 written into the policy, which stays DRAFT

I judged that F-1 is settled by the existing text and human order 453 §1, so I edited for it and did not escalate it. The text supports reading two or more byte-identical group lines as **one group**, which is how record 467 read them. This reading contradicts the **reference**, `tests/contracts/tools/researcher_resolution_expected.py` (`group_counts` at :3211-3217, used at :3333 and :3844), which counts lines. It agrees with **core**: `ResolutionModel.scala:452` with `sortedStable` at :156-159 removes duplicates by ID, and `ResolutionInvariants.scala:729` uses `.distinct`. So test-engineer is the side that has to align.

- **New DRAFT SHA-256:** cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627 (963 lines, 422,898 bytes, no CR, ends with LF). The status is still "**DRAFT. Not effective.**"
- **Re-based accepted-byte SHA-256, computed in memory only:** d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53. It replaces 7e034a19…a3dc.
  - It uses the record 461 OLD/NEW strings and the fixed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`.
  - Each of the three OLD strings occurs once, and only lines 7 and 749 change.
- **Check on the method:** I reversed my edits in memory. That gave back exactly e59ddbe5…f45d, and applying the acceptance edit to those bytes gave exactly 7e034a19…a3dc. So the A17d change is only the edits listed below, and the hash method matches record 475.

### Exact F-1 statement (§2.2, end of the IC/IO/OBS/GRP bullet, line 179)
> A group is identified by its group ID, an `eig1` value computed from the namespace, the value and the group's members (`ExactIdentifiers.scala:814`): family-`G` GRP lines that carry one group ID are one group, byte-identical lines included, and every rule of this label that asks whether a group exists for an anchor value, or how many (§6.3, §7.5, §7.4 T-9), counts distinct group IDs, never lines. So two or more byte-identical group lines for one anchor value are one group, whose ID `anchorGroupId` cites, and "two or more groups for one anchor value", for which this label selects no group and picks no winner (human order `453` §1, record 380 choice 2; §7.4 T-9, §11 (ao)), means two or more distinct group IDs (record 486 F-1; §11 (ao′)). Published candidates are counted as lines instead (§11 X-3).

**Why this reading:**
- T-9 recomputes `anchorGroupId` as "that group's ID".
- (ao) describes the second group as having "another group ID".
- `eig1` is H(namespace, value, memberCount, memberDigest), and the codec checks it. So one ID names one group.
- "Do not select a winner" needs two different groups to choose between. With one group ID there is nothing to choose.
- Counting candidates as lines under X-3 came from the human's "literal reading" of "the unique published candidate" (choice 4). No such wording covers groups.

**Other F-1 edits:**
- §7.4 T-9 (line 486) now says "(counted as §2.2 GRP states)". This points to §2.2 rather than restating it.
- New §11 input **(ao′)** (line 739): X8 with its family-G line for (`openalex-author`, `A<q>`) repeated byte for byte. It counts as one group and T-1 to T-14 hold, so the listing is exactly [`X-9`] while DRAFT, and once accepted the run is not refused.
- Appendix A.11 GRP row (line 957): the validation cell points to §2.2, and the tests column adds "A17d (ao′)".

### F-2
- **Line 600:** "Proposed contracts … Their Scala is not defined here, and no version-specific source root is expected" now reads "Contracts this label defines (ER owns semantics; implemented by `domain-engineer` in shared `modules/core` source for both `core` and `core212`, DRAFT checkpoint commit `f4771b29`) … This file defines no Scala for them, and their implementation uses no version-specific source root."
  - I checked this against the code. `git ls-tree f4771b29` contains all six contract files, and `modules/core/src/main` has no `scala-3` or `scala-2.12` root.
- **Line 582 (I judged it stale):** the header now reads "`match-decision-v2` field or rule, or the separate record (rows 10 to 12; of those, this label defines only row 10's)".
  - Rows 1 to 9 are implemented v2 fields.
  - Rows 11 and 12 (`work-link-v1`, attachments) are not this label's, so a plain rename to "`match-decision-v2` field or rule" would have been wrong.
- **Line 596 (in the same column):** "no such rule is proposed" now reads "this label defines no such rule".
- **Full-file check:** the remaining "propos…" uses are at lines 7, 27, 130, 354, 421, 521, 542, 612, 749 and 758 (lines 749 and 758 are the §12 history entries). Each is historical or names the owner who proposed a choice that was adopted. None says an implemented contract is still proposed.
  - Line 612, "adopts `domain-engineer`'s proposed types", names who proposed the types, in the same way line 521 does, so I kept it.

### §12
An "A17d note" is appended to the A17b entry (line 759), after the A17c note. It records the F-1 reasoning, the X-3 contrast, that no earlier stated listing changes ((ao′) is new; its case was not stated before), and the F-2 edits. The status cell is not touched and keeps "A1 to A17".

---

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-A17d, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/487-er-a17d-order.txt. Policy only. Nothing in `modules/core` was edited. The policy describes semantics that core implements in shared source for both `core` (Scala 3) and `core212` (Scala 2.12), and a later core change (none is needed for F-1) must compile and pass in both.
FILES CREATED: none
FILES MODIFIED: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md (lines 179, 486, 582, 596, 600, 739, 759, 957)
COMMANDS RUN:
- Inside /home/namkhanh/ScholarChain only: `sha256sum`, `wc`, `sed -n`, `grep`, `cut`, `od`, `tail`, `ls`, `cat`, `git grep`, `git ls-files`, `git ls-tree`, `git status --short`, `git diff --stat`.
- `python3 -I` scripts that read records and the policy, made exact one-occurrence replacements in the policy, and computed hashes in memory.
- Read and Edit tools on records 486, 474, 467, 461, 453 and 475 (report and acceptance diff), on JOBS.md:935-950, and on code read only (`ExactIdentifiers.scala`, `ResolutionModel.scala`, `ResolutionInvariants.scala`, the reference tool).
- No sbt, no background command, nothing in target directories, nothing in the held-out gold directory.
- Disclosed deviation: several `python3 -I - <<'EOF'` calls fed their script through a heredoc on stdin. They wrote only the policy file.
TEST RESULTS: none run, because the order forbids sbt. Precision, recall, F1, coverage and unresolved rate: N/A. No decision run exists, no threshold changed, and the held-out gold set was not used.
VALIDATION RESULTS:
- The starting hash matched e59ddbe5…f45d.
- The new DRAFT hash is cf75487f…e627, and the status is DRAFT.
- Each of the three acceptance OLD strings occurs once, only lines 7 and 749 change, and the accepted hash is d537eacd…fe53.
- The reverse reconstruction reproduced both e59ddbe5… and 7e034a19….
ASSUMPTIONS:
- J04 group lines decode through the `exact-identifier-group-v1` codec, which checks `groupId` against H(namespace, value, memberCount, memberDigest) (`ExactIdentifiers.scala:1094-1106`).
- The F-1 reading clarifies an input the text did not cover; it is not a new human-level choice (reasons above).
RISKS:
- For the (ao′) input the listing is decided (refused or not refused), so the human may still overrule this reading before acceptance. After acceptance, a change would need a successor label.
- Until test-engineer aligns `group_counts` to distinct group IDs and adds an (ao′) vector, the reference and core disagree on (ao′). F-3 (the reference producer picks a winning group for (ao)) is still open with test-engineer.
- The hadoop `DraftSha256` and spark pin literals are now stale against cf75487f…. They are to be re-pinned once, at the end.
MANUAL ACTION REQUIRED: the orchestrator reports the F-1 reading to the human with the re-based accepted hash. ACC stays unchanged until the human approves those exact bytes.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
1. test-engineer: align `group_counts` to distinct group IDs, add the (ao′) vector, and fix F-3; then an ER consult.
2. domain-engineer: no core change for F-1. An optional (ao′) regression would need to pass in both variants.
3. A narrow code-reviewer re-review of the A17d delta.
4. The hadoop and spark pins re-pinned against the final bytes.
5. Human acceptance of the re-based bytes.