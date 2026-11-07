# 4J-0, step 1: the R4 mechanism test on the pre-fix tree (test-engineer 4J-0-TE-1; orchestrator-verified)

**Order:** 4J-0-TE-1, under `00`.
- Write R4 first.
- Run it on the pre-fix tree.
- Build a read-only inventory for `tests/**`.
- Edit no existing file.

**Report contract:**
- STATUS: COMPLETE;
- FILES CREATED: the new spec, plus ignored logs under `modules/hadoop/target/4j0/`;
- FILES MODIFIED: none.

## The spec

`tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/VanishingEntryWalkMechanismSpec.scala`:
- **SHA-256:** `8a31449b59d0ffc414113d9f01ede1a727f26190d634133bc10eafefbc34bc13`. The orchestrator recomputed it, and it equals `gates/r4-prefix/run2.spec.sha256`.
- **Deleter:** one thread deletes a synthetic scratch tree with `FileSystem.getLocal(conf).delete(path, true)`, the same receiver and call that `LocalJobRunner$Job.run` uses after `setRunState(SUCCEEDED)` (`02`).
- **Walker:** meanwhile, the unmodified helpers are walked repeatedly.
- **Bounds:** at most 1000 trials or 60 s, stopping at the first throw.
- **Assertion:** "never throws".
- **Run 1 used a different SHA-256** (`48578313…`). The only change before run 2 was the failure text, so that no absolute path is printed.

## Pre-fix results (OBSERVED: the orchestrator read `gates/r4-prefix/run{1,2}.out.txt` and `.exit.txt`)

| Run | Exit | Case 1, `DblpAdversarialSupport.regularFiles` (bare `Files.walk`) | Case 2, `FillBeforeFinalCheckControl.walk` (`walkFileTree`, overriding `visitFileFailed` only) |
|---|---|---|---|
| 1 | 1 | **Threw on trial 0:** `java.io.UncheckedIOException`, caused by `java.nio.file.NoSuchFileException`. Top frame `FileTreeIterator.fetchNextIfNeeded`, first project frame `DblpAdversarialSupport$.regularFiles:213` | **No throw.** 1000 trials, 7117 walks, 6117 concurrent with deletion, 4703 saw a half-deleted tree |
| 2 | 1 | **Threw on trial 0**, with the same classes and frames | **No throw.** 1000 trials, 6938 walks, 5938 concurrent, 4432 partial |

Each run reported `Tests: succeeded 1, failed 1`. The failure was case 1, as predicted before the fix.

## Classification and what this does and does not show

**Case 1 is class (A): the mechanism is demonstrated.**
- A bare `Files.walk` iterator, run while Hadoop's `LocalFileSystem.delete(dir, true)` removes a scratch tree, throws `UncheckedIOException(NoSuchFileException)`.
- It came from `regularFiles`, the helper that the I6 control case calls inside production's `succeeded` (`03` K2).
- The exception class matches the I6 detail "the run stopped on UncheckedIOException".

**Case 2 is not demonstrated.** The `walkFileTree` helper absorbed every observed vanish through `visitFileFailed`. Its remaining throw path (`postVisitDirectory` with a directory-read error) is INFERRED only.

**The order's stop condition** ("fails for an unrelated reason or does not exercise the proposed race") **is not met.** R4 exercised the race, and case 1 failed exactly as predicted. So the orchestrator proceeds to the harness repair.

**What R4 does NOT show:**
- **That the historical I6 failure came from this race.** The I6 throw site is unknown, because production keeps only `getSimpleName` (K5), and the I6 raw log stays unopened (D-J6).
- **How large the window is in a real job.** The tree is synthetic, and no Hadoop job runs in R4.
- **That the `walk` helper can throw.**

**What is known about I6** is unchanged from `03` §1: one failure, 8 passes, and a matching exception class name. The cause stays **INFERRED**. It is now supported by a demonstrated mechanism on the same helper.

## Inventory

**`tests/**`** (test-engineer):
- **Primary grep:** 86 hits, in `gates/inventory/grep-primary.out.txt`.
- **Supplementary grep:** 30 hits, in `grep-supplementary.out.txt`.
- **Classification:** 18 EXPOSED groups (E1-E18) and 11 NOT EXPOSED groups (N1-N11), with every helper call site traced.

**`modules/hadoop/src/test/**`:** hadoop-engineer's classification is in `02`.

**Both agents classify job output subtrees as NOT EXPOSED.** The reason: `commitJob` runs before SUCCEEDED, and every post-SUCCEEDED delete is under `hadoop-tmp` (bytecode, `02`).

## Production

No finding points to `modules/hadoop/src/main/**` (both agents).

## Logs and process

**Logs.** The ignored logs written by the agent under `modules/hadoop/target/4j0/` were written as the order directed. They are copied to `gates/r4-prefix/` (pinned in `gates/r4-prefix.sha256`) and `gates/inventory/`.

**G-1.** Before each run the agent checked that no other sbt and no dataset suite was running. sbt ran in an empty network namespace through the offline wrapper.

**The tree is red until step 2:**
- R4 case 1 fails by design.
- `HadoopTestWiringSpec.scala:127` holds a fixed list of source names that does not yet include the new spec (INFERRED by the agent).

**Leftovers.** Four empty `r4-*` `freshWorkDir` bases remain under `modules/hadoop/target/adversarial-hadoop/`. That is ignored build output, and it is left in place: cleanup is not authorized.
