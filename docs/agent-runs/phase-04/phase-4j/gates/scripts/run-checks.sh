#!/bin/bash
# Gate of record: 3 consecutive sbt check runs, each alone (G-1), on the pinned tree. Stop at the first red run (G-2).
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4j/gates
for i in 1 2 3; do
  O=$G/check-$i; mkdir -p "$O"
  if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; echo "check-$i preflight refused"; exit 91; fi
  echo "no other sbt or dataset suite" > "$O/preflight.txt"
  sha256sum -c "$G/tree.gate.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
  date -u +%Y-%m-%dT%H:%M:%SZ > "$O/start.txt"
  SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
  rc=$?; echo $rc > "$O/check.exit.txt"
  date -u +%Y-%m-%dT%H:%M:%SZ > "$O/end.txt"
  sha256sum -c "$G/tree.gate.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
  { echo "exit $rc"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' $O/check.out.txt; grep -h 'Tests: succeeded' $O/check.out.txt | sed 's/^/  /'; } > "$O/check.summary.txt"
  echo "check-$i exit $rc"
  if [ $rc -ne 0 ]; then echo "stopping at first red run (G-2)"; exit 1; fi
done
