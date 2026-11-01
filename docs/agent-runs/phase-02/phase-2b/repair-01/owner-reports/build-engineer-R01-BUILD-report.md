STATUS: COMPLETE, with one verification gap. F1, F2, F9, the packageJobs preflight and the Docker note are finished and the active gate passed. F3 is written, but guard denials stopped me from checking any secret-named path, so those ignore rules are unobserved. A human needs to run the command under MANUAL ACTION REQUIRED.

OWNER: build-engineer
WORK ORDER: R01-BUILD. Variants: `core` (3.3.9), `core212` (2.12.18), `sparkAnalytics` (2.12.18 on core212). The graph, one Scala version per project and the shared core source set are unchanged.

FILES CREATED: none in the repository. Probe material is only under /home/namkhanh/ScholarChain/project/target/repair-01/.
FILES MODIFIED (sha256):
- /home/namkhanh/ScholarChain/build.sbt: 6056f0f6678427fc310479c81ef0d4c242f53135c263584adecb689eaa50a6a6
- /home/namkhanh/ScholarChain/project/ScalaBoundary.scala: a121837dc5e15c401eafa199bbb8419e184ea5362514f21aba4e18747f2135d4
- /home/namkhanh/ScholarChain/.gitignore: d6cfd69eb0010511142d188bbfe6af8b6d05402a353aaec2b12cb2d9517ada81

