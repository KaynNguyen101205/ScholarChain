#!/bin/sh
# Usage: fmt.sh <out-file> <scalafmt mode flag: --test | (empty)>
# Scoped to the Scala files changed by work order 4J-F2-HE-1.
out="$1"; mode="$2"
H=/home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop
cd /home/namkhanh/ScholarChain || exit 98
unshare --map-current-user --net sh -c "/home/namkhanh/.local/bin/scalafmt --config /home/namkhanh/ScholarChain/.scalafmt.conf $mode --non-interactive $H/GraphExportJobSpec.scala $H/GraphExportDeterminismSpec.scala" > "$out" 2>&1
rc=$?
echo "exit=$rc" >> "$out"
exit $rc
