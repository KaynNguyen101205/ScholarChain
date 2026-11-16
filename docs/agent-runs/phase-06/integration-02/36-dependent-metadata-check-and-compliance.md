# Record 36: dependent-metadata check and record 15 item 4 compliance status (orchestrator)

**Authority:** record 35, the owner's decision transcribed verbatim. It extends the record-29 exception narrowly to dependent metadata, for the nine existing fixture pairings only. Records 00–34 are not modified.

**Method:** read-only, python3 -I with stdlib only. No build, test, fixture or cohort rerun, or R4. Nothing was rewritten or normalized.

## Check

**Tool:** `logs/dependent-metadata-check/depcheck.py`.

**Inputs:** the existing `modules/spark/target/phase06-int/g4/sp-g4-3/{pre,post,post2}/{core,w7,s2}` trees. The pairings are post vs post2, pre vs post and pre vs post2.

**Per-run integrity**, applied to every run of every pairing:
- **(I1) Manifest digests:** every `outputs[*].files[*]` entry exists. Its size equals the recorded `bytes`, and the SHA-256 of the exact retained bytes equals the recorded `sha256`. Every Parquet part file is listed exactly once.
- **(I2) `.crc` validity:** every file has its Hadoop `.crc` sidecar, and the sidecar is **valid**.
  - Format: Hadoop ChecksumFileSystem format v1. It is the magic `crc\0`, then a big-endian `bytesPerChecksum` (512 here), then one big-endian CRC32 per chunk (zlib, as `java.util.zip.CRC32`).
  - The exact sidecar length is checked, and every chunk's CRC is recomputed from the file bytes.
  - No orphan sidecars exist.

  Validity is established by recomputing the CRCs, not by inferring it from differing CRC bytes.

**Per-pairing conditions:**
- **(P1) Matching:** paths match unambiguously after removing the write UUID, with nothing unmatched.
- **(P2) Which files may differ:**
  - Only Parquet part files whose raw bytes differ, and their own `.crc` files, may differ, plus the run manifest and its `.crc`.
  - Every other file is byte-identical, including every `_SUCCESS` and its `.crc`.
  - A Parquet file with identical raw bytes has an identical `.crc`.
  - The differing Parquet files are exactly the ones record 30 found to satisfy the record-29 exception.
- **(P3) Which manifest leaves may differ:**
  - `files[*].path`, equal after UUID removal;
  - `files[*].sha256`, only for a Parquet file whose raw bytes differ;
  - the five run-specific fields: `checkpointDir`, `runDirectory`, `spark.app.id`, `spark.app.startTime`, `spark.driver.port`.

  Any other leaf difference fails. That covers inputs, bindings, policies, windows, schemas, counts and invariants.

## Results (`logs/dependent-metadata-check/summary.txt`, nine `*.dep.json` files)

**All 9 pairings PASS.** Every run and every pairing reported 0 problems.

| Fixture | Pairing | Manifest entries = Parquet files | Valid `.crc` / all files | Differing Parquet | Differing files | Manifest differences |
|---|---|---|---|---|---|---|
| core | post vs post2 | 47 = 47 | 67 / 134 (each run) | 45 | 92 | path 47 (UUID only), sha256 45, run-specific 5 × 1 |
| core | pre vs post | 47 = 47 | 67 / 134 | 41 | 84 | path 47, sha256 41, run-specific 5 |
| core | pre vs post2 | 47 = 47 | 67 / 134 | 38 | 78 | path 47, sha256 38, run-specific 5 |
| w7 | post vs post2 | 48 = 48 | 68 / 136 | 46 | 94 | path 48, sha256 46, run-specific 5 |
| w7 | pre vs post | 48 = 48 | 68 / 136 | 43 | 88 | path 48, sha256 43, run-specific 5 |
| w7 | pre vs post2 | 48 = 48 | 68 / 136 | 46 | 94 | path 48, sha256 46, run-specific 5 |
| s2 | post vs post2 | 46 = 46 | 65 / 130 | 44 | 90 | path 46, sha256 44, run-specific 5 |
| s2 | pre vs post | 46 = 46 | 65 / 130 | 44 | 90 | path 46, sha256 44, run-specific 5 |
| s2 | pre vs post2 | 46 = 46 | 65 / 130 | 44 | 90 | path 46, sha256 44, run-specific 5 |

- **Valid `.crc` column:** half of all files are data files; each has one valid sidecar, so 67 sidecars cover 134 files.
- **Differing files:** differing Parquet files + their `.crc` + the manifest + the manifest `.crc`. For example, core post vs post2: 92 = 45 + 45 + 2.

**Negative controls** (`negative-controls.txt`). They were run on temporary scratch copies, never on the artifacts, and each one FAILS:
- one flipped `.crc` byte → crc invalid;
- a zeroed manifest digest → digest mismatch;
- an altered `windows` manifest field → non-permitted manifest difference;
- a modified `_SUCCESS` → non-permitted file difference, with its `.crc` invalid.

## CR-BYTE-1 MEDIUM finding (record 32): disposition

**RESOLVED** by the owner decision in record 35 together with this check:
- every differing manifest `sha256` belongs to a Parquet file that satisfies the record-29 exception and matches its own run's exact bytes;
- every `.crc` is valid for its own file;
- everything else is unchanged.

## Record 15 item 4: compliance status

**SATISFIED**, strictly within these limits:
- **Scope:** the nine existing fixture pairings (pre, post and post2 × core, w7 and s2), on the recorded stack (Spark 3.5.8, parquet-hadoop 1.13.1, AQE off).
- **Basis:** the owner exceptions of record 29 (the order of Parquet footer `encodings` lists) and record 35 (dependent paths, manifest per-file digests and `.crc` sidecars), verified exactly by records 30 and 36. The independent review CR-BYTE-1 confirmed the Parquet part.
- **Record 36 is not independently reviewed:** this check has not had an independent review yet.
- **Not covered:**
  - whole-file byte identity, which is not met;
  - cohort-level repeatability (B2 and 4e were run once);
  - AQE on;
  - other Spark or Parquet versions or features.
- **Unchanged:** exact SHA-256 pins remain in force for every retained artifact.
- **Mechanism:** the HashSet mechanism remains an inference from bytecode (record 27), separate from these observed results.

## Unchanged

- **Attempt 2** (B2 280/280, 4e 14/14 R4 PASS) remains single-execution evidence on its pinned bytes and is **not accepted automatically**.
- **Process finding preserved:** the final check and attempt 2 executed before the byte decisions.
- **Other open items:** as in records 24 and 33. Owner acceptance and the commit remain pending.
