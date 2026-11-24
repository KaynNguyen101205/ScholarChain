#!/usr/bin/env bash
# scripts/deploy.sh: applies ONE approved, checksum-bound Terraform plan. Operator script: only
# deploy-engineer runs it, after human approval. Owner (author): infra-engineer. See --help.
#
# P13 status: the live path below is AUTHORED AND NEVER EXECUTED. Its first execution needs a
# ratified approval contract (HD-3), published Phase 12 outputs, and a human-approved Phase 14
# work order.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/deploy.sh --env NAME --account-id ID --region REGION --plan-dir DIR
                         --package-manifest FILE [--approval FILE] [--dry-run]
                         [--max-plan-age-minutes N] [--apply-timeout-seconds N]
                         [--evidence-dir DIR]
       scripts/deploy.sh --help

Refuses (exit 4), before any mutation:
  - a dirty working tree: tracked content, mode or type that differs from HEAD (compared
    without Git filters), a staged change, an assume-unchanged or skip-worktree entry, or ANY
    untracked file, ignored or not, outside the generated-output allowlist (target/
    directories, .bsp/, terraform .terraform/, the test marker; see sc_git_dirty in
    scripts/lib/common.sh);
  - a missing (live), malformed, mismatched, self-asserted (approved=true) or expired approval;
  - a plan whose SHA-256 differs from plan-meta.json or from the approval;
  - a plan-meta.json whose SHA-256 differs from the approval's bindings.planMetaSha256
    (PLAN_META_NOT_APPROVED), checked before any decision reads plan meta; plan meta records
    the plan-summary.json SHA-256, so the summary is bound through it;
  - committed human evidence that does not quote the approval ID, the source commit, every
    bound hash (planSha256, planMetaSha256, packageManifestSha256) and the recordDigest;
  - a plan or package manifest made at another commit than the reviewed commit, or from a dirty
    tree; a plan older than the age bound;
  - HEAD that is neither the reviewed commit nor an evidence-only descendant of it;
  - an environment, account or Region that differs from the plan, approval or credentials;
  - any yes/force/approve flag: such a flag is never approval.
Pending (exit 3): a plan that changes ECS services or task definitions while no registry digest
is published (D-13); no Terraform configuration (D-14).

Reviewed commit: the approval's bindings.sourceCommit S (HEAD when no approval is given). The
plan and the package manifest must have been made at S from a clean tree. The human approval
evidence quotes S, so it is committed after S; HEAD may therefore be S or a descendant of S whose
diff from S touches only the approval's evidence path (an added or modified regular file under
docs/agent-runs/, never phase-05; no other path, deletion, rename or mode change). This script
gathers the facts read-only (git merge-base --is-ancestor S HEAD; git diff-tree -r -z
--no-renames --no-abbrev S HEAD) and scripts/lib/approval.py decides.

