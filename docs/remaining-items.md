# Remaining items that only others can supply (2026-11-23)

Owners are from [agents.md](agents.md). `documentation-engineer` wrote none of these files and does not write them. Deadline in the rubric: Wednesday 2026-11-25, 23:00 CST. The instructor granted a 3-day extension (owner report, 2026-11-24); the exact new deadline is not confirmed in this repository.

| Item | Why it is outside documentation | Owner | Where it lands |
|---|---|---|---|
| Three demonstration videos and their verified links | Require real AWS runs and recordings | `deploy-engineer` (execution and release records), `experiment-engineer` (raw results), the human architect (recording) | Links into [demo-status.md](demo-status.md), README and report once verified |
| Release tag and SHA, one selected composition of phases 6-11, 13, 14 | Merging and tagging are human and build decisions; no tag exists | Human architect (tag, commit); `build-engineer` for a passing `sbt check` composition | README, report Section 7, checklist D01 |
| `sbt check` result on the selected composition | Not observed on any composition | `build-engineer`, with module owners for failures | Checklist D04 |
| Reproduction, deploy, smoke-test, bounded-pipeline, experiment-collection, archive and cleanup scripts under `scripts/` | `scripts/` is empty here. Candidates exist on `phase13/automation-local` and `phase14/deployment-local` | `infra-engineer` | README commands, runbook |
| Terraform for Neptune, DynamoDB, ECS, SQS, budgets and alarms; provider-backed `validate` and `plan` output; security scan | Not defined under `infra/` | `infra-engineer` (authoring), human approval of any plan | README Terraform section, checklist D12 |
| Experiment manifests, raw metrics, elasticity and failure-run evidence | Nothing under `experiments/` or `reports/experiments/` besides a draft | `experiment-engineer` | `reports/experiments/` (owner's path) |
| Actual bill and cost by experiment | No bill exists | Human (AWS billing), `deploy-engineer` for release records | [cost-and-limits.md](cost-and-limits.md) |
| Before and after resource inventories, planned cleanup date | Operator evidence outside the repository | `deploy-engineer`, `incident-responder` for recovery records | Report Section 5, checklist D20 |
| Source for storage, rag and services on the submitted branch | Present only on unmerged local branches | `storage-engineer`, `rag-engineer`, `service-engineer` (merge by human) | Checklist D09-D11 |
| Phase evidence for phases 6-11, 13, 14 and per-phase commit hashes | `docs/agent-runs/**` is human-owned | Human architect, orchestrator assembles | Checklist D03 |
| Ratification of the uncommitted constitutional edits (`CLAUDE.md`, `docs/agents.md`, guard hook, infra-engineer role) and of the agent catalog candidate | Constitutional | `factory-engineer`, human ratification | Checklist D02 |
| Held-out entity-resolution scores for the release | Need a separately authorized, frozen run | `entity-resolution-engineer`, human authorization | Report Section 6 |
| Tool-version record (Claude Code, JVM, sbt, Scala, Terraform, AWS CLI) | Not located in the repository | `factory-engineer` for `.claude/**`; the version values are `build-engineer`'s ledger | README, reproducing guide |
| Team e-mail address, instructor and TA repository access, private-visibility confirmation | Personal and GitHub settings | Human | README line 7, checklist D01 |
| Ownership gap: `reports/submission-checklist.md` placement | The guard blocked a write there; only `reports/final-report.md` is assigned under `reports/` | Human decides; `factory-engineer` records | Checklist currently lives under `docs/` |
| Teams upload | Personal submission | Human | Not in the repository |
