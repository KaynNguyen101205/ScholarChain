# Record 022 — WO-P13-T1R4 report (test-engineer) and candidate manifest v4

- Date: 2026-11-14. Report author: `test-engineer` (condensed). Orchestrator checks are in §3.

## 1. Report (as returned)

```text
STATUS: COMPLETE
OWNER: test-engineer
FILES CREATED: tests/scripts/cases/cwd_cases.sh, tests/scripts/cases/format_cases.sh,
  tests/scripts/lib/stubs/{shellcheck,git,python3}
FILES MODIFIED: tests/scripts/cases/check_cases.sh (CHK-12), tests/scripts/cases/tree_cases.sh (TRE-26..29),
  tests/scripts/expected-cases.txt (643 → 663), tests/scripts/lib/common_probe.sh, tests/scripts/lib/stubs/sbt,
  tests/scripts/mutation/{mutate.py,run-mutations.sh}, tests/scripts/run.sh
TEST RESULTS: COUNTS expected=663 observed=663; TOTAL pass=663 fail=0 (309 s). No failing case; no production defect found.
NOT RUN: real sbt, real shellcheck (absent; stub), operator entry points.
```

### Verification of the I1R6 claims

**N-6, `sc_in_root` (`common.sh:149-161`).** The command runs in a subshell after `cd` into the repository root, a `pwd -P` check confirms the location, and the helper exits 1 on any mismatch.
- **CWD-04..07, helper behavior:** a control; the root moved away; the root at mode 000; the root as a symlink. In every failure case the result is rc 1 and the wrapped command never runs.
- **CWD-01..03, callers:** `check.sh --subset sbt` run from a decoy git checkout, `package.sh` (4 sbt calls), and a run from a subdirectory. Each records the clone root as sbt's working directory and leaves the decoy untouched. All sbt logs carry a `# cwd:` line.
- **CHK-12, full mode:** run from the decoy with a foreign `CLAUDE_PROJECT_DIR` that is empty, where running the validator directly exits 1. The constitution gate passes because the variable is pinned; shellcheck (stub) and sbt both run at the clone root; the result is `INCOMPLETE` with `FAILED=none`.

**S-1:**
- FMT-01: a sha256 repo passes `--object-format sha256`.
- FMT-02: a format that disagrees with the ID length exits 2, in both directions and also when only the index disagrees.
- FMT-03: the format strings `sha512`, `SHA1`, `sha-1`, `sha1 ` (trailing space), `sha256x`, `md5`, empty and `-sha1` each exit 2.
- FMT-04..06: a PATH stub for git reports `sha512`, the wrong format, empty output, or rc 128. In each case `sc_git_dirty` exits 1 and returns no verdict.

**S-2:**
- TRE-28: with no gitlink, a repo-local clean filter is not run, and the result is dirty=false. A plain `git status` does run it, which shows the filter is live.
- TRE-29: when the `GITLINKS` line is missing, rule 2 runs. This is the fail-safe path.
- FMT-07: a submodule at a different commit is dirty; tree_state alone reports clean with `GITLINKS=1`.
- FMT-08: a submodule at the recorded commit is clean, and the filter still runs (residual R-1, documented).

**N-7:** TRE-26 (assume-unchanged bit only) and TRE-27 (skip-worktree bit only) are each dirty=true. The precondition is genuine: the tag is set, the bytes equal HEAD, and `git status` is empty.

### Mutations

- Every mutation was killed. Controls: M0 passed 87/87 on the default groups and 12/12 on the check group.
- Killed set: M1, M1b, M2 (re-anchored), M3, M4, M4b, M4c, M5..M8, M9, M9b, M9c, M9d, M9e, M10, M10b, M11, M12, M13.
- M12 (always run rule 2) is not neutral. TRE-28 kills it because it re-exposes R-1.
- M9d and M9e require `MUTATIONS="M0-none M9d-constitution-unpinned M9e-shellcheck-cwd" MUT_GROUPS=check`.
- `mutate.py` now refuses symlinked targets (CR3 S-5).

### Not covered

- `sc_in_root` failing inside a live script; covered at function level only.
- Real sbt reading `.jvmopts`, `.sbtopts` and the marker from the caller's working directory; to be proved by the v4 replay.
- Real shellcheck source resolution.
- A populated foreign `CLAUDE_PROJECT_DIR`, because the guard fences those names.
- Real future Git object formats and compatObjectFormat.
- Uninitialized or nested submodules.
- Carried over from earlier rounds: the real marker name, credential-named files, `safe.directory`, operator entry points.

