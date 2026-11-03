# build-engineer report, work order 4B1-BUILD-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: build-engineer
WORK ORDER: 4B1-BUILD-1, wire independent Hadoop tests into the hadoop Test configuration. Target: existing `hadoop` sbt project (Scala 3, depends on `core`). Base: main at fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d plus the uncommitted 4B1-DOMAIN-1 delta, which I did not touch. HEAD is unchanged. Nothing was staged or committed.

FILES CREATED: None. Nothing was created under tests/**. tests/adversarial still holds only .gitkeep and build-gates.

FILES MODIFIED:
- /home/namkhanh/ScholarChain/build.sbt (8 insertions, 1 deletion, hadoop project only):
  - Test / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "tests/adversarial/hadoop/src/test/scala"
  - Test / unmanagedResourceDirectories += (ThisBuild / baseDirectory).value / "tests/adversarial/hadoop/src/test/resources"
  - a 3-line comment
No .scalafmt.conf or project/* change was needed: `git diff --stat -- project .scalafmt.conf build.sbt` lists build.sbt alone. No Test / fork or JVM option was added, and sparkTestJvmOptions was not copied.

COMMANDS RUN (repository root, one sbt at a time, ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh, Java 17.0.20.1, sbt 1.13.1):
1. Baseline before the edit: show of both Test root settings and hadoop/dependencyClasspath. Exit 0.
2. Show and inspect run after the first edit. Exit 0. It showed the assembly reads Runtime/fullClasspath, so I corrected my comment. All evidence below comes from later runs on the final build.sbt.
3. show hadoop/Test/unmanagedSourceDirectories, unmanagedResourceDirectories, Test/sourceDirectories, Compile roots, Test/unmanagedSources, both fileInputs settings, scalafmtFilter, Test/fork, Test/javaOptions, Test/definedTestNames. Exit 0.
4. inspect hadoop/scalafmtCheckAll, hadoop/Test/scalafmtCheck, hadoop/scalafmtFilter. Exit 0.
5. checkScalaBoundary, hadoop/assembly, show hadoop/assembly/assemblyOutputPath. Exit 0.
6. check. wrapper_exit=0, 16:36:25.
Outside sbt: `jshell` with the JDK PathMatcher (in memory), `unzip -Z1`, `comm`, `git diff`, `git status --short`, `git rev-parse HEAD`.

TEST RESULTS (check gate, markTestRun lines, all Passed):
- contractTests 456
- core 1052
- core212 1052
- entityResolution 0
- hadoop 3
- rag 0
- services 0
- sparkAnalytics 5
- storage 0
The gate output had no [warn], [error] or *** FAILED lines. `.claude/.last-test-run` was written by markTestRun at 16:36:25 and is newer than build.sbt (16:34:39).

VALIDATION RESULTS:

Check 1, wiring: PASS. Each new root appears exactly once, and all existing roots remain.
- Source roots, baseline: modules/hadoop/src/test/{scala,scala-3,java}. After: the same three plus /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala.
- Resource roots, baseline: modules/hadoop/src/test/resources. After: the same plus /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/resources.
- hadoop Compile roots show src/main only. Test/fork is false and Test/javaOptions is empty.
- The missing directories did not fail show, Test/compile or check.

Check 2, formatting dialect: no change needed.
- .scalafmt.conf sets runner.dialect = scala3 by default.
- The work order mentions "two glob overrides"; the file actually has five globs (three for modules/core, one for modules/spark, one for *.sbt) plus the project regex.
- I ran all six patterns through the JDK PathMatcher against two sample paths under the new root, one with a package named `project`. Both had 0 matches, so they get scala3.
- Controls: a modules/core spec, build.sbt and project/Ledger.scala each matched exactly one pattern.
- These are samples, not every future path. A subpath containing a segment such as modules/spark would match that override; the frozen plan has none.

Check 2, scalafmtCheckAll coverage: confirmed through build metadata, not by formatting a real file, because no file exists in the root.
- inspect hadoop/Test/scalafmtCheck lists dependencies on hadoop/Test/scalafmt/unmanagedSourceDirectories and hadoop/Test/scalafmt/unmanagedSources.
- inspect shows hadoop/Test/scalafmt/unmanagedSources is provided by hadoop/Test/unmanagedSources.
- hadoop/Test/unmanagedSources/fileInputs includes tests/adversarial/hadoop/src/test/scala/**/*.{java,scala}.
- scalafmtFilter is the empty string, so the plugin's diff-based source filters are off.
- Limit: scalafmtCheckAll resolves configurations dynamically, so inspect shows only thisProjectRef and loadedBuild as its dependencies. The Test link rests on the plugin's own description: "all configurations in which it is enabled (by default Compile and Test)". The check's "Checking N Scala sources" lines do not name files.

