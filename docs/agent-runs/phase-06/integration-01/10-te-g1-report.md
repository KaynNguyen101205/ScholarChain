# TE-G1-1 report (test-engineer), phase-06 integration-01

```text
STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: TE-G1-1 (orchestrator record 06; owner authorization record 00 sections 3-4)
SCALA BOUNDARY: target sbt project sparkAnalytics, Scala 2.12, core212 and modules/spark classes only. Tests live under tests/adversarial/spark/src/test/** (the root build.sbt adds to sparkAnalytics Test). No Scala 3 syntax or artifact.
FILES CREATED:
  tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeG1ResolutionMappingSpec.scala (sha256 c2cd478c13a0924649968d1afff3edef7111397ac52c2cd1d269f57eb734c09c)
  tests/target/phase06-int/te-g1/te-g1-report.md (this file)
  tests/target/phase06-int/te-g1/logs/01-test-compile.log, 02-teg1-first.log, 03-gate.log
FILES MODIFIED:
  tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala (test (6c), last block; sha256 fd660e9a1eaf83ac6a0e714ec758f164c256ff5ab22e71d3fb002622fc1532b9)
COMMANDS RUN: see "Commands"
TEST RESULTS: gate 03: 47 succeeded, 0 failed, 2 canceled (pre-existing environment assumptions), exit 0. TeG1ResolutionMappingSpec 18/18. Te1MappingContentSpec 13 passed, 2 canceled. ResolutionMappingSourceSpec 16/16.
VALIDATION RESULTS: sparkAnalytics/Test/compile success, with 0 warnings in the first compile. sparkAnalytics/scalafmtCheckAll success.
ASSUMPTIONS: see "Assumptions"
RISKS: see "Residual risks"
MANUAL ACTION REQUIRED: the orchestrator runs the full `sbt check`, which was not run here by order. Nothing is staged or committed.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: code-reviewer review of SP-G1-1 and of these tests; then the orchestrator's single full `sbt check`.
```

## Defects found

None. No new test fails against the SP-G1-1 delta, and no production file was edited. `git diff --stat -- modules` is the same as at the start: 7 files, 146 insertions, 49 deletions.

## Te1MappingContentSpec update (test (6c), last block)

- **Before:** the block asserted `MAPPING_SOURCE_UNAVAILABLE`. It passed `"snapshot"` and the run dir `"x"`, and its comment said "the real source is pending". Today that assertion passes only because `--resolution-snapshot` is missing.
- **Now it asserts two things:**
  1. The old `snapshot` key alone gives `MAPPING_SOURCE_UNAVAILABLE`, and the detail contains `Missing arguments: --resolution-snapshot.`. Nothing is opened.
  2. The three G1 arguments over a run directory that does not exist (a fresh path under modules/spark/target) give `MAPPING_SOURCE_REFUSED`, and the detail starts with `RUN_DIRECTORY_NOT_OPENED: `.
- **Comment:** rewritten to describe the G1 wiring.
- **Result:** (6c) passes.

## TeG1ResolutionMappingSpec (18 tests, all pass)

### Fixtures and independence

- **Package:** `scholarchain.spark.adversarial.g1`. It sits below `scholarchain.spark` only so that G1-03 can reach the reader's `private[spark]` F-17 seam with the test-only set. Every other case uses the public production path: `ResolutionMappingSource.open`, `ProductionResolver`, or `CollabGraphJob.run`.
- **Synthetic runs:** written with `ResolutionRunFixture.write` and the core212 encoders. The AUTHORSHIPS records are this file's own, for its own works: g1/w1 to w4, with 7 ACCEPTED, 1 null (UNCOVERED), 1 UNRESOLVED, 1 REJECTED and 1 CONFLICT, split over two files.
- **Production labels:** runs state the accepted SHA-256, read from `ResolutionAcceptance.Production.Accepted` and never written as a literal, together with REAL_SAMPLE_DERIVED. The bytes are synthetic.
- **Expected values:**
  - Expected rows come from TE-1's own table (`Te1.mappingRows`).
  - Code and origin literals are written out in the test.
  - The expected binding is the fixture's own DBLP_EXTRACT entry.
