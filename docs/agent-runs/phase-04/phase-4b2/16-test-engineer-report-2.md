# test-engineer report 2, work order 4B2-TEST-2 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4B2-TEST-2, the stale expectation, the new F1 case, and the F4 stubborn child. Target: tests/adversarial/hadoop in the existing hadoop Test configuration (Scala 3, against core). Only files under tests/adversarial/hadoop/** were edited. No file was added, so HadoopTestWiringSpec needed no change. Nothing was deleted, and no mutation runs were done.

The t2-check gate passed: exit=0, hadoop 542 of 542 passed, and the hash snapshots match. No test exposed a new defect.

FILES MODIFIED:
- DblpPublicationAdversarialSpec.scala:
  1. The old line 251 asserted open(consistent, j08).isRight. It now asserts refusal(open(consistent, j08)) == CompletionMismatch, because amendment 4 requires a consumer to refuse pairs whose run completion does not match. The control that state needs is kept but computed by the test itself: j08JobLevelProblems checks design section 7 rules 1 to 3 for J08's own files by hand (_SUCCESS, job/runId/snapshot, each listed file's size and SHA-256, no unlisted file) and does not call the gate. The other eight openPairs cases in that test are unchanged.
  2. New test "J08 published, run not finalized: every public gate entry point refuses the pairs". It builds the state in copies of a real run; in each copy the hand check finds J08's _SUCCESS and job-completion.json complete and matching, and both PublicationGate.open and PublicationGate.openPairs must refuse: run completion absent; run completion naming a different J08 completion SHA; run completion not listing J08; J08's output copied alone out of any run directory, opened with open. A control shows the base run is accepted by both entry points.
  3. New test "a real run whose finalization cannot complete after J08". Before J08 is submitted, the test puts a non-empty directory where run-completion.json must go. The run must not succeed, pairsPublished must be false, and both entry points must refuse. An assume records whether J08 was published first; it was, so this is the real F1 state.
- AdversarialPipelineChild.scala: in stubborn mode the deadline goes from 3 s to 20 s, killGrace stays 2 s, with a comment. AfterHeartbeat still holds the first completion check until the mapper has started. The mapper ignores interrupts for 40 s from its start, so it still outlives the driver. DblpProcessAdversarialSpec's assertions are unchanged: driver kill states start with KILL_REQUESTED and never hold KILL_CONFIRMED, the heartbeat grows after the driver returns and stops after the observed exit, and only confirmedKillStates adds KILL_CONFIRMED.

COMMANDS RUN (repository root, Java 17, offline wrapper, one sbt at a time): hadoop/testOnly on DblpPublicationAdversarialSpec, DblpProcessAdversarialSpec and HadoopTestWiringSpec, exit 0, 23 passed, 0 failed (t2-logs/focused-01.txt); listings before the gate; bash $G $O t2-check pre (exit 0); offline-sbt.sh check > t2-check.out.txt 2>&1 with the exit recorded; bash $G $O t2-check post (exit 0); listings after the gate, compared with cmp.

TEST RESULTS: t2-check.exit.txt holds exit=0, with 0 [warn] lines and 0 FAILED lines; the log ends with [success] Total time: 89 s. markTestRun: contractTests 541, core 1052, core212 1052, hadoop 542, sparkAnalytics 5, and entityResolution, rag, services and storage 0 each, all Passed. Marker written 2026-11-03 06:42:22. Hadoop suites in the gate (total/failed): DblpPublicationAdversarialSpec 9/0 (was 7, plus 2 new), DblpProcessAdversarialSpec 6/0, DblpEntityAdversarialSpec 8/0, DblpFieldRulesAdversarialSpec 8/0, DblpFramingAdversarialSpec 13/0, DblpGzipAdversarialSpec 9/0, DblpOutcomeAdversarialSpec 13/0, DblpPairTeamAdversarialSpec 7/0, DblpRepeatabilityAdversarialSpec 6/0, DblpScratchContainmentAdversarialSpec 4/0, DblpTrackedInputsAdversarialSpec 3/0, HadoopTestWiringSpec 8/0, IndependentJobSpec 5/0, LocalRunSupervisorSpec (module) 16/0, PublicationGateSpec (module) 22/0. Full table in t2-logs/t2-check.per-suite.txt. Failures: none.

VALIDATION RESULTS: hash pre paths=190, pin-differences=2 (HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala); post identical=yes, sha256-of-snapshot=3162ccef223c04ee2ee67201a5276e8ab3df1c7adaa4cbf8ff53363cc8c50f80, diff 0 bytes. Repository root (28 entries), /tmp/hadoop (139 entries) and shared temp names (1) byte-identical before and after.
F1 observations from the gate log:
| State | J08 job-level check | open | openPairs |
|---|---|---|---|
| Run completion absent | 0 problems | MISSING_RUN_COMPLETION | MISSING_RUN_COMPLETION |
| Names another J08 completion | 0 problems | COMPLETION_MISMATCH | COMPLETION_MISMATCH |
| Does not list J08 | 0 problems | COMPLETION_MISMATCH | COMPLETION_MISMATCH |
| J08 output alone, outside a run | 0 problems | NOT_IN_RUN_LAYOUT | not applicable |
| Real run with blocked finalization | 0 problems | READ_FAILED | READ_FAILED |
The real run ended FAILED with detail "the run stopped on IOException". Stubborn child in the gate: exit 5 with CLEAN_EXIT, kill states KILL_REQUESTED then KILL_ACKNOWLEDGED, heartbeat 191 at driver return and 206 later, 22,774 ms (focused run 195 then 210, 22,353 ms).

ASSUMPTIONS: the changed-J08 state is asserted as COMPLETION_MISMATCH to match the existing openPairs case for the same state; the specification requires a refusal but names no reason code. The F1 tests assert only that each state is refused; the reason codes are measured, not pinned.
RISKS: the stubborn child now takes about 22 s instead of about 5 s. The child timeout and unconfirmed modes still use a 2 s deadline over planning in a cold JVM; their stand-in controls submit nothing, and they passed in t1 and t2, but they are the same timing class as F4. The in-process outcome tests also use 2 s to 5 s deadlines. These were not changed, because the order named only the stubborn child. The six empty directory trees in the repository root are still there.
MANUAL ACTION REQUIRED: a human decides whether to remove the six repository-root directory trees.
BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
NEXT GATE: code-reviewer re-review of the full 4B2 delta.

---

Orchestrator verification:
- t2 pre and post identical, exit=0, 0 [warn], [error] or FAILED lines. Only AdversarialPipelineChild.scala and DblpPublicationAdversarialSpec.scala changed against the r2 post snapshot.
- t2 is the final integrated check of the final tree, with its numeric exit status recorded.
- Cited runs repeated by the orchestrator after t2, because the driver changed in R2: gates/final-runs-2/, raw/final-runs-2/. The pre snapshot equals the t2 post snapshot, and the post snapshot SHA-256 is 3162ccef...0f80, the same. Inside `unshare --map-current-user --net`: real 10 works, 5 DOI, 25 mentions, 10 teams, maximum team 7, 38 pairs equal to the budget, 0 rejects, 0 conflicts, SUCCEEDED, CLEAN_EXIT; fixture 4 works, 8 mentions, 4 teams, maximum team 3, 5 pairs equal to the budget, 2 rejects, 0 conflicts, SUCCEEDED, CLEAN_EXIT. /tmp/hadoop and the repository root unchanged.
