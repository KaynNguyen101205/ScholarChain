# 4E step 8: code-reviewer final delta check 02 (APPROVE) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4E-REVIEW-FINAL-2, a read-only delta check of the repairs to final-review findings 1, 2, 3 and 5 (records 31 to 34 in /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/). The rules of order 29 apply.
- Build variants: modules/hadoop (JOBS.md only); tests/adversarial (Scala 3, test-only, against core and hadoop); standard-library Python. No core, core212, Spark or build change.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only.
TEST RESULTS: I ran nothing. Retained gate a2, as read:
- gates/a2/a2-check.exit.txt reads `exit=0`.
- a2-check.out.txt:5648-5657: 9 markTestRun lines, all Passed: contractTests 696, core 1451, core212 1451, hadoop 1175, sparkAnalytics 5, the rest 0. Then `[success] Total time: 399 s`. No `*** FAILED ***` or `[error]` lines.
VALIDATION RESULTS:
(1) Repaired findings
- Finding 2 is fixed. JOBS.md:990 now states "`INPUT` = `ACCEPTED` = `block-input` lines read", and that no driver invariant names ACCEPTED. This matches CandidateJoinJobs.scala:197-198. The zero list at :993 is unchanged and still accurate.
- Finding 5 is fixed. JOBS.md:1067 (R-14) now names link `family` and `level` as unchecked against `blockId`, neither in the record nor in the in-run merge. This matches CandidatePublication.scala:976-1008.
- Finding 1 is fixed.
  - CandidateExpectationAdversarialSpec.scala:74-80 now uses `committedConfig("demo-a.conf")` and `committedConfig("demo-b.conf")`. Those resolve to tests/adversarial/hadoop/expected/configs (CandidateAdversarialSupport.scala:179-180).
  - In a2-check.post.sha256 and raw-4e-delta.sha256, both copies hash to the recorded config SHA-256 values (53135da6… and fedee463…). So the expectation files' `config.sha256` stays valid.
  - The only "docs/agent-runs" text left in tests/adversarial/hadoop/src is the comment at spec line 77. The other match, tools/expected_openalex_demo.py, is pre-existing 4D tooling and contains no candidate-demo dependency.
- Finding 3 is fixed.
  - candidate_expected.py:2052-2066: INTERPRETED now holds only the five J05i and J05s catalog counters that JOBS.md names without a value.
  - `_job` (:2289-2293) fills every README counter with an explicit value, 0 unless set.
  - run_counters sets J06a ACCEPTED to the block-input lines (:2348) and J06b ACCEPTED to 0 (:2363). Both agree with JOBS.md:990-993.
  - candidate-demo-a.expected.json: `interpretedCounters` lists only those five, and CandidateCapJob ACCEPTED is 0 (:5284).
  - Each of the 10 expectation files has 63 `ScholarChainIngest/` entries (7 jobs × 9 README counters). None still contains "as KEPT".
  - counterDifferences value-asserts every counter outside the interpreted set (CandidateAdversarialSupport.scala:527-560), so the README counters are now value-asserted.
- New defects: none found. The spec header (:27-30) and the script comment (:2046-2051) describe the new classification accurately.
(2) Gate a2 is valid
- The exit file reads exit=0, and hashes/a2-check.diff.txt is empty, so the bracket is identical.
- The tree a2 tested is the final delta: the a2 post snapshot and raw-4e-delta.sha256 agree on JOBS.md (4e24bef3…), both demo expectation files, both config copies, the spec (790d5681…) and candidate_expected.py (3062f1b1…).
(3) The step 7 runs remain valid
- These files are identical in h2-check.post and a2-check.post:
  - every modules/hadoop/src/main and modules/core/src/main hash;
  - the policy documents, build.sbt and project/*;
  - the runner and support sources the runs used: LocalCandidateRunner, LocalPipelineRunner, LocalSourceRunner, LocalIdentifierRunner, LocalRunSupervisor and CandidateTestSupport.
- Between h2 and a2 only documentation and test-side files changed. So the P3 and demonstration runs made on the h2 tree still hold for the final tree.
- raw/recompare/exits.txt shows 4× exit=0. demo-a-target.txt and demo-b-raw.txt both read "0 difference(s); 0 interpreted counter reading(s) differ".
- The delta list is refreshed: raw-4e-delta.sha256 now includes the two config copies (lines 84-85), and the step 7 versions are kept as *.step7.*.
ASSUMPTIONS: I relied on the retained copies under gates/a2 and raw/recompare as the observed outputs. I did not re-derive the structural JSON diff of the 10 regenerated files that 34 reports. I spot-checked demo-a instead.
RISKS:
- The five interpreted catalog counters (J05i ATTACHED_GROUP, ATTACHED_CONFLICT_K, ATTACHED_CONFLICT_M, SINGLE_SUBJECT_VALUES; J05s ATTACHED_CONFLICT_S) are still not value-asserted. They agreed in a1, a2 and the recompare.
- RR-4E-1 is unchanged and now fully stated.
MANUAL ACTION REQUIRED: Carried finding 4. Add a .gitignore rule (build-engineer), and the human or orchestrator must exclude tests/contracts/tools/__pycache__/ when staging the 4E commit.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Human acceptance of 4E.

VERDICT: APPROVE

FINDINGS

1. Findings 1, 2, 3 and 5 of record 30 are resolved. Files and lines are given under VALIDATION RESULTS (1). No new defect was introduced.

2. LOW, carried (record 30 finding 4): /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc still exists, and .gitignore has no rule for it. It is now stale relative to candidate_expected.py (3062f1b1…).
   - Impact: it could be committed by mistake.
   - Owners: build-engineer (the .gitignore rule) and the human or orchestrator (exclusion at staging).

3. INFO, carried (record 30 findings 6 and 7): the SCHEMA_FAILURE invariants can never fail, and run (b) does not exercise the oversize ladder or P2 on the real samples.
   - Both are disclosed. No action is required for 4E.
   - Owners: hadoop-engineer (optional) and the orchestrator (handoff limitation).
````
