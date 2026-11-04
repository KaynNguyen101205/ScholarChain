# 4E step 8: code-reviewer final review 01 (APPROVE, four LOW, three INFO) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator dispositions:**
- Finding 1 goes to test-engineer as bounded order `32`.
- Finding 3 goes to test-engineer as bounded order `32`.
- Finding 2 goes to hadoop-engineer as bounded order `31` (JOBS.md only).
- Finding 5 goes to hadoop-engineer as bounded order `31` (JOBS.md only).
- Finding 4: the `.gitignore` rule belongs to build-engineer and is outside the 4E closed list, so it is not done in 4E. It is carried as a staging instruction for the human: exclude `tests/contracts/tools/__pycache__/`. Deleting the file needs human approval.
- Finding 6: recorded. The SCHEMA_FAILURE invariant is not cited as evidence.
- Finding 7: carried into the handoff.
- After the repairs: rerun the demonstration comparisons against the regenerated expectations, then a short code-reviewer delta check.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4E-REVIEW-FINAL, step 8 of next-slice-4e/15 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/29-code-reviewer-final-order.txt). Read-only final review of the whole 4E delta. Focus: hadoop step 5 and the h2 repair (22, 23, 26, 27), test-engineer step 6 (24, 25), and the orchestrator's step 7 evidence (28 and tools/). Build variants as stated in the order: shared modules/core (core and core212), modules/hadoop (Scala 3 against core), and contractTests plus tests/adversarial (Scala 3, test-only). Steps 5 to 7 touched no core212 source.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only and have no Bash. Every result below comes from files I read, not from commands I ran.
TEST RESULTS: none run by me. The retained gate outputs I read:
- gates/h1, gates/h2 and gates/a1: each `*.exit.txt` reads `exit=0`.
- gates/h2/h2-check.out.txt:5659-5668 has 9 markTestRun "Passed" lines (contractTests 696, core 1451, core212 1451, hadoop 1175, sparkAnalytics 5, the rest 0), then `[success]`.
VALIDATION RESULTS:
- Hash brackets: the h1-check, a1-check, h2-check, raw/after and raw/demo `*.diff.txt` files are empty.
- Tree identity: JOBS.md has the same hash in h2-check pre and post, raw/demo post and raw-4e-delta.sha256 (b8af1ffd…). CandidateJoinJobs.scala and CandidatePipeline.scala have the same hashes in a1 post and h2. So the a1-to-h2 change was JOBS.md only, and step 7 ran on the h2 tree.
- Build files and modules/spark: build.sbt and the project/* hashes are identical in base.pre.sha256 and h2-check.post.sha256. The h2 snapshot has no modules/spark, storage, rag or services path, so nothing touches Spark, core212's consumers or the build.
- Closed list: the git status snapshot shows 25 modified tracked files plus docs/agents.md, matching 14 A-10 and 28. The 25 FAILED lines of sha256sum -c are exactly the closed list. In modules/core/src/test/resources/domain only README.md changed among existing files, so P2 holds: no existing golden or ID vector changed.
- PublicationGate.scala:51-54 and :534-538: one enum case and one branch. JOBS.md: an appended section only (numstat 236/0).
- HadoopTestWiringSpec.scala:106-115: list entries only.
- P3: raw/after/p3-compare.txt:148-150 reads compared files=262, problems=0; p3-compare.exit.txt reads exit=0. The masking in tools/compare-regression-runs.py matches what 28 says.
- Demonstrations:
  - raw/demo/exits.txt: every run exited 0.
  - compare-exits.txt: 4× exit=0.
  - compare-a-committed.txt: "0 difference(s); 1 interpreted counter reading(s) differ" (CandidateCapJob ACCEPTED, expected 24, actual 0).
  - c3-compare.txt: 766 lines, 0 differing outputs.
  - raw/demo/candidate-b/.../candidate-run-completion.json `recorded` holds all eight D4 values plus the JVM facts.
- Decisions as implemented:
  - P1: PairMapper emits only D×O pairs (CandidateJoinJobs.scala:208-243).
  - P2: CapReducer keeps a candidate only when neither side overflows, and counts WITHHELD_PAIR once, from the left scope (:752-761). Overflow records come from the hash-checked side input (:567-593). There is no top-k.
  - P3: no exclusion path.
  - P4 and every other refusal happen in beforeAnyWrite, before Files.createDirectories (CandidatePipeline.scala:2041-2093).
  - D4: a single loadConfig with the injected environment (:728-775). The recorded values go into both the manifest (:1869) and the completion (:1737).
  - J08: byte-identical (p3-compare, and CandidateCapAdversarialSpec:222-232).
- Memory and fail-closed checks:
  - PairReducer holds at most fragmentBound block IDs plus the first fragment's sides.
  - CapReducer is O(1) per subject plus an overflow map bounded by maxOverflowSubjects.
  - BlockKeyReducer is bounded by maxBlockBytes, and SubjectReducer by maxGroupBytes.
  - fromSides sorts block IDs (MatchCandidates.scala:1233), so the value order Hadoop delivers does not affect output.
  - The public gate applies the form rule and the strict outcome rule, and exposes only the consumer outputs (CandidatePublication.scala:524-543, 842-863, 1102-1120).
- Deviations in 23 (1-11) and the h2 decision in 27: I judge all acceptable.
  - 1 keeps the overflow records inside J06b's hash chain.
  - 2 and 3 are the strict "before any write" reading of 19. A refused run leaves no outcome file; it is reported through the result and stdout.
  - 4 stays within 64 counters.
  - 5 fails closed and its memory is bounded.
  - 6 and 7 are documented.
  - 8 mirrors Hadoop's Reducer.run, including resetBackupStore.
  - 9 and 11 are acceptable.
  - 10 is covered by step 6.
  - h2 (a): no code path increments J06b ACCEPTED (confirmed by grep), and JOBS.md:991 now says so. But see finding 2.
- Scope: I found nothing from Phase 5 (scores, thresholds, decisions), J09, AWS, EMR or Terraform. G1, G2 and G-4E-1 are stated as open in JOBS.md:1046-1049. The run (b) limitation and the "no scale or quality" statement are in 28:39-40.
ASSUMPTIONS:
- The docs/agent-runs/phase-04 records will be committed together with the 4E code, as earlier phases' records were.
- I relied on the retained copies under docs/agent-runs/phase-04/phase-4e/gates and raw/ as the observed outputs.
RISKS:
- RR-4E-1 (construction instead of resolution) remains.
- Everything shown on the candidate run is SYNTHETIC, plus a 10-work and 5-work real-sample logic check. Neither establishes scale, skew, recall or linkage quality.
- The ladder, oversize and P2 are not exercised on real data (run (b) limitation).
MANUAL ACTION REQUIRED: When staging the 4E commit, exclude tests/contracts/tools/__pycache__/ (finding 4), and commit docs/agent-runs/phase-04/phase-4e/tools/demo-{a,b}.conf with the tests, unless finding 1 is fixed first.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Human acceptance of 4E. The LOW findings can be fixed by bounded orders before the commit or carried explicitly.

VERDICT: APPROVE

FINDINGS

1. LOW: a tracked test reads its inputs from the human-owned evidence tree.
   - Where: /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/CandidateExpectationAdversarialSpec.scala:72-75, which resolves `docs/agent-runs/phase-04/phase-4e/tools/demo-a.conf` and `demo-b.conf`. It is the only test in tests/** or modules/** that reads a file under docs/agent-runs.
   - Failure input: a checkout or commit without docs/agent-runs/phase-04/phase-4e/ (untracked in the session snapshot), or any later edit or move of those records.
   - Impact: `sbt check` (the repository's definition of done) fails, or the recorded config SHA-256 in candidate-demo-{a,b}.expected.json stops matching. The pass/fail result of a test now depends on artifacts that docs/agents.md assigns to humans, not to test-engineer.
   - Owner: test-engineer.
   - Fix: put byte-identical copies under tests/adversarial/hadoop/expected/configs/, where p2-cap*.conf already live, and point the spec there. The bytes are identical, so the SHA-256 values (53135da6…, fedee463…) and both expectation files stay valid.

2. LOW: J06a's README counter ACCEPTED is undocumented. This is the same class of gap as h2 item 1.
   - Where: /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md:990 defines only EMITTED_PAIR and DUPLICATE for J06a. The zero-list paragraph (:993) omits ACCEPTED because the counter is incremented, and no driver invariant names it (:1003). The code increments it once per block-input line (/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidateJoinJobs.scala:197-198).
   - Failure input: a reader of the J06a job report.
   - Impact: the meaning of a reported counter is not stated. test-engineer had to treat it as interpreted ("block-input lines read (as INPUT)", candidate-demo-a.expected.json:46), so its value is never asserted.
   - Owner: hadoop-engineer (JOBS.md only).
   - Fix: add "`INPUT` = `ACCEPTED` = block-input lines" to the J06a row. Optionally add a driver invariant.

3. LOW: stale and unasserted interpreted counters in the step 6 expectations (carried from 28:26, disclosed).
   - Where: every candidate-*.expected.json in /home/namkhanh/ScholarChain/tests/adversarial/hadoop/expected/ still reads J06b ACCEPTED "published candidates (as KEPT)" (for example candidate-demo-a.expected.json:47), which contradicts JOBS.md:991. Also, CandidateExpectationAdversarialSpec.scala:189-196 checks only that interpreted counters are present, never their values.
   - Impact: the README counters that JOBS.md now states (the :993 zero list, J06b ACCEPTED = 0) are still classified as interpreted, so no test asserts their values. A regression in them would only be "measured".
   - Owner: test-engineer.
   - Fix: in a bounded rerun, set J06b ACCEPTED to 0 and move every counter whose value JOBS.md now states from interpretedCounters to the stated set. The stated set is value-asserted.

4. LOW: stale bytecode is not ignored and could be committed.
   - Where: /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc exists, and /home/namkhanh/ScholarChain/.gitignore has no __pycache__ or *.pyc rule. The pyc was compiled before the step 6 edit of candidate_expected.py.
   - Failure input: a broad `git add` of tests/contracts/tools during the 4E commit.
   - Impact: a stale, unreviewed binary artifact enters the repository. The gate hash and the delta list both filter `__pycache__`, so no gate would notice.
   - Owners: build-engineer (the .gitignore rule) and human or orchestrator (exclude from staging; deletion needs human approval).

5. INFO: the RR-4E-1 text does not mention link family and level.
   - Where: /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md:1067 (R-14) names only blockIds and exactGroupIds. A published link's `family` and `level` come from the fragment and are never checked against its `blockId`: not in the record (CandidateRecordContractSpec.scala:595-598) and not in the in-run merge (CandidatePublication.scala:976-1008).
   - Impact: consumers are not told that this residual exists.
   - Owner: hadoop-engineer.
   - Fix: add one clause to R-14.

6. INFO: the SCHEMA_FAILURE invariants can never fail.
   - Where: no Candidate* code path increments SCHEMA_FAILURE (grep finds only reads), and schema problems throw INTEGRITY `SCHEMA_FAILURE` instead. So "SCHEMA_FAILURE = 0" (CandidatePipeline.scala:285, 319, 363, 424, 459) holds trivially.
   - JOBS.md:993 describes this accurately. No action is required; I record it so the check is not cited as evidence.
   - Owner: hadoop-engineer (optional).

7. INFO: the 12 §9 run (b) expectation is unmet on the real samples (disclosed in 25 and 28).
   - On the real samples, run (b) does not exercise the oversize ladder or P2. Those are shown only on SYNTHETIC fixtures.
   - Owner: orchestrator, to carry into the 4E handoff as a stated limitation.
````
