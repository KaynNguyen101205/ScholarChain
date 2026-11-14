# SP-3 report (PHASE-06-LOCAL-PREP-01), spark-engineer

```text
STATUS: COMPLETE, with 2 expected failures, both in TE-1 suites (routing below)
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-3: record 23 parts A-D, under records 21 and 22.
  Target: sparkAnalytics, Scala 2.12, core212 only.
  No modules/core change (git diff --quiet -- modules/core passes).
  No commit, no marker, no full sbt check.
  No value of records 02, 08 or 13 changed.
  No file under tests/adversarial/spark changed (0 files newer than the SP-3 start).
```

## Headline
- TE-2's four failing reader and publication tests now pass, unedited.
- Te1ReaderContractSpec: 9 of 9 tests pass.
- Every F1 variant V01–V18 is either refused, or accepted with returned data equal to the declared data (V05, a payload named `_SUCCESS`, which is legitimate metadata and never read).
- Full `sparkAnalytics/test`: 262 tests, 260 passed, 2 failed, exit 1. Both failures are TE-1 assertions that encode the superseded contract; details below.
- Runs A (60684) and B (60685) are COMPLETE. Each verifies through readVerified: 19 and 18 tables.

## Per-item disposition

### A. Fixture-policy contract FX-COMPLETE-WORK-1 (record 21; CR-2 F2): DONE

**Constants (CollabModel.scala)**

| Constant | Value |
|---|---|
| `IncompleteWorkRule` | `FX-COMPLETE-WORK-1` |
| `IncompleteWorkRuleStatus` | `FIXTURE_RULE_SELECTED_BY_CONTINUATION_2026-11-13 (record 21); NOT_ACCEPTED_REAL_DATA_POLICY; real rule PENDING (D4, entity-resolution-engineer)` |
| `IncompleteWorkRuleDetail` | States R1–R6 |

The "pending human confirmation" wording is removed from code and manifest.

**R5 on work-inclusion**
- `exclusionReasons` is an array of every applicable reason, in precedence order. It sits next to the primary `exclusionReason`.
- Each reason carries its affected mention IDs:
  - `integrityRejectedMentionIds`
  - `unresolvedMentionIds`
  - `conflictMentionIds`
  - `mappingRejectedMentionIds`
  - `uncoveredMentionIds`
- The per-class counts are kept.
- mention-evidence also carries `exclusionReasons`.
- Counts are reported two ways: `works.excluded.<reason>` (primary reason) and `works.withReason.<reason>` (every applicable reason).

**Summaries**
- window-summary gains per-cause columns: `excludedIntegrityRejected`, `excludedUnresolved`, `excludedConflict`, `excludedMappingRejected`, `excludedUncovered`, `excludedNoAuthorMentions`.
- The WINDOW summary text names every cause with its count.
- Every summary's closing sentence names all causes and "fixture rule FX-COMPLETE-WORK-1 (not an accepted real-data policy)".

**Tests**
- A multi-reason work (InputIntegritySpec y5):
  - A row integrity-rejected (D), one UNRESOLVED (B), one CONFLICT (C).
  - `exclusionReasons` = [INTEGRITY, UNRESOLVED, CONFLICT]; primary is INTEGRITY.
  - The per-reason mention IDs and counts are checked.
  - All 3 evidence rows keep all 3 reasons. D's row is a YEAR_MISMATCH rejected record.
- w7 keeps reason UNRESOLVED with U's mention ID (UncertaintySpec).
- R6: G (w6) is a node in 2021-2021 and 2020-2021, with P 1 and C 0, and w6 is INCLUDED (KnownGraphSpec).
- Every record 02, 08 and 13 value still passes. Record02Checks run on both w1–w6 and w1–w7.

### B. Reader and publication hardening (F1, F1b, P1, P2): DONE