recordDigest: the SHA-256 (lowercase hex) of
  json.dumps(R, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
where R is the parsed approval record with provenance.evidence removed. It covers context,
bindings, scope.targets, costBounds, approver, approvedAt and expiresAt, so a record re-issued
with another validity window or larger bounds is refused. Print it with
`python3 -I -B scripts/lib/approval.py digest --record FILE`; the exact rule is in
`python3 -I -B scripts/lib/approval.py --help`.

Not checked here (a reviewer checks it): costBounds are NOT compared with the plan. The plan
summary has no cost estimate; compare its highCostResources and capacity changes with the
approval's costBounds before signing. Human authorship of the evidence is not verifiable here.

Steps: preflight, evidence, source (HEAD, dirty), inputs (private copies of tfplan, plan-meta,
plan-summary, package manifest and approval, hashed after copying), approval (evidence path
committed at HEAD; ancestry facts when HEAD is not S), gate (scripts/lib/operator_gate.py
deploy). --dry-run stops here.
Live only: identity (sts account), HEAD and dirty re-check, init, ecs-before (PROPOSED outputs
ecs_cluster_name and ecs_service_names_csv), apply (terraform apply -input=false of the copied
plan file, never a fresh plan), ecs-after, deployment-record.json for rollback.sh, then
SMOKE=PENDING(D-19): the operator runs scripts/smoke-test.sh with the deployed URLs.

Options:
  --env NAME / --account-id ID / --region REGION   target context (required)
  --plan-dir DIR              a plan.sh run directory holding tfplan, plan-meta.json and
                              plan-summary.json (required)
  --package-manifest FILE     package.sh manifest (required)
  --approval FILE             scholarchain-approval-v1 record, action deploy (required live)
  --dry-run                   validate everything and stop before any mutation
  --max-plan-age-minutes N    plan staleness bound (default 60, 1..1440)
  --apply-timeout-seconds N   bound for terraform apply (default 3600, 60..14400)
  --evidence-dir DIR          new run directory outside tracked source
  --help                      this text

Exit codes: 0 applied (or dry run valid, or nothing to apply), 1 gate or apply failure,
2 usage, 3 pending dependency, 4 refused, 124 timeout.
Evidence labels: DRY_RUN (--dry-run), REAL_INTEGRATED (live).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_AWS_DEPLOY_PROFILE (profile
  NAME, exported as AWS_PROFILE when set); the script exports AWS_REGION, AWS_DEFAULT_REGION,
  TF_IN_AUTOMATION, TF_INPUT=0 and CHECKPOINT_DISABLE for its children.
Validators: scripts/lib/operator_gate.py (deploy, deployment-record), scripts/lib/approval.py
  (evidence-path), scripts/lib/repo_gates.py (context, evidence-dir).
Pending dependencies: D-13, D-14, D-15, D-16 (approval contract ratification), D-17, D-19.
EOF
}

ENVN= ACCOUNT= REGION= PLAN_DIR= PKG= APPROVAL= DRY=false MAXAGE=60 ATIMEOUT=3600 EVID=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init deploy
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --env) ENVN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --env=*) ENVN=${1#*=}; shift ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id=*) ACCOUNT=${1#*=}; shift ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region=*) REGION=${1#*=}; shift ;;
    --plan-dir) PLAN_DIR=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --plan-dir=*) PLAN_DIR=${1#*=}; shift ;;
    --package-manifest) PKG=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --package-manifest=*) PKG=${1#*=}; shift ;;
    --approval) APPROVAL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --approval=*) APPROVAL=${1#*=}; shift ;;
    --max-plan-age-minutes) MAXAGE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-plan-age-minutes=*) MAXAGE=${1#*=}; shift ;;
    --apply-timeout-seconds) ATIMEOUT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --apply-timeout-seconds=*) ATIMEOUT=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --dry-run) DRY=true; shift ;;
    *) usage >&2; printf 'deploy.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] && [ -n "$PLAN_DIR" ] && [ -n "$PKG" ] ||
  { printf 'deploy.sh: --env, --account-id, --region, --plan-dir and --package-manifest are required\n' >&2; exit 2; }
[[ $MAXAGE =~ ^[0-9]{1,4}$ ]] && [ "$MAXAGE" -ge 1 ] && [ "$MAXAGE" -le 1440 ] || { printf 'deploy.sh: --max-plan-age-minutes must be 1..1440\n' >&2; exit 2; }
[[ $ATIMEOUT =~ ^[0-9]{1,5}$ ]] && [ "$ATIMEOUT" -ge 60 ] && [ "$ATIMEOUT" -le 14400 ] || { printf 'deploy.sh: --apply-timeout-seconds must be 60..14400\n' >&2; exit 2; }
if [ "$DRY" = true ]; then SC_LABEL=DRY_RUN; MODE=dry-run; else SC_LABEL=REAL_INTEGRATED; MODE=live; fi
if [ "$MODE" = live ] && [ -z "$APPROVAL" ]; then
  sc_step approval FAIL approval-missing
  sc_die 4 "live deployment requires --approval (scholarchain-approval-v1, action deploy)"
fi

