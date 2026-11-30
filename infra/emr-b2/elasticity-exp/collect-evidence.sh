#!/usr/bin/env bash
# Read-only evidence collector for the elasticity experiment (demonstration items 19 and 20).
#   AWS_PROFILE=<profile> AWS_REGION=us-east-2 bash collect-evidence.sh OUTDIR CLUSTER_ID START_UTC END_UTC
# Only describe/list/get calls: nothing is created, changed or deleted. OUTDIR must not exist.
# START_UTC and END_UTC are ISO-8601 (for example 2026-11-30T14:00:00Z). Only the account number is masked; instance ids and private addresses stay in instances.json, so read it before filing it.
set -euo pipefail
OUT=${1:?output directory (must not exist)}; CID=${2:?cluster id j-...}; T0=${3:?start utc}; T1=${4:?end utc}
[ ! -e "$OUT" ] || { echo "refusing: $OUT exists" >&2; exit 2; }
: "${AWS_REGION:?set AWS_REGION=us-east-2}"
case "$CID" in j-[A-Z0-9]*) ;; *) echo "cluster id must look like j-XXXX" >&2; exit 2 ;; esac
python3 -I -c 'import sys,datetime as d; a,b=[d.datetime.strptime(x,"%Y-%m-%dT%H:%M:%SZ") for x in sys.argv[1:3]]; sys.exit(0 if a<b else 1)' "$T0" "$T1" || { echo "START_UTC and END_UTC must be YYYY-MM-DDTHH:MM:SSZ with START before END" >&2; exit 2; }
mkdir -p "$OUT"
ACCT=$(aws --region "$AWS_REGION" sts get-caller-identity --query Account --output text)
mask() { sed "s/${ACCT}/<acct>/g"; }
aws --region "$AWS_REGION" emr describe-cluster --cluster-id "$CID" | mask > "$OUT/cluster.json"
# no instance-groups file: the AWS CLI has no list-instance-groups command (found in the live run); instances.json carries InstanceGroupId per node
aws --region "$AWS_REGION" emr list-instances --cluster-id "$CID" | mask > "$OUT/instances.json"
aws --region "$AWS_REGION" emr list-steps --cluster-id "$CID" | mask > "$OUT/steps.json"
for M in MRTotalNodes MRActiveNodes CoreNodesRunning TaskNodesRunning YARNMemoryAvailablePercentage \
         ContainerAllocated ContainerPending AppsRunning AppsPending IsIdle; do
  aws --region "$AWS_REGION" cloudwatch get-metric-statistics --namespace AWS/ElasticMapReduce --metric-name "$M" \
    --dimensions Name=JobFlowId,Value="$CID" --start-time "$T0" --end-time "$T1" --period 300 \
    --statistics Maximum Average --query 'sort_by(Datapoints,&Timestamp)' --output json \
    | mask > "$OUT/metric-$M.json"
done
aws --region "$AWS_REGION" cloudwatch list-metrics --namespace AWS/ElasticMapReduce --dimensions Name=JobFlowId,Value="$CID" --query 'Metrics[].MetricName' --output json | mask > "$OUT/list-metrics.json"
echo "wrote $OUT: $(ls "$OUT" | wc -l) files; a metric file holding [] has no data and must be reported as such"
