#!/bin/sh
# Usage: mutate-run.sh <M1|M2|M3|M4> <attempt-prefix>
# Applies one temporary mutant of GraphExportJob.scala, runs the focused set once, and restores the
# original byte for byte, also on interruption. Work order 4J-F2-HE-1, task 2.
m="$1"; prefix="$2"
L=/home/namkhanh/ScholarChain/modules/hadoop/target/4j-f2/he1
F=/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportJob.scala
PIN=54f601ef2615b215484666ed65dd054d11996b523c5ea25bc69416babef7c936
restore() {
  cp "$L/GraphExportJob.scala.orig" "$F"
  echo "restored: $(sha256sum "$F" | cut -d' ' -f1)" >> "$L/$prefix.mutation.txt"
  if [ "$(sha256sum "$F" | cut -d' ' -f1)" = "$PIN" ]; then echo "restore MATCHES pin" >> "$L/$prefix.mutation.txt"; else echo "restore DOES NOT MATCH pin" >> "$L/$prefix.mutation.txt"; fi
}
trap 'restore; exit 99' INT TERM HUP
[ "$(sha256sum "$F" | cut -d' ' -f1)" = "$PIN" ] || { echo "source is not at the pin before mutation; refusing" > "$L/$prefix.mutation.txt"; exit 96; }
{ echo "mutation $m (EXPECTED-RED attempt)"; echo "before: $(sha256sum "$F" | cut -d' ' -f1)"; } > "$L/$prefix.mutation.txt"
cp "$L/GraphExportJob.scala.$m" "$F"
echo "mutated: $(sha256sum "$F" | cut -d' ' -f1)" >> "$L/$prefix.mutation.txt"
diff -u "$L/GraphExportJob.scala.orig" "$F" > "$L/$prefix.applied.diff"
"$L/run-sbt.sh" "$L/$prefix" "hadoop/testOnly scholarchain.hadoop.GraphExportJobSpec scholarchain.adversarial.hadoop.GraphCandidateExportAdversarialSpec"
rc=$?
echo "sbt exit: $rc" >> "$L/$prefix.mutation.txt"
restore
trap - INT TERM HUP
exit $rc
