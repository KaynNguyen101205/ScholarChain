#!/bin/sh
# Throwaway: applies each mutant to the scratch copy only, never the repository.
S=/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/f1-mutation
L=/home/namkhanh/ScholarChain/modules/hadoop/target/test-engineer-logs-r2
W=/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh
F=$S/repo/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpike.scala
cd "$S/repo" || exit 9
run() { # name, sed script
  cp "$S/LocalJobSpike.original.scala" "$F"
  [ -n "$2" ] && sed -i "$2" "$F"
  echo "== $1: lines removed $(diff "$S/LocalJobSpike.original.scala" "$F" | grep -c '^<')" | tee -a "$L/mutation-summary.txt"
  SBT_TIMEOUT=280 "$W" "hadoop/testOnly scholarchain.adversarial.hadoop.* scholarchain.hadoop.spike.*" > "$L/mutation-$1.out.txt" 2>&1
  echo "wrapper_exit=$?" | tee -a "$L/mutation-summary.txt"
  grep -E 'Tests: succeeded|\*\*\* FAILED \*\*\*$' "$L/mutation-$1.out.txt" | tee -a "$L/mutation-summary.txt"
}
: > "$L/mutation-summary.txt"
TMP='/conf.set("hadoop.tmp.dir"/d'
LOC='/conf.set("mapreduce.cluster.local.dir"/d'
STG='/conf.set("mapreduce.jobtracker.staging.root.dir"/d'
CT='/conf.set("mapreduce.cluster.temp.dir"/d'
run c0-control ""
run m1-f1-all-four "$TMP;$LOC;$STG;$CT"
run m2-local-only "$LOC"
run m3-staging-only "$STG"
run m4-tmp-and-cluster-temp "$TMP;$CT"
echo finished >> "$L/mutation-summary.txt"