- **Inputs not read:** no real cohort artifact, nothing under ~/ScholarChain or modules/hadoop/target, and no gold labels.

### Test list

| Test | What it shows |
|---|---|
| G1-01 | A valid run with a matching DBLP_EXTRACT binding opens through the public production `open`. The binding equals the export's and not the J11 snapshot. `validated.completion` is the written completion. The rows equal TE-1's independent table, and the row count equals the reader's authorship count. |
| G1-02 | A null resolution becomes UNCOVERED, and the four outcomes keep their value; the per-status counts are exact. There is a researcher iff ACCEPTED, and mentionIds are unique. The pure row function is checked over all 10 (status, researcher) combinations: only null changes, and the researcher is never added or dropped. |
| G1-03 | **Provenance:** kind RESOLUTION, label and policyVersion `researcher-resolution-v1`, the accepted SHA, the completion's evidence class, mappingRunId the J11 run, the bound run and snapshot from DBLP_EXTRACT, origin RESOLUTION_RUN, digest None. Both `MappingContent.problem` and `labelProblem` are None.<br>**Through the seam with the test-only set:** the stand-in SHA is recorded unchanged, not the constant, and the build refuses MAPPING_LABEL_INVALID.<br>**Through the production open:** the same run is MAPPING_SOURCE_REFUSED / POLICY_NOT_ACCEPTED. |
| G1-04 | **The reader decides the bytes:**<br>- An injected unlisted AUTHORSHIPS file holding a valid line gives UNLISTED_FILE, with the detail prefix.<br>- The two listed AUTHORSHIPS files swapped (same row multiset) give WRONG_SIZE or WRONG_HASH.<br>- A valid line appended to a listed file gives WRONG_SIZE. |
| G1-05 | **Rows come from the pinned read.** The test calls `release()`, then changes a listed file in place (same length, one hex digit). The next `rows().count()` fails the job with "listed file changed after validation". It never yields rows from the changed bytes. |
| G1-06 | **Seven malformed authorship lines**, each giving MAPPING_SOURCE_REFUSED / RECORD_DECODE_FAILED with the detail prefix:<br>- ACCEPTED without a researcher<br>- UNRESOLVED with a researcher<br>- REJECTED with a researcher<br>- a null resolution with a researcher<br>- an explicit `"UNCOVERED"` wire value<br>- lower-case `accepted`<br>- a null-resolution record made ACCEPTED<br>**Also checked:** no persisted RDD is left behind. Three broken pairs through `rowOfFields` are refused by the build as MAPPING_ROW_INVALID. |
| G1-07 | **Opening identity:**<br>- A wrong J11 runId gives WRONG_RUN_ID, as does the export upstream runId used as the J11 runId.<br>- A wrong J11 snapshot gives WRONG_SNAPSHOT, as does the extraction snapshot used as the J11 snapshot.<br>All are typed, with the code first in the detail. |
| G1-08 | **Binding identity.** Each of these gives MAPPING_NOT_BOUND with no reader code:<br>- wrong extraction runId<br>- wrong extraction snapshot<br>- the composite J11 snapshot as the extraction snapshot<br>- the J11 runId as the extraction runId<br>- the whole J11 identity as the binding<br>With no expected binding, the adapter reports its DBLP_EXTRACT entry. `CollabGraph.build` repeats the check on its own and refuses the input run, the input snapshot, and the J11 composite. |
| G1-09 | **Adversarial runs:**<br>- The J11 own snapshot equals the export's, but DBLP_EXTRACT differs: NOT_BOUND.<br>- The J11 own runId equals the export upstream run, but DBLP_EXTRACT differs: NOT_BOUND.<br>- The DBLP_EXTRACT snapshot equals the export's, but its runId differs: NOT_BOUND.<br>- The DBLP_EXTRACT runId equals the export's, but its snapshot differs: NOT_BOUND.<br>- A composite J11 snapshot binds through DBLP_EXTRACT alone.<br>- A J11 snapshot equal to the extraction snapshot, with a matching DBLP_EXTRACT, still binds. |
| G1-10 | **Other upstream roles.** Each of CANDIDATE, DECISION, IDENTIFIER and SOURCE_NORMALIZE, and then all four at once, carries the export's run and snapshot while DBLP_EXTRACT points elsewhere. Every case is NOT_BOUND, and the detail names the DBLP_EXTRACT run. With no expected binding, the adapter reports DBLP_EXTRACT only.<br>`dblpExtractBinding` gives MAPPING_UPSTREAM_INVALID for zero or two entries, and is order-independent. |
| G1-11 | A binding refusal after the reader accepted releases the reader's cache: the persistent-RDD set is unchanged. An accepted run keeps the cache until `release()`. |
| G1-12 | **ProductionResolver:**<br>- It returns the adapter bound to the input provenance, with exact rows.<br>- An input with another snapshot or run is NOT_BOUND.<br>- The extraction snapshot as `--resolution-snapshot` gives WRONG_SNAPSHOT.<br>- Reader refusals keep their prefix: NOT_PUBLISHED (deleted completion), POLICY_NOT_ACCEPTED (stand-in), OUTCOME_NOT_SUCCEEDED (failed X-10 outcome), RUN_DIRECTORY_NOT_OPENED.<br>- A malformed runId is INVALID_CONFIG. |
| G1-13 | **Missing arguments are named:** all three together, and each one alone. The old `snapshot` key holding the right J11 snapshot does not replace `--resolution-snapshot`. `parseArgs` gives `Left("unknown flag --snapshot")`, and a repeated `--resolution-snapshot` is refused. |
| G1-14 | **G4:** a resolver-built RESOLUTION mapping without the authorization is refused FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED for SYNTHETIC flat, J09 REAL_RESERIALIZED and J09 REAL_RAW_EXTRACT inputs; the inputs are relabelled synthetic.<br>**Spoofed flags** (`=true`, a `false` value, a truncated name) are parse errors. Parsing without the flag gives authorization false. |
| G1-15 | **G4 positive control, SYNTHETIC-class input only.** The authorization config field is the only thing that passes G4; the build then completes. The published manifest mapping block shows:<br>- RESOLUTION, `researcher-resolution-v1`, the accepted SHA<br>- mappingRunId the J11 run<br>- the bound upstream and snapshot from DBLP_EXTRACT, not the composite<br>- RESOLUTION_RUN, `contentSha256` null<br>`readVerified` is Right, and `inspectMappingContent` gives NOT_APPLICABLE(RESOLUTION_RUN). |
| G1-16 | **No silent scope filter.** An OpenAlex authorship outside the export stays a row, and the authorized synthetic build refuses MAPPING_ROW_MISMATCH. It never drops the row (the D-1 behavior, fail-closed). |
| G1-17 | **CLI over the tracked S2 export fixture (no authorization flag).** Every Refused case has exit 3, every Usage case has exit 2, and no output directory is written in any case.<br>Refused, exit 3:<br>- G4: FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED<br>- reader: MAPPING_SOURCE_REFUSED with WRONG_RUN_ID; MAPPING_SOURCE_REFUSED with WRONG_SNAPSHOT (S2 extraction snapshot passed as the J11 snapshot)<br>- binding: MAPPING_NOT_BOUND (a run bound to another extraction)<br>- missing `--resolution-snapshot`: MAPPING_SOURCE_UNAVAILABLE<br>Usage, exit 2:<br>- a bad runId<br>- `--snapshot` given beside all three new flags<br>- `--snapshot` given instead of `--resolution-snapshot` |
| G1-18 | **SP-7 unchanged.**<br>- `fromTsv` gives TSV_FILE with this file's own SHA-256 of the exact bytes.<br>- In-memory gives IN_MEMORY with digest None and builds Right.<br>- The adapter provenance is refused by the build as MAPPING_CONTENT_DIGEST_INVALID, and flagged by `MappingContent.problem`, when it claims a digest, TSV_FILE with or without a digest, or when a FIXTURE claims RESOLUTION_RUN. |

