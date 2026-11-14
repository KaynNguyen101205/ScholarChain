# SP-7 report (spark-engineer): mapping TSV content digest

```text
STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-7 (record 35 items 1-10, plus the SP-7 addendum)
FILES CREATED:
  modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala
  modules/spark/src/test/resources/collab/s2-fixture-mapping-bytevariant.tsv
  modules/spark/target/phase06-local-run/sp7-report.md (this file)
  modules/spark/target/phase06-local-run/sp7-logs/** (copies of all SP-7 logs)
  run outputs: modules/spark/target/phase06-local-run/{synthetic/run=...60692, s2/run=...60693, s2/run=...60694, checkpoints/synthetic-60692, checkpoints/s2-60693, checkpoints/s2-60694}
FILES MODIFIED:
  modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraph.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/CollabTestSupport.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphLocalRun.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala
COMMANDS RUN: see "Commands" (all exit codes observed)
TEST RESULTS: sbt "sparkAnalytics/test": 20 suites, 304 tests, 304 succeeded, 0 failed, EXIT=0
  (238 spark-engineer module tests, including 14 new; 66 test-engineer tests; no TE assertion broken)
VALIDATION RESULTS: sbt fmt EXIT=0 (no change); runs 60692/60693/60694 COMPLETE; --verify-run ACCEPTED on each;
  manifest digests equal independent sha256sum of the input TSVs; runs 60680-60691 byte-identical (1596 files)
ASSUMPTIONS: see "Assumptions"
RISKS: see "Risks"
MANUAL ACTION REQUIRED: none from spark-engineer. No full sbt check run (forbidden by the order); orchestrator decides.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer independent tests (record 35), code-reviewer read-only review, one final full sbt check, human acceptance
```

Build variant: `sparkAnalytics`, Scala 2.12, depends on `core212` only. There is no change to `modules/core`, `build.sbt`, `.scalafmt.conf`, `tests/**` or `project/*`. Scala 2.12 syntax only.

## Revision and fields

- **Successor revision:** `collab-graph-run-manifest-v1` (`CollabOutputs.ManifestSchemaVersion`). It is still a Spark-local DRAFT, and `contractStatus` now reads: "DRAFT Spark-local manifest revision v1 (v0 plus inputs.mapping.contentOrigin and contentSha256); output schemas collab-metrics-v0 are not published modules/core contracts".
- **Historical revision:** `collab-graph-run-manifest-v0` (`CollabOutputs.ManifestSchemaVersionV0`).
- **New fields under `inputs.mapping`:**
  - `contentOrigin`: `TSV_FILE`, `IN_MEMORY` or `RESOLUTION_RUN`.
  - `contentSha256`: `sha256:<64 lowercase hex>` over the exact bytes parsed (TSV_FILE), or JSON null.
  - Both are separate from `mappingRunId` and `policySha256`. Every other field keeps its v0 meaning.
- **`MappingProvenance`:** gained `contentOrigin: String = MappingContent.OriginInMemory` and `contentSha256: Option[String] = None`, both defaulted. The 8-argument constructions in Te1AdversarialInputSpec.scala:103 and :149, RealInputGateSpec and ProvenanceRulesSpec compile unchanged.
- **`FixtureMappingSource` (src/test):** gained the same two fields with the same defaults, after `partitions`. Te1Support.scala:157 compiles unchanged.

## Byte snapshot (`FixtureMappingSource.fromTsv`)

- **One read.** `fromTsv(file, readBytes = Files.readAllBytes)` reads the file once into a byte array. The digest is `MappingContent.sha256Of(bytes)`, taken over exactly that array. The parser `fromTsvBytes(bytes)` parses the same array. The file is never opened a second time, and the bytes are never normalized before hashing. The result has `contentOrigin = TSV_FILE`.
- **Test seam.** `readBytes` exists for tests only.
- **Decoding** is documented in the KDoc and kept equal to the pre-SP-7 `InputStreamReader`/`BufferedReader` parser:
  - UTF-8, with malformed sequences replaced by U+FFFD;
  - a BOM is not stripped;
  - `BufferedReader.readLine` line splitting, so LF, CR and CRLF all end a line, and a final unterminated line still counts;
  - `#` comment lines, with `# key: value` header bindings;
  - blank lines skipped;
  - tab-split into exactly 4 fields.
