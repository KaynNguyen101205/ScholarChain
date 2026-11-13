# Record 785: code-reviewer 5A-REVIEW-768-B2 (order 784): APPROVE (R-B11 export, record 781)

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer had no Bash. It read only the two export manifests and no part file.

## Checks (all pass)

1. **Layout.** It equals R-B11 and MS §12. README adds no further detail.
2. **Input.** The run is read only through `DecisionRunGate.openDecisionRunWith`, which is identical to `openDecisionRun`.
3. **Byte identity.** Copies come from the gate-verified bytes, are written CREATE_NEW, then read back and re-hashed. The Dc hash is rechecked on a second gate pass. `openExport` re-renders the manifest and requires byte equality.
4. **Publication.** Never-overwrite and atomic publication hold. The empty-directory residual is acceptable for a local single-operator export. An optional closure is to claim the target first.
5. **Codes.** 19 REFUSED and 6 FAILED codes. Exactly one is set per result, with exit 2 or 3.
6. **J10.** No change to J10, its outputs or its accepted sets.
7. **No S3, AWS or network** is used.
8. **Determinism** holds, and is tested.
9. **Required tests are present:** success, hash mismatch, existing target and non-committed run.
10. **Real-run counts.** Both manifests equal record 735, including the kind-by-outcome rows and the hash prefixes.

## Findings (none blocks)

- **F1 (LOW).** A non-empty target that appears during the rename makes `rename(2)` fail with ENOTEMPTY or ENOTDIR. JDK 17 maps these to a plain `FileSystemException`, so the result is FAILED `EXPORT_PUBLISH_FAILED` (exit 3), not REFUSED `EXPORT_TARGET_EXISTS`. JOBS.md line 1927 claims a refusal, and no test covers the case. This is reasoned from the JDK source.
- **F2 (LOW).** The "export root not inside the run directory" check is textual. A root that is a parent of the run's `policy=` path, or a symlink to the run, could place staging inside the run directory. That breaks the "writes nothing into the decision run" invariant, though the gate still binds.
- **F3 (LOW).** These codes have no test, yet the spec header claims they do:
  - REFUSED: NOT_J10, FILE_ABSENT, EVIDENCE_CLASS_MISMATCH, UNSUPPORTED_SOURCE_PATH, RECORD_NOT_READABLE, POLICY_MISMATCH, DUPLICATE_DECISION_ID, RECORD_COUNT_MISMATCH.
  - FAILED: DIRECTORY_CREATE_FAILED, WRITE_FAILED, COPY_MISMATCH, PUBLISH_FAILED, VERIFY_FAILED.
  - Also a symlink at the target.

  These matter because `tally` is shared with the `openExport` reader.
- **F4 (LOW, docs).** JOBS.md line 1885 still says "No real J10 run has run". Line 1929 should name the gate's UnsignedUtf8 listed-path order, not "Dc's listed-path order".
- **F5 (INFO, Phase 7).** `decision-export-completion-v1` is Hadoop-local. Before storage-engineer's S3 copy reads it, domain-engineer must move it into `modules/core` (CLAUDE.md: batch modules exchange data through core contracts). The manifest records an absolute local `runDir`.

## Disposition

F1 to F4 go to hadoop-engineer in order 786. F5 stays open for Phase 7 planning.
