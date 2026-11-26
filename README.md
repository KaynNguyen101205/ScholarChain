# ScholarChain

CS 441 course project (AWS cloud computing, Hadoop/Spark, Graph-RAG, Terraform, agentic software engineering).

**Status as of 2026-11-24: not a complete submission.** This README describes the **submission tree**: local branch `submission-prep` (worktree `/home/namkhanh/ScholarChain-submission`, HEAD `97fa36d` (pre-rewrite hash `87010da`) when read, clean tree; line numbers cited in this README and in the linked evidence files were measured at `97fa36d` (pre-rewrite hash `87010da`), and the earlier ancestor `b463ab3` (pre-rewrite hash `f695d0c`) differs only by a scalafmt-only test fix in `ChildProcess.scala`). Composition and exclusions are in "Submission tree composition" below. AWS demonstration videos: **0 of 3 completed** (Ohio attempts O4 to O15 stopped before compute and before any EMR cluster; O15 reached ack admission and egress, reported by the orchestrator and unverified in this repository; O9, O10 and O11 were genuine AWS runs that stopped before any EMR cluster existed). **A real EMR cluster was created later in attempts O24, O27, O30 and O32 (O24 and O27 failed at bootstrap action 1, the J11 localizer; O30 and O32 were created in the stage window but post-create admission did not complete, and no job ran); O33 was blocked by a new organization service control policy that denies creating the watchdog schedule. See "EMR cluster attempts O24 and O27" and "EMR cluster attempts O28 to O33" below.** No integrated AWS data-to-answer run has succeeded. Separate local, non-AWS recordings and verified local graph runs exist (see "Final report, video, experiments"). No final tag exists and no submission composition is selected. See [docs/submission-checklist.md](docs/submission-checklist.md) for the requirement-by-requirement status and [reports/final-report.md](reports/final-report.md) for the report. Nothing here asserts instructor acceptance or a grade.

## Submission tree composition

Read from the `submission-prep` worktree on 2026-11-24. The branch is the `phase-12-terraform-local` HEAD plus the working-tree docs, evidence, `infra/emr-b2` candidate and scripts (commit `05644d0`, pre-rewrite hash `b3e9293`), plus `--no-ff` merges of `phase-06-integration-local`, `phase-07-storage-local`, `phase-08-embedding-local`, `phase-09-rag-local`, `phase-10-services-local`, `phase-11-adversarial-local`, `phase13/automation-local` and `phase14/deployment-local`, plus a scalafmt-only fix to `tests/adversarial/embedding/.../ChildProcess.scala` (`b463ab3`, pre-rewrite hash `f695d0c`). Conflicts were resolved as follows: `build.sbt` rag test directories are a union, `HadoopTestWiringSpec` is a union, and `scripts/` carries the committed phase-13 v5 versions. Nothing is pushed or tagged.

Measured by file count in that tree (not by running anything): main Scala sources `modules/storage` 47, `modules/rag` 31, `modules/services` 22, `modules/spark` 17, `modules/hadoop` 53; 454 `*Spec.scala` files and 54 Python `test_*.py` files; `prompts/runtime/` holds three prompt files; `docs/agent-runs/` holds `phase-00` to `phase-14`.

**Not included** (uncommitted work that existed only in other worktrees when the merges were made; disclosed, not hidden):

- the phase-07 `modules/storage-aws` / `storageAws` work;
- phase-13 D-30-02 freeze-2 and J11 freeze-5 `tf_root`, `j11-localization`, `emr-b2` and `r56-real` scripts (the tree holds the committed v5 scripts instead);
- uncommitted owner-accepted items in the phase 8, 9, 10 and 11 worktrees (see their worktree records).

**`sbt check` on this tree: PASS, observed, exit 0 (run on the submission worktree, not a fresh clone; the fresh-clone result is stated below). Log [/home/namkhanh/work/gates/sbt-check-submission-20261124.log](/home/namkhanh/work/gates/sbt-check-submission-20261124.log) (outside the repository): line 1 `welcome to sbt 1.13.1 (Ubuntu Java 17.0.21.1)`, line 27512 `[success] Total time: 4380 s (01:13:00.0), completed Nov 24, 2026, 6:54:49 PM CST`, line 27513 `EXIT=0`; `markTestRun` lines 27502-27510, all `Passed`: contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735. Run on the submission worktree `/home/namkhanh/ScholarChain-submission` at the tested pre-rewrite commit `6197906` = post-rewrite `a01152a`; history was later rewritten message-only (2026-11-25); the sbt check ran on tree content identical to GitHub `main` before the three index commits `5d5d39e`, `8d81f3a` and `d363618`, content identical except the six `docs/agent-runs` files edited by the rewrite. Fresh-clone `sbt check` of GitHub `main` at commit `388140b`: PASS, observed, exit 0. Log [/home/namkhanh/work/gates/sbt-check-cleanclone-388140b.log](/home/namkhanh/work/gates/sbt-check-cleanclone-388140b.log) (outside the repository), run in `/home/namkhanh/work/fresh-clone2-yvJq/repo` with JDK 17 (`java-17-openjdk-amd64`) and the command `sbt -J-Xmx6g -J-Xss4M check`; final line `[success] Total time: 2932 s (0:48:52.0), completed Nov 24, 2026, 7:54:54 PM` (Chicago time), then `EXIT=0`, with zero `*** FAILED` lines; `markTestRun`, all `Passed`: contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735. An earlier fresh-clone run at `d363618` with the default 1 GB sbt heap failed with `OutOfMemoryError` on the clean compile (log `/home/namkhanh/work/gates/sbt-check-cleanclone-d363618.log`, `EXIT=1`); a fresh clone therefore needs about 6 GB of heap via `sbt -J-Xmx6g -J-Xss4M check` (observed pass with 6g; no smaller value was tested).** For reference only, the earlier tree `phase-12-terraform-local` (before the merges) passed on 2026-11-24: contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160. That earlier result does not cover `storage`, `rag` or `services`; it is superseded for this tree by the result above.

## Identities

- Student (individual project, no teammates): Nam Khanh Nguyen, nnguy102@uic.edu. The exact university-registered spelling of the name was not checked against a registrar record by this document; the owner should confirm it before submission.
- Instructor GitHub account: `0x1DOCD00D`. Teaching assistant GitHub account: `rvarde2`. Repository access for both is a human action and is **not verified** (see the checklist).
- Repository: private GitHub repository, remote `origin`, owner `KaynNguyen101205`. Privacy and collaborator access were not checked by this document.

## Problem statement

ScholarChain links DBLP publication records to OpenAlex, Crossref and ORCID, resolves researcher identity, builds a temporal weighted coauthorship graph, and answers collaboration questions (breadth of coauthor network, connectivity and paths, bridge researchers) with evidence-backed answers. The pipeline design is Hadoop MapReduce (parsing, normalization, blocking, pair generation), Spark graph analytics, then Neptune, DynamoDB, S3 and S3 Vectors, then runtime agents and REST services. Which parts exist as source, which were exercised locally, and which were observed on AWS is in the checklist; the three are different kinds of evidence.

## Architecture and workflow summary

- Architecture: [docs/architecture.md](docs/architecture.md), [docs/data-lineage.md](docs/data-lineage.md) (draft release documents, see [docs/candidate-provenance.md](docs/candidate-provenance.md)).
- Module boundaries and ownership: [CLAUDE.md](CLAUDE.md) and [docs/agents.md](docs/agents.md). The factory has 18 subagents in [.claude/agents/](.claude/agents/), commands in [.claude/commands/](.claude/commands/), hooks in [.claude/hooks/](.claude/hooks/), settings in [.claude/settings.json](.claude/settings.json), MCP configuration in [.mcp.json](.mcp.json).
- Phase evidence (prompts, reports, gates) is under [docs/agent-runs/](docs/agent-runs/). In the submission tree the directories present are `phase-00` to `phase-14`, merged from the local phase branches. Later uncommitted worktree work is **not** included (see "Submission tree composition"). Nothing is pushed.
- Agent catalog (18 roles, with tool fences and example orchestrator instructions): [docs/P1-r2-factory-catalog-remediation-v1.md](docs/P1-r2-factory-catalog-remediation-v1.md). It is a candidate and is not ratified. The 18-row catalog table is inlined below in "Agent catalog (18 submitted subagents)": independently reviewed once, corrections C1-C9 applied, independent re-review of the corrected bytes pending.

## Required local software

Linux or WSL with Bash, Git, Python 3, JDK 17, an sbt launcher, and (only for Claude Code replay) Claude Code. The build pins versions in [project/versions.properties](project/versions.properties); `sbt` must run on the JDK named there (`checkJdk`). No AWS access is needed for the local steps below. AWS and Terraform steps need credentials that must never be placed in the repository.

