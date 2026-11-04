# hadoop-engineer report, 4C-HADOOP-1 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4C-HADOOP-1. J02 SourceNormalizeJob for OpenAlex, with source completion and `PublicationGate.openSource`. Build variant: `modules/hadoop` (sbt project `hadoop`), Scala 3, against `core`. No change to core, Spark or the build.

J02 is implemented and every gate passed: j1-focused, j1-check and P1. The three files that had to stay byte-identical (PipelineDriver.scala, LocalPipelineRunner.scala, RejectRecord.scala) match the base hashes. PublicationGate.scala has additive edits plus the one permitted guard line, and JOBS.md has only an appended J02 section.

FILES CREATED (line counts, after the formatter hook):
- Main, under /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/:
  - JsonLinesInputFormat.scala (572)
  - OpenAlexWorkAssembly.scala (995)
  - SourceBundle.scala (148)
  - SourceCounters.scala (276)
  - SourceNormalizeJob.scala (416)
  - SourcePipeline.scala (878)
  - SourcePublication.scala (157)
  - SourceRejectRecord.scala (228)
- Test, under /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/:
  - SourceTestSupport.scala (228)
  - LocalSourceRunner.scala (241)
  - JsonLinesFramingSpec.scala (238)
  - OpenAlexFieldRulesSpec.scala (572)
  - SourceRejectRecordSpec.scala (98)
  - SourceBundleSpec.scala (70)
  - SourceCompletionSchemaSpec.scala (69)
  - SourceNormalizeJobSpec.scala (244)
  - SourceBoundsSpec.scala (224)
  - SourceDeterminismSpec.scala (113)
  - SourceGateSpec.scala (195)
  - SourceFinalizationSpec.scala (192)
  - SourcePostCommitWithdrawalSpec.scala (235)
  - OpenAlexTrackedInputsSpec.scala (128)

FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala: +86 / −1.
  - Added: one import line, `PublicationRefusal.WrongSource` and `SourceGateRequired` (lines 41 and 44), and `openSource` (line 627).
  - The one removed line is the permitted `open()` guard (line 514): `if (job != JobNames.Pairs)` became `else if`, behind a new `SourceNormalizeJob` branch.
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md: +295 / −0, one appended J02 section. No DBLP section was edited.

COMMANDS RUN (all sbt runs through the offline Java 17 wrapper, one at a time; dev logs in modules/hadoop/target/j1-logs/):
- Dev runs:

  | Log | Command | Result |
  |---|---|---|
  | dev-01 | `hadoop/compile` | exit 0 |
  | dev-02 | 2 specs | exit 1, a syntax error in my test |
  | dev-03 | 2 specs | exit 1, 2 test-arithmetic failures, both fixed in the tests |
  | dev-04 | 1 spec | exit 0 |
  | dev-05 | 1 spec | exit 0 |
  | dev-06 | all new specs | exit 1, a compile name clash in a test |
  | dev-07 | all new specs | exit 0, 136/136 passed |
  | dev-08 | `hadoop/scalafmtCheckAll` | exit 0 |

  No failure was a production defect.
- The gates, exactly as ordered: `gate-hash.sh … j1-focused pre/post` around `hadoop/testOnly <17 suites>`, then `gate-hash.sh … j1-check pre/post` around `check`. Each wrote its exit file.
- P1: `sha256sum -c docs/agent-runs/phase-04/phase-4c/base.pre.sha256`, output in j1-logs/p1-check.txt.
- Inspection only: `git status`, `git diff --numstat`, `wc`, `grep`, `find /tmp`. Small python3 and sed in-place edits of my own new test files.

TEST RESULTS:

| Gate | Exit file | Result | Hash bracket |
|---|---|---|---|
| j1-focused | modules/hadoop/target/j1-focused.exit.txt, `exit=0` | 17 suites, 184 tests passed, 0 failed | paths=234, identical=yes, snapshot 4254363c807ba59d485c3858d8423c7485f8d8fcc1c16fb1f12af32692c0fdb4, j1-focused.diff.txt empty |
| j1-check | modules/hadoop/target/j1-check.exit.txt, `exit=0` | see below | paths=234, identical=yes, same snapshot hash, j1-check.diff.txt empty |

