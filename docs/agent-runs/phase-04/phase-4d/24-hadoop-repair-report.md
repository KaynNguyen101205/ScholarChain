# hadoop-engineer report, 4D-HADOOP-2 (collision repair) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
The repair works. J03 now fails a run with OBSERVATION_ID_COLLISION when one observation ID carries two different records, before J03 is published. The exposing test `IdentifierIntegrityAdversarialSpec.scala:223` passes unchanged. j2-focused and j2-check both exit 0. P1 shows six non-OK files: the five already permitted, plus `HadoopTestWiringSpec.scala`, which test-engineer changed, not me.

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4D-HADOOP-2, `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/23-hadoop-repair-order.txt`. Build variant: `modules/hadoop`, Scala 3, against `core`. The Scala boundary is not touched.

FILES CREATED: none

FILES MODIFIED (the new 4D files and the J03/J04 section of JOBS.md only):
- `/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierJobs.scala`
  - :126–133: the J03 mapper now emits each observation a second time, under a new key family `C` keyed by the observation ID alone.
  - :242–254: new `checkCollision`. It keeps only the first record's bytes (one record of memory) and compares each further record of the same ID with them. A record with other bytes raises the INTEGRITY signal OBSERVATION_ID_COLLISION.
  - It writes nothing and counts nothing. Byte-identical repeats are still counted once, as IDENTICAL_REPEAT, by the existing `O` family.
  - :273–275: the reducer handles the `C` family.
  - The reducer's doc comment describes the new family.
- `/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierObservations.scala`
  - :347: the new family `Collision = 'C'`.
  - :361: its scope is one field, the observation ID, so `IdentifierScopePartitioner` sends every record of one ID to one reducer.
  - The key table in the doc comment has a new row.
- `/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md`: the J03 Mapper, Partitioner and Reducer rows describe the `C` family. The file is still +188/−0 against base, and every other section is unchanged.
- `/home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/IdentifierIndexJobSpec.scala`: two tests added.
  - :205–219: two records at one location with different DOI values give FAILED OBSERVATION_ID_COLLISION, J03 not published, and J04 not run.
  - :220: on input with no collision, the line multisets and the user counters of two runs are equal.
- `PublicationGate.scala` and every pre-existing file are untouched (P1 below).

COMMANDS RUN (repository root, offline wrapper, Java 17, one sbt at a time):
- Development: `hadoop/scalafmt`, `hadoop/Test/scalafmt`, then `hadoop/testOnly` on `IdentifierIndexJobSpec` and `IdentifierIntegrityAdversarialSpec`. Exit 0, 29 of 29 passed. Log: `modules/hadoop/target/4d/j2-logs/dev-test-01.txt`.
- Formatting check: every `tests/**` file still matches test-engineer's a1 post-gate hash snapshot, so scalafmt changed none of them.
- j2-focused, in `modules/hadoop/target/4d/j2-focused/`: `gate-hash.sh pre`, then `hadoop/testOnly scholarchain.hadoop.Identifier* scholarchain.adversarial.hadoop.IdentifierIntegrityAdversarialSpec scholarchain.adversarial.hadoop.HadoopTestWiringSpec`, then `gate-hash.sh post`.
- j2-check, in `modules/hadoop/target/4d/j2-check/`: `gate-hash.sh pre`, then `check`, then `gate-hash.sh post`.
- P1: `sha256sum -c docs/agent-runs/phase-04/phase-4d/base.pre.sha256`, written to `j2-check/p1-check.out.txt` and `p1-check.exit.txt`.
- Old and new real-sample outputs compared with read-only `python3 -I` scripts, output to stdout only.

TEST RESULTS:
- **j2-focused:** `j2-focused.exit.txt` reads `exit=0`. 14 suites, 130 tests, 130 passed, including `IdentifierIntegrityAdversarialSpec` in full. Hash bracket: 294 paths, identical=yes, snapshot `b0ea0387b5a6f5451f18c3519d156ecc79e4d7a54e07f679a2209d12a8cc34c7`.
- **j2-check:** `j2-check.exit.txt` reads `exit=0`. The `markTestRun` lines:
  - contractTests 646, core 1295, core212 1295, hadoop 979, sparkAnalytics 5
  - entityResolution, rag, services, storage: 0 each
  - all Passed; 0 `[error]` and 0 `[warn]` lines
  - Hash bracket: 294 paths, identical=yes, the same snapshot hash as j2-focused.
- **SHA-256 of the gate files:**
  - `j2-check.out.txt` `2ad6b9537891898733d538b3b3848d5f7266905ebb5216f203f05cf5295e6f16`
  - `j2-focused.out.txt` `c943d78f61c4914e278695ba2cad6df5cd0fff759f6e4c2a2d0e7358fff773cf`
  - both exit files `19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061`
  - `p1-check.out.txt` `ce064674455209c091911598a12a76147f3d4a007ffed86080b697587700dd1d`

VALIDATION RESULTS:
- **P1:** `exit=1`. 238 of 244 files OK. The non-OK lines:
  ```
  modules/core/src/main/scala/scholarchain/domain/Ids.scala: FAILED
  modules/core/src/main/scala/scholarchain/domain/StableIds.scala: FAILED
  modules/core/src/test/resources/domain/README.md: FAILED
  modules/hadoop/JOBS.md: FAILED
  modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala: FAILED
  tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala: FAILED
  ```
  - The three core files are domain-engineer's.
  - `JOBS.md` (+188/−0) and `PublicationGate.scala` (+311/−1) are as at j1. `PublicationGate.scala` was not edited in this repair.
  - `HadoopTestWiringSpec.scala` is test-engineer's list-entry change for gate a1, permitted by 08 §6. I did not touch it.
- **Unchanged behaviour on input with no collision:**
  - The existing determinism specs (C1 to C6) and `IdentifierRealSampleSpec` pass.
  - I compared the j2 real-sample test run with the j1 (pre-repair) run, with every RunId masked: equal line multisets in all five outputs (observations 74, J03 stats 45, J04 stats 27, groups 6, conflicts 4). User counters are equal too.
  - Only Hadoop's own framework counters change, because map output records double.
- **Memory:** the `C` reducer holds one record. The other bounds and the INTEGRITY precedence are unchanged. When a value differs, the `O` and `C` families both report a collision, and either one raises INTEGRITY.

ASSUMPTIONS: none new. The `C` family is the observation-ID-keyed collision family the order suggests.

RISKS:
- J03's map output and shuffle roughly double, since every observation is emitted twice. This is acceptable under local bounds and adds to RR13, which already notes the cost to revisit at corpus scale.
- The background gate's console output went to the tool harness's own task file under `/tmp/claude-1000/.../tasks/`. The harness wrote it, not me. The gate's own output and exit files are in the repository.

MANUAL ACTION REQUIRED: none. The two scratchpad files from 4D-HADOOP-1 (deviation D2) are still there, not deleted. I wrote no file outside the repository in this repair.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer reruns the adversarial gate (a1-2), then the orchestrator's demonstration and P3, then code-reviewer final review.
````
