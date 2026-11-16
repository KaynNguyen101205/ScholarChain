# Record 27: byte-level diagnostic of the SP-G4-3 fixture artifacts (orchestrator)

**Authority:** record 26, the owner's order and decisions of 2026-11-16, transcribed verbatim.

**Scope:** only the existing pre/post/post2 artifacts were inspected, using installed tools (python3 stdlib, javap). No build, test, cohort run, source edit or installation took place. Records 00–25 are not modified.

**Byte identity:** the byte-for-byte criterion of record 15 item 4 is still in force. No reviewer waived it: CR-G4-3 (record 19) commented on it and left the decision to the owner.

## Owner decisions recorded (record 26)

1. The byte-for-byte criterion is kept for now, pending this diagnosis.
2. The attempt-2 results are preserved as **executed but not accepted**. The chronology and the process deviation stand as recorded in the decision packet: attempt 2 and the final check ran before the byte-identity decision.
3. **Accepted:** whole-work exclusion for an integrity-rejected J08 pair row, separate from unresolved-author pair exclusion.
4. The demonstrated local scope is AQE=false. Deep iteration with AQE on remains unverified, and no EMR readiness is implied.

## Artifacts

- **Location:** `modules/spark/target/phase06-int/g4/sp-g4-3/{pre,post,post2}/{core,w7,s2}/run=…/`. These are fixture runs with fixed graph run IDs.
  - **pre:** the fix reverted.
  - **post** and **post2:** the same fixed code, run twice.
- **Comparison method:** Parquet part files are paired by path after removing the write UUID. Every byte is compared (`tools/pairdiff.py`), and every differing range is classified (`tools/classify.py`).

## Result 1: every differing byte is inside the Parquet footer

The following holds for all 3 fixtures × 2 pairings:
- every differing file has the same length in both runs;
- **0 differing bytes lie outside the footer** (`FileMetaData`, located from the final 8 bytes);
- data pages, dictionary pages and everything before the footer are byte-identical.

| Fixture | Pairing | Parquet files | Files with differences | Differing ranges | Ranges outside the footer | Ranges not inside an `encodings` list |
|---|---|---|---|---|---|---|
| core | post vs post2 (same code) | 47 | 45 | 607 | 0 | 0 |
| core | pre vs post | 47 | 41 | 98 | 0 | 0 |
| w7 | post vs post2 | 48 | 46 | 619 | 0 | 0 |
| w7 | pre vs post | 48 | 43 | 279 | 0 | 0 |
| s2 | post vs post2 | 46 | 44 | 359 | 0 | 0 |
| s2 | pre vs post | 46 | 44 | 849 | 0 | 0 |

Source: `logs/byte-diag/classify.txt` and the six `*-vs-*.json` files.

## Result 2: the "few swapped adjacent bytes" statement, corrected

Every differing range is inside a Thrift-compact `list<i32>` in a column chunk's `ColumnMetaData` field 2, `encodings`. The list in each file holds the **same set of Encoding values in a different order**. Most ranges are a 2-byte swap of two adjacent one-byte entries. In three-entry lists the difference can instead be a rotation, which shows up as non-swap ranges: w7 pre/post 79 and s2 pre/post 278. No statistics, schema, key-value metadata, offsets, sizes or row counts differ.

**Worked example (core post vs post2):** `window-summary` part-00000, offset 6578. The footer starts at 3279 and is 8807 bytes long. The bytes after the list header `0x35` are `08 00 06` in post and `08 06 00` in post2: [BIT_PACKED, PLAIN, RLE] against [BIT_PACKED, RLE, PLAIN].

**Permutations observed** (counts per pairing are in `classify.txt`): the encoding sets {BIT_PACKED, PLAIN_DICTIONARY}, {BIT_PACKED, PLAIN_DICTIONARY, RLE}, {BIT_PACKED, PLAIN, RLE}, {PLAIN, RLE}, {BIT_PACKED, PLAIN} and {RLE, PLAIN_DICTIONARY}, each in varying order.

## Result 3: the mechanism (from the library bytecode)

`logs/byte-diag/parquet-1.13.1-encodings-javap.txt` is a `javap` dump of `parquet-hadoop-1.13.1.jar`, the version on the sparkAnalytics classpath. It shows:
- `ColumnChunkPageWriteStore$ColumnChunkPageWriter` collects each chunk's encodings in a `java.util.HashSet`;
- `ParquetMetadataConverter.toFormatEncodings(Set)` copies that set into the footer list in `Set.iterator()` order.

