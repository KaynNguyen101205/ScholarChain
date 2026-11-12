# Record 471: hadoop-engineer 5A-HE-A17 — A17 in modules/hadoop, plus NIT-3 (orders 464, 458): COMPLETE

Stored by the orchestrator. Order `464` (with `458`). modules/hadoop/** only.

**Orchestrator verification (observed):** JOBS.md c92ed0be…, DecisionRunGate 5676177c…, ResolutionPublication 46b7d458…, ResolutionPipeline 3d211edd…, CandidateSubjectJobs 7624e970…, CandidateBlockingV2SeamSpec 290dcf38…, DecisionRunFixture ded90843…, DecisionRunGateSpec 65ae0f49…, ResolutionAcceptanceSpec 96f96b32…, ResolutionPipelineSpec 45403031…; unchanged PublicationGate 604a6a63…, CandidatePublication 774cac59…, ResolutionAcceptance 680f1f50… (production accepted set still empty); `git diff --stat -- modules/hadoop` 10 files +508/−71 (diff `471-hadoop-a17.diff`, 833 lines); no untracked hadoop file; marker 2026-11-10 15:42:23 local (owner's second `sbt check` exit 0: contractTests 2176, core 2525, core212 2525, hadoop 2211, sparkAnalytics 177 per owner; first run failed only a SourceBoundsSpec kill-timing test in unchanged files, passing alone). Orchestrator rerun (DecisionRunGateSpec, ResolutionAcceptanceSpec, ResolutionPipelineSpec, CandidateBlockingV2SeamSpec, ResolutionGateSpec): "Tests: succeeded 127, failed 0", exit 0.

**Notes:** hadoop pinned b70802e6 (A17) as ordered; the policy is now 1637cd05 (A17b), whose changes the owner checked do not touch any clause this order implements; the pin literal is never compared with the file's hash — a final re-pin of all owners' literals goes with the last policy bytes. New human item: outside the six NIT-3 sites, task mappers decode main inputs with Hadoop `Text.toString` (replacing malformed bytes) with no strict read before some of them (e.g. J02 works/mentions/associations, J03 observations, J04 groups read by J05s) — not demonstrated as a policy-governed acceptance on a required strict-read path in this order; documented in JOBS.md and returned as a separate question. H-1 not applied to the candidate and identifier gates' own upstream re-opens (outside RR's scope). SourceBoundsSpec kill-timing can flake under load.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 5A-HE-A17, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/464-hadoop-a17-order.txt, with order 458 (NIT-3) folded in. Build: `hadoop` on `core` (Scala 3). I did not touch core or core212.

## Summary
All 7 order items are done, and `sbt check` passed on a second run. No test outside modules/hadoop failed. Every new behaviour test failed on the pre-fix code before passing on the fix.

**Policy hash changed during my run.** The order pins b70802e6…5d87, and that is the hash I measured at the start and pinned everywhere. While I worked, ER's parallel A17b wording pass (order 468, record 470) changed the working-tree policy to **1637cd05755e39c633e6b4dbe19ab8bfb592ca9166268859fbd461a8e99582e3**. That pass changes only lines 7, 486, 683 and 739 plus one added §12 line. I checked that the clauses this order implements are byte-for-byte unchanged in A17b: B-2 "Operational pre-scan" (:44), H-1 (:528), (g)/readers (:532), Q-3 and W-6 (:542), H-2 (:546), (am) (:739), and operational stops (:743). So my pins are one revision behind the working tree. I did not re-pin to 1637cd05 because the order names b70802e6. Your call whether to re-pin.

## Items
1. **Q-3.** `DecisionRunOutcomeRule` now refuses an outcome where two `jobs` elements share one `job` value, compared as equal strings over object elements that have a string `job`.
   - The check sits inside "reading strictly", before the value checks. Row (o) is `OUTCOME_RULE`, with detail "not a strict decision-run-outcome-v1 record: two jobs elements have the job value <name>".
   - Effects pinned in J11:
     - gate pass: S2, exactly [X-2] under the test-only set and [X-2, X-9] for the public run with the DRAFT file;
     - copy pass: `COPY_PASS_OUTCOME_NOT_ACCEPTED`;
     - U3: `UPSTREAM_CHANGED` with innerReason `DECISION_RUN_CHANGED`. Both copy pass and U3 are operational and `NOT_STAGED`.
   - JOBS.md "J10's outcome under D6 and D7" is now settled. I added no separate R9-analog check for J10: the rule already requires `COMMITTED` and `decisionPublished` true, so such a record fails anyway.
   - J11 confirmed: an R10 outcome fails (g) as `OUTCOME_NOT_READABLE` through the core codec. The existing `ResolutionGateSpec` test "(g): … R9 and R10 records … OUTCOME_NOT_READABLE" passed in this run, and core's `ResolutionRunOutcome` carries "R10: job names must be distinct".
2. **H-1.** In `openResolution`'s upstream step (shared with `openResolutionInRun`), a recorded `runDir` with a `.` or `..` name element is now refused `UPSTREAM_REFUSED` before any open, for all five roles. Detail: "<role>: the recorded runDir has a . or .. element, so this upstream is not opened (H-1)".
   - The element rule is one function, `ResolutionGate.hasDotElement`, which step 6a's `slotRunDirProblem` now also uses. Step 6a's behaviour is unchanged.
   - The BC-6 pin is replaced by a test per role. Each role's `runDir` points at a byte-identical copy of that upstream run. The plain path is accepted (the control). Four dotted forms are refused. For the four Hadoop-gated roles, a recording `FileSystem` shows no read under the copy.
   - For DECISION (java.nio), "no open" rests on code order plus the refusal; there is no seam to observe it.
   - JOBS.md "Upstreams, as implemented" is corrected, and the BC-6 behaviour is kept as history.
3. **W-6.** The recorded value is unchanged (true). The detail now reads "…threw <class> and gave no answer, so it validated nothing; resolutionPublished is recorded true only because publication is not excluded".
   - Coverage finding: the record 423 test throws from the encoding seam while the driver evaluates the check's arguments, which is before the gate is entered. Two tests are new:
     - a throw inside `openResolutionInRun` at step (b), after (a) has read the final name and matched the staged SHA. This uses the staged bytes themselves at the final name, from a first run with the same RunId under another run root (C1);
     - the "accepts it" branch (published true), which was untested before.
4. **W-5.** The code matches the B-2 "Operational pre-scan" clause, so this is JOBS.md wording only.
   - Binding reads gate values only, and the rules that read pre-scanned lines are evaluated in S4 only.
   - The only possible effects are `PRESCAN_LIMIT_EXCEEDED` and `PRECONDITION_FAILED`.
5. **Stale "R9/R10 not yet in the codec" line** is replaced: both rules are in the codec, and both vectors have `decodes: false`. The (g) table row is also corrected.
6. **Re-pin.** The `ResolutionAcceptanceSpec` literal and the JOBS.md mentions now read b70802e6…5d87. This literal is never compared with the file's hash, so it stays stale but passing after any later revision, including 1637cd05 now.
7. **Order 458 (NIT-3).** One site is fixed and five are documented as trusted internal-only; the table is in JOBS.md "ID-1".
   - **Fixed — N1, `CandidateSubjectJobs.scala:1096` (`SubjectReducer.loadVenues`).** These are another run's published J01/J02 `venues` bytes. The gate and the pre-scan only hash them, so no strict read came first.
   - Demonstrated input: `0xFF` as the first byte of a venue `name`, listed with its own SHA-256. Before the fix it decoded to U+FFFD, `Venue.read` accepted it, and the run committed. The test also asserts that the lenient text decodes as venue-v1.
   - Now it is decoded with `StrictUtf8.decode`, and malformed bytes give INTEGRITY `UPSTREAM_DECODE_FAILED` ("venues file is not well-formed UTF-8"). The control with valid `EF BF BD` at the same position still commits.
   - **Trusted internal-only, unchanged:**
     - N2 `CandidateBlockJobs.scala:210`: oversize keys, written by this run and SHA-listed from its own job completion;
     - N3 `CandidateJoinJobs.scala:596`: overflow set, rendered and hashed by this run's driver;
     - N4 `JobSupport.scala:229`: shuffle values of J01 and J03, each set from an encoded String;
     - N5 `JsonLinesInputFormat.scala:405` and N6 `DblpRecordInputFormat.scala:71`: this run's own Base64 plan in the job configuration.

FILES CREATED: none
FILES MODIFIED (sha256):
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md c92ed0be762b458ac806c14d35e2dd109f106f113ef288c3b30166b55b10515a
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionRunGate.scala 5676177c8342d06527f90c6f467cbd177f8e487cd0d978af032a25ed12ba3458
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPublication.scala 46b7d4585b2d0e5735565327129515dbdb848e2ea6d371ae5637312d8707ff6f
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPipeline.scala 3d211edd1321c69408786ccfe81ca4f3a7c16c6ecf5d3645e707e93de4fca2aa
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidateSubjectJobs.scala 7624e970758d1a0d7862f211756fdc2b603f6cb0690f86de8ad1394625e4516f
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/CandidateBlockingV2SeamSpec.scala 290dcf382bd56139cda1cc26da272ef93364eccc894acd97697116022d822baa
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/DecisionRunFixture.scala ded9084307c39b247794740a527abb4f79f506adc5670172b84b3eef1e04a0d8
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/DecisionRunGateSpec.scala 65ae0f49db371d65f7ba11d8260103352137271a9b610415ceec2f640b2bc12f
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionAcceptanceSpec.scala 96f96b320ad1d99b993dea06fbf319c9cd484371989cc9e2e09e2b5097b300a7
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionPipelineSpec.scala 454030312680974fa053910d1eeb80aacfec7728eea02d79272660719e854988
- `git diff --stat -- modules/hadoop`: 10 files, +508/−71, measured before I corrected the JOBS.md negative-control wording; not re-run since.

COMMANDS RUN:
- Read, Edit, sed, grep, git grep, git diff/status, sha256sum and `python3 -I -c` (read-only), all inside the repository.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` targeted testOnly runs, then the negative-control run, then `check` twice and an isolated `SourceBoundsSpec` rerun.
- **Disclosed deviations:**
  - An early `grep -rn` from modules/hadoop went into target directories and was moved to the background. I killed it by PID. My first `pkill -f` attempt matched and killed only my own shell, not the grep.
  - The targeted test runs piped sbt output through `grep` (stderr folded with `2>&1`).
  - Both `sbt check` runs ran without redirection, their output going to the harness task files. I waited on them with foreground loops and one background `while ps -p` waiter, which ended.
  - No scratchpad file was written. No sbt or waiter process is left (count 0).

TEST RESULTS:
- Targeted (fixed code):
  - DecisionRunGateSpec + ResolutionAcceptanceSpec: 39/39.
  - ResolutionPipelineSpec + CandidateBlockingV2SeamSpec + ResolutionGateSpec: 88/88. ResolutionPipelineSpec now has 37 tests: BC-6 removed; 2 H-1, 3 Q-3 and 2 W-6 tests added.
- Negative control, run once with all 4 mutations active, then reverted with hashes re-observed equal: 9 of 12 selected tests failed, as intended.
  - Failed: 2 DecisionRunGateSpec Q-3, 3 pipeline Q-3, the venue regression, both throwing-check tests (wording mutation) and the H-1 per-role test.
  - Passed: the H-1 element-rule test and 2 unrelated `-z` matches.
- `sbt check` run 1: exit 1. Only failure: hadoop `SourceBoundsSpec` "the per-job deadline … with kill states", `Vector(KillUnconfirmed) did not contain KillRequested` (SourceBoundsSpec.scala:142). It is a timing test of J02 in files I did not change, and it passed alone (13/13).
- `sbt check` run 2: exit 0, `[success] Total time: 744 s`. markTestRun:
  - contractTests 2176, Passed
  - core 2525, Passed
  - core212 2525, Passed
  - hadoop 2211, Passed (+10 from 2201)
  - sparkAnalytics 177, Passed
  - entityResolution, rag, services and storage: 0 tests each
- Marker `.claude/.last-test-run` written 2026-11-10T21:42:23Z, after my last edit.
- **Expected cross-module failures: none occurred.** No contractTests or sparkAnalytics test failed, as record 465 predicted.

VALIDATION RESULTS:
- Job contracts: J10 outcome rule, J11 upstream step (H-1), F7 detail (W-6) and the pre-scan statement (W-5) are documented in JOBS.md.
- Counters: no catalog change.
- Reject totals: J10/J11 are unchanged at 0 by construction. The J05s venue malformed-byte path is now INTEGRITY `UPSTREAM_DECODE_FAILED`, a counted typed failure, never a drop.
- Determinism: C1–C3 passed in check, and C1 is reused as the premise of the W-6 test.
- Provenance unchanged.
- Policy at the end of my run: 1637cd05… (not mine; see Summary).

ASSUMPTIONS:
- H-1 reuses `UPSTREAM_REFUSED` rather than a new code, consistent with the existing "not a local path" refusal.
- The J10 repeated-name check reads only object elements with a string `job`. Other `jobs` shapes stay writer statements.
- A throw from the run's `PolicyAcceptance` at step (b) is an acceptable stand-in for "a throw inside the gate". The gate's own reads catch every throw as a classified failure; only the Hadoop gates propagate non-IO exceptions, and they have no test seam.

RISKS:
- My pins are b70802e6, while the working-tree policy is now 1637cd05 (A17b).
- Outside NIT-3's six sites, task mappers decode main inputs with Hadoop `Text.toString`, which replaces malformed bytes. I found no strict read before some of them (for example the J02 works, mentions and associations, J03 observations and J04 groups read by J05s). Documented in JOBS.md and returned as a separate question; not changed.
- H-1 is not applied to the candidate and identifier gates' own upstream re-opens (`CandidatePublication.scala:865`, `PublicationGate.scala:1279`), which still normalize. Those gates are outside RR's scope.
- The SourceBoundsSpec kill-timing test can flake under load.
- The `ResolutionAcceptanceSpec` literal never bites on a revision change.

MANUAL ACTION REQUIRED:
- The orchestrator decides whether to re-pin hadoop to 1637cd05 (A17b).
- Route the `Text.toString` observation.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: entity-resolution-engineer consult on this change (Q-3, H-1, W-6 wording, W-5 reading, the NIT-3 table), then the spark and test-engineer orders, then one combined code-reviewer review.