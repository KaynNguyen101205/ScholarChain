#!/usr/bin/env bash
# scripts/smoke-test.sh: HTTP smoke test of the three ScholarChain service units against the P10-L1
# contract (632801a496f85dbc75b46c9ab3a3a53ffc7627e4, record 027 §6, record 020 §1/§3, O4, O5).
# Owner: infra-engineer. See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/smoke-test.sh --label LOCAL_FIXTURE|REAL_INTEGRATED
         --query-url URL --evidence-url URL --graph-url URL
         --auth-header-file FILE --smoke-data FILE
         [--metrics-url URL] [--timeout-seconds N] [--poll-interval-ms N] [--max-polls N]
         [--request-timeout-seconds N] [--evidence-dir DIR]
       scripts/smoke-test.sh --help

Steps (every request and response is saved under <run>/http: NN-name.request with the
Authorization header redacted, .status, .headers and the raw .body):
  1 health      GET /healthz and GET /readyz on query, evidence and graph units; /readyz fields
                and checks must equal the smoke data's readiness expectations.
  2 post        POST /v1/query (asynchronous) with the request body from the smoke data, sent
                from a saved file with --data-binary, plus Idempotency-Key and X-Trace-Id.
                202 QUEUED; queryId and jobId come from the response; Location = statusUrl.
  3 poll        GET /v1/jobs/{jobId} every --poll-interval-ms, at most --max-polls times and
                --timeout-seconds in total, until state SUCCEEDED. FAILED or any other terminal
                state fails at once. Running out of time or polls exits 124.
  4 result      GET /v1/jobs/{jobId}/result; the evidence ID is
                answer.claims[claimIndex].evidenceIds[evidenceIndex] of the actual body.
  5 evidence    GET /v1/evidence/{evidenceId} and GET /v1/explain/{queryId}: evidenceId equal,
                provenance present, inBundleOfQueryIds contains the queryId, explain queryId
                and originTraceId equal, runtime.bundleId/answerHash equal the answer's, and
                runtime.<explainList> lists the evidence ID.
  6 replay      the same principal (same auth file), the same request-body file and the same
                Idempotency-Key and X-Trace-Id: 202, Idempotency-Replayed: true, and a body
                byte-identical to step 2 (cmp on the raw saved bytes, and the validator).
  7 p9-count    p10_p9_runs_total{unit="query-api"} read from query-api /metrics before and
                after the replay must not increase. If /metrics is unreachable or the line is
                absent, the step is PENDING (exit 3), never passed. For REAL_INTEGRATED the
                deployed observation mechanism is UNSPECIFIED (Phase 12 keeps /metrics
                internal), so the step is PENDING unless --metrics-url is given; even then it
                is not a claim of deployed verification beyond that URL.
  8 graph       GET /v1/graph/nodes/{nodeId}; GET .../neighbors with limit=pageLimit (and the
                smoke data's edgeTypes, direction, depth) must return a nextCursor; each next
                page repeats every fingerprinted parameter plus cursor=<nextCursor> until
                nextCursor is null (bounded by maxPages); the first cursor with
                limit=misuseLimit must return 400 INVALID_CURSOR.
  9 error       POST /v1/query without Authorization: 401 UNAUTHENTICATED with
                WWW-Authenticate and the error model (error, traceId, retryable). For
                REAL_INTEGRATED a different deployed error shape is PENDING(D-AUTH), not FAIL.

Inputs:
  --label L                 LOCAL_FIXTURE: every URL must be http://127.0.0.1|localhost|[::1]:port.
                            REAL_INTEGRATED: every URL, --metrics-url included, must be https to
                            a DNS name; loopback, localhost and IP literals are refused, so a
                            loopback /metrics never counts as deployed verification. The smoke
                            data label must match (checked first).
  --query-url/--evidence-url/--graph-url   per-unit base URLs
  --auth-header-file FILE   one line "Authorization: ..." (mode 600 or stricter, owned by you,
                            not a link). Checked, then copied once (no link following) into a
                            private mktemp directory, checked again, and only that copy is sent
                            with curl -H @COPY; the copy is removed on exit. Never echoed or
                            logged. The directory is made under the canonical ${TMPDIR:-/tmp};
                            when that lies inside the repository or the evidence location
                            (--evidence-dir, else SCHOLARCHAIN_EVIDENCE_ROOT) the run is refused
                            (exit 4, REASON=AUTH_TEMP_DIR_UNSAFE); there is no fallback.
                            AD-1 local bearer applies to LOCAL_FIXTURE only; deployed auth is a
                            deployment input (D-AUTH).
  --smoke-data FILE         scholarchain-smoke-data-v1 JSON (schema: python3 -I -B
                            scripts/lib/smoke_checks.py --help). Release-specific: question and
                            request options, Idempotency-Key prefix, claim and evidence indexes,
                            explain list, readiness expectations per unit, graph node ID,
                            edgeTypes, page limit, misuse limit, maxPages.
  --metrics-url URL         query-api /metrics URL (default for LOCAL_FIXTURE: <query-url>/metrics;
                            REAL_INTEGRATED: no default, https DNS name only, else p9-count is
                            PENDING)
  --timeout-seconds N       poll deadline (default 10, 1..600)
  --poll-interval-ms N      poll interval (default 250, 50..10000)
  --max-polls N             poll attempts (default 40, 1..1000)
  --request-timeout-seconds N  per-request bound (default 15, 1..120)
  --evidence-dir DIR        new run directory outside tracked source

Exit codes: 0 every step passed, 1 an assertion failed, 2 usage, 3 a step is PENDING,
4 refused input (URL, auth file, smoke data), 124 timeout (poll or request).
Evidence label: as --label. Raw .body/.headers/.status files are byte-exact captures; their
label is in EVIDENCE.txt and in each NN-name.request header.
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT.
Retries: GET /healthz, /readyz and /metrics use curl --retry 2 on connection failure; nothing
else is retried.
Validators: scripts/lib/smoke_checks.py, scripts/lib/repo_gates.py (evidence-dir).
Pending dependencies (REAL_INTEGRATED): D-18 merged services, D-19 deployed URLs, D-AUTH,
  deployed readiness expectations, release smoke data, the deployed P9-count observation.
EOF
}

