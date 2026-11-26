#!/usr/bin/env bash
# scripts/emr-demo-preflight.sh: READ-ONLY checks to run right before `terraform apply` of
# infra/emr-b2/demo-single. Owner: infra-engineer. It changes nothing in AWS or in Terraform.
#
# Usage: scripts/emr-demo-preflight.sh --demo-run-id ID [--login-expires-utc 2026-11-26T18:30:00Z]
#          [--min-login-minutes 120] [--bucket NAME] [--tfvars PATH] [--subnet-id ID]
#   Needs AWS_PROFILE (a profile NAME) and AWS_REGION=us-east-2 in the environment, as for every script here.
# Calls used: sts get-caller-identity, s3api list-objects-v2 (max 1 key), emr list-clusters,
#   iam get-role-policy, ec2 describe-route-tables. All read-only. Nothing else.
# Checks (any failure, including an AWS error, is fail-closed and exits 1; it prints PREFLIGHT OK only if all pass):
#   1. account 123456789012 and region us-east-2
#   2. ID is a valid demo run id, and none of its three prefixes holds a key: a LIST ERROR IS NOT AN EMPTY PREFIX
#        runs/ohio-o3-20261123-01/working/outputs/<ID>/
#        runs/ohio-o3-20261123-01/checkpoints/<ID>/
#        runs/ohio-o3-20261123-01/working/emr-logs/<ID>/
#   3. no cluster named scholarchain-demo-<ID> is active, and none exists in any terminated state still
#      listed by EMR (the run id must be fresh)
#   4. the login covers the run: at least --min-login-minutes (default 120 = 60 minute hard deadline plus
#      evidence and destroy) remain. The expiry comes from AWS_CREDENTIAL_EXPIRATION if the login tool sets it,
#      else from --login-expires-utc. This script never reads or prints credential values. With neither,
#      the check FAILS: the owner states the expiry.
#   5. no inline policy b2-demo-single-<ID> exists on role scholarchain-b2-emr-ec2 (iam get-role-policy:
#      NoSuchEntity = ok, any other outcome including an AWS error = fail)
#   6. the route table associated with the private subnet (--subnet-id, default subnet-07e8b3d0d1a879087, the
#      subnet the plan reads via data.aws_route_table.private) has no 0.0.0.0/0 route; zero or several tables
#      or any error = fail
#   7. if --tfvars PATH is given: the file is read as text only and its demo_run_id must equal ID
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init emr-demo-preflight

readonly ACCOUNT=123456789012 REGION=us-east-2 NS=ohio-o3-20261123-01
RUNID= TFVARS= SUBNET=subnet-07e8b3d0d1a879087 ROLE=scholarchain-b2-emr-ec2 BUCKET=scholarchain-b2-123456789012-us-east-2 EXPIRES=${AWS_CREDENTIAL_EXPIRATION:-} MINMIN=120
while [ $# -gt 0 ]; do
  case "$1" in
    --demo-run-id) RUNID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --login-expires-utc) EXPIRES=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --min-login-minutes) MINMIN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --tfvars) TFVARS=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --subnet-id) SUBNET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --bucket) BUCKET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --help|-h) sed -n '2,27p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$RUNID" ] || sc_die $SC_EX_USAGE "--demo-run-id is required"
[[ "$RUNID" =~ ^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$ ]] || sc_die $SC_EX_USAGE "demo run id must match ^[a-z0-9-]{8,40}$ (no leading or trailing hyphen)"
[[ "$MINMIN" =~ ^[0-9]{1,4}$ ]] || sc_die $SC_EX_USAGE "--min-login-minutes must be a number"
[[ "$SUBNET" =~ ^subnet-[0-9a-f]{8,17}$ ]] || sc_die $SC_EX_USAGE "--subnet-id must look like subnet-0123456789abcdef0"
sc_need aws; sc_need python3

export AWS_PAGER="" AWS_DEFAULT_OUTPUT=json
[ "${AWS_REGION:-${AWS_DEFAULT_REGION:-}}" = "$REGION" ] || sc_die $SC_EX_REFUSED "AWS_REGION must equal $REGION"
AWS=(aws --region "$REGION")
FAILS=0
bad() { printf '::step:: %s %s FAIL %s\n' "$SC_SCRIPT" "$1" "$2"; FAILS=$((FAILS + 1)); }

sc_step identity START
sc_verify_identity "$ACCOUNT" "$REGION"
sc_step identity OK "account=$ACCOUNT region=$REGION"

# 2. output prefixes must be empty. Any AWS error is a failure, never "empty".
sc_step prefixes START
for pfx in "runs/${NS}/working/outputs/${RUNID}/" "runs/${NS}/checkpoints/${RUNID}/" "runs/${NS}/working/emr-logs/${RUNID}/"; do
  if out=$("${AWS[@]}" s3api list-objects-v2 --bucket "$BUCKET" --prefix "$pfx" --max-keys 1 --query KeyCount --output text 2>&1); then
    if [ "$out" = 0 ]; then sc_step prefixes OK "empty $pfx"; else bad prefixes "not empty (KeyCount=$out): $pfx; use a fresh demo run id"; fi
  else
    bad prefixes "list failed for $pfx (not treated as empty): $(printf '%s' "$out" | head -c 300)"
  fi
