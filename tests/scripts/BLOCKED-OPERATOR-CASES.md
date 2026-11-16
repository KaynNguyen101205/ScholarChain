# Operator entry-point cases: GUARD-BLOCKED, NOT RUN (HD-1)

Non-executable data file. Owner: `test-engineer` (WO-P13-T1). Code owner of the scripts: `infra-engineer`.

HD-1 (record 004 §2) forbids invoking `scripts/deploy.sh`, `scripts/rollback.sh`,
`scripts/run-bounded-pipeline.sh` and `scripts/cleanup.sh` in any way, directly or through a harness,
helper, wrapper, interpreter call, copy, symlink or renamed entry point. No code under `tests/scripts/`
invokes them; case `META-01` in `tests/scripts/run.sh` checks that no test file other than this one even
names them. `bash tests/scripts/run.sh --group operator` prints
`GUARD-BLOCKED by HD-1; see BLOCKED-OPERATOR-CASES.md` and exits 3 without running anything.

The decisions behind these entry points are tested only through the pure validators
(`scripts/lib/operator_gate.py`, `approval.py`, `cleanup_inventory.py`, `run_config.py`,
`plan_summary.py`, `package_manifest.py`, `repo_gates.py`) in `tests/scripts/validators_test.py`.
A passing validator case says nothing about the shell entry point that would call it.

Every behavior below is **GUARD-BLOCKED, NOT RUN**. Sources: record 006 §6 (marked 006) and test-engineer
additions from reading the scripts without executing them (marked T1 or T1R2).

## deploy.sh

| ID | Behavior (expected) | Source | Status |
|---|---|---|---|
| OP-D-01 | `--yes`, `-y`, `--force`, `--approve`, `--auto-approve` refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-02 | live without `--approval` refused, exit 4, before any input is read | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-03 | missing `--env`/`--account-id`/`--region`/`--plan-dir`/`--package-manifest`, exit 2 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-04 | `--max-plan-age-minutes` outside 1..1440 or `--apply-timeout-seconds` outside 60..14400, exit 2 | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-05 | invalid context (environment name with traversal, 11-digit account), exit 4 | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-06 | no root module under `infra/terraform/environments/<env>`, PENDING(D-14) exit 3 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-07 | symlinked root escaping `environments/` refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-08 | evidence directory inside the repository refused (operator rule: not even `docs/agent-runs/`) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-09 | dirty tree (including untracked files) refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-10 | private input copies (tfplan, plan-meta, plan-summary, package manifest, approval) hashed; a missing or symlinked input, exit 2 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-11 | approval evidence not committed at HEAD refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-12 | gate exit mapping 0 / 3 (PENDING, nothing applied) / 4 (refused before any mutation) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-13 | `--dry-run` reaches `apply SKIP-NOT-ALLOWED` with no terraform or aws process | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-14 | NOTHING_TO_APPLY path, exit 0, no apply | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-15 | live path: sts account check (mismatch exit 4), dirty re-check before apply, init, PROPOSED outputs, ECS revisions before/after, apply of the copied plan only, `deployment-record.json` | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-16 | apply failure exit 1, apply timeout exit 124, smoke PENDING(D-19) marker | 006 | GUARD-BLOCKED, NOT RUN |
| OP-D-17 | the tree changing between the gate and the apply is refused (`dirty-before-apply`, exit 4) | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-18 | ECS outputs unpublished: `ecs-before PENDING` (D-17), and no deployment record is written | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-19 | apply failed but ECS revisions after apply unreadable: exit 1 and no deployment record | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-20 | a satisfiable live approval flow exists at all (validator stand-ins `V-AP-42` and `V-OG-36` pass since WO-P13-T1R1) | T1 | GUARD-BLOCKED, NOT RUN |
| OP-D-21 | a plan directory whose `plan-meta.json` (or summary, with `summarySha256` recomputed) changed after approval is refused before apply (`PLAN_META_NOT_APPROVED`; stand-ins `V-F2-03..10`) | T1R2 | GUARD-BLOCKED, NOT RUN |
| OP-D-22 | an approval re-issued with fresh times, a raised `maxUsd` or another context, target or approver, but the old committed evidence, is refused (`EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST`; stand-ins `V-F1-01..13`, `V-F1-21`) | T1R2 | GUARD-BLOCKED, NOT RUN |

