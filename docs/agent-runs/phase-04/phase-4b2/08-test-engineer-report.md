# test-engineer report, work order 4B2-TEST-1 (stored by the orchestrator, as delivered)

STATUS: FAILED. Every test I was asked to write is in place, and the t1-check gate ran with matching hash snapshots. sbt check exited 1, because three hadoop tests fail. Two are my tests and expose production defects. The third is a module-local test. All three belong to hadoop-engineer, and I left all three failing.

OWNER: test-engineer
WORK ORDER: 4B2-TEST-1. Target: tests/adversarial/hadoop, compiled into the existing hadoop Test configuration (Scala 3, against core). core212 is not reachable from these tests, and nothing in the project or dependencies changed. No mutation runs.

FILES CREATED (in tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/): DblpAdversarialSupport.scala, AdversarialPipelineClasses.scala, AdversarialPipelineChild.scala, DblpFramingAdversarialSpec.scala, DblpEntityAdversarialSpec.scala, DblpGzipAdversarialSpec.scala, DblpFieldRulesAdversarialSpec.scala, DblpPairTeamAdversarialSpec.scala, DblpPublicationAdversarialSpec.scala, DblpOutcomeAdversarialSpec.scala, DblpProcessAdversarialSpec.scala, DblpRepeatabilityAdversarialSpec.scala, DblpScratchContainmentAdversarialSpec.scala, DblpTrackedInputsAdversarialSpec.scala. Generated under modules/hadoop/target/: t1-logs/*, t1-check.out.txt, gate-hashes-4b2/t1-check.*, run directories in adversarial-hadoop/ (315M).

Unintended writes outside target: six directory trees in the repository root, directories only, 0 files, so git does not list them. My development runs created them through defect D2, at 01:45:54-01:45:59 and 01:51:01-01:51:44:
- /home/namkhanh/ScholarChain/root
- /home/namkhanh/ScholarChain/design bounds-0d5e0b09-d563-4630-9f39-6340084e5397
- /home/namkhanh/ScholarChain/design stream bound-3bac38b2-df5d-49df-9320-86741b0d61fa
- /home/namkhanh/ScholarChain/stream bound equal-1fd167e1-fc64-41c1-b553-c7a0dd817c96
- /home/namkhanh/ScholarChain/stream bound equal-ba5562a4-644f-466e-a1a2-945194485e68
- /home/namkhanh/ScholarChain/stream bound plus one-46906a0a-81fc-4bd4-a7ba-0a025a136616
I did not delete them. Removing them needs a human decision. I then moved the comma and space cases into a child JVM whose working directory is under target, and the gate added nothing to the repository root.

FILES MODIFIED: HadoopTestWiringSpec.scala (added all 14 new files to its list); SpikeScratchContainmentSpec.scala (L1 fixed: the header now says the real-job tests read the filesystem after a real job, and the two fabricated-layout tests read a layout built by fabricatedScratch).

COMMANDS RUN (repository root, Java 17, offline wrapper, one sbt at a time; logs in modules/hadoop/target/t1-logs/):
| # | Log | Command | Result |
|---|---|---|---|
| 1 | compile-01 | hadoop/Test/compile | exit 0 |
| 2 | framing-01 | testOnly Framing | 13 passed, 0 failed |
| 3 | entity-gzip-01 | Entity + Gzip | 13 passed, 3 failed; gzip failures confounded by spaces in run paths (D3) |
| 4 | gzip-fields-02 | Gzip + FieldRules | 14 passed, 3 failed |
| 5 | gzip-03 | Gzip, with plain directory names | 8 passed, 1 failed |
| 6 | outcome-process-01 | Outcome + Process | 18 passed, 1 failed |
| 7 | outcome-path-02 | -z space | 0 passed, 1 failed |
| 8 | adversarial-all-01 | scholarchain.adversarial.hadoop.* | 148 passed, 2 failed |
| 9 | fmtcheck-01 | hadoop/Test/scalafmtCheck | exit 0 |
| 10 | hadoop-test-01 | hadoop/test | 507 passed, 3 failed |
Listings before and after the gate: /tmp/hadoop (find -printf '%y %p', 139 lines), /tmp names starting with hadoop or mapred (1 name: hadoop), repository-root entries, and the stray trees. Gate: bash $G $O t1-check pre; offline-sbt.sh check > modules/hadoop/target/t1-check.out.txt 2>&1; bash $G $O t1-check post.

TEST RESULTS (gate t1-check): wrapper exit 1. 0 [warn] lines. markTestRun: contractTests 541 Passed, core 1052 Passed, core212 1052 Passed, sparkAnalytics 5 Passed, entityResolution, rag, services and storage 0 each. hadoop ran 510 with result Failed: 507 passed, 3 failed. The marker was not written.

| Suite | Total | Failed |
|---|---|---|
| Framing | 13 | 0 |
| Entity | 8 | 0 |
| Gzip | 9 | 1 |
| FieldRules | 8 | 0 |
| PairTeam | 7 | 0 |
| Publication | 7 | 0 |
| Outcome | 13 | 0 |
| Process | 6 | 1 |
| Repeatability | 6 | 0 |
| ScratchContainment | 4 | 0 |
| TrackedInputs | 3 | 0 |
| New tests overall | 84 | 2 |
Existing suites in this tree: HadoopTestWiringSpec 8/0, SpikeScratchContainmentSpec 7/0, IndependentJobSpec 5/0, SpikeFailurePathSpec 15/0, SpikeRefusalSpec 18/0, SpikeResultSpec 13/0. Module LocalRunSupervisorSpec 13/1.

Failures and owners:
- D1, hadoop-engineer, production. DblpGzipAdversarialSpec, "trailing bytes after a complete gzip member do not pass unnoticed". All five trailers were accepted with outcome SUCCEEDED and both works published: 1 byte, 8 bytes, 64 ASCII bytes, 512 zero bytes, and the gzip magic followed by 30 junk bytes. This breaks amendment 2 and the gzip requirement in addendum 1.
- D2, hadoop-engineer, production. DblpProcessAdversarialSpec, "a space or a comma in a run path...": a comma in the run root makes the run succeed, but it writes root/snapshot=.../run=.../hadoop-tmp/local/localRunner/... relative to the JVM working directory, outside the run directory. That breaks design section 8 scratch containment. It is likely that mapreduce.cluster.local.dir is read as a comma-separated list, but I did not verify this.
- D3, hadoop-engineer, production. Same test: a space in the run root makes J01 end FAILED ("DblpExtractJob ended in state FAILED", exit 3). There was no task signal, and the pass-through reader recorded no exception. Root cause not found. A space or a comma in the input path works.
- D4, hadoop-engineer, module-local test. LocalRunSupervisorSpec:259 expects TIMED_OUT, but got TIMED_OUT_KILL_UNCONFIRMED. It failed in both full runs that included my suites. Design section 8 allows outcome 6 when no acknowledgement comes within killGrace, so the test depends on load. This alone makes sbt check fail.

VALIDATION RESULTS:
- Hash and pin: pre paths 187 (h2's 173 plus 14 new files). Pin differences exactly HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala. post identical=yes, snapshot SHA-256 b0d83bff0f7a5f7302358be385db0691faeb5b7bc1b7beb361fd40ef2db660bb, diff file 0 bytes. Compared with h2's post snapshot, nothing outside tests/adversarial/hadoop changed.
- Containment around the gate: the /tmp/hadoop listing, the shared temp names, the repository-root entries and the stray-tree listing were byte-identical before and after. 0 /tmp/hadoop entries are newer than this order's first compile.
- gzip measurements (plain directory names): control, one member of 208 bytes: SUCCEEDED, 1 split even at splitBytes=16, DECOMPRESSED_STREAM, reject offset equal to the hand-computed decompressed offset. Trailing bytes: SUCCEEDED in all five cases (D1). A second member holding a record after the root: REFUSED, FRAMING_FAILED/CONTENT_AFTER_ROOT at 441. Concatenated members, a whitespace member and an empty member: SUCCEEDED with both works. Trailer removed, last byte removed, cut in half, header only, CRC corrupted, ISIZE corrupted: REFUSED DOCUMENT_TRUNCATED, no job. Plain bytes named .gz, .bz2, .deflate, .lz4, .snappy, .zst or .xz: REFUSED UNSUPPORTED_COMPRESSION. gzip bytes named input.xml: REFUSED NO_ROOT. gzip bytes named .GZ: SUCCEEDED, measured only. maxInputBytes: a bound equal to the compressed size, 241 bytes, passes while the stream is 20,369 bytes; 240 is refused. maxDecompressedBytes: 20,369 and 20,370 pass; 20,368 is refused as DECOMPRESSED_LIMIT_EXCEEDED at 20,368.
- Other measurements: watchdog limit 8,388,608, peak 18,876,030, overshoot 10,487,422, KILL_REQUESTED then KILL_ACKNOWLEDGED, 662 ms, BOUND_EXCEEDED (first dev run peak 19,924,606). Deadline includes submission: the kill came 5,052 ms after the run started and 1,904 ms after submission returned. A blocked submission was bounded at 2,014 ms, interrupted once, KILL_UNCONFIRMED. Child exit codes 0, 2, 3, 4, 5 and 6 each observed by the parent. Stubborn mapper: heartbeat 24 to 39 after the driver returned, stopped after the exit; KILL_CONFIRMED only from confirmedKillStates. Supervisor: hang gives TERMINATED_AFTER_TERM (exit 143); a child that blocks SIGTERM gives TERMINATED_AFTER_KILL (exit 137). Entity canary: atime unchanged after the runs, moved on the control read; its &canary; record was UNRESOLVED_ENTITY. Every publication refusal matched its constructed state; failed runs that kept 4 physical pair lines plus _SUCCESS were refused at the gate. Tracked inputs match design section 13 and my own counts.

ASSUMPTIONS: Expectations come from orders 00 and 04, design 01, the report 03 mappings that addendum 1 accepted, and the core TextNormalization rules. I read beyond signatures, and disclose it: PipelineDriver.scala 20-319; PublicationGate.scala 33-80, 218-260 and 286-392; the PairBudget body; JobSupport.scala 100-160; IngestBounds, RunRefusal and DblpCounters in full; RejectRecord 100-172; JOBS.md; LocalRunSupervisor and LocalPipelineRunner; LocalRunSupervisorSpec 247-292, read after it failed. Where only implementation documentation fixes a reason code, my test accepts a set of codes or only measures: a percent sign or a predefined name in an entity value, character references that resolve to < or &, a hidden file that is not a checksum, and an uppercase .GZ name.

RISKS: D4 makes the gate fail no matter how my tests behave, and my suites add concurrent load. The rule that moves a split target forward to the next record is checked only within bounds, not as an exact split count. The external-read proof relies on atime; on a mount that does not record atime the test is skipped by assume. Root cause of D3 is not identified.

Rules without a test from me: DOI_CONTRACT_INVALID; UNSUPPORTED_ENCODING, the ISO-8859-1, US-ASCII and BOM paths, and TABLE_TOO_LARGE; SCHEMA_FAILURE; READER_REFUSAL; J07 "exactly one work per key"; J08 differing value for the same key; a watchdog breach found after a job; supervisor handling of recorded descendants (always observed 0); comments after the root; OVERSIZE_BLOCK = 0; the exact maxRejectExcerptBytes bound.

MANUAL ACTION REQUIRED: a human decides whether to remove the six stray directory trees in the repository root.
BLOCKED-ON OWNER: hadoop-engineer, for D1, D2, D3 and D4.
BLOCKED-ON EVIDENCE: t1-check.out.txt lines 2248-2249, 3652-3653 and 3659-3660; measurements in t1-logs/adversarial-all-01.txt.
NEXT GATE: hadoop-engineer repairs, then this suite is re-run under a new hash gate, then code-reviewer. Phase 4 is not claimed complete.

---

Orchestrator verification:
- The gate log has exactly three FAILED test lines, at 2248, 3652 and 3659, and markTestRun reports hadoop 510 Failed. The marker was not written.
- t1 pre and post snapshots are identical. The pin differs exactly for the two expected files.
- The six repository-root trees exist: 109 directories in total, 0 non-directories. Their listing is archived at raw/t1/stray-repo-root-trees-listing.txt. Nothing was deleted. This is a second incident of writes outside the approved location, after the 4B1 /tmp/hadoop incident, and it was caused by defect D2 during development runs.
- DblpProcessAdversarialSpec accepts either a successful run or a refusal, provided nothing is written outside the run directory, so a typed refusal of an unsupported run path is a valid repair.
