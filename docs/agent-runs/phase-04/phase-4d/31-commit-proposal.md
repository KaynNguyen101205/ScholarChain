# Phase 4D commit proposal (orchestrator)

**This is a proposal only, prepared under `29`.** Nothing is staged, committed or pushed.

The exact path list is `31-commit-allowlist.txt`. SHA-256 values are in `31-commit-inventory.sha256`, which covers every allowlisted path except itself.

## 1. Totals

| Category | Paths |
|---|---|
| A. Accepted 4D implementation and tests: exactly `raw-4d-delta-paths.txt`. 6 tracked modifications and 50 new files | 56 |
| B. 4D evidence through `28`: order, design records, rulings, reports, unique gate directories (including the exposing gates `t1` and `a1`), `raw/baseline`, `raw/after`, `raw/demo`, `raw/replay` and tools. It is the archived set plus `28` | 552 |
| C. New records at this gate: `29` (order), `30` (human gate), and the three `31` files | 5 |
| **Proposed commit scope** | **613** |

That is 6 modified tracked files and 607 new files, with 0 deletions.

**Reconciliation with `git status`.** The scope equals the changed and untracked paths exactly, apart from the three `31` files, which did not yet exist when the status was taken. Nothing in `git status` lies outside the scope. There is no cache, no `.pyc` and no ignored path in the scope.

**Tracked modifications (6):**

| File | Change |
|---|---|
| `modules/core/src/main/scala/scholarchain/domain/Ids.scala` | +30/−0 |
| `modules/core/src/main/scala/scholarchain/domain/StableIds.scala` | +110/−0 |
| `modules/core/src/test/resources/domain/README.md` | +33/−0 |
| `modules/hadoop/JOBS.md` | +188/−0 |
| `modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala` | +311/−1, where the one line is the replaced guard line (`30` §3) |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | +9/−1, list entries only |

## 2. Excluded

| Excluded | Why |
|---|---|
| `s6.scala`, `gate-add.scala`, `status-before-fmt.txt` in the session scratchpad | Outside the repository. Left untouched, as the human directed (`29`) |
| `modules/hadoop/target/**`, including every `4d/` gate and run tree; also `.variants/`, `.bsp/`, `project/target/`, the other `target/` trees, and `.claude/.last-test-run` | Build output, run output and the marker. All already ignored by git |
| The Hadoop `.crc` sidecars of the run trees | Never copied into `raw/` |
| The review archive and its durable copy (`~/scholarchain-review-archives/`), the builders, and the helper scripts | Outside the repository |
| The six empty repository-root trees | Git cannot track them |

The secret-pattern scan of the scope matches only the known fake fixtures and receipts, as `28` records.

## 3. Whitespace (read-only)

**Method.** The same byte scan used in 4C: it mirrors git's default checks for blank-at-eol, space-before-tab and blank-at-eof. There is no `.gitattributes`, and `core.whitespace` is unset. On the 6 tracked files, `git diff --check HEAD` ran over the changed lines and **exited 0**. This is not `git diff --cached --check`.

| Scope | Files | Trailing-whitespace lines | Other findings |
|---|---|---|---|
| A. Implementation and tests | 56 (50 new files scanned whole, 6 tracked by changed lines) | **0** | 0 |
| B. Captured 4D gate logs | 11 | **160** | 0 |
| B and C, all other evidence and new records | — | 0 | 0, and the `31` files are rechecked after writing |
| **Expected from `git diff --cached --check`** | | **160 lines in 11 files** | — |

**Other properties.** 0 lines end in CR. 49 run-output JSON files have no final newline. They were written that way, and this is not a `--check` finding.

**The 11 files**, all under `phase-4d/gates/`:

| File | Lines |
|---|---|
| `j1-check/j1-check.out.txt` | 37 |
| `j2-check/j2-check.out.txt` | 37 |
| `c1-2/c1-check-2.out.txt` | 35 |
| `c1/c1-check.out.txt` | 35 |
| `j1-logs/dev-test-07-full.txt` | 5 |
| `c1/logs/dev-compile-01.txt` | 2 |
| `j1-focused/j1-focused.out.txt` | 2 |
| `j1-logs/dev-compile-01.txt` | 2 |
| `j1-logs/dev-test-06.txt` | 2 |
| `j2-focused/j2-focused.out.txt` | 2 |
| `c1/logs/dev-test-core-01.txt` | 1 |

**This needs a human decision.** Keeping these captured logs byte-exact would match the decisions for Phase 3, 4B1, 4B2 and 4C. Staged as they are, `git diff --cached --check` will fail with these 160 findings, and that must be reported as a failure. Nothing has been normalized.

## 4. Proposed commit message

```text
phase-04: add accepted 4D exact-identifier slice (C5, J03, J04)

Add exact-identifier-observation-v1, exact-identifier-group-v1 and
exact-identifier-conflict-v1 to core for both build variants, with
stable observation, group and conflict IDs, bounded member digests,
normalization fixed-point keys and the three confirmed structural
conflict kinds. Existing schemas, codecs and DomainContracts are
unchanged.

Add J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob in
modules/hadoop as one identifier run over committed DBLP and OpenAlex
upstreams: openDblpExtract and openIdentifier gates with strict
outcome rules, per-record policy checks, eligibility and namespace
separation, bounded grouping with oversize pointers, observation-ID
collision detection, fail-closed integrity failures and no pair
expansion. The DBLP and J02 pipelines are unchanged.

Add independent contract vectors and adversarial regressions, and
record the 4D design reviews, gates, real-sample demonstration, DBLP
and J02 preservation comparison, dispositions, external review and
human acceptance. Groups and conflicts are identifier agreement and
structural review signals, not identity or match decisions. Full
J03/J04, assignment step 2, Phase 4, G1 and G2 remain open; D1 and D4
are unresolved.

Preserve captured evidence byte-for-byte. The scope keeps 160
trailing-whitespace lines in 11 captured gate logs; git diff --cached
--check is expected to report them and is not reported as passing.
Implementation and test files have none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

If the human decides the whitespace question, or authorizes staging and commit, the whitespace paragraph must record that decision before the message is used.

## 5. Staging, when authorized

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4d/31-commit-allowlist.txt
```

After staging, verify:
- the staged set equals the allowlist: 613 paths, 6 modified, 607 added;
- the staged blobs match the inventory, and the inventory blob matches its own hash, which is reported separately;
- `git diff --cached --check` reports exactly the 160 findings, in exactly the 11 logs above.