## rollback.sh

| ID | Behavior (expected) | Source | Status |
|---|---|---|---|
| OP-R-01 | approval-flag refusal, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-02 | live without `--approval`, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-03 | missing options, exit 2; `--wait-timeout-seconds` outside 60..3600, exit 2 | 006, T1 | GUARD-BLOCKED, NOT RUN |
| OP-R-04 | invalid context, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-05 | dirty tree refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-06 | deployment record and approval copied in; missing input exit 2 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-07 | approval evidence not committed at HEAD, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-08 | gate refusal mapping (target not the prior revision, unknown service) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-09 | dry run: `update-service SKIP-NOT-ALLOWED`, no aws call | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-10 | live: sts check, update-service (not retried), bounded wait-stable (timeout 124), confirm revision (mismatch exit 1) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-11 | no smoke options: rolled back but PENDING exit 3 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-12 | smoke pass-through exit mapping 0 / 3 / other -> 1 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-R-13 | Terraform drift after an ECS-level rollback is recorded, not hidden (record 006 risk R2) | T1 | GUARD-BLOCKED, NOT RUN |
| OP-R-14 | live with a LOCAL_FIXTURE, DRY_RUN or unknown-label deployment record and a matching approval is refused before `update-service` (stand-ins `V-F3-02..05`, `V-F3-08`) | T1R2 | GUARD-BLOCKED, NOT RUN |

## run-bounded-pipeline.sh

| ID | Behavior (expected) | Source | Status |
|---|---|---|---|
| OP-P-01 | live without `--approval`, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-02 | missing dataset manifest, PENDING(D-10) exit 3 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-03 | dirty tree refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-04 | missing options exit 2; invalid context exit 4 | T1 | GUARD-BLOCKED, NOT RUN |
| OP-P-05 | run-ID creation (`run-<32 hex>`) and step plan recorded | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-06 | run-config refusal mapping (exit code of `run_config.py`) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-07 | dry run: step plan, `submit SKIP-NOT-ALLOWED`, exit 0 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-08 | live: always PENDING(D-07, D-08, D-09, D-11) exit 3, no EMR submission | 006 | GUARD-BLOCKED, NOT RUN |
| OP-P-09 | the run plan handed to the gate is the one generated from the copied config (the gate trusts its `configSha256` field; see residual risk in the WO-P13-T1 report) | T1 | GUARD-BLOCKED, NOT RUN |

## cleanup.sh

| ID | Behavior (expected) | Source | Status |
|---|---|---|---|
| OP-C-01 | preview is the default, exit 0, contacts nothing | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-02 | `--execute` requires `--env`/`--account-id`/`--region` (exit 2) and `--approval` (exit 4) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-03 | refused inventory (traversal, glob, empty, out of scope, protected class) refuses the whole run, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-04 | dirty tree refused, exit 4 | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-05 | gate ends PENDING(D-23), exit 3, nothing deleted | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-06 | statically: no deletion command exists in the script (inspection only, never execution) | 006 | GUARD-BLOCKED, NOT RUN |
| OP-C-07 | gate exit 0 in execute mode is mapped to 1 (unexpected), never to success | T1 | GUARD-BLOCKED, NOT RUN |

## Validator coverage that stands in for these entry points (run, not blocked)

`V-OG-01..51` (deploy, rollback, cleanup, pipeline, experiment gates), `V-AP-01..42` (approval record),
`V-AN-01..40` (HD-3 ancestry facts), `V-F1-01..23` (recordDigest), `V-F2-01..16` (plan-meta binding),
`V-F3-01..10` (deployment-record label), `V-S6-01..18` (RETAIN locators), `V-CI-01..39` (cleanup inventory), `V-RC-01..15` (run config), `V-PS-*` (plan summary), `V-RG-*`
(evidence directory and context), `V-PM-*` (package manifest), in `tests/scripts/validators_test.py`.
