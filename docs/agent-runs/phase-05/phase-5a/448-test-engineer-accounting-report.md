# Record 448: test-engineer 5A-TE-21 — record 441 F-1 (binding accounting) and F-4 (selftest 3b): COMPLETE

Stored by the orchestrator. Order `442`. tests/** only; no expected value changed.

**Orchestrator verification (observed):** binding spec 2751ffa7… (was c4d897a1…), tool 561fc812… (was 414d4e08…; diff `448-reference-tool-te21.diff`, 154 lines, against the stored 414d4e08 snapshot); vectors 669fdfbc… and ReferenceJson 6ff62ef9… unchanged; the owner's temporary `.orig-442` backup is absent; marker 2026-11-10 12:34:00 (owner's `sbt check` exit 0: contractTests 2176, core 2511, core212 2511, hadoop 2201, sparkAnalytics 177 per owner). Failure-input accounting is now asserted at 76 fully / 42 partly / 7 not bindable (record 441 annotation matches). Orchestrator observation on tool 561fc812 (script output `448-orchestrator-controls-observed.txt`): binding rerun "Tests: succeeded 1244, failed 0" exit 0; `--check` "vectors file matches" exit 0; all 25 controls "vectors file DIFFERS" exit 1; selftest "TOTAL 3741 checks: 3741 passed, 0 failed; 0 findings" exit 0.

**Disposition:** record 441 F-1 and F-4 resolved by the owner's evidence; the change is test-accounting and selftest-checker only, with a zero-leaf vector diff — a narrow code-reviewer check of F-1/F-4 follows (order 449). 136 stale STATED line references remain (not written into vectors).

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0 and refreshed the marker at 2026-11-10 12:34:00. F-1 and F-4 are both done, and no expected value changed: the vectors file is still 669fdfbc…, and the leaf diff shows 0 changed, 0 removed and 0 added leaves. Tightening selftest 3b made no existing item fail, so I converted no items. I left the stale STATED line references alone because the fix is not cheap (counts below).

OWNER: test-engineer

WORK ORDER: 5A-TE-21, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/442-test-engineer-accounting-order.txt
- Inputs: record 441 (F-1, F-4) and record 434.
- Build variant: `contractTests` on `core` (Scala 3). The D11 gap (no Scala 2.12 independent binding) is still recorded.
- Policy 7c7b8abd… (DRAFT) is unchanged. I did not touch core or the reference's derivations.

FILES CREATED: none

FILES MODIFIED (sha256 before → after):
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ResolutionReferenceBindingSpec.scala: c4d897a1… → 2751ffa71308ea5f5c63beee060881fa1f3526bb878655616883292d7714a0d6
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py: 414d4e08… → 561fc812e53d16e0d6421daf587d62e7d7ea5e722ad492aab4553f434c9304de
- Unchanged:
  - vectors 669fdfbc45ab4cca45f3d9fda868995afa7d7952adda411d75e32cc0cab2d8db
  - ReferenceJson.scala 6ff62ef9…
  - core ResolutionInvariants 5ae68c67…
  - core ResolutionModel 65636e58…

COMMANDS RUN:
- Reference tool, always `python3 -I -B`, from the repo root:
  - selftest three times;
  - `--check` once;
  - `--check --control <c>` for all 25 controls, each exit code captured with a real `$?` and no pipe;
  - read-only dumps and the leaf diff through `runpy.run_path` with stdin scripts.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`:
  - `contractTests/Test/scalafmt` (formats my spec only) and `contractTests/Test/scalafmtCheck`;
  - `contractTests/testOnly …ResolutionReferenceBindingSpec`, three times: once on the F-1 change alone (ACCOUNTING only), once on the final spec, and once on a deliberately broken copy;
  - `check` once, with no timeout wrapper.
- Read-only `grep`, `sed`, `sha256sum`, `ps`, `pgrep`, `free`, `git status`.

TEST RESULTS:
- **`sbt check`**: exit 0, 613 s, marker 2026-11-10 12:34:00.

| Project | Tests | Result |
|---|---|---|
| contractTests | 2176 | Passed |
| core | 2511 | Passed |
| core212 | 2511 | Passed |
| hadoop | 2201 | Passed |
| sparkAnalytics | 177 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

  Core is now 2511 and spark 177, against 2507 and 173 in record 434. My order did not cause either change; they come from the core and spark work in between.
- **Binding spec**: "Tests: succeeded 1244, failed 0" (same count; the new assertions sit inside existing tests).
  - INDEPENDENT vector checks 3152, 0 mismatching.
  - INDEPENDENT failure-input checks 200, 0 mismatching.
  - SELF-CONSISTENCY vector checks 3251, 0 failing.
- **Broken-copy run (mutation check)**: I removed the open-T-id gap and ran the spec. It printed "succeeded 1243, failed 1", and the failure was ACCOUNTING. I then restored the file and checked that its sha256 was 2751ffa7… again.
- **selftest** on 561fc812: "TOTAL 3741 checks: 3741 passed, 0 failed; 0 findings", exit 0. That is the earlier 3727 plus 1 mode-count check and 13 qualifier-reading cases.
- **`--check`**: "vectors file matches", exit 0.
- **Controls**: all 25 printed "vectors file DIFFERS" and exited 1, `t_reads_researcher_rows` included.
- **Leaf diff**: committed 669fdfbc… against generated 669fdfbc… (10,469,776 bytes). 185,124 leaves: 0 changed, 0 removed, 0 added.

VALIDATION RESULTS:

1. **F-1 (binding accounting).**
   - In `bindFailure`, a failure input listed in OpenUnderPolicy now gets the gap "T-1, T-6, T-7 open under the policy (record 428 B.2)" through a new `OpenGap` helper. That makes #77 Partial.
   - The ACCOUNTING test now asserts every count; drift fails instead of only printing.
     - Vectors: 382 bound, 157 partly bound, 2 not bindable. The partly bound split by gap is: gate 114; UNSAFE_RUN_PATH 6; encoder (vector form) 1; COPY_NOT_WRITTEN 1; COMPLETION_CHANGED 4; COMPLETION_NOT_PRESENT 6; FILE_NOT_PRESENT 9; OUTCOME_NOT_ACCEPTED 12; RUN_DIRECTORY 3; SHA_MISMATCH 1. The 2 not bindable are the inputSha256-only vectors.
     - Failure inputs: **76 bound, 42 partly bound, 7 not bindable**. The partly bound are open-under-policy 1 (#77), encoder 5, encoder plus stand-in (e) 1, and stand-in (e) 35. The not bindable are adapter 1, base not computed 1, and completion-only change 5.
     - The 7 not-bindable labels are pinned exactly: #54, #111, #112, #113, #114, #116, #117.
     - #77 is pinned as the only OpenUnderPolicy input, with disposition Partial(openGap).
   - The negative control "failed invariants emptied" would have lost #77 once #77 became Partial. It now covers Bound inputs plus Partial inputs whose only gap is the open-T-id gap, and asserts that this is 77 inputs.
2. **F-4 (selftest 3b).**
   - `listing_stated` now reads each "exactly [...]" list together with its qualifier:
     - "while DRAFT" or "while this file is DRAFT" marks the DRAFT listing;
     - "[...] once accepted" or "once it is accepted" marks the accepted listing, as does a clause opening "once accepted, …: exactly [...]";
     - "while DRAFT and once accepted" marks both;
     - "While this file is DRAFT, … exactly [...]" marks the DRAFT listing.
   - Which listing an item is checked against:
     - a `draft` item uses the DRAFT listing;
     - a `refusals` item uses the listing of the vector's own state: DRAFT when the run's ACC lacks this file's SHA-256, accepted otherwise.
   - An empty accepted listing passes only on a full statement and only when the text states no non-empty accepted listing. The accepted forms are "once accepted, no rule holds", "no rule holds once accepted" and "once accepted, not refused", with no "by", "other" or "for" after them.
   - New selftest checks:
     - mode counts: 173 draft items; among `refusals` items, 3 in a DRAFT-state vector (x1-failure-a/b/c-draft), 158 accepted non-empty and 23 accepted empty;
     - 13 qualifier-reading cases. I replayed them through the old checker: it gets 6 of the 13 wrong, including record 441's two examples, so the new checks would have caught the old looseness.
   - Existing items newly failing: 0. Items fixed: 0. Items converted to `listed:`: 0.
   - Audit counts are unchanged: 357 full-listing items, 245 stated by the quote, 112 by LISTING_BASIS.
3. **Stale STATED line references: left unchanged.**
   - Of 318 entries, 169 cite no line, 13 cite the right line and 136 are stale (85 distinct ref strings).
   - This is not cheap to fix:
     - the ref strings are part of the LISTING_BASIS and LISTING_CONVERTED keys;
     - several quotes occur more than once in the policy (for example "s11 X-13 :412" resolves to both :46 and :690), so the right line is ambiguous;
     - some refs cite ranges.
   - The refs are not written into the vectors (grep count 0), so leaving them affects no expectation.

ASSUMPTIONS:
- A `refusals` item in a vector whose ACC lacks this file's SHA-256 (draft_of, s2.2 ACC) is that vector's DRAFT listing. This applies to x1-failure-*-draft.
- The re-cited §11 rule "Every example that states no refusal is, once accepted, not refused" (:716 now) counts as a full statement for the two re-cited entries (s2-consequence, x7). That keeps record 434's ruling.

RISKS:
- #77's T-1, T-6 and T-7, and record 441 F-2 and F-3, wait on the human's W-e2/W-e3 decision.
- D11 (no Scala 2.12 binding), the transcribed gate model and stand-in (e) (36 inputs, compared on the listing only) are unchanged.
- The 3b qualifier reading is pattern-based. It covers every form now in the policy and basis texts, but a new phrasing would fail selftest rather than pass silently.
- The 136 stale line refs remain.
- Process notes:
  - Edits were made with Edit and with Python scripts on stdin, on my files only. A formatter hook and `contractTests/Test/scalafmt` reformatted the spec.
  - For the broken-copy run, I made a temporary backup at /home/namkhanh/ScholarChain/tests/contracts/ResolutionReferenceBindingSpec.scala.orig-442 and then deleted it.
  - I killed my first control batch, which captured exit codes wrongly, and a wait loop that matched its own command line. Nothing is left running (checked).
  - The harness wrote long command output to its task files; I wrote no redirection myself. I read no gold file, searched nothing outside the repo and no target directory.

MANUAL ACTION REQUIRED: the orchestrator should observe the selftest, the 25 controls and the binding run on tool 561fc812, vectors 669fdfbc and spec 2751ffa7. The human decision on W-e2/W-e3 is still pending.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer check of F-1 and F-4 on spec 2751ffa7 and tool 561fc812, against this record.