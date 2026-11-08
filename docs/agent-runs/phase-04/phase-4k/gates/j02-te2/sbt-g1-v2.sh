#!/usr/bin/env bash
# G-1 wrapper (test-engineer, 4K-J02-TE-2), v2: JDK 17 and offline, as phase-4b1/tools/offline-sbt.sh. Usage: sbt-g1.sh <absolute log> <sbt command...>
# Preflight: refuse (exit 75) while any other sbt or a unittest-discover suite runs.
set -u
LOG="$1"; shift
{
  echo "# $(date -u +%Y-%m-%dT%H:%M:%SZ) preflight"
  busy_sbt=$(pgrep -f 'sbt-launch|xsbt\.boot|sbt\.ForkMain|sbtn|/usr/bin/sbt( |$)' || true)
  busy_py=$(pgrep -f 'unittest discover' || true)
  echo "other sbt pids: [${busy_sbt}]"
  echo "unittest discover pids: [${busy_py}]"
} > "$LOG" 2>&1
if [ -n "$busy_sbt" ] || [ -n "$busy_py" ]; then
  echo "PREFLIGHT REFUSED" >> "$LOG"; echo "PREFLIGHT REFUSED"; exit 75
fi
echo "PREFLIGHT OK; command: sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -Dsbt.offline=true -batch $*" >> "$LOG"
cd /home/namkhanh/ScholarChain || exit 70
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -Dsbt.offline=true -Dsbt.color=false -Dsbt.supershell=false -batch "$@" >> "$LOG" 2>&1 </dev/null
rc=$?
echo "# $(date -u +%Y-%m-%dT%H:%M:%SZ) exit=$rc" >> "$LOG"
echo "exit=$rc"
exit $rc
