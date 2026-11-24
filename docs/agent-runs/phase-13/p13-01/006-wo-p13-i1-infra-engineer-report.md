# Record 006 — WO-P13-I1 (revision 2) report, infra-engineer, with orchestrator verification

- Date: 2026-11-14. Report author: `infra-engineer`. Stored and condensed by the orchestrator (human-owned evidence). The section headings and all values below are taken from the agent's returned report; the orchestrator's own checks are in §1.

## 1. Orchestrator verification of the tree change

| Check | Observed |
|---|---|
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (unchanged) |
| `git status --porcelain=v1 -uall` before vs after | only additions: 23 files under `scripts/**` (plus record 005, orchestrator). No tracked file modified. `infra/terraform/**`, `build.sbt`, `project/*` unchanged. No `__pycache__` in the tree. |
| Reported SHA-256 (§7) vs disk | `sha256sum -c` over all 23 → all match |
| `bash -n` on `scripts/*.sh`, `scripts/lib/common.sh` | 11/11 exit 0 (orchestrator rerun) |
| Operator scripts | Not executed by the agent (report) and not by the orchestrator. |

## 2. Report contract (as returned)

```text
STATUS: COMPLETE (authoring and the gate below; several gates are PENDING by design)
OWNER: infra-engineer
WORK ORDER: WO-P13-I1 revision 2 (records 000–004, HD-1..HD-4)
FILES CREATED: 23 files under scripts/ (§7). scripts/.gitkeep kept; nothing removed.
FILES MODIFIED: none.
COMMANDS RUN: bash -n (11 shell files); python3 -I py_compile.compile(..., cfile=<scratch>) (11 .py);
  validators run directly with python3 -I -B on mktemp inputs; git show 632801a…:<path>;
  --help on check, package, plan, smoke-test, run-experiment, archive-evidence;
  check.sh --subset static; plan.sh --dry-run and refusals; run-experiment.sh validate and refusals;
  smoke-test.sh preflight refusals only (no HTTP); archive-evidence.sh create / plan-only / --verify.
TEST RESULTS: 200 validator cases PASS (incl. real P10 example bodies via git show).
  check.sh --subset static: exit 0, VERDICT=SUBSET_PASS scope=constitution,guard-fixtures,settings-json,shell-syntax,python-compile
  EXCLUDED=shellcheck,secret-scan,terraform,script-tests,sbt-check; guard fixtures pass=2406 fail=0.
VALIDATION RESULTS: BASH_SYNTAX=PASS(11/11) PY_COMPILE=PASS(11/11) SHELLCHECK=PENDING (D-03)
  SECRET_SCAN=PENDING (D-04) TERRAFORM fmt/validate/plan=PENDING (D-05/D-14)
MANUAL ACTION REQUIRED: §6
BLOCKED-ON OWNER: none (conditional build-engineer route, risk R1)
NEXT GATE: orchestrator runs package.sh and check.sh; WO-P13-T1; code-reviewer; human ratification of HD-3 contract
```

Defects found and fixed by the agent during its own gate: `run_config.py` snapshot uniqueness rule (now "at least one manifest entry carries that SHA-256"); `archive-evidence.sh` wrote `steps.log` inside the archive. Not tested by the agent: secret-name refusal for `.env`/`*.tfstate`/`*.pem` literals (the guard blocks those tokens in command text); smoke HTTP path; `package.sh`; full `check.sh`.

## 3. Script inventory

All scripts: `--help`; `--opt value` and `--opt=value`; refuse `--yes/-y/--force/-f/--approve/--auto-approve` with exit 4. Exit codes 0 ok, 1 gate failure, 2 usage, 3 pending, 4 refused, 124 timeout. All read `SCHOLARCHAIN_EVIDENCE_ROOT`.

