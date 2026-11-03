# hadoop-engineer report, work order 4B1-HADOOP-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE

The spike proves local Hadoop execution only. It does not satisfy the DBLP parser requirement, the two-job Phase 4 gate, or EMR compatibility; the source comment says the same. Phase 4 is not complete.

OWNER: hadoop-engineer

WORK ORDER: 4B1-HADOOP-1, tiny LocalJobRunner execution spike. Target is the `hadoop` sbt project (Scala 3, depends on `core`). No core API was used, and core212 and sparkAnalytics were not involved.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpike.scala (343 lines): runner, outcome types, verification, main
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/SpikeJobClasses.scala (79 lines): documented mapper, partitioner, reducer
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpikeSpec.scala (343 lines): 19 tests and their failure mappers

FILES MODIFIED: None. The domain and build deltas were not touched. `git diff --stat -- build.sbt project` lists only build-engineer's build.sbt change (8 insertions, 1 deletion). Nothing was staged or committed.

COMMANDS RUN (repository root, Java 17, ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh, SBT_TIMEOUT=300 except check, which used the wrapper default of 900):
1. "hadoop/Test/scalafmt" "hadoop/Test/compile": exit 0. Not a listed gate; it formats my files.
2. Gate 1, first run: "hadoop/testOnly scholarchain.hadoop.spike.*": exit 0, 18 passed.
3. Gate 2, first run: "hadoop/Test/runMain scholarchain.hadoop.spike.LocalJobSpike <dir>": exit 1, refused before any job was submitted. See the repair below.
4. Gate 1 repeated after the repair: "hadoop/Test/scalafmt" "hadoop/testOnly scholarchain.hadoop.spike.*": exit 0, 19 passed.
5. Gate 2 after the repair, the exact command:
   SBT_TIMEOUT=300 ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "hadoop/Test/runMain scholarchain.hadoop.spike.LocalJobSpike /home/namkhanh/ScholarChain/modules/hadoop/target/hadoop-spike-run-4b1-gate2"
   Exit 0.
6. Negative check, not a repeat of a gate: the same command on the same directory. Exit 1, SpikeRefused "output path ... already exists". A before and after listing of file times and sizes was identical.
7. Gate 3: check. wrapper_exit=0, marker written 16:48:26.
Item 2 was repeated only because the source changed. After item 5 I made one comment-only edit to LocalJobSpike.scala. Gate 3 compiled and tested that final source; gate 2 was not rerun.

Repair to my own source. The first gate 2 failed because I derived modules/hadoop/target from the class location, and sbt's runMain loads classes from a copied jar at target/bg-jobs/.../hadoop_3-0.1.0-SNAPSHOT-tests.jar. This was a defect in my guard, not a Hadoop job failure, because no job was submitted. It needed no build change, so I fixed it in my own file. `targetRootFrom` now walks up to the checkout's build root and resolves the target from there, with a test for both class locations.

TEST RESULTS:
- Spike spec: 19 tests, 19 passed, 0 failed, 1 suite, in gate 1 after the repair.
- check, markTestRun lines, all Passed: contractTests 456, core 1052, core212 1052, entityResolution 0, hadoop 22 (19 spike + 3 compat), rag 0, services 0, sparkAnalytics 5, storage 0.
- The check log has no [warn], [error] or *** FAILED lines. checkScalaBoundary: 9 projects, 27 classpaths, clean.

VALIDATION RESULTS:

Java: java.version=17.0.20.1, java.home=/usr/lib/jvm/java-17-openjdk-amd64

Job: job_local243265165_0001, final state SUCCEEDED, succeeded true, timedOut false, output.bytes=62 (includes .crc files), _SUCCESS present.

Job contract:
- Input format: TextInputFormat over one synthetic file written by the spike, 39 bytes (FileInputFormatCounter BYTES_READ=39).
- Key and value types: map input (LongWritable, Text); map output (Text, IntWritable); job output (Text, IntWritable).
- Mapper: SpikeTokenMapper splits on one space and emits (word, 1). Nothing is filtered, so an empty token fails in the partitioner.
- Grouping: default Text grouping and sort order.
- Partitioner: SpikeLetterPartitioner sends a to m to partition 0 and n to z to partition 1. Any other first character, an empty key, or a reducer count other than 2 throws.
- Reducer count: 2, through job.setNumReduceTasks(2).
- Reducer: SpikeSumReducer sums, and an Int overflow throws. Cleanup increments the custom counter by 1.
- Combiner: none; COMBINE_INPUT_RECORDS=0 and COMBINE_OUTPUT_RECORDS=0.
- Output: TextOutputFormat, word<TAB>count.
- Settings: mapreduce.framework.name=local, fs.defaultFS=file:///, mapreduce.local.map.tasks.maximum=1, mapreduce.local.reduce.tasks.maximum=2, mapreduce.task.io.sort.mb=16.

