#!/usr/bin/env bash
# Orchestrator cited sample runs after the F6 repair. Fresh directory; refuses to reuse one.
set -u
cd /home/namkhanh/ScholarChain
F=modules/hadoop/target/final-runs-5
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4b2/tools/gate-hash.sh
O=modules/hadoop/target/gate-hashes-orch
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d
TREE="working tree with uncommitted 4B1 and 4B2 changes on the base commit"

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
find /tmp/hadoop -printf '%y %p\n' | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$O" final-runs-5 pre; echo "pre exit=$?" > "$F/exits.txt"

./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac

run() { # name input class snapshot
  timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData \
    -cp "$(cat "$F/classpath.txt")" scholarchain.hadoop.LocalPipelineRunner \
    --input "$PWD/$2" --evidence-class "$3" --snapshot "$4" --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
run real datasets/samples/dblp-real/dblp-real-sample.xml REAL_RESERIALIZED 2026-10-03
run fixture datasets/samples/fixtures/dblp-seed-works.synthetic.xml SYNTHETIC fixture-synthetic

bash "$G" "$O" final-runs-5 post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
find /tmp/hadoop -printf '%y %p\n' | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
