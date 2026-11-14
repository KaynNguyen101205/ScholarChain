# SP-3 and TE-2b results; finding-by-finding disposition (orchestrator)

## SP-3 (spark-engineer)

- **Full report.** `24-sp3-spark-engineer-report.md` (`ad652f87…17a9`), copied verbatim from `modules/spark/target/phase06-local-run/sp3-report.md`.
- **Gate.**
  - `sbt fmt`: exit 0.
  - `sbt "sparkAnalytics/test"`: exit 1. 262 tests ran, 260 passed, 2 failed.
  - spark-engineer's 14 suites: 202 passed, 0 failed.
  - test-engineer's suites: 2 failed, both assertions encoding the superseded contract (`FX-COMPLETE-WORK-0`, and 1 digest job), routed to TE-2b. All 4 TE-2 reader tests passed unedited.
- **Local runs.**
  - A (`run-…60684`, SYNTHETIC) and B (`run-…60685`, SYNTHETIC_DERIVED): both exit 0, COMPLETE.
  - `--verify-run`: exit 0 for both, with readVerified ACCEPTED for 19 and 18 tables.
- **Orchestrator re-check of the manifests.**

  | Run | SHA-256 | Status | evidenceClass | integrationLevel | openGates | Rule | publication.verified | Tables |
  |---|---|---|---|---|---|---|---|---|
  | 60684 | `4f2194b4f2ad2c7fa0f13fd9865feae8233f936b0071d244532e4286fdf04df3` | COMPLETE | SYNTHETIC | FIXTURE | G1–G6 | FX-COMPLETE-WORK-1 | true | 19 |
  | 60685 | `4c13e1c9a893777c78095ce00e257bbf91a3e4ead40746c80c557cee392092a2` | COMPLETE | SYNTHETIC_DERIVED | SYNTHETIC_DERIVED | G1–G6 | FX-COMPLETE-WORK-1 | true | 18 |

  The earlier manifests 60680–60683 are unchanged. `modules/core` is unchanged.

## TE-2b (test-engineer)

