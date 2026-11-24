#!/bin/bash
# Owned P12 launcher-check stub. Not a P13 artifact.
set -euo pipefail
report="${B2J11_STUB_REPORT:?}"
awk 'found { print } /^__B2_STUB_PAYLOAD_BELOW__$/ { found = 1 }' "$0" | base64 -d > "$report.payload"
printf '%s\0' "$@" > "$report.argv"
printf '%s' "$0" > "$report.self"
exit "${B2J11_STUB_EXIT:-0}"
__B2_STUB_PAYLOAD_BELOW__
QjJKMTEtU1RVQi1QQVlMT0FELVJFUExBQ0VE