## Reproducing the agentic workflow

Follow [docs/reproducing-agentic-workflow.md](docs/reproducing-agentic-workflow.md). It gives the eleven project-specific steps and one bounded exercise. It is written against the commit `987949fc7e7ef386b731359d0007ed3d64398bfe` on branch `hadoop-runner-r2-local`, not against the submission tree. It is proposed and the recipe has not been executed from a fresh clone (only `sbt check` has been, see above).

Agent-system validation (read-only, no AWS, no sbt):

```bash
bash .claude/hooks/validate-agent-files.sh
```

Replayed on 2026-11-23 and again on 2026-11-24 from the repository root on this branch: output `validate-agent-files: 18 agents, 0 finding(s)`, exit 0.

Dangerous-command probe (the stored guard cases; simulated payloads, nothing is executed against AWS or Terraform):

```bash
bash .claude/hooks/test-guard.sh
```

Replayed on 2026-11-23 and again on 2026-11-24, exit 0 both times, last line: `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0`. It takes longer than two minutes. Fixtures: `.claude/hooks/fixtures/guard-cases.tsv`. The guard's identity handling has simulated fixture coverage only (see [docs/agents.md](docs/agents.md)).

## Agent catalog (18 submitted subagents)

Status of this catalog: **independently reviewed, corrections applied, re-review pending.** An independent code-reviewer returned REQUEST_CHANGES on its first bytes; the corrected version is [docs/P1-r2-factory-catalog-remediation-v1.md](docs/P1-r2-factory-catalog-remediation-v1.md) (SHA-256 `0831ece56108d222c157cc8ee0f956e2cacb0eda15ae583e6bc8b4f1e7d8c471`, 53,516 bytes, checked with `sha256sum` and `wc -c` on 2026-11-24 after the last edit; superseded earlier pins, kept as history: `3f48155340997ba8...` at 53,347 bytes and `7df260f0b3f0cdf3...` at 53,164 bytes). It has **not** received a second independent review and is **not ratified**; nothing here claims constitutional ratification. The full catalog, with source pins, is in that file. The Prerequisites and Example orchestrator instruction columns below are copied from it (they are proposals written for that file; none was invoked), and the other columns are derived from `docs/agents.md` and `.claude/agents/*.md`. Roles are defined in [.claude/agents/](.claude/agents/); ownership is authoritative in [docs/agents.md](docs/agents.md).

Report fields. **R** (every role except factory-engineer): `STATUS: COMPLETE | BLOCKED-ON | FAILED`, `OWNER`, `WORK ORDER`, `FILES CREATED`, `FILES MODIFIED`, `COMMANDS RUN`, `TEST RESULTS`, `VALIDATION RESULTS`, `ASSUMPTIONS`, `RISKS`, `MANUAL ACTION REQUIRED`, `BLOCKED-ON OWNER`, `BLOCKED-ON EVIDENCE`, `NEXT GATE`. **F** (factory-engineer only, from its role file): Summary, Authority, Files changed, Widenings, Floor invariants, Audits (collision/orphan/one-writer), Verification, Complete diff, Open issues, Ratification.

Tool fences are copied from each role's frontmatter via the catalog. A granted tool is not an enabled MCP server or an IAM authorization: all four project MCP servers are disabled in `.claude/settings.json` until a human gate. Verification cells name the command the role's procedure uses; **the catalog ran none of them, and a listed command is not a recorded pass.**

