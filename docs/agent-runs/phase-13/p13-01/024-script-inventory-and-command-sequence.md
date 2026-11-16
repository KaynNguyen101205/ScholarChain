# Record 024 — P13-01 script inventory (candidate v4) and copy-pastable local command sequence

- Date: 2026-11-14. Author: orchestrator. Option lists were taken from each safe script's `--help` at candidate v4. The four operator scripts were not run, not even with `--help`. Their options come from source reading (record 006 §3) plus the later repairs.
- Candidate: `candidate-manifest-v4.sha256` (`c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`). Owners: `scripts/**` belongs to infra-engineer and `tests/scripts/**` to test-engineer.

## 1. Script inventory

Common to every script:
- `--help`, `--opt value` and `--opt=value` are accepted.
- `--yes`, `-y`, `--force`, `-f`, `--approve` and `--auto-approve` are refused with exit 4.
- Exit codes: 0 ok, 1 gate failure, 2 usage, 3 pending, 4 refused, 124 timeout.
- Step markers have the form `::step:: <script> <step> START|OK|FAIL|PENDING|SKIP-NOT-ALLOWED`.
- Evidence goes to a new directory: `--evidence-dir`, or a fresh directory under `SCHOLARCHAIN_EVIDENCE_ROOT`. It must be outside tracked source.
- The dirty-tree rule (records 016 and 020) counts any untracked file outside the generated-output allowlist, any index flag or staged change, and any content, mode or type difference from HEAD. Content is compared with Python blob hashing, the scoped exception in record 017.

| Script | Options | Labels | Env var names | Notes and pending dependencies |
|---|---|---|---|---|
| `check.sh` | `--subset static\|static-tests\|sbt`, `--evidence-dir`, `--sbt-timeout-seconds` (default 5400) | LOCAL_FIXTURE | `SCHOLARCHAIN_EVIDENCE_ROOT`, `SCHOLARCHAIN_JAVA_HOME` | Full mode prints `FULL_PASS` only when every gate is PASS. Otherwise it prints `INCOMPLETE` (exit 3) or `FAIL` (exit 1). The gates are: constitution (`CLAUDE_PROJECT_DIR` pinned to the root), guard fixtures, the JSON settings files, `bash -n`, py_compile, shellcheck (PENDING, D-03), secret scan (PENDING, D-04), terraform (PENDING, D-05), the script suite, and `sbt check` (in the root via `sc_in_root`, with every `SCHOLARCHAIN_*` variable removed). |
| `package.sh` | `--evidence-dir`, `--sbt-timeout-seconds` (default 3600) | LOCAL_FIXTURE | same | Runs `packageJobs`. Jar paths come from sbt `show`. The manifest `scholarchain-package-manifest-v1` records a 40-hex commit, the dirty flag and SHA-256 values. Exit 3 means `SERVICE_IMAGE=PENDING(D-12)`. A `LOCAL_IMAGE_ID` is never treated as a digest (D-13). sbt runs in the root with the environment scrubbed. |
| `plan.sh` | `--env`, `--account-id`, `--region` (all required), `--dry-run`, `--label`, `--lock-timeout-seconds`, `--plan-timeout-seconds`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED / LOCAL_FIXTURE | `SCHOLARCHAIN_AWS_PLAN_PROFILE` (exports `AWS_REGION` etc.) | Interprets `-detailed-exitcode` as 0 = NO_CHANGES, 2 = CHANGES, anything else FAIL. Keeps the full plan plus the `show -json` summary. Never applies. With no configuration: exit 3, PENDING(D-14). Evidence goes outside the repo or under `target/`. |
| `deploy.sh` | `--env`, `--account-id`, `--region`, `--plan-dir`, `--package-manifest`, `--approval`, `--dry-run`, `--max-plan-age-minutes`, `--apply-timeout-seconds`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | `SCHOLARCHAIN_AWS_DEPLOY_PROFILE` | **GUARD-BLOCKED (HD-1), NOT RUN.** Authored only. Gate decisions sit in `operator_gate.py` and `approval.py`, which are tested directly. |
| `rollback.sh` | `--env`, `--account-id`, `--region`, `--deployment-record`, `--service`, `--target-revision`, `--approval`, `--dry-run`, `--wait-timeout-seconds`, smoke pass-through, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | same | **GUARD-BLOCKED, NOT RUN.** In live mode, a fixture or unknown deployment record is refused (F-3). |
| `smoke-test.sh` | `--label`, `--query-url`, `--evidence-url`, `--graph-url`, `--auth-header-file`, `--smoke-data`, `--metrics-url`, `--timeout-seconds`, `--poll-interval-ms`, `--max-polls`, `--request-timeout-seconds`, `--evidence-dir` | LOCAL_FIXTURE / REAL_INTEGRATED | — | Steps 1 to 9 per record 006 §5, using the P10 `632801a` routes. The auth file is copied once into a private directory outside the repo and the evidence directory. LOCAL_FIXTURE accepts only http loopback. REAL_INTEGRATED accepts only https DNS names. Without a deployed metrics URL the P9-count step is PENDING. |
| `run-bounded-pipeline.sh` | `--run-config`, `--env`, `--account-id`, `--region`, `--package-manifest`, `--approval`, `--dry-run`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | **GUARD-BLOCKED, NOT RUN.** Live mode always exits 3 (D-07, D-08, D-09, D-11). The run-config hash is checked. |
| `run-experiment.sh` | `--manifest`, `--mode validate\|live`, `--approval`, `--env`, `--account-id`, `--region`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | A LOCAL_FIXTURE manifest is refused in live mode. Live always exits 3 (D-20). |
| `archive-evidence.sh` | `--spec`, `--dest-root`, `--evidence-root`, `--plan-only`, `--verify DIR` | from spec | `SCHOLARCHAIN_EVIDENCE_ROOT` | Copies an allowlist and writes SHA256SUMS and PROVENANCE. One MISSING line per item. Refuses secret, state and Phase 5 paths in every segment, and symlinked components. Never overwrites. `--verify` cross-checks PROVENANCE. |
| `cleanup.sh` | `--inventory`, `--preview` (default), `--execute --approval --env --account-id --region`, `--evidence-dir` | DRY_RUN / REAL_INTEGRATED | — | **GUARD-BLOCKED; human invocation only. NOT RUN.** Contains no deletion code. `--execute` exits 3 (D-23). |

