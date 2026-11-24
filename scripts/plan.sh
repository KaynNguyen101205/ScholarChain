#!/usr/bin/env bash
# scripts/plan.sh: fmt check, validate and a saved Terraform plan for one root. Never applies.
# Owner: infra-engineer. Needs a prior `terraform init` (provider download is the operator's step).
#
# Usage: scripts/plan.sh --root DIR --var-file FILE [--evidence-root DIR] [--destroy]
#   --root DIR           Terraform root, for example infra/terraform/runtime
#   --var-file FILE      tfvars file, kept outside the repository (no secret values belong in it)
#   --evidence-root DIR  where the run directory is created (default: ${TMPDIR:-/tmp}/scholarchain-evidence)
#   --destroy            plan a teardown (consumed by scripts/cleanup.sh)
# Output in the run directory: tfplan, plan.txt (full human-readable plan), plan.sha256,
#   plan-summary.txt (add/change/destroy counts and replaced addresses).
# Reviewers: read plan.txt in full, then pass plan.sha256 to a human for approval.
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init plan

ROOT= VARS= EVID=${SCHOLARCHAIN_EVIDENCE_ROOT:-${TMPDIR:-/tmp}/scholarchain-evidence} DESTROY=false
while [ $# -gt 0 ]; do
  case "$1" in
    --root) ROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --var-file) VARS=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-root) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --destroy) DESTROY=true; shift ;;
    --help|-h) sed -n '2,13p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$ROOT" ] && [ -n "$VARS" ] || sc_die $SC_EX_USAGE "--root and --var-file are required"
[ -d "$SC_ROOT/$ROOT" ] || sc_die $SC_EX_USAGE "root not found under the repository: $ROOT"
[ -f "$VARS" ] || sc_die $SC_EX_USAGE "var file not found: $VARS"
sc_need terraform; sc_need git

sc_step source START; sc_require_clean_tree; sc_step source OK "commit=$SC_COMMIT"
RUN=$(sc_new_run_dir "$EVID"); sc_step evidence OK "dir=$RUN"
TF=(terraform "-chdir=$SC_ROOT/$ROOT")

sc_step fmt START;      timeout 120 "${TF[@]}" fmt -check -recursive -diff;        sc_step fmt OK
sc_step validate START; timeout 300 "${TF[@]}" validate -no-color;                 sc_step validate OK
sc_step plan START
args=(plan -input=false -lock-timeout=60s -no-color -var-file="$(cd "$(dirname "$VARS")" && pwd -P)/$(basename "$VARS")" -out="$RUN/tfplan")
[ "$DESTROY" = true ] && args+=(-destroy)
timeout 1800 "${TF[@]}" "${args[@]}" | tee "$RUN/plan-apply-output.txt" >/dev/null
sc_step plan OK

"${TF[@]}" show -no-color "$RUN/tfplan" > "$RUN/plan.txt"
sc_sha256 "$RUN/tfplan" > "$RUN/plan.sha256"
{
  printf 'commit=%s root=%s destroy=%s\n' "$SC_COMMIT" "$ROOT" "$DESTROY"
  grep -E '^Plan: |^No changes' "$RUN/plan.txt" || true
  grep -E 'must be replaced|will be destroyed' "$RUN/plan.txt" | sed 's/^ *# //' || true
} > "$RUN/plan-summary.txt"
cat "$RUN/plan.txt"
sc_step summary OK "$(grep -E '^Plan: |^No changes' "$RUN/plan.txt" | head -1)"
printf 'PLAN_SHA256=%s\nPLAN_FILE=%s\nREVIEW: stateful replacements, IAM changes and high-cost resources (Neptune, ECS) in plan.txt\n' \
  "$(cat "$RUN/plan.sha256")" "$RUN/tfplan"