Not changed:
- project/BuildGates.scala, project/Ledger.scala, project/plugins.sbt, project/build.properties and .scalafmt.conf match the pre-repair hashes.
- All modules/** and tests/** files in the pre-repair manifest also match it.
- project/versions.properties differs from the archive (now 9ed2777056ba8ec8afb6fce443f014952a4ed939258b516848af7bdfcc9d7daf). That is dependency-updater's digest edit from 23:24, before my work. I did not touch it.

Logs are under /home/namkhanh/ScholarChain/project/target/repair-01/logs/, abbreviated LOGS/ below. `z-*` probes ran on the final source. z-f1, z-f2, z-real, z-f9, z-docker and z-pkg have build.sbt and ScalaBoundary.scala hashes equal to the final files (z-pkg differs only by its mirror mutation in .scalafmt.conf). z-mut is the final source plus the one mutation below. Earlier `f*-post` and `f2-final` logs are superseded working runs. project/target is ignored, so archive these before any meta-build clean.

## F1: REPRODUCED and FIXED

**Reproduction.** Pre-repair copy, LOGS/f1-pre.log. All four mutations below ended with `checkScalaBoundary: 9 projects, 27 classpaths, clean`, and `export` showed each synthetic jar on the classpath:
- `foo_3.3.9` on sparkAnalytics
- `foo_2.12_1.0` on hadoop
- `foo_sjs1_3` on hadoop
- `plain-wrapper` on sparkAnalytics, which pulls `foo_3.3.9` transitively

The control `foo_3` was rejected.

**Fix.** `crossProblem` classifies `module.name` from the classpath `moduleID` attribute, never jar file names. The order is sbt plugin, platform, full cross, binary. All patterns are end-anchored. An entry with no module still fails closed. A full-cross artifact passes only on the project's own exact Scala version. The Scala 2.13 stdlib rule and `scala3-library_3` rule are unchanged, and only Compile, Runtime and Test full classpaths are read.

**Proof.** LOGS/z-f1.log and LOGS/z-f1-summary.txt: 49 cases, 0 mismatches, each a direct `checkScalaBoundary`.
- Accepted on sparkAnalytics: `foo_2.12`, `foo_2.12.18`, `foo_3d`, `bar-v3`, `netty-tcnative`, `hive_3x`, `lib_3_core`, `foo_3.1`, `foo_3_2.12`.
- Accepted on hadoop: `foo_3`, `foo_3.3.9`, `foo_3d`, `bar-v3`, `netty-tcnative`, `hive_3x`, `lib_3_core`, `foo_3.1`, `x_3`.
- Rejected on sparkAnalytics: `foo_3.3.9`, `foo_3.3.9-RC1`, `foo_2.13.18`, `foo_2.12.17`, `foo_3`, `foo_2.13`, `foo_2.11`, `foo_sjs1_2.12`, `foo_native0.5_2.12`, `foo_sjs1_3.3.9`, `foo_2.12_1.0`, `plain-wrapper` (transitive), `x_3`.
- Rejected on hadoop: `foo_2.12.18`, `foo_2.13.18`, `foo_3.3.8`, `foo_3.3.9-RC1`, `foo_2.12`, `foo_2.13`, `foo_sjs1_3`, `foo_native0.5_3`, `foo_sjs1_2.12`, `foo_2.12_1.0`, `foo_3_2.12`.
- Scope: `% Test` is reported on Test only, and `% Provided` on Compile and Test only.
- A `CrossVersion.constant("3.3.9")` dependency is rejected, and an unmanaged jar fails with `has no resolved module`.
- Meta-build: sbt-assembly_2.12_1.0, sbt-native-packager_2.12_1.0 and sbt-scalafmt_2.12_1.0 are on the meta-build classpath while the boundary stays clean.

Example messages:
- `sparkAnalytics / Compile: artifact org.synth:foo_3.3.9:1.0: full-cross suffix _3.3.9 on a _2.12 project`
- `sparkAnalytics / Compile: artifact org.synth:foo_2.12.17:1.0: full-cross suffix _2.12.17 does not match this project's Scala 2.12.18`
- `hadoop / Compile: artifact org.synth:foo_sjs1_3:1.0: non-JVM platform suffix _sjs1_3 on a JVM project`
- `hadoop / Compile: artifact org.synth:foo_2.12_1.0:1.0: sbt plugin suffix _2.12_1.0 on an application classpath`

**Nothing masked it.** In LOGS/z-mut-boundary.log (exit 1), scalafmtSbtCheck and checkVersionMirrors succeed first. Resolution also succeeded, and the error comes from `(checkScalaBoundary)`.

**Name-only limits.**
- A Java artifact literally named `x_3` is treated as Scala 3: rejected on Spark, accepted on Scala 3 projects. Metadata cannot tell the two apart, and there is no exemption list.
- Likewise `x_2.12.5` counts as Scala, and `x_3_1.0` counts as an sbt plugin (from the patterns, not run).
- `foo_sbt2_3` is not recognized as a plugin form and would pass as `_3` on a Scala 3 project (not run).

## F2: CONFIRMED and FIXED

The blanket discard is confirmed from the source. The fixture proves the new rules.

**New rules (build.sbt jobArtifact).**
- Discard only, each with a reason in the code: `MANIFEST.MF`, `INDEX.LIST` and signature files (`*.SF`, `*.DSA`, `*.RSA`, `*.EC`, `SIG-*`, any case, directly under META-INF), plus `module-info.class` at root and under `META-INF/versions/<n>/`.
- Services merge by distinct lines.
- Notice treatment: whole names `README`, `LICENSE`, `LICENCE`, `NOTICE`, `COPYING`, optionally `.txt`, `.md`, `.rst`, `.htm` or `.html`, are renamed per input jar, so every input's text stays in the jar.
- All other META-INF content uses deduplicate: single source kept, different bytes fail.
- Outside META-INF the plugin default applies, except that its `rename` becomes deduplicate.

**Two additions beyond the order, both needed for its aims.**
1. Plugin default renames: my first version kept them, and LOGS/f2-names.log showed conflicting `License.tasty`, `notice.json` and `Notice.scala` were silently renamed instead of failing. All six name cases now fail, naming both jars.
2. `Multi-Release: true` in the assembled manifest. Without it the JVM ignores retained `META-INF/versions/**`, because input manifests are discarded.

**Proof, on both jobs (LOGS/z-f2-inspection.txt).**
- Service lines merged.
- `libsynth.so`, `Log4j2Plugins.dat` and `META-INF/versions/17/.../Versioned.class` retained. Running that class prints `v17`.
- All signature files, `INDEX.LIST` and `module-info.class` gone.
- `META-INF/nested/keep.rsa` kept, because it is not a signature location.
- LICENSE and NOTICE kept per jar.
- `notice.json`, `License.tasty`, Maven metadata and `META-INF/DEPENDENCIES` kept at their own paths.

Conflicts fail with `Deduplicate found different file contents`, naming both jars, on both jobs for class, plugin data, native and multi-release paths (LOGS/z-f2-conflict.log). Stated rule for plugin data: conflicting plugin data fails. It is binary and cannot be merged by lines. The six name-capture cases also fail, naming both jars, on hadoop (LOGS/z-f2-names.log).

**Real inputs** (LOGS/z-real-merge.log, LOGS/gate-5-packageJobs.log).
- hadoop: `Rename` 2 (scala-library `LICENSE` and `NOTICE`), `Discard` 8.
- sparkAnalytics: `Discard` 6.
- Every discard is a `META-INF/MANIFEST.MF`. There are no `Deduplicate` lines, so real inputs have no duplicates.
- Fixture jars bypass packageJobs because the boundary correctly rejects unmanaged jars, so they ran through direct assembly.
- Active jars (LOGS/gate-6-jar-inspection.txt): 0 hadoop or Spark classes in either. The Spark jar has 0 `scala/` entries and 0 `.tasty`. Both carry `Multi-Release: true`.

## F3: FIXED, partly verified

`.gitignore` now covers `.env`, `.env.*` with `!.env.example`, `.envrc`, key material, `*.tfstate`, `*.tfstate.*`, `*.tfplan`, `*.tfvars`, `*.tfvars.json`, `.terraform/`, `.terraformrc`, `terraform.rc`, `crash.log` and `crash.*.log`. `*.auto.tfvars` is covered by `*.tfvars`. A comment says the rules are not a secret scanner. `secrets/` is deliberately not ignored, because a Terraform module directory could use that name.

**Observed** (LOGS/f3-check-ignore.log).
- Ignored: root and nested `terraform.tfvars`, `dev.tfvars.json`, `prod.auto.tfvars`, `prod.auto.tfvars.json`, `.terraform/` contents, `crash.log`, `crash.123.log`, `plan.tfplan`, `.terraformrc`, `terraform.rc`.
- Trackable: `.env.example` at root and under `infra/` (negation line), `*.tfvars.example`, `.terraform.lock.hcl`, `infra/terraform/main.tf`.
- `git ls-files -ci --exclude-standard` is empty, so the tracked set is unaffected. Untracked ignored paths are only the existing build-output entries.

**Denials, kept and not retried.** All three came from guard-dangerous with `Why: secret, credential, key, and .env material must never reach an agent` and `Who may do it: a human, outside the agent session; agents use Secrets Manager references and .env.example`.
1. `a shell command that references infra/terraform/.terraform/terraform.tfstate.lock.info`. The command was the logged command with `infra/terraform/.terraform/terraform.tfstate.lock.info` in the ignored list and `infra/terraform/modules/secrets/main.tf` in the trackable list.
2. `a shell command that references infra/terraform/modules/secrets/main.tf`. Same command with the first target removed. I then removed this target too and ran the logged command.
3. `a shell command that references .env`. Exact command: `cd /home/namkhanh/ScholarChain && git check-ignore -v --no-index .env .env.local infra/terraform/.env terraform.tfstate infra/terraform/terraform.tfstate infra/terraform/terraform.tfstate.backup infra/terraform/deploy.pem id_rsa`

## F9: REPRODUCED and FIXED, and the `modules/core` claim is true

- **Pre-repair** (LOGS/f9-pre.log): `.variants/core212/StrayVariant.scala` compiled to `stray/StrayVariant*.class` and entered the Spark jar. `modules/core/StrayCore.scala` compiled for `core`.
- **Fix:** `sourcesInBase := false` inside `coreRoots`, covering both variants.
- **Proof** (LOGS/z-f9.log, LOGS/z-f9-classes.txt): no `Stray*` class exists. `SharedProbe` plus the right `VersionProbe` compile in both variants and appear in the Spark jar. The earlier run (LOGS/f9-post.log) also showed `sourcesInBase` false for both, and a stray under `.variants/core212/src/main/scala` not compiled.
- **Out of scope, left unchanged:** the same exposure exists in other modules. `modules/hadoop/StrayHadoop.scala` compiled (LOGS/f9-other-modules.log). Moving the setting to `commonSettings` would be a one-line follow-up if ordered.

## packageJobs: FIXED

The alias is now `;checkJdk;checkVersionMirrors;checkScalaBoundary;hadoop/assembly;sparkAnalytics/assembly`.
- Boundary violation in z-mut: exit 1, 0 assembly jars, no `Built:` line (LOGS/z-mut-package.log, LOGS/z-mut-jars.txt).
- Mirror mismatch in z-pkg: exit 1, 0 jars (LOGS/z-pkg-mirror.log).
- The JDK failure path was not exercised, because every sbt run was fixed to Java 17.

## Docker digest

In z-docker, `services/Docker/stage` with `/bin/false` exited 0. Both `FROM` lines read `eclipse-temurin:17.0.20.1_1-jre@sha256:d5626b69d56330f64f1ebe514af0c7a73e6eb253fcb318f28bf399f31d02b88a` (LOGS/z-docker-from.txt, log LOGS/z-docker.log).

## FOR TEST-ENGINEER

**Repository.** Generator: /home/namkhanh/ScholarChain/project/target/repair-01/tools/synth_repo.py. Layout: `<repo>/org/synth/<artifact>/1.0/<artifact>-1.0.{jar,pom}`.
- Each POM has no dependencies, except `plain-wrapper`, which depends on `org.synth:foo_3.3.9:1.0`.
- Each jar holds one text entry. Checksum files are not needed.
- The artifact list is the `ARTIFACTS` list in that script. Rebuild it under tests/** with your own path.

**Mutation of a copy (reproduces z-mut).**
1. Add a root .sbt file with `ThisBuild / resolvers += "synth" at "file:///<absolute repo path>"`.
2. In build.sbt, right after `    Test / parallelExecution := false,`, insert `    libraryDependencies += "org.synth" % "foo_3.3.9" % "1.0",`.
3. Run `sbt -java-home <JDK 17> scalafmtSbtCheck checkVersionMirrors checkScalaBoundary`.

**Expected.** Exit 1, both pre-checks `[success]`, then `(checkScalaBoundary) Scala boundary check failed:` with three lines of the form `sparkAnalytics / Compile|Runtime|Test: artifact org.synth:foo_3.3.9:1.0: full-cross suffix _3.3.9 on a _2.12 project`. `packageJobs` on the same copy exits 1 with no assembly jar.

The other cases use the same mutation. Inputs: /home/namkhanh/ScholarChain/project/target/repair-01/inputs/f1-final.txt.

## Standard report fields

COMMANDS RUN: every sbt call used `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`, with logs and exit files in LOGS/. Multi-case probes fed commands through stdin to the sbt shell.

Active gate on final source (LOGS/gate.exit):
| Step | Exit | Log |
|---|---|---|
| `scalafmtSbt` | 0 | LOGS/gate-1-scalafmtSbt.log |
| `scalafmtSbtCheck` | 0 | LOGS/gate-2-scalafmtSbtCheck.log |
| `Test/compile` | 0 | LOGS/gate-3-test-compile.log |
| `checkVersionMirrors checkScalaBoundary` | 0, `9 projects, 27 classpaths, clean` | LOGS/gate-4-mirrors-boundary.log |
| `packageJobs` | 0 | LOGS/gate-5-packageJobs.log |

No `check`, `markTestRun` or `clean` ran. Hash of the three changed files was unchanged between formatting and the gate.

TEST RESULTS: no test suite run. Test/compile passed, and the orchestrator runs canonical `check`.
VALIDATION RESULTS: as listed above. Scope check: no `.jvmopts` or `.sbtopts`, and `.variants/core212` in the active checkout holds only `target`.

MODULE GRAPH: unchanged and matching CLAUDE.md. core and core212 have no dependencies; hadoop, entityResolution, storage -> core; sparkAnalytics -> core212; rag -> core, storage; services -> core, storage, rag; contractTests -> core, test only.
VERSION LEDGER: project/versions.properties, no edit in this order.
ENVIRONMENT INPUTS: unchanged. The `java` ledger key selects the JDK through `-java-home`, and the build reads no environment variables.

ASSUMPTIONS: `Multi-Release: true` belongs under "preserve multi-release", since retained entries do nothing without it. Treating `x_3` as Scala is the honest fail-closed choice.

RISKS:
- Scala 3 and 2.12 boundary: classification is by name only, with the limits under F1.
- Multi-Release: no real input has `META-INF/versions/**` today. When one does, the JVM will load versioned classes on EMR's Java release. No cluster behavior has been tested, and no Spark or Hadoop runtime test touches this.
- Assembly: a future dependency pair with differing `META-INF/DEPENDENCIES` or plugin data will fail the build on purpose and need a named rule.
- F12's other items are untouched: direct `markTestRun` still skips format and mirror checks, and `dockerLocal` is unchanged.

SCOPE DEPARTURES:
- Multi-case probes ran as `sbt -java-home ...` with commands on stdin, not as arguments, and the shell exits 0 regardless. Per-case outcomes come from log text. z-mut and z-pkg prove non-zero exit through arguments.
- The harness moved one long command to the background and wrote its stdout to /tmp/claude-1000/-home-namkhanh-ScholarChain/958677bc-f6fe-4821-8395-1f917faf1d32/tasks/bdutvi6gl.output. I did not choose that path. It holds a copy of that command's console output only.
- Active sbt runs rebuilt normal output under target/, modules/*/target, tests/contracts/target, project/target, project/project and .bsp, including both assembly jars.
- A PostToolUse formatter hook reformatted build.sbt after one Edit.
- The Bash formatter of `sbt` server sockets in ~/.sbt is normal sbt behavior.

No marker reference was made in any command or script I wrote.

MANUAL ACTION REQUIRED: a human, outside the agent session, should run the command in denial 3 (expected exit 0 with one line per path), and also `git check-ignore -v --no-index infra/terraform/.terraform/terraform.tfstate.lock.info infra/terraform/modules/secrets/main.tf` (expected: first ignored, second no output).
BLOCKED-ON OWNER: none for source. The verification above is a human action.
BLOCKED-ON EVIDENCE: the three denials under F3.
NEXT GATE: test-engineer reruns the negative cases, the orchestrator runs canonical `check`, then code-reviewer. The SubagentStop hook may block my first stop on a stale marker, in which case I do nothing for it and stop again.

KEY PATHS:
/home/namkhanh/ScholarChain/build.sbt
/home/namkhanh/ScholarChain/project/ScalaBoundary.scala
/home/namkhanh/ScholarChain/.gitignore
/home/namkhanh/ScholarChain/project/target/repair-01/logs/
/home/namkhanh/ScholarChain/project/target/repair-01/tools/
/home/namkhanh/ScholarChain/project/target/repair-01/inputs/
