# TE-2 reader reproduction, and the SP-3 repair order (orchestrator)

## TE-2 (test-engineer) result, condensed by the orchestrator

- **Status.** COMPLETE. Production code was frozen for the whole of TE-2, and no file outside `tests/adversarial/spark/**` changed.
- **Files.**
  - New: `Te1ReaderContractSpec.scala` (9 tests).
  - Changed: `Te1Support.scala` (the Spark-visibility rule, established by execution, and a deterministic in-task planting trigger).
  - Changed: `Te1CoreFixtureSpec.scala`. Its own verifier's blind spot is fixed: it now treats a file as data by the way Spark reads it.
- **Commands.** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt "sparkAnalytics/testOnly scholarchain.adversarial.spark.collab.*"`, run twice.

  | Run | Exit | Tests | Passed | Failed | Notes |
  |---|---|---|---|---|---|
  | 1 | 1 | 60 | 54 | 6 | 2 of the failures were test defects; test-engineer fixed them |
  | Final | 1 | 60 | 56 | **4** | All 4 in `Te1ReaderContractSpec` |

  Logs: `te2-run4.out.txt` (`3d3ebda3…8680`) and `te2-run5.out.txt` (`04373a0f…7df9`). The orchestrator re-read the four FAILED lines and the V01, V02 and V06 lines in the final log.
- **Spark on the classpath:** 3.5.8.

### F1: REPRODUCED by execution

On Spark 3.5.8, local file system, readVerified accepts a run in each of these cases:
- **V01:** a valid Parquet file `canonical-authorships/_x=1.snappy.parquet`.
- **V02:** `coauthor-edges/window=2020-2021/_x=1.snappy.parquet`.
- **V06:** `canonical-authorships/_SUCCESS=1.snappy.parquet`.

In each case the returned data contains the forged row: 6 rows where 5 are declared, 4 where 3 are declared, and 6 where 5 are declared. Unverified `read` and plain `spark.read` show the same rows.

- **Cause.** `dataFiles` skips every name that starts with `_` or `.`. Spark skips a path component only if it starts with `.`, ends with `._COPYING_`, or starts with `_` and contains no `=`.
- **No silent omission.** No variant made declared rows disappear behind a successful verification.
- **Fail-safe variants.** Spark ignored, or readVerified refused as UNLISTED, these variants:
  - `.`-prefixed files and directories;
  - a `_` name without `=`;
  - `_metadata` and `_common_metadata`;
  - `_temporary` and `._COPYING_`;
  - nested directories;
  - an extra partition directory;
  - a root-level `_x=1` file in a partitioned table.

### Further reproduced defects (owner spark-engineer)

| ID | Defect | Evidence |
|---|---|---|
| F1b | Time of check versus time of use. readVerified returns lazy DataFrames over a directory listing. A listed part rewritten after verification, with its `.crc` sidecar removed as on S3, is read unverified: 1 forged row, and declared rows silently dropped. | Test "F1 time-of-check…" |
| P1 | Publication. `write` decides COMPLETE from an unverified readback, then digests a fresh listing. A part file that appears between the two is listed, digested and published COMPLETE, and readVerified then accepts it. | Test "publication: data planted after the write-time readback…" |
| P2 | readVerified ignores the manifest status. It accepts an INVARIANT_FAILED run, and a READBACK_FAILED one, as verified. | Test "publication: readVerified refuses a run whose manifest status is not COMPLETE" |

### What the reader checks today

| Check | Status |
|---|---|
| Missing, extra (normal name), renamed or modified files | Refused with specific codes |
| SHA-256 and bytes | Checked at check time only |
| Per-table row count against the manifest | **Not checked** |
| Schema | Applied as the read schema, not compared against the files |
| Provenance values against the manifest | **Not checked** |
| Table inventory against the manifest | Checked |
| A missing or emptied table passing as valid-empty | Cannot happen |
| Genuinely empty tables, `_SUCCESS`, `.crc` sidecars, `window=` directories | Accepted |

**Run A versus Run B.** Run A (60682, 19 tables) and Run B (60683, 18 tables) each verify against their own manifest. They differ only in `partition-comparison`, which exists only when a supplied partition is set: Run A's `parameters.suppliedPartition` is set, and Run B's is null.

## Orchestrator rulings

- **P2.** A verified read is a consumer contract, so a run that is not COMPLETE must be refused by default. A diagnostic read of a failed run may exist only as an explicit, separately named option, and its result must not be labelled verified.
- **Repairs must be structural, not filename-only:**
  - one listing;
  - a closed-world inventory: every file present under a table must be listed in the manifest or be legitimate metadata;
  - reading only the verified files;
  - materialization bracketed by verification;
  - publication only after verification of exactly the published files.

## SP-3 order to spark-engineer

Dispatched with this record. Owned paths: `modules/spark/**`. Target `sparkAnalytics`: Scala 2.12, core212 only, no `modules/core` change. No commit, no marker, no full `sbt check`. Do not edit test-engineer's files; report any of its assertions you break.

### A. Fixture-policy contract `FX-COMPLETE-WORK-1` (record 21; CR-2 F2)

1. Rename the rule ID to `FX-COMPLETE-WORK-1`.
2. Set the status to `FIXTURE_RULE_SELECTED_BY_CONTINUATION_2026-11-13 (record 21); NOT_ACCEPTED_REAL_DATA_POLICY; real rule PENDING (D4, entity-resolution-engineer)`.
3. The detail text must state R1–R6. Remove "pending human confirmation" wording that is now superseded.
4. R5: keep every applicable reason, not only the primary one:
   - `exclusionReasons` (an array, in precedence order) next to the primary `exclusionReason`;
   - per-reason affected mention IDs on work-inclusion, for example `integrityRejectedMentionIds`, `unresolvedMentionIds`, `conflictMentionIds`, `mappingRejectedMentionIds` and `uncoveredMentionIds`;
   - keep the per-class counts and the evidence rows.
5. Summary text: name every exclusion cause.
6. Tests:
   - a work with several applicable reasons keeps all of them, and its primary reason follows the precedence;
   - G on w6 stays a node in all applicable windows;
   - the values in records 02, 08 and 13 are unchanged.

### B. Reader and publication hardening (F1, F1b, P1, P2, and the unchecked rows, schema and provenance)

1. readVerified does exactly one listing per run directory. The inventory is closed-world. Every file under a table directory, at any depth, must be either:
   - a manifest-listed data file, or
   - legitimate metadata: `_SUCCESS`, or the `.crc` sidecar of a listed file.

   Anything else is refused with `VERIFY_UNLISTED_FILE`, whether or not Spark would read it. This must hold for TE-2's variants V01–V18. The rule must not depend on guessing Spark's filename filter.
2. Read only the verified files, by explicit paths with `basePath`, so that partition columns still resolve. Use the schema from the manifest.
3. Close the time-of-check gap:
   - materialize the verified tables, using a reliable checkpoint or an equivalent eager mechanism;
   - then re-verify the digests of the same files;
   - if anything changed, refuse.

   Document the remaining guarantee precisely.
4. Check what the manifest declares, without collecting graph data to the driver:
   - row counts per table against the manifest's `rows`;
   - schema against the manifest;
   - `graphRunId` and `evidenceClass` values against the manifest: a count of mismatching rows must be 0.
5. P2: refuse a status that is not COMPLETE, with a new code such as `VERIFY_STATUS_NOT_COMPLETE`.
6. P1: `write` must publish COMPLETE only after a verified readback of exactly the digested file set. Order:
   1. write the tables;
   2. one listing and the digests;
   3. read back only those files and compare them with the computed rows;
   4. re-list, to confirm there are no unexpected or changed files;
   5. write the manifest.

   Otherwise the status is `READBACK_FAILED` or a new `VERIFY_FAILED`, never COMPLETE.
7. All of TE-2's four failing tests must pass without edits to them. A fix judged only by filename does not count.

### C. Integration-level stamping (record 22)

1. Add a manifest block, for example `integration`, with:
   - `integrationLevel`: `FIXTURE`, `SYNTHETIC_DERIVED` or `NARROW_REAL_INPUT`, and never "integrated" while gates are open;
   - `openGates`: the G1–G6 IDs still open;
   - `workCanonicalization`: `IDENTITY_V0_NO_ACCEPTED_WORK_LINK`;
   - `incompleteWorkRule` with its status.
2. When the evidence class would be `REAL_SAMPLE_DERIVED`, refuse to apply a fixture incomplete-work rule unless the caller passes an explicit authorization flag, for example `--authorize-fixture-rule-on-real-input`. With the flag, stamp `NARROW_REAL_INPUT` and list the limitations.
3. Test both paths through `CollabGraph.build`, using a test-only RESOLUTION mapping stub with REAL input. The CLI real mode stays `MAPPING_SOURCE_UNAVAILABLE`.

### D. Remaining CR-2 findings

- **F3.** A RESOLUTION mapping must have a real evidence class. Refuse SYNTHETIC. Test it.
- **F4.**
  - Feature tests for `--max-component-iterations`, `--max-coreness-rounds` and `--max-path-walk-steps`, through the CLI argument parser.
  - `VERIFY_MANIFEST_MALFORMED` tests, including a malformed schema entry. That must be refused, not thrown.
  - Use or validate `partitionColumn`.
  - Refuse table names that contain path separators, `..` or absolute paths.
- **F5.** Make the readVerified spec independent of test order.
- **F6.** Add a spec that runs the known graph with AQE ON, the production default, using the production session settings. Assert identical results to the AQE-off run, and that no broadcast exchange appears in the final plans (check `AdaptiveSparkPlanExec` final plans). If the AQE-on check reveals a broadcast, fix it.

### Gate (JDK 17, sbt waiter as before)

1. `sbt fmt`.
2. `sbt "sparkAnalytics/test"`. Report per-suite counts, with test-engineer's suites listed separately. Report any of TE's assertions broken by A or C, for example a literal `FX-COMPLETE-WORK-0`.
3. Local runs A and B with new IDs `run-…60684` (A) and `run-…60685` (B), under the same output roots. Then readVerified both and report the result.

### Report

- Write the full report to `modules/spark/target/phase06-local-run/sp3-report.md`.
- Also send it through the normal hand-back.
- Include:
  - per-item disposition;
  - exact commands and exit codes;
  - manifest paths and SHA-256;
  - the remaining guarantees and limits of readVerified.
