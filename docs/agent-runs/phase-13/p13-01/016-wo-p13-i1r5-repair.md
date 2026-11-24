# Record 016 — WO-P13-I1R5 repair (infra-engineer: CR2 N-1, N-3, N-4 and N-5), orchestrator checks

- Date: 2026-11-14. Authors: `infra-engineer` (§1, condensed) and the orchestrator (§2).

## 1. Report (as returned)

```text
STATUS: COMPLETE
OWNER: infra-engineer
FILES CREATED: scripts/lib/tree_state.py
FILES MODIFIED: scripts/lib/common.sh, scripts/lib/new_file.py, scripts/check.sh, scripts/package.sh, scripts/deploy.sh (usage text)
TEST RESULTS: TOTAL pass=575 fail=0; COUNTS 575/575 (an intermediate --from design gave 574/1 on ARC-56 and was reverted)
NEXT GATE: test-engineer cases (WO-P13-T1R3) → P13-CR3 → replay with SCHOLARCHAIN_EVIDENCE_ROOT exported
```

### N-1: dirty rule inverted

Location: `common.sh:256-386`.

- **Rule.** Any untracked file counts as dirty, ignored or not, unless it lies inside the allowlist. No exclude source is consulted (`common.sh:368`).
- **Allowlist.**
  - Build outputs: `target/**`; `modules/{core,hadoop,entity-resolution,spark,storage,rag,services}/target/**`; `.variants/core212/target/**` and `.variants/*/target/**`; `tests/contracts/target/**`; `project/target/**`; `project/project/target/**`.
  - Tool directories: `.bsp/**`; `infra/terraform/**/.terraform/**`.
  - `.claude/.last-test-run`, accepted only as a regular non-symlink file (`common.sh:373`).
- **Removed.** The committed-`.gitignore` logic and `SC_GIT_CONSUMED`.
- **Not allowlisted, by design.** IDE directories and `__pycache__`.
- **Residual risk (documented).** Allowlisted caches can be poisoned without making the tree dirty (`common.sh:283-291`).
- **Usage text fixed:** `deploy.sh:21-25`, `package.sh:14-19`.

### N-3: content comparison independent of filters and stat settings

- New read-only primitive `scripts/lib/tree_state.py`, called at `common.sh:353`.
- It compares the index against HEAD: mode, blob, path, missing or extra entries, unmerged stages, and any tag other than H. That covers staged changes, assume-unchanged and skip-worktree.
- It walks the work tree with O_DIRECTORY|O_NOFOLLOW and checks file type, exec bit, and the raw-byte blob ID, read through one descriptor whose device and inode match.
- **Deviation from the order.** The blob ID is computed in Python rather than by `git hash-object --no-filters --stdin-paths`. The agent's reasons: hash-object follows symlinks, stdin is line-based, and running it separately would reopen each file. Equivalence evidence from the agent: over all 9,211 HEAD entries, hash-object reproduces the HEAD IDs, and tree_state reports clean on the same tree. **Human decision requested** on accepting this deviation.
- `git status` keeps `-c core.checkStat=default -c core.trustctime=true` and is still decisive only for submodule state.
- The comment at `common.sh:329-339` states what still depends on configuration.
- The check fails closed when `core.fileMode=false` or `core.symlinks=false`.

### N-4: cleanup when a signal stops the copy helper

- `new_file.py` has SIGTERM, SIGINT and SIGHUP handlers that unlink the destination only if its device and inode still match the file it created, then exit with 128+N.
- Signals are blocked around the create-and-identify step. SIGKILL is documented as the one remaining case.
- `sc_copy_new` (`common.sh:526-556`) and `sc_retry_read_to` (`182-213`) remove only files that their own call created.

### Suggestions

- `ln -T` (`common.sh:205`).
- `-c safe.directory=$SC_ROOT` and `core.ignoreCase=false` in SC_GIT (`common.sh:62-69`).

### N-5: SCHOLARCHAIN_* variables reaching sbt

