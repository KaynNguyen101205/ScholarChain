# Record 001 — Checkpoint, preflight, rule comparison and isolation (orchestrator)

- Author: main orchestrator session, 2026-11-14. This record contains facts observed by that session only.
- The session's project root is `/home/namkhanh/ScholarChain`, which is the active Phase 5 checkout. It is not this worktree.
- This record holds no human acceptance, approval or authorization.

## 1. Phase 5 checkout preflight (read-only, `/home/namkhanh/ScholarChain`)

| Command | Exit | Output |
|---|---|---|
| `git rev-parse --show-toplevel` | 0 | `/home/namkhanh/ScholarChain` |
| `git branch --show-current` | 0 | `publication/phase5-sanitized` |
| `git rev-parse HEAD` | 0 | `230422145a660b03444128554724a0e8b9c8239e` |
| `git status --porcelain=v1` | 0 | 178 lines, all `??` (untracked). Saved to the session scratchpad as `p5-status-before.txt`, SHA-256 `3fd8be4f2101d350c0e1ee666832a76017ce81f01cc3fe3be7a26fee608373a1` |
| `git diff --stat` | 0 | empty |
| `git diff --cached --stat` | 0 | empty |
| `git worktree list --porcelain` | 0 | 10 worktrees (§1.1) |

Nothing in the Phase 5 checkout was branch-switched, stashed, reset, cleaned, staged, committed or merged. The only shared-repository writes were the new branch ref `phase14/deployment-local` and the worktree metadata from `git worktree add` (§4). No Phase 5 label, pair ID, ballot or return file was opened.

### 1.1 Worktrees before isolation

| Path | HEAD | Branch |
|---|---|---|
| `/home/namkhanh/ScholarChain` | `2304221…` | `publication/phase5-sanitized` |
| `/home/namkhanh/ScholarChain-phase06` | `49a5297…` | `phase-06-local-prep` |
| `/home/namkhanh/ScholarChain-phase06-integration` | `4519e21…` | `phase-06-integration-local` |
| `/home/namkhanh/ScholarChain-phase07-storage` | `1581466…` | `phase-07-storage-local` |
| `/home/namkhanh/ScholarChain-phase08-embedding` | `3fba7b0…` | `phase-08-embedding-local` |
| `/home/namkhanh/ScholarChain-phase09-rag` | `46f0428…` | `phase-09-rag-local` |
| `/home/namkhanh/ScholarChain-phase10-services` | `632801a…` | `phase-10-services-local` |
| `/home/namkhanh/ScholarChain-phase11-tests` | `74e1626…` | `phase-11-adversarial-local` |
| `/home/namkhanh/ScholarChain-phase13` | `234cc8c…` | `phase13/automation-local` |
| `/home/namkhanh/scholarchain-e2-c4-32b660f` | `32b660f…` | detached |

No Phase 14 checkout existed.

## 2. Historical anchors

| Anchor | Resolves | Commit date and subject |
|---|---|---|
| `6a4182d921fed1d625607a66621ff443b14a51db` | commit | 2026-11-08T08:18:56-06:00 "phase-04: add integrated Phase 4 report and local closure work" |
| `234cc8ccafaa29a6a35791bcc91c0465b687d8df` | commit | 2026-11-08T09:43:26-06:00 "docs: clarify Phase 4 report attribution" |
| `1581466181be4eac23bd164497bdb3dd8c1800d6` (P7 pin) | commit | 2026-11-14T10:17:56-06:00 "phase-07 storage-engineer: require provisioned release targets" |

Ancestry was checked with `git merge-base --is-ancestor`, and every check exited 0:
- `6a4182d` is an ancestor of `234cc8c`.
- `234cc8c` is an ancestor of the Phase 5 HEAD `2304221`.
- `234cc8c` is an ancestor of `1581466`, `3fba7b0`, `46f0428`, `632801a`, `74e1626`, `49a5297` and `4519e21`.

No remote was consulted.

## 3. Documents read and rule comparison

### 3.1 Course specification

