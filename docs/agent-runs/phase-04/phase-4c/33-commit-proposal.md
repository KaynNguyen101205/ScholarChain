# Phase 4C commit proposal (orchestrator)

This is a proposal only, prepared under `30`. Nothing is staged, committed or pushed.

The exact path list is `33-commit-allowlist.txt`. The SHA-256 values are in `33-commit-inventory.sha256`, which covers every allowlisted path except itself.

## 1. Totals

| Category | Paths |
|---|---|
| A. Accepted 4C implementation and tests: exactly `raw-4c-delta-paths.txt`. 10 are tracked modifications and 46 are new files | 56 |
| B. Authorized planning: `docs/agent-runs/phase-04/next-slice-4c/`, 7 files | 7 |
| C. Retained 4C evidence: every file in `docs/agent-runs/phase-04/phase-4c/` up to `29`, excluding `tools/__pycache__/` | 413 |
| D. New records at this gate: `30` (order), `31` (human gate), `32` (clarifications), and `33` (this proposal, the allowlist and the inventory) | 6 |
| **Proposed commit scope** | **482** |

Of the 482 paths, 10 are modified tracked files and 472 are new files. No path is deleted.

**Reconciliation with git status.** At preparation time, git status listed exactly the scope minus the three `33` files, plus the two excluded `.pyc` files.

## 2. Category detail

**A. Implementation, 56 paths.** Owners and contents are as in `28` §1:

| Owner and area | Paths | Notes |
|---|---|---|
| domain-engineer, `modules/core` | 18 | 7 tracked files with additive changes only |
| test-engineer, `tests/contracts` | 3 | All new |
| hadoop-engineer, `modules/hadoop` | 24 | `PublicationGate.scala` and `JOBS.md` are tracked |
| test-engineer, `tests/adversarial/hadoop` | 11 | `HadoopTestWiringSpec.scala` is tracked, with list entries only |

Every hash equals the reviewed snapshot `gates/a2/final-check-2.post.sha256` and the reviewed archive.

**B. Planning, 7 paths.** `00-order.txt` to `06-blocking-decisions.md`, unchanged since the human's decision order `00` of 4C.

**C. Evidence, 413 paths.** This is the reviewed archive's 4C evidence (412 files: work orders, reports stored verbatim, gates, raw outputs and tools), plus `29`.
- `raw/t1/` holds **20 historical 4B2 files**, each byte-identical to a file already committed under `phase-4b2/`, beside the 4 files of the 4C t1-contracts gate. They are kept byte for byte, so the committed tree equals the reviewed archive. **`32` §2 labels them.**
- Three receipts quote the AWS documentation example key and a PEM header while explaining secret-scan hits. They are `29`, and, already committed, the 4B2 receipts. They contain no credential.

**D. New records, 6 paths.**

## 3. Excluded

| Excluded | Why |
|---|---|
| `tests/contracts/tools/__pycache__/gen_source_assertion_vectors.cpython-312.pyc` | Compiled cache (`14`). `.gitignore` has no `__pycache__` rule, so stage only from the allowlist |
| `docs/agent-runs/phase-04/phase-4c/tools/__pycache__/compare-dblp-runs-v3.cpython-312.pyc` | Compiled cache, from the orchestrator's own `py_compile` (`24` L4) |
| `modules/hadoop/target/**` (about 3.8 GB), `.variants/`, `.bsp/`, `project/target/`, other `target/` trees, `.claude/.last-test-run` | Build output, run output and the marker; already ignored |
| Hadoop `.crc` sidecars of runs | Never copied into evidence |
| The six empty repository-root trees | Filesystem residue; git cannot track them |
| The session scratchpad: the review archive, the builder, helper scripts, and test-engineer's `HadoopTestWiringSpec.before` | Outside the repository |

No credential file, cache payload or unrelated file is in the scope. The secret-pattern scan of the implementation paths found nothing.

## 4. Whitespace assessment (read-only)

