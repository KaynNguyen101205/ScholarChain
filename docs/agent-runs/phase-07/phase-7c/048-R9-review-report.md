# Record 048: R9 code-reviewer refresh after the R8 repairs (read-only)

Received 2026-11-14.
- The reviewer used only Read and Grep, and did not recompute hashes.
- It relied on `gates/T7/t7-files.sha256`.

**VERDICT: APPROVE.** R8-1 to R8-4 are all **RESOLVED**.

## Findings resolved

**R8-1** (`STORAGE.md:2068-2073, 2080-2082`)
- Recreated-empty detection applies only to VERIFIED stages, which matches `GuardedRun.scala:865-878`
  and `CrossStore.scala:281-294`.
- A same-name recreation under a non-VERIFIED stage is a restoration, which matches the I1 trace.
- A different physical index means a different bucket or index name, which matches
  `checkRecorded` (`:844-857`) and the binding key (`IndexBinding.scala:103-104`).

**R8-2** (`STORAGE.md:1791-1811`)
- The documented call path matches `GuardedRun.scala:883-906, 922-997` and
  `CrossStore.scala:181-333`.
- It covers the VALIDATING, PUBLISHED and ABANDONED branches.
- Minor, not raised as a finding: for PLANNED, an `Unchanged` result also runs `checkRecorded`. The
  "Target set" paragraph covers this.

**R8-3** (`PreWriteGuard.scala:475-476`)
- The change is comment-only.
- The surrounding code (`:457-474`, `:477-493`) is the same as what the reviewer read in R8. The line
  count is preserved.

**R8-4** (`ProvisionedReleaseAdversarialSpec.scala`)
- Four `getIndex` Left breaks, one per FailureClass (`:249-261`), and one break for an index of
  another definition (`:262-273`). Both loops run them.
- `checkGuardBreak` (`:168-187`) is consistent with the code (`PreWriteGuard.scala:392-454`).
- `assertNoDataProvisioningPointer` runs for every break (`:282`, `:331`).
- No existing assertion is weakened.

## Finding (verbatim)

**R9-1 | Low | `modules/storage/STORAGE.md:1788`**
- **Defect:** the opening sentence of "Guarded run" still gives the WO-7C-3 three-argument signature,
  `GuardedRunCoordinator.execute(entry, stages, attemptToken)`. The method takes `releaseId` as a
  fourth argument (`GuardedRun.scala:654-659`), as `:1793` and `:1822` of the same section say. This
  text predates R8, and the reviewer missed it in R8.
- **Failure input:** a reader copying the signature from the section's first line gets a call that
  does not compile.
- **Fix:** add `releaseId` at `:1788`, or refer to the call path below it. This does not block
  approval.
- **Owner:** storage-engineer.

## Orchestrator disposition

**R9-1 is carried forward, not repaired in this snapshot.**
- It is a one-token documentation error, Low and non-blocking.
- The correct signature appears in the same section at `:1793` and `:1822`.
- Repairing it would change a reviewed and doc-golden-tested file, which would require a further
  refresh cycle.
- It is listed in the acceptance package for the owner's decision.

**The snapshot is settled at the hashes in `gates/T7/t7-files.sha256`.** The final JDK 17 `check`
follows.