`org.apache.parquet.column.Encoding` is a Java enum, and its `hashCode` is the inherited identity hash, which can change from one JVM run to the next. HashSet iteration order can therefore change between runs, which matches what was observed. This mechanism is inferred from the bytecode and from Java enum semantics; it was not observed at runtime.

## Representative files (core; full paths under `modules/spark/target/phase06-int/g4/sp-g4-3/`)

| Pairing | Output | A: path, length, SHA-256 | B: path, length, SHA-256 | Differing bytes / ranges |
|---|---|---|---|---|
| post vs post2 | window-summary 2020-2020 | `post/core/run=run-0000000000000000000000000006b301/window-summary/window=2020-2020/part-00000-5a3fa347-a512-40e6-9586-fe8716eceaec.c000.snappy.parquet`, 12094, `b67706377f67169c4cc10b957dff2c29fc54d243d59892cf200a09debba28299` | `post2/core/…/window=2020-2020/part-00000-008b0c15-db54-4411-a1b1-cb337db323b0.c000.snappy.parquet`, 12094, `f5cd137ed08b8e9f03cf74c01aac782b285b8f8b64d3abbfb93ed47043dda0b2` | 2 / 1 (offset 6578) |
| post vs post2 | coauthor-edges 2020-2020 | `post/core/…/coauthor-edges/window=2020-2020/part-00000-d42fcf77-b1de-4c45-a2af-1932d499220f.c000.snappy.parquet`, 6781, `49558e092af6f19f877ad43bc850709420588badaabead4da9c1b4abfcf0ac82` | `post2/core/…/part-00000-bd772c13-687c-4aa2-9d19-1f7c13344afd.c000.snappy.parquet`, 6781, `8853c1ce82680f1a9df4e058037be024cdb26bbf71a5fb4db218e07c2d73879a` | 32 / 16 |
| post vs post2 | work-inclusion part-00000 | `post/core/…/work-inclusion/part-00000-e24e97f9-297b-4e65-a891-1f398cf55f9d-c000.snappy.parquet`, 12277, `ee1b4b4d3ac98e1b9bf494188202bcf1324c5c5964f15207fc8e74ad303afeaf` | `post2/core/…/part-00000-adffed0e-29ce-4dc8-8763-6f2d4c9b779d-c000.snappy.parquet`, 12277, `a8d7e365b4d9398bd16d4f49969532c19d9376c065437e700f2bd2913fd33c6a` | 68 / 34 |
| post vs post2 | rejected-records part-00000 (control) | `post/core/…/rejected-records/part-00000-29612e30-082a-4307-b34a-f944f8790b62-c000.snappy.parquet`, 1192, `1387a5f7…58f6` | `post2/core/…/part-00000-f12fc605-52c4-42bf-af1c-885e252ed6d9-c000.snappy.parquet`, 1192, `1387a5f71f8f58273eac8d83e1b1efb89a68cf436bbfd46295d58dbf28a758f6` | 0 (identical) |
| pre vs post | window-summary 2020-2020 | `pre/core/…/part-00000-cfe7552d-ffa0-49b8-8c79-f4219e07c551.c000.snappy.parquet`, 12094, `f5cd137ed08b8e9f03cf74c01aac782b285b8f8b64d3abbfb93ed47043dda0b2` | post, as above, `b6770637…8299` | 2 / 1 |
| pre vs post | work-inclusion part-00000 | `pre/core/…/part-00000-d63a561b-cb7b-42d7-a33a-f66aaca722f6-c000.snappy.parquet`, 12277, `349908ffa837bc3807a3aae56b76f6d44e91531292c0eb32d6f557766d491758` | post, as above, `ee1b4b4d…afeaf` | 20 / 10 |

**Notable:** the **pre**-fix `window-summary` file is byte-identical to the **post2** file (`f5cd137e…a0b2`) and differs from the **post** file. Whole-file byte identity therefore varies with the JVM run, not with the fix.

**Other files, post vs post2** (from the preserved checksum lists):
- every `.parquet.crc` file differs where its Parquet file differs (45/47, 46/48 and 44/46);
- the run manifest and its `.crc` differ;
- all `_SUCCESS` markers are identical.

