# hadoop-engineer report, work order 4B2-HADOOP-2 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4B2-HADOOP-2, J01, J07, J08, driver, publication gate and local harness, resumed after the rate-limit cut. Target: `hadoop`, Scala 3, depends on `core`. No change to core, build, tests/**, hooks, marker, wrapper or spike. No BLOCKED-ON: the child JVM got a working classpath with no build change.

Both local runs match design section 13 exactly. The `h2-check` gate passed with identical hash snapshots, and `/tmp/hadoop` is unchanged across the gate and both runs. Phase 4 is not claimed complete, G1 and G2 stay open, and J02 to J06 and J09 are out of scope.

RESUME CHECK: I re-read the tree before continuing. Every partial file ended cleanly, and main had compiled at 19:40. The 19:47 edits to PairBudgetSpec, LocalRunSupervisorSpec and DblpFieldAssemblySpec had applied. What remained was two test compile errors in PipelineBoundsSpec: an ambiguous local `killed`, which I renamed, and an anonymous subclass of a final class, fixed by making `HadoopJobControl` non-final.

H1 FILES CHANGED, found by comparing hashes with gates/h1/h1-check.post.sha256 (the other 22 hadoop files in that snapshot are unchanged; nothing outside modules/hadoop differs from it):
- main/.../DblpCounters.scala: added UNMAPPED_ATTRIBUTE [attributes] (addendum item 15), PUBLISHED_WORKS [works] and PUBLISHED_MENTIONS [mentions] (needed for the J07 invariant), and a `Fixed` catalog.
- main/.../DblpFieldAssembly.scala: Venue provenance now has empty `sources` and `sourcesPointer = works-by-venueId:<venueId>` (addendum item 14). Adds the UNMAPPED_ATTRIBUTE tally.
- main/.../DblpRecordParser.scala: `ParsedRecord.unmappedAttributes`, counting attributes on the record element and every element inside it, except `key` on the record and `orcid` on an `author`.
- test/.../DblpFieldAssemblySpec.scala: the provenance test no longer expects venue sources. Added tests for the venue pointer, venue-line independence and attribute counting.

FILES CREATED (paths relative to /home/namkhanh/ScholarChain/modules/hadoop):
- JOBS.md
- Main, in src/main/scala/scholarchain/hadoop/: JobSupport.scala, DblpRecordInputFormat.scala, DblpJobs.scala, PublicationGate.scala, PipelineDriver.scala
- Test, in src/test/scala/scholarchain/hadoop/: LocalRunSupervisor.scala, LocalPipelineRunner.scala, PipelineTestSupport.scala, PipelineJobsSpec.scala, PipelineBoundsSpec.scala, PairBudgetSpec.scala, PublicationGateSpec.scala, LocalRunSupervisorSpec.scala
- A temporary probe spec was created and then removed before the gate.

FILES MODIFIED: the four H1 files above, plus PipelineDriver.scala (`HadoopJobControl` is no longer final).

JOB CONTRACTS (full tables in JOBS.md):
- J01 DblpExtractJob. Input and splits: DblpRecordInputFormat; its getSplits runs FramingPlanner once. The driver calls it before submission and the plan is stored in the job configuration, so submission's own call does not rescan. A test shows this: after the first call, replacing the input with garbage gives identical splits. Key: offset on FILE_BYTE or DECOMPRESSED_STREAM. Map output: W|workId, V|venueId, R|offset|reason. Partitioner: SHA-256 of the whole key. Reducer: sorts distinct values by unsigned UTF-8, buffering distinct values only, bounded by maxGroupValues. One distinct work goes to works and mentions. Differing works go to conflicts only. Distinct (venueId, name) goes to venues. Rejects go to rejects. Outputs: works, mentions, venues, conflicts, rejects, stats.
- J07 PublicationTeamJob: reads published works through PublicationGate. Exactly one work per key, or the job fails. Writes teams, authorships (researcherId, resolution and confidence all null), oversize-teams (report only, never truncated), and one stats line per team.
- J08 CoauthorPairExpansionJob: reads published teams through the gate. The mapper streams pairs under PairOrder.canonicalizeIds and counts them against maxPairsPerTask. Partitioned by workId only. The reducer writes one line per key, counts byte-equal repeats as DUPLICATE, and fails the job on a differing value. Outputs: pairs, stats.
- Common: no combiner; MultipleOutputs with LazyOutputFormat; map output compressed with DefaultCodec (in the real run, J01 map output was 28329 bytes and 3635 materialized); uncompressed JSONL; 2 reducers; S3 prefixes not set.

