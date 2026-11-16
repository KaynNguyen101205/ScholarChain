# Record 018 — WO-P13-T1R3 report (test-engineer) with blob-hash exception coverage, and candidate manifest v3

- Date: 2026-11-14. Report author: `test-engineer` (condensed by the orchestrator). Orchestrator checks are in §4.

## 1. Report contract (as returned)

```text
STATUS: COMPLETE
OWNER: test-engineer
FILES CREATED: tests/scripts/cases/{tree,blob,newfile,scrub}_cases.sh, tests/scripts/newfile_test.py,
  tests/scripts/lib/common_probe.sh, tests/scripts/lib/stubs/env, tests/scripts/mutation/{mutate.py,run-mutations.sh}
FILES MODIFIED: tests/scripts/run.sh, tests/scripts/expected-cases.txt (575 → 643), tests/scripts/lib/stubs/sbt (logs SCHOLARCHAIN_ names, never values)
COMMANDS RUN: SCHOLARCHAIN_EVIDENCE_ROOT=<scratch> bash tests/scripts/run.sh --group safe; subset runs; mutation runs ×2;
  bash -n; HD-1 grep. Not run: real sbt (order), shellcheck (absent), any operator entry point.
TEST RESULTS: COUNTS expected=643 observed=643; TOTAL pass=643 fail=0 (310 s). No failures left; no production defect found.
NEXT GATE: P13-CR3, v3 manifest, replay with SCHOLARCHAIN_EVIDENCE_ROOT exported
```

## 2. Verification of the infra-engineer claims (from source and tests)

- **N-1 verified.**
  - `SC_GIT_GENERATED` (`common.sh:290-306`) matches the `build.sbt` project bases exactly.
  - `ls-files --others` is run with no exclude option.
  - The marker is skipped only when it is `-f` and not `-L`.
- **N-3 verified.**
  - The index is compared with HEAD: mode, ID, extra or missing paths, stages, and tags.
  - The working tree is compared with HEAD by raw-byte blob ID, read through `O_NOFOLLOW` with device/inode re-checks.
  - Type and exec-bit differences are reported.
  - `core.ignoreCase=false` and `safe.directory` are pinned.
- **N-4 verified.** Cleanup is based on device/inode identity. The shell side removes only the files it created.
- **N-5 verified with a stub sbt.**
  - Names are read from `env -0` and the result is re-read after scrubbing; the script fails closed on a survivor or an empty read.
  - Both sbt call sites are wrapped (`check.sh:211`, `package.sh:104`).
  - This is stub evidence only. End-to-end verification with real sbt is the v3 replay.

## 3. Cases

### Totals by group

| Group | Pass | Fail |
|---|---|---|
| META | 5 | 0 |
| CHK | 11 | 0 |
| PKG | 11 | 0 |
| PLN | 28 | 0 |
| EXP | 18 | 0 |
| ARC/CPY | 69 | 0 |
| SMK | 53 | 0 |
| V | 380 | 0 |
| TRE | 25 | 0 |
| BLB | 12 | 0 |
| NF | 25 | 0 |
| ENV | 6 | 0 |

### TRE: dirty-tree rule

- **dirty=true.**
  - TRE-04/05: an ignored resource. The stand-in is `derby.log`, because the guard fences the name `credentials.json`; the rule is name-independent.
  - TRE-06: `.variants/core212/x.sbt`.
  - TRE-07: `src/universal`.
  - TRE-08: `__pycache__`.
  - TRE-09: `*.tfvars`.
  - TRE-10: `project/project/x.sbt`.
  - TRE-11: `info/exclude *`.
  - TRE-12: a nested `.gitignore *`.
  - TRE-13/14: a symlink or regular file placed at a target path.
  - TRE-15: `core.ignoreCase=true`.
  - TRE-16: skip-worktree.
  - TRE-17: assume-unchanged.
  - TRE-18: a staged change.
  - TRE-19: a clean filter.
  - TRE-20: `checkStat=minimal` with `trustctime=false`.
  - TRE-21: an exec bit.
  - TRE-22: a file replaced by a symlink.
  - TRE-23: a symlinked parent.
  - TRE-24: `package.sh` end to end, which records `dirty=true`.
- **Controls, dirty=false:** TRE-01, 02 (a simulated build), 03 (a restored tree), 25 (`package.sh`).
- Every case where Git could hide the change first asserts, as a precondition, that `git status` does hide it.

### NF: new_file.py and copy helpers

- NF-P01..15 call `new_file.py` directly: existing destination, link, FIFO, directory, write failure under RLIMIT_FSIZE, signals (143/130/129 with no file left), a foreign replacement that must not be removed, and timeout 124.
- NF-S01..10 cover the common.sh side: `sc__new_file` timeout, `sc_copy_new` never removing what it did not create, and `sc_retry_read_to`.

### ENV: environment scrub for sbt

- ENV-01: detector self-test.
- ENV-02: `check.sh --subset sbt` with four `SCHOLARCHAIN_*` names set, including the invalid name `SCHOLARCHAIN_A-B`. sbt sees 0 of them, evidence still goes under the root, and only names are logged.
- ENV-03: `package.sh`. All 4 sbt calls see 0 names.
- ENV-04..06: fail-closed behaviour through a stub `env`. The script exits 1 and sbt is never called.

