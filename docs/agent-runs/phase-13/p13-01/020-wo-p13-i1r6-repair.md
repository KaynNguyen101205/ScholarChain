# Record 020 — WO-P13-I1R6 repair (infra-engineer: CR3 N-6 and S-1..S-4), orchestrator checks

- Date: 2026-11-14. Authors: `infra-engineer` (§1, condensed) and the orchestrator (§2).

## 1. Report

```text
STATUS: COMPLETE
OWNER: infra-engineer
FILES MODIFIED: scripts/check.sh, scripts/package.sh, scripts/lib/common.sh, scripts/lib/tree_state.py
TEST RESULTS: COUNTS expected=643 observed=643; TOTAL pass=643 fail=0
NOT RUN: operator scripts, terraform, real sbt, cloud, installs
NEXT GATE: test-engineer (re-anchor M2; N-6, N-7, S-1, S-2 cases) → P13-CR4 → human acceptance
```

### N-6: sbt ran in the caller's working directory

- **Fix.** New helper `sc_in_root` (`common.sh:132-160`). It runs a command in a subshell after `cd -- "$SC_ROOT"`, verifies `pwd -P`, and exits 1 on a mismatch.
- **Applied to:**
  - sbt in `check.sh:232`;
  - sbt in `package.sh:115` (all four sbt calls);
  - shellcheck in `check.sh:153-165`, a same-class finding: its relative `source=` directives resolve against the working directory.
- **Logging and help.** Each sbt log records `# cwd:`. The `--help` text states the rule.
- **Why not `cd` in `sc_init`.** That would change what every caller-relative path means (approval, smoke data, auth files).
- **Audit of other tools.** git (via `SC_GIT -C`), terraform (`-chdir`), the Python validators, aws, curl, docker, gitleaks and the hook scripts do not depend on the working directory.
- **Second same-class fix.** The constitution gate now passes `CLAUDE_PROJECT_DIR=$SC_ROOT` (`check.sh:127-129`). Before this, `validate-agent-files.sh` validated whatever `CLAUDE_PROJECT_DIR` the caller had inherited.
- **Scratch demonstration.** Run from a decoy checkout with a stub sbt, both `check.sh --subset sbt` and `package.sh` recorded `pwd=/home/namkhanh/ScholarChain-phase13`.

### S-1: explicit object format

- `sc_git_dirty` passes `--object-format` from `git rev-parse --show-object-format` (`common.sh:393, 403-404`).
- `tree_state.py`:
  - `FORMATS={sha1:40, sha256:64}` (`:63`).
  - Any other format exits 2 (`:279`).
  - An ID whose length disagrees with the format exits 2 (`:84-89`).
  - The option is optional; without it the format is inferred as before, so BLB-01..05 stay valid.
- This makes the human point "unsupported formats must fail explicitly" (record 017) hold literally on the `sc_git_dirty` path.

### S-2: rule 2 can run repo-local filter commands

- `tree_state` prints `GITLINKS=<n>`. `sc_git_dirty` skips rule 2 (`git status`) only when that value is exactly 0 (`common.sh:411, 414-415`).
- Scratch result: with no gitlink, a repo-local clean filter did not run, and the result was dirty=false. With a submodule checkout that differs from the recorded commit, the result was dirty=true.
- When gitlinks exist, filter execution is documented (`common.sh:358-369`).

### S-3: sbt launcher pass-through

- The `--help` of `check.sh` (`:65-69`) and `package.sh` (`:57-61`) states that `JAVA_OPTS`, `SBT_OPTS`, `JAVA_TOOL_OPTIONS` and the `.jvmopts`/`.sbtopts` files are passed through.

### S-4: exit 124 contract text

- `common.sh:563-583, 220-234, 595-600`: exit 124 can coincide with a complete destination file. Only exit 137 (SIGKILL) can leave a partial file. The agent observed this with GNU coreutils 9.4.

### Changes in case meaning (no test edited)

- Mutation M2's anchor no longer matches, so test-engineer must re-anchor it.
- BLB-01..05 still exercise the inference path.
- Cases without gitlinks no longer run `git status`.
- Stub-sbt cases now run sbt with the clone root as working directory.
- Constitution cases validate the clone.

### Effect on smoke-test.sh

`smoke-test.sh` sources `common.sh`, but the functions it calls changed only in comments. `smoke_checks.py`, `_sclib.py` and `new_file.py` are byte-identical.

### Hashes (before → after; orchestrator verified 4/4 on disk)

```text
scripts/check.sh          722660fd133acd545c359bdcff0d9d059fc6d5fd23925339f290f8e10bf8f2b7 → b7fb6d34054224fbe4f60e0444913b9cfe4a0205eba827d7b030bb8e2ef182a7
scripts/package.sh        5105c0753df8403e776ebe8cf2c0fd4111b80486510c84ab0a29ba4f20899b3d → 519257734a0da4a4db3c6c031552396e52143377e09412d1b5454d8aff486525
scripts/lib/common.sh     42bbaa4491d7aaf3fac99ef5c5612bd626d504883ccd061fb2051720f96290ef → 5c9d371024a696e7eca347c1aac667ab9d5b2a46fdcb78f998ba61b607138081
scripts/lib/tree_state.py cdf7540f168922c40629976f468678ccb1ccfb37eb90dd7af6a89a95c04258ce → fbe89ef6723d27c5a8c208fcb08906860947ccbf2bf10915df99c68479e020fb
```

Only these 4 files differ from the post-I1R5 / v3 scripts. `tests/scripts/**` is identical to manifest v3.

## 2. Orchestrator run

| Command | Exit | Observed | Transcript SHA-256 |
|---|---|---|---|
| `SCHOLARCHAIN_EVIDENCE_ROOT=<E> bash tests/scripts/run.sh --group safe` | **0** | `COUNTS expected=643 observed=643`, `TOTAL pass=643 fail=0` | `b3b3b66d64a6aea73c6d6b3746b5e769095fcd65e0a8000696f5cac4ff952c30` |

The v3 replay was still in its full `check.sh` step at this point. Its earlier steps match record 015, except that the script suite was 643/643.

Next: WO-P13-T1R4 (test-engineer).
