# 4J-0-HE-1: hadoop-engineer consult and classification (read-only); stored by the orchestrator

**Order:** issued by the orchestrator under `00` (D-J5).
- Read-only: no writes, no sbt.
- Inventory and classify the `modules/hadoop/src/test/**` file-walk sites.
- Propose repairs.
- Settle the LocalJobRunner cleanup sequence for R4.

**Report contract:**
- STATUS: COMPLETE;
- FILES CREATED: none, FILES MODIFIED: none;
- TEST RESULTS: none run.

The full report is held in the orchestrator session; this record keeps its substance.

## Key results

**Production.** No defect was found (OBSERVED):
- `WorkDirWatchdog.walk` (`PipelineDriver.scala:254-268`) continues on both `visitFileFailed` and `postVisitDirectory`.
- `PublicationIo.filesBelow` is rooted at job output dirs only.
- `TaskSignals.read` is rooted at signal dirs.
- The `Files.list(runDir)` occupancy checks run before any job.
- **No production walk touches `hadoop-tmp`.**
- K5 is unchanged: production keeps only `getSimpleName`. That is a design point, not a defect.

**The LocalJobRunner cleanup sequence, settled** (OBSERVED, `javap -c -p` of `hadoop-client-api-3.4.2.jar`, SHA-256 `607c0299…d19f`). On the success path of `LocalJobRunner$Job.run()`, in order:

| Offset | Step |
|---|---|
| @227 | `MapOutputFile.removeAll` |
| @287 | `commitJob` |
| @325 | `setRunState(SUCCEEDED)` |
| @336 | `JobEndNotifier` |
| `finally`, @343 | `LocalDistributedCacheManager.close()` |
| @361 | `LocalJobRunner.fs.delete(systemJobFile.getParent(), true)`: the staging dir `<runDir>/hadoop-tmp/staging/<user><randid>/.staging/<jobid>` |
| @374 | `Job.localFs.delete(localJobFile, true)`: `<runDir>/hadoop-tmp/local/localRunner/<user>/<jobid>/<jobid>.xml`, plus its `.crc` |

**How many deletes run.**
- There are 6 static `delete` sites per `finally` copy and 3 javac copies, so 18 static sites in total.
- **Exactly 2 deletes run on every path,** and **both run after SUCCEEDED.**
- Both receivers are `LocalFileSystem` (`FileSystem.getLocal`). A directory delete goes to `RawLocalFileSystem.delete(p, true)`, which calls `FileUtil.fullyDelete`.
- The earlier "three or six" disagreement (`03` §3) is resolved: six was the static count per copy, and the runtime count is two.

**Committed job output is not touched after completion:** `commitJob` runs before the terminal state.

**The JDK in use.** `default-java` is JDK 21. The ledger `java=17` is the `-release` target. `FileTreeIterator` wraps per-entry IO errors in `UncheckedIOException` on JDK 21 too.

## Inventory method (OBSERVED)

`git grep -n -E 'Files\.(walk|list|walkFileTree|newDirectoryStream|find|readAllLines|readAllBytes|lines|size)\(|readAttributes\(|listFiles\(|listStatus\(|globStatus\(' -- modules/hadoop/src/test` returns **142 hits in 49 files.**
- Every hit was classified, and every path-parameterised helper was traced to its call sites.
- The module tree has no `walkFileTree`, `newDirectoryStream`, `Files.find`, `Files.lines`, `readAttributes` or Hadoop listing calls.

## Classification summary

**EXPOSED:**
- **The four finalization specs.** Their settle loops, post-run totals and the `atFill`/`now` diagnostics in `FinalizationProtocolSpec`, `CandidateFinalizationSpec`, `IdentifierFinalizationSpec` and `SourceFinalizationSpec`.
- **`PipelineJobsSpec.directories`** (`:418`), over `/tmp/hadoop` and the run scratch.
- **`PipelineTestSupport.copyTree`** (`:209`), at all 23 call sites, which copy live `*.runDir` trees.
- **Run-directory snapshots**, which compare a before and after state:
  - `PipelineBoundsSpec` :156/:160;
  - `IdentifierPostCommitWithdrawalSpec` :302/:308 and :320;
  - `CrossrefDownstreamRefusalSpec` `digest` (:44, called at :78/:84, :123/:135, :347/:357);
  - `CrossrefSentinelSpec` :39 through `allRunText`.

  **A second failure mode applies to these sites** (INFERRED): a staging file deleted *between* the two snapshots breaks the equality even with no exception. So these sites need a **settle step**, not only tolerance.

**NOT EXPOSED**, with stated reasons:
- `PipelineBoundsSpec.entries`: refused before any job;
- `RunPathSafetySpec.entriesOf`: the JVM working directory;
- the whole `spike/` package: its targets are pre-submission dirs or committed output;
- every output-rooted helper (`lines`, `partFiles`, `multisets`, and so on), on the basis of the bytecode fact above. **A literal reading of A-3(e) would class these as EXPOSED too.** The proposed tolerant `regularFiles` covers them at no cost.

## Proposed repairs (not applied)

**H1, a shared helper family in `PipelineTestSupport`:**
- **`walkTolerant(root)`:**
  - uses `walkFileTree`, with no link following;
  - records each entry's kind and size;
  - counts `NoSuchFileException` in `visitFileFailed` and `postVisitDirectory` and continues;
  - rethrows every other `IOException`;
  - prints a greppable `HADOOP-WALK-VANISHED` line.
- **`regularFiles`:** `walkTolerant(root).files`.
- **`settledRun(runDir, 120 s)`:**
  - waits until scratch has no regular file and zero vanished entries, two run-dir walks agree with zero vanished, and scratch is still clean;
  - otherwise throws "the run directory did not settle: …".
- **`copyTree`:** iterates the tolerant walk. A vanished file is counted and skipped; other IO errors throw.

**Per-site changes:**

| Change | Sites | What it does |
|---|---|---|
| E1 | the four finalization settle loops | use `settledRun` |
| E2 | the post-run totals | use `settledRun`. The assertions are untouched |
| E3 | the diagnostics | use `walkTolerant` and report the vanished count |
| E4 | `directories` | use `walkTolerant(...).directories` |
| E5 | the snapshot sites | call `settledRun` before each snapshot |
| E6 | `allRunText` | call `settledRun` first |

**A new feature test, `TolerantWalkSpec`:**
- static-tree equivalence with a plain `Files.walk`;
- the classifier counts `NoSuchFileException` and rethrows `AccessDeniedException` and plain `IOException`;
- an optional deterministic vanish case, only if stable;
- "did not settle" at the bound;
- a byte-identical `copyTree`.

**Coupling.** `tests/adversarial/hadoop` has its own helpers, such as `IdentifierAdversarialSupport.copyRun`, and does not use the module `*TestSupport` objects.

## Process deviation (reported by the agent; recorded for the human)

**What happened.** An initial background `find / -name hadoop-client-api-3.4.2.jar -not -path '*/datasets/cache/*'` was run.
- `-not -path` filters output but does not prune.
- So the command **descended through directory entries under `datasets/cache/`**, reading names and metadata only, **not file contents**. It also descended through the WSL mounts.

**What it printed:** only the jar paths and `java`/`javap`. The agent then switched to a `find` scoped to the coursier cache.

**Relevance.** This falls under the order's "no dataset-cache access". No cache content was read or printed, according to the agent's report, and the orchestrator cannot verify that independently. The ORCID pilot directories were already deleted in I6 (`phase-4i/20` §2).

**Mitigation for later orders in this stage:** every order now explicitly forbids filesystem-wide `find` and any recursive command whose root contains `datasets/`.