| Script | Main options | Labels | Other env var NAMES | Validators | Pending |
|---|---|---|---|---|---|
| check.sh | `--subset static\|static-tests\|sbt`, `--evidence-dir`, `--sbt-timeout-seconds` | LOCAL_FIXTURE | SCHOLARCHAIN_JAVA_HOME | repo_gates | D-03, D-04, D-05, script tests, BF-1 |
| package.sh | `--evidence-dir`, `--sbt-timeout-seconds` | LOCAL_FIXTURE | SCHOLARCHAIN_JAVA_HOME | package_manifest, repo_gates | D-12 (exit 3 after jars recorded), D-13 |
| plan.sh | `--env --account-id --region` (required), `--dry-run`, `--label`, `--lock-timeout-seconds`, `--plan-timeout-seconds`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED / LOCAL_FIXTURE | SCHOLARCHAIN_AWS_PLAN_PROFILE; exports AWS_REGION, AWS_DEFAULT_REGION, TF_IN_AUTOMATION, TF_INPUT, CHECKPOINT_DISABLE | repo_gates, plan_summary | D-05/D-14, D-15 |
| deploy.sh | `--env --account-id --region --plan-dir --package-manifest`, `--approval`, `--dry-run`, `--max-plan-age-minutes` (60), `--apply-timeout-seconds`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | SCHOLARCHAIN_AWS_DEPLOY_PROFILE | operator_gate, approval, repo_gates | D-13..D-17, D-19 |
| rollback.sh | `--env --account-id --region --deployment-record --service --target-revision`, `--approval`, `--dry-run`, `--wait-timeout-seconds`, smoke pass-through, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | SCHOLARCHAIN_AWS_DEPLOY_PROFILE | operator_gate, approval, repo_gates | D-16, D-17, D-19, D-AUTH |
| smoke-test.sh | `--label`, `--query-url --evidence-url --graph-url`, `--auth-header-file`, `--smoke-data`, `--metrics-url`, `--timeout-seconds` (10), `--poll-interval-ms` (250), `--max-polls` (40), `--request-timeout-seconds` (15), `--evidence-dir` | LOCAL_FIXTURE / REAL_INTEGRATED | — | smoke_checks, repo_gates | D-18, D-19, D-AUTH, deployed P9-count observation |
| run-bounded-pipeline.sh | `--run-config --env --account-id --region --package-manifest`, `--approval`, `--dry-run`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | run_config, operator_gate, approval, repo_gates | D-07, D-08, D-09, D-11 (live exits 3), D-16 |
| run-experiment.sh | `--manifest`, `--mode validate\|live`, `--approval`, `--env --account-id --region`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | experiment_manifest, operator_gate, approval | D-20 (live exits 3), D-16 |
| archive-evidence.sh | `--spec --dest-root`, `--evidence-root`, `--plan-only`, `--verify DIR` | from the spec | — | archive_policy, repo_gates | D-21, D-22 |
| cleanup.sh | `--inventory`, `--preview` (default) / `--execute --approval --env --account-id --region`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | cleanup_inventory, operator_gate, approval | D-22, D-23; `--execute` exits 3; no deletion code exists |

Validators (`scripts/lib/`, stdlib python3, loaded via `_sclib.py`; no subprocess, network or file writes per the report): `approval.py`, `operator_gate.py`, `plan_summary.py`, `package_manifest.py`, `run_config.py`, `experiment_manifest.py`, `cleanup_inventory.py`, `archive_policy.py`, `smoke_checks.py`, `repo_gates.py`.

PROPOSED (unpublished) interfaces: root modules `infra/terraform/environments/<env>`; outputs `ecs_cluster_name`, `ecs_service_names_csv` (D-17); profile names `SCHOLARCHAIN_AWS_PLAN_PROFILE`, `SCHOLARCHAIN_AWS_DEPLOY_PROFILE`; record formats `scholarchain-{plan-meta,plan-summary,package-manifest,deployment-record,run-config,experiment-manifest,cleanup-inventory,archive-spec,smoke-data}-v1`.