- **Equivalence test.** A test runs a verbatim copy of the old parser against the new one on 12 inputs, including CRLF, CR only, malformed UTF-8, a BOM and refusal cases. Results are equal, and the refusal cases throw identical exceptions.
- **`LocalResolver` (`--fixture-mapping`)** goes through `fromTsv`, so the CLI path is bound too.

## Publishing rule and the new refusal code

- **New code:** `MAPPING_CONTENT_DIGEST_INVALID` (`CollabRefusal.MappingContentDigestInvalid`). It uses the ordinary exit-3 refusal semantics.
- **Rule, `MappingContent.problem`:**
  - `TSV_FILE` is allowed only for a FIXTURE mapping, and needs a well-formed digest.
  - `IN_MEMORY` is allowed for any kind, with no digest.
  - `RESOLUTION_RUN` is allowed only for a RESOLUTION mapping, with no digest.
  - Any other origin is refused.
- **Where it is checked:**
  - In `CollabGraph.build`, right after `labelProblem` and before any Spark job.
  - Again at the very start of `CollabOutputs.write`, before any path is created. A test shows that nothing exists after the refusal.
- **Unchanged:**
  - FIXTURE `policySha256` stays null, and the label and policy rules (`labelProblem`) are as before.
  - `ProductionResolver` still refuses with `MAPPING_SOURCE_UNAVAILABLE` (tested).
  - RESOLUTION_RUN byte binding is G1 and is not implemented.

## Compatibility behaviour

| Case | readVerified | inspectMappingContent | Published by the writer |
|---|---|---|---|
| v0 manifest (historical) | Original rules, unchanged. No digest is required, and missing fields are not an error. Every existing v0 refusal still applies; tested for status, missing graphRunId and an unlisted file. | `UNAVAILABLE_FOR_BYTE_VERIFICATION(HISTORICAL_V0_NO_CONTENT_DIGEST)`. No digest is invented. | Never (the writer emits v1 only) |
| v1 TSV_FILE with a well-formed digest | Accepted | `BOUND(sha256:...)` | Yes |
| v1 TSV_FILE with a null digest | Refused `VERIFY_MANIFEST_MALFORMED` | `UNAVAILABLE_FOR_BYTE_VERIFICATION(V1_TSV_FILE_WITHOUT_CONTENT_DIGEST)` | Refused `MAPPING_CONTENT_DIGEST_INVALID` |
| v1 TSV_FILE with a malformed digest | Refused `VERIFY_MANIFEST_MALFORMED` | Refused `VERIFY_MANIFEST_MALFORMED` | Refused `MAPPING_CONTENT_DIGEST_INVALID` |
| v1 IN_MEMORY | Accepted | `NOT_APPLICABLE(IN_MEMORY)` | Yes, null digest |
| v1 RESOLUTION_RUN | Accepted | `NOT_APPLICABLE(RESOLUTION_RUN)` | Yes, null digest (G1) |
| v1 non-TSV origin with a digest | Refused `VERIFY_MANIFEST_MALFORMED` | Refused | Refused |
| Unknown schemaVersion | Unchanged (pre-SP-7 behaviour; no new rule) | Refused `VERIFY_MANIFEST_MALFORMED` | n/a |

**Consumer helper:** `MappingContent.verifyFile(binding, file: hadoop Path, conf)`.
- It reads the candidate file in full through its Hadoop FS and SHA-256s the bytes.
- It returns `MATCH(sha)`, `MISMATCH(bound, actual)`, `FILE_MISSING(path)` or `NOT_BOUND(binding)`. These are four distinct statuses, and a test asserts that they differ.

**`--verify-run <run> [--mapping-file <tsv>]`** (src/test `CollabGraphLocalRun`):
- After the readVerified result, it prints `mapping content binding <BOUND|NOT_APPLICABLE|UNAVAILABLE...>`.
- With `--mapping-file`, it also prints the file check.
- Exit codes: 0 when the run is verified and the file (if given) matches; 3 when verify is refused; 4 when the file check is not MATCH.

