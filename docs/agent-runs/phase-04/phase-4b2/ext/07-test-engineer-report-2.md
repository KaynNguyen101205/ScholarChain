# test-engineer report 2, work order 4B2-EXT-TEST-2 (stored by the orchestrator, as delivered)

STATUS: COMPLETE. The EXT-1 trigger's settle condition is now race-free with no sleep, and the integrated x3-check gate passed: exit=0, hadoop 561 of 561 passed, and the pre and post hash snapshots are identical.
OWNER: test-engineer
WORK ORDER: 4B2-EXT-TEST-2. Target: tests/adversarial/hadoop in the hadoop Test configuration, Scala 3, against core. Only the one file in scope was edited. Nothing was deleted, and no mutation was run.

FILES MODIFIED: tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/DblpFinalizationBreachAdversarialSpec.scala. FillBeforeFinalCheckControl.fill now repeats one settle attempt (settledTotal) until it succeeds, bounded at 120 s. Each attempt, in order: (1) requires that no regular file is left under <runDir>/hadoop-tmp; (2) walks the run directory twice and requires the totals to agree; (3) requires the scratch to be empty again. If any step fails, the attempt fails and the next one starts from step 1. There is no sleep. The scratch is already empty before the walks, so the local runner's cleanup cannot delete counted bytes afterwards, which removes the stale-total window. The class documentation describes this order. The counter walksToSettle is renamed settleAttempts, and the measurement line uses the new name. The breach test, the control, the measured sizes and assertTriggerHeld are unchanged, including its exact check afterFill == limit - margin. No assertion was weakened.
Generated under modules/hadoop/target/: x3-logs/ (focused-01.txt, x3-check.per-suite.txt, listings), x3-check.out.txt, x3-check.exit.txt, gate-hashes-4b2/x3-check.*, new run directories under adversarial-hadoop/.

COMMANDS RUN (repository root, Java 17, offline wrapper, one sbt at a time): offline-sbt.sh "hadoop/Test/scalafmtCheck" "hadoop/testOnly scholarchain.adversarial.hadoop.DblpFinalizationBreachAdversarialSpec" (exit 0; format check passed; 2 passed, 0 failed); listings before the gate; bash $G $O x3-check pre (exit 0); offline-sbt.sh check with the exit recorded; bash $G $O x3-check post (exit 0); listings after the gate, compared with cmp.

TEST RESULTS (x3-check): exit=0. 0 FAILED test lines, 0 [warn] lines, 0 [error] lines. The log ends [success] Total time: 93 s (0:01:33.0), completed Nov 3, 2026, 11:45:14 AM. markTestRun: contractTests 541, core 1052, core212 1052, entityResolution 0, hadoop 561, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed. Marker written by markTestRun at 2026-11-03 11:45:14. DblpFinalizationBreachAdversarialSpec 2/0, DblpManifestSchemaAdversarialSpec 5/0, HadoopTestWiringSpec 8 passed (the per-suite tally file shows 13 for it because it also counted interleaved lines from Spark's suite; that tally entry is not a real count).

VALIDATION RESULTS, measured in x3-check with limit 4,194,304:
| Value | Breach case (margin 64) | Control (margin 1,048,576) |
|---|---|---|
| Before the filler | 16,914 | 16,916 |
| Filler | 4,177,326 | 3,128,812 |
| After the filler | 4,194,240 (limit - 64) | 3,145,728 (limit - 1 MiB) |
| Settle attempts | 1 | 1 |
| J08 job-completion.json written after | 560 | 560 |
| Run completion written after | _run-completion.json.tmp 520 | run-completion.json 520 |
| run-outcome.json | 4,548 | 4,176 |
| Final total without the outcome file | 4,195,320 | 3,146,808 |
| Final total | 4,199,868 | 3,150,984 |
| Peak | 4,195,320 | 3,150,984 |
| Overshoot | 1,016 | 0 |
| Outcome | BOUND_EXCEEDED, exit 4 | SUCCEEDED, exit 0 |
| pairsPublished | false | true |
In the breach case the detail reads: the work directory passed maxWorkDirBytes before the commit, and the run completion stays staged. The focused run gave the same pre-commit sizes; only run-outcome.json differed (4,534 and 4,160 bytes).
Hash: pre paths=194, pin-differences=2 (the expected pair); post identical=yes, sha256-of-snapshot=d58dab303cef123f78d5055959c26bb86230a4a6e0d227b9bf9fd5004143225e, diff 0 bytes. Against x2-check-2.post.sha256, only DblpFinalizationBreachAdversarialSpec.scala differs. Repository root (28 entries) and /tmp/hadoop (139 lines) byte-identical before and after the gate.

ASSUMPTIONS: the order's guarantee rests on the local runner's post-completion cleanup only deleting files under hadoop-tmp, and on nothing reappearing there after the job completes; step 3 of each attempt checks the second point.
RISKS: the bound is 120 s; if the scratch never empties within it, the test fails loudly through problem. Both runs settled in 1 attempt.
MANUAL ACTION REQUIRED: none. BLOCKED-ON OWNER: none.
NEXT GATE: the orchestrator's bounded sample runs, then code-reviewer.

---

Orchestrator verification:
- x3-check: exit=0, pre and post identical, SHA-256 d58dab30...225e, 0 FAILED, warn or error lines, hadoop 561 Passed. Only DblpFinalizationBreachAdversarialSpec.scala changed against x2-check-2. The ADVERSARIAL-MEASURE ext1 lines match the table. x3-check is the final integrated check of the final tree.
- Cited sample runs by the orchestrator, in fresh directories (modules/hadoop/target/final-runs-3), inside `unshare --map-current-user --net`, bracketed by ext/gates/final-runs-3: the pre snapshot equals the x3 post snapshot, and the post snapshot has the same SHA-256, d58dab30...225e.
  - real: SUCCEEDED, exit 0, CLEAN_EXIT, 10 works, 5 DOI, 25 mentions, 10 teams, maximum team 7, 38 pairs = budget = emitted, 0 rejects, 0 conflicts, runCompletion COMMITTED, peak 681,720, overshoot 0. 18 of 18 listed files match size and SHA-256. No staged or revoked run completion.
  - fixture: SUCCEEDED, exit 0, CLEAN_EXIT, 4 works, 8 mentions, 4 teams, maximum team 3, 5 pairs = budget = emitted, 2 rejects, 0 conflicts, COMMITTED, peak 660,956, overshoot 0. 16 of 16 listed files match.
  - The peak exceeds the final directory size because of transient Hadoop scratch during the jobs.
  - /tmp/hadoop and the repository root unchanged. Evidence in ext/raw/final-runs-3/.
