#!/usr/bin/env bash
# scripts/plan.sh: non-destructive Terraform plan for one environment, with full plan output and
# a checksum-bound plan record. Never applies. Owner: infra-engineer. See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/plan.sh --env NAME --account-id 123456789012 --region REGION
                       [--dry-run] [--label LOCAL_FIXTURE|REAL_INTEGRATED]
                       [--lock-timeout-seconds N] [--plan-timeout-seconds N]
                       [--evidence-dir DIR]
       scripts/plan.sh --help

Plans infra/terraform/environments/<env>. It never applies and never mutates state beyond the
lock that `plan` itself takes.

Steps:
  context    --env must match ^[a-z][a-z0-9-]{1,30}$ (no traversal); the root must resolve
             inside infra/terraform/environments and contain *.tf files, else PENDING(D-14).
  dry-run    with --dry-run: prints the exact commands below and stops. No terraform or aws
             process is started. Label DRY_RUN.
  identity   aws sts get-caller-identity --query Account --output text (read, retried); must
             equal --account-id, else refused (exit 4).
  init       terraform -chdir=<root> init -input=false -no-color -lock-timeout=<N>s
  plan       terraform -chdir=<root> plan -detailed-exitcode -input=false -no-color
               -lock-timeout=<N>s -out=<run>/tfplan   (full text teed to <run>/plan.txt)
             0 = NO_CHANGES, 2 = CHANGES, 1 or anything else = FAIL.
  show       terraform -chdir=<root> show -json <run>/tfplan into a private temporary file
             (a read, retried once; every attempt writes a fresh file and only the
             successful attempt's output is kept).
             Terraform's JSON is not redacted, so only plan.redacted.json is kept (sensitive
             values and input variables replaced); the raw JSON file is deleted. The binary
             plan stays mode 600 in the run directory and is the object deploy.sh applies.
  record     plan-summary.json (add/change/destroy/replace counts, IAM and policy changes,
             network exposure, stateful replacements or deletions, high-cost resources) and
             plan-meta.json (plan SHA-256, summary SHA-256, commit, dirty flag, environment,
             account, Region, time, detailed exit code, Terraform version).

Options:
  --env NAME                  environment root under infra/terraform/environments (required)
  --account-id ID             expected 12-digit AWS account (required)
  --region REGION             expected AWS Region, exported as AWS_REGION (required)
  --dry-run                   validate and print commands only
  --label L                   REAL_INTEGRATED (default) or LOCAL_FIXTURE (stub or fixture
                              roots; a LOCAL_FIXTURE plan can never be deployed)
  --lock-timeout-seconds N    Terraform state lock wait (default 120, 1..600)
  --plan-timeout-seconds N    bound for init and for plan (default 1800, 60..7200)
  --evidence-dir DIR          new run directory (default under SCHOLARCHAIN_EVIDENCE_ROOT),
                              outside the repository or under its ignored target/; never
                              under docs/agent-runs/ (refused, exit 4)
  --help                      this text

Exit codes: 0 plan recorded (NO_CHANGES or CHANGES) or dry run valid, 1 plan failed or gate
failure, 2 usage, 3 missing configuration or tool (PENDING), 4 refused (bad env, account
mismatch, symlinked root), 124 timeout.
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_AWS_PLAN_PROFILE (the
  read-only profile NAME, exported as AWS_PROFILE when set). The script also exports AWS_REGION,
  AWS_DEFAULT_REGION, TF_IN_AUTOMATION, TF_INPUT=0 and CHECKPOINT_DISABLE for its children.
Validators: scripts/lib/repo_gates.py (context, evidence-dir), scripts/lib/plan_summary.py
  (summarize, redact, meta).
Pending dependencies: D-05/D-14 (no root module), D-15 (account, Region, environment names).
PROPOSED (unpublished, Phase 12): each root declares its backend and provider Region from
  committed, secret-free *.tfvars; the deploy path reads outputs ecs_cluster_name and
  ecs_service_names.
EOF
}

ENVN= ACCOUNT= REGION= DRY=false EVID= LABEL=REAL_INTEGRATED LOCK=120 PTIMEOUT=1800
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init plan
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --env) ENVN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --env=*) ENVN=${1#*=}; shift ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id=*) ACCOUNT=${1#*=}; shift ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region=*) REGION=${1#*=}; shift ;;
    --label) LABEL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --label=*) LABEL=${1#*=}; shift ;;
    --lock-timeout-seconds) LOCK=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --lock-timeout-seconds=*) LOCK=${1#*=}; shift ;;
    --plan-timeout-seconds) PTIMEOUT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --plan-timeout-seconds=*) PTIMEOUT=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --dry-run) DRY=true; shift ;;
    *) usage >&2; printf 'plan.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] || { printf 'plan.sh: --env, --account-id and --region are required\n' >&2; exit 2; }
