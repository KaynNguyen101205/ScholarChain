# 4J-B design delta: the settled wording (code-reviewer 4J-B-DELTA-REVIEW §B, pinned verbatim by the orchestrator)

**How this record works:**
- **Source:** the code-reviewer's work order 4J-B-DELTA-REVIEW (`18` item 2), verdict REQUEST_CHANGES with findings F1-F11. Its §B settled wording is reproduced below **verbatim**, and **replaces the named passages of `17` §2**. `12`, `14`, `16` and `17` are not rewritten.
- **The reviewer's escalation finding (§C):** "None. None of the settlements changes retention, graph semantics or the accepted scope. The 100k run still needs its separate decision. … If the orchestrator judges a new J09 failure condition before staging to be a change to publication guarantees, it must stop for the human on S-5 alone."
- **The orchestrator's classification of S-5: not a change to publication guarantees.**
  - It adds a bound to J09's existing bounds table (`12` §5). That table already fails with FAILED `BOUND_EXCEEDED` and publishes nothing.
  - It leaves `12` §6.2's commit order, final states, seams and guarantee analogs unchanged.
  - It makes true the 64 MiB in-memory sort limit that the human accepted in H-C (5), in record `18`.
  - So no human stop. The S-5 wording replaces H-C (5) as noted in S-5.
- **The reviewer's findings, summarized:**

  | # | Severity | Finding |
  |---|---|---|
  | F1 | MEDIUM | L5's bound is not guaranteed on the J09 side |
  | F2 | MEDIUM | `openGraphExport` has no total order, and some cases have no code or two |
  | F3 | LOW-MEDIUM | L4 has two codes |
  | F4 | LOW | I1's occupancy rule is ambiguous |
  | F5 | LOW | M2 makes Spark stage-1 codes unreachable |
  | F6 | LOW, 4J-B now | the validator's sums can wrap |
  | F7 | LOW | C-1 row 1 is underspecified |
  | F8 | LOW | L2's re-read placement is not total |
  | F9 | LOW | M1's assertion is weaker than criterion 6 |
  | F10 | INFO | L3 is correct |
  | F11 | INFO | L1 and I1 are verified, with an added note: the gate's in-memory sort of up to 64 MiB needs several times that in JVM heap, so record it under R-4J-A-1 |

---

## B. Settled wording, to pin as record 19 (replaces the named passages of 17 §2)

**S-1. `PublicationGate.openGraphExport(fs, runDir, runId, snapshot)`: total order (replaces the `openGraphExport` parts of 17 M2, L2 and L5; amends 12 §6.2, 14 B-7 (a) and 16 C-1).**
- Each step runs only if every earlier step passed. The first failure is the only code.
- The body is `guarded`, as in `PublicationGate.scala:482-489`. Any I/O exception that no step below maps is `READ_FAILED`.
- The export root is `<runDir>/GraphCandidateExportJob/output/`.

Steps:
- **G1.** If `graph-export-manifest.json` is absent from the export root, the result is `NOT_PUBLISHED`. This holds whatever siblings exist, and also when the export root or `runDir` is absent.
- **G2.** If `_graph-export-manifest.json.tmp` or `_graph-export-manifest.json.revoked` sits beside the final manifest, the result is `AMBIGUOUS_COMPLETION`. Any other `_`-prefixed name is decided at G7.
- **G3.** The manifest text is read once. Parse, decode and validate it (M2: decode includes the validator). Any failure, including an unsupported `schemaVersion`, is `EXPORT_MANIFEST_MALFORMED`.
- **G4.** Read `<runDir>/run-outcome.json`. Any of the following is `EXPORT_NOT_COMMITTED`:
  - it is absent, or not a strict `graph-export-run-outcome-v1`;
  - its `runId` is not `runId`, or its `snapshot` is not `snapshot`;
  - `outcome` is not SUCCEEDED;
  - `exitCode` is not 0;
  - `exportRunCompletion` is not COMMITTED.
