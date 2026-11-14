# Record 001: preflight, actual checkpoint, and isolated checkout

Author: orchestrator (main session), 2026-11-13. Order: record 000 §1-§2. Read-only inspection
except for the worktree creation in §4 and the baseline gate run in §6. Human acceptance is not
recorded here.

## 1. Active checkout (observed, not changed)

| Item | Observed |
|---|---|
| Root | `/home/namkhanh/ScholarChain` |
| Branch | `publication/phase5-sanitized` |
| HEAD | `07c494e1ddca884ed3bda0e6e3519d1d912d2e53` |
| Upstream | none configured (`fatal: no upstream configured`), so no ahead/behind count |
| Local `main` | `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` (Phase 5 records, unpushed); 30 commits each way relative to HEAD |
| `origin/main` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Staged | 0 paths |
| Unstaged modified | 25 paths: datasets (8), modules/core (8), modules/entity-resolution policy (3), tests/datasets (3), docs (2), `.gitignore`, `reports/final-report.md` |
| Untracked | 213 entries: 207 under `docs/agent-runs`, 2 under `modules/core`, 4 under `datasets` |
| Status digest | SHA-256 of `git status --porcelain=v1` = `4213cfa444427fed76da27e9315d8731f320e9ff8f528c6c965e9d88b7778087`, identical before and after §4 |

The Phase 5 diff and evaluation contents were not opened. Only path names and counts were listed.

## 2. Worktrees (observed)

| Path | Revision | Branch | Isolation note |
|---|---|---|---|
| `/home/namkhanh/ScholarChain` | `07c494e` | `publication/phase5-sanitized` | Active Phase 5 tree; untouched |
| `/home/namkhanh/ScholarChain-phase06` | `234cc8c` | `phase-06-local-prep` | Phase 6 work uncommitted; not accepted |
| `/home/namkhanh/ScholarChain-phase07-storage` | `9dd4f11` | `phase-07-storage-local` | P7A/P7B accepted as local preparation only; unmerged |
| `/home/namkhanh/ScholarChain-phase08-embedding` | `3fba7b0` | `phase-08-embedding-local` | P8-L1/L2 accepted as local preparation only; unmerged |
| `/home/namkhanh/ScholarChain-phase09-rag` | `46f0428` | `phase-09-rag-local` | P9-L1 accepted as local preparation only; unmerged |
| `/home/namkhanh/ScholarChain-phase10-services` | `46f0428` | `phase-10-services-local` | P10-L1 preparation; nothing committed |
| `/home/namkhanh/scholarchain-e2-c4-32b660f` | `32b660f` | detached | Phase 5 evidence checkout |
| `/home/namkhanh/ScholarChain-phase11-tests` | `234cc8c` | `phase-11-adversarial-local` | Created by this record (§4) |

No Phase 11 checkout existed before this record.

## 3. Historical references and topology

- `6a4182d921fed1d625607a66621ff443b14a51db` (Phase 4 local acceptance): present, a commit, an
  ancestor of `234cc8c` and of HEAD.
- `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (Phase 4 report addendum): present, a commit, equal to
  `origin/main`, an ancestor of HEAD and of every phase branch above.
- The Phase 7, 8 and 9 branches each fork directly from `234cc8c` and do not contain one another.
  No committed revision integrates Phases 5-10.

## 4. Chosen baseline and rationale

Command: `git worktree add -b phase-11-adversarial-local /home/namkhanh/ScholarChain-phase11-tests 234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
Result: HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, 0 status entries after creation.

Baseline: `234cc8c`. Reasons:
1. It is the supplied accepted Phase 4 reference (acceptance `6a4182d` plus addendum) and the
   published `origin/main`.
2. Every later phase branch forks from it, so tests written here rebase cleanly onto any
   integration the human chooses later.
