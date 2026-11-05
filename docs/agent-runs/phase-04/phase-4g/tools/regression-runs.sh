#!/usr/bin/env bash
# Phase 4G (4G copy of the 4F tool; base f529c2b; 4g paths and run IDs). P3 preservation runs (DBLP, J02 and J03/J04). Usage: regression-runs.sh <label>
# Derived from docs/agent-runs/phase-04/phase-4e/tools/regression-runs.sh (same runs; 4F paths, base and RunIds).
# Runs the accepted DBLP pipeline (tracked real and synthetic inputs) and the J02 source pipeline (tracked OpenAlex API
# sample), each at R=1 and R=2 with fixed RunIds, then the identifier pipeline (J03, J04) over (real-r1, openalex-r1)
# at R=1 and over (real-r2, openalex-r2) at R=2, in a fresh unique directory modules/hadoop/target/4g/<label>/,
# hash-bracketed into <label>/hashes, Java 17, empty network namespace. Refuses an existing directory. Deletes nothing.
set -u
LABEL=$1
F=modules/hadoop/target/4g/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
O=$F/hashes
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=f529c2beafe9487f9ffb14d689ad8dc97168b265
TREE="phase-4g preservation run on the working tree at base f529c2b"

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$O" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"

./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac

J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }
dblp() { # name input class snapshot reducers runid
  J scholarchain.hadoop.LocalPipelineRunner \
    --input "$PWD/$2" --evidence-class "$3" --snapshot "$4" --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" \
    --reducers "$5" --run-id "$6" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
source_run() { # name reducers runid
  J scholarchain.hadoop.LocalSourceRunner \
    --input "$PWD/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl" --source OPENALEX \
    --evidence-class REAL_API_SAMPLE --snapshot api-pilot-2026-11-02 --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" \
    --reducers "$2" --run-id "$3" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
identifier_run() { # name dblp-name dblp-runid source-name source-runid reducers runid
  DD=$(grep '^run.dir=' "$F/$2.out.txt" | cut -d= -f2-)
  SD=$(grep '^run.dir=' "$F/$4.out.txt" | cut -d= -f2-)
  J scholarchain.hadoop.LocalIdentifierRunner \
    --dblp-run-dir "$DD" --dblp-run-id "$3" --dblp-snapshot 2026-10-03 \
    --source-run-dir "$SD" --source-run-id "$5" --source-snapshot api-pilot-2026-11-02 \
    --snapshot 2026-10-03__api-pilot-2026-11-02 --base-commit "$BASE" --tree-statement "$TREE" \
    --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" --reducers "$6" --run-id "$7" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
dblp real-r1 datasets/samples/dblp-real/dblp-real-sample.xml REAL_RESERIALIZED 2026-10-03 1 run-49000000000000000000000000000a01
dblp real-r2 datasets/samples/dblp-real/dblp-real-sample.xml REAL_RESERIALIZED 2026-10-03 2 run-49000000000000000000000000000a02
dblp fixture-r1 datasets/samples/fixtures/dblp-seed-works.synthetic.xml SYNTHETIC fixture-synthetic 1 run-49000000000000000000000000000b01
dblp fixture-r2 datasets/samples/fixtures/dblp-seed-works.synthetic.xml SYNTHETIC fixture-synthetic 2 run-49000000000000000000000000000b02
source_run openalex-r1 1 run-49000000000000000000000000000c01
source_run openalex-r2 2 run-49000000000000000000000000000c02
identifier_run identifier-r1 real-r1 run-49000000000000000000000000000a01 openalex-r1 run-49000000000000000000000000000c01 1 run-49000000000000000000000000000e01
identifier_run identifier-r2 real-r2 run-49000000000000000000000000000a02 openalex-r2 run-49000000000000000000000000000c02 2 run-49000000000000000000000000000e02

bash "$G" "$O" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
