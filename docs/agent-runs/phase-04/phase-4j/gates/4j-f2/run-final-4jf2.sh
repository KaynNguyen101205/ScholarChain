#!/bin/bash
# 4J-F2 final integrated gates on the final pinned tree (G-1: sbt alone).
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4j/gates; F=$G/4j-f2; O=$F/final; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
sha256sum -c "$F/tree.4j-f2.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c "$F/delta-cumulative-4j-f2.sha256" > "$O/delta.pre.check.txt" 2>&1; echo "exit $?" >> "$O/delta.pre.check.txt"
for p in "$G/4j-b/expectations.frozen.sha256" "$G/4j-c/fixture-runs.sha256" "$G/4j-d/fixture-copy.sha256"; do echo "$(basename $p): $(sha256sum -c $p 2>&1 | grep -vc ': OK$') not OK"; done > "$O/pins.check.txt"
grep -F modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportJob.scala "$G/4j-f/delta-cumulative-final.sha256" | sha256sum -c > "$O/prod-guard.check.txt" 2>&1; echo "exit $?" >> "$O/prod-guard.check.txt"
python3 -I -B tests/adversarial/hadoop/tools/expected_graph_export.py --check > "$O/expected-check.out.txt" 2>&1; echo $? > "$O/expected-check.exit.txt"
python3 -I -B tests/contracts/tools/gen_graph_export_vectors.py --check > "$O/vectors-check.out.txt" 2>&1; echo $? > "$O/vectors-check.exit.txt"
python3 -I -B "$G/4j-c/orch_verify_4jc.py" > "$O/orch-verify.out.txt" 2>&1; echo $? > "$O/orch-verify.exit.txt"
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"
date -u +%FT%TZ > "$O/end.txt"
sha256sum -c "$F/tree.4j-f2.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "sbt check exit $(cat $O/check.exit.txt)"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' "$O/check.out.txt"; echo "CANCELED lines: $(grep -c 'CANCELED' $O/check.out.txt)"; grep 'CANCELED' "$O/check.out.txt" | sed 's/^/  /'; echo "HADOOP-WALK-VANISHED lines: $(grep -c HADOOP-WALK-VANISHED $O/check.out.txt)"; echo "expected-check exit $(cat $O/expected-check.exit.txt): $(tail -1 $O/expected-check.out.txt)"; echo "vectors-check exit $(cat $O/vectors-check.exit.txt): $(tail -1 $O/vectors-check.out.txt | cut -c1-120)"; echo "orch-verify exit $(cat $O/orch-verify.exit.txt): $(tail -1 $O/orch-verify.out.txt)"; cat "$O/pins.check.txt"; tail -1 "$O/delta.pre.check.txt" | sed "s/^/delta pre-check /"; echo "GraphExportJob.scala vs 4J-F pin: $(head -1 $O/prod-guard.check.txt)"; } > "$O/final.summary.txt"
cat "$O/final.summary.txt"; tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"; cat "$O/start.txt" "$O/end.txt"
