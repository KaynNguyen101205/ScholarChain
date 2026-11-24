# Record 046: S11 documentation and comment repairs (storage-engineer, R8-1 to R8-3) and orchestrator verification

## 1. S11 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE.
- Two files changed: `STORAGE.md`, and `PreWriteGuard.scala` (comment text only, at `:475-476`).
- No test was edited and nothing under `tests/**` was touched.
- Every edit was made with Edit.

**R8-1 (`STORAGE.md`):**
- Detection of a recreated empty index applies only when the vector stage is already VERIFIED.
- For a PENDING, LOADING or FAILED vector stage, a recreation under the same bucket and name with
  identical binding bytes cannot be told apart from the original (E3). It is treated as a
  restoration: the stage is reloaded, and the run publishes once both presence checks pass.
- "A different physical index" now means a different bucket or index name, and that requires a new
  run.

**R8-2 (`STORAGE.md`):** the call path now matches the code.
1. `execute`, then validation.
2. The ledger.
3. Either PLANNED (`pinBindings` plus `run-targets-v2`) or LOADING/FAILED (`checkRecorded`).
4. Acquire the locks.
5. `checkProvisioned`.
6. `verifiedStagesPresent`.
7. `publish`: `loadAndVerify`, then presence before VALIDATING, then presence before PUBLISHED, then
   the pointer.
8. Release.

The VALIDATING, PUBLISHED and ABANDONED branches are described as implemented.

**R8-3 (`PreWriteGuard.scala`):**
- The comment now reads: "Standalone diagnostic only: a LEGACY v1 binding, if present, must match the
  plan. Since WO-7C-4 the loader neither writes nor reads v1 (only v2), so this gates no load (R8-3)."
- The edit keeps the same line count, so no line number in the file moves.
- The class files were not byte-compared.

**Gates:**
- `scalafmtOnly` and `scalafmtCheckAll`: success.
- `storage/compile`: 1 source, no warnings.
- `StorageDocGoldenSpec` plus `PreWriteGuardSpec`: 32/32.

**New hashes:**
- `STORAGE.md`: `ecba50cd…1668`
- `PreWriteGuard.scala`: `85f5ad04…68d`

## 2. Orchestrator verification

**Hashes.**
- They are recorded in `gates/S11/s11-files.sha256`.
- Every path other than these two files is byte-identical to `gates/S10/s10-files.sha256`.

**Comment-only change.**
- `git diff -U0` against HEAD on `PreWriteGuard.scala` shows the R8-3 comment line replaced, alongside
  the cumulative S9 changes.
- The S11 edit is confined to the comment.

**Next steps:**
1. T7 (R8-4).
2. The R9 refresh review.
3. The final check.
