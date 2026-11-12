# Record 595: code-reviewer 5A-CR-B2-RETARGET: REQUEST_CHANGES (order 594)

Stored by the orchestrator. Read-only review; the reviewer has no Bash.

## Verified correct

- **Independence:** literal constants are cross-checked against hash-pinned records 520, 522 and 528, and the validator text comes from code, not the manifest. No tautology was found.
- **Refusal before any transport:** gate at capture:966 runs before `build_real_transport` (1083-1091). The checks require no server, no connection and no TLS handshake, and an unchanged root. The live-seam control reaches transport.
- **Exact recovery:** hunks apply only on an exact, ordered match; O is recovered three ways, each hash-checked; the manifest chain replays byte for byte.
- **Skips:** none that are conditional, except finding 3.
- **Historical checks (6)–(8):** they still test current code.

## Findings (owner test-engineer unless noted)

1. **MEDIUM.** `test_the_gate_refuses_both_stages_on_the_tracked_tree` (624-629) calls `CAPTURE.gate(REPO_ROOT, …)` on the real repository root. If the b2 entry regresses to M or M', the gate passes capture:966 and reads private bytes: the DBLP export (capture:983) or b2's ignored Stage R report (capture:1008-1009). That contradicts order 587 and the docstring. Fix: run it on a temporary executed root under the offline harness, or delete it (631-637 already covers the refusal).
2. **MEDIUM (evidence gap).**
   - Record 593 says "one obsolete assertion was deleted, with its reason", but neither the record nor the file names it.
   - The before-version 93202e39… was never committed. The orchestrator confirmed that no copy survives in the scratchpad.
   - Fix: the owner names the deleted assertion and its reason. The orchestrator records it.
3. **LOW.**
   - The b1 Stage R cache files are read by every run (`base_files`, 315-317; `REAL_B1_STAGE_R`).
   - The b1-isolation checks (854, 882, 896, 884) pass vacuously when those files are absent, on a fresh clone or after b1's 2026-11-26 deletion, with no skip or message.
   - Record 593's "nothing under datasets/cache was read" describes the owner's process, not what the suite reads.
   - Fix: assert the files' presence, or use synthetic stand-ins; correct the docstring. The orchestrator corrects record 593 (see below).
4. **LOW.** Some bite tests fail on the hash pin (227) or on `structural_pass` (282) before their field assertions (229-235, 288-291), and the seam control's `assertRaises` is satisfied by the exit-code assertion (298). Fix: `assertRaisesRegex` on the expected message, or separate the field checks from the pin.
5. **INFO.** `apply_section` would mis-place a zero-count hunk. None exists, and the results are hash-pinned.

## Orchestrator correction to record 593

Record 593's statement that nothing under `datasets/cache` was read refers to the owner's own commands. The suite, as written, copies b1's three Stage R files from the ignored cache on every run. That was already true of the helper before this order, and this retarget kept it.

**Next:** the owner fixes findings 1, 3 and 4 and names the deletion for finding 2 (resumed order 587), then re-review.
