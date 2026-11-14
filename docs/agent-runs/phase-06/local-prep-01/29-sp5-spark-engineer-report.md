# SP-5 report (PHASE-06-LOCAL-PREP-01), spark-engineer

```text
STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-5, record 28 items 1-5 (CR-4 REQUEST_CHANGES).
  Target sparkAnalytics: Scala 2.12, core212 only.
  No modules/core change: git diff --quiet -- modules/core passes.
  No commit, no marker, no full sbt check.
  No value of records 02, 08 or 13 changed.
  No file under tests/adversarial/spark changed (0 files newer than the SP-5 start).
```

## Headline
- The full `sparkAnalytics/test` passed: 282 tests, 282 passed, 0 failed, 0 pending, 19 suites, exit 0. The test-engineer suites are included: 64 tests, none broken.
- B2 and N-a each have a test that fails under a mutation:
  - B2: R1 and the invariant reverted to the SP-4 distinct count.
  - N-a: write's unread-file branch disabled.
  - Both files were restored and verified by sha256 (OK).
- Runs 60688 (A) and 60689 (B) are COMPLETE. readVerified accepts them: 19 and 18 tables.

## Per-item disposition

### 1. B2: FIXED (CollabGraph.scala)

**What decides R1 now.** The rejected-row aggregation per work produces:

| Column | Meaning | Used for |
|---|---|---|
| `integrityRejectedRowCount` | `count(*)` of integrity-rejected rows, null mentionIds included | Deciding R1 |
| `integrityRejectedNullIdRowCount` | Rows whose mentionId is null | Reporting |
| `integrityRejectedMentionCount` | Distinct non-null mention IDs | Reporting |
| `integrityRejectedMentionIds` | Sorted distinct non-null IDs | Reporting |

- The zero-check invariant ("no INCLUDED work has a rejected mention row…") now uses `integrityRejectedRowCount`, the same value that decides R1.
- **How a null-ID row stays visible:**
  - work-inclusion carries `integrityRejectedNullIdRowCount` and `integrityRejectedRowCount`;
  - the row itself stays in rejected-records as `recordKind` MENTION, its workId, `recordKey` null, reason INVALID_MENTION_ID.
- **Rule text.** The R1 sentence of `CollabModel.IncompleteWorkRuleDetail` now says "counted as rows, a row with a null mention ID included".

**Test (InputIntegritySpec).** Input: y7 (2020) has A and C, both valid and ACCEPTED, plus one row with `mentionId = null`. The test asserts:
- y7 is EXCLUDED with reasons `[INCOMPLETE_INTEGRITY_REJECTED_MENTION]`;
- `integrityRejectedRowCount` 1, `integrityRejectedNullIdRowCount` 1, `integrityRejectedMentionCount` 0, IDs `[]`, `mentionCount` 2;
- every invariant holds;
- the rejected record is present (MENTION, y7, null key, INVALID_MENTION_ID);
- y7 has no canonical authorship.

**Mutation.** Line 635 was set back to `rejectedN` and line 704 back to `integrityRejectedMentionCount`, which is the SP-4 behaviour. The test then fails: `Expected "[EX]CLUDED", but got "[IN]CLUDED" (InputIntegritySpec.scala:505)`.

### 2. N-a: TESTED (ReaderHardeningSpec)

**Setup**
- A test-only trigger table is written last.
- On its first evaluation, its own write, it copies a canonical-authorships part to `canonical-authorships/.x.parquet`. That is after every other table is written and before the first listing.
- The copy is classified as a data file, then digested and listed. Spark does not read it, so the rows alone would still match.

**Assertions**
- `readbackPassed` is false.
- Status READBACK_FAILED.
- The manifest lists `canonical-authorships/.x.parquet`.
- readVerified gives VERIFY_STATUS_NOT_COMPLETE.

**Mutation.** Write's unread count was multiplied by 0. The test then fails: `w.readbackPassed was true (ReaderHardeningSpec.scala:432)`.

### 3. N-b: REFUSED (closed world on directories)

**Listing**
- The listing is still one recursive walk of the raw file system, but it now returns directories as well as files.

**Legitimate directories**
- A declared table's directory.
- For a partitioned table, a `<table>/<column>=<value>` directory that holds a data file. For the reader that file must be manifest-listed.
- Any other directory, empty or not, is unexpected. readVerified refuses it with VERIFY_UNLISTED_FILE, with the detail `<dir>/`. In write, it gives VERIFY_FAILED.