### Which mutation each test catches

No mutation run was possible, because production edits are forbidden. These are the expected detections:

| Mutation | Tests that should fail |
|---|---|
| null mapped to anything but UNCOVERED | G1-01, G1-02 |
| Adapter binding disabled | G1-08, G1-09, G1-10 (adapter-level NOT_BOUND); G1-12 (NOT_BOUND on input snapshot); G1-17 (exit 3 NOT_BOUND) |
| Binding compared against the J11 snapshot or runId | G1-09 |
| Any upstream role accepted as the binding | G1-10 |
| Constant policy SHA | G1-03 |
| Origin not RESOLUTION_RUN, or a digest invented | G1-03, G1-15, G1-18 |
| Rows read outside the reader | G1-04, G1-05 |
| Old `--snapshot` restored | G1-13, G1-17 |
| Reader refusal remapped | G1-06, G1-07, G1-12, G1-17 |

## Commands

All commands ran from /home/namkhanh/ScholarChain-phase06-integration with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`, one sbt at a time in this worktree.

| # | Command | Result | Log sha256 |
|---|---|---|---|
| 01 | `"sparkAnalytics/Test/compile"` | exit 0, success, 0 warnings | 316e33cd…9e70 |
| 02 | `"sparkAnalytics/testOnly scholarchain.spark.adversarial.g1.TeG1ResolutionMappingSpec"` | exit 0; 18 succeeded, 0 failed | e0aa771a…0fdb |
| 03 (gate) | `"sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.adversarial.g1.TeG1ResolutionMappingSpec scholarchain.adversarial.spark.collab.Te1MappingContentSpec scholarchain.spark.collab.ResolutionMappingSourceSpec" "sparkAnalytics/scalafmtCheckAll"` | exit 0; 47 succeeded, 0 failed, 2 canceled; format check success | e0380aa4…f401 |

**Per spec in gate 03:**
- TeG1ResolutionMappingSpec: 18 passed, 0 failed.
- Te1MappingContentSpec: 15 tests. 13 passed: (1), (2), (2b), (3), (4), (4b), (5a), (5b), (6a), (6b), (6c), (7c), (7d). 2 canceled: (7a) and (7b), with `assume` "local runs absent", a pre-existing environment assumption about historical local runs not in this worktree.
- ResolutionMappingSourceSpec: 16 passed, 0 failed.

The full `sparkAnalytics/test` and `sbt check` were not run, by order.

## Assumptions

- **Package placement:** `scholarchain.spark.adversarial.g1` under tests/** is used to reach the `private[spark]` F-17 seam from test code. No main class calls the seam, and the test source contains no policy-hash literal.
- **G4 authorization on synthetic input:** G1-15 and G1-16 set `CollabConfig.authorizeFixtureRuleOnRealInput = true` on SYNTHETIC-class input only, as a positive control and to reach the row checks. The CLI flag is never passed, and no real input is used. Read the order's prohibition ("do not pass --authorize-fixture-rule-on-real-input on real input") as allowing this; the orchestrator may disagree.
- **S2 export:** the tracked S2 graph-export fixture (REAL_RESERIALIZED class) is read through `ExportInput` in G1-17 only. G4 refuses before any mapping row is consumed.

## Residual risks

- **No mutation run:** the tests' sensitivity is argued above, not demonstrated. SP's own mutation log covers 4 adapter mutations.
- **Cache not released (owner spark-engineer, low, not a defect for spark-submit):** `CollabGraphJob.run` never calls `release()` on a `ResolutionMappingSource` when `CollabGraph.build` refuses. The reader's cache stays until Spark stops; I observed this in the code and did not assert it.
- **Documented limits, not tested as defects:**
  - The completion bytes are not pinned in the graph manifest.
  - The outcome's `resolutionRunCompletionSha256` is not compared.
  - Upstream runs are not reopened.
  - Policy bytes are not read.
  - Local POSIX only.
- **D-1 open:** G1-16 pins today's fail-closed MAPPING_ROW_MISMATCH. A future scope decision will change that test.
- **Shared host:** another session's sbt, in ~/ScholarChain-phase11-tests, ran on the same host during gate 03. It is not this worktree and was not touched.
- **No marker written:** the Stop hook `verify-tests-ran` may block, because no `sbt check` marker was written here.
