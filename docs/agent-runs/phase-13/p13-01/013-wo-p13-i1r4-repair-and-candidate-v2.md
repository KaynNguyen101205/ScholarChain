# Record 013 — WO-P13-I1R4 repair (infra-engineer), round-4 runs, candidate manifest v2

- Date: 2026-11-14. Authors: `infra-engineer` (§1, condensed) and the orchestrator (§2, §3).

## 1. WO-P13-I1R4 report (as returned)

```text
STATUS: COMPLETE
OWNER: infra-engineer
FILES CREATED: scripts/lib/new_file.py
FILES MODIFIED: scripts/lib/common.sh, scripts/archive-evidence.sh
COMMANDS RUN: bash -n; py_compile (bytecode outside repo); run.sh --group safe (run 1: 574/1, ARC-56 broken by the
  first CPY-09 fix; run 2: 575/0); scratch-repo checks. No sbt/terraform/cloud; operator scripts not executed.
TEST RESULTS: TOTAL pass=575 fail=0; COUNTS expected=575 observed=575
NEXT GATE: code-reviewer, then human acceptance
```

### PLN-24/25/28 (git configuration hid untracked files)

- `sc_init` (`common.sh:44-61`) now also scrubs `GIT_CONFIG_GLOBAL`, `GIT_CONFIG_SYSTEM` and the `GIT_*_PATHSPECS` variables.
- A new `SC_GIT` invocation (`common.sh:59`) is used for every git read in `common.sh`. It runs with no system or global config, no system attributes, excludes file `/dev/null`, no attributes file, no fsmonitor and no untracked cache.
- `sc_git_dirty` was rewritten (`common.sh:215-271`). The tree counts as dirty if any of these holds:
  - a tracked change;
  - an assume-unchanged or skip-worktree flag;
  - an untracked file not ignored by the **committed root `.gitignore` read from HEAD**;
  - any untracked file, ignored or not, under `infra/terraform/**` (except `.terraform/`), `scripts/**` or `project/project/**` (except `target/`).
- Not honoured: user or system excludes, `.git/info/exclude`, nested `.gitignore` files.

### ARC-60 (whole-plan refusal reported as MALFORMED_JSON)

- `archive-evidence.sh:113-129`: a whole-plan refusal now prints its real `REASON=` and `plan FAIL plan-refused`. Only JSON reaches `report`.

### CPY-09 (open through a planted link to a non-regular file)

- `new_file.py` opens the file once with `O_CREAT|O_EXCL|O_NOFOLLOW` and writes through that descriptor. On failure it removes only the file it created.
- `sc_copy_new` (`common.sh:422-434`) is now `cat -- src | sc__new_file`.
- `sc_retry_read_to` (`common.sh:145-167`) creates each attempt file the same way.

### Residual risks (stated by the author)

- Repo-local `.git/config` can still affect tracked-file detection (filters, `core.fileMode`).
- Dirty results will be more frequent on developer machines. This fails closed.
- Other noclobber writes remain inside fresh mode-700 run directories.
- No test pins the skip-worktree rule or the ignored-consumed-path rule.

### Hashes (before → after, verified on disk by the orchestrator)

```text
scripts/lib/common.sh       af8ecd6e298545dc1375f7588c66208b9faf8c6aa2074bbd41c125119bd1c5ac → 9ae39198457790caf33fcf59175f876e24ce987fa5de85f1649fa5433027de23
scripts/archive-evidence.sh c3be5a690b448866d3f13e62bf2a72dece22d1bb0aa88f9b7c96cbbc43dfba03 → e2ff88330f660a1143123eacce4423e8e28efbb5ea46951824187284013fcda9
scripts/lib/new_file.py     (new) → b05fda71382adafb1ab46e00d76e4d6d4b13f1879f68ddd5f0a27e90b62091ef
```

The orchestrator also confirmed: `smoke-test.sh` is unchanged (`0f795794…2e00`); only these 3 files differ from the post-I1R3 snapshot; there is no `__pycache__`.

## 2. Orchestrator runs on the post-I1R4 tree

| Command | Exit | Observed | Transcript SHA-256 |
|---|---|---|---|
| `bash tests/scripts/run.sh --group safe` | **0** | `COUNTS expected=575 observed=575`, `TOTAL pass=575 fail=0` | `f05e7a9b9f4539dc5d2c92a49fa9f1599a25e2f6c9f505b7c89c3d5803d2f0b1` |
| P10 fixture smoke, run 6 (actual P10 units at `632801a…`) | **0** | All steps OK; evidence `ev1:db945b605d872cdb661e66347b42fb64` from the actual claim; replay byte-identical; P9 count 1→1; graph 2 pages / 3 items / 400 `INVALID_CURSOR`; 401 error model; PIDs exited 143; 0 listeners; no token found in the run dir. Run-dir manifest `fc5f3ec33787caf5f57b9120849d371d6bec1894d25364fbdd3d3e9ef8b3d64f` | `91a8881d42815e8863121a59a3339133430ffe0076cdbb3b9aa51518ba5da1bb` |

## 3. Candidate manifest v2

- `docs/agent-runs/phase-13/p13-01/candidate-manifest-v2.sha256`, SHA-256 `48a97b0d1581f1f8deba96a0899118d90754337ee8f3cfc412c58c7b2a657117`.
- It lists 45 files: 24 under `scripts/**` (infra-engineer) and 21 under `tests/scripts/**` (test-engineer). `scripts/.gitkeep` (tracked) is excluded.
- Dispatched next:
  - the disposable-copy replay of v2, with the full command sequence including `scripts/check.sh` with real `sbt check`;
  - code review P13-CR2 on these exact bytes.
