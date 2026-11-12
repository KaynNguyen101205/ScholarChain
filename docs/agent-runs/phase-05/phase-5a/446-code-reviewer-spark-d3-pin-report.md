# Record 446: code-reviewer 5A-CR-63 — spark order 440 test additions (record 443): APPROVE

Stored by the orchestrator. Order `444`. Read-only; one repository-root Glob timed out (no output used); nothing under target or the held-out gold directory read.

**Orchestrator verification (observed, after the review):** ResolutionReader bee562d7…, ResolutionReaderSpec 68efaad5…, ResolutionReaderFifoSpec bd1d8e97…, ResolutionReaderProbeMain b7148501… unchanged.

**Verdict: APPROVE** — record 388 findings 1-2 closed; 4 NITs (spark-engineer, later order, none needed before acceptance): record 443's "every REFUSED line carries preread" is false for `full` mode (report text only); stale probe doc (four modes); a vacuous loop on the absent case; the older D3 test's `fresh("pre-read")` directory name.

## Reviewer report (verbatim)

## Record 444: review of spark order 440 test additions against record 388 findings 1 and 2

**VERDICT: APPROVE.** Nothing blocks. There are 4 NITs, all owned by spark-engineer, and none needs to be fixed before acceptance.

Findings 1 and 2 from record 388 are closed. I checked them by reading the code. I did not run the tests, the mutations or any hashes.

### What I checked

1. **Finding 1, in-process test** (`ResolutionReaderSpec.scala:218-272`).
   - The test calls `readPartition` and `unlistedCheck` directly, using the run's own `listedTasks`, which must be non-empty (asserted at :226).
   - Controls: the run directory and a link to it. Every listed path comes back with no failure, and (e) returns `Right(())` (:239-245).
   - A regular file, a link to it and a chain of two links. Each gives RUN_DIRECTORY_NOT_OPENED with "pre-read" in the detail on both paths, and the partition result lists every task path (:246-259).
   - An absent run directory gives RUN_DIRECTORY_NOT_OPENED without "pre-read" (:260-271).
   - The test really does discriminate. `Files.newDirectoryStream` has one call site in production, inside `openRunDirectory` (`ResolutionNio.scala:143`). Both target paths reach it only through `openRunDirectory` (`ResolutionReader.scala:665`, `:855`). If either path called `newDirectoryStream` itself, a regular file would fail with "does not open: NotDirectoryException" (`describe` gives the class name only, `Nio:100`). That detail has no "pre-read", so the test would fail.
   - Renaming the temp directory to "executor-d3" keeps the path from matching "pre-read". The base path `.../modules/spark/target/resolution-reader-spec` doesn't contain it either.

2. **Finding 1, bounded children** (`ResolutionReaderFifoSpec.scala:339-367`, `ResolutionReaderProbeMain.scala:86-101`).
   - The `partition` and `unlisted` modes use no Spark session.
   - They work from the fixture's default completion, built with the same arguments as `write`'s defaults (`ResolutionRunFixture.scala:160-167`) and without reading `runDir`. The control returning READ with `files=7` and CHECKED confirms the listed tasks match the written run.
   - The link and chain-of-links cases expect a clean exit, exit code 0, RUN_DIRECTORY_NOT_OPENED and `preread=true`.
   - Under mutation, the probe's directory open would block on a FIFO with no writer, and the bound would end the child. That matches the TERMINATED_AFTER_TERM results the owner reported.
   - The pins are path-specific. Each probe exercises only its own entry point, and the in-process test checks the two paths separately.

3. **Finding 2, parity** (FifoSpec :327-337, :369-378).
   - `fifoBehindParentLink` builds `parent-link -> fifo-parent/`, with `run` as a FIFO inside, and returns `parent-link/run`.
   - It runs in the driver, partition and unlisted modes, and each expects a clean exit with RUN_DIRECTORY_NOT_OPENED.
   - This matches JOBS.md "At the run directory itself" (`/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md:1969`): "a `runDir` whose parent is a link to a directory in which the final name is a FIFO", not strict by row (i) within the bound, with a clean exit. The `ResolutionGateFifoSpec` paragraph (:1979) says the same. The owner's correction of the line number from 1945 to 1969 is right.
   - `preread=true` holds because the pre-read follows the path (Nio :126-132).

4. **Children are bounded.** Every non-`full` mode gets `DriverLimit` of 30 s (:180), followed by `destroy`, a 5 s grace and then `destroyForcibly` on the process and its descendants (:142-155). Output is drained into memory with a cap and nothing is written to a log file. Every probe asserts CLEAN_EXIT and exit 0 (:194-195).