### Blob-hash exception coverage (record 017)

1. **Preimage.**
   - BLB-01 covers empty, NUL/binary, trailing newline, no trailing newline, non-UTF-8, CRLF, and 3 MiB contents. Each matches `git hash-object --no-filters`, `tree_state` reports clean, and `dirty=false`.
   - BLB-02: a one-byte change in each makes the tree dirty.
2. **Object format.**
   - BLB-03: a `--object-format=sha256` repository (supported by git 2.43) gives 64-hex IDs that match, stays clean, and an edit makes it dirty.
   - BLB-04: 50-hex, mixed 40/64, upper-case, mode 100664, and 39-hex index entries each give exit 2, never clean.
   - BLB-05: truncated or padded IDs give dirty.
   - test-engineer's verdict: inferring the algorithm from ID length at `tree_state.py:181` is adequate, because it can only produce dirty, never a false clean. compatObjectFormat repositories were not tested. P13-CR3 rules on this.
3. **Symlinks.**
   - BLB-06: the link text is hashed and the link is not followed, including a dangling link and a changed referent.
   - BLB-07: changed link text is reported.
   - BLB-08: a regular file holding the link text is a type difference.
   - BLB-12: still detected under `core.symlinks=false`.
4. **Mode and type separate from content.** TRE-21, TRE-22, BLB-09 (blob match but type differs), BLB-10 (exec bit removed or added), BLB-11 (`core.fileMode=false`).
5. **Filters, stat cache, flags.** TRE-19, TRE-20, TRE-17, TRE-16, BLB-11, BLB-12.

### Mutations

All 11 mutations were killed:

| Mutation | What it breaks |
|---|---|
| M1 | rule inversion |
| M1b | allowlist |
| M2 | tree_state |
| M3 | signal handling |
| M4, M4b, M4c | scrub, and scrub verification |
| M5 | blob preimage |
| M6 | link following |
| M7 | mode check |
| M8 | link type |

The control M0 passed 68/68.

### Residual risks (stated)

- Rule 2 `git status` can still run repo-local clean-filter commands, but only after `tree_state` has reported clean.
- Allowlisted caches can be poisoned.
- The window between `close()` and the signal block is not exercised.
- SIGKILL can leave a partial file.
- `JAVA_OPTS`/`SBT_OPTS` system properties are not scrubbed.
- shellcheck is absent.

### Not covered

- The real marker name as a directory or symlink (the guard fences the name).
- `credentials.json` itself; only the stand-in was used.
- `safe.directory` (needs a second uid).
- Submodules.
- compatObjectFormat.
- Full-mode `check.sh` with `SCHOLARCHAIN_*` set.

### Human cleanup listed by the agent

`/tmp/sc-p13-tests.{DFcWlHkF,80hD8zNj}`, `/tmp/sc-p13-mutation.{HW7L2P5N,wIPjMAew}`, and the mutation work directories it lists. The scratch directories `proto.Kaz0` and `s256.*`.

## 4. Orchestrator checks

- 12 test-file hashes were checked on disk (`sha256sum -c`): all OK.
  - Created: `tree_cases.sh 847c3eba…a80`, `blob_cases.sh de3f59f2…51f`, `newfile_cases.sh f1ca6d97…4ac`, `scrub_cases.sh c770c7e7…57c`, `newfile_test.py 0dfe58a8…21a`, `lib/common_probe.sh 6b2ab42c…b77`, `lib/stubs/env d5b73d0f…426`, `mutation/mutate.py 232b24ef…5b5`, `mutation/run-mutations.sh a121a734…c72`.
  - Modified: `run.sh 372ad818…27c`, `expected-cases.txt 4957907a…9c6`, `lib/stubs/sbt 59566476…cc1`.
  - The full values are in candidate manifest v3.
- `scripts/**` is unchanged since I1R5 (identical to the snapshot). No `__pycache__`. No tracked file is modified.
- `SCHOLARCHAIN_EVIDENCE_ROOT=<E> bash tests/scripts/run.sh --group safe` → **`COUNTS expected=643 observed=643`, `TOTAL pass=643 fail=0`**, exit 0. Transcript SHA-256 `ee877771a5de08f09ff6eca310cabce87411d7dcfbd7268d4c75d27d2e42bdf9`.

## 5. Candidate manifest v3

- `docs/agent-runs/phase-13/p13-01/candidate-manifest-v3.sha256`, SHA-256 `fd6c8f7686f75d2a1ee0ba6b03c48c92b1038ba7653985994f92e43ca3e5c849`.
- 55 files: 25 under `scripts/**` (infra-engineer) and 30 under `tests/scripts/**` (test-engineer).
- Dispatched:
  - the v3 disposable-copy replay, with `SCHOLARCHAIN_EVIDENCE_ROOT` exported and real `sbt check` (the end-to-end N-5 test);
  - P13-CR3, with the four verification points from record 017 given verbatim.
