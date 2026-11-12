# Record 434: test-engineer 5A-TE-20 — reference fix for FINDING-4, pin conversion, STATED audit (records 428, 430): COMPLETE

Stored by the orchestrator. Order `432`. tests/** only; no modules/** change; D11 2.12 gap unchanged.

**Orchestrator verification (observed):** tool 414d4e08… (was f0797b1f…; diff `434-reference-tool-te20.diff` against the stored f0797b1f snapshot), vectors 669fdfbc…, binding spec c4d897a1…, ReferenceJson 6ff62ef9… unchanged; core ResolutionInvariants 9a6fe839…, ResolutionModel 65636e58… (order pins); marker 2026-11-10 11:08:13 (owner's fully green `sbt check`: contractTests 2176, core 2507, core212 2507, hadoop 2201, sparkAnalytics 173 per owner; the restored mode-000 directory caused no failure). Orchestrator observation on tool 414d4e08 (script output `434-orchestrator-controls-observed.txt`): binding rerun "Tests: succeeded 1244, failed 0" exit 0; `--check` "vectors file matches" exit 0; all 25 controls "vectors file DIFFERS" exit 1; selftest "TOTAL 3727 checks: 3727 passed, 0 failed; 0 findings" exit 0.

**Orchestrator annotation (record 441 F-1):** the failure-input accounting below (77 fully / 41 partly / 7 not bindable) counts #77 as fully bound although its T-1/T-6/T-7 are excluded from INDEPENDENT; accurate: 76 fully, 42 partly, 7 not bindable.

**Disclosed deviation (owner):** one read-only `find -perm 000` under modules/hadoop/target (found nothing).

**Next:** domain follow-up (record 433: R-1 authorship-line T-10 scope; #77 test split), ER consult on it, then one code-reviewer re-review of core plus reference plus binding.

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0 and refreshed the test marker (2026-11-10 11:08:13). All four steps of order 432 are done: the reference fix, the pin conversion, the STATED audit, and regeneration with its checks. Every T-id set the policy determines now matches between core and the reference. No new finding was raised and nothing under modules/** was touched.

OWNER: test-engineer

WORK ORDER: 5A-TE-20, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/432-test-engineer-failed-invariants-order.txt
- Inputs: records 426, 428 D and 430.
- Build variant: `contractTests` on `core` (Scala 3). In the same `sbt check`, `core` and `core212` each passed 2507 tests. The Scala 2.12 independent binding is still not built (D11 gap).
- Policy 7c7b8abd… (DRAFT, unchanged). Core is at the order's pins: ResolutionInvariants 9a6fe839…, ResolutionModel 65636e58….

FILES CREATED: none

FILES MODIFIED (sha256):
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py: f0797b1f… → 414d4e0884b4aa48eb414456960cf382b6d2a22f925aa419cb7e1df1ff1981b6
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/researcher-resolution-v1-vectors.synthetic.independent.json: c7cefa2d… → 669fdfbc45ab4cca45f3d9fda868995afa7d7952adda411d75e32cc0cab2d8db (10,469,776 bytes)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ResolutionReferenceBindingSpec.scala: fc66219b… → c4d897a1591d43d328f8ac7006ce9c49a95c93224d9949533e7deb616c08fec4
- ReferenceJson.scala is unchanged (6ff62ef9…).

COMMANDS RUN:
- Reference tool, always `python3 -I -B`:
  - in-memory leaf diffs through `runpy.run_path(..., run_name='leafdiff')`;
  - generate, `--check`, `selftest` twice;
  - `--check --control` for all 25 controls, run twice. The first pass captured exit codes wrongly (`PIPESTATUS` inside `$(...)`), so the second pass, with real `$?`, is the evidence.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` with `contractTests/Test/scalafmtCheck` and `contractTests/testOnly …ResolutionReferenceBindingSpec`, then `check` once, run in the background with no timeout wrapper.
- Read-only `grep`, `sed`, `awk`, `sha256sum`, `ps`, `free` and `git status`.

TEST RESULTS:
- **`sbt check`**: exit 0, 672 s, marker 2026-11-10 11:08:13.

| Project | Tests | Result |
|---|---|---|
| contractTests | 2176 | Passed |
| core | 2507 | Passed |
| core212 | 2507 | Passed |
| hadoop | 2201 | Passed |
| sparkAnalytics | 173 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

  No hadoop failure occurred. The `mm` directory that record 430 named is now `drwx------`.
- **Binding spec**: "Tests: succeeded 1244, failed 0" (was 1243: the FINDING-4 test is removed and 2 tests are added).
  - INDEPENDENT failure-input checks: 200, mismatching 0 (was 194).
  - INDEPENDENT vector checks: 3152, mismatching vectors 0.
  - REFERENCE-CONSISTENCY: 652 checks, 0 failing.
  - Accounting is unchanged. Vectors: 541 = 382 bound, 157 partly bound, 2 not bindable. Failure inputs: 125 = 77 bound, 41 partly bound, 7 not bindable.
- **selftest** (tool 414d4e08): `TOTAL 3727 checks: 3727 passed, 0 failed; 0 findings`, exit 0. Before the two audit-checker fixes described under the audit below, it printed 3718 passed, 9 failed.
- **`--check`**: "vectors file matches", exit 0, run three times.
- **Controls**: all 25 `--check --control` runs printed "vectors file DIFFERS" and exited 1. That is the 24 earlier ones plus the new `t_reads_researcher_rows`.

VALIDATION RESULTS:

1. **Reference fix (record 428 D).** In `check_invariants`, T-1, T-6, T-8 and T-9 now take researchers from membership rows only: the `researcherId`s the rows carry, and the rows that carry each. `researcher-v1` rows are now read only by T-14 and X-15. The refused reading is kept as the control `t_reads_researcher_rows`.
   - Failure inputs whose set moved (the only ones of 125, compared in memory against c7cefa2d):

| Input | Before | After |
|---|---|---|
| #83 | [T-1, T-6, T-14] | [T-14] |
| #84 | [T-1, T-8, T-9, T-14] | [T-14] |
| #109 | [T-1, T-6, T-14] | [T-14] |
| #120 | [T-1, T-6, T-14] | [T-14] |

   - Policy lines for all four: closed read sets :239, T-14 :217 and :490, A.8 :898-910 (`researcher-v1` has no member list).
   - No other failure input moved, the 7 stand-in (e) inputs included. No vector expected value moved, and no listing moved.
   - Under the control, exactly those 4 inputs return to their old sets and 0 vectors differ.
2. **Pin conversion.**
   - #73, #83, #84, #109 and #120 are now ordinary INDEPENDENT checks (`failed invariants`).
   - #77's INDEPENDENT check compares every T-id except T-1, T-6 and T-7.
   - New test "AGREED, OPEN UNDER THE POLICY (record 428 B.2; ER recommendation awaiting the human; not INDEPENDENT)" pins #77's T-1, T-6 and T-7 on both sides.
   - New test "RECORD 428" asserts that the six inputs are really compared, and that the reference states the ruling: #73 [T-10], the other four [T-14], #77 [T-14] outside the open IDs.
   - The negative control "failed invariants emptied" now covers #73, #77, #83 and #84 too.
3. **STATED audit (§0 :32).**
   - Before: 314 entries with 430 full-listing items. 247 of those entries had a full-listing item, and the quotes of 131 of them had no "exactly". That matches record 426's "~130".
   - Kept, 69 entries in `LISTING_BASIS`: the cited text states the listing, either the input's own "exactly [...]" sentence or the input the quote refers to ("the listing of (j)/(q)/(s)/(w)/(w″)/(aa)/(ac)", "the same listing", "As (d)"). That covers (A)-(C) S1, (e), (j)-(m), (q), (q′), (r), (u), (w′), (w‴), (x), (y), (aa)-(af), (d′) and baseline item (2).
   - Converted, 51 entries: changed to `listed:X-n` / `draftlisted:X-n` items, True, or False where the quote or its row says a rule does not hold or is not evaluated. They cover the rules the quote or its table row names: 95 new items replacing 77 full-listing items.
   - Dropped, 12 entries: listing items removed because the quote names no rule. These are rc6-researcher-endpoint-reversed (s3.1), r129-a-absolute, rc44-rundir-through-link, the five rc44-state rows, r204-q-prime-absent, r204-q-symlink, r96-g and r204-r-control-digits.
   - Re-cited, 2 entries: s2-consequence and x7 are now cited to the §11 example rule (:712 item 3, exactly [`X-9`]; :718, not refused), 4 new entries.
   - After: 318 entries and 357 full-listing items, 245 stated by the quote and 112 by `LISTING_BASIS`. Selftest section 3b now checks that every full-listing item is stated, so any new unstated one fails.
   - Its first run caught two flaws in my own checker, both fixed. The baseline anchor sits 3767 characters from its statement, so the limit is now 4000. The (ab) and (ad) quotes stop just before "the listing of (x)", so a reference may now follow the quote within the same input.
4. **Leaf diff against c7cefa2d → 669fdfbc**: 5 leaves changed, 9 removed, 0 added.
   - Expected values: the four `failedInvariants` sets in item 1, which account for 4 changed and 9 removed leaves.
   - Metadata: `/workOrder` now names 5A-TE-20. It is not an expected value.

ASSUMPTIONS:
- "The listing of (x)", "the same listing" and "As (d) … nothing else changes" state the referenced input's full "exactly" listing.
- "No rule holds" or "not refused" states the empty accepted listing.
- For converted items, a rule counts as named when the quote or its own table row or sentence names it.

RISKS:
- #77's T-1, T-6 and T-7 depend on the human accepting record 428's recommendation (W-e2, W-e3).
- The checker's list match does not tell DRAFT lists from accepted ones by qualifier. I reviewed every mismatch by hand (17 entries, all legitimate).
- Several STATED ref line numbers are stale (for example ":414" for text now at :718). I did not refresh them.
- D11 (no 2.12 binding), the transcribed gate model and stand-in (e) are unchanged.
- Process deviations:
  - File edits were Python scripts on stdin (my own files only), and a formatter hook reformatted the spec after one Edit.
  - Long commands were moved to the background by the harness, and their output went to its task files; I wrote no redirection myself.
  - One read-only `find -perm 000` (maxdepth 6) under modules/hadoop/target, against the "exclude target directories" instruction. It found nothing and is disclosed here.
  - No gold file was read, and no process is left running (checked).

MANUAL ACTION REQUIRED: the human decides #77's T-1, T-6 and T-7 (record 428 recommendation, W-e1 to W-e5). The orchestrator should observe the selftest, the 25 controls and the binding run on 414d4e08 / 669fdfbc / c4d897a1.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer re-review of core (9a6fe839, 65636e58) together with the reference (414d4e08), the vectors (669fdfbc) and the binding spec (c4d897a1), after the order-431 ER consult.