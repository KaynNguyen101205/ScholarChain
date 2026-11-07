#!/bin/bash
# 4J-D gate: one sbt check, alone (G-1), on the pinned 4J-D tree.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4j/gates/4j-d; O=$G/check-r1; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
sha256sum -c "$G/tree.4j-d-r1.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"
date -u +%FT%TZ > "$O/end.txt"
sha256sum -c "$G/tree.4j-d-r1.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "exit $(cat $O/check.exit.txt)"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' "$O/check.out.txt"; echo "canceled lines: $(grep -c 'CANCELED' $O/check.out.txt)"; } > "$O/check.summary.txt"
cat "$O/check.summary.txt"; tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"; cat "$O/start.txt" "$O/end.txt"
