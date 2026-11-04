# hadoop-engineer report, 4C-HADOOP-DOC-1 and final-check (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4C-HADOOP-DOC-1. Two corrections to the J02 section of JOBS.md, then the final integrated check. Build variant: modules/hadoop, Scala 3, documentation only. No code, test, build or DBLP-section change.

Both corrections are in place, and `final-check` passed: exit 0, identical hash bracket. P1 shows exactly the 10 permitted non-OK lines. /tmp/hadoop was absent before the check and was not recreated.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/hadoop/target/final-logs/: root-before.txt, root-after.txt, tmp-hadoop-before.txt, tmp-hadoop-after.txt, p1-check.txt.
- Gate files from the gate tool: modules/hadoop/target/final-check.out.txt, modules/hadoop/target/final-check.exit.txt, and modules/hadoop/target/gate-hashes-4c/final-check.{pre.sha256,post.sha256,diff.txt,pin-4b1.txt}.

FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md, J02 section only. Against HEAD the file is now +305 / −0; against my earlier version it is +10 / −1 (one sentence replaced, one paragraph inserted). The J02 section starts at line 341, and no DBLP section changed.

**Correction 1 (was JOBS.md:587, Final-state guarantee, the SUCCEEDED bullet).**
- Old sentence: "The reported peak is the run directory's real final total."
- New text: "The reported peak, `peakWorkDirBytes`, is the largest total that any sample saw during the run: the watchdog's polls, the sample after the job, and the final sample. If the final sample plus the exact bytes of the outcome file is larger, the peak is raised to that sum. So the peak is at least the run directory's final total. Transient Hadoop job files can make it much larger: an independent test measured 710,340 bytes against a final total of 12,831. The bound on the committed run is the check before the commit: the final sample plus the counted outcome bytes must not pass `maxWorkDirBytes`."
- Checked against the code:
  - SourcePipeline.scala:566 renders `peak = max(watchdog.peakBytes, total + length)`.
  - The check before the commit is `total + length > maxWorkDirBytes`, in finalizeRun.
  - After the outcome is written, `watchdog.account(accounted)` runs, so the result's `peakWorkDirBytes` equals the rendered peak.
- My earlier G1 module test passed with equality only because its filler made the final total exceed every transient sample.

**Correction 2 (new paragraph before "Totals do not depend on the split size…", defining REPEATED_ASSOCIATION_TARGET).**
- Added text:
  > "`REPEATED_ASSOCIATION_TARGET` counts one for each association target that repeats inside one array of one work, and only targets whose ID normalizes are counted:
  > - a normalized institution ID seen again in the same `authorships[i].institutions` array;
  > - a normalized topic ID seen again in the `topics` array.
  >
  > A target seen n times counts n − 1. This equals a repeat of (kind, fromId, toId) within one work:
  > - a `MENTION_INSTITUTION` `fromId` is the mention of one authorship;
  > - `WORK_PRIMARY_TOPIC` occurs at most once, and it is never compared with `topics`. So the primary topic repeating `topics[0]` is not counted.
  >
  > Every repeat is still emitted as its own association, at its own path."
- **Confirmed: test-engineer's reading of (kind, fromId, toId) within one work is equivalent to the code.**
  - Institutions: a `seen` set is created per authorship, and the check is at OpenAlexWorkAssembly.scala:772.
  - Topics: a `seen` set is passed only for the `topics` array, never for `primary_topic`, and the check is at :827.
  - The association is still added after the tally.
- As with every tally, the count is taken at visit time, so it also includes lines rejected later.

COMMANDS RUN:
- `python3` with exact, single-occurrence string replacements in JOBS.md, asserted before writing.
- `git diff` / `git status` / `grep` / `sed -n` / `ls` / `find` / `diff` inspections.
- The gate exactly as ordered:
  - `bash gate-hash.sh modules/hadoop/target/gate-hashes-4c final-check pre`;
  - `./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > modules/hadoop/target/final-check.out.txt 2>&1; echo "exit=$?" > modules/hadoop/target/final-check.exit.txt`;
  - `bash gate-hash.sh … final-check post`.
  - One attempt only, so no -2 files exist.