case "$LABEL" in LOCAL_FIXTURE | REAL_INTEGRATED) ;; *) printf 'plan.sh: --label must be LOCAL_FIXTURE or REAL_INTEGRATED\n' >&2; exit 2 ;; esac
[[ $LOCK =~ ^[0-9]{1,3}$ ]] && [ "$LOCK" -ge 1 ] && [ "$LOCK" -le 600 ] || { printf 'plan.sh: --lock-timeout-seconds must be 1..600\n' >&2; exit 2; }
[[ $PTIMEOUT =~ ^[0-9]{1,4}$ ]] && [ "$PTIMEOUT" -ge 60 ] && [ "$PTIMEOUT" -le 7200 ] || { printf 'plan.sh: --plan-timeout-seconds must be 60..7200\n' >&2; exit 2; }
if [ "$DRY" = true ]; then SC_LABEL=DRY_RUN; else SC_LABEL=$LABEL; fi

sc_step context START
CTX=$(sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION") || {
  rc=$?
  printf '%s\n' "$CTX"
  sc_step context FAIL "invalid-context"
  exit "$rc"
}
ENV_BASE=$SC_ROOT/infra/terraform/environments
ROOT_DIR=$ENV_BASE/$ENVN
if [ ! -d "$ROOT_DIR" ] || ! compgen -G "$ROOT_DIR/*.tf" >/dev/null; then
  sc_step context PENDING "PENDING(D-14) no-terraform-configuration-at-infra/terraform/environments/$ENVN"
  exit 3
fi
REAL_ROOT=$(cd "$ROOT_DIR" && pwd -P)
[ "$REAL_ROOT" = "$(cd "$ENV_BASE" && pwd -P)/$ENVN" ] || { sc_step context FAIL root-escapes-environments; exit 4; }
sc_step context OK "env=$ENVN account=$ACCOUNT region=$REGION root=infra/terraform/environments/$ENVN"

# S-1: operator placement. The run directory (tfplan, plan.redacted.json, plan.txt) lies
# outside the repository or under its ignored target/, never under docs/agent-runs/.
sc_evidence_init true "$EVID"
TF=(terraform -chdir="$REAL_ROOT")
INIT_ARGS=(init -input=false -no-color "-lock-timeout=${LOCK}s")
PLAN_ARGS=(plan -detailed-exitcode -input=false -no-color "-lock-timeout=${LOCK}s" "-out=$SC_RUN_DIR/tfplan")

if [ "$DRY" = true ]; then
  sc_step dry-run START
  CMDS=$SC_RUN_DIR/plan-commands.txt
  sc_evidence_file "$CMDS"
  {
    printf 'aws sts get-caller-identity --query Account --output text\n'
    printf '%q ' "${TF[@]}" "${INIT_ARGS[@]}"; printf '\n'
    printf '%q ' "${TF[@]}" "${PLAN_ARGS[@]}"; printf '\n'
    printf '%q ' "${TF[@]}" show -json "$SC_RUN_DIR/tfplan"; printf '\n'
  } >>"$CMDS"
  cat "$CMDS"
  sc_step dry-run OK "no-terraform-or-aws-process-started"
  sc_finish 0 "DRY_RUN commands recorded"
fi

sc_step preflight START
sc_need_tool terraform "terraform is required for a real plan"
sc_need_tool aws "the AWS CLI is required to confirm the account"
sc_need_tool git "git is required"
sc_step preflight OK

HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
DIRTY=$(sc_git_dirty)
printf 'source-commit: %s\nsource-dirty: %s\nenvironment: %s\naccount: %s\nregion: %s\n' "$HEAD" "$DIRTY" "$ENVN" "$ACCOUNT" "$REGION" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step source OK "commit=$HEAD dirty=$DIRTY$([ "$DIRTY" = false ] || echo ' (recorded; deploy.sh refuses a plan from a dirty tree)')"

export AWS_REGION=$REGION AWS_DEFAULT_REGION=$REGION TF_IN_AUTOMATION=1 TF_INPUT=0 CHECKPOINT_DISABLE=1
if [ -n "${SCHOLARCHAIN_AWS_PLAN_PROFILE:-}" ]; then export AWS_PROFILE=$SCHOLARCHAIN_AWS_PLAN_PROFILE; fi

