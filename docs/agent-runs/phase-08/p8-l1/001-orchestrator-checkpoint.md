# Record 001: orchestrator checkpoint, isolation, sources and ownership

Author: orchestrator (main session rooted at `/home/namkhanh/ScholarChain`), 2026-11-12 (CST).
This record is evidence assembly. It is not a human decision and not an acceptance.

## 1. Read-only checkpoint of the active checkout

Commands run in `~/ScholarChain`, in order: `git rev-parse --show-toplevel`, `git branch --show-current`,
`git rev-parse HEAD`, `git status --porcelain=v1 --untracked-files=all`, `git worktree list --porcelain`.

| Check | Observed |
|---|---|
| Top level | `/home/namkhanh/ScholarChain` |
| Branch | `main` |
| HEAD | `6b192f91823380091b80ccedae7764df4816d1ce` (phase-05 held-out evaluation commit) |
| Upstream (no fetch) | `origin/main` = `234cc8ccafaa29a6a35791bcc91c0465b687d8df`; `git rev-list --left-right --count origin/main...main` = `0 18` (main ahead 18, behind 0) |
| Working tree | Not clean: 12 tracked files modified (Phase 5 entity-resolution evaluation sources, `modules/hadoop/JOBS.md`, `tests/evaluation/test_l1_leakage_guard.py`) and untracked Phase 4/5 evidence under `docs/agent-runs/**`; nothing staged |
| Phase 4 acceptance `6a4182d921fed1d625607a66621ff443b14a51db` | Exists as a commit; ancestor of HEAD |
| Phase 4 addendum `234cc8ccafaa29a6a35791bcc91c0465b687d8df` | Exists as a commit ("docs: clarify Phase 4 report attribution"); ancestor of HEAD; equals `origin/main` |

Worktrees observed (`git worktree list --porcelain`), none touched:

| Path | HEAD | Branch |
|---|---|---|
| `/home/namkhanh/ScholarChain` | `6b192f9` | `main` |
| `/home/namkhanh/ScholarChain-phase06` | `234cc8c` | `phase-06-local-prep` (no commits beyond baseline; untracked Phase 6 order and oracle only) |
| `/home/namkhanh/ScholarChain-phase07-storage` | `234cc8c` | `phase-07-storage-local` (no commits beyond baseline; untracked Phase 7A records 001-003 and a baseline check only) |
| `/home/namkhanh/scholarchain-e2-c4-32b660f` | `32b660f` | detached (Phase 5 evaluation worktree) |

The Phase 5 dirty-path inventory was taken from `git status` path names only. No Phase 5 held-out
label, candidate ID file, return file, or review form was opened or copied.

## 2. Isolation

- No Phase 8 checkout existed: no ref matching `phase-08`/`phase08`, and no
  `/home/namkhanh/ScholarChain-phase08*` directory.
