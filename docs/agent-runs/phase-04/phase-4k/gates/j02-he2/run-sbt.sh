#!/bin/sh
# Copied from docs/agent-runs/phase-04/phase-4j/gates/4j-f/te1/run-sbt.sh for work order 4K-J02-HE-1 and its follow-up (he2).
# G-1 preflight: refuse to start while any sbt or sbt-server JVM, or any Python `unittest discover`
# suite, is running; then run one offline sbt.
# Usage: run-sbt.sh <log-prefix> <sbt args...>
prefix="$1"; shift
others=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|java .*sbt|unittest discover' | grep -v pgrep || true)
if [ -n "$others" ]; then
  { echo "PREFLIGHT: another sbt or a unittest discover suite is running; refusing"; echo "$others"; } > "$prefix.preflight.txt"
  exit 97
fi
echo "PREFLIGHT: no sbt process and no unittest discover suite found" > "$prefix.preflight.txt"
date -u +%FT%TZ > "$prefix.start.txt"
cd /home/namkhanh/ScholarChain || exit 98
SBT_TIMEOUT="${SBT_TIMEOUT:-1800}" /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "$@" > "$prefix.out.txt" 2>&1
rc=$?
echo "$rc" > "$prefix.exit.txt"
date -u +%FT%TZ > "$prefix.end.txt"
exit $rc
