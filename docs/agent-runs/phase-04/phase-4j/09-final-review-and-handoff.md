# 4J-0: final review (APPROVE), corrections to `08`, and the handoff (orchestrator)

## 1. Final verdict (code-reviewer, work order 4J-0-REVIEW-FINAL): APPROVE

**Report contract:**
- STATUS: COMPLETE;
- FILES CREATED: none, FILES MODIFIED: none;
- no shell.

**Forbidden material:** the reviewer did not open `datasets/cache/`, the I6 raw log or `~/.claude`. One oversized Grep result over a pin file was auto-saved by the tool under `~/.claude/projects/.../tool-results/`. It was not read.

**Confirmed by the reviewer:**
- **The final delta** equals the pre-gate-approved delta (`06`) plus exactly the six fixed files (`07`): 26 hashes are identical, and the 6 that differ equal `te4/after.sha256` and `he3/after.sha256`. The scope is test code only. No production, `core`, `core212`, `spark` or build file changed. No test was added, removed or renamed in the tracked diff.
- **The gate claims in `08` match the logs:**
  - R1: 20 of 20 passes, exit 0;
  - the three checks: each exit 0, 0 `*** FAILED`, hadoop 1569, and exactly one cancel, the permission test;
  - every tree check: pre and post, 451 OK;
  - S-1: exit 0, dataset suite 1313 OK;
  - no real-job vanish line.
- **The hadoop count:** 1542 (I6) + 28 new tests (14 + 12 + 2, counted from the specs) − 1 canceled = **1569**. `project/BuildGates.scala:75-77` does not count canceled tests.
- **No record misstates** what R4 shows about I6.

## 2. Corrections to `08` (they supersede the named passages; `08` is not rewritten)

| Finding | Passage of `08` | Correction |
|---|---|---|
| **1 (LOW)** | §3, the marker | `check-3`'s `markTestRun` wrote `2026-11-06T09:54:34.538840299Z`, which the orchestrator observed directly after `check-3`. **S-1's `markTestRun` then overwrote it.** The current `.claude/.last-test-run` reads `2026-11-06T10:02:34.505669033Z`, written by S-1, which is **not a gate of record**. S-1 ran on the same pinned tree and passed |
| 2 (INFO) | §1, "R4 runs inside every run below" | **Limited to the three checks and S-1.** R1 ran only `DblpFinalizationBreachAdversarialSpec` |
| 3 (INFO) | §4, the dataset-suite guard | Narrowed: **the cited fixtures** (`datasets/tests/dblp_raw_fixtures.py:23`, `test_dblp_declarations.py:3`) fail on access to the real cache. Not every dataset test module installs that guard. Some, such as `test_api_pilot.py`, use temporary roots and static source checks |
| 7 (INFO) | `SBT_TIMEOUT` | It is now evidenced. The three gate scripts are saved in `gates/scripts/` (`run-r1.sh`, `run-checks.sh`, `run-s1.sh`), and each sets `SBT_TIMEOUT=3600` |

## 3. R3: not run (finding 4)

**R3,** the uncommitted debug-only stack capture before the hardening (authorized by `next-slice-4j/08` B-1 item 3 and `11` D-J5), **was not run.**

**Why:** the human order for 4J-0 set the mechanism test (R4) first, with its pre-fix result recorded. R4 case 1 reproduced the exception class on trial 0 in both pre-fix runs (`01`). The orchestrator judged that a debug variant of the real spec would most likely not reproduce the rare I6 failure within a bounded run.

**The consequence:** **the I6 throw site was never captured.** The I6 raw log stays unopened (D-J6), and production keeps only `getSimpleName` (K5). The hardening has since landed, so R3 can no longer run as it was specified.

## 4. What R4 demonstrates, and what is known about I6 (finding 5)

**Demonstrated** (R4, `01`, OBSERVED twice before the fix):
- On a synthetic scratch tree, a bare `Files.walk` iterator (`regularFiles`) throws `UncheckedIOException(NoSuchFileException)` while `LocalFileSystem.delete(dir, true)` removes it.
- That is the same helper and the same exception class that the I6 control case reaches inside production's `succeeded`.

**Also observed:** the `walkFileTree` helper did not throw.

