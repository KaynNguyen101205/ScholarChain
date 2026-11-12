# Record 409: code-reviewer 5A-CR-58 — hadoop I3 (record 404): APPROVE

Stored by the orchestrator. Order `406`. Read-only (Read, Grep, Glob inside modules/ and the record directory; two Globs timed out, files read by path); no command; hashes and tests from record 404 (orchestrator-observed); nothing under the held-out gold directory read.

**Orchestrator verification (observed, after the review):** JOBS.md 045d8269…, ResolutionPipeline 46273bfa…, DecisionRunGate d692f797…, CandidatePublication 774cac59…, ResolutionPublication 1774ec19… unchanged.

**Verdict: APPROVE** — 0 blocking, 1 LOW (F7 detail says "accepts" when the in-run check threw), 4 NIT (stale JOBS.md text at :1786/:1800/:1802; `openDecisionRunWith` "no runner reaches it" drift; stale (p)(2)/test-count text; repeated-mentionId stop covered by a simulated throw) — all hadoop-engineer, doc/detail only (order 410). O-1/W-5 and BC-I3-8/W-6 held with the policy wording items.

## Reviewer report (verbatim)

VERDICT: APPROVE

I found nothing blocking. There is 1 LOW and 4 NITs, and every one belongs to hadoop-engineer. Two items from the ER consult (BC-I3-8/W-6 and O-1/W-5) are already routed and need no code change from this review.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-58, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/406-code-reviewer-i3-order.txt. Build variant: `hadoop` on `core` (Scala 3). core and core212 were not reviewed for change; record 404 says they are unchanged.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read, Grep and Glob only, inside modules/ and the phase-5a record directory, with target directories excluded. Two Globs over modules/hadoop/src timed out, so I read files by their known paths instead. I ran no sbt and no shell, and recomputed no hashes. Nothing under the held-out gold directory, and no packet, label or return file, was read.
TEST RESULTS: I ran no tests. I relied on record 404: the owner's `sbt check` exited 0 with hadoop at 2198 (+37), and the orchestrator's targeted rerun gave "Tests: succeeded 168, failed 0". The new test counts match the code: ResolutionPipelineSpec has 28 tests, ResolutionRunnerSpec 6, StrictUtf8GateSpec +2 and ResolutionGateFifoSpec +1, which totals 37.

## What I checked and found correct

1. **F-17: only Production is reachable.**
   - `ResolutionPipeline.run` always builds `ResolutionRun(params, ResolutionAcceptance.Production, ResolutionSeams.Production)` (ResolutionPipeline.scala:592-593). `runWith` is `private[hadoop]` (:596). `ResolutionSeams` and `ResolutionGateCalls` are `private[hadoop]` (:273, :330).
   - In main, `runWith` has no caller. `openResolutionWith` is called only by `openResolution`, with Production (ResolutionPublication.scala:215).
   - `Production.acceptedSha256s` is an immutable empty `Set` (ResolutionAcceptance.scala:37-38).
   - hadoop main reads no environment variable at all (grep for getenv, sys.env and sys.props found nothing). The only system properties it reads are `java.specification.version` and `sun.jnu.encoding`.
   - Step 8a compares by reference: `acceptance ne ResolutionAcceptance.Production` (:1282).
   - The runner is test-only. `LocalResolutionChild` calls the public `run` (LocalResolutionRunner.scala:183), and the parser rejects every unlisted flag (:111).
   - Regressions 2, 3, 4 and 6 genuinely discriminate:
     - Regressions 2 and 3: the same stand-in input commits under `runWith(…, SyntheticPolicyAcceptance)` (control) and is refused with exactly `[X-9]` through the public `run`, both in process and in a child JVM.
     - Regression 6: under the seam the run is refused at 8a, while under Production the same input lists `[X-9]`.
     - Regression 4: a configuration with an extra member gives `CONFIG_UNREADABLE`.
   - The env-var and system-property cases can only show that the names they set are ignored. The general guarantee comes from the structure above plus the main-class `PolicyAcceptance` scan in ResolutionAcceptanceSpec.

