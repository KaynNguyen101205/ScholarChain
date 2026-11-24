# Record 32: code-reviewer CR-BYTE-1 of records 27, 28, 30 and 31 (stored by the orchestrator)

**Verdict: CONFIRM.** The five clauses of record 29 hold for every Parquet part file in all 9 fixture pairings (pre, post and post2 × core, w7 and s2).
- The reviewer is read-only. It ran no commands and did not recompute hashes.
- It spot-checked consistency instead: the window-summary SHA-256s agree across `checksum-lists`, `byte-diag/*.json` and `*.exact.json`.

## What the reviewer verified

1. **The Thrift walker in `exactcheck.py:11-58` is correct.** It handles:
   - field-header delta and long form;
   - bool carried in the type nibble;
   - byte, i16, i32, i64, double and binary values;
   - the list and set size-15 escape;
   - maps;
   - struct STOP.

   The only path it can match is (4, rg, 1, col, 3, 2) with i32 elements, and only `FileMetaData.row_groups[*].columns[*].meta_data.encodings` produces that path. The footer must be consumed in full, and the PAR1 magic is checked at both ends.
2. **Each clause is implemented literally** (lines 79-94, 61-69). No other normalization is applied.
3. **All 9 reports give ALL_PASS.** The byte totals reconcile exactly with record 27's range counts. The negative controls fail as expected for clauses 1, 3 and 4.
4. **Pins:** records 28 and 31 cover what they claim, with no self-reference.
5. **Scope:**
   - No claim of cohort repeatability, AQE on, or other versions.
   - No reviewer waiver of byte identity is claimed.
   - The HashSet mechanism is labelled as inferred, separately from the observations.
   - No artifact was rewritten.

## Findings

1. **MEDIUM: the `.crc` sidecars and the manifest's per-file `sha256` values are outside the five clauses.**
   - `exactcheck.py` reads only `*.parquet` files.
   - Record 27 shows the `.crc` files differ wherever their Parquet file differs.
   - Record 29 allows manifest differences only in "previously documented, explicitly allowed run-specific fields". Per-file `sha256` values were documented as differing (record 17), but no record explicitly allowed them.
   - **The owner must decide this** before the package claims full compliance with record 15 item 4.
2. **LOW: `manifest-compare.txt` does not cover the pre/post2 pairings.** Owner: orchestrator. Addressed in record 33.
3. **LOW: record 27's heuristic `classify.py` scans back at most 8 bytes and never checks the struct path,** so record 27 overstated "every range is inside … ColumnMetaData field 2". Record 30 now confirms it exactly. Record 27 is not rewritten.
4. **LOW: the negative controls are incomplete.**
   - Not covered: a length mismatch, an unmatched key, a reordered non-encodings list.
   - Not replayable: the commands and mutated-input hashes were not recorded, and the scratch directory is temporary.
5. **LOW: the UUID-stripping regex is broader than "exactly the documented write UUID".** It removes any hyphen-prefixed UUID-shaped substring anywhere in the path. The actual keys contain no other UUID, so no over-stripping occurred.
6. **INFO: bool values inside a map would be mis-parsed by `exactcheck.py:42`.** Parquet `FileMetaData` has no map fields, and the full-consumption assertion would catch any misalignment.
7. **LOW: record 27 calls a reversal a "rotation",** and `classify.txt` counts ranges rather than lists. Descriptive only.
8. **LOW: `pairdiff.py` silently drops duplicate and unmatched keys.** Superseded by record 30.
9. **INFO: record 27's "cannot be met" is stronger than the evidence;** "was not met in the observed runs" matches it.