**Verification boundary.** This is stated in the KDoc of `MappingContent` and `inspectMappingContent`, and in the readVerified limits:
- The producer records the hash of the bytes it consumed.
- A consumer or replay can hash an available TSV and compare it.
- readVerified alone does not prove that an external input still matches.
- No signature is introduced, and no shared location or completion contract is introduced.

## Tests

**New: `MappingContentSpec`, 14 tests, all passing.**
1. **Byte snapshot:** one `readBytes` call. The file is replaced inside the read seam, after the snapshot. The digest and rows are still those of the original bytes. Addendum (b): the consumer helper gives MISMATCH against the replacement file, MATCH after the restore, FILE_MISSING after deletion and NOT_BOUND for an UNAVAILABLE binding, all distinct.
2. **Decoding equivalence** with the pre-SP-7 parser, refusals included.
3. **(a) Byte variants:** original, the resource byte variant (header comment), no trailing newline, an extra trailing newline, CRLF, and CRLF with no final newline. That gives 6 distinct digests, each equal to an independent JDK SHA-256 of the bytes, with identical parsed mappings apart from `contentSha256`.
4. **(a) Graph results:** the S2 graph built three times (original, byte variant, CRLF with no final newline). Every one of the 18 tables has the same columns, and all rows are identical once the run ID is normalized. The only columns that legitimately differ are named and asserted:
   - `graphRunId` on every non-empty table;
   - the closing provenance sentence of `semantic-summaries.text` ("... graph run <id>.").

   The empty `rejected-records` table holds no run ID. Counts and invariants are equal, and the mapping provenance differs only in `contentSha256`.
5. **v1 TSV_FILE manifests**, for two written runs:
   - schemaVersion is v1, `contentOrigin` is TSV_FILE, and `contentSha256` equals the independent hash of the actual resource file;
   - `policySha256` is null and `mappingRunId` is unchanged;
   - the binding is `BOUND`, the helper gives MATCH on the run's own file and MISMATCH on the other.
6. **(c)** Build refusal for a TSV_FILE mapping with no digest, and with 7 malformed digests (uppercase, 63 and 65 hex digits, no prefix, sha512, non-hex, empty).
7. **(c)** The pure publishing rule: origins, kinds and digests. FIXTURE label rules are unchanged: a TSV_FILE fixture with a policy digest is still refused by `labelProblem`.
8. **(c)** Writer refusal before anything is created, for a forged result: none plus 7 malformed digests.
9. **IN_MEMORY:** null digest, NOT_APPLICABLE, `policySha256` null; readVerified accepts all 19 tables.
10. **RESOLUTION_RUN** (test stub, authorized narrow run): null digest, NOT_APPLICABLE, production `policySha256`.
11. `ProductionResolver` still refuses with `MAPPING_SOURCE_UNAVAILABLE`.
12. **v0, self-contained:** v0 copies are derived in a temp dir from a written IN_MEMORY run and a written TSV run. Each copy gets the v0 label and the original v0 contractStatus, with `contentOrigin` and `contentSha256` removed. readVerified accepts them (19 and 18 tables), the binding is `UNAVAILABLE_FOR_BYTE_VERIFICATION(HISTORICAL_V0_NO_CONTENT_DIGEST)`, and the helper gives NOT_BOUND.
13. **(d) Invalid v0 still refused:** status INVARIANT_FAILED gives VERIFY_STATUS_NOT_COMPLETE, a missing graphRunId gives VERIFY_MANIFEST_MALFORMED, and a stray file gives VERIFY_UNLISTED_FILE.
14. **v1 read rule:** a null digest gives malformed (inspection UNAVAILABLE `V1_...`), a bad digest gives malformed, a digest on IN_MEMORY gives malformed, and an unknown version gives an inspection refusal.

**Changed: `S2EndToEndSpec`.** The manifest test also asserts schemaVersion v1, `contentOrigin` TSV_FILE, `contentSha256` equal to an independent hash of `s2-fixture-mapping.tsv`, and `policySha256` null.

**Existing expectations:** records 02, 08 and 13 are unchanged. KnownGraphSpec 27/27, UncertaintySpec 26/26 and Te1CoreFixtureSpec 33/33 pass. No expected value was edited.

