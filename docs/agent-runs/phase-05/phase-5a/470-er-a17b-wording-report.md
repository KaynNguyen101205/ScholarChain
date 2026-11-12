# Record 470: entity-resolution-engineer 5A-ER-P2-A17b — wording follow-up to A17 (record 467): COMPLETE

Stored by the orchestrator. Order `468`. Policy file only; DRAFT; acceptance edit not applied. Disclosed: one Write of a helper script to the session scratchpad was blocked by the guard as outside the project root (nothing written).

**Orchestrator verification (observed):** policy **1637cd05755e39c633e6b4dbe19ab8bfb592ca9166268859fbd461a8e99582e3** (was b70802e6…); diff `470-researcher-resolution-a17b.diff` (46 lines) against the stored A17 snapshot. Acceptance edit (same three OLD/NEW strings as record 461, fixed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`) applied to a scratch copy: each OLD once, only lines 7 and 749 change, accepted-byte SHA-256 **79ad3cdf25757b85baecc2d311ff8dfa82b28003f6cdd6d3352992ec08385583** (equal to the owner's; replaces 62dd0a20…); diff `470-policy-acceptance-a17b.diff`. Not for ACC until the human approves those exact bytes.

**Changes (wording, no listing change):** T-9 two-or-more-groups consequence and (ao) per record 467 option (i); X-3 byte-identical candidates count as two or more; T-9's decision clause "every emitted MENTION_RESEARCHER decision whose leftId is a written member"; separate §12 "A17b wording follow-up" entry; status keeps "A1 to A17" (owner: A17b is part of A17, like A15b-e).

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-A17b, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/468-er-a17b-wording-order.txt. This is a class B wording pass on the policy file only. No listing changed. The policy stays "DRAFT. Not effective." I did not apply the acceptance edit.

## Result
- The file started at the expected hash, b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87.
- **New DRAFT SHA-256: 1637cd05755e39c633e6b4dbe19ab8bfb592ca9166268859fbd461a8e99582e3.** The file is 417,250 bytes and 963 lines (one line added, the A17b entry). It has no CR bytes and ends in an LF. The status marker occurs once.

## Changes made, all wording (class B)
1. **Record 467 option (i), T-9 at §7.4 :486, the "Two or more groups" paragraph.**
   - Old meaning: "T-9 fails for that researcher whatever is written."
   - New meaning: T-9 fails for each written researcher whose anchor value has two or more groups.
   - When no written row carries that researcher's ID, T-9 has no input for that component, because its read set is not widened (human order 453 §1, record 441 F-3).
   - X-10's condition still holds in that case, through T-1, T-10 ((a), (d) or (e)) and T-14, plus T-7 when those mentions have no membership row. The text pins no exact failing set for that output.
2. **Record 467 option (i), (ao) at §11 :739.** "so T-9 fails" now reads: T-9 fails when written rows carry the ID, whatever their `anchorGroupId` (either group ID or null). When no written row carries it, as with the `modules/core` producers, T-9 has no input, and X-10 holds through T-1, T-7, T-10 and T-14 as §7.4 states. No exact failing set is stated. The listing is unchanged: [X-9] while DRAFT, [X-10] once accepted.
3. **Record 467 (c), X-3 at §11 :683.** Two or more candidates are counted as the published candidate lines that PC reads (§2.2). So two or more byte-identical candidates, which share one candidate ID, count as two or more, and neither is cited. I also added one sentence to (an): with the two candidates byte-identical and the record citing that ID, the listing is the same.
4. **Record 467 (d), T-9 at :486.** "every ACCEPTED AuthorMention→Researcher decision whose `leftId` is one of its written members (§6.3)" now reads "every emitted MENTION_RESEARCHER decision whose `leftId` is a written member of that researcher (§6.3 emits each ACCEPTED; T-10 judges `outcome`, which T-9 does not read, §2.2)".
5. **§12 and the status cell.**
   - I added a separate "A17b wording follow-up" entry directly after the A17 entry. It records items 1 to 3, says it corrects the A17 claim that T-9 fails for every (ao) output, and leaves the A17 entry historical.
   - I added a matching clause to the status-cell narrative, placed before "Human order `168` §2". It touches none of the acceptance OLD strings.
   - The status cell keeps "A1 to A17". I judged a separate label unnecessary: A17b is part of the A17 revision, the same way A15b to A15e sit inside "A15", and keeping it avoids changing the acceptance OLD/NEW text. The A17b entry states this.

## Acceptance edit re-based on the new bytes (not applied)
- All three OLD strings of record 461 still occur exactly once in the new bytes.
- The record 461 OLD/NEW text is unchanged, with the same fixed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`, which appears in all three NEW strings.
- To get the strings, I parsed them from /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/461-er-a17-policy-pass-report.md. Each parsed OLD appears among the "-" lines and each NEW among the "+" lines of 461-policy-acceptance-a17.diff.
- Applied in memory, only lines 7 and 749 change, and the line count stays the same (964 elements each when split on newline).
- **Re-based accepted-byte SHA-256: 79ad3cdf25757b85baecc2d311ff8dfa82b28003f6cdd6d3352992ec08385583**. It replaces 62dd0a20… and is computed in memory only.

The exact text, the same as record 461:

1a (line 7)
OLD: `| Status | **DRAFT. Not effective.** Written under`
NEW: `| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). X-9's policy clause holds for a run unless the SHA-256 of the exact bytes it reads is in ACC, and no rule reads this row (§2.2, §11). Written under`

1b (line 7)
OLD: `Pending (human orders `276` §1, `358` and `453` §1): the implementation and reference updates for the A17 decisions (the A16 implementation is the DRAFT checkpoint commit `f4771b29`), one combined `code-reviewer` review of the affected delta, and human acceptance. Every option and open choice is decided (§5.2, §12); acceptance is the one human gate left. Every revision of this file before acceptance, R1 to R6 and A1 to A17, is DRAFT and produced no accepted run; after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label while it is DRAFT (§11 refusal X-9).`
NEW: `Human orders `358` and `453` kept this file DRAFT until the implementation and reference updates for the A16 and A17 decisions and `code-reviewer` review of the affected delta; human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md` accepts these bytes and names the evidence it relied on (human orders `276` §1, `358` and `453` §1). Every option and open choice is decided (§5.2, §12), and no human gate of this label is left. Every revision of this file before acceptance, R1 to R6 and A1 to A17, was DRAFT and produced no accepted run, and ACC names none of them (§2.2); after acceptance, any behavioural change requires a successor label (§12; human order `168` Q7/H4). No implementation may mint a researcher ID under this label from bytes whose SHA-256 is not in ACC, which includes every DRAFT revision (§11 refusal X-9).`

2 (line 749, §12 opening paragraph)
OLD: `The one human gate left for this file is its acceptance (status DRAFT, X-9), after `code-reviewer` review of the combined A15 delta and the `test-engineer` reference refresh.`
NEW: `The one human gate of this file was its acceptance (X-9), recorded in human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`; no human gate of this label is left. Each pass entry below states its pending items and this file's DRAFT status as of that pass, and acceptance does not change it.`

FILES CREATED: none
FILES MODIFIED: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md
COMMANDS RUN:
- `sha256sum`, `wc`, `ls`, `grep`, `sed -n`, `awk`, `cut`, and `git diff --stat` / `git diff --word-diff` on the policy file, all inside /home/namkhanh/ScholarChain.
- Two `python3 -I -c` checks that read the policy, record 461 and diff 461 and printed to stdout. They computed the hashes, OLD counts, changed lines and parse validation.
- Read and Edit tools on the order, records 467, 461 and 453 §1, and the policy.
- No sbt, no background command, no search from / or /home, no target directories, and nothing under the held-out gold directory.
- Disclosed: one Write of a helper script to the session scratchpad was blocked by the guard as outside the project root. Nothing was written, and I used `python3 -I -c` instead. No redirection or heredoc was used.
TEST RESULTS: none run; the order forbids sbt.
VALIDATION RESULTS:
- Starting hash matched the order. The new DRAFT hash is 1637cd05…82e3, with no CR and a trailing LF.
- Each acceptance OLD occurs once. In memory, only lines 7 and 749 change, giving accepted hash 79ad3cdf…5583.
- Precision, recall, F1, coverage and unresolved rate: N/A. No decision run exists, the 24 held-out reviewed pairs are not used in this lane, and no threshold changed.
ASSUMPTIONS:
- The core producers write no membership row carrying the researcher ID for an (ao) component. This comes from record 467's reading of ResolutionInvariants.scala:173; I did not re-read it.
- T-14 fails for an (ao) component whatever is written, because no recomputed `anchorGroupId` exists. T-1 fails because the minted component is no researcher's member set. T-10 fails through (a), (d) or (e).
- Keeping "A1 to A17", and placing A17b as a sub-pass of A17, follows the existing A15b to A15e convention.
RISKS:
- Until domain-engineer removes the model-level group clause (ResolutionInvariants.scala:747-749, record 467 §3), core's T-9 reads more than the text allows. That changes only the diagnostic `failedInvariants`, not the listing.
- The accepted-byte hash will change again if any later pass touches the policy.
MANUAL ACTION REQUIRED:
- The human approves the exact accepted bytes (79ad3cdf…5583) before any ACC work order.
- The human confirms the choice to keep "A1 to A17".
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: domain-engineer's T-9 clause removal and the (ao) test adjustment in both variants (core Scala 3 and core212 Scala 2.12), with `sbt check`, then an ER re-consult on that delta. After that come the hadoop, spark and test-engineer orders (the test-engineer re-pin to 1637cd05…), one combined code-reviewer review, and human acceptance.