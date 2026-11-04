# 4E step 5 repair: hadoop-engineer report for 4E-HADOOP-R1 (gate h2 PASSED) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator checks, observed:**
- `modules/hadoop/target/4e/h2/h2-check.exit.txt` reads `exit=0`.
- `hashes/h2-check.diff.txt` is 0 bytes.
- 0 `*** FAILED ***` lines, and 9 markTestRun "Passed" lines.
- `git diff --numstat -- modules/hadoop`: JOBS.md 236/0 and PublicationGate.scala 11/1.
- No sbt or java process remained.

h2 is the last source-changing gate. Its snapshot (`9dcbf8da…`, 381 paths) is the tree that step 7 runs on.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4E-HADOOP-R1 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/26-hadoop-repair-order.txt), a bounded repair of step 5 for the two hadoop-engineer findings in 25-test-adversarial-report.md. Build variant: modules/hadoop, Scala 3 against core. No change to core, Spark, the build or any code.

DECISION FOR ITEM 1: (a), 0 is intended. I made no code change, so test-engineer's expectation files need no step 6 rerun for this.
- Why: J06b reads no record it could accept or reject. Every input line is either used or an INTEGRITY failure, and the run has no reject path. What J06b keeps is already counted twice, as KEPT and EMITTED_PAIR.
- Counting KEPT a third time under ACCEPTED would only duplicate those counters and change test-engineer's measured value.
- No J06b code path increments ACCEPTED, so its 0 holds by construction. No driver invariant reads it.
- JOBS.md now says this in the J06b counter row, including "Do not read it as KEPT".
- I did not originally document this choice; it was an omission in step 5's JOBS.md, now repaired.
- Separately, the JOBS.md README counter list for J06b was incomplete in the same way for other jobs, so I added one paragraph that names, per job, every README counter that is touched with 0 and never incremented. I checked the list against the increments in the Candidate* code.
- That paragraph also states that SCHEMA_FAILURE is 0 in every job, and that the driver checks it for every job.

ITEM 2, deviation 5. JOBS.md's J06a reducer row now states the exact comparison:
- The first fragment's two parsed sides are kept, and every later fragment's two parsed sides must equal them as parsed JSON trees.
- Equal means: the same keys in the same order; strings equal code unit by code unit; numbers equal as their exact written text; null, booleans and arrays equal element by element in order.
- Whitespace between tokens is not compared. Reordered keys, or a number written differently (1 against 1.0), count as different sides and give MEMBER_SUMMARY_MISMATCH. This fails closed.
- Honest fragments are equal because J05s writes every side once through CandidateSide.write, and it is copied into block-input as parsed values.
- It is not a streamed hash. That is the deviation from 12 §5.2.

DIFF SUMMARY: modules/hadoop/JOBS.md only, all inside my 4E section.
- `git diff --numstat` reads 236 0, against 234 0 after step 5, so this repair net-adds 2 lines and replaces two table rows in place (J06b counters, J06a reducer).
- The first 832 lines are byte-identical to HEAD (checked with diff).

FILES CREATED: none
FILES MODIFIED: /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md

COMMANDS RUN:
- grep over my Candidate* sources to list the README counter increments per job
- one python3 edit of JOBS.md, with assertions that the replaced text existed and the prefix was unchanged
- `diff` of the first 832 lines against HEAD
- `bash $G $D/hashes h2-check pre` (exit 0)
- `offline-sbt.sh check > $D/h2-check.out.txt; echo exit > $D/h2-check.exit.txt`. The tool moved it to the background after 180 s despite the foreground request. I waited for the completion notice and confirmed the exit file existed.
- `bash $G $D/hashes h2-check post` (exit 0), taken after the exit file existed
- `sha256sum -c base.pre.sha256 | grep -v ': OK$'`

TEST RESULTS (modules/hadoop/target/4e/h2/h2-check.out.txt; 0 "*** FAILED ***" lines):
- markTestRun: contractTests ran 696 tests: Passed
- markTestRun: core ran 1451 tests: Passed
- markTestRun: core212 ran 1451 tests: Passed
- markTestRun: entityResolution ran 0 tests: Passed
- markTestRun: hadoop ran 1175 tests: Passed
- markTestRun: rag ran 0 tests: Passed
- markTestRun: services ran 0 tests: Passed
- markTestRun: sparkAnalytics ran 5 tests: Passed
- markTestRun: storage ran 0 tests: Passed
- [success] Total time: 410 s

VALIDATION RESULTS:
- Exit file: modules/hadoop/target/4e/h2/h2-check.exit.txt reads `exit=0`.
- Hash bracket, in modules/hadoop/target/4e/h2/hashes:
  - pre h2-check: paths=381, pin-differences=3
  - post h2-check: paths=381, identical=yes, sha256-of-snapshot=9dcbf8daebf93dac5e4e641a2a879f1714c48270b8a0f1a333b1ea9b2403c6bd
  - h2-check.diff.txt is empty.
  - The 3 pin lines are the base.pin-4b1.txt three: core domain/README.md, HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala.
- sha256sum -c lines, every one reported:
  - Under modules/core/src/main/scala/scholarchain/config/: ConfigComponents.scala, ConfigFields.scala, ConfigModel.scala, ConfigProblem.scala: FAILED
  - Under modules/core/src/main/scala/scholarchain/domain/: Ids.scala, StableIds.scala: FAILED
  - Under modules/core/src/test/resources/config/: README.md, bad-types-v1.example.conf, blank-values-v1.example.conf, complete-v1.example.conf, missing-version.example.conf, secret-looking-v1.example.conf, wrong-version.example.conf: FAILED
  - modules/core/src/test/resources/domain/README.md: FAILED
  - Under modules/core/src/test/scala/scholarchain/config/: ConfigComponentSpec.scala, ConfigDefaultsSpec.scala, ConfigLoaderSpec.scala, ConfigTestSupport.scala: FAILED
  - modules/hadoop/JOBS.md: FAILED
  - modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala: FAILED
  - tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala: FAILED. This is the step 6 test-engineer list-entry edit, which is on the closed list. It is not mine.
  - Under tests/contracts/src/test/scala/scholarchain/contracts/: ConfigComponentContractSpec.scala, ConfigContractSpec.scala, ConfigEnvironmentContractSpec.scala, ConfigFixtures.scala: FAILED
  - sha256sum: WARNING: 25 computed checksums did NOT match. That is 24 after step 5, plus HadoopTestWiringSpec from step 6.

ASSUMPTIONS: Choosing (a) keeps test-engineer's expectation files valid, once their interpretedCounters reading of J06b ACCEPTED is corrected to 0. That correction belongs to test-engineer if the orchestrator wants it.
RISKS: none new. The key-order strictness remains fail-closed by design.
MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: step 7 (orchestrator demonstrations and P3 preservation), then step 8 code-reviewer.
````