- **G5.** If the SHA-256 of the manifest text read at G3 differs from the outcome's `exportManifestSha256`, the result is `EXPORT_MANIFEST_MISMATCH`. Then, if the manifest's `run.exportRunId` is not `runId` or its `content.snapshot` is not `snapshot`, the result is also `EXPORT_MANIFEST_MISMATCH`.
- **G6.** Sum `files[].bytes` as listed, in `Long` with `Math.addExact`. If the sum is above 67,108,864, or the addition overflows, the result is `EXPORT_LIMIT_EXCEEDED`. Exactly 67,108,864 is accepted. No listed file has been opened or stat-ed at this point.
- **G7.** Apply the 14 B-7 (a) allow-list by listing names only, files and directories alike. Any other name is `UNLISTED_FILE`. A table directory, or a `year=` directory, is allowed only if a listed file lies under it.
- **G8.** For each `files[]` entry, in manifest order:
  - absent: `EXPORT_FILE_MISMATCH`;
  - size differs from `bytes`: `EXPORT_FILE_MISMATCH`;
  - otherwise one streaming read, capped at `bytes` + 1, computes the SHA-256 and the LF-terminated lines. A byte count or SHA-256 that differs from the listed values is `EXPORT_FILE_MISMATCH`.
  - This single read is both 12 §6.2's file check and 16 C-1's recount read.
- **G9.** Go through the tables in manifest order and each table's partitions in ascending order. If the LF count of a partition's files differs from its listed `rowCount`, the result is `EXPORT_COUNT_MISMATCH`. Bytes after a non-empty file's last LF are also `EXPORT_COUNT_MISMATCH`.
- **G10.** For each table in manifest order, `GraphExportCanonical` runs over the table's G8 lines. A `Left`, or a digest other than `maskedDigest`, is `EXPORT_DIGEST_MISMATCH`.

Reachability:
- G1 at the `afterJob`, `beforeStage` and `beforeFinalSample` seams.
- G4 at the `afterCommit` seam, and for `REVOCATION_FAILED`.
- Each other code by the constructions in S-6.
- `READ_FAILED` is a guard and has no required test.

**S-2. Validator arithmetic (4J-B, `core` and `core212`; amends 12 §4.1).**
- `rowCount`, every partition `rowCount`, every `files[].bytes` and every §3.2 manifest count use the core `count` rule (0 ≤ n ≤ 2^53).
- Every sum the validator computes uses exact arithmetic. An overflow is a validation error.
- Contract vectors in both variants include the wrapped partition-sum case from F6 and a negative `bytes`. Both are invalid.

**S-3. Spark stage 1 (4J-D; replaces the stage-1 rows of 14 B-2.2).** The order is:
1. `NOT_PUBLISHED`.
2. `AMBIGUOUS_COMPLETION`.
3. `UNSUPPORTED_MANIFEST_SCHEMA`: the text parses as a JSON object whose top-level `schemaVersion` is a string other than `graph-export-manifest-v1`, checked on the `WireJson` tree before decode.
4. `MANIFEST_MALFORMED`: any other parse, decode or validator failure.

`TABLE_SET_MISMATCH`, `UNSUPPORTED_TABLE_SCHEMA`, `REFUSED_EVIDENCE_CLASS` and the stage-1 `NOT_MENTION_LEVEL` are withdrawn as unreachable: decode now covers each of them. The stage-4 `NOT_MENTION_LEVEL` (B-12) stays. `openGraphExport` has no separate schema code (S-1 G3).