## Limits of the `Row.toString` comparison

The output schemas, from the Spark row metadata in the footers of 141 core files, use these field types: string 1530, long 586, integer 161, double 27, boolean 33, array<string> 126. There are no binary, map, decimal or timestamp fields. Against these, `compare-content.scala` (rows collected, then `Row.toString`) cannot detect:
- a null string against the literal string "null";
- an array<string> element ambiguity, for example an element containing ", " against a split element, or a null element against "null";
- a change of NaN payload in the 27 double fields (`Double.toString` is otherwise exact, including -0.0);
- field names, types and nullability, which are not compared at all.

**These limits are now superseded for the fixtures.** Result 1 shows that the data pages, dictionaries, statistics and footer schema and metadata bytes are identical. The only exception is the order of the `encodings` lists, which is stronger evidence than any decoded-row comparison.

## Proposed replacement criterion (for the owner's decision; NOT adopted)

**A. Reproducibility across runs (pre/post, rerun to rerun).** For every Parquet output, two runs are equivalent when all of the following hold:
1. the same set of part files, paired by output path after removing the write UUID;
2. equal lengths;
3. byte-identical except within the footer `ColumnMetaData.encodings` lists;
4. each such list holds the same multiset of Encoding values.

Equivalently: the files are byte-identical after canonicalizing the order of every `encodings` list. The manifest must be equal except for the documented run-specific fields: file paths with write UUIDs, file SHA-256s, `checkpointDir`, `runDirectory`, `spark.app.id`, `spark.app.startTime` and `spark.driver.port`. `.crc` files follow their data files. `_SUCCESS` files are byte-identical.

This is a byte-level criterion: it excludes everything except the one diagnosed nondeterministic field. It is not a decoded-row criterion, and it is stricter than "identical rows in order".

**B. Integrity of each retained artifact (unchanged and exact).** Every retained file keeps its exact SHA-256 pin. This covers:
- the run manifest's file digests, which `readVerified` checks;
- the evidence inventories (records 25 and 28);
- the source inventory (record 16).

Criterion A never relaxes exact integrity checks on any retained artifact. It only defines what counts as "the same result" between two separate executions.

## What remains unexplained or unproven

- **Mechanism:** inferred from bytecode and enum semantics, not observed at runtime. It was not proven that a single JVM always yields the same order.
- **Coverage:** the diagnosis covers only the three SYNTHETIC fixtures. No real-cohort output (B2, 4e) has been run twice, so cohort-level variance is unmeasured, and attempt 2 cannot be checked against Criterion A without an authorized rerun.
- **Other sources of nondeterminism:** not ruled out for conditions absent here: multiple row groups, column or offset indexes, bloom filters, larger files, AQE on, or a different Parquet or Spark version.
- **Equivalence check not implemented:** Criterion A is implemented only by this read-only diagnostic script. No production or test equivalence check exists.
- **pre/post distribution:** why pre/post shows fewer permuted ranges than post/post2 is not explained beyond per-JVM hash variation.

## New evidence (not in record 25; pinned separately by record 28)

All under `docs/agent-runs/phase-06/integration-02/`:
- `26-owner-decisions-byte-diagnostic-order.txt`
- `27-byte-diagnostic.md` (this record)
- `logs/byte-diag/checksum-lists/`: 18 files. These are byte-identical copies (`cmp` OK) of `sp-g4-3/{pre,post,post2}/{core,w7,s2}.{sha256,norm}`.
- `logs/byte-diag/{core,w7,s2}-{post-vs-post2,pre-vs-post}.json`
- `logs/byte-diag/classify.txt`
- `logs/byte-diag/parquet-1.13.1-encodings-javap.txt`
- `logs/byte-diag/tools/pairdiff.py` and `logs/byte-diag/tools/classify.py`

## Remaining owner decision

Adopt Criterion A, which allows byte differences only in the order of the footer `encodings` lists with the same multiset, in place of whole-file byte identity for record 15 item 4. Either:
1. **(a)** on the fixture evidence alone; or
2. **(b)** after an authorized second run of each real cohort to measure cohort-level variance against Criterion A; or
3. **(c)** not at all, keeping whole-file byte identity. That cannot be met by Spark 3.5.8 with parquet 1.13.1 as observed.

Until decided, attempt 2 stays executed but not accepted, and the snapshot is not accepted.
