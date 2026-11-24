# Record 001 — P13-01 source, checkpoint, isolation, and ownership record

- Date: 2026-11-14 (UTC times appear in the gate logs).
- Author: orchestrator (main session, rooted at `/home/namkhanh/ScholarChain`). Every value below came from a command run in this session, unless it is marked otherwise.
- No credentials, environment values, Terraform state, or private data were read or recorded. No Phase 5 label, candidate-ID, or ballot file was opened.

## 1. Assignment source

| Item | Observed |
|---|---|
| Clone path | `/home/namkhanh/cs441-reference` |
| Clone revision | **None.** The directory is not a Git checkout (`git rev-parse HEAD` returns "not a git repository"), so the README hash below is the only identity. |
| `course-project/README.md` SHA-256 | `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695` (3289 lines) |
| Sections read | Ownership matrix (L324–352); Phase 12 (L1748–1872); Phase 13 (L1873–1955); Phase 14 (L1956–1999); error model (L2551–2579); configuration (L2629–2683); incident and rollback (L3111–3135); cleanup (L3136–3153) |
| `AGENTS.md` files | None exist in the clone or in the repository. The only file with that name in any case is `docs/agents.md`, plus `agent-tutorial/docs/agents.md` in the clone. |

## 2. Active Phase 5 checkout (preserved, not modified)

| Item | Observed |
|---|---|
| Path / toplevel | `/home/namkhanh/ScholarChain` |
| Branch | `publication/phase5-sanitized` |
| HEAD | `230422145a660b03444128554724a0e8b9c8239e` |
| Status | 178 untracked entries. No tracked modifications. Nothing staged. |
| `git status --porcelain=v1` SHA-256, before and after worktree creation | `3fd8be4f2101d350c0e1ee666832a76017ce81f01cc3fe3be7a26fee608373a1`, identical both times |
| Branch refs | Local `main` is `f8dc8b4`. `origin/main` is `2304221`. Neither was used as the P13 baseline. |

The Phase 5 tree was not stashed, reset, cleaned, switched, staged, or committed. `git worktree add` changed only `.git/worktrees/` metadata and created the new branch ref.

## 3. Worktrees (from `git worktree list --porcelain`, before P13)

| Worktree | HEAD | Branch |
|---|---|---|
| `/home/namkhanh/ScholarChain` | `2304221` | `publication/phase5-sanitized` |
| `/home/namkhanh/ScholarChain-phase06` | `49a5297` | `phase-06-local-prep` |
| `/home/namkhanh/ScholarChain-phase06-integration` | `4519e21` | `phase-06-integration-local` |
| `/home/namkhanh/ScholarChain-phase07-storage` | `aae84ab` | `phase-07-storage-local` |
| `/home/namkhanh/ScholarChain-phase08-embedding` | `3fba7b0` | `phase-08-embedding-local` |
| `/home/namkhanh/ScholarChain-phase09-rag` | `46f0428` | `phase-09-rag-local` |
| `/home/namkhanh/ScholarChain-phase10-services` | `632801a` | `phase-10-services-local` |
| `/home/namkhanh/ScholarChain-phase11-tests` | `234cc8c` | `phase-11-adversarial-local` |
| `/home/namkhanh/scholarchain-e2-c4-32b660f` | `32b660f` | detached |

No Phase 12 or Phase 13 branch, worktree, or directory existed, so nothing was inspected for reuse and nothing was overwritten.

## 4. Phase 13 isolation

| Item | Observed |
|---|---|
| Baseline | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` "docs: clarify Phase 4 report attribution" |
| Includes Phase 4 acceptance | Yes: `git merge-base --is-ancestor 6a4182d… 234cc8c…` succeeded. The parent of `234cc8c` is `6a4182d`. |
| Published | Yes: `234cc8c` is an ancestor of `origin/main` (`2304221`). |
| Command | `git worktree add -b phase13/automation-local /home/namkhanh/ScholarChain-phase13 234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Result | New branch `phase13/automation-local`, HEAD `234cc8c`, clean apart from these records and the gate logs. |
| Unpublished work merged | None. |