### Human cleanup requested

- `/tmp/sc-p13-tests.9jPFmthZ`, a passing run kept by mistake.
- The killed-mutation work dirs listed in the report.
- `/tmp/sc-p13-mutation.{PIdsc5Ci,fT6T5iLA}`.
- In the scratchpad: `mutdry.*`, `ev-sub1`, `ev-sub2`, `ev-safe.DKNk`, `foreign-empty`.
- The agent truncated several generic scratchpad file names. The orchestrator's evidence under `scratchpad/evidence/` was not affected: its transcript count is unchanged.

## 2. Hashes (verified on disk by the orchestrator, 13/13)

```text
e101d49298e8a4fe8e86ee1151e82759159c11ef58ff11b83f377eed74de27bc  tests/scripts/cases/cwd_cases.sh (new)
632e1423a13837c7e4610307a1d8bf260890a742bfa2af7f3d6601dc62316be8  tests/scripts/cases/format_cases.sh (new)
920df37513d45757e74c3b993985e59e34fa2a2c486d27be579488e6a893a573  tests/scripts/lib/stubs/shellcheck (new)
1209a8ca66dbcae0379231f0995569399df34d63b9799bf397eae73933590318  tests/scripts/lib/stubs/git (new)
4f69821ecbc957103d1b489f4c4ca0d94b84e81ec0ebdf69472d74a01783bdf6  tests/scripts/lib/stubs/python3 (new)
cfa0a6d17e44d2334e474f31818b4a1012a845da1dca8e8b79b03f3bfc2af641  tests/scripts/cases/check_cases.sh (was ef130d98…bc81)
48b406bf71dab044e3a9f8daf7b1af345edbb793def7fd50c7275aaa315a1ad3  tests/scripts/cases/tree_cases.sh (was 847c3eba…6a80)
f4eb7ea3d2213b22a122d411ecb84ceb74ca5041a65bd190b9365b35ffbc5a38  tests/scripts/expected-cases.txt (was 4957907a…89c6)
bea7a6fb583204f8deb930cb5c2eac42f4b3216871d828770d81f5b517607db6  tests/scripts/lib/common_probe.sh (was 6b2ab42c…4b77)
963d4258ab0c042d1b1c53fef72508be93a9442fa1404aa83c97479cc2111c1d  tests/scripts/lib/stubs/sbt (was 59566476…6cc1)
6840011b1d95450fa4cfa0d1b763342f5a4dd0cec50251f432d9e43cb9d5abc6  tests/scripts/mutation/mutate.py (was 232b24ef…05b5)
751fe15b10abdc9c24b4a803431b75cd597d68ff7cca88e5940d48385df47a3b  tests/scripts/mutation/run-mutations.sh (was a121a734…4c72)
5156985ebf91cdb5f14159bf4a72ace9ac978ee59defb0c871947f79d10d5347  tests/scripts/run.sh (was 372ad818…e27c)
```

## 3. Orchestrator checks and candidate v4

- **`scripts/**`:** unchanged since I1R6 (diff against the snapshot is identical). No `__pycache__`. No tracked file modified.
- **Suite run:** `SCHOLARCHAIN_EVIDENCE_ROOT=<E> bash tests/scripts/run.sh --group safe` gave **`COUNTS expected=663 observed=663`, `TOTAL pass=663 fail=0`**, exit 0. Transcript SHA-256 `274b34ab06237fa01a7032015c912f7bd05f65a92967fb7508f4937329062699`.
- **Candidate manifest v4:** `docs/agent-runs/phase-13/p13-01/candidate-manifest-v4.sha256`, SHA-256 `c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`. It lists 60 files: 25 under `scripts/**` and 35 under `tests/scripts/**`.

### v4 replay runner

`scratchpad/bin/p13-replay-v2.sh`, SHA-256 `e57918af56ae9fa467682d72fa6ae5ccdf43e2f854533bbcf80ac4221ecdc080`.
- Same steps as `p13-replay.sh`, except the full `check.sh` runs **with a decoy git directory as the caller's working directory**. That directory has an invalid `build.sbt` and a `.jvmopts`, so the step gives a real-sbt proof of N-6.
- An added step checks that the decoy is untouched.
- `SCHOLARCHAIN_EVIDENCE_ROOT` is still exported for every step.

### Dispatched

- The v4 replay.
- The P13-CR4 delta review.
