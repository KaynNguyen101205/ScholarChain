# Phase 4B2 review handoff report

Read-only. No sbt, test, local job or mutation was run for this handoff. Nothing was repaired, cleaned, staged or committed. **No human acceptance of 4B2 exists.** E = `docs/agent-runs/phase-04/phase-4b2/`.

Labels used below:
- **[OBS]** retained raw observation: a log, snapshot or file in the evidence.
- **[CODE]** conclusion derived from reading source, with file and line.
- **[CLAIM]** an owner's statement with no retained raw output.
- **[ORCH]** checked by the orchestrator for this handoff.

## 1. State

| Item | Value |
|---|---|
| Branch, HEAD | `main`, `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` |
| Staged | 0 |
| Unstaged | 2, both accepted 4B1 changes: `build.sbt`, `modules/core/src/test/resources/domain/README.md` |
| Untracked | 482 at the time of check. 412 are evidence under `docs/agent-runs/`. 70 are outside it: 17 accepted 4B1 implementation files, 52 4B2 implementation files, and the stray `.pyc` |
| Drift | **None [ORCH].** `sha256sum -c gates/t2/t2-check.post.sha256` gives 190 of 190 OK, and a fresh snapshot of the live tree equals that file |

**The 190-path snapshot** (`tools/gate-hash.sh`, function `path_set`) covers:
- every changed or untracked file Git reports;
- every tracked file under `modules/core`, `modules/hadoop`, `tests/contracts`, `tests/adversarial`;
- `build.sbt`, `.scalafmt.conf`, `project/*.properties`, `project/*.sbt`, `project/*.scala`;
- the two tracked input samples.

Counts: 83 `modules/core`, 43 `modules/hadoop`, 25 `tests/adversarial`, 29 `tests/contracts`, 6 `project`, 2 samples, `build.sbt`, `.scalafmt.conf`.

It **excludes**:
- `docs/agent-runs/phase-04/**`;
- every `target/` path;
- `__pycache__` and `.pyc`;
- `.variants/**`;
- every other module (entity-resolution, spark, storage, rag, services);
- `CLAUDE.md`, `docs/agents.md`, `.claude/**`, hooks, the marker;
- `datasets/` other than the two samples;
- anything outside the repository.

It records content hashes, not modes or times.

**4B2 implementation path set:** 54 paths, in `E/raw/final-4b2-delta-paths.txt`, with hashes in `E/raw/final-4b2-delta.sha256`. They are the paths whose hash differs between `E/gates/baseline.pre.sha256` (taken before any 4B2 edit) and `E/gates/t2/t2-check.post.sha256`, plus new paths:
- `modules/hadoop/JOBS.md`;
- 37 files under `modules/hadoop/src` (16 main, 20 test, 1 test resource);
- 16 under `tests/adversarial/hadoop`: 14 new and 2 modified 4B1 files.

No path was removed.

## 2. The two files changed from the accepted 4B1 inventory

Base versions come from the 4B1 handoff archive (SHA-256 `b61cc223...42a7`, rechecked [ORCH]). Their extracted hashes equal inventory `08` exactly. They are copied to `handoff/base-4b1/*.scala.4b1.txt`, with unified diffs in `handoff/base-4b1/*.diff.txt`.

