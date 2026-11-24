# Record 39: code-reviewer CR-BYTE-2 on record 36 and `depcheck.py` (stored by the orchestrator)

**Verdict: APPROVE (CONFIRM).** No blocking defect. Record 32's MEDIUM finding 1 can be closed for the nine fixture pairings under record 35.

The reviewer is read-only:
- it ran nothing and did not recompute hashes or CRCs;
- it read the `sp-g4-3` trees and the record-37 evidence;
- it did not read phase-05 pool directories, gold labels or evaluation sheets.

**Pins verified by the orchestrator before the review:**

| Pin | SHA-256 | Result |
|---|---|---|
| Record 37 | `e98186274a6aa10ee94eb76b516fb4f058373e204a8dc72033a59210ddf2c60c` | 14/14 OK |
| Record 38 | `c8d539fc102e3cabea7ff842246ce391f549086f902435960333c6895a87fc83` | 197/197 OK |
| Source inventory 16 | `6218336e82b303504c209687dc6e7a3a8035f3da7636a8260b6db090ba210d8b` | 21/21 OK |

## What the reviewer verified

1. **Manifest coverage** (`depcheck.py:47-57`). Each manifest entry is checked for existence, size and exact `sha256:` digest. Every Parquet file must be listed exactly once, and duplicate entries fail. Only Parquet files are listed in the manifest; `_SUCCESS` files and the manifest itself are covered by P2 and I2 instead. The counts reconcile: core 134 = 2 × (47 + 19 + 1).
2. **CRC** (`depcheck.py:26-35`):
   - the header magic and big-endian `bytesPerChecksum` are handled correctly;
   - every chunk's CRC is recomputed, and CRC32 (not CRC32C) is correct for ChecksumFileSystem sidecars — empirically confirmed, since every non-empty file passed;
   - the exact sidecar length is required;
   - missing sidecars and orphans are detected, and the check fails closed.
3. **Pairings and whitelist.** All nine pass. P1 rejects ambiguous and unmatched keys. P2 waives only differing Parquet files, their `.crc` and the manifest pair, and `_SUCCESS` must be identical. P3's sha256 waiver is index-bound, and abuse is caught by the path-equality and I1 checks. Holes: findings 1 and 2.
4. **Closing record 32 finding 1:**
   - every differing `sha256` belongs to a differing Parquet file;
   - each digest matches its own run's bytes and every `.crc` is valid;
   - the differing-Parquet counts equal record 30's figures in all nine rows;
   - the five run-specific fields match record 17.
5. **Scope:** compliant. Record 36 disclaims whole-file byte identity, cohort repeatability, AQE on and other versions. It keeps attempt 2 unaccepted and the process finding preserved, and makes no retrospective approval claim.

## Findings (none blocking)

1. **LOW:** P3 flattens the JSON lossily. Empty containers produce no leaves, `True == 1` and `6 == 6.0` compare equal, and key order and formatting are never compared. The manifest is also wholly exempt from P2's raw-byte comparison, so "other differences limited to the five fields" is proven at the JSON-value level, not the byte level.
   - Checked: empty containers (`limitations`, `unexpectedFiles`, `changedAfterReadback`) are `[]` in all nine manifests.
   - Not established by the pinned evidence: bool/int coercion and raw formatting.
   - Fix: a raw-byte comparison after substituting only the permitted values.
2. **LOW:** the run-specific waiver matches by leaf name anywhere in the manifest and accepts absent against present. Not exploited: each of the five keys occurs exactly once in every manifest, at the expected path. Fix: whitelist full paths and require presence on both sides.
3. **LOW:** the link to record 30 is by count reconciliation, not a set comparison. Record 36 also did not re-verify the checksum lists against the trees when `depcheck.py` ran, and its wording "exactly the ones record 30 found" is imprecise. See the orchestrator note below.
4. **LOW:** the negative controls are thin and not replayable.
   - Only four controls were run, in a temporary scratch directory, with no mutation commands or mutated-input hashes recorded, and the output was summarized.
   - Not covered: a missing or orphan sidecar, a `sha256` change on an identical Parquet file, a `.crc` change for an identical file, a non-UUID path change, ambiguous or unmatched keys, a size mismatch, unlisted or duplicate entries, and a run-specific key moved or absent.
   - This is the same limitation as record 32 finding 4.
5. **LOW:** record 36 marks record 15 item 4 "SATISFIED" citing only the byte basis. Item 4 also requires that all existing graph tests pass unchanged and an explicit statement of whether any output byte can change. Record 36 should cite gate 40 (record 16: 470/0/3, EXIT 0) and the record 16/27 statements, or narrow "SATISFIED" to the byte sub-clause.
6. **INFO:** record 36's "bytesPerChecksum (512 here)" is not in the pinned output.
7. **INFO:** empty `_SUCCESS` files are trivially CRC-valid. Their identity rests on P2 and the pinned empty-file hash, which is adequate.

## Orchestrator post-review note (finding 3, read-only)

On 2026-11-16, after the review, the orchestrator re-verified the nine record-28 checksum lists (`logs/byte-diag/checksum-lists/*.sha256`) against the `sp-g4-3` trees with `sha256sum -c`:

| Run | core | w7 | s2 |
|---|---|---|---|
| pre | 134/134 | 136/136 | 130/130 |
| post | 134/134 | 136/136 | 130/130 |
| post2 | 134/134 | 136/136 | 130/130 |

Output: `logs/cr-byte-2/checksum-lists-reverify.txt`.

The trees are therefore byte-identical, file for file, to the lists pinned in record 28. Records 30 and 36 both read those same bytes, because the lists were captured before record 30 and still match after record 36. This binds the inputs mechanically. It is not a per-file set comparison against `*.exact.json`.

## Disposition

- **Record 32 finding 1 (MEDIUM): closed** for the nine fixture pairings under record 35, on the CR-BYTE-2 CONFIRM.
- **Record 15 item 4 is satisfied in two parts:**
  - **Byte sub-clause:** satisfied under records 29 and 35, as checked by records 30 and 36.
  - **"All existing graph tests pass unchanged" and the statement on byte changes:** satisfied by:
    - gate 40 (`logs/g4-iter/40-gate-3-teoNZT.log`, EXIT 0, 470/0/3);
    - the final `sbt check` on the frozen bytes (`logs/18-sbt-check.log`, EXIT 0);
    - records 16, 17 and 27 together, which state that output rows are unchanged and that Parquet file bytes change only in the footer encodings-list order and the dependent metadata.

  Item 4 is not met as whole-file byte identity.
- **Findings 1, 2, 4 and 6:** carried as tool-hardening limitations; nothing is rewritten.
