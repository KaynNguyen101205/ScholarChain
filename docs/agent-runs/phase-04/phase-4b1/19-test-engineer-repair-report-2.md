# test-engineer repair report 2, work order 4B1-TEST-3 (stored by the orchestrator, as delivered)

STATUS: COMPLETE. N1 is fixed, both gates are green, and `cmp` found no change in `/tmp/hadoop`. One limit: I did not observe the new tests failing against the old suffix match, because this order forbids mutation runs.

OWNER: test-engineer

WORK ORDER: 4B1-TEST-3, closing N1. Target: `tests/adversarial/hadoop`, in the `hadoop` Test configuration (Scala 3, against `core`). `core212` is not reachable from these tests.

FILES CREATED: None in the source tree. Logs only, listed under MANUAL ACTION REQUIRED.

FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeScratchContainmentSpec.scala

No other source file changed. Nothing was staged or committed. I deleted nothing, ran no mutation and created no scratch copy. `/tmp/hadoop` and the stray .pyc were not touched.

What changed in the spec:
1. Real-job control: the fake ID is now `job_localother_0001`. A real local ID holds only digits, so this ID cannot equal or end any real one, whatever ID a run gets. The assertions are unchanged: 2 findings, naming both the attempts and the staging.
2. Staging match tightened: `endsWith(localId)` became exact equality with `UserGroupInformation.getCurrentUser.getShortUserName + localId`. This rejects `namkhanh<other-digits><id>`. The positive tests still pass against real jobs, so they stay real.
3. New test, "the check reports a different job even when the real ID ends in that job's digits". This is the N1 case, with fixed IDs and no job run. A hand-built layout for `925053961` gives no findings under its own ID, so the fixture is valid. It gives 2 findings for each of the other IDs `1`, `61` and `53961`.
4. New test, "the check rejects staging whose name only ends in this job's ID". Attempts belong to this job, and staging is named for `7925053961`. It gives exactly 1 finding, the staging one, so it isolates the tightened match.

No assertion was weakened.

COMMANDS RUN (through `offline-sbt.sh`, one sbt at a time, repository root):
1. Listing of /tmp/hadoop to tmp-hadoop-before.txt, with the order's exact command
2. "hadoop/testOnly scholarchain.adversarial.hadoop.*"
3. check
4. The same listing to tmp-hadoop-after.txt, then `cmp`

TEST RESULTS:
- Gate 2 (hadoop/testOnly): 66 tests, 66 passed, 0 failed, 6 suites completed, 0 aborted. wrapper_exit=0. `SpikeScratchContainmentSpec` ran 7 tests, all passed.
- Gate 3 (check): wrapper_exit=0. 0 `*** FAILED ***` lines, and 0 `[warn]`, `[error]` or "Exception in" lines. `.claude/.last-test-run` was refreshed at 17:46:37, and no file under `tests/adversarial/hadoop` or `modules/hadoop/src` is newer than it.

markTestRun lines, exact:
[info] markTestRun: contractTests ran 541 tests: Passed
[info] markTestRun: core ran 1052 tests: Passed
[info] markTestRun: core212 ran 1052 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 91 tests: Passed
[info] markTestRun: rag ran 0 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 5 tests: Passed
[info] markTestRun: storage ran 0 tests: Passed

VALIDATION RESULTS:
- `cmp tmp-hadoop-before.txt tmp-hadoop-after.txt`: no output, exit 0. Both files have 139 lines, so `/tmp/hadoop` is unchanged across gates 2 and 3.
- checkScalaBoundary printed "9 projects, 27 classpaths, clean".
- hadoop rose from 89 to 91, matching the 2 added tests.

NOT VERIFIED:
- I did not observe the two new tests failing against the old `endsWith` rule. Reading the code, the old rule gives 1 finding where the first test requires 2, and 0 findings where the second requires 1. That is reasoning, not a run. Code review should confirm it.
- The flake is removed by construction, not by repeated runs. Each gate ran these tests once with one random ID.

ASSUMPTIONS: A real local ID holds only digits. This rests on the observed IDs and on the fact that the job ID shape is `job_local<n>_<s>`. If that changed, the real-job control could only match by holding the literal text `other`.

RISKS:
- The staging check now depends on `UserGroupInformation` naming the same user as the staging directory. It held in this environment. A different user setup, such as `HADOOP_USER_NAME` changing between the job and the check, is unobserved.
- `fabricatedScratch` copies the real layout by hand, so a Hadoop layout change would not update it. The real-job positive tests would still catch that change.
- Carried: the 8 second hang tests can flake under load, the Hadoop layout names could change on an upgrade, and the m4 limit on `hadoop.tmp.dir` and `mapreduce.cluster.temp.dir` stands.
- While `/tmp/hadoop` exists, `IndependentJobSpec` still cannot detect a leak to that name. The before and after listing supplies that evidence for this run.

MANUAL ACTION REQUIRED:
1. `/tmp/hadoop` and `tests/contracts/tools/__pycache__/` remain with the human, unchanged.
2. Archive /home/namkhanh/ScholarChain/modules/hadoop/target/test-engineer-logs-r3/:
   - tmp-hadoop-before.txt
   - tmp-hadoop-after.txt
   - tmp-hadoop-cmp.exit.txt
   - gate2-hadoop-testOnly.out.txt
   - gate2-hadoop-testOnly.exit.txt
   - gate3-check.out.txt
   - gate3-check.exit.txt

BLOCKED-ON OWNER: None.

BLOCKED-ON EVIDENCE: None.

NEXT GATE: Re-review by code-reviewer, limited to this change. Phase 4 is not complete.
