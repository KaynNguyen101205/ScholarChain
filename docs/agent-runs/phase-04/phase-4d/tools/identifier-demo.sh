#!/usr/bin/env bash
# Phase 4D bounded real-sample demonstration (orchestrator). Usage: identifier-demo.sh <label>
# Fresh DBLP run (tracked real sample), fresh J02 run (tracked OpenAlex API sample), then the identifier run (J03, J04)
# over both, all in a unique directory modules/hadoop/target/4d/<label>/, hash-bracketed, Java 17, empty network
# namespace. Refuses an existing directory. Deletes nothing.
set -u
LABEL=$1
F=modules/hadoop/target/4d/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4d/tools/gate-hash.sh
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=848122c29ac2df6b99086f9798df5d9c1f72f7c4
TREE="phase-4d demonstration on the working tree at base 848122c"
DBLP_ID=run-4d000000000000000000000000000d01
SRC_ID=run-4d000000000000000000000000000d02
IDN_ID=run-4d000000000000000000000000000d03

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$F/hashes" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac
J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }

J scholarchain.hadoop.LocalPipelineRunner --input "$PWD/datasets/samples/dblp-real/dblp-real-sample.xml" \
  --evidence-class REAL_RESERIALIZED --snapshot 2026-10-03 --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$PWD/$F/dblp/runs" --log-dir "$PWD/$F/dblp/logs" --reducers 2 --run-id $DBLP_ID \
  > "$F/dblp.out.txt" 2> "$F/dblp.err.txt"; echo "dblp exit=$?" >> "$F/exits.txt"
J scholarchain.hadoop.LocalSourceRunner --input "$PWD/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl" \
  --source OPENALEX --evidence-class REAL_API_SAMPLE --snapshot api-pilot-2026-11-02 --base-commit "$BASE" \
  --tree-statement "$TREE" --run-root "$PWD/$F/source/runs" --log-dir "$PWD/$F/source/logs" --reducers 2 \
  --run-id $SRC_ID > "$F/source.out.txt" 2> "$F/source.err.txt"; echo "source exit=$?" >> "$F/exits.txt"
DBLP_DIR=$(grep '^run.dir=' "$F/dblp.out.txt" | cut -d= -f2-)
SRC_DIR=$(grep '^run.dir=' "$F/source.out.txt" | cut -d= -f2-)
J scholarchain.hadoop.LocalIdentifierRunner \
  --dblp-run-dir "$DBLP_DIR" --dblp-run-id $DBLP_ID --dblp-snapshot 2026-10-03 \
  --source-run-dir "$SRC_DIR" --source-run-id $SRC_ID --source-snapshot api-pilot-2026-11-02 \
  --snapshot 2026-10-03__api-pilot-2026-11-02 --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$PWD/$F/identifier/runs" --log-dir "$PWD/$F/identifier/logs" --reducers 2 --run-id $IDN_ID \
  > "$F/identifier.out.txt" 2> "$F/identifier.err.txt"; echo "identifier exit=$?" >> "$F/exits.txt"

bash "$G" "$F/hashes" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