| Path | 4B1 hash (`08`) | 4B2 hash | Change | Writer | Authorization |
|---|---|---|---|---|---|
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | `28d91fb5c61fe9814c5a62ae563b1814a4660e10e2ebbb20bef70665cc42a285` | `25e721f0b1e83e13460ddb8372ac5a9d6a608a2aa0b86a9d3fa3d2ba9db35a7d` | 14 entries added to its exact source list, one per new adversarial file; one trailing comma. Nothing removed | test-engineer, owner of `tests/**` | `E/07-test-engineer-work-order.txt` lines 13-14: "HadoopTestWiringSpec lists the files in its own source tree, so update that list for every file you add" |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeScratchContainmentSpec.scala` | `16d882b576882675ef6255961d431a08b815c32f1adddf3e6c24382ac75bc94a` | `0b89ef79eb13b96843ee693af43bfeaed33a073e70cf8cd1a3544f9430cdf7ec` | Header comment lines 13-14 only: the stale claim that every check reads a real job is corrected. No code change | test-engineer | `E/07` line 14: fix L1, recorded in `../phase-4b1/21-code-reviewer-report-03-approve.md` |

**When the changes happened [OBS].** Both hashes already differ in `gates/t1/t1-check.pre.sha256`, so they changed during work order 07, before its gate. They are identical in `t1-check.post`, `r1-check.post` and `t2-check.post` and in the live tree, so nothing changed them afterwards.

## 3. Evidence index

**Orders and design:**
- `00-work-order.txt`: the issued order, R1 to R4 and amendments 1 to 8.
- `01-frozen-design.md` and `04-design-addendum-1.md`.
- Work orders `02`, `05`, `07`, `09`, `11`, `13`, `15`, `17`.

**Owner reports:**
- `03`, `06`, `10`, `14` from hadoop-engineer.
- `08`, `16` from test-engineer.
- Each is stored as delivered, with the orchestrator's verification appended.

**Reviews:**
- `12`: REQUEST_CHANGES, F1 to F4.
- `18`: APPROVE, F1 to F4 closed, F5 open as Low and non-blocking. Dispositions are in `12` and `18`.
- F5 is recorded in `19` section 8 and decision A4. It is **not repaired.**

**Acceptance package:** `19`.

**Gates [OBS], each with pre and post snapshots and a diff file:**

| Gate | Snapshot diff | Exit | Notes |
|---|---|---|---|
| baseline | pre only | n/a | Taken before any 4B2 edit |
| h1 | identical | **MISSING**: no exit file; log ends `[success]` | hadoop 319 |
| h2 | identical | **MISSING**: no exit file; log ends `[success]` | hadoop 426 |
| t1 | identical | **MISSING**: no exit file. The log shows `hadoop 510 Failed` and "marker not written"; the owner reported exit 1 [CLAIM] | Intended failure |
| r1 | identical | **MISSING**: no exit file; log ends `[success]` | hadoop 530 |
| r2 | identical | `exit=1` [OBS] | One stale test, routed to its owner |
| t2 | identical | `exit=0` [OBS] | **Final integrated check.** contractTests 541, core 1052, core212 1052, hadoop 542, sparkAnalytics 5 |
| final-runs | identical | per-run exits in logs | First cited runs, on the r1 tree. Superseded |
| final-runs-2 | identical | `raw/final-runs-2/exits.txt`: real 0, fixture 0 [OBS] | Cited runs on the final tree |

**Cited final local runs (`raw/final-runs-2/`, `gates/final-runs-2/`):**
- The command form is in `10` and `16` (orchestrator verification).
- The classpath file and the export log are retained.
- `real.out.txt`, `fixture.out.txt` hold every counter as printed. `*.err.txt` are empty.
- The run directories hold `run-manifest.json`, `run-outcome.json`, `run-completion.json`, each job's `job-completion.json`, and every part file. Part files are small: 91,259 bytes for real and 35,093 for fixture, in total. They are synthetic or the already-tracked real sample's derived records, and they are included.
- **Output digests [ORCH]:** every file listed in every `job-completion.json` matches its listed size and SHA-256: real 18 of 18, fixture 16 of 16. Each evidence copy is byte-identical to the original in `modules/hadoop/target/final-runs-2/`.
- **Expected results:** `01` section 13 records them. The orchestrator computed them with an inline Python read before implementation. **The script was not retained [MISSING]**; only its numbers are in `01`.

**Bound and behavior evidence [OBS],** from `raw/t2/t2-check.out.txt`, which has 98 `ADVERSARIAL-MEASURE` lines, and `raw/t1/logs/adversarial-all-01.txt`, which has 93:

| Behavior | Measure lines in t2 |
|---|---|
| Pair-budget refusal | `pairs-bound` (3) |
| Watchdog overshoot | `watchdog` (1). In t1: limit 8,388,608, peak 18,876,030, overshoot 10,487,422 |
| Submission and runtime deadlines | `deadline-includes-submission`, `blocked-submission` |
| Process termination | `process mode=` succeed, refuse, fail, bound, timeout, unconfirmed, stubborn, hang, ignore-term |
| gzip | `gzip` (32), `gzip-diagnose` (5) |
| Publication gate | `publication` (28) |
| Repeatability and exactly-once | `split-matrix` (13), plus the per-suite results in `raw/t2/t2-check.per-suite.txt` |
| Unsafe paths | `path` (4) |
| Entity canary | `entity-canary` |

Module-test evidence for the same behaviors is the test names and results in the t2 log. D3's root-cause traces are in `raw/r1/d3-*.txt`.

## 4. Missing or partial evidence

- Exit-status files for gates h1, h2, t1, r1.
- The expected-value Python script for design section 13.
- Development logs `modules/hadoop/target/h1-dev/` (72K) and `h2-dev/` (116K). They were not copied into the evidence and are not in the archive, because they are development runs, not cited gates.
- The h2 local runs ran **outside** the network namespace and are development evidence only (`06`). The first cited runs (`final-runs`) predate repair R2 and are superseded.
- [CLAIM] items with no raw output:
  - test-engineer's development-run counts in `08` table rows 1-8, partly retained in `raw/t1/logs/`;
  - hadoop-engineer's development-run counts;
  - the 129-run layout survey from 4B1;
  - every "full hadoop/test" run except those whose logs are in `raw/r1` and `raw/r2`.
- The reviewer recomputed no SHA-256 value. The orchestrator did, for this handoff.

## 5. New observation, not repaired

**`modules/hadoop/JOBS.md:200` is stale [CODE].** It says each input byte is read three times: the manifest hash, the planning scan and the map tasks. Since repair R2, `recheckInput` (`PipelineDriver.scala:641-654`, called at line 670) re-hashes the whole input after J01. The input is therefore read **four** times. Owner: hadoop-engineer. Low, documentation only.

## 6. Answers to the review questions

**Does maxInputBytes bound compressed bytes, decompressed bytes, or both?**
[CODE] `maxInputBytes` bounds only the file's size on disk, `Files.size`, in `checkInput` at `PipelineDriver.scala:394-401`, before any read. For gzip that is the compressed size. Decompressed bytes are bounded separately by `maxDecompressedBytes`, which applies only to gzip (`FramingPlanner.scala:22`). It is enforced in the scanner during planning and in the map-side reader (`JobSupport.scala:68`). For plain input the two quantities are the same.
[OBS] t1 measured it: a bound equal to the compressed 241 bytes passed while the stream was 20,369 bytes, and `maxDecompressedBytes` 20,368 was refused.

**Which limits cover planning and the input passes?**
[CODE] There are four reads, see section 5:
1. **Initial hash.** `prepared`, `PipelineDriver.scala:964-972`. Covered by `maxInputBytes`, since the size is checked first, and by the watchdog, which starts at lines 989-990 before `prepared`. **No deadline covers it.** Only the harness process limit bounds it in time: 600 s, `LocalRunSupervisor.designLimits`.
2. **Planning scan.** `runExtract`, lines 657-665. Covered by J01's deadline, whose clock starts before planning (`bounded("planning", deadline, ...)`), and by `maxDecompressedBytes`, the prolog, resync, depth and entity bounds, and the watchdog.
3. **Map tasks.** The same J01 deadline, the watchdog, `maxRecordBytes`, `maxEntityRefsPerRecord`, `maxDecompressedBytes`, and `maxGroupValues` in the reducer.
4. **Re-hash.** `recheckInput`, line 670, after J01 finished. Covered by the watchdog and the process limit, **not by J01's deadline.**

J07 and J08 each start a new 180 s deadline.

**What exactly proves process exit, and what remains unproven?**
[CODE] `LocalRunSupervisor.scala`: proof is the parent's `ProcessHandle.onExit` completing, or `isAlive == false` (lines 45-58), for the child. On a signalled path it also covers descendants recorded **just before the first signal** (lines 135-145). Only then does `confirmedKillStates` add `KILL_CONFIRMED` (line 81). LocalJobRunner tasks are threads in the child JVM, so the child's exit ends them.
[OBS] stubborn mapper: the heartbeat grew after the driver returned and stopped after the observed exit.
**Unproven:**
- A process that leaves the descendant tree before the snapshot, or one started after it.
- A clean exit records no descendants at all: 0 in both cited runs.
- Partial files left by a killed child; only the publication gate guards against them.
- Anything about the sbt and `timeout` wrapper chain, which sends one SIGTERM with no `--kill-after`.
- Behavior on EMR or YARN.
- The driver alone, without the harness, never claims exit.

**When may an absent counter be read as zero?**
[CODE] `JobReport.counter` returns 0 for an absent counter (`PipelineDriver.scala:183`). Hadoop creates a counter only when incremented, so absence equals 0 **only** for a job that completed successfully and whose counters were retrieved from the completed job. The cited runs meet both conditions: outcome SUCCEEDED.
For failed, killed or timed-out jobs, `JOBS.md:194` notes that local mode does not reliably return a failed task's counters, so absence there means unknown, not 0. Unknown record tags never get their own counter by design.

**Does publication validation check only metadata or also contents?**
[CODE] Both, for integrity. `PublicationGate.checkFile` requires each listed file to exist and checks its exact byte length and the SHA-256 of its actual bytes. `checkFiles` refuses any unlisted file. The manifest's job, run ID and snapshot must match. For pairs, `run-completion.json` must name the SHA-256 of each job completion.
It does **not**:
- parse or schema-validate records;
- verify record-level provenance;
- authenticate the manifests. A consistent rewrite of parts, completions and run completion together would pass.

**What must Phase 6 implement before consuming these outputs safely?**
[CODE and design] Spark is Scala 2.12 on `core212` and cannot depend on `modules/hadoop`, so it cannot call this gate. Before consuming, Phase 6 needs:
- A shared, versioned contract in `modules/core` for `job-completion` and `run-completion` (domain-engineer). Currently it is Hadoop-local (`JobCompletionCodec`).
- A Spark-side gate that reproduces the publication rule: `run-completion.json` present and naming each job completion's SHA-256; `_SUCCESS`; each listed file's size and SHA-256; no unlisted file; matching run ID and snapshot. Without it, unfinalized output would be accepted.
- Record decoding through the `core212` codecs (`WorkRecord`, `AuthorshipRecord`, `PublicationTeam`, `CoauthorPairCandidate`, `Venue`) with their validation.
- Handling of the Hadoop-local `reject-v1`, `conflicts` and `stats` lines, which are not core contracts.
- Handling of the venue `sourcesPointer` join.
- A path scheme decision for S3, since the gate uses a Hadoop `FileSystem` and is tested only on `file:///`.

