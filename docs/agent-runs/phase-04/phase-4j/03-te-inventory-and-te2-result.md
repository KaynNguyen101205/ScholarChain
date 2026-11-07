# 4J-0: the test-engineer inventory (step 1) and the hardening result (step 2, 4J-0-TE-2); stored by the orchestrator

## 1. The step-1 inventory of `tests/**` (4J-0-TE-1 §4, transcribed from the agent's report)

**Path base:** `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/`, unless noted.

**The classification rule:** A-3(e) of `06`.
- **EXPOSED:** a directory in which a job of the same JVM ran, its `hadoop-tmp`, or `/tmp/hadoop`.
- **NOT EXPOSED:** job output subtrees (`commitJob` runs before SUCCEEDED), and runs in child JVMs after the child exits.

### EXPOSED

| # | Site | Applied to | Note |
|---|---|---|---|
| E1 | DblpFinalizationBreach :53, :57, :71, `regularFiles` | `runDir/hadoop-tmp`, inside `succeeded` | The mechanism is OBSERVED in R4 |
| E2 | DblpFinalizationBreach :55, :56, :80, `walk` | `runDir`, inside `succeeded` | No `postVisitDirectory` override |
| E3 | DblpFinalizationBreach :81 and :159, `files` → `regularFiles` | `runDir` | |
| E4 | DblpFinalizationBreach :158, :188, :204, `walk` | `run.runDir`, after the run | |
| E5 | DblpFinalizationBreach :161, `Files.size` per entry of :159 | possibly scratch entries | |
| E6 | DblpScratchContainment :33, the listing at :49 and :94 | `/tmp/hadoop` | |
| E7 | DblpScratchContainment :80 and :82, `entryNames` | `hadoop-tmp/staging` and `localRunner` | Names only |
| E8 | IndependentJobSpec :178 and :179, `entryNames(root)` | the job root (`tmp`, `local`, `staging`) | Names only |
| E9 | SpikeScratchContainment :30 `directoriesBelow`, at :100, :105 and :125 | the spike's `workDir/hadoop-tmp` | |
| E10 | `treeDigest` (DblpAdversarialSupport :227-229), at DblpOutcome :78/:83, IdentifierUpstream :188/:194, EnrichmentCandidateRefusal :101/:110, CandidateCap :224/:230, CandidateUpstream :196/:199 | the whole `runDir` | It can throw, and it is also a before/after equality |
| E11 | DblpPostCommitFailure :238 and :241, `completionFiles`, at :281 and :321 | `r.runDir` | |
| E12 | DblpPostCommitFailure :342 and :347, the copy probe | `r.runDir` | |
| E13 | DblpPublication :53/:56, the local `copyRun`, about 27 sites | `runDir` | |
| E14 | DblpManifestSchema :86/:88 and :210/:217 | `base.runDir` | |
| E15 | DblpRepeatability :61/:63, `partFiles(r)`, at :91, :93 and :94 | `runDir` | |
| E16 | IdentifierAdversarialSupport :295/:302, `copyRun`, and its callers | live upstream run dirs | |
| E17 | SourceWithdrawal :61, `regularFiles(r.runDir).map(Files.size)` | `runDir` | |
| E18 | CrossrefRun :171/:174 | `run.runDir` | The sentinel read |

### NOT EXPOSED

| # | What | Why |
|---|---|---|
| N1 | `entryNames` over `/tmp`, `java.io.tmpdir` and `user.dir` | Not run directories |
| N2 | listings of job output directories | Committed before SUCCEEDED |
| N3 | refused runs | No job ran there |
| N4 | child-JVM paths | The child exited first |
| N5 | output-subtree walks | Output subtrees only |
| N6 | walks of static copies | The copy step itself is E16 |
| N7 | `HadoopTestWiringSpec` | Static source and class trees |
| N8 | `ExactIdentifierContractSpec:1699` | A class directory |
| N9 | `SourceAdversarialSupport.treeDigest` | No caller found at step 1 |
| N10 | named-file reads | Not obtained from a walk or listing |
| N11 | the R4 spec itself | Exposed on purpose |

**The greps** are in `gates/inventory/`.

**The step-2 agent did not have this table** (`01` kept only the counts), so it re-derived its site list. The step-2 classification differs from this table at **E5** (`:161`, now "NOT EXPOSED: nothing writes to scratch after J08", INFERRED) and **E15** (DblpRepeatability :61, now "reads `part-` output files only"). The pre-gate review reconciles both (`05`).

## 2. The step-2 result (4J-0-TE-2; OBSERVED by the orchestrator in `modules/hadoop/target/4j0/te2/`)

**Report:** STATUS: FAILED, on the one red test below. FILES MODIFIED: 18. FILES CREATED: 2 new, plus the step-1 spec rewritten.

### Scope and formatting

- **Scope:** every change is under `tests/adversarial/hadoop/**`.
  - `git status` shows no change under `modules`, `project`, `build.sbt` or `.claude`.
  - The 21 changed or added files match their SHA-256 values in `focused.tree.sha256` after the run (21 of 21 OK, checked from the repository root).
- **Formatting:** `scalafmt --test` gave exit 1 (two files), `scalafmt` was applied, and `--test` then gave exit 0.

### The focused run

`offline-sbt.sh "hadoop/testOnly <16 specs>"`: **exit 1. 16 suites, 142 tests, 141 succeeded, 1 failed, 0 canceled.**

**The failed test:** `VanishToleranceSpec`, "an unreadable directory is rethrown, even under the vanishable root" (`:120`). The `AccessDeniedException` it expected never occurred.
- **The agent's diagnosis** (INFERRED): `offline-sbt.sh` runs `unshare --map-current-user --keep-caps`, so the process can still read a mode-000 directory it owns.
- **The production code is not involved.** The pure classifier test at `:96` (`!vanishedUnder(new AccessDeniedException…)`) passed.
- **Per G-2,** the agent did not rerun.

### R4 on the hardened code: green, with the race exercised

| Case | Trials | Walks | Concurrent | Partial | Vanished | First throw |
|---|---|---|---|---|---|---|
| `regularFiles` | 154 | 1029 | 875 | 552 | **235** | none |
| `fillWalk` | 178 | 1335 | 1157 | 821 | **228** | none |

Each case ran for about 10 s.

### The breach control

`settleAttempts=1 … outcome=SUCCEEDED exit=0 pairsPublished=true vanishedAtSettle=0 vanishedAfterRun=0`.

### Assertion preservation (`te2/assertions.txt`)

- **Counts:** equal in every changed file, HEAD against now.
- **Text:** the text diff of every assertion statement shows **only** the :176 message changed. Its condition, `fillerBytes >= 0`, is unchanged.
- **New failure path:** `awaitScratchSettled` adds a new failure path, `AssertionError` at the 120 s bound.

### A settle-criterion change, flagged by the agent for review

The hardened settle waits until two things hold:
1. **the two LocalJobRunner cleanup targets of `02` are absent:** the staging `<jobid>` dir, and the local `<jobid>.xml` with its `.crc`;
2. **two run-dir walks agree with zero vanishes.**

**It no longer waits for "no regular file under scratch".** The reason: a read-only survey of 17,136 finished scratch trees under `target/adversarial-hadoop` found leftover attempt files (`map_N.out.merged`, `file.out`, `file.out.index`). The same survey found zero leftover staging or local job files.

**The pre-gate review must confirm** that this criterion keeps the breach spec's arithmetic sound. The spec header argues that no cleanup can delete counted bytes after the walks.