sc_step preflight START
sc_need_tool git "git is required"
sc_need_tool sha256sum "sha256sum is required"
if [ "$MODE" = live ]; then
  sc_need_tool terraform "terraform is required to apply"
  sc_need_tool aws "the AWS CLI is required to confirm the account and read ECS revisions"
fi
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" >/dev/null || { sc_step preflight FAIL invalid-context; exit 4; }
ROOT_DIR=$SC_ROOT/infra/terraform/environments/$ENVN
if [ ! -d "$ROOT_DIR" ] || ! compgen -G "$ROOT_DIR/*.tf" >/dev/null; then
  sc_step preflight PENDING "PENDING(D-14) no-terraform-configuration-for-$ENVN"
  exit 3
fi
ROOT_DIR=$(cd "$ROOT_DIR" && pwd -P)
[ "$ROOT_DIR" = "$(cd "$SC_ROOT/infra/terraform/environments" && pwd -P)/$ENVN" ] || { sc_step preflight FAIL root-escapes-environments; exit 4; }
sc_step preflight OK

sc_evidence_init true "$EVID"

sc_step source START
HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
DIRTY=$(sc_git_dirty)
NOW=$(sc_now)
printf 'source-commit: %s\nsource-dirty: %s\nmode: %s\nenvironment: %s\naccount: %s\nregion: %s\n' "$HEAD" "$DIRTY" "$MODE" "$ENVN" "$ACCOUNT" "$REGION" >>"$SC_RUN_DIR/EVIDENCE.txt"
if [ "$DIRTY" != false ]; then
  sc_step source FAIL dirty-tree
  sc_finish 4 "refused: the working tree is dirty"
fi
sc_step source OK "commit=$HEAD"

sc_step inputs START
PLAN_COPY=$(sc_copy_in "$PLAN_DIR/tfplan" tfplan) || sc_finish 2 "missing or unreadable input: tfplan"
chmod 600 "$PLAN_COPY"
META_COPY=$(sc_copy_in "$PLAN_DIR/plan-meta.json" plan-meta.json) || sc_finish 2 "missing or unreadable input: plan-meta.json"
SUMMARY_COPY=$(sc_copy_in "$PLAN_DIR/plan-summary.json" plan-summary.json) || sc_finish 2 "missing or unreadable input: plan-summary.json"
PKG_COPY=$(sc_copy_in "$PKG" package-manifest.json) || sc_finish 2 "missing or unreadable input: package-manifest.json"
PLAN_SHA=$(sc_sha256 "$PLAN_COPY")
META_SHA=$(sc_sha256 "$META_COPY")
SUMMARY_SHA=$(sc_sha256 "$SUMMARY_COPY")
PKG_SHA=$(sc_sha256 "$PKG_COPY")
SC_APPROVAL_ARGS=()
APPROVAL_SHA=none
if [ -n "$APPROVAL" ]; then
  APPROVAL_COPY=$(sc_copy_in "$APPROVAL" approval.json) || sc_finish 2 "missing or unreadable input: approval.json"
  APPROVAL_SHA=$(sc_sha256 "$APPROVAL_COPY")
fi
printf 'plan-sha256: %s\nplan-meta-sha256: %s\nplan-summary-sha256: %s\npackage-manifest-sha256: %s\napproval-sha256: %s\n' "$PLAN_SHA" "$META_SHA" "$SUMMARY_SHA" "$PKG_SHA" "$APPROVAL_SHA" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step inputs OK "plan-sha256=$PLAN_SHA"

if [ -n "$APPROVAL" ]; then
  sc_step approval START
  sc_approval_args "$APPROVAL_COPY" "$HEAD"
  sc_step approval OK "evidence-committed-at-HEAD"
fi

sc_step gate START
GATE_FACTS=$SC_RUN_DIR/gate.facts
rc=0
sc_py operator_gate deploy --mode "$MODE" --head "$HEAD" --dirty "$DIRTY" --now "$NOW" --env "$ENVN" --account "$ACCOUNT" \
  --region "$REGION" --plan-meta "$META_COPY" --plan-summary "$SUMMARY_COPY" --plan-summary-sha256 "$SUMMARY_SHA" \
  --plan-sha256 "$PLAN_SHA" --package-manifest "$PKG_COPY" --package-manifest-sha256 "$PKG_SHA" \
  --max-plan-age-minutes "$MAXAGE" "${SC_APPROVAL_ARGS[@]}" >"$GATE_FACTS" || rc=$?
