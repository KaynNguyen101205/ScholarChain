# test-engineer report, 4C-TEST-TALLY-1 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4C-TEST-TALLY-1 (25-test-engineer-tally-order.txt), done exactly as written. It adds positive and negative tests that pin the M2 ruling (24) on REPEATED_ASSOCIATION_TARGET, then runs the a2-tally gate, final-check-2 and the P1 check. Build variant: tests/adversarial/hadoop in the hadoop Test configuration, Scala 3, against core.

Outcome: the job already counts the tally exactly as ruled. All 9 new tests pass, so no exposing failure was found and there is no defect to route. a2-tally and final-check-2 both ended `exit=0`, with identical hash brackets. P1 shows only the 10 expected non-OK lines.

FILES CREATED:
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SourceTallyAdversarialSpec.scala (9 tests)

FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala, list entries only. The previous last entry gained a trailing comma, and this entry was added:
  `"SourceTallyAdversarialSpec" -> "SourceTallyAdversarialSpec.tasty"`
- No other file was changed. modules/** and tests/contracts/** were not touched.

TESTS ADDED. Each test is a separate real J02 run through SourcePipeline.run on synthetic input labelled "Synthetic Tally …", read through openSource. A nonzero value is asserted as exactly one field-tallies line `{"tally":"REPEATED_ASSOCIATION_TARGET","count":N}`. A zero value is asserted as the tally being absent from field-tallies (11 M4 a: only nonzero totals are written).

| # | Case | Value asserted | Other checks |
|---|---|---|---|
| 1 | Fires: I7700000001 twice in one `authorships[0].institutions` | count 1 | 2 MENTION_INSTITUTION associations at `authorships[0].institutions[0]` and `[1]`, sourceIndex 0 and 1, one toId, two distinct associationIds |
| 2 | Fires: the same institution three times | count 2 | 3 associations at `[0]`, `[1]`, `[2]` |
| 3 | Fires: URL and bare spelling of one institution (same normalized ID) | count 1 | both toIds are `openalex:I7700000001` |
| 4 | Fires: T7700000001 twice in `topics` | count 1 | WORK_TOPIC at `topics[0]` and `topics[1]`, sourceIndex 0 and 1 |
| 5 | Fires: topics T1, T2, T1, T2, T1 | count 3 (n − 1 per target) | 5 WORK_TOPIC associations |
| 6 | Does not fire: primary_topic equal to topics[0] | absent (0) | WORK_PRIMARY_TOPIC at `primary_topic`, WORK_TOPIC at `topics[0]` and `[1]`; T1 targeted twice |
| 7 | Does not fire: the same institution under two authorships | absent (0) | associations at `authorships[0].institutions[0]` and `authorships[1].institutions[0]`, two distinct fromIds |
| 8 | Does not fire: repeated `fixture-openalex:I9` and `fixture-openalex:T9`, which do not normalize | absent (0) | no associations; INSTITUTION_ID_NOT_NORMALIZED 2 and TOPIC_ID_NOT_NORMALIZED 2 |
| 9 | Not across works: two works, each repeating I1 once | count 2, not 3 | 4 associations |

COMMANDS RUN (repository root, one sbt at a time, offline Java 17 wrapper):
- Development logs in modules/hadoop/target/a2-logs/:
  - dev-01-tally.txt: the new spec plus HadoopTestWiringSpec, exit 0, 17 passed.
  - dev-02-fmtcheck.txt: `hadoop/Test/scalafmtCheck`, exit 0.
- a2-tally, exactly as ordered: `gate-hash.sh … a2-tally pre`; `offline-sbt.sh "hadoop/testOnly scholarchain.adversarial.hadoop.SourceTallyAdversarialSpec scholarchain.adversarial.hadoop.HadoopTestWiringSpec" > modules/hadoop/target/a2-tally.out.txt 2>&1; echo "exit=$?" > modules/hadoop/target/a2-tally.exit.txt`; `gate-hash.sh … a2-tally post`.
- final-check-2: the same pattern with `check`, writing modules/hadoop/target/final-check-2.out.txt and final-check-2.exit.txt.
- P1: `sha256sum -c docs/agent-runs/phase-04/phase-4c/base.pre.sha256 > modules/hadoop/target/a2-logs/p1-check.txt`.
- `ls -d /tmp/hadoop` before and after each gate.
- No Python was run.

TEST RESULTS:
- **a2-tally:**
  - Exit file modules/hadoop/target/a2-tally.exit.txt contains `exit=0`, SHA-256 19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061.
  - 2 suites completed, 0 aborted; 17 succeeded, 0 failed. That is SourceTallyAdversarialSpec 9 plus HadoopTestWiringSpec 8.
  - out.txt SHA-256 0d8c6ce97776ff902d843721a837694454d3909195c9a4311a392f9ff88e5cc2.
- **final-check-2:**
  - Exit file modules/hadoop/target/final-check-2.exit.txt contains `exit=0`, SHA-256 19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061.
  - out.txt SHA-256 2531207848f2e71041f8afd75f6735e7bd05f719ded63a7928b658a85d6b2c4d.
  - Every markTestRun line:
    - `markTestRun: contractTests ran 583 tests: Passed`
    - `markTestRun: core ran 1157 tests: Passed`
    - `markTestRun: core212 ran 1157 tests: Passed`
    - `markTestRun: entityResolution ran 0 tests: Passed`
    - `markTestRun: hadoop ran 792 tests: Passed`
    - `markTestRun: rag ran 0 tests: Passed`
    - `markTestRun: services ran 0 tests: Passed`
    - `markTestRun: sparkAnalytics ran 5 tests: Passed`
    - `markTestRun: storage ran 0 tests: Passed`
  - hadoop 792 = 708 from j1-check + 75 from a1 + 9 new.
  - `checkScalaBoundary: 9 projects, 27 classpaths, clean`.
- Failures and owners: none.

VALIDATION RESULTS:
- **a2-tally hash:** `pre a2-tally paths=244 pin-differences=3`, then `post a2-tally paths=244 identical=yes sha256-of-snapshot=e5def1b2e543ffa3822f6ec7e89c1bad5adc13e0cb9c728ad1ad18387b01e778`. a2-tally.diff.txt is 0 bytes.
- **final-check-2 hash:** `pre final-check-2 paths=244 pin-differences=3`, then `post final-check-2 paths=244 identical=yes sha256-of-snapshot=e5def1b2e543ffa3822f6ec7e89c1bad5adc13e0cb9c728ad1ad18387b01e778`. final-check-2.diff.txt is 0 bytes.
- **Pin report (both gates):** 3 differences:
  - domain/README.md;
  - HadoopTestWiringSpec.scala (my list entries);
  - SpikeScratchContainmentSpec.scala (already different at base).
- **/tmp/hadoop:** absent before and after a2-tally, and before and after final-check-2. No run recreated it.
- **P1 output:** 188 lines OK, 10 FAILED, sha256sum exit 1. The 10 non-OK lines are:
  - modules/core/src/main/scala/scholarchain/domain/Ids.scala
  - modules/core/src/main/scala/scholarchain/domain/StableIds.scala
  - modules/core/src/test/resources/domain/README.md
  - modules/core/src/test/scala/scholarchain/domain/EnumSpec.scala
  - modules/core/src/test/scala/scholarchain/domain/Fixtures.scala
  - modules/core/src/test/scala/scholarchain/domain/StableIdsSpec.scala
  - modules/core/src/test/scala/scholarchain/domain/WireStrictSpec.scala
  - modules/hadoop/JOBS.md
  - modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala
  - tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala

  All 10 are on the 08 §7 P1 permitted list: the 7 domain-engineer core files, PublicationGate.scala and JOBS.md, plus HadoopTestWiringSpec, whose only change is list entries.

ASSUMPTIONS:
- The tests pin the ruled narrow reading in 24 M2 and JOBS.md:545-553. Their expected values come from that ruling, so this is a pinning test of the chosen contract, not an independent derivation of it.
- The demo expected file (19) is unchanged. Its REPEATED_ASSOCIATION_TARGET value stays recorded as non-independent, as 24 states.

RISKS:
- The tally scope has synthetic evidence only.
- The residual risks from 19 are carried unchanged: maxWorkDirBytes and the deadline are tested only one past the limit, and maxRejectExcerptBytes only as an upper bound.
- This step wrote nothing outside the repository and deleted nothing. Each new run left a small output tree under modules/hadoop/target/adversarial-hadoop.

MANUAL ACTION REQUIRED: none new. From earlier steps (24 L4), these remain for a human:
- /tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/HadoopTestWiringSpec.before, my earlier scratchpad copy;
- tests/contracts/tools/__pycache__/.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer re-review of M2 with this spec as the positive test. Then the orchestrator's 4C handoff.
````
