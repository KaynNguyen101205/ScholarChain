# Phase 2 constitutional patch evidence

This directory records one constitutional patch that prepares Phase 2. It is
not Phase 2 completion. No sbt build exists, and no Phase 2 gate has run.

## Scope of this record

| Item | Status |
|---|---|
| Constitutional patch v2 | Ratified by the human, applied by the human |
| Session restart after the patch | Pending at the time of this record |
| Commit of the patch | None. No commit or push occurred. No commit hash is recorded |
| Phase 2 build, `sbt Test/compile`, `sbt check`, `markTestRun` | NOT RUN |
| Phase 2 human gate | Not started |
| EMR 7.14.0 and Java 17 targets | Not verified. No cloud execution is approved |
| Candidate dependency versions | Not tested and not ratified |

## Approved artifact

| Field | Value |
|---|---|
| Archived copy | `constitutional-patch-v2.patch` |
| SHA-256 | `a04e15127fc2f32b3905b93fef7e0fa036b5829e314cc80fa7f17bbd84f65d7a` |
| Base commit | `29475fa6a656ab3bbe1f7291f1c11872bc136cd6` |
| Author | `factory-engineer`, assembled mechanically by the orchestrator |

The patch was built from the diff the human received, SHA-256
`437373ad21940b90fb5c79488eda967285c69d47cd77e9df20f5f67ec3379a27`, plus three
one-line ledger lifecycle replacements. That diff differed from the temporary
first file, SHA-256
`9e6fa049100efaab7fea2e56e89d35fc0f65c857954bd231cee317b9879cfcfd`, only in 18
blank context lines, which were empty there and one space in the received diff.

## Sequence

1. `factory-engineer` proposed the patch: `constitutional-proposal-report-01.md`
   and `constitutional-proposal-report-02.md`.
2. `code-reviewer` returned APPROVE from source review, with one LOW finding:
   `constitutional-review-report.md`.
3. The human ratified the exact artifact:
   `constitutional-ratification-work-order.txt`.
4. Preconditions passed: hash, HEAD at base, clean tree, no other agent running,
   and `git apply --check` exit 0.
5. `factory-engineer` attempted `git apply` once. The Claude Code auto mode
   classifier denied it with reason `[Self-Modification]`, so the command did
   not run: `constitutional-apply-attempt-report.md`. The orchestrator confirmed
   the tree was unchanged. Nobody retried or used another route.
6. The human applied the patch from a separate WSL terminal and authorized that
   routing deviation: `constitutional-manual-application-authorization.txt`.
7. The orchestrator ran the checks in `constitutional-checks/`.

## Manual intervention

The work order routed application through `factory-engineer`. The human applied
the patch instead, after the denial. The orchestrator did not observe that
terminal, and no console log of it exists here. The evidence that the result
matches is the byte comparison below, not a record of the command.

## Check results

Fixture execution is SIMULATED. It replays stored cases against the guard and is
not live hook validation.

| Check | Label | Result | Output |
|---|---|---|---|
| Patch hash, HEAD equals base | Observed | Match | `01-state.txt` |
| Reverse `git apply --check -R` | Observed | Exit 0 | `01-state.txt` |
| 8 files equal base plus patch, byte for byte | Observed | 8 identical, 0 mismatches | `02-byte-compare.txt` |
| Mode changes | Observed | None. `git diff --summary` empty, `--raw` modes unchanged | `01-state.txt` |
| `bash -n` on `guard-dangerous.sh` | Observed | Exit 0 | `04-guard-syntax-mode.txt` |
| Executable bit and Git mode of the guard | Observed | `test -x` exit 0, mode 755, index `100755` | `04-guard-syntax-mode.txt` |
| `test-guard.sh` | SIMULATED | 653 fixture rows, runs pass=2406, fail=0, exit 0 | `05-test-guard.txt` |
| `validate-agent-files.sh` | Observed | 18 agents, 0 findings, exit 0 | `06-validate.txt` |
| Diff and whitespace | Observed | `git diff --check` exit 0; no new CR or trailing whitespace; final newlines kept; 13 new fixture rows at 3 or 7 tabs | `07-diff-whitespace.txt` |
| Focused ownership audit | Observed by grep | Consistent; see below | `08-ownership-audit.txt` |
| `.claude/.last-test-run` | Observed | Absent, not created | `01-state.txt` |

Fixture rows were 640 at base and are 653 now, which is the 13 added rows.

### Count difference, explained

The ratified counts are 57 insertions and 18 deletions, and `git apply --numstat`
on the patch reports exactly that. `git diff` with its default algorithm reports
58 insertions and 19 deletions, because in `CLAUDE.md` it pairs one blank line as
a removal and an addition. `git diff --diff-algorithm=histogram` reports 57 and
18. The content is the same: see `02-byte-compare.txt` and
`03-count-difference.txt`. No content differs from the approved patch.

### Other notes on the outputs

- `01-state.txt` shows exit 141 for the forward `git apply --check`. That is
  SIGPIPE from `head` in the pipeline. The unpiped command in
  `03-count-difference.txt` exits 1, as expected for a patch already applied.
- The first attempt to run the fixtures was blocked by the guard, reason "a
  shell write to a controlled file". The command used `tee` on a scratch file,
  and the text matched because a `.claude/` path followed in the same simple
  command. It wrote nothing to a controlled file and did not run. This is the
  documented false positive of text matching. It was rerun without `tee`, and
  the guard was not changed.

## Ownership audit

- Ledger: `project/versions.properties` appears consistently, and no stale text
  remains. `build-engineer` owns structure and first values of new keys.
  `dependency-updater` updates existing keys. Mirrors stay with `build-engineer`.
- Core variants: `modules/core` is one logical module. `domain-engineer` owns
  its source and tests. `sparkAnalytics` is the only dependent of `core212`.
- `contractTests`: sources under `tests/contracts/**` belong to `test-engineer`.
  `build-engineer` owns the project definition.
- `docker/**`: firm for `build-engineer` as packaging inputs. The lead sentence
  at `docs/agents.md:34` still calls the refinements proposed.
- `.variants/**`: generated only. The guard blocks subagents and prints "nobody
  yet". It does not fence the main session or Bash writes.
- Future paths: `project/`, `modules/`, `tests/`, `build.sbt`, `.variants/`,
  `docker/`, and `.gitignore` do not exist yet. Those references resolve only
  after the Phase 2 build, so the orphan audit passes only with that exception.

## Deferred and open

- **F1, accepted and deferred, not fixed:** frontmatter `description` in
  `.claude/agents/build-engineer.md` still says "Do not use for version-only
  bumps", while the role body allows mirror updates. Severity LOW. The human
  accepted it and directed that the patch not change for it. Owner:
  `factory-engineer`, through a later diff.
- The Teams screenshot behind the Scala exception is not archived in this
  repository. `CLAUDE.md` quotes it with no archive path. It shows no year.
- The `build-engineer` matrix row at `docs/agents.md:14` still says
  "version-only maintenance". The exception lives in the path refinement and the
  role file.
- First ledger values set by `build-engineer` do not pass the vulnerability
  review in the `dependency-updater` gate. No rule covers this.
- Agent application of controlled files through `git apply` was denied by the
  classifier. Later constitutional changes may meet the same denial.
- Limits on ledger enforcement are recorded in `docs/agents.md`, row "Ledger
  writes".

## Integrity

`SHA256SUMS` lists every file here except itself.