Smoke data `scholarchain-smoke-data-v1` (allowlisted keys): `schemaVersion`, `label` (= `--label`), `release`, `query.request` (`question` required; optional `constraints`, `analysis`, `retrieval`, `output`, `execution`; `execution.mode` must be `ASYNCHRONOUS`), `query.idempotencyKeyPrefix`, `evidence.claimIndex`, `evidence.evidenceIndex` (0..99), `evidence.explainList` (`deterministicEvidence`|`semanticEvidence`), `readiness.{query,evidence,graph}.fields` / `.checks`, `graph.nodeId` (`scr1:`|`scw1:` + 32 hex), `graph.edgeTypes`, `graph.pageLimit` ≠ `graph.misuseLimit` (1..200), `graph.maxPages` (1..50), optional `graph.direction`, `graph.depth`.

## 4. HD-3 approval-record proposal (PROPOSED; human ratifies)

- Schema `scripts/lib/approval-record-v1.schema.json` (`scholarchain-approval-v1`), validator `scripts/lib/approval.py`, used via `operator_gate.py`.
- Binds: `approvalId`; `action` ∈ deploy|rollback|cleanup|pipeline|experiment; `context` {environment, 12-digit `accountId`, `region`}; `bindings.sourceCommit` (40-hex, always) plus per-action: deploy `planSha256`+`packageManifestSha256`; rollback `deploymentRecordSha256`; cleanup `inventorySha256`; pipeline `runConfigSha256`+`packageManifestSha256`; experiment `experimentManifestSha256` (unused bindings refused); `scope.targets` exact set; `costBounds` {`maxUsd` ≤ 25, `maxDurationMinutes`, optional `maxCapacity`}; `provenance` {`approver.identity`, `approver.role` ∈ human-project-owner|human-instructor, `approvedAt`, `expiresAt` ≤ 72 h, `evidence` {kind `committed-human-record`, path under `docs/agent-runs/` (never `phase-05`), `sha256`, `gitBlob`}}.
- Refuses: any boolean or `approved`/`yes`/`force` key (`SELF_ASSERTED_BOOLEAN`), unknown keys, expiry, future `approvedAt`, wrong context/commit/digest/targets, limits beyond bounds, evidence hash/blob mismatch, evidence not the blob at HEAD, evidence text not quoting `approvalId`, commit and every bound hash.
- **Limits stated by the author:** binding and tamper evidence only, not authentication. Git author identity is self-asserted and commits unsigned; the scripts cannot prove a human wrote the evidence, that the approver is real, that HEAD is the reviewed/pushed commit, that cost bounds are realistic, or that the clock is right. A reviewer must check the evidence commit's human origin, a human-owned channel/ratification record, that the plan summary the human read matches `planSha256`, and the intended account/Region. A v2 with signed commits/tags verified against a pinned human key needs a human key decision.

## 5. Smoke-test source citations (632801a496f85dbc75b46c9ab3a3a53ffc7627e4; `S` = `modules/services/src/main/scala/scholarchain/services`)

| Step | Item | Source |
|---|---|---|
| 1 | `/healthz` UP, `/readyz`, `/metrics`; readyz fields | `S/common/Routes.scala` L54, L59, L69, L78, L92–97 |
| 2 | `POST /v1/query`, scope, Content-Type, `Idempotency-Key` | `S/query/QueryApi.scala` L62, L106, L108, L116; `S/query/QueryRequest.scala` L296, L302 |
| 2 | 202 `queryId`, `jobId`, `status:"QUEUED"`, `statusUrl`, `Location` | `S/query/QueryService.scala` L289, L292, L294, L295, L301 |
| 2 | ID patterns; `X-Trace-Id` | `S/common/Ids.scala` L62, L63, L71; `S/common/Http.scala` L209, L268 |
| 2 | Bearer form | `S/common/Auth.scala` L32, L37 |
| 3 | `GET /v1/jobs/{jobId}`; states; `resultUrl`; `error` | QueryApi.scala L65; `S/query/JobStore.scala` L9, L40, L48, L51 |
| 4 | `GET /v1/jobs/{jobId}/result`; `answer.claims[0].evidenceIds[0]` | QueryApi.scala L75; P10 record 020 step 6; 002 §12 step 5 |
| 4 | `ev1:<32 hex>` | `modules/core/src/main/scala/scholarchain/domain/Ids.scala` L200 |
| 5 | evidence and explain routes | `S/evidence/EvidenceApi.scala` L96, L106 |
| 5 | `inBundleOfQueryIds` (cap 20); explain `originTraceId`, `runtime.deterministicEvidence`/`semanticEvidence`, `runtime.bundleId`, `runtime.answerHash` | `S/evidence/Views.scala` L196, L177, L127, L149, L150, L162, L163 |
| 6 | Replay 202, `Idempotency-Replayed: true`, stored body bytes | QueryService.scala L174–180; LifecycleScript.scala L445 |
| 7 | `p10_p9_runs_total{unit="query-api"}` | QueryService.scala L463; `S/common/Observability.scala` L47–48, L87; LifecycleScript.scala L121, L447 |
| 8 | graph routes; params; `limit` 1..200; cursor fingerprint (nodeId, direction, depth, edgeTypes, limit → every page repeats them); `INVALID_CURSOR`; alphabet; `nextCursor`; edge-type allowlist; node-ID grammar; query decoding | `S/graph/GraphApi.scala` L276, L286, L147, L192, L203, L204–207, L54, L246, L248; `S/common/Errors.scala` L120; `S/graph/GraphExploration.scala` L71, L74; Http.scala L60–66 |
| 9 | 401 `UNAUTHENTICATED`, `WWW-Authenticate`; error model | Errors.scala L123–127, L44, L46, L48; record 020 step 10d |

