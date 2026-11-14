# SP-4 report (PHASE-06-LOCAL-PREP-01), spark-engineer

```text
STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-4, record 26 items 1-10 (CR-3 REQUEST_CHANGES).
  Target: sparkAnalytics, Scala 2.12, core212 only.
  No modules/core change: git diff --quiet -- modules/core passes.
  No commit, no marker, no full sbt check.
  No record 02/08/13 value changed.
  No file under tests/adversarial/spark changed: 0 files newer than the SP-4 start.
```

## Headline
- Full `sparkAnalytics/test`: 277 tests, 277 passed, 0 failed, 0 pending, 19 suites, exit 0. This includes all 4 test-engineer suites (62 tests). No TE assertion is broken.
- **B1:** each of the three fail-closed branches now has a deterministic test.
  - A mutation run proves each test fails when its branch is removed. All three branches were disabled together, and the three tests failed 3 of 3.
  - The source was then restored byte for byte (sha256 check OK).
- Runs 60686 (A) and 60687 (B) are COMPLETE, and readVerified accepts them with 19 and 18 tables.

## Per-item disposition

### 1. B1: DONE (ReaderHardeningSpec)

**(a) write VERIFY_FAILED**
- Setup:
  - A test-only trigger table is written last.
  - Its nondeterministic UDF plants a valid Parquet file, `coauthor-edges/window=2020-2021/part-99999-late.snappy.parquet`.
  - The UDF fires only once the trigger table's own `_SUCCESS` exists. That is during its readback: after the first listing and digests, before the second listing.
- Assertions:
  - `readbackPassed` is true;
  - status is `VERIFY_FAILED`;
  - `publication.verified` is false;
  - `publication.changedAfterReadback` is exactly the late file;
  - the late file is not listed in the outputs;
  - readVerified returns VERIFY_STATUS_NOT_COMPLETE.
- Mutation (`verified = true`): fails with `Expected "[VERIFY_FAILED]", but got "[COMPLETE]"`.

**(b) VERIFY_UNREAD_FILE**
- Setup:
  - A copy of an existing part, named `.x.parquet`, is added to `coauthor-edges/window=2020-2021`. That table also keeps its visible files.
  - It is listed in the manifest with its true byte count and SHA-256.
  - The declared rows are unchanged.
- Assertions: refused with VERIFY_UNREAD_FILE, and the detail names the file.
- Mutation (branch disabled): fails with `Expected Left("VERIFY_UNREAD_FILE"), but got Right(Map(...))`. The run would otherwise verify.

**(c) VERIFY_CHANGED_DURING_READ: deterministic**
- `CollabOutputs.afterMaterializationHook` is a `private[collab]` test-only seam. It is inert unless set, and production code never sets it. It runs exactly between materialization and the second digest pass.
- The test's hook appends one byte to a listed canonical-authorships part and removes the part's sidecar.
- Assertions:
  - refused with VERIFY_CHANGED_DURING_READ, and the detail names the file;
  - with the seam inert again, an untouched copy verifies.
- Mutation: fails with `Expected Left("VERIFY_CHANGED_DURING_READ"), but got Right(Map(...))`.
- Log: `/tmp/claude-1000/-home-namkhanh-ScholarChain-phase06/3bde9c2e-9e3f-4834-a7c3-f44489297f4d/scratchpad/sp4-mutation.log`.

### 2. N1: DONE
- **R3, literal reading.** NO_AUTHOR_MENTIONS applies only when a work has zero mention rows of any validity. This is counted from the distinct input rows on the work, rejected rows included.
- **Distinct values.**
  - Per-reason mention IDs use `collect_set`.
  - Per-class counts and the integrity-rejected count use `countDistinct(mentionId)`.
  - Every rejected row stays in rejected-records.
