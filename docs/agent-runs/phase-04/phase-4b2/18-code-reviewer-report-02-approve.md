# code-reviewer report 02, work order 4B2-REVIEW-2 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B2-REVIEW-2. A read-only re-review of the repairs that followed review 1 (E/12). Build variant: hadoop (Scala 3, against core). E = docs/agent-runs/phase-04/phase-4b2/

VERDICT: APPROVE

Findings F1 to F4 from review 1 are closed. No blocking finding remains for the complete 4B2 delta. One new LOW, non-blocking item is below (F5).

FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep and Glob only).

SCOPE CONFIRMED: docs/agent-runs/phase-04/phase-4b2/gates/r1/r1-check.post.sha256 compared with docs/agent-runs/phase-04/phase-4b2/gates/t2/t2-check.post.sha256 line by line. Exactly ten paths differ: JOBS.md; PipelineDriver.scala and PublicationGate.scala; LocalPipelineRunner.scala, LocalRunSupervisor.scala, LocalRunSupervisorSpec.scala, PipelineBoundsSpec.scala and PublicationGateSpec.scala; AdversarialPipelineChild.scala and DblpPublicationAdversarialSpec.scala. Everything else is identical: build.sbt, project/*, .scalafmt.conf, both sample inputs, all of tests/contracts/**, every modules/core/src/main entry, and every other hadoop and adversarial path. core and core212 are unchanged.

DECISIONS
1. F1 is closed. In PublicationGate.scala:348-365, the public open sends JobNames.Pairs to openPairs on the run directory that holds the output, and refuses J08 output outside the run layout as NOT_IN_RUN_LAYOUT; the /-suffix case is handled at line 358. The job-only check, openJob (lines 370-399), is private[hadoop]. The driver publishes through openJob (PipelineDriver.scala:560-563) and accepts pairs only through openPairs in finalizeRun. No other public route returns a PublishedOutput: its constructor is private[hadoop]. PublicationGateSpec.scala:156-215 asserts refusals for no run completion, a consistent but unnamed J08 completion, and the moved output. DblpPublicationAdversarialSpec.scala:251-256 is a correction that amendment 4 requires, not a weakened test: the old assertion required the public gate to accept pairs whose run completion names a different J08 completion; the new one requires refusal; the control is kept and computed independently of the gate by j08JobLevelProblems, lines 339-377. New cases cover absent run completion, another hash, J08 not listed, and output exported out of any run (lines 402-453). A real run whose finalization is blocked (lines 455-495) shows both entry points refuse.
2. F2 is closed. checkPlanAgreement (PipelineDriver.scala:629-639) compares J01 INPUT with plan.recordCount; recheckInput (641-654) re-hashes the input and compares size and SHA-256 with the manifest. Both run after checkExtract and before publish (668-671). A failure is a Left, so J01 gets no job-completion.json, and no later job and no run completion follow. Tests at PipelineBoundsSpec.scala:415-458 cover an added record, a same-length change on submit, and a change after J01, each asserting that only J01 ran and nothing was published. JOBS.md:157-162 states the residual limit exactly: a file changed and then restored while J01 ran passes both checks.
3. F3 is closed. LocalPipelineRunner.scala:99-105 applies DblpPipeline.isSafeLabel to --snapshot while parsing, with no write. LocalRunSupervisor.scala:190-198 runs containmentProblem (211-231) on jvm-tmp and the log directory before createDirectories: normalized path, the target directory itself refused, and the real path of the nearest existing ancestor checked, so a symlink is caught. main turns the refusal into exit 2 (232-239). Tests at LocalRunSupervisorSpec.scala:361-387 cover .. escapes, the target itself and a link to /tmp, and assert nothing was created.
4. F4 is closed. PipelineBoundsSpec.scala:259-264 uses a 10 s deadline with the existing marker wait and still asserts exactly TIMED_OUT with [KILL_REQUESTED, KILL_ACKNOWLEDGED]. AdversarialPipelineChild.scala:87-98 runs stubborn mode at 20 s with a 2 s killGrace; the mapper ignores interrupts for 40 s from its start (AdversarialPipelineClasses.scala:89), so it still outlives the driver; the supervisor limit is 180 s (DblpProcessAdversarialSpec.scala:49). Neither test lost what it proves. The gate observed exit 5 with KILL_REQUESTED, KILL_ACKNOWLEDGED, and a heartbeat of 191 then 206.
5. The SubmissionGuard closes the late-submission race. Each side makes one compare-and-set from pending (PipelineDriver.scala:283-293). If the submitting thread wins, the driver's timeout handler cannot abandon, so it calls requestKill and records the result (516-526). If the driver wins, the submitting thread kills the job when submit returns (530). The report is kept only when wasSubmitted is true (534). JOBS.md:213-216 states both cases exactly. The unit test (PipelineBoundsSpec.scala:460-469) covers both orders; the real timing window is not reproduced by any test.
6. JOBS.md claims match the code at :148, :151, :166-168 (asserted by PipelineBoundsSpec.scala:397-413), :157-162, :213-218 and :238. Two small imprecisions, neither a defect: :218 says a deadline passed during submission records KILL_UNCONFIRMED alone, which is true for the abandon case, while the other guard case is stated at :216; :238 says J07 and J08 read predecessors "through" open, while they read them through the openJob result, the same check for non-pair jobs.
7. t2 and the cited runs: docs/agent-runs/phase-04/phase-4b2/raw/t2/t2-check.exit.txt reads exit=0. The log ends with markTestRun: contractTests 541, core 1052, core212 1052, hadoop 542, sparkAnalytics 5, all Passed, then [success] Total time: 89 s. docs/agent-runs/phase-04/phase-4b2/gates/t2/t2-check.diff.txt and docs/agent-runs/phase-04/phase-4b2/gates/final-runs-2/final-runs-2.diff.txt are empty; the pin file lists only the two expected files. docs/agent-runs/phase-04/phase-4b2/raw/final-runs-2/exits.txt reads real exit=0 and fixture exit=0. real.out.txt: SUCCEEDED; INPUT 10; PUBLISHED_WORKS 10; DOI_POPULATED 5; MENTIONS 25; teams 10; max team 7; budget 38 = EMITTED_PAIR 38; CLEAN_EXIT 0. fixture.out.txt: INPUT 6; REJECTED 2; 4 works; 8 mentions; 4 teams; budget 5 = EMITTED_PAIR 5; CLEAN_EXIT 0. Snapshot SHA-256 values not recomputed (no Bash); the empty diffs are consistent with the stated identity.
8. Across both rounds, no blocking finding remains open.

NEW FINDING (non-blocking)
F5. LOW. Sub-second deadline tests still include the planning step. PipelineBoundsSpec.scala lines 283, 314 and 342 use deadlines of 300 ms, 500 ms and 200 ms, which also cover the real in-process planning step (runExtract takes deadline before the bounded("planning", ...) call: PipelineDriver.scala:657-665). Failure input: a loaded JVM where planning a one-record document takes longer than the deadline. Line 286 would then see [KILL_UNCONFIRMED], not [KILL_REQUESTED, KILL_UNCONFIRMED]; line 319 would see entered never counted down; line 345 would find lateKill never released. Impact: possible intermittent sbt check failure; the behavior under test is not wrong, and all these tests passed in every recorded gate. Same timing class as F4, present at r1. Owner: hadoop-engineer. Optional fix: start the short deadline after planning in a test seam, or wait for planning to finish before the clock.

ASSUMPTIONS: report 16 is accurate in saying the adversarial F1 tests measure their reason codes rather than pin them; the code agrees.
RISKS: F5, and the documented F2 limit.
MANUAL ACTION REQUIRED: human acceptance of 4B2. The residues already recorded remain for the human.
BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
NEXT GATE: human review of the 4B2 acceptance package.


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `E/gates/` -> `docs/agent-runs/phase-04/phase-4b2/gates/`
- `E/raw/` -> `docs/agent-runs/phase-04/phase-4b2/raw/`
