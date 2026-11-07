#!/bin/bash
# S-1: the single labelled stress run (not a gate of record; the one G-1 exception, D-J5).
# One sbt check alongside the dataset suite, on the pinned gate tree.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4j/gates; O=$G/s1; mkdir -p "$O"
echo "S-1: stress run, NOT a gate of record (D-J5; next-slice-4j 08 B-1, 11 L1)" > "$O/label.txt"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "another sbt or dataset suite already running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite before S-1" > "$O/preflight.txt"
sha256sum -c "$G/tree.gate.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
date -u +%Y-%m-%dT%H:%M:%SZ > "$O/start.txt"
( python3 -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt" ) &
DS=$!
sleep 20
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"
wait $DS
date -u +%Y-%m-%dT%H:%M:%SZ > "$O/end.txt"
sha256sum -c "$G/tree.gate.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "check exit $(cat $O/check.exit.txt)"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' $O/check.out.txt; echo "dataset suite exit $(cat $O/dataset-suite.exit.txt)"; tail -3 $O/dataset-suite.out.txt; } > "$O/s1.summary.txt"
cat "$O/s1.summary.txt"
