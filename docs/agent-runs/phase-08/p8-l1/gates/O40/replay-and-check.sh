#!/usr/bin/env bash
# Orchestrator: P8-L1 PB3/PB4 replay of Runs A-D on clean state, then one integrated sbt check.
set -u
WT=/home/namkhanh/ScholarChain-phase08-embedding
SP=/tmp/claude-1000/-home-namkhanh-ScholarChain-phase08-embedding/6032cb12-1b06-4be8-aa7c-e316d92ca327/scratchpad
G=target/p8l1-gates/O40
cd "$WT" || exit 99
mkdir -p "$G"
bash "$SP/run-abcd.sh" "$WT" target/p8l1-runs/state-pb3pb4 docs/agent-runs/phase-08/p8-l1/runs/abcd-pb3pb4
echo "runner-exit=$?" > "$G/replay.exit"
{
  date -u +%FT%TZ; uptime
  for p in $(pgrep -f 'sbt-launch|xsbt.boot|sbt.ForkMain|java .*sbt' ); do echo "$p $(readlink /proc/$p/cwd) $(tr '\0' ' ' < /proc/$p/cmdline | cut -c1-120)"; done
} > "$G/before-check.txt" 2>&1
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check > "$G/check.log" 2>&1
echo "exit=$?" > "$G/check.exit"
{ date -u +%FT%TZ; uptime; } > "$G/after-check.txt"