**Test.** Four cases are each refused, naming the directory:
- `stray/`
- `canonical-authorships/extra/`
- an empty `coauthor-edges/window=2099-2099/`
- `coauthor-edges/window=2020-2021/nested/`

The untouched run, with its `window=` directories, verifies.

**Docs.** The guarantee text now says the run directory held no other file or directory.

### 4. N-c, N-d, N-e: DOCS CORRECTED

| Item | File | Correction |
|---|---|---|
| N-c | CollabOutputs.scala, readVerified KDoc | Steps renumbered to the code's exact order: 1 glob in the path; 2 manifest exists; 3 symlinks (local); 4 manifest reads and parses; 5 status; 6 closed-world listing of files and directories; 7 digests; 8 schema; 9 read, input-file check both ways, materialize, re-digest; 10 rows and provenance |
| N-d | CollabOutputs.scala, `afterMaterializationHook` KDoc | States that `private[collab]` restricts it in Scala source only; in bytecode it is public, so Java code or reflection could still set it |
| N-e | CollabGraphJob.scala | The exit-code doc now reads: 1 = written with a status other than COMPLETE (INVARIANT_FAILED, READBACK_FAILED or VERIFY_FAILED) |

The Inventory KDoc also now describes the directory rule.

### 5. Gate: DONE (below)

## Test-engineer assertions broken
None. All 4 TE suites pass: 64 tests, 0 failed.

## Commands run
Every sbt call used `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. Before each, a waiter confirmed that no java process had its cwd under this worktree for 15 s (`pgrep -x java` plus `/proc/<pid>/cwd`).

| # | Command | Exit | Result |
|---|---|---|---|
| 1 | `sbt fmt "sparkAnalytics/testOnly scholarchain.spark.collab.InputIntegritySpec scholarchain.spark.collab.ReaderHardeningSpec scholarchain.spark.collab.KnownGraphSpec scholarchain.adversarial.spark.collab.Te1ReaderContractSpec"` | 0 | 69 passed, 0 failed |
| 2 | Mutation run, steps below | 1 | 2 of 2 tests failed, as intended |
| 3 | Gate 1: `sbt fmt` | 0 | Nothing reformatted |
| 4 | Gate 2: `sbt "sparkAnalytics/test"` | 0 | 282 passed, 0 failed, 19 suites, 11m52s |
| 5 | Run A, below | 0 | COMPLETE |
| 6 | Run B, below | 0 | COMPLETE |
| 7 | `--verify-run` on A | 0 | ACCEPTED, 19 tables |
| 8 | `--verify-run` on B | 0 | ACCEPTED, 18 tables |

Mutation run (command 2):
1. Back up CollabGraph.scala and CollabOutputs.scala.
2. Apply three `sed` edits:
   - CollabGraph.scala:635 → `rejectedN`;
   - CollabGraph.scala:704 → `integrityRejectedMentionCount`;
   - CollabOutputs.scala:253 → `+ 0L * unread`.
3. Run `sbt "sparkAnalytics/testOnly scholarchain.spark.collab.InputIntegritySpec scholarchain.spark.collab.ReaderHardeningSpec -- -z B2: -z N-a:"`.
4. Restore both files and check with `sha256sum -c`:
   - CollabGraph.scala OK (`b2c9744c…3201`);
   - CollabOutputs.scala OK (`11291555…daed`).

Full local-run commands, with `<res>` = /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/resources and `<out>` = /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run:
- **Run A:** `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --synthetic-known-graph w7 --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021 --path-pairs-file <res>/collab/known-graph-path-pairs.tsv --supplied-partition-file <res>/collab/known-graph-supplied-partition.tsv --supplied-partition-label reference-ABC-DEF-G --graph-run-id run-00000000000000000000000000060688 --checkpoint-dir <out>/checkpoints/synthetic-60688 --out <out>/synthetic"`
- **Run B:** `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export <res>/graph-export --mapping-kind fixture --fixture-mapping <res>/collab/s2-fixture-mapping.tsv --windows 1973-1999,2000-2022,1973-2022 --compare 1973-1999>2000-2022 --path-pairs-file <res>/collab/s2-path-pairs.tsv --graph-run-id run-00000000000000000000000000060689 --checkpoint-dir <out>/checkpoints/s2-60689 --out <out>/s2"`
- **Verify A:** `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/synthetic/run=run-00000000000000000000000000060688"`
- **Verify B:** `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --verify-run <out>/s2/run=run-00000000000000000000000000060689"`

