# Phase 4B1 and 4B2 commit proposal (orchestrator)

This is a proposal only, prepared under `20-human-acceptance-order.txt` item 3. Nothing is staged, committed or pushed. The exact path list is `22-commit-allowlist.txt`. SHA-256 values are in `22-commit-inventory.sha256`, which covers every allowlisted path except itself.

## 1. Totals

| Category | Paths |
|---|---|
| A. Accepted 4B1 work, still uncommitted, at its 4B1 hashes | 17 |
| B. Accepted 4B2 implementation and tests, including 2 files from the 4B1 inventory that 4B2 modified | 60 |
| C. Retained evidence: 87 from 4B1, and 679 from 4B2 before this gate | 766 |
| D. New acceptance and closure records: `20`, `21`, `22-commit-proposal.md`, `22-commit-allowlist.txt`, `22-commit-inventory.sha256` | 5 |
| **Proposed commit scope** | **848** |

Of these, 2 paths are tracked modifications: `build.sbt` and `modules/core/src/test/resources/domain/README.md`, both 4B1. The other 846 are new files. No tracked file is deleted.

## 2. Reconciliation with git status

| Set | Count | Basis |
|---|---|---|
| Tracked modified | 2 | `git diff --name-only HEAD` |
| Untracked, not ignored, before this gate | 842 | `git ls-files --others --exclude-standard` |
| Of these, excluded | 1 | `tests/contracts/tools/__pycache__/gen_text_normalization_vectors.cpython-312.pyc` |
| Of these, implementation and tests | 75 | All are in the accepted 196-path inventory. All match it by hash |
| Of these, evidence under `docs/agent-runs/phase-04/` | 766 | 87 from 4B1, 679 from 4B2 |
| New records written at this gate | 5 | Category D |
| **Proposed** | **2 + 75 + 766 + 5 = 848** | |

A and B share no path: 17 + 60 = 77 implementation paths, 2 tracked and 75 untracked.

## 3. Category detail

**A. Accepted 4B1 work, 17 paths.**
- These are the 4B1 inventory `../phase-4b1/raw/integrated/08-changed-files-final-2.sha256` minus the 2 files that 4B2 modified. All 17 match that inventory by hash.
- Paths:
  - `build.sbt`
  - `modules/core/src/main/scala/scholarchain/domain/TextNormalization.scala`
  - 3 core test files
  - 3 `modules/hadoop/src/test/.../spike` files
  - 6 `tests/adversarial/hadoop` files
  - 2 `tests/contracts/src` files
  - `tests/contracts/tools/gen_text_normalization_vectors.py`

**B. Accepted 4B2 implementation and tests, 60 paths.**
- They are exactly `ext/f6/raw-final-4b2-delta-paths-f6.txt`, at the hashes of the accepted inventory.
- Breakdown:
  - `modules/hadoop/src/main`: 16
  - `modules/hadoop/JOBS.md`: 1
  - `modules/hadoop/src/test`: 24, including 1 resource
  - `tests/adversarial/hadoop`: 19, including the 2 shared files `HadoopTestWiringSpec.scala` and `SpikeScratchContainmentSpec.scala`

**Why the 196-path inventory is not the commit scope.** It verifies 77 changed paths plus 119 paths that are tracked and unchanged against HEAD. Those 119 include core sources, build files and samples; they are not part of the commit. Conversely, the commit includes evidence that the inventory does not cover.

**C. Evidence, 766 paths.**

| Tree | Files |
|---|---|
| `docs/agent-runs/phase-04/phase-4b1/` | 87: 26 at the top level, 8 in `handoff`, 52 in `raw`, 1 in `tools` |
| `docs/agent-runs/phase-04/phase-4b2/` | 679 before this gate: 20 at the top level, 138 in `ext` outside `f6`, 208 in `ext/f6`, 38 in `gates`, 8 in `handoff`, 266 in `raw`, 1 in `tools` |