**1. Closed-world inventory**
- readVerified does one recursive listing per run directory, on the raw file system, so checksum sidecars are seen.
- Every file is classified as exactly one of:
  - a manifest-listed data file;
  - legitimate metadata: `<table>/_SUCCESS`, the sidecar `.<name>.crc` of a listed file or of `_SUCCESS`, or the manifest and its sidecar;
  - anything else.
- "Anything else" is refused as VERIFY_UNLISTED_FILE. A listed file that is absent is refused as VERIFY_MISSING_FILE, which is checked first.
- No rule guesses which names Spark would read.
- TE-2's results, V01–V18:

  | Variants | Result |
  |---|---|
  | V01–V04, V06–V18 | VERIFY_UNLISTED_FILE |
  | V05 | ACCEPTED: `_SUCCESS` metadata, data unchanged (5/5 rows) |

**2. Explicit-path reads**
- Tables are read from exactly the verified files: `.option("basePath", <table dir>).parquet(files)` with the manifest schema.
- The frame's `inputFiles` must equal the verified set. A file Spark would skip is refused as VERIFY_UNREAD_FILE.

**3. Time of check**
- Order: digest, then schema check, then read and materialize (`localCheckpoint(eager)`), then re-digest the same files.
- Any change between the two digests is refused as VERIFY_CHANGED_DURING_READ.
- After that, the returned frames never read the files again. TE "F1 time-of-check" passes, and so does my spec that deletes the data files after return.

**4. Declared-value checks** (counts only; no graph data collected to the driver)

| Check | Refusal code |
|---|---|
| Per-table row count against the manifest `rows` | VERIFY_ROW_COUNT_MISMATCH |
| The files' own Parquet schemas (merged footers) against the manifest schema | VERIFY_SCHEMA_MISMATCH |
| `graphRunId` and `evidenceClass` row values against the manifest | VERIFY_PROVENANCE_MISMATCH |

**5. P2: status.** A manifest status other than COMPLETE is refused as VERIFY_STATUS_NOT_COMPLETE. There is no diagnostic bypass; the unverified `read` stays, documented as UNVERIFIED.

**6. P1: write order**
1. Write the tables.
2. One closed-world listing, plus digests of exactly its data files.
3. Read back only those files; compare with the computed rows, and with `inputFiles`.
4. Second listing and digests: any new, unexpected or changed file sets status VERIFY_FAILED.
5. Write the manifest, last, listing the step-2 files and digests, plus a `publication` block.

Status precedence: INVARIANT_FAILED, then READBACK_FAILED, then VERIFY_FAILED, then COMPLETE.

Defect found and fixed during this work: Spark's `binaryFiles` goes through Hadoop's input filter, which rejects names starting with `_` or `.`. On `_x=1.snappy.parquet` it threw "Input path does not exist". Digests now open each file by explicit path in a task, with a serializable Hadoop configuration, so no path filter applies.

**7. TE-2 outcomes, all passing unedited**

| Test | Result |
|---|---|
| F1 reproduction | No defect |
| F1 time-of-check | Frame unchanged after the rewrite |
| publication-before | READBACK_FAILED |
| publication-after | VERIFY_FAILED; late file not listed |
| status-not-COMPLETE | VERIFY_STATUS_NOT_COMPLETE |
| contract codes | Pass |
| untouched run: rows, schema, provenance, inventory | Pass |
| Run A and Run B (60682/60683) verify against their own manifests | Pass |

**Remaining guarantee and limits of readVerified**
- **Guarantee:** the returned frames hold exactly the rows of the manifest-listed files. Those files' bytes matched the manifest before and after they were read. Their schemas, row counts, run IDs and evidence classes match the manifest. Nothing else in the directory exists apart from legitimate metadata.
- **Limit 1:** the manifest is unsigned, so a consistent rewrite of data files and manifest together is not detected.
- **Limit 2:** a file changed and then restored between the two digest passes is not detected.
- **Limit 3:** materialization holds every table in executor storage. A lost local-checkpoint block fails the job; it never silently re-reads.
- **Limit 4:** more than 32 explicit paths per table makes Spark run a parallel file-listing job (metadata).
- **Limit 5:** the schema check reads all Parquet footers in a Spark job (metadata only).

