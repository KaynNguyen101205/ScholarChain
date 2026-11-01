STATUS: COMPLETE. The expected `check` failure is present: `markTestRun` fails because no tests exist yet, and the marker stays absent.
OWNER: build-engineer
WORK ORDER: 2A-BUILD-01. Variants touched: `core` (Scala 3), `core212` (Scala 2.12), `sparkAnalytics` (Scala 2.12).

FILES CREATED:
- /home/namkhanh/ScholarChain/build.sbt
- /home/namkhanh/ScholarChain/.scalafmt.conf
- /home/namkhanh/ScholarChain/.gitignore
- /home/namkhanh/ScholarChain/project/build.properties
- /home/namkhanh/ScholarChain/project/plugins.sbt
- /home/namkhanh/ScholarChain/project/versions.properties
- /home/namkhanh/ScholarChain/project/Ledger.scala (ledger reader)
- /home/namkhanh/ScholarChain/project/BuildGates.scala (mirror check, test gate, atomic marker write)

FILES MODIFIED: none tracked. Nothing is committed.

Generated and ignored: `.bsp/`, `.variants/core212/target`, `modules/*/target`, `tests/contracts/target`, `target/`. I wrote no source under `modules/**` or `tests/**`, so `modules/` and `tests/` currently hold only `target` output.

