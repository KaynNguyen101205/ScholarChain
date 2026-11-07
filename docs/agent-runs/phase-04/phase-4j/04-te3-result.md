# 4J-0, test-engineer step 3 (4J-0-TE-3): fix, reconciliation and settle argument (stored by the orchestrator; key results verified)

**Report contract:**
- STATUS: COMPLETE.
- FILES MODIFIED: 2 files under `tests/adversarial/hadoop/**`.
  - `VanishToleranceSpec.scala` now has SHA-256 `3131cdd4…1dbc`.
  - `DblpFinalizationBreachAdversarialSpec.scala` now has `4aae0a14…eeba`.
  - The other 19 files of the te2 tree are unchanged.

**Evidence:** `gates/te3/`, copied from `modules/hadoop/target/4j0/te3/`. The agent wrote those logs under `target/` as the order directed. That placement is confirmed by the orchestrator: it is git-ignored build output.

## The focused run (OBSERVED by the orchestrator)

- **Command:** `offline-sbt.sh "hadoop/testOnly …VanishToleranceSpec …DblpFinalizationBreachAdversarialSpec …VanishingEntryWalkMechanismSpec …HadoopTestWiringSpec"`.
- **Result:** exit 0. `Tests: succeeded 23, failed 0, canceled 1` across 4 suites.
- **The canceled test:** "an unreadable directory is rethrown, even under the vanishable root".
- **The tree:** `tree.before.sha256` equals `tree.after.sha256` (21 files, all OK). No change under `modules`, `project`, `build.sbt` or `.claude`.

**R4:**

| Case | Trials | Walks | Vanished | Throws |
|---|---|---|---|---|
| `regularFiles` | 407 | 2574 | 507 | none |
| `fillWalk` | 451 | 2906 | 544 | none |

**The breach spec:**
- The breach run gave `BOUND_EXCEEDED`, exit 4.
- The control gave `SUCCEEDED`, exit 0.
- Both had `settleAttempts=1` and 0 vanished.

## A deviation from the order (accepted by the orchestrator, with evidence)

**What the order said:** add `assume(!Files.isReadable(locked))`.

**Why that is not enough.** A Java 17 probe under the same `unshare --map-current-user --net --keep-caps` (`gates/te3/capability-probe.out.txt`) gives `isReadable=false`, but the directory still opens and lists. So the order's `assume` alone would not cancel the test.

**What the agent did instead.** The cancellation condition is `assume(!Files.isReadable(locked) && !opens(locked))`. The test cancels **only** when the directory really opens.

**What still proves that real I/O failures stay visible**, without needing permissions:
- **New test `:143`:**
  - a walk rooted at `<file.out>/child` inside the run's `hadoop-tmp` gives ENOTDIR, raised as a `FileSystemException`. Both `walkTolerant` and `scan` rethrow it, and no vanish is counted;
  - `readTolerant` on a directory rethrows the "Is a directory" `IOException`.
- **The pure classifier test** (`:98`) proves that an `AccessDeniedException` is never classed as a vanish.

**Residual:** the mid-walk `visitFileFailed` and `postVisitDirectory` paths use the same `tolerate` code. That is INFERRED; only the canceled test exercises a real mid-walk error.

## A correction to `03` §2

**The breach spec does not use the new settle criterion.** Its fill-time settle keeps the stricter HEAD rule, "no regular file under scratch", and a vanish fails the attempt.

**The new criterion,** `VanishTolerance.awaitScratchSettled`, is used only before the five E10 before/after snapshots. Its soundness argument rests on four points:
- the bytecode facts in `02`: `removeAll` @227 and `commitJob` @287 run before SUCCEEDED @325, and then exactly two deletes run, @361 and @374;
- `pendingCleanup` matches exactly the files those two deletes remove;
- leftover attempt files are not targets of either delete;
- `LocalDistributedCacheManager.close()` deletes nothing. That is INFERRED: production uses no distributed cache, and the grep found no hits.

## Reconciliation against `03` §1

Every E-row is hardened or covered by a hardened shared helper:

| Row | Status now |
|---|---|
| E1-E4 | the breach spec's `quiet`, `scan` and `walkTolerant` |
| E5 | sizes from the walk's own attributes (`fileSizes`, :159, :216-223). Diagnostic only |
| E6 | the tolerant `/tmp/hadoop` listing |
| E7-E8 | the hardened `entryNames` |
| E9 | `directoriesBelow` |
| E10 | `treeDigest`, plus `awaitScratchSettled` before each pair |
| E12-E14, E16-E18 | hardened copy or read loops |

**E11.** The walk uses the hardened `regularFiles`. The read at `:241` is **NOT EXPOSED**: `:239` filters out every `hadoop-tmp` path first, so a vanish there is a real failure and must throw.

**E15.** The walk uses the hardened `regularFiles`. The read is **reclassified NOT EXPOSED**:
- it reads `part-*` files only;
- a `find` scoped to `modules/hadoop/target/adversarial-hadoop` found 0 `part-*` files under any `hadoop-tmp`;
- `part-*` files are job output, committed before SUCCEEDED.

**N-rows** are confirmed. Output-rooted calls are now tolerant only under a `hadoop-tmp` that does not exist, so a vanish there still throws (asserted at VanishToleranceSpec :78-86).

**Sites not in `03` §1** are listed in the agent's report (IdentifierIntegrity :329/:332, the shared-dir `entryNames`, and the diagnostic `fillError`). All are NOT EXPOSED or diagnostic.

## Assertions

| File | Before | After | What changed |
|---|---|---|---|
| Breach | 15 | 15 | Equal to HEAD |
| `VanishToleranceSpec` | 44 | 57 | +1 `assume`, +12 in the new test. The existing `intercept[AccessDeniedException]` lost only its `try` prefix |

Nothing was removed or weakened (`gates/te3/assertions.txt`).
