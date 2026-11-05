#!/usr/bin/env bash
# Phase 4H copy of phase-4g/tools/crossref-runs.sh (base cd53f45; target/4h paths; RunIds run-4a...). Usage: crossref-runs.sh <label>
# Runs J02 SourceNormalizeJob with --source CROSSREF over the tracked sample part-01 (REAL_API_SAMPLE, snapshot
# crossref-doi-cohort-2026-11-04) at R=1 and R=2 with fixed RunIds, and the same R=1 run again (same-tree rerun), in a
# fresh unique directory modules/hadoop/target/4h/<label>/, hash-bracketed, Java 17, empty network namespace.
# Reads the tracked sample only (never datasets/cache). Refuses an existing directory. Deletes nothing.
set -u
LABEL=$1
F=modules/hadoop/target/4h/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=cd53f45c99024c4db6856ee8023feebe90e55713
TREE="phase-4h C5 Crossref J02 run on the working tree at base cd53f45"
IN=datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl
SNAP=crossref-doi-cohort-2026-11-04

sha256sum "$IN" > "$F/input.sha256"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$F/hashes" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac
J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }
crun() { # name reducers runid
  J scholarchain.hadoop.LocalSourceRunner --input "$PWD/$IN" --source CROSSREF --evidence-class REAL_API_SAMPLE \
    --snapshot "$SNAP" --base-commit "$BASE" --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" \
    --log-dir "$PWD/$F/$1/logs" --reducers "$2" --run-id "$3" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
crun crossref-r1 1 run-4a000000000000000000000000000f01
crun crossref-r2 2 run-4a000000000000000000000000000f02
crun crossref-r1-again 1 run-4a000000000000000000000000000f01
bash "$G" "$F/hashes" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