COMMANDS RUN (real repo unless marked; all with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` and `timeout`, except gate 4; logs under /home/namkhanh/ScholarChain/target/phase-2a-logs/)

Final gates:
| Command | Exit | Log | Result |
|---|---|---|---|
| `Test/compile` | 0 | 60-final-test-compile.log | Pass |
| `check` | 1 (expected) | 61-final-check.log | All earlier steps succeed. `markTestRun` names core, core212, sparkAnalytics, contractTests. Marker absent. |
| `markTestRun` directly | 1 (expected) | 62-final-marktestrun.log | Same failure. Marker absent. |
| `sbt checkJdk` on default Java 21 (gate 4, run once) | 1 (expected) | 44-gate4-jdk-guard-default-java.log | "sbt is running on Java 21, and this build requires Java 17. Select the JDK with: sbt -java-home <JDK home> <command>" |
| `show` wiring, classpaths, `evicted` (gate 5) | 0 | 45-gate5-show.log | See below |
| `services/dockerPreflight` | 1 (expected) | 63-final-docker-preflight.log | "dockerLocal: services has no single main class, so an image would have no entrypoint. No image was built." |
| `alias` | 0 | 64-aliases.log | All four aliases defined |

Earlier real-repo runs:
- 01-test-compile-first.log: exit 1, my merge-strategy type error, fixed.
- 02-test-compile-second.log: exit 0.
- 03-fmt.log and 40-fmt-final.log: exit 0.
- 41-gate1-test-compile.log: exit 0.
- 42-gate2-check.log and 43-gate3-marktestrun.log: exit 1, expected.

After logs 41 to 45 I made one comment-only edit to build.sbt that removed a Spark version from a comment. I reran `Test/compile`, `check`, and `markTestRun` (logs 60 to 62). I did not rerun the default-JDK guard, as ordered. It ran on the same `checkJdk` code.

Bootstrap runs:
| Run | Exit | Log |
|---|---|---|
| `reload plugins` | 0 | 50-bootstrap-reload-plugins.log |
| Runner from another cwd | 124, stalled | 51-bootstrap-other-cwd.log |
| Bad ledger value in a throwaway copy | 1 (expected) | 52-bootstrap-bad-value.log |
| Launcher jar from another cwd | 0 | 53-bootstrap-launcher-other-cwd.log |

Throwaway probe, target/phase-2a-probe (not repository source):
| Scenario | Exit | Log |
|---|---|---|
| Full check with `fmt`, before the `-release` change | 0 | 10-probe-check-all-pass.log |
| Scala 2.12 `-target:17` | 0, but still class version 52 | 11-probe-212-target17.log |
| Spark without add-opens | 1 | 12-probe-spark-no-add-opens.log |
| Dialect probes | see next section | 13, 14-*, 15-*, 16-* |
| Full check passing, marker written | 0 | 20-probe-check-pass.log |
| Failing test: marker mtime unchanged | 1 | 21-probe-failing-test.log |
| Aborted suite: marker mtime unchanged | 1 | 22-probe-suite-abort.log |
| Ignored-only contractTests: "contractTests: required project ran zero tests" | 1 | 23-probe-ignored-only.log |
| Mirror cases: sbt differs, scalafmt differs, ledger key missing, nested-only `version` | 1 each | 30 to 33 |
| Bare `version` value with a trailing comment accepted | 0 | 34 |
| Misformatted plugins.sbt stops check | 1 | 35 |
| Misformatted source stops check; zero `markTestRun` lines | 1 | 36 |
| `Docker/stage` with `Docker/dockerExecCommand` set to /bin/false | 0 | 37 |

Not run, as ordered: `dockerLocal`, `packageJobs`. No AWS, Terraform, `publishLocal`, `+`, or `++`.

TEST RESULTS:
- Real repo: no tests exist, so 0 tests ran in all nine projects.
- Probe: 1 test each passed in core, core212, hadoop, sparkAnalytics, contractTests, with 0 in the other four.
  - The core spec printed "scala-3 Only3 helper-3" and the core212 spec printed "scala-2.12 only212 helper-2.12", so each variant saw only its own root.
  - uPickle `macroRW` round-tripped in both variants.
  - The Spark test reported spark 3.5.8, scala 2.12.18, java 17.0.20.1, and used `core212` main and test classes.

VALIDATION RESULTS:
- Gate 5 wiring:
  - `core` source: `modules/core/src/{main,test}/scala` and `scala-3`.
  - `core212` source: `modules/core/src/{main,test}/scala` and `scala-2.12`.
  - Both variants' resources: `modules/core/src/{main,test}/resources`.
  - `core212/target` = `.variants/core212/target`. `crossScalaVersions` shows one value on each project displayed (`core`, `core212`, `sparkAnalytics`).
  - Internal classpaths match the graph. Root has none. `sparkAnalytics` Test sees `core212` classes and test-classes only.
- `git ls-files -ci --exclude-standard`: 0 files. `git check-ignore` matched every new path.
- Version literal grep: no version remains outside the ledger and the two mirrors. The remaining matches are the `scala-2.12` root name, a Scala 2.12 comment, and two RAM percentages.
- Image tag: `eclipse-temurin:17.0.20.1_1-jre` returned HTTP 200 from the Docker Hub tags API, status active, with amd64 and arm64 images.
- Dockerfile from the probe:
  - Both stages start from the ledger image.
  - `USER 1001:0`, `ENTRYPOINT ["/opt/docker/bin/services"]`.
  - application.ini holds `-J-XX:InitialRAMPercentage=50.0` and `-J-XX:MaxRAMPercentage=75.0`.
  - No secrets or endpoints in the Dockerfile.
- `assemblyOption`: `includeScala` false on `sparkAnalytics`, true on `hadoop`.
- `Runtime` external classpaths show no Spark or Hadoop jar, in the portion of log 45 I read.

MODULE GRAPH (verified by the internal classpaths in log 45):
- `core` -> none
- `core212` -> none
- `hadoop` -> `core`
- `entityResolution` -> `core`
- `sparkAnalytics` -> `core212` (compile->compile;test->test)
- `storage` -> `core`
- `rag` -> `core`, `storage`
- `services` -> `core`, `storage`, `rag`
- `contractTests` -> `core` (test->compile;test->test)
- `root` aggregates all nine with no code dependency, stated in a build.sbt comment.

No cycles. Nothing but `sparkAnalytics` depends on `core212`.

LEDGER (project/versions.properties, verbatim):
```
# ScholarChain version ledger: the single source of every version in this build.
# build-engineer owns keys and layout. dependency-updater updates existing values.
# Two values have mirrors, kept equal by the checkVersionMirrors task:
#   sbt      -> sbt.version in project/build.properties
#   scalafmt -> version in .scalafmt.conf

# Project
scholarchain=0.1.0-SNAPSHOT

# Toolchain
java=17
sbt=1.13.1
scala3=3.3.9
scala212=2.12.18
scalafmt=3.11.5

# Libraries
hadoop=3.4.2
scalatest=3.2.20
spark=3.5.8
upickle=4.4.1

# sbt plugins
sbtAssembly=2.5.0
sbtNativePackager=1.13.0
sbtScalafmt=2.6.2

# Container base image, as a complete pinned reference
containerBaseImage=eclipse-temurin:17.0.20.1_1-jre
```
All candidates resolved. I added two keys beyond the candidates so the build holds no literal: `java` (read by `checkJdk` and Scala 3 `-release`) and `scholarchain` (project version).

BOOTSTRAP VERIFICATION:
- plugins.sbt reads the ledger with `java.util.Properties` through the meta-build's `baseDirectory`. `addSbtPlugin` takes a plain value, so plugins.sbt uses its expansion, `Defaults.sbtPluginExtra`.
- `reload plugins` then `show libraryDependencies` showed sbt-scalafmt 2.6.2, sbt-assembly 2.5.0, sbt-native-packager 1.13.0.
- Different cwd:
  - The runner has no project-dir option. With no project/build.properties in its cwd it starts a thin client, and it stalled until `timeout` (exit 124, log 51). I kept the log and did not retry that form.
  - The launcher jar run directly from an empty scratch directory, with `-Duser.dir=/home/namkhanh/ScholarChain`, succeeded. It showed baseDirectory `/home/namkhanh/ScholarChain/project`, the same three plugin versions, and `services/dockerBaseImage` from the ledger.
  - The launcher jar was the cached 2.0.12 launcher, booting sbt 1.13.1.
- Bad value: `sbtAssembly=0.0.0-ledger-probe` in target/phase-2a-boot failed with `Error downloading com.eed3si9n:sbt-assembly...:0.0.0-ledger-probe`. The real ledger stayed at 2.5.0.

ENVIRONMENT INPUTS:
- The build reads no environment variables.
- Its only environment input is the JVM's `java.specification.version`, which must equal ledger `java`, selected with `sbt -java-home`.
- The runner's own inputs, such as JAVA_HOME and SBT_OPTS, are noted in the build.sbt comment and are not read by the build.
- `SPARK_LOCAL_IP` was not needed on this host, so it is not set.

COMPATIBILITY RISKS:
1. Hadoop: `hadoop-client-api` alone compiles, but at test runtime the probe got `NoClassDefFoundError: org/apache/hadoop/shaded/com/ctc/wstx/io/InputBootstrapper`. Any Hadoop test that loads `Configuration` will fail. The smallest adjustment is `hadoop-client-runtime % Provided` on the same `hadoop` ledger key. I did not add it, because the order names only the API artifact. It needs a structural work order before hadoop-engineer writes tests.
2. Scala 2.12 cannot emit Java 17 bytecode. `-release 17` is accepted, but classes stay at major version 52. `-target:17` warns "Scala 2.12 cannot emit valid class files for targets newer than 8" and also stays at 52. I therefore set `-release` on Scala 3 projects only (proven major 61), and no target flag on Scala 2.12. Class version 52 ran on Java 17 in the probe.
3. Spark 3.5.8's parent POM declares Hadoop 3.3.4, per the preflight, and our `hadoop` project uses 3.4.2. They share no classpath in this build. The EMR release must still supply a matching Spark.
4. Evictions: `evicted` showed only `scala3-library_3` 3.3.9 selected over 3.3.1 and 3.3.6. No eviction warnings appeared. The same `evicted` output covers `sparkAnalytics`, and only that conflict appeared.
5. Spark on Java 17 needs the add-opens. Without them the probe failed with `IllegalAccessError` on `sun.nio.ch.DirectBuffer`.
6. Packaging is unexecuted. The merge strategy and job jars have never run, and `show` proves options only. `packageJobs` covers `hadoop` and `sparkAnalytics`. The others are excluded: `core` and `core212` are libraries bundled into those jars, `storage`, `rag`, and `entityResolution` have no job entry point yet, `services` ships as an image, and `contractTests` is test only. If `entityResolution` becomes an EMR job it needs adding.

NEXT OWNERS, TEST SOURCES:
- domain-engineer: shared tests go in `modules/core/src/test/scala`, compiled by both variants. They must be valid Scala 2.12 and Scala 3, including formatting under the scala212 dialect. Version-specific tests go in `src/test/scala-3` or `src/test/scala-2.12`. These satisfy the `core` and `core212` required projects. A shared test passing in both counts for both.
- spark-engineer: tests go in `modules/spark/src/test/scala`. They run forked and serially on sbt's JVM, and `core212` test helpers are visible.
- test-engineer: contract tests go in `tests/contracts/src/test/scala`, since `contractTests` has no Compile sources. `core` main and test classes are visible.
- `markTestRun` counts passed, failed, and errored tests only, so an ignored-only or canceled-only suite does not satisfy a required project. `check` needs a test in all four required projects before the marker can exist.

ASSUMPTIONS AND DEVIATIONS for review:
- `.scalafmt.conf` uses a regex, not the glob, for `project/*.scala`. Observed: `**/project/*.scala` claimed Scala packages named `project`. A file at `modules/rag/.../project/` got dialect sbt1 and failed to parse, and the sbt1 rule also won over scala212 in core. The regex excludes `/src/main/` and `/src/test/` paths.
- Dialect results (logs 14, 16), read from scalafmt error text. `[dialect ...]` is what scalafmt named; "parsed" means a Scala 3 probe was accepted:
  - modules/spark: `[dialect scala212]`
  - core shared with a `project` package: `[dialect scala212]`
  - a `project/` file: `[dialect sbt1]`
  - `.sbt`: `[dialect sbt1]`
  - modules/rag, including a `project` package: parsed
  - scala-3 root: parsed
  - The scala-2.12 root parsed the symbol literal and procedure syntax.
- Log 15 was a weak probe, because a top-level val is not rejected under scala212. Log 16 replaced it.
- The patterns do not overlap, so I did not need to establish scalafmt's override precedence.
- Additions beyond the order: `markTestRun` also runs `checkJdk`, and `packageJobs` and `dockerLocal` start with `checkJdk`.
- `dockerLocal` ends in `services/Docker/publishLocal`. That is native-packager's local image build, not variant selection through Ivy `publishLocal`, but the reviewer should see it.
- The Phase 2 text asks for empty module source roots. I created none, because this order excludes `modules/**` and Git does not track empty directories.
- `dockerExecCommand` was replaced for log 37 so that no docker binary should run. I infer that from the setting and the "no docker executable" warning. I did not trace it.
- The probes kept a Hadoop test that swallows `Throwable` to report risk 1. It is not in the repository.

RISKS:
- `sbt clean` at root deletes `target/`, including target/phase-2a-logs and both throwaway copies. Archive the logs before any `clean` (`sbt clean check` is allow-listed).
- Log 60 reports `Total time: 2558 s` for a no-op compile, and the clock jumped from about 8:30 to 9:14 PM, yet `timeout 480` did not fire. That fits a suspended WSL VM, but I did not verify the cause. The result itself was exit 0.
- The guard blocked my one `rm -rf`. I removed it and did not work around it, so target/phase-2a-probe and target/phase-2a-boot remain, both ignored.
- The SubagentStop hook may block with "no test marker", because project/* changed and no tests exist. This is expected, and I did not create the marker.

MANUAL ACTION REQUIRED: Decide on `hadoop-client-runtime % Provided` (risk 1).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: `code-reviewer` on the build. `sbt check` then needs tests from domain-engineer (`core`, `core212`), spark-engineer (`sparkAnalytics`), and test-engineer (`contractTests`) to write the marker.
