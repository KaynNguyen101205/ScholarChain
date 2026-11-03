# code-reviewer report 04: F6 repair (stored verbatim by the orchestrator)

Agent `abe72cd0d8cd182a3`, work order `07`. code-reviewer writes nothing; the orchestrator stores its report. Earlier reports, including `../09-code-reviewer-report-03-approve.md`, are unchanged.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B2-F6-REVIEW-1. A read-only review of the F6 repair and its regression tests. Build variant: modules/hadoop and tests/adversarial/hadoop, Scala 3 against core. The Scala boundary is untouched. Evidence directory: /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b2/ext/f6/

VERDICT: APPROVE

F6 is repaired, and the regression tests pin the repair. One LOW documentation finding (D1) and three residual risks remain; none blocks. This is not human acceptance, and I do not claim Phase 4 is complete.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only.

SCOPE AND OWNERSHIP
- gates/f3/f3-check.post.sha256 lists 196 paths: x3's 194 plus PostCommitWithdrawalSpec.scala and DblpPostCommitFailureAdversarialSpec.scala.
- Changed against x3:
  - JOBS.md, PipelineDriver.scala, PublicationGate.scala and LocalPipelineRunner.scala, all under modules/hadoop;
  - AdversarialPipelineChild.scala and HadoopTestWiringSpec.scala, under tests/adversarial/hadoop.