LABEL= QURL= EURL= GURL= AUTH= SDATA= MURL= TMO=10 POLL_MS=250 MAXP=40 RTMO=15 EVID=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init smoke-test
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --label) LABEL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --label=*) LABEL=${1#*=}; shift ;;
    --query-url) QURL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --query-url=*) QURL=${1#*=}; shift ;;
    --evidence-url) EURL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-url=*) EURL=${1#*=}; shift ;;
    --graph-url) GURL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --graph-url=*) GURL=${1#*=}; shift ;;
    --auth-header-file) AUTH=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --auth-header-file=*) AUTH=${1#*=}; shift ;;
    --smoke-data) SDATA=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --smoke-data=*) SDATA=${1#*=}; shift ;;
    --metrics-url) MURL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --metrics-url=*) MURL=${1#*=}; shift ;;
    --timeout-seconds) TMO=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --timeout-seconds=*) TMO=${1#*=}; shift ;;
    --poll-interval-ms) POLL_MS=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --poll-interval-ms=*) POLL_MS=${1#*=}; shift ;;
    --max-polls) MAXP=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-polls=*) MAXP=${1#*=}; shift ;;
    --request-timeout-seconds) RTMO=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --request-timeout-seconds=*) RTMO=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    *) usage >&2; printf 'smoke-test.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
bad_usage() { printf 'smoke-test.sh: %s\n' "$1" >&2; exit 2; }
case "$LABEL" in LOCAL_FIXTURE | REAL_INTEGRATED) ;; *) bad_usage "--label must be LOCAL_FIXTURE or REAL_INTEGRATED" ;; esac
[ -n "$QURL" ] && [ -n "$EURL" ] && [ -n "$GURL" ] && [ -n "$AUTH" ] && [ -n "$SDATA" ] ||
  bad_usage "--query-url, --evidence-url, --graph-url, --auth-header-file and --smoke-data are required"