cat "$GATE_FACTS"
cat "$GATE_FACTS" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_facts "$GATE_FACTS" VERDICT APPROVAL_ID PLAN_DETAILED_EXITCODE REVIEWED_COMMIT HEAD_RELATION PLAN_META_SHA256
case "$rc" in
  0)
    # The gate hashed the plan-meta bytes it parsed; they must be the copy hashed above.
    [ "$SC_F_PLAN_META_SHA256" = "$META_SHA" ] || { sc_step gate FAIL plan-meta-hash-differs; sc_finish 4 "the gate parsed other plan-meta bytes than the copy this script hashed"; }
    sc_step gate OK "verdict=$SC_F_VERDICT"
    ;;
  3) sc_step gate PENDING "verdict=$SC_F_VERDICT"; sc_finish 3 "pending dependency; nothing was applied" ;;
  *) sc_step gate FAIL "exit=$rc"; sc_finish "$rc" "refused before any mutation" ;;
esac

if [ "$MODE" = dry-run ]; then
  sc_step apply SKIP-NOT-ALLOWED dry-run
  sc_finish 0 "DRY_RUN valid; no mutation was attempted"
fi
if [ "$SC_F_VERDICT" = NOTHING_TO_APPLY ]; then
  sc_step apply SKIP-NOT-ALLOWED "plan-has-no-changes"
  sc_finish 0 "nothing to apply"
fi
[ "$SC_F_VERDICT" = DEPLOY_ALLOWED ] || sc_finish 1 "unexpected gate verdict"

# ------------------------------------------------------------------------------------------
# LIVE PATH. Authored for Phase 14; never executed in P13 (HD-1). Reached only with a valid,
# unexpired approval bound to this plan, package, commit and context.
# ------------------------------------------------------------------------------------------
export AWS_REGION=$REGION AWS_DEFAULT_REGION=$REGION TF_IN_AUTOMATION=1 TF_INPUT=0 CHECKPOINT_DISABLE=1
if [ -n "${SCHOLARCHAIN_AWS_DEPLOY_PROFILE:-}" ]; then export AWS_PROFILE=$SCHOLARCHAIN_AWS_DEPLOY_PROFILE; fi
TF=(terraform -chdir="$ROOT_DIR")

sc_step identity START
OBSERVED=$(sc_retry_read aws-sts-identity 3 2 60 aws sts get-caller-identity --query Account --output text </dev/null) || sc_finish 1 "could not read the caller identity"
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" --observed-account "$OBSERVED" >/dev/null ||
  { sc_step identity FAIL account-mismatch; sc_finish 4 "the deploy credentials do not belong to --account-id"; }
sc_step identity OK

[ "$(sc_git_dirty)" = false ] || { sc_step source FAIL dirty-before-apply; sc_finish 4 "the tree changed during the run"; }
[ "$(sc_git_head)" = "$HEAD" ] || { sc_step source FAIL head-moved-before-apply; sc_finish 4 "HEAD changed during the run"; }
[[ $SC_F_REVIEWED_COMMIT =~ ^[0-9a-f]{40}$ ]] || sc_finish 1 "the gate did not report the reviewed commit"

sc_step init START
rc=0
sc_tee "$SC_RUN_DIR/init.txt" sc_timeout 900 "${TF[@]}" init -input=false -no-color -lock-timeout=120s </dev/null || rc=$?
[ "$rc" -eq 0 ] || { sc_step init FAIL "exit=$rc"; sc_finish 1 "terraform init failed"; }
sc_step init OK