## 6. D-5 binding packaging/publication (PROPOSED, design only; nothing implemented)

- Packaging (P13): binding bytes produced by the P7 writer are opaque; never re-serialized or normalized; SHA-256 over exactly those bytes; package entry = path, byte length, digest.
- Publication (P14): a separate receipt with target reference, store version identifier, and store-reported digest as separate fields, plus the packaging digest it publishes.
- Rerun: verified identical digest → REUSED receipt; different bytes at the locator → CONFLICT, old object preserved, nothing written, fail; unreadable/unverifiable → fail closed.
- Missing inputs: P7 binding schema, reader, whole-plan preflight (storage-engineer); P8 generation/model fingerprint; P12 bucket, index lifecycle, IAM outputs (design only, UNPUBLISHED); P14 publication authorization (human → deploy-engineer). No publication, promotion or retirement exists or is authorized.

### Operator entry-point behaviors — GUARD-BLOCKED, NOT RUN (HD-1)

- **deploy.sh:** approval-flag refusal (4); live without `--approval` (4); missing options (2); no root module (3); symlinked root escaping `environments/` (4); in-repo evidence dir refused; dirty tree (4); private input copies hashed, missing input (2); approval evidence not committed at HEAD (4); gate exit mapping 0/3/4; `--dry-run` reaching SKIP-NOT-ALLOWED with no terraform/aws process; `NOTHING_TO_APPLY`; live path (sts account check, dirty re-check, init, PROPOSED outputs, ECS revisions before/after, apply of the copied plan, `deployment-record.json`, apply failure/timeout 1/124, smoke PENDING marker).
- **rollback.sh:** same preflight/dirty/approval/evidence checks; record copy and gate; dry run with no aws call; live update-service → bounded wait-stable → confirm → smoke-test.sh pass-through; no smoke options (3); smoke exit mapping.
- **run-bounded-pipeline.sh:** missing approval (4), missing dataset manifest (3), dirty tree (4); run-ID creation; plan refusal mapping; dry run step plan (0); live always 3 PENDING(D-07, D-08, D-09, D-11) with no submission.
- **cleanup.sh:** preview default (0, contacts nothing); `--execute` requires context and approval; refused inventory (4); dirty tree (4); gate ends PENDING(D-23) exit 3; statically no deletion command.
- The validator decisions behind these were tested directly by the author: 15 deploy-gate, 9 rollback, 3 cleanup, 4 pipeline, 4 experiment cases.

## 6a. Required human actions (from the report)

1. Ratify, amend, or reject `scholarchain-approval-v1` (HD-3, D-16).
2. Decide on installing shellcheck and gitleaks (D-03, D-04). Full `check.sh` stays INCOMPLETE until then.
3. Phase 12 publishes root modules and outputs, accepting or changing the PROPOSED names (D-05, D-11, D-14, D-17, D-23).
4. Account ID, Region, environment names at Phase 14 (D-15).
5. Phase 12 decides deployed auth, health exposure, and deployed P9-count observation (D-AUTH).