done

# 3. cluster name: not active, and not previously used.
sc_step cluster-name START
NAME="scholarchain-demo-${RUNID}"
if out=$("${AWS[@]}" emr list-clusters --query "Clusters[?Name=='${NAME}'].[Id,Status.State]" --output text 2>&1); then
  if [ -z "$out" ]; then sc_step cluster-name OK "no cluster named $NAME in any state EMR still lists"
  else bad cluster-name "a cluster named $NAME already exists: $(printf '%s' "$out" | tr '\n\t' '; ' | head -c 300); use a fresh demo run id"; fi
else
  bad cluster-name "emr list-clusters failed: $(printf '%s' "$out" | head -c 300)"
fi

# 4. login lifetime (no credential value is read).
sc_step login START
if [ -z "$EXPIRES" ]; then
  bad login "no expiry known: set --login-expires-utc <ISO 8601 UTC> from the login tool's output, or export AWS_CREDENTIAL_EXPIRATION"
else
  if left=$(python3 -I - "$EXPIRES" <<'PY' 2>&1
import datetime as dt, sys
s = sys.argv[1].strip()
t = dt.datetime.fromisoformat(s.replace("Z", "+00:00"))
if t.tzinfo is None:
    raise SystemExit("expiry has no timezone: " + s)
print(int((t - dt.datetime.now(dt.timezone.utc)).total_seconds() // 60))
PY
  ); then
    if [ "$left" -ge "$MINMIN" ]; then sc_step login OK "minutes_left=$left needed=$MINMIN"
    else bad login "only $left minutes left, need at least $MINMIN; log in again before apply"; fi
  else
    bad login "cannot parse the expiry: $left"
  fi
fi

# 5. the inline policy name must be free on the existing role (terraform would otherwise overwrite it).
sc_step role-policy START
POLICY="b2-demo-single-${RUNID}"
if out=$("${AWS[@]}" iam get-role-policy --role-name "$ROLE" --policy-name "$POLICY" 2>&1); then
  bad role-policy "inline policy $POLICY already exists on $ROLE; use a fresh demo run id"
elif printf '%s' "$out" | grep -q 'NoSuchEntity'; then
  sc_step role-policy OK "no inline policy $POLICY on $ROLE"
else
  bad role-policy "iam get-role-policy failed with something other than NoSuchEntity: $(printf '%s' "$out" | head -c 300)"
fi

# 6. the private route table must not already have a default route (the plan adds exactly one).
sc_step route-table START
if out=$("${AWS[@]}" ec2 describe-route-tables --filters "Name=association.subnet-id,Values=${SUBNET}" \
    --query "RouteTables[].[RouteTableId, length(Routes[?DestinationCidrBlock=='0.0.0.0/0'])]" --output text 2>&1); then
  if [ "$(printf '%s\n' "$out" | grep -c .)" != 1 ]; then
    bad route-table "expected exactly one route table associated with $SUBNET, got: $(printf '%s' "$out" | tr '\n\t' '; ' | head -c 300)"
  elif [ "$(printf '%s' "$out" | awk '{print $2}')" = 0 ]; then
    sc_step route-table OK "no 0.0.0.0/0 route in $(printf '%s' "$out" | awk '{print $1}') (subnet $SUBNET)"
  else
    bad route-table "route table $(printf '%s' "$out" | awk '{print $1}') for $SUBNET already has a 0.0.0.0/0 route"
  fi
else
  bad route-table "ec2 describe-route-tables failed: $(printf '%s' "$out" | head -c 300)"
fi

# 7. optional tfvars file: read as text, never sourced; its demo_run_id must equal the one passed here.
if [ -n "$TFVARS" ]; then
  sc_step tfvars START
  if [ ! -r "$TFVARS" ]; then
    bad tfvars "cannot read $TFVARS"
  else
    TFID=$(sed -n 's/^[[:space:]]*demo_run_id[[:space:]]*=[[:space:]]*"\([^"]*\)".*$/\1/p' "$TFVARS" | head -n 2)
    if [ "$(printf '%s\n' "$TFID" | grep -c .)" != 1 ]; then bad tfvars "$TFVARS must set demo_run_id exactly once as a quoted string"
    elif [ "$TFID" = "$RUNID" ]; then sc_step tfvars OK "demo_run_id in $TFVARS equals $RUNID"
    else bad tfvars "demo_run_id in $TFVARS ($TFID) differs from --demo-run-id ($RUNID)"; fi
  fi
fi

if [ "$FAILS" -eq 0 ]; then
  sc_step preflight OK "PREFLIGHT OK for demo run id $RUNID"
  printf 'PREFLIGHT OK\n'
else
  sc_step preflight FAIL "$FAILS check(s) failed"
  printf 'PREFLIGHT FAILED\n'
  exit 1
fi
