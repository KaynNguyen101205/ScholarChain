# code-reviewer report 01, work order 4B2-REVIEW-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B2-REVIEW-1. A read-only adversarial review of the 54 paths in raw/integrated-4b2-delta-paths.txt. Build variant under review: hadoop (Scala 3, against core). Resumed after the rate-limit cut; every finding below rechecked against the files.

VERDICT: REQUEST_CHANGES

The verdict rests on one MEDIUM finding (F1): the gate still has a way to accept pair output when the run never finalized, which amendment 4 forbids. The three LOW findings do not block alone.

FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep and Glob only).

FINDINGS

F1. MEDIUM. Pair output is accepted without run-completion.json, through PublicationGate.open (amendment 4)
- Where: modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala:337-366. open has no rule for JobNames.Pairs. It accepts J08 output once _SUCCESS and job-completion.json match. The test modules/hadoop/src/test/scala/scholarchain/hadoop/PublicationGateSpec.scala:157-160 locks this in: with run-completion.json deleted, it asserts open(run, JobNames.Pairs).isRight. modules/hadoop/JOBS.md:222 says "PublicationGate.openPairs is the only way to accept pairs". The code does not enforce that.
- Failure input: a run gets past J08's publish (PipelineDriver.scala:719-723), then fails before or inside finalizeRun (PipelineDriver.scala:728-747): the supervisor's process limit SIGKILLs the child in that window, or writeAtomically throws on an existing target or a failed rename. Then PublicationGate.open(fs, <runDir>/CoauthorPairExpansionJob/output, "CoauthorPairExpansionJob", runId, snapshot) returns Right.
- Impact: a downstream reader using the public gate can accept pairs from a run that never finalized. No adversarial case covers the state "J08 published, run not finalized": the cited failed-run case stopped before J08's manifest existed.
- Owner: hadoop-engineer. Make open refuse JobNames.Pairs unless called from openPairs, or make it package-private. Change the test at PublicationGateSpec.scala:159 and the JOBS.md:222 claim to match. test-engineer then adds a case for the published-but-not-finalized state.

F2. LOW. The input digest and the planner-reader agreement are never re-checked at run level
- Where: PipelineDriver.scala:891-901 hashes the input in a separate read before planning. PipelineDriver.scala:573-583 (checkExtract) compares only INPUT = ACCEPTED + REJECTED and ACCEPTED = the R3 sum. plan.recordCount is written to the manifest (PipelineDriver.scala:822) and compared with nothing.
- Failure input: with the default single split (--split-bytes 1 GiB), the input changes after hashing or planning, for example one record inserted inside the root, or a same-length byte change in a title. No framing refusal fires, the run SUCCEEDS, and the manifest's inputSha256 and the J01 job-completion inputs name bytes that J01 did not read. JOBS.md:155 is accurate only for changes that break framing.
- Impact: a provenance gap and an unverified "planner and reader agree" claim. Low risk for the tracked, gate-hashed inputs used here.
- Owner: hadoop-engineer. Compare J01 INPUT with plan.recordCount, and re-hash the input after J01, or hash it during planning and again on the map side.

F3. LOW. The harness can create a directory outside modules/hadoop/target before the child's path check runs
- Where: LocalPipelineRunner.scala:98 does not validate --snapshot. LocalPipelineRunner.scala:208-217 calls LocalRunSupervisor.supervise with runDirOf(runRoot, snapshot, runId).resolve("jvm-tmp"). LocalRunSupervisor.scala:190 calls Files.createDirectories(jvmTmp) on that path without normalizing it. Only --run-root and --log-dir are checked against targetRoot (LocalPipelineRunner.scala:102-106 and 125).
- Failure input: --snapshot 'x/../../../../../../../tmp/esc' with a valid --run-root. The parent creates /tmp/esc/run=<id>/jvm-tmp and starts the child there with java.io.tmpdir pointing at it. The child then refuses the snapshot (PipelineDriver.scala:336), but the directory already exists.
- Impact: the same class as the recorded /tmp/hadoop and repository-root incidents, limited to operator input on the Test-classpath harness. JOBS.md:148 ("Nothing is written") is true of the driver only.
- Owner: hadoop-engineer. Validate the snapshot with the driver's path-safe rule, and check the normalized jvmTmp against targetRoot before any write.

F4. LOW. Two load-dependent tests remain, the same class as D4
- hadoop-engineer: PipelineBoundsSpec.scala:255-260 sets deadline = 1.second and asserts exactly TIMED_OUT with [KILL_REQUESTED, KILL_ACKNOWLEDGED]. The deadline also covers planning and submission (PipelineDriver.scala:586-596 and 487). The marker wait in startedSlowMapper happens only inside awaitJob. Under load, planning plus submission past 1 s gives TIMED_OUT_KILL_UNCONFIRMED with KILL_UNCONFIRMED alone.
- test-engineer: tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/AdversarialPipelineChild.scala:80-91 runs "stubborn" in a cold child JVM with a 3 s deadline and a 2 s killGrace. DblpProcessAdversarialSpec.scala:125 asserts that the kill states start with KILL_REQUESTED.
- Impact: sbt check can fail intermittently. The gate outcome is not wrong.
- Fix: start the short deadline after submission in the test seam, or use a larger deadline as the D4 fix did.

