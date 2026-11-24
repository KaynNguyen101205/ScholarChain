#!/usr/bin/env bash
# scripts/rollback.sh: returns ONE ECS service to the prior task-definition revision recorded by a
# deployment record, then runs the smoke test. Operator script: deploy-engineer or
# incident-responder, after human approval. Owner (author): infra-engineer. See --help.
#
# P13 status: the live path below is AUTHORED AND NEVER EXECUTED (HD-1).
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/rollback.sh --env NAME --account-id ID --region REGION
                           --deployment-record FILE --service NAME --target-revision ARN
                           [--approval FILE] [--dry-run] [--wait-timeout-seconds N]
                           [--query-url U --evidence-url U --graph-url U --auth-header-file F
                            --smoke-data F [--metrics-url U]]
                           [--evidence-dir DIR]
       scripts/rollback.sh --help

The target must be the taskDefinitionBefore that a prior deploy.sh run recorded for that
service in deployment-record.json (scholarchain-deployment-record-v1). Any other revision is
refused.

Refuses (exit 4) before any mutation: a dirty tree; a missing (live), malformed, mismatched,
self-asserted or expired approval (action rollback, scope.targets exactly
["<service>=<ARN>"], bindings.deploymentRecordSha256); committed human evidence that does not
quote the approval ID, the source commit, deploymentRecordSha256 and the recordDigest; a
deployment record whose evidenceLabel is not a known label (BAD_LABEL), or, live, is not
REAL_INTEGRATED (FIXTURE_NOT_LIVE); a record or target for another environment, account or
Region; a target that is not the recorded prior revision; any yes/force/approve flag.

recordDigest: the SHA-256 (lowercase hex) of
  json.dumps(R, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
where R is the parsed approval record with provenance.evidence removed; it binds context,
scope, costBounds, approver and the validity window to the evidence. Print it with
`python3 -I -B scripts/lib/approval.py digest --record FILE`; the exact rule is in
`python3 -I -B scripts/lib/approval.py --help`.
Not checked here (a reviewer checks it): costBounds are NOT compared with the rollback, and
human authorship of the evidence is not verifiable here.

Steps: preflight, evidence, source, inputs (private copy of the record, hashed), approval,
gate (scripts/lib/operator_gate.py rollback); --dry-run stops here. Live only: identity (sts),
update-service (aws ecs update-service --task-definition <ARN>), wait (aws ecs wait
services-stable, bounded), confirm (describe-services shows the target), smoke
(scripts/smoke-test.sh --label REAL_INTEGRATED with the smoke options; without them the
rollback ends PENDING, exit 3).

Options:
  --env/--account-id/--region     target context (required)
  --deployment-record FILE        deploy.sh deployment-record.json (required)
  --service NAME                  ECS service to roll back (required)
  --target-revision ARN           prior task definition ARN from the record (required)
  --approval FILE                 approval record (required live)
  --dry-run                       validate and stop before any mutation
  --wait-timeout-seconds N        bound for services-stable (default 900, 60..3600)
  smoke options                   passed unchanged to scripts/smoke-test.sh
  --evidence-dir DIR              new run directory outside tracked source
  --help                          this text

Exit codes: 0 rolled back and smoke passed (or dry run valid), 1 failure, 2 usage, 3 pending
(smoke inputs absent), 4 refused, 124 timeout.
Evidence labels: DRY_RUN (--dry-run), REAL_INTEGRATED (live).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_AWS_DEPLOY_PROFILE.
Validators: scripts/lib/operator_gate.py (rollback), scripts/lib/approval.py (evidence-path),
  scripts/lib/repo_gates.py (context, evidence-dir).
Pending dependencies: D-16 (approval contract), D-17 (ECS names and prior-revision record),
  D-19 (deployed URLs) and D-AUTH (deployed auth) for the smoke step.
EOF
}