sc_step identity START
OBSERVED=$(sc_retry_read aws-sts-identity 3 2 60 aws sts get-caller-identity --query Account --output text </dev/null) || {
  rc=$?
  sc_step identity FAIL "sts-exit=$rc"
  sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "could not read the caller identity"
}
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" --observed-account "$OBSERVED" >/dev/null || {
  sc_step identity FAIL account-mismatch
  sc_finish 4 "the credentials do not belong to --account-id"
}
sc_step identity OK "account-confirmed"

sc_step init START
INIT_LOG=$SC_RUN_DIR/init.txt
sc_evidence_file "$INIT_LOG"
rc=0
sc_tee "$INIT_LOG" sc_timeout "$PTIMEOUT" "${TF[@]}" "${INIT_ARGS[@]}" </dev/null || rc=$?
[ "$rc" -eq 0 ] || { sc_step init FAIL "exit=$rc"; sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "terraform init failed"; }
sc_step init OK

sc_step plan START
PLAN_LOG=$SC_RUN_DIR/plan.txt
sc_evidence_file "$PLAN_LOG"
CREATED=$(sc_now)
rc=0
sc_tee "$PLAN_LOG" sc_timeout "$PTIMEOUT" "${TF[@]}" "${PLAN_ARGS[@]}" </dev/null || rc=$?
case "$rc" in
  0) RESULT=NO_CHANGES ;;
  2) RESULT=CHANGES ;;
  124) sc_step plan FAIL timeout; sc_finish 124 "terraform plan timed out" ;;
  *) sc_step plan FAIL "exit=$rc"; sc_finish 1 "terraform plan failed (exit $rc)" ;;
esac
[ -f "$SC_RUN_DIR/tfplan" ] || { sc_step plan FAIL no-plan-file; sc_finish 1 "terraform wrote no plan file"; }
chmod 600 "$SC_RUN_DIR/tfplan"
PLAN_SHA=$(sc_sha256 "$SC_RUN_DIR/tfplan")
sc_step plan OK "result=$RESULT detailed-exitcode=$rc plan-sha256=$PLAN_SHA"

sc_step show START
PRIV=$(mktemp -d)
RAW=$PRIV/plan.raw.json
cleanup_raw() { rm -f -- "$RAW" "$RAW".attempt-*; rmdir -- "$PRIV" 2>/dev/null || true; }
trap cleanup_raw EXIT
src=0
# F-5: every attempt writes a fresh file; only the successful attempt's output becomes $RAW.
sc_retry_read_to "$RAW" tf-show 2 2 600 "${TF[@]}" show -json "$SC_RUN_DIR/tfplan" </dev/null || src=$?
[ "$src" -eq 0 ] || { sc_step show FAIL "exit=$src"; sc_finish 1 "terraform show -json failed"; }
sc_py plan_summary redact --plan-json "$RAW" >"$SC_RUN_DIR/plan.redacted.json" || { sc_step show FAIL redact; sc_finish 1 "redaction failed"; }
srm=0
sc_py plan_summary summarize --plan-json "$RAW" --detailed-exitcode "$rc" >"$SC_RUN_DIR/plan-summary.json" || srm=$?
cleanup_raw
[ "$srm" -eq 0 ] || { sc_step show FAIL "summary-exit=$srm"; sc_finish 1 "the plan contradicts its detailed exit code"; }
sc_step show OK "raw-json-deleted redacted-json-kept"

sc_step record START
sc_py plan_summary meta --plan-sha256 "$PLAN_SHA" --commit "$HEAD" --dirty "$DIRTY" --env "$ENVN" --account "$ACCOUNT" \
  --region "$REGION" --created-at "$CREATED" --summary "$SC_RUN_DIR/plan-summary.json" --label "$SC_LABEL" >"$SC_RUN_DIR/plan-meta.json" ||
  { sc_step record FAIL meta; sc_finish 1 "plan meta failed"; }
printf 'plan-sha256: %s\nplan-result: %s\nplan-summary-sha256: %s\nplan-meta-sha256: %s\n' "$PLAN_SHA" "$RESULT" \
  "$(sc_sha256 "$SC_RUN_DIR/plan-summary.json")" "$(sc_sha256 "$SC_RUN_DIR/plan-meta.json")" >>"$SC_RUN_DIR/EVIDENCE.txt"
cat "$SC_RUN_DIR/plan-summary.json"
sc_step record OK "PLAN_SHA256=$PLAN_SHA RESULT=$RESULT"
sc_finish 0 "plan recorded: $RESULT (never applied)"