- Unchanged against x3: build.sbt, project/*, .scalafmt.conf, all modules/core/src/main entries, LocalRunSupervisor, PipelineBoundsSpec, PublicationGateSpec, the EXT-1 and EXT-2 specs, and DblpPublicationAdversarialSpec.
- Production code changed only under modules/hadoop. The tests/** changes are those test-engineer reported in 04. No core, build, dependency, hook or marker change appears in the snapshot.

VERIFICATION
All line citations are in /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PipelineDriver.scala unless another file is named.

1. Every unsuccessful path after the commit is withdrawn before `run` returns.
   - Gate refusal: `finalizeRun` returns `fail` (877-884). `prepared` turns that into Left, and `executeGuarded` sends it to `settle` (1149).
   - Non-fatal exception after the commit: caught by `prepared` (1093-1094), or by the outer catch (1128-1129), then sent to `settle`.
   - The watchdog `finally` block is wrapped in `quietly` (1125-1126).
   - Success-outcome write failure: caught in `succeed` (1170-1177), then sent to `settle`.
   - Failure-outcome write failure: `writeFailureOutcome` never throws (1043-1063), and it runs after `withdraw`.
   - Breach after the commit: becomes `Some(Stop(BOUND_EXCEEDED))` (1134-1144), then goes to `settle`.
   - `withdraw` (1195-1229) wraps each of its three side operations in its own catch, so it cannot throw.
   - The exception is fatal throwables, which NonFatal does not catch (D1 below).

2. Revocation keeps the bytes and reports truthfully.
   - `revokeRunCompletion` renames, and refuses when the revoked name already exists (PublicationGate.scala:403-409).
   - REVOKED is reported only when all three hold: the rename returned a path, `run-completion.json` is gone, and a fresh `openPairs` refuses (1208-1217).
   - Anything else is REVOCATION_FAILED, with `pairsPublished` true and the detail "revocation failed" (1218-1227).
   - Both states are written to `run-outcome.json` (line 1032), and the state is also in `PipelineResult` (line 1079).
   - PostCommitWithdrawalSpec:121-141 shows four things: the blocker's bytes at the revoked name are not overwritten; REVOCATION_FAILED is reported; `pairsPublished` is true; and once the fault is removed the fresh gate accepts, matching what the result said.

3. Success behavior is unchanged.
   - EXT-1: stage, joined final sample, refusal on the sticky breach flag, outcome bytes counted before the commit (851-879), and the outcome text written verbatim (1161-1169).
   - EXT-2: `StrictJson.array` is intact (PublicationGate.scala:273-277), and no `collect` or default fallback is left.
   - `writeAtomically` now checks the target before creating the temporary file (PublicationGate.scala:129-139). Its other callers, the manifest write (D:951) and `writeJobCompletion` (G:364), see the same exception, only raised earlier.

4. Exit codes match JOBS.md.
   - Exit codes and outcome classes are unchanged: FAILED 3, BOUND_EXCEEDED 4.
   - The new meaning of `pairsPublished` is stated in JOBS.md:283.
   - Existing consumers still hold: before a commit `pairsPublished` stays false, which keeps the EXT-1 breach test and the blocked-finalization test in DblpPublicationAdversarialSpec valid. f3 passed with hadoop 572.

5. JOBS.md:267-301 is accurate.
   - It covers the settle step, the five states, the final-state guarantee, and the concurrent-reader window as a bounded number of operations rather than a time bound. It claims no isolation.
   - It states the crash limits and that a failed revocation leaves the run exposed until a human acts.
   - It agrees with the commit-point and size-policy text at :247-265.
   - Exception: D1 below.

6. The tests are deterministic.
   - Faults are placed in J08's `succeeded` call. Tests use no sleep.
   - DblpPostCommitFailureAdversarialSpec runs each case in process and in a child JVM.
   - Case 3 tests a revocation that really fails: the revoked name is occupied, and `run-completion.json` stays in place.
   - Case 3 itself checks only that the reported state is consistent; the exact REVOCATION_FAILED state is pinned by PostCommitWithdrawalSpec:130.
   - Before the repair, raw/f1/f1-expose.out.txt shows 10 passed and 3 failed (lines 30, 32, 34, 40), and f1-expose.exit.txt reads `exit=1`. So the tests do fail on the unrepaired code.
   - HadoopTestWiringSpec lists the new spec (line 89).

7. The evidence matches the claims in 04 and 06.
   - Exit files: f1 `exit=1`; f2 `exit=0` (108 passed, 0 failed); f3 `exit=0`. The f3 markTestRun shows contractTests 541, core 1052, core212 1052, hadoop 572, sparkAnalytics 5, all Passed, then `[success] Total time: 95 s`.
   - final-runs-4/exits.txt: pre, export, real, fixture and post all exit 0.
   - The real and fixture runs both report SUCCEEDED, `run.completion=COMMITTED` and `pairs.published=true`, with budgets 38 and 5.
   - final-runs-4-verify.txt: 18 of 18 and 16 of 16 listed files verified, and no `.revoked` entry.
   - All four gates' `.diff.txt` files are empty, which means pre equals post under the hash protocol. I cannot recompute the SHA-256 values.

FINDING
D1. LOW (documentation). JOBS.md:269 says `settle` covers "any exception".
- The code catches only `NonFatal` (lines 1094, 1108, 1129, 1171, 1201, 1204, 1207). NonFatal excludes VirtualMachineError, LinkageError, InterruptedException and ControlThrowable.
- Failure scenario: an OutOfMemoryError after line 877 propagates out of `DblpPipeline.run` while `run-completion.json` is still committed.
- InterruptedException is practically unreachable there, because the watchdog thread was already joined in `finalizeRun`.
- The "Crashes" bullet (:298) covers JVM crash and SIGKILL, but not a fatal error thrown to an in-process caller.
- Owner: hadoop-engineer. Fix: say "any non-fatal exception" at :269, and add fatal JVM errors to the crash class at :298.

RESIDUAL RISKS (not defects)
- R1: `commitRunCompletion` (PublicationGate.scala:392-398) can throw after the target already exists. Hadoop's raw local rename falls back to copy-then-delete; if the delete fails, the target exists but the rename reports failure. The state then stays STAGED_NOT_COMMITTED, `settle` does not withdraw, and the result says `pairsPublished` false. This needs a failed same-directory renameTo, which is implausible on local POSIX. Optional hardening: decide the state from whether the target exists whenever the commit throws.
- R2: if the success `writeAtomically` fails after creating its temporary file (rename failure), `_run-outcome.json.tmp` keeps the SUCCEEDED text. The failure outcome then cannot be created and is reported as unwritten. JOBS.md:285 ("a refused write leaves no stray outcome text") is true only for refusals by the pre-check.
- R3, carried from ext/09: the withdrawal after a breach seen after the commit is not exercised end to end through the driver.

CARRIED ITEMS (unchanged)
- F5 (sub-second deadline tests), LOW.
- G1 and G2 remain open.
- The F2 limit: a file restored during J01 passes both checks.
- The concurrent-reader window and the crash exposure, as documented.
- The residues awaiting the human: /tmp/hadoop, the six repository-root trees, and the stray .pyc.

TEST RESULTS: none run by me. The f1, f2, f3 and final-runs-4 results were observed from their exit files and logs.
VALIDATION RESULTS: every item was checked against the cited lines. The archive in ext/11 was not opened.
ASSUMPTIONS: Hadoop raw local rename behaves as summarized in R1, from my knowledge of Hadoop 3, not checked against its source here.
RISKS: D1, R1 to R3, and the carried items.
MANUAL ACTION REQUIRED: human review. D1 is optional for hadoop-engineer.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator records dispositions and the archive, then stops for external review.
```
