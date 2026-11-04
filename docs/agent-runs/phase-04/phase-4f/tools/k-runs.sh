#!/usr/bin/env bash
# Phase 4F step 5 k-runs (orchestrator). Usage: k-runs.sh <label> <k> <recut-input> <reducers...>
# Runs the DBLP chain J01 -> J07 -> J08 (LocalPipelineRunner) over one authorized derived re-cut (24 A-9, A-10), with
# evidence class REAL_RAW_EXTRACT (human decision, record 39), once per reducer count given, with fixed RunIds
# run-4f + 24 zeros + <k as 4 digits> + <R as 2 digits>, in a fresh unique directory modules/hadoop/target/4f/<label>/,
# hash-bracketed into <label>/hashes, Java 17, empty network namespace, harness limit 600 s. The re-cut carries its
# declarations in its own DOCTYPE internal subset, so no --declarations is passed. No bound is changed: the runner's
# defaults are the R4 bounds. Refuses an existing directory. Deletes nothing. Reads the re-cut only.
set -u
LABEL=$1; K=$2; INPUT=$3; shift 3
F=modules/hadoop/target/4f/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
case "$INPUT" in /*) ;; *) INPUT="$PWD/$INPUT";; esac
[ -f "$INPUT" ] || { echo "refusing: no input $INPUT"; exit 9; }
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
O=$F/hashes
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=0bd448ce672f10fbc9d10fda92fd6f8ec089eac8
TREE="phase-4f step 5 k-run on the working tree at base 0bd448c"
KK=$(printf '%04d' "$K")

sha256sum "$INPUT" > "$F/input.sha256"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$O" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"

./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac

for R in "$@"; do
  RR=$(printf '%02d' "$R")
  NAME=k$K-r$R
  RUNID=run-4f000000000000000000000000${KK}${RR}
  S=$(date +%s.%N)
  timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData \
    -cp "$(cat "$F/classpath.txt")" scholarchain.hadoop.LocalPipelineRunner \
    --input "$INPUT" --evidence-class REAL_RAW_EXTRACT --snapshot "2026-10-03-k$K" --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$NAME/runs" --log-dir "$PWD/$F/$NAME/logs" \
    --reducers "$R" --run-id "$RUNID" > "$F/$NAME.out.txt" 2> "$F/$NAME.err.txt"
  RC=$?
  E=$(date +%s.%N)
  echo "$NAME exit=$RC wall=$(echo "$E - $S" | bc)" >> "$F/exits.txt"
done

bash "$G" "$O" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
