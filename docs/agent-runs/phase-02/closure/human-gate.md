# Phase 2 human gate

**Decision: the human ratified the Phase 2 implementation, and the gate is closed.**
Recorded by the orchestrator from `00-human-ratification-order.txt`, on 2026-11-01.

This closes Phase 2 only. Phase 3 has not begun. Nothing is committed, so no accepted
commit hash exists yet.

## Ratified state

| Item | Value | Orchestrator check |
|---|---|---|
| Base HEAD | `28e1c1976b260637ca7a85d4a3af5c2b19e07e69` | Matches |
| Final review ZIP SHA-256 | `40e5638b0006f10cecce8a5d6adeaea6b74b74f07f6f780f93589033ed79ae48` | See closure summary |
| Implementation manifest | `docs/agent-runs/phase-02/phase-2b/repair-02/implementation-checksums.sha256` | 46 of 46 files verify, exit 0. Manifest SHA-256 `5c853c9e42d3f4a5...` |

The implementation is uncommitted in the working tree. Tracked files have no diff from
HEAD.

## Review conditions

`code-reviewer` returned APPROVE, conditional on three checks in the human's own
terminal (`phase-2b/repair-02/owner-reports/code-reviewer-R02-REVIEW-report.md`). The
human reports all three satisfied. That report is unchanged and still reads as
conditional. This record is what states the conditions were met.

| Condition | Result | Evidence |
|---|---|---|
| `.gitignore` SHA-256 is `858d60ac413f...` | Met | Human-reported |
| Matrix ends `RESULT pass=51 fail=0` | Met | `matrix-stdout.txt` |
| All 34 ignored rows name the repository `.gitignore` | Met | Human-reported 34/34 and shell assertion; the rule column is in `matrix-stdout.txt` |

**N1 is closed.** See `human-terminal-observations.md` for which observations are
captured and which are human-reported.

## Reused Repair 01 build results

These ran in Repair 01 and were not rerun, by human order.

| Command | Exit | Result |
|---|---|---|
| `Test/compile` | 0 | |
| `check` | 0 | core 6, core212 6, hadoop 3, sparkAnalytics 5, contractTests 17, others 0. 37 tests, 0 failed |
| `packageJobs` | 0 | Boundary preflight ran first |
| Isolated harness | n/a | 16 of 16 cases, bound to a 44-file manifest |

Evidence: `phase-2b/repair-01/logs/verification/` and `logs/negative-cases/`.

Only `.gitignore` changed afterward: 45 of 46 files are unchanged from
`phase-2b/repair-01/implementation-checksums.sha256`. `.gitignore` is not a build input,
but `check` has not run against the final `.gitignore`, and the harness manifest bound
the earlier one.

## Accepted limitations and standing deferrals

| Item | Status |
|---|---|
| N6 marker hashes | **Accepted as a documented evidence limitation.** `phase-2b/repair-01/logs/verification/09-marker-reads.txt` is a transcription of stand-alone reads. It is not a raw capture, and no missing evidence was reconstructed |
| N3, N4, N5 | Deferred. Review found no supported-path regression |
| Dependency advisories | Recorded in `reports/dependencies/phase-2b-repair-01-review.md`, including 2 Critical and 32 High transitive findings. No reachability finding is claimed, and no override was applied |
| Container image | Pinned by linux/amd64 digest. Not scanned |
| `sparkAnalytics` Hadoop client | Kept as Spark-provided upstream 3.3.4, while `emr-7.14.0` publishes 3.4.2-amzn-2 |
| EMR runtime jar inventory | Required before any future EMR pipeline execution. Authorizes nothing now |
| `emr-7.14.0` | Intended compatibility target only. Not tested |
| Formatter warning visibility | The hook's syntax-error warning was not visible to the writing agent live. Hook unchanged. `sbt check` enforces formatting |
| `.gitignore` coverage | Accidental-commit protection only. Name-based and case-sensitive, not a secret scanner |
| Scala boundary check | Name-based. Limits are recorded in `project/ScalaBoundary.scala` and the R01 review |
| F5, outside-project writes | Restriction kept. Scratchpad and root `target/**` ownership stay unresolved |
| F8, `docs/incidents/` placeholder | Deferred |
| F12 remainder | Direct `markTestRun` and direct assembly remain known limits |
| Reviewed ZIP from the earlier external review (`66847549...`) | Never located, so unverified against these files |

## Known hook behavior

The Stop hook reports a stale marker naming `build.sbt`. This is a false block on
unchanged source, caused by the root directory mtime after the `.gitignore` edit
(`phase-2b/repair-02/stale-marker-block.md`). The marker predates `.gitignore`, and it
was not refreshed.

## Scope of this record

Evidence recording only. No implementation, constitutional file, hook, or test marker
was changed. No sbt, matrix, packaging, Docker, AWS, Terraform, installation, or MCP
action ran. No commit or push occurred.