Ownership: spark-engineer for the Spark gate, domain-engineer for the contract, both across `core` and `core212`.

**Are the 231 whitespace lines in 20 files specific to 4B2 evidence?**
[ORCH] Yes. They were counted over `E` only, excluding `handoff/`, as lines ending in a space, tab or carriage return. All 20 files are 4B2 raw logs:
- `*-check.out.txt` for h1, h2, t1, r1, r2, t2 (32 to 34 each);
- `raw/r1`, `raw/r2`, `raw/t1/logs`, `raw/t2` test logs (1 to 6 each).

The 4B2 implementation delta has 0 such lines. The 4B1 evidence's 163 lines in 7 files, and Phase 3's 127 lines in 12 files, are separate and were not counted here. This is a byte scan, not `git diff --check` output.

## 7. Residue inventory

Nothing was deleted, and no cleanup script was run.

**Six repository-root trees [ORCH].** Each is a real directory, checked with `lstat`. Ancestors `/`, `/home`, `/home/namkhanh` and `/home/namkhanh/ScholarChain` are real directories, not symlinks.

| Path | Directories | Files | Symlinks | Other | Max depth |
|---|---|---|---|---|---|
| `/home/namkhanh/ScholarChain/root` | 48 | 0 | 0 | 0 | 10 |
| `.../design bounds-0d5e0b09-d563-4630-9f39-6340084e5397` | 17 | 0 | 0 | 0 | 11 |
| `.../design stream bound-3bac38b2-df5d-49df-9320-86741b0d61fa` | 11 | 0 | 0 | 0 | 10 |
| `.../stream bound equal-1fd167e1-fc64-41c1-b553-c7a0dd817c96` | 11 | 0 | 0 | 0 | 10 |
| `.../stream bound equal-ba5562a4-644f-466e-a1a2-945194485e68` | 11 | 0 | 0 | 0 | 10 |
| `.../stream bound plus one-46906a0a-81fc-4bd4-a7ba-0a025a136616` | 11 | 0 | 0 | 0 | 10 |

The total is 109 entries, all directories. The current listing `handoff/stray-trees-current-listing.txt` is **byte-identical** to the retained `raw/t1/stray-repo-root-trees-listing.txt`: same types, mtimes and paths.

**Other residue, unchanged:**
- `/tmp/hadoop`: 139 entries.
- The stray `.pyc`: 20,068 bytes, SHA-256 `dd09d85d...`.
- `~/.java/.userPrefs`: 3 entries.

A removal still needs a fresh inventory and an ancestor-symlink check at that time.

## 8. Not done by this handoff

No acceptance, repair (including F5 and section 5), cleanup, staging, commit, acquisition or next stage.
