# Record 475: entity-resolution-engineer 5A-ER-P2-A17c — Q-3 first sentence narrowed (record 473 W-ER-1): COMPLETE

Stored by the orchestrator. Order `474`. Policy file only; DRAFT; acceptance edit not applied.

**Orchestrator verification (observed):** policy **e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d** (was 1637cd05…); diff against the stored A17b snapshot `475-researcher-resolution-a17c.diff` (2 changed lines: §7.6 :542 and the §12 A17c note). Acceptance edit (record 461 OLD/NEW, fixed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`) applied to a scratch copy: only lines 7 and 749 change; accepted-byte SHA-256 **7e034a1935c7fb0a26aa72680747b16dccbc11424b075c151cafe2aa3568a3dc** (equal to the owner's; replaces 79ad3cdf…); diff `475-policy-acceptance-a17c.diff`. Not for ACC until the human approves those exact bytes.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-A17c, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/474-er-a17c-wording-order.txt. I narrowed Q-3's first sentence for record 473 W-ER-1. This is a wording change only. The policy is still DRAFT, and I did not apply the acceptance edit.

Result
- The file started at the expected hash, 1637cd05755e39c633e6b4dbe19ab8bfb592ca9166268859fbd461a8e99582e3. I checked this before editing.
- **New DRAFT SHA-256: e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d**
  - The file is 418,695 bytes and 963 lines. The line count did not change, because both edits stay inside existing lines.
  - It has no CR bytes and ends with an LF.
  - The DRAFT status marker "**DRAFT. Not effective.**" appears exactly once.
- **Accepted-byte SHA-256, computed in memory only: 7e034a1935c7fb0a26aa72680747b16dccbc11424b075c151cafe2aa3568a3dc.** It replaces 79ad3cdf…5583.
  - Each of the three acceptance OLD strings from record 461 appears exactly once in the new bytes.
  - Applying them in memory changes only lines 7 and 749, and both versions split into 964 elements on newline.
  - The OLD/NEW text and the fixed record ID `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md` are the same as in records 461 and 470.

Changes (both in /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md)
1. **§7.6 "Outcome-codec requirements", line 542, Q-3's first sentence.**
   - Old: "In every outcome that a rule or reader of this label reads, two `jobs` elements with one `job` value (equal strings) make the outcome invalid: …"
   - New: "In a decision-run outcome (J10's `decision-run-outcome-v1`) and in a resolution-run outcome (`resolution-run-outcome-v1`), and in no other outcome, two `jobs` elements with one `job` value (equal strings) make the outcome invalid: …" The rest of that sentence is unchanged.
   - I added one sentence after it. It says the candidate, identifier, DBLP-extract and source-normalize outcomes, which their own gates read in J11's gate pass and in `openResolution`'s upstream re-open, keep their own contracts, and this label adds no such rule to them (record 473 W-ER-1).
   - The decision-run text, the resolution-run text, (am) and every listing in §11 are byte-identical to before.
2. **§12, line 759: an "A17c note" at the end of the A17b entry.**
   - It records the start bytes 1637cd05…82e3, says the change is wording only with no listing or rule outcome changed, and gives the reason (human order 453 §1, record 461, and the paragraph's own two cases).
   - It says two summary phrases are read with the narrowed scope: the A17 entry's "an outcome whose `jobs` repeats a `job` value is invalid" and the status cell's "makes an outcome with a repeated job name invalid".
   - The status cell keeps "A1 to A17". A17c is part of the A17 revision, following the A15b–e and A17b convention.

FILES CREATED: none
FILES MODIFIED: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md
COMMANDS RUN:
- `sha256sum`, `wc`, `grep`, `sed -n` and `git diff --stat` on the policy and on records 453, 461, 468, 470 and 473.
- Two `python3 -I -c` scripts, read-only and printing to stdout, to find the phrase occurrences, parse the OLD/NEW strings and compute the hashes.
- The Read and Edit tools.
- Everything ran inside /home/namkhanh/ScholarChain. I ran no sbt, no background command, nothing under target directories and nothing under the held-out gold directory.
- One `grep -o` with a long context pattern failed with a ugrep "complexity limits" error and produced no output. I used python instead.
TEST RESULTS: none, because the order forbids sbt. Precision, recall, F1, coverage and unresolved rate: N/A. No decision run exists, no threshold changed, and the held-out gold set was not used.
VALIDATION RESULTS:
- The starting hash matched, and the new DRAFT hash is e59ddbe5…f45d.
- I parsed the three OLD/NEW pairs from /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/461-er-a17-policy-pass-report.md. Each OLD is among the "-" lines and each NEW among the "+" lines of 461-policy-acceptance-a17.diff.
- Each OLD appears once in the new bytes. In memory, only lines 7 and 749 change, and the accepted hash is 7e034a19…a3dc.
- The phrase "rule or reader of this label" no longer appears in the file.
ASSUMPTIONS:
- The human's Q-3 decision (453 §1, "a repeated J10 outcome job name") together with D7 BD-W11 (R10 for resolution outcomes) covers exactly the decision-run and resolution-run outcomes. This matches record 461.
- I narrowed the summary phrases in the A17 entry and the status cell through the A17c note instead of editing them. The A17 entry is historical, and the order limited the change to Q-3's first sentence.
RISKS:
- The hadoop pin and the test-engineer pin (1637cd05… / b70802e6…) are stale again. No clause they implement has changed.
- The accepted-byte hash will change again if any later pass touches the policy.
- I had no stored snapshot of the 1637cd05 bytes to diff against, so I confirmed the scope from the two Edit calls (one line each) and the unchanged line count. The orchestrator may want to store a diff against its own snapshot.
MANUAL ACTION REQUIRED:
- The human approves the exact accepted bytes (7e034a19…a3dc) before any ACC work order.
- If the human wants the broader reading (upstream gates also refuse repeated job names), that is a new decision.
- The H-ITEM from record 473 is still with the human.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator decides the re-pins to e59ddbe5…. Then come the remaining domain-engineer, hadoop, spark and test-engineer orders, one combined code-reviewer review, and human acceptance.