- All 766 are UTF-8 text, 9,357,314 bytes. None is binary and none contains an email address.
- 3 receipts match secret patterns only by quoting the AWS documentation example key, `AKIAIOSFODNN7EXAMPLE`: `handoff/02`, `ext/11` and `ext/f6/12`.
- This follows precedent: Phase 2 and Phase 3 committed evidence, raw logs included.

**D. New records, 5:** `20-human-acceptance-order.txt`, `21-human-gate.md`, `22-commit-proposal.md`, `22-commit-allowlist.txt` and `22-commit-inventory.sha256`.

## 4. Excluded

| Excluded | Why |
|---|---|
| `tests/contracts/tools/__pycache__/gen_text_normalization_vectors.cpython-312.pyc` | Compiled output. **`.gitignore` has no `__pycache__` rule**, so `git add -A` or `git add .` would include it. Stage only from the allowlist |
| Ignored trees: `target/`, `.variants/`, `.bsp/`, `project/target/`, `project/project/`, module `target/` directories, `datasets/cache/`, `.claude/.last-test-run` | Build output, cache and marker. Already ignored |
| Six empty repository-root trees, such as `root/` and `design bounds-*` | Filesystem residue with 0 files; git cannot track them. Cleanup is pending the human |
| `/tmp/hadoop`, `~/.java/.userPrefs`, the review archives and builder scripts in the session scratchpad | Outside the repository |

No credential file, cache payload or unrelated file is in the proposed scope.

## 5. Whitespace (read-only, current scope)

**Method.** A byte scan that mirrors git's default `core.whitespace` checks for added lines: blank-at-eol, space-before-tab and blank-at-eof. `.gitattributes` does not exist and `core.whitespace` is unset. The scan was self-tested on known cases. For the 2 tracked files, `git diff --check HEAD` was run on their changed lines and exited 0. This is **not** `git diff --cached --check`, which needs staging.

| Scope | Files | Trailing-whitespace lines | Other findings |
|---|---|---|---|
| Implementation and tests (A + B) | 77 | **0** | 0 |
| 4B1 evidence | 87 | 163 in 7 files | 0. These are the 163 lines already accepted for preservation in `../phase-4b1/24-human-gate.md` section 6, now recounted |
| 4B2 evidence before this gate | 679 | **479 in 33 files** | 0 |
| New records (D) | 5 | 0 | 0, rechecked after writing |
| **Total** | **848** | **642 in 40 files** | 0 |

- 0 lines end in a carriage return.
- 48 run-output JSON files have no final newline. That is how they were written, and it is not a `--check` finding.
- The old figure of 231 lines in 20 files (`19` row A2) predates the EXT and F6 evidence and is superseded by 479.
- **All 479 lines are captured tool output kept byte-exact:** sbt check and test logs, and one captured diff (`handoff/base-4b1/SpikeScratchContainmentSpec.diff.txt`). No authored record carries trailing whitespace.

The 4B2 files:

| File, under `phase-4b2/` | Lines |
|---|---|
| `ext/f6/raw/f2/dev-hadoop-test.txt` | 2 |
| `ext/f6/raw/f3-2/f3-check-2.out.txt` | 34 |
| `ext/f6/raw/f3/f3-check.out.txt` | 34 |
| `ext/raw/x1/dev-01.txt` | 1 |
| `ext/raw/x2/all-test-load-1.txt` | 34 |
| `ext/raw/x2/all-test-load-2.txt` | 34 |
| `ext/raw/x2/hadoop-test-1.txt` | 2 |
| `ext/raw/x2/hadoop-test-load-1.txt` | 2 |
| `ext/raw/x2/hadoop-test-load-2.txt` | 2 |
| `ext/raw/x2/x2-check-2.out.txt` | 34 |
| `ext/raw/x2/x2-check.out.txt` | 34 |
| `ext/raw/x3/x3-check.out.txt` | 34 |
| `handoff/base-4b1/SpikeScratchContainmentSpec.diff.txt` | 1 |
| `raw/h1/h1-check.out.txt` | 32 |
| `raw/h2/h2-check.out.txt` | 32 |
| `raw/r1/hadoop-test-1.txt` | 2 |
| `raw/r1/hadoop-test-2.txt` | 2 |
| `raw/r1/hadoop-test-3.txt` | 2 |
| `raw/r1/hadoop-test-4.txt` | 2 |
| `raw/r1/r1-check.out.txt` | 34 |
| `raw/r1/test-1.txt` | 1 |
| `raw/r1/test-2.txt` | 2 |
| `raw/r2/hadoop-test-1.txt` | 2 |
| `raw/r2/r2-check.out.txt` | 34 |
| `raw/r2/test-1.txt` | 6 |
| `raw/r2/test-2.txt` | 2 |
| `raw/r2/test-3.txt` | 2 |
| `raw/t1/logs/adversarial-all-01.txt` | 2 |
| `raw/t1/logs/hadoop-test-01.txt` | 2 |
| `raw/t1/logs/outcome-process-01.txt` | 2 |
| `raw/t1/t1-check.out.txt` | 34 |
| `raw/t2/focused-01.txt` | 2 |
| `raw/t2/t2-check.out.txt` | 34 |

