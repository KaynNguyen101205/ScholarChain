#!/usr/bin/env bash
# scripts/emr-demo-evidence.sh: READ-ONLY evidence collection after the single-run EMR demo
# (infra/emr-b2/demo-single). Owner: infra-engineer.
#
# It never creates, resizes, stops or terminates anything, never touches Terraform or IAM, and never
# writes to AWS. Calls used: sts get-caller-identity, emr describe-cluster / list-steps / describe-step /
# list-instances, s3api list-objects-v2, s3 cp (download only). It prints DEMO PROVEN only when every
# check below was observed to succeed; any other outcome prints DEMO NOT PROVEN (exit 1). An AWS or
# parse error never aborts silently: it writes EVIDENCE.json with status FAILED, then exits nonzero.
#
# Usage: scripts/emr-demo-evidence.sh --cluster-id j-XXXX --demo-run-id ID
#          [--bucket NAME] [--evidence-root DIR] [--max-download-mib 256] [--root demo-single|demo-nonat]
#          [--expect-hadoop --hadoop-command-file FILE]
#   --root (default demo-single, behavior unchanged) selects the default evidence directory and the billing
#   reminder text; the pinned step expectations are identical for both roots. With --root demo-nonat it also runs two
#   more read-only calls, ec2 describe-route-tables (private subnet) and ec2 describe-vpc-endpoints (VPC), saves them
#   as private-route-table.json and vpc-endpoints.json in the evidence directory, and fails if the route table has a
#   default-style route. [--vpc-id ID] [--subnet-id ID] (defaults vpc-0ce56f5bff529ff7e and subnet-07e8b3d0d1a879087)
#   apply only there. Cluster configuration (core-site, spark-defaults) is NOT pinned by this script, only the step
#   command lines are.
#   --expect-hadoop (default OFF; without it nothing below changes) is for a cluster applied with
#   enable_hadoop_step = true. FILE holds `terraform output -raw hadoop_step_command`. It then requires
#   exactly three steps (demo-hadoop-chain, demo-collab-graph, demo-r4-verifier, the first one run first),
#   the Hadoop step COMPLETED with TERMINATE_CLUSTER and an Args[2] equal to FILE, chain-summary.json status
#   OK under s3://BUCKET/runs/NS/working/outputs/ID/hadoop/, a completion file for each of the seven runners
#   (run-completion.json, source-, identifier-, candidate-, decision-, resolution-run-completion.json,
#   run-outcome.json), every runner's stdout with outcome=SUCCEEDED and its COMMITTED line, the J01 run
#   directory equal to the deterministic run id, and MAP_INPUT_RECORDS > 0 in the downloaded J01 and
#   GraphCandidateExport stdout. EVIDENCE.json then carries hadoopMode = local-runner-on-emr-master: the
#   MapReduce ran in LocalJobRunner on the primary node, NOT on YARN.
#   Needs AWS_PROFILE (a profile NAME) and AWS_REGION=us-east-2 in the environment, as for every script here.
#   Evidence root default: $SCHOLARCHAIN_EVIDENCE_ROOT, else <repo>/infra/emr-b2/demo-single/evidence
#   (git-ignored by that directory's .gitignore; never /tmp).
# Checks required for DEMO PROVEN (all observed, none assumed):
#   1. account is 123456789012 and region us-east-2 (hard stop otherwise)
#   2. the cluster is named scholarchain-demo-<ID>, carries tag scholarchain:demo-run-id = <ID>, and its
#      state is TERMINATED (RUNNING, WAITING, TERMINATING and TERMINATED_WITH_ERRORS all fail)
#   3. exactly two steps, demo-collab-graph and demo-r4-verifier, both COMPLETED with ActionOnFailure
#      TERMINATE_CLUSTER, and their recorded command lines equal the pinned expectation token for token
#      (jar sha, export, J11 run, window, policy, lpa seed, expected graph run id, output prefixes)
#   4. the downloaded graph manifest collab-graph-run-manifest.json has status COMPLETE and mentions the
#      expected graph run id (whole-string equality or embedded in a longer string value anywhere in the
#      manifest); the only run=<id> directory under out/graph is the expected one (mandatory)
#   5. the downloaded r4-verification-summary.json has status PASS
# The expected graph run id is run-<md5("scholarchain-demo-graph:<ID>")>, the same rule as locals.tf.
# The pins below mirror infra/emr-b2/demo-single/locals.tf; if they drift the check fails closed.
# Output: <evidence-root>/emr-demo-evidence-<UTC>-<pid>/ with cluster.json, steps.json, step-*.json,
#   instances.json, receipts-listing.json, outputs-listing.tsv (key, bytes), outputs.sha256 (sha256 of every
#   downloaded file), out/, EVIDENCE.json (status PROVEN | NOT_PROVEN | FAILED).
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/emr-common.sh"
sc_init emr-demo-evidence

readonly ACCOUNT=123456789012 REGION=us-east-2 NS=ohio-o3-20261123-01
CLUSTER= RUNID= BUCKET=scholarchain-b2-123456789012-us-east-2
EVID_ROOT=${SCHOLARCHAIN_EVIDENCE_ROOT:-} MAX_MIB=256 ROOT_NAME=demo-single VPC=vpc-0ce56f5bff529ff7e SUBNET=subnet-07e8b3d0d1a879087
BILL_NOTE="The NAT gateway and EIP keep billing until the owner-typed destroy of infra/emr-b2/demo-single."
export BILL_NOTE
RUN= LAST_STEP=none REASON= CSTATE=UNKNOWN
EXPECT_HADOOP=false HADOOP_CMD_FILE=
SPARK_FROM_HADOOP=false LOCALIZE_CMD_FILE= YARN_J01=false YARN_CMD_FILE= SCALE_HADOOP_CMD_FILE= SCALE_LABEL= SPARK_JAR_SHA= SCALE_CHAIN=false SCALE_YARN=false

step() { LAST_STEP="$1 $2"; sc_step "$@"; }

# Write a FAILED EVIDENCE.json once, unless a verdict already wrote one. Never itself fails the script.
write_failed() { # write_failed <reason>
  { [ -n "$RUN" ] && [ -d "$RUN" ] && [ ! -e "$RUN/EVIDENCE.json" ]; } || return 0
  python3 -I - "$RUN/EVIDENCE.json" "$1" "$LAST_STEP" "$CLUSTER" "$RUNID" "$NS" "$BUCKET" "$CSTATE" <<'PY' || true
import datetime as dt, json, os, sys
path, reason, last, cluster, run_id, ns, bucket, cstate = sys.argv[1:9]
ev = {"schema": "scholarchain-emr-demo-evidence-v1", "status": "FAILED", "demoProven": False,
      "writtenAtUtc": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
      "reason": reason, "lastStep": last, "clusterId": cluster, "demoRunId": run_id,
      "dataNamespace": ns, "bucket": bucket, "clusterStateObserved": cstate,
      "notes": ["Collection did not finish. Nothing here proves the demo. Fix the cause and re-run; the script is read-only.",
                os.environ["BILL_NOTE"]]}
json.dump(ev, open(path, "w"), indent=1, sort_keys=True)
PY
}
on_exit() {
  local rc=$?
  trap - EXIT
  if [ "$rc" -ne 0 ]; then
    write_failed "${REASON:-aborted at step ${LAST_STEP} with exit ${rc}}"
    [ -z "$RUN" ] || printf 'evidence: %s/EVIDENCE.json (status FAILED unless a verdict was written)\n' "$RUN" >&2
  fi
  exit "$rc"
}
trap on_exit EXIT
fail() { REASON=$1; printf '::step:: %s fatal FAIL %s\n' "$SC_SCRIPT" "$1" >&2; exit 1; }

