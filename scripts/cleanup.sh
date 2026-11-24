#!/usr/bin/env bash
# scripts/cleanup.sh: list, and on explicit human invocation tear down, resources of one Terraform
# root through a reviewed DESTROY plan. Never run by an agent. Author: infra-engineer.
# AUTHORED ONLY, NEVER EXECUTED.
#
# Usage: scripts/cleanup.sh --root DIR --plan-file FILE --account-id ID --region REGION [--execute]
#   FILE is a plan made by `scripts/plan.sh --destroy`. The script verifies the plan is a destroy
#   plan, lists every target, and prints checksum, account and Region. Default is the listing only.
#   --execute additionally needs a clean tree, SCHOLARCHAIN_APPROVED_PLAN_SHA256 equal to the
#   plan's SHA-256, and matching credentials. No recursive delete, bucket emptying or direct API
#   deletion exists here: only `terraform apply` of that one plan. Stateful targets (Neptune,
#   DynamoDB, S3) may be protected by deletion protection or non-empty buckets; lifting that is a
#   separate, human-approved Terraform change.
# Never pass the EMR B2 root: its teardown has its own approved procedure (infra/emr-b2/README.md).
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init cleanup

ROOT= PLAN= ACCOUNT= REGION= EXEC=false
while [ $# -gt 0 ]; do
  case "$1" in
    --root) ROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --plan-file) PLAN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --execute) EXEC=true; shift ;;
    --help|-h) sed -n '2,16p' "$0"; exit 0 ;;
    --yes|--force|--approve|--auto-approve|-y) sc_die $SC_EX_REFUSED "$1 is never approval" ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$ROOT" ] && [ -n "$PLAN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] \
  || sc_die $SC_EX_USAGE "--root, --plan-file, --account-id and --region are required"
[[ "$ACCOUNT" =~ ^[0-9]{12}$ ]] || sc_die $SC_EX_USAGE "account id must be 12 digits"
case "$ROOT" in infra/emr-b2*|*emr-b2*) sc_die $SC_EX_REFUSED "the EMR B2 root has its own approved teardown" ;; esac
[ -f "$PLAN" ] || sc_die $SC_EX_USAGE "plan file not found: $PLAN"
[ -d "$SC_ROOT/$ROOT" ] || sc_die $SC_EX_USAGE "root not found under the repository: $ROOT"
sc_need terraform; sc_need git

sc_step source START; sc_require_clean_tree; sc_step source OK "commit=$SC_COMMIT"
SUM=$(sc_sha256 "$PLAN")
printf 'PLAN_SHA256=%s\nACCOUNT=%s\nREGION=%s\nROOT=%s\nMODE=%s\n' "$SUM" "$ACCOUNT" "$REGION" "$ROOT" \
  "$([ "$EXEC" = true ] && echo LIVE || echo LIST_ONLY)"
TF=(terraform "-chdir=$SC_ROOT/$ROOT")
TEXT=$(timeout 120 "${TF[@]}" show -no-color "$PLAN")
sc_step targets START
printf '%s\n' "$TEXT" | grep -E 'will be destroyed|must be replaced|^Plan: |^No changes' || true
sc_step targets OK
# A destroy plan has no creates or updates. Anything else is refused.
if printf '%s\n' "$TEXT" | grep -E 'will be created|will be updated in-place|must be replaced' >/dev/null; then
  sc_die $SC_EX_REFUSED "plan is not a pure destroy plan; make it with scripts/plan.sh --destroy"
fi
if [ "$EXEC" != true ]; then
  sc_step teardown SKIP "list only (default); add --execute with the approval variable to destroy"
  exit 0
fi
sc_require_approval "$SUM"; sc_step approval OK
sc_verify_identity "$ACCOUNT" "$REGION"; sc_step identity OK
sc_step teardown START
timeout 3600 "${TF[@]}" apply -input=false -lock-timeout=60s -no-color "$PLAN"
sc_step teardown OK
printf 'NEXT: record the after-inventory with scripts/archive-evidence.sh\n'