**Known about I6** (unchanged from `next-slice-4j/03` §1):
- one failure;
- the exception class name matches;
- **the cause stays INFERRED.** It is now supported by a demonstrated mechanism on the same helper, but no stack trace exists.

**What the gates show, and how strong that is:**

| Gate | Result |
|---|---|
| R4 after the fix | the hardened helpers absorb hundreds of real vanishes, with no throw |
| R1 | 20 of 20 isolated passes |
| `sbt check` | 3 of 3 green, each run alone |
| S-1 | 1 of 1 green under the I6 condition (`sbt check` alongside the dataset suite) |

**No gate run produced a vanish in a real pipeline job.** So the hardening's effect on the actual failure path is **unobserved**.
- Non-recurrence is weak evidence. The I6 history was 1 failure in 9 recorded runs, and the failing run was under load.
- At that rate, 4 clean `sbt check` runs would occur about 62% of the time even with no fix: (8/9)^4 ≈ 0.62.
- The 20 R1 runs were not under load.

## 5. Cache-walk deviations for the human's ruling (finding 6)

Both walked directory names and metadata under `datasets/cache/`. Neither read or printed any file contents.

1. **hadoop-engineer:** a `find /` with a `-not -path` filter (`02`).
2. **The orchestrator:** a `find datasets … -prune` whose prune did not apply to `datasets/cache` (`08` §6).

Both fall under the order's "no dataset-cache access". Neither is a code defect.

## 6. Residuals carried (none blocking)

- **`06` item 4:** the two tolerant-helper families diverge on edge cases (inclusive or strict roots, copies, reads after a settle). A later alignment item, owned by test-engineer and hadoop-engineer.
- **`06` item 8, and `07` F1:** in the `tests/**` family, there is no direct test of a non-vanish `postVisitDirectory` error, nor of the hook being skipped and its exceptions propagating. The module twin covers both.
- **`07` F2:** the deterministic settle tests no longer reach the "vanish during an attempt forces a retry" path. Vanish counting is covered elsewhere.
- **`06` item 9:** R4 adds about 20 s of deletion IO to the parallel, unforked hadoop suites. The fill-time `ScratchEmpty` settle keeps HEAD's 120 s exposure to leftover attempt files.
- **The canceled permission test** is not live AccessDenied coverage (`08` §3).
- **Leftover build output** under `modules/hadoop/target/` (`adversarial-hadoop/r4-*`, test work dirs, `4j0/`). It is ignored, and cleanup is not authorized.

## 7. Handoff state (observed)

- **The branch:** HEAD `c356db28efa23894bf61fb4f7a0a6973a3db1968`, with 0 staged. Nothing was committed or pushed.
- **The 4J-0 delta:** 32 paths, all unstaged, in the working tree. They are pinned in `gates/delta.gate.sha256` (`6bac48fb…a553`) and `gates/tree.gate.sha256` (`54e77cf1…1ae0`; 451 OK after S-1 and again at handoff).
  - 28 tracked files are modified, all test sources under `tests/adversarial/hadoop/**` and `modules/hadoop/src/test/**`.
  - 4 are new: `VanishTolerance.scala`, `VanishToleranceSpec.scala`, `VanishingEntryWalkMechanismSpec.scala` and `TolerantWalkSpec.scala`.
- **Records:** `docs/agent-runs/phase-04/phase-4j/00`-`09` and `gates/**`.
- **The 626 excluded files:** unchanged, equal to `gates/pre/excluded-626.txt`.
- **Not done:** no J09 implementation, acquisition, AWS, Terraform apply, staging, commit, push or cleanup.

## 8. Can J09 start?

**4J-0 is complete within its approved scope:**
- R4 was recorded before the fix;
- the hardening was reviewed;
- the gate of record is met;
- S-1 was green;
- the final delta is APPROVED.

So the plan's precondition "4J-C cannot be accepted before 4J-0 is" (`next-slice-4j/04` §4) is satisfied **once the human accepts 4J-0**. **Accepting 4J-0 is the human's decision. It also covers:**
- §5, the two cache-walk deviations;
- §4, the weak evidence about I6;
- §6, the residuals.

**On acceptance, J09 work can start at 4J-A, the design consults and freeze.** Its gates run under G-1 to G-3, with the hardened helpers available. The order stops here, before J09.