## Test results (gate 2, per suite: tests / failed)
**Mine**

| Suite | Tests | Failed |
|---|---|---|
| KnownGraphSpec | 27 | 0 |
| UncertaintySpec | 26 | 0 |
| InputIntegritySpec | 19 | 0 |
| ReaderHardeningSpec | 11 | 0 |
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
| **Total** | **218** | **0** |

**Test-engineer**

| Suite | Tests | Failed |
|---|---|---|
| Te1CoreFixtureSpec | 33 | 0 |
| Te1ReaderContractSpec | 12 | 0 |
| Te1NewGraphsSpec | 11 | 0 |
| Te1AdversarialInputSpec | 8 | 0 |
| **Total** | **64** | **0** |

## Validation results
**Run A (SYNTHETIC)**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060688/collab-graph-run-manifest.json
- SHA-256: d22e914256ecd7aae6eb93674b1f5544faa678b1e0417fe6b201bbb0bd40f9c4
- Status COMPLETE; invariants 32/32; readback 19/19; integrationLevel FIXTURE; publication.verified true.
- readVerified: ACCEPTED, 19 tables.

**Run B (SYNTHETIC_DERIVED; not real integration)**
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060689/collab-graph-run-manifest.json
- SHA-256: ef6ceab240bb0ab4dc6751fc3ba1873a96e42ba41ed1ed93b2cdde18a82f663d
- Status COMPLETE; invariants 32/32; readback 18/18; integrationLevel SYNTHETIC_DERIVED; publication.verified true.
- readVerified: ACCEPTED, 18 tables.

**Earlier manifests (unchanged)**

| Run | SHA-256 prefix |
|---|---|
| 60680 | 34066dfc… |
| 60681 | dcdf9fb7… |
| 60682 | a8864075… |
| 60683 | 01c25a6e… |
| 60684 | 4f2194b4… |
| 60685 | 4c13e1c9… |
| 60686 | 66966df7… |
| 60687 | af556d26… |

## Files modified (relative to /home/namkhanh/ScholarChain-phase06/modules/spark/src/)
| File | Change |
|---|---|
| `main/scala/scholarchain/spark/collab/CollabGraph.scala` | B2: row-count R1 and invariant; null-ID and row-count columns |
| `main/scala/scholarchain/spark/collab/CollabModel.scala` | R1 text: rows, null mention ID included |
| `main/scala/scholarchain/spark/collab/CollabOutputs.scala` | N-b directory closed world; N-c and N-d docs; guarantee text |
| `main/scala/scholarchain/spark/collab/CollabGraphJob.scala` | N-e exit-code doc |
| `test/scala/scholarchain/spark/collab/InputIntegritySpec.scala` | B2 test (work y7) |
| `test/scala/scholarchain/spark/collab/ReaderHardeningSpec.scala` | N-a and N-b tests |

Created: this report only.

## Remaining contract fields
**ASSUMPTIONS**
- **Null-ID evidence.** I record null-ID rows as a per-work count, `integrityRejectedNullIdRowCount`, alongside the existing rejected-records row. The row has no ID to list, so a count is the evidence.
- **Empty partition directories.** A `<column>=<value>` directory with no listed file is treated as unexpected.

**RISKS** (unchanged)
- The manifest is unsigned.
- A file changed and restored between the two digest passes is not detected.
- Materialization cost grows with the data.
- Symbolic links are checked on the local file system only.
- Large WINDOW evidenceWorkIds.
- Earlier N5, N7, N8 and N9 stay open.
- N-g (spaces or `%` in the run path) is test-engineer's TE-4 hypothesis. It is not executed here.

**MANUAL ACTION REQUIRED:** TE-4, then freeze, then the full `sbt check`, then CR-5.

**BLOCKED-ON OWNER:** none.

**BLOCKED-ON EVIDENCE:** none.

**NEXT GATE:** TE-4 (N-f, N-g), then the frozen-tree full `sbt check`, then CR-5 on the SP-5 and TE-4 delta.