2. **Driver obligations.**
   - (a): each gate is called with its own entry's directory, RunId and snapshot. The candidate gate runs only when `boundDecision` holds and the candidate slot has exactly one entry. The identifier, J01 and J02 gates run only when `binding(pass).candidate` holds. A candidate or identifier result naming another RunId or snapshot is dropped (:1149-1220). Tests at ResolutionPipelineSpec:368-433; the owner's negative control on this guard was observed failing.
   - (b): the computation runs only after `rulesStep` gives an empty listing (:1263-1291, :2230-2265). `ResolutionInvariants.evaluate` is called only in `afterJob` (:2118). The counting-seam test (:437-457) covers X-4 and X-9.
   - (c), S4 throw: the `rules` seam and the `boundRuns` throw sit inside `beforeDirectory`'s NonFatal catch and give `PRECONDITION_FAILED` with no run directory (:1326-1358).
   - (c), computation throw: any throw from the computation, including core's repeated-mentionId `IllegalStateException` (ResolutionModel.scala:294-295), gives FAILED `RUN_PROTOCOL_FAILED`, `NOT_STAGED`, no X-ID (:1563-1574).
   - (c), completion-encoder refusal: a Left or an exception gives `COMPLETION_ENCODE_REFUSED`, and only after X-15 and X-10 have been ruled out (:2159-2185).
   - (d): decision lines are split at LF only by the gate.

3. **D1 step 6a runs before any gate call.** `checkSlotRunDirs` runs before `FileSystem.get` and before `gatePassStep` (:1335). It checks every entry of all five slots, as strings only (:617-628, :896-906). Tests cover each slot with a relative, `.`, `..` and NUL runDir, two decision entries, and a cwd-relative path. Each asserts zero recorded gate calls, no binding state, no pre-run counts and no run root.

4. **Copy pass, F7, pre-staging bounds, settle and REVOKED.** All match JOBS.md:1747-1757 and :1800-1803.
   - Copy pass: the visitor decides `COMPLETION_CHANGED` before the outcome is read. For each file the order is read, then copy (`CREATE_NEW`), then read-back SHA against the gate pass's Dc. Row mapping is at :1524-1531.
   - `openDecisionRunWith` is now `openDecisionRunVisiting(…, Every)`, so the gate keeps one implementation (DecisionRunGate.scala:508-514).
   - F7 under `NOT_STAGED` reports published false (:2521-2530).
   - Withdrawal reports `REVOKED` only when the move succeeded, the final name is gone and the in-run check refuses (:2547-2577).
   - Each of the three bounds is tested at exactly the bound and one byte over.
   - Six `afterCommit` codes each end `REVOKED`.

5. **J11 determinism and job contract.**
   - The mapper's key is the whole line and the reducer writes each line once per occurrence. The plan file is built in model order. C1 and C2 (another run root plus a 256-byte split) compare artifacts and completion byte for byte; C3 compares multisets for reducer counts 1 and 4.
   - The counter catalog and invariants (:357-383, :1797-1828) match the "J11 counters" text in the diff.

6. **Record 397 findings and record 396 BC-6.**
   - Finding 1 is fixed. `openLines` (CandidatePublication.scala:1016-1033) closes the readers it already opened. The regressions use a tracking FileSystem with a non-vacuity check that the earlier reader was opened (StrictUtf8GateSpec:660-720).
   - Finding 2: the parent-link FIFO case is added (ResolutionGateFifoSpec:151-170).
   - Finding 3: the D10 caller list is corrected (JOBS.md:2017).
   - NIT 5: stated in the (e) text.
   - BC-1 and BC-2: the upstream table now gives the sorted order and the precise wording.
   - BC-6 pin: the test sits at ResolutionPipelineSpec:849-890. Only the I2b text about the four Hadoop-gated roles was corrected, and the hashes record 404 lists for main sources are consistent with no behaviour change.

7. **No change to J01-J10 valid input or to frozen contracts.**
   - `openCandidateEvidence`/`openCandidate` and `openIdentifierEvidence` now delegate to the new `*Outcome` variants with the same rule chain (CandidatePublication.scala:674-713, :1350-1397).
   - `jobNames` defaults to `ResolutionJobNames.All`, and `openResolutionWith` hard-codes it (ResolutionPublication.scala:242).
   - ER's unverified assumption holds: both upstream gates parse their outcome with `WireJson.parse` (CandidatePublication.scala:1311, IdentifierPublication.scala:453), so `recordedCounter` reads text the gate has already accepted.

## Findings

1. **LOW: misleading runtime claim (consult N-1).**
   - Where: ResolutionPipeline.scala:2532-2539.
   - Failure input: a run in `STAGED_NOT_COMMITTED` (for example, the commit rename threw) where a completion sits at the final name and `inRunCheck()` throws a non-fatal exception, for instance an `IOException` during its reads.
   - Effect: `accepts` becomes true (BC-I3-8), and the outcome's `detail` says "the in-run check with the staged SHA-256 accepts it". The check gave no answer, so `run-outcome.json` records something that did not happen. No reader result changes, because (g) refuses every outcome that is not SUCCEEDED, and the path is untested.
   - Fix: when the check throws, say so in the detail and name the exception class.
   - Owner: hadoop-engineer for the detail text. Whether the value stays true is the W-6 decision for entity-resolution-engineer and hadoop-engineer under D7, not this review.