- **Tests (InputIntegritySpec):**
  - x8, whose only row is rejected: reasons are `[INCOMPLETE_INTEGRITY_REJECTED_MENTION]`, with its mention ID.
  - x9, with no rows: reasons are `[NO_AUTHOR_MENTIONS]`.
  - y6: B's mention has two conflicting rows. The result is one ID, a count of 1, and reasons `[INTEGRITY]`. Both rows stay CONFLICTING_MENTION_ROWS rejected records.

### 3. N2: DONE
- In readAndMaterialize, each table's input files are checked in both directions against the verified set:
  - verified but not read;
  - read but not verified.
- The check runs on the very frame that is then materialized.
- readVerified refuses a run path holding a Hadoop path-list or glob character, with the new code VERIFY_PATH_INVALID.
- Tests: B1b (unread), and a path `glob{1}/run` refused as VERIFY_PATH_INVALID.

### 4. N3: DONE
- Every declared table must have `<table>/_SUCCESS` present in the closed-world listing, which also means its directory exists. This includes tables declared with `files: []`. Otherwise the run is refused with VERIFY_MISSING_FILE.
- `write` also requires every table's `_SUCCESS` at the second listing, or the status is VERIFY_FAILED.
- Tests:
  - A written run with an extra declared-empty windowed table, `probe-empty`, verifies and returns an empty frame.
  - The same run with that table's directory deleted is refused with VERIFY_MISSING_FILE.
  - The same run with only its `_SUCCESS` deleted is refused with VERIFY_MISSING_FILE.

### 5. N4: DONE
- `CollabGraph.build` refuses with FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED whenever `mapping.kind` is RESOLUTION and there is no authorization, whatever the input class.
- An evidence class of UNCLASSIFIED is refused with the new code EVIDENCE_UNCLASSIFIED.
- Tests (RealInputGateSpec):
  - RESOLUTION over SYNTHETIC input, and over REAL_RESERIALIZED input, without the flag: both refused.
  - RESOLUTION over input of class OTHER, with the flag: EVIDENCE_UNCLASSIFIED.

### 6. N6: DONE

**Job groups**

| Job group | What runs there |
|---|---|
| `DigestJobGroupId` | Digest collects only |
| `FooterJobGroupId` (`scholarchain.collab-graph.verify.footers`) | The Parquet footer schema merge |
| `VerifyJobGroupId` (`scholarchain.collab-graph.verify`) | Reads, materialization, counts |

- A job-recording test on readVerified observed:

  | Job group | Jobs observed |
  |---|---|
  | `DigestJobGroupId` | Exactly 2, both `collect at CollabOutputs.scala` |
  | `FooterJobGroupId` | `parquet at CollabOutputs.scala` |
  | `VerifyJobGroupId` | `localCheckpoint at` and `count at` only, no collect-type call site |

  No job ran outside these three groups.

**Manifest checksum.** A manifest that disagrees with its `.crc` sidecar is refused with VERIFY_MANIFEST_MALFORMED instead of throwing. Tested.

**Symbolic links**
- On a local file system, any symbolic link under the run directory is refused with VERIFY_PATH_INVALID. The check walks with java.nio and does not follow links.
- Tested with a file link, and with a directory link that forms a cycle; the cycle is refused without looping.
- For non-local schemes no link check is made, and this is documented. Object stores have no symbolic links.

### 7. N7: DONE
`s2-fixture-mapping.tsv` line 4 now names FX-COMPLETE-WORK-1, with "(record 21; superseding FX-COMPLETE-WORK-0)".

### 8. The 18-table contract: DONE
- S2EndToEndSpec now writes its run once, lazily.
- A new test runs readVerified on that self-contained S2 run and checks:
  - 18 tables, with no partition-comparison table;
  - every table's row count equals the manifest's `rows`;
  - every table equals the computed rows.

### 9. Gate: DONE (below)

### 10. Report: this file, written first.

## Remaining guarantees and limits of readVerified (updated)
**Guarantee.** The returned frames hold exactly the rows of the manifest-listed files, and:
- their bytes matched the manifest before and after they were read;
- Spark read exactly those files (checked both ways);
- their schemas, row counts, run IDs and evidence classes match the manifest;
- every declared table, empty ones included, has its directory and `_SUCCESS`;
- nothing else is in the run directory apart from legitimate metadata;
- on a local file system, no symbolic link is present.

