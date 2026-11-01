# Phase 2A evidence: local build foundation and Scala boundary

Baseline `28e1c1976b260637ca7a85d4a3af5c2b19e07e69`. Run on 2026-10-31 in local
WSL. All checks are LIVE local runs unless labeled. Nothing is committed.

This is not Phase 2 completion. No code review has run, and the human gate has
not started.

## Contents

| Path | What it is |
|---|---|
| `00-human-work-order.txt` | The exact human work order |
| `01-preflight.txt` | Baseline, JDK, and candidate publication checks |
| `owner-reports/*-work-order.txt` | Exact order sent to each owner |
| `owner-reports/*-report.md` | Each owner's final report, unedited |
| `logs/build/` | `build-engineer` logs, including throwaway probes and failures |
| `logs/fixtures/` | Fixture owners' logs, including failures and fail proofs |
| `logs/verification/` | Orchestrator's Step 5 runs. `00-statuses.txt` has every exit status |
| `classpath-analysis.py`, `.txt` | Classifier and result for 27 application classpaths and the meta-build |
| `SHA256SUMS` | Checksums of every file here except itself |

Existing `docs/agent-runs/phase-02/` evidence was not changed, and its
`SHA256SUMS` still verifies.

## Environment

- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`: OpenJDK 17.0.20.1. The
  default `java` stays 21.0.12.1. One deliberate exception used it: the guard
  proof `sbt checkJdk`, exit 1.
- sbt 1.13.1, booted by the 2.0.12 runner on PATH.
- Meta-build Scala 2.12.21. Application Scala 3.3.9 and 2.12.18.

## Orchestrator verification (`logs/verification/`)

| Log | Command | Exit | Result |
|---|---|---|---|
| 01 | `Test/compile` | 0 | All projects |
| 02 | `core/test` | 0 | 6 of 6 |
| 03 | `core212/test` | 0 | 6 of 6 |
| 04 | `sparkAnalytics/test` | 0 | 5 of 5 |
| 05 | `contractTests/test` | 0 | 52 of 52 |
| 06 | `export` of 27 classpaths | 0 | See the classpath section |
| 07 | `show` versions and wiring | 0 | Each project has one Scala version |
| 08 | Meta-build export | 0 | Inspected separately |
| 09 | `check` | 0 | Marker created at 21:39:20.0197 |
| 10 | `markTestRun` directly | 0 | Tests rerun. Marker moved to 21:39:32.9159 |
| 11 | `check` on a pristine export | 0 | No `target`, `.variants`, or marker before the run |

Total: 69 tests, 0 failed. `check` log lines give the same counts per project.
`markTestRun` uses `executeTests`, which prints no ScalaTest summary, so its own
`markTestRun: <project> ran N tests` lines are the counts in logs 09 to 11.
The five other modules ran 0 tests. They are not in the required set yet.

Log 11 ran in the session scratchpad, on tracked and untracked non-ignored files
minus `docs/agent-runs/`. Its marker was written in that copy, not in this
repository.

## Marker behavior

| Case | Where | Observed |
|---|---|---|
| Real repo, no tests: `check`, direct `markTestRun` | Real, build logs 61, 62 | Exit 1, names the 4 required projects, marker absent |
| All pass: `check` | Real, log 09 | Created, last step |
| All pass: direct `markTestRun` | Real, log 10 | Tests rerun, mtime moved |
| Failing test, aborted suite, ignored-only project | Throwaway probe, build logs 21 to 23 | Exit 1, mtime unchanged |
| Misformatted source | Throwaway probe, build log 36 | `check` stopped, `markTestRun` never ran |

Marker failure cases on the real repo remain a separate gate.

## Classpath result

`classpath-analysis.txt` reports 27 of 27 exported and 0 boundary violations.

- Spark branch (`core212`, `sparkAnalytics`), all configs: 0 `_3` or `scala3`
  jars, 0 `_2.13` jars, `scala-library-2.12.18`, and `core212` classes only.
- Scala 3 projects, all configs: 0 `_2.12` jars, no `.variants/core212` entry,
  `scala3-library_3-3.3.9` plus `scala-library-2.13.18`, which is the normal
  Scala 3 runtime.
- `sparkAnalytics` Runtime: no Spark or Hadoop jar, so Provided holds. Compile
  and Test have them.
- Meta-build: 54 `_2.12` jars. These are sbt and its plugins, expected, and not
  application artifacts.
- No AWS-named jar in any config.

The check is not vacuous: the same pattern finds `_2.12` jars on the Spark branch
and `_3` jars on Scala 3 projects.

## Upstream versus AWS-patched runtime

Everything here ran upstream Apache Spark 3.5.8 from Maven Central, in local mode
on `local[2]`, on Hadoop client 3.3.4 pulled in by Spark, and upstream Hadoop
client API 3.4.2 for the `hadoop` module compile.

EMR ships AWS-patched builds of Spark and Hadoop, with its own Scala and Java
runtime choices and its own classpath. This evidence does not prove that the job
jars run there. The Spark and Hadoop versions of the EMR target are not verified,
no job jar was built, tasks ran in one JVM, and no bytes crossed a process
boundary. Before an EMR gate, compare the ledger with the release's published
component versions and run a bounded sample.

## Failures and repairs

- `build-engineer`: merge-strategy type error, fixed (build log 01).
- `build-engineer`: `**/project/*.scala` claimed Scala packages named `project`,
  so `.scalafmt.conf` uses a regex (build logs 14 to 16).
- `build-engineer`: `-release 17` and `-target:17` leave Scala 2.12 classes at
  major 52, so no target flag is set on 2.12.
- `build-engineer`: runner from a directory without a build stalled, exit 124,
  log kept and not retried (build log 51). The launcher jar worked (log 53).
- `build-engineer`: log 60 shows `Total time: 2558 s` for a no-op compile, and
  the clock jumped. Cause unverified. It may be a suspended WSL VM.
- `domain-engineer`: missing case-object codec, and Java deserialization needed a
  loader-aware stream in sbt's in-process test run (logs 71 to 74).
- `test-engineer`: guessed the wrong rejection exception, then pinned the observed
  one (logs 95 to 96).
- Guard: blocked `rm -rf` from `build-engineer` and `domain-engineer`. Neither
  worked around it. `target/phase-2a-probe` and `target/phase-2a-boot` remain,
  ignored.
- Stop hook: blocked the main session on the absent marker while fixtures were
  pending, as expected. No marker was created by hand.

## Open items

See the report returned to the human. Key points: packaging is unexecuted,
`hadoop-client-runtime` needs a decision, and five modules have no tracked file.