## Gate test counts (`sbt "sparkAnalytics/test"`, EXIT=0, 16:50:17 to 17:08:07)

Spark-engineer module suites (238):

| Suite | Tests |
|---|---|
| MappingContentSpec (new) | 14 |
| GraphExportReaderSpec | 77 |
| KnownGraphSpec | 27 |
| UncertaintySpec | 26 |
| InputIntegritySpec | 19 |
| ReaderHardeningSpec | 17 |
| GraphExportReaderBoundSpec | 15 |
| FailClosedSpec | 8 |
| S2EndToEndSpec | 8 |
| ProvenanceRulesSpec | 6 |
| CollabGraphJobSpec | 5 |
| SparkCompatibilitySpec | 5 |
| CommunityReproducibilitySpec | 4 |
| RealInputGateSpec | 4 |
| AqeOnSpec | 2 |
| NoCollectSpec | 1 |

Test-engineer suites (66, all passed, none broken):

| Suite | Tests |
|---|---|
| Te1CoreFixtureSpec | 33 |
| Te1ReaderContractSpec | 14 |
| Te1NewGraphsSpec | 11 |
| Te1AdversarialInputSpec | 8 |

The expected TE break on schemaVersion or the mapping block did not happen: no TE test asserts the manifest schemaVersion or the exact mapping block key set.

## Mutation evidence (two, as the addendum limits)

**M1, the refusal branch.**
- **Mutation:** in `MappingContent.problem`, TSV_FILE `case None => Some(...)` was replaced by `case None => None`.
- **Run:** `testOnly MappingContentSpec -- -z (c)` gave EXIT=1, with 3 of 3 failed:
  - the build refusal test got a `Right(CollabResult)`;
  - the rule test got `problem(...).isDefined` false;
  - the writer test got `Right(Written(...))`.
- **Restore:** `MappingContent.scala` was restored from a copy. `sha256sum -c` is OK (`1990cb42bd15437d4120b44794c3d42490e4b66d78f424d3a829658967262ddd`).
- **Log:** `sp7-logs/sp7-mutation-m1.log`.

**M2, the byte digest branch.**
- **Mutation:** in `fromTsv`, the byte digest `sha256Of(bytes)` was replaced by a SHA-256 of the parsed rows (normalized content).
- **Run:** `testOnly MappingContentSpec -- -z (a) -z byte` gave EXIT=1, with 3 of 3 failed:
  - the byte snapshot test expected `sha256:4954290f...` and got `sha256:c929cec5...`;
  - the variants test had the same mismatch;
  - the graph test failed on "digests equal" across byte variants.
- **Restore:** `CollabTestSupport.scala` was restored. `sha256sum -c` is OK (`4f1cedc0ea96b6f6ed34fa83037d1240040b2262a72439960d3fc1826c1fbcd9`).
- **Log:** `sp7-logs/sp7-mutation-m2.log`.

## Fresh local runs

The windows and options are as in SP-6.

| Run | Input and mapping | Manifest | Manifest SHA-256 | Status | inputs.mapping |
|---|---|---|---|---|---|
| `run-00000000000000000000000000060692` | A: `--synthetic-known-graph w7`, in-memory | `modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060692/collab-graph-run-manifest.json` | `a426c862d7a21b729b9f909d1f2c9000d9edc319694d588d7a6f752c76adb5b3` | COMPLETE, SYNTHETIC, 19 tables | IN_MEMORY, `contentSha256` null, `policySha256` null, `mappingRunId` run-...060602 |
| `run-00000000000000000000000000060693` | B: S2 + `s2-fixture-mapping.tsv` | `modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060693/collab-graph-run-manifest.json` | `0f2bcd81c07509ec955bc6ce9309d1f752904db18beaf039954f77cf4a92de15` | COMPLETE, SYNTHETIC_DERIVED, 18 tables | TSV_FILE, `sha256:4954290f62657367d0d01631097d2726a4411e04d205a594e2c905d3bc51ebf0`, `policySha256` null, `mappingRunId` run-...060660 |
| `run-00000000000000000000000000060694` | B: S2 + `s2-fixture-mapping-bytevariant.tsv` | `modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060694/collab-graph-run-manifest.json` | `323408b24f3564f7b71c76f8d9059f631e2d352e27d1ff7a029989f6282f543b` | COMPLETE, SYNTHETIC_DERIVED, 18 tables | TSV_FILE, `sha256:431f09ad2ea539dfba3aa36d379bdd2f3b01d557b397238214d7f59c2bc17fb6`, `policySha256` null, `mappingRunId` run-...060660 |