5. **Production is unchanged.** `readPartition` and `unlistedCheckWith` both call `openRunDirectory`, and there is no "MUTATION" text under `modules/spark/src`. I could not recompute hashes, so the values (ResolutionReader bee562d7… and the others), the empty `git diff --stat` and the 80/80 rerun rest on the orchestrator's verification in record 443.

6. **Test count.** I counted 1 new test in `ResolutionReaderSpec` (:218) and 3 in FifoSpec (:339, :347, :369). That is 76 + 4 = 80, matching the rerun.

### Findings (all owned by spark-engineer, for a later order)

1. **NIT (unsupported claim in the owner report).**
   - Record 443 item 2 says "Every REFUSED line, including `driver`'s, now carries `preread=<bool>`". That is false for `full` mode: `ResolutionReaderProbeMain.scala:79` emits `"result=REFUSED code=" + r.code.wire` with no `preread`.
   - Failure input: a future test that reads `preread` on a `full` probe gets `None`.
   - Impact: none today, because no test does that, and the probe header (:18) documents it correctly. Only the report text is inaccurate.

2. **NIT (stale doc).**
   - `ResolutionReaderProbeMain.scala:27-28` says "Both modes use the test-only accepted set and the production bounds". There are now four modes, and `partition` and `unlisted` use no acceptance set.
   - Impact: misleading to readers only.

3. **NIT (weak test, vacuous loop).**
   - At `ResolutionReaderSpec.scala:262`, `results(absent).foreach {...}` doesn't check the result count.
   - Failure input: if `readPartition` returned `Vector.empty` on a refused run directory, this part would pass with no assertions. The non-directory cases above it do assert the paths (:248).
   - Fix: add `assertResult(tasks.map(_.path))(results(absent).map(_.path))`.

4. **NIT (carried over, existing test).**
   - The original driver D3 test still uses `fresh("pre-read")` (`ResolutionReaderSpec.scala:182`).
   - Failure input: if any refusal detail ever included the path, the positive "pre-read" checks at :209 would pass for the wrong reason, and the negative checks at :214 would fail for the wrong reason.
   - The owner reported this risk. Renaming the directory, as was done for "executor-d3", removes it.

Note on the mutation evidence: in each mutated run, the first failing probe in a multi-probe test ended that test. So the chain-of-links child cases for `partition` and `unlisted` were never seen failing under a mutation. This is not a defect, because the single-link probe in the same test already discriminates. The mutation results themselves come only from the owner's report.

### Report contract

- STATUS: COMPLETE
- OWNER: code-reviewer
- WORK ORDER: 5A-CR-63, `/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/444-code-reviewer-spark-d3-pin-order.txt`. Build variant is sparkAnalytics, Scala 2.12 on `core212`. No build or Scala-boundary change is under review.
- FILES CREATED: none
- FILES MODIFIED: none
- COMMANDS RUN: none. Read, Grep and Glob only. One Glob from the repository root timed out and returned nothing. Every other search stayed inside `modules/spark/src`, `modules/hadoop/JOBS.md` and the record directory. I read nothing under target or the gold directory.
- TEST RESULTS: not run by the reviewer. I relied on record 443: the owner's `sbt check` exit 0 with sparkAnalytics at 177, and the orchestrator's `Resolution*` rerun of 80 succeeded, 0 failed. My static count, 80, matches.
- VALIDATION RESULTS: I checked by reading that the in-process and child tests pin the D3 pre-read on `readPartition` and `unlistedCheckWith`, that the parent-link case matches JOBS.md:1969, and that every child runs under a bound with forced kill. The production code contains no mutation.
- ASSUMPTIONS: hashes, the git diff state and the mutation runs are as reported in record 443. I did not recompute them because I have no hashing tool.
- RISKS: the swap race (residual 6) is still not reproduced. Coverage is local POSIX only (BH-S2). The mutation runs rest on the owner's report alone. Record 388 finding 3 (BC-S2-1) is still outside this order's scope.
- MANUAL ACTION REQUIRED: none
- BLOCKED-ON OWNER: none
- BLOCKED-ON EVIDENCE: none
- NEXT GATE: the orchestrator stores this report as record 444. NITs 1-4 can go to spark-engineer in a later order.

Files reviewed:
- `/home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderSpec.scala`
- `/home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderFifoSpec.scala`
- `/home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderProbeMain.scala`
- `/home/namkhanh/ScholarChain/modules/spark/src/main/scala/scholarchain/spark/ResolutionReader.scala`
- `/home/namkhanh/ScholarChain/modules/spark/src/main/scala/scholarchain/spark/ResolutionNio.scala`
- `/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md`