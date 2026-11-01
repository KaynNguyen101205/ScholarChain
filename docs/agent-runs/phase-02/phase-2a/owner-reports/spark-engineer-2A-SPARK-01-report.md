STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: 2A-SPARK-01. Variant `sparkAnalytics` (Scala 2.12.18) on `core212`. No `core` or Scala 3 artifact was used.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/compat/SparkCompatibilitySpec.scala (package `scholarchain.compat`, sha256 8fcc7cb83f1e5c45735fddc8fc21bbc2d84771cf2c6c9d092a16c670f18a7c48)

FILES MODIFIED: None. There is no main source, and build.sbt and modules/core are unchanged. CompatFixture.scala and the golden file have the same sha256 as before the run (33f3eaeb... and ee6b40f3...).

COMMANDS RUN (all with `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 <args>`):
| Command | Exit | Log |
|---|---|---|
| `sparkAnalytics/scalafmtAll` | 0 | target/phase-2a-logs/90-spark-scalafmt.log |
| `sparkAnalytics/test` (first run) | 0 | target/phase-2a-logs/91-spark-test.log |
| `sparkAnalytics/test` (fail proof, spec temporarily changed) | 1, expected | target/phase-2a-logs/92-spark-failproof.log |
| `sparkAnalytics/test` (after restore) | 0 | target/phase-2a-logs/93-spark-final-test.log |
| `sparkAnalytics/scalafmtCheckAll` | 0 | target/phase-2a-logs/94-spark-fmtcheck.log |
No process stalled. I did not run `clean`, root `fmt`, `packageJobs`, `dockerLocal`, or `check`.

TEST RESULTS (final run, log 93):
- Total 5. Succeeded 5, failed 0, canceled 0, ignored 0, pending 0. 1 suite, 0 aborted.
- The 5 tests are:
  1. A groupBy aggregate across a shuffle returns the exact totals per key.
  2. Tasks encode a closure-shipped fixture and decode the golden text exactly.
  3. The fixture object crosses a Java-serialized groupByKey shuffle unchanged.
  4. The fixture object crosses a Kryo-serialized shuffle without registration.
  5. Tasks run on the Scala 2.12 variant with no Scala 3 runtime and the ledger versions.

VALIDATION RESULTS:

Versions observed inside tasks (probe in test 5, printed by `info` in the test log): Scala 2.12.18, Spark 3.5.8, Java 17.0.20.1.
- Scala and Spark are compared with exact equality against the `scala212` and `spark` ledger values.
- `java.specification.version` is compared with exact equality against the `java` ledger value.
- The forked working directory did not need to be assumed. The spec walks up from `user.dir` to find project/versions.properties, and a missing ledger fails the test. So the exact ledger comparison was used instead of the 3.5. prefix fallback.
- `VariantMarker.root` in tasks is exactly "scala-2.12".
- `scala.runtime.Scala3RunTime$` does not load (false), asserted on all 4 partitions.
- I added a positive control: the same probe does load `scala.runtime.ScalaRunTime$`, so the false result is not an always-false probe.
- Each probe also asserts a thread name starting with "Executor task launch worker".

Output schemas: none. This is test-only, and no output is written.

Invariant results:
- Aggregate: exact rows (a,10,3), (b,7,2), (c,4,1). The plan string contains "Exchange hashpartitioning", and ShuffleMapStage 0 is in the log.
- Closure: on 4 partitions, `write(shipped)` equals the golden text and the decode equals sample on the driver. The captured value is a copy (`ne` the JVM-wide sample), so it passed through the closure serializer.
- Java shuffle: 6 rows across 3 input and 2 output partitions.
  - The ShuffleDependency serializer is asserted to be JavaSerializer.
  - Rows carry the fixture object and are not JSON on the wire.
  - After the shuffle every row is a copy, re-encodes exactly to the golden text, and equals sample on the driver.
  - Key-to-partition placement is asserted exactly.
- Kryo shuffle: same checks, with the dependency serializer asserted to be KryoSerializer.

Fail proof:
- I changed 4 expected values in the spec only: the aggregate total b 7 to 8, the golden expectation with "x" appended at its 2 call sites, and the Scala 3 loads expectation false to true.
- All 5 tests failed inside the Spark tests, at the changed assertions. Examples: "Expected List(("a", 10, 3), ("b", 8, 2), ("c", 4, 1)), but got ArrayBuffer(... ("b", 7, 2) ...) (SparkCompatibilitySpec.scala:197)" and "Expected Set(true), but got Set(false) (SparkCompatibilitySpec.scala:242)". For the 3 golden failures I confirmed the FAILED line and that the message starts with the expected golden text, but I did not read those messages to the end.
- sbt exited 1 with "Tests: succeeded 0, failed 5".
- I restored the spec from a scratch copy, and the sha256 is identical to before (8fcc7cb8...). The rerun passed 5 of 5.

Kryo: tested, and it passed without registration, because `spark.kryo.registrationRequired` stays at its default of false. It runs in the one session through `ShuffledRDD.setSerializer(new KryoSerializer(conf))`, so no second session was needed. Limit: this covers one shuffle only. `spark.serializer=KryoSerializer` was not set globally, so the closure path and task results stayed on Java serialization, and the session default was not tested with Kryo.

WARNs (the same 3 in logs 91, 92 and 93; none concern serialization or the module opens):
- `Utils: Your hostname, Kayane resolves to a loopback address: 127.0.1.1; using 10.255.255.254 instead (on interface lo)`, plus its SPARK_LOCAL_IP hint. This is a WSL host artifact. `spark.driver.host` and `spark.driver.bindAddress` are set to 127.0.0.1, but task log lines still show 10.255.255.254 as the executor host.
- `NativeCodeLoader: Unable to load native-hadoop library`. Harmless.

This is upstream Apache Spark 3.5.8 from Maven in local mode. It does not prove EMR runtime compatibility.

ASSUMPTIONS:
- Spark's own `spark.serializer` default (Java) stays in use for the session.
- The spec ran only inside the repository tree, which the ledger walk needs. A run from outside the tree fails the test rather than skipping the check.

RISKS:
- Local mode runs tasks in the driver JVM on `local[2]`. The "executor" readings therefore come from the same JVM and classpath as the driver, so they show nothing about classpath isolation or shipped jars. Serialization round trips are real, but no bytes cross a process boundary. The shuffle was on local disk through one executor.
- The classpath here includes `core212` test classes and Spark as Provided. The job-jar assembly was not exercised.
- The uPickle codec itself was not serialized. Closures resolve `CompatFixture.rw` through the object on the task side, and only the fixture value is shipped. I did not test whether a codec instance can be captured in a closure. Later Spark jobs should resolve codecs inside tasks the same way, or test capture separately.
- The role procedure lists a sample run and `sbt check`. This work order forbids `check`, and the spec is the only run, so the repository definition of done is not yet met for this change.

MANUAL ACTION REQUIRED: None. `.claude/.last-test-run` was not touched and is absent. The SubagentStop hook may block on the absent marker. That is expected, I do nothing for it, and I would stop again.
BLOCKED-ON OWNER: None
BLOCKED-ON EVIDENCE: None
NEXT GATE: `code-reviewer` review, then an orchestrator-run `sbt check`.