PUBLIC API FOR INDEPENDENT TESTS:
- Driver: DblpPipeline.run(PipelineParams, PipelineSeams) returning PipelineResult; PipelineBounds.design, EvidenceClass, RunOutcome with exit codes, KillState.
- Seams: PipelineSeams(control, customize), the JobControl trait, HadoopJobControl.
- Gate: PublicationGate.open, PublicationGate.openPairs, PublicationRefusal, PublicationWriter, PublicationLayout, JobCompletionCodec.
- Jobs: PairBudget.pairsOf and PairBudget.Accumulator; StableKeyPartitioner, WorkIdPartitioner; SortedGroupValues; DblpRecordInputFormat, FramingPlanCodec, PlanningRefused; TaskSignal, BoundKind; ExtractOutputs, TeamOutputs, PairOutputs; JobNames, JobKeys, LocalJobConfig.
- Harness, on the Test classpath: LocalRunSupervisor.enforce and supervise, ProcessView, Termination, SupervisedRun.confirmedKillStates, ChildClasspath, RunnerArguments, LocalPipelineChild, LocalPipelineRunner.

COMMANDS RUN (repository root, Java 17, offline wrapper for sbt, one sbt at a time):
- Development: hadoop/compile, and focused hadoop/testOnly and hadoop/test runs. Logs in modules/hadoop/target/h2-dev/.
- /tmp/hadoop listing before: find /tmp/hadoop -printf '%y %p\n' | LC_ALL=C sort > modules/hadoop/target/h2-runs/tmp-hadoop-before.txt
- Gate: bash $G $O h2-check pre; offline-sbt.sh check > modules/hadoop/target/h2-check.out.txt 2>&1; bash $G $O h2-check post
- Class path: offline-sbt.sh "export hadoop/Test/fullClasspath", last line saved to modules/hadoop/target/h2-runs/classpath.txt.
- Real run: /usr/lib/jvm/java-17-openjdk-amd64/bin/java -XX:-UsePerfData -cp "$(cat modules/hadoop/target/h2-runs/classpath.txt)" scholarchain.hadoop.LocalPipelineRunner --input datasets/samples/dblp-real/dblp-real-sample.xml --evidence-class REAL_RESERIALIZED --snapshot 2026-10-03 --base-commit fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d --tree-statement "working tree with uncommitted 4B1 and 4B2 changes on the base commit" --run-root modules/hadoop/target/h2-runs/real/runs --log-dir modules/hadoop/target/h2-runs/real/logs
- Fixture run: same command with --input datasets/samples/fixtures/dblp-seed-works.synthetic.xml --evidence-class SYNTHETIC --snapshot fixture-synthetic, and fixture in place of real in both directories.
- /tmp/hadoop listing after, then cmp against the before listing.

TEST RESULTS:
- Gate exit statuses: pre-exit=0, check-exit=0, post-exit=0. 0 [warn] lines and no [error].
- markTestRun: contractTests 541, core 1052, core212 1052, entityResolution 0, hadoop 426, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed.
- Hash: pre paths=173, pin-differences=0, post identical=yes, sha256-of-snapshot=bc514daa4615b30dca4e59d28dc617ac1b2307dd1f9949b47d5397e9b5ae1366. The diff file and the pin file are both 0 bytes. Marker refreshed by markTestRun at 2026-11-03T07:20:48Z.
- Before the gate, a full hadoop/test had one failure: a race in my stubborn-mapper test. Under load the child's 1 s deadline passed before the map task started. I fixed the test, not the driver: the driver's first isComplete now waits, bounded at 60 s, for the mapper's heartbeat. The next full run passed 426 of 426, and so did the gate.

VALIDATION RESULTS, local runs:
| Value | Real sample | Fixture |
|---|---|---|
| Runner exit | 0 | 0 |
| Run ID | run-6ce6f4c7768ec80db7c435026f378811 | run-34e0bbeefb429d4fb7798faeb4b166f7 |
| Supervisor | CLEAN_EXIT, exit 0, 0 survivors | CLEAN_EXIT, exit 0, 0 survivors |
| Outcome | SUCCEEDED, pairs published | SUCCEEDED, pairs published |
| Teams | 10 | 4 |
| Maximum team size | 7 | 3 |
| Largest pair expansion | 21 | 3 |
| Pair budget = EMITTED_PAIR | 38 | 5 |
| Work dir peak | 661247 bytes, overshoot 0 | 650323 bytes, overshoot 0 |
| Max distinct values in a group | 1 | 1 |