while [ $# -gt 0 ]; do
  case "$1" in
    --cluster-id) CLUSTER=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --demo-run-id) RUNID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --bucket) BUCKET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-root) EVID_ROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --root) ROOT_NAME=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --vpc-id) VPC=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --subnet-id) SUBNET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-download-mib) MAX_MIB=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --expect-hadoop) EXPECT_HADOOP=true; shift ;;
    --hadoop-command-file) HADOOP_CMD_FILE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --spark-from-hadoop) SPARK_FROM_HADOOP=true; shift ;;
    --scale-label) SCALE_LABEL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --scale-chain) SCALE_CHAIN=true; shift ;;
    --scale-yarn) SCALE_YARN=true; shift ;;
    --spark-jar-sha256) SPARK_JAR_SHA=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --scale-hadoop-command-file) SCALE_HADOOP_CMD_FILE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --yarn-j01) YARN_J01=true; shift ;;
    --yarn-command-file) YARN_CMD_FILE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --localize-command-file) LOCALIZE_CMD_FILE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --help|-h) sed -n '2,49p' "$0"; printf '%s\n' 'Extra: --root demo-h2s with --spark-from-hadoop --localize-command-file FILE checks the four-step demo-h2s run where Spark reads the Hadoop output.'; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$CLUSTER" ] && [ -n "$RUNID" ] || sc_die $SC_EX_USAGE "--cluster-id and --demo-run-id are required"
[[ "$CLUSTER" =~ ^j-[A-Z0-9]{8,20}$ ]] || sc_die $SC_EX_USAGE "cluster id must look like j-XXXXXXXXXXXXX"
[[ "$RUNID" =~ ^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$ ]] || sc_die $SC_EX_USAGE "demo run id must match ^[a-z0-9-]{8,40}$ (no leading or trailing hyphen)"
[[ "$MAX_MIB" =~ ^[0-9]{1,5}$ ]] || sc_die $SC_EX_USAGE "--max-download-mib must be a number"
[[ "$VPC" =~ ^vpc-[0-9a-f]{8,17}$ ]] && [[ "$SUBNET" =~ ^subnet-[0-9a-f]{8,17}$ ]] || sc_die $SC_EX_USAGE "--vpc-id and --subnet-id must look like vpc-... and subnet-..."
case "$ROOT_NAME" in
  demo-single) ;;
  demo-nonat) BILL_NOTE="The interface VPC endpoints keep billing until the owner-typed destroy of infra/emr-b2/demo-nonat." ;;
  demo-h2s) BILL_NOTE="The interface VPC endpoints keep billing until the owner-typed destroy of infra/emr-b2/demo-h2s." ;;
  *) sc_die $SC_EX_USAGE "--root must be demo-single, demo-nonat or demo-h2s" ;;
esac
if [ -n "$SCALE_LABEL" ]; then
  # Spark-only 10K/50K run of the demo-h2s root: no Hadoop step, three steps (localize, graph, R4) reading the uploaded scale inputs.
  case "$SCALE_LABEL" in c10k|c50k) ;; *) sc_die $SC_EX_USAGE "--scale-label must be c10k or c50k" ;; esac
  [ "$ROOT_NAME" = demo-h2s ] || sc_die $SC_EX_USAGE "--scale-label needs --root demo-h2s"
  $EXPECT_HADOOP && sc_die $SC_EX_USAGE "--scale-label is Spark only: not with --expect-hadoop"
  $SPARK_FROM_HADOOP && sc_die $SC_EX_USAGE "--scale-label and --spark-from-hadoop exclude each other"
  $YARN_J01 && sc_die $SC_EX_USAGE "--scale-label is not combined with --yarn-j01"
  [ -s "$LOCALIZE_CMD_FILE" ] || sc_die $SC_EX_USAGE "--scale-label needs --localize-command-file FILE (terraform output -raw localize_step_command)"
  if $SCALE_YARN; then
    $SCALE_CHAIN || sc_die $SC_EX_USAGE "--scale-yarn needs --scale-chain (the step must decide demoProven)"
  fi
  if $SCALE_CHAIN; then
    # Chain mode: Spark reads the Hadoop output of THIS run (the scale Hadoop step with --with-export), not the pinned scale-inputs.
    [ "$SCALE_LABEL" = c10k ] && [ -n "$SCALE_HADOOP_CMD_FILE" ] || sc_die $SC_EX_USAGE "--scale-chain needs --scale-label c10k and --scale-hadoop-command-file"
  fi
  if [ -n "$SCALE_HADOOP_CMD_FILE" ]; then
    [ "$SCALE_LABEL" = c10k ] || sc_die $SC_EX_USAGE "--scale-hadoop-command-file needs --scale-label c10k"
    [ -s "$SCALE_HADOOP_CMD_FILE" ] || sc_die $SC_EX_USAGE "--scale-hadoop-command-file FILE is empty (terraform output -raw scale_hadoop_step_command)"
  fi
fi
if $SPARK_FROM_HADOOP; then
  $EXPECT_HADOOP || sc_die $SC_EX_USAGE "--spark-from-hadoop needs --expect-hadoop"
  [ -s "$LOCALIZE_CMD_FILE" ] || sc_die $SC_EX_USAGE "--spark-from-hadoop needs --localize-command-file FILE (terraform output -raw localize_step_command)"
elif $SCALE_CHAIN && [ -z "$SCALE_LABEL" ]; then
  sc_die $SC_EX_USAGE "--scale-chain needs --scale-label c10k"
elif [ -n "$SCALE_HADOOP_CMD_FILE" ] && [ -z "$SCALE_LABEL" ]; then
  sc_die $SC_EX_USAGE "--scale-hadoop-command-file needs --scale-label c10k"
elif [ -n "$LOCALIZE_CMD_FILE" ] && [ -z "$SCALE_LABEL" ]; then
  sc_die $SC_EX_USAGE "--localize-command-file only with --spark-from-hadoop or --scale-label"
fi
if $YARN_J01; then
  $SPARK_FROM_HADOOP || sc_die $SC_EX_USAGE "--yarn-j01 needs --spark-from-hadoop (the demo-h2s root)"
  [ -s "$YARN_CMD_FILE" ] || sc_die $SC_EX_USAGE "--yarn-j01 needs --yarn-command-file FILE (terraform output -raw yarn_step_command)"
elif [ -n "$YARN_CMD_FILE" ]; then
  sc_die $SC_EX_USAGE "--yarn-command-file only with --yarn-j01"