If these are staged as they are, `git diff --cached --check` is expected to fail with these findings, and the failure must be reported as such.

## 6. Unresolved scope questions for the human

1. **Preserving the 4B2 whitespace.** Should the 479 lines in 33 evidence files be kept byte-exact, as was decided for 4B1 and Phase 3? This proposal assumes yes, and normalizes nothing.
2. **One combined commit.** The 4B1-accepted versions of the 2 shared files are no longer on disk; only their hashes, and the 4B1 review archive, remain. A separate 4B1-only commit would therefore require reconstructing content. This proposal recommends one commit for 4B1 and 4B2 together.
3. **Absolute local paths in evidence.** 169 of the proposed evidence files contain `/home/namkhanh`, and 13 contain `/tmp/claude-1000` scratchpad paths. HEAD already holds 288 and 22 such files, so this is not new. It is listed for awareness.
4. **The proposed cleanup script.** `phase-4b1/handoff/03a-proposed-human-cleanup.sh` is committed as evidence. Committing it does not authorize running it.
5. **The missing `.pyc` ignore rule.** A `__pycache__/` rule would belong to `build-engineer`, and this order does not authorize it. Until then, stage only by explicit pathspec.
6. **Archive receipts.** Three receipts name archives in a session scratchpad that will not persist. The archive SHA-256 values in them remain the durable reference.

## 7. Proposed commit message

```text
phase-04: complete accepted 4B1 foundation and 4B2 DBLP local slice

Add shared text-normalization-v1 to core for both build variants,
the hadoop Test wiring of tests/adversarial/hadoop, and the local
LocalJobRunner spike, accepted at Phase 4B1.

Add the DBLP local vertical slice J01, J07 and J08 in modules/hadoop:
record-aligned framing, field assembly, bounded local execution,
typed outcomes, a staged run completion with an atomic commit point,
strict completion-manifest decoding, and withdrawal of publication
after a post-commit failure, with module and adversarial tests.

Record the 4B1 and 4B2 human acceptances, agent reviews, gates,
cited local runs and carried limitations. Phase 4 is not complete.
G1 and G2 remain open. No EMR, corpus-scale, Spark-consumer or
cloud-publication guarantee is made.

Preserve captured evidence byte-for-byte. The scope keeps 642
trailing-whitespace lines in 40 evidence files: 163 in 7 4B1 files
and 479 in 33 4B2 files. git diff --cached --check is expected to
report them and is not reported as passing. Implementation and test
files have none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

If the human decides question 1 differently, the paragraph on whitespace must change before use.

## 8. Staging, when authorized

Use only the allowlist, with literal pathspecs:

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4b2/22-commit-allowlist.txt
```

Then confirm three things:
- `git diff --cached --name-only` equals the allowlist exactly;
- nothing outside it is staged;
- `git diff --cached --check` reports the 642 findings, and only in the 40 evidence files listed.
