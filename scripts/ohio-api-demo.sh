#!/usr/bin/env bash
# Read-only live demo of the Ohio REST gateway (scripts/ohio_api.py) over the real stores.
#
# Starts the gateway on 127.0.0.1 with a throwaway token (generated here, never printed), calls it
# with curl, prints a short summary of every answer, then stops it. It only READS DynamoDB and
# S3 Vectors. Every output line is passed through a mask that replaces any 12-digit number (the
# AWS account id) with asterisks, so the output is safe to record.
#
# Run from the repository root, with a valid `aws login` / SSO session for the profile:
#   scripts/ohio-api-demo.sh
# Optional overrides: PY, AWS_PROFILE, AWS_REGION, TABLE, BUCKET, RUN_ID, PORT, WINDOW (default of the gateway: 1973-2022).
set -euo pipefail

if [ -z "${OHIO_DEMO_INNER:-}" ]; then
  rc=0
  OHIO_DEMO_INNER=1 bash "$0" 2>&1 | perl -pe 's/(?<!\d)(?<!\d\.)\d{12}(?!\d)(?!\.\d)/************/g' \
    || rc=${PIPESTATUS[0]}
  exit "$rc"
fi

cd "$(dirname "$0")/.."
PY="${PY:-/home/namkhanh/work/ohio-store/venv/bin/python}"
export AWS_PROFILE="${AWS_PROFILE:-scholarchain-ohio}"
export AWS_REGION="${AWS_REGION:-us-east-2}"
TABLE="${TABLE:-scholarchain-demo-store-ohio-demo-20261127-06}"
BUCKET="${BUCKET:-scholarchain-demo-store-ohio-demo-20261127-06}"
RUN_ID="${RUN_ID:-run-941471ea7036c3e89b70294d35e29fe3}"
PORT="${PORT:-18090}"
BASE="http://127.0.0.1:$PORT"