**Session root.** The guard anchors ownership to `CLAUDE_PROJECT_DIR` and blocks subagent writes outside it (`guard-dangerous.sh` L67–75 and L313–320). The orchestrator session that created this worktree is rooted at the Phase 5 checkout, so no subagent can write here from that session. Changing environment variables to get around this is forbidden. A new Claude Code session launched inside this worktree is therefore required; record 003 gives the launch command and handoff. Phases 10 and 11 followed the same pattern.

**Constitution loaded in this worktree.** These are the files at `234cc8c`:

| File | SHA-256 |
|---|---|
| `CLAUDE.md` | `bdbc86039b32187a7098c7491f86d8df9eff7a341dd092b9f34bc77d1a3eff73` |
| `docs/agents.md` | `356f5dfde04b89ae8271230884012e3360c332d9e72808cb878f0097fb995ea2` |
| `.claude/settings.json` | `d9488987df29b32c5f289ad9db0659ee3a6ac333048bce58ec10240b181fdf1f` |
| `.claude/hooks/guard-dangerous.sh` | `fecba950315751d079027dc70b7271aa633dd21c35d3d1a82703ba53a94f9ebb` |
| `.claude/agents/infra-engineer.md` | `5ab9804bec26e0b3f3a98f0145ecbf6144925b69dbad5d610ded6c41f19dd9f0` |
| `.claude/agents/test-engineer.md` | `4422b6a62cc329810e4c154d658b0bd64482f790992c8452a908783a96e64597` |
| `.claude/agents/build-engineer.md` | `aa2f6c639fec6faae50acf48f64ac3c650054704c7621b3aeaf969ca194a7639` |
| `.claude/agents/code-reviewer.md` | `89966ce6837f8437f78d9d197c462157a0ceb89a65fb0c1e6c8ac614b1ea1a8a` |
| `build.sbt` | `a50cd18e74671394c64fe211ce2b207bd4e22f9920e1697aa9a1641334388289` |

Between `234cc8c` and the Phase 5 HEAD `2304221`, the controlled files differ only in `docs/agents.md` (+6 lines, the Phase 5 SD-14 refinement), `.claude/agents/hadoop-engineer.md` (1 line), and `.gitignore` (+3). None of those changes concerns scripts, infra, or tests. The untracked `.claude/settings.local.json` from the Phase 5 checkout is not present here and was not copied.

## 5. Repository facts at the baseline relevant to P13

| Item | At `234cc8c` |
|---|---|
| `scripts/` | `.gitkeep` only. No script exists. |
| `infra/terraform/` | `environments/.gitkeep` and `modules/.gitkeep` only. There is no Terraform configuration, provider, backend, or output. |
| `docker/`, `.github/` | Absent. |
| `addCommandAlias check` | `;checkJdk;checkVersionMirrors;scalafmtCheckAll;scalafmtSbtCheck;checkScalaBoundary;Test/compile;markTestRun` (`markTestRun` runs `Test/executeTests` on every project and requires a nonzero count on `core`, `core212`, `hadoop`, `sparkAnalytics`, and `contractTests`) |
| `addCommandAlias packageJobs` | `;checkJdk;checkVersionMirrors;checkScalaBoundary;hadoop/assembly;sparkAnalytics/assembly` |
| `addCommandAlias dockerLocal` | `;checkJdk;services/dockerPreflight;services/Docker/publishLocal`. `dockerPreflight` fails with "services has no single main class" while `services` has no `Compile / mainClass`. At `234cc8c` it has no main source (its only file is `.gitkeep`). |
| Job artifacts | `hadoop` (Scala 3, depends on `core`) and `sparkAnalytics` (Scala 2.12, depends on `core212`, excludes the Scala library and Spark) both use `jobArtifact`. |
| Not covered by `sbt check` | Constitution validation (`.claude/hooks/validate-agent-files.sh`), guard regressions (`.claude/hooks/test-guard.sh`), JSON parse of `.claude/settings.json` and `.mcp.json`, shell syntax, Terraform, and security scans. These are candidates for `scripts/check.sh`. |

## 6. Local tools (observed; nothing installed or upgraded)