Counters as printed (Hadoop creates a counter only when incremented, so any counter not listed was 0):
- Real, J01: INPUT 10, ACCEPTED 10, DUPLICATE 0, MENTIONS 25, PUBLISHED_WORKS 10, PUBLISHED_MENTIONS 25, DOI_POPULATED 5, DOI_NOT_SHAPED 5, LINK_VALUES_INSPECTED 10, LINK_VALUES_DOI_SHAPED 5, AUTHOR_ORCID_ASSERTIONS 1, RECORD_TYPE_inproceedings 10.
- Real, J07: INPUT 10, ACCEPTED 10, TEAMS 10, TEAMS_SOLO 5.
- Real, J08: INPUT 10, ACCEPTED 38, EMITTED_PAIR 38, DUPLICATE 0.
- Fixture, J01: INPUT 6, ACCEPTED 4, REJECTED 2, REJECT_UNSUPPORTED_RECORD_TYPE 2, RECORD_TYPE_article 2, RECORD_TYPE_inproceedings 4, MENTIONS 8, PUBLISHED_WORKS 4, PUBLISHED_MENTIONS 8, DOI_NOT_SHAPED 4, LINK_VALUES_INSPECTED 4, AUTHOR_ORCID_ASSERTIONS 3, UNMAPPED_CHILD_ELEMENT 1, DUPLICATE 0.
- Fixture, J07: INPUT 4, ACCEPTED 4, TEAMS 4, TEAMS_SOLO 1.
- Fixture, J08: INPUT 4, ACCEPTED 5, EMITTED_PAIR 5, DUPLICATE 0.

Reject and conflict totals: real 0 rejects and 0 conflicts; fixture 2 rejects (UNSUPPORTED_RECORD_TYPE, both article) and 0 conflicts. Largest blocking group: not applicable.

/tmp/hadoop: 139 entries before and after, the listings are byte-identical under cmp, and 0 entries are newer than work order 05.

Bound and kill evidence, all from tests that passed:
- REFUSED (exit 2): maxInputBytes, each planning bound, encoding, compression, entity table, DECOMPRESSED_LIMIT_EXCEEDED, existing output (nothing written), and invalid parameters.
- FAILED (exit 3): a mapper failure, a client failure, and a reader that saw the input change after planning (READER_REFUSAL signal).
- BOUND_EXCEEDED (exit 4): maxGroupValues (detail names the key); maxPairsTotal (J08 not submitted); maxPairsPerTask (detail names the work and team size 5); watchdog during a job (kill requested then acknowledged, peak recorded, overshoot = peak - limit); watchdog after a job (a breach found between polls is caught and the output is not published); each bound's own value passes.
- TIMED_OUT (exit 5): states KILL_REQUESTED then KILL_ACKNOWLEDGED.
- TIMED_OUT_KILL_UNCONFIRMED (exit 6): a fake that never completes gives KILL_REQUESTED then KILL_UNCONFIRMED. A submission blocked on a latch is bounded, interrupted, and gives KILL_UNCONFIRMED. A submission that returns late kills the job it started.
- No driver path ever produced KILL_CONFIRMED.
- Stubborn mapper in a child JVM: the driver saw TIMED_OUT and KILL_REQUESTED then KILL_ACKNOWLEDGED. The heartbeat kept growing after the driver returned. The parent observed exit 5, and only confirmedKillStates adds KILL_CONFIRMED. After the exit the heartbeat stopped.
- Supervisor: TERMINATED_AFTER_TERM; TERMINATED_AFTER_KILL for a child that ignores SIGTERM; a descendant recorded before signalling was confirmed gone (1 recorded, 0 survivors); TERMINATION_UNCONFIRMED through a fake process; a hanging pipeline child ended by the process limit and left unpublished.
- PublicationGate refuses each required case: missing _SUCCESS, missing manifest, truncated part, extra part, wrong hash, wrong run ID, and a failed run with physical pair files. It also refuses a malformed manifest, an extra file of any name, a missing listed file, a wrong snapshot or job, a missing or malformed run completion, and a completion mismatch.
- Repeatability: the same RunId in a new directory gives byte-identical part files; split sizes 64 and 1024 give equal line multisets on every output, stats included; reducer counts 1 and 4 against the reference 2 give equal line multisets on every output, stats included; a new RunId gives outputs equal after masking the run ID.
- Exactly once: split sizes 64, 257, 1024 and 4096 on real jobs.
- Pair counts 0, 1, 3 and 10 for teams of 1, 2, 3 and 5, and 0 for a zero-author team.
- Budget overflow near Long limits, as a pure test: 3037000500 gives 4611686016981624750, and 3037000501 is an overflow.
- Real jobs keep their scratch in the run directory's hadoop-tmp/.