### C. Integration-level stamping (record 22): DONE

**Manifest block `integration`**

| Field | Value |
|---|---|
| `integrationLevel` | FIXTURE, SYNTHETIC_DERIVED or NARROW_REAL_INPUT; never "integrated" |
| `openGates` | ["G1".."G6"] |
| `workCanonicalization` | IDENTITY_V0_NO_ACCEPTED_WORK_LINK |
| `incompleteWorkRule` / `incompleteWorkRuleStatus` | The FX-COMPLETE-WORK-1 values |
| `fixtureRuleOnRealInputAuthorized` | Whether the authorization flag was passed |
| `limitations` | The 5 stated limits; filled for NARROW_REAL_INPUT |
| `claim` | The claim the level permits |

**Refusal of the fixture rule on real input**
- If the evidence class would be REAL_SAMPLE_DERIVED without `authorizeFixtureRuleOnRealInput`, `CollabGraph.build` refuses with FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED.
- The CLI has a bare flag, `--authorize-fixture-rule-on-real-input`.

**Tests (RealInputGateSpec)**
- They use a test-only RESOLUTION stub and the SYNTHETIC graph relabelled REAL_RESERIALIZED. This exercises the gate only.
- Without the flag: refused.
- With the flag: REAL_SAMPLE_DERIVED, NARROW_REAL_INPUT, the limitations and open gates present.
- The CLI's real mode stays MAPPING_SOURCE_UNAVAILABLE (CollabGraphJobSpec).

### D. Remaining CR-2 findings: DONE

**F3**
- A RESOLUTION mapping needs an evidence class starting with REAL. SYNTHETIC is refused as MAPPING_LABEL_INVALID.
- Tested in ProvenanceRulesSpec.

**F4**
- CLI parser tests cover `--max-component-iterations`, `--max-coreness-rounds`, `--max-path-walk-steps`, `--max-path-depth`, the bare authorization flag, a non-integer value and a repeated flag.
- VERIFY_MANIFEST_MALFORMED tests cover:
  - an unparsable type;
  - a non-object schema entry;
  - table names `..` and `a/b`;
  - an unsupported partitionColumn;
  - a partitioned table declared flat;
  - missing `rows`;
  - non-JSON.

  All are refused; none throws.
- `partitionColumn` is validated: it must be null or `window`, present in the schema, and every file must sit in the declared layout.
- Table names are validated in both write and read: one plain segment, with no separator, `..`, leading `.` or `_`, or glob character.

**F5**
- KnownGraphSpec writes the run once through a lazy value, so every output and verify test is independent of test order.

**F6**
- AqeOnSpec runs the known graph with AQE on and whole-stage codegen on (the production defaults), and again with AQE off.
- Every table and every count is identical between the two.
- Across all execution-start plans and AQE adaptive (final) plan updates, no plan contains BroadcastExchange, BroadcastHashJoin or BroadcastNestedLoopJoin.
- At least one adaptive update was observed, which shows AQE was active.

## TE-1 assertions broken by A or B (route to test-engineer; their files are not edited)
| Location | Assertion | Expected | Got | Cause |
|---|---|---|---|---|
| Te1CoreFixtureSpec.scala:341 | `assertResult("FX-COMPLETE-WORK-0")(window-summary.incompleteWorkRule)` | FX-COMPLETE-WORK-0 | FX-COMPLETE-WORK-1 | Part A rename |
| Te1CoreFixtureSpec.scala:751 | `assertResult(1)(digest.size)` | 1 | 2 | P1 needs two digest passes in `write`: before and after the verified readback |