| Tool | Status |
|---|---|
| git | 2.43.0 |
| bash | 5.2.21 |
| java (default) | OpenJDK 21.0.13. `sbt check` requires JDK 17 (`checkJdk`), so it runs with `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. |
| JDK 17 | present at `/usr/lib/jvm/java-17-openjdk-amd64` |
| sbt | present; `sbt.version=1.13.1` |
| terraform | 1.11.1. It has nothing to validate at the baseline. |
| python3 | 3.12.3 |
| jq | 1.5, a snap package. It is old, so scripts should not depend on newer jq features or should use `python3` for JSON. |
| sha256sum, timeout | GNU coreutils 9.4 |
| docker | Windows Docker Desktop CLI shim. Not invoked. |
| aws | present at `/usr/local/bin/aws`. **Not invoked.** |
| shellcheck, shfmt, bats, tflint, checkov, tfsec, trivy, gitleaks, hadolint, yq | **MISSING** |

## 7. Ownership: files P13 will author

| Owner | Paths | Notes |
|---|---|---|
| `infra-engineer` | `scripts/lib/common.sh` (shared helper), `scripts/check.sh`, `scripts/package.sh`, `scripts/plan.sh`, `scripts/deploy.sh`, `scripts/rollback.sh`, `scripts/smoke-test.sh`, `scripts/run-bounded-pipeline.sh`, `scripts/run-experiment.sh`, `scripts/archive-evidence.sh`, `scripts/cleanup.sh` | P13 authors the canonical copies of the six scripts that Phase 12 also lists, so no competing implementation exists. No Terraform under `infra/terraform/**` is authored in P13 (Phase 12). |
| `test-engineer` | `tests/scripts/**`: harness, stub `terraform`/`aws`/`docker`/`sbt`, loopback smoke fixture, and fixture manifests labeled `LOCAL_FIXTURE` | Not wired into sbt unless `build-engineer` is asked to wire it. `scripts/check.sh` calls the harness. |
| `build-engineer` | Only on a demonstrated gap, such as a machine-readable list of job-artifact paths. | Each gap gets its own work order and states the build variant (`core` Scala 3 or `core212` Scala 2.12) and the compatibility requirement. |
| `code-reviewer` | none (read-only) | The orchestrator stores its verdict. |
| orchestrator | `docs/agent-runs/phase-13/p13-01/**` | Human-owned evidence. |

Not authored in P13: Terraform resources and outputs (Phase 12, `infra-engineer`); service main class and image (`service-engineer`/`build-engineer`); approved experiment manifests (`experiment-engineer` plus human approval); approval records (human).

## 8. Guard facts that constrain P13 execution

Read from `guard-dangerous.sh` at `234cc8c`; these are not assumptions.

- **G-1.** Running `scripts/deploy.sh` or `scripts/run-bounded-pipeline.sh` is blocked for every caller except `deploy-engineer`, the main session included (L250–252, rule at L251).
- **G-2.** Running `scripts/rollback.sh` is blocked for every caller except `deploy-engineer` and `incident-responder` (L247–249, rule at L248).
- **G-3.** Running `scripts/cleanup.sh` is blocked for every caller, the main session included. It needs a human invocation (L243).
- **G-4.** The match (`SCRIPT` at L192) covers only execution: a script path at the start of a command, after a separator, or right after `bash`/`sh`. `bash -n scripts/cleanup.sh` and `shellcheck scripts/*.sh` are therefore allowed.
- **G-5.** `deploy-engineer` may run only one plain command at a time from its approved list (`deploy`, `smoke-test`, `rollback`, `run-bounded-pipeline`, `archive-evidence`), with no environment prefixes or quoting (`operator_ok` L290, `check_operator` L302–311). By its role it acts only after human approval.
- **G-6.** The guard does not inspect inner commands, so a test harness that invokes `deploy.sh`, `rollback.sh`, or `cleanup.sh` against stubs is not matched. Running such a harness would get around the operator-only rules by indirection, and the conventions forbid getting around a guard. It therefore waits for an explicit human decision (record 003, HD-1).
