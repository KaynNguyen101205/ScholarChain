# Record 425: code-reviewer 5A-CR-61 — hadoop I3b follow-up (record 423): APPROVE

Stored by the orchestrator. Order `424`. Read-only (Read, Grep inside modules/hadoop and the record directory); no command; tests from record 423 (orchestrator rerun 57/57); nothing under the held-out gold directory read.

**Orchestrator verification (observed, after the review):** ResolutionPipeline e17dca48…, DecisionRunGate d6e548b6…, ResolutionPipelineSpec bf205782…, JOBS.md a9e33dc1… unchanged.

**Verdict: APPROVE** — record 409 findings 1-5 and record 407 N-1..N-3 resolved; 2 NITs (hadoop-engineer): record 423's "only main caller" claim is inaccurate (two main callers: `openDecisionRun` delegates to it, and J11's gate calls) — annotated here, no artifact change; JOBS.md:1747 "before any job reads it" to align with ER W-1 when the policy pass lands. Hadoop I3 is accepted at review level.

## Reviewer report (verbatim)

VERDICT: APPROVE

I found nothing blocking. Record 409's findings 1-5 and record 407's N-1 to N-3 are resolved as the owner states. The only main-source behaviour change is the F7 detail text, and the recorded value is unchanged. The three new tests discriminate. JOBS.md now matches the code order. There are 2 NITs and both belong to hadoop-engineer. Neither needs a change before the next gate.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-61, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/424-code-reviewer-i3b-order.txt. Build variant: `hadoop` on `core` (Scala 3). core and core212 were not in scope, and record 423 says they are untouched.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read and Grep only, inside modules/hadoop and the phase-5a record directory, with no target directories. No shell, no sbt, no hash recomputation. Nothing under the held-out gold directory was read.
TEST RESULTS: I ran no tests. I relied on record 423: the orchestrator's rerun of `hadoop/testOnly ResolutionPipelineSpec StrictUtf8GateSpec` gave "Tests: succeeded 57, failed 0", and the owner's `sbt check` exited 0 with hadoop at 2201 (+3). My grep finds 31 `test(` entries in ResolutionPipelineSpec, which matches 31 = 28 + 3.

## Each finding checked against the code

1. **Finding 1 / N-1 (F7 detail when the check throws): resolved.**
   - ResolutionPipeline.scala:2531-2551 keeps the in-run check's result as `Either[Throwable, Boolean]`.
   - The value is `answer.fold(_ => true, identity)`. That gives the same mapping as before: true when the check accepts or throws, false when it refuses. BC-I3-8 is unchanged.
   - The text is "accepts it" when the check accepts, "refuses it" when it refuses, and "threw <class> and gave no answer, so publication is not excluded and resolutionPublished is recorded true" when it throws. The detail no longer says "accepts" after a throw.
   - The `NOT_STAGED` branch (:2522-2530) and `withdraw` (:2556-2587) are unchanged.
2. **The new F7 tests reach the path and discriminate.** They are at ResolutionPipelineSpec.scala:673-740.
   - **How the path is reached.** `betweenPasses` writes a foreign RRC at the final name. `commit()` (:2210-2212) then throws "refusing to replace". `afterDirectory` maps that throw to `RUN_PROTOCOL_FAILED` while the state is `StagedNotCommitted`, and `foreign` runs.
   - **What the shared helper asserts.** The staged SHA-256 is recorded, the foreign bytes are byte-identical, and `gateSynthetic` gives `OUTCOME_NOT_SUCCEEDED`.
   - **The throwing seam fires only in F7's check.** `seams.fileNameEncoding()` is called at :821, :1124, :1509 and :1911, all before `stage()` (:2204). It is also called at :2227 inside `inRunCheck`. Once the staged file exists, F7's check is the only caller, because `commit()` throws before the committed run's check at :2285.
   - **Control.** It uses `endsWith("... refuses it")` and published false.
   - **Throwing case.** It requires "threw java.lang.IllegalStateException and gave no answer", no "accepts" anywhere in the detail, and published true. Under the old wording it would fail, and the owner's negative control observed that failure.
3. **Finding 5 (direct repeated-mentionId regression): adequate.** The test is at ResolutionPipelineSpec.scala:493-545.
   - The gate pass and context are captured through seams that delegate to `ResolutionRules.evaluate` and `ResolutionModel.compute`.
   - It asserts the listing is exactly `Vector("X-7")`. `intercept[IllegalStateException]` on `ResolutionSeams.Production.computation` requires the message to contain "repeat a mentionId".
   - The unrepeated control computes the expected number of mentions.
   - If core's guard were removed, the intercept would fail.
4. **Finding 3 (`openDecisionRunWith` doc drift): resolved.**
   - The scaladoc at DecisionRunGate.scala:505-510 and JOBS.md:1743 now say that J11's public run reaches it through `ResolutionGateCalls.Production` (ResolutionPipeline.scala:307-308), that with GB and `sun.jnu.encoding` it behaves like `openDecisionRun`, and that only unit tests give other values.
   - The code at :501-517 matches that description.
