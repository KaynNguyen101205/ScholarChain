STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 2B-HADOOP-01. Target project is `hadoop` (Scala 3.3.9, depends on `core`). It does not touch `core212`, modules/spark, or any Scala 2.12 artifact.

Spec passes 3/3 and fails on the missing class when the runtime jar is removed, but one work-order premise was wrong (see below). `sbt check` was not run, as the work order requires, so it is still open.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/compat/HadoopClientCompatSpec.scala
  sha256 dc89aa3b64501ceb9c4c1a85eda67623e882da376f3136f4da05683e52fc2fa5
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/.gitkeep
  empty, sha256 e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855

FILES MODIFIED: None.

COMMANDS RUN (repo-relative log paths, all sbt with `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`):
| Step | Args | Exit | Log |
|---|---|---|---|
| 1 | `hadoop/scalafmtAll` | 0 | target/phase-2b-logs/h01-scalafmtAll.log |
| 1 | `hadoop/test` | 0 | target/phase-2b-logs/h02-test.log |
| 1 | `hadoop/scalafmtCheckAll` | 0 | target/phase-2b-logs/h03-scalafmtCheckAll.log |
| 2 | `"set hadoop / libraryDependencies ~= (_.filterNot(_.name == \"hadoop-client-runtime\"))" hadoop/test` (run once) | 1, expected | target/phase-2b-logs/h04-exposure.log |
| 3 | `hadoop/test` | 0 | target/phase-2b-logs/h05-test-after.log |

I also ran a scratch Java probe with the JDK 17 `javac` and `java` directly, outside the repo and without sbt: /tmp/claude-1000/-home-namkhanh-ScholarChain/958677bc-f6fe-4821-8395-1f917faf1d32/scratchpad/probe/Probe.java. Nothing stalled.

TEST RESULTS:
- h02 and h05 are identical: `Total number of tests run: 3`, `Suites: completed 1, aborted 0`, `Tests: succeeded 3, failed 0, canceled 0, ignored 0, pending 0`.
- h04 (runtime jar removed): `Total number of tests run: 0`, `Suites: completed 0, aborted 1`, `Tests: succeeded 0, failed 0, canceled 0, ignored 0, pending 0`, `*** 1 SUITE ABORTED ***`, exit 1.

EXPOSURE ERROR (h04, lines 11-12, plus its cause and the sbt line). This is a runtime error from the spec, not a resolve or compile error:
```
[info] scholarchain.compat.HadoopClientCompatSpec *** ABORTED ***
[info]   java.lang.NoClassDefFoundError: org/apache/hadoop/shaded/com/ctc/wstx/io/InputBootstrapper
[info]   Cause: java.lang.ClassNotFoundException: org.apache.hadoop.shaded.com.ctc.wstx.io.InputBootstrapper
[info]   at scholarchain.compat.HadoopClientCompatSpec.testFun$proxy1$1(HadoopClientCompatSpec.scala:18)
[error] Test suite scholarchain.compat.HadoopClientCompatSpec failed with java.lang.NoClassDefFoundError: org/apache/hadoop/shaded/com/ctc/wstx/io/InputBootstrapper.
```
Line 18 is the `new Configuration().get("fs.defaultFS")` call in the first test. The suite aborts rather than reporting a failed test because ScalaTest treats a LinkageError as an abort. sbt still exits 1. Nothing in the spec catches it.

VALIDATION RESULTS:
- The premise "`new Configuration(false)` or a plain set/get may never parse XML and would not exercise the missing class" is only half right. Results from the probe:

| Classpath | Call | Result |
|---|---|---|
| API jar + runtime jar | `new Configuration(false).get("fs.defaultFS")` | `null`, so core-default.xml is not loaded |
| API jar + runtime jar | `new Configuration().get("fs.defaultFS")` | `file:///` |
| API jar only | `new Configuration()` with no `get` | Same NoClassDefFoundError |
| API jar only | `new Configuration(false)` then set/get | Same NoClassDefFoundError |

- The error is raised when the `Configuration` class is first used, before any XML parsing. Its trace points at the constructor call site, with no parse frames.
- With bytecode verification disabled on the API jar alone, the failure moves to `Configuration.<clinit>` (Configuration.java:360) on `WstxInputFactory`. So linking raises `InputBootstrapper`, and static initialization is a second failure point behind it.
- Two independent guards result:
  - Any use of `Configuration` guards the missing class.
  - The `fs.defaultFS == file:///` assertion separately proves that default resources really parsed. A `false` configuration would not prove that.
- The spec follows the work order: it uses defaults ON, and its comment states only the verified fact that `false` returns null.
- `sha256sum .claude/.last-test-run` is 093122b1c9fbf622620f67f98f95547c131fd1b2e081457257e9d296c7f2aa2a, unchanged across the run.
- `git status --short` lists the same top-level untracked entries as the start snapshot, and `git diff --stat` is empty.
- Hadoop job contracts, counters and reject totals: none. No job exists yet, per the work order. The deterministic sample run in my role procedure does not apply, because there is no job output to compare.
- Spec coverage is 3 tests, none using try/catch, Try or intercept:
  1. `fs.defaultFS` parsed from core-default.xml equals `file:///`.
  2. A test-only string and int key read back exactly through typed getters.
  3. An unset key returns the supplied default, for both string and int.

ASSUMPTIONS: The Java probe's classpath (API jar, slf4j-api, commons-logging) stands in for the API-only case. The sbt exposure run in h04 independently confirmed the same error.

RISKS:
- An API-only classpath shows up as `Suites: aborted 1` with 0 tests run, not as failed tests. Anyone reading only the failed count sees 0, so read the abort line or the exit status.
- The `SLF4J: Failed to load class "org.slf4j.impl.StaticLoggerBinder"` lines in test logs are a no-op logger notice, not a failure.

MANUAL ACTION REQUIRED: None.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None.

NEXT GATE: The orchestrator runs `sbt check`, then `code-reviewer`. I did not run `check`. The SubagentStop hook may block my first stop on the stale `.claude/.last-test-run` marker; I will not act on it and will stop again.