ecs_revisions() { # prints one NAME=ARN line per service, or fails
  local cluster=$1 svc arn
  shift
  for svc in "$@"; do
    arn=$(sc_retry_read ecs-describe 3 2 60 aws ecs describe-services --cluster "$cluster" --services "$svc" \
      --query 'services[0].taskDefinition' --output text </dev/null) || return 1
    printf '%s=%s\n' "$svc" "$arn"
  done
}

sc_step ecs-before START
CLUSTER=$(sc_retry_read tf-output-read 2 2 120 "${TF[@]}" output -raw ecs_cluster_name </dev/null) || CLUSTER=
SERVICES_CSV=$(sc_retry_read tf-output-read 2 2 120 "${TF[@]}" output -raw ecs_service_names_csv </dev/null) || SERVICES_CSV=
SERVICES=()
[ -n "$SERVICES_CSV" ] && IFS=',' read -r -a SERVICES <<<"$SERVICES_CSV"
BEFORE=()
if [ -n "$CLUSTER" ] && [ "${#SERVICES[@]}" -gt 0 ]; then
  BEFORE_TXT=$(ecs_revisions "$CLUSTER" "${SERVICES[@]}") || sc_finish 1 "could not read ECS revisions before apply"
  mapfile -t BEFORE <<<"$BEFORE_TXT"
  sc_step ecs-before OK "services=${#SERVICES[@]}"
else
  sc_step ecs-before PENDING "D-17 outputs ecs_cluster_name/ecs_service_names_csv are not published; rollback targets will be unavailable"
fi

sc_step apply START
APPLIED_AT=$(sc_now)
rc=0
sc_tee "$SC_RUN_DIR/apply.txt" sc_timeout "$ATIMEOUT" "${TF[@]}" apply -input=false -no-color -lock-timeout=120s "$PLAN_COPY" </dev/null || rc=$?
STATUS=APPLIED
[ "$rc" -eq 0 ] || STATUS=APPLY_FAILED
sc_step apply "$([ "$rc" -eq 0 ] && echo OK || echo FAIL)" "exit=$rc"

if [ "${#BEFORE[@]}" -gt 0 ]; then
  sc_step ecs-after START
  AFTER=()
  AFTER_TXT=$(ecs_revisions "$CLUSTER" "${SERVICES[@]}") || AFTER_TXT=
  mapfile -t AFTER <<<"$AFTER_TXT"
  [ "${#AFTER[@]}" -eq "${#BEFORE[@]}" ] && [ -n "$AFTER_TXT" ] || { sc_step ecs-after FAIL revisions-unreadable; sc_finish 1 "applied (exit $rc) but ECS revisions after apply are unreadable; no deployment record"; }
  SERVICE_ARGS=()
  for i in "${!BEFORE[@]}"; do
    name=${BEFORE[$i]%%=*}
    SERVICE_ARGS+=(--service "$name=${BEFORE[$i]#*=}=${AFTER[$i]#*=}")
  done
  if sc_py operator_gate deployment-record --label REAL_INTEGRATED --deployment-id "dep-$(sc_rand_hex 16)" --commit "$SC_F_REVIEWED_COMMIT" \
    --env "$ENVN" --account "$ACCOUNT" --region "$REGION" --plan-sha256 "$PLAN_SHA" --approval-id "$SC_F_APPROVAL_ID" \
    --applied-at "$APPLIED_AT" --status "$STATUS" --cluster "$CLUSTER" "${SERVICE_ARGS[@]}" >"$SC_RUN_DIR/deployment-record.json"; then
    sc_step ecs-after OK "record=$SC_RUN_DIR/deployment-record.json"
  else
    sc_step ecs-after FAIL deployment-record-invalid
  fi
fi

sc_step smoke PENDING "D-19: run scripts/smoke-test.sh --label REAL_INTEGRATED with the deployed URLs, approved auth and release smoke data"
[ "$rc" -eq 0 ] || sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "terraform apply failed (exit $rc); see apply.txt"
sc_finish 0 "applied plan $PLAN_SHA from reviewed commit $SC_F_REVIEWED_COMMIT (HEAD $HEAD, $SC_F_HEAD_RELATION)"
