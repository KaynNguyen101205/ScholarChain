# Phase 2B Repair 01 evidence

Baseline HEAD `28e1c1976b260637ca7a85d4a3af5c2b19e07e69`, unchanged. Run on
2026-10-31 to 2026-11-01 local time in WSL. All checks are LIVE local runs unless
labeled. Nothing is committed. Earlier Phase 2 evidence was not changed.

## Contents

| Path | What it is |
|---|---|
| `00-human-work-order.txt` | The exact human order |
| `pre-repair-source/`, `pre-repair-source.sha256` | Implementation source before repairs |
| `repair.diff` | Changed files and new harness files against that source |
| `implementation-checksums.sha256` | 46 final implementation files |
| `owner-reports/` | R01 work orders and unedited reports. The verdict is added after review |
| `logs/build/`, `logs/build-tools/` | `build-engineer` probes, gate logs, inputs, and synthetic tooling |
| `logs/negative-cases/` | `results.tsv`, per-case logs, and the bound manifest |
| `logs/formatter/`, `logs/formatter-install.txt` | Hook fixtures and install record |
| `logs/verification/` | Final compile, check, package, and jar inspection |
| `logs/guard-denials.txt`, `logs/scratchpad-write-census.txt` | Denials and write census |
| `process-corrections.md`, `runtime-target.md` | Process record and emr-7.14.0 record |
| `process/scratchpad-artifacts/` | Small files that previously existed only in the scratchpad |

The dependency review and raw data are at `reports/dependencies/phase-2b-repair-01-review.md`
and `reports/dependencies/repair-01-raw/`.

## Final verification

| Log | Command | Exit | Result |
|---|---|---|---|
| `verification/01-test-compile.log` | `Test/compile` | 0 | |
| `verification/02-check.log` | `check` | 0 | 37 tests. `checkScalaBoundary`: 9 projects, 27 classpaths, clean |
| `verification/03-packagejobs.log` | `packageJobs` | 0 | Boundary preflight printed before assembly |

Counts: contractTests 17, core 6, core212 6, hadoop 3, sparkAnalytics 5, other
modules 0. Exit statuses are from `verification/00-statuses.txt`.

Marker: before `check`, sha256 `ac7967fd1d44...`, mtime 2026-10-31 22:54:07.577978728.
After `check`, sha256 `baf3fdb67f0a...`, mtime 2026-11-01 00:17:06.201496465. Written
by sbt. No marker was created, touched, or refreshed by hand. The observed reads are
transcribed in `logs/verification/09-marker-reads.txt`.

The manifest in `logs/negative-cases/` has sha256 `bceb5f00b3af...`, 44 files. The
active checkout still matched it after the final run:
`logs/verification/07-manifest-recheck.txt`. It excludes
`tests/adversarial/build-gates/` by design.

`logs/verification/06-final-jar-advisory-prefix-scan.txt` re-reads the dependency
review's jar observation on the final jars, whose hashes differ from those it read.
All 12 advisory-related prefixes have 0 entries in both jars, with 0 nested jars and
0 native libraries. `logs/verification/08-dependency-report-hashes.txt` records the
hash of the original pin review as of now. No earlier hash exists, so its byte
identity with the 2B version is shown by mtime only.

## Jar inspection (`verification/04-jar-inspection.txt`)

| Check | hadoop-assembly | sparkAnalytics-assembly |
|---|---|---|
| Entries | 4202 | 491 |
| Hadoop, Spark, ScalaTest classes | 0 | 0 |
| `scholarchain/` classes | 0, no main source yet | 0, no main source yet |
| Scala standard library, Scala 3 runtime | Present | Absent |
| `.tasty` | 224 | 0 |
| Signature files | 0 | 0 |
| `Multi-Release: true` in manifest | Yes | Yes |

The first scan's fixture pattern hit 18 and 12 entries. All are library code under
`upickle/core/compat` and `scala/compat`, with no project-owned entry:
`verification/05-fixture-pattern-hits.txt`.

No real input carries service descriptors, native libraries, or multi-release
entries, so those rules are proved only by the synthetic fixture in `logs/build/`
(`z-f2-*`). The variant proof for shared core remains a stand-in class.

## Known open evidence

- F3: paths that name secret files were refused by the guard. The ignore rules for
  them are unobserved and left to the human.
- Live syntax-error warning from the formatter hook was not visible to the writing
  agent. The warning and exit 0 were observed in a direct replay of the unmodified
  hook.
