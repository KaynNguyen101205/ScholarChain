# Record 033a: P8-S15 documentation fix (CR14 F1) and review P8-CR15 (APPROVE)

## P8-S15 (storage-engineer, documentation only, STATUS: COMPLETE)

- `modules/storage/EMBEDDING-LOCAL.md`: `b7452e7f...9d68` -> `558f02dd0c3d41fddfff93bf44e35d57dbbcc58fe6258062e2a7840afae46f6f`
  (verified). Edited at 15:59:40 CST, during the final check. No test reads this file.
- No other file changed (verified with `git status`). No sbt was run.
- Changed passages:
  - Malformed-`metadataRecord` block (~578-601). Detection by `select`/`verify` is "temporary": it lasts
    only until the next ingestion commit of that generation, which re-records the manifest over the
    reference-less live set and is reported as an ordinary outcome.
  - Limitations bullet (~966-971), changed to match.
  - Both passages are still marked "unresolved and untested" and "inferred from the code and not tested".
- The engineer confirmed CR14's chain and narrowed it in the document:
  - Detection survives runs that do not reach a commit: empty eligible input, or any block.
  - A same-key input chunk is decided against the vector file's metadata. It gets a new record if the
    metadata differs; otherwise it stays reference-less with metadata equal to the input's.
  - A carried switch chunk whose source fields differ is reconciled to a new record.
  - A switch's outcome is SELECTED.
  - Calling `select` or `verify` directly before such a commit still detects the problem.

## P8-CR15 (code-reviewer), verdict APPROVE

- F1 is resolved.
- Each added condition was checked against the code. File/line references:
  - `EmbeddingIngestion.scala:1175, 1225-1226, 1286-1288, 1314, 1385, 873-885, 784-788`
  - `LocalGenerationStore.scala:376, 440-441, 448-486, 569-570, 849-862, 494-501`
  - `LocalFiles.scala:108-111`
- The honesty markers are intact.

INFO notes (optional wording, not applied):

- **I1.** "Two cases differ" leaves out two more cases that do not serve the fallback:
  - an input chunk at a different key retires the entry;
  - a non-carried target entry on a switch is excluded as a leftover.
- **I2.** After a blocked run, `select` refuses because the last validation failed, not because of
  `manifest-mismatch`. `verify` still reports the mismatch.
- **I3.** The Limitations bullet simplifies the cases that receive a new record, and it does not
  cross-reference the detail block.
- **I4.** A same-key update emits `metadata-updated`. That event does not name the lost reference.
- **I5.** All of this is code reading; nothing was observed in a test.
