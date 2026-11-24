# Record 022: work order P8-CR11 (code-reviewer), read-only review of the carried-metadata repair

Issued by the orchestrator, 2026-11-13. Owner: `code-reviewer`. Read-only.

## Target

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, base `eed8da8`. Full change:
`docs/agent-runs/phase-08/p8-l2/gates/CR11-input/tracked-vs-eed8da8.diff`, plus the files listed in
`untracked-files.txt`.

The delta since your P8-CR9/CR10 reviews is every file whose hash differs from
`014a-final-snapshot.SHA256SUMS`:
- `EmbeddingIngestion.scala`, `LocalGenerationStore.scala` and `MetadataRecords.scala`;
- `CarriedIdentitySpec.scala` and the new `CarriedMetadataReconciliationSpec.scala`;
- `EMBEDDING-LOCAL.md`;
- test-engineer's new `CarriedMetadataSpec.scala` and the changed `Pb5CarriedIdentitySpec.scala`.

Specification: record 015 (human order, "CARRIED METADATA") and record 016 (field classes, rule,
frozen rows). Owners' claims: records 020 and 021. Verify them; do not adopt them.

## Questions

1. **Authority and field classes.**
   - Is the authority rule sound?
   - Can a switch still serve obsolete source-document metadata silently, through any path?
     Consider in particular: resume after a crash between commit and select; the in-place update; a
     carried chunk that is also leftover; a target record that is missing or altered; a selected
     generation without a record (vector-file metadata).
   - Is anything copied wholesale across models?
   - Are model-specific fields always the target's?
2. **Safety.**
   - No vector file is written, and no re-embedding happens.
   - Records are create-only.
   - The composed record is validated before commit.
   - PB3: membership, manifest and `select` checks are intact, including after a crash.
   - PB5 still takes precedence.
   - The previous selection is kept on every failure.
   - Unrelated indexes are untouched.
   - The pre-check is never stricter than the commit, and nothing is written before blocking.
3. **Run/audit.** No run-field contract is invented. Assess the copied provenance `runId` and the
   metadata `runId` = reconciling run against record 015's "do not invent the pending shared
   runId/loadRunId contract".
4. **Tests.**
   - Independent and module tests assert the frozen rows exactly.
   - The changed assertions are only those listed in records 020 and 021.
   - No tautologies.
5. **Documentation.**
   - `EMBEDDING-LOCAL.md` matches the code.
   - Dispositions 1, 2 and 4 are stated as record 015 asks.
   - No real-provider or AWS claims.
6. **Ownership.** Writes stay within each owner's paths, and the semantic-context v1 binding files
   are unchanged.

## Output

Give a verdict of APPROVE or REQUEST_CHANGES.
- List findings by severity, each with file:line evidence and a failure scenario.
- Add non-blocking INFO notes separately.
- Read, Grep and Glob only.