Risks from the report: R1 `show …/assemblyOutputPath` output format unverified (fails closed `JAR_PATH_AMBIGUOUS`; then WO-P13-B1 to build-engineer, hadoop→core Scala 3, sparkAnalytics→core212 Scala 2.12); R2 ECS rollback leaves Terraform drift; R3 `inBundleOfQueryIds` cap 20 → PENDING on busy deployments; R4 process-local idempotency vs multi-replica; R5 internal-only health under REAL_INTEGRATED; R6 gitleaks and Terraform paths written but not run; R7 BF-1.

## 7. SHA-256 of created files (verified by the orchestrator)

```text
bdf66f0d34bcaf9588fbf4090ba5544ea6aafc9d6c585459c0475712e5c2f947  scripts/archive-evidence.sh
f6c9dbf9fd6167cc0742701513c679ba33ac19f5b0bd4b1a8a098393e2f31674  scripts/check.sh
57a81ddfe81643827bb48700dc0ddcfab6e8b1428cb5e7244617da7adf0d73d3  scripts/cleanup.sh
f020a55681b248aeaef295621cbb50c58d7a6452af3d47c44c1889ca9e61e609  scripts/deploy.sh
8c37f1e058e2f9cf149a0ddf94dce693f946ee0f41086d29700c989bd185dc41  scripts/package.sh
3a8960457c881fcb3a218baa8d29ec15dd1d0d3b11c6fdb1f071755127b3bcb1  scripts/plan.sh
b4c619d70120c18c64e640812ee870d6c82cc4a0bc50e980055d1818446e1c06  scripts/rollback.sh
6ed64a1b4ec825237ab4399108282762ff4516694942d5992634c68eb0929f84  scripts/run-bounded-pipeline.sh
3152fabae94b1f7f252fc025159b10f3d3cedd34c90fc707d7750f0620a00c44  scripts/run-experiment.sh
6bcfa40c40d1cdf00b32481883cab1632ba7073090e4458f5bc3761d7ee5a44b  scripts/smoke-test.sh
cb8bdbbe1bbed09f10431dca726bccce07d9182ac6af44ce4fdd97d92616de47  scripts/lib/_sclib.py
2838189fc3e4ddfa577b11848d218436302a954d713bfab182a05804a20f4c55  scripts/lib/approval-record-v1.schema.json
db7581c31da120c751c26f3875a68c0c18695bb19df04e2b13650877a2628da3  scripts/lib/approval.py
0034a19b40d96d77d9024ac453ccf2df982dc55ebec1778abd4dbb89b3366156  scripts/lib/archive_policy.py
c706bc00c111b706287a3a5d9315efe13233d62b47e0e53d40d6a2ac7c850b1c  scripts/lib/cleanup_inventory.py
e45471eb29c3e04b3f2b7df4b0f73f0b75572987b852609293851ff1119300eb  scripts/lib/common.sh
fe65b31d2a4321824249474c53a173fce9b434f8039490ae8a5978cbf667f741  scripts/lib/experiment_manifest.py
b46a225832034571f0b0553b8693443e995593f2bf3f06410532d328db58d684  scripts/lib/operator_gate.py
94c31d919d434148a161ad2a44461ed5b8d6de86a12db42f976ee3dc15f0c216  scripts/lib/package_manifest.py
e7c821200a1c58e61ac4d909297b54d6f81a88d9af112be3174203dd425fe89a  scripts/lib/plan_summary.py
ce0a2cae3c28e29f42226845acda9123e40b0e82626bc24ab461fbf2294848c6  scripts/lib/repo_gates.py
c065919bd336b5fd27839b11546fcfe0c78c5af3ad6478b15d79ea401a3ca828  scripts/lib/run_config.py
64094f9de06ef26abbb99dba136608409684e568e6d6adffcfe201f618888d98  scripts/lib/smoke_checks.py
```