- Te1CoreFixtureSpec.scala:20 and Te1NewGraphsSpec.scala:452 mention FX-COMPLETE-WORK-0 in comments only.
- No other TE assertion is affected.

## Commands run
All sbt calls used `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. Before each one, a waiter confirmed no java process had cwd under this worktree (`pgrep -x java` plus `/proc/<pid>/cwd`) for 15 s.

| # | Command | Exit | Result |
|---|---|---|---|
| 1 | `sbt fmt "sparkAnalytics/Test/compile"` | 0 | Compiled, including TE sources |
| 2 | `sbt "sparkAnalytics/test"` | 1 | 262 run, 259 passed, 3 failed: the 2 TE assertions above, plus TE "publication-before", which exposed the `binaryFiles` defect (fixed) |
| 3 | `sbt fmt "sparkAnalytics/testOnly scholarchain.adversarial.spark.collab.Te1ReaderContractSpec scholarchain.spark.collab.KnownGraphSpec scholarchain.spark.collab.NoCollectSpec scholarchain.spark.collab.FailClosedSpec"` | 0 | 45 passed, 0 failed |
| 4 | Gate 1: `sbt fmt` | 0 | Nothing reformatted |
| 5 | Gate 2: `sbt "sparkAnalytics/test"` | 1 | 262 run, 260 passed, 2 failed, 18 suites, 16m25s |
| 6 | Gate 3, run A: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --synthetic-known-graph w7 --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021 --path-pairs-file <res>/collab/known-graph-path-pairs.tsv --supplied-partition-file <res>/collab/known-graph-supplied-partition.tsv --supplied-partition-label reference-ABC-DEF-G --graph-run-id run-00000000000000000000000000060684 --checkpoint-dir <out>/checkpoints/synthetic-60684 --out <out>/synthetic"` | 0 | |
| 7 | Gate 3, run B: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export <res>/graph-export --mapping-kind fixture --fixture-mapping <res>/collab/s2-fixture-mapping.tsv --windows 1973-1999,2000-2022,1973-2022 --compare 1973-1999>2000-2022 --path-pairs-file <res>/collab/s2-path-pairs.tsv --graph-run-id run-00000000000000000000000000060685 --checkpoint-dir <out>/checkpoints/s2-60685 --out <out>/s2"` | 0 | |
| 8 | Gate 3, verify A: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/synthetic/run=run-00000000000000000000000000060684"` | 0 | ACCEPTED 19 tables |
| 9 | Gate 3, verify B: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/s2/run=run-00000000000000000000000000060685"` | 0 | ACCEPTED 18 tables |

Path placeholders: `<res>` = /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/resources and `<out>` = /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run.

## Test results (gate 2, per suite: tests / failed)
| Suite | Tests | Failed |
|---|---|---|
| KnownGraphSpec | 27 | 0 |
| UncertaintySpec | 26 | 0 |
| InputIntegritySpec | 17 | 0 |
| FailClosedSpec | 8 | 0 |
| ProvenanceRulesSpec | 6 | 0 |
| RealInputGateSpec | 2 | 0 |
| AqeOnSpec | 2 | 0 |
| S2EndToEndSpec | 7 | 0 |
| CollabGraphJobSpec | 5 | 0 |
| CommunityReproducibilitySpec | 4 | 0 |
| NoCollectSpec | 1 | 0 |
| GraphExportReaderSpec | 77 | 0 |
| GraphExportReaderBoundSpec | 15 | 0 |
| SparkCompatibilitySpec | 5 | 0 |
| **Mine, total** | **202** | **0** |
| TE: Te1CoreFixtureSpec | 32 | 2 (:341, :751) |
| TE: Te1AdversarialInputSpec | 8 | 0 |
| TE: Te1NewGraphsSpec | 11 | 0 |
| TE: Te1ReaderContractSpec | 9 | 0 (the 4 TE-2 failures now pass) |
| **TE, total** | **60** | **2** |

