# Record 443: spark-engineer 5A-SE-I3 — record 388 findings 1-2 (D3 pre-read pins on executor and (e) paths; parent-link FIFO parity): COMPLETE

Stored by the orchestrator. Order `440`. modules/spark/** test source only; sparkAnalytics on core212 (Scala 2.12).

**Orchestrator verification (observed):** test files ResolutionReaderSpec 68efaad5…, ResolutionReaderFifoSpec bd1d8e97…, ResolutionReaderProbeMain b7148501…; production unchanged after the reverted mutations — ResolutionReader bee562d7… (record 388 value), ResolutionNio 0db2d1b3…, ResolutionAcceptance 5298eff1…, GraphExportReader ab0ed072…; other tests unchanged (ResolutionAcceptanceSpec 912382ac…, ResolutionRunFixture 988b7afb…, SyntheticResolutionAcceptance 76f62dc3…); `git diff --stat -- modules/spark` empty; no "MUTATION" text under modules/spark/src (grep, target excluded); no sbt or probe process left; marker 2026-11-10 12:07:40 (owner's `sbt check` exit 0: sparkAnalytics 177, others unchanged per owner). Orchestrator rerun (`sbt "sparkAnalytics/testOnly scholarchain.spark.Resolution*"`): "Tests: succeeded 80, failed 0" (76 + 4), exit 0.

**Next:** code-reviewer order 444 (narrow review of the three test files).

## Owner report (verbatim)

I added the tests that record 388 findings 1 and 2 asked for, with no production change. `sbt check` exited 0, and sparkAnalytics went from 173 to 177 tests.

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: 5A-SE-I3 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/440-spark-d3-pin-order.txt). Build variant is sparkAnalytics, Scala 2.12 on `core212` only; I made no build change, and the compatibility requirement is unchanged. Policy pin 7c7b8abd… is DRAFT and untouched.

FILES CREATED: none

FILES MODIFIED (test source only; all untracked, as in record 382; SHA-256 after the gate):
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderSpec.scala — 68efaad52e440caefe63e5236f06de1ea44e7920c713029402d8c4ff0457aae5 (was ed81a0c4…)
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderFifoSpec.scala — bd1d8e9799847233f2c56c17a2eb8ab7665ebb04275853acebd1192521fe1890 (was d4aa9e39…)
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderProbeMain.scala — b7148501d800acd8175052d3fecf25c27a38f8d5233582130192e49c4bbe3312 (was 2035e5dd…)

Production files are unchanged after the temporary mutations were reverted:
- ResolutionReader.scala bee562d72615fc361f01efb445bf119f02a3df0a13bbacf9019ed00974e08aec
- ResolutionNio.scala 0db2d1b3…
- ResolutionAcceptance.scala 5298eff1…
- GraphExportReader.scala ab0ed072…
- Other test files unchanged: ResolutionAcceptanceSpec 912382ac…, ResolutionRunFixture 988b7afb…, SyntheticResolutionAcceptance 76f62dc3…
- `git diff --stat -- modules/spark` is empty.

What changed:
1. **Finding 1, in process.** New test in `ResolutionReaderSpec`: "D3 on the executor and (e) paths: readPartition and unlistedCheck called directly …".
   - It takes the run's own `listedTasks`.
   - Controls: the run directory, and a link to it. `readPartition` returns one `FileResult` per task with no failure, and `unlistedCheck` returns `Right(())`.
   - A regular file, a link to it, and a chain of two links. Every `FileResult` is RUN_DIRECTORY_NOT_OPENED with "pre-read" in the detail, and `unlistedCheck` is Left RUN_DIRECTORY_NOT_OPENED with "pre-read".
   - An absent run directory on both paths gives RUN_DIRECTORY_NOT_OPENED without "pre-read", because step (i) decides it.
2. **Finding 1, bounded child.** `ResolutionReaderProbeMain` gets two new modes with no Spark session, both on the fixture's default completion tasks, computed without reading `runDir`:
   - `partition` calls `readPartition` directly.
   - `unlisted` calls `unlistedCheck` directly.
   - Every REFUSED line, including `driver`'s, now carries `preread=<bool>`. Existing tests do not read that field.
   - New `ResolutionReaderFifoSpec` tests:
     - "child, partition and (e): the regular controls…" gives READ with files=7, and CHECKED.
     - "child, partition and (e): a link, or a chain of links, at the run directory to a FIFO…" gives RUN_DIRECTORY_NOT_OPENED with preread=true, and a clean exit, in both modes.
3. **Finding 2.** New `ResolutionReaderFifoSpec` test for a run directory at `<parent-link>/run`, where `parent-link` links to a directory in which `run` is a FIFO. It runs in the driver, partition and unlisted modes. Each gives RUN_DIRECTORY_NOT_OPENED with preread=true and a clean exit. This matches JOBS.md "At the run directory itself", which is line 1969 in the current JOBS.md (a9e33dc1…), not line 1945.

COMMANDS RUN (all `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -batch`):
- `sparkAnalytics/Test/scalafmt`, then `sparkAnalytics/testOnly ResolutionReaderSpec ResolutionReaderFifoSpec`
- The same testOnly under mutation A; the in-process D3 test alone (`-z`) under mutation A; the same testOnly under mutation B
- `check`, run in the background with no timeout wrapper; it finished in 545 s with exit 0
- `python3 -I` in-place replacements and one `sed -i` inside modules/spark (not checked by the Edit/Write guard), plus sha256sum, grep, ls, ps and git status/diff
- Process note: one early `find modules …` ran for about 2 minutes and went to the background. I killed it, and nothing is left running. No search left /home/namkhanh/ScholarChain, nothing was redirected to a file, nothing denied, nothing under the gold directory.

TEST RESULTS:
- Targeted run: 67 succeeded, 0 failed.
- `sbt check`: SBT_EXIT=0, all passed, format check passed, marker refreshed 2026-11-10 12:07:40.
  - contractTests 2176
  - core 2511
  - core212 2511
  - hadoop 2201
  - sparkAnalytics 177 (from 173: 1 in-process test and 3 FIFO tests)
  - entityResolution, rag, services and storage 0

VALIDATION RESULTS (the pins discriminate). Each mutation was a temporary change of one call to `Files.newDirectoryStream(runDir)` directly:
- **Mutation A, `readPartition`:** 3 tests failed.
  - In-process: "…/executor-d3-…/a-file did not contain pre-read".
  - `partition-rundir-link-fifo`: TERMINATED_AFTER_TERM (143).
  - `partition-parent-link-fifo`: TERMINATED_AFTER_TERM (143).
- **Mutation B, `unlistedCheckWith`:** 3 tests failed.
  - In-process: Refusal "NotDirectoryException … did not contain pre-read".
  - `unlisted-rundir-link-fifo`: TERMINATED_AFTER_TERM (143).
  - `unlisted-parent-link-fifo`: TERMINATED_AFTER_TERM (143).
  - The partition cases passed under B, so each pin is specific to its path.
- After each revert, ResolutionReader.scala hashed to bee562d7…, grep found no "MUTATION" text under modules/spark/src, and no probe JVM was left running.
- The first run of mutation A exposed a test weakness, which I fixed. The temporary directory was named "pre-read-executor", so a mutated detail that printed the path matched "pre-read". I renamed it "executor-d3"; the rerun under A then failed on the regular-file assertion.
- Invariants and output schema: unchanged. No new refusal code; production output is as in record 382; SYNTHETIC only.

ASSUMPTIONS:
- The work order's "temporarily make that path call `Files.newDirectoryStream(runDir)`" sanctions a reverted, hash-checked mutation of production source.
- The ResolutionNio comment at :50-53 is left unchanged ("tests only"); the new parent-link case now pins it.

RISKS:
- The swap race (residual 6) is still unreproduced.
- Local POSIX only (BH-S2).
- The existing D3 test in ResolutionReaderSpec still uses `fresh("pre-read")`. It is safe today only because production details use `describe(e)`, which prints no path.
- Record 388 finding 3 (BC-S2-1) is not in this order's scope.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer on the three changed test files. The orchestrator can verify the hashes above and rerun `sparkAnalytics/testOnly scholarchain.spark.Resolution*`.