**Method.** A byte scan that mirrors git's default `core.whitespace` checks on added lines (blank-at-eol, space-before-tab, blank-at-eof), self-tested on known cases. `.gitattributes` does not exist and `core.whitespace` is unset. For the 10 tracked files, `git diff --check HEAD` ran on their changed lines and **exited 0**. This is **not** `git diff --cached --check`, which needs staging.

| Scope | Files | Trailing-whitespace lines | Other findings |
|---|---|---|---|
| Implementation and tests (A) | 56 (46 scanned whole, 10 by changed lines) | **0** | 0 |
| Planning (B) and new records `30` to `32` | 10 | 0 | 0 |
| 4C captured sbt logs | 9 files | **144** | 0 |
| Historical 4B2 copies in `raw/t1` | 3 files | **6** | 0; already committed byte-identical under `phase-4b2/raw/t1/logs/`, and the 4B2 acceptance preserved them |
| **Total, as `git diff --cached --check` is expected to report** | | **150 in 12 files** | 0 |

**Other properties:**
- 0 lines end in CR.
- 34 run-output JSON files have no final newline. They were written that way, and this is not a `--check` finding.
- The `33` files are rechecked after writing.

**The 12 files with findings, all under `phase-4c/`:**

| File | Lines |
|---|---|
| `raw/c1/c1-check.out.txt` | 34 |
| `raw/j1/j1-check.out.txt` | 35 |
| `raw/final-check/final-check.out.txt` | 35 |
| `raw/a2/final-check-2.out.txt` | 35 |
| `raw/j1/j1-focused.out.txt` | 1 |
| `raw/j1/dev-02-test.txt` | 1 |
| `raw/j1/dev-05-test.txt` | 1 |
| `raw/j1/dev-06-test.txt` | 1 |
| `raw/j1/dev-07-test.txt` | 1 |
| `raw/t1/adversarial-all-01.txt` (historical 4B2) | 2 |
| `raw/t1/hadoop-test-01.txt` (historical 4B2) | 2 |
| `raw/t1/outcome-process-01.txt` (historical 4B2) | 2 |

**Preservation needs a human decision.** If these files are staged as they are, `git diff --cached --check` will fail with these 150 findings. That failure must be reported as a failure. Keeping the captured logs byte-exact matches the decisions taken for Phase 3, 4B1 and 4B2, but it needs an explicit human decision for 4C. This proposal normalizes nothing.

## 5. Proposed commit message

```text
phase-04: add accepted 4C OpenAlex source normalization (J02 slice)

Add source-identifier-assertion-v1 and source-association-v1 to core
for both build variants, with stable assertion and association IDs,
OpenAlex entity-ID validation and lexical identifier normalization.
Existing schemas, codecs and DomainContracts are unchanged.

Add J02 SourceNormalizeJob for OpenAlex in modules/hadoop: bounded
line-aligned JSONL framing, the field rules and closed reject reasons
of the frozen design, field tallies within the counter budget,
source-run-completion-v1 with commit, withdrawal and truthful
revocation reporting, and PublicationGate.openSource. The DBLP
pipeline's code and serialized outputs are unchanged.

Add independent contract vectors and adversarial regressions, and
record the 4C planning, design reviews, gates, OpenAlex demonstration,
DBLP preservation comparison, dispositions and human acceptance.
Only the OpenAlex slice is accepted; full J02, Phase 4, G1 and G2
remain open.

Preserve captured evidence byte-for-byte. The scope keeps 150
trailing-whitespace lines in 12 evidence logs, 6 of them in historical
4B2 copies. git diff --cached --check is expected to report them and
is not reported as passing. Implementation and test files have none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

If the human decides the whitespace question differently, or authorizes the commit in a later order, the whitespace paragraph must be updated, together with a sentence recording that decision.

## 6. Staging, when authorized

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4c/33-commit-allowlist.txt
```

Then confirm three things:
- the staged set equals the allowlist: 482 paths, 10 modified, 472 added, 0 deleted;
- the staged blobs match the inventory;
- `git diff --cached --check` reports exactly the 150 findings in the 12 files above, and nothing in the implementation.