**Limits**
- The manifest is unsigned, so a consistent rewrite of data files and manifest together is not detected.
- A file changed and restored between the two digest passes is not detected.
- Materialization holds every table in executor storage.
- Symbolic links are checked only on the local file system.
- More than 32 explicit paths per table runs a Spark parallel-listing job (metadata).

## Test-engineer assertions broken
None. All 4 TE suites pass in the gate run: 62 tests, 0 failed.

## Commands run
Every sbt call used `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. Before each, a waiter confirmed that no java process had its cwd under this worktree for 15 s (`pgrep -x java` plus `/proc/<pid>/cwd`).

| # | Command | Exit | Outcome |
|---|---|---|---|
| 1 | `sbt fmt "sparkAnalytics/testOnly …ReaderHardeningSpec …InputIntegritySpec …RealInputGateSpec …S2EndToEndSpec …KnownGraphSpec scholarchain.adversarial.spark.collab.Te1ReaderContractSpec"` | 1 | Compile error, Scala 2.12 parse of `var x: Path => Unit = _ => ()`; fixed as `(_: Path) => ()` |
| 2 | The same command | 0 | 77 passed, 0 failed |
| 3 | Mutation run, see below | 1 | 3 of 3 failed, as intended |
| 4 | Gate 1: `sbt fmt` | 0 | Nothing reformatted |
| 5 | Gate 2: `sbt "sparkAnalytics/test"` | 0 | 277 passed, 0 failed, 19 suites, 16m58s |
| 6 | Run A: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --synthetic-known-graph w7 --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021 --path-pairs-file <res>/collab/known-graph-path-pairs.tsv --supplied-partition-file <res>/collab/known-graph-supplied-partition.tsv --supplied-partition-label reference-ABC-DEF-G --graph-run-id run-00000000000000000000000000060686 --checkpoint-dir <out>/checkpoints/synthetic-60686 --out <out>/synthetic"` | 0 | COMPLETE |
| 7 | Run B: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export <res>/graph-export --mapping-kind fixture --fixture-mapping <res>/collab/s2-fixture-mapping.tsv --windows 1973-1999,2000-2022,1973-2022 --compare 1973-1999>2000-2022 --path-pairs-file <res>/collab/s2-path-pairs.tsv --graph-run-id run-00000000000000000000000000060687 --checkpoint-dir <out>/checkpoints/s2-60687 --out <out>/s2"` | 0 | COMPLETE |
| 8 | Verify A: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/synthetic/run=run-00000000000000000000000000060686"` | 0 | ACCEPTED, 19 tables |
| 9 | Verify B: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/s2/run=run-00000000000000000000000000060687"` | 0 | ACCEPTED, 18 tables |

The mutation run (command 3):
1. Back up `CollabOutputs.scala`.
2. Use `sed` to disable the three branches:
   - line 245: `verified = true`;
   - line 705: `if (false && …)`;
   - line 719: `if (false && …)`.
3. Run `sbt "sparkAnalytics/testOnly scholarchain.spark.collab.ReaderHardeningSpec -- -z B1"`.
4. Restore the backup and check it with `sha256sum -c` (OK, `2c702798…c869`).

Path placeholders: `<res>` = /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/resources and `<out>` = /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run.

## Test results (gate 2, per suite: tests / failed)
**My suites**

| Suite | Tests | Failed |
|---|---|---|
| KnownGraphSpec | 27 | 0 |
| UncertaintySpec | 26 | 0 |
| InputIntegritySpec | 18 | 0 |
| ReaderHardeningSpec | 9 | 0 |
| FailClosedSpec | 8 | 0 |
| S2EndToEndSpec | 8 | 0 |
| ProvenanceRulesSpec | 6 | 0 |
| RealInputGateSpec | 4 | 0 |
| CollabGraphJobSpec | 5 | 0 |
| CommunityReproducibilitySpec | 4 | 0 |
| AqeOnSpec | 2 | 0 |
| NoCollectSpec | 1 | 0 |
| GraphExportReaderSpec | 77 | 0 |
| GraphExportReaderBoundSpec | 15 | 0 |
| SparkCompatibilitySpec | 5 | 0 |
| **Total** | **215** | **0** |