5. **Finding 2 / N-2 / N-3 (JOBS.md :1786, :1800, :1802): resolved.**
   - The :1800 order matches `pipeline()` at ResolutionPipeline.scala:2230-2265 and `finalizeRun` at :2267-2300:
     1. manifest
     2. `betweenPasses`
     3. `copyPass`
     4. `computeStep`, which checks that the copy equals the gate pass's records (:1546-1562)
     5. the plan, with the `maxOutputLineBytes` check and the write to `resolution-input/part-00000` (:1638-1669)
     6. `runJob`, ending with the after-job sample (:1789-1791)
     7. `invariants`
     8. `writeCounts`
     9. the job completion
     10. U2
     11. `afterJob`
     12. U3
     13. stage, sample, render, commit, `afterCommit`, in-run check
   - :1786 and :1802 now say that the computation reads decision lines only from the verified copy and that the job reads only `resolution-input/`. That matches `newJob` (:1684).
   - I grepped for the old phrases ("Jobs read the staged copy", "jobs read only the verified copy", "No runner reaches it", "counts as accepted"). None are left.
6. **Finding 4 (stale (p)(2) and test counts): resolved.** The diff's "Bounded subprocess tests" paragraph now says (p)(2) is tested at gate level through `jobNames` (BC-I3-9) and that the FIFO case was not built. It also reads StrictUtf8GateSpec "24 tests in I2b; 26 since 5A-HE-I3" and ResolutionPipelineSpec "31 since 5A-HE-I3b, 28 in I3".
7. **No other behaviour change.** In the main sources under review, the only change is the detail text. DecisionRunGate's code at :501-517 is consistent with a scaladoc-only edit. The unchanged-file hashes are as the orchestrator observed in record 423.

## Findings

1. **NIT: one claim in the owner report is wrong; the artifacts are correct.**
   - Where: record 423, item 3, says `ResolutionGateCalls.Production` is `openDecisionRunWith`'s "only main caller (grep-observed)".
   - Failure input: grep in main finds two callers. They are DecisionRunGate.scala:503 (`openDecisionRun` delegates to it) and ResolutionPipeline.scala:308.
   - Impact: none on code or docs. Neither the scaladoc nor JOBS.md:1743 claims "only". The statement is wrong only as evidence in the report.
   - Owner: hadoop-engineer (report accuracy). The orchestrator can annotate the record. No artifact change is needed.
2. **NIT: one leftover phrase outside finding 2's lines.**
   - Where: JOBS.md:1747 ("The copy pass and the staged copy") says each copy is "read back from disk and hashed before any job reads it".
   - Failure input: in I3 no job reads the copy; the driver's computation does (ResolutionPipeline.scala:1550-1564).
   - Impact: the statement is still true, but only because no job reads the copy, and it repeats the policy wording that ER's W-1 will replace. No behaviour is affected.
   - Owner: hadoop-engineer. Optional, and best aligned with W-1 when the ER policy pass lands.

## Notes (not findings)
- The throwing test makes the throw happen while the arguments of the in-run check are being evaluated (`seams.fileNameEncoding()` at :2227), not inside the gate's own reads. Because the catch at :2536 is a generic `NonFatal`, the same mapping covers an exception from inside the gate.
- The `Right(true)` ("accepts it") branch under `STAGED_NOT_COMMITTED` is still untested. Reaching it needs a foreign file whose bytes equal the staged bytes. Nothing in this order required it.
- The scaladoc of `ResolutionGateCalls.Production` (ResolutionPipeline.scala:303) still lists `openDecisionRun`, while the code calls `openDecisionRunWith`. That text predates this order, and with GB and `sun.jnu.encoding` the two behave the same.

VALIDATION RESULTS: Every finding and claim above was checked against the cited file and line. The JOBS.md diff was compared with `pipeline`, `finalizeRun`, `computeStep`, `writePlan`, `runJob` and `foreign`.
ASSUMPTIONS:
- The hashes and test results in record 423 are as the orchestrator observed them.
- `DecisionRunGate.scala` differs from d692f797… only in scaladoc. I had no prior copy to diff against, so this rests on the owner's statement and the orchestrator's hash check.
- The spec helpers (`synthetic`, `failedWith`, `gateSynthetic`, `completionBytes`, `outcomeOf`) behave as their call sites suggest. They compile and pass according to record 423.
RISKS:
- BC-I3-8/W-6 and O-1/W-5 are still open with entity-resolution-engineer under D7.
- The other untested paths listed in record 404 are unchanged: `PRESCAN_LIMIT_EXCEEDED`, `MAX_OUTPUT_LINE_BYTES`, TIMED_OUT/kill, `REVOCATION_FAILED`, and the J11 child FIFO cases at `afterCommit`.
MANUAL ACTION REQUIRED: none from this review.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator stores this report and verifies that the four reviewed hashes have not changed (e17dca48…, d6e548b6…, bf205782…, a9e33dc1…). NIT 2 can wait for W-1. W-6 and W-5 go to entity-resolution-engineer's next policy pass.

Relevant files:
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPipeline.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionRunGate.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionPipelineSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/423-hadoop-i3-doc-followup-report.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/423-hadoop-jobs-i3b.diff