All counters from gate 2:
- Shuffle Errors: BAD_ID=0, CONNECTION=0, IO_ERROR=0, WRONG_LENGTH=0, WRONG_MAP=0, WRONG_REDUCE=0
- FileSystemCounter: FILE_BYTES_READ=1419, FILE_BYTES_WRITTEN=1637400, FILE_LARGE_READ_OPS=0, FILE_READ_OPS=0, FILE_WRITE_OPS=0
- TaskCounter: COMBINE_INPUT_RECORDS=0, COMBINE_OUTPUT_RECORDS=0, COMMITTED_HEAP_BYTES=3221225472, FAILED_SHUFFLE=0, GC_TIME_MILLIS=0, MAP_INPUT_RECORDS=3, MAP_OUTPUT_BYTES=67, MAP_OUTPUT_MATERIALIZED_BYTES=93, MAP_OUTPUT_RECORDS=7, MERGED_MAP_OUTPUTS=2, REDUCE_INPUT_GROUPS=4, REDUCE_INPUT_RECORDS=7, REDUCE_OUTPUT_RECORDS=4, REDUCE_SHUFFLE_BYTES=93, SHUFFLED_MAPS=2, SPILLED_RECORDS=14, SPLIT_RAW_BYTES=162
- FileInputFormatCounter: BYTES_READ=39
- FileOutputFormatCounter: BYTES_WRITTEN=110
- scholarchain.hadoop.spike: REDUCE_TASKS_FINISHED=2

Expected versus observed (0 mismatches of 13 checks):
| Item | Expected | Observed |
|---|---|---|
| Final state | SUCCEEDED | SUCCEEDED |
| Success flag | true | true |
| Timed-out flag | false | false |
| _SUCCESS present | true | true |
| Part file names | part-r-00000, part-r-00001 | same |
| MAP_INPUT_RECORDS | 3 | 3 |
| MAP_OUTPUT_RECORDS | 7 | 7 |
| REDUCE_INPUT_GROUPS | 4 | 4 |
| REDUCE_INPUT_RECORDS | 7 | 7 |
| REDUCE_OUTPUT_RECORDS | 4 | 4 |
| REDUCE_TASKS_FINISHED | 2 | 2 |
| part-r-00000 | alpha<TAB>3, beta<TAB>2 | same |
| part-r-00001 | omega<TAB>1, zeta<TAB>1 | same |
The od output confirmed literal tab bytes.

Reducer task evidence:
- REDUCE_TASKS_FINISHED=2, one increment per reduce-task cleanup.
- Both attempt directories exist: attempt_local243265165_0001_r_000000_0 and _r_000001_0.
- Both part files have content.
- SHUFFLED_MAPS=2 and MERGED_MAP_OUTPUTS=2.

Concurrency: I observed only that both reducers completed. Concurrent execution is not proven. SLF4J fell back to the NOP logger, so there is no per-task start or end record. One run's timestamps are compatible with overlap but do not prove it: both attempt directories have the same mtime (16:46:46.404501498), and part-r-00001 was last written at .424 and part-r-00000 at .428.

Determinism: all 8 spec outputs from the two spec runs existing at comparison time that use the correct token logic are byte-identical to gate 2. Hashes are part-r-00000 8b184a7d...704f and part-r-00001 8db40a47...f9. Four other spec outputs starting with `alpha<TAB>6` come from the deliberately wrong mapper.

Failure paths exercised on the real path, each in the spec:
- A throwing mapper gives state FAILED and a failing outcome, and runVerified throws.
- A hanging mapper with an 8 second deadline gives timedOut=true and state KILLED, with the mapper confirmed started.
- A wrong-count mapper gives SUCCEEDED with 2 mismatches.
- Input above 4096 bytes is refused before any write; exactly 4096 bytes runs.
- Output above 4 KiB gives a failing outcome and is not read.
- An existing output path is refused, the probe mapper is not called, and the sentinel is untouched.
- A first letter outside a to z fails the job, and so does an empty token.
- Work directories outside the target are refused: relative, the target itself, a sibling path, a `..` path, and a symbolic link.
- main's refusal of bad arguments. Non-zero exit through sbt was observed for a refusal only (items 3 and 6). A failed job cannot be forced through main itself because main fixes the mapper, so runVerified carries that path.

