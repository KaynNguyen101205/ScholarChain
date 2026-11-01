# Phase 2B evidence: build gaps, skeleton, packaging, failure behavior

Baseline `28e1c1976b260637ca7a85d4a3af5c2b19e07e69`, unchanged. Run on 2026-10-31
to 2026-11-01 UTC in local WSL. All checks are LIVE local runs unless labeled.
Nothing is committed.

**Status: Phase 2 is NOT complete.** `code-reviewer` returned REQUEST_CHANGES.
Under the human order, this record stops at the report, and no repair round ran.

## Contents

| Path | What it is |
|---|---|
| `00-human-work-order.txt` | Phase 2B order, recovered from the `build-engineer` transcript, where the human sent it |
| `00-human-proceed-order.txt` | Human order resuming the work through the orchestrator |
| `implementation-checksums.sha256` | 44 implementation files, recorded after the final `check` |
| `SHA256SUMS` | Every other evidence file here |
| `owner-reports/` | Work orders and unedited final reports. `build-engineer`'s Phase 2B order is `00-human-work-order.txt`; it had no separate order file. `code-reviewer-2B-REVIEW-01-report.md` is the verdict |
| `logs/build/` | `build-engineer`, `hadoop-engineer` (`h*`), `test-engineer` (`c*`) logs, and `iso/` negative cases |
| `logs/deps/` | Raw dependency lookups |
| `logs/verification/` | Orchestrator runs, jar inspection, packaging proof, staged Docker files, guard blocks |
| `superseded-sources/` | Pre-edit `AwsFreeContractSpec` and `WireContractSpec`. The first was untracked and is deleted from the tree |

Phase 2A evidence was not changed.

## Orchestrator verification

| Log | Command | Exit | Result |
|---|---|---|---|
| `build/06-active-check.log` | `check`, before the Hadoop test | 1 | Expected: `hadoop: required project ran zero tests` |
| `verification/01-check-after-hadoop-test.log` | `check` | 0 | 72 tests. Marker moved |
| `verification/02-final-test-compile.log` | `Test/compile` | 0 | Final source |
| `verification/03-final-check.log` | `check` | 0 | 38 tests. Marker moved |

Final counts: contractTests 18, core 6, core212 6, hadoop 3, sparkAnalytics 5,
entityResolution 0, rag 0, services 0, storage 0. Exit statuses were read from the
command output. The logs themselves show success lines only.

## Marker, active checkout

| Point | sha256 | mtime |
|---|---|---|
| Before first check | `093122b1c9fb...` | 21:39:32.915943413 |
| After log 01 | `108d5421e1df...` | 22:48:44.128880857 |
| After log 03 | `ac7967fd1d44...` | 22:54:07.577978728 |

Each refresh was written by sbt. No marker was created, touched, copied, or
restored by hand.

Stop hook: after the 22:48 marker, the hook named `build.sbt`. Its hash was
unchanged and its file mtime was 22:24, older than the marker. The repository root
directory mtime was 22:49:51, after placeholder owners created top-level
directories. This fits the hook's parent-directory comparison. The source had
changed, so this was not a false block on unchanged source, and no further
investigation was required. The hook did not block after the final `check`.

## Guard blocks

`logs/verification/06-guard-blocks.txt`, recovered from transcripts, lists all 8:
7 for `build-engineer`, 1 for `domain-engineer`. `build-engineer`'s report said five
and listed three. The other subagent transcripts have none.

The two "editing the test marker by hand" blocks were commands that only tested,
hashed, and stat'd the marker. `rm` lines elsewhere in the same text matched. They
are false positives. The orchestrator hit the same rule once, with a read in a
compound command, and reran with stand-alone reads.

## Packaging

- `logs/verification/04-jar-inspection.txt`: orchestrator listing of the active jars.
- `logs/verification/05-packaging-proof.txt`: class versions from the isolated-copy
  jars. Hadoop major 61 with `.tasty`, Spark major 52 with no `.tasty`.
- Active jars contain no `scholarchain/` classes, because no main source exists. The
  variant proof rests on the `JarProbe` stand-in.
- `logs/verification/staged-docker/`: staged Dockerfile and application.ini from the
  isolated copy, with Docker execution replaced. No image was built.

The merge-input hashing is reported by `build-engineer` and not archived as a
separate artifact.

## Corrections to Phase 2A evidence

Phase 2A files stay unchanged. These notes supersede them, per review:

- "0 boundary violations" came from a classifier that prints a count and never
  fails. `checkScalaBoundary` replaces it as the gate.
- 52 and 69 tests, and `hadoop` outside the required set, are superseded by 18, 38,
  and `hadoop` required.
- "No job jar was built" and "marker failure cases remain a separate gate" are
  superseded by this record.
- `hadoop` compiled but could not load `Configuration` in Phase 2A.
- "Neither worked around it" holds for `rm -rf`, but `build-engineer`'s Bash writes
  to the session scratchpad were undisclosed in Phase 2A.
- The uPickle exception pin described in the 2A contract report was removed.