- `sc_sbt_env` (`common.sh:131-171`) builds an `env -u` prefix for every `SCHOLARCHAIN_*` name found by `env -0`, including invalid shell names, and fails closed if a re-read of the environment still shows one.
- It is used for every sbt call: `check.sh:208-211` and `package.sh:98-104`.
- The removed names are logged; their values are never logged. The help text is updated.
- Terraform, aws, docker and the scanners are not scrubbed. That decision is stated in the report.
- **Not confirmed with real sbt by the agent.** That confirmation comes from the v3 replay.

### Scratch demonstrations (agent; the checkout was only read)

| Case | Setup | Result |
|---|---|---|
| D1 | ignored `modules/core/src/main/resources/<name>` (a guard-safe stand-in name; the rule is name-independent) | dirty=true |
| D2 | `.variants/core212/x.sbt` | dirty=true |
| D3 | skip-worktree plus edit | dirty=true |
| D4 | clean filter hiding an edit | dirty=true |
| D5 | `checkStat=minimal` / `trustctime=false` same-size edit | dirty=true |
| D6 | staged change | dirty=true |
| D7 | exec bit changed | dirty=true |
| D8 | symlink with identical bytes | dirty=true |
| D9 | file under `src/universal` | dirty=true |
| D10 | symlink named `target` | dirty=true |
| C1 | simulated build | dirty=false |
| C2 | regular marker file (stand-in name) | dirty=false |
| C3, C4 | marker as directory, marker as symlink | dirty=true |
| N-4 | timeout and each handled signal | exit codes as specified; no file left |
| N-5 | stub sbt run with four `SCHOLARCHAIN_*` names set | zero such names seen on all three sbt calls |

### Hashes (before → after, verified on disk by the orchestrator, 6/6)

```text
scripts/lib/common.sh     9ae39198457790caf33fcf59175f876e24ce987fa5de85f1649fa5433027de23 → 42bbaa4491d7aaf3fac99ef5c5612bd626d504883ccd061fb2051720f96290ef
scripts/lib/new_file.py   b05fda71382adafb1ab46e00d76e4d6d4b13f1879f68ddd5f0a27e90b62091ef → c8c78f753448ede76d99b18009f786fc80e3a9d458aad3cd31e5518db583fe38
scripts/lib/tree_state.py (new) → cdf7540f168922c40629976f468678ccb1ccfb37eb90dd7af6a89a95c04258ce
scripts/check.sh          f6c9dbf9fd6167cc0742701513c679ba33ac19f5b0bd4b1a8a098393e2f31674 → 722660fd133acd545c359bdcff0d9d059fc6d5fd23925339f290f8e10bf8f2b7
scripts/package.sh        8c37f1e058e2f9cf149a0ddf94dce693f946ee0f41086d29700c989bd185dc41 → 5105c0753df8403e776ebe8cf2c0fd4111b80486510c84ab0a29ba4f20899b3d
scripts/deploy.sh         0dbe820251285ee18eeb4626552d9abdddd398ca1703a33fcf533eaae50a9b27 → 620dd53e9ee12bdbcbd66f6fb1c24520979f80d77a3b6c03b68dff31967a6cf3
```

Only these 6 files differ from the post-I1R4 snapshot. `tests/scripts/**` is unchanged and there is no `__pycache__`.

## 2. Orchestrator runs (post-I1R5)

| Command | Exit | Observed | Transcript SHA-256 |
|---|---|---|---|
| `SCHOLARCHAIN_EVIDENCE_ROOT=<E> bash tests/scripts/run.sh --group safe` | **0** | `COUNTS expected=575 observed=575`, `TOTAL pass=575 fail=0` | `6f6471859382d0d991bb87a62010b97618e80f0034a75e6965accde0b52936ef` |
| P10 fixture smoke, run 7 (actual P10 units, `632801a…`) | **0** | All steps OK; no token in the run dir; 0 listeners afterwards. Run-dir manifest `bb317e833ac1e18cf44db34b643fb7bdb20411db993bbb15da69f65b4dd31a65` | `c09217be7aced9ce9fc71e00ad52a97f3de1bf6e50c8e56bda34ad0287c7db20` |

Next: WO-P13-T1R3 (`test-engineer`): cases for N-1 to N-5 and an update to `expected-cases.txt`.
