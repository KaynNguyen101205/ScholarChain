#!/usr/bin/env bash
# Phase 4C DBLP preservation runs. Usage: dblp-regression-runs.sh <label>
# Runs the accepted DBLP pipeline on the tracked real and synthetic inputs, R=1 and R=2, with fixed RunIds, in a fresh
# directory modules/hadoop/target/<label>/, hash-bracketed, Java 17, empty network namespace. Refuses an existing
# directory. Deletes nothing. Run from the repository root.
set -u
LABEL=$1
F=modules/hadoop/target/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4c/tools/gate-hash.sh
O=modules/hadoop/target/gate-hashes-4c
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=71ed4a334e8d386999d414698f4511f8c654d25f
TREE="phase-4c preservation run on the working tree at base 71ed4a3"

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
find /tmp/hadoop -printf '%y %p\n' | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$O" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"

./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac

run() { # name input class snapshot reducers runid
  timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData \
    -cp "$(cat "$F/classpath.txt")" scholarchain.hadoop.LocalPipelineRunner \
    --input "$PWD/$2" --evidence-class "$3" --snapshot "$4" --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" \
    --reducers "$5" --run-id "$6" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
run real-r1 datasets/samples/dblp-real/dblp-real-sample.xml REAL_RESERIALIZED 2026-10-03 1 run-4c000000000000000000000000000a01
run real-r2 datasets/samples/dblp-real/dblp-real-sample.xml REAL_RESERIALIZED 2026-10-03 2 run-4c000000000000000000000000000a02
run fixture-r1 datasets/samples/fixtures/dblp-seed-works.synthetic.xml SYNTHETIC fixture-synthetic 1 run-4c000000000000000000000000000b01
run fixture-r2 datasets/samples/fixtures/dblp-seed-works.synthetic.xml SYNTHETIC fixture-synthetic 2 run-4c000000000000000000000000000b02

bash "$G" "$O" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
find /tmp/hadoop -printf '%y %p\n' | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
