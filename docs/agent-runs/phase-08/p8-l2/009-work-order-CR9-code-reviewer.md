# Record 009: work order P8-CR9 (code-reviewer), read-only review of P8-L2

Issued by the orchestrator, 2026-11-13. Owner: `code-reviewer`. Read-only; write nothing.

## Review target

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, base `eed8da8` (P8-L1 accepted). Inputs:

- `docs/agent-runs/phase-08/p8-l2/gates/CR9-input/tracked.diff` (`git diff eed8da8 -- modules tests`)
  and `untracked-files.txt` (6 new files; read them in the worktree). Review snapshot identity:
  SHA-256 of the diff followed by the sorted new files = `eb8a9887...3058`.
- Specification: record 001 sections 3-4 (policies, frozen expectations), record 003 (work order incl.
  the `Provenance.runId` clarification), record 002 (independent tests). Owners' claims: records 006,
  007 (read them last, and verify rather than adopt).
- Scope: `scholarchain.storage.embedding` (Scala 3, project `storage`), `modules/storage/EMBEDDING-LOCAL.md`,
  the storage module tests and `tests/adversarial/embedding/**` changes.

## Questions to answer with evidence (file:line)

1. PB1: Can a metadata-only update ever rewrite a vector file, serve a metadata record that does not
   match its live entry, or bypass validation, PB3 manifest-checked selection or `verify`? Is a run-ID
   change alone ever treated as an update (Runs B/D)? Is state without updates byte-compatible with
   P8-L1 (live.json, generation.json, membership digest, queue items)?
2. PB2: attempt accounting (attempt on entry to `IN_PROGRESS`, at most `maxAttempts` per unit and
   run); a single-unit permanent failure is never resent in the run, including resume/replay after an
   interruption with `sendAlone` items in flight; no unbounded loop in `while (current.values.exists(_.runnable))`;
   rejection fields; the index commit stays blocked.
3. Switch pre-check: is it ever stricter than the post-embedding check (would it block a switch the
   post-check accepts), or does it write anything (queue, document, generation, selection) before
   blocking? Are PB3 crash-recovery and PB5 carried-key guarantees intact?
4. Tests: do the independent and module tests actually assert record 001's rows (no tautologies, no
   assertions weakened beyond the changes listed in records 006/007)?
5. Documentation: does `EMBEDDING-LOCAL.md` match the code, state residuals honestly, and avoid
   claiming real-provider/AWS results?
6. Ownership: writes only within each owner's paths; semantic-context v1 binding files unchanged
   (`docs/agent-runs/phase-08/p8-l2/005a-semantic-context-v1.SHA256SUMS`).

## Output

APPROVE or REQUEST_CHANGES, findings ranked by severity with file:line evidence and a concrete failure
scenario for each defect; separate non-blocking INFO notes. Do not run commands; you have Read, Grep
and Glob only.
