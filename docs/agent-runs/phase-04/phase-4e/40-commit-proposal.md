# Phase 4E commit proposal (orchestrator)

**This is a proposal only, prepared under `38`.** Nothing is staged, committed or pushed, and nothing was cleaned up.

The exact path list is `40-commit-allowlist.txt`. SHA-256 values are in `40-commit-inventory.sha256`, which covers every allowlisted path except itself.

## 1. Totals

| Category | Paths |
|---|---|
| A. Accepted 4E implementation and tests: exactly `raw-4e-delta-paths.txt`. 26 tracked modifications, including the ratified `docs/agents.md` paragraph, and 86 new files | 112 |
| B. 4E planning package `docs/agent-runs/phase-04/next-slice-4e/` (`00`-`19`), including the human decision `19` | 20 |
| C. 4E evidence `docs/agent-runs/phase-04/phase-4e/` through `37`: orders, reports, rulings, unique gate copies (including the exposing `t1`), `raw/baseline`, `raw/after`, `raw/demo`, `raw/recompare`, `raw/replay`, tools, delta lists, the superseded draft and the archive receipt | 765 |
| D. New records at this gate: `38` (order), `39` (human gate) and the three `40` files | 5 |
| **Proposed commit scope** | **902** |

That is 26 modified tracked files and 876 new files, with 0 deletions.

**Reconciliation with `git status`.** Taken before any of these records was written, `git status` showed 898 changed or untracked paths: the 112 delta paths, the stale `.pyc`, and the 785 files of categories B and C. The scope is those 898 paths:
- minus the excluded stale `.pyc`;
- plus the five new records of category D: `38`, `39` and the three `40` files.

That gives 902. It is rechecked against `git status` after the allowlist is written.

Nothing else in `git status` lies outside the scope. There is no cache, no `.pyc`, no `target/` path and no ignored path in the scope.

**`docs/agents.md`.** It carries only the single D1 path-refinement paragraph that the human ratified in `next-slice-4e/19`. factory-engineer applied it before 4E implementation began. It is in scope because it is the constitutional basis of the 4E ownership. Exclude it only if the human wants it in a separate commit.

**Tracked modifications (26):**

| Area | Files | Change |
|---|---|---|
| Constitution | `docs/agents.md` | +1/−0, the ratified paragraph |
| Core config (main) | `ConfigComponents`, `ConfigFields`, `ConfigModel`, `ConfigProblem` | D4 field, bounds, `BlockingBounds`, Hadoop sections |
| Core IDs (main) | `Ids.scala`, `StableIds.scala` | additive only (+25, +101) |
| Core test resources | config `README.md`, 6 example configs, domain `README.md` | the new field (valid value); additive notes |
| Core config specs | `ConfigComponentSpec`, `ConfigDefaultsSpec`, `ConfigLoaderSpec`, `ConfigTestSupport` | closed-list edits (14 A-10, A-17) |
| Hadoop | `PublicationGate.scala`, `JOBS.md` | +11/−1 (one enum case, one branch, one `if` becoming `else if`); +236/−0 (one appended section) |
| Contract tests | `ConfigFixtures`, `ConfigComponentContractSpec`, `ConfigContractSpec`, `ConfigEnvironmentContractSpec` | paired D4 fixture and spec edits |
| Adversarial wiring | `HadoopTestWiringSpec.scala` | +11/−1, list entries only |

## 2. Excluded

| Excluded | Why |
|---|---|
| `tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc` | Stale bytecode, as the human directed. It is untracked and not ignored, and it is left in place: no deletion is authorized. A `.gitignore` rule is build-engineer's (LOW, `39` §4) |
| `modules/hadoop/target/**`, including every `4e/` gate and run tree, `h2-test-runs` and `adversarial-hadoop`; the other `target/` trees, `.variants/`, `.bsp/` and `.claude/.last-test-run` | Build output, run output and the marker. All already ignored by git |
| Hadoop `.crc` sidecars of the run trees | Never copied into `raw/` |
| The session scratchpad `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/` | Outside the repository: helper scripts, the orchestrator's diff copies, console logs and the archive builder |
| The review archive and its durable copy in `/home/namkhanh/scholarchain-review-archives/` | Outside the repository |

**Secret-pattern scan.** The scope matches only the known fake fixtures and specs: `AKIAIOSFODNN7EXAMPLE` and a bare private-key header, with counts unchanged from HEAD. The scan also matches the receipts that quote those patterns. See `37`.

## 3. Whitespace (read-only)

**Method.** A byte scan mirroring git's default checks (blank-at-eol, space-before-tab, blank-at-eof) over every new file in the scope, scanned whole. On the 26 tracked files, `git diff --check HEAD` ran over the changed lines and **exited 0**. This is not `git diff --cached --check`. There is no `.gitattributes`, and `core.whitespace` is unset.

| Scope | Files | Trailing-whitespace lines | Other findings |
|---|---|---|---|
| A. Implementation and tests (86 new files whole; 26 tracked by changed lines) | 112 | **0** | 0 |
| C. Captured gate outputs and dev logs under `phase-4e/gates/` | 24 | **1,024** | 0 |
| C. Orchestrator record `09-orchestrator-policy-acceptance.md`: the empty context lines of its verbatim `diff -u` block (lines 31, 35, 40, 49, 56, 58 and 63, each a single space) | 1 | **7** | 0 |
| B, C and D, all other files | — | 0 | 0, and the new records `38`-`40` are rechecked after writing |
| **Expected from `git diff --cached --check`** | | **1,031 lines in 25 files** | — |

