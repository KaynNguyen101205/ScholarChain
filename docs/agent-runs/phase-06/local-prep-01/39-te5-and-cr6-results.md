# TE-5 independent tests and CR-6 review of SP-7 (orchestrator record)

## TE-5 (test-engineer)

- **Status:** COMPLETE.
- **New file:** `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala`, 15 tests, SHA-256 `887078f34838ad686a08a253b90186a2b3f3f1f0010aecf30d33b3ed7920c9b9`.
- **Unchanged:** no other file was modified. The four existing TE suites and `Te1Support.scala` still match record 32.

**Commands** (JDK 17, one sbt at a time). Logs are in `te5-logs/`.

| Command | Exit | Result |
|---|---|---|
| `sbt "sparkAnalytics/Test/compile"` | 0 | compiled |
| `sbt "sparkAnalytics/testOnly …Te1MappingContentSpec"` | 0 | 15/15 |
| Gate: `sbt fmt "sparkAnalytics/testOnly scholarchain.adversarial.spark.collab.*"` | 0 | **81/81** |

Gate per suite:

| Suite | Tests |
|---|---|
| Te1MappingContentSpec | 15 |
| Te1CoreFixtureSpec | 33 |
| Te1ReaderContractSpec | 14 |
| Te1NewGraphsSpec | 11 |
| Te1AdversarialInputSpec | 8 |

**What the tests established** (independent hashes from test-engineer's own MessageDigest code):

- **(1) Recorded digest equals the bytes consumed.** For 4 published runs from its own TSVs, each recorded `contentSha256` equals an independent hash of the exact bytes consumed.
- **(2) Byte variants are distinct but equivalent.** The comment, CRLF, no-final-newline, CR-only and blank-line variants give distinct digests, identical parsed rows, and identical graph tables. A hand-derived graph anchors the comparison.
- **(3) The digest is never a normalized-row hash.**
- **(4) Replacement after ingestion.** The digest stays the hash of the original bytes. `verifyFile` gives MISMATCH on the replaced file, MATCH on a copy of the original, and FILE_MISSING on a missing path. A read hook confirms the file is read exactly once.
- **(5) Refusal.** 13 malformed or absent digests are refused with `MAPPING_CONTENT_DIGEST_INVALID`, at build and at write, and no output root is created. A positive control writes COMPLETE.
- **(6) Other origins.** IN_MEMORY publishes a null digest and is NOT_APPLICABLE. FIXTURE `policySha256` is null in all 6 published manifests. The RESOLUTION gates are unchanged. ProductionResolver still refuses with `MAPPING_SOURCE_UNAVAILABLE`.
- **(7) v0 and v1 compatibility:**
  - On-disk v0 runs 60690 and 60691 are ACCEPTED and reported UNAVAILABLE_FOR_BYTE_VERIFICATION.
  - Run 60692 is NOT_APPLICABLE.
  - Runs 60693 and 60694 are BOUND to `4954290f…ebf0` and `431f09ad…7fb6`: MATCH on their own file, MISMATCH on the other.
  - Invalid v0 copies are still refused.
  - A v1 manifest with its digest removed or malformed is refused with VERIFY_MANIFEST_MALFORMED.
- **Claims and integrity.** No claim of record 37 was contradicted, and no defect was found. All 1596 historical files of runs 60680–60691 are intact.

## CR-6 (code-reviewer): **APPROVE**

Read-only (Read, Grep, Glob). Pre-SP-7 text was read from the record-36 archive.

**Verified in code:**
- **Byte binding.** `FixtureMappingSource.fromTsv` reads once, hashes, and parses the same array (`CollabTestSupport.scala:188-197`). `fromTsvBytes` matches the old parser line for line. The digest pattern requires a full match of `sha256:[0-9a-f]{64}`. All three TSV paths go through `fromTsv`.
- **Field separation.** The two new fields are separate from `mappingRunId` and `policySha256`. FIXTURE `labelProblem` is unchanged. IN_MEMORY or RESOLUTION_RUN carrying a digest is refused. The new check is a pure insertion in `CollabGraph.scala:233-236`. ProductionResolver is unchanged.
- **v1 publishing.** Refused at build (`CollabGraph.scala:234`) and at write (`CollabOutputs.scala:232-234`), before anything is created.
- **v0 compatibility.** `v1MappingProblem` returns None for anything that is not v1; readVerified is otherwise unchanged. v0 is reported UNAVAILABLE, and a v0 manifest that carries a digest is never BOUND. Invalid v0 is still refused.
- **Helper and inspection.** Correct, with four distinct results. The KDoc boundary statement is accurate.
- **Tests.** Non-vacuous; mutations M1 and M2 each failed 3 of 3. No assertion was weakened. The record 02/08/13 carriers have the same hashes in records 32 and 38.
- **Scope.** Exactly the 7 modified and 4 new files. `build.sbt`, `.scalafmt.conf` and the other TE and spark files are unchanged. Valid Scala 2.12.

**Non-blocking findings.** None was repaired: the human order routes only blocking findings, and the reviewed tree stays frozen.

| ID | Severity | Finding | Owner | Disposition |
|---|---|---|---|---|
| F1 | Low | `MappingContent.verifyFile` reads through the checksummed `LocalFileSystem`. A replaced TSV with a stale Hadoop `.crc` sidecar throws `ChecksumException` instead of returning MISMATCH. A file deleted between `exists` and `open` throws instead of returning FILE_MISSING. A directory is reported FILE_MISSING. | spark-engineer | Open; follow-up order (read through the raw file system) |
| F2 | Low | `inspectMappingContent` re-reads the manifest separately from `readVerified`, so a swap between the two calls would mix sources (within the unsigned-manifest limit). | spark-engineer | Open; Phase 7 recommendation: take the binding from the manifest text that readVerified accepted |
| F3 | Residual | readVerified accepts an unknown `schemaVersion` under the old rules, as before SP-7. A relabelled v1 manifest is still never BOUND (fails safe). | spark-engineer | Accepted within scope; a {v0, v1} allow-list needs its own order |
| F4 | Low | The digest requirement is triggered by the declared origin; the default is IN_MEMORY. A future TSV source, or a G1 `ResolutionMappingSource`, that does not declare its origin would publish without a digest. | spark-engineer | Open; recorded in the G1 and Phase 7 handoff: such sources must declare their origin |
| F5 | Cosmetic | The byte-variant comment line contains `:`, so the parser records an extra, ignored header key. | spark-engineer | Open, cosmetic |
| F6 | Coverage | No test of malformed UTF-8 inside a field, a truncated multibyte sequence at end of file, or input over 8 KiB (equivalent by analysis). | spark-engineer / test-engineer | Open |
| F7 | Low | TE (7a) and (7b) depend on `target/` runs behind `assume`; (7c) covers the logic self-contained. | test-engineer | Open |

**Reviewer condition:** acceptance requires an observed exit 0 from the final full `sbt check`. See record 40.