Paths: /tmp/hadoop-* does not exist after the runs, nor does /tmp/mapred*. No Hadoop property is missing. /tmp/hsperfdata_namkhanh is the JVM's own file. The gate 2 work directory holds hadoop-tmp/local, hadoop-tmp/staging, input and output. No cluster-temp directory was created, although mapreduce.cluster.temp.dir points there.

Reject totals: none exist in this spike; it has no reject format. Malformed tokens fail the job instead.

Provenance: outputs carry none, because the required output is exactly word<TAB>count.

Public seam in package scholarchain.hadoop.spike:
- LocalJobSpike.run(workDir, inputLines, mapperClass, deadline): SpikeOutcome
- LocalJobSpike.verify(outcome): Vector[SpikeCheck]
- LocalJobSpike.comparison(outcome)
- LocalJobSpike.runVerified(workDir, inputLines, mapperClass, deadline, out)
- LocalJobSpike.main
- LocalJobSpike.targetRoot, targetRootFrom, outputDir
- LocalJobSpike.InputLines, DefaultDeadline
- SpikeRefused, SpikeVerificationFailed
Refusals throw SpikeRefused. A work directory may exist only if it is empty.

JVM or classpath failure, with owner:
- No job failed for class loading, module access, JVM or classpath reasons. No fork or JVM option was needed in the sbt JVM.
- One non-failing shutdown trace, owner build-engineer if it should be silenced. In the successful gate 2 run only, after sbt printed [success], stderr showed:
  Exception in thread "Thread-3" java.lang.RuntimeException: java.nio.file.NoSuchFileException: /home/namkhanh/ScholarChain/target/bg-jobs/sbt_a8c49b23/target/7a32a368/4bd3415a/hadoop-client-api-3.4.2.jar
  at org.apache.hadoop.conf.Configuration.loadResource(Configuration.java:3142) ... at org.apache.hadoop.util.ShutdownHookManager$1.run(ShutdownHookManager.java:102)
  The trace shows Hadoop's shutdown hook reading configuration from a jar in sbt's bg-jobs classpath copy, and that file was gone. The wrapper still exited 0. I made no build change and tested no fix, so this is not BLOCKED-ON. The trace did not appear in any other log, including the check log.

ASSUMPTIONS:
- A failed job's exit path is an exception from main, not sys.exit, because sbt runs main in its own JVM. Exit 1 was observed for this mechanism through sbt, not under a plain java launcher.
- `targetRoot` accepts test-classes and sbt's bg-jobs location by finding build.sbt and modules/hadoop/src above the class. Any other location refuses loudly.

RISKS:
- Scala 3 and Hadoop: spec work directories accumulate under modules/hadoop/target/hadoop-spike-spec/, because the spike deletes nothing. `clean` removes them. Hadoop-side temporary directories also stay in each work directory.
- test-engineer's suites will share this JVM and run in parallel with this spec. This run had one spike suite, so parallel job execution in one JVM is unobserved.
- The 8 second hang test asserts that the mapper started, so extreme load during parallel suites could make it flaky.
- `killJob` relies on interrupting the mapper. A mapper that ignores interruption would stay running after KillGrace, with the outcome reporting timed out and an unconfirmed kill. That path was not exercised.
- Provided Hadoop jars are on the Test classpath, so the job jar and EMR runtime remain unexercised. The spike is outside the production jar by location only; the orchestrator's repeat jar listing was not part of this order.
- Scala 2.12 and Spark: no change and no new risk.

STOP HOOK: The hook blocked once while my check was still running, and this was a real stale marker. I did not start another sbt. The running check finished and refreshed the marker through markTestRun.

MANUAL ACTION REQUIRED: Archive the raw logs in /home/namkhanh/ScholarChain/modules/hadoop/target/hadoop-spike-logs/ :
- gate1-testOnly.out.txt
- gate1-testOnly-after-repair.out.txt
- gate2-runMain.out.txt (the failed first run)
- gate2-runMain-repaired.out.txt
- gate2-negative-existing-output.out.txt
- gate3-check.out.txt

BLOCKED-ON OWNER: None.

BLOCKED-ON EVIDENCE: None. No artifact was missing and nothing was downloaded.

NEXT GATE: test-engineer (Step 5) writes independent tests under tests/adversarial/hadoop/, then the orchestrator runs the open-gap verification, the integrated check and code-reviewer.