**Test-engineer suites**

| Suite | Tests | Failed |
|---|---|---|
| Te1CoreFixtureSpec | 32 | 0 |
| Te1ReaderContractSpec | 11 | 0 |
| Te1NewGraphsSpec | 11 | 0 |
| Te1AdversarialInputSpec | 8 | 0 |
| **Total** | **62** | **0** |

## Validation results
**Run A (SYNTHETIC)**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060686/collab-graph-run-manifest.json
- SHA-256: 66966df7f77f519081834a5efeb4e42df051e876ddea6c8d05dddb5765fa5c5b
- Status COMPLETE, invariants 32/32, readback 19/19, integrationLevel FIXTURE, publication.verified true.
- readVerified: ACCEPTED, 19 tables.

**Run B (SYNTHETIC_DERIVED, not real integration)**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060687/collab-graph-run-manifest.json
- SHA-256: af556d26863a7c5c8e1ac16432c4025279d5314116d3b9ad2a19d141d03a1b97
- Status COMPLETE, invariants 32/32, readback 18/18, integrationLevel SYNTHETIC_DERIVED, publication.verified true.
- readVerified: ACCEPTED, 18 tables.

**Earlier manifests, unchanged:** 60680 34066dfc…, 60681 dcdf9fb7…, 60682 a8864075…, 60683 01c25a6e…, 60684 4f2194b4…, 60685 4c13e1c9….

## Files
**Created**
- /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/ReaderHardeningSpec.scala
- This report.

**Modified** (relative to /home/namkhanh/ScholarChain-phase06/modules/spark/src/)

| File | Changes |
|---|---|
| `main/scala/scholarchain/spark/collab/CollabOutputs.scala` | `_SUCCESS` required; both-way input-file check on the materialized frame; run-path glob refusal; symlink refusal; manifest checksum refusal; Verify and Footer job groups; test-only seam; restructured reader |
| `main/scala/scholarchain/spark/collab/CollabGraph.scala` | N1 literal R3 and distinct IDs and counts; N4 refusals |
| `main/scala/scholarchain/spark/collab/CollabModel.scala` | Refusal codes `EVIDENCE_UNCLASSIFIED` and `VERIFY_PATH_INVALID` |
| `test/resources/collab/s2-fixture-mapping.tsv` | N7 comment |
| `test/scala/scholarchain/spark/collab/InputIntegritySpec.scala` | |
| `test/scala/scholarchain/spark/collab/RealInputGateSpec.scala` | |
| `test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala` | |

## Remaining contract fields
**ASSUMPTIONS**
- **Seam choice.** B1(c) uses a production-object seam that is inert unless set. I chose it over a test file system because it is fully deterministic and needs no build change.
- **Symlink scope.** The symlink check covers local file systems only.
- **Refusal codes.**

  | Case | Code |
  |---|---|
  | Symlink, glob path | `VERIFY_PATH_INVALID` |
  | A missing `_SUCCESS` | `VERIFY_MISSING_FILE` |

**RISKS**
- readVerified's cost scales with the data (materialization, two digest passes).
- The other readVerified limits are listed above.
- WINDOW evidenceWorkIds are large at real scale.
- Still open: N5 (TE self-contained Run A/B, owned by test-engineer under TE-3), and earlier N5, N7, N8 and N9.

**MANUAL ACTION REQUIRED:** TE-3, then the full `sbt check`, then CR-4.

**BLOCKED-ON OWNER:** none.

**BLOCKED-ON EVIDENCE:** none.

**NEXT GATE:** TE-3 (record 26), then the full `sbt check` on the frozen tree, then a code-reviewer pass on the final diff.