[[ $TMO =~ ^[0-9]{1,3}$ ]] && [ "$TMO" -ge 1 ] && [ "$TMO" -le 600 ] || bad_usage "--timeout-seconds must be 1..600"
[[ $POLL_MS =~ ^[0-9]{2,5}$ ]] && [ "$POLL_MS" -ge 50 ] && [ "$POLL_MS" -le 10000 ] || bad_usage "--poll-interval-ms must be 50..10000"
[[ $MAXP =~ ^[0-9]{1,4}$ ]] && [ "$MAXP" -ge 1 ] && [ "$MAXP" -le 1000 ] || bad_usage "--max-polls must be 1..1000"
[[ $RTMO =~ ^[0-9]{1,3}$ ]] && [ "$RTMO" -ge 1 ] && [ "$RTMO" -le 120 ] || bad_usage "--request-timeout-seconds must be 1..120"
SC_LABEL=$LABEL

sc_step preflight START
sc_need_tool curl "curl is required"
sc_need_tool cmp "cmp (diffutils) is required"
# Smoke data first: a label mismatch is reported as such, before the URL rules.
OUT=$(sc_py smoke_checks smoke-data --file "$SDATA" --label "$LABEL") || { rc=$?; printf '%s\n' "$OUT"; sc_step preflight FAIL smoke-data-refused; exit "$rc"; }
SDATA_FACTS=$OUT
if [ -z "$MURL" ] && [ "$LABEL" = LOCAL_FIXTURE ]; then MURL=${QURL%/}/metrics; fi
URL_ARGS=(--label "$LABEL" --query-url "$QURL" --evidence-url "$EURL" --graph-url "$GURL")
[ -n "$MURL" ] && URL_ARGS+=(--metrics-url "$MURL")
OUT=$(sc_py smoke_checks urls "${URL_ARGS[@]}") || { rc=$?; printf '%s\n' "$OUT"; sc_step preflight FAIL url-refused; exit "$rc"; }
QURL=$(printf '%s\n' "$OUT" | sed -n 's/^QUERY_URL=//p')
EURL=$(printf '%s\n' "$OUT" | sed -n 's/^EVIDENCE_URL=//p')
GURL=$(printf '%s\n' "$OUT" | sed -n 's/^GRAPH_URL=//p')
[ -n "$MURL" ] && MURL=$(printf '%s\n' "$OUT" | sed -n 's/^METRICS_URL=//p')
OUT=$(sc_py smoke_checks auth-header --file "$AUTH" --label "$LABEL") || { rc=$?; printf '%s\n' "$OUT"; sc_step preflight FAIL auth-file-refused; exit "$rc"; }
# Check-then-use (O-2): the checked file is copied ONCE, without following a link, into a private
# mode-700 temporary directory outside the repository and the evidence directory; the copy is
# checked again (regular file, mode, owner, one Authorization line) and is the only file curl
# reads. The copy and its directory are removed on every exit. Its content is never printed or
# logged.
# F-4: "outside" is enforced, not assumed. The base is the canonical ${TMPDIR:-/tmp}; it is refused
# (exit 4, no fallback) when it is, or lies inside, the repository root or the evidence location,
# so a TMPDIR pointing into the working tree cannot leave a bearer-header copy there (not even
# after SIGKILL). The created directory is canonicalized and checked again.
inside_dir() { # inside_dir <canonical path> <canonical dir>: true when path is dir or lies under it
  [ "$1" = "$2" ] || [[ $1 == "${2%/}"/* ]]
}
auth_tmp_refuse() { # auth_tmp_refuse <detail>: never prints the auth content, only the decision
  printf 'REASON=AUTH_TEMP_DIR_UNSAFE
'
  printf 'smoke-test.sh: %s
' "$1" >&2
  sc_step preflight FAIL auth-temp-dir-unsafe
  exit 4
}
AUTH_BASE=$(realpath -e -- "${TMPDIR:-/tmp}" 2>/dev/null) && [ -d "$AUTH_BASE" ] ||
  auth_tmp_refuse "the temporary directory base (TMPDIR or /tmp) does not resolve to a directory"
AUTH_FORBID=("$SC_ROOT")
if [ -n "$EVID" ]; then
  AUTH_FORBID+=("$(realpath -m -- "$EVID")")
elif [ -n "${SCHOLARCHAIN_EVIDENCE_ROOT:-}" ]; then
  AUTH_FORBID+=("$(realpath -m -- "$SCHOLARCHAIN_EVIDENCE_ROOT")")
fi
for AUTH_FD in "${AUTH_FORBID[@]}"; do
  if inside_dir "$AUTH_BASE" "$AUTH_FD"; then
    auth_tmp_refuse "the temporary directory base $AUTH_BASE lies inside $AUTH_FD (repository or evidence location); set TMPDIR outside both"
  fi
done
AUTH_TMP=$(mktemp -d -p "$AUTH_BASE" sc-smoke-auth.XXXXXXXXXX) || { sc_step preflight FAIL auth-temp-dir; exit 1; }
trap 'rm -f -- "$AUTH_TMP/auth.header"; rmdir -- "$AUTH_TMP" 2>/dev/null || true' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exit 129' HUP
AUTH_TMP_REAL=$(realpath -e -- "$AUTH_TMP" 2>/dev/null) || auth_tmp_refuse "the private temporary directory does not resolve"
[ "$(dirname -- "$AUTH_TMP_REAL")" = "$AUTH_BASE" ] || auth_tmp_refuse "the private temporary directory left its canonical base"
for AUTH_FD in "${AUTH_FORBID[@]}"; do
  if inside_dir "$AUTH_TMP_REAL" "$AUTH_FD"; then auth_tmp_refuse "the private temporary directory lies inside $AUTH_FD"; fi
done
AUTH_TMP=$AUTH_TMP_REAL
rc=0
sc_timeout 10 cp -P -- "$AUTH" "$AUTH_TMP/auth.header" </dev/null 2>/dev/null || rc=$?
[ "$rc" -eq 0 ] || { sc_step preflight FAIL auth-file-copy; exit 4; }
AUTH=$AUTH_TMP/auth.header
OUT=$(sc_py smoke_checks auth-header --file "$AUTH" --label "$LABEL") || { rc=$?; printf '%s\n' "$OUT"; sc_step preflight FAIL auth-file-copy-refused; exit "$rc"; }
printf '%s\n' "$SDATA_FACTS"
sc_step preflight OK "label=$LABEL"

sc_evidence_init false "$EVID"
if inside_dir "$AUTH_TMP" "$(realpath -e -- "$SC_RUN_DIR")"; then auth_tmp_refuse "the private temporary directory lies inside the run directory"; fi
H=$SC_RUN_DIR/http
mkdir -m 700 -- "$H"
FACTS_DIR=$SC_RUN_DIR/facts
mkdir -m 700 -- "$FACTS_DIR"
sc_copy_new "$SDATA" "$SC_RUN_DIR/smoke-data.json" || { sc_step evidence FAIL smoke-data-copy; exit 4; }
SD=$SC_RUN_DIR/smoke-data.json
printf 'smoke-data-sha256: %s\nquery-url: %s\nevidence-url: %s\ngraph-url: %s\nmetrics-url: %s\n' \
  "$(sc_sha256 "$SD")" "$QURL" "$EURL" "$GURL" "${MURL:-UNSPECIFIED}" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_py smoke_checks smoke-data --file "$SD" --label "$LABEL" >"$FACTS_DIR/smoke-data.facts"
sc_facts "$FACTS_DIR/smoke-data.facts" KEY_PREFIX NODE_ID GRAPH_QUERY_FIRST GRAPH_MAX_PAGES

PENDING=()
CURL_BASE=(curl -q -sS --proto '=http,https' --max-time "$RTMO" --connect-timeout 5)
[ "$LABEL" = LOCAL_FIXTURE ] && CURL_BASE+=(--noproxy '*')

# http <name> <METHOD> <url> <auth yes|no> [header lines...] [--body FILE] [--retry]
# Saves <name>.request (redacted), .status, .headers and .body. Returns curl's exit status.
http() {
  local name=$1 method=$2 url=$3 auth=$4 body= retry=false rc=0 h
  shift 4
  local headers=()
  while [ $# -gt 0 ]; do
    case "$1" in
      --body) body=$2; shift 2 ;;
      --retry) retry=true; shift ;;
      *) headers+=("$1"); shift ;;
    esac
  done
  local req=$H/$name.request
  sc_evidence_file "$req"
  {
    printf 'method: %s\nurl: %s\n' "$method" "$url"
    [ "$auth" = yes ] && printf 'header: Authorization: [REDACTED]\n'
    for h in "${headers[@]}"; do printf 'header: %s\n' "$h"; done
    [ -n "$body" ] && printf 'body-file: %s\nbody-sha256: %s\n' "${body#"$SC_RUN_DIR"/}" "$(sc_sha256 "$body")"
    printf 'sent-at: %s\n' "$(sc_now)"
  } >>"$req"
  local cmd=("${CURL_BASE[@]}" -X "$method" -o "$H/$name.body" -D "$H/$name.headers" -w '%{http_code}')
  [ "$retry" = true ] && cmd+=(--retry 2 --retry-connrefused --retry-delay 1)
  [ "$auth" = yes ] && cmd+=(-H "@$AUTH")
  for h in "${headers[@]}"; do cmd+=(-H "$h"); done
  [ -n "$body" ] && cmd+=(--data-binary "@$body")
  cmd+=(-- "$url")
  sc_timeout $((RTMO * 3 + 15)) "${cmd[@]}" >"$H/$name.status" </dev/null || rc=$?
  : >>"$H/$name.body"
  : >>"$H/$name.headers"
  return "$rc"
}

# check <step> <facts name> <validator subcommand args...>: runs smoke_checks, keeps its output.
check() {
  local step=$1 name=$2 rc=0
  shift 2
  sc_py smoke_checks "$@" >"$FACTS_DIR/$name.facts" 2>"$FACTS_DIR/$name.err" || rc=$?
  return "$rc"
}

fail_step() { # fail_step <step> <detail> [exit code]
  sc_step "$1" FAIL "$2"
  printf 'STEP=%s STATUS=FAIL DETAIL=%s\n' "$1" "$2" >>"$SC_RUN_DIR/smoke-results.txt"
  sc_finish "${3:-1}" "smoke failed at $1: $2"
}
ok_step() {
  sc_step "$1" OK "$2"
  printf 'STEP=%s STATUS=PASS DETAIL=%s\n' "$1" "$2" >>"$SC_RUN_DIR/smoke-results.txt"
}
pending_step() {
  sc_step "$1" PENDING "$2"
  printf 'STEP=%s STATUS=PENDING DETAIL=%s\n' "$1" "$2" >>"$SC_RUN_DIR/smoke-results.txt"
  PENDING+=("$1")
}
curl_failed() { # curl_failed <step> <rc>
  if [ "$2" -eq 28 ] || [ "$2" -eq 124 ]; then fail_step "$1" "request-timeout" 124; fi
  fail_step "$1" "curl-exit=$2"
}
reason() { sed -n 's/^REASON=//p' "$FACTS_DIR/$1.facts" | head -n 1; }
sc_evidence_file "$SC_RUN_DIR/smoke-results.txt"

# ---------------------------------------------------------------- 1 health and readiness
sc_step health START
for unit in query evidence graph; do
  case "$unit" in query) base=$QURL ;; evidence) base=$EURL ;; graph) base=$GURL ;; esac
  rc=0; http "01-healthz-$unit" GET "$base/healthz" no --retry || rc=$?
  [ "$rc" -eq 0 ] || curl_failed health "$rc"
  check health "healthz-$unit" health --status "$H/01-healthz-$unit.status" --body "$H/01-healthz-$unit.body" ||
    fail_step health "$unit-healthz:$(reason "healthz-$unit")"
  rc=0; http "01-readyz-$unit" GET "$base/readyz" no --retry || rc=$?
  [ "$rc" -eq 0 ] || curl_failed health "$rc"
  check health "readyz-$unit" ready --status "$H/01-readyz-$unit.status" --body "$H/01-readyz-$unit.body" --unit "$unit" --smoke-data "$SD" ||
    fail_step health "$unit-readyz:$(reason "readyz-$unit")"
done
ok_step health "6 calls: healthz UP and readyz as expected on 3 units"

# ---------------------------------------------------------------- 2 asynchronous POST
sc_step post START
BODY=$H/02-post.request.body
(set -o noclobber; sc_py smoke_checks request-body --file "$SD" >"$BODY") || fail_step post "request-body-unbuildable"
TRACE=$(sc_rand_hex 16)
KEY=$SC_F_KEY_PREFIX-$(sc_rand_hex 6)-k1
POST_HEADERS=("Content-Type: application/json" "Idempotency-Key: $KEY" "X-Trace-Id: $TRACE")
rc=0; http 02-post POST "$QURL/v1/query" yes "${POST_HEADERS[@]}" --body "$BODY" || rc=$?
[ "$rc" -eq 0 ] || curl_failed post "$rc"
check post accepted accepted --status "$H/02-post.status" --headers "$H/02-post.headers" --body "$H/02-post.body" ||
  fail_step post "$(reason accepted)"
sc_facts "$FACTS_DIR/accepted.facts" QUERY_ID JOB_ID
QID=$SC_F_QUERY_ID JOB=$SC_F_JOB_ID
ok_step post "202 queryId=$QID jobId=$JOB"

# ---------------------------------------------------------------- 3 bounded poll
sc_step poll START
deadline=$(($(date +%s%N) / 1000000 + TMO * 1000))
sleep_s=$(printf '%d.%03d' $((POLL_MS / 1000)) $((POLL_MS % 1000)))
n=0
state=
while :; do
  n=$((n + 1))
  name=$(printf '03-poll-%03d' "$n")
  rc=0; http "$name" GET "$QURL/v1/jobs/$JOB" yes || rc=$?
  [ "$rc" -eq 0 ] || curl_failed poll "$rc"
  rc=0
  check poll "poll-$n" job --status "$H/$name.status" --body "$H/$name.body" --job-id "$JOB" --query-id "$QID" || rc=$?
  sc_facts "$FACTS_DIR/poll-$n.facts" VERDICT STATE
  state=$SC_F_STATE
  if [ "$rc" -ne 0 ]; then fail_step poll "attempt=$n state=${state:-unknown} $(reason "poll-$n")"; fi
  [ "$SC_F_VERDICT" = SUCCEEDED ] && break
  now=$(($(date +%s%N) / 1000000))
  if [ "$n" -ge "$MAXP" ] || [ "$now" -ge "$deadline" ]; then
    fail_step poll "not-terminal-after attempts=$n state=$state" 124
  fi
  sleep "$sleep_s"
done
ok_step poll "SUCCEEDED after $n attempts"

# ---------------------------------------------------------------- 4 result and claim evidence
sc_step result START
rc=0; http 04-result GET "$QURL/v1/jobs/$JOB/result" yes || rc=$?
[ "$rc" -eq 0 ] || curl_failed result "$rc"
check result result result --status "$H/04-result.status" --body "$H/04-result.body" --query-id "$QID" --smoke-data "$SD" ||
  fail_step result "$(reason result)"
sc_facts "$FACTS_DIR/result.facts" EVIDENCE_ID CLAIM_ID
EVID_ID=$SC_F_EVIDENCE_ID
ok_step result "claim=$SC_F_CLAIM_ID evidenceId=$EVID_ID (taken from the actual body)"

# ---------------------------------------------------------------- 5 evidence and explain
sc_step evidence START
rc=0; http 05-evidence GET "$EURL/v1/evidence/$EVID_ID" yes || rc=$?
[ "$rc" -eq 0 ] || curl_failed evidence "$rc"
rc=0; http 05-explain GET "$EURL/v1/explain/$QID" yes || rc=$?
[ "$rc" -eq 0 ] || curl_failed evidence "$rc"
rc=0
check evidence linkage linkage --evidence-status "$H/05-evidence.status" --evidence-body "$H/05-evidence.body" \
  --explain-status "$H/05-explain.status" --explain-body "$H/05-explain.body" --result-body "$H/04-result.body" \
  --query-id "$QID" --evidence-id "$EVID_ID" --trace-id "$TRACE" --smoke-data "$SD" || rc=$?
case "$rc" in
  0) ok_step evidence "evidence and explain agree on query, trace, bundle, hash and evidence" ;;
  3) pending_step evidence "inBundleOfQueryIds-capped-membership-unobservable" ;;
  *) fail_step evidence "$(reason linkage)" ;;
esac

# ---------------------------------------------------------------- 6 and 7 replay and P9 count
read_metric() { # read_metric <name>; prints the value, returns 0, 3 (pending) or 1
  local name=$1 rc=0
  http "$name" GET "$MURL" no --retry || return 3
  check p9-count "$name" metric --file "$H/$name.body" || rc=$?
  [ "$rc" -eq 0 ] || return "$rc"
  sed -n 's/^P9_RUNS=//p' "$FACTS_DIR/$name.facts"
}
METRICS_OK=true
if [ -z "$MURL" ]; then
  METRICS_OK=false
  pending_step p9-count "deployed-P9-count-observation-UNSPECIFIED (no --metrics-url; /metrics is internal in Phase 12)"
fi
if [ "$METRICS_OK" = true ]; then
  rc=0; BEFORE=$(read_metric 06-metrics-before) || rc=$?
  [ "$rc" -eq 0 ] || { METRICS_OK=false; [ "$rc" -eq 3 ] && pending_step p9-count "metrics-before-unavailable" || fail_step p9-count "metrics-before:$(reason 06-metrics-before)"; }
fi

sc_step replay START
rc=0; http 06-replay POST "$QURL/v1/query" yes "${POST_HEADERS[@]}" --body "$BODY" || rc=$?
[ "$rc" -eq 0 ] || curl_failed replay "$rc"
CMP=same
cmp -s -- "$H/02-post.body" "$H/06-replay.body" || CMP=different
check replay replay replay --first-status "$H/02-post.status" --first-body "$H/02-post.body" --replay-status "$H/06-replay.status" \
  --replay-headers "$H/06-replay.headers" --replay-body "$H/06-replay.body" || fail_step replay "$(reason replay) cmp=$CMP"
[ "$CMP" = same ] || fail_step replay "cmp-reports-different-bytes"
ok_step replay "202 Idempotency-Replayed byte-identical (cmp and validator)"

if [ "$METRICS_OK" = true ]; then
  sc_step p9-count START
  rc=0; AFTER=$(read_metric 07-metrics-after) || rc=$?
  if [ "$rc" -eq 3 ]; then
    pending_step p9-count "metrics-after-unavailable"
  elif [ "$rc" -ne 0 ]; then
    fail_step p9-count "metrics-after:$(reason 07-metrics-after)"
  else
    check p9-count p9-count p9-count --before "$BEFORE" --after "$AFTER" || fail_step p9-count "$(reason p9-count) before=$BEFORE after=$AFTER"
    if [ "$LABEL" = REAL_INTEGRATED ]; then
      ok_step p9-count "before=$BEFORE after=$AFTER via the supplied --metrics-url only (not a claim about other replicas)"
    else
      ok_step p9-count "before=$BEFORE after=$AFTER"
    fi
  fi
fi

# ---------------------------------------------------------------- 8 graph pagination
sc_step graph START
rc=0; http 08-graph-node GET "$GURL/v1/graph/nodes/$SC_F_NODE_ID" yes || rc=$?
[ "$rc" -eq 0 ] || curl_failed graph "$rc"
check graph graph-node graph-node --status "$H/08-graph-node.status" --body "$H/08-graph-node.body" --node-id "$SC_F_NODE_ID" ||
  fail_step graph "$(reason graph-node)"
page=1
query=$SC_F_GRAPH_QUERY_FIRST
first_cursor=
items_total=0
while :; do
  name=$(printf '08-graph-page-%02d' "$page")
  rc=0; http "$name" GET "$GURL/v1/graph/nodes/$SC_F_NODE_ID/neighbors?$query" yes || rc=$?
  [ "$rc" -eq 0 ] || curl_failed graph "$rc"
  need_cursor=false; [ "$page" -eq 1 ] && need_cursor=true
  check graph "graph-page-$page" graph-page --status "$H/$name.status" --body "$H/$name.body" --smoke-data "$SD" --require-cursor "$need_cursor" ||
    fail_step graph "page=$page $(reason "graph-page-$page")"
  sc_facts "$FACTS_DIR/graph-page-$page.facts" NEXT_CURSOR ITEMS
  items_total=$((items_total + SC_F_ITEMS))
  [ "$page" -eq 1 ] && first_cursor=$SC_F_NEXT_CURSOR
  [ "$SC_F_NEXT_CURSOR" = NULL ] && break
  [ "$page" -ge "$SC_F_GRAPH_MAX_PAGES" ] && fail_step graph "nextCursor-still-set-after-maxPages=$page"
  check graph "graph-query-$page" graph-query --smoke-data "$SD" --limit page --cursor "$SC_F_NEXT_CURSOR" || fail_step graph "cursor-refused"
  query=$(sed -n 's/^GRAPH_QUERY=//p' "$FACTS_DIR/graph-query-$page.facts")
  page=$((page + 1))
done
check graph graph-misuse-query graph-query --smoke-data "$SD" --limit misuse --cursor "$first_cursor" || fail_step graph "cursor-refused"
query=$(sed -n 's/^GRAPH_QUERY=//p' "$FACTS_DIR/graph-misuse-query.facts")
rc=0; http 08-graph-cursor-misuse GET "$GURL/v1/graph/nodes/$SC_F_NODE_ID/neighbors?$query" yes || rc=$?
[ "$rc" -eq 0 ] || curl_failed graph "$rc"
check graph graph-misuse error --status "$H/08-graph-cursor-misuse.status" --headers "$H/08-graph-cursor-misuse.headers" \
  --body "$H/08-graph-cursor-misuse.body" --expect-status 400 --expect-code INVALID_CURSOR || fail_step graph "cursor-misuse:$(reason graph-misuse)"
ok_step graph "node 200; $page pages, $items_total items, last nextCursor null; cursor with another limit 400 INVALID_CURSOR"

# ---------------------------------------------------------------- 9 expected 4xx error model
sc_step error START
rc=0; http 09-no-auth POST "$QURL/v1/query" no "Content-Type: application/json" --body "$BODY" || rc=$?
[ "$rc" -eq 0 ] || curl_failed error "$rc"
rc=0
check error no-auth error --status "$H/09-no-auth.status" --headers "$H/09-no-auth.headers" --body "$H/09-no-auth.body" \
  --expect-status 401 --expect-code UNAUTHENTICATED --expect-header WWW-Authenticate || rc=$?
if [ "$rc" -eq 0 ]; then
  ok_step error "401 UNAUTHENTICATED with WWW-Authenticate and the error model"
elif [ "$LABEL" = REAL_INTEGRATED ]; then
  pending_step error "D-AUTH deployed auth error shape unspecified: $(reason no-auth)"
else
  fail_step error "$(reason no-auth)"
fi

if [ "${#PENDING[@]}" -gt 0 ]; then
  sc_finish 3 "INCOMPLETE pending=$(IFS=,; echo "${PENDING[*]}")"
fi
sc_finish 0 "all smoke steps passed ($LABEL)"