2. **NIT: stale contract text (consult N-2 and N-3, confirmed).**
   - JOBS.md:1786: "Jobs read the staged copy and the gated upstream files" is no longer true. In I3 the driver's computation reads them, and the job reads only `resolution-input/`.
   - JOBS.md:1800: the "Order after the run directory exists" list leaves out the computation, the plan write to `resolution-input/part-00000`, the job's counter invariants and the `counts` write. The code order is at ResolutionPipeline.scala:2230-2265.
   - JOBS.md:1802: "because the jobs read only the verified copy" has the same staleness.
   - Owner: hadoop-engineer.

3. **NIT: doc drift on `openDecisionRunWith`.**
   - DecisionRunGate.scala:505-506 says "Unit tests only: no runner reaches it", and JOBS.md:1743 says "No runner reaches it".
   - Since I3 the production gate-pass value calls it on the public `run` path (ResolutionPipeline.scala:307-308, with GB and `sun.jnu.encoding`). The behaviour equals `openDecisionRun`; only the statement is wrong.
   - Owner: hadoop-engineer.

4. **NIT: stale test status in the "Bounded subprocess tests" paragraph (JOBS.md, @@ -1954 hunk context).**
   - It still says step (p)(2) "is tested when the computation order adds an earlier internal job … a FIFO (child)".
   - In I3, (p)(2) runs at gate level through the `jobNames` override (ResolutionPipelineSpec:815-845), and the FIFO case was not built. The I3 section says this, but this paragraph contradicts it.
   - The I2b ID-1 paragraph also still says "StrictUtf8GateSpec (24 tests)" next to the two tests added in I3.
   - Owner: hadoop-engineer.

5. **NIT: the repeated-mentionId stop is covered by a simulated throw.**
   - ResolutionPipelineSpec:473-491 uses a `computation` seam that throws, not core's real guard.
   - The guarantee holds structurally: the catch is generic NonFatal around `seams.computation`, which defaults to `ResolutionModel.compute`, and the core throw is `IllegalStateException`.
   - No change is required. Optionally, a direct regression could call the production seam with bound runs that repeat a mentionId.
   - Owner: hadoop-engineer.

## ER consult inputs (record 407)
- **O-1:** confirmed at ResolutionPipeline.scala:1149-1219. `candidateRead`, `identifierRead` and `sourceRead` pre-scan each run as soon as its gate accepts it, before that run's own binding is decided. No rule result is affected, but the pre-scan bound or the BC-I3-3 stop can turn an X-2 listing into an operational stop. Resolve by W-5 (entity-resolution-engineer, next policy pass) or by moving the pre-scan after binding (hadoop-engineer). Neither blocks.
- **BC-I3-1 to BC-I3-7 and BC-I3-9:** I agree with ER's classification. The code matches each stated choice (:1846-1942 for U2 and U3 with null `innerReason`, :643-684 for counters, :961-980 for the BC-I3-3 exception).

VALIDATION RESULTS: Every finding above was checked against the file and line cited. The test names and counts in record 404 match the specs.
ASSUMPTIONS:
- The hashes and test results in record 404 are as the orchestrator observed them.
- `ResolutionChainFixture` and `PipelineTestSupport` behave as their names and call sites suggest; I did not read them.
RISKS:
- The untested paths record 404 lists: `PRESCAN_LIMIT_EXCEEDED`, `MAX_OUTPUT_LINE_BYTES`, TIMED_OUT/kill, `REVOCATION_FAILED`, `STAGED_NOT_COMMITTED`/F7 including BC-I3-8, and the J11-side child FIFO cases at `afterCommit`.
- The pre-scan opens Hadoop-gated upstream files through Hadoop's raw local FileSystem with no deadline before the run directory exists. A file swapped for a FIFO after the gate could block. That is outside "Supported input", and the J01-J09 gates share the same exposure.
- H-1 and H-2 are still open.
MANUAL ACTION REQUIRED: none from this review. W-6 (BC-I3-8) and W-1 to W-8 go to an ER policy-pass work order.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator stores this report. Findings 1-5 go to hadoop-engineer in a later order (doc and detail only, no behaviour change). W-6 and W-5 go to entity-resolution-engineer's next policy pass. Then the H-1 decision.

Relevant files:
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPipeline.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionRunGate.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidatePublication.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPublication.scala
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionPipelineSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionRunnerSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/LocalResolutionRunner.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/StrictUtf8GateSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionGateFifoSpec.scala