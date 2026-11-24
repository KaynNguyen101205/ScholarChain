#!/usr/bin/env bash
# scripts/run-bounded-pipeline.sh: a bounds-and-approval gate in front of an ALREADY APPROVED
# pipeline runner. It contains no pipeline logic and no cluster or AWS call of its own.
# Author: infra-engineer. AUTHORED ONLY, NEVER EXECUTED.
#
# Usage: scripts/run-bounded-pipeline.sh --runner PATH --runner-sha256 HEX --account-id ID
#          --region REGION [--max-records N] [--max-hours H] [--run-id ID] [--execute]
#   --runner PATH    repository-relative executable under scripts/ or infra/emr-b2/ (the approved
#                    operation package, for example an EMR B2 launcher reviewed under
#                    infra/emr-b2/README.md). Its SHA-256 must equal --runner-sha256.
#   --max-records N  default 10000, hard cap 100000
#   --max-hours H    wall-clock bound, default 2, hard cap 4
# Raising a cap is a source change plus human approval, not a flag.
# Dry run (default) prints runner checksum, account, Region and bounds. --execute needs a clean
# tree, SCHOLARCHAIN_APPROVED_PLAN_SHA256 equal to the runner SHA-256, and matching credentials.
# The runner receives the bounds as SCHOLARCHAIN_MAX_RECORDS, SCHOLARCHAIN_MAX_HOURS and
# SCHOLARCHAIN_RUN_ID (that interface is an ASSUMPTION: no runner exists on this branch) and is
# killed by `timeout` at --max-hours.
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init run-bounded-pipeline

RUNNER= RSUM= ACCOUNT= REGION= MAXREC=10000 MAXH=2 RUNID= EXEC=false
while [ $# -gt 0 ]; do
  case "$1" in
    --runner) RUNNER=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --runner-sha256) RSUM=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-records) MAXREC=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-hours) MAXH=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --run-id) RUNID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --execute) EXEC=true; shift ;;
    --help|-h) sed -n '2,20p' "$0"; exit 0 ;;
    --yes|--force|--approve|-y) sc_die $SC_EX_REFUSED "$1 is never approval" ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$RUNNER" ] && [ -n "$RSUM" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] \
  || sc_die $SC_EX_USAGE "--runner, --runner-sha256, --account-id and --region are required"
[[ "$ACCOUNT" =~ ^[0-9]{12}$ ]] || sc_die $SC_EX_USAGE "account id must be 12 digits"
[[ "$RSUM" =~ ^[0-9a-f]{64}$ ]] || sc_die $SC_EX_USAGE "--runner-sha256 must be 64 lowercase hex"
[[ "$MAXREC" =~ ^[0-9]+$ ]] && [ "$MAXREC" -ge 1 ] && [ "$MAXREC" -le 100000 ] || sc_die $SC_EX_REFUSED "max-records must be 1..100000"
[[ "$MAXH" =~ ^[0-9]+$ ]] && [ "$MAXH" -ge 1 ] && [ "$MAXH" -le 4 ] || sc_die $SC_EX_REFUSED "max-hours must be 1..4"
[ -n "$RUNID" ] || RUNID="run-$(date -u +%Y%m%dT%H%M%SZ)"
[[ "$RUNID" =~ ^[A-Za-z0-9._-]{1,64}$ ]] || sc_die $SC_EX_USAGE "bad run id"
case "$RUNNER" in
  scripts/*|infra/emr-b2/*) ;;
  *) sc_die $SC_EX_REFUSED "runner must live under scripts/ or infra/emr-b2/" ;;
esac
case "$RUNNER" in *..*) sc_die $SC_EX_REFUSED "path traversal" ;; esac
[ -f "$SC_ROOT/$RUNNER" ] && [ -x "$SC_ROOT/$RUNNER" ] && [ ! -L "$SC_ROOT/$RUNNER" ] \
  || sc_die $SC_EX_USAGE "runner is not an executable regular file: $RUNNER"
sc_need git; sc_need timeout

sc_step source START; sc_require_clean_tree; sc_step source OK "commit=$SC_COMMIT"
ACTUAL=$(sc_sha256 "$SC_ROOT/$RUNNER")
[ "$ACTUAL" = "$RSUM" ] || sc_die $SC_EX_REFUSED "runner checksum $ACTUAL differs from --runner-sha256"
printf 'RUNNER_SHA256=%s\nRUNNER=%s\nACCOUNT=%s\nREGION=%s\nMAX_RECORDS=%s\nMAX_HOURS=%s\nRUN_ID=%s\nMODE=%s\n' \
  "$ACTUAL" "$RUNNER" "$ACCOUNT" "$REGION" "$MAXREC" "$MAXH" "$RUNID" "$([ "$EXEC" = true ] && echo LIVE || echo DRY_RUN)"
if [ "$EXEC" != true ]; then sc_step pipeline SKIP "dry run (default)"; exit 0; fi
sc_require_approval "$ACTUAL"; sc_step approval OK
sc_verify_identity "$ACCOUNT" "$REGION"; sc_step identity OK
sc_step pipeline START
SCHOLARCHAIN_MAX_RECORDS=$MAXREC SCHOLARCHAIN_MAX_HOURS=$MAXH SCHOLARCHAIN_RUN_ID=$RUNID \
  timeout "$((MAXH * 3600))" "$SC_ROOT/$RUNNER"
sc_step pipeline OK
printf 'NEXT: scripts/smoke-test.sh, then scripts/archive-evidence.sh\n'
