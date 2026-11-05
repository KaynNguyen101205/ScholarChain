#!/usr/bin/env bash
# Phase 4H (orchestrator). S1 raw-subset DBLP runs: J01 -> J07 -> J08 over the tracked verbatim raw subset with its tracked
# character-entity declarations, evidence class REAL_RAW_EXTRACT, snapshot 2026-10-03-raw-s1 (phase-4h/00 H-4, next-slice-4h/07
# F1), at R=1 and R=2 with fixed RunIds, in a fresh unique directory modules/hadoop/target/4h/<label>/, hash-bracketed, Java
# 17, empty network namespace. Tracked inputs only (never datasets/cache). Refuses an existing directory. Deletes nothing.
# Usage: raw-s1-runs.sh <label>
set -u
LABEL=$1
F=modules/hadoop/target/4h/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=cd53f45c99024c4db6856ee8023feebe90e55713
TREE="phase-4h S1 raw-subset run on the working tree at base cd53f45"
IN=datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml
DECL=datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd
SNAP=2026-10-03-raw-s1
sha256sum "$IN" "$DECL" > "$F/input.sha256"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$F/hashes" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac
J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }
raw() { # name reducers runid
  J scholarchain.hadoop.LocalPipelineRunner --input "$PWD/$IN" --declarations "$PWD/$DECL" \
    --evidence-class REAL_RAW_EXTRACT --snapshot "$SNAP" --base-commit "$BASE" --tree-statement "$TREE" \
    --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" --reducers "$2" --run-id "$3" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
raw raw-r1 1 run-4a000000000000000000000000000a11
raw raw-r2 2 run-4a000000000000000000000000000a12
bash "$G" "$F/hashes" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