fi
[ -n "$EVID_ROOT" ] || EVID_ROOT=$SC_ROOT/infra/emr-b2/$ROOT_NAME/evidence
if $EXPECT_HADOOP; then
  [ -f "$HADOOP_CMD_FILE" ] || sc_die $SC_EX_USAGE "--expect-hadoop needs --hadoop-command-file FILE (terraform output -raw hadoop_step_command)"
  [ -s "$HADOOP_CMD_FILE" ] || sc_die $SC_EX_USAGE "--hadoop-command-file is empty (the Hadoop step was not enabled?)"
elif [ -n "$HADOOP_CMD_FILE" ]; then
  sc_die $SC_EX_USAGE "--hadoop-command-file only with --expect-hadoop"
fi
sc_need aws; sc_need python3; sc_need sha256sum

export AWS_PAGER="" AWS_DEFAULT_OUTPUT=json
[ "${AWS_REGION:-${AWS_DEFAULT_REGION:-}}" = "$REGION" ] || sc_die $SC_EX_REFUSED "AWS_REGION must equal $REGION"
AWS=(aws --region "$REGION")

# The run directory exists before the first AWS call, so every later failure leaves an EVIDENCE.json.
RUN=$(sc_new_run_dir "$EVID_ROOT"); step evidence OK "dir=$RUN"

step identity START
sc_verify_identity "$ACCOUNT" "$REGION"
step identity OK "account=$ACCOUNT region=$REGION"

# ---- 0. demo-nonat only: evidence for the "no internet path" property (read-only describe calls) --------
# Records the private subnet's route table(s) and every endpoint in the VPC into the evidence directory, and
# FAILS (a FAILED EVIDENCE.json is written) if a call fails or the table holds a default-style route.
if [ "$ROOT_NAME" = demo-nonat ]; then
  step no-egress START
  "${AWS[@]}" ec2 describe-route-tables --filters "Name=association.subnet-id,Values=${SUBNET}" --output json > "$RUN/private-route-table.json" \
    || fail "ec2 describe-route-tables failed"
  "${AWS[@]}" ec2 describe-vpc-endpoints --filters "Name=vpc-id,Values=${VPC}" --output json > "$RUN/vpc-endpoints.json" \
    || fail "ec2 describe-vpc-endpoints failed"
  NOEGRESS=$(python3 -I - "$RUN/private-route-table.json" "$RUN/vpc-endpoints.json" <<'PY' 2>&1
import json, sys
t = json.load(open(sys.argv[1]))["RouteTables"]
eps = json.load(open(sys.argv[2]))["VpcEndpoints"]
if len(t) != 1:
    raise SystemExit("expected exactly one route table for the subnet, got %d" % len(t))
v4, v6 = {"0.0.0.0/0", "0.0.0.0/1", "128.0.0.0/1"}, {"::/0", "::/1", "8000::/1"}
bad = [r for r in t[0]["Routes"] if r.get("DestinationCidrBlock") in v4 or r.get("DestinationIpv6CidrBlock") in v6]
if bad:
    raise SystemExit("default-style route in %s: %s" % (t[0]["RouteTableId"], json.dumps(bad, sort_keys=True)))
print("route table %s: %d routes, none default-style; %d endpoint(s) in the VPC: %s" % (
    t[0]["RouteTableId"], len(t[0]["Routes"]), len(eps),
    ", ".join(sorted("%s(%s,%s)" % (e["ServiceName"].split(".", 3)[-1], e.get("VpcEndpointType"), e.get("State")) for e in eps))))
PY
  ) || fail "no-egress evidence: $NOEGRESS"
  step no-egress OK "$NOEGRESS"
fi

GRAPH_PFX="runs/${NS}/working/outputs/${RUNID}/graph/"
R4_PFX="runs/${NS}/working/outputs/${RUNID}/r4/"
CKPT_PFX="runs/${NS}/checkpoints/${RUNID}/"
HADOOP_PFX="runs/${NS}/working/outputs/${RUNID}/hadoop/"
YARN_PFX="runs/${NS}/working/outputs/${RUNID}/yarn-j01/"
YARN_EV_PFX="runs/${NS}/working/outputs/${RUNID}/yarn-j01-evidence/"
SCALE_HADOOP_PFX="runs/${NS}/working/outputs/${RUNID}/hadoop-scale/"
RECEIPTS_PFX="runs/${NS}/receipts/j11-localization/"

# ---- 1. cluster -------------------------------------------------------------------------------------
step cluster START
"${AWS[@]}" emr describe-cluster --cluster-id "$CLUSTER" > "$RUN/cluster.json" \
  || fail "describe-cluster failed for $CLUSTER"
CSTATE= CREASON= CNAME= CTAG=
read -r CSTATE CREASON CNAME CTAG < <(python3 -I - "$RUN/cluster.json" <<'PY'
import json, sys
c = json.load(open(sys.argv[1]))["Cluster"]
tags = {t["Key"]: t["Value"] for t in c.get("Tags", [])}
st = c["Status"]
print(st["State"], st.get("StateChangeReason", {}).get("Code", "NONE"), c.get("Name", "NONE") or "NONE",
      tags.get("scholarchain:demo-run-id", "NONE"))
PY
) || true
[ -n "$CSTATE" ] && [ -n "$CTAG" ] || fail "cannot parse describe-cluster output"
step cluster OK "state=$CSTATE reason=$CREASON name=$CNAME tag=$CTAG"
IDENT_OK=false
{ [ "$CTAG" = "$RUNID" ] && [ "$CNAME" = "scholarchain-demo-${RUNID}" ]; } && IDENT_OK=true
$IDENT_OK || printf 'cluster name/tag is %s / %s, expected scholarchain-demo-%s / %s\n' "$CNAME" "$CTAG" "$RUNID" "$RUNID" >&2

