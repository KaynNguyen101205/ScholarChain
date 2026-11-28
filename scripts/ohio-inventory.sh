#!/usr/bin/env bash
# Read-only inventory of the billable things the Ohio demo can leave behind (D20 evidence: run once before and once after clean-up).
#   AWS_PROFILE=<profile> AWS_REGION=us-east-2 bash scripts/ohio-inventory.sh OUTFILE LABEL
# Only describe/list calls are used; nothing is created, changed or deleted. OUTFILE must not exist. The account number is replaced by <acct> in the output.
set -euo pipefail
OUT=${1:?output file (must not exist)}; LABEL=${2:?label, for example before-cleanup}
[ ! -e "$OUT" ] || { echo "refusing: $OUT exists" >&2; exit 2; }
: "${AWS_REGION:?set AWS_REGION=us-east-2}"
ACCT=$(aws sts get-caller-identity --query Account --output text)
mask() { sed "s/${ACCT}/<acct>/g"; }
section() { printf '\n## %s\n' "$1"; }
{
  echo "# inventory ${LABEL} $(date -u +%Y-%m-%dT%H:%M:%SZ) region ${AWS_REGION}"
  section "EMR clusters not terminated (id, name, state)"
  aws emr list-clusters --active --query 'Clusters[].[Id,Name,Status.State]' --output text || echo "CALL FAILED"
  section "NAT gateways not deleted (id, state)"
  aws ec2 describe-nat-gateways --filter Name=state,Values=pending,available,deleting --query 'NatGateways[].[NatGatewayId,State]' --output text || echo "CALL FAILED"
  section "Elastic IPs (allocation id, associated or not)"
  aws ec2 describe-addresses --query 'Addresses[].[AllocationId,AssociationId]' --output text || echo "CALL FAILED"
  section "DynamoDB tables"
  aws dynamodb list-tables --query 'TableNames' --output text || echo "CALL FAILED"
  section "S3 Vectors buckets"
  aws s3vectors list-vector-buckets --query 'vectorBuckets[].vectorBucketName' --output text || echo "CALL FAILED"
  section "Neptune Analytics graphs (id, name, status)"
  aws neptune-graph list-graphs --query 'graphs[].[id,name,status]' --output text || echo "CALL FAILED"
  section "Neptune database clusters (id, status)"
  aws neptune describe-db-clusters --query 'DBClusters[].[DBClusterIdentifier,Status]' --output text || echo "CALL FAILED"
  section "S3 buckets whose name starts with scholarchain (name)"
  aws s3api list-buckets --query 'Buckets[?starts_with(Name, `scholarchain`)].Name' --output text || echo "CALL FAILED"
  section "ECS clusters, OpenSearch domains"
  aws ecs list-clusters --query 'clusterArns' --output text || echo "CALL FAILED"
  aws opensearch list-domain-names --query 'DomainNames[].DomainName' --output text || echo "CALL FAILED"
} 2>&1 | mask > "$OUT"
echo "wrote $OUT ($(wc -l < "$OUT") lines); read it before filing it"