ENVN= ACCOUNT= REGION= RECORD= SERVICE= TARGET= APPROVAL= DRY=false WAIT=900 EVID=
SMOKE_ARGS=()
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init rollback
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --env) ENVN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --env=*) ENVN=${1#*=}; shift ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id=*) ACCOUNT=${1#*=}; shift ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region=*) REGION=${1#*=}; shift ;;
    --deployment-record) RECORD=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --deployment-record=*) RECORD=${1#*=}; shift ;;
    --service) SERVICE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --service=*) SERVICE=${1#*=}; shift ;;
    --target-revision) TARGET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --target-revision=*) TARGET=${1#*=}; shift ;;
    --approval) APPROVAL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --approval=*) APPROVAL=${1#*=}; shift ;;
    --wait-timeout-seconds) WAIT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --wait-timeout-seconds=*) WAIT=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --query-url | --evidence-url | --graph-url | --auth-header-file | --smoke-data | --metrics-url)
      SMOKE_ARGS+=("$1" "$(sc_arg "$1" "${2:-}")"); shift 2 ;;
    --query-url=* | --evidence-url=* | --graph-url=* | --auth-header-file=* | --smoke-data=* | --metrics-url=*)
      SMOKE_ARGS+=("$1"); shift ;;
    --dry-run) DRY=true; shift ;;
    *) usage >&2; printf 'rollback.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] && [ -n "$RECORD" ] && [ -n "$SERVICE" ] && [ -n "$TARGET" ] ||
  { printf 'rollback.sh: --env, --account-id, --region, --deployment-record, --service and --target-revision are required\n' >&2; exit 2; }
[[ $WAIT =~ ^[0-9]{1,4}$ ]] && [ "$WAIT" -ge 60 ] && [ "$WAIT" -le 3600 ] || { printf 'rollback.sh: --wait-timeout-seconds must be 60..3600\n' >&2; exit 2; }
if [ "$DRY" = true ]; then SC_LABEL=DRY_RUN; MODE=dry-run; else SC_LABEL=REAL_INTEGRATED; MODE=live; fi
if [ "$MODE" = live ] && [ -z "$APPROVAL" ]; then
  sc_step approval FAIL approval-missing
  sc_die 4 "live rollback requires --approval (scholarchain-approval-v1, action rollback)"
fi

sc_step preflight START
sc_need_tool git "git is required"
sc_need_tool sha256sum "sha256sum is required"
[ "$MODE" = dry-run ] || sc_need_tool aws "the AWS CLI is required for the ECS update"
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" >/dev/null || { sc_step preflight FAIL invalid-context; exit 4; }
sc_step preflight OK

sc_evidence_init true "$EVID"

sc_step source START
HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
DIRTY=$(sc_git_dirty)
NOW=$(sc_now)
printf 'source-commit: %s\nsource-dirty: %s\nmode: %s\nservice: %s\ntarget-revision: %s\n' "$HEAD" "$DIRTY" "$MODE" "$SERVICE" "$TARGET" >>"$SC_RUN_DIR/EVIDENCE.txt"
[ "$DIRTY" = false ] || { sc_step source FAIL dirty-tree; sc_finish 4 "refused: the working tree is dirty"; }
sc_step source OK "commit=$HEAD"

sc_step inputs START
RECORD_COPY=$(sc_copy_in "$RECORD" deployment-record.json) || sc_finish 2 "missing or unreadable input: deployment record"
RECORD_SHA=$(sc_sha256 "$RECORD_COPY")
SC_APPROVAL_ARGS=()
if [ -n "$APPROVAL" ]; then
  APPROVAL_COPY=$(sc_copy_in "$APPROVAL" approval.json) || sc_finish 2 "missing or unreadable input: approval"
  printf 'approval-sha256: %s\n' "$(sc_sha256 "$APPROVAL_COPY")" >>"$SC_RUN_DIR/EVIDENCE.txt"
fi
printf 'deployment-record-sha256: %s\n' "$RECORD_SHA" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step inputs OK "deployment-record-sha256=$RECORD_SHA"

if [ -n "$APPROVAL" ]; then
  sc_step approval START
  sc_approval_args "$APPROVAL_COPY" "$HEAD"
  sc_step approval OK "evidence-committed-at-HEAD"
fi

sc_step gate START
GATE_FACTS=$SC_RUN_DIR/gate.facts
rc=0
sc_py operator_gate rollback --mode "$MODE" --head "$HEAD" --dirty "$DIRTY" --now "$NOW" --env "$ENVN" --account "$ACCOUNT" \
  --region "$REGION" --deployment-record "$RECORD_COPY" --deployment-record-sha256 "$RECORD_SHA" --service "$SERVICE" \
  --target-revision "$TARGET" "${SC_APPROVAL_ARGS[@]}" >"$GATE_FACTS" || rc=$?
