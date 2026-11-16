# Record 33: acceptance package update after the record-29 owner decision (orchestrator)

Record 24 is preserved unchanged. This record updates it and **supersedes record 24 only where stated below**. Owner acceptance and the commit remain pending.

## 1. Record-29 byte exception: status

- **Owner decision (record 29):** option (a), strictly scoped to the fixture comparisons of record 27. It applies to Spark 3.5.8 with parquet-hadoop 1.13.1 and AQE off.
- **Exact check (record 30):** every Parquet part file in all 9 pairings satisfies all five clauses. In total, 0 differing bytes lie outside the footer `encodings` lists, and every file is byte-identical after sorting only those lists.
- **Independent review CR-BYTE-1 (record 32):** **CONFIRM**, for Parquet part files.
- **Applied:** the exception is used for Parquet part files only, and only for the record 15 item 4 fixture comparison. No cohort repeatability, AQE-on coverage, or applicability to other versions or features is claimed.
- **Independent of the exception:** exact SHA-256 pins remain mandatory for every retained artifact. No artifact was rewritten.
- **Record 27 corrections:** these are noted here, and record 27 is not rewritten.
  - Its heuristic classification is superseded by record 30's exact check.
  - "Rotation" should read reversal or permutation.
  - "Cannot be met" should read "was not met in the observed runs".

## 2. Remaining gap from CR-BYTE-1 finding 1: an owner decision is still needed

The non-Parquet differences are now measured for all 9 pairings, closing finding 2. The evidence is in `logs/manifest-crc-check/` (`manifestcmp.py`, nine `*.manifest.json` files, `summary.txt`), which is read-only on the existing artifacts.

- **Manifest:** the differing leaves are exactly:
  - every output file `path` (write UUIDs; 46–48 per pairing);
  - the per-file `sha256` values (38–46 per pairing). Their count equals exactly the number of Parquet files that differ in raw bytes;
  - `checkpointDir`, `runDirectory`, `spark.app.id`, `spark.app.startTime` and `spark.driver.port`.

  No other manifest leaf differs. That covers the algorithms, shuffleEvidence, counts, invariants and schema fields.
- **`.parquet.crc` sidecars:** they differ exactly where their Parquet file differs. The manifest's own `.crc` differs too.
- **`_SUCCESS` markers:** identical in all pairings.

**Owner decision needed:** may the per-file `sha256` values in the manifest, and the Hadoop `.crc` sidecars, differ when they only reflect a Parquet part file that satisfies the record-29 exception? Record 29 allows only "previously documented, explicitly allowed run-specific fields". Record 17 documented the `sha256` values but did not explicitly allow them, and the `.crc` files are not covered. **Until decided, full compliance with record 15 item 4 is not claimed.**

## 3. Attempt 2: unchanged status

- **Evidence status:** the attempt-2 B2 and 4e graph runs and R4 remain single-execution evidence on their pinned source and input bytes. They are not accepted automatically.
- **Results:**
  - B2: 280 edges, R4 PASS 280/280.
  - 4e: 14 edges, R4 PASS 14/14.
  - TE-G4-2: 0 differences.
- **Process finding, preserved:** the dependent execution (the final `sbt check` and attempt 2) ran before the byte-identity decision.

## 4. Other owner decisions now recorded (record 26)

- **Accepted:** whole-work exclusion for an integrity-rejected J08 pair row, separate from unresolved-author pair exclusion.
- **Local scope:** AQE=false is the demonstrated local scope. Deep iteration with AQE on remains unverified, and no EMR readiness is implied.

## 5. Unchanged from record 24

Everything not stated above is unchanged from record 24: open items, counts, inventories and recommendation. In particular these stay open:
- P-G4-L1;
- R4 scope limited to `edge-evidence-v0`;
- metric tables not independently verified;
- the additive change to the Phase 5 reader;
- no entity-resolution-engineer review;
- P-L1, P-N1 and P-N2;
- CR-6 F1–F7;
- G3 and G5.

## 6. Inventories

- **Source:** `16-g4-refrozen-files.sha256` (`6218336e82b303504c209687dc6e7a3a8035f3da7636a8260b6db090ba210d8b`), 21/21 OK.
- **Evidence:** record 25 (121 files) and record 28 (30 files) remain valid. Record 31 pins records 29 and 30 and their check. Record 34 pins every file in this directory except itself, which includes this record and `logs/manifest-crc-check/`.