Library files in `scripts/lib/`:
- **Pure validators:** `approval.py`, `operator_gate.py`, `plan_summary.py`, `package_manifest.py`, `run_config.py`, `experiment_manifest.py`, `cleanup_inventory.py`, `archive_policy.py`, `smoke_checks.py`, `repo_gates.py`, all built on `_sclib.py`.
- **I/O primitives:** `tree_state.py` and `new_file.py`.
- **Schema:** `approval-record-v1.schema.json`, the HD-3 proposal. It binds `recordDigest` and, for deploy, `planMetaSha256`.
- **Shell helpers:** `common.sh`.

## 2. Local command sequence (copy-pastable; disposable copy, no cloud)

Prerequisites: git, bash, python3, GNU coreutils, JDK 17 at `/usr/lib/jvm/java-17-openjdk-amd64`, and sbt. Optional and not installed: shellcheck and gitleaks. Environment variable names used: `SCHOLARCHAIN_EVIDENCE_ROOT` and `SCHOLARCHAIN_JAVA_HOME`. No secret values are involved.

```bash
# 0. Paths (choose your own scratch location outside the repository)
SRC=/home/namkhanh/ScholarChain-phase13
MAN=$SRC/docs/agent-runs/phase-13/p13-01/candidate-manifest-v4.sha256
OUT=$(mktemp -d)                      # new, empty
export SCHOLARCHAIN_EVIDENCE_ROOT=$OUT/evidence; mkdir -p "$SCHOLARCHAIN_EVIDENCE_ROOT"

# 1. Disposable copy at the baseline, then overlay the candidate and verify bytes
git clone -q --no-hardlinks --no-checkout "$SRC" "$OUT/replay"
git -C "$OUT/replay" -c advice.detachedHead=false checkout -q 234cc8ccafaa29a6a35791bcc91c0465b687d8df
while read -r _ p; do mkdir -p "$OUT/replay/$(dirname "$p")"; cp -p -- "$SRC/$p" "$OUT/replay/$p"; done < "$MAN"
cd "$OUT/replay" && sha256sum -c --quiet "$MAN" && echo OVERLAY_OK

# 2. Static and script gates (no sbt)
bash scripts/check.sh --subset static            # expect exit 0, VERDICT=SUBSET_PASS
bash tests/scripts/run.sh --group safe            # expect COUNTS 663/663, TOTAL pass=663 fail=0

# 3. Package (real sbt packageJobs)
bash scripts/package.sh                           # expect exit 3: jars recorded, SERVICE_IMAGE=PENDING(D-12)

# 4. Plan dry run (no Terraform configuration exists)
bash scripts/plan.sh --env fixture --account-id 000000000000 --region us-east-1 --dry-run   # expect exit 3 PENDING(D-14)

# 5. Experiment manifest validation (LOCAL_FIXTURE manifest you supply; see record 008 §2 for the one used)
bash scripts/run-experiment.sh --manifest <fixture-manifest.json> --mode validate             # expect exit 0

# 6. Smoke against the actual P10 units (LOCAL_FIXTURE; AD-1 local auth only)
#    Build the P10 classpath in its own disposable clone at 632801a496f85dbc75b46c9ab3a3a53ffc7627e4
#    (sbt "export services/Runtime/fullClasspath"), start QueryApiMain/EvidenceApiMain/GraphApiMain on
#    127.0.0.1:18081-18083 with SCHOLARCHAIN_SERVICE_MODE=fixture, SCHOLARCHAIN_RECORD_DIR under a dir
#    named target, and a fresh SHA-256-hashed token in SCHOLARCHAIN_LOCAL_AUTH_FILE; then:
bash scripts/smoke-test.sh --label LOCAL_FIXTURE \
  --query-url http://127.0.0.1:18081 --evidence-url http://127.0.0.1:18082 --graph-url http://127.0.0.1:18083 \
  --auth-header-file <mode-600 header file> --smoke-data tests/scripts/fixtures/smoke-data-p10-fixture.json
#    expect exit 0; stop only the PIDs you started; remove the header file.

# 7. Archive and verify (spec you supply; plan-summary is expected MISSING until D-14)
bash scripts/archive-evidence.sh --spec <archive-spec.json> --dest-root "$OUT/archives" --evidence-root "$SCHOLARCHAIN_EVIDENCE_ROOT"  # expect exit 3 (MISSING plan-summary)
bash scripts/archive-evidence.sh --verify "$(ls -d "$OUT"/archives/archive-* | head -1)"                                         # expect exit 0

# 8. Full check (real sbt check), deliberately from a foreign working directory
(cd /tmp && bash "$OUT/replay/scripts/check.sh")  # expect exit 3, VERDICT=INCOMPLETE, FAILED=none,
                                                  # PENDING=shellcheck,secret-scan,terraform
```

The orchestrator's reference runners are in the session scratchpad and are **not** part of the candidate:
- `p13-replay-v2.sh`, SHA-256 `e57918af56ae9fa467682d72fa6ae5ccdf43e2f854533bbcf80ac4221ecdc080`
- `p10-fixture-smoke.sh`, SHA-256 `cfba635d2a46d76f9bc0645df380b196116d75c213ad3ddef0704af5c6d2a5e5`. This is the fixed runner used for smoke runs 2–7 and inside the replays. `82dea865…` is the defective run-1 version; see the erratum in record 025.

**Not runnable by anyone in P13 (HD-1):** `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, `cleanup.sh`. The list of their untested entry-point behaviours is in `tests/scripts/BLOCKED-OPERATOR-CASES.md`.
