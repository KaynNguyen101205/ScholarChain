#!/bin/sh
# Usage: fmt.sh <absolute out-file> <scalafmt mode flag: --test | (empty)>
out="$1"; mode="$2"
M=/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain
T=/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain
cd /home/namkhanh/ScholarChain || exit 98
unshare --map-current-user --net sh -c "/home/namkhanh/.local/bin/scalafmt --config /home/namkhanh/ScholarChain/.scalafmt.conf $mode --non-interactive $M/OrcidWorkClaims.scala $T/OrcidWorkClaimSpec.scala" > "$out" 2>&1
rc=$?
echo "exit=$rc" >> "$out"
exit $rc