**S-4. Occupancy and creation (replaces 17 L4 and I1's last bullet; amends 16 C-8).**
- J09's step-4 check is `Files.exists(runDir, NOFOLLOW_LINKS)`. Any existing entry is occupied, with no `jvm-tmp` or empty-directory exemption. The result is REFUSED `RUN_DIRECTORY_OCCUPIED`.
- At the first write, `Files.createDirectories(parent)` and the leaf `Files.createDirectory(runDir)` run in separate `try` blocks.
- Only a `FileAlreadyExistsException` from the leaf is REFUSED `RUN_DIRECTORY_OCCUPIED`.
- Any other exception from either call, including a parent `FileAlreadyExistsException`, is FAILED `RUN_DIRECTORY_CREATE_FAILED`, with the exception class in the detail. No outcome is written, because no run directory exists, and the typed result is returned.
- The local runner never creates the run directory.

**S-5. The 64 MiB bound (replaces 17 L5; amends 12 §5 and 12 §6.2 step 1).**
- The gate constant is hadoop-local: `GraphExportLimits.MaxListedExportBytes` = 64 × 1024 × 1024. It is not in core, so the 4J-B scope does not change.
- Only the manifest's listed `files[].bytes` count toward the bound. The manifest text, `job-completion.json`, `_SUCCESS` and `.crc` sidecars do not.
- The manifest and outcome texts are read whole before G6, as in every existing gate.
- J09 adds the bound `maxExportBytes`, default 64 MiB. If a run gives a value above `MaxListedExportBytes`, J09 refuses at step 1 with REFUSED `INVALID_PARAMETER`, the precedent name from `CandidatePipeline.scala:493`.
- In 12 §6.2 step 1, "verify the job", after the output line-count invariants and before the masked digest is computed:
  - J09 sums the bytes of the export files it will list, with `Math.addExact`.
  - A sum above `maxExportBytes` is FAILED `BOUND_EXCEEDED`, with bound `MAX_EXPORT_BYTES`. Nothing is published.
- So every committed export passes G6, and J09's in-memory sort is within 64 MiB. H-C (5) as accepted reads: "J09's driver and `openGraphExport` sort masked lines in memory, within a 64 MiB bound on listed export bytes."

**S-6. 16 C-1 rows (4J-E).** Every row keeps the manifest valid, and an invalid edit expects `EXPORT_MANIFEST_MALFORMED` or `MANIFEST_MALFORMED`.

| Row | Construction | `openGraphExport` | Spark |
|---|---|---|---|
| 1 | the counts edit, with the outcome untouched | `EXPORT_MANIFEST_MISMATCH` | `COUNT_MISMATCH` |
| 2 | `pairs.rowCount`, one `pairs` partition count and `mentionPairEdgeCount`, each + 1; outcome rewritten | `EXPORT_COUNT_MISMATCH` | `COUNT_MISMATCH` |
| 3 | one `files[].sha256` set to another valid value; outcome rewritten | `EXPORT_FILE_MISMATCH` | `FILE_DIGEST_MISMATCH` |
| 4 | a non-empty table's `maskedDigest` set to another valid value; outcome rewritten | `EXPORT_DIGEST_MISMATCH` | accepted, H-C (7) |

Added rows, each with the outcome rewritten:
- one `files[].bytes` raised so the listed sum is 67,108,865: `EXPORT_LIMIT_EXCEEDED`;
- two `files[].bytes` at 2^53, an overflow vector run against the gate's sum with a synthetic manifest: `EXPORT_LIMIT_EXCEEDED`;
- one `files[].bytes` adjusted so the sum is exactly 67,108,864: `EXPORT_FILE_MISMATCH`, which shows that equality passes G6.

**S-7. Placement of the upstream codes within 16 C-3 (b) (replaces 17 L2's upstream bullets).** All of these are inner reasons under the outer `UPSTREAM_REFUSED`. The order is:
1. Re-read `run-completion.json`. Absent, or a hash different from `evidence.runCompletionSha256`: `UPSTREAM_CHANGED_DURING_GATE`.
2. J07: the `openJob` reasons, then `completionSha256` compared with the completion's digest. A mismatch is `UPSTREAM_CHANGED_DURING_GATE`.
3. J08: the same two checks as J07.
4. `CHAIN_MISMATCH`.
5. Re-read `run-outcome.json`. Absent, or a hash different from `evidence.runOutcomeSha256`: `UPSTREAM_CHANGED_DURING_GATE`.
6. `OUTCOME_NOT_SUCCEEDED` (the `jobs[]` check).
7. `MISSING_RUN_MANIFEST`.
8. `RUN_MANIFEST_MISMATCH`: not strict `run-manifest-v1`, or the wrong schema, runId or snapshot.
9. `EVIDENCE_CLASS_MISMATCH`.
10. `UNSUPPORTED_UPSTREAM_POLICY`.

At U2 and U3, any opener `Left`, or any evidence hash that differs from U1's, is FAILED `UPSTREAM_CHANGED` with the inner reason recorded. This covers "revoked during J09".

C2 and C5 fail on a null value or any value that is not a count. An absent value is step 5 `OUTCOME_NOT_SUCCEEDED` (L3).

**S-8. M1 test assertions (replaces the assertion sentence of 17 M1).** After every refusal case, including Occupied, the recursive listing under the `runRoot` parameter is identical before and after: paths, types, sizes and SHA-256 values. In every case except Occupied, the J09 run directory is also absent.

---

**The 4J-B scope from this record:**
- **S-2** applies to 4J-B now: the domain contract and the test-engineer vectors.
- **S-1 and S-3 to S-8** are carried to 4J-C, 4J-D and 4J-E.
- The reviewer's assumption is carried to 4J-C: `graph-export-run-outcome-v1` carries `runId`, `snapshot`, `outcome`, `exitCode`, `exportRunCompletion` and `exportManifestSha256`, and the gate takes `runId` and `snapshot`.
