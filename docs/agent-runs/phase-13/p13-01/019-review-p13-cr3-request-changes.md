# Record 019 — Code review P13-CR3: REQUEST_CHANGES (N-1..N-5 closed; human blob-hash points pass; new N-6, N-7)

- Date: 2026-11-14. Reviewer: `code-reviewer`, read-only; it wrote nothing. Stored by the orchestrator in condensed form.
- Reviewed candidate: `candidate-manifest-v3.sha256` (`fd6c8f7686f75d2a1ee0ba6b03c48c92b1038ba7653985994f92e43ca3e5c849`), 55 files. After the review the orchestrator ran `sha256sum -c`: **all OK**. The reviewed bytes are the manifest bytes.
- The orchestrator confirmed N-6 by grep: no `cd` to `SC_ROOT` in `common.sh`, `check.sh` or `package.sh`, and `check.sh:211` invokes sbt in the caller's working directory.

## 1. Earlier findings

- **N-1 CLOSED.**
  - `common.sh:367-377` runs `ls-files --others` without any exclude source, and `core.excludesFile=/dev/null` is set at `:68`.
  - The allowlist (`:290-306`) matches the `build.sbt` project bases.
  - The marker exception applies to regular files only (`:373`).
  - `.variants/*/target/**` is broader than needed. It is harmless.
- **N-2 CLOSED.** The remaining gap in index-bit coverage is N-7.
- **N-3 CLOSED.** `tree_state.py` hashes raw bytes (`:126-133, 233-244`). Filters, checkStat, trustctime and index bits cannot change the result. TRE-19 and TRE-20 cover this.
- **N-4 CLOSED.**
  - `new_file.py:52-68, 96-109, 131` use identity-checked removal and signal blocking.
  - `common.sh:199-209, 549-553` remove only files the script itself created.
  - Covered by NF-P11..15 and NF-S01..10.
- **N-5 CLOSED IN CODE; END-TO-END NOT VERIFIED.**
  - `sc_sbt_env` (`common.sh:145-165`) builds an `env -0` name list, re-reads it, and fails closed.
  - Grep finds exactly two sbt executions, `check.sh:208,211` and `package.sh:101,104`, and both are wrapped.
  - End-to-end proof depends on the v3 replay: core and core212 must each run 1,737 tests with none CANCELED.

## 2. Human verification points (record 017)

1. **Preimage and algorithm: PASS.**
   - The header is `b"blob %d\0"` (`:128`). The size comes from `fstat` on the same descriptor, and a mismatch reports `changed-during-read` (`:234-240`).
   - ID lengths other than 40 and 64 exit 2 (`:77-80, 179-180`).
   - The reviewer finds the length-based inference at `:181` adequate: Git's only formats map one-to-one onto 40 and 64 hex digits, and an unsupported format makes `ls-tree` fail.
   - A hypothetical future format would fail closed rather than explicitly (suggestion S-1).
   - Tests: BLB-01..05.
2. **Symlink link text, not followed: PASS.**
   - `os.stat(follow_symlinks=False)`, `S_ISLNK`, and `os.readlink(dir_fd)` are used, and the target is never opened (`:201, 212, 215-216`).
   - Parent directories are opened with `O_NOFOLLOW` (`:52, 166`).
   - Tests: BLB-06, BLB-07, TRE-23, mutation M6.
3. **Type and mode checked separately from content: PASS.**
   - Type and exec checks (`:207-225`) run before hashing. The index mode is compared with HEAD (`:187`).
   - Tests: BLB-08..12, TRE-21.
4. **No trust in filters, stat caches or assume-unchanged: PASS.**
   - Every file is hashed. Any index tag other than H marks the tree dirty (`:116-117`).
   - Rule 2 only adds dirtiness. It can still execute repo-local filter commands (residual R-1).

## 3. New findings

| ID | Severity | Owner | Location | Defect and failure scenario |
|---|---|---|---|---|
| N-6 | MEDIUM (present since v1) | infra-engineer (fix); test-engineer (case) | `scripts/check.sh:211`, `scripts/package.sh:104`, `common.sh:33-79` | sbt runs in the caller's working directory, not `SC_ROOT`. Running `cd ~/ScholarChain && bash ~/ScholarChain-phase13/scripts/check.sh` runs the other checkout's `sbt check`, with its options files and its `markTestRun` marker. The result is a SUBSET_PASS or FULL_PASS recorded against ScholarChain-phase13, a false green on the definition of done. `package.sh` builds the other tree and then fails closed. The tests always run with the clone root as the working directory (`harness.sh:98`), so they never see this. |
| N-7 | LOW | test-engineer | `tree_state.py:116-119`; documented as dirty at `common.sh:314-315`, `package.sh:16-17`, `deploy.sh:22` | An assume-unchanged or skip-worktree bit on an unchanged file is not tested (TRE-16/17 also edit the file). A mutation that deletes the tag check survives the suite. |

## 4. Residual risks, as classified by the reviewer

- **R-1:** `git status` can run repo-local clean-filter commands. Acceptable, but not documented in code (S-2).
- **R-2:** poisonable caches. Acceptable and documented. Phase 14 should require a fresh checkout or a clean build before any approved package or plan.
- **R-3:** SIGKILL. Acceptable and documented.
- **R-4:** `JAVA_OPTS`/`SBT_OPTS`/`JAVA_TOOL_OPTIONS` are not scrubbed. Acceptable, because `ConfigLoaderSpec` checks only `SCHOLARCHAIN_*` environment variables (S-3).

## 5. Regressions: none

- HD-1 holds. The mutation runner runs only the tree, blob, newfile and scrub groups.
- HD-2 holds; `repo_gates.py` is unchanged.
- `smoke-test.sh` is unchanged.
- Validator bytes are unchanged since v2.
- No secret values appear in evidence.
- CR1 F-1 to F-5 remain closed.

Test quality:
- Preconditions are genuine.
- No false-green path was found.
- The stubs are realistic: `/proc/$$/environ` and the ENV-01 self-test.
- The mutation tooling is safe: a mktemp base outside the repo, a marker check, and exact-once patterns.

## 6. Suggestions

- **S-1:** pass `git rev-parse --show-object-format` to `tree_state` and exit 2 on any disagreement.
- **S-2:** skip rule 2 when HEAD has no 160000 entry, or document filter execution.
- **S-3:** document that sbt launcher variables and options files pass through.
- **S-4:** fix the overstated contract text about a timeout-124 race.
- **S-5:** `mutate.py` should refuse symlinks.
- **S-6:** `rm` by path after a helper success has no inode check (note only).

## 7. Routing

- **WO-P13-I1R6** to infra-engineer: N-6, plus S-1, S-2, S-3 and S-4.
- **Then test-engineer:** an N-6 decoy-cwd case, N-7, and coverage for any S-1 or S-2 behaviour changes.
- **Then:** manifest v4, a replay, and a delta re-review (P13-CR4).
- The v3 replay already running continues. Its result will be recorded as evidence for N-5 end to end, because N-6 does not affect it: the replay runs every step from the copy's root.
