# Record 005 — Worktree-session preflight, evidence integrity and completed missed requirements (orchestrator)

- Author: main orchestrator session launched in `/home/namkhanh/ScholarChain-phase14`, 2026-11-14 (session named "ScholarChain-Phase14").
- Authority: continuation order WO-P14-D1/T1/CR1 (received in this session's first user message; local preparation and read-only design comparison only).
- This record holds no human acceptance, approval or authorization. Actual deployment: PENDING.

## 1. Checkpoint (observed)

| Check | Result |
|---|---|
| `pwd` / `git rev-parse --show-toplevel` | `/home/namkhanh/ScholarChain-phase14` / `/home/namkhanh/ScholarChain-phase14` |
| `git branch --show-current` | `phase14/deployment-local` |
| `git rev-parse HEAD` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (equals the expected historical baseline) |
| `git status --porcelain=v1 -uall` | 24 lines, all `??`, all under `docs/agent-runs/phase-14/p14-local-01/` (records 000-004, `sources/MANIFEST.sha256`, 7 P10 copies, 10 P7 copies). No tracked modification |
| `git diff --cached --name-only` | empty (empty index) |
| `git worktree list` | 11 entries; the 10 of record 001 §1.1 plus this worktree. `phase-07-storage-local` still `1581466181be4eac23bd164497bdb3dd8c1800d6`; `phase13/automation-local` still `234cc8c…` |

**Preparation state vs. deployment requirement.** The untracked files are orchestrator evidence and are preserved; nothing was staged, deleted or stashed. This preparation state is NOT the clean reviewed source tree a future deployment requires (deploy-engineer law "Refuse a dirty working tree"); a future deployment needs its own reviewed commit and clean-tree evidence.

## 2. Evidence integrity (full hashes)

### 2.1 Source manifest

- `sha256sum MANIFEST.sha256` = `75e85735711219c3068e536fc80bae522fbac70438743b68f0df63880189dbde` (equals record 002 §2).
- `sha256sum -c MANIFEST.sha256` (run in `sources/`): 17 OK, exit 0. No file under `sources/` is missing from the manifest.

### 2.2 Copied-source provenance (full Git blob IDs, `git hash-object --no-filters` vs `git rev-parse <commit>:<path>`)

Commits resolve locally: `1581466181be4eac23bd164497bdb3dd8c1800d6` (commit), `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` (commit).

| Copy | Source path at commit | Full blob | Result |
|---|---|---|---|
| `p7-1581466/IndexBinding.scala.txt` | `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala` @1581466 | `e1abb1e3ed71502f6d163b7945336136a24ac503` | OK |
| `p7-1581466/GuardedRun.scala.txt` | `…/storage/replay/GuardedRun.scala` @1581466 | `14dabc53589a8d67ee655c24f840f6280af51ec9` | OK |
| `p7-1581466/PreWriteGuard.scala.txt` | `…/storage/replay/PreWriteGuard.scala` @1581466 | `e6e0b53d644a22357d66c0c5e94b332d21947d2a` | OK |
| `p7-1581466/VectorLoader.scala.txt` | `…/storage/vectors/VectorLoader.scala` @1581466 | `57f7b9ec9010d4ac4e758f88c75f2699a03f2d1f` | OK |
| `p7-1581466/ObjectStore.scala.txt` | `…/storage/s3/ObjectStore.scala` @1581466 | `f77e1f318ce874510b95c02eb1dc674fff1a32a1` | OK |
| `p7-1581466/VectorStore.scala.txt` | `…/storage/vectors/VectorStore.scala` @1581466 | `b94e3cd3701e4cdf639affde233870f58a1c4d0b` | OK |
| `p7-1581466/051-wo-7c-4-acceptance-and-commit.md.txt` | `docs/agent-runs/phase-07/phase-7c/051-wo-7c-4-acceptance-and-commit.md` @1581466 | `aec1a8b653a15772681899f69bbc9456a26f165b` | OK |
| `p10-632801a/error.json` | `modules/services/src/test/resources/p10-examples/error.json` @632801a | `55d19700472402c100ebc249c208fa6965085051` | OK |
| `p10-632801a/evidence.json` | `…/p10-examples/evidence.json` | `04b34a02cdbd6f6518d62486a6566552671588e8` | OK |
| `p10-632801a/explain.json` | `…/p10-examples/explain.json` | `f9d690a71e6f31bf088359ebd679eef11da967e4` | OK |
| `p10-632801a/query-request.json` | `…/p10-examples/query-request.json` | `f599ef958fcb78f251f81f8423ca141b1af63ee4` | OK |
| `p10-632801a/query-response-sync.json` | `…/p10-examples/query-response-sync.json` | `d5aa94b7cb44ba8e3d2d47062901d6e7129757f9` | OK |
| `p10-632801a/ready.json` | `…/p10-examples/ready.json` | `b5906cddf81d4dc544ceca05a594242365f314b5` | OK |
| `p10-632801a/027-handoff-and-phase12-13-contract.md.txt` | `docs/agent-runs/phase-10/p10-l1/027-handoff-and-phase12-13-contract.md` @632801a | `0f86c61a3150616f2cb24d45573a795d0f484597` | OK |

- My first attempt at the 027 check globbed two `027-` files (P9 and P10) and reported a spurious DIFF caused by the bad path. It was re-run with the exact P10 path → OK. Recorded for transparency.
- `STORAGE.md-L1925-2093.txt`: `git show 1581466…:modules/storage/STORAGE.md | sed -n 1925,2093p | sha256sum` = `fdd4be2b2b6610be94ea80acae84bae1ec3b57733d25d340a81847fa423f3792`, equal to the copy.
- `committed-gate-exits.txt`: `gates/check-7c4/check.exit` = `0` and `gates/S10/storage-test.exit` = `0` at the pin (read with `git show`; historical, not re-run).
- `test-name-index.txt`: derived (54 lines of test names); names only, no assertion evidence.
- Summary: 14 full-blob copies OK, 1 line-range excerpt byte-identical, 2 derived files consistent. 0 mismatches.

### 2.3 Records 000-004 (first observation in this session)

Record 004 says the originating session returned these hashes in its report; that report is not available to this session, so these are first-observed values, not a verification against earlier ones.

| Record | SHA-256 |
|---|---|
| 000-work-order.md | `708a1d69152e842583e2779a97c5599806428f3fefef0729d019461969d8ab55` |
| 001-checkpoint-and-preflight.md | `fc113dbc32bd9e176736b083d09711a95f9ae558dec60a6e806478e7ebd88523` |
| 002-p7-pinned-inspection-and-source-pack.md | `8489ea1fc2009f8804240e55e8daad167954921e46badb8e07be01f1bf1ec147` |
| 003-dependency-register.md | `c14dccdec9e593fabed15b770bf11cd8802664740bf5dd0c254af494f2575eeb` |
| 004-continuation-handoff.md | `71d9dd446e85a77c82a73293431a610da8f160b6bab705d64102d31ac820e6dc` |

## 3. Previously missed requirements, now completed

| Requirement | Result |
|---|---|
| Read the complete assignment | `/home/namkhanh/cs441-reference/course-project/README.md` read in full, L1-3290, in this session. Repo `a139f4a5bbd1a4b434bc017454526fd2482836a4`, clean (0 status lines); blob `d90b6665bda34378843fc689a60359a92d04a5c4`; SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`; 160,436 bytes. Closes record 001 §3.1's declared gap. |
| AGENTS.md (including inherited) | None applies. Checked `/`, `/home`, `/home/namkhanh`, the worktree root, `cs441-reference`, `course-project`, tracked files (`git ls-files`), `~/.codex/AGENTS.md`, `~/.config/AGENTS.md`. The only match anywhere under `cs441-reference` is the lowercase `agent-tutorial/docs/agents.md`, a tutorial file outside every ancestor path of this worktree. |
| Worktree `CLAUDE.md`, `docs/agents.md`, role files | Loaded as session context from `/home/namkhanh/ScholarChain-phase14/` and read: `.claude/agents/{deploy-engineer,test-engineer,code-reviewer,infra-engineer}.md`, `.claude/commands/{deploy,rollback}.md`, `.claude/settings.json`. Tracked files are unmodified relative to `234cc8c` (status shows no tracked change). |
| Hook / project-root behavior | `settings.json` launches every hook as `"$CLAUDE_PROJECT_DIR"/.claude/hooks/…`. The guard blocks every matched tool call (Read, Grep, Glob, Bash, Edit, Write) when `CLAUDE_PROJECT_DIR` is unset or not absolute (`guard-dangerous.sh` L67-75); all of this session's Read and Bash calls passed, so it was set and absolute. The session's project root is this worktree (its `CLAUDE.md` was the one loaded). Live confirmation of the subagent write anchor = deploy-engineer's first write under `reports/deployments/**` (outside-project writes by subagents are blocked, L313-315); see record 006. `verify-tests-ran.sh` treats only `project/*`, `*.scala`, `*.sbt` as relevant, so Markdown-only work does not require a fresh sbt marker. |

## 4. Material spec points for this phase (from the full README read)

- Phase 14 (L1956-1998): deploy-engineer deploys the exact approved commit and plan; bounded stabilization timeout; verify image digests and task revisions; run `smoke-test.sh`; approved rollback policy on failure; no destructive data repair. Gate: healthy and ready services, digests match commit, evidence-backed smoke, no critical alarm, archived report. None is attempted here.
- Phase evidence layout (L761, L2786-2806): `docs/agent-runs/phase-NN/` with prompt, agent report, review/test reports, human gate, repair records, commit. These records are pre-acceptance working evidence; `human-gate.md` and `commit.txt` are not created because no human decision or commit exists.
- Rule 9 (L302) and "one fresh session per phase": satisfied by this worktree-rooted session.
- Cleanup (L3136-3152) and incident/rollback (L3111-3134) inform scenarios F and G only as tabletop.

## 5. Newer proposals observed (kept separate from accepted artifacts)

- P13: `/home/namkhanh/ScholarChain-phase13/docs/agent-runs/phase-13/p13-01/013-wo-p13-i1r4-repair-and-candidate-v2.md` (SHA-256 `285ede7438651340b267fc2b48b419b3f15cb02237136da32833ce9ad46764dc`) is a newer infra-engineer report: STATUS COMPLETE, "NEXT GATE: code-reviewer, then human acceptance". `candidate-manifest-v2.sha256` SHA-256 `48a97b0d1581f1f8deba96a0899118d90754337ee8f3cfc412c58c7b2a657117`. No P13-CR2 verdict and no human acceptance; the worktree has 13 uncommitted status lines. Only the status lines of 013 were read. No P13 script was read as approved or run.
- P7: no newer revision on `phase-07-storage-local` (still `1581466`). The comparison baseline is unchanged.
- No new P8/P12 artifacts were supplied.
- Rehearsal method therefore remains TABLETOP.

## 6. Pinned-source calibration observations (orchestrator, read-only, before delegation)

These were read in `sources/p7-1581466/` and passed to deploy-engineer as items to verify itself, not as conclusions:
- `ObjectStorePort.putIfAbsent` returns `Written(etag)` or `PreconditionFailed`; the in-memory fake returns `PreconditionFailed` when the key exists without comparing bytes (ObjectStore.scala.txt:16-30, 69-79). There is no overwrite, delete or versionId in the trait (L27-37).
- `VectorStorePort` has `createIndex`, `getIndex`, `putVectors`, `getVectors` and `queryVectors`, and no list or delete operation (VectorStore.scala.txt:33-60).
- `PreWriteGuard` strict mode reads only the planned keys through `getVectors`, and "an empty index passes" (PreWriteGuard.scala.txt:166-181). A planned key holding different content is `VECTOR_CONFLICT` (L736). It follows that keys a different release left in the same physical index are not observed.
- GuardedRun stage validation refuses a vector stage whose `releaseId` differs from the run's (GuardedRun.scala.txt:591-592). `checkRecorded` refuses a resume with a different release or different binding digests (L838-860).
- STORAGE excerpt L141-149 (E3): for a PENDING, LOADING or FAILED vector stage, a same-name recreation with identical binding bytes "is treated as restoration". P7 documents this as intended behavior. L151-158: "Stability between verification and publication depends on P12/P14 not changing the targets. Storage cannot enforce it."
