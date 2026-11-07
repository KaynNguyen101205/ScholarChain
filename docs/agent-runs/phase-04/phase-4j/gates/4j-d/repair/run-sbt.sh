#!/bin/bash
# 4J-D-SE-2: one offline sbt invocation, alone (G-1). Usage: run-sbt.sh <label> "<sbt command>"
# Logs go to modules/spark/target/4j-d/repair/<label>/ only. Never runs sbt check.
cd /home/namkhanh/ScholarChain || exit 90
L="$1"; C="$2"
[ -n "$L" ] && [ -n "$C" ] || { echo "usage: run-sbt.sh <label> <sbt command>"; exit 92; }
case "$C" in *check*) echo "refused: this order does not run sbt check"; exit 93;; esac
O=modules/spark/target/4j-d/repair/$L
if [ -e "$O" ]; then echo "refused: $O exists; logs are never overwritten"; exit 94; fi
mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then
  echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; cat "$O/preflight.txt"; exit 91
fi
echo "G-1 preflight: no other sbt or dataset suite" > "$O/preflight.txt"
echo "$C" > "$O/command.txt"
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=1800 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "$C" > "$O/sbt.out.txt" 2>&1
echo $? > "$O/exit.txt"
date -u +%FT%TZ > "$O/end.txt"
{
  echo "command: $C"
  echo "exit $(cat "$O/exit.txt")"
  echo "*** FAILED lines: $(grep -c '\*\*\* FAILED' "$O/sbt.out.txt")"
  grep -E 'Tests: succeeded|All tests passed|Passed: Total|Failed: Total|\[error\] (Failed|Error)' "$O/sbt.out.txt" | tail -8
} > "$O/summary.txt"
cat "$O/preflight.txt" "$O/summary.txt" "$O/start.txt" "$O/end.txt"
