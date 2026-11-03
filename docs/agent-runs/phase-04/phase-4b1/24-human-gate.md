# Phase 4B1 human gate

**Decision: the human accepted Phase 4B1 only as the shared text-normalization and local Hadoop execution foundation, subject to the no-drift check, which passed.** This record was written by the orchestrator from the human's order in `23-human-acceptance-order.txt`, on 2026-11-02.

This is a project human decision, not instructor approval. It does not accept Phase 4 as complete. It does not authorize Phase 4B2, staging, a commit, a push, cleanup, or any acquisition, cloud or cache action. No commit exists for this work. The status line in `22-orchestrator-stage-record.md`, "No human acceptance exists for 4B1", was true when written and is left unchanged; this file records the later decision.

## 1. No-drift check (orchestrator-observed, read-only)

| Check | Result |
|---|---|
| Branch | `main` |
| HEAD | `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` |
| Local `origin/main` | Same commit. Not fetched, so nothing is claimed about the remote |
| Staged | 0 |
| Unstaged | 2: `build.sbt`, `modules/core/src/test/resources/domain/README.md` |
| Untracked | 102 before this gate's files: 17 implementation or test files, 1 stray `.pyc`, 84 evidence files |
| `raw/integrated/08-changed-files-final-2.sha256` | 19 of 19 OK. The inventory's own SHA-256 is `4c424684e7a8364ffb0a23a3480727d9bf879bbc26d7cebd5580ed17078e729a` |
| Changed paths outside the inventory, evidence and `.pyc` | None |
| Ignored files under source roots, outside `target/` and `project/project/` | None |
| Controlled, build, dataset and infrastructure paths outside the inventory | No change: `CLAUDE.md`, `docs/agents.md`, `.claude`, `.mcp.json`, `project`, `.scalafmt.conf`, `datasets`, `infra`, `scripts` |
| Sources newer than the marker | 0 |

Drift: none. No test or sbt command ran for this record, and the marker was not touched.

## 2. Accepted scope

Accepted, as the foundation only:
- `text-normalization-v1` in `modules/core`: `TextNormalization`, `LexicalDoi`, `DoiWrapper`, with tests and golden examples, for `core` and `core212`.
- The `hadoop` Test wiring of `tests/adversarial/hadoop`, decision D3 option B.
- The Test-classpath `LocalJobRunner` spike and its tests.
- The independent contract and adversarial tests.
- The 4B1 evidence tree, with `handoff/`.

The authored delta is the 19 files in `08`.

Not accepted by this record: anything beyond that foundation.

## 3. Review and final gate

Reviewer: `code-reviewer`, `21-code-reviewer-report-03-approve.md`, **VERDICT: APPROVE**, after two REQUEST_CHANGES rounds (`13`, `17`). A reviewer verdict is not human acceptance; this file is the human's. The reviewer read code and logs, ran nothing, and recomputed no hash.

Final retained gate: `raw/review-repair-2/gate3-check.out.txt`, SHA-256 `d1317a529b2962515b1636a01fc5f76c1fea021471a8b6e387183b7cc2d55a13`, status `wrapper_exit=0`, completed 2026-11-02 17:46:37 -0600.

| Project | Tests | Result |
|---|---|---|
| contractTests | 541 | Passed |
| core | 1052 | Passed |
| core212 | 1052 | Passed |
| hadoop | 91 | Passed |
| sparkAnalytics | 5 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed, no tests exist |

`checkScalaBoundary`: 9 projects, 27 classpaths, clean. The run used Java 17 in an empty network namespace, through `tools/offline-sbt.sh`.

## 4. Recorded limits of this evidence

- **Source-to-gate association is indirect.** `08` was created at 17:47:35, after the gate. No snapshot was taken before it, and the log holds no source hash. The association rests on file times: the newest source is 17:45:06. See `handoff/01-state-hash-reconciliation.md`.
- **The historical 13/13 runMain result predates the final spike source.** `job_local243265165_0001` ran at 16:46:47, and `LocalJobSpike.scala` changed afterwards. `main` was not rerun. The final `check` runs real jobs through tests.
- **Output size is checked after execution.** `observe` reads the total after the job, at `LocalJobSpike.scala:276-277`. It is not enforced as a disk quota, so a job can write past the bound before the check reports it.
- **The completion deadline starts after `job.submit()`.** `awaitCompletion` is first called at `LocalJobSpike.scala:143`, after the submit at line 142, so the time spent in submission is not bounded by it.
- **A timed-out failure does not prove that every task stopped.** After `killJob` the spike waits for `KillGrace`, then reports. Report 15 states that the stubborn-mapper test proves a bounded failing outcome, not that the thread stopped. That test releases its mapper in `finally`, at `SpikeFailurePathSpec.scala:172`.

