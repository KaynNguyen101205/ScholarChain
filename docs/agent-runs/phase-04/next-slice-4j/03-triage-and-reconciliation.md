# 4J planning, question 2: triage of the `DblpFinalizationBreachAdversarialSpec` control-case failure (record `phase-4i/20` §7)

**Orders:**
- `4J-TRIAGE-TE`, to test-engineer;
- `4J-TRIAGE-HC`, to hadoop-engineer as the consult.

Both were issued by the orchestrator, ran in parallel and were read-only, using committed evidence and source only.

**Excluded from both orders:**
- running tests or sbt;
- writing files;
- network access;
- `datasets/cache/`;
- reading any raw log excluded from Git.

Both reports end `STATUS: COMPLETE`, with `FILES CREATED: none` and `FILES MODIFIED: none`. The reports are summarized here; the orchestrator holds the full text from the session.

## 1. Both results are preserved

| Run | Evidence (committed) | Result |
|---|---|---|
| I6 first `sbt check` | `phase-4i/gates/i6/sbt-check.summary.txt`, `sbt-check.exit.txt` | **exit 1**. One `*** FAILED`; hadoop 1542 tests, Failed. The orchestrator recorded, from the raw log, that the control run stopped on `UncheckedIOException` with outcome FAILED and exit 3. That run was started alongside the dataset suite (orchestrator's account, not separately recorded) |
| I6 rerun, alone | `sbt-check-rerun.summary.txt`, `sbt-check-rerun.exit.txt` | **exit 0**. 0 `*** FAILED`; hadoop 1542, Passed |
| Earlier passes, same tree for `modules/`, `tests/` and the build | `phase-4h/gates/h7`, `phase-4i/gates/closure-r1`, `gates/postrun-r1` | Passed. In total, 4 passes and 1 failure, which is too few for a rate |

**Cause:** not established. The rerun summary's word "timing-sensitive" was the orchestrator's characterization at I6. The triage gives code evidence of a race (§2), but whether this race caused this failure is still **INFERRED**.

## 2. What is known (OBSERVED in source; the orchestrator re-checked the starred lines)

| # | Fact | Citation |
|---|---|---|
| K1 | The control case `ext1-control` (1 MiB margin) wraps J08's `JobControl` in `FillBeforeFinalCheckControl`. Production calls `control.succeeded` on the driver thread | spec :151-156, :199-210; `PipelineDriver.scala:586`* |
| K2 | `succeeded` calls `fill()` (spec :42-46)*. `fill()` loops `settledTotal` for up to 120 s with no pause (:60-84)*. That calls `regularFiles(scratch)`, a bare `Files.walk` iterator (`DblpAdversarialSupport.scala:209-215`)*, at :53 and :57, and again at :81 through `files(runDir)` | as cited |
| K3 | In JDK 17, `FileTreeIterator` wraps a per-entry `IOException` (for example `NoSuchFileException` on a vanished entry) in `UncheckedIOException` | test-engineer, `javap -c` on the local JDK 17 |
| K4 | Hadoop 3.4.2's `LocalJobRunner$Job.run` sets SUCCEEDED **before** its finally-block recursive deletes under the run's `hadoop-tmp`. So `isComplete` and `isSuccessful` can be true while scratch is still being deleted | both agents, `javap` of the cached `hadoop-client-api-3.4.2.jar` |
| K5 | Production turns any non-fatal exception into "the run stopped on " + `getSimpleName`, giving FAILED and exit 3. **The stack trace and cause are discarded** | `PipelineDriver.scala:1113`*, `:1149`* |
| K6 | No production producer of `UncheckedIOException` was found on this path. The watchdog's `walkFileTree` tolerates vanishing entries. `PublicationGate` uses Hadoop `FileSystem` and `readLine`. `occupied()`'s `Files.list` runs outside the catch. No checked Hadoop class references the exception | both agents |
| K7 | Every path is per run: a UUID root, a fresh RunId and per-run scratch. The `hadoop` project sets no `Test / fork` or `parallelExecution`, so its suites run in parallel in the sbt JVM | `AdversarialHadoopSupport.scala:11-12, 31-35`; `JobSupport.scala:104-114`; `build.sbt:151-170, 187-188` |
| K8 | Precedent: in 4B2 x2-check, a sibling settle loop (`FinalizationProtocolSpec`) failed a gate on this race class. That report flagged **this** spec's loop as exposed. The later repair fixed the stale-total order, not exceptions thrown during the walk | `phase-4b2/ext/05-hadoop-engineer-repair-report.md` (RISKS and orchestrator disposition), `07-test-engineer-report-2.md` |

**The leading hypothesis** (both agents, independently):
1. The test harness's `Files.walk` met an entry that Hadoop's post-success cleanup was deleting.
2. It threw `UncheckedIOException` inside production's `succeeded` call.
3. Production failed the run closed, giving FAILED and exit 3.
4. Then `fillerBytes` stayed -1, so the spec failed at :176 with "J08 never reported success, so no filler was written". **If so, that message misattributes the cause:** J08 did succeed.

**Classification** (test-engineer, with hadoop-engineer concurring on the substance):

| Class | Estimate |
|---|---|
| (a) test-harness race | about 75%, probable |
| (b) production defect | about 10% |
| (c) environmental only | about 5% |
| (d) undetermined | about 10% |

FAILED with exit 3 is the designed fail-closed result, not a defect. Load from the concurrent dataset suite is a plausible amplifier only. The Python suite shares no path with `modules/hadoop/target/adversarial-hadoop/` (test-engineer grep of `datasets/tests`).

## 3. What remains uncertain

- **The throw site.** No stack trace exists in any log, because of K5. A Hadoop-internal source is not fully excluded: the shaded third-party classes in `hadoop-client-runtime` were not inspected.
- **Which assertion failed.** :176 is inferred from record 20's wording, and :205 is possible if the throw was at :81.
- **A detail to settle by R0 if it is ever authorized:** the two agents disagree on the number of recursive deletes in `LocalJobRunner$Job.run` (three or six). The order (SUCCEEDED first) is the same in both, so the conclusion does not change.
- **The sibling exposure** is INFERRED from the shared pattern. The pattern is the same bare `Files.walk` over a live run directory while cleanup may still be running:
  - spec :159 and `DblpScratchContainmentAdversarialSpec.scala:78`, owned by test-engineer;
  - `FinalizationProtocolSpec`, `SourceFinalizationSpec`, `IdentifierFinalizationSpec`, `CandidateFinalizationSpec` and `PipelineJobsSpec`, module-local and owned by hadoop-engineer.
- **Process note.** One test-engineer grep (`--include=*.scala` over `tests/` and `modules/`) exceeded 120 s and was left in the background. It may have walked `target/` directory names. It did not touch `datasets/cache/` or any excluded raw log, according to the agent's report.

## 4. Does it block the recommended 4J slice (J09, a new `modules/hadoop` job)?

**It does not block 4J planning or the 4J-A design.** It is not a production blocker: both agents found no defect in the production failure handling.

**It does block acceptance of a hadoop slice.** `sbt check`, the definition of done, is currently nondeterministic, and a J09 finalization spec written in the existing style would add the same exposure. So the plan carries a prerequisite and gate rules.

**4J-0, prerequisite, before 4J-C is accepted:** a separate test-engineer work order under `tests/**`.
1. **R4, a mechanism test.** A nested tree is deleted with Hadoop `RawLocalFileSystem.delete(path, true)` on one thread while `regularFiles` loops on another, for up to 1000 trials, stopping at the first throw. It is expected to expose the harness defect **before** the fix.
2. **Harness hardening:**
   - `settledTotal`, the :81 snapshot, spec :159 and `DblpScratchContainmentAdversarialSpec.scala:78` treat `IOException` and `UncheckedIOException` from a walk as "not settled" and retry, or use a tolerant `walkFileTree`;
   - unexpected exceptions are recorded with their stack in `problem` and the `ADVERSARIAL-MEASURE` line;
   - the :176 message is corrected;
   - every existing assertion is kept.
3. **The gate:**
   - R4 passes after the fix;
   - the isolated spec passes 20 consecutive times (R1, bounded at 50 runs and 60 minutes, stopping at the first `*** FAILED`);
   - then **3 consecutive green `sbt check` runs**, one of them alongside the dataset suite;
   - then `code-reviewer` APPROVE.
4. **A consult for hadoop-engineer:** an audit of the five module-local finalization specs for the same pattern, with any fix under its own order.

**Gate rules for every 4J run** (until 4J-0 is accepted, and they still apply after it):
- **G-1.** `sbt check` runs alone, never alongside the dataset suite or another sbt.
- **G-2.** A red `sbt check` is classified from its `*** FAILED` lines and `ADVERSARIAL-MEASURE` lines **before** any rerun. Rerunning until green, with the red run discarded, is forbidden. A rerun after classification is allowed, and both runs are recorded, as I6 did.
- **G-3.** J09's own specs must not use a bare `Files.walk` or `Files.list` over a live run directory. They must tolerate vanishing entries, as the production watchdog does.

**Optional, needs the human's authorization: R0, a read of excluded local evidence.** The orchestrator would read only:
- these patterns in `phase-4i/gates/i6/sbt-check.out.txt`:
  - the `ADVERSARIAL-MEASURE ext1 margin=1048576` and `margin=64` lines;
  - the ScalaTest failure lines through the spec line number;
  - a grep for `UncheckedIOException|NoSuchFileException|Too many open files|No space left`;
- the surviving `modules/hadoop/target/adversarial-hadoop/ext1-control-*/…/run-outcome.json` whose detail names `UncheckedIOException`, if it still exists.

It would confirm or refute the :176 inference, J08's SUCCEEDED state and environmental factors. That raw log holds no pilot data (`phase-4i/16` §6.2), but it does hold times of day and pre-existing test ORCID strings, so it stays out of Git. It is not required: 4J-0's R4 and R3 can establish the mechanism without it.

**Not recommended now:** hadoop-engineer's optional change to keep the exception message or stack in the run detail (K5). It could put absolute paths into committed evidence (D-8 care), and it would need its own order with a feature test.