**Independent input hashes (`sha256sum`)** equal the manifest digests:
- `4954290f62657367d0d01631097d2726a4411e04d205a594e2c905d3bc51ebf0  modules/spark/src/test/resources/collab/s2-fixture-mapping.tsv` (unmodified)
- `431f09ad2ea539dfba3aa36d379bdd2f3b01d557b397238214d7f59c2bc17fb6  modules/spark/src/test/resources/collab/s2-fixture-mapping-bytevariant.tsv`

**The byte-variant resource** is `s2-fixture-mapping.tsv` with one inserted comment line, line 2: "# BYTE VARIANT (SP-7): identical mapping rows ...". The non-comment lines and the header-binding lines hash the same in both files:
- non-comment lines: `d280eb1f...`;
- header bindings: `daa8b111...`.

**`--verify-run` output (printed binding):**

| Target | Exit | Verify | Binding | File check |
|---|---|---|---|---|
| 60692 | 0 | ACCEPTED 19 tables | `NOT_APPLICABLE(IN_MEMORY)` | none |
| 60693 `--mapping-file s2-fixture-mapping.tsv` | 0 | ACCEPTED 18 tables | `BOUND(sha256:4954290f62657367d0d01631097d2726a4411e04d205a594e2c905d3bc51ebf0)` | `MATCH(sha256:4954290f...)` |
| 60694 `--mapping-file s2-fixture-mapping-bytevariant.tsv` | 0 | ACCEPTED 18 tables | `BOUND(sha256:431f09ad2ea539dfba3aa36d379bdd2f3b01d557b397238214d7f59c2bc17fb6)` | `MATCH(sha256:431f09ad...)` |
| Cross-check: 60693 `--mapping-file` byte variant | sbt 1; the runner returned 4 ("nonzero exit code returned from runner: 4") | ACCEPTED 18 tables | `BOUND(sha256:4954290f...)` | `MISMATCH(bound sha256:4954290f..., file sha256:431f09ad...)` |
| Historical v0 run 60691, read-only | 0 | ACCEPTED 18 tables | `UNAVAILABLE_FOR_BYTE_VERIFICATION(HISTORICAL_V0_NO_CONTENT_DIGEST)` | none |

**60693 compared with 60694, from the manifests:**
- Per-table row counts, counts and invariants are identical, and all invariants pass.
- The only differing manifest paths are:
  - `graphRunId`;
  - `inputs.mapping.contentSha256`;
  - `outputs[].files` (the Parquet bytes embed the run ID, and file names hold the write UUID);
  - `parameters.checkpointDir`;
  - `runDirectory`;
  - `sparkConf.spark.app.id`, `spark.app.startTime` and `spark.driver.port`.
- The table-level equality (all rows apart from the run ID) is proven in MappingContentSpec test 4.

**Earlier runs untouched:** all 1596 files under `s2/` and `synthetic/` that existed before SP-7 (runs 60680-60691) pass `sha256sum -c` against a baseline taken before the runs (`sp7-logs/old-runs-before.sha256`). Nothing under the old run IDs was regenerated. 60691 was only read.

## Commands

Every command was prefixed `cd /home/namkhanh/ScholarChain-phase06 &&` and used `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`. Before each sbt start I checked with `pgrep -x java` and `/proc/<pid>/cwd`. The only JVMs seen belonged to other worktrees (phase07-storage, phase11-tests), and only one sbt of mine ran at a time.