3. Phase 5 (HEAD, local `main`) is OPEN and must not be promoted. Phase 6 is uncommitted and
   unaccepted. Phases 7, 8 and 9 are accepted only as local preparation on divergent branches;
   merging them is a human decision, not something this order authorizes ("Do not fetch or merge
   merely to obtain missing work").
Consequence: graph metrics, storage, vectors, RAG and services are dependencies (record 004), not
executable targets, in this checkout.

## 5. Sources and rules read

| Source | Revision / hash |
|---|---|
| Assignment `~/cs441-reference/course-project/README.md` | checkout `a139f4a5bbd1a4b434bc017454526fd2482836a4`, clean; SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`; 3289 lines. Sections read: required capability and measurements (21-102), core data model and graph model (552-669), Phase 6 (1249-1349), Phases 7-10 requirement lines, Phase 11 (1660-1747), Spark requirements (2247-2294), error model (2551-2579), required test inventory (3088-3110) |
| `CLAUDE.md` at `234cc8c` | `bdbc86039b32187a7098c7491f86d8df9eff7a341dd092b9f34bc77d1a3eff73` |
| `docs/agents.md` at `234cc8c` | `356f5dfde04b89ae8271230884012e3360c332d9e72808cb878f0097fb995ea2` |
| `.claude/agents/test-engineer.md` | `4422b6a62cc329810e4c154d658b0bd64482f790992c8452a908783a96e64597` |
| `.claude/agents/code-reviewer.md` | `89966ce6837f8437f78d9d197c462157a0ceb89a65fb0c1e6c8ac614b1ea1a8a` |
| `.claude/settings.json` | `d9488987df29b32c5f289ad9db0659ee3a6ac333048bce58ec10240b181fdf1f` |
| `.claude/hooks/guard-dangerous.sh` | `fecba950315751d079027dc70b7271aa633dd21c35d3d1a82703ba53a94f9ebb` |
| `AGENTS.md` files | none in the repository (only `docs/agents.md`) |

Constitution drift: between `234cc8c` and the Phase 5 HEAD, only `docs/agents.md` (+6 lines of
Phase 5 entity-resolution refinements and SD-14) and `.claude/agents/hadoop-engineer.md` (1 line)
differ. Neither changes test-engineer or code-reviewer authority. The worktree is governed by the
`234cc8c` versions.

Ownership at `234cc8c` for this order: test-engineer writes `tests/**` only; module-local
`src/test/**` belongs to module owners; `build-engineer` owns `build.sbt` and the `contractTests`
project definition; `docs/agent-runs/**` is human-owned evidence the orchestrator assembles.

Newer professor-provided information: the only item supplied is the Scala-compatibility ruling
quoted in `CLAUDE.md` (Spark 2.12 exception). No conflicts with the assignment were found.

Missing evidence / gaps recorded:
- G-SEV: the repository defines no severity scale. Findings use the Phase 11 gate vocabulary
  (README:1742, "critical or major") with minor as the lowest class; a constitutional definition is
  a factory-engineer item if the human wants one.
- G-SNAP: no integrated snapshot through Phase 10 exists (§3).

## 6. Toolchain and ledger

- Ledger `project/versions.properties` at `234cc8c`: java=17, sbt=1.13.1, scala3=3.3.9,
  scala212=2.12.18, scalafmt=3.11.5, hadoop=3.4.2, spark=3.5.8, scalatest=3.2.20, upickle=4.4.1,
  typesafeConfig=1.4.9. Mirrors: `project/build.properties` sbt.version=1.13.1; `.scalafmt.conf`
  version 3.11.5.
- Installed: default `java` is OpenJDK 21.0.13; JDK 17.0.21 at `/usr/lib/jvm/java-17-openjdk-amd64`;
  sbt runner 2.0.12, project sbt 1.13.1. `checkJdk` requires 17, so every sbt command uses
  `-java-home /usr/lib/jvm/java-17-openjdk-amd64`.

## 7. Build wiring relevant to Phase 11

- `check` = `;checkJdk;checkVersionMirrors;scalafmtCheckAll;scalafmtSbtCheck;checkScalaBoundary;Test/compile;markTestRun`
  (`build.sbt:345-349`). `markTestRun` runs `Test/executeTests` for every aggregated project.
- `contractTests` (`tests/contracts`, Scala 3) depends on `core % "test->compile;test->test"` only
  (`build.sbt:227-238`).
- `tests/adversarial/hadoop/src/test/{scala,resources}` compile into the `hadoop` project's Test
  configuration (`build.sbt:166-169`), so test-engineer tests there can call J01/J07/J08/J09 through
  `DblpPipeline.run` and `GraphExportPipeline.run`.
- No `tests/**` directory is wired into `sparkAnalytics`, `storage`, `rag` or `services` at this
  revision. Wiring such a directory is build-engineer work.
- AWS-free profile: no test or `check` step makes a network or AWS call (inventory: no SDK, HTTP
  client or `s3://` I/O; `ConfigLoaderSpec` asserts the AWS SDK is absent). `dockerLocal` and the
  Python transport scripts under `datasets/scripts` are outside `check` and are not run.

## 8. Hook root and the need for a new session

The guard anchors every subagent Edit/Write on `CLAUDE_PROJECT_DIR` (`guard-dangerous.sh:67-75`),
fixed at launch. This session was launched in `/home/namkhanh/ScholarChain`, so its test-engineer
cannot write `/home/namkhanh/ScholarChain-phase11-tests/tests/**` without bypassing the guard
(precedent: P10 record 004 §1, P9 record 004 §1, Phase 6 records 11-12). Test authoring therefore
continues in a session launched in the worktree (record 005).