| Subagent | Owned artifacts / restrictions | Tool fence | Verification (command or honest gate boundary) | Report fields | Prerequisites (from the catalog) | Example orchestrator instruction (from the catalog; PROPOSAL, never invoked) |
|---|---|---|---|---|---|---|
| factory-engineer | `CLAUDE.md`; `docs/agents.md`; `.claude/agents/*`; `.claude/hooks/*`; `.claude/commands/*`; `.claude/settings.json`; `.mcp.json`. Excludes the generated test marker. Never self-ratifies. | `Read, Grep, Glob, Write, Edit, Bash` | `bash .claude/hooks/validate-agent-files.sh`; `bash .claude/hooks/test-guard.sh` (relevant guard change only; simulated payloads; over two minutes). JSON, shell-syntax and executable-bit checks also required by the role. | F | Human work order and current authority matrix; existing gates/manifests; Bash, Python 3, Git, realpath. Every controlled-file change needs a diff, review and human ratification. | Use the factory-engineer agent to prepare, without applying it, the one-sentence docs/agents.md control-model wording proposal in this packet; return its full diff and authority assessment. |
| build-engineer | `build.sbt`; `project/*`; `.scalafmt.conf`; `.gitignore`; local compose files; `docker/**`. Ledger structure, new-key first values and mirrors; existing ledger values belong to dependency-updater. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt Test/compile`, then `sbt check` (role procedure). | R + module graph; version ledger inputs; Scala 3 / 2.12, Hadoop and Spark compatibility risks | Current build, approved structural work order, pinned ledger, JDK 17 and sbt; public dependency resolution/cache. Preserve core/core212 and the existing-key/mirror split. | Use the build-engineer agent to inspect the r2 check alias and report its task ordering and Scala variant boundaries without changing source or running a build. |
| domain-engineer | `modules/core/**`, shared source and tests for `core` and `core212`. ER policy semantics need an entity-resolution consult (docs/agents.md). | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`. No contract coverage is claimed by the catalog. | R + stable-ID formulas; schema versions; contract breaks and consumers | Work order, existing contracts and wire examples; JDK 17/sbt; compatibility of both Scala variants. ER consult before reviewer for affected identity/decision behavior. | Use the domain-engineer agent to review one named modules/core wire contract under both core and core212 and return its version, ID rules and affected consumers; do not change bytes. |
| dataset-engineer | `datasets/**` including `datasets/scripts/**`, samples, schemas, license records. No acquisition authorized beyond consumed orders. | `Read, Grep, Glob, Write, Edit, Bash` | `python3 -B datasets/scripts/validate_manifest.py`; `python3 -B -m unittest discover -s datasets/tests -v` (datasets/README.md). Validator exit 3 can mean structurally valid but BLOCKED sources; not an acquisition pass. | R + dataset snapshots and checksums; license questions; actual validator exit | Work order; datasets/dataset-manifest.yaml and schemas; Python 3 and dataset-test dependencies. Offline validation is distinct from authorization and acquisition; no live request is authorized here. | Use the dataset-engineer agent to inspect the four r2 dataset entries and return source, license, snapshot, checksum and validation-entrypoint evidence; do not acquire or export data. |
| hadoop-engineer | `modules/hadoop/**`, local tests, job bounds, emitted run contracts. Key and scoring semantics stay domain-owned. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`; focused: `sbt -batch -java-home "$JAVA_HOME" 'hadoop/Test/testOnly scholarchain.hadoop.DblpRecordParserSpec'` (see docs/reproducing-agentic-workflow.md). | R + mapper/reducer contracts; counters; rejected-record totals | Work order, core contracts, accepted policy, pinned sample; JDK 17/sbt and the required Hadoop classpath. EMR requires separate authorization and runtime evidence. | Use the hadoop-engineer agent to inspect `modules/hadoop/src/main/scala/scholarchain/hadoop/DblpRecordParser.scala` and `modules/hadoop/src/test/scala/scholarchain/hadoop/DblpRecordParserSpec.scala` (both exist in the submission tree) and report the parser's field-assembly contract and the existing expected-value assertions; do not run a job. |
| entity-resolution-engineer | `modules/entity-resolution/**`, especially policy semantics. Shared code is domain-owned; jobs and bounds are Hadoop-owned. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`. Gold-set evaluation is also a role requirement; the catalog supplies no evaluation invocation. | R + precision, recall, F1, coverage, unresolved rate, or explicit NOT RUN | Work order, contracts, candidate records and explicitly authorized gold/evaluation inputs; humans resolve ambiguous gold examples. No held-out labels or private pools are supplied by this packet. | Use the entity-resolution-engineer agent to review a named accepted match policy and report abstention rules, version and required evaluation inputs; do not read private labels or change code. |
| spark-engineer | `modules/spark/**`. Scala 2.12 `sparkAnalytics` uses `core212`, never `core`. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`. Known-graph tests and a sample are role requirements; no sample command is supplied by the catalog. | R + output schemas; window and metric definitions; invariant results | Work order, core contracts and accepted curated input; JDK 17/sbt; Scala 2.12 boundary. A real graph input/run must be separately pinned. | Use the spark-engineer agent to inspect the r2 Spark compatibility fixture and report the core212 dependency and known-graph assertions; do not run Spark. |
| storage-engineer | `modules/storage/**` (ports, adapters, loaders, idempotency). Not Terraform or HTTP routes. | `Read, Grep, Glob, Write, Edit, Bash, mcp__aws-docs__search_documentation, mcp__aws-docs__read_documentation` | `sbt check`. Contract tests and a bounded load test are additional role gates; a build pass does not establish a real load. | R + idempotency evidence; attempted and accepted load counts | Work order, storage/core contracts, bounded test input; JDK 17/sbt. AWS-docs MCP grant exists but is disabled until a human gate; no live storage resources/credentials are assumed. | Use the storage-engineer agent to inspect the r2 storage skeleton and identify which contract and idempotency tests actually exist; report missing implementation without creating cloud resources. |
| rag-engineer | `modules/rag/**`; `prompts/**`. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`. Retrieval and groundedness evaluation is a role requirement; no model command is supplied. | R + prompt versions; retrieval metrics; claim-support rate or NOT RUN | Work order, core/storage contracts and named retrieval/evaluation inputs; JDK 17/sbt. Model identity, endpoint/permission and dataset must be supplied by a later scoped order; none is inferred from a role file. | Use the rag-engineer agent to inspect the r2 RAG skeleton and list present query-plan and claim-verification contracts, separating implemented behavior from future work; do not invoke a model. |
| service-engineer | `modules/services/**`. No build files, Hadoop/Spark algorithms, Terraform or constitution. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`. API tests are a role requirement; no running-service proof in the catalog. | R + route table; status-code mapping | Work order and published API/core/RAG contracts; JDK 17/sbt. A runnable server/auth configuration is not inferred from the r2 skeleton. | Use the service-engineer agent to inspect the r2 services skeleton and report existing route/error contracts and missing runtime prerequisites without starting a service. |
| test-engineer | `tests/**` (including `tests/contracts/**`). No production edits and no module-local test ownership. | `Read, Grep, Glob, Write, Edit, Bash` | `sbt check`; selectors must be named by the work order. Record zero, canceled and skipped separately. | R + exact test counts; each failure and its owner | Work order, behavior/contract and owner routing; JDK 17/sbt; AWS-free fixtures unless separately approved. A failing production test is handed to its owner, not repaired by test-engineer. | Use the test-engineer agent to review one named tests/contracts fixture and identify a concrete expected-value assertion and its failure condition; return findings without editing production code or running tests. |
| code-reviewer | No authored artifacts. Returns review text; the orchestrator stores it under human-owned `docs/agent-runs/**`. | `Read, Grep, Glob` | None (Bash is forbidden). Orchestrator-supplied `sbt check` or `validate-agent-files.sh` receipts may support findings; the verdict comes from source and diff inspection. | R + VERDICT: APPROVE or REQUEST_CHANGES; each finding with severity, file/line, failure input, impact, owner | Exact source/diff pin and work order; actual command output supplied by orchestrator. Must not review its own work. No Bash, Write or Edit, including for a catalog verification field. | Use the code-reviewer agent to review this pinned catalog and wording proposal against r2; verify every row and return APPROVE or REQUEST_CHANGES with source locators. Do not edit or run commands. |
| infra-engineer | `infra/terraform/**`; `infra/emr-b2/**`; `scripts/**`; optional `.github/workflows/**`. Plans and inspects, never applies. | `Read, Grep, Glob, Write, Edit, Bash, mcp__aws-api__call_aws, mcp__terraform__search_provider_docs, mcp__terraform__get_provider_details, mcp__terraform__get_provider_capabilities, mcp__terraform__search_modules, mcp__terraform__get_module_details, mcp__terraform__search_policies, mcp__terraform__get_policy_details, mcp__aws-docs__search_documentation, mcp__aws-docs__read_documentation` | `terraform fmt -check`, `terraform validate`, `bash -n` are literal role gates; the role supplies no complete target operands or scanner. Not a runnable infrastructure recipe. No plan, apply or destroy is proposed. | R + plan checksum and summary when a plan exists; required human actions | Work order; concrete target configuration; approved read-only account/profile/Region if cloud inspection is requested; Terraform and selected scanner. Docker/uvx plus gated MCP prerequisites apply only when enabled. At r2 `987949f` top-level scripts contained only .gitkeep; in the submission tree `scripts/` now holds deploy.sh, smoke-test.sh, rollback.sh, run-bounded-pipeline.sh, archive-evidence.sh, cleanup.sh, plan.sh, check.sh, package.sh, package-binding.sh, run-experiment.sh and a `lib/` directory (listed 2026-11-24; not executed, not reviewed here). `infra/emr-b2` and `infra/terraform` both exist there. | Use the infra-engineer agent to inspect the scripts in the submission tree and the Terraform and EMR B2 roots and report what each entrypoint does and its bounds; do not plan against an account, deploy, or create resources. |
| deploy-engineer | `reports/deployments/**` only. Runs human-approved scripts only. | `Read, Grep, Glob, Write, Bash` | `git status --porcelain` checks the clean-tree prerequisite only. The five role-listed scripts (`deploy.sh`, `smoke-test.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, `archive-evidence.sh`) are present in the submission tree and unexecuted. No deployment is claimed. | R + commit, plan, account, Region, environment; smoke results; rollback; NOT RUN where applicable | Human-approved commit, plan checksum, account, Region, environment and resource bound; clean tree; approved implemented scripts. These approvals and scripts are not supplied by this packet. | Use the deploy-engineer agent to inspect the supplied deployment work order for missing approvals and report BLOCKED-ON without executing any script or changing source. |
| experiment-engineer | `experiments/**`; `load-tests/**`; `reports/experiments/**`. No production tuning. | `Read, Grep, Glob, Write, Edit, Bash` | `git status --porcelain` (clean-tree check only). The measurement command is a GAP: it must come from an approved manifest. | R + run IDs; immutable raw-result locations; costs; measurements kept apart from interpretation | Committed manifest and approved resource bounds; clean tree, source commit and snapshot; manifest-specific executable/inputs. This packet supplies no execution authorization or measurement command. | Use the experiment-engineer agent to inspect a supplied committed experiment manifest and report missing input pins, resource bounds and execution entrypoint without running a workload. |
| documentation-engineer | `README.md`; `docs/**` except `docs/agents.md`, `docs/agent-runs/**`, `docs/incidents/**`; `reports/final-report.md`; diagrams and demo documentation. | `Read, Grep, Glob, Write, Edit, Bash` | The role file states the gate as prose only: "Replay commands before documenting them" and "Replay commands and check links". No link-checker or script is defined. `validate-agent-files.sh` is a control-plane check, not this role's link check. | R + commands actually replayed; evidence links checked; unreplayed commands | Work order, pinned source and evidence; command-replay authorization and actual receipts before claiming replay. Controlled-file corrections route to factory-engineer; evidence assembly stays human/orchestrator-owned. | Use the documentation-engineer agent to prepare a README catalog insertion from this pinned candidate, retaining all NOT RUN and missing-entrypoint labels; do not edit constitutional files or claim command replay. |
| incident-responder | `docs/incidents/**` only. No schema changes, destructive repair or infrastructure authorship. | `Read, Grep, Glob, Write, Bash, mcp__aws-api__call_aws, mcp__github__list_issues, mcp__github__issue_read` | `git status --porcelain` is a read-only form, not recovery proof. `scripts/smoke-test.sh` and `scripts/rollback.sh` are role-listed and unexecuted. No recovery is claimed. | R + incident ID; timeline; root cause; recovery and data integrity; follow-up owner | Incident/evidence pins and trace/run IDs; human approval before rollback; implemented approved recovery scripts. Optional AWS/GitHub MCP inspection needs explicit enablement and read-only permissions. | Use the incident-responder agent to inspect supplied immutable incident evidence and return a timeline and owning-agent escalation; do not manufacture a fault or execute recovery. |
| dependency-updater | `reports/dependencies/**`; existing values in `project/versions.properties` via Edit only. No new keys, layout or mirrors. | `Read, Grep, Glob, Write, Edit, Bash, mcp__github__list_dependabot_alerts, mcp__github__get_dependabot_alert, mcp__github__list_global_security_advisories, mcp__github__get_global_security_advisory, mcp__github__list_releases, mcp__github__get_latest_release` | `sbt check`; vulnerability review is also required, but no scanner or fresh advisory result is supplied. A mirror change blocks for build-engineer. | R + old and new versions; advisories reviewed; mirror handoff | Work order, approved existing ledger keys and release/advisory evidence; JDK 17/sbt. Major upgrades need human approval. GitHub MCP is disabled unless explicitly enabled; use supplied pinned advisory evidence when unavailable. | Use the dependency-updater agent to inspect one named existing r2 ledger key and supplied advisory evidence, report compatibility risk and required mirror owner, and make no version change. |

Orchestration rule (docs/agents.md, topology): the main session is the orchestrator and is not a subagent; subagents do not invoke one another; all routing, including `BLOCKED-ON` reports with evidence and a named owner, passes through the orchestrator. **Current practice:** the project is run with one fresh orchestrator session per phase (the phase directories under `docs/agent-runs/` record per-phase work orders and reports). **Ratification pending:** that sentence is proposed constitutional wording (catalog, FACTORY-01), it is not in `docs/agents.md`, and it has not been ratified; this README does not edit `docs/agents.md`.

## EMR cluster attempts O24 and O27

Statement of what happened on AWS for the EMR step. Sources are orchestrator-reported attempt notes kept outside this repository (the retirement and closeout files under `/home/namkhanh/work/o24-retire/` and `/home/namkhanh/work/o27-retire/`); no raw AWS receipt for O24 or O27 is committed here, so these two attempts are **not independently verifiable from this repository**.

- **O24 (2026-11-25, Ohio):** a real EMR cluster (3 x m5.xlarge, id `j-011142436RC8CXEP923V`) was created. Bootstrap action 1 (the J11 localizer) exited 1 with `localized CODE=REFUSED REFUSAL=SYMLINK_IN_ROOT_PATH`. The cluster ended `TERMINATED_WITH_ERRORS` and the CloudFormation stack `CREATE_FAILED`.
- **O27 (2026-11-25, Ohio):** a real EMR cluster was created again and failed at the same place, bootstrap action 1 (J11 localizer).
- **O27 root cause:** EMR runs `ln -nsf /mnt/var/tmp -T /var/tmp` during node setup, so `/var/tmp` is a symlink to `/mnt/var/tmp`, and the localizer refuses a symlink in the root path. The localizer destination was under `/var/tmp`.
- **Clean-up:** after each attempt the AWS account was returned to its clean baseline (51 resource rows) by owner-run retirement applies.
- **No job ran:** no Hadoop or Spark job ran on EMR in either attempt. Every Hadoop, Spark and downstream result in this repository is local or sample-run evidence, not AWS evidence.
- Demonstrations completed on AWS remain **0 of 3**.

## EMR cluster attempts O28 to O33

Statement of what happened on AWS after O27. Sources are the orchestrator closeout files and run evidence kept **outside this repository** (HQ coordination directory and `/home/namkhanh/ScholarChain-p12-execution/`); no raw AWS receipt is committed here, so these attempts are **not independently verifiable from this repository**. Closeout SHA-256 values are given so the files can be matched if supplied. Account identifiers are omitted.

- **O28 (2026-11-26, Ohio):** the create step was refused after the stage clock cutoff. No stack and no cluster were created.
- **O29 (2026-11-26):** stopped at the preclock plan (an allow-list mismatch, reproduced offline and fixed). No AWS change.
- **O30 (2026-11-26, Ohio):** a real CloudFormation stack and EMR cluster (`j-01123082QU1I76E6SA5U`) were created inside the stage window. Post-create admission did not complete and the emergency stop failed, so the owner terminated the cluster directly and the stack and network rows were removed by owner-run, reviewed infrastructure plans. The account returned to its 51-row baseline. No workload ran. Closeout `P12-OHIO-O30-ACTUAL-LOGICAL-CLOSEOUT-01.json`, SHA-256 `fe05a5aef935c33f5ab5748bc42c86921c88df1b43afdb8ffe217c54e62d9472`, `computeCreated` true.
- **O31 (2026-11-26, Ohio):** the create step was refused before the stack was created (a clock-freshness check between the Windows recorder and the WSL clock). No cluster was created. Closeout SHA-256 `00b931289f04f4df3879a771489de5a299012e95214901458a03841621a916ee`, `computeCreated` false.
- **O32 (2026-11-26, Ohio):** a real stack (`scholarchain-b2-ohio-o32-20261126-01`, `CREATE_COMPLETE`) and cluster (`j-01268833T9V6ZHCCCJAG`, 3 x m5.xlarge) were created at 08:26:52Z, inside the stage window. The cluster was ready at 08:32:21Z and was terminated by the owner at about 08:37Z (`TERMINATED` 08:39:14Z). Post-create admission did not complete, because the create route never wrote the host receipt file that the admission step requires (a defect found in this attempt; the repair exists only as an offline driver patch that has not run live), so no workload was permitted and none ran. The account returned to its 51-row baseline (state serial 147). Closeout SHA-256 `e983c4944c1634683a1a7a4f8cb3069d504143d292a61e3b0313c8173f43915a`, `computeCreated` true, actual bill not measured.
- **O33 (2026-11-26, Ohio):** stopped at the watchdog ARM stage. Creating the EventBridge Scheduler schedule was denied (HTTP 403, `AccessDeniedException`) by an **explicit deny in an AWS Organizations service control policy** (`arn:aws:organizations::015506133409:policy/o-5q7u8gtypf/service_control_policy/p-udj9vpmu`). The same call had succeeded about three hours earlier in O32 with the same role, so the policy appears to be new; its text cannot be read from the account and its cause is not verified. The attempt did not try to bypass the policy. No stack, cluster or NAT gateway was created. The two ARM rows that had been created (a CloudWatch alarm and an IAM role policy) were removed by owner-run, reviewed infrastructure plans, and the account returned to its 51-row baseline (serial 151). The O33 closeout is a **draft awaiting owner acceptance** (`P12-OHIO-O33-ACTUAL-LOGICAL-CLOSEOUT-01.json.draft`, SHA-256 `518ac164b7ae8ae1d5fe853a756089d3e98ca70e1c23846fc19bb434d59c0eda`).
- **No job ran:** no Hadoop or Spark job ran on EMR in any attempt. Every Hadoop, Spark and downstream result in this repository is local or sample-run evidence, not AWS evidence.
- Demonstrations completed on AWS remain **0 of 3**. A separate single-run EMR demonstration that does not use any scheduler is being prepared (planned, not applied, not counted).

## Tool and version record

Declared in [project/versions.properties](project/versions.properties) (read 2026-11-24): `java=17`, `sbt=1.13.1`, `scala3=3.3.9` (a 3.3.x release), `scala212=2.12.18`, `scalafmt=3.11.5`, `hadoop=3.4.2`, `spark=3.5.8`, `scalatest=3.2.20`.

Observed in the `sbt check` log below: sbt 1.13.1 started on `Ubuntu Java 17.0.21.1`, and tests logged `java.specification.version=17`. The default `java -version` in the author's shell reported OpenJDK 21.0.13.1 on 2026-11-24, so sbt must be started with `-java-home` set to a JDK 17, as in "Build commands". Terraform v1.11.1 was observed for the format checks in "Terraform". Docker was not checked. A historical, unrelated probe recorded Claude Code 2.1.316 and claude-haiku-5-5 (see the catalog's evidence table); that is not a version lock for this project.

Tool versions observed on the author's machine on 2026-11-25 by running the commands (the machine on which the fresh-clone check below was run is stated by the orchestrator to be this one; the versions were read at write time, not from the run log):

| Tool | Command | Observed output |
|---|---|---|
| Claude Code | `claude --version` | `2.1.332 (Claude Code)` |
| AWS CLI | `aws --version` | `aws-cli/2.39.2 Python/3.14.8 Linux/6.18.33.2-microsoft-standard-WSL2 exe/x86_64.ubuntu.24` |
| Default JDK | `java -version` | `openjdk version "21.0.13.1" 2026-11-17` (OpenJDK 64-Bit Server VM, build 21.0.13.1+2-1-24.04.1-Ubuntu). The build requires JDK 17; sbt is started with a JDK 17 home. |
| sbt | `sbt --version` | prints only the launcher notice (`sbt runner (sbt-the-shell-script) ... declared using project/build.properties`); the declared version is `sbt.version=1.13.1` in `project/build.properties`. |

## Fresh-clone replay

Reported by the orchestrator, 2026-11-25: the recipe was replayed from a fresh clone of GitHub `main` at commit `82cb150`. On that clone `sbt -J-Xmx6g -J-Xss4M check` passed in 49m36s (rag 879, services 160, sparkAnalytics 567, storage 735 tests), and the autograder V1 to V4 judges were run on that clone (the V4 score sheet names commit `82cb150e1e97450593aaa360a6c337f6c0a22997`). I did not locate the sbt log for this run, so the pass, the time and the counts are the orchestrator's report and are not re-observed here. The earlier fresh-clone `sbt check` log that is on disk is for `388140b` (see the top of this README). What this does not establish: the Claude Code agent-collaboration exercise of the eleven steps below was not replayed from that clone, and the sections above and below that call it untested still apply to that exercise.

### Observed replay of the bounded exercise from a fresh clone (2026-11-26)

Observed, not reported: a fresh `git clone` of this repository whose content is git tree `a77e385d1e760d671c5709f8f7ad215f24f41ae0` (the tree of the commit just before this paragraph was added; `git rev-parse HEAD~1^{tree}` prints it once this paragraph's commit is checked out, and the commit hash itself can differ if the patch series was applied with `git am`) was made in an empty directory, and the two commands of the bounded exercise were run there. Output below is copied from the run (`2026-11-26T10:34Z`, same machine as the version table above).

| Step | Command (from the clone root) | Observed |
|---|---|---|
| 1 | `bash .claude/hooks/validate-agent-files.sh` | `validate-agent-files: 18 agents, 0 finding(s)`, exit 0 |
| 2 | `bash .claude/hooks/test-guard.sh` | `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0`, exit 0 |
| 3 | `python3 -c "import json;print(json.load(open('.claude/settings.json'))['disabledMcpjsonServers'])"` | `['github', 'aws-api', 'aws-docs', 'terraform']`: all four project MCP servers are disabled until a human enables them |
| 4 | `grep -c '^model:' .claude/agents/*.md` | `0` in every agent file: no agent pins a model, so each subagent runs on the session's model; the model is therefore a property of the Claude Code session, not of the repository |
| 5 | `terraform version` | `Terraform v1.11.1` |

Environment variable names an agent or MCP server needs (names only, no values): `GITHUB_PERSONAL_ACCESS_TOKEN` (the `github` MCP server, read-only, disabled), `SCHOLARCHAIN_AWS_READONLY_PROFILE` and `AWS_REGION` (the `aws-api` MCP server, read operations only, disabled); `.mcp.json` lists no other variable names that carry secrets. There is no `.env.example` in this repository. Not replayed in this paragraph: `sbt check` (reported in the section above) and any live AWS step (the AWS prerequisites need an operator login that a clone does not carry).

## Reproducing: the eleven project-specific steps and the bounded exercise

Full text, exact commands, source pins and work orders: [docs/reproducing-agentic-workflow.md](docs/reproducing-agentic-workflow.md). Fresh-clone execution of that recipe is **UNTESTED** (the fresh-clone `sbt check` result is separate and is a PASS at `388140b`). The eleven steps, summarized:

1. Select and identify the source: clone with authorized read access into a fresh directory, check out the exact commit, record HEAD and status.
2. Check the read boundary: only authorized material; keep private ER, gold and unrelated work out of agent reach.
3. Load project instructions and roles: read CLAUDE.md, docs/agents.md and the hooks; treat the catalog as a candidate, not approved wording; record tool versions.
4. Write the bounded work order: ask for verification of one existing spec (`DblpRecordParserSpec` in the submission tree; `DblpLocalMainSpec` exists only at r2 `987949f`), with no production edits, cloud or grader.
5. Separate responsibilities: the orchestrator routes, hadoop-engineer explains the implementation, test-engineer assesses assertions read-only, code-reviewer checks bytes and receipts without executing.
6. Pin inputs before execution: record source and spec SHA-256 values and the commit; stop on an unexplained mismatch.
7. Prepare the local environment: JDK 17, declared build versions, dependency resolution recorded.
8. Execute the single bounded exercise: run only the one named spec after `checkJdk` and `checkVersionMirrors`, recording command, directory, timestamps, output and exit; no automatic retry.
9. Compare observations with expectations: check the actual suite summary and pins; report skipped, canceled and failed tests.
10. Review and disposition: preserve failed evidence; independent review of the receipt; owner acceptance names its scope; review APPROVE alone is not acceptance.
11. Package and hand off honestly: keep order, configuration, pins, commands, results, review and disposition together; invent no commit or approval.

Bounded exercise (agent-system checks; no AWS, no model):

```bash
bash .claude/hooks/validate-agent-files.sh
bash .claude/hooks/test-guard.sh
```

| Step | Observed by this README's author | Documented in the repository, not re-observed here |
|---|---|---|
| `validate-agent-files.sh` | Replayed 2026-11-24 from the repository root: `validate-agent-files: 18 agents, 0 finding(s)` | Same line from earlier replays (see "Reproducing the agentic workflow") |
| `test-guard.sh` | **Not replayed in this revision** | **Documented only:** `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0`, exit 0; takes over two minutes. The working tree's `.claude/hooks/guard-dangerous.sh` and fixture file are modified relative to HEAD, so these counts may not match the current fixtures. |
| `sbt check` | See "Observed `sbt check` result" below | n/a |

A fresh-clone `sbt check` PASS is observed at `388140b` (see the top of this README); no fresh-clone reproduction of the agentic-workflow recipe, public-access behavior or any AWS demo is claimed.

## Observed `sbt check` result (main repository)

Measured, from the log [/home/namkhanh/work/gates/sbt-check-final-20261124.log](/home/namkhanh/work/gates/sbt-check-final-20261124.log) (outside the repository; its last line is `EXIT=0`): `sbt check` exited 0 on the main repository (`/home/namkhanh/ScholarChain`, branch `phase-12-terraform-local`), completed 2026-11-24 5:19:46 PM CST (23:19:46Z), total time 687 s (11:27). The `markTestRun` lines, all `Passed`:

| Project | Tests |
|---|---|
| contractTests | 2218 |
| core | 2808 |
| core212 | 2808 |
| entityResolution | 160 |
| hadoop | 2404 |
| sparkAnalytics | 181 |
| rag | 0 |
| services | 0 |
| storage | 0 |

Interpretation, kept separate: there are two `sbt check` results, for two different trees. (1) Main working repository (`/home/namkhanh/ScholarChain`, `phase-12-terraform-local`), table above, total 11:27 (687 s): `rag`, `services` and `storage` ran **0 tests** there because those modules have no tests in that tree, so it gives no test evidence for them. (2) Submission tree (`/home/namkhanh/ScholarChain-submission`, tested pre-rewrite commit `6197906` = post-rewrite `a01152a`), total 1:13:00 (4380 s), log `/home/namkhanh/work/gates/sbt-check-submission-20261124.log` lines 27502-27513: `rag` 879, `services` 160, `storage` 735 tests, all `Passed`, plus contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, sparkAnalytics 567. The submission-tree result is the one that covers the merged submission code; neither is a fresh-clone run; the separate fresh-clone result at `388140b` (2932 s, exit 0, same nine project counts as the submission tree) is recorded at the top of this README and in the result paragraph below. Hadoop shows 2404 here against 2402 in the earlier pre-merge run recorded above; the difference of +2 is an **inference**, not a measured attribution: the log [/home/namkhanh/work/gates/sbt-check-final-20261124.log](/home/namkhanh/work/gates/sbt-check-final-20261124.log) (outside this repository) lists two `PipelineJobsSpec` tests at lines 52578-52579 ("teams of 1, 2, 3, 4 and 6 give each unordered pair once: no self, canonical" and "a work repeated three times with equal content gives its pairs once"), and `git diff` of the main working tree shows both added in `modules/hadoop/src/test/scala/scholarchain/hadoop/PipelineJobsSpec.scala`, which would account for 2404 - 2402. The earlier run's log was not re-read for this.

## Secret-looking test fixtures

Static scanners flag a few strings in this repository. They are synthetic test fixtures, not credentials. Files found by searching the working tree on 2026-11-24 (excluding `docs/agent-runs/` and build output):

- `AKIAIOSFODNN7EXAMPLE` is the well-known fake access key id from AWS documentation. A `grep -rl` over `modules/`, `datasets/` and `tests/` on 2026-11-24 found it in exactly these source files (a copy of the `.conf` also exists as build output under `modules/core/target/` and is not source): [ConfigLoaderSpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala) (line 503), [ConfigComponentSpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigComponentSpec.scala), [ConfigDottedKeySpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigDottedKeySpec.scala) (line 103), [ConfigSecretsSpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala) and [secret-looking-v1.example.conf](modules/core/src/test/resources/config/secret-looking-v1.example.conf). The `.conf` header says the AWS-shaped strings "are the well-known FAKE examples from the AWS documentation, not real credentials."
- Other scanner-sensitive synthetic strings in the same fixtures: the PEM header `-----BEGIN PRIVATE KEY-----` (conf line 84; ConfigSecretsSpec line 15), the AWS-documentation fake secret key `wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY` (conf line 52; ConfigLoaderSpec line 504; ConfigSecretsSpec lines 14, 21 and 195), and the URL with embedded credentials `https://user:hunter2@api.example.invalid/v0` (conf line 45; ConfigSecretsSpec lines 16 and 24). The `.invalid` host cannot resolve, and `hunter2` is a placeholder password. Line numbers are from the 2026-11-24 grep of `modules/core/src/test`.
- These are synthetic test inputs for the secret-detection and masking tests, not credentials. [ConfigSecretsSpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala) is the spec that exercises them (for example line 195 asserts `SecretHeuristics.valueShape` recognises the fake secret key); the loader, component and dotted-key specs reuse the fake key id. Which individual assertions check masking or non-echo was **not** audited line by line here.
- `MASKED-RUN-ID` is a masking token, not a secret: [GraphExportIndependentOracle.scala](tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphExportIndependentOracle.scala) line 32 and [expected_graph_export.py](tests/adversarial/hadoop/tools/expected_graph_export.py) line 73, plus graph-export fixtures under `tests/contracts/` and `modules/spark/src/test/resources/`.
- `os.urandom` at [datasets/scripts/acquire_dblp.py](datasets/scripts/acquire_dblp.py) line 479 is a default random-byte source parameter, not an embedded token.
- JWT-shaped test strings. Both are synthetic fixtures for tests asserting that secret-shaped values are refused without being echoed. [ConfigSecretsSpec.scala](modules/core/src/test/scala/scholarchain/config/ConfigSecretsSpec.scala) line 17 holds one that decodes (base64url) to header `{"alg":"HS256"}`, payload `{"sub":"example"}` and signature bytes `signature`. `ProviderConfigAdversarialSpec.scala` (`tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/`) line 119 holds one that decodes to header `{"alg":"HS256"}`, payload `{"sub":"synthetic"}` and signature bytes `syntheticsignature`. That file is **not** in the working tree of the branch this README sits on (`phase-12-terraform-local`); it was checked with `git show 33ca7b0:<path>`, where it is at line 119. It exists on the `phase-08-embedding-local` line, so this link is not given as a relative path.
- `Auth.scala` (`modules/services/src/main/scala/scholarchain/services/common/`) line 32 holds `"[A-Za-z0-9._~+/=-]{16,512}".r`, a token-format validation regular expression (the `TokenRe` value), not a secret. The file stores SHA-256 digests of bearer tokens only. Likewise it is absent from this branch's working tree and was checked with `git show 632801a:<path>`.
- External scanner reports: GitGuardian reported two "internal incidents" on earlier commits. Commit `632801a` (`Auth.scala`, "Generic High Entropy Secret") and commit `33ca7b0` (the `ProviderConfigAdversarialSpec` JWT) were both judged false positives, and both show validity "No checker". The scanner output is not stored in this repository. No real credential was found by this manual check, which was grep-based and is not a full scan.

Scope limit: a grep-based search for these patterns (only the strings named in the bullets above: the fake key id, the PEM header, the fake secret key, the credentialed URL, `MASKED-RUN-ID` and `os.urandom`), not a full secret-scanner run. Per project rules, real secrets come only from AWS Secrets Manager or approved placeholders such as `.env.example`.

## Commit history and evidence path legend

How the merges were composed: history was rewritten once, message-only, on 2026-11-25 (00:xxZ): the owner force-pushed GitHub `main` and two side branches after removing `Claude-Session: <url>` trailers from 39 commit messages and the same URL lines from 6 `docs/agent-runs` files (9 lines removed, 1 line edited in `phase-08/p8-l1/057-commit-handoff.md`). Trees are otherwise identical, and every commit hash changed (for example `6197906` -> `a01152a`, `87010da` -> `97fa36d`, `f695d0c` -> `b463ab3`, `918a4ef` -> `e52de44`, `b3e9293` -> `05644d0`). Three documentation commits were added afterwards: `5d5d39e`, `8d81f3a` and `d363618` (GitHub `main` tip). Commit hashes cited in older `docs/agent-runs` records are pre-rewrite hashes and are historical. Many commits do not name a phase in their message. The `submission-prep` branch was assembled by `--no-ff` merges of the per-phase local branches (see "Submission tree composition"), so the phase of a change is best found from the merged branch name and the matching directory under `docs/agent-runs/`, not from commit subjects alone. An autograder baseline counted 88 of 157 commits naming a phase, with phases 02, 08, 09 and 10 never named (not re-measured here).

Path legend for phase reports 03 to 06. Some of their claimed paths use evidence-relative shorthand. Historical reports are not edited. The expansion below comes from the autograder gap analysis and was **not verified file by file** by this author:

| Shorthand in report | Reading |
|---|---|
| `E/...` (for example `E/gates/...`) | relative to that phase's evidence directory under `docs/agent-runs/phase-NN/` |
| `main/...` (for example `main/.../config/ConfigModel.scala`) | relative to a module's main Scala source root, `modules/<module>/src/main/scala/scholarchain/...` |

## Demo status (honest summary)

AWS demos completed: **0 of 3**. The O15 attempt reached ack admission and egress but not cluster creation (this line is reported by the orchestrator; no O15 record is in this repository, so it is **unverified here**). Before O24, no EMR cluster had been created (O24, O27, O30 and O32 did create one: see "EMR cluster attempts O24 and O27" and "EMR cluster attempts O28 to O33"; O33 was blocked by an organization policy before any cluster). Per-attempt detail for O4 to O11 only (O12 to O15 have no record here) is in [docs/attempt-history.md](docs/attempt-history.md) and [docs/demo-status.md](docs/demo-status.md); the AWS rows are in "Demo status" below. A local pipeline demo video and an AWS Emulator video exist; their links and hashes are in "Final report, video, experiments" and are not AWS evidence.

## Build commands

Defined as sbt aliases in [build.sbt](build.sbt): `fmt`, `check`, `packageJobs`, `dockerLocal`. Per the build header, pass the JDK explicitly:

```bash
sbt -java-home "$JAVA_HOME" check
sbt -java-home "$JAVA_HOME" fmt
sbt -java-home "$JAVA_HOME" Test/compile
sbt -java-home "$JAVA_HOME" packageJobs
```

**Result for the submission tree: PASS, observed, exit 0 (run on the submission worktree, not a fresh clone; the fresh-clone result is stated below). Log [/home/namkhanh/work/gates/sbt-check-submission-20261124.log](/home/namkhanh/work/gates/sbt-check-submission-20261124.log) (outside the repository): line 1 `welcome to sbt 1.13.1 (Ubuntu Java 17.0.21.1)`, line 27512 `[success] Total time: 4380 s (01:13:00.0), completed Nov 24, 2026, 6:54:49 PM CST`, line 27513 `EXIT=0`; `markTestRun` lines 27502-27510, all `Passed`: contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735. Run on the submission worktree `/home/namkhanh/ScholarChain-submission` at the tested pre-rewrite commit `6197906` = post-rewrite `a01152a`; history was later rewritten message-only (2026-11-25); the sbt check ran on tree content identical to GitHub `main` before the three index commits `5d5d39e`, `8d81f3a` and `d363618`, content identical except the six `docs/agent-runs` files edited by the rewrite. Fresh-clone `sbt check` of GitHub `main` at commit `388140b`: PASS, observed, exit 0. Log [/home/namkhanh/work/gates/sbt-check-cleanclone-388140b.log](/home/namkhanh/work/gates/sbt-check-cleanclone-388140b.log) (outside the repository), run in `/home/namkhanh/work/fresh-clone2-yvJq/repo` with JDK 17 (`java-17-openjdk-amd64`) and the command `sbt -J-Xmx6g -J-Xss4M check`; final line `[success] Total time: 2932 s (0:48:52.0), completed Nov 24, 2026, 7:54:54 PM` (Chicago time), then `EXIT=0`, with zero `*** FAILED` lines; `markTestRun`, all `Passed`: contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735. An earlier fresh-clone run at `d363618` with the default 1 GB sbt heap failed with `OutOfMemoryError` on the clean compile (log `/home/namkhanh/work/gates/sbt-check-cleanclone-d363618.log`, `EXIT=1`); a fresh clone therefore needs about 6 GB of heap via `sbt -J-Xmx6g -J-Xss4M check` (observed pass with 6g; no smaller value was tested).** The build in this tree defines `storage`, `rag` and `services` (each with main sources) and adds the `tests/adversarial/*` and `tests/integration/services` test directories to them. `requiredTestProjects` in `build.sbt` lists `core`, `core212`, `hadoop`, `sparkAnalytics`, `storage` and `contractTests`; the log shows `markTestRun` ran all nine projects, including `rag`, `services`, `storage` and `entityResolution`. Earlier result on the pre-merge `phase-12-terraform-local` tree, 2026-11-24, PASS: contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160 (that tree had no `storage`, `rag` or `services` sources).

## Bounded local sample

The Hadoop DBLP local runner (`scholarchain.hadoop.DblpLocalMain`, jobs J01 to J08 on a 3,513-byte public DBLP sample) is **not in the submission tree** (a search of `modules/` for it found nothing). It exists at `987949f` on `hadoop-runner-r2-local`. Its recipe and retained r2 results are in the pre-existing candidate README at `hq-coordination/p17-release-doc-candidate-r1/README.md` (outside the repository). Do not follow those commands on this branch without first checking out that commit. The sample input exists here: `datasets/samples/dblp-real/dblp-real-sample.xml`.

## AWS prerequisites

None are needed for the local steps. For any AWS step: an account and Region chosen by the operator, a read-only profile for inspection (`SCHOLARCHAIN_AWS_READONLY_PROFILE`), a separately authorized operator profile for infrastructure changes (human approval; agents are blocked), Terraform `~> 1.11.1` with `hashicorp/aws` 6.44.0 (`infra/terraform/versions.tf`), the AWS CLI, and Bedrock model access for runtime LLM and embedding calls (not exercised). Credentials expire during long operations; the O5 and O6 attempts lost time to that (see [attempt history](docs/attempt-history.md)).

## Terraform

Format check, replayed 2026-11-23 and 2026-11-24 from the repository root with Terraform v1.11.1 (offline, exit 0 for both roots):

```bash
terraform fmt -check -recursive infra/terraform
terraform fmt -check -recursive infra/emr-b2
```

Validate and plan need `terraform init` (provider download) and an account binding. They were **not replayed**, and no plan output exists in the repository. The intended sequence is `terraform -chdir=infra/terraform init`, then `validate`, then `plan -var-file=<your tfvars> -out=<plan>`; fictional example variable files are in `infra/terraform/examples/`. Applying a plan is a human-approved step and is not documented as a command to run here.

Two roots: [infra/terraform](infra/terraform/README.md) (S3 Vectors indexes, semantic-context bucket, role policies) and [infra/emr-b2](infra/emr-b2/README.md) (EMR B2 root, JSON HCL). Per their READMEs, provider-backed `terraform validate`, `init` and `plan` for `infra/terraform` were **not performed**; offline static checks live in `infra/terraform/checks/static_checks.py` and the review in `infra/terraform/STATIC-REVIEW.md`. A recorded EMR B2 apply and restoration exist as operator evidence (see the final report), but no command here is documented as replayed. `terraform apply` needs human approval and is blocked for agents.

## Deployment, smoke tests, API queries, experiments, cleanup

In the submission tree `scripts/` holds the committed phase-13 v5 versions (`check`, `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, `run-experiment`, `archive-evidence`, `package`, `package-binding` and a clean-up shell script, plus `lib/`), merged from `phase13/automation-local` and `phase14/deployment-local`. They were **not replayed** by this README's author and none is documented as a working command. Later uncommitted script versions (D-30-02 freeze-2, J11 freeze-5, `tf_root`, `j11-localization`, `emr-b2`, `r56-real`) are not in this tree. `load-tests/` is empty, `experiments/` holds only `ATTEMPT-DRAFT.md`, and `reports/experiments/` is empty, so no archived experiment results exist. No API query example is documented because no service ran on AWS. [docs/runbook.md](docs/runbook.md) and [docs/demo-script.md](docs/demo-script.md) are drafts describing intended procedures.

## API query examples

No captured request or response is included, and no service ran on AWS. The rubric's intended contract (`POST /v1/query` with `question`, `constraints`, `analysis`, `retrieval`, `output`; `GET /v1/evidence/{evidenceId}`; `GET /v1/explain/{queryId}`; `GET /v1/graph/nodes/{nodeId}/neighbors`; `GET /v1/jobs/{jobId}`) is in `~/cs441-reference/course-project/README.md`, "REST API contract". `modules/services` in the submission tree has main sources (query, evidence, graph and lifecycle packages, with a local lifecycle main and tests under `tests/integration/services`) that were exercised only by synthetic-fixture tests and the local fixture-data query; whether the routes match the rubric contract exactly was not checked by this README. No example is invented here.

## Cleanup

A clean-up script is tracked in `scripts/` in the submission tree but was not replayed for this README. The Ohio attempts were restored by operator-run reviewed Terraform plans, with evidence held outside the repository. The outcome per attempt, including O6 (0 added, 2 changed, 0 destroyed, no compute, bill unknown), is in [docs/attempt-history.md](docs/attempt-history.md). No before/after resource inventory is in the repository.

## Cost and limits

See [docs/cost-and-limits.md](docs/cost-and-limits.md). No actual bill exists; the $25 cap and the 50K scope reservation are caps, not costs.

## Environment variable names

Secret values never go in the repository. AWS access uses the operator's own authenticated profile; the MCP configuration names `GITHUB_PERSONAL_ACCESS_TOKEN`, `SCHOLARCHAIN_AWS_READONLY_PROFILE` and `AWS_REGION` ([docs/agents.md](docs/agents.md)). Build-time variables are documented in the [build.sbt](build.sbt) header.

## Final report, video, experiments

- Final report: [reports/final-report.md](reports/final-report.md).
- AWS demonstration videos (Ohio small, 10K, 50K): **PENDING, none completed or verified**. An attempt recording of the stopped O6 run exists locally and is not a demonstration. The O9, O10 and O11 attempts are summarized in "Known limitations" below; neither produced a demonstration.
- Local and emulator evidence, **none of it an AWS demonstration**. The files are outside this repository, in the HQ coordination directory, and are referenced by name and SHA-256 (full details in [reports/final-report.md](reports/final-report.md), "Status as of 2026-11-24"). Every URL below must be added by the human after upload.

| Recording | What it shows | SHA-256 | Link |
|---|---|---|---|
| `local-demo-20261123-03-voiced.mp4` | Hadoop local runner on 10 real DBLP records, local Spark graph build, R4 PASS 14/14, then a local REST query on **synthetic fixture data** | `81b76abcb9aedd9e36d61dc415767c81cbdd16201c4de9679d69076236d68858` | https://youtu.be/l-V4gBGfDDI |
| `guard-probes-local-20261123-voiced.mp4` | Dangerous-command guard probes; payloads simulated, nothing executed against AWS or Terraform; real guard exit codes and `test-guard.sh` totals | `d1f8c0d2bc196c42b2c294d9b09b067587fde123192901030804dccfc3f9f671` | https://youtu.be/5fvxthZ88CA |
| `scale-local-demo-20261124-voiced.mp4` | Local 10K and 50K Spark graph runs (below) | `6e4d7327f549faf0e4a7136a49147df2a4bc3ea2fd2814efd1c97157cb2614f7` | https://youtu.be/xcaem-g0Dvs |
| `emulator-demo-voiced.mp4` | Optional bonus: AWS Emulator 1.0.596 on 127.0.0.1 with the S3 and S3 Vectors adapters | `8e0adc0a9220684af29aae5e6f00c22f127e372a8ab0d7790c68c39d44678c95` | https://youtu.be/ZTd_G2fZXbA |

The voiced-video hashes were computed on 2026-11-24 from the files in the HQ directory; the original unvoiced files carry the hashes in their manifests.

Local scale graph runs (local only, evidence class `REAL_SAMPLE_DERIVED`, gates G1 to G6 open): 10K run `run-3f792ed9baddeb453a3155574d1a084f`, 82 s, COMPLETE, readback ACCEPTED (18 tables), R4 PASS 21/21 edges; 50K run `run-6f7c3acb6bc38ae43394b76ff150c378`, 127 s, COMPLETE, readback ACCEPTED (18 tables), R4 PASS 171/171 edges. The graphs are very sparse (55 of 16,801 and 435 of 121,948 mentions accepted by entity resolution). Source: `/home/namkhanh/work/local-scale/VERIFY-REPORT.md` (outside the repository). Emulator report: `emulator-demo-20261124-01/EMULATOR-REPORT.md` (HQ directory). Neither changes the 0 of 3 AWS count.

### Demo status

| Demo | Status | Video link | Evidence still required |
|---|---|---|---|
| Small real Ohio | PENDING (O4 to O15 stopped before compute; O24, O27, O30 and O32 created an EMR cluster without a completed demonstration; O33 was blocked by an organization policy) | PENDING | Release identity, counts and hashes, Graph and R4 receipts, ingestion and same-request HTTP response, timing and utilization, gross cost, verified video, teardown inventories |
| About 10K real works | PENDING (not started) | PENDING | Same, plus actual work and vector counts and bounded elasticity evidence |
| About 50K real works | PENDING (source preparation only) | PENDING | Same, plus a supported comparison with 10K |

The video link column above reads PENDING for every AWS row. No AWS cluster demo video exists (see Known limitations). Detail per row: [docs/demo-status.md](docs/demo-status.md). Attempts, including failures: [docs/attempt-history.md](docs/attempt-history.md).
- Archived experiment results: none (`reports/experiments/` is empty).
- Resource inventory and cleanup evidence: partial and operator-held; see the checklist (D20).

## Documentation index

[Architecture](docs/architecture.md), [data lineage](docs/data-lineage.md), [runbook](docs/runbook.md), [service limits](docs/service-limits.md), [threat model](docs/threat-model.md), [evaluation](docs/evaluation.md), [demo script](docs/demo-script.md), [demo status](docs/demo-status.md), [attempt history](docs/attempt-history.md), [cost and limits](docs/cost-and-limits.md), [remaining items](docs/remaining-items.md), [entity-resolution deliverable D07](docs/phase-05-entity-resolution-D07.md), [provenance of these drafts](docs/candidate-provenance.md). No separate API reference document exists.

## Known limitations

- 0 of 3 integrated AWS demonstrations completed (small Ohio, fresh 10K, 50K); Ohio attempts O4 to O15 stopped before compute. A real EMR cluster was created in O24, O27, O30 and O32 (O24 and O27 failed at bootstrap action 1; O30 and O32 did not complete post-create admission), and no Hadoop or Spark job ran on EMR (see "EMR cluster attempts O24 and O27" and "EMR cluster attempts O28 to O33"). O33 was blocked by a new organization service control policy. The pipeline is demonstrated only by local and emulator evidence (local-fallback, local-scale and emulator videos), none of which is AWS evidence for the pipeline. See "What was and was not run on AWS" below.
- Held-out entity-resolution scores for the release are pending; the historical Section 8 of the report is scoped to its own freeze.
- No scale or elasticity measurement exists on AWS; no cost analysis from actual bills.
- Fresh-clone `sbt check` is observed passing at `388140b` (with `-J-Xmx6g`). Fresh-clone reproduction of the agentic-workflow recipe, public-access behavior and AWS demos are unverified.
- Phases 6 to 11, 13 and 14 are merged into the local `submission-prep` branch, which is not pushed or tagged. Uncommitted later worktree work is excluded (storageAws, D-30-02 freeze-2, J11 freeze-5, and uncommitted accepted items of phases 8 to 11). No tag exists.
- `sbt check` for the merged tree: PASS, observed, exit 0, 1:13:00 total, 9 projects all Passed (contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735), run on `/home/namkhanh/ScholarChain-submission` at tested pre-rewrite commit `6197906` = post-rewrite `a01152a`, log `/home/namkhanh/work/gates/sbt-check-submission-20261124.log` lines 1, 27502-27513; clean-clone `sbt check` of GitHub `main` still PENDING.
- The merged storage, rag and services code ran only against local fakes, fixtures and an emulator; nothing was loaded into Neptune, DynamoDB or S3 Vectors on AWS.
- The local 10K and 50K graphs are very sparse and single-machine; the emulator run is not AWS evidence; the local REST query used synthetic fixture data.

## Known limitations / what was and was not run on AWS

Sources: HQ coordination log `phase-routing.md` (entries to 2026-11-24 15:50Z; path not recorded in this repository, external to it) and the O11 status note `O11-B9-STATUS.md`, both outside this repository. These are operator-recorded statements; raw AWS receipts are not in this repository. The AWS account identifier is intentionally omitted.

- **Demonstrations completed on AWS: 0 of 3** (small Ohio, fresh 10K, 50K). **An EMR cluster was created in four attempts (O24, O27, O30 and O32)**: O24 and O27 failed at bootstrap action 1, and O30 and O32 did not complete post-create admission, so no Hadoop or Spark job ran on EMR (see "EMR cluster attempts O24 and O27" and "EMR cluster attempts O28 to O33"). O33 was blocked by an organization policy.
- **O9** (Ohio, genuine AWS): failed before the watchdog ARM stage. The immutable intent was published to S3, but intent admission failed on a hard-coded provider-request cap of 5 where the run's authority carried 24 (an admission defect, since fixed). The create cutoff could not be met, so no further AWS stage ran.
- **O10** (Ohio, genuine AWS, 2026-11-24): ran preclock rebind, immutable intent publication and admission, the ARM plan (independent review APPROVE) and the first real ARM apply (3 resources: role policy, scheduler schedule, CloudWatch alarm). It stopped at the one-shot watchdog acknowledgement observation, which ran about 30 s before the first scheduled invocation's REPORT was queryable. No NAT gateway or cluster was created.
- **O10 retirement:** the ARM schedule and alarm were later retired through an approved delivery plan and apply. The remaining IAM role policy could not be retired because the 60-minute RETIRE financial window closed. As of the last log entry read (15:50Z), that role policy was the only remaining resource.
- **O11** (Ohio, genuine AWS, 2026-11-24): preclock plan and apply ADMITTED, including removal of the O10 residual IAM role policy; intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check. Nothing costly was created and no EMR cluster exists. O12 to O15 followed; their only record is the external HQ routing log, with none in this repository. O15 reached ack admission and egress but not cluster creation (unverified here). The total stays 0 of 3 AWS demos.
- **Deadline:** The instructor granted a 3-day extension (owner report, 2026-11-24); the exact new deadline is not confirmed in this repository.
- **Cost:** measured spend is approximately zero and no actual bill is attached. Cumulative booked ceilings are 38.10 USD against 60 USD gross and a 48 USD stop; these are caps, not costs.
- **Pipeline evidence is local and emulator only:** the local-fallback video, the local-scale video (local 10K and 50K Spark graph runs) and the emulator video. They do not demonstrate AWS EMR, Neptune, DynamoDB, S3 Vectors or a deployed service.
- No elasticity measurement, no cost analysis from an actual bill, and no deployed application exist.

## Deliverable index

[docs/submission-checklist.md](docs/submission-checklist.md) maps D01 to D20 and every other course requirement to paths and marks each DONE, PARTIAL or MISSING. No deliverable is marked DONE.

| ID | Deliverable | Status | Link |
|---|---|---|---|
| D01 | Private Git repository | PARTIAL | this repository |
| D02 | Agentic constitution | PARTIAL | [CLAUDE.md](CLAUDE.md), [docs/agents.md](docs/agents.md), [.claude/](.claude/), [.mcp.json](.mcp.json) |
| D03 | Agent run evidence | PARTIAL (`phase-00` to `phase-14` present) | [docs/agent-runs/](docs/agent-runs/) |
| D04 | Deterministic build | PARTIAL | [build.sbt](build.sbt) |
| D05 | Dataset package | PARTIAL | [datasets/](datasets/) |
| D06 | Hadoop package | PARTIAL | [modules/hadoop/](modules/hadoop/) |
| D07 | Entity-resolution package | PARTIAL | [docs/phase-05-entity-resolution-D07.md](docs/phase-05-entity-resolution-D07.md) |
| D08 | Spark package | PARTIAL | [modules/spark/](modules/spark/) |
| D09 | Storage package | PARTIAL (source and local/emulator tests merged; no real AWS load; storageAws excluded) | [modules/storage/](modules/storage/) |
| D10 | Runtime collaboration-analysis package | PARTIAL (source, prompts and synthetic tests merged; no real LLM claim verification) | [prompts/](prompts/), [modules/rag/](modules/rag/) |
| D11 | Microservices package | PARTIAL (source and synthetic tests merged; none deployed) | [modules/services/](modules/services/) |
| D12 | Terraform package | PARTIAL | [infra/terraform](infra/terraform/README.md), [infra/emr-b2](infra/emr-b2/README.md) |
| D13 | Reproducibility automation package | PARTIAL (committed phase-13 v5 scripts, not replayed; later freezes excluded) | [scripts/](scripts/) |
| D14 | Deployment package | PARTIAL (local deployment-preparation records and scripts merged; no deployment performed, no release manifest) | [scripts/](scripts/), `docs/agent-runs/phase-14` |
| D15 | Experiment package | MISSING in repository | [experiments/](experiments/) |
| D16 | Evaluation package | PARTIAL | [docs/evaluation.md](docs/evaluation.md) |
| D17 | Documentation package | PARTIAL | [Documentation index](#documentation-index) |
| D18 | Final report | PARTIAL | [reports/final-report.md](reports/final-report.md) |
| D19 | Demonstration video | PARTIAL (local only; AWS MISSING) | Section "Final report, video, experiments" |
| D20 | Cleanup evidence | PARTIAL | [docs/attempt-history.md](docs/attempt-history.md) |
