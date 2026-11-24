#!/usr/bin/env bash
# scripts/deploy.sh: apply ONE approved, checksum-bound plan file. Operator script (deploy-engineer,
# after human approval). Author: infra-engineer. AUTHORED ONLY, NEVER EXECUTED.
#
# Usage: scripts/deploy.sh --root DIR --plan-file FILE --account-id ID --region REGION [--execute]
# Default is DRY RUN: it prints plan checksum, account, Region and the resource list, then stops.
# --execute applies, and only when ALL hold:
#   - the git working tree is clean (no tracked or untracked changes);
#   - SCHOLARCHAIN_APPROVED_PLAN_SHA256 equals the SHA-256 of FILE (a human set it after reading
#     plan.txt from scripts/plan.sh);
#   - the caller's credentials are in --account-id and AWS_REGION equals --region.
# No yes/force flag exists. Apply uses the saved plan file, never a fresh plan.
# After a live run: scripts/smoke-test.sh, then scripts/archive-evidence.sh.
# Related approved packages (read, not wrapped): infra/emr-b2/README.md and its ohio-candidate/
# directory describe the separately approved EMR B2 flow; this script never touches that root.
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init deploy

ROOT= PLAN= ACCOUNT= REGION= EXEC=false
while [ $# -gt 0 ]; do
  case "$1" in
    --root) ROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --plan-file) PLAN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --execute) EXEC=true; shift ;;
    --help|-h) sed -n '2,17p' "$0"; exit 0 ;;
    --yes|--force|--approve|--auto-approve|-y) sc_die $SC_EX_REFUSED "$1 is never approval" ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$ROOT" ] && [ -n "$PLAN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] \
  || sc_die $SC_EX_USAGE "--root, --plan-file, --account-id and --region are required"
[[ "$ACCOUNT" =~ ^[0-9]{12}$ ]] || sc_die $SC_EX_USAGE "account id must be 12 digits"
[ -f "$PLAN" ] || sc_die $SC_EX_USAGE "plan file not found: $PLAN"
[ -d "$SC_ROOT/$ROOT" ] || sc_die $SC_EX_USAGE "root not found under the repository: $ROOT"
sc_need terraform; sc_need git

sc_step source START; sc_require_clean_tree; sc_step source OK "commit=$SC_COMMIT"
SUM=$(sc_sha256 "$PLAN")
printf 'PLAN_SHA256=%s\nACCOUNT=%s\nREGION=%s\nROOT=%s\nMODE=%s\n' "$SUM" "$ACCOUNT" "$REGION" "$ROOT" \
  "$([ "$EXEC" = true ] && echo LIVE || echo DRY_RUN)"
TF=(terraform "-chdir=$SC_ROOT/$ROOT")
sc_step plan-contents START
timeout 120 "${TF[@]}" show -no-color "$PLAN" | grep -E '^Plan: |^No changes|must be replaced|will be destroyed|^  # ' || true
sc_step plan-contents OK

if [ "$EXEC" != true ]; then
  sc_step apply SKIP "dry run (default); add --execute with the approval variable to apply"
  exit 0
fi
sc_require_approval "$SUM"; sc_step approval OK
sc_verify_identity "$ACCOUNT" "$REGION"; sc_step identity OK
sc_step apply START
timeout 3600 "${TF[@]}" apply -input=false -lock-timeout=60s -no-color "$PLAN"
sc_step apply OK
printf 'NEXT: scripts/smoke-test.sh, then scripts/archive-evidence.sh\n'