- `ls -la` of the repository root and `ls -laR /tmp/hadoop`, before and after, into final-logs/.
- `sha256sum -c docs/agent-runs/phase-04/phase-4c/base.pre.sha256`, output in final-logs/p1-check.txt.

TEST RESULTS:
- Exit file modules/hadoop/target/final-check.exit.txt holds `exit=0`, SHA-256 19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061.
- final-check.out.txt SHA-256: 24efba42734b918ee73cca952c03cf738cd11a22dcf07625ad7b812de0447f77.
- `checkScalaBoundary: 9 projects, 27 classpaths, clean` (printed twice).
- Every `markTestRun` line:
  - markTestRun: contractTests ran 583 tests: Passed
  - markTestRun: core ran 1157 tests: Passed
  - markTestRun: core212 ran 1157 tests: Passed
  - markTestRun: entityResolution ran 0 tests: Passed
  - markTestRun: hadoop ran 783 tests: Passed
  - markTestRun: rag ran 0 tests: Passed
  - markTestRun: services ran 0 tests: Passed
  - markTestRun: sparkAnalytics ran 5 tests: Passed
  - markTestRun: storage ran 0 tests: Passed
- hadoop rose from 708 at j1-check to 783 now, which includes test-engineer's added suites. That is 75 more, not 83: I did not reconcile this difference.

VALIDATION RESULTS:
- **Hash bracket:**
  - `pre final-check paths=243 pin-differences=3`.
  - `post final-check paths=243 identical=yes sha256-of-snapshot=f83938eeae9bf7d23102b4bfb61d02d59c06f5800c10a7c157d0233336e922c6`.
  - final-check.diff.txt is 0 bytes.
- **4b1 pin report:** 3 lines, all present before this step: modules/core/src/test/resources/domain/README.md, HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala.
- **P1** (exit 1): 188 of 198 OK, and 10 non-OK lines, exactly the permitted set:
  - modules/core/src/main/scala/scholarchain/domain/Ids.scala: FAILED
  - modules/core/src/main/scala/scholarchain/domain/StableIds.scala: FAILED
  - modules/core/src/test/resources/domain/README.md: FAILED
  - modules/core/src/test/scala/scholarchain/domain/EnumSpec.scala: FAILED
  - modules/core/src/test/scala/scholarchain/domain/Fixtures.scala: FAILED
  - modules/core/src/test/scala/scholarchain/domain/StableIdsSpec.scala: FAILED
  - modules/core/src/test/scala/scholarchain/domain/WireStrictSpec.scala: FAILED
  - modules/hadoop/JOBS.md: FAILED
  - modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala: FAILED
  - tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala: FAILED
- **/tmp/hadoop:** absent before and absent after ("No such file or directory" both times). The check did not recreate it.
- **Repository root before and after:** the same entry names. The only difference is the mtime of `.claude`, 16:46:53 → 17:15:30. It matches the mtime of `.claude/.last-test-run`, the generated marker that sbt `markTestRun` writes. I did not edit it by hand.
- **Outside the repository:** this step wrote nothing. Since the order was issued, only `/tmp` and `/tmp/hsperfdata_namkhanh` changed. The latter is the JVM perf-data directory, touched transiently by the sbt and test JVMs, and it now holds no file.

ASSUMPTIONS:
- "Within one work" in test-engineer's reading is taken per line, at visit time, which is how the code counts.

RISKS:
- The DBLP section of JOBS.md, at "What the size policy covers" and the 4B2 final-state text, says the same thing that was corrected here: "A successful run's reported peak is its run directory's real final total". It rests on the same peak logic in PipelineDriver.scala, so it is likely to be inaccurate in the same way when transient job files dominate.
  - It is out of scope (DBLP sections are frozen), so I did not change it.
  - It would be a documentation follow-up for the orchestrator to route.

MANUAL ACTION REQUIRED: none from this step.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator's OpenAlex demonstration and P3 DBLP byte comparison, then the code-reviewer final review.
````
