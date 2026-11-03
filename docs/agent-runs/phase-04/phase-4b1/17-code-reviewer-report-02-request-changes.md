# code-reviewer report 02, work order 4B1-REVIEW-2 (stored by the orchestrator, as delivered)

VERDICT: REQUEST_CHANGES

F1 is closed in behavior: the new spec fails for the F1 mutation for the right reason. The repair itself added one Medium defect (N1), a control test that fails falsely on about 1 in 10 runs. N1 blocks approval. The m4 limit, the final check and the `/tmp/hadoop` incident do not block.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B1-REVIEW-2, limited to the F1 repair. Variant: hadoop Test configuration, Scala 3.
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. I used read-only file tools only.
TEST RESULTS: None run by me. Supplied check: contractTests 541, core 1052, core212 1052, hadoop 89, sparkAnalytics 5, all Passed, wrapper_exit=0.

## Findings

### N1. Medium: the different-job control fails falsely when the real job ID ends in 1
- **File and line:** `/home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeScratchContainmentSpec.scala:55` and `:99-102`.
- **Cause:** the control passes the fake ID `job_local1_0001`, so `localId` is `"1"`. Line 55 matches with `endsWith(localId)` against the real staging parent `namkhanh<id>`. That parent ends in the real job's local ID, as the green positive test shows.
- **Concrete failure input:** a run whose job gets a local ID ending in 1, such as `925053961`. The parent is then `namkhanh925053961`, so `stagingMarkers` is non-empty and `noStaging` is None. Findings then has 1 entry, and line 100 fails with "Expected 2, but got 1". Line 102 would fail too.
- **Likelihood:** the ID is random and the spec runs one job per run, so about 1 run in 10. Four of the 68 real IDs in the incident listing end in 1: 1187020321, 1696156731, 504475591, 925053961. This comes from reading the code and listing. The five recorded passes (gate 1, gate 2, c0, m4) simply did not hit it.
- **Expected impact:** `check` goes red with no defect, `markTestRun` writes no marker, and the failure reads as a containment problem.
- **Owning agent:** test-engineer. The fake ID must not be able to match as a suffix of a real one, for example a non-digit local ID.

### N2. Low: the archived mutation script cannot replay the mutation runs alone
- **File and line:** `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/raw/review-repair/mutation-run.sh:3-6`.
- **Concrete failure input:** replaying it without the scratch copy's `modules/hadoop/src/test/resources/core-site.xml`. That file redirected `hadoop.tmp.dir` in every run, and it is not in the evidence. It exists only in the session scratchpad.
- **Expected impact:** a replay would behave differently, sending writes to Hadoop's true `hadoop.tmp.dir` default. Report 15 discloses the file in prose, so this is a replay gap and not a dishonest claim.
- **Owner:** orchestrator.

## Decisions

**1. F1 is closed.**
- **Right reason in m1:** the failure is at line 75, so the job succeeded and verified first (lines 73-74). The message names `hadoop-tmp`, `hadoop-tmp/local` and `hadoop-tmp/staging` as "not a real directory".
- **Precision:** m2 and m3 each name only the removed path. m2 stayed inside the work directory (`hadoop-tmp/mapred/local`, by inference from the log and config), so the spec caught a layout change there rather than a leak.
- **Mutation validity:** each run recompiled the mutated source, and line numbers 75 and 100 match the final file. The scratch copy has the same lines 55, 99 and 100. `core-site.xml` does not undermine m1, because the failure depends only on what is missing from the work directory.
- **Controls:** the empty-directory and link controls are real and correctly built. The different-job control is real but has N1.
- **Vacuity:** no assertion is vacuous. The `wrongParents` branch has no negative control, but it runs against 3 real attempts on the passing path.
- **Wiring:** the one-line HadoopTestWiringSpec change is correct and needed.

**2. The m4 limit is acceptable and honestly reported, and it does not leave the human boundary unprotected.**
- Local and staging, the two scratch paths this job actually uses, are both protected by the spec. m4 removes settings this job does not write through.
- The redirected `hadoop.tmp.dir` holds 18 regular files from 9 jobs, and all 9 IDs fall in the m1 window of the incident listing. No m4 job left a regular file there. Empty directories are not visible to my tools.
- Report 15 states that m4 did not exercise the true default. Only that key's value differs, so I accept this for the spike. It does not carry over to the real DBLP jobs, which will need their own containment check.

**3. Gate 2 is valid for the final tree.**
- wrapper_exit=0, with no [warn], [error], `*** FAILED` or "Exception in" lines.
- hadoop 89 = 64 + 22 + 3. All 5 new tests pass. scalafmt checked the 2 changed sources, and the boundary check is clean.
- No recompile occurred after gate 1, so no source changed in between.
- `.claude/.last-test-run` is newer than every hadoop test source, and the 07 inventory is newer than the marker.
- 07 and 03 differ in exactly the two named hashes, and the other 17 match. I did not recompute hashes.
- A fix for N1 invalidates this gate for the new final tree.

**4. Incident: the delivered code neither caused nor depends on `/tmp/hadoop`.**
- **Cause:** the m1 and m3 mutants deleted the staging setting in the scratch copy.
- **Timing:** entries fall only in 17:34:03-17:34:22 and 17:35:10-17:35:29, matching the m1 and m3 end times. That is 34 jobs each, and 3 + 68×2 = 139 directories. Nothing dates from gate 1, c0, m2, m4 or gate 2.
- **No dependency:** gate 1 passed at 17:32:10 and c0 at 17:33:48, both before the directory existed. The m1 log confirms `"/tmp" -> HashSet()` at its start. Gate 2 passed with the directory present.
- **Real tree adds nothing:** the 139 entries match before and after check, and the staging directory's time stays 17:35:29.
- **Weakening, limited to one place:** while the directory exists, `IndependentJobSpec.scala:108-113,182-185` cannot detect a leak to the name `hadoop`. m3 proves it: it wrote there and the test stayed green. That test's pass is no evidence about `/tmp/hadoop`.
- **What still works:** a new top-level name would still fire. SpikeScratchContainmentSpec and `IndependentJobSpec.scala:178-179` read work directories and are unaffected. No code change is needed. Around the next check, keep the before and after listing, because that is what supplies this evidence.
- The directory stays for the human.

**5. F2 to F4 stay as dispositioned in E/13.** The final inventory is now 19 files.

VALIDATION RESULTS: I read the two changed files, reports 14 and 15, all mutation logs, gate logs, listings and the scratch `core-site.xml`. Each finding was checked against the files.
ASSUMPTIONS: job IDs are uniformly random in their last digit, supported by the incident sample.
RISKS, carried: the 8-second hang tests can flake under load, and the Hadoop layout names in the new spec could change on an upgrade.
MANUAL ACTION REQUIRED: None beyond what is already with the human (`/tmp/hadoop`, the .pyc).
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None.
NEXT GATE: test-engineer fixes N1, then the hadoop gate and integrated check with the `/tmp/hadoop` listing around it, then re-review limited to that change. Phase 4 is not complete.

---

Orchestrator disposition:
- N1: routed to test-engineer (18-review-repair-work-order-2.txt).
- N2: orchestrator. The scratch core-site.xml is archived as raw/review-repair/mutation-core-site.xml.