| Command | Log (`sp7-logs/`) | Result |
|---|---|---|
| `sbt fmt "sparkAnalytics/Test/compile"` | sp7-compile1.log | EXIT=0 |
| `sbt "sparkAnalytics/testOnly MappingContentSpec S2EndToEndSpec ProvenanceRulesSpec CollabGraphJobSpec"` | sp7-focused1.log | EXIT=1: 31 passed, 2 failed, both test defects of mine (the run ID in `semantic-summaries.text`; a whole-text search hitting contractStatus). Fixed in the spec only. |
| `sbt fmt "sparkAnalytics/testOnly MappingContentSpec"` | sp7-focused2.log | EXIT=1: 13 passed, 1 failed (the empty `rejected-records` holds no run ID). Spec fixed. |
| `sbt fmt "sparkAnalytics/testOnly MappingContentSpec"` | sp7-focused3.log | EXIT=0, 14/14 |
| M1 `testOnly MappingContentSpec -- -z (c)` | sp7-mutation-m1.log | EXIT=1, 3 failed (expected); restored, sha256 OK |
| M2 `testOnly MappingContentSpec -- -z (a) -z byte` | sp7-mutation-m2.log | EXIT=1, 3 failed (expected); restored, sha256 OK |
| `sbt fmt` (gate) | sp7-gate-fmt.log | FMT_EXIT=0; all collab sources byte-identical before and after |
| `sbt "sparkAnalytics/test"` (gate) | sp7-gate-test.log | EXIT=0; 20 suites, 304/304 |
| Run A, run 60692 | sp7-runA.log | EXIT=0, COMPLETE |
| Run B, run 60693 | sp7-runB.log | EXIT=0, COMPLETE |
| Run B, byte variant, run 60694 | sp7-runBv.log | EXIT=0, COMPLETE |
| `--verify-run` 60692, 60693 (+file), 60694 (+file) | sp7-verifyA/B/Bv.log | EXIT=0 each |
| `--verify-run` 60693 with the byte-variant file | sp7-verifyB-cross.log | EXIT=1 (runner 4, MISMATCH, as intended) |
| `--verify-run` 60691 (v0, read-only) | sp7-verify-v0-60691.log | EXIT=0 |
| `sha256sum` of inputs, manifests, and the old-run baseline check | (inline) | as reported above |

Run commands, with `R=modules/spark/src/test/resources` and `O=modules/spark/target/phase06-local-run`, as absolute paths:
- **A:** `CollabGraphLocalRun --synthetic-known-graph w7 --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021 --path-pairs-file $R/collab/known-graph-path-pairs.tsv --supplied-partition-file $R/collab/known-graph-supplied-partition.tsv --supplied-partition-label reference-ABC-DEF-G --graph-run-id run-00000000000000000000000000060692 --checkpoint-dir $O/checkpoints/synthetic-60692 --out $O/synthetic`
- **B:** `CollabGraphLocalRun --export $R/graph-export --mapping-kind fixture --fixture-mapping $R/collab/s2-fixture-mapping.tsv --windows 1973-1999,2000-2022,1973-2022 --compare 1973-1999>2000-2022 --path-pairs-file $R/collab/s2-path-pairs.tsv --graph-run-id run-00000000000000000000000000060693 --checkpoint-dir $O/checkpoints/s2-60693 --out $O/s2`
- **B, byte variant:** the same, with `s2-fixture-mapping-bytevariant.tsv`, `run-...060694` and `checkpoints/s2-60694`.

## Final source hashes (changed and created)

```
1990cb42bd15437d4120b44794c3d42490e4b66d78f424d3a829658967262ddd  modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala
9a1980878b4ac1ab3777699a755f22d2814ab890f3c397d48a68926759ba3964  modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala
cd2f00c19570ca20d9b24037860609c485d6c796f754cd4e43b4ee73772d3d31  modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala
abb9ada581df226d7d152e8188b777a1d7e3759c2c81f87d64bb011598d69f68  modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraph.scala
c374e75d6b7cb6e822861fc9c91e6d2d084ff7cc5e2df4f900b8b0c8b121fd40  modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala
4f1cedc0ea96b6f6ed34fa83037d1240040b2262a72439960d3fc1826c1fbcd9  modules/spark/src/test/scala/scholarchain/spark/collab/CollabTestSupport.scala
1b57d67b5bb6c64cb581f5b5c2a0df8c7226d428073a2855bca1cc664343b6a0  modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphLocalRun.scala
870bf9b27d4532de45e3aca980f92f666fbf1b30444309f2516e299ee1f0b0b7  modules/spark/src/test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala
220eac2441c90577a912ef127868394840db2e319361835c8033271857c3ccea  modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala
431f09ad2ea539dfba3aa36d379bdd2f3b01d557b397238214d7f59c2bc17fb6  modules/spark/src/test/resources/collab/s2-fixture-mapping-bytevariant.tsv
```

