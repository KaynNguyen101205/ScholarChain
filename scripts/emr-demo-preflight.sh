#!/usr/bin/env bash
# scripts/emr-demo-preflight.sh: READ-ONLY checks to run right before `terraform apply` of
# infra/emr-b2/demo-single. Owner: infra-engineer. It changes nothing in AWS or in Terraform.
#
# Usage: scripts/emr-demo-preflight.sh --demo-run-id ID [--login-expires-utc 2026-11-26T18:30:00Z]
#          [--min-login-minutes 120] [--bucket NAME] [--tfvars PATH] [--subnet-id ID] [--root demo-single|demo-nonat] [--vpc-id ID]
#   --root (default demo-single: behavior unchanged, checks 1 to 7 only) selects the root. It sets the inline policy name
#   checked in 5 (b2-<root>-<ID>) and, for demo-nonat, ADDS check 8 (below). --vpc-id defaults to vpc-0ce56f5bff529ff7e.
#   8. demo-nonat only (read-only describe calls; any error is a FAIL):
#      a. the private route table has no default-style route: 0.0.0.0/0, ::/0, 0.0.0.0/1, 128.0.0.0/1, ::/1, 8000::/1
#      b. the subnet is in --vpc-id and its AZ is printed
#      c. no existing interface endpoint with private DNS for elasticmapreduce, sts, ec2, monitoring or logs in the VPC
#      d. all five services are offered in the subnet AZ (describe-vpc-endpoint-services)
#      e. the VPC DHCP options have no custom domain-name-servers (AmazonProvidedDNS or unset)
#      f. info only: network interface counts by type and description (other tenants of the VPC, which private DNS also affects)
#   Extra calls for 8: ec2 describe-vpc-endpoints, describe-subnets, describe-vpc-endpoint-services, describe-vpcs,
#   describe-dhcp-options, describe-network-interfaces, describe-route-tables.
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
. "$(dirname "${BASH_SOURCE[0]}")/lib/emr-common.sh"
sc_init emr-demo-preflight

readonly ACCOUNT=123456789012 REGION=us-east-2 NS=ohio-o3-20261123-01
RUNID= TFVARS= ROOT_NAME=demo-single VPC=vpc-0ce56f5bff529ff7e SUBNET=subnet-07e8b3d0d1a879087 ROLE=scholarchain-b2-emr-ec2 BUCKET=scholarchain-b2-123456789012-us-east-2 EXPIRES=${AWS_CREDENTIAL_EXPIRATION:-} MINMIN=120
while [ $# -gt 0 ]; do
  case "$1" in
    --demo-run-id) RUNID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --login-expires-utc) EXPIRES=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --min-login-minutes) MINMIN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --tfvars) TFVARS=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --subnet-id) SUBNET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --bucket) BUCKET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --root) ROOT_NAME=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --vpc-id) VPC=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --help|-h) sed -n '2,38p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$RUNID" ] || sc_die $SC_EX_USAGE "--demo-run-id is required"
case "$ROOT_NAME" in demo-single | demo-nonat) ;; *) sc_die $SC_EX_USAGE "--root must be demo-single or demo-nonat" ;; esac
[[ "$RUNID" =~ ^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$ ]] || sc_die $SC_EX_USAGE "demo run id must match ^[a-z0-9-]{8,40}$ (no leading or trailing hyphen)"
[[ "$MINMIN" =~ ^[0-9]{1,4}$ ]] || sc_die $SC_EX_USAGE "--min-login-minutes must be a number"
[[ "$VPC" =~ ^vpc-[0-9a-f]{8,17}$ ]] || sc_die $SC_EX_USAGE "--vpc-id must look like vpc-0123456789abcdef0"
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
POLICY="b2-${ROOT_NAME}-${RUNID}"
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

