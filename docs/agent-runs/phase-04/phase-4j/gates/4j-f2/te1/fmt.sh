#!/bin/sh
# Usage: fmt.sh <out-file> <scalafmt mode flag: --test | (empty)>
# Scoped to the one file changed by work order 4J-F2-TE-1.
out="$1"; mode="$2"
H=/home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop
cd /home/namkhanh/ScholarChain || exit 98
unshare --map-current-user --net sh -c "/home/namkhanh/.local/bin/scalafmt --config /home/namkhanh/ScholarChain/.scalafmt.conf $mode --non-interactive $H/GraphCandidateExportAdversarialSpec.scala" > "$out" 2>&1
rc=$?
echo "exit=$rc" >> "$out"
exit $rc
