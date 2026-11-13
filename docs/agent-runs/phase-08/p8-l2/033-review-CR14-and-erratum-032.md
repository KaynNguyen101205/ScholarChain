# Record 033: review P8-CR14 (code-reviewer) and erratum to record 032

## P8-CR14, verdict REQUEST_CHANGES (documentation only; tests approvable)

Read-only review of CM-7/CM-8 (`CarriedMetadataSpec.scala` ~1214-1761) and the P8-S14 doc diff
(`gates/S14/embedding-local-md.diff`).

**Tests (approvable).**
- CM-7 asserts every row of record 031 (`:1411-1513`). It discriminates Rb from Ra and the reconciling run
  c7-4 from the writers c7-1 and c7-3. Its exact-map oracle `composed()` is test-side (no tautology).
- CM-8 asserts the step-4 and step-5 rows, with writer, committer and selector labelled separately
  (`:1663-1758`). It sets no requirement that a served record claims the promoting run.
- The interruption seam is sound and equivalent to `Pb3CommitSelectCrashSpec`:
  - no clock read between `store.commit` and the `generation-validated` append;
  - the clock is read before the line is written;
  - the only `finally` is the lock close;
  - `committedByRunId == c8-4` shows both commit writes landed.
- The structure is consistent with additions only. Byte identity of earlier tests rests on the
  orchestrator's hash check (record 032).

**Documentation.**
- The implemented and absent query-time checks, the `optStr` fallback behaviour, the CM-8 narrative, the
  CM-6c preservation and the D-2/D-4 deferrals all match the code and the records.
- No claim of complete query-time integrity is made, and there is no overclaim about real services or
  acceptance.

**F1 (MEDIUM, blocking, storage-engineer, doc only).**
- Defect: `EMBEDDING-LOCAL.md` ~578-581 and ~948-950 say `select` and `verify` detect a malformed
  `metadataRecord`.
- Inferred from code, not observed: the next ingestion commit of that generation erases the evidence.
  1. A selected target keeps the reference-less entry (`EmbeddingIngestion.scala:1226`).
  2. Because `manifestHolds` is false, the run does not end as `UNCHANGED`; it validates instead, using
     the vector's own metadata.
  3. `store.commit` (`:1314`) re-records the manifest over the reference-less set
     (`LocalGenerationStore.scala:484`).
- Result: `verify` is then ok, `select` no longer refuses, the record is orphaned, and the stale
  fallback becomes the committed served state. The outcome is reported as an ordinary `LIVE_SET_UPDATED`.
- For a non-selected target, ingestion also commits before `select`.
- Requested: correct the document only; no code change. Routed as P8-S15.

**F2 (LOW, orchestrator).** Record 032 says "Additions only: 7 tests". The correct figure is **6 new
tests** (`test(` blocks at `:1402, 1426, 1455, 1477, 1653, 1704`): 19 -> 25, matching the 25/25 gate.
Corrected below. Record 032 itself is left unchanged.

**INFO.**
- I1: `verify(A).ok` at CM-8 step 4 is logged with `info` only, not asserted.
- I2: the step-4 pointer is asserted equal to its pre-step value; the literal c8-2 comes from `info`
  output.
- I3: the c8-4 provider calls are not asserted.
- I4: the doc diff's "before" file was in the scratchpad. It is tied to `EMBEDDING-LOCAL.md`
  `8d8069a9...` in `028a`.
- I5: "documented local contract, not a defect" rests on record 031's reading.

## Erratum to record 032 (record 032 unchanged)

- Section 1: "Additions only: 7 tests, +548 lines" should read **"Additions only: 6 tests, +548
  lines"**.
- Section 1, CM-8 table: `verify(A).ok` is an `info` observation, not an asserted row (CR14 I1).
- Section 1, CM-8 table: `selectedByRunId c8-2` is observed through `info`. The assertion is "unchanged
  from before step 4" (CR14 I2).

## Disposition

- The final `sbt check` was started after this review, because the test and code snapshot is settled
  and only Markdown remains to change.
- The F1 doc fix (P8-S15) runs in parallel; no test reads `EMBEDDING-LOCAL.md`.
- A delta review of the doc follows.