# ---- 2. steps -----------------------------------------------------------------------------------------
step steps START
"${AWS[@]}" emr list-steps --cluster-id "$CLUSTER" > "$RUN/steps.json" || fail "list-steps failed"
STEP_IDS=$(python3 -I -c '
import json, sys
for s in json.load(open(sys.argv[1]))["Steps"]:
    print(s["Id"])' "$RUN/steps.json") || fail "cannot parse list-steps output"
for sid in $STEP_IDS; do
  [[ "$sid" =~ ^s-[A-Z0-9]{8,20}$ ]] || fail "unexpected step id $sid"
  "${AWS[@]}" emr describe-step --cluster-id "$CLUSTER" --step-id "$sid" > "$RUN/step-$sid.json" \
    || fail "describe-step failed for $sid"
done
python3 -I - "$RUN/steps.json" <<'PY' || fail "cannot print steps"
import json, sys
for s in json.load(open(sys.argv[1]))["Steps"]:
    st = s["Status"]; tl = st.get("Timeline", {})
    print("step %s name=%s state=%s start=%s end=%s" % (s["Id"], s["Name"], st["State"], tl.get("StartDateTime"), tl.get("EndDateTime")))
PY
step steps OK

# ---- 3. nodes and J11 localization receipts (informational) ----------------------------------------------
step nodes START
"${AWS[@]}" emr list-instances --cluster-id "$CLUSTER" > "$RUN/instances.json" || fail "list-instances failed"
"${AWS[@]}" s3api list-objects-v2 --bucket "$BUCKET" --prefix "$RECEIPTS_PFX" > "$RUN/receipts-listing.json" \
  || fail "cannot list the receipts prefix"
step nodes OK

# ---- 4. outputs: list with sizes, refuse oversize, download, hash ---------------------------------------
step outputs START
: > "$RUN/outputs-listing.tsv"
PFXS=("$GRAPH_PFX" "$R4_PFX" "$CKPT_PFX")
if $EXPECT_HADOOP; then PFXS+=("$HADOOP_PFX"); fi
if $YARN_J01; then PFXS+=("$YARN_PFX" "$YARN_EV_PFX"); fi
if [ -n "$SCALE_HADOOP_CMD_FILE" ]; then PFXS+=("$SCALE_HADOOP_PFX"); fi
for pfx in "${PFXS[@]}"; do
  "${AWS[@]}" s3api list-objects-v2 --bucket "$BUCKET" --prefix "$pfx" > "$RUN/listing.tmp.json" \
    || fail "cannot list $pfx (a list error is not an empty prefix)"
  python3 -I - "$RUN/listing.tmp.json" >> "$RUN/outputs-listing.tsv" <<'PY' || fail "cannot parse the listing of $pfx"
import json, sys
d = json.load(open(sys.argv[1]))
for o in d.get("Contents", []):
    print("%s\t%d" % (o["Key"], o["Size"]))
if d.get("IsTruncated"):
    print("TRUNCATED_LISTING\t0")
PY
done
rm -f "$RUN/listing.tmp.json"
if grep -q '^TRUNCATED_LISTING' "$RUN/outputs-listing.tsv"; then fail "a listing was truncated (more than 1000 keys); refusing to claim completeness"; fi
TOTAL=$(awk -F'\t' '$1 ~ /\/working\/outputs\// {s+=$2} END {print s+0}' "$RUN/outputs-listing.tsv")
[ "$TOTAL" -le $((MAX_MIB * 1048576)) ] || fail "outputs total $TOTAL bytes exceeds --max-download-mib $MAX_MIB"
mkdir -p "$RUN/out/graph" "$RUN/out/r4"
"${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${GRAPH_PFX}" "$RUN/out/graph/" 2> "$RUN/download-graph.stderr" \
  || fail "download of the graph output failed (see $RUN/download-graph.stderr)"
"${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${R4_PFX}" "$RUN/out/r4/" 2> "$RUN/download-r4.stderr" \
  || fail "download of the R4 output failed (see $RUN/download-r4.stderr)"
if $EXPECT_HADOOP; then
  mkdir -p "$RUN/out/hadoop"
  "${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${HADOOP_PFX}" "$RUN/out/hadoop/" 2> "$RUN/download-hadoop.stderr" \
    || fail "download of the Hadoop output failed (see $RUN/download-hadoop.stderr)"
fi
if [ -n "$SCALE_HADOOP_CMD_FILE" ]; then
  mkdir -p "$RUN/out/hadoop-scale"
  "${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${SCALE_HADOOP_PFX}" "$RUN/out/hadoop-scale/" 2> "$RUN/download-hadoop-scale.stderr" \
    || fail "download of the scale Hadoop output failed (see $RUN/download-hadoop-scale.stderr)"
fi
if $YARN_J01; then
  mkdir -p "$RUN/out/yarn-j01" "$RUN/out/yarn-j01-evidence"
  "${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${YARN_PFX}" "$RUN/out/yarn-j01/" 2> "$RUN/download-yarn.stderr" \
    || fail "download of the YARN J01 output failed (see $RUN/download-yarn.stderr)"
  "${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${YARN_EV_PFX}" "$RUN/out/yarn-j01-evidence/" 2>> "$RUN/download-yarn.stderr" \
    || fail "download of the YARN evidence failed (see $RUN/download-yarn.stderr)"
fi
( cd "$RUN" && find out -type f -print0 | sort -z | xargs -0 -r sha256sum ) > "$RUN/outputs.sha256" \
  || fail "cannot hash the downloaded outputs"
step outputs OK "bytes=$TOTAL files=$(wc -l < "$RUN/outputs.sha256")"

# ---- 5. verdict (observed values only) --------------------------------------------------------------------
step verdict START
set +e
SCALE_LABEL="$SCALE_LABEL" SCALE_CHAIN="$SCALE_CHAIN" SCALE_YARN="$SCALE_YARN" SPARK_JAR_SHA="${SPARK_JAR_SHA:-}" python3 -I - "$RUN" "$CLUSTER" "$RUNID" "$CSTATE" "$CREASON" "$IDENT_OK" "$NS" "$BUCKET" "$EXPECT_HADOOP" "$HADOOP_CMD_FILE" "$SPARK_FROM_HADOOP" "$LOCALIZE_CMD_FILE" "$YARN_J01" "$YARN_CMD_FILE" "$SCALE_HADOOP_CMD_FILE" <<'PY'
import datetime as dt, glob, hashlib, json, os, re, shlex, sys
run, cluster, run_id, cstate, creason, ident_ok, ns, bucket = sys.argv[1:9]
ident_ok = ident_ok == "true"
expect_hadoop = sys.argv[9] == "true"
hadoop_cmd_file = sys.argv[10]
spark_from_hadoop = sys.argv[11] == "true"
localize_cmd_file = sys.argv[12]
yarn_j01 = sys.argv[13] == "true"
yarn_cmd_file = sys.argv[14]
scale_hadoop_cmd_file = sys.argv[15]

scale_label = os.environ.get("SCALE_LABEL", "")
scale_chain = os.environ.get("SCALE_CHAIN", "") == "true"
scale_yarn = os.environ.get("SCALE_YARN", "") == "true"
SCALE = {"c10k": ("run-480189ae851e0dcc1552f551dfb7eca8", "dblp-20261003-authored-c10k", "run-2b88cebfc12455849c504f4a259c4def", "scale-c10k-b2-20261122"),
         "c50k": ("run-96ba0d0a885df5671da7740f4e6714ea", "dblp-20261003-authored-c50k", "run-0b4f601a51b842ea9096390f5ee7c0e2", "scale-c50k-b2-20261122")}
WINDOWS = "1973-2022"
# ---- pins: mirror infra/emr-b2/demo-single/locals.tf ----
JAR_SHA = os.environ.get("SPARK_JAR_SHA") or "04f1824430daba2a8ca71f7800f41a12c777e590a96054b96c706a54bbfa82f3"
JAR_URI = "s3://%s/artifacts/%s/sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar" % (bucket, JAR_SHA)
EXPORT = "s3://%s/runs/ohio-o1-20261121-01/inputs/j09/producer/run-3eb2dddd506debf1009dd2bdc2d3250b" % bucket
J11_RUN, J11_SNAP = "run-5c8846c077e72153036a3368fc34847d", "ohio10-dec-v1"
J11_LOCAL = "/mnt/var/tmp/scholarchain-b2/%s/j11" % ns
if spark_from_hadoop:
    # demo-h2s: Spark reads the Hadoop chain's own outputs of THIS run (constants of scripts/emr-hadoop-chain.sh).
    hs = "s3://%s/runs/%s/working/outputs/%s/hadoop/stages" % (bucket, ns, run_id)
    # The chain derives run ids from the demo run id: tag = md5(run id)[:2], stage N -> run-<tag><30-digit N>
    # (stage 7 export, stage 6 resolution), exactly as scripts/emr-hadoop-chain.sh does.
    _tag = hashlib.md5(run_id.encode()).hexdigest()[:2]
    _exp_id, _res_id = "run-%s%030d" % (_tag, 7), "run-%s%030d" % (_tag, 6)
    EXPORT = hs + "/export/runs/snapshot=2026-10-03/run=%s/GraphCandidateExportJob/output" % _exp_id
    J11_RUN, J11_SNAP = _res_id, "2026-10-03__api-pilot-2026-11-02"
    J11_LOCAL = "/mnt/var/tmp/h2s-resolution-%s" % run_id
    RES_S3 = hs + "/resolution/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=%s" % _res_id
    LOCALIZE_SCRIPT = ("set -euo pipefail; export AWS_DEFAULT_REGION=us-east-2; mkdir -p %s; "
                       "aws s3 cp --recursive --only-show-errors %s %s; test -f %s/resolution-run-completion.json"
                       % (J11_LOCAL, RES_S3, J11_LOCAL, J11_LOCAL))
if scale_label:
    # demo-h2s with scale_label: Spark reads the uploaded 10K/50K J09 export and J11 resolution run (scripts/scale-upload.sh layout).
    _e_run, _e_snap, _r_run, _r_snap = SCALE[scale_label]
    _sp = "s3://%s/runs/%s/working/scale-inputs/%s" % (bucket, ns, scale_label)
    if scale_chain:
        # chain mode: the export and the resolution run that the scale Hadoop step uploaded for THIS run
        _sp = "s3://%s/runs/%s/working/outputs/%s/hadoop-scale/chain" % (bucket, ns, run_id)
    EXPORT = "%s/export/snapshot=%s/run=%s/GraphCandidateExportJob/output" % (_sp, _e_snap, _e_run)
    J11_RUN, J11_SNAP = _r_run, _r_snap
    J11_LOCAL = "/mnt/var/tmp/h2s-resolution-%s" % run_id
    RES_S3 = "%s/resolution/snapshot=%s/run=%s" % (_sp, _r_snap, _r_run)
    LOCALIZE_SCRIPT = ("set -euo pipefail; export AWS_DEFAULT_REGION=us-east-2; mkdir -p %s; "
                       "aws s3 cp --recursive --only-show-errors %s %s; test -f %s/resolution-run-completion.json"
                       % (J11_LOCAL, RES_S3, J11_LOCAL, J11_LOCAL))
    WINDOWS = "1000-9999"
exp_run = "run-" + hashlib.md5(("scholarchain-demo-graph:" + run_id).encode()).hexdigest()
graph_out = "s3://%s/runs/%s/working/outputs/%s/graph" % (bucket, ns, run_id)
r4_out = "s3://%s/runs/%s/working/outputs/%s/r4" % (bucket, ns, run_id)
ckpt = "s3://%s/runs/%s/checkpoints/%s/graph" % (bucket, ns, run_id)
common = ["--export", EXPORT, "--resolution-run", J11_LOCAL, "--resolution-run-id", J11_RUN,
          "--resolution-snapshot", J11_SNAP]
SUBMIT_HEAD = ["env", "LC_ALL=C.UTF-8", "LANG=C.UTF-8", "spark-submit", "--deploy-mode", "cluster", "--master", "yarn",
               "--conf", "spark.yarn.appMasterEnv.LC_ALL=C.UTF-8", "--conf", "spark.yarn.appMasterEnv.LANG=C.UTF-8",
               "--conf", "spark.executorEnv.LC_ALL=C.UTF-8", "--conf", "spark.executorEnv.LANG=C.UTF-8"]
exp_graph = SUBMIT_HEAD + [
             "--class", "scholarchain.spark.collab.CollabGraphJob", JAR_URI] + common + [
            "--mapping-kind", "resolution", "--windows", WINDOWS,
            "--incomplete-work-policy", "G4-RESOLVED-PAIRS-v0", "--graph-run-id", exp_run,
            "--lpa-seed", "0", "--checkpoint-dir", ckpt, "--out", graph_out]
exp_r4 = SUBMIT_HEAD + [
          "--class", "scholarchain.spark.collab.CollabEdgeEvidenceVerifier", JAR_URI,
          "--graph-run", "%s/run=%s" % (graph_out, exp_run)] + common + ["--out", r4_out]

def pinned(step, expected, max_timeout):
    """True when the recorded command is `bash -c 'timeout -k 30 N <expected...>'` with N in 60..max."""
    cfg = step.get("config") or {}
    args = cfg.get("Args") or []
    if cfg.get("Jar") != "command-runner.jar" or len(args) != 3 or args[:2] != ["bash", "-c"]:
        return False
    tok = shlex.split(args[2])
    if tok[:3] != ["timeout", "-k", "30"] or len(tok) < 5 or not tok[3].isdigit():
        return False
    return 60 <= int(tok[3]) <= max_timeout and tok[4:] == expected

steps = {}
for p in glob.glob(os.path.join(run, "step-s-*.json")):
    s = json.load(open(p))["Step"]
    steps[s["Name"]] = {"id": s["Id"], "state": s["Status"]["State"], "timeline": s["Status"].get("Timeline"),
                        "failure": s["Status"].get("FailureDetails"), "actionOnFailure": s.get("ActionOnFailure"),
                        "config": s.get("Config")}
listed = json.load(open(os.path.join(run, "steps.json")))["Steps"]
def find(root, name):
    for dirpath, _, names in os.walk(root):
        if name in names:
            return os.path.join(dirpath, name)
    return None
def load(path):
    if not path:
        return None
    try:
        return json.load(open(path))
    except Exception:
        return "UNREADABLE"
def strings(o):
    if isinstance(o, str):
        yield o
    elif isinstance(o, dict):
        for v in o.values():
            yield from strings(v)
    elif isinstance(o, list):
        for v in o:
            yield from strings(v)
gm = load(find(os.path.join(run, "out", "graph"), "collab-graph-run-manifest.json"))
rs = load(find(os.path.join(run, "out", "r4"), "r4-verification-summary.json"))
graph_status = gm.get("status") if isinstance(gm, dict) else gm
r4_status = rs.get("status") if isinstance(rs, dict) else rs
run_dirs = set()
for dirpath, dirnames, _ in os.walk(os.path.join(run, "out", "graph")):
    run_dirs.update(d for d in dirnames if d.startswith("run="))
g = steps.get("demo-collab-graph", {}); r = steps.get("demo-r4-verifier", {})
inst = json.load(open(os.path.join(run, "instances.json")))["Instances"]
ids = sorted(i["Ec2InstanceId"] for i in inst if i.get("Ec2InstanceId"))
rec = json.load(open(os.path.join(run, "receipts-listing.json"))).get("Contents", [])
rec_ids = {o["Key"].rsplit("/", 1)[-1][:-5] for o in rec if o["Key"].endswith(".json")}
missing = [i for i in ids if i not in rec_ids]
checks = {
    "clusterNameAndTag": ident_ok,
    "clusterTerminated": cstate == "TERMINATED",
    "exactlyTwoNamedSteps": sorted(s["Name"] for s in listed) == ["demo-collab-graph", "demo-r4-verifier"],
    "graphStepCompleted": g.get("state") == "COMPLETED",
    "r4StepCompleted": r.get("state") == "COMPLETED",
    "stepsTerminateOnFailure": g.get("actionOnFailure") == "TERMINATE_CLUSTER" and r.get("actionOnFailure") == "TERMINATE_CLUSTER",
    "graphStepArgsPinned": pinned(g, exp_graph, 1800),
    "r4StepArgsPinned": pinned(r, exp_r4, 1200),
    "graphManifestComplete": graph_status == "COMPLETE",
    "graphRunIdMatchesExpected": run_dirs == {"run=" + exp_run} and isinstance(gm, dict) and any(exp_run in v for v in strings(gm)),
    "r4SummaryPass": r4_status == "PASS",
}
hadoop_ev = None
yarn_chain = None
scale_hadoop_ev = None
if scale_hadoop_cmd_file:
    # Reported separately (ActionOnFailure CONTINUE): it does not decide demoProven, which stays the Spark/R4 verdict (except with --scale-chain, where the step must be COMPLETED and its checks join demoProven).
    _sh = steps.get("demo-scale-hadoop", {})
    _want = open(scale_hadoop_cmd_file, encoding="utf-8").read().rstrip("\n")
    _args = (_sh.get("config") or {}).get("Args") or []
    _sdir = os.path.join(run, "out", "hadoop-scale")
    _rows = []
    try:
        _rows = [json.loads(l) for l in open(os.path.join(_sdir, "scale-summary.jsonl"), encoding="utf-8") if l.strip()]
    except (OSError, ValueError):
        pass
    _hashes = {}
    try:
        for l in open(os.path.join(_sdir, "outputs.sha256"), encoding="utf-8"):
            h, _, p = l.rstrip("\n").partition("  ")
            _hashes[p] = h
    except OSError:
        pass
    _chk = {
        "stepCompleted": _sh.get("state") == "COMPLETED",
        "stepContinueOnFailure": _sh.get("actionOnFailure") == ("TERMINATE_CLUSTER" if scale_chain else "CONTINUE"),
        "stepArgsPinned": len(_args) == 3 and _args[:2] == ["bash", "-c"] and _args[2] == _want
                          and _want.startswith("timeout -s TERM -k 30 ") and ("--output-uri s3://%s/runs/%s/working/outputs/%s/hadoop-scale" % (bucket, ns, run_id)) in _want,
        "fourStagesOk": [r.get("stage") for r in _rows] == ["j03-j04", "j05-j06", "j10", "j11"] + (["j09"] if scale_chain else []) and all(r.get("ok") is True and r.get("exit") == 0 for r in _rows),
        "outputHashManifestPresent": len(_hashes) >= 80,
    }
    if scale_chain:
        # Chain mode: the Hadoop step decides demoProven too, and the hash manifest must contain the export it uploaded.
        _chk["chainFlagInStepCommand"] = " --with-export" in _want
        _chk["chainExportInHashManifest"] = sum(1 for p in _hashes if p.startswith("./export/job/")) >= 500
        _chk["chainUploadedInputsDownloaded"] = os.path.isfile(os.path.join(_sdir, "chain", "resolution", "snapshot=%s" % SCALE[scale_label][3], "run=%s" % SCALE[scale_label][2], "resolution-run-completion.json")) \
            and os.path.isfile(os.path.join(_sdir, "chain", "export", "snapshot=%s" % SCALE[scale_label][1], "run=%s" % SCALE[scale_label][0], "GraphCandidateExportJob", "output", "graph-export-manifest.json"))
    _yarn_apps = {}
    if scale_yarn:
        # YARN mode: the script's own summary says yarn, and the cluster's application list (written by the script after the
        # stages) shows MapReduce applications, every one of them SUCCEEDED.
        _chk["yarnFlagInStepCommand"] = " --yarn" in _want
        try:
            _ss = json.load(open(os.path.join(_sdir, "scale-summary.json"), encoding="utf-8"))
        except (OSError, ValueError):
            _ss = {}
        try:
            _lines = [l for l in open(os.path.join(_sdir, "logs", "yarn-applications.txt"), encoding="utf-8", errors="replace") if "MAPREDUCE" in l]
        except OSError:
            _lines = []
        _ok = [l for l in _lines if " SUCCEEDED" in l]
        _yarn_apps = {"mapReduceApplications": len(_lines), "succeeded": len(_ok), "summaryCount": _ss.get("yarnMapReduceApplications")}
        _chk["yarnSummaryTrue"] = _ss.get("yarn") is True and _ss.get("yarnMapReduceApplications") == len(_lines) and len(_lines) > 0
        _chk["yarnApplicationsAllSucceeded"] = len(_lines) > 0 and len(_ok) == len(_lines)
        # the script listed only applications created after its own baseline (taken before the first stage); one per stage at least
        _chk["yarnAtLeastOneApplicationPerStage"] = len(_lines) >= len(_rows) > 0
    scale_hadoop_ev = {"status": "PROVEN" if all(_chk.values()) else "NOT_PROVEN",
                       "mode": ("MapReduce on YARN, single primary node (NOT multi-node)" if scale_yarn else "local-runner-on-emr-master (LocalJobRunner, NOT YARN)"),
                       "yarn": scale_yarn, "yarnApplications": _yarn_apps,
                       "checks": _chk, "stages": _rows, "outputFiles": len(_hashes), "chain": scale_chain}
    if scale_chain:
        for _k, _v in _chk.items():
            checks["scaleHadoop_" + _k] = _v
        checks["scaleHadoopRanBeforeLocalize"] = bool(_sh.get("timeline", {}).get("EndDateTime")) and \
            _sh["timeline"]["EndDateTime"] <= ((steps.get("demo-localize-resolution", {}).get("timeline") or {}).get("StartDateTime") or "")
if scale_label:
    # Three-step check: localize, graph, R4 (no Hadoop step). Every other Spark check above is unchanged.
    del checks["exactlyTwoNamedSteps"]
    loc = steps.get("demo-localize-resolution", {})
    checks["exactlyThreeNamedStepsScale"] = sorted(s["Name"] for s in listed) == sorted(
        ["demo-collab-graph", "demo-localize-resolution", "demo-r4-verifier"] + (["demo-scale-hadoop"] if scale_hadoop_cmd_file else []))
    checks["localizeStepCompleted"] = loc.get("state") == "COMPLETED"
    checks["localizeStepTerminateOnFailure"] = loc.get("actionOnFailure") == "TERMINATE_CLUSTER"
    checks["localizeStepArgsPinned"] = pinned(loc, ["bash", "-c", LOCALIZE_SCRIPT], 600) and \
        (loc.get("config") or {}).get("Args", ["", "", ""])[2] == open(localize_cmd_file, encoding="utf-8").read().rstrip("\n")
    _ts = lambda st, k: ((st.get("timeline") or {}).get(k)) or ""
    checks["localizeRanBeforeSpark"] = bool(_ts(loc, "EndDateTime")) and _ts(loc, "EndDateTime") <= _ts(g, "StartDateTime")
if expect_hadoop:
    # The two-step check is replaced by a three-step one; every other Spark check above is unchanged.
    del checks["exactlyTwoNamedSteps"]
    h = steps.get("demo-hadoop-chain", {})
    names = sorted(s["Name"] for s in listed)
    if spark_from_hadoop:
        loc = steps.get("demo-localize-resolution", {})
        checks["exactlyFourNamedSteps"] = names == sorted(["demo-collab-graph", "demo-hadoop-chain",
                                                           "demo-localize-resolution", "demo-r4-verifier"]
                                                          + (["demo-yarn-j01"] if yarn_j01 else []))
        checks["localizeStepCompleted"] = loc.get("state") == "COMPLETED"
        checks["localizeStepTerminateOnFailure"] = loc.get("actionOnFailure") == "TERMINATE_CLUSTER"
        checks["localizeStepArgsPinned"] = pinned(loc, ["bash", "-c", LOCALIZE_SCRIPT], 600) and \
            (loc.get("config") or {}).get("Args", ["", "", ""])[2] == open(localize_cmd_file, encoding="utf-8").read().rstrip("\n")
        _t = lambda st, k: ((st.get("timeline") or {}).get(k)) or ""
        checks["localizeRanBetweenHadoopAndSpark"] = bool(_t(loc, "EndDateTime")) and \
            _t(steps.get("demo-hadoop-chain", {}), "EndDateTime") <= _t(loc, "StartDateTime") and \
            _t(loc, "EndDateTime") <= _t(g, "StartDateTime")
    else:
        checks["exactlyThreeNamedSteps"] = names == ["demo-collab-graph", "demo-hadoop-chain", "demo-r4-verifier"]
    def tl(st, k):
        return ((st.get("timeline") or {}).get(k)) or ""
    # ISO-8601 strings from the same API sort chronologically; the Hadoop step must end before Spark starts.
    checks["hadoopStepRanFirst"] = bool(tl(h, "EndDateTime")) and bool(tl(g, "StartDateTime")) and \
        tl(h, "EndDateTime") <= tl(g, "StartDateTime") and tl(h, "StartDateTime") <= tl(g, "StartDateTime")
    checks["hadoopStepCompleted"] = h.get("state") == "COMPLETED"
    checks["hadoopStepTerminateOnFailure"] = h.get("actionOnFailure") == "TERMINATE_CLUSTER"
    want = open(hadoop_cmd_file, encoding="utf-8").read().rstrip("\n")
    hargs = (h.get("config") or {}).get("Args") or []
    htok = shlex.split(hargs[2]) if len(hargs) == 3 else []
    out_uri = "s3://%s/runs/%s/working/outputs/%s/hadoop" % (bucket, ns, run_id)
    checks["hadoopStepArgsPinned"] = (
        (h.get("config") or {}).get("Jar") == "command-runner.jar" and len(hargs) == 3 and hargs[:2] == ["bash", "-c"]
        and hargs[2] == want and want.startswith("timeout -s TERM -k 30 ")
        and htok[:5] == ["timeout", "-s", "TERM", "-k", "30"] and len(htok) > 10 and htok[5].isdigit() and 120 <= int(htok[5]) <= 1800
        and htok[6:9] == ["env", "LC_ALL=C.UTF-8", "LANG=C.UTF-8"] and htok[9:11] == ["bash", "-c"]
        and ("--demo-run-id " + run_id) in want and ("--output-uri " + out_uri) in want)
    hroot = os.path.join(run, "out", "hadoop")
    summ = load(find(hroot, "chain-summary.json"))
    checks["hadoopSummaryOk"] = isinstance(summ, dict) and summ.get("status") == "OK" \
        and summ.get("hadoopMode") == "local-runner-on-emr-master" and summ.get("demoRunId") == run_id
    tag = hashlib.md5(run_id.encode()).hexdigest()[:2]
    rid = lambda n: "run-%s%030d" % (tag, n)
    # name -> (completion file, completion stdout key, expected run-id number)
    stages = {"j01": ("run-completion.json", "run.completion", 1), "j02": ("source-run-completion.json", "source.run.completion", 2),
              "idn": ("identifier-run-completion.json", "identifier.run.completion", 3),
              "cand": ("candidate-run-completion.json", "candidate.run.completion", 4),
              "dec": ("decision-run-completion.json", "decision.run.completion", 5),
              "res": ("resolution-run-completion.json", "resolution.run.completion", 6),
              "exp": ("run-outcome.json", "export.run.completion", 7)}
    stage_ev, files_ok, stdout_ok = {}, True, True
    mir = {}
    for name, (cfile, key, num) in stages.items():
        found = [os.path.join(d, cfile) for d, _, fs in os.walk(os.path.join(hroot, "stages")) if cfile in fs
                 and os.path.basename(d) == "run=" + rid(num)]
        so = os.path.join(hroot, "stdout", name + ".out")
        lines = open(so, encoding="utf-8", errors="replace").read().splitlines() if os.path.isfile(so) else []
        succeeded = any(re.match(r"^(RESULT )?outcome=SUCCEEDED( |$)", l) for l in lines)
        committed = (key + "=COMMITTED") in lines
        for l in lines:
            m = re.match(r"^counter (\S+) org\.apache\.hadoop\.mapreduce\.TaskCounter MAP_INPUT_RECORDS=(\d+)$", l)
            if m:
                mir[m.group(1)] = int(m.group(2))
        stage_ev[name] = {"completionFileFound": bool(found), "stdoutOutcomeSucceeded": succeeded, "stdoutCommitted": committed,
                          "expectedRunId": rid(num)}
        files_ok = files_ok and bool(found)
        stdout_ok = stdout_ok and succeeded and committed
    checks["hadoopSevenCompletionFiles"] = files_ok
    checks["hadoopSevenStdoutSucceededCommitted"] = stdout_ok
    checks["hadoopMapInputRecordsPositive"] = mir.get("DblpExtractJob", 0) > 0 and mir.get("GraphCandidateExportJob", 0) > 0
    hadoop_ev = {"mode": "local-runner-on-emr-master", "stages": stage_ev, "mapInputRecords": mir,
                 "summaryStatus": summ.get("status") if isinstance(summ, dict) else summ}
    # Separate verdict (does not change demoProven): the stages the chain step ran as YARN applications.
    ystages = summ.get("yarnStages") if isinstance(summ, dict) else None
    if ystages:
        apps = find(hroot, "yarn-applications.txt")
        rows = []
        if apps:
            rows = [l.split() for l in open(apps, encoding="utf-8", errors="replace").read().splitlines() if l.startswith("application_")]
        succ = [r for r in rows if "MAPREDUCE" in r and "FINISHED" in r and "SUCCEEDED" in r]
        bad = [r for r in rows if "FAILED" in r or "KILLED" in r]
        yc_checks = {"yarnChainApplicationListFound": bool(apps),
                     "yarnChainAtLeastOneSucceededApplicationPerStage": len(succ) >= len(ystages),
                     "yarnChainNoFailedOrKilledApplication": not bad,
                     "yarnChainStagesAllCompleted": all(stage_ev.get(n, {}).get("stdoutCommitted") for n in ystages)}
        yarn_chain = {"status": "PROVEN" if all(yc_checks.values()) else "NOT_PROVEN", "checks": yc_checks, "stages": ystages,
                      "succeededMapReduceApplications": len(succ), "failedOrKilledApplications": len(bad),
                      "applicationIds": [r[0] for r in succ][:40]}
proven = all(checks.values())

# ---- optional, separate verdict: the J01 job on YARN (does not change demoProven) ------------------------------
yarn_ev = None
if yarn_j01:
    y = steps.get("demo-yarn-j01", {})
    ycfg = (y.get("config") or {})
    yargs = ycfg.get("Args") or []
    want_y = open(yarn_cmd_file, encoding="utf-8").read().rstrip("\n")
    _ty = lambda st, k: ((st.get("timeline") or {}).get(k)) or ""
    NAMES = "works|mentions|venues|conflicts|rejects|stats"
    # The runner labels its snapshot yarn-demo and the chain 2026-10-03, so file BYTES differ by design. The
    # number of LINES per named output does not, so that is what is compared (downloaded files, both sides).
    def line_counts(root, pattern):
        tot = {}
        for dirpath, _, fnames in os.walk(root):
            for fn in fnames:
                full = os.path.join(dirpath, fn)
                m = re.search(pattern, full.replace(os.sep, "/"))
                if m and fn.startswith("part-"):
                    with open(full, "rb") as fh:
                        tot[m.group(1)] = tot.get(m.group(1), 0) + sum(1 for _ in fh)
        return tot
    yarn_sizes = line_counts(os.path.join(run, "out", "yarn-j01"), r"/yarn-j01/(" + NAMES + r")/part-")
    local_sizes = line_counts(os.path.join(run, "out", "hadoop"),
                              r"/DblpExtractJob/output/(" + NAMES + r")/part-")
    sizes = {}
    for line in open(os.path.join(run, "outputs-listing.tsv"), encoding="utf-8"):
        k, _, n = line.rstrip("\n").partition("\t")
        if n.isdigit():
            sizes[k] = int(n)
    apps_path = os.path.join(run, "out", "yarn-j01-evidence", "yarn-application-list.txt")
    apps = open(apps_path, encoding="utf-8", errors="replace").read() if os.path.exists(apps_path) else ""
    mr = [m for m in re.finditer(r"^(application_\d+_\d+)\s.*\sMAPREDUCE\s+\S+\s+\S+\s+(\w+)\s+(\w+)", apps, re.M)]
    ycheck = {
        "yarnStepCompleted": y.get("state") == "COMPLETED",
        "yarnStepContinueOnFailure": y.get("actionOnFailure") == "CONTINUE",
        "yarnStepCommandEqualsTerraformOutput": ycfg.get("Jar") == "command-runner.jar" and yargs == ["bash", "-c", want_y]
            and want_y.startswith("timeout -s TERM -k 30 "),
        "yarnStepRanAfterHadoopBeforeSpark": bool(_ty(y, "EndDateTime")) and
            _ty(steps.get("demo-hadoop-chain", {}), "EndDateTime") <= _ty(y, "StartDateTime") and
            _ty(y, "EndDateTime") <= _ty(g, "StartDateTime"),
        # With the other chain stages on YARN too, the cluster lists many applications: this step needs at least one, and every
        # MapReduce application on the cluster must have finished and succeeded.
        "yarnSucceededMapReduceApplicationNoFailure": len(mr) >= 1
            and all(m.group(2) == "FINISHED" and m.group(3) == "SUCCEEDED" for m in mr),
        "yarnNoCompletionOrGateFile": not any("completion" in k.lower() for k in sizes if "/yarn-j01/" in k),
        "yarnOutputsEqualLocalChainLines": bool(yarn_sizes) and {k: v for k, v in yarn_sizes.items() if v > 0} == {k: v for k, v in local_sizes.items() if v > 0}
            and all(yarn_sizes.get(k, 0) > 0 for k in ("works", "mentions")),
    }
    yok = all(ycheck.values())
    yarn_ev = {"status": "PROVEN" if yok else "NOT_PROVEN", "checks": ycheck,
               "applicationId": mr[0].group(1) if mr else None, "mapReduceApplications": len(mr),
               "yarnOutputLines": yarn_sizes, "localChainOutputLines": local_sizes}
ev = {
    "schema": "scholarchain-emr-demo-evidence-v1", "status": "PROVEN" if proven else "NOT_PROVEN",
    "writtenAtUtc": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "clusterId": cluster, "demoRunId": run_id, "dataNamespace": ns, "bucket": bucket,
    "expectedGraphRunId": exp_run, "graphRunDirsFound": sorted(run_dirs),
    "clusterState": cstate, "clusterStateChangeReason": creason,
    "steps": steps, "graphManifestStatus": graph_status, "r4SummaryStatus": r4_status,
    "nodes": ids, "nodesWithoutJ11Receipt": missing,
    "checks": checks, "demoProven": proven,
    "notes": ["Success is claimed only from observed step states, pinned step commands and the downloaded manifest and summary statuses.",
              "The graph manifest's run id field name is not known to this script; the id is matched as a substring of any string value in the manifest, and (mandatory) by the run=<id> output directory.",
              "Missing J11 receipts are informational: the receipt prefix is shared with earlier runs.",
              os.environ["BILL_NOTE"]],
}
if yarn_ev is not None:
    ev["yarnJ01"] = yarn_ev
if yarn_chain is not None:
    ev["yarnChain"] = yarn_chain
if scale_hadoop_ev is not None:
    ev["scaleHadoop"] = scale_hadoop_ev
if expect_hadoop:
    ev["hadoopMode"] = "local-runner-on-emr-master"
    ev["hadoop"] = hadoop_ev
    ev["notes"].append("hadoopMode local-runner-on-emr-master: the seven Hadoop runners ran as plain JVMs on the EMR primary node, in LocalJobRunner except the stages named in yarnChain.stages (and the separate yarnJ01 step), whose jobs were submitted to YARN from that JVM. It says nothing about cluster-scale throughput.")
json.dump(ev, open(os.path.join(run, "EVIDENCE.json"), "w"), indent=1, sort_keys=True)
print("cluster : %s state=%s reason=%s" % (cluster, cstate, creason))
print("graph   : step=%s manifest=%s expected-run-id=%s" % (g.get("state", "MISSING"), graph_status, exp_run))
print("r4      : step=%s summary=%s" % (r.get("state", "MISSING"), r4_status))
print("nodes   : %d, without J11 receipt: %d" % (len(ids), len(missing)))
for k, v in sorted(checks.items()):
    print("check %-28s %s" % (k, "OK" if v else "FAIL"))
if yarn_ev is not None:
    for k, v in sorted(yarn_ev["checks"].items()):
        print("yarn-check %-38s %s" % (k, "OK" if v else "FAIL"))
    print("YARN J01: %s application=%s (separate from the demo verdict)" % (yarn_ev["status"], yarn_ev["applicationId"]))
if cstate != "TERMINATED":
    print("WARNING: cluster is %s, not TERMINATED; if the hard deadline has passed the owner stops it (README)." % cstate)
print("DEMO PROVEN" if proven else "DEMO NOT PROVEN")
sys.exit(0 if proven else 1)
PY
RC=$?
set -e
if [ "$RC" = 0 ]; then step verdict OK "DEMO PROVEN"; else step verdict FAIL "DEMO NOT PROVEN"; fi
printf 'evidence: %s/EVIDENCE.json\nREMINDER: %s\n' "$RUN" "$BILL_NOTE"
exit "$RC"