- **Location:** `/home/namkhanh/cs441-reference/course-project/README.md`. Its Git repository is `course-project/`; the parent `cs441-reference` is not a repository.
- **Revision:** `a139f4a5bbd1a4b434bc017454526fd2482836a4`, 2026-09-14 "changed the research question and updated some requirements". The working tree is clean.
- **README:** blob `d90b6665bda34378843fc689a60359a92d04a5c4`, SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`, 3,289 lines.
- **Read in full:**
  - control model, human responsibilities and authority matrix (L279-406);
  - Phases 12-15 (L1748-2070);
  - S3 Vectors design (L2295-2327);
  - observability, security and cost controls (L2684-2758);
  - incident/rollback and cleanup requirements (L3111-3153).
- **Headings only (body not read):** the other sections, including the module phases 0-11 and the REST contract (L2388-2580). **The order's "read completely" requirement is therefore NOT fully met for the README.** That is a declared gap, not a claim.

### 3.2 Other files

- **AGENTS.md:** no `AGENTS.md` file was searched for. The broad `find` was the rejected tool call. **Status: NOT CHECKED.** No AGENTS.md path appears in CLAUDE.md or docs/agents.md.
- **Read in full:**
  - `CLAUDE.md` and `docs/agents.md` (session context);
  - `.claude/agents/{deploy-engineer,infra-engineer,test-engineer,code-reviewer}.md`;
  - `.claude/commands/{deploy,rollback}.md`.
- **`.claude/hooks/guard-dangerous.sh`:** only the lines matching ownership, project-root and operator-script patterns were read (§3.4).

### 3.3 Material differences between the local rules and this order

| # | Local rule | Order | Resolution |
|---|---|---|---|
| R-1 | `deploy-engineer` "Use only after a human approves the commit, plan, and environment"; procedure step 1 "Confirm approvals and a clean tree" | Local records and rehearsal only, with no approval | Work order WO-P14-D1 (record 004) must state that the live prerequisites are NOT met and that no approved script runs. The agent writes `reports/deployments/**` only. |
| R-2 | The guard blocks subagent writes outside `CLAUDE_PROJECT_DIR` (`guard-dangerous.sh:313-315`) | Isolated worktree; subagents work there | Subagent routing must happen in a session **launched in** `/home/namkhanh/ScholarChain-phase14`. This session cannot route deploy-engineer, test-engineer or code-reviewer work into the worktree. Same precedent as P13-01 record 003. |
| R-3 | `deploy-engineer` Bash is limited to the 5 named scripts and the read-only Git forms (`docs/agents.md`, Operator command forms) | Rehearsal must not use wrappers or mocks | At baseline `234cc8c`, `scripts/` holds no script, so deploy-engineer can execute nothing except read-only Git. The rehearsal is TABLETOP (Read/Write). |
| R-4 | `code-reviewer` has no Bash; the orchestrator supplies diffs | Same | Unchanged. |
| R-5 | test-engineer writes only `tests/**`; the order forbids implementation-mirroring tests for Markdown | Independent verification | Independent verification is a read-only consistency check returned as a report (record 004, WO-P14-T1). It needs no new test file. |
| R-6 | Course rule 9: one phase, one fresh orchestrator session | This session is rooted in Phase 5 | Same as R-2. |

### 3.4 Applicable hooks and restrictions (secrets not read)

- **`guard-dangerous.sh`:**
  - ownership `owns()`: `deploy-engineer` writes `reports/deployments/*` (L99), and `infra-engineer` writes `infra/terraform/*`, `scripts/*` and `.github/workflows/*` (L98);
  - operator script allowlist for deploy-engineer: `deploy|smoke-test|rollback|run-bounded-pipeline|archive-evidence` (L305);
  - `rollback.sh` only by deploy-engineer or incident-responder (L247-248);
  - `deploy.sh` and `run-bounded-pipeline.sh` only by deploy-engineer (L250-251);
  - `terraform apply|destroy` blocked (L219);
  - outside-project writes blocked for subagents (L313-315).
- **Other hooks:** `verify-tests-ran.sh` (Stop marker), `format-scala.sh` (no Scala is written in this phase).

### 3.5 Constitutional drift between the worktree baseline and the files read here

Command: `git diff --stat 234cc8c 2304221 -- CLAUDE.md docs/agents.md .claude .mcp.json`.
- Only `.claude/agents/hadoop-engineer.md` (1 line) and `docs/agents.md` (+6 Phase 5 entity-resolution refinements) differ.
- `guard-dangerous.sh` and the deploy, infra, test and reviewer role files are identical. A session in the worktree therefore runs under the same Phase 14-relevant rules.

## 4. Isolation

- **Command:** `git worktree add -b phase14/deployment-local /home/namkhanh/ScholarChain-phase14 234cc8ccafaa29a6a35791bcc91c0465b687d8df`, exit 0.
- **Result:** HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, branch `phase14/deployment-local`. `git status --porcelain=v1` gave 0 lines, so the tree was clean before any record was written.
- **Baseline content:**
  - `scripts/` is empty;
  - `infra/terraform/{environments,modules}` hold only `.gitkeep`;
  - `reports/` holds `dependencies/` and `experiments/`, with no `deployments/`;
  - no `modules/services` implementation is present.
- **Later integration is absent from this baseline:** P6 to P11, the P7 pin, the P13 working tree and the Phase 5 work after `234cc8c` are not merged. They are referenced read-only through Git objects or source copies (record 002).
- **Fixture-only preparation:** this baseline supports historical fixture-only preparation, not integrated execution.