ORCHESTRATOR OBSERVATIONS, VERIFIED OR REFUTED
- r1 check confirmed from raw/r1/r1-check.out.txt:3741-3750: contractTests 541, core 1052, core212 1052, hadoop 530, sparkAnalytics 5, all Passed; the log ends with [success] Total time: 90 s. The numeric exit status is not in the log, so "exit 0" cannot be confirmed beyond [success].
- core and core212 unchanged: confirmed by line-by-line comparison of every modules/core/**, build.sbt and project/* entry in gates/baseline.pre.sha256 against gates/r1/r1-check.post.sha256.
- gates/r1/r1-check.diff.txt and gates/final-runs/final-runs.diff.txt are empty. final-runs.pin-4b1.txt lists exactly the two expected pin differences.
- Snapshot SHA-256 009f0180...708c and the live tree matching it: not independently recomputed. The empty diffs are consistent with the claim.
- Cited runs confirmed against raw/final-runs/{real,fixture}.out.txt and the output files: real 10 works, 5 doi lines, MENTIONS 25, TEAMS 10, pair budget 38 = EMITTED_PAIR 38 with 38 pair lines, no rejects output, CLEAN_EXIT 0; fixture INPUT 6, ACCEPTED 4, REJECTED 2, both UNSUPPORTED_RECORD_TYPE with tag article, 8 mentions, 5 pairs. No path appears in any part file.
- /tmp/hadoop and the repository root: the final-runs before and after listings have equal line counts (139 and 28); the repository-root listings are identical on inspection.
- The two incidents are as recorded.

REVIEW FOCUS, CHECKED WITH NO FINDING
- R1 to R4: R1 accepts only inproceedings, counters exist only for listed tags; R2 no suffix logic, homonymSuffix None, normalizedName the folded raw name; R3 DoiOutcome.decide works on distinct normalized shaped values with no first-value choice, and the five counters partition accepted works, checked by the driver; R4 bounds are run parameters recorded in the manifest.
- Framing: comments, CDATA, PIs, quoted attributes and DOCTYPE or subset content cannot open a tag. Planner and reader share one state machine, and readers never synchronize. Buffers are bounded: prolog by maxPrologBytes, stack by depth times 256 bytes plus a hash, record by maxRecordBytes, span by the resync limit.
- gzip (GzipMemberStream): RFC 1952 header with FEXTRA, FNAME, FCOMMENT, FHCRC and the reserved-bits check; CRC32 and ISIZE modulo 2^32; exact consumption through getRemaining; trailing bytes refused at the compressed offset.
- Entities: no external resolution (SUPPORT_DTD off; SYSTEM, PUBLIC and NDATA refused); nesting depth 0; expansion bounded by maxEntityRefsPerRecord.
- Execution: no driver path produces KILL_CONFIRMED; submission and planning are bounded; the watchdog is described as polled; exit codes come from the verified outcome. A minor race remains: in PipelineDriver.scala:393-396 against 487-491, a submit that returns between the timeout and abandoned.set(true) is not killed. It is reported honestly as KILL_UNCONFIRMED, but JOBS.md:200 states the kill unconditionally.
- Schemas: no core change and no new field. reject-v1 is Hadoop-local and authorized. The venue pointer matches addendum item 14.
- Determinism: reducer values sorted by unsigned bytes; pair arithmetic uses multiplyExact and addExact; zero-author teams included; nothing truncated.
- Path safety after D2 and D3: every Hadoop setting derives from the checked run directory, input or declarations path, with the allowed set [A-Za-z0-9/._=-]. The gap is in the harness (F3).
- Claim boundary: no implied G1 or G2 closure, EMR capability, linkage yield, identity quality or Phase 4 completion.

TEST RESULTS: none run by me. ASSUMPTIONS: test-engineer's disclosed reads in report 08 taken as stated; hash equality judged by comparing the snapshot files' text. RISKS: no SHA-256 recomputed; datasets/cache/** not read.
BLOCKED-ON OWNER: hadoop-engineer (F1, F2, F3, F4 module test); test-engineer (F4 adversarial child, plus a new F1 case).
NEXT GATE: hadoop-engineer repair under a new hash gate, then test-engineer, then a re-review by code-reviewer.

---

Orchestrator disposition: F1, F2, F3 and the PipelineBoundsSpec part of F4 go to hadoop-engineer in 13-hadoop-repair-work-order-2.txt, with the JOBS.md:200 race statement. The adversarial part of F4 and a new F1 case go to test-engineer afterwards. The orchestrator's final integrated check will record the numeric exit status in a file, which the r1 log lacks.
