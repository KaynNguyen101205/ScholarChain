#!/usr/bin/env bash
# Phase 4C bounded OpenAlex J02 demonstration (orchestrator). Usage: openalex-demo.sh <label>
# Runs SourcePipeline through LocalSourceRunner on the tracked real API sample, in a fresh directory
# modules/hadoop/target/<label>/, hash-bracketed, Java 17, empty network namespace. Refuses an existing directory.
# Deletes nothing. Run from the repository root.
set -u
LABEL=$1
F=modules/hadoop/target/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4c/tools/gate-hash.sh
O=modules/hadoop/target/gate-hashes-4c
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=71ed4a334e8d386999d414698f4511f8c654d25f
INPUT=datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$O" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"

./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac

timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData \
  -cp "$(cat "$F/classpath.txt")" scholarchain.hadoop.LocalSourceRunner \
  --input "$PWD/$INPUT" --source OPENALEX --evidence-class REAL_API_SAMPLE --snapshot api-pilot-2026-11-02 \
  --base-commit "$BASE" --tree-statement "phase-4c demonstration on the working tree at base 71ed4a3" \
  --run-root "$PWD/$F/demo/runs" --log-dir "$PWD/$F/demo/logs" --reducers 2 \
  --run-id run-4c000000000000000000000000000c01 \
  > "$F/demo.out.txt" 2> "$F/demo.err.txt"
echo "demo exit=$?" >> "$F/exits.txt"

bash "$G" "$O" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
