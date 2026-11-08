#!/bin/bash
# 4K-0 integrated gate on the pinned tree (G-1: sbt alone).
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/check; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
sha256sum -c "$G/tree.4k-0.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c "$G/../../phase-4j/gates/4j-d/fixture-copy.sha256" > "$O/fixtures.check.txt" 2>&1; echo "exit $?" >> "$O/fixtures.check.txt"
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"; date -u +%FT%TZ > "$O/end.txt"
sha256sum -c "$G/tree.4k-0.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "sbt check exit $(cat $O/check.exit.txt)"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' "$O/check.out.txt"; echo "CANCELED lines: $(grep -c 'CANCELED' $O/check.out.txt)"; grep 'CANCELED' "$O/check.out.txt" | sed 's/^/  /'; echo "HADOOP-WALK-VANISHED lines: $(grep -c HADOOP-WALK-VANISHED $O/check.out.txt)"; tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"; echo "fixtures $(tail -1 $O/fixtures.check.txt), not OK $(grep -vc ': OK$' $O/fixtures.check.txt)"; } > "$O/check.summary.txt"
