# hadoop-engineer repair report, order R2 (stored by the orchestrator, as delivered)

STATUS: COMPLETE

OWNER: hadoop-engineer

WORK ORDER: R2 of docs/agent-runs/phase-04/phase-4b1/10-repair-work-orders.txt, refuse an unresolvable work directory with SpikeRefused. Target is the `hadoop` project, Scala 3, Test configuration. R1 was ignored as withdrawn.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/hadoop/target/hadoop-repair-logs/r2-gate1-testOnly.out.txt (generated log; the wrapper exit status is in the file)
- /home/namkhanh/ScholarChain/modules/hadoop/target/hadoop-repair-logs/r2-gate2-check.out.txt (generated log; the wrapper exit status is in the file)

FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpike.scala: two new refusals in checkedWorkDir, before toRealPath and before any write.
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpikeSpec.scala: 3 new tests and one helper. No existing test changed.
tests/** was not edited. Nothing was staged or committed, and HEAD is still fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d.

The fix contains no catch. `existing` is still found with NOFOLLOW_LINKS, then:
    if (!Files.exists(existing)) throw new SpikeRefused(s"work directory $root cannot be resolved at link $existing")
    if (existing != root && !Files.isDirectory(existing)) throw new SpikeRefused(s"work directory $root cannot be resolved below file $existing")

Beyond the dangling link named in the order, I also covered two other forms of "cannot be resolved": a symbolic link loop, and a path that continues below a regular file. The first new check covers the loop. The second is a separate new check for the regular-file case, so please confirm it stays in scope. I did not run the old code on either case, so I cannot state their earlier exception type.

COMMANDS RUN (repository root, Java 17, ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh):
1. SBT_TIMEOUT=300 ... "hadoop/Test/scalafmt" "hadoop/testOnly scholarchain.hadoop.spike.* scholarchain.adversarial.hadoop.*"
   wrapper_exit=0. Formatted 2 sources and compiled 2.
2. ... check (wrapper default timeout)
   wrapper_exit=0, total 29 s, completed 5:14:43 PM. Marker written 17:14:43, after the last source edit at 17:13:10.

TEST RESULTS:
Gate 1: 81 tests run, 81 succeeded, 0 failed, 0 canceled, 0 ignored, 0 pending. Suites completed 6, aborted 0. All tests passed.

Named tests observed passing in gate 1:
- SpikeRefusalSpec, "a dangling symbolic link that points outside the target is refused"
- "a dangling symbolic link fails closed: no mapper starts and nothing is written"
- "a dangling symbolic link at the output path is refused"
- "a dangling symbolic link that points inside the target is refused with no write" (new)
- "a symbolic link loop is refused with no write" (new)
- "a work directory below a regular file is refused with no write" (new)
I did not reproduce the original failure myself. The defect comes from your report and the order.

Integrated check, markTestRun lines exactly as logged:
[info] markTestRun: contractTests ran 541 tests: Passed
[info] markTestRun: core ran 1052 tests: Passed
[info] markTestRun: core212 ran 1052 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 84 tests: Passed
[info] markTestRun: rag ran 0 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 5 tests: Passed
[info] markTestRun: storage ran 0 tests: Passed

VALIDATION RESULTS:
- The check log has no [warn], [error], *** FAILED or "Exception in thread" lines. checkScalaBoundary: 9 projects, 27 classpaths, clean (twice).
- /tmp/hadoop* and /tmp/mapred* still do not exist after both gates.
- The new tests check real refusal behavior: the spec's probe mapper call count is unchanged, the parent directory contents are unchanged, the link destination stays absent, and the regular file's content is unchanged.

Reject totals: none exist in this spike.

Job contract: unchanged by R2. The runner's main was not rerun, because the repair changes only refusal paths, and gate 1 and check run the real jobs.

ASSUMPTIONS:
- Files.exists returning false for a link that fails to resolve for any reason, including denied permission, is an acceptable refusal. Only the dangling link and the loop were exercised.

RISKS:
- Scala 3 and Hadoop: a link broken between the check and the first write is not covered. A later failure there would propagate as a non-SpikeRefused exception. No fail-open path was added.
- New spec work directories, including the dangling and loop links, remain under modules/hadoop/target/hadoop-spike-spec/ until `clean`. Nothing deletes them.
- Scala 2.12 and Spark: no change and no new risk.

MANUAL ACTION REQUIRED: Archive the two logs in /home/namkhanh/ScholarChain/modules/hadoop/target/hadoop-repair-logs/. Phase 4 is not complete, and this report does not claim it.

BLOCKED-ON OWNER: None.

BLOCKED-ON EVIDENCE: None. No artifact was missing and nothing was downloaded.

NEXT GATE: Orchestrator review of the integrated check above, then code-reviewer.

Orchestrator disposition of the scope question: the regular-file refusal is inside R2, because R2 requires refusal of a work directory whose path cannot be resolved. Accepted.
