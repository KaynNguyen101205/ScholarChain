#!/usr/bin/env bash
# SP-G4-3 byte-identity probe on tracked SYNTHETIC fixtures only (known graph core, w7; S2 with the
# SYNTHETIC fixture mapping). Usage: fixture-runs.sh <label: pre|post>. One sbt invocation.
set -u
R=/home/namkhanh/ScholarChain-phase06-integration
T=$R/modules/spark/target/phase06-int/g4/sp-g4-3/$1
RES=$R/modules/spark/src/test/resources
[ -e "$T" ] && { echo "refusing: $T exists"; exit 2; }
mkdir -p "$T"
M=scholarchain.spark.collab.CollabGraphLocalRun
KG="--path-pairs-file $RES/collab/known-graph-path-pairs.tsv --supplied-partition-file $RES/collab/known-graph-supplied-partition.tsv --supplied-partition-label reference-ABC-DEF-G --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021"
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 \
  "sparkAnalytics/Test/runMain $M --synthetic-known-graph core $KG --graph-run-id run-0000000000000000000000000006b301 --checkpoint-dir $T/core-cp --out $T/core" \
  "sparkAnalytics/Test/runMain $M --synthetic-known-graph w7 $KG --graph-run-id run-0000000000000000000000000006b302 --checkpoint-dir $T/w7-cp --out $T/w7" \
  "sparkAnalytics/Test/runMain $M --export $RES/graph-export --mapping-kind fixture --fixture-mapping $RES/collab/s2-fixture-mapping.tsv --path-pairs-file $RES/collab/s2-path-pairs.tsv --windows 1973-1999,2000-2022,1973-2022 --compare 1973-1999>2000-2022 --graph-run-id run-0000000000000000000000000006b303 --checkpoint-dir $T/s2-cp --out $T/s2"
rc=$?
echo "SBT_EXIT=$rc"
for d in core w7 s2; do
  if [ -d "$T/$d" ]; then (cd "$T/$d" && find . -type f | LC_ALL=C sort | xargs sha256sum) > "$T/$d.sha256"; echo "$d files $(wc -l < "$T/$d.sha256")"; fi
done
exit $rc