## 5. Limitations carried, with recorded owners

| Limitation | Recorded owner |
|---|---|
| Spike containment gaps: removing `hadoop.tmp.dir` and `mapreduce.cluster.temp.dir` is not caught, nothing proves no write went elsewhere, and a link changed after the check is uncovered. Real jobs need their own containment check | test-engineer for tests; hadoop-engineer for the spike |
| `IndependentJobSpec` sees only a first appearance of a top-level name, so it is blind to writes into an existing `/tmp/hadoop` | test-engineer |
| `lexicalDoi` can return a value longer than the token limit, which `WorkRecord.doi` would reject. A producer must handle that Left | domain-engineer for the API; hadoop-engineer as producer |
| F4: the golden generator was not retained | domain-engineer |
| Independent normalization tests run only against Scala 3. `core212` has only the module's shared spec | test-engineer for the tests. A new test edge would first be a constitutional matter |
| L1: one stale header comment in `SpikeScratchContainmentSpec.scala` | test-engineer |
| The 8 second hang tests can be sensitive to load | test-engineer |
| Non-failing shutdown trace after `hadoop/Test/runMain` | build-engineer, if it should be silenced |
| Owner claims without raw output, listed in `handoff/04-evidence-classification.md` category C | The reporting owners |

**G1 and G2 remain open.** No DBLP parser, two-job Phase 4 gate, EMR compatibility, linkage yield or identity quality is established.

## 6. Evidence-preservation decision on whitespace

The human accepted preservation of the 163 trailing-whitespace lines in these seven archived 4B1 evidence files. This is a separate decision from Phase 3.

| File, under this directory | Lines |
|---|---|
| `raw/hadoop-spike/gate3-check.out.txt` | 32 |
| `raw/repair/r2-gate2-check.out.txt` | 32 |
| `raw/review-repair/gate2-check.out.txt` | 32 |
| `raw/review-repair-2/gate3-check.out.txt` | 32 |
| `raw/test-engineer/gate4-check.out.txt` | 32 |
| `raw/integrated/04-tracked-diff.txt` | 2 |
| `raw/test-engineer/gate2-hadoop-testOnly-first-run.out.txt` | 1 |

The orchestrator recounted these with a byte scan for lines ending in a space or tab; there are 0 lines ending in a carriage return. This is **not** the output of `git diff --check`, which has not been run on them because nothing is staged. If these files are staged as they are, such a check is expected to report findings. A failing check must be reported as failing, and it must not be described as passing. The accepted Phase 3 whitespace history stands unchanged: `git diff --cached --check` did not pass, with 127 findings in 12 evidence files.

## 7. Cleanup stays pending

The cleanup was not run. `/tmp/hadoop` (139 entries) and `tests/contracts/tools/__pycache__/` remain in place, and `~/.java/.userPrefs` is untouched.

Before any exact path in `handoff/03a-proposed-human-cleanup.sh` may be removed, two things are required:
1. A fresh inventory, compared with `handoff/02a-tmp-hadoop-current-listing.txt`.
2. An ancestor-symlink check of every path component.

**Correction to `handoff/03-cleanup-proposal.md`, which stays unchanged.** Its statement that `rmdir` refuses a symbolic link holds only for the final path component. A symbolic link in an ancestor would be followed. The script has no ancestor check for directories: its one `-L` test covers only the `.pyc`. On 2026-11-02 each ancestor up to `/tmp` and `/home/namkhanh/ScholarChain/tests/contracts/tools` was a real directory, but that observation does not replace a check at removal time.

Cleanup proves no containment. It only restores one first-appearance signal.

## 8. Handoff record

The handoff archive is `ScholarChain-phase4b1-review-20261103T001237Z-3e40e458.tar.gz`, SHA-256 `b61cc223de519938114eca1c69a9ffae605457a2008e03d5f8d96f7453da42a7`, in the session scratchpad. Its hash was rechecked for this record. The human's order does not name the archive that was reviewed, so this record does not assert which archive the review covered. The archive predates files `23` to `25`.

## 9. Not authorized

Phase 4B2 execution, staging, commit, push, cleanup, installation, acquisition, cache reads, project MCP activation, AWS, Terraform or cloud execution. `25-proposed-4b2-work-order.txt` is a draft and issues nothing.