TOKEN="$("$PY" -I -c 'import secrets; print(secrets.token_urlsafe(24))')"
export OHIO_API_TOKEN="$TOKEN"
WORK="$(mktemp -d)"
SRV=""
cleanup() {
  if [ -n "$SRV" ]; then kill "$SRV" 2>/dev/null || true; fi
  rm -f "$WORK"/*
  rmdir "$WORK" 2>/dev/null || true
}
trap cleanup EXIT

# call LABEL METHOD PATH [JSON-BODY] [auth=yes|no]  -> sets CODE, body in $WORK/body.json
call() {
  local label="$1" method="$2" path="$3" data="${4:-}" auth="${5:-yes}"
  local args=(-s -m 60 -o "$WORK/body.json" -w '%{http_code}' -X "$method" "$BASE$path")
  if [ "$auth" = yes ]; then args+=(-H "Authorization: Bearer $TOKEN"); fi
  if [ -n "$data" ]; then args+=(-H 'Content-Type: application/json' --data "$data"); fi
  CODE="$(curl "${args[@]}")"
  echo "  $label -> HTTP $CODE"
}
# val PYTHON-EXPR  -> prints the expression evaluated over the last body as d
val() { "$PY" -I -c 'import json,sys; d=json.load(open(sys.argv[1])); print(eval(sys.argv[2]))' \
        "$WORK/body.json" "$1"; }
qjson() { "$PY" -I -c 'import json,sys; print(json.dumps({"question": sys.argv[1]}))' "$1"; }
prov() { val "'    provenance: graphRunId=%s mappingPolicyVersion=%s evidenceClass=%s' % (d['provenance']['graphRunId'], d['provenance']['mappingPolicyVersion'], d['provenance']['evidenceClass'])"; }
backend() { val "'    backend: dynamodb=%s s3vectors=%s access=%s' % (d['backend']['dynamodb'], d['backend']['s3vectors'], d['backend']['access'])"; }

echo "Ohio REST gateway demo (separate Python gateway over the REAL AWS stores, READ-ONLY;"
echo "not the Scala modules/services, which stays fixture-only)"
echo "profile=$AWS_PROFILE region=$AWS_REGION run=$RUN_ID"

"$PY" scripts/ohio_api.py --table "$TABLE" --vector-bucket "$BUCKET" --run-id "$RUN_ID" \
  --port "$PORT" ${WINDOW:+--window "$WINDOW"} 2> "$WORK/server.log" &
SRV=$!
for _ in $(seq 1 60); do
  if curl -s -m 2 -o /dev/null "$BASE/health"; then break; fi
  if ! kill -0 "$SRV" 2>/dev/null; then echo "server exited:"; cat "$WORK/server.log"; exit 1; fi
  sleep 1
done

echo "1. GET /health (no token needed)"
call "GET /health" GET /health "" no
val "'    status=%s api=%s dataMode=%s' % (d['status'], d['api'], d['dataMode'])"
backend

echo "2. negative control: POST /v1/query without a token"
call "POST /v1/query (no token)" POST /v1/query "$(qjson 'broadest networks')" no
val "'    error=%s' % d['error']"

echo "3. POST /v1/query: broadest collaboration networks"
call "POST /v1/query" POST /v1/query \
  "$(qjson 'Which researchers have the broadest collaboration networks, and which publish with the largest author teams?')"
val "'    kind=%s queryId=%s abstained=%s' % (d['kind'], d['queryId'], d['answer']['abstained'])"
val "'    summary: ' + d['answer']['summary']"
val "'    top: %s %s=%s' % (d['answer']['researchers'][0]['researcherId'], d['answer']['researchers'][0]['metric'], d['answer']['researchers'][0]['value'])"
prov
backend
RID="$(val "[r['researcherId'] for r in d['answer']['researchers'] if r['metric']=='distinctCoauthors'][0]")"

echo "4. GET /v1/researchers/<top researcher>"
call "GET /v1/researchers/$RID" GET "/v1/researchers/$RID"
val "'    works=%s distinctCoauthors=%s community=%s coauthors=%d' % (d['metrics'].get('works'), d['metrics'].get('distinctCoauthors'), d['metrics'].get('communityId'), len(d['coauthors']))"
prov
EID="$(val "d['coauthors'][0]['edgeId']")"
OTHER="$(val "d['coauthors'][0]['coauthorId']")"

echo "5. GET /v1/evidence/<edge>"
call "GET /v1/evidence/$EID" GET "/v1/evidence/$EID"
val "'    edge weight=%s years=%s-%s evidence rows=%d' % (d['edge'].get('weight'), d['edge'].get('firstYear'), d['edge'].get('lastYear'), len(d['evidence']))"
prov

echo "6. GET /v1/graph/nodes/<id>/neighbors"
call "GET neighbors" GET "/v1/graph/nodes/$RID/neighbors"
val "'    neighbors=%d first=%s jointPublications=%s' % (len(d['items']), d['items'][0]['neighborId'], d['items'][0]['jointPublicationCount'])"

echo "7. POST /v1/query: coauthors of the top researcher"
call "POST /v1/query" POST /v1/query "$(qjson "Who are the coauthors of $RID?")"
val "'    kind=%s: %s' % (d['kind'], d['answer']['summary'])"
prov

echo "8. POST /v1/query: collaboration evidence between the pair"
call "POST /v1/query" POST /v1/query "$(qjson "What is the collaboration evidence between $RID and $OTHER?")"
val "'    kind=%s: %s' % (d['kind'], d['answer']['summary'])"
prov

echo "9. POST /v1/query: similar researchers (S3 Vectors, deterministic fixture vectors, NOT semantic)"
call "POST /v1/query" POST /v1/query "$(qjson "Which researchers are similar to $RID?")"
val "'    kind=%s: %s' % (d['kind'], d['answer']['summary'])"
val "'    nearest: ' + ', '.join('%s d=%.4f' % (r['researcherId'], r['value']) for r in d['answer']['researchers'][:3])"
backend
QID="$(val "d['queryId']")"

echo "10. GET /v1/explain/<queryId>"
call "GET /v1/explain/$QID" GET "/v1/explain/$QID"
val "'    plan kind=%s operations=%s' % (d['runtime']['plan']['kind'], d['runtime']['plan']['operations'])"

echo "11. negative control: unsupported question"
call "POST /v1/query" POST /v1/query "$(qjson 'What is the weather?')"
val "'    error=%s planErrorCode=%s' % (d['error'], d['details']['planErrorCode'])"

echo "Done. The gateway only issued DynamoDB Query/Scan and S3 Vectors GetVectors/QueryVectors."