## Validation results: local runs (Spark local[2]) and readVerified
**Run A, SYNTHETIC**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060684/collab-graph-run-manifest.json
- SHA-256: 4f2194b4f2ad2c7fa0f13fd9865feae8233f936b0071d244532e4286fdf04df3
- Status COMPLETE; invariants 32/32; write-time readback 19/19.
- integrationLevel FIXTURE; openGates G1–G6; publication verified true, with no unexpected or changed files.
- readVerified: ACCEPTED, 19 tables.

**Run B, SYNTHETIC_DERIVED (not real integration)**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060685/collab-graph-run-manifest.json
- SHA-256: 4c13e1c9a893777c78095ce00e257bbf91a3e4ead40746c80c557cee392092a2
- Status COMPLETE; invariants 32/32; write-time readback 18/18.
- integrationLevel SYNTHETIC_DERIVED; publication verified true.
- readVerified: ACCEPTED, 18 tables.

**Earlier manifests unchanged:** 60680 34066dfc…, 60681 dcdf9fb7…, 60682 a8864075…, 60683 01c25a6e….

## Files
**Created**
- /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/RealInputGateSpec.scala
- /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/AqeOnSpec.scala
- This report.

**Modified** (relative to /home/namkhanh/ScholarChain-phase06/modules/spark/src/)

| File | Change |
|---|---|
| main/scala/scholarchain/spark/collab/CollabModel.scala | A constants, integration constants, config flag, refusal codes |
| main/scala/scholarchain/spark/collab/CollabGraph.scala | R5, summaries, C refusal, integrationLevelOf |
| main/scala/scholarchain/spark/collab/CollabOutputs.scala | B inventory, verified read, publication order, digests, integration block |
| main/scala/scholarchain/spark/collab/MentionMapping.scala | F3 |
| main/scala/scholarchain/spark/collab/CollabGraphJob.scala | Bare authorization flag |
| test/scala/scholarchain/spark/collab/CollabGraphLocalRun.scala | `--verify-run` |
| test/scala/scholarchain/spark/collab/KnownGraphSpec.scala | |
| test/scala/scholarchain/spark/collab/UncertaintySpec.scala | |
| test/scala/scholarchain/spark/collab/InputIntegritySpec.scala | |
| test/scala/scholarchain/spark/collab/CollabGraphJobSpec.scala | |
| test/scala/scholarchain/spark/collab/ProvenanceRulesSpec.scala | |
| test/scala/scholarchain/spark/collab/NoCollectSpec.scala | |
| test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala | |

**Not mine and not touched:** build.sbt, .scalafmt.conf, tests/adversarial/spark/**.

## Remaining contract fields
**ASSUMPTIONS**
- Materialization uses `localCheckpoint`, an eager mechanism equivalent to a checkpoint that needs no checkpoint directory in the consumer's session.
- The table-name rule also rejects a leading `.` or `_`, and `:`.

**RISKS**
- readVerified's cost scales with the data: every table is materialized, and every file is read twice.
- More than 32 explicit paths per table triggers a Spark parallel-listing job.
- The other readVerified limits are listed in section B.
- WINDOW evidenceWorkIds are large at real scale.
- Open as before: N5, N7, N8 and N9.

**MANUAL ACTION REQUIRED**
- Route Te1CoreFixtureSpec:341 and :751 to test-engineer.
- After that: the full `sbt check` once repairs are frozen, then CR-3.

**BLOCKED-ON OWNER:** test-engineer, for the two TE-1 assertions only.

**BLOCKED-ON EVIDENCE:**
- `Expected "FX-COMPLETE-WORK-[0]", but got "FX-COMPLETE-WORK-[1]" (Te1CoreFixtureSpec.scala:341)`
- `Expected 1, but got 2 (Te1CoreFixtureSpec.scala:751)`

**NEXT GATE:** TE-2b updates those two lines, then a rerun of `sparkAnalytics/test`, then the full `sbt check`, then CR-3.
