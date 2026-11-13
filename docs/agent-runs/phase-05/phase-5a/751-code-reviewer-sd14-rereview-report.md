# Record 751: code-reviewer 5A-SD14-REREVIEW (order 750): APPROVE

Stored by the orchestrator. The report text is the reviewer's, apart from this header and the orchestrator note at the end.

VERDICT: APPROVE

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-SD14-REREVIEW (record 750). The orchestrator stores this report as record 751.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I have no Bash, so I used only Read, Grep and Glob.
TEST RESULTS: I ran nothing. I reviewed the recorded outputs l3-controls-run2.out.json, select-development-controls-run3.out.json, l3-scan-r2-c4-32b660f.json and l3-scan-r2-c4-32b660f.console.json.
VALIDATION RESULTS: F1 to F5 are resolved, with no regression found. Details are below.
ASSUMPTIONS: The files I read are the bytes the order names. I cannot compute SHA-256, so the orchestrator should recompute the four tool hashes before storing this record, as it did for record 746.
RISKS: Residuals N-1 to N-5 below. None blocks the freeze-commit L3 runs.
MANUAL ACTION REQUIRED: Recompute the hashes (33d84e5a…, 6c587f68…, c6b6a8ff…, 66c1c4ce…). The human reviews the 43 testResources and 887 "other" hit paths, which are unchanged from record 746 I-4.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The L3 scan runs on the freeze commit's tree, before and after the freeze commit, with rev 2 (33d84e5a…).

## Files I did not open (order 745's "Do NOT open" list)
- I did not open any of the four membership files.
- I did not open anything under /home/namkhanh/scholarchain-er-gold, any return CSV, or any run data under modules/hadoop/target or docs/agent-runs/phase-04/**/raw.
- From the scan output I read only path names and counts. I read no identifier value.
- One search touched the repository: a Grep for the text "SYN-" outside docs/, which listed matching file names only.

## F1 to F5

**F1 (MEDIUM): resolved.**
- `path_class(p, data)` in pool/l3_content_scan.py lines 59-74 classes any blob outside docs/ that contains `SYN-` as `fixtures`, which refuses.
- I checked the content rule against the repository. The 68 non-docs files containing `SYN-` are all prompts, entity-resolution, tests/evaluation, tests/matching or the three files F1 named. None is a Hadoop or Spark earlier-phase fixture, so the rule does not refuse Phase 3 or 4 samples.
- The three F1 paths are now C2 and C3 examples (l3_controls.py lines 47-49). They are classed `fixtures` and give REFUSE_FREEZE in l3-controls-run2.out.json.

**F2 (MEDIUM): resolved.**
- l3_controls.py lines 72-73 record the hashes of the controls file, l3_content_scan.py and select_development_set.py. select_development_controls.py lines 145-146 record the controls file and the selection tool.
- The recorded values match order 750:
  - l3-controls-run2: controls 6c587f68…, l3 33d84e5a…, selection 66c1c4ce…
  - select-development-controls-run3: controls c6b6a8ff…, selection 66c1c4ce…
  - scan output: toolSha256 33d84e5a…, selectionToolSha256 66c1c4ce…
- The builder that l3_controls imports through `protected_ids` is pinned by `sel.load_builder` (select_development_set.py lines 91-93, 1a478062…).
- Run 3's 6a and 6b results equal superseded run 2's results.