- No other agreed parallel-preparation baseline was found, so the order's fallback applies:
  `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. The commit exists and carries the ownership and build
  controls (`CLAUDE.md`, `docs/agents.md`, all 18 `.claude/agents/*.md`, `.claude/hooks/*`,
  `.claude/settings.json`, `build.sbt`, `project/*`, `modules/storage` and `modules/rag` skeletons).
- Created with:
  `git worktree add -b phase-08-embedding-local "$HOME/ScholarChain-phase08-embedding" 234cc8ccafaa29a6a35791bcc91c0465b687d8df`
- Result: `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`,
  HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, `git status --porcelain=v1 --untracked-files=all`
  empty (0 lines) before any Phase 8 write.

### Phase 5 preservation evidence

Snapshot of the active checkout immediately before and after `git worktree add`:

```text
                     before                                                             after
HEAD                 6b192f91823380091b80ccedae7764df4816d1ce                           identical
symbolic ref         refs/heads/main                                                    identical
git diff sha256      aee26768c99167e9031c1376868e8e190a50f05d3537b30054b0ba67d74963e5   identical
git diff --cached    e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855   identical (empty)
stash entries        0                                                                  identical
refs/heads/main      6b192f91823380091b80ccedae7764df4816d1ce                           identical
status sha256        afbddcd181506369be0298d636a36cc7e2085cf2dd3a70c2713f3bdbc1dc7dce   a88e0c5b27b98806d4b00ce21c01e7a1e731d6623667695e3ebfb5a72c830195
status lines         865                                                                867
```

The status listing changed by two untracked lines during the snapshot window. Files modified in the
preceding 15 minutes were Phase 5 records `docs/agent-runs/phase-05/phase-5a/795`-`799`,
`docs/phase-05-entity-resolution-D07.md` and `reports/final-report.md` (mtimes 21:35-21:40 CST),
written by the concurrent Phase 5 session. `git worktree add` does not write into the main
checkout's working tree; tracked diff, index, HEAD and stash are unchanged. No reset, stash, clean,
switch, stage, commit, or cherry-pick ran in the active checkout.

## 3. Sources read

| Source | Status |
|---|---|
| `/home/namkhanh/cs441-reference/course-project/README.md` | Repository commit `a139f4a5bbd1a4b434bc017454526fd2482836a4` ("changed the research question and updated some requirements"), clean. SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`, 3,289 lines. Read in full: lines 1-800, Phase 3 (1051-1107), end of Phase 6 (1310-1350), Phase 7-9 (1350-1580), S3 Vectors (2295-2350), Configuration/Observability/Security/Cost (2629-2760), Minimum acceptance (2841-2860), Test inventory (3088-3111). The remaining lines (Phases 0-2, 4-6 body, 10-17, REST API, deliverables, rubric, logistics) were read by heading and by keyword search for vector, embedding, Bedrock, Voyage, chunk, fingerprint and RunLedger; they were not read line by line. |
| `/home/namkhanh/cs441-reference` (parent) | Not a Git repository; only `course-project` carries a revision. |
| `AGENTS.md` | None exists in the baseline or the reference course project (`find` over the worktree found none). |
| `CLAUDE.md`, `docs/agents.md` | Read (baseline `234cc8c` and active `main`). |
| `.claude/agents/{storage-engineer,rag-engineer,test-engineer,code-reviewer}.md` | Read at baseline. |
| Phase 7 records in `/home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7a/` | Read 002 in full, 003 in full, 001 by keyword (Phase 8, vector, ledger). All three are **untracked, uncommitted** files, not published contracts. |
| Phase 8 work orders, contracts, handoffs | None exist anywhere. |

### Constitution of the Phase 8 checkout

`git diff --stat 234cc8cc HEAD -- CLAUDE.md docs/agents.md .claude .mcp.json build.sbt project`
shows only `.claude/agents/hadoop-engineer.md` (1 line) and `docs/agents.md` (+6 lines): the ratified
entity-resolution ownership refinement. A session opened in the Phase 8 worktree loads the baseline
constitution without it. Phase 8 does not touch entity-resolution scoring, clustering or resolution
semantics, so the gap does not change any Phase 8 routing. No constitutional file is changed by P8-L1.

## 4. Published contracts available at the baseline

- `modules/storage` and `modules/rag`: empty skeletons (`.gitkeep` only). `prompts/runtime`,
  `prompts/schemas`: `.gitkeep` only.
- Build: `storage` (Scala 3, `dependsOn(core)`), `rag` (Scala 3, `dependsOn(core, storage)`).
  Independent tests reach a module Test classpath only through `Test / unmanagedSourceDirectories`
  wiring; at the baseline only `hadoop` has it (`tests/adversarial/hadoop`). **No wiring exists for
  storage or rag**, and `contractTests` depends on `core` only.
- `modules/core` (domain-engineer): `StableIds.chunkId(entityId, sourceVersion, documentType, ordinal,
  textHash)` (`chk1`), `evidenceId`, `Provenance`, `EvidenceItem`; config `S3VectorsConfig(vectorBucket,
  indexes)` with the five required index names; `ModelsConfig` with `models.embeddingModelId` (an
  identifier only), `models.synthesisModelId`, `models.region`. **No provider selection, model
  version, dimension, normalization, or fingerprint field is published.**
- Phase 7 ports (vector store, object store, RunLedger): **NOT YET PUBLISHED.** The Phase 7A order
  says it will *propose* a Phase 8 ingestion contract (text locations, text hash, logical key,
  embedding revision, dimension/distance, metadata schema, ledger fields, replay/rebuild rules).
- Phase 6 semantic-summary export: **NOT YET PUBLISHED.**

## 5. Discrepancies and decisions for P8-L1

| # | Item | Handling |
|---|---|---|
| D1 | This session's `CLAUDE_PROJECT_DIR` is `/home/namkhanh/ScholarChain`. The guard blocks subagent writes outside the project, so specialists cannot write the Phase 8 worktree from this session, and the session loaded `main`'s constitution, not the worktree's. | A fresh session in the worktree is required. Record 002 is the continuation handoff. No hook was bypassed and the active checkout was not edited. |
| D2 | No Phase 7 vector/object/ledger port is published. | Storage builds a module-local seam under a package marked LOCAL PREPARATION. It is not a competing S3 Vectors adapter: no AWS SDK, no S3 Vectors client, a fake sink only. Dependency tracked. |
| D3 | No published provider/fingerprint configuration contract. | rag-local example with non-executable placeholders; request to domain-engineer recorded as a dependency, not executed. No core change in P8-L1 (avoids conflicts with Phase 6/7 worktrees on the same baseline). |
| D4 | `StableIds.chunkId` includes the text hash, so it identifies a content revision, not a logical document. | Logical document identity is defined locally without the text hash; `chk1` may be carried as the content-revision ID. Recorded for domain-engineer review. |
| D5 | Independent test-engineer tests need Test-classpath wiring for rag/storage. | Structural `build-engineer` order (mirrors the hadoop precedent) before test-engineer runs. |
| D6 | The S3 Vectors limits in Phase 7 record 003 are from an uncommitted record. | Used only as reference data for local fake validation limits, labeled as such, not as a contract. |

## 6. Baseline health

`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` in the Phase 8 worktree before any
specialist edit. Output: `gates/baseline-check/check.out.txt`; exit status:
`gates/baseline-check/check.exit`; timing: `gates/baseline-check/check.meta.txt`.
Result: see section 7.

## 7. Baseline check result

Observed 2026-11-13T04:24:03Z, before any specialist edit. Exit status `0` (`check.exit`).
Wall time 2026-11-13T03:42:04Z to 04:24:03Z (about 42 minutes; the `check` step itself 1,677 s).
`check.out.txt` SHA-256 `ea7c1c29f7912ee0d17b6169f609f0f47f84dd9dde0d9bd340f2562aaf4d2912`.

```text
[info] markTestRun: contractTests ran 912 tests: Passed
[info] markTestRun: core ran 1737 tests: Passed
[info] markTestRun: core212 ran 1737 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 1980 tests: Passed
[info] markTestRun: rag ran 0 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 97 tests: Passed
[info] markTestRun: storage ran 0 tests: Passed
[success] Total time: 1677 s (0:27:57.0), completed Nov 12, 2026, 10:24:03 PM
```

Baseline is green. `storage` and `rag` run 0 tests at the baseline, so every later storage/rag test
count is attributable to P8-L1. The marker `.claude/.last-test-run` in this worktree was written by
`markTestRun` (generated, not hand-edited). Worktree status after the run: only the six P8-L1
record and gate files under `docs/agent-runs/phase-08/p8-l1/` are untracked.