Check 3, module graph: PASS. "checkScalaBoundary: 9 projects, 27 classpaths, clean", in the standalone run and twice in check. `git diff` shows project/ScalaBoundary.scala unchanged.

Check 4, production packaging: PASS.
- Jar: /home/namkhanh/ScholarChain/modules/hadoop/target/scala-3.3.9/hadoop-assembly-0.1.0-SNAPSHOT.jar, 10147458 bytes, jar hash 799fd50c72e860e4a55a5f417769454411a03edb.
- Entries: 4923 (4864 files, 59 directories).
- Search counts, all 0: scalatest, scalactic, HadoopClientCompatSpec, scholarchain/compat, scholarchain/adversarial, TextNormalizationSpec, TextNormalizationLocaleProbe, golden, org/apache/hadoop/.
- Intersection of jar entries with test output: hadoop test-classes 2 files, 0 in the jar; core test-classes 138 files, 0 in the jar.
- Positive control: all 532 files of core main output are in the jar.
- hadoop/assembly/fullClasspath depends on Runtime/fullClasspath. No adversarial class exists yet, so the orchestrator must repeat this listing after test-engineer delivers.

Check 5, gate: check exit 0.

OPEN GAP, not faked: discovery of real tests through this wiring is unproven. hadoop/Test/definedTestNames currently lists only scholarchain.compat.HadoopClientCompatSpec, and the new root contains no file. After test-engineer delivers, the orchestrator should verify:
- show hadoop/Test/unmanagedSources lists each delivered file once
- hadoop/Test/definedTestNames lists each delivered spec once
- check passes, which also exercises real formatting of that root
- the jar listing is repeated, including scholarchain/adversarial

MODULE GRAPH (unchanged, and CLAUDE.md remains true):
- core -> none
- core212 -> none
- hadoop -> core
- entityResolution -> core
- sparkAnalytics -> core212 (compile->compile;test->test)
- storage -> core
- rag -> core, storage
- services -> core, storage, rag
- contractTests -> core (test->compile;test->test)
No sbt project, dependency, ScalaBoundary table, requiredTestProjects entry or Provided-organization entry changed. There is no Hadoop-to-entityResolution dependency. core, core212 and sparkAnalytics definitions are unchanged.

VERSION LEDGER: project/versions.properties unchanged, with no new key or value. Mirrors unchanged, and checkVersionMirrors passed as part of check.

ENVIRONMENT INPUTS: No new build input. The build still reads only java.specification.version. Java 17 is selected by the wrapper's -java-home.

ASSUMPTIONS:
- A path built from (ThisBuild / baseDirectory) follows coreRoots, as ordered.
- The "Test sources are discovered once" requirement in 00-work-order.txt can only be shown at the root level today.

RISKS:
- Scala 3 and Hadoop: adversarial tests compile in the same Test unit as modules/hadoop/src/test on Scala 3. A compile error in either tree stops the other tree's tests and blocks check. Tests in the two trees can see each other's classes, so a duplicate fully qualified name is a shared failure.
- Hadoop: hadoop depends on core at compile scope only, so tests in the new root cannot use core's Test classes. Adding that edge would be a constitutional change.
- Hadoop: Test/fork is false and Test/parallelExecution was observed true in the 00-offline-probe output, so a LocalJobRunner job would run inside the sbt JVM alongside other suites. JVM settings stay deferred until the spike shows a concrete failure, as ordered.
- Hadoop: hadoop-client-api and hadoop-client-runtime stay Provided, which is why the jar has no org/apache/hadoop/ entries. This run says nothing about EMR runtime compatibility.
- Scala 2.12 and Spark: no change and no new risk.
- Side effect outside the repository, not requested: running jshell created ~/.java/.userPrefs at 16:35 (empty lock files and a `tool` directory; ~/.java did not exist before). It is harmless, and I left it in place because cleanup is out of scope.

STOP HOOK: The hook blocked once on build.sbt while my check was still running. That was a real stale marker rather than the known mtime-only case. I did not rerun sbt for it. I waited for the same check to finish, and it refreshed the marker through markTestRun.

MANUAL ACTION REQUIRED: None required. Optional: remove ~/.java/.userPrefs.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None. No artifact was missing and nothing was downloaded.
NEXT GATE: hadoop-engineer (Step 4), then test-engineer (Step 5). The orchestrator then runs the open-gap verification above, followed by the integrated check and code-reviewer. This report does not claim Phase 4 completion.