**F3 (LOW): resolved.**
- The "fixture" path word is gone (`PATH_WORDS` at line 55).
- Earlier-phase fixtures without `SYN-` content fall to testResources (datasets/tests/**, any path containing /src/test/) or to other (docs/**). C2 checks these cases with datasets/tests/dblp_raw_fixtures.py, modules/hadoop/src/test/resources/fixtures/x.xml and docs/…/phase-4e/fixtures/x.json, and all three give PASS in C3. This matches EV §13's example.

**F4 (LOW): resolved.**
- At line 65, any path under docs/agent-runs/phase-05/phase-5a/pool/, and any path with a component containing "development" or "synthetic" (docs/ included), is classed `fixtures` before the docs/ rule.
- C2 and C3 cover pool/all-24-package.membership.txt and a tracked docs/…/development-b2-01.membership.txt, and both refuse.

**F5 (LOW): resolved.**
- The scan is factored into `scan(entries, dev_bytes, ids)` (lines 131-157) and `guard_output` (lines 160-165), and `main` uses both.
- C3 drives `scan()` once per example path and asserts both the decision and the class count. A regression that dropped `fixtures` from `refused` would now fail C3 on every fixtures example. C3 also covers a clean tree (PASS) and a hit in the development membership alone (REFUSE).
- C4 shows that `guard_output` stops on a protected value and passes clean text.
- C5 runs `main` end to end with `git`, `protected_ids` and `tree_entries` replaced, and with POOL and DEV_MEMBERSHIP pointed at the scratch directory. A refusing hit gives exit 4 and writes the output. A clean tree gives exit 0. A protected value in a path gives exit 3 with nothing written.
- realPoolUnchanged is true.

## Rev-2 class rules against EV §13
- **Refusing classes:** prompts/**, modules/entity-resolution/policy/**, and fixtures. Fixtures means pool/**, any path with a development or synthetic component, modules/entity-resolution/**, tests/evaluation/**, tests/matching/**, and any non-docs blob containing `SYN-`.
- **Listed for the human:** testResources and other.
- This matches §13's three refusing classes and its "earlier phase's sample fixture" example.
- The refactor of `protected_ids` and `tree_entries` from rev 1 is behavior-equivalent: an inlined variable, a moved import and two merged functions.

## Rev-2 scan output against rev 1 (C4 tree e3551abd…)
- Both scans counted 10,362 blobs, with classes prompts 0, policy 0, fixtures 0, testResources 43 and other 887.
- Both outputs list 881 docs/ hit paths and 49 non-docs hit paths.
- The difference in raw line counts (955 against 960) is accounted for by the schema change: `developmentMembership.hitsByType` became `developmentMembershipHitsByType`.
- The development membership has 0 hits of every type, and its digest 463b2fbc… is unchanged.
- The decision is PASS. Record 747's claim of identical counts and paths is consistent with this.

## New residuals (informational, no change required)
- **N-1.** A docs/ blob with `SYN-` content is classed "other" by design, and C2 asserts it with the 770-record example. A tracked evidence copy of a synthetic fixture under docs/ would therefore be listed for the human, not refused. This is a reasonable reading of §13, which treats evidence records as "other". The human may note it.
- **N-2.** The development/synthetic path words also match docs records, for example 570-development-supply-measurement.md. A future record with such a name that quotes an identifier would refuse. This fails closed. The tracked development membership must keep "development" in its path to stay in a refusing class.
- **N-3.** `guard_output` (lines 160-165) uses the matcher's boundary rule, and this is unchanged from rev 1. A protected value glued to [A-Za-z0-9_] inside a hit path would not stop the write. Neither would a value placed after a `\uXXXX` escape from `json.dumps` with ensure_ascii. A plain substring check over the output would be strictly stronger, at little cost.
- **N-4.** No rev-1 copy of select_development_controls.py is kept in pool/superseded/, so I could not verify byte for byte that rev 2 "adds the hash lines only". The evidence I have is consistent with that claim: the print call moved from line 145 (cited in 746) to line 147, and the 6a and 6b results are identical. Keeping the rev-1 bytes, or recording the diff, would close this.
- **N-5.** This carries over from record 746 F4. pool/ is still not in .gitignore. Rev 2 makes an accidental commit refuse at L3, but only at the freeze scan, and the git history would keep the files. If the human wants the entry, build-engineer owns .gitignore.

## Files reviewed
- pool/l3_content_scan.py, pool/l3_controls.py, pool/select_development_controls.py
- pool/superseded/l3_content_scan.r1.py, pool/superseded/l3_controls.r1.py
- pool/l3-controls-run2.out.json, pool/select-development-controls-run3.out.json, pool/l3-scan-r2-c4-32b660f.json, pool/l3-scan-r2-c4-32b660f.console.json
- 747-sd14-selection-and-l3-runs.md
- modules/entity-resolution/policy/er-evaluation-v1.md (§10 and §13)

## Orchestrator note

- **Hashes recomputed before storing:**
  - `l3_content_scan.py` 33d84e5a…;
  - `l3_controls.py` 6c587f68…;
  - `select_development_controls.py` c6b6a8ff…;
  - `select_development_set.py` 66c1c4ce….

  All four equal order 750.
- **N-4 closed.** The orchestrator rebuilt rev 1 of `select_development_controls.py` by reversing the one edit, which replaced the print line with the hash lines plus the print. The result hashes to `0ca89a4cd0383dafd48c28e0c95fbf5b46d136bdb17b5177aa7fef51f2f5b6af`, which is the rev-1 value in order 745. So rev 2 adds the hash lines only. The rebuilt bytes are kept as `pool/superseded/select_development_controls.r1.py`.
- **N-3, checked empirically.** The orchestrator ran a plain substring check, with no boundary rule, of all 716 protected values. It covered:
  - the selection report;
  - the real-run, control and L3 outputs in pool/;
  - the development membership;
  - records 745 to 751.

  Every file has 0 matches. A stronger guard in the tool remains a suggestion for the human.
- **N-5 is open for the human.** It asks for a `.gitignore` entry for pool/, which build-engineer owns. Every commit in this lane uses an exact allowlist that excludes pool/.