# 8. demo-nonat only: the VPC must really be able to host an internet-less run with interface endpoints.
#    All read-only describe calls. Any AWS error, parse error or unexpected shape is a FAIL, never a pass.
if [ "$ROOT_NAME" = demo-nonat ]; then
  SERVICES=(elasticmapreduce sts ec2 monitoring logs)
  SVC_NAMES=(); for s in "${SERVICES[@]}"; do SVC_NAMES+=("com.amazonaws.${REGION}.${s}"); done

  # 8a. no default-style route on the private table: IPv4 or IPv6 default, or either half (/1) of a default.
  sc_step nonat-routes START
  if out=$("${AWS[@]}" ec2 describe-route-tables --filters "Name=association.subnet-id,Values=${SUBNET}" --output json 2>&1); then
    if res=$(printf '%s' "$out" | python3 -I -c '
import json, sys
t = json.load(sys.stdin)["RouteTables"]
if len(t) != 1:
    raise SystemExit("expected exactly one route table for the subnet, got %d" % len(t))
v4 = {"0.0.0.0/0", "0.0.0.0/1", "128.0.0.0/1"}
v6 = {"::/0", "::/1", "8000::/1"}
bad = [r for r in t[0]["Routes"] if r.get("DestinationCidrBlock") in v4 or r.get("DestinationIpv6CidrBlock") in v6]
if bad:
    raise SystemExit("default-style route(s) in %s: %s" % (t[0]["RouteTableId"], json.dumps(bad, sort_keys=True)))
print("no default-style route in %s (%d routes)" % (t[0]["RouteTableId"], len(t[0]["Routes"])))
' 2>&1); then sc_step nonat-routes OK "$res"; else bad nonat-routes "$(printf '%s' "$res" | head -c 400)"; fi
  else
    bad nonat-routes "ec2 describe-route-tables failed: $(printf '%s' "$out" | head -c 300)"
  fi

  # 8b. subnet AZ (printed, and used by 8d).
  sc_step nonat-subnet-az START
  AZ=
  if out=$("${AWS[@]}" ec2 describe-subnets --subnet-ids "$SUBNET" --query 'Subnets[0].[AvailabilityZone,AvailabilityZoneId,VpcId]' --output text 2>&1); then
    AZ=$(printf '%s' "$out" | awk '{print $1}')
    if [[ "$AZ" =~ ^us-east-2[a-f]$ ]] && [ "$(printf '%s' "$out" | awk '{print $3}')" = "$VPC" ]; then
      sc_step nonat-subnet-az OK "az=$AZ azId=$(printf '%s' "$out" | awk '{print $2}') vpc=$VPC"
    else
      AZ=; bad nonat-subnet-az "unexpected AZ or the subnet is not in $VPC: $(printf '%s' "$out" | head -c 200)"
    fi
  else
    bad nonat-subnet-az "ec2 describe-subnets failed: $(printf '%s' "$out" | head -c 300)"
  fi

  # 8c. existing endpoints in the VPC: an interface endpoint with private DNS for one of our services collides.
  sc_step nonat-endpoints START
  if out=$("${AWS[@]}" ec2 describe-vpc-endpoints --filters "Name=vpc-id,Values=${VPC}" --output json 2>&1); then
    if res=$(printf '%s' "$out" | python3 -I -c '
import json, sys
names = set(sys.argv[1:])
eps = json.load(sys.stdin)["VpcEndpoints"]
clash = [e["VpcEndpointId"] + " " + e["ServiceName"] for e in eps
         if e.get("VpcEndpointType") == "Interface" and e.get("PrivateDnsEnabled") and e["ServiceName"] in names
         and e.get("State") not in ("deleted", "deleting", "failed", "rejected")]
if clash:
    raise SystemExit("existing interface endpoint(s) with private DNS for the same service: " + "; ".join(clash))
print("%d existing endpoint(s) in the VPC, none clashes: %s" % (len(eps), ", ".join(sorted("%s(%s)" % (e["ServiceName"].split(".", 3)[-1], e.get("VpcEndpointType")) for e in eps)) or "-"))
' "${SVC_NAMES[@]}" 2>&1); then sc_step nonat-endpoints OK "$res"; else bad nonat-endpoints "$(printf '%s' "$res" | head -c 500)"; fi
  else
    bad nonat-endpoints "ec2 describe-vpc-endpoints failed: $(printf '%s' "$out" | head -c 300)"
  fi

  # 8d. the endpoint services must be offered in the subnet's AZ.
  sc_step nonat-service-az START
  if [ -z "$AZ" ]; then
    bad nonat-service-az "subnet AZ unknown (8b failed)"
  elif out=$("${AWS[@]}" ec2 describe-vpc-endpoint-services --service-names "${SVC_NAMES[@]}" --output json 2>&1); then
    if res=$(printf '%s' "$out" | python3 -I -c '
import json, sys
az, names = sys.argv[1], sys.argv[2:]
got = {d["ServiceName"]: d.get("AvailabilityZones", []) for d in json.load(sys.stdin).get("ServiceDetails", [])}
miss = [n for n in names if n not in got]
noaz = [n for n in names if n in got and az not in got[n]]
if miss or noaz:
    raise SystemExit("not offered: %s; not offered in %s: %s" % (miss or "-", az, noaz or "-"))
print("all %d services offered in %s" % (len(names), az))
' "$AZ" "${SVC_NAMES[@]}" 2>&1); then sc_step nonat-service-az OK "$res"; else bad nonat-service-az "$(printf '%s' "$res" | head -c 500)"; fi
  else
    bad nonat-service-az "ec2 describe-vpc-endpoint-services failed: $(printf '%s' "$out" | head -c 300)"
  fi

  # 8e. DHCP options: a custom domain-name-servers value would bypass the VPC resolver, so private DNS would not apply.
  sc_step nonat-dhcp START
  if dh=$("${AWS[@]}" ec2 describe-vpcs --vpc-ids "$VPC" --query 'Vpcs[0].DhcpOptionsId' --output text 2>&1) \
     && out=$("${AWS[@]}" ec2 describe-dhcp-options --dhcp-options-ids "$dh" --output json 2>&1); then
    if res=$(printf '%s' "$out" | python3 -I -c '
import json, sys
d = json.load(sys.stdin)["DhcpOptions"]
if len(d) != 1:
    raise SystemExit("expected one DHCP options set, got %d" % len(d))
ns = [[v["Value"] for v in c.get("Values", [])] for c in d[0]["DhcpConfigurations"] if c["Key"] == "domain-name-servers"]
if ns and ns != [["AmazonProvidedDNS"]]:
    raise SystemExit("custom domain-name-servers: %s" % ns)
print("%s: domain-name-servers %s" % (d[0]["DhcpOptionsId"], "AmazonProvidedDNS" if ns else "not set (VPC default)"))
' 2>&1); then sc_step nonat-dhcp OK "$res"; else bad nonat-dhcp "$(printf '%s' "$res" | head -c 400)"; fi
  else
    bad nonat-dhcp "describe-vpcs or describe-dhcp-options failed: $(printf '%s' "${out:-$dh}" | head -c 300)"
  fi

  # 8f. who else lives in the VPC (information only, never a failure): ENI counts by type and description,
  #     because private DNS for these service names applies VPC-wide, to every tenant of the VPC.
  sc_step nonat-enis START
  if out=$("${AWS[@]}" ec2 describe-network-interfaces --filters "Name=vpc-id,Values=${VPC}" --output json 2>&1); then
    if res=$(printf '%s' "$out" | python3 -I -c '
import collections, json, sys
c = collections.Counter((n.get("InterfaceType", "?"), (n.get("Description") or "-")[:50]) for n in json.load(sys.stdin)["NetworkInterfaces"])
print("%d network interface(s) in the VPC" % sum(c.values()))
for (t, d), k in sorted(c.items(), key=lambda x: (-x[1], x[0]))[:25]:
    print("  %3d  %-22s %s" % (k, t, d))
' 2>&1); then sc_step nonat-enis OK "see the lines below"; printf '%s\n' "$res"; else bad nonat-enis "$(printf '%s' "$res" | head -c 300)"; fi
  else
    bad nonat-enis "ec2 describe-network-interfaces failed: $(printf '%s' "$out" | head -c 300)"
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
