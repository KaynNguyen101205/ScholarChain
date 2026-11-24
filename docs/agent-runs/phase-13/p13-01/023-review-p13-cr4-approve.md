# Record 023 — Code review P13-CR4 (delta v3 → v4): APPROVE

- **Date:** 2026-11-14.
- **Reviewer:** `code-reviewer`, read-only. It wrote nothing. The orchestrator stored this report and condensed it.
- **Candidate:** `candidate-manifest-v4.sha256` (`c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`), 60 files.
- **Byte check:** after the review the orchestrator ran `sha256sum -c` on the manifest, and all 60 files passed. The reviewed bytes are the manifest bytes.
- **Delta (confirmed by the reviewer):** 4 scripts and 13 test files changed or new. The other 43 hashes are identical to v3.

## Verdict: APPROVE. No blocking findings.

| Item | Status | Basis (reviewer) |
|---|---|---|
| N-6 | **CLOSED** in code and by stub tests. **Real-sbt proof is pending the v4 replay.** | `sc_in_root` (`common.sh:149-161`): subshell, `cd`, `pwd -P == SC_ROOT`, with `SC_ROOT` itself from `pwd -P` (`:36`). A symlinked, removed, unsearchable, relative, unset or empty root all fail closed. Grep finds exactly 3 sbt/shellcheck executions, all wrapped (`check.sh:163, 232`; `package.sh:115`). The constitution pin (`check.sh:129`) validates the same tree when the script is run inside it. Tests: CWD-01..07, CHK-12. |
| N-7 | **CLOSED** | TRE-26/27 (`tree_cases.sh:288-304`) have genuine preconditions. `tree_state.py:125-126` is now the only detector, and M13 is killed by design. |
| S-1 | **VERIFIED** | `common.sh:393, 403-404`; `tree_state.py:84-89, 271, 279-281`. "Unsupported formats must fail explicitly" (record 017) now holds literally on the `sc_git_dirty` path. Tests: FMT-01..06. |
| S-2 | **SAFE** | Rule 2 is skipped only on the literal `GITLINKS=0`. A gitlink in the index but not in HEAD, or the reverse, is caught by rule 1. Nested repos are caught by rules 1 and 3. The only blind spot, nested repos inside allowlisted `target/`, is already R-2. Tests: TRE-28/29, FMT-07/08. |
| S-3, S-4 | Accurate text | `check.sh:65-69`, `package.sh:57-61`, `common.sh:570-583` |

**Regressions: none.**
- The four human blob-hash points still hold.
- N-1..N-4 code is unchanged.
- N-5 is unchanged (end to end per record 021).
- **HD-1:** the operator scripts are byte-identical to v3. No test names them. The new git and python3 stubs are copied only into per-case `stub` directories, and `H_GIT` never sees them.
- **HD-2:** real runs still report shellcheck PENDING.
- **Smoke:** the smoke files are unchanged.
- **Validator purity:** holds.
- **Secrets:** none in evidence.

**Test quality:**
- Preconditions are genuine. The decoy is a separate committed work tree and is checked untouched with `--ignored`. The foreign `CLAUDE_PROJECT_DIR` is shown to fail first. FMT-04 runs a control before the stub.
- No false-green path was found.
- The case counts add up to 663.
- The mutation tooling is safe. The new symlink/realpath refusal is at `mutate.py:87-91`.

**Ownership:** only `scripts/**` and `tests/scripts/**` changed, plus orchestrator records.

## Non-blocking suggestions (left open, not applied, so the reviewed bytes stay fixed)

- **S-A (infra-engineer):** the `# cwd:` log line prints `SC_ROOT` before `sc_in_root` runs. Printing `pwd -P` from inside the helper would make the line an observation.
- **S-B (test-engineer):** add probe cases for an empty or relative `SC_ROOT`.
- **S-C (infra-engineer, pre-existing, fails closed):** an exported `CDPATH` combined with a relative script path breaks `sc_init` at `common.sh:31`. Fix with `CDPATH=` or `cd -P --`.
- **S-6 (from CR3):** remove by path with no inode check. This is a note only.

## Remaining gate

The v4 replay result (real `sbt check` from a decoy cwd, with `SCHOLARCHAIN_EVIDENCE_ROOT` exported). If it does not show sbt running at the copy root, N-6 is reopened. After that comes human acceptance, which is not given here.