- **Command.** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt "sparkAnalytics/testOnly scholarchain.adversarial.spark.collab.*"`, exit **0**.
- **Results.** 62 passed, 0 failed:

  | Suite | Passed |
  |---|---|
  | Te1CoreFixtureSpec | 32 |
  | Te1NewGraphsSpec | 11 |
  | Te1AdversarialInputSpec | 8 |
  | Te1ReaderContractSpec | 11 |

  Log `te2b-run6.out.txt` (`2b05a040…36df`).
- **Changes.**
  - `:341` now asserts `FX-COMPLETE-WORK-1`.
  - `:751` now asserts 2 digest jobs, derived independently from the P1 write contract (listing, digests, verified readback, re-listing, digests). It still asserts that every digest job is the bounded collect and that the graph group runs no collect.
  - New hand-derived R5 arrays: y1–y8, including the multi-reason works y2, y4 and y5. New R6 case: single-author y8 with the isolated node Z1. New refusal of REAL input under the fixture rule. New checks of the integration block. New manifest-only edits, refused with VERIFY_ROW_COUNT_MISMATCH, VERIFY_SCHEMA_MISMATCH, VERIFY_PROVENANCE_MISMATCH (twice) and VERIFY_STATUS_NOT_COMPLETE.
- **Not exercised by test-engineer.** VERIFY_CHANGED_DURING_READ: it could not be triggered deterministically from test-engineer's code. spark-engineer's own spec covers it.

## Reader reproduction and regression (TE-2, then TE-2b on SP-3 code)

| Variant | Before SP-3 (TE-2) | After SP-3 (TE-2b) |
|---|---|---|
| V01 `CA/_x=1.snappy.parquet` | ACCEPTED, forged row returned (6/5) | VERIFY_UNLISTED_FILE |
| V02 `E/window=…/_x=1.snappy.parquet` | ACCEPTED, forged row returned (4/3) | VERIFY_UNLISTED_FILE |
| V06 `CA/_SUCCESS=1.snappy.parquet` | ACCEPTED, forged row returned (6/5) | VERIFY_UNLISTED_FILE |
| V03, V04, V07–V10 (names Spark ignores) | ACCEPTED, data unchanged | VERIFY_UNLISTED_FILE (closed world) |
| V05 `_SUCCESS` overwritten with Parquet bytes | ACCEPTED, data unchanged | ACCEPTED: legitimate metadata name, never read, data 5/5 |
| V11–V18 (subdirectories, partitions, `_temporary`, `._COPYING_`) | VERIFY_UNLISTED_FILE | VERIFY_UNLISTED_FILE |
| F1b: a listed file rewritten after verify | Forged row returned, declared rows dropped | Frame unchanged (materialized between two digest passes) |
| P1: a file planted after the write-time readback | Published COMPLETE and verified | VERIFY_FAILED, late file not listed |
| P2: a manifest status other than COMPLETE | ACCEPTED | VERIFY_STATUS_NOT_COMPLETE |

V05 note: the closed-world rule treats `<table>/_SUCCESS` as metadata whatever its bytes are, and Spark does not read it, so the returned data is unaffected. A `_SUCCESS` with altered bytes is therefore not reported. It is a documented narrowing, not a data path.

## Finding-by-finding disposition

| Finding | Origin | Disposition | Evidence |
|---|---|---|---|
| F1 `_x=1` bypass | CR-2 (hypothesis) | **Reproduced by execution (TE-2), repaired structurally (SP-3), regression passing (TE-2b).** Closed-world inventory, explicit-path reads, `inputFiles` equal to the verified set. | Te1ReaderContractSpec "F1 reproduction"; records 23 and 24 |
| F1b time of check | TE-2 | Repaired: verify, materialize, re-verify; VERIFY_CHANGED_DURING_READ | TE "F1 time-of-check"; SP specs |
| P1 publication | TE-2 | Repaired: COMPLETE only after a verified readback of the digested set and a clean re-listing | TE "publication-after" gives VERIFY_FAILED |
| P2 status | TE-2 | Repaired: VERIFY_STATUS_NOT_COMPLETE, with no verified bypass. The unverified `read` remains, labelled UNVERIFIED. | TE status tests |
| Rows, schema and provenance unchecked | TE-2 | Repaired: VERIFY_ROW_COUNT_MISMATCH, VERIFY_SCHEMA_MISMATCH, VERIFY_PROVENANCE_MISMATCH | TE-2b manifest-only edits |
| F2 labelling and reason preservation | CR-2, record 21 | Repaired: `FX-COMPLETE-WORK-1`, a status string tied to record 21, R5 arrays and mention IDs, per-cause summary columns | SP specs; TE-2b y1–y8 |
| F3 RESOLUTION evidence class | CR-2 | Repaired: SYNTHETIC refused for RESOLUTION | ProvenanceRulesSpec |
| F4 CLI limits, malformed manifest, partitionColumn, table names | CR-2 | Repaired and tested | CollabGraphJobSpec, KnownGraphSpec |
| F5 test-order dependence | CR-2 | Repaired: a lazy single write | KnownGraphSpec |
| F6 AQE on | CR-2 | Repaired: AqeOnSpec gives identical results with AQE on and off, and no broadcast in the final adaptive plans | AqeOnSpec |
| Ledger: D0–D2 implied full analytics | Human order, record 21 | Corrected in record 22 (gates G1–G6 and permitted claims). The manifest now stamps the integration level and open gates. Real input under the fixture rule is refused unless authorized. | RealInputGateSpec; TE-2b |
| N3 (partial), N5, N7, N8, N9 | CR-1 | **Open, recorded.** These concern scale and cleanup, not local correctness. N9 needs a GraphExportReader change, which is out of this order's scope. | records 15 and 24 |

## readVerified: guarantee and stated limits (from SP-3, verified by TE-2b where testable)

**Guarantee.** For a COMPLETE manifest, the returned frames hold exactly the rows of the manifest-listed files. Those files' bytes matched the manifest both before and after materialization. Their schemas, row counts, `graphRunId` and `evidenceClass` match the manifest. Nothing else is present under the run directory except `_SUCCESS`, the `.crc` sidecars of listed files, and the manifest.

**Limits:**
- The manifest is unsigned, so a consistent rewrite of data plus manifest is not detected.
- A file changed and then restored between the two digest passes is not detected.
- Materialization holds the tables in executor storage.
- More than 32 explicit paths per table triggers a parallel listing job.
- The footer schema check runs a metadata job.
