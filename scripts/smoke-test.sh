#!/usr/bin/env bash
# scripts/smoke-test.sh: bounded HTTP checks against a deployed ScholarChain service.
# Author: infra-engineer. AUTHORED ONLY, NEVER EXECUTED (no service has been deployed).
#
# Usage: scripts/smoke-test.sh --base-url URL [--paths "/health /ready"] [--evidence-dir DIR] [--execute]
# Default is DRY RUN: prints the requests it would make. --execute sends GET requests only,
# each bounded by --max-time 10 and one retry, to the listed paths. The default paths are an
# ASSUMPTION; the service routes were not available on this branch. No credentials are sent.
# Result lines: SMOKE <path> <http-status> PASS|FAIL. Exit 1 if any check fails.
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init smoke-test

BASE= PATHS="/health /ready" EVID= EXEC=false
while [ $# -gt 0 ]; do
  case "$1" in
    --base-url) BASE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --paths) PATHS=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --execute) EXEC=true; shift ;;
    --help|-h) sed -n '2,9p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$BASE" ] || sc_die $SC_EX_USAGE "--base-url is required"
[[ "$BASE" =~ ^https?://[A-Za-z0-9._:-]+(/[A-Za-z0-9._~/-]*)?$ ]] || sc_die $SC_EX_USAGE "base url has an unexpected form"
BASE=${BASE%/}
sc_need curl

fail=0
sc_step requests START "base=$BASE"
for p in $PATHS; do
  [[ "$p" =~ ^/[A-Za-z0-9._~/-]*$ ]] || sc_die $SC_EX_USAGE "bad path: $p"
  if [ "$EXEC" != true ]; then
    printf 'SMOKE %s DRY_RUN GET %s%s\n' "$p" "$BASE" "$p"; continue
  fi
  code=$(curl -sS -o /dev/null -w '%{http_code}' --max-time 10 --retry 1 "$BASE$p" || true)
  if [ "$code" = 200 ]; then r=PASS; else r=FAIL; fail=1; fi
  line="SMOKE $p ${code:-000} $r"; printf '%s\n' "$line"
  [ -n "$EVID" ] && { mkdir -p -- "$EVID" && printf '%s\n' "$line" >> "$EVID/smoke.txt"; }
done
if [ "$EXEC" != true ]; then sc_step requests SKIP "dry run (default)"; exit 0; fi
[ $fail = 0 ] && sc_step requests OK || { sc_step requests FAIL; exit 1; }
