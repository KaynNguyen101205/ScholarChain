# code-reviewer final report 02, 4C-FINAL-REVIEW-2, APPROVE (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: APPROVE

I checked M1, M2 and final-check-2/P1 by reading the evidence, and all three are resolved. Nothing new was found in what this order covers. My earlier LOW findings L1 to L4 are carried as 24 records them, together with the new DBLP documentation follow-up F8. This approval is not acceptance of 4C, completion of J02, or completion of Phase 4.

**1. M1: resolved**
- **Recorded commands** (raw/p3-replay/commands.txt):
  - the original v1 and v2 runs against modules/hadoop/target/dblp-{baseline,after}-4c;
  - replay-v1 and replay-v3 against the retained raw/dblp-baseline and raw/dblp-after-4c, with explicit labels `dblp-baseline-4c` and `dblp-after-4c` and `--key-diff`;
  - target-v3 against the full target trees.
- **Results:**

  | Run | Problems | Exit | Files compared |
  |---|---|---|---|
  | replay-v1 | 4 (reproduces the recorded v1 failure) | 1 | 89 |
  | replay-v3 | 0 | 0 | 89 |
  | target-v3 | 0 | 0 | 154 |

  The difference between 89 and 154 files is the `.crc` sidecars, which the retained copies do not keep; 24 states this.
- **v3 script** (tools/compare-dblp-runs-v3.py): the labels now come from argv[3] and argv[4], not from directory names. It is otherwise v2's masking. `--key-diff` prints every differing raw key, before masking.
- **Key diff** (replay-v3-keydiff.txt): exactly 78 lines across the four runs. Every one is an environment value:
  - startedAt and endedAt;
  - jobId;
  - peakWorkDirBytes;
  - the absolute stagedRunCompletion path, where only the label differs;
  - FileSystemCounter FILE_BYTES_READ and FILE_BYTES_WRITTEN;
  - TaskCounter COMMITTED_HEAP_BYTES, GC_TIME_MILLIS and SPLIT_RAW_BYTES. SPLIT_RAW_BYTES differs by 3 per split: 3 at R=1, 6 at R=2, and 0 for J01.
- **Nothing logical is masked.** No ScholarChain counter appears in the diff. No record, group, MAP_OUTPUT or REDUCE_SHUFFLE counter appears either. All output parts, job-completion.json and run-completion.json are compared byte for byte.

**2. M2: resolved**
- **Ruling:** 24 rules the narrow reading. A tally is counted when a normalized target repeats inside one `authorships[i].institutions` array, or inside `topics`. Primary topic against `topics[k]` does not count, and neither does the same institution across authorships. The ruling also records that it narrows 04 §4.
- **Consistency:** the ruling matches the code (OpenAlexWorkAssembly.scala:718, 772, 591, 827). It also matches JOBS.md:545-553, whose hash, 5df02589…, is unchanged between final-check and final-check-2.
- **Test:** SourceTallyAdversarialSpec runs 9 real `SourcePipeline.run` cases and reads results through `openSource` (`published` → `PublicationGate.openSource`).
  - Positive cases:
    - a target twice, giving 1;
    - three times, giving 2;
    - a URL and a bare ID that normalize to the same value, giving 1;
    - a topic twice, giving 1;
    - T1, T2, T1, T2, T1, giving 3;
    - two works, giving 2 and not 3.
  - Negative cases:
    - primary_topic against `topics[0]`;
    - the same institution across two authorships;
    - unnormalized fixture IDs.
  - Every case also asserts that each repeat is still its own association at its own path and sourceIndex.
  - A zero value is asserted as the tally being absent from field-tallies, which is consistent with 11 M4(a).
- **Disclosure:** 24 records the demo's expected value as "not an independent check". 26 states that the new tests pin the ruled contract and are not an independent derivation of it.

**3. final-check-2 and P1: confirmed**
- **Gates:** raw/a2/final-check-2.exit.txt and a2-tally.exit.txt both hold exit=0. Both diff files in gates/a2 are empty.
- **Test counts** (final-check-2.out.txt:4372-4380):
  - contractTests 583;
  - core 1157 and core212 1157;
  - hadoop 792 (783 + 9);
  - sparkAnalytics 5;
  - all Passed. checkScalaBoundary is clean.
- **P1** (raw/a2/p1-check.txt): exactly the 10 permitted FAILED lines, and "10 computed checksums did NOT match".
- **Snapshot comparison:** I compared final-check.post.sha256 (243 entries) with final-check-2.post.sha256 (244 entries) line by line. The only differences are:
  - tests/adversarial/hadoop/.../HadoopTestWiringSpec.scala: f3f5a996… → d80f318c…;
  - tests/adversarial/hadoop/.../SourceTallyAdversarialSpec.scala: new, d7530cff….

  Every main-source, JOBS.md, build, core, contracts and expected-file hash is identical, including OpenAlexWorkAssembly, SourcePipeline, PublicationGate, PipelineDriver and openalex-demo.expected.json. The demo and P3, run on the earlier snapshot, therefore apply to unchanged production code.
- **Wiring change:** HadoopTestWiringSpec gains a single list entry, `"SourceTallyAdversarialSpec" -> "SourceTallyAdversarialSpec.tasty"` (line 97).

**Note (LOW, already in 24's L4):** the orchestrator's `py_compile` check created docs/agent-runs/phase-04/phase-4c/tools/__pycache__/. It is hygiene only, for a human to remove.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4C-FINAL-REVIEW-2. Narrow read-only re-check of M1, M2 and final-check-2/P1 from 23. Build variants: modules/core is core (Scala 3) and core212 (Scala 2.12); the rest is Scala 3 against core.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep and Glob only)
TEST RESULTS: none run. Observed: final-check-2 exit=0 with the markTestRun counts above. a2-tally exit=0, 17 tests per 26.
VALIDATION RESULTS: M1 resolved, M2 resolved, final-check-2 and P1 confirmed, with only test files differing between the two snapshots.
ASSUMPTIONS: The retained raw/ copies are the trees the replays read, as commands.txt names them.
RISKS: Carried as recorded in 23 and 24: RR1 to RR9, F7, F8, G11, L1 to L4, and synthetic-only evidence for the tally's scope.
MANUAL ACTION REQUIRED: A human may remove the __pycache__ directories and the disclosed scratchpad copy (24 L4).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator's 4C handoff archive, then human review and the acceptance decision.

Key paths:
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/raw/p3-replay/replay-v3-keydiff.txt
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/tools/compare-dblp-runs-v3.py
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SourceTallyAdversarialSpec.scala
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/gates/a2/final-check-2.post.sha256
````
