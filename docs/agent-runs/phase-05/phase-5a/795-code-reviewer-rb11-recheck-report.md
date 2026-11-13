# Record 795: code-reviewer 5A-REVIEW-768-B4 (order 794): APPROVE. Re-check of review 785 F1 to F4 against record 792

Stored by the orchestrator. The report is condensed here. The reviewer had no Bash. It read only the export manifests and no part file.

## Verified

- **F1.** On a failed move, the target is re-checked with `occupied()` (NOFOLLOW, so it catches dangling links too).
  - If anything is there, the result is REFUSED `EXPORT_TARGET_EXISTS`. Otherwise it is FAILED `EXPORT_PUBLISH_FAILED`. This does not depend on the exception class.
  - Cleanup deletes only the staged files and the staging directory.
  - Tests cover a directory, a file or a link appearing at the target (each left untouched, nothing written through the link), the PUBLISH_FAILED case, and the pinned empty-directory residual.
  - The reason for re-checking rather than claiming first, and the re-check race, are documented.
- **F2.** `realOf` resolves real paths and compares them by whole component, in both directions, with equal paths also refused. `firstLink` uses NOFOLLOW. Step 8 checks the `match-decisions` and `policy=` links. Both of review 785's inputs are tested, plus further link cases, each asserting the run is unchanged and no staging was created in it.
- **Step-9 correction.** `createDirectories` failures are FAILED `EXPORT_DIRECTORY_CREATE_FAILED`. Only an existing staging directory is REFUSED `STAGING_OCCUPIED`. Tested.
- **F3.** Every code that review 785 listed now has a test, plus a live and a dangling link at the target. The duplicate-file-name branch is truly unreachable (`DecisionRunCompletion` line 173).
- **F4.** JOBS.md line 1885 and the wording on the files order (gate `UnsignedUtf8`, `DecisionRunGate` line 719) are corrected. The steps table, publication text and residuals match the code.
- **Seams.** Production seams are no-ops, `runWith` is `private[hadoop]`, the runner calls `run()`, and seam exceptions are contained.
- **Mutation evidence.** It is consistent: exactly the four named tests would fail.
- **J10 and its outputs** are untouched. The r2 manifests have the same Dc prefixes, and their counts equal record 735.
- **No regression.** The only new effect on success is that any symbolic link in a path prefix is refused, which fails closed.

## Findings (INFO, none blocks)

- **N1.** The spec header and JOBS.md say two branches are untested. A few more are unreachable without a race or an invalid Dc: the producer branch of NOT_J10, the unsafe-policy-label branch, the step-9 `createDirectory` branches, and the pre-move occupied branch. The wording overstates coverage slightly. Optional fix by hadoop-engineer.
- **N2.** The link rule refuses on a host whose checkout path contains a symbolic link. It fails closed, is documented, and does not affect this host.
- **Review 785 F5** stays open for Phase 7.