**Other properties.** 0 lines end in CR. 0 space-before-tab. 0 blank-at-eof. 85 run-output and JSON files have no final newline; they were written that way, and this is not a `--check` finding.

**The 25 files**, all under `docs/agent-runs/phase-04/phase-4e/`:

| File | Lines |
|---|---|
| `gates/a1/a1-check.out.txt` | 141 |
| `gates/a2/a2-check.out.txt` | 141 |
| `gates/h1/h1-check.out.txt` | 141 |
| `gates/h2/h2-check.out.txt` | 141 |
| `gates/h1/h1-focused.out.txt` | 88 |
| `gates/h1/logs/dev05-candidate.txt` | 88 |
| `gates/h1/logs/dev06-candidate.txt` | 88 |
| `gates/t1-2/t1-2-check.out.txt` | 53 |
| `gates/t1/t1-check.out.txt` | 52 |
| `gates/h1/logs/dev01-compile.txt` | 16 |
| `gates/a1/logs/dev10-contracts.txt` | 10 |
| `gates/t1-2/logs/dev01-candidate.txt` | 10 |
| `gates/t1/logs/dev06-vectors.txt` | 9 |
| `gates/c1/logs/compile-1.txt` | 8 |
| `gates/c1/logs/compile-3.txt` | 8 |
| `09-orchestrator-policy-acceptance.md` | 7 |
| `gates/c1/c1-core.out.txt` | 6 |
| `gates/c1/logs/test-full-1.txt` | 6 |
| `gates/a1/logs/dev01-compile.txt` | 5 |
| `gates/c1/logs/test-1.txt` | 3 |
| `gates/c1/logs/test-2.txt` | 3 |
| `gates/h1/logs/dev04-candidate.txt` | 3 |
| `gates/t1/logs/dev04-vectors.txt` | 2 |
| `gates/t1/logs/dev03-vectors.txt` | 1 |
| `gates/t1/logs/dev05-vectors.txt` | 1 |

**This needs a human decision.** The approved 4D exception (`phase-4d/32`) kept captured gate logs byte-exact. Doing the same here would also keep `09`'s verbatim diff byte-exact. Staged as they are, `git diff --cached --check` will fail with these 1,031 findings, and that must be reported as a failure, not as passing. Nothing has been normalized.

## 4. Proposed commit message

```text
phase-04: add accepted 4E candidate-generation slice (J05, J06)

Add the entity-resolution policy documents blocking-key-v1 and
candidate-features-v1 under modules/entity-resolution/policy, and
implement them in shared core for both build variants: the
candidate-block, candidate-coverage, match-candidate,
candidate-block-link and candidate-overflow records, the internal
candidate-side codec, stable cbk1 and mc1 IDs, integer-valued
features with explicit statuses, and a Unicode 13.0 definition
checked fail-closed against an independent reference. Existing
schemas, goldens and ID vectors are unchanged.

Add the required matching.blockingMaxContextKeysPerMention field
with no default in any layer. Component.Hadoop reads the three
blocking bounds; Application, EntityResolution and Hadoop reject a
v1 file without the new field, other components still load it.

Add the seven-job candidate run J05i, J05s, J05-L0/L1/L2, J06a and
J06b in modules/hadoop: cross-source pairs only, level-by-level
oversize re-keying, explicit outcomes for every bound, withholding
of every candidate and link of a mention over the per-mention cap
(reported, not a resource bound and not a match decision), refusal
of identifier runs with rejected records, the candidate gate and a
one-branch PublicationGate refusal. The DBLP, J02 and J03/J04
pipelines are unchanged.

The human accepted the local, offline 4E slice and confirmed policy
choices PC-1 to PC-22. Candidates are candidate generation only, not
identity or match decisions. Phase 4, G1, G2 and G-4E-1 remain open.

Verification: the final integrated offline check passed
(contractTests 696, core 1451, core212 1451, hadoop 1175,
sparkAnalytics 5). DBLP, J02 and J03/J04 preservation runs showed
zero differences, and the real-sample demonstrations matched
independent expectations with zero differences. The real samples do
not exercise oversize re-keying or the cap; synthetic tests cover
them. Reducer determinism is checked as output multisets with the
run ID masked. No scale or linkage-quality claim is made.

Preserve captured evidence byte-for-byte. The scope keeps 1,031
trailing-whitespace lines in 24 captured gate logs and one verbatim
diff record; git diff --cached --check is expected to report them
and is not reported as passing. Implementation and test files have
none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

If the human decides the whitespace question, or authorizes staging and commit, the whitespace paragraph must record that decision before the message is used. The message names no external reviewer and has no external-review section.

## 5. Staging, when authorized

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4e/40-commit-allowlist.txt
```

After staging, verify:
- the staged set equals the allowlist: 902 paths, 26 modified, 876 added;
- the staged blobs match `40-commit-inventory.sha256`, and the inventory's own hash is reported separately;
- the stale `.pyc` is not staged;
- `git diff --cached --check` reports exactly the 1,031 findings, in exactly the 25 files above.
