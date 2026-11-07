#!/bin/bash
# R1 gate of record: 20 consecutive isolated runs of the breach spec in one sbt batch.
# sbt batch mode stops at the first failing command; SBT_TIMEOUT=3600 enforces the 60-minute bound.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4j/gates
O=$G/r1
mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
sha256sum -c "$G/tree.gate.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
SPEC=scholarchain.adversarial.hadoop.DblpFinalizationBreachAdversarialSpec
ARGS=()
for i in $(seq 1 20); do ARGS+=("hadoop/testOnly $SPEC"); done
printf '%s\n' "${ARGS[@]}" > "$O/command.txt"
date -u +%Y-%m-%dT%H:%M:%SZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "${ARGS[@]}" > "$O/r1.out.txt" 2>&1
echo $? > "$O/r1.exit.txt"
date -u +%Y-%m-%dT%H:%M:%SZ > "$O/end.txt"
sha256sum -c "$G/tree.gate.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "exit $(cat $O/r1.exit.txt)"; echo "passed suites: $(grep -c 'Tests: succeeded 2, failed 0' $O/r1.out.txt)"; echo "FAILED lines: $(grep -c '\*\*\* FAILED' $O/r1.out.txt)"; echo "Tests lines: $(grep -c 'Tests: succeeded' $O/r1.out.txt)"; } > "$O/r1.summary.txt"
