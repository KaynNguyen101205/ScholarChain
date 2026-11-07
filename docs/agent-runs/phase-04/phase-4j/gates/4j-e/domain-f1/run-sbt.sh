#!/bin/sh
# G-1 preflight: refuse to start while any sbt or sbt-server JVM is running, then run one offline sbt.
# Usage: run-sbt.sh <log-file> <sbt args...>
log="$1"; shift
others=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|java .*sbt' | grep -v pgrep || true)
if [ -n "$others" ]; then
  { echo "PREFLIGHT: another sbt is running; refusing"; echo "$others"; } | tee "$log"
  exit 97
fi
echo "PREFLIGHT: no sbt process found" > "$log"
cd /home/namkhanh/ScholarChain || exit 98
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "$@" >> "$log" 2>&1
rc=$?
echo "EXIT=$rc" >> "$log"
exit $rc