cat "$GATE_FACTS"
cat "$GATE_FACTS" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_facts "$GATE_FACTS" VERDICT CLUSTER
[ "$rc" -eq 0 ] || { sc_step gate FAIL "exit=$rc"; sc_finish "$rc" "refused before any mutation"; }
sc_step gate OK "verdict=$SC_F_VERDICT"

if [ "$MODE" = dry-run ]; then
  sc_step update-service SKIP-NOT-ALLOWED dry-run
  sc_finish 0 "DRY_RUN valid; no mutation was attempted"
fi
[ "$SC_F_VERDICT" = ROLLBACK_ALLOWED ] || sc_finish 1 "unexpected gate verdict"

# ------------------------------------------------------------------------------------------
# LIVE PATH. Authored for Phase 14; never executed in P13 (HD-1).
# ------------------------------------------------------------------------------------------
export AWS_REGION=$REGION AWS_DEFAULT_REGION=$REGION
if [ -n "${SCHOLARCHAIN_AWS_DEPLOY_PROFILE:-}" ]; then export AWS_PROFILE=$SCHOLARCHAIN_AWS_DEPLOY_PROFILE; fi

sc_step identity START
OBSERVED=$(sc_retry_read aws-sts-identity 3 2 60 aws sts get-caller-identity --query Account --output text </dev/null) || sc_finish 1 "could not read the caller identity"
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" --observed-account "$OBSERVED" >/dev/null ||
  { sc_step identity FAIL account-mismatch; sc_finish 4 "the credentials do not belong to --account-id"; }
sc_step identity OK

sc_step update-service START
rc=0
sc_tee "$SC_RUN_DIR/update-service.txt" sc_timeout 120 aws ecs update-service --cluster "$SC_F_CLUSTER" --service "$SERVICE" \
  --task-definition "$TARGET" --no-cli-pager --query 'service.taskDefinition' --output text </dev/null || rc=$?
[ "$rc" -eq 0 ] || { sc_step update-service FAIL "exit=$rc"; sc_finish 1 "update-service failed (not retried)"; }
sc_step update-service OK

sc_step wait START
rc=0
sc_timeout "$WAIT" aws ecs wait services-stable --cluster "$SC_F_CLUSTER" --services "$SERVICE" </dev/null || rc=$?
[ "$rc" -eq 0 ] || { sc_step wait FAIL "exit=$rc"; sc_finish "$([ "$rc" -eq 124 ] && echo 124 || echo 1)" "the service did not become stable"; }
sc_step wait OK

sc_step confirm START
NOW_ARN=$(sc_retry_read ecs-describe 3 2 60 aws ecs describe-services --cluster "$SC_F_CLUSTER" --services "$SERVICE" \
  --query 'services[0].taskDefinition' --output text </dev/null) || sc_finish 1 "could not confirm the revision"
[ "$NOW_ARN" = "$TARGET" ] || { sc_step confirm FAIL revision-differs; sc_finish 1 "the service does not run the target revision"; }
sc_step confirm OK "revision=$TARGET"

sc_step smoke START
if [ "${#SMOKE_ARGS[@]}" -eq 0 ]; then
  sc_step smoke PENDING "D-19/D-AUTH: no smoke inputs supplied"
  sc_finish 3 "rolled back; smoke test not run"
fi
rc=0
bash "$SC_ROOT/scripts/smoke-test.sh" --label REAL_INTEGRATED --evidence-dir "$SC_RUN_DIR/smoke" "${SMOKE_ARGS[@]}" </dev/null || rc=$?
case "$rc" in
  0) sc_step smoke OK ;;
  3) sc_step smoke PENDING "exit=3"; sc_finish 3 "rolled back; smoke incomplete" ;;
  *) sc_step smoke FAIL "exit=$rc"; sc_finish 1 "rolled back; smoke failed (exit $rc)" ;;
esac
sc_finish 0 "rolled back $SERVICE to $TARGET; smoke passed"
