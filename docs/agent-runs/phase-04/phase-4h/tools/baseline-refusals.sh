#!/usr/bin/env bash
# Phase 4H H0 (orchestrator). Before-change evidence: the identifier runner at base cd53f45 bound to (a) the S2 J01 run and
# the Crossref J02 run, and (b) the S1 raw J01 run and the OpenAlex J02 run, both expected REFUSED (next-slice-4h/01 §4,
# 06 A-1). Usage: baseline-refusals.sh <label> <regression-label> <raw-label> <crossref-label>. Writes only under
# modules/hadoop/target/4h/<label>/. Refuses an existing directory. Deletes nothing.
set -u
LABEL=$1; REG=modules/hadoop/target/4h/$2; RAW=modules/hadoop/target/4h/$3; XR=modules/hadoop/target/4h/$4
F=modules/hadoop/target/4h/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=cd53f45c99024c4db6856ee8023feebe90e55713
TREE="phase-4h H0 before-change refusal evidence at base cd53f45"
cp "$REG/classpath.txt" "$F/classpath.txt"
J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }
rd() { grep '^run.dir=' "$1" | cut -d= -f2-; }
idr() { # name dblp-out dblp-id dblp-snap src-out src-id src-snap snap runid
  J scholarchain.hadoop.LocalIdentifierRunner --dblp-run-dir "$(rd "$2")" --dblp-run-id "$3" --dblp-snapshot "$4" \
    --source-run-dir "$(rd "$5")" --source-run-id "$6" --source-snapshot "$7" --snapshot "$8" --base-commit "$BASE" \
    --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" --reducers 1 --run-id "$9" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
idr s2-crossref "$REG/real-r1.out.txt" run-4a000000000000000000000000000a01 2026-10-03 "$XR/crossref-r1.out.txt" run-4a000000000000000000000000000f01 crossref-doi-cohort-2026-11-04 2026-10-03__crossref-doi-cohort-2026-11-04 run-4a000000000000000000000000000e91
idr s1raw-openalex "$RAW/raw-r1.out.txt" run-4a000000000000000000000000000a11 2026-10-03-raw-s1 "$REG/openalex-r1.out.txt" run-4a000000000000000000000000000c01 api-pilot-2026-11-02 2026-10-03-raw-s1__api-pilot-2026-11-02 run-4a000000000000000000000000000e92
cat "$F/exits.txt"