ASSUMPTIONS: maxGroupValues bounds distinct values, so repeats hold no memory; a venue group of 30 works with the bound set to 2 passes. A J01 R group writes every occurrence and no stats line. UNMAPPED_ATTRIBUTE counts attributes on all elements inside a record, not only direct children; namespace declarations are not counted.

RISKS AND GAPS:
1. Observed: when a J08 task fails, Hadoop's own job abort removed the _temporary tree, so no partial pair file remained. The "failed run with physical pair files" case is therefore a J08 that really succeeds (part files plus _SUCCESS) and a run that then fails the EMITTED_PAIR check, through a control seam that reports one pair fewer. The gate refuses it with MISSING_MANIFEST and MISSING_RUN_COMPLETION, and nothing is deleted.
2. Additions the design did not name: the counters PUBLISHED_WORKS and PUBLISHED_MENTIONS; a <JobName>/signals/ file a task writes before failing, because local mode does not reliably return a failed task's message or counters; a jvm-tmp/ directory that the run directory may hold and still count as fresh, for the child's java.io.tmpdir; harness exit codes 7 (process limit) and 8 (termination unconfirmed); planning or submission past the deadline maps to TIMED_OUT_KILL_UNCONFIRMED; a reader refusal maps to FAILED.
3. The J08 stats line multiset can split for adversarial work IDs. Documented in JOBS.md.
4. Each input byte is read three times: the manifest hash, the planning scan and the map tasks. Stated in JOBS.md, to be revisited for corpus scale.
5. DOI_CONTRACT_INVALID is still not reached through lexicalDoi.
6. Spark cannot use this Hadoop-local gate. That is a Phase 6 gap, and no core contract was added.
7. I did not characterize gzip trailing garbage or concatenated members. The addendum assigns that to test-engineer, and any defect found comes back to me.
8. Test run directories are kept: 113M in modules/hadoop/target/h2-test-runs. Nothing was cleaned up.
9. Local mode only. No job jar class is set, and nothing has run on EMR.
10. My leftover tail waiter, task bqcpvypkf, shows exit 144 because I stopped it with pkill. That is not a gate result.

MANUAL ACTION REQUIRED: Decide on the additions in gap 2. Route the gzip characterization to test-engineer.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer adversarial and integration tests (including gzip), then code-reviewer on the full 4B2 delta. I have not approved my own work.

---

Orchestrator verification:
- gates/h2: pre and post identical, pin difference 0 bytes, snapshot SHA-256 bc514daa...1366. check log: wrapper exit 0, markTestRun as above, 0 [warn], [error] or FAILED lines. No hadoop source is newer than the post snapshot.
- The race fix is in test code only: `PipelineTestSupport.scala` and `LocalRunSupervisorSpec.scala`. No main source mentions a heartbeat.
- Output records read directly: real 10 works with 5 DOI values, 25 mentions, 10 teams, 25 authorships, 38 distinct canonical pairs, 0 rejects; fixture 4 works, 8 mentions, 5 pairs, 2 UNSUPPORTED_RECORD_TYPE rejects. Authorship identity fields are null. No path appears in a record. Every policyVersion is dblp-slice-v1. Both run outcomes are SUCCEEDED.
- The two local runs used `java -cp` directly, not the offline wrapper, so they ran outside the empty network namespace. They are development evidence. The cited final runs will be repeated inside a network namespace under the hash protocol, after the last source change.
- JOBS.md line 96 records the stats caveat in gap 3.
- Gap 2 additions are accepted, except that the mapping of planning or submission past the deadline to TIMED_OUT_KILL_UNCONFIRMED must be stated in JOBS.md as meaning "no confirmation possible", not as a killed job.
