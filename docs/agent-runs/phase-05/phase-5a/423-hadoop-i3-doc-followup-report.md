# Record 423: hadoop-engineer 5A-HE-I3b — record 409 findings 1-5 and record 407 N-1..N-3: COMPLETE

Stored by the orchestrator. Order `410`. modules/hadoop/** only; core/core212 untouched.

**Orchestrator verification (observed):** ResolutionPipeline e17dca48… (was 46273bfa…), DecisionRunGate d6e548b6… (was d692f797…), ResolutionPipelineSpec bf205782…, JOBS.md a9e33dc1… (was 045d8269…; diff `423-hadoop-jobs-i3b.diff`, 63 lines); unchanged PublicationGate 604a6a63…, ResolutionAcceptance 680f1f50…, CandidatePublication 774cac59…, ResolutionPublication 1774ec19…, policy 7c7b8abd…; marker 2026-11-10 06:29:06 (owner's second `sbt check`, exit 0: contractTests 2026, core 2502, core212 2502, hadoop 2201, sparkAnalytics 173 per owner); no sbt process left. Orchestrator rerun (`sbt "hadoop/testOnly scholarchain.hadoop.ResolutionPipelineSpec scholarchain.hadoop.StrictUtf8GateSpec"`): "Tests: succeeded 57, failed 0" (31 + 26), exit 0.

**Process deviation (owner, disclosed):** the first `sbt check` ran with its output redirected to /dev/null (against the order); no file written; rerun without redirection gave the counts.

**Next:** code-reviewer order 424 (narrow re-review of this follow-up).

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 5A-HE-I3b, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/410-hadoop-i3-doc-followup-order.txt. Build variant: `hadoop` on `core` (Scala 3). I did not touch `core` or `core212`. Policy 7c7b8abd…eef6 (DRAFT) is unchanged (sha256 re-observed). Inputs: record 409, findings 1-5, and record 407, N-1 to N-3.

FILES CREATED: none

FILES MODIFIED (sha256 after the change):
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPipeline.scala, e17dca48e55edf8d4801df8b2f494653f1f85a103e0f00bb04ad3dab9b7fc251 (was 46273bfa…9d1c)
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionRunGate.scala, d6e548b67466bb18f802d6825881651727864c52f3eb6ae3b1adce73ec0705e2 (was d692f797…0146). Scaladoc only.
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionPipelineSpec.scala, bf2057827dcc24f1eb6cd77fd20c58144f03b30e5f344f7d4243277570a982d1
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md, a9e33dc12fe7bae1aa40571bee8f8b29b119a340ffd6be1c1a11c455b6c80539 (was 045d8269…4c1d)

CHANGES, ITEM BY ITEM:
1. Finding 1 / N-1, the F7 detail when the check throws.
   - Code: in `ResolutionPipeline` `foreign`, under `STAGED_NOT_COMMITTED`, the in-run check's result is now kept as an `Either[Throwable, Boolean]`. The recorded value is unchanged: a throw still gives `resolutionPublished` true (BC-I3-8).
   - The detail now ends "...the in-run check with the staged SHA-256 threw <exception class> and gave no answer, so publication is not excluded and resolutionPublished is recorded true". It no longer says "accepts". The text for an accepting or refusing check is unchanged.
   - JOBS.md states the current choice at the `settle` paragraph (:1803), noting that W-6 is open as an ER and hadoop settlement under D7. It is also stated in the I3 `settle` text (:1821) and in the BC-I3-8 entry (:1824).
   - Regression: the path is reachable with the existing seams, so two new tests were added.
     - `betweenPasses` writes a strict RRC of this run at the final name. The run stages, then the commit refuses to replace that file. The result is FAILED `RUN_PROTOCOL_FAILED` and `STAGED_NOT_COMMITTED`. The staged SHA-256 is recorded, the foreign bytes are untouched, and `openResolutionWith` refuses the run at (g) with `OUTCOME_NOT_SUCCEEDED`.
     - Control: with the check answering, the detail ends "refuses it" and published is false.
     - Throwing case: the `fileNameEncoding` seam throws once the staged file exists. After staging, F7's in-run check is that seam's only caller. The detail says "threw java.lang.IllegalStateException and gave no answer" and never "accepts", and published is true.
   - Negative control: I temporarily put "accepts it; " back into the throw text. The throwing test then failed (observed). I reverted the change and the hash was back to e17dca48…, observed.
2. Finding 2 / N-2, N-3, JOBS.md corrections.
   - :1786: the computation reads decision lines only from the read-back staged copy, checked equal to the gate pass's records. It reads upstream lines from the gate pass's pre-scan (U1, re-verified at U2 and U3). `ResearcherResolutionJob` reads only `resolution-input/part-00000`.
   - :1800: now gives the code order. Manifest; the `betweenPasses` seam; copy pass; computation; the plan, checked against `maxOutputLineBytes` and written to `resolution-input/part-00000`; the job, ending with the after-job sample; its counter invariants; the driver's `counts` part; `job-completion.json`; U2; then as before.
     - Note: the old text put the after-job sample after the counter invariants. In the code, the sample comes first, at the end of `runJob`.
   - :1802: "the computation reads decision lines only from the verified copy and the job reads only `resolution-input/`".
3. Finding 3, `openDecisionRunWith`.
   - DecisionRunGate.scala scaladoc and JOBS.md :1743 now say the following. Its behaviour with GB and `sun.jnu.encoding` equals `openDecisionRun`. J11's public run calls it in its gate pass through `ResolutionGateCalls.Production`, its only main caller (grep-observed). A lowered bound or another encoding value comes only from unit tests, directly or through `runWith`.
4. Finding 4.
   - The "Bounded subprocess tests" (p)(2) sentence now says (p)(2) has been tested at gate level since I3, through the test-only `jobNames` parameter (BC-I3-9). The cases are removed, link, directory, length and hash. The FIFO (child) case was not built.
   - The StrictUtf8GateSpec count now reads "24 tests in I2b; 26 since 5A-HE-I3". 26 is observed in this run's output.
   - The I3 Tests text now gives ResolutionPipelineSpec 31 (28 in I3) and describes the 3 new tests.
5. Finding 5 (optional), added as a direct regression.
   - A run cannot bring a repeated mentionId to the computation without bypassing X-7. A repeated mentionId is a shared (workId, position), which X-7 lists before computation. So the new test does the following:
     - It captures this chain's real gate pass and run context from a committed run through delegating `rules` and `computation` seams, which call the core functions.
     - It repeats one DBLP mention line and checks that `ResolutionRules.evaluate` lists `[X-7]`.
     - It then calls `ResolutionSeams.Production.computation` directly. That throws `IllegalStateException` ("repeat a mentionId"), and the unrepeated runs compute.
   - The driver's mapping of that throw stays covered by the existing simulated-throw test. This reasoning is stated in JOBS.md and in a spec comment.

No other behaviour change. Main-source changes are the F7 detail text, plus a scaladoc-only change to DecisionRunGate.

COMMANDS RUN:
- sha256sum, sed -n, grep and git status inside the repository (modules/hadoop, modules/core/src, build.sbt). Python `-I` was used for exact-match JOBS.md edits and for the temporary mutation and its revert.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/testOnly scholarchain.hadoop.ResolutionPipelineSpec"`: 31 succeeded, 0 failed.
- The negative control: `testOnly … -z "a throwing check"`: 1 failed, as intended, then reverted.
- `sbt … check`, twice; both exited 0.
  - Process deviation: the first run was started with its output redirected to /dev/null. That breaks the order's no-redirected-output rule, and it lost the counts. No file was written.
  - The harness moved that run to the background. A wait loop I started for it was also moved to the background. Both finished, exit 0, and no process is left (pgrep: 0).
  - I then ran `sbt check` a second time with no redirection, in the background through the harness (its output went to the harness task file). That second run gives the counts below.
- No search from `/` or `/home`. Nothing under the held-out gold directory was read. No scratchpad files.

TEST RESULTS (second `sbt check`, exit 0, 586 s):
- markTestRun: contractTests 2026 Passed, core 2502 Passed, core212 2502 Passed, entityResolution 0, hadoop 2201 Passed (+3 from 2198), rag 0, services 0, sparkAnalytics 173 Passed, storage 0.
- Within hadoop: ResolutionPipelineSpec 31 and StrictUtf8GateSpec 26.
- No FAILED or CANCELED lines in the output.

VALIDATION RESULTS:
- Job contracts: J11's order, its counter invariants and the `counts` write are now documented in code order.
- Counters: the J11 counter catalog is unchanged.
- Reject totals: J11 still has no reject output; the total is 0 by construction (unchanged).
- Determinism: the C1, C2 and C3 tests passed in this `sbt check`.

ASSUMPTIONS:
- The detail wording for the throw is my choice. ER's W-6 may later change the recorded value; the detail would then need to follow.

RISKS:
- BC-I3-8/W-6 is still open. The value stays true until ER and hadoop settle it.
- Other paths listed as untested in record 404 are unchanged: PRESCAN_LIMIT_EXCEEDED, MAX_OUTPUT_LINE_BYTES, TIMED_OUT/kill, REVOCATION_FAILED, and the J11 child FIFO cases at afterCommit.
- The STAGED_NOT_COMMITTED F7 path is now tested in process. O-1/W-5 is unchanged.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer on this follow-up, with the orchestrator verifying the hashes above. W-6 and W-5 stay with entity-resolution-engineer's next policy pass.