- j1-focused ran the 12 new specs plus PublicationGateSpec, CompletionSchemaSpec, FinalizationProtocolSpec, PostCommitWithdrawalSpec and HadoopTestWiringSpec.
- j1-check `markTestRun`:
  - core 1157, core212 1157, contractTests 583, hadoop 708, sparkAnalytics 5, and 0 each for entityResolution, rag, services and storage. All passed.
  - hadoop 708 = 572 existing + 136 new.
  - `checkScalaBoundary: 9 projects, 27 classpaths, clean`.
- File hashes:
  - Both exit files: 19eaf438…a03683.
  - j1-focused.out.txt: 95beeaca…92ff6.
  - j1-check.out.txt: 1be33b8c…7f53917.
- 4b1 pin report: 3 differences, all pre-existing or owned by others: domain/README.md, HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala.

VALIDATION RESULTS:
- **P1:** 189 of 198 lines OK, 9 FAILED, exactly the permitted set:
  - the 7 core files changed by domain-engineer: Ids.scala, StableIds.scala, README.md, EnumSpec.scala, Fixtures.scala, StableIdsSpec.scala, WireStrictSpec.scala;
  - plus PublicationGate.scala and JOBS.md.
  - PipelineDriver.scala, RejectRecord.scala, JobSupport.scala, DblpJobs.scala and LocalPipelineRunner.scala are all OK.
- **User counters observed:** 48 user counters and 78 in total, framework included, on the broad synthetic run (SourceNormalizeJobSpec). The catalog holds 56 names; the budget is 64. The field-tally catalog holds 100 names; the cap is 128.
- **How 08 and 11 are implemented:**
  - **Framing (04 §1):**
    - JsonLinesPlanner.plan, JsonLinesInputFormat.scala:137.
    - Reader checks: the LF before a range (:323), the per-range count (:334), the input ending inside a range (:371).
    - EMPTY_INPUT (:220), RECORD_LIMIT_EXCEEDED (:166), SPLIT_LIMIT_EXCEEDED (:178).
    - F2 re-hash (SourcePipeline.scala:435) and PLAN_RECORD_MISMATCH inside checkInvariants (:405).
  - **Bounds (08 §2, 11 H1):**
    - Defaults in SourcePipeline.scala:60.
    - Pre-counts in OpenAlexWorkAssembly.scala:312: authors :315, array members :342, assertions :363, associations :372.
    - Depth pre-scan :160 and strict UTF-8 :183.
    - Bounded render: BoundedUtf8Text and SourceBundle.render, SourceBundle.scala:83. BUNDLE_TOO_LARGE at OpenAlexWorkAssembly.scala:936.
    - Group distinct-count and byte bounds: SourceGroupValues, SourceNormalizeJob.scala:140, with signal MAX_GROUP_BYTES (:97).
    - The test with one line at every bound together is in OpenAlexFieldRulesSpec.
  - **Field table and precedence (08 §3, 11 M5):**
    - ID class `idValue` :385: wrong type, then blank, then `SourceAssertionRules.rawValueProblem`. Text class `textValue` :409.
    - Work anchor through `StableIds.openAlexWorkId` (:488).
    - IDS_OPENALEX_DIFFERS on normalized values (:514). MULTI_ORCID_CANDIDATE (:668). RAW_NAME_FALLBACK (:686). TOPIC_SCORE_DROPPED (:832).
    - J01 R3 DOI rule through `LinkInspection` and `DoiOutcome.decide`, read only (:871).
    - `sourceAuthorIds` and `externalIds` are `[]` (:865, :887, :913).
    - I/T provenance is `sources=[]` with `sourcesPointer=associations-by-toId:<id>` (:914).
    - Every assertion and association uses `SourceIdentifierAssertion.derive` and `SourceAssociation.derive`. Entity IDs use `openAlexInstitutionId` and `openAlexTopicId`.
  - **source-reject-v1 with exactly the 19 reasons:** SourceRejectRecord.scala. reject-v1 is untouched.
  - **Emission only after the bundle passes (L5):** SourceNormalizeMapper, SourceNormalizeJob.scala:184.
  - **Counters and field tallies (08 §4, 11 M4):**
    - Counter catalog in SourceCounters.scala:84, budget :104. FieldTally catalog :118.
    - Nonzero F| partials only, emitted in cleanup (SourceNormalizeJob.scala:226).
    - F| summed while streaming, no stats line (:370).
  - **Reducer rules:** works :284, entities and variants :337.
  - **Completion and gate (04 §5, 08 §6):**
    - Strict decoding, SourcePublication.scala:77. Stage :104, commit :116, revoke :126.
    - finalizeRun, SourcePipeline.scala:502. settle :802. G6 foreign-final check :821. withdraw :841.
    - openSource rule 8 (L6): the LF count comes from bytes re-verified against each listed hash (PublicationGate.scala:671, SourcePublication.scala:138).
- **G1 to G10 re-proved** in SourceFinalizationSpec, SourcePostCommitWithdrawalSpec and SourceGateSpec (G9 cross-protocol). There is no sleep in these specs.
- **Determinism C1 to C5** in SourceDeterminismSpec, plus tally totals that are independent of split size and reducer count.
- **Tracked inputs:** the real API sample gave 5 accepted and 0 rejected. The synthetic fixture gave all 4 lines INVALID_ANCHOR. The supervised child-JVM run exited 0.

ASSUMPTIONS:
- The orchestrator's demonstration and test-engineer's script own the exact expected values. My tracked-input spec is structural only.
- Reusing the existing `scholarchain.dblp.snapshot`, `run.id` and `signals.dir` job keys, which TaskSignal and JobKeys.runId read, is acceptable under RR9. It is documented there.

RISKS (each recorded in JOBS.md):
- RR1 to RR9 and F7 are carried. F5, R1 and R3 from 4B2 are carried. G1 and G2 stay open.
- SCHEMA_FAILURE is defensive: no test reaches it. The broad run asserts its counter is 0.
- Evidence about real provider data is still only 5 API records.

DEVIATIONS:
1. **New `beforeFinalSample` seam.** SourceSeams has it in addition to `afterCommit` (04 §5 named only `afterCommit`). It gives a deterministic G5 fill after staging, with no race. Production uses a no-op.
2. **TOPIC_SCORE_DROPPED is wider than 08's cell.** It is tallied whenever a score is present and no topic ID normalizes, which includes a missing or blank ID. 08 names only the not-normalized case, and no score is dropped silently either way.
3. **REPEATED_ASSOCIATION_TARGET is an added tally.** It comes from 04 §4. It is in the closed catalog, and it is not a counter.
4. **`abstract_inverted_index: null` gives no tally.** The table says "—" for missing or null.
5. **`maxGroupBytes` also bounds R groups.**
6. **Uncertain gate check counts as "may accept".** If `openSource` throws during the G6 or withdrawal check, the result reports the run as possibly accepted, never as withdrawn.
7. **Tests needing fault seams use the source seams.** `PipelineSeams` is unchanged.

None of these needs a ruling.

MANUAL ACTION REQUIRED:
- None from this step.
- /tmp check: I created no file outside the repository. Since the work order, /tmp/openclaw/openclaw-2026-11-03.log was modified, but that is another tool's daily log, not this work. /tmp/hsperfdata_namkhanh was touched transiently by JVMs and holds no file now.
- The pre-existing /tmp/x from domain-engineer remains.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE:
- test-engineer: adversarial J02 and independent G1 to G10 versions under tests/adversarial/hadoop/**, plus the HadoopTestWiringSpec list update.
- Then the orchestrator's final integrated check, the OpenAlex demonstration and the P3 DBLP byte comparison.
- Then the code-reviewer final review.
````