Against `32-frozen-tree.sha256`, exactly the 7 modified files above differ. Every other frozen entry is OK, including `s2-fixture-mapping.tsv` and all `tests/adversarial/spark/**`.

## Output schemas and invariants

- **Output schemas:** there is no table schema change. The table set, columns and `collab-metrics-v0` are unchanged.
- **Manifest change:** the only change is the v1 revision label, the contractStatus text, and the two `inputs.mapping` fields.
- **Invariants:** they pass in all three fresh runs, and 60693 and 60694 have identical invariant lists.

## Phase 7 handoff (digest location and consumer re-hash)

- **Where:** `inputs.mapping.contentSha256` in `collab-graph-run-manifest.json` of a v1 run, with `inputs.mapping.contentOrigin`.
  - Programmatically: `CollabOutputs.inspectMappingContent(spark, runDir)`, which returns BOUND, NOT_APPLICABLE or UNAVAILABLE_FOR_BYTE_VERIFICATION.
- **What to re-hash:** the exact bytes of the mapping TSV file, the whole file with no normalization. Comments, header lines, the trailing newline and the line endings all count.
  - Call `MappingContent.verifyFile(binding, file, conf)`, or compute `sha256:` plus the lowercase hex SHA-256 of the file and compare.
  - Only `MATCH` binds the file to the run.
  - IN_MEMORY and RESOLUTION_RUN have no digest (RESOLUTION byte binding is G1).
  - v0 runs (60680-60691) are UNAVAILABLE_FOR_BYTE_VERIFICATION.
- **Run readVerified too:** it verifies the run's own outputs. Neither readVerified nor the digest says where the TSV lives, and the manifest is unsigned.

## Assumptions

- **Kind and origin pairing.** TSV_FILE is restricted to FIXTURE, and RESOLUTION_RUN to RESOLUTION. IN_MEMORY stays allowed for both, because existing RESOLUTION test stubs (RealInputGateSpec, the TE "real" stub) use the defaulted origin.
- **v1 manifests with a missing digest.** In readVerified, a v1 TSV_FILE manifest without a digest is VERIFY_MANIFEST_MALFORMED. inspectMappingContent reports it as UNAVAILABLE (`V1_TSV_FILE_WITHOUT_CONTENT_DIGEST`), as record 35 item 6 lists.
- **Unknown schemaVersion values** keep their pre-SP-7 readVerified behaviour. Adding a version allow-list would be unrelated hardening (addendum 1). inspectMappingContent refuses them.
- **Malformed UTF-8** is still replaced with U+FFFD, not refused, to keep parity with the old parser (addendum 2). The digest covers the raw bytes regardless.
- **`--mapping-file`** is an optional addition to the src/test runner, used for the cross-check evidence.

## Risks

- **Downgrade by rewrite.** Because the manifest is unsigned, a consistent rewrite (for example relabelling v1 as v0 and dropping the digest) is not detected. This is the existing stated limit.
- **Unknown versions.** readVerified accepts unknown schemaVersion values under v0 rules, as before SP-7. This is listed for review.
- **Seam visibility.** `FixtureMappingSource.fromTsv` has a public `readBytes` parameter. It lives in src/test only.
- **Spec cost.** MappingContentSpec builds S2 three times and the known graph twice, which adds about 2.5 minutes to `sparkAnalytics/test`.
- **No full `sbt check` was run** (forbidden by the order). The `.claude/.last-test-run` marker was not touched; it is still 13:58:46.

## Constraint compliance

- Only `modules/spark/**` was written.
- There is no edit to `tests/adversarial/spark/**`, `build.sbt`, `.scalafmt.conf`, `modules/core` or `project/*`.
- No commit, stash, push or cleanup was done. No AWS, network or acquisition was used.
- Runs 60680-60691 are byte-identical, and 60691 was read only.
- Record 02, 08 and 13 expected values are unchanged.
- No java process of mine is running at hand